package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.37 · Il tondo della ricerca dentro `FluidAdaptiveNavigation` (domanda 1 di Pampa Archive). Una voce con
 * `role = FluidTabRole.Search` è il tondo a destra della pillola sul telefono, e con `SearchTabSelection` sceglierla apre
 * il campo nel tondo, come nella barra a DSL; Indietro torna alla destinazione di prima. Sopra i 600 dp la ricerca è una
 * destinazione come le altre (una riga del rail e della barra laterale, la lente in fondo nella tab bar in alto), e lo
 * stesso `searchBarContent` sta in cima alla pagina, sotto la navigazione, senza coprire niente.
 *
 * La finestra è larga 1280 dp; la navigazione riceve la larghezza di un `Box` (telefono 400, rail 800, in alto 1280).
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class F8p37AdaptiveSearchTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var route by mutableStateOf("posta")
  private var query by mutableStateOf("")
  private var insets = PaddingValues()

  private fun items(searchFirst: Boolean = false): List<FluidTabItem> {
    val search = FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search)
    val others = listOf(FluidTabItem("posta", "Posta", FluidIcons.Inbox), FluidTabItem("cartelle", "Cartelle", FluidIcons.Folder))
    return if (searchFirst) listOf(search) + others else others + search
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  @Composable
  private fun Page(pad: PaddingValues) {
    insets = pad
    Text("Pagina $route", Modifier.padding(pad).testTag("pagina"))
  }

  /** [activation] null: la firma di prima, senza ricerca dichiarata. */
  private fun show(
    width: Dp,
    searchFirst: Boolean = false,
    activation: FluidTabSearchActivation? = FluidTabSearchActivation.SearchTabSelection,
    fontScale: Float = 1f,
    roles: Boolean = true,
  ) {
    compose.mainClock.autoAdvance = false
    val list = if (roles) items(searchFirst) else items(searchFirst).map { it.copy(role = FluidTabRole.Standard) }
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val base = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
          Box(Modifier.width(width).fillMaxHeight()) {
            if (activation == null) {
              FluidAdaptiveNavigation(list, route, { route = it.route }) { Page(it) }
            } else {
              FluidAdaptiveNavigation(
                list, route, { route = it.route },
                searchActivation = activation,
                searchBarContent = { field ->
                  FluidSearchField(query, { query = it }, field, placeholder = "Cerca nell'archivio", autoFocus = false)
                },
              ) { Page(it) }
            }
          }
        }
      }
    }
    advance(600)
  }

  private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
  private fun circle() = compose.onNode(hasContentDescription("Cerca") and isTab)
  private fun bounds(text: String): Rect = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot
  private fun editor() = compose.onNode(hasSetTextAction())
  private fun editorBounds(): Rect = editor().fetchSemanticsNode().boundsInRoot
  private fun back() {
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(400)
  }

  @Test fun `telefono - la ricerca e' il tondo a destra della pillola e apre il campo`() {
    show(400.dp)
    val lens = circle().fetchSemanticsNode().boundsInRoot
    // Il tondo: quadrato, a destra delle schede, senza scritta.
    assertEquals(lens.width, lens.height, 2f)
    assertTrue("il tondo sta a destra di «Cartelle»", lens.left > bounds("Cartelle").right)
    compose.onAllNodesWithText("Cerca").assertCountEquals(0)
    assertEquals(false, circle().fetchSemanticsNode().config[SemanticsProperties.Selected])

    route = "cartelle"
    advance(300)
    circle().performClick()
    advance(400)
    assertEquals("cerca", route)
    compose.onAllNodes(hasSetTextAction()).assertCountEquals(1)
    editor().assertIsFocused().performTextInput("fattura")
    advance(100)
    assertEquals("fattura", query)
    assertTrue("il campo sta nella barra, in basso", editorBounds().top > 600f)

    back()
    assertEquals("Indietro torna alla destinazione di prima", "cartelle", route)
    // F8.58: la barra torna aperta con la dissolvenza della 3.x (elementi condivisi compresi), non col piano: il campo che
    // esce resta composto finché la transizione non è finita.
    advance(800)
    editor().assertDoesNotExist()
    circle().assertExists()
  }

  @Test fun `telefono - con Automatic il tondo e' una destinazione, scheda scelta per TalkBack`() {
    show(400.dp, activation = null)
    circle().performClick()
    advance(400)
    assertEquals("cerca", route)
    editor().assertDoesNotExist()
    assertEquals(true, circle().fetchSemanticsNode().config[SemanticsProperties.Selected])
  }

  @Test fun `telefono - le voci senza ruolo restano schede della pillola`() {
    show(400.dp, roles = false)
    compose.onNodeWithText("Cerca").assertExists()
    circle().assertDoesNotExist()
    compose.onNodeWithText("Cerca").performClick()
    advance(400)
    assertEquals("cerca", route)
    editor().assertDoesNotExist()
  }

  @Test fun `rail - la ricerca e' una riga e il campo sta in cima alla pagina`() {
    show(800.dp)
    val row = compose.onNodeWithTag("top_level_cerca")
    val rail = row.fetchSemanticsNode().boundsInRoot
    row.performClick()
    advance(400)
    assertEquals("cerca", route)
    editor().assertIsFocused().performTextInput("contratto")
    advance(100)
    val field = editorBounds()
    assertTrue("il campo sta a destra del rail: $field / $rail", field.left >= rail.right)
    assertTrue("il campo sta in cima: $field", field.top < 120f)
    assertTrue("la pagina comincia sotto il campo: ${bounds("Pagina cerca")} / $field",
      bounds("Pagina cerca").top >= field.bottom - 1f)

    back()
    assertEquals("posta", route)
    editor().assertDoesNotExist()
    assertEquals(0f, bounds("Pagina posta").top, 1f)
  }

  @Test fun `tab bar in alto - la lente in fondo senza scritta, nella barra laterale al suo posto`() {
    show(1280.dp, searchFirst = true)
    compose.onAllNodesWithText("Cerca").assertCountEquals(0)
    val lens = compose.onNode(hasContentDescription("Cerca") and isTab).fetchSemanticsNode().boundsInRoot
    // Le celle della capsula sono contigue: la lente comincia dove finisce «Cartelle».
    assertTrue("la lente sta in fondo alla capsula: $lens", lens.left >= bounds("Cartelle").right - 1f)
    assertTrue(lens.center.x > bounds("Posta").center.x)
    compose.onNode(hasContentDescription("Cerca") and isTab).performClick()
    advance(400)
    assertEquals("cerca", route)
    val field = editorBounds()
    assertTrue("il campo sta sotto la capsula: $field / $lens", field.top >= lens.bottom)
    assertTrue("la pagina comincia sotto il campo", bounds("Pagina cerca").top >= field.bottom - 1f)

    compose.onNodeWithContentDescription("Pannello laterale").performClick()
    advance(2500)
    // Nella barra laterale la ricerca è una riga con la scritta, al suo posto nell'elenco (la prima).
    assertTrue(bounds("Cerca").bottom <= bounds("Posta").top + 1f)
    val side = editorBounds()
    assertTrue("il campo resta nella pagina, accanto alla barra: $side", side.left >= bounds("Cerca").right)
    assertTrue("la pagina comincia sotto il campo", bounds("Pagina cerca").top >= side.bottom - 1f)
  }

  @Test fun `testo al 200 per cento sul telefono - il tondo resta un tondo e apre il campo`() {
    show(400.dp, fontScale = 2f)
    val lens = circle().fetchSemanticsNode().boundsInRoot
    assertEquals(lens.width, lens.height, 2f)
    circle().performClick()
    advance(400)
    editor().assertIsFocused()
    assertTrue(editorBounds().bottom <= 800f)
  }

  @Test fun `testo al 200 per cento nel rail - il campo non copre la pagina`() {
    show(800.dp, fontScale = 2f)
    compose.onNodeWithTag("top_level_cerca").performClick()
    advance(400)
    val field = editorBounds()
    assertTrue("al 200% la pagina comincia sotto il campo: ${bounds("Pagina cerca")} / $field",
      bounds("Pagina cerca").top >= field.bottom - 1f)
  }
}
