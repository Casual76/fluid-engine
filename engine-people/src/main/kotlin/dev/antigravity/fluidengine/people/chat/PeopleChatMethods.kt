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
import dev.antigravity.fluidengine.people.GroupInvite
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleSnapshot
import dev.antigravity.fluidengine.people.PeopleState
import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.crypto.ChatTooLarge
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.groups.GroupContent
import dev.antigravity.fluidengine.people.groups.GroupFact
import dev.antigravity.fluidengine.people.groups.GroupLimits
import dev.antigravity.fluidengine.people.groups.GroupView
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import dev.antigravity.fluidengine.people.store.PeopleChatSink
import dev.antigravity.fluidengine.people.store.SealChatSink
import java.io.IOException
import java.lang.ref.WeakReference
import kotlin.concurrent.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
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
  /**
   * F8.132 · Passo 5 · **L'interruttore locale dei gruppi** (capacità `chat.groups`, M-26; Domanda 2 di Alessio: nessun
   * flag remoto). Spento di serie, quindi spento in produzione; le prove lo accendono. Lo Store lo accende insieme a una
   * sua versione nuova (Passo 8): allora annuncia `chat.groups` e serve i metodi `chat.group.*`.
   */
  val groups: Boolean = false,
  val seals: Boolean = false,
) {
  // Le firme JVM originali (compresi i ponti dei parametri di default) sono usate dai client già compilati. R36: nascoste
  // al sorgente con `DeprecationLevel.HIDDEN` invece dell'annotazione interna `LowPriorityInOverloadResolution`: il
  // sorgente vede solo il costruttore e la `copy` con `seals`, i binari trovano ancora le firme a quattro argomenti.
  @Deprecated("La firma della R35, per i binari già compilati: usa il costruttore con seals", level = DeprecationLevel.HIDDEN)
  constructor(
    contract: IntRange = 1..1,
    types: IntRange = 1..1,
    limits: PeopleChatLimits = PeopleChatLimits(),
    groups: Boolean = false,
  ) : this(contract, types, limits, groups, false)

  @Deprecated("La firma della R35, per i binari già compilati: usa copy con seals", level = DeprecationLevel.HIDDEN)
  fun copy(
    contract: IntRange = this.contract,
    types: IntRange = this.types,
    limits: PeopleChatLimits = this.limits,
    groups: Boolean = this.groups,
  ): PeopleChatOptions = PeopleChatOptions(contract, types, limits, groups, seals)
}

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
 * Annuncia la capacità `chat` e risponde a `chat.hello`, `chat.settings`, `chat.contacts`, `chat.pull`, `chat.ack`,
 * `chat.alert`, `chat.send`, `chat.read`, `chat.attach`, `chat.detach` e `chat.wipe.done`. F8.132 · Passo 5: con
 * l'interruttore locale acceso ([PeopleChatOptions.groups]) anche `chat.groups`, coi metodi `chat.group.*`, i gruppi in
 * `chat.contacts`, le voci `group` e i messaggi di gruppo (il motore dei gruppi si collega con [attachGroups]). F8.115
 * (M-41): con [PeopleChatOptions.seals] acceso anche `chat.seal`, coi metodi `chat.seal.*`, `sealed` in `chat.contacts`,
 * gli invii chiusi col sigillo attivo (o `needs_word`, `not_ready`) e le voci `seal` nella coda di Mail (il rito della
 * persona si collega con [attachSeals]). Le altre capacità figlie (file, «sta scrivendo», copia della Chat) restano
 * spente: sono di altre richieste.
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

  override val capabilities: Set<String> = buildSet {
    add(AccountChatCapabilities.CHAT)
    if (options.groups) add(AccountChatCapabilities.GROUPS)
    if (options.seals) add(AccountChatCapabilities.SEAL)
  }

  // ── La memoria: si perde quando lo Store riparte ────────────────────────────────────────────────────────────────
  @Volatile private var attachedUntil = 0L
  @Volatile private var focus: String? = null

  /**
   * Gli invii, le letture e la riconciliazione passano uno alla volta (§ 3.1). Mai preso dentro la serratura del
   * permesso. Chi mette buste provvisorie nella coda in uscita lo tiene fino al punto d'uscita: la riconciliazione, che
   * lo prende anche lei, può buttare tutte le buste provvisorie che trova.
   */
  private val sendMutex = Mutex()

  /**
   * F8.132 · Passo 5 · Un `chat.group.create` alla volta (lo stesso `op` non crea due gruppi). Non è [sendMutex]: creare
   * parla con la rete e svuota la coda, e il guardiano della coda prende [sendMutex] prima del primo svuotamento.
   */
  private val createMutex = Mutex()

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
      in GROUP_METHODS -> if (options.groups) call(caller, method, r) else refuse("unknown_method")
      in SEAL_METHODS -> if (options.seals) call(caller, method, r) else refuse("unknown_method")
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
        ChatWire.PULL -> {
          sealsOf(ctx.people)?.let { deliverSealNotices(ctx.people, it) }
          pull(ctx, r)
        }
        ChatWire.ACK -> ack(ctx, r)
        ChatWire.ALERT -> alert(ctx, r)
        ChatWire.SEND -> send(ctx, r)
        ChatWire.READ -> read(ctx, r)
        ChatWire.ATTACH -> attach(ctx, r)
        ChatWire.DETACH -> detach(ctx)
        ChatWire.GROUP_CREATE -> groupCreate(ctx, r)
        ChatWire.GROUP_INVITE -> groupInvite(ctx, r)
        ChatWire.GROUP_QR -> groupQr(ctx, r)
        ChatWire.GROUP_JOIN -> groupJoin(ctx, r)
        ChatWire.GROUP_PENDING -> groupPending(ctx, r)
        ChatWire.GROUP_APPROVE, ChatWire.GROUP_REMOVE, ChatWire.GROUP_ADMIN, ChatWire.GROUP_PROTECT, ChatWire.GROUP_RENAME -> groupChange(ctx, method, r)
        ChatWire.GROUP_LEAVE -> groupLeave(ctx, r)
        in SEAL_METHODS -> sealCall(ctx, method, r)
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
    if (people !== ctx.people || persona != ctx.persona) throw StaleAtExit()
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
   * Niente codice `PMP-`, casella, scheda o chiave: solo `pid`, nome, iniziali, minerale, verifica e blocco. `how` e
   * `notice` aspettano i valori fissati nel contratto (`domande.md`). F8.132 · Passo 5: con `chat.groups` acceso vengono
   * dopo le persone i gruppi in cui sono ([groupJson]), in ordine di `cid`, nella stessa fila di pagine; spenti, la lista
   * è vuota.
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
    val persons = snap.contacts.values.filter { it.accepted }
      .map { personJson(ids, people, snap.blocked, it) }
      .sortedBy { it.str("pid") }
    val groups = groupsOf(people)?.let { gr -> grants.lock.withLock { groupsJson(gr, ids, people, ctx.book) } }.orEmpty()
    // Le persone (chiave `p|pid`) e poi i gruppi (`q|cid`): una fila sola, a pagine.
    val entries = persons.map { "p|" + it.str("pid") to it } + groups.map { "q|" + it.str("cid") to it }
    val requests = snap.requests.size
    // Senza gruppi l'impronta è quella di prima di F8.132: `version` non cambia per chi non li usa.
    val digest = if (groups.isEmpty()) {
      PampaBase64.encode(PampaCrypto.sha256(JsonArray(persons).toString().toByteArray(), "|$requests".toByteArray()))
    } else {
      PampaBase64.encode(PampaCrypto.sha256(JsonArray(persons).toString().toByteArray(), "|$requests".toByteArray(), JsonArray(groups).toString().toByteArray()))
    }
    val start = if (after == null) 0 else entries.indexOfFirst { it.first > after }.let { if (it < 0) entries.size else it }
    val page = ArrayList<Pair<String, JsonObject>>()
    var used = CONTACTS_RESERVED + PROVIDER_EXTRA
    var i = start
    while (i < entries.size && page.size < ChatWire.PAGE_ITEMS) {
      val size = ChatWire.itemBytes(entries[i].second)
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
          put("people", JsonArray(page.filter { it.first.startsWith("p|") }.map { it.second }))
          put("groups", JsonArray(page.filter { it.first.startsWith("q|") }.map { it.second }))
          putJsonObject("requests") { put("count", requests) }
          put("more", i < entries.size)
          if (i < entries.size) put("after", PampaBase64.encode((AFTER_PREFIX + page.last().first).toByteArray()))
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
    put("sealed", sealsOf(people)?.stateOf(ids.directCid(c.card.root)) == PeopleChatSeals.ACTIVE)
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
    val reply = sendMutex.withLock { sendLocked(ctx, cid, mid, body, hash) }
    sealsOf(ctx.people)?.let {
      try {
        deliverSealNotices(ctx.people, it)
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        // R36 · L'invio è già in coda: una voce che non si conferma (il file del rito che non si scrive, anche
        // `PersonLockedException`) non lo fa fallire. La voce resta nel file del rito e si riprova al prossimo pull.
      }
      it.flushAfterChat()
    }
    return reply
  }

  private suspend fun sendLocked(ctx: Ctx, cid: String, mid: String, body: JsonObject, hash: String): JsonObject {
    val b = ctx.book
    val found = grants.lock.withLock { b.sends[mid] }
    if (found != null && found.hash != hash) throw Refused("mid_reused")
    val row = if (found != null && found.stage == ChatSend.PREPARING) settlePreparing(ctx, found) else found
    // F8.132 · Passo 5 · In un gruppo Riprova vale anche dopo `partial`: riparte solo per chi non l'ha avuto.
    if (row != null && grants.lock.withLock { !(row.state == ChatSend.FAILED || (row.group && row.state == ChatSend.PARTIAL)) }) {
      // Lo stesso invio ripetuto (una risposta persa): lo stato registrato, senza guardare la rubrica.
      return exit(ctx) { sendReply(row.state ?: ChatSend.QUEUED, row.at) }
    }
    // Un invio nuovo o Riprova: adesso la conversazione, dalla fotografia della rubrica.
    val ids = PeopleChatIds(ctx.people)
    groupsOf(ctx.people)?.let { gr ->
      findGroup(gr, ids, cid)?.let { (g, v) -> return sendGroup(ctx, gr, ids, g, v, cid, mid, body, hash, row) }
    }
    val contact = conversation(ctx.people.snapshot(), ids, cid)
    val out = outgoing(ctx.people, ids, contact, body)
    val seals = if (options.seals) sealsOf(ctx.people) ?: throw Refused("unavailable") else null
    var preparedFor: SendCheck = SendCheck.Open
    val stage = { r: ChatSend ->
      guarded(ctx) {
        try {
          preparedFor = seals?.sendCheck(cid) ?: SendCheck.Open
          val inner = out.payload(r.mid, r.at)
          val payload = when (preparedFor) {
            SendCheck.Open -> inner
            is SendCheck.Sealed -> requireNotNull(seals).sealOutgoing(cid, inner)
            SendCheck.NeedsWord -> throw Refused("needs_word")
            SendCheck.Waiting -> throw Refused("not_ready")
          }
          listOf(ctx.people.stageChat(contact.code, payload, r.mid))
        } catch (_: ChatTooLarge) {
          throw Refused("too_large")
        } catch (e: PeopleChatSeals.Refused) {
          throw Refused(e.reason)
        }
      }
    }
    val validate = {
      if (seals != null && (sealsOf(ctx.people) !== seals || seals.sendCheck(cid) != preparedFor)) {
        throw Refused("not_ready")
      }
    }
    return if (row == null) {
      val fresh = ChatSend(mid, cid, contact.card.mailbox, hash, host.now())
      queue(ctx, fresh, { stage(fresh) }, prepare = { b.sends[mid] = fresh }, undo = { b.sends.remove(mid) }, validate = validate)
    } else {
      val undo = grants.lock.withLock { row.snapshot() }
      queue(ctx, row, { stage(row) }, prepare = { row.reopen() }, undo = undo, validate = validate)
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
  private suspend fun queue(
    ctx: Ctx, row: ChatSend, stage: () -> List<String>, prepare: () -> Unit, undo: () -> Unit,
    validate: () -> Unit = {},
  ): JsonObject {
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
      staged += stage()
      probe.at(ctx.method, PeopleChatPoint.SEND_OUTBOX)
      exit(ctx) {
        validate()
        row.stage = ChatSend.QUEUED
        // F8.132 · Un gruppo: lo stato si rifà dai destinatari (senza nessun altro nel gruppo è subito `sent`).
        if (row.group) row.settleGroup(host.now())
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
          lose(row, host.now())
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
        // F8.132 · Passo 5 · In un gruppo, i numeri per destinatario (§ 1.6): chi è tolto non conta.
        if (s.group) {
          val c = s.counts()
          putJsonObject("to") { put("total", c[0]); put("accepted", c[1]); put("waiting", c[2]); put("failed", c[3]) }
        }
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
    grants.lock.withLock {
      synchronized(people.chatAttachments) {
        val attached = people.chatAttachments.getOrPut(this) { Attachment() }
        val delivery = deliveries(people)
        val changed = { peopleChanged(people) }
        val guard = ChatOutboxGuard { p -> sendMutex.withLock { reconcileLocked(p, again = true) } }
        attached.delivery = delivery
        attached.changed = changed
        attached.guard = guard
        people.chatDeliveries = delivery
        people.peopleChanged = changed
        people.chatGuard = guard
      }
    }
  }

  /** Stacca i motori e i callback installati su questo cliente. */
  fun detach(people: PeopleClient) {
    grants.lock.withLock {
      synchronized(people.chatAttachments) {
        val attached = people.chatAttachments.remove(this) ?: return
        attached.seals?.archiveNotices = null
        if (people.chatDeliveries === attached.delivery) people.chatDeliveries = null
        if (people.peopleChanged === attached.changed) people.peopleChanged = null
        if (people.chatGuard === attached.guard) people.chatGuard = null
      }
    }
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
    // F8.132b · Neon M6: in un gruppo, per destinatario. F8.132e · Sol C3: con le buste date per perse viste insieme.
    val (outboxTo, seenLost) = people.chatOutboxAndLost()
    val gr = groupsOf(people)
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
        } else if (!queued && s.rcpt == null) {
          lose(s, now)
        } else {
          // F8.132b · Neon M6: un destinatario ancora in attesa senza la sua busta: annullato se non è più nel gruppo,
          // altrimenti `failed` con `lost` (Mail può fare Riprova). F8.132c · Sol M6a: anche quando è sparita l'ultima
          // busta dell'invio, e con il gruppo tolto (sono uscito, o tolto) tutte le consegne in attesa si annullano.
          val rc = s.rcpt
          if (rc != null) {
            val left = outboxTo[s.mid].orEmpty()
            val view = gr?.view(s.to)
            val out = view?.removed == true
            val inside = view?.takeIf { !it.removed }?.members?.mapTo(HashSet()) { it.mailbox }
            var cut = false
            for (x in rc.values) {
              if ((x.phase != ChatRcpt.PENDING && x.phase != ChatRcpt.WAITING) || x.to in left) continue
              x.phase = if (out || (inside != null && x.to !in inside)) ChatRcpt.CANCELLED else ChatRcpt.FAILED
              x.reason = if (x.phase == ChatRcpt.FAILED) "lost" else null
              x.until = null
              cut = true
            }
            if (cut) s.settleGroup(now)
          }
        }
      }
      drop += outbox - b.sends.keys
      if (emitStatuses(b, b.sends.values, now)) notify = notifiable(who)
      archive.save(b)
      // F8.132e · Sol C3, Neon § 3: le buste perse viste qui sono chiuse e salvate; escono prima che Riprova (che aspetta
      // [sendMutex]) possa riaprire i loro destinatari, così nessun drenaggio dopo le segnala di nuovo.
      people.dropLostGroup(seenLost)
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
        val g = b.sends[o.mid]?.takeIf { it.group }
        if (g != null) {
          // F8.132e · Sol C3, Neon § 3: un vecchio `lost` non chiude Riprova, né a metà (la riga in preparazione) né dopo
          // (la busta nuova già in coda). Serrature nell'ordine solito: il permesso, poi la serratura breve del cliente.
          if (o.state == ChatDeliveryOutcome.State.FAILED && o.reason == "lost" && (g.stage == ChatSend.PREPARING || people.hasQueuedChat(o.mid, o.to))) continue
          if (deliveredTo(g, o, now)) {
            touched += g
            changed = true
          }
          continue
        }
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
   * o un archivio che non si salva è [ChatSinkResult.NOT_READY], e la cosa resta da smistare.
   *
   * F8.132 · Con [PeopleChatOptions.groups] entrano anche i `messaggio` dei gruppi (M-26) di cui sono membro: tenuti da
   * parte se sono tolto da confermare, [ChatSinkResult.NOT_READY] durante una ripresa. F8.115 · Con
   * [PeopleChatOptions.seals] i `messaggio`, i `sigillato` e le buste del rito passano prima dal rito della persona
   * (M-41, [attachSeals]): le sue voci `seal` entrano nella coda, un messaggio in chiaro dove la chat è sigillata porta
   * `unsealed` («arrivato senza sigillo»), un `sigillato` va a Mail chiuso, e dopo lo smistamento le buste del rito
   * partono ([SealChatSink.flushSeals]). Restano fuori i file (M-25) e il seme dei sigilli (`domande.md`).
   */
  fun sink(people: PeopleClient): PeopleChatSink = object : SealChatSink {
    override val sealsEnabled: Boolean get() = options.seals
    override fun message(event: PeopleEvent.Message): ChatSinkResult = receive(people, event)
    override fun mine(event: PeopleEvent): ChatSinkResult = receiveMine(people, event)
    override suspend fun flushSeals() {
      sealsOf(people)?.flushAfterChat()
    }
  }

  private fun receive(people: PeopleClient, e: PeopleEvent.Message): ChatSinkResult {
    if (e.group != null) return receiveGroup(people, e)
    val contact = people.contact(e.code)?.takeIf { it.accepted && it.card.mailbox == e.from } ?: return ChatSinkResult.SKIPPED
    val p = e.payload
    val type = ChatTypes.typeOf(p)
    val unsealed = if (options.seals && (type == ChatTypes.MESSAGGIO || type in ChatTypes.SEAL_TYPES)) {
      receiveSeal(people, e) ?: return ChatSinkResult.NOT_READY
    } else false
    return when (type) {
      ChatTypes.MESSAGGIO, ChatTypes.SIGILLATO -> {
        if (ChatTypes.problem(p, seals = options.seals) != null) return ChatSinkResult.SKIPPED
        arrive(people, e.envelope, still = { st -> stillThere(st, contact) }) { ids, _, _ ->
          val fields = copy(people, contact, p, ids.pid(contact.card.root), unsealed)
          Arrival(ids.directCid(contact.card.root), ChatWire.Kind.MESSAGE, true, fields, p.long("at"))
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
      val type = ChatTypes.typeOf(e.payload)
      if (e.group != null || contact == null || mid == null || ChatTypes.problem(e.payload, seals = options.seals) != null) {
        ChatSinkResult.SKIPPED
      } else {
        val unsealed = if (options.seals && (type == ChatTypes.MESSAGGIO || type in ChatTypes.SEAL_TYPES)) receiveSeal(people, e) else false
        when {
          unsealed == null -> ChatSinkResult.NOT_READY
          type == ChatTypes.MESSAGGIO || type == ChatTypes.SIGILLATO -> arrive(people, "copia|${e.to}|$mid") { ids, _, _ ->
            val fields = copy(people, contact, e.payload, ChatRef.ME, unsealed)
            Arrival(ids.directCid(contact.card.root), ChatWire.Kind.MESSAGE, false, fields, e.payload.long("at"))
          }
          else -> ChatSinkResult.SKIPPED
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

  /** [hold]: F8.132 · Passo 6 · il gruppo da cui sono tolto da confermare: la voce si tiene da parte, senza avvisi. */
  private class Arrival(val cid: String?, val kind: String, val notify: Boolean, val fields: JsonObject, val at: Long?, val hold: String? = null)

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
          val h = a.hold
          if (h != null) b.hold(h, ChatBook.Held(a.kind, a.cid, a.notify, a.fields, a.at)) else b.enqueue(a.kind, a.cid, a.notify, a.fields, a.at, now, options.limits)
          archive.save(b)
        }
        if (still == null) write() else if (!people.holding { st -> still(st).also { ok -> if (ok) write() } }) return@withLock ChatSinkResult.SKIPPED
        if (a.hold != null) return@withLock ChatSinkResult.STORE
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
  private fun copy(people: PeopleClient, contact: Contact, p: JsonObject, from: String, unsealed: Boolean = false): JsonObject {
    if (ChatTypes.typeOf(p) == ChatTypes.SIGILLATO) return buildJsonObject {
      put("mid", ChatTypes.midOf(p)!!)
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.SEALED)
        put("s", p.str("s")!!)
        put("k", p.str("k")!!)
        put("c", p.str("c")!!)
      }
    }
    val pid = PeopleChatIds(people).pid(contact.card.root)
    val me = people.identity().mailbox
    return buildJsonObject {
      put("mid", ChatTypes.midOf(p)!!)
      put("from", from)
      if (unsealed) put("unsealed", true)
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

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // I gruppi (capacità `chat.groups`, M-26) · F8.132 Passo 5
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  // L'attachment appartiene al cliente. Il gestore non tiene vivo un cliente che lo Store ha già sostituito.
  internal class Attachment(
    var groups: PeopleGroups? = null,
    var seals: PeopleChatSeals? = null,
    var delivery: ChatDeliveryListener? = null,
    var changed: (() -> Unit)? = null,
    var guard: ChatOutboxGuard? = null,
  )

  /** Collega il motore dei gruppi usato con [PeopleChatOptions.groups]. */
  fun attachGroups(people: PeopleClient, groups: PeopleGroups) {
    synchronized(people.chatAttachments) {
      people.chatAttachments.getOrPut(this) { Attachment() }.groups = groups
    }
  }

  /** Collega i sigilli della persona. Il cliente deve ricevere queste buste mediante PeopleConfig.chatSeals. */
  fun attachSeals(people: PeopleClient, seals: PeopleChatSeals) {
    grants.lock.withLock {
      synchronized(people.chatAttachments) {
        val attached = people.chatAttachments.getOrPut(this) { Attachment() }
        attached.seals?.archiveNotices = null
        attached.seals = seals
        if (options.seals) {
          val handler = WeakReference(this)
          seals.archiveNotices = { handler.get()?.deliverSealNotices(people, seals) }
        }
      }
    }
  }

  private fun groupsOf(people: PeopleClient): PeopleGroups? = if (options.groups) {
    synchronized(people.chatAttachments) { people.chatAttachments[this]?.groups }
  } else null

  private fun sealsOf(people: PeopleClient): PeopleChatSeals? = if (options.seals) {
    synchronized(people.chatAttachments) { people.chatAttachments[this]?.seals }
  } else null

  private suspend fun sealCall(ctx: Ctx, method: String, r: JsonObject): JsonObject {
    val seals = guarded(ctx) { sealsOf(ctx.people) ?: throw Refused("unavailable") }
    val access = object : PeopleChatSeals.Access {
      override fun <T> guarded(atExit: Boolean, block: () -> T): T {
        val checkAttachment = {
          if (sealsOf(ctx.people) !== seals) throw StaleAtExit()
          block()
        }
        return if (atExit) exit(ctx, checkAttachment) else this@PeopleChatMethods.guarded(ctx, checkAttachment)
      }
    }
    val response = seals.handle(method, r, access)
    deliverSealNotices(ctx.people, seals)
    return access.guarded(false) {
      if ((response["ok"] as? JsonPrimitive)?.booleanOrNull != true) throw Refused(response.str("reason") ?: "unavailable")
      JsonObject(response - "ok")
    }
  }

  private fun receiveSeal(people: PeopleClient, event: PeopleEvent): Boolean? {
    val (seals, unsealed) = grants.lock.withLock {
      if (bookFor(people) == null) return null
      val engine = sealsOf(people) ?: return null
      engine to engine.receiveLocally(event)
    }
    return unsealed.takeIf { deliverSealNotices(people, seals) }
  }

  private fun deliverSealNotices(people: PeopleClient, seals: PeopleChatSeals): Boolean {
    for ((id, n) in seals.pendingNotices()) {
      val result = arrive(people, "seal|$id") { _, _, _ ->
        if (sealsOf(people) !== seals) throw IOException("motore dei sigilli staccato")
        Arrival(n.cid, ChatWire.Kind.SEAL, n.notify, buildJsonObject {
          put("event", n.event)
          if (n.s.isNotEmpty()) put("s", n.s)
          n.sd?.let { put("sd", it) }
        }, null)
      }
      if (result == ChatSinkResult.NOT_READY) return false
      grants.lock.withLock {
        if (sealsOf(people) !== seals) return false
        // R36 · rev-r36-a-opus-01 · La voce è già nella coda di Mail: se la sua conferma non si scrive (il file del rito
        // con la classe della persona chiusa, `PersonLockedException`) non è un fallimento di chi ha chiamato (`chat.send`,
        // un'operazione `seal.*` già salvata, la ricezione): la voce resta da confermare e si riprova al prossimo pull,
        // dove la coda di Mail scarta il doppione. Come `flushAfterChat`, l'annullo della coroutine passa sempre.
        try {
          seals.acknowledgeNotice(id)
        } catch (c: CancellationException) {
          throw c
        } catch (_: Exception) {
          return false
        }
      }
    }
    return true
  }

  private fun engine(ctx: Ctx): PeopleGroups = groupsOf(ctx.people) ?: throw Refused("unavailable")

  /** Il `pid` di una radice in base64, come la tengono i membri del gruppo. */
  private fun pidOf(ids: PeopleChatIds, root: String): String = ids.pid(PampaBase64.decode(root))

  /** Il gruppo di [cid] in cui sono (un atto valido, non tolto): l'id del motore e la sua vista, o `null`. */
  private fun findGroup(gr: PeopleGroups, ids: PeopleChatIds, cid: String): Pair<String, GroupView>? {
    for (g in gr.groups()) {
      if (ids.groupCid(g) != cid) continue
      val v = gr.view(g)?.takeIf { it.r > 0 && !it.removed } ?: return null
      return g to v
    }
    return null
  }

  private fun activeGroup(gr: PeopleGroups, ids: PeopleChatIds, cid: String): Pair<String, GroupView> =
    findGroup(gr, ids, cid) ?: throw Refused("unknown_conversation")

  /** I gruppi della rubrica di Mail (§ 1.5), in ordine di `cid`. Dentro la serratura del permesso. */
  private fun groupsJson(gr: PeopleGroups, ids: PeopleChatIds, people: PeopleClient, b: ChatBook): List<JsonObject> {
    val me = people.identity().mailbox
    val names = people.snapshot().contacts.values.filter { it.accepted }.associate { it.card.mailbox to it.name }
    val now = host.now()
    // F8.132 · Passo 6 · Anche i gruppi da cui sono tolto da confermare, con `removed` e `until` (§ 1.5, § 3.8 punto 9).
    return gr.listed().mapNotNull { g -> gr.view(g)?.takeIf { it.r > 0 && (!it.removed || it.removedUntil != null) }?.let { groupJson(gr, ids, g, it, me, names, b, now) } }
      .sortedBy { it.str("cid") }
  }

  /**
   * Un gruppo per Mail: `cid`, nome, amministratori e protetto (`pid`), i membri io escluso in ordine d'ingresso (nome,
   * minerale, da quando, `gone`), `rev`, `iAdmin`, `managing` e, quando lo Store ha smesso di scrivere, `writing`.
   */
  private fun groupJson(gr: PeopleGroups, ids: PeopleChatIds, g: String, v: GroupView, me: String, names: Map<String, String>, b: ChatBook, now: Long): JsonObject {
    val pids = v.members.associate { it.mailbox to pidOf(ids, it.root) }
    return buildJsonObject {
      put("cid", ids.groupCid(g))
      put("name", v.name)
      putJsonArray("admins") { for (a in v.admins) pids[a]?.let { add(JsonPrimitive(it)) } }
      v.pr?.let { pids[it] }?.let { put("protected", it) }
      putJsonArray("members") {
        for (m in v.members.sortedBy { it.n }) {
          if (m.mailbox == me) continue
          add(
            buildJsonObject {
              put("pid", pids.getValue(m.mailbox))
              put("name", names[m.mailbox] ?: m.name)
              if (m.mineral.isNotEmpty()) put("mineral", m.mineral)
              put("since", m.since)
              // F8.132 · Passo 6 · `gone`: la casella vista chiusa in due giorni diversi (§ 3.8 punto 4 bis).
              if (gr.isGone(m.mailbox)) put("gone", true)
            },
          )
        }
      }
      put("rev", v.rev)
      put("iAdmin", me in v.admins)
      put("managing", managingJson(v))
      writingJson(v, pids)?.let { put("writing", it) }
      v.removedUntil?.let { u -> putJsonObject("removed") { put("until", b.groupUntil[g] ?: hostTime(gr, u, now)) } }
    }
  }

  /** F8.132 · Passo 6 · Un'ora del motore dei gruppi nell'ora dello Store (le due vanno insieme; nelle prove no). */
  private fun hostTime(gr: PeopleGroups, t: Long, now: Long): Long = t - gr.now() + now

  /**
   * `managing` (§ 1.5): il mio ingresso da confermare è `waiting` con `confirm`; `since` solo dove il contratto lo chiede
   * (`admins`, e `sync` della Domanda 1). Uno stato che il contratto non conosce si dice `ok`.
   */
  private fun managingJson(v: GroupView): JsonObject = buildJsonObject {
    if (v.toConfirm) {
      put("state", "waiting")
      put("why", "confirm")
      return@buildJsonObject
    }
    val state = v.managing.takeIf { it in MANAGING_STATES } ?: "ok"
    put("state", state)
    if (state == "ok") return@buildJsonObject
    val why = v.why?.takeIf { it in MANAGING_WHY }
    val since = v.managingSince
    if ((why == "sync" || why == "admins") && since != null) put("since", since)
    why?.let { put("why", it) }
  }

  /**
   * F8.132 · Domanda 1 · `writing`: lo Store ha smesso di scrivere nel gruppo. La fila chiusa è `stopped` con
   * `read_only`; il mio ingresso da confermare è `paused` con `join` e chi conferma (`who`). `null` quando scrive.
   */
  private fun writingJson(v: GroupView, pids: Map<String, String>): JsonObject? = when {
    // F8.132 · Passo 7 · Anche la via (B) che non passa: il gruppo si legge soltanto (§ 3.8 punto 17 bis).
    v.closed || v.readOnly -> buildJsonObject { put("state", "stopped"); put("why", "read_only") }
    v.toConfirm -> buildJsonObject {
      put("state", "paused")
      put("why", "join")
      v.confirmBy?.let { pids[it] }?.let { put("who", it) }
      // F8.132b · Neon M7: da quando aspetta.
      v.confirmSince?.let { put("since", it) }
    }
    // F8.132 · Passo 7 · Da confermare con la via (B), uno `scartato` o lo `st` di un compagno mi hanno fermato. F8.132b ·
    // Sol B2, Neon B3: anche la ripresa in sospeso (da qui non parte niente finché non arrivano i pacchetti).
    v.writingPaused || v.syncing -> buildJsonObject { put("state", "paused"); put("why", "confirm") }
    else -> null
  }

  /**
   * `chat.group.create` (§ 1.5): il gruppo nuovo, di cui sono l'unico membro, amministratore e protetto. Lo stesso `op`
   * col nome uguale ridà lo stesso `cid`, con un nome diverso è `bad_request`. È il solo metodo della Chat che parla con
   * la rete dentro la chiamata: il motore fa nascere la fila subito, e senza rete il primo atto aspetta nell'archivio e
   * riparte uguale.
   */
  private suspend fun groupCreate(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val op = r.str("op")?.takeIf(ChatTypes::isMid) ?: throw Refused("bad_request")
    val name = r.str("name")?.takeIf { it.isNotBlank() && it.length <= GROUP_NAME_MAX } ?: throw Refused("bad_request")
    val hash = opHash(ChatWire.GROUP_CREATE, r)
    val b = ctx.book
    return createMutex.withLock {
      val known = grants.lock.withLock { b.groupOps[op] }
      if (known != null) {
        if (known.method != ChatWire.GROUP_CREATE || known.hash != hash) throw Refused("bad_request")
        if (known.state != ChatBook.GroupOpRow.PENDING) return@withLock exit(ctx) { buildJsonObject { put("cid", known.cid) } }
        // F8.132b · Sol B5: la creazione salvata e non finita riparte con lo stesso gruppo (il suo id è nella riga).
        val g = known.gestures.firstOrNull() ?: throw Refused("unavailable")
        gr.create(name, g)
        return@withLock exit(ctx) {
          known.state = ChatBook.GroupOpRow.DONE
          archive.save(b)
          buildJsonObject { put("cid", known.cid) }
        }
      }
      // F8.132b · Sol B5: l'id del gruppo si sceglie e si salva con l'`op` **prima** di crearlo: lo stesso `op` ripetuto
      // dopo una risposta persa, o dopo un errore a metà, ritrova lo stesso gruppo.
      val g = gr.newGroupId()
      val cid = PeopleChatIds(ctx.people).groupCid(g)
      val row = ChatBook.GroupOpRow(op, ChatWire.GROUP_CREATE, hash, cid, listOf(g), host.now(), ChatBook.GroupOpRow.PENDING)
      gr.withGroup(g) {
        exit(ctx) {
          b.groupOps[op] = row
          trimOps(b)
          archive.save(b)
        }
      }
      gr.create(name, g)
      exit(ctx) {
        row.state = ChatBook.GroupOpRow.DONE
        archive.save(b)
        buildJsonObject { put("cid", cid) }
      }
    }
  }

  /** `chat.group.invite`: un `invito-gruppo` a ogni contatto di [r] che non è già nel gruppo. Solo un amministratore. */
  private suspend fun groupInvite(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val pids = r.stringList("pids") ?: throw Refused("bad_request")
    val ids = PeopleChatIds(ctx.people)
    val (g, v) = activeGroup(gr, ids, cid)
    val contacts = pids.map { ids.personForPid(it)?.takeIf { c -> c.accepted } ?: throw Refused("bad_request") }
    if (ctx.people.identity().mailbox !in v.admins) throw Refused("not_admin")
    // F8.132b · Sol B5, Neon M2: gli inviti si fanno al punto d'uscita, con la serratura del gruppo presa.
    gr.withGroup(g) {
      exit(ctx) {
        for (c in contacts.distinctBy { it.code }) if (v.members.none { it.mailbox == c.card.mailbox }) gr.inviteContactLocked(g, c.code)
      }
    }
    host.groupsDue()
    return JsonObject(emptyMap())
  }

  /** `chat.group.qr`: il QR del gruppo (24 ore, 100 ingressi), opaco per Mail. Solo un amministratore. */
  private suspend fun groupQr(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val (g, v) = activeGroup(gr, PeopleChatIds(ctx.people), cid)
    if (ctx.people.identity().mailbox !in v.admins) throw Refused("not_admin")
    val invite = gr.withGroup(g) { exit(ctx) { gr.qrLocked(g) } }
    host.groupsDue()
    return buildJsonObject { put("qr", qrText(invite)) }
  }

  /**
   * `chat.group.join`: chiedo di entrare con un QR inquadrato ([qrText]) o con l'invito di un contatto (`invite`, l'id
   * opaco dell'`invito-gruppo`). Un QR che non si legge è `bad_request`, un invito che non c'è `unknown_conversation`;
   * in un gruppo dove sono già non succede niente.
   */
  private suspend fun groupJoin(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val qr = r.str("qr")
    val invite = r.str("invite")
    if (qr == null && invite == null) throw Refused("bad_request")
    if (qr != null) {
      val inv = qrInvite(qr) ?: throw Refused("bad_request")
      gr.withGroup(inv.group) { exit(ctx) { if (inv.group !in gr.groups()) gr.joinLocked(inv) } }
    } else {
      val ids = PeopleChatIds(ctx.people)
      val g = gr.invitations().firstOrNull { inviteId(ids, it.group) == invite }?.group ?: throw Refused("unknown_conversation")
      gr.withGroup(g) { exit(ctx) { gr.acceptInviteLocked(g) } }
    }
    host.groupsDue()
    return buildJsonObject { put("state", "asked") }
  }

  /** `chat.group.pending`: chi ha chiesto di entrare col QR, a pagine di [PENDING_PAGE] in ordine d'arrivo. */
  private fun groupPending(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val after = r["after"]?.let { a ->
      val text = (a as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Refused("bad_request")
      runCatching { PampaBase64.decode(text).decodeToString() }.getOrNull()?.takeIf { it.startsWith(PENDING_PREFIX) }?.removePrefix(PENDING_PREFIX)
        ?: throw Refused("bad_request")
    }
    val (g, _) = activeGroup(gr, PeopleChatIds(ctx.people), cid)
    val all = gr.asks(g).map { (q, at) ->
      at.toString().padStart(20, '0') + "|" + q.m to buildJsonObject {
        put("joinId", q.m)
        put("name", q.name)
        if (q.mineral.isNotEmpty()) put("mineral", q.mineral)
        put("at", at)
      }
    }.sortedBy { it.first }
    val start = if (after == null) 0 else all.indexOfFirst { it.first > after }.let { if (it < 0) all.size else it }
    val page = all.drop(start).take(PENDING_PAGE)
    val more = start + page.size < all.size
    return exit(ctx) {
      buildJsonObject {
        putJsonArray("joins") { page.forEach { add(it.second) } }
        put("more", more)
        if (more) put("after", PampaBase64.encode((PENDING_PREFIX + page.last().first).toByteArray()))
      }
    }
  }

  /**
   * I gesti di gestione (§ 1.5, F8.125): `approve`, `remove`, `admin`, `protect`, `rename`. **Non aspettano la rete**: lo
   * stesso `op` col corpo uguale ridà lo stato (`done` o `pending`), con un corpo diverso è `bad_request`; poi i «no»
   * che lo Store sa subito (`not_admin`, `protected`, `too_many`, `last_admin`, `bad_request`); un gesto che non cambia
   * niente è subito `done`, senza voci; altrimenti i gesti entrano nel motore dei gruppi (che li fa partire al suo
   * giro) e al punto d'uscita l'`op` si ricorda con la voce `pending`. Il fatto con `op` e poi `done` o `refused` li
   * scrive [groupsChanged].
   */
  private suspend fun groupChange(ctx: Ctx, method: String, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val op = r.str("op")?.takeIf(ChatTypes::isMid) ?: throw Refused("bad_request")
    val hash = opHash(method, r)
    val b = ctx.book
    val known = grants.lock.withLock { b.groupOps[op] }
    if (known != null) {
      if (known.method != method || known.hash != hash) throw Refused("bad_request")
      return exit(ctx) { changeReply(if (known.state == ChatBook.GroupOpRow.DONE) ChatBook.GroupOpRow.DONE else ChatBook.GroupOpRow.PENDING) }
    }
    val ids = PeopleChatIds(ctx.people)
    val (g, v) = activeGroup(gr, ids, cid)
    val me = ctx.people.identity()
    val myPid = ids.pid(me.card.root)
    val byPid = v.members.associate { pidOf(ids, it.root) to it.mailbox } + mapOf(myPid to me.mailbox, ChatRef.ME to me.mailbox)
    val admin = me.mailbox in v.admins
    val intents: List<JsonObject> = when (method) {
      ChatWire.GROUP_APPROVE -> {
        val joinIds = r.stringList("joinIds") ?: throw Refused("bad_request")
        if (!admin) throw Refused("not_admin")
        val asked = gr.requests(g).mapTo(HashSet()) { it.m }
        joinIds.distinct().filter { it in asked }.chunked(PeopleGroups.JOIN_BATCH).map { chunk ->
          buildJsonObject { put("t", PeopleGroups.ENTRA); putJsonArray("ms") { chunk.forEach { add(JsonPrimitive(it)) } } }
        }
      }
      ChatWire.GROUP_REMOVE -> {
        val pids = r.stringList("pids") ?: throw Refused("bad_request")
        if (!admin) throw Refused("not_admin")
        val targets = pids.mapNotNull { byPid[it] }.distinct()
        if (me.mailbox in targets) throw Refused("bad_request")
        if (v.pr != null && v.pr in targets) throw Refused("protected")
        targets.map { gr.target(g, PeopleGroups.TOGLI, it) }
      }
      ChatWire.GROUP_ADMIN -> {
        val pid = r.str("pid") ?: throw Refused("bad_request")
        val on = r.boolField("on") ?: throw Refused("bad_request")
        if (!admin) throw Refused("not_admin")
        val target = byPid[pid] ?: throw Refused("bad_request")
        if (on) {
          if (target !in v.admins && v.admins.size >= GroupLimits.ADMINS) throw Refused("too_many")
        } else if (target in v.admins) {
          if (target == v.pr && target != me.mailbox) throw Refused("protected")
          // § 3.8 punto 10: chi rinuncia non lascia solo amministratori `gone` (due giorni diversi).
          val active = v.admins.filter { it != target && !gr.isGone(it) }
          if (active.isEmpty()) throw Refused("last_admin")
        }
        if ((target in v.admins) == on) emptyList() else listOf(gr.target(g, if (on) PeopleGroups.NOMINA else PeopleGroups.RUOLO_VIA, target))
      }
      ChatWire.GROUP_PROTECT -> {
        val e = r["pid"] ?: throw Refused("bad_request")
        val pid = if (e is JsonNull) null else (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Refused("bad_request")
        if (!admin) throw Refused("not_admin")
        if (v.pr != me.mailbox) throw Refused("protected")
        val target = pid?.let { byPid[it] ?: throw Refused("bad_request") }
        if (target != null && target !in v.admins) throw Refused("bad_request")
        when {
          target == v.pr -> emptyList()
          target == null -> listOf(buildJsonObject { put("t", PeopleGroups.PROTEZIONE) })
          else -> listOf(gr.target(g, PeopleGroups.PROTEZIONE, target))
        }
      }
      else -> {
        val name = r.str("name")?.takeIf { it.isNotBlank() && it.length <= GROUP_NAME_MAX } ?: throw Refused("bad_request")
        if (!admin) throw Refused("not_admin")
        if (name == v.name) emptyList() else listOf(buildJsonObject { put("t", PeopleGroups.NOME); put("name", name) })
      }
    }
    if (intents.isEmpty()) {
      return exit(ctx) {
        // F8.132c · Sol B5: un'altra chiamata con lo stesso `op` può aver scritto prima di me (ricontrollo al punto d'uscita).
        opKnown(b, op, method, hash)?.let { return@exit it }
        b.groupOps[op] = ChatBook.GroupOpRow(op, method, hash, cid, emptyList(), host.now(), ChatBook.GroupOpRow.DONE)
        trimOps(b)
        archive.save(b)
        changeReply(ChatBook.GroupOpRow.DONE)
      }
    }
    var notify = emptyList<String>()
    // F8.132b · Sol B5, Neon M2: i gesti entrano fermi **dentro** il punto d'uscita, con la serratura del gruppo presa (il
    // motore non li può far partire); l'`op` si salva coi loro id, e solo dopo si liberano. Se qualcosa cade prima, i gesti
    // se ne vanno: Mail ripete lo stesso `op`.
    val reply = gr.withGroup(g) {
      exit(ctx) {
        // F8.132c · Sol B5: lo stesso `op` arrivato due volte insieme (le due chiamate hanno letto «non c'è» prima della
        // serratura): qui, dove si decide di scrivere, la seconda trova la prima e non registra altri gesti.
        opKnown(b, op, method, hash)?.let { return@exit it }
        val gestures = ArrayList<String>()
        try {
          gestures += gr.stageGestures(g, intents)
          val now = host.now()
          b.groupOps[op] = ChatBook.GroupOpRow(op, method, hash, cid, gestures.toList(), now)
          trimOps(b)
          b.enqueue(ChatWire.Kind.GROUP, cid, false, buildJsonObject { put("event", ChatWire.GroupEvent.PENDING); put("rev", v.rev); put("op", op) }, null, now, options.limits)
          archive.save(b)
        } catch (x: Throwable) {
          for (id in gestures) runCatching { gr.dropGesture(g, id) }
          throw x
        }
        gr.release(g, gestures)
        notify = notifiable(ctx.who)
        changeReply(ChatBook.GroupOpRow.PENDING)
      }
    }
    host.groupsDue()
    for (p in notify) host.notify(p, ChatWire.What.CHAT)
    return reply
  }

  /**
   * F8.132c · Sol B5 · Dentro il punto d'uscita (la serratura del permesso presa): l'`op` già scritto da un'altra chiamata.
   * Con lo stesso metodo e la stessa impronta ridà lo stato (`done` o `pending`), con un corpo diverso è `bad_request`;
   * `null` se l'`op` non c'è ancora.
   */
  private fun opKnown(b: ChatBook, op: String, method: String, hash: String): JsonObject? {
    val row = b.groupOps[op] ?: return null
    if (row.method != method || row.hash != hash) throw Refused("bad_request")
    return changeReply(if (row.state == ChatBook.GroupOpRow.DONE) ChatBook.GroupOpRow.DONE else ChatBook.GroupOpRow.PENDING)
  }

  /**
   * F8.132 · Passo 6 · `chat.group.leave` (§ 1.5; § 3.8 punti 9 e 10): esco. Il successore (`successor`, il `pid` di un
   * membro) vale per «Nomina e passa» e per l'ultimo amministratore; un `pid` che non è nel gruppo è `bad_request`. Il
   * punto d'uscita è il segno nel motore: da lì la voce `left`, e il gruppo esce dalla rubrica di Mail. L'atto (da
   * amministratore) parte al giro del motore, come gli altri gesti.
   */
  private suspend fun groupLeave(ctx: Ctx, r: JsonObject): JsonObject {
    val gr = engine(ctx)
    val cid = r.str("cid") ?: throw Refused("bad_request")
    val ids = PeopleChatIds(ctx.people)
    val (g, v) = activeGroup(gr, ids, cid)
    val me = ctx.people.identity().mailbox
    val successor = r["successor"]?.let { e ->
      val pid = (e as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw Refused("bad_request")
      v.members.firstOrNull { it.mailbox != me && pidOf(ids, it.root) == pid }?.mailbox ?: throw Refused("bad_request")
    }
    // F8.132b · Sol B5, Neon M2: il segno d'uscita si scrive al punto d'uscita, con la serratura del gruppo presa.
    try {
      gr.withGroup(g) { exit(ctx) { gr.leaveLocked(g, successor) } }
    } catch (_: IllegalStateException) {
      throw Refused("unknown_conversation")
    }
    host.groupsDue()
    groupsChanged(ctx.people)
    return buildJsonObject { }
  }

  /**
   * F8.132 · Passo 6 · **Prima dell'eliminazione dell'account e di «Ricomincia»** (§ 3.8 punto 10): lo Store esce da
   * tutti i gruppi (gli atti dove amministra, `esco` dove è membro) e riprova fino a un minuto. Ridà quanti gruppi restano
   * da chiudere: 0 vuol dire fatto; altrimenti la conferma dice «Non riesco a uscire adesso dai tuoi N gruppi», con
   * **Aspetta** ed **Elimina lo stesso**. Le voci `left` vanno nella coda di Mail.
   */
  suspend fun leaveAllGroups(people: PeopleClient, timeoutMs: Long = PeopleGroups.LEAVE_ALL_MS): Int {
    val gr = groupsOf(people) ?: return 0
    val open = gr.leaveAll(timeoutMs)
    groupsChanged(people)
    return open
  }

  private fun changeReply(state: String): JsonObject = buildJsonObject { put("state", state) }

  /** L'impronta di un gesto di Mail: il metodo e il corpo senza `g` e `op`, in forma canonica. */
  private fun opHash(method: String, r: JsonObject): String =
    PampaBase64.encode(PampaCrypto.sha256("$method|${canonical(JsonObject(r - "g" - "op"))}".toByteArray()))

  private fun trimOps(b: ChatBook) {
    while (b.groupOps.size > GROUP_OPS_MAX) b.groupOps.remove(b.groupOps.keys.first())
  }

  /** Il testo del QR per Mail: l'invito del motore, in base64 classica (niente codici `PMP-` in chiaro). */
  private fun qrText(invite: GroupInvite): String {
    val o = buildJsonObject {
      put("g", invite.group)
      put("t", invite.token)
      put("c", invite.admin.toJson())
    }
    return QR_PREFIX + java.util.Base64.getEncoder().encodeToString(o.toString().toByteArray())
  }

  private fun qrInvite(text: String): GroupInvite? = runCatching {
    require(text.startsWith(QR_PREFIX))
    val o = Json.parseToJsonElement(java.util.Base64.getDecoder().decode(text.removePrefix(QR_PREFIX)).decodeToString()) as JsonObject
    GroupInvite(o.str("g")!!, o.str("t")!!, PersonCard.fromJson(o["c"] as JsonObject))
  }.getOrNull()

  /** L'id opaco con cui Mail chiama un `invito-gruppo` arrivato da un contatto. */
  private fun inviteId(ids: PeopleChatIds, group: String): String {
    val key = ids.serviceKey(INVITE_SERVICE)
    try {
      return opaque(key, "invito|$group")
    } finally {
      key.fill(0)
    }
  }

  /** `seal.n` di un messaggio sigillato di gruppo: dallo Store e dal `mid`, uguale in Riprova (§ 3.8 punto 14). */
  private fun sealN(ids: PeopleChatIds, g: String, mid: String): ByteArray {
    val key = ids.serviceKey(SEAL_SERVICE)
    try {
      return PampaCrypto.hmacSha256(key, "seal-n|$g|$mid".toByteArray()).copyOf(GroupLimits.SEAL_N_BYTES)
    } finally {
      key.fill(0)
    }
  }

  /**
   * F8.132 · Passo 5 · Un invio nel gruppo [g]: lo Store non ci scrive quando ha smesso (`writing`, Domanda 1:
   * `not_ready`); il corpo come per le conversazioni a due, con `re.from` anche per chi è uscito; nel contenuto firmato
   * `st` (lo stato di adesso) e, per un sigillo, `seal.n`. Una busta per ogni altro membro, ognuna con l'esito suo
   * ([ChatRcpt]). Riprova (dopo `failed` o `partial`) richiude le buste solo per chi non l'ha avuto ed è ancora nel gruppo.
   */
  private suspend fun sendGroup(
    ctx: Ctx,
    gr: PeopleGroups,
    ids: PeopleChatIds,
    g: String,
    v: GroupView,
    cid: String,
    mid: String,
    body: JsonObject,
    hash: String,
    row: ChatSend?,
  ): JsonObject {
    if (writingJson(v, emptyMap()) != null) throw Refused("not_ready")
    val me = ctx.people.identity()
    val roots = gr.former(g) + v.members.associate { it.mailbox to it.root }
    val out = groupOutgoing(ids, me.mailbox, roots, body)
    // F8.132b · Neon B4: a chi è `gone` (la casella chiusa in due giorni diversi) non si manda.
    val members = v.members.map { it.mailbox }.filter { it != me.mailbox && !gr.isGone(it) }
    val sealN = out.seal?.let { sealN(ids, g, mid) }
    val b = ctx.book
    fun stage(at: Long, to: Set<String>?): List<String> = try {
      ctx.people.stageGroupChat(g, GroupContent.withGroupFields(out.payload(mid, at), gr.st(g), sealN), mid, to)
    } catch (_: ChatTooLarge) {
      throw Refused("too_large")
    }
    return if (row == null) {
      val fresh = ChatSend(mid, cid, g, hash, host.now(), rcpt = LinkedHashMap(members.associateWith { ChatRcpt(it) }))
      queue(ctx, fresh, { if (members.isEmpty()) emptyList() else stage(fresh.at, members.toSet()) }, prepare = { b.sends[mid] = fresh }, undo = { b.sends.remove(mid) })
    } else {
      val undo = grants.lock.withLock { row.snapshot() }
      val again = grants.lock.withLock { row.rcpt?.values?.filter { it.phase == ChatRcpt.FAILED }?.mapTo(HashSet()) { it.to }.orEmpty() }
      val inside = again.filterTo(HashSet()) { it in members }
      queue(ctx, row, { if (inside.isEmpty()) emptyList() else stage(row.at, inside) }, prepare = {
        row.reopen()
        for (x in row.rcpt?.values.orEmpty()) {
          if (x.to !in again) continue
          x.phase = if (x.to in inside) ChatRcpt.PENDING else ChatRcpt.CANCELLED
          x.reason = null
          x.until = null
        }
      }, undo = undo)
    }
  }

  /** Il corpo di un invio di gruppo: come [outgoing], con `re.from` = `"me"`, un membro o chi è uscito ([roots]). */
  private fun groupOutgoing(ids: PeopleChatIds, me: String, roots: Map<String, String>, body: JsonObject): Outgoing {
    for (k in body.keys) if (k !in BODY_FIELDS) throw Refused("unsupported")
    val text = body.str("text") ?: throw Refused("bad_request")
    if (ChatTypes.textProblem(text) != null) throw Refused("too_large")
    val re = body["re"]?.let { e ->
      val q = e as? JsonObject ?: throw Refused("bad_request")
      for (k in q.keys) if (k !in QUOTE_FIELDS) throw Refused("unsupported")
      val quoted = q.str("mid")?.takeIf(ChatTypes::isMid) ?: throw Refused("bad_request")
      val from = q.str("from") ?: throw Refused("bad_request")
      val author = if (from == ChatRef.ME) me else roots.entries.firstOrNull { pidOf(ids, it.value) == from }?.key ?: throw Refused("bad_request")
      ChatTypes.Ref(quoted, author)
    }
    val seal = body["seal"]?.let { e ->
      val s = e as? JsonObject ?: throw Refused("bad_request")
      for (k in s.keys) if (k != "k") throw Refused("unsupported")
      s.str("k")?.takeIf { it in ChatTypes.SEALS } ?: throw Refused("bad_request")
    }
    return Outgoing(text, re, seal)
  }

  /** Un invio rimasto senza buste (perse): `failed` con `lost`; in un gruppo solo per chi non l'aveva ancora avuto. */
  private fun lose(s: ChatSend, now: Long) {
    val rc = s.rcpt
    if (rc == null) {
      s.settle(ChatSend.FAILED, "lost", now)
      return
    }
    for (x in rc.values) {
      if (x.phase != ChatRcpt.PENDING && x.phase != ChatRcpt.WAITING) continue
      x.phase = ChatRcpt.FAILED
      x.reason = "lost"
      x.until = null
    }
    s.settleGroup(now)
  }

  /** L'esito di un destinatario di un invio di gruppo; da un esito finale non si torna indietro. `true` se è cambiato. */
  private fun deliveredTo(s: ChatSend, o: ChatDeliveryOutcome, now: Long): Boolean {
    val x = s.rcpt?.get(o.to) ?: return false
    if (x.phase == ChatRcpt.ACCEPTED || x.phase == ChatRcpt.FAILED || x.phase == ChatRcpt.CANCELLED) return false
    when (o.state) {
      ChatDeliveryOutcome.State.SENT -> {
        x.phase = ChatRcpt.ACCEPTED
        x.reason = null
        x.until = null
      }
      ChatDeliveryOutcome.State.FAILED -> {
        x.phase = ChatRcpt.FAILED
        x.reason = o.reason
        x.until = null
      }
      ChatDeliveryOutcome.State.WAITING -> {
        if (x.phase == ChatRcpt.WAITING && x.reason == o.reason && x.until == o.until) return false
        x.phase = ChatRcpt.WAITING
        x.reason = o.reason
        x.until = o.until
      }
    }
    s.settleGroup(now)
    return true
  }

  /**
   * F8.132 · Passo 5 · **I gruppi verso Mail**, dopo ogni giro del motore dei gruppi (le note ritirate, i gesti, una
   * lettura della fila): lo Store lo chiama, e non aspetta la rete. Dentro la serratura del permesso:
   * - i fatti nuovi di ogni gruppo diventano voci `group`, con `rev` (un contatore per gruppo che cresce sempre), chi e
   *   su chi (`pid`), e `op` per i gesti di Mail; `done` e `refused` solo per i gesti di Mail (quelli che il motore fa
   *   da sé, come rifare la mia riga, non hanno voce). Un telefono rimasto fuori più a lungo della casella diventa un
   *   `gap` con `device_stale` e il gruppo in `cids` (Domanda 1);
   * - le consegne in attesa a chi non è più nel gruppo si annullano (`cancelled`, fuori dai numeri), e la voce `status`
   *   si rifà;
   * - poi l'avviso `chat` e `people` a chi ha il sì.
   */
  fun groupsChanged(people: PeopleClient) {
    val gr = groupsOf(people) ?: return
    var notify = emptyList<String>()
    try {
      grants.lock.withLock {
        val (who, b) = bookFor(people) ?: return
        val now = host.now()
        val ids = PeopleChatIds(people)
        val me = people.identity().mailbox
        var changed = b.expire(now, options.limits)
        var wrote = false
        val known = gr.known()
        for (g in known) {
          val facts = gr.facts(g, b.groupFacts[g] ?: 0L)
          if (facts.isEmpty()) continue
          val cid = ids.groupCid(g)
          for (f in facts) if (factItem(gr, ids, b, g, cid, f, now, me)) wrote = true
          b.groupFacts[g] = facts.last().seq
          changed = true
        }
        if (b.groupFacts.keys.retainAll(known.toSet())) changed = true
        // F8.132b · Sol B5: i gesti di un `op` salvato e rimasti fermi (la Chat caduta fra il salvataggio e il via) partono.
        val pendingOps = b.groupOps.values.filter { it.state == ChatBook.GroupOpRow.PENDING && it.method != ChatWire.GROUP_CREATE && it.gestures.isNotEmpty() }
        if (pendingOps.isNotEmpty()) {
          val byCid = known.associateBy { ids.groupCid(it) }
          for (row in pendingOps) byCid[row.cid]?.let { g -> gr.release(g, row.gestures) }
        }
        val touched = ArrayList<ChatSend>()
        for (s in b.sends.values) {
          val rc = s.rcpt ?: continue
          if (s.stage != ChatSend.QUEUED) continue
          val v = gr.view(s.to)?.takeIf { it.r > 0 } ?: continue
          // F8.132 · Passo 6 · Uscito o tolto: da subito non mando più nel gruppo (§ 3.8 punto 9).
          val inside = if (v.removed) emptySet() else v.members.mapTo(HashSet()) { it.mailbox }
          var cut = false
          for (x in rc.values) {
            if ((x.phase != ChatRcpt.PENDING && x.phase != ChatRcpt.WAITING) || x.to in inside) continue
            x.phase = ChatRcpt.CANCELLED
            people.dropChatTo(s.mid, x.to)
            cut = true
          }
          if (cut) {
            s.settleGroup(now)
            touched += s
            changed = true
          }
        }
        if (emitStatuses(b, touched, now)) wrote = true
        if (changed) archive.save(b)
        if (wrote) notify = notifiable(who)
      }
    } catch (c: CancellationException) {
      throw c
    } catch (_: Exception) {
      // Un archivio che adesso non si apre o non si salva: i fatti restano nel motore, si riprova al giro dopo.
      return
    }
    for (p in notify) {
      host.notify(p, ChatWire.What.CHAT)
      host.notify(p, AccountProtocol.What.PEOPLE)
    }
  }

  /**
   * F8.132 · Passo 5 · I fatti dei gruppi fin qui non diventano voci: per la prima accensione dei gruppi (lo Store che
   * passa alla versione coi gruppi non riversa su Mail la loro storia) e per le scene delle prove.
   */
  fun skipGroupFacts(people: PeopleClient) {
    val gr = groupsOf(people) ?: return
    grants.lock.withLock {
      val (_, b) = bookFor(people) ?: return
      var changed = false
      for (g in gr.known()) {
        val last = gr.facts(g).lastOrNull()?.seq ?: continue
        if (b.groupFacts[g] != last) {
          b.groupFacts[g] = last
          changed = true
        }
      }
      if (changed) archive.save(b)
    }
  }

  /** Un fatto del motore come voce della coda di Mail (o come `gap`). Ridà `true` se ha scritto qualcosa. */
  private fun factItem(gr: PeopleGroups, ids: PeopleChatIds, b: ChatBook, g: String, cid: String, f: GroupFact, now: Long, me: String): Boolean {
    if (f.event == PeopleGroups.STALE) {
      b.addGap(listOf("device_stale"), null, null, null, null, listOf(cid), null, now, options.limits)
      return true
    }
    if (f.event !in ChatWire.GroupEvent.ALL) return false
    val op = f.gesture?.let { id -> b.groupOps.values.firstOrNull { id in it.gestures } }
    var why: String? = null
    if (f.event == ChatWire.GroupEvent.DONE || f.event == ChatWire.GroupEvent.REFUSED) {
      // Gli esiti dei gesti del motore che Mail non ha chiesto non hanno voce; un `op` di più gesti finisce una volta.
      if (op == null || op.state != ChatBook.GroupOpRow.PENDING) return false
      if (f.event == ChatWire.GroupEvent.REFUSED) {
        op.state = ChatBook.GroupOpRow.REFUSED
        why = refusedWhy(f.why)
      } else {
        if (op.gestures.size > 1) {
          val done = gr.facts(g).filter { it.seq <= f.seq && it.event == ChatWire.GroupEvent.DONE }.mapNotNullTo(HashSet()) { it.gesture }
          if (!op.gestures.all { it in done }) return false
        }
        op.state = ChatBook.GroupOpRow.DONE
      }
    }
    // F8.132 · Passo 6 · L'uscita provvisoria (§ 3.8 punto 9): `removed` con `until` (nell'ora dello Store), poi
    // `restored` con le voci tenute da parte, o il `removed` definitivo, che le butta.
    var until: Long? = null
    if (f.event == ChatWire.GroupEvent.REMOVED && f.target == me) {
      val u = f.until
      if (u != null) {
        until = hostTime(gr, u, now)
        b.groupUntil[g] = until
      } else {
        b.groupUntil.remove(g)
        b.groupHeld.remove(g)
      }
    }
    b.enqueue(ChatWire.Kind.GROUP, cid, false, buildJsonObject {
      put("event", f.event)
      f.whoRoot?.let { put("who", pidOf(ids, it)) }
      f.targetRoot?.let { put("target", pidOf(ids, it)) }
      f.name?.let { put("name", it) }
      put("rev", f.rev)
      op?.let { put("op", it.op) }
      why?.let { put("why", it) }
      until?.let { put("until", it) }
      if (f.event == ChatWire.GroupEvent.INTEGRITY) f.what?.takeIf { it in ChatWire.GroupIntegrity.ALL }?.let { put("what", it) }
    }, null, now, options.limits)
    if (f.event == ChatWire.GroupEvent.RESTORED) {
      b.groupUntil.remove(g)
      b.groupHeld.remove(g)?.forEach { h -> b.enqueue(h.kind, h.cid, h.notify, h.fields, h.at, now, options.limits) }
    }
    return true
  }

  /** Il motivo di un gesto rifiutato, nelle parole del contratto: la fila chiusa è «non so», il resto `bad_request`. */
  private fun refusedWhy(why: String?): String = when (why) {
    null -> ChatWire.GroupRefused.BAD_REQUEST
    in ChatWire.GroupRefused.ALL -> why
    "not_member" -> ChatWire.GroupRefused.NOT_ADMIN
    "gone", "not_found", "deleted", "closed" -> ChatWire.GroupRefused.UNKNOWN
    else -> ChatWire.GroupRefused.BAD_REQUEST
  }

  /**
   * F8.132 · Passo 5 · Un `messaggio` di gruppo ritirato (l'involucro firmato l'ha già controllato il cliente): nella coda
   * di Mail col `cid` del gruppo e il `pid` dell'autore, che può essere anche chi è appena uscito. Una voce per busta:
   * lo stesso `mid` da due autori sono due messaggi (B58). Il seme del sigillo (`seed`) da `seal.n`.
   */
  private fun receiveGroup(people: PeopleClient, e: PeopleEvent.Message): ChatSinkResult {
    val gr = groupsOf(people) ?: return ChatSinkResult.SKIPPED
    val g = e.group ?: return ChatSinkResult.SKIPPED
    val p = e.payload
    if (ChatTypes.typeOf(p) != ChatTypes.MESSAGGIO || ChatTypes.problem(p) != null) return ChatSinkResult.SKIPPED
    val v = gr.view(g)?.takeIf { it.r > 0 } ?: return ChatSinkResult.SKIPPED
    // F8.132 · Passo 6 · Tolto da confermare: le buste si tengono da parte (§ 3.8 punto 9); uscito: niente.
    val held = v.removed && v.removedUntil != null
    if (v.removed && !held) return ChatSinkResult.SKIPPED
    // F8.132b · Sol B2, Neon B3: la ripresa in sospeso: le buste nuove aspettano, e si smistano quando finisce.
    if (v.syncing) return ChatSinkResult.NOT_READY
    val roots = gr.former(g) + v.members.associate { it.mailbox to it.root }
    val root = roots[e.from] ?: return ChatSinkResult.SKIPPED
    // F8.132b · Neon B4: chi scrive nel gruppo c'è: la sua casella non è `gone`.
    gr.markAlive(e.from)
    val me = people.identity().mailbox
    // F8.132 · Passo 7 · Lo `st` del messaggio va al motore dei gruppi: i segnali `stuck`, `forked`, `scartato` (§ 3.8 punto 13).
    if (!held) gr.noteSt(g, e.from, p["st"] as? JsonObject)
    return arrive(people, e.envelope) { ids, _, _ ->
      Arrival(ids.groupCid(g), ChatWire.Kind.MESSAGE, true, groupCopy(ids, p, pidOf(ids, root), me, roots, g, e.from), p.long("at"), hold = if (held) g else null)
    }
  }

  /** La copia ripulita di un `messaggio` di gruppo (§ 1.6): come [copy], con `re.from` dai membri e da chi è uscito. */
  private fun groupCopy(ids: PeopleChatIds, p: JsonObject, from: String, me: String, roots: Map<String, String>, g: String, writer: String): JsonObject {
    val k = (p["seal"] as? JsonObject)?.str("k")?.takeIf { it in ChatTypes.SEALS }
    return buildJsonObject {
      put("mid", ChatTypes.midOf(p)!!)
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.TEXT)
        put("text", p.str("text")!!)
        (p["re"] as? JsonObject)?.let { re ->
          putJsonObject("re") {
            put("mid", re.str("id")!!)
            val a = re.str("a")
            if (a == me) put("from", ChatRef.ME) else a?.let { roots[it] }?.let { put("from", pidOf(ids, it)) }
          }
        }
        k?.let { putJsonObject("seal") { put("k", it) } }
      }
      if (k != null) runCatching { GroupContent.sealSeed(p, g, writer) }.getOrNull()?.let { put("seed", it) }
    }
  }

  companion object {
    /** I metodi che il gestore conosce (oltre a `chat.hello` e `chat.wipe.done`). */
    private val SERVED = setOf(
      ChatWire.SETTINGS, ChatWire.CONTACTS, ChatWire.PULL, ChatWire.ACK, ChatWire.ALERT, ChatWire.SEND, ChatWire.READ, ChatWire.ATTACH,
      ChatWire.DETACH,
    )

    /** I campi che il contratto elenca per `chat.send`, per il corpo e per la citazione (§ 1.5): altri sono `unsupported`. */
    private val SEAL_METHODS = setOf(ChatWire.SEAL_BEGIN, ChatWire.SEAL_ENTER, ChatWire.SEAL_OPEN, ChatWire.SEAL_FORGET, ChatWire.SEAL_REMOVE)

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

    /** F8.132 · Passo 5 · I metodi dei gruppi: solo con l'interruttore acceso ([PeopleChatOptions.groups]). */
    private val GROUP_METHODS = setOf(
      ChatWire.GROUP_CREATE, ChatWire.GROUP_INVITE, ChatWire.GROUP_QR, ChatWire.GROUP_JOIN, ChatWire.GROUP_PENDING, ChatWire.GROUP_APPROVE,
      ChatWire.GROUP_REMOVE, ChatWire.GROUP_ADMIN, ChatWire.GROUP_PROTECT, ChatWire.GROUP_RENAME, ChatWire.GROUP_LEAVE,
    )
    private const val QR_PREFIX = "pampa-gruppo:"
    private const val INVITE_SERVICE = "chat-group-invite"
    private const val SEAL_SERVICE = "chat-group-seal"
    private const val PENDING_PREFIX = "attesa|"
    private const val PENDING_PAGE = 50
    /** I gesti di Mail ricordati per `op` (i più vecchi se ne vanno). */
    private const val GROUP_OPS_MAX = 500
    private const val GROUP_NAME_MAX = 100
    private val MANAGING_STATES = setOf("ok", "waiting", "stopped")
    private val MANAGING_WHY = setOf("admins", "server", "rotation", "integrity", "confirm", "sync")

    private fun JsonObject.stringList(k: String): List<String>? = (this[k] as? JsonArray)?.map {
      (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: throw Refused("bad_request")
    }

    private fun JsonObject.boolField(k: String): Boolean? = this[k]?.let {
      (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.booleanOrNull ?: throw Refused("bad_request")
    }
  }
}
