package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import java.util.Collections
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · E-138 di Pampa Archive · **«Leggi testo» per visore.** `FluidLiveText.enabled` è dell'app intera: un secondo
 * visore (la cartella sicura in finestre affiancate) non poteva spegnerlo per sé senza spegnerlo all'altro. Con
 * `FluidViewerOptions(extensions = false)` (per visore, o per file con `optionsFor`) le estensioni non decorano i file di
 * quel visore; l'altro visore le tiene.
 *
 * E-125, il lato di `engine-viewer`: `FluidViewerFiles.ocrText(index)` chiede il testo riconosciuto alle estensioni
 * ([FluidViewerExtension.recognizedText]); con le estensioni spente non c'è.
 *
 * Rossa sulla base `cf4862a0` per compilazione (`extensions`, `ocrText`, `recognizedText` non c'erano).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E138ExtensionsTest {
  @get:Rule val compose = createComposeRule()

  /** Un'estensione che segna le pagine che decora e ne dà un testo sintetico. */
  private class Marking : FluidViewerExtension {
    override val id = "r38-segno"
    val decorated: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val marked = Collections.synchronizedSet(mutableSetOf<FluidViewerContent>())

    override fun decorate(context: Context, file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent {
      decorated += file.name
      return FluidViewerContent.Custom {}.also { marked += it }
    }

    override fun recognizedText(file: FluidViewerFile, content: FluidViewerContent): FluidPdfTextSource? =
      if (content in marked) object : FluidPdfTextSource {
        override val pageCount = 1
        override suspend fun pageText(page: Int) = "riconosciuto in ${file.name}"
      } else null
  }

  private val extension = Marking()

  @After fun reset() = FluidViewerExtensions.uninstall(extension.id)

  private fun pdf(name: String) = FluidViewerFile(Uri.parse("content://prova/$name"), name, "application/pdf", 10L, 1L)

  @Test fun `due visori - quello con extensions falso non decora, l'altro si'`() {
    FluidViewerExtensions.install(extension)
    val first = pdf("scansione.pdf")
    val second = pdf("cassaforte.pdf")
    var open: FluidViewerFiles? = null
    var sealed: FluidViewerFiles? = null
    compose.setContent {
      open = rememberFluidViewerFiles(listOf(first))
      sealed = rememberFluidViewerFiles(listOf(second), options = FluidViewerOptions(extensions = false))
    }
    compose.runOnIdle {
      val decorated = open!!.content(0)
      val plain = sealed!!.content(0)
      assertTrue("il primo visore decora", decorated in extension.marked)
      assertTrue("il secondo no", plain !in extension.marked)
      assertEquals(listOf("scansione.pdf"), extension.decorated.toList())
    }
  }

  @Test fun `per file con optionsFor - solo il file scelto resta senza estensioni`() {
    FluidViewerExtensions.install(extension)
    val files = listOf(pdf("uno.pdf"), pdf("due.pdf"))
    var state: FluidViewerFiles? = null
    compose.setContent {
      state = rememberFluidViewerFiles(files, window = 2,
        optionsFor = { file -> if (file.name == "due.pdf") FluidViewerOptions(extensions = false) else null })
    }
    compose.runOnIdle {
      state!!.content(0)
      state!!.content(1)
      assertEquals(listOf("uno.pdf"), extension.decorated.toList())
    }
  }

  @Test fun `E-125 - ocrText da' il testo dell'estensione, e niente con le estensioni spente`() = runBlocking {
    FluidViewerExtensions.install(extension)
    var open: FluidViewerFiles? = null
    var off: FluidViewerFiles? = null
    compose.setContent {
      open = rememberFluidViewerFiles(listOf(pdf("scansione.pdf")))
      off = rememberFluidViewerFiles(listOf(pdf("scansione.pdf")), options = FluidViewerOptions(extensions = false))
    }
    val text = compose.runOnIdle {
      open!!.content(0)
      off!!.content(0)
      assertNull("spente: niente testo riconosciuto", off!!.ocrText(0))
      assertNull("una pagina mai chiesta: niente", open!!.ocrText(5))
      open!!.ocrText(0)
    }
    assertNotNull(text)
    assertEquals("riconosciuto in scansione.pdf", text!!.pageText(1))
    val result = FluidViewerText.pdf(text, maxChars = 200)
    assertEquals("[Pagina 1]\nriconosciuto in scansione.pdf", result.text)
  }

  @Test fun `senza estensioni ocrText e' null e il contenuto e' quello di serie`() {
    var state: FluidViewerFiles? = null
    compose.setContent { state = rememberFluidViewerFiles(listOf(pdf("solo.pdf"))) }
    compose.runOnIdle {
      val content = state!!.content(0)
      assertSame(content, state!!.content(0))
      assertNull(state!!.ocrText(0))
    }
  }
}
