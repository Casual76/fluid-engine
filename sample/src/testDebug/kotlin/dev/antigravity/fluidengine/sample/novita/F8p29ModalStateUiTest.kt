package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetPages
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomePage
import dev.antigravity.fluidengine.ui.fluid.FluidWelcomeSheet
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * F8.29 · Lo stato dentro i fogli e i pop-up sopravvive alla ricreazione dell'attività (rotazione, tema, lingua).
 *
 * L'host dei modali componeva il contenuto sotto `key(entry)`, e la voce è un oggetto nuovo a ogni ricreazione: un
 * `rememberSaveable` scritto dentro un foglio, un pop-up, un avviso o una pagina intera non si ritrovava (trovato da
 * Muse C il 28/11). Ogni prova tiene un contatore anche **fuori** dal modale, nella pagina: quello è sempre tornato, e
 * dice che la ricreazione della prova salva e rimette davvero lo stato.
 *
 * La galleria dichiara `configChanges` e non ricrea l'attività girando lo schermo: le ricreazioni qui le fa
 * `StateRestorationTester`, e una volta `ActivityScenario.recreate()`, la rotazione vera di un'app senza `configChanges`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-xhdpi")
class F8p29ModalStateUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  /** Un contatore salvato con `rememberSaveable`: dice quante volte è stato toccato. */
  @Composable
  private fun Counter(tag: String) {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Text("$tag $count", Modifier.testTag(tag).clickable { count++ })
  }

  /** Un campo scritto, salvato con `rememberSaveable`. */
  @Composable
  private fun Field(tag: String) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    BasicTextField(value = text, onValueChange = { text = it }, modifier = Modifier.testTag(tag).fillMaxWidth())
  }

  private fun tap(tag: String, times: Int = 1) = repeat(times) {
    compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
    settle()
  }

  private fun counts(tag: String, value: Int) = compose.onNodeWithTag(tag).assertTextEquals("$tag $value")

  private fun exists(tag: String) =
    compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

  private fun fieldText(tag: String): String =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

  // --- Le quattro presentazioni dell'host --------------------------------------------------------------------------

  @Test fun `foglio - il campo scritto e il contatore tornano dopo la ricreazione`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Counter("pagina")
        FluidGlassSheet(visible = open, onDismissRequest = { open = false }) {
          Field("campo")
          Counter("foglio")
        }
      }
    }
    settle()
    compose.onNodeWithTag("campo").performTextInput("Ciao Alessio")
    tap("foglio", 3)
    tap("pagina", 2)

    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("pagina", 2)
    // Prima: «foglio 0» e il campo vuoto.
    counts("foglio", 3)
    assertEquals("il campo resta scritto", "Ciao Alessio", fieldText("campo"))
  }

  @Test fun `pop-up - lo stato torna dopo la ricreazione`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Counter("pagina")
        FluidGlassModalPortal(
          visible = open,
          onDismissRequest = { open = false },
          presentation = FluidGlassModalPresentation.Popover,
          // Un pop-up vero anche a 360 dp, non il foglio dell'adattamento.
          compactAdaptation = FluidCompactAdaptation.Popover,
        ) {
          Counter("popup")
        }
      }
    }
    settle()
    tap("popup", 4)
    tap("pagina")

    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("pagina", 1)
    counts("popup", 4)
  }

  @Test fun `pagina intera - lo stato torna dopo la ricreazione`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Counter("pagina")
        FluidGlassModalPortal(
          visible = open,
          onDismissRequest = { open = false },
          presentation = FluidGlassModalPresentation.FullScreen,
        ) {
          Counter("intera")
        }
      }
    }
    settle()
    tap("intera", 2)
    tap("pagina")

    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("pagina", 1)
    counts("intera", 2)
  }

  @Test fun `avviso - lo stato del contenuto torna dopo la ricreazione`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Counter("pagina")
        FluidAlert(
          item = if (open) "nota" else null,
          onDismissRequest = { open = false },
          title = { "Rinominare la nota?" },
          actions = { listOf(FluidAlertAction("Annulla", onClick = { open = false })) },
        ) {
          Counter("avviso")
        }
      }
    }
    settle()
    tap("avviso", 2)
    tap("pagina")

    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("pagina", 1)
    counts("avviso", 2)
  }

  @Test fun `due modali dichiarati nello stesso punto tengono ognuno il suo stato`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        // Una lista senza `key`: i due portali nascono nello stesso punto del codice.
        repeat(2) { index ->
          FluidGlassModalPortal(
            visible = true,
            onDismissRequest = {},
            presentation = FluidGlassModalPresentation.Popover,
            compactAdaptation = FluidCompactAdaptation.Popover,
          ) {
            Counter("doppio$index")
          }
        }
      }
    }
    settle()
    tap("doppio0", 1)
    tap("doppio1", 3)

    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("doppio0", 1)
    counts("doppio1", 3)
  }

  @Test fun `foglio - rotazione vera con ActivityScenario recreate`() {
    val content: @Composable () -> Unit = {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Counter("pagina")
        FluidGlassSheet(visible = open, onDismissRequest = { open = false }) {
          Field("campo")
          Counter("foglio")
        }
      }
    }
    compose.setContent(content)
    settle()
    compose.onNodeWithTag("campo").performTextInput("Spesa")
    tap("foglio", 2)
    tap("pagina", 1)

    // Il telefono gira: l'attività si rifà da capo, come in un'app senza `configChanges`.
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
    counts("pagina", 1)
    counts("foglio", 2)
    assertEquals("il campo resta scritto", "Spesa", fieldText("campo"))
  }

  // --- I fogli dell'engine: il benvenuto e le pagine dentro un foglio ----------------------------------------------

  private val welcome = listOf(
    FluidWelcomePage("Benvenuto in Note"),
    FluidWelcomePage("Le note su tutti i dispositivi"),
    FluidWelcomePage("Tutto resta sul telefono"),
  )

  private fun step(position: String): Boolean = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(position)),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().isNotEmpty()

  @Test fun `il benvenuto a piu passi resta al passo a cui era`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        FluidWelcomeSheet(visible = open, onFinish = { open = false }, pages = welcome)
      }
    }
    settle()
    compose.onNodeWithText("Continua").performClick()
    settle()
    assertTrue("al passo 2 di 3", step("Passo 2 di 3"))

    restore.emulateSavedInstanceStateRestore()
    settle()
    // Prima: di nuovo al passo 1.
    assertTrue("dopo la ricreazione ancora al passo 2 di 3", step("Passo 2 di 3"))
    assertFalse(step("Passo 1 di 3"))
  }

  @Test fun `le pagine dentro un foglio restano alla pagina aperta`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        FluidGlassSheet(visible = true, onDismissRequest = {}) {
          var pages by rememberSaveable { mutableStateOf(listOf("radice")) }
          FluidSheetPages(
            pages = pages,
            onBack = { pages = pages.dropLast(1) },
            modifier = Modifier.fillMaxWidth().height(320.dp),
          ) { page ->
            Column {
              if (page == "radice") {
                Text("Opzioni", Modifier.testTag("apri-opzioni").clickable { pages = pages + "opzioni" })
              } else {
                Counter("opzioni")
              }
            }
          }
        }
      }
    }
    settle()
    tap("apri-opzioni")
    tap("opzioni", 2)

    restore.emulateSavedInstanceStateRestore()
    settle()
    // Prima: di nuovo alla radice.
    assertTrue("ancora nella pagina «Opzioni»", exists("opzioni"))
    counts("opzioni", 2)
  }

  // --- Lo stato di un modale chiuso si butta ------------------------------------------------------------------------

  @Test fun `un foglio chiuso e riaperto riparte da zero anche dopo una ricreazione`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        Text("apri", Modifier.testTag("apri").clickable { open = true })
        Text("chiudi", Modifier.testTag("chiudi").clickable { open = false })
        FluidGlassSheet(visible = open, onDismissRequest = { open = false }) { Counter("foglio") }
      }
    }
    settle()
    tap("foglio", 2)
    tap("chiudi")
    assertFalse("il foglio è uscito", exists("foglio"))
    tap("apri")
    counts("foglio", 0)

    // Lo stesso con una ricreazione nel mezzo: il foglio torna com'era, e chiuso si dimentica.
    tap("foglio", 3)
    restore.emulateSavedInstanceStateRestore()
    settle()
    counts("foglio", 3)
    tap("chiudi")
    tap("apri")
    counts("foglio", 0)
  }

  @Test fun `un foglio aperto alla ricreazione e chiuso dopo dall'app non riporta lo stato vecchio`() {
    val restore = StateRestorationTester(compose)
    restore.setContent {
      Hosted {
        // L'app non salva l'apertura: dopo la ricreazione il foglio è chiuso.
        var open by remember { mutableStateOf(false) }
        Text("apri", Modifier.testTag("apri").clickable { open = true })
        FluidGlassSheet(visible = open, onDismissRequest = { open = false }) { Counter("foglio") }
      }
    }
    settle()
    tap("apri")
    tap("foglio", 2)

    restore.emulateSavedInstanceStateRestore()
    settle()
    assertFalse("dopo la ricreazione il foglio è chiuso", exists("foglio"))
    tap("apri")
    counts("foglio", 0)
  }

  @Test fun `un foglio tolto dalla composizione butta il suo stato`() {
    var mounted by mutableStateOf(true)
    compose.setContent {
      Hosted {
        if (mounted) FluidGlassSheet(visible = true, onDismissRequest = {}) { Counter("foglio") }
      }
    }
    settle()
    tap("foglio", 2)
    compose.runOnIdle { mounted = false }
    settle()
    assertFalse(exists("foglio"))
    compose.runOnIdle { mounted = true }
    settle()
    counts("foglio", 0)
  }
}
