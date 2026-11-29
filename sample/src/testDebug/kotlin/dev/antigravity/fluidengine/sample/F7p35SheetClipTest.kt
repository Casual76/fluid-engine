@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.fluidPressClip
import dev.antigravity.fluidengine.ui.fluid.gelPose
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * F7.35 · Il tasto in alto in un foglio, premuto e trascinato, resta dentro il foglio (la forma che ritaglia il contenuto),
 * non solo dentro lo schermo.
 *
 * Il foglio di vetro (`FluidGlassModalSheet`), l'avviso e il popover ritagliano il loro contenuto alla forma (`.clip`), e
 * dichiarano quel ritaglio col modificatore `fluidPressClip` subito prima: qui la stessa catena, un foglio staccato dai bordi
 * (8 dp di lato, angoli da 38 dp) con la X di vetro vera (`FluidGlassIconButtonCore`, Liquid, 46 dp) a 16 dp dai bordi in alto
 * a destra. Il dito vero la tiene e va verso il bordo del foglio e nel suo angolo. Il vetro disegnato (centro dal layer della
 * pressione, mezzi lati dalla posa) resta nel rettangolo del foglio e il tondo dell'angolo del vetro nell'arco dell'angolo del
 * foglio. Senza la dichiarazione lo stesso tasto esce dal foglio: è il difetto che il ritaglio taglierebbe.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-mdpi")
class F7p35SheetClipTest {

  @get:Rule val compose = createComposeRule()

  private lateinit var press: FluidPressState
  private var content: LayoutCoordinates? = null
  private val lens = 46f
  private val sheet = Rect(8f, 80f, 403f, 680f)
  private val radius = 38f
  private val declared = mutableStateOf(true)

  @After fun reset() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun show() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(true)
    compose.mainClock.autoAdvance = false
    val shape = RoundedCornerShape(radius.dp)
    val inset = (48f - lens) / 2f
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF15171A)))
          key(declared.value) {
            val state = rememberFluidPressState(FluidPressFeedback.ExpandRound)
            SideEffect {
              // M2 (28/11): un tasto da solo segue il dito come l'engine 3 e da 16 dp non arriva all'arco; la tenuta si
              // misura con l'elastico di F7.23, quello della capsula di un gruppo.
              state.follow = dev.antigravity.fluidengine.ui.fluid.FluidPressFollow.Capsule
              press = state
            }
            Box(
              Modifier
                .offset(sheet.left.dp, sheet.top.dp)
                .size(sheet.width.dp, sheet.height.dp)
                .background(Color(0xFF2A2E33), shape)
                .then(if (declared.value) Modifier.fluidPressClip(shape) else Modifier)
                .clip(shape),
            ) {
              Box(Modifier.offset((sheet.width - 16f - lens - inset).dp, (16f - inset).dp)) {
                FluidGlassIconButtonCore(
                  onClick = {},
                  modifier = Modifier.testTag("chiudi"),
                  backdrop = page,
                  enabled = true,
                  selected = false,
                  shape = FluidCapsuleShape,
                  onLongClick = null,
                  size = FluidGlassSize.Regular,
                  haptic = null,
                  longClickHaptic = null,
                  press = state,
                  lens = lens.dp,
                ) {
                  Box(Modifier.fillMaxSize().onPlaced { content = it })
                }
              }
            }
          }
        }
      }
    }
    frames(30)
  }

  private fun frames(count: Int) = repeat(count) {
    compose.mainClock.advanceTimeByFrame()
    Snapshot.sendApplyNotifications()
  }

  private fun contentInWindow(): Rect {
    val here = content!!
    return here.findRootCoordinates().localBoundingBoxOf(here, clipBounds = false)
  }

  /** Quanto il vetro disegnato esce dal foglio, in px: dai lati e dall'arco dell'angolo in alto a destra. */
  private fun outside(): Float {
    val pose = press.gelPose(lens, lens, 1f)
    val c = contentInWindow().center
    val hx = lens / 2f * pose.scaleX + abs(pose.tip.x)
    val hy = lens / 2f * pose.scaleY + abs(pose.tip.y)
    var worst = maxOf(0f, sheet.left - (c.x - hx), sheet.top - (c.y - hy), c.x + hx - sheet.right, c.y + hy - sheet.bottom)
    val half = min(hx, hy)
    val gx = c.x + hx - half
    val gy = c.y - hy + half
    val ax = sheet.right - radius
    val ay = sheet.top + radius
    if (gx > ax && gy < ay) worst = max(worst, hypot(gx - ax, gy - ay) + half - radius)
    return worst
  }

  private fun gesture(to: Offset): Float {
    val start = contentInWindow().center
    val node = compose.onNodeWithTag("chiudi")
    node.performTouchInput { down(center) }
    frames(2)
    val travel = to - start
    val steps = max(1, (travel.getDistance() / 2f).toInt())
    var worst = 0f
    var done = 0
    while (done < steps) {
      val chunk = minOf(4, steps - done)
      node.performTouchInput { repeat(chunk) { moveBy(travel / steps.toFloat(), delayMillis = 4L) } }
      done += chunk
      frames(1)
      worst = max(worst, outside())
    }
    repeat(20) {
      frames(1)
      worst = max(worst, outside())
    }
    node.performTouchInput { up() }
    frames(90)
    return worst
  }

  private fun targets(): List<Pair<String, Offset>> {
    val cx = sheet.right - 16f - lens / 2f
    val cy = sheet.top + 16f + lens / 2f
    return listOf(
      "di lato" to Offset(sheet.right - 1f, cy),
      "in su" to Offset(cx, sheet.top + 1f),
      "nell'angolo" to Offset(sheet.right - 1f, sheet.top + 1f),
    )
  }

  @Test fun theCloseButtonOfASheetPressedAndDraggedStaysInsideTheSheet() {
    show()
    val lines = mutableListOf<String>()
    var failed = false
    for (declare in listOf(false, true)) {
      declared.value = declare
      frames(30)
      for ((direction, to) in targets()) {
        val out = gesture(to)
        val line = "F7.35 foglio ${if (declare) "dichiarato" else "senza dichiarazione"}, $direction: esce di ${"%.1f".format(out)} px"
        println(line)
        lines += line
        if (declare && out > 0.5f) failed = true
        if (!declare && direction == "nell'angolo") {
          assertTrue("senza la dichiarazione il vetro esce dal foglio (la misura vede il difetto): $line", out > 3f)
        }
      }
    }
    assertTrue("il vetro premuto e trascinato esce dal foglio:\n${lines.joinToString("\n")}", !failed)
  }
}
