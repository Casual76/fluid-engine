package dev.antigravity.fluidengine.wear.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39WearConfirmScrollTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val title = "Eliminare tutti i dati salvati su questo orologio?"
  private val text = "Le attività e le note non ancora trasferite al telefono saranno eliminate. Non potrai recuperarle in seguito."
  private var confirm = 0
  private var cancel = 0
  private val scroll get() = compose.onNode(hasScrollAction())
  private val axis get() = scroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]

  private fun show(fontScale: Float, title: String = this.title, text: String? = this.text) {
    compose.setContent {
      FluidWearTheme {
        FluidWearConfirmDialog(true, { cancel++ }, title, { confirm++ }, text = text, destructive = true)
      }
    }
    compose.waitForIdle()
    assertEquals(fontScale, layoutOf(title).layoutInput.density.fontScale, 0.01f)
  }

  private fun layoutOf(label: String): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(label, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    return layouts.single()
  }

  private fun whole(label: String) {
    val layout = layoutOf(label)
    assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    assertFalse(layout.hasVisualOverflow)
    assertFalse((0 until layout.lineCount).any(layout::isLineEllipsized))
  }

  private fun capture(name: String) {
    val frame = FluidWearCapture.round(checkNotNull(ShadowDialog.getLatestDialog().window))
    val target = File("build/reports/r39-wear/conferma-192dp-200-$name.png")
    target.parentFile.mkdirs()
    target.outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
    frame.recycle()
  }

  /** I punti accesi sul bordo destro, a metà altezza: il testo si ferma a 24 dp, lì ci sta solo l'indicatore. */
  private fun edge(): List<Int> {
    val frame = FluidWearCapture.round(checkNotNull(ShadowDialog.getLatestDialog().window))
    val strip = frame.width - frame.width / 14 until frame.width
    val rows = (frame.height / 4 until frame.height * 3 / 4).filter { y ->
      strip.any { x -> frame.getPixel(x, y).let { maxOf(it shr 16 and 255, it shr 8 and 255, it and 255) } > 120 }
    }
    frame.recycle()
    return rows
  }

  @Test @Config(fontScale = 2f) fun quandoNonCiStaTuttoLIndicatoreLoDiceSubitoESegueLoScorrimento() {
    show(2f)
    compose.mainClock.advanceTimeBy(5_000)
    compose.waitForIdle()
    val start = edge()
    assertTrue("All'apertura, e anche dopo un po', si deve capire che c'è altro sotto", start.size > 8)
    compose.runOnIdle { scroll }.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    compose.mainClock.advanceTimeBy(1_000)
    compose.waitForIdle()
    assertEquals(axis.maxValue(), axis.value(), 1f)
    val end = edge()
    assertTrue("In fondo il segno è più in basso · ${start.average()} → ${end.average()}", end.average() > start.average() + 8)
  }

  @Test fun quandoCiStaTuttoNonCEIndicatore() {
    show(1f, title = "Eliminare?", text = null)
    assertEquals(0f, axis.maxValue(), 0f)
    assertEquals(emptyList<Int>(), edge())
  }

  @Test fun testoInteroAlCentoPerCento() {
    show(1f)
    whole(title)
    whole(text)
  }

  @Test @Config(fontScale = 2f) fun titoloEFraseInteriAlDuecentoPerCento() {
    show(2f)
    capture("inizio")
    whole(title)
    whole(text)
  }

  @Test @Config(fontScale = 2f) fun ilDitoPortaAiDueTasti() {
    show(2f)
    repeat(15) {
      if (axis.value() < axis.maxValue()) {
        scroll.performTouchInput { swipeUp() }
        compose.waitForIdle()
      }
    }
    assertTrue(axis.maxValue() > 0f)
    assertEquals(axis.maxValue(), axis.value(), 1f)
    compose.onNodeWithContentDescription("Conferma").assertIsDisplayed()
    compose.onNodeWithContentDescription("Annulla").assertIsDisplayed().performTouchInput { click() }
    assertEquals(1, cancel)
    assertEquals(0, confirm)
  }

  @Test @Config(fontScale = 2f) fun laGhieraPortaAiDueTastiEScorreAncheIndietro() {
    show(2f)
    fun rotate(dp: Int) {
      scroll.performRotaryScrollInput { rotateToScrollVertically(dp.dp.toPx()) }
      compose.mainClock.advanceTimeBy(300)
      compose.waitForIdle()
    }
    val start = axis.value()
    rotate(60)
    assertTrue("La ghiera sposta il testo", axis.value() > start)
    repeat(10) { if (axis.value() < axis.maxValue() * 0.45f) rotate(60) }
    capture("testo")
    repeat(20) { if (axis.value() < axis.maxValue()) rotate(80) }
    assertEquals(axis.maxValue(), axis.value(), 1f)
    capture("azioni")
    compose.onNodeWithContentDescription("Annulla").assertIsDisplayed()
    compose.onNodeWithContentDescription("Conferma").assertIsDisplayed()
    rotate(-60)
    assertTrue(axis.value() < axis.maxValue())
    rotate(140)
    compose.onNodeWithContentDescription("Conferma").performTouchInput { click() }
    assertEquals(1, confirm)
    assertEquals(0, cancel)
  }
}
