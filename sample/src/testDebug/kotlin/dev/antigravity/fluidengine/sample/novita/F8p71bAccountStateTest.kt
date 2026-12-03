package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountSections
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.testing.FakeChatStore
import dev.antigravity.fluidengine.account.ui.PampaAccountLabels
import dev.antigravity.fluidengine.account.ui.rememberPampaAccountMenuAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMenuActions
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.runBlocking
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
 * F8.71b (M-99, Pampa Mail): `rememberPampaAccountMenuAction` sopra lo Store finto di `engine-account-testing`, come la
 * prova un'app. Lo stato e l'intent dello Store vengono dal cliente dell'account col trasporto finto: la voce mostra chi e'
 * entrato, cambia col menu aperto quando lo Store finto esce, e il tocco apre lo Store finto sulla pagina giusta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class F8p71bAccountStateTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val store = FakeChatStore()
  private val client = PampaAccountClient({ store.host }, store, elapsed = { store.clock.now })
  private val english = PampaAccountLabels.english()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun openMenu() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        val account = rememberPampaAccountMenuAction(labels = english, state = client.state, storeIntent = client::storeIntent)
        val menu = remember(account) {
          FluidMenuActions { listOf(account(), FluidContextAction("Settings", startsSection = true) {}) }
        }
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(
              Modifier
                .align(Alignment.TopCenter)
                .padding(vertical = 24.dp)
                .size(64.dp)
                .fluidContextMenu(actions = { menu })
                .testTag("avatar"),
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
    compose.onNodeWithTag("avatar").performTouchInput { up() }
    settle()
  }

  private fun settle() {
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun shows(text: String): Boolean = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun `la voce legge lo Store finto, cambia col menu aperto e il tocco apre lo Store finto`() {
    store.signIn(account = "acc-ada", name = "Ada Lovelace")
    runBlocking { client.refresh() }
    assertTrue("il cliente sopra il finto: ${client.state.value}", client.state.value is AccountState.SignedIn)

    openMenu()
    assertTrue("entrati, la voce ha il nome dello Store finto", shows("Ada Lovelace"))
    assertTrue(shows(english.signedIn))

    // Lo Store finto esce col menu aperto: la voce cambia sotto gli occhi.
    store.signOut()
    runBlocking { client.refresh() }
    settle()
    assertTrue("uscito, la voce lo dice: ${client.state.value}", shows(english.signedOut))
    assertTrue("il nome non c'e' piu'", !shows("Ada Lovelace"))

    compose.onNode(hasText(english.title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    val started = shadowOf(compose.activity).nextStartedActivity
    assertEquals(AccountProtocol.ACTION_OPEN, started?.action)
    assertEquals(FakeChatStore.PACKAGE, started?.`package`)
    assertEquals(AccountSections.SIGN_IN, started?.getStringExtra(AccountProtocol.EXTRA_SECTION))
  }
}
