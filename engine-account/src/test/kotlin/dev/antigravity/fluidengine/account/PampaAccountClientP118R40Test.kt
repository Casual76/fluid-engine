package dev.antigravity.fluidengine.account

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R40 · P-118 (Pampa Sounds 20/12): un'app aggiornata da prima di R37 può avere un'uscita da remoto rimasta a metà
 * solo dentro la copia vecchia `state` (`CACHE_STATE`), senza la chiave `exitPendingAt` nata in R37.
 * Prima di questa correzione, `refreshStore()` sovrascriveva `CACHE_STATE` con la risposta attuale dello Store prima
 * che `unfinishedExit()` leggesse la copia vecchia, così `syncRemoteWipe()` rispondeva `Confirmed` senza chiamare
 * `onWiped`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAccountClientP118R40Test {

  private val store = StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0")
  private val signedIn = buildJsonObject {
    put("signedIn", true)
    put("accountId", "acc-2")
    put("displayName", "Mario Rossi")
  }
  private val exitedLater = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_900_000)
  }

  private class MemoryCache : AccountCache {
    val map = HashMap<String, String>()
    override suspend fun read(key: String) = map[key]
    override suspend fun write(key: String, value: String?) {
      if (value == null) map.remove(key) else map[key] = value
    }
  }

  private fun withState(vararg capabilities: String) = CallResult.Ok(buildJsonObject {
    putJsonArray("capabilities") { capabilities.forEach { add(JsonPrimitive(it)) } }
  })

  private fun client(
    locate: () -> StoreHost? = { store },
    cache: AccountCache? = null,
    negotiate: () -> CallResult = { withState("state") },
    state: () -> CallResult = { CallResult.Ok(signedIn) },
  ) = PampaAccountClient(
    locate,
    { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> negotiate()
        AccountProtocol.METHOD_STATE -> state()
        else -> CallResult.Failed("nessuna risposta")
      }
    },
    cache,
    elapsed = { 0L },
  )

  @Test
  fun `1 - uscita rimasta a meta' prima di R37 e poi un altro account dentro - Confirmed e onWiped chiamato una volta`() = runBlocking {
    val cache = MemoryCache().apply {
      // Copia scritta prima di R37: nessuna chiave `exitPendingAt` e nessuna pulizia registrata.
      map["state"] = """{"signedIn":false,"remoteExitAt":1764000000000}"""
    }
    val account = client(cache = cache, state = { CallResult.Ok(signedIn) })
    var runs = 0
    account.onWiped { runs++ }

    val result = account.syncRemoteWipe()
    assertTrue("era $result", result is RemoteWipeSyncResult.Confirmed && result.state is AccountState.SignedIn)
    assertEquals("onWiped deve essere chiamato una volta per l'uscita pre-R37", 1, runs)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])

    // Un secondo giro non rifà la pulizia.
    val second = account.syncRemoteWipe()
    assertTrue("era $second", second is RemoteWipeSyncResult.Confirmed && second.state is AccountState.SignedIn)
    assertEquals(1, runs)
  }

  @Test
  fun `2 - uscita vecchia gia' finita con wipedHandledAt uguale - gestore mai chiamato`() = runBlocking {
    val cache = MemoryCache().apply {
      map["state"] = """{"signedIn":false,"remoteExitAt":1764000000000}"""
      map["wipedHandledAt"] = "1764000000000"
    }
    val account = client(cache = cache, state = { CallResult.Ok(signedIn) })
    var runs = 0
    account.onWiped { runs++ }

    val result = account.syncRemoteWipe()
    assertTrue("era $result", result is RemoteWipeSyncResult.Confirmed && result.state is AccountState.SignedIn)
    assertEquals("nessuna doppia pulizia se wipedHandledAt e' uguale", 0, runs)
  }

  @Test
  fun `3 - uscita nella copia piu' vecchia di quella dello Store - vince la piu' nuova e si pulisce una volta sola`() = runBlocking {
    val cache = MemoryCache().apply {
      map["state"] = """{"signedIn":false,"remoteExitAt":1764000000000}"""
    }
    val account = client(cache = cache, state = { CallResult.Ok(exitedLater) })
    var runs = 0
    account.onWiped { runs++ }

    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("una sola pulizia con l'uscita piu' nuova", 1, runs)
    assertEquals("1764000900000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])
  }

  @Test
  fun `4 - copia illeggibile JSON rotto - refreshStore non cade`() = runBlocking {
    val cache = MemoryCache().apply {
      map["state"] = "{ non e' json valido"
    }
    val account = client(cache = cache, state = { CallResult.Ok(signedIn) })
    var runs = 0
    account.onWiped { runs++ }

    val result = account.syncRemoteWipe()
    assertTrue("era $result", result is RemoteWipeSyncResult.Confirmed && result.state is AccountState.SignedIn)
    assertEquals(0, runs)
    assertNotNull(AccountProtocol.parse(cache.map["state"]))
  }

  @Test
  fun `5 - cache che lancia in lettura - refreshStore non cade`() = runBlocking {
    val written = HashMap<String, String>()
    val failingReadCache = object : AccountCache {
      override suspend fun read(key: String): String? = throw IOException("errore lettura cache: $key")
      override suspend fun write(key: String, value: String?) {
        if (value == null) written.remove(key) else written[key] = value
      }
    }
    val account = client(cache = failingReadCache, state = { CallResult.Ok(signedIn) })
    var runs = 0
    account.onWiped { runs++ }

    val result = account.syncRemoteWipe()
    assertTrue("era $result", result is RemoteWipeSyncResult.Confirmed && result.state is AccountState.SignedIn)
    assertEquals(0, runs)
    assertNotNull("lo stato nuovo viene comunque salvato", AccountProtocol.parse(written["state"]))
  }

  @Test
  fun `6 - gestore onWiped che lancia al primo tentativo - secondo tentativo dopo riavvio riesce`() = runBlocking {
    val cache = MemoryCache().apply {
      map["state"] = """{"signedIn":false,"remoteExitAt":1764000000000}"""
    }

    // Primo processo: lo Store risponde gia' signedIn, ma onWiped lancia sul recupero dell'uscita pre-R37.
    val before = client(cache = cache, state = { CallResult.Ok(signedIn) })
    var firstRuns = 0
    before.onWiped {
      firstRuns++
      throw IOException("pulizia fallita al primo tentativo")
    }
    assertEquals(RemoteWipeSyncResult.PendingWipe, before.syncRemoteWipe())
    assertEquals(1, firstRuns)
    assertEquals("l'uscita pre-R37 resta salvata in exitPendingAt", "1764000000000", cache.map["exitPendingAt"])
    assertEquals(null, cache.map["wipedHandledAt"])

    // Secondo processo (dopo riavvio): `state` e' ormai signedIn, ma `exitPendingAt` porta a termine la pulizia.
    val after = client(cache = cache, state = { CallResult.Ok(signedIn) })
    var secondRuns = 0
    after.onWiped { secondRuns++ }
    val done = after.syncRemoteWipe()
    assertTrue("era $done", done is RemoteWipeSyncResult.Confirmed && done.state is AccountState.SignedIn)
    assertEquals(1, secondRuns)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])
  }

  @Test
  fun `7 - cache che lancia in scrittura su state o appearance - refreshStore e syncRemoteWipe non cadono`() = runBlocking {
    val appearanceReply = buildJsonObject {
      put("version", 1L)
      put("followGlobal", true)
    }
    val failingWriteCache = object : AccountCache {
      override suspend fun read(key: String): String? = null
      override suspend fun write(key: String, value: String?) {
        throw IOException("errore scrittura cache: $key")
      }
    }
    val account = PampaAccountClient(
      locate = { store },
      transport = { _, method, _ ->
        when (method) {
          AccountProtocol.METHOD_NEGOTIATE -> withState("state", "appearance")
          AccountProtocol.METHOD_APPEARANCE -> CallResult.Ok(appearanceReply)
          AccountProtocol.METHOD_STATE -> CallResult.Ok(signedIn)
          else -> CallResult.Failed("nessuna risposta")
        }
      },
      cache = failingWriteCache,
      elapsed = { 0L },
    )
    val result = account.syncRemoteWipe()
    assertTrue("era $result", result is RemoteWipeSyncResult.Confirmed && result.state is AccountState.SignedIn)
    assertTrue(account.state.value is AccountState.SignedIn)
  }

  @Test
  fun `8 - uscita pre-R37 gia' gestita con wipedHandledAt uguale - non lascia exitPendingAt ne' rilegge wipedHandledAt dopo`() = runBlocking {
    var wipedReads = 0
    val map = HashMap<String, String>().apply {
      put("state", """{"signedIn":false,"remoteExitAt":1764000000000}""")
      put("wipedHandledAt", "1764000000000")
    }
    val countingCache = object : AccountCache {
      override suspend fun read(key: String): String? {
        if (key == "wipedHandledAt") wipedReads++
        return map[key]
      }
      override suspend fun write(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
      }
    }

    val account = client(cache = countingCache, state = { CallResult.Ok(signedIn) })
    var runs = 0
    account.onWiped { runs++ }

    val first = account.syncRemoteWipe()
    assertTrue("era $first", first is RemoteWipeSyncResult.Confirmed && first.state is AccountState.SignedIn)
    assertEquals(0, runs)
    assertEquals("non deve persistere exitPendingAt se wipedHandledAt copre già l'uscita", null, map["exitPendingAt"])

    // Al giro successivo (nuova istanza o stessa istanza), nessuna rilettura inutile di `wipedHandledAt`.
    wipedReads = 0
    val second = account.syncRemoteWipe()
    assertTrue("era $second", second is RemoteWipeSyncResult.Confirmed && second.state is AccountState.SignedIn)
    assertEquals("nessuna rilettura inutile di wipedHandledAt ai giri dopo", 0, wipedReads)
  }
}
