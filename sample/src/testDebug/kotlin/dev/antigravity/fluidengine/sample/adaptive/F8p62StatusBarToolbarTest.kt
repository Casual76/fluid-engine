package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.SemanticsNodeInteractionCollection
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.page.FluidPageHost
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
 * F8.62 · La richiesta **E-47 di Pampa Archive**: sul Tab S9, col rail di `FluidAdaptiveNavigation`, una `FluidScreen`
 * con `onBack` e `toolbar { title(); action(…); search(…) }` aveva la freccia, «•••» e «Cerca in …» sotto l'ora. La
 * pagina con il solo titolo (Sfoglia) stava giusta.
 *
 * La causa: con la ricerca nella barra in alto la riga dei tasti la disegna il piano della ricerca
 * (`FluidToolbarSearchOverlay`), che si posava con `statusBarsPadding()`; la navigazione adattiva consuma la barra di
 * stato per la sua colonna e rimette la pagina a finestra intera, e lì dentro quel margine valeva zero.
 *
 * Ogni prova confronta la riga di una pagina con la ricerca con quella della **stessa pagina senza ricerca** (la riga
 * della barra, che è sempre stata giusta), nella stessa composizione, e la vuole anche sotto la barra di stato.
 * La barra di stato è finta: 48 px (24 dp a xhdpi), come in `FluidAdaptiveStatusBarTest`.
 */
// F8.70: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h1280dp-xhdpi")
class F8p62StatusBarToolbarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val statusBar = 24.dp
  private lateinit var root: View
  private var withSearch by mutableStateOf(false)
  private var withAction by mutableStateOf(true)

  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  /**
   * R19 · Ogni fotogramma consegna prima le scritture di stato della prova (`Snapshot.sendApplyNotifications()`), come
   * `advance()` di `F8p67ToolbarMenuSyncTest` (F8.67c): una prova prima di questa può lasciare fermo il postino di Compose
   * della JVM, e un cambio senza animazioni non arriverebbe alla barra. Con la barra di stato finta ferma di F8.62c sono
   * due difese diverse per le stesse cadute (la freccia a 0 dp invece di 23).
   */
  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** La cartella dell'archivio (`FolderScreen`): indietro, titolo, «•••» e la ricerca nella barra. */
  private fun show(hosted: Boolean, placement: FluidSearchPlacement = FluidSearchPlacement.Automatic) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        root = LocalView.current
        FluidAdaptiveNavigation(
          items = items,
          selectedRoute = "sfoglia",
          onSelect = {},
          searchActivation = FluidTabSearchActivation.SearchTabSelection,
          searchBarContent = { field -> FluidSearchField("", {}, field, placeholder = "Cerca", autoFocus = false) },
        ) {
          val page = @androidx.compose.runtime.Composable {
            var query by remember { mutableStateOf("") }
            FluidScreen(title = "Memoria interna", onBack = {}, toolbar = {
              title()
              if (withAction) action("altro", FluidIcons.MoreHoriz, "Opzioni della cartella") { emptyList() }
              if (withSearch) search(FluidSearchSpec.search(query, { query = it }, prompt = "Cerca in Memoria interna",
                placement = placement))
            }) {
              item { Text("corpus") }
            }
          }
          if (hosted) FluidPageHost(stack = listOf("cartella"), onBack = {}) { page() } else page()
        }
      }
    }
    advance(400)
    statusBar()
  }

  /**
   * La barra di stato finta, consegnata alla vista di Compose. Va **ridata dopo ogni cambio**: il campo nella barra chiede
   * alla finestra di non spostarsi con la tastiera (`FluidFieldKeepsWindow`), e Robolectric risponde consegnando di nuovo
   * gli inset della sua finestra, che la barra di stato non l'ha. Sul telefono vero gli inset di nuovo consegnati la hanno.
   */
  private fun statusBar() {
    compose.runOnUiThread { installFakeStatusBar(root) }
    advance(400)
  }

  private fun SemanticsNodeInteractionCollection.tops(): List<Dp> =
    fetchSemanticsNodes().indices.map { this[it].getBoundsInRoot().top }

  private fun back() = compose.onAllNodes(hasContentDescription("Indietro"), useUnmergedTree = true).tops()
  private fun more() = compose.onAllNodes(hasContentDescription("Opzioni della cartella"), useUnmergedTree = true).tops()
  private fun field() = compose.onAllNodes(
    hasContentDescription("Cerca in Memoria interna") or hasText("Cerca in Memoria interna"), useUnmergedTree = true,
  ).tops()

  /**
   * La riga di riferimento (la pagina senza ricerca), poi la stessa pagina con la ricerca: ogni copia della freccia e di
   * «•••» sta dove stava, e il campo (o la lente) sotto la barra di stato.
   */
  private fun assertRowStays(what: String) {
    withSearch = false
    advance(400)
    statusBar()
    val reference = back()
    assertTrue("$what: la freccia c'è", reference.isNotEmpty())
    val row = reference.min()
    // Il bersaglio dei tasti esce di 1 dp sopra la riga (F6B.8b): 23 dp con la barra di stato a 24.
    assertTrue("$what: senza ricerca la riga sta sotto la barra di stato (${row})", row >= statusBar - 1.5.dp)
    val moreRow = if (withAction) more().min() else null
    withSearch = true
    advance(600)
    statusBar()
    val backs = back()
    assertTrue("$what: la freccia c'è anche con la ricerca", backs.isNotEmpty())
    for (top in backs) assertEquals("$what: la freccia sta nella sua riga (era a $row)", row.value, top.value, .5f)
    if (moreRow != null) {
      for (top in more()) assertEquals("$what: «•••» sta nella sua riga (era a $moreRow)", moreRow.value, top.value, .5f)
    }
    val fields = field()
    assertTrue("$what: il campo della ricerca c'è", fields.isNotEmpty())
    for (top in fields) assertTrue("$what: il campo sta sotto la barra di stato ($top)", top >= statusBar - 1.5.dp)
  }

  @Test fun `rail e host delle pagine, indietro, azione e ricerca`() {
    show(hosted = true)
    assertRowStays("rail, host")
  }

  @Test fun `rail e schermata da sola, indietro, azione e ricerca`() {
    show(hosted = false)
    assertRowStays("rail, da sola")
  }

  @Test fun `rail, indietro e ricerca senza azioni`() {
    withAction = false
    show(hosted = true)
    assertRowStays("rail, senza azioni")
  }

  @Test @Config(qualifiers = "it-w1280dp-h800dp-xhdpi")
  fun `tablet in orizzontale, tab bar in alto, la riga sta sotto la capsula`() {
    show(hosted = true)
    assertRowStays("tab bar in alto, host")
  }

  @Test @Config(qualifiers = "it-w1280dp-h800dp-xhdpi")
  fun `tablet in orizzontale, schermata da sola`() {
    show(hosted = false)
    assertRowStays("tab bar in alto, da sola")
  }

  @Test @Config(qualifiers = "it-w400dp-h860dp-xhdpi")
  fun `telefono con la pillola e la ricerca chiesta in alto`() {
    show(hosted = true, placement = FluidSearchPlacement.TopBar)
    assertRowStays("telefono, ricerca in alto")
  }

  @Test @Config(qualifiers = "it-w400dp-h860dp-xhdpi")
  fun `telefono con la pillola e la ricerca di serie`() {
    show(hosted = true)
    assertRowStays("telefono, ricerca di serie")
  }
}
