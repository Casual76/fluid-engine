package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.Pmx1
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.132e · Sol C3, Neon § 3 · **La busta data per persa non chiude Riprova nemmeno a metà strada**: la riconciliazione
 * ha già dato per persa la busta di gruppo tolta dal rollback; Mail fa Riprova e lo svuotamento gira proprio fra la riga
 * scritta *in preparazione* e la busta nuova in coda ([PeopleChatPoint.SEND_PREPARED]). Il vecchio `lost` non chiude il
 * destinatario appena riaperto: il tentativo nuovo arriva a `sent`.
 */
class F8p132eChatTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8132e").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }

  private inner class Host : PeopleChatHost {
    override fun signedIn() = ChatSignIn("acc-ada", "ingresso-1")
    override fun people(): PeopleClient = ada.client
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun now() = server.now
  }

  private lateinit var chat: PeopleChatMethods
  private lateinit var g: String

  @Before
  fun setUp() {
    chat = PeopleChatMethods(Host(), PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), MemoryPersonVault()), PeopleChatOptions(groups = true), probe = { m, p -> probe(m, p) })
    chat.attach(ada.client)
    chat.attachGroups(ada.client, ada.groups)
    assertTrue(chat.grant(MAIL))
    g = ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content
  }

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun drain(): List<JsonObject> {
    val all = ArrayList<JsonObject>()
    while (true) {
      val page = call(ChatWire.PULL, withG(buildJsonObject {}))
      val items = (page["items"] as JsonArray).map { it.jsonObject }
      if (items.isEmpty()) return all
      all += items
      call(ChatWire.ACK, withG(buildJsonObject { put("queue", page.text("queue")); put("upTo", (items.last()["seq"] as JsonPrimitive).content.toLong()) }))
    }
  }

  private fun status(items: List<JsonObject>, mid: String): String? =
    items.lastOrNull { it.text("kind") == ChatWire.Kind.STATUS && it.text("mid") == mid }?.text("state")

  @Test
  fun `busta data per persa, poi Riprova con lo svuotamento fra la riga in preparazione e la busta nuova - arriva a sent`() {
    val group = benchGroup(ada, bruno)
    GroupMara.noWait(ada.groups)
    val cid = PeopleChatIds(ada.client).groupCid(group)
    drain()
    val c = ada.client
    // Il guardiano della Chat ha già detto sì in questo avvio: gli svuotamenti dopo non lo richiamano.
    runBlocking { c.flush() }
    val mid = ChatTypes.newMid()
    val ask = withG(buildJsonObject { put("cid", cid); put("mid", mid); putJsonObject("body") { put("text", "a metà strada") } })
    assertEquals("queued", call(ChatWire.SEND, ask).text("state"))
    assertTrue(c.state.outbox.any { it.mid == mid })

    // La base buttata: la busta in coda non si riapre con nessuna chiave ed esce dalla coda (resta da segnalare).
    val truth = c.state.groups.getValue(group)
    c.holding { st ->
      val i = st.outbox.indexOfFirst { it.mid == mid }
      val item = st.outbox[i]
      val env = item.envelope
      val junk = Pmx1.seal(PampaCrypto.random(32), truth.epoch, ada.mailbox, env.to, group, "{}".toByteArray())
      st.outbox[i] = item.copy(envelope = OutEnvelope(env.to, PampaBase64.encode(junk), token = env.token, invite = env.invite, minStore = env.minStore, priority = env.priority))
    }
    c.putGroupView(truth, replaceKeys = true)
    assertTrue("fuori dalla coda", c.state.outbox.none { it.mid == mid })

    // La riconciliazione la dà per persa.
    runBlocking { c.chatGuard!!.beforeFlush(c) }
    assertEquals("failed", status(drain(), mid))

    // Mail fa Riprova; lo svuotamento gira dopo la riga *in preparazione* e prima che la busta nuova entri in coda.
    var flushed = false
    probe = { m, p ->
      if (m == ChatWire.SEND && p == PeopleChatPoint.SEND_PREPARED && !flushed) {
        flushed = true
        assertTrue("la busta nuova non è ancora in coda", c.state.outbox.none { it.mid == mid })
        runBlocking { ada.groups.flushForWork() }
      }
    }
    assertEquals("queued", call(ChatWire.SEND, ask).text("state"))
    probe = { _, _ -> }
    assertTrue("lo svuotamento è girato a metà di Riprova", flushed)
    assertTrue(c.state.outbox.any { it.mid == mid })

    // Lo svuotamento dopo: la busta nuova parte e il suo esito resta.
    runBlocking { ada.groups.flushForWork() }
    assertEquals("il tentativo di Riprova arriva", "sent", status(drain(), mid))
    val got = runBlocking {
      val out = ArrayList<PeopleEvent.Message>()
      repeat(3) {
        out += bruno.client.pickup().filterIsInstance<PeopleEvent.Message>()
        bruno.groups.sync()
      }
      out
    }
    assertTrue("Bruno lo apre", got.any { ChatTypes.midOf(it.payload) == mid })
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
