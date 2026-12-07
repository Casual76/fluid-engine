package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.ChatDeliveryListener
import dev.antigravity.fluidengine.people.ChatDeliveryOutcome
import dev.antigravity.fluidengine.people.ChatOutboxGuard
import dev.antigravity.fluidengine.people.Contact
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleSnapshot
import dev.antigravity.fluidengine.people.PeopleState
import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.crypto.ChatTooLarge
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSink
import java.io.IOException
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** I punti di una chiamata dove le prove del contratto mettono un guasto (M-47, punto 4). Lo Store vero non li usa. */
enum class PeopleChatPoint {
  /** Dopo il lavoro preparato, **prima** del punto d'uscita (§ 1.2). */
  BEFORE_EXIT,
  /** Dopo il punto d'uscita: il lavoro è definitivo, la risposta non è ancora partita. */
  AFTER_EXIT,
  /** F8.126 · `chat.send`: la riga del `mid` *in preparazione* è scritta, le buste non ancora (§ 3.1). */
  SEND_PREPARED,
  /** F8.126 · `chat.send`: le buste sono nella coda in uscita (F8.126b: provvisorie), la riga non è ancora *in coda*. */
  SEND_OUTBOX,
}

/** F8.126 · Una sonda nei punti di una chiamata, solo per le prove del contratto (i guasti di M-47). */
fun interface PeopleChatProbe {
  fun at(method: String, point: PeopleChatPoint)

  companion object {
    val None = PeopleChatProbe { _, _ -> }
  }
}

/** Quello che lo Store dice di sé in `chat.hello` e che le prove possono cambiare (uno Store più nuovo o più vecchio). */
data class PeopleChatOptions(
  /** Le versioni del contratto `chat.*` che questo Store sa parlare (§ 1.3). */
  val contract: IntRange = 1..1,
  /** Le versioni dei tipi dentro le buste (M-44, `v`). */
  val types: IntRange = 1..1,
  val limits: PeopleChatLimits = PeopleChatLimits(),
)

/**
 * F8.126 (M-20) · **Il gestore vero della Chat nello Store**: risponde ai metodi `chat.*` che il provider gli passa, con
 * le stesse forme del motore finto di `engine-account-testing` (M-47) e le regole del contratto (`progetto-canale-chat.md`
 * di Pampa Mail, § 1).
 *
 * Il provider ha già fatto i controlli 1–3 del § 1.2 (firma, pacchetto dall'UID, capacità nella tabella). Qui:
 * - **i controlli 4–6**, nell'ordine: telefono mai sbloccato (`locked`), account (`signed_out`), persona (`no_people`),
 *   il sì per questo account e questa installazione di Mail (`not_granted`), il `g` di adesso (`stale_grant`). Le due
 *   eccezioni: `chat.hello` risponde dopo i controlli 1–3, e `chat.wipe.done` non chiede `g`;
 * - **ogni risposta riuscita porta `ok: true` e ripete `g`**; un no porta `ok: false` e `reason` (e `g` quando era giusto);
 * - **il punto d'uscita**: prima di rendere definitivo un lavoro o di consegnare dati il gestore riprende la serratura
 *   del permesso ([PeopleChatGrants.lock]), ricontrolla account, ingresso e `g`, e solo se sono quelli dell'ingresso fa il
 *   passo; altrimenti `stale_grant` e butta ciò che aveva preparato;
 * - **il tetto delle risposte** contato come Android ([ChatWire.replyBytes]), con quello che aggiunge il provider
 *   (`protocol`, `capabilities`), misurato **prima** di cambiare l'archivio;
 * - un archivio che non si apre o non si salva è `unavailable` (un esito incerto: Mail riprova).
 *
 * Annuncia solo la capacità `chat` e risponde a `chat.hello`, `chat.settings`, `chat.contacts`, `chat.pull`, `chat.ack`,
 * `chat.alert`, `chat.send`, `chat.read`, `chat.attach`, `chat.detach` e `chat.wipe.done`. Le capacità figlie (file,
 * gruppi, «sta scrivendo», sigilli, copia della Chat) restano spente: sono di altre richieste.
 *
 * F8.126b · **Le serrature**, sempre in quest'ordine: gli invii e le letture ([sendMutex]), poi il permesso
 * ([PeopleChatGrants.lock]), poi la serratura breve dello stato delle persone (dentro `PeopleClient`). Il gestore non
 * aspetta mai la rete: legge la rubrica dalla fotografia ([PeopleClient.snapshot]) e mette le buste nella coda in
 * uscita senza la serratura del ritiro. F8.126c: la serratura breve delle persone la prende anche il gestore, solo per
 * l'ultimo controllo del blocco e di «Non mostrare più» insieme alla scrittura di una voce ricevuta
 * ([PeopleClient.holding]).
 *
 * **Lo Store lo collega alle persone** in due punti: [attach] sul cliente delle persone quando lo crea (gli esiti delle
 * consegne, il guardiano della coda che fa la riconciliazione prima del primo svuotamento, l'avviso `people`), e [sink]
 * nel `PeopleDispatcher` (i messaggi ritirati).
 *
 * Nei registri non va mai il testo di un messaggio, né `g`.
 */
