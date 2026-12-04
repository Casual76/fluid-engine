package dev.antigravity.fluidengine.sample.bottom

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.Gallery
import dev.antigravity.fluidengine.sample.GalleryMatrix
import dev.antigravity.fluidengine.sample.GalleryTools
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.hypot
import kotlin.math.pow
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
 * F8.83 · Alessio sul Tab S9 (2/12, galleria della R20 provvisoria): «la pillola non prendeva il colore dell'accento
 * dell'app».
 *
 * Si misura sui pixel il colore della scheda scelta (glifo e scritta dentro la bolla, a riposo, col vetro nuovo) in due
 * posti: un'app minima (`FluidTheme` con un accento + [FluidAdaptiveNavigation], come Pampa Mail) e la galleria vera
 * (`Gallery` con le impostazioni che la pagina «Impostazioni» cambia), in chiaro e in scuro, coi quattro accenti di serie.
 *
 * L'inchiostro è la media dei pixel più lontani dal fondo della bolla (il fondo è la mediana del riquadro della scheda):
 * i pixel pieni del glifo, non quelli sfumati del bordo. Si confronta con l'accento in Oklab: la **tinta** (l'angolo) e
 * la **saturazione** (il croma). Sulla base `base-r20i` il glifo era l'accento portato da `legibleInk` contro la pagina
 * peggiore (nera sotto la barra chiara, grigio chiaro sotto la scura): in scuro quasi bianco (croma sotto il 15%
 * dell'accento), in chiaro l'arancio e il verde a metà strada verso il nero (marrone e verde bottiglia).
 *
 * Con `F8P83_DIR` scrive le catture della barra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-xhdpi")
class F8p83PillAccentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("F8P83_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private var settings by mutableStateOf(EngineSettings())

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun capture(rect: Rect): Bitmap {
    val region = android.graphics.Rect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(),
      rect.bottom.roundToInt())
    val bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888)
    compose.runOnIdle {
      PixelCopy.request(compose.activity.window, region, bitmap, { assertEquals(PixelCopy.SUCCESS, it) },
        Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    return bitmap
  }

  private val density get() = compose.activity.resources.displayMetrics.density

  private val windowHeight get() = compose.activity.window.decorView.height.toFloat()

  /** La scheda della barra in basso che porta la scritta [label]: il nodo cliccabile nell'ultima fascia che la contiene. */
  private fun tab(label: String): Rect {
    val band = windowHeight - 140 * density
    val text = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }.first { it.width > 0f && it.top >= band }
    return compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }
      .filter { it.top >= band && it.width < 200 * density && it.contains(text.center) }
      .minBy { it.width * it.height }
  }

  private data class Ink(val color: Color, val background: Color)

  /** Il colore dei pixel pieni del glifo e della scritta nel riquadro [tab], e il fondo della bolla. */
  private fun ink(tab: Rect): Ink {
    val bitmap = capture(tab)
    val pixels = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    bitmap.recycle()
    fun channel(p: Int, shift: Int) = (p shr shift and 0xff)
    val median = intArrayOf(16, 8, 0).map { shift -> pixels.map { channel(it, shift) }.sorted()[pixels.size / 2] }
    val distance = pixels.map { p ->
      intArrayOf(16, 8, 0).withIndex().sumOf { (i, shift) -> abs(channel(p, shift) - median[i]) }
    }
    val threshold = distance.sorted()[(pixels.size * 0.95f).toInt()]
    val far = pixels.indices.filter { distance[it] >= threshold && distance[it] > 30 }
    val mean = intArrayOf(16, 8, 0).map { shift -> far.sumOf { channel(pixels[it], shift) }.toFloat() / far.size / 255f }
    return Ink(Color(mean[0], mean[1], mean[2]), Color(median[0] / 255f, median[1] / 255f, median[2] / 255f))
  }

  private fun save(name: String) {
    val dir = out ?: return
    dir.mkdirs()
    val view = compose.activity.window.decorView
    val bitmap = capture(Rect(0f, view.height - 140 * density, view.width.toFloat(), view.height.toFloat()))
    File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
  }

  private data class Row(val tag: String, val accent: Color, val ink: Ink) {
    val hueGap: Float get() = hueDistance(hue(ink.color), hue(accent))
    val chromaShare: Float get() = chroma(ink.color) / chroma(accent)
    override fun toString(): String = "$tag: accento ${hex(accent)}, scheda scelta ${hex(ink.color)} su ${hex(ink.background)}, " +
      "tinta a ${"%.0f".format(hueGap)}°, croma ${"%.0f".format(chromaShare * 100)}% dell'accento, contrasto col fondo " +
      "${"%.2f".format(contrast(ink.color, ink.background))}:1"
  }

  private val accents = listOf("fluid", "ember", "iris", "jade")

  private fun settingsFor(mode: ThemeMode, accent: String) = EngineSettings(
    themeMode = mode, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = accent,
  )

  private fun presetColor(name: String, dark: Boolean): Color =
    if (name == "iris") FluidDefaultBrand.resolve(dark)
    else fluidAccentPresetsOf(FluidLanguage.Italian).first { it.name == name }.resolve(dark)

  /** L'app minima: il tema con l'accento e la navigazione adattiva, su una pagina del colore di fondo del tema. */
  private fun appRows(mode: ThemeMode): List<Row> {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        FluidAdaptiveNavigation(
          listOf(FluidTabItem("posta", "Posta", FluidIcons.Home), FluidTabItem("album", "Album", FluidIcons.GridView),
            FluidTabItem("altro", "Altro", FluidIcons.Settings)),
          "posta", {},
        ) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) }
      }
    }
    return accents.map { accent ->
      settings = settingsFor(mode, accent)
      advance(900)
      val tag = "app-${mode.name.lowercase()}-$accent"
      save(tag)
      Row(tag, presetColor(accent, mode == ThemeMode.DARK), ink(tab("Posta")))
    }
  }

  /** La galleria vera, sulla scheda «Materiale»: l'accento lo cambiano le impostazioni, come fa la pagina «Impostazioni». */
  private fun galleryRows(mode: ThemeMode): List<Row> {
    compose.setContent {
      FluidTheme(settings = settings) {
        Gallery(settings = settings, onSettingsChange = { settings = it }, tools = GalleryTools(), matrix = remember { GalleryMatrix() })
      }
    }
    return accents.map { accent ->
      settings = settingsFor(mode, accent)
      advance(900)
      val tag = "galleria-${mode.name.lowercase()}-$accent"
      save(tag)
      Row(tag, presetColor(accent, mode == ThemeMode.DARK), ink(tab("Materiale")))
    }
  }

  /**
   * La scheda scelta è l'accento: la stessa tinta (entro 20°) e almeno i due terzi della sua saturazione. Sulla base in
   * scuro il croma era sotto il 15% (un bianco appena azzurrato), in chiaro l'arancio e il verde attorno al 45%.
   */
  private fun assertAccent(rows: List<Row>) {
    rows.forEach { println("F8.83 $it") }
    val wrong = rows.filter { it.hueGap > 20f || it.chromaShare < 0.66f }
    assertTrue("la scheda scelta non è l'accento:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun appChiaro() = assertAccent(appRows(ThemeMode.LIGHT))

  @Test fun appScuro() = assertAccent(appRows(ThemeMode.DARK))

  @Test fun galleriaChiaro() = assertAccent(galleryRows(ThemeMode.LIGHT))

  @Test fun galleriaScuro() = assertAccent(galleryRows(ThemeMode.DARK))

  private companion object {
    fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    /** (L, a, b) in Oklab. */
    fun oklab(c: Color): FloatArray {
      val r = linear(c.red); val g = linear(c.green); val b = linear(c.blue)
      val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * b)
      val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * b)
      val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * b)
      return floatArrayOf(
        0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s,
        1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s,
        0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s,
      )
    }

    fun chroma(c: Color): Float = oklab(c).let { hypot(it[1], it[2]) }

    fun hue(c: Color): Float = oklab(c).let { Math.toDegrees(atan2(it[2], it[1]).toDouble()).toFloat() }

    fun hueDistance(a: Float, b: Float): Float = abs(((a - b) % 360f + 540f) % 360f - 180f)

    fun luminance(c: Color): Float = 0.2126f * linear(c.red) + 0.7152f * linear(c.green) + 0.0722f * linear(c.blue)

    fun contrast(a: Color, b: Color): Float {
      val hi = maxOf(luminance(a), luminance(b)); val lo = minOf(luminance(a), luminance(b))
      return (hi + 0.05f) / (lo + 0.05f)
    }
  }
}
