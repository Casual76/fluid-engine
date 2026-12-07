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
import dev.antigravity.fluidengine.people.GroupInvite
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
import dev.antigravity.fluidengine.people.groups.GroupArchive
import dev.antigravity.fluidengine.people.groups.GroupContent
import dev.antigravity.fluidengine.people.groups.PeopleGroups
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatSink
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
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
 *
 * F8.132 · Passo 5 · I gruppi (M-26) sono accesi, con l'interruttore locale di [PeopleChatOptions.groups]: ogni telefono
 * ha il suo motore dei gruppi ([PeopleGroups]), i gruppi della scena sono gruppi veri sulla fila del server finto, e il
 * giro dello Store fa girare anche i motori ([groupWork]).
 */
class VeroChatHarness(root: File) : ChatContractHarness, ChatScene, AutoCloseable {
  override val capabilities: Set<String> = setOf(AccountChatCapabilities.CHAT, AccountChatCapabilities.GROUPS)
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
    var client = PeopleClient(persona, PeopleStateStore(File(folder, "persone.bin"), vault), PeopleApi(account.devices[0].http, account.devices[0].auth), clock = { peopleServer.now })
      private set
    /** F8.132 · Passo 5 · Il motore dei gruppi del telefono, col suo archivio nella stessa cassaforte. */
    var groups = PeopleGroups(client, GroupArchive(File(folder, "gruppi.bin"), vault), clock = { peopleServer.now })
      private set
    private var states = 0

    /**
     * F8.132 · Passo 6 · Lo stato delle persone perso e ripreso dalla copia della rubrica [copy] (chiusa con [k] alla
     * versione [version]): un cliente nuovo su uno stato vuoto, e il motore dei gruppi sul suo archivio di prima.
     */
    fun loseState(copy: String, version: Long, k: ByteArray) {
      client = PeopleClient(persona, PeopleStateStore(File(folder, "persone-${++states}.bin"), vault), PeopleApi(account.devices[0].http, account.devices[0].auth), clock = { peopleServer.now })
      runBlocking { client.importRubrica(account.id, copy, version) { k } }
      groups = PeopleGroups(client, GroupArchive(File(folder, "gruppi.bin"), vault), clock = { peopleServer.now })
    }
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

