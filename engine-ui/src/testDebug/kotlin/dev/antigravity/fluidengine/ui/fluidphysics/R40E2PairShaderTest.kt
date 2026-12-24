@file:Suppress("NewApi")

package dev.antigravity.fluidengine.ui.fluidphysics

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassBodyPairs8ShaderString
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldKernelPairs
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowMaskPairs
import dev.antigravity.fluidengine.ui.glass.field.GlassTravelShadowBlock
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
 * coi cicli fermi a [ShadowPieces]. Ogni numero esce su due canali da 8 bit, con pochi millesimi di pixel di grana.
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

  private val shadow = listOf(GlassFieldKernelPairs, GlassTravelShadowBlock, GlassShadowMaskPairs).joinToString("\n")
    .replace("< 8; ++", "< $ShadowPieces; ++") + Asked + """
half4 main(float2 coord) {
    float seen;
    glassShadowMask(coord * 4.0, 6.0, seen);
    return told(seen);
}"""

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

  private fun RuntimeShader.take(field: GlassFieldPlan) {
    setFloatUniform("offset", 0f, 0f)
    setFloatUniform("flex", 1f, 0f, 0f, 1f)
    setFloatUniform("flexCenter", 0f, 0f)
    setFloatUniform("pieceCount", field.count.toFloat())
    setFloatUniform("pieceRect", field.rects)
    setFloatUniform("pieceRadii", field.radii)
    setFloatUniform("pieceBlend", field.blend)
    setFloatUniform("pieceSmooth", field.smooth)
    setFloatUniform("pieceSoft", field.soft)
    setFloatUniform("pairBlend", field.pairBlend)
    setFloatUniform("pairWide", field.pairWide)
    setFloatUniform("pairReach", field.pairReach)
    setFloatUniform("pairFold", field.pairFold)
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
    val paint = Paint().also { it.shader = shader; it.blendMode = BlendMode.SRC; it.isDither = false }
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
    val mask = RuntimeShader(shadow)
    val sample = GlassFieldSample()
    var points = 0
    var fused = 0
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
      val seen = if (field.count > ShadowPieces) null else mask.run { take(field); read(0, -128f, 128f) }
      for (i in distance.indices) {
        GlassFieldGeometry.field(field, (i % Side + 0.5f) * Step, (i / Side + 0.5f) * Step, sample)
        if (abs(sample.distance) >= 127f) continue
        points++
        if (abs(sample.distance - sample.pairs.slabD.take(field.count).min()) > 0.05f) fused++
        fun note(k: Int, gap: Float) { if (gap > worst[k]) { worst[k] = gap; where[k] = case.name } }
        note(0, abs(distance[i] - sample.distance))
        note(1, max(abs(normalX[i] - sample.normalX), abs(normalY[i] - sample.normalY)))
        note(2, max(abs(centerX[i] - sample.centerX), abs(centerY[i] - sample.centerY)))
        // L'ombra legge la stessa sagoma, fuori dal vetro: dentro non la usa nessuno.
        if (seen != null && sample.distance > 0f) note(3, abs(seen[i] - sample.distance))
      }
    }
    println("$empty immagini vuote rifatte; $points punti, $fused dove i pezzi si uniscono: distanza %.4f px, normale %.5f, centro %.4f px, ombra %.4f px".format(worst[0], worst[1], worst[2], worst[3]))
    assertTrue("troppo pochi punti nei ponti: $fused", fused > 2000)
    assertTrue("distanza ${worst[0]} px, ${where[0]}", worst[0] < 0.005f)
    assertTrue("normale ${worst[1]}, ${where[1]}", worst[1] < 0.0005f)
    assertTrue("centro ${worst[2]} px, ${where[2]}", worst[2] < 0.01f)
    assertTrue("ombra ${worst[3]} px, ${where[3]}", worst[3] < 0.005f)
  }

  private companion object {
    const val Side = 60
    const val Step = 4f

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
