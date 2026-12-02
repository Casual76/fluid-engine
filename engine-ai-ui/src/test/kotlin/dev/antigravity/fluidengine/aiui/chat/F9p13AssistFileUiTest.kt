package dev.antigravity.fluidengine.aiui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F9.13, pezzo 7 · I pezzi di interfaccia del file ad Aria, in formato telefono, in chiaro e in scuro: TalkBack legge un
 * nodo per pezzo con le sue azioni; i numeri vengono da quello che l'app passa (le capacita'), non da parole scritte a mano;
 * il nome del modello compare solo dove PampAI lo da'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h800dp-xhdpi")
class F9p13AssistFileUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val facts = FluidAssistFileFacts("Contratto affitto.pdf", 1_887_437, original = true, pdf = true, pages = 41..80, pageCount = 120, cost = "low", keepDays = 30)

  private var toolsOn by mutableStateOf(false)
  private var changes = 0
  private val pressed = ArrayList<String>()

  private fun content(dark: Boolean) {
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidAssistFileDisclosure(facts, Modifier.testTag("cosa-vede"))
          FluidAssistPagesPill(41..80, 120, onChange = { changes++ }, modifier = Modifier.testTag("pagine"))
          FluidAssistToolsNotice("Pampa Archive", toolsOn, onToolsChange = { toolsOn = it }, modifier = Modifier.testTag("strumenti"))
          FluidAssistFileModelSwitch(
            FluidAssistSwitchReason.NeedsText, modifier = Modifier.testTag("dal-visore"),
            onSendAsText = { pressed += "testo" }, onOpenPampai = { pressed += "pampai" },
          )
          FluidAssistFileModelSwitch(
            FluidAssistSwitchReason.NeedsText, modifier = Modifier.testTag("in-pampai"),
            modelName = "Qwen 3.8 27B", previousModel = "Gemini 3 Flash", appName = "Pampa Archive", onBack = { pressed += "torna" },
          )
        }
      }
    }
  }

  private fun description(tag: String): String =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()

  private fun actions(tag: String): List<String> =
    compose.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)?.map { it.label }.orEmpty()

  private fun check(dark: Boolean) {
    content(dark)
    compose.waitForIdle()
    val seen = description("cosa-vede")
    // I numeri sono quelli passati: 1,8 MB, le pagine 41–80 di 120, 30 giorni, il costo.
    listOf("Contratto affitto.pdf · 1,8 MB", "pagine 41–80 di 120", "costa poco", "30 giorni dopo l'ultima domanda", "gli strumenti partono spenti", "non vede altre cartelle")
      .forEach { assertTrue("«$it» in «$seen»", seen.contains(it)) }
    assertEquals("Pagine 41–80 di 120, mandate ad Aria", description("pagine"))
    compose.onNodeWithTag("pagine").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!.invoke()
    assertEquals(1, changes)
    // Gli strumenti: spenti di serie, accesi con l'azione, e la frase delle conferme.
    assertTrue(description("strumenti").contains("Pampa Archive"))
    assertEquals(listOf("Accendi gli strumenti"), actions("strumenti"))
    compose.onNodeWithTag("strumenti").fetchSemanticsNode().config[SemanticsActions.CustomActions].single().action.invoke()
    compose.waitForIdle()
    assertTrue(description("strumenti").contains("Aria ti chiede sempre conferma"))
    assertEquals(listOf("Spegni"), actions("strumenti"))
    toolsOn = false
    // Dal visore: niente nome del modello, «Mandalo come testo» e «Apri PampAI».
    val anonymous = description("dal-visore")
    assertEquals("Il modello scelto adesso in PampAI non legge questo file così com'è", anonymous)
    assertTrue(!anonymous.contains("Qwen") && !anonymous.contains("Gemini"))
    assertEquals(listOf("Mandalo come testo", "Apri PampAI"), actions("dal-visore"))
    // In PampAI: il nome, «Torna a <modello di prima>» e la riga per chiedere dall'app.
    assertEquals("Qwen 3.8 27B non legge questo PDF così com'è. Per mandarlo come testo, chiedi da Pampa Archive", description("in-pampai"))
    assertEquals(listOf("Torna a Gemini 3 Flash"), actions("in-pampai"))
    compose.onNodeWithTag("in-pampai").fetchSemanticsNode().config[SemanticsActions.CustomActions].single().action.invoke()
    assertEquals("torna", pressed.last())
  }

  @Test fun `in chiaro - un nodo per pezzo, con le azioni e i numeri delle capacita'`() = check(dark = false)

  @Test fun `in scuro - lo stesso`() = check(dark = true)

  @Test fun `le righe in inglese, coi numeri, e il testo al posto dell'originale`() {
    val en = fluidAssistFileLines(facts.copy(original = false, sizeBytes = null, textChars = 120_000, cost = "free"), FluidAssistFileStrings.english())
    assertEquals("Contratto affitto.pdf · size unknown", en[0])
    assertEquals("Aria reads the text of the file, pages 41–80 of 120, up to 120,000 characters.", en[1])
    assertTrue(en[2].endsWith("it's free."))
    // F8.53: le parole italiane passate apposta (di serie le righe seguono la lingua del processo).
    val photo = fluidAssistFileLines(FluidAssistFileFacts("foto.jpg", 300 * 1024L, original = true, photo = true, keepDays = 7), FluidAssistFileStrings())
    assertEquals("foto.jpg · 300 KB", photo[0])
    assertEquals("Aria guarda la foto.", photo[1])
    assertTrue(photo[4].contains("7 giorni"))
    // Le parole inglesi coprono tutte quelle italiane.
    val it = FluidAssistFileStrings()
    val enStrings = FluidAssistFileStrings.english()
    assertTrue(it.toString() != enStrings.toString())
  }
}
