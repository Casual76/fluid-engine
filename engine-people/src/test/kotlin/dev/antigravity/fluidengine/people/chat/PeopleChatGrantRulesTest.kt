package dev.antigravity.fluidengine.people.chat

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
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
import org.junit.Test

/**
 * F8.126 (M-20) · **Le regole del § 1.2** sul gestore vero, una prova per regola: i controlli 4–6 nell'ordine, le due
 * eccezioni (`chat.hello` e `chat.wipe.done`), `g` in ogni chiamata e in ogni risposta, `g` nuovo a ogni cambio, il sì
 * legato ad account e installazione, il punto d'uscita prima e dopo, lo Store ripartito e quello ripartito da zero.
 * (Il controllo 3, la capacità nella tabella, è del provider: `M18ChatProviderTest`.)
 */
class PeopleChatGrantRulesTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-gestore").toFile()
  private val vault = MemoryPersonVault()

  /** Lo Store visto dal gestore: tutto si cambia a mano. */
  private class Host : PeopleChatHost {
    var who: ChatSignIn? = null
    var people: PeopleClient? = null
    var install: Long? = 1_000L
    var lockedOn = false
    var now = 1_796_040_000_000L
    val notices = ArrayList<String>()
    override fun signedIn() = who
    override fun people() = people
    override fun installedAt(packageName: String) = install.takeIf { packageName == MAIL }
    override fun locked() = lockedOn
    override fun notify(packageName: String, what: String) {
      notices += "$packageName:$what"
    }
    override fun now() = now
  }

  private val host = Host()
  private var probe: (String, PeopleChatPoint) -> Unit = { _, _ -> }
  private var chat = newStore()

  private fun newStore() = PeopleChatMethods(
    host, PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), vault), probe = { m, p -> probe(m, p) },
  )

  private val ada = BenchPerson(server, "Ada", deviceCount = 1)

  private fun signIn(account: String = "acc-ada", stamp: String = "ingresso-1", people: PeopleClient? = ada.client) {
    host.who = ChatSignIn(account, stamp)
    host.people = people
  }

  private fun call(method: String, request: JsonObject = buildJsonObject {}): JsonObject = runBlocking { chat.handle(MAIL, method, request) }

  private fun hello(): JsonObject = call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })

  private fun g(): String? = (hello()["grant"] as JsonObject)["g"]?.let { (it as JsonPrimitive).content }

  private fun withG(g: String?, extra: JsonObject = buildJsonObject {}) = JsonObject(extra + (g?.let { mapOf("g" to JsonPrimitive(it)) } ?: emptyMap()))

  private fun JsonObject.reason(): String? = (this["reason"] as? JsonPrimitive)?.content
  private fun JsonObject.ok(): Boolean = (this["ok"] as? JsonPrimitive)?.booleanOrNull == true
  private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.content

  @Test
  fun `controlli 4-6 nell'ordine - locked, signed_out, no_people, not_granted, stale_grant`() {
    host.lockedOn = true
    signIn()
    assertEquals("locked", call(ChatWire.SETTINGS).reason())
    host.lockedOn = false
    host.who = null
    assertEquals("signed_out", call(ChatWire.SETTINGS).reason())
    signIn(people = null)
    assertEquals("no_people", call(ChatWire.SETTINGS).reason())
    signIn()
    assertEquals("not_granted", call(ChatWire.SETTINGS).reason())
    assertTrue(chat.grant(MAIL))
    assertEquals("senza g", "stale_grant", call(ChatWire.SETTINGS).reason())
    assertEquals("con un g inventato", "stale_grant", call(ChatWire.SETTINGS, withG(PampaBase64.encode(ByteArray(16)))).reason())
    val g = g()
    val ok = call(ChatWire.SETTINGS, withG(g))
    assertTrue(ok.ok())
    assertEquals(g, ok.text("g"))
    // Un no detto prima di sapere se g è giusto non lo ripete mai.
    chat.revoke(MAIL)
    assertNull(call(ChatWire.SETTINGS, withG(g)).text("g"))
  }

  @Test
  fun `chat_hello risponde anche senza account e senza sì, e solo col sì dà g e i dati`() {
    val out = hello()
    assertTrue(out.ok())
    assertEquals("false", out.text("signedIn"))
    assertEquals("not_asked", (out["grant"] as JsonObject).text("state"))
    assertNull((out["grant"] as JsonObject)["g"])
    assertNull(out["persona"])
    signIn()
    val asked = hello()
    assertEquals("true", asked.text("signedIn"))
    assertNull(asked["queue"])
    chat.grant(MAIL)
    val granted = hello()
    assertNotNull(granted["persona"])
    assertNotNull(granted["queue"])
    assertNotNull(granted["me"])
    assertNull("chat.hello non ripete g in cima: lo dà dentro grant", granted["g"])
    assertEquals("client_too_old", call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 0); put("max", 0) } }).reason())
  }

  @Test
  fun `chat_wipe_done non chiede g, nemmeno senza account`() {
    assertTrue(call(ChatWire.CHAT_WIPE_DONE, buildJsonObject { put("id", "ordine-1") }).ok())
    assertEquals("bad_request", call(ChatWire.CHAT_WIPE_DONE).reason())
  }

  @Test
  fun `ogni risposta riuscita ripete g, e un no dopo il controllo di g lo ripete`() {
    signIn()
    chat.grant(MAIL)
    val g = g()!!
    val queue = (hello()["queue"] as JsonObject).text("id")!!
    val requests = mapOf(
      ChatWire.SETTINGS to buildJsonObject { put("typing", false) },
      ChatWire.CONTACTS to buildJsonObject {},
      ChatWire.PULL to buildJsonObject { put("max", 10) },
      ChatWire.ACK to buildJsonObject { put("queue", queue); put("upTo", 0) },
      ChatWire.ALERT to buildJsonObject { put("queue", queue); putJsonArray("results") {} },
      ChatWire.ATTACH to buildJsonObject { put("lease", 30) },
      ChatWire.DETACH to buildJsonObject {},
    )
    for ((method, r) in requests) {
      val out = call(method, withG(g, r))
      assertTrue("$method: $out", out.ok())
      assertEquals(method, g, out.text("g"))
    }
    val bad = call(ChatWire.SETTINGS, withG(g, buildJsonObject { put("mailAlerts", "forse") }))
    assertEquals("bad_request", bad.reason())
    assertEquals(g, bad.text("g"))
    val stale = call(ChatWire.ACK, withG(g, buildJsonObject { put("queue", "un'altra"); put("upTo", 1) }))
    assertEquals("stale_queue", stale.reason())
    assertEquals(g, stale.text("g"))
  }

  @Test
  fun `g nuovo a ogni cambio - sì, revoca, rientro, altro account, Mail reinstallata, persona nuova, Store da zero`() {
    signIn()
    chat.grant(MAIL)
    val seen = ArrayList<String>()
    fun take(why: String) {
      val g = requireNotNull(g()) { "nessun g dopo: $why" }
      assertEquals("16 byte a caso: $why", 16, PampaBase64.decode(g).size)
      assertFalse("g già visto: $why", g in seen)
      seen += g
    }
    take("il sì")
    assertEquals("lo stesso g finché niente cambia", seen.last(), g())
    chat.revoke(MAIL)
    assertNull(g())
    chat.grant(MAIL)
    take("il sì ridato")
    signIn(stamp = "ingresso-2")
    take("il rientro con lo stesso account")
    signIn(account = "acc-bruno", stamp = "ingresso-3")
    assertNull("il sì non passa a un altro account", g())
    chat.grant(MAIL)
    take("un altro account")
    host.install = 2_000L
    assertNull(g())
    chat.grant(MAIL)
    take("Mail reinstallata")
    signIn(account = "acc-bruno", stamp = "ingresso-3", people = BenchPerson(server, "Bruno", deviceCount = 1).client)
    take("una persona nuova")
    File(dir, "chat-permessi.json").delete()
    chat = newStore()
    assertNull("Store da zero: il sì va ridato", g())
    chat.grant(MAIL)
    take("lo Store ripartito da zero")
  }

  @Test
  fun `il sì vale per l'account e per l'installazione di Mail, e resta dopo un'uscita`() {
    signIn()
    chat.grant(MAIL)
    assertNotNull(g())
    host.who = null
    assertEquals("signed_out", call(ChatWire.SETTINGS).reason())
    signIn(stamp = "ingresso-2")
    assertEquals("chi rientra ritrova il sì", "granted", (hello()["grant"] as JsonObject).text("state"))
    host.install = 3_000L
    assertEquals("not_asked", (hello()["grant"] as JsonObject).text("state"))
    host.install = 1_000L
    signIn(account = "acc-altro", stamp = "ingresso-3")
    assertEquals("not_asked", (hello()["grant"] as JsonObject).text("state"))
    chat.deny(MAIL)
    assertEquals("denied", (hello()["grant"] as JsonObject).text("state"))
  }

  @Test
  fun `revoca prima del punto d'uscita - stale_grant, niente scritto e niente consegnato`() {
    signIn()
    chat.grant(MAIL)
    val g = g()!!
    chat.recordGap(listOf("no_key"), from = host.now - 1_000, to = host.now)
    probe = { m, p -> if (p == PeopleChatPoint.BEFORE_EXIT && m in setOf(ChatWire.SETTINGS, ChatWire.PULL)) chat.revoke(MAIL) }
    val write = call(ChatWire.SETTINGS, withG(g, buildJsonObject { put("receipts", false) }))
    assertEquals("stale_grant", write.reason())
    assertNull("lo stale_grant del punto d'uscita non ripete il g di prima", write.text("g"))
    chat.grant(MAIL)
    val g2 = g()!!
    assertEquals("stale_grant", call(ChatWire.PULL, withG(g2)).reason())
    probe = { _, _ -> }
    chat.grant(MAIL)
    val g3 = g()!!
    assertEquals("true", call(ChatWire.SETTINGS, withG(g3)).text("receipts"))
    val page = call(ChatWire.PULL, withG(g3))
    val queue = page.text("queue")!!
    assertEquals("la voce non era uscita: arriva adesso", 1, (page["items"] as kotlinx.serialization.json.JsonArray).size)
    val seq = ((page["items"] as kotlinx.serialization.json.JsonArray)[0] as JsonObject).text("seq")!!.toLong()
    assertEquals("0", call(ChatWire.ACK, withG(g3, buildJsonObject { put("queue", queue); put("upTo", seq) })).text("left"))
  }

  @Test
  fun `revoca dopo il punto d'uscita - la risposta vale, la chiamata dopo no`() {
    signIn()
    chat.grant(MAIL)
    val g = g()!!
    probe = { m, p -> if (p == PeopleChatPoint.AFTER_EXIT && m == ChatWire.SETTINGS) chat.revoke(MAIL) }
    val out = call(ChatWire.SETTINGS, withG(g, buildJsonObject { put("typing", false) }))
    assertTrue(out.ok())
    assertEquals(g, out.text("g"))
    probe = { _, _ -> }
    assertEquals("not_granted", call(ChatWire.SETTINGS, withG(g)).reason())
    assertEquals("denied", (hello()["grant"] as JsonObject).text("state"))
    chat.grant(MAIL)
    assertEquals("il lavoro fatto prima della revoca resta", "false", call(ChatWire.SETTINGS, withG(g())).text("typing"))
  }

  @Test
  fun `uno Store ripartito tiene il sì, il g e la coda`() {
    signIn()
    chat.grant(MAIL)
    val g = g()
    val queue = (hello()["queue"] as JsonObject).text("id")
    chat = newStore()
    assertEquals(g, g())
    assertEquals(queue, (hello()["queue"] as JsonObject).text("id"))
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)
  }

  @Test
  fun `«Ricomincia» - persona, g e coda nuovi, la coda nuova vuota, e l'avviso chat solo a chi ha il sì`() {
    signIn()
    chat.grant(MAIL)
    val g = g()
    val before = hello()
    val queue = (before["queue"] as JsonObject).text("id")
    chat.recordGap(listOf("no_key"))
    assertTrue(call(ChatWire.ATTACH, withG(g, buildJsonObject { put("lease", 30) })).ok())
    host.notices.clear()

    // La persona nuova sullo stesso account e nello stesso ingresso: lo Store la dà, poi lo dice al gestore.
    host.people = BenchPerson(server, "Ada di nuovo", deviceCount = 1).client
    chat.personaChanged()
    assertEquals(listOf("$MAIL:${ChatWire.What.CHAT}"), host.notices)
    assertEquals("il g di prima non vale più", "stale_grant", call(ChatWire.PULL, withG(g)).reason())

    val after = hello()
    assertNotEquals("Mail lo vede da persona", before.text("persona"), after.text("persona"))
    val fresh = (after["grant"] as JsonObject).text("g")
    assertNotNull(fresh)
    assertNotEquals(g, fresh)
    assertNotEquals("la coda è un'altra", queue, (after["queue"] as JsonObject).text("id"))
    assertEquals(0, (after["queue"] as JsonObject).text("pending")?.toInt())
    assertTrue("niente della persona di prima", (call(ChatWire.PULL, withG(fresh))["items"] as JsonArray).isEmpty())

    // Senza account non c'è nessuno da avvisare.
    host.notices.clear()
    host.who = null
    chat.personaChanged()
    assertTrue(host.notices.isEmpty())
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
