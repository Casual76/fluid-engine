package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.util.Base64
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * R7 · La miniatura dello screenshot non tiene aperto il PNG (il lotto dell'unione R7,
 * `F8p24OriginalScreenshotsR4Test.segnaCancellaLaCopiaDiLavoroSostituita`: «la copia di lavoro è ancora sul disco»).
 *
 * `BitmapFactory.decodeFile` di Android 15 apre il file con `IoBridge.open`; in Robolectric quell'apertura è un
 * `RandomAccessFile` e la chiusura non fa niente, così il file resta aperto fino al prossimo giro del garbage collector.
 * Su Windows un file aperto non si sposta e non si cancella: lo screenshot sostituito da «Segna» restava sul disco, o
 * no, secondo quando la JVM faceva pulizia. Sul telefono il file si chiude e Linux cancella anche un file aperto: la
 * prova cade solo su Windows (dove girano i lotti), e lì è rossa sul codice di prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidFeedbackR7Test {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @After
  fun tearDown() {
    FluidFeedbackFile.workDir(context).deleteRecursively()
  }

  @Test
  fun laMiniaturaNonTieneApertoIlPng() {
    val dir = FluidFeedbackFile.workDir(context)
    // PNG ciano 12 × 8 (lo stesso di F8p24OriginalScreenshotsR4Test).
    val png = Base64.getDecoder().decode(
      "iVBORw0KGgoAAAANSUhEUgAAAAwAAAAICAYAAADN5B7xAAAAGklEQVR4nGNk+P//PwMJgIkUxSAwqoGBCAAAmHUDDYQT9Y0AAAAASUVORK5CYII=",
    )
    val file = File(dir, "miniatura.png").apply { writeBytes(png) }
    assertNotNull("la miniatura si legge", FluidFeedbackFile.loadScreenshot(file))
    val moved = File(dir, "miniatura-spostata.png")
    assertTrue("il PNG della miniatura è ancora aperto", file.renameTo(moved))
    assertTrue("il PNG spostato non si cancella", moved.delete())
  }
}
