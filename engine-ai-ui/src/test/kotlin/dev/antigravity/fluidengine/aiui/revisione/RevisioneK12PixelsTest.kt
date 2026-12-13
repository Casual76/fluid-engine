package dev.antigravity.fluidengine.aiui.revisione

import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowLook
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.security.MessageDigest
import java.time.Duration

/**
 * Revisione K-12, tenuta come guardia: `FluidVoiceGlow` composto, fotogrammi fissi. Gli MD5 sono quelli della base
 * cf4862a0 (prima di K-12, `.revisione/pixel-base.xml` del revisore): il fascio di Aria non deve cambiare un pixel della
 * luce di engine-ui. I PNG si scrivono solo con la variabile `REVISIONE_PNG`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class RevisioneK12PixelsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Test fun composedGlowFrames() {
    val out = System.getenv("REVISIONE_PNG")?.let { File(it).also { dir -> dir.mkdirs() } }
    val seen = LinkedHashMap<String, String>()
    var processing by mutableStateOf(false)
    var active by mutableStateOf(true)
    var frame = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Column(Modifier.background(Color(0xFF101014))) {
        FluidVoiceGlow(level = { frame++; (.5 + .45 * kotlin.math.sin(frame * .11)).toFloat() }, active = active,
          processing = processing, modifier = Modifier.size(360.dp, 160.dp)) { Box(Modifier.size(360.dp, 160.dp)) }
        FluidVoiceGlow(level = { .7f }, active = active, processing = processing, darkTheme = false,
          style = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Pill), modifier = Modifier.size(150.dp, 44.dp)) {}
        FluidVoiceGlow(level = .6f, active = active, processing = processing,
          style = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile, look = FluidVoiceGlowLook.Dither),
          modifier = Modifier.size(360.dp, 300.dp)) {}
      }
    }
    val md = MessageDigest.getInstance("MD5")
    fun shot(name: String) {
      val view = compose.activity.window.decorView
      val bmp = compose.runOnUiThread {
        val node = RenderNode("r").also { it.setPosition(0, 0, 400, 520) }
        val c = node.beginRecording(); try { view.draw(c) } finally { node.endRecording() }
        val m = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        val hw = m.invoke(null, node, 400, 520) as Bitmap
        val b = hw.copy(Bitmap.Config.ARGB_8888, false); hw.recycle(); node.discardDisplayList(); b
      }
      val px = IntArray(400 * 520); bmp.getPixels(px, 0, 400, 0, 0, 400, 520)
      val bytes = java.nio.ByteBuffer.allocate(px.size * 4).also { b -> px.forEach { b.putInt(it) } }.array()
      val hex = md.digest(bytes).joinToString("") { "%02x".format(it) }
      println("PIX $name $hex")
      seen[name] = hex
      if (out != null) File(out, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    repeat(3) { advance(2) }
    for (k in 0 until 4) { advance(15); shot("ascolto-$k") }
    compose.runOnIdle { processing = true }
    for (k in 0 until 4) { advance(12); shot("elabora-$k") }
    compose.runOnIdle { processing = false }
    advance(20); shot("ritorno")
    compose.runOnIdle { active = false }
    advance(12); shot("uscita-mezzo")
    advance(30); shot("spento")
    assertEquals(Base, seen)
  }

  private companion object {
    val Base = linkedMapOf(
      "ascolto-0" to "f0e82852238b320ec357ae99ebedf8e0",
      "ascolto-1" to "6cde9bae4b8ea0ac3c2c843f2af5c4ad",
      "ascolto-2" to "e29e9c398fe4b1e7f0b9c314bd9c51c4",
      "ascolto-3" to "4bbd25185a7c254bf583440887b8903d",
      "elabora-0" to "1e0553278785f3777f8c02786d55533d",
      "elabora-1" to "b6c6febbbc3b7eec10e706c3bf67c08a",
      "elabora-2" to "41ad22fa8adbdb82b3e24129d58d5651",
      "elabora-3" to "10fbc230ce5faeba9f0b1bacfe91368b",
      "ritorno" to "3691a2c72bca0c072ede0dbfd445fe65",
      "uscita-mezzo" to "8b6db01802769b126d6fc90ea6d418fa",
      "spento" to "624a7348009fd79bcc3483519485f502",
    )
  }
}
