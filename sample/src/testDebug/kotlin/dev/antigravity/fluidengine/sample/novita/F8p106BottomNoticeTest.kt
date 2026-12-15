package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationAction
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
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
 * F8.106 (D-90 di Alessio, M-109 di Pampa Mail) · L'avviso con «Annulla» compare **in basso**, vicino al pollice, in tutte
 * le app, senza che l'app passi niente di speciale: la radice di un'app come quelle Pampa (la pagina, la pillola delle
 * schede con un mini player sopra come Fluidify, l'host degli avvisi in alto a destra della radice come lo monta Mail) e un
 * `FluidNotification` con un'azione in linea, come lo pubblica Mail.
 *
 * Usa solo le API che c'erano già, perché giri anche sulla base (`base-r29i`): lì le prove sull'avviso in basso cadono
 * (la card sta in cima), le guardie (l'avviso senza azione in alto, la pillola e il mini player che restano toccabili,
 * «Annulla» da 48 dp e TalkBack, il dito che ferma il tempo) passano prima e dopo.
 *
 * Telefono 400 × 900 dp a densità 2; in Robolectric non ci sono barra di stato né tasti di sistema.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p106BottomNoticeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var host: FluidNotificationHostState
  private lateinit var scope: CoroutineScope
  private lateinit var root: View
  private var undone = 0
  private var played = 0

  private val pill = "f8p106-prova:pillola"
  private val mini = "f8p106-prova:mini"
  private val page = "f8p106-prova:pagina"

  // --- La radice ------------------------------------------------------------------------------------------------------

  private fun frames(ms: Int) = repeat((ms + 15) / 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  /** La radice di un'app col telefono: la lista, la pillola col mini player, e l'host degli avvisi allineato in alto. */
  private fun phone(reduced: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val motion = if (reduced) FluidMotionPolicy(0f) else LocalFluidMotionPolicy.current
        val notices = rememberFluidNotificationHostState()
        host = notices
        scope = rememberCoroutineScope()
        root = LocalView.current
        CompositionLocalProvider(LocalFluidMotionPolicy provides motion, LocalFluidNotificationHostState provides notices) {
          val tabScroll = rememberFluidFloatingTabBarScrollConnection()
          Box(Modifier.fillMaxSize().nestedScroll(tabScroll)) {
            FluidScreen(title = "Posta", modifier = Modifier.testTag(page),
              extraBottomPadding = FluidFloatingTabBarDefaults.contentInsetWithAccessory(48.dp)) {
              items(40) { index ->
                FluidListGroup { FluidListRow(title = "Messaggio ${index + 1}", subtitle = "Una riga della lista") }
              }
            }
            FluidFloatingTabBar(
              selectedTabKey = "posta",
              scrollConnection = tabScroll,
              modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = FluidFloatingTabBarDefaults.HorizontalMargin)
                .padding(bottom = FluidFloatingTabBarDefaults.BottomMargin)
                .testTag(pill),
              expandedAccessory = { modifier, _ -> MiniPlayer(modifier) },
              inlineAccessory = { modifier, _ -> MiniPlayer(modifier) },
            ) {
              tab(key = "posta", title = { Text("Posta") }, icon = { FluidIcon(FluidIcons.Inbox, null) }, onClick = {})
              tab(key = "impostazioni", title = { Text("Impostazioni") }, icon = { FluidIcon(FluidIcons.Settings, null) }, onClick = {})
            }
            FluidNotificationHost(state = notices, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    frames(600)
  }

  @Composable
  private fun MiniPlayer(modifier: Modifier) {
    Box(modifier.fillMaxWidth().height(48.dp).testTag(mini).clickable { played++ }, contentAlignment = Alignment.CenterStart) {
      Text("In riproduzione", modifier = Modifier.padding(horizontal = 16.dp))
    }
  }

  // --- Gli avvisi -----------------------------------------------------------------------------------------------------

  /** «Archiviata · Annulla», come lo pubblica Mail: titolo vuoto, un'azione in linea, niente di speciale. */
  private fun archived(id: String = "archiviata", message: String = "Archiviata", extra: List<FluidNotificationAction> = emptyList()) =
    FluidNotification(
      id = id, title = "", message = message, durationMillis = 600_000L, replaceGroup = "posta",
      inlineActions = listOf(FluidNotificationAction("Annulla") { undone++ }), actions = extra,
    )

  private fun plain(id: String = "aggiornata") =
    FluidNotification(id = id, title = "Posta", message = "Posta aggiornata", durationMillis = 600_000L)

  private fun publish(notification: FluidNotification, settle: Int = 900) {
    compose.runOnUiThread { scope.launch { host.show(notification) } }
    frames(settle)
  }

  // --- Le misure ------------------------------------------------------------------------------------------------------

  private val density get() = root.resources.displayMetrics.density
  private fun dp(px: Float) = px / density

  private val cardMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

  private fun card(): SemanticsNodeInteraction = compose.onNode(cardMatcher)
  private fun cards() = compose.onAllNodes(cardMatcher).fetchSemanticsNodes()
  private fun cardBounds(): Rect = card().fetchSemanticsNode().boundsInRoot
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
  private fun screen(): Rect = compose.onRoot().fetchSemanticsNode().boundsInRoot

  /** Il fondo della card sta sopra la pillola (col mini player), a 8 dp. */
  private fun assertAbovePill() {
    val card = cardBounds()
    val bar = bounds(pill)
    val gap = dp(bar.top - card.bottom)
    assertTrue("la card copre la pillola o il mini player: fondo a ${dp(card.bottom)} dp, pillola a ${dp(bar.top)} dp", gap >= 0f)
    assertEquals("la card non sta a 8 dp sopra la pillola: card ${dp(card.top)}–${dp(card.bottom)} dp", 8f, gap, 1f)
  }

  private fun keyboard(heightDp: Float) {
    compose.runOnUiThread {
      val px = (heightDp * density).toInt()
      ViewCompat.dispatchApplyWindowInsets(
        root,
        WindowInsetsCompat.Builder()
          .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
          .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
          .build(),
      )
    }
    frames(400)
  }

  // --- Le prove che cadono sulla base ---------------------------------------------------------------------------------

  @Test fun `l'avviso con Annulla compare in basso, sopra la pillola e il mini player`() {
    phone()
    publish(archived())
    val card = cardBounds()
    assertTrue("la card con «Annulla» sta in alto: ${dp(card.top)}–${dp(card.bottom)} dp su ${dp(screen().height)}",
      card.top > screen().height / 2f)
    assertAbovePill()
  }

  @Test fun `l'avviso con Annulla sta 8 dp sopra la tastiera`() {
    phone()
    publish(archived())
    keyboard(320f)
    val card = cardBounds()
    val keyboardTop = screen().bottom - 320f * density
    assertEquals("la card non sta sopra la tastiera: fondo a ${dp(card.bottom)} dp, tastiera da ${dp(keyboardTop)} dp",
      8f, dp(keyboardTop - card.bottom), 1f)
  }

  @Test fun `scorrendo la lista sotto, la pillola si piega e l'avviso la segue senza coprirla`() {
    phone()
    publish(archived())
    val before = cardBounds()
    compose.onNodeWithTag(page).performTouchInput {
      down(Offset(centerX, centerY))
      repeat(20) { moveBy(Offset(0f, -30f)) }
      up()
    }
    frames(1200)
    val after = cardBounds()
    assertTrue("la card non è più in basso dopo lo scorrimento: ${dp(after.top)} dp", after.top > screen().height / 2f)
    assertAbovePill()
    assertTrue("la card non ha seguito la pillola che si è piegata: prima ${dp(before.bottom)}, dopo ${dp(after.bottom)} dp",
      after.bottom >= before.bottom - 0.5f)
  }

  @Test fun `spinto in giù l'avviso in basso se ne va`() {
    phone()
    publish(archived())
    compose.onNodeWithText("Archiviata").performTouchInput {
      down(center)
      repeat(10) { moveBy(Offset(0f, 14f)) }
      up()
    }
    frames(1200)
    assertTrue("l'avviso è ancora in scena", cards().isEmpty())
    assertEquals("spingerlo via non è «Annulla»", 0, undone)
  }

  @Test fun `tirato in su l'avviso in basso si apre e mostra le azioni`() {
    phone()
    publish(archived(extra = listOf(FluidNotificationAction("Apri") {})))
    assertTrue(compose.onAllNodesWithText("Apri").fetchSemanticsNodes().isEmpty())
    compose.onNodeWithText("Archiviata").performTouchInput {
      down(center)
      repeat(14) { moveBy(Offset(0f, -14f)) }
      up()
    }
    frames(1200)
    assertTrue("tirato su l'avviso non si è aperto", compose.onAllNodesWithText("Apri").fetchSemanticsNodes().isNotEmpty())
    assertAbovePill()
  }

  @Test fun `togliere l'Annulla scaduto non sposta l'avviso`() {
    phone()
    publish(archived())
    compose.runOnUiThread { host.updateCurrent(archived().copy(inlineActions = emptyList())) }
    frames(600)
    assertTrue("l'Annulla scaduto non è stato tolto", compose.onAllNodesWithText("Annulla").fetchSemanticsNodes().isEmpty())
    assertTrue("senza più l'azione l'avviso è saltato in alto: ${dp(cardBounds().top)} dp", cardBounds().top > screen().height / 2f)
    assertAbovePill()
  }

  @Test fun `due archiviazioni di fila, la seconda prende il posto della prima in basso`() {
    phone()
    publish(archived())
    publish(archived(id = "seconda", message = "Archiviate 2"))
    assertEquals("due card in scena", 1, cards().size)
    compose.onNodeWithText("Archiviate 2").assertExists()
    assertTrue("la seconda non è in basso", cardBounds().top > screen().height / 2f)
    assertAbovePill()
  }

  @Test fun `col movimento ridotto l'avviso compare al suo posto senza viaggio`() {
    phone(reduced = true)
    publish(archived(), settle = 48)
    val first = cardBounds()
    frames(900)
    val rest = cardBounds()
    assertTrue("la card non è in basso: ${dp(rest.top)} dp", rest.top > screen().height / 2f)
    assertEquals("la card ha viaggiato: ${dp(first.top)} → ${dp(rest.top)} dp", rest.top, first.top, 0.5f)
  }

  @Config(qualifiers = "it-w900dp-h400dp-xhdpi")
  @Test fun `col telefono in orizzontale l'avviso sta in basso dentro lo schermo`() {
    phone()
    publish(archived())
    val card = cardBounds()
    assertTrue("la card esce dallo schermo: ${dp(card.top)}–${dp(card.bottom)} dp", card.top >= 0f && card.bottom <= screen().bottom)
    assertTrue("la card non è in basso: fondo a ${dp(card.bottom)} dp su ${dp(screen().height)}", card.bottom > screen().height / 2f)
    assertTrue("la card copre la pillola", card.bottom <= bounds(pill).top)
  }

  // --- Le guardie: passano sulla base e dopo --------------------------------------------------------------------------

  /**
   * R39 · M-171 (Pampa Mail): l'avviso senza azione resta in alto, ma sotto la riga dei tasti della barra (46 dp), non
   * sopra Indietro e le azioni: 8 dp sotto quella riga invece che 8 dp sotto la barra di stato.
   */
  private val plainTop = 8f + FluidScreenDefaults.ControlRowHeight.value

  @Test fun `l'avviso senza azione resta in alto dov'era`() {
    phone()
    publish(plain())
    val card = cardBounds()
    assertEquals("l'avviso senza azione non è più in cima: ${dp(card.top)} dp", plainTop, dp(card.top), 0.6f)
  }

  @Test fun `dopo l'avviso con Annulla, quello senza azione torna in alto`() {
    phone()
    publish(archived())
    publish(plain(), settle = 48)
    compose.runOnUiThread { host.dismissCurrent() }
    frames(1500)
    compose.onNodeWithText("Posta aggiornata").assertExists()
    assertEquals("il secondo avviso non è in cima: ${dp(cardBounds().top)} dp", plainTop, dp(cardBounds().top), 0.6f)
  }

  @Test fun `la pillola e il mini player restano scoperti e toccabili`() {
    phone()
    publish(archived())
    val card = cardBounds()
    assertFalse("la card copre la pillola", card.overlaps(bounds(pill)))
    compose.onNodeWithTag(mini).performClick()
    frames(200)
    assertEquals("il mini player non ha preso il tocco", 1, played)
    assertEquals("toccare il mini player ha toccato «Annulla»", 0, undone)
  }

  @Test fun `Annulla misura almeno 48 dp, risponde e TalkBack lo annuncia`() {
    phone()
    publish(archived())
    val undo = compose.onNodeWithText("Annulla")
    val target = undo.fetchSemanticsNode()
    assertTrue("«Annulla» è più basso di 48 dp: ${dp(target.boundsInRoot.height)}", dp(target.boundsInRoot.height) >= 47.5f)
    val config = card().fetchSemanticsNode().config
    assertEquals(LiveRegionMode.Polite, config.getOrNull(SemanticsProperties.LiveRegion))
    val custom = config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
    assertTrue("TalkBack non trova «Annulla» fra le azioni: $custom", "Annulla" in custom)
    undo.performClick()
    frames(900)
    assertEquals(1, undone)
    assertTrue("dopo «Annulla» l'avviso è rimasto", cards().isEmpty())
  }

  @Test fun `un dito fermo sopra non lo fa scadere`() {
    phone()
    publish(archived().copy(durationMillis = 2_000L))
    compose.onNodeWithText("Archiviata").performTouchInput { down(center) }
    frames(5_000)
    assertEquals("l'avviso è scaduto sotto il dito", 1, cards().size)
    compose.onNodeWithText("Archiviata").performTouchInput { up() }
    frames(600)
    assertEquals("l'avviso è sparito appena lasciato", 1, cards().size)
    frames(3_000)
    assertTrue("l'avviso non scade più", cards().isEmpty())
  }

  // --- Il tablet con la barra laterale --------------------------------------------------------------------------------

  @Config(qualifiers = "it-w1280dp-h800dp-mdpi")
  @Test fun `sul tablet con la barra laterale l'avviso sta in basso nella colonna del contenuto`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        host = notices
        scope = rememberCoroutineScope()
        root = LocalView.current
        CompositionLocalProvider(LocalFluidNotificationHostState provides notices) {
          Box(Modifier.fillMaxSize()) {
            FluidAdaptiveNavigation(
              items = listOf(
                FluidTabItem("posta", "Posta", FluidIcons.Inbox),
                FluidTabItem("impostazioni", "Impostazioni", FluidIcons.Settings),
              ),
              selectedRoute = "posta",
              onSelect = {},
              options = FluidAdaptiveNavigationOptions(
                sidebar = FluidNavigationSidebar(
                  groups = listOf(FluidSidebarGroup("Caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox)))),
                  selectedKey = "tutte",
                ),
              ),
            ) { _ ->
              Box(Modifier.fillMaxSize().testTag(page)) {
                Box(Modifier.align(Alignment.TopCenter).width(760.dp).fillMaxSize().testTag("lista-tablet"))
              }
            }
            FluidNotificationHost(state = notices, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    frames(800)
    publish(archived())
    val card = cardBounds()
    val column = bounds(page)
    assertTrue("la card non è in basso: ${card.top}–${card.bottom} su ${screen().height}", card.top > screen().height / 2f)
    assertTrue("la card passa sopra la barra laterale: da ${card.left}, la colonna da ${column.left}", card.left >= column.left)
    assertTrue("la card non è al centro della colonna: ${card.center.x} contro ${column.center.x}",
      abs(card.center.x - column.center.x) <= 2f)
    val list = bounds("lista-tablet")
    assertTrue("il pannello deve essere più largo della lista da 760 dp", column.width > list.width)
    assertEquals("larghezza della card sul tablet in dp (mdpi)", 560f, card.width, 1f)
    assertTrue("card ${card.left}–${card.right} oltre la lista ${list.left}–${list.right}",
      card.left >= list.left && card.right <= list.right)

    compose.runOnIdle { host.dismissCurrent() }
    frames(900)
    publish(plain())
    val banner = cardBounds()
    assertTrue("il banner resta nella met? alta: $banner", banner.bottom < screen().height / 2f)
    assertTrue("il banner resta fuori dalla barra laterale: $banner, $column", banner.left >= column.left)
    assertEquals("centro della colonna", column.center.x, banner.center.x, 1f)
    assertEquals("larghezza massima del banner", 560f, banner.width, 1f)
  }

  @Test fun `l'avviso non incontra il mini player in ingresso e in uscita`() {
    phone()
    publish(archived(), settle = 0)
    var visibleFrames = 0
    repeat(24) {
      frames(16)
      cards().firstOrNull()?.let { card ->
        visibleFrames++
        val bottom = card.boundsInRoot.bottom
        assertTrue("fotogramma $it: avviso fino a $bottom, barra da " + bounds(pill).top,
          bottom <= bounds(pill).top + 0.5f)
      }
    }
    assertTrue("l'arrivo deve essere campionato", visibleFrames > 0)
    assertAbovePill()

    fun labelBottom() = compose.onAllNodes(hasText("Archiviata"), useUnmergedTree = true)
      .fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.bottom
    val steady = checkNotNull(labelBottom())
    val gap = bounds(pill).top - cardBounds().bottom
    compose.runOnIdle { host.dismissCurrent() }
    var exitFrames = 0
    repeat(24) {
      frames(16)
      labelBottom()?.let { bottom ->
        exitFrames++
        assertTrue("fotogramma d'uscita $it: spostamento " + (bottom - steady) + " px, margine $gap px",
          bottom - steady <= gap + 0.5f)
      }
    }
    assertTrue("l'uscita deve essere campionata", exitFrames > 0)
  }
}
