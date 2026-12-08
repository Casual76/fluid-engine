package dev.antigravity.fluidengine.account

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R36 · Le richieste di Fluid Weather sul cliente dell'account:
 * - **FW-11** · l'avviso `sync.data` ([AccountProtocol.What.SYNC_DATA]) arriva a chi ascolta gli avvisi, come gli altri;
 * - **FW-12** · `token` e `appKey` dicono di quale account sono ([TokenResult.Ok.accountId], [AppKeyResult.Ok.accountId]):
 *   letto dalla risposta dello Store, `null` quando lo Store non lo dice (uno Store di prima) o lo dice storto. Le firme
 *   JVM di R35 restano tutte: costruttori a due argomenti, `copy`, `componentN`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAccountClientR36Test {

  private fun client(answers: Map<String, JsonObject>) = PampaAccountClient(
    { StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0") },
    { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") {
            add(JsonPrimitive("state"))
            add(JsonPrimitive("token"))
            add(JsonPrimitive("appKey"))
          }
        })
        AccountProtocol.METHOD_STATE -> CallResult.Ok(buildJsonObject { put("signedIn", true); put("accountId", ACCOUNT); put("displayName", "Ada") })
        else -> answers[method]?.let { CallResult.Ok(it) } ?: CallResult.Failed("nessuna risposta")
      }
    },
    elapsed = { 1_000L },
  )

  private fun tokenReply(accountId: JsonPrimitive?) = buildJsonObject {
    put("ok", true)
    put("token", "segreto")
    put("expiresIn", 900)
    accountId?.let { put("accountId", it) }
  }

  private fun keyReply(accountId: JsonPrimitive?) = buildJsonObject {
    put("ok", true)
    put("current", 2)
    putJsonArray("keys") {
      addJsonObject { put("epoch", 1); put("key", PampaBase64.encode(ByteArray(32) { 1 })) }
      addJsonObject { put("epoch", 2); put("key", PampaBase64.encode(ByteArray(32) { 2 })) }
    }
    accountId?.let { put("accountId", it) }
  }

  // ── FW-11 ───────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `FW-11 - l'avviso sync_data arriva a chi ascolta, senza altro`() = runBlocking {
    val c = client(emptyMap())
    val heard = ArrayList<List<String>>()
    c.addChangeListener { heard += it }
    c.onChanged(listOf(AccountProtocol.What.SYNC_DATA))
    assertEquals(listOf(listOf("sync.data")), heard)
  }

  // ── FW-12 · token ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `FW-12 - token col suo account`() = runBlocking {
    val t = client(mapOf(AccountProtocol.METHOD_TOKEN to tokenReply(JsonPrimitive(ACCOUNT)))).token("sync", setOf("sync.data")) as TokenResult.Ok
    assertEquals("segreto", t.token)
    assertEquals(1_000L + 900_000L, t.expiresAtElapsed)
    assertEquals(ACCOUNT, t.accountId)
  }

  @Test
  fun `FW-12 - uno Store di prima non dice l'account - null`() = runBlocking {
    val t = client(mapOf(AccountProtocol.METHOD_TOKEN to tokenReply(null))).token("sync", setOf("sync.data")) as TokenResult.Ok
    assertEquals("segreto", t.token)
    assertNull(t.accountId)
  }

  @Test
  fun `FW-12 - un account storto non e' un account - null`() = runBlocking {
    for (bad in listOf(JsonPrimitive(42), JsonPrimitive(true), JsonPrimitive(""))) {
      val t = client(mapOf(AccountProtocol.METHOD_TOKEN to tokenReply(bad))).token("sync", setOf("sync.data")) as TokenResult.Ok
      assertNull("$bad", t.accountId)
    }
  }

  // ── FW-12 · appKey ──────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `FW-12 - appKey col suo account, e null da uno Store di prima`() = runBlocking {
    val k = client(mapOf(AccountProtocol.METHOD_APP_KEY to keyReply(JsonPrimitive(ACCOUNT)))).appKey(KeyPurpose.APP) as AppKeyResult.Ok
    assertEquals(2, k.current)
    assertArrayEquals(ByteArray(32) { 2 }, k.currentKey)
    assertEquals(ACCOUNT, k.accountId)
    val old = client(mapOf(AccountProtocol.METHOD_APP_KEY to keyReply(null))).appKey(KeyPurpose.APP) as AppKeyResult.Ok
    assertEquals(setOf(1, 2), old.keys.keys)
    assertNull(old.accountId)
    val bad = client(mapOf(AccountProtocol.METHOD_APP_KEY to keyReply(JsonPrimitive(7)))).appKey(KeyPurpose.APP) as AppKeyResult.Ok
    assertNull(bad.accountId)
  }

  // ── FW-12 · le firme e il comportamento di R35 ──────────────────────────────────────────────────────────────────

  @Test
  fun `FW-12 - TokenResult_Ok si comporta come la data class di R35`() {
    val a = TokenResult.Ok("t", 5)
    assertNull(a.accountId)
    assertEquals(TokenResult.Ok("t", 5), a)
    assertEquals(TokenResult.Ok("t", 5).hashCode(), a.hashCode())
    // L'hash di R35 per lo stesso valore senza account: 31 * hash(token) + hash(scadenza).
    assertEquals(31 * "t".hashCode() + 5L.hashCode(), a.hashCode())
    assertNotEquals(TokenResult.Ok("t", 6), a)
    assertNotEquals(TokenResult.Ok("t", 5, ACCOUNT), a)
    assertEquals(TokenResult.Ok("t", 5, ACCOUNT), TokenResult.Ok("t", 5, ACCOUNT))
    // Il token non va nei registri, l'account nemmeno.
    assertEquals("Ok(…, 5)", a.toString())
    assertEquals("Ok(…, 5)", TokenResult.Ok("t", 5, ACCOUNT).toString())
    val (token, expires) = TokenResult.Ok("t", 5, ACCOUNT)
    assertEquals("t" to 5L, token to expires)
    val b = TokenResult.Ok("t", 5, ACCOUNT).copy(expiresAtElapsed = 9)
    assertEquals(TokenResult.Ok("t", 9, ACCOUNT), b)
    assertEquals(TokenResult.Ok("u", 9, null), b.copy(token = "u", accountId = null))
  }

  @Test
  fun `FW-12 - le firme JVM di R35 ci sono ancora`() {
    val ok = TokenResult.Ok::class.java
    val long = java.lang.Long.TYPE
    val old = ok.getConstructor(String::class.java, long).newInstance("t", 5L)
    assertEquals(TokenResult.Ok("t", 5), old)
    assertNull(old.accountId)
    // `copy` a due argomenti tiene l'account, come farebbe una data class.
    val copy2 = ok.getMethod("copy", String::class.java, long).invoke(TokenResult.Ok("t", 5, ACCOUNT), "u", 6L)
    assertEquals(TokenResult.Ok("u", 6, ACCOUNT), copy2)
    val copyDefault = ok.getMethod("copy\$default", ok, String::class.java, long, Integer.TYPE, Any::class.java)
    assertEquals(TokenResult.Ok("t", 7, ACCOUNT), copyDefault.invoke(null, TokenResult.Ok("t", 5, ACCOUNT), "ignorato", 7L, 1, null))
    assertEquals("t", ok.getMethod("component1").invoke(old))
    assertEquals(5L, ok.getMethod("component2").invoke(old))
    assertTrue(ok.getMethod("getToken") != null && ok.getMethod("getExpiresAtElapsed") != null)

    val key = AppKeyResult.Ok::class.java
    val keys = mapOf(1 to ByteArray(32))
    val k = key.getConstructor(Integer.TYPE, Map::class.java).newInstance(1, keys)
    assertEquals(1, k.current)
    assertNull(k.accountId)
    assertEquals("Ok(current=1, epochs=[1])", AppKeyResult.Ok(1, keys, ACCOUNT).toString())
  }

  private companion object {
    const val ACCOUNT = "acc_bancoprova00000000000000"
  }
}
