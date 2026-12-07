package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PersonaStore
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleAuth
import dev.antigravity.fluidengine.people.client.PeopleHttp
import dev.antigravity.fluidengine.people.client.PeopleRequest
import dev.antigravity.fluidengine.people.client.PeopleResponse
import dev.antigravity.fluidengine.people.client.PeopleServerException
import dev.antigravity.fluidengine.people.client.UrlPeopleHttp
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.str
import dev.antigravity.fluidengine.people.testing.GroupMara
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * F8.132 · Passo 8 · **La prova d'incontro**: il client vero dell'engine ([PeopleApi] su [UrlPeopleHttp], [PeopleClient],
 * [PeopleGroups]) contro il Worker vero di `Pampa-account` con S16 (il Durable Object `Fila` su SQLite), avviato in
 * locale con `wrangler dev --local`. Gira solo se `PAMPA_S16_LOCAL_URL` dice dov'è il Worker (per esempio
 * `http://127.0.0.1:8787`); nella corsa di serie si salta senza toccare la rete. Gli account nascono col Google finto
 * del server (`npm run fake-google`, su `PAMPA_S16_GOOGLE_URL`, di serie `http://127.0.0.1:8790`). Come si prepara è
 * in `rapporto-passo8.md`.
 *
 * - I casi condivisi di `vettori/fila-s16.json`, passo per passo, fino al primo allarme (il tempo del Worker non si
 *   sposta): le caselle di Alessio e Marco del file diventano quelle vere, e gli `f'` degli spostamenti si rifanno.
 * - Un gruppo vero di tre telefoni: creazione, QR, invito a un contatto, messaggio, rinomina, rimozione con l'epoca
 *   nuova (e il messaggio dopo, che chi è tolto non apre), uscita da membro e da amministratore, la fila chiusa.
 */
class PeopleGroupsS16LocalMeetTest {
  @Before
  fun onlyWithLocalWorker() {
    assumeTrue("PAMPA_S16_LOCAL_URL non c'è: la prova d'incontro si salta", URL_ENV != null)
  }

  // --- I casi condivisi di S16 -----------------------------------------------------------------------------------------

  @Test
  fun `i casi di fila-s16 girano uguali sul Worker vero fino al primo allarme`() = runBlocking {
    val (alessio, marco) = phones(2)
    val file = TestResources.json(FilaS16.PATH)
    val names = file["persone"]!!.jsonArray.map { it.jsonObject }
    val mine = mapOf(names[0].str("nome") to alessio, names[1].str("nome") to marco)
    // Le caselle del file diventano quelle vere; gli `f'` degli spostamenti dipendono da `a` e `pa`, e si rifanno.
    val swap = HashMap<String, String>()
    for (p in names) swap[p.str("casella")] = mine.getValue(p.str("nome")).mailbox
    for (o in file["ids"]!!.jsonObject["sposta"]!!.jsonArray.map { it.jsonObject }) {
      val a = o["a"]!!.jsonArray.map { swap[it.jsonPrimitive.content] ?: it.jsonPrimitive.content }
      val pa = o["pa"]?.jsonPrimitive?.content?.let { swap[it] ?: it }
      swap[o.str("f")] = GroupQueueIds.moved(PampaBase64.decode(o.str("x")), a, pa)
    }
    val cases = file["casi"]!!.jsonArray.map { it.jsonObject }
    val failures = ArrayList<String>()
    var steps = 0
    for (c in cases) {
      try {
        steps += replay(c, mine, swap)
      } catch (e: AssertionError) {
        failures += e.message ?: c.str("nome")
      }
    }
    report("casi: ${cases.size}, passi fatti sul Worker: $steps, rate_limited aspettati: $waits, gone senza reason: $goneBare su $gone")
    assertTrue(failures.joinToString(" | "), failures.isEmpty())
    assertTrue("passi: $steps", steps > 150)
  }

