package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * R39 · P-84 (PampAI, seguito di R39-F) · **L'etichetta di un tasto di vetro che va su due righe sta al centro.**
 *
 * R39-F l'ha fatto per `FluidButton`; qui `FluidGlassButton` e la voce con testo di `FluidGlassButtonGroup` con
 * `maxLines = 2`. Si misura la riga disegnata (non il riquadro del nodo): ogni riga ha il centro al centro della casella
 * del testo. Sulla base le righe partivano da sinistra. Con una riga sola la casella è larga quanto la riga arrotondata
 * al pixel: il tasto non cambia misura, e la riga si sposta di meno di un pixel. Per la riga sola si misura l'inchiostro
 * disegnato (una cattura della finestra), non la semantica: con l'allineamento al centro il risultato del testo che la
 * semantica ricostruisce è steso sulla larghezza massima, e la riga vi «sembra» spostata di metà dello spazio libero
 * mentre il disegno usa la casella vera. Le misure, da confrontare con quelle della base, in
 * `build/reports/r39-p84/misure.txt`.
 * Usa solo API che c'erano già: compila sulla base e lì cade.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R39P84GlassButtonTwoLinesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out = File("build/reports/r39-p84")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
    out.mkdirs()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Column(
          Modifier.fillMaxSize().padding(24.dp),
          verticalArrangement = Arrangement.spacedBy(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          FluidGlassButton(text = TwoLines, onClick = {}, modifier = Modifier.width(200.dp))
          FluidGlassButton(text = OneLine, onClick = {})
          FluidGlassButtonGroup {
            FluidGlassButtonGroupItem(text = GroupTwoLines, onClick = {}, maxLines = 2, modifier = Modifier.width(120.dp))
            FluidGlassButtonGroupItem(text = GroupOneLine, onClick = {})
          }
        }
      }
    }
    advance(800)
  }

  /** Le righe disegnate di [text]: per ognuna sinistra e destra in dp dalla casella del testo, e la larghezza della casella. */
  private class Lines(val left: List<Float>, val right: List<Float>, val box: Float, val x: Float, val window: Rect) {
    val count get() = left.size
    fun center(i: Int) = (left[i] + right[i]) / 2f
    override fun toString() =
      "casella ${"%.2f".format(box)} dp a x ${"%.2f".format(x)}, righe " +
        left.indices.joinToString { "[${"%.2f".format(left[it])}, ${"%.2f".format(right[it])}]" }
  }

  private fun lines(text: String): Lines {
    val node: SemanticsNode = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
      .firstOrNull { SemanticsActions.GetTextLayoutResult in it.config } ?: error("«$text» non c'è")
    val layouts = ArrayList<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val layout = layouts.first()
    val d = compose.density.density
    return Lines(
      left = (0 until layout.lineCount).map { layout.getLineLeft(it) / d },
      right = (0 until layout.lineCount).map { layout.getLineRight(it) / d },
      box = layout.size.width / d,
      x = node.positionInRoot.x / d,
      window = node.boundsInWindow,
    )
  }

  /**
   * Dove cade l'inchiostro scuro dell'etichetta nella fascia di righe della sua casella, fra le colonne [from] e [to] (px
   * della finestra), in dp della finestra: sinistra e destra. `null` se lì non c'è inchiostro.
   */
  private fun ink(shot: Bitmap, box: Rect, from: Int, to: Int): Pair<Float, Float>? {
    val top = box.top.toInt().coerceIn(0, shot.height - 1)
    val bottom = box.bottom.toInt().coerceIn(top + 1, shot.height)
    val left = from.coerceIn(0, shot.width - 1)
    val right = to.coerceIn(left + 1, shot.width)
    var first = Int.MAX_VALUE
    var last = Int.MIN_VALUE
    val row = IntArray(right - left)
    for (y in top until bottom) {
      shot.getPixels(row, 0, row.size, left, y, row.size, 1)
      for (i in row.indices) {
        if (R39GlassLegibilityBench.luma(row[i]) < InkLuma) {
          first = minOf(first, left + i)
          last = maxOf(last, left + i + 1)
        }
      }
    }
    if (first > last) return null
    val d = compose.density.density
    return first / d to last / d
  }

  @Test fun dueRigheAlCentroUnaRigaComePrima() {
    show()
    val measured = linkedMapOf(
      "tasto, due righe" to lines(TwoLines),
      "tasto, una riga" to lines(OneLine),
      "voce del gruppo, due righe" to lines(GroupTwoLines),
      "voce del gruppo, una riga" to lines(GroupOneLine),
    )
    val d = compose.density.density
    val shot = R39GlassLegibilityBench.capture(compose.activity.window, out, "tasti")
    // La riga del tasto: tutta la larghezza della finestra (in quella fascia c'è solo il tasto). La voce del gruppo: la
    // sua casella più 10 dp per parte (accanto c'è l'altra voce).
    val inks = mapOf(
      "tasto, una riga" to measured.getValue("tasto, una riga").let { ink(shot, it.window, 0, shot.width) },
      "voce del gruppo, una riga" to measured.getValue("voce del gruppo, una riga").let {
        ink(shot, it.window, (it.window.left - 10f * d).toInt(), (it.window.right + 10f * d).toInt())
      },
    )
    shot.recycle()
    File(out, "misure.txt").writeText(
      "R39 · P-84 · righe dell'etichetta (dp)\n" + measured.entries.joinToString("\n") { (k, v) ->
        val i = inks[k]
        "  $k: $v" + if (i != null) "; inchiostro disegnato da ${"%.2f".format(i.first)} a ${"%.2f".format(i.second)} dp" else ""
      } + "\n",
    )
    for ((name, l) in measured) {
      if (name.endsWith("due righe")) {
        assertTrue("$name: l'etichetta deve andare a capo per la prova ($l)", l.count >= 2)
        // La prova ha senso solo se le righe sono diverse: la più corta, a sinistra, sarebbe fuori centro.
        assertTrue("$name: righe troppo simili per la prova ($l)", abs((l.right[0] - l.left[0]) - (l.right[1] - l.left[1])) > 4f)
        for (i in 0 until l.count) {
          assertEquals("$name: la riga ${i + 1} non è al centro ($l)", l.box / 2f, l.center(i), 0.5f)
        }
      } else {
        // Una riga: la casella è la riga arrotondata al pixel, quindi l'allineamento la sposta di meno di un pixel.
        // L'inchiostro disegnato sta dentro la casella (un pixel di margine) e al suo centro (entro i lati delle lettere).
        assertEquals("$name: una riga sola ($l)", 1, l.count)
        val (inkLeft, inkRight) = checkNotNull(inks[name]) { "$name: nessun inchiostro intorno alla casella ($l)" }
        val boxLeft = l.window.left / d
        val boxRight = l.window.right / d
        assertTrue("$name: inchiostro da $inkLeft a $inkRight fuori dalla casella ($boxLeft, $boxRight)",
          inkLeft >= boxLeft - 1f / d && inkRight <= boxRight + 1f / d)
        assertEquals("$name: inchiostro da $inkLeft a $inkRight non al centro della casella ($boxLeft, $boxRight)",
          (boxLeft + boxRight) / 2f, (inkLeft + inkRight) / 2f, 1.5f)
      }
    }
  }

  private companion object {
    const val TwoLines = "Scarica tutte le conversazioni archiviate"
    const val OneLine = "Salva"
    const val GroupTwoLines = "Segna tutto come letto"
    const val GroupOneLine = "Sposta"
    /** Sotto questa luma un pixel è inchiostro dell'etichetta (scura nel tema chiaro), non vetro né pagina. */
    const val InkLuma = 0.45f
  }
}
