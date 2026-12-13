package dev.antigravity.fluidengine.aiui.voice

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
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
import java.io.File
import java.time.Duration
import kotlin.math.abs

/**
 * K-12 e P-78 · Il fascio composto e il fascio nell'alone del campo. Le immagini passano dal Canvas accelerato di
 * Robolectric come nelle prove di engine-ui; da API 33 il pennello usa lo shader, sotto il ripiego a gradienti.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class K12DictationGlowUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val ink = Color(0xFF101014)

  /** Le prove dei bordi usano il campo dell'originale: la sagoma di 360 × 240 è la sua, il preset mobile è per lo schermo. */
  private val field = FluidVoiceGlowStyle(cornerRadius = 22.dp, sweep = FluidVoiceGlowSweep())

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** Il layout di Android consegna la visibilità solo al ritorno da waitForIdle: tre giri bastano. */
  private fun settle() = repeat(3) { advance(2) }

  private fun framesWanted(): Boolean = Recomposer.runningRecomposers.value.any { it.hasPendingWork }

  @Test fun levelIsReadByTheClockAndNothingRecomposes() {
    var reads = 0
    val compositions = mutableListOf<Int>()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidDictationGlow(level = { reads++; .7f }, modifier = Modifier.size(360.dp, 240.dp)) {
        Box(Modifier.size(10.dp))
        SideEffect { compositions += reads }
      }
    }
    settle()
    advance(10)
    val start = reads
    val composed = compositions.size
    assertTrue("il fascio deve chiedere fotogrammi mentre ascolta", framesWanted())
    advance(60)
    assertTrue("letture ${reads - start}", reads - start >= 55)
    assertEquals("composizioni $compositions", composed, compositions.size)
  }

  @Test fun noFrameAtRestOffPausedOrOffScreen() {
    var active by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var away by mutableStateOf(false)
    var reads = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(400.dp, 300.dp)) {
        FluidDictationGlow(
          level = { reads++; .6f }, active = active, paused = paused,
          modifier = Modifier.offset(y = if (away) 4000.dp else 0.dp).size(360.dp, 240.dp),
        )
      }
    }
    fun change(action: () -> Unit) {
      compose.runOnIdle { action() }
      settle()
    }
    fun still(label: String) {
      advance(4)
      val before = reads
      advance(45)
      assertEquals("$label: letture", before, reads)
      assertFalse("$label: fotogrammi chiesti", framesWanted())
    }
    settle()
    still("spento dall'inizio")
    change { active = true }
    advance(10)
    assertTrue(framesWanted() && reads > 0)
    change { paused = true }
    still("in pausa")
    change { paused = false }
    advance(10)
    change { away = true }
    still("fuori dalla finestra")
    change { away = false }
    advance(10)
    val back = reads
    advance(10)
    assertTrue("di nuovo in vista", reads > back)
    change { active = false }
    advance(40)
    still("spento dopo l'uscita")
  }

  @Test fun reducedMotionHoldsALegiblePoseWithoutAClock() {
    var processing by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(level = { .8f }, processing = processing, reducedMotion = true, style = field, modifier = Modifier.size(360.dp, 240.dp))
      }
    }
    settle()
    assertFalse(framesWanted())
    val first = record(360, 240)
    val light = Light.of(first, ink)
    assertTrue("luce ${light.lit}", light.lit > 2000)
    assertTrue("sale dal basso: ${light.y}", light.y > .6f)
    advance(30)
    val later = record(360, 240)
    assertTrue(first.sameAs(later))
    compose.runOnIdle { processing = true }
    settle()
    assertFalse(framesWanted())
    val waiting = Light.of(record(360, 240), ink)
    assertEquals("il fascio raccolto resta al centro", .5f, waiting.x, .05f)
    save(first, "ridotto")
  }

  @Test fun everyEdgeLightsItsOwnSide() {
    var edge by mutableStateOf(FluidDictationGlowEdge.Bottom)
    var rtl by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Box(Modifier.size(360.dp, 240.dp).background(ink)) {
          FluidDictationGlow(level = { .8f }, edge = edge, reducedMotion = true, style = field, modifier = Modifier.size(360.dp, 240.dp))
        }
      }
    }
    fun lightAt(e: FluidDictationGlowEdge, right: Boolean = false): Light {
      compose.runOnIdle {
        edge = e
        rtl = right
      }
      settle()
      val image = record(360, 240)
      save(image, "bordo-$e-${if (right) "rtl" else "ltr"}")
      return Light.of(image, ink)
    }
    val bottom = lightAt(FluidDictationGlowEdge.Bottom)
    assertTrue("$bottom", bottom.y > .6f && abs(bottom.x - .5f) < .1f)
    assertTrue("il fascio arriva all'ultima riga: ${bottom.lastRow}", bottom.lastRow > 100)
    val top = lightAt(FluidDictationGlowEdge.Top)
    assertTrue("$top", top.y < .4f && abs(top.x - .5f) < .1f)
    val start = lightAt(FluidDictationGlowEdge.Start)
    assertTrue("$start", start.x < .4f && abs(start.y - .5f) < .1f)
    val end = lightAt(FluidDictationGlowEdge.End)
    assertTrue("$end", end.x > .6f)
    val startRtl = lightAt(FluidDictationGlowEdge.Start, right = true)
    assertTrue("$startRtl", startRtl.x > .6f)
  }

  @Test fun overSitsOnTheContentAndUnderStaysBehindIt() {
    var layer by mutableStateOf(FluidDictationGlowLayer.Over)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidDictationGlow(level = { .8f }, layer = layer, reducedMotion = true, style = field, modifier = Modifier.size(360.dp, 240.dp)) {
        Box(Modifier.size(360.dp, 240.dp).background(ink))
      }
    }
    settle()
    assertTrue(Light.of(record(360, 240), ink).lit > 2000)
    compose.runOnIdle { layer = FluidDictationGlowLayer.Under }
    settle()
    assertEquals(0, Light.of(record(360, 240), ink).lit)
  }

  @Test fun decorativeWithoutSemanticNodes() {
    var glow by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      if (glow) FluidDictationGlow(level = { .5f }, modifier = Modifier.size(200.dp, 100.dp))
      else Box(Modifier.size(200.dp, 100.dp))
    }
    settle()
    fun tree() = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes()
    val plain = tree().map { it.config.toString() }
    compose.runOnIdle { glow = true }
    settle()
    assertTrue("il fascio ascolta", framesWanted())
    val nodes = tree()
    for (node in nodes) {
      println("nodo ${node.id}: ${node.config} · " + node.layoutInfo.getModifierInfo().joinToString { it.modifier.toString() })
    }
    println("Box vuoto: $plain")
    // Nulla che TalkBack legga o su cui agisca: nessuna proprietà e nessuna azione, in nessun nodo.
    assertTrue("nodi con proprietà: ${nodes.map { it.config }}", nodes.all { it.config.none() })
    for (node in nodes) for (key in listOf(SemanticsProperties.ContentDescription, SemanticsProperties.Text, SemanticsProperties.Role)) {
      assertFalse("$key in ${node.config}", node.config.contains(key))
    }
    assertTrue(nodes.none { it.config.contains(SemanticsActions.OnClick) })
  }

  @Test @Config(sdk = [32])
  fun belowAndroid13TheFallbackPaintsTheSameBeam() {
    assertEquals(32, Build.VERSION.SDK_INT)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(360.dp, 240.dp).background(ink)) {
        FluidDictationGlow(level = { .8f }, reducedMotion = true, style = field, modifier = Modifier.size(360.dp, 240.dp))
      }
    }
    settle()
    val image = record(360, 240)
    save(image, "api32")
    val light = Light.of(image, ink)
    assertTrue("$light", light.lit > 2000 && light.y > .6f && abs(light.x - .5f) < .1f)
    assertTrue("colori ${light.coloured}", light.coloured > 500)
  }

  @Test fun fieldHaloPaintsTheBeamInTheGlassAndKeepsTheOldHalo() {
    var active by mutableStateOf(false)
    val calls = mutableListOf<String>()
    val old = object : FluidComposerHalo {
      override fun DrawScope.drawBehindGlass(glass: RoundRect) { calls += "dietro" }
      override fun DrawScope.drawOverGlass(glass: RoundRect) { calls += "sopra" }
      override fun fieldActiveChanged(active: Boolean) { calls += "aperto=$active" }
    }
    lateinit var halo: FluidDictationGlowHalo
    compose.mainClock.autoAdvance = false
    compose.setContent {
      halo = rememberFluidDictationGlowHalo(level = { .9f }, active = active, reducedMotion = true, under = old)
      Box(
        Modifier.size(360.dp, 160.dp).background(ink).drawBehind {
          val glass = RoundRect(20f, 60f, 340f, 112f, CornerRadius(26f))
          with(halo) {
            drawBehindGlass(glass)
            drawOverGlass(glass)
          }
        },
      )
    }
    settle()
    assertEquals(0, Light.of(record(360, 160), ink).lit)
    assertFalse(framesWanted())
    halo.fieldActiveChanged(true)
    assertEquals(listOf("dietro", "sopra", "aperto=true"), calls.distinct())
    compose.runOnIdle { active = true }
    settle()
    val image = record(360, 160)
    save(image, "campo")
    val light = Light.of(image, ink)
    assertTrue("$light", light.lit > 300)
    // Dentro la sagoma, e più in basso che in alto.
    assertTrue("$light", light.top >= 58 && light.bottom <= 114 && light.y > (86f / 160f))
  }

  @Test fun noInsetIsReadSoTheBeamCanSitBehindTheKeyboard() {
    // P-80: il fascio a tutta altezza dietro una tastiera trasparente. Nessuna lettura di inset nei sorgenti del fascio.
    val root = listOf(File(".."), File(".")).first { File(it, "settings.gradle").isFile }
    val sources = listOf(
      "engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/voice/FluidDictationGlow.kt",
      "engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidVoiceGlow.kt",
      "engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidVoiceGlowCanvas.kt",
      "engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/FluidVoiceGlowFrame.kt",
    ).map { File(root, it) }
    for (file in sources) {
      val text = file.readText()
      for (word in listOf("WindowInsets", "imePadding", "imeNestedScroll", "WindowInsetsCompat")) {
        assertFalse("$file legge $word", text.contains(word))
      }
    }
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Box(Modifier.size(400.dp, 600.dp).background(ink)) {
        FluidDictationGlow(
          level = { .8f }, reducedMotion = true, modifier = Modifier.size(400.dp, 600.dp),
          style = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile),
        )
      }
    }
    settle()
    val light = Light.of(record(400, 600), ink)
    assertTrue("$light", light.lastRow > 150 && light.y > .75f)
  }

  /** La luce rispetto al fondo: quanti pixel, il baricentro (0–1), i bordi e quanti pixel accesi nell'ultima riga. */
  private data class Light(
    val lit: Int, val coloured: Int, val x: Float, val y: Float, val top: Int, val bottom: Int, val lastRow: Int,
  ) {
    companion object {
      fun of(image: Bitmap, background: Color): Light {
        val r0 = (background.red * 255).toInt()
        val g0 = (background.green * 255).toInt()
        val b0 = (background.blue * 255).toInt()
        var lit = 0
        var coloured = 0
        var sx = 0.0
        var sy = 0.0
        var weight = 0.0
        var top = Int.MAX_VALUE
        var bottom = -1
        var last = 0
        for (y in 0 until image.height) for (x in 0 until image.width) {
          val p = image.getPixel(x, y)
          val r = p shr 16 and 255
          val g = p shr 8 and 255
          val b = p and 255
          val d = abs(r - r0) + abs(g - g0) + abs(b - b0)
          if (d < 24) continue
          lit++
          if (abs(r - b) > 12 || abs(g - b) > 12) coloured++
          sx += x * d.toDouble()
          sy += y * d.toDouble()
          weight += d
          top = minOf(top, y)
          bottom = maxOf(bottom, y)
          if (y == image.height - 1) last++
        }
        return if (weight == 0.0) Light(0, 0, 0f, 0f, 0, 0, 0) else Light(
          lit, coloured, (sx / weight / image.width).toFloat(), (sy / weight / image.height).toFloat(), top, bottom + 1, last,
        )
      }
    }
  }

  private fun save(bitmap: Bitmap, name: String) {
    val root = System.getenv("VOICE_GLOW_PROOFS") ?: return
    File(root, "k12-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  /** La finestra disegnata su un RenderNode, come un fotogramma vero (Canvas accelerato). */
  private fun record(width: Int, height: Int): Bitmap = compose.runOnUiThread {
    val view = compose.activity.window.decorView
    val node = RenderNode("K-12").also { it.setPosition(0, 0, width, height) }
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
}
