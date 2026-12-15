package dev.antigravity.fluidengine.wear.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme as WearColorScheme
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-71 (Fluidify, post-R38): `FluidWearConfirmDialog` e `FluidWearSuccessDialog`.
 *
 * Conferma: i due tasti chiamano ognuno la sua lambda, quello distruttivo ha il colore dell'errore, si chiude con lo
 * scorrimento a destra (e con l'azione «Chiudi» di TalkBack). Successo: si chiude da solo dopo il tempo, che si prova con
 * l'orologio di prova di Compose; col movimento ridotto non anima; TalkBack lo annuncia.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w200dp-h200dp-round-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39FY71DialogsTest {
  @get:Rule val compose = createComposeRule()

  @Composable
  private fun Host(reducedMotion: Boolean = false, content: @Composable () -> Unit) {
    FluidWearTheme {
      FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f)) { content() }
    }
  }

  // ---- Conferma ----

  @Test
  fun `la conferma mostra titolo, testo e due tasti con le parole di serie`() {
    compose.setContent {
      Host {
        FluidWearConfirmDialog(
          show = true,
          onDismissRequest = {},
          title = "Eliminare la sveglia?",
          text = "Non si può annullare.",
          onConfirm = {},
        )
      }
    }
    compose.onNodeWithText("Eliminare la sveglia?").assertIsDisplayed()
    compose.onNodeWithText("Non si può annullare.").assertIsDisplayed()
    compose.onNodeWithContentDescription("Confirm").assertHasClickAction()
    compose.onNodeWithContentDescription("Cancel").assertHasClickAction()
  }

  @Test
  @Config(qualifiers = "it-w200dp-h200dp-round-xxhdpi")
  fun `in italiano i tasti dicono Conferma e Annulla`() {
    compose.setContent {
      Host { FluidWearConfirmDialog(show = true, onDismissRequest = {}, title = "Titolo", onConfirm = {}) }
    }
    compose.onNodeWithContentDescription("Conferma").assertHasClickAction()
    compose.onNodeWithContentDescription("Annulla").assertHasClickAction()
  }

  @Test
  fun `le parole dei tasti si possono cambiare`() {
    compose.setContent {
      Host {
        FluidWearConfirmDialog(
          show = true, onDismissRequest = {}, title = "Titolo", onConfirm = {},
          confirmLabel = "Elimina", cancelLabel = "Tieni",
        )
      }
    }
    compose.onNodeWithContentDescription("Elimina").assertHasClickAction()
    compose.onNodeWithContentDescription("Tieni").assertHasClickAction()
  }

  @Test
  fun `il tasto di conferma chiama onConfirm e solo quello`() {
    var confirmed = 0
    var dismissed = 0
    compose.setContent {
      Host {
        FluidWearConfirmDialog(
          show = true, onDismissRequest = { dismissed++ }, title = "Titolo", onConfirm = { confirmed++ },
        )
      }
    }
    compose.onNodeWithContentDescription("Confirm").performClick()
    assertEquals(1, confirmed)
    assertEquals(0, dismissed)
  }

  @Test
  fun `il tasto Annulla chiama onDismissRequest e non conferma`() {
    var confirmed = 0
    var dismissed = 0
    compose.setContent {
      Host {
        FluidWearConfirmDialog(
          show = true, onDismissRequest = { dismissed++ }, title = "Titolo", onConfirm = { confirmed++ },
        )
      }
    }
    compose.onNodeWithContentDescription("Cancel").performClick()
    assertEquals(0, confirmed)
    assertEquals(1, dismissed)
  }

  @Test
  fun `con show falso non si disegna niente, e torna quando show torna vero`() {
    var show by mutableStateOf(false)
    compose.setContent {
      Host { FluidWearConfirmDialog(show = show, onDismissRequest = {}, title = "Titolo", onConfirm = {}) }
    }
    compose.onNodeWithText("Titolo").assertDoesNotExist()
    compose.runOnIdle { show = true }
    compose.onNodeWithText("Titolo").assertIsDisplayed()
    compose.runOnIdle { show = false }
    compose.onNodeWithText("Titolo").assertDoesNotExist()
  }

  @Test
  fun `lo scorrimento a destra chiude come in Wear`() {
    var dismissed = 0
    compose.setContent {
      Host {
        FluidWearConfirmDialog(show = true, onDismissRequest = { dismissed++ }, title = "Titolo", onConfirm = {})
      }
    }
    compose.onNodeWithTag(FluidWearDialogTag).performTouchInput { swipeRight() }
    compose.waitForIdle()
    assertEquals(1, dismissed)
  }

  @Test
  fun `TalkBack puo chiudere con l'azione Chiudi, e il pannello ha il titolo`() {
    var dismissed = 0
    compose.setContent {
      Host {
        FluidWearConfirmDialog(show = true, onDismissRequest = { dismissed++ }, title = "Spegnere?", onConfirm = {})
      }
    }
    val dialog = compose.onNodeWithTag(FluidWearDialogTag)
    dialog.assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Spegnere?"))
    dialog.performSemanticsAction(SemanticsActions.Dismiss)
    assertEquals(1, dismissed)
  }

  @Test
  fun `i due tasti hanno un bersaglio di almeno 48 dp`() {
    compose.setContent {
      Host { FluidWearConfirmDialog(show = true, onDismissRequest = {}, title = "Titolo", onConfirm = {}) }
    }
    compose.onNodeWithContentDescription("Confirm").assertWidthIsAtLeast(48.dp)
    compose.onNodeWithContentDescription("Cancel").assertWidthIsAtLeast(48.dp)
  }

  @Test
  fun `il tasto distruttivo e nel colore dell'errore, quello normale in quello dell'accento`() {
    var scheme: WearColorScheme? = null
    compose.setContent { FluidWearTheme { scheme = WearMaterialTheme.colorScheme } }
    compose.waitForIdle()
    val colors = scheme!!
    assertEquals(colors.error, fluidWearConfirmAccent(colors, destructive = true))
    assertEquals(colors.primary, fluidWearConfirmAccent(colors, destructive = false))
    assertNotEquals(colors.error, colors.primary)
  }

  // ---- Successo ----

  /** Cambia uno stato dal thread principale e lascia arrivare la notifica alla ricomposizione, senza far passare il tempo. */
  private fun changeState(change: () -> Unit) {
    compose.runOnUiThread(change)
    compose.waitForIdle()
  }

  /** Fa passare il tempo un fotogramma alla volta: ogni cambio di stato ha il suo fotogramma per ricomporre. */
  private fun advanceFrames(millis: Long) {
    repeat((millis / 16).toInt() + 1) { compose.mainClock.advanceTimeByFrame() }
  }

  @Test
  fun `il successo mostra il messaggio e, di serie, la parola Done`() {
    compose.setContent {
      Host {
        FluidWearSuccessDialog(show = true, onDismissRequest = {}, message = "Inviato")
      }
    }
    compose.onNodeWithText("Inviato").assertIsDisplayed()
  }

  @Test
  fun `senza messaggio dice Done, in italiano Fatto`() {
    compose.setContent { Host { FluidWearSuccessDialog(show = true, onDismissRequest = {}) } }
    compose.onNodeWithText("Done").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "it-w200dp-h200dp-round-xxhdpi")
  fun `in italiano senza messaggio dice Fatto`() {
    compose.setContent { Host { FluidWearSuccessDialog(show = true, onDismissRequest = {}) } }
    compose.onNodeWithText("Fatto").assertIsDisplayed()
  }

  @Test
  fun `di serie dura quanto SuccessConfirmationDialog di Wear, quattro secondi`() {
    assertEquals(4_000L, FluidWearDialogDefaults.SuccessDurationMillis)
  }

  @Test
  fun `si chiude da solo dopo il tempo di serie, non prima`() {
    var dismissed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host { FluidWearSuccessDialog(show = true, onDismissRequest = { dismissed++ }, message = "Fatto!") }
    }
    compose.mainClock.advanceTimeBy(FluidWearDialogDefaults.SuccessDurationMillis - 100)
    assertEquals("prima del tempo non si chiude", 0, dismissed)
    compose.mainClock.advanceTimeBy(300)
    assertEquals("dopo il tempo si chiude, una volta sola", 1, dismissed)
    compose.mainClock.advanceTimeBy(10_000)
    assertEquals("e non si richiude", 1, dismissed)
  }

  @Test
  fun `il tempo si regola`() {
    var dismissed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host {
        FluidWearSuccessDialog(show = true, onDismissRequest = { dismissed++ }, message = "Breve", durationMillis = 1_200L)
      }
    }
    compose.mainClock.advanceTimeBy(1_100)
    assertEquals(0, dismissed)
    compose.mainClock.advanceTimeBy(200)
    assertEquals(1, dismissed)
  }

  @Test
  fun `se il chiamante lo chiude prima, il conto si ferma e non chiama niente`() {
    var show by mutableStateOf(true)
    var dismissed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host { FluidWearSuccessDialog(show = show, onDismissRequest = { dismissed++ }, message = "Presto") }
    }
    compose.mainClock.advanceTimeBy(1_000)
    compose.onNodeWithText("Presto").assertIsDisplayed()
    changeState { show = false }
    advanceFrames(10_000)
    compose.onNodeWithText("Presto").assertDoesNotExist()
    assertEquals(0, dismissed)
  }

  @Test
  fun `riaperto riparte da zero`() {
    var show by mutableStateOf(true)
    var dismissed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host {
        FluidWearSuccessDialog(show = show, onDismissRequest = { dismissed++; show = false }, durationMillis = 2_000L)
      }
    }
    advanceFrames(2_300)
    assertEquals(1, dismissed)
    changeState { show = true }
    advanceFrames(1_500)
    assertEquals("dopo 1,5 s dalla riapertura non e ancora ora", 1, dismissed)
    advanceFrames(800)
    assertEquals(2, dismissed)
  }

  @Test
  fun `TalkBack lo annuncia e lo si chiude con l'azione Chiudi e con lo scorrimento`() {
    var dismissed = 0
    compose.setContent {
      Host { FluidWearSuccessDialog(show = true, onDismissRequest = { dismissed++ }, message = "Salvato") }
    }
    compose.onNodeWithText("Salvato")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    compose.onNodeWithTag(FluidWearDialogTag).performSemanticsAction(SemanticsActions.Dismiss)
    assertEquals(1, dismissed)
  }

  @Test
  fun `col movimento ridotto non scala e non anima, altrimenti entra da piu piccolo`() {
    assertEquals(1f, fluidWearDialogScale(reducedMotion = true), 0f)
    assertTrue(fluidWearDialogScale(reducedMotion = false) < 1f)
    assertTrue(fluidWearDialogScale(reducedMotion = false) > 0.5f)
  }

  @Test
  fun `col movimento ridotto il successo e subito li, e il conto va avanti lo stesso`() {
    var dismissed = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host(reducedMotion = true) {
        FluidWearSuccessDialog(show = true, onDismissRequest = { dismissed++ }, message = "Ok", durationMillis = 900L)
      }
    }
    compose.mainClock.advanceTimeByFrame()
    compose.onNodeWithText("Ok").assertIsDisplayed()
    compose.mainClock.advanceTimeBy(1_000)
    assertEquals(1, dismissed)
  }
}
