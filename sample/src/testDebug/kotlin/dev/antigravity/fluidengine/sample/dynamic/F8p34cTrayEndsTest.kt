package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import kotlin.math.roundToInt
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
 * F8.34c · **Le due estremità della fila a 16 dp, in tutti e due i campi** (seguito della prova sul Tab S9 del
 * 30/11/2026). In «Messaggio», dopo aver scorso fino in fondo, fra l'ultima foto (quella di Eileen Collins) e il bordo del
 * vetro c'erano ~32 dp: i 16 del margine più i 16 vuoti che una foto tiene alla sua destra per il bersaglio della X
 * (F8.27c). In «Aria» l'ultimo allegato è il quaderno, che quel vuoto non ce l'ha, e lì erano già 16.
 *
 * Qui, da fermi, all'inizio e alla fine della fila: quello che **si vede** (la foto, il riquadro del file, il chip del
 * modello) sta a 16 dp dal bordo del vetro, nei nodi e, in chiaro, anche nei pixel della foto. Le catture della fine
 * della fila, in chiaro e in scuro, vanno in `build/reports/f8-34c/catture/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-xxhdpi",
  shadows = [ShadowFirstPagePdfRenderer::class, ShadowFirstPagePdfPage::class])
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
class F8p34cTrayEndsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/f8-34c")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Int) = repeat((ms + 15) / 16) { frame() }

  private fun open(scene: DynamicScene, dark: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val modals = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides modals) {
          Box(Modifier.fillMaxSize()) {
            DynamicElementsPage(onBack = {}, initial = scene)
            FluidGlassModalHost(modals, backdrop = null)
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    advance(900)
  }

  private val density: Float get() = compose.activity.resources.displayMetrics.density
  private fun dp(px: Float) = px / density
  private fun px(dp: Float) = (dp * density).roundToInt()

  /** L'unico nodo che si chiama esattamente [description] (non la sua X, «Togli …»). */
  private fun node(description: String): SemanticsNode =
    compose.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes()
      .single { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(description) }

  /** Il campo: il nodo che lo apre; i suoi lati sono quelli del vetro (`F8p34bTrayEdgeTest`). */
  private fun field(prompt: String): Rect =
    compose.onAllNodes(hasText(prompt) or hasContentDescription(prompt)).fetchSemanticsNodes()
      .first { SemanticsActions.OnClick in it.config && SemanticsActions.SetText !in it.config }.boundsInWindow

  /** La fila che scorre: lo scorrevole che contiene [label]. */
  private fun tray(label: String): SemanticsNode = compose.onAllNodes(
    SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange) and hasAnyDescendant(hasContentDescription(label)),
    useUnmergedTree = true,
  ).fetchSemanticsNodes().single()

  /** Scorre la fila fino a [fraction] della sua corsa (0 l'inizio, 1 la fine) e la lascia ferma. */
  private fun scrollTray(label: String, fraction: Float) {
    val node = tray(label)
    val range = node.config[SemanticsProperties.HorizontalScrollAxisRange]
    val by = range.maxValue() * fraction - range.value()
    compose.runOnUiThread { node.config[SemanticsActions.ScrollBy].action?.invoke(by, 0f) }
    advance(600)
    val now = tray(label).config[SemanticsProperties.HorizontalScrollAxisRange]
    assertEquals("la fila è ferma a ${fraction * 100}% della corsa", now.maxValue() * fraction, now.value(), 1f)
  }

  private fun clickAdd(description: String) {
    val add = compose.onAllNodes(hasContentDescription(description) and hasClickAction()).fetchSemanticsNodes().first()
    compose.runOnUiThread { add.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
  }

  /** I file delle scene si preparano in sottofondo: l'allegato si apre quando il suo file è pronto. */
  private fun waitUntilOpens(label: String) {
    fun opens() = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
      .any { it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf(label) }
    var tries = 0
    while (!opens() && tries++ < 200) {
      advance(32)
      Thread.sleep(25)
    }
    assertTrue("«$label» si apre (il suo file è pronto)", opens())
    repeat(10) { advance(32); Thread.sleep(25) }
    advance(600)
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val decor = window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = PixelCopy.ERROR_UNKNOWN
    compose.runOnIdle {
      PixelCopy.request(window, AndroidRect(0, 0, decor.width, decor.height), bitmap, { result = it },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun shot(name: String, dark: Boolean): Bitmap {
    val bitmap = capture()
    val height = px(340f).coerceAtMost(bitmap.height)
    val crop = Bitmap.createBitmap(bitmap, 0, bitmap.height - height, bitmap.width, height)
    File(out, "catture").mkdirs()
    File(out, "catture/$name-${if (dark) "scuro" else "chiaro"}.png").outputStream().use {
      crop.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    return bitmap
  }

  private fun channel(c: Int, shift: Int) = (c shr shift) and 0xFF
  private fun diff(a: Int, b: Int) = maxOf(abs(channel(a, 16) - channel(b, 16)), abs(channel(a, 8) - channel(b, 8)),
    abs(channel(a, 0) - channel(b, 0)))
  private fun Bitmap.at(x: Int, y: Int): Int = getPixel(x.coerceIn(0, width - 1), y.coerceIn(0, height - 1))

  /**
   * **Nei pixel**, quanti dp ci sono fra il bordo destro del vetro e quello della foto [photo], a metà della sua altezza
   * (sotto il cerchio della X): da 4 dp dentro il bordo (il vetro vuoto, dopo il filo del bordo) si va verso sinistra
   * finché il colore si stacca da quello del vetro.
   */
  private fun Bitmap.photoGapFromRight(glass: Rect, photo: Rect): Float {
    val y = (photo.top + photo.height * 0.6f).toInt()
    val start = glass.right.toInt() - px(4f)
    val ref = at(start, y)
    var x = start
    while (x > photo.left.toInt() && diff(at(x, y), ref) <= 40) x--
    return dp(glass.right - (x + 1))
  }

  // --- 1. «Messaggio»: la foto del razzo, il PDF e la foto di Eileen Collins ------------------------------------------

  private fun messageEnds(dark: Boolean) {
    open(DynamicScene.MessageComposer, dark)
    repeat(3) {
      clickAdd("Aggiungi un allegato")
      advance(900)
    }
    waitUntilOpens("Foto 1")
    waitUntilOpens("Foto 3")
    val glass = field("Messaggio")
    val range = tray("Foto 1").config[SemanticsProperties.HorizontalScrollAxisRange]
    assertTrue("i tre allegati non ci stanno e la fila scorre (${range.maxValue()} px)", range.maxValue() > 0f)
    // L'inizio della fila: la foto del razzo.
    scrollTray("Foto 1", 0f)
    val first = node("Foto 1").boundsInWindow
    val start = dp(first.left - glass.left)
    shot("messaggio-inizio-fila", dark)
    // La fine della fila: la foto di Eileen Collins, da ferma dopo aver scorso fino in fondo.
    scrollTray("Foto 1", 1f)
    val last = node("Foto 3").boundsInWindow
    val end = dp(glass.right - last.right)
    val screen = shot("messaggio-fine-fila", dark)
    val drawn = screen.photoGapFromRight(glass, last)
    println("F8.34c · «Messaggio» (${if (dark) "scuro" else "chiaro"}): vetro ${dp(glass.left)}–${dp(glass.right)} dp; " +
      "all'inizio la prima foto a $start dp dal bordo sinistro; alla fine l'ultima a $end dp dal bordo destro " +
      "(nei pixel $drawn); la corsa è di ${dp(range.maxValue())} dp")
    assertEquals("all'inizio della fila la prima foto sta a 16 dp dal bordo sinistro del vetro", 16f, start, 1f)
    assertEquals("alla fine della fila l'ultima foto sta a 16 dp dal bordo destro del vetro (non 32)", 16f, end, 1f)
    // Nei pixel solo in chiaro: sul vetro chiaro la foto si stacca netta; in scuro il casco nero sul vetro scuro no.
    if (!dark) assertEquals("nei pixel, alla fine l'ultima foto sta a 16 dp dal bordo destro", 16f, drawn, 1.5f)
  }

  @Test fun `in Messaggio le due estremita' della fila stanno a 16 dp dal vetro, in chiaro`() = messageEnds(dark = false)

  @Test fun `in Messaggio le due estremita' della fila stanno a 16 dp dal vetro, in scuro`() = messageEnds(dark = true)

  // --- 2. «Aria»: il chip del modello, la foto e il quaderno ---------------------------------------------------------

  private fun assistantEnds(dark: Boolean) {
    open(DynamicScene.AssistantComposer, dark)
    clickAdd("Aggiungi")
    advance(900)
    waitUntilOpens("Pianta del secondo piano")
    waitUntilOpens("Quaderno di campo")
    val glass = field("Scrivi un messaggio…")
    scrollTray("Pianta del secondo piano", 0f)
    val chip = compose.onAllNodes(hasText("Modello · Auto") and hasClickAction()).fetchSemanticsNodes().single().boundsInWindow
    val start = dp(chip.left - glass.left)
    shot("aria-inizio-fila", dark)
    scrollTray("Pianta del secondo piano", 1f)
    val last = node("Quaderno di campo").boundsInWindow
    val end = dp(glass.right - last.right)
    shot("aria-fine-fila", dark)
    println("F8.34c · «Aria» (${if (dark) "scuro" else "chiaro"}): all'inizio il chip del modello a $start dp dal bordo " +
      "sinistro; alla fine il quaderno a $end dp dal bordo destro")
    assertEquals("in «Aria» all'inizio della fila il chip del modello sta a 16 dp dal bordo sinistro", 16f, start, 1f)
    assertEquals("in «Aria» alla fine della fila il quaderno sta a 16 dp dal bordo destro", 16f, end, 1f)
  }

  @Test fun `in Aria le due estremita' della fila stanno a 16 dp dal vetro, in chiaro`() = assistantEnds(dark = false)

  @Test fun `in Aria le due estremita' della fila stanno a 16 dp dal vetro, in scuro`() = assistantEnds(dark = true)
}