  // ── I gruppi (F8.132 · Passo 5) ─────────────────────────────────────────────────────────────────────────────────
  /** I telefoni di fuori (non miei contatti) entrati nei gruppi della scena, per `pid`: chi chiede col QR, l'ombra. */
  private val strangers = ConcurrentHashMap<String, Phone>()
  /** I telefoni degli altri che stanno nei gruppi: solo loro fanno girare il motore dei gruppi a ogni giro. */
  private val inGroups: MutableSet<Phone> = ConcurrentHashMap.newKeySet()
  /** I telefoni spenti, che non ritirano e non fanno niente (G18: chi mi ha fatto entrare non conferma). */
  private val asleep: MutableSet<Phone> = ConcurrentHashMap.newKeySet()
  /** L'id del motore di ogni gruppo, per `cid`, e il mio QR di ogni gruppo. */
  private val groupIds = ConcurrentHashMap<String, String>()
  private val groupQrs = ConcurrentHashMap<String, GroupInvite>()
  /** Mentre la scena prepara un gruppo i fatti non vanno al gestore (alla fine si saltano). */
  @Volatile private var groupSetup = false
  /** Un gesto degli altri col server giù per me: nel giro lavorano solo loro. */
  @Volatile private var othersOnly = false
  /** F8.132 · Passo 6 · Mara (uno Store modificato) di ogni gruppo: entrata col mio QR e nominata da me. */
  private val maras = ConcurrentHashMap<String, Phone>()
  /** F8.132 · Passo 6 · Le versioni delle copie della rubrica (lo stato perso, G17). */
  private var rubricaVersion = 0L
  /** F8.132 · Passo 7 · Lo Store è via (G21): nel giro lavorano solo gli altri telefoni, le buste per me aspettano. */
  @Volatile private var away = false
  /** F8.132 · Passo 7 · I gruppi in cui Mara ha già dato una base buona (G21): la volta dopo la falsa. */
  private val goodBase: MutableSet<String> = ConcurrentHashMap.newKeySet()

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
  // F8.132 · Passo 5 · L'interruttore locale dei gruppi è acceso nelle prove (Domanda 2: spento di serie).
  @Volatile private var options = PeopleChatOptions(groups = true)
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
    for (p in mine.values) {
      gestore.attach(p.client)
      gestore.attachGroups(p.client, p.groups)
    }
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
          // F8.132b · Le PMX1 dei gruppi partono solo dal motore, dopo la rilettura (e con loro anche le altre buste).
          other.groups.flush()
          if (other.client.state.outbox.isEmpty()) sending -= other
        }
        if (othersOnly || away) {
          groupWork(null)
          return@runBlocking
        }
        val me = currentPhone()?.takeIf { !lockedOn } ?: return@runBlocking
        // F8.126b · Niente riconciliazione a mano: la fa il guardiano della coda prima del primo svuotamento (o il gestore
        // alla prima chiamata). Solo se c'è lavoro: con una rubrica grande (B08) ogni giro a vuoto riscriverebbe lo stato.
        val boxes = me.client.state.outbox.mapTo(HashSet()) { it.envelope.to }
        // F8.132 · Passo 5 · Le buste di gruppo partono dopo la rilettura della loro fila (§ 3.8 punto 7).
        if (boxes.isNotEmpty()) me.groups.flush()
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
        groupWork(me)
      }
    }
  }

  /**
   * F8.132 · Passo 5 · Il giro dei gruppi, finché nessuno ha più posta: i telefoni degli altri nei gruppi ritirano (si
   * contano i `messaggio` che ricevono) e fanno girare il loro motore; lo Store manda le buste di gruppo dopo la
   * rilettura della fila, ritira con lo smistamento vero, fa girare il suo motore e passa i fatti al gestore
   * ([PeopleChatMethods.groupsChanged]). Chi dorme non fa niente; senza [me] gira solo il lavoro degli altri.
   */
  private suspend fun groupWork(me: Phone?) {
    repeat(GROUP_ROUNDS) {
      var busy = false
      for (p in inGroups.toList()) {
        if (p in asleep) continue
        quietly {
          if (p.hasMail()) {
            countDelivered(p, p.client.pickup())
            busy = true
          }
        }
        quietly { p.groups.sync() }
      }
      if (me != null && me.groups.known().isNotEmpty()) {
        me.groups.flush()
        quietly {
          if (me.hasMail()) {
            PeopleDispatcher(me.client, notifier, { clock.now }, storeSink(me)).dispatch(me.client.pickup())
            busy = true
          }
        }
        quietly { me.groups.sync() }
        if (!groupSetup) gestore.groupsChanged(me.client)
      }
      if (!busy) return
    }
  }

  /** I `messaggio` ritirati da un telefono degli altri, per [deliveries]. */
  private fun countDelivered(p: Phone, events: List<PeopleEvent>) {
    val pid = pidOfBox[p.mailbox] ?: return
    for (e in events) {
      if (e !is PeopleEvent.Message || ChatTypes.typeOf(e.payload) != ChatTypes.MESSAGGIO) continue
      val m = ChatTypes.midOf(e.payload) ?: continue
      delivered.getOrPut(m) { ConcurrentHashMap() }.merge(pid, 1, Int::plus)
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
      Phone(name, storeVault, devices = 2).also { p ->
        gestore.attach(p.client)
        gestore.attachGroups(p.client, p.groups)
      }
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
    // F8.132 · Passo 6 · Prima di «Ricomincia» lo Store esce dai gruppi (§ 3.8 punto 10).
    runBlocking { gestore.leaveAllGroups(before.client) }
    peopleServer.closeMailbox(before.mailbox)
    mine[who.accountId] = Phone(before.persona.identity()!!.card.name, storeVault, devices = 2).also { p ->
      gestore.attach(p.client)
      gestore.attachGroups(p.client, p.groups)
    }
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

  /**
   * Il telefono di [from] manda una busta `messaggio` vera; lo Store la ritira subito dopo (il lavoro di [act]). F8.132 ·
   * Passo 5 · In un gruppo è un messaggio di gruppo vero, una busta per membro.
   */
  override fun incoming(cid: String, from: String, text: String, at: Long?, mid: String?, re: ChatQuote?): String = act {
    val me = myPhone()
    val ids = PeopleChatIds(me.client)
    val g = groupIds[cid] ?: me.groups.known().firstOrNull { ids.groupCid(it) == cid }
    if (g != null) {
      val other = phoneOfPid(from)
      val m = mid ?: ChatTypes.newMid()
      val quote = re?.let { q -> ChatTypes.Ref(q.mid, boxOf(q.from)) }
      runBlocking { other.client.groupMessage(g, ChatTypes.messaggio(m, at ?: clock.now, text, quote)) }
      if (other.client.state.outbox.isNotEmpty()) sending += other
      return@act m
    }
    val other = requireNotNull(others[from]) { "$from non è un contatto" }
    check(cidOf(from) == cid) { "$cid non è la conversazione con $from" }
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
    check(cidOf(from) == cid) { "le condivisioni nei gruppi non sono della scena" }
    val payload = ChatTypes.condivisione(PampaBase64.encode(PampaCrypto.random(12)), app, "copy", "La spesa", "{}")
    runBlocking { other.client.sendMessage(myPhone().code, payload) }
  }
  override fun incomingGroupInvite(cid: String, from: String, groupName: String) = notYet(INVITES)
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

  override fun restartStore() = act<Unit> {
    newGestore()
    // F8.132 · Passo 6 · Il motore dei gruppi riparte: prima le pulizie a metà e i segni d'uscita (§ 3.8 punto 9). Il
    // giro (il resto di `start()`) lo fa il lavoro dello Store dopo questa scena: qui non si svuota la coda, che il
    // banco guarda per contare le consegne.
    currentPhone()?.let { runBlocking { it.groups.reconcile() } }
  }

  override fun resetQueue() = act {
    if (session.state.value !is HostSession.SignedIn) return@act
    // Si perde solo l'archivio della coda: lo Store ripartito non sa cosa aveva. F8.126b: non con `signedOut`, che ora
    // dimentica anche `g` (è l'uscita dall'account); i permessi e `g` restano, la coda nuova si vede da `queue`.
    File(dir, "chat").listFiles().orEmpty().filter { it.name.startsWith("chat-") }.forEach { it.delete() }
    newGestore()
    notice(ChatWire.What.CHAT)
  }

  /**
   * F8.132 · Passo 6 · Lo stato delle persone si perde e torna dalla copia della rubrica, coi segni d'uscita dei gruppi
   * (§ 3.8 punto 9, G17); l'archivio dei gruppi resta. Il punto del ritiro che torna indietro è di M-21 (B16 resta
   * saltato).
   */
  override fun losePeopleState() = act {
    val me = myPhone()
    val k = PampaCrypto.random(32)
    val version = ++rubricaVersion
    val copy = me.client.exportRubrica(me.account.id, 1, k, version)
    me.loseState(copy, version, k)
    gestore.attach(me.client)
    gestore.attachGroups(me.client, me.groups)
    runBlocking { me.groups.reconcile() }
  }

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

  /**
   * La casella di [pid] si chiude. F8.132 · Passo 6 · Lo Store lo vede come in una consegna: rimanda la sua riserva agli
   * altri amministratori dei suoi gruppi, e il server risponde `gone` (il primo dei due giorni del punto 4 bis).
   */
  override fun gone(pid: String) = act<Unit> {
    peopleServer.closeMailbox(others.getValue(pid).mailbox)
    currentPhone()?.let { runBlocking { GroupMara.probeAdmins(it.groups) } }
  }

  /** Si perdono le buste della Chat nella coda in uscita, poi lo Store riparte (la riconciliazione le trova perse). */
  override fun loseOutbox() {
    runBlocking {
      val me = myPhone()
      for (m in me.client.chatOutbox()) me.client.dropChat(m)
    }
    restartStore()
  }

  // ── I gruppi (F8.132 · Passo 5) ─────────────────────────────────────────────────────────────────────────────────────

  /** L'id del motore del gruppo [cid]: uno della scena, o uno nato da Mail (`chat.group.create`). */
  private fun gid(cid: String): String {
    groupIds[cid]?.let { return it }
    val me = myPhone()
    val ids = PeopleChatIds(me.client)
    return me.groups.known().firstOrNull { ids.groupCid(it) == cid }?.also { groupIds[cid] = it } ?: error("$cid non è un gruppo")
  }

  /** Il telefono di [pid] ([ChatRef.ME] per il mio): un contatto, o uno di fuori entrato in un gruppo. */
  private fun phoneOfPid(pid: String): Phone = if (pid == ChatRef.ME) myPhone() else others[pid] ?: strangers[pid] ?: error("$pid non ha un telefono")

  private fun boxOf(pid: String): String = phoneOfPid(pid).mailbox

  /** Il telefono di una casella: il mio, un contatto o uno di fuori. */
  private fun phoneOfBox(mailbox: String): Phone? {
    val me = myPhone()
    if (mailbox == me.mailbox) return me
    val pid = pidOfBox[mailbox] ?: return null
    return others[pid] ?: strangers[pid]
  }

  /**
   * Il server della fila tiene al più 10 atti al minuto per account (S16, punto 21), e l'orologio della scena sta fermo:
   * prima di ogni atto della preparazione il server delle persone va avanti di un minuto (solo lui, come [peopleOffset]
   * per le richieste di un giorno).
   */
  private fun breathe() {
    peopleOffset += MINUTE
    peopleServer.now = clock.now + peopleOffset
  }

  /** Un telefono di fuori (non un mio contatto) che entra nei gruppi della scena. */
  private fun stranger(name: String): Phone {
    val p = Phone(name)
    val pid = PeopleChatIds(myPhone().client).pid(p.persona.identity()!!.card.root)
    strangers[pid] = p
    pidOfBox[p.mailbox] = pid
    inGroups += p
    return p
  }

  /** Il gruppo [g] come lo vedo io. */
  private fun view(g: String) = requireNotNull(myPhone().groups.view(g)) { "il gruppo $g non c'è" }

  /** Chi fa un gesto degli altri: il primo amministratore sveglio che non sono io (né [not]); senza, io. */
  private fun actor(g: String, not: String? = null): Phone {
    val me = myPhone()
    for (a in view(g).admins) {
      if (a == me.mailbox || a == not) continue
      val p = phoneOfBox(a) ?: continue
      if (p !in asleep) return p
    }
    return me
  }

  /**
   * Un gesto degli altri telefoni. Col server giù per me ([serverDown]) il server c'è per loro, e gira solo il loro
   * lavoro; poi, come ogni gesto della scena, il lavoro dello Store ([act]), di nuovo senza rete.
   */
  private fun <T> othersDo(block: suspend () -> T): T = act {
    val down = serverDownOn
    if (down) {
      peopleServer.offline = false
      othersOnly = true
    }
    try {
      val r = runBlocking { block() }
      storeWork()
      r
    } finally {
      if (down) {
        peopleServer.offline = true
        othersOnly = false
      }
    }
  }

  /**
   * Un gruppo vero (§ 3.8): lo crea il protetto (io, o [protectedPid]); gli altri entrano col suo QR e lui li approva
   * nell'ordine di [members] (così i membri sono in ordine d'ingresso, io per ultimo), poi nomina gli altri
   * amministratori. Con la protezione spenta la spegne lui. I fatti della preparazione non diventano voci. In un gruppo
   * di più di [LIGHT_GROUP] persone (B08: la rubrica a pagine) gli altri membri chiedono di entrare e basta: non leggono
   * la fila (lo Store, l'unico che si guarda, la legge tutta).
   */
  override fun addGroup(name: String, members: List<String>, iAmAdmin: Boolean, otherAdmins: List<String>, protectedPid: String?): String = act {
    val me = myPhone()
    val creatorPid = when {
      protectedPid != null && protectedPid != ChatRef.ME -> protectedPid
      iAmAdmin -> ChatRef.ME
      otherAdmins.isNotEmpty() -> otherAdmins.first()
      else -> members.first()
    }
    val creator = phoneOfPid(creatorPid)
    val joiners = (members.filter { it != creatorPid } + listOf(ChatRef.ME).filter { creatorPid != ChatRef.ME }).map(::phoneOfPid)
    val admins = (otherAdmins + listOfNotNull(ChatRef.ME.takeIf { iAmAdmin })).filter { it != creatorPid }.distinct().map(::phoneOfPid)
    val light = members.size > LIGHT_GROUP
    inGroups += (if (light) admins + creator else members.map(::phoneOfPid) + creator).filter { it !== me }
    groupSetup = true
    val g = try {
      breathe()
      val g = runBlocking { creator.groups.create(name) }
      if (joiners.isNotEmpty()) {
        val qr = runBlocking { creator.groups.qr(g) }
        if (creator === me) groupQrs[g] = qr
        runBlocking { for (j in joiners) j.groups.join(qr) }
        storeWork()
        val asked = creator.groups.requests(g).associate { it.mailbox to it.m }
        val ms = joiners.map { requireNotNull(asked[it.mailbox]) { "la richiesta di ${it.mailbox} non è arrivata" } }
        breathe()
        runBlocking { creator.groups.approve(g, ms) }
        storeWork()
      }
      for (a in admins) {
        breathe()
        runBlocking { creator.groups.appoint(g, a.mailbox) }
      }
      if (protectedPid == null) {
        breathe()
        runBlocking { creator.groups.passProtection(g, null) }
      }
      storeWork()
      check(g in me.groups.groups()) { "non sono nel gruppo $name" }
      g
    } finally {
      groupSetup = false
    }
    gestore.skipGroupFacts(me.client)
    PeopleChatIds(me.client).groupCid(g).also { groupIds[it] = g }
  }

  /**
   * Un fatto del gruppo con la revisione [rev], scritto da un altro amministratore (o da me, se non ce ne sono): prima
   * tanti cambi di chiave quanti servono ad arrivare a `rev - 1`, poi il fatto. Uno stato più vecchio non si scrive
   * (sulla fila vera non si torna indietro), e lo Store non vede niente.
   */
  override fun groupEvent(cid: String, event: String, rev: Long, who: String?, target: String?, name: String?) = othersDo<Unit> {
    val g = gid(cid)
    if (rev <= view(g).rev) return@othersDo
    val by = actor(g)
    while (requireNotNull(by.groups.view(g)).rev < rev - 1) {
      breathe()
      by.groups.rotate(g)
    }
    breathe()
    when (event) {
      ChatWire.GroupEvent.RENAMED -> by.groups.rename(g, requireNotNull(name) { "renamed senza nome" })
      else -> notYet("il fatto $event scritto dalla scena")
    }
  }

  /**
   * F8.132 · Passo 6 · Mara (uno Store modificato) entra col mio QR e la nomino io; [unprotect]: se sono il protetto, spengo
   * la protezione (se no nessuno mi può togliere). I fatti della preparazione non diventano voci.
   */
  private fun maraOf(g: String, unprotect: Boolean): Phone {
    maras[g]?.let { return it }
    val me = myPhone()
    groupSetup = true
    val mara = try {
      val qr = groupQrs.getOrPut(g) { runBlocking { me.groups.qr(g) } }
      val mara = stranger("Mara")
      runBlocking { mara.groups.join(qr) }
      storeWork()
      val m = requireNotNull(me.groups.requests(g).firstOrNull { it.mailbox == mara.mailbox }) { "la richiesta di Mara non è arrivata" }.m
      breathe()
      runBlocking { me.groups.approve(g, listOf(m)) }
      storeWork()
      breathe()
      runBlocking { me.groups.appoint(g, mara.mailbox) }
      storeWork()
      if (unprotect && view(g).pr == me.mailbox) {
        breathe()
        runBlocking { me.groups.passProtection(g, null) }
      }
      storeWork()
      mara
    } finally {
      groupSetup = false
    }
    gestore.skipGroupFacts(me.client)
    maras[g] = mara
    return mara
  }

  /** F8.132 · Passo 6 · Mara mi toglie con un atto che gli altri scartano: per me l'uscita è da confermare (punto 9). */
  override fun removedFromGroup(cid: String) = act<Unit> {
    val g = gid(cid)
    val mara = maraOf(g, unprotect = true)
    breathe()
    runBlocking { GroupMara.removeBadly(mara.groups, g, myPhone().mailbox) }
  }

  /** F8.132 · Passo 6 · Mara scrive la continuazione (`riallinea`): se aspetto ancora, torno dentro (`restored`). */
  override fun restoredToGroup(cid: String) = act<Unit> {
    val g = gid(cid)
    val mara = requireNotNull(maras[g]) { "nessuno mi ha tolto da $cid" }
    breathe()
    runBlocking { GroupMara.restore(mara.groups, g) }
  }

  /**
   * F8.132 · Passo 6 · Gli amministratori si spengono e chiedo il mio prossimo gettone (`rinnova`); dopo un giorno senza
   * risposta la gestione è in pausa (punto 11). Con [paused] `false` si riaccendono, e la risposta arriva.
   */
  override fun groupPaused(cid: String, paused: Boolean) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val admins = view(g).admins.filter { it != me.mailbox }.mapNotNull(::phoneOfBox)
    if (paused) {
      asleep += admins
      runBlocking { GroupMara.askRenew(me.groups, g) }
      peopleOffset += FakeChatClock.DAY + MINUTE
      peopleServer.now = clock.now + peopleOffset
    } else {
      asleep -= admins.toSet()
    }
  }

  /** Un altro amministratore (o io, se non ce ne sono) toglie [pid]. */
  override fun removeMember(cid: String, pid: String) = othersDo<Unit> {
    val g = gid(cid)
    actor(g).groups.remove(g, boxOf(pid))
  }

  /** Qualcuno di fuori chiede di entrare col mio QR: un telefono nuovo. Ridà il `joinId` (il suo `m`). */
  override fun joinRequest(cid: String, name: String): String = act {
    val me = myPhone()
    val g = gid(cid)
    val qr = groupQrs.getOrPut(g) { runBlocking { me.groups.qr(g) } }
    val p = stranger(name)
    runBlocking { p.groups.join(qr) }
    storeWork()
    requireNotNull(me.groups.requests(g).firstOrNull { it.mailbox == p.mailbox }) { "la richiesta di $name non è arrivata" }.m
  }

  /** Un altro amministratore nomina o toglie [pid]; al protetto il ruolo lo toglie solo lui. */
  override fun setAdmin(cid: String, pid: String, on: Boolean) = othersDo<Unit> {
    val g = gid(cid)
    val box = boxOf(pid)
    val by = if (!on && box == view(g).pr) requireNotNull(phoneOfBox(box)) else actor(g, not = box)
    if (on) by.groups.appoint(g, box) else by.groups.demote(g, box)
  }

  /** Il protetto passa la protezione a [to], o la spegne. */
  override fun passProtection(cid: String, to: String?) = othersDo<Unit> {
    val g = gid(cid)
    val by = requireNotNull(view(g).pr?.let(::phoneOfBox)) { "nel gruppo non c'è un protetto" }
    by.groups.passProtection(g, to?.let(::boxOf))
  }

  /** Il server della fila mi toglie (o mi rimette) fra gli amministratori; lo Store rilegge la fila. */
  override fun serverSeesMeAdmin(cid: String, on: Boolean) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val q = peopleServer.queues.queues.getValue(requireNotNull(view(g).f))
    q.admins = if (on) (q.admins + me.mailbox).distinct() else q.admins - me.mailbox
    runBlocking { me.groups.read(g) }
  }

  /** Le prossime [times] scritture di un atto nella fila del gruppo trovano un altro atto arrivato prima. */
  override fun groupConflicts(cid: String, times: Int) = act<Unit> {
    val f = requireNotNull(view(gid(cid)).f)
    var left = times
    peopleServer.queues.hostile.beforeWrite = { _, ff ->
      if (ff == f && left > 0) {
        left--
        peopleServer.queues.append(f, ByteArray(64) { 1 }, ByteArray(64) { 2 })
      }
    }
  }

  /** [by] (Mara, uno Store modificato) cambia la chiave e guasta la riga di gettone di [row]. */
  override fun tokenSpoiled(cid: String, by: String, row: String) = othersDo {
    GroupMara.spoilRow(phoneOfPid(by).groups, gid(cid), boxOf(row))
  }

  /**
   * F8.132 · Passo 7 · [by] (Mara, uno Store modificato) scrive una rinomina firmata con un altro nome nello stato: chi la
   * legge la scarta e sa chi l'ha firmata (`integrity` con `act` e `who`, § 3.8 punto 13).
   */
  override fun actRejected(cid: String, by: String) = othersDo<Unit> {
    breathe()
    GroupMara.forgeRename(phoneOfPid(by).groups, gid(cid), "Vero", "Falso")
  }

  /**
   * F8.132 · Passo 7 · Un altro amministratore mi scrive con uno `st` che nomina il mio ultimo atto con un'altra impronta
   * (§ 3.8 punto 13). Senza prova ([proven] `false`) la rilettura mi ridà lo stesso atto: `stuck`, e la gestione va
   * avanti. Con la prova il server dà a me una copia della fila con quell'atto cambiato: `forked`, e la gestione si
   * ferma. Le riletture per uno `st` sono al più una all'ora per autore: la seconda volta passa un'ora.
   */
  override fun groupSplit(cid: String, proven: Boolean) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val v = view(g)
    val by = requireNotNull(v.admins.firstOrNull { it != me.mailbox }?.let(::phoneOfBox)) { "nel gruppo non c'è un altro amministratore" }
    if (proven) {
      val f = requireNotNull(v.f)
      val q = peopleServer.queues
      val fork = q.fork(f)
      q.replace(fork, v.r, PampaCrypto.random(64))
      val account = me.account.id
      q.hostile.redirect = { who, ff -> if (who == account && ff == f) fork else null }
      peopleOffset += HOUR + MINUTE
      peopleServer.now = clock.now + peopleOffset
    }
    val st = GroupContent.st(v.r, PampaCrypto.random(32))
    runBlocking { by.client.groupMessage(g, GroupContent.withGroupFields(ChatTypes.messaggio(ChatTypes.newMid(), clock.now, "Ciao", null), st, null)) }
    if (by.client.state.outbox.isNotEmpty()) sending += by
  }
  /**
   * F8.132 · Passo 6 · Mara, amministratrice, esce: l'atto seguente è la sola rotazione, che tocca a me (punto 5). Con [on]
   * la mia scrittura nella fila non passa (la rete), e dopo un giorno la gestione aspetta con `rotation`; con [on]
   * `false` passa, e la rotazione si scrive.
   */
  override fun rotationPending(cid: String, on: Boolean) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    if (on) {
      val f = requireNotNull(view(g).f)
      val mara = maraOf(g, unprotect = false)
      val account = me.account.id
      peopleServer.queues.hostile.beforeWrite = { who, ff -> if (ff == f && who == account) throw IOException("la rete è giù per la fila") }
      breathe()
      runBlocking { mara.groups.leave(g) }
      storeWork()
      peopleOffset += FakeChatClock.DAY + MINUTE
      peopleServer.now = clock.now + peopleOffset
    } else {
      peopleServer.queues.hostile.beforeWrite = null
    }
  }
  /**
   * F8.132 · Passo 7 · **La ripresa senza risposte** (§ 3.8 punto 17 bis). Lo Store è via; Mara (amministratrice) cambia
   * la chiave (A1), poi scrive la base: la prima volta in un gruppo un'altra rotazione buona, le volte dopo una rotazione
   * con un nome falso nello stato. I compagni leggono tutto (hanno A1 e sanno se la base conta), poi si spengono con
   * Mara. Il server butta i pacchetti di A1. Lo Store torna, il suo pacchetto di A1 non c'è più: manda `ripresa`, nessuno
   * risponde, e dopo un giorno prende la base (via (B)): `changed`, e lo stato è da confermare.
   */
  override fun groupChanged(cid: String) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val mara = maraOf(g, unprotect = true)
    val others = view(g).members.mapNotNull { phoneOfBox(it.mailbox) }.filter { it !== me && it !== mara }
    asleep -= mara
    asleep -= others.toSet()
    away = true
    try {
      breathe()
      runBlocking { mara.groups.rotate(g) }
      storeWork()
      val f = requireNotNull(mara.groups.view(g)?.f)
      val a1 = requireNotNull(mara.groups.view(g)).r
      breathe()
      runBlocking { if (goodBase.add(g)) mara.groups.rotate(g) else GroupMara.forgeRotation(mara.groups, g, "Falso") }
      storeWork()
      peopleServer.queues.dropPackets(f, a1)
      asleep += mara
      asleep += others
    } finally {
      away = false
    }
    storeWork()
    peopleOffset += FakeChatClock.DAY + MINUTE
    peopleServer.now = clock.now + peopleOffset
  }

  /**
   * F8.132 · Passo 7 · I compagni (non Mara) si riaccendono, ritirano la `ripresa` e rispondono dopo un tempo a caso fino
   * a un minuto: i pacchetti rifatti, e per la base `riscontro` (la contano) o `scartato` (l'hanno scartata).
   */
  override fun groupConfirmed(cid: String) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val mara = maras[g]
    asleep -= view(g).members.mapNotNull { phoneOfBox(it.mailbox) }.filter { it !== me && it !== mara }.toSet()
    storeWork()
    breathe()
  }

  /** F8.132 · Passo 7 · Come [groupConfirmed]: con la base falsa i compagni la scartano, e la ripresa completa la butta. */
  override fun groupBaseDiscarded(cid: String) = groupConfirmed(cid)

  /**
   * Entro col QR di Ada (il primo di [admins]) in un gruppo suo. Con [confirm] c'è un secondo amministratore (un
   * telefono di fuori): Ada inoltra la mia richiesta e si spegne, l'altro la approva, e il mio ingresso resta da
   * confermare (Ada non dice sì).
   */
  override fun joinedGroup(name: String, members: List<String>, admins: List<String>, confirm: Boolean): String = act {
    val me = myPhone()
    val ada = phoneOfPid(admins.first())
    inGroups += members.map(::phoneOfPid) + ada
    groupSetup = true
    val g = try {
      breathe()
      val g = runBlocking { ada.groups.create(name) }
      val qr = runBlocking { ada.groups.qr(g) }
      val shadow = if (confirm) stranger("Ombra") else null
      val first = members.filter { it != admins.first() }.map(::phoneOfPid) + listOfNotNull(shadow)
      if (first.isNotEmpty()) {
        runBlocking { for (j in first) j.groups.join(qr) }
        storeWork()
        val asked = ada.groups.requests(g).associate { it.mailbox to it.m }
        breathe()
        runBlocking { ada.groups.approve(g, first.map { requireNotNull(asked[it.mailbox]) { "la richiesta di ${it.mailbox} non è arrivata" } }) }
        storeWork()
      }
      for (a in admins.drop(1).map(::boxOf) + listOfNotNull(shadow?.mailbox)) {
        breathe()
        runBlocking { ada.groups.appoint(g, a) }
      }
      // Gli altri amministratori leggono la loro nomina prima che arrivi l'inoltro: un `ingresso` inoltrato a chi non si
      // sa ancora amministratore si butta (chi entra lo ripete dopo un'ora).
      storeWork()
      runBlocking { me.groups.join(qr) }
      storeWork()
      val by = if (shadow != null) {
        asleep += ada
        shadow
      } else {
        ada
      }
      val m = requireNotNull(by.groups.requests(g).firstOrNull { it.mailbox == me.mailbox }) { "la mia richiesta non è arrivata" }.m
      breathe()
      runBlocking { by.groups.approve(g, listOf(m)) }
      storeWork()
      check(g in me.groups.groups()) { "non sono entrato in $name" }
      g
    } finally {
      groupSetup = false
    }
    PeopleChatIds(me.client).groupCid(g).also { groupIds[it] = g }
  }

  /** Chi ha inoltrato il mio ingresso (e non l'ha confermato) mi dice di no. */
  override fun joinRefused(cid: String) = act<Unit> {
    val g = gid(cid)
    val inviter = requireNotNull(view(g).confirmBy?.let(::phoneOfBox)) { "il mio ingresso non è da confermare" }
    runBlocking { GroupMara.refuseJoin(inviter.groups, g, myPhone().mailbox) }
  }

  /**
   * F8.132 · Passo 7 · Col server giù per me: per un attimo la rete c'è, il mio gesto in attesa parte e la risposta si
   * perde; poi il server cancella la fila (col segno), e lo Store la legge sparita. Dopo 7 giorni il gesto è `unknown`.
   */
  override fun filaLost(cid: String) = act<Unit> {
    val me = myPhone()
    val g = gid(cid)
    val f = requireNotNull(view(g).f)
    peopleServer.offline = false
    try {
      peopleServer.queues.hostile.loseWrites = 1
      runBlocking { GroupMara.driveNow(me.groups, g) }
      peopleServer.queues.hostile.loseWrites = 0
      peopleServer.queues.erase(f)
      runBlocking { me.groups.read(g) }
    } finally {
      peopleServer.offline = serverDownOn
    }
  }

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
  /**
   * F8.132 · Passo 6 · Gli atti scritti dal mio motore dei gruppi, uno per riga: `<cid>|<gesti>`, coi gesti come
   * `nomina:<pid>,protezione:<pid>,esce:me` (le caselle diventano `pid`).
   */
  override val groupActs: List<String>
    get() {
      val me = currentPhone() ?: return emptyList()
      val ids = PeopleChatIds(me.client)
      fun who(box: String): String = if (box == me.mailbox) ChatRef.ME else pidOfBox[box] ?: box
      return me.groups.known().flatMap { g ->
        GroupMara.acts(me.groups, g).map { act ->
          "${ids.groupCid(g)}|" + act.split(',').joinToString(",") { part -> if (':' in part) part.substringBefore(':') + ":" + who(part.substringAfter(':')) else part }
        }
      }
    }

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
    /** F8.132 · Passo 5 · I giri del giro dei gruppi prima di arrendersi (una nota tira l'altra). */
    private const val GROUP_ROUNDS = 12
    /** Oltre questi membri gli altri telefoni di un gruppo della scena non leggono la fila (B08). */
    private const val LIGHT_GROUP = 40
    private const val MINUTE = 61_000L
    private const val HOUR = 3_600_000L
    private const val INVITES =
      "un invito-gruppo arrivato da un contatto lo prova il finto: nel corredo nessuno scenario del vero lo chiede"

    /**
     * Gli scenari del corredo che il gestore vero **non** fa ancora, col motivo. Si accorcia a ogni passo di F8.126;
     * quelli che non ci sono qui girano.
     */
    val SKIPS: Map<String, String> = buildMap {
      // F8.126b · Le due regole si provano con testi veri in VeroF8126bTest (B06 con 16 KB in UTF-8, B07 su ChatBook).
      put("B06", LIMITS)
      put("B07", LIMITS)
      put("B16", M21)
      // F8.132 · Passo 7 · B26, B27, B58 e tutti i G girano sui gruppi veri.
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
