package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCompactAdaptation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidPresentationMode
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// L'overload corto, una capsula 420 × 126 a y=182 e il pannello alto del lettore.
// Il rosso del campione misura l'opacità del contenuto. Il blu delle lettere include anche la messa a fuoco.
// Riesame del 12 dicembre 2026: anche l'overload lungo senza sorgente e la sorgente dichiarata ma irrisolta partono
// dall'origine geometrica e hanno la rampa; la sorgente risolta resta sulla sua curva. Inversione a 83 + 33 ms.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-420dpi")
class PopoverOriginInkTest {
  @Test fun normale60() = runScene(60)
  @Test fun normale120() = runScene(120)
  @Test fun stallo60() = runScene(60, "stallo")
  @Test fun stallo120() = runScene(120, "stallo")
  @Test fun sorgenteIrrisolta() = runScene(120, "sorgente")
  @Test fun sorgenteRisolta60() = runScene(60, "risolta")
  @Test fun lungoSenzaSorgente60() = runScene(60, "lungo")
  @Test fun lungoSenzaSorgente120() = runScene(120, "lungo")
  @Test fun inversione60() = runScene(60, "inversione")
  @Test fun inversione120() = runScene(120, "inversione")
  @Test fun ridotto60() = runScene(60, "ridotto")

