package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidHeroTone
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchExpansion
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/*
 * F8.87 · Tre difetti della barra laterale del tablet (F8.81) trovati da Pampa Mail nel suo F3.5b:
 *
 * - M-100: in una pagina a una colonna dentro un host delle pagine (il guscio di Mail: un solo `FluidNavHost`, la
 *   navigazione adattiva dentro la sua pagina delle zone) la barra in alto la disegna l'host, larga quanto la finestra e
 *   **sopra** la barra laterale: la fascia «Torna all'inizio» prendeva il tocco della metà alta del ☰;
 * - M-101: Indietro con la barra aperta a mano sopra una mail chiudeva la mail (il gestore dell'app, composto dopo) e non
 *   la sola barra;
 * - M-102: a metà del passaggio aperta → ripiegata i controlli della barra della lista (il campo di ricerca, l'avatar)
 *   uscivano dal pannello della lista e la freccia della mail ci passava sopra («Cer‹ la posta»).
 *
 * Le prove leggono le parole italiane di serie dell'engine («Torna all'inizio», «Indietro»): la configurazione è in `it`.
 * Densità 1 (mdpi): un px è un dp.
 */

private val zones = listOf(
  FluidTabItem("posta", "Posta", FluidIcons.Inbox),
  FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
  FluidTabItem("chat", "Chat", FluidIcons.Forum),
)
private val groups = listOf(
  FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
)

/** Un fotogramma a mano: i cambi di stato consegnati, l'orologio avanti di uno, il filo principale libero. */
private fun AndroidComposeTestRule<*, *>.f8p87Frame() {
  Snapshot.sendApplyNotifications()
  mainClock.advanceTimeByFrame()
  shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
}

private fun AndroidComposeTestRule<*, *>.f8p87Settle(ms: Int = 1_200) {
  Snapshot.sendApplyNotifications()
  waitForIdle()
  repeat((ms + 15) / 16) { f8p87Frame() }
  waitForIdle()
}

private fun AndroidComposeTestRule<*, *>.f8p87Box(tag: String): Rect? =
  onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

