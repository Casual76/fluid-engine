package dev.antigravity.fluidengine.aiui.settings

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiModelStyle
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
import dev.antigravity.fluidengine.ai.provider.ModelTier
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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

/**
 * R6 · C2b (scelte di Alessio del 30/11 sulla review R6, W2 Opus 3 e 4) · Lo stile di Aria nelle impostazioni:
 *
 * 1. **righe con la spunta** come nella scelta guidata (icona, nome, frase), al posto del segmentato a quattro voci;
 *    «Su misura» è una quarta riga che compare solo quando i modelli sono scelti a mano;
 * 2. **in «Su misura» i due interruttori tengono i modelli scelti a mano** e cambiano solo quello che non rispetta più la
 *    scelta (uno a pagamento con «Solo modelli gratuiti», uno che non vede le foto con «Mando spesso foto e documenti»), e
 *    lo dicono con una frase breve. Prima un interruttore riapplicava lo stile e la scelta a mano si perdeva in silenzio.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R6c2bStyleRowsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var root: View? = null
  private val strings = FluidAiSettingsStrings()

  /** L'inizio della frase breve di «Su misura» (scritto qui: sulla base la parola non c'era, e la prova deve compilare). */
  private val kept = "Tengo i modelli che hai scelto"

  /** Una frase di «Su misura» che nomina [task]. */
  private fun saidAbout(task: String?): Boolean =
    compose.onAllNodesWithText(kept, substring = true).fetchSemanticsNodes().any { n -> task == null || texts(n).any { task in it } }

  /** Le impostazioni di adesso, come le scrivono le azioni della sezione. */
  private var current: AiSettings = AiSettings()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun chat(id: String, name: String = id, ctx: Int = 131_072, reasons: Boolean = true, sees: Boolean = false, free: Boolean = false, price: Double? = null) =
    ModelInfo(id, name, ModelKind.CHAT, contextWindow = ctx, supportsReasoning = reasons, supportsVision = sees, free = free, pricePromptPerM = price, priceCompletionPerM = price)

  private val groq = ModelCatalogue(
    chat = listOf(chat("qwen/qwen3.8-27b"), chat("openai/gpt-oss-120b"), chat("openai/gpt-oss-20b")),
    stt = listOf(ModelInfo("whisper-large-v3", "whisper-large-v3", ModelKind.STT)),
  )

  private val openRouter = ModelCatalogue(
    chat = listOf(
      chat(AiDefaults.OPENROUTER_FREE_ROUTER, "Free Models Router", 200_000, reasons = false, sees = true, free = true),
      chat("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", "NVIDIA: Nemotron 3 Ultra (free)", 1_000_000, free = true),
      chat("nvidia/nemotron-3.5-super-vl:free", "NVIDIA: Nemotron 3.5 Super VL (free)", 1_000_000, sees = true, free = true),
      chat("google/gemma-4-26b-a4b-it:free", "Google: Gemma 4 26B A4B (free)", 262_144, reasons = false, sees = true, free = true),
      chat("minimax/minimax-m3", "MiniMax: MiniMax M3", 1_000_000, price = 0.30),
    ),
    stt = listOf(ModelInfo("openai/whisper-large-v3", "OpenAI: Whisper Large v3", ModelKind.STT)),
  )

  private fun catalogue(provider: ProviderId) = if (provider == ProviderId.GROQ) groq else openRouter

  /** Lo stile applicato come `AiSettingsStore.applyModelStyle`, in memoria. */
  private fun styled(provider: ProviderId, base: AiSettings, choice: AiModelStyleChoice): AiSettings {
    val plan = AiModelStyles.plan(provider, catalogue(provider), choice)
    val chat = plan.chat ?: return base.copy(modelStyle = choice)
    return base.copy(
      chatModels = base.chatModels + (provider to chat),
      deepModels = base.deepModels + (provider to (plan.deep ?: chat)),
      classifierModels = plan.router?.let { base.classifierModels + (provider to it) } ?: base.classifierModels,
      thinking = AiModelStyles.thinking(choice.style),
      modelStyle = choice,
    )
  }

  private fun withModel(settings: AiSettings, provider: ProviderId, tier: ModelTier, id: String): AiSettings = when (tier) {
    ModelTier.CHAT -> settings.copy(chatModels = settings.chatModels + (provider to id))
    ModelTier.DEEP -> settings.copy(deepModels = settings.deepModels + (provider to id))
    ModelTier.ROUTER -> settings.copy(classifierModels = settings.classifierModels + (provider to id))
  }

  private fun mount(provider: ProviderId, initial: AiSettings) {
    current = initial
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        var settings by remember { mutableStateOf(initial) }
        fun set(next: AiSettings) { settings = next; current = next }
        val state = FluidAiSettingsState(
          settings = settings,
          keys = mapOf(provider to KeyState(present = true, verifiedAtMillis = 1L)),
          catalogues = mapOf(provider to catalogue(provider)),
        )
        val actions = FluidAiSettingsActions(
          saveAndVerify = { _, _ -> VerifyResult.Invalid },
          removeKey = {},
          setEnabled = {},
          setModel = { p, tier, id -> set(withModel(settings, p, tier, id)) },
          applyModelStyle = { set(styled(provider, settings, it)) },
          saveModelStyle = { set(settings.copy(modelStyle = it)) },
        )
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
              FluidAiModelStyleSection(state, actions, strings, FluidAiSettingsOptions(), glass = false, tasks = null)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(600)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** I nodi (uniti) che hanno [text] fra i loro testi. */
  private fun nodes(text: String): List<SemanticsNode> = compose.onAllNodesWithText(text).fetchSemanticsNodes()

  private fun texts(node: SemanticsNode): List<String> = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

  /** La riga dello stile [title]: un nodo solo col nome **e** la sua frase, come nella scelta guidata. */
  private fun row(title: String, detail: String): SemanticsNode {
    val rows = nodes(title).filter { detail in texts(it) }
    assertTrue("«$title» non e' una riga col nome e la frase «$detail»: ${nodes(title).map { texts(it) }}", rows.size == 1)
    return rows.single()
  }

  private fun selected(node: SemanticsNode): Boolean = node.config.getOrNull(SemanticsProperties.Selected) == true

  /**
   * Porta [text] in vista scorrendo chi lo contiene di quanto serve, con l'orologio che gira: `performScrollTo` lo lascia
   * a filo del bordo (tagliato di qualche pixel), e su una lista pigra a orologio fermo non torna.
   */
  private fun bringIntoView(text: String) {
    repeat(3) {
      val node = compose.onAllNodesWithText(text).fetchSemanticsNodes().last()
      val height = compose.activity.window.decorView.height
      val top = node.positionInWindow.y
      val bottom = top + node.size.height
      val delta = when {
        bottom > height - 96 - 24f -> bottom - (height - 96 - 24f)
        top < 48 + 24f -> top - (48 + 24f)
        else -> return
      }
      var scroller = node.parent
      while (scroller != null && SemanticsActions.ScrollBy !in scroller.config) scroller = scroller.parent
      val id = scroller?.id ?: return
      compose.onNode(SemanticsMatcher("chi scorre $id") { it.id == id }).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
      advance(500)
    }
  }

  private fun toggle(title: String) {
    val list = compose.onAllNodesWithText(title)
    bringIntoView(title)
    list[list.fetchSemanticsNodes().size - 1].performClick()
    advance(400)
  }

  private val groqBalanced: AiSettings get() = styled(ProviderId.GROQ, AiSettings(enabled = true, consentAcceptedAtMillis = 1L, chatOrder = listOf(ProviderId.GROQ)), AiModelStyleChoice())

  @Test fun `lo stile sono tre righe con la spunta, ognuna con la sua frase, e Su misura non c'e'`() {
    mount(ProviderId.GROQ, groqBalanced)
    val fast = row(strings.styleFast, strings.styleFastDetail)
    val balanced = row(strings.styleBalanced, strings.styleBalancedDetail)
    val accurate = row(strings.styleAccurate, strings.styleAccurateDetail)
    assertTrue("Equilibrata scelta", selected(balanced))
    assertTrue("le altre no", !selected(fast) && !selected(accurate))
    assertTrue("«Su misura» solo quando serve", nodes(strings.styleCustom).isEmpty())
  }

  @Test fun `coi modelli scelti a mano Su misura e' una quarta riga, scelta`() {
    // Conversare scelto a mano: GPT-OSS 120B con Qwen per le domande difficili non e' nessuno dei tre stili.
    mount(ProviderId.GROQ, withModel(groqBalanced, ProviderId.GROQ, ModelTier.CHAT, "openai/gpt-oss-120b"))
    val custom = row(strings.styleCustom, strings.styleCustomDetail)
    assertTrue("«Su misura» scelta", selected(custom))
    assertTrue(!selected(row(strings.styleBalanced, strings.styleBalancedDetail)))
  }

  @Test fun `in Su misura Solo modelli gratuiti tiene i modelli scelti a mano e lo dice`() {
    mount(ProviderId.GROQ, withModel(groqBalanced, ProviderId.GROQ, ModelTier.CHAT, "openai/gpt-oss-120b"))
    toggle(strings.freeOnlyTitle)
    // Prima l'interruttore riapplicava Equilibrata: la chat tornava a Qwen.
    assertEquals("la chat scelta a mano resta", "openai/gpt-oss-120b", current.chatModel(ProviderId.GROQ))
    assertEquals("qwen/qwen3.8-27b", current.deepModel(ProviderId.GROQ))
    assertEquals("la scelta si salva", false, current.modelStyle.freeOnly)
    assertTrue("resta «Su misura»", selected(row(strings.styleCustom, strings.styleCustomDetail)))
    assertTrue("la frase breve", saidAbout(null))
  }

  @Test fun `in Su misura Mando spesso foto cambia solo il modello che non vede le foto e lo dice`() {
    val base = AiSettings(enabled = true, consentAcceptedAtMillis = 1L, chatOrder = listOf(ProviderId.OPENROUTER))
    // A mano: Lightning per conversare, Nemotron Ultra per le domande difficili. Nessuno dei due vede le foto.
    val custom = withModel(withModel(styled(ProviderId.OPENROUTER, base, AiModelStyleChoice()), ProviderId.OPENROUTER, ModelTier.CHAT, "nvidia/nemotron-3.5-lightning:free"),
      ProviderId.OPENROUTER, ModelTier.DEEP, "nvidia/nemotron-3-ultra-550b-a55b:free")
    mount(ProviderId.OPENROUTER, custom)
    toggle(strings.mediaTitle)
    assertEquals("la chat scelta a mano resta", "nvidia/nemotron-3.5-lightning:free", current.chatModel(ProviderId.OPENROUTER))
    val deep = current.deepModel(ProviderId.OPENROUTER)
    assertTrue("le domande difficili ora vedono le foto: $deep", openRouter.chat.first { it.id == deep }.supportsVision)
    assertTrue(current.modelStyle.mediaOften)
    assertTrue("la frase dice che ha cambiato «${strings.taskDeep}»", saidAbout(strings.taskDeep))
    assertTrue("resta «Su misura»", selected(row(strings.styleCustom, strings.styleCustomDetail)))
  }

  @Test fun `in Su misura Solo modelli gratuiti cambia solo il modello a pagamento e lo dice`() {
    val base = AiSettings(enabled = true, consentAcceptedAtMillis = 1L, chatOrder = listOf(ProviderId.OPENROUTER))
    val start = styled(ProviderId.OPENROUTER, base, AiModelStyleChoice(freeOnly = false))
    // A mano: MiniMax M3 (a pagamento) per conversare; Nemotron Ultra (gratuito) per le domande difficili.
    val custom = withModel(withModel(start, ProviderId.OPENROUTER, ModelTier.CHAT, "minimax/minimax-m3"), ProviderId.OPENROUTER, ModelTier.DEEP, "nvidia/nemotron-3-ultra-550b-a55b:free")
    mount(ProviderId.OPENROUTER, custom)
    toggle(strings.freeOnlyTitle)
    val chat = current.chatModel(ProviderId.OPENROUTER)!!
    assertTrue("conversare ora e' gratuito: $chat", openRouter.chat.first { it.id == chat }.free)
    assertEquals("le domande difficili scelte a mano restano", "nvidia/nemotron-3-ultra-550b-a55b:free", current.deepModel(ProviderId.OPENROUTER))
    assertTrue(current.modelStyle.freeOnly)
    assertTrue("la frase dice che ha cambiato «${strings.taskChat}»", saidAbout(strings.taskChat))
  }

  @Test fun `fuori da Su misura gli interruttori riapplicano lo stile come prima`() {
    mount(ProviderId.GROQ, groqBalanced)
    toggle(strings.freeOnlyTitle)
    assertEquals(false, current.modelStyle.freeOnly)
    assertEquals(AiModelStyle.BALANCED, current.modelStyle.style)
    assertTrue(selected(row(strings.styleBalanced, strings.styleBalancedDetail)))
    assertTrue("nessuna frase di «Su misura»", !saidAbout(null))
  }
}
