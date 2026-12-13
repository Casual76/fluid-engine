package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** K-12 e P-78 · La scena «Il fascio della voce» si apre dall'indice, si comanda e cambia forma, bordo e colori. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-xhdpi")
class K12VoiceBeamSceneTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Test fun theSceneIsListedAndEveryControlWorks() {
    assertTrue(newElementScene("voice-beam")?.title == "Il fascio della voce")
    compose.mainClock.autoAdvance = false
    compose.setContent { FluidTheme(EngineSettings()) { NewElementsPageAt(onBack = {}, initial = "voice-beam") } }
    advance(40)
    compose.onNodeWithTag("voice-beam-stage").assertExists()
    compose.onNodeWithText("Ti ascolto").assertExists()
    compose.onNodeWithText("Elabora").performClick()
    advance(40)
    compose.onNodeWithText("Aria sta elaborando…").assertExists()
    for (label in listOf("Alto", "Inizio", "Fine", "Basso", "Pillola", "Schermo", "Tastiera")) {
      compose.onNodeWithText(label).performClick()
      advance(10)
    }
    compose.onNodeWithText("Cambia colori").performScrollTo().performClick()
    advance(4)
    compose.onNodeWithText("Colorful").assertExists()
    compose.onNodeWithText("Segnale finto che respira").performScrollTo().performClick()
    compose.onNodeWithText("Riduci movimento").performScrollTo().performClick()
    compose.onNodeWithText("Tema scuro").performScrollTo().performClick()
    advance(10)
    compose.onNodeWithText("Spento").performScrollTo().performClick()
    advance(40)
    // Il segmento e la scritta nella zona dei tasti.
    compose.onAllNodesWithText("Spento").assertCountEquals(2)
  }

  @Test fun theBreathingSignalStaysBetweenZeroAndOneAndMoves() {
    val values = (0 until 400).map { k12BreathingLevel(it * 25L) }
    assertTrue(values.all { it in 0f..1f })
    assertTrue(values.max() - values.min() > .4f)
  }
}