  private fun runScene(hz: Int, scene: String = "normale") {
    val stall = scene == "stallo"
    val reverse = scene == "inversione"
    val out = System.getProperty("textMotionOutput")?.let { File(it, "popover-$scene-$hz").apply { mkdirs() } }
    val main = shadowOf(Looper.getMainLooper())
    val clock = BroadcastFrameClock()
    // Movimento ridotto di sistema: la scala delle animazioni a zero nel contesto del Recomposer.
    val scale = if (scene == "ridotto") object : MotionDurationScale { override val scaleFactor = 0f } else EmptyCoroutineContext
    val scope = CoroutineScope(Dispatchers.Main.immediate + clock + scale)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    var open by mutableStateOf(false)
    val origin = { Rect(330f, 119f, 750f, 245f) }
    val panel = mutableListOf<Int>()
    val text = mutableListOf<Int>()
    val total = if (reverse) hz else hz / 3
    val closeAt = hz / 12
    val reopenAt = closeAt + hz / 30
    val finalClose = hz / 2
    val log = StringBuilder("frame,ns,open,red,blue,scale,compositions,measures\n")
    var compositions = 0
    var measures = 0
    var clicks = 0
    var target: LayoutCoordinates? = null
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    try {
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        val activity = controller.get()
        val root = ComposeView(activity)
        root.setParentCompositionContext(recomposer)
        root.setContent {
          FluidTheme(settings = remember { EngineSettings() }) {
            val host = rememberFluidGlassModalHostState()
            val page = rememberGlassBackdrop()
            CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
              Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White))
                val content: @Composable ColumnScope.() -> Unit = {
                  SideEffect { compositions++ }
                  FluidSheetScaffold(
                    title = "Cuffie",
                    modifier = Modifier.height(625.dp).layout { measurable, constraints ->
                      measures++
                      val child = measurable.measure(constraints)
                      layout(child.width, child.height) { child.place(0, 0) }
                    },
                    maxWidth = 560.dp,
                    insetBottom = false,
                  ) {
                    Box(Modifier.fillMaxWidth().height(100.dp).background(Color.Red)
                      .onGloballyPositioned { target = it }
                      .clickable(remember { MutableInteractionSource() }, indication = null) { clicks++ })
                    Text("Lunedì, qualità audio", color = Color.Blue, style = MaterialTheme.typography.titleLarge)
                  }
                }
                when (scene) {
                  "sorgente", "risolta" -> {
                    val namespace = rememberFluidGlassNamespace()
                    if (scene == "risolta") {
                      // La stessa capsula, ma registrata: la sorgente si risolve e guida il viaggio.
                      Box(Modifier.offset { IntOffset(330, 119) }.size(160.dp, 48.dp)
                        .fluidTransitionSource("capsula", namespace, ContinuousCornerShape(24.dp)).background(Color.Gray))
                    }
                    FluidGlassModalPortal(
                      open, {}, origin,
                      source = remember { FluidTransitionSource(if (scene == "risolta") "capsula" else "assente", namespace) },
                      mode = FluidPresentationMode.Modal, compactAdaptation = FluidCompactAdaptation.Popover,
                      content = content,
                    )
                  }
                  // Overload lungo, nessuna sorgente, solo l'origine geometrica: modalità Parallel di serie.
                  "lungo" -> FluidGlassModalPortal(open, {}, origin, compactAdaptation = FluidCompactAdaptation.Popover, content = content)
                  else -> FluidGlassModalPortal(open, {}, origin, content = content)
                }
                FluidGlassModalHost(host, page)
              }
            }
          }
        }
        activity.setContentView(root)
        fun tick(time: Long) {
          Snapshot.sendApplyNotifications()
          main.idle()
          clock.sendFrame(1_000_000_000L + time)
          Snapshot.sendApplyNotifications()
          main.idleFor(Duration.ofMillis(17))
        }
        repeat(5) { tick((it - 5L) * 1_000_000_000L / hz) }
        assertEquals("contenuto composto prima dell'apertura", 0, compositions)
        val window = activity.window
        val view = window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val node = RenderNode("origine")
        node.setPosition(0, 0, image.width, image.height)
        val row = IntArray(image.width)
        open = true
        for (frame in 0..total) {
          if (reverse) {
            if (frame == closeAt) open = false
            if (frame == reopenAt) open = true
            if (frame == finalClose) open = false
          }
          val time = frame * 1_000_000_000L / hz + if (stall && frame >= 4) 98_200_000L - 1_000_000_000L / hz else 0L
          tick(time)
          val canvas = node.beginRecording()
          try { view.draw(canvas) } finally { node.endRecording() }
          var result = -1
          PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
          main.idle()
          assertEquals(PixelCopy.SUCCESS, result)
          var red = 0
          var blue = 0
          for (y in 0 until image.height / 2 step 2) {
            image.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices step 2) {
              val r = row[x] shr 16 and 255
              val g = row[x] shr 8 and 255
              val b = row[x] and 255
              red = maxOf(red, r - maxOf(g, b))
              blue = maxOf(blue, b - maxOf(g, r))
            }
          }
          panel += red
          text += blue
          // In chiusura il contenuto si stacca: niente misura della scala.
          val scale = target?.takeIf { it.isAttached }?.let { c ->
            (c.localToRoot(Offset(c.size.width.toFloat(), 0f)).x - c.localToRoot(Offset.Zero).x) / c.size.width
          }
          log.appendLine("$frame,$time,$open,$red,$blue,$scale,$compositions,$measures")
          if (out != null) File(out, "$frame.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
          if (!reverse && frame == hz / 8) {
            val c = checkNotNull(target)
            val center = c.localToWindow(Offset(c.size.width / 2f, c.size.height / 2f))
            val now = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
              val event = MotionEvent.obtain(now, now, action, center.x, center.y, 0)
              try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
            }
          }
        }
        if (out != null) File(out, "ink.csv").writeText(log.toString())
        println("Origine $scene $hz Hz ${image.width} × ${image.height} $compositions composizioni, $measures misure, $clicks tocchi\n$log")
        image.recycle()
        root.disposeComposition()
      }
    } finally {
      recomposer.cancel()
      scope.cancel()
      FluidGlassDiagnostics.resetForTesting()
    }
    val steps = panel.count { it in 26..229 }
    if (reverse) {
      // Il primo fotogramma dopo ogni inversione mostra ancora la corsa di prima (la pipeline è indietro di uno).
      val rises = (reopenAt + 1 until finalClose).map { panel[it] - panel[it - 1] }
      for (i in reopenAt + 2 until finalClose) assertTrue("in riapertura scende al fotogramma $i: $panel", panel[i] - panel[i - 1] >= -3)
      for (i in closeAt + 2 until reopenAt) assertTrue("in chiusura sale al fotogramma $i: $panel", panel[i] - panel[i - 1] <= 3)
      // Sulla base dc1dc4b6 la riapertura saliva al più di 72 (60 Hz) e 45 (120 Hz) per fotogramma.
      val limit = if (hz == 60) 72 else 45
      assertTrue("in riapertura il contenuto scatta di ${rises.max()} in un fotogramma: $panel", rises.max() <= limit)
      // Ripresa con pendenza (12 dicembre 2026, terzo giro). Il picco della rampa d'apertura è 1,5 / 180 ms dell'inchiostro.
      // In conteggi interi del campione: 35 a 60 Hz, 18 a 120 Hz, con 1/255 di tolleranza.
      val peak = 1.5 * 255 * 1000.0 / hz / 180.0
      assertTrue("la riapertura supera il picco dell'apertura ($peak): ${rises.max()}", rises.max() <= Math.round(peak) + 1)
      // La rampa comincia dove la chiusura smette di scendere: da lì esce subito dalla zona quasi vuota.
      val start = (reopenAt + 1 until finalClose).first { panel[it] >= panel[it - 1] }
      val empty = (reopenAt + 1 until finalClose).filter { panel[it] < 26 }
      val emptyAfterStart = empty.count { it > start }
      val full = (reopenAt + 1 until finalClose).first { panel[it] >= 254 }
      println("Inversione $hz Hz: inizio rampa f$start, sotto 26 dopo l'inversione $empty, dopo l'inizio $emptyAfterStart, " +
        "primo passo ${panel[start + 1] - panel[start]}, pieno f$full")
      assertTrue("la rampa riparte piatta: ${panel[start + 1] - panel[start]} contro $peak", panel[start + 1] - panel[start] >= 0.8 * peak)
      assertTrue("la riapertura resta quasi vuota per $emptyAfterStart fotogrammi: $panel", emptyAfterStart <= 1)
      // Su 21f97aa0 tornava piena al fotogramma 19 (60 Hz) e 37 (120 Hz).
      assertTrue("la riapertura torna piena tardi, al fotogramma $full", full <= if (hz == 60) 19 else 37)
      assertTrue("richiusura completa: $panel", panel.last() <= 3)
      return
    }
    assertEquals("il tocco arriva durante l’apertura", 1, clicks)
    assertTrue(panel.last() >= 245 && text.last() >= 235)
    if (scene == "ridotto") {
      assertTrue("movimento ridotto: nessuna rampa del contenuto: $panel", steps <= 2)
    } else if (scene == "risolta") {
      assertTrue("la sorgente risolta conserva la sua curva: $panel", steps <= 7)
    } else {
      assertTrue("passaggio del contenuto troppo breve: $panel", steps >= hz * 0.075)
      assertTrue("lettere a fuoco di colpo: $text", text.count { it in 26..229 } >= hz * 0.06)
    }
  }
}
