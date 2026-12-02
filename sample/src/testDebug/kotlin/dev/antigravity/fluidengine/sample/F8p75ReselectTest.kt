package dev.antigravity.fluidengine.sample

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.75 (richiesta E-51 di Pampa Archive) · Il secondo tocco **vero** sulla scheda già scelta della pillola chiama
 * `onReselect`, come su iPhone, dove toccare la scheda scelta riporta alla radice della sua pila.
 *
 * Il difetto, sopra la R19 (`base-r19i`): sulla scheda scelta sta la bolla, che è una sorella della fila delle schede
 * disegnata sopra di lei e ha i suoi gesti (la luce del dito e la presa della 3.x). Un tocco lì lo prende la bolla, e il
 * `clickable` della scheda sotto non lo riceve mai: la bolla si gonfia e si posa, e `onReselect` non parte. Con l'azione
 * di TalkBack (il nodo della scheda) arriva, e il rail del tablet non ha bolla. Sul telefono arrivava solo per caso: se il
 * dito tremava di un pixel, il rilascio della presa «navigava» alla scheda stessa.
 *
 * Il tocco è vero: eventi del dito mandati alla vista ([MaterialFinger]), giù e su nello stesso punto, come un dito che
 * non trema. Telefono di Pampa Archive (411 × 891 dp). Tre forme: la barra a elenco diretta, la navigazione adattiva, la
 * navigazione adattiva con le pagine in [FluidTabPages] e la ricerca nel tondo (il guscio di Archive). E quello che non
 * deve cambiare: il tocco di un'altra scheda, il trascinamento della bolla, la presa lunga senza spostamento.
 *
 * **F8.75b** (scelta di Alessio del 2/12, per Archive): la scheda **ripiegata** riapre la barra e basta, come la barra
 * ridotta di iOS 26: niente `onReselect` (forma a elenco e navigazione adattiva) e niente `onClick` (forma a DSL). Fino
 * alla F8.75 lo chiamava, e in Sfoglia, dentro una cartella, riaprire la barra dopo aver scorso riportava all'inizio. Nella
 * ricerca la scheda raccolta nel tondo invece sceglie ancora: è l'uscita dalla ricerca.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class F8p75ReselectTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private lateinit var connection: FluidFloatingTabBarScrollConnection
  private var route by mutableStateOf("recenti")

  private val selects = ArrayList<String>()
  private val reselects = ArrayList<String>()

  /** Cosa ha suonato la barra. */
  private class Haptics : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Composition
    val played = ArrayList<FluidHapticEvent>()
    override fun play(event: FluidHapticEvent) {
      played += event
    }
  }

  private val haptics = Haptics()

  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("impostazioni", "Impostazioni", FluidIcons.Settings),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun select(item: FluidTabItem) {
    selects += item.route
    route = item.route
  }

  private fun reselect(item: FluidTabItem) {
    reselects += item.route
  }

  @Composable
  private fun Page(title: String, color: Color) {
    FluidScreen(title = title) {
      item(key = "pieno") { Box(Modifier.fillMaxWidth().height(3_000.dp).background(color)) }
    }
  }

  private fun colorOf(key: String) = when (key) {
    "recenti" -> Color(0xFFE53935)
    "sfoglia" -> Color(0xFF1E5BD8)
    else -> Color(0xFF2E9E44)
  }

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Liquid, LocalFluidHaptics provides haptics) {
          content()
        }
      }
    }
    advance(1_000)
    finger = MaterialFinger(view)
  }

  /** La barra a elenco, diretta: una pagina piena e la pillola in basso, col fondale della pagina. */
  private fun bar() = show {
    val backdrop = rememberGlassBackdrop()
    val scroll = rememberFluidFloatingTabBarScrollConnection()
    connection = scroll
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().nestedScroll(scroll)) { Page(items.first { it.route == route }.label, colorOf(route)) }
      FluidFloatingTabBar(
        items = items,
        selectedRoute = route,
        onSelect = ::select,
        scrollConnection = scroll,
        backdrop = backdrop,
        modifier = Modifier.align(Alignment.BottomCenter).padding(
          horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
          vertical = FluidFloatingTabBarDefaults.BottomMargin,
        ),
        onReselect = ::reselect,
      )
    }
  }

  /** La barra a DSL (F8.75b): le stesse schede, ognuna col suo `onClick`, che qui conta le chiamate. */
  private fun dslBar() = show {
    val backdrop = rememberGlassBackdrop()
    val scroll = rememberFluidFloatingTabBarScrollConnection()
    connection = scroll
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().nestedScroll(scroll)) { Page(items.first { it.route == route }.label, colorOf(route)) }
      FluidFloatingTabBar(
        selectedTabKey = route,
        scrollConnection = scroll,
        backdrop = backdrop,
        modifier = Modifier.align(Alignment.BottomCenter).padding(
          horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
          vertical = FluidFloatingTabBarDefaults.BottomMargin,
        ),
      ) {
        items.forEach { item ->
          tab(
            key = item.route,
            title = { Text(item.label) },
            icon = { FluidIcon(item.icon, contentDescription = null) },
            onClick = { if (item.route == route) reselect(item) else select(item) },
          )
        }
      }
    }
  }

  /** Quanti nodi dicono [text]: ripiegata, la pillola mostra solo la scheda scelta e le altre escono dall'albero. */
  private fun shownCount(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

  /** Il dito scorre la pagina in giù (verso l'alto) di 300 dp, come chi legge: la pillola si ripiega. */
  private fun scrollPage() {
    val density = view.resources.displayMetrics.density
    val from = Offset(view.width / 2f, view.height * 0.6f)
    val to = Offset(from.x, from.y - 300f * density)
    finger.down(from)
    frame()
    for (i in 1..12) {
      finger.move(lerp(from, to, i / 12f))
      frame()
    }
    finger.up(to)
    advance(1_200)
  }

  /** La navigazione adattiva al telefono: la pillola, con [pages] le pagine vive e la ricerca nel tondo (Archive). */
  private fun adaptive(pages: Boolean) = show {
    if (!pages) {
      FluidAdaptiveNavigation(items, route, ::select, onReselect = ::reselect) {
        Page(items.first { it.route == route }.label, colorOf(route))
      }
    } else {
      val all = items + FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search)
      FluidAdaptiveNavigation(
        items = all,
        selectedRoute = route,
        onSelect = ::select,
        onReselect = ::reselect,
        searchActivation = FluidTabSearchActivation.SearchTabSelection,
        searchBarContent = { field -> FluidSearchField("", {}, field, placeholder = "Cerca", autoFocus = false) },
      ) {
        FluidTabPages(selected = route) { key -> Page(all.first { it.route == key }.label, colorOf(key)) }
      }
    }
  }

  /** Il centro della scheda [label] nella banda in basso (150 dp): il nodo della scheda, che è il `clickable`. */
  private fun tab(label: String): Offset {
    val band = view.height - 150f * view.resources.displayMetrics.density
    return compose.onAllNodes(hasText(label) and hasClickAction()).fetchSemanticsNodes()
      .map { it.boundsInRoot }.first { it.width > 0f && it.top >= band }.center
  }

  /** Un tocco vero: giù, un fotogramma, su nello stesso punto. Poi la barra finisce di muoversi. */
  private fun tap(at: Offset, hold: Long = 16) {
    finger.down(at)
    advance(hold)
    finger.up(at)
    advance(600)
  }

  private fun clear() {
    selects.clear()
    reselects.clear()
    haptics.played.clear()
  }

  /** La consegna di E-51: il tocco sulla scheda scelta è un `onReselect`, uno solo, con il colpo del tocco di una scheda. */
  private fun assertReselect(case: String, label: String, route: String) {
    clear()
    tap(tab(label))
    assertEquals("$case: il secondo tocco vero su «$label» chiama onReselect una volta", listOf(route), reselects)
    assertEquals("$case: e non sceglie niente", emptyList<String>(), selects)
    assertEquals("$case: la scheda resta $route", route, this.route)
    assertEquals("$case: con il colpo del tocco di una scheda, uno", 1, haptics.played.count { it == FluidHapticEvent.Tap })
  }

  @Test fun `barra a elenco - il secondo tocco vero sulla scheda scelta chiama onReselect`() {
    bar()
    assertReselect("barra a elenco, prima scheda", "Recenti", "recenti")
    // Scelta un'altra scheda col tocco della 3.x (la bolla viaggia, la scelta arriva quando si posa), il secondo tocco
    // su di lei è di nuovo un onReselect.
    clear()
    tap(tab("Sfoglia"))
    assertEquals("il tocco su un'altra scheda la sceglie", listOf("sfoglia"), selects)
    assertEquals("e non è un onReselect", emptyList<String>(), reselects)
    assertReselect("barra a elenco, dopo un cambio", "Sfoglia", "sfoglia")
  }

  @Test fun `navigazione adattiva - il secondo tocco vero sulla scheda scelta chiama onReselect`() {
    adaptive(pages = false)
    assertReselect("navigazione adattiva", "Recenti", "recenti")
  }

  @Test fun `navigazione adattiva con FluidTabPages e la ricerca - Recenti, Sfoglia e di nuovo Sfoglia`() {
    adaptive(pages = true)
    assertReselect("guscio di Archive", "Recenti", "recenti")
    clear()
    tap(tab("Sfoglia"))
    assertEquals(listOf("sfoglia"), selects)
    assertReselect("guscio di Archive, dopo un cambio", "Sfoglia", "sfoglia")
  }

  /**
   * Il dito vero trema: un pixel fra giù e su. Sulla base la presa «si muoveva» e il rilascio sceglieva la scheda stessa,
   * quindi `onReselect` arrivava per caso, senza il colpo del tocco. Ora è il tocco, una volta sola: il rilascio della
   * presa non lo ripete.
   */
  @Test fun `il dito che trema di un pixel sulla scheda scelta resta un tocco - un onReselect solo, col colpo`() {
    bar()
    clear()
    val at = tab("Recenti")
    val shaken = Offset(at.x + 1f, at.y)
    finger.down(at)
    frame()
    finger.move(shaken)
    frame()
    finger.up(shaken)
    advance(600)
    assertEquals("un onReselect, non due", listOf("recenti"), reselects)
    assertEquals("e non sceglie niente", emptyList<String>(), selects)
    assertEquals("col colpo del tocco di una scheda, uno", 1, haptics.played.count { it == FluidHapticEvent.Tap })
  }

  @Test fun `la bolla trascinata resta un trascinamento - al rilascio sceglie la scheda sotto il dito`() {
    bar()
    clear()
    val start = tab("Recenti")
    val end = tab("Impostazioni")
    finger.down(start)
    repeat(4) { frame() }
    for (i in 1..12) {
      finger.move(lerp(start, end, i / 12f))
      frame()
    }
    assertEquals("durante il trascinamento non si sceglie niente", emptyList<String>(), selects + reselects)
    finger.up(end)
    advance(600)
    assertEquals("al rilascio l'app riceve la scheda sotto il dito", listOf("impostazioni"), selects)
    assertEquals("un trascinamento non è un onReselect", emptyList<String>(), reselects)
    assertFalse("e non suona il colpo del tocco", haptics.played.contains(FluidHapticEvent.Tap))
  }

  @Test fun `la presa lunga della bolla senza spostamento resta com'era - non sceglie e non riseleziona`() {
    bar()
    clear()
    tap(tab("Recenti"), hold = 800)
    assertEquals("tenuta oltre la pressione lunga e lasciata lì: niente", emptyList<String>(), selects + reselects)
  }

  /** F8.75b: ripiegata, la scheda riapre la barra e basta. Sulla F8.75 chiamava anche il suo `onClick` (`[recenti]`). */
  private fun assertFoldedTapOnlyReopens(case: String) {
    clear()
    tap(tab("Recenti"))
    assertEquals("$case: niente onReselect (onClick nella forma a DSL), come la barra ridotta di iOS", emptyList<String>(), reselects)
    assertEquals("$case: e non sceglie niente", emptyList<String>(), selects)
    assertEquals("$case: la scheda resta recenti", "recenti", route)
    assertEquals("$case: il tocco ha il suo colpo", 1, haptics.played.count { it == FluidHapticEvent.Tap })
  }

  @Test fun `barra a elenco - la scheda ripiegata riapre la barra e basta`() {
    bar()
    compose.runOnUiThread { connection.inline() }
    advance(800)
    assertTrue("la barra è ripiegata", connection.isInline)
    assertFoldedTapOnlyReopens("barra a elenco")
    assertFalse("il tocco sulla scheda ripiegata riapre la barra", connection.isInline)
    // Riaperta, il secondo tocco sulla scheda scelta è di nuovo onReselect (F8.75).
    assertReselect("barra a elenco, riaperta", "Recenti", "recenti")
  }

  @Test fun `barra a DSL - la scheda ripiegata riapre la barra e non chiama il suo onClick`() {
    dslBar()
    compose.runOnUiThread { connection.inline() }
    advance(800)
    assertTrue("la barra è ripiegata", connection.isInline)
    assertFoldedTapOnlyReopens("barra a DSL")
    assertFalse("il tocco sulla scheda ripiegata riapre la barra", connection.isInline)
    assertReselect("barra a DSL, riaperta", "Recenti", "recenti")
  }

  @Test fun `navigazione adattiva - la pillola ripiegata scorrendo si riapre al tocco e basta`() {
    adaptive(pages = false)
    assertTrue("aperta, la pillola mostra «Sfoglia»", shownCount("Sfoglia") > 0)
    scrollPage()
    assertEquals("scorrendo la pillola si ripiega: «Sfoglia» non c'è più", 0, shownCount("Sfoglia"))
    assertFoldedTapOnlyReopens("navigazione adattiva")
    assertTrue("il tocco sulla scheda ripiegata riapre la pillola", shownCount("Sfoglia") > 0)
  }

  /**
   * Nella posa della ricerca il gruppo si raccoglie in un tondo con la scheda di prima: lì il tocco **sceglie** (è l'uscita
   * dalla ricerca), e F8.75b non lo cambia. La scheda raccolta è la stessa composizione della scheda ripiegata.
   */
  @Test fun `nella ricerca la scheda raccolta nel tondo sceglie ancora`() {
    adaptive(pages = true)
    clear()
    val band = view.height - 150f * view.resources.displayMetrics.density
    val lens = compose.onAllNodes(hasContentDescription("Cerca") and hasClickAction()).fetchSemanticsNodes()
      .map { it.boundsInRoot }.first { it.width > 0f && it.top >= band }.center
    tap(lens)
    assertEquals("il tondo sceglie la ricerca", listOf("cerca"), selects)
    tap(tab("Recenti"))
    assertEquals("la scheda raccolta nel tondo torna a Recenti", listOf("cerca", "recenti"), selects)
    assertEquals("recenti", route)
    assertEquals("e non è un onReselect", emptyList<String>(), reselects)
  }
}
