package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatDeliveryListener
import dev.antigravity.fluidengine.people.ChatDeliveryOutcome
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.ChatSinkResult
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.126 (M-20) · **Le regole del § 3.1** (l'invio) e della ricezione a due (§ 3.2, § 1.6) sul gestore vero, con le
 * persone vere di `engine-people` sopra il server finto, una prova per regola: `chat.send` che non aspetta la rete, i due
 * archivi in ordine, la riconciliazione all'avvio (le tre regole e le buste senza riga), lo stesso `mid`, i tetti e la
 * forma di Mail, `re` e `seal` nella forma della busta, gli esiti scritti prima che le buste escano, mai indietro da un
 * esito finale, il punto d'uscita, i 30 giorni, e la copia ripulita di un messaggio ricevuto.
 *
 * F8.126b · Le buste provvisorie fino al punto d'uscita, il guardiano della coda (la riconciliazione prima del primo
 * svuotamento) e lo Store che cade davvero: il disco torna com'era nel punto del guasto e un cliente nuovo riparte.
 */
class PeopleChatSendRulesTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-invio").toFile()
  private val vault = MemoryPersonVault()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

  /** Lo Store visto dal gestore: l'ora è quella del server delle persone. */
  private inner class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    val notices = ArrayList<String>()
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun notify(packageName: String, what: String) {
      notices += "$packageName:$what"
    }
    override fun now() = server.now
  }

  /** Il cliente delle persone di Ada nello Store di adesso: dopo un crollo ([restart]) è uno nuovo sullo stesso disco. */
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

  /** Uno Store (ri)partito sullo stesso disco: il gestore nuovo si collega al cliente delle persone (esiti e guardiano). */
  private fun newStore(): PeopleChatMethods {
    archive = PeopleChatArchive(File(dir, "chat"), vault)
    return PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), archive, probe = { m, p -> probe(m, p) })
      .also { it.attach(me) }
  }

  /** Lo Store riparte dopo un crollo: un cliente delle persone e un gestore nuovi, sullo stesso disco. */
  private fun restart() {
    me = PeopleClient(ada.first.persona, PeopleStateStore(File(ada.first.dir, "persone.bin"), ada.first.vault), PeopleApi(ada.first.device.http, ada.first.device.auth), clock = { server.now })
    host.people = me
    chat = newStore()
  }

  /** I file di Ada e dello Store (persone, archivio della Chat, permessi), adesso. */
  private fun diskNow(): Map<File, ByteArray> = (ada.first.dir.walk() + dir.walk()).filter { it.isFile }.associateWith { it.readBytes() }

  /**
   * Lo Store **cade** in [point] di `chat.send`: quello che la chiamata fa dopo (le sue pulizie comprese) non arriva al
   * disco, che torna com'era in quel punto; poi lo Store riparte ([restart]).
   */
  private fun crashAt(point: PeopleChatPoint, block: () -> Unit) {
    var disk: Map<File, ByteArray>? = null
    probe = { method, p -> if (method == ChatWire.SEND && p == point) disk = diskNow() }
    block()
    probe = { _, _ -> }
    val saved = checkNotNull(disk) { "la chiamata non è arrivata in $point" }
    for (f in (ada.first.dir.walk() + dir.walk()).filter { it.isFile }.toList()) if (f !in saved) f.delete()
    for ((f, bytes) in saved) f.writeBytes(bytes)
    restart()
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
    host.notices.clear()
  }

  // ── Gli aiuti ───────────────────────────────────────────────────────────────────────────────────────────────────

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun freshG(): String =
    ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun send(mid: String, body: JsonObject, to: String = cid): JsonObject =
    call(ChatWire.SEND, withG(buildJsonObject { put("cid", to); put("mid", mid); put("body", body) }))

  private fun text(t: String) = buildJsonObject { put("text", t) }

  private fun newMid() = ChatTypes.newMid()

  private fun flush() = runBlocking { me.flush() }

  /** I `mid` con buste spedibili. */
  private fun outbox(): Set<String> = me.chatOutbox()

  /** I `mid` con buste provvisorie (lo svuotamento non le vede). */
  private fun staged(): Set<String> = me.state.outbox.filter { it.staged }.mapNotNull { it.mid }.toSet()

  /** I `messaggio` che arrivano a Marco, nell'ordine. */
  private fun marcoGets(): List<JsonObject> = runBlocking { marco.client.pickup() }
    .filterIsInstance<PeopleEvent.Message>().map { it.payload }.filter { ChatTypes.typeOf(it) == ChatTypes.MESSAGGIO }

  /** Il ritiro di Ada con lo smistamento vero, e il gestore come destinazione dei messaggi. */
  private fun dispatch() = runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me)).dispatch(me.pickup()) }

  /** Una pagina della coda di Mail, confermata. */
  private fun drain(): List<JsonObject> {
    val page = call(ChatWire.PULL, withG(buildJsonObject {}))
    val items = (page["items"] as JsonArray).map { it.jsonObject }
    if (items.isNotEmpty()) call(ChatWire.ACK, withG(buildJsonObject { put("queue", page.text("queue")); put("upTo", items.last().long("seq")) }))
    return items
  }

  private fun statuses() = drain().filter { it.text("kind") == "status" }

  private fun row(mid: String): ChatSend? = archive.open(host.who!!, PeopleChatIds(me).persona()).sends[mid]

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun JsonObject.reason(): String? = text("reason")

  // ── L'invio ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `chat_send non aspetta la rete - in coda col mid accanto, il primo tentativo fuori dalla chiamata`() {
    val m = newMid()
    val out = send(m, text("ciao"))
    assertEquals("queued", out.text("state"))
    assertEquals(server.now.toString(), out.text("at"))
    assertEquals(g, out.text("g"))
    assertEquals(setOf(m), outbox())
    assertTrue("nella chiamata nessun tentativo", marcoGets().isEmpty())
    flush()
    val got = marcoGets().single()
    assertEquals(m, got.text("id"))
    assertEquals("ciao", got.text("text"))
    assertTrue(outbox().isEmpty())
  }

  @Test
  fun `i due archivi in ordine - riga in preparazione, poi la busta provvisoria, poi la riga in coda e la busta spedibile`() {
    val m = newMid()
    val seen = ArrayList<String>()
    probe = { method, p -> if (method == ChatWire.SEND) seen += "$p:${row(m)?.stage}:${m in staged()}:${m in outbox()}" }
    assertEquals("queued", send(m, text("in ordine")).text("state"))
    assertEquals(
      listOf("SEND_PREPARED:preparing:false:false", "SEND_OUTBOX:preparing:true:false", "BEFORE_EXIT:preparing:true:false", "AFTER_EXIT:queued:false:true"),
      seen,
    )
  }

  @Test
  fun `riconciliazione - lo Store cade a metà invio, la busta provvisoria e la riga se ne vanno, e lo stesso mid parte una volta`() {
    val first = newMid()
    crashAt(PeopleChatPoint.SEND_PREPARED) { send(first, text("uno")) }
    // Nessuna chiamata di Mail: lo svuotamento diretto fa prima la riconciliazione (il guardiano).
    flush()
    assertNull("senza buste la riga si cancella: il messaggio è ancora di Mail", row(first))
    assertEquals("queued", send(first, text("uno")).text("state"))

    val second = newMid()
    crashAt(PeopleChatPoint.SEND_OUTBOX) { send(second, text("due")) }
    assertEquals("sul disco la busta era provvisoria", setOf(second), staged())
    flush()
    assertTrue("la busta provvisoria non parte e se ne va", staged().isEmpty())
    assertNull("la riga in preparazione con lei", row(second))
    assertEquals("queued", send(second, text("due")).text("state"))
    flush()
    assertEquals("ognuno una volta", listOf(first, second).sorted(), marcoGets().mapNotNull { it.text("id") }.sorted())
  }

  @Test
  fun `in coda senza buste e senza esito finale - failed con lost, poi Riprova sullo stesso mid`() {
    val m = newMid()
    server.offline = true
    send(m, text("perso"))
    me.dropChat(m)
    chat = newStore()
    runBlocking { chat.reconcile() }
    val lost = statuses().single()
    assertEquals(listOf(m, "failed", "lost"), listOf(lost.text("mid"), lost.text("state"), lost.reason()))
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)
    server.offline = false
    assertEquals("Riprova", "queued", send(m, text("perso")).text("state"))
    flush()
    assertEquals("sent", statuses().single().text("state"))
    assertEquals(listOf(m), marcoGets().map { it.text("id") })
  }

  @Test
  fun `una busta col mid che l'archivio non conosce esce dalla coda - il messaggio torna di Mail`() {
    val m = newMid()
    send(m, text("orfano"))
    // Si perde l'archivio della Chat (la coda di Mail cambia nome); lo stato delle persone resta.
    chat.signedOut("acc-ada")
    chat = newStore()
    runBlocking { chat.reconcile() }
    assertTrue(outbox().isEmpty())
    flush()
    assertTrue(marcoGets().isEmpty())
  }

  @Test
  fun `stesso mid - lo stesso contenuto ridà lo stato di adesso, un altro è mid_reused, un campo ignoto è unsupported`() {
    val m = newMid()
    val quoted = newMid()
    val body = buildJsonObject { put("text", "ciao"); putJsonObject("re") { put("mid", quoted); put("from", pid) } }
    val reordered = buildJsonObject { putJsonObject("re") { put("from", pid); put("mid", quoted) }; put("text", "ciao") }
    assertEquals("queued", send(m, body).text("state"))
    assertEquals("l'impronta non dipende dall'ordine dei campi", "queued", send(m, reordered).text("state"))
    flush()
    assertEquals("sent", send(m, body).text("state"))
    val reused = send(m, text("ciao"))
    assertEquals("mid_reused", reused.reason())
    assertEquals(g, reused.text("g"))
    assertEquals(1, marcoGets().size)
    val other = newMid()
    assertEquals("unsupported", send(other, buildJsonObject { put("text", "ciao"); put("colore", "rosso") }).reason())
    assertEquals("unsupported", call(ChatWire.SEND, withG(buildJsonObject { put("cid", cid); put("mid", other); put("body", text("x")); put("dopo", 1) })).reason())
    assertTrue(outbox().isEmpty())
  }

  @Test
  fun `tetti e forma di Mail - too_large, bad_request, unknown_conversation, e niente in coda`() {
    assertEquals("too_large", send(newMid(), text("a".repeat(8_001))).reason())
    assertEquals("oltre 16 KB in UTF-8", "too_large", send(newMid(), text("漢".repeat(6_000))).reason())
    assertEquals("bad_request", send("corto", text("x")).reason())
    assertEquals("senza testo", "bad_request", send(newMid(), buildJsonObject {}).reason())
    assertEquals("citazione senza autore", "bad_request", send(newMid(), buildJsonObject { put("text", "x"); putJsonObject("re") { put("mid", newMid()) } }).reason())
    assertEquals(
      "citazione di chi non è nella conversazione",
      "bad_request",
      send(newMid(), buildJsonObject { put("text", "x"); putJsonObject("re") { put("mid", newMid()); put("from", "qualcun-altro") } }).reason(),
    )
    assertEquals("un sigillo che Mail non conosce", "bad_request", send(newMid(), buildJsonObject { put("text", "x"); putJsonObject("seal") { put("k", "stella") } }).reason())
    assertEquals("unknown_conversation", send(newMid(), text("x"), to = "una conversazione che non c'è").reason())
    assertTrue(outbox().isEmpty())
    assertTrue(archive.open(host.who!!, PeopleChatIds(ada.client).persona()).sends.isEmpty())
  }

  @Test
  fun `re e seal nella forma della busta - la casella dell'autore citato, e solo k`() {
    val mine = newMid()
    val theirs = newMid()
    send(newMid(), buildJsonObject { put("text", "a me"); putJsonObject("re") { put("mid", mine); put("from", "me") }; putJsonObject("seal") { put("k", "rune") } })
    send(newMid(), buildJsonObject { put("text", "a lui"); putJsonObject("re") { put("mid", theirs); put("from", pid) } })
    flush()
    val got = marcoGets()
    assertEquals(buildJsonObject { put("id", mine); put("a", ada.mailbox) }, got[0]["re"])
    assertEquals(buildJsonObject { put("k", "rune") }, got[0]["seal"])
    assertEquals(buildJsonObject { put("id", theirs); put("a", marco.mailbox) }, got[1]["re"])
    assertNull(got[1]["seal"])
  }

  // ── Gli esiti ───────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `gli esiti si scrivono prima che le buste escano - offline, daily_limit con until, recipient_full, expired, Riprova`() {
    val order = ArrayList<String>()
    val real = chat.deliveries(me)
    me.chatDeliveries = ChatDeliveryListener { outcomes ->
      for (o in outcomes) order += "${o.state}:${me.state.outbox.any { it.mid == o.mid }}"
      real.onDeliveries(outcomes)
    }
    // Senza rete: waiting offline, una voce sola anche se si riprova.
    val m = newMid()
    server.offline = true
    send(m, text("senza rete"))
    flush()
    flush()
    val offline = statuses().single()
    assertEquals(listOf("waiting", "offline"), listOf(offline.text("state"), offline.reason()))
    server.offline = false
    flush()
    assertEquals("sent", statuses().single().text("state"))

    // Il tetto del giorno: waiting con until, poi parte una volta.
    val late = newMid()
    val until = server.now + 10 * 3_600_000L
    server.sendLimits[ada.account.id] = until
    send(late, text("tardi"))
    flush()
    val waiting = statuses().single()
    assertEquals(listOf("waiting", "daily_limit", until.toString()), listOf(waiting.text("state"), waiting.reason(), waiting.text("until")))
    server.now = until
    flush()
    assertEquals("sent", statuses().single().text("state"))

    // La casella piena: waiting, a 7 giorni failed expired e la busta esce; Riprova la richiude.
    val full = newMid()
    server.fullMailboxes += marco.mailbox
    send(full, text("piena"))
    flush()
    assertEquals("recipient_full", statuses().single().reason())
    server.now += 7 * ChatBook.DAY
    flush()
    val expired = statuses().single()
    assertEquals(listOf("failed", "expired"), listOf(expired.text("state"), expired.reason()))
    assertFalse(full in outbox())
    server.fullMailboxes -= marco.mailbox
    assertEquals("queued", send(full, text("piena")).text("state"))
    flush()
    assertEquals("sent", statuses().single().text("state"))

    assertEquals(listOf(m, late, full), marcoGets().map { it.text("id") })
    assertEquals("ogni esito arriva con la busta ancora in coda", setOf("WAITING:true", "SENT:true", "FAILED:true"), order.toSet())
  }

  @Test
  fun `mai indietro da un esito finale - sent resta sent, e chi ha lasciato Pampa è failed gone`() {
    val m = newMid()
    send(m, text("ciao"))
    flush()
    assertEquals("sent", statuses().single().text("state"))
    chat.deliveries(me).onDeliveries(listOf(ChatDeliveryOutcome(m, marco.mailbox, ChatDeliveryOutcome.State.WAITING, "offline")))
    assertTrue(statuses().isEmpty())
    assertEquals("sent", send(m, text("ciao")).text("state"))
    server.closeMailbox(marco.mailbox)
    send(newMid(), text("ci sei?"))
    flush()
    val gone = statuses().single()
    assertEquals(listOf("failed", "gone"), listOf(gone.text("state"), gone.reason()))
  }

  @Test
  fun `revoca prima del punto d'uscita - stale_grant, la busta esce dalla coda e la riga se ne va`() {
    val m = newMid()
    probe = { method, p -> if (method == ChatWire.SEND && p == PeopleChatPoint.BEFORE_EXIT) chat.revoke(MAIL) }
    val out = send(m, text("no"))
    assertEquals("stale_grant", out.reason())
    assertNull(out.text("g"))
    probe = { _, _ -> }
    assertTrue(outbox().isEmpty())
    assertTrue("la busta provvisoria se ne va", me.state.outbox.isEmpty())
    assertNull(row(m))
    chat.grant(MAIL)
    g = freshG()
    assertEquals("queued", send(m, text("no")).text("state"))
    flush()
    assertEquals(1, marcoGets().size)
  }

  @Test
  fun `un mid si ricorda fino a 30 giorni dopo l'esito finale`() {
    val m = newMid()
    send(m, text("ciao"))
    flush()
    server.now += 29 * ChatBook.DAY
    assertEquals("mid_reused", send(m, text("altro")).reason())
    server.now += ChatBook.DAY
    assertEquals("oltre i 30 giorni il mid è nuovo", "queued", send(m, text("altro")).text("state"))
  }

  // ── La ricezione ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `un messaggio ritirato entra ripulito nella coda di Mail, una volta, con re tradotto e l'avviso solo a Mail`() {
    val m = newMid()
    val mine = newMid()
    val at = server.now - 5_000
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(m, at, "ciao Ada", ChatTypes.Ref(mine, ada.mailbox), "roccia")) }
    val message = runBlocking { me.pickup() }.filterIsInstance<PeopleEvent.Message>().single()
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me)).dispatch(listOf(message)) }
    assertTrue("la notifica la fa Mail: lo Store non ne fa una sua", shown.isEmpty())
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)
    assertEquals("la stessa busta due volte: una voce sola", ChatSinkResult.MAIL, chat.sink(me).message(message))
    val item = drain().single()
    val expected = buildJsonObject {
      put("seq", item.long("seq"))
      put("kind", "message")
      put("cid", cid)
      put("at", at)
      put("notify", true)
      put("mid", m)
      put("from", pid)
      putJsonObject("body") {
        put("t", "messaggio")
        put("text", "ciao Ada")
        putJsonObject("re") { put("mid", mine); put("from", "me") }
        putJsonObject("seal") { put("k", "roccia") }
      }
    }
    assertEquals("solo i campi della tabella: niente caselle, fili o id di buste", expected, item)
  }

  @Test
  fun `senza il sì la voce aspetta nella coda e la notifica dello Store è generica`() {
    chat.revoke(MAIL)
    host.notices.clear()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(newMid(), server.now, "aspetto")) }
    dispatch()
    assertEquals("né chi scrive né il testo", listOf(PeopleDispatcher.GENERIC), shown)
    assertTrue(host.notices.isEmpty())
    assertEquals(1, chat.queued())
  }

  @Test
  fun `F8126c la notifica generica può venire dalla lingua dello Store`() {
    chat.revoke(MAIL)
    val translated = StoreNotice("You have a new message", "Open Pampa Mail to read it", app = MAIL)
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(newMid(), server.now, "in un'altra lingua")) }
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me), genericNotice = { translated }).dispatch(me.pickup()) }
    assertEquals("quella dello Store, senza chi scrive né il testo", listOf(translated), shown)
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
