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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.ai.keys.AiDefaults
import dev.antigravity.fluidengine.ai.keys.AiModelStyleChoice
import dev.antigravity.fluidengine.ai.keys.AiModelStyles
import dev.antigravity.fluidengine.ai.keys.AiSettings
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ModelCatalogue
import dev.antigravity.fluidengine.ai.provider.ModelInfo
import dev.antigravity.fluidengine.ai.provider.ModelKind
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * R6 · C2 (review R6, W2 Opus 1) · I fogli dei modelli di F9.12 su un telefono da 412 × 915 dp con i tre tasti di Android
 * (48 dp di barra in basso): i margini di serie dei fogli, niente sotto la barra, il corpo che scorre. «Continua» e
 * «Scelgo io i modelli» della scelta guidata sono **interi e sopra la barra**, anche col testo al 130%; in «Tutti i
 * modelli» di OpenRouter la lista sta tutta nel foglio, cosi' gli ultimi modelli si raggiungono scorrendo.
 *
 * Prima il foglio era alto al piu' 640 dp e non scorreva: «Scelgo io i modelli» restava sotto il fondo e «Continua» sotto
 * la barra; la lista di 440 dp usciva dal foglio. «Toccare» un tasto con la semantica (`performClick`) lo premeva lo
 * stesso: qui ogni tasto si guarda prima di toccarlo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h915dp-port-xhdpi")
