package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.viewer.viewerPrintCloseQuietly
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · M-145a e M-145b (Pampa Mail): la parte pura. La prova col dito vero (`performTouchInput`) dentro un host spostato
 * in basso sta nel modulo `sample` (`R36M145MenuHitTestTest`).
 */
class R36M145Test {

  @Test
  fun `M-145a con l'host alla radice il pannello resta com'e'`() {
    val panel = Rect(24f, 180f, 284f, 380f)
    assertSame(panel, fluidMenuPanelInRoot(panel, Offset.Zero))
  }

  @Test
  fun `M-145a dentro un foglio il pannello passa in pixel della radice come il dito`() {
    // Host a 110 px dal bordo della finestra (un `ViewerSheet`): il pannello risolto a 70 px nell'host sta a 180 px nella
    // radice, dove `FluidGlassMenuPanel` scrive la geometria e dove `fluidMenuPointerArea` porta il tocco.
    val local = Rect(24f, 70f, 284f, 270f)
    val root = fluidMenuPanelInRoot(local, Offset(0f, 110f))
    assertEquals(Rect(24f, 180f, 284f, 380f), root)
    // Il punto del dito a riposo si riporta sul centro del pannello in radice: con la mappa identita' resta dov'e'.
    val pointer = Offset(150f, 230f)
    assertEquals(pointer, fluidMenuPointerAtRest(pointer, root, FluidMenuContentMap.Identity))
  }

  /** Un documento come `PdfDocument`: `close()` con una pagina aperta lancia `IllegalStateException`. */
  private class StrictDocument {
    val events = mutableListOf<String>()
    var open: String? = null

    fun startPage(name: String): String {
      check(open == null) { "pagina gia' aperta" }
      open = name
      events += "start:$name"
      return name
    }

    fun finishPage(page: String) {
      check(open == page) { "pagina non aperta" }
      open = null
      events += "finish:$page"
    }

    fun close() {
      check(open == null) { "current page not finished!" }
      events += "close"
    }
  }

  @Test
  fun `M-145b stampa annullata a meta' del disegno chiude la pagina aperta e poi il documento senza lanciare`() {
    val document = StrictDocument()
    val page = document.startPage("p0")
    // L'annullo arriva durante `source.render`: la pagina resta aperta e il `finally` deve chiudere pulito.
    viewerPrintCloseQuietly({ document.finishPage(page) }, document::close)
    assertEquals(listOf("start:p0", "finish:p0", "close"), document.events)
  }

  @Test
  fun `M-145b senza pagina aperta chiude soltanto il documento`() {
    val document = StrictDocument()
    viewerPrintCloseQuietly(null, document::close)
    assertEquals(listOf("close"), document.events)
  }

  @Test
  fun `M-145b un errore di chiusura non esce mai dal finally`() {
    var closed = 0
    viewerPrintCloseQuietly(
      finishOpenPage = { throw IllegalStateException("gia' finita") },
      close = {
        closed++
        throw IllegalStateException("current page not finished!")
      },
    )
    assertTrue("si prova a chiudere anche se la pagina non si finisce", closed == 1)
  }
}
