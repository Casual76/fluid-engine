package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Animation
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.GridView
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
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
 * M5b · Il primo fotogramma della piega della tab bar (vetro nuovo), fotografato.
 *
 * Sul Tab S9 (M5, `tablet.md`, punto 5; tavola `5-piega-inizio-grezzi.jpg`) all'inizio di **ogni** piega c'è un
 * fotogramma (9–25 ms) con la capsula larga e **solo la casetta al centro**, poi la barra intera, e solo dopo la piega.
 * Il viaggio del piano parte un fotogramma dopo il cambio di posa; in quel fotogramma la barra ripiegata è già composta
 * (la casetta) ma il vetro è ancora quello aperto, e l'inchiostro in volo (le cinque icone e le scritte che si stringono)
 * non c'è ancora. Qui si fotografa proprio quel fotogramma (il palco, che sotto Robolectric non si disegna, non è ancora
 * partito) e si contano i pixel d'inchiostro della barra rispetto al riposo: nel primo fotogramma della piega devono essere
 * quelli della barra intera, come nel primo fotogramma del viaggio.
 *
 * Con `M5B_DIR` scrive la banda in basso del riposo, del fotogramma prima e del primo della piega.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class M5bFoldFlashTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("M5B_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "lampo-della-piega") }
  private lateinit var view: View
  private lateinit var connection: FluidFloatingTabBarScrollConnection
  private val flat = Color(0xFFDDDDDD)

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun scene() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          connection = scroll
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize().background(flat).glassBackdropSource(page)) {
              items(400) { Box(Modifier.fillMaxWidth().height(56.dp).background(flat)) }
            }
            Box(
              Modifier.align(Alignment.BottomCenter).padding(
                horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
                vertical = FluidFloatingTabBarDefaults.BottomMargin,
              ),
            ) {
              FluidFloatingTabBar(selectedTabKey = "materiale", scrollConnection = scroll, backdrop = page) {
                listOf(
                  Triple("materiale", "Materiale", FluidIcons.Filled.Home),
                  Triple("fisica", "Fisica", FluidIcons.Filled.Animation),
                  Triple("controlli", "Controlli", FluidIcons.Filled.GridView),
                  Triple("chrome", "Chrome", FluidIcons.Filled.AutoAwesome),
                  Triple("impostazioni", "Impostazioni", FluidIcons.Settings),
                ).forEach { (key, label, icon) ->
                  tab(key = key, title = { Text(label) }, icon = { FluidIcon(imageVector = icon, contentDescription = null) }, onClick = {})
                }
              }
            }
          }
        }
      }
    }
    repeat(60) { frame() }
  }

  /** I tasti della barra aperta: l'unione dei nodi cliccabili nella banda in basso (150 dp). */
  private fun bar(): Rect {
    val top = view.height - 150f * view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= top && it.width > 0f }
    return Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  /**
   * I pixel d'inchiostro nel riquadro [r] della barra aperta: quelli che si staccano dal colore più comune della fascia (il
   * vetro) di più di 150 livelli sommati sui tre canali. Le icone e le scritte (scure, la scelta d'accento); il vetro, il
   * suo bordo e la bolla no.
   */
  private fun ink(bitmap: Bitmap, r: Rect): Int {
    val left = r.left.toInt().coerceAtLeast(0)
    val top = r.top.toInt().coerceAtLeast(0)
    val w = (r.width.toInt()).coerceAtMost(bitmap.width - left)
    val h = (r.height.toInt()).coerceAtMost(bitmap.height - top)
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, left, top, w, h)
    val common = pixels.groupBy { it and 0xF0F0F0 }.maxBy { it.value.size }.value.first()
    val cr = (common shr 16) and 0xFF
    val cg = (common shr 8) and 0xFF
    val cb = common and 0xFF
    return pixels.count { c -> abs(((c shr 16) and 0xFF) - cr) + abs(((c shr 8) and 0xFF) - cg) + abs((c and 0xFF) - cb) > 150 }
  }

  private fun save(name: String, bitmap: Bitmap) {
    val dir = out ?: return
    val density = view.resources.displayMetrics.density
    val band = (view.height - 150 * density).toInt()
    val file = File(dir, "$name.png")
    file.parentFile?.mkdirs()
    file.outputStream().use { Bitmap.createBitmap(bitmap, 0, band, bitmap.width, bitmap.height - band).compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /**
   * La piega fotografata nel suo primo fotogramma: [fold] la fa partire (dallo scorrimento o dal comando), e il primo
   * fotogramma con la barra ripiegata e il viaggio non ancora partito si confronta col riposo.
   */
  private fun firstFoldFrame(case: String, fold: (Int) -> Unit) {
    scene()
    val r = bar()
    val rest = window()
    val atRest = ink(rest, r)
    save("$case-riposo", rest)
    assertTrue("$case: la barra aperta ha l'inchiostro delle cinque schede ($atRest pixel)", atRest > 400)
    var step = 0
    var previous: Bitmap? = null
    val journeys = FluidGlassContainerDiagnostics.totalJourneys
    // Il fotogramma del cambio di posa è quello alla fine del quale la barra è ripiegata: la posa cambia o prima del
    // fotogramma (il comando) o nel suo scorrimento, che gira prima della composizione. Il piano fa il suo passo al
    // fotogramma dopo.
    while (step < 40) {
      fold(step++)
      frame()
      if (connection.isInline) break
      previous?.recycle()
      previous = window()
    }
    assertTrue("$case: la barra si ripiega", connection.isInline)
    previous?.let { save("$case-prima", it) }
    assertEquals("$case: il viaggio del piano non è ancora partito (si fotografa il fotogramma prima del palco)",
      journeys, FluidGlassContainerDiagnostics.totalJourneys)
    val first = window()
    save("$case-primo-della-piega", first)
    val atFold = ink(first, r)
    val line = "$case: inchiostro della barra a riposo $atRest pixel, nel primo fotogramma della piega $atFold " +
      "(%.0f%%)".format(100f * atFold / atRest)
    println("M5bFoldFlash $line")
    out?.let { File(it, "$case.txt").apply { parentFile?.mkdirs() }.writeText(line + "\n") }
    // Nessun altro fotogramma: dal prossimo c'è il palco, che sotto Robolectric non si fotografa.
    assertTrue("$line: nel primo fotogramma della piega la barra perde le sue schede (il lampo con la sola casetta)",
      atFold >= atRest * 0.6f)
  }

  @Test fun `il primo fotogramma della piega col comando ha ancora la barra intera`() =
    firstFoldFrame("comando") { if (it == 0) compose.runOnUiThread { connection.inline() } }

  @Test fun `il primo fotogramma della piega allo scorrimento ha ancora la barra intera`() {
    lateinit var finger: MaterialFinger
    var at = Offset.Zero
    firstFoldFrame("scorrimento") { step ->
      val density = view.resources.displayMetrics.density
      if (step == 0) {
        finger = MaterialFinger(view)
        at = Offset(view.width / 2f, view.height * 0.55f)
        finger.down(at)
      } else {
        at = Offset(at.x, at.y - 10f * density)
        finger.move(at)
      }
    }
  }
}
