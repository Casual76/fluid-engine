package dev.antigravity.fluidengine.aiui.settings

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** La fabbrica legge il deposito vero per la selezione. Nessuna chiamata al servizio. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R38P8GuideSelectionTest {
  @get:Rule val folder = TemporaryFolder()
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private fun data(name: String) = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }

  @Before fun init() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun finish() {
    scope.cancel()
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance() {
    repeat(75) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Test fun italianFromFreeToPaid() = change(true, false, AiKeyBilling.Free)
  @Test fun italianFromPaidToFree() = change(false, false, AiKeyBilling.Free)
  @Test fun italianUnknown() = change(false, false, AiKeyBilling.Unknown)
  @Test fun englishFromFreeToPaid() = change(true, true, AiKeyBilling.Free)
  @Test fun englishFromPaidToFree() = change(false, true, AiKeyBilling.Free)
  @Test fun englishUnknown() = change(false, true, AiKeyBilling.Unknown)
  @Test fun englishUnknownToPaid() = change(true, true, AiKeyBilling.Unknown)
  @Test fun italianUnknownToPaid() = change(true, false, AiKeyBilling.Unknown)
  @Test @Config(qualifiers = "en-rUS-w412dp-h915dp-port-xhdpi")
  fun explicitItalianInEnglishActivity() = change(false, false, AiKeyBilling.Free)

  private fun change(initial: Boolean, english: Boolean, billing: AiKeyBilling) {
    val g = ProviderId.GROQ
    val m = ProviderId.MISTRAL
    val keys = AiKeyStore(data("keys"), object : SecretCipher {
      override fun encrypt(plain: String) = plain
      override fun decrypt(blob: String) = blob
    })
    val settings = AiSettingsStore(data("settings"))
    val catalogs = ModelCatalogStore(folder.root)
    val factory = ProviderFactory(AiHttp("offline-selection-only"), keys, settings, "", "", catalogs)
    val catalog = mapOf(
      m to ModelCatalogue(emptyList(), listOf(ModelInfo(AiDefaults.MISTRAL_STT, "Voxtral Mini", ModelKind.STT))),
      g to ModelCatalogue(listOf(ModelInfo(AiDefaults.GROQ_CHAT, "Groq Chat", ModelKind.CHAT)),
        listOf(ModelInfo(AiDefaults.GROQ_STT, "Whisper Large", ModelKind.STT))),
    )
    val language = if (english) FluidLanguage.English else FluidLanguage.Italian
    val texts = FluidAiSettingsStrings.of(language)
    val first = runBlocking {
      for ((id, models) in catalog) {
        catalogs.save(id, models)
        keys.set(id, "fixture")
        keys.markVerified(id, 1)
      }
      check(keys.setBilling(g, billing, keys.fingerprint(g)!!))
      settings.setSttOrder(listOf(m, g))
      settings.setModelStyle(AiModelStyleChoice(freeOnly = initial))
      FluidAiSettingsState(settings.current(), keys.currentStates(), catalog)
    }
    var selected: AiModelStyleChoice? = null
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidLanguage provides language, LocalFluidGlassModalHostState provides host) {
          var state by remember { mutableStateOf(first) }
          val actions = FluidAiSettingsActions({ _, _ -> VerifyResult.Invalid }, {}, {}, applyModelStyle = { next ->
            selected = next
            state = state.copy(settings = state.settings.copy(modelStyle = next))
          })
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
              FluidAiModelStyleSection(state, actions, texts, FluidAiSettingsOptions(), false, null)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    fun tap(text: String) {
      val nodes = compose.onAllNodesWithText(text)
      nodes[nodes.fetchSemanticsNodes().lastIndex].performClick()
      advance()
    }
    advance()
    tap(texts.guideAgain)
    tap(texts.freeOnlyTitle)
    tap(texts.guideContinue)
    val expectedProvider = if (initial) m else g
    val label = when {
      initial -> if (english) "Voxtral Mini · Mistral · Paid transcription" else "Voxtral Mini · Mistral · Trascrizione a pagamento"
      billing == AiKeyBilling.Free -> if (english) "Whisper Large · Groq · Free within your key’s limits" else "Whisper Large · Groq · Gratis entro i limiti della chiave"
      else -> if (english) "Whisper Large · Groq · Check billing for this key" else "Whisper Large · Groq · Verifica la fatturazione della chiave"
    }
    // La pagina dietro il foglio usa ancora il filtro opposto, quindi la nuova frase può essere solo nel riepilogo.
    compose.onNodeWithText(label, useUnmergedTree = true).assertExists()
    tap(texts.summaryOk)
    compose.onNodeWithText(label, useUnmergedTree = true).assertExists()
    runBlocking {
      val saved = requireNotNull(selected)
      assertEquals(!initial, saved.freeOnly)
      settings.applyModelStyle(saved, catalog, catalog.keys)
      val actual = factory.ordered(ProviderFactory.Kind.STT).first()
      assertEquals(expectedProvider, actual.provider.id)
      assertEquals(AiDefaults.sttModel(expectedProvider), actual.sttModel)
      val expected = if (initial) AiKeyCost.Paid else if (billing == AiKeyBilling.Free) AiKeyCost.Free else AiKeyCost.Ask
      assertEquals(expected, TranscriptionModels.cost(expectedProvider, actual.billing, actual.sttModel!!, actual.catalogue))
    }
  }
}
