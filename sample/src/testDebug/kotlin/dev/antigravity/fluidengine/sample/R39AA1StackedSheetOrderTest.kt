@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.media.ImageReader
import android.os.Looper
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// R40-B4a · L2 · Stesse dimensioni logiche in dp (tablet 753×1205 dp, telefono 411×891 dp) a densità 48 dpi (0,3×):
// ~11× meno pixel e raggio blur scalato (~37× meno lavoro CPU Skia/AGSL) a parità di geometria, breakpoint e gerarchia.
private const val OrderTablet = "it-rIT-w753dp-h1205dp-port-48dpi"
private const val OrderPhone = "it-rIT-w411dp-h891dp-port-48dpi"

/**
 * AA-1 · Il foglio che resta in scena non cambia materiale quando quello sotto se ne va, in qualunque ordine si chiudano.
 *
 * Il foglio sotto ha il colore della pagina: quello che passa dietro il vetro non cambia, e ogni gradino fra due fotogrammi
 * vicini è il materiale che scatta. Con un colore diverso si misura anche il passaggio vero del foglio che scende.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AA1StackedSheetOrderTest : R39TabletGlass() {
  override val width get() = (compose.activity.resources.configuration.screenWidthDp * density).roundToInt()
  override val height get() = (compose.activity.resources.configuration.screenHeightDp * density).roundToInt()

  private enum class Kind { Portal, Sheet }

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var kind by mutableStateOf(Kind.Portal)
  private var still by mutableStateOf(false)
  private var full by mutableStateOf(false)
  private var one by mutableStateOf(false)
  private var two by mutableStateOf(false)
  private var three by mutableStateOf(false)
  private var below by mutableStateOf(Page)
  private val failures = mutableListOf<String>()

  // R40-B4a · L2 · Renderer hardware, ImageReader e bitmap riutilizzati sulla sola fascia campionata (170..10 dp dal
  // basso) e cache dell'ultimo campione quando nessun nodo/stato si invalida fra due fotogrammi.
  private val stripNode = RenderNode("aa1-strip")
  private var renderer: HardwareRenderer? = null
  private var reader: ImageReader? = null
  private var surface: Surface? = null
  private var stripBitmap: Bitmap? = null
  private var readerWidth = 0
  private var readerHeight = 0
  private var cachedGlass: IntArray? = null
  private var closedAndSettled = false

  @After
  fun releaseRenderer() {
    stripNode.discardDisplayList()
    renderer?.destroy()
    renderer = null
    surface?.release()
    surface = null
    reader?.close()
    reader = null
    stripBitmap?.recycle()
    stripBitmap = null
    readerWidth = 0
    readerHeight = 0
    cachedGlass = null
  }

  @Composable private fun Second(visible: Boolean, close: () -> Unit, size: Int) {
    val body: @Composable () -> Unit = { Box(Modifier.fillMaxWidth().height(size.dp)) }
    FluidGlassModalPortal(visible = visible && kind == Kind.Portal, onDismissRequest = close,
      presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Sopra $size") { body() }
    FluidGlassSheet(visible && kind == Kind.Sheet, close, detents = setOf(FluidSheetDetent.Height(size.dp)),
      paneTitle = "Sopra $size") { body() }
  }

  private fun scene() {
    cachedGlass = null
    closedAndSettled = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = theme, dynamicColorEnabled = false, reducedMotion = still)) {
        val host = rememberFluidGlassModalHostState()
        val photo = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(photo).background(Page))
            FluidGlassSheet(one && !full, { one = false }, detents = setOf(FluidSheetDetent.Height(480.dp)), paneTitle = "Sotto") {
              Box(Modifier.fillMaxSize().background(below))
            }
            FluidGlassModalPortal(visible = one && full, onDismissRequest = { one = false },
              presentation = FluidGlassModalPresentation.FullScreen, paneTitle = "Pagina sotto") {
              Box(Modifier.fillMaxWidth().height(1300.dp).background(below))
            }
            Second(two, { two = false }, 260)
            Second(three, { three = false }, 180)
            FluidGlassModalHost(host, photo)
          }
        }
      }
    }
    frames(8)
    drawOnly()
  }

  private fun ui(block: () -> Unit) {
    cachedGlass = null
    closedAndSettled = false
    compose.runOnUiThread(block)
  }

  private fun anyInvalidated(view: View): Boolean {
    if (shadowOf(view).wasInvalidated()) return true
    if (view is ViewGroup) {
      for (i in 0 until view.childCount) {
        if (anyInvalidated(view.getChildAt(i))) return true
      }
    }
    return false
  }

  private fun clearInvalidated(view: View) {
    shadowOf(view).clearWasInvalidated()
    if (view is ViewGroup) {
      for (i in 0 until view.childCount) {
        clearInvalidated(view.getChildAt(i))
      }
    }
  }

  /** Esegue il passaggio di disegno Compose (backdrop + sonda luminanza) senza rasterizzare una bitmap a schermo intero. */
  private fun drawOnly() {
    val decor = window.decorView
    decor.viewTreeObserver.dispatchOnPreDraw()
    UpdateDisplayList.invoke(decor)
    clearInvalidated(decor)
  }

  /** Avanza di 1 fotogramma e dice se stato o vista si sono davvero sporcati. */
  private fun stepFrameDirty(): Boolean {
    var writes = 0
    val observer = Snapshot.registerGlobalWriteObserver { writes++ }
    try {
      frames(1)
    } finally {
      observer.dispose()
    }
    return writes > 0 || anyInvalidated(window.decorView)
  }

  /** Avanza di [frameCount] fotogrammi in blocchi da 4 (64 ms) per assestare le animazioni e la sonda in `rest()`. */
  private fun advanceSettleFrames(frameCount: Int) {
    var remaining = frameCount
    while (remaining > 0) {
      val chunk = minOf(remaining, 4)
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(chunk * 16L)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(chunk * 16L))
      remaining -= chunk
    }
  }

  /** Il vetro del foglio che resta: una griglia lontana dai bordi curvi e dal filo di luce. */
  private fun glass(): IntArray {
    cachedGlass?.let { cached ->
      if (!anyInvalidated(window.decorView)) return cached
    }
    val decor = window.decorView
    decor.viewTreeObserver.dispatchOnPreDraw()
    val root = UpdateDisplayList.invoke(decor) as RenderNode
    clearInvalidated(decor)
    val stripTop = (height - (170 * density).roundToInt()).coerceAtLeast(0)
    val stripBottom = (height - (10 * density).roundToInt()).coerceAtMost(decor.height)
    val stripWidth = decor.width.coerceAtLeast(1)
    val stripHeight = (stripBottom - stripTop).coerceAtLeast(1)
    if (reader == null || readerWidth != stripWidth || readerHeight != stripHeight) {
      renderer?.destroy()
      surface?.release()
      reader?.close()
      stripBitmap?.recycle()
      val newReader = ImageReader.newInstance(stripWidth, stripHeight, PixelFormat.RGBA_8888, 2)
      val newSurface = newReader.surface
      val newRenderer = HardwareRenderer().apply {
        setSurface(newSurface)
        setLightSourceGeometry(stripWidth / 2f, 0f, 600f * density, 800f * density)
        setLightSourceAlpha(0.039f, 0.19f)
      }
      reader = newReader
      surface = newSurface
      renderer = newRenderer
      stripBitmap = Bitmap.createBitmap(stripWidth, stripHeight, Bitmap.Config.ARGB_8888)
      readerWidth = stripWidth
      readerHeight = stripHeight
    }
    stripNode.setPosition(0, 0, stripWidth, stripHeight)
    val canvas = stripNode.beginRecording()
    try {
      canvas.translate(0f, -stripTop.toFloat())
      canvas.drawRenderNode(root)
    } finally {
      stripNode.endRecording()
    }
    val hw = renderer!!
    hw.setContentRoot(stripNode)
    hw.createRenderRequest().syncAndDraw()
    val image = reader!!.acquireNextImage()
    try {
      val plane = image.planes[0]
      val buffer = plane.buffer
      buffer.rewind()
      val bitmap = stripBitmap!!
      bitmap.copyPixelsFromBuffer(buffer)
      val xs = (1..7).map { (width * it / 8).coerceIn(0, stripWidth - 1) }
      val ys = listOf(130, 100, 70, 40).map { (height - (it * density).roundToInt() - stripTop).coerceIn(0, stripHeight - 1) }
      return IntArray(xs.size * ys.size) { idx ->
        bitmap.getPixel(xs[idx % xs.size], ys[idx / xs.size])
      }.also { cachedGlass = it }
    } finally {
      image.close()
    }
  }

  private fun distance(a: IntArray, b: IntArray): Int = a.indices.maxOf { i ->
    maxOf(abs((a[i] shr 16 and 255) - (b[i] shr 16 and 255)), abs((a[i] shr 8 and 255) - (b[i] shr 8 and 255)),
      abs((a[i] and 255) - (b[i] and 255)))
  }

  /** Quello che la pellicola protetta lascia passare fra il colore più pieno della pagina (224) e il nero. */
  private fun through() = (224 * (if (theme == ThemeMode.LIGHT) 1 - .92f else 1 - .76f)).roundToInt()

  private fun hex(p: IntArray) = "%06x".format(p[3] and 0xffffff)

  /**
   * Il gradino più alto fra due fotogrammi vicini nel vetro di chi resta, dal fotogramma [from] in poi. Nei primi
   * [PassingFrames] sotto il vetro scorre via il bordo di quello che esce: lì il gradino non può superare [passing], quello
   * che la pellicola lascia passare. Dopo, quando sparisce dall'albero, non deve cambiare niente ([Same]).
   *
   * R40-B4a · L2 · Ogni singolo fotogramma da `[from + 1]..45` viene verificato (nessun fotogramma sporco saltato,
   * nessuna perdita di sensibilità a lampi da 1 fotogramma); i soli fotogrammi a riposo (zero scritture snapshot e zero
   * invalidazioni vista) riutilizzano l'ultimo campione senza ri-rasterizzare.
   */
  private fun follow(tag: String, from: Int = 0, passing: Int = through(), act: () -> Unit) {
    var before: IntArray
    val seen = mutableListOf<IntArray>()
    if (from > 0) {
      ui(act)
      repeat(from) {
        frames(1)
        drawOnly()
      }
      before = glass()
      seen += before
    } else {
      before = glass()
      seen += before
      ui(act)
    }
    var worst = 0
    var at = 0
    var moving = 0
    for (i in (from + 1)..45) {
      val dirty = stepFrameDirty()
      val now = if (dirty) {
        cachedGlass = null
        glass()
      } else {
        before
      }
      val step = if (now === before) 0 else distance(before, now)
      if (i <= PassingFrames) moving = maxOf(moving, step)
      else if (step > worst) { worst = step; at = i }
      before = now
      seen += now
    }
    rest()
    // Anche il cambio di lato del vetro, che aspetta la sonda, finisce dentro la misura.
    cachedGlass = null
    val last = glass()
    if (distance(before, last) > worst) { worst = distance(before, last); at = 46 }
    val line = "AA1 $theme $kind $tag: gradino $worst al fotogramma $at, di passaggio $moving, " +
      seen.filterIndexed { i, _ -> i % 5 == 0 }.joinToString(" ") { hex(it) } + " fine ${hex(last)}"
    println(line)
    if (worst > Same || moving > passing) failures += line
  }

  /** Fogli arrivati o usciti (33 fotogrammi), e la sonda ha letto e girato il vetro. */
  private fun rest() {
    cachedGlass = null
    for (n in listOf(44, 30)) {
      advanceSettleFrames(n)
      drawOnly()
    }
  }

  private fun reset() {
    if (closedAndSettled && !one && !two && !three) return
    ui { one = false; two = false; three = false }
    rest()
    closedAndSettled = true
  }

  private fun open(vararg steps: () -> Unit) {
    reset()
    for (step in steps) {
      ui(step)
      rest()
    }
  }

  private fun orders(themes: List<ThemeMode>, all: Boolean) {
    scene()
    for (mode in themes) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which; below = Page; full = false }
      rest()
      closedAndSettled = true
      open({ one = true }, { two = true })
      follow("chiude quello sotto") { one = false }
      // Il passaggio di un foglio al posto di un altro: si guarda da quando il nuovo è arrivato.
      open({ one = true })
      follow("uno al posto dell'altro", from = 24) { one = false; two = true }
      open({ one = true }, { two = true }, { three = true })
      follow("tre, escono i due sotto") { one = false; two = false }
      if (!all) continue
      open({ one = true }, { two = true })
      val stillShot = glass()
      val back = compose.activity.onBackPressedDispatcher
      ui { back.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, BackEventCompat.EDGE_LEFT)) }
      frames(2)
      follow("gesto predittivo", passing = Gesture) { back.dispatchOnBackProgressed(BackEventCompat(90f, 300f, .6f, BackEventCompat.EDGE_LEFT)) }
      follow("gesto annullato mentre quello sotto esce") { one = false; back.dispatchOnBackCancelled() }
      println("AA1 $mode $which dopo il gesto: ${distance(stillShot, glass())}")
      open({ one = true }, { two = true }, { three = true })
      follow("tre, esce il primo") { one = false }
      follow("tre, esce il secondo") { two = false }
      open({ one = true }, { two = true }, { three = true })
      follow("tre, esce quello in mezzo") { two = false }
      follow("poi il primo") { one = false }
      ui { full = true }
      open({ one = true }, { two = true })
      follow("chiude la pagina sotto") { one = false }
      ui { full = false; below = Color(0xFF20A040) }
      open({ one = true }, { two = true })
      follow("colori diversi") { one = false }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test @Config(qualifiers = OrderTablet) fun tabletChiaro() = orders(listOf(ThemeMode.LIGHT), all = true)
  @Test @Config(qualifiers = OrderTablet) fun tabletScuro() = orders(listOf(ThemeMode.DARK), all = true)
  @Test @Config(qualifiers = OrderTablet) fun tabletAmoled() = orders(listOf(ThemeMode.AMOLED), all = false)
  @Test @Config(qualifiers = OrderPhone) fun telefono() = orders(listOf(ThemeMode.LIGHT, ThemeMode.DARK), all = false)

  /** Un foglio che esce e si riapre sopra quello arrivato nel frattempo si legge come se ci fosse nato. */
  @Test @Config(qualifiers = OrderTablet) fun riapertoMentreEsce() {
    scene()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which }
      open({ three = true }, { two = true })
      val born = glass()
      open({ two = true })
      ui { two = false; three = true }
      frames(10)
      drawOnly()
      ui { two = true }
      rest()
      val reopened = glass()
      val line = "AA1 $mode $which riaperto mentre esce: ${hex(reopened)} invece di ${hex(born)}"
      println(line)
      if (distance(born, reopened) > Same) failures += line
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  /** Con le animazioni spente: prima e dopo, senza un terzo aspetto in mezzo. */
  @Test @Config(qualifiers = OrderTablet) fun animazioniSpente() {
    still = true
    scene()
    for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED)) for (which in Kind.entries) {
      reset()
      ui { theme = mode; kind = which; below = Color(0xFF20A040) }
      rest()
      closedAndSettled = true
      for (swap in listOf(false, true)) {
        if (swap) open({ one = true }) else open({ one = true }, { two = true })
        val before = glass()
        ui { one = false; two = true }
        var prev = before
        val seen = List(30) { idx ->
          val dirty = stepFrameDirty()
          if (idx == 0 || dirty) {
            cachedGlass = null
            glass().also { prev = it }
          } else {
            prev
          }
        }
        rest()
        cachedGlass = null
        val after = glass()
        // Il foglio nuovo compare in qualche fotogramma, quando il vetro ha letto il suo sfondo, come ogni foglio (M1c3).
        // Da lì in poi, e dal primo fotogramma per un foglio già aperto, ce n'è uno solo: quello giusto.
        val arrived = if (swap) 10 else 0
        val odd = seen.indices.firstOrNull { i ->
          i >= arrived && distance(seen[i], after) > Same && (swap || distance(seen[i], before) > Same)
        } ?: -1
        val changes = seen.drop(arrived).zipWithNext().count { (a, b) -> distance(a, b) > Same }
        val line = "AA1 spente $mode $which cambio=$swap: ${hex(before)} > " + seen.take(8).joinToString(" ") { hex(it) } +
          " > ${hex(after)}, fuori posto $odd, cambi $changes"
        println(line)
        if (odd >= 0 || changes > 1) failures += line
      }
    }
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  /** AA-5 · Il foglio porta lo strato della registrazione solo se sopra c'è chi lo legge. */
  @Test @Config(qualifiers = OrderTablet) fun senzaLettoreNienteStrato() {
    scene()
    fun SemanticsNode.holds(title: String): Boolean =
      children.any { it.config.getOrNull(SemanticsProperties.PaneTitle) == title || it.holds(title) }
    fun recorded(title: String) = R39MG24MorphMenuBench.allNodes(compose).filter { it.holds(title) }
      .count { node -> node.layoutInfo.getModifierInfo().any { it.modifier.javaClass.simpleName == "LayerBackdropElement" } }
    open({ one = true })
    assertEquals("un foglio solo", 0, recorded("Sotto"))
    open({ one = true }, { two = true })
    assertEquals("sotto un altro foglio", 1, recorded("Sotto"))
    assertEquals("quello in cima", 0, recorded("Sopra 260"))
    ui { two = false }
    rest()
    assertEquals("di nuovo solo", 0, recorded("Sotto"))
  }

  private companion object {
    val Page = Color(0xFFE08020)

    /** A cose ferme: l'arrotondamento dei colori, e il velo che finisce di schiarirsi. */
    const val Same = 3

    /** Il gesto solleva il foglio di colpo da 0 a 0,6: il velo sotto si schiarisce in un fotogramma. */
    const val Gesture = 8

    /** I fotogrammi in cui il foglio che esce passa ancora sotto il vetro. La sua uscita ne dura 33. */
    const val PassingFrames = 20

    val UpdateDisplayList = View::class.java.getDeclaredMethod("updateDisplayListIfDirty").apply {
      isAccessible = true
    }
  }
}
