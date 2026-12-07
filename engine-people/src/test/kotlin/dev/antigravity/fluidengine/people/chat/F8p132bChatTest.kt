package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.132b · Sol B5, Neon M2, Neon M6 · **I metodi `chat.group.*` sul gestore vero**: l'`op` di Mail si salva prima di
 * ogni effetto del motore (lo stesso `op` ripetuto dopo un errore a metà ritrova lo stesso gruppo), i gesti entrano fermi
 * dentro il punto d'uscita (un giro del motore in mezzo non li fa partire) e il gruppo con me solo dà subito `sent`.
 */
class F8p132bChatTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8132b").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)

  private inner class Host : PeopleChatHost {
    override fun signedIn() = ChatSignIn("acc-ada", "ingresso-1")
    override fun people(): PeopleClient = ada.client
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun now() = server.now
  }

  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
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

  private fun create(op: String, name: String) = call(ChatWire.GROUP_CREATE, withG(buildJsonObject { put("op", op); put("name", name) }))

  /** La sonda che fa cadere la chiamata [method] al suo [n]-esimo punto d'uscita (un errore del disco, una chiusura). */
  private fun failAt(method: String, n: Int) {
    var seen = 0
    probe = { m, p ->
      if (m == method && p == PeopleChatPoint.BEFORE_EXIT && ++seen == n) throw IOException("il disco è pieno")
    }
  }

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

  @Test
  fun `create che cade dopo la nascita del gruppo - lo stesso op ritrova lo stesso gruppo`() {
    val op = ChatTypes.newMid()
    failAt(ChatWire.GROUP_CREATE, 2)
    assertEquals("unavailable", create(op, "Gita").text("reason"))
    probe = { _, _ -> }
    val cid = create(op, "Gita").text("cid")
    assertNotNull(cid)
    assertEquals("un gruppo solo", 1, ada.groups.groups().size)
    assertEquals(cid, PeopleChatIds(ada.client).groupCid(ada.groups.groups().single()))
    assertEquals("e lo stesso op dà ancora lo stesso cid", cid, create(op, "Gita").text("cid"))
    assertEquals(1, ada.groups.groups().size)
  }

  @Test
  fun `create che cade prima di salvare l'op - nessun gruppo, poi lo stesso op ne fa uno`() {
    val op = ChatTypes.newMid()
    failAt(ChatWire.GROUP_CREATE, 1)
    assertEquals("unavailable", create(op, "Gita").text("reason"))
    assertEquals(emptyList<String>(), ada.groups.known())
    probe = { _, _ -> }
    val cid = create(op, "Gita").text("cid")
    assertEquals(1, ada.groups.groups().size)
    assertEquals(cid, PeopleChatIds(ada.client).groupCid(ada.groups.groups().single()))
  }

  @Test
  fun `rinomina che cade al punto d'uscita con un giro del motore in mezzo - niente parte`() {
    val cid = create(ChatTypes.newMid(), "Gita").text("cid")!!
    val group = ada.groups.groups().single()
    val f = ada.groups.view(group)!!.f!!
    val last = server.queues.queues.getValue(f).last
    val op = ChatTypes.newMid()
    // Al punto d'uscita gira il motore (un altro filo, come il lavoro in sottofondo), poi la chiamata cade.
    var engine: Thread? = null
    probe = { m, p ->
      if (m == ChatWire.GROUP_RENAME && p == PeopleChatPoint.BEFORE_EXIT && engine == null) {
        engine = thread(isDaemon = true) { runBlocking { ada.groups.run() } }.also { it.join(2_000) }
        throw IOException("il disco è pieno")
      }
    }
    val r = call(ChatWire.GROUP_RENAME, withG(buildJsonObject { put("cid", cid); put("op", op); put("name", "Altro") }))
    assertEquals("unavailable", r.text("reason"))
    probe = { _, _ -> }
    engine!!.join(10_000)
    runBlocking { ada.groups.run() }
    assertEquals("nessun atto sulla fila", last, server.queues.queues.getValue(f).last)
    assertEquals("Gita", ada.groups.view(group)!!.name)
    assertEquals(0, ada.groups.view(group)!!.pending)
    // Mail ripete lo stesso op: ora parte.
    val again = call(ChatWire.GROUP_RENAME, withG(buildJsonObject { put("cid", cid); put("op", op); put("name", "Altro") }))
    assertNull(again.text("reason"))
    runBlocking { ada.groups.run() }
    assertEquals("Altro", ada.groups.view(group)!!.name)
  }

  @Test
  fun `gruppo con me solo - il messaggio è subito sent`() {
    val cid = create(ChatTypes.newMid(), "Solo io").text("cid")!!
    drain()
    val mid = ChatTypes.newMid()
    val r = call(ChatWire.SEND, withG(buildJsonObject { put("cid", cid); put("mid", mid); putJsonObject("body") { put("text", "promemoria") } }))
    assertEquals("queued", r.text("state"))
    val status = drain().single { it.text("kind") == ChatWire.Kind.STATUS && it.text("mid") == mid }
    assertEquals("sent", status.text("state"))
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
