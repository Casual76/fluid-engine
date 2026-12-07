package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.PampaAppearance.Keys
import dev.antigravity.fluidengine.account.SharedAppearance
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.chat.ChatDeliveryState
import dev.antigravity.fluidengine.account.chat.ChatFileState
import dev.antigravity.fluidengine.account.chat.ChatPushState
import dev.antigravity.fluidengine.account.chat.ChatQuote
import dev.antigravity.fluidengine.account.chat.ChatReceivedQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * **Il motore finto della Chat** (M-47, punto 1): uno Store che parla il contratto `chat.*` senza crittografia e senza
 * rete. È un [AccountTransport]: si attacca al cliente dell'account come lo Store vero, e la facciata `PampaChats` non
 * sa la differenza. Per la base (`chat`) fa tutto; per file, gruppi (provvisori), presenza, sigilli e copia della Chat fa
 * le macchine a stati che Mail vede.
 *
 * ```kotlin
 * val store = FakeChatStore()
 * val client = PampaAccountClient({ store.host }, store, elapsed = { store.clock.now })
 * val chats = PampaChats(client, store.streams)
 * store.signIn(); store.grant()
 * store.incoming(store.cidOf(store.addContact("Marco")), …)
 * ```
 *
 * Cosa sa fare oltre a rispondere: [clock] pilotabile; [disk] che dura (un finto nuovo sullo stesso disco è lo Store
 * riacceso); i guasti ([fault]) prima e dopo ogni punto d'uscita; il cattivo trasporto (`Denied`, `Missing`, `Failed`,
 * risposte sopra il tetto rifiutate come Android); gli avvisi a [onNotice], anche doppi, in ritardo o persi; i comandi di
 * scena di [ChatScene].
 *
 * Cosa **non** fa: crittografia, rete, descrittori di file veri, firma e UID del chiamante, congelamento dei processi,
 * tempi del campanello (gradini B, C e D del piano di prova).
 */
