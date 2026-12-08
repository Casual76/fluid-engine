package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PersonKeyRole
import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.PersonVault
import dev.antigravity.fluidengine.people.SEALS_ON
import dev.antigravity.fluidengine.people.SEAL_WORD
import dev.antigravity.fluidengine.people.befriendForSeals
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R36 · rev-r36-a-opus-01 · Le voci `seal` dette a Mail **dopo** un `chat.send` già in coda. Se il file del rito non si
 * scrive (la classe della persona chiusa: [PersonLockedException]) mentre si conferma una voce già messa nella coda di
 * Mail, l'invio resta riuscito: la busta è spedibile e la riga è *in coda*. Prima l'eccezione risaliva fino a
 * `chat.send`, che rispondeva `locked`: un falso esito fallito per un messaggio che partiva lo stesso.
 */
class PeopleChatSealNoticesR36Test {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-sigilli-r36").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1, config = SEALS_ON)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1, config = SEALS_ON)
  private val bea = BenchPerson(server, "Bea", deviceCount = 1, config = SEALS_ON)

  /** La cassaforte del file del rito: si chiude a comando, solo in scrittura (la lettura resta in memoria). */
  private class ClosingVault(private val inner: PersonVault = MemoryPersonVault()) : PersonVault {
    @Volatile var closed = false
    override fun seal(role: PersonKeyRole, plaintext: ByteArray, aad: ByteArray): ByteArray {
      if (closed) throw PersonLockedException("telefono bloccato: il file del rito non si scrive")
      return inner.seal(role, plaintext, aad)
    }
    override fun open(role: PersonKeyRole, sealed: ByteArray, aad: ByteArray): ByteArray = inner.open(role, sealed, aad)
  }

  private inner class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun now() = server.now
  }

  private val host = Host()
  private val sealVault = ClosingVault()
  private val archive = PeopleChatArchive(File(dir, "chat"), MemoryPersonVault())
  private val chat = PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), archive, PeopleChatOptions(seals = true))
  private val seals = PeopleChatSeals(ada.client, File(dir, PeopleChatSeals.FILE_NAME), sealVault, profile = { SealKdf.LIGHT }, clock = { server.now })

  private lateinit var g: String
  private lateinit var toMarco: String
  private lateinit var toBea: String

  @Before
  fun setUp() {
    befriendForSeals(ada, marco)
    befriendForSeals(ada, bea)
    chat.attach(ada.client)
    chat.attachSeals(ada.client, seals)
    host.who = ChatSignIn("acc-ada", "ingresso-1")
    host.people = ada.client
    assertTrue(chat.grant(MAIL))
    g = ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content
    val ids = PeopleChatIds(ada.client)
    toMarco = ids.directCid(ada.client.contact(marco.code)!!.card.root)
    toBea = ids.directCid(ada.client.contact(bea.code)!!.card.root)
  }

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun withG(extra: JsonObject) = JsonObject(extra + ("g" to JsonPrimitive(g)))

  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  @Test
  fun `chat_send gia' in coda resta riuscito se la conferma di una voce seal non si scrive`() {
    // Una voce `seal` in attesa: Bea propone un sigillo ad Ada, e il rito di Ada riceve la proposta senza il gestore.
    val beaSeals = PeopleChatSeals(bea.client, File(dir, "bea-" + PeopleChatSeals.FILE_NAME), MemoryPersonVault(), profile = { SealKdf.LIGHT }, clock = { server.now })
    val toAda = PeopleChatIds(bea.client).directCid(bea.client.contact(ada.code)!!.card.root)
    val begin = runBlocking { beaSeals.handle(ChatWire.SEAL_BEGIN, buildJsonObject { put("cid", toAda); put("word", SEAL_WORD) }) }
    assertEquals(begin.toString(), "true", begin.text("ok"))
    runBlocking { for (e in ada.client.pickup()) seals.receive(e) }
    assertEquals(PeopleChatSeals.PROPOSED, seals.stateOf(toBea))
    // Il telefono si blocca: il file del rito non si scrive più.
    sealVault.closed = true

    val mid = ChatTypes.newMid()
    val reply = call(ChatWire.SEND, withG(buildJsonObject { put("cid", toMarco); put("mid", mid); putJsonObject("body") { put("text", "ciao") } }))

    assertEquals(reply.toString(), "true", reply.text("ok"))
    assertEquals("queued", reply.text("state"))
    assertTrue("la busta è spedibile", mid in ada.client.chatOutbox())

    // Allo sblocco la voce `seal` è nella coda di Mail una volta sola, e lo stesso invio ridà lo stato registrato.
    sealVault.closed = false
    val items = (call(ChatWire.PULL, withG(buildJsonObject {}))["items"] as JsonArray).map { it.jsonObject }
    assertEquals(1, items.count { it.text("kind") == "seal" && it.text("cid") == toBea })
    val again = call(ChatWire.SEND, withG(buildJsonObject { put("cid", toMarco); put("mid", mid); putJsonObject("body") { put("text", "ciao") } }))
    assertEquals("queued", again.text("state"))
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
