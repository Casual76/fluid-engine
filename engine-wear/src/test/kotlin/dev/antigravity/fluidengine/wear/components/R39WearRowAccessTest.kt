package dev.antigravity.fluidengine.wear.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39WearRowAccessTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun show(scale: Float = 1f, body: @Composable () -> Unit) {
    compose.setContent {
      FluidWearTheme {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, scale), content = body)
      }
    }
    compose.waitForIdle()
  }

  @Test fun ilComandoNonSiAnnunciaComeScelta() {
    show { FluidWearListRow("Apri", onClick = {}) }
    compose.onNodeWithText("Apri")
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
  }

  @Test fun unaRigaDiSolaLetturaNonHaRuolo() {
    show { FluidWearListRow("Versione") }
    compose.onNodeWithText("Versione")
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
  }

  @Test fun sceltaSelezionataENonSelezionata() {
    show {
      Column {
        FluidWearListRow("A", onClick = {}, selected = true, role = Role.RadioButton)
        FluidWearListRow("B", onClick = {}, selected = false, role = Role.RadioButton)
      }
    }
    val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    compose.onNodeWithText("A").assertIsSelected().assert(radio)
    compose.onNodeWithText("B").assertIsNotSelected().assert(radio)
  }

  @Test fun lInterruttoreDichiaraLoStatoUnaVoltaSola() {
    show { FluidWearToggleRow("Avvisi", true, {}, secondaryLabel = "Sul polso") }
    compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState), useUnmergedTree = true)
      .assertCountEquals(1)
    compose.onNodeWithText("Avvisi").assertIsOn()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test fun alCentoCinquantaPerCentoRestanoSoloLeParole() {
    show(1.5f) {
      Column {
        FluidWearListRow("Apri", leading = { Box(Modifier.testTag("tessera")) })
        FluidWearToggleRow("Avvisi", true, {}, icon = { Box(Modifier.testTag("icona")) })
      }
    }
    compose.onNodeWithTag("tessera", useUnmergedTree = true).assertDoesNotExist()
    compose.onNodeWithTag("icona", useUnmergedTree = true).assertDoesNotExist()
  }

  private fun checkText(text: String, minLines: Int) {
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(text, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    assertTrue("righe per $text: ${layout.lineCount}", layout.lineCount >= minLines)
    assertFalse("testo oltre il bordo", layout.hasVisualOverflow)
    assertFalse("testo troncato", (0 until layout.lineCount).any(layout::isLineEllipsized))
  }

  @Test fun nomeLungoSu192dpAlDuecentoPerCento() {
    val name = "Avvisi meteo locali"
    show(2f) {
      Box(Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 24.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
        FluidWearListRow(name, titleMaxLines = 4, leading = { Box(Modifier.testTag("icona")) })
      }
    }
    val image = FluidWearCapture.round(compose.activity.window)
    val file = File("build/reports/r39-wear/riga-192dp-200.png")
    file.parentFile.mkdirs()
    file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    checkText(name, 3)
    compose.onNodeWithTag("icona", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test fun etichetteInterruttoreConTreRighe() {
    show(1.5f) { FluidWearToggleRow("A\nB\nC", true, {}, secondaryLabel = "D\nE\nF", labelMaxLines = 3, secondaryLabelMaxLines = 3) }
    checkText("A\nB\nC", 3)
    checkText("D\nE\nF", 3)
  }

  @Test fun titoloElencoConTreRighe() {
    show(1.5f) { FluidWearList("Il\nmio\nmeteo", titleMaxLines = 3) {} }
    checkText("Il\nmio\nmeteo", 3)
  }
}
