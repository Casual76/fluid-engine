package dev.antigravity.fluidengine.sample.r5

import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.account.ui.FluidQuickReply
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.memory.AiMemory
import dev.antigravity.fluidengine.ai.memory.AiMemorySource
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.MicLevel
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryActions
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPage
import dev.antigravity.fluidengine.aiui.memory.FluidMemoryPageTags
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantActions
import dev.antigravity.fluidengine.aiui.overlay.FluidAssistantDock
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsActions
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsPart
import dev.antigravity.fluidengine.aiui.settings.FluidAiSettingsState
import dev.antigravity.fluidengine.aiui.settings.fluidAiSettingsSection
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackFile
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.FluidFeedbackTags
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.sharein.FluidShareInDestination
import dev.antigravity.fluidengine.sharein.FluidShareInFiles
import dev.antigravity.fluidengine.sharein.FluidShareInPolicy
import dev.antigravity.fluidengine.sharein.FluidShareInSheet
import dev.antigravity.fluidengine.sharein.FluidShareInTags
import dev.antigravity.fluidengine.sharein.rememberFluidShareInState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabPage
import dev.antigravity.fluidengine.ui.fluid.lab.FluidLabTags
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * R5 · C2 · Lo stato che sopravvive alla ricreazione, con la ricreazione vera dell'attività (`ActivityScenario.recreate()`,
 * come F8.29b): l'attività si rifà col suo stato salvato, come per una rotazione in un'app senza `configChanges`, il tema,
 * la lingua o «Non conservare attività».
 *
 * I rilievi della review R5: «Rispondi» (Muse 3), la correzione di un ricordo di Aria (Muse 3, Opus W3 4), la bozza di
 * «Segnala un problema» (Muse 3, Opus W2 4), la ricerca nel catalogo dei modelli (Opus W3 4), «Salvo…» nel foglio degli
 * arrivi (Sol W4 3); e quello trovato cercando lo stesso errore un file più in là: la domanda scritta nel dock di Aria
 * (la sua barra di testo la salvava già).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R5c2RecreateTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    runCatching { FluidFeedbackFile.workDir(compose.activity).deleteRecursively() }
  }

  @Composable
  private fun Hosted(content: @Composable () -> Unit) {
    FluidTheme(settings = remember { EngineSettings() }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidMotionPolicy provides FluidMotionPolicy.Default,
      ) {
        Box(Modifier.fillMaxSize()) {
          content()
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun recreate(content: @Composable () -> Unit) {
    compose.activityRule.scenario.recreate()
    compose.setContent(content)
    settle()
  }

  /** Il campo da scrivere: quello col [tag] (o dentro di lui), o l'unico della scena. */
  private fun field(tag: String?): SemanticsMatcher =
    if (tag == null) hasSetTextAction() else hasSetTextAction() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))

  private fun fieldText(tag: String? = null): String? = compose.onAllNodes(field(tag)).fetchSemanticsNodes()
    .firstOrNull()?.config?.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text

  private fun waitField(tag: String? = null): Boolean =
    runCatching { compose.waitUntil(5_000) { compose.onAllNodes(field(tag)).fetchSemanticsNodes().isNotEmpty() } }.isSuccess

  private fun write(text: String, tag: String? = null) {
    assertTrue("il campo non c'è", waitField(tag))
    val node = compose.onAllNodes(field(tag))[0]
    node.performTextClearance()
    node.performTextInput(text)
    settle()
  }

  private fun clickText(text: String) {
    val matcher = hasText(text, substring = true) and hasClickAction()
    compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    compose.onAllNodes(matcher)[0].performSemanticsAction(SemanticsActions.OnClick)
    settle()
  }

  // --- Muse 3 · «Rispondi» ------------------------------------------------------------------------------------------

  @Test fun `Rispondi - il testo della risposta resta dopo la ricreazione`() {
    val content: @Composable () -> Unit = {
      Hosted {
        var open by rememberSaveable { mutableStateOf(true) }
        FluidQuickReply(visible = open, to = "Marco", quoted = "La foto della gita", onSend = { open = false }, onDismissRequest = { open = false })
      }
    }
    compose.setContent(content)
    settle()
    write("Bellissima, grazie!")

    recreate(content)

    assertTrue("dopo la ricreazione «Rispondi» non c'è più", waitField())
    assertEquals("il testo scritto resta", "Bellissima, grazie!", fieldText())
  }

  // --- Muse 3, Opus W3 4 · «Cosa ricordo di te» ----------------------------------------------------------------------

  private val memories = listOf(AiMemory(id = "classe", text = "Va in 4F", source = AiMemorySource.Manual, createdAtMillis = 1_000L))

  private val memoryActions = FluidMemoryActions(
    add = {}, correct = { _, _ -> }, setPinned = { _, _ -> }, forget = {}, forgetAll = {}, forgetFromApp = {}, setAppBlocked = { _, _ -> },
  )

  @Test fun `Memoria - la correzione di un ricordo resta aperta col testo scritto`() {
    val content: @Composable () -> Unit = {
      Hosted { FluidMemoryPage(memories, memoryActions, onBack = null, nowMillis = 2_000L, zone = ZoneOffset.UTC) }
    }
    compose.setContent(content)
    settle()
    compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(FluidMemoryPageTags.row("classe"))).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag(FluidMemoryPageTags.row("classe")).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    write("Va in 5F")

    recreate(content)

    assertTrue("dopo la ricreazione la correzione non c'è più", waitField())
    assertEquals("il testo scritto resta", "Va in 5F", fieldText())
  }

  @Test fun `Memoria - la conferma di Dimentica tutto resta aperta`() {
    val content: @Composable () -> Unit = {
      Hosted { FluidMemoryPage(memories, memoryActions, onBack = null, nowMillis = 2_000L, zone = ZoneOffset.UTC) }
    }
    compose.setContent(content)
    settle()
    compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(FluidMemoryPageTags.ForgetAll)).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag(FluidMemoryPageTags.ForgetAll).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    val title = "Dimenticare"
    compose.waitUntil(5_000) { compose.onAllNodes(hasText(title, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    recreate(content)

    val back = runCatching {
      compose.waitUntil(5_000) { compose.onAllNodes(hasText(title, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }.isSuccess
    assertTrue("dopo la ricreazione la conferma di «Dimentica tutto» non c'è più", back)
  }

  // --- Muse 3, Opus W2 4 · «Segnala un problema» ---------------------------------------------------------------------

  @Test fun `Segnala un problema - la frase resta col foglio aperto e la bozza resta a foglio chiuso`() {
    lateinit var state: FluidFeedbackState
    val content: @Composable () -> Unit = {
      Hosted {
        state = rememberFluidFeedbackState(FluidFeedbackConfig("Fluid Glass"), diagnostics = null)
        FluidFeedbackHost(state) { Text("Pagina") }
      }
    }
    compose.setContent(content)
    settle()
    compose.runOnUiThread { state.open() }
    settle()
    write("Il tasto Salva non risponde", FluidFeedbackTags.Description)
    compose.runOnUiThread { state.update { it.copy(includeLog = false, credit = "Alessio") } }
    settle()

    recreate(content)

    assertTrue("dopo la ricreazione il foglio non c'è più", waitField(FluidFeedbackTags.Description))
    assertEquals("la frase scritta resta", "Il tasto Salva non risponde", fieldText(FluidFeedbackTags.Description))
    assertFalse("gli interruttori restano come li ha lasciati il dito", state.draft.includeLog)
    assertEquals("Alessio", state.draft.credit)

    // Chiuso senza mandare: la bozza resta per la prossima volta, anche dopo un'altra ricreazione.
    compose.runOnUiThread { state.close() }
    settle()
    recreate(content)
    assertFalse("il foglio chiuso resta chiuso", state.isOpen)
    compose.runOnUiThread { state.open() }
    settle()
    assertTrue(waitField(FluidFeedbackTags.Description))
    assertEquals("la bozza resta per la prossima volta", "Il tasto Salva non risponde", fieldText(FluidFeedbackTags.Description))
  }

  @Test fun `Segnala un problema - lo screenshot della bozza non si cancella come se fosse di un processo morto`() {
    lateinit var state: FluidFeedbackState
    val content: @Composable () -> Unit = {
      Hosted {
        state = rememberFluidFeedbackState(FluidFeedbackConfig("Fluid Glass"), diagnostics = null)
        FluidFeedbackHost(state) { Text("Pagina") }
      }
    }
    compose.setContent(content)
    settle()
    // Lo screenshot segnato di una bozza scritta prima che Android chiudesse il processo: è più vecchio di questo
    // processo, come i file di lavoro rimasti orfani, ma la bozza ripristinata lo usa.
    val shot = File(FluidFeedbackFile.workDir(compose.activity), "screenshot-1000.png").apply {
      writeBytes(byteArrayOf(1, 2, 3))
      setLastModified(1_000_000L)
    }
    compose.runOnUiThread { state.update { it.copy(description = "Si vede male", screenshot = shot) } }
    settle()

    recreate(content)

    compose.runOnUiThread { state.open() }
    settle()
    compose.waitUntil(5_000) { state.info != null }
    settle()
    assertEquals("la bozza torna con lo screenshot", shot.path, state.draft.screenshot?.path)
    assertTrue("lo screenshot della bozza è stato cancellato all'apertura", shot.exists())
  }

  // --- Opus W3 4 · il catalogo dei modelli ---------------------------------------------------------------------------

  @Test fun `Catalogo dei modelli - il foglio resta aperto con la ricerca scritta`() {
    val catalogue = ModelCatalogue(
      chat = List(12) { i -> ModelInfo(id = "fornitore/modello-$i", displayName = "Modello $i", kind = ModelKind.CHAT) },
      stt = emptyList(),
    )
    val settingsState = FluidAiSettingsState(
      keys = mapOf(ProviderId.OPENROUTER to KeyState(present = true, verifiedAtMillis = 1L)),
      catalogues = mapOf(ProviderId.OPENROUTER to catalogue),
    )
    val settingsActions = FluidAiSettingsActions(
      saveAndVerify = { _, _ -> VerifyResult.Invalid },
      removeKey = {},
      setEnabled = {},
    )
    val content: @Composable () -> Unit = {
      Hosted {
        LazyColumn(Modifier.fillMaxSize()) {
          fluidAiSettingsSection(settingsState, settingsActions, parts = setOf(FluidAiSettingsPart.Models))
        }
      }
    }
    compose.setContent(content)
    settle()
    // F9.12: il catalogo si apre da «Conversare», poi «Tutti i modelli» (prima della 4.0: la riga «OpenRouter · Chat»).
    clickText("Conversare")
    clickText("Tutti i modelli")
    write("modello-7")

    recreate(content)

    assertTrue("dopo la ricreazione il catalogo non c'è più", waitField())
    assertEquals("la ricerca scritta resta", "modello-7", fieldText())
  }

  // --- Sol W4 3 · «Salvo…» nel foglio degli arrivi -------------------------------------------------------------------

  @Test fun `Arrivi - una ricreazione durante Salvo non interrompe il salvataggio e il foglio finisce da solo`() {
    val gate = CompletableDeferred<Unit>()
    var saves = 0
    var finished = 0
    var cancelled = false
    var closed = 0
    val destinations = listOf(FluidShareInDestination("note", "Note"), FluidShareInDestination("scuola", "Scuola"))
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Portare il libro di storia")
    val content: @Composable () -> Unit = {
      FluidTheme(settings = remember { EngineSettings() }) {
        val state = rememberFluidShareInState(intent, FluidShareInPolicy())
        FluidShareInSheet(
          state,
          destinations,
          onSave = { _, _ ->
            saves++
            try {
              gate.await()
              finished++
            } catch (c: CancellationException) {
              cancelled = true
              throw c
            }
          },
          onClose = { closed++ },
          title = "Fluid Glass",
        )
      }
    }
    compose.setContent(content)
    compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag(FluidShareInTags.Save).assertIsEnabled() }.isSuccess }
    compose.onNodeWithTag(FluidShareInTags.Save).performTouchInput { click() }
    settle()
    assertEquals(1, saves)
    val sessions = FluidShareInFiles.root(compose.activity).listFiles().orEmpty().count { it.isDirectory }

    recreate(content)

    assertFalse("la ricreazione ha cancellato il salvataggio a metà", cancelled)
    val saving = runCatching {
      compose.waitUntil(5_000) { compose.onAllNodes(hasText("Salvo…"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }.isSuccess
    assertTrue("dopo la ricreazione il foglio non dice più «Salvo…»", saving)
    assertEquals("nessuna cartella nuova per lo stesso arrivo", sessions, FluidShareInFiles.root(compose.activity).listFiles().orEmpty().count { it.isDirectory })
    gate.complete(Unit)
    // R5 (C2): il salvataggio finisce nella sessione dell'arrivo (`Dispatchers.Main` del ViewModel), fuori dall'orologio
    // di Compose: sotto Robolectric il looper principale e le notifiche dello snapshot si fanno girare a mano, come in
    // `R4AttachmentStripTest`.
    compose.waitUntil(5_000) {
      shadowOf(Looper.getMainLooper()).idle()
      Snapshot.sendApplyNotifications()
      closed == 1
    }
    assertEquals("un salvataggio solo", 1, saves)
    assertEquals("il salvataggio arriva in fondo", 1, finished)
  }

  // --- Lo stesso errore un file più in là · il dock di Aria ----------------------------------------------------------

  @Test fun `Dock di Aria - la domanda scritta resta dopo la ricreazione`() {
    val content: @Composable () -> Unit = {
      Hosted {
        FluidAssistantDock(
          state = AssistantState.Idle,
          micLevel = MicLevel(),
          pending = null,
          backdrop = rememberGlassBackdrop(),
          actions = FluidAssistantActions(onAskText = {}, onAskVoice = {}),
        )
      }
    }
    compose.setContent(content)
    settle()
    write("Che tempo fa domani a Firenze?")

    recreate(content)

    assertTrue(waitField())
    assertEquals("la domanda scritta resta", "Che tempo fa domani a Firenze?", fieldText())
  }

  // --- Trovato da C3 · il Laboratorio --------------------------------------------------------------------------------

  @Test fun `Laboratorio - la conferma di Ripristina tutto resta aperta`() {
    val lab = FluidLab(listOf(FluidExperiment("anteprime-grandi", "Anteprime grandi", "Le card più alte.")), FluidLabStore.inMemory())
    val content: @Composable () -> Unit = { Hosted { FluidLabPage(lab, onBack = {}) } }
    compose.setContent(content)
    settle()
    compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(FluidLabTags.Reset)).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag(FluidLabTags.Reset).performSemanticsAction(SemanticsActions.OnClick)
    settle()
    val title = "Ripristinare tutte le funzioni"
    compose.waitUntil(5_000) { compose.onAllNodes(hasText(title, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

    recreate(content)

    val back = runCatching {
      compose.waitUntil(5_000) { compose.onAllNodes(hasText(title, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }.isSuccess
    assertTrue("dopo la ricreazione la conferma di «Ripristina tutto» non c'è più", back)
  }
}