  /** Un caso, fino al primo allarme. Rende i passi fatti. */
  private suspend fun replay(case: JsonObject, who: Map<String, Phone>, swap: Map<String, String>): Int {
    var done = 0
    for ((i, step0) in case["passi"]!!.jsonArray.map { it.jsonObject }.withIndex()) {
      if (step0["allarme"] != null) break
      val step = swapped(step0, swap) as JsonObject
      val where = "${case.str("nome")}, passo ${i + 1}"
      val phone = who.getValue(step.str("chi"))
      val body = FilaS16.expand(step["corpo"]!!) as JsonObject
      val expected = FilaS16.expand(step["risposta"]!!) as JsonObject
      val status = step["stato"]!!.jsonPrimitive.int
      var answer: PeopleResponse
      var failure: PeopleServerException?
      while (true) {
        var raw: PeopleResponse? = null
        val api = PeopleApi(PeopleHttp { req -> phone.http.execute(req).also { raw = it } }, phone.session)
        failure = try {
          when (step.str("rotta")) {
            FilaS16.FILA -> api.createQueue(body)
            FilaS16.ATTO -> api.writeAct(body)
            FilaS16.LEGGI -> api.readQueue(body.str("f"), body["since"]!!.jsonPrimitive.long)
            else -> error("$where: rotta ${step.str("rotta")}")
          }
          null
        } catch (e: PeopleServerException) {
          e
        }
        answer = raw ?: error("$where: nessuna risposta")
        // S16 non dice se una fila `gone` è chiusa o cancellata: il motore non deve contarci (rapporto del passo 8).
        if (failure?.code == "gone") {
          gone++
          if (answer.json?.get("reason") == null) goneBare++
        }
        // I casi hanno i passi a 61 secondi: sul Worker l'ora è vera, e il tetto di 10 atti al minuto si aspetta.
        // Un tetto del giorno (fino a mezzanotte) non si aspetta: il passo cade.
        val wait = failure?.takeIf { it.code == "rate_limited" && status != 429 }?.retryAfterSeconds?.takeIf { it <= 70 } ?: break
        waits++
        Thread.sleep((wait + 1) * 1000)
      }
      assertEquals("$where: ${answer.json}", status, answer.status)
      if (status == 200) {
        assertNull(where, failure)
        assertEquals(where, expected, answer.json)
      } else {
        assertNotNull(where, failure)
        assertEquals(where, expected.str("error"), failure!!.code)
        assertEquals(where, (expected["last"] as? JsonPrimitive)?.longOrNull, failure.last)
        for ((k, v) in expected) assertEquals("$where, $k", v, answer.json!![k])
      }
      done++
    }
    return done
  }

  private fun swapped(e: JsonElement, swap: Map<String, String>): JsonElement = when (e) {
    is JsonObject -> JsonObject(e.mapValues { swapped(it.value, swap) })
    is JsonArray -> JsonArray(e.map { swapped(it, swap) })
    is JsonPrimitive -> if (e.isString) swap[e.content]?.let(::JsonPrimitive) ?: e else e
  }

  // --- Un gruppo vero di tre telefoni ----------------------------------------------------------------------------------

