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
import org.junit.After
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
 * R6-C3c · Il lampo del gruppo dei tasti tornando da «Duna» al buio (Tab S9, R10 e R11, `sessioni/unione-r11/tablet`,
 * punto 3): chiudendo «Duna» con l'indietro, a ~474–502 ms dall'inizio della chiusura la capsula del gruppo «Archivia ·
 * Sposta · Elimina» passa da 63 a 95 livelli e torna a 63, e la fascia appena sotto (la sua ombra) da 73 a 105 e torna a 74.
 *
 * **La causa** (codice). I tasti della barra ancorata sono **ospitati dalla decisione della striscia** (F2.3c:
 * `GlassInkContent(shade.ink)` dà ai pezzi del gruppo `LocalGlassAdaptiveHost`, e i pezzi ne prendono lato, misura e il
 * soffitto del gruppo a cavallo: `within.fill(out)`; il contenitore del gruppo, ospitato, non misura da sé). Quella
 * decisione stava dentro `key(barBackdrop)`, e il fondale della barra cambia all'inizio e alla fine dello zoom (le pagine
 * «come stanno sullo schermo» di M3b, poi le due impilate, poi la pagina sotto): a ogni cambio la decisione **ripartiva da
 * zero**, senza misura e senza il soffitto, finché la sonda nuova non leggeva. Sul Tab S9 la prima lettura arriva dopo uno o
 * più fotogrammi (fino a 250 ms mentre qualcosa si anima): il lampo.
 *
 * **Cosa guarda la prova.** Al PC i pixel del lampo non si vedono: col vetro di ripiego la barra non ha la striscia né la
 * sua decisione (il meccanismo non c'è), e col vetro nuovo Robolectric non sa disegnare la superficie che viaggia («program
 * is too large»). Qui quindi il vetro nuovo è scelto ma non si disegna, e fotogramma per fotogramma si guarda **quale
 * decisione** la barra dà ai suoi tasti (`FluidPageBarBackdropTrace.onShade`, un aggancio che guarda e basta): tornata sulla
 * griglia dev'essere **misurata dal primo fotogramma**, come lo era prima di aprire «Duna». La sonda legge la miniatura vera
 * coi tempi del lettore del Tab S9 (`thumbnailDelayMillisForTesting` 266 ms): una decisione che nasce senza misura ci resta
 * per ~16 fotogrammi, come sul tablet. La misura dei pixel si rifà sul tablet.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class R6c3cDunaFlashTest {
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
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = ::renderThumbnail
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

  private class Row(val step: Int, val ms: Long, val moving: Boolean, val host: Int?, val measured: Boolean?)

  private fun decision(): Pair<Int?, Boolean?> {
    val host = shade?.host
    return (host?.let { System.identityHashCode(it) }) to host?.appearance?.isMeasured
  }

  @Test fun `chiudendo Duna al buio la decisione che ospita i tasti della barra non riparte da zero`() {
    show()
    compose.mainClock.autoAdvance = false
    repeat(20) { frame() }
    // A riposo sulla griglia: qualche disegno, perché in Robolectric la sonda legge solo dopo un disegno.
    repeat(12) { frame(); draw() }
    repeat(40) { frame() }
    val restHost = shade?.host ?: error("la barra non ha la decisione della striscia (vetro nuovo, tema scuro)")
    val restId = System.identityHashCode(restHost)
    assertTrue("a riposo sulla griglia la decisione della barra è misurata", restHost.appearance.isMeasured)

    // Apre «Duna» col tocco e aspetta che sia ferma.
    compose.onNodeWithTag(zoomCardTag(5)).performClick()
    Snapshot.sendApplyNotifications()
    val opening = ArrayList<Row>()
    var frames = 0
    do {
      frame()
      frames++
      val (host, measured) = decision()
      opening += Row(frames, 0, pages.isMoving, host, measured)
    } while ((pages.isMoving || frames < 4) && frames < 120)
    repeat(20) { frame() }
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
    while (step < 150 && after < 30) {
      frame()
      step++
      if (!pages.isMoving && step > 4) after++
      val (host, measured) = decision()
      closing += Row(step, compose.mainClock.currentTime - start, pages.isMoving, host, measured)
    }
    fun table(rows: List<Row>) = rows.joinToString("\n") {
      "%3d %4d ms %s decisione %s%s misurata %s".format(Locale.ROOT, it.step, it.ms, if (it.moving) "muove" else "ferma",
        it.host, if (it.host == restId) " (quella del riposo)" else "", it.measured)
    }
    val openingHosts = opening.mapNotNull { it.host }.distinct()
    val closingHosts = closing.mapNotNull { it.host }.distinct()
    println(
      "R6-C3c · la decisione della barra (a riposo $restId, misurata ${restHost.appearance.isMeasured}); " +
        "apertura: ${openingHosts.size} decisioni $openingHosts\nchiusura:\n${table(closing)}",
    )
    assertTrue("la chiusura è passata ($step fotogrammi)\n${table(closing)}", closing.any { it.moving } && after > 0)
    // Prima: dentro `key(barBackdrop)` la decisione rinasceva **senza misura** a ogni cambio di fondale della barra, anche
    // tornata sulla griglia alla fine dello zoom: i tasti ospitati disegnavano l'aspetto «senza misura» finché la sonda nuova
    // non leggeva (al PC mai, senza disegni; sul Tab S9 dopo uno o più fotogrammi: il lampo). Ora la decisione della griglia
    // nasce dalla sua ultima misura: misurata dal primo fotogramma a riposo.
    // La decisione che nasce sulla griglia: dal primo fotogramma, a pagine ferme, in cui non è più quella della transizione
    // (al PC quella non legge mai durante la chiusura; sul tablet è quella che si vedeva fino a lì).
    val transition = closing.lastOrNull { it.moving }?.host
    val resting = closing.dropWhile { it.moving || it.host == transition }.filter { it.host != null }
    assertTrue("dopo la chiusura la barra è ferma sulla griglia\n${table(closing)}", resting.isNotEmpty())
    val unmeasured = resting.filter { it.measured != true }.map { it.step }
    assertTrue("tornata sulla griglia la decisione che ospita i tasti è senza misura (fotogrammi $unmeasured): l'aspetto " +
      "«senza misura» dei tasti ospitati, il lampo del tablet\n${table(closing)}", unmeasured.isEmpty())
  }
}
