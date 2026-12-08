package dev.antigravity.fluidengine.people.store

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dev.antigravity.fluidengine.account.AccountPeopleMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.Contact
import dev.antigravity.fluidengine.people.InboxItem
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleGroup
import dev.antigravity.fluidengine.people.PeopleState
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.crypto.ChatTooLarge
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.groups.GroupContent
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Una notifica semplice dello Store, quando l'app giusta non c'è o non è un'app (`progetto.md` § 3.7 e § 3.9, T21). */
data class StoreNotice(val title: String, val text: String, val address: String? = null, val app: String? = null)

/**
 * Come lo Store avvisa le app (`b\api.md` § 5.4): un broadcast **esplicito** a quel pacchetto, con dentro solo `what`;
 * l'app non si fida del contenuto e rilegge dal provider firmato. Se l'app non c'è, lo Store mostra lui la notifica.
 */
interface AppNotifier {
  /** Avvisa [packageName]; `false` se l'app non è installata (allora c'è [show]). */
  fun notifyApp(packageName: String, what: String): Boolean
  fun show(notice: StoreNotice)
}

/** L'avviso vero: `sendBroadcast` con `setPackage`, e il canale «Persone» dello Store per le notifiche sue. */
class AndroidAppNotifier(private val context: Context) : AppNotifier {
  override fun notifyApp(packageName: String, what: String): Boolean {
    if (runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isFailure) return false
    context.sendBroadcast(
      // Anche a un'app mai aperta o fermata a mano: il broadcast esplicito la fa partire per mostrare la sua notifica.
      Intent(AccountProtocol.ACTION_CHANGED).setPackage(packageName).addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        .putStringArrayListExtra(AccountProtocol.EXTRA_WHAT, arrayListOf(what)),
    )
    return true
  }

  override fun show(notice: StoreNotice) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, "Persone", NotificationManager.IMPORTANCE_DEFAULT))
    val open = notice.address?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)) } ?: context.packageManager.getLaunchIntentForPackage(context.packageName)
    val pending = open?.let { android.app.PendingIntent.getActivity(context, notice.hashCode(), it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), android.app.PendingIntent.FLAG_IMMUTABLE) }
    val n = android.app.Notification.Builder(context, CHANNEL)
      .setSmallIcon(android.R.drawable.ic_dialog_email)
      .setContentTitle(notice.title)
      .setContentText(notice.text)
      .setAutoCancel(true)
      .apply { pending?.let(::setContentIntent) }
      .build()
    nm.notify(notice.hashCode(), n)
  }

  companion object {
    const val CHANNEL = "pampa-persone"
  }
}

/**
 * F8.126b · **Com'è andata una cosa passata al gestore della Chat** ([PeopleChatSink]): lo smistamento decide da qui la
 * notifica dello Store e se la cosa resta da smistare.
 */
enum class ChatSinkResult {
  /** Scritta nella coda di Mail (o già scritta a un giro prima), e c'è un'app col sì che l'ha saputo: niente notifica dello Store. */
  MAIL,

  /** Scritta (o già scritta), ma nessuna app ha il sì: per un `messaggio` lo Store fa la sua notifica, generica. */
  STORE,

  /** Non è per la coda di Mail (un gruppo, uno sconosciuto, le conferme di lettura spente, un contenuto storto). */
  SKIPPED,

  /**
   * Il gestore adesso non può scrivere (telefono mai sbloccato, account o persona non pronti, archivio che non si salva):
   * la cosa **resta da smistare** ([PeopleState.undispatched]) e si riprova al giro dopo, anche col server vuoto
   * ([PeopleDispatcher.dispatchPending]).
   */
  NOT_READY,
}

/**
 * F8.126 (M-20) · Dove lo smistamento passa i messaggi della Chat: il gestore della Chat li scrive, ripuliti, nella coda di
 * Mail **prima** che lo stato del ritiro si salvi (§ 3.2). F8.126b: ogni cosa ridà com'è andata ([ChatSinkResult]); si
 * chiama fuori dalle serrature delle persone.
 */