  @Test
  fun `un gruppo vero di tre telefoni sul Worker vero`() = runBlocking {
    val (alessio, marco, carla) = phones(3)
    val all = listOf(alessio, marco, carla)

    // Alessio e Carla sono contatti (col codice); Marco entrerà col QR.
    alessio.client.request(alessio.client.lookup(carla.code), "Ciao Carla!")
    val req = carla.client.pickup().filterIsInstance<PeopleEvent.Request>().single()
    carla.client.accept(req.request)
    alessio.client.pickup()
    carla.client.pickup()

    val g = alessio.groups.create("Gita")
    val f0 = alessio.groups.view(g)!!.f!!
    report("gruppo creato: fila ${f0.take(6)}…")

    // Marco col QR, approvato a mano.
    val qr = alessio.groups.qr(g)
    marco.groups.join(qr)
    sync(alessio)
    val asks = alessio.groups.requests(g)
    assertEquals(listOf(marco.mailbox), asks.map { it.mailbox })
    alessio.groups.approve(g, asks.map { it.m })
    sync(marco, alessio)
    assertTrue(g in marco.groups.groups())

    // Carla col suo invito: Alessio la approva da solo.
    alessio.groups.inviteContact(g, carla.code)
    carla.client.pickup()
    carla.groups.receive()
    assertEquals(listOf(g), carla.groups.invitations().map { it.group })
    carla.groups.acceptInvite(g)
    rounds(all)
    val joined = same(g, all)
    assertEquals(3, joined.members.size)
    report("tre telefoni dentro: atto ${joined.r}, epoca ${joined.epoch}")

    // Un messaggio del gruppo arriva a tutti e due.
    alessio.client.groupMessage(g, ChatTypes.messaggio(ChatTypes.newMid(), System.currentTimeMillis(), "Ciao a tutti"))
    assertEquals(listOf("Ciao a tutti"), texts(marco.client.pickup()))
    assertEquals(listOf("Ciao a tutti"), texts(carla.client.pickup()))

    // La rinomina.
    val renamed = alessio.groups.rename(g, "Gita al lago")
    assertEquals(GestureOutcome(GestureOutcome.DONE), alessio.groups.outcome(g, renamed))
    rounds(all)
    assertEquals("Gita al lago", same(g, all).name)

    // Marco tolto: l'epoca cambia, e il messaggio dopo non lo apre.
    val before = same(g, all)
    val removed = alessio.groups.remove(g, marco.mailbox)
    assertEquals(GestureOutcome(GestureOutcome.DONE), alessio.groups.outcome(g, removed))
    rounds(all)
    val after = same(g, listOf(alessio, carla))
    assertTrue("l'epoca cambia: ${before.epoch} → ${after.epoch}", after.epoch > before.epoch)
    assertFalse(after.members.any { it.mailbox == marco.mailbox })
    assertTrue(marco.groups.view(g)!!.removed)
    assertNull("Marco non ha la chiave nuova", marco.groups.keyAt(g, after.epoch))
    alessio.client.groupMessage(g, ChatTypes.messaggio(ChatTypes.newMid(), System.currentTimeMillis(), "Dopo"))
    assertEquals(listOf("Dopo"), texts(carla.client.pickup()))
    assertEquals(emptyList<String>(), texts(marco.client.pickup()))
    report("Marco tolto: epoca ${before.epoch} → ${after.epoch}, il messaggio dopo arriva solo a Carla")

    // Carla esce da membro: Alessio scrive l'atto che la toglie.
    carla.groups.leave(g)
    assertTrue(carla.groups.view(g)!!.removed)
    rounds(listOf(alessio))
    assertEquals(listOf(alessio.mailbox), alessio.groups.view(g)!!.members.map { it.mailbox })

    // Alessio, ultimo, esce da amministratore: l'atto chiude la fila.
    alessio.groups.leave(g)
    rounds(listOf(alessio))
    val page = PeopleApi(alessio.http, alessio.session).readQueue(f0, 0)
    assertTrue("la fila è chiusa", page.closed)
    assertTrue(alessio.groups.view(g)!!.removed)
    report("fila chiusa: ${page.last} atti, tutti letti dal Worker")
  }

  private fun texts(events: List<PeopleEvent>) = events.filterIsInstance<PeopleEvent.Message>().mapNotNull { (it.payload["text"] as? JsonPrimitive)?.content }

  private suspend fun sync(vararg phones: Phone) {
    for (p in phones) {
      p.client.pickup()
      p.groups.sync()
    }
  }

  private suspend fun rounds(phones: List<Phone>) = repeat(3) { sync(*phones.toTypedArray()) }

  /** Lo stesso stato e la stessa chiave per tutti quelli dentro (l'oracolo del § 8). */
  private fun same(g: String, inside: List<Phone>): GroupView {
    val ref = inside.first().groups.view(g)!!
    val key = inside.first().groups.keyAt(g, ref.epoch)
    assertNotNull(key)
    for (p in inside) {
      val v = p.groups.view(g)!!
      assertEquals("stesso elenco per ${p.name}", ref.members.map { it.mailbox }, v.members.map { it.mailbox })
      assertEquals("stesso atto per ${p.name}", ref.r, v.r)
      assertEquals("stesso nome per ${p.name}", ref.name, v.name)
      assertEquals(ref.admins, v.admins)
      assertArrayEquals("la stessa chiave per ${p.name}", key, p.groups.keyAt(g, ref.epoch))
    }
    return ref
  }

  // --- I telefoni e l'ingresso -----------------------------------------------------------------------------------------

