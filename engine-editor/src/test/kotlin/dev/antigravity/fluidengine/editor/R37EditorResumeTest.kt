package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import androidx.compose.runtime.Composer
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-109 · Riaprire l'editor (e il ritaglio) su una ricetta: `initial = Original` per dire com'e' la foto, `resume`
 * per la ricetta della sessione di prima.
 *
 * - l'editor parte dalla ricetta e `hasChanges` e' vero (la ricetta e' diversa dalla foto com'e');
 * - «Ripristina originale» e poi «Annulla» chiude senza domanda; senza ripristinare, «Annulla» la fa;
 * - dopo una ricreazione (`StateRestorationTester`) resta la ricetta di adesso, non quella ripresa: `resume` vale solo alla
 *   prima composizione con quella sorgente;
 * - lo stesso per `rememberFluidImageCropperState`;
 * - la firma di prima (`source, initial, previewMaxSide`) resta, pubblica e non sintetica, e le chiamate di prima
 *   significano quello che significavano.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class R37EditorResumeTest {
  @get:Rule val compose = createComposeRule()

  private fun bitmap(size: Int) = FluidEditorSource.bitmap(Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888))

  private val source = FluidEditorSource.bitmap(Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888))
  private val strings = FluidImageEditorStrings()

  /** La ricetta della sessione di prima: la foto girata a sinistra e un po' piu' luminosa. */
  private val recipe = FluidImageEdit(geometry = FluidCropGeometry().rotatedLeft()).with(FluidAdjustment.Exposure, 40f)

  // --- `resume` all'apertura ---------------------------------------------------------------------------------------

  @Test fun `l'editor riaperto con resume mostra la ricetta e hasChanges e vero`() {
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertEquals("l'editor mostra la ricetta ripresa", recipe, state.edit)
      assertEquals("la foto com'e' resta il punto di partenza", FluidImageEdit.Original, state.initial)
      assertTrue("la ricetta e' diversa dalla foto com'e'", state.hasChanges)
      assertFalse("la ripresa non e' un passo da annullare", state.canUndo)
      assertEquals(FluidEditorMode.Adjust, state.mode)
    }
  }

  @Test fun `senza resume l'editor parte da initial come prima`() {
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertEquals(recipe, state.edit)
      assertEquals(recipe, state.initial)
      assertFalse("la ricetta e' quella di partenza: niente da perdere", state.hasChanges)
    }
  }

  @Test fun `resume nullo vale come niente`() {
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = recipe, resume = null, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertEquals(recipe, state.edit)
      assertFalse(state.hasChanges)
    }
  }

  @Test fun `una ricetta con numeri lunghi non e una modifica di per se`() {
    // `encode` scrive 5 decimali: la ricetta di partenza riletta dal testo non era piu' uguale a se' stessa e `hasChanges`
    // partiva vero senza che la persona avesse toccato niente.
    val long = FluidImageEdit(geometry = FluidCropGeometry(angle = 12.123456f))
    lateinit var plain: FluidImageEditorState
    lateinit var resumed: FluidImageEditorState
    val other = bitmap(32)
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        plain = rememberFluidImageEditorState(source, initial = long, previewMaxSide = 64)
        resumed = rememberFluidImageEditorState(other, initial = FluidImageEdit.Original, resume = long, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertEquals(long, plain.edit)
      assertFalse("partire da una ricetta non e' averla cambiata", plain.hasChanges)
      assertEquals("la ricetta ripresa e' proprio quella data, non una riletta dal testo", long, resumed.edit)
    }
  }

  // --- «Ripristina originale» e «Annulla» --------------------------------------------------------------------------

  @Test fun `dopo Ripristina originale Annulla chiude senza domanda`() {
    lateinit var state: FluidImageEditorState
    var cancelled = 0
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
        FluidImageEditor(state, onCancel = { cancelled++ }, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.runOnIdle {
      assertTrue(state.hasChanges)
      state.revertToOriginal()
      assertEquals(FluidImageEdit.Original, state.edit)
      assertFalse("tornata la foto com'e': niente da perdere", state.hasChanges)
      assertTrue("«Ripristina originale» e' un passo che si puo' annullare, e riporta alla ricetta ripresa", state.canUndo)
    }
    compose.onNodeWithTag(FluidImageEditorTags.Cancel).performClick()
    compose.runOnIdle { assertEquals("«Annulla» chiude subito", 1, cancelled) }
    compose.onAllNodesWithText(strings.discardTitle).assertCountEquals(0)
  }

  @Test fun `con la ricetta ripresa Annulla chiede conferma`() {
    lateinit var state: FluidImageEditorState
    var cancelled = 0
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
        FluidImageEditor(state, onCancel = { cancelled++ }, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.onNodeWithTag(FluidImageEditorTags.Cancel).performClick()
    compose.waitUntil(5_000) { compose.onAllNodes(hasText(strings.discardTitle)).fetchSemanticsNodes().isNotEmpty() }
    compose.runOnIdle { assertEquals("c'e' una modifica da perdere: prima la domanda", 0, cancelled) }
  }

  @Test fun `annullare il ripristino torna alla ricetta ripresa`() {
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      state.revertToOriginal()
      state.undo()
      assertEquals(recipe, state.edit)
      assertTrue(state.hasChanges)
    }
  }

  // --- La ricreazione ------------------------------------------------------------------------------------------------

  @Test fun `dopo una ricreazione la ricetta ripresa resta`() {
    val restoration = StateRestorationTester(compose)
    lateinit var state: FluidImageEditorState
    restoration.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle { assertEquals(recipe, state.edit) }
    val before = state
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle {
      assertTrue("uno stato nuovo, ricreato", state !== before)
      assertEquals(recipe, state.edit)
      assertEquals(FluidImageEdit.Original, state.initial)
      assertTrue(state.hasChanges)
    }
  }

  @Test fun `dopo una ricreazione vale lo stato salvato, non resume`() {
    val restoration = StateRestorationTester(compose)
    lateinit var state: FluidImageEditorState
    restoration.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    // La persona lavora ancora: gira un'altra volta e porta l'esposizione a 70.
    compose.runOnIdle {
      state.rotateLeft()
      state.setAdjustment(FluidAdjustment.Exposure, 70f)
      state.commit()
      state.mode = FluidEditorMode.Crop
    }
    val worked = compose.runOnIdle { state.edit }
    assertNotEquals("la persona ha cambiato la ricetta", recipe, worked)
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle {
      assertEquals("la ricreazione tiene il lavoro fatto, non rimette la ricetta ripresa", worked, state.edit)
      assertEquals(FluidEditorMode.Crop, state.mode)
      assertEquals(FluidImageEdit.Original, state.initial)
    }
  }

  @Test fun `dopo Ripristina originale e una ricreazione resta l'originale`() {
    val restoration = StateRestorationTester(compose)
    lateinit var state: FluidImageEditorState
    restoration.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageEditorState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle { state.revertToOriginal() }
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle {
      assertEquals("la persona ha ripristinato: resume non la riporta indietro", FluidImageEdit.Original, state.edit)
      assertFalse(state.hasChanges)
    }
  }

  // --- Il ritaglio ---------------------------------------------------------------------------------------------------

  @Test fun `il ritaglio riaperto con resume mostra la ricetta e hasChanges e vero`() {
    lateinit var state: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageCropperState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertTrue(state.cropOnly)
      assertEquals(recipe, state.edit)
      assertEquals(FluidImageEdit.Original, state.initial)
      assertTrue(state.hasChanges)
    }
  }

  @Test fun `il ritaglio dopo Ripristina originale chiude senza domanda`() {
    lateinit var state: FluidImageEditorState
    var cancelled = 0
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageCropperState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
        FluidImageEditor(state, onCancel = { cancelled++ }, onDone = {}, strings = strings)
      }
    }
    compose.waitUntil(5_000) { state.isReady }
    compose.runOnIdle { state.revertToOriginal() }
    compose.onNodeWithTag(FluidImageEditorTags.Cancel).performClick()
    compose.runOnIdle { assertEquals(1, cancelled) }
    compose.onAllNodesWithText(strings.discardTitle).assertCountEquals(0)
  }

  @Test fun `il ritaglio dopo una ricreazione tiene la ricetta e poi il lavoro fatto`() {
    val restoration = StateRestorationTester(compose)
    lateinit var state: FluidImageEditorState
    restoration.setContent {
      FluidTheme(settings = EngineSettings()) {
        state = rememberFluidImageCropperState(source, initial = FluidImageEdit.Original, resume = recipe, previewMaxSide = 64)
      }
    }
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle {
      assertEquals("la ricetta resta", recipe, state.edit)
      state.flip()
    }
    val worked = compose.runOnIdle { state.edit }
    assertNotEquals(recipe, worked)
    restoration.emulateSavedInstanceStateRestore()
    compose.runOnIdle {
      assertEquals("dopo la seconda ricreazione vale il lavoro fatto", worked, state.edit)
      assertEquals(FluidImageEdit.Original, state.initial)
      assertTrue(state.cropOnly)
    }
  }

  // --- Le firme di prima ---------------------------------------------------------------------------------------------

  /** I parametri veri di un composable: quelli prima del `Composer` che aggiunge il compilatore di Compose. */
  private fun realParams(method: Method): List<Class<*>> {
    val all = method.parameterTypes.toList()
    val composer = all.indexOf(Composer::class.java)
    return if (composer < 0) all else all.subList(0, composer)
  }

  private fun assertOldSignature(name: String) {
    val owner = Class.forName("dev.antigravity.fluidengine.editor.FluidImageEditorStateKt")
    val old = owner.declaredMethods.filter {
      it.name == name && realParams(it) == listOf(FluidEditorSource::class.java, FluidImageEdit::class.java, Int::class.javaPrimitiveType)
    }
    assertEquals("un solo metodo con la firma di prima (R36): ${owner.declaredMethods.filter { it.name == name }}", 1, old.size)
    val method = old.single()
    assertFalse("la firma di prima non deve essere sintetica (DeprecationLevel.HIDDEN)", method.isSynthetic)
    assertTrue(Modifier.isPublic(method.modifiers))
    assertTrue(Modifier.isStatic(method.modifiers))
    assertEquals(FluidImageEditorState::class.java, method.returnType)
    // E quella nuova ha `resume` dopo `initial`.
    val fresh = owner.declaredMethods.filter {
      it.name == name && realParams(it) ==
        listOf(FluidEditorSource::class.java, FluidImageEdit::class.java, FluidImageEdit::class.java, Int::class.javaPrimitiveType)
    }
    assertEquals("la firma nuova c'e' accanto: ${owner.declaredMethods.filter { it.name == name }}", 1, fresh.size)
    assertFalse(fresh.single().isSynthetic)
  }

  @Test fun `la firma di prima dell'editor resta pubblica e non sintetica`() = assertOldSignature("rememberFluidImageEditorState")

  @Test fun `la firma di prima del ritaglio resta pubblica e non sintetica`() = assertOldSignature("rememberFluidImageCropperState")

  @Test fun `le chiamate di prima significano quello che significavano`() {
    // Le sorgenti stanno fuori dalla composizione: una bitmap nuova a ogni ricomposizione e' una sorgente nuova.
    val s1 = bitmap(8)
    val s2 = bitmap(9)
    val s3 = bitmap(10)
    val s4 = bitmap(11)
    val s5 = bitmap(12)
    lateinit var byDefault: FluidImageEditorState
    lateinit var byName: FluidImageEditorState
    lateinit var byPosition: FluidImageEditorState
    lateinit var cropper: FluidImageEditorState
    lateinit var twoArgs: FluidImageEditorState
    lateinit var mixed: FluidImageEditorState
    compose.setContent {
      FluidTheme(settings = EngineSettings()) {
        byDefault = rememberFluidImageEditorState(source)
        byName = rememberFluidImageEditorState(s1, previewMaxSide = 64)
        byPosition = rememberFluidImageEditorState(s2, recipe, 64)
        cropper = rememberFluidImageCropperState(s3, recipe)
        // Le forme che l'engine stesso e le app scrivono: `initial` per posizione, con e senza `previewMaxSide` per nome.
        twoArgs = rememberFluidImageEditorState(s4, recipe)
        mixed = rememberFluidImageEditorState(s5, recipe, previewMaxSide = 64)
      }
    }
    compose.runOnIdle {
      assertEquals(FluidImageEdit.Original, byDefault.edit)
      assertEquals(FluidImageEdit.Original, byName.edit)
      assertEquals(recipe, byPosition.edit)
      assertEquals("senza `resume` `initial` e' anche il punto di partenza", recipe, byPosition.initial)
      assertFalse(byPosition.hasChanges)
      assertEquals(recipe, cropper.edit)
      assertFalse(cropper.hasChanges)
      assertEquals(recipe, twoArgs.edit)
      assertFalse("la firma di prima: la ricetta data e' anche la partenza", twoArgs.hasChanges)
      assertEquals(recipe, mixed.edit)
      assertFalse(mixed.hasChanges)
    }
  }
}
