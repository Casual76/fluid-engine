package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * M1 · Le tavole della scena «Zoom» (il foglio «Sposta» dal tasto in alto), **fotogramma per fotogramma**: la finestra
 * catturata ogni 32 ms (≈30 fps, come le riprese del tablet) mentre il foglio si apre e mentre si chiude con la scelta di
 * una riga, in chiaro e in scuro. Le immagini (a metà misura) e la tabella `misure.csv` vanno in `build/m1-tavole/<tema>/`:
 * per ogni fotogramma il riquadro del foglio, la luce della fascia da 8 a 18 px sotto il gruppo dei tre tasti (dove la
 * diagnosi `ombre-pop` misurava le ombre sul video), e l'inchiostro più scuro al centro del tasto «Sposta» (la cartella).
 *
 * Non giudica: le prove sono in [M1SheetFromBottomTest]. Una sola cosa è controllata qui, perché è il «pop» d'ombra della
 * diagnosi: nel fotogramma in cui il foglio esce di scena la fascia sotto il gruppo non cambia (al più 2 livelli).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class M1ZoomSheetFramesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame() {
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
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

  private fun luminance(pixel: Int): Float = 0.2126f * android.graphics.Color.red(pixel) +
    0.7152f * android.graphics.Color.green(pixel) + 0.0722f * android.graphics.Color.blue(pixel)

  private fun bandLuminance(image: Bitmap, group: Rect): Float {
    var sum = 0f
    var n = 0
    val top = (group.bottom + 8f).toInt()
    val bottom = (group.bottom + 18f).toInt().coerceAtMost(image.height - 1)
    for (y in top..bottom) for (x in (group.left + 6f).toInt()..(group.right - 6f).toInt().coerceAtMost(image.width - 1)) {
      sum += luminance(image.getPixel(x, y)); n++
    }
    return if (n == 0) Float.NaN else sum / n
  }

  private fun darkest(image: Bitmap, box: Rect): Float {
    var best = 255f
    val side = box.width / 3f
    for (y in (box.center.y - side / 2f).toInt()..(box.center.y + side / 2f).toInt()) {
      for (x in (box.center.x - side / 2f).toInt()..(box.center.x + side / 2f).toInt()) {
        best = minOf(best, luminance(image.getPixel(x, y)))
      }
    }
    return best
  }

  private fun buttonBounds(name: String): Rect = compose.onAllNodes(SemanticsMatcher(name) {
    it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true &&
      SemanticsActions.OnClick in it.config
  }).fetchSemanticsNodes().first().boundsInRoot

  private fun paneOrNull(): Rect? = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Sposta"))
    .fetchSemanticsNodes().firstOrNull()?.let { node ->
      // La posizione con la traslazione dello strato, la misura non ritagliata dalla finestra.
      val c = node.layoutInfo.coordinates
      val p = c.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
      Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
    }

  private fun click(node: androidx.compose.ui.semantics.SemanticsNode) {
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    Snapshot.sendApplyNotifications()
  }

  private fun run(theme: String) {
    compose.setContent { FluidTheme(settings = remember { EngineSettings() }) { ZoomDemo() } }
    repeat(40) { frame() }
    val dir = File("build/m1-tavole/$theme").apply { deleteRecursively(); mkdirs() }
    val archive = buttonBounds("Archivia")
    val move = buttonBounds("Sposta")
    val delete = buttonBounds("Elimina")
    val group = Rect(minOf(archive.left, move.left, delete.left), minOf(archive.top, move.top, delete.top),
      maxOf(archive.right, move.right, delete.right), maxOf(archive.bottom, move.bottom, delete.bottom))
    val rows = StringBuilder("fase,ms,foglio_x,foglio_y,foglio_w,foglio_h,fascia_sotto_gruppo,cartella_piu_scuro\n")
    fun shot(phase: String, ms: Int) {
      val image = window()
      val pane = paneOrNull()
      rows.append("$phase,$ms,${pane?.left ?: ""},${pane?.top ?: ""},${pane?.width ?: ""},${pane?.height ?: ""},")
        .append("${bandLuminance(image, group)},${darkest(image, move)}\n")
      val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
      File(dir, "$phase-${ms.toString().padStart(4, '0')}.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    shot("apre", 0)
    val sposta = compose.onAllNodes(SemanticsMatcher("Sposta") {
      it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains("Sposta") == true &&
        SemanticsActions.OnClick in it.config
    }).fetchSemanticsNodes().first()
    click(sposta)
    for (ms in 16..800 step 16) {
      frame()
      if (ms % 32 == 0) shot("apre", ms)
    }
    val row = compose.onAllNodesWithText(ZoomSheetFirstRow).fetchSemanticsNodes().first { SemanticsActions.OnClick in it.config }
    shot("chiude", 0)
    click(row)
    val band = ArrayList<Pair<Float, Boolean>>()
    for (ms in 16..800 step 16) {
      frame()
      val image = window()
      band += bandLuminance(image, group) to (paneOrNull() != null)
      if (ms % 32 == 0) shot("chiude", ms)
    }
    File(dir, "misure.csv").writeText(rows.toString())
    println("M1 tavole $theme: ${dir.absolutePath}, gruppo $group\n$rows")
    // Il «pop»: nel fotogramma in cui il foglio esce di scena la fascia sotto il gruppo resta com'era.
    val leave = band.indices.firstOrNull { it > 0 && band[it - 1].second && !band[it].second }
    if (leave != null) {
      val jump = kotlin.math.abs(band[leave].first - band[leave - 1].first)
      println("M1 tavole $theme: uscita al passo $leave, salto della fascia $jump livelli")
      assertTrue("$theme: l'ombra sotto il gruppo salta di $jump livelli quando il foglio esce di scena", jump <= 2f)
    }
  }

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-port-notnight-xhdpi") fun chiaro() = run("chiaro")

  @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-port-night-xhdpi") fun scuro() = run("scuro")
}
