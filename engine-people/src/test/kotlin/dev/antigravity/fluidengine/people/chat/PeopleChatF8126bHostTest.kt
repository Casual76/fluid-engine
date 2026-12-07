package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.126b · **Le prove delle review sullo Store attorno al gestore** (richiesta-b.md, punti 7, 9 e 12): l'uscita che
 * toglie anche i file messi da parte e dimentica `g`, l'avviso `people` per un blocco fatto da un'altra app, la busta
 * per uno Store più nuovo nella coda di Mail, la conversazione con un contatto bloccato, `recordGap` col telefono
 * bloccato e senza il sì. Rosse sulla v1 (`base-m26i`) dove la v1 sbagliava; la classe compila anche contro la v1.
 */
class PeopleChatF8126bHostTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8126b-host").toFile()
  private val vault = MemoryPersonVault()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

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

  private val me: PeopleClient = ada.client
  private val host = Host()
  private val chat = PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), vault))
  private val notifier = object : AppNotifier {
    override fun notifyApp(packageName: String, what: String) = true
    override fun show(notice: StoreNotice) {}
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
    }
    host.who = ChatSignIn("acc-ada", "ingresso-1")
    host.people = me
    // Come lo Store: il gestore si collega al cliente (nella v1 c'erano solo gli esiti). Si cerca per nome.
    val attach = chat.javaClass.methods.firstOrNull { it.name == "attach" && it.parameterTypes.contentEquals(arrayOf(PeopleClient::class.java)) }
    if (attach != null) attach.invoke(chat, me) else me.chatDeliveries = chat.deliveries(me)
    assertTrue(chat.grant(MAIL))
    g = freshG()
    val ids = PeopleChatIds(me)
    val root = me.contact(marco.code)!!.card.root
    cid = ids.directCid(root)
    pid = ids.pid(root)
    runBlocking { me.flush() }
    host.notices.clear()
  }

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun freshG(): String =
    ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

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

  /** `recordGap` della v1 voleva il pacchetto; da F8.126b avvisa da sé chi ha il sì. Si chiama per nome. */
  private fun recordGap(cause: String) {
    val m = chat.javaClass.methods.first { it.name == "recordGap" }
    if (m.parameterCount == 6) m.invoke(chat, MAIL, listOf(cause), emptyList<String>(), null, null, null)
    else m.invoke(chat, listOf(cause), emptyList<String>(), null, null, null)
  }

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  private fun JsonObject.reason(): String? = text("reason")

  @Test
  fun `l'uscita dall'account toglie anche i file dell'archivio messi da parte`() {
    call(ChatWire.SETTINGS, withG(buildJsonObject { putJsonArray("quiet") { add(JsonPrimitive(cid)) } }))
    val f = File(dir, "chat").listFiles()!!.single { it.name.startsWith("chat-") && it.name.endsWith(".bin") }
    val aside = File(f.parentFile, f.name + ".rotto-1764000000000")
    aside.writeBytes(byteArrayOf(1, 2, 3))
    chat.signedOut("acc-ada")
    assertFalse(f.exists())
    assertFalse("il file messo da parte va via con l'account", aside.exists())
  }

  @Test
  fun `dopo l'uscita il g di prima non vale più, anche con lo stesso ingresso`() {
    val old = g
    chat.signedOut("acc-ada")
    assertNotNull("il g di prima è dimenticato", call(ChatWire.CONTACTS, JsonObject(mapOf("g" to JsonPrimitive(old)))).reason())
    assertNotEquals(old, freshG())
  }

  @Test
  fun `un blocco fatto da un'altra app avvisa Mail con people`() {
    runBlocking { me.block(marco.mailbox) }
    assertTrue("${host.notices}", "$MAIL:${AccountProtocol.What.PEOPLE}" in host.notices)
  }

  @Test
  fun `con un contatto bloccato chat_read e chat_send dicono unknown_conversation`() {
    val mm = ChatTypes.newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, "prima del blocco")) }
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me)).dispatch(me.pickup()) }
    runBlocking { me.block(marco.mailbox) }
    val read = call(ChatWire.READ, withG(buildJsonObject {
      put("cid", cid)
      putJsonArray("refs") { addJsonObject { put("cid", cid); put("from", pid); put("mid", mm) } }
    }))
    assertEquals("unknown_conversation", read.reason())
    val sent = call(ChatWire.SEND, withG(buildJsonObject { put("cid", cid); put("mid", ChatTypes.newMid()); putJsonObject("body") { put("text", "ci sei?") } }))
    assertEquals("unknown_conversation", sent.reason())
  }

  @Test
  fun `una busta per uno Store più nuovo entra anche come voce unknown con minStore, in silenzio`() {
    chat.sink(me).mine(PeopleEvent.TooNew(9_999, "5.0.0"))
    val item = drain().single { it.text("kind") == "unknown" }
    assertEquals(listOf("true", "5.0.0", "false"), listOf(item.text("visible"), item.text("minStore"), item.text("notify")))
    assertNull("senza conversazione", item["cid"])
  }

  @Test
  fun `recordGap - a telefono bloccato non scrive, e senza il sì non avvisa nessuno`() {
    host.lockedNow = true
    recordGap("no_key")
    host.lockedNow = false
    assertTrue("a telefono bloccato niente gap", drain().none { it.text("kind") == "gap" })
    chat.revoke(MAIL)
    host.notices.clear()
    recordGap("no_key")
    assertTrue("senza il sì nessun avviso: ${host.notices}", host.notices.isEmpty())
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
