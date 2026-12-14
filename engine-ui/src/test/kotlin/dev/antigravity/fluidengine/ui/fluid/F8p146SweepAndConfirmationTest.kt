package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import dev.antigravity.fluidengine.ui.glass.field.FluidSweepShaderBridge
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.theme.contrastRatio
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Prove JVM pure per F8.146b · Ondata C · P9 (`FluidSweep` nato dal tasto premuto + `FluidFullScreenConfirmation`):
 *  - geometria del fronte d'onda su tutte le origini (`Top`, `Bottom`, `Start`, `End`, `Center`, `FromButton` + RTL);
 *  - impulso luminoso sul tasto, micro-affondo, curva del lean radiale organico e invariante `reducedMotion`;
 *  - palette curate, `Custom` e `fromAccent(Color)` in chiaro e scuro;
 *  - ciclo completo di `FluidSweepController` (`trigger`, `triggerFromButton`, `sweep`, `sweepFromButton`,
 *    `registerButtonOrigin`/`markButtonPressed`, `holdUntil`, `onMidpoint`, `onFinished`, `cancel`, `reducedMotion`);
 *  - registrazione dello shader AGSL nella sonda `GlassFieldHealth` e ripiego su rifiuto;
 *  - coreografia cinematografica (rivelazione progressiva, messa a fuoco soffice, medaglione), stati e matrice
 *    contrasto WCAG >= 4,5:1 di `FluidFullScreenConfirmation`.
 */
class F8p146SweepAndConfirmationTest {

  @After
  fun tearDown() {
    GlassFieldHealth.resetForTesting()
  }

  // --- 1. Matematica del fronte d'onda e origini (inclusa FromButton) --------------------------------------------

