package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

/**
 * F8.116 (FY-52 di Fluidify) · La voce del modale tiene **l'ultima** funzione che il portale le scrive, anche quando per
 * Kotlin è «uguale» alla precedente. Due riferimenti alla stessa funzione locale (`onDismissRequest = ::closeViewer`, come
 * nel Wrapped di Fluidify) sono uguali anche se catturano valori diversi: con l'uguaglianza di serie di `mutableStateOf`
 * la voce teneva la funzione della prima composizione, e Indietro chiamava una chiusura scaduta.
 */
class F8p116ModalEntryCallbacksTest {
  private fun closer(opening: Any, calls: MutableList<Any>): () -> Unit {
    fun closeViewer() {
      calls += opening
    }
    return ::closeViewer
  }

  private fun originOf(rect: Rect): () -> Rect? {
    fun anchor(): Rect = rect
    return ::anchor
  }

  @Test fun `la chiusura scritta per ultima e' quella che Indietro chiama`() {
    val calls = mutableListOf<Any>()
    val first = Any()
    val second = Any()
    val old = closer(first, calls)
    val new = closer(second, calls)
    // Il caso di Fluidify: per Kotlin le due chiusure sono uguali, ma non sono la stessa.
    assertEquals(old, new)
    assertNotSame(old, new)

    val entry = FluidGlassModalEntry()
    entry.onDismissRequest = old
    entry.onDismissRequest = new
    entry.onDismissRequest()
    assertEquals("chiama la chiusura dell'apertura di adesso", listOf(second), calls)
  }

  @Test fun `anche l'origine scritta per ultima resta`() {
    val near = Rect(0f, 0f, 10f, 10f)
    val far = Rect(100f, 100f, 110f, 110f)
    val old = originOf(near)
    val new = originOf(far)
    assertEquals(old, new)

    val entry = FluidGlassModalEntry()
    entry.origin = old
    entry.origin = new
    assertEquals(far, entry.origin())
  }

  @Test fun `la stessa funzione riscritta non cambia niente`() {
    val calls = mutableListOf<Any>()
    val only = closer(Unit, calls)
    val entry = FluidGlassModalEntry()
    entry.onDismissRequest = only
    entry.onDismissRequest = only
    entry.onDismissRequest()
    assertEquals(listOf<Any>(Unit), calls)
  }
}
