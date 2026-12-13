package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.chat.FluidAssistantBubble
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleCollapse
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleColors
import dev.antigravity.fluidengine.aiui.chat.FluidBubbleDefaults
import dev.antigravity.fluidengine.aiui.chat.FluidChatScroll
import dev.antigravity.fluidengine.aiui.chat.FluidLiveBubble
import dev.antigravity.fluidengine.aiui.chat.FluidQueuedBubble
import dev.antigravity.fluidengine.aiui.chat.FluidUserBubble
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.Shadows.shadowOf

/** C-6b3: la bolla grigia, la bolla compatta comandata dall'app, la codina P-83 e lo slot `below` che sfuma. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R38C6b3BubbleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** La finestra con PixelCopy: captureToImage non gira sotto Robolectric. Coordinate della finestra. */
  private fun window(): Bitmap {
    val window = compose.activity.window
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return bitmap
  }

  private operator fun Bitmap.get(x: Int, y: Int) = Color(getPixel(x, y))

  private fun frames(n: Int) = repeat(n) {
    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16))
  }

  private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance()
    val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
  }

  // --- 5 · neutralColors() --------------------------------------------------------------------------------------------

  @Test fun neutralColorsInTheThreeThemes() {
    var mode by mutableStateOf(ThemeMode.LIGHT)
    var pair = FluidBubbleColors(Color.Unspecified, Color.Unspecified)
    var page = Color.Unspecified
    var ink = Color.Unspecified
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = mode)) {
        pair = FluidBubbleDefaults.neutralColors()
        page = MaterialTheme.colorScheme.background
        ink = MaterialTheme.colorScheme.onSurface
      }
    }
    for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AMOLED)) {
      compose.runOnIdle { mode = theme }
      compose.waitForIdle()
      val expected = Color(
        red = ink.red * 0.095f + page.red * 0.905f, green = ink.green * 0.095f + page.green * 0.905f,
        blue = ink.blue * 0.095f + page.blue * 0.905f,
      )
      assertEquals(ink, pair.content)
      assertEquals(1f, pair.container.alpha, 0f)
      assertEquals(expected.red, pair.container.red, 0.004f)
      assertEquals(expected.green, pair.container.green, 0.004f)
      assertEquals(expected.blue, pair.container.blue, 0.004f)
      val text = contrast(pair.container, pair.content)
      val stand = contrast(pair.container, page)
      assertTrue("$theme: testo $text", text >= 4.5f)
      // Le misure della verifica (E-7) col tema di serie.
      val measured = mapOf(ThemeMode.LIGHT to 1.214f, ThemeMode.DARK to 1.230f, ThemeMode.AMOLED to 1.171f).getValue(theme)
      assertEquals("$theme: stacco dalla pagina", measured, stand, 0.006f)
    }
  }

  // --- 6 · La bolla compatta ------------------------------------------------------------------------------------------

  private val long = (1..20).joinToString("\n") { "Riga $it" }

  @Test fun appControlsTheCompactBubble() {
    var open by mutableStateOf(false)
    val requests = mutableListOf<Boolean>()
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidUserBubble(long, collapse = FluidBubbleCollapse(), expanded = open, onExpandedChange = { requests += it })
        }
      }
    }
    compose.onNodeWithText("Mostra tutto").performClick()
    assertEquals(listOf(true), requests)
    // Comanda l'app: finché non cambia [open] la bolla resta compatta.
    compose.onNodeWithText("Mostra tutto").assertExists()
    compose.runOnIdle { open = true }
    compose.onNodeWithText("Mostra meno").assertExists()
    compose.onNodeWithText("Mostra meno").performClick()
    assertEquals(listOf(true, false), requests)
    compose.onNodeWithText("Mostra meno").assertExists()
  }

  @Test fun bubbleStateIsObservable() {
    val requests = mutableListOf<Boolean>()
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        FluidUserBubble(long, collapse = FluidBubbleCollapse(), messageKey = "uno", onExpandedChange = { requests += it })
      }
    }
    compose.onNodeWithText("Mostra tutto").performClick()
    compose.onNodeWithText("Mostra meno").assertExists()
    assertEquals(listOf(true), requests)
  }

  @Test fun talkBackHearsTheClickLabelAndTheWholeText() {
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(0f)) {
          FluidUserBubble(long, collapse = FluidBubbleCollapse(), messageKey = "uno")
        }
      }
    }
    val compact = compose.onNodeWithText("Mostra tutto").fetchSemanticsNode().config
    assertEquals("Mostra tutto", compact[SemanticsActions.OnClick].label)
    assertEquals(listOf(long), compact[SemanticsProperties.ContentDescription])
    assertEquals("Compatta", compact[SemanticsProperties.StateDescription])
    compose.onNodeWithText("Mostra tutto").performClick()
    val full = compose.onNodeWithText("Mostra meno").fetchSemanticsNode().config
    assertEquals("Mostra meno", full[SemanticsActions.OnClick].label)
    assertNull(full.getOrNull(SemanticsProperties.ContentDescription))
    assertEquals("Espansa", full[SemanticsProperties.StateDescription])
  }

  @Test fun oldJvmSignaturesStayCallable() {
    val bubbles = Class.forName("dev.antigravity.fluidengine.aiui.chat.FluidChatBubblesKt").declaredMethods
    fun composerAt(name: String, index: Int) = bubbles.filter { it.name.substringBefore('-') == name }
      .singleOrNull { it.parameterTypes.indexOfFirst { p -> p.name == "androidx.compose.runtime.Composer" } == index }
    // La firma della R38 fino a C-6b3 resta nel bytecode, nascosta; quella nuova ha tre parametri in più.
    for ((name, old) in listOf("FluidUserBubble" to 18, "FluidQueuedBubble" to 13, "FluidLiveBubble" to 23)) {
      val hidden = composerAt(name, old) ?: error("$name: manca la firma con $old parametri")
      val current = composerAt(name, old + 3) ?: error("$name: manca la firma nuova")
      assertTrue(name, hidden.isSynthetic)
      assertFalse(name, current.isSynthetic)
      assertEquals(name, hidden.parameterTypes.take(old).toList(), current.parameterTypes.take(old).toList())
    }
    val scroll = FluidChatScroll::class.java
    scroll.getMethod("revealTurn", Any::class.java)
    scroll.getMethod("revealTurn", Any::class.java, java.lang.Long.TYPE)
    scroll.getMethod("cancelReveal")
    scroll.getMethod("getAwaitingTurn")
  }

  // --- 9 · P-83, la codina --------------------------------------------------------------------------------------------

  private val page = Color(0xFF203040)

  private var sceneDirection by mutableStateOf(LayoutDirection.Ltr)
  private var sceneGlass by mutableStateOf(false)
  private var sceneTail by mutableStateOf(false)
  private var sceneWhich by mutableStateOf(0)

  private fun tailScene() {
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        val canvas = rememberGlassBackdrop()
        val neutral = FluidBubbleDefaults.neutralColors()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(canvas).background(page))
          CompositionLocalProvider(
            LocalFluidCanvasBackdrop provides canvas, LocalLayoutDirection provides sceneDirection,
            LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          ) {
            Column(Modifier.padding(top = 40.dp, bottom = 40.dp)) {
              val shape = FluidBubbleDefaults.TailShape
              val glass = sceneGlass
              val tail = sceneTail
              when (sceneWhich) {
                0 -> FluidUserBubble("Domanda", shape = shape, colors = neutral, glass = glass, tail = tail)
                1 -> FluidQueuedBubble("Domanda", {}, shape = shape, colors = neutral, glass = glass, tail = tail)
                else -> FluidLiveBubble(
                  AssistantState.Answering("Domanda", "", ProviderId.GROQ), null, { _, _ -> },
                  shape = shape, colors = neutral, glass = glass, tail = tail,
                )
              }
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun distance(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

  @Test fun tailInBothDirectionsWithAndWithoutGlass() {
    val density = 2f
    tailScene()
    for (which in 0..2) for (direction in LayoutDirection.entries) for (glass in listOf(false, true)) {
      val sizes = mutableListOf<androidx.compose.ui.geometry.Rect>()
      val probes = mutableListOf<Color>()
      val mirrored = mutableListOf<Color>()
      var container = Color.Unspecified
      for (tail in listOf(false, true)) {
        compose.runOnIdle { sceneDirection = direction; sceneGlass = glass; sceneTail = tail; sceneWhich = which }
        compose.waitForIdle()
        val surface = compose.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().single().boundsInWindow
        sizes += surface
        val image = window()
        val ltr = direction == LayoutDirection.Ltr
        // Nella codina: 4 dp dentro dal bordo del lato di chi parla, 1,5 dp sotto la bolla.
        val inset = 4 * density
        val y = (surface.bottom + 1.5f * density).toInt()
        val x = (if (ltr) surface.right - inset else surface.left + inset).toInt()
        val other = (if (ltr) surface.left + inset else surface.right - inset).toInt()
        probes += image[x, y]
        mirrored += image[other, y]
        container = image[surface.center.x.toInt(), (surface.bottom - 4 * density).toInt()]
      }
      val label = "bolla $which, $direction, vetro $glass"
      assertEquals("$label: la codina non cambia la misura", sizes[0], sizes[1])
      assertTrue("$label: senza codina sotto la bolla c'è la pagina (${probes[0]})", distance(probes[0], page) < 0.03f)
      assertTrue("$label: la codina c'è (${probes[1]})", distance(probes[1], page) > 0.15f)
      assertTrue("$label: la codina ha il colore della bolla (${probes[1]} contro $container)", distance(probes[1], container) < 0.12f)
      assertTrue("$label: dall'altro lato niente codina", distance(mirrored[1], page) < 0.03f)
    }
  }

  @Test fun tailVisibleOnLegacyQueuedBubble() {
    val density = 2f
    var direction by mutableStateOf(LayoutDirection.Ltr)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        Box(Modifier.fillMaxSize().background(page)) {
          CompositionLocalProvider(
            LocalLayoutDirection provides direction,
            LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
          ) {
            Column(Modifier.padding(top = 40.dp, bottom = 40.dp)) {
              // Ramo legacy (nessuna personalizzazione di shape/colors/glass/markdown/collapse), ma con codina P-83.
              FluidQueuedBubble("In coda legacy", {}, tail = true)
            }
          }
        }
      }
    }
    for (dir in LayoutDirection.entries) {
      compose.runOnIdle { direction = dir }
      compose.waitForIdle()
      val surface = compose.onAllNodesWithTag(FluidBubbleDefaults.SurfaceTestTag).fetchSemanticsNodes().single().boundsInWindow
      val image = window()
      val ltr = dir == LayoutDirection.Ltr
      val inset = 4 * density
      val y = (surface.bottom + 1.5f * density).toInt()
      val x = (if (ltr) surface.right - inset else surface.left + inset).toInt()
      val other = (if (ltr) surface.left + inset else surface.right - inset).toInt()
      val probe = image[x, y]
      val mirrored = image[other, y]
      val container = image[surface.center.x.toInt(), (surface.bottom - 4 * density).toInt()]
      assertTrue("$dir: la codina legacy deve essere visibile e non ritagliata ($probe contro $page)", distance(probe, page) > 0.15f)
      assertTrue("$dir: la codina legacy ha il colore della bolla ($probe contro $container)", distance(probe, container) < 0.12f)
      assertTrue("$dir: dall'altro lato niente codina ($mirrored)", distance(mirrored, page) < 0.03f)
    }
  }

  // --- 7 · Lo slot below ----------------------------------------------------------------------------------------------

  private val marker = Color(0xFFFF0000)

  private fun belowScene(reduced: Boolean): androidx.compose.runtime.MutableState<Boolean> {
    val settled = mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT)) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f)) {
          Box(Modifier.fillMaxSize().background(Color.White)) {
            FluidAssistantBubble(
              "Risposta", settled = settled.value, animateSize = false,
              below = { Box(Modifier.size(40.dp).background(marker)) },
            )
          }
        }
      }
    }
    compose.waitForIdle()
    return settled
  }

  private fun markerPixel(): Color? {
    val image = window()
    // Sotto il testo, dove compare il riquadro dello slot.
    for (y in 0 until image.height step 2) {
      val c = image[20, y]
      if (c.red > 0.5f && c.red - c.green > 0.08f && abs(c.green - c.blue) < 0.05f) return c
    }
    return null
  }

  /** Un campione per fotogramma: il riquadro dello slot, o null se non si vede. */
  private fun watch(n: Int): List<Color?> = (1..n).map { frames(1); markerPixel() }

  private fun veiled(c: Color?) = c != null && distance(c, marker) in 0.05f..0.9f

  @Test fun belowFadesInAndOutLikeChipsAndActions() {
    val settled = belowScene(reduced = false)
    assertNull(markerPixel())
    compose.mainClock.autoAdvance = false
    settled.value = true
    val entering = watch(40)
    assertTrue("Entrando sfuma: $entering", entering.any(::veiled))
    assertTrue("Alla fine è pieno: ${entering.last()}", entering.last()?.let { distance(it, marker) < 0.02f } == true)
    // 8 dp sopra, come i chip e le azioni.
    val text = compose.onNodeWithText("Risposta", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
    val image = window()
    val top = (0 until image.height).first { distance(image[20, it], marker) < 0.02f }
    assertTrue("Spazio sopra lo slot ${top - text.bottom} px", top - text.bottom >= 8 * 2f - 1)
    settled.value = false
    val leaving = watch(40)
    assertTrue("Uscendo sfuma: $leaving", leaving.any(::veiled))
    assertNull(leaving.last())
  }

  @Test fun belowWithReducedMotionHasNoAnimation() {
    val settled = belowScene(reduced = true)
    compose.mainClock.autoAdvance = false
    settled.value = true
    val entering = watch(4)
    assertTrue("Subito pieno: $entering", entering.all { it != null && distance(it, marker) < 0.02f })
    settled.value = false
    val leaving = watch(4)
    assertTrue("Nessun fotogramma velato: $leaving", leaving.none(::veiled))
    assertNull(leaving.last())
  }
}
