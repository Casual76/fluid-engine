package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R6-C3 (review R6 W3, Opus 2; il rischio di M4) · Dopo un cambio di pagina (o il passo laterale fra le schede) il vetro
 * della pagina arrivata si era disegnato l'ultima volta col tetto del movimento, la lente a un quarto. Il tetto
 * (`RouteMotionSignals.glassQuality`) è una scadenza letta sull'orologio, non uno stato: quando scadeva nessun disegno si
 * rifaceva, e la lente restava sottile finché qualcos'altro non ridisegnava il vetro, poi tornava intera in un fotogramma.
 *
 * Qui un «disegno» legge [FluidGlassQuality.level] come lo legge il vetro (osservando gli stati che legge), il tetto è un
 * campo semplice come la scadenza vera, e i timbri del movimento sono un contatore come `RouteMotionSignals.stamps`. Si
 * guarda cosa ridisegna il disegno dopo che il movimento finisce: deve risalire con la rampa della posa
 * ([FluidGlassQuality.onSettled]), un fotogramma alla volta, fino al pieno. Sulla base `32305f9` (senza i timbri) la prova
 * dà 0,25 per sempre.
 */
class R6c3RouteCeilingTest {
  private class Drawn(private val quality: FluidGlassQuality) {
    private val observer = SnapshotStateObserver { it() }
    private var invalid = true
    var value = Float.NaN
      private set
    var draws = 0
      private set

    init {
      observer.start()
    }

    /** Il disegno: rifatto solo se uno stato che ha letto è cambiato, come in Compose. */
    fun drawIfInvalid() {
      Snapshot.sendApplyNotifications()
      if (!invalid) return
      invalid = false
      draws++
      observer.observeReads(Unit, { invalid = true }) { value = quality.level }
    }

    fun stop() = observer.stop()
  }

  private class Scene {
    val clock = BroadcastFrameClock()
    val scope = CoroutineScope(clock + Dispatchers.Unconfined)
    // Il tetto delle pagine in movimento: una scadenza, non uno stato (come `RouteMotionSignals.glassRelaxAt`).
    var ceiling = FluidGlassQuality.ScrollingFloor
    var stamps = 0L
    val quality = FluidGlassQuality { ceiling }.also {
      it.settleScope = scope
      it.routeStamps = { stamps }
    }
    val drawn = Drawn(quality)
    var time = 0L

    fun frame() {
      time += 16_666_667L
      clock.sendFrame(time)
      drawn.drawIfInvalid()
    }

    fun close() {
      drawn.stop()
      scope.cancel()
    }
  }

  @Test fun `finito il movimento fra pagine la lente risale con la rampa e non resta a un quarto`() {
    val s = Scene()
    try {
      // La pagina arriva: il suo vetro si disegna mentre due pagine si muovono, e chi si muove timbra a ogni fotogramma.
      s.drawn.drawIfInvalid()
      assertEquals("durante il movimento la lente è al pavimento", FluidGlassQuality.ScrollingFloor, s.drawn.value, 0.0001f)
      repeat(16) { s.stamps++; s.frame() }
      assertEquals(FluidGlassQuality.ScrollingFloor, s.drawn.value, 0.0001f)
      // Nessuno timbra più; la scadenza sull'orologio passa due fotogrammi dopo (40 ms). Niente lo dice al vetro.
      val seen = ArrayList<Float>()
      repeat(100) { i ->
        if (i == 2) s.ceiling = 1f
        s.frame()
        seen += s.drawn.value
      }
      val text = seen.joinToString { "%.3f".format(java.util.Locale.ROOT, it) }
      println("R6-C3 · la lente dopo il cambio di pagina: $text (disegni ${s.drawn.draws})")
      // Prima: 0,25 per sempre (nessun disegno), poi 1 in un fotogramma al primo disegno di qualcun altro.
      assertEquals("la lente torna intera: $text", 1f, seen.last(), 0.0001f)
      var previous = FluidGlassQuality.ScrollingFloor
      for (v in seen) {
        assertTrue("la lente non scende mentre risale: $text", v >= previous - 0.0001f)
        assertTrue("al più il 12% della distanza per fotogramma, niente salto: $text", v - previous <= 0.12f * (1f - previous) + 0.006f)
        previous = v
      }
      val ramp = seen.indexOfFirst { it >= 1f }
      assertTrue("dal pavimento al pieno in 30–55 fotogrammi, come la posa: $ramp", ramp in 30..55)
      assertFalse("a rampa finita nessuno chiede fotogrammi", s.clock.hasAwaiters)

      // Un movimento nuovo riporta giù subito.
      s.ceiling = FluidGlassQuality.ScrollingFloor
      s.stamps++
      s.frame()
      assertEquals("un nuovo movimento scende subito", FluidGlassQuality.ScrollingFloor, s.quality.level, 0.0001f)
    } finally {
      s.close()
    }
  }

  @Test fun `con l'orologio di sistema fermo l'attesa finisce e la composizione torna a riposo`() {
    // Le prove Robolectric non fanno andare avanti l'orologio di sistema coi fotogrammi: il tetto resta giù. La prima
    // versione di R6-C3 aspettava il tetto fotogramma per fotogramma, e `M5GalleryTabsTest` non andava mai a riposo.
    val s = Scene()
    try {
      s.drawn.drawIfInvalid()
      repeat(8) { s.stamps++; s.frame() }
      repeat(30) { s.frame() }
      assertFalse("niente fotogrammi chiesti per sempre", s.clock.hasAwaiters)
      assertEquals("il tetto vale com'è", FluidGlassQuality.ScrollingFloor, s.quality.level, 0.0001f)
    } finally {
      s.close()
    }
  }
}
