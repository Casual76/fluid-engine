@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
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
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.ReflectionHelpers

/**
 * R39-AE · Aprendo un pop-up la pagina non scatta (Tab S9, build `2465590f0`). Per 100-160 ms la pagina nuda stava in alto a
 * sinistra del margine della smerigliatura, sopra il velo e i comandi, e il testo del pannello galleggiava senza corpo: il
 * palco di Fluid-physics, grande quanto la finestra, rigiocava una cattura registrata a intensità zero (niente filtro e
 * niente margine) mentre quella vera aspettava la memoria.
 *
 * L'host vero, coi pixel della finestra, a più livelli di memoria libera ([Rooms]). In ogni fotogramma: i bordi delle
 * strisce stanno solo dove li mette la pagina; la pagina nitida non copre i comandi; sotto il testo c'è il corpo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h640dp-xhdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class R39AEPaginaFermaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var frameLog: Lazy<Boolean>
  private var previousFrameLog: Any? = null
  private var shaders: CV05GroupShaders? = null
  private val warm = FluidGlassDiagnostics.warmUpEnabled
  private var held: AutoCloseable? = null

  @Before fun start() {
    frameLog = ReflectionHelpers.getStaticField(GlassFrameDiagnostics::class.java, "enabled\$delegate")
    previousFrameLog = ReflectionHelpers.getField(frameLog, "_value")
    ReflectionHelpers.setField(frameLog, "_value", true)
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    FluidGlassDiagnostics.warmUpEnabled = false
    shaders = CV05GroupShaders()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.thumbnailReaderForTesting = R39GlassLegibilityBench::renderThumbnail
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    held?.close()
    shaders?.close()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.warmUpEnabled = warm
    ReflectionHelpers.setField(frameLog, "_value", previousFrameLog)
  }

  private var popup by mutableStateOf(false)
  private var second by mutableStateOf(false)
  private var sheet by mutableStateOf(false)
  private lateinit var context: FluidContextMenuController
  private var ink = Rect.Zero
  private var expand by mutableStateOf(false)
  private var withExpand = false
  private var anchor = Rect.Zero

  private fun scene() {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = rememberGlassBackdrop()
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White).drawBehind {
              var x = Stripe
              while (x < size.width) {
                drawRect(Color.Blue, Offset(x, 0f), Size(Stripe, size.height))
                x += Stripe * 2
              }
            })
            // Un comando della pagina fuori dalla registrazione, come i tasti della barra.
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(40.dp).background(Color.Red))
            FluidGlassModalPortal(visible = popup, onDismissRequest = { popup = false }, paneTitle = "Pop-up") { Content(page) }
            FluidGlassModalPortal(visible = second, onDismissRequest = { second = false }, paneTitle = "Secondo") { Content(page) }
            FluidGlassModalPortal(visible = sheet, onDismissRequest = { sheet = false },
              presentation = FluidGlassModalPresentation.Sheet, paneTitle = "Foglio") { Content(page) }
            context = rememberFluidContextMenu(actions = { List(4) { FluidContextAction(label = "Voce $it") {} } })
            Box(Modifier.align(Alignment.Center).size(240.dp, 60.dp).onGloballyPositioned { anchor = it.boundsInWindow() }
              .fluidContextMenuAnchor(context).background(Color.Green))
            if (withExpand) FluidGlassModalPortal(visible = expand, onDismissRequest = { expand = false }, origin = { anchor },
              presentation = FluidGlassModalPresentation.Expand, paneTitle = "Espande") { Content(page) }
            FluidGlassModalHost(host, backdrop = page)
          }
        }
      }
    }
    repeat(20) { frame().recycle() }
  }

  /** Un segno nero al posto del testo, e un tasto di vetro che legge il materiale del pannello. */
  @Composable private fun Content(page: GlassBackdropState) {
    Box(Modifier.fillMaxWidth().height(200.dp)) {
      FluidGlassIconButton(onClick = {}, size = 48.dp, backdrop = page) {}
      Box(Modifier.align(Alignment.Center).size(24.dp).onGloballyPositioned { ink = it.boundsInWindow() }.background(Color.Black))
    }
  }

  private fun frame(): Bitmap {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    return R39GlassLegibilityBench.capture(compose.activity.window)
  }

  /** Lascia libero nel registro del vetro solo [room]. */
  private fun room(room: Long) {
    held?.close()
    val budget = FluidGlassResources.get(compose.activity).also { it.refresh() }.budget
    val glass = budget.usage(FluidMemoryCategory.GLASS)
    val free = glass.limitBytes - glass.usedBytes
    held = budget.tryReserve(FluidMemoryCategory.GLASS, free - room)
    heldBytes = if (held != null) free - room else 0L
    println("AE | posto $room limite ${glass.limitBytes} usati ${glass.usedBytes} tenuti ${held != null}")
  }

  private class Reading(val steps: List<Int>, val sharp: Int, val bar: Int)

  /** I gradini netti della riga [y] (blu contro bianco, sul rosso): dove, e quanto il più alto. */
  private fun read(image: Bitmap, y: Int, from: Int = 0, to: Int = image.width): Reading {
    val row = IntArray(image.width).also { image.getPixels(it, 0, image.width, 0, y, image.width, 1) }
    fun jump(x: Int) = abs((row[x] shr 16 and 255) - (row[x - 1] shr 16 and 255))
    val steps = (from + 2 until to - 1).filter { jump(it) > 24 }
    // Quanto cambia in otto pixel: 255 la pagina nuda (anche registrata a mezza scala), un centinaio sotto la sfocatura del velo.
    val sharp = (from + 4 until to - 4).maxOf { x -> abs((row[x + 4] shr 16 and 255) - (row[x - 4] shr 16 and 255)) }
    val c = image.getPixel(20, 40)
    return Reading(steps, sharp, (c shr 16 and 255) - (c and 255))
  }

  private val faults = mutableListOf<String>()
  private var heldBytes = 0L
  private var peak = 0L

  /** I byte del vetro nel registro, senza quelli tenuti dalla prova. */
  private fun glassUsed(): Long =
    FluidGlassResources.get(compose.activity).budget.usage(FluidMemoryCategory.GLASS).usedBytes - heldBytes

  /** [frames] fotogrammi: in ognuno la pagina sta ferma, la pagina nuda non copre i comandi, il testo ha il suo corpo. */
  private fun watch(name: String, frames: Int, content: Boolean = true) {
    val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
    val before = faults.size
    repeat(frames) { i ->
      val image = frame()
      peak = maxOf(peak, glassUsed())
      val out = read(image, 110)
      val moved = out.steps.filter { (it + 1) % Stripe.toInt() > 2 }
      val line = StringBuilder("$name %02d alto ${out.sharp} barra ${out.bar}".format(i))
      if (moved.isNotEmpty()) faults += "$line: pagina spostata $moved"
      if (out.sharp > out.bar + 140) faults += "$line: pagina nitida sopra i comandi"
      if (content && !ink.isEmpty && ink.center.y + 61 < image.height) {
        val c = ink.center
        val mark = image.getPixel(c.x.toInt(), c.y.toInt())
        val inside = read(image, c.y.toInt() + 60, c.x.toInt() - 150, c.x.toInt() + 150).sharp
        line.append(" dentro $inside testo %06x".format(mark and 0xffffff))
        if (maxOf(mark shr 16 and 255, mark shr 8 and 255, mark and 255) < 120 && inside > 120) faults += "$line: testo senza corpo"
      }
      println("AE | $line")
      if (faults.size > before && i < 14) File("build/r39-ae").apply { mkdirs() }
        .let { File(it, "$name-%02d.png".format(i)) }.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
      image.recycle()
    }
    ShadowLog.getLogsForTag("FluidGlassFrame").drop(from).filter { " kind=capture " in it.msg || " kind=glassFloor " in it.msg }
      .forEach { println("AE | log " + it.msg.substringAfter("kind=").take(120)) }
  }

  private fun sweep(name: String, block: (String) -> Unit) {
    scene()
    for (room in Rooms) {
      room(room)
      block("$name-$room")
      repeat(30) { frame().recycle() }
    }
    faults.forEach { println("AE | GUASTO $it") }
    assertTrue(faults.joinToString("\n"), faults.isEmpty())
  }

  @Test fun popUpCentrato() = sweep("popup") {
    popup = true
    watch("$it-apre", 30)
    popup = false
    watch("$it-chiude", 18)
  }

  /** Senza gli shader, il vetro di prima: la stessa finestra passa dall'altra strada di Fluid-physics. */
  @Test fun popUpColVetroDiPrima() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    popUpCentrato()
  }

  @Test fun indietroAnnullato() = sweep("indietro") {
    popup = true
    watch("$it-apre", 12)
    back(it)
    popup = false
    watch("$it-chiude", 18)
  }

  private fun back(name: String) {
    val dispatcher = compose.activity.onBackPressedDispatcher
    fun event(p: Float) = BackEventCompat(p * 300f, 300f, p, BackEventCompat.EDGE_LEFT)
    compose.runOnUiThread { dispatcher.dispatchOnBackStarted(event(0f)) }
    for (p in listOf(.2f, .5f, .9f, 1f)) {
      compose.runOnUiThread { dispatcher.dispatchOnBackProgressed(event(p)) }
      watch("$name-gesto$p", 2)
    }
    compose.runOnUiThread { dispatcher.dispatchOnBackCancelled() }
    watch("$name-annulla", 12)
  }

  @Test fun secondoPopUp() = sweep("secondo") {
    popup = true
    watch("$it-primo", 20)
    second = true
    watch("$it-apre", 24)
    second = false
    watch("$it-chiude", 18)
    popup = false
  }

  @Test fun riapertoMentreSiChiude() = sweep("riaperto") {
    popup = true
    watch("$it-apre", 12)
    popup = false
    watch("$it-chiude", 6)
    popup = true
    watch("$it-riapre", 20)
    popup = false
  }

  @Test fun foglio() = sweep("foglio") {
    sheet = true
    watch("$it-apre", 40)
    sheet = false
    watch("$it-chiude", 30)
  }

  @Test fun menuContestuale() = sweep("menu") {
    compose.runOnUiThread { context.open() }
    watch("$it-apre", 40, content = false)
    compose.runOnUiThread { context.dismiss() }
    watch("$it-chiude", 30, content = false)
  }

  private class Cost(val pixels: Long, val peak: Long)

  /**
   * Il costo della correzione, livello per livello: i pixel catturati (i log `kind=capture`) e il picco dei byte del vetro
   * nel registro, aprendo e chiudendo con [steps]. Nessuno dei due supera la base `2465590f0` ([ceilings]).
   */
  private fun costs(name: String, classic: Boolean, rooms: List<Long>, ceilings: List<Cost>, steps: (String) -> Unit) {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = !classic)
    FluidGlassDiagnostics.enabled = true
    try {
      scene()
      val size = Regex("""size=(\d+) x (\d+)""")
      val over = mutableListOf<String>()
      for ((room, ceiling) in rooms.zip(ceilings)) {
        room(room)
        val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
        peak = 0L
        steps("$name-$room")
        val px = ShadowLog.getLogsForTag("FluidGlassFrame").drop(from).map { it.msg }.filter { " kind=capture " in it }
          .sumOf { line -> size.find(line)?.let { it.groupValues[1].toLong() * it.groupValues[2].toLong() } ?: 0L }
        println("AE | costo $name $room: $px px, picco $peak, tetto ${ceiling.pixels} px e ${ceiling.peak}")
        if (px > ceiling.pixels) over += "$room: $px px, tetto ${ceiling.pixels}"
        if (peak > ceiling.peak) over += "$room: picco $peak, tetto ${ceiling.peak}"
        repeat(30) { frame().recycle() }
      }
      faults.forEach { println("AE | GUASTO $it") }
      assertTrue(faults.joinToString("\n"), faults.isEmpty())
      assertTrue("$name costa più della base: $over", over.isEmpty())
    } finally {
      FluidGlassDiagnostics.enabled = false
    }
  }

  private val popupSteps: (String) -> Unit = { popup = true; watch("$it-apre", 30); popup = false; watch("$it-chiude", 30) }

  /**
   * Il vetro di prima non paga la correzione. La sua cattura nuda della prima fase non si è mai vista (vedi
   * [popUpColVetroDiPrima], verde anche prima), ma teneva la memoria: senza, con 3,3-4,5 MB liberi la cattura vera
   * prendeva la mezza scala invece di un quarto, per ogni fotogramma del viaggio (+52-59 % di pixel).
   */
  @Test fun vetroDiPrimaCosto() = costs("vecchio-popup", classic = true, Rooms, ClassicPopup, popupSteps)

  /** Il vetro di prima nel menu contestuale, con la card che divide la memoria. */
  @Test fun vetroDiPrimaMenuCosto() = costs("vecchio-menu", classic = true, Rooms, ClassicMenu) {
    compose.runOnUiThread { context.open() }
    watch("$it-apre", 40, content = false)
    compose.runOnUiThread { context.dismiss() }
    watch("$it-chiude", 30, content = false)
  }

  /**
   * Il vetro nuovo, da 0 a 20 MB liberi. Senza la cattura nuda della prima fase, fra 10 e 20 MB liberi il palco prendeva
   * la piena scala invece della metà: picco del vetro da 8,2 a 14 MB (secondo critico di R39-AE).
   */
  @Test fun vetroNuovoCosto() = costs("nuovo-popup", classic = false, AllRooms, NewPopup, popupSteps)

  @Test fun vetroNuovoMenuCosto() = costs("nuovo-menu", classic = false, AllRooms, NewMenu) {
    compose.runOnUiThread { context.open() }
    watch("$it-apre", 40, content = false)
    compose.runOnUiThread { context.dismiss() }
    watch("$it-chiude", 30, content = false)
  }

  @Test fun vetroNuovoEspandeCosto() {
    withExpand = true
    costs("nuovo-espande", classic = false, AllRooms, NewExpand) {
      expand = true
      watch("$it-apre", 30)
      expand = false
      watch("$it-chiude", 30)
    }
  }

  private companion object {
    const val Stripe = 80f
    val Rooms = listOf(9_100_000L, 0L, 2_300_000L, 3_300_000L, 3_600_000L, 4_500_000L)

    val AllRooms = Rooms + listOf(14_000_000L, 20_000_000L)

    // I costi della base `2465590f0`, livello per livello: pixel catturati e picco del vetro nel registro. Col vetro di prima
    // la correzione non cambia niente: la stessa misura, al pixel.
    val ClassicPopup = listOf(
      Cost(6_479_932, 6_590_464), Cost(1_932_608, 0), Cost(810_668, 2_193_152),
      Cost(1_184_764, 3_072_000), Cost(1_184_764, 3_072_000), Cost(2_124_608, 3_072_000),
    )
    val ClassicMenu = listOf(
      Cost(15_315_916, 6_387_712), Cost(6_306_284, 0), Cost(3_315_236, 2_234_112),
      Cost(3_984_668, 3_143_680), Cost(5_218_784, 3_338_240), Cost(5_410_784, 4_096_000),
    )
    // Col vetro nuovo, [AllRooms]. Dove c'è «R» la base era rotta (pagina nuda o spostata, testo senza corpo: 15 fotogrammi
    // nel pop-up, 113 nell'Expand, una ventina nel menu a 2,3 MB, con la pagina nitida dentro il menu) e costava meno
    // perché rigiocava la cattura nuda: lì il tetto è la misura della correzione, che la butta e ne fa una giusta.
    /**
     * Il menu del vetro nuovo a 9,1 e a 14 MB cambia da un giro all'altro con lo stesso motore, secondo le prove girate
     * prima nello stesso processo (6.709.716 o 7.488.540 px; 8.805.152 o 9.143.100 px): lì si stampa e non si confronta.
     */
    private val Unsteady = Cost(Long.MAX_VALUE, Long.MAX_VALUE)
    val NewPopup = listOf(
      Cost(2_457_248, 9_048_064), Cost(686_208, 0), Cost(878_208, 2_048_000), Cost(1_070_208, 3_215_360) /* R */,
      Cost(1_070_208, 3_215_360) /* R */, Cost(1_070_208, 3_215_360), Cost(2_690_028, 8_192_000), Cost(4_746_512, 13_971_200),
    )
    val NewMenu = listOf(
      Unsteady, Cost(3_369_088, 0), Cost(3_452_288, 2_296_832) /* R */, Cost(3_167_360, 3_286_016),
      Cost(3_224_320, 3_562_496), Cost(3_561_088, 3_974_144), Unsteady, Cost(23_448_336, 14_158_336),
    )
    val NewExpand = listOf(
      Cost(2_468_768, 9_048_064), Cost(697_728, 0), Cost(889_728, 2_048_000), Cost(1_081_728, 3_215_360) /* R */,
      Cost(1_081_728, 3_215_360) /* R */, Cost(1_081_728, 3_215_360), Cost(2_261_668, 8_192_000), Cost(2_261_668, 8_192_000),
    )
  }
}