class R6c2ModelSheetsUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var root: View? = null

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun chat(id: String, name: String = id, ctx: Int = 131_072, reasons: Boolean = true, sees: Boolean = false, free: Boolean = false, price: Double? = null) =
    ModelInfo(id, name, ModelKind.CHAT, contextWindow = ctx, supportsReasoning = reasons, supportsVision = sees, free = free, pricePromptPerM = price, priceCompletionPerM = price)

  /** Il catalogo di OpenRouter della galleria di F9.12 (29/11, ridotto), con qualche modello in piu' per una lista lunga. */
  private val openRouter = ModelCatalogue(
    chat = listOf(
      chat(AiDefaults.OPENROUTER_FREE_ROUTER, "Free Models Router", 200_000, reasons = false, sees = true, free = true),
      chat("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", free = true),
      chat("nvidia/nemotron-3-ultra-550b-a55b:free", "NVIDIA: Nemotron 3 Ultra (free)", 1_000_000, free = true),
      chat("nvidia/nemotron-3.5-super-vl:free", "NVIDIA: Nemotron 3.5 Super VL (free)", 1_000_000, sees = true, free = true),
      chat("google/gemma-4-26b-a4b-it:free", "Google: Gemma 4 26B A4B (free)", 262_144, reasons = false, sees = true, free = true),
      chat("minimax/minimax-m3", "MiniMax: MiniMax M3", 1_000_000, price = 0.30),
      chat("google/gemini-3.6-flash", "Google: Gemini 3.6 Flash", 1_048_576, sees = true, price = 0.30),
      chat("qwen/qwen3.8-235b", "Qwen: Qwen 3.8 235B", 262_144, price = 0.20),
      chat("deepseek/deepseek-v4", "DeepSeek: DeepSeek V4", 163_840, price = 0.25),
      chat("z-ai/glm-5", "Z.ai: GLM 5", 202_752, price = 0.40),
    ),
    stt = listOf(ModelInfo("openai/whisper-large-v3", "OpenAI: Whisper Large v3", ModelKind.STT)),
  )

  private fun styled(choice: AiModelStyleChoice): AiSettings {
    val plan = AiModelStyles.plan(ProviderId.OPENROUTER, openRouter, choice)
    return AiSettings(
      enabled = true, consentAcceptedAtMillis = 1L, chatOrder = listOf(ProviderId.OPENROUTER),
      chatModels = mapOf(ProviderId.OPENROUTER to plan.chat!!), deepModels = mapOf(ProviderId.OPENROUTER to (plan.deep ?: plan.chat!!)),
      modelStyle = choice,
    )
  }

  private fun mount() {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT) }) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        var settings by remember { mutableStateOf(styled(AiModelStyleChoice())) }
        val state = FluidAiSettingsState(
          settings = settings,
          keys = mapOf(ProviderId.OPENROUTER to KeyState(present = true, verifiedAtMillis = 1L)),
          catalogues = mapOf(ProviderId.OPENROUTER to openRouter),
        )
        val actions = FluidAiSettingsActions(
          saveAndVerify = { _, _ -> VerifyResult.Invalid },
          removeKey = {},
          setEnabled = {},
          setOpenRouterFallbacks = { settings = settings.copy(openRouterFallbacks = it) },
          applyModelStyle = { settings = styled(it) },
          saveModelStyle = { settings = settings.copy(modelStyle = it) },
        )
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            // Come una pagina vera (FluidScreen): legge le barre di sistema da subito, cosi' le barre finte qui sotto arrivano a
            // tutti, anche al foglio che si apre dopo.
            Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())) {
              FluidAiModelStyleSection(state, actions, FluidAiSettingsStrings(), FluidAiSettingsOptions(), glass = false, tasks = null)
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(200)
    compose.runOnUiThread {
      // Le barre di un telefono coi tre tasti: 24 dp in alto, 48 dp in basso (xhdpi: 48 e 96 px).
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, StatusPx, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, NavPx))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .build()
      root?.let { ViewCompat.dispatchApplyWindowInsets(it, bars) }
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

  private fun node(text: String): SemanticsNode {
    val nodes = compose.onAllNodesWithText(text).fetchSemanticsNodes()
    assertTrue("manca «$text»", nodes.isNotEmpty())
    return nodes.last()
  }

  private val windowHeight: Int get() = compose.activity.window.decorView.height

  /** [n] si vede intero (niente tagliato da chi lo contiene) e sta fra le due barre di sistema. */
  private fun assertWhole(what: String, n: SemanticsNode) {
    val seen = n.boundsInWindow
    val size = n.size
    assertTrue("«$what» tagliato: si vede $seen di ${size.width}×${size.height}", seen.height >= size.height - 1.5f && seen.width >= size.width - 1.5f)
    assertTrue("«$what» sotto la barra in basso: ${seen.bottom} > ${windowHeight - NavPx}", seen.bottom <= windowHeight - NavPx + 0.5f)
    assertTrue("«$what» sotto la barra in alto: ${seen.top}", seen.top >= StatusPx - 0.5f)
  }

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
        bottom > height - NavPx - 24f -> bottom - (height - NavPx - 24f)
        top < StatusPx + 24f -> top - (StatusPx + 24f)
        else -> return
      }
      var scroller = node.parent
      while (scroller != null && SemanticsActions.ScrollBy !in scroller.config) scroller = scroller.parent
      val id = scroller?.id ?: return
      compose.onNode(SemanticsMatcher("chi scorre $id") { it.id == id }).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
      advance(500)
    }
  }

  /** Tocca [text] solo se il tasto si vede intero: un tasto coperto o tagliato non si preme. */
  private fun tap(text: String) {
    val matcher = compose.onAllNodesWithText(text)
    bringIntoView(text)
    assertWhole(text, node(text))
    matcher[matcher.fetchSemanticsNodes().size - 1].performClick()
    // Il foglio sale e si posa; poco piu' di un secondo basta. Pochi fotogrammi: a orologio fermo il registro delle tracce
    // di Robolectric (ShadowTrace) cresce a ogni fotogramma, e con tanti la prova al 130% finiva la memoria.
    advance(1200)
  }

  @Test fun `la scelta guidata nel foglio - Continua e Scelgo io i modelli interi sopra la barra`() {
    mount()
    tap("Rifai la scelta guidata")
    assertWhole("Continua", node("Continua"))
    assertWhole("Scelgo io i modelli", node("Scelgo io i modelli"))
    // Il riepilogo: i due tasti anche li'.
    tap("Continua")
    assertWhole("Va bene", node("Va bene"))
    assertWhole("Cambia qualcosa", node("Cambia qualcosa"))
  }

  @Config(fontScale = 1.3f)
  @Test fun `la scelta guidata nel foglio col testo al 130 per cento - i tasti restano interi e raggiungibili`() {
    mount()
    tap("Rifai la scelta guidata")
    assertWhole("Continua", node("Continua"))
    assertWhole("Scelgo io i modelli", node("Scelgo io i modelli"))
    // Il corpo scorre: l'ultimo interruttore sta in un contenitore che scorre, dentro il foglio. Non lo si scorre qui: a
    // orologio fermo `performScrollTo` dentro il foglio ripete lo scorrimento senza fine (la prima versione della prova
    // finiva la memoria), e quello che conta sono i due tasti, fermi in fondo.
    // L'interruttore del foglio (quello della pagina sotto ha lo stesso nome): fra lui e il foglio (il suo paneTitle) c'e'
    // un contenitore che scorre.
    val inSheet = compose.onAllNodesWithText(FluidAiSettingsStrings().mediaTitle).fetchSemanticsNodes().map { toggle ->
      var parent = toggle.parent
      var scrolls = false
      var pane = false
      while (parent != null && !pane) {
        if (SemanticsActions.ScrollBy in parent.config) scrolls = true
        if (SemanticsProperties.PaneTitle in parent.config) pane = true
        parent = parent.parent
      }
      pane to scrolls
    }.filter { it.first }
    assertTrue("l'interruttore nel foglio", inSheet.isNotEmpty())
    assertTrue("il corpo della scelta guidata scorre", inSheet.all { it.second })
  }

  @Test fun `il foglio di un compito ha i margini dei fogli, non va da bordo a bordo`() {
    mount()
    tap("Conversare")
    val title = node("Per conversare").boundsInWindow
    assertTrue("il titolo a ${title.left} px dal bordo", title.left >= MarginPx)
    val row = node("Gratuiti a rotazione").boundsInWindow
    assertTrue("il gruppo a ${row.left} px dal bordo sinistro", row.left >= MarginPx)
    assertTrue("il gruppo a ${compose.activity.window.decorView.width - row.right} px dal bordo destro", compose.activity.window.decorView.width - row.right >= MarginPx)
  }

  @Test fun `Tutti i modelli di OpenRouter - la lista sta tutta nel foglio e gli ultimi si raggiungono`() {
    mount()
    tap("Conversare")
    tap("Tutti i modelli")
    // La lista pigra del catalogo: il suo riquadro deve stare intero nel foglio visibile.
    val lists = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).fetchSemanticsNodes()
    assertTrue("manca la lista del catalogo", lists.isNotEmpty())
    assertWhole("la lista di Tutti i modelli", lists.last())
    // Scorsa fino in fondo (all'ultimo elemento, senza animazione: a orologio fermo una animazione lunga non finisce),
    // l'ultima riga della lista si vede intera.
    val count = FluidModelPicker.sections(openRouter, FluidModelFilter()).sumOf { (_, models) -> models.size + 2 }
    val all = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
    all[lists.size - 1].performScrollToIndex(count - 1)
    advance(160)
    val rows = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).fetchSemanticsNodes().last().children
    assertTrue("righe in vista", rows.isNotEmpty())
    assertWhole("l'ultima riga della lista", rows.maxByOrNull { it.boundsInWindow.bottom }!!)
  }

  private companion object {
    const val StatusPx = 48
    const val NavPx = 96

    /** Almeno 12 dp dal bordo (xhdpi: 24 px): prima il titolo stava a 4 dp e il gruppo a 0. */
    const val MarginPx = 24f
  }
}
