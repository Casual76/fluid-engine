package dev.antigravity.fluidengine.aiui.voice

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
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

/**
 * R38 · K-14 (fase 2, P7 del contratto v1.1) · Il tetto (`ceiling`) di [FluidDictationGlow]:
 * il fascio è spento fino a `ceiling` e si riaccende sfumando nei 64 dp sotto (`FluidDictationGlowDefaults.CeilingFade`),
 * senza un taglio dritto, sia in ascolto sia in elaborazione, col movimento ridotto, sul ripiego API 32, senza mascherare
 * il contenuto e con zero fotogrammi a riposo.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class K14DictationGlowCeilingTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val ink = Color(0xFF101014)
  private val mobile = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile, sweep = FluidVoiceGlowSweep())

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun settle() = repeat(3) { advance(2) }
  private fun framesWanted(): Boolean = Recomposer.runningRecomposers.value.any { it.hasPendingWork }

  private fun record(width: Int, height: Int): Bitmap = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val node = RenderNode("K-14-ceiling").also { it.setPosition(0, 0, width, height) }
    val canvas = node.beginRecording()
    try {
      view.draw(canvas)
    } finally {
      node.endRecording()
    }
    val render = HardwareRenderer::class.java.getDeclaredMethod(
      "createHardwareBitmap", RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
    )
    val hardware = render.invoke(null, node, node.width, node.height) as Bitmap
    val bitmap = checkNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false))
    hardware.recycle()
    node.discardDisplayList()
    bitmap
  }

  /** Differenza media RGB rispetto a [bg] nella striscia verticale [yStart, yEnd). */
  private fun bandEnergy(image: Bitmap, bg: Color, yStart: Int, yEnd: Int): Double {
    val r0 = (bg.red * 255).toInt()
    val g0 = (bg.green * 255).toInt()
    val b0 = (bg.blue * 255).toInt()
    var sum = 0.0
    var count = 0
    for (y in yStart.coerceAtLeast(0) until yEnd.coerceAtMost(image.height)) {
      for (x in 0 until image.width) {
        val p = image.getPixel(x, y)
        sum += abs((p shr 16 and 255) - r0) + abs((p shr 8 and 255) - g0) + abs((p and 255) - b0)
        count++
      }
    }
    return if (count == 0) 0.0 else sum / count
  }

  /** Differenza media RGB rispetto a [bg] nella singola riga [y]. */
  private fun rowEnergy(image: Bitmap, bg: Color, y: Int): Double = bandEnergy(image, bg, y, y + 1)

  /** Differenza massima RGB rispetto a [bg] nella singola riga [y]. */
  private fun rowMaxDelta(image: Bitmap, bg: Color, y: Int): Int {
    val r0 = (bg.red * 255).toInt()
    val g0 = (bg.green * 255).toInt()
    val b0 = (bg.blue * 255).toInt()
    var best = 0
    for (x in 0 until image.width) {
      val p = image.getPixel(x, y)
      val d = abs((p shr 16 and 255) - r0) + abs((p shr 8 and 255) - g0) + abs((p and 255) - b0)
      if (d > best) best = d
    }
    return best
  }

  /** Quanti pixel superano la soglia di luce nella striscia [yStart, yEnd). */
  private fun litIn(image: Bitmap, bg: Color, yStart: Int, yEnd: Int, threshold: Int = 10): Int {
    val r0 = (bg.red * 255).toInt()
    val g0 = (bg.green * 255).toInt()
    val b0 = (bg.blue * 255).toInt()
    var lit = 0
    for (y in yStart.coerceAtLeast(0) until yEnd.coerceAtMost(image.height)) {
      for (x in 0 until image.width) {
        val p = image.getPixel(x, y)
        val d = abs((p shr 16 and 255) - r0) + abs((p shr 8 and 255) - g0) + abs((p and 255) - b0)
        if (d >= threshold) lit++
      }
    }
    return lit
  }

  @Test fun ceilingSilencesAboveAndFadesSmoothlyOver64DpInListeningAndProcessing() {
    assertEquals(64.dp, FluidDictationGlowDefaults.CeilingFade)
    var ceiling by mutableStateOf(Dp.Unspecified)
    var processing by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          processing = processing,
          reducedMotion = true,
          style = mobile,
          ceiling = ceiling,
          modifier = Modifier.size(360.dp, 240.dp),
        )
      }
    }
    settle()
    // Controllo di base: senza ceiling la luce arriva bene sopra y = 80 dp (dimostra che la prova non e' vuota).
    val unmasked = record(360, 240)
    val litAboveUnmasked = litIn(unmasked, ink, 0, 80)
    assertTrue("senza ceiling il fascio deve illuminare sopra 80 dp: $litAboveUnmasked", litAboveUnmasked > 200)
    val belowUnmasked = bandEnergy(unmasked, ink, 152, 230)

    // Con ceiling = 80 dp: spento sopra 80 dp, sfumato fra 80 e 144 dp, pieno sotto 144 dp.
    compose.runOnIdle { ceiling = 80.dp }
    settle()
    assertFalse("con Riduci movimento e ceiling nessun orologio", framesWanted())
    val masked = record(360, 240)
    assertEquals("nessun pixel acceso sopra ceiling (0..80 dp)", 0, litIn(masked, ink, 0, 80))

    val justBelow = bandEnergy(masked, ink, 80, 92)
    val midFade = bandEnergy(masked, ink, 108, 124)
    val belowFade = bandEnergy(masked, ink, 152, 230)
    assertTrue("sfumatura progressiva nei 64 dp: justBelow=$justBelow < midFade=$midFade < belowFade=$belowFade",
      justBelow < midFade && midFade < belowFade)
    assertTrue("a 80..92 dp la luce e' attenuata rispetto all'originale", justBelow < bandEnergy(unmasked, ink, 80, 92) * .35)
    assertEquals("sotto ceiling + 64 dp la luce resta intatta", belowUnmasked, belowFade, 1.5)

    // Anche in elaborazione (processing = true) sopra ceiling resta spento e sotto e' acceso.
    compose.runOnIdle { processing = true }
    settle()
    assertFalse("in elaborazione con Riduci movimento e ceiling nessun orologio", framesWanted())
    val procMasked = record(360, 240)
    assertEquals("in elaborazione nessun pixel acceso sopra ceiling", 0, litIn(procMasked, ink, 0, 80))
    assertTrue("in elaborazione il fascio resta acceso sotto ceiling", litIn(procMasked, ink, 144, 240) > 200)
  }

  @Test fun ceilingZeroFadesTopEdgeAndDoesNotMaskContent() {
    val barColor = Color(0xFFFF4040)
    var ceiling by mutableStateOf(60.dp)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          reducedMotion = true,
          style = mobile,
          layer = FluidDictationGlowLayer.Under,
          ceiling = ceiling,
          modifier = Modifier.size(360.dp, 240.dp),
        ) {
          // Contenuto nella barra sopra ceiling: non deve essere mascherato dal tetto della luce.
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.offset(x = 20.dp, y = 16.dp).size(80.dp, 20.dp).background(barColor))
          }
        }
      }
    }
    settle()
    val withBar = record(360, 240)
    // Il contenuto sopra ceiling resta pieno e invariato.
    val p = withBar.getPixel(50, 25)
    assertEquals(255, p shr 16 and 255)
    assertTrue("il contenuto nella barra sopra ceiling resta nitido", (p shr 8 and 255) < 80)
    // Altrove sopra ceiling (es. x = 200..320, y = 0..60) nessun pixel acceso dal fascio.
    for (y in 0 until 60) for (x in 200 until 320) {
      val px = withBar.getPixel(x, y)
      val d = abs((px shr 16 and 255) - 16) + abs((px shr 8 and 255) - 16) + abs((px and 255) - 20)
      assertTrue("nessuna luce sopra ceiling a ($x,$y): d=$d", d < 10)
    }

    // ceiling = 0.dp (caso T14: contenitore = sola zona tasti): bordo alto spento e sfumato nei primi 64 dp.
    compose.runOnIdle { ceiling = 0.dp }
    settle()
    val zeroCeiling = record(360, 240)
    val topStrip = bandEnergy(zeroCeiling, ink, 0, 6)
    val lowerStrip = bandEnergy(zeroCeiling, ink, 80, 140)
    assertTrue("con ceiling = 0 dp il bordo superiore sfuma: top=$topStrip << lower=$lowerStrip", topStrip < lowerStrip * .2)

    // ceiling >= altezza: tutta la luce spenta.
    compose.runOnIdle { ceiling = 240.dp }
    settle()
    val allMasked = record(360, 240)
    assertEquals("con ceiling >= altezza nessuna luce nel fascio", 0, litIn(allMasked, ink, 60, 240))
  }

  @Test fun ceilingStillUsesZeroFramesAtRestOffOrPaused() {
    var active by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var reads = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { reads++; .8f },
          active = active,
          paused = paused,
          ceiling = 64.dp,
          modifier = Modifier.size(360.dp, 240.dp),
        )
      }
    }
    settle()
    val r0 = reads
    advance(40)
    assertEquals("spento con ceiling: zero letture", r0, reads)
    assertFalse("spento con ceiling: zero fotogrammi", framesWanted())

    compose.runOnIdle { active = true }
    settle()
    advance(10)
    assertTrue("acceso con ceiling: legge il livello", reads > r0 && framesWanted())

    compose.runOnIdle { paused = true }
    settle()
    val rPaused = reads
    advance(40)
    assertEquals("in pausa con ceiling: zero letture", rPaused, reads)
    assertFalse("in pausa con ceiling: zero fotogrammi", framesWanted())

    compose.runOnIdle { paused = false; active = false }
    settle()
    advance(50)
    val rOff = reads
    advance(40)
    assertEquals("dopo l'uscita con ceiling: zero letture", rOff, reads)
    assertFalse("dopo l'uscita con ceiling: zero fotogrammi", framesWanted())
  }

  @Test @Config(sdk = [32])
  fun belowAndroid13FallbackRespectsCeiling() {
    assertEquals(32, Build.VERSION.SDK_INT)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          reducedMotion = true,
          style = mobile,
          ceiling = 80.dp,
          modifier = Modifier.size(360.dp, 240.dp),
        )
      }
    }
    settle()
    val image = record(360, 240)
    assertEquals("su API 32 nessun pixel acceso sopra ceiling", 0, litIn(image, ink, 0, 80))
    assertTrue("su API 32 il fascio resta acceso sotto ceiling", litIn(image, ink, 144, 240) > 200)
  }

  @Test fun topEdgeCeilingMasksOppositeBottomEdge() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          edge = FluidDictationGlowEdge.Top,
          reducedMotion = true,
          style = mobile,
          ceiling = 80.dp,
          modifier = Modifier.size(360.dp, 240.dp),
        )
      }
    }
    settle()
    val image = record(360, 240)
    // Con edge = Top il fascio scende dall'alto, e il bordo opposto (basso: 160..240 dp) resta spento.
    assertEquals("con edge = Top nessun pixel acceso negli ultimi 80 dp", 0, litIn(image, ink, 160, 240))
    assertTrue("con edge = Top il fascio resta acceso in alto", litIn(image, ink, 0, 96) > 200)
  }

  @Test fun fractionalCeilingHalfDpAtMdpiHasNoSeam() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          reducedMotion = true,
          style = mobile,
          ceiling = 80.5.dp,
          modifier = Modifier.size(360.dp, 240.dp),
        )
      }
    }
    settle()
    val image = record(360, 240)
    // Con ceiling = 80.5 px il centro della scanline y=80 cade esattamente sul bordo (80.5): alpha 0, nessun picco!
    assertEquals("y=79 sopra ceiling deve essere 0", 0, rowMaxDelta(image, ink, 79))
    assertEquals("y=80 sul bordo frazionario 80.5 px non deve mostrare riga luminosa", 0, rowMaxDelta(image, ink, 80))
    val e80 = rowEnergy(image, ink, 80)
    val e82 = rowEnergy(image, ink, 82)
    val e100 = rowEnergy(image, ink, 100)
    val e160 = rowEnergy(image, ink, 160)
    assertTrue("sfumatura monotona senza picchi: e80=$e80 <= e82=$e82 < e100=$e100 < e160=$e160",
      e80 <= e82 + 0.05 && e82 < e100 && e100 < e160)
  }

  @Test @Config(sdk = [35], qualifiers = "w400dp-h800dp-420dpi")
  fun fractionalCeilingAt420DpiHasNoLuminousSeam() {
    // A 420 dpi (density = 2.625) 7 Dp interi su 8 producono ceilingPx frazionari:
    // 47.dp = 123.375 px, 110.dp = 288.75 px, 150.dp = 393.75 px.
    var ceiling by mutableStateOf(47.dp)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(200.dp, 240.dp).background(ink)) {
        FluidDictationGlow(
          level = { 1f },
          reducedMotion = false,
          style = mobile,
          ceiling = ceiling,
          modifier = Modifier.size(200.dp, 240.dp),
        )
      }
    }
    advance(50)
    val density = 2.625f
    val wPx = (200 * density).toInt()
    val hPx = (240 * density).toInt()

    for (dpVal in listOf(47, 110, 150)) {
      compose.runOnIdle { ceiling = dpVal.dp }
      advance(4)
      val img = record(wPx, hPx)
      val ceilingPx = dpVal * density
      val yFloor = kotlin.math.floor(ceilingPx).toInt()

      // Sopra floor(ceilingPx) nessun pixel acceso.
      assertEquals("420dpi $dpVal.dp: y=${yFloor - 1} sopra ceiling deve essere 0", 0, rowMaxDelta(img, ink, yFloor - 1))
      // Se il centro del pixel yFloor (yFloor + 0.5) resta <= ceilingPx, anche yFloor deve essere 0.
      if (yFloor + 0.5f <= ceilingPx) {
        assertEquals("420dpi $dpVal.dp: y=$yFloor (centro <= $ceilingPx) deve essere 0", 0, rowMaxDelta(img, ink, yFloor))
      }
      // Nessun picco di 1 px su yFloor rispetto alle righe subito sotto (yFloor + 1, yFloor + 2).
      val eFloor = rowEnergy(img, ink, yFloor)
      val eNext1 = rowEnergy(img, ink, yFloor + 1)
      val eNext2 = rowEnergy(img, ink, yFloor + 2)
      val maxFloor = rowMaxDelta(img, ink, yFloor)
      val maxNext2 = rowMaxDelta(img, ink, yFloor + 2)
      assertTrue(
        "420dpi $dpVal.dp ($ceilingPx px): picco anomalo su y=$yFloor ($eFloor, max=$maxFloor) vs y+1=$eNext1, y+2=$eNext2 (max=$maxNext2)",
        eFloor <= eNext1 + 0.1 && eFloor <= eNext2 + 0.1 && maxFloor <= maxNext2 + 1,
      )
      // Sotto il bordo la sfumatura cresce davvero in modo leggibile.
      val eMid = rowEnergy(img, ink, (yFloor + 40).coerceAtMost(hPx - 2))
      val eFull = rowEnergy(img, ink, (yFloor + 140).coerceAtMost(hPx - 2))
      assertTrue("420dpi $dpVal.dp: sfumatura monotona eFloor=$eFloor < eMid=$eMid < eFull=$eFull",
        eFloor < eMid && eMid < eFull)
    }
  }
}
