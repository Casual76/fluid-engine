package dev.antigravity.fluidengine.vault

import android.os.UserManager
import androidx.datastore.core.Serializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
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
 * R38 · K-08 · Le strade della cassaforte che le app usano senza il `context` nuovo, e il cablaggio di
 * [FluidVault.get] (dalla revisione, rilievi 2, 4 e 5). Scritta solo con le firme di prima della R38: compila anche
 * sulla base `cf4862a0`, e lì è rossa per comportamento. `UserLocked` si riconosce dal nome della classe per lo stesso
 * motivo. La memoria normale si nasconde a mano come in [R38K08VaultLockedTest]. Solo dati sintetici.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = R38K08VaultProbeApplication::class)
class R38K08VaultBaseTest {
  @get:Rule val tmp = TemporaryFolder()

  private val app: R38K08VaultProbeApplication get() = RuntimeEnvironment.getApplication() as R38K08VaultProbeApplication
  private val users get() = shadowOf(app.getSystemService(UserManager::class.java))
  private lateinit var ce: File
  private lateinit var sealedAway: File
  private val keystore = CountingKeystore(MemoryVaultKeystore())

  @Before fun setUp() {
    ce = tmp.newFolder("ce")
    sealedAway = File(tmp.root, "ce-sigillata")
    users.setUserUnlocked(true)
  }

  private fun restartLocked() {
    users.setUserUnlocked(false)
    assertTrue(ce.renameTo(sealedAway))
    ce.writeText("")
  }

  private fun firstUnlock() {
    assertTrue(ce.delete())
    assertTrue(sealedAway.renameTo(ce))
    users.setUserUnlocked(true)
  }

  /** Il codice di prima della R38: una cartella propria nella memoria normale, nessun `context`. */
  private fun vaultWithoutContext(): FluidVault =
    FluidVault.create(dir = File(ce, "fluid-vault/propria"), keystore = keystore, labels = VaultLabels())

  private suspend fun failureOf(block: suspend () -> Unit): Throwable? = try {
    block()
    null
  } catch (e: Exception) {
    e
  }

  private fun Throwable?.isUserLocked(): Boolean =
    generateSequence(this) { it.cause }.any { it.javaClass.simpleName == "UserLocked" }

  @Test fun `create senza context da bloccato non toglie ne' rifa' la chiave, e dopo lo sblocco i dati ci sono`() = runBlocking {
    vaultWithoutContext().section().values.putString("nota", "sintetica")
    val created = keystore.created
    val deleted = keystore.deleted

    restartLocked()
    val failure = failureOf { vaultWithoutContext().section().values.getString("nota") }
    assertTrue("da bloccato la lettura non riesce", failure != null)
    assertEquals("chiavi create da bloccato", created, keystore.created)
    assertEquals("chiavi tolte da bloccato", deleted, keystore.deleted)

    firstUnlock()
    assertEquals("sintetica", vaultWithoutContext().section().values.getString("nota"))
  }

  @Test fun `create senza context col Keystore di Android chiede a lui e risponde UserLocked`() = runBlocking {
    users.setUserUnlocked(false)
    // Il Keystore di Android vero non c'è sulla JVM: se la cassaforte arrivasse a chiederlo, l'errore sarebbe un altro.
    val vault = FluidVault.create(dir = File(ce, "fluid-vault/android"), keystore = AndroidVaultKeystore(app), labels = VaultLabels())
    val failure = failureOf { vault.section().values.getString("nota") }
    assertTrue("atteso UserLocked, è $failure", failure.isUserLocked())
  }

  @Test fun `FluidVault get da bloccato risponde UserLocked`() = runBlocking {
    users.setUserUnlocked(false)
    val vault = FluidVault.get(app, name = "k08-get")
    val failure = failureOf { vault.section().values.putString("nota", "sintetica") }
    assertTrue("atteso UserLocked, è $failure", failure.isUserLocked())
  }

  @Test fun `FluidVault get e section da bloccato non toccano la memoria normale`() {
    users.setUserUnlocked(false)
    app.armed = true
    try {
      FluidVault.get(app, name = "k08-disco").section()
    } finally {
      app.armed = false
    }
    assertEquals(emptyList<String>(), app.touched.toList())
  }

  /** Un DataStore tipizzato di una riga di testo: la strada di `dataStore(…)`, non delle Preferences. */
  private object Line : Serializer<String> {
    override val defaultValue: String = "di serie"
    override suspend fun readFrom(input: InputStream): String = input.readBytes().toString(Charsets.UTF_8)
    override suspend fun writeTo(t: String, output: OutputStream) = output.write(t.toByteArray(Charsets.UTF_8))
  }

  @Test fun `un DataStore tipizzato da bloccato non da' il valore di serie, e dopo lo sblocco ha i dati`() = runBlocking {
    val job = SupervisorJob()
    val first = vaultWithoutContext().section().dataStore("riga", Line, scope = CoroutineScope(Dispatchers.IO + job))
    first.updateData { "sintetica" }
    job.cancel()
    job.join()
    val created = keystore.created
    val deleted = keystore.deleted

    restartLocked()
    val store = vaultWithoutContext().section().dataStore("riga", Line)
    val read = try {
      store.data.first()
    } catch (e: Exception) {
      null
    }
    assertEquals("da bloccato nessun valore, nemmeno quello di serie", null, read)
    assertEquals(created, keystore.created)
    assertEquals(deleted, keystore.deleted)

    firstUnlock()
    assertEquals("sintetica", store.data.first())
  }
}
