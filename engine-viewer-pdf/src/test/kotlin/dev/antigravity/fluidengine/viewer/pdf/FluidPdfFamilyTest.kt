package dev.antigravity.fluidengine.viewer.pdf

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.viewer.FluidViewerPreset
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import dev.antigravity.fluidengine.viewer.FluidViewerType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

/**
 * F8.31 · La famiglia «pdf» nel registro: si trova da sola, passa davanti al `PdfRenderer` di serie, e dove il motore
 * isolato non c'è (qui, la JVM) lascia i PDF al preset di serie, come prima del modulo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FluidPdfFamilyTest {

  @Test
  fun `the pdf family is found by itself and goes before the built-in PdfRenderer`() {
    val family = FluidViewerRegistry.families.single { it.id == "pdf" }
    assertTrue(family is FluidPdfFamily)
    val type = family.types.single()
    assertEquals(10, type.priority)
    assertEquals(FluidViewerPreset.Pages, type.preset)
    assertEquals(FluidFileKind.Pdf, type.kind)
    val resolved = FluidViewerType.of("application/pdf", "relazione.pdf")
    assertEquals("pdf", resolved.family)
    assertEquals(FluidViewerPreset.Pages, resolved.preset)
  }

  /** Un PDF in memoria; il descrittore lo chiede solo chi lo apre davvero (qui il preset di serie, che lo trova illeggibile). */
  private class MemoryPdf(private val bytes: ByteArray) : FluidViewerSource {
    var seekableCalls = 0
    override val name = "relazione.pdf"
    override val mimeType = "application/pdf"
    override suspend fun open(): InputStream = ByteArrayInputStream(bytes)
    override suspend fun seekable(): ParcelFileDescriptor {
      seekableCalls++
      throw FluidViewerException(FluidViewerFailure.Unreadable, "solo una prova sulla JVM")
    }
  }

  @Test
  fun `where the isolated engine is missing the family steps aside and the built-in preset opens the pdf`() = runBlocking {
    assertTrue("sulla JVM il motore isolato non c'è", !FluidPdfIsolation.engineAvailable)
    val source = MemoryPdf(File("src/androidTest/assets/rotto.pdf").readBytes())
    FluidViewerRegistry.open(ApplicationProvider.getApplicationContext(), source).use {
      // La famiglia si è fatta da parte senza chiedere il descrittore; il preset di serie ha provato e dato il suo motivo.
      assertTrue(source.seekableCalls >= 1)
      assertEquals(FluidViewerFailure.Unreadable, it.failure?.failure)
      assertEquals("senza la frase della famiglia", null, it.failure?.notice)
    }
  }
}
