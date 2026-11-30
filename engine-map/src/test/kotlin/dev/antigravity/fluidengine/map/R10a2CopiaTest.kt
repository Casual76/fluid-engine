package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R10-A2 · «Copia coordinate» per intero quando i tasti della scheda del luogo stanno uno sotto l'altro (scelta di
 * Alessio del 29/11, «A»); in fila, dove il posto è un terzo della riga, resta «Copia». TalkBack dice sempre «Copia
 * coordinate».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R10a2CopiaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val santaCroce = FluidGeoPoint(43.76870, 11.26220)

  private fun placeCard() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides FluidSketchMapEngine()) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxWidth()) {
                FluidMapPlaceCard(FluidMapPlace("Santa Croce", santaCroce, subtitle = "Firenze · 2 foto"), onDirections = {})
              }
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    var t = 0L
    while (t < 1_000) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      t += 16
    }
    compose.waitForIdle()
  }

  /** Le scritte sul tasto «Copia»: il suo testo è fuori dalla semantica unita (TalkBack ha la sua descrizione). */
  private fun copyTexts(): List<SemanticsNode> {
    val button = compose.onNodeWithTag(FluidMapPlaceTags.Copy).fetchSemanticsNode().boundsInRoot
    return listOf("Copia", "Copia coordinate").flatMap { text ->
      compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
    }.filter { button.contains(it.boundsInRoot.center) }
  }

  private fun textOf(node: SemanticsNode): String = node.config[SemanticsProperties.Text].joinToString("") { it.text }

  private fun layoutOf(node: SemanticsNode): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  @Test
  @Config(fontScale = 2f)
  fun inColonnaIlTastoDiceCopiaCoordinate() {
    placeCard()
    val texts = copyTexts()
    assertEquals("una scritta sul tasto: ${texts.map(::textOf)}", 1, texts.size)
    assertEquals("Copia coordinate", textOf(texts.single()))
    val layout = layoutOf(texts.single())
    assertEquals("su una riga", 1, layout.lineCount)
    assertFalse("intera", layout.isLineEllipsized(0))
    // TalkBack: sempre «Copia coordinate», una volta.
    assertEquals(
      listOf("Copia coordinate"),
      compose.onNodeWithTag(FluidMapPlaceTags.Copy).fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
    )
  }

  @Test
  fun inFilaIlTastoDiceCopia() {
    placeCard()
    val texts = copyTexts()
    assertEquals("una scritta sul tasto: ${texts.map(::textOf)}", 1, texts.size)
    assertEquals("Copia", textOf(texts.single()))
    assertTrue(compose.onAllNodesWithText("Copia coordinate", useUnmergedTree = true).fetchSemanticsNodes().none {
      compose.onNodeWithTag(FluidMapPlaceTags.Copy).fetchSemanticsNode().boundsInRoot.contains(it.boundsInRoot.center)
    })
  }
}
