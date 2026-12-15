package dev.antigravity.fluidengine.sample

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · M-171 (Pampa Mail, F8.6) · **La conferma in alto non copre Indietro e le azioni della barra.**
 *
 * Una schermata vera (`FluidScreen` col tasto Indietro e un'azione nella barra) e l'host degli avvisi alla radice, come
 * in un'app. Fino alla R38 la card in alto si posava subito sotto la barra di stato, cioè sopra la riga dei tasti: per i
 * suoi secondi di lettura il dito su Indietro toccava la card. Ora una conferma (nessuna azione, posto di serie) si posa
 * sotto quella riga: la prova tocca Indietro e l'azione **col dito** (un tocco vero, che passa dal hit test della radice,
 * non dall'azione di accessibilità) mentre la card è a schermo.
 *
 * Una card con azioni e una con `placement = Top` restano dov'erano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h760dp-xhdpi")
class R39M171NotificationTopBarTest {
  @get:Rule val compose = createComposeRule()

  private lateinit var state: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private var backs = 0
  private var searches = 0

  private val message = "Messaggio spostato in Archivio"

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidNotificationHostState()
        state = host
        scope = rememberCoroutineScope()
        Box(Modifier.fillMaxSize()) {
          FluidScreen(
            title = "Posta in arrivo",
            onBack = { backs++ },
            actions = { FluidBarAction(icon = FluidIcons.Search, contentDescription = "Cerca", onClick = { searches++ }) },
          ) {
            items(30) { Text("Messaggio numero $it") }
          }
          FluidNotificationHost(state = host, modifier = Modifier.align(Alignment.TopCenter))
        }
      }
    }
    compose.waitForIdle()
  }

  private fun publish(notification: FluidNotification) {
    compose.runOnIdle { scope.launch { state.show(notification) } }
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
    compose.onNodeWithText(notification.message, useUnmergedTree = true).assertExists("la card deve essere a schermo")
  }

  private fun confirmation(placement: FluidNotificationPlacement = FluidNotificationPlacement.Automatic) =
    FluidNotification(
      id = "conferma-$placement",
      title = "",
      message = message,
      tone = FluidNotificationTone.Success,
      durationMillis = 600_000L,
      placement = placement,
    )

  private fun DpRect.toRect() = Rect(left.value, top.value, right.value, bottom.value)

  private fun bounds(text: String? = null, description: String? = null): Rect {
    val node = if (text != null) {
      compose.onNodeWithText(text, useUnmergedTree = true)
    } else {
      compose.onNodeWithContentDescription(checkNotNull(description))
    }
    return node.getUnclippedBoundsInRoot().toRect()
  }

  /** Il riquadro della card: il suo testo sta dentro, e la card copre tutta la larghezza utile sopra e sotto il testo. */
  private fun cardBand(): ClosedFloatingPointRange<Float> {
    val text = bounds(text = message)
    return text.top..text.bottom
  }

  private fun overlapsVertically(a: ClosedFloatingPointRange<Float>, b: Rect): Boolean =
    a.start < b.bottom && b.top < a.endInclusive

  @Test
  fun conIlMessaggioAschermoIndietroELeAzioniSiToccano() {
    scene()
    publish(confirmation())
    val back = bounds(description = "Indietro")
    val search = bounds(description = "Cerca")
    val card = bounds(text = message)
    assertFalse("il testo della card sta sopra Indietro: $card / $back", overlapsVertically(cardBand(), back))
    assertTrue("la card sta sotto la riga dei tasti", card.top >= back.bottom)

    compose.onNodeWithContentDescription("Indietro").performTouchInput { click() }
    compose.waitForIdle()
    assertEquals("il dito su Indietro deve arrivare a Indietro, con la card a schermo", 1, backs)
    compose.onNodeWithContentDescription("Cerca").performTouchInput { click() }
    compose.waitForIdle()
    assertEquals("il dito sull'azione della barra deve arrivare all'azione", 1, searches)
    compose.onNodeWithText(message, useUnmergedTree = true).assertExists("la card è ancora a schermo")
    assertTrue(search.width > 0f)
  }

  @Test
  fun unaCardConAzioniRestaInCima() {
    scene()
    publish(
      FluidNotification(
        id = "con-azioni",
        title = "Nuovo messaggio",
        message = message,
        durationMillis = 600_000L,
        actions = listOf(FluidNotificationAction("Apri", onClick = {})),
      ),
    )
    val back = bounds(description = "Indietro")
    val card = bounds(text = "Nuovo messaggio")
    // Il posto di prima: subito sotto la barra di stato, sopra la riga dei tasti.
    assertTrue("una card con azioni resta in cima: $card / $back", card.top < back.bottom)
  }

  @Test
  fun unaCardInCimaPerSceltaDellAppRestaDovEra() {
    scene()
    publish(confirmation(FluidNotificationPlacement.Top))
    val back = bounds(description = "Indietro")
    val card = bounds(text = message)
    assertTrue("con placement = Top la card resta dov'era: $card / $back", card.top < back.bottom)
  }
}
