@file:Suppress("NewApi")

package dev.antigravity.fluidengine.ui.fluidphysics

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShader
import dev.antigravity.fluidengine.ui.glass.backdrop.asAndroidRuntimeShader
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyPairs8ShaderString
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldKernel8
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldKernelPairs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.glass.field.GlassPairDraw
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowMask8
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowMaskPairs
import dev.antigravity.fluidengine.ui.glass.field.GlassTravelShadowBlock
import dev.antigravity.fluidengine.ui.glass.field.setGlassPairField
import dev.antigravity.fluidengine.ui.glass.field.setGlassPairShadow
import kotlin.math.abs
import kotlin.math.max
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · E2 · Lo shader a coppie, **eseguito**, contro il suo gemello Kotlin. Le prove di sagoma ([R40E2ThreeDropsTest])
 * girano sul gemello: senza questa, un errore nel solo AGSL passerebbe.
 *
 * Si disegnano il nucleo e la maschera d'ombra, gli stessi testi che il corpo include. Il corpo intero no: lo Skia del PC lo
 * rifiuta («program is too large»), come quello a otto pezzi di sempre. Il nucleo passa com'è, con otto pezzi; l'ombra solo
 * coi cicli fermi a [ShadowPieces]. Dell'ombra si confronta il valore (E-281). Ogni numero esce su due canali da 8 bit, con pochi millesimi di pixel di grana.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class R40E2PairShaderTest {
  @Before
  fun acceptEveryProgram() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After
  fun reset() = FluidGlassDiagnostics.resetForTesting()

  private val kernel = GlassFieldKernelPairs + Asked + """
half4 main(float2 coord) {
    float2 normal;
    float2 center;
    float distance = glassField(coord * 4.0, normal, center);
    return told(what < 0.5 ? distance : what < 1.5 ? normal.x : what < 2.5 ? normal.y : what < 3.5 ? center.x : center.y);
}"""

  /** Quanta ombra dà la maschera, da 0 a 1. Quella di `GlassShadowMask8` rende anche una distanza, che qui non serve. */
  private fun shadow(kernel: String, mask: String, call: String) = listOf(kernel, GlassTravelShadowBlock, mask).joinToString("\n")
    .replace("< 8; ++", "< $ShadowPieces; ++") + Asked + """
uniform float wide;
half4 main(float2 coord) {
    float seen = what;
    return told($call);
}"""
  private val shadow = shadow(GlassFieldKernelPairs, GlassShadowMaskPairs, "glassShadowMask(coord * 4.0, wide)")
  private val shadowOfBefore = shadow(GlassFieldKernel8, GlassShadowMask8, "glassShadowMask(coord * 4.0, wide, seen)")

  private class Case(val name: String, val field: GlassFieldPlan)

  /** Da tre a otto pezzi: gocce e lastre con quattro angoli diversi e raccordo continuo, a due scale, anche a metà fusione. */
  private fun cases(): List<Case> {
    val random = Random(21)
    return List(18) { n ->
      val round = n % 3 != 2
      val pieces = List(3 + n % 6) {
        val center = Offset(20f + random.nextFloat() * 200f, 20f + random.nextFloat() * 200f)
        val a = 10f + random.nextFloat() * 40f
        val b = 10f + random.nextFloat() * 40f
        fun corner() = random.nextFloat() * minOf(a, b)
        if (round) FluidForm.circle(center, a)
        else FluidForm.Slab(Rect(center.x - a, center.y - b, center.x + a, center.y + b), FluidCornerRadii(corner(), corner(), corner(), corner()), random.nextFloat())
      }
      val blend = listOf(22f, 8f, 44f)[n % 3]
      val plan = PhysicsRenderPlan().also { buildRestPlan(it, FluidForm.Group(pieces, blend, restFused = true)) }
      if (n % 4 == 3) plan.pairFold = random.nextFloat()
      Case("$n: ${pieces.size} ${if (round) "gocce" else "lastre"}, ponte $blend, fusione di prima ${plan.pairFold}", physicsFieldPlan(plan, if (n % 2 == 0) 1f else 0.5f, GlassFieldPlan()))
    }
  }

  private val draw = GlassPairDraw()

  /** Gli uniform come li manda il motore. [visible]: fin dove il corpo guarda fuori dalla sagoma. */
  private fun RuntimeShader.take(field: GlassFieldPlan, paired: Boolean = true, visible: Float = 1000f) {
    setFloatUniform("offset", 0f, 0f)
    setFloatUniform("flex", 1f, 0f, 0f, 1f)
    setFloatUniform("flexCenter", 0f, 0f)
    setFloatUniform("pieceCount", field.count.toFloat())
    setFloatUniform("pieceRect", field.rects)
    setFloatUniform("pieceRadii", field.radii)
    setFloatUniform("pieceBlend", field.blend)
    setFloatUniform("pieceSmooth", field.smooth)
    setFloatUniform("pieceSoft", field.soft)
    if (paired) setGlassPairField(field, draw.prepare(field, visible, slide = 0f, edge = Edge), Edge)
  }

  /** Un numero per punto: vedi [Asked]. */
  private fun RuntimeShader.read(what: Int, low: Float, high: Float): FloatArray {
    setFloatUniform("what", what.toFloat())
    setFloatUniform("range", low, high)
    // Sotto carico Robolectric può consegnare un'immagine vuota: lo shader scrive sempre alfa piena, quindi si riconosce.
    repeat(20) { attempt ->
      val pixels = draw(this)
      if (pixels.all { it ushr 24 == 255 }) return FloatArray(pixels.size) { low + (pixels[it] and 0xFFFF) / 65535f * (high - low) }
      empty++
      Thread.sleep(5L * attempt)
    }
    error("venti immagini vuote di fila: lo shader non è stato disegnato")
  }

  private var empty = 0

  private fun draw(shader: RuntimeShader): IntArray {
    val node = RenderNode("nucleo").apply { setPosition(0, 0, Side, Side) }
    val paint = Paint().also { it.shader = shader.asAndroidRuntimeShader(); it.blendMode = BlendMode.SRC; it.isDither = false }
    val canvas = node.beginRecording()
    try {
      canvas.drawRect(0f, 0f, Side.toFloat(), Side.toFloat(), paint)
    } finally {
      node.endRecording()
    }
    // Un Canvas su un'immagine rifiuta RuntimeShader: serve il disegno della finestra.
    val int = Int::class.javaPrimitiveType
    val render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java, int, int)
    val hardware = render.invoke(null, node, Side, Side) as Bitmap
    val bitmap = checkNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false)).also { hardware.recycle() }
    return IntArray(Side * Side).also { bitmap.getPixels(it, 0, Side, 0, 0, Side, Side); bitmap.recycle() }
  }

  @Test
  fun theShaderAndItsKotlinTwinAreTheSameField() {
    // Quello che si prova qui è quello che il corpo disegna.
    for (part in listOf(GlassFieldKernelPairs, GlassTravelShadowBlock, GlassShadowMaskPairs)) assertTrue(part in GlassBodyPairs8ShaderString)
    val shader = RuntimeShader(kernel)
    val sample = GlassFieldSample()
    var points = 0
    var fused = 0
    var glass = 0
    var beyond = 0
    var edge = 0
    val worst = FloatArray(4)
    val where = Array(4) { "" }
    for (case in cases()) {
      val field = case.field
      assertTrue(case.name, field.paired)
      shader.take(field)
      val distance = shader.read(0, -128f, 128f)
      val normalX = shader.read(1, -1.5f, 1.5f)
      val normalY = shader.read(2, -1.5f, 1.5f)
      val centerX = shader.read(3, -20f, 280f)
      val centerY = shader.read(4, -20f, 280f)
      // Con la portata vera dell'ombra: fin lì la distanza è la stessa, oltre può solo dire «più lontano di così».
      shader.take(field, visible = Visible)
      val near = shader.read(0, -128f, 128f)
      // Attorno al contorno, dove uno scarto si vedrebbe, si legge quattro pixel per volta: la grana è 0,00006 px.
      val close = CloseFrom.map { it to shader.read(0, it, it + 4f) }
      for (i in distance.indices) {
        GlassFieldGeometry.field(field, (i % Side + 0.5f) * Step, (i / Side + 0.5f) * Step, sample)
        if (abs(sample.distance) >= 127f) continue
        points++
        if (abs(sample.distance - sample.pairs.slabD.take(field.count).min()) > 0.05f) fused++
        fun note(k: Int, gap: Float) { if (gap > worst[k]) { worst[k] = gap; where[k] = case.name } }
        note(0, abs(distance[i] - sample.distance))
        if (sample.distance <= Visible) note(0, abs(near[i] - sample.distance)) else {
          beyond++
          assertTrue("${case.name}: oltre la portata dell'ombra ${near[i]} px", near[i] > Visible - 0.01f)
        }
        for ((from, read) in close) if (sample.distance > from + 0.01f && sample.distance < from + 3.99f) {
          edge++
          note(3, abs(read[i] - sample.distance))
        }
        // Normale e centro li legge solo il vetro: fuori sono quelli del pezzo più vicino.
        if (sample.distance >= Edge - 0.01f) continue
        glass++
        note(1, max(abs(normalX[i] - sample.normalX), abs(normalY[i] - sample.normalY)))
        note(2, max(abs(centerX[i] - sample.centerX), abs(centerY[i] - sample.centerY)))
      }
    }
    println("$empty immagini vuote rifatte; $points punti, $fused dove i pezzi si uniscono, $glass nel vetro, $beyond oltre l'ombra: distanza %.4f px, normale %.5f, centro %.4f px; $edge punti vicini al contorno: %.6f px".format(worst[0], worst[1], worst[2], worst[3]))
    assertTrue("troppo pochi punti nei ponti: $fused", fused > 2000)
    assertTrue("troppo pochi punti: $glass nel vetro, $beyond oltre l'ombra", glass > 2000 && beyond > 2000)
    assertTrue("distanza ${worst[0]} px, ${where[0]}", worst[0] < 0.005f)
    assertTrue("vicino al contorno $edge punti: ${worst[3]} px, ${where[3]}", edge > 1000 && worst[3] < Rounding)
    assertTrue("normale ${worst[1]}, ${where[1]}", worst[1] < 0.0005f)
    assertTrue("centro ${worst[2]} px, ${where[2]}", worst[2] < 0.01f)
  }

  /** Quanta ombra: E-281. */
  private fun RuntimeShader.shade(field: GlassFieldPlan, sigma: Float, paired: Boolean = true): FloatArray {
    take(field, paired)
    if (paired) setGlassPairShadow(draw)
    setFloatUniform("wide", sigma)
    return read(0, 0f, 1f)
  }

  /** Gruppi in cui tre pezzi o più si coprono nello stesso punto, e uno in cui non si copre nessuno. */
  private fun crowds(): List<Pair<String, List<FluidForm>>> = listOf(
    "tre gocce addosso" to listOf(
      FluidForm.circle(Offset(95f, 100f), 40f),
      FluidForm.circle(Offset(140f, 105f), 32f),
      FluidForm.circle(Offset(115f, 140f), 36f),
    ),
    "cinque in fila fitta" to List(5) { FluidForm.circle(Offset(50f + it * 32f, 110f + it % 2 * 14f), 30f) },
    "una lastra e tre gocce" to listOf(
      FluidForm.Slab(Rect(60f, 80f, 180f, 140f), FluidCornerRadii(20f, 20f, 20f, 20f), 1f),
      FluidForm.circle(Offset(80f, 85f), 28f),
      FluidForm.circle(Offset(110f, 80f), 34f),
      FluidForm.circle(Offset(175f, 135f), 24f),
    ),
    "quattro staccate" to List(4) { FluidForm.circle(Offset(60f + it % 2 * 120f, 60f + it / 2 * 120f), 34f) },
  )

  private fun rest(pieces: List<FluidForm>, fold: Float = 0f, gather: Float = 0f): GlassFieldPlan {
    val plan = PhysicsRenderPlan().also { buildRestPlan(it, FluidForm.Group(pieces, 22f, restFused = true)) }
    plan.pairFold = fold
    plan.pairGather = gather
    return physicsFieldPlan(plan, 1f, GlassFieldPlan())
  }

  private fun worst(a: FloatArray, b: FloatArray): Float = a.indices.maxOf { abs(a[it] - b[it]) }

  @Test
  fun theShadowIsTheSameInEveryListOrder() {
    val mask = RuntimeShader(shadow)
    val before = RuntimeShader(shadowOfBefore)
    var listed = 0f
    for ((name, pieces) in crowds()) for (sigma in listOf(6f, 20f)) {
      val here = "$name, sigma $sigma"
      val field = rest(pieces)
      assertTrue(here, field.paired)
      val shade = mask.shade(field, sigma)
      // Uno per uno: la maschera non è vuota, e non è piena dappertutto.
      assertTrue(here, shade.max() > 0.5f && shade.min() < 0.01f)
      val folded = rest(pieces, fold = 1f)
      val old = before.shade(folded, sigma, paired = false)
      // Appena lasciato il programma a otto pezzi l'ombra è la sua, colli compresi: qui li prepara la CPU (GlassPairDraw), là
      // li rifà ogni pixel. Resta ciò che si taglia oltre tre sigma.
      val step = worst(mask.shade(folded, sigma), old)
      assertTrue("$here: $step da GlassShadowMask8", step < Cut)
      // Dove nessuno si copre le due regole danno lo stesso numero.
      if (name == "quattro staccate") assertTrue(here, worst(shade, old) < Cut)
      for (turn in 1 until pieces.size) for (back in listOf(false, true)) {
        val other = (pieces.drop(turn) + pieces.take(turn)).let { if (back) it.reversed() else it }
        val gap = worst(shade, mask.shade(rest(other), sigma))
        assertTrue("$here, lista girata di $turn${if (back) " e rovesciata" else ""}: l'ombra cambia di $gap", gap < 0.0005f)
        listed = max(listed, worst(old, before.shade(rest(other, fold = 1f), sigma, paired = false)))
      }
    }
    println("ombra: con l'ordine della lista GlassShadowMask8 cambia fino a %.3f".format(listed))
    // Se la regola vecchia non cambiasse, queste scene non proverebbero niente.
    assertTrue("scene troppo facili: $listed", listed > 0.05f)
  }

  /** Terzo giro del critico, 25/12: tre gocce, due a un pixel l'una dall'altra, restano tre. La lista non si vede. */
  @Test
  fun threeCloseDropsStayingThreeDoNotFollowTheList() {
    val mask = RuntimeShader(shadow)
    val before = RuntimeShader(shadowOfBefore)
    val drops = listOf(150f, 100f, 101f).map { FluidForm.circle(Offset(it, 120f), 40f) }
    for (sigma in listOf(6f, 20f)) {
      val gap = worst(mask.shade(rest(drops), sigma), mask.shade(rest(drops.sortedBy { it.frame.center.x }), sigma))
      val old = worst(before.shade(rest(drops, fold = 1f), sigma, paired = false),
        before.shade(rest(drops.sortedBy { it.frame.center.x }, fold = 1f), sigma, paired = false))
      println("tre gocce vicine, sigma $sigma: la lista cambia l'ombra di $gap, col conto di prima di $old")
      assertTrue("sigma $sigma: l'ombra cambia di $gap", gap < 0.0005f)
    }
  }

  /**
   * Critico indipendente del 25/12: quattro gocce che si posano due a due sullo stesso posto facevano l'ombra di tre. Copie
   * coincidenti valgono una goccia sola, anche nel collo, e l'ombra è quella delle due gocce ferme.
   */
  @Test
  fun coincidentCopiesCastTheShadowOfOne() {
    val mask = RuntimeShader(shadow)
    val before = RuntimeShader(shadowOfBefore)
    for ((name, two) in listOf(
      "staccate" to listOf(FluidForm.circle(Offset(58f, 120f), 36f), FluidForm.circle(Offset(182f, 120f), 36f)),
      "col ponte" to listOf(FluidForm.circle(Offset(76f, 120f), 36f), FluidForm.circle(Offset(160f, 120f), 36f)),
      // Qui le due regole differiscono, e l'ombra deve arrivare a quella del programma che disegnerà le due gocce ferme.
      "sovrapposte" to listOf(FluidForm.circle(Offset(95f, 120f), 40f), FluidForm.circle(Offset(145f, 130f), 34f)),
      "sovrapposte uguali" to listOf(FluidForm.circle(Offset(95f, 120f), 40f), FluidForm.circle(Offset(145f, 120f), 40f)),
    )) for (sigma in listOf(6f, 20f)) {
      val still = before.shade(rest(two), sigma, paired = false)
      // Le due gocce nell'ordine in cui stanno ferme: con due che si coprono il programma a otto pezzi dipende dalla lista.
      for (copies in listOf(listOf(0, 0, 1, 1), listOf(0, 1, 0), listOf(0, 1, 0, 1, 1))) {
        // Come all'ultimo fotogramma di un viaggio che si posa su due gocce.
        val field = rest(copies.map { two[it] }, gather = 1f)
        assertTrue(field.paired)
        val gap = worst(mask.shade(field, sigma), still)
        assertTrue("$name, sigma $sigma, copie $copies: l'ombra cambia di $gap", gap < Cut)
      }
    }
  }

  /**
   * L'uscita dal riquadro confronta il punto **nel sistema dei pezzi**: con un vetro spostato, girato e schiacciato. Il corpo
   * intero qui non si compila, quindi si esegue il suo `main` vero sopra un corpo finto, tutto pieno.
   */
  @Test
  fun theWayOutLooksAtThePointInTheSpaceOfThePieces() {
    val main = GlassBodyPairs8ShaderString.substringAfterLast("uniform float4 pairBox;", "")
    assertTrue("glassBody(coord)" in main)
    val shader = RuntimeShader(GlassFieldKernelPairs + "\nuniform float4 pairBox;\nhalf4 glassBody(float2 coord) { return half4(1.0); }" + main)
    val box = floatArrayOf(14f, 22f, 47f, 41f)
    for ((offset, flex) in listOf(
      Offset.Zero to floatArrayOf(1f, 0f, 0f, 1f),
      Offset(9f, -6f) to floatArrayOf(1f, 0f, 0f, 1f),
      Offset(-5f, 4f) to floatArrayOf(1.2f, 0.25f, 0.25f, 0.85f),
    )) {
      shader.take(rest(crowds().first().second))
      shader.setFloatUniform("offset", offset.x, offset.y)
      shader.setFloatUniform("flex", flex[0], flex[1], flex[2], flex[3])
      shader.setFloatUniform("flexCenter", 30f, 28f)
      shader.setFloatUniform("pairBox", box)
      var pixels = draw(shader)
      for (attempt in 1..20) if (pixels.all { it == 0 }) pixels = draw(shader)
      var wrong = 0
      var inside = 0
      for (i in pixels.indices) {
        val relX = i % Side + 0.5f + offset.x - 30f
        val relY = i / Side + 0.5f + offset.y - 28f
        val x = 30f + flex[0] * relX + flex[1] * relY
        val y = 28f + flex[2] * relX + flex[3] * relY
        val room = minOf(minOf(x - box[0], box[2] - x), minOf(y - box[1], box[3] - y))
        if (abs(room) < 0.01f) continue
        if (room > 0f) inside++
        if ((pixels[i] ushr 24 == 255) != (room > 0f)) wrong++
      }
      assertTrue("offset $offset: $wrong pixel sbagliati su ${pixels.size}, $inside dentro", wrong == 0 && inside in 200..3000)
    }
  }

  private companion object {
    const val Side = 60
    const val Step = 4f

    /** Le finestre in cui si legge la distanza vicino al contorno, larghe quattro pixel. */
    val CloseFrom = listOf(-6f, -2f, 2f)

    /**
     * Di quanto shader e gemello possono differire vicino al contorno, in pixel. **Non va allargato:** è il solo
     * arrotondamento. A 250 px dall'origine un `float` cammina a passi di 0,000015 px, e una distanza ne somma una ventina;
     * misurato il 25/12/2026 il peggiore è 0,0003 px, con il 99,9% dei punti sotto 0,00006. Una formula diversa, anche di
     * poco, dà centesimi: se la prova cade c'è un errore, non un limite stretto.
     */
    const val Rounding = 0.0005f

    /** La rampa del contorno e la portata dell'ombra, in pixel, come le manda il corpo. */
    const val Edge = 1.25f
    const val Visible = 40f

    /** Quanto può valere un'ombra tagliata a tre sigma, un pezzo per volta: due livelli su mille della sola maschera. */
    const val Cut = 0.004f

    /** Quanti pezzi accetta lo Skia del PC nel programma dell'ombra. */
    const val ShadowPieces = 5

    /** Il numero chiesto con `what`, fra `range.x` e `range.y`, su verde e blu: 16 bit, i più alti nel verde. */
    const val Asked = """
uniform float what;
uniform float2 range;
half4 told(float value) {
    float whole = floor(clamp((value - range.x) / (range.y - range.x), 0.0, 1.0) * 65535.0 + 0.5);
    float high = floor(whole / 256.0);
    return half4(0.0, half(high / 255.0), half((whole - high * 256.0) / 255.0), 1.0);
}"""
  }
}
