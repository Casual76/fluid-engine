package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · i gesti del pacchetto C di Muse (`review/R4/smistamento-muse-b.md`), senza dito e senza Robolectric:
 * - 19: la ruota che perde voci mentre un lancio corre si posa sulla scelta, non nel vuoto;
 * - 23: una riga arrivata dentro l'intervallo della selezione trascinando prende la scelta del gesto.
 */
class R4MuseGesturesPureTest {

  /** L'aptica che non suona: le prove del moto non la ascoltano. */
  private object Silent : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) = Unit
  }

  /** Un orologio dei fotogrammi finto, a 60 Hz. */
  private class Frames {
    val clock = BroadcastFrameClock()
    val dispatcher = StandardTestDispatcher()
    val scope = CoroutineScope(dispatcher + clock + Job())
    private var nanos = 0L

    fun run(count: Int) {
      dispatcher.scheduler.runCurrent()
      repeat(count) {
        nanos += 16_666_667L
        clock.sendFrame(nanos)
        dispatcher.scheduler.runCurrent()
      }
    }
  }

  private fun column(count: Int, selected: Int) =
    FluidWheelColumn(count = count, selected = selected, onSelectedChange = {}, label = { it.toString() })

  // --- 19 · la ruota -----------------------------------------------------------------------------------------------

  @Test fun `una ruota che perde voci durante un lancio si posa sulla scelta, non nel vuoto`() {
    val frames = Frames()
    var c = column(count = 50, selected = 0)
    val driver = FluidWheelDriver(frames.scope, c)
    driver.update(c, rowPx = 64f, reducedMotion = false, haptics = Silent, enabled = true)
    driver.heightPx = 320f
    driver.follow(0)
    frames.run(2)
    // Il dito lancia la ruota verso il fondo: la posa calcolata al rilascio e' oltre la trentesima voce.
    driver.grab()
    driver.startDrag()
    driver.dragTo(0.5f, uptimeMillis = 0L, speed = 0f)
    driver.release(speed = 60f)
    frames.run(3)
    assertTrue("il lancio corre", driver.moving)
    // Arriva la lista filtrata dalla rete: 10 voci, e l'app ha gia' portato la scelta sull'ultima. Mentre la ruota corre
    // il cambio da fuori non la prende (e' il dito a muoverla).
    c = column(count = 10, selected = 9)
    driver.update(c, rowPx = 64f, reducedMotion = false, haptics = Silent, enabled = true)
    driver.follow(9)
    frames.run(600)
    assertFalse("la ruota e' ferma", driver.moving)
    // Prima restava ferma oltre l'ultima voce: la ruota era vuota finche' qualcosa non cambiava.
    assertEquals("la ruota mostra la scelta", 9f, driver.position, 1e-3f)
    assertEquals(9, driver.centred)
  }

  // --- 23 · la selezione trascinando -------------------------------------------------------------------------------

  private val rows = mutableListOf("a", "b", "c", "d", "e", "f", "g", "h")
  private val picked = HashSet<String>()

  private fun range(anchor: Int) = FluidDragSelectRange(
    anchor = anchor,
    adding = true,
    keyAt = { rows.getOrNull(it) },
    isSelected = { it in picked },
    setSelected = { key, on -> if (on) picked += key else picked -= key },
    count = { rows.size },
  )

  /** La lista si sposta sotto il dito (le righe sotto la nuova scendono di un posto): il dito ora e' su un'altra riga. */
  @Test fun `una riga arrivata dentro l'intervallo durante il gesto viene scelta anche lei`() {
    val r = range(1)
    r.extendTo(5)
    assertEquals(setOf("b", "c", "d", "e", "f"), picked)
    // Una foto sincronizzata mentre si sceglie entra in mezzo all'intervallo.
    rows.add(3, "nuova")
    // Il dito ora e' sopra la «e», al posto 5: la «f» esce e torna com'era.
    r.extendTo(5)
    assertEquals("prima la riga nuova restava spenta in mezzo alle scelte", setOf("b", "c", "nuova", "d", "e"), picked)
    // Indietro fin sopra la riga nuova: esce e torna com'era prima del gesto, spenta.
    r.extendTo(2)
    assertEquals(setOf("b", "c"), picked)
  }

  /** Il dito resta sulla stessa riga mentre la lista cambia: la riga nuova si prende al passo dopo, anche da fermo. */
  @Test fun `col dito fermo la riga nuova dentro l'intervallo si prende lo stesso`() {
    val r = range(1)
    r.extendTo(5)
    rows.add(3, "nuova")
    // La «f», sotto il dito, e' ora al posto 6.
    assertEquals(1, r.extendTo(6))
    assertEquals(setOf("b", "c", "nuova", "d", "e", "f"), picked)
    // Lo stesso posto un'altra volta non cambia piu' niente.
    assertEquals(0, r.extendTo(6))
    // Una riga che l'app ha spento da se' durante il gesto non si riaccende.
    picked -= "d"
    assertEquals(0, r.extendTo(6))
    assertFalse("d" in picked)
  }
}
