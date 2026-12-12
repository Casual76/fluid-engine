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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R38P8RouterOriginUiTest {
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
    repeat(55) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Test fun automaticItalian() = reset(FluidLanguage.Italian)
  @Test fun automaticEnglish() = reset(FluidLanguage.English)

  private fun reset(language: FluidLanguage) {
    val id = ProviderId.GEMINI
    val pro = "gemini-2.5-pro"
    val flash = "gemini-2.5-flash"
    val catalogue = ModelCatalogue(listOf(
      ModelInfo(flash, "Flash", ModelKind.CHAT),
      ModelInfo(pro, "Pro", ModelKind.CHAT),
    ), emptyList())
    val texts = FluidAiSettingsStrings.of(language)
    val store = AiSettingsStore(data("router"))
    val first = runBlocking {
      store.setChatModel(id, pro)
      store.setClassifierModel(id, pro)
      store.current()
    }
    var edits = 0
    compose.setContent {
      FluidTheme(EngineSettings()) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidLanguage provides language, LocalFluidGlassModalHostState provides host) {
          var settings by remember { mutableStateOf(first) }
          val state = FluidAiSettingsState(settings, mapOf(id to KeyState(true, 1)), mapOf(id to catalogue))
          val actions = FluidAiSettingsActions({ _, _ -> VerifyResult.Invalid }, {}, {}, setModel = { p, tier, m ->
            assertEquals(id, p)
            assertEquals(ModelTier.ROUTER, tier)
            edits++
            settings = runBlocking { store.setModel(p, tier, m); store.current() }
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
    advance()
    val manual = texts.chosenByYou.substringBefore('%')
    compose.onNodeWithText(manual, substring = true).assertExists()
    compose.onNodeWithText(texts.taskRouter).performClick()
    advance()
    compose.onNode(hasText(texts.automatic) and hasText("Pro")).performClick()
    advance()
    assertEquals(1, edits)
    assertTrue(AiModelStyles.routerIsAutomatic(runBlocking { store.current() }, id, catalogue))
    compose.onNodeWithText(manual, substring = true).assertDoesNotExist()
    compose.onNodeWithText("${texts.automatic} · ${texts.taskRouterHint}").assertExists()
  }
}
