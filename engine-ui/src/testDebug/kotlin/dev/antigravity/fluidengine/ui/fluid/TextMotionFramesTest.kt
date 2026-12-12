package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import android.graphics.RenderNode
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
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

// Il tempo del testo è quello dato a Compose, indipendente dal passo del looper di Robolectric.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], manifest = Config.NONE, qualifiers = "it-rIT-w360dp-h480dp-xhdpi")
class TextMotionFramesTest {
  private val frames = BroadcastFrameClock()
  private val main = shadowOf(Looper.getMainLooper())
  private val rows = linkedMapOf<String, Int>()

  @Composable
  private fun row(name: String, content: @Composable () -> Unit) {
    Box(Modifier.width(300.dp).height(44.dp).onGloballyPositioned {
      rows[name] = it.positionInWindow().y.toInt()
    }.padding(6.dp)) { content() }
  }

  private fun record(
    name: String,
    hz: Int,
    stall: Long,
    content: @Composable () -> Unit,
    update: (Int) -> Unit = {},
  ): Map<String, List<Double>> {
    val scope = CoroutineScope(Dispatchers.Main.immediate + frames)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val out = System.getProperty("textMotionOutput")?.let { File(it, "$name-$hz").apply { mkdirs() } }
    val ink = linkedMapOf<String, MutableList<Double>>()
    val times = mutableListOf<Long>()
    try {
      Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
        val activity = controller.get()
        val root = ComposeView(activity)
        root.setParentCompositionContext(recomposer)
        root.setContent { Column(Modifier.fillMaxSize().background(Color.White).padding(top = 12.dp)) { content() } }
        activity.setContentView(root)
        main.idleFor(Duration.ofMillis(32))
        val window = activity.window
        val view = window.decorView
        val node = RenderNode("testo")
        node.setPosition(0, 0, view.width, view.height)
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(600 * 88)
        for (frame in 0..hz) {
          update(frame)
          Snapshot.sendApplyNotifications()
          main.idle()
          val time = frame * 1_000_000_000L / hz + if (frame == 0) 0L else stall
          times += time
          frames.sendFrame(1_000_000_000L + time)
          Snapshot.sendApplyNotifications()
          main.idleFor(Duration.ofMillis(17))
          val canvas = node.beginRecording()
          try { view.draw(canvas) } finally { node.endRecording() }
          var result = -1
          PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
          main.idle()
          assertEquals(PixelCopy.SUCCESS, result)
          assertTrue(rows.isNotEmpty())
          for ((label, top) in rows) {
            image.getPixels(pixels, 0, 600, 0, top, 600, 88)
            // Con corpo 12 sp, interlinea 16 sp e margine 6 dp, la seconda riga inizia a 44 px.
            val start = if (label == "seconda") 600 * 44 else 0
            ink.getOrPut(label) { mutableListOf() } +=
              (start until pixels.size).sumOf { 255 - (pixels[it] and 255) } / 255.0
          }
          if (out != null) {
            val crop = Bitmap.createBitmap(image, 0, rows.values.min(), 600, rows.values.max() + 88 - rows.values.min())
            File(out, "$frame.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            crop.recycle()
          }
        }
        image.recycle()
        root.disposeComposition()
      }
    } finally {
      recomposer.cancel()
      scope.cancel()
    }
    out?.let {
      File(it, "ink.csv").printWriter().use { csv ->
        csv.println("frame,ns," + ink.keys.joinToString(","))
        times.forEachIndexed { i, t -> csv.println("$i,$t," + ink.values.joinToString(",") { values -> values[i].toString() }) }
      }
    }
    for ((label, values) in ink) {
      assertTrue("$label senza inchiostro", values.last() > 100)
      println("$name $hz $label min=${values.min()} max=${values.max()} fine=${values.last()} intermedi=" +
        values.count { it / values.last() in 0.1..0.9 })
    }
    return ink
  }

  @Test fun normale60() = arrival(60, 0L)
  @Test fun normale120() = arrival(120, 0L)
  @Test fun avvioLento60() = arrival(60, 520_000_000L)
  @Test fun avvioLento120() = arrival(120, 520_000_000L)

