@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.129 · Prove pure su JVM per i quattro difetti segnalati da Pampa Mail:
 * - M-124: area sicura (`fluidMenuSafeArea`, `fluidMenuHostSafeArea`, `solveFluidMenuPanel`, `fluidMenuSubmenuPanel`);
 * - M-133: posizionamento in orizzontale accanto alla riga o ristretto nello spazio libero che scorre (`BesideAnchor`,
 *   `fluidMenuDropSeed`, `fluidMenuPivot`);
 * - M-126 / M-138: spegnimento immediato di `FluidPressMotion.cancel()`, rilascio senza attesa d'arrivo, soglia di
 *   fermezza del dito `fluidRowFingerStill` e `fluidRowPressTint` su scorrimento lento e tocco breve.
 */
class F8p129MenuAndPressTest {

  private class Frames(private val scheduler: TestCoroutineScheduler, private val stepMs: Long = 16L) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      delay(stepMs)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  private class Scale(override val scaleFactor: Float = 1f) : MotionDurationScale

  private fun TestScope.frameScope(stepMs: Long = 16L): Pair<Job, CoroutineScope> {
    val job = SupervisorJob()
    return job to CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler, stepMs) + Scale(1f))
  }

  // --- M-124: area sicura ---------------------------------------------------------------------------------------

  @Test fun safeAreaSenzaInsetCoincideConLaFinestra() {
    val host = Size(824f, 1830f)
    assertEquals(Rect(Offset.Zero, host), fluidMenuSafeArea(host, 0f, 0f, 0f, 0f))
  }

  @Test fun safeAreaRitagliaBarreEDifendeDaValoriEccessivi() {
    val host = Size(824f, 1830f)
    val safe = fluidMenuSafeArea(host, left = 0f, top = 84f, right = 0f, bottom = 48f)
    assertEquals(Rect(0f, 84f, 824f, 1782f), safe)

    val degenerate = fluidMenuSafeArea(Size(100f, 100f), left = 80f, top = 70f, right = 80f, bottom = 70f)
    assertTrue("mai invertita: $degenerate", degenerate.right >= degenerate.left && degenerate.bottom >= degenerate.top)
  }

  @Test fun hostSafeAreaRiportaGliInsetSoloDoveLHostToccaIBordiFinestra() {
    val win = Size(1000f, 2000f)
    // Host a tutta finestra: eredita tutti gli inset.
    val full = fluidMenuHostSafeArea(win, Offset.Zero, win, left = 0f, top = 84f, right = 0f, bottom = 48f)
    assertEquals(Rect(0f, 84f, 1000f, 1952f), full)

    // Palco della galleria nel mezzo della finestra: lontano dalle barre, non viene ristretto.
    val stage = fluidMenuHostSafeArea(Size(600f, 800f), Offset(200f, 400f), win, left = 0f, top = 84f, right = 0f, bottom = 48f)
    assertEquals(Rect(0f, 0f, 600f, 800f), stage)
  }

  @Test fun menuContestualeAl200PerCentoRestaSottoLaBarraDiStatoESopraLaNavigazione() {
    // Samsung S25 a 2x (412 x 915 dp), barra di stato 42 dp = 84 px, navigazione 24 dp = 48 px.
    val host = Size(824f, 1830f)
    val safe = fluidMenuSafeArea(host, 0f, 84f, 0f, 48f)
    val margin = 32f
    val gap = 24f

    // Caso B5-menu.png: riga altissima (580 dp = 1160 px) da y=312 a y=1472, menu alto 640 px.
    val tallRow = Rect(32f, 312f, 792f, 1472f)
    val panel = solveFluidMenuPanel(tallRow, host, width = 560f, height = 640f, gapPx = gap, marginPx = margin,
      placement = FluidMenuPlacement.BesideAnchor, safeArea = safe, minScrollHeightPx = 312f)
    assertTrue("sotto la barra di stato + margine: $panel", panel.top >= safe.top + margin)
    assertTrue("sopra la barra di navigazione - margine: $panel", panel.bottom <= safe.bottom - margin)

    // Riga bassa che apre verso l'alto: anche qui non deve mai toccare la barra di stato.
    val lowRow = Rect(32f, 640f, 792f, 1780f)
    val above = solveFluidMenuPanel(lowRow, host, width = 560f, height = 640f, gapPx = gap, marginPx = margin,
      placement = FluidMenuPlacement.BesideAnchor, safeArea = safe, minScrollHeightPx = 312f)
    assertTrue("sopra la riga ma sotto la barra di stato: $above", above.top >= safe.top + margin)
    assertTrue("sopra la barra di navigazione: $above", above.bottom <= safe.bottom - margin)
    assertFalse("non copre la riga quando lo spazio sopra basta a scorrere: $above vs $lowRow", above.overlaps(lowRow))
  }

  @Test fun overAnchorTieneIlBordoDellaBarraInAltoMaNonEntraNellaBarraDiStato() {
    val host = Size(824f, 1830f)
    val safe = fluidMenuSafeArea(host, 0f, 84f, 0f, 48f)
    val topBarButton = Rect(700f, 96f, 788f, 184f) // 6 dp sotto la barra di stato
    val normal = solveFluidMenuPanel(topBarButton, host, 504f, 400f, 24f, 32f, FluidMenuPlacement.OverAnchor, safeArea = safe)
    assertEquals("il tasto in barra non salta in giu'", 96f, normal.top, 0.001f)

    // Menu enorme (altezza pari al viewport dell'area sicura): resta ancorato al tasto sotto la barra di stato e sopra la navigazione.
    val tallH = fluidMenuViewportHeight(2500f, safe.height, 32f)
    val tall = solveFluidMenuPanel(topBarButton, host, 504f, tallH, 24f, 32f, FluidMenuPlacement.OverAnchor, safeArea = safe)
    assertTrue("mai nella barra di stato: $tall", tall.top >= safe.top)
    assertTrue("mai nella barra di navigazione: $tall", tall.bottom <= safe.bottom - 32f)

    // Un'ancora che invade la barra di stato viene comunque riportata dentro l'area sicura.
    val insideStatusBar = Rect(700f, 20f, 788f, 108f)
    val clamped = solveFluidMenuPanel(insideStatusBar, host, 504f, 400f, 24f, 32f, FluidMenuPlacement.OverAnchor, safeArea = safe)
    assertTrue("fuori dalla barra di stato + margine: $clamped", clamped.top >= safe.top + 32f)
  }

  @Test fun submenuPanelRispettaLAreaSicura() {
    val host = Size(824f, 1830f)
    val safe = fluidMenuSafeArea(host, 0f, 84f, 0f, 48f)
    val parent = Rect(132f, 200f, 692f, 500f)
    val subUp = fluidMenuSubmenuPanel(parent, 560f, 700f, host, marginPx = 32f, upward = true, safeArea = safe)
    assertTrue("sottomenu verso l'alto fuori dalla barra di stato: $subUp", subUp.top >= safe.top + 32f)
    val subDown = fluidMenuSubmenuPanel(Rect(132f, 1400f, 692f, 1700f), 560f, 700f, host, marginPx = 32f, upward = false, safeArea = safe)
    assertTrue("sottomenu verso il basso sopra la barra di navigazione: $subDown", subDown.bottom <= safe.bottom - 32f)
  }

  // --- M-133: telefono in orizzontale ---------------------------------------------------------------------------

  @Test fun inOrizzontaleConSpazioALatoIlMenuSiPosaDiFiancoAllaRigaSenzaCoprirla() {
    // Telefono in orizzontale 915 x 411 dp a 2x (1830 x 822 px), sidebar a sinistra larga 600 px.
    val host = Size(1830f, 822f)
    val safe = fluidMenuSafeArea(host, 0f, 48f, 0f, 40f)
    val row = Rect(632f, 320f, 1798f, 464f)
    val panel = solveFluidMenuPanel(row, host, width = 504f, height = 500f, gapPx = 24f, marginPx = 32f,
      placement = FluidMenuPlacement.BesideAnchor, safeArea = safe, minScrollHeightPx = 216f)

    assertFalse("non deve coprire la riga: menu=$panel riga=$row", panel.overlaps(row))
    assertTrue("sta a sinistra della riga: $panel", panel.right <= row.left)
    assertTrue("sta nell'area sicura: $panel in $safe", panel.top >= safe.top + 32f && panel.bottom <= safe.bottom - 32f)

    // Anche il seme della goccia e il perno stanno sul bordo verticale che guarda il pannello.
    val seed = fluidMenuDropSeed(row, panel, touchX = row.center.x, diameterPx = 56f, overlapPx = 8f)
    assertEquals("goccia sul bordo sinistro della riga", row.left + 8f, seed.right, 0.001f)
    val pivot = fluidMenuPivot(panel, row)
    assertEquals("perno sul bordo destro del pannello", panel.right, pivot.x, 0.001f)
  }

  @Test fun inOrizzontaleSuRigaLargaIlMenuSiRestringeNelloSpazioLiberoEScorre() {
    val host = Size(1830f, 822f)
    val safe = fluidMenuSafeArea(host, 0f, 48f, 0f, 40f)
    val fullWidthRow = Rect(32f, 280f, 1798f, 424f)
    val panel = solveFluidMenuPanel(fullWidthRow, host, width = 504f, height = 500f, gapPx = 24f, marginPx = 32f,
      placement = FluidMenuPlacement.BesideAnchor, safeArea = safe, minScrollHeightPx = 216f)

    assertFalse("non copre la riga a tutta larghezza: menu=$panel riga=$fullWidthRow", panel.overlaps(fullWidthRow))
    assertTrue("e' sotto la riga nello spazio libero: $panel", panel.top >= fullWidthRow.bottom)
    assertTrue("scorre perche' e' piu' basso del contenuto (500): ${panel.height}", fluidMenuScrolls(500f, panel.height))
    assertTrue("sta nell'area sicura: $panel", panel.top >= safe.top + 32f && panel.bottom <= safe.bottom - 32f)
  }

  // --- M-126 / M-138: pressione riga e cancel immediato ---------------------------------------------------------

  @Test fun fluidPressMotionCancelFermaSubitoLaSalitaAncheConWaitsForArrival() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val motion = FluidPressMotion(scope).apply {
        waitsForArrival = true
        pressSpec = FluidPressSprings.ExpandIn
        releaseSpec = FluidPressSprings.ExpandOut
      }
      motion.press()
      repeat(4) { advanceTimeBy(16); runCurrent() }
      assertTrue("sta salendo prima dell'annullo: ${motion.value}", motion.value > 0.1f)

      motion.cancel()
      advanceTimeBy(16)
      runCurrent()
      assertEquals("dopo cancel torna subito a zero", 0f, motion.value, 0.0001f)
      assertFalse("non e' piu' tenuto", motion.held)

      // Anche nei fotogrammi successivi non deve risalire verso l'arrivo.
      repeat(15) {
        advanceTimeBy(16)
        runCurrent()
        assertEquals("resta fermo a zero", 0f, motion.value, 0.0001f)
      }
    } finally {
      job.cancel()
    }
  }

  @Test fun fluidPressMotionSenzaWaitsForArrivalInverteSubitoAlRilascio() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val motion = FluidPressMotion(scope).apply {
        waitsForArrival = false
        pressSpec = FluidPressSprings.ExpandIn
        releaseSpec = FluidPressSprings.ExpandOut
      }
      motion.press()
      repeat(2) { advanceTimeBy(16); runCurrent() }
      val atRelease = motion.value
      motion.release()
      val peak = (1..20).maxOf {
        advanceTimeBy(16)
        runCurrent()
        motion.value
      }
      assertTrue("senza waitsForArrival non sale fino a 0,96 (al rilascio=$atRelease, picco=$peak)", peak < 0.6f)
    } finally {
      job.cancel()
    }
  }

  @Test fun fluidRowFingerStillDistingueToccoFermoDaScorrimentoLento() {
    val slop = 16f
    val origin = Offset(200f, 400f)
    assertTrue("fermo", fluidRowFingerStill(origin, origin, slop))
    assertTrue("micro tremito sotto 0,20*slop", fluidRowFingerStill(origin, origin + Offset(0f, -3f), slop))
    assertFalse("dito gia' in movimento sopra 0,20*slop", fluidRowFingerStill(origin, origin + Offset(0f, -3.5f), slop))
  }

  @Test fun fluidRowPressTintNonAccendeConDitoInMovimentoMaAccendeAlToccoBreve() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val interactions = MutableInteractionSource()
      val tint = Animatable(0f)
      var still = false
      val collector = scope.launch { fluidRowPressTint(interactions, tint, isStill = { still }) }
      runCurrent()

      // 1. Scorrimento lento: arriva Press mentre il dito e' gia' in movimento -> non si accende.
      val p1 = PressInteraction.Press(Offset.Zero)
      interactions.emit(p1)
      advanceTimeBy(FluidRowHighlightDelayMillis + 32L)
      runCurrent()
      assertEquals("con dito in movimento la tinta resta a zero", 0f, tint.value, 0f)
      interactions.emit(PressInteraction.Cancel(p1))
      runCurrent()
      assertEquals(0f, tint.value, 0f)

      // 2. Tocco breve (anche con piccolo tremito): Release accende comunque a 1 e poi sfuma.
      val p2 = PressInteraction.Press(Offset.Zero)
      interactions.emit(p2)
      interactions.emit(PressInteraction.Release(p2))
      runCurrent()
      assertTrue("un tocco breve accende comunque al rilascio: ${tint.value}", tint.value > 0.5f)
      advanceTimeBy(FluidRowHighlightFadeMillis + 64L)
      runCurrent()
      assertEquals("poi si spegne del tutto", 0f, tint.value, 0.001f)

      collector.cancel()
    } finally {
      job.cancel()
    }
  }
}
