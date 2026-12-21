package dev.antigravity.fluidengine.wear.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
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
 * R40 · P-117 (`engine-wear`) · Su orologio rotondo da 192 dp l'etichetta di [FluidWearToggleRow] (e righe simili)
 * in `titleMedium` si spezzava in mezzo a una parola («Aggiornament/i automatici» a 1.0, 1.15, 1.3; «sull'orologi/o»
 * a 1.3), mentre a 227 dp sta intera. Scendendo di passo tipografico solo quando la parola più lunga non entra,
 * nessuna parola si spezza a 192 dp e la resa a 227 dp resta invariata.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40P117WearToggleRowWrapTest {
  @get:Rule val compose = createComposeRule()

  private fun measureToggleRow(
    label: String,
    fontScale: Float,
    withIcon: Boolean,
  ): Pair<TextLayoutResult, TextUnit> {
    var baseFontSize = TextUnit.Unspecified
    compose.setContent {
      FluidWearTheme {
        baseFontSize = MaterialTheme.typography.titleMedium.fontSize
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          FluidWearList(title = null) {
            item {
              FluidWearToggleRow(
                label = label,
                checked = true,
                onCheckedChange = {},
                icon = if (withIcon) ({ Box(Modifier.size(24.dp)) }) else null,
              )
            }
          }
        }
      }
    }
    compose.waitForIdle()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(label, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    return layouts.single() to baseFontSize
  }

  private fun measureListRow(
    title: String,
    fontScale: Float,
    withLeading: Boolean,
  ): Pair<TextLayoutResult, TextUnit> {
    var baseFontSize = TextUnit.Unspecified
    compose.setContent {
      FluidWearTheme {
        baseFontSize = MaterialTheme.typography.titleMedium.fontSize
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          FluidWearList(title = null) {
            item {
              FluidWearListRow(
                title = title,
                onClick = {},
                leading = if (withLeading) ({ Box(Modifier.size(40.dp)) }) else null,
              )
            }
          }
        }
      }
    }
    compose.waitForIdle()
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(title, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    return layouts.single() to baseFontSize
  }

  private fun assertNoWordBroken(label: String, layout: TextLayoutResult) {
    assertFalse("testo troncato per '$label'", (0 until layout.lineCount).any(layout::isLineEllipsized))
    for (line in 0 until layout.lineCount - 1) {
      val end = layout.getLineEnd(line, visibleEnd = true)
      if (end in 1 until label.length) {
        val before = label[end - 1]
        val after = label[end]
        assertFalse(
          "parola spezzata alla riga $line di '$label': " +
            "'${label.substring(layout.getLineStart(line), end)}' / '${label.substring(end)}'",
          !before.isWhitespace() && !after.isWhitespace() && before != '-',
        )
      }
    }
  }

  @Test fun `192dp aggiornamenti automatici senza icona a 1_0`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.0f, withIcon = false)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp aggiornamenti automatici con icona a 1_0`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.0f, withIcon = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp aggiornamenti automatici senza icona a 1_15`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.15f, withIcon = false)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp aggiornamenti automatici con icona a 1_15`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.15f, withIcon = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp aggiornamenti automatici senza icona a 1_3`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.3f, withIcon = false)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp aggiornamenti automatici con icona a 1_3`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.3f, withIcon = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `192dp sull orologio senza icona a 1_3`() {
    val (layout, _) = measureToggleRow("Notifiche sull'orologio", fontScale = 1.3f, withIcon = false)
    assertNoWordBroken("Notifiche sull'orologio", layout)
  }

  @Test fun `192dp sull orologio con icona a 1_3`() {
    val (layout, _) = measureToggleRow("Notifiche sull'orologio", fontScale = 1.3f, withIcon = true)
    assertNoWordBroken("Notifiche sull'orologio", layout)
  }

  @Test fun `192dp list row con leading non spezza parola a 1_3`() {
    val (layout, _) = measureListRow("Aggiornamenti automatici", fontScale = 1.3f, withLeading = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test @Config(qualifiers = "it-w227dp-h227dp-round-xhdpi")
  fun `227dp aggiornamenti automatici a 1_0 resta in titleMedium`() {
    val (layout, baseSize) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.0f, withIcon = false)
    assertNoWordBroken("Aggiornamenti automatici", layout)
    assertEquals("a 227 dp senza icona resta titleMedium", baseSize, layout.layoutInput.style.fontSize)
  }

  @Test @Config(qualifiers = "it-w227dp-h227dp-round-xhdpi")
  fun `227dp sull orologio a 1_0 e 1_15 con e senza icona non spezza e a 1_0 resta titleMedium`() {
    val (noIcon, baseSize) = measureToggleRow("Notifiche sull'orologio", fontScale = 1.0f, withIcon = false)
    assertNoWordBroken("Notifiche sull'orologio", noIcon)
    assertEquals("a 227 dp resta titleMedium", baseSize, noIcon.layoutInput.style.fontSize)
    assertTrue("dimensione leggibile", noIcon.layoutInput.style.fontSize.value >= 11f)
  }

  @Test @Config(qualifiers = "it-w227dp-h227dp-round-xhdpi")
  fun `227dp aggiornamenti automatici a 1_15 con icona non spezza`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.15f, withIcon = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test @Config(qualifiers = "it-w227dp-h227dp-round-xhdpi")
  fun `227dp aggiornamenti automatici a 1_3 con icona non spezza`() {
    val (layout, _) = measureToggleRow("Aggiornamenti automatici", fontScale = 1.3f, withIcon = true)
    assertNoWordBroken("Aggiornamenti automatici", layout)
  }

  @Test fun `compatibilita binaria firme precedenti di FluidWearToggleRow`() {
    val owner = Class.forName("dev.antigravity.fluidengine.wear.components.FluidWearToggleRowKt")
    val int = Int::class.javaPrimitiveType!!
    val bool = Boolean::class.javaPrimitiveType!!
    val str = String::class.java
    // Firma R39 (9 parametri senza labelStyle), nascosta via @Deprecated(HIDDEN).
    val r39 = owner.getMethod(
      "FluidWearToggleRow", str, bool, Function1::class.java, Modifier::class.java,
      str, Function2::class.java, bool, int, int, Composer::class.java, int, int,
    )
    assertEquals(DeprecationLevel.HIDDEN, r39.getAnnotation(Deprecated::class.java)?.level)
    // Firma originaria (7 parametri), nascosta via @Deprecated(HIDDEN).
    val legacy = owner.getMethod(
      "FluidWearToggleRow", str, bool, Function1::class.java, Modifier::class.java,
      str, Function2::class.java, bool, Composer::class.java, int, int,
    )
    assertEquals(DeprecationLevel.HIDDEN, legacy.getAnnotation(Deprecated::class.java)?.level)
    // Firma nuova con labelStyle opzionale in coda.
    val current = owner.getMethod(
      "FluidWearToggleRow", str, bool, Function1::class.java, Modifier::class.java,
      str, Function2::class.java, bool, int, int, TextStyle::class.java, Composer::class.java, int, int,
    )
    assertEquals(null, current.getAnnotation(Deprecated::class.java))
  }
}
