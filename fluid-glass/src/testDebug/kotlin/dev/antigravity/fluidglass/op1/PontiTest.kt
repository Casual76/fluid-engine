@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op1

import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ShaderBrush
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildRestPlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidglass.guide.Bridges
import dev.antigravity.fluidglass.world.SandCommonAgsl
import dev.antigravity.fluidglass.world.SandSource
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * La sagoma che l'engine disegna, punto per punto, o null se non si puo' chiedere: con tre pezzi o piu' serve l'engine con un raggio per coppia
 * (`GlassFieldGeometry.distance`), e un compilatore che accetta il suo programma. Senza, l'engine li unisce uno alla volta, nell'ordine della lista, e
 * una copia qui non ha con che confrontarsi.
 */
internal fun engineField(plan: GlassFieldPlan): ((Float, Float) -> Float)? {
  if (plan.count < 3) return { x, y -> GlassFieldGeometry.fieldDistance(plan.count, plan.rects, plan.radii, plan.blend, plan.smooth, x, y) }
  if (plan.javaClass.methods.firstOrNull { it.name == "getPaired" }?.invoke(plan) != true) return null
  val distance = GlassFieldGeometry::class.java.methods.first { it.name == "distance" && it.parameterCount == 3 }
  return { x, y -> distance.invoke(GlassFieldGeometry, plan, x, y) as Float }
}

/** La legge del ponte, copiata dall'engine perche' li' e' interna: se l'engine la cambia, questa prova cade. Di OP2. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class PontiTest {
  /** Skia sul PC rifiuta i programmi a otto pezzi, e l'engine tornerebbe alla fusione di riserva: qui servono i numeri del dispositivo. */
  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun Random.pieces(count: Int, room: Float = 400f) = List(count) { FluidForm.circle(Offset(nextFloat() * room, nextFloat() * room), 20f + nextFloat() * 60f) }
  private fun engine(pieces: List<FluidForm.Slab>, blend: Float) =
    GlassFieldPlan().also { f -> PhysicsRenderPlan().also { buildRestPlan(it, FluidForm.Group(pieces, blend, restFused = true)); physicsFieldPlan(it, 1f, f) } }

  /** Lo scarto piu' grande fra le due sagome. Dentro il vetro l'engine rimette la profondita', che qui non serve: si guarda da due pixel in su. */
  private fun gap(mine: Bridges, theirs: (Float, Float) -> Float): Float {
    var worst = 0f
    for (x in -60..460 step 13) for (y in -60..460 step 13) { val e = theirs(x.toFloat(), y.toFloat()); if (e > -2f) worst = max(worst, abs(e - mine.field(x.toFloat(), y.toFloat()))) }
    return worst
  }

  @Test fun `il raccordo di ogni coppia e' quello che l'engine da' a due pezzi soli`() {
    val random = Random(4); val mine = Bridges()
    repeat(1200) { n ->
      val pieces = random.pieces(2 + random.nextInt(7)); val blend = 10f + random.nextFloat() * 70f; mine.read(pieces, blend)
      for (i in 1 until pieces.size) for (j in 0 until i) {
        assertEquals("caso $n, coppia $i-$j", engine(listOf(pieces[j], pieces[i]), blend).blend[1], mine.between(i, j), .01f)
        assertEquals(mine.between(i, j), mine.between(j, i), 0f)
      }
    }
  }

  @Test fun `due pezzi hanno la sagoma dell'engine`() {
    val random = Random(6); val mine = Bridges()
    repeat(60) { n ->
      val pieces = random.pieces(2, 260f); val blend = 10f + random.nextFloat() * 70f; mine.read(pieces, blend)
      val worst = gap(mine, engineField(engine(pieces, blend))!!); assertTrue("caso $n: $worst pixel", worst < .1f)
    }
  }

  @Test fun `tre pezzi o piu' hanno la sagoma dell'engine`() {
    val random = Random(8); val mine = Bridges()
    assumeTrue("questo engine unisce ancora i pezzi uno alla volta", engineField(engine(random.pieces(3), 30f)) != null)
    repeat(60) { n ->
      val pieces = random.pieces(3 + random.nextInt(6)); val blend = 10f + random.nextFloat() * 70f; mine.read(pieces, blend)
      val worst = gap(mine, engineField(engine(pieces, blend))!!); assertTrue("caso $n: $worst pixel", worst < .1f)
    }
  }

  @Test fun `l'ordine dei pezzi non sposta niente`() {
    val random = Random(9); val mine = Bridges(); val other = Bridges()
    repeat(60) { n ->
      val pieces = random.pieces(3 + random.nextInt(6)); val blend = 10f + random.nextFloat() * 70f; mine.read(pieces, blend); other.read(pieces.shuffled(random), blend)
      val worst = gap(mine, other::field); assertTrue("caso $n: $worst pixel", worst < .01f)
    }
  }

  /** Gli shader della sabbia hanno la loro copia della formula. Qui si disegna e si confronta con [Bridges.field]: il rosso va da -16 a 16 pixel. */
  @Test fun `la sabbia ha la stessa sagoma`() {
    val source = SandSource.compose(SandCommonAgsl + "half4 main(float2 xy) { float4 a, b; float d = unione(xy, a, b); return half4(half(clamp(d / 32. + .5, 0., 1.)), half(dot(a + b, float4(.5))), 0., 1.); }", setOf("SOLA", "UNO"), 9)
    val shader = RuntimeShader(source); val random = Random(10); val mine = Bridges(); val side = 400
    for (n in 0 until 16) {
      val pieces = random.pieces(1 + n % 8); val blend = 10f + random.nextFloat() * 70f; mine.read(pieces, blend)
      val at = FloatArray(32); val shape = FloatArray(32); val pairs = FloatArray(28)
      pieces.forEachIndexed { i, p ->
        val f = p.frame; floatArrayOf(f.center.x, f.center.y, f.width / 2f, f.height / 2f).copyInto(at, i * 4); shape[i * 4] = p.cornerRadii.topLeft; shape[i * 4 + 2] = 1f
        for (j in 0 until i) pairs[i * (i - 1) / 2 + j] = mine.between(i, j)
      }
      shader.setFloatUniform("uN", pieces.size.toFloat()); shader.setFloatUniform("uKm", pairs.max()); shader.setFloatUniform("uVista", 1e5f); shader.setFloatUniform("uK", pairs); shader.setFloatUniform("uP", at); shader.setFloatUniform("uQ", shape)
      val picture = Banco.picture(side, side) { drawRect(ShaderBrush(shader)) }; var worst = 0f; var edge = 0
      for (x in 0 until side step 5) for (y in 0 until side step 5) {
        val c = picture.getPixel(x, y); val seen = ((c shr 16 and 0xFF) / 255f - .5f) * 32f; val d = mine.field(x + .5f, y + .5f).coerceIn(-16f, 16f)
        worst = max(worst, abs(seen - d)); if (abs(d) < 8f) edge++
        assertEquals("caso $n: i pesi non fanno uno", 128f, (c shr 8 and 0xFF).toFloat(), 2f)
      }
      picture.recycle(); assertTrue("caso $n: $worst pixel", worst < .3f); assertTrue("caso $n: nessun bordo in vista", edge > 50)
    }
  }
}
