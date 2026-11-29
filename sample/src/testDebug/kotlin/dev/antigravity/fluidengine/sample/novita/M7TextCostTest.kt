@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidRevealDiagnostics
import dev.antigravity.fluidengine.ui.fluid.MaxBlurLevels
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M7 · Quanto lavora il disegno del testo che arriva carattere per carattere, fotogramma per fotogramma, su una risposta
 * lunga da un modello veloce (~1000 caratteri a 750 al secondo) nella bolla vera: i livelli registrati, i disegni del
 * testo dentro i livelli e i pixel dei livelli. Sono i numeri che il RenderThread paga (un livello piccolo sfocato a testa);
 * il tempo vero si misura sul telefono. Tetti larghi, per accorgersi se un cambio li fa esplodere.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h800dp-xhdpi")
class M7TextCostTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  @Test
  fun `una risposta lunga da un modello veloce costa pochi livelli piccoli per fotogramma`() {
    val answer = listOf(F8p1Answer, F8p1Answer.replace("Certo!", "Poi"), F8p1Answer.replace("Certo!", "Infine")).joinToString("\n\n")
    var shown by mutableStateOf("")
    var streaming by mutableStateOf(true)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidMotionPolicyProvider(FluidMotionPolicy.Default) {
          Box(Modifier.background(Color.White).padding(16.dp)) {
            Column(Modifier.width(360.dp)) { FluidAssistantBubble(text = shown, streaming = streaming, contentKey = 7) }
          }
        }
      }
    }
    repeat(20) { frame() }
    val window = compose.activity.window.decorView
    val node = android.graphics.RenderNode("M7-lavoro")
    val layers = ArrayList<Long>()
    val draws = ArrayList<Long>()
    val pixels = ArrayList<Long>()
    var i = 0
    var f = 0
    while (f < 2 * answer.length / 24 + 80) {
      if (f % 2 == 0 && i < answer.length) {
        i = (i + 24).coerceAtMost(answer.length)
        shown = answer.substring(0, i)
        if (i == answer.length) streaming = false
      }
      frame()
      // In Robolectric la finestra non si ridisegna da sola: il disegno si forza, e i contatori sono quelli di un fotogramma.
      FluidRevealDiagnostics.layers = 0
      FluidRevealDiagnostics.textDraws = 0
      FluidRevealDiagnostics.pixels = 0
      node.setPosition(0, 0, window.width, window.height)
      val canvas = node.beginRecording()
      try { window.draw(canvas) } finally { node.endRecording() }
      layers += FluidRevealDiagnostics.layers
      draws += FluidRevealDiagnostics.textDraws
      pixels += FluidRevealDiagnostics.pixels
      f++
    }
    val busy = layers.indices.filter { layers[it] > 0 }
    fun List<Long>.p95() = sorted()[(size * 95 / 100).coerceAtMost(size - 1)]
    println(
      "M7-LAVORO fotogrammi=${layers.size} con-arrivo=${busy.size} " +
        "livelli media=${"%.1f".format(busy.map { layers[it] }.average())} p95=${busy.map { layers[it] }.p95()} max=${layers.max()} " +
        "disegni-testo media=${"%.1f".format(busy.map { draws[it] }.average())} p95=${busy.map { draws[it] }.p95()} max=${draws.max()} " +
        "pixel media=${"%.0f".format(busy.map { pixels[it] }.average())} p95=${busy.map { pixels[it] }.p95()} max=${pixels.max()}",
    )
    // Un modello veloce tiene in volo 600 ms di testo: con le voci d'elenco sono 4–8 testi insieme, ognuno con i suoi
    // gradini (al più [MaxBlurLevels]). Sono tetti di guardia, non bersagli: i numeri veri li stampa la riga M7-LAVORO.
    // Col primo giro di M7 (dieci gradini uguali) erano media 25, massimo 40 livelli e 623 000 px.
    assertTrue("livelli per fotogramma: ${layers.max()}", layers.max() <= 5L * MaxBlurLevels)
    assertTrue("pixel dei livelli per fotogramma: ${pixels.max()}", pixels.max() <= 800L * 1600 / 2)
    assertTrue("il testo arriva per molti fotogrammi: ${busy.size}", busy.size > 40)
  }
}
