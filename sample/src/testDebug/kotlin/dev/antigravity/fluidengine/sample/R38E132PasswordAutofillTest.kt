@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidPasswordField
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · E-132 (Pampa Archive, sicurezza, SEC-10). La password di un archivio non deve essere proposta né salvata da un
 * gestore di password (Google Password Manager: «Salva password»). [FluidPasswordField] ha il parametro `autofill`: di serie
 * `true`, e il campo è quello di sempre (una password nuova, o quella di un accesso); con `false`:
 *
 * - il nodo **non porta né `Password` né `NewPassword`**. Compose mette da sé `ContentType.Password` a ogni campo con la
 *   tastiera delle password, e un tipo vuoto non si può dare: al suo posto un segno neutro che nessun gestore conosce;
 * - la vista Compose che lo contiene è **fuori dall'autocompilazione** finché il campo è in scena: il suo genitore
 *   (`ComposeView`) è `importantForAutofill = noExcludeDescendants`, la vista Compose non è più «importante per
 *   l'autofill» e alla fine tutto torna com'era. Non si scrive sulla vista Compose, che risponde sempre «sì».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class R38E132PasswordAutofillTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: View
  private var shown by mutableStateOf(true)
  private var autofill by mutableStateOf(true)
  private var before = -1

  /** Il genitore della vista Compose: è lui che il campo chiude all'autocompilazione. */
  private val owner: View get() = host.parent as View

  private fun show(newPassword: Boolean = true, legacy: Boolean = false) {
    compose.setContent {
      host = LocalView.current
      if (before < 0) before = (host.parent as View).importantForAutofill
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        Box(Modifier) {
          if (shown) {
            var text by remember { mutableStateOf("") }
            if (legacy) {
              FluidPasswordField(value = text, onValueChange = { text = it }, newPassword = newPassword, label = "Password")
            } else {
              FluidPasswordField(value = text, onValueChange = { text = it }, newPassword = newPassword, label = "Password",
                autofill = autofill)
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun contentType(): ContentType? =
    compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentType)

  private fun dataType(): ContentDataType? =
    compose.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDataType)

  @Test fun `con autofill spento il testo non esce dall'app - ContentDataType None`() {
    autofill = false
    show()
    assertEquals("il nodo non manda il testo al sistema", ContentDataType.None, dataType())
  }

  @Test fun `con autofill acceso il tipo di dato e' quello di Compose, il testo`() {
    show()
    assertEquals(ContentDataType.Text, dataType())
  }

  @Test fun `la chiamata di prima della R38 ha il tipo di dato di Compose`() {
    show(legacy = true)
    assertEquals(ContentDataType.Text, dataType())
  }

  @Test fun `se l'app riscrive importantForAutofill mentre il campo c'e', l'esclusione torna e uscendo il valore e' dell'app`() {
    autofill = false
    show()
    assertFalse(host.isImportantForAutofill)
    // L'app scrive YES sul genitore: il campo lo registra come il valore da rimettere e rimette l'esclusione alla ricomposizione.
    compose.runOnUiThread { owner.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES }
    compose.onNode(hasSetTextAction()).performTextInput("a")
    compose.waitForIdle()
    assertEquals("l'esclusione e' tornata", View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, owner.importantForAutofill)
    assertFalse(host.isImportantForAutofill)
    compose.runOnIdle { shown = false }
    compose.waitForIdle()
    assertEquals("uscendo il valore e' quello che l'app ha scritto", View.IMPORTANT_FOR_AUTOFILL_YES, owner.importantForAutofill)
  }

  @Test fun `se l'app riscrive importantForAutofill e il campo esce senza ricomporsi, il valore dell'app resta`() {
    autofill = false
    show()
    compose.runOnUiThread { owner.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO }
    compose.runOnIdle { shown = false }
    compose.waitForIdle()
    assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, owner.importantForAutofill)
  }

  @Test fun `di serie il campo e' una password nuova e la vista non cambia`() {
    show()
    assertEquals(ContentType.NewPassword, contentType())
    assertEquals("il genitore resta com'era", before, owner.importantForAutofill)
    assertTrue("e la vista Compose e' importante per l'autofill", host.isImportantForAutofill)
  }

  @Test fun `di serie, un campo di accesso e' la password di un accesso`() {
    show(newPassword = false)
    assertEquals(ContentType.Password, contentType())
    assertEquals(before, owner.importantForAutofill)
  }

  @Test fun `la chiamata di prima della R38, senza il parametro, e' il campo di sempre`() {
    show(legacy = true)
    assertEquals(ContentType.NewPassword, contentType())
    assertEquals(before, owner.importantForAutofill)
    assertTrue(host.isImportantForAutofill)
  }

  @Test fun `con autofill spento il nodo non porta ne Password ne NewPassword e la vista non e' importante per l'autofill`() {
    autofill = false
    show()
    val type = contentType()
    assertNotNull("un segno neutro al posto di quello che Compose metterebbe da sé", type)
    assertNotEquals(ContentType.Password, type)
    assertNotEquals(ContentType.NewPassword, type)
    assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, owner.importantForAutofill)
    assertFalse("la vista Compose non e' importante per l'autofill", host.isImportantForAutofill)
  }

  @Test fun `con autofill spento anche il campo di un accesso non porta Password`() {
    autofill = false
    show(newPassword = false)
    assertNotEquals(ContentType.Password, contentType())
    assertNotEquals(ContentType.NewPassword, contentType())
    assertFalse(host.isImportantForAutofill)
  }

  @Test fun `riacceso, il campo torna quello di sempre e la vista com'era`() {
    autofill = false
    show()
    compose.runOnIdle { autofill = true }
    compose.waitForIdle()
    assertEquals(ContentType.NewPassword, contentType())
    assertEquals(before, owner.importantForAutofill)
    assertTrue(host.isImportantForAutofill)
  }

  @Test fun `uscito di scena, il campo lascia la vista com'era`() {
    autofill = false
    show()
    assertFalse(host.isImportantForAutofill)
    compose.runOnIdle { shown = false }
    compose.waitForIdle()
    assertEquals(before, owner.importantForAutofill)
    assertTrue(host.isImportantForAutofill)
  }
}
