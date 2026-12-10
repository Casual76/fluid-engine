@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarRow
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-57 (PampAI). `FluidSidebarRow(label: AnnotatedString, …)`: la riga della barra laterale con il testo evidenziato
 * (le parole trovate di una ricerca, le parole cambiate). Come `FluidListRow(title: AnnotatedString, …)`: gli stili del testo
 * arrivano al disegno e a TalkBack, che legge il testo intero; senza stili la riga è quella della firma con `String`, pixel
 * per pixel; col testo grande (a capo) gli stili restano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class R38P57SidebarHighlightTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val marker = Color(0xFFFFE000)
  private val plain = "Posta in arrivo"

  private fun highlighted(): AnnotatedString = buildAnnotatedString {
    append("Posta ")
    withStyle(SpanStyle(background = marker, fontWeight = FontWeight.Bold)) { append("in") }
    append(" arrivo")
  }

  private var clicks = 0
  private lateinit var view: View

  private fun show(fontScale: Float = 1f, rows: @androidx.compose.runtime.Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          Column(Modifier.width(320.dp)) { rows() }
        }
      }
    }
    compose.frames(20)
  }

  /** La riga com'è sullo schermo: la finestra intera ritagliata sul riquadro del nodo (Robolectric disegna alla PixelCopy). */
  private fun image(tag: String): Bitmap {
    val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val window = compose.windowImage(view)
    return Bitmap.createBitmap(window, b.left.toInt(), b.top.toInt(), b.width.toInt(), b.height.toInt())
  }

  private fun texts(tag: String): List<AnnotatedString> =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text]

  private fun markerPixels(tag: String): Int {
    val image = image(tag)
    var count = 0
    for (y in 0 until image.height) for (x in 0 until image.width) {
      val p = image.getPixel(x, y)
      if (AndroidColor.red(p) > 220 && AndroidColor.green(p) > 190 && AndroidColor.blue(p) < 80) count++
    }
    return count
  }

  @Test fun `gli stili del testo arrivano al nodo e TalkBack legge il testo intero`() {
    show { FluidSidebarRow(label = highlighted(), selected = false, onClick = {}, modifier = Modifier.testTag("riga"), icon = FluidIcons.Inbox) }
    val text = texts("riga").single()
    assertEquals(plain, text.text)
    val span = text.spanStyles.single()
    assertEquals(6, span.start)
    assertEquals(8, span.end)
    assertEquals(marker, span.item.background)
    assertEquals(FontWeight.Bold, span.item.fontWeight)
  }

  @Test fun `l'evidenziazione si disegna sulla riga`() {
    show {
      FluidSidebarRow(label = highlighted(), selected = false, onClick = {}, modifier = Modifier.testTag("con"))
      FluidSidebarRow(label = AnnotatedString(plain), selected = false, onClick = {}, modifier = Modifier.testTag("senza"))
    }
    val with = markerPixels("con")
    assertTrue("il fondo dell'evidenziazione si vede ($with pixel)", with > 40)
    assertEquals("senza stili non c'è evidenziazione", 0, markerPixels("senza"))
  }

  @Test fun `la riga selezionata con il testo evidenziato tiene gli stili`() {
    show { FluidSidebarRow(label = highlighted(), selected = true, onClick = {}, modifier = Modifier.testTag("riga")) }
    val text = texts("riga").single()
    assertEquals(plain, text.text)
    assertEquals(marker, text.spanStyles.single().item.background)
  }

  @Test fun `col testo grande la voce va a capo e gli stili restano`() {
    show(fontScale = 1.5f) { FluidSidebarRow(label = highlighted(), selected = false, onClick = {}, modifier = Modifier.testTag("riga")) }
    val text = texts("riga").single()
    assertEquals(plain, text.text)
    assertEquals(marker, text.spanStyles.single().item.background)
    assertTrue("e si disegna", markerPixels("riga") > 40)
  }

  @Test fun `senza stili la riga con AnnotatedString e' quella con String, pixel per pixel`() {
    show {
      FluidSidebarRow(label = plain, selected = false, onClick = {}, modifier = Modifier.testTag("a"), icon = FluidIcons.Inbox, detail = "12")
      FluidSidebarRow(label = AnnotatedString(plain), selected = false, onClick = {}, modifier = Modifier.testTag("b"), icon = FluidIcons.Inbox, detail = "12")
    }
    val a = image("a")
    val b = image("b")
    assertEquals(a.width, b.width)
    assertEquals(a.height, b.height)
    var different = 0
    for (y in 0 until a.height) for (x in 0 until a.width) if (a.getPixel(x, y) != b.getPixel(x, y)) different++
    assertEquals("pixel diversi fra la riga String e la riga AnnotatedString senza stili", 0, different)
  }

  @Test fun `il tocco e la lambda finale dei menu restano quelli di sempre`() {
    clicks = 0
    show {
      FluidSidebarRow(label = highlighted(), selected = false, onClick = { clicks++ }, modifier = Modifier.testTag("riga")) { emptyList() }
    }
    compose.onNodeWithTag("riga").performClick()
    compose.frames(5)
    assertEquals(1, clicks)
  }
}
