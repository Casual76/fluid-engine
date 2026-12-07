package dev.antigravity.fluidengine.account.host

import android.content.pm.PackageManager
import android.os.Bundle
import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountChatMethods
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountStreams
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.StoreHost
import dev.antigravity.fluidengine.account.chat.ChatOptions
import dev.antigravity.fluidengine.account.chat.ChatPushState
import dev.antigravity.fluidengine.account.chat.ChatQuote
import dev.antigravity.fluidengine.account.chat.ChatRef
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.PampaChats
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import dev.antigravity.fluidengine.account.testing.ChatContractHarness
import dev.antigravity.fluidengine.account.testing.ChatScene
import dev.antigravity.fluidengine.account.testing.CheckingTransport
import dev.antigravity.fluidengine.account.testing.FakeChatClock
import dev.antigravity.fluidengine.account.testing.FallbackShown
import dev.antigravity.fluidengine.account.testing.FaultAction
import dev.antigravity.fluidengine.account.testing.FaultPoint
import dev.antigravity.fluidengine.account.testing.NoticeMode
import dev.antigravity.fluidengine.account.testing.StreamFault
import dev.antigravity.fluidengine.account.testing.none
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonaStore
import dev.antigravity.fluidengine.people.chat.ChatPush
import dev.antigravity.fluidengine.people.chat.ChatSession
import dev.antigravity.fluidengine.people.chat.ChatSignIn
import dev.antigravity.fluidengine.people.chat.PeopleChatArchive
import dev.antigravity.fluidengine.people.chat.PeopleChatGrants
import dev.antigravity.fluidengine.people.chat.PeopleChatHost
import dev.antigravity.fluidengine.people.chat.PeopleChatLimits
import dev.antigravity.fluidengine.people.chat.PeopleChatMethods
import dev.antigravity.fluidengine.people.chat.PeopleChatOptions
import dev.antigravity.fluidengine.people.chat.PeopleChatPoint
import dev.antigravity.fluidengine.people.chat.PeopleChatProbe
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatSink
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockWebServer
import org.robolectric.shadows.ShadowBinder

/**
 * F8.126 (M-20) · **Il corredo del contratto sopra il gestore vero.** Lo Store è quello vero dove serve: il provider
 * firmato ([AccountHostProvider]) col suo gestore del protocollo, la sessione dell'account sopra il server finto
 * dell'account, le persone vere di `engine-people` sopra [FakePeopleServer] (con le cassaforti in memoria), e il gestore
 * della Chat [PeopleChatMethods]. Mail è la facciata vera ([PampaChats]) sopra il cliente vero dell'account, col
 * trasporto che controlla ogni risposta (schema chiuso, campi vietati, tetto).
 *
 * La scena ([ChatScene]) si fa coi pezzi veri: un contatto nuovo è un altro telefono che chiede l'amicizia e viene
 * accettato, un messaggio in arrivo è una busta vera che quel telefono manda, un'uscita è l'uscita della sessione,
 * «Store ripartito» è un gestore nuovo sullo stesso disco. Il lavoro che lo Store fa da solo (la riconciliazione, la coda
 * in uscita, il ritiro con lo smistamento vero) gira come il `pump` del finto: dopo un gesto della scena, prima di una
 * chiamata e a ogni passo d'orologio ([storeWork]). Quello che il gestore non fa ancora lo dicono i motivi di [skip]: gli
 * scenari si saltano, con la ragione scritta.
 */
class VeroChatHarness(root: File) : ChatContractHarness, ChatScene, AutoCloseable {
  override val capabilities: Set<String> = setOf(AccountChatCapabilities.CHAT)
  override val clock = FakeChatClock()
  override val scene: ChatScene get() = this

  private val dir = File(root, "vero-${System.nanoTime()}").apply { mkdirs() }

  // ── Le persone ──────────────────────────────────────────────────────────────────────────────────────────────────
  /** Lo Store tiene il server delle persone un po' avanti quando deve (le richieste ricevute hanno un tetto al giorno). */
  private var peopleOffset = 0L
  val peopleServer = FakePeopleServer(now = clock.now)

  /** La cassaforte dello Store: la persona, lo stato delle persone e l'archivio della Chat. «Mai sbloccato» la chiude. */
  private val storeVault = MemoryPersonVault()
  private var phones = 0

