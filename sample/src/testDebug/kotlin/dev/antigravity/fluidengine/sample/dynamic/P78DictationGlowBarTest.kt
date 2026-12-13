package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.aiui.chat.FluidComposerAction
import dev.antigravity.fluidengine.aiui.chat.FluidComposerState
import dev.antigravity.fluidengine.aiui.chat.fluidAssistantField
import dev.antigravity.fluidengine.aiui.voice.rememberFluidDictationGlowHalo
import dev.antigravity.fluidengine.aiui.voice.withComposerHalo
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTrace
import java.time.Duration

/**
 * P-78 · Il fascio nel campo dell'assistente, nella barra vera (`FluidScreen` + `fluidAssistantField` +
 * `withComposerHalo`), col movimento pieno e la finestra disegnata a ogni fotogramma:
 * - acceso e disegnato: un disegno del fascio e una lettura del livello per fotogramma;
 * - lo stesso alone acceso ma non più nella barra (lo spec senza il fascio, come un campo nascosto): dopo tre passi senza
 *   disegno l'orologio si ferma, niente letture e niente fotogrammi;
 * - rimesso nella barra: il primo disegno lo riaccende;
 * - spento e finita l'uscita: fermo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h720dp-mdpi")
class P78DictationGlowBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private class CountingHalo(val inner: FluidComposerHalo) : FluidComposerHalo {
    var draws = 0
    override fun DrawScope.drawBehindGlass(glass: RoundRect) = with(inner) { drawBehindGlass(glass) }
    override fun DrawScope.drawOverGlass(glass: RoundRect) {
      draws++
      with(inner) { drawOverGlass(glass) }
    }
    override fun fieldActiveChanged(active: Boolean) = inner.fieldActiveChanged(active)
  }

  private var frames = 0

  @Test fun theBeamRunsOnlyWhileTheBarDrawsIt() {
    var inBar by mutableStateOf(true)
    var active by mutableStateOf(true)
    var reads = 0
    lateinit var counted: CountingHalo
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = remember { FluidComposerState() }
        val spec = fluidAssistantField(state, FluidComposerAction.Voice, onSend = {}, requestMicPermission = false)
        val beam = rememberFluidDictationGlowHalo(level = { reads++; .7f }, active = active, under = spec.composer?.halo)
        counted = remember(beam) { CountingHalo(beam) }
        FluidScreen(title = "Aria", search = if (inBar) spec.withComposerHalo(counted) else spec) {
          items(30) { Text("Messaggio $it") }
        }
      }
    }
    val view = compose.activity.window.decorView
    val node = RenderNode("P-78")
    fun frame(count: Int) = repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(8))
      Snapshot.sendApplyNotifications()
      compose.runOnUiThread {
        node.setPosition(0, 0, view.width, view.height)
        val canvas = node.beginRecording()
        try { view.draw(canvas) } finally { node.endRecording() }
      }
      if (++frames % 30 == 0) ShadowTrace.getPreviousSections().clear()
    }
    try {
      frame(30)
      val draws = counted.draws
      val start = reads
      frame(60)
      println("P78 acceso nella barra: ${counted.draws - draws} disegni e ${reads - start} letture in 60 fotogrammi")
      assertTrue("disegni ${counted.draws - draws}", counted.draws - draws >= 55)
      assertTrue("letture ${reads - start}", reads - start >= 55)

      compose.runOnIdle { inBar = false }
      frame(10)
      val hidden = reads
      frame(60)
      println("P78 fuori dalla barra: ${reads - hidden} letture in 60 fotogrammi")
      assertEquals("fuori dalla barra l'orologio è fermo", hidden, reads)

      compose.runOnIdle { inBar = true }
      frame(10)
      val back = reads
      frame(30)
      assertTrue("di nuovo nella barra: ${reads - back} letture", reads - back >= 25)

      compose.runOnIdle { active = false }
      frame(60)
      val off = reads
      val offDraws = counted.draws
      frame(60)
      assertEquals("spento", off, reads)
      println("P78 spento: ${counted.draws - offDraws} disegni dell'alone in 60 fotogrammi (quelli della barra, senza luce)")
    } finally {
      node.discardDisplayList()
    }
  }
}