  @Test
  fun `il fronte d'onda avanza in modo monotono su tutte le origini inclusa FromButton e rispetta RTL`() {
    val buttonOrigin = FluidSweepOrigin.FromButton(
      normalizedBounds = Rect(0.08f, 0.85f, 0.92f, 0.93f),
      cornerRadiusNormalized = 0.5f,
    )
    val origins = listOf(
      FluidSweepOrigin.Top,
      FluidSweepOrigin.Bottom,
      FluidSweepOrigin.Start,
      FluidSweepOrigin.End,
      FluidSweepOrigin.Center(),
      FluidSweepOrigin.Center(Offset(0.22f, 0.80f)),
      buttonOrigin,
    )
    for (origin in origins) {
      val s0 = FluidSweepMath.signedFrontDistance(origin, 0.5f, 0.5f, progress = 0f)
      val sMid = FluidSweepMath.signedFrontDistance(origin, 0.5f, 0.5f, progress = 0.5f)
      val s1 = FluidSweepMath.signedFrontDistance(origin, 0.5f, 0.5f, progress = 1f)
      assertTrue("$origin: a progress=0 il centro non e' ancora nella scia (s0=$s0)", s0 > 0f)
      assertTrue("$origin: il fronte avanza verso il centro ($s0 -> $sMid -> $s1)", s0 > sMid && sMid > s1)
      assertTrue("$origin: a progress=1 il centro e' superato (s1=$s1)", s1 < -0.15f)
    }

    // FromButton: un punto appena sopra il tasto premuto viene raggiunto prima del bordo superiore.
    val nearButton = FluidSweepMath.signedFrontDistance(buttonOrigin, 0.5f, 0.78f, progress = 0.15f)
    val topScreen = FluidSweepMath.signedFrontDistance(buttonOrigin, 0.5f, 0.10f, progress = 0.15f)
    assertTrue("FromButton raggiunge prima la zona del tasto ($nearButton) rispetto al bordo alto ($topScreen)", nearButton < topScreen)

    // Arco del fronte dai bordi: al centro l'onda e' leggermente piu' avanti che ai fianchi.
    val centerTop = FluidSweepMath.signedFrontDistance(FluidSweepOrigin.Top, normX = 0.5f, normY = 0.5f, progress = 0.5f)
    val sideTop = FluidSweepMath.signedFrontDistance(FluidSweepOrigin.Top, normX = 0.0f, normY = 0.5f, progress = 0.5f)
    assertTrue("arco Top: centro ($centerTop) piu' avanti del lato ($sideTop)", centerTop < sideTop)

    // Start/End si specchiano in RTL; FromButton ha originKind == 5.
    val startLtrLeft = FluidSweepMath.signedFrontDistance(FluidSweepOrigin.Start, 0.1f, 0.5f, 0.3f, isRtl = false)
    val startRtlRight = FluidSweepMath.signedFrontDistance(FluidSweepOrigin.Start, 0.9f, 0.5f, 0.3f, isRtl = true)
    assertEquals(startLtrLeft, startRtlRight, 1e-4f)
    assertEquals(2, FluidSweepMath.originKind(FluidSweepOrigin.Start, isRtl = false))
    assertEquals(3, FluidSweepMath.originKind(FluidSweepOrigin.Start, isRtl = true))
    assertEquals(3, FluidSweepMath.originKind(FluidSweepOrigin.End, isRtl = false))
    assertEquals(2, FluidSweepMath.originKind(FluidSweepOrigin.End, isRtl = true))
    assertEquals(5, FluidSweepMath.originKind(buttonOrigin, isRtl = false))

    // Helper fromOffset e fromButton / fromButtonInRoot normalizzano e gestiscono dimensioni nulle.
    val center = FluidSweepOrigin.fromOffset(Offset(200f, 750f), Size(400f, 1000f))
    assertEquals(0.5f, center.normalizedOffset.x, 1e-4f)
    assertEquals(0.75f, center.normalizedOffset.y, 1e-4f)
    val zeroSafe = FluidSweepOrigin.fromOffset(Offset(10f, 10f), Size.Zero)
    assertEquals(Offset(0.5f, 0.5f), zeroSafe.normalizedOffset)

    val fromBtn = FluidSweepOrigin.fromButton(Rect(40f, 840f, 360f, 920f), Size(400f, 1000f))
    assertEquals(0.10f, fromBtn.normalizedBounds.left, 1e-4f)
    assertEquals(0.84f, fromBtn.normalizedBounds.top, 1e-4f)
    assertEquals(0.90f, fromBtn.normalizedBounds.right, 1e-4f)
    assertEquals(0.92f, fromBtn.normalizedBounds.bottom, 1e-4f)
    assertEquals(0.50f, fromBtn.center.x, 1e-4f)
    assertEquals(0.88f, fromBtn.center.y, 1e-4f)

    val fromRoot = FluidSweepOrigin.fromButtonInRoot(
      boundsInRoot = Rect(140f, 940f, 460f, 1020f),
      hostBoundsInRoot = Rect(100f, 100f, 500f, 1100f),
    )
    assertEquals(0.10f, fromRoot.normalizedBounds.left, 1e-4f)
    assertEquals(0.84f, fromRoot.normalizedBounds.top, 1e-4f)
    assertEquals(FluidSweepOrigin.DefaultBottomButton, FluidSweepOrigin.fromButton(Rect.Zero, Size.Zero))
  }

