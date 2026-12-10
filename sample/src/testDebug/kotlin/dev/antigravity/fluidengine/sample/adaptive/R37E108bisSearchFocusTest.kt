package dev.antigravity.fluidengine.sample.adaptive

import android.content.Context
import android.os.Looper
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-108 bis (Pampa Archive): il fuoco e la tastiera del campo della ricerca nella chrome arrivano quando si
 * **sceglie** la scheda Cerca, non quando il campo rientra. Con un risultato aperto sopra la ricerca l'app toglie il
 * campo (`searchBarContent = null`); chiusa la pagina il campo rientra in composizione, e fino alla R36 riprendeva il
 * fuoco e riapriva la tastiera a ogni ritorno da un risultato (telefono, `FluidFloatingTabBar`; tablet, il campo in cima
 * alla pagina di `FluidAdaptiveNavigation`). Il testo resta quello dell'app; scegliere di nuovo Cerca riapre la tastiera.
 *
 * Il campo è scritto come nella ricetta della scheda (`autoFocus = false`, il fuoco lo dà la chrome) e col valore di
 * serie (`autoFocus = true`): nella chrome il fuoco è suo in tutti e due i casi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class R37E108bisSearchFocusTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var route by mutableStateOf("posta")
  private var query by mutableStateOf("")
  private var resultOpen by mutableStateOf(false)

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("cartelle", "Cartelle", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun show(width: Dp, fieldAutoFocus: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(
            items, route, { route = it.route },
            searchActivation = FluidTabSearchActivation.SearchTabSelection,
            // Come Pampa Archive: con un risultato aperto sopra la ricerca il campo non c'è.
            searchBarContent = if (resultOpen) null else { field ->
              FluidSearchField(query, { query = it }, field, placeholder = "Cerca nell'archivio", autoFocus = fieldAutoFocus)
            },
          ) { Text(if (resultOpen) "Risultato aperto" else "Pagina $route") }
        }
      }
    }
    advance(600)
    // Lo stato della tastiera di Robolectric è di tutta la classe: si parte da giù.
    hideKeyboard()
  }

  private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
  private fun editor(): SemanticsNodeInteraction {
    val found = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().size
    if (found != 1) throw AssertionError("campi di testo: $found\n" + compose.onRoot(useUnmergedTree = true).printToString())
    return compose.onNode(hasSetTextAction())
  }

  private fun noEditor() = compose.onNode(hasSetTextAction()).assertDoesNotExist()

  private val imm get() = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
  private fun keyboardShown(): Boolean = shadowOf(imm).isSoftInputVisible
  /** La tastiera giù per la prova (Robolectric la segna su con `showSoftInput`, giù con `hideSoftInputFromWindow`). */
  private fun hideKeyboard() = compose.runOnIdle {
    imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
    Unit
  }

  private fun chooseSearch(phone: Boolean) {
    if (phone) compose.onNode(hasContentDescription("Cerca") and isTab).performClick()
    else compose.onNodeWithTag("top_level_cerca").performClick()
    advance(500)
    assertEquals("cerca", route)
  }

  private fun openAndCloseResult() {
    hideKeyboard()
    compose.runOnIdle { resultOpen = true; Snapshot.sendApplyNotifications() }
    advance(500)
    noEditor()
    hideKeyboard()
    compose.runOnIdle { resultOpen = false; Snapshot.sendApplyNotifications() }
    advance(800)
  }

  private fun check(width: Dp, phone: Boolean, fieldAutoFocus: Boolean) {
    show(width, fieldAutoFocus)
    chooseSearch(phone)
    editor().assertIsFocused().performTextInput("fattura")
    advance(100)

    openAndCloseResult()
    editor().assertTextContains("fattura")
    editor().assertIsNotFocused()
    assertFalse("tornando da un risultato la tastiera resta chiusa", keyboardShown())
    assertEquals("fattura", query)

    // Di nuovo, per essere sicuri che non sia stato un caso del primo ritorno.
    openAndCloseResult()
    editor().assertIsNotFocused()
    assertFalse(keyboardShown())

    // Scegliere di nuovo la scheda Cerca riapre la tastiera.
    compose.runOnIdle { route = "cartelle"; Snapshot.sendApplyNotifications() }
    advance(800)
    hideKeyboard()
    chooseSearch(phone)
    editor().assertIsFocused().assertTextContains("fattura")
  }

  @Test fun `telefono - tornando da un risultato il campo non riprende il fuoco (ricetta, autoFocus false)`() =
    check(400.dp, phone = true, fieldAutoFocus = false)

  @Test fun `telefono - tornando da un risultato il campo non riprende il fuoco (autoFocus di serie)`() =
    check(400.dp, phone = true, fieldAutoFocus = true)

  @Test fun `tablet - tornando da un risultato il campo in cima alla pagina non riprende il fuoco (ricetta)`() =
    check(800.dp, phone = false, fieldAutoFocus = false)

  @Test fun `tablet - tornando da un risultato il campo in cima alla pagina non riprende il fuoco (autoFocus di serie)`() =
    check(800.dp, phone = false, fieldAutoFocus = true)
}
