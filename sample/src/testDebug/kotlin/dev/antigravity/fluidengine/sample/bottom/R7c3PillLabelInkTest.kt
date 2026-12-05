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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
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
 * R7-C3 (review R7, W3 difetto 2) · La scritta della scheda scelta è testo.
 *
 * Dalla F8.83 la scheda scelta della pillola è l'accento dell'app, portato verso il nero o il bianco solo quanto serve per
 * 3:1 sulla bolla: è la misura di un glifo. Ma lo stesso inchiostro andava anche alla scritta (11 sp), che è testo: con il
 * Verde, l'Arancio e il Blu in chiaro la scritta scelta stava a circa 3:1 sulla bolla (W3 l'ha misurata sulle catture di
 * F8.83: 3,07–3,08:1), e il Blu in scuro sotto 4,5:1.
 *
 * Qui si misurano sui pixel, separati, la **scritta** (i pixel pieni nel riquadro del testo) e l'**icona** (i pixel pieni
 * sopra la scritta), contro il fondo della bolla (la mediana del riquadro della scheda), a riposo e con la bolla premuta.
 * La scritta deve fare almeno 4,5:1 (con mezzo decimo di margine per la misura sui pixel); l'icona resta l'accento della
 * F8.83: stessa tinta, almeno i due terzi del croma, 3:1.
 *
 * Con `R7C3_PILL_DIR` scrive le catture della barra.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-xhdpi")
