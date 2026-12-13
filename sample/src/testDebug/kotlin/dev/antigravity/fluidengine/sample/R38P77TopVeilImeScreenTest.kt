@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidTopVeilWithIme
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * R38 · P-77 (PampAI) · **Il velo in alto con la tastiera aperta.** Sul telefono in orizzontale, con la tastiera aperta,
 * il velo della barra in alto copriva il composer della chat (collaudo di PampAI, APK `884415c`, catture 12, 13, 17 e 28):
 * la schermata non aveva modo di accorciarlo. Con [FluidTopVeilWithIme.ControlRow] la coda del velo si accorcia alla riga
 * dei tasti mentre la tastiera è aperta, nella schermata da sola e nella barra dell'host delle pagine, e
 * [FluidScreenDefaults.topOverlayInset] segue la fine vera del velo; di serie niente cambia.
 *
 * Come [F8p127ScrollEdgeBlurTest]: la striscia vera (lo shader col renderer di Robolectric) sopra righe verticali bianche
 * e nere larghe 4 px, il contrasto misurato lungo una riga di pixel. Dietro la riga dei tasti il velo deve restare quello
 * di serie (i controlli si leggono come sempre); sotto la coda accorciata il contenuto torna nitido.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w400dp-h800dp-mdpi",
  application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class],
)
class R38P77TopVeilImeScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var root: View
  private var inset: Dp = Dp.Unspecified
  private var barHeight: Dp = Dp.Unspecified

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  // --- La schermata ---------------------------------------------------------------------------------------------

  @Composable
  private fun Screen(option: FluidTopVeilWithIme?, list: LazyListState) {
    root = LocalView.current
    val overlay: @Composable androidx.compose.foundation.layout.BoxScope.(dev.antigravity.fluidengine.ui.fluid.GlassBackdropState) -> Unit = {
      inset = FluidScreenDefaults.topOverlayInset()
      barHeight = FluidScreenDefaults.topBarHeight()
    }
    val content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
      items(80) {
        Box(
          Modifier.fillMaxWidth().height(64.dp).background(Color.White).drawBehind {
            var x = 0f
            val w = StripePx.toFloat()
            while (x < size.width) {
              drawRect(Color.Black, Offset(x, 0f), Size(w, size.height))
              x += 2 * w
            }
          },
        )
      }
    }
    if (option == null) {
      FluidScreen(title = "Chat", listState = list, itemSpacing = 0.dp, overlay = overlay, content = content)
    } else {
      FluidScreen(
        title = "Chat", listState = list, itemSpacing = 0.dp, overlay = overlay, topVeilWithIme = option, content = content,
      )
    }
  }

  /** La prova in corso: opzione, host e materiale. Cambiarla ricrea la schermata (la tastiera resta quella data). */
  private data class Setup(val option: FluidTopVeilWithIme?, val host: Boolean, val model: FluidGlassModel)

  private var setup by mutableStateOf<Setup?>(null)

  private fun open(
    option: FluidTopVeilWithIme?,
    host: Boolean = false,
    model: FluidGlassModel = FluidGlassModel.Liquid,
  ) {
    val next = Setup(option, host, model)
    if (setup == null) {
      setup = next
      compose.mainClock.autoAdvance = false
      compose.setContent {
        val current = setup ?: return@setContent
        key(current) {
          FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
            CompositionLocalProvider(LocalFluidGlassModel provides current.model) {
              val list = rememberLazyListState()
              LaunchedEffect(Unit) { list.scrollToItem(6) }
              if (current.host) {
                FluidPageHost(stack = listOf("chat"), onBack = {}) { Screen(current.option, list) }
              } else {
                Screen(current.option, list)
              }
            }
          }
        }
      }
    } else {
      compose.runOnUiThread { setup = next }
    }
    frames(40)
  }

  private fun frames(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      Snapshot.sendApplyNotifications()
    }
    compose.waitForIdle()
  }

  private fun keyboard(heightDp: Int) {
    compose.runOnUiThread {
      val px = (heightDp * root.resources.displayMetrics.density).toInt()
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
        .build())
    }
    frames(30)
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    var image: Bitmap? = null
    repeat(2) {
      val copy = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
      var result = -1
      compose.runOnUiThread { PixelCopy.request(window, copy, { result = it }, Handler(Looper.getMainLooper())) }
      shadowOf(Looper.getMainLooper()).idle()
      assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
      image = copy
    }
    return checkNotNull(image)
  }

  /** Il contrasto e la media lungo la riga a [dy] dp dal bordo dei tasti (negativo: dietro i tasti). */
  private class Row(val dy: Int, val contrast: Int, val mean: Int) {
    override fun toString(): String = "${dy}dp:$contrast/$mean"
  }

  private fun measure(what: String): List<Row> {
    val image = capture()
    val edge = barHeight.value.toInt()
    val rows = MeasuredDp.map { dy -> Row(dy, image.rowContrast(edge + dy, 16, 112), image.rowMean(edge + dy, 16, 112)) }
    println("R38 P-77 $what: barra=$barHeight overlay=$inset righe=$rows")
    return rows
  }

  // --- Le prove -------------------------------------------------------------------------------------------------

  /** Senza tastiera il velo è intero; con la tastiera l'inizio dell'overlay sale alla riga dei tasti, e torna giù. */
  @Test fun conLaTastieraApertaIlVeloSiAccorciaAllaRigaDeiTasti() {
    open(FluidTopVeilWithIme.ControlRow)
    assertEquals("senza tastiera il velo intero", barHeight.value + FullTail, inset.value, 0.05f)
    keyboard(300)
    assertEquals("con la tastiera la sola rampa sotto i tasti", barHeight.value + ShortTail, inset.value, 0.05f)
    keyboard(0)
    assertEquals("chiusa la tastiera torna intero", barHeight.value + FullTail, inset.value, 0.05f)
  }

  /** Di serie (le firme di sempre e `Unchanged`) la tastiera non cambia dove finisce il velo. */
  @Test fun diSerieLaTastieraNonCambiaIlVelo() {
    open(null)
    keyboard(300)
    assertEquals(barHeight.value + FullTail, inset.value, 0.05f)
    open(FluidTopVeilWithIme.Unchanged)
    keyboard(300)
    assertEquals(barHeight.value + FullTail, inset.value, 0.05f)
  }

  /**
   * I pixel: sotto la coda accorciata le righe tornano nitide; dietro la riga dei tasti contrasto e media sono quelli di
   * serie (al più un velo appena più denso vicino al bordo), cioè i controlli si leggono come sempre.
   */
  @Test fun sottoLaRigaIlContenutoTornaNitidoEDietroITastiIlVeloResta() = pixels(host = false)

  /** Lo stesso nella barra dell'host delle pagine, che legge l'opzione dalla pagina della barra. */
  @Test fun nellHostDellePagineLoStesso() {
    open(FluidTopVeilWithIme.ControlRow, host = true)
    keyboard(300)
    assertEquals(barHeight.value + ShortTail, inset.value, 0.05f)
    pixels(host = true)
  }

  private fun pixels(host: Boolean) {
    open(null, host)
    keyboard(300)
    val off = measure("di serie, host=$host")
    open(FluidTopVeilWithIme.ControlRow, host)
    keyboard(300)
    val on = measure("accorciato, host=$host")
    for ((a, b) in off.zip(on)) {
      if (a.dy < 0) {
        assertTrue("dietro i tasti (${a.dy} dp) il contenuto non deve vedersi di più: $a → $b", b.contrast <= a.contrast + 3)
        assertTrue("dietro i tasti (${a.dy} dp) lo stesso velo: $a → $b", kotlin.math.abs(b.mean - a.mean) <= 4)
      }
    }
    val below = on.first { it.dy == 20 }
    val veiled = off.first { it.dy == 20 }
    assertTrue("sotto la rampa le righe devono essere nitide: $below", below.contrast >= 250)
    assertTrue("di serie lì il velo c'è ancora: $veiled", veiled.contrast <= 240)
  }

  /** Dove resta la fascia di ripiego (`Classic`), la sua coda di 34 dp scende alla stessa rampa. */
  @Test fun laFasciaDiRipiegoSiAccorciaAncheLei() {
    open(FluidTopVeilWithIme.ControlRow, model = FluidGlassModel.Classic)
    assertEquals(barHeight.value + 34f, inset.value, 0.05f)
    keyboard(300)
    assertEquals(barHeight.value + ShortTail, inset.value, 0.05f)
  }

  /**
   * Dalla revisione indipendente (rilievo 1): la fascia di ripiego (`Classic`, e sotto Android 13) accorciata deve tenere
   * dietro la riga dei tasti lo stesso velo di quella di serie, come la striscia. Accorciando il nodo la sua maschera, in
   * proporzione, saliva dentro la riga: contrasto da 41 a 71, 121 e 150 negli ultimi 10 dp.
   */
  @Test fun laFasciaDiRipiegoTieneIlVeloDietroITasti() {
    open(null, model = FluidGlassModel.Classic)
    keyboard(300)
    val off = measureFine("ripiego di serie")
    open(FluidTopVeilWithIme.ControlRow, model = FluidGlassModel.Classic)
    keyboard(300)
    val on = measureFine("ripiego accorciato")
    for ((a, b) in off.zip(on)) {
      if (a.dy < 0) {
        assertTrue("ripiego, dietro i tasti (${a.dy} dp): $a → $b", b.contrast <= a.contrast + 3 && kotlin.math.abs(b.mean - a.mean) <= 4)
      }
    }
    val below = on.first { it.dy == 20 }
    assertTrue("sotto la rampa il contenuto è nitido anche col ripiego: $below", below.contrast >= 250)
  }

  private fun measureFine(what: String): List<Row> {
    val image = capture()
    val edge = barHeight.value.toInt()
    val rows = listOf(-40, -30, -20, -15, -10, -5, -2, 5, 20).map { dy ->
      Row(dy, image.rowContrast(edge + dy, 16, 112), image.rowMean(edge + dy, 16, 112))
    }
    println("R38 P-77 $what: barra=$barHeight overlay=$inset righe=$rows")
    return rows
  }

  /**
   * «Automatica quando lo spazio non basta»: 800 dp di finestra, il velo intero a 64,4 dp sotto la riga dei tasti, la
   * tastiera di 300 dp: sotto il velo restano circa 390 dp. Chi ne chiede 400 ha il velo accorciato, chi ne chiede 300 no.
   */
  @Test fun soloQuandoLoSpazioNonBasta() {
    open(FluidTopVeilWithIme.controlRowWhenTight(400.dp))
    keyboard(300)
    assertEquals(barHeight.value + ShortTail, inset.value, 0.05f)
    open(FluidTopVeilWithIme.controlRowWhenTight(300.dp))
    keyboard(300)
    assertEquals(barHeight.value + FullTail, inset.value, 0.05f)
  }

  // --- Misure -----------------------------------------------------------------------------------------------------

  private fun Bitmap.rowContrast(y: Int, from: Int, to: Int): Int {
    var low = 255
    var high = 0
    for (x in from until to) {
      val luma = luma(getPixel(x, y))
      low = minOf(low, luma)
      high = maxOf(high, luma)
    }
    return high - low
  }

  private fun Bitmap.rowMean(y: Int, from: Int, to: Int): Int {
    var sum = 0
    for (x in from until to) sum += luma(getPixel(x, y))
    return sum / (to - from)
  }

  private fun luma(pixel: Int): Int =
    (android.graphics.Color.red(pixel) * 299 + android.graphics.Color.green(pixel) * 587 +
      android.graphics.Color.blue(pixel) * 114) / 1000

  private companion object {
    /** Righe larghe 4 px, periodo 8, come in F8.127. */
    const val StripePx = 4

    /** La coda di serie (1,4 × 46 dp) e quella accorciata (0,2 × 46 dp). */
    const val FullTail = 64.4f
    const val ShortTail = 9.2f

    /** Le righe misurate, in dp dal bordo basso della riga dei tasti: tre dietro i tasti, poi sotto. */
    val MeasuredDp = listOf(-30, -20, -10, 20, 40)
  }
}
