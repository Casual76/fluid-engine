package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.accessibilityInfo
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frames
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidQuickAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · A11-E18 (Archive) e N-E1 (PampAI): un [FluidChip] che fa una cosa («Apri Meteo», «Sposta in…») si leggeva in
 * TalkBack come un filtro spento: «non selezionato», `[unchecked]` nel dump di accessibilità. Richiesta: il chip d'azione
 * non espone uno stato di selezione; il chip di serie resta com'era.
 *
 * Qui, sulla pagina piatta (la pastiglia opaca) e sul vetro di una pagina ambientale (la lastra di vetro): con
 * `selectable = false` il nodo del chip non ha `Selected`, è un tasto che si tocca, e il nodo di TalkBack non è
 * «spuntabile», anche quando il chip ha l'aspetto di scelto; di serie il chip dice «selezionato» o «non selezionato» come
 * prima, e il nodo di TalkBack lo è.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39A11E18ActionChipTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var clicks = 0

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Composable
  private fun Chips() {
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FluidChip("Apri Meteo", selected = false, onClick = { clicks++ }, modifier = Modifier.testTag("azione"), selectable = false)
      FluidChip("Sposta in…", selected = true, onClick = { clicks++ }, modifier = Modifier.testTag("azione-accesa"),
        leading = { FluidIcon(FluidIcons.Folder, null) }, selectable = false)
      FluidChip("Non letti", selected = false, onClick = {}, modifier = Modifier.testTag("filtro-spento"))
      FluidChip("Con allegati", selected = true, onClick = {}, modifier = Modifier.testTag("filtro-acceso")) {
        FluidIcon(FluidIcons.Folder, null)
      }
    }
  }

  @Suppress("DEPRECATION")
  @Test fun ancheLaVecchiaAzioneRapidaRestaUnTastoSenzaSelezione() {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidQuickAction("Apri", Modifier.testTag("rapida")) { clicks++ }
      }
    }
    compose.frames(10)
    val action = node("rapida")
    assertFalse(SemanticsProperties.Selected in action.config)
    assertEquals(Role.Button, action.config.getOrNull(SemanticsProperties.Role))
    compose.onNodeWithTag("rapida").performTouchInput { click() }
    compose.frames(20)
    assertEquals(1, clicks)
  }

  private fun show(glass: Boolean) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = glass)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        if (glass) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().glassBackdropSource(backdrop)) {
              repeat(6) { i -> Box(Modifier.fillMaxWidth().height(70.dp).background(if (i % 2 == 0) Color(0xFF3366CC) else Color(0xFFEEDD88))) }
            }
            CompositionLocalProvider(LocalFluidCanvasBackdrop provides backdrop) { Chips() }
          }
        } else {
          Chips()
        }
      }
    }
    compose.frames(30)
  }

  private fun node(tag: String): SemanticsNode = compose.onNodeWithTag(tag).fetchSemanticsNode()

  private fun describe(node: SemanticsNode) = node.config.joinToString { "${it.key.name}=${it.value}" }

  private fun check(glass: Boolean) {
    show(glass)
    val where = if (glass) "vetro" else "opaco"
    for (tag in listOf("azione", "azione-accesa")) {
      val n = node(tag)
      assertFalse("$where $tag: stato di selezione (${describe(n)})", SemanticsProperties.Selected in n.config)
      assertEquals("$where $tag: ruolo (${describe(n)})", Role.Button, n.config.getOrNull(SemanticsProperties.Role))
      assertTrue("$where $tag: si tocca (${describe(n)})", SemanticsActions.OnClick in n.config)
      val info = compose.runOnUiThread { accessibilityInfo(compose.activity, n) }!!
      assertFalse("$where $tag: TalkBack lo legge come spuntabile", info.isCheckable)
      assertFalse("$where $tag: TalkBack lo legge come scelto", info.isSelected)
    }
    for ((tag, selected) in listOf("filtro-spento" to false, "filtro-acceso" to true)) {
      val n = node(tag)
      assertEquals("$where $tag: di serie lo stato di selezione (${describe(n)})", selected, n.config.getOrNull(SemanticsProperties.Selected))
      assertEquals("$where $tag: ruolo (${describe(n)})", Role.Button, n.config.getOrNull(SemanticsProperties.Role))
      val info = compose.runOnUiThread { accessibilityInfo(compose.activity, n) }!!
      assertTrue("$where $tag: di serie TalkBack lo legge spuntabile", info.isCheckable)
      assertEquals("$where $tag: di serie TalkBack lo legge scelto", selected, info.isChecked || info.isSelected)
    }
    println("R39 A11-E18 $where: " + listOf("azione", "azione-accesa", "filtro-spento", "filtro-acceso").joinToString("; ") { "$it ${describe(node(it))}" })
    // Il chip d'azione si tocca come prima.
    compose.onNodeWithTag("azione").performTouchInput { click() }
    compose.frames(20)
    assertEquals("$where: il chip d'azione si tocca", 1, clicks)
  }

  @Test fun `chip d'azione sulla pagina piatta`() = check(glass = false)

  @Test fun `chip d'azione sul vetro`() = check(glass = true)
}
