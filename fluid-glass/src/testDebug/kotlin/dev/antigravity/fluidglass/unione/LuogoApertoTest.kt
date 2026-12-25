package dev.antigravity.fluidglass.unione

import android.graphics.Bitmap
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidglass.contract.PlaceFrame
import dev.antigravity.fluidglass.contract.PlaceView
import dev.antigravity.fluidglass.contract.Ripple
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.Stone
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.places.NoPlace
import dev.antigravity.fluidglass.world.SandOptions
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il luogo aperto ha il suo rilievo anche quando la sabbia si disegna a risoluzione ridotta, con **un disegnatore solo** che vive da un fotogramma all'altro
 * come sul dispositivo. Le altre prove ne fanno uno per fotografia, e un nodo che cresce li' non si vede. Sul Tab S9 (25/12) il cratere aperto era piatto.
 *
 * Due domande diverse. Le fotografie dicono che cosa si vede sul PC. Lo spazio dei nodi e' la causa trovata sul tablet: la luce ingrandita legge un pixel
 * oltre il suo riquadro, e un nodo che finisce esattamente li' non ce l'ha.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w800dp-h500dp-land-mdpi")
class LuogoApertoTest {
  private val w = 800; private val h = 500; private val scales = listOf(1f, .75f, .5f)

  private class Ingressi(override val hour: Float, override val place: PlaceFrame?) : WorldInput {
    override val stones = emptyList<Stone>(); override val light: Offset? = null; override val ripples = emptyList<Ripple>(); override val trace: ImageBitmap? = null; override val scroll = 0f
  }

  /** Quanto cambia la luce fra pixel vicini sulla sabbia: senza rilievo resta solo la grana. */
  private fun relief(b: Bitmap): Float {
    val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); val across = b.width; val down = b.height; b.recycle()
    fun light(x: Int, y: Int): Float { var s = 0; for (j in 0..3) for (i in 0..3) { val p = px[(y + j) * across + x + i]; s += (p shr 16 and 255) + (p shr 8 and 255) + (p and 255) }; return s / 48f }
    var sum = 0f; var n = 0
    for (y in down / 5 until down * 4 / 5 step 6) for (x in across / 5 until across * 4 / 5 step 6) { sum += abs(light(x, y) - light(x + 8, y)) + abs(light(x, y) - light(x, y + 8)); n += 2 }
    return sum / n
  }

  private fun SandWorld.shot(step: Step, input: WorldInput, width: Int = w, height: Int = h): Bitmap = Banco.picture(width, height) { draw(step, step, null, input) }

  private val small = Rect(Offset(400f, 220f), 105f)
  /** Il cratere a [t] della sua apertura, coi numeri del passo 7. */
  private fun crater(t: Float): WorldInput {
    fun mix(a: Float, b: Float) = a + (b - a) * t
    val b = Rect(mix(small.left, -60f), mix(small.top, -60f), mix(small.right, w + 60f), mix(small.bottom, h + 60f)); val hour = mix(12f, 17.4f)
    return Ingressi(hour, PlaceFrame(listOf(NoPlace, NoPlace, PlaceView("cratere", hour, b, mix(105f, 80f)))))
  }

  /** Il mondo che apre il cratere da piccolo a intero, e il rilievo a ogni istante fotografato. */
  private fun opening(scale: Float): Pair<SandWorld, List<Float>> {
    val world = SandWorld(1f) { SandOptions(scale = scale) }
    runBlocking { world.prepare(Step.Place, IntSize(w, h)); world.prepare(Step.Collect, IntSize(w, h)) }
    val seen = listOf(0f, .3f, .7f, 1f).map { relief(world.shot(Step.Place, crater(it))) } + relief(world.shot(Step.Collect, crater(1f)))
    return world to seen.drop(1)
  }

  /** La finestra girata: prima stretta e alta, poi larga. Anche il nodo della sabbia intera cresce. */
  private fun turning(scale: Float): Pair<SandWorld, Float> {
    val world = SandWorld(1f) { SandOptions(scale = scale) }; val none = Ingressi(7.5f, null)
    runBlocking { world.prepare(Step.Split, IntSize(h, w)); world.prepare(Step.Split, IntSize(w, h)) }
    world.shot(Step.Split, none, h, w).recycle()
    return world to relief(world.shot(Step.Split, none))
  }

  private fun read(o: Any, name: String): Any = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)!!
  private fun nodes(world: SandWorld): Any = (read(read(world, "painter"), "passes") as List<*>).first()!!
  /** Vuoto se [holder] ha almeno un pixel oltre la finestra a [scale]; se no, che misure ha. */
  private fun room(holder: Any, scale: Float, name: String): String {
    val node = read(holder, "node") as RenderNode; val wide = ceil(w * scale).toInt(); val tall = ceil(h * scale).toInt()
    return if (node.width > wide && node.height > tall) "" else "$name, scala $scale: nodo ${node.width}x${node.height}, finestra ${wide}x$tall"
  }

  @Test fun `un nodo che cresce fino alla finestra tiene un pixel in piu`() = assertEquals("", scales.filter { it < 1f }.flatMap { s ->
    listOf(room((read(nodes(opening(s).first), "places") as List<*>)[2]!!, s, "cratere aperto"), room(read(nodes(turning(s).first), "whole"), s, "finestra girata"))
  }.filter { it.isNotEmpty() }.joinToString("\n"))

  @Test fun `il luogo aperto ha lo stesso rilievo a tutte le risoluzioni`() {
    val full = opening(1f).second; println("RILIEVO 1.0: $full")
    assertEquals("", scales.drop(1).mapNotNull { s -> val r = opening(s).second; println("RILIEVO $s: $r"); if (r.indices.all { r[it] > .6f * full[it] }) null else "scala $s: $r, piena $full" }.joinToString("\n"))
  }

  @Test fun `girando la finestra la sabbia tiene i suoi solchi`() {
    val full = turning(1f).second; println("GIRATA 1.0: $full")
    assertEquals("", scales.drop(1).mapNotNull { s -> val r = turning(s).second; println("GIRATA $s: $r"); if (r > .6f * full) null else "scala $s: $r, piena $full" }.joinToString("\n"))
  }
}