  @Test
  fun `curva di avanzamento, inviluppo, impulso tasto e micro-affondo sono continui e coerenti`() {
    assertEquals(0f, FluidSweepMath.travelEase(0f), 1e-5f)
    assertEquals(1f, FluidSweepMath.travelEase(1f), 1e-5f)
    var prev = -1f
    for (i in 0..100) {
      val v = FluidSweepMath.travelEase(i / 100f)
      assertTrue("monotonia a $i%: $prev -> $v", v >= prev)
      prev = v
    }

    assertEquals(0f, FluidSweepMath.waveEnvelope(0f), 1e-5f)
    assertEquals(1f, FluidSweepMath.waveEnvelope(0.45f), 1e-5f)
    assertEquals(0f, FluidSweepMath.waveEnvelope(1f), 1e-5f)

    // Impulso luminoso sul tasto: sale in Anticipating, pieno in Holding, scema nei primi 36% di Sweeping.
    assertEquals(0f, FluidSweepMath.buttonPulse(FluidSweepPhase.Idle, 0f, 0f), 1e-5f)
    assertTrue(FluidSweepMath.buttonPulse(FluidSweepPhase.Anticipating, 0f, 0.6f) > 0.5f)
    assertEquals(1f, FluidSweepMath.buttonPulse(FluidSweepPhase.Holding, 0f, 1f), 1e-5f)
    assertTrue(FluidSweepMath.buttonPulse(FluidSweepPhase.Sweeping, 0.05f, 0f) > 0.9f)
    assertEquals(0f, FluidSweepMath.buttonPulse(FluidSweepPhase.Sweeping, 0.50f, 0f), 1e-5f)

    // Micro-affondo sul tasto: ~0.968 al tocco, 1f a riposo o con reducedMotion.
    assertEquals(1f, FluidSweepMath.buttonMicroDipScale(FluidSweepPhase.Idle, 0f, 0f, false), 1e-5f)
    assertEquals(1f, FluidSweepMath.buttonMicroDipScale(FluidSweepPhase.Holding, 0f, 1f, reducedMotion = true), 1e-5f)
    val dip = FluidSweepMath.buttonMicroDipScale(FluidSweepPhase.Holding, 0f, 1f, reducedMotion = false)
    assertTrue("micro-affondo morbido sul tasto: $dip", dip in 0.96f..0.98f)
  }

  // --- 2. Curva del lean radiale organico della pagina -----------------------------------------------------------

  @Test
  fun `il lean pagina piega verso il tasto o il bordo, resta contenuto e si azzera in idle o reducedMotion`() {
    val maxShift = 24f

    assertEquals(
      FluidSweepPageTransform.Identity,
      FluidSweepMath.pageTransform(FluidSweepOrigin.DefaultBottomButton, FluidSweepPhase.Idle, 0.4f, 1f, maxShift, false, false),
    )
    assertEquals(
      FluidSweepPageTransform.Identity,
      FluidSweepMath.pageTransform(FluidSweepOrigin.DefaultBottomButton, FluidSweepPhase.Sweeping, 0.3f, 1f, maxShift, false, reducedMotion = true),
    )

    // Top tira verso l'alto (translationY < 0), Bottom e FromButton in basso tirano verso il basso (translationY > 0).
    // R38 · FY-60 / D2: solo spostamento, mai scala (`scale == 1f`, `MinLeanScale == 1f`) su antenati del vetro.
    val topHold = FluidSweepMath.pageTransform(FluidSweepOrigin.Top, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, false)
    val bottomHold = FluidSweepMath.pageTransform(FluidSweepOrigin.Bottom, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, false)
    val btnHold = FluidSweepMath.pageTransform(FluidSweepOrigin.DefaultBottomButton, FluidSweepPhase.Holding, 0f, 1f, maxShift, false, false)
    assertEquals(1f, FluidSweepDefaults.MinLeanScale, 0f)
    assertEquals(1f, topHold.scale, 0f)
    assertTrue("Top translationY negativa: ${topHold.translationY}", topHold.translationY < -maxShift * 0.8f)
    assertTrue("Bottom translationY positiva: ${bottomHold.translationY}", bottomHold.translationY > maxShift * 0.8f)
    assertTrue("FromButton pivot calibrato sul tasto in basso: ${btnHold.pivotFractionY}", btnHold.pivotFractionY > 0.82f)
    assertTrue("FromButton tira morbidamente verso il tasto in basso: ${btnHold.translationY}", btnHold.translationY > 0f)

    // Start in LTR va verso sinistra; in RTL va verso destra.
    val startLtr = FluidSweepMath.pageTransform(FluidSweepOrigin.Start, FluidSweepPhase.Holding, 0f, 1f, maxShift, isRtl = false, reducedMotion = false)
    val startRtl = FluidSweepMath.pageTransform(FluidSweepOrigin.Start, FluidSweepPhase.Holding, 0f, 1f, maxShift, isRtl = true, reducedMotion = false)
    assertTrue(startLtr.translationX < 0f)
    assertTrue(startRtl.translationX > 0f)

    // Durante la corsa lo scale resta sempre esattamente 1f (mai scalare un nodo di vetro da un antenato).
    for (i in 0..100) {
      val tr = FluidSweepMath.pageTransform(
        FluidSweepOrigin.DefaultBottomButton,
        FluidSweepPhase.Sweeping,
        i / 100f,
        0f,
        maxShift,
        false,
        false,
      )
      assertEquals("nessuna scala a $i%: ${tr.scale}", 1f, tr.scale, 0f)
    }
    val endTr = FluidSweepMath.pageTransform(FluidSweepOrigin.DefaultBottomButton, FluidSweepPhase.Sweeping, 1f, 0f, maxShift, false, false)
    assertEquals(1f, endTr.scale, 1e-4f)
    assertEquals(0f, endTr.translationY, 1e-4f)
  }

