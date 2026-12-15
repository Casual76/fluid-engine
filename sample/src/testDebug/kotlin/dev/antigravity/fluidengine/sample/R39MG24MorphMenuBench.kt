@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuState
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.SharedRuntimeShaders
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/**
 * R39 · MG-24 · Il banco del menu che si trasforma ([dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost]) per
 * le due prove: una «foto» bianca o nera a tutta finestra, il menu aperto da un'ancora in alto a sinistra, e le misure
 * (le voci, il pannello delle voci, il corpo di vetro).
 */
internal object R39MG24MorphMenuBench {
  val labels = listOf("Condividi", "Preferiti", "Rinomina", "Sposta nell'album")

  fun items(): List<FluidContextAction> = labels.map { FluidContextAction(it) {} }

  /** La scena: tema [theme], foto [photo], e [host] (l'host del menu, con la foto come fondale). */
  @Composable
  fun Scene(theme: ThemeMode, photo: Color, host: @Composable (GlassBackdropState) -> Unit) {
    FluidTheme(settings = remember(theme) { EngineSettings(themeMode = theme, dynamicColorEnabled = false) }) {
      val backdrop = rememberGlassBackdrop()
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(photo).glassBackdropSource(backdrop))
        host(backdrop)
      }
    }
  }

  /**
   * Il compilatore AGSL di Robolectric rifiuta i corpi a otto pezzi di Fluid-physics («program is too large»): come in
   * `F7p27RecordCensusTest` e `GlassCostScenarioTest`, si mettono nella cache degli shader le stesse sorgenti coi cicli
   * accorciati. Il menu a riposo ha un pezzo solo. Risponde le chiavi messe, da togliere con [removeSmallBodies].
   */
  fun installSmallBodies(): List<String> {
    val cache = ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(
      SharedRuntimeShaders::class.java, "shaders",
    )
    val installed = mutableListOf<String>()
    for (source in listOf(GlassShaderSources.Body8, GlassShaderSources.BodyFilms8)) {
      for (capacity in 8 downTo 1) {
        val program = source.text.replace("i < 8; ++i", "i < $capacity; ++i")
        try {
          val shader = RuntimeShader(program)
          if (capacity < 8 && cache.putIfAbsent(source.text, shader) == null) installed += source.text
          break
        } catch (error: IllegalArgumentException) {
          if (capacity == 1 || error.message?.contains("program is too large") != true) throw error
        }
      }
    }
    return installed
  }

  fun removeSmallBodies(installed: List<String>) {
    val cache = ReflectionHelpers.getStaticField<MutableMap<String, RuntimeShader>>(
      SharedRuntimeShaders::class.java, "shaders",
    )
    installed.forEach(cache::remove)
  }

  fun frames(n: Int, rule: ComposeTestRule) {
    repeat(n) {
      Snapshot.sendApplyNotifications()
      rule.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  fun settle(ms: Long, rule: ComposeTestRule, window: android.view.Window) {
    var left = ms
    while (left > 0) {
      frames(4, rule)
      R39GlassLegibilityBench.capture(window).recycle()
      left -= 64
    }
  }

  /** Apre il menu da un'ancora capsula di 120 × 46 dp a (16, 24) dp. */
  /** Apre il menu dal tasto «Altro». [shiftPx] sposta l'ancora di una frazione di pixel (in basso a destra). */
  fun open(state: FluidMorphMenuState, density: Float, shiftPx: Float = 0f) {
    val anchor = Rect(16f * density, 24f * density, 136f * density, 70f * density).translate(shiftPx, shiftPx)
    state.open(anchor, "Altro", null, items())
  }

  fun allNodes(rule: ComposeTestRule): List<SemanticsNode> {
    val all = mutableListOf<SemanticsNode>()
    fun walk(n: SemanticsNode) { all += n; n.children.forEach(::walk) }
    walk(rule.onRoot(useUnmergedTree = true).fetchSemanticsNode())
    return all
  }

  /** I nodi di testo delle voci, per etichetta. */
  fun labelBounds(rule: ComposeTestRule): Map<String, Rect> =
    allNodes(rule).mapNotNull { node ->
      val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: return@mapNotNull null
      if (text in labels) text to node.boundsInWindow else null
    }.toMap()

  /** Il nodo del pannello delle voci (il suo `paneTitle` è «Azioni»). */
  fun panelBounds(rule: ComposeTestRule): Rect? =
    allNodes(rule).firstOrNull { it.config.getOrNull(SemanticsProperties.PaneTitle) == "Azioni" }?.boundsInWindow
}
