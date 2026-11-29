@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButtonCore
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressFollow
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.fluidGelDrift
import dev.antigravity.fluidengine.ui.fluid.fluidGelPose
import dev.antigravity.fluidengine.ui.fluid.fluidPressClip
import dev.antigravity.fluidengine.ui.fluid.gelPose
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidPressState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.max

/**
 * F7.35 · I tasti ai bordi che crescono restano dentro lo schermo.
 *
 * Alessio (28/11): «i tasti ai bordi in alto, se tenuti premuti, non devono finire fuori dallo schermo». Qui il tasto tondo
 * di vetro vero (`FluidGlassIconButtonCore`, lente da 46 dp come i vetri delle barre) a 16 dp dai due bordi di ogni angolo
 * di un telefono da 411 × 891 dp, come i tasti delle barre in alto e in basso (`FluidMetrics`, toolbar: «dai bordi 16 dp»).
 * Il dito vero (`performTouchInput`, un evento ogni 4 ms) scende al centro, lo tiene premuto e scorre fino a un pixel dal
 * bordo: verso il lato, verso l'alto o il basso, verso l'angolo. Il dito non può uscire dallo schermo, il vetro sì.
 *
 * A ogni fotogramma il vetro **disegnato**, in pixel della finestra (mdpi: un dp è un pixel), per le strade del vetro
 * premuto:
 *  - **Liquid da solo**: il centro è quello del layer della pressione (`gelTranslation`, letto dalle coordinate del
 *    contenuto, che sta dentro il layer), i mezzi lati quelli del campo (`gelPose`: crescita, flessione, rigonfiamento);
 *  - **la capsula** dei gruppi della toolbar e della capsula fluttuante (`FluidPressFeedback.Expand`, +10%), come sopra;
 *  - **Liquid in un contenitore** (`FluidGlassContainer(spacing = 0.dp)`, il pezzo non fuso, come in Robolectric si può
 *    disegnare): la posa del pezzo (`gelPose`);
 *  - **Classic** (verdetti degli shader rifiutati, il vetro di ripiego): il riquadro del layer della pressione
 *    (`fluidGlassPressLayer`, scala e traslazione vere) dalle coordinate del contenuto.
 *
 * Su `d9a1c42` (la prova rossa) il tondo Liquid esce di 10,4 px di lato e 4,4 nell'angolo, lo stesso il pezzo, la capsula di
 * 3,9, il Classic, che cresce di più ma si sposta appena, di 1,2.
 *
 * F7.35b (la scelta di Alessio del 28/11): spinto contro il bordo il vetro **si schiaccia**, appoggiato al bordo, invece di
 * fermarsi prima. `theLiquidGlassPushedAgainstTheEdgeFlattens` è rossa sulla F7.35. Dopo la correzione (F7.35, `FluidPressRoom`) niente esce, e un tasto lontano dai bordi
 * si sposta col suo elastico al bit.
 *
 * M2 (la scelta di Alessio del 28/11): la tenuta e lo schiacciamento valgono **solo dentro un contenitore che ritaglia**
 * (fogli, popover, avvisi: `fluidPressClip`); in una pagina il bordo dello schermo non tiene il tasto, che si muove come
 * nell'engine 3 (`F7p36ToolbarDragTest`). Qui la scena dichiara un contenitore grande quanto la finestra, così queste prove
 * misurano la tenuta come prima. Un tasto da solo segue il dito come l'engine 3 (`FluidPressFollow.Button`): la spinta
 * contro il bordo la fa la capsula, che segue il dito con l'elastico di F7.23.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-mdpi")
class F7p35EdgeGlassTest {

  @get:Rule val compose = createComposeRule()

  private lateinit var press: FluidPressState
  private var content: LayoutCoordinates? = null
  private val lens = 46f
  /** La radice della composizione, cioè la finestra (letta, non supposta: le barre di sistema possono toglierne). */
  private var windowWidth = 411f
  private var windowHeight = 891f
  private val margin = 16f

  /**
   * Le strade del vetro premuto. [Capsule] è la pressione dei gruppi della toolbar e delle capsule (`FluidPressFeedback.Expand`,
   * +10% col tetto di 16 dp), le altre quella del tasto tondo (`ExpandRound`, +35% in Liquid, +50% in Classic).
   */
  private enum class Path { Liquid, Piece, Classic, Capsule }

  @After fun reset() {
    FluidGlassDiagnostics.resetForTesting()
  }

  /** Dove sta la lente adesso: ogni posto nuovo è un tasto nuovo (`key`), con una pressione sua. */
  private val spot = mutableStateOf(Offset.Zero)

  /**
   * Una composizione per prova (il materiale si sceglie prima, coi verdetti degli shader): il tasto con la lente in
   * [spot]. Il bersaglio del tocco è di 48 dp, la lente al centro.
   */
  private fun show(path: Path) {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(path != Path.Classic)
    val feedback = if (path == Path.Capsule) FluidPressFeedback.Expand else FluidPressFeedback.ExpandRound
    compose.mainClock.autoAdvance = false
    val inset = (48f - lens) / 2f
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize().fluidPressClip(RectangleShape)) {
          Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFF15171A)))
          val at = spot.value
          key(at) {
            val state = rememberFluidPressState(feedback)
            SideEffect { press = state }
            val button: @Composable () -> Unit = {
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
                lens = lens.dp,
              ) {
                Box(Modifier.fillMaxSize().onPlaced { content = it })
              }
            }
            Box(Modifier.offset((at.x - inset).dp, (at.y - inset).dp)) {
              if (path == Path.Piece) FluidGlassContainer(spacing = 0.dp) { button() } else button()
            }
          }
        }
      }
    }
    frames(30)
    val root = content!!.findRootCoordinates().size
    windowWidth = root.width.toFloat()
    windowHeight = root.height.toFloat()
  }

  private fun place(lensLeft: Float, lensTop: Float) {
    spot.value = Offset(lensLeft, lensTop)
    frames(30)
  }

  private fun frames(count: Int) = repeat(count) {
    compose.mainClock.advanceTimeByFrame()
    Snapshot.sendApplyNotifications()
  }

  /** Il riquadro del contenuto come lo mette il layer della pressione, nella finestra, senza ritagli. */
  private fun contentInWindow(): Rect {
    val here = content!!
    return here.findRootCoordinates().localBoundingBoxOf(here, clipBounds = false)
  }

  /** Il vetro disegnato adesso, nella finestra. [rest] è la lente ferma. */
  private fun drawn(path: Path, rest: Rect): Rect {
    if (path == Path.Classic) return contentInWindow()
    val pose = press.gelPose(lens, lens, 1f)
    val center = if (path == Path.Piece) rest.center + pose.drift else contentInWindow().center
    val halfX = lens / 2f * pose.scaleX + abs(pose.tip.x)
    val halfY = lens / 2f * pose.scaleY + abs(pose.tip.y)
    return Rect(center.x - halfX, center.y - halfY, center.x + halfX, center.y + halfY)
  }

  /** Quanto il vetro esce dalla finestra, in px: il lato peggiore. */
  private fun overflow(r: Rect): Float =
    maxOf(0f, -r.left, -r.top, r.right - windowWidth, r.bottom - windowHeight)

  /**
   * Un gesto: giù al centro della lente, poi un evento ogni 4 ms e 2 px fino a [to] (nella finestra), un fotogramma ogni
   * quattro eventi, venti fotogrammi fermo; su, e il ritorno finito. Restituisce quanto il vetro è uscito al più.
   */
  private fun gesture(path: Path, to: Offset): Float {
    val rest = contentInWindow()
    val start = rest.center
    val node = compose.onNodeWithTag("tasto")
    node.performTouchInput { down(center) }
    frames(2)
    val travel = to - start
    val steps = max(1, (travel.getDistance() / 2f).toInt())
    var worst = 0f
    var done = 0
    while (done < steps) {
      val chunk = minOf(4, steps - done)
      node.performTouchInput {
        repeat(chunk) { moveBy(travel / steps.toFloat(), delayMillis = 4L) }
      }
      done += chunk
      frames(1)
      worst = max(worst, overflow(drawn(path, rest)))
    }
    repeat(20) {
      frames(1)
      worst = max(worst, overflow(drawn(path, rest)))
    }
    node.performTouchInput { up() }
    frames(90)
    assertEquals("il ritorno finisce", Offset.Zero, press.lean)
    val back = contentInWindow()
    assertTrue("il vetro torna al suo posto: $back invece di $rest",
      abs(back.left - rest.left) < 0.5f && abs(back.top - rest.top) < 0.5f)
    return worst
  }

  private data class Corner(val name: String, val lensLeft: Float, val lensTop: Float, val dx: Int, val dy: Int)

  private fun corners() = listOf(
    Corner("in alto a sinistra", margin, margin, -1, -1),
    Corner("in alto a destra", windowWidth - margin - lens, margin, 1, -1),
    Corner("in basso a sinistra", margin, windowHeight - margin - lens, -1, 1),
    Corner("in basso a destra", windowWidth - margin - lens, windowHeight - margin - lens, 1, 1),
  )

  /** Le tre direzioni di un angolo: verso il lato, verso l'alto o il basso, verso l'angolo; il dito a 1 px dal bordo. */
  private fun targets(c: Corner): List<Pair<String, Offset>> {
    val cx = c.lensLeft + lens / 2f
    val cy = c.lensTop + lens / 2f
    val edgeX = if (c.dx < 0) 1f else windowWidth - 1f
    val edgeY = if (c.dy < 0) 1f else windowHeight - 1f
    return listOf(
      "di lato" to Offset(edgeX, cy),
      (if (c.dy < 0) "in su" else "in giù") to Offset(cx, edgeY),
      "nell'angolo" to Offset(edgeX, edgeY),
    )
  }

  private fun survey(path: Path): List<String> {
    val failures = mutableListOf<String>()
    show(path)
    println("F7.35 finestra ${windowWidth} x ${windowHeight} px")
    for (c in corners()) {
      for ((direction, to) in targets(c)) {
        place(c.lensLeft, c.lensTop)
        val out = gesture(path, to)
        val line = "F7.35 $path, ${c.name}, $direction: esce di ${"%.1f".format(out)} px"
        println(line)
        if (out > 0.5f) failures += line
      }
    }
    return failures
  }

  @Test fun theLiquidGlassPressedAndDraggedStaysOnScreen() {
    val failures = survey(Path.Liquid)
    assertTrue("il vetro Liquid premuto e trascinato esce dallo schermo:\n${failures.joinToString("\n")}", failures.isEmpty())
  }

  @Test fun theLiquidPieceOfAContainerPressedAndDraggedStaysOnScreen() {
    val failures = survey(Path.Piece)
    assertTrue("il pezzo Liquid premuto e trascinato esce dallo schermo:\n${failures.joinToString("\n")}", failures.isEmpty())
  }

  @Test fun theLiquidCapsuleOfAToolbarGroupPressedAndDraggedStaysOnScreen() {
    val failures = survey(Path.Capsule)
    assertTrue("la capsula Liquid premuta e trascinata esce dallo schermo:\n${failures.joinToString("\n")}", failures.isEmpty())
  }

  @Test fun theClassicGlassPressedAndDraggedStaysOnScreen() {
    val failures = survey(Path.Classic)
    assertTrue("il vetro Classic premuto e trascinato esce dallo schermo:\n${failures.joinToString("\n")}", failures.isEmpty())
  }

  /**
   * F7.35b · Il tondo Liquid vero in alto a sinistra, tenuto e portato col dito fino a un pixel dal bordo sinistro: il lato
   * sinistro del vetro si posa sul bordo e il vetro si appiattisce lungo la spinta e si allarga lungo il bordo, rispetto alla
   * posa senza bordi della stessa pressione (la deriva e la flessione di F7.23). Al rilascio torna tondo e al suo posto.
   */
  @Test fun theLiquidGlassPushedAgainstTheEdgeFlattens() {
    show(Path.Liquid)
    place(margin, margin)
    // M2: col passo dell'engine 3 un tondo da solo a 16 dp dal bordo non ci arriva mai; la spinta è quella dell'elastico.
    press.follow = FluidPressFollow.Capsule
    val rest = contentInWindow()
    val node = compose.onNodeWithTag("tasto")
    node.performTouchInput { down(center) }
    frames(2)
    val travel = Offset(1f, rest.center.y) - rest.center
    val steps = (travel.getDistance() / 2f).toInt()
    repeat(steps) {
      node.performTouchInput { moveBy(travel / steps.toFloat(), delayMillis = 4L) }
      if (it % 4 == 3) frames(1)
    }
    frames(20)
    val kept = press.gelPose(lens, lens, 1f)
    val free = fluidGelPose(press.feedback, press.progress, press.lean, press.fingerSpeed, press.glow, lens, lens, 1f, false)
    val left = drawn(Path.Liquid, rest).left
    val line = "F7.35b tondo Liquid spinto a sinistra: lato ${"%.2f".format(left)} px, largo ${"%.3f".format(kept.scaleX / free.scaleX)}, " +
      "alto ${"%.3f".format(kept.scaleY / free.scaleY)}"
    println(line)
    assertTrue("il lato sinistro posato sul bordo: $line", left > -0.5f && left < 0.6f)
    assertTrue("si appiattisce lungo la spinta: $line", kept.scaleX < free.scaleX * 0.95f)
    assertTrue("si allarga lungo il bordo: $line", kept.scaleY > free.scaleY * 1.03f)
    node.performTouchInput { up() }
    frames(90)
    val back = press.gelPose(lens, lens, 1f)
    assertEquals("torna tondo", back.invXX, back.invYY, 1e-4f)
    assertEquals("torna tondo", 0f, back.invXY, 1e-4f)
    assertTrue("e al suo posto", (contentInWindow().center - rest.center).getDistance() < 0.5f)
  }

  /**
   * Lontano dai bordi niente cambia: la deriva è quella senza bordi, al bit (M2: per un tasto da solo quella dell'engine 3),
   * e il layer la applica.
   */
  @Test fun aButtonFarFromTheEdgesKeepsItsElasticToTheBit() {
    show(Path.Liquid)
    place((windowWidth - lens) / 2f, (windowHeight - lens) / 2f)
    val rest = contentInWindow()
    val node = compose.onNodeWithTag("tasto")
    node.performTouchInput { down(center) }
    frames(2)
    repeat(40) {
      node.performTouchInput { moveBy(Offset(-2f, 1f), delayMillis = 4L) }
      if (it % 4 == 3) {
        frames(1)
        val pose = press.gelPose(lens, lens, 1f)
        val free = fluidGelPose(press.feedback, press.progress, press.lean, press.fingerSpeed, press.glow, lens, lens, 1f, false,
          FluidGel.DriftReach, follow = press.follow)
        assertEquals("la deriva è quella senza bordi", free.drift, pose.drift)
        val layer = contentInWindow().center - rest.center
        assertTrue("il layer la applica: $layer contro ${pose.drift}", (layer - pose.drift).getDistance() < 0.5f)
      }
    }
    node.performTouchInput { up() }
    frames(90)
  }
}