  // --- 3. Palette ------------------------------------------------------------------------------------------------

  @Test
  fun `tutte le palette curate, Custom e fromAccent producono RGB validi e distinti`() {
    val curated = listOf(
      FluidSweepPalette.Iris,
      FluidSweepPalette.Emerald,
      FluidSweepPalette.Ocean,
      FluidSweepPalette.Sunset,
      FluidSweepPalette.Mono,
      FluidSweepPalette.Custom(
        colors = listOf(Color(0xFFEC4899), Color(0xFF8B5CF6), Color(0xFF3B82F6)),
        ahead = Color(0xFFF9A8D4),
        behind = Color(0xFFA78BFA),
      ),
      FluidSweepPalette.fromAccent(Color(0xFF2563EB)),
      FluidSweepPalette.fromAccent(Color(0xFF10B981)),
      FluidSweepPalette.fromAccent(Color(0xFFE11D48)),
    )
    for (palette in curated) {
      for (dark in listOf(false, true)) {
        val r = palette.resolve(dark)
        for (c in listOf(r.core, r.mid, r.trail, r.ahead, r.behind, r.edgeGlow)) {
          assertTrue("canali validi per $palette dark=$dark: $c", c.red in 0f..1f && c.green in 0f..1f && c.blue in 0f..1f && c.alpha == 1f)
        }
        assertNotEquals("ahead e behind distinti per $palette (dark=$dark)", r.ahead, r.behind)
      }
    }

    assertEquals(FluidSweepPalette.Mono, FluidSweepPalette.fromAccent(Color(0xFF808080)))
  }

  // --- 4. Ciclo di vita di FluidSweepController e triggerFromButton ---------------------------------------------

  @Test
  fun `controller esegue anticipazione, holdUntil, midpoint una volta, finished e rientra in Idle`() = runTest {
    val controller = FluidSweepController(scope = this)
    val gate = CompletableDeferred<Unit>()
    var midpoints = 0
    var finished = 0

    val job = launch {
      controller.sweep(
        origin = FluidSweepOrigin.Bottom,
        palette = FluidSweepPalette.Ocean,
        durationMs = 400,
        anticipateMs = 80,
        holdUntil = { gate.await() },
        onMidpoint = { midpoints++ },
        onFinished = { finished++ },
      )
    }

    advanceTimeBy(120)
    runCurrent()
    assertTrue(controller.isRunning)
    assertEquals(FluidSweepPhase.Holding, controller.phase)
    assertEquals(0, midpoints)
    assertEquals(0, finished)

    gate.complete(Unit)
    advanceUntilIdle()
    job.join()

    assertEquals(1, midpoints)
    assertEquals(1, finished)
    assertFalse(controller.isRunning)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
    assertEquals(0f, controller.progress, 0f)
  }

