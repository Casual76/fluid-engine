@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGel
import dev.antigravity.fluidengine.ui.fluid.FluidGelPose
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressFollow
import dev.antigravity.fluidengine.ui.fluid.fluidPressClip
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.fluidGelPose
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.keep
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.min

/**
 * F7.35b · Le pose di ogni fotogramma per i fogli del banco (`tools/glassbench`, lo shader vero del vetro), col dito vero sul
 * tasto vero, in tre varianti della stessa pressione:
 *  - `d9a1c42`: la posa senza bordi (il vetro esce);
 *  - `f7-35`: la F7.35, il centro tenuto con la fascia (il vetro frena e si ferma prima del bordo);
 *  - `f7-35b`: quella di adesso (il vetro si posa sul bordo e si schiaccia).
 *
 * Due scene, come le ha chieste l'orchestratore: il tondo Liquid (46 dp, `ExpandRound`) a 16 dp dai bordi in alto a sinistra
 * portato nell'angolo, e la capsula di un gruppo della toolbar (tre tasti, 138 × 46 dp, `Expand`, deriva dei pezzi fusi)
 * a 16 dp dal bordo sinistro, tirata di lato. Ogni scena: contatto, spinta, venti fotogrammi fermi, rilascio. I CSV vanno in
 * `build/reports/f7-35b/`.
 *
 * M2 (28/11): la tenuta vale solo dentro un contenitore che ritaglia, e la scena ne dichiara uno grande quanto la finestra;
 * le pose sono quelle dell'elastico di F7.23 (`FluidPressFollow.Capsule`), come i fogli del banco le hanno sempre avute.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-mdpi")
class F7p35bFramesTest {

  @get:Rule val compose = createComposeRule()

  private lateinit var press: FluidPressState
  private var content: LayoutCoordinates? = null
  private val out = File("build/reports/f7-35b").apply { mkdirs() }

  @After fun reset() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frames(count: Int) = repeat(count) {
    compose.mainClock.advanceTimeByFrame()
    Snapshot.sendApplyNotifications()
  }

  private fun show(feedback: FluidPressFeedback, left: Float, top: Float, width: Float, height: Float) {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(true)
    compose.mainClock.autoAdvance = false
    val inset = (48f - height) / 2f
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize().fluidPressClip(RectangleShape)) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF15171A)))
          val state = rememberFluidPressState(feedback)
          SideEffect {
            state.follow = FluidPressFollow.Capsule
            press = state
          }
          Box(Modifier.offset(left.dp, (top - inset).dp)) {
            FluidGlassIconButtonCore(
              onClick = {},
              modifier = Modifier.testTag("tasto"),
              backdrop = page,
              enabled = true,
              selected = false,
              shape = FluidCapsuleShape,
              onLongClick = null,
              size = FluidGlassSize.Regular,
              haptic = null,
              longClickHaptic = null,
              press = state,
              lens = height.dp,
              lensWidth = width.dp,
            ) {
              Box(Modifier.fillMaxSize().onPlaced { content = it })
            }
          }
        }
      }
    }
    frames(30)
  }

  private class Row(val variant: String, val frame: Int, val ms: Long, val phase: String, val pose: FluidGelPose)

  /**
   * Un gesto: giù in [touch] (nel bersaglio), poi un evento ogni 4 ms e 2 px fino a [to] (nella finestra), venti fotogrammi
   * fermo, su, trenta fotogrammi. A ogni fotogramma le tre varianti, con la deriva di [reach].
   */
  private fun record(name: String, touch: Offset, to: Offset, width: Float, height: Float, reach: Float): List<Row> {
    val here = content!!
    val rest = here.findRootCoordinates().localBoundingBoxOf(here, clipBounds = false)
    val rows = mutableListOf<Row>()
    var frame = 0
    val t0 = compose.mainClock.currentTime
    fun sample(phase: String) {
      val room = press.room
      val free = fluidGelPose(press.feedback, press.progress, press.lean, press.fingerSpeed, press.glow, width, height, 1f,
        false, reach)
      val stopped = if (room == null) free else {
        val hx = width / 2f * free.scaleX + abs(free.tip.x)
        val hy = height / 2f * free.scaleY + abs(free.tip.y)
        free.copy(drift = room.keep(free.drift, hx, hy, width / 2f, height / 2f, knee = 0.25f * min(width, height)))
      }
      val now = fluidGelPose(press.feedback, press.progress, press.lean, press.fingerSpeed, press.glow, width, height, 1f,
        false, reach, room)
      val ms = compose.mainClock.currentTime - t0
      rows += Row("d9a1c42", frame, ms, phase, free)
      rows += Row("f7-35", frame, ms, phase, stopped)
      rows += Row("f7-35b", frame, ms, phase, now)
      frame++
    }
    val node = compose.onNodeWithTag("tasto")
    node.performTouchInput { down(touch) }
    frames(1)
    sample("contatto")
    // Il dito nella finestra: il bersaglio sta attorno alla lente, di quanto la lente è più piccola di 48 dp.
    val start = rest.topLeft + touch - Offset((maxOf(width, 48f) - width) / 2f, (48f - height) / 2f)
    val travel = to - start
    val steps = (travel.getDistance() / 2f).toInt().coerceAtLeast(1)
    var done = 0
    while (done < steps) {
      val chunk = minOf(4, steps - done)
      node.performTouchInput { repeat(chunk) { moveBy(travel / steps.toFloat(), delayMillis = 4L) } }
      done += chunk
      frames(1)
      sample("spinta")
    }
    repeat(20) { frames(1); sample("fermo") }
    node.performTouchInput { up() }
    repeat(30) { frames(1); sample("rilascio") }
    val csv = StringBuilder("variante,fotogramma,ms,fase,cx,cy,w,h,growth,inv_xx,inv_xy,inv_yy,tip_x,tip_y,drift_x,drift_y,content_x,content_y\n")
    for (r in rows) {
      val p = r.pose
      csv.append(String.format(Locale.ROOT, "%s,%d,%d,%s,%.3f,%.3f,%.1f,%.1f,%.6f,%.6f,%.6f,%.6f,%.4f,%.4f,%.4f,%.4f,%.6f,%.6f\n",
        r.variant, r.frame, r.ms, r.phase, rest.center.x, rest.center.y, width, height, p.growth, p.invXX, p.invXY, p.invYY,
        p.tip.x, p.tip.y, p.drift.x, p.drift.y, p.contentX, p.contentY))
    }
    File(out, "$name.csv").writeText(csv.toString())
    return rows
  }

  /** Il vetro disegnato di una posa, nella finestra: sinistra, alto, destra, basso. */
  private fun box(row: Row, cx: Float, cy: Float, width: Float, height: Float): FloatArray {
    val p = row.pose
    val hx = width / 2f * p.scaleX + abs(p.tip.x)
    val hy = height / 2f * p.scaleY + abs(p.tip.y)
    return floatArrayOf(cx + p.drift.x - hx, cy + p.drift.y - hy, cx + p.drift.x + hx, cy + p.drift.y + hy)
  }

  private fun summary(name: String, rows: List<Row>, width: Float, height: Float) {
    val here = content!!
    val c = here.findRootCoordinates().localBoundingBoxOf(here, clipBounds = false).center
    for (variant in listOf("d9a1c42", "f7-35", "f7-35b")) {
      val mine = rows.filter { it.variant == variant }
      val worst = mine.maxOf { r -> box(r, c.x, c.y, width, height).let { maxOf(0f, -it[0], -it[1]) } }
      val nearest = mine.minOf { r -> box(r, c.x, c.y, width, height).let { min(it[0], it[1]) } }
      val flat = mine.minOf { it.pose.scaleX / it.pose.scaleY.coerceAtLeast(1e-6f) }
      println("F7.35b $name $variant: esce al più di ${"%.2f".format(worst)} px, lato più vicino ${"%.2f".format(nearest)} px, " +
        "largo/alto minimo ${"%.3f".format(flat)}")
    }
    val after = rows.filter { it.variant == "f7-35b" }
    assertTrue("$name: dopo resta dentro", after.all { r -> box(r, c.x, c.y, width, height).let { it[0] > -0.5f && it[1] > -0.5f } })
  }

  @Test fun theRoundLiquidButtonPushedIntoTheTopLeftCorner() {
    val lens = 46f
    // Il bersaglio da 48 dp ha la lente da 46 al centro: il bersaglio a 15 dp, la lente a 16.
    show(FluidPressFeedback.ExpandRound, 15f, 16f, lens, lens)
    val rows = record("tondo-angolo", Offset(24f, 24f), Offset(1f, 1f), lens, lens, FluidGel.DriftReach)
    summary("tondo nell'angolo", rows, lens, lens)
  }

  @Test fun theCapsuleOfAToolbarGroupPushedSideways() {
    val width = 138f
    val height = 46f
    show(FluidPressFeedback.Expand, 16f, 300f, width, height)
    // Il dito sul primo dei tre tasti del gruppo, poi verso il bordo sinistro.
    val rows = record("capsula-lato", Offset(23f, 24f), Offset(1f, 323f), width, height, FluidGel.FusedDriftReach)
    summary("capsula di lato", rows, width, height)
  }
}
