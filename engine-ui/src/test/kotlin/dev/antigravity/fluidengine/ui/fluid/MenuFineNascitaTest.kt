package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M6b · La fine della nascita dei menu, dopo il Tab S9 (`sessioni/movimento/m6/tablet.md`):
 *
 * 1. in scuro le voci di «Azione» e «Ordina» (il menu sopra la card colorata) nascevano scure e diventavano bianche fra ~0,9
 *    e ~1,5 s, a menu fermo: il pannello prendeva il lato chiaro del tasto (G1, la staffetta) e lo inseguiva in 1,5 s;
 * 2. a menu fermo le scritte si spostavano di una frazione di pixel tutte insieme in un fotogramma (~600–650 ms): la mappa
 *    delle voci seguiva il ritaglio della goccia fino a che si posava, poi saltava all'identita';
 * 3. il gruppo, «Altro» e il contestuale erano fermi del tutto oltre i tempi scelti (~650–690 ms invece di 550, ~760–775
 *    invece di 700): la sagoma chiesta si muoveva fino alla fine dell'orologio e la goccia si posava dopo.
 */
class MenuFineNascitaTest {

  // ---- 1. L'inchiostro del pannello nato da un tasto, sul tema scuro -------------------------------------------

  /** Una card chiara e colorata sotto il menu (la galleria, «Il tasto che si trasforma»). */
  private val bright = GlassBackdropStats(0.82f, 0.004f, 0f, 0.9f, 0.8f, 0.5f, 1f)

  private fun reading(stats: GlassBackdropStats) = GlassAdaptiveTarget(
    dark = stats.luminance < 0.45f, luminance = stats.luminance, smoothedLuminance = stats.luminance, texture = 0f,
    color = Color(stats.red, stats.green, stats.blue), measured = true,
  )

  private fun frames(untilMillis: Long, onFrame: (Long) -> Unit = {}, block: suspend CoroutineScope.(() -> Long) -> Unit) {
    val clock = BroadcastFrameClock()
    var t = 0L
    runBlocking(clock) {
      val job: Job = launch { block { t } }
      while (t <= untilMillis) {
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        onFrame(t)
        t += 16L
      }
      job.cancel()
    }
  }

  @Test
  fun inTheDarkThePanelBornFromALightButtonHasWhiteInkFromTheFirstFrame() {
    // Il tasto: un piccolo che gira, sul tema scuro sopra la card chiara: e' girato sul chiaro (inchiostro scuro).
    val button = GlassAdaptiveState()
    button.reset(darkSide = true, flipping = true, inking = true)
    frames(untilMillis = 100L) {
      button.follow(reading(bright), bright, darkSide = true, continuous = false)
      button.turn(button.wanted(reading(bright)), darkSide = true) { bright.luminance }
    }
    assertTrue("il tasto sopra la card chiara e' sul chiaro", !button.inkOnDark)

    // Il pannello del menu: un grande nato dal tasto. La sua sonda legge solo a ~0,9 s (a menu fermo, come sul Tab S9).
    val panel = GlassAdaptiveState()
    panel.reset(darkSide = true, flipping = false, inking = true)
    panel.adopt(button, continuous = true)
    val out = GlassAdaptiveMaterial()
    val ink = ArrayList<Pair<Long, Boolean>>()
    val side = ArrayList<Pair<Long, Float>>()
    ink += -1L to panel.inkOnDark
    frames(untilMillis = 1_600L, onFrame = { t ->
      ink += t to panel.inkOnDark
      side += t to panel.fill(out).darkness
    }) { now ->
      var target = GlassAdaptiveTarget.unmeasured(true)
      var stats: GlassBackdropStats? = null
      var follow = launch { panel.follow(target, stats, darkSide = true, continuous = true) }
      var turn: Job? = null
      var wanted = Int.MIN_VALUE
      var read = false
      while (true) {
        if (!read && now() >= 900L) {
          read = true
          target = reading(bright)
          stats = bright
          follow.cancel()
          follow = launch { panel.follow(target, stats, darkSide = true, continuous = true) }
        }
        val w = panel.wanted(target)
        if (w != wanted) {
          wanted = w
          turn?.cancel()
          turn = launch { panel.turn(w, darkSide = true) { bright.luminance } }
        }
        withFrameMillis { }
      }
    }
    for ((t, onDark) in ink) println("M6B inchiostro a $t ms: ${if (onDark) "chiaro (bianco)" else "scuro (nero)"}")
    val dark = ink.filter { !it.second }
    assertTrue("le voci nascono col bianco del pannello scuro e lo tengono: nere a ${dark.map { it.first }}", dark.isEmpty())
    // Il corpo continua dal lato del tasto e raggiunge lo scuro nella nascita del menu, non a menu fermo.
    val at350 = side.last { it.first <= 352L }.second
    println("M6B corpo a 0 ms ${side.first().second}, a 350 ms $at350, a 1600 ms ${side.last().second}")
    assertTrue("il corpo a 350 ms: $at350", at350 >= 0.95f)
    assertEquals("e ci resta", 1f, side.last().second, 0.01f)
  }

