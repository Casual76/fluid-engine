@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op2

import android.content.res.Configuration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsRenderPlan
import dev.antigravity.fluidengine.ui.fluidphysics.buildRestPlan
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.guide.Bridges
import dev.antigravity.fluidglass.guide.measureWords
import dev.antigravity.fluidglass.steps.s01.DropScene
import dev.antigravity.fluidglass.steps.s04.SplitScene
import dev.antigravity.fluidglass.steps.s05.DrawScene
import dev.antigravity.fluidglass.steps.s05.Fit
import dev.antigravity.fluidglass.steps.s05.Groove
import java.util.Locale
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I conti dei tre passi, senza schermo: quando una goccia e' sola, le pose, il solco. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class ContiTest {
  private val phone = Stage(IntSize(1080, 2340), Density(3f), IntRect(0, 90, 0, 60)); private val tablet = Stage(IntSize(2560, 1600), Density(2.125f)); private val upright = Stage(IntSize(1600, 2560), Density(2.125f))
  private val windows = listOf(phone, tablet, upright, Stage(IntSize(1080, 1170), Density(3f)), Stage(IntSize(1080, 2340), Density(3f, 2f)))

  /** Un raggio per coppia l'engine lo usa solo se il compilatore ha accettato il suo programma. */
  @Before fun start() { FluidGlassDiagnostics.resetForTesting(); FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true) }
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun engine(pieces: List<FluidForm.Slab>, blend: Float) = Campo().also { c -> PhysicsRenderPlan().also { buildRestPlan(it, FluidForm.Group(pieces, blend, restFused = true)); physicsFieldPlan(it, 1f, c.plan) } }

  @Test fun `una goccia e' sola quando la sua sagoma e' un'isola, in ogni direzione`() {
    val mine = Bridges(); var checked = 0
    for (stage in listOf(phone, tablet)) for (piece in SplitScene.Drops.indices) for (turn in 0 until 12) {
      val rest = SplitScene().pose(stage); val a = turn * Math.PI / 6; val d = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()); val blend = stage.px(rest.blend.value)
      fun at(far: Float) = rest.pieces.toMutableList().also { l -> l[piece] = l[piece].let { it.copy(frame = it.frame.translate(d * stage.px(far))) } }
      var mineAt = -1; var trueAt = -1
      for (far in 0..330 step 2) {
        val pieces = at(far.toFloat()); mine.read(pieces, blend)
        if (mineAt < 0 && mine.isAlone(piece)) mineAt = far
        if (trueAt < 0) { val of = IntArray(5); engine(pieces, blend).islands(of); if (of.withIndex().none { (i, n) -> i != piece && n == of[piece] }) trueAt = far }
        if (mineAt >= 0 && trueAt >= 0) break
      }
      assertTrue("$piece verso ${turn * 30} gradi: mai sola", trueAt > 0)
      assertTrue("$piece verso ${turn * 30} gradi: per la scena a $mineAt dp, sullo schermo a $trueAt", abs(mineAt - trueAt) <= 4); checked++
    }
    println("direzioni controllate: $checked")
  }

  @Test fun `cinque gocce in posa sono una sagoma sola, e senza ponti si toccano lo stesso`() {
    for (stage in windows) {
      val pose = SplitScene().pose(stage); val pieces = pose.pieces
      assertEquals(5, pieces.size); assertEquals("$stage", 1, engine(pieces, stage.px(pose.blend.value)).islands())
      // Android 12 e precedenti: niente ponte, ma le gocce si sovrappongono.
      assertEquals("$stage", 1, engine(pieces, .001f).islands())
    }
  }

  /** Le finestre della regola, col testo normale e al 200%, con le frasi misurate nelle due lingue. */
  private fun everywhere(): List<Stage> = listOf("it", "en").flatMap { language ->
    val app = RuntimeEnvironment.getApplication(); val words = app.createConfigurationContext(Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }).resources
    Prova.Windows.flatMap { w -> listOf(1f, 2f).map { text -> Stage(IntSize(w.width.value.toInt(), w.height.value.toInt()), Density(1f, text)).let { it.copy(words = measureWords(words, it)) } } }
  }

  @Test fun `nessuna posa tocca una scritta o un comando, in nessuna finestra`() {
    val wrong = ArrayList<String>()
    for (stage in windows + everywhere()) {
      val where = "${stage.size}, testo ${stage.density.fontScale}"
      for (scene in listOf(DropScene(), SplitScene(), DrawScene())) {
        val pose = scene.pose(stage); Prova.touching(stage, scene.step, pose.pieces).let { if (it.isNotEmpty()) wrong += "${scene.step}, $where: $it" }
        if (pose.pieces.any { it.frame.top < stage.insets.top }) wrong += "${scene.step}, $where: sotto la barra di stato"
        // Stringendosi restano cinque gocce che si tengono per mano.
        if (engine(pose.pieces, stage.px(pose.blend.value)).islands() != 1) wrong += "${scene.step}, $where: si e' separata"
      }
      val start = DropScene.startOf(stage); val rest = DropScene.restOf(stage)
      if (start.x >= rest.x || start.y != rest.y) wrong += "$where: la corsa va da $start a $rest"
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  // --- il solco

  private fun Groove.level(x: Float, y: Float): Int = image!!.let { val p = IntArray(1); it.readPixels(p, x.toInt(), y.toInt(), 1, 1); p[0] and 0xFF }
  private fun wave(n: Int, y: Float) = List(n) { Offset(40f + it * 280f / n, y + 60f * kotlin.math.sin(it * .2f)) }
  private fun Groove.draw(points: List<Offset>) { begin(points[0].x, points[0].y); points.drop(1).forEach { add(it.x, it.y) }; end() }

  @Test fun `il solco ha tre strati, larghi quanto nella pagina`() {
    val g = Groove(phone); assertNull(g.image)
    g.draw(List(30) { Offset(60f + it * 8f, 300f) })
    assertEquals(360, g.image!!.width); assertEquals(780, g.image!!.height)
    assertEquals(255, g.level(180f, 300f)); assertEquals(170, g.level(180f, 300f + 12f)); assertEquals(85, g.level(180f, 300f + 19f)); assertEquals(0, g.level(180f, 300f + 26f))
    // Passandoci sopra non si alza niente.
    g.draw(List(30) { Offset(60f + it * 8f, 316f) }); assertEquals(255, g.level(180f, 300f)); assertEquals(255, g.level(180f, 316f))
  }

  @Test fun `crescendo un tratto alla volta viene lo stesso disegno che tutto insieme`() {
    val a = Groove(phone); val b = Groove(phone); val points = wave(120, 350f)
    a.draw(points); b.begin(points[0].x, points[0].y); points.drop(1).forEach { b.add(it.x, it.y) }; b.end(); b.resize(phone, phone.copy())
    val pa = IntArray(360 * 780); val pb = IntArray(360 * 780); a.image!!.readPixels(pa); b.image!!.readPixels(pb)
    val far = pa.indices.count { abs((pa[it] and 0xFF) - (pb[it] and 0xFF)) > 24 }
    assertTrue("$far pixel diversi", far < 40)
  }

  @Test fun `la strada all'indietro e' lunga quanto si chiede`() {
    val g = Groove(phone); g.begin(100f, 100f); for (i in 1..20) g.add(100f + i * 10f, 100f)
    assertEquals(Offset(276f, 100f), g.behind(300f, 100f, 24f)); assertEquals(Offset(252f, 100f), g.behind(300f, 100f, 48f)); assertNull(g.behind(300f, 100f, 210f))
  }

  @Test fun `girando il tablet il disegno resta intero e con la sua forma`() {
    val fit = Fit(tablet, upright); val a = fit(100f, 100f); val b = fit(200f, 150f)
    assertEquals(2f, (b.x - a.x) / (b.y - a.y), .001f)
    for (p in listOf(fit(30f, 52f), fit(tablet.width - 30f, tablet.height - 40f))) assertTrue("$p", p.x in 0f..upright.width && p.y in 0f..upright.height)
    val g = Groove(tablet); g.draw(List(40) { Offset(100f + it * 20f, 200f) }); g.resize(tablet, upright)
    assertEquals(upright.width, g.image!!.width.toFloat(), 1f); val m = fit(500f, 200f); assertEquals(255, g.level(m.x, m.y)); assertFalse(g.isCrowded)
  }
}
