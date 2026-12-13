package dev.antigravity.fluidengine.account.testing

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.sync.PampaHeaders
import dev.antigravity.fluidengine.account.sync.PampaServerException
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F10.9 · R-09, R-15 · Il server finto e il contratto: i codici d'errore con lo stato e la frase di `errors.json` (la
 * copia nelle risorse di prova, uguale a quella di `engine-auth`), `backup_order` come motivo di `409 conflict`,
 * `op_reused`, `cursorExpired` dopo la pulizia delle lapidi, il tetto in byte sigillati, i limiti al minuto.
 */
class FakePampaServerF109Test {
  private val token = "tok"
  private val claims = FakeServerToken("acc-A", "dev.pampa.archive", setOf("sync.data", "sync.backup"), "telefono")
  private fun server() = FakePampaServer({ if (it == token) claims else null })

  private suspend fun refused(block: suspend () -> Unit): PampaServerException = try {
    block()
    fail("doveva fallire")
    error("mai")
  } catch (e: PampaServerException) {
    e
  }

  private fun change(id: String, base: Long, bytes: Int = 8, deleted: Boolean = false): JsonObject = buildJsonObject {
    putJsonArray("changes") {
      addJsonObject {
        put("recordId", id)
        put("baseVersion", base)
        put("deleted", deleted)
        put("keyVersion", 1)
        if (!deleted) put("ciphertext", PampaBase64.encode(ByteArray(bytes)))
      }
    }
  }

  @Test fun theErrorsAreThoseOfTheContract() {
    val text = javaClass.classLoader!!.getResource("pampa-account/contract/v1/errors.json")!!.readText()
    val contract = Json.parseToJsonElement(text).jsonObject
    for ((code, pair) in FakePampaServer.ERRORS) {
      val entry = contract[code]?.jsonObject ?: error("«$code» non e' in errors.json")
      assertEquals(code, entry["status"]!!.jsonPrimitive.int, pair.first)
      assertEquals(code, entry["message"]!!.jsonPrimitive.content, pair.second)
    }
    assertTrue("backup_order e' un motivo, non un codice", "backup_order" !in contract)
  }

  @Test fun backupOrderIsAConflictWithItsReason() = runBlocking {
    val s = server()
    s.upload("PUT", "/v1/backups/1", ByteArray(10), token, mapOf(PampaHeaders.BACKUP_EPOCH to "1"))
    val e = refused { s.upload("PUT", "/v1/backups/3", ByteArray(10), token, mapOf(PampaHeaders.BACKUP_EPOCH to "1")) }
    assertEquals(409, e.status)
    assertEquals("conflict", e.code)
    assertEquals(FakePampaServer.BACKUP_ORDER, e.reason)
  }

  @Test fun theSameKeyWithAnotherBodyIsOpReused() = runBlocking {
    val s = server()
    val first = s.call("POST", "/v1/sync/preferiti", change("r1", 0), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "k"))
    assertEquals(first, s.call("POST", "/v1/sync/preferiti", change("r1", 0), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "k")))
    assertEquals("op_reused", refused { s.call("POST", "/v1/sync/preferiti", change("r2", 0), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "k")) }.code)
  }

  @Test fun anOldCursorAfterThePurgeIsExpired() = runBlocking {
    val s = server()
    s.call("POST", "/v1/sync/preferiti", change("r1", 0), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "a"))
    s.call("POST", "/v1/sync/preferiti", change("r2", 0), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "b"))
    s.call("POST", "/v1/sync/preferiti", change("r1", 1, deleted = true), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "c"))
    s.now += 91L * 24 * 60 * 60 * 1000
    assertEquals(1, s.purge())
    assertEquals(true, s.call("GET", "/v1/sync/preferiti?since=1&limit=10", null, token, emptyMap())["cursorExpired"]!!.jsonPrimitive.content.toBoolean())
    val rescan = s.call("GET", "/v1/sync/preferiti?since=1&limit=10&rescan=1", null, token, emptyMap())
    assertTrue("cursorExpired" !in rescan)
  }

  @Test fun theQuotaCountsSealedBytesNotBase64() = runBlocking {
    val s = server()
    s.perAppBytes = 100
    // 90 byte sigillati sono 120 caratteri base64: passano.
    s.call("POST", "/v1/sync/preferiti", change("r1", 0, bytes = 90), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "a"))
    assertEquals("quota_exceeded", refused { s.call("POST", "/v1/sync/preferiti", change("r2", 0, bytes = 20), token, mapOf(PampaHeaders.IDEMPOTENCY_KEY to "b")) }.code)
  }

  @Test fun theMinuteLimitIsPerPhone() = runBlocking {
    val s = server()
    repeat(60) { s.call("GET", "/v1/sync/preferiti?since=0&limit=10", null, token, emptyMap()) }
    val e = refused { s.call("GET", "/v1/sync/preferiti?since=0&limit=10", null, token, emptyMap()) }
    assertEquals(429, e.status)
    assertEquals(60L, e.retryAfterSeconds)
    s.now += 60_000
    s.call("GET", "/v1/sync/preferiti?since=0&limit=10", null, token, emptyMap())
    s.offline = true
    try {
      s.call("GET", "/v1/sync/preferiti?since=0&limit=10", null, token, emptyMap())
      fail("offline")
    } catch (_: IOException) {
    }
  }
}