class R7c3PillLabelInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("R7C3_PILL_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private var settings by mutableStateOf(EngineSettings())
  private lateinit var finger: MaterialFinger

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

  /** Il testo [label] nella barra in basso, e la scheda (il nodo cliccabile più piccolo che lo contiene). */
  private fun tab(label: String): Pair<Rect, Rect> {
    val band = windowHeight - 140 * density
    val text = compose.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }.first { it.width > 0f && it.top >= band }
    val tab = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }
      .filter { it.top >= band && it.width < 200 * density && it.contains(text.center) }
      .minBy { it.width * it.height }
    return tab to text
  }

  private class Pixels(val width: Int, val height: Int, val argb: IntArray)

  private fun pixels(rect: Rect): Pixels {
    val bitmap = capture(rect)
    val argb = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(argb, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return Pixels(bitmap.width, bitmap.height, argb).also { bitmap.recycle() }
  }

  /** La mediana dei canali: il fondo della bolla. */
  private fun median(p: IntArray): Color {
    val c = intArrayOf(16, 8, 0).map { shift -> p.map { it shr shift and 0xff }.sorted()[p.size / 2] / 255f }
    return Color(c[0], c[1], c[2])
  }

  /** La media dei pixel più lontani da [background] (il 5% più lontano, e almeno 30 livelli): i pixel pieni. */
  private fun ink(p: List<Int>, background: Color): Color {
    val bg = intArrayOf((background.red * 255).roundToInt(), (background.green * 255).roundToInt(), (background.blue * 255).roundToInt())
    val distance = p.map { px -> intArrayOf(16, 8, 0).withIndex().sumOf { (i, shift) -> abs((px shr shift and 0xff) - bg[i]) } }
    val threshold = distance.sorted()[(p.size * 0.95f).toInt().coerceAtMost(p.size - 1)]
    val far = p.indices.filter { distance[it] >= threshold && distance[it] > 30 }
    val mean = intArrayOf(16, 8, 0).map { shift -> far.sumOf { p[it] shr shift and 0xff }.toFloat() / far.size / 255f }
    return Color(mean[0], mean[1], mean[2])
  }

  private class Reading(val tag: String, val accent: Color, val background: Color, val label: Color, val icon: Color) {
    val labelContrast get() = contrast(label, background)
    val iconContrast get() = contrast(icon, background)
    override fun toString() = "$tag: accento ${hex(accent)}, bolla ${hex(background)}, scritta ${hex(label)} " +
      "${"%.2f".format(labelContrast)}:1, icona ${hex(icon)} ${"%.2f".format(iconContrast)}:1 " +
      "(tinta a ${"%.0f".format(hueDistance(hue(icon), hue(accent)))}°, croma ${"%.0f".format(chroma(icon) / chroma(accent) * 100)}%)"
  }

  /** La scheda [label]: scritta e icona separate, contro il fondo della bolla. */
  private fun read(tag: String, accent: Color, label: String): Reading {
    val (tab, text) = tab(label)
    val all = pixels(tab)
    val background = median(all.argb)
    // La scritta: il suo riquadro, meno un dp in alto (la colonna dà alla scritta 2 dp sotto il fondo dell'icona).
    val textTop = ((text.top + density) - tab.top).roundToInt().coerceIn(0, all.height - 1)
    val textBottom = (text.bottom - tab.top).roundToInt().coerceIn(textTop + 1, all.height)
    val textLeft = (text.left - tab.left).roundToInt().coerceIn(0, all.width - 1)
    val textRight = (text.right - tab.left).roundToInt().coerceIn(textLeft + 1, all.width)
    val labelPixels = ArrayList<Int>()
    for (y in textTop until textBottom) for (x in textLeft until textRight) labelPixels += all.argb[y * all.width + x]
    // L'icona: sopra la scritta, un dp di distanza.
    val iconBottom = ((text.top - density) - tab.top).roundToInt().coerceIn(1, all.height)
    val iconPixels = ArrayList<Int>()
    for (y in 0 until iconBottom) for (x in 0 until all.width) iconPixels += all.argb[y * all.width + x]
    out?.let { dir ->
      dir.mkdirs()
      val view = compose.activity.window.decorView
      val bitmap = capture(Rect(0f, view.height - 140 * density, view.width.toFloat(), view.height.toFloat()))
      File(dir, "$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
      bitmap.recycle()
    }
    return Reading(tag, accent, background, ink(labelPixels, background), ink(iconPixels, background))
  }

  private val accents = listOf("fluid", "ember", "iris", "jade")

  private fun settingsFor(mode: ThemeMode, accent: String) = EngineSettings(
    themeMode = mode, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = accent,
  )

  private fun presetColor(name: String, dark: Boolean): Color =
    if (name == "iris") FluidDefaultBrand.resolve(dark)
    else fluidAccentPresetsOf(FluidLanguage.Italian).first { it.name == name }.resolve(dark)

  /** L'app minima di F8.83: il tema con l'accento e la navigazione adattiva (la pillola), su una pagina di fondo. */
  private fun app() {
    compose.setContent {
      finger = MaterialFinger(LocalView.current)
      FluidTheme(settings = settings, systemBars = false) {
        FluidAdaptiveNavigation(
          listOf(FluidTabItem("posta", "Posta", FluidIcons.Home), FluidTabItem("album", "Album", FluidIcons.GridView),
            FluidTabItem("altro", "Altro", FluidIcons.Settings)),
          "posta", {},
        ) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) }
      }
    }
  }

  private fun rest(mode: ThemeMode): List<Reading> {
    app()
    return accents.map { accent ->
      settings = settingsFor(mode, accent)
      advance(900)
      read("riposo-${mode.name.lowercase()}-$accent", presetColor(accent, mode == ThemeMode.DARK), "Posta")
    }
  }

  private fun assertText(rows: List<Reading>) {
    rows.forEach { println("R7c3PillLabel $it") }
    val faint = rows.filter { it.labelContrast < 4.45f }
    assertTrue("la scritta della scheda scelta sotto 4,5:1:\n" + faint.joinToString("\n"), faint.isEmpty())
  }

  /** L'icona resta l'accento della F8.83 (tinta entro 20°, due terzi del croma) e regge 3:1. */
  private fun assertGlyph(rows: List<Reading>) {
    val wrong = rows.filter {
      hueDistance(hue(it.icon), hue(it.accent)) > 20f || chroma(it.icon) < chroma(it.accent) * 0.66f || it.iconContrast < 2.9f
    }
    assertTrue("l'icona della scheda scelta non è più l'accento della F8.83:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `a riposo in chiaro la scritta scelta fa 4,5 a 1 e l'icona resta l'accento`() {
    val rows = rest(ThemeMode.LIGHT)
    assertText(rows)
    assertGlyph(rows)
  }

  @Test fun `a riposo in scuro la scritta scelta fa 4,5 a 1 e l'icona resta l'accento`() {
    val rows = rest(ThemeMode.DARK)
    assertText(rows)
    assertGlyph(rows)
  }

  /** Premuta (il dito fermo sulla bolla, la lente piena): la scritta la porta la riga nascosta, e deve reggere lo stesso. */
  @Test fun `premuta in chiaro la scritta scelta fa 4,5 a 1`() {
    app()
    val rows = listOf("ember", "jade", "fluid").map { accent ->
      settings = settingsFor(ThemeMode.LIGHT, accent)
      advance(900)
      val (tab, _) = tab("Posta")
      finger.down(tab.center)
      advance(450)
      val reading = read("premuta-chiaro-$accent", presetColor(accent, false), "Posta")
      finger.up(tab.center)
      advance(600)
      reading
    }
    assertText(rows)
  }

  private companion object {
    fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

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
