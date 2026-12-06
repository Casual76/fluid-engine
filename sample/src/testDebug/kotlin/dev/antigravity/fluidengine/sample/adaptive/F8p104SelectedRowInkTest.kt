package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarRow
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarSection
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.currentGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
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
 * F8.104 (M-108 di Pampa Mail) · Il nome della voce scelta si legge a 4,5:1 anche quando il vetro sta sopra un contenuto
 * chiaro: nel pannello delle cartelle del telefono (`FluidDrawer` con `FluidSidebarRow`) e nella barra laterale del
 * tablet (`FluidNavigationSidebar`), coi quattro accenti di serie, in chiaro e in scuro.
 *
 * Robolectric non disegna il vetro vero: il pannello e la barra escono col vetro di riserva, quasi opaco. Per questo il
 * nome (l'inchiostro, la media dei pixel pieni delle lettere, come in R7-C3) si misura sui pixel, e il fondo si
 * **calcola**: è la riga peggiore che il vetro vero lascia sotto la voce scelta, il velo dell'accento al 14% sopra
 * - sullo scuro, il velo scuro dei grandi (`#36363C`) portato al soffitto di luma 0,40 (`GlassLiquidDarkCeiling`)
 *   sopra il **bianco** (una pagina bianca, un avatar chiaro): circa `#66666A`;
 * - sul chiaro, il velo chiaro (`#F5F5F7`) portato al pavimento di luma 0,55 sopra il **nero**: circa `#8C8C8D`.
 *
 * Il conto è rifatto qui, con i numeri del profilo di serie, perché la prova cada anche sulla base, dove la funzione
 * dell'engine (`sidebarWorstRowBody`) non c'è. Il nome deve fare almeno 4,5:1 (mezzo decimo di margine per la misura)
 * sia sulla riga calcolata sia sulla riga misurata (il vetro di riserva). Sulla base il telefono scriveva il nome
 * nell'accento pieno (Iris in scuro 1,7:1 sulla riga calcolata) e il tablet nell'accento portato a 4,5:1 sul grigio di
 * una pagina scura (Iris `#A7A9EB`, 2,4:1).
 *
 * Con `F8P104_DIR` scrive le catture delle righe.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1000dp-h700dp-xhdpi")
class F8p104SelectedRowInkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("F8P104_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }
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
        FluidSidebarItem("arrivo", "Posta in arrivo", FluidIcons.Inbox),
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

  /** Il pannello delle cartelle del telefono, aperto sopra una pagina bianca, come quello di Pampa Mail. */
  private fun phone() {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        val backdrop = currentGlassBackdrop()
        val state = rememberFluidDrawerState(initiallyOpen = true)
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().background(Color.White))
          FluidDrawer(state = state, backdrop = backdrop, paneTitle = "Cartelle") {
            item { FluidSidebarSection("Tutte le caselle") }
            item {
              FluidSidebarRow(
                label = "Posta in arrivo", selected = true, onClick = {}, modifier = Modifier.testTag(PhoneRow),
                icon = FluidIcons.Inbox, minHeight = FluidSidebarDefaults.ComfortableRowHeight,
              )
            }
            item {
              FluidSidebarRow(
                label = "Inviati", selected = false, onClick = {}, icon = FluidIcons.Folder,
                minHeight = FluidSidebarDefaults.ComfortableRowHeight,
              )
            }
          }
        }
      }
    }
  }

  /** La barra laterale del tablet con le zone e le cartelle (come quella di Pampa Mail), con una pagina bianca. */
  private fun tablet() {
    compose.setContent {
      FluidTheme(settings = settings, systemBars = false) {
        FluidAdaptiveNavigation(
          zones, "posta", {},
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(groups, selectedKey = "arrivo", title = "Cartelle"),
          ),
        ) { Box(Modifier.fillMaxSize().background(Color.White)) { Text("Pagina") } }
      }
    }
  }

  private class Reading(val tag: String, val dark: Boolean, val accent: Color, val measured: Color, val ink: Color) {
    val worst = worstRow(accent, dark)
    val onWorst get() = contrast(ink, worst)
    val onMeasured get() = contrast(ink, measured)
    override fun toString() = "$tag: accento ${hex(accent)}, nome ${hex(ink)}; riga calcolata ${hex(worst)} " +
      "${"%.2f".format(onWorst)}:1, riga misurata ${hex(measured)} ${"%.2f".format(onMeasured)}:1"
  }

  private fun read(tag: String, rowTag: String, dark: Boolean, accent: Color): Reading {
    val row = compose.onAllNodes(hasTestTag(rowTag), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    val text = compose.onAllNodesWithText("Posta in arrivo", useUnmergedTree = true).fetchSemanticsNodes()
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
    return Reading(tag, dark, accent, Color(median[0] / 255f, median[1] / 255f, median[2] / 255f), Color(mean[0], mean[1], mean[2]))
  }

  private val accents = mapOf(
    "fluid" to (Color(0xFF007AFF) to Color(0xFF0A84FF)),
    "ember" to (Color(0xFFFF9500) to Color(0xFFFF9F0A)),
    "jade" to (Color(0xFF34C759) to Color(0xFF30D158)),
    "iris" to (Color(0xFF504CC7) to Color(0xFF8A89E2)),
  )

  private fun rows(place: String, mode: ThemeMode, rowTag: String, scene: () -> Unit): List<Reading> {
    scene()
    val dark = mode == ThemeMode.DARK
    return accents.map { (name, colors) ->
      settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false, accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name)
      advance(900)
      read("$place-${mode.name.lowercase()}-$name", rowTag, dark, if (dark) colors.second else colors.first)
    }
  }

  private fun assertLegible(rows: List<Reading>) {
    rows.forEach { println("F8p104SelectedRowInk $it") }
    val faint = rows.filter { it.onWorst < 4.45f || it.onMeasured < 4.45f }
    assertTrue("il nome della voce scelta sotto 4,5:1:\n" + faint.joinToString("\n"), faint.isEmpty())
  }

  @Test @Config(qualifiers = "it-w400dp-h800dp-xhdpi")
  fun `telefono in scuro la voce scelta fa 4,5 a 1 sul vetro sopra il bianco`() =
    assertLegible(rows("pannello", ThemeMode.DARK, PhoneRow, ::phone))

  @Test @Config(qualifiers = "it-w400dp-h800dp-xhdpi")
  fun `telefono in chiaro la voce scelta fa 4,5 a 1 sul vetro sopra il nero`() =
    assertLegible(rows("pannello", ThemeMode.LIGHT, PhoneRow, ::phone))

  @Test fun `tablet in scuro la voce scelta fa 4,5 a 1 sul vetro sopra il bianco`() =
    assertLegible(rows("barra", ThemeMode.DARK, TabletRow, ::tablet))

  @Test fun `tablet in chiaro la voce scelta fa 4,5 a 1 sul vetro sopra il nero`() =
    assertLegible(rows("barra", ThemeMode.LIGHT, TabletRow, ::tablet))

  private companion object {
    const val PhoneRow = "f8p104-riga-scelta"
    const val TabletRow = "fluid-sidebar-section-arrivo"

    fun hex(c: Color) = "#%02X%02X%02X".format((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    fun linear(c: Float): Float = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

    fun luminance(c: Color): Float = 0.2126f * linear(c.red) + 0.7152f * linear(c.green) + 0.0722f * linear(c.blue)

    fun contrast(a: Color, b: Color): Float {
      val hi = maxOf(luminance(a), luminance(b)); val lo = minOf(luminance(a), luminance(b))
      return (hi + 0.05f) / (lo + 0.05f)
    }

    fun luma(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

    /** [top] all'alfa [alpha] sopra [bottom], sui valori sRGB codificati, come Android. */
    fun over(top: Color, alpha: Float, bottom: Color) = Color(
      top.red * alpha + bottom.red * (1f - alpha),
      top.green * alpha + bottom.green * (1f - alpha),
      top.blue * alpha + bottom.blue * (1f - alpha),
    )

    /** La riga peggiore del vetro vero del lato: vedi il commento della classe. */
    fun worstRow(accent: Color, dark: Boolean): Color {
      val body = if (dark) {
        val veil = Color(0xFF36363C)
        val alpha = maxOf(0xA1 / 255f, (1f - 0.40f) / (1f - luma(veil)))
        over(veil, alpha, Color.White)
      } else {
        val veil = Color(0xFFF5F5F7)
        val alpha = maxOf(0x75 / 255f, 0.55f / luma(veil))
        over(veil, alpha, Color.Black)
      }
      return over(accent, 0.14f, body)
    }
  }
}
