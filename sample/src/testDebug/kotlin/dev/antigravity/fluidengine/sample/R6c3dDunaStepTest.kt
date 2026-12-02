@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidScrollEdgeShade
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageBarBackdropTrace
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import java.util.Locale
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
 * R6-C3d · Lo scalino del gruppo dei tasti chiudendo «Duna» al buio (Tab S9, R13, `sessioni/unione-r13/tablet/tablet.md`,
 * punto 1): dopo R6-C3c il lampo tardivo non c'è più, ma a circa +300 ms la capsula del gruppo «Archivia · Sposta ·
 * Elimina» passa da 94 a 63 livelli e la fascia sotto da 104 a 73 **fra due vsync** (fotogrammi originali a 291,7 e
 * 299,9 ms). È la decisione della barra che ospita i tasti: nata senza misura all'inizio della chiusura (il fondale di
 * transizione), mostrava ai tasti l'aspetto del tema finché la sua sonda non leggeva, e la prima misura entrava in un
 * fotogramma. Lo stesso scalino viene quando la decisione della griglia, nata dalla memoria (R6-C3c), prende il posto di
 * quella della transizione che non ha ancora letto (al PC la sonda della transizione non legge mai durante la chiusura) o
 * che ha la misura ancora in entrata.
 *
 * **Cosa guarda la prova.** Come in `R6c3cDunaFlashTest` il vetro nuovo è scelto ma non si disegna, e la sonda legge la
 * miniatura vera coi tempi del lettore del Tab S9. A ogni fotogramma la prova fa quello che fanno i tasti ospitati quando si
 * disegnano: chiede alla decisione della barra il suo materiale (`fill`, che per la decisione è anche «mi hanno visto») e ne
 * fa la ricetta di un tasto; ne legge la luce del corpo sopra lo sfondo della griglia. Dalla decisione della transizione a
 * quella della griglia, fino alla fine, la luce non deve cambiare di più di 6 livelli in un fotogramma da 16 ms (la misura
 * che entra in ~300 ms ne cambia al più ~4,5); prima cambiava di ~30 nel fotogramma del cambio. La prova della prima
 * lettura tardiva di una sola decisione, a 120 Hz, è `R6c3dFirstReadingTest` (engine-ui).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class R6c3dDunaStepTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var nav: NavHostController
  private lateinit var pages: FluidPageHostState
  private lateinit var root: View
  private var shade: FluidScrollEdgeShade? = null
  private val statusBarPx = 48

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    // Il vetro nuovo, come in `M5bTabSwitchGlassTest`: senza, la barra non ha la striscia né la sua decisione.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidPageBarBackdropTrace.onShade = { shade = it }
    // La sonda legge la miniatura vera (come `F7p33fStatusBarTest`), coi tempi del lettore del Tab S9 col RenderThread
    // occupato: 266 ms, il tetto di 250 ms più un fotogramma.
    FluidGlassProbeDiagnostics.resetForTesting()
    // R6-C3d: al PC le miniature della griglia non si caricano e la striscia legge un fondo scuro uniforme (luma 0,058),
    // senza la parte chiara delle foto: la misura non cambia il velo e lo scalino non c'è. La sonda legge allora una griglia
    // finta con la parte chiara del tablet (sotto la barra, nella R13, lo sfondo sta a luma ~0,30 con le miniature chiare).
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = { _ -> gridThumbnail() }
    FluidGlassProbeDiagnostics.thumbnailDelayMillisForTesting = 266L
  }

  @After fun stop() {
    FluidPageBarBackdropTrace.onShade = null
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false) }) {
        root = LocalView.current
        val controller = rememberFluidNavController()
        nav = controller
        val state = rememberFluidPageHostState()
        pages = state
        CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Liquid) {
          ZoomDemo(navController = controller, state = state)
        }
      }
    }
    compose.waitForIdle()
    compose.runOnUiThread {
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(root, insets)
    }
    compose.waitForIdle()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  /** Un disegno della finestra (`PixelCopy`) a riposo: in Robolectric la sonda legge solo dopo un disegno. */
  private fun draw() {
    val decor = compose.activity.window.decorView
    val bitmap = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      android.view.PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap,
        { result = it }, android.os.Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue("PixelCopy", result == android.view.PixelCopy.SUCCESS)
  }

  /** La griglia finta: un fondo scuro (10) con quadretti chiari (170) di 4 pixel, uguale in ogni parte della striscia. */
  private fun gridThumbnail(): ByteArray {
    val side = 64
    return ByteArray(side * side * 4).also { rgba ->
      for (y in 0 until side) for (x in 0 until side) {
        val v = (if ((x / 4 + y / 4) % 2 == 0) 10 else 170).toByte()
        val i = (y * side + x) * 4
        rgba[i] = v
        rgba[i + 1] = v
        rgba[i + 2] = v
        rgba[i + 3] = 255.toByte()
      }
    }
  }

  /** La miniatura della sonda (un `GraphicsLayer` già registrato), resa come la rende il lettore della finestra. */
  private fun renderThumbnail(layer: GraphicsLayer): ByteArray? {
    val side = 64
    val node = RenderNode("sonda").apply { setPosition(0, 0, side, side) }
    val canvas = node.beginRecording()
    try {
      CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(canvas),
        Size(side.toFloat(), side.toFloat())) { drawLayer(layer) }
    } finally {
      node.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    val hardware = render.invoke(null, node, side, side) as? Bitmap ?: return null
    val bitmap = hardware.copy(Bitmap.Config.ARGB_8888, false) ?: return null
    val pixels = IntArray(side * side)
    bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
    return ByteArray(side * side * 4).also { rgba ->
      for (i in pixels.indices) {
        val c = pixels[i]
        rgba[i * 4] = (c shr 16).toByte()
        rgba[i * 4 + 1] = (c shr 8).toByte()
        rgba[i * 4 + 2] = c.toByte()
        rgba[i * 4 + 3] = (c ushr 24).toByte()
      }
    }
  }

  private class Row(val step: Int, val ms: Long, val moving: Boolean, val host: Int?, val measured: Boolean?, val share: Float,
    val body: Float)

  private val material = GlassAdaptiveMaterial()
  private val recipe = GlassRecipe()
  private val side = GlassRecipe()

  /** Lo sfondo della griglia sotto la striscia, per la luce del corpo: quello letto a riposo (vedi la prova). */
  private var backdrop = 0.3f

  /**
   * Ciò che vedono i tasti ospitati adesso: il materiale della decisione della barra (`within.fill(out)`, come in
   * `glassSurface`) e la luce del corpo di un tasto sul tema scuro, dal velo della ricetta sopra lo sfondo.
   */
  private fun look(): Row? {
    val host = shade?.host ?: return null
    val m = host.fill(material)
    val r = glassRecipe(GlassRole.Interactive, 44f, 44f, darkSide = true, adaptive = m, out = recipe, scratch = side)
    val v = r.veilColor
    val veil = 0.2126f * v.red + 0.7152f * v.green + 0.0722f * v.blue
    val share = if (!m.measured) 0f else shareOf(m)
    return Row(0, 0, false, System.identityHashCode(host), host.appearance.isMeasured, share,
      (veil * v.alpha + backdrop * (1f - v.alpha)) * 255f)
  }

  /** La parte della misura che entra, se il campo c'è (da R6-C3d); uno prima. Solo per la tavola. */
  private fun shareOf(m: GlassAdaptiveMaterial): Float =
    runCatching { GlassAdaptiveMaterial::class.java.getMethod("getMeasureShare").invoke(m) as Float }.getOrDefault(1f)

  @Test fun `chiudendo Duna al buio i tasti della barra non cambiano aspetto in un fotogramma`() {
    show()
    compose.mainClock.autoAdvance = false
    repeat(20) { frame() }
    // A riposo sulla griglia: qualche disegno, perché in Robolectric la sonda legge solo dopo un disegno.
    repeat(12) { frame(); draw() }
    repeat(40) { frame() }
    val restHost = shade?.host ?: error("la barra non ha la decisione della striscia (vetro nuovo, tema scuro)")
    assertTrue("a riposo sulla griglia la decisione della barra è misurata", restHost.appearance.isMeasured)
    backdrop = restHost.appearance.backdropLuminance.takeIf { it.isFinite() } ?: backdrop
    val rest = look() ?: error("niente decisione")

    // Apre «Duna» col tocco e aspetta che sia ferma; i tasti ospitati si disegnano a ogni fotogramma.
    compose.onNodeWithTag(zoomCardTag(5)).performClick()
    Snapshot.sendApplyNotifications()
    var frames = 0
    do {
      frame()
      frames++
      look()
    } while ((pages.isMoving || frames < 4) && frames < 120)
    repeat(20) { frame(); look() }
    assertTrue("«Duna» è aperta e ferma", !pages.isMoving)

    // La chiude con l'indietro della barra, come sul tablet.
    val back = compose.onAllNodesWithContentDescription("Indietro").fetchSemanticsNodes()
      .firstOrNull { it.boundsInWindow.width > 0f } ?: error("niente indietro")
    compose.onNode(SemanticsMatcher("l'indietro di «Duna»") { it.id == back.id }).performClick()
    Snapshot.sendApplyNotifications()
    val start = compose.mainClock.currentTime
    val closing = ArrayList<Row>()
    var step = 0
    var after = 0
    while (step < 150 && after < 40) {
      frame()
      step++
      if (!pages.isMoving && step > 4) after++
      val seen = look() ?: continue
      closing += Row(step, compose.mainClock.currentTime - start, pages.isMoving, seen.host, seen.measured, seen.share, seen.body)
    }
    fun table(rows: List<Row>) = rows.joinToString("\n") {
      String.format(Locale.ROOT, "%3d %4d ms %s decisione %s misurata %s misura %.2f corpo %.1f", it.step, it.ms,
        if (it.moving) "muove" else "ferma", it.host, it.measured, it.share, it.body)
    }
    println("R6-C3d · i tasti della barra chiudendo «Duna» (a riposo corpo ${rest.body}, sfondo $backdrop)\n${table(closing)}")
    assertTrue("la chiusura è passata ($step fotogrammi)\n${table(closing)}", closing.any { it.moving } && after > 0)
    // Dalla decisione della transizione (l'ultima mentre le pagine si muovono) alla fine, passando per quella della griglia.
    val transition = closing.lastOrNull { it.moving }?.host
    val from = closing.indexOfFirst { it.host == transition }
    val tail = closing.subList(from, closing.size)
    assertTrue("dopo la transizione la barra passa a un'altra decisione\n${table(closing)}", tail.any { it.host != transition })
    val gap = abs(tail.first().body - tail.last().body)
    assertTrue("prova: fra la transizione e il riposo la luce del corpo cambia di $gap livelli\n${table(closing)}", gap > 10f)
    val worst = tail.zipWithNext().maxByOrNull { (a, b) -> abs(b.body - a.body) }
    val jump = worst?.let { (a, b) -> abs(b.body - a.body) } ?: 0f
    assertTrue("i tasti della barra cambiano di $jump livelli in un fotogramma (fotogramma ${worst?.second?.step}, " +
      "${worst?.second?.ms} ms): lo scalino del tablet\n${table(closing)}", jump <= 6f)
    assertEquals("alla fine la misura della griglia, intera\n${table(closing)}", rest.body, tail.last().body, 1f)
  }
}