  @Test
  fun `controller traccia il tasto premuto e lancia triggerFromButton dalla sua sagoma esatta`() = runTest {
    val controller = FluidSweepController(scope = this)
    controller.updateHostBounds(Rect(0f, 0f, 400f, 800f))
    controller.registerButtonOrigin("cta", Rect(40f, 680f, 360f, 744f), cornerRadiusNormalized = 0.5f)
    controller.markButtonPressed("cta")

    val resolved = controller.lastButtonOrigin
    assertNotNull(resolved)
    assertEquals(0.10f, resolved!!.normalizedBounds.left, 1e-4f)
    assertEquals(0.85f, resolved.normalizedBounds.top, 1e-4f)
    assertEquals(0.90f, resolved.normalizedBounds.right, 1e-4f)
    assertEquals(0.93f, resolved.normalizedBounds.bottom, 1e-4f)

    var finished = 0
    controller.triggerFromButton(
      palette = FluidSweepPalette.Emerald,
      durationMs = 240,
      anticipateMs = 40,
      onFinished = { finished++ },
    )
    advanceTimeBy(60)
    runCurrent()
    assertTrue(controller.isRunning)
    assertEquals(resolved, controller.activeOrigin)
    assertEquals(FluidSweepPalette.Emerald, controller.activePalette)

    advanceUntilIdle()
    assertEquals(1, finished)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
  }

  @Test
  fun `cancel interrompe subito lo sweep e non invoca callback pendenti`() = runTest {
    val controller = FluidSweepController(scope = this)
    var midpoints = 0
    var finished = 0

    controller.trigger(
      origin = FluidSweepOrigin.Top,
      palette = FluidSweepPalette.Iris,
      durationMs = 600,
      anticipateMs = 100,
      onMidpoint = { midpoints++ },
      onFinished = { finished++ },
    )

    advanceTimeBy(140)
    runCurrent()
    assertTrue(controller.isRunning)
    controller.cancel()
    advanceUntilIdle()

    assertFalse(controller.isRunning)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
    assertEquals(0f, controller.progress, 0f)
    assertEquals(0, midpoints)
    assertEquals(0, finished)
  }

  @Test
  fun `reducedMotion salta il lean ma rispetta holdUntil, onMidpoint e onFinished`() = runTest {
    val controller = FluidSweepController(scope = this).apply {
      motionPolicy = FluidMotionPolicy(durationScale = 0f)
    }
    var held = false
    var midpoints = 0
    var finished = 0

    controller.sweep(
      origin = FluidSweepOrigin.DefaultBottomButton,
      palette = FluidSweepPalette.Emerald,
      holdUntil = { held = true },
      onMidpoint = { midpoints++ },
      onFinished = { finished++ },
    )

    assertTrue(held)
    assertEquals(1, midpoints)
    assertEquals(1, finished)
    assertTrue(controller.activeReducedMotion)
    assertFalse(controller.isRunning)
    assertEquals(FluidSweepPhase.Idle, controller.phase)
  }

  // --- 5. Shader AGSL registrato e ripiego su rifiuto ------------------------------------------------------------

  @Test
  fun `lo shader FluidSweepWave e' registrato nella sonda, scaldato e ripiega su rifiuto`() {
    assertTrue(GlassShaderSources.SweepWave in GlassShaderSources.liquid)
    assertTrue(GlassShaderSources.SweepWave in GlassShaderSources.all)
    assertEquals(listOf(GlassShaderSources.SweepWave), GlassWarmFamily.Sweep.sources)

    GlassFieldHealth.installForTesting(agsl = false, compile = { throw AssertionError("non compilare sotto API 33") }) { _, _ -> }
    assertFalse(FluidSweepShaderBridge.isUsable())
    assertNull(FluidSweepShaderBridge.obtain())

    val refused = mutableListOf<String>()
    GlassFieldHealth.installForTesting(
      agsl = true,
      compile = { src -> if (src == GlassShaderSources.SweepWave) throw IllegalArgumentException("rifiuto simulato") },
    ) { src, _ -> refused += src.name }
    assertFalse(FluidSweepShaderBridge.isUsable())
    assertNull(FluidSweepShaderBridge.obtain())
    assertEquals(listOf("FluidSweepWaveShaderString"), refused)
  }

