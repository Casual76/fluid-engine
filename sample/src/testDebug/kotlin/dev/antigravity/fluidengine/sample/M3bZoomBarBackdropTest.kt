@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavHostController
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidPageBarBackdropTrace
import dev.antigravity.fluidengine.ui.page.FluidPageHostState
import dev.antigravity.fluidengine.ui.page.rememberFluidPageHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.hypot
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
 * M3b · Il vetro della barra durante lo zoom di una card (la «parte B» di `sessioni/movimento/anteprima-vetro/diagnosi.md`,
 * e i punti 2–3 del tablet di M3), nella scena vera della galleria ([ZoomDemo]).
 *
 * Fino a M3 la barra dava ai suoi tasti, mentre la card si apre o si chiude, uno di due fondali, scelti col confine
 * `zoomBelowBar`: la pagina sotto da sola, oppure le due pagine impilate con quella sopra **registrata intera e a piena
 * misura**, non dentro la sagoma dello zoom. Due difetti:
 *  - con «Faro», la card che sta sotto l'indietro, il vetro dei tasti mostrava la pagina intera prima che ci fosse: l'indietro
 *    nasceva come un disco pieno bianco (nero in scuro) sopra la card blu;
 *  - a metà viaggio il fondale cambiava identità (il passaggio del confine): i vetri che lo seguono (M3) dovevano
 *    ricatturare a metà della loro comparsa, e sul tablet il gruppo che torna alla chiusura restava invisibile ~130 ms.
 *
 * Qui: i pixel della finestra (`PixelCopy`, il vetro senza AGSL perché il corpo grande non compila in Robolectric) nel
 * tondo dell'indietro contro quelli appena fuori, e l'identità del fondale della barra fotogramma per fotogramma
 * ([FluidPageBarBackdropTrace]). Con `M3B_TAVOLE_DIR` i fotogrammi della cima vanno in PNG per le tavole.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class M3bZoomBarBackdropTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var diagnosticsWere = false
  private lateinit var nav: NavHostController
  private lateinit var pages: FluidPageHostState
  private lateinit var root: View

  /** La barra di stato finta: 24 dp, 48 px a xhdpi. */
  private val statusBarPx = 48

  @Before fun start() {
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() {
    FluidPageBarBackdropTrace.onBackdrop = null
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun show(dark: Boolean) {
    compose.setContent {
      FluidTheme(settings = remember {
        EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false)
      }) {
        root = LocalView.current
        val controller = rememberFluidNavController()
        nav = controller
        val state = rememberFluidPageHostState()
        pages = state
        ZoomDemo(navController = controller, state = state)
      }
    }
    compose.waitForIdle()
    insets()
  }

  private fun insets() {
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
    compose.mainClock.advanceTimeByFrame()
    Snapshot.sendApplyNotifications()
  }

  private fun window(): Bitmap {
    val decor = compose.activity.window.decorView
    val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread {
      PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, decor.width, decor.height), bitmap,
        { result = it }, Handler(Looper.getMainLooper()))
    }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  /** Il colore medio (r, g, b) dei pixel di [image] a distanza [from]…[to] da [c], solo sotto [minY] se dato. */
  private fun ring(image: Bitmap, c: Offset, from: Float, to: Float, minY: Float = Float.NEGATIVE_INFINITY): FloatArray {
    var r = 0f
    var g = 0f
    var b = 0f
    var n = 0
    val x0 = (c.x - to).toInt().coerceAtLeast(0)
    val x1 = (c.x + to).toInt().coerceAtMost(image.width - 1)
    val y0 = (c.y - to).toInt().coerceAtLeast(0)
    val y1 = (c.y + to).toInt().coerceAtMost(image.height - 1)
    for (y in y0..y1) for (x in x0..x1) {
      if (y < minY) continue
      val d = hypot(x - c.x, y - c.y)
      if (d < from || d > to) continue
      val p = image.getPixel(x, y)
      r += android.graphics.Color.red(p)
      g += android.graphics.Color.green(p)
      b += android.graphics.Color.blue(p)
      n++
    }
    return if (n == 0) floatArrayOf(Float.NaN, Float.NaN, Float.NaN) else floatArrayOf(r / n, g / n, b / n)
  }

  private fun FloatArray.blue(): Float = this[2] - this[0]

  private fun backBounds(): Rect? = compose.onAllNodesWithContentDescription("Indietro").fetchSemanticsNodes()
    .map { it.boundsInWindow }.firstOrNull { it.width > 0f && it.height > 0f }

  private val out: File? = System.getenv("M3B_TAVOLE_DIR")?.takeIf { it.isNotBlank() }?.let(::File)

  /** La cima della finestra (barra di stato, riga dei tasti, un po' sotto), a piena risoluzione, per le tavole. */
  private fun keep(theme: String, phase: String, frame: Int, image: Bitmap) {
    val dir = out ?: return
    val file = File(dir, "$theme/$phase/f%03d.png".format(frame))
    file.parentFile?.mkdirs()
    val top = Bitmap.createBitmap(image, 0, 0, image.width, minOf(image.height, statusBarPx + 200))
    file.outputStream().use { top.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /**
   * «Faro» sotto l'indietro: la griglia scorsa in fondo (come nel video e sul tablet: la prima riga sotto la barra), poi la
   * card si apre col tocco. Nei primi fotogrammi sotto la barra c'è ancora la foto della card, che sfuma nella pagina. Il
   * vetro dell'indietro deve rifrangere quella e non la pagina intera a piena misura (bianca, o nera in scuro).
   *
   * Il riferimento è la foto della card **sotto la striscia della barra** (da 3 a 19 dp oltre la sua coda, alla larghezza
   * dell'indietro): la striscia rifrange lo stesso fondale dei tasti, e attorno al tondo sbagliava insieme a lui. In ogni
   * fotogramma in cui lì la foto della card domina (blu − rosso > 90) in quel fotogramma o in quello prima, il tondo mostra
   * almeno il 35% del blu di uno dei due. Un fotogramma di ritardo è tollerato: il vetro rifà la cattura nel suo disegno, e
   * in Robolectric la faccia dello zoom alterna fra la card e la pagina da un fotogramma all'altro (sulla base anche).
   * Sotto 90 la dissolvenza è quasi finita: sotto la striscia c'è già la foto della pagina, mentre sotto l'indietro c'è la
   * sua testata chiara (o scura), e il riferimento non vale più.
   */
  private fun faroOpens(theme: String, dark: Boolean) {
    show(dark)
    compose.onAllNodes(hasScrollToKeyAction()).onFirst().performScrollToKey("moved")
    compose.waitForIdle()
    insets()
    val card = compose.onNodeWithTag(zoomCardTag(0)).fetchSemanticsNode().boundsInWindow
    compose.mainClock.autoAdvance = false
    keep(theme, "faro-apre", 0, window())
    compose.onNodeWithTag(zoomCardTag(0)).performClick()
    Snapshot.sendApplyNotifications()
    val rows = StringBuilder("fotogramma,ms,tondo_r,tondo_g,tondo_b,foto_r,foto_g,foto_b\n")
    val wrong = ArrayList<String>()
    var compared = 0
    val start = compose.mainClock.currentTime
    // La coda della striscia: barra di stato, riga dei controlli (46 dp) e la sfumatura (34 dp), a xhdpi.
    val stripBottom = statusBarPx + 92f + 68f
    // La foto alla larghezza dell'indietro (da 8 a 48 dp dal bordo della card, dove nasce il tondo).
    val photoArea = Rect(card.left + 16f, stripBottom + 6f, card.left + 96f, stripBottom + 38f)
    var earlier = Float.NaN
    for (step in 1..14) {
      frame()
      val image = window()
      keep(theme, "faro-apre", step, image)
      val photo = box(image, photoArea)
      val before = earlier
      earlier = photo.blue()
      val back = backBounds() ?: continue
      val c = back.center
      val radius = minOf(back.width, back.height) / 2f * 0.9f
      if (compared == 0 && wrong.isEmpty()) {
        assertTrue("$theme: «Faro» ($card) deve stare sotto l'indietro ($back)", card.contains(c))
      }
      val disc = ring(image, c, radius * 0.55f, radius * 0.85f)
      rows.append("$step,${compose.mainClock.currentTime - start},${disc.joinToString(",")},${photo.joinToString(",")}\n")
      val previous = if (before.isNaN()) photo.blue() else before
      if (maxOf(photo.blue(), previous) > 90f) {
        compared++
        if (disc.blue() < photo.blue() * 0.35f && disc.blue() < previous * 0.35f) {
          wrong += "f$step: tondo ${disc.map { it.toInt() }} (blu ${disc.blue().toInt()}), foto ${photo.map { it.toInt() }} " +
            "(blu ${photo.blue().toInt()}, prima ${previous.toInt()})"
        }
      }
    }
    println("M3b faro $theme\n$rows")
    out?.let { File(it, "$theme/faro.csv").apply { parentFile?.mkdirs() }.writeText(rows.toString()) }
    assertTrue("$theme: troppo pochi fotogrammi con la foto blu della card sotto la barra ($compared):\n$rows", compared >= 2)
    assertTrue("$theme: il vetro dell'indietro mostra la pagina intera invece della card che ha sotto:\n${wrong.joinToString("\n")}",
      wrong.isEmpty())
  }

  /** Il colore medio (r, g, b) dei pixel di [image] in [area]. */
  private fun box(image: Bitmap, area: Rect): FloatArray {
    var r = 0f
    var g = 0f
    var b = 0f
    var n = 0
    for (y in area.top.toInt().coerceAtLeast(0)..area.bottom.toInt().coerceAtMost(image.height - 1)) {
      for (x in area.left.toInt().coerceAtLeast(0)..area.right.toInt().coerceAtMost(image.width - 1)) {
        val p = image.getPixel(x, y)
        r += android.graphics.Color.red(p)
        g += android.graphics.Color.green(p)
        b += android.graphics.Color.blue(p)
        n++
      }
    }
    return if (n == 0) floatArrayOf(Float.NaN, Float.NaN, Float.NaN) else floatArrayOf(r / n, g / n, b / n)
  }

  @Test fun `con Faro sotto l'indietro il vetro rifrange la card, non la pagina intera, in chiaro`() = faroOpens("chiaro", dark = false)

  @Test fun `con Faro sotto l'indietro il vetro rifrange la card, non la pagina intera, in scuro`() = faroOpens("scuro", dark = true)

  /**
   * Il fondale che la barra dà ai tasti è **uno** per tutto lo zoom, all'apertura e alla chiusura: un cambio a metà fa
   * ricatturare a metà viaggio i vetri che lo seguono (M3), e sul tablet il gruppo che torna restava invisibile ~130 ms.
   * «Duna» sta in basso: la sagoma passa il confine della barra a metà strada, in tutti e due i versi.
   */
  @Test fun `il fondale dei tasti della barra non cambia mentre la card si apre e si chiude`() {
    val seen = ArrayList<Pair<Int, Boolean>>()
    FluidPageBarBackdropTrace.onBackdrop = { backdrop, moving -> seen += System.identityHashCode(backdrop) to moving }
    show(dark = false)
    compose.mainClock.autoAdvance = false
    seen.clear()
    compose.onNodeWithTag(zoomCardTag(5)).performClick()
    Snapshot.sendApplyNotifications()
    var frames = 0
    do {
      frame()
      frames++
    } while ((pages.isMoving || frames < 4) && frames < 120)
    repeat(10) { frame() }
    assertTrue("la pagina è aperta e ferma", !pages.isMoving)
    val opening = seen.filter { it.second }.map { it.first }.distinct()
    seen.clear()
    compose.runOnUiThread { nav.popBackStack() }
    Snapshot.sendApplyNotifications()
    frames = 0
    do {
      frame()
      frames++
    } while ((pages.isMoving || frames < 4) && frames < 120)
    repeat(10) { frame() }
    val closing = seen.filter { it.second }.map { it.first }.distinct()
    println("M3b fondali della barra: apertura $opening, chiusura $closing")
    assertTrue("all'apertura la barra deve comporsi mentre le pagine si muovono", opening.isNotEmpty())
    assertTrue("alla chiusura la barra deve comporsi mentre le pagine si muovono", closing.isNotEmpty())
    assertEquals("all'apertura il fondale dei tasti cambia a metà zoom: $opening", 1, opening.size)
    assertEquals("alla chiusura il fondale dei tasti cambia a metà zoom: $closing", 1, closing.size)
  }
}