private fun AndroidComposeTestRule<*, *>.f8p87Described(text: String): Rect? =
  onAllNodes(hasContentDescription(text), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

/**
 * M-100 · Il guscio di Mail in piccolo: **un host delle pagine** (`FluidNavHost`) con dentro la pagina delle zone, cioè la
 * navigazione adattiva con la barra laterale; nella zona una `FluidScreen` a una colonna, la cui barra la disegna l'host.
 * Il tablet in verticale (800 dp): la barra laterale è ripiegata in icone, il ☰ in cima (da +20 a +68 dp).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-mdpi")
class F8p87MenuButtonUnderHostBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var width by mutableStateOf<Dp?>(null)
  private var rtl = false
  private lateinit var list: LazyListState

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
          val w = width
          Box(if (w == null) Modifier.fillMaxSize() else Modifier.width(w).fillMaxHeight()) {
            val nav = rememberFluidNavController()
            FluidNavHost(navController = nav, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
              composable("zone") { Zones() }
            }
          }
        }
      }
    }
    compose.f8p87Settle()
  }

  @Composable
  private fun Zones() {
    var route by remember { mutableStateOf("posta") }
    val state = rememberLazyListState()
    list = state
    FluidAdaptiveNavigation(
      zones, route, { route = it.route },
      options = FluidAdaptiveNavigationOptions(
        primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
        sidebar = FluidNavigationSidebar(groups, "tutte", {}, title = "Cartelle"),
      ),
    ) {
      FluidScreen(title = "Posta in arrivo", modifier = Modifier.testTag("lista"), listState = state) {
        items(80) { Text("Riga $it", Modifier.height(56.dp).testTag("riga-$it")) }
      }
    }
  }

  private fun panel() = compose.f8p87Box("fluid-sidebar")!!
  private fun toggle() = compose.f8p87Box("fluid-sidebar-toggle")!!

  /** La fascia «Torna all'inizio» della barra dell'host. */
  private fun backToTop() = compose.f8p87Described("Torna all'inizio")!!

  private fun scrollDown() {
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
    compose.f8p87Settle(300)
    assertTrue("la lista è scesa", list.firstVisibleItemIndex >= 30)
  }

  private fun tap(at: Offset) {
    compose.onRoot().performTouchInput { click(at) }
    compose.f8p87Settle()
  }

  @Test fun `il tocco nella meta alta del menu apre la barra, e la lista resta dov'era`() {
    show()
    assertEquals("in verticale la barra è ripiegata", 84f, panel().width, .5f)
    scrollDown()
    val button = toggle()
    // Un quarto dall'alto del ☰: dentro la riga dei tasti della barra della pagina (che finisce a +47 dp).
    val point = Offset(button.center.x, button.top + button.height / 4f)
    assertTrue("il punto sta nella fascia della barra: $point, ${backToTop()}", point.y < backToTop().bottom)
    tap(point)
    assertEquals("il ☰ toccato nella metà alta apre la barra sopra la pagina", 280f, panel().width, .5f)
    assertTrue("la lista non è tornata in cima: ${list.firstVisibleItemIndex}", list.firstVisibleItemIndex >= 30)
  }

  @Test fun `la barra dell'host comincia dopo la colonna della navigazione, e la fascia riporta ancora in cima`() {
    show()
    assertEquals("ripiegata: dopo la colonna da 112 dp", 112f, backToTop().left, .5f)
    assertEquals(800f, backToTop().right, .5f)
    // La fascia sopra la lista fa quello di sempre.
    scrollDown()
    tap(Offset(450f, backToTop().center.y))
    assertEquals("la fascia riporta in cima", 0, list.firstVisibleItemIndex)
    // Sul telefono la pillola: la barra dell'host è larga quanto la finestra, come sempre.
    width = 411.dp
    compose.f8p87Settle()
    assertTrue(compose.f8p87Box("fluid-sidebar") == null)
    assertEquals(0f, backToTop().left, .5f)
    assertEquals(411f, backToTop().right, .5f)
  }

  /** In orizzontale fra 840 e circa 1030 dp senza mail: la barra aperta accanto alla pagina, la lista da sola. */
  @Test @Config(qualifiers = "it-w1000dp-h800dp-mdpi")
  fun `aperta accanto a una pagina a una colonna la barra dell'host comincia dopo di lei, e segue la ripiega a mano`() {
    show()
    assertEquals(280f, panel().width, .5f)
    assertEquals("aperta: dopo la colonna da 304 dp", 304f, backToTop().left, .5f)
    assertEquals(1000f, backToTop().right, .5f)
    // Il ☰ in cima alla barra aperta, toccato nella metà alta: la ripiega (prima lo prendeva la fascia).
    scrollDown()
    val button = toggle()
    tap(Offset(button.center.x, button.top + button.height / 4f))
    assertEquals("ripiegata a mano dal tocco nella metà alta", 84f, panel().width, .5f)
    assertTrue("la lista non è tornata in cima: ${list.firstVisibleItemIndex}", list.firstVisibleItemIndex >= 30)
    assertEquals("ripiegata: la fascia segue la colonna", 112f, backToTop().left, .5f)
  }

  @Test fun `aperta a mano sopra la pagina, la barra dell'host non prende i tocchi sopra di lei`() {
    show()
    scrollDown()
    // F8.87b: con la barra aperta a mano la barra dell'host è fuori dall'albero di TalkBack: la fascia si misura prima.
    val band = backToTop().center.y
    // Aperta con l'azione «espandi» di TalkBack: la prova guarda il taglio della barra dell'host, non il tocco sul ☰.
    compose.onNodeWithTag("fluid-sidebar-toggle").performSemanticsAction(SemanticsActions.Expand)
    compose.f8p87Settle()
    assertEquals(280f, panel().width, .5f)
    // Sopra il vetro aperto (da 12 a 292 dp), all'altezza della fascia: il tocco non è della barra della pagina.
    tap(Offset(200f, band))
    assertTrue("la lista non è tornata in cima: ${list.firstVisibleItemIndex}", list.firstVisibleItemIndex >= 30)
  }

  @Test fun `da destra a sinistra la colonna sta a destra e la barra dell'host la lascia libera`() {
    rtl = true
    show()
    assertEquals(84f, panel().width, .5f)
    assertEquals(800f - 12f, panel().right, .5f)
    assertEquals(0f, backToTop().left, .5f)
    assertEquals(800f - 112f, backToTop().right, .5f)
  }
}

