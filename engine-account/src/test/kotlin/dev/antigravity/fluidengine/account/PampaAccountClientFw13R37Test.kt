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
 * R37 · FW-13 (FluidWeather): `syncRemoteWipe()` diceva `Inconclusive` anche quando lo Store non c'è o è troppo vecchio,
 * e un'app che apre il cancello d'avvio solo con uno stato confermato restava su una schermata vuota a riprovare per
 * sempre. Qui: gli esiti **definitivi** (nessuno Store, Store senza `state`) sono `Confirmed`; i guasti **temporanei**
 * (lo Store c'è e non risponde) restano `Inconclusive`; l'uscita da remoto ancora da pulire resta `PendingWipe`.
 * Lo Store è un trasporto finto che risponde quello che gli si dice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAccountClientFw13R37Test {

  private val store = StoreHost("com.pampa.store", "com.pampa.store.account", "1.10.0")
  private val signedOut = buildJsonObject { put("signedIn", false) }
  private val signedIn = buildJsonObject {
    put("signedIn", true)
    put("accountId", "acc-1")
    put("displayName", "Mario Rossi")
  }
  private val exited = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_000_000)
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
    state: () -> CallResult = { CallResult.Ok(signedOut) },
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

  // ── I definitivi: `Confirmed` ────────────────────────────────────────────────────────────────────────────────────

  @Test fun `Store assente - Confirmed NoStore`() = runBlocking {
    val account = client(locate = { null })
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
    assertEquals(AccountState.NoStore, account.state.value)
  }

  @Test fun `Store che non risponde piu' alla negoziazione perche' e' sparito o ci rifiuta - Confirmed NoStore`() = runBlocking {
    for (gone in listOf(CallResult.Missing, CallResult.Denied)) {
      val account = client(negotiate = { gone })
      assertEquals("$gone", RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
      assertEquals(null, account.store)
    }
  }

  @Test fun `Store che sparisce fra la negoziazione e lo stato - Confirmed NoStore`() = runBlocking {
    for (gone in listOf(CallResult.Missing, CallResult.Denied)) {
      val account = client(state = { gone })
      assertEquals("$gone", RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
      assertEquals(null, account.store)
    }
  }

  @Test fun `Store senza la capacita' state - Confirmed StoreTooOld`() = runBlocking {
    for (old in listOf(withState(), withState("appKey"), withState("appearance", "places"))) {
      val account = client(negotiate = { old })
      assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.StoreTooOld("state")), account.syncRemoteWipe())
      assertEquals(AccountState.StoreTooOld("state"), account.state.value)
    }
  }

  @Test fun `lo Store che viene disinstallato dopo un accesso - Confirmed NoStore, e se torna Confirmed come prima`() = runBlocking {
    var installed = true
    var inside = true
    val account = client(locate = { if (installed) store else null }, state = { CallResult.Ok(if (inside) signedIn else signedOut) })
    val first = account.syncRemoteWipe()
    assertTrue("$first", first is RemoteWipeSyncResult.Confirmed && first.state is AccountState.SignedIn)

    installed = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
    assertEquals(AccountState.NoStore, account.state.value)

    installed = true
    inside = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
  }

  // ── I temporanei: `Inconclusive` ─────────────────────────────────────────────────────────────────────────────────

  @Test fun `unavailable del provider - Inconclusive, e non si dice Store vecchio`() = runBlocking {
    val unavailable = CallResult.Ok(buildJsonObject {
      put("ok", false)
      put("reason", "unavailable")
    })
    val account = client(negotiate = { unavailable })
    assertEquals(RemoteWipeSyncResult.Inconclusive, account.syncRemoteWipe())
    assertNotNull(account.store)
    assertEquals(AccountState.NoStore, account.state.value) // quello di partenza: niente «Aggiorna Pampa Store» (M-47)
  }

  @Test fun `call fallita con lo Store ancora presente - Inconclusive`() = runBlocking {
    // La negoziazione che fallisce.
    val negotiating = client(negotiate = { CallResult.Failed("tempo scaduto") })
    assertEquals(RemoteWipeSyncResult.Inconclusive, negotiating.syncRemoteWipe())
    assertNotNull(negotiating.store)

    // Lo stato che fallisce.
    val reading = client(state = { CallResult.Failed("stato indisponibile") })
    assertEquals(RemoteWipeSyncResult.Inconclusive, reading.syncRemoteWipe())
    assertNotNull(reading.store)
  }

  @Test fun `stato illeggibile con lo Store presente - Inconclusive`() = runBlocking {
    val account = client(state = { CallResult.Ok(buildJsonObject { put("displayName", "senza signedIn") }) })
    assertEquals(RemoteWipeSyncResult.Inconclusive, account.syncRemoteWipe())
    assertNotNull(account.store)
  }

  @Test fun `un guasto che passa - la lettura dopo e' Confirmed`() = runBlocking {
    var failing = true
    val account = client(state = { if (failing) CallResult.Failed("tempo scaduto") else CallResult.Ok(signedOut) })
    assertEquals(RemoteWipeSyncResult.Inconclusive, account.syncRemoteWipe())
    failing = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
  }

  // ── L'uscita da remoto in corso: `PendingWipe`, come prima ────────────────────────────────────────────────────────

  @Test fun `uscita da remoto da pulire - PendingWipe finche' la pulizia non riesce`() = runBlocking {
    val cache = MemoryCache()
    var failHandler = true
    val account = client(cache = cache, state = { CallResult.Ok(exited) })
    account.onWiped { if (failHandler) throw IOException("pulizia fallita") }

    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(null, cache.map["wipedHandledAt"])
    failHandler = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
  }

  @Test fun `uscita da remoto senza nessuno che la pulisca - PendingWipe, non Confirmed`() = runBlocking {
    val account = client(cache = MemoryCache(), state = { CallResult.Ok(exited) })
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
  }

  // ── L'uscita da remoto vista e non finita, poi lo Store che sparisce (revisione R37): `PendingWipe`, non `Confirmed` ──
  //
  // «Senza Store un'uscita da remoto non puo' essere in sospeso» non e' vero: lo Store ha detto «uscita» PRIMA di
  // sparire, la pulizia puo' non essere finita, e i dati da cancellare sono ancora sul telefono. Quello che lo Store
  // ha detto sta nella copia locale (`state`, con `remoteExitAt`), quello che l'app ha finito sta in `wipedHandledAt`.

  private val exitedLater = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", 1_764_000_900_000)
  }

  @Test fun `uscita vista senza nessuno che la pulisca, poi lo Store disinstallato - PendingWipe`() = runBlocking {
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = MemoryCache(), state = { CallResult.Ok(exited) })
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = false
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(AccountState.NoStore, account.state.value) // lo stato pubblicato non cambia: lo Store non c'e'
  }

  @Test fun `uscita con un gestore che lancia, poi lo Store disinstallato - PendingWipe`() = runBlocking {
    val cache = MemoryCache()
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(exited) })
    account.onWiped { throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = false
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(null, cache.map["wipedHandledAt"])
  }

  @Test fun `l'app muore a meta' della pulizia e lo Store non c'e' piu' al riavvio - PendingWipe`() = runBlocking {
    val cache = MemoryCache()
    val before = client(cache = cache, state = { CallResult.Ok(exited) })
    before.onWiped { throw IOException("l'app muore qui") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, before.syncRemoteWipe())

    // Un processo nuovo: niente in memoria, solo la copia locale. Lo Store e' stato disinstallato nel frattempo.
    val after = client(locate = { null }, cache = cache)
    assertEquals(RemoteWipeSyncResult.PendingWipe, after.syncRemoteWipe())
    assertEquals(AccountState.NoStore, after.state.value)
  }

  @Test fun `uscita vista e Store che torna vecchio (senza state) - PendingWipe`() = runBlocking {
    val cache = MemoryCache()
    var old = false
    val account = client(cache = cache, negotiate = { if (old) withState("appKey") else withState("state") }, state = { CallResult.Ok(exited) })
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    old = true
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(AccountState.StoreTooOld("state"), account.state.value)
  }

  @Test fun `uscita vista e Store che sparisce fra la negoziazione e lo stato - PendingWipe`() = runBlocking {
    val cache = MemoryCache()
    var gone = false
    val account = client(cache = cache, state = { if (gone) CallResult.Missing else CallResult.Ok(exited) })
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    gone = true
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(null, account.store)
  }

  @Test fun `uscita gia' pulita e registrata, poi lo Store disinstallato - Confirmed NoStore`() = runBlocking {
    val cache = MemoryCache()
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(exited) })
    account.onWiped { }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["wipedHandledAt"])

    installed = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
    // Anche un processo nuovo, con solo la copia locale: l'uscita e' quella gia' registrata.
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), client(locate = { null }, cache = cache).syncRemoteWipe())
  }

  @Test fun `un'uscita piu' nuova di quella registrata, poi lo Store disinstallato - PendingWipe`() = runBlocking {
    val cache = MemoryCache()
    val first = client(cache = cache, state = { CallResult.Ok(exited) })
    first.onWiped { }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), first.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["wipedHandledAt"])

    // Lo Store dice una seconda uscita, la pulizia lancia, e poi lo Store sparisce.
    val second = client(cache = cache, state = { CallResult.Ok(exitedLater) })
    second.onWiped { throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, second.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["wipedHandledAt"]) // la prima resta registrata, la seconda no

    assertEquals(RemoteWipeSyncResult.PendingWipe, client(locate = { null }, cache = cache).syncRemoteWipe())
  }

  @Test fun `senza copia locale, l'uscita vista in memoria conta lo stesso - PendingWipe`() = runBlocking {
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = null, state = { CallResult.Ok(exited) })
    account.onWiped { }
    // Senza copia l'uscita non si puo' registrare: `PendingWipe`, come prima.
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = false
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
  }

  @Test fun `senza uscite viste lo Store disinstallato resta Confirmed NoStore, con la copia locale vuota o con uno stato normale`() = runBlocking {
    val cache = MemoryCache()
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), client(locate = { null }, cache = cache).syncRemoteWipe())

    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(signedOut) })
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    installed = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
  }

  @Test fun `la copia locale illeggibile non blocca - Confirmed NoStore`() = runBlocking {
    val cache = MemoryCache().apply { map["state"] = "{ non e' json" }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), client(locate = { null }, cache = cache).syncRemoteWipe())
  }

  @Test fun `uscita pendente con lo Store sparito, poi lo Store torna e la pulizia riesce - Confirmed`() = runBlocking {
    val cache = MemoryCache()
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(exited) })
    var failHandler = true
    account.onWiped { if (failHandler) throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = false
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = true
    failHandler = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    installed = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
  }

  // ── L'uscita in sospeso e' durevole: uno stato nuovo dello Store non la cancella (secondo giro della revisione R37) ──
  //
  // Il buco: un'uscita vista e non finita, poi uno Store nuovo (reinstallato, o un altro account) dice «nessuno dentro,
  // nessuna uscita». La copia dello stato (`state`) viene sovrascritta, l'uscita si dimentica, e il cancello d'avvio si apre
  // su dati mai cancellati. Ora l'uscita vista sta in una chiave a parte (`exitPendingAt`), tolta solo a pulizia finita e
  // registrata (`wipedHandledAt`): finche' c'e', la pulizia si rifa' (anche con lo Store nuovo senza uscita, o senza Store)
  // e solo dopo si risponde `Confirmed`.

  @Test fun `uscita non finita e poi uno Store nuovo senza uscita - la pulizia si rifa' e solo dopo Confirmed`() = runBlocking {
    val cache = MemoryCache()
    var current = exited
    val account = client(cache = cache, state = { CallResult.Ok(current) })
    var failHandler = true
    var runs = 0
    account.onWiped { runs++; if (failHandler) throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(1, runs)
    assertEquals("l'uscita vista e' salvata a parte", "1764000000000", cache.map["exitPendingAt"])

    // Lo Store nuovo: nessuno dentro, nessuna uscita. La copia dello stato si sovrascrive, l'uscita in sospeso no.
    current = signedOut
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals("la pulizia di prima si rifa' anche se lo Store non dice piu' niente", 2, runs)
    assertEquals("1764000000000", cache.map["exitPendingAt"])
    assertEquals(null, cache.map["wipedHandledAt"])

    failHandler = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals(3, runs)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals("finita e registrata: la chiave si toglie", null, cache.map["exitPendingAt"])

    // Una volta sola.
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals(3, runs)
  }

  @Test fun `uscita non finita e poi un altro account dentro - prima la pulizia di prima, poi Confirmed SignedIn`() = runBlocking {
    val cache = MemoryCache()
    var current = exited
    val account = client(cache = cache, state = { CallResult.Ok(current) })
    var failHandler = true
    var runs = 0
    account.onWiped { runs++; if (failHandler) throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    current = signedIn
    assertEquals("un altro account dentro non apre il cancello su dati mai cancellati", RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    failHandler = false
    val done = account.syncRemoteWipe()
    assertTrue("$done", done is RemoteWipeSyncResult.Confirmed && done.state is AccountState.SignedIn)
    assertEquals(3, runs)
    assertEquals(null, cache.map["exitPendingAt"])
  }

  @Test fun `l'app riparte a meta' - la chiave dell'uscita resta e il processo nuovo la finisce`() = runBlocking {
    val cache = MemoryCache()
    val before = client(cache = cache, state = { CallResult.Ok(exited) })
    before.onWiped { throw IOException("l'app muore qui") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, before.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["exitPendingAt"])

    // Un processo nuovo con la stessa copia locale, e uno Store nuovo che non dice nessuna uscita. Nessun gestore ancora.
    val after = client(cache = cache, state = { CallResult.Ok(signedOut) })
    assertEquals(RemoteWipeSyncResult.PendingWipe, after.syncRemoteWipe())
    assertEquals("la chiave resta", "1764000000000", cache.map["exitPendingAt"])

    // Appena un gestore c'e', la pulizia in sospeso si fa (la prima registrazione fa anche una rilettura da sola).
    var wiped = 0
    after.onWiped { wiped++ }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), after.syncRemoteWipe())
    assertEquals("una volta sola", 1, wiped)
    assertEquals(null, cache.map["exitPendingAt"])
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
  }

  @Test fun `uscita non finita e Store sparito per sempre - la pulizia si fa lo stesso e poi Confirmed NoStore`() = runBlocking {
    val cache = MemoryCache()
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(exited) })
    var failHandler = true
    var runs = 0
    account.onWiped { runs++; if (failHandler) throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())

    installed = false
    assertEquals("la pulizia che cade resta PendingWipe", RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals(2, runs)
    failHandler = false
    // L'uscita l'aveva confermata lo Store vero quando c'era: senza Store non si resta in attesa per sempre.
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.NoStore), account.syncRemoteWipe())
    assertEquals(3, runs)
    assertEquals("1764000000000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])
  }

  @Test fun `un'uscita piu' nuova mentre l'altra e' in sospeso - una pulizia le copre tutte e due`() = runBlocking {
    val cache = MemoryCache()
    var current = exited
    val account = client(cache = cache, state = { CallResult.Ok(current) })
    var failHandler = true
    account.onWiped { if (failHandler) throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    assertEquals("1764000000000", cache.map["exitPendingAt"])

    current = exitedLater
    failHandler = false
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("1764000900000", cache.map["wipedHandledAt"])
    assertEquals(null, cache.map["exitPendingAt"])
  }

  @Test fun `la chiave dell'uscita che non si riesce a scrivere non fa cadere la lettura`() = runBlocking {
    val inner = MemoryCache()
    val cache = object : AccountCache {
      override suspend fun read(key: String) = inner.read(key)
      override suspend fun write(key: String, value: String?) {
        if (key == "exitPendingAt") throw IOException("disco pieno")
        inner.write(key, value)
      }
    }
    var installed = true
    val account = client(locate = { if (installed) store else null }, cache = cache, state = { CallResult.Ok(exited) })
    account.onWiped { throw IOException("pulizia fallita") }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
    // L'uscita resta ricordata (in memoria e nella copia dello stato) anche senza la chiave a parte.
    installed = false
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe())
  }

  @Test fun `senza copia locale una lettura nuova senza uscita resta Confirmed e la pulizia non si rifa'`() = runBlocking {
    var current = exited
    val account = client(cache = null, state = { CallResult.Ok(current) })
    var runs = 0
    account.onWiped { runs++ }
    assertEquals(RemoteWipeSyncResult.PendingWipe, account.syncRemoteWipe()) // senza copia l'uscita non si registra
    assertEquals(1, runs)
    current = signedOut
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), account.syncRemoteWipe())
    assertEquals("la chiave a parte e' solo con la copia locale: niente pulizia in piu'", 1, runs)
  }

  @Test fun `refresh non cambia - ridice lo stato pubblicato negli stessi casi`() = runBlocking {
    assertEquals(AccountState.NoStore, client(locate = { null }).refresh())
    assertEquals(AccountState.StoreTooOld("state"), client(negotiate = { withState() }).refresh())
    assertEquals(AccountState.SignedOut, client().refresh())
  }
}
