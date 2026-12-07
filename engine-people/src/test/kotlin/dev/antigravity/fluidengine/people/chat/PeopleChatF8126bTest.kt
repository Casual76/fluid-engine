package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.AccountChatCapabilities
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatDeliveryListener
import dev.antigravity.fluidengine.people.ChatDeliveryOutcome
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleHttp
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.126b · **Le prove delle review** (richiesta-b.md, punto 14) sul gestore vero, con le persone vere sopra il server
 * finto. Ognuna è rossa sulla v1 di F8.126 (`base-m26i`) e verde dopo: per questo la classe compila anche contro la v1
 * (il collegamento del gestore al cliente si cerca per nome, e le cose nuove si guardano solo da fuori).
 *
 * - la revoca e l'interruzione con uno svuotamento davvero concorrente, sull'invio e sulla lettura;
 * - l'invio e la rubrica che rispondono mentre il ritiro aspetta una rete lenta;
 * - lo Store che cade fra l'esito `sent` e l'uscita della busta, e lo svuotamento diretto senza Mail;
 * - l'archivio che non si salva alla ricezione e all'esito di un invio;
 * - lo smistamento con lo Store bloccato o la persona non pronta, e la notifica di riserva senza testo né mittente;
 * - la lettura ripetuta e il riferimento senza `cid`; il `waiting` che cambia motivo; il `mid` già mandato dopo che il
 *   contatto è stato tolto; le scelte dell'account che restano; `chat.ack` sotto il tetto; la voce fuori misura (B07).
 */
