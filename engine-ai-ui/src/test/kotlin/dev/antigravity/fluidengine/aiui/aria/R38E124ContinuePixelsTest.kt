package dev.antigravity.fluidengine.aiui.aria

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il nodo Continua può risultare visibile anche se mancano sia la scritta sia la freccia. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R38E124ContinuePixelsTest {
  @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
  private val state = FluidAskAriaState()
  private val key = state.conversationKey
  private val tags = FluidAskAriaTags
  private val a = FluidAskAriaTurn("a", "Alfa", FluidAriaState.Answering, answer = "Testo alfa")
  private val b = FluidAskAriaTurn("b", "Beta", FluidAriaState.UsingTools, queued = true)
  private val doneA = a.copy(state = FluidAriaState.Done, answer = "Finale Alfa")
  private val doneB = b.copy(state = FluidAriaState.Done, queued = false, answer = "Finale Beta")
  private val data = MutableStateFlow(emptyList<FluidAskAriaTurn>() to false)
  private val sent = mutableListOf<FluidAskAriaRequest>()
  private val events = mutableListOf<String>()
  private var background = 0

  private fun advance(count: Int = 42) {
    repeat(count) {
      Snapshot.sendApplyNotifications()
      ui.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun recover(
    reduced: Boolean, details: Boolean = true, narrow: Boolean = false, contrast: Boolean = false, moved: Boolean = false,
  ) {
    ui.mainClock.autoAdvance = false
    ui.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
          Box(Modifier.fillMaxSize()) {
            val glass = rememberGlassBackdrop()
            val pageTint = if (contrast) 0xff22364e else 0xffe6ecf2
            Box(Modifier.fillMaxSize().then(if (contrast) Modifier.glassBackdropSource(glass) else Modifier)
              .background(androidx.compose.ui.graphics.Color(pageTint)).fluidAskAriaPage(state).clickable { background++ })
            val page by data.collectAsState()
            val owner = state.turn
            FluidAskAriaHome(state, backdrop = glass)
            FluidAskAria(
              state, page.first, glass, onSend = { sent.add(it) }, conversationKey = key, recovering = page.second,
              modifier = when {
                narrow -> Modifier.offset(x = 8.dp, y = (-22).dp)
                moved -> Modifier.offset(9.dp, (-32).dp)
                else -> Modifier
              },
              maxWidth = if (narrow) 252.dp else FluidAskAriaDefaults.MaxWidth,
              onStop = { events.add("ferma") }, onClose = { events.add("chiudi") },
              onCopy = { events.add("copy/${owner?.id}") }, onContinue = { events.add("more/${owner?.id}") },
              details = if (!details) null else ({
                Text("Scheda ${owner?.question}", Modifier.fillMaxWidth().height(36.dp).testTag("ext")
                  .clickable { events.add("ext/${owner?.id}") })
              }),
            )
          }
        }
      }
    }
    advance()
    state.openField()
    advance()
    data.value = listOf(a, b) to false
    advance()
    state.draft = "Gamma"
    advance()
    ui.onNodeWithTag(tags.Send).performTouchInput { click() }
    advance()
    data.value = listOf(doneA, doneB) to true
    advance()
    state.release(sent.single().id)
    advance()
    assertEquals("Gamma", state.draft)
    ui.onNodeWithTag(tags.Answer).assertIsDisplayed()
  }

  private fun capture(): Bitmap {
    // Leggiamo la geometria solo nei campioni scelti, lasciando avanzare la molla fra i campioni.
    for (raw in listOf(false, true)) {
      for (node in listOf(hasTestTag("ext"), hasTestTag(tags.Copy), hasTestTag(tags.Stop),
        hasText("Finale Beta", substring = true), hasText("Finale Gamma", substring = true), hasTestTag(tags.Glass))) {
        ui.onAllNodes(node, raw).fetchSemanticsNodes().forEach { it.boundsInRoot }
      }
    }
    val window = ui.activity.window
    val bitmap = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var status = -1
    ui.runOnUiThread { PixelCopy.request(window, bitmap, { status = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, status)
    return bitmap
  }

  private fun ink(): Pair<Int, Int> {
    val bounds = ui.onNodeWithTag(tags.Continue).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
    val bitmap = capture()
    var text = 0
    var icon = 0
    val split = bounds.right.toInt() - 55
    for (x in bounds.left.toInt() until bounds.right.toInt()) {
      for (y in bounds.top.toInt() until bounds.bottom.toInt()) {
        if (Color.red(bitmap.getPixel(x, y)) < 125) {
          if (x < split) text++ else icon++
        }
      }
    }
    bitmap.recycle()
    return text to icon
  }

  private fun inversion(reduced: Boolean, tapOnExit: Boolean) {
    recover(reduced)
    val proposal = ui.onNodeWithTag("ext").assertIsDisplayed()
    val point = proposal.fetchSemanticsNode().boundsInRoot.center
    capture().recycle()
    proposal.performTouchInput { click() }
    assertEquals(listOf("ext/b"), events)
    events.clear()
    val next = checkNotNull(state.submit())
    advance(1)
    capture().recycle()
    if (tapOnExit) ui.onRoot().performTouchInput { click(point) }
    repeat(2) { advance(1); capture().recycle() }
    data.value = listOf(doneA, doneB, doneB.copy(id = next.id, question = next.text, answer = "Finale Gamma")) to false
    advance(2)
    capture().recycle()
    advance(5)
    capture().recycle()
    // Nessuna cattura all'ottavo fotogramma e nessuna attesa di quiete a ogni passo.
    advance(70)
    val first = ink()
    advance(2)
    val nextFrame = ink()
    advance(120)
    val settled = ink()
    println("Continua prima del tocco 77=$first 79=$nextFrame 199=$settled")
    for ((text, icon) in listOf(first, nextFrame, settled)) {
      assertTrue("Scritta assente, $text pixel", text > 50)
      assertTrue("Freccia assente, $icon pixel", icon > 30)
    }
    assertEquals(0, background)
    ui.onNodeWithTag(tags.Continue).performTouchInput { click() }
    advance(18)
    assertEquals(listOf("more/${next.id}"), events)
    assertEquals(2, sent.map { it.id }.distinct().size)
  }

  @Test fun rapidInversion() = inversion(false, true)
  @Test fun rapidInversionWithoutSecondTouch() = inversion(false, false)
  @Test fun reducedInversion() = inversion(true, true)

  private fun exitTouch(details: Boolean, point: Offset, expected: Int) {
    recover(false, details)
    val pending = checkNotNull(state.submit())
    advance(2)
    capture().recycle()
    ui.onRoot().performTouchInput { click(point) }
    advance(5)
    assertEquals(expected, background)
    assertEquals(pending, state.pending)
    assertTrue(events.isEmpty())
  }

  @Test fun coveredPoint() = exitTouch(true, Offset(360f, 1282f), 0)
  @Test fun coveredPointWithoutDetails() = exitTouch(false, Offset(360f, 1282f), 0)
  @Test fun uncoveredPoint() = exitTouch(true, Offset(360f, 400f), 1)

  private fun oldCenter(reduced: Boolean, details: Boolean, hold: Boolean) {
    recover(reduced, details)
    val pending = checkNotNull(state.submit())
    advance(if (reduced) 2 else 16)
    // Nessuna cattura né interrogazione dell'albero fra invio e pressione.
    val point = Offset(360f, 1282f)
    if (hold) {
      ui.onRoot().performTouchInput { down(point) }
      advance(40)
      ui.onRoot().performTouchInput { up() }
    } else ui.onRoot().performTouchInput { click(point) }
    advance(8)
    assertEquals(0, background)
    assertEquals(pending, state.pending)
    assertTrue(events.isEmpty())
    assertEquals(FluidAskAriaStage.Working, state.stage)
    ui.onNodeWithTag("ext", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test fun coveredThroughRetraction() = oldCenter(false, true, true)
  @Test fun coveredThroughReducedRetraction() = oldCenter(true, false, true)
  @Test fun coveredAtSixteen() = oldCenter(false, false, false)
  @Test fun coveredAtTwoReduced() = oldCenter(true, true, false)

  private fun edge(reduced: Boolean, inside: Boolean, corner: Boolean = false) {
    recover(reduced, narrow = true)
    data.value = listOf(doneA.copy(answer = "Un'altra risposta.\n\n".repeat(4)), doneB) to false
    advance(90)
    val pending = checkNotNull(state.submit())
    advance(if (reduced) 2 else 16)
    val bounds = ui.onNodeWithTag(tags.Glass).fetchSemanticsNode().boundsInWindow
    val bitmap = capture()
    val x = bounds.center.x.toInt() + 70
    fun red(x: Int, y: Int) = Color.red(bitmap.getPixel(x, y))
    val top = (300..bounds.top.toInt()).first { y -> (y..y + 8).count { red(x, it) >= 233 } >= 8 }
    val px = if (corner) bounds.left.toInt() + 2 else x
    val py = top + if (corner) 3 else if (inside) 28 else -48
    assertTrue("Il vetro deve sporgere dal layout", top + 28 < bounds.top)
    assertEquals("Allestimento a ($px, $py), rosso ${red(px, py)}", inside, red(px, py) >= 233)
    bitmap.recycle()
    ui.onRoot().performTouchInput { click(Offset(px.toFloat(), py.toFloat())) }
    advance(6)
    assertEquals(if (inside) 0 else 1, background)
    assertEquals(pending, state.pending)
    assertTrue(events.isEmpty())
    assertEquals(if (inside) FluidAskAriaStage.Working else FluidAskAriaStage.Closed, state.stage)
  }

  @Test fun shiftedInterior() = edge(false, true)
  @Test fun shiftedOutside() = edge(false, false)
  @Test fun shiftedCorner() = edge(false, false, corner = true)
  @Test fun shiftedInteriorReduced() = edge(true, true)
  @Test fun shiftedOutsideReduced() = edge(true, false)
  @Test fun shiftedCornerReduced() = edge(true, false, corner = true)

  // Sotto la goccia il riempimento del vetro oltrepassa i contorni delle due lastre separate.
  private fun neck(x: Int, y: Int, covered: Boolean, moved: Boolean = false, hold: Boolean = false) {
    recover(reduced = false, contrast = true, moved = moved)
    val pending = checkNotNull(state.submit())
    advance(22)
    if (!hold) {
      val image = capture()
      val reds = (-3..3).flatMap { dx -> (-3..3).map { dy -> Color.red(image.getPixel(x + dx, y + dy)) } }
      image.recycle()
      assertTrue("Segnale ottico a ($x, $y) ${reds.min()}..${reds.max()}",
        if (covered) reds.min() > 115 else reds.max() < 70)
      for (tag in listOf(tags.Glass, tags.Pill)) {
        assertTrue(y < ui.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.top)
      }
    }
    val point = Offset(x.toFloat(), y.toFloat())
    if (hold) {
      ui.onRoot().performTouchInput { down(point) }
      advance(42)
      ui.onRoot().performTouchInput { up() }
    } else ui.onRoot().performTouchInput { click(point) }
    advance(7)
    assertEquals(pending, state.pending)
    assertTrue(events.isEmpty())
    assertEquals(if (covered) 0 else 1, background)
    assertEquals(if (covered) FluidAskAriaStage.Working else FluidAskAriaStage.Closed, state.stage)
  }

  @Test fun neckCenter() = neck(84, 1321, true)
  @Test fun neckRight() = neck(114, 1321, true)
  @Test fun neckLeft() = neck(61, 1324, true)
  @Test fun neckOutside() = neck(159, 1321, false)
  @Test fun neckLeftOutside() = neck(34, 1321, false)
  @Test fun neckShifted() = neck(132, 1257, true, moved = true)
  @Test fun neckShiftedOutside() = neck(177, 1257, false, moved = true)
  @Test fun neckHoldsDown() = neck(114, 1321, true, hold = true)
  @Test fun neckOutsideHoldsDown() = neck(159, 1321, false, hold = true)
}
