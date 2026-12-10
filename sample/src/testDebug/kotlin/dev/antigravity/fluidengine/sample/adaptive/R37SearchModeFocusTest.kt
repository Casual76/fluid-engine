package dev.antigravity.fluidengine.sample.adaptive

import android.content.Context
import android.os.Looper
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFoldingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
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
 * Revisione della R37 · E-108 bis, il caso che la R37 aveva rotto: **la ricerca guidata dall'app con `searchMode`**.
 *
 * Con `FluidTabSearchActivation.Automatic` (la firma di sempre di `FluidFloatingTabBar` e quella di `FluidFoldingTabBar`)
 * il campo compare quando l'app mette `searchMode = true`. Nella R36 un `FluidSearchField` lì dentro prendeva il fuoco e
 * la tastiera da sé; la R37 gli aveva tolto il fuoco nella chrome (E-108 bis) ma la chrome lo dava solo con
 * `SearchTabSelection`: il campo compariva senza fuoco e senza tastiera. Ora la chrome lo dà anche **all'entrata in
 * `searchMode`**, se il campo lo vuole (`autoFocus`, di serie vero, come nella R36); la regola di E-108 bis resta: il
 * campo che rientra dopo una pagina chiusa sopra la ricerca non riprende il fuoco.
 *
 * Il punto 5 della revisione Opus: un `FluidSearchField` messo nella chrome **senza** il modificatore ricevuto prende il
 * fuoco lo stesso (il campo si fa trovare dalla chrome), sul telefono e sul tablet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class R37SearchModeFocusTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var searching by mutableStateOf(false)
  private var query by mutableStateOf("")
  private var resultOpen by mutableStateOf(false)
  private var route by mutableStateOf("posta")

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun write(block: () -> Unit) {
    compose.runOnIdle {
      block()
      Snapshot.sendApplyNotifications()
    }
  }

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(400.dp).fillMaxHeight()) { content() }
      }
    }
    advance(600)
    hideKeyboard()
  }

  /** La barra a DSL con la ricerca guidata dall'app (`searchMode`), come la scheda «barre» la descrive. */
  private fun showFloating(autoFocus: Boolean = true) = show {
    val scroll = rememberFluidFloatingTabBarScrollConnection()
    Box(Modifier.fillMaxSize()) {
      FluidFloatingTabBar(
        selectedTabKey = "posta",
        scrollConnection = scroll,
        modifier = Modifier.align(Alignment.BottomCenter),
        searchMode = searching,
        searchBarContent = if (resultOpen) null else { field ->
          FluidSearchField(query, { query = it }, field, placeholder = "Cerca nella posta", autoFocus = autoFocus)
        },
      ) {
        tab(key = "posta", title = { Text("Posta") }, icon = { FluidIcon(FluidIcons.Inbox, null) }, onClick = {})
        tab(key = "cartelle", title = { Text("Cartelle") }, icon = { FluidIcon(FluidIcons.Folder, null) }, onClick = {})
        standaloneTab(
          key = "cerca", icon = { FluidIcon(FluidIcons.Search, "Cerca") }, role = FluidTabRole.Search,
          onClick = { searching = true },
        )
      }
    }
  }

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("cartelle", "Cartelle", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  /** La barra di prima (deprecata), che è la barra nuova con `searchMode` e l'attivazione `Automatic`. */
  @Suppress("DEPRECATION")
  private fun showFolding() = show {
    Box(Modifier.fillMaxSize()) {
      FluidFoldingTabBar(
        items = items,
        selectedRoute = "posta",
        onSelect = {},
        backdrop = rememberGlassBackdrop(),
        fold = { 0f },
        modifier = Modifier.align(Alignment.BottomCenter),
        searchMode = searching,
        searchContent = { field -> FluidSearchField(query, { query = it }, field, placeholder = "Cerca nella posta") },
      )
    }
  }

  private fun editor(): SemanticsNodeInteraction {
    val found = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().size
    if (found != 1) throw AssertionError("campi di testo: $found\n" + compose.onRoot(useUnmergedTree = true).printToString())
    return compose.onNode(hasSetTextAction())
  }

  private val imm get() = compose.activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
  private fun keyboardShown(): Boolean = shadowOf(imm).isSoftInputVisible
  private fun hideKeyboard() = compose.runOnIdle {
    imm.hideSoftInputFromWindow(compose.activity.window.decorView.windowToken, 0)
    Unit
  }

  private fun enterSearch() {
    write { searching = true }
    advance(600)
  }

  @Test fun `FluidFloatingTabBar con searchMode - il campo che compare prende il fuoco e la tastiera`() {
    showFloating()
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
    enterSearch()
    editor().assertIsFocused()
    assertTrue("entrando in ricerca la tastiera sale, come nella R36", keyboardShown())
  }

  @Test fun `FluidFoldingTabBar con searchMode - il campo che compare prende il fuoco`() {
    showFolding()
    enterSearch()
    editor().assertIsFocused()
    assertTrue(keyboardShown())
  }

  @Test fun `searchMode con autoFocus false - il campo resta senza fuoco, come nella R36`() {
    showFloating(autoFocus = false)
    enterSearch()
    editor().assertIsNotFocused()
    assertFalse(keyboardShown())
  }

  @Test fun `searchMode - tornando da un risultato il campo non riprende il fuoco, uscire e rientrare si'`() {
    showFloating()
    enterSearch()
    editor().assertIsFocused().performTextInput("fattura")
    advance(100)

    // Come E-108 bis: con un risultato aperto l'app toglie il campo, e chiusa la pagina il campo rientra.
    hideKeyboard()
    write { resultOpen = true }
    advance(500)
    compose.onNode(hasSetTextAction()).assertDoesNotExist()
    write { resultOpen = false }
    advance(800)
    editor().assertTextContains("fattura").assertIsNotFocused()
    assertFalse("tornando da un risultato la tastiera resta chiusa", keyboardShown())

    // Uscire dalla ricerca e rientrare è una scelta nuova: il fuoco torna.
    write { searching = false }
    advance(600)
    hideKeyboard()
    enterSearch()
    editor().assertIsFocused()
    assertEquals("fattura", query)
  }

  private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

  /** Punto 5 della revisione: il campo dell'engine senza il modificatore che la chrome gli passa. */
  private fun withoutModifier(width: Dp, phone: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          FluidAdaptiveNavigation(
            items, route, { route = it.route },
            searchActivation = FluidTabSearchActivation.SearchTabSelection,
            searchBarContent = { _ -> FluidSearchField(query, { query = it }, placeholder = "Cerca nella posta", autoFocus = false) },
          ) { Text("Pagina $route") }
        }
      }
    }
    advance(600)
    hideKeyboard()
    if (phone) compose.onNode(hasContentDescription("Cerca") and isTab).performClick()
    else compose.onNodeWithTag("top_level_cerca").performClick()
    advance(500)
    assertEquals("cerca", route)
    editor().assertIsFocused()
    assertTrue(keyboardShown())
  }

  @Test fun `telefono - FluidSearchField senza il modificatore ricevuto prende il fuoco alla scelta`() =
    withoutModifier(400.dp, phone = true)

  @Test fun `tablet - FluidSearchField senza il modificatore ricevuto prende il fuoco alla scelta`() =
    withoutModifier(800.dp, phone = false)
}
