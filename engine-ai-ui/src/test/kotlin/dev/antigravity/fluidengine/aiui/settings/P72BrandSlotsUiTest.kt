package dev.antigravity.fluidengine.aiui.settings

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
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
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
 * P-72 · Gli slot dei marchi ([FluidAiBrands]) nelle impostazioni dell'assistente, su un telefono vero (Robolectric):
 * - **senza slot** (di serie, o con funzioni che danno null) le righe sono quelle di prima: stessi pixel, stesso albero;
 * - **con lo slot** il marchio del servizio sta nelle righe delle chiavi, dell'ordine e del servizio, quello del modello
 *   nei compiti, nei consigliati e in «Tutti i modelli»: una piastrella da 32 dp a inizio riga (24 in coda), centrata sul
 *   titolo della sua riga, e **decorativa** (l'albero semantico non cambia: il nome è già scritto);
 * - a **testo grande** (200%) la piastrella resta di 32 dp e centrata sulla riga; in **RTL** sta dall'altra parte del titolo;
 * - con `P72_CAPTURE_DIR` esporta le immagini con e senza marchi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Alta abbastanza da comporre tutta la lista pigra della sezione (chiavi, ordine e modelli).
@Config(sdk = [35], qualifiers = "it-rIT-w412dp-h2400dp-port-xhdpi")
class P72BrandSlotsUiTest {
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

  private fun chat(id: String, name: String, free: Boolean = false) =
    ModelInfo(id, name, ModelKind.CHAT, contextWindow = 131_072, supportsTools = true, free = free, pricePromptPerM = if (free) null else 0.3, priceCompletionPerM = if (free) null else 0.6)

  private val openRouter = ModelCatalogue(
    chat = listOf(
      chat("nvidia/nemotron-3.5-lightning:free", "NVIDIA: Nemotron 3.5 Lightning (free)", free = true),
      chat("google/gemma-4-26b-a4b-it:free", "Google: Gemma 4 26B A4B (free)", free = true),
      chat("qwen/qwen3.8-235b", "Qwen: Qwen 3.8 235B"),
      chat("deepseek/deepseek-v4", "DeepSeek: DeepSeek V4"),
      chat("z-ai/glm-5", "Z.ai: GLM 5"),
    ),
    stt = listOf(ModelInfo("openai/whisper-1", "OpenAI: Whisper", ModelKind.STT, pricing = mapOf("audio" to 0.0001))),
  )
  private val groq = ModelCatalogue(
    chat = listOf(chat("openai/gpt-oss-120b", "GPT OSS 120B", free = true), chat("qwen/qwen3-32b", "Qwen3 32B", free = true)),
    stt = listOf(ModelInfo("whisper-large-v3-turbo", "Whisper Large v3 Turbo", ModelKind.STT)),
  )

  /**
   * Dove l'app ha disegnato un marchio: per servizio o per modello, i limiti nella radice di ogni piastrella. Lo stesso marchio
   * sta in piu' righe (le chiavi, l'ordine, i compiti), quindi si tengono tutte.
   */
  private val drawn = mutableMapOf<String, MutableSet<Rect>>()

  private fun mark(key: String, color: Color): @Composable () -> Unit = {
    Box(
      Modifier.fillMaxSize().background(color).onGloballyPositioned { drawn.getOrPut(key) { mutableSetOf() } += it.boundsInRoot() },
      contentAlignment = Alignment.Center,
    ) {
      // Il nome nel marchio: se il marchio non fosse decorativo, TalkBack lo leggerebbe e l'albero cambierebbe.
      Text(key.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
  }

  private val brands = FluidAiBrands(
    service = { provider -> mark("servizio:${provider.name}", if (provider == ProviderId.OPENROUTER) Color(0xFF6467F2) else Color(0xFFF55036)) },
    model = { provider, model -> if (model.startsWith("z-ai/")) null else mark("modello:$model", Color(0xFF10A37F)) },
  )

  private val nulls = FluidAiBrands(service = { null }, model = { _, _ -> null })

  private fun mount(brands: () -> FluidAiBrands, rtl: Boolean = false, fontScale: Float = 1f) {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        root = LocalView.current
        val host = rememberFluidGlassModalHostState()
        var settings by remember {
          mutableStateOf(
            AiSettings(
              enabled = true, consentAcceptedAtMillis = 1L,
              chatOrder = listOf(ProviderId.OPENROUTER, ProviderId.GROQ), sttOrder = listOf(ProviderId.GROQ, ProviderId.OPENROUTER),
              chatModels = mapOf(ProviderId.OPENROUTER to "qwen/qwen3.8-235b", ProviderId.GROQ to "openai/gpt-oss-120b"),
            ),
          )
        }
        val state = FluidAiSettingsState(
          settings = settings,
          keys = mapOf(
            ProviderId.OPENROUTER to KeyState(present = true, verifiedAtMillis = 1L),
            ProviderId.GROQ to KeyState(present = true, verifiedAtMillis = 1L),
          ),
          catalogues = mapOf(ProviderId.OPENROUTER to openRouter, ProviderId.GROQ to groq),
        )
        val actions = FluidAiSettingsActions(
          saveAndVerify = { _, _ -> VerifyResult.Invalid }, removeKey = {}, setEnabled = {},
          setChatOrder = { settings = settings.copy(chatOrder = it) },
          setModel = { p, _, id -> settings = settings.copy(chatModels = settings.chatModels + (p to id)) },
        )
        val density = LocalDensity.current
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          LocalDensity provides Density(density.density, fontScale),
        ) {
          Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
              fluidAiSettingsSection(
                state = state, actions = actions, strings = FluidAiSettingsStrings(),
                options = FluidAiSettingsOptions(styleGuide = false, recentRequests = false, privacyNote = false, initiallyExpandFirstKey = false),
                glass = false,
                parts = setOf(FluidAiSettingsPart.Keys, FluidAiSettingsPart.Order, FluidAiSettingsPart.Models),
                brands = brands(),
              )
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    frames(20)
  }

  private fun capture(): Bitmap {
    val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
    var code = -1
    compose.runOnUiThread {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, root.width, root.height), bmp, { code = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, code)
    return bmp
  }

  private fun save(name: String, bmp: Bitmap) {
    val dir = System.getenv("P72_CAPTURE_DIR")?.takeIf { it.isNotBlank() } ?: return
    File(dir, "$name.png").apply { parentFile?.mkdirs() }.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun hash(bmp: Bitmap): Int {
    val px = IntArray(bmp.width * bmp.height)
    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return px.contentHashCode()
  }

  /**
   * L'albero che legge TalkBack, quello fuso: testi, descrizioni e ruoli, in ordine. Un marchio decorativo non ci entra
   * (`clearAndSetSemantics` toglie i discendenti dall'albero fuso; in quello grezzo delle prove restano).
   */
  private fun tree(): List<String> = compose.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = false)
    .fetchSemanticsNodes().map(::describe).filter { it.isNotEmpty() }

  private fun describe(node: SemanticsNode): String = listOfNotNull(
    node.config.getOrNull(SemanticsProperties.Text)?.joinToString(),
    node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(),
    node.config.getOrNull(SemanticsProperties.Role)?.toString(),
  ).joinToString(" | ")

  private fun density() = compose.activity.resources.displayMetrics.density

  /**
   * Almeno [rows] righe col titolo [title] (di serie tre: la chiave, l'ordine della chat e quello della voce) hanno accanto una
   * piastrella del marchio [key] da [sideDp]: prima del titolo (dopo, in RTL), a non piu' di 24 dp, e centrata sulla riga
   * (il suo centro sta nell'altezza del titolo, con una piastrella di margine). Lo stesso nome scritto altrove (il
   * sottotitolo della riga «Servizio») non conta.
   */
  private fun assertTileBeside(key: String, title: String, sideDp: Float = 32f, rtl: Boolean = false, rows: Int = 3) {
    val tiles = drawn[key] ?: error("il marchio $key non e' stato disegnato; disegnati: ${drawn.keys}")
    val side = sideDp * density()
    val texts = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Text, listOf(androidx.compose.ui.text.AnnotatedString(title))), useUnmergedTree = true)
      .fetchSemanticsNodes().map { it.boundsInRoot }.filter { it.width > 0f }
    assertTrue("nessuna riga $title", texts.isNotEmpty())
    val matched = texts.count { text ->
      tiles.any { tile ->
        abs(tile.width - side) <= 1f && abs(tile.height - side) <= 1f &&
          (if (rtl) tile.left >= text.right - 1f && tile.left - text.right <= 24f * density() + 1f
          else tile.right <= text.left + 1f && text.left - tile.right <= 24f * density() + 1f) &&
          // La piastrella e' centrata sulla riga: col sottotitolo su piu' righe (testo grande) il centro scende sotto il titolo.
          tile.center.y in (text.top - side)..(text.bottom + 2 * side)
      }
    }
    assertTrue("$key: $matched righe «$title» su ${texts.size} con la piastrella da $sideDp dp, attese $rows; testi $texts, piastrelle $tiles", matched >= rows)
  }

  @Test fun senzaSlotLeRigheSonoQuelleDiPrima() {
    var current by mutableStateOf(FluidAiBrands.None)
    mount({ current })
    val before = hash(capture())
    val treeBefore = tree()
    save("senza_marchi", capture())
    compose.runOnUiThread { current = nulls }
    frames(6)
    assertEquals("funzioni che danno null: stessi pixel", before, hash(capture()))
    assertEquals("e stesso albero", treeBefore, tree())
    assertTrue("nessun marchio disegnato", drawn.isEmpty())
  }

  @Test fun conLoSlotIMarchiStannoNelleRigheEdSonoDecorativi() {
    var current by mutableStateOf(FluidAiBrands.None)
    mount({ current })
    val treeBefore = tree()
    compose.runOnUiThread { current = brands }
    frames(6)
    save("con_marchi", capture())
    assertEquals("i marchi non cambiano l'albero di TalkBack", treeBefore, tree())
    // Le chiavi e l'ordine: il servizio, a inizio riga.
    assertTileBeside("servizio:OPENROUTER", "OpenRouter")
    assertTileBeside("servizio:GROQ", "Groq")
    // «Cosa usa ogni compito»: il modello in uso, in coda alla riga (24 dp).
    assertTrue(drawn.getValue("modello:qwen/qwen3.8-235b").all { abs(it.width - 24f * density()) <= 1f })
    // Un modello senza marchio (null) resta senza piastrella.
    assertTrue(drawn.keys.none { it.contains("z-ai") })
  }

  @Test fun iFogliDelServizioEDelCompitoHannoIMarchi() {
    mount({ brands })
    drawn.clear()
    compose.onNodeWithText(FluidAiSettingsStrings().serviceTitle).performClick()
    frames(40)
    save("foglio_servizio", capture())
    assertTrue(drawn.keys.any { it == "servizio:GROQ" })
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    frames(40)
    drawn.clear()
    compose.onNodeWithText(FluidAiSettingsStrings().taskChat).performClick()
    frames(40)
    save("foglio_consigliati", capture())
    assertTrue("i consigliati hanno il marchio del modello: ${drawn.keys}", drawn.keys.any { it.startsWith("modello:") })
    drawn.clear()
    compose.onNodeWithText(FluidAiSettingsStrings().allModels).performClick()
    frames(40)
    save("foglio_tutti", capture())
    assertTrue("«Tutti i modelli» ha il marchio del modello: ${drawn.keys}", drawn.keys.any { it.startsWith("modello:") })
  }

  @Test fun testoGrande() {
    mount({ brands }, fontScale = 2f)
    save("testo_grande", capture())
    // A testo doppio l'ordine della voce scende sotto i 2400 dp della scena: restano la chiave e l'ordine della chat.
    assertTileBeside("servizio:OPENROUTER", "OpenRouter", rows = 2)
    assertTrue(drawn.getValue("servizio:OPENROUTER").filter { it.width > 0f }.all { abs(it.width - 32f * density()) <= 1f || abs(it.width - 24f * density()) <= 1f })
  }

  @Test fun rtl() {
    mount({ brands }, rtl = true)
    save("rtl", capture())
    assertTileBeside("servizio:OPENROUTER", "OpenRouter", rtl = true)
    assertTileBeside("servizio:GROQ", "Groq", rtl = true)
  }

  @Test fun unaDescrizioneFaLeggereIlMarchio() {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        FluidAiBrandTile(icon = mark("solo", Color.Black), description = "OpenRouter")
      }
    }
    frames(4)
    val nodes = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("OpenRouter"))).fetchSemanticsNodes()
    assertEquals(1, nodes.size)
    assertEquals("il testo dentro il marchio non si legge a parte", listOf("OpenRouter | Image"), tree())
    assertTrue(abs(drawn.getValue("solo").single().width - 32f * density()) < 1f)
  }
}
