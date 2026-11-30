package dev.antigravity.fluidengine.sample.novita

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
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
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
 * R6-C3b (review R6 W3, Opus 3; scelta di Alessio del 30/11, 6:30) · Il velo sotto un foglio **segue il dito** quando lo
 * chiudi tirandolo giù: si schiarisce mentre il foglio scende sotto il dito, torna se il dito lo riporta su, e all'uscita
 * finisce senza salti. Fino alla R6-C3b lo faceva solo il foglio del visore (F8.27): sotto gli altri fogli la pagina
 * restava scura al 23% finché il dito non lasciava, e il velo si schiariva solo con la molla dell'uscita.
 *
 * Fotogramma per fotogramma a 16 ms, il dito vero di Compose tenuto giù; il velo si misura sulla luce di una striscia di
 * pagina che il foglio non copre mai. Con `R6C3B_DIR` scrive le tavole (la finestra a metà) in quella cartella.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
class R6c3bSheetVeilTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private val out: File? = System.getenv("R6C3B_DIR")?.takeIf { it.isNotBlank() }?.let { File(it) }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun frame(ms: Long = 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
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

  private fun mean(image: Bitmap, box: android.graphics.Rect): Float {
    var sum = 0f
    var n = 0
    for (y in box.top.coerceAtLeast(0) until box.bottom.coerceAtMost(image.height)) {
      for (x in box.left.coerceAtLeast(0) until box.right.coerceAtMost(image.width)) {
        sum += luminance(image.getPixel(x, y)); n++
      }
    }
    return if (n == 0) Float.NaN else sum / n
  }

  private fun pane(): Rect? = compose.onAllNodes(
    SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Velo"), useUnmergedTree = true,
  ).fetchSemanticsNodes().firstOrNull()?.let { node ->
    val c = node.layoutInfo.coordinates
    val p = c.localToRoot(Offset.Zero)
    Rect(p.x, p.y, p.x + c.size.width, p.y + c.size.height)
  }

  private fun save(name: String, image: Bitmap) {
    val dir = out ?: return
    dir.mkdirs()
    val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
    File(dir, "$name.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** Un fotogramma guardato: che parte del foglio è scesa sotto il dito, e quanto velo c'è (0 niente, 1 intero). */
  private class Seen(val label: String, val sunk: Float, val veil: Float)

  @Test fun `il velo sotto un foglio segue il dito che lo tira giu`() {
    val open = mutableStateOf(false)
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          // Una pagina grigia chiara: il velo si misura sulla sua luce.
          Box(Modifier.fillMaxSize().background(Color(0xFFD0D0D0))) {
            FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false },
              detents = setOf(FluidSheetDetent.Medium), paneTitle = "Velo") {
              Text("Tirami giù", Modifier.fillMaxWidth().height(200.dp).testTag("dentro"))
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    repeat(10) { frame() }
    // Una striscia della pagina che il foglio a metà non copre mai.
    val probe = android.graphics.Rect(view.width / 4, view.height / 10, view.width * 3 / 4, view.height / 10 + 20)
    val clear = window().let { mean(it, probe).also { _ -> save("0-pagina", it) } }
    compose.runOnUiThread { open.value = true }
    repeat(60) { frame() }
    val rest = pane() ?: error("il foglio non c'è")
    val dimmed = window().let { mean(it, probe).also { _ -> save("1-foglio-a-meta", it) } }
    assertTrue("il velo scurisce la pagina ($clear → $dimmed)", clear - dimmed > 2f)
    fun look(label: String, keep: Boolean = false): Seen {
      frame()
      val image = window()
      if (keep) save(label, image)
      val now = pane()
      val sunk = if (now == null) 1f else ((now.top - rest.top) / rest.height).coerceIn(0f, 1f)
      return Seen(label, sunk, (clear - mean(image, probe)) / (clear - dimmed))
    }

    val seen = ArrayList<Seen>()
    val node = compose.onNodeWithTag("dentro")
    node.performTouchInput { down(center) }
    seen += look("dito giù")
    // Giù fino a metà del foglio, piano, il dito sempre appoggiato.
    val step = rest.height * 0.05f
    for (i in 1..10) {
      node.performTouchInput { moveBy(Offset(0f, step)) }
      seen += look("giù $i", keep = i == 5 || i == 10)
    }
    // Il dito lo riporta su di un quarto: il velo torna.
    for (i in 1..5) {
      node.performTouchInput { moveBy(Offset(0f, -step)) }
      seen += look("su $i", keep = i == 5)
    }
    // Di nuovo giù, e il dito lascia: il foglio esce dal punto in cui l'ha lasciato.
    for (i in 1..5) {
      node.performTouchInput { moveBy(Offset(0f, step)) }
      seen += look("ancora giù $i")
    }
    node.performTouchInput { up() }
    val exit = ArrayList<Seen>()
    for (i in 1..40) exit += look("uscita $i", keep = i == 4 || i == 10)

    val table = (seen + exit).joinToString("\n") {
      "%-14s sceso %5.2f  velo %5.2f  (atteso %5.2f)".format(Locale.ROOT, it.label, it.sunk, it.veil, 1f - it.sunk)
    }
    println("R6-C3b · il velo e il dito (pagina $clear, velata $dimmed):\n$table")
    // Il dito ha davvero portato giù il foglio.
    val deepest = seen.maxOf { it.sunk }
    assertTrue("il dito porta giù il foglio: $deepest\n$table", deepest >= 0.4f)
    // Sotto il dito il velo è la parte del foglio ancora in scena (prima: intero, 1, finché il dito non lasciava).
    for (s in seen) {
      assertTrue("${s.label}: col foglio sceso di ${s.sunk} il velo è ${s.veil}, non ${1f - s.sunk}\n$table",
        abs(s.veil - (1f - s.sunk)) <= 0.1f)
    }
    // Il dito lo riporta su: il velo torna.
    val low = seen.first { it.label == "giù 10" }
    val back = seen.first { it.label == "su 5" }
    assertTrue("il velo torna col foglio che risale: ${low.veil} → ${back.veil}\n$table", back.veil > low.veil + 0.15f)
    // L'uscita parte da dove l'ha lasciata il dito e si spegne senza salti.
    val start = seen.last().veil
    var previous = start
    for (e in exit) {
      assertTrue("${e.label}: il velo risale durante l'uscita ($previous → ${e.veil})\n$table", e.veil <= previous + 0.03f)
      assertTrue("${e.label}: un salto di ${previous - e.veil} in un fotogramma\n$table", previous - e.veil <= 0.25f)
      previous = e.veil
    }
    assertTrue("alla fine il velo non c'è più: ${exit.last().veil}\n$table", exit.last().veil <= 0.03f)
  }
}