  @Test
  fun inTheDarkAPanelKeptReadyBeginsToDarkenOnlyWhenItIsBorn() {
    // Il menu tenuto pronto (F7.30): il pannello si compone alla pressione e resta parcheggiato, senza disegnarsi. Il suo corpo
    // non deve arrivare allo scuro prima di nascere (alla nascita sarebbe uno scatto dal tasto chiaro al menu scuro): parte
    // dal primo disegno, e da li' arriva in 300 ms.
    val button = GlassAdaptiveState()
    button.reset(darkSide = true, flipping = true, inking = true)
    frames(untilMillis = 100L) {
      button.follow(reading(bright), bright, darkSide = true, continuous = false)
      button.turn(button.wanted(reading(bright)), darkSide = true) { bright.luminance }
    }
    val panel = GlassAdaptiveState()
    panel.reset(darkSide = true, flipping = false, inking = true)
    panel.adopt(button, continuous = true)
    val out = GlassAdaptiveMaterial()
    var parked = Float.NaN
    var bornAt350 = Float.NaN
    frames(untilMillis = 1_000L, onFrame = { t ->
      // Parcheggiato fino a 400 ms: nessun disegno. Si legge il lato senza disegnare.
      if (t == 384L) parked = panel.sideNow
      if (t >= 400L) {
        val side = panel.fill(out).darkness
        if (t == 400L + 352L) bornAt350 = side
      }
    }) {
      panel.follow(GlassAdaptiveTarget.unmeasured(true), null, darkSide = true, continuous = true)
    }
    println("M6B tenuto pronto: lato parcheggiato a 384 ms $parked, 350 ms dopo la nascita $bornAt350")
    assertEquals("parcheggiato resta dov'e' nato il tasto", 0f, parked, 0.001f)
    assertTrue("nato, raggiunge lo scuro in 300 ms: $bornAt350", bornAt350 >= 0.95f)
    assertTrue("e le voci sono gia' bianche", panel.inkOnDark)
  }

  @Test
  fun inTheLightThePanelStillBeginsWhereItsButtonIs() {
    // Sul tema chiaro il pannello nasce dal lato del tasto come prima (G1, C-R2): niente cambia qui.
    val button = GlassAdaptiveState()
    button.reset(darkSide = false, flipping = true, inking = true)
    frames(untilMillis = 100L) {
      button.follow(reading(bright), bright, darkSide = false, continuous = false)
      button.turn(button.wanted(reading(bright)), darkSide = false) { bright.luminance }
    }
    val panel = GlassAdaptiveState()
    panel.reset(darkSide = false, flipping = false, inking = true)
    panel.adopt(button, continuous = true)
    assertEquals(button.inkOnDark, panel.inkOnDark)
    assertEquals(0f, panel.fill(GlassAdaptiveMaterial()).darkness, 0.001f)
  }

  // ---- 2. Le voci a vetro quasi posato -------------------------------------------------------------------------

