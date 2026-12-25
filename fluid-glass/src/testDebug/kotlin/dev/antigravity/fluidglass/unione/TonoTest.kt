package dev.antigravity.fluidglass.unione

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.so1.BancoVero
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il tono dei tasti di vetro (punti 7, 9 e 11): in ogni passo la freccia si legge sul suo vetro, nei due temi, e arrivando in un passo il vetro si gira da solo,
 * senza che nessuno tocchi niente. La finestra qui si disegna come sul dispositivo: a ogni fotogramma finche' qualcosa si muove, poi piu'.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h390dp-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class TonoTest : BancoVero() {
  private fun linear(v: Int): Double { val c = v / 255.0; return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4) }
  private fun light(p: Int) = .2126 * linear(p shr 16 and 255) + .7152 * linear(p shr 8 and 255) + .0722 * linear(p and 255)

  private class Tone(val glass: Double, val arrow: Double) {
    val contrast get() = (maxOf(glass, arrow) + .05) / (minOf(glass, arrow) + .05)
    override fun toString() = "vetro %.2f, freccia %.2f, contrasto %.1f".format(glass, arrow, contrast)
  }

  /** Il vetro (la mediana di un anello lontano dalla freccia) e la freccia (il punto piu' diverso dal vetro, vicino al mezzo). */
  private fun tone(b: Bitmap, center: Offset): Tone {
    val u = journey.stage.unit
    val ring = (0 until 48).map { val a = it * Math.PI / 24; light(b.getPixel((center.x + 19f * u * cos(a)).toInt(), (center.y + 19f * u * sin(a)).toInt())) }.sorted()[24]
    var arrow = ring; for (y in -9..9) for (x in -7..7) { val l = light(b.getPixel((center.x + x * u).toInt(), (center.y + y * u).toInt())); if (kotlin.math.abs(l - ring) > kotlin.math.abs(arrow - ring)) arrow = l }
    return Tone(ring, arrow)
  }
  private val back get() = journey.stage.at(24f + 28f, journey.stage.backY)
  private val next get() = journey.stage.at(journey.stage.width - 24f - 28f, journey.stage.nextY)

  /** Al passo dopo, disegnando finche' qualcosa si muove. Poi il tempo passa e la finestra **non** si disegna piu'. */
  private fun arrive() {
    ui { journey.next() }; frame(); var n = 0
    while (journey.passage != null || !journey.guide.isResting) { frame(); if (n++ % 2 == 0) wake() }
    frames(4); wake(); frames(90)
  }

  private fun walk(theme: ThemeMode, from: Step, to: Step) {
    settings = EngineSettings(themeMode = theme); show(from); look().recycle()
    val wrong = ArrayList<String>(); val seen = ArrayList<String>()
    while (journey.step != to) {
      arrive()
      val b = shot(); val now = journey.step; val first = tone(b, back)
      for ((name, at) in listOf("Indietro" to back, "Avanti" to next)) {
        if (name == "Avanti" && (now == Step.Place || now == Step.Engine)) continue
        val t = tone(b, at); seen += "$now, $name: $t"; if (t.contrast < 3.0) wrong += "$now, $name: $t"
      }
      b.recycle()
      // Fermo, guardato di nuovo dopo che la sonda ha riletto tutto: se cambia, prima era in ritardo.
      val later = look(); val t = tone(later, back); later.recycle()
      seen += "$now, Indietro piu' tardi: $t"
      if (kotlin.math.abs(t.glass - first.glass) > .1) wrong += "$now: il tono arriva tardi, $first e poi $t"
    }
    println("TONI $theme\n" + seen.joinToString("\n")); assertTrue(wrong.joinToString("\n") + "\n--\n" + seen.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `tema chiaro, dal sole al lancio`() = walk(ThemeMode.LIGHT, Step.Sun, Step.Place)
  @Test fun `tema scuro, dal sole al lancio`() = walk(ThemeMode.DARK, Step.Sun, Step.Place)
}
