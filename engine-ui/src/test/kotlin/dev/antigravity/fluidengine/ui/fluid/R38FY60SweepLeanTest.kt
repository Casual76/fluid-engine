package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prove JVM pure per R38 · Pacchetto 18 · FY-60 (Decisione D2):
 *  - [FluidSweepMath.pageTransform] applica SOLO traslazione (fino a [FluidSweepDefaults.MaxLeanShiftDp])
 *    e MAI scala (`scale == 1f`) su nessuna origine, fase o progresso (regola del vetro: mai scalare un
 *    nodo di vetro da un antenato, `regole.md:164`);
 *  - [FluidSweepDefaults.MinLeanScale] resta esposto per compatibilità binaria ed è `1f`.
 */
class R38FY60SweepLeanTest {

  @Test
  fun `pageTransform non scala mai la pagina su nessuna origine fase o progresso`() {
    assertEquals(1f, FluidSweepDefaults.MinLeanScale, 0f)

    val origins = listOf(
      FluidSweepOrigin.Top,
      FluidSweepOrigin.Bottom,
      FluidSweepOrigin.Start,
      FluidSweepOrigin.End,
      FluidSweepOrigin.Center(Offset(0.25f, 0.75f)),
      FluidSweepOrigin.FromButton(Rect(0.10f, 0.84f, 0.90f, 0.92f), 0.5f),
      FluidSweepOrigin.DefaultBottomButton,
    )
    val phases = listOf(
      FluidSweepPhase.Idle,
      FluidSweepPhase.Anticipating,
      FluidSweepPhase.Holding,
      FluidSweepPhase.Sweeping,
      FluidSweepPhase.Settling,
    )
    val maxShift = 27f

    for (origin in origins) {
      for (phase in phases) {
        for (rtl in listOf(false, true)) {
          for (step in 0..20) {
            val t = step / 20f
            val tr = FluidSweepMath.pageTransform(
              origin = origin,
              phase = phase,
              progress = t,
              anticipation = t,
              maxShiftPx = maxShift,
              isRtl = rtl,
              reducedMotion = false,
            )
            assertEquals(
              "nessuna scala su antenato vetro ($origin, $phase, rtl=$rtl, t=$t)",
              1f,
              tr.scale,
              0f,
            )
          }
        }
      }
    }

    // La traslazione resta attiva e direzionale quando richiesta, e si azzera con reducedMotion / Idle.
    val topHold = FluidSweepMath.pageTransform(FluidSweepOrigin.Top, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, false)
    val bottomHold = FluidSweepMath.pageTransform(FluidSweepOrigin.Bottom, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, false)
    assertTrue("Top trasla verso l'alto (${topHold.translationY})", topHold.translationY < -maxShift * 0.8f)
    assertTrue("Bottom trasla verso il basso (${bottomHold.translationY})", bottomHold.translationY > maxShift * 0.8f)

    val reduced = FluidSweepMath.pageTransform(FluidSweepOrigin.Bottom, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, reducedMotion = true)
    assertEquals(FluidSweepPageTransform.Identity, reduced)
  }
}
