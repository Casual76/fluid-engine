package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.client.EnvelopePriority
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.126 (M-20) · **Le letture e la ricezione dai miei dispositivi** sul gestore vero (§ 3.2, § 3.4, § 1.6), con le
 * persone vere di `engine-people` sopra il server finto: Ada ha due dispositivi (il telefono, dove gira lo Store, e il
 * tablet), Marco uno. Una prova per regola: `chat.read` con la `letta` all'altra persona e la `letta-mia` ai miei
 * dispositivi, le conferme spente, la forma sbagliata, il punto d'uscita; la `letta` ricevuta, la card di una cosa
 * condivisa, la `copia` e la `letta-mia` dei miei dispositivi, la busta che lo Store non sa aprire, i doppioni.
 */
class PeopleChatReceiveRulesTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-ricezione").toFile()
  private val vault = MemoryPersonVault()
  private val ada = BenchPerson(server, "Ada", deviceCount = 2)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

  /** Il tablet di Ada: un altro mio dispositivo, senza lo Store di questa prova. */
  private val tablet: PeopleClient get() = ada.device(1).client

  /** Lo Store visto dal gestore: l'ora è quella del server delle persone; i nomi delle app sono quelli della tabella. */
  private inner class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    val notices = ArrayList<String>()
    val names = HashMap<String, String>()
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun appName(packageName: String): String? = names[packageName]
    override fun notify(packageName: String, what: String) {
      notices += "$packageName:$what"
    }
    override fun now() = server.now
  }

  private val host = Host()
  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
  private val chat = PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), vault), probe = { m, p -> probe(m, p) })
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

  @Before
  fun setUp() {
    runBlocking {
      ada.client.request(ada.client.lookup(marco.code), "Ciao Marco!")
      marco.client.accept(marco.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
      ada.client.pickup()
      marco.client.pickup()
      ada.client.pickup()
      ada.client.flush()
      tablet.pickup()
    }
    assertNotNull("la rubrica arriva al tablet", tablet.contact(marco.code))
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

  /** `chat.read` coi riferimenti (autore, `mid`) nella conversazione con Marco. */
  private fun read(vararg refs: Pair<String, String>): JsonObject =
    readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") { for ((from, mid) in refs) addJsonObject { put("cid", cid); put("from", from); put("mid", mid) } } })

  private fun readRaw(request: JsonObject): JsonObject = call(ChatWire.READ, withG(request))

  private fun receipts(on: Boolean) {
    assertEquals(on, (call(ChatWire.SETTINGS, withG(buildJsonObject { put("receipts", on) }))["receipts"] as JsonPrimitive).content.toBoolean())
  }

  private fun newMid() = ChatTypes.newMid()

  private fun flush() = runBlocking { ada.client.flush() }

  /**
   * F8.126c · Il cliente collegato al gestore come fa lo Store ([PeopleChatMethods.attach]): senza guardiano le buste
   * della Chat, anche le spunte, non partono.
   */
  private fun attach() = chat.attach(ada.client)

  /** Le `letta` che arrivano a Marco: i `mid` di ognuna. */
  private fun marcoReceipts(): List<List<String>> = runBlocking { marco.client.pickup() }
    .filterIsInstance<PeopleEvent.Message>().map { it.payload }.filter { ChatTypes.typeOf(it) == ChatTypes.LETTA }
    .map { p -> (p["ids"] as JsonArray).map { (it as JsonPrimitive).content } }

  /** Le `letta-mia` che arrivano al tablet. */
  private fun tabletReads(): List<PeopleEvent.MyRead> = runBlocking { tablet.pickup() }.filterIsInstance<PeopleEvent.MyRead>()

  /** Il ritiro del telefono di Ada con lo smistamento vero: ridà le app avvisate. */
  private fun dispatch(events: List<PeopleEvent>? = null): Set<String> = runBlocking {
    PeopleDispatcher(ada.client, notifier, { server.now }, chat.sink(ada.client)).dispatch(events ?: ada.client.pickup())
  }

  /** Una pagina della coda di Mail, confermata. */
  private fun drain(): List<JsonObject> {
    val page = call(ChatWire.PULL, withG(buildJsonObject {}))
    val items = (page["items"] as JsonArray).map { it.jsonObject }
    if (items.isNotEmpty()) call(ChatWire.ACK, withG(buildJsonObject { put("queue", page.text("queue")); put("upTo", items.last().long("seq")) }))
    return items
  }

  private fun outboxEmpty(): Boolean = ada.client.state.outbox.isEmpty()

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun JsonObject.reason(): String? = text("reason")

  /** Una voce della coda di Mail come la tabella del § 1.6: [seq] e [at] da quella vera, i campi della voce dopo. */
  private fun item(of: JsonObject, kind: String, at: Long, fields: Map<String, JsonElement>): JsonObject = buildJsonObject {
    put("seq", of.long("seq"))
    put("kind", kind)
    put("cid", cid)
    put("at", at)
    put("notify", false)
    for ((k, v) in fields) put(k, v)
  }

  // ── chat.read ───────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `chat_read - una letta a Marco per i suoi messaggi e una letta-mia ai miei dispositivi per tutti, senza aspettare la rete`() {
    attach()
    val his1 = newMid()
    val mine = newMid()
    val his2 = newMid()
    val out = read(pid to his1, "me" to mine, pid to his2)
    assertEquals(true, out["ok"].toString().toBoolean())
    assertEquals(g, out.text("g"))
    assertFalse("le buste sono in coda", outboxEmpty())
    assertTrue("nella chiamata nessun tentativo", marcoReceipts().isEmpty())
    flush()
    assertEquals("solo i suoi mid, in una busta", listOf(listOf(his1, his2)), marcoReceipts())
    val mineRead = tabletReads().single()
    assertEquals(marco.mailbox, mineRead.to)
    assertEquals(
      listOf(ChatTypes.ReadRef(marco.mailbox, his1), ChatTypes.ReadRef(ChatTypes.ME, mine), ChatTypes.ReadRef(marco.mailbox, his2)),
      mineRead.refs,
    )

    // Solo messaggi miei: niente a Marco, la letta-mia sì.
    val mine2 = newMid()
    read("me" to mine2)
    flush()
    assertTrue(marcoReceipts().isEmpty())
    assertEquals(listOf(ChatTypes.ReadRef(ChatTypes.ME, mine2)), tabletReads().single().refs)
  }

  @Test
  fun `chat_read con le conferme spente - nessuna letta a Marco, la letta-mia parte sempre`() {
    attach()
    receipts(false)
    val his = newMid()
    read(pid to his)
    flush()
    assertTrue("chi spegne le conferme non le manda", marcoReceipts().isEmpty())
    assertEquals(listOf(ChatTypes.ReadRef(marco.mailbox, his)), tabletReads().single().refs)
    receipts(true)
    // F8.126b · Una lettura già presa non riparte (la chiamata ripetuta non manda doppioni): se ne legge un'altra.
    val his2 = newMid()
    read(pid to his2)
    flush()
    assertEquals(listOf(listOf(his2)), marcoReceipts())
  }

  @Test
  fun `chat_read con Marco bloccato - la conversazione non c'è più e non parte niente`() {
    runBlocking { ada.client.block(marco.mailbox) }
    runBlocking { tablet.pickup() }
    assertEquals("unknown_conversation", read(pid to newMid()).reason())
    assertTrue(outboxEmpty())
    flush()
    assertTrue(marcoReceipts().isEmpty())
    assertTrue(tabletReads().isEmpty())
  }

  @Test
  fun `chat_read rifiuta la forma sbagliata - e non mette niente in coda`() {
    attach()
    val ok = (1..ChatTypes.READ_MAX).map { "me" to newMid() }.toTypedArray()
    assertEquals("cento riferimenti vanno", true, read(*ok)["ok"].toString().toBoolean())
    assertEquals("centouno no", "bad_request", read(*(ok + ("me" to newMid()))).reason())
    assertEquals("un autore che non è nella conversazione", "bad_request", read("qualcun-altro" to newMid()).reason())
    assertEquals("un mid non valido", "bad_request", read(pid to "corto").reason())
    assertEquals(
      "un riferimento di un'altra conversazione",
      "bad_request",
      readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") { addJsonObject { put("cid", "un'altra conversazione"); put("from", pid); put("mid", newMid()) } } }).reason(),
    )
    assertEquals(
      "un campo ignoto nel riferimento",
      "unsupported",
      readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") { addJsonObject { put("from", pid); put("mid", newMid()); put("colore", "rosso") } } }).reason(),
    )
    assertEquals("un campo ignoto nella chiamata", "unsupported", readRaw(buildJsonObject { put("cid", cid); putJsonArray("refs") {}; put("dopo", 1) }).reason())
    assertEquals("refs che non è una lista", "bad_request", readRaw(buildJsonObject { put("cid", cid); put("refs", "tutti") }).reason())
    assertEquals("unknown_conversation", readRaw(buildJsonObject { put("cid", "una conversazione che non c'è"); putJsonArray("refs") {} }).reason())
    // Solo i cento riferimenti buoni sono partiti: una letta-mia, niente a Marco.
    flush()
    assertTrue(outboxEmpty())
    assertTrue(marcoReceipts().isEmpty())
    assertEquals(ChatTypes.READ_MAX, tabletReads().single().refs.size)
  }

  @Test
  fun `chat_read e la revoca prima del punto d'uscita - stale_grant e le buste messe in coda se ne vanno`() {
    probe = { method, p -> if (method == ChatWire.READ && p == PeopleChatPoint.BEFORE_EXIT) chat.revoke(MAIL) }
    val out = read(pid to newMid(), "me" to newMid())
    assertEquals("stale_grant", out.reason())
    probe = { _, _ -> }
    assertTrue(outboxEmpty())
    flush()
    assertTrue(marcoReceipts().isEmpty())
    assertTrue(tabletReads().isEmpty())
  }

  // ── La ricezione ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `una letta ricevuta diventa una receipt coi mid, una volta, e con le conferme spente non entra`() {
    val m1 = newMid()
    val m2 = newMid()
    val at = server.now - 3_000
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.letta(newMid(), at, listOf(m1, m2)), EnvelopePriority.NORMAL) }
    val letta = runBlocking { ada.client.pickup() }.filterIsInstance<PeopleEvent.Message>().single()
    dispatch(listOf(letta))
    assertEquals("già scritta: niente da rifare", ChatSinkResult.MAIL, chat.sink(ada.client).message(letta))
    val got = drain().single()
    assertEquals(item(got, "receipt", at, mapOf("by" to JsonPrimitive(pid), "mids" to JsonArray(listOf(JsonPrimitive(m1), JsonPrimitive(m2))))), got)
    assertTrue("la stessa busta due volte: una voce sola", drain().isEmpty())
    assertTrue(shown.isEmpty())

    receipts(false)
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.letta(newMid(), server.now, listOf(newMid())), EnvelopePriority.NORMAL) }
    dispatch()
    assertTrue("chi spegne le conferme non vede quelle degli altri", drain().isEmpty())
  }

  @Test
  fun `una cosa condivisa entra come card minima in silenzio, col nome dell'app e un rimando opaco, e va anche all'app`() {
    host.names[NOTES] = "Pampa Notes"
    val appId = PampaBase64.encode(PampaCrypto.random(12))
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.condivisione(appId, NOTES, "copy", "Lista della spesa", "{\"righe\":3}")) }
    val apps = dispatch()
    assertEquals("all'app come sempre", setOf(NOTES), apps)
    val got = drain().single()
    val body = got["body"] as JsonObject
    val expected = item(got, "message", server.now, mapOf(
      "mid" to got["mid"]!!,
      "from" to JsonPrimitive(pid),
      "body" to buildJsonObject {
        put("t", "condivisione")
        put("app", NOTES)
        put("label", "Una cosa condivisa da Pampa Notes")
        put("link", body["link"]!!)
      },
    ))
    assertEquals("solo i campi della tabella", expected, got)
    assertTrue("il mid della card è un mid di Mail", ChatTypes.isMid(got.text("mid")!!))
    assertNotEquals("mai l'id dell'app", appId, got.text("mid"))
    assertFalse("mai il titolo o il contenuto", got.toString().contains("Lista della spesa") || got.toString().contains("righe"))
    assertFalse(got.toString().contains(appId))
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)

    // La risposta a una cosa condivisa: una card generica sua (F8.126b, `risposta`), in silenzio, e all'app come sempre.
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.risposta(appId, NOTES, "Presa anche la frutta")) }
    assertEquals(setOf(NOTES), dispatch())
    val reply = drain().single()
    assertEquals("message", reply.text("kind"))
    assertEquals(false, reply["notify"].toString().toBoolean())
    assertEquals(pid, reply.text("from"))
    assertTrue(ChatTypes.isMid(reply.text("mid")!!))
    assertNotEquals(got.text("mid"), reply.text("mid"))
    val replyBody = reply["body"] as JsonObject
    assertEquals(setOf("t", "app", "label", "link"), replyBody.keys)
    assertEquals(listOf("risposta", NOTES, "Una risposta da Pampa Notes"), listOf(replyBody.text("t"), replyBody.text("app"), replyBody.text("label")))
    assertNotEquals(body.text("link"), replyBody.text("link"))
    assertFalse("mai il testo della risposta", reply.toString().contains("frutta"))
  }

  @Test
  fun `una cosa nascosta, o di un'app senza nome, non entra in Chat`() {
    host.names[NOTES] = "Pampa Notes"
    runBlocking { ada.client.edit { it.mutedInApps += "$NOTES|${marco.code}" } }
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.condivisione(PampaBase64.encode(PampaCrypto.random(12)), NOTES, "copy", "nascosta", "{}")) }
    assertTrue("nascosta con «Non mostrare più»", dispatch().isEmpty())
    assertTrue(drain().isEmpty())

    val unnamed = "dev.pampa.senzanome"
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.condivisione(PampaBase64.encode(PampaCrypto.random(12)), unnamed, "copy", "senza nome", "{}")) }
    assertEquals("all'app arriva", setOf(unnamed), dispatch())
    assertTrue("senza il nome dello Store la card non entra", drain().isEmpty())
    assertTrue(host.notices.isEmpty())
  }

  @Test
  fun `una copia di un mio altro dispositivo entra come message da me, in silenzio, una volta`() {
    val m = newMid()
    val at = server.now - 2_000
    runBlocking { tablet.sendMessage(marco.code, ChatTypes.messaggio(m, at, "dal tablet"), copyToMyDevices = true) }
    val copy = runBlocking { ada.client.pickup() }.filterIsInstance<PeopleEvent.MyCopy>().single()
    dispatch(listOf(copy))
    chat.sink(ada.client).mine(copy)
    val got = drain().single()
    assertEquals(
      item(got, "message", at, mapOf("mid" to JsonPrimitive(m), "from" to JsonPrimitive("me"), "body" to buildJsonObject { put("t", "messaggio"); put("text", "dal tablet") })),
      got,
    )
    assertTrue("la copia due volte: una voce sola", drain().isEmpty())
    assertTrue("lo Store non fa notifiche per le copie", shown.isEmpty())
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)
    val atMarco = runBlocking { marco.client.pickup() }.filterIsInstance<PeopleEvent.Message>().filter { ChatTypes.midOf(it.payload) == m }
    assertEquals("a Marco una volta", 1, atMarco.size)
  }

  @Test
  fun `una letta-mia di un mio altro dispositivo diventa read coi riferimenti di Mail`() {
    val his = newMid()
    val mine = newMid()
    val refs = listOf(ChatTypes.ReadRef(marco.mailbox, his), ChatTypes.ReadRef(ChatTypes.ME, mine), ChatTypes.ReadRef(ada.mailbox, newMid()))
    runBlocking {
      tablet.queueToMyDevices(ChatTypes.lettaMia(newMid(), server.now, marco.mailbox, refs))
      tablet.flush()
    }
    val event = runBlocking { ada.client.pickup() }.filterIsInstance<PeopleEvent.MyRead>().single()
    dispatch(listOf(event))
    chat.sink(ada.client).mine(event)
    val got = drain().single()
    val expected = item(got, "read", server.now, mapOf(
      "refs" to buildJsonObject {
        putJsonArray("r") {
          addJsonObject { put("cid", cid); put("from", pid); put("mid", his) }
          addJsonObject { put("cid", cid); put("from", "me"); put("mid", mine) }
          addJsonObject { put("cid", cid); put("from", "me"); put("mid", refs[2].id) }
        }
      }["r"]!!,
    ))
    assertEquals("la mia casella vale come me; niente caselle verso Mail", expected, got)
    assertTrue("una volta", drain().isEmpty())
  }

  @Test
  fun `una busta che lo Store non sa aprire diventa unknown visibile nella conversazione, una con q sparisce`() {
    runBlocking {
      marco.client.sendMessage(ada.code, buildJsonObject { put("t", "nuova-cosa"); put("v", ChatTypes.VERSION); put("id", newMid()); put("at", server.now) })
    }
    dispatch()
    val got = drain().single()
    assertEquals(item(got, "unknown", server.now, mapOf("visible" to JsonPrimitive(true))), got)
    assertTrue("lo Store non fa notifiche per una busta che non sa aprire", shown.isEmpty())

    runBlocking {
      marco.client.sendMessage(ada.code, buildJsonObject { put("t", "nuova-cosa"); put("v", ChatTypes.VERSION); put("id", newMid()); put("at", server.now); put("q", 1) })
    }
    dispatch()
    assertTrue("q: in silenzio", drain().isEmpty())
  }

  @Test
  fun `senza persona di adesso, o con un altro cliente, il ritiro non scrive nella coda di Mail`() {
    val other = chat.sink(tablet)
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.letta(newMid(), server.now, listOf(newMid())), EnvelopePriority.NORMAL) }
    val letta = runBlocking { ada.client.pickup() }.filterIsInstance<PeopleEvent.Message>().single()
    assertEquals(ChatSinkResult.NOT_READY, other.message(letta))
    assertTrue("il gestore scrive solo per il cliente della persona di adesso", drain().isEmpty())
    host.who = null
    assertEquals(ChatSinkResult.NOT_READY, chat.sink(ada.client).message(letta))
    host.who = ChatSignIn("acc-ada", "ingresso-1")
    assertTrue(drain().isEmpty())
  }

  private fun JsonObject.long(k: String): Long = (this[k] as JsonPrimitive).content.toLong()

  private companion object {
    const val MAIL = "dev.pampa.mail"
    const val NOTES = "dev.pampa.notes"
  }
}
