package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidPaneSizes
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabBadge
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.81 (M-97, D-84 di Pampa Mail) · La barra laterale che unisce le zone e le cartelle, sul tablet (1280 × 800 dp, densità
 * 1: un px è un dp). Aperta accanto alla posta in largo, ripiegata in icone con un messaggio aperto accanto alla lista, il
 * passaggio fotogramma per fotogramma (le larghezze cambiano insieme, la lista non salta), l'apertura a mano sopra la
 * pagina e i modi di richiuderla, le soglie, il testo grande, TalkBack, il movimento ridotto, e il telefono che non cambia.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class F8p81NavigationSidebarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var width by mutableStateOf(1280.dp)
  private var route by mutableStateOf("posta")
  private var folder by mutableStateOf("tutte")
  private var open by mutableStateOf<String?>(null)
  private var withSidebar by mutableStateOf(true)
  private var writes = 0

  private val work = Color(0xFFE0782B)
  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum, badge = FluidTabBadge.Dot),
  )
  private val groups = listOf(
    FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
    FluidSidebarGroup(
      "Lavoro",
      listOf(
        FluidSidebarItem("lavoro", "Posta in arrivo", FluidIcons.Inbox, tint = work, detail = "8"),
        FluidSidebarItem("lungo", "Notizie della settimana dal circolo di lettura", FluidIcons.Folder, tint = work),
      ),
      color = work,
    ),
  )
  private val sizes = FluidListDetailSizes(listMin = 320.dp)
    .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail)

  private fun show(start: Dp, fontScale: Float = 1f, reduced: Boolean = false) {
    width = start
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val density = LocalDensity.current
        val motion = if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
        CompositionLocalProvider(
          LocalDensity provides Density(density.density, fontScale),
          LocalFluidMotionPolicy provides motion,
        ) {
          Box(Modifier.width(width).fillMaxHeight()) {
            FluidAdaptiveNavigation(
              zones, route, { route = it.route },
              options = FluidAdaptiveNavigationOptions(
                primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { writes++ },
                sidebar = if (withSidebar) {
                  FluidNavigationSidebar(groups, folder, { folder = it.key }, collapsed = open != null, title = "Cartelle")
                } else {
                  null
                },
              ),
            ) {
              FluidListDetailScaffold(
                ambient = null,
                showDetail = open != null,
                sizes = sizes,
                list = { twoPane ->
                  FluidScreen(
                    title = if (twoPane) "Posta in arrivo" else "Posta stretta",
                    modifier = Modifier.testTag("lista").onGloballyPositioned { listPlace = it.boundsInRoot() },
                  ) {
                    items(40) { Text("Riga $it", Modifier.height(56.dp).testTag("riga-$it")) }
                  }
                },
                detail = { Box(Modifier.fillMaxSize().testTag("messaggio")) { Text("Messaggio") } },
              )
            }
          }
        }
      }
    }
    settle()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun settle(ms: Int = 1_200) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    repeat((ms + 15) / 16) { frame() }
    compose.waitForIdle()
  }

  /** I riquadri in dp (densità 1). */
  private fun box(tag: String): Rect? =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  private fun panel() = box("fluid-sidebar")!!
  // F8.87b: sotto la barra aperta a mano la pagina non è più nell'albero di TalkBack: il posto si legge dal layout.
  private var listPlace: Rect? = null
  private fun list() = box("lista") ?: listPlace!!
  private fun toggle() = compose.onNodeWithTag("fluid-sidebar-toggle")
  private fun has(tag: String) = box(tag) != null

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> =
    compose.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()

  /**
   * La lista è nascosta a TalkBack: lei o un suo antenato hanno `hideFromAccessibility`, o (F8.87b) non c'è più nell'albero
   * perché la pagina velata toglie i discendenti.
   */
  private fun listHidden(): Boolean {
    var node: SemanticsNode? = nodes(hasTestTag("lista")).firstOrNull() ?: return true
    while (node != null) {
      if (node.config.contains(SemanticsProperties.HideFromAccessibility)) return true
      node = node.parent
    }
    return false
  }

  private fun state(expected: String) =
    toggle().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))

  @Test fun `aperta accanto alla posta in largo, ripiegata in icone con un messaggio aperto`() {
    show(1280.dp)
    // Aperta: il vetro da 280 dp al margine, la lista larga dopo la colonna da 304, le cartelle, nessun dettaglio.
    assertEquals(12f, panel().left, .5f)
    assertEquals(280f, panel().width, .5f)
    assertEquals(304f, list().left, .5f)
    assertEquals(1280f - 304f, list().width, .5f)
    assertTrue(has("fluid-sidebar-sections"))
    assertTrue(!has("messaggio"))
    state("Aperta")

    open = "Invito a cena"
    settle()
    // Ripiegata: il vetro del rail, la lista della sua misura (40% di 1168, fra 320 e 500), il messaggio accanto.
    assertEquals(84f, panel().width, .5f)
    assertEquals(112f, list().left, .5f)
    assertEquals(467f, list().width, 1f)
    assertEquals(list().right, box("messaggio")!!.left, 1f)
    assertEquals(1280f, box("messaggio")!!.right, 1f)
    assertTrue(!has("fluid-sidebar-sections"))
    state("Ripiegata")
    // La lista è sempre quella a due pannelli: non è passata dalla pagina stretta.
    assertTrue(nodes(hasText("Posta stretta")).isEmpty())

    open = null
    settle()
    assertEquals(280f, panel().width, .5f)
    assertEquals(304f, list().left, .5f)
    assertTrue(!has("messaggio"))
  }

  /** Un fotogramma del passaggio: il vetro, la lista, il messaggio (se c'è) e la prima riga. */
  private class Shot(val panel: Rect, val list: Rect, val detail: Rect?, val row: Rect)

  private fun shots(count: Int): List<Shot> = List(count) {
    frame()
    Shot(panel(), list(), box("messaggio"), box("riga-0")!!)
  }

  private fun checkTogether(shots: List<Shot>, label: String) {
    val row = shots.first().row.top
    shots.forEachIndexed { i, s ->
      // La lista comincia sempre dopo il vetro, col margine della colonna (16 dp ripiegata, 12 aperta): mai sotto.
      val gap = s.list.left - s.panel.right
      // (16 - 4 × apertura, più l'arrotondamento al pixel dei due bordi.)
      assertTrue("$label, fotogramma $i: fra vetro e lista $gap dp", gap in 10.5f..17.5f)
      // Il messaggio comincia dove la lista finisce, in ogni fotogramma.
      if (s.detail != null) assertEquals("$label, fotogramma $i: bordo fra lista e messaggio", s.list.right, s.detail.left, 1f)
      // La lista non salta: la prima riga resta alla sua altezza (stessa lista, stesso scorrimento).
      assertEquals("$label, fotogramma $i: la prima riga", row, s.row.top, 1f)
    }
    for (i in 1 until shots.size) {
      val a = shots[i - 1]
      val b = shots[i]
      assertTrue("$label, fotogramma $i: il bordo della lista salta", abs(b.list.left - a.list.left) <= 192f * .2f)
      assertTrue("$label, fotogramma $i: la lista cambia larghezza di colpo", abs(b.list.width - a.list.width) <= 509f * .2f)
      assertTrue("$label, fotogramma $i: il vetro salta", abs(b.panel.width - a.panel.width) <= 196f * .2f)
    }
  }

  @Test fun `il passaggio fotogramma per fotogramma, con le larghezze che cambiano insieme`() {
    show(1280.dp)
    open = "Invito a cena"
    val closing = shots(50)
    checkTogether(closing, "ripiega")
    // Il vetro si stringe senza tornare indietro, e ci sono fotogrammi a metà strada: è un movimento, non uno scatto.
    for (i in 1 until closing.size) assertTrue(closing[i].panel.width <= closing[i - 1].panel.width + .5f)
    assertTrue(closing.count { it.panel.width in 100f..264f } >= 8)
    assertTrue(closing.any { it.panel.width in 160f..200f })
    // Il messaggio entra della sua misura d'arrivo dal bordo destro (non va a capo di nuovo a ogni fotogramma).
    val widths = closing.mapNotNull { it.detail?.width }
    assertTrue(widths.isNotEmpty())
    widths.forEach { assertEquals(1168f - 467f, it, 1.5f) }
    assertEquals(84f, closing.last().panel.width, .5f)

    open = null
    val opening = shots(50)
    checkTogether(opening, "apre")
    for (i in 1 until opening.size) assertTrue(opening[i].panel.width >= opening[i - 1].panel.width - .5f)
    assertTrue(opening.count { it.panel.width in 100f..264f } >= 8)
    assertEquals(280f, opening.last().panel.width, .5f)
    settle()
    assertTrue(!has("messaggio"))
  }

  @Test fun `ripiegata si apre a mano sopra la pagina e si richiude dopo una scelta, fuori, con Indietro, Esc e TalkBack`() {
    show(1280.dp)
    open = "Invito a cena"
    settle()
    val left = list().left

    fun openByHand() {
      toggle().performClick()
      settle()
      assertEquals(280f, panel().width, .5f)
      // Sopra la pagina: la lista non si sposta, è velata e TalkBack non ci cammina.
      assertEquals(left, list().left, .5f)
      assertTrue(listHidden())
      assertTrue(nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Cartelle")).isNotEmpty())
      assertTrue(has("fluid-sidebar-sections"))
      state("Aperta")
    }

    fun closed() {
      settle()
      assertEquals(84f, panel().width, .5f)
      assertEquals(left, list().left, .5f)
      assertTrue(!listHidden())
      assertEquals("Invito a cena", open)
      state("Ripiegata")
    }

    // Una cartella scelta: la sceglie e si richiude.
    openByHand()
    compose.onNodeWithTag("fluid-sidebar-section-lavoro").performClick()
    closed()
    assertEquals("lavoro", folder)

    // Un tocco fuori, sulla pagina velata.
    openByHand()
    compose.onRoot().performTouchInput { click(Offset(1000f, 400f)) }
    closed()

    // Indietro di sistema.
    openByHand()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    closed()

    // L'azione «chiudi» di TalkBack.
    openByHand()
    compose.onNodeWithTag("fluid-sidebar").performSemanticsAction(SemanticsActions.Dismiss)
    closed()

    // Esc dalla tastiera: aperta a mano, il fuoco è già nella barra (non serve toccarla prima).
    openByHand()
    compose.onNodeWithTag("fluid-sidebar").performKeyInput { pressKey(Key.Escape) }
    closed()

    // Il ☰ di nuovo, e l'azione primaria: fa la sua cosa e la richiude.
    openByHand()
    toggle().performClick()
    closed()
    openByHand()
    compose.onNodeWithContentDescription("Scrivi").performClick()
    closed()
    assertEquals(1, writes)
  }

  @Test fun `aperta accanto alla pagina il tasto la ripiega a mano, e torna come la vuole l'app`() {
    show(1280.dp)
    toggle().performClick()
    settle()
    assertEquals(84f, panel().width, .5f)
    assertEquals(112f, list().left, .5f)
    toggle().performClick()
    settle()
    assertEquals(280f, panel().width, .5f)
    assertEquals(304f, list().left, .5f)
    // Ripiegata a mano, poi l'app apre e chiude un messaggio: la barra torna aperta, come la vuole l'app.
    toggle().performClick()
    settle()
    open = "Invito a cena"
    settle()
    open = null
    settle()
    assertEquals(280f, panel().width, .5f)
  }

  @Test fun `le soglie - pillola sotto i 600 dp, barra ripiegata fino a 839, aperta da 840`() {
    show(1280.dp)
    assertEquals(280f, panel().width, .5f)
    width = 840.dp
    settle()
    assertEquals(280f, panel().width, .5f)
    // Sotto gli 840 la barra non sta aperta accanto alla pagina: ripiegata, subito (la finestra che cambia non anima).
    width = 839.dp
    frame()
    frame()
    assertEquals(84f, panel().width, .5f)
    assertEquals(112f, list().left, .5f)
    state("Ripiegata")
    // Lì si apre a mano sopra la pagina; una finestra che torna larga la mette accanto e chiude quella a mano.
    toggle().performClick()
    settle()
    assertEquals(280f, panel().width, .5f)
    assertEquals(112f, list().left, .5f)
    width = 1000.dp
    settle()
    assertEquals(280f, panel().width, .5f)
    assertEquals(304f, list().left, .5f)
    assertTrue(!listHidden())
    width = 600.dp
    settle()
    assertEquals(84f, panel().width, .5f)
    // Sotto i 600 dp la pillola, e la lista da telefono.
    width = 599.dp
    settle()
    assertTrue(!has("fluid-sidebar"))
    assertTrue(nodes(hasText("Posta stretta")).isNotEmpty())
    assertTrue(nodes(hasContentDescription("Scrivi")).isNotEmpty())
  }

  private fun layoutOf(text: String): TextLayoutResult {
    val node = nodes(hasText(text)).first { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }
    val results = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.first()
  }

  @Test fun `col testo al 200 per cento i nomi vanno a capo a parola intera e la barra scorre`() {
    show(1280.dp, fontScale = 2f)
    val long = "Notizie della settimana dal circolo di lettura"
    compose.onNodeWithTag("fluid-sidebar-section-lungo").performScrollTo()
    settle(300)
    val layout = layoutOf(long)
    assertTrue("va a capo: ${layout.lineCount} righe", layout.lineCount >= 2)
    for (line in 0 until layout.lineCount - 1) {
      val end = layout.getLineEnd(line, visibleEnd = true)
      assertTrue("riga $line spezzata a metà parola: «${long.substring(0, end)}|»", end >= long.length || long[end] == ' ' || long[end - 1] == ' ')
    }
    // Le zone: «Raccolte» su una riga, mai spezzata.
    assertEquals(1, layoutOf("Raccolte").lineCount)
    // Le righe sono bersagli da 48 dp almeno, e si toccano dopo lo scorrimento.
    nodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).forEach {
      assertTrue(it.boundsInRoot.height >= 47.5f)
    }
    compose.onNodeWithTag("fluid-sidebar-section-lungo").performClick()
    settle(300)
    assertEquals("lungo", folder)
  }

  @Test fun `TalkBack - zone come schede, cartelle come elementi di lista, lo stato detto dal tasto`() {
    show(1280.dp)
    compose.onNodeWithTag("top_level_posta")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
    compose.onNodeWithTag("top_level_chat")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Selected, false))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Novità"))
    toggle()
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Barra laterale")))
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse))
    state("Aperta")
    val list = compose.onNodeWithTag("fluid-sidebar-sections").fetchSemanticsNode()
    assertEquals(3, list.config[SemanticsProperties.CollectionInfo].rowCount)
    val tutte = compose.onNodeWithTag("fluid-sidebar-section-tutte").fetchSemanticsNode()
    assertEquals(0, tutte.config[SemanticsProperties.CollectionItemInfo].rowIndex)
    assertEquals(true, tutte.config[SemanticsProperties.Selected])
    val lavoro = compose.onNodeWithTag("fluid-sidebar-section-lavoro").fetchSemanticsNode()
    assertEquals(1, lavoro.config[SemanticsProperties.CollectionItemInfo].rowIndex)
    assertEquals(false, lavoro.config[SemanticsProperties.Selected])
    val headings = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes()
      .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
    assertTrue(headings.toString(), "TUTTE LE CASELLE" in headings && "LAVORO" in headings)

    open = "Invito a cena"
    settle()
    state("Ripiegata")
    toggle().assert(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand))
    assertTrue(!has("fluid-sidebar-sections"))
    // Ripiegata, le zone ci sono ancora per TalkBack (col loro nome), e grandi quanto il vetro: il riquadro non esce.
    for (zone in listOf("posta", "raccolte", "chat")) {
      val node = compose.onNodeWithTag("top_level_$zone").fetchSemanticsNode()
      assertTrue("$zone: ${node.boundsInRoot}", node.boundsInRoot.right <= panel().right + .5f)
    }
    assertTrue(nodes(hasText("Raccolte")).isNotEmpty())
    // «Espandi» di TalkBack la apre a mano sopra la pagina; «chiudi» la richiude.
    toggle().performSemanticsAction(SemanticsActions.Expand)
    settle()
    assertTrue(nodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Cartelle")).isNotEmpty())
    compose.onNodeWithTag("fluid-sidebar").performSemanticsAction(SemanticsActions.Dismiss)
    settle()
    assertEquals(84f, panel().width, .5f)
  }

  @Test fun `col movimento ridotto i due stati cambiano in un fotogramma`() {
    show(1280.dp, reduced = true)
    open = "Invito a cena"
    frame()
    frame()
    assertEquals(84f, panel().width, .5f)
    assertEquals(112f, list().left, .5f)
    assertEquals(467f, list().width, 1f)
    assertEquals(list().right, box("messaggio")!!.left, 1f)
    toggle().performClick()
    frame()
    frame()
    assertEquals(280f, panel().width, .5f)
    open = null
    frame()
    frame()
    assertEquals(280f, panel().width, .5f)
    assertEquals(304f, list().left, .5f)
    assertNull(box("messaggio"))
  }

  @Test fun `sul telefono non cambia niente - la pillola e la pagina sono quelle di prima`() {
    show(411.dp)
    assertTrue(!has("fluid-sidebar"))
    fun picture(): List<Rect> = (
      nodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)) + nodes(hasContentDescription("Scrivi")) +
        nodes(hasTestTag("lista"))
      ).map { it.boundsInRoot }
    val withBar = picture()
    assertTrue(withBar.size >= 4)
    withSidebar = false
    settle()
    val withoutBar = picture()
    assertEquals(withoutBar, withBar)
    assertTrue(nodes(hasText("Posta stretta")).isNotEmpty())
    // Anche col messaggio aperto: la barra non c'è, la lista è la pagina del telefono.
    withSidebar = true
    open = "Invito a cena"
    settle()
    assertTrue(!has("fluid-sidebar"))
    assertTrue(!has("messaggio"))
  }
}
