package dev.antigravity.fluidengine.aiui.settings

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.util.Locale
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R38P8VoiceSelectorUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun voiceOnlyFilterCanBeChangedWithoutEnablingChat() {
    val id = ProviderId.MISTRAL
    val texts = FluidAiSettingsStrings()
    val info = ModelInfo("voxtral-small-transcribe-3", "Voxtral Small", ModelKind.STT)
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        var settings by remember { mutableStateOf(AiSettings()) }
        val state = FluidAiSettingsState(settings, mapOf(id to KeyState(true, 1)),
          mapOf(id to ModelCatalogue(emptyList(), listOf(info))))
        val actions = FluidAiSettingsActions({ _, _ -> VerifyResult.Invalid }, {}, {},
          saveModelStyle = { settings = settings.copy(modelStyle = it) })
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          FluidAiModelStyleSection(state, actions, texts, FluidAiSettingsOptions(), false, null)
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
    compose.onNodeWithText(texts.taskChat).assertDoesNotExist()
    compose.onNodeWithText(texts.freeOnlyTitle).performClick()
    compose.onNodeWithText("Voxtral Small · Mistral · Trascrizione a pagamento").assertExists()
    compose.onNodeWithText(texts.taskChat).assertDoesNotExist()
  }

  @Test fun pricesInBothLanguagesForEveryBillingState() {
    fun checkLabel(provider: ProviderId, billing: AiKeyBilling, info: ModelInfo, it: String, en: String) {
      val state = FluidAiSettingsState(keys = mapOf(provider to KeyState(true, 1L, billing)),
        catalogues = mapOf(provider to ModelCatalogue(emptyList(), listOf(info))))
      val resource = state.voiceCost(provider, info.id)
      for ((locale, expected) in listOf(Locale.ITALY to it, Locale.US to en)) {
        val config = Configuration(compose.activity.resources.configuration).apply { setLocale(locale) }
        val label = compose.activity.createConfigurationContext(config).getString(resource)
        assertEquals("$provider/$billing", expected, label)
      }
    }
    val paid = "Trascrizione a pagamento"
    for (provider in listOf(ProviderId.GROQ, ProviderId.GEMINI)) {
      val model = ModelInfo(AiDefaults.sttModel(provider), "audio", ModelKind.STT)
      checkLabel(provider, AiKeyBilling.Free, model, "Gratis entro i limiti della chiave", "Free within your key’s limits")
      checkLabel(provider, AiKeyBilling.Unknown, model, "Verifica la fatturazione della chiave", "Check billing for this key")
      for (billing in listOf(AiKeyBilling.Billing, AiKeyBilling.BillingAssumed)) {
        checkLabel(provider, billing, model, paid, "Paid transcription")
      }
    }
    val missing = ModelInfo("test", "test", ModelKind.STT)
    checkLabel(ProviderId.MISTRAL, AiKeyBilling.Unknown, missing, paid, "Paid transcription")
    checkLabel(ProviderId.OPENROUTER, AiKeyBilling.Unknown, missing, "$paid, prezzo sconosciuto", "Paid transcription, price unknown")
    checkLabel(ProviderId.OPENROUTER, AiKeyBilling.Unknown, missing.copy(pricing = mapOf("audio" to 0.001)), paid, "Paid transcription")
  }
}
