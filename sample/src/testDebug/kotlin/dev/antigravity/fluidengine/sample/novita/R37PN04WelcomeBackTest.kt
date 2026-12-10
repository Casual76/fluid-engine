package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeContent
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeFeature
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · PN-04 (Pampa Notes): Indietro fra i passi dell'accoglienza. In `FluidWelcomeContent` con più passi, Indietro dal
 * secondo in poi torna al passo di prima; dal primo passa a chi sta sotto (la pagina, l'attività). Fuori dal «davanti»
 * (`LocalFluidRouteFront` falso) non prende Indietro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-xhdpi")
class R37PN04WelcomeBackTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val pages = listOf(
    FluidWelcomePage("Benvenuto in Note", listOf(FluidWelcomeFeature(FluidIcons.Lock, "Le note restano tue"))),
    FluidWelcomePage("Le cartelle", listOf(FluidWelcomeFeature(FluidIcons.Lock, "Ordina come vuoi"))),
    FluidWelcomePage("Tutto pronto", actionLabel = "Inizia"),
  )

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun installActivityBack(): IntArray {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    return received
  }

  private fun back() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      // Quello che il gestore ha scritto (la pila accorciata) arriva subito alla composizione.
      Snapshot.sendApplyNotifications()
    }
    settle()
  }

  private fun show(front: MutableState<Boolean>) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidRouteFront provides front) {
          FluidWelcomeContent(pages = pages, onFinish = {}, modifier = Modifier.fillMaxSize())
        }
      }
    }
    settle()
  }

  @Test fun `PN-04 Indietro torna al passo di prima e dal primo passa oltre`() {
    val activity = installActivityBack()
    show(mutableStateOf(true))
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Tutto pronto").assertIsDisplayed()

    back()
    compose.onNodeWithText("Le cartelle").assertIsDisplayed()
    back()
    compose.onNodeWithText("Benvenuto in Note").assertIsDisplayed()
    assertEquals("finché c'è un passo prima, Indietro è dell'accoglienza", 0, activity[0])

    back()
    assertEquals("dal primo passo Indietro passa oltre", 1, activity[0])
    compose.onNodeWithText("Benvenuto in Note").assertIsDisplayed()
  }

  @Test fun `PN-04 fuori dal davanti Indietro non e' dell'accoglienza`() {
    val activity = installActivityBack()
    val front = mutableStateOf(true)
    show(front)
    compose.onNodeWithText("Continua").performClick()
    settle()
    compose.onNodeWithText("Le cartelle").assertIsDisplayed()

    compose.runOnIdle { front.value = false }
    settle()
    back()
    assertEquals(1, activity[0])
    compose.onNodeWithText("Le cartelle").assertIsDisplayed()

    compose.runOnIdle { front.value = true }
    settle()
    back()
    compose.onNodeWithText("Benvenuto in Note").assertIsDisplayed()
    assertEquals(1, activity[0])
  }
}
