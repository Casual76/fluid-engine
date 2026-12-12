package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowLook
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h920dp-xhdpi")
class VoiceGlowSceneTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(count: Int) {
    repeat(count) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Test fun noPollingWhenInactivePausedProcessingReducedOrRemovedAndNoContentRecompositionPerTick() {
    var active by mutableStateOf(false)
    var paused by mutableStateOf(false)
    var thinking by mutableStateOf(false)
    var reduced by mutableStateOf(false)
    var mounted by mutableStateOf(true)
    var reads = 0
    val compositions = mutableListOf<Int>()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      if (mounted) FluidMotionPolicyProvider(FluidMotionPolicy(if (reduced) 0f else 1f)) {
        FluidVoiceGlow(level = { reads++; .7f }, active = active, paused = paused, processing = thinking) {
          Box(Modifier.size(300.dp, 100.dp))
          SideEffect { compositions += reads }
        }
      }
    }
    fun change(action: () -> Unit) {
      compose.runOnIdle { action() }
      // Il clock di Compose e il layout di Android sono distinti. Con autoAdvance disattivato
      // il secondo consegna la visibilità del Canvas solo al ritorno da waitForIdle.
      repeat(3) { advance(2) }
    }
    fun frozen() {
      val before = reads
      advance(45)
      assertEquals(before, reads)
    }
    advance(20)
    assertEquals(0, reads)
    change { active = true }
    advance(10)
    assertTrue("lettore non avviato, letture=$reads", reads > 0)
    val start = reads
    val composed = compositions.size
    advance(60)
    val sampled = reads - start
    assertTrue("letture=$sampled", sampled >= 55)
    assertEquals("composizioni alle letture $compositions, inizio $start", composed, compositions.size)
    change { paused = true }
    frozen()
    change {
      paused = false
      thinking = true
    }
    frozen()
    change {
      thinking = false
      reduced = true
    }
    frozen()
    change { reduced = false }
    advance(10)
    val beforeClose = reads
    change { active = false }
    frozen()
    change { active = true }
    advance(10)
    assertTrue(reads > beforeClose)
    change { mounted = false }
    frozen()
    System.getenv("VOICE_GLOW_PROOFS")?.let {
      File(it, "compose.txt").writeText("Letture su 60 frame = $sampled\n" +
        "Composizioni figlio nei 60 frame = 0, inizio finestra alla lettura $start, composizioni totali alle letture $compositions\nLetture nei 45 frame per pausa, elaborazione, ridotto, spento e rimosso = 0\n")
    }
  }

  @Test fun leavingTheForegroundStopsTheMeterAndReturningResumesIt() {
    val owner = object : LifecycleOwner {
      override val lifecycle = LifecycleRegistry(this)
    }
    compose.mainClock.autoAdvance = false
    var reads = 0
    compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
    compose.setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        FluidVoiceGlow(level = { reads++; .35f }) { Box(Modifier.size(150.dp, 44.dp)) }
      }
    }
    advance(20)
    assertTrue(reads > 0)
    compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
    advance(4)
    val stopped = reads
    advance(45)
    assertEquals(stopped, reads)
    compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
    advance(15)
    assertTrue(reads > stopped)
    compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
  }

  @Test fun theMergedAssetsContainTheLibrariesDevNoticeOnce() {
    val license = FluidEngineLicenses.single { it.name == "Libraries.dev" }
    assertEquals("Jakub Antalik", license.author)
    assertEquals("MIT", license.licence)
    assertEquals("https://github.com/Jakubantalik/Libraries.dev", license.url)
    assertEquals(null, license.sourceUrl)
    val notice = compose.activity.assets.open("fluid-engine/licenses/libraries-dev-MIT.txt")
      .bufferedReader().use { it.readText().replace("\r\n", "\n").toByteArray() }
    // Impronta del LICENSE MIT di Libraries.dev alla revisione indicata nella scheda.
    val digest = MessageDigest.getInstance("SHA-256").digest(notice).joinToString("") { "%02x".format(it) }
    assertEquals("915a283980628a0ca9e7b423ebafc6f3a0fa1e630ff17d34e59034808d92011c", digest)
  }

  @Test fun galleryRendersAndTheSweepCanBeInterrupted() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) { NewElementsPageAt(onBack = {}, initial = "voice-glow") }
    }
    advance(60)
    for (preset in listOf("Field", "Pill", "Mobile")) compose.onNodeWithTag("voice-glow-$preset").assertExists()
    capture("voce")
    compose.onNodeWithText("Elabora").performClick()
    advance(48)
    capture("elabora")
    compose.onNodeWithText("Spento").performClick()
    advance(8)
    compose.onNodeWithText("Voce").performClick()
    advance(40)
    capture("ripresa")
  }

  @Test fun galleryRimRespondsOnEveryPixelOfTheLastDp() {
    var active by mutableStateOf(false)
    var dark by mutableStateOf(false)
    var density by mutableStateOf(1)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(density.toFloat())) {
        FluidTheme(EngineSettings()) {
          val scheme = fluidColorScheme(EngineSettings(), isDark = dark)
          Column {
            for (preset in FluidVoiceGlowPreset.entries) {
              val pill = preset == FluidVoiceGlowPreset.Pill
              val height = when (preset) {
                FluidVoiceGlowPreset.Field -> 108
                FluidVoiceGlowPreset.Pill -> 44
                FluidVoiceGlowPreset.Mobile -> 240
              }
              VoiceGlowStage(
                scheme.surfaceContainerLowest, { .9f }, Modifier.size(if (pill) 150.dp else 350.dp, height.dp),
                FluidVoiceGlowStyle(preset = preset, cornerRadius = if (pill) Dp.Unspecified else FluidRadius.Group),
                darkTheme = dark, active = active, processing = false, paused = false, reducedMotion = false,
                outline = scheme.outlineVariant,
              ) { VoiceGlowStageContent(preset, scheme, "Voce") }
            }
          }
        }
      }
    }
    for (d in 1..2) for (night in listOf(false, true)) {
      compose.runOnIdle {
        active = false
        dark = night
        density = d
      }
      repeat(3) { advance(16) }
      val off = record(350*d, 392*d)
      compose.runOnIdle { active = true }
      repeat(3) { advance(2) }
      advance(84)
      val on = record(350*d, 392*d)
      save(off, "rim-$d-$night-off")
      save(on, "rim-$d-$night-on")
      // Campo, pillola e miniatura. A 2× si controllano separatamente entrambe
      // le righe perché un bordo opaco da mezzo dp nasconde solo l'ultima.
      for ((width, bottom) in listOf(350 to 108, 150 to 152, 350 to 392)) {
        for (y in bottom*d-d until bottom*d) {
          var sum = 0
          val center = width*d/4 until 3*width*d/4
          for (x in center) {
            val a = on.getPixel(x, y)
            val b = off.getPixel(x, y)
            for (shift in 0..16 step 8) sum += abs((a shr shift and 255) - (b shr shift and 255))
          }
          val difference = sum / (3f * center.count())
          assertTrue("densità $d scuro=$night riga=$y variazione RGB=$difference", difference > 5f)
        }
      }
      on.recycle()
      off.recycle()
    }
  }

  @Test fun fullInkAndIconKeepContrastWhenTheBeamCrossesThem() {
    var active by mutableStateOf(false)
    var processing by mutableStateOf(false)
    var pause by mutableStateOf(false)
    var reduced by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        Column {
          for (dark in listOf(true, false)) for (look in FluidVoiceGlowLook.entries) {
            val scheme = fluidColorScheme(EngineSettings(), isDark = dark)
            Row {
              repeat(2) { column ->
                VoiceGlowStage(
                  scheme.surfaceContainerLowest, { .9f }, Modifier.size(150.dp, 44.dp),
                  FluidVoiceGlowStyle(FluidVoiceGlowPreset.Pill, look = look), dark, active, processing,
                  paused = pause, reducedMotion = reduced, outline = scheme.outlineVariant,
                ) {
                  if (column == 0) VoiceGlowPillLabel(if (processing) "Elabora" else "Voce", scheme.onSurface)
                }
              }
            }
          }
        }
      }
    }
    fun pair(name: String): Bitmap = record(600, 352).also { save(it, "pair-$name") }
    repeat(3) { advance(2) }
    val quiet = pair("base")
    compose.runOnIdle { processing = true }
    repeat(3) { advance(2) }
    val waiting = pair("baseProcessing")
    compose.runOnIdle {
      active = true
      processing = false
    }
    repeat(3) { advance(2) }
    advance(84)
    fun check(name: String, reference: Bitmap) {
      val image = pair(name)
      for (row in 0..3) {
        var letters = 0
        var icon = 0
        var changed = 0
        for (y in row * 88 until (row + 1) * 88) for (x in 0 until 300) {
          val background = image.getPixel(x + 300, y)
          if (background != reference.getPixel(x + 300, y)) changed++
          // La pillola spenta identifica l'inchiostro pieno. Restano fuori i pixel antialias.
          if (contrast(reference.getPixel(x, y), reference.getPixel(x + 300, y)) < 16.5f) continue
          val ratio = contrast(image.getPixel(x, y), background)
          if (x < 128) icon++ else letters++
          assertTrue("$name riga $row ($x,$y) contrasto $ratio", ratio >= if (x < 128) 3f else 4.5f)
        }
        assertTrue("$name riga $row lettere $letters icona $icon luce $changed", letters > 350 && icon > 75 && changed > 200)
      }
      image.recycle()
    }
    check("hot", quiet)
    fun frozen(name: String) {
      repeat(3) { advance(2) }
      val before = pair(name)
      advance(45)
      val after = pair("${name}45")
      assertTrue(name, before.sameAs(after))
      before.recycle()
      after.recycle()
    }
    compose.runOnIdle { pause = true }
    frozen("paused")
    compose.runOnIdle { pause = false }
    compose.runOnIdle { processing = true }
    repeat(3) { advance(2) }
    advance(42)
    check("processing", waiting)
    advance(31)
    check("center", waiting)
    advance(29)
    check("left", waiting)
    compose.runOnIdle { processing = false }
    repeat(3) { advance(2) }
    advance(5)
    check("release", quiet)
    compose.runOnIdle { processing = true }
    repeat(3) { advance(2) }
    advance(4)
    check("reversal", waiting)
    compose.runOnIdle {
      processing = false
      reduced = true
    }
    frozen("reduced")
    quiet.recycle()
    waiting.recycle()
  }

  private fun contrast(first: Int, second: Int): Float {
    val a = Color(first).luminance()
    val b = Color(second).luminance()
    return (maxOf(a, b) + .05f) / (minOf(a, b) + .05f)
  }

  private fun capture(name: String) {
    if (System.getenv("VOICE_GLOW_PROOFS") == null) return
    val bitmap = record()
    save(bitmap, "gallery-$name")
    bitmap.recycle()
  }

  private fun save(bitmap: Bitmap, name: String) {
    val root = System.getenv("VOICE_GLOW_PROOFS") ?: return
    File(root, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun record(width: Int? = null, height: Int? = null): Bitmap =
    compose.runOnUiThread {
      val view = compose.activity.window.decorView
      val node = RenderNode("Voice Glow").also { it.setPosition(0, 0, width ?: view.width, height ?: view.height) }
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
