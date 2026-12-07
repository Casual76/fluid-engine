@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import kotlin.math.abs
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
 * F8.140 (Ondata B · P5) · Prove pure su JVM per la fisica `MORPH` dei soli popover ancorati:
 * - apertura ~250 ms (`quick`) ad assi disaccoppiati (`lead` ζ = 1,0 senza rimbalzo, `cross` organico ζ ∈ [0,58..0,65]);
 * - chiusura calma ~200 ms senza rimbalzo né sottosuperamento, con contenuto che svanisce per primo in ~120 ms;
 * - geometria `fluidPopoverMorphSlab` senza salti sul fotogramma 0, raggi continui e contenimento nei margini;
 * - retargeting a metà corsa (apertura→chiusura e chiusura→apertura) continuo, senza scatti di posizione o opacità;
 * - `reducedMotion`: nessuna crescita elastica e nessuna sfocatura, pura dissolvenza [FluidMotion.reducedFade];
 * - non-regressione dei token di `FluidMotion` usati da menu, fogli, avvisi e notifiche.
 */
class F8p140PopoverMorphTest {

  private class Frames(
    private val scheduler: TestCoroutineScheduler,
    private val stepMs: Long = 16L,
  ) : MonotonicFrameClock {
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

  private fun sampleMs(
    animation: TargetBasedAnimation<Float, AnimationVector1D>,
    ms: Int,
  ): Float = animation.getValueFromNanos(ms * 1_000_000L)

  // --- Curve analitiche di apertura e chiusura ------------------------------------------------------------------

  @Test
  fun `asse principale in apertura criticamente smorzato senza rimbalzo e posato entro 250 ms`() {
    assertEquals(1f, FluidPopoverMorphDefaults.LeadOpenSpec.dampingRatio, 0.0001f)
    val anim = TargetBasedAnimation(
      animationSpec = FluidPopoverMorphDefaults.LeadOpenSpec,
      typeConverter = Float.VectorConverter,
      initialValue = 0f,
      targetValue = 1f,
      initialVelocityVector = AnimationVector1D(0f),
    )
    var prev = 0f
    var maxValue = 0f
    for (ms in 0..400 step 4) {
      val v = sampleMs(anim, ms)
      assertTrue("lead non monotono a $ms ms: $v < $prev", v + 1e-4f >= prev)
      if (v > maxValue) maxValue = v
      prev = v
    }
    assertTrue("lead ha rimbalzato oltre 1.0: $maxValue", maxValue <= 1.001f)
    val at50 = sampleMs(anim, 50)
    val at120 = sampleMs(anim, 120)
    val at250 = sampleMs(anim, 250)
    assertTrue("lead troppo lento a 50 ms: $at50", at50 in 0.50f..0.75f)
    assertTrue("lead troppo lento a 120 ms: $at120", at120 >= 0.92f)
    assertTrue("lead non arrivato a 250 ms: $at250", at250 >= 0.99f)
  }

  @Test
  fun `asse trasversale organico disaccoppiato dal principale con un solo leggero respiro posato a 250 ms`() {
    val zeta = FluidPopoverMorphDefaults.CrossOpenSpec.dampingRatio
    assertTrue("ζ trasversale fuori fascia [0.58..0.65]: $zeta", zeta in 0.58f..0.65f)
    val lead = TargetBasedAnimation(
      FluidPopoverMorphDefaults.LeadOpenSpec, Float.VectorConverter, 0f, 1f, AnimationVector1D(0f),
    )
    val cross = TargetBasedAnimation(
      FluidPopoverMorphDefaults.CrossOpenSpec, Float.VectorConverter, 0f, 1f, AnimationVector1D(0f),
    )

    val lead50 = sampleMs(lead, 50)
    val cross50 = sampleMs(cross, 50)
    assertTrue(
      "assi non disaccoppiati a 50 ms: lead=$lead50, cross=$cross50",
      lead50 - cross50 >= 0.12f,
    )

    var peak = 0f
    var peakMs = 0
    for (ms in 0..400 step 4) {
      val v = sampleMs(cross, ms)
      if (v > peak) {
        peak = v
        peakMs = ms
      }
    }
    assertTrue("cross senza respiro organico oltre 1.0: peak=$peak", peak in 1.03f..1.14f)
    assertTrue("picco cross fuori finestra attesa: ${peakMs}ms", peakMs in 110..210)
    val at250 = sampleMs(cross, 250)
    assertTrue("cross ancora instabile a 250 ms: $at250", abs(at250 - 1f) <= 0.03f)
  }

  @Test
  fun `chiusura calma criticamente smorzata senza rimbalzo e contenuto via prima entro 120 ms`() {
    assertEquals(1f, FluidPopoverMorphDefaults.CloseSpringSpec.dampingRatio, 0.0001f)
    assertTrue(
      "CloseContentMillis fuori fascia (<= 120 ms): ${FluidPopoverMorphDefaults.CloseContentMillis}",
      FluidPopoverMorphDefaults.CloseContentMillis in 80..120,
    )
    assertEquals(200, FluidPopoverMorphDefaults.ClosePresenceMillis)

    // Contenuto: con CloseContentEasing su 1 -> 0, a metà durata è già <= 0.26 e alla fine (<= 120 ms) è 0.0.
    val easing = FluidPopoverMorphDefaults.CloseContentEasing
    val alphaAt0 = 1f - easing.transform(0f)
    val alphaAtHalf = 1f - easing.transform(0.5f)
    val alphaAtEnd = 1f - easing.transform(1f)
    assertEquals(1f, alphaAt0, 0.0001f)
    assertTrue("contenuto troppo lento a metà spegnimento: $alphaAtHalf", alphaAtHalf <= 0.26f)
    assertEquals(0f, alphaAtEnd, 0.0001f)

    // Vetro: discesa strettamente monotona da 1 a 0, zero sottosuperamento, <= 2% entro 200 ms.
    val closeAnim = TargetBasedAnimation(
      FluidPopoverMorphDefaults.CloseSpringSpec, Float.VectorConverter, 1f, 0f, AnimationVector1D(0f),
    )
    var prev = 1f
    for (ms in 0..320 step 4) {
      val v = sampleMs(closeAnim, ms)
      assertTrue("chiusura non monotona a $ms ms: $v > $prev", v <= prev + 1e-4f)
      assertTrue("chiusura rimbalzata sotto zero a $ms ms: $v", v >= -1e-4f)
      prev = v
    }
    val at120 = sampleMs(closeAnim, 120)
    val at200 = sampleMs(closeAnim, 200)
    assertTrue("a 120 ms il vetro dovrebbe essere ancora in rientro dolce: $at120", at120 in 0.05f..0.25f)
    assertTrue("a 200 ms il vetro non ha chiuso: $at200", at200 <= 0.02f)

    // All'atterraggio il corpo di vetro e la sua ombra sono a zero: nessun rettangolo vuoto appeso.
    assertEquals(
      0f,
      fluidPopoverMorphWindowAlpha(
        opening = false,
        reducedMotion = false,
        anchored = true,
        presence = 0f,
        lead = 0.015f,
        cross = 0.015f,
      ),
      0.0001f,
    )
  }

  // --- Geometria della sagoma MORPH -----------------------------------------------------------------------------

  @Test
  fun `sagoma morph combacia con ancora a zero, col pannello a uno e disaccoppia gli assi a meta viaggio`() {
    val start = FluidForm.Slab(Rect(140f, 120f, 260f, 164f), FluidCornerRadii.all(22f))
    val end = FluidForm.Slab(Rect(40f, 120f, 360f, 400f), FluidCornerRadii.all(24f))

    // Fotogramma 0: identico all'ancora, zero salto.
    val atStart = fluidPopoverMorphSlab(start, end, lead = 0f, cross = 0f, calm = 0f, availWidth = 400f, edgeMinPx = 6f)
    assertEquals(start.frame, atStart.frame)
    assertEquals(start.cornerRadii, atStart.cornerRadii)

    // Arrivo: identico al pannello finale.
    val atEnd = fluidPopoverMorphSlab(start, end, lead = 1f, cross = 1f, calm = 1f, availWidth = 400f, edgeMinPx = 6f)
    assertEquals(end.frame, atEnd.frame)
    assertEquals(end.cornerRadii, atEnd.cornerRadii)

    // Caso verticale (ΔH = 236 >= ΔW = 200): l'altezza segue `lead` (più avanti), la larghezza segue `cross`.
    assertTrue(fluidPopoverMorphVerticalLeads(start.frame, end.frame))
    val midV = fluidPopoverMorphSlab(start, end, lead = 0.70f, cross = 0.45f, calm = 0.50f, availWidth = 400f, edgeMinPx = 6f)
    val fracW = (midV.frame.width - start.frame.width) / (end.frame.width - start.frame.width)
    val fracH = (midV.frame.height - start.frame.height) / (end.frame.height - start.frame.height)
    assertEquals(0.45f, fracW, 0.005f)
    assertEquals(0.70f, fracH, 0.005f)
    assertTrue("raggi d'angolo non interpolati morbidamente", midV.cornerRadii.topLeft in 22.5f..23.5f)

    // Caso orizzontale (ΔW > ΔH): la larghezza segue `lead`, l'altezza segue `cross`.
    val wideEnd = FluidForm.Slab(Rect(20f, 120f, 380f, 240f), FluidCornerRadii.all(24f))
    assertFalse(fluidPopoverMorphVerticalLeads(start.frame, wideEnd.frame))
    val midH = fluidPopoverMorphSlab(start, wideEnd, lead = 0.70f, cross = 0.45f, calm = 0.50f, availWidth = 400f, edgeMinPx = 6f)
    val fracWideW = (midH.frame.width - start.frame.width) / (wideEnd.frame.width - start.frame.width)
    val fracWideH = (midH.frame.height - start.frame.height) / (wideEnd.frame.height - start.frame.height)
    assertEquals(0.70f, fracWideW, 0.005f)
    assertEquals(0.45f, fracWideH, 0.005f)
  }

  @Test
  fun `respiro trasversale limitato dentro i margini e nessun sottosuperamento sotto ancora`() {
    val start = FluidForm.Slab(Rect(140f, 120f, 260f, 164f), FluidCornerRadii.all(22f))
    val narrowScreenEnd = FluidForm.Slab(Rect(10f, 120f, 390f, 400f), FluidCornerRadii.all(24f))

    // Anche con un overshoot estremo, i fianchi restano dentro [edgeMinPx, availWidth - edgeMinPx].
    val puffed = fluidPopoverMorphSlab(
      start = start,
      end = narrowScreenEnd,
      lead = 1f,
      cross = 1.40f,
      calm = 1f,
      availWidth = 400f,
      edgeMinPx = 8f,
    )
    assertTrue("sinistra oltre margine: ${puffed.frame.left}", puffed.frame.left >= 8f - 0.01f)
    assertTrue("destra oltre margine: ${puffed.frame.right}", puffed.frame.right <= 392f + 0.01f)
    assertTrue(
      "gonfiore oltre il tetto MaxCrossBreath",
      puffed.frame.width <= narrowScreenEnd.frame.width * (1f + FluidPopoverMorphDefaults.MaxCrossBreath) + 0.1f,
    )

    // Valori negativi bloccati a 0: la sagoma non diventa mai più piccola dell'ancora.
    val clamped = fluidPopoverMorphSlab(
      start = start,
      end = narrowScreenEnd,
      lead = -0.2f,
      cross = -0.1f,
      calm = -0.1f,
      availWidth = 400f,
      edgeMinPx = 8f,
    )
    assertEquals(start.frame, clamped.frame)
    assertEquals(start.cornerRadii, clamped.cornerRadii)
  }

  // --- Contenuto: scala uniforme e sfocatura API >= 31 ----------------------------------------------------------

  @Test
  fun `contenuto mai deformato e sfocatura solo in apertura su API 31+ senza reducedMotion`() {
    val sStart = fluidPopoverMorphContentScale(reducedMotion = false, calm = 0f, retreat = 0f)
    val sMid = fluidPopoverMorphContentScale(reducedMotion = false, calm = 0.5f, retreat = 0f)
    val sEnd = fluidPopoverMorphContentScale(reducedMotion = false, calm = 1f, retreat = 0f)
    val sReduced = fluidPopoverMorphContentScale(reducedMotion = true, calm = 0f, retreat = 0f)
    val sBack = fluidPopoverMorphContentScale(reducedMotion = false, calm = 1f, retreat = 0.5f)
    assertEquals(FluidPopoverMorphDefaults.ContentStartScale, sStart, 0.0001f)
    assertTrue("scala a metà non crescente: $sMid", sMid in sStart..sEnd)
    assertEquals(1f, sEnd, 0.0001f)
    assertEquals(1f, sReduced, 0.0001f)
    assertEquals(0.95f, sBack, 0.0001f)

    // Staffetta pulita: l'ancora in uscita si spegne (calm = 0.28) prima che il contenuto compaia (calm = 0.30).
    assertEquals(
      0f,
      fluidPopoverMorphOutgoingAlpha(opening = true, reducedMotion = false, calm = 0.29f, lead = 0.4f, cross = 0.3f),
      0.0001f,
    )
    assertEquals(0f, fluidPopoverMorphOpenContentAlpha(0.29f), 0.0001f)

    // Adattamento uniforme alla sagoma viva: mantiene il contenuto dentro la cornice senza mai tagliare lettere.
    val endSlab = FluidForm.Slab(Rect(0f, 0f, 320f, 260f), FluidCornerRadii.all(24f))
    val midSlab = FluidForm.Slab(Rect(24f, 0f, 296f, 234f), FluidCornerRadii.all(23f)) // 85% W, 90% H
    val fit = fluidPopoverMorphContentScale(
      reducedMotion = false,
      calm = 0.8f,
      retreat = 0f,
      slab = midSlab,
      endSlab = endSlab,
    )
    assertEquals(0.85f, fit, 0.005f)

    // Blur presente solo in apertura su API >= 31 senza reducedMotion, nullo a riposo/chiusura/API 30.
    val blurApi31Start = fluidPopoverMorphContentBlurDp(opening = true, reducedMotion = false, calm = 0f, apiLevel = 31)
    val blurApi31Mid = fluidPopoverMorphContentBlurDp(opening = true, reducedMotion = false, calm = 0.4f, apiLevel = 31)
    val blurApi31End = fluidPopoverMorphContentBlurDp(opening = true, reducedMotion = false, calm = 1f, apiLevel = 31)
    assertEquals(FluidPopoverMorphDefaults.ContentMaxBlurDp, blurApi31Start, 0.0001f)
    assertTrue("blur a metà deve scendere: $blurApi31Mid", blurApi31Mid in 0.1f..blurApi31Start)
    assertEquals(0f, blurApi31End, 0.0001f)
    assertEquals(0f, fluidPopoverMorphContentBlurDp(opening = true, reducedMotion = false, calm = 0f, apiLevel = 30), 0.0001f)
    assertEquals(0f, fluidPopoverMorphContentBlurDp(opening = false, reducedMotion = false, calm = 0.3f, apiLevel = 35), 0.0001f)
    assertEquals(0f, fluidPopoverMorphContentBlurDp(opening = true, reducedMotion = true, calm = 0f, apiLevel = 35), 0.0001f)
  }

  // --- Stato runtime FluidPopoverMorphState: apertura, chiusura, retargeting, reducedMotion ---------------------

  @Test
  fun `stato morph apre in tempo quick con assi disaccoppiati e chiude calmo con contenuto via entro 120 ms`() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val morph = FluidPopoverMorphState(restored = false)
      assertTrue("chiuso a riposo all'inizio", morph.exitFinished)

      // --- Apertura ---
      val openJob = scope.launch { morph.animate(visible = true, reducedMotion = false) }
      advanceTimeBy(64)
      runCurrent()
      assertTrue(
        "a ~64 ms lead (${morph.lead.value}) deve precedere cross (${morph.cross.value})",
        morph.lead.value - morph.cross.value >= 0.12f,
      )
      advanceTimeBy(192) // ~256 ms
      runCurrent()
      assertTrue("lead non vicino a 1 a ~256 ms: ${morph.lead.value}", morph.lead.value >= 0.985f)
      assertTrue("cross non vicino a 1 a ~256 ms: ${morph.cross.value}", abs(morph.cross.value - 1f) <= 0.04f)
      assertEquals(1f, morph.presence.value, 0.01f)

      advanceTimeBy(240)
      runCurrent()
      openJob.join()
      assertTrue("dopo posa isAtRest deve essere vero", morph.isAtRest)

      // --- Chiusura ---
      val closeJob = scope.launch { morph.animate(visible = false, reducedMotion = false) }
      var minLead = 1f
      var minCross = 1f
      var contentAlphaAt128 = -1f
      var exitFinishedMs = -1
      for (step in 1..20) {
        advanceTimeBy(16)
        runCurrent()
        val elapsed = step * 16
        if (morph.lead.value < minLead) minLead = morph.lead.value
        if (morph.cross.value < minCross) minCross = morph.cross.value
        if (elapsed == 128) {
          contentAlphaAt128 = fluidPopoverMorphContentAlpha(
            opening = false,
            reducedMotion = false,
            presence = morph.presence.value,
            calm = morph.calm.value,
            contentFade = morph.contentFade.value,
          )
        }
        if (morph.exitFinished && exitFinishedMs < 0) exitFinishedMs = elapsed
      }
      closeJob.join()
      assertTrue("sottosuperamento in chiusura: lead=$minLead cross=$minCross", minLead >= 0f && minCross >= 0f)
      assertTrue("a 128 ms il contenuto deve essere sparito (era $contentAlphaAt128)", contentAlphaAt128 <= 0.01f)
      assertTrue("exitFinished troppo tardi: ${exitFinishedMs}ms", exitFinishedMs in 176..256)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun `retargeting a meta apertura e a meta chiusura resta continuo senza salti`() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val morph = FluidPopoverMorphState(restored = false)

      // 1. Apri parzialmente (~64 ms), poi interrompi con chiusura.
      var animJob = scope.launch { morph.animate(visible = true, reducedMotion = false) }
      advanceTimeBy(64)
      runCurrent()
      val leadAtFlip1 = morph.lead.value
      val crossAtFlip1 = morph.cross.value
      val contentAlphaBeforeFlip1 = fluidPopoverMorphContentAlpha(
        opening = true,
        reducedMotion = false,
        presence = morph.presence.value,
        calm = morph.calm.value,
        contentFade = morph.contentFade.value,
      )
      assertTrue("apertura parziale attesa", leadAtFlip1 in 0.45f..0.92f)

      animJob.cancel()
      animJob = scope.launch { morph.animate(visible = false, reducedMotion = false) }
      runCurrent()
      // Nessuno scatto di posizione o alpha sull'istante del retargeting.
      assertEquals("salto su lead al flip apertura->chiusura", leadAtFlip1, morph.lead.value, 0.001f)
      assertEquals("salto su cross al flip apertura->chiusura", crossAtFlip1, morph.cross.value, 0.001f)
      val contentAlphaAfterFlip1 = fluidPopoverMorphContentAlpha(
        opening = false,
        reducedMotion = false,
        presence = morph.presence.value,
        calm = morph.calm.value,
        contentFade = morph.contentFade.value,
      )
      assertEquals(
        "salto di opacità contenuto al flip apertura->chiusura",
        contentAlphaBeforeFlip1,
        contentAlphaAfterFlip1,
        0.001f,
      )

      // 2. Avanza 64 ms nella chiusura, poi interrompi di nuovo riaprendo.
      advanceTimeBy(64)
      runCurrent()
      val leadAtFlip2 = morph.lead.value
      val crossAtFlip2 = morph.cross.value
      val contentAlphaBeforeFlip2 = fluidPopoverMorphContentAlpha(
        opening = false,
        reducedMotion = false,
        presence = morph.presence.value,
        calm = morph.calm.value,
        contentFade = morph.contentFade.value,
      )

      animJob.cancel()
      animJob = scope.launch { morph.animate(visible = true, reducedMotion = false) }
      runCurrent()
      assertEquals("salto su lead al flip chiusura->apertura", leadAtFlip2, morph.lead.value, 0.001f)
      assertEquals("salto su cross al flip chiusura->apertura", crossAtFlip2, morph.cross.value, 0.001f)
      val contentAlphaAfterFlip2 = fluidPopoverMorphContentAlpha(
        opening = true,
        reducedMotion = false,
        presence = morph.presence.value,
        calm = morph.calm.value,
        contentFade = morph.contentFade.value,
      )
      assertEquals(
        "salto di opacità contenuto al flip chiusura->apertura",
        contentAlphaBeforeFlip2,
        contentAlphaAfterFlip2,
        0.001f,
      )

      // Completa la riapertura e verifica posa pulita.
      advanceTimeBy(480)
      runCurrent()
      animJob.join()
      assertTrue("dopo retargeting deve posarsi a riposo", morph.isAtRest)
      assertEquals(1f, morph.presence.value, 0.005f)
      assertEquals(1f, morph.contentFade.value, 0.005f)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun `reducedMotion disattiva crescita elastica e blur usando pura dissolvenza da 120 ms`() = runTest {
    val (job, scope) = frameScope(stepMs = 16L)
    try {
      val morph = FluidPopoverMorphState(restored = false)

      val openJob = scope.launch { morph.animate(visible = true, reducedMotion = true) }
      advanceTimeBy(48)
      runCurrent()
      // Geometria già posata (nessuna crescita elastica) mentre la sola presenza dissolve.
      assertEquals(1f, morph.lead.value, 0.0001f)
      assertEquals(1f, morph.cross.value, 0.0001f)
      assertEquals(1f, morph.calm.value, 0.0001f)
      assertTrue("presenza deve essere a metà dissolvenza a 48 ms: ${morph.presence.value}", morph.presence.value in 0.1f..0.85f)

      advanceTimeBy(112)
      runCurrent()
      openJob.join()
      assertEquals(1f, morph.presence.value, 0.001f)

      val closeJob = scope.launch { morph.animate(visible = false, reducedMotion = true) }
      advanceTimeBy(48)
      runCurrent()
      assertFalse("non ancora finito a 48 ms", morph.exitFinished)
      assertEquals(1f, morph.lead.value, 0.0001f)
      assertEquals(1f, morph.cross.value, 0.0001f)

      advanceTimeBy(112)
      runCurrent()
      closeJob.join()
      assertTrue("chiusura reducedMotion deve terminare entro ~120 ms", morph.exitFinished)
      assertEquals(0f, morph.presence.value, 0.001f)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun `token condivisi di FluidMotion e dei menu restano intatti`() {
    // F8.140 non tocca FluidMotion.kt né i menu/fogli: i token originali restano inalterati.
    assertTrue(FluidMotion.PopoverTravelOpen.durationMillis > 0)
    assertEquals(0.62f, FluidMotion.PopoverOpenX.dampingRatio, 0.0001f)
    assertEquals(260f, FluidMotion.PopoverOpenX.stiffness, 0.01f)
    assertEquals(0.74f, FluidMotion.PopoverOpenY.dampingRatio, 0.0001f)
    assertEquals(1f, FluidMotion.PopoverExit.dampingRatio, 0.0001f)
    assertEquals(120, FluidMotion.ReducedFadeMillis)
  }
}
