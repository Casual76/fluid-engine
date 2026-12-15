package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.accessibilityInfo
import dev.antigravity.fluidengine.sample.R39FControlsTestKit.frames
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-79 (Fluidify, `dc308d29`): `FluidButton(loading = true)` passava `enabled && !loading` al tocco, e TalkBack
 * leggeva «disattivato». Richiesta: il tasto resta non attivabile, ma TalkBack dice «in corso».
 *
 * Qui il nodo fuso del tasto (quello che TalkBack legge) e il nodo di accessibilità vero: in corso ha il nome, il ruolo di
 * pulsante e lo stato «In corso» («In progress» in inglese), non è spento e non ha l'azione del tocco; il dito non clicca.
 * Spento davvero resta «disattivato»; a riposo il tasto è quello di sempre.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39FY79LoadingButtonTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var loading by mutableStateOf(true)
  private var enabled by mutableStateOf(true)
  private var clicks = 0

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(language: FluidLanguage? = null) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val content = @androidx.compose.runtime.Composable {
          Box(Modifier.fillMaxSize().padding(40.dp)) {
            FluidButton("Salva", onClick = { clicks++ }, modifier = Modifier.testTag("tasto"), enabled = enabled, loading = loading)
          }
        }
        if (language != null) CompositionLocalProvider(LocalFluidLanguage provides language) { content() } else content()
      }
    }
    compose.frames(20)
  }

  private fun node(): SemanticsNode = compose.onNodeWithTag("tasto").fetchSemanticsNode()

  private fun describe(node: SemanticsNode): String = node.config.joinToString { "${it.key.name}=${it.value}" }

  @Test fun `in corso TalkBack dice In corso, non disattivato, e il tasto non si attiva`() {
    show()
    val n = node()
    val config = n.config
    assertEquals(describe(n), "In corso", config.getOrNull(SemanticsProperties.StateDescription))
    assertFalse("in corso non è «disattivato»: ${describe(n)}", SemanticsProperties.Disabled in config)
    assertFalse("in corso non si attiva: ${describe(n)}", SemanticsActions.OnClick in config)
    assertEquals(describe(n), Role.Button, config.getOrNull(SemanticsProperties.Role))
    assertEquals(describe(n), "Salva", config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text })
    val info = compose.runOnUiThread { accessibilityInfo(compose.activity, n) }!!
    assertTrue("il nodo di TalkBack è attivo (non «disattivato»)", info.isEnabled)
    assertFalse("il nodo di TalkBack non è cliccabile", info.isClickable)
    assertEquals("In corso", info.stateDescription?.toString())
    // Il dito non passa.
    compose.onNodeWithTag("tasto").performTouchInput { click() }
    compose.frames(20)
    assertEquals(0, clicks)
  }

  @Test fun `in inglese lo stato e' In progress`() {
    show(FluidLanguage.English)
    assertEquals("In progress", node().config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test fun `spento e in corso resta disattivato`() {
    enabled = false
    show()
    val n = node()
    assertTrue("spento: «disattivato» (${describe(n)})", SemanticsProperties.Disabled in n.config)
    assertNull(describe(n), n.config.getOrNull(SemanticsProperties.StateDescription))
  }

  @Test fun `a riposo e dopo il lavoro il tasto e' quello di sempre`() {
    loading = false
    show()
    fun check(phase: String) {
      val n = node()
      assertTrue("$phase: si attiva (${describe(n)})", SemanticsActions.OnClick in n.config)
      assertFalse("$phase: non spento (${describe(n)})", SemanticsProperties.Disabled in n.config)
      assertNull("$phase: nessuno stato (${describe(n)})", n.config.getOrNull(SemanticsProperties.StateDescription))
      assertEquals(Role.Button, n.config.getOrNull(SemanticsProperties.Role))
    }
    check("a riposo")
    compose.onNodeWithTag("tasto").performTouchInput { click() }
    compose.frames(20)
    assertEquals(1, clicks)
    loading = true
    compose.frames(10)
    assertEquals("In corso", node().config.getOrNull(SemanticsProperties.StateDescription))
    loading = false
    compose.frames(10)
    check("dopo il lavoro")
  }
}
