@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · MG-10 (MyCloud Gallery, ATF su `BackupFluidScreenTest`: scuro, da destra a sinistra, `fontScale` 2,0). I controlli
 * della riga della barra di [FluidScreen] misuravano 92 px (46 dp a 2 px/dp) invece di almeno 95: l'area di tocco che
 * l'accessibilità vede doveva essere di almeno 48 dp **senza cambiare la riga disegnata**, che resta alta
 * [FluidScreenDefaults.ControlRowHeight] (46 dp, `FluidScreenScrollEdgeTest`).
 *
 * Qui si leggono i nodi con un'azione di tocco nella riga della barra: ognuno deve essere alto e largo almeno 48 dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-night-xhdpi")
class R38MG10TouchTargetTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var density = 2f

  private fun show(declared: Boolean, fontScale: Float = 2f, rtl: Boolean = true, dark: Boolean = true) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      density = LocalDensity.current.density
      CompositionLocalProvider(
        LocalDensity provides Density(LocalDensity.current.density, fontScale),
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
      ) {
        FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
          if (declared) {
            FluidScreen(title = "Backup", onBack = {}, toolbar = {
              item(id = "sync", label = "Sincronizza", placement = FluidToolbarPlacement.Trailing, onClick = {}) {}
              item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
            }) { item { Box(Modifier.height(600.dp)) } }
          } else {
            FluidScreen(
              title = "Backup", onBack = {},
              actions = {
                FluidBarAction(FluidIcons.Search, "Cerca", onClick = {})
                FluidBarAction(FluidIcons.Close, "Chiudi", onClick = {})
              },
            ) { item { Box(Modifier.height(600.dp)) } }
          }
        }
      }
    }
    compose.frames(40)
  }

  /** I nodi con un tocco, nella riga della barra (il fondo della riga è 46 dp, la barra di stato è zero). */
  private fun controls(): List<SemanticsNode> {
    val rowBottom = (FluidScreenDefaults.ControlRowHeight.value + 4f) * density
    return compose.onRoot().fetchSemanticsNode().let { root ->
      val all = mutableListOf<SemanticsNode>()
      fun walk(n: SemanticsNode) { all += n; n.children.forEach(::walk) }
      walk(root)
      all.filter { SemanticsActions.OnClick in it.config && it.boundsInRoot.top < rowBottom && it.boundsInRoot.width > 0f }
    }
  }

  private fun describe(node: SemanticsNode): String {
    val b = node.boundsInRoot
    val name = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("|")
      ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString("|") { it.text } ?: "?"
    return "%s: %.0f×%.0f px (%.1f×%.1f dp) a (%.0f, %.0f)".format(name, b.width, b.height, b.width / density, b.height / density, b.left, b.top)
  }

  private fun check(case: String, declared: Boolean, fontScale: Float = 2f, rtl: Boolean = true, dark: Boolean = true) {
    show(declared, fontScale, rtl, dark)
    val found = controls()
    val log = found.joinToString("\n") { describe(it) }
    File("build/r38-mg10").apply { mkdirs() }.resolve("$case.txt").writeText(log + "\n")
    println("R38MG10 $case\n$log")
    assertTrue("$case: nessun controllo nella riga della barra\n$log", found.isNotEmpty())
    // La riga disegnata non cambia: il centro di ogni controllo resta sul centro della riga da 46 dp.
    val rowCenter = FluidScreenDefaults.ControlRowHeight.value / 2f * density
    val moved = found.filter { kotlin.math.abs(it.boundsInRoot.center.y - rowCenter) > 0.5f }
    assertTrue("$case: controlli fuori dal centro della riga (${rowCenter}px):\n${moved.joinToString("\n") { describe(it) }}", moved.isEmpty())
    // ATF: almeno 48 dp, con un mezzo dp di tolleranza (95 px a 2 px/dp).
    val short = found.filter { it.boundsInRoot.height < 47.5f * density || it.boundsInRoot.width < 47.5f * density }
    assertTrue("$case: controlli con l'area di tocco sotto i 48 dp:\n${short.joinToString("\n") { describe(it) }}\ntutti:\n$log", short.isEmpty())
  }

  @Test fun `barra dichiarata a 200 per cento, scuro e da destra a sinistra, ogni controllo ha almeno 48 dp`() =
    check("dichiarata-200-rtl-scuro", declared = true)

  @Test fun `barra delle azioni libere a 200 per cento, scuro e da destra a sinistra, ogni controllo ha almeno 48 dp`() =
    check("libera-200-rtl-scuro", declared = false)

  @Test fun `barra delle azioni libere a 100 per cento, ogni controllo ha almeno 48 dp`() =
    check("libera-100", declared = false, fontScale = 1f, rtl = false, dark = false)

  @Test fun `barra dichiarata a 100 per cento, ogni controllo ha almeno 48 dp`() =
    check("dichiarata-100", declared = true, fontScale = 1f, rtl = false, dark = false)

  @Test fun `un'azione alta non fa crescere la riga oltre l'area di tocco di 48 dp`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      density = LocalDensity.current.density
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
        FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
          FluidScreen(title = "Backup", onBack = {}, actions = {
            // Un'azione con un testo molto grande al 200%: alta ben oltre i 48 dp se la riga la lasciasse crescere.
            Box(Modifier.testTag("alta")) { Text("Salva", fontSize = 60.sp) }
          }) { item { Box(Modifier.height(600.dp)) } }
        }
      }
    }
    compose.frames(40)
    val tall = compose.onNodeWithTag("alta").fetchSemanticsNode().boundsInRoot
    assertTrue("l'azione e' alta %.1f dp, al piu' 48".format(tall.height / density), tall.height <= 48f * density + 0.5f)
    // E la riga dei controlli non e' cresciuta: il tasto Indietro sta ancora al centro della riga da 46 dp.
    val back = controls().first { describe(it).startsWith("Indietro") }.boundsInRoot
    assertEquals(FluidScreenDefaults.ControlRowHeight.value / 2f * density, back.center.y, 0.5f)
  }

  @Test fun `la riga disegnata resta alta 46 dp`() {
    assertEquals(46.dp, FluidScreenDefaults.ControlRowHeight)
  }
}
