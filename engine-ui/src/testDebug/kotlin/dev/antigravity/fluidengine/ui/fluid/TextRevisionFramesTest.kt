package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
import java.util.Locale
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

/**
 * Riesame del 12 dicembre 2026 (prove del revisore, portate qui): stallo in corsa, movimento ridotto acceso a metà e
 * revisione del dettato con la parola successiva ancora in arrivo. Si misura l'inchiostro della sola zona di «mondo».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], manifest = Config.NONE, qualifiers = "it-rIT-w360dp-h480dp-xhdpi")
class TextRevisionFramesTest {
  private val frames = BroadcastFrameClock()
  private val main = shadowOf(Looper.getMainLooper())
  private val rows = linkedMapOf<String, Int>()
  private var fromX = 0

  @Composable
  private fun row(name: String, content: @Composable () -> Unit) {
    Box(Modifier.width(300.dp).height(44.dp).onGloballyPositioned { rows[name] = it.positionInWindow().y.toInt() }
      .padding(6.dp)) { content() }
  }

  private fun record(name: String, hz: Int, times: (Int) -> Long, count: Int, content: @Composable () -> Unit,
    update: (Int) -> Unit): Map<String, List<Double>> {
    val scope = CoroutineScope(Dispatchers.Main.immediate + frames)
    val recomposer = Recomposer(scope.coroutineContext)
    scope.launch { recomposer.runRecomposeAndApplyChanges() }
    val out = System.getProperty("textMotionOutput")?.let { File(it, "$name-$hz").apply { mkdirs() } }
    val ink = linkedMapOf<String, MutableList<Double>>()
    val stamps = mutableListOf<Long>()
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
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(600 * 88)
        for (frame in 0 until count) {
          update(frame)
          Snapshot.sendApplyNotifications()
          main.idle()
          val time = times(frame)
          stamps += time
          frames.sendFrame(1_000_000_000L + time)
          Snapshot.sendApplyNotifications()
          main.idleFor(Duration.ofMillis(17))
          var result = -1
          PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
          main.idle()
          assertEquals(PixelCopy.SUCCESS, result)
          for ((label, top) in rows) {
            image.getPixels(pixels, 0, 600, 0, top, 600, 88)
            val x0 = if (label == "coda" || label == "pari") fromX else 0
            var sum = 0.0
            for (y in 0 until 88) for (x in x0 until 600) sum += 255 - (pixels[y * 600 + x] and 255)
            ink.getOrPut(label) { mutableListOf() } += sum / 255.0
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
        stamps.forEachIndexed { i, t -> csv.println("$i,$t," + ink.values.joinToString(",") { v -> "%.2f".format(Locale.ROOT, v[i]) }) }
      }
    }
    return ink
  }

  @Test fun stalloInCorsa60() = midStall(60)
  @Test fun stalloInCorsa120() = midStall(120)

  /** Uno stallo di 98,2 ms a 100 ms dall'inizio dell'arrivo, poi cadenza regolare; e «Riduci movimento» acceso a metà. */
  private fun midStall(hz: Int) {
    val period = 1_000_000_000L / hz
    val k = hz / 10
    val stall = 98_200_000L - period
    var policy by mutableStateOf(FluidMotionPolicy(1f, 1f))
    val ink = record("stallo-corsa", hz, { f -> f * period + if (f >= k) stall else 0L }, hz, content = {
      val style = MaterialTheme.typography.titleLarge
      row("righe") { FluidArrivingText("Lunedì è già qui", style = style, color = Color.Black, arrival = FluidTextArrival.Lines) }
      row("flusso") {
        FluidRevealingText(AnnotatedString("Già qui oggi"), style, Color.Black, animateFirst = true)
      }
      row("ridotto") {
        FluidMotionPolicyProvider(policy) {
          FluidArrivingText("Lunedì è già qui", style = style, color = Color.Black, arrival = FluidTextArrival.Lines)
        }
      }
    }) { if (it == k) policy = FluidMotionPolicy(0f, 0f) }
    for (name in listOf("righe", "flusso")) {
      val v = ink.getValue(name).map { it / ink.getValue(name).last() }
      val deltas = v.zipWithNext { a, b -> b - a }
      val atStall = deltas[k - 1]
      val regular = deltas.filterIndexed { i, _ -> i != k - 1 }.max()
      println("REVISIONE stallo-corsa $name $hz Hz salto allo stallo=${"%.3f".format(atStall)} massimo regolare=${"%.3f".format(regular)} " +
        "prima=${"%.3f".format(v[k - 1])} dopo=${"%.3f".format(v[k])} serie=${v.joinToString(" ") { "%.2f".format(it) }}")
      assertTrue("$name a $hz Hz: lo stallo in corsa consuma l'arrivo ($atStall contro $regular)",
        atStall <= regular * (33_400_000.0 / period) * 1.3)
    }
    val reduced = ink.getValue("ridotto")
    println("REVISIONE ridotto-a-meta $hz Hz ${reduced.joinToString(" ") { "%.1f".format(it) }}")
    assertTrue("movimento ridotto acceso a metà: testo pieno e fermo", reduced.drop(k + 1).all { it == reduced.last() })
  }

  @Test fun revisioneDettato60() = revision(60)
  @Test fun revisioneDettato120() = revision(120)
  @Test fun revisioneTardi60() = revision(60, 35)
  @Test fun revisioneTardi120() = revision(120, 35)

  /**
   * Dettatura: «Ciao» già letto, poi «mondo» in arrivo; a 150 ms (o 350 ms) il riconoscitore corregge la parola già letta
   * («Ciaa mondo»). Si misura l'inchiostro della sola zona di «mondo», accanto a una riga di controllo senza revisione.
   * Il limite del revisore sul massimo nei 100 ms dopo la revisione contava come salto anche la crescita normale della
   * parola al 15%: qui ogni fotogramma si confronta con il controllo.
   */
  private fun revision(hz: Int, percent: Int = 15) {
    val period = 1_000_000_000L / hz
    var value by mutableStateOf("Ciao")
    var plain by mutableStateOf("Ciao")
    val change = 2 + hz * percent / 100
    val ink = record("revisione-$percent", hz, { f -> f * period }, hz, content = {
      val style = MaterialTheme.typography.titleLarge
      row("coda") {
        FluidRevealingText(AnnotatedString(value), style, Color.Black, arrival = FluidTextArrival.Dictation,
          onTextLayout = { if (it.layoutInput.text.text.length >= 10) fromX = it.getHorizontalPosition(5, true).toInt() + 12 })
      }
      row("pari") { FluidRevealingText(AnnotatedString(plain), style, Color.Black, arrival = FluidTextArrival.Dictation) }
    }) {
      if (it == 2) {
        value = "Ciao mondo"
        plain = "Ciao mondo"
      }
      if (it == change) value = "Ciaa mondo"
    }
    val v = ink.getValue("coda").map { it / ink.getValue("coda").last() }
    val c = ink.getValue("pari").map { it / ink.getValue("pari").last() }
    val before = v[change - 1]
    val after = v.drop(change).take(hz / 10)
    val gap = (change until v.size).maxOf { kotlin.math.abs(v[it] - c[it]) }
    println("REVISIONE revisione $percent% $hz Hz x=$fromX prima=${"%.3f".format(before)} minimo dopo=${"%.3f".format(after.min())} " +
      "massimo dopo=${"%.3f".format(after.max())} scarto dal controllo=${"%.3f".format(gap)} serie=${v.joinToString(" ") { "%.2f".format(it) }}")
    assertTrue("revisione a $hz Hz: «mondo» passa da $before a ${after.min()}", after.min() >= before * 0.5)
    assertTrue("revisione a $hz Hz: «mondo» si scosta di $gap dall'arrivo senza revisione", gap <= 0.05)
  }
}