  /**
   * Un telefono con la sua persona sul server delle persone: quello dello Store per un account, o quello di un contatto.
   * Quello dello Store ha anche un secondo dispositivo nell'account ([tablet]), che esiste dal primo giorno: così ritira
   * la rubrica che il telefono gli manda, e può scrivere le copie e le letture «dagli altri miei dispositivi».
   */
  inner class Phone(name: String, val vault: MemoryPersonVault = MemoryPersonVault(), devices: Int = 1) {
    val account = peopleServer.newAccount(devices)
    private val folder = File(dir, "telefono-${phones++}").apply { mkdirs() }
    val persona = PersonaStore(folder, vault, clock = { peopleServer.now })
    val client = PeopleClient(persona, PeopleStateStore(File(folder, "persone.bin"), vault), PeopleApi(account.devices[0].http, account.devices[0].auth), clock = { peopleServer.now })
    val code: String get() = persona.identity()!!.code
    val mailbox: String get() = persona.identity()!!.mailbox

    init {
      persona.create(name)
      runBlocking { client.publish() }
    }

    /** Il secondo dispositivo: la stessa persona (dalla copia chiusa, come un telefono nuovo), il suo stato, il suo ritiro. */
    val tablet: PeopleClient by lazy {
      val k = PampaCrypto.random(32)
      val sealed = persona.exportSealed(account.id, 1, k, 1)
      val f = File(dir, "tablet-${phones++}").apply { mkdirs() }
      val v = MemoryPersonVault()
      val p = PersonaStore(f, v, clock = { peopleServer.now })
      p.importSealed(account.id, sealed, 1) { k }
      PeopleClient(p, PeopleStateStore(File(f, "persone.bin"), v), PeopleApi(account.devices[1].http, account.devices[1].auth), clock = { peopleServer.now })
    }

    /** C'è posta nuova per il telefono (oltre il suo punto di ritiro)? */
    fun hasMail(): Boolean {
      val box = peopleServer.mailboxes[mailbox] ?: return false
      val cursor = box.cursors[account.devices[0].id] ?: 0
      return box.envelopes.any { it.n > cursor }
    }
  }

  /** La persona dello Store per ogni account (resta fra un'uscita e un rientro, come la copia sotto `K_com`). */
  private val mine = ConcurrentHashMap<String, Phone>()
  /** I telefoni dei contatti, per `pid`, e il `pid` di ogni casella. */
  private val others = ConcurrentHashMap<String, Phone>()
  private val pidOfBox = ConcurrentHashMap<String, String>()
  /** I telefoni degli altri con buste ancora da mandare (la rete era giù). */
  private val sending: MutableSet<Phone> = ConcurrentHashMap.newKeySet()
  /** Le spunte e le letture partite davvero, come le ha ritirate chi le riceve (per [receiptsSent]). */
  private val receipts = Collections.synchronizedList(ArrayList<String>())
  /** Quante volte il telefono di ogni `pid` ha ricevuto un `mid` (per [deliveries]). */
  private val delivered = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
  private var requestsToday = 0

  // ── L'account ───────────────────────────────────────────────────────────────────────────────────────────────────
  private val accountHttp = FakeAccountHttp()
  private val web = MockWebServer().apply { dispatcher = accountHttp; start() }
  private val base = web.url("/").toString().trimEnd('/')
  private val accountClient = AccountServerClient(base, "1.10.0")
  private val custodyVault = MemoryCustodyVault()
  private val keyring = CustodyKeyring(custodyVault, File(dir, "chiavi"))
  private val deviceKey = SoftwareDeviceKey()
  private val sessionPolicy = AppPolicy()
  private val session = AccountSession(accountClient, base, SessionStore(custodyVault, File(dir, "s")), deviceKey, TokenCache({ 0L }), keyring, sessionPolicy) { }
  private val custody = CustodyService(accountClient, session, keyring, sessionPolicy, { accountHttp.accountId })
  private val places = PlacesStore(custodyVault, File(dir, "luoghi"), sessionPolicy)
  private val appearance = AppearanceStore(File(dir, "aspetto"))
  /** Il segno dell'ingresso: cambia a ogni `signIn`, resta quando lo Store riparte. */
  private var signInStamp = 0

  // ── Lo Store e la sua «build» ───────────────────────────────────────────────────────────────────────────────────
  @Volatile private var chatOn = true
  @Volatile private var options = PeopleChatOptions()
  @Volatile private var policy = AppPolicy()
  @Volatile private var installed = true
  @Volatile private var foreign = false
  @Volatile private var silent = false
  @Volatile private var oldUnknownForm = false
  @Volatile private var lockedOn = false
  @Volatile private var serverDownOn = false
  @Volatile private var storeAlertsOn = true
  @Volatile private var pushState = ChatPush(ChatPushState.FCM)
  @Volatile private var otherDevicesCount = 0
  @Volatile private var mailInstall = 1_000L