  private fun arrival(hz: Int, stall: Long) {
    var version by mutableIntStateOf(0)
    var measure by mutableStateOf(false)
    var compositions = 0
    var frame = -1
    val layouts = mutableListOf<Pair<Int, androidx.compose.ui.unit.IntSize>>()
    val series = record(if (stall == 0L) "normale" else "stallo", hz, stall, content = {
      SideEffect { compositions++ }
      val style = MaterialTheme.typography.titleLarge
      for (scale in listOf(1f, 0.5f, 2f, 0f)) {
        row("x$scale") {
          FluidMotionPolicyProvider(FluidMotionPolicy(scale, scale)) {
            FluidArrivingText("Lunedì è già qui", style = style, color = Color.Black, arrival = FluidTextArrival.Lines)
          }
        }
      }
      row("intero") { FluidArrivingText("Lunedì è già qui", style = style, color = Color.Black) }
      row("dettato") {
        FluidRevealingText(AnnotatedString("Già אבג"), style, Color.Black, Modifier.testTag("voce-$version"),
          animateFirst = true, arrival = FluidTextArrival.Dictation, onTextLayout = { layouts += frame to it.size })
      }
      row("misura") {
        FluidArrivingText("Lunedì è già qui", Modifier.layout { measurable, constraints ->
          if (!measure) layout(0, 0) {} else {
            val child = measurable.measure(constraints)
            layout(child.width, child.height) { child.place(0, 0) }
          }
        }, style = style, color = Color.Black, arrival = FluidTextArrival.Lines)
      }
      row("seconda") {
        FluidArrivingText("CittàLunedì".repeat(6), Modifier.width(160.dp), maxLines = 2,
          style = MaterialTheme.typography.bodySmall, color = Color.Black, arrival = FluidTextArrival.Lines)
      }
    }) {
      frame = it
      if (it == hz / 6) version++
      if (it == hz / 2) measure = true
    }
    println("Misure del dettato a $hz Hz $layouts, composizioni del contenitore $compositions")
    for (name in listOf("x0.0", "intero")) {
      val values = series.getValue(name)
      assertTrue(name, values.all { it == values.last() })
    }
    for (name in listOf("x1.0", "dettato", "misura", "seconda")) {
      val values = series.getValue(name)
      assertTrue("$name a $hz Hz: $values", values.first() < 0.02 * values.last() &&
        values.count { it / values.last() in 0.1..0.9 } >= hz / 7)
    }
    val mid = hz / 5
    fun fraction(name: String) = series.getValue(name).let { it[mid] / it.last() }
    assertTrue("scala 0,5", fraction("x0.5") > 0.90)
    assertTrue("scala 2", fraction("x2.0") < 0.3)
    assertEquals("il tempo non ricompone", 1, compositions)
    assertEquals("la ricomposizione non cambia la misura", 1, layouts.map { it.second }.distinct().size)
    assertTrue("il moto da solo non richiede layout: $layouts", layouts.all { (at, _) -> at <= 0 || at == hz / 6 })
  }

  @Test fun cambi60() = changes(60)
  @Test fun cambi120() = changes(120)

  private fun changes(hz: Int) {
    var value by mutableStateOf("Lunedì")
    val series = record("cambi", hz, 0, content = {
      val style = MaterialTheme.typography.titleLarge
      row("parola") { FluidRevealingText(AnnotatedString(value), style, Color.Black) }
      row("righe") {
        FluidArrivingText(value, style = style, color = Color.Black, animateFirst = false, arrival = FluidTextArrival.Lines)
      }
    }) {
      if (it == 2) value = "Sabato"
      if (it in hz / 2..hz / 2 + hz / 10) value = if (it % 2 == 0) "Venerdì " else "Giovedì "
    }
    for ((name, values) in series) {
      assertTrue("$name non deve sparire a $hz Hz: $values", values.min() > values.first() * 0.12)
      assertTrue("$name senza una seconda scritta piena", values.max() < values.last() * 1.4)
    }
  }
}
