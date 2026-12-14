package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Prove UI Compose/Robolectric su telefono 360 dp per R38 · Pacchetto 18 · FY-64 ([FluidInputErrorPill]):
 *  - al 200% su 360 dp e con istruzioni lunghe in tedesco l'intero messaggio resta visibile senza taglio
 *    a `maxLines = 2` né puntini di ellissi;
 *  - sui messaggi brevi al 100% conserva l'aspetto di pillola compatta su una sola riga.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h740dp-xhdpi")
class R38FY64ErrorPillLinesTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advanceFrames(ms: Int = 320) {
    repeat(((ms + 15) / 16).coerceAtLeast(1)) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun textLayoutFor(expectedText: String): TextLayoutResult {
    val node = compose.onNode(
      SemanticsMatcher("text=$expectedText") { semanticsNode ->
        semanticsNode.config.getOrNull(SemanticsProperties.Text)
          ?.any { it.text == expectedText } == true
      },
      useUnmergedTree = true,
    ).fetchSemanticsNode()
    val results = mutableListOf<TextLayoutResult>()
    val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
    assertTrue("GetTextLayoutResult atteso sul testo '$expectedText'", action != null)
    action!!.action!!.invoke(results)
    assertTrue("TextLayoutResult atteso", results.isNotEmpty())
    return results.first()
  }

  private fun assertNotTruncated(context: String, layout: TextLayoutResult, expectedText: String) {
    assertFalse("$context: didOverflowHeight", layout.didOverflowHeight)
    assertFalse(
      "$context: non deve avere puntini di ellissi (righe=${layout.lineCount})",
      layout.isLineEllipsized(layout.lineCount - 1),
    )
    val visibleEnd = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
    assertEquals("$context: tutto il testo deve essere visibile", expectedText.length, visibleEnd)
    val maxGlyphWidth = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
    assertTrue(
      "$context: i glifi ($maxGlyphWidth px) devono stare entro la larghezza (${layout.size.width} px)",
      maxGlyphWidth <= layout.size.width + 1f,
    )
  }

  @Test
  fun `al 200 percento su 360 dp e in tedesco il messaggio errore e intero senza ellissi`() {
    compose.mainClock.autoAdvance = false
    val germanInstruction =
      "Bitte gib mindestens acht Zeichen mit Großbuchstaben, Zahlen und einem Sonderzeichen ein."

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        val page = rememberGlassBackdrop()
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
          LocalGlassBackdrop provides page,
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFF3F6FC)))
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
              FluidInputErrorPill(
                message = germanInstruction,
                visible = true,
                modifier = Modifier.testTag("error_pill_de_200"),
              )
            }
          }
        }
      }
    }
    advanceFrames(360)

    val layout = textLayoutFor(germanInstruction)
    assertNotTruncated("tedesco 200% su 360 dp", layout, germanInstruction)
    assertTrue("deve andare liberamente oltre 2 righe (trovate ${layout.lineCount})", layout.lineCount > 2)
  }

  @Test
  fun `al 100 percento un testo lungo in tedesco su 360 dp non viene troncato a 2 righe`() {
    compose.mainClock.autoAdvance = false
    val germanLong =
      "Die Verbindung konnte nicht hergestellt werden. Bitte überprüfe dein Passwort, die Serveradresse und deine Netzwerkverbindung."

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        val page = rememberGlassBackdrop()
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 1.0f),
          LocalGlassBackdrop provides page,
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFF3F6FC)))
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
              FluidInputErrorPill(
                message = germanLong,
                visible = true,
                modifier = Modifier.testTag("error_pill_de_100"),
              )
            }
          }
        }
      }
    }
    advanceFrames(360)

    val layout = textLayoutFor(germanLong)
    assertNotTruncated("tedesco 100% su 360 dp", layout, germanLong)
    assertTrue("il testo lungo occupa piu di 2 righe (trovate ${layout.lineCount})", layout.lineCount > 2)
  }

  @Test
  fun `su messaggio breve al 100 percento mantiene la pillola compatta su una riga`() {
    compose.mainClock.autoAdvance = false
    val shortMsg = "Indirizzo non valido"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        val page = rememberGlassBackdrop()
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 1.0f),
          LocalGlassBackdrop provides page,
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFF3F6FC)))
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
              FluidInputErrorPill(
                message = shortMsg,
                visible = true,
                modifier = Modifier.testTag("error_pill_short"),
              )
            }
          }
        }
      }
    }
    advanceFrames(360)

    val layout = textLayoutFor(shortMsg)
    val bounds = compose.onNodeWithTag("error_pill_short").fetchSemanticsNode().boundsInRoot
    val heightDp = bounds.height / densityPx
    assertEquals("messaggio breve su una riga", 1, layout.lineCount)
    assertNotTruncated("messaggio breve 100%", layout, shortMsg)
    assertTrue("pillola compatta su messaggio breve (trovata $heightDp dp)", heightDp <= 40f)
  }
}
