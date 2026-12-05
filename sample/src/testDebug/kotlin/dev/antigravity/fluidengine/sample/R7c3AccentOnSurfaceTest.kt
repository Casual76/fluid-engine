package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidAccentLabel
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard
import dev.antigravity.fluidengine.ui.theme.FluidSectionTitle
import dev.antigravity.fluidengine.ui.theme.FluidStatChip
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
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
 * R7-C3 (M-107 di Pampa Mail) · Il testo in accento sulle superfici rialzate si legge.
 *
 * Mail ha misurato sulla R28 il primario Iris in scuro (`#8A89E2`) su `surfaceContainerHighest` a 4,04:1, sotto il 4,5:1
 * del testo. Nell'engine nessun componente scrive di suo in accento su quella superficie; ci arriva il testo in accento
 * dentro una [FluidEditorialCard] a cui l'app passa `surfaceContainerHighest`, e un passo sotto, su
 * `surfaceContainerHigh` (il fondo di serie della card e del chip), il Blu in scuro fa 3,9:1. In chiaro il Blu sta fra
 * 3,1 e 3,4:1, l'Arancio e il Verde sotto 2:1 su tutte e due.
 *
 * Si misura sui pixel: il fondo è la mediana del riquadro (la card o il chip), l'inchiostro la media dei pixel pieni
 * della scritta. Deve fare almeno 4,5:1 (mezzo decimo di margine per la misura) coi quattro accenti di serie, restare
 * della tinta dell'accento e restare l'accento tal quale dove l'accento ci arriva già. E lo schema non cambia:
 * `primary` resta il colore scelto (Iris `#504CC7` / `#8A89E2`, i preset come sono).
 *
 * Con `R7C3_ACCENT_DIR` scrive le catture.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class R7c3AccentOnSurfaceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("R7C3_ACCENT_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private var settings by mutableStateOf(EngineSettings())
  private var primaryInTheme = Color.Unspecified

  @Before fun start() {
    compose.mainClock.autoAdvance = false
  }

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

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        primaryInTheme = MaterialTheme.colorScheme.primary
        Column(
          Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          // Il caso di Mail: l'app stende `surfaceContainerHighest` e dentro c'è testo in accento dell'engine.
          FluidEditorialCard(Modifier.testTag("highest"), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
            FluidAccentLabel("In evidenza")
          }
          // Il fondo di serie della card, `surfaceContainerHigh`, con l'occhiello di un titolo.
          FluidEditorialCard(Modifier.testTag("high")) { FluidSectionTitle(eyebrow = "Oggi", title = "Riepilogo") }
          FluidStatChip(label = "Bozze", value = "12", modifier = Modifier.testTag("chip"))
        }
      }
    }
  }

  private class Reading(val tag: String, val accent: Color, val background: Color, val ink: Color) {
    val contrast get() = contrast(ink, background)
    val accentContrast get() = contrast(accent, background)
    override fun toString() = "$tag: accento ${hex(accent)} ${"%.2f".format(accentContrast)}:1, fondo ${hex(background)}, " +
      "scritta ${hex(ink)} ${"%.2f".format(contrast)}:1"
  }

  private fun read(tag: String, region: String, text: String, accent: Color): Reading {
    val box = compose.onAllNodes(hasTestTag(region), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    val label = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }.first { box.contains(it.center) }
    val bitmap = capture(box)
    val all = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(all, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    out?.let { dir ->
      dir.mkdirs()
      File(dir, "$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    val width = bitmap.width
    bitmap.recycle()
    val median = intArrayOf(16, 8, 0).map { shift -> all.map { it shr shift and 0xff }.sorted()[all.size / 2] }
    val left = (label.left - box.left).roundToInt().coerceIn(0, width - 1)
    val right = (label.right - box.left).roundToInt().coerceIn(left + 1, width)
    val top = (label.top - box.top).roundToInt().coerceIn(0, all.size / width - 1)
    val bottom = (label.bottom - box.top).roundToInt().coerceIn(top + 1, all.size / width)
    val p = ArrayList<Int>()
    for (y in top until bottom) for (x in left until right) p += all[y * width + x]
    val distance = p.map { px -> intArrayOf(16, 8, 0).withIndex().sumOf { (i, shift) -> abs((px shr shift and 0xff) - median[i]) } }
    val threshold = distance.sorted()[(p.size * 0.95f).toInt().coerceAtMost(p.size - 1)]
    val far = p.indices.filter { distance[it] >= threshold && distance[it] > 30 }
    val mean = intArrayOf(16, 8, 0).map { shift -> far.sumOf { p[it] shr shift and 0xff }.toFloat() / far.size / 255f }
    return Reading(tag, accent, Color(median[0] / 255f, median[1] / 255f, median[2] / 255f), Color(mean[0], mean[1], mean[2]))
  }

  private val accents = mapOf(
    "iris" to (Color(0xFF504CC7) to Color(0xFF8A89E2)),
    "fluid" to (Color(0xFF007AFF) to Color(0xFF0A84FF)),
    "ember" to (Color(0xFFFF9500) to Color(0xFFFF9F0A)),
    "jade" to (Color(0xFF34C759) to Color(0xFF30D158)),
  )

  private fun readings(mode: ThemeMode): List<Reading> {
    scene()
    val side = mode.name.lowercase()
    return accents.flatMap { (name, colors) ->
      settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name)
      advance(900)
      val accent = if (mode == ThemeMode.DARK) colors.second else colors.first
      // Lo schema non cambia: il primario è il colore scelto.
      assertEquals("il primario di $name in $side", accent.toArgb(), primaryInTheme.toArgb())
      listOf(
        read("card-highest-$side-$name", "highest", "IN EVIDENZA", accent),
        read("card-high-$side-$name", "high", "OGGI", accent),
        read("chip-$side-$name", "chip", "BOZZE", accent),
      )
    }
  }

  private fun assertLegible(rows: List<Reading>) {
    rows.forEach { println("R7c3AccentOnSurface $it") }
    val faint = rows.filter { it.contrast < 4.45f }
    assertTrue("testo in accento sotto 4,5:1 sulla sua superficie:\n" + faint.joinToString("\n"), faint.isEmpty())
    // La tinta resta: il canale più forte è quello dell'accento.
    val grey = rows.filter { r ->
      val a = floatArrayOf(r.accent.red, r.accent.green, r.accent.blue)
      val i = floatArrayOf(r.ink.red, r.ink.green, r.ink.blue)
      a.indices.maxBy { a[it] } != i.indices.maxBy { i[it] }
    }
    assertTrue("il testo ha perso la tinta dell'accento:\n" + grey.joinToString("\n"), grey.isEmpty())
    // Solo dove serve: un accento che sulla superficie fa già 4,5:1 (con margine) resta com'è, entro la misura.
    val moved = rows.filter { r ->
      r.accentContrast >= 4.6f && maxOf(abs(r.accent.red - r.ink.red), abs(r.accent.green - r.ink.green), abs(r.accent.blue - r.ink.blue)) > 10 / 255f
    }
    assertTrue("un accento che si leggeva già è stato cambiato:\n" + moved.joinToString("\n"), moved.isEmpty())
  }

  @Test fun `in scuro il testo in accento si legge su surfaceContainerHighest e surfaceContainerHigh`() =
    assertLegible(readings(ThemeMode.DARK))

  @Test fun `in chiaro il testo in accento si legge su surfaceContainerHighest e surfaceContainerHigh`() =
    assertLegible(readings(ThemeMode.LIGHT))

  private companion object {
    fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    fun luminance(c: Color): Float = 0.2126f * linear(c.red) + 0.7152f * linear(c.green) + 0.0722f * linear(c.blue)

    fun contrast(a: Color, b: Color): Float {
      val hi = maxOf(luminance(a), luminance(b)); val lo = minOf(luminance(a), luminance(b))
      return (hi + 0.05f) / (lo + 0.05f)
    }
  }
}
