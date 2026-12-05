package dev.antigravity.fluidengine.diagnostics

import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R7-C2 · `FluidLogFailure.describe`: un'eccezione per il registro di Android senza nessun messaggio. Nella riga restano i
 * nomi delle classi della catena di cause e il punto dove è nata l'ultima (codice, non dati); i messaggi di ogni causa, dove
 * stanno i percorsi, gli indirizzi e le coordinate, non ci sono.
 */
class FluidLogFailureTest {
  private val path = "/storage/emulated/0/Download/Mario Rossi - contratto.mp4"

  private class Wrapper(message: String, cause: Throwable?) : RuntimeException(message, cause)

  @Test
  fun `un'eccezione sola dice la classe e il punto, non il messaggio`() {
    val line = FluidLogFailure.describe(IllegalStateException("la camera 43.76956, 11.25581 è rifiutata"))
    assertTrue(line, line.startsWith("IllegalStateException (in FluidLogFailureTest."))
    assertFalse(line, line.contains("43.76956"))
    assertFalse(line, line.contains("rifiutata"))
  }

  @Test
  fun `la catena di cause ha i nomi delle classi dalla prima all'ultima e nessun messaggio`() {
    val cause = FileNotFoundException("$path: open failed: ENOENT (No such file or directory)")
    val line = FluidLogFailure.describe(Wrapper("Impossibile aprire $path", IOException("Source error", cause)))
    assertTrue(line, line.startsWith("FluidLogFailureTest\$Wrapper ← IOException ← FileNotFoundException (in FluidLogFailureTest."))
    for (secret in listOf("Mario", "Rossi", "contratto", "/storage", "Download", "ENOENT", "Source error", "Impossibile")) {
      assertFalse("«$secret» in: $line", line.contains(secret))
    }
  }

  @Test
  fun `il punto è quello dell'ultima causa`() {
    fun deep(): Throwable = FileNotFoundException("x")
    val line = FluidLogFailure.describe(RuntimeException("a", deep()))
    // `deep` è una funzione locale: il suo nome compare nel punto dove nasce la causa, non quello dell'involucro.
    assertTrue(line, line.contains("(in FluidLogFailureTest."))
    assertTrue(line, line.startsWith("RuntimeException ← FileNotFoundException"))
  }

  @Test
  fun `una catena lunga si ferma e lo dice`() {
    var error: Throwable = RuntimeException("fondo")
    repeat(10) { error = RuntimeException("livello $it", error) }
    val line = FluidLogFailure.describe(error)
    assertEquals(FluidLogFailure.MaxCauses, line.substringBefore(" (in ").removeSuffix(" ←…").split(" ← ").size)
    assertTrue(line, line.contains(" ←… (in "))
    assertFalse(line, line.contains("livello"))
    assertFalse(line, line.contains("fondo"))
  }

  @Test
  fun `una catena che gira su se stessa si ferma alla prima ripetizione`() {
    val first = RuntimeException("uno")
    val second = IOException("due")
    first.initCause(second)
    second.initCause(first)
    val line = FluidLogFailure.describe(first)
    assertTrue(line, line.startsWith("RuntimeException ← IOException"))
    assertFalse(line, line.contains("←…"))
    assertEquals(2, line.substringBefore(" (in ").split(" ← ").size)
  }

  @Test
  fun `senza traccia resta la sola catena`() {
    val error = RuntimeException("senza punto")
    error.stackTrace = emptyArray()
    assertEquals("RuntimeException", FluidLogFailure.describe(error))
  }
}