class PeopleChatMethods(
  private val host: PeopleChatHost,
  private val grants: PeopleChatGrants,
  private val archive: PeopleChatArchive,
  private val options: PeopleChatOptions = PeopleChatOptions(),
  private val probe: PeopleChatProbe = PeopleChatProbe.None,
) : AccountChatMethods {

  override val capabilities: Set<String> = setOf(AccountChatCapabilities.CHAT)

  // ── La memoria: si perde quando lo Store riparte ────────────────────────────────────────────────────────────────
  @Volatile private var attachedUntil = 0L
  @Volatile private var focus: String? = null

  /**
   * Gli invii, le letture e la riconciliazione passano uno alla volta (§ 3.1). Mai preso dentro la serratura del
   * permesso. Chi mette buste provvisorie nella coda in uscita lo tiene fino al punto d'uscita: la riconciliazione, che
   * lo prende anche lei, può buttare tutte le buste provvisorie che trova.
   */
  private val sendMutex = Mutex()

  /** L'archivio già rimesso d'accordo con la coda in uscita da questo gestore (una volta per avvio e per archivio). */
  @Volatile private var reconciled: ChatBook? = null

  /** Il contesto di una chiamata che ha passato i controlli: chi, con quale `g`, su quale archivio. */
  private class Ctx(
    val caller: String,
    val method: String,
    val who: ChatSignIn,
    val persona: String,
    val g: String,
    val people: PeopleClient,
    val book: ChatBook,
  ) {
    override fun toString(): String = "Ctx($method)"
  }

  /** Un no detto prima del punto d'uscita. [withG]: il `g` dell'ingresso era giusto, e la risposta lo ripete. */
  private class Refused(val reason: String, val withG: Boolean = true) : RuntimeException(reason, null, false, false)

  /** Il permesso è cambiato fra l'ingresso e il punto d'uscita. */
  private class StaleAtExit : RuntimeException("stale_grant", null, false, false)

  override suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject {
    val r = request ?: JsonObject(emptyMap())
    return when (method) {
      ChatWire.HELLO -> try {
        hello(caller, r)
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        refuse("unavailable")
      }
      ChatWire.WIPE_DONE, ChatWire.CHAT_WIPE_DONE -> wipeDone(r)
      in SERVED -> call(caller, method, r)
      else -> refuse("unknown_method")
    }
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // I controlli, il punto d'uscita, le risposte
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private suspend fun call(caller: String, method: String, r: JsonObject): JsonObject {
    val ctx = try {
      grants.lock.withLock { entry(caller, method, r) }
    } catch (x: Refused) {
      return refuse(x.reason)
    } catch (c: CancellationException) {
      throw c
    } catch (_: Exception) {
      // Un archivio che non si apre o non si scrive: un esito incerto, Mail riprova.
      return refuse("unavailable")
    }
    val body = try {
      // Prima di rispondere, i due archivi d'accordo (§ 3.1): una volta per avvio e per archivio.
      if (reconciled !== ctx.book) sendMutex.withLock { reconcileLocked(ctx.people) }
      when (method) {
        ChatWire.SETTINGS -> settings(ctx, r)
        ChatWire.CONTACTS -> contacts(ctx, r)
        ChatWire.PULL -> pull(ctx, r)
        ChatWire.ACK -> ack(ctx, r)
        ChatWire.ALERT -> alert(ctx, r)
        ChatWire.SEND -> send(ctx, r)
        ChatWire.READ -> read(ctx, r)
        ChatWire.ATTACH -> attach(ctx, r)
        ChatWire.DETACH -> detach(ctx)
        else -> throw Refused("unknown_method")
      }
    } catch (x: Refused) {
      return refuse(x.reason, ctx.g.takeIf { x.withG })
    } catch (_: StaleAtExit) {
      return refuse("stale_grant")
    } catch (_: PersonLockedException) {
      return refuse("locked")
    } catch (c: CancellationException) {
      throw c
    } catch (_: Exception) {
      return refuse("unavailable")
    }
    probe.at(method, PeopleChatPoint.AFTER_EXIT)
    val reply = JsonObject(mapOf("ok" to JsonPrimitive(true)) + body + mapOf("g" to JsonPrimitive(ctx.g)))
    // Le risposte grandi si misurano prima di cambiare l'archivio; questa è l'ultima rete: meglio un esito incerto di
    // una risposta che Android butterebbe a metà strada.
    return if (ChatWire.replyBytes(reply) + PROVIDER_EXTRA > ChatWire.REPLY_LIMIT_BYTES) refuse("unavailable") else reply
  }

  /** I controlli 4–6 del § 1.2, dentro la serratura del permesso. */
  private fun entry(caller: String, method: String, r: JsonObject): Ctx {
    if (host.locked()) throw Refused("locked")
    val s = host.session() ?: throw Refused("signed_out")
    val people = s.people?.takeIf { it.persona.exists } ?: throw Refused("no_people")
    val persona = personaOf(people)
    val grant = grants.current(s.who, caller, host.installedAt(caller), persona)
    if (!grant.granted) throw Refused("not_granted")
    val g = r.str("g")
    if (g == null || g != grant.g) throw Refused("stale_grant")
    val book = try {
      archive.open(s.who, persona)
    } catch (_: PersonLockedException) {
      throw Refused("locked")
    }
    // I lavori dello Store che non aspettano nessuno: le voci oltre i 30 giorni diventano un `gap`.
    if (book.expire(host.now(), options.limits)) archive.save(book)
    return Ctx(caller, method, s.who, persona, g, people, book)
  }

  /** La persona di adesso (M-46), o il no giusto. */
  private fun personaOf(people: PeopleClient): String = try {
    PeopleChatIds(people).persona()
  } catch (_: PersonLockedException) {
    throw Refused("locked")
  } catch (_: IllegalArgumentException) {
    throw Refused("no_people")
  }

  /**
   * **Il punto d'uscita** (§ 1.2): la sonda [PeopleChatPoint.BEFORE_EXIT], poi la serratura del permesso, il controllo
   * che account, ingresso, persona e `g` siano ancora quelli dell'ingresso, e solo allora [commit] (che scrive).
   */
  private fun <T> exit(ctx: Ctx, commit: () -> T): T {
    probe.at(ctx.method, PeopleChatPoint.BEFORE_EXIT)
    return guarded(ctx, commit)
  }

  /**
   * I controlli del punto d'uscita, senza la sonda: dentro la serratura del permesso, [commit] scrive solo se account,
   * ingresso, persona, `g` e archivio sono ancora quelli dell'ingresso. Li usa anche `chat.send` prima di scrivere la
   * riga *in preparazione*. Account e persona si leggono insieme ([PeopleChatHost.session]).
   */
  private fun <T> guarded(ctx: Ctx, commit: () -> T): T = grants.lock.withLock {
    if (host.locked()) throw StaleAtExit()
    val s = host.session() ?: throw StaleAtExit()
    if (s.who != ctx.who) throw StaleAtExit()
    val people = s.people?.takeIf { it.persona.exists } ?: throw StaleAtExit()
    val persona = try {
      PeopleChatIds(people).persona()
    } catch (_: Exception) {
      throw StaleAtExit()
    }
    if (persona != ctx.persona) throw StaleAtExit()
    val grant = grants.current(s.who, ctx.caller, host.installedAt(ctx.caller), persona)
    if (!grant.granted || grant.g != ctx.g) throw StaleAtExit()
    if (!archive.isOpen(ctx.book)) throw StaleAtExit()
    commit()
  }

  private fun refuse(reason: String, g: String? = null): JsonObject = buildJsonObject {
    put("ok", false)
    put("reason", reason)
    g?.let { put("g", it) }
  }

  /** F8.126b · La risposta riuscita con [body] sta sotto il tetto, contando quello che aggiunge il provider? */
  private fun fits(ctx: Ctx, body: JsonObject): Boolean =
    ChatWire.replyBytes(JsonObject(mapOf("ok" to JsonPrimitive(true)) + body + mapOf("g" to JsonPrimitive(ctx.g)))) + PROVIDER_EXTRA <=
      ChatWire.REPLY_LIMIT_BYTES

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La base
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /**
   * `chat.hello` (§ 1.5): risponde dopo i controlli 1–3, anche senza account. Sempre `signedIn`, `wipes` e `grant`; col sì
   * (e con la persona) anche `g`, l'account, la persona, `me`, il contratto, i tipi, i tetti, il campanello, il permesso
   * di notifica dello Store, la coda e gli altri dispositivi.
   */
  private fun hello(caller: String, r: JsonObject): JsonObject {
    val mailMax = (r["contract"] as? JsonObject)?.long("max")?.toInt() ?: 1
    if (mailMax < options.contract.first) return refuse("client_too_old")
    return grants.lock.withLock {
      val s = host.session()
      val who = s?.who
      if (who != null && host.locked()) return@withLock refuse("locked")
      val people = s?.people?.takeIf { it.persona.exists }
      val persona = try {
        people?.let { PeopleChatIds(it).persona() }
      } catch (_: PersonLockedException) {
        return@withLock refuse("locked")
      } catch (_: IllegalArgumentException) {
        null
      }
      val grant = who?.let { grants.current(it, caller, host.installedAt(caller), persona) } ?: PeopleChatGrants.Grant(ChatGrantWire.NOT_ASKED, null)
      val ready = grant.granted && people != null && persona != null
      var me: JsonObject? = null
      val book = if (ready) {
        try {
          val identity = people!!.identity()
          me = buildJsonObject {
            put("pid", PeopleChatIds(people).pid(identity.card.root))
            put("name", identity.card.name)
            put("mineral", PampaBase64.encode(identity.card.mineral))
          }
          archive.open(who!!, persona!!).also { if (it.expire(host.now(), options.limits)) archive.save(it) }
        } catch (_: PersonLockedException) {
          return@withLock refuse("locked")
        }
      } else {
        null
      }
      buildJsonObject {
        put("ok", true)
        put("signedIn", who != null)
        // Gli ordini di cancellazione durevoli sono di M-48: finché non ci sono, l'elenco è vuoto.
        putJsonArray("wipes") {}
        putJsonObject("grant") {
          put("state", grant.state.wire)
          if (ready) put("g", grant.g)
        }
        if (book != null && me != null) {
          putJsonObject("account") { put("id", who!!.accountId) }
          put("persona", persona!!)
          put("me", me!!)
          putJsonObject("contract") { put("min", options.contract.first); put("max", options.contract.last) }
          putJsonObject("types") { put("min", options.types.first); put("max", options.types.last) }
          putJsonObject("limits") {
            put("textChars", ChatWire.TEXT_MAX_CHARS)
            put("textBytes", ChatWire.TEXT_MAX_UTF8)
            put("fileBytes", FILE_LIMIT)
            put("thumbBytes", ChatWire.THUMB_MAX_BYTES)
            put("groupMembers", GROUP_MEMBERS)
            put("replyBytes", ChatWire.REPLY_LIMIT_BYTES)
            put("pageItems", ChatWire.PAGE_ITEMS)
          }
          val push = host.push()
          putJsonObject("push") {
            put("state", push.state.wire)
            push.why?.let { put("why", it) }
          }
          put("storeAlerts", if (host.storeAlerts()) "on" else "off")
          putJsonObject("queue") {
            put("id", book.queueId)
            put("pending", book.items.size)
            book.items.firstOrNull()?.let { put("oldestAt", it.createdAt) }
          }
          put("otherDevices", host.otherDevices())
        }
      }
    }
  }

  /** `chat.wipe.done` (§ 4.4): gli ordini di cancellazione sono di M-48; finché non ci sono, non c'è niente da togliere. */
  private fun wipeDone(r: JsonObject): JsonObject {
    if (r.str("id") == null) return refuse("bad_request")
    return buildJsonObject { put("ok", true) }
  }

  /**
   * `chat.settings`: lo stato voluto, non un comando; senza campi legge. F8.126b: conferme di lettura, «sta scrivendo»,
   * presenza e notifiche di Mail sono dell'account ([ChatPrefs], coi permessi) e restano a «Ricomincia» e a un rientro;
   * le conversazioni in silenzio sono della coda.
   */
  private fun settings(ctx: Ctx, r: JsonObject): JsonObject {
    val receipts = r.boolField("receipts")
    val typing = r.boolField("typing")
    val presence = r.boolField("presence")
    val quiet = r["quiet"]?.let { q ->
      (q as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw Refused("bad_request") }
        ?: throw Refused("bad_request")
    }
    val mailAlerts = r["mailAlerts"]?.let {
      when ((it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content) {
        "on" -> true
        "off" -> false
        else -> throw Refused("bad_request")
      }
    }
    val b = ctx.book
    return exit(ctx) {
      val before = grants.prefs(ctx.who.accountId)
      val now = before.copy(
        receipts = receipts ?: before.receipts,
        typing = typing ?: before.typing,
        presence = presence ?: before.presence,
        mailAlerts = mailAlerts ?: before.mailAlerts,
      )
      if (now != before) grants.setPrefs(ctx.who.accountId, now)
      if (quiet != null && quiet.toSet() != b.quiet.toSet()) {
        b.quiet.clear()
        b.quiet.addAll(quiet)
        archive.save(b)
      }
      buildJsonObject {
        put("receipts", now.receipts)
        put("typing", now.typing)
        put("presence", now.presence)
        putJsonArray("quiet") { b.quiet.forEach { add(JsonPrimitive(it)) } }
        now.mailAlerts?.let { put("mailAlerts", if (it) "on" else "off") }
      }
    }
  }

  /**
   * `chat.contacts` (§ 1.5): le persone della rubrica, a pagine sotto il tetto, in ordine di `pid` (il segno `after` è
   * l'ultimo `pid` dato: un contatto nuovo o tolto fra due pagine non fa saltare né ripetere nessuno). `version` cambia
   * solo quando la rubrica per Mail cambia; con lo stesso `since` la risposta è `notModified`. Una pagina tiene al più
   * [ChatWire.PAGE_ITEMS] persone, anche sotto il tetto: meno peso nel buffer di Android, che è diviso fra le chiamate.
   * F8.126b: dalla fotografia della rubrica ([PeopleClient.snapshot]), senza aspettare un ritiro.
   *
   * Niente codice `PMP-`, casella, scheda o chiave: solo `pid`, nome, iniziali, minerale, verifica e blocco. I gruppi
   * sono della capacità `chat.groups` (M-26), spenta: la lista è vuota. `how` e `notice` aspettano i valori fissati nel
   * contratto (`domande.md`).
   */
  private fun contacts(ctx: Ctx, r: JsonObject): JsonObject {
    val since = r["since"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toLongOrNull() ?: throw Refused("bad_request") }
    val after = r["after"]?.let { a ->
      val text = (a as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Refused("bad_request")
      runCatching { PampaBase64.decode(text).decodeToString() }.getOrNull()?.takeIf { it.startsWith(AFTER_PREFIX) }?.removePrefix(AFTER_PREFIX)
        ?: throw Refused("bad_request")
    }
    val people = ctx.people
    val snap = people.snapshot()
    val ids = PeopleChatIds(people)
    val entries = snap.contacts.values.filter { it.accepted }
      .map { personJson(ids, people, snap.blocked, it) }
      .sortedBy { it.str("pid") }
    val requests = snap.requests.size
    val digest = PampaBase64.encode(PampaCrypto.sha256(JsonArray(entries).toString().toByteArray(), "|$requests".toByteArray()))
    val start = if (after == null) 0 else entries.indexOfFirst { it.str("pid")!! > after }.let { if (it < 0) entries.size else it }
    val page = ArrayList<JsonObject>()
    var used = CONTACTS_RESERVED + PROVIDER_EXTRA
    var i = start
    while (i < entries.size && page.size < ChatWire.PAGE_ITEMS) {
      val size = ChatWire.itemBytes(entries[i])
      if (page.isNotEmpty() && used + size > ChatWire.REPLY_LIMIT_BYTES) break
      used += size
      page += entries[i]
      i++
    }
    val b = ctx.book
    return exit(ctx) {
      if (digest != b.contactsDigest) {
        b.contactsVersion = maxOf(b.contactsVersion + 1, host.now())
        b.contactsDigest = digest
        archive.save(b)
      }
      if (since != null && since == b.contactsVersion && after == null) {
        buildJsonObject {
          put("version", b.contactsVersion)
          put("notModified", true)
        }
      } else {
        buildJsonObject {
          put("version", b.contactsVersion)
          put("people", JsonArray(page))
          put("groups", JsonArray(emptyList()))
          putJsonObject("requests") { put("count", requests) }
          put("more", i < entries.size)
          if (i < entries.size) put("after", PampaBase64.encode((AFTER_PREFIX + page.last().str("pid")).toByteArray()))
        }
      }
    }
  }

  private fun personJson(ids: PeopleChatIds, people: PeopleClient, blocked: Set<String>, c: Contact): JsonObject = buildJsonObject {
    put("pid", ids.pid(c.card.root))
    put("name", c.name)
    put("initials", PampaAccountClient.initialsOf(c.name))
    put("mineral", PampaBase64.encode(c.card.mineral))
    put("verified", people.isVerified(c.code))
    put("blockedByMe", c.card.mailbox in blocked)
    // I sigilli (M-41) sono spenti: nessuna conversazione è sigillata.
    put("sealed", false)
  }

  /**
   * `chat.pull` (§ 1.5, § 3.2): le voci più vecchie non confermate, uguali finché Mail non conferma. F8.126b: la pagina
   * si misura (col provider) prima di segnarla come data.
   */
  private fun pull(ctx: Ctx, r: JsonObject): JsonObject {
    val max = (r["max"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toLongOrNull() ?: throw Refused("bad_request") }
      ?: ChatWire.PAGE_ITEMS.toLong()).coerceIn(1, ChatWire.PAGE_ITEMS.toLong()).toInt()
    val b = ctx.book
    return exit(ctx) {
      val page = b.page(max, PULL_RESERVED + PROVIDER_EXTRA)
      val body = buildJsonObject {
        put("queue", b.queueId)
        put("items", JsonArray(page.map { it.json }))
        put("more", page.size < b.items.size)
      }
      if (!fits(ctx, body)) throw Refused("unavailable", withG = false)
      if (page.isNotEmpty()) {
        b.markDelivered(page)
        archive.save(b)
      }
      body
    }
  }

  /**
   * `chat.ack` (§ 1.5): toglie le voci fino a `upTo`, ma solo quelle già date in un `chat.pull` di questa coda; un'altra
   * coda è `stale_queue`. Per ogni voce da annunciare dice se suona Mail: senza la riserva dello Store (M-29) sempre sì.
   * Ripetuto, ridà gli stessi `ring`. F8.126b: gli `alerts` stanno sotto il tetto (al più [ChatBook.RINGS_MAX] voci
   * aspettano chi suona), e la risposta si misura **prima** di togliere le voci e di salvare.
   */
  private fun ack(ctx: Ctx, r: JsonObject): JsonObject {
    val queue = r.str("queue") ?: throw Refused("bad_request")
    val upTo = r.long("upTo") ?: throw Refused("bad_request")
    val b = ctx.book
    if (queue != b.queueId) throw Refused("stale_queue")
    return exit(ctx) {
      val effective = minOf(upTo, b.deliveredUpTo)
      val now = host.now()
      val alerts = ArrayList<JsonObject>()
      var used = ACK_RESERVED + PROVIDER_EXTRA
      for (ring in b.rings.values) {
        if (ring.seq > effective || ring.alerted != null || now - ring.createdAt >= ChatBook.DAY) continue
        val a = buildJsonObject { put("seq", ring.seq); put("ring", ring.ring ?: true) }
        val size = ChatWire.itemBytes(a)
        // Oltre il tetto le altre restano: le ridà il prossimo `chat.ack` (`domande.md`).
        if (used + size > ChatWire.REPLY_LIMIT_BYTES) break
        used += size
        alerts += a
      }
      val body = buildJsonObject {
        put("left", b.items.count { it.seq > effective })
        put("alerts", JsonArray(alerts))
      }
      if (!fits(ctx, body)) throw Refused("unavailable", withG = false)
      val removed = b.items.removeAll { it.seq <= effective }
      val old = b.rings.values.removeAll { now - it.createdAt >= ChatBook.DAY }
      var decided = false
      for (a in alerts) b.rings[a.long("seq")!!]?.let { if (it.ring == null) { it.ring = true; decided = true } }
      if (removed || old || decided) archive.save(b)
      body
    }
  }

  /** `chat.alert` (§ 5.2): per ogni voce vale il primo esito (`shown`, `muted`, `denied`). */
  private fun alert(ctx: Ctx, r: JsonObject): JsonObject {
    val queue = r.str("queue") ?: throw Refused("bad_request")
    val results = (r["results"] as? JsonArray ?: throw Refused("bad_request")).map { e ->
      val o = e as? JsonObject ?: throw Refused("bad_request")
      val seq = o.long("seq") ?: throw Refused("bad_request")
      val result = o.str("result")?.takeIf { it in ALERT_RESULTS } ?: throw Refused("bad_request")
      seq to result
    }
    val b = ctx.book
    if (queue != b.queueId) throw Refused("stale_queue")
    return exit(ctx) {
      var changed = false
      for ((seq, result) in results) b.rings[seq]?.let { if (it.alerted == null) { it.alerted = result; changed = true } }
      if (changed) archive.save(b)
      JsonObject(emptyMap())
    }
  }

  /** `chat.attach` (§ 3.5): la zona è a schermo; ogni chiamata rinnova la scadenza (di serie 60 s, da 1 a 120). */
  private fun attach(ctx: Ctx, r: JsonObject): JsonObject {
    val lease = (r["lease"]?.let { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toLongOrNull() ?: throw Refused("bad_request") } ?: 60L).coerceIn(1, 120)
    val focus = r["focus"]?.let { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw Refused("bad_request") }
    return exit(ctx) {
      attachedUntil = host.now() + lease * 1_000
      this.focus = focus
      buildJsonObject {
        put("live", host.live())
        put("lease", lease)
      }
    }
  }

  private fun detach(ctx: Ctx): JsonObject = exit(ctx) {
    closeAttach()
    JsonObject(emptyMap())
  }

  private fun closeAttach() {
    attachedUntil = 0
    focus = null
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // L'invio (§ 3.1)
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /** Il contenuto di un invio, già controllato: la busta si chiude con [payload]. */
  private class Outgoing(val text: String, val re: ChatTypes.Ref?, val seal: String?) {
    fun payload(mid: String, at: Long): JsonObject = ChatTypes.messaggio(mid, at, text, re, seal)
  }

  /**
   * `chat.send` (§ 1.5, § 3.1) **non aspetta la rete**. L'ordine dei due archivi è quello del contratto, e da F8.126b la
   * busta resta **provvisoria** fino alla fine: (1) la riga del `mid` *in preparazione* nell'archivio della Chat; (2) la
   * busta nella coda in uscita delle persone, col `mid` accanto, ma che lo svuotamento non vede
   * ([PeopleClient.stageChat]); (3) al punto d'uscita la riga *in coda*, salvata, e solo allora la busta diventa
   * spedibile ([PeopleClient.commitStaged]) e si chiede il primo tentativo, fuori dalla chiamata. Se il permesso cambia,
   * se l'archivio non si salva o se la chiamata si interrompe prima, la busta provvisoria se ne va e la riga torna
   * com'era; una riga già *in coda* non si toglie più.
   *
   * Lo stesso `mid` con lo stesso contenuto (l'impronta di `cid` e `body`) ridà lo stato registrato **prima di guardare la
   * rubrica** (il contatto può essere stato tolto nel frattempo); dopo `failed` è **Riprova**: la busta si richiude e
   * torna in coda, con lo stesso ordine. Un contenuto diverso è `mid_reused`, un campo che il contratto non elenca
   * `unsupported`, un testo oltre i tetti o una busta oltre 60 KB `too_large`, un `mid` che non è di 16 byte o una
   * citazione di qualcuno che non è nella conversazione `bad_request`, un `cid` che non è una conversazione a due con un
   * contatto non bloccato `unknown_conversation` (i gruppi sono di M-26).
   *
   * Gli invii passano uno alla volta ([sendMutex]); non aspettano mai un ritiro o uno svuotamento.
   */
  private suspend fun send(ctx: Ctx, r: JsonObject): JsonObject {
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val mid = r.str("mid") ?: throw Refused("bad_request")
    val body = r["body"] as? JsonObject ?: throw Refused("bad_request")
    for (k in r.keys) if (k !in SEND_FIELDS) throw Refused("unsupported")
    if (!ChatTypes.isMid(mid)) throw Refused("bad_request")
    val hash = PampaBase64.encode(PampaCrypto.sha256("$cid|${canonical(body)}".toByteArray()))
    return sendMutex.withLock { sendLocked(ctx, cid, mid, body, hash) }
  }

  private suspend fun sendLocked(ctx: Ctx, cid: String, mid: String, body: JsonObject, hash: String): JsonObject {
    val b = ctx.book
    val found = grants.lock.withLock { b.sends[mid] }
    if (found != null && found.hash != hash) throw Refused("mid_reused")
    val row = if (found != null && found.stage == ChatSend.PREPARING) settlePreparing(ctx, found) else found
    if (row != null && grants.lock.withLock { row.state } != ChatSend.FAILED) {
      // Lo stesso invio ripetuto (una risposta persa): lo stato registrato, senza guardare la rubrica.
      return exit(ctx) { sendReply(row.state ?: ChatSend.QUEUED, row.at) }
    }
    // Un invio nuovo o Riprova: adesso la conversazione, dalla fotografia della rubrica.
    val ids = PeopleChatIds(ctx.people)
    val contact = conversation(ctx.people.snapshot(), ids, cid)
    val out = outgoing(ctx.people, ids, contact, body)
    return if (row == null) {
      val fresh = ChatSend(mid, cid, contact.card.mailbox, hash, host.now())
      queue(ctx, fresh, contact, out, prepare = { b.sends[mid] = fresh }, undo = { b.sends.remove(mid) })
    } else {
      val undo = grants.lock.withLock { row.snapshot() }
      queue(ctx, row, contact, out, prepare = { row.reopen() }, undo = undo)
    }
  }

  /**
   * Una riga rimasta *in preparazione* in questo avvio (una chiamata caduta senza aver potuto pulire): la regola della
   * riconciliazione. Con una busta spedibile va *in coda* (e la voce `status` di un esito già arrivato si dice adesso, con
   * l'avviso a Mail); senza, le buste provvisorie se ne vanno con la riga, e l'invio riparte da capo.
   */
  private fun settlePreparing(ctx: Ctx, row: ChatSend): ChatSend? {
    val committed = row.mid in ctx.people.chatOutbox()
    if (!committed) ctx.people.dropChat(row.mid)
    var notify = emptyList<String>()
    guarded(ctx) {
      if (committed) {
        row.stage = ChatSend.QUEUED
        if (emitStatuses(ctx.book, listOf(row), host.now())) notify = notifiable(ctx.who)
      } else {
        ctx.book.sends.remove(row.mid)
      }
      archive.save(ctx.book)
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return row.takeIf { committed }
  }

  /**
   * I tre passi di un invio nuovo o di Riprova: [prepare] scrive la riga *in preparazione*, la busta entra provvisoria
   * nella coda in uscita, al punto d'uscita la riga va *in coda*, si salva, e la busta diventa spedibile. Qualunque cosa
   * vada storta prima (un permesso cambiato, un salvataggio che non riesce, una chiamata interrotta), la pulizia gira
   * comunque ([NonCancellable]): la busta provvisoria se ne va e [undo] rimette la riga com'era.
   */
  private suspend fun queue(ctx: Ctx, row: ChatSend, contact: Contact, out: Outgoing, prepare: () -> Unit, undo: () -> Unit): JsonObject {
    val b = ctx.book
    guarded(ctx) {
      prepare()
      archive.save(b)
    }
    val staged = ArrayList<String>()
    var promoted = false
    var notify = emptyList<String>()
    val reply = try {
      probe.at(ctx.method, PeopleChatPoint.SEND_PREPARED)
      staged += try {
        ctx.people.stageChat(contact.code, out.payload(row.mid, row.at), row.mid)
      } catch (_: ChatTooLarge) {
        throw Refused("too_large")
      }
      probe.at(ctx.method, PeopleChatPoint.SEND_OUTBOX)
      exit(ctx) {
        row.stage = ChatSend.QUEUED
        // Un esito arrivato mentre la riga era in preparazione si dice adesso.
        val emitted = emitStatuses(b, listOf(row), host.now())
        archive.save(b)
        promoted = true
        ctx.people.commitStaged(staged)
        staged.clear()
        if (emitted) notify = notifiable(ctx.who)
        sendReply(ChatSend.QUEUED, row.at)
      }
    } catch (x: Throwable) {
      withContext(NonCancellable) { abandonSend(ctx, row, staged, promoted, undo) }
      throw x
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return reply
  }

  /**
   * F8.126b · Un invio che non arriva in fondo: le buste provvisorie [staged] se ne vanno; la riga torna com'era se non era
   * ancora *in coda* ([promoted]); se lo era ma la busta non è diventata spedibile, `failed` con `lost` (la regola della
   * riconciliazione: Mail può fare Riprova). Con l'archivio cambiato o buttato (un salvataggio caduto) decide la copia
   * sul disco, alla riconciliazione dopo.
   */
  private fun abandonSend(ctx: Ctx, row: ChatSend, staged: List<String>, promoted: Boolean, undo: () -> Unit) {
    runCatching { ctx.people.dropStaged(staged) }
    var notify = emptyList<String>()
    grants.lock.withLock {
      if (!archive.isOpen(ctx.book)) return@withLock
      runCatching {
        if (!promoted) {
          undo()
          archive.save(ctx.book)
        } else if (row.finalAt == null && row.mid !in ctx.people.chatOutbox()) {
          row.settle(ChatSend.FAILED, "lost", host.now())
          if (emitStatuses(ctx.book, listOf(row), host.now())) notify = notifiable(ctx.who)
          archive.save(ctx.book)
        }
      }
    }
    for (p in notify) runCatching { host.notify(p, ChatWire.What.CHAT) }
  }

  private fun sendReply(state: String, at: Long): JsonObject = buildJsonObject {
    put("state", state)
    put("at", at)
  }

  /** La conversazione a due di [cid] con un contatto accettato e non bloccato: il contatto, o `unknown_conversation`. */
  private fun conversation(snap: PeopleSnapshot, ids: PeopleChatIds, cid: String): Contact =
    snap.contacts.values.firstOrNull { it.accepted && it.card.mailbox !in snap.blocked && ids.directCid(it.card.root) == cid }
      ?: throw Refused("unknown_conversation")

  /**
   * Il corpo nella forma di Mail (§ 1.5): `text`, `re {mid, from}` con `from` = `"me"` o il `pid` della conversazione,
   * `seal {k}`. Nella busta (§ 2.3) `re` diventa `{id, a}` con la casella dell'autore.
   */
  private fun outgoing(people: PeopleClient, ids: PeopleChatIds, contact: Contact, body: JsonObject): Outgoing {
    for (k in body.keys) if (k !in BODY_FIELDS) throw Refused("unsupported")
    val text = body.str("text") ?: throw Refused("bad_request")
    if (ChatTypes.textProblem(text) != null) throw Refused("too_large")
    val re = body["re"]?.let { e ->
      val q = e as? JsonObject ?: throw Refused("bad_request")
      for (k in q.keys) if (k !in QUOTE_FIELDS) throw Refused("unsupported")
      val quoted = q.str("mid")?.takeIf(ChatTypes::isMid) ?: throw Refused("bad_request")
      val author = when (q.str("from") ?: throw Refused("bad_request")) {
        ChatRef.ME -> people.identity().mailbox
        ids.pid(contact.card.root) -> contact.card.mailbox
        else -> throw Refused("bad_request")
      }
      ChatTypes.Ref(quoted, author)
    }
    val seal = body["seal"]?.let { e ->
      val s = e as? JsonObject ?: throw Refused("bad_request")
      for (k in s.keys) if (k != "k") throw Refused("unsupported")
      s.str("k")?.takeIf { it in ChatTypes.SEALS } ?: throw Refused("bad_request")
    }
    return Outgoing(text, re, seal)
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Le letture (§ 3.4)
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /**
   * `chat.read` (§ 1.5, § 3.4): i riferimenti dei messaggi che ho visto adesso, al più [ChatTypes.READ_MAX], ognuno col
   * suo `cid` (obbligatorio, quello della chiamata). Una `letta` all'altra persona per i suoi messaggi, solo con le
   * conferme di lettura accese; una `letta-mia` ai miei altri dispositivi per tutti, sempre (riguarda solo me, § 3.3).
   *
   * F8.126b · Le letture prese si ricordano ([ChatBook.reads]), con lo stato delle conferme di lettura: una chiamata
   * ripetuta dopo una risposta persa non manda niente di nuovo, una dopo un cambio delle conferme sì. Le buste sono provvisorie fino al punto d'uscita, come in `chat.send`, e diventano spedibili dopo
   * che l'archivio ha salvato le letture; le buste delle letture che aspettano la rete hanno un tetto
   * ([READ_ENVELOPES_MAX]). Il raggruppamento («una ogni due secondi»), le copie trattenute e i gruppi sono di M-23, M-24
   * e M-26 (`domande.md`).
   */
  private suspend fun read(ctx: Ctx, r: JsonObject): JsonObject {
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val refs = r["refs"] as? JsonArray ?: throw Refused("bad_request")
    for (k in r.keys) if (k !in READ_FIELDS) throw Refused("unsupported")
    if (refs.size > ChatTypes.READ_MAX) throw Refused("bad_request")
    val ids = PeopleChatIds(ctx.people)
    val contact = conversation(ctx.people.snapshot(), ids, cid)
    val pid = ids.pid(contact.card.root)
    val taken = ArrayList<Pair<String, ChatTypes.ReadRef>>()
    for (e in refs) {
      val ref = e as? JsonObject ?: throw Refused("bad_request")
      for (k in ref.keys) if (k !in REF_FIELDS) throw Refused("unsupported")
      if (ref.str("cid") != cid) throw Refused("bad_request")
      val mid = ref.str("mid")?.takeIf(ChatTypes::isMid) ?: throw Refused("bad_request")
      val from = ref.str("from") ?: throw Refused("bad_request")
      val rr = when (from) {
        ChatRef.ME -> ChatTypes.ReadRef(ChatTypes.ME, mid)
        pid -> ChatTypes.ReadRef(contact.card.mailbox, mid)
        else -> throw Refused("bad_request")
      }
      taken += readKey(cid, from, mid) to rr
    }
    return sendMutex.withLock { readLocked(ctx, contact, taken.distinctBy { it.first }) }
  }

  private suspend fun readLocked(ctx: Ctx, contact: Contact, taken: List<Pair<String, ChatTypes.ReadRef>>): JsonObject {
    val b = ctx.book
    val receipts = grants.lock.withLock { grants.prefs(ctx.who.accountId).receipts }
    // La chiave porta anche le conferme di lettura: una ripetizione dopo una risposta persa (stesse scelte) non manda
    // niente; una lettura dopo che le conferme sono cambiate è un'altra lettura, e la `letta-mia` riparte (B63).
    val mark = if (receipts) "|r" else "|-"
    val fresh = grants.lock.withLock { taken.map { (k, rr) -> k + mark to rr }.filter { it.first !in b.reads } }
    if (fresh.isEmpty()) return exit(ctx) { JsonObject(emptyMap()) }
    val theirs = fresh.map { it.second }.filter { it.a == contact.card.mailbox }.map { it.id }
    val now = host.now()
    val staged = ArrayList<String>()
    var promoted = false
    try {
      if (receipts && theirs.isNotEmpty()) {
        staged += ctx.people.stageChat(contact.code, ChatTypes.letta(ChatTypes.newMid(), now, theirs), null, EnvelopePriority.NORMAL, read = true)
      }
      staged += ctx.people.stageToMyDevices(ChatTypes.lettaMia(ChatTypes.newMid(), now, contact.card.mailbox, fresh.map { it.second }), read = true)
      exit(ctx) {
        for ((k, _) in fresh) b.rememberRead(k, now)
        // F8.126c · Le letture e le loro buste insieme: se lo Store cade prima che le buste siano spedibili, la
        // riconciliazione dimentica anche le letture. Delle letture di prima restano solo quelle con buste ancora
        // provvisorie (una lettura abbandonata che non ha potuto dimenticare).
        val waiting = ctx.people.stagedChat()
        b.pendingReads.removeAll { p -> p.envelopes.none { it in waiting } }
        b.pendingReads += ChatBook.PendingRead(staged.toList(), fresh.map { it.first })
        archive.save(b)
        promoted = true
        ctx.people.commitStaged(staged)
        staged.clear()
      }
    } catch (x: Throwable) {
      withContext(NonCancellable) { abandonRead(ctx, staged, promoted, fresh) }
      throw x
    }
    runCatching { ctx.people.trimReadEnvelopes(READ_ENVELOPES_MAX) }
    return JsonObject(emptyMap())
  }

  /**
   * F8.126b · Una lettura che non arriva in fondo: le buste provvisorie se ne vanno, e le letture non si ricordano.
   * F8.126c: con le letture già scritte ([promoted]) prima si dimenticano le letture, poi si tolgono le buste; se
   * l'archivio non si salva le buste restano provvisorie, e la riconciliazione dimentica le une e toglie le altre
   * ([ChatBook.pendingReads]).
   */
  private fun abandonRead(ctx: Ctx, staged: List<String>, promoted: Boolean, fresh: List<Pair<String, ChatTypes.ReadRef>>) {
    if (promoted && staged.isNotEmpty()) {
      val forgot = grants.lock.withLock {
        archive.isOpen(ctx.book) && runCatching {
          for ((k, _) in fresh) ctx.book.reads.remove(k)
          ctx.book.pendingReads.removeAll { p -> p.envelopes.any { it in staged } }
          archive.save(ctx.book)
        }.isSuccess
      }
      if (!forgot) return
    }
    runCatching { ctx.people.dropStaged(staged) }
  }

  /**
   * Le voci `status` (§ 1.6) delle righe *in coda* che hanno un esito non ancora detto a Mail: `waiting` col motivo (e
   * `until` per il tetto del giorno), `sent`, `failed` col motivo. La stessa voce non si ripete; F8.126b: si confronta la
   * chiave intera ([ChatSend.statusKey]), così un `waiting` che cambia motivo o ora si dice. Dentro la serratura.
   */
  private fun emitStatuses(b: ChatBook, rows: Collection<ChatSend>, now: Long): Boolean {
    var wrote = false
    for (s in rows) {
      val key = s.statusKey() ?: continue
      if (s.stage != ChatSend.QUEUED || key == s.emitted) continue
      val state = s.state ?: continue
      s.emitted = key
      b.enqueue(ChatWire.Kind.STATUS, s.cid, false, buildJsonObject {
        put("mid", s.mid)
        put("state", state)
        if (state != ChatSend.SENT) s.reason?.let { put("reason", it) }
        if (state == ChatSend.WAITING) s.until?.let { put("until", it) }
      }, null, now, options.limits)
      wrote = true
    }
    return wrote
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La riconciliazione e il collegamento alle persone
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /**
   * F8.126b · **Collega il gestore al cliente delle persone** [people], quando lo Store lo crea (anche in un processo
   * svegliato da WorkManager, prima di ogni svuotamento):
   * - gli esiti delle consegne ([deliveries]) in `PeopleClient.chatDeliveries`;
   * - **il guardiano della coda della Chat** in `PeopleClient.chatGuard`: prima del primo svuotamento di ogni avvio rimette
   *   d'accordo i due archivi ([reconcile]), da solo, senza che Mail chiami niente. F8.126c: ogni volta che il cliente lo
   *   chiama la riconciliazione si rifà da capo (dopo una scrittura dello stato non riuscita il disco può avere buste già
   *   date per partite);
   * - l'avviso `people` a chi ha il sì quando la rubrica cambia (un contatto aggiunto, tolto o bloccato, anche da
   *   un'altra app; una richiesta; una verifica): Mail rilegge `chat.contacts` col suo `since`.
   */
  fun attach(people: PeopleClient) {
    people.chatDeliveries = deliveries(people)
    people.peopleChanged = { peopleChanged(people) }
    people.chatGuard = ChatOutboxGuard { p -> sendMutex.withLock { reconcileLocked(p, again = true) } }
  }

  private fun peopleChanged(people: PeopleClient) {
    val notify = try {
      grants.lock.withLock {
        val s = host.session() ?: return
        if (s.people !== people) return
        notifiable(s.who)
      }
    } catch (_: Exception) {
      // F8.126c · Il file dei permessi che adesso non si apre: niente avviso (Mail rilegge la rubrica alla prossima apertura).
      return
    }
    for (p in notify) host.notify(p, AccountProtocol.What.PEOPLE)
  }

  /**
   * **La riconciliazione dei due archivi** (§ 3.1) per l'account e la persona di adesso. La fa il guardiano della coda
   * prima del primo svuotamento ([attach]), e il gestore alla prima chiamata con un archivio nuovo; lo Store può
   * chiamarla anche da sé.
   * - F8.126b: ogni busta **provvisoria** se ne va (nessuna ha passato il punto d'uscita);
   * - un `mid` *in preparazione* senza buste spedibili si cancella (per Mail il messaggio è ancora suo, e lo rimanda);
   *   con le buste va *in coda*;
   * - F8.126b: un `mid` con l'esito finale già scritto (`sent`, `failed`) e la busta ancora in coda (lo Store è caduto
   *   fra l'esito e la busta tolta): la busta se ne va, non riparte;
   * - un `mid` *in coda* senza buste e senza esito finale diventa `failed` con `lost` (Mail può fare Riprova);
   * - una busta con un `mid` che l'archivio non conosce (l'archivio della Chat perso, o un'uscita dall'account) esce
   *   dalla coda in uscita: il messaggio torna di Mail, che lo rimanda sotto i 7 giorni (`domande.md`);
   * - F8.126c: una lettura scritta con le sue buste ancora provvisorie ([ChatBook.pendingReads]: lo Store è caduto fra
   *   i due salvataggi) si dimentica con le buste, e Mail ripetendo `chat.read` la rimanda. Prima si salva l'archivio,
   *   poi si tolgono le buste provvisorie: una caduta fra i due lascia le buste, che la volta dopo si tolgono.
   */
  suspend fun reconcile() {
    val people = host.session()?.people ?: return
    sendMutex.withLock { reconcileLocked(people) }
  }

  /**
   * Dentro [sendMutex]. `false` se adesso non si può (telefono bloccato, account o persona non pronti). F8.126c: [again]
   * (il guardiano della coda) la rifà anche su un archivio già rimesso d'accordo.
   */
  private fun reconcileLocked(people: PeopleClient, again: Boolean = false): Boolean {
    val book = grants.lock.withLock { bookFor(people)?.second } ?: return false
    if (!again && reconciled === book) return true
    val staged = people.stagedChat()
    // Solo le buste spedibili: le provvisorie si tolgono dopo l'archivio (F8.126c).
    val outbox = people.chatOutbox()
    var notify = emptyList<String>()
    val drop = grants.lock.withLock {
      val (who, b) = bookFor(people) ?: return false
      if (b !== book) return false
      val now = host.now()
      // F8.126c · Le letture scritte con buste che non sono mai diventate spedibili: dimenticate, Mail le ripete.
      for (p in b.pendingReads) if (p.envelopes.any { it in staged }) p.keys.forEach { b.reads.remove(it) }
      b.pendingReads.clear()
      val drop = HashSet<String>()
      val rows = b.sends.values.iterator()
      while (rows.hasNext()) {
        val s = rows.next()
        val queued = s.mid in outbox
        if (s.stage == ChatSend.PREPARING) {
          if (!queued) {
            rows.remove()
            continue
          }
          s.stage = ChatSend.QUEUED
        }
        if (s.finalAt != null) {
          if (queued) drop += s.mid
        } else if (!queued) {
          s.settle(ChatSend.FAILED, "lost", now)
        }
      }
      drop += outbox - b.sends.keys
      if (emitStatuses(b, b.sends.values, now)) notify = notifiable(who)
      archive.save(b)
      drop
    }
    people.dropStaged(staged)
    for (mid in drop) people.dropChat(mid)
    reconciled = book
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return true
  }

  /**
   * F8.126 · **Gli esiti delle consegne** di [people] (in `PeopleClient.chatDeliveries`, da [attach]). Ogni esito si
   * scrive nell'archivio della Chat **prima** che la busta esca dalla coda in uscita (§ 3.1), con la voce `status` per
   * Mail. Da un esito finale non si torna indietro. Se l'archivio non si salva, l'errore sale e la busta resta in coda.
   */
  fun deliveries(people: PeopleClient): ChatDeliveryListener = ChatDeliveryListener { outcomes ->
    var notify = emptyList<String>()
    grants.lock.withLock {
      val (who, b) = bookFor(people) ?: return@withLock
      val now = host.now()
      var changed = b.expire(now, options.limits)
      val touched = ArrayList<ChatSend>()
      for (o in outcomes) {
        val s = b.sends[o.mid]?.takeIf { it.to == o.to && it.finalAt == null } ?: continue
        when (o.state) {
          ChatDeliveryOutcome.State.SENT -> s.settle(ChatSend.SENT, null, now)
          ChatDeliveryOutcome.State.FAILED -> s.settle(ChatSend.FAILED, o.reason, now)
          ChatDeliveryOutcome.State.WAITING -> {
            if (s.state == ChatSend.WAITING && s.reason == o.reason && s.until == o.until) continue
            s.state = ChatSend.WAITING
            s.reason = o.reason
            s.until = o.until
          }
        }
        touched += s
        changed = true
      }
      if (emitStatuses(b, touched, now)) notify = notifiable(who)
      if (changed) archive.save(b)
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La ricezione (§ 3.2)
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /**
   * F8.126 · **Ciò che il ritiro porta per la Chat**, per il `PeopleDispatcher` dello Store. Ogni cosa entra nella coda
   * di Mail **ripulita** (§ 1.6), una volta sola (la sua identità, 30 giorni), prima che lo stato del ritiro si salvi
   * (§ 3.2); l'avviso `chat` va a chi ha il sì:
   * - un `messaggio` di un contatto → `message`; senza nessun sì la voce aspetta nella coda e lo Store fa la sua notifica,
   *   **generica** (F8.126b);
   * - una `letta` → `receipt` coi `mid` letti, solo con le conferme di lettura accese (§ 3.4: chi le spegne non le vede);
   * - una `condivisione` o una `risposta` non nascoste → `message` con la card minima, in silenzio: il nome dell'app
   *   dallo Store ([PeopleChatHost.appName]) e un rimando opaco, mai il titolo o il contenuto (che restano all'app);
   * - dai miei altri dispositivi una `copia` → `message` con `from: "me"`, in silenzio, e una `letta-mia` → `read`;
   * - una busta che lo Store non sa aprire → `unknown` visibile; F8.126b: una per uno Store più nuovo → `unknown`
   *   visibile con `minStore`, in silenzio (la notifica «Aggiorna» resta dello Store).
   *
   * F8.126b · Ogni cosa ridà com'è andata ([ChatSinkResult]): con il telefono bloccato, l'account o la persona non pronti
   * o un archivio che non si salva è [ChatSinkResult.NOT_READY], e la cosa resta da smistare. Gruppi (M-26), file (M-25)
   * e il seme dei sigilli (M-41) restano fuori (`domande.md`).
   */
  fun sink(people: PeopleClient): PeopleChatSink = object : PeopleChatSink {
    override fun message(event: PeopleEvent.Message): ChatSinkResult = receive(people, event)
    override fun mine(event: PeopleEvent): ChatSinkResult = receiveMine(people, event)
  }

  private fun receive(people: PeopleClient, e: PeopleEvent.Message): ChatSinkResult {
    if (e.group != null) return ChatSinkResult.SKIPPED
    val contact = people.contact(e.code)?.takeIf { it.accepted } ?: return ChatSinkResult.SKIPPED
    val p = e.payload
    return when (val type = ChatTypes.typeOf(p)) {
      ChatTypes.MESSAGGIO -> {
        if (ChatTypes.problem(p) != null) return ChatSinkResult.SKIPPED
        arrive(people, e.envelope, still = { st -> stillThere(st, contact) }) { ids, _, _ ->
          Arrival(ids.directCid(contact.card.root), ChatWire.Kind.MESSAGE, true, copy(people, contact, p, ids.pid(contact.card.root)), p.long("at"))
        }
      }
      ChatTypes.LETTA -> {
        val mids = (p["ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.takeIf(ChatTypes::isMid) }.orEmpty()
        arrive(people, e.envelope, still = { st -> stillThere(st, contact) }) { ids, _, who ->
          if (mids.isEmpty() || !grants.prefs(who.accountId).receipts) return@arrive null
          Arrival(ids.directCid(contact.card.root), ChatWire.Kind.RECEIPT, false, buildJsonObject {
            put("by", ids.pid(contact.card.root))
            putJsonArray("mids") { mids.forEach { add(JsonPrimitive(it)) } }
          }, p.long("at"))
        }
      }
      ChatTypes.CONDIVISIONE, ChatTypes.RISPOSTA -> {
        val app = p.str("app") ?: return ChatSinkResult.SKIPPED
        val name = host.appName(app) ?: return ChatSinkResult.SKIPPED
        val share = type == ChatTypes.CONDIVISIONE
        // Il rimando punta alla cosa arrivata (mittente e id, come la tiene la posta delle app), mai al suo contenuto.
        val thing = if (share) p.str("id") ?: e.messageId else e.messageId
        // F8.126c · Anche «Non mostrare più» si ricontrolla insieme alla scrittura: lo smistamento ha deciso prima.
        arrive(people, e.envelope, still = { st -> stillThere(st, contact) && "$app|${e.code}" !in st.mutedInApps }) { ids, _, _ ->
          val key = ids.serviceKey(SHARE_SERVICE)
          try {
            Arrival(ids.directCid(contact.card.root), ChatWire.Kind.MESSAGE, false, buildJsonObject {
              put("mid", opaque(key, "mid|${e.envelope}"))
              put("from", ids.pid(contact.card.root))
              putJsonObject("body") {
                put("t", if (share) ChatWire.Body.SHARE else ChatWire.Body.SHARE_REPLY)
                put("app", app)
                put("label", if (share) "Una cosa condivisa da $name" else "Una risposta da $name")
                put("link", opaque(key, "link|${e.code}|$thing"))
              }
            }, null)
          } finally {
            key.fill(0)
          }
        }
      }
      else -> ChatSinkResult.SKIPPED
    }
  }

  private fun receiveMine(people: PeopleClient, e: PeopleEvent): ChatSinkResult = when (e) {
    is PeopleEvent.MyCopy -> {
      val contact = byMailbox(people, e.to)
      val mid = ChatTypes.midOf(e.payload)
      if (e.group != null || ChatTypes.typeOf(e.payload) != ChatTypes.MESSAGGIO || ChatTypes.problem(e.payload) != null || contact == null || mid == null) {
        ChatSinkResult.SKIPPED
      } else {
        arrive(people, "copia|${e.to}|$mid") { ids, _, _ ->
          Arrival(ids.directCid(contact.card.root), ChatWire.Kind.MESSAGE, false, copy(people, contact, e.payload, ChatRef.ME), e.payload.long("at"))
        }
      }
    }
    is PeopleEvent.MyRead -> {
      val contact = byMailbox(people, e.to)
      if (contact == null) {
        ChatSinkResult.SKIPPED
      } else {
        arrive(people, "letta-mia|${e.n}") { ids, _, _ ->
          val me = people.identity().mailbox
          val cid = ids.directCid(contact.card.root)
          val pid = ids.pid(contact.card.root)
          val refs = e.refs.mapNotNull { r ->
            val from = when (r.a) {
              ChatTypes.ME, me -> ChatRef.ME
              contact.card.mailbox -> pid
              else -> return@mapNotNull null
            }
            buildJsonObject { put("cid", cid); put("from", from); put("mid", r.id) }
          }
          if (refs.isEmpty()) null else Arrival(cid, ChatWire.Kind.READ, false, buildJsonObject { put("refs", JsonArray(refs)) }, null)
        }
      }
    }
    is PeopleEvent.Unknown -> {
      // Da me (un mio dispositivo più nuovo) senza conversazione; da uno sconosciuto niente: non si dice chi scrive.
      val mine = e.from == people.persona.identity()?.mailbox
      val contact = if (mine) null else byMailbox(people, e.from)
      if (e.group != null || (!mine && contact == null)) {
        ChatSinkResult.SKIPPED
      } else {
        arrive(people, "unknown|${e.n}|${e.from}|${e.thread}") { ids, _, _ ->
          Arrival(contact?.let { ids.directCid(it.card.root) }, ChatWire.Kind.UNKNOWN, false, buildJsonObject { put("visible", true) }, null)
        }
      }
    }
    // F8.126b · Una busta per uno Store più nuovo: anche Mail la mostra («Aggiorna»), in silenzio; la notifica è dello Store.
    is PeopleEvent.TooNew -> arrive(people, "too-new|${e.n}|${e.minStore}") { _, _, _ ->
      Arrival(null, ChatWire.Kind.UNKNOWN, false, buildJsonObject { put("visible", true); put("minStore", e.minStore) }, null)
    }
    else -> ChatSinkResult.SKIPPED
  }

  private class Arrival(val cid: String?, val kind: String, val notify: Boolean, val fields: JsonObject, val at: Long?)

  /**
   * F8.126c · Il contatto c'è ancora, accettato e non bloccato: l'ultimo controllo prima di scrivere, sullo stato delle
   * persone fermo ([PeopleClient.holding]). Lo smistamento e il gestore l'hanno guardato prima, senza serrature.
   */
  private fun stillThere(st: PeopleState, contact: Contact): Boolean =
    st.contacts[contact.code]?.accepted == true && contact.card.mailbox !in st.blocked

  /**
   * Una voce nella coda di Mail, una volta sola per [identity] (30 giorni), dentro la serratura del permesso; [make] la
   * prepara (o dice di no: `null`, o un contenuto storto). L'avviso `chat` a chi ha il sì, fuori dalla serratura.
   * F8.126b: com'è andata ([ChatSinkResult]); un archivio che non si apre o non si salva è
   * [ChatSinkResult.NOT_READY] (la memoria torna al disco, e la cosa si riscrive al giro dopo).
   *
   * F8.126c · [still]: l'ultimo controllo sullo stato delle persone (il blocco, «Non mostrare più»), fatto **insieme**
   * alla scrittura, dentro la serratura breve delle persone ([PeopleClient.holding]): chi blocca o nasconde passa prima
   * (e la voce non entra, [ChatSinkResult.SKIPPED]) o dopo, mai a metà.
   */
  private fun arrive(
    people: PeopleClient,
    identity: String,
    still: ((PeopleState) -> Boolean)? = null,
    make: (PeopleChatIds, ChatBook, ChatSignIn) -> Arrival?,
  ): ChatSinkResult {
    var notify = emptyList<String>()
    val result = try {
      grants.lock.withLock {
        val (who, b) = bookFor(people) ?: return@withLock ChatSinkResult.NOT_READY
        val now = host.now()
        val key = PampaBase64.encode(PampaCrypto.sha256(identity.toByteArray())).take(22)
        if (b.seen.containsKey(key)) return@withLock if (notifiable(who).isEmpty()) ChatSinkResult.STORE else ChatSinkResult.MAIL
        val a = try {
          make(PeopleChatIds(people), b, who)
        } catch (l: PersonLockedException) {
          throw l
        } catch (x: IOException) {
          // F8.126c · Un file (i permessi, le scelte) che adesso non si legge: si riprova al giro dopo, non si salta.
          throw x
        } catch (_: Exception) {
          null
        }
        if (a == null) return@withLock ChatSinkResult.SKIPPED
        fun write() {
          b.expire(now, options.limits)
          b.seen[key] = now
          b.enqueue(a.kind, a.cid, a.notify, a.fields, a.at, now, options.limits)
          archive.save(b)
        }
        if (still == null) write() else if (!people.holding { st -> still(st).also { ok -> if (ok) write() } }) return@withLock ChatSinkResult.SKIPPED
        notify = notifiable(who)
        if (notify.isEmpty()) ChatSinkResult.STORE else ChatSinkResult.MAIL
      }
    } catch (c: CancellationException) {
      throw c
    } catch (_: Exception) {
      ChatSinkResult.NOT_READY
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return result
  }

  private fun byMailbox(people: PeopleClient, mailbox: String): Contact? =
    people.snapshot().contacts.values.firstOrNull { it.accepted && it.card.mailbox == mailbox }

  /**
   * La copia ripulita di un `messaggio` (§ 1.6): `mid`, `from` (il `pid`, o `"me"` per una copia dei miei
   * dispositivi), `body` con `text`, `re` (`from` come `"me"` o il `pid` dell'altra persona; un autore che non è
   * nessuno dei due resta fuori, col solo `mid`: Mail lo vuole così) e `seal` (solo `k`, e solo un sigillo che Mail sa
   * disegnare). Niente caselle, fili o id di buste. Il seme del sigillo (`seed`) aspetta la sua formula (`domande.md`).
   */
  private fun copy(people: PeopleClient, contact: Contact, p: JsonObject, from: String): JsonObject {
    val pid = PeopleChatIds(people).pid(contact.card.root)
    val me = people.identity().mailbox
    return buildJsonObject {
      put("mid", ChatTypes.midOf(p)!!)
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.TEXT)
        put("text", p.str("text")!!)
        (p["re"] as? JsonObject)?.let { re ->
          putJsonObject("re") {
            put("mid", re.str("id")!!)
            when (re.str("a")) {
              me -> put("from", ChatRef.ME)
              contact.card.mailbox -> put("from", pid)
              else -> Unit
            }
          }
        }
        (p["seal"] as? JsonObject)?.str("k")?.takeIf { it in ChatTypes.SEALS }?.let { k -> putJsonObject("seal") { put("k", k) } }
      }
    }
  }

  /**
   * L'account e l'archivio di adesso, se [people] è il cliente della persona di adesso (account e persona letti insieme).
   * Dentro la serratura del permesso.
   */
  private fun bookFor(people: PeopleClient): Pair<ChatSignIn, ChatBook>? {
    if (host.locked()) return null
    val s = host.session() ?: return null
    if (s.people !== people || !people.persona.exists) return null
    return try {
      s.who to archive.open(s.who, PeopleChatIds(people).persona())
    } catch (_: PersonLockedException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }
  }

  /** I pacchetti col sì per l'account [who], nell'installazione di adesso: l'avviso `chat` va solo a loro (§ 1.7). */
  private fun notifiable(who: ChatSignIn): List<String> =
    grants.granted(who.accountId).filter { (pkg, install) -> host.installedAt(pkg) == install }.keys.toList()

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Per lo Store: il sì dell'utente, le uscite, i suoi `gap`
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  /**
   * L'utente ha detto sì alla Chat per [packageName] (la pagina `chat.request`, M-45), con l'account di adesso: `g`
   * nuovo, e l'avviso `chat` solo a lui. `false` se non c'è un account o il pacchetto non è installato.
   */
  fun grant(packageName: String): Boolean {
    val done = grants.lock.withLock {
      val who = host.session()?.who ?: return false
      val install = host.installedAt(packageName) ?: return false
      grants.give(who, packageName, install)
      true
    }
    if (done) host.notify(packageName, ChatWire.What.CHAT)
    return done
  }

  /** L'utente ha detto no: Mail non richiede da sola. */
  fun deny(packageName: String): Boolean {
    val done = grants.lock.withLock {
      val who = host.session()?.who ?: return false
      val install = host.installedAt(packageName) ?: return false
      grants.deny(who, packageName, install)
      closeAttach()
      true
    }
    if (done) host.notify(packageName, ChatWire.What.CHAT)
    return done
  }

  /**
   * Il sì tolto dalla pagina dell'account nello Store (§ 1.2): nello stesso passo della serratura si chiudono l'aggancio
   * e ciò che stava in memoria. Le voci restano nella coda (30 giorni).
   */
  fun revoke(packageName: String) {
    grants.lock.withLock {
      val who = host.session()?.who ?: return
      grants.revoke(who.accountId, packageName)
      closeAttach()
    }
    host.notify(packageName, ChatWire.What.CHAT)
  }

  /**
   * Uscita dall'account (anche da remoto) o cambio di account: dentro la serratura si chiude ciò che stava in memoria e
   * se ne va la coda di Mail di quell'account. Il sì resta (si ritrova al rientro); F8.126b: il suo `g` no, da subito
   * ([PeopleChatGrants.forgetG]), e le scelte della Chat dell'account restano.
   */
  fun signedOut(accountId: String) {
    grants.lock.withLock {
      closeAttach()
      archive.wipe(accountId)
      // Anche se non si scrive, il `g` cambia comunque al rientro (l'ingresso è nuovo).
      runCatching { grants.forgetG(accountId) }
    }
  }

  /**
   * F8.126 · **«Ricomincia»** (§ 1.4): lo Store ha fatto una persona nuova sullo stesso account e [PeopleChatHost.people]
   * dà già il suo cliente (collegato con [attach]). Dentro la serratura si chiude la zona agganciata; poi l'avviso `chat`
   * a chi ha il sì. Il resto viene da sé: alla chiamata dopo `g` è nuovo (il sì vale per la persona) e la coda è quella
   * della persona nuova, vuota, con le conversazioni in silenzio azzerate; Mail lo vede da `persona` in `chat.hello` e
   * mette da parte l'archivio di prima. F8.126b: le scelte della Chat dell'account (conferme di lettura, «sta
   * scrivendo», presenza, notifiche di Mail) restano.
   */
  fun personaChanged() {
    val notify = grants.lock.withLock {
      val who = host.session()?.who ?: return
      closeAttach()
      notifiable(who)
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
  }

  /**
   * Un `gap` scritto dallo Store per una causa sua (§ 1.6: `no_key`, `too_new`, `device_stale`), nella coda dell'account
   * di adesso, con l'avviso `chat` a chi ha il sì (F8.126b: solo a loro). Non fa niente col telefono bloccato, senza
   * account, persona o archivio: ridà `false`.
   */
  fun recordGap(causes: List<String>, cids: List<String> = emptyList(), from: Long? = null, to: Long? = null, lost: Int? = null): Boolean {
    require(causes.isNotEmpty() && causes.all { it in GAP_CAUSES }) { "causa di gap sconosciuta" }
    var notify = emptyList<String>()
    val written = grants.lock.withLock {
      if (host.locked()) return false
      val s = host.session() ?: return false
      val people = s.people?.takeIf { it.persona.exists } ?: return false
      val persona = try {
        PeopleChatIds(people).persona()
      } catch (_: Exception) {
        return false
      }
      val book = archive.open(s.who, persona)
      book.addGap(causes, null, null, from, to, cids, lost, host.now(), options.limits)
      archive.save(book)
      notify = notifiable(s.who)
      true
    }
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return written
  }

  /** Quante voci aspettano Mail nella coda dell'account di adesso (per la pagina dello Store e per le prove). */
  fun queued(): Int = grants.lock.withLock {
    val s = host.session() ?: return 0
    val people = s.people?.takeIf { it.persona.exists } ?: return 0
    val persona = try {
      PeopleChatIds(people).persona()
    } catch (_: Exception) {
      return 0
    }
    archive.open(s.who, persona).items.size
  }

  companion object {
    /** I metodi che il gestore conosce (oltre a `chat.hello` e `chat.wipe.done`). */
    private val SERVED = setOf(
      ChatWire.SETTINGS, ChatWire.CONTACTS, ChatWire.PULL, ChatWire.ACK, ChatWire.ALERT, ChatWire.SEND, ChatWire.READ, ChatWire.ATTACH,
      ChatWire.DETACH,
    )

    /** I campi che il contratto elenca per `chat.send`, per il corpo e per la citazione (§ 1.5): altri sono `unsupported`. */
    private val SEND_FIELDS = setOf("cid", "mid", "body", "g")
    private val BODY_FIELDS = setOf("text", "re", "seal")
    private val QUOTE_FIELDS = setOf("mid", "from")
    private val READ_FIELDS = setOf("cid", "refs", "g")
    private val REF_FIELDS = setOf("cid", "from", "mid")

    /** La chiave di servizio dei rimandi opachi delle cose condivise (`PeopleChatIds.serviceKey`). */
    private const val SHARE_SERVICE = "chat-share"

    /** Un nome opaco di 16 byte: non si torna indietro senza la chiave dello Store. */
    private fun opaque(key: ByteArray, input: String): String = PampaBase64.encode(PampaCrypto.hmacSha256(key, input.toByteArray()).copyOf(16))

    /** F8.126b · L'impronta di una lettura presa (`cid`, autore, `mid`), per non mandarla due volte. */
    private fun readKey(cid: String, from: String, mid: String): String =
      PampaBase64.encode(PampaCrypto.sha256("$cid|$from|$mid".toByteArray())).take(22)

    /** La forma canonica di un JSON (chiavi in ordine): l'impronta di un contenuto non dipende dall'ordine dei campi. */
    private fun canonical(e: JsonElement): String = when (e) {
      is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { "${JsonPrimitive(it.key)}:${canonical(it.value)}" }
      is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
      else -> e.toString()
    }

    /** Il tetto di un file per Mail: 25 MB del server meno ciò che aggiunge la cifratura a blocchi (§ 3.7, come il finto). */
    const val FILE_LIMIT = 24_900_000L

    /** I membri di un gruppo (§ 3.8). */
    const val GROUP_MEMBERS = 100

    /**
     * F8.126b · Al più quante buste di letture (`letta`, `letta-mia`) aspettano la rete nella coda in uscita: oltre, le
     * più vecchie se ne vanno (una lettura più nuova le copre).
     */
    const val READ_ENVELOPES_MAX = 200

    /**
     * F8.126b · Quello che il provider aggiunge a ogni risposta (`protocol` e `capabilities`, `AccountHostProvider`),
     * contato con tutte le capacità che uno Store può annunciare, più un margine: le pagine e `chat.ack` lo tolgono dai
     * 256 KB.
     */
    private val PROVIDER_EXTRA: Int = 2 * buildJsonObject {
      put("protocol", AccountProtocol.PROTOCOL)
      putJsonArray("capabilities") {
        (AccountProtocol.CAPABILITIES + AccountProtocol.PEOPLE_CAPABILITIES + AccountChatCapabilities.ALL).forEach { add(JsonPrimitive(it)) }
      }
    }.toString().length + 512

    private const val AFTER_PREFIX = "rubrica|"
    private const val CONTACTS_RESERVED = 2_000
    private const val PULL_RESERVED = 1_000
    private const val ACK_RESERVED = 1_000
    private val ALERT_RESULTS = setOf("shown", "muted", "denied")
    private val GAP_CAUSES = setOf("expired", "overflow", "no_key", "too_new", "device_stale", "oversize")

    private fun JsonObject.boolField(k: String): Boolean? = this[k]?.let {
      (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: throw Refused("bad_request")
    }
  }
}