  /**
   * L'ingresso dello Store col Google finto del server: `nonce`, l'ID token firmato col nonce, `google/login` con una
   * chiave P-256 nuova (il dispositivo) e `create` la prima volta. Il token d'accesso dura 15 minuti: dopo 10 si rientra
   * (un dispositivo nuovo dello stesso account).
   */
  private class Session(private val http: UrlPeopleHttp, private val name: String) : PeopleAuth {
    private val sub = "1" + (1..20).map { ('0'..'9').random() }.joinToString("")
    private var token: String? = null
    private var at = 0L
    var account: String? = null

    override suspend fun token(): String {
      if (token == null || System.currentTimeMillis() - at > 10 * 60_000L) signIn()
      return token!!
    }

    private suspend fun signIn() {
      val nonce = ok(http.execute(PeopleRequest("POST", "/v1/google/nonce", buildJsonObject {})))
      val idToken = google(nonce.str("nonce"), sub)
      val gen = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
      val key = gen.generateKeyPair().public as ECPublicKey
      val body = buildJsonObject {
        put("nonceId", nonce.str("nonceId"))
        put("idToken", idToken)
        putJsonObject("device") {
          put("name", "Telefono di prova")
          put("osApi", 35)
          put("storeVersion", STORE)
          putJsonObject("deviceKey") {
            put("kty", "EC"); put("crv", "P-256"); put("x", coord(key.w.affineX)); put("y", coord(key.w.affineY))
          }
        }
        putJsonObject("create") { put("displayName", name); put("ageConfirmed", true) }
      }
      val r = ok(http.execute(PeopleRequest("POST", "/v1/google/login", body)))
      token = r.str("accessToken")
      account = r.str("accountId")
      at = System.currentTimeMillis()
    }

    private fun ok(r: PeopleResponse): JsonObject = r.json?.takeIf { r.status == 200 } ?: error("ingresso: ${r.status} ${r.json}")

    private fun coord(v: BigInteger): String {
      val b = v.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }
      return PampaBase64.encode(b)
    }
  }

  /** Un telefono vero: la sua cassaforte, la sua cartella, il client e i gruppi verso il Worker, la scheda pubblicata. */
  private class Phone(val name: String) {
    val http = UrlPeopleHttp(URL_ENV!!, STORE)
    val session = Session(http, name)
    private val vault = MemoryPersonVault()
    private val dir: File = Files.createTempDirectory("s16-$name").toFile()
    private val persona = PersonaStore(dir, vault, clock = { System.currentTimeMillis() })
    val client = PeopleClient(persona, PeopleStateStore(File(dir, "persone.bin"), vault), PeopleApi(http, session), clock = { System.currentTimeMillis() })
    val groups = PeopleGroups(client, GroupArchive(File(dir, "gruppi.bin"), vault), clock = { System.currentTimeMillis() })

    init {
      persona.create(name)
      runBlocking { client.publish() }
      GroupMara.noWait(groups)
    }

    val code: String get() = persona.identity()!!.code
    val mailbox: String get() = persona.identity()!!.mailbox
  }

  private fun phones(n: Int): List<Phone> = listOf("Alessio", "Marco", "Carla").take(n).map(::Phone)

  private fun report(line: String) = println("[incontro S16] $line")

  private var waits = 0
  private var gone = 0
  private var goneBare = 0

  companion object {
    private val URL_ENV: String? = System.getenv("PAMPA_S16_LOCAL_URL")?.takeIf { it.isNotBlank() }
    private val GOOGLE_ENV: String = System.getenv("PAMPA_S16_GOOGLE_URL")?.takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8790"
    private const val STORE = "1.4.0"

    /** L'ID token del Google finto (`scripts/fake-google.mjs` del server), col nonce dato dal Worker. */
    private fun google(nonce: String, sub: String): String {
      val url = URL("$GOOGLE_ENV/token?nonce=${URLEncoder.encode(nonce, "UTF-8")}&sub=$sub")
      val c = url.openConnection() as HttpURLConnection
      try {
        val text = c.inputStream.use { it.readBytes().decodeToString() }
        return (Json.parseToJsonElement(text) as JsonObject).str("idToken")
      } finally {
        c.disconnect()
      }
    }
  }
}
