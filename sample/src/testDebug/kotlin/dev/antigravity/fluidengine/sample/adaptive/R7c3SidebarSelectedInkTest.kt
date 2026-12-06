package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
 * R7-C3 (review R7, W2 difetto 1) · Il nome della cartella scelta nella barra laterale si legge.
 *
 * La riga scelta di [FluidNavigationSidebar] stende un velo dell'accento al 14% e fino alla R7 scriveva il nome
 * nell'accento pieno (`primary`). In chiaro, con gli accenti luminosi (il Verde `#34C759` e l'Arancio `#FF9500` di
 * serie), il nome scelto stava sotto il 3:1: W2 l'ha misurato a 2,64:1 su una cattura di F8.81 (allora col verde
 * `#1F9E6E`), e i due colori fanno 2,2:1 anche sul bianco.
 *
 * Si misura sui pixel, come in F8.83: il fondo è la mediana del riquadro della riga scelta, l'inchiostro la media dei
 * pixel pieni del nome. Il nome deve fare almeno 4,5:1 (mezzo decimo di margine per la misura) coi quattro accenti di
 * serie, in chiaro e in scuro. Dalla F8.104 il nome è l'inchiostro delle altre righe e non più l'accento portato a
 * 4,5:1: la riga peggiore del vetro vero sopra un contenuto chiaro la prova `F8p104SelectedRowInkTest`.
 *
 * Con `R7C3_SIDEBAR_DIR` scrive le catture della riga.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1000dp-h700dp-xhdpi")
class R7c3SidebarSelectedInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("R7C3_SIDEBAR_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
  private var settings by mutableStateOf(EngineSettings())

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val groups = listOf(
    FluidSidebarGroup(
      "Tutte le caselle",
      listOf(
        FluidSidebarItem("arrivo", "In arrivo", FluidIcons.Inbox, detail = "12"),
        FluidSidebarItem("inviati", "Inviati", FluidIcons.Folder),
      ),
    ),
  )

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

  private fun scene() {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        FluidAdaptiveNavigation(
          zones, "posta", {},
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(groups, selectedKey = "arrivo", title = "Cartelle"),
          ),
        ) { Box(Modifier.fillMaxSize()) { Text("Pagina") } }
      }
    }
  }

  private class Reading(val tag: String, val accent: Color, val background: Color, val ink: Color) {
    val contrast get() = contrast(ink, background)
    override fun toString() = "$tag: accento ${hex(accent)}, fondo ${hex(background)}, nome ${hex(ink)} ${"%.2f".format(contrast)}:1"
  }

  private fun read(tag: String, accent: Color): Reading {
    val row = compose.onAllNodes(hasTestTag("fluid-sidebar-section-arrivo"), useUnmergedTree = true).fetchSemanticsNodes()
      .single().boundsInWindow
    val text = compose.onAllNodesWithText("In arrivo", useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInWindow }.first { row.contains(it.center) }
    val bitmap = capture(row)
    val all = IntArray(bitmap.width * bitmap.height)
    bitmap.getPixels(all, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    out?.let { dir ->
      dir.mkdirs()
      File(dir, "$tag.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    val width = bitmap.width
    bitmap.recycle()
    val median = intArrayOf(16, 8, 0).map { shift -> all.map { it shr shift and 0xff }.sorted()[all.size / 2] }
    val left = (text.left - row.left).roundToInt().coerceIn(0, width - 1)
    val right = (text.right - row.left).roundToInt().coerceIn(left + 1, width)
    val top = (text.top - row.top).roundToInt().coerceIn(0, all.size / width - 1)
    val bottom = (text.bottom - row.top).roundToInt().coerceIn(top + 1, all.size / width)
    val p = ArrayList<Int>()
    for (y in top until bottom) for (x in left until right) p += all[y * width + x]
    val distance = p.map { px -> intArrayOf(16, 8, 0).withIndex().sumOf { (i, shift) -> abs((px shr shift and 0xff) - median[i]) } }
    val threshold = distance.sorted()[(p.size * 0.95f).toInt().coerceAtMost(p.size - 1)]
    val far = p.indices.filter { distance[it] >= threshold && distance[it] > 30 }
    val mean = intArrayOf(16, 8, 0).map { shift -> far.sumOf { p[it] shr shift and 0xff }.toFloat() / far.size / 255f }
    return Reading(tag, accent, Color(median[0] / 255f, median[1] / 255f, median[2] / 255f), Color(mean[0], mean[1], mean[2]))
  }

  private val accents = mapOf(
    "fluid" to (Color(0xFF007AFF) to Color(0xFF0A84FF)),
    "ember" to (Color(0xFFFF9500) to Color(0xFFFF9F0A)),
    "jade" to (Color(0xFF34C759) to Color(0xFF30D158)),
    "iris" to (Color(0xFF504CC7) to Color(0xFF8A89E2)),
  )

  private fun rows(mode: ThemeMode): List<Reading> {
    scene()
    return accents.map { (name, colors) ->
      settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name)
      advance(900)
      read("barra-${mode.name.lowercase()}-$name", if (mode == ThemeMode.DARK) colors.second else colors.first)
    }
  }

  private fun assertLegible(rows: List<Reading>) {
    rows.forEach { println("R7c3SidebarInk $it") }
    val faint = rows.filter { it.contrast < 4.45f }
    assertTrue("il nome della cartella scelta sotto 4,5:1:\n" + faint.joinToString("\n"), faint.isEmpty())
    // F8.104 (M-108 di Pampa Mail): il nome scelto è l'inchiostro delle altre righe, non l'accento (che resta sulla
    // piastrella e sul velo): sopra un contenuto chiaro il vetro tiene a 4,5:1 solo l'inchiostro del tema. Fino alla F8.104
    // questa prova chiedeva il contrario (il nome della tinta dell'accento, R7-C3). Un grigio: i tre canali vicini.
    val tinted = rows.filter { r -> maxOf(r.ink.red, r.ink.green, r.ink.blue) - minOf(r.ink.red, r.ink.green, r.ink.blue) > 0.08f }
    assertTrue("il nome scelto è ancora nella tinta dell'accento:\n" + tinted.joinToString("\n"), tinted.isEmpty())
  }

  @Test fun `in chiaro il nome della cartella scelta fa 4,5 a 1 con ogni accento di serie`() = assertLegible(rows(ThemeMode.LIGHT))

  @Test fun `in scuro il nome della cartella scelta fa 4,5 a 1 con ogni accento di serie`() = assertLegible(rows(ThemeMode.DARK))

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