class PeopleChatF8126bTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8126b").toFile()
  private val vault = FlakyVault(MemoryPersonVault())
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

  /** La cassaforte dell'archivio della Chat, che a comando non riesce a chiudere (un disco pieno, un errore di Keystore). */
  private class FlakyVault(private val inner: PersonVault) : PersonVault {
    @Volatile var failing = false
    override fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray {
      if (failing) throw IOException("il disco è pieno")
      return inner.seal(role, plaintext, aad)
    }
    override fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray): ByteArray = inner.open(role, sealed, aad)
  }

  private inner class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    @Volatile var lockedNow = false
    val notices = ArrayList<String>()
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun locked() = lockedNow
    override fun notify(packageName: String, what: String) {
      synchronized(notices) { notices += "$packageName:$what" }
    }
    override fun now() = server.now
  }

  private var me: PeopleClient = ada.client
  private val host = Host()
  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
  private lateinit var archive: PeopleChatArchive
  private var chat = newStore()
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

  private fun newStore(): PeopleChatMethods {
    archive = PeopleChatArchive(File(dir, "chat"), vault)
    return PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), archive, probe = { m, p -> probe(m, p) })
      .also { hook(it, me) }
  }

  /**
   * Lo Store collega il gestore al cliente delle persone: da F8.126b con `attach` (esiti, guardiano della coda, avviso
   * `people`); nella v1 c'erano solo gli esiti. Si cerca per nome, così la classe compila anche contro la v1.
   */
  private fun hook(c: PeopleChatMethods, p: PeopleClient) {
    val attach = c.javaClass.methods.firstOrNull { it.name == "attach" && it.parameterTypes.contentEquals(arrayOf(PeopleClient::class.java)) }
    if (attach != null) attach.invoke(c, p) else p.chatDeliveries = c.deliveries(p)
  }

  /** Lo Store riparte: un cliente delle persone (con la rete [http]) e un gestore nuovi, sullo stesso disco. */
  private fun restart(http: PeopleHttp = ada.first.device.http) {
    me = PeopleClient(ada.first.persona, PeopleStateStore(File(ada.first.dir, "persone.bin"), ada.first.vault), PeopleApi(http, ada.first.device.auth), clock = { server.now })
    host.people = me
    chat = newStore()
  }

  private fun diskNow(): Map<File, ByteArray> = (ada.first.dir.walk() + dir.walk()).filter { it.isFile }.associateWith { it.readBytes() }

  /** Il disco torna com'era in [saved]: quello che lo Store ha scritto dopo non c'è (è caduto). */
  private fun restore(saved: Map<File, ByteArray>) {
    for (f in (ada.first.dir.walk() + dir.walk()).filter { it.isFile }.toList()) if (f !in saved) f.delete()
    for ((f, bytes) in saved) f.writeBytes(bytes)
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
    host.people = ada.client
    assertTrue(chat.grant(MAIL))
    g = freshG()
    val ids = PeopleChatIds(ada.client)
    val root = ada.client.contact(marco.code)!!.card.root
    cid = ids.directCid(root)
    pid = ids.pid(root)
    // Il primo svuotamento di questo avvio (il guardiano della coda gira qui): così una sonda può svuotare da un altro filo.
    flush()
    host.notices.clear()
  }

  // ── Gli aiuti ───────────────────────────────────────────────────────────────────────────────────────────────────

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun freshG(): String =
    ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun send(mid: String, t: String): JsonObject =
    call(ChatWire.SEND, withG(buildJsonObject { put("cid", cid); put("mid", mid); putJsonObject("body") { put("text", t) } }))

  private fun readRaw(request: JsonObject): JsonObject = call(ChatWire.READ, withG(request))

  private fun readOne(mid: String): JsonObject =
    readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") { addJsonObject { put("cid", cid); put("from", pid); put("mid", mid) } } })

  private fun newMid() = ChatTypes.newMid()

  private fun flush() = runBlocking { me.flush() }

  /** Uno svuotamento su un altro filo, fino in fondo (al più 10 s): quello di WorkManager mentre Mail chiama. */
  private fun flushElsewhere() {
    val t = thread { runBlocking { me.flush() } }
    t.join(10_000)
    assertFalse("lo svuotamento concorrente non è finito", t.isAlive)
  }

  /** Quello che arriva a Marco, per tipo. */
  private fun marcoGets(type: String): List<JsonObject> = runBlocking { marco.client.pickup() }
    .filterIsInstance<PeopleEvent.Message>().map { it.payload }.filter { ChatTypes.typeOf(it) == type }

  private fun dispatch(events: List<PeopleEvent>? = null) =
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me)).dispatch(events ?: me.pickup()) }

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

  private fun statuses() = drain().filter { it.text("kind") == "status" }

  private fun messagesWith(items: List<JsonObject>, mid: String) = items.filter { it.text("kind") == "message" && it.text("mid") == mid }

  private fun book() = archive.open(host.who!!, PeopleChatIds(me).persona())

  private fun mailbox() = server.mailboxes[marco.mailbox]!!.envelopes.size

  private fun settings(change: JsonObject = buildJsonObject {}) = call(ChatWire.SETTINGS, withG(change))

  /** La risposta come la manda il provider, con `protocol` e `capabilities` (tutte), contata come Android. */
  private fun wire(reply: JsonObject): Int = ChatWire.replyBytes(
    JsonObject(
      reply + mapOf(
        "protocol" to JsonPrimitive(AccountProtocol.PROTOCOL),
        "capabilities" to JsonArray((AccountProtocol.CAPABILITIES + AccountProtocol.PEOPLE_CAPABILITIES + AccountChatCapabilities.ALL).map(::JsonPrimitive)),
      ),
    ),
  )

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun JsonObject.reason(): String? = text("reason")

  // ── La revoca e l'interruzione con uno svuotamento concorrente ─────────────────────────────────────────────────

  @Test
  fun `revoca durante l'invio con uno svuotamento concorrente - la busta non parte mai`() {
    val m = newMid()
    probe = { method, p ->
      if (method == ChatWire.SEND && p == PeopleChatPoint.SEND_OUTBOX) {
        flushElsewhere()
        chat.revoke(MAIL)
      }
    }
    assertEquals("stale_grant", send(m, "non partire").reason())
    probe = { _, _ -> }
    flush()
    assertTrue("a Marco non arriva niente", marcoGets(ChatTypes.MESSAGGIO).isEmpty())
    assertTrue(me.state.outbox.isEmpty())
  }

  @Test
  fun `revoca durante la lettura con uno svuotamento concorrente - nessuna letta parte`() {
    val mm = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, "leggimi")) }
    dispatch()
    probe = { method, p ->
      if (method == ChatWire.READ && p == PeopleChatPoint.BEFORE_EXIT) {
        flushElsewhere()
        chat.revoke(MAIL)
      }
    }
    assertEquals("stale_grant", readOne(mm).reason())
    probe = { _, _ -> }
    flush()
    assertTrue("a Marco non arriva la letta", marcoGets(ChatTypes.LETTA).isEmpty())
  }

  @Test
  fun `interruzione a metà invio con uno svuotamento concorrente - niente parte e la riga se ne va`() {
    val m = newMid()
    probe = { method, p ->
      if (method == ChatWire.SEND && p == PeopleChatPoint.SEND_OUTBOX) {
        flushElsewhere()
        throw CancellationException("Mail ha chiuso la chiamata")
      }
    }
    runCatching { send(m, "interrotto") }
    probe = { _, _ -> }
    flush()
    assertTrue("a Marco non arriva niente", marcoGets(ChatTypes.MESSAGGIO).isEmpty())
    assertTrue(me.state.outbox.isEmpty())
    assertNull("la riga torna com'era: il messaggio è ancora di Mail", book().sends[m])
    assertEquals("lo stesso mid riparte da capo", "queued", send(m, "interrotto").text("state"))
  }

  // ── La rete lenta ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `invio e rubrica rispondono subito mentre il ritiro aspetta una rete lenta`() {
    val slow = AtomicBoolean(false)
    val entered = CountDownLatch(1)
    val gate = CountDownLatch(1)
    val http = PeopleHttp { request ->
      if (slow.get()) {
        entered.countDown()
        withContext(Dispatchers.IO) { gate.await(60, TimeUnit.SECONDS) }
      }
      server.http.execute(request)
    }
    restart(http)
    g = freshG()
    flush()
    slow.set(true)
    val pickup = thread { runBlocking { me.pickup() } }
    val pool = Executors.newSingleThreadExecutor()
    try {
      assertTrue("il ritiro è fermo sulla rete", entered.await(10, TimeUnit.SECONDS))
      val sent = pool.submit(Callable { send(newMid(), "subito") }).get(5, TimeUnit.SECONDS)
      assertEquals("queued", sent.text("state"))
      val contacts = pool.submit(Callable { call(ChatWire.CONTACTS, withG(buildJsonObject {})) }).get(5, TimeUnit.SECONDS)
      assertNull(contacts.reason())
      assertTrue(contacts.toString().contains(pid))
    } finally {
      slow.set(false)
      gate.countDown()
      pickup.join(10_000)
      pool.shutdownNow()
    }
  }

  // ── Lo Store che cade e l'archivio che non si salva ───────────────────────────────────────────────────────────

  @Test
  fun `caduta fra l'esito sent e l'uscita della busta - lo svuotamento diretto non la rimanda`() {
    val m = newMid()
    val before = mailbox()
    var disk: Map<File, ByteArray>? = null
    val real = chat.deliveries(me)
    me.chatDeliveries = ChatDeliveryListener { outcomes ->
      real.onDeliveries(outcomes)
      if (disk == null && outcomes.any { it.mid == m && it.state == ChatDeliveryOutcome.State.SENT }) disk = diskNow()
    }
    send(m, "una volta")
    flush()
    assertEquals(before + 1, mailbox())
    restore(checkNotNull(disk))
    restart()
    // Nessuna chiamata di Mail: lo svuotamento diretto (WorkManager) dopo il riavvio.
    flush()
    assertEquals("la busta con l'esito già scritto non riparte", before + 1, mailbox())
    assertEquals("sent", send(m, "una volta").text("state"))
  }

  @Test
  fun `l'archivio non si salva alla ricezione - al giro dopo e dopo un riavvio la voce c'è una volta`() {
    val mm = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, "non perdermi")) }
    vault.failing = true
    runCatching { dispatch() }
    vault.failing = false
    // Il giro dopo dello Store (il server è vuoto), poi lo Store riparte e smista ancora.
    dispatch()
    restart()
    dispatch()
    assertEquals(1, messagesWith(drain(), mm).size)
  }

  @Test
  fun `l'archivio non si salva all'esito dell'invio - si riprova, e dopo un riavvio è sent`() {
    val m = newMid()
    send(m, "esito")
    vault.failing = true
    runCatching { flush() }
    vault.failing = false
    flush()
    restart()
    flush()
    assertEquals("sent", send(m, "esito").text("state"))
    assertEquals(listOf(m), marcoGets(ChatTypes.MESSAGGIO).mapNotNull { it.text("id") }.distinct())
  }

  // ── Lo smistamento ──────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `Store bloccato o persona non pronta - la consegna resta da smistare e arriva dopo col server vuoto`() {
    val locked = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(locked, server.now, "a telefono bloccato")) }
    host.lockedNow = true
    dispatch()
    host.lockedNow = false
    dispatch(emptyList())
    assertEquals(1, messagesWith(drain(), locked).size)

    val early = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(early, server.now, "persona non pronta")) }
    host.people = null
    dispatch()
    host.people = me
    dispatch(emptyList())
    assertEquals(1, messagesWith(drain(), early).size)
  }

  @Test
  fun `la notifica di riserva dello Store non ha né testo né mittente - senza il sì e a telefono bloccato`() {
    host.lockedNow = true
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(newMid(), server.now, "segreto di notte")) }
    dispatch()
    host.lockedNow = false
    dispatch(emptyList())
    chat.revoke(MAIL)
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(newMid(), server.now, "segreto senza sì")) }
    dispatch()
    assertTrue("senza il sì lo Store avvisa", shown.isNotEmpty())
    for (n in shown) {
      val all = listOfNotNull(n.title, n.text, n.address).joinToString(" ")
      assertFalse("niente mittente: $all", all.contains("Marco"))
      assertFalse("niente testo: $all", all.contains("segreto"))
    }
  }

  // ── Le letture, gli esiti, lo stesso mid ───────────────────────────────────────────────────────────────────────

  @Test
  fun `lettura ripetuta dopo una risposta persa - nessun doppione, e un riferimento senza cid è bad_request`() {
    val mm = newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, "letto due volte")) }
    dispatch()
    assertNull(readOne(mm).reason())
    assertNull("la stessa chiamata dopo una risposta persa", readOne(mm).reason())
    flush()
    assertEquals(1, marcoGets(ChatTypes.LETTA).size)
    assertEquals(
      "bad_request",
      readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") { addJsonObject { put("from", pid); put("mid", newMid()) } } }).reason(),
    )
  }

  @Test
  fun `waiting offline e poi daily_limit con until - si dicono tutti e due`() {
    val m = newMid()
    server.offline = true
    send(m, "aspetta")
    flush()
    val offline = statuses().single()
    assertEquals(listOf("waiting", "offline"), listOf(offline.text("state"), offline.reason()))
    server.offline = false
    val until = server.now + 10 * 3_600_000L
    server.sendLimits[ada.account.id] = until
    flush()
    val limit = statuses().single()
    assertEquals(listOf("waiting", "daily_limit", until.toString()), listOf(limit.text("state"), limit.reason(), limit.text("until")))
    server.now = until
    flush()
    assertEquals("sent", statuses().single().text("state"))
  }

  @Test
  fun `un mid già mandato risponde col suo stato anche dopo che il contatto è stato tolto`() {
    val m = newMid()
    send(m, "prima di togliere")
    flush()
    runBlocking { me.remove(marco.code) }
    assertEquals("sent", send(m, "prima di togliere").text("state"))
    assertEquals("un mid nuovo invece no", "unknown_conversation", send(newMid(), "dopo").reason())
  }

  // ── Le scelte dell'account ──────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `conferme di lettura spente restano dopo un nuovo ingresso e dopo Ricomincia, quiet riparte`() {
    settings(buildJsonObject {
      put("receipts", false)
      put("typing", false)
      put("presence", false)
      put("mailAlerts", "off")
      putJsonArray("quiet") { add(JsonPrimitive(cid)) }
    })
    fun assertKept(s: JsonObject, why: String) {
      assertEquals(why, listOf("false", "false", "false", "off"), listOf(s.text("receipts"), s.text("typing"), s.text("presence"), s.text("mailAlerts")))
    }
    // Uscita e nuovo ingresso nello stesso account.
    chat.signedOut("acc-ada")
    host.who = ChatSignIn("acc-ada", "ingresso-2")
    chat.grant(MAIL)
    g = freshG()
    assertKept(settings(), "dopo un nuovo ingresso")
    // «Ricomincia»: una persona nuova sullo stesso account.
    val again = BenchPerson(server, "Ada", deviceCount = 1)
    me = again.client
    host.people = again.client
    hook(chat, again.client)
    chat.personaChanged()
    chat.grant(MAIL)
    g = freshG()
    val s = settings()
    assertKept(s, "dopo Ricomincia")
    assertEquals("quiet è della coda: riparte", JsonArray(emptyList()), s["quiet"])
  }

  // ── I tetti ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `chat_ack con migliaia di voci da annunciare resta sotto i 256 KB col provider`() {
    val b = book()
    repeat(6_000) {
      b.enqueue(ChatWire.Kind.MESSAGE, cid, true, buildJsonObject {
        put("mid", newMid())
        put("from", pid)
        putJsonObject("body") { put("t", "messaggio"); put("text", "ciao") }
      }, null, server.now, PeopleChatLimits())
    }
    b.markDelivered(b.items.toList())
    archive.save(b)
    val reply = call(ChatWire.ACK, withG(buildJsonObject { put("queue", b.queueId); put("upTo", b.items.last().seq) }))
    assertNull("la risposta c'è: ${reply.reason()}", reply.reason())
    assertTrue("sotto il tetto anche con protocol e capabilities: ${wire(reply)}", wire(reply) <= ChatWire.REPLY_LIMIT_BYTES)
    assertTrue((reply["alerts"] as JsonArray).isNotEmpty())
    assertEquals("0", reply.text("left"))
  }

  @Test
  fun `B07 diretta - una voce fuori misura entra come gap oversize e il suo seq non si riusa`() {
    val b = book()
    fun message(t: String) = buildJsonObject {
      put("mid", newMid())
      put("from", pid)
      putJsonObject("body") { put("t", "messaggio"); put("text", t) }
    }
    val first = b.nextSeq
    b.enqueue(ChatWire.Kind.MESSAGE, cid, true, message("ü".repeat(70_000)), null, server.now, PeopleChatLimits())
    b.enqueue(ChatWire.Kind.MESSAGE, cid, true, message("dopo"), null, server.now, PeopleChatLimits())
    val gap = b.items.single { it.kind == ChatWire.Kind.GAP }.json
    assertEquals(JsonArray(listOf(JsonPrimitive("oversize"))), gap["causes"])
    assertEquals(1L, gap.long("lost"))
    assertEquals(first, gap.long("fromSeq"))
    assertEquals(first, gap.long("toSeq"))
    val after = b.items.single { it.kind == ChatWire.Kind.MESSAGE }
    assertTrue("il seq della voce fuori misura non si riusa", after.seq > first)
    assertFalse("la voce fuori misura non suona", b.rings.containsKey(first))
    assertTrue(b.items.none { it.seq == first })
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
