package dev.antigravity.fluidengine.account

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.core.CorruptionException
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.5 · E-321 · La copia locale dell'account (`pampa_account.preferences_pb`) rovinata, o che non si legge per un
 * istante. Trovato da Fluid Keyboard (`Irr21Test`): l'eccezione usciva dal lavoro d'avvio e l'app si chiudeva **a ogni
 * apertura**. E nella stessa copia c'è il segno dell'uscita da remoto già finita: senza, la pulizia si rifaceva sui dati
 * nuovi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R395E321AccountTest {
  @get:Rule val tmp = TemporaryFolder()
  private val app: Application = ApplicationProvider.getApplicationContext()
  private val store = StoreHost("com.pampa.store", "com.pampa.store.account", "2.0.0")

  private val ada = buildJsonObject {
    put("signedIn", true)
    put("accountId", "acc-1")
    put("displayName", "Ada Lovelace")
  }
  private val nobody = buildJsonObject { put("signedIn", false) }
  private fun exitedAt(at: Long) = buildJsonObject {
    put("signedIn", false)
    put("remoteExitAt", at)
  }

  /** Un messaggio che dice di essere lungo 7 byte e ne ha uno: la scrittura interrotta dallo spegnimento. */
  private val ruined = byteArrayOf(0x0a, 7, 0x0a)

  @After fun forget() {
    instance().set(null, null)
    forgetExits()
  }

  /** Il secondo file, come su un altro telefono. */
  private fun forgetExits() {
    app.getSharedPreferences("pampa_account_exits", Context.MODE_PRIVATE).edit().clear().commit()
  }

  private fun instance() = DataStoreAccountCache::class.java.getDeclaredField("instance").apply { isAccessible = true }

  /** Una copia in memoria che per un momento non si legge, o non si scrive. */
  private class FlakyCache(val map: HashMap<String, String> = HashMap()) : AccountCache {
    var readError: (() -> Exception)? = null
    var writeError: (() -> Exception)? = null
    override suspend fun read(key: String): String? = readError?.let { throw it() } ?: map[key]
    override suspend fun write(key: String, value: String?) {
      writeError?.let { throw it() }
      if (value == null) map.remove(key) else map[key] = value
    }
  }

  private fun client(cache: AccountCache?, state: () -> JsonObject?) = PampaAccountClient(
    { store },
    { _, method, _ ->
      when (method) {
        AccountProtocol.METHOD_NEGOTIATE -> CallResult.Ok(buildJsonObject {
          putJsonArray("capabilities") { add(JsonPrimitive("state")); add(JsonPrimitive("appearance")) }
        })
        AccountProtocol.METHOD_STATE -> state()?.let { CallResult.Ok(it) } ?: CallResult.Failed("lo Store non risponde")
        AccountProtocol.METHOD_APPEARANCE -> CallResult.Ok(buildJsonObject { put("ok", true) })
        else -> CallResult.Failed("nessuna risposta")
      }
    },
    cache,
    elapsed = { 0L },
  )

  private val errors = listOf<() -> Exception>({ CorruptionException("file rovinato") }, { IOException("il disco non risponde") })

  // --- L'avvio non cade -------------------------------------------------------------------------------------------

  @Test fun `una copia che non si legge non ferma l'avvio, e il tema comune arriva lo stesso`() = runBlocking {
    for (error in errors) {
      val account = client(FlakyCache().apply { readError = error }) { null }
      account.restoreCache()
      withTimeout(5_000) { account.sharedLayer.first() }
      account.close()
    }
  }

  @Test fun `una copia che non si scrive non ferma la lettura dallo Store`() = runBlocking {
    for (error in errors) {
      val account = client(FlakyCache().apply { writeError = error }) { ada }
      assertTrue(account.refresh() is AccountState.SignedIn)
      account.close()
    }
  }

  @Test fun `una lettura fallita non diventa uscito dal conto`() = runBlocking {
    for (error in errors) {
      val account = client(FlakyCache().apply { readError = error; writeError = error }) { null }
      account.startInside(AccountState.SignedIn(AccountProfile("acc-1", "Ada Lovelace", "AL", recovery = true)))
      account.restoreCache()
      account.refresh()
      assertEquals("Ada Lovelace", (account.state.value as AccountState.SignedIn).profile.displayName)
      account.close()
    }
  }

  // --- La pulizia dopo un'uscita da remoto ------------------------------------------------------------------------

  @Test fun `se il segno dell'uscita finita non si legge, la pulizia non si rifà`() = runBlocking {
    val at = 1_764_000_000_000
    val cache = FlakyCache()
    var runs = 0
    client(cache) { exitedAt(at) }.apply { onWiped { runs++ } }.syncRemoteWipe()
    assertEquals(1, runs)

    // Un altro avvio, con dei dati nuovi, e il disco che per un momento non risponde.
    val later = client(cache) { exitedAt(at) }.apply { onWiped { runs++ } }
    cache.readError = { IOException("il disco non risponde") }
    assertEquals("non si sa ancora: si riprova", RemoteWipeSyncResult.Inconclusive, later.syncRemoteWipe())
    assertEquals("i dati nuovi restano", 1, runs)
    cache.readError = null
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
    assertEquals(1, runs)
  }

  /**
   * Trovato da FluidWeather: con lo Store che c'è ma non risponde la risposta era `Inconclusive` anche con un'uscita già vista e
   * non finita, e un'app che su `Inconclusive` dopo un po' si apre mostrava dati da togliere.
   */
  @Test fun `con lo Store che non risponde un'uscita vista e non finita si finisce lo stesso`() = runBlocking {
    val cache = FlakyCache()
    var broken = true
    var runs = 0
    val clean: suspend () -> Unit = { if (broken) throw IOException("la pulizia è caduta a metà") else runs++ }
    assertEquals(
      RemoteWipeSyncResult.PendingWipe,
      client(cache) { exitedAt(1_764_000_000_000) }.apply { onWiped(clean) }.syncRemoteWipe(),
    )

    // Un altro avvio, e lo Store non risponde.
    assertEquals("nessuno che pulisca: si aspetta", RemoteWipeSyncResult.PendingWipe, client(cache) { null }.syncRemoteWipe())
    val later = client(cache) { null }.apply { onWiped(clean) }
    assertEquals("la pulizia non riesce ancora", RemoteWipeSyncResult.PendingWipe, later.syncRemoteWipe())
    broken = false
    assertEquals("finita: chi c'è adesso non si sa", RemoteWipeSyncResult.Inconclusive, later.syncRemoteWipe())
    assertEquals(1, runs)
    later.syncRemoteWipe()
    assertEquals("una volta sola", 1, runs)
  }

  /** Il telefono: i file dell'app, che a ogni avvio passano in una cartella nuova (DataStore ne vuole uno per percorso). */
  private inner class Phone {
    private var files: File = tmp.newFolder()
    var said: JsonObject = nobody
    val broken get() = File(files, "datastore").listFiles { f -> f.name.startsWith("pampa_account.preferences_pb.rovinato-") }.orEmpty()

    fun boot(): PampaAccountClient {
      instance().set(null, null)
      val dir = files
      val context: Context = object : ContextWrapper(app) {
        override fun getFilesDir(): File = dir
        override fun getApplicationContext(): Context = this
      }
      return client(DataStoreAccountCache.of(context)) { said }
    }

    fun loseTheCopy() {
      files = tmp.newFolder()
    }

    fun breakTheCopy(bytes: ByteArray = ruined) {
      val next = tmp.newFolder()
      files.copyRecursively(next, overwrite = true)
      files = next
      File(files, "datastore").mkdirs()
      File(files, "datastore/pampa_account.preferences_pb").writeBytes(bytes)
    }
  }

  @Test fun `la copia rovinata non fa rifare un'uscita già finita, una nuova sì`() = runBlocking {
    val phone = Phone()
    var runs = 0
    phone.said = exitedAt(1_764_000_000_000)
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), phone.boot().apply { onWiped { runs++ } }.syncRemoteWipe())
    assertEquals(1, runs)

    phone.breakTheCopy()
    val later = phone.boot().apply { onWiped { runs++ } }
    later.restoreCache()
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
    assertEquals("lo Store ripete la vecchia uscita: i dati nuovi restano", 1, runs)

    phone.said = exitedAt(System.currentTimeMillis() + 1_000)
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
    assertEquals("un'uscita chiesta adesso si fa", 2, runs)
  }

  @Test fun `la copia rovinata non fa dimenticare un'uscita vista e non finita`() = runBlocking {
    val phone = Phone()
    phone.said = exitedAt(1_764_000_000_000)
    assertEquals(
      RemoteWipeSyncResult.PendingWipe,
      phone.boot().apply { onWiped { throw IOException("la pulizia è caduta a metà") } }.syncRemoteWipe(),
    )

    phone.breakTheCopy()
    phone.said = nobody // lo Store reinstallato non sa più niente di quell'uscita
    var runs = 0
    val later = phone.boot().apply { onWiped { runs++ } }
    assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
    assertEquals("era stata chiesta, e si finisce", 1, runs)
  }

  // «Vuota» senza passare dal gestore della corruzione: zero byte per DataStore sono un file buono e vuoto, e un file che
  // manca (il disco pieno non ha lasciato scrivere quello nuovo) è un file mai nato.
  private val emptied: List<Phone.() -> Unit> = listOf({ breakTheCopy(ByteArray(0)) }, { loseTheCopy() })

  @Test fun `una copia ripartita da vuoto non fa rifare un'uscita già finita`() = runBlocking {
    for (empty in emptied) {
      val phone = Phone()
      var runs = 0
      phone.said = exitedAt(1_764_000_000_000)
      phone.boot().apply { onWiped { runs++ } }.syncRemoteWipe()
      assertEquals(1, runs)

      // Due volte: la prima lettura della copia vuota non deve cancellare i segni che stanno nel secondo file.
      repeat(2) {
        phone.empty()
        val later = phone.boot().apply { onWiped { runs++ } }
        later.restoreCache()
        assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
        assertEquals("era già finita: i dati nuovi restano", 1, runs)
      }
      forgetExits()
    }
  }

  @Test fun `una copia ripartita da vuoto non fa dimenticare un'uscita vista e non finita`() = runBlocking {
    for (empty in emptied) {
      val phone = Phone()
      phone.said = exitedAt(1_764_000_000_000)
      phone.boot().apply { onWiped { throw IOException("la pulizia è caduta a metà") } }.syncRemoteWipe()

      phone.empty()
      phone.said = nobody
      var runs = 0
      val later = phone.boot().apply { onWiped { runs++ } }
      later.restoreCache()
      assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), later.syncRemoteWipe())
      assertEquals("era stata chiesta, e si finisce", 1, runs)
      later.syncRemoteWipe()
      assertEquals("una volta sola", 1, runs)
      forgetExits()
    }
  }

  /** La copia si è rovinata con la R39.4: il secondo file non esiste ancora, e di che cosa era finito non resta traccia. */
  @Test fun `una copia già vuota al primo avvio dopo l'aggiornamento aspetta una richiesta nuova`() = runBlocking {
    for (bytes in listOf(ByteArray(0), ruined)) {
      val phone = Phone()
      phone.breakTheCopy(bytes)
      phone.said = exitedAt(1_764_000_000_000)
      var runs = 0
      val account = phone.boot().apply { onWiped { runs++ } }
      account.restoreCache()
      account.syncRemoteWipe()
      assertEquals("non si sa se era finita: non si cancella", 0, runs)
      phone.said = exitedAt(System.currentTimeMillis() + 60_000)
      account.syncRemoteWipe()
      assertEquals("un'uscita chiesta adesso si fa", 1, runs)
      forgetExits()
    }
  }

  @Test fun `il file rovinato resta accanto, e la copia riparte`() = runBlocking {
    val phone = Phone()
    phone.said = ada
    phone.breakTheCopy()
    val account = phone.boot()
    account.restoreCache()
    assertTrue(account.refresh() is AccountState.SignedIn)
    assertEquals(1, phone.broken.size)
    assertNull("e chi riparte dalla copia nuova non cade", runCatching { account.restoreCache() }.exceptionOrNull())
  }
}