class FakeChatStore(
  val clock: FakeChatClock = FakeChatClock(),
  val disk: FakeChatDisk = FakeChatDisk(),
  seed: Long = 47L,
) : AccountTransport, ChatScene {

  internal val ids = FakeIds(seed)
  internal var mem = FakeMemory()

  /** La porta dei flussi finta (biglietti in memoria, coi guasti dei flussi). */
  val streams = FakeChatStreams(this)

  /** Lo Store visto dal cliente: `null` quando è disinstallato. */
  val host: dev.antigravity.fluidengine.account.StoreHost?
    get() = if (installed) dev.antigravity.fluidengine.account.StoreHost(PACKAGE, AUTHORITY, "9.0.0-finto") else null

  /** Chi ascolta gli avvisi `CHANGED` (di solito `PampaAccountClient.onChanged`). */
  @Volatile var onNotice: ((List<String>) -> Unit)? = null

  // ── La «build» dello Store: resta uguale quando lo Store riparte ─────────────────────────────────────────────────
  internal var caps: Set<String> = ALL_CAPABILITIES
  internal var contractRange = 1..1
  internal var typesRange = 1..1
  internal var oldUnknownForm = false
  internal var storeAlertsOn = true
  internal var pushState = ChatPushState.FCM
  internal var pushWhy: String? = null
  internal var otherDevicesCount = 0
  internal var queueCapItems = 10_000
  @Volatile internal var installed = true
  @Volatile internal var foreign = false
  @Volatile internal var silent = false
  internal var lockedOn = false
  internal var notAllowedOn = false
  internal var authority = AUTHORITY

  // ── Guasti e avvisi ──────────────────────────────────────────────────────────────────────────────────────────────
  private val faults = ArrayList<PlannedFault>()
  internal var nextStreamFault: StreamFault? = null
  private var noticeMode = NoticeMode.NORMAL
  private val heldNotices = ArrayList<List<String>>()
  private val pendingNotices = LinkedHashSet<String>()
  private var inCall = 0
  private val deferredHolds = ThreadLocal<ChatGate?>()

  // ── Cosa si guarda ───────────────────────────────────────────────────────────────────────────────────────────────
  private val _fallbackLog = ArrayList<FallbackShown>()
  private val _channelLog = ArrayList<String>()
  private val _receipts = ArrayList<String>()
  private val _calls = ArrayList<String>()
  private val _sealLog = ArrayList<String>()
  private val _groupActs = ArrayList<String>()
  /** F8.115c · Le buste del rito che questo finto ha mandato, per i banchi. */
  internal val riteSent = ArrayList<RiteSent>()
  /** F8.115c · I tempi del rito: quelli veri, o quelli corti di un banco. */
  internal var riteTiming: SealRite.Timing = SealRite.Timing.REAL
  /** F8.115c · L'ora del rito fissata da un banco; `null`: quella di [clock]. */
  internal var riteClock: (() -> Long)? = null
  /** F8.115c · Il nome di un sigillo nuovo fissato da un banco; `null`: a caso. */
  internal var riteNames: (() -> String)? = null
  /** F8.115c · Ogni voce `seal` data a Mail (sigillo, evento), per i banchi. */
  internal var riteNotices: ((String, String) -> Unit)? = null
  /**
   * F8.115c · Se il giro del rito ([pumpSeals]) parte con il resto del giro, all'inizio di ogni chiamata e di ogni comando
   * di scena (di serie sì). Un banco lo spegne e fa il giro del rito solo ai suoi scatti, come la macchina e lo Store vero.
   */
  internal var riteGiroOnCall = true
  private val _violations = ArrayList<String>()
  private var _dailyNotices = 0
  private var lastDailyNotice = Long.MIN_VALUE / 2

  init {
    clock.onTick { tick() }
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // Il trasporto
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  override fun call(authority: String, method: String, request: JsonObject): CallResult {
    if (!installed) return CallResult.Missing
    synchronized(this) {
      _calls += method
      this.authority = authority
    }
    if (foreign) return CallResult.Denied
    if (silent) return CallResult.Failed("lo Store non risponde")
    // Una derivazione della parola alla volta (§ 3.9): un'altra, nel frattempo, riceve `rate_limited`.
    val derivation = method == ChatWire.SEAL_BEGIN || method == ChatWire.SEAL_ENTER
    if (derivation) synchronized(this) {
      if (mem.deriving) return CallResult.Ok(refuse("rate_limited", request.s("g")?.takeIf { it == disk.g }))
      mem.deriving = true
    }
    try {
      val result = transport(method, request)
      if (method == AccountProtocol.METHOD_SET_APPEARANCE) deliverNotices()
      return result
    } finally {
      if (derivation) synchronized(this) { mem.deriving = false }
    }
  }

  private fun transport(method: String, request: JsonObject): CallResult {
    val entry = synchronized(this) { takeFault(method, FaultPoint.ENTRY) }
    when (entry) {
      null -> Unit
      is FaultAction.Hold -> entry.gate.pass()
      FaultAction.Crash -> {
        restartStore()
        return CallResult.Failed("lo Store è caduto")
      }
      FaultAction.LoseReply -> return CallResult.Failed("risposta persa")
      FaultAction.Unavailable -> return CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })
      else -> synchronized(this) {
        inCall++
        try {
          applyFault(entry)
        } finally {
          inCall--
        }
      }
    }
    val outcome = synchronized(this) {
      inCall++
      try {
        dispatch(method, request)
      } catch (_: CrashSignal) {
        restartLocked()
        Outcome.Crashed
      } finally {
        inCall--
      }
    }
    deferredHolds.get()?.let {
      deferredHolds.remove()
      it.pass()
    }
    return when (outcome) {
      Outcome.Crashed -> CallResult.Failed("lo Store è caduto")
      Outcome.Lost -> CallResult.Failed("risposta persa")
      is Outcome.Reply -> {
        val bytes = ChatWire.replyBytes(outcome.json)
        if (bytes > ChatWire.REPLY_LIMIT_BYTES) {
          if (!outcome.padded) synchronized(this) { _violations += "$method: risposta di $bytes byte sopra il tetto" }
          CallResult.Failed("risposta troppo grande ($bytes byte)")
        } else {
          CallResult.Ok(outcome.json)
        }
      }
    }
  }

  private sealed interface Outcome {
    data object Crashed : Outcome
    data object Lost : Outcome
    data class Reply(val json: JsonObject, val padded: Boolean = false) : Outcome
  }

  private class CrashSignal : RuntimeException()
  private class LoseSignal : RuntimeException()
  private class UnavailableSignal : RuntimeException()
  private class PadSignal(val json: JsonObject) : RuntimeException()

  private fun dispatch(method: String, request: JsonObject): Outcome {
    pump()
    val reply = try {
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> decorate(buildJsonObject { put("store", "9.0.0-finto") })
        AccountProtocol.METHOD_STATE -> decorate(accountState())
        AccountProtocol.METHOD_APPEARANCE, AccountProtocol.METHOD_SET_APPEARANCE -> {
          if (AccountProtocol.What.APPEARANCE !in caps) unknownMethod(method)
          else {
            if (method == AccountProtocol.METHOD_SET_APPEARANCE) {
              val follow = (request["followGlobal"] as? JsonPrimitive)?.booleanOrNull ?: true
              val override = (request["override"] as? JsonObject)?.mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { key to it }
              }?.toMap()
              writeAppearance(disk.appearance.global, override, follow)
            }
            decorate(appearanceReply())
          }
        }
        else -> chat(method, request)
      }
    } catch (_: LoseSignal) {
      return Outcome.Lost
    } catch (_: UnavailableSignal) {
      return Outcome.Reply(buildJsonObject { put("ok", false); put("reason", "unavailable") })
    } catch (p: PadSignal) {
      return Outcome.Reply(p.json, padded = true)
    }
    return Outcome.Reply(reply)
  }

  private fun accountState(): JsonObject = when (val s = disk.session) {
    null -> buildJsonObject {
      put("signedIn", false)
      if (disk.remoteExitAt > 0) put("remoteExitAt", disk.remoteExitAt)
    }
    else -> buildJsonObject {
      put("signedIn", true)
      put("accountId", s.account)
      put("displayName", s.name)
      put("initials", PampaAccountClient.initialsOf(s.name))
      put("sessionKind", "normal")
    }
  }

  private fun appearanceReply(): JsonObject {
    val appearance = disk.appearance
    return buildJsonObject {
      put("version", appearance.version)
      putJsonObject("global") { appearance.global.forEach { (key, value) -> put(key, value) } }
      appearance.override?.let { overrides ->
        putJsonObject("override") { overrides.forEach { (key, value) -> put(key, value) } }
      }
      put("followGlobal", appearance.followGlobal)
    }
  }

  private fun writeAppearance(global: Map<String, String>, override: Map<String, String>?, follow: Boolean) {
    val personal = override?.filterKeys { it in APP_APPEARANCE_KEYS }?.takeIf { it.isNotEmpty() }
    disk.appearance = SharedAppearance(disk.appearance.version + 1, global.toMap(), personal, follow)
    notice(AccountProtocol.What.APPEARANCE)
  }

  /** Il contesto di una chiamata che ha passato i controlli: il `g` e l'account dell'ingresso. */
  internal class Ctx(val method: String, val g: String, val account: String)

  private fun chat(method: String, request: JsonObject): JsonObject {
    val isWipe = method == ChatWire.WIPE_DONE || method == ChatWire.CHAT_WIPE_DONE
    // Un metodo che questo Store non conosce, o di una capacità che non annuncia: «metodo sconosciuto».
    val cap = AccountChatCapabilities.forMethod(method)
    if (!isWipe && (method !in ChatWire.METHODS || cap == null || cap !in caps)) return unknownMethod(method)
    if (method == ChatWire.CHAT_WIPE_DONE && AccountChatCapabilities.CHAT !in caps) return unknownMethod(method)
    if (notAllowedOn) return refuse("not_allowed")
    if (isWipe) return decorate(wipeDone(request))
    if (method == ChatWire.HELLO) return hello(request)
    if (lockedOn) return refuse("locked")
    val s = disk.session ?: return refuse("signed_out")
    if (disk.people == null) return refuse("no_people")
    if (!grantedNow()) return refuse("not_granted")
    val g = request.s("g")
    if (g == null || g != disk.g) return refuse("stale_grant")
    val ctx = Ctx(method, g, s.account)
    val body = try {
      handle(ctx, request)
    } catch (r: Refusal) {
      return refuse(r.reason, ctx.g)
    } catch (b: BadRequest) {
      return refuse("bad_request", ctx.g)
    } catch (_: StaleAtExit) {
      return refuse("stale_grant")
    }
    return decorate(JsonObject(mapOf("ok" to JsonPrimitive(true)) + body + mapOf("g" to JsonPrimitive(ctx.g))))
  }

  private fun handle(ctx: Ctx, r: JsonObject): JsonObject = when (ctx.method) {
    ChatWire.SETTINGS -> settings(ctx, r)
    ChatWire.CONTACTS -> contacts(ctx, r)
    ChatWire.PULL -> pull(ctx, r)
    ChatWire.ACK -> ack(ctx, r)
    ChatWire.ALERT -> alert(ctx, r)
    ChatWire.SEND -> send(ctx, r)
    ChatWire.READ -> read(ctx, r)
    ChatWire.ATTACH -> attach(ctx, r)
    ChatWire.DETACH -> detach(ctx)
    ChatWire.FILE_PREPARE -> filePrepare(ctx, r)
    ChatWire.FILE_COMMIT -> fileCommit(ctx, r)
    ChatWire.FILE_CANCEL -> fileCancel(ctx, r)
    ChatWire.FILE_FETCH -> fileFetch(ctx, r)
    ChatWire.FILE_OPEN -> fileOpen(ctx, r)
    ChatWire.FILE_DONE -> fileDone(ctx, r)
    ChatWire.FILE_STATUS -> fileStatus(ctx, r)
    ChatWire.GROUP_CREATE -> groupCreate(ctx, r)
    ChatWire.GROUP_INVITE -> groupInvite(ctx, r)
    ChatWire.GROUP_QR -> groupQr(ctx, r)
    ChatWire.GROUP_JOIN -> groupJoin(ctx, r)
    ChatWire.GROUP_PENDING -> groupPending(ctx, r)
    ChatWire.GROUP_APPROVE, ChatWire.GROUP_REMOVE, ChatWire.GROUP_ADMIN, ChatWire.GROUP_PROTECT, ChatWire.GROUP_RENAME -> groupChange(ctx, r)
    ChatWire.GROUP_LEAVE -> groupLeave(ctx, r)
    ChatWire.TYPING -> typing(ctx, r)
    ChatWire.LIVE -> live(ctx)
    ChatWire.SEAL_BEGIN -> sealBegin(ctx, r)
    ChatWire.SEAL_ENTER -> sealEnter(ctx, r)
    ChatWire.SEAL_OPEN -> sealOpen(ctx, r)
    ChatWire.SEAL_FORGET -> sealForget(ctx, r)
    ChatWire.SEAL_REMOVE -> sealRemove(ctx, r)
    ChatWire.BACKUP_PUT -> backupPut(ctx, r)
    ChatWire.BACKUP_COMMIT -> backupCommit(ctx, r)
    ChatWire.BACKUP_LIST -> backupList(ctx)
    ChatWire.BACKUP_GET -> backupGet(ctx, r)
    else -> throw BadRequest(ctx.method)
  }

  private class StaleAtExit : RuntimeException()

  /**
   * **Il punto d'uscita** (§ 1.2): prima di rendere definitivo un lavoro o di consegnare dati si ricontrolla che `g` e
   * l'account siano quelli dell'ingresso. I guasti [FaultPoint.BEFORE_EXIT] scattano qui, prima del controllo.
   */
  internal fun exit(ctx: Ctx) {
    fire(ctx.method, FaultPoint.BEFORE_EXIT)
    if (disk.g != ctx.g || disk.session?.account != ctx.account || !grantedNow()) throw StaleAtExit()
  }

  /** Dopo il punto d'uscita: il lavoro è fatto. I guasti [FaultPoint.AFTER_EXIT] scattano qui. */
  internal fun after(ctx: Ctx, body: JsonObject): JsonObject {
    fire(ctx.method, FaultPoint.AFTER_EXIT, body)
    return body
  }

  internal fun fire(method: String, point: FaultPoint, body: JsonObject? = null) {
    val f = takeFault(method, point) ?: return
    when (f) {
      FaultAction.Crash -> throw CrashSignal()
      FaultAction.LoseReply -> throw LoseSignal()
      FaultAction.Unavailable -> throw UnavailableSignal()
      FaultAction.TooLarge -> throw PadSignal(decorate(buildJsonObject {
        put("ok", true)
        (body ?: JsonObject(emptyMap())).forEach { (k, v) -> put(k, v) }
        put("pad", "x".repeat(ChatWire.REPLY_LIMIT_BYTES))
      }))
      is FaultAction.Hold -> deferredHolds.set(f.gate)
      else -> applyFault(f)
    }
  }

  private fun applyFault(f: FaultAction) {
    when (f) {
      FaultAction.Revoke -> revoke()
      is FaultAction.SwitchAccount -> switchAccount(f.account)
      is FaultAction.Delay -> clock.advance(f.millis)
      is FaultAction.Run -> f.block()
      else -> Unit
    }
  }

  private fun takeFault(method: String, point: FaultPoint): FaultAction? {
    val i = faults.indexOfFirst { it.method == method && it.point == point }
    if (i < 0) return null
    val f = faults[i]
    f.times--
    if (f.times <= 0) faults.removeAt(i)
    return f.action
  }

  private class PlannedFault(val method: String, val point: FaultPoint, val action: FaultAction, var times: Int)

  // ── Le risposte ──────────────────────────────────────────────────────────────────────────────────────────────────

  /** Ogni risposta porta in cima `protocol` e `capabilities`, come quelle del provider vero. */
  internal fun decorate(o: JsonObject): JsonObject = JsonObject(
    o + mapOf(
      "protocol" to JsonPrimitive(AccountProtocol.PROTOCOL),
      "capabilities" to JsonArray(caps.sorted().map(::JsonPrimitive)),
    ),
  )

  private fun refuse(reason: String, g: String? = null): JsonObject = decorate(buildJsonObject {
    put("ok", false)
    put("reason", reason)
    g?.let { put("g", it) }
  })

  private fun unknownMethod(method: String): JsonObject =
    if (oldUnknownForm) decorate(buildJsonObject { put("error", "metodo sconosciuto: $method") })
    else refuse("unknown_method")

  internal fun grantedNow(): Boolean {
    val s = disk.session ?: return false
    val rec = disk.grants[s.account] ?: return false
    return rec.state == "granted" && rec.install == disk.mailInstall && disk.g != null
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La base
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private fun hello(r: JsonObject): JsonObject {
    val wanted = r.o("contract")
    val mailMax = wanted?.l("max")?.toInt() ?: 1
    if (mailMax < contractRange.first) return refuse("client_too_old")
    val s = disk.session
    val rec = s?.let { disk.grants[it.account] }
    val state = when {
      s == null || rec == null -> "not_asked"
      rec.install != disk.mailInstall -> "not_asked"
      else -> rec.state
    }
    val granted = state == "granted" && disk.g != null && disk.people != null && !lockedOn
    if (lockedOn && s != null) return refuse("locked")
    val body = buildJsonObject {
      put("ok", true)
      put("signedIn", s != null)
      putJsonArray("wipes") {
        for (w in disk.wipes) add(buildJsonObject { put("id", w.id); put("account", w.account); put("at", w.at) })
      }
      putJsonObject("grant") {
        put("state", state)
        if (granted) put("g", disk.g)
      }
      if (granted && s != null) {
        val q = queue()
        putJsonObject("account") { put("id", s.account) }
        put("persona", s.persona)
        putJsonObject("me") {
          put("pid", idFrom("pid", s.persona, "me"))
          put("name", s.name)
          put("mineral", idFrom("minerale", s.persona, "me"))
        }
        putJsonObject("contract") { put("min", contractRange.first); put("max", contractRange.last) }
        putJsonObject("types") { put("min", typesRange.first); put("max", typesRange.last) }
        putJsonObject("limits") {
          put("textChars", ChatWire.TEXT_MAX_CHARS)
          put("textBytes", ChatWire.TEXT_MAX_UTF8)
          put("fileBytes", FILE_LIMIT)
          put("thumbBytes", ChatWire.THUMB_MAX_BYTES)
          put("groupMembers", 100)
          put("replyBytes", ChatWire.REPLY_LIMIT_BYTES)
          put("pageItems", ChatWire.PAGE_ITEMS)
        }
        putJsonObject("push") {
          put("state", pushState.wire)
          pushWhy?.let { put("why", it) }
        }
        put("storeAlerts", if (storeAlertsOn) "on" else "off")
        putJsonObject("queue") {
          put("id", q.id)
          put("pending", q.items.size)
          q.items.firstOrNull()?.let { put("oldestAt", it.createdAt) }
        }
        put("otherDevices", otherDevicesCount)
      }
    }
    return decorate(body)
  }

  private fun wipeDone(r: JsonObject): JsonObject {
    val id = r.s("id") ?: return buildJsonObject { put("ok", false); put("reason", "bad_request") }
    disk.wipes.removeAll { it.id == id }
    return buildJsonObject { put("ok", true) }
  }

  private fun settings(ctx: Ctx, r: JsonObject): JsonObject {
    val p = people()
    val receipts = r.b("receipts")
    val typing = r.b("typing")
    val presence = r.b("presence")
    val quiet = r.a("quiet")?.map { it.str() }
    val mailAlerts = r.s("mailAlerts")?.let { if (it == "on") true else if (it == "off") false else throw BadRequest("mailAlerts") }
    exit(ctx)
    receipts?.let { p.receipts = it }
    typing?.let { p.typing = it }
    presence?.let {
      if (!it && p.presence) endPresence()
      p.presence = it
    }
    quiet?.let { p.quiet.clear(); p.quiet.addAll(it) }
    mailAlerts?.let { p.mailAlerts = it }
    return after(ctx, buildJsonObject {
      put("receipts", p.receipts)
      put("typing", p.typing)
      put("presence", p.presence)
      putJsonArray("quiet") { p.quiet.sorted().forEach { add(JsonPrimitive(it)) } }
      p.mailAlerts?.let { put("mailAlerts", if (it) "on" else "off") }
    })
  }

  private fun contacts(ctx: Ctx, r: JsonObject): JsonObject {
    val p = people()
    val since = r.l("since")
    if (since != null && since == p.version && r.s("after") == null) {
      exit(ctx)
      return after(ctx, buildJsonObject { put("version", p.version); put("notModified", true) })
    }
    val offset = r.s("after")?.let { unb64(it)?.toString(Charsets.UTF_8)?.removePrefix("rubrica|")?.toIntOrNull() ?: throw BadRequest("after") } ?: 0
    val entries: List<Pair<Boolean, JsonObject>> = p.contacts.values.map { true to personJson(it) } +
      p.groups.values.filter { !it.definitive }.map { false to groupJson(it) }
    val people = ArrayList<JsonObject>()
    val groups = ArrayList<JsonObject>()
    var used = 2_000
    var i = offset
    while (i < entries.size) {
      val (isPerson, json) = entries[i]
      val size = ChatWire.itemBytes(json)
      if (people.size + groups.size > 0 && used + size > ChatWire.REPLY_LIMIT_BYTES) break
      used += size
      if (isPerson) people += json else groups += json
      i++
    }
    exit(ctx)
    return after(ctx, buildJsonObject {
      put("version", p.version)
      put("people", JsonArray(people))
      put("groups", JsonArray(groups))
      putJsonObject("requests") { put("count", p.requests) }
      put("more", i < entries.size)
      if (i < entries.size) put("after", b64("rubrica|$i".toByteArray()))
    })
  }

  private fun personJson(c: FakeContact) = buildJsonObject {
    put("pid", c.pid)
    put("name", c.name)
    put("initials", PampaAccountClient.initialsOf(c.name))
    put("mineral", c.mineral)
    put("verified", c.verified)
    c.how?.let { put("how", it) }
    c.notice?.let { put("notice", it) }
    put("blockedByMe", c.blocked)
    put("sealed", sealState(c.cid) is SealRite.State.Active)
  }

  /** Un gruppo della rubrica (§ 1.5, M-22): i membri in ordine d'ingresso, il minerale anche di chi non è un contatto. */
  internal fun groupJson(g: FakeGroup) = buildJsonObject {
    put("cid", g.cid)
    put("name", g.name)
    putJsonArray("admins") { g.admins.forEach { add(JsonPrimitive(wirePid(it))) } }
    g.protectedPid?.let { put("protected", wirePid(it)) }
    putJsonArray("members") {
      for ((pid, since) in g.members) add(buildJsonObject {
        put("pid", pid)
        put("name", people().contacts.values.firstOrNull { it.pid == pid }?.name ?: "Membro")
        put("mineral", idFrom("minerale", pid))
        put("since", since)
        // F8.132 · Domanda 1: la casella chiusa vista in due giorni diversi.
        if (goneForGroups(pid)) put("gone", true)
      })
    }
    put("rev", g.rev)
    put("iAdmin", "me" in g.admins)
    put("managing", g.managingJson())
    g.removedUntil?.let { until -> putJsonObject("removed") { put("until", until) } }
    writingJson(g)?.let { put("writing", it) }
  }

  private fun pull(ctx: Ctx, r: JsonObject): JsonObject {
    val q = queue()
    val max = (r.l("max") ?: ChatWire.PAGE_ITEMS.toLong()).toInt().coerceIn(1, ChatWire.PAGE_ITEMS)
    val page = ArrayList<FakeItem>()
    var used = 1_000
    for (item in q.items) {
      if (page.size >= max) break
      val size = ChatWire.itemBytes(item.json)
      if (page.isNotEmpty() && used + size > ChatWire.REPLY_LIMIT_BYTES) break
      used += size
      page += item
    }
    exit(ctx)
    for (item in page) item.delivered = true
    page.lastOrNull()?.let { q.deliveredUpTo = maxOf(q.deliveredUpTo, it.seq) }
    return after(ctx, buildJsonObject {
      put("queue", q.id)
      put("items", JsonArray(page.map { it.json }))
      put("more", page.size < q.items.size)
    })
  }

  private fun ack(ctx: Ctx, r: JsonObject): JsonObject {
    val q = queue()
    val queueId = r.sReq("queue")
    val upTo = r.lReq("upTo")
    if (queueId != q.id) throw Refusal("stale_queue")
    val effective = minOf(upTo, q.deliveredUpTo)
    exit(ctx)
    q.items.removeAll { it.seq <= effective }
    val alerts = ArrayList<JsonObject>()
    for (ring in q.rings.values) {
      if (ring.seq > effective || ring.settled) continue
      if (ring.phase == RingPhase.WAITING) {
        ring.phase = RingPhase.MAIL
        ring.ring = true
        ring.decidedAt = clock.now
      } else if (ring.ring == null) {
        ring.ring = false
      }
      alerts += buildJsonObject { put("seq", ring.seq); put("ring", ring.ring == true) }
    }
    return after(ctx, buildJsonObject {
      put("left", q.items.size)
      put("alerts", JsonArray(alerts))
    })
  }

  private fun alert(ctx: Ctx, r: JsonObject): JsonObject {
    val q = queue()
    if (r.sReq("queue") != q.id) throw Refusal("stale_queue")
    val results = r.a("results")?.map { it.obj() } ?: throw BadRequest("results")
    val parsed = results.map { it.lReq("seq") to it.sReq("result").also { v -> if (v !in setOf("shown", "muted", "denied")) throw BadRequest("result") } }
    exit(ctx)
    for ((seq, result) in parsed) q.rings[seq]?.let { if (it.alerted == null) it.alerted = result }
    return after(ctx, JsonObject(emptyMap()))
  }

  // ── L'invio (§ 3.1) ──────────────────────────────────────────────────────────────────────────────────────────────

  private fun send(ctx: Ctx, r: JsonObject): JsonObject {
    val p = people()
    val cid = r.sReq("cid")
    val mid = r.sReq("mid")
    val body = r.o("body") ?: throw BadRequest("body")
    for (k in r.keys) if (k !in setOf("cid", "mid", "body", "g")) throw Refusal("unsupported")
    checkMid(mid)
    val conv = conversation(cid)
    checkBody(body, conv)
    // F8.132 · Domanda 1: in un gruppo dove lo Store non scrive, Mail tiene il messaggio e mostra la riga.
    if (conv.group && people().groups[cid]?.let(::writingJson) != null && p.sends[mid] == null) throw Refusal("not_ready")
    sealSendCheck(cid)
    val hash = sha256("$cid|${canonical(body)}")
    val existing = p.sends[mid]
    if (existing != null) {
      if (existing.hash != hash) throw Refusal("mid_reused")
      val state = stateOf(existing)
      if (state == ChatDeliveryState.FAILED || state == ChatDeliveryState.PARTIAL) {
        exit(ctx)
        retry(existing, conv)
        return after(ctx, buildJsonObject { put("state", ChatDeliveryState.QUEUED.wire); put("at", existing.at) })
      }
      exit(ctx)
      return after(ctx, buildJsonObject { put("state", state.wire); put("at", existing.at) })
    }
    val record = FakeSend(mid, cid, hash, clock.now, conv.group)
    for (pid in conv.recipients) record.deliveries[pid] = FakeDelivery(pid)
    p.sends[mid] = record
    fire(ctx.method, FaultPoint.SEND_PREPARED)
    for (pid in conv.recipients) p.outbox += FakeEnvelope(mid, pid)
    fire(ctx.method, FaultPoint.SEND_OUTBOX)
    try {
      exit(ctx)
    } catch (e: StaleAtExit) {
      p.outbox.removeAll { it.mid == mid }
      p.sends.remove(mid)
      throw e
    }
    record.stage = SendStage.QUEUED
    // F8.115c · Un messaggio sigillato fa partire il richiamo (al più una volta al giorno), come nello Store.
    if (sealState(cid) is SealRite.State.Active) riteSentSealed(cid)
    return after(ctx, buildJsonObject { put("state", ChatDeliveryState.QUEUED.wire); put("at", record.at) })
  }

  internal class Conversation(val cid: String, val group: Boolean, val recipients: List<String>, val authors: Set<String>)

  internal fun conversation(cid: String): Conversation {
    val p = people()
    p.contacts.values.firstOrNull { it.cid == cid }?.let { return Conversation(cid, false, listOf(it.pid), setOf(it.pid)) }
    // F8.132b · Neon B4 (§ 3.8 punto 4 bis): a chi è `gone` non si manda, come lo Store vero.
    p.groups[cid]?.takeIf { it.meInside }?.let { g -> return Conversation(cid, true, g.members.keys.filter { !goneForGroups(it) }, g.members.keys) }
    throw Refusal("unknown_conversation")
  }

  internal fun checkMid(mid: String) {
    if (unb64(mid)?.size != 16) throw BadRequest("mid")
  }

  /** Il corpo nella forma di Mail (§ 1.5, C3): `text`, `re {mid, from}` con `from` = `"me"` o un `pid` della conversazione, `seal {k}`. */
  private fun checkBody(body: JsonObject, conv: Conversation) {
    for (k in body.keys) if (k !in setOf("text", "re", "seal")) throw Refusal("unsupported")
    val text = body.sReq("text")
    if (text.length > ChatWire.TEXT_MAX_CHARS || text.toByteArray(Charsets.UTF_8).size > ChatWire.TEXT_MAX_UTF8) throw Refusal("too_large")
    // Il peso della busta più grossa dello stesso invio, copia compresa: oltre 60 KB, `too_large` (§ 2.3).
    val escaped = text.count { it < ' ' || it == '"' || it == '\\' } * 5
    if (text.toByteArray(Charsets.UTF_8).size + escaped + (if (conv.group) 600 else 300) > 60_000) throw Refusal("too_large")
    body.o("re")?.let { re ->
      for (k in re.keys) if (k !in setOf("mid", "from")) throw Refusal("unsupported")
      checkMid(re.sReq("mid"))
      val from = re.sReq("from")
      if (from != ChatRef.ME && from !in conv.authors) throw BadRequest("re.from")
    }
    body.o("seal")?.let { seal ->
      for (k in seal.keys) if (k != "k") throw Refusal("unsupported")
      if (seal.sReq("k") !in setOf("rune", "roccia", "quadro", "sorpresa")) throw BadRequest("seal.k")
    }
  }

  internal fun canonical(e: JsonElement): String = when (e) {
    is JsonObject -> e.entries.sortedBy { it.key }.joinToString(",", "{", "}") { "\"${it.key}\":${canonical(it.value)}" }
    is JsonArray -> e.joinToString(",", "[", "]") { canonical(it) }
    else -> e.toString()
  }

  private fun retry(record: FakeSend, conv: Conversation) {
    val p = people()
    for (d in record.deliveries.values) {
      if (d.phase != DeliveryPhase.FAILED || d.pid !in conv.recipients) continue
      d.phase = DeliveryPhase.PENDING
      d.reason = null
      p.outbox += FakeEnvelope(record.mid, d.pid)
    }
    record.lost = false
    record.emitted = null
  }

  internal fun stateOf(s: FakeSend): ChatDeliveryState {
    if (s.cancelled) return ChatDeliveryState.FAILED
    val ds = s.deliveries.values.filter { it.phase != DeliveryPhase.CANCELLED }
    if (ds.isEmpty()) return ChatDeliveryState.SENT
    val pending = ds.count { it.phase == DeliveryPhase.PENDING }
    val waiting = ds.count { it.phase == DeliveryPhase.WAITING }
    val failed = ds.count { it.phase == DeliveryPhase.FAILED }
    val accepted = ds.count { it.phase == DeliveryPhase.ACCEPTED }
    return when {
      waiting > 0 -> ChatDeliveryState.WAITING
      pending > 0 -> ChatDeliveryState.QUEUED
      failed == 0 -> ChatDeliveryState.SENT
      accepted == 0 -> ChatDeliveryState.FAILED
      else -> ChatDeliveryState.PARTIAL
    }
  }

  private fun read(ctx: Ctx, r: JsonObject): JsonObject {
    val p = people()
    val cid = r.sReq("cid")
    val refs = r.a("refs")?.map { it.obj() } ?: throw BadRequest("refs")
    if (refs.size > ChatWire.MAX_REFS) throw BadRequest("refs")
    conversation(cid)
    exit(ctx)
    for (ref in refs) {
      val from = ref.sReq("from")
      val mid = ref.sReq("mid")
      if (from != ChatRef.ME && p.receipts) _receipts += "letta:$cid:$mid"
      _receipts += "letta-mia:$cid:$mid"
    }
    return after(ctx, JsonObject(emptyMap()))
  }

  private fun attach(ctx: Ctx, r: JsonObject): JsonObject {
    val lease = (r.l("lease") ?: 60L).coerceIn(1, 120)
    val focus = r.s("focus")
    exit(ctx)
    val before = mem.focus
    mem.attachedUntil = clock.now + lease * 1_000
    mem.focus = focus
    if (focus != null && focus != before && people().presence) _channelLog += "ci-sei:$focus"
    return after(ctx, buildJsonObject { put("live", !disk.server.down); put("lease", lease) })
  }

  private fun detach(ctx: Ctx): JsonObject {
    exit(ctx)
    endPresence()
    mem.attachedUntil = 0
    mem.focus = null
    return after(ctx, JsonObject(emptyMap()))
  }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // I lavori fuori dalla chiamata: consegne, ritiri, scadenze, riserva
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private fun tick() {
    synchronized(this) {
      inCall++
      try { pump() } finally { inCall-- }
    }
    deliverNotices()
  }

  /** Tutto ciò che lo Store fa da solo, in sottofondo. Si chiama all'inizio di ogni chiamata e a ogni passo d'orologio. */
  internal fun pump() {
    val p = disk.people ?: return
    val q = disk.queue ?: return
    val now = clock.now
    // Il ritiro dalla casella: in tre passi, con l'identità della busta che ferma i doppioni.
    for (env in disk.server.mailbox.toList()) {
      if (env.index <= p.pickupPoint) continue
      val fresh = env.key !in q.envelopeKeys
      // F8.115d · Domanda 33: un messaggio in chiaro arrivato dove la chat qui è sigillata porta `unsealed: true`.
      val unsealed = fresh && env.kind == ChatWire.Kind.MESSAGE && env.cid != null && arrivedUnsealed(env.cid, env.fields)
      val fields = if (unsealed) JsonObject(env.fields + ("unsealed" to JsonPrimitive(true))) else env.fields
      enqueueRaw(env.kind, env.cid, env.notify, fields, env.key, env.at)
      p.pickupPoint = env.index
      // F8.115c · Un messaggio arrivato muove il rito come nello Store: sigillato porta il fatto «accettato» di chi
      // l'ha scritto, in chiaro (dove il rito è attivo) fa partire il richiamo.
      if (fresh && env.kind == ChatWire.Kind.MESSAGE && env.cid != null) riteOnArrival(env.cid, env.fields)
    }
    disk.server.mailbox.removeAll { it.index <= p.pickupPoint }
    pumpGroups()
    pumpFiles()
    // Le consegne della coda in uscita.
    for (env in p.outbox.toList()) {
      val send = p.sends[env.mid] ?: run { p.outbox.remove(env); null } ?: continue
      if (send.fileRef != null && !fileUploaded(send.fileRef!!)) continue
      val d = send.deliveries[env.to] ?: continue
      val server = disk.server
      when {
        server.down -> { d.phase = DeliveryPhase.WAITING; d.reason = "offline"; d.until = null }
        server.dailyLimitUntil > now -> { d.phase = DeliveryPhase.WAITING; d.reason = "daily_limit"; d.until = server.dailyLimitUntil }
        env.to in server.full -> { d.phase = DeliveryPhase.WAITING; d.reason = "recipient_full"; d.until = null }
        env.to in server.gone -> {
          d.phase = DeliveryPhase.FAILED; d.reason = "gone"; p.outbox.remove(env)
        }
        else -> {
          d.phase = DeliveryPhase.ACCEPTED; d.reason = null; d.until = null
          p.outbox.remove(env)
          server.delivered.getOrPut(env.mid) { HashMap() }.merge(env.to, 1, Int::plus)
          send.fileRef?.let { markFileSent(it) }
        }
      }
      if (d.phase == DeliveryPhase.WAITING && now - send.at >= 7 * FakeChatClock.DAY) {
        d.phase = DeliveryPhase.FAILED; d.reason = "expired"; d.until = null
        p.outbox.remove(env)
      }
    }
    for (send in p.sends.values) {
      if (send.stage != SendStage.QUEUED) continue
      val state = stateOf(send)
      if (state == ChatDeliveryState.QUEUED || state == send.emitted) continue
      send.emitted = state
      emitStatus(send, state)
    }
    // La coda è di passaggio: 30 giorni, poi un `gap` con `expired`.
    val old = q.items.filter { it.kind != ChatWire.Kind.GAP && now - it.createdAt >= 30 * FakeChatClock.DAY }
    if (old.isNotEmpty()) dropItems(old, "expired")
    q.envelopeKeys.entries.removeAll { now - it.value >= 30 * FakeChatClock.DAY }
    // Chi suona (§ 5.2).
    for (ring in q.rings.values.toList()) {
      if (ring.phase == RingPhase.WAITING && now - ring.createdAt >= RING_WAIT) {
        ring.phase = RingPhase.FALLBACK
        ring.ring = false
        showFallback(ring, sound = true)
      } else if (ring.phase == RingPhase.MAIL && ring.alerted == null && now - ring.decidedAt >= RING_WAIT) {
        ring.phase = RingPhase.MAIL_TIMEOUT
        showFallback(ring, sound = false)
      }
      if (now - ring.createdAt >= FakeChatClock.DAY) q.rings.remove(ring.seq)
    }
    pumpLive()
    if (riteGiroOnCall) pumpSeals()
    if (mem.attachedUntil in 1..now) {
      endPresence(leaseExpired = true)
      mem.attachedUntil = 0
      mem.focus = null
    }
  }

  private fun showFallback(ring: FakeRing, sound: Boolean) {
    val p = people()
    if (!grantedNow()) {
      if (clock.now - lastDailyNotice >= FakeChatClock.DAY) {
        _dailyNotices++
        lastDailyNotice = clock.now
      }
      return
    }
    if (!storeAlertsOn || p.mailAlerts == false || (ring.cid != null && ring.cid in p.quiet)) return
    ring.fallbackShown = true
    _fallbackLog += FallbackShown(clock.now, listOf(ring.seq), sound && p.mailAlerts == true)
  }

  private fun emitStatus(send: FakeSend, state: ChatDeliveryState) {
    val ds = send.deliveries.values.filter { it.phase != DeliveryPhase.CANCELLED }
    val reasonOf = ds.firstOrNull { it.phase == DeliveryPhase.WAITING } ?: ds.firstOrNull { it.phase == DeliveryPhase.FAILED }
    enqueue(ChatWire.Kind.STATUS, send.cid, notify = false, fields = buildJsonObject {
      put("mid", send.mid)
      put("state", state.wire)
      if (send.lost) put("reason", "lost")
      else if (state != ChatDeliveryState.SENT) reasonOf?.reason?.let { put("reason", it) }
      if (state == ChatDeliveryState.WAITING) reasonOf?.until?.let { put("until", it) }
      if (send.group) putJsonObject("to") {
        put("total", ds.size)
        put("accepted", ds.count { it.phase == DeliveryPhase.ACCEPTED })
        put("waiting", ds.count { it.phase == DeliveryPhase.WAITING || it.phase == DeliveryPhase.PENDING })
        put("failed", ds.count { it.phase == DeliveryPhase.FAILED })
      }
    })
  }

  // ── La coda di Mail ──────────────────────────────────────────────────────────────────────────────────────────────

  internal fun queue(): FakeQueue = disk.queue ?: throw Refusal("no_people")

  internal fun people(): FakePeople = disk.people ?: throw Refusal("no_people")

  /** Una voce nuova nella coda di Mail, con l'avviso `chat`. */
  internal fun enqueue(kind: String, cid: String?, notify: Boolean, fields: JsonObject) =
    enqueueRaw(kind, cid, notify, fields, envelopeKey = null, at = null)

  private fun enqueueRaw(kind: String, cid: String?, notify: Boolean, fields: JsonObject, envelopeKey: String?, at: Long?) {
    val q = disk.queue ?: return
    val p = disk.people ?: return
    if (envelopeKey != null) {
      if (envelopeKey in q.envelopeKeys) return
      q.envelopeKeys[envelopeKey] = clock.now
    }
    // Una conversazione da cui sono uscito, o un contatto bloccato: non arriva niente. Con l'uscita da confermare le
    // voci del gruppo stanno da parte (§ 3.8 punto 9): tornano con `restored`, si buttano alla scadenza.
    if (cid != null && kind != ChatWire.Kind.GAP && kind != ChatWire.Kind.STATUS) {
      p.groups[cid]?.let { g ->
        val event = if (kind == ChatWire.Kind.GROUP) fields.s("event") else null
        if (g.definitive && event !in setOf("removed", "left")) return
        if (g.removedUntil != null && event !in setOf("removed", "restored")) {
          g.held += FakeHeldItem(kind, notify, fields, at)
          return
        }
      }
      p.contacts.values.firstOrNull { it.cid == cid }?.let { if (it.blocked) return }
    }
    val shouldNotify = notify && (cid == null || cid !in p.quiet)
    val seq = q.nextSeq++
    var json = buildJsonObject {
      put("seq", seq)
      put("kind", kind)
      cid?.let { put("cid", it) }
      put("at", at ?: clock.now)
      put("notify", shouldNotify)
      fields.forEach { (k, v) -> put(k, v) }
    }
    if (ChatWire.itemBytes(json) > ChatWire.ITEM_LIMIT_BYTES) {
      // Una voce fuori misura: al suo posto un `gap` con `oversize` (§ 1.5). Il suo `seq` non si riusa.
      addGap(listOf("oversize"), fromSeq = seq, toSeq = seq, from = at ?: clock.now, to = at ?: clock.now, cids = listOfNotNull(cid), lost = 1)
      return
    }
    q.items += FakeItem(seq, kind, json, shouldNotify, cid, clock.now)
    if (shouldNotify) q.rings[seq] = FakeRing(seq, cid, clock.now)
    trimQueue()
    notice(ChatWire.What.CHAT)
  }

  private fun trimQueue() {
    val q = disk.queue ?: return
    val regular = q.items.filter { it.kind != ChatWire.Kind.GAP }
    if (regular.size <= queueCapItems) return
    dropItems(regular.take(regular.size - queueCapItems), "overflow")
  }

  /** Butta le voci più vecchie e lascia **una** voce `gap` che lo dice (posto riservato, fusa con le vicine). */
  private fun dropItems(dropped: List<FakeItem>, cause: String) {
    val q = disk.queue ?: return
    q.items.removeAll(dropped.toSet())
    for (d in dropped) q.rings.remove(d.seq)
    addGap(
      listOf(cause),
      fromSeq = dropped.minOf { it.seq },
      toSeq = dropped.maxOf { it.seq },
      from = dropped.minOf { it.json.l("at") ?: it.createdAt },
      to = dropped.maxOf { it.json.l("at") ?: it.createdAt },
      cids = dropped.mapNotNull { it.cid }.distinct(),
      lost = dropped.size,
    )
  }

  internal fun addGap(causes: List<String>, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?, cids: List<String>, lost: Int?) {
    val q = disk.queue ?: return
    // Più `gap` vicini si fondono in uno, anche con cause diverse; mai uno già consegnato (uguale finché non confermi).
    val near = q.items.lastOrNull { it.kind == ChatWire.Kind.GAP && !it.delivered && overlaps(it.json, fromSeq, toSeq, from, to) }
    if (near != null) {
      val o = near.json
      val mergedCauses = (o.a("causes")!!.map { it.str() } + causes).distinct()
      val mergedLost = if (o.l("lost") != null && lost != null) o.l("lost")!!.toInt() + lost else null
      near.json = gapJson(
        near.seq, near.createdAt, mergedCauses,
        minOrNull(o.l("fromSeq"), fromSeq), maxOrNull(o.l("toSeq"), toSeq),
        minOrNull(o.l("from"), from), maxOrNull(o.l("to"), to),
        ((o.a("cids")?.map { it.str() } ?: emptyList()) + cids).distinct(), mergedLost,
      )
      return
    }
    val seq = q.nextSeq++
    q.items += FakeItem(seq, ChatWire.Kind.GAP, gapJson(seq, clock.now, causes, fromSeq, toSeq, from, to, cids, lost), false, null, clock.now)
    // Al più 100 `gap`: oltre, i due più vecchi ancora non consegnati si fondono.
    val gaps = q.items.filter { it.kind == ChatWire.Kind.GAP && !it.delivered }
    if (gaps.size > MAX_GAPS) {
      val (a, b) = gaps[0] to gaps[1]
      q.items.remove(a)
      val oa = a.json
      val ob = b.json
      b.json = gapJson(
        b.seq, b.createdAt, (oa.a("causes")!!.map { it.str() } + ob.a("causes")!!.map { it.str() }).distinct(),
        minOrNull(oa.l("fromSeq"), ob.l("fromSeq")), maxOrNull(oa.l("toSeq"), ob.l("toSeq")),
        minOrNull(oa.l("from"), ob.l("from")), maxOrNull(oa.l("to"), ob.l("to")),
        ((oa.a("cids")?.map { it.str() } ?: emptyList()) + (ob.a("cids")?.map { it.str() } ?: emptyList())).distinct(),
        if (oa.l("lost") != null && ob.l("lost") != null) (oa.l("lost")!! + ob.l("lost")!!).toInt() else null,
      )
    }
    notice(ChatWire.What.CHAT)
  }

  private fun overlaps(o: JsonObject, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?): Boolean {
    val a1 = o.l("fromSeq")
    val a2 = o.l("toSeq")
    if (a1 != null && a2 != null && fromSeq != null && toSeq != null) return fromSeq <= a2 + 1 && toSeq >= a1 - 1
    val t1 = o.l("from")
    val t2 = o.l("to")
    if (t1 != null && t2 != null && from != null && to != null) return from <= t2 && to >= t1
    return false
  }

  private fun gapJson(seq: Long, at: Long, causes: List<String>, fromSeq: Long?, toSeq: Long?, from: Long?, to: Long?, cids: List<String>, lost: Int?) =
    buildJsonObject {
      put("seq", seq)
      put("kind", ChatWire.Kind.GAP)
      put("at", at)
      put("notify", false)
      putJsonArray("causes") { causes.forEach { add(JsonPrimitive(it)) } }
      fromSeq?.let { put("fromSeq", it) }
      toSeq?.let { put("toSeq", it) }
      from?.let { put("from", it) }
      to?.let { put("to", it) }
      putJsonArray("cids") { cids.forEach { add(JsonPrimitive(it)) } }
      lost?.let { put("lost", it) }
    }

  private fun minOrNull(a: Long?, b: Long?) = if (a == null) b else if (b == null) a else minOf(a, b)
  private fun maxOrNull(a: Long?, b: Long?) = if (a == null) b else if (b == null) a else maxOf(a, b)

  // ── Gli avvisi ───────────────────────────────────────────────────────────────────────────────────────────────────

  internal fun notice(what: String) {
    synchronized(this) { pendingNotices += what }
  }

  /** Consegna gli avvisi raccolti, mai dentro una chiamata (il cliente rilegge dallo Store a ogni avviso). */
  private fun deliverNotices() {
    val batch = synchronized(this) {
      if (inCall > 0 || pendingNotices.isEmpty()) return
      val b = pendingNotices.toList()
      pendingNotices.clear()
      when (noticeMode) {
        NoticeMode.DROP -> return
        NoticeMode.HELD -> {
          heldNotices += b
          return
        }
        else -> b
      }
    }
    val listener = onNotice ?: return
    listener(batch)
    if (noticeMode == NoticeMode.DOUBLE) listener(batch)
  }

  /** Esegue un comando di scena: sotto la serratura del finto, poi gli avvisi. */
  internal fun <T> scene(block: () -> T): T {
    val r = synchronized(this) {
      inCall++
      try {
        val v = block()
        pump()
        v
      } finally {
        inCall--
      }
    }
    deliverNotices()
    return r
  }

  // ── Gli id ───────────────────────────────────────────────────────────────────────────────────────────────────────

  /** Un id di 16 byte ricavato dalle parti: come gli id stabili di M-46, ma senza crittografia. */
  internal fun idFrom(vararg parts: String): String =
    b64(java.security.MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|").toByteArray()).copyOf(16))

  internal fun meId(): String = idFrom("pid", disk.session?.persona ?: "", "me")

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La scena
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  override fun signIn(account: String, name: String) = scene {
    endSession()
    val persona = disk.personas.getOrPut(account) { idFrom("persona", account, (disk.personaSerial++).toString()) }
    disk.session = FakeSession(account, name, persona)
    newStateFor()
    rotateG()
    notice(AccountProtocol.What.STATE)
  }

  override fun appearance(global: Map<String, String>, override: Map<String, String>?, follow: Boolean) = scene {
    writeAppearance(global, override, follow)
  }

  private fun newStateFor() {
    val generation = ids.id16()
    disk.people = FakePeople(generation)
    disk.queue = FakeQueue(ids.id16(), generation)
  }

  override fun grant() = scene {
    val s = disk.session ?: error("nessun account dentro")
    disk.grants[s.account] = FakeGrant("granted", disk.mailInstall)
    rotateG()
    notice(ChatWire.What.CHAT)
  }

  override fun deny() = scene {
    val s = disk.session ?: error("nessun account dentro")
    disk.grants[s.account] = FakeGrant("denied", disk.mailInstall)
    closeAll()
    rotateG()
    notice(ChatWire.What.CHAT)
  }

  override fun revoke() = scene {
    val s = disk.session ?: return@scene
    disk.grants[s.account]?.state = "denied"
    closeAll()
    rotateG()
    notice(ChatWire.What.CHAT)
  }

  override fun signOut() = scene {
    endSession()
    rotateG()
    notice(AccountProtocol.What.STATE)
  }

  override fun switchAccount(account: String, name: String) {
    signOut()
    signIn(account, name)
  }

  override fun remoteWipe() = scene {
    val s = disk.session ?: return@scene
    disk.wipes += FakeWipe(ids.id16(), s.account, clock.now)
    // L'orologio finto può restare fermo fra due uscite. Ogni uscita deve avere un segno nuovo.
    disk.remoteExitAt = maxOf(clock.now, disk.remoteExitAt + 1)
    endSession()
    rotateG()
    notice(AccountProtocol.What.STATE)
    notice(AccountProtocol.What.WIPED)
  }

  override fun newPersona() = scene {
    val s = disk.session ?: return@scene
    s.persona = idFrom("persona", s.account, (disk.personaSerial++).toString())
    disk.personas[s.account] = s.persona
    closeAll()
    newStateFor()
    rotateG()
    notice(AccountProtocol.What.PEOPLE)
    notice(ChatWire.What.CHAT)
  }

  override fun reinstallMail() = scene {
    disk.mailInstall++
    closeAll()
    rotateG()
  }

  override fun locked(on: Boolean) = scene { lockedOn = on }

  override fun notAllowed(on: Boolean) = scene { notAllowedOn = on }

  private fun endSession() {
    closeAll()
    disk.session = null
    disk.people = null
    disk.queue = null
    disk.server.mailbox.clear()
  }

  /** Alla revoca e al cambio di account (§ 1.2): aggancio, presenza, biglietti, flussi e chiavi in memoria, chiusi insieme. */
  private fun closeAll() {
    endPresence()
    mem.attachedUntil = 0
    mem.focus = null
    for (t in mem.tickets.values) t.cancelled = true
    for (s in mem.openStreams.toList()) s.closeByStore()
    mem.openStreams.clear()
    disk.people?.files?.values?.forEach { f ->
      for (a in f.attempts.values) if (a.state == ChatFileState.WRITING || a.state == ChatFileState.RECEIVED) {
        if (a.commit == null) a.state = ChatFileState.CANCELLED
      }
    }
  }

  private fun rotateG() {
    disk.g = if (disk.session != null && disk.grants[disk.session!!.account]?.let { it.state == "granted" && it.install == disk.mailInstall } == true) ids.id16() else null
  }

  override fun addContact(name: String, verified: Boolean): String = scene {
    val p = people()
    val s = disk.session!!
    val pid = idFrom("pid", s.persona, name, p.contacts.size.toString())
    val cid = idFrom("cid", s.persona, pid)
    p.contacts[pid] = FakeContact(pid, cid, name, idFrom("minerale", pid), verified)
    p.version++
    notice(AccountProtocol.What.PEOPLE)
    pid
  }

  override fun cidOf(pid: String): String = synchronized(this) { people().contacts[pid]?.cid ?: error("$pid non è un contatto") }

  override fun addGroup(name: String, members: List<String>, iAmAdmin: Boolean, otherAdmins: List<String>, protectedPid: String?): String = scene {
    val p = people()
    val cid = idFrom("gruppo", disk.session!!.persona, name, p.groups.size.toString())
    val g = FakeGroup(cid, name)
    for (m in members) g.members[m] = clock.now
    if (iAmAdmin) g.admins += "me"
    for (a in otherAdmins) {
      require(a in g.members) { "un amministratore sta fra i membri" }
      g.admins += a
    }
    if (g.admins.isEmpty()) g.admins += members.first()
    g.protectedPid = when (protectedPid) {
      null -> null
      ChatRef.ME -> g.admins.first()
      else -> localPid(protectedPid).also { g.admins += it }
    }
    p.groups[cid] = g
    p.version++
    notice(AccountProtocol.What.PEOPLE)
    cid
  }

  override fun incoming(cid: String, from: String, text: String, at: Long?, mid: String?, re: ChatQuote?): String =
    incomingText(cid, from, text, at, mid, re)

  /** Un messaggio in arrivo quando lo Store non conosce l'autore citato. */
  fun incoming(
    cid: String,
    from: String,
    text: String,
    re: ChatReceivedQuote.WithoutAuthor,
    at: Long? = null,
    mid: String? = null,
  ): String = incomingText(cid, from, text, at, mid, re)

  private fun incomingText(cid: String, from: String, text: String, at: Long?, mid: String?, re: ChatReceivedQuote?): String = scene {
    val m = mid ?: ids.id16()
    arrive(ChatWire.Kind.MESSAGE, cid, notify = true, at = at ?: clock.now, envelope = "$from|$cid|${ids.id16()}", fields = buildJsonObject {
      put("mid", m)
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.TEXT)
        put("text", text)
        putReceivedQuote(re)
      }
      put("seed", sealSeed(cid, from, m))
    })
    m
  }

  override fun incomingFromMe(cid: String, text: String, mid: String?): String = scene {
    val m = mid ?: ids.id16()
    arrive(ChatWire.Kind.MESSAGE, cid, notify = false, at = clock.now, envelope = "me|$cid|${ids.id16()}", fields = buildJsonObject {
      put("mid", m)
      put("from", ChatRef.ME)
      putJsonObject("body") { put("t", ChatWire.Body.TEXT); put("text", text) }
      put("seed", sealSeed(cid, ChatRef.ME, m))
    })
    m
  }

  override fun incomingShare(cid: String, from: String, app: String) = scene {
    arrive(ChatWire.Kind.MESSAGE, cid, notify = false, at = clock.now, envelope = "$from|$cid|${ids.id16()}", fields = buildJsonObject {
      put("mid", ids.id16())
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.SHARE)
        put("app", app)
        put("label", "Una cosa condivisa da ${app.substringAfterLast('.').replaceFirstChar { it.uppercase() }}")
        put("link", ids.id16())
      }
    })
  }

  override fun incomingGroupInvite(cid: String, from: String, groupName: String) = scene {
    val invite = ids.id16()
    people().groupInvites += invite
    arrive(ChatWire.Kind.MESSAGE, cid, notify = true, at = clock.now, envelope = "$from|$cid|${ids.id16()}", fields = buildJsonObject {
      put("mid", ids.id16())
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.GROUP_INVITE)
        put("name", groupName)
        put("by", from)
        put("invite", invite)
      }
    })
  }

  override fun incomingFile(cid: String, from: String, name: String, mime: String, bytes: ByteArray, sealedWith: String?): String =
    scene { arriveFile(cid, from, name, mime, bytes, sealedWith) }

  /** Un file in arrivo con una citazione, anche se manca l'autore citato. */
  fun incomingFile(cid: String, from: String, name: String, mime: String, bytes: ByteArray, re: ChatReceivedQuote): String =
    scene { arriveFile(cid, from, name, mime, bytes, sealedWith = null, re = re) }

  override fun incomingSealed(cid: String, from: String, s: String, text: String): String = scene {
    val mid = ids.id16()
    val inner = buildJsonObject { put("t", ChatWire.Body.TEXT); put("text", text) }
    arrive(ChatWire.Kind.MESSAGE, cid, notify = true, at = clock.now, envelope = "$from|$cid|${ids.id16()}", fields = buildJsonObject {
      put("mid", mid)
      put("from", from)
      putJsonObject("body") {
        put("t", ChatWire.Body.SEALED)
        put("s", s)
        put("k", "testo")
        put("c", sealBlob(s, mid, from, inner))
      }
      put("seed", sealSeed(cid, from, mid))
    })
    mid
  }

  override fun groupEvent(cid: String, event: String, rev: Long, who: String?, target: String?, name: String?) =
    scene { sceneGroupEvent(cid, event, rev, who, target, name) }

  /** Chi fa i gesti della scena: un altro amministratore, se c'è (altrimenti io). */
  private fun otherAdmin(g: FakeGroup): String = g.admins.firstOrNull { it != "me" } ?: meId()

  override fun removedFromGroup(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    g.rev++
    g.removedUntil = clock.now + GROUP_EXIT_DAYS * FakeChatClock.DAY
    groupItem(g, "removed", who = otherAdmin(g), target = meId(), name = null, until = g.removedUntil)
    people().version += 1
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun restoredToGroup(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.removedUntil != null } ?: return@scene
    g.removedUntil = null
    g.rev++
    groupItem(g, "restored", who = null, target = meId(), name = null)
    val held = g.held.toList()
    g.held.clear()
    for (h in held) enqueueRaw(h.kind, cid, h.notify, h.fields, envelopeKey = null, at = h.at)
    people().version += 1
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun groupPaused(cid: String, paused: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    if ((g.pausedSince != null) == paused) return@scene
    g.rev++
    managingChange(g) {
      g.pausedSince = if (paused) clock.now else null
      if (paused) groupItem(g, "paused", who = null, target = null, name = null)
    }
  }

  override fun removeMember(cid: String, pid: String) = scene {
    val g = people().groups[cid] ?: return@scene
    g.rev++
    dropMember(g, pid)
    groupItem(g, "removed", who = otherAdmin(g), target = pid, name = null)
  }

  override fun setAdmin(cid: String, pid: String, on: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    val who = localPid(pid)
    if ((who in g.admins) == on) return@scene
    g.rev++
    if (on) g.admins += who else g.admins -= who
    groupItem(g, "admin", who = otherAdmin(g), target = wirePid(who), name = null)
    if (!on && g.protectedPid == who) {
      g.protectedPid = null
      groupItem(g, "protected", who = wirePid(who), target = null, name = null)
    }
    people().version += 1
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun passProtection(cid: String, to: String?) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    val by = g.protectedPid ?: return@scene
    val next = to?.let { localPid(it) }
    g.rev++
    next?.let { g.admins += it }
    g.protectedPid = next
    groupItem(g, "protected", who = wirePid(by), target = next?.let { wirePid(it) }, name = null)
    people().version += 1
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun serverSeesMeAdmin(cid: String, on: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    if (g.serverSeesMe == on) return@scene
    managingChange(g) {
      g.serverSeesMe = on
      if (!on) groupItem(g, "integrity", who = null, target = null, name = null, what = "server")
    }
  }

  override fun groupConflicts(cid: String, times: Int) = scene {
    people().groups[cid]?.conflicts = times
  }

  override fun tokenSpoiled(cid: String, by: String, row: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    // La prova è di chi ha la riga: sul mio telefono arriva solo per la mia, e il mio Store la rifà (l'atto `gettone`).
    if (localPid(row) != "me") return@scene
    groupItem(g, "integrity", who = by, target = null, name = null, what = "token")
    logGroupAct(g, "gettone:$by")
  }

  override fun actRejected(cid: String, by: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    groupItem(g, "integrity", who = by, target = null, name = null, what = "act")
  }

  override fun groupSplit(cid: String, proven: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    if (!proven) {
      groupItem(g, "integrity", who = null, target = null, name = null, what = "stuck")
      return@scene
    }
    managingChange(g) {
      g.forked = true
      groupItem(g, "integrity", who = null, target = null, name = null, what = "forked")
    }
  }

  override fun rotationPending(cid: String, on: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    managingChange(g) { g.rotation = on }
  }

  override fun groupChanged(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    managingChange(g) {
      g.confirm = true
      groupItem(g, "changed", who = null, target = null, name = null)
    }
  }

  override fun groupConfirmed(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    managingChange(g) {
      g.confirm = false
      g.joinConfirmBy = null
    }
  }

  /** F8.132 · Solo del finto (Domanda 1): il gruppo in sospeso da adesso (`managing` `waiting` con `sync`), o di nuovo a posto. */
  fun groupSyncing(cid: String, on: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    managingChange(g) { g.syncSince = if (on) clock.now else null }
  }

  /** F8.132 · Solo del finto (Domanda 1): il gruppo diventa solo da leggere (`writing` `stopped` con `read_only`). */
  fun groupReadOnly(cid: String, on: Boolean) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    g.readOnly = on
    people().version++
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun groupBaseDiscarded(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    // La base della ripresa non torna: si butta, e lo stato si rilegge dalla fila (scelta del finto: confermato).
    managingChange(g) {
      groupItem(g, "integrity", who = null, target = null, name = null, what = "act")
      groupItem(g, "changed", who = null, target = null, name = null)
      g.confirm = false
    }
  }

  override fun joinedGroup(name: String, members: List<String>, admins: List<String>, confirm: Boolean): String = scene {
    val p = people()
    val cid = idFrom("gruppo", "entrato", name, p.groups.size.toString())
    val g = FakeGroup(cid, name)
    for (m in members) g.members[m] = clock.now
    for (a in admins) g.admins += a
    if (g.admins.isEmpty()) g.admins += members.first()
    g.protectedPid = g.admins.first()
    g.confirm = confirm
    // F8.132 · Domanda 1: chi deve confermare il mio ingresso (il primo amministratore, come `who` di `joined`).
    if (confirm) g.joinConfirmBy = g.admins.first()
    p.groups[cid] = g
    groupItem(g, "joined", who = wirePid(g.admins.first()), target = meId(), name = name)
    p.version++
    notice(AccountProtocol.What.PEOPLE)
    cid
  }

  override fun joinRefused(cid: String) = scene {
    val g = people().groups[cid]?.takeIf { it.meInside } ?: return@scene
    groupItem(g, "integrity", who = null, target = null, name = null, what = "join")
    g.definitive = true
    people().version += 1
    notice(AccountProtocol.What.PEOPLE)
  }

  override fun filaLost(cid: String) = scene {
    people().groups[cid]?.filaLost = true
  }

  override fun joinRequest(cid: String, name: String): String = scene {
    val g = people().groups[cid] ?: error("gruppo sconosciuto")
    val id = ids.id16()
    g.joins[id] = name to clock.now
    id
  }

  override fun peerProposesSeal(cid: String, word: String): String = scene { scenePeerProposes(cid, word) }

  override fun peerAcceptsSeal(cid: String, word: String, lost: Boolean) = scene { scenePeerAccepts(cid, word, lost) }

  override fun bothProposeSeal(cid: String, myWord: String, peerWord: String): String = scene { sceneBothPropose(cid, myWord, peerWord) }

  override fun sealActiveElsewhere(cid: String, word: String): String = scene { sceneSealActiveElsewhere(cid, word) }

  override fun peerOpens(cid: String, pid: String, typing: Boolean) = scene { scenePeerOpens(cid, pid, typing) }

  override fun peerTyping(cid: String, pid: String) = scene { scenePeerTyping(cid, pid) }

  override fun peerCloses(cid: String, pid: String) = scene { scenePeerCloses(cid, pid) }

  override fun receipt(cid: String, by: String, mids: List<String>) = scene {
    if (!people().receipts) return@scene
    enqueue(ChatWire.Kind.RECEIPT, cid, notify = false, fields = buildJsonObject {
      put("by", by)
      putJsonArray("mids") { mids.forEach { add(JsonPrimitive(it)) } }
    })
  }

  override fun readElsewhere(cid: String, refs: List<ChatRef>) = scene {
    enqueue(ChatWire.Kind.READ, cid, notify = false, fields = buildJsonObject {
      putJsonArray("refs") { refs.forEach { r -> add(buildJsonObject { put("cid", r.cid); put("from", r.from); put("mid", r.mid) }) } }
    })
  }

  override fun notice(cid: String, what: String) = scene {
    enqueue(ChatWire.Kind.NOTICE, cid, notify = false, fields = buildJsonObject { put("what", what) })
  }

  override fun unknownEnvelope(cid: String, visible: Boolean) = scene {
    enqueue(ChatWire.Kind.UNKNOWN, cid, notify = false, fields = buildJsonObject {
      put("visible", visible)
      put("minStore", "10.0.0")
    })
  }

  override fun inventedItem(kind: String) = scene {
    enqueue(kind, null, notify = false, fields = buildJsonObject { put("novita", true) })
  }

  override fun gap(cause: String, cids: List<String>, from: Long?, to: Long?) = scene {
    addGap(listOf(cause), null, null, from ?: clock.now, to ?: clock.now, cids, null)
  }

  /** Una busta che arriva nella casella sul server: lo Store la ritira subito (o quando ha di nuovo una coda). */
  private fun arrive(kind: String, cid: String, notify: Boolean, at: Long, envelope: String, fields: JsonObject) {
    val server = disk.server
    val index = (server.mailbox.maxOfOrNull { it.index } ?: disk.people?.pickupPoint ?: 0) + 1
    server.mailbox += FakeServerEnvelope(index, envelope, at, kind, cid, notify, fields)
  }

  override fun restartStore() {
    synchronized(this) { restartLocked() }
    deliverNotices()
  }

  /** Lo Store ripartito: memoria nuova, e i due archivi rimessi d'accordo prima di rispondere (§ 3.1, § 3.2). */
  private fun restartLocked() {
    for (s in mem.openStreams.toList()) s.closeByStore()
    mem = FakeMemory()
    val p = disk.people ?: return
    for (send in p.sends.values.toList()) {
      val envelopes = p.outbox.count { it.mid == send.mid }
      when {
        send.stage == SendStage.PREPARING && envelopes == 0 -> p.sends.remove(send.mid)
        send.stage == SendStage.PREPARING -> send.stage = SendStage.QUEUED
        envelopes == 0 && send.fileRef == null && send.deliveries.values.any { it.phase == DeliveryPhase.PENDING || it.phase == DeliveryPhase.WAITING } -> {
          for (d in send.deliveries.values) if (d.phase == DeliveryPhase.PENDING || d.phase == DeliveryPhase.WAITING) {
            d.phase = DeliveryPhase.FAILED
            d.reason = "lost"
          }
          send.lost = true
        }
      }
    }
    for (f in p.files.values) for (a in f.attempts.values) {
      if (a.state == ChatFileState.WRITING && a.used) a.state = ChatFileState.FAILED
    }
    inCall++
    try { pump() } finally { inCall-- }
  }

  override fun resetQueue() = scene {
    val p = disk.people ?: return@scene
    disk.queue = FakeQueue(ids.id16(), p.generation)
    notice(ChatWire.What.CHAT)
  }

  override fun losePeopleState() = scene {
    val old = disk.people ?: return@scene
    // Lo stato riparte (messo da parte); la rubrica torna dalla sua copia, il punto del ritiro torna indietro.
    val fresh = FakePeople(disk.queue?.peopleGeneration ?: ids.id16())
    fresh.contacts.putAll(old.contacts)
    fresh.groups.putAll(old.groups)
    fresh.version = old.version + 1
    fresh.sealKeys.addAll(old.sealKeys)
    fresh.rites.putAll(old.rites)
    fresh.sealTries.putAll(old.sealTries)
    disk.people = fresh
  }

  override fun wipeStoreData() = scene {
    endSession()
    disk.grants.clear()
    disk.wipes.clear()
    disk.remoteExitAt = 0
    disk.appearance = SharedAppearance.EMPTY
    disk.g = null
  }

  override fun storeInstalled(installed: Boolean) {
    this.installed = installed
  }

  override fun storeForeign(on: Boolean) {
    foreign = on
  }

  override fun storeSilent(on: Boolean) {
    silent = on
  }

  override fun capabilities(caps: Set<String>) = scene { this.caps = caps }

  override fun contract(min: Int, max: Int) = scene { contractRange = min..max }

  override fun unknownMethodForm(old: Boolean) = scene { oldUnknownForm = old }

  override fun storeAlerts(on: Boolean) = scene { storeAlertsOn = on }

  override fun push(state: ChatPushState, why: String?) = scene {
    pushState = state
    pushWhy = why
  }

  override fun otherDevices(n: Int) = scene { otherDevicesCount = n }

  override fun queueCap(items: Int) = scene {
    queueCapItems = items
    trimQueue()
  }

  override fun advance(millis: Long) = clock.advance(millis)

  override fun serverDown(on: Boolean) = scene {
    disk.server.down = on
    if (!on) {
      for (send in disk.people?.sends?.values.orEmpty()) for (d in send.deliveries.values) if (d.reason == "offline") d.phase = DeliveryPhase.PENDING
    }
    Unit
  }

  override fun dailyLimit(until: Long) = scene { disk.server.dailyLimitUntil = until }

  override fun mailboxFull(pid: String, on: Boolean) = scene {
    if (on) disk.server.full.add(pid) else disk.server.full.remove(pid)
    Unit
  }

  override fun gone(pid: String) = scene {
    disk.server.gone += pid
    disk.server.goneSince.putIfAbsent(pid, clock.now)
    Unit
  }

  override fun loseOutbox() {
    synchronized(this) { disk.people?.outbox?.clear() }
    restartStore()
  }

  // ── Gli avvisi e i guasti ────────────────────────────────────────────────────────────────────────────────────────

  override fun fault(method: String, point: FaultPoint, action: FaultAction, times: Int) {
    synchronized(this) { faults += PlannedFault(method, point, action, times) }
  }

  override fun streamFault(fault: StreamFault) {
    synchronized(this) { nextStreamFault = fault }
  }

  override fun notices(mode: NoticeMode) {
    synchronized(this) { noticeMode = mode }
  }

  override fun flushNotices() {
    val batches = synchronized(this) {
      val b = heldNotices.toList()
      heldNotices.clear()
      b
    }
    val listener = onNotice ?: return
    for (b in batches) listener(b)
    deliverNotices()
  }

  // ── Cosa si guarda ───────────────────────────────────────────────────────────────────────────────────────────────

  override val fallbackLog: List<FallbackShown> get() = synchronized(this) { _fallbackLog.toList() }
  override val fallbackVisible: Boolean get() = synchronized(this) { disk.queue?.rings?.values?.any { it.fallbackShown && !it.settled } == true }
  override val dailyNotices: Int get() = synchronized(this) { _dailyNotices }
  override fun deliveries(mid: String): Map<String, Int> = synchronized(this) { disk.server.delivered[mid]?.toMap().orEmpty() }
  override val channelLog: List<String> get() = synchronized(this) { _channelLog.toList() }
  override val receiptsSent: List<String> get() = synchronized(this) { _receipts.toList() }
  override val calls: List<String> get() = synchronized(this) { _calls.toList() }
  override val wipeOrders: List<String> get() = synchronized(this) { disk.wipes.map { it.id } }
  override val pending: Int get() = synchronized(this) { disk.queue?.items?.size ?: 0 }
  override val sealLog: List<String> get() = synchronized(this) { _sealLog.toList() }
  override val groupActs: List<String> get() = synchronized(this) { _groupActs.toList() }

  /** Le risposte sopra il tetto che il trasporto ha rifiutato senza che un guasto lo chiedesse: devono essere zero. */
  val violations: List<String> get() = synchronized(this) { _violations.toList() }

  internal fun logChannel(line: String) {
    _channelLog += line
  }

  internal fun logSeal(line: String) {
    _sealLog += line
  }

  internal fun logGroupAct(g: FakeGroup, line: String) {
    _groupActs += "${g.cid}|$line"
  }

  internal fun queueArrive(kind: String, cid: String, notify: Boolean, fields: JsonObject) =
    arrive(kind, cid, notify, clock.now, "${fields.s("from")}|$cid|${ids.id16()}", fields)

  companion object {
    const val PACKAGE = "com.pampa.store"
    const val AUTHORITY = "com.pampa.store.account"

    /** Il tetto di un file per Mail: 25 MB del server meno ciò che aggiunge la cifratura a blocchi (§ 3.7). */
    const val FILE_LIMIT = 24_900_000L

    /** L'attesa prima della riserva (§ 5.2): 8 secondi. */
    const val RING_WAIT = 8_000L

    const val MAX_GAPS = 100

    private val APP_APPEARANCE_KEYS = setOf(Keys.MODE, Keys.ACCENT, Keys.GLASS, Keys.ICON_SET)

    /** Tutte le capacità del protocollo dell'account, delle persone e della Chat: lo Store della grande uscita. */
    val ALL_CAPABILITIES: Set<String> =
      (AccountProtocol.CAPABILITIES + AccountProtocol.PEOPLE_CAPABILITIES + AccountChatCapabilities.ALL).toSet()
  }
}

/** La memoria del finto: si perde quando lo Store riparte. */
internal class FakeMemory {
  var attachedUntil = 0L
  var focus: String? = null
  val tickets = HashMap<String, FakeTicket>()
  val openStreams = ArrayList<FakeStream>()
  /** Le sessioni dell'altra persona viste sul canale aperto: (cid, pid) → scadenza, e se ha «sta scrivendo» acceso. */
  val peers = HashMap<Pair<String, String>, Pair<Long, Boolean>>()
  val typing = HashMap<Pair<String, String>, Long>()
  var lastScrive = 0L
  var deriving = false
}

internal enum class TicketKind { FILE_WRITE, FILE_READ, BACKUP_WRITE, BACKUP_READ }

internal class FakeTicket(
  val token: String,
  val kind: TicketKind,
  val key: String,
  val attempt: String?,
  val g: String,
  val account: String,
  val expires: Long,
  val bytes: ByteArray? = null,
) {
  var used = false
  var cancelled = false
}

internal fun JsonObjectBuilder.putReceivedQuote(re: ChatReceivedQuote?) {
  if (re == null) return
  putJsonObject("re") {
    put("mid", re.mid)
    re.from?.let { put("from", it) }
  }
}

/** Le cose da fare in [JsonObjectBuilder] che i file del finto usano spesso. */
internal fun JsonObjectBuilder.putRef(cid: String, from: String, mid: String) = putJsonObject("ref") {
  put("cid", cid)
  put("from", from)
  put("mid", mid)
}
