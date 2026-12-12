package dev.antigravity.fluidengine.ui.fluid

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Build
import androidx.compose.ui.graphics.Color as Tint
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldHealth
import dev.antigravity.fluidengine.ui.glass.field.GlassOffscreenWarmer
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmStep
import dev.antigravity.fluidengine.ui.glass.field.VoiceGlowShader
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.DataOutputStream
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FluidVoiceGlowRenderTest {
  private val proofs = System.getenv("VOICE_GLOW_PROOFS")?.let { File(it, "native").apply { mkdirs() } }

  @Test fun realShaderAndCanvasAtControlledTimes() {
    val shader = VoiceGlowShader() // Fallire qui se il runtime non accetta sorgente o uniform.
    val canvas = VoiceGlowCanvas()
    for (p in FluidVoiceGlowPreset.entries) for (dark in listOf(true, false)) for (look in FluidVoiceGlowLook.entries) {
      val (w, h, radius) = when (p) {
        FluidVoiceGlowPreset.Field -> Triple(350, 108, 24)
        FluidVoiceGlowPreset.Pill -> Triple(150, 44, 22)
        FluidVoiceGlowPreset.Mobile -> Triple(393, 852, 44)
      }
      val spec = VoiceGlowSpec(FluidVoiceGlowStyle(preset = p, look = look, cornerRadius = radius.dp), dark)
      val m = VoiceGlowMotion()
      val f = VoiceGlowFrame()
      val key = "${p}-${if (dark) "dark" else "light"}-$look"
      val node = RenderNode(key).apply { setPosition(0, 0, w * 2, h * 2) }
      val export = proofs?.let { DataOutputStream(File(it, "$key.bin").outputStream().buffered()) }
      val checks = setOf(60, 90, 120, 150, 180)
      val shots = setOf(1, 2, 3, 4, 5, 30, 45, 60, 75, 90, 105, 120, 150, 180, 198, 228, 258, 288, 312, 345, 360)
      export.use {
        for (n in 1..360) {
          m.step(1.0 / 60, voiceGlowSignal(n), spec, active = n <= 330, processing = n in 181..300)
          f.update(spec, m, w.toFloat(), h.toFloat(), 2f)
          if (export != null) {
            export.writeFloat(f.depth)
            f.uniforms { _, values -> for (v in values) export.writeFloat(v) }
          }
          if (n !in checks && (export == null || n !in shots)) continue
          for (gpu in listOf(true, false)) {
            val bitmap = if (gpu) record(node) {
              it.scale(2f, 2f)
              assertTrue(shader.draw(it, f))
            } else {
              Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888).also {
                canvas.draw(Canvas(it).apply { scale(2f, 2f) }, f)
              }
            }
            assertEquals(0, bitmap.getPixel(0, h * 2 - 1))
            if (n in checks && look == FluidVoiceGlowLook.Glow) checkRim(bitmap, p, dark, n, gpu)
            if (n == 90) checkLight(bitmap, p, look, key)
            if (n == 360) assertEquals(0, bitmap.getPixel(w, h * 2 - 1))
            if (proofs != null) {
              val label = if (gpu) "agsl" else "canvas"
              File(proofs, "$key-$label-$n.png").outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
              }
            }
            bitmap.recycle()
          }
        }
      }
      node.discardDisplayList()
    }
  }

  @After fun resetProbe() = GlassFieldHealth.resetForTesting()

  private fun record(node: RenderNode, draw: (Canvas) -> Unit): Bitmap {
    val canvas = node.beginRecording()
    try {
      draw(canvas)
    } finally {
      node.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hardware = render.invoke(null, node, node.width, node.height) as Bitmap
    return checkNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false)).also { hardware.recycle() }
  }

  // Primo dp dal fondo contro la striscia 1,5–2,5 dp. L'alfa da sola non vede il bianco su bianco.
  private fun checkRim(bitmap: Bitmap, p: FluidVoiceGlowPreset, dark: Boolean, n: Int, gpu: Boolean) {
    val i = n / 30 - 2
    val target = when (p) {
      FluidVoiceGlowPreset.Field -> if (dark) floatArrayOf(38.12f, 37.67f, 32.48f, 26.17f, 22.46f) else floatArrayOf(19.94f, 23.02f, 18.25f, 14.22f, 15.56f)
      FluidVoiceGlowPreset.Pill -> if (dark) floatArrayOf(36.50f, 31.29f, 37.05f, 39.30f, 28.83f) else floatArrayOf(21.27f, 21.99f, 21.94f, 21.50f, 17.61f)
      FluidVoiceGlowPreset.Mobile -> if (dark) floatArrayOf(58.02f, 57.72f, 48.62f, 28.13f, 28.47f) else floatArrayOf(25.89f, 27.07f, 24.57f, 18.02f, 21.74f)
    }[i]
    var sum = 0f
    var samples = 0
    for (x in bitmap.width/4 until bitmap.width*3/4) for (shift in 0..16 step 8) {
      val bg = if (!dark) 250 else if (shift == 0) 34 else 32
      fun channel(y: Int): Float {
        val c = bitmap.getPixel(x, bitmap.height - y)
        return bg + ((c shr shift and 255) - bg) * Color.alpha(c) / 255f
      }
      sum += abs(channel(1) + channel(2) - channel(4) - channel(5)) * .5f
      samples++
    }
    val actual = sum / samples
    assertTrue("$p dark=$dark frame=$n agsl=$gpu RGB=$actual, npm=$target",
      abs(actual - target) < if (gpu) 5f else 10f)
  }

  private fun pose(dark: Boolean, look: FluidVoiceGlowLook, lobe: Tint, band: Tint): VoiceGlowFrame {
    val colors = FluidVoiceGlowColors(lobe, lobe, lobe, lobe, lobe, lobe, lobe, band, band, band, band)
    val spec = VoiceGlowSpec(FluidVoiceGlowStyle(look = look, colors = colors, staticColors = true), dark)
    val m = VoiceGlowMotion()
    repeat(90) { m.step(1.0/60, 1f, spec) }
    return VoiceGlowFrame().apply { update(spec, m, 350f, 108f, 2f) }
  }

  @Test fun softwareSkipsProbeAndRefusalIsSharedAcrossMounts() {
    val frame = pose(true, FluidVoiceGlowLook.Glow, Tint.Red, Tint.Blue)
    val refused = mutableListOf<String>()
    GlassFieldHealth.installForTesting(true, { error("rifiuto di prova") }, { source, _ -> refused += source.name })
    val software = Bitmap.createBitmap(700, 216, Bitmap.Config.ARGB_8888)
    VoiceGlowPainter().draw(Canvas(software), frame, 2f)
    assertTrue(GlassFieldHealth.verdicts().isEmpty())
    val node = RenderNode("ripiego").apply { setPosition(0, 0, 700, 216) }
    repeat(2) {
      val bitmap = record(node) { VoiceGlowPainter().draw(it, frame, 2f) }
      checkLight(bitmap, FluidVoiceGlowPreset.Field, FluidVoiceGlowLook.Glow, "rifiuto")
      assertTrue(bitmap.sameAs(software))
      bitmap.recycle()
    }
    assertEquals(listOf(GlassShaderSources.VoiceGlow.name), refused)
    assertEquals(1, GlassFieldHealth.consultationsForTesting)
    software.recycle()
    node.discardDisplayList()
  }

  @Test fun sharedProgramSnapshotsEveryInstanceAndWarmUp() {
    GlassFieldHealth.resetForTesting()
    GlassOffscreenWarmer.record(listOf(GlassWarmStep.VoiceGlow), 2f).release()
    assertEquals(setOf(GlassShaderSources.VoiceGlow.name), GlassFieldHealth.verdicts().keys)
    val red = pose(true, FluidVoiceGlowLook.Glow, Tint.Red, Tint.Red)
    val blue = pose(false, FluidVoiceGlowLook.Dither, Tint.Blue, Tint.Blue)
    val a = VoiceGlowPainter()
    val b = VoiceGlowPainter()
    val node = RenderNode("istanze").apply { setPosition(0, 0, 700, 216) }
    val one = record(node) { a.draw(it, red, 2f) }
    val two = record(node) { b.draw(it, blue, 2f) }
    assertTrue(!one.sameAs(two))
    node.setPosition(0, 0, 1400, 216)
    val both = record(node) {
      a.draw(it, red, 2f)
      it.translate(700f, 0f)
      b.draw(it, blue, 2f)
    }
    assertTrue(one.sameAs(Bitmap.createBitmap(both, 0, 0, 700, 216)))
    assertTrue(two.sameAs(Bitmap.createBitmap(both, 700, 0, 700, 216)))
    node.discardDisplayList()
    one.recycle()
    two.recycle()
    both.recycle()
  }

  // La somma alfa continua a crescere anche quando un lobo al cambio di lato
  // annerisce la cupola per un solo passo. Controllare il colore del RenderNode.
  @Test @Config(sdk = [33, 35])
  fun mobileDitherKeepsItsColourAcrossTheLobeWrap() {
    val shader = VoiceGlowShader()
    val failures = mutableListOf<String>()
    val csv = StringBuilder("host,dark,tint,n,minRadius,black,lit,alpha,rgbDistance\n")
    for (demo in listOf(false, true)) {
      val w = if (demo) 360 else 393
      val h = if (demo) 240 else 852
      val node = RenderNode("Voice Glow").apply { setPosition(0, 0, w * 2, h * 2) }
      val pixels = IntArray(node.width * node.height)
      for (dark in listOf(false, true)) for (processing in listOf(false, true)) {
        if (demo && processing) continue
        val host = if (demo) "demo" else if (processing) "processing" else "mobile"
        val spec = VoiceGlowSpec(FluidVoiceGlowStyle(
          preset = FluidVoiceGlowPreset.Mobile, look = FluidVoiceGlowLook.Dither,
          cornerRadius = if (demo) 22.dp else 44.dp,
        ), dark)
        val middle = if (processing) 216 else 38
        val motion = VoiceGlowMotion()
        val f = VoiceGlowFrame()
        val distance = DoubleArray(3)
        for (n in 1..middle + 1) {
          motion.step(1.0 / 60, if (processing) voiceGlowSignal(n) else .9f, spec, processing = processing && n > 180)
          if (n < middle - 1) continue
          f.update(spec, motion, w.toFloat(), h.toFloat(), 2f)
          val radius = (0..6).minOf { f.radii[4 * it + 3] }
          if (n == middle) assertTrue("raggio $radius", radius < .002f)
          // Il bianco isola il difetto dalle tinte della palette. Il nero
          // richiesto espressamente deve continuare a poter accendere le celle.
          for (tint in listOf("palette", "white", "black")) {
            if (tint == "black" && (n != middle || processing || demo || !dark)) continue
            if (tint != "palette") {
              for (i in f.ink.indices) f.ink[i] = if (i % 4 == 3 || tint == "white") 1f else 0f
            }
            val image = record(node) {
              it.scale(2f, 2f)
              assertTrue(shader.draw(it, f))
            }
            image.getPixels(pixels, 0, node.width, 0, 0, node.width, node.height)
            if (proofs != null) File(proofs, "wrap-${Build.VERSION.SDK_INT}-$host-$dark-$tint-$n.png").outputStream().use {
              image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
            var black = 0
            var lit = 0
            var alpha = 0L
            var delta = 0L
            val base = if (dark) 32 else 250
            for (pixel in pixels) {
              val a = Color.alpha(pixel)
              if (a == 0) continue
              val r = Color.red(pixel)
              val g = Color.green(pixel)
              val b = Color.blue(pixel)
              if (a > 128) {
                lit++
                if (maxOf(r, g, b) < 10) black++
              }
              alpha += a
              delta += a * (abs(r - base) + abs(g - base) + abs(b - if (dark) 34 else 250))
            }
            val rgb = delta / (3.0 * 255)
            csv.appendLine("$host,$dark,$tint,$n,$radius,$black,$lit,$alpha,$rgb")
            assertTrue(lit > 1000)
            if (tint == "palette") distance[n - middle + 1] = rgb
            if (tint == "black") assertTrue(black > 1000)
            else if (black != 0) failures += "$host dark=$dark $tint frame=$n nero=$black"
          }
        }
        val midpoint = (distance.first() + distance.last()) / 2
        if (!processing && abs(distance[1] - midpoint) > midpoint * .03) {
          failures += "$host dark=$dark salto RGB ${distance.toList()}"
        }
      }
      node.discardDisplayList()
    }
    if (proofs != null) File(proofs, "wrap-${Build.VERSION.SDK_INT}.csv").writeText(csv.toString())
    assertTrue(failures.joinToString("\n"), failures.isEmpty())
  }

  @Test fun transparentTintsDoNotLightCellsAndTheBandFollowsItsOwnAlpha() {
    val shader = VoiceGlowShader()
    val fallback = VoiceGlowCanvas()
    val node = RenderNode("alfa").apply { setPosition(0, 0, 700, 216) }
    val pixels = IntArray(700 * 216)
    val report = StringBuilder("look,dark,agsl,case,alphaSum,blueSum,visible\n")
    for (look in FluidVoiceGlowLook.entries) for (dark in listOf(true, false)) for (gpu in listOf(true, false)) {
      fun measure(lobe: Tint, band: Tint, name: String): Pair<Long, Long> {
        val frame = pose(dark, look, lobe, band)
        val image = if (gpu) record(node) {
          it.scale(2f, 2f)
          assertTrue(shader.draw(it, frame))
        } else Bitmap.createBitmap(700, 216, Bitmap.Config.ARGB_8888).also {
          fallback.draw(Canvas(it).apply { scale(2f, 2f) }, frame)
        }
        image.getPixels(pixels, 0, 700, 0, 0, 700, 216)
        val alpha = pixels.sumOf { Color.alpha(it).toLong() }
        val blue = pixels.sumOf { (Color.blue(it) * Color.alpha(it) + 127L) / 255L }
        report.appendLine("$look,$dark,$gpu,$name,$alpha,$blue,${pixels.count { Color.alpha(it) >= 12 }}")
        if (proofs != null) File(proofs, "alpha-$look-$dark-$gpu-$name.png").outputStream().use {
          image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
        return alpha to blue
      }
      val clear = measure(Tint.Transparent, Tint.Transparent, "clear")
      if (look == FluidVoiceGlowLook.Dither) assertEquals(0L, clear.first) else assertTrue(clear.first > 0L)
      val off = measure(Tint.Red, Tint.Blue.copy(alpha = 0f), "off")
      val half = measure(Tint.Red, Tint.Blue.copy(alpha = .5f), "half")
      val full = measure(Tint.Red, Tint.Blue, "full")
      assertTrue(report.toString(), off.second < half.second && half.second < full.second)
      assertTrue(report.toString(), off.first < half.first && half.first < full.first)
    }
    if (proofs != null) File(proofs, "alpha.csv").writeText(report.toString())
    node.discardDisplayList()
  }

  private fun checkLight(bitmap: Bitmap, p: FluidVoiceGlowPreset, look: FluidVoiceGlowLook, key: String) {
    val row = IntArray(bitmap.width)
    var lit = 0
    var colors = 0
    var farthest = 0
    for (y in 0 until bitmap.height) {
      bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
      for (pixel in row) {
        if (Color.alpha(pixel) < 12) continue
        lit++
        if (Color.red(pixel) != Color.blue(pixel)) colors++
        farthest = maxOf(farthest, bitmap.height - y)
      }
    }
    assertTrue("$key colori=$colors luce=$lit", colors > 60 && lit > bitmap.width)
    val minHeight = when (p) {
      FluidVoiceGlowPreset.Field -> 28
      FluidVoiceGlowPreset.Pill -> 12
      FluidVoiceGlowPreset.Mobile -> 60
    }
    assertTrue("$key altezza=$farthest", farthest >= minHeight)
    if (p == FluidVoiceGlowPreset.Mobile && look == FluidVoiceGlowLook.Glow) assertTrue("$key altezza=$farthest", farthest < bitmap.height/2)
  }

  @Test @Config(sdk = [26, 28])
  fun oldAndroidPaintsWithoutLoadingRuntimeShader() {
    val spec = VoiceGlowSpec(FluidVoiceGlowStyle(), true)
    val m = VoiceGlowMotion()
    val f = VoiceGlowFrame()
    m.step(0.0, .8f, spec, reduced = true)
    f.update(spec, m, 350f, 108f, 2f)
    val bitmap = Bitmap.createBitmap(700, 216, Bitmap.Config.ARGB_8888)
    VoiceGlowPainter().draw(Canvas(bitmap), f, 2f)
    checkLight(bitmap, spec.style.preset, spec.style.look, "API pre-33")
    assertEquals(0, bitmap.getPixel(0, 215))
  }
}