  // --- 6. FluidFullScreenConfirmation: coreografia cinematografica, stati e contrasto WCAG >= 4,5:1 --------------

  @Test
  fun `coreografia conferma rivela lo sfondo dietro l'onda, mette a fuoco il testo e rispetta reducedMotion`() {
    val start = FluidConfirmationChoreography.poseAt(elapsedMs = 0L)
    assertEquals(0f, start.veilAlpha, 1e-4f)
    assertEquals(0f, start.medallionAlpha, 1e-4f)
    assertEquals(0f, start.iconDrawProgress, 1e-4f)
    assertEquals(0f, start.titleAlpha, 1e-4f)
    assertEquals(1f, start.buttonPulse, 1e-4f)

    // A 100 ms il velo cresce morbidamente dietro l'onda (mai scatto secco a 1.0!).
    val early = FluidConfirmationChoreography.poseAt(elapsedMs = 100L)
    assertTrue("rivelazione progressiva a 100 ms: veil=${early.veilAlpha}", early.veilAlpha in 0.08f..0.45f)
    assertTrue("impulso tasto vivo a 100 ms: ${early.buttonPulse}", early.buttonPulse > 0.5f)
    assertTrue("raggio rivelazione in espansione: ${early.veilRevealRadius}", early.veilRevealRadius in 0.25f..0.95f)

    val mid = FluidConfirmationChoreography.poseAt(elapsedMs = 360L)
    assertTrue("velo pieno a 360 ms: ${mid.veilAlpha}", mid.veilAlpha > 0.98f)
    assertTrue("sfocatura sfondo attiva a 360 ms: ${mid.backdropBlurDp}", mid.backdropBlurDp >= 20f)
    assertTrue("medaglione entrato a 360 ms: ${mid.medallionAlpha}", mid.medallionAlpha > 0.95f)
    assertTrue("spunta in disegno progressivo a 360 ms: ${mid.iconDrawProgress}", mid.iconDrawProgress in 0.55f..0.96f)
    assertTrue("titolo in messa a fuoco soffice a 360 ms: blur=${mid.titleBlurDp}", mid.titleBlurDp > 0.5f)
    assertTrue("onda attiva a 360 ms: ${mid.sweepIntensity}", mid.sweepIntensity > 0.5f)

    val settled = FluidConfirmationChoreography.poseAt(elapsedMs = 640L)
    assertEquals(1f, settled.veilAlpha, 1e-4f)
    assertEquals(1f, settled.medallionAlpha, 1e-4f)
    assertEquals(1f, settled.medallionScale, 0.01f)
    assertEquals(1f, settled.iconDrawProgress, 1e-4f)
    assertEquals(1f, settled.titleAlpha, 1e-4f)
    assertEquals(0f, settled.titleOffsetYDp, 1e-4f)
    assertEquals(0f, settled.titleBlurDp, 1e-4f)
    assertEquals(1f, settled.subtitleAlpha, 1e-4f)
    assertEquals(0f, settled.subtitleBlurDp, 1e-4f)
    assertEquals(1f, settled.actionAlpha, 1e-4f)

    val exited = FluidConfirmationChoreography.poseAt(elapsedMs = 640L, exitProgress = 1f)
    assertEquals(0f, exited.veilAlpha, 1e-4f)
    assertEquals(0f, exited.backdropBlurDp, 1e-4f)
    assertEquals(0f, exited.medallionAlpha, 1e-4f)
    assertEquals(0f, exited.titleAlpha, 1e-4f)

    // In reducedMotion nessuna onda, nessuna sfocatura, scala sempre 1f, offset sempre 0f e spunta gia' disegnata.
    val reduced = FluidConfirmationChoreography.poseAt(elapsedMs = 70L, reducedMotion = true)
    assertEquals(0f, reduced.sweepIntensity, 0f)
    assertEquals(0f, reduced.backdropBlurDp, 0f)
    assertEquals(0f, reduced.titleBlurDp, 0f)
    assertEquals(1f, reduced.medallionScale, 0f)
    assertEquals(1f, reduced.iconDrawProgress, 0f)
    assertEquals(0f, reduced.titleOffsetYDp, 0f)
    assertTrue("fade morbido in corso: ${reduced.titleAlpha}", reduced.titleAlpha in 0.2f..0.8f)
  }

