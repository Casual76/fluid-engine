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
  private var clear = false

  private fun scene() {
    compose.setContent {
      FluidTheme(remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val page = if (clear) rememberGlassBackdrop(0.dp) else rememberGlassBackdrop()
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
            Box(Modifier.align(Alignment.Center).size(240.dp, 60.dp).fluidContextMenuAnchor(context).background(Color.Green))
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

  /** [frames] fotogrammi: in ognuno la pagina sta ferma, la pagina nuda non copre i comandi, il testo ha il suo corpo. */
  private fun watch(name: String, frames: Int, content: Boolean = true) {
    val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
    val before = faults.size
    repeat(frames) { i ->
      val image = frame()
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

  /**
   * Il vetro di prima non paga la correzione. La sua cattura nuda della prima fase non si è mai vista (vedi
   * [popUpColVetroDiPrima], verde anche prima), ma teneva la memoria: senza, con 3,3-4,5 MB liberi la cattura vera
   * prendeva la mezza scala invece di un quarto, per ogni fotogramma del viaggio (+52-59 % di pixel). I tetti sono le
   * misure della base `2465590f0`: pixel catturati aprendo e chiudendo il pop-up, a ogni livello di memoria.
   */
  @Test fun vetroDiPrimaCosto() {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    FluidGlassDiagnostics.enabled = true
    try {
      scene()
      val size = Regex("""size=(\d+) x (\d+)""")
      val over = mutableListOf<String>()
      for ((room, ceiling) in Rooms.zip(ClassicPixels)) {
        room(room)
        val from = ShadowLog.getLogsForTag("FluidGlassFrame").size
        popup = true
        watch("vecchio-$room-apre", 30)
        popup = false
        watch("vecchio-$room-chiude", 30)
        val px = ShadowLog.getLogsForTag("FluidGlassFrame").drop(from).map { it.msg }.filter { " kind=capture " in it }
          .sumOf { line -> size.find(line)?.let { it.groupValues[1].toLong() * it.groupValues[2].toLong() } ?: 0L }
        println("AE | costo vetro di prima $room: $px px, tetto $ceiling")
        if (px > ceiling) over += "$room: $px px, tetto $ceiling"
        repeat(30) { frame().recycle() }
      }
      faults.forEach { println("AE | GUASTO $it") }
      assertTrue(faults.joinToString("\n"), faults.isEmpty())
      assertTrue("il vetro di prima cattura più pixel della base: $over", over.isEmpty())
    } finally {
      FluidGlassDiagnostics.enabled = false
    }
  }

  private companion object {
    const val Stripe = 80f
    val Rooms = listOf(9_100_000L, 0L, 2_300_000L, 3_300_000L, 3_600_000L, 4_500_000L)

    /** I pixel catturati dal vetro di prima aprendo e chiudendo il pop-up, sulla base `2465590f0`, livello per livello. */
    val ClassicPixels = listOf(6_479_932L, 1_932_608L, 810_668L, 1_184_764L, 1_184_764L, 2_124_608L)
  }
}
