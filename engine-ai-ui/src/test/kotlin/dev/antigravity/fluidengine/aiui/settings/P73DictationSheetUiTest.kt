package dev.antigravity.fluidengine.aiui.settings

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ModelCatalog
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlinx.serialization.json.Json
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
 * R38 · P-73 · Il foglio «Per la dettatura» con OpenRouter, sul difetto visto sull'S25 (il catalogo di OpenRouter senza
 * modelli di trascrizione) e sul catalogo nuovo (le fixture ridotte degli elenchi pubblici del 12/12/2026, offline):
 * - **senza modelli** il foglio dice perche' e cosa fare, con «Aggiorna il catalogo», in italiano e in inglese; con «Solo
 *   modelli gratuiti» acceso e soli modelli a pagamento dice di spegnerlo;
 * - **il servizio** si sceglie nel foglio fra quelli verificati che trascrivono, e la scelta va in `sttOrder`; uno che col
 *   filtro di adesso non diventerebbe quello in uso e' spento, col perche' (dopo il riesame, D3);
 * - **col catalogo nuovo** «Consigliati per te» ha i modelli, e con «Solo gratuiti» il gratuito di Fish Audio.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class P73DictationSheetUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frames(n: Int) = repeat(n) {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun fixture(name: String) = javaClass.getResourceAsStream("/r38-p73/$name")!!.use { it.readBytes().toString(Charsets.UTF_8) }

  /** Il catalogo di OpenRouter letto dalle fixture, come lo legge `OpenRouterProvider` (generale e capacità della voce). */
  private fun openRouterFromFixtures(): ModelCatalogue {
    val general = Json.parseToJsonElement(fixture("models-text-transcription.json"))
    val audio = Json.parseToJsonElement(fixture("audio-transcriptions-models.json"))
    return ModelCatalog.openRouter(general).copy(stt = ModelCatalog.openRouterTranscriptions(audio, general))
  }

  private val chatOnly = ModelCatalogue(
    chat = listOf(ModelInfo("nvidia/nemotron-3.5-lightning:free", "Nemotron 3.5 Lightning", ModelKind.CHAT, supportsTools = true, free = true)),
    stt = emptyList(),
  )
  private val groq = ModelCatalogue(
    chat = listOf(ModelInfo("openai/gpt-oss-120b", "GPT OSS 120B", ModelKind.CHAT, supportsTools = true, free = true)),
    stt = listOf(ModelInfo("whisper-large-v3-turbo", "Whisper Large v3 Turbo", ModelKind.STT)),
  )

  private var sttOrder: List<ProviderId> = emptyList()
  private val refreshed = mutableListOf<ProviderId>()

  private fun mount(
    catalogues: Map<ProviderId, ModelCatalogue>,
    language: FluidLanguage = FluidLanguage.Italian,
    freeOnly: Boolean = false,
  ) {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        var settings by remember {
          mutableStateOf(
            AiSettings(
              enabled = true, consentAcceptedAtMillis = 1L,
              chatOrder = listOf(ProviderId.OPENROUTER, ProviderId.GROQ), sttOrder = listOf(ProviderId.OPENROUTER, ProviderId.GROQ),
              modelStyle = AiModelStyleChoice(freeOnly = freeOnly),
            ),
          )
        }
        val state = FluidAiSettingsState(
          settings = settings,
          keys = catalogues.keys.associateWith { KeyState(present = true, verifiedAtMillis = 1L) },
          catalogues = catalogues,
        )
        val actions = FluidAiSettingsActions(
          saveAndVerify = { _, _ -> VerifyResult.Invalid }, removeKey = {}, setEnabled = {},
          setSttOrder = { sttOrder = it; settings = settings.copy(sttOrder = it) },
          refreshCatalogue = { refreshed += it },
        )
        CompositionLocalProvider(LocalFluidLanguage provides language, LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
              FluidAiModelStyleSection(state, actions, FluidAiSettingsStrings.of(language), FluidAiSettingsOptions(), glass = false, tasks = null)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    frames(10)
  }

  private fun capture(name: String) {
    val dir = System.getenv("P73_CAPTURE_DIR")?.takeIf { it.isNotBlank() } ?: return
    val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    var code = -1
    compose.runOnUiThread {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, root.width, root.height), bmp, { code = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, code)
    File(dir, "$name.png").apply { parentFile?.mkdirs() }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun openDictation(language: FluidLanguage = FluidLanguage.Italian) {
    compose.onNodeWithText(FluidAiSettingsStrings.of(language).taskStt).performClick()
    frames(40)
  }

  @Test fun senzaModelliIlFoglioDiceCosaFare() {
    mount(mapOf(ProviderId.OPENROUTER to chatOnly))
    openDictation()
    capture("vuoto_it")
    assertTrue(compose.onAllNodesWithText("Nessun modello di trascrizione disponibile").fetchSemanticsNodes().size >= 2) // la riga del compito e il foglio
    compose.onNodeWithText("OpenRouter non ha ancora dato modelli per la dettatura. Aggiorna il catalogo, o aggiungi la chiave di un servizio che trascrive.").assertExists()
    // La riga del foglio, non quella di «Avanzate» nella pagina dietro: porta il nome del servizio.
    compose.onNode(hasText("Aggiorna il catalogo") and hasText("OpenRouter")).performClick()
    frames(2)
    assertEquals(listOf(ProviderId.OPENROUTER), refreshed)
  }

  @Test fun senzaModelliInInglese() {
    mount(mapOf(ProviderId.OPENROUTER to chatOnly), language = FluidLanguage.English)
    openDictation(FluidLanguage.English)
    capture("vuoto_en")
    assertTrue(compose.onAllNodesWithText("No transcription model available").fetchSemanticsNodes().size >= 2)
    compose.onNodeWithText("OpenRouter hasn’t listed any dictation models yet. Refresh the catalogue, or add the key of a service that transcribes.").assertExists()
    compose.onNode(hasText("Refresh the catalogue") and hasText("OpenRouter")).assertExists()
  }

  @Test fun ilServizioSiScegliNelFoglioESiSalvaInSttOrder() {
    mount(mapOf(ProviderId.OPENROUTER to openRouterFromFixtures(), ProviderId.GROQ to groq))
    openDictation()
    capture("servizi_it")
    compose.onNodeWithText("Servizio della dettatura", ignoreCase = true).assertExists()
    compose.onNodeWithText("Groq").performClick()
    frames(10)
    assertEquals(listOf(ProviderId.GROQ, ProviderId.OPENROUTER), sttOrder)
  }

  @Test fun colCatalogoNuovoIConsigliatiHannoIModelli() {
    mount(mapOf(ProviderId.OPENROUTER to openRouterFromFixtures()))
    openDictation()
    capture("consigliati_it")
    compose.onNodeWithText(FluidAiSettingsStrings().recommendedForYou, ignoreCase = true).assertExists()
    compose.onNodeWithText(FluidAiSettingsStrings().allModels).assertExists()
  }

  @Test fun soloGratuitiTrovaFishAudio() {
    mount(mapOf(ProviderId.OPENROUTER to openRouterFromFixtures()), freeOnly = true)
    openDictation()
    capture("solo_gratuiti_it")
    // Il titolo esatto della riga consigliata (la riga «Dettatura» della pagina lo ha dentro una frase piu' lunga).
    assertEquals("Transcribe 2 Pro", FluidModelWords.humanize("Fish Audio: Transcribe 2 Pro (free)"))
    compose.onNode(hasText("Transcribe 2 Pro") and hasText("Gratis entro i limiti della chiave")).assertExists()
  }

  /**
   * Dopo il riesame (D3) · Con «Solo modelli gratuiti» acceso (di serie) Groq, con la fatturazione non dichiarata, non ha un
   * modello gratuito certo e non diventerebbe il servizio in uso: la riga resta, spenta e col perche', letta da TalkBack in un
   * nodo solo; toccarla non scrive `sttOrder`. Prima il tocco cambiava `sttOrder` e la spunta restava su OpenRouter.
   */
  @Test fun conSoloGratuitiUnServizioCheNonVinceESpentoEIlToccoNonCambiaNiente() {
    mount(mapOf(ProviderId.OPENROUTER to openRouterFromFixtures(), ProviderId.GROQ to groq), freeOnly = true)
    openDictation()
    capture("servizi_solo_gratuiti_it")
    val groqRow = hasText("Groq") and hasText("Nessun modello gratuito certo: verifica la fatturazione della chiave")
    compose.onNode(groqRow).assertExists().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
    compose.onNode(groqRow).performTouchInput { click() }
    frames(10)
    assertEquals("la riga spenta non scrive sttOrder", emptyList<ProviderId>(), sttOrder)
    // Il servizio in uso resta sceglibile, con la spunta.
    compose.onNode(hasText("OpenRouter") and hasText("Transcribe 2 Pro")).assertExists()
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Disabled))
  }

  @Test fun ilPercheDellaRigaSpentaInInglese() {
    mount(mapOf(ProviderId.OPENROUTER to openRouterFromFixtures(), ProviderId.GROQ to groq), language = FluidLanguage.English, freeOnly = true)
    openDictation(FluidLanguage.English)
    compose.onNode(hasText("Groq") and hasText("No model that is surely free: check this key’s billing"))
      .assertExists().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
  }

  @Test fun soloGratuitiSenzaGratuitiDiceDiSpegnerlo() {
    val paidOnly = openRouterFromFixtures().let { c -> c.copy(stt = c.stt.filter { !it.free }) }
    mount(mapOf(ProviderId.OPENROUTER to paidOnly), freeOnly = true)
    openDictation()
    compose.onNodeWithText("OpenRouter non ha modelli gratuiti per la dettatura. Spegni «Solo modelli gratuiti», o scegli un altro servizio.").assertExists()
  }
}
