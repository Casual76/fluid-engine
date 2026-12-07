package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackHost
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackState
import dev.antigravity.fluidengine.feedback.rememberFluidFeedbackState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.health.FluidHealthColors
import dev.antigravity.fluidengine.health.FluidHealthMetric
import dev.antigravity.fluidengine.health.FluidHealthRingDefaults
import dev.antigravity.fluidengine.health.FluidHealthTags
import dev.antigravity.fluidengine.map.FluidSketchMapEngine
import dev.antigravity.fluidengine.map.LocalFluidMapEngine
import dev.antigravity.fluidengine.scan.FluidScanTags
import dev.antigravity.fluidengine.ui.fluid.FluidDisplayFontFamily
import dev.antigravity.fluidengine.ui.fluid.FluidFontFamily
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import dev.antigravity.fluidengine.ui.theme.rememberRouteMotionSignals
import java.io.File
import java.time.Duration
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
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

/** La base comune: la scena nel formato telefono, i fotogrammi, la foto e le misure. */
abstract class R4EgPhoneBase {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  protected val exportDir: File? = System.getenv("R4EG_CATTURE")?.let { File(it).apply { mkdirs() } }
  protected val px: Float get() = compose.activity.resources.displayMetrics.density

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    // M1c2 / F8.142c: il compilatore AGSL di Robolectric rifiuta i programmi a 8 lastre («program is too large»).
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(
      accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"),
    )
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  // --- la scena, i fotogrammi, la foto ----------------------------------------------------------------------------------

  protected var primary = Color.Unspecified

  /** Cosa si mostra: setContent si chiama una volta per prova, poi cambia questo stato e la chiave della scena. */
  protected class Shown(val scene: String?, val dark: Boolean, val reduced: Boolean, val content: (@Composable () -> Unit)?)

  protected val shown = androidx.compose.runtime.mutableStateOf<Shown?>(null)
  protected val generation = androidx.compose.runtime.mutableIntStateOf(0)

  protected fun mount(
    scene: String?,
    dark: Boolean,
    reduced: Boolean = false,
    /** Quanto orologio della prova far passare dopo il montaggio. */
    settleMs: Long = 1_400,
    content: (@Composable () -> Unit)? = null,
  ) {
    val first = shown.value == null
    val next = Shown(scene, dark, reduced, content)
    if (first) {
      shown.value = next
      compose.setContent { androidx.compose.runtime.key(generation.intValue) { shown.value?.let { Stage(it) } } }
    } else {
      compose.runOnUiThread {
        shown.value = next
        generation.intValue++
      }
    }
    advance(settleMs)
  }