  @Test
  fun theItemsDoNotJumpWhenTheDropSettles() {
    // Il pannello di «Ordina» (px della finestra) e la goccia che si posa: il suo ritaglio si avvicina al pannello di un
    // fotogramma in fotogramma, poi la goccia si posa (sotto 0,25 px) e il ritaglio sparisce: la mappa e' quella del pannello.
    val panel = Rect(120f, 400f, 640f, 820f)
    fun clip(off: Float) = Rect(panel.left + off, panel.top + off * 0.5f, panel.right - off * 0.7f, panel.bottom - off)
    // La voce in basso a destra, dove lo spostamento si vede di piu'.
    fun seen(map: FluidMenuContentMap): androidx.compose.ui.geometry.Offset {
      val p = androidx.compose.ui.geometry.Offset(panel.right - 24f, panel.bottom - 30f)
      return panel.center + (p - panel.center) * map.scale + map.translation
    }
    val offs = listOf(3f, 2f, 1.4f, 1f, 0.7f, 0.5f, 0.35f, 0.24f)
    val positions = offs.map { seen(fluidMenuLensMap(panel, clip(it))) } + seen(FluidMenuContentMap.Identity)
    val steps = positions.zipWithNext { a, b -> (b - a).getDistance() }
    println("M6B passi della voce (px): ${steps.map { "%.3f".format(it) }}")
    // L'ultimo passo, quando la goccia si posa e il ritaglio sparisce: niente salto.
    assertTrue("salto alla posa: ${steps.last()} px", steps.last() <= 0.01f)
    // E la voce non torna mai indietro mentre il vetro si posa.
    for (i in 1 until steps.size) assertTrue("passo $i: ${steps[i]}", steps[i] <= steps[0] + 0.01f)
  }

  // ---- 3. La coda della graffetta a riposo prima della fine ----------------------------------------------------

  private val seed = Rect(386f, 1224f, 414f, 1252f)
  private val graffettaPanel = Rect(237f, 1264f, 993f, 1900f)

  @Test
  fun theAskedShapeOfTheGroupAndTheContextMenuIsAtRestBeforeTheEnd() {
    for ((name, pace, end) in listOf(
      Triple("gruppo e «Altro»", FluidMenuBirthPace.Group, FluidMotion.MenuBirthMillis),
      Triple("contestuale", FluidMenuBirthPace.Context, FluidMotion.ContextMenuBirthMillis),
    )) {
      // Il primo istante in cui la sagoma chiesta alla goccia (con l'anticipo) e quella che si vede sono il pannello.
      fun restAt(lead: Boolean): Float {
        var ms = 0f
        while (ms < end) {
          if (fluidContextBirthSlab(seed, graffettaPanel, 66f, ms, leadForDrop = lead, pace = pace) == null) return ms
          ms += 1f
        }
        return end
      }
      val asked = restAt(lead = true)
      val shown = restAt(lead = false)
      println("M6B $name: sagoma chiesta a riposo a $asked ms, quella senza anticipo a $shown ms, fine $end")
      // La goccia ha almeno 150 ms per posarsi prima della fine scelta.
      assertTrue("$name: chiesta a riposo a $asked ms", asked <= end - 150f + 1f)
      assertTrue("$name: a riposo a $shown ms", shown <= end - 150f + 1f)
      assertEquals("$name: il progresso e' 1 alla posa", 1f, fluidContextBirthProgress(shown, pace), 0f)
    }
  }

  @Test
  fun theGrowthAndThePeakOfTheGraffettaDoNotChange() {
    // Una guardia (verde anche sulla base): fino al picco del superamento (467 ms della clip) la nascita e' la clip al passo,
    // come in M6. Cambia solo la coda che segue.
    for (pace in listOf(FluidMenuBirthPace.Group, FluidMenuBirthPace.Context)) {
      var ms = 0f
      var peak = 0f
      while (ms * pace <= FluidContextBirthProfile.VisibleSettleMillis) {
        val now = requireNotNull(fluidContextBirthSlab(seed, graffettaPanel, 66f, ms, leadForDrop = false, pace = pace))
        val clip = requireNotNull(fluidContextBirthSlab(seed, graffettaPanel, 66f, ms * pace, leadForDrop = false, pace = 1f))
        assertEquals("a $ms ms al passo $pace", clip, now)
        assertEquals(fluidContextBirthProgress(ms * pace, 1f), fluidContextBirthProgress(ms, pace), 1e-5f)
        peak = maxOf(peak, fluidContextBirthProgress(ms, pace))
        ms += 4f
      }
      // Il superamento di Apple (il bordo lontano a ~1,036) c'e' ancora.
      assertTrue("al passo $pace il picco e' $peak", peak > 1.02f)
    }
  }
}
