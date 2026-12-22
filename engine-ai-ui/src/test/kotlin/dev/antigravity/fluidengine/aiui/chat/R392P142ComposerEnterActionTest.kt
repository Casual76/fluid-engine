package dev.antigravity.fluidengine.aiui.chat

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.lang.reflect.Modifier as JavaModifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R39.2 · P-142 · Verifica `enterAction` (`Send` di serie e `NewLine`) in [FluidComposer] e
 * [FluidComposerField], la variante [TextFieldValue], `onComposingChange` e la compatibilita'
 * binaria con le firme R39.1.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R392P142ComposerEnterActionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun setThemed(content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        content()
      }
    }
    compose.waitForIdle()
  }

  @Test fun `FluidComposerEnterAction non e' un enum e mantiene le firme binarie R39_1`() {
    assertFalse("regola 3.11: non deve essere un enum", FluidComposerEnterAction::class.java.isEnum)
    assertTrue(
      "il costruttore deve essere privato",
      FluidComposerEnterAction::class.java.declaredConstructors.none { JavaModifier.isPublic(it.modifiers) },
    )
    assertNotEquals(FluidComposerEnterAction.Send, FluidComposerEnterAction.NewLine)

    val cls = Class.forName("dev.antigravity.fluidengine.aiui.chat.FluidComposerKt")
    val composerMethods = cls.declaredMethods
      .filter { it.name == "FluidComposer" }
      .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }
    assertTrue("firma R39.1 di FluidComposer a 24 parametri", composerMethods.any { it.size == 24 })
    assertTrue(
      "firma R39.2 di FluidComposer a 26 parametri con enterAction e onComposingChange",
      composerMethods.any {
        it.size == 26 && it[24] == FluidComposerEnterAction::class.java && it[25] == Function1::class.java
      },
    )

    val fieldMethods = cls.declaredMethods
      .filter { it.name == "FluidComposerField" }
      .map { it.parameterTypes.takeWhile { type -> type != Composer::class.java } }
    assertTrue("firma R39.1 di FluidComposerField(String) a 7 parametri", fieldMethods.any { it.size == 7 && it[0] == String::class.java })
    assertTrue(
      "firma R39.2 di FluidComposerField(String) a 9 parametri con enterAction e onComposingChange",
      fieldMethods.any {
        it.size == 9 && it[0] == String::class.java &&
          it[7] == FluidComposerEnterAction::class.java && it[8] == Function1::class.java
      },
    )
    assertTrue(
      "nuova variante FluidComposerField(TextFieldValue) a 8 parametri con enterAction",
      fieldMethods.any { it.size == 8 && it[0] == TextFieldValue::class.java && it[7] == FluidComposerEnterAction::class.java },
    )
  }

  @Test fun `FluidComposerField con NewLine non usa ImeAction Send, va a capo e non chiama mai onSend`() {
    var text by mutableStateOf("")
    var sent = 0
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(
        value = text,
        onValueChange = { text = it },
        placeholder = "Scrivi",
        onSend = { sent++ },
        modifier = Modifier.testTag("field"),
        enterAction = FluidComposerEnterAction.NewLine,
      )
    }

    val field = compose.onNodeWithTag("field")
    val imeAction = field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction)
    assertNotEquals("con NewLine non deve esporre ImeAction.Send", ImeAction.Send, imeAction)
    assertEquals(ImeAction.Default, imeAction)

    field.performClick()
    compose.waitForIdle()
    val editorInfo = EditorInfo()
    val ic = compose.runOnIdle { hostView.onCreateInputConnection(editorInfo) }
    assertNotNull("InputConnection presente sul campo a fuoco", ic)
    assertTrue(
      "campo sempre a piu' righe (TYPE_TEXT_FLAG_MULTI_LINE)",
      (editorInfo.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0,
    )
    assertNotEquals(
      "nessun IME_ACTION_SEND nell'EditorInfo",
      EditorInfo.IME_ACTION_SEND,
      editorInfo.imeOptions and EditorInfo.IME_MASK_ACTION,
    )
    assertTrue(
      "tasto Invio normale (IME_FLAG_NO_ENTER_ACTION)",
      (editorInfo.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0,
    )

    field.performTextInput("Prima riga")
    field.performKeyInput { pressKey(Key.Enter) }
    field.performTextInput("Seconda riga")
    compose.waitForIdle()
    assertEquals("Prima riga\nSeconda riga", text)
    assertEquals("Invio da tastiera non deve mai chiamare onSend", 0, sent)

    // Anche forzando un'azione IME dall'InputConnection o dalla semantica, onSend non viene mai chiamato.
    compose.runOnIdle {
      ic!!.performEditorAction(EditorInfo.IME_ACTION_SEND)
      ic.performEditorAction(EditorInfo.IME_ACTION_UNSPECIFIED)
    }
    field.performSemanticsAction(SemanticsActions.OnImeAction)
    compose.waitForIdle()
    assertEquals("neanche un'azione IME forzata chiama onSend", 0, sent)
  }

  @Test fun `FluidComposerField con Send di serie resta invariato`() {
    var text by mutableStateOf("Ciao")
    var sent = 0
    setThemed {
      FluidComposerField(
        value = text,
        onValueChange = { text = it },
        placeholder = "Scrivi",
        onSend = { sent++ },
        modifier = Modifier.testTag("field"),
      )
    }

    val field = compose.onNodeWithTag("field")
    assertEquals(ImeAction.Send, field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction))
    field.performClick()
    field.performImeAction()
    compose.waitForIdle()
    assertEquals(1, sent)
  }

  @Test fun `FluidComposer con NewLine va a capo da tastiera e invia solo con la freccia`() {
    var text by mutableStateOf("")
    var sent = 0
    val strings = FluidChatStrings()
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      val backdrop = rememberGlassBackdrop()
      FluidComposer(
        value = text,
        onValueChange = { text = it },
        backdrop = backdrop,
        action = FluidComposerAction.Send,
        onSend = { sent++ },
        strings = strings,
        enterAction = FluidComposerEnterAction.NewLine,
      )
    }

    val field = compose.onNode(hasSetTextAction())
    assertEquals(ImeAction.Default, field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction))
    field.performClick()
    field.performTextInput("Riga 1")
    field.performKeyInput { pressKey(Key.Enter) }
    field.performTextInput("Riga 2")
    compose.waitForIdle()
    assertEquals("Riga 1\nRiga 2", text)
    assertEquals(0, sent)

    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.performEditorAction(EditorInfo.IME_ACTION_SEND) }
    field.performSemanticsAction(SemanticsActions.OnImeAction)
    compose.waitForIdle()
    assertEquals(0, sent)

    compose.onNodeWithContentDescription(strings.send).performClick()
    compose.waitForIdle()
    assertEquals("la freccia di invio continua a inviare", 1, sent)
  }

  @Test fun `FluidComposer con Send di serie resta invariato`() {
    var text by mutableStateOf("Domanda")
    var sent = 0
    setThemed {
      val backdrop = rememberGlassBackdrop()
      FluidComposer(
        value = text,
        onValueChange = { text = it },
        backdrop = backdrop,
        action = FluidComposerAction.Send,
        onSend = { sent++ },
      )
    }

    val field = compose.onNode(hasSetTextAction())
    assertEquals(ImeAction.Send, field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction))
    field.performClick()
    field.performImeAction()
    compose.waitForIdle()
    assertEquals(1, sent)
  }

  @Test fun `FluidComposerField TextFieldValue espone la composizione IME e rispetta NewLine`() {
    var fieldValue by mutableStateOf(TextFieldValue(""))
    var sent = 0
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(
        value = fieldValue,
        onValueChange = { fieldValue = it },
        placeholder = "Scrivi",
        onSend = { sent++ },
        modifier = Modifier.testTag("tfv-field"),
        enterAction = FluidComposerEnterAction.NewLine,
      )
    }

    val field = compose.onNodeWithTag("tfv-field")
    assertEquals(ImeAction.Default, field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ImeAction))
    field.performClick()
    compose.waitForIdle()

    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.setComposingText("e", 1) }
    compose.waitForIdle()
    assertNotNull("composizione IME visibile in TextFieldValue.composition", fieldValue.composition)
    assertFalse(fieldValue.composition!!.collapsed)

    compose.runOnIdle { ic.finishComposingText() }
    compose.waitForIdle()
    assertNull("composizione azzerata alla conferma", fieldValue.composition)

    compose.runOnIdle { ic.performEditorAction(EditorInfo.IME_ACTION_SEND) }
    field.performSemanticsAction(SemanticsActions.OnImeAction)
    compose.waitForIdle()
    assertEquals(0, sent)
  }

  @Test fun `FluidComposer onComposingChange segnala inizio, fine e svuotamento esterno`() {
    var text by mutableStateOf("")
    val composingEvents = mutableListOf<Boolean>()
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      val backdrop = rememberGlassBackdrop()
      FluidComposer(
        value = text,
        onValueChange = { text = it },
        backdrop = backdrop,
        action = FluidComposerAction.Send,
        onSend = {},
        enterAction = FluidComposerEnterAction.NewLine,
        onComposingChange = { composingEvents += it },
      )
    }

    assertTrue("nessun evento prima di iniziare a comporre", composingEvents.isEmpty())
    compose.onNode(hasSetTextAction()).performClick()
    compose.waitForIdle()

    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.setComposingText("caff", 1) }
    compose.waitForIdle()
    assertEquals(listOf(true), composingEvents)

    compose.runOnIdle { ic.finishComposingText() }
    compose.waitForIdle()
    assertEquals(listOf(true, false), composingEvents)

    // Anche se l'app svuota il campo dall'esterno durante la composizione, lo stato torna falso.
    compose.runOnIdle { ic.setComposingText("è", 1) }
    compose.waitForIdle()
    assertEquals(listOf(true, false, true), composingEvents)
    compose.runOnIdle { text = "" }
    compose.waitForIdle()
    assertEquals(listOf(true, false, true, false), composingEvents)
  }

  @Test fun `FluidComposerField onComposingChange segue InputConnection, preserva il cursore e chiude su cambio esterno`() {
    var text by mutableStateOf("ab")
    val composingEvents = mutableListOf<Boolean>()
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(
        value = text,
        onValueChange = { text = it },
        placeholder = "Scrivi",
        onSend = {},
        modifier = Modifier.testTag("tracked-field"),
        enterAction = FluidComposerEnterAction.NewLine,
        onComposingChange = { composingEvents += it },
      )
    }

    val field = compose.onNodeWithTag("tracked-field")
    field.performClick()
    compose.waitForIdle()
    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })

    // Cursore in mezzo alla parola: digitare lascia il cursore al posto giusto (non salta in fondo).
    compose.runOnIdle { ic.setSelection(1, 1) }
    compose.waitForIdle()
    compose.runOnIdle { ic.commitText("X", 1) }
    compose.waitForIdle()
    assertEquals("aXb", text)
    assertEquals(
      TextRange(2, 2),
      field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange),
    )

    // Composizione vera dalla InputConnection: setComposingText -> true, finishComposingText -> false.
    compose.runOnIdle { ic.setComposingText("e", 1) }
    compose.waitForIdle()
    assertEquals(listOf(true), composingEvents)
    compose.runOnIdle { ic.finishComposingText() }
    compose.waitForIdle()
    assertEquals(listOf(true, false), composingEvents)

    // Cambio da fuori (es. suggerimento): il testo segue e la composizione aperta si chiude.
    compose.runOnIdle { ic.setComposingText("caff", 1) }
    compose.waitForIdle()
    assertEquals(listOf(true, false, true), composingEvents)
    compose.runOnIdle { text = "Suggerimento" }
    compose.waitForIdle()
    assertEquals(listOf(true, false, true, false), composingEvents)
    assertEquals("Suggerimento", field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
  }

  @Test fun `spegnere il campo a meta' accento chiude la composizione una volta sola`() {
    var text by mutableStateOf("ab")
    var enabled by mutableStateOf(true)
    val composingEvents = mutableListOf<Boolean>()
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(
        value = text, onValueChange = { text = it }, placeholder = "Scrivi", onSend = {},
        modifier = Modifier.testTag("spento"), enabled = enabled, onComposingChange = { composingEvents += it },
      )
    }
    compose.onNodeWithTag("spento").performClick()
    compose.waitForIdle()
    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.setComposingText("`", 1) }
    compose.waitForIdle()
    assertEquals(listOf(true), composingEvents)
    compose.runOnIdle { enabled = false }
    compose.waitForIdle()
    assertEquals("un campo spento non compone, e non lo ridice", listOf(true, false), composingEvents)
  }

  @Test fun `un testo corretto dall'app mentre si scrive lascia il cursore dov'e'`() {
    var text by mutableStateOf("abcde")
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(value = text, onValueChange = { text = it.uppercase() }, placeholder = "Scrivi", onSend = {},
        modifier = Modifier.testTag("maiuscole"), onComposingChange = {})
    }
    val field = compose.onNodeWithTag("maiuscole")
    field.performClick()
    compose.waitForIdle()
    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.setSelection(1, 1) }
    compose.waitForIdle()
    compose.runOnIdle { ic.commitText("x", 1) }
    compose.waitForIdle()
    assertEquals("AXBCDE", field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
    assertEquals(TextRange(2, 2), field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange))
  }

  @Test fun `il campo di serie tiene il cursore allo stesso modo`() {
    var text by mutableStateOf("abcde")
    lateinit var hostView: View
    setThemed {
      val view = LocalView.current
      SideEffect { hostView = view }
      FluidComposerField(value = text, onValueChange = { text = it.uppercase() }, placeholder = "Scrivi", onSend = {},
        modifier = Modifier.testTag("serie"))
    }
    val field = compose.onNodeWithTag("serie")
    field.performClick()
    compose.waitForIdle()
    val ic = requireNotNull(compose.runOnIdle { hostView.onCreateInputConnection(EditorInfo()) })
    compose.runOnIdle { ic.setSelection(1, 1) }
    compose.waitForIdle()
    compose.runOnIdle { ic.commitText("x", 1) }
    compose.waitForIdle()
    assertEquals(TextRange(2, 2), field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange))
  }
}
