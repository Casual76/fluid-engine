@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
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
 * M-148 (Pampa Mail sul Tab S9, R37) · **La barretta di scorrimento della barra laterale compare solo con uno scorrimento,
 * o quando la apre la persona col ☰.** Chiudendo una mail la barra laterale si riapre accanto alla lista: sulla base la
 * barretta di F8.109 (il «lampo d'apertura») compariva sul suo bordo destro per ~1,3 s senza che nessuno scorresse. Si
 * guarda la striscia della barretta nella copia della finestra (col vetro di riserva, che Robolectric disegna), contro la
 * stessa striscia a riposo.
 *
 * Revisione della R37: il lampo **c'è** quando la barra la apre il ☰ (non era provato), e un ☰ toccato mentre la barra si
 * sta già ripiegando non lascia una richiesta in sospeso: prima restava accesa e il lampo scattava alla prossima apertura
 * fatta dall'app (una mail chiusa). Fino alla R37 la prova stava in `M147BarSwapTest.kt`; ora è in un file suo, come la
 * cita il CHANGELOG.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Il Tab S9 in orizzontale (1205 × 753 dp), come M147BarSwapTest.
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class M148SidebarCueTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val shell = M147Shell(loadMs = 0L, manyFolders = true)
  private val out = File("build/m-148").apply { mkdirs() }

  @Before fun startGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stopGlass() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun show() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        shell.Content()
      }
    }
    settle(3_000)
  }

  private fun settle(ms: Int) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun copy(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "la copia della finestra non riesce ($result)" }
    return image
  }

  /** Il vetro della barra laterale, nella radice. */
  private fun sidebar(): Rect = compose.onAllNodes(hasTestTag("fluid-sidebar"), useUnmergedTree = true).fetchSemanticsNodes()
    .first().boundsInRoot

  /**
   * La striscia dove sta la barretta: gli ultimi 9 dp del vetro, dalla riga sotto «Scrivi» al fondo. Quanti pixel sono più
   * scuri di [rest] di almeno [CueStep] livelli (la barretta è l'inchiostro del vetro a un terzo).
   */
  private fun cuePixels(image: Bitmap, rest: Bitmap, box: Rect): Int {
    val density = compose.activity.resources.displayMetrics.density
    val x0 = (box.right - 9f * density).roundToInt().coerceIn(0, image.width - 1)
    val x1 = (box.right - 1f * density).roundToInt().coerceIn(0, image.width)
    val y0 = (box.top + 140f * density).roundToInt().coerceIn(0, image.height - 1)
    val y1 = (box.bottom - 8f * density).roundToInt().coerceIn(0, image.height)
    var count = 0
    for (y in y0 until y1) for (x in x0 until x1) {
      val a = image.getPixel(x, y)
      val b = rest.getPixel(x, y)
      if (luminance(b) - luminance(a) >= CueStep) count++
    }
    return count
  }

  private fun luminance(c: Int): Int =
    (android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000

  private fun save(image: Bitmap, name: String) {
    File(out, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Il ☰ della barra laterale. */
  private fun toggle() {
    compose.onNode(hasTestTag("fluid-sidebar-toggle"), useUnmergedTree = true).performClick()
  }

  /**
   * Dopo un'apertura: la barretta nei passi di [steps] ms, solo coi fotogrammi in cui la barra è larga come a riposo (la
   * striscia si confronta al suo posto). Il massimo dei pixel della barretta, e il registro.
   */
  private fun watch(label: String, rest: Bitmap, box: Rect, log: StringBuilder, steps: List<Int>): Int {
    var ms = 0
    var most = 0
    for (wait in steps) {
      settle(wait)
      ms += wait
      val now = sidebar()
      val image = copy()
      val cue = if (abs(now.width - box.width) <= 1f) cuePixels(image, rest, box) else -1
      log.appendLine("$label +$ms ms: barra ${now.width} px, pixel della barretta $cue")
      if (cue > most) {
        most = cue
        if (cue > CueMinPixels) save(image, "$label-$ms.png")
      }
    }
    return most
  }

  /** La mail aperta e chiusa: l'app ripiega la barra e la riapre. */
  private fun appReopens(round: Int, rest: Bitmap, box: Rect, log: StringBuilder): Int {
    compose.runOnUiThread { shell.open = "mail-$round" }
    settle(1_500)
    compose.runOnUiThread { shell.open = null }
    return watch("chiusura $round", rest, box, log, listOf(300, 300, 300, 300, 300))
  }

  @Test fun `chiudendo una mail la barra laterale si riapre senza la barretta di scorrimento`() {
    show()
    val rest = copy()
    val box = sidebar()
    val wrong = ArrayList<String>()
    val log = StringBuilder("barra laterale a riposo $box\n")
    repeat(2) { round ->
      val cue = appReopens(round + 1, rest, box, log)
      if (cue > CueMinPixels) wrong += "chiusura ${round + 1}: la barretta di scorrimento si vede ($cue pixel) senza che nessuno scorra"
      settle(1_500)
    }
    // La prova vede la barretta quando c'è: uno scorrimento vero (l'azione di TalkBack) la fa comparire.
    val scroller = compose.onAllNodes(
      SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and
        androidx.compose.ui.test.hasAnyDescendant(hasTestTag("fluid-sidebar-section-c1-1")),
      useUnmergedTree = true,
    ).fetchSemanticsNodes().first()
    compose.runOnUiThread { scroller.config[SemanticsActions.ScrollBy].action?.invoke(0f, 200f) }
    settle(300)
    val scrolled = cuePixels(copy(), rest, box)
    log.appendLine("dopo uno scorrimento: pixel della barretta $scrolled")
    File(out, "esito.txt").writeText(log.toString() + wrong.joinToString("\n"))
    println("M148\n$log${wrong.joinToString("\n")}")
    assertTrue("uno scorrimento vero mostra la barretta ($scrolled pixel)\n$log", scrolled > CueMinPixels)
    assertTrue("${wrong.size} fotogrammi con la barretta:\n${wrong.joinToString("\n")}\n$log", wrong.isEmpty())
  }

  @Test fun `aperta col tasto la barra fa il lampo della barretta`() {
    show()
    val rest = copy()
    val box = sidebar()
    val log = StringBuilder("barra laterale a riposo $box\n")
    // Il ☰ la ripiega, il ☰ la riapre accanto alla pagina: l'apertura è della persona.
    toggle()
    settle(1_500)
    log.appendLine("ripiegata: ${sidebar().width} px")
    toggle()
    val cue = watch("aperta col tasto", rest, box, log, listOf(150, 150, 150, 150, 150, 150, 150))
    File(out, "tasto.txt").writeText(log.toString())
    println("M148 tasto\n$log")
    assertTrue("aperta col tasto la barra mostra la barretta ($cue pixel)\n$log", cue > CueMinPixels)
  }

  @Test fun `il tasto toccato mentre la barra si ripiega non lascia il lampo alla prossima apertura dell'app`() {
    show()
    val rest = copy()
    val box = sidebar()
    val log = StringBuilder("barra laterale a riposo $box\n")
    // Il ☰ la ripiega; a metà corsa il ☰ la riapre: la barra non si è mai chiusa del tutto.
    toggle()
    settle(48)
    log.appendLine("a metà ripiegamento: ${sidebar().width} px")
    toggle()
    settle(1_500)
    val back = sidebar()
    log.appendLine("di nuovo aperta: ${back.width} px")
    assertTrue("la barra è tornata aperta\n$log", abs(back.width - box.width) <= 1f)
    settle(1_500)

    // Poi è l'app a ripiegarla e a riaprirla (una mail aperta e chiusa): niente lampo.
    val cue = appReopens(1, rest, box, log)
    File(out, "tasto-a-meta.txt").writeText(log.toString())
    println("M148 tasto a metà\n$log")
    assertTrue("l'apertura dell'app dopo un ☰ a metà ripiegamento fa il lampo ($cue pixel)\n$log", cue <= CueMinPixels)
  }

  private companion object {
    /** Quanto più scuro del riposo è un pixel della barretta (luminosità 0..255). */
    const val CueStep = 12

    /** Sotto questi pixel non è una barretta (bordi, arrotondamenti). */
    const val CueMinPixels = 20
  }
}