/**
 * M-101 · La Posta di Mail in piccolo sul tablet in orizzontale: la lista e la mail accanto, la barra ripiegata con la mail
 * aperta, e il «chiudi la mail accanto» dell'app composto quando la mail si apre (la regola dei gestori della 3.0.6: solo
 * quando serve), quindi **dopo** la navigazione.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class F8p87BackOverMailTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf<String?>(null)
  private var searching by mutableStateOf(false)

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.fillMaxSize()) {
          FluidAdaptiveNavigation(
            zones, "posta", {},
            options = FluidAdaptiveNavigationOptions(
              sidebar = FluidNavigationSidebar(groups, "tutte", {}, collapsed = open != null, title = "Cartelle"),
            ),
          ) {
            FluidListDetailScaffold(
              ambient = null,
              showDetail = open != null,
              list = { FluidScreen(title = "Posta in arrivo", modifier = Modifier.testTag("lista")) { items(20) { Text("Riga $it") } } },
              detail = { Box(Modifier.fillMaxSize().testTag("messaggio")) { Text(open ?: "") } },
            )
            // Il gestore dell'app, composto solo con la mail aperta: entra nel dispatcher dopo quello della navigazione.
            if (open != null) FluidBackHandler { open = null }
            // Un altro gestore dell'app che nasce mentre la barra è già aperta a mano (una ricerca che si apre).
            if (searching) FluidBackHandler { searching = false }
          }
        }
      }
    }
    compose.f8p87Settle()
  }

  private fun panel() = compose.f8p87Box("fluid-sidebar")!!

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.f8p87Settle()
  }

  @Test fun `Indietro con la barra aperta a mano sopra una mail chiude solo la barra, poi la mail`() {
    show()
    open = "Invito a cena"
    compose.f8p87Settle()
    assertEquals("con la mail la barra è ripiegata", 84f, panel().width, .5f)
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    compose.f8p87Settle()
    assertEquals("aperta a mano sopra la pagina", 280f, panel().width, .5f)

    back()
    assertEquals("la mail resta aperta", "Invito a cena", open)
    assertEquals("la barra aperta a mano si richiude", 84f, panel().width, .5f)
    assertTrue("la mail è ancora accanto alla lista", compose.f8p87Box("messaggio") != null)

    back()
    assertNull("il secondo Indietro chiude la mail", open)
    assertEquals("e la barra torna aperta accanto alla pagina", 280f, panel().width, .5f)
  }

  @Test fun `con la barra chiusa Indietro va all'app, e un gestore dell'app nato prima dell'apertura a mano aspetta`() {
    show()
    open = "Invito a cena"
    compose.f8p87Settle()
    // Senza la barra aperta a mano la navigazione non risponde: Indietro chiude la mail.
    back()
    assertNull(open)
    // Un gestore dell'app che nasce con la barra già aperta a mano è l'ultimo: vince lui, come ogni gestore composto dopo.
    open = "Invito a cena"
    compose.f8p87Settle()
    compose.onNodeWithTag("fluid-sidebar-toggle").performClick()
    compose.f8p87Settle()
    searching = true
    compose.f8p87Settle()
    back()
    assertTrue(!searching)
    assertEquals("la barra resta aperta", 280f, panel().width, .5f)
    back()
    assertEquals("poi si richiude la barra", 84f, panel().width, .5f)
    assertEquals("Invito a cena", open)
  }
}

/**
 * M-102 · Il passaggio aperta → ripiegata con la barra della lista di Mail (il campo della ricerca in alto sempre visibile,
 * l'avatar fissato a destra, il fondale unico della finestra come in Mail, quindi pannelli senza fondo) e la mail con la sua
 * freccia, **fotogramma per fotogramma**: i controlli della barra della lista stanno nel pannello della lista in ogni
 * fotogramma, e la freccia della mail non ci passa sopra. Due modi del vetro: quello di prima (un driver che rifiuta gli
 * shader: il campo viaggia da sé, ed è lì che restava indietro) e quello di un dispositivo sano (i vetri del piano
 * flottante del contenitore; Robolectric non ne compila i programmi, quindi qui non si disegna e si guardano le misure). E
 * la variante di Mail dove a metà passaggio compare un tasto nella barra della lista (il segno del sync, «Cer‹ ⟳ la posta»
 * nelle catture). I fotogrammi e i numeri vanno in `build/f8-87/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-mdpi")
class F8p87SplitBarControlsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf<String?>(null)
  private var syncing by mutableStateOf(false)
  private var query by mutableStateOf("")

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Box(Modifier.fillMaxSize()) {
          FluidAdaptiveNavigation(
            zones, "posta", {},
            options = FluidAdaptiveNavigationOptions(
              primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
              sidebar = FluidNavigationSidebar(
                groups, "tutte", {}, collapsed = open != null, title = "Cartelle",
                // Il fondale unico della finestra, come Mail: i pannelli non hanno un fondo loro.
                ambient = FluidAmbient(FluidHeroTone.PrimaryToSecondary, intensity = .8f),
              ),
            ),
          ) {
            FluidListDetailScaffold(
              ambient = null,
              showDetail = open != null,
              list = {
                FluidScreen(
                  title = "Posta in arrivo",
                  modifier = Modifier.testTag("lista"),
                  search = FluidSearchSpec.search(
                    query = query,
                    onQueryChange = { query = it },
                    prompt = "Cerca nella posta",
                    placement = FluidSearchPlacement.TopBar,
                    behavior = FluidSearchBehavior.AlwaysVisible,
                    expansion = FluidSearchExpansion.StayAtTop,
                    active = false,
                    onActiveChange = {},
                  ),
                  toolbar = {
                    title(FluidToolbarTitleMode.Large)
                    if (syncing) button("sync", FluidIcons.Refresh, "Aggiorna", {})
                    item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {
                      Box(Modifier.size(32.dp))
                    }
                  },
                ) { items(30) { Text("Riga $it", Modifier.height(56.dp)) } }
              },
              detail = {
                FluidScreen(title = open ?: "", modifier = Modifier.testTag("messaggio"), onBack = { open = null }) {
                  items(10) { Text("Corpo $it", Modifier.height(56.dp)) }
                }
              },
            )
          }
        }
      }
    }
    compose.f8p87Settle()
  }

  private class Shot(val index: Int, val list: Rect, val field: Rect?, val account: Rect?, val back: Rect?, val note: String) {
    override fun toString() = "f$index lista=$list campo=$field account=$account indietro=$back $note"
  }

  private fun copyWindow(): Bitmap? = runCatching {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    image.takeIf { result == PixelCopy.SUCCESS }
  }.getOrNull()

  /**
   * Il campo della ricerca a riposo: il nodo che porta il suo segnaposto («Cerca nella posta»), cioè il bersaglio del campo
   * (a riposo il campo non ha un editor: lo apre il tocco).
   */
  private fun field(): Rect? =
    compose.onAllNodes(hasText("Cerca nella posta", substring = true)).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  /**
   * Il passaggio, fotogramma per fotogramma. [healthy]: il vetro di un dispositivo sano (non si disegna, vedi sopra).
   * [syncAt]: il fotogramma in cui compare il tasto del sync nella barra della lista, o null.
   */
  private fun run(label: String, healthy: Boolean, syncAt: Int? = null): List<Shot> {
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = healthy)
    show()
    val out = File("build/f8-87/$label").apply { mkdirs() }
    val log = StringBuilder()
    val shots = ArrayList<Shot>()
    fun shoot(i: Int) {
      val shot = Shot(
        i,
        compose.f8p87Box("lista")!!,
        field(),
        compose.f8p87Described("Account"),
        compose.f8p87Described("Indietro"),
        "viaggi=${FluidGlassContainerDiagnostics.totalJourneys} ripartiti=${FluidGlassContainerDiagnostics.totalRetargets} " +
          "arrivi=${FluidGlassContainerDiagnostics.totalArrivals} ultimo=${FluidGlassContainerDiagnostics.lastJourney}",
      )
      shots += shot
      log.appendLine(shot.toString())
      // Robolectric disegna solo quando gli si chiede una copia della finestra: anche prima del cambio, perché i vetri
      // nascano prima. Col vetro sano i programmi del piano non si compilano: niente copie.
      if (!healthy && (i % 2 == 0 || i < 4)) copyWindow()?.let { image ->
        File(out, "f%02d.png".format(i)).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
      }
    }
    shoot(0)
    open = "Invito a cena"
    for (i in 1..50) {
      if (i == syncAt) syncing = true
      compose.f8p87Frame()
      shoot(i)
    }
    File(out, "fotogrammi.txt").writeText(log.toString())
    println("F8.87 $label: ${out.absolutePath}\n$log")
    return shots
  }

  private fun check(shots: List<Shot>, label: String) {
    for (s in shots) {
      val field = s.field
      assertTrue("$label: il campo non c'è. $s", field != null)
      field!!
      assertTrue("$label: il campo esce dalla lista. $s", field.right <= s.list.right + 1f && field.left >= s.list.left - 1f)
      s.account?.let { assertTrue("$label: l'avatar esce dalla lista. $s", it.right <= s.list.right + 1f && it.left >= s.list.left - 1f) }
      s.back?.let { back ->
        assertTrue("$label: la freccia della mail sta sopra il campo. $s", back.left >= field.right - .5f || back.top >= field.bottom)
      }
    }
    // A riposo il campo sta prima dell'avatar, come prima del passaggio.
    val last = shots.last()
    assertTrue("$label: a riposo il campo copre l'avatar. $last", last.field!!.right <= last.account!!.left)
  }

  @Test fun `vetro di prima - i controlli della lista restano nel suo pannello in ogni fotogramma`() {
    check(run("classico", healthy = false), "classico")
  }

  @Test fun `vetro di prima - con un tasto che compare a meta passaggio il campo resta nella lista`() {
    check(run("classico-sync", healthy = false, syncAt = 12), "classico con il sync")
  }

  @Test fun `vetro di un dispositivo sano - le misure dei controlli restano nel pannello della lista`() {
    check(run("sano", healthy = true), "sano")
  }

  @Test fun `vetro di un dispositivo sano - anche con un tasto che compare a meta passaggio`() {
    check(run("sano-sync", healthy = true, syncAt = 12), "sano con il sync")
  }
}
