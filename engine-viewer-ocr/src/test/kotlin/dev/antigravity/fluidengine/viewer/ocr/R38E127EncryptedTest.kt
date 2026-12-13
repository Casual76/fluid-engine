package dev.antigravity.fluidengine.viewer.ocr

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · E-127 · **La trappola del piano:** con «Leggi testo» nell'app, l'app non riceve il PDF ma `LiveTextRichPages`, che
 * fino alla R37 inoltrava solo `locked` e `unlock`. Il membro nuovo `encrypted` va inoltrato anche lì, o l'app lo perde
 * proprio coi PDF che hanno l'OCR. La parte del PDF vero sta in `engine-viewer-pdf` (`R38E127EncryptedTest` di quel modulo).
 *
 * Rossa sulla base `cf4862a0` per compilazione (`encrypted` non c'era).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E127EncryptedTest {

  /** Un PDF cifrato col testo vero, finto: chiuso finché non si sblocca, cifrato per sempre. */
  private class Encrypted : FluidPageSource, FluidPageText, FluidPagePassword {
    override val count: Int get() = if (locked) 0 else 2
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize) = ImageBitmap(target.width, target.height)
    override suspend fun pageText(index: Int) = FluidPageTextLayout("", FloatArray(0))
    override var locked by mutableStateOf(true)
    override val encrypted: Boolean get() = true
    override suspend fun unlock(password: String): Boolean { locked = false; return true }
  }

  @Test fun `l'involucro di Leggi testo inoltra encrypted, prima e dopo lo sblocco`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val file = FluidViewerFile(Uri.parse("content://prova/cifrato.pdf"), "cifrato.pdf", "application/pdf", 10L, 1L)
    val decorated = FluidLiveTextExtension().decorate(context, file, FluidViewerContent.Pages(Encrypted()))
    val source = (decorated as FluidViewerContent.Pages).source
    assertTrue("è l'involucro col testo vero", source is LiveTextRichPages)
    val lock = source as FluidPagePassword
    assertTrue(lock.locked)
    assertTrue(lock.encrypted)
    assertTrue(lock.unlock("sintetica"))
    assertFalse(lock.locked)
    assertTrue("cifrato anche dopo lo sblocco", lock.encrypted)
  }
}
