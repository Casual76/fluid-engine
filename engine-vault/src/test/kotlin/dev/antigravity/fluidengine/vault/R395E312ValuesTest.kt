package dev.antigravity.fluidengine.vault

import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · E-312 · Una scrittura dei valori che non riesce non cambia niente, nemmeno in memoria. Prima la modifica restava
 * lì: dopo un `clear()` fallito la prima password scritta salvava un file con **solo quella**, e le altre erano perse anche
 * se la persona aveva visto un errore.
 *
 * Il disco che rifiuta è una cartella al posto del file provvisorio. Solo dati finti.
 */
class R395E312ValuesTest {
  @get:Rule val tmp = TemporaryFolder()

  private val keys = MemoryVaultKeystore(clock = { 1_000L })
  private val dir: File by lazy { tmp.newFolder("cassaforte") }

  private fun values(): VaultValues =
    FluidVault.create(dir = dir, keystore = keys, labels = VaultLabels(), clock = { 1_000L }).section("note").values

  private suspend fun fullDisk(block: suspend () -> Unit) {
    val obstacle = File(dir, "note/.values.fv.tmp")
    assertTrue(obstacle.mkdir())
    val e = try {
      block()
      null
    } catch (e: Exception) {
      e
    }
    assertTrue("la scrittura deve dire che non è riuscita, è $e", e is IOException)
    assertTrue(obstacle.delete())
  }

  private suspend fun VaultValues.fill() {
    putString("banca", "Gardenia")
    putString("posta", "Ortensia")
  }

  @Test fun `togliere tutto e non riuscirci non perde le altre password`() = runBlocking {
    val values = values().apply { fill() }
    fullDisk { values.clear() }
    assertEquals(setOf("banca", "posta"), values.keys())
    values.putString("nuova", "Camelia")
    val reopened = values()
    assertEquals(setOf("banca", "posta", "nuova"), reopened.keys())
    assertEquals("Gardenia", reopened.getString("banca"))
    assertEquals("Ortensia", reopened.getString("posta"))
  }

  @Test fun `un valore non scritto non si vede, e non entra con la scrittura dopo`() = runBlocking {
    val values = values().apply { fill() }
    fullDisk { values.putString("banca", "sbagliata") }
    fullDisk { values.putString("mai", "scritta") }
    fullDisk { values.remove("posta") }
    assertEquals("Gardenia", values.getString("banca"))
    assertEquals("Ortensia", values.getString("posta"))
    assertNull(values.getString("mai"))
    values.putString("nuova", "Camelia")
    val reopened = values()
    assertEquals("Gardenia", reopened.getString("banca"))
    assertEquals("Ortensia", reopened.getString("posta"))
    assertNull(reopened.getString("mai"))
  }

  /** Lo scambio finale: prima, se non riusciva, il ripiego toglieva il file buono e poi riprovava. */
  @Test fun `se lo scambio non riesce resta il file di prima`() {
    val target = File(tmp.root, "scheda.fv").apply { writeText("quella buona") }
    val temp = tmp.newFolder("nuovo") // una cartella non può prendere il posto di un file
    val e = runCatching { VaultSection.moveIntoPlace(temp, target) }.exceptionOrNull()
    assertTrue("si dice: $e", e is IOException)
    assertEquals("quella buona", target.readText())
  }

  @Test fun `solo una scrittura riuscita avvisa chi guarda`() = runBlocking {
    val values = values().apply { fill() }
    val before = values.changed.first()
    fullDisk { values.putString("banca", "sbagliata") }
    assertEquals(before, values.changed.first())
    values.putString("banca", "Camelia")
    assertEquals(before + 1, values.changed.first())
    assertEquals("Camelia", values.getString("banca"))
  }

  @Test fun `i byte letti prima restano di chi li ha chiesti`() = runBlocking {
    val values = values().apply { fill() }
    val held = values.getBytes("banca")!!
    values.putString("banca", "Camelia")
    values.clear()
    assertArrayEquals("Gardenia".toByteArray(), held)
  }
}
