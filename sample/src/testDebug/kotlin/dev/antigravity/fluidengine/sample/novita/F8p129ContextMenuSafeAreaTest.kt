package dev.antigravity.fluidengine.sample.novita

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidGroupedItems
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.129 · M-124 e M-133 di Pampa Mail:
 * - **M-124** (sessione Samsung S25 del 6/12, `B5-menu.png`): col testo al 200% il menu contestuale di una riga alta in
 *   cima partiva nella fascia della barra di stato (a 16 dp dal bordo schermo) o scendeva nella barra di navigazione.
 * - **M-133** (V9, `26-m115-menu.png`): in orizzontale su schermo basso (915 × 411 dp) il menu contestuale si posava
 *   SOPRA la riga sollevata coprendone il testo, sia con spazio libero a lato (barra laterale) sia su una riga larga.
 *
 * Tutte le prove usano solo l'API gia' presente sulla base `base-r32i`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class F8p129ContextMenuSafeAreaTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val statusBarDp = 42.dp
  private val navBarDp = 24.dp
  private var picked: String? = null

  @Before fun start() {
    picked = null
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun mailActions(): List<FluidContextAction> = listOf(
    FluidContextAction("Archivia") { picked = "Archivia" },
    FluidContextAction("Segna come letta") { picked = "Segna come letta" },
    FluidContextAction("Aggiungi la stella") { picked = "Aggiungi la stella" },
    FluidContextAction("Seleziona", startsSection = true) { picked = "Seleziona" },
    FluidContextAction("Cestina", destructive = true, startsSection = true) { picked = "Cestina" },
  )

  private fun manyActions(): List<FluidContextAction> =
    List(14) { i -> FluidContextAction("Azione del messaggio ${i + 1}", startsSection = i == 7) { picked = "Azione ${i + 1}" } }

  private fun showAndOpen(
    fontScale: Float,
    topPadding: Dp,
    title: String,
    subtitle: String,
    actions: List<FluidContextAction>,
    sidebarWidth: Dp = 0.dp,
    statusBar: Dp = statusBarDp,
    navBar: Dp = navBarDp,
  ) {
    lateinit var rootView: View
    compose.setContent {
      rootView = LocalView.current
      // Come fa `FluidScreen` nelle app reali: aggancia subito `WindowInsetsHolder` alla vista radice.
      WindowInsets.safeDrawing
      val base = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
        FluidTheme(
          settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) },
          systemBars = false,
        ) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              Row(Modifier.fillMaxSize()) {
                if (sidebarWidth > 0.dp) Spacer(Modifier.width(sidebarWidth))
                LazyColumn(
                  Modifier.weight(1f).fillMaxSize(),
                  contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = 32.dp),
                ) {
                  fluidGroupedItems(count = 3, key = { "mail-$it" }) { id ->
                    FluidListRow(
                      title = if (id == 0) title else "Altra mail $id",
                      subtitle = if (id == 0) subtitle else "Anteprima breve",
                      modifier = if (id == 0) Modifier.testTag("first-row") else Modifier,
                      onClick = {},
                      contextActions = { actions },
                    )
                  }
                }
              }
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    compose.waitForIdle()
    val density = compose.density.density
    val statusPx = (statusBar.value * density).roundToInt()
    val navPx = (navBar.value * density).roundToInt()
    compose.runOnUiThread {
      val insets = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
        .setVisible(WindowInsetsCompat.Type.statusBars(), true)
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
        .build()
      ViewCompat.dispatchApplyWindowInsets(rootView, insets)
    }
    compose.waitForIdle()
    compose.onNodeWithTag("first-row").performTouchInput { down(center) }
    compose.mainClock.advanceTimeBy(900)
    compose.waitForIdle()
    compose.onNodeWithTag("first-row").performTouchInput { up() }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(1_500)
    compose.waitForIdle()
  }

  private fun menuBounds(firstLabel: String, lastLabel: String): Rect {
    val first = compose.onAllNodesWithText(firstLabel, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    val last = compose.onAllNodesWithText(lastLabel, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    return Rect(minOf(first.left, last.left), first.top, maxOf(first.right, last.right), last.bottom)
  }

  private fun scrollableMenuPanel() =
    compose.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))

  private fun windowHeight(): Float = compose.activity.window.decorView.height.toFloat()

  private val tallSender =
    "Matteo Antonietta Cristina Vittoria Bianchetti di Montelabbate-Castelvecchio, Giulio Greco, Marco Rossi, Elena Bellini (4)"
  private val tallSubject =
    "Novita della settimana 0 — Testo inventato 0, modello 6, con allegato invito-0.ics e riepilogo dettagliato della spedizione"

  @Test fun `M-124 al 200 per cento il menu di una riga alta in cima resta sotto la barra di stato`() {
    // Come B5-menu.png: prima mail alta circa 580 dp al 200%, a 156 dp dalla cima.
    showAndOpen(
      fontScale = 2f,
      topPadding = 156.dp,
      title = tallSender,
      subtitle = tallSubject,
      actions = mailActions(),
    )
    val density = compose.density.density
    val statusPx = statusBarDp.value * density
    val navPx = navBarDp.value * density
    val menu = menuBounds("Archivia", "Cestina")
    val panelTop = menu.top - 6f * density
    val panelBottom = menu.bottom + 6f * density
    assertTrue(
      "il menu parte nella barra di stato: cima=$panelTop px, barra di stato=$statusPx px (menu=$menu)",
      panelTop >= statusPx + 15f * density,
    )
    assertTrue(
      "il menu scende nella barra di navigazione: fondo=$panelBottom px, limite=${windowHeight() - navPx} px",
      panelBottom <= windowHeight() - navPx - 15f * density,
    )
  }

  @Test fun `M-124 al 200 per cento il menu aperto sopra una riga bassa non entra nella barra di stato`() {
    // Riga piu' bassa: sopra c'e' piu' spazio che sotto, quindi il menu si apre sopra la riga ma non deve entrare nella barra di stato.
    showAndOpen(
      fontScale = 2f,
      topPadding = 320.dp,
      title = tallSender,
      subtitle = tallSubject,
      actions = mailActions(),
    )
    val density = compose.density.density
    val statusPx = statusBarDp.value * density
    val navPx = navBarDp.value * density
    val menu = menuBounds("Archivia", "Cestina")
    val panelTop = menu.top - 6f * density
    val panelBottom = menu.bottom + 6f * density
    assertTrue(
      "il menu aperto verso l'alto entra nella barra di stato: cima=$panelTop px, barra=$statusPx px",
      panelTop >= statusPx + 15f * density,
    )
    assertTrue(
      "il menu resta sopra la barra di navigazione: fondo=$panelBottom px, limite=${windowHeight() - navPx} px",
      panelBottom <= windowHeight() - navPx - 15f * density,
    )
  }

  @Test fun `M-124 al 200 per cento un menu molto alto resta nell'area sicura e scorre fino all'ultima voce`() {
    showAndOpen(
      fontScale = 2f,
      topPadding = 96.dp,
      title = "Mail 0",
      subtitle = "Breve",
      actions = manyActions(),
    )
    val density = compose.density.density
    val statusPx = statusBarDp.value * density
    val navPx = navBarDp.value * density
    val panel = scrollableMenuPanel().fetchSemanticsNode().boundsInWindow
    assertTrue(
      "il pannello che scorre entra nella barra di stato: cima=${panel.top}, barra=$statusPx",
      panel.top >= statusPx + 15f * density,
    )
    assertTrue(
      "il pannello che scorre entra nella barra di navigazione: fondo=${panel.bottom}, limite=${windowHeight() - navPx}",
      panel.bottom <= windowHeight() - navPx - 15f * density,
    )
    val last = "Azione del messaggio 14"
    scrollableMenuPanel().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.waitForIdle()
    val shown = compose.onAllNodesWithText(last, useUnmergedTree = true).fetchSemanticsNodes().single().boundsInWindow
    assertTrue(
      "dopo lo scorrimento l'ultima voce si vede dentro il pannello: $shown in $panel",
      shown.height > 20f * density && shown.top >= panel.top - 1f && shown.bottom <= panel.bottom + 1f,
    )
    compose.onNode(hasText(last) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    compose.waitForIdle()
    assertEquals("Azione 14", picked)
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-w915dp-h411dp-xhdpi")
  fun `M-133 in orizzontale con spazio a lato il menu si posa accanto alla riga e non la copre`() {
    // Come 26-m115-menu.png: telefono in orizzontale (915 x 411 dp) con colonna laterale a sinistra e riga a meta' schermo.
    showAndOpen(
      fontScale = 1f,
      topPadding = 160.dp,
      title = "Mittente web",
      subtitle = "Consegna di prova — Messaggio simulato",
      actions = mailActions(),
      sidebarWidth = 300.dp,
      statusBar = 24.dp,
      navBar = 20.dp,
    )
    val density = compose.density.density
    val row = compose.onNodeWithTag("first-row").fetchSemanticsNode().boundsInWindow
    val menu = menuBounds("Archivia", "Cestina")
    val panelRect = Rect(menu.left, menu.top - 6f * density, menu.right, menu.bottom + 6f * density)
    assertFalse(
      "in orizzontale il menu copre la riga ancorata: menu=$panelRect riga=$row",
      panelRect.overlaps(row),
    )
    assertTrue("il menu resta sotto la barra di stato: ${panelRect.top}", panelRect.top >= 24f * density)
    assertTrue("il menu resta sopra la barra di navigazione: ${panelRect.bottom}", panelRect.bottom <= windowHeight() - 20f * density)
  }

  @Test
  @Config(sdk = [35], qualifiers = "it-w915dp-h411dp-xhdpi")
  fun `M-133 in orizzontale su riga a tutta larghezza il menu sta nello spazio libero e scorre senza coprire la riga`() {
    // Telefono in orizzontale (915 x 411 dp) senza barra laterale: riga larga a tutta finestra, meta' schermo.
    showAndOpen(
      fontScale = 1f,
      topPadding = 140.dp,
      title = "Mittente web",
      subtitle = "Consegna di prova — Messaggio simulato",
      actions = mailActions(),
      sidebarWidth = 0.dp,
      statusBar = 24.dp,
      navBar = 20.dp,
    )
    val density = compose.density.density
    val row = compose.onNodeWithTag("first-row").fetchSemanticsNode().boundsInWindow
    val panel = scrollableMenuPanel().fetchSemanticsNode().boundsInWindow
    assertFalse(
      "in orizzontale su riga larga il menu copre la riga ancorata: menu=$panel riga=$row",
      panel.overlaps(row),
    )
    assertTrue("il menu resta sotto la barra di stato: ${panel.top}", panel.top >= 24f * density)
    assertTrue("il menu resta sopra la barra di navigazione: ${panel.bottom}", panel.bottom <= windowHeight() - 20f * density)
    scrollableMenuPanel().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(300)
    compose.waitForIdle()
    compose.onNode(hasText("Cestina") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
    compose.waitForIdle()
    assertEquals("Cestina", picked)
  }

  @Test fun `guardia al 100 per cento il menu contestuale resta subito sotto la riga senza scorrere`() {
    showAndOpen(
      fontScale = 1f,
      topPadding = 156.dp,
      title = "Mail 0",
      subtitle = "Anteprima breve",
      actions = mailActions(),
    )
    val density = compose.density.density
    val row = compose.onNodeWithTag("first-row").fetchSemanticsNode().boundsInWindow
    val menu = menuBounds("Archivia", "Cestina")
    assertTrue("al 100% il menu sta sotto la riga: menu=${menu.top}, riga=${row.bottom}", menu.top > row.bottom)
    assertTrue(
      "al 100% il menu sta nell'area sicura: ${menu.bottom}",
      menu.bottom <= windowHeight() - navBarDp.value * density,
    )
  }
}
