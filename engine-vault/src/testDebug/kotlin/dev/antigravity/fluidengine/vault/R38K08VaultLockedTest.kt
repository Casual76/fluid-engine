package dev.antigravity.fluidengine.vault

import android.app.Application
import android.os.UserManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R38 · K-08 E1 · La cassaforte su un telefono acceso e **non ancora sbloccato** (Direct Boot).
 *
 * Robolectric non nasconde la memoria cifrata con le credenziali (CE): qui la si nasconde a mano come fa Android prima
 * del primo sblocco. La cartella «ce» sparisce e al suo posto c'è un file: `exists()` dice falso anche per la scheda
 * che c'è, `mkdirs()` non riesce e ogni scrittura lancia, come nella tabella di K-08. `ShadowUserManager` dice
 * «bloccato». Solo dati sintetici.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class R38K08VaultLockedTest {
  @get:Rule val tmp = TemporaryFolder()

  private val app: Application get() = RuntimeEnvironment.getApplication()
  private val users get() = shadowOf(app.getSystemService(UserManager::class.java))

  private lateinit var ce: File
  private lateinit var sealedAway: File
  private val keystore = CountingKeystore(MemoryVaultKeystore())

  @Before fun setUp() {
    ce = tmp.newFolder("ce")
    sealedAway = File(tmp.root, "ce-sigillata")
    users.setUserUnlocked(true)
  }

  /** Riavvio senza sblocco: la memoria CE non si vede più (e non si può creare), il telefono dice «bloccato». */
  private fun restartLocked() {
    users.setUserUnlocked(false)
    assertTrue(ce.renameTo(sealedAway))
    ce.writeText("")
  }

  /** Il primo sblocco: la memoria CE torna com'era. */
  private fun firstUnlock() {
    assertTrue(ce.delete())
    assertTrue(sealedAway.renameTo(ce))
    users.setUserUnlocked(true)
  }

  /** Una cassaforte nuova, come in un processo nuovo, nella memoria CE finta. */
  private fun vault(): FluidVault =
    FluidVault.create(dir = File(ce, "fluid-vault/default"), keystore = keystore, labels = VaultLabels(), context = app)

  private suspend fun expectUserLocked(what: String, block: suspend () -> Unit) {
    try {
      block()
      fail("$what: da bloccato doveva rifiutare")
    } catch (e: VaultException.UserLocked) {
      // atteso
    }
  }

  @Test fun `una lettura da bloccato da' UserLocked, la chiave non si tocca e dopo lo sblocco i dati ci sono`() = runBlocking {
    vault().section().values.putString("nota", "sintetica-1")
    vault().section().file("bozza.txt").write("contenuto sintetico".toByteArray())
    val aliases = keystore.aliases
    val created = keystore.created
    val deleted = keystore.deleted

    restartLocked()
    val locked = vault()
    val section = locked.section()
    expectUserLocked("lettura") { section.values.getString("nota") }
    assertEquals("nessuna chiave creata dalla prima lettura", created, keystore.created)
    assertEquals("nessuna chiave tolta dalla prima lettura", deleted, keystore.deleted)
    expectUserLocked("scrittura") { section.values.putString("nota", "sintetica-2") }
    expectUserLocked("file") { section.file("bozza.txt").read() }
    expectUserLocked("togliere un file") { section.file("bozza.txt").delete() }
    expectUserLocked("seal") { section.seal(byteArrayOf(1, 2, 3)) }
    expectUserLocked("reset") { section.reset() }
    assertEquals(VaultUnlock.Failed(VaultLabels().userLocked), section.unlock({ VaultAuthResult.Cancelled }))
    assertEquals("nessuna chiave creata da bloccato", created, keystore.created)
    assertEquals("nessuna chiave tolta da bloccato", deleted, keystore.deleted)
    assertEquals(aliases, keystore.aliases)

    firstUnlock()
    // La stessa cassaforte, senza ricrearla: dopo lo sblocco legge.
    assertEquals("sintetica-1", section.values.getString("nota"))
    assertEquals("contenuto sintetico", String(section.file("bozza.txt").read()))
    assertEquals("sintetica-1", vault().section().values.getString("nota"))
    assertEquals(created, keystore.created)
    assertEquals(deleted, keystore.deleted)
  }

  @Test fun `da bloccato una sezione mai nata non nasce`() = runBlocking {
    restartLocked()
    val section = vault().section("appunti")
    expectUserLocked("lettura") { section.values.getString("x") }
    assertEquals(VaultUnlock.Failed(VaultLabels().userLocked), section.unlock({ VaultAuthResult.Cancelled }))
    assertEquals(emptySet<String>(), keystore.aliases)
    assertEquals(0, keystore.created)

    firstUnlock()
    section.values.putString("x", "sintetico")
    assertEquals("sintetico", section.values.getString("x"))
    assertEquals(1, keystore.created)
  }

  @Test fun `una sezione all'impronta da bloccato non chiede il dialogo e non nasce`() = runBlocking {
    restartLocked()
    var asked = false
    val result = vault().section("note", VaultAccess.Biometric()).unlock({ asked = true; VaultAuthResult.Success })
    assertEquals(VaultUnlock.Failed(VaultLabels().userLocked), result)
    assertEquals(false, asked)
    assertEquals(0, keystore.created)
  }

  @Test fun `un DataStore letto da bloccato non da' il vuoto e dopo lo sblocco ha i dati`() = runBlocking {
    val key = stringPreferencesKey("tema")
    val firstJob = SupervisorJob()
    val first = vault().section().preferencesDataStore("impostazioni", scope = CoroutineScope(Dispatchers.IO + firstJob))
    first.edit { it[key] = "scuro" }
    firstJob.cancel()
    firstJob.join()

    restartLocked()
    val store = vault().section().preferencesDataStore("impostazioni")
    try {
      store.data.first()
      fail("da bloccato il DataStore doveva rifiutare, non dare il valore di serie")
    } catch (e: Exception) {
      assertTrue(e.toString(), generateSequence<Throwable>(e) { it.cause }.any { it is VaultException.UserLocked })
    }
    assertEquals(0, keystore.deleted)

    firstUnlock()
    assertEquals("scuro", store.data.first()[key])
    store.edit { it[stringPreferencesKey("lingua")] = "it" }
    assertEquals("scuro", store.data.first()[key])
  }

  @Test fun `FluidKeystoreKey da bloccato non chiede niente al Keystore`() {
    users.setUserUnlocked(false)
    // Il Keystore di Android vero non c'è sulla JVM: se la chiave arrivasse a chiederlo, l'errore sarebbe un altro.
    val key = FluidKeystoreKey.android("prova.k08", app)
    try {
      key.seal("segreto sintetico".toByteArray())
      fail("seal da bloccato doveva rifiutare")
    } catch (e: VaultException.UserLocked) {
      assertTrue(e is VaultException.Unavailable)
    }
    try {
      key.open(ByteArray(40))
      fail("open da bloccato doveva rifiutare")
    } catch (e: VaultException.UserLocked) {
      // atteso
    }
  }

  @Test fun `FluidKeystoreKey senza Context fa come prima`() {
    users.setUserUnlocked(false)
    val memory = MemoryVaultKeystore()
    val key = FluidKeystoreKey("prova.k08", memory)
    val sealed = key.seal("sintetico".toByteArray())
    assertEquals("sintetico", String(key.open(sealed)))
  }

  @Test fun `senza Context la cassaforte di create fa come prima`() = runBlocking {
    users.setUserUnlocked(false)
    val vault = FluidVault.create(dir = File(ce, "propria"), keystore = keystore, labels = VaultLabels())
    vault.section().values.putString("a", "b")
    assertEquals("b", vault.section().values.getString("a"))
  }

  @Test fun `la frase c'e' in italiano e in inglese`() {
    assertTrue(VaultLabels().userLocked.startsWith("Sblocca il telefono"))
    assertTrue(VaultLabels.English.userLocked.startsWith("Unlock your phone"))
    assertEquals(VaultLabels().userLocked, VaultLabels().message(VaultUnlock.Failed(VaultLabels().userLocked), VaultReserve.None))
  }
}
