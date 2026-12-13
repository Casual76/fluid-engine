package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · MG-18 (D6) · Semantica dei comandi di [FluidImageEditor]:
 *
 * - I comandi di azione (`Annulla`, `Ripristina`, `Ruota`, `Specchia`, `Annota`, `Reimposta`) espongono `Role.Button`,
 *   etichetta, azione e stato `enabled`/`disabled`, **senza** proprietà `Selected` né `ToggleableState`, anche quando
 *   disabilitati.
 * - Le scelte reali (modalità attiva, verticale/orizzontale, proporzioni) conservano entrambi i valori `true` e `false`
 *   di `Selected`.
 * - Il tasto del pannello proporzioni (`FluidImageEditorTags.Aspect`) è valutato separatamente come stato attivo/chiuso
 *   del pannello (`Selected = false` da chiuso, `Selected = true` da aperto, senza `ToggleableState`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h860dp-xhdpi")
class R38MG18EditorSemanticsTest {
  @get:Rule val compose = createComposeRule()

  private val strings = FluidImageEditorStrings()

  private fun source() = FluidEditorSource.bitmap(Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888))

  private fun node(tag: String): SemanticsNode =
    compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()

  private fun assertActionCommandSemantics(
    tag: String,
    expectedLabel: String,
    expectedEnabled: Boolean,
  ) {
    val cfg = node(tag).config
    assertEquals("[$tag] ruolo Button", Role.Button, cfg.getOrNull(SemanticsProperties.Role))
    assertEquals("[$tag] etichetta", listOf(expectedLabel), cfg.getOrNull(SemanticsProperties.ContentDescription))
    assertNotNull("[$tag] azione OnClick", cfg.getOrNull(SemanticsActions.OnClick))
    val isDisabled = cfg.getOrNull(SemanticsProperties.Disabled) != null
    assertEquals("[$tag] stato disabled", !expectedEnabled, isDisabled)
    assertFalse(
      "[$tag] comando d'azione non deve esporre Selected (valore=${cfg.getOrNull(SemanticsProperties.Selected)})",
      cfg.contains(SemanticsProperties.Selected),
    )
    assertFalse(
      "[$tag] comando d'azione non deve esporre ToggleableState",
      cfg.contains(SemanticsProperties.ToggleableState),
    )
  }

  @Test
  fun comandiAzioneInRegolaNonEspongonoSelectedNeToggleableState() {
    lateinit var state: FluidImageEditorState
    var markupClicks = 0
    val src = source()
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 120)
        FluidImageEditor(
          state = state,
          onCancel = {},
          onDone = {},
          strings = strings,
          onMarkup = { markupClicks++ },
        )
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.waitForIdle()

    // Stato iniziale: Annulla e Ripristina sono disabilitati, Annota è abilitato.
    assertActionCommandSemantics(FluidImageEditorTags.Undo, strings.undo, expectedEnabled = false)
    assertActionCommandSemantics(FluidImageEditorTags.Redo, strings.redo, expectedEnabled = false)
    assertActionCommandSemantics("fluid-editor:annota", strings.markup, expectedEnabled = true)

    // Verifica click su Annota.
    compose.onNodeWithTag("fluid-editor:annota", useUnmergedTree = true).performClick()
    compose.runOnIdle { assertEquals(1, markupClicks) }

    // Dopo una modifica: Annulla abilitato, Ripristina ancora disabilitato.
    compose.runOnIdle {
      state.setAdjustment(FluidAdjustment.Exposure, 25f)
      state.commit()
    }
    compose.waitForIdle()
    assertActionCommandSemantics(FluidImageEditorTags.Undo, strings.undo, expectedEnabled = true)
    assertActionCommandSemantics(FluidImageEditorTags.Redo, strings.redo, expectedEnabled = false)

    // Annulla -> Ripristina diventa abilitato.
    compose.onNodeWithTag(FluidImageEditorTags.Undo, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(0f, state.edit.adjustments[FluidAdjustment.Exposure])
    assertActionCommandSemantics(FluidImageEditorTags.Undo, strings.undo, expectedEnabled = false)
    assertActionCommandSemantics(FluidImageEditorTags.Redo, strings.redo, expectedEnabled = true)

    // Ripristina -> valore ripristinato.
    compose.onNodeWithTag(FluidImageEditorTags.Redo, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(25f, state.edit.adjustments[FluidAdjustment.Exposure])
  }

  @Test
  fun comandiAzioneInRitagliaNonEspongonoSelectedNeToggleableState() {
    lateinit var state: FluidImageEditorState
    val src = source()
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 120)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings, onMarkup = {})
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.onNodeWithTag(FluidImageEditorTags.ModeCrop, useUnmergedTree = true).performClick()
    compose.waitForIdle()

    assertActionCommandSemantics(FluidImageEditorTags.Flip, strings.flip, expectedEnabled = true)
    assertActionCommandSemantics(FluidImageEditorTags.Rotate, strings.rotate, expectedEnabled = true)
    assertActionCommandSemantics("fluid-editor:annota", strings.markup, expectedEnabled = true)

    // Reimposta (disabilitato finché identità, poi abilitato dopo rotazione): mai Selected/ToggleableState.
    val resetDisabled = node(FluidImageEditorTags.Reset).config
    assertEquals(Role.Button, resetDisabled.getOrNull(SemanticsProperties.Role))
    assertNotNull(resetDisabled.getOrNull(SemanticsProperties.Disabled))
    assertFalse(resetDisabled.contains(SemanticsProperties.Selected))
    assertFalse(resetDisabled.contains(SemanticsProperties.ToggleableState))

    compose.onNodeWithTag(FluidImageEditorTags.Rotate, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    val resetEnabled = node(FluidImageEditorTags.Reset).config
    assertNull(resetEnabled.getOrNull(SemanticsProperties.Disabled))
    assertFalse(resetEnabled.contains(SemanticsProperties.Selected))
    assertFalse(resetEnabled.contains(SemanticsProperties.ToggleableState))
  }

  @Test
  fun scelteRealiEPannelloProporzioniConservanoEntrambiIValoriDiSelected() {
    lateinit var state: FluidImageEditorState
    val src = source()
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 120)
        FluidImageEditor(
          state = state,
          onCancel = {},
          onDone = {},
          strings = strings,
          aspects = listOf(FluidCropAspect.Freeform, FluidCropAspect.Square, FluidCropAspect.W16x9),
        )
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.waitForIdle()

    // Modalità in basso: Regola selezionata (true), Ritaglia non selezionata (false).
    assertEquals(true, node(FluidImageEditorTags.ModeAdjust).config.getOrNull(SemanticsProperties.Selected))
    assertEquals(false, node(FluidImageEditorTags.ModeCrop).config.getOrNull(SemanticsProperties.Selected))

    // Passaggio a Ritaglia: i due valori di Selected si invertono.
    compose.onNodeWithTag(FluidImageEditorTags.ModeCrop, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(false, node(FluidImageEditorTags.ModeAdjust).config.getOrNull(SemanticsProperties.Selected))
    assertEquals(true, node(FluidImageEditorTags.ModeCrop).config.getOrNull(SemanticsProperties.Selected))

    // Pannello proporzioni: stato chiuso -> Selected = false, stato aperto -> Selected = true (senza ToggleableState).
    val aspectClosed = node(FluidImageEditorTags.Aspect).config
    assertEquals(Role.Button, aspectClosed.getOrNull(SemanticsProperties.Role))
    assertEquals(false, aspectClosed.getOrNull(SemanticsProperties.Selected))
    assertFalse(aspectClosed.contains(SemanticsProperties.ToggleableState))

    compose.onNodeWithTag(FluidImageEditorTags.Aspect, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    val aspectOpen = node(FluidImageEditorTags.Aspect).config
    assertEquals(true, aspectOpen.getOrNull(SemanticsProperties.Selected))
    assertFalse(aspectOpen.contains(SemanticsProperties.ToggleableState))

    // Scelta di un rapporto non quadrato (16:9): verticale/orizzontale conservano true e false e si scambiano al clic.
    compose.runOnIdle { state.setAspect(FluidCropAspect.W16x9) }
    compose.waitForIdle()
    val portraitBefore = node(FluidImageEditorTags.aspect("verticale")).config
    val landscapeBefore = node(FluidImageEditorTags.aspect("orizzontale")).config
    assertEquals(false, portraitBefore.getOrNull(SemanticsProperties.Selected))
    assertEquals(true, landscapeBefore.getOrNull(SemanticsProperties.Selected))
    assertEquals(true, node(FluidImageEditorTags.aspect(FluidCropAspect.W16x9.id)).config.getOrNull(SemanticsProperties.Selected))
    assertEquals(false, node(FluidImageEditorTags.aspect(FluidCropAspect.Square.id)).config.getOrNull(SemanticsProperties.Selected))

    compose.onNodeWithTag(FluidImageEditorTags.aspect("verticale"), useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertEquals(true, node(FluidImageEditorTags.aspect("verticale")).config.getOrNull(SemanticsProperties.Selected))
    assertEquals(false, node(FluidImageEditorTags.aspect("orizzontale")).config.getOrNull(SemanticsProperties.Selected))
  }

  @Test
  fun comandiDisabilitatiDuranteCaricamentoNonEspongonoSelectedNeToggleableState() {
    val missingFile = java.io.File(
      androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
      "mg18-missing-${System.nanoTime()}.png",
    )
    missingFile.delete()
    val src = FluidEditorSource.uri(android.net.Uri.fromFile(missingFile))
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(src, previewMaxSide = 120)
        FluidImageEditor(state = state, onCancel = {}, onDone = {}, strings = strings, onMarkup = {})
      }
    }
    compose.waitUntil(5_000) { state.loadError != null }
    compose.waitForIdle()

    // In Regola: Annulla, Ripristina e Annota disabilitati senza Selected/ToggleableState.
    assertActionCommandSemantics(FluidImageEditorTags.Undo, strings.undo, expectedEnabled = false)
    assertActionCommandSemantics(FluidImageEditorTags.Redo, strings.redo, expectedEnabled = false)
    assertActionCommandSemantics("fluid-editor:annota", strings.markup, expectedEnabled = false)

    // In Ritaglia: Specchia, Ruota e Annota disabilitati senza Selected/ToggleableState.
    compose.onNodeWithTag(FluidImageEditorTags.ModeCrop, useUnmergedTree = true).performClick()
    compose.waitForIdle()
    assertActionCommandSemantics(FluidImageEditorTags.Flip, strings.flip, expectedEnabled = false)
    assertActionCommandSemantics(FluidImageEditorTags.Rotate, strings.rotate, expectedEnabled = false)
    assertActionCommandSemantics("fluid-editor:annota", strings.markup, expectedEnabled = false)
  }
}
