package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatDeliveryListener
import dev.antigravity.fluidengine.people.ChatDeliveryOutcome
import dev.antigravity.fluidengine.people.OutboxScheduler
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSink
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.GeneralSecurityException
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.126c · **Le prove delle verifiche lampo** (richiesta-c.md, punti 1–7) sul gestore vero, con le persone vere sopra il
 * server finto. Ognuna è rossa su `f74ece2982` (F8.126b) e verde dopo; la classe compila anche contro F8.126b (le cose
 * nuove si guardano solo da fuori: quello che arriva al server, quello che finisce nella coda di Mail, le richieste a
 * WorkManager).
 *
 * - (1) due scritture dello stato delle persone che non riescono dopo l'esito `sent`, poi un ritiro sullo stesso
 *   cliente: la busta non riparte;
 * - (2) `chat.read` interrotta fra l'archivio della Chat e la coda in uscita, con un riavvio o a processo vivo: la spunta
 *   parte una volta sola;
 * - (3) «Non mostrare più» e il blocco fra la decisione dello smistamento e la scrittura: niente card;
 * - (4) un cliente senza guardiano non manda nemmeno le spunte;
 * - (5, 6) le richieste a WorkManager: niente risveglio a vuoto al collegamento, niente giro ogni secondo, una sola
 *   richiesta a telefono bloccato e fuori dalla serratura breve;
 * - (7) il file dei permessi che per un momento non si apre non si azzera.
 */
