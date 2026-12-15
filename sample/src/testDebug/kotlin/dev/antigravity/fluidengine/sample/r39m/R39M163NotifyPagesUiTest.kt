package dev.antigravity.fluidengine.sample.r39m

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidHeroMotif
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHealthPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageTags
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-163 (Pampa Mail, ENG-F6-02), secondo punto. Le due pagine delle notifiche con un centro finto: `footer` scorre in
 * fondo alla lista, `contentMaxWidth` fissa la larghezza di lettura su un tablet (di serie quella di `FluidScreen`),
 * `ambient` e `glass` fanno i gruppi di vetro. Di serie niente cambia su un telefono.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R39M163NotifyPagesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
      left -= 16
    }
  }

  private fun themed(dark: Boolean = false, manualClock: Boolean = false, content: @Composable () -> Unit) {
    // Per i pixel l'orologio si ferma e si avanza a mano: la finestra si copia com'è (`R39MCapture`).
    if (manualClock) compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(
        settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) },
        systemBars = false,
      ) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 1f),
          LocalFluidGlassModalHostState provides host,
        ) {
          Box(Modifier.fillMaxSize()) {
            content()
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(400)
  }

  private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

  private fun top(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

  private fun bottom(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.bottom

  private fun headerTop(text: String): Float = compose.onAllNodesWithText(text).fetchSemanticsNodes().single().boundsInRoot.top

  private fun headerBottom(text: String): Float = compose.onAllNodesWithText(text).fetchSemanticsNodes().single().boundsInRoot.bottom

  // --- secondo punto: footer, larghezza di lettura, vetro -----------------------------------------------------------

  private val footerText = "Versione 1.2.3 · costruita il 14/12"
  private val footer: LazyListScope.() -> Unit = { item(key = "piede") { Text(footerText) } }

  @Test fun `il footer delle impostazioni scorre in fondo alla lista`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS, digest = true), onBack = {}, footer = footer) }
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(footerText))
    advance(200)
    val footerTop = compose.onAllNodesWithText(footerText).fetchSemanticsNodes().single().boundsInRoot.top
    // Dopo lo scorrimento il piede sta sotto l'ultima riga di tutte («Le notifiche non arrivano?», nel gruppo «Altro»).
    val others = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
      .filter { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == footerText } != true }
    assertTrue("il piede e' sotto tutto il resto che si vede (${others.size} nodi di testo)", others.all { it.boundsInRoot.bottom <= footerTop + 1f })
  }

  @Test fun `il footer della salute scorre in fondo alla lista`() {
    themed { FluidNotificationHealthPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}, footer = footer) }
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(footerText))
    advance(200)
    val footerTop = compose.onAllNodesWithText(footerText).fetchSemanticsNodes().single().boundsInRoot.top
    assertTrue("sotto l'ultimo controllo", footerTop >= bottom(FluidNotifyPageTags.check("exact")))
  }

  /** La larghezza di una riga, in dp: quella della colonna di lettura. */
  private fun width(tag: String): Dp = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot().let { it.right - it.left }

  @Test fun `su un telefono la colonna e' quella di sempre`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}) }
    val expected = 400.dp - FluidScreenDefaults.HorizontalPadding * 2
    assertEquals(expected.value, width(FluidNotifyPageTags.channel("a:msg")).value, 1f)
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h900dp-xhdpi")
  fun `su un tablet la colonna delle impostazioni sta alla larghezza di lettura, e contentMaxWidth la cambia`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}) }
    assertEquals("la misura di lettura di FluidScreen", FluidScreenDefaults.ContentMaxWidth.value, width(FluidNotifyPageTags.channel("a:msg")).value, 1f)
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h900dp-xhdpi")
  fun `su un tablet contentMaxWidth stringe la colonna delle impostazioni`() {
    themed { FluidNotificationSettingsPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}, contentMaxWidth = 500.dp) }
    assertEquals(500f, width(FluidNotifyPageTags.channel("a:msg")).value, 1f)
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h900dp-xhdpi")
  fun `su un tablet la salute sta alla larghezza di lettura, e contentMaxWidth la cambia`() {
    themed { FluidNotificationHealthPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}) }
    assertEquals(FluidScreenDefaults.ContentMaxWidth.value, width(FluidNotifyPageTags.check("permission")).value, 1f)
  }

  @Test
  @Config(qualifiers = "it-w1280dp-h900dp-xhdpi")
  fun `su un tablet contentMaxWidth stringe la colonna della salute`() {
    themed { FluidNotificationHealthPage(center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {}, contentMaxWidth = 480.dp) }
    assertEquals(480f, width(FluidNotifyPageTags.check("permission")).value, 1f)
  }

  /** Il fondo medio di una fascia a sinistra della riga: dentro il gruppo, fuori dall'icona. */
  private fun read(tag: String) = R39MCapture.read(compose, compose.activity, tag)

  @Test fun `con ambient e glass i gruppi della pagina sono di vetro, senza no`() {
    var glass by mutableStateOf(false)
    themed(dark = true, manualClock = true) {
      FluidNotificationSettingsPage(
        center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {},
        ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) },
        glass = glass,
      )
    }
    val off = read(FluidNotifyPageTags.channel("a:msg"))
    glass = true
    advance(800)
    R39MCapture.assertGlassTurnedOn("M-163 impostazioni", off, read(FluidNotifyPageTags.channel("a:msg")))
  }

  @Test fun `con ambient e glass anche la salute e di vetro`() {
    var glass by mutableStateOf(false)
    themed(dark = true, manualClock = true) {
      FluidNotificationHealthPage(
        center = R39MCenter(R39M_TWO_ACCOUNTS), onBack = {},
        ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary, motif = FluidHeroMotif.Cards) },
        glass = glass,
      )
    }
    val off = read(FluidNotifyPageTags.check("permission"))
    glass = true
    advance(800)
    R39MCapture.assertGlassTurnedOn("M-163 salute", off, read(FluidNotifyPageTags.check("permission")))
  }
}
