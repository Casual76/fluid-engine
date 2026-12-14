package dev.antigravity.fluidengine.sample.action

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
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

/**
 * Prove UI Compose/Robolectric su telefono 360 dp per R38 · Pacchetto 18 · FY-61 ([FluidDropletActionButton]):
 *  - a `fontScale = 2.0f` su 360 dp l'etichetta lunga «Inizia il collegamento» va a capo in modo pulito
 *    senza puntini né troncamento (`hasVisualOverflow == false`) e la capsula cresce in altezza (`>= 48 dp`);
 *  - in RTL con `fontScale = 2.0f` su 360 dp mantiene l'a capo pulito entro i limiti dello schermo;
 *  - a `fontScale = 1.0f` su etichetta breve resta su una sola riga con altezza invariata a 48 dp (`Regular`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h740dp-xhdpi")
class R38FY61DropletWrapTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(ms: Long = 160L) {
    var left = ms
    while (left > 0) {
      val step = minOf(left, 16L)
      compose.mainClock.advanceTimeBy(step)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
      Snapshot.sendApplyNotifications()
      left -= step
    }
  }

  private fun textLayoutFor(expectedText: String): TextLayoutResult {
    val node = compose.onNode(
      SemanticsMatcher("text=$expectedText") { semanticsNode ->
        semanticsNode.config.getOrNull(SemanticsProperties.Text)
          ?.any { it.text == expectedText } == true
      },
      useUnmergedTree = true,
    ).fetchSemanticsNode()
    val results = mutableListOf<TextLayoutResult>()
    val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)
    assertTrue("GetTextLayoutResult deve esistere sul testo '$expectedText'", action != null)
    action!!.action!!.invoke(results)
    assertTrue("TextLayoutResult atteso per '$expectedText'", results.isNotEmpty())
    return results.first()
  }

  private fun assertNotTruncated(context: String, layout: TextLayoutResult, expectedText: String) {
    assertFalse("$context: didOverflowHeight", layout.didOverflowHeight)
    assertFalse(
      "$context: non deve troncare con ellissi (righe=${layout.lineCount})",
      layout.isLineEllipsized(layout.lineCount - 1),
    )
    val visibleEnd = layout.getLineEnd(layout.lineCount - 1, visibleEnd = true)
    assertEquals("$context: tutti i caratteri di '$expectedText' devono essere visibili", expectedText.length, visibleEnd)
    val maxGlyphWidth = (0 until layout.lineCount).maxOf { layout.getLineRight(it) - layout.getLineLeft(it) }
    assertTrue(
      "$context: larghezza glifi ($maxGlyphWidth px) entro la larghezza allocata (${layout.size.width} px)",
      maxGlyphWidth <= layout.size.width + 1f,
    )
  }

  @Test
  fun `al 200 percento su 360 dp l'etichetta lunga va a capo senza troncare e la capsula cresce oltre 48 dp`() {
    compose.mainClock.autoAdvance = false
    var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
    val longLabel = "Inizia il collegamento"
    val longPending = "Collegamento in corso…"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.Center),
              contentAlignment = Alignment.Center,
            ) {
              FluidDropletActionButton(
                label = longLabel,
                pendingLabel = longPending,
                successLabel = "Collegato",
                errorLabel = "Riprova il collegamento",
                state = state,
                onClick = {},
                size = FluidGlassSize.Regular,
                backdrop = page,
                modifier = Modifier.testTag("droplet_fy61"),
              )
            }
          }
        }
      }
    }
    advance(200)

    val idleBounds = compose.onNodeWithTag("droplet_fy61").fetchSemanticsNode().boundsInRoot
    val idleLayout = textLayoutFor(longLabel)
    assertNotTruncated("Idle 200% su 360 dp", idleLayout, longLabel)
    assertTrue("al 200% su 360 dp '$longLabel' deve andare a capo (righe=${idleLayout.lineCount})", idleLayout.lineCount >= 2)
    val idleHeightDp = idleBounds.height / densityPx
    assertTrue("altezza capsula deve crescere oltre 48 dp (trovata $idleHeightDp dp)", idleHeightDp > 56f)
    val idleWidthDp = idleBounds.width / densityPx
    assertTrue("larghezza capsula deve restare entro lo schermo 360 dp (trovata $idleWidthDp dp)", idleWidthDp <= 329f)

    // Anche in Working fuso l'etichetta lunga non tronca e resta nello schermo.
    compose.runOnUiThread { state = FluidActionState.Working() }
    advance(550)
    val workBounds = compose.onNodeWithTag("droplet_fy61").fetchSemanticsNode().boundsInRoot
    val workLayout = textLayoutFor(longPending)
    assertNotTruncated("Working 200% su 360 dp", workLayout, longPending)
    assertTrue("in Working altezza >= 48 dp", workBounds.height / densityPx >= 48f)
    assertTrue("in Working larghezza entro i 328 dp utili", workBounds.width / densityPx <= 329f)
  }

  @Test
  fun `al 200 percento su 360 dp in RTL va a capo senza troncare e resta nei limiti`() {
    compose.mainClock.autoAdvance = false
    val longLabel = "Inizia il collegamento"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
          LocalLayoutDirection provides LayoutDirection.Rtl,
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.Center),
              contentAlignment = Alignment.Center,
            ) {
              FluidDropletActionButton(
                label = longLabel,
                state = FluidActionState.Idle,
                onClick = {},
                size = FluidGlassSize.Regular,
                backdrop = page,
                modifier = Modifier.testTag("droplet_fy61_rtl"),
              )
            }
          }
        }
      }
    }
    advance(200)

    val rtlBounds = compose.onNodeWithTag("droplet_fy61_rtl").fetchSemanticsNode().boundsInRoot
    val rtlLayout = textLayoutFor(longLabel)
    assertNotTruncated("RTL 200% su 360 dp", rtlLayout, longLabel)
    assertTrue("in RTL al 200% altezza > 48 dp", rtlBounds.height / densityPx > 56f)
    assertTrue("in RTL resta dentro la larghezza 360 dp (left=${rtlBounds.left}, right=${rtlBounds.right})", rtlBounds.left >= 0f && rtlBounds.right <= 360f * densityPx + 1f)
  }

  @Test
  fun `al 100 percento con etichetta breve su una riga mantiene geometria invariata a 48 dp`() {
    compose.mainClock.autoAdvance = false
    val shortLabel = "Pubblica"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 1.0f),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              FluidDropletActionButton(
                label = shortLabel,
                state = FluidActionState.Idle,
                onClick = {},
                size = FluidGlassSize.Regular,
                backdrop = page,
                modifier = Modifier.testTag("droplet_fy61_100"),
              )
            }
          }
        }
      }
    }
    advance(160)

    val bounds = compose.onNodeWithTag("droplet_fy61_100").fetchSemanticsNode().boundsInRoot
    val layout = textLayoutFor(shortLabel)
    assertEquals("a 100% etichetta breve resta su una riga", 1, layout.lineCount)
    assertNotTruncated("100% etichetta breve", layout, shortLabel)
    assertEquals("a 100% altezza Regular invariata a 48 dp", 48f, bounds.height / densityPx, 0.6f)
  }

  private fun collectTextNodes(root: SemanticsNode, out: MutableList<SemanticsNode>) {
    if (!root.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() &&
      root.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null
    ) {
      out += root
    }
    for (child in root.children) collectTextNodes(child, out)
  }

  private fun assertAllTextNodesInsideButton(
    tag: String,
    phaseLabel: String,
    densityPx: Float,
    maxAllowedLines: Int = 5,
  ) {
    val btnNode = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
    val btn = btnNode.boundsInRoot
    val textNodes = mutableListOf<SemanticsNode>()
    collectTextNodes(btnNode, textNodes)
    assertTrue("$phaseLabel: almeno un nodo Text atteso dentro '$tag'", textNodes.isNotEmpty())
    val tolerancePx = 1.5f
    for (node in textNodes) {
      val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
      val txt = node.boundsInRoot
      assertTrue(
        "$phaseLabel ['$text']: debordo sinistro (${(btn.left - txt.left) / densityPx} dp)",
        txt.left >= btn.left - tolerancePx,
      )
      assertTrue(
        "$phaseLabel ['$text']: debordo destro (+${(txt.right - btn.right) / densityPx} dp, btn=${btn.width / densityPx} dp, txt=${txt.width / densityPx} dp)",
        txt.right <= btn.right + tolerancePx,
      )
      assertTrue(
        "$phaseLabel ['$text']: debordo superiore (+${(btn.top - txt.top) / densityPx} dp)",
        txt.top >= btn.top - tolerancePx,
      )
      assertTrue(
        "$phaseLabel ['$text']: debordo inferiore (+${(txt.bottom - btn.bottom) / densityPx} dp)",
        txt.bottom <= btn.bottom + tolerancePx,
      )
      val results = mutableListOf<TextLayoutResult>()
      node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
      val layout = results.firstOrNull()
      assertTrue("$phaseLabel ['$text']: TextLayoutResult atteso", layout != null)
      assertFalse(
        "$phaseLabel ['$text']: didOverflowHeight non deve mai scattare (righe=${layout!!.lineCount}, h=${layout.size.height / densityPx} dp)",
        layout.didOverflowHeight,
      )
      assertTrue(
        "$phaseLabel ['$text']: nessun collasso di righe durante il crossfade (righe=${layout.lineCount} > $maxAllowedLines)",
        layout.lineCount <= maxAllowedLines,
      )
    }
  }

  @Test
  fun `transizioni stato breve lungo breve al 200 percento su 360 dp senza debordo ne collasso righe`() {
    compose.mainClock.autoAdvance = false
    var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
    var direction by mutableStateOf(LayoutDirection.Ltr)
    val shortIdle = "Avvia"
    val longWorking = "Collegamento al dispositivo remoto in corso…"
    val shortSuccess = "Fatto"
    val longFailed = "Impossibile completare il collegamento"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = 2.0f),
          LocalLayoutDirection provides direction,
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.Center),
              contentAlignment = Alignment.Center,
            ) {
              FluidDropletActionButton(
                label = shortIdle,
                pendingLabel = longWorking,
                successLabel = shortSuccess,
                errorLabel = longFailed,
                state = state,
                onClick = {},
                size = FluidGlassSize.Regular,
                backdrop = page,
                modifier = Modifier.testTag("droplet_fy61_transitions"),
              )
            }
          }
        }
      }
    }

    for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
      compose.runOnUiThread {
        direction = dir
        state = FluidActionState.Idle
      }
      advance(400)
      assertAllTextNodesInsideButton("droplet_fy61_transitions", "$dir Idle", densityPx)

      // 1. Idle breve -> Working lungo: campiona fotogrammi intermedi e posa finale.
      compose.runOnUiThread { state = FluidActionState.Working() }
      for (step in listOf(16L, 16L, 32L, 56L, 130L, 250L)) {
        advance(step)
        assertAllTextNodesInsideButton("droplet_fy61_transitions", "$dir Idle->Working (+$step ms)", densityPx)
      }
      assertNotTruncated("$dir Working assestato", textLayoutFor(longWorking), longWorking)

      // 2. Working lungo -> Succeeded breve: il testo uscente NON deve collassare da 3 a 12 righe.
      compose.runOnUiThread { state = FluidActionState.Succeeded }
      for (step in listOf(16L, 32L, 72L, 130L, 250L)) {
        advance(step)
        assertAllTextNodesInsideButton("droplet_fy61_transitions", "$dir Working->Succeeded (+$step ms)", densityPx)
      }
      assertNotTruncated("$dir Succeeded assestato", textLayoutFor(shortSuccess), shortSuccess)

      // 3. Succeeded breve -> Failed lungo: nessun debordo orizzontale né taglio verticale.
      compose.runOnUiThread { state = FluidActionState.Failed }
      for (step in listOf(16L, 16L, 32L, 56L, 130L, 250L)) {
        advance(step)
        assertAllTextNodesInsideButton("droplet_fy61_transitions", "$dir Succeeded->Failed (+$step ms)", densityPx)
      }
      assertNotTruncated("$dir Failed assestato", textLayoutFor(longFailed), longFailed)
    }
  }

  @Test
  fun `cambio dinamico fontScale da 100 a 200 percento a componente montato ricalcola altezza senza tagli`() {
    compose.mainClock.autoAdvance = false
    var fontScale by mutableFloatStateOf(1.0f)
    val label = "Inizia il collegamento"
    var densityPx = 2f

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val baseDensity = LocalDensity.current
        densityPx = baseDensity.density
        CompositionLocalProvider(
          LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.Center),
              contentAlignment = Alignment.Center,
            ) {
              FluidDropletActionButton(
                label = label,
                state = FluidActionState.Idle,
                onClick = {},
                size = FluidGlassSize.Regular,
                backdrop = page,
                modifier = Modifier.testTag("droplet_fy61_dyn_scale"),
              )
            }
          }
        }
      }
    }
    advance(160)

    val bounds100 = compose.onNodeWithTag("droplet_fy61_dyn_scale").fetchSemanticsNode().boundsInRoot
    val layout100 = textLayoutFor(label)
    assertEquals("a 100% su una riga", 1, layout100.lineCount)
    assertEquals("a 100% altezza Regular 48 dp", 48f, bounds100.height / densityPx, 0.6f)
    assertNotTruncated("dinamico 100%", layout100, label)

    // Cambio dinamico fontScale 1.0f -> 2.0f a componente già montato.
    compose.runOnUiThread { fontScale = 2.0f }
    advance(160)

    val bounds200 = compose.onNodeWithTag("droplet_fy61_dyn_scale").fetchSemanticsNode().boundsInRoot
    val layout200 = textLayoutFor(label)
    val height200Dp = bounds200.height / densityPx
    assertTrue("dopo cambio dinamico a 200% l'altezza deve superare 48 dp (trovata $height200Dp dp)", height200Dp > 56f)
    assertTrue("dopo cambio dinamico a 200% va a capo (righe=${layout200.lineCount})", layout200.lineCount >= 2)
    assertNotTruncated("dinamico 200%", layout200, label)
    assertAllTextNodesInsideButton("droplet_fy61_dyn_scale", "dinamico 200%", densityPx)
  }
}
