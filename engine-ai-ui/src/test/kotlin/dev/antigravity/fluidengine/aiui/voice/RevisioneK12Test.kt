package dev.antigravity.fluidengine.aiui.voice

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowSweep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.abs

/** Prove della revisione di K-12/P-78 (temporanee, non da unire così). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class RevisioneK12Test {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val ink = Color(0xFF101014)
  private val field = FluidVoiceGlowStyle(cornerRadius = 22.dp, sweep = FluidVoiceGlowSweep())

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }
  private fun settle() = repeat(3) { advance(2) }
  private fun framesWanted(): Boolean = Recomposer.runningRecomposers.value.any { it.hasPendingWork }

  /** R1 · L'alone del campo acceso ma che nessuno disegna (campo nascosto, F8.103b; spec senza composer): l'orologio gira. */
  @Test fun haloNobodyDrawsStillRunsTheClock() {
    var reads = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      rememberFluidDictationGlowHalo(level = { reads++; .6f }, active = true)
      Box(Modifier.size(100.dp))
    }
    settle()
    advance(10)
    val before = reads
    advance(120)
    println("R1 letture del livello in 120 fotogrammi senza nessun disegno: ${reads - before}; fotogrammi chiesti: ${framesWanted()}")
    assertFalse("nessun disegno, nessun fotogramma: letture ${reads - before}", framesWanted())
  }

  /** R1b · Controllo: tolto dalla composizione (pop-up chiuso) l'orologio si ferma. */
  @Test fun haloLeavingCompositionStops() {
    var shown by mutableStateOf(true)
    var reads = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      if (shown) rememberFluidDictationGlowHalo(level = { reads++; .6f }, active = true)
      Box(Modifier.size(100.dp))
    }
    settle(); advance(10)
    compose.runOnIdle { shown = false }
    settle()
    val before = reads
    advance(45)
    assertEquals(before, reads)
    assertFalse(framesWanted())
  }

  /** R1c · Controllo: alone in pausa e alone spento dopo l'uscita. */
  @Test fun haloPausedAndOffStop() {
    var paused by mutableStateOf(false)
    var active by mutableStateOf(true)
    var reads = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      rememberFluidDictationGlowHalo(level = { reads++; .6f }, active = active, paused = paused)
      Box(Modifier.size(100.dp))
    }
    settle(); advance(10)
    compose.runOnIdle { paused = true }
    settle(); advance(4)
    var before = reads
    advance(45)
    assertEquals("pausa", before, reads)
    assertFalse("pausa", framesWanted())
    compose.runOnIdle { paused = false; active = false }
    settle(); advance(60)
    before = reads
    advance(45)
    assertEquals("spento", before, reads)
    assertFalse("spento", framesWanted())
  }

  /**
   * R2 · Movimento ridotto (correzione scelta dall'orchestratore, D-109): una posa fissa e leggibile al livello tenuto
   * (0,62), indipendente dal primo campione. Il revisore chiedeva che la posa seguisse il livello; con la posa fissa la
   * prova chiede invece che il silenzio all'accensione sia già leggibile e che la posa non cambi.
   */
  @Test fun reducedMotionHoldsAReadablePoseFromSilence() {
    var value = 0f
    var on by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(level = { value }, active = on, reducedMotion = true, style = field, modifier = Modifier.size(360.dp, 240.dp))
      }
    }
    settle()
    compose.runOnIdle { on = true }
    settle()
    val silent = lit(record(360, 240))
    value = .8f
    advance(30)
    val afterVoice = lit(record(360, 240))
    compose.runOnIdle { on = false }
    settle()
    compose.runOnIdle { on = true }
    settle()
    val loud = lit(record(360, 240))
    println("R2 pixel accesi: silenzio all'accensione=$silent, dopo la voce (stessa sessione)=$afterVoice, acceso con voce .8=$loud")
    assertTrue("leggibile anche dal silenzio: $silent px", silent > 10_000)
    assertEquals("ferma: la voce non la cambia", silent, afterVoice)
    assertEquals("indipendente dal primo campione", silent, loud)
    assertFalse(framesWanted())
  }

  private fun lit(image: Bitmap): Int {
    var n = 0
    val r0 = 0x10; val g0 = 0x10; val b0 = 0x14
    for (y in 0 until image.height) for (x in 0 until image.width) {
      val p = image.getPixel(x, y)
      if (abs((p shr 16 and 255) - r0) + abs((p shr 8 and 255) - g0) + abs((p and 255) - b0) >= 24) n++
    }
    return n
  }

  private fun record(width: Int, height: Int): Bitmap = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val node = RenderNode("rev").also { it.setPosition(0, 0, width, height) }
    val canvas = node.beginRecording()
    try { view.draw(canvas) } finally { node.endRecording() }
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hardware = render.invoke(null, node, node.width, node.height) as Bitmap
    val bitmap = checkNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false))
    hardware.recycle()
    node.discardDisplayList()
    bitmap
  }
}