fun interface PeopleChatSink {
  /** Un contenuto di un contatto: `messaggio`, `letta`, e la card di una `condivisione` o di una `risposta` (che vanno anche all'app, come sempre). */
  fun message(event: PeopleEvent.Message): ChatSinkResult

  /**
   * F8.126 · Le copie ([PeopleEvent.MyCopy]) e le letture ([PeopleEvent.MyRead]) dei miei altri dispositivi, le buste che
   * lo Store non sa aprire ([PeopleEvent.Unknown]) e, da F8.126b, quelle per uno Store più nuovo ([PeopleEvent.TooNew]).
   */
  fun mine(event: PeopleEvent): ChatSinkResult = ChatSinkResult.SKIPPED
}

internal interface SealChatSink : PeopleChatSink {
  val sealsEnabled: Boolean
  suspend fun flushSeals()
}

/**
 * Quello che il ritiro ha portato, passato alle app (`d\server-e-chiavi.md` § 6, punto 3): una cosa condivisa va nella
 * posta in arrivo dell'app giusta, e l'app riceve l'avviso esplicito `CHANGED` con `share`; una risposta torna all'app
 * che aveva mandato; «I tuoi dispositivi» e le richieste diventano notifiche dello Store. Rispetta blocchi (già fatti
 * dal ritiro) e gli interruttori «Non mostrare più da X in questa app».
 */
