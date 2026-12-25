package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyKernel
import dev.antigravity.fluidengine.ui.glass.field.GlassDrawInputs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldMaxPairs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldMaxPieces
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.glass.field.GlassPairDraw
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSource
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.glassPairIndex
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import dev.antigravity.fluidengine.ui.glass.field.setGlassBodyUniforms
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40 · E2 · Il nucleo con un raggio per coppia: chi lo usa, chi no, e che dove contano due gocce sole sia quello di prima.
 * Come si comporta la sagoma sta in [R40E2ThreeDropsTest].
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class R40E2PairKernelTest {
  @After
  fun forgetVerdicts() = GlassFieldHealth.resetForTesting()

  private fun circles(vararg xyr: Float) = List(xyr.size / 3) { FluidForm.circle(Offset(xyr[it * 3], xyr[it * 3 + 1]), xyr[it * 3 + 2]) }
  private val five = circles(0f, 0f, 56f, 78f, 12f, 44f, 49f, 74f, 35f, -12f, 68f, 27f, 90f, 68f, 30f)
  private fun fieldOf(plan: PhysicsRenderPlan, scale: Float = 1f) = physicsFieldPlan(plan, scale, GlassFieldPlan())
  private fun rest(form: FluidForm) = PhysicsRenderPlan().also { buildRestPlan(it, form) }
  private fun GlassFieldPlan.blends() = blend.take(count).joinToString(" ") { "%.3f".format(java.util.Locale.ROOT, it) }

  // --- Chi non cambia ---------------------------------------------------------------------------------------

  /** I programmi di sempre, carattere per carattere quelli di `e563aa4e5`. Chi ne cambia uno di proposito cambia l'impronta. */
  @Test
  fun theProgramsOfEveryOtherGlassAreUntouched() {
    val expected = mapOf(
      GlassShaderSources.Body1 to "8e2335f64468fd097d0ee5e523968eb917c9eeaafa8a2e9752ef70ae22c28743",
      GlassShaderSources.Body8 to "3867629b00fa6352a600cfd038a4f2a2be216d4555c4f44fc6d8b2d6d38e0e6c",
      GlassShaderSources.BodyFilms8 to "0a4c07992b74ff625bbb2a63a87578739955fe17b52c73d27b7211badee4de39",
      GlassShaderSources.BodyRing to "58b2de2323b49dfcc8bdb3d2a327807570debb3e7de0fcabd87f66aa53283e2c",
      GlassShaderSources.Light1 to "19a7cf5bd45f293c3931d49a833b5bc948097ecf136a06151c49536c4588e196",
      GlassShaderSources.Light8 to "4621b8ae230f6eebf4b40c808a32271495f32198d77d484240dfbd7ad5c0de00",
    )
    for ((source, print) in expected) {
      val now = MessageDigest.getInstance("SHA-256").digest(source.text.replace("\r\n", "\n").toByteArray())
        .joinToString("") { "%02x".format(it) }
      assertEquals(source.name, print, now)
    }
  }

  /** I raggi che ricevono, con i numeri di `e563aa4e5`: separate ferme e in viaggio, e due gocce `restFused`. */
  @Test
  fun theBlendsOfPlainGroupsAndOfTwoDropsAreTheOnesOfBefore() {
    assertEquals(PlainBlends.trim(), plainBlends().trim())
  }

  private fun plainBlends(): String {
    val out = StringBuilder()
    fun line(name: String, plan: PhysicsRenderPlan) {
      val field = fieldOf(plan)
      assertFalse(name, field.paired)
      out.appendLine("$name: ${field.blends()}")
    }
    line("cinque ferme", rest(FluidForm.Group(five, 22f)))
    val apart = five.map { it.copy(frame = it.frame.translate(it.frame.center.x * 0.3f, it.frame.center.y * 0.3f)) }
    for (t in listOf(0.1f, 0.4f, 0.8f)) {
      val state = FluidPhysicsState(FluidForm.Group(apart, 22f))
      state.driveExternally(FluidForm.Group(apart, 22f), FluidForm.Group(five, 22f)) { t }
      line("cinque in viaggio $t", state.ensurePlan())
    }
    for (neck in listOf(-0.5f, 0.3f, 1f)) {
      val plan = PhysicsRenderPlan()
      buildSlabPlan(plan, apart zip five, 22f, 0.5f, physicsNeckEncode(neck))
      line("cinque col collo $neck", plan)
    }
    for (gap in listOf(-12f, 8f, 20f, 30f, 34f, 50f)) {
      line("due fuse $gap", rest(FluidForm.Group(circles(0f, 0f, 28f, 48f + gap, 0f, 20f), 22f, restFused = true)))
    }
    return out.toString()
  }

  /** Scrive ogni uniform che riceve, col suo valore: il programma vero sul JVM non c'è. */
  private class Recorder : RuntimeShader {
    val seen = LinkedHashMap<String, List<Any>>()
    private fun note(name: String, vararg values: Any) { seen[name] = values.toList() }
    override fun setColorUniform(name: String, color: Color) = note(name, color)
    override fun setFloatUniform(name: String, value: Float) = note(name, value)
    override fun setFloatUniform(name: String, value1: Float, value2: Float) = note(name, value1, value2)
    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float) = note(name, value1, value2, value3)
    override fun setFloatUniform(name: String, value1: Float, value2: Float, value3: Float, value4: Float) =
      note(name, value1, value2, value3, value4)
    override fun setFloatUniform(name: String, values: FloatArray) = note(name, *values.toTypedArray())
    override fun setIntUniform(name: String, value: Int) = note(name, value)
    override fun setIntUniform(name: String, value1: Int, value2: Int) = note(name, value1, value2)
    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int) = note(name, value1, value2, value3)
    override fun setIntUniform(name: String, value1: Int, value2: Int, value3: Int, value4: Int) = note(name, value1, value2, value3, value4)
    override fun setIntUniform(name: String, values: IntArray) = note(name, *values.toTypedArray())
  }

  private fun inputs(form: FluidForm): GlassDrawInputs {
    val recipe = glassRecipe(GlassRole.Interactive, 56f, 56f, false, optics = GlassDefaults.optics(GlassRole.Interactive))
    return physicsLiquidInputs(rest(form), recipe, 1f, 1f, 0f, out = GlassDrawInputs(GlassFieldMaxPieces))
  }

  /**
   * Il programma a coppie va solo a chi ha tre pezzi o più e `restFused`. Uno uniform mandato e non dichiarato lancia, uno
   * dichiarato e non mandato vale zero: i due elenchi devono essere lo stesso, e quello degli altri gruppi non cresce.
   */
  @Test
  fun onlyThreeOrMoreRestFusedPiecesGetTheProgramWithPairs() {
    assertEquals(GlassFieldMaxPieces * (GlassFieldMaxPieces - 1) / 2, GlassFieldMaxPairs)
    val declared = Regex("""uniform\s+(?:shader|half4|float[234]?)\s+(\w+)""")
    val pairOnly = setOf(
      "pairBlend", "pairWide", "pairReach", "pairFold", "pieceBridge", "pieceLens", "pairFar", "pairEdge", "pairBox",
      "pairShare", "pairListed", "neckCount", "neckAt", "neckSize", "neckStrip",
    )
    for ((form, kernel) in listOf(
      five[0] to GlassBodyKernel.Eight,
      FluidForm.Group(five, 22f) to GlassBodyKernel.Eight,
      FluidForm.Group(five.take(2), 22f, restFused = true) to GlassBodyKernel.Eight,
      FluidForm.Group(five.take(3), 22f, restFused = true) to GlassBodyKernel.Pairs,
      FluidForm.Group(five, 22f, restFused = true) to GlassBodyKernel.Pairs,
    )) {
      val inputs = inputs(form)
      assertEquals(kernel, inputs.kernel)
      val sent = Recorder().also { it.setGlassBodyUniforms(inputs, null) }.seen
      val source = if (kernel == GlassBodyKernel.Pairs) GlassShaderSources.BodyPairs8 else GlassShaderSources.Body8
      assertEquals(declared.findAll(source.text).map { it.groupValues[1] }.toSet() - "content", sent.keys)
      assertEquals(if (kernel == GlassBodyKernel.Pairs) pairOnly else emptySet<String>(), sent.keys intersect pairOnly)
    }
  }

  // --- Dove contano due gocce sole --------------------------------------------------------------------------

  /**
   * Con una terza goccia lontana il programma è quello a coppie, ma il campo delle due è quello di `GlassFieldKernel8`:
   * distanza e normale entro un millesimo, centro entro 0,05 px. Il confronto è con la fusione uno alla volta che il
   * nucleo a coppie tiene per i cambi di viaggio (`pairFold` a uno). La normale di due gocce che si coprono si pesa sulla
   * più piccola, quindi il confronto la mette seconda, com'è nella legge di prima.
   */
  @Test
  fun whereOnlyTwoDropsMatterTheFieldIsTheOneOfBefore() {
    val random = Random(3)
    val was = GlassFieldSample()
    val now = GlassFieldSample()
    var distance = 0f
    var normal = 0f
    var center = 0f
    repeat(60) {
      val big = 20f + random.nextFloat() * 36f
      val small = 12f + random.nextFloat() * (big - 12f)
      val apart = (big + small) * (0.15f + random.nextFloat()) + random.nextFloat() * 20f
      val angle = random.nextFloat() * 6.28f
      val two = circles(0f, 0f, big, apart * kotlin.math.cos(angle), apart * kotlin.math.sin(angle), small)
      val scale = listOf(0.5f, 1f, 3f)[it % 3]
      val alone = fieldOf(rest(FluidForm.Group(two, 22f, restFused = true)), scale)
      val three = FluidForm.Group(two + circles(900f, 900f, 20f), 22f, restFused = true)
      val after = fieldOf(rest(three), scale)
      val before = fieldOf(rest(three).apply { pairFold = 1f }, scale)
      assertFalse(alone.paired)
      assertTrue(after.paired)
      for (ix in -45..45) for (iy in -45..45) {
        val x = ix * 3f * scale
        val y = iy * 3f * scale
        GlassFieldGeometry.field(alone, x, y, was)
        GlassFieldGeometry.field(after, x, y, now)
        distance = max(distance, abs(was.distance - now.distance))
        GlassFieldGeometry.field(before, x, y, was)
        distance = max(distance, abs(was.distance - now.distance))
        normal = max(normal, max(abs(was.normalX - now.normalX), abs(was.normalY - now.normalY)))
        center = max(center, max(abs(was.centerX - now.centerX), abs(was.centerY - now.centerY)))
      }
    }
    println("due gocce: distanza %.5f px, normale %.5f, centro %.4f px".format(distance, normal, center))
    assertTrue("distanza $distance px", distance <= 0.001f)
    assertTrue("normale $normal", normal <= 0.001f)
    assertTrue("centro $center px", center <= 0.05f)
  }

  // --- Il costo ---------------------------------------------------------------------------------------------

  /** L'uscita prima delle coppie e le coppie saltate non spostano niente: senza, il campo è lo stesso. */
  @Test
  fun leavingBeforeThePairsNeverChangesTheField() {
    val random = Random(9)
    var worst = 0f
    var left = 0
    var all = 0
    repeat(12) {
      val drops = List(3 + it % 6) { FluidForm.circle(Offset(random.nextFloat() * 260f, random.nextFloat() * 260f), 12f + random.nextFloat() * 40f) }
      val short = fieldOf(rest(FluidForm.Group(drops, 22f, restFused = true)))
      val full = fieldOf(rest(FluidForm.Group(drops, 22f, restFused = true))).apply { pairReach = 1_000_000f }
      // Il peso di partenza cresce col raggio: qui conta solo dove si esce, non quanto pesa.
      val near = GlassFieldSample()
      for (x in -40..300 step 5) for (y in -40..300 step 5) {
        GlassFieldGeometry.field(short, x.toFloat(), y.toFloat(), near)
        val d = near.pairs.slabD.take(short.count).sorted()
        all++
        if (d[1] - d[0] >= short.pairReach) {
          left++
          var best = d[0]
          for (i in 1 until full.count) for (j in 0 until i) {
            val k = full.pairBlend[glassPairIndex(i, j)]
            best = minOf(best, GlassFieldGeometry.smoothMin(near.pairs.slabD[i], near.pairs.slabD[j], k))
          }
          worst = max(worst, abs(near.distance - best))
        }
      }
    }
    println("uscita prima delle coppie: ${100 * left / all}% dei punti, scarto $worst px")
    assertTrue("uscire prima sposta il campo di $worst px", worst < 0.001f)
    assertTrue("nessun punto esce prima", left > 0)
  }

  /** Quante coppie arrivano allo shader: colli per l'ombra, e pezzi che possono fare un ponte. */
  private fun live(drops: List<FluidForm>): Pair<Int, List<Int>> {
    val field = fieldOf(rest(FluidForm.Group(drops, 22f, restFused = true)))
    assertTrue(field.paired)
    val draw = GlassPairDraw().prepare(field, visible = 40f, slide = 8f, edge = 1.25f)
    assertTrue(draw.neckAt.drop(draw.necks * 4).all { it == 0f })
    return draw.necks to (0 until field.count).filter { draw.bridge[it] > 0f }
  }

  /** Il costo segue i ponti vivi, non le gocce: otto gocce lontane non danno allo shader nemmeno una coppia delle 28. */
  @Test
  fun theShaderGetsOnlyTheBridgesThatAreAlive() {
    fun row(step: Float) = List(8) { FluidForm.circle(Offset(it * step, 0f), 28f) }
    assertEquals(0 to emptyList<Int>(), live(row(200f)))
    // Le stesse otto, con la quinta vicina alla quarta: una coppia, e solo quei due pezzi.
    val one = row(200f).toMutableList().also { it[4] = FluidForm.circle(Offset(3 * 200f + 70f, 0f), 28f) }
    assertEquals(1 to listOf(3, 4), live(one))
    // In fila col varco di un ponte pieno: sette ponti, uno per vicino. Il secondo vicino è già troppo lontano.
    assertEquals(7 to (0..7).toList(), live(row(70f)))
    // Tutte addosso: qui le coppie sono tante davvero.
    assertTrue(live(row(12f)).first > 7)
  }

  /** Lo stesso oggetto serve ogni fotogramma: da molte coppie a nessuna, non resta niente di quelle di prima. */
  @Test
  fun nothingOfTheLastFrameIsLeft() {
    fun row(step: Float) = fieldOf(rest(FluidForm.Group(List(8) { FluidForm.circle(Offset(it * step, 0f), 28f) }, 22f, restFused = true)))
    val draw = GlassPairDraw().prepare(row(12f), visible = 40f, slide = 8f, edge = 1.25f)
    assertTrue(draw.necks > 7 && draw.share.any { it > 0f })
    draw.prepare(row(200f), visible = 40f, slide = 8f, edge = 1.25f)
    assertEquals(0, draw.necks)
    for (values in listOf(draw.share, draw.bridge, draw.lens, draw.neckAt, draw.neckSize, draw.neckStrip)) assertTrue(values.all { it == 0f })
  }

  /** E-281: quanto si toglie di ogni parte comune. Tutto dove i pezzi si coprono in fila, due terzi in un cerchio di tre. */
  @Test
  fun theSharesOfTheShadowFollowTheOverlaps() {
    fun shares(drops: List<FluidForm>) = GlassPairDraw()
      .prepare(fieldOf(rest(FluidForm.Group(drops, 22f, restFused = true))), visible = 40f, slide = 8f, edge = 1.25f).share
    val row = shares(circles(0f, 0f, 30f, 50f, 0f, 30f, 100f, 0f, 30f))
    assertArrayEquals(floatArrayOf(1f, 0f, 1f), row.copyOf(3), 0.0001f)
    // Tre che si coprono in cerchio: di tre parti comuni se ne tolgono due.
    // Fili 0,8 / 0,5 / 0,8: la quota di uno è il suo filo per gli altri due, sulla somma dei prodotti a due a due.
    val ring = shares(circles(0f, 0f, 30f, 20f, 20f, 30f, 40f, 0f, 30f, 400f, 0f, 30f))
    assertArrayEquals(floatArrayOf(0.722f, 0.556f, 0.722f), ring.copyOf(3), 0.003f)
    // Due copie: la loro parte comune si toglie per intero, l'altra goccia non c'entra.
    val twins = shares(circles(0f, 0f, 30f, 0f, 0f, 30f, 200f, 0f, 30f))
    assertArrayEquals(floatArrayOf(1f, 0f, 0f), twins.copyOf(3), 0.0001f)
    // Quattro su due che si coprono: ogni goccia se ne va con la sua copia, e fra i due posti si toglie una volta sola.
    val four = shares(circles(0f, 0f, 40f, 0f, 0f, 40f, 50f, 0f, 40f, 50f, 0f, 40f))
    assertEquals(1f, four[glassPairIndex(1, 0)], 0.005f)
    assertEquals(1f, four[glassPairIndex(3, 2)], 0.005f)
    assertEquals(3f, four.sum(), 0.005f)
  }

  /** Il riquadro oltre cui il pixel esce subito: fuori non c'è vetro, e nemmeno la portata dell'ombra. */
  @Test
  fun outsideTheBoxThereIsNothingToDraw() {
    val random = Random(5)
    val sample = GlassFieldSample()
    var close = Float.MAX_VALUE
    repeat(20) {
      val drops = List(3 + it % 6) { FluidForm.circle(Offset(random.nextFloat() * 200f, random.nextFloat() * 200f), 12f + random.nextFloat() * 40f) }
      val field = fieldOf(rest(FluidForm.Group(drops, 22f, restFused = true)).apply { if (it % 4 == 3) pairFold = random.nextFloat() })
      val box = GlassPairDraw().prepare(field, visible = 30f, slide = 8f, edge = 1.25f).box
      for (n in 0..200) {
        val x = box[0] + (box[2] - box[0]) * n / 200f
        val y = box[1] + (box[3] - box[1]) * n / 200f
        for ((px, py) in listOf(x to box[1], x to box[3], box[0] to y, box[2] to y)) {
          GlassFieldGeometry.field(field, px, py, sample)
          close = minOf(close, sample.distance)
        }
      }
    }
    assertTrue("sul bordo del riquadro il vetro è a $close px, l'ombra arriva a 38", close > 38f)
  }

  @Test
  fun theFrameAllocatesNothingMoreThanBeforeAndRestAsksForNothing() {
    val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    val allocated = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    fun bytes() = allocated.invoke(bean, Thread.currentThread().id) as Long
    val sample = GlassFieldSample()
    fun perFrame(fused: Boolean): Double {
      val near = FluidForm.Group(five, 22f, restFused = fused)
      val far = FluidForm.Group(five.dropLast(1) + circles(104f, 68f, 30f), 22f, restFused = fused)
      val state = FluidPhysicsState(near)
      val out = GlassFieldPlan()
      val draw = GlassPairDraw()
      fun frames(count: Int) = repeat(count) {
        state.snapTo(if (it % 2 == 0) far else near)
        physicsFieldPlan(state.ensurePlan(), 1f, out)
        if (out.paired) draw.prepare(out, visible = 40f, slide = 8f, edge = 1.25f)
        GlassFieldGeometry.field(out, 60f, 40f, sample)
      }
      // Il primo giro scalda la JVM: finché interpreta, conta anche ciò che poi non alloca.
      frames(20000)
      val before = bytes()
      frames(20000)
      return (bytes() - before) / 20000.0
    }
    val plain = perFrame(false)
    val paired = perFrame(true)
    println("byte per fotogramma: separate %.0f, fuse %.0f".format(plain, paired))
    assertTrue("il raggio per coppia alloca: $paired contro $plain", paired <= plain + 1.0)
    val state = FluidPhysicsState(FluidForm.Group(five, 22f, restFused = true))
    val plan = state.ensurePlan()
    val shape = plan.shape
    repeat(1000) { assertSame(shape, state.ensurePlan().shape) }
  }

  // --- Il gruppo premuto ------------------------------------------------------------------------------------

  /**
   * Premuto, un gruppo è lo stesso gruppo più grande: ogni numero del piano che è una misura cresce con lui. Si scorrono i
   * campi della classe, non un elenco: un valore nuovo che `growPhysicsField` dimentica cade qui, e uno che questa prova
   * non sa se sia una misura anche.
   */
  @Test
  fun aPressedFieldGrowsEveryLengthItHas() {
    val growth = 1.1f
    val form = FluidForm.Group(five, 22f, restFused = true)
    fun plan() = rest(form).apply { pairFold = 0.5f }
    fun numbers(field: java.lang.reflect.Field, of: GlassFieldPlan): FloatArray = when (val value = field.apply { isAccessible = true }.get(of)) {
      is FloatArray -> value
      is Float -> floatArrayOf(value)
      is Int -> floatArrayOf(value.toFloat())
      is Boolean -> floatArrayOf(if (value) 1f else 0f)
      else -> error("${field.name}: di che cosa è fatto?")
    }
    val still = fieldOf(plan())
    // Il motore sa già disegnare lo stesso piano a un'altra scala: è la misura giusta di ogni campo.
    val larger = fieldOf(plan(), growth)
    val pressed = inputs(form).also { physicsFieldPlan(plan(), 1f, it.body); growPhysicsField(it, Offset.Zero, growth) }.body
    assertTrue(pressed.paired)
    val lengths = sortedSetOf<String>()
    val others = sortedSetOf<String>()
    for (field in GlassFieldPlan::class.java.declaredFields.filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }) {
      val want = numbers(field, larger)
      assertArrayEquals("${field.name} non cresce col gruppo", want, numbers(field, pressed), 0.01f)
      if (want.contentEquals(numbers(field, still))) others += field.name else lengths += field.name
    }
    assertEquals(sortedSetOf("blend", "pairBlend", "pairReach", "pairWide", "radii", "rects", "soft"), lengths)
    assertEquals("un campo nuovo: se è una misura deve crescere in GlassFieldPlan.grow, se no va qui",
      sortedSetOf("count", "pairFold", "pairGather", "paired", "pieces", "smooth"), others)
  }

  /** Critico indipendente, rilievo 1: premendo i pezzi crescevano, i raggi di coppia no, e il ponte spariva. */
  @Test
  fun aPressedGroupKeepsItsBridges() {
    val out = StringBuilder()
    for (gap in listOf(16f, 24f, 28f, 30f)) for (growth in listOf(1.05f, 1.1f)) {
      val inputs = inputs(FluidForm.Group(circles(0f, 0f, 28f, 56f + gap, 0f, 28f, 0f, 64f, 28f), 22f, restFused = true))
      assertEquals(GlassBodyKernel.Pairs, inputs.kernel)
      val middle = 28f + gap / 2f
      val pivot = Offset(30f, 32f)
      val still = GlassFieldGeometry.distance(inputs.body, middle, 0f)
      assertTrue("a varco $gap il ponte non c'è: la prova non guarda niente", still < -0.5f)
      growPhysicsField(inputs, pivot, growth)
      val pressed = GlassFieldGeometry.distance(inputs.body, pivot.x + (middle - pivot.x) * growth, pivot.y - pivot.y * growth)
      out.appendLine("varco $gap, crescita $growth: in mezzo al ponte %.2f, premuto %.2f, giusto %.2f".format(still, pressed, still * growth))
      assertEquals("$out", still * growth, pressed, 0.02f)
    }
    println(out)
  }

  // --- Quando il programma non c'è --------------------------------------------------------------------------

  /**
   * Critico indipendente, rilievo 2: col programma rifiutato la fusione dipende dall'ordine. Il viaggio teneva quello dei
   * posti e la forma ferma quello della lista: il contorno scattava alla partenza e alla posa.
   */
  @Test
  fun withARefusedProgramAJourneyStartsAndLandsOnTheShapeAtRest() {
    GlassFieldHealth.installForTesting(
      agsl = true,
      compile = { if (it === GlassShaderSources.BodyPairs8) error("rifiutata") },
      onRefused = { _, _ -> },
    )
    val out = StringBuilder()
    var worst = 0f
    for ((name, drops) in listOf(
      "tre uguali" to circles(0f, 0f, 28f, 76f, 0f, 28f, 38f, 66f, 28f),
      "passo 4" to circles(-34.7f, -26.5f, 56f, 42.8f, -14.3f, 44f, 14.3f, 46.9f, 35f, -46.9f, 40.8f, 27f, 55.1f, 40.8f, 30f),
      "cinque" to five.reversed(),
    )) {
      val from = FluidForm.Group(drops, 22f, restFused = true)
      val to = FluidForm.Group(drops.map { it.copy(frame = it.frame.translate(0f, 20f)) }, 22f, restFused = true)
      for ((moment, t, still) in listOf(Triple("partenza", 0f, from), Triple("posa", Math.nextDown(1f), to))) {
        val rest = physicsFieldPlan(FluidPhysicsState(still).ensurePlan(), 1f, GlassFieldPlan())
        val state = FluidPhysicsState(from).apply { drawnLiquid = true }
        state.driveExternally(from, to) { t }
        val moving = physicsFieldPlan(state.ensurePlan(), 1f, GlassFieldPlan())
        assertFalse(rest.paired)
        assertFalse(moving.paired)
        var jump = 0f
        for (x in -120..160 step 2) for (y in -100..160 step 2) {
          val a = GlassFieldGeometry.distance(rest, x.toFloat(), y.toFloat())
          if (abs(a) < 2f) jump = max(jump, abs(a - GlassFieldGeometry.distance(moving, x.toFloat(), y.toFloat())))
        }
        out.appendLine("$name, $moment: %.3f dp".format(jump))
        worst = max(worst, jump)
      }
    }
    println(out)
    assertTrue("il contorno scatta:\n$out", worst < 0.05f)
  }

  @Test
  fun aCompilerThatRefusesThePairsLeavesTheGroupToTheOldProgram() {
    val fused = FluidForm.Group(five, 22f, restFused = true)
    GlassFieldHealth.installForTesting(
      agsl = true,
      compile = { if (it === GlassShaderSources.BodyPairs8) error("rifiutata") },
      onRefused = { _, _ -> },
    )
    assertFalse(fieldOf(rest(fused)).paired)
    assertEquals(GlassBodyKernel.Eight, inputs(fused).kernel)
    // Gli altri programmi restano sani: la superficie non scende di livello.
    assertTrue(physicsLiquidShadersHealthy())
    // Senza AGSL (Android 9–12) nessuno ha rifiutato niente: la geometria tiene la sua legge, e il ponte non si disegna.
    GlassFieldHealth.installForTesting(agsl = false, compile = {}, onRefused = { _, _ -> })
    assertTrue(fieldOf(rest(fused)).paired)
  }

  /**
   * E-280: il programma a coppie si compila solo per il materiale nuovo. Col vetro di prima un viaggio non lo chiede e tiene
   * l'ordine della lista. Prima che ci sia una superficie non si sa, e vale la lista.
   */
  @Test
  fun onlyTheNewMaterialAsksForTheProgramWithPairs() = runTest {
    val from = FluidForm.Group(five, 22f, restFused = true)
    val to = FluidForm.Group(five.map { it.copy(frame = it.frame.translate(0f, 30f)) }, 22f, restFused = true)
    val list = five.map { it.frame.center.x }
    val places = list.sorted()
    for ((drawn, order) in listOf(false to list, null to list, true to places)) for (morphs in listOf(false, true)) {
      val asked = ArrayList<GlassShaderSource>()
      GlassFieldHealth.installForTesting(agsl = true, compile = { asked += it }, onRefused = { _, _ -> })
      val state = FluidPhysicsState(from).apply { drawnLiquid = drawn }
      val what = "superficie Liquid $drawn, ${if (morphs) "morphTo" else "guida esterna"}"
      val journey = if (morphs) launch(EightMillis(testScheduler)) { state.morphTo(to, tween(400, easing = LinearEasing)) } else null
      if (journey == null) state.driveExternally(from, to) { 0.5f }
      advanceTimeBy(100)
      runCurrent()
      assertEquals(what, drawn == true, GlassShaderSources.BodyPairs8 in asked)
      val plan = state.ensurePlan()
      assertEquals(what, order, List(plan.pieceCount) { plan.pieceRects[it * 4] })
      journey?.cancelAndJoin()
    }
  }

  /**
   * Critico indipendente del 25/12: la guida parte prima che la superficie esista, e il programma a coppie viene rifiutato
   * alla prima composizione. Con le coppie già scelte per posto, a un soffio dalla posa il ponte c'era e un attimo dopo no.
   */
  @Test
  fun aJourneyStartedBeforeTheRefusalLandsOnTheShapeAtRest() {
    GlassFieldHealth.installForTesting(
      agsl = true,
      compile = { if (it === GlassShaderSources.BodyPairs8) error("rifiutata") },
      onRefused = { _, _ -> },
    )
    val drops = circles(60.5f, 140.5f, 28f, 160.5f, 140.5f, 28f, 136.5f, 140.5f, 28f)
    val from = FluidForm.Group(drops, 22f, restFused = true)
    val to = FluidForm.Group(drops.map { it.copy(frame = it.frame.translate(0f, 20f)) }, 22f, restFused = true)
    var progress = 0f
    val state = FluidPhysicsState(from)
    state.driveExternally(from, to) { progress }
    // Ora la superficie si compone: sa che è Liquid, e scopre il rifiuto. La guida si ripete con gli stessi capi.
    state.drawnLiquid = true
    assertTrue(GlassFieldHealth.refused(GlassShaderSources.BodyPairs8))
    state.driveExternally(from, to) { progress }
    progress = Math.nextDown(1f)
    val before = physicsFieldPlan(state.ensurePlan(), 1f, GlassFieldPlan())
    val still = physicsFieldPlan(FluidPhysicsState(to).ensurePlan(), 1f, GlassFieldPlan())
    assertFalse(before.paired)
    var jump = 0f
    for (x in 0..200) for (y in 120..200) {
      val a = GlassFieldGeometry.distance(still, x.toFloat(), y.toFloat())
      if (abs(a) < 6f) jump = max(jump, abs(a - GlassFieldGeometry.distance(before, x.toFloat(), y.toFloat())))
    }
    assertTrue("alla posa il contorno scatta di $jump px", jump < 0.05f)
  }

  /** La guida parte prima della superficie e il programma viene accettato: il percorso non dipende dall'ordine della meta. */
  @Test
  fun aJourneyStartedBeforeTheVerdictTakesTheSamePathInEveryOrder() {
    val from = circles(40.5f, 160.5f, 20f, 160.5f, 160.5f, 20f, 340.5f, 160.5f, 20f)
    val to = circles(110.5f, 160.5f, 20f, 210.5f, 160.5f, 20f, 340.5f, 160.5f, 20f)
    fun halfway(target: List<FluidForm>): List<Float> {
      GlassFieldHealth.installForTesting(agsl = true, compile = {}, onRefused = { _, _ -> })
      val start = FluidForm.Group(from, 22f, restFused = true)
      val state = FluidPhysicsState(start)
      state.driveExternally(start, FluidForm.Group(target, 22f, restFused = true)) { 0.5f }
      state.drawnLiquid = true
      val plan = state.ensurePlan()
      return List(plan.pieceCount) { plan.pieceRects[it * 4] }.sorted()
    }
    val straight = halfway(to)
    for (order in listOf(listOf(1, 0, 2), listOf(2, 1, 0), listOf(1, 2, 0))) assertEquals("$order", straight, halfway(order.map { to[it] }))
  }

  /**
   * Terzo giro del critico, 25/12: la guida parte prima della superficie, il programma c'è, e la superficie è Classic. Coi
   * pezzi già per posto il contorno scattava alla posa, fino a 149 livelli. Vale per ogni cambio di vetro a guida accesa.
   */
  @Test
  fun aJourneyFollowsTheGlassThatDrawsIt() {
    val drops = circles(182.5f, 120.5f, 32f, 110.5f, 120.5f, 32f, 146.5f, 184.5f, 32f)
    val from = FluidForm.Group(drops, 22f, restFused = true)
    val to = FluidForm.Group(drops.map { it.copy(frame = it.frame.translate(0f, 20f)) }, 22f, restFused = true)
    GlassFieldHealth.installForTesting(agsl = true, compile = {}, onRefused = { _, _ -> })
    val list = drops.map { it.frame.center.x }
    var progress = 0f
    val state = FluidPhysicsState(from)
    fun order(): List<Float> = state.ensurePlan().let { plan -> List(plan.pieceCount) { plan.pieceRects[it * 4] } }
    state.driveExternally(from, to) { progress }
    for ((drawn, want) in listOf(false to list, true to list.sorted(), false to list)) {
      state.drawnLiquid = drawn
      for (t in listOf(0.5f, Math.nextDown(1f))) {
        progress = t
        assertEquals("Liquid $drawn, a $t", want, order())
      }
    }
    // L'ordine in cui la forma ferma li disegna: alla posa non cambia niente.
    assertEquals(order(), rest(to).let { plan -> List(plan.pieceCount) { plan.pieceRects[it * 4] } })
  }

  /**
   * Terzo giro del critico, 25/12: l'ombra segue la lista solo verso (o da) una forma ferma di uno o due pezzi, che disegna
   * il programma a otto. Tre gocce quasi nello stesso posto che restano tre scattavano di 18 livelli.
   */
  @Test
  fun theShadowFollowsTheListOnlyTowardsTwoPieces() {
    GlassFieldHealth.installForTesting(agsl = true, compile = {}, onRefused = { _, _ -> })
    fun driven(from: FluidForm.Group, to: FluidForm.Group, t: Float) =
      FluidPhysicsState(from).apply { drawnLiquid = true; driveExternally(from, to) { t } }
    val close = group(160.5f, 160.5f, 40f, 110.5f, 160.5f, 40f, 111.5f, 160.5f, 40f)
    val above = group(160.5f, 140.5f, 40f, 110.5f, 140.5f, 40f, 111.5f, 140.5f, 40f)
    for (t in listOf(0f, 0.5f, Math.nextDown(1f), 1f)) assertEquals("tre che restano tre, a $t", 0f, listed(driven(above, close, t)), 0f)
    val two = group(95f, 120f, 40f, 145f, 120f, 40f)
    val four = group(60f, 60f, 40f, 180f, 60f, 40f, 60f, 200f, 40f, 180f, 200f, 40f)
    assertEquals(1f, listed(driven(four, two, Math.nextDown(1f))), 0.001f)
    assertEquals(1f, listed(driven(two, four, 0f)), 0.001f)
    // Lontane dalla posa sono quattro posti.
    assertEquals(0f, listed(driven(four, two, 0.5f)), 0f)
  }

  private fun group(vararg c: Float) = FluidForm.Group(circles(*c), 22f, restFused = true)

  private fun listed(state: FluidPhysicsState): Float {
    val field = physicsFieldPlan(state.ensurePlan(), 1f, GlassFieldPlan())
    assertTrue(field.paired)
    return GlassPairDraw().prepare(field, visible = 40f, slide = 0f, edge = 1.25f).listed
  }

  /** Interrotto a un soffio dalla posa su due gocce, verso un gruppo di quattro: l'ombra riparte da ciò che si vede. */
  @Test
  fun aJourneyInterruptedNearTwoPiecesKeepsItsShadow() = runTest {
    GlassFieldHealth.installForTesting(agsl = true, compile = {}, onRefused = { _, _ -> })
    val two = group(95f, 120f, 40f, 145f, 120f, 40f)
    val four = group(60f, 60f, 40f, 180f, 60f, 40f, 60f, 200f, 40f, 180f, 200f, 40f)
    val near = group(95f, 110f, 40f, 145f, 110f, 40f, 95f, 130f, 40f, 145f, 130f, 40f)
    val state = FluidPhysicsState(near).apply { drawnLiquid = true }
    val first = launch(EightMillis(testScheduler)) { state.morphTo(two, tween(400, easing = LinearEasing)) }
    advanceTimeBy(395)
    runCurrent()
    val shown = listed(state)
    assertTrue("a un soffio dalla posa: $shown", shown > 0.5f)
    val second = launch(EightMillis(testScheduler)) { state.morphTo(four, tween(400, easing = LinearEasing)) }
    runCurrent()
    assertEquals("alla ridirezione", shown, listed(state), 0.05f)
    second.cancelAndJoin()
    first.cancelAndJoin()
    assertEquals("fermata dov'è", shown, listed(state), 0.05f)
  }

  private class EightMillis(val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
      delay(8)
      return onFrame(scheduler.currentTime * 1_000_000L)
    }
  }

  /** Il programma si prepara appena si vede un gruppo `restFused`, anche di un pezzo solo, e non per chi non lo usa. */
  @Test
  fun theProgramIsWarmedBeforeAThirdPieceAsksForIt() {
    assertEquals(listOf(GlassShaderSources.BodyPairs8), GlassWarmFamily.RestFused.sources)
    assertFalse(GlassShaderSources.BodyPairs8 in GlassWarmFamily.Group.sources)
    assertFalse(GlassShaderSources.BodyPairs8 in GlassShaderSources.travel)
    assertFalse(FluidPhysicsState(five[0]).wantsPairs)
    assertFalse(FluidPhysicsState(FluidForm.Group(five, 22f)).wantsPairs)
    val state = FluidPhysicsState(FluidForm.Group(five.take(1), 22f, restFused = true))
    assertTrue(state.wantsPairs)
    state.snapTo(five[0])
    assertFalse(state.wantsPairs)
    state.driveExternally(FluidForm.Group(five, 22f), FluidForm.Group(five, 22f, restFused = true)) { 0f }
    assertTrue(state.wantsPairs)
  }

  private companion object {
    const val PlainBlends = """
cinque ferme: 0.000 0.000 0.000 0.000 0.000
cinque in viaggio 0.1: 0.000 2.288 2.288 2.288 2.288
cinque in viaggio 0.4: 0.000 19.712 19.712 19.712 19.712
cinque in viaggio 0.8: 0.000 15.039 15.039 15.039 15.013
cinque col collo -0.5: 0.000 0.000 0.000 0.000 0.000
cinque col collo 0.3: 0.000 18.711 14.914 16.679 8.860
cinque col collo 1.0: 0.000 56.463 45.006 50.331 26.736
due fuse -12.0: 0.000 20.780
due fuse 8.0: 0.000 39.250
due fuse 20.0: 0.000 50.844
due fuse 30.0: 0.000 60.262
due fuse 34.0: 0.000 44.691
due fuse 50.0: 0.000 0.000
"""
  }
}