class PeopleChatF8126cTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8126c").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

  /** La cassaforte dello stato delle persone, che a comando non riesce a chiudere (un disco pieno). */
  private class FlakyVault(private val inner: PersonVault) : PersonVault {
    @Volatile var failing = false

    /** Chiamata una volta, subito prima del primo errore: la prova vede il disco com'era in quel momento. */
    @Volatile var beforeFail: (() -> Unit)? = null

    override fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray {
      if (failing) {
        beforeFail?.also { beforeFail = null }?.invoke()
        throw IOException("il disco è pieno")
      }
      return inner.seal(role, plaintext, aad)
    }

    override fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray): ByteArray = inner.open(role, sealed, aad)
  }

  private inner class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    @Volatile var lockedNow = false

    /** Chiamata quando il gestore chiede il nome di un'app: dopo aver preso il contatto, prima di scrivere. */
    @Volatile var onAppName: (() -> Unit)? = null
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun locked() = lockedNow
    override fun appName(packageName: String): String? {
      onAppName?.also { onAppName = null }?.invoke()
      return "Pampa Notes".takeIf { packageName == NOTES }
    }
    override fun now() = server.now
  }

  /** Le richieste a WorkManager, e se qualcuna è arrivata tenendo la serratura breve del cliente. */
  private class Requests : OutboxScheduler {
    val calls: MutableList<Long> = Collections.synchronizedList(ArrayList())
    val insideLock = AtomicBoolean(false)
    @Volatile var client: PeopleClient? = null

    override fun requestFlush(delayMillis: Long) {
      calls += delayMillis
      val c = client ?: return
      // La serratura breve: un altro filo la prende subito solo se chi chiede non la tiene. Se la tiene, il filo resta
      // ad aspettare e finisce quando la serratura si libera (aspettarlo qui sarebbe un nodo).
      val other = thread(isDaemon = true) { c.stagedChat() }
      other.join(2_000)
      if (other.isAlive) insideLock.set(true)
    }
  }

  private val stateVault = FlakyVault(ada.first.vault)
  private val host = Host()
  private lateinit var me: PeopleClient
  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
  private lateinit var archive: PeopleChatArchive
  private lateinit var chat: PeopleChatMethods
  private val shown = ArrayList<StoreNotice>()
  private val notifier = object : AppNotifier {
    override fun notifyApp(packageName: String, what: String) = true
    override fun show(notice: StoreNotice) {
      shown += notice
    }
  }

  private lateinit var g: String
  private lateinit var cid: String
  private lateinit var pid: String

  /** Un cliente delle persone sul disco di Ada, con la cassaforte che può non chiudere e le richieste a WorkManager [scheduler]. */
  private fun client(scheduler: OutboxScheduler = OutboxScheduler.None): PeopleClient =
    PeopleClient(
      ada.first.persona,
      PeopleStateStore(File(ada.first.dir, "persone.bin"), stateVault),
      PeopleApi(ada.first.device.http, ada.first.device.auth),
      clock = { server.now },
      scheduler = scheduler,
    )

  /** La cassaforte dell'archivio della Chat: la stessa a ogni avvio (le chiavi del telefono restano). */
  private val archiveVault = MemoryPersonVault()

  private fun newStore(): PeopleChatMethods {
    archive = PeopleChatArchive(File(dir, "chat"), archiveVault)
    return PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), archive, probe = { m, p -> probe(m, p) })
  }

  /** Lo Store riparte sullo stesso disco: un cliente e un gestore nuovi, collegati. */
  private fun restart() {
    me = client()
    host.people = me
    chat = newStore().also { it.attach(me) }
  }

  @Before
  fun setUp() {
    runBlocking {
      ada.client.request(ada.client.lookup(marco.code), "Ciao Marco!")
      marco.client.accept(marco.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
      ada.client.pickup()
      marco.client.pickup()
      ada.client.pickup()
    }
    host.who = ChatSignIn("acc-ada", "ingresso-1")
    restart()
    assertTrue(chat.grant(MAIL))
    g = freshG()
    val ids = PeopleChatIds(me)
    val root = me.contact(marco.code)!!.card.root
    cid = ids.directCid(root)
    pid = ids.pid(root)
    // Il primo svuotamento di questo avvio: il guardiano della coda gira qui.
    flush()
  }

  // ── Gli aiuti ───────────────────────────────────────────────────────────────────────────────────────────────────

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun freshG(): String =
    ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun send(mid: String, t: String): JsonObject =
    call(ChatWire.SEND, withG(buildJsonObject { put("cid", cid); put("mid", mid); putJsonObject("body") { put("text", t) } }))

  private fun readOne(mid: String): JsonObject =
    call(ChatWire.READ, withG(buildJsonObject { put("cid", cid); putJsonArray("refs") { addJsonObject { put("cid", cid); put("from", pid); put("mid", mid) } } }))

  private fun newMid() = ChatTypes.newMid()

  /** L'id di una cosa condivisa: è dell'app (12 byte), non un `mid`. */
  private fun appId() = PampaBase64.encode(PampaCrypto.random(12))

  private fun flush() = runBlocking { me.flush() }

  /** Quello che arriva a Marco, per tipo. */
  private fun marcoGets(type: String): List<JsonObject> = runBlocking { marco.client.pickup() }
    .filterIsInstance<PeopleEvent.Message>().map { it.payload }.filter { ChatTypes.typeOf(it) == type }

  private fun dispatch(sink: PeopleChatSink = chat.sink(me)) =
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, sink).dispatch(me.pickup()) }

  private fun drain(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    while (true) {
      val page = call(ChatWire.PULL, withG(buildJsonObject {}))
      val items = (page["items"] as JsonArray).map { it.jsonObject }
      if (items.isEmpty()) return all
      all += items
      call(ChatWire.ACK, withG(buildJsonObject { put("queue", page.text("queue")); put("upTo", items.last().long("seq")) }))
    }
  }

  /** Le buste arrivate al server, in tutte le caselle (quelle per Marco e le mie per i miei dispositivi). */
  private fun onServer(): Int = server.mailboxes.values.sumOf { it.envelopes.size }

  private fun marcoMailbox(): Int = server.mailboxes[marco.mailbox]!!.envelopes.size

  private val diskRoots get() = listOf(ada.first.dir, dir)

  private fun diskNow(): Map<File, ByteArray> = diskRoots.flatMap { it.walk().toList() }.filter { it.isFile }.associateWith { it.readBytes() }

  /** Il disco torna com'era in [saved]: quello che lo Store ha scritto dopo non c'è (è caduto). */
  private fun restore(saved: Map<File, ByteArray>) {
    for (f in diskRoots.flatMap { it.walk().toList() }.filter { it.isFile }) if (f !in saved) f.delete()
    for ((f, bytes) in saved) f.writeBytes(bytes)
  }

  /** Un messaggio di Marco arrivato nella coda di Mail, da leggere. */
  private fun incoming(text: String): String {
    val mm = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, text)) }
    dispatch()
    return mm
  }

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun JsonObject.reason(): String? = text("reason")

  // ── 1 · Lo stato delle persone che non si scrive dopo l'esito sent ──────────────────────────────────────────────

  @Test
  fun `1 due scritture dello stato non riescono dopo l'esito sent - un ritiro sullo stesso cliente non la rimanda`() {
    val m = newMid()
    val before = marcoMailbox()
    send(m, "una volta sola")
    val real = me.chatDeliveries!!
    me.chatDeliveries = ChatDeliveryListener { outcomes ->
      real.onDeliveries(outcomes)
      // L'esito è scritto nell'archivio della Chat: da qui il disco delle persone è pieno (anche per il salvataggio di riserva).
      if (outcomes.any { it.mid == m && it.state == ChatDeliveryOutcome.State.SENT }) stateVault.failing = true
    }
    assertTrue("lo svuotamento cade sul disco pieno", runCatching { flush() }.isFailure)
    assertEquals("la busta è partita una volta", before + 1, marcoMailbox())
    stateVault.failing = false
    me.chatDeliveries = real
    // Il campanello sullo stesso cliente vivo: il ritiro rilegge lo stato dal disco, poi svuota.
    runBlocking { me.pickup() }
    flush()
    assertEquals("la busta già sent non riparte", before + 1, marcoMailbox())
    assertEquals("sent", send(m, "una volta sola").text("state"))
    assertTrue("niente resta in coda", me.state.outbox.isEmpty())
  }

  // ── 2 · La lettura interrotta fra i due archivi ────────────────────────────────────────────────────────────────

  @Test
  fun `2 lettura interrotta fra l'archivio e la coda, poi un riavvio - la spunta parte una volta`() {
    val mm = incoming("leggimi dopo il riavvio")
    var disk: Map<File, ByteArray>? = null
    probe = { method, p ->
      if (method == ChatWire.READ && p == PeopleChatPoint.BEFORE_EXIT) {
        // Lo Store cade quando prova a rendere spedibili le buste: l'archivio della Chat ha già le letture.
        stateVault.beforeFail = { disk = diskNow() }
        stateVault.failing = true
      }
    }
    assertNotNull("la lettura non va in fondo", readOne(mm).reason())
    probe = { _, _ -> }
    stateVault.failing = false
    restore(checkNotNull(disk) { "lo Store non è caduto dove serviva" })
    restart()
    flush()
    assertNull("Mail ripete la lettura", readOne(mm).reason())
    flush()
    assertEquals("la letta parte una volta, e non sparisce", 1, marcoGets(ChatTypes.LETTA).size)
  }

  @Test
  fun `2 lettura interrotta, un riavvio e un'altra lettura prima del giro - ogni spunta parte una volta`() {
    val first = incoming("la prima")
    val second = incoming("la seconda")
    var disk: Map<File, ByteArray>? = null
    probe = { method, p ->
      if (method == ChatWire.READ && p == PeopleChatPoint.BEFORE_EXIT) {
        stateVault.beforeFail = { disk = diskNow() }
        stateVault.failing = true
      }
    }
    assertNotNull("la prima lettura non va in fondo", readOne(first).reason())
    probe = { _, _ -> }
    stateVault.failing = false
    restore(checkNotNull(disk) { "lo Store non è caduto dove serviva" })
    restart()
    // Mail legge l'altro messaggio prima che il lavoro in sottofondo svuoti la coda: le due letture aspettano insieme.
    assertNull(readOne(second).reason())
    flush()
    assertNull("Mail ripete la prima lettura", readOne(first).reason())
    flush()
    val ids = marcoGets(ChatTypes.LETTA).flatMap { p -> (p["ids"] as JsonArray).map { (it as JsonPrimitive).content } }
    assertEquals("ogni spunta una volta", listOf(first, second).sorted(), ids.sorted())
  }

  @Test
  fun `2 la coda in uscita non si salva rendendo spedibile la lettura - ripetuta, la spunta parte una volta`() {
    val mm = incoming("leggimi a processo vivo")
    probe = { method, p ->
      if (method == ChatWire.READ && p == PeopleChatPoint.BEFORE_EXIT) stateVault.failing = true
    }
    assertNotNull("la lettura non va in fondo", readOne(mm).reason())
    probe = { _, _ -> }
    stateVault.failing = false
    assertNull("Mail ripete la lettura", readOne(mm).reason())
    flush()
    assertEquals("la letta parte una volta, e non sparisce", 1, marcoGets(ChatTypes.LETTA).size)
  }

  // ── 3 · «Non mostrare più» e il blocco a metà smistamento ──────────────────────────────────────────────────────

  @Test
  fun `3 Non mostrare più fra la decisione dello smistamento e la scrittura - la card non entra`() {
    val real = chat.sink(me)
    val sink = object : PeopleChatSink {
      override fun message(event: PeopleEvent.Message): ChatSinkResult {
        // Lo smistamento ha già deciso che la cosa va anche alla Chat; adesso l'utente sceglie «Non mostrare più».
        runBlocking { me.edit { it.mutedInApps += "$NOTES|${marco.code}" } }
        return real.message(event)
      }

      override fun mine(event: PeopleEvent): ChatSinkResult = real.mine(event)
    }
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.condivisione(appId(), NOTES, "copy", "Lista della spesa", "{}")) }
    dispatch(sink)
    assertTrue("nessuna card nella coda di Mail", drain().none { it.text("kind") == "message" })
  }

  @Test
  fun `3 un blocco dopo che il gestore ha preso il contatto e prima che scriva - la card non entra`() {
    host.onAppName = { runBlocking { me.block(marco.mailbox) } }
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.condivisione(appId(), NOTES, "copy", "Da non vedere", "{}")) }
    dispatch()
    assertNull("il blocco è avvenuto a metà", host.onAppName)
    assertTrue("nessuna card di chi è bloccato", drain().none { it.text("kind") == "message" })
  }

  // ── 4 · Un cliente senza guardiano ─────────────────────────────────────────────────────────────────────────────

  @Test
  fun `4 un cliente senza guardiano non manda niente della Chat, nemmeno le spunte`() {
    val mm = incoming("letto senza guardiano")
    assertNull(readOne(mm).reason())
    assertEquals("queued", send(newMid(), "fermo senza guardiano").text("state"))
    val before = onServer()
    // Uno Store che crea il cliente senza collegarlo al gestore (il lavoro di WorkManager di uno Store sbagliato).
    val bare = client()
    val queued = bare.state.outbox.size
    assertTrue("in coda il messaggio, la letta e la letta-mia: $queued", queued >= 3)
    runBlocking { bare.flush() }
    assertEquals("niente parte senza guardiano", before, onServer())
    assertEquals(queued, bare.state.outbox.size)
    // Collegato, parte tutto.
    host.people = bare
    chat.attach(bare)
    runBlocking { bare.flush() }
    assertEquals(before + queued, onServer())
  }

  // ── 5, 6 · Le richieste a WorkManager ──────────────────────────────────────────────────────────────────────────

  @Test
  fun `5 il collegamento a coda vuota non chiede un giro a WorkManager`() {
    val requests = Requests()
    val c = client(requests).also { requests.client = it }
    assertTrue(c.state.outbox.isEmpty())
    host.people = c
    chat.attach(c)
    assertEquals("nessun giro a vuoto (e nessun lavoro annullato)", emptyList<Long>(), requests.calls.toList())
  }

  @Test
  fun `5 6 senza guardiano le buste della Chat aspettano senza giri ogni secondo, e il collegamento chiede un giro solo`() {
    assertEquals("queued", send(newMid(), "aspetto il guardiano").text("state"))
    val before = marcoMailbox()
    val requests = Requests()
    val bare = client(requests).also { requests.client = it }
    runBlocking { bare.flush() }
    assertEquals("niente giri per le buste trattenute", emptyList<Long>(), requests.calls.toList())
    assertEquals(before, marcoMailbox())
    host.people = bare
    chat.attach(bare)
    assertEquals("il collegamento sveglia la coda una volta", listOf(0L), requests.calls.toList())
    runBlocking { bare.flush() }
    assertEquals(before + 1, marcoMailbox())
  }

  @Test
  fun `6 a telefono bloccato una sola richiesta a WorkManager, fuori dalla serratura breve`() {
    assertEquals("queued", send(newMid(), "a telefono bloccato").text("state"))
    val requests = Requests()
    val c = client(requests).also { requests.client = it }
    host.people = c
    chat.attach(c)
    requests.calls.clear()
    host.lockedNow = true
    runBlocking { c.flush() }
    // 60 s: il giro dopo per le buste della Chat che aspettano lo sblocco (`RETRY_OFFLINE_MS` di PeopleClient).
    assertEquals(listOf(60_000L), requests.calls.toList())
    assertFalse("WorkManager si chiama fuori dalla serratura breve", requests.insideLock.get())
  }

  // ── 7 · Il file dei permessi che per un momento non si apre ───────────────────────────────────────────────────

  /** Una cassaforte vera per finta: il file non è in chiaro, e uno che non è suo è un errore di cifratura. */
  private class Sealed : ChatGrantsSeal {
    override fun seal(plain: ByteArray): ByteArray = HEAD + plain.map { (it.toInt() xor 0x5A).toByte() }
    override fun open(sealed: ByteArray): ByteArray {
      if (sealed.size < HEAD.size || !sealed.copyOf(HEAD.size).contentEquals(HEAD)) throw GeneralSecurityException("non è un file di questa cassaforte")
      return sealed.copyOfRange(HEAD.size, sealed.size).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }

    private companion object {
      val HEAD = "SIG1".toByteArray()
    }
  }

  /** La stessa cassaforte, che per adesso non apre ([error]): un disco che non risponde, il telefono ancora chiuso. */
  private class NotNow(private val inner: ChatGrantsSeal, private val error: () -> Exception) : ChatGrantsSeal {
    override fun seal(plain: ByteArray): ByteArray = inner.seal(plain)
    override fun open(sealed: ByteArray): ByteArray = throw error()
  }

  @Test
  fun `7 il file dei permessi che per un momento non si apre non si azzera alla scrittura dopo`() {
    val f = File(dir, "permessi-sigillati.json")
    val sealed = Sealed()
    val who = ChatSignIn("acc-x", "ingresso-1")
    PeopleChatGrants(f, seal = sealed).apply {
      give(who, MAIL, 1_000L)
      setPrefs("acc-x", ChatPrefs(receipts = false))
    }
    assertFalse("il file è chiuso", f.readBytes().decodeToString().contains("acc-x"))
    val errors = listOf<() -> Exception>({ IOException("il disco non risponde") }, { PersonLockedException() })
    for (error in errors) {
      val now = PeopleChatGrants(f, seal = NotNow(sealed, error))
      runCatching { now.prefs("acc-x") }
      runCatching { now.setPrefs("acc-y", ChatPrefs(typing = false)) }
      runCatching { now.give(ChatSignIn("acc-y", "ingresso-1"), MAIL, 2_000L) }
      val later = PeopleChatGrants(f, seal = sealed)
      assertEquals("le scelte restano (${error()})", ChatPrefs(receipts = false), later.prefs("acc-x"))
      assertEquals("il sì resta (${error()})", mapOf(MAIL to 1_000L), later.granted("acc-x"))
    }
    // Un file che la cassaforte non riconosce (la chiave persa) vale come nessun sì: si richiede, non si inventa.
    val lost = PeopleChatGrants(f, seal = NotNow(sealed) { GeneralSecurityException("chiave persa") })
    assertEquals(ChatPrefs(), lost.prefs("acc-x"))
    assertTrue(lost.granted("acc-x").isEmpty())
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
    const val NOTES = "dev.pampa.notes"
  }
}
