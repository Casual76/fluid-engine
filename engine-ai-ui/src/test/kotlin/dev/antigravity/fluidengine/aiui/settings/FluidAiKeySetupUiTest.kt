package dev.antigravity.fluidengine.aiui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.fluidengine.ai.keys.KeyState
import dev.antigravity.fluidengine.ai.keys.VerifyResult
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.aiui.strings.FluidAiSettingsStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidLabels
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidAiKeySetupUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  @Config(qualifiers = "it-rIT-w360dp-h800dp-xxhdpi")
  fun `la nuova chiave e le azioni sono leggibili a 360 dp`() =
    checkCard(360, 1f, FluidAiSettingsStrings().copy(keyPlaceholderKeep = "Nuova chiave"))

  @Test
  @Config(qualifiers = "en-rUS-w411dp-h860dp-xxhdpi")
  fun `la nuova chiave e le azioni sono leggibili a 411 dp`() =
    checkCard(411, 1f, FluidAiSettingsStrings.english().copy(keyPlaceholderKeep = "New key"))

  @Test
  @Config(qualifiers = "it-rIT-w360dp-h800dp-xxhdpi", fontScale = 2f)
  fun `la nuova chiave e le azioni sono leggibili a 360 dp e 200 per cento`() =
    checkCard(360, 2f, FluidAiSettingsStrings().copy(keyPlaceholderKeep = "Nuova chiave"))

  @Test
  @Config(qualifiers = "en-rUS-w411dp-h860dp-xxhdpi", fontScale = 2f)
  fun `la nuova chiave e le azioni sono leggibili a 411 dp e 200 per cento`() =
    checkCard(411, 2f, FluidAiSettingsStrings.english().copy(keyPlaceholderKeep = "New key"))

  @Test
  @Config(qualifiers = "it-rIT-w360dp-h800dp-xxhdpi", fontScale = 2f)
  fun `il segnaposto di serie resta leggibile a 360 dp e 200 per cento`() =
    checkCard(360, 2f, FluidAiSettingsStrings())

  @Test
  @Config(qualifiers = "en-rUS-w411dp-h860dp-xxhdpi", fontScale = 2f)
  fun `il segnaposto inglese di serie resta leggibile a 411 dp e 200 per cento`() =
    checkCard(411, 2f, FluidAiSettingsStrings.english())

  private fun checkCard(widthDp: Int, fontScale: Float, strings: FluidAiSettingsStrings) {
    val provider = ProviderId.OPENROUTER
    val verified = mutableListOf<Pair<ProviderId, String?>>()
    val removed = mutableListOf<ProviderId>()
    val config = compose.activity.resources.configuration
    assertEquals(widthDp, config.screenWidthDp)
    assertEquals(fontScale, config.fontScale, 0f)
    compose.setContent {
      FluidTheme(settings = EngineSettings(dynamicColorEnabled = false)) {
        Column(Modifier.padding(horizontal = FluidScreenDefaults.HorizontalPadding).verticalScroll(rememberScrollState())) {
          FluidAiKeySetup(
            provider = provider,
            state = KeyState(present = true, verifiedAtMillis = null),
            saveAndVerify = { id, key ->
              verified += id to key
              VerifyResult.Invalid
            },
            onRemove = { removed += it },
            initiallyExpanded = true,
            strings = strings,
          )
        }
      }
    }

    val placeholder = compose.onNodeWithText(strings.keyPlaceholderKeep, useUnmergedTree = true)
    val labels = FluidLabels.fromResources(compose.activity.resources)
    val verify = compose.onNodeWithText(strings.keyVerify)
    val remove = compose.onNodeWithText(strings.keyRemove)
    placeholder.performScrollTo().assertIsDisplayed()
    val layouts = mutableListOf<TextLayoutResult>()
    placeholder.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    assertEquals(fontScale, layout.layoutInput.density.fontScale, 0f)
    val diagnostic = "vincoli=${layout.layoutInput.constraints}, misura=${layout.size}, " +
      "font=${layout.layoutInput.style.fontSize}, righe=${layout.lineCount}, " +
      "overflow orizzontale=${layout.didOverflowWidth}, verticale=${layout.didOverflowHeight}"
    assertFalse("Il segnaposto mostra i puntini di sospensione ($diagnostic)", layout.isLineEllipsized(0))
    assertEquals("Il segnaposto non è intero ($diagnostic)", strings.keyPlaceholderKeep.length, layout.getLineEnd(0, visibleEnd = true))
    val lastGlyph = layout.getBoundingBox(strings.keyPlaceholderKeep.lastIndex)
    assertTrue("Il segnaposto esce dal campo ($diagnostic, ultimo carattere=$lastGlyph)", lastGlyph.right <= layout.size.width)
    compose.onNodeWithContentDescription(labels.showSecret).assertIsDisplayed().assertHasClickAction().performClick()
    compose.onNodeWithContentDescription(labels.hideSecret).assertIsDisplayed()
    for (action in listOf(verify, remove)) {
      action.performScrollTo().assertIsDisplayed().assertHasClickAction()
      assertTrue(action.getUnclippedBoundsInRoot().top >= placeholder.getUnclippedBoundsInRoot().bottom)
    }
    verify.performScrollTo().performClick()
    remove.performScrollTo().performClick()
    compose.runOnIdle {
      assertEquals(listOf(provider to null), verified)
      assertEquals(listOf(provider), removed)
    }
  }
}