  @Test
  fun `FluidConfirmationState gestisce show, showFromButton, default holdDurationMs e dismiss`() {
    val state = FluidConfirmationState()
    assertFalse(state.visible)
    assertFalse(state.isVisible)

    state.show(title = "Salvato", subtitle = "Documento sincronizzato", preset = FluidConfirmationPreset.Saved)
    assertTrue(state.visible)
    assertTrue(state.isVisible)
    assertEquals("Salvato", state.title)
    assertEquals("Documento sincronizzato", state.subtitle)
    assertEquals(FluidConfirmationPreset.Saved, state.preset)
    assertEquals(FluidConfirmationDefaults.DefaultHoldDurationMs, state.holdDurationMs)

    val sweepController = FluidSweepController()
    sweepController.updateHostBounds(Rect(0f, 0f, 400f, 800f))
    sweepController.registerButtonOrigin("btn", Rect(20f, 680f, 380f, 750f))
    sweepController.markButtonPressed("btn")
    state.showFromButton(
      title = "Accesso riuscito",
      preset = FluidConfirmationPreset.SignedIn,
      controller = sweepController,
      actionLabel = "Continua",
    )
    assertTrue(state.visible)
    assertEquals("Continua", state.actionLabel)
    assertNull(state.holdDurationMs)
    assertTrue("origine catturata dal tasto premuto", state.sweepOrigin is FluidSweepOrigin.FromButton)

    state.dismiss()
    assertFalse(state.visible)
  }

  @Test
  fun `tutti i preset garantiscono contrasto WCAG almeno 4,5 a 1 in chiaro e scuro su qualsiasi sfondo`() {
    val presets = listOf(
      FluidConfirmationPreset.Success,
      FluidConfirmationPreset.Sent,
      FluidConfirmationPreset.Saved,
      FluidConfirmationPreset.SignedIn,
      FluidConfirmationPreset.Verified,
      FluidConfirmationPreset.Custom(palette = FluidSweepPalette.Sunset),
      FluidConfirmationPreset.Custom(palette = FluidSweepPalette.Mono),
      FluidConfirmationPreset.Custom(palette = FluidSweepPalette.fromAccent(Color(0xFF0EA5E9))),
    )
    val worstPages = listOf(Color.White, Color.Black)

    for (preset in presets) {
      for (dark in listOf(false, true)) {
        val c = FluidConfirmationDefaults.colors(preset = preset, isDark = dark)
        assertNotNull(c)
        for (page in worstPages) {
          val effectiveBg = c.scrim.compositeOver(page)
          val titleCr = contrastRatio(c.title, effectiveBg)
          val subtitleCr = contrastRatio(c.subtitle, effectiveBg)
          assertTrue("$preset dark=$dark page=$page: titolo contrasto $titleCr < 4.5", titleCr >= 4.5f)
          assertTrue("$preset dark=$dark page=$page: sottotitolo contrasto $subtitleCr < 4.5", subtitleCr >= 4.5f)

          val effectiveMedallion = c.medallionFill.compositeOver(effectiveBg)
          val iconCr = contrastRatio(c.iconTint, effectiveMedallion)
          assertTrue("$preset dark=$dark page=$page: icona medaglione contrasto $iconCr < 4.5", iconCr >= 4.5f)

          val effectiveAction = c.actionFill.compositeOver(effectiveBg)
          val actionCr = contrastRatio(c.actionContent, effectiveAction)
          assertTrue("$preset dark=$dark page=$page: azione contrasto $actionCr < 4.5", actionCr >= 4.5f)
        }
      }
    }
  }
}
