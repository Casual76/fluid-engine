package dev.antigravity.fluidengine.sample.bottom

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * F8.110 (M-117, M-119 e M-120 di Pampa Mail) · Le barre della selezione, viste dal campione: la **scritta sotto
 * l'icona** della capsula (M-119) e «**Seleziona tutto**» scritto (M-120). Solo le API che c'erano già, perché la prova
 * giri anche sulla base (`base-r30i`): lì le prove sulle scritte cadono (la capsula ha le sole icone, «Seleziona tutto» è
 * un tondo); le guardie (nomi per TalkBack, tocchi, l'avviso sopra la capsula, la lista che lascia il posto) passano prima e
 * dopo.
 *
 * Telefono 400 × 900 dp a densità 2, tablet 800 × 900 dp; in Robolectric non ci sono barra di stato né tasti di sistema.
 * Le parole italiane sono quelle di serie: la prova dichiara l'italiano (F8.53).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p110SelectionBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val selection = FluidSelectionState<Int>()
  private var deleted = 0
  private var marked = 0
  private lateinit var notices: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private val list = LazyListState()
  private var density = 1f

  private val labels = FluidSelectionActionLabels()

  private fun mailActions(): FluidToolbarScope.() -> Unit =
    FluidSelectionActions.mail(onDelete = { deleted++ }, onArchive = {}, onMove = {}, onMarkRead = { marked++ }, labels = labels)

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun withLook(dark: Boolean, fontScale: Float, rtl: Boolean, content: @androidx.compose.runtime.Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember(dark) { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }) {
        val base = LocalDensity.current
        density = base.density
        CompositionLocalProvider(
          LocalDensity provides Density(base.density, fontScale),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) { content() }
      }
    }
    advance(800)
  }

  /** La pagina con la tab bar: «Seleziona» la trasforma nella capsula delle azioni (F6B.2). */
  private fun tabs(
    actions: FluidToolbarScope.() -> Unit = mailActions(),
    dark: Boolean = false,
    fontScale: Float = 1f,
    rtl: Boolean = false,
  ) {
    withLook(dark, fontScale, rtl) {
      val chrome = rememberFluidChromeController()
      ProvideFluidChrome(chrome, 80.dp, remember { FluidScrollToTopBus() }) {
        Box(Modifier.fillMaxSize()) {
          FluidScreen(title = "Posta", toolbar = {
            if (selection.isActive) selection(selection, 3, null, {}, labels = FluidSelectionLabels(),
              actions = actions)
            else selectButton({ selection.select(7) })
          }) { items(80) { Text("Messaggio $it", Modifier.height(56.dp)) } }
          FluidFloatingTabBar(selectedTabKey = "album", scrollConnection = rememberFluidFloatingTabBarScrollConnection(),
            modifier = Modifier.align(Alignment.BottomCenter).testTag("navigazione"),
            backdrop = chrome.activeBackdrop.value ?: rememberGlassBackdrop()) {
            tab("library", { Text("Libreria") }, { FluidIcon(FluidIcons.Home, null) }, {})
            tab("album", { Text("Album") }, { FluidIcon(FluidIcons.GridView, null) }, {})
            standaloneTab("star", { FluidIcon(FluidIcons.Home, "Preferito") }, FluidTabRole.Prominent, {})
          }
        }
      }
    }
    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
  }

  private fun bounds(description: String): Rect =
    compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot

  private fun dp(px: Float) = px / density

  private fun captionExists(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private val names = listOf("Segna come letti", "Sposta", "Archivia", "Elimina")
  private val captions = listOf("Letti", "Sposta", "Archivia", "Elimina")

  // --- M-119 · le scritte sotto le icone della capsula ----------------------------------------------------------------

  @Test fun `su un telefono ogni azione della capsula ha la sua scritta sotto l'icona`() {
    tabs()
    for (caption in captions) assertTrue("manca la scritta «$caption» sotto l'icona", captionExists(caption))
    // Il nome per TalkBack non cambia, e la scritta non si legge una seconda volta.
    for (name in names) assertEquals("«$name»: un solo tasto", 1, compose.onAllNodesWithContentDescription(name).fetchSemanticsNodes().size)
    for (caption in listOf("Sposta", "Archivia", "Elimina")) {
      assertTrue("«$caption» letto due volte dall'albero fuso",
        compose.onAllNodesWithText(caption).fetchSemanticsNodes().isEmpty())
    }
    val delete = compose.onNodeWithContentDescription("Elimina").fetchSemanticsNode()
    assertEquals(Role.Button, delete.config.getOrNull(SemanticsProperties.Role))
  }

  @Test fun `la capsula con le scritte e' alta come la tab bar e sta nel suo posto`() {
    tabs()
    val bar = compose.onNodeWithTag("navigazione", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val delete = bounds("Elimina")
    assertEquals("la capsula è alta come la tab bar", 62f, dp(delete.height), 1f)
    assertTrue("la capsula esce dal posto della tab bar: ${dp(delete.top)}–${dp(delete.bottom)} dp contro ${dp(bar.top)}–${dp(bar.bottom)}",
      delete.top >= bar.top - 1f && delete.bottom <= bar.bottom + 1f)
  }

  @Test fun `le azioni rispondono al tocco anche con la scritta`() {
    tabs()
    compose.onNodeWithContentDescription("Elimina").performClick()
    assertEquals(1, deleted)
    compose.onNodeWithContentDescription("Segna come letti").performClick()
    assertEquals(1, marked)
  }

  @Test fun `al testo grande le scritte cedono e restano le icone con i loro nomi`() {
    tabs(fontScale = 2f)
    for (caption in captions) assertTrue("«$caption» sotto l'icona al 200%", !captionExists(caption))
    for (name in names) compose.onNodeWithContentDescription(name).assertExists()
    assertEquals("senza scritte la capsula è bassa come prima", 48f, dp(bounds("Elimina").height), 1f)
  }

  @Test fun `con il testo un po' piu' grande le scritte ci sono ancora`() {
    tabs(fontScale = 1.15f)
    for (caption in captions) assertTrue("«$caption» al 115%", captionExists(caption))
  }

  @Test fun `in scuro le scritte ci sono e il nome e' lo stesso`() {
    tabs(dark = true)
    for (caption in captions) assertTrue("«$caption» in scuro", captionExists(caption))
    for (name in names) compose.onNodeWithContentDescription(name).assertExists()
    assertEquals(62f, dp(bounds("Elimina").height), 1f)
  }

  @Test fun `da destra a sinistra le scritte ci sono e l'ordine si specchia`() {
    tabs(rtl = true)
    for (caption in captions) assertTrue("«$caption» da destra a sinistra", captionExists(caption))
    // In LTR «Sposta» sta a sinistra di «Elimina» (la destra è la distruttiva); specchiato, a destra.
    assertTrue("l'ordine non si specchia: Elimina ${bounds("Elimina").left}, Sposta ${bounds("Sposta").left}",
      bounds("Elimina").left < bounds("Sposta").left)
  }

  @Test fun `in orizzontale e a testo grande la barra non perde nessuna azione`() {
    tabs(fontScale = 1.3f)
    for (name in names) compose.onNodeWithContentDescription(name).assertExists()
  }

  // --- La lista e l'avviso restano sopra la capsula ---------------------------------------------------------------------

  /** Una pagina senza tab bar: la barra in basso è quella della pagina, e ci sono l'avviso e una lista lunga. */
  private fun page(fontScale: Float = 1f) {
    withLook(dark = false, fontScale = fontScale, rtl = false) {
      val host = rememberFluidNotificationHostState()
      notices = host
      scope = rememberCoroutineScope()
      CompositionLocalProvider(LocalFluidNotificationHostState provides host) {
        Box(Modifier.fillMaxSize()) {
          FluidScreen(title = "Posta", listState = list, toolbar = {
            if (selection.isActive) selection(selection, 3, null, {}, labels = FluidSelectionLabels(),
              actions = mailActions())
            else selectButton({ selection.select(7) })
          }) { items(30) { Text("Riga $it", Modifier.height(56.dp).testTag("riga$it")) } }
          FluidNotificationHost(state = host, modifier = Modifier.align(Alignment.TopCenter))
        }
      }
    }
    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
  }

  private val cardMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

  private fun archived() = FluidNotification(
    id = "archiviata", title = "", message = "Archiviata", durationMillis = 600_000L, replaceGroup = "posta",
    inlineActions = listOf(FluidNotificationAction("Annulla") {}),
  )

  @Test fun `l'avviso con Annulla sta 8 dp sopra la capsula con le scritte`() {
    page()
    val capsule = bounds("Elimina")
    compose.runOnUiThread { scope.launch { notices.show(archived()) } }
    advance(900)
    val card = compose.onNode(cardMatcher).fetchSemanticsNode().boundsInRoot
    assertTrue("la card copre la capsula: fondo a ${dp(card.bottom)} dp, capsula da ${dp(capsule.top)} dp", card.bottom <= capsule.top)
    assertEquals("la card non sta 8 dp sopra la capsula: ${dp(card.bottom)} dp contro ${dp(capsule.top)} dp",
      8f, dp(capsule.top - card.bottom), 1f)
    assertEquals("la capsula con le scritte è alta come la tab bar", 62f, dp(capsule.height), 1f)
  }

  @Test fun `la lista lascia in fondo il posto di tutta la capsula`() {
    page()
    compose.runOnUiThread { scope.launch { list.scrollToItem(29) } }
    advance(600)
    val capsule = bounds("Elimina")
    val last = compose.onNodeWithTag("riga29").fetchSemanticsNode().boundsInRoot
    assertTrue("l'ultima riga sta sotto il bordo alto della capsula: riga fino a ${dp(last.bottom)} dp, capsula da ${dp(capsule.top)} dp",
      last.bottom <= capsule.top + 1f)
  }

  // --- M-120 · «Seleziona tutto» --------------------------------------------------------------------------------------

  /** La barra in alto di una cartella di note: «Seleziona tutto» al posto dell'indietro, il conteggio, «Fine». */
  private fun notes(fontScale: Float = 1f, dark: Boolean = false, rtl: Boolean = false) {
    withLook(dark, fontScale, rtl) {
      FluidScreen(title = "Note", toolbar = {
        if (selection.isActive) {
          selection(selection, selection.countIn(40), onSelectAll = { selection.selectAll() }, onDone = {},
            placement = FluidSelectionBarPlacement.Top, labels = FluidSelectionLabels(), actions = {})
        } else selectButton({ selection.select(7) })
      }) { items(40) { Text("Nota $it", Modifier.height(56.dp)) } }
    }
    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
  }

  @Config(qualifiers = "it-w800dp-h900dp-xhdpi")
  @Test fun `sul tablet Seleziona tutto e' una scritta e con tutto scelto diventa Deseleziona tutto`() {
    notes()
    assertTrue("«Seleziona tutto» non è scritto", captionExists("Seleziona tutto"))
    // Il nome per TalkBack c'è, uno solo, ed è un pulsante.
    val target = compose.onNodeWithContentDescription("Seleziona tutto").fetchSemanticsNode()
    assertEquals(Role.Button, target.config.getOrNull(SemanticsProperties.Role))
    compose.onNodeWithContentDescription("Seleziona tutto").performClick()
    advance(500)
    assertTrue("con tutto scelto non dice «Deseleziona tutto»", captionExists("Deseleziona tutto"))
    compose.onNodeWithContentDescription("Deseleziona tutto").assertExists()
    compose.onNodeWithContentDescription("Seleziona tutto").assertDoesNotExist()
    compose.onNodeWithContentDescription("Deseleziona tutto").performClick()
    advance(500)
    // Come ha sempre fatto («Deseleziona» svuotava lo stato): senza niente di scelto la selezione si chiude e torna «Seleziona».
    assertTrue("deselezionare tutto chiude la selezione", !selection.isActive)
    compose.onNodeWithContentDescription("Seleziona").assertExists()
    compose.onNodeWithContentDescription("Deseleziona tutto").assertDoesNotExist()
  }

  @Config(qualifiers = "it-w800dp-h900dp-xhdpi")
  @Test fun `sul tablet in scuro la scritta c'e'`() {
    notes(dark = true)
    assertTrue(captionExists("Seleziona tutto"))
    compose.onNodeWithContentDescription("Seleziona tutto").assertExists()
  }

  @Config(qualifiers = "it-w800dp-h900dp-xhdpi")
  @Test fun `sul tablet da destra a sinistra la scritta c'e' ed e' a destra`() {
    notes(rtl = true)
    assertTrue(captionExists("Seleziona tutto"))
    // L'indietro è a destra da destra a sinistra: «Seleziona tutto», al suo posto, anche.
    val target = compose.onNodeWithContentDescription("Seleziona tutto").fetchSemanticsNode().boundsInRoot
    assertTrue("«Seleziona tutto» non è a destra: ${dp(target.left)} dp su 800", target.center.x > 400f * density)
  }

  @Test fun `su un telefono stretto Seleziona tutto resta un tondo col suo nome`() {
    notes(fontScale = 2f)
    assertTrue("al 200% il tondo non ha la scritta", !captionExists("Seleziona tutto"))
    val target = compose.onNodeWithContentDescription("Seleziona tutto").fetchSemanticsNode().boundsInRoot
    assertTrue("il bersaglio è almeno il tondo da 46 dp: ${dp(target.width)}×${dp(target.height)}",
      dp(target.width) >= 45.5f && dp(target.height) >= 45.5f)
    compose.onNodeWithContentDescription("Seleziona tutto").performClick()
    advance(500)
    compose.onNodeWithContentDescription("Deseleziona tutto").assertExists()
  }

  // --- M-117 · il conteggio col testo grande -----------------------------------------------------------------------------

  @Test fun `al testo grande su un telefono il conteggio resta in barra e TalkBack lo legge intero`() {
    notes(fontScale = 2f)
    // La barra mostra almeno il numero (sta nel conteggio e in nessun'altra scritta), e l'area viva dice la frase intera.
    val shown = compose.onAllNodes(
      SemanticsMatcher("il conteggio disegnato") { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } == "1"
      },
      useUnmergedTree = true,
    ).fetchSemanticsNodes()
    assertTrue("il conteggio «1» non è in barra al 200%", shown.isNotEmpty())
    val spoken = compose.onAllNodes(
      SemanticsMatcher("la frase letta") { node ->
        (node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty() +
          node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()).contains("1 selezionato")
      },
      useUnmergedTree = true,
    ).fetchSemanticsNodes()
    assertTrue("TalkBack non ha la frase intera", spoken.isNotEmpty())
  }

  @Test fun `a testo normale il conteggio e' la frase intera`() {
    notes()
    assertTrue(compose.onAllNodesWithText("1 selezionato", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
  }
}
