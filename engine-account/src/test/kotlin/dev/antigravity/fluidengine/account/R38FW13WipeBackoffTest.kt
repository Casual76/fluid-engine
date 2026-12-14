package dev.antigravity.fluidengine.account

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · FW-13 (backoff su `onWiped` fallito): quando un gestore `onWiped` lancia un'eccezione durante la pulizia di
 * un'uscita da remoto (`wipeLocked` / `finishPendingExit`), il client salva un ritmo di attesa esponenziale con tetto
 * (usando l'orologio iniettabile `elapsed` e la chiave durevole di R37) così chiamate ravvicinate a `token()`,
 * `places()`, `appKey()` e `callPeople()` non rilanciano la pulizia a ogni chiamata dentro la finestra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38FW13WipeBackoffTest {

  private val store = StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0")
  private val exited = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_000_000L)
  }
  private val exitedLater = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_900_000L)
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
    locate: () -> StoreHost? = { null },
    cache: AccountCache,
    now: () -> Long,
    state: () -> CallResult = { CallResult.Ok(exited) },
  ) = PampaAccountClient(
    locate = locate,
    transport = { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> withState("state", "appKey", "places")
        AccountProtocol.METHOD_STATE -> state()
        else -> CallResult.Failed("nessuna risposta")
      }
    },
    cache = cache,
    elapsed = now,
  )

  @Test fun `gestore che lancia sempre - 10 token di fila eseguono una sola pulizia nella finestra e anche places appKey callPeople la rispettano`() = runBlocking {
    val cache = MemoryCache().apply { map["exitPendingAt"] = "1764000000000" }
    var now = 10_000L
    val account = client(locate = { null }, cache = cache, now = { now })
    var runs = 0
    account.onWiped {
      runs++
      throw IOException("pulizia fallita")
    }

    repeat(10) {
      val result = account.token("sync", setOf("sync.data"))
      assertTrue("$result", result is TokenResult.Unavailable)
    }
    assertEquals("10 token() nella stessa finestra devono eseguire 1 sola pulizia", 1, runs)

    // Anche places(), appKey() e callPeople() nella stessa finestra non rilanciano la pulizia.
    assertEquals(PlacesResult.NoStore, account.places())
    assertEquals(AppKeyResult.NoStore, account.appKey(KeyPurpose.APP))
    assertEquals(null, account.callPeople("people.row", JsonObject(emptyMap())))
    assertEquals("places/appKey/callPeople nella finestra non devono rilanciare la pulizia", 1, runs)
    account.close()
  }

  @Test fun `dopo la finestra ritenta con backoff esponenziale fino al tetto`() = runBlocking {
    val cache = MemoryCache().apply { map["exitPendingAt"] = "1764000000000" }
    var now = 10_000L
    val account = client(locate = { null }, cache = cache, now = { now })
    var runs = 0
    account.onWiped {
      runs++
      throw IOException("pulizia fallita")
    }

    // 1° tentativo: fallisce -> finestra iniziale 1 s.
    account.token("sync", setOf("sync.data"))
    assertEquals(1, runs)
    now += 999L
    account.token("sync", setOf("sync.data"))
    assertEquals("prima di 1 s non deve ritentare", 1, runs)

    // 2° tentativo a +1 s: fallisce -> finestra raddoppia a 2 s.
    now += 1L
    account.token("sync", setOf("sync.data"))
    assertEquals("allo scadere di 1 s deve ritentare", 2, runs)
    now += 1_999L
    account.token("sync", setOf("sync.data"))
    assertEquals("prima di 2 s non deve ritentare", 2, runs)

    // 3° tentativo a +2 s: fallisce -> finestra raddoppia a 4 s.
    now += 1L
    account.token("sync", setOf("sync.data"))
    assertEquals("allo scadere di 2 s deve ritentare", 3, runs)
    now += 3_999L
    account.token("sync", setOf("sync.data"))
    assertEquals("prima di 4 s non deve ritentare", 3, runs)

    // Spinge fino al tetto (60 s): 4 s, 8 s, 16 s, 32 s, poi tetto 60 s.
    val windows = listOf(4_000L, 8_000L, 16_000L, 32_000L, 60_000L, 60_000L)
    var expectedRuns = 3
    for (window in windows) {
      // Prima della fine finestra: nessun nuovo tentativo.
      if (window > 4_000L) {
        now += window - 1L
        account.token("sync", setOf("sync.data"))
        assertEquals("dentro finestra $window ms", expectedRuns, runs)
      }
      now += 1L
      expectedRuns++
      account.token("sync", setOf("sync.data"))
      assertEquals("allo scadere finestra $window ms", expectedRuns, runs)
    }
    account.close()
  }

  @Test fun `quando la pulizia riesce dopo la finestra il backoff si azzera`() = runBlocking {
    val cache = MemoryCache().apply { map["exitPendingAt"] = "1764000000000" }
    var now = 10_000L
    var installed = false
    var currentState = exited
    val account = client(
      locate = { if (installed) store else null },
      cache = cache,
      now = { now },
      state = { CallResult.Ok(currentState) },
    )
    var fail = true
    var runs = 0
    account.onWiped {
      runs++
      if (fail) throw IOException("pulizia fallita")
    }

    // 2 fallimenti (finestre 1 s poi 2 s).
    account.token("sync", setOf("sync.data"))
    assertEquals(1, runs)
    now += 1_000L
    account.token("sync", setOf("sync.data"))
    assertEquals(2, runs)

    // Dopo la finestra da 2 s, il gestore riesce: marca wipedHandledAt, toglie exitPendingAt e azzera il backoff.
    fail = false
    now += 2_000L
    account.token("sync", setOf("sync.data"))
    assertEquals(3, runs)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])

    // Un'uscita successiva che fallisce deve ripartire dalla finestra iniziale (1 s), non da 4 s.
    fail = true
    installed = true
    currentState = exitedLater
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(4, runs)
    installed = false
    // Forza host=null con un'uscita/assenza Store e verifica che dopo 1 s ritenti.
    account.refresh()
    assertEquals("dentro la finestra iniziale di 1 s non ritenta", 4, runs)
    now += 1_000L
    account.token("sync", setOf("sync.data"))
    assertEquals("dopo l'azzeramento il backoff riparte da 1 s", 5, runs)
    account.close()
  }

  @Test fun `il backoff persiste nella cache durevole fra istanze e non resta bloccato dopo un riavvio dell'orologio`() = runBlocking {
    val cache = MemoryCache().apply { map["exitPendingAt"] = "1764000000000" }
    var now = 50_000L
    var runs = 0

    val first = client(locate = { null }, cache = cache, now = { now })
    first.onWiped { runs++; throw IOException("pulizia fallita") }
    first.token("sync", setOf("sync.data"))
    assertEquals(1, runs)
    first.close()

    // Nuova istanza sullo stesso avvio (orologio ancora dentro la finestra di 1 s): rispetta il backoff durevole.
    now += 500L
    val second = client(locate = { null }, cache = cache, now = { now })
    second.onWiped { runs++; throw IOException("pulizia fallita") }
    repeat(5) { second.token("sync", setOf("sync.data")) }
    assertEquals("la nuova istanza nella finestra durevole non deve rilanciare la pulizia", 1, runs)

    // Scaduta la finestra, la nuova istanza ritenta.
    now += 500L
    second.token("sync", setOf("sync.data"))
    assertEquals(2, runs)
    second.close()

    // Dopo un riavvio del telefono (elapsedRealtime riparte da 100 ms < failedAt): non resta bloccato.
    now = 100L
    val afterReboot = client(locate = { null }, cache = cache, now = { now })
    afterReboot.onWiped { runs++ }
    afterReboot.token("sync", setOf("sync.data"))
    assertEquals("dopo un riavvio dell'orologio monotono deve ritentare subito", 3, runs)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])
    afterReboot.close()
  }

  @Test fun `PendingWipe senza gestori resta invariato e non attiva backoff`() = runBlocking {
    val cache = MemoryCache().apply { map["exitPendingAt"] = "1764000000000" }
    var now = 10_000L
    val account = client(locate = { null }, cache = cache, now = { now })

    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    account.token("sync", setOf("sync.data"))
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    // Appena si registra un gestore, la pulizia parte senza attendere alcuna finestra di backoff.
    var runs = 0
    account.onWiped { runs++ }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
    assertEquals(1, runs)
    account.close()
  }
}