  private val host = object : PeopleChatHost {
    override fun signedIn(): ChatSignIn? = (session.state.value as? HostSession.SignedIn)?.let { ChatSignIn(it.accountId, "ingresso-$signInStamp") }
    override fun people(): PeopleClient? = signedIn()?.let { mine[it.accountId]?.client }
    // F8.126b · Account, ingresso e persona in una lettura sola, come lo Store vero.
    override fun session(): ChatSession? = (session.state.value as? HostSession.SignedIn)?.let { s ->
      ChatSession(ChatSignIn(s.accountId, "ingresso-$signInStamp"), mine[s.accountId]?.client)
    }
    override fun installedAt(packageName: String): Long? = if (packageName == MAIL) mailInstall else null
    override fun locked(): Boolean = lockedOn
    override fun push(): ChatPush = pushState
    override fun storeAlerts(): Boolean = storeAlertsOn
    override fun otherDevices(): Int = otherDevicesCount
    override fun live(): Boolean = !serverDownOn
    // Il nome della tabella dello Store; un'app di prova che non c'è prende il nome dal pacchetto, come nel finto.
    override fun appName(packageName: String): String =
      policy.entryFor(packageName)?.name ?: packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() }
    override fun notify(packageName: String, what: String) {
      if (packageName == MAIL) notice(what)
    }
    override fun now(): Long = clock.now
  }

  private val probe = PeopleChatProbe { method, point -> fire(method, FaultPoint.valueOf(point.name)) }

  @Volatile lateinit var gestore: PeopleChatMethods
    private set

  /**
   * Lo Store (ri)parte: un gestore nuovo sullo stesso disco, collegato a ogni persona dello Store (esiti, guardiano della
   * coda, avviso `people`). F8.126b: il guardiano rifà la riconciliazione prima del primo svuotamento.
   */
  private fun newGestore() {
    gestore = PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), storeVault), options, probe)
    for (p in mine.values) gestore.attach(p.client)
  }

  /** Il gestore della Chat visto dal provider: spento, lo Store non annuncia la Chat (uno Store vecchio). */
  private val switchable = object : AccountChatMethods {
    override val capabilities: Set<String> get() = if (chatOn) gestore.capabilities else emptySet()
    override suspend fun handle(caller: String, method: String, request: JsonObject?): JsonObject = gestore.handle(caller, method, request)
  }

  @Volatile private var handler = buildHandler()

  private fun buildHandler() =
    AccountProtocolHandler(session, custody, policy, places, appearance, { emptyList() }, "1.10.0", chat = switchable)

  private val provider = object : AccountHostProvider() {
    override fun handler() = this@VeroChatHarness.handler
    override fun compareSignatures(callingUid: Int, ownUid: Int) = PackageManager.SIGNATURE_MATCH
    override fun packagesForUid(uid: Int): Array<String>? = if (uid == MAIL_UID) arrayOf(MAIL) else null
  }

  init {
    newGestore()
    clock.onTick {
      peopleServer.now = clock.now + peopleOffset
      storeWork()
      deliverNotices()
    }
  }

  // ── Mail ────────────────────────────────────────────────────────────────────────────────────────────────────────
  private val problems = Collections.synchronizedList(ArrayList<String>())
  private val futureKinds = Collections.synchronizedSet(HashSet<String>())
  private val checking = CheckingTransport(StoreTransport(), problems, futureKinds)
  @Volatile private var onNotice: ((List<String>) -> Unit)? = null

  override var chats: PampaChats = newFacade()
    private set

  private fun newFacade(): PampaChats {
    val client = PampaAccountClient({ if (installed) StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0") else null }, checking, cache = null, elapsed = { clock.now })
    onNotice = { what -> runBlocking { client.onChanged(what) } }
    return PampaChats(client, AccountStreams.none(), ChatOptions(sleep = {}))
  }

  override fun restartMail(): PampaChats = newFacade().also { chats = it }

  override fun violations(): List<String> = synchronized(problems) { problems.toList() }

  override fun expectFutureKind(kind: String) {
    futureKinds += kind
  }

  override fun skip(code: String): String? = SKIPS[code]

  /** F8.126b · Di `E04` si salta solo l'esempio di `wipe.done` al primo livello (M-48); gli altri metodi si provano. */
  override fun skipExample(method: String): String? = SKIP_EXAMPLES[method]

  override fun close() {
    web.shutdown()
    dir.deleteRecursively()
  }

  // ── Il trasporto: il provider vero, coi guasti del corredo ──────────────────────────────────────────────────────
  private enum class After { CRASH, LOSE, PAD, UNAVAILABLE }

  /** Quello che una sonda ha deciso per la risposta di una chiamata in corso, per metodo. */
  private val after = ConcurrentHashMap<String, After>()
  private val callLog = Collections.synchronizedList(ArrayList<String>())

  private class Signal : RuntimeException("guasto di prova", null, false, false)

  private inner class StoreTransport : AccountTransport {
    override fun call(authority: String, method: String, request: JsonObject): CallResult {
      callLog += method
      if (foreign) return CallResult.Denied
      if (silent) return CallResult.Failed("lo Store non risponde")
      when (val entry = takeFault(method, FaultPoint.ENTRY)) {
        null -> Unit
        is FaultAction.Hold -> entry.gate.pass()
        FaultAction.Crash -> {
          restartStore()
          return CallResult.Failed("lo Store è caduto")
        }
        FaultAction.LoseReply -> return CallResult.Failed("risposta persa")
        FaultAction.Unavailable -> return CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })
        else -> applyFault(entry)
      }
      storeWork()
      inCall.incrementAndGet()
      val raw = try {
        ShadowBinder.setCallingUid(MAIL_UID)
        val extras = Bundle().apply { putString(AccountProtocol.KEY_JSON, request.toString()) }
        provider.call(method, null, extras).getString(AccountProtocol.KEY_JSON)!!
      } finally {
        inCall.decrementAndGet()
      }
      when (after.remove(method)) {
        After.CRASH -> {
          restartStore()
          return CallResult.Failed("lo Store è caduto")
        }
        After.LOSE -> return CallResult.Failed("risposta persa")
        After.PAD -> return CallResult.Failed("risposta troppo grande")
        After.UNAVAILABLE -> return CallResult.Ok(buildJsonObject { put("ok", false); put("reason", "unavailable") })
        null -> Unit
      }
      var json = Json.parseToJsonElement(raw) as JsonObject
      if (oldUnknownForm && (json["reason"] as? JsonPrimitive)?.content == "unknown_method") {
        // Uno Store di prima: per un metodo che non conosce dice solo `error`.
        json = JsonObject(json.filterKeys { it in setOf("protocol", "capabilities") } + ("error" to JsonPrimitive("metodo sconosciuto: $method")))
      }
      val bytes = ChatWire.replyBytes(json)
      if (bytes > ChatWire.REPLY_LIMIT_BYTES) {
        problems += "$method: risposta di $bytes byte sopra il tetto"
        return CallResult.Failed("risposta troppo grande ($bytes byte)")
      }
      return CallResult.Ok(json)
    }
  }

  // ── I guasti ────────────────────────────────────────────────────────────────────────────────────────────────────
  private class Planned(val method: String, val point: FaultPoint, val action: FaultAction, var times: Int)

  private val faults = ArrayList<Planned>()

  private fun takeFault(method: String, point: FaultPoint): FaultAction? = synchronized(faults) {
    val i = faults.indexOfFirst { it.method == method && it.point == point }
    if (i < 0) return null
    val f = faults[i]
    if (--f.times <= 0) faults.removeAt(i)
    f.action
  }

  /** La sonda del gestore: un guasto in un punto della chiamata (prima o dopo l'uscita, nei passi dell'invio). */
  private fun fire(method: String, point: FaultPoint) {
    val f = takeFault(method, point) ?: return
    // Un gesto della scena fatto da dentro una chiamata non fa girare il lavoro dello Store: lo fa la chiamata dopo.
    inProbe.set(true)
    try {
      when (f) {
        FaultAction.Crash -> stop(method, After.CRASH)
        FaultAction.LoseReply -> stop(method, After.LOSE)
        FaultAction.Unavailable -> stop(method, After.UNAVAILABLE)
        FaultAction.TooLarge -> stop(method, After.PAD)
        is FaultAction.Hold -> f.gate.pass()
        else -> applyFault(f)
      }
    } finally {
      inProbe.set(false)
    }
  }

  /** La chiamata si ferma qui: prima dell'uscita il lavoro non si fa, dopo l'uscita è già fatto. */
  private fun stop(method: String, outcome: After): Nothing {
    after[method] = outcome
    throw Signal()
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

  // ── Gli avvisi ──────────────────────────────────────────────────────────────────────────────────────────────────
  private val inCall = java.util.concurrent.atomic.AtomicInteger()
  private var noticeMode = NoticeMode.NORMAL
  private val pendingNotices = LinkedHashSet<String>()
  private val heldNotices = ArrayList<List<String>>()

  private fun notice(what: String) {
    synchronized(pendingNotices) { pendingNotices += what }
  }

  private fun deliverNotices() {
    if (inCall.get() > 0) return
    val batch = synchronized(pendingNotices) {
      if (pendingNotices.isEmpty()) return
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

  /** Un gesto della scena; poi, come il finto, il lavoro dello Store ([work]) e gli avvisi. */
  private fun <T> act(work: Boolean = true, block: () -> T): T {
    val r = block()
    if (work) storeWork()
    deliverNotices()
    return r
  }

  // ── Lo Store da solo ────────────────────────────────────────────────────────────────────────────────────────────
  private val workLock = Any()
  private val inProbe: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }
  private val notifier = object : AppNotifier {
    override fun notifyApp(packageName: String, what: String): Boolean = true
    override fun show(notice: StoreNotice) {}
  }

  /**
   * Quello che lo Store fa da solo, come il `pump` del finto: i telefoni degli altri mandano ciò che avevano in coda; lo
   * Store rimette d'accordo i due archivi ([PeopleChatMethods.reconcile]), svuota la coda in uscita (gli esiti vanno al
   * gestore) e ritira, con lo smistamento vero e il gestore come [PeopleChatSink]; poi i telefoni a cui ha mandato
   * qualcosa ritirano, e si conta ciò che ricevono. Senza rete si riprova al giro dopo.
   */
  private fun storeWork() {
    if (inProbe.get()) return
    synchronized(workLock) {
      runBlocking {
        for (other in sending.toList()) quietly {
          other.client.flush()
          if (other.client.state.outbox.isEmpty()) sending -= other
        }
        val me = currentPhone()?.takeIf { !lockedOn } ?: return@runBlocking
        // F8.126b · Niente riconciliazione a mano: la fa il guardiano della coda prima del primo svuotamento (o il gestore
        // alla prima chiamata). Solo se c'è lavoro: con una rubrica grande (B08) ogni giro a vuoto riscriverebbe lo stato.
        val boxes = me.client.state.outbox.mapTo(HashSet()) { it.envelope.to }
        if (boxes.isNotEmpty()) me.client.flush()
        // Anche col server vuoto: ciò che era rimasto da smistare (lo Store bloccato, un archivio che non si salvava).
        quietly { PeopleDispatcher(me.client, notifier, { clock.now }, storeSink(me)).dispatch(if (me.hasMail()) me.client.pickup() else emptyList()) }
        for (box in boxes) {
          val pid = pidOfBox[box] ?: continue
          val other = others[pid] ?: continue
          quietly {
            for (e in other.client.pickup()) {
              if (e is PeopleEvent.Message && ChatTypes.typeOf(e.payload) == ChatTypes.LETTA) {
                val cid = cidOf(pid)
                for (id in (e.payload["ids"] as kotlinx.serialization.json.JsonArray)) receipts += "letta:$cid:${(id as JsonPrimitive).content}"
              }
              if (e !is PeopleEvent.Message || ChatTypes.typeOf(e.payload) != ChatTypes.MESSAGGIO) continue
              val m = ChatTypes.midOf(e.payload) ?: continue
              delivered.getOrPut(m) { ConcurrentHashMap() }.merge(pid, 1, Int::plus)
            }
          }
        }
      }
    }
  }

  /** Lo smistamento dello Store verso il gestore di adesso (che cambia quando lo Store riparte). */
  private fun storeSink(me: Phone): PeopleChatSink = object : PeopleChatSink {
    override fun message(event: PeopleEvent.Message): ChatSinkResult = gestore.sink(me.client).message(event)
    override fun mine(event: PeopleEvent): ChatSinkResult = gestore.sink(me.client).mine(event)
  }

  /** Il tablet ritira: le `letta-mia` che il telefono gli ha mandato diventano righe di [receipts]. */
  private fun tabletPickup(me: Phone) = runBlocking {
    quietly {
      for (e in me.tablet.pickup()) {
        if (e !is PeopleEvent.MyRead) continue
        val cid = pidOfBox[e.to]?.let(::cidOf) ?: continue
        for (r in e.refs) receipts += "letta-mia:$cid:${r.id}"
      }
    }
  }

  private inline fun quietly(block: () -> Unit) {
    try {
      block()
    } catch (_: IOException) {
      // La rete è giù: si riprova al giro dopo.
    }
  }

  private fun currentPhone(): Phone? = (session.state.value as? HostSession.SignedIn)?.let { mine[it.accountId] }

  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════
  // La scena
  // ════════════════════════════════════════════════════════════════════════════════════════════════════════════════

  private fun myPhone(): Phone {
    val who = session.state.value as? HostSession.SignedIn ?: error("nessun account dentro")
    return mine.getValue(who.accountId)
  }

  override fun signIn(account: String, name: String) = act {
    if (session.state.value is HostSession.SignedIn) endSession()
    accountHttp.accountId = account
    session.adopt(accountHttp.login(deviceKey.publicJwk), name, "com.pampa.store")
    signInStamp++
    mine.getOrPut(account) {
      // Lo Store collega la persona al gestore della Chat: esiti delle consegne, guardiano della coda, avviso `people`.
      Phone(name, storeVault, devices = 2).also { p -> gestore.attach(p.client) }
    }
    notice(AccountProtocol.What.STATE)
  }

  override fun appearance(global: Map<String, String>, override: Map<String, String>?, follow: Boolean) = notYet("l'aspetto non è della Chat")

  override fun grant() = act {
    check(gestore.grant(MAIL)) { "nessun account dentro" }
  }

  override fun deny() = act {
    check(gestore.deny(MAIL)) { "nessun account dentro" }
  }

  override fun revoke() = act { gestore.revoke(MAIL) }

  override fun signOut() = act {
    endSession()
    notice(AccountProtocol.What.STATE)
  }

  private fun endSession() {
    val who = session.state.value as? HostSession.SignedIn ?: return
    runBlocking { session.signOut() }
    gestore.signedOut(who.accountId)
  }

  override fun switchAccount(account: String, name: String) {
    signOut()
    signIn(account, name)
  }

  override fun remoteWipe() = notYet("gli ordini di cancellazione sono di M-48")

  /**
   * «Ricomincia»: il server chiude la casella di prima e lo Store fa una persona nuova sullo stesso account (radice,
   * casella e id nuovi, rubrica vuota), poi lo dice al gestore della Chat.
   */
  override fun newPersona() = act {
    val who = session.state.value as? HostSession.SignedIn ?: return@act
    val before = mine.getValue(who.accountId)
    peopleServer.closeMailbox(before.mailbox)
    mine[who.accountId] = Phone(before.persona.identity()!!.card.name, storeVault, devices = 2).also { p -> gestore.attach(p.client) }
    gestore.personaChanged()
  }

  override fun reinstallMail() = act { mailInstall += 1 }

  override fun locked(on: Boolean) = act {
    lockedOn = on
    storeVault.allLocked = on
  }

  override fun notAllowed(on: Boolean) = act {
    policy = if (on) {
      val mail = AppPolicy.DEFAULT.getValue(MAIL)
      AppPolicy(apps = AppPolicy.DEFAULT + (MAIL to mail.copy(capabilities = emptySet())))
    } else {
      AppPolicy()
    }
    handler = buildHandler()
  }

  override fun addContact(name: String, verified: Boolean): String = act(work = false) {
    val me = myPhone()
    val other = Phone(name)
    // Il server delle persone tiene un tetto alle richieste ricevute in un giorno: per una rubrica grande lo Store va
    // avanti di un giorno ogni tanto (solo il server delle persone: l'orologio della prova resta dov'è).
    if (++requestsToday > 15) {
      peopleOffset += FakeChatClock.DAY
      peopleServer.now = clock.now + peopleOffset
      requestsToday = 1
    }
    runBlocking {
      other.client.request(other.client.lookup(me.code), "Ciao")
      for (e in me.client.pickup()) if (e is PeopleEvent.Request) me.client.accept(e.request)
      other.client.pickup()
      if (verified) runCatching { me.client.markWordsVerified(other.code) }
    }
    val root = requireNotNull(me.client.contact(other.code)).card.root
    val pid = PeopleChatIds(me.client).pid(root)
    others[pid] = other
    pidOfBox[other.mailbox] = pid
    notice(AccountProtocol.What.PEOPLE)
    pid
  }

  override fun cidOf(pid: String): String {
    val ids = PeopleChatIds(myPhone().client)
    return ids.directCid(requireNotNull(ids.personForPid(pid)) { "$pid non è un contatto" }.card.root)
  }

  override fun addGroup(name: String, members: List<String>, iAmAdmin: Boolean, otherAdmins: List<String>, protectedPid: String?): String =
    notYet(GROUPS)

  /** Il telefono di [from] manda una busta `messaggio` vera; lo Store la ritira subito dopo (il lavoro di [act]). */
  override fun incoming(cid: String, from: String, text: String, at: Long?, mid: String?, re: ChatQuote?): String = act {
    val me = myPhone()
    val other = requireNotNull(others[from]) { "$from non è un contatto" }
    check(cidOf(from) == cid) { "i gruppi sono di M-26" }
    val m = mid ?: ChatTypes.newMid()
    // Nella busta l'autore citato è una casella: la mia se Mail lo vedrà come "me", altrimenti quella di chi è citato.
    val quote = re?.let { q -> ChatTypes.Ref(q.mid, if (q.from == ChatRef.ME) me.mailbox else requireNotNull(others[q.from]) { "${q.from} non è un contatto" }.mailbox) }
    runBlocking { other.client.sendMessage(me.code, ChatTypes.messaggio(m, at ?: clock.now, text, quote)) }
    if (other.client.state.outbox.isNotEmpty()) sending += other
    m
  }

  /** Il tablet (che ritira prima la rubrica) scrive all'altro con la copia ai miei dispositivi; il telefono la ritira. */
  override fun incomingFromMe(cid: String, text: String, mid: String?): String = act {
    val me = myPhone()
    val other = phoneOf(cid)
    val m = mid ?: ChatTypes.newMid()
    runBlocking {
      me.tablet.pickup()
      me.tablet.sendMessage(other.code, ChatTypes.messaggio(m, clock.now, text), copyToMyDevices = true)
    }
    m
  }
  override fun incomingFile(cid: String, from: String, name: String, mime: String, bytes: ByteArray, sealedWith: String?): String = notYet("i file sono di M-25")
  override fun incomingSealed(cid: String, from: String, s: String, text: String): String = notYet("i sigilli sono di M-41")
  /** Il telefono di [from] condivide una cosa di [app], come fa oggi `share.send`. */
  override fun incomingShare(cid: String, from: String, app: String): Unit = act<Unit> {
    val other = requireNotNull(others[from]) { "$from non è un contatto" }
    check(cidOf(from) == cid) { "i gruppi sono di M-26" }
    val payload = ChatTypes.condivisione(PampaBase64.encode(PampaCrypto.random(12)), app, "copy", "La spesa", "{}")
    runBlocking { other.client.sendMessage(myPhone().code, payload) }
  }
  override fun incomingGroupInvite(cid: String, from: String, groupName: String) = notYet(GROUPS)
  /** Il telefono di [by] manda una `letta` per i miei [mids]. */
  override fun receipt(cid: String, by: String, mids: List<String>): Unit = act<Unit> {
    val other = requireNotNull(others[by]) { "$by non è un contatto" }
    runBlocking { other.client.sendMessage(myPhone().code, ChatTypes.letta(ChatTypes.newMid(), clock.now, mids)) }
  }

  /** Il tablet ha letto: una `letta-mia` ai miei dispositivi. */
  override fun readElsewhere(cid: String, refs: List<ChatRef>): Unit = act<Unit> {
    val me = myPhone()
    val other = phoneOf(cid)
    val read = refs.map { r -> ChatTypes.ReadRef(if (r.from == ChatRef.ME) ChatTypes.ME else requireNotNull(others[r.from]).mailbox, r.mid) }
    runBlocking {
      me.tablet.pickup()
      me.tablet.queueToMyDevices(ChatTypes.lettaMia(ChatTypes.newMid(), clock.now, other.mailbox, read))
      me.tablet.flush()
    }
  }

  override fun notice(cid: String, what: String) = notYet("la riga «Vi siete aggiunti di nuovo» è di M-21")

  /**
   * Il telefono dell'altro manda un contenuto di un tipo che questo Store non conosce. Invisibile (`q`) lo Store lo butta
   * in silenzio (§ 2.2, regola 1): nella coda non entra niente.
   */
  override fun unknownEnvelope(cid: String, visible: Boolean): Unit = act<Unit> {
    val other = phoneOf(cid)
    val payload = buildJsonObject {
      put("t", "nuova-cosa")
      put("v", ChatTypes.VERSION)
      put("id", ChatTypes.newMid())
      put("at", clock.now)
      if (!visible) put("q", 1)
    }
    runBlocking { other.client.sendMessage(myPhone().code, payload) }
  }

  override fun inventedItem(kind: String) = notYet(INVENTED)

  /** Il telefono dell'altra persona della conversazione [cid] (a due). */
  private fun phoneOf(cid: String): Phone =
    others.entries.firstOrNull { cidOf(it.key) == cid }?.value ?: error("$cid non è una conversazione a due")

  override fun gap(cause: String, cids: List<String>, from: Long?, to: Long?) = act<Unit> {
    gestore.recordGap(listOf(cause), cids, from, to)
  }

  override fun restartStore() = act { newGestore() }

  override fun resetQueue() = act {
    if (session.state.value !is HostSession.SignedIn) return@act
    // Si perde solo l'archivio della coda: lo Store ripartito non sa cosa aveva. F8.126b: non con `signedOut`, che ora
    // dimentica anche `g` (è l'uscita dall'account); i permessi e `g` restano, la coda nuova si vede da `queue`.
    File(dir, "chat").listFiles().orEmpty().filter { it.name.startsWith("chat-") }.forEach { it.delete() }
    newGestore()
    notice(ChatWire.What.CHAT)
  }

  override fun losePeopleState() = notYet("lo stato perso e il punto del ritiro che torna indietro sono di M-21")

  override fun wipeStoreData() = act {
    endSession()
    File(dir, "chat-permessi.json").delete()
    File(dir, "chat").deleteRecursively()
    newGestore()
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

  override fun capabilities(caps: Set<String>) = act { chatOn = AccountChatCapabilities.CHAT in caps }

  override fun contract(min: Int, max: Int) = act {
    options = options.copy(contract = min..max)
    newGestore()
  }

  override fun unknownMethodForm(old: Boolean) {
    oldUnknownForm = old
  }

  override fun storeAlerts(on: Boolean) = act { storeAlertsOn = on }

  override fun push(state: ChatPushState, why: String?) = act { pushState = ChatPush(state, why) }

  override fun otherDevices(n: Int) = act { otherDevicesCount = n }

  override fun queueCap(items: Int) = act {
    options = options.copy(limits = PeopleChatLimits(queueItems = items))
    newGestore()
  }

  override fun advance(millis: Long) = clock.advance(millis)

  override fun serverDown(on: Boolean) = act {
    serverDownOn = on
    peopleServer.offline = on
  }

  /** Il tetto del giorno dell'account dello Store, sul server delle persone (che può essere un po' avanti). */
  override fun dailyLimit(until: Long) = act { peopleServer.sendLimits[myPhone().account.id] = until + peopleOffset }

  override fun mailboxFull(pid: String, on: Boolean) = act {
    val box = others.getValue(pid).mailbox
    if (on) peopleServer.fullMailboxes += box else peopleServer.fullMailboxes -= box
    Unit
  }

  override fun gone(pid: String) = act { peopleServer.closeMailbox(others.getValue(pid).mailbox) }

  /** Si perdono le buste della Chat nella coda in uscita, poi lo Store riparte (la riconciliazione le trova perse). */
  override fun loseOutbox() {
    runBlocking {
      val me = myPhone()
      for (m in me.client.chatOutbox()) me.client.dropChat(m)
    }
    restartStore()
  }

  // F8.126b · I gruppi del § 3.8 (F8.125, M-121) sono di M-26: la capacità `chat.groups` è spenta, e i comandi della scena
  // non si fanno.
  override fun groupEvent(cid: String, event: String, rev: Long, who: String?, target: String?, name: String?) = notYet(GROUPS)
  override fun removedFromGroup(cid: String) = notYet(GROUPS)
  override fun restoredToGroup(cid: String) = notYet(GROUPS)
  override fun groupPaused(cid: String, paused: Boolean) = notYet(GROUPS)
  override fun removeMember(cid: String, pid: String) = notYet(GROUPS)
  override fun joinRequest(cid: String, name: String): String = notYet(GROUPS)
  override fun setAdmin(cid: String, pid: String, on: Boolean) = notYet(GROUPS)
  override fun passProtection(cid: String, to: String?) = notYet(GROUPS)
  override fun serverSeesMeAdmin(cid: String, on: Boolean) = notYet(GROUPS)
  override fun groupConflicts(cid: String, times: Int) = notYet(GROUPS)
  override fun tokenSpoiled(cid: String, by: String, row: String) = notYet(GROUPS)
  override fun actRejected(cid: String, by: String) = notYet(GROUPS)
  override fun groupSplit(cid: String, proven: Boolean) = notYet(GROUPS)
  override fun rotationPending(cid: String, on: Boolean) = notYet(GROUPS)
  override fun groupChanged(cid: String) = notYet(GROUPS)
  override fun groupConfirmed(cid: String) = notYet(GROUPS)
  override fun groupBaseDiscarded(cid: String) = notYet(GROUPS)
  override fun joinedGroup(name: String, members: List<String>, admins: List<String>, confirm: Boolean): String = notYet(GROUPS)
  override fun joinRefused(cid: String) = notYet(GROUPS)
  override fun filaLost(cid: String) = notYet(GROUPS)

  override fun peerProposesSeal(cid: String, word: String): String = notYet("i sigilli sono di M-41")
  override fun peerAcceptsSeal(cid: String, word: String, lost: Boolean) = notYet("i sigilli sono di M-41")
  override fun bothProposeSeal(cid: String, myWord: String, peerWord: String): String = notYet("i sigilli sono di M-41")
  override fun sealActiveElsewhere(cid: String, word: String): String = notYet("i sigilli sono di M-41")

  override fun peerOpens(cid: String, pid: String, typing: Boolean) = notYet("«sta scrivendo» è di M-40")
  override fun peerTyping(cid: String, pid: String) = notYet("«sta scrivendo» è di M-40")
  override fun peerCloses(cid: String, pid: String) = notYet("«sta scrivendo» è di M-40")

  override fun fault(method: String, point: FaultPoint, action: FaultAction, times: Int) {
    require(point.name == FaultPoint.ENTRY.name || PeopleChatPoint.entries.any { it.name == point.name }) { "il gestore vero non ha il punto $point" }
    synchronized(faults) { faults += Planned(method, point, action, times) }
  }

  override fun streamFault(fault: StreamFault) = notYet("i flussi dei file sono di M-25")

  override fun notices(mode: NoticeMode) {
    synchronized(pendingNotices) { noticeMode = mode }
  }

  override fun flushNotices() {
    val batches = synchronized(pendingNotices) { heldNotices.toList().also { heldNotices.clear() } }
    val listener = onNotice ?: return
    for (b in batches) listener(b)
    deliverNotices()
  }

  override val fallbackLog: List<FallbackShown> get() = emptyList()
  override val fallbackVisible: Boolean get() = false
  override val dailyNotices: Int get() = 0
  override fun deliveries(mid: String): Map<String, Int> = delivered[mid]?.toMap().orEmpty()
  override val channelLog: List<String> get() = emptyList()
  override val receiptsSent: List<String>
    get() {
      // Le buste partono e chi le riceve le ritira: prima l'altra persona (`letta`), poi il mio tablet (`letta-mia`).
      storeWork()
      currentPhone()?.let(::tabletPickup)
      return synchronized(receipts) { receipts.toList() }
    }
  override val calls: List<String> get() = synchronized(callLog) { callLog.toList() }
  override val wipeOrders: List<String> get() = emptyList()
  override val pending: Int get() = gestore.queued()
  override val sealLog: List<String> get() = emptyList()
  override val groupActs: List<String> get() = emptyList()

  private fun notYet(why: String): Nothing = throw UnsupportedOperationException("il gestore vero non lo fa ancora: $why")

  companion object {
    /** L'UID di Mail per il provider. */
    const val MAIL_UID = 10_047

    private const val LIMITS = "i testi dello scenario superano i tetti di una busta vera (8000 caratteri e 16 KB, § 2.3): li prova il finto"
    private const val INVENTED =
      "una voce di un kind inventato la scrive solo uno Store più nuovo: il gestore vero non ne ha (le buste sconosciute, " +
        "voce unknown, le prova PeopleChatReceiveRulesTest)"
    private const val M21 = "M-21: lo stato delle persone perso e il punto del ritiro che torna indietro (le generazioni dei due archivi)"
    private const val M29 = "la riserva dello Store e chi suona sono di M-29"
    private const val M48 = "gli ordini di cancellazione durevoli sono di M-48"
    private const val GROUPS = "i gruppi sono di M-26 (capacità chat.groups spenta)"

    /**
     * Gli scenari del corredo che il gestore vero **non** fa ancora, col motivo. Si accorcia a ogni passo di F8.126;
     * quelli che non ci sono qui girano.
     */
    val SKIPS: Map<String, String> = buildMap {
      // F8.126b · Le due regole si provano con testi veri in VeroF8126bTest (B06 con 16 KB in UTF-8, B07 su ChatBook).
      put("B06", LIMITS)
      put("B07", LIMITS)
      put("B16", M21)
      for (b in listOf("B26", "B27", "B58")) put(b, GROUPS)
      put("B44", INVENTED)
      for (b in (28..34).map { "B$it" }) put(b, M29)
      for (b in (35..38).map { "B$it" }) put(b, M48)
    }

    /** F8.126b · Gli esempi di `E04` che il gestore vero non prova ancora, col motivo. */
    val SKIP_EXAMPLES: Map<String, String> = mapOf(
      ChatWire.WIPE_DONE to "wipe.done al primo livello aspetta gli ordini di cancellazione di M-48 (domande.md, n. 4)",
    )
  }
}
