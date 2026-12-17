package dev.antigravity.fluidengine.sharein

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w750dp-h1100dp-xhdpi")
class R39E165DestinationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val state = FluidShareInState(FluidShareInPolicy()).apply {
    incoming = FluidIncoming.Text("Prova", null)
    phase = FluidShareInPhase.Ready
  }
  private val one = FluidShareInDestination("1", "Scelta")
  private val two = FluidShareInDestination("2", "Due")
  private val three = FluidShareInDestination("3", "Tre")
  private var list by mutableStateOf(listOf(one, three))
  private var initial by mutableStateOf("1")
  private val result = CompletableDeferred<FluidShareInDestination?>()
  private var saved: String? = null

  private fun show(language: FluidLanguage = FluidLanguage.Italian) = StateRestorationTester(compose).also { restore ->
    restore.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        CompositionLocalProvider(LocalFluidLanguage provides language) {
          FluidShareInSheet(state, list, { target, _ -> saved = target.id }, {}, "Archivio",
            initialDestination = initial, onChooseDestination = { result.await() })
        }
      }
    }
  }

  private fun row(id: String) = compose.onNodeWithTag(FluidShareInTags.destination(id))
  private fun save(id: String) {
    row(id).assertIsSelected()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(id, saved) }
  }

  @Test fun manualChoiceSurvivesInsertionRemovalReorderNewDefaultAndRestore() {
    val restore = show()
    row("1").assertIsSelected()
    row("3").performClick()
    for (next in listOf(listOf(two, one, three), listOf(three, one, two), listOf(one, three))) {
      compose.runOnIdle { list = next }
      row("3").assertIsSelected()
    }
    compose.runOnIdle { initial = "2" }
    restore.emulateSavedInstanceStateRestore()
    save("3")
  }

  @Test fun lateChoiceWritesToCurrentSelection() {
    val restore = show()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { list = listOf(two, three, one) }
    row("1").assertIsSelected()
    compose.runOnIdle { result.complete(three) }
    row("3").assertIsSelected()
    restore.emulateSavedInstanceStateRestore()
    save("3")
  }

  @Test fun nullChoiceKeepsTheManualTargetAndUntouchedChoiceTracksTheSuggestion() {
    show()
    compose.runOnIdle { initial = "3" }
    row("3").assertIsSelected()
    row("1").performClick()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle {
      list = listOf(three, two, one)
      result.complete(null)
    }
    save("1")
  }

  @Test fun externalFolderAppearsOnlyOnceEvenWhenProposed() {
    val restore = show()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { result.complete(two) }
    row("2").assertIsSelected()
    compose.runOnIdle { list = listOf(one, two, three) }
    restore.emulateSavedInstanceStateRestore()
    save("2")
  }

  @Test fun externalFolderBecomesAnAppProposalAndThenDisappears() {
    show()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { result.complete(two) }
    row("2").assertIsSelected()
    compose.runOnIdle { list = listOf(one, two, three) }
    row("2").assertIsSelected()
    compose.runOnIdle { list = listOf(one, three) }
    row("2").assertDoesNotExist()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
  }

  @Test fun missingManualChoiceNeverRedirectsSave() {
    val restore = show()
    row("3").performClick()
    compose.runOnIdle { list = listOf(one) }
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    row("1").assertIsNotSelected()
    val reason = "La destinazione non è più disponibile. Scegline un’altra."
    compose.onNodeWithText(reason).assertExists()
    assertEquals(reason, compose.onNodeWithTag(FluidShareInTags.Save).fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    restore.emulateSavedInstanceStateRestore()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.runOnIdle { list = listOf(one, three) }
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    row("1").performClick()
    save("1")
  }

  @Test fun pickerCannotReviveARemovedProposalAsAnExternalFolder() {
    show(FluidLanguage.English)
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { list = listOf(one) }
    compose.waitForIdle()
    compose.runOnIdle { result.complete(three) }
    row("3").assertDoesNotExist()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.onNodeWithText("This destination is no longer available. Choose another one.").assertExists()
  }

  @Test fun lateExternalChoiceSurvivesActivityRecreation() {
    // Lo stesso stato della sessione attraversa la rotazione come in rememberFluidShareInState.
    val content: @Composable () -> Unit = {
      FluidTheme(EngineSettings(), systemBars = false) {
        FluidShareInSheet(state, list, { target, _ -> saved = target.id }, {}, "Archivio",
          initialDestination = initial, onChooseDestination = { result.await() })
      }
    }
    compose.setContent(content)
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { list = listOf(three, one) }
    compose.waitForIdle()
    compose.runOnIdle { result.complete(two) }
    row("2").assertIsSelected()
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    save("2")
  }

  @Test fun selectionAndUpdateInSameFrame() {
    val restore = show()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle {
      list = listOf(two, three, one)
      result.complete(three)
    }
    row("3").assertIsSelected()
    restore.emulateSavedInstanceStateRestore()
    save("3")
  }

  private val gone = "La destinazione non è più disponibile. Scegline un’altra."

  /** L'app ricarica i volumi: per un istante l'elenco è vuoto. */
  @Test fun anEmptyListForAnInstantKeepsTheChoiceWithoutSaying() {
    show()
    row("3").performClick()
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { list = emptyList() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.onNodeWithText(gone).assertDoesNotExist()
    compose.runOnIdle { list = listOf(one, three) }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.mainClock.autoAdvance = true
    compose.onNodeWithText(gone).assertDoesNotExist()
    save("3")
  }

  /** Prima «Scegli…», poi una cartella dell'app: quella esterna resta fra le righe, ma l'elenco dell'app è comunque vuoto. */
  private fun chosenAfterAnExternalFolder() {
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { result.complete(two) }
    row("2").assertIsSelected()
    row("3").performClick()
    row("3").assertIsSelected()
  }

  @Test fun anEmptyListForAnInstantKeepsTheChoiceEvenWithAnExternalFolder() {
    show()
    chosenAfterAnExternalFolder()
    compose.mainClock.autoAdvance = false
    compose.runOnIdle { list = emptyList() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.onNodeWithText(gone).assertDoesNotExist()
    compose.runOnIdle { list = listOf(one, three) }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.mainClock.autoAdvance = true
    compose.onNodeWithText(gone).assertDoesNotExist()
    save("3")
  }

  @Test fun theChoiceSurvivesALateListEvenWithAnExternalFolder() {
    val restore = show()
    chosenAfterAnExternalFolder()
    compose.runOnIdle { list = emptyList() }
    restore.emulateSavedInstanceStateRestore()
    compose.runOnIdle { list = listOf(one, three) }
    save("3")
  }

  /** Con l'elenco dell'app vuoto la cartella di «Scegli…» resta scelta e si può salvare. */
  @Test fun theExternalFolderStaysChosenWhileTheListIsEmpty() {
    show()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.runOnIdle { result.complete(two) }
    compose.runOnIdle { list = emptyList() }
    save("2")
  }

  /** L'elenco resta vuoto: allora lo dice, «Salva» resta spento, e non sceglie un'altra cartella da sé. */
  @Test fun anEmptyListThatStaysEmptySaysSoAndNeverRedirects() {
    show()
    row("3").performClick()
    compose.runOnIdle { list = emptyList() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(2_000)
    compose.onNodeWithText(gone).assertExists()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.runOnIdle { list = listOf(one, two) }
    row("1").assertIsNotSelected()
    compose.onNodeWithText(gone).assertExists()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
  }

  /** Ricreazione con l'elenco che arriva dopo il primo fotogramma, come un Flow che parte vuoto. */
  @Test fun theChoiceSurvivesARestoreWhoseListArrivesLate() {
    val restore = show()
    row("3").performClick()
    compose.runOnIdle { list = emptyList() }
    restore.emulateSavedInstanceStateRestore()
    compose.runOnIdle { list = listOf(one, three) }
    save("3")
  }

  /** La cartella della scorciatoia sparisce a foglio aperto: non si salva nella prima dell'elenco senza dirlo. */
  @Test fun aMissingSuggestionNeverRedirectsSaveAndANewOneIsFollowed() {
    initial = "3"
    val restore = show()
    row("3").assertIsSelected()
    compose.runOnIdle { list = listOf(one, two) }
    row("1").assertIsNotSelected()
    compose.onNodeWithText(gone).assertExists()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    restore.emulateSavedInstanceStateRestore()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled()
    compose.runOnIdle { initial = "2" }
    compose.onNodeWithText(gone).assertDoesNotExist()
    save("2")
  }

  /** Una proposta che nell'elenco non c'è mai stata non conta: vale la prima, come sempre. */
  @Test fun aSuggestionNeverSeenFallsBackToTheFirst() {
    initial = "9"
    show()
    save("1")
  }

  /** Mentre «Scegli…» è aperto la destinazione sta per cambiare: «Salva» aspetta. */
  @Test fun saveWaitsWhileTheFolderPickerIsOpen() {
    show()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled()
    compose.onNodeWithTag(FluidShareInTags.Choose).performClick()
    compose.onNodeWithTag(FluidShareInTags.Save).assertIsNotEnabled().performClick()
    compose.runOnIdle { assertEquals(null, saved) }
    compose.runOnIdle { result.complete(null) }
    save("1")
  }
}
