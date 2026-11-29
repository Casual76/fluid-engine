package dev.antigravity.fluidengine.viewer.pdf

import android.os.Parcel
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.31 · Il protocollo fra l'app e il processo isolato: ogni risposta torna uguale com'è partita, e una risposta fuori
 * misura (un processo preso da un PDF ostile può scrivere quello che vuole) non diventa mai un oggetto: si rifiuta.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PdfProtocolTest {

  private fun <T> roundTrip(write: (Parcel) -> Unit, read: (Parcel) -> T): T {
    val p = Parcel.obtain()
    try {
      write(p)
      p.setDataPosition(0)
      return read(p)
    } finally {
      p.recycle()
    }
  }

  @Test
  fun `text, links, outline, matches and properties come back the same`() {
    val text = FluidPageTextLayout("Ciao 🌍", FloatArray(7 * 4) { i -> (i % 4) * 0.1f + 0.05f })
    val back = roundTrip({ PdfProtocol.writeText(it, text) }) { PdfProtocol.readText(it) }
    assertEquals(text.text, back.text)
    for (i in text.text.indices) assertEquals(text.box(i), back.box(i))

    val links = listOf(FluidPageLink(Rect(0.1f, 0.2f, 0.3f, 0.25f), page = 2),
      FluidPageLink(Rect(0.1f, 0.3f, 0.4f, 0.35f), uri = "https://www.esempio.it/prova"),
      FluidPageLink(Rect(0f, 0f, 1f, 1f), page = 0, top = 0.5f))
    assertEquals(links, roundTrip({ PdfProtocol.writeLinks(it, links) }) { PdfProtocol.readLinks(it) })

    val outline = listOf(FluidPageOutlineItem("Introduzione", 0),
      FluidPageOutlineItem("Moduli", 1, listOf(FluidPageOutlineItem("Campo nome", 1))), FluidPageOutlineItem("Senza pagina", null))
    assertEquals(outline, roundTrip({ PdfProtocol.writeOutline(it, outline) }) { PdfProtocol.readOutline(it) })

    val matches = listOf(FluidViewerPageMatch(0, listOf(Rect(0.1f, 0.1f, 0.2f, 0.12f))), FluidViewerPageMatch(4, emptyList()))
    assertEquals(matches, roundTrip({ PdfProtocol.writeMatches(it, matches) }) { PdfProtocol.readMatches(it) })

    val props = FluidPdfProperties(5, "1.7", "Relazione", "Fluid Engine", null, "prova", "genera", "Fluid", 1L, null, true, false)
    assertEquals(props, roundTrip({ PdfProtocol.writeProperties(it, props) }) { PdfProtocol.readProperties(it) })
  }

  @Test
  fun `answers out of measure are refused, never turned into objects`() {
    fun refused(what: String, write: (Parcel) -> Unit, read: (Parcel) -> Any?) {
      try {
        roundTrip(write, read)
        fail("$what: doveva essere rifiutata")
      } catch (_: IllegalArgumentException) {
      }
    }
    refused("collegamenti negativi", { it.writeInt(-1) }) { PdfProtocol.readLinks(it) }
    refused("troppi collegamenti", { it.writeInt(PdfProtocol.MaxLinks + 1) }) { PdfProtocol.readLinks(it) }
    refused("indice enorme", { it.writeInt(Int.MAX_VALUE) }) { PdfProtocol.readOutline(it) }
    refused("indice troppo profondo", { it.writeInt(1); it.writeInt(PdfProtocol.MaxOutlineDepth); it.writeString("x"); it.writeInt(0) }) {
      PdfProtocol.readOutline(it)
    }
    refused("riquadri che non tornano col testo", { it.writeString("abc"); it.writeFloatArray(FloatArray(4)) }) { PdfProtocol.readText(it) }
    refused("una pagina negativa", { it.writeInt(1); it.writeInt(-3); it.writeInt(0) }) { PdfProtocol.readMatches(it) }
    refused("un riquadro infinito", { it.writeInt(1); it.writeInt(0); it.writeInt(1)
      it.writeFloat(Float.NaN); it.writeFloat(0f); it.writeFloat(1f); it.writeFloat(1f) }) { PdfProtocol.readMatches(it) }
    refused("pagine negative", { it.writeInt(-5) }) { PdfProtocol.readProperties(it) }
  }

  @Test
  fun `coordinates outside the page are brought back inside, and an empty uri stays empty`() {
    val back = roundTrip({ p ->
      p.writeInt(1)
      p.writeFloat(-2f); p.writeFloat(0.5f); p.writeFloat(9f); p.writeFloat(0.6f)
      p.writeInt(-1); p.writeFloat(Float.NaN); p.writeString(null)
    }) { PdfProtocol.readLinks(it) }.single()
    assertEquals(Rect(0f, 0.5f, 1f, 0.6f), back.bounds)
    assertNull(back.page)
    assertNull(back.uri)
    val text = roundTrip({ it.writeString("a"); it.writeFloatArray(floatArrayOf(Float.POSITIVE_INFINITY, -1f, 2f, 0.5f)) }) {
      PdfProtocol.readText(it)
    }
    assertTrue("un valore infinito diventa zero, gli altri si tengono nella pagina", text.box(0) == Rect(0f, 0f, 1f, 0.5f))
  }
}
