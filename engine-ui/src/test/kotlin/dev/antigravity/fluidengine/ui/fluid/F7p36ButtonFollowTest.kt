package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * M2 · Il tasto da solo segue il dito con la fisica del movimento dell'engine 3 (la scelta di Alessio del 28/11: «come è
 * nella versione dell'engine 4, ma con la fisica di movimento dell'engine 3»), la capsula di un gruppo con l'elastico di
 * oggi (F7.23). L'aspetto (la crescita del 35% del tondo Liquid, la luce, il simbolo sfocato) non cambia.
 *
 * Il metro è l'engine 3.1.3 (`engine3-lettura`, `FluidPress.kt:533-544`): deriva `m · tanh(0,05 · strada / m)` asse per
 * asse, allungamento `0,1 · |strada| / M` sulla scala, ritorno della strada con la molla critica (1; 300). Qui le stesse
 * formule ([fluidPressTransform], che il vetro di prima usa ancora) contro la posa Liquid del tasto da solo.
 */
class F7p36ButtonFollowTest {
  private val d = 44f

  private fun button(lean: Offset, progress: Float = 1f, width: Float = d, height: Float = d, reach: Float = FluidGel.DriftReach,
    feedback: FluidPressFeedback = FluidPressFeedback.ExpandRound) =
    fluidGelPose(feedback, progress, lean, Offset(900f, 0f), Offset(width / 2f, height / 2f), width, height, 1f, false,
      reach, follow = FluidPressFollow.Button)

  private fun capsule(lean: Offset, speed: Offset = Offset.Zero) =
    fluidGelPose(FluidPressFeedback.ExpandRound, 1f, lean, speed, Offset(d / 2f, d / 2f), d, d, 1f, false,
      follow = FluidPressFollow.Capsule)

  private fun engine3(lean: Offset, width: Float = d, height: Float = d) =
    fluidPressTransform(FluidPressFeedback.ExpandRound, 1f, lean, width, height, 1f, false)

  @Test fun theTableAgainstEngine3AndR8() {
    println("M2 | strada (dp) | engine 3 deriva | R8 (F7.23) deriva | M2 deriva | engine 3 allungamento | M2 allungamento")
    for (travel in listOf(20f, 50f, 100f, 200f)) {
      val lean = Offset(0f, travel)
      val e3 = engine3(lean)
      val m2 = button(lean)
      val r8 = capsule(lean)
      println("M2 | $travel | ${"%.1f".format(e3.translationY)} | ${"%.1f".format(r8.drift.y)} | ${"%.1f".format(m2.drift.y)} | " +
        "${"%.3f".format(e3.scaleY / e3.scaleX)} | ${"%.3f".format(m2.scaleY / m2.scaleX)}")
      assertEquals("deriva dell'engine 3 a $travel dp", e3.translationY, m2.drift.y, 1e-4f)
      assertEquals("di traverso non si sposta", 0f, m2.drift.x, 0f)
    }
  }

  @Test fun theDriftIsEngine3OnEachAxis() {
    for (lean in listOf(Offset(-30f, 9f), Offset(70f, 70f), Offset(-150f, -20f), Offset(400f, 0f))) {
      val e3 = engine3(lean)
      val m2 = button(lean)
      assertEquals(e3.translationX, m2.drift.x, 1e-4f)
      assertEquals(e3.translationY, m2.drift.y, 1e-4f)
    }
    // Il 5% della strada all'inizio, mai oltre il lato corto.
    assertEquals(0.05f, button(Offset(1f, 0f)).drift.x, 1e-4f)
    assertTrue(button(Offset(10_000f, 0f)).drift.x <= d)
  }

  @Test fun theStretchIsEngine3AlongTheFingerWithTheGrowthOfToday() {
    val growth = 1f + FluidGel.RoundGrowth
    for (travel in listOf(20f, 50f, 100f, 150f)) {
      val m2 = button(Offset(travel, 0f))
      // Lungo il dito: la crescita di oggi più l'allungamento dell'engine 3; di traverso, la crescita e basta.
      assertEquals("lungo il dito a $travel dp", growth + 0.1f * travel / d, m2.scaleX, 1e-4f)
      assertEquals("di traverso a $travel dp", growth, m2.scaleY, 1e-4f)
      // Una matrice di flessione con determinante uno, come vuole lo shader.
      assertEquals(1f, m2.invXX * m2.invYY - m2.invXY * m2.invXY, 1e-5f)
      assertEquals(0f, m2.invXY, 0f)
    }
    // In diagonale si allunga sulle due assi insieme, come il layer dell'engine 3.
    val diagonal = button(Offset(60f, 60f))
    val e3 = engine3(Offset(60f, 60f))
    assertEquals(e3.scaleX - 1.5f, diagonal.scaleX - growth, 1e-4f)
    assertEquals(e3.scaleY - 1.5f, diagonal.scaleY - growth, 1e-4f)
  }

