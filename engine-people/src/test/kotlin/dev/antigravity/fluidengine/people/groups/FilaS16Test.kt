package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.TestResources
import dev.antigravity.fluidengine.people.b64
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleHttp
import dev.antigravity.fluidengine.people.client.PeopleResponse
import dev.antigravity.fluidengine.people.client.PeopleServerException
import dev.antigravity.fluidengine.people.client.QueuePage
import dev.antigravity.fluidengine.people.client.QueueRow
import dev.antigravity.fluidengine.people.obj
import dev.antigravity.fluidengine.people.str
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.toHex
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F8.132 · Il file dei casi condivisi con S16 (`vettori/fila-s16.json`): è quello che esce dal generatore
 * ([FilaS16]), ha lo SHA-256 scritto nel rapporto (lo stesso che controllano le prove di S16.1), e **ogni caso gira
 * uguale sul server finto** attraverso [PeopleApi] (le rotte `createQueue`, `writeAct`, `readQueue`).
 */
class FilaS16Test {

  @Test
  fun `il file dei casi e quello che esce dal generatore`() {
    val generated = FilaS16.text()
    File("build/vettori-generati").mkdirs()
    File("build/vettori-generati/fila-s16.json").writeBytes(generated.toByteArray(Charsets.UTF_8))
    assertEquals(generated, committed())
  }

  @Test
  fun `lo SHA-256 del file e quello del rapporto e di S16`() {
    assertEquals(SHA256, PampaCrypto.sha256(committed().toByteArray(Charsets.UTF_8)).toHex())
  }

  @Test
  fun `gli id e le impronte del file sono i conti del telefono`() {
    val file = TestResources.json(FilaS16.PATH)
    val ids = file.obj("ids")
    val created = ids["crea"]!!.jsonArray.map { it.jsonObject }
    assertTrue(created.size >= 10)
    for (o in created) assertEquals(o.str("f"), GroupQueueIds.created(b64(o.str("n"))))
    val moved = ids["sposta"]!!.jsonArray.map { it.jsonObject }
    assertEquals(2, moved.size)
    for (o in moved) {
      val a = o["a"]!!.jsonArray.map { it.jsonPrimitive.content }
      val pa = o["pa"]?.jsonPrimitive?.content
      assertEquals(o.str("byte"), PampaBase64.encode(GroupQueueIds.moveBytes(b64(o.str("x")), a, pa)))
      assertEquals(o.str("f"), GroupQueueIds.moved(b64(o.str("x")), a, pa))
    }
    val prints = file["impronte"]!!.jsonArray.map { it.jsonObject }
    assertEquals(3, prints.size)
    for (o in prints) {
      fun list(k: String) = o[k]!!.jsonArray.map { it.jsonPrimitive.content }
      val r = o["r"]!!.jsonPrimitive.long
      val full = QueueRow(r, o.str("c"), o.str("tk"), list("pk"), list("out"), null, null).toQueuedAct()
      val hashed = QueueRow(r, o.str("c"), o.str("tk"), null, null, list("pkh"), list("outh")).toQueuedAct()
      assertEquals(o.str("impronta"), PampaBase64.encode(full.print))
      assertEquals(o.str("impronta"), PampaBase64.encode(hashed.print))
    }
  }

  @Test
  fun `ogni caso del file gira uguale sul server finto attraverso PeopleApi`() = runBlocking {
    val file = TestResources.json(FilaS16.PATH)
    val cases = file["casi"]!!.jsonArray.map { it.jsonObject }
    assertEquals(10, cases.size)
    var steps = 0
    val failures = ArrayList<String>()
    for (c in cases) {
      try {
        steps += run(file, c)
      } catch (e: AssertionError) {
        failures += e.message ?: c.str("nome")
      }
    }
    assertTrue(failures.joinToString(" | "), failures.isEmpty())
    assertTrue("passi: $steps", steps > 180)
  }

