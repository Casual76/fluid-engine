package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiHttp
import dev.antigravity.fluidengine.ai.provider.*
import dev.antigravity.fluidengine.aiui.settings.*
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R38P8SampleRouterTest {
  @get:Rule val folder = TemporaryFolder()
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val gem = ProviderId.GEMINI
  private val router = ModelTier.ROUTER
  private val pro = "gemini-3.6-pro"
  private val lite = AiDefaults.GEMINI_CLASSIFIER

  // Il callback della scena è privato. Lo esercitiamo senza renderlo un'API della galleria.
  private fun actions(get: () -> AiSettings, set: (AiSettings) -> Unit): FluidAiSettingsActions {
    val method = Class.forName("dev.antigravity.fluidengine.sample.novita.F9p12ScenesKt")
      .declaredMethods.single { it.name == "f9p12Actions" }
    method.isAccessible = true
    return method.invoke(null, get, set) as FluidAiSettingsActions
  }

  private fun advance() {
    repeat(55) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @After fun finish() = FluidGlassDiagnostics.resetForTesting()

  @Test fun italianLite() = reset(FluidLanguage.Italian, true)
  @Test fun italianCustom() = reset(FluidLanguage.Italian, false)
  @Test fun englishLite() = reset(FluidLanguage.English, true)
  @Test fun englishCustom() = reset(FluidLanguage.English, false)

  private fun reset(language: FluidLanguage, hasLite: Boolean) {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    val texts = FluidAiSettingsStrings.of(language)
    val raw = F9p12Data.gemini
    val catalogue = if (hasLite) raw else raw.copy(chat = raw.chat.filterNot { it.id == lite })
    var state by mutableStateOf(F9p12Data.settings(listOf(gem)))
    val callback = actions({ state }, { state = it })
    callback.saveModelStyle(state.modelStyle.copy(chosenAtMillis = 1L))
    callback.setModel(gem, ModelTier.CHAT, pro)
    callback.setModel(gem, router, AiDefaults.GEMINI_CHAT)
    val manual = state
    assertFalse(AiModelStyles.routerIsAutomatic(manual, gem, catalogue))
    assertNull(manual.geminiRouterAutomatic)
    val expected = if (hasLite) lite else pro
    assertEquals(expected, AiModelStyles.automaticRouter(manual, gem, catalogue))
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidLanguage provides language, LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            val current = F9p12Data.state(state).copy(catalogues = mapOf(gem to catalogue))
            LazyColumn(Modifier.fillMaxSize()) {
              fluidAiSettingsSection(current, callback, strings = texts, parts = setOf(FluidAiSettingsPart.Models), glass = false)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance()
    compose.onNodeWithText(texts.chosenByYou.substringBefore('%'), substring = true).assertDoesNotExist()
    compose.onNodeWithText(texts.taskRouter).performSemanticsAction(SemanticsActions.OnClick)
    advance()
    compose.onNodeWithText(texts.automatic).performClick()
    advance()
    assertFalse(state.classifierModels.containsKey(gem))
    assertEquals(manual.copy(classifierModels = manual.classifierModels - gem), state)
    assertTrue(AiModelStyles.routerIsAutomatic(state, gem, catalogue))
    compose.onNodeWithText("${texts.automatic} · ${texts.taskRouterHint}").assertExists()
    val first = state
    compose.runOnIdle { callback.setModel(gem, router, "") }
    assertEquals(first, state)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    runBlocking {
      try {
        val cipher = object : SecretCipher {
          override fun encrypt(plain: String) = plain
          override fun decrypt(blob: String) = blob
        }
        val keys = AiKeyStore.open(File(folder.root, "keys.preferences_pb"), cipher, scope)
        val prefs = AiSettingsStore.open(File(folder.root, "settings.preferences_pb"), scope = scope)
        val models = ModelCatalogStore(folder.root)
        keys.set(gem, "fixture")
        models.save(gem, catalogue)
        val factory = ProviderFactory(AiHttp("fixture"), keys, prefs, "", "", models)
        assertEquals(expected, factory.build(gem, state)!!.model(router))
      } finally {
        scope.coroutineContext.job.cancelAndJoin()
      }
    }
  }

  @Test fun otherChoicesRemainIndependent() {
    var state = F9p12Data.settings()
    val callback = actions({ state }, { state = it })
    callback.saveModelStyle(state.modelStyle.copy(chosenAtMillis = 1L))
    for (provider in listOf(ProviderId.GROQ, ProviderId.OPENROUTER, gem)) {
      for (tier in ModelTier.entries) {
        callback.setModel(provider, tier, "chosen-${provider.id}-$tier")
        assertEquals("chosen-${provider.id}-$tier", state.model(provider, tier))
      }
    }
    val before = state
    callback.setModel(gem, router, "")
    assertEquals(before.copy(classifierModels = before.classifierModels - gem), state)
  }
}