  @Test fun theStretchStaysInsideTheCaptureMarginOfTheGel() {
    val press = FluidPressState(CoroutineScope(SupervisorJob()), FluidPressFeedback.ExpandRound)
    val geometry = FluidGlassPressGeometry(press, reducedMotion = false)
    for ((w, h) in listOf(d to d, 158f to d)) {
      val margin = geometry.margin(w, h, 1f)
      for (travel in listOf(50f, 200f, 400f, 2000f)) {
        for (lean in listOf(Offset(travel, 0f), Offset(0f, travel), Offset(travel, travel))) {
          val feedback = if (w == h) FluidPressFeedback.ExpandRound else FluidPressFeedback.Expand
          val pose = button(lean, width = w, height = h, feedback = feedback)
          val growth = 1f + fluidGelGrowth(feedback, w, h, 1f)
          // Oltre la taglia cresciuta il vetro allungato (e la punta) resta dentro il margine della cattura.
          val outX = w / 2f * pose.scaleX + abs(pose.tip.x) - w / 2f
          val outY = h / 2f * pose.scaleY + abs(pose.tip.y) - h / 2f
          assertTrue("$w x $h, strada $lean: ${outX} px fuori in x, margine $margin", outX <= margin)
          assertTrue("$w x $h, strada $lean: ${outY} px fuori in y, margine $margin", outY <= margin)
          assertTrue(pose.scaleX >= growth - 1e-4f && pose.scaleY >= growth - 1e-4f)
        }
      }
    }
  }

  @Test fun aFusedButtonKeepsTheMarginOfItsCluster() {
    for (travel in listOf(10f, 100f, 1000f, 100_000f)) {
      val pose = button(Offset(travel, travel), reach = FluidGel.FusedDriftReach)
      assertTrue(pose.drift.x <= FluidGel.FusedDriftReach * d && pose.drift.y <= FluidGel.FusedDriftReach * d)
    }
    // All'inizio è l'engine 3, il 5% della strada.
    assertEquals(0.05f, button(Offset(1f, 0f), reach = FluidGel.FusedDriftReach).drift.x, 1e-3f)
  }

  @Test fun theCapsuleOfAGroupKeepsTheElasticOfF7p23ToTheBit() {
    for (lean in listOf(Offset(40f, 0f), Offset(-30f, 9f), Offset(120f, 80f))) {
      val default = fluidGelPose(FluidPressFeedback.Expand, 1f, lean, Offset(300f, 0f), Offset(20f, 20f), 138f, 46f, 1f, false)
      val capsule = fluidGelPose(FluidPressFeedback.Expand, 1f, lean, Offset(300f, 0f), Offset(20f, 20f), 138f, 46f, 1f, false,
        follow = FluidPressFollow.Capsule)
      assertEquals(default, capsule)
      assertEquals(fluidGelDrift(lean, 46f, FluidGel.DriftReach), capsule.drift)
    }
  }

  @Test fun reducedMotionStillHasNoDriftAndNoStretch() {
    val pose = fluidGelPose(FluidPressFeedback.ExpandRound, 1f, Offset(200f, 50f), Offset.Zero, Offset.Zero, d, d, 1f, true,
      follow = FluidPressFollow.Button)
    assertEquals(Offset.Zero, pose.drift)
    assertEquals(1f, pose.invXX, 0f)
    assertEquals(1f, pose.invYY, 0f)
  }

  private class Frames(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      delay(8L)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  private class Scale(override val scaleFactor: Float) : MotionDurationScale

  /**
   * Il tasto da solo (di serie) col vetro Liquid: niente velocità filtrata (nessun fotogramma chiesto per lei), e al
   * rilascio la strada torna con la molla critica dell'engine 3, senza passare oltre il riposo. La capsula torna con il
   * rimbalzo di F7.23.
   */
  @Test fun theLoneButtonReturnsLikeEngine3AndTheCapsuleWithItsRebound() = runTest {
    for (follow in FluidPressFollow.entries) {
      val job = SupervisorJob()
      val scope = CoroutineScope(coroutineContext.minusKey(Job) + job + Frames(testScheduler) + Scale(1f))
      val state = FluidPressState(scope, FluidPressFeedback.ExpandRound)
      if (follow == FluidPressFollow.Capsule) state.follow = follow
      assertEquals("di serie un tasto da solo", FluidPressFollow.Button, FluidPressState(scope, FluidPressFeedback.Expand).follow)
      state.bindGel(1)
      try {
        state.touchDown(Offset(22f, 22f), 0L)
        state.press()
        var t = 0L
        repeat(40) {
          t += 4L
          state.touchMove(Offset(-2f, 0f), t, 1f, grainEnabled = false)
          advanceTimeBy(4L)
          runCurrent()
        }
        if (follow == FluidPressFollow.Button) assertEquals("niente velocità filtrata", Offset.Zero, state.fingerSpeed)
        else assertTrue("la capsula la segue", state.fingerSpeed.x < -100f)
        state.touchEnd()
        state.release()
        var beyond = 0f
        var turns = 0
        var previous = state.lean.x
        repeat(120) {
          advanceTimeBy(8L)
          runCurrent()
          beyond = max(beyond, state.lean.x)
          if (state.lean.x < previous - 1e-3f) turns++
          previous = state.lean.x
        }
        assertEquals(0f, state.lean.x, 0.05f)
        if (follow == FluidPressFollow.Button) {
          assertEquals("il tasto da solo non passa oltre il riposo", 0f, beyond, 1e-3f)
          assertEquals("e torna senza mai invertire", 0, turns)
        } else {
          assertTrue("la capsula passa oltre il riposo e torna: $beyond", beyond > 0.5f)
        }
      } finally {
        state.bindGel(-1)
        job.cancel()
      }
    }
  }
}