  @Composable
  protected fun Stage(s: Shown) {
    FluidTheme(settings = remember { EngineSettings(themeMode = if (s.dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
      primary = MaterialTheme.colorScheme.primary
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalDemoSyncDispatcher provides Dispatchers.Main,
        LocalFluidMapEngine provides remember { FluidSketchMapEngine() },
        LocalFluidFirstUseMemory provides remember { FluidFirstUseMemory.inMemory() },
        LocalRouteMotionSignals provides rememberRouteMotionSignals(),
        LocalFluidMotionPolicy provides if (s.reduced) FluidMotionPolicy(durationScale = 0f) else LocalFluidMotionPolicy.current,
      ) {
        Box(Modifier.fillMaxSize()) {
          if (s.content != null) s.content.invoke() else NewElementsPageAt(onBack = {}, initial = s.scene)
          FluidGlassModalHost(state = host, backdrop = null)
        }
      }
    }
  }

  protected fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /** Fotogrammi finché [condition] è vera, al più [timeoutMs] di tempo vero (i conti della salute girano in sottofondo). */
  protected fun advanceUntil(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      advance(48)
      if (runCatching(condition).getOrDefault(false)) return true
      Thread.sleep(20)
    }
    return runCatching(condition).getOrDefault(false)
  }

  protected fun capture(name: String? = null): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    if (name != null && exportDir != null) File(exportDir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return image
  }

  protected fun theme(dark: Boolean) = if (dark) "scuro" else "chiaro"

  // --- la misura del contrasto ------------------------------------------------------------------------------------------

  protected fun channel(c: Int): Double {
    val v = c / 255.0
    return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
  }

  protected fun luminance(argb: Int): Double =
    0.2126 * channel(argb shr 16 and 0xFF) + 0.7152 * channel(argb shr 8 and 0xFF) + 0.0722 * channel(argb and 0xFF)

  protected fun ratio(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)

  /** Il contrasto della scritta nel riquadro [r] (pixel della finestra): la mediana è il fondo, l'estremo la scritta. */
  protected fun contrast(image: Bitmap, r: Rect): Double {
    val x0 = r.left.toInt().coerceIn(0, image.width - 1)
    val x1 = r.right.toInt().coerceIn(x0 + 1, image.width)
    val y0 = r.top.toInt().coerceIn(0, image.height - 1)
    val y1 = r.bottom.toInt().coerceIn(y0 + 1, image.height)
    val values = DoubleArray((x1 - x0) * (y1 - y0))
    var n = 0
    for (y in y0 until y1) for (x in x0 until x1) values[n++] = luminance(image.getPixel(x, y))
    values.sort()
    val median = values[values.size / 2]
    return maxOf(ratio(values.first(), median), ratio(values.last(), median))
  }

  protected fun textBounds(text: String, index: Int = 0): Rect =
    compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()[index].boundsInWindow

  protected fun distance(a: Int, b: Int): Double {
    val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
    val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
    val db = (a and 0xFF) - (b and 0xFF)
    return sqrt((dr * dr + dg * dg + db * db).toDouble())
  }

  protected fun blend(top: Color, under: Int): Int {
    val a = top.alpha
    fun mix(t: Float, u: Int) = (t * 255f * a + u * (1f - a)).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (mix(top.red, under shr 16 and 0xFF) shl 16) or (mix(top.green, under shr 8 and 0xFF) shl 8) or
      mix(top.blue, under and 0xFF)
  }

  // --- 4. i tasti dello screenshot in «Segnala un problema» --------------------------------------------------------------

  /**
   * Difetto 8 (F8.24), scelta B di Alessio: i due tasti affiancati con le etichette corte, ognuna su una riga sola, in
   * italiano e in inglese, a 411 dp e a 360 dp.
   */
  protected fun feedbackButtonsOnOneLine(width: Int) {
    val config = FluidFeedbackConfig("Fluid Glass")
    val lines = ArrayList<String>()
    for (labels in listOf(FluidFeedbackLabels(), FluidFeedbackLabels.english())) {
      lateinit var state: FluidFeedbackState
      mount(null, dark = false, reduced = true) {
        state = rememberFluidFeedbackState(config, diagnostics = null)
        FluidFeedbackHost(state, labels = labels) { Text("Pagina") }
      }
      state.open()
      advance(1_200)
      capture("segnala-${width}dp-${if (labels.capturePage == FluidFeedbackLabels().capturePage) "it" else "en"}")
      for (label in listOf(labels.capturePage, labels.pickPhoto)) {
        val results = ArrayList<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
          .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        lines += "${width}dp «$label»: ${results.first().lineCount} righe"
      }
    }
    println("R4 segnala: " + lines.joinToString("; "))
    for (l in lines) assertTrue("va a capo: $l", l.endsWith(": 1 righe"))
  }

}

/**
 * R4 · W4 opus (pacchetto «elementi-grafica»): i difetti grafici degli elementi di F8 visti nel formato telefono
 * (411 × 891 dp, come un S25), in chiaro e in scuro, col vetro vero (verdetti degli shader accettati).
 *
 * Il contrasto si misura sui pixel come il revisore: nel riquadro della scritta il fondo è la mediana della luminanza, la
 * scritta il pixel più lontano da lei; il rapporto è quello del WCAG, `(L1 + 0,05) / (L2 + 0,05)`.
 *
 * Con `R4EG_CATTURE=<cartella>` salva anche le scene intere (`<scena>-chiaro.png`, `-scuro.png`) per il rapporto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R4ElementiGraficaTest : R4EgPhoneBase() {
  // --- 1. i testi sotto 2:1 ---------------------------------------------------------------------------------------------

  /**
   * Difetto 5 (F8.17): «Filtri» e «Automatico» sotto i comandi tondi, sul foglio bianco che arriva fin lì su un telefono.
   * Prima di R4 circa 1,4:1 (bianco con un'ombra corta sul bianco).
   */
  @Test fun scannerLeScritteDeiComandiSiLeggonoSulFoglio() {
    val lines = ArrayList<String>()
    for (dark in listOf(false, true)) {
      // R9 (29/11): la prova era instabile. La fotocamera finta legge le foto dei fogli in sottofondo, a tempo vero, e
      // scatta da sola dopo 900 ms di foglio fermo; la foto a 1,4 s di orologio cadeva proprio lì. Secondo quanto ci
      // metteva il foglio ad arrivare si vedeva il tavolo nero (la scritta su nero, 21:1), il foglio sotto i comandi
      // (8,4:1), o la pagina appena scattata che vola sopra i comandi verso la miniatura e copre le scritte (1,03:1,
      // il riquadro senza scritta; il volo è voluto, come in Note di iOS). Ora: «Manuale» subito, prima che il foglio
      // arrivi (niente scatto da solo), poi il foglio sotto i comandi, fermo (il tremolio della mano si spegne in ~1,5 s).
      // La seconda scritta è quella dello stesso tasto: «Manuale» invece di «Automatico», con la stessa capsula.
      mount("scanner", dark, settleMs = 32)
      assertTrue("i comandi della fotocamera", advanceUntil(5_000) {
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag(FluidScanTags.Auto)).fetchSemanticsNodes().isNotEmpty()
      })
      compose.onNodeWithTag(FluidScanTags.Auto).fetchSemanticsNode().let { auto ->
        if (auto.config.getOrNull(SemanticsProperties.StateDescription) == "Automatico") {
          compose.runOnUiThread { auto.config[SemanticsActions.OnClick].action?.invoke() }
        }
      }
      advance(64)
      assertEquals("lo scatto da solo è spento", "Manuale",
        compose.onNodeWithTag(FluidScanTags.Auto).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
      assertTrue("il foglio arriva e lo scatto si accende", advanceUntil(15_000) {
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag(FluidScanTags.Shutter), useUnmergedTree = true)
          .fetchSemanticsNodes().singleOrNull()?.let { SemanticsProperties.Disabled !in it.config } == true
      })
      advance(2_000)
      val shot = capture("scanner-${theme(dark)}")
      for ((name, tag) in listOf("Filtri" to FluidScanTags.Filter, "Manuale" to FluidScanTags.Auto)) {
        val b = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
        val c = b.center.x
        val region = Rect(c - 14f * px, b.bottom + 7f * px, c + 14f * px, b.bottom + 21f * px)
        val k = contrast(shot, region)
        lines += "$name ${theme(dark)} ${"%.2f".format(k)}"
      }
    }
    println("R4 scanner: " + lines.joinToString("; "))
    for (l in lines) assertTrue("sotto 4,5:1: $l", l.substringAfterLast(' ').replace(',', '.').toDouble() >= 4.5)
  }

  /**
   * Difetto 6 (F8.4): il valore a destra delle sezioni di vetro, su «Foto chiara» (la scena parte lì). Prima di R4 circa
   * 1,7:1 in chiaro e 2,4–3,3:1 in scuro, col titolo della stessa riga sopra 5,6:1.
   */
  @Test fun sezioniIlValoreSulVetroSiLegge() {
    val lines = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount("sezioni", dark)
      val shot = capture("sezioni-${theme(dark)}")
      for (value in listOf("Note di versione", "3 allegati", "Giustificata")) {
        lines += "$value ${theme(dark)} ${"%.2f".format(contrast(shot, textBounds(value)))}"
      }
      lines += "titolo ${theme(dark)} ${"%.2f".format(contrast(shot, textBounds("Pampa Notes 3.2")))}"
    }
    println("R4 sezioni: " + lines.joinToString("; "))
    for (l in lines.filterNot { it.startsWith("titolo") }) {
      assertTrue("sotto ${GlassSecondaryMin}:1: $l", l.substringAfterLast(' ').replace(',', '.').toDouble() >= GlassSecondaryMin)
    }
  }

  /**
   * Difetto 7 (F8.11): il sottotitolo della pagina con lo sfondo vivo. Prima di R4 1,96:1 in chiaro e 1,8:1 in scuro.
   */
  @Test fun sfondiViviIlSottotitoloSiLegge() {
    val lines = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount("sfondi-vivi", dark)
      val shot = capture("sfondi-vivi-${theme(dark)}")
      val sub = contrast(shot, textBounds("F8.11 · sfondi-vivi · Aurora"))
      val title = contrast(shot, textBounds("Ti diamo il benvenuto"))
      lines += "sottotitolo ${theme(dark)} ${"%.2f".format(sub)} (titolo ${"%.2f".format(title)})"
    }
    println("R4 sfondi vivi: " + lines.joinToString("; "))
    for (l in lines) {
      val k = l.substringAfter("sottotitolo ").substringAfter(' ').substringBefore(' ').replace(',', '.').toDouble()
      assertTrue("sotto ${VividSubtitleMin}:1: $l", k >= VividSubtitleMin)
    }
  }

  /** Difetto 10 (F8.4, galleria): in scuro i nomi della scena «selezione» erano neri su nero. */
  @Test fun selezioneINomiSiLeggonoAncheAlBuio() {
    val lines = ArrayList<String>()
    for (dark in listOf(false, true)) {
      mount("selezione-righe", dark)
      val shot = capture("selezione-righe-${theme(dark)}")
      for (name in listOf("Giulia", "Marco", "Banca")) lines += "$name ${theme(dark)} ${"%.2f".format(contrast(shot, textBounds(name)))}"
    }
    println("R4 selezione: " + lines.joinToString("; "))
    for (l in lines) assertTrue("sotto 4,5:1: $l", l.substringAfterLast(' ').replace(',', '.').toDouble() >= 4.5)
  }

  // --- 2. i caratteri ---------------------------------------------------------------------------------------------------

  /**
   * Difetto 3 (F8.8, F8.26): ogni scritta del calendario, della capsula della data e della mappa è in Inter (il taglio del
   * testo o quello dei titoli), non nel carattere del sistema. Si leggono gli stili dei testi composti.
   */
  @Test fun calendarioCapsulaEMappaInInter() {
    val wrong = ArrayList<String>()
    var checked = 0
    for (scene in listOf("calendario-agenda", "capsula-data", "mappa")) {
      mount(scene, dark = false)
      if (scene == "mappa") advance(1_000)
      capture("caratteri-$scene")
      val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
        .fetchSemanticsNodes()
      for (node in nodes) {
        val results = ArrayList<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
          ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text ?: "?"
        for (r in results) {
          checked++
          val family = r.layoutInput.style.fontFamily
          if (family != FluidFontFamily && family != FluidDisplayFontFamily) wrong += "$scene «$text»: $family"
        }
      }
    }
    println("R4 caratteri: $checked scritte, fuori da Inter ${wrong.size}\n  " + wrong.joinToString("\n  "))
    assertTrue("nessuna scritta guardata", checked > 20)
    assertTrue("scritte fuori da Inter:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  // --- 3. i colori della salute -----------------------------------------------------------------------------------------

  /**
   * Difetto 4 (F8.26), scelta A di Alessio: ogni anello del giorno ha il colore della sua misura, lo stesso delle card
   * (passi arancio, minuti attivi come gli allenamenti, acqua blu). Si guarda il pixel all'inizio di ogni arco: il colore
   * pieno dove l'arco c'è, la traccia velata dove il valore è ancora zero.
   */
  @Test fun saluteOgniAnelloHaIlColoreDellaSuaMisura() {
    val metrics = listOf(FluidHealthMetric.Steps, FluidHealthMetric.Exercise, FluidHealthMetric.Hydration)
    val lines = ArrayList<String>()
    var bad = 0
    for (dark in listOf(false, true)) {
      mount("salute", dark, reduced = true)
      advanceUntil {
        compose.onNodeWithTag(FluidHealthTags.Rings).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first()
          .contains("Passi, ") && compose.onAllNodesWithText("Da ", substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      }
      advance(600)
      val shot = capture("salute-${theme(dark)}")
      val b = compose.onNodeWithTag(FluidHealthTags.Rings).fetchSemanticsNode().boundsInWindow
      val stroke = FluidHealthRingDefaults.Stroke.value * px
      val gap = FluidHealthRingDefaults.Gap.value * px
      val background = shot.getPixel(b.center.x.toInt(), b.center.y.toInt())
      metrics.forEachIndexed { i, metric ->
        val radius = b.width / 2f - (stroke / 2f + i * (stroke + gap))
        val angle = Math.toRadians(128.0)
        val at = Offset(b.center.x + radius * cos(angle).toFloat(), b.center.y + radius * sin(angle).toFloat())
        val seen = shot.getPixel(at.x.toInt(), at.y.toInt())
        val want = FluidHealthColors.of(metric, dark)
        val full = distance(seen, want.toArgb())
        val track = distance(seen, blend(want.copy(alpha = FluidHealthRingDefaults.TrackAlpha), background))
        val ok = full < 40.0 || track < 24.0
        if (!ok) bad++
        lines += "${theme(dark)} anello $i ${metric.id}: visto #${"%06X".format(seen and 0xFFFFFF)}, misura #${"%06X".format(want.toArgb() and 0xFFFFFF)} " +
          "(pieno ${"%.0f".format(full)}, traccia ${"%.0f".format(track)}) ${if (ok) "sì" else "NO"}"
      }
    }
    println("R4 salute:\n  " + lines.joinToString("\n  "))
    assertEquals("anelli col colore sbagliato:\n" + lines.joinToString("\n"), 0, bad)
  }

  /** Difetto 8 a 411 dp (un telefono come il S25), in italiano e in inglese. */
  @Test fun segnalaITastiDelloScreenshotStannoSuUnaRiga() = feedbackButtonsOnOneLine(411)

  // --- 5. la spunta doppia ----------------------------------------------------------------------------------------------

  /**
   * Cosmetico 15 (F8.19): nelle righe «a posto» la spunta stava nella piastrella a sinistra e di nuovo a destra, davanti
   * ad «A posto». A destra resta la parola: nei 26 dp prima di lei nessun pixel dell'accento.
   */
  @Test fun notificheUnaSolaSpuntaPerRiga() {
    mount("notifiche-non-arrivano", dark = false)
    val shot = capture("notifiche-non-arrivano-chiaro")
    val words = compose.onAllNodesWithText("A posto", useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInWindow }
    assertTrue("righe a posto: ${words.size}", words.isNotEmpty())
    val accent = primary.toArgb()
    var hits = 0
    for (w in words) {
      for (y in w.top.toInt() until w.bottom.toInt()) for (x in (w.left - 26f * px).toInt() until w.left.toInt()) {
        if (distance(shot.getPixel(x, y), accent) < 60.0) hits++
      }
    }
    println("R4 notifiche: ${words.size} righe a posto, pixel dell'accento prima della parola $hits")
    assertEquals("la spunta a destra c'è ancora ($hits pixel dell'accento)", 0, hits)
  }

  private companion object {
    /**
     * Il secondario sul vetro di una foto (difetto 6). Dove il vetro è grigio medio il titolo stesso arriva a circa 5,6:1
     * in chiaro e 6:1 in scuro: il secondario non può arrivare a 4,5 senza diventare uguale al titolo. La soglia è il 3:1
     * dei caratteri grandi e dei controlli del WCAG; i valori misurati sono nel rapporto.
     */
    const val GlassSecondaryMin = 3.0

    /**
     * Il sottotitolo sullo sfondo vivo (difetto 7). In scuro l'aurora dietro la testata è chiara: il titolo bianco
     * stesso misura meno di 4:1. La soglia è il 3:1; i valori misurati sono nel rapporto.
     */
    const val VividSubtitleMin = 3.0
  }
}


/** Difetto 8 a 360 dp, i telefoni Android più stretti che contano: le etichette corte stanno ancora su una riga. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R4ElementiGraficaStrettoTest : R4EgPhoneBase() {
  @Test fun segnalaITastiDelloScreenshotStannoSuUnaRiga() = feedbackButtonsOnOneLine(360)
}
