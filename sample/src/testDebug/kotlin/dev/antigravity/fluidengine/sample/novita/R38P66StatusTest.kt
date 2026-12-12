package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.chat.*
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R38P66StatusTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun onePhraseWithReducedMotion() {
    var phrase by mutableStateOf("Leggo il meteo")
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidAssistantReasoning(listOf(AiStatusStep("tool", phrase)), working = true, headerModifier = Modifier.testTag("riga"))
        }
      }
    }
    compose.runOnIdle { phrase = "Leggo la pagina" }
    val config = compose.onNodeWithTag("riga").fetchSemanticsNode().config
    assertEquals(listOf(phrase), config[SemanticsProperties.ContentDescription])
    assertNull(config.getOrNull(SemanticsProperties.Text))
    compose.onNode(SemanticsMatcher.expectValue(FluidAssistantStatusShown, phrase), useUnmergedTree = true).assertExists()
  }

  @Test fun noBlankFrame() {
    var phrase by mutableStateOf("Leggo il contenuto della pagina…")
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface).testTag("status")) {
          FluidAssistantReasoning(listOf(AiStatusStep("tool", phrase)), working = true)
        }
      }
    }
    compose.mainClock.advanceTimeBy(1100)
    val base = ink()
    assertTrue("Testo iniziale", base > 0)
    phrase = "Cerco le informazioni nella pagina…"
    // La scrittura arriva al Recomposer prima del primo fotogramma, come in exercise: senza, il fotogramma 0 la vede solo
    // se qualcosa svuota il looper prima (diagnosi G2, p66/confronto-dinamico.md).
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    repeat(18) {
      compose.mainClock.advanceTimeByFrame()
      assertTrue("Fotogramma $it", ink() > base / 5)
      val header = compose.onNodeWithContentDescription(phrase).fetchSemanticsNode()
      assertEquals(listOf(phrase), header.config[SemanticsProperties.ContentDescription])
      assertNull(header.config.getOrNull(SemanticsProperties.Text))
    }
  }

  private fun ink(right: Int = 395): Int {
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    val bounds = compose.onNodeWithTag("status").fetchSemanticsNode().boundsInRoot
    val window = compose.activity.window
    val pixels = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, pixels, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    val bg = Color.red(pixels.getPixel(0, bounds.top.toInt()))
    val n = (bounds.top.toInt() until bounds.bottom.toInt()).sumOf { y ->
      (90..right).count { x -> kotlin.math.abs(Color.red(pixels.getPixel(x,y)) - bg) > 25 }
    }
    pixels.recycle()
    return n
  }

  @Test fun growingSummary() = exercise(summary = true, interval = 16)
  @Test fun distinctAt16ms() = exercise(summary = false, interval = 16)
  @Test fun distinctAt32ms() = exercise(summary = false, interval = 32)
  @Test fun distinctAt80ms() = exercise(summary = false, interval = 80)

  private fun exercise(summary: Boolean, interval: Long) {
    var phrase by mutableStateOf(if (summary) "Cerco un colore adatto" else "Leggo il contenuto della pagina")
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface).testTag("status")) {
          val step = if (summary) AiStatusStep("thinking", "Frullo le idee…", text = phrase) else AiStatusStep("tool", phrase)
          FluidAssistantReasoning(listOf(step), working = true, headerModifier = Modifier.testTag("header"))
        }
      }
    }
    compose.mainClock.advanceTimeBy(1100)
    val pixels = mutableListOf<Int>()
    val layers = mutableListOf<Int>()
    val labels = listOf("Controllo le parole", "Cerco il documento", "Preparo la scheda", "Guardo la pagina")
    for (i in 0..(if (summary) 28 else 55)) {
      if (summary && i in 1..24) phrase += "a"
      if (!summary && i in 1..40) phrase = labels[i % 4] + " $i"
      androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(interval)
      pixels += ink(if (summary) 300 else 395)
      val header = compose.onNodeWithTag("header").fetchSemanticsNode().config
      assertEquals(listOf(if (summary) "Frullo le idee…" else phrase), header[SemanticsProperties.ContentDescription])
      assertNull(header.getOrNull(SemanticsProperties.Text))
      layers += compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), true).fetchSemanticsNodes().size
    }
    println("summary=$summary interval=$interval ink=$pixels layers=$layers")
    assertTrue("Fotogramma vuoto: $pixels", pixels.first() > 0 && pixels.all { it > pixels.first() / 5 })
    assertTrue("Livelli: $layers", layers.all { it in 1..(if (summary) 1 else 2) })
    if (!summary) {
      assertTrue("Il primo cambio incrocia due frasi", 2 in layers)
      assertTrue("La raffica deve lasciare una frase sola: $layers", layers.drop(3).all { it == 1 })
    }
    assertEquals(1, layers.last())
    compose.onNodeWithText(phrase, useUnmergedTree = true).assertExists()
  }
}