class PeopleDispatcher(
  private val people: PeopleClient,
  private val notifier: AppNotifier,
  private val clock: () -> Long = System::currentTimeMillis,
  /** F8.126 · Il gestore della Chat, se lo Store ce l'ha: i `messaggio` vanno nella coda di Mail. */
  private val chat: PeopleChatSink? = null,
  /**
   * F8.126c · La notifica di riserva per un messaggio della Chat, **generica**: lo Store può darla nella sua lingua
   * (D-77, con M-29), sempre senza chi scrive né il testo. Di serie [GENERIC].
   */
  private val genericNotice: () -> StoreNotice = { GENERIC },
) {
  /** F8.126b · Uno smistamento alla volta: due giri insieme non devono fare due volte la posta delle app. */
  private val turn = Mutex()

  /**
   * Smista le consegne che il ritiro ha lasciato da smistare ([PeopleState.undispatched]), comprese quelle di un giro
   * caduto a metà (un errore alla pagina dopo, la scadenza del campanello, un riavvio dello Store): la posta delle app e
   * la coda si scrivono nello stesso salvataggio (R1). Le consegne di [events] che vengono dal ritiro sono già nella
   * coda, o già smistate da un altro giro: di [events] contano solo quelle oltre il cursore, fatte a mano.
   *
   * F8.126b · In tre tempi: (1) cosa c'è da smistare, dallo stato; (2) la Chat, **fuori** dalle serrature delle persone
   * (il gestore prende la serratura del permesso); (3) la posta delle app e le notifiche, in un salvataggio solo. Una cosa
   * che il gestore non può ancora scrivere ([ChatSinkResult.NOT_READY]) resta da smistare, tutta (anche la sua parte per
   * le app), e passa al giro dopo.
   */
  suspend fun dispatch(events: List<PeopleEvent>): Set<String> = turn.withLock {
    val apps = LinkedHashSet<String>()
    val notices = ArrayList<StoreNotice>()
    val plan = people.view { st ->
      val todo = st.undispatched.toList() + events.filter { it.n > st.cursor && it !in st.undispatched }
      Plan(todo, todo.filter { it is PeopleEvent.Message && chatFor(st, it) }.toSet())
    }
    // Niente da smistare: nessun salvataggio (con una rubrica grande ogni giro a vuoto riscriverebbe lo stato intero).
    if (plan.todo.isEmpty()) return@withLock emptySet()
    val results = HashMap<PeopleEvent, ChatSinkResult>()
    val sink = chat
    if (sink != null) for (e in plan.todo) {
      val r = try {
        when (e) {
          is PeopleEvent.Message -> if (e in plan.chat) sink.message(e) else null
          is PeopleEvent.MyCopy, is PeopleEvent.MyRead, is PeopleEvent.Unknown, is PeopleEvent.TooNew -> sink.mine(e)
          else -> null
        }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        ChatSinkResult.NOT_READY
      }
      if (r != null) results[e] = r
    }
    people.edit { st ->
      for (e in plan.todo) {
        if (results[e] == ChatSinkResult.NOT_READY) {
          if (e !in st.undispatched) st.undispatched += e
          continue
        }
        // Già smistata da un altro giro (un altro smistatore sullo stesso cliente): non si rifà.
        if (!st.undispatched.remove(e) && e.n <= st.cursor) continue
        when (e) {
          is PeopleEvent.Message -> handleMessage(st, e, results[e], apps, notices)
          is PeopleEvent.FromMyDevices -> {
            val address = (e.payload["address"] as? JsonPrimitive)?.content
            val title = (e.payload["title"] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() } ?: "Una pagina dal tuo dispositivo"
            notices += StoreNotice(title, address ?: "Tocca per aprire", address)
          }
          // Una richiesta già accettata, ignorata o bloccata nel frattempo non si annuncia più.
          is PeopleEvent.Request -> if (st.requests.containsKey(e.n)) {
            notices += StoreNotice("${e.request.card.name} vuole aggiungerti", e.request.greeting.ifEmpty { "Apri Persone per accettare" })
          }
          is PeopleEvent.TooNew -> notices += StoreNotice("Ti hanno mandato qualcosa", "Aggiorna Pampa Store per vederlo")
          else -> Unit
        }
      }
    }
    for (app in apps) if (!notifier.notifyApp(app, AccountProtocol.What.SHARE)) {
      // L'app non c'è: la notifica la fa lo Store, con lo stesso testo (T21), e «Installa e apri» sta nella card.
      notices += StoreNotice("Hai ricevuto qualcosa", "Si apre con un'app che non hai ancora: aprila dallo Store", app = app)
    }
    for (n in notices.distinct()) notifier.show(n)
    (sink as? SealChatSink)?.takeIf { it.sealsEnabled }?.flushSeals()
    apps
  }

  /**
   * F8.126b · Smista solo ciò che è rimasto da smistare, senza un ritiro: allo sblocco, a un avvio, quando la persona o
   * l'account tornano pronti. Serve anche col server vuoto.
   */
  suspend fun dispatchPending(): Set<String> = dispatch(emptyList())

  private class Plan(val todo: List<PeopleEvent>, val chat: Set<PeopleEvent>)

  /** Il messaggio [e] va anche alla Chat? Non da chi è bloccato, e non una cosa nascosta con «Non mostrare più». */
  private fun chatFor(st: PeopleState, e: PeopleEvent.Message): Boolean {
    val p = e.payload
    val contact = st.contacts[e.code]
    val member = e.group?.let { st.groups[it]?.members?.get(e.code) }
    val mailbox = member?.mailbox ?: contact?.card?.mailbox
    if (mailbox != null && mailbox in st.blocked) return false
    return when ((p["t"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content) {
      "messaggio", "letta" -> true
      "sigillato", "sigillo-proposta", "sigillo-ok", "sigillo-via" -> (chat as? SealChatSink)?.sealsEnabled == true
      "condivisione", "risposta" -> {
        val app = (p["app"] as? JsonPrimitive)?.content ?: return false
        "$app|${e.code}" !in st.mutedInApps
      }
      else -> false
    }
  }

  private fun handleMessage(st: PeopleState, e: PeopleEvent.Message, result: ChatSinkResult?, apps: MutableSet<String>, notices: MutableList<StoreNotice>) {
    val p = e.payload
    fun s(k: String) = (p[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    val contact = st.contacts[e.code]
    val member = e.group?.let { st.groups[it]?.members?.get(e.code) }
    val mailbox = member?.mailbox ?: contact?.card?.mailbox
    if (mailbox != null && mailbox in st.blocked) return
    val sender = contact?.name ?: member?.name ?: "Qualcuno"
    when (s("t")) {
      "condivisione" -> {
        val app = s("app") ?: return
        val id = s("id") ?: e.messageId
        if (st.inbox.any { it.id == id && it.from == e.code }) return
        st.inbox += InboxItem(id, app, e.code, s("kind") ?: "copy", s("title").orEmpty(), wrap(s("payload")), clock(), e.thread)
        // F8.126 · Una cosa nascosta con «Non mostrare più» non compare nemmeno in Chat (la card l'ha già scritta il gestore).
        if ("$app|${e.code}" !in st.mutedInApps) apps += app
      }
      "risposta" -> {
        val app = s("app") ?: return
        val item = s("item") ?: return
        st.inbox += InboxItem(e.messageId, app, e.code, "reply", "", wrap(s("text")?.let { buildJsonObject { put("text", it) }.toString() }), clock(), e.thread, inReplyTo = item)
        apps += app
      }
      // F8.126b · Con la Chat nello Store la notifica di riserva è **sempre generica**: né chi scrive né il testo, che
      // siano o no dati il sì, il telefono bloccato o un gruppo (§ 5.2). Senza la Chat, quella di sempre.
      "messaggio" -> when {
        chat == null -> notices += StoreNotice(sender, s("text") ?: "Ti ha scritto", app = MAIL)
        result != ChatSinkResult.MAIL -> notices += genericNotice()
      }
      "sigillato" -> if (result != null && result != ChatSinkResult.MAIL) notices += genericNotice()
      // M-44 · `file` e `letta` li prende Mail (M-21); i tipi sconosciuti arrivano come `PeopleEvent.Unknown`. Mai più
      // una notifica dello Store per ogni busta.
      else -> Unit
    }
  }

  private fun wrap(payload: String?): JsonObject = buildJsonObject { put("json", payload ?: "{}") }

  companion object {
    private const val MAIL = "dev.pampa.mail"

    /** F8.126b · La notifica di riserva dello Store per un messaggio della Chat: generica, senza nome e senza testo. */
    val GENERIC: StoreNotice = StoreNotice("Hai un messaggio nuovo", "Apri Pampa Mail per leggerlo", app = MAIL)
  }
}

/**
 * Il campanello (`d\server-e-chiavi.md` § 6): una notifica FCM **vuota**, data-only con il solo `k`, sveglia lo Store.
 * Con `k = posta` lo Store ritira, apre e passa le cose alle app. Niente nome, niente tipo, niente anteprima: tutto
 * quello che si vede lo scrive il telefono dopo aver aperto le buste.
 */
class PeopleBell(private val people: PeopleClient, private val dispatcher: PeopleDispatcher) {
  /** [data] è il contenuto del messaggio FCM (o del campanello finto). Torna le app avvisate. */
  suspend fun ring(data: Map<String, String>): Set<String> {
    if (data["k"] != null && data["k"] != "posta") return emptySet()
    return dispatcher.dispatch(people.onBell())
  }
}

/**
 * I metodi delle persone del provider dello Store (`b\api.md` § 5.3), per `AccountProtocolHandler`: la fila, mandare,
 * ricevere, rispondere, nascondere e «I tuoi dispositivi». Ogni app vede **id suoi** (un HMAC col sale dello Store e il
 * suo pacchetto): un id di Notes non vale in Transit, e nessuna app vede codici, caselle o chiavi.
 */
class PeopleProviderMethods(
  private val people: PeopleClient,
  /** Ci sono altri miei dispositivi? Lo sa lo Store (`GET /v1/devices`); senza, «I tuoi dispositivi» non compare. */
  private val hasOtherDevices: () -> Boolean = { true },
  private val deviceName: () -> String = { "Telefono" },
  /**
   * F8.132 · Passo 5 · Il motore dei gruppi dello Store. Con lui un invio a un gruppo porta nel contenuto firmato lo
   * stato del gruppo (`st`) e parte dopo la rilettura della fila; senza, come prima.
   */
  private val groups: PeopleGroups? = null,
) : AccountPeopleMethods {

  override suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject {
    if (!people.persona.exists) return fail("no_people")
    val st = people.state
    return when (method) {
      AccountProtocol.METHOD_PEOPLE_ROW -> row(caller, st)
      AccountProtocol.METHOD_SHARE_SEND -> send(caller, st, request ?: JsonObject(emptyMap()))
      AccountProtocol.METHOD_SHARE_RECEIVED -> received(caller, st, (request?.get("since") as? JsonPrimitive)?.longOrNull ?: 0)
      AccountProtocol.METHOD_SHARE_REPLY -> reply(caller, st, request ?: JsonObject(emptyMap()))
      AccountProtocol.METHOD_SHARE_HIDE -> hide(caller, request ?: JsonObject(emptyMap()))
      AccountProtocol.METHOD_DEVICES_SEND -> {
        val address = (request?.get("address") as? JsonPrimitive)?.content ?: return fail("bad_request")
        val title = (request["title"] as? JsonPrimitive)?.content.orEmpty()
        people.sendToMyDevices(buildJsonObject { put("address", address); put("title", title); put("app", caller); put("from", deviceName()) })
        ok(PampaBase64.encode(PampaCrypto.random(9)))
      }
      else -> fail("unknown_method")
    }
  }

  private fun appId(st: PeopleState, caller: String, what: String): String =
    PampaBase64.encode(PampaCrypto.hmacSha256(PampaBase64.decode(st.appSalt), "$caller|$what".toByteArray()).copyOf(12))

  private fun row(caller: String, st: PeopleState): JsonObject = buildJsonObject {
    put("ok", true)
    putJsonArray("row") {
      if (hasOtherDevices()) addJsonObject {
        put("id", appId(st, caller, "devices")); put("kind", "devices"); put("name", "I tuoi dispositivi"); put("initials", ""); put("verified", true)
      }
      val people = st.contacts.values.filter { it.accepted && it.card.mailbox !in st.blocked }.map { it.lastActivity to entry(st, caller, it) }
      val groups = st.groups.values.map { 0L to groupEntry(st, caller, it) }
      for ((_, e) in (people + groups).sortedByDescending { it.first }.take(ROW_MAX)) add(e)
    }
  }

  private fun entry(st: PeopleState, caller: String, c: Contact): JsonObject = buildJsonObject {
    put("id", appId(st, caller, "p:${c.code}"))
    put("kind", "person")
    put("name", c.name)
    put("initials", PampaAccountClient.initialsOf(c.name))
    put("mineral", PampaBase64.encode(c.card.mineral))
    put("verified", this@PeopleProviderMethods.people.isVerified(c.code))
  }

  private fun groupEntry(st: PeopleState, caller: String, g: PeopleGroup): JsonObject = buildJsonObject {
    put("id", appId(st, caller, "g:${g.id}"))
    put("kind", "group")
    put("name", g.name)
    put("initials", PampaAccountClient.initialsOf(g.name))
    put("verified", false)
  }

  private suspend fun send(caller: String, st: PeopleState, r: JsonObject): JsonObject {
    val to = (r["to"] as? JsonPrimitive)?.content ?: return fail("bad_request")
    val id = PampaBase64.encode(PampaCrypto.random(12))
    // M-44 · Come prima di F7, con `v` (contratto `people.chat`).
    val payload = ChatTypes.condivisione(
      id = id,
      app = caller,
      kind = (r["kind"] as? JsonPrimitive)?.content ?: "copy",
      title = (r["title"] as? JsonPrimitive)?.content.orEmpty(),
      payload = (r["payload"] as? JsonPrimitive)?.content ?: "{}",
    )
    if (to == appId(st, caller, "devices")) {
      people.sendToMyDevices(JsonObject(payload + mapOf("from" to JsonPrimitive(deviceName()))))
      return ok(id)
    }
    try {
      st.contacts.values.firstOrNull { it.accepted && appId(st, caller, "p:${it.code}") == to }?.let {
        people.sendMessage(it.code, payload, EnvelopePriority.HIGH)
        return ok(id)
      }
      st.groups.values.firstOrNull { appId(st, caller, "g:${it.id}") == to }?.let {
        if (groups == null) {
          people.groupMessage(it.id, payload)
        } else {
          // F8.132b · Neon B4: non a chi è `gone`.
          val to = it.members.values.map { m -> m.mailbox }.filterTo(HashSet()) { m -> !groups.isGone(m) }
          people.groupMessage(it.id, GroupContent.withGroupFields(payload, groups.st(it.id), null), flush = false, to = to)
          groups.flush()
        }
        return ok(id)
      }
    } catch (_: ChatTooLarge) {
      // M-44 · Una busta oltre il tetto della Chat: non parte niente.
      return fail("too_large")
    }
    return fail("unknown_person")
  }

  private fun received(caller: String, st: PeopleState, since: Long): JsonObject = buildJsonObject {
    put("ok", true)
    putJsonArray("items") {
      for (i in st.inbox) {
        if (i.app != caller || i.hidden || i.at <= since || "$caller|${i.from}" in st.mutedInApps) continue
        val c = st.contacts[i.from]
        addJsonObject {
          put("id", i.id)
          putJsonObject("from") {
            put("id", appId(st, caller, "p:${i.from}"))
            put("kind", "person")
            put("name", c?.name ?: "Qualcuno")
            put("initials", PampaAccountClient.initialsOf(c?.name ?: "?"))
            c?.let { put("mineral", PampaBase64.encode(it.card.mineral)) }
            put("verified", c != null && people.isVerified(i.from))
          }
          put("kind", i.kind)
          put("title", i.title)
          put("payload", (i.payload["json"] as? JsonPrimitive)?.content ?: "{}")
          put("at", i.at)
          i.inReplyTo?.let { put("inReplyTo", it) }
          putJsonArray("replies") { i.replies.forEach { add(it) } }
        }
      }
    }
  }

  private suspend fun reply(caller: String, st: PeopleState, r: JsonObject): JsonObject {
    val itemId = (r["item"] as? JsonPrimitive)?.content ?: return fail("bad_request")
    val text = (r["text"] as? JsonPrimitive)?.content?.take(REPLY_MAX) ?: return fail("bad_request")
    val item = st.inbox.firstOrNull { it.id == itemId && it.app == caller } ?: return fail("not_allowed")
    val payload = ChatTypes.risposta(item = item.id, app = caller, text = text)
    val messageId = try {
      people.sendMessage(item.from, payload, EnvelopePriority.HIGH)
    } catch (_: ChatTooLarge) {
      return fail("too_large")
    }
    people.edit { s ->
      val i = s.inbox.indexOfFirst { it.id == itemId && it.app == caller }
      if (i >= 0) s.inbox[i] = s.inbox[i].copy(replies = s.inbox[i].replies + buildJsonObject { put("from", "Tu"); put("text", text); put("at", System.currentTimeMillis()); put("mine", true) })
    }
    return ok(messageId)
  }

  private suspend fun hide(caller: String, r: JsonObject): JsonObject {
    val itemId = (r["item"] as? JsonPrimitive)?.content ?: return fail("bad_request")
    val mute = (r["mute"] as? JsonPrimitive)?.content == "true"
    var found = false
    people.edit { s ->
      val i = s.inbox.indexOfFirst { it.id == itemId && it.app == caller }
      if (i >= 0) {
        found = true
        if (mute) s.mutedInApps += "$caller|${s.inbox[i].from}"
        s.inbox[i] = s.inbox[i].copy(hidden = true)
      }
    }
    return buildJsonObject { put("ok", found) }
  }

  private fun ok(id: String) = buildJsonObject { put("ok", true); put("id", id) }
  private fun fail(reason: String) = buildJsonObject { put("ok", false); put("reason", reason) }

  companion object {
    /** La fila: fino a otto persone e gruppi recenti, più «Altri…» (`progetto.md` § 3.7). */
    const val ROW_MAX = 8
    const val REPLY_MAX = 1000
  }
}