  private suspend fun run(file: JsonObject, case: JsonObject): Int {
    val server = FakePeopleServer(file["inizio"]!!.jsonPrimitive.long)
    var raw: PeopleResponse? = null
    val apis = HashMap<String, PeopleApi>()
    for (p in file["persone"]!!.jsonArray.map { it.jsonObject }) {
      val device = server.newAccount().devices.first()
      val api = PeopleApi(PeopleHttp { req -> device.http.execute(req).also { raw = it } }, device.auth)
      api.call("PUT", "/v1/people/card", buildJsonObject { put("card", p.str("card")); put("sig", p.str("sig")) })
      apis[p.str("nome")] = api
    }
    val steps = case["passi"]!!.jsonArray.map { it.jsonObject }
    for ((i, step) in steps.withIndex()) {
      val where = "${case.str("nome")}, passo ${i + 1}"
      server.now = step["at"]!!.jsonPrimitive.long
      if (step["allarme"] != null) {
        server.queues.alarm()
        continue
      }
      val api = apis.getValue(step.str("chi"))
      val body = FilaS16.expand(step["corpo"]!!) as JsonObject
      val expected = FilaS16.expand(step["risposta"]!!) as JsonObject
      val status = step["stato"]!!.jsonPrimitive.int
      raw = null
      val failure = try {
        val accepted = { what: Any -> if (status != 200) fail("$where: accettato ($what), atteso $status $expected") }
        when (step.str("rotta")) {
          FilaS16.FILA -> api.createQueue(body).let {
            accepted("f ${it.f}, r ${it.r}")
            assertEquals(where, expected.str("f"), it.f)
            assertEquals(where, expected.long("r"), it.r)
          }
          FilaS16.ATTO -> api.writeAct(body).let {
            accepted("r $it")
            assertEquals(where, expected.long("r"), it)
          }
          FilaS16.LEGGI -> {
            val f = body.str("f")
            val since = body.long("since")
            assertEquals(where, GroupQueueBodies.read(f, since), body)
            checkPage(where, expected, api.readQueue(f, since).also { accepted("${it.acts.size} atti") })
          }
          else -> fail("$where: rotta ${step.str("rotta")}")
        }
        null
      } catch (e: PeopleServerException) {
        e
      }
      val answer = raw ?: error("$where: nessuna risposta")
      assertEquals(where, status, answer.status)
      if (status == 200) {
        assertNull(where, failure)
        assertEquals(where, expected, answer.json)
      } else {
        assertNotNull(where, failure)
        assertEquals(where, expected.str("error"), failure!!.code)
        assertEquals(where, (expected["last"] as? JsonPrimitive)?.long, failure.last)
        for ((k, v) in expected) assertEquals("$where, $k", v, answer.json!![k])
        assertTrue(where, failure.message.isNotBlank())
      }
    }
    return steps.size
  }

  /** La pagina letta da [PeopleApi.readQueue] dice le stesse cose del JSON atteso, e ogni riga si controlla. */
  private fun checkPage(where: String, expected: JsonObject, page: QueuePage) {
    assertEquals(where, expected.long("last"), page.last)
    assertEquals(where, expected["more"]!!.jsonPrimitive.boolean, page.more)
    assertEquals(where, expected["closed"]!!.jsonPrimitive.boolean, page.closed)
    val me = expected.obj("me")
    assertEquals(where, me["admin"]!!.jsonPrimitive.boolean, page.admin)
    assertEquals(where, me["protected"]!!.jsonPrimitive.boolean, page.protectedHere)
    val acts = expected["acts"]!!.jsonArray.map { it.jsonObject }
    assertEquals(where, acts.map { it.long("r") }, page.acts.map { it.r })
    for ((row, want) in page.acts.zip(acts)) {
      fun list(k: String) = (want[k] as? JsonArray)?.map { it.jsonPrimitive.content }
      assertEquals(where, want.str("c"), row.c)
      assertEquals(where, want.str("tk"), row.tk)
      assertEquals(where, list("pk"), row.pk)
      assertEquals(where, list("out"), row.out)
      assertEquals(where, list("pkh"), row.pkHashes)
      assertEquals(where, list("outh"), row.outHashes)
      val act = row.toQueuedAct()
      assertEquals(where, (list("pk") ?: list("pkh"))!!.size, act.pk.size)
    }
  }

  private fun JsonObject.long(k: String): Long = (this[k] as JsonElement).jsonPrimitive.long

  private fun committed(): String = TestResources.text(FilaS16.PATH).replace("\r\n", "\n")

  companion object {
    /** Lo SHA-256 di `vettori/fila-s16.json` (a capo LF): lo stesso nel rapporto del passo 3 e nelle prove di S16.1. */
    const val SHA256 = "f5abb03c2152114c32e4c575c83e6461482a8c1d28a796f2d32d1476fc487c38"
  }
}
