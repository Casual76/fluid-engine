package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidDrawer
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.railInset
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDrawerState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R7-C3 (review R7, W2 difetto 2) · La barra di sistema a lato.
 *
 * Con la navigazione a tre tasti un telefono in orizzontale porta i tasti di sistema su un fianco, e da 600 dp di larghezza
 * la navigazione adattiva è un rail (o la barra laterale con le sezioni, F8.81). La pillola contava già i tasti ai lati
 * (`navigationBars` in basso e ai fianchi, F8.77); il rail e la barra laterale contavano solo quelli in basso: con 48 dp di
 * tasti sul bordo d'inizio il rail e il ☰ finivano sotto i tasti, e la pagina cominciava sopra il rail.
 *
 * La barra finta è di 48 dp (96 px a xhdpi), data alla vista di Compose come in `F8p77MailNavigationTest`. Si confronta con
 * la stessa scena senza tasti: il rail, la barra laterale e la pagina si spostano di 48 dp dal bordo dei tasti (a destra
 * in una lingua da destra a sinistra), e una barra già tolta dall'app al contenitore non si conta due volte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w800dp-h400dp-xhdpi")
class R7c3SideSystemBarTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private var consumedOutside by mutableStateOf(false)

  private val zones = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
  )
  private val sections = FluidNavigationSidebar(
    listOf(FluidSidebarGroup("Caselle", listOf(FluidSidebarItem("arrivo", "In arrivo", FluidIcons.Folder)))),
    selectedKey = "arrivo",
  )

  private val density get() = compose.activity.resources.displayMetrics.density

  private fun settle(ms: Int = 1_000) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  /** I tasti di sistema: [leftPx] a sinistra, [rightPx] a destra (in px). */
  private fun systemBar(leftPx: Int, rightPx: Int) {
    compose.runOnUiThread {
      val bars = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(leftPx, 0, rightPx, 0))
        .setVisible(WindowInsetsCompat.Type.navigationBars(), leftPx > 0 || rightPx > 0)
        .build()
      ViewCompat.dispatchApplyWindowInsets(view, bars)
    }
    settle(600)
  }

  private fun show(sidebar: Boolean, rtl: Boolean = false, drawer: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
          val outer = if (consumedOutside) Modifier.fillMaxSize().navigationBarsPadding() else Modifier.fillMaxSize()
          Box(outer) {
            FluidAdaptiveNavigation(
              zones, "posta", {},
              options = FluidAdaptiveNavigationOptions(sidebar = if (sidebar) sections else null),
            ) { Box(Modifier.fillMaxSize().testTag("pagina")) }
            // Il pannello alla radice accanto al rail (F8.79): `startInset` è il rail, come dice `railInset`.
            if (drawer) BoxWithConstraints(Modifier.fillMaxSize()) {
              FluidDrawer(
                rememberFluidDrawerState(initiallyOpen = true), backdrop = null, paneTitle = "Cartelle",
                startInset = FluidAdaptiveNavigationOptions().railInset(maxWidth),
              ) { item { Text("Bozze") } }
            }
          }
        }
      }
    }
    settle()
  }

  /** In dp. */
  private fun box(rect: Rect) = Rect(rect.left / density, rect.top / density, rect.right / density, rect.bottom / density)

  private fun page(): Rect = box(compose.onAllNodes(hasTestTag("pagina"), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot)

  /** Il rail: la scheda «Posta». La barra laterale: il suo vetro. */
  private fun navigation(sidebar: Boolean): Rect = box(
    if (sidebar) {
      compose.onAllNodes(hasTestTag("fluid-sidebar"), useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
    } else {
      compose.onAllNodes(hasText("Posta"), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot
    },
  )

  private class Place(val navigation: Rect, val page: Rect)

  private fun place(sidebar: Boolean) = Place(navigation(sidebar), page())

  private fun assertShifted(case: String, before: Place, after: Place, by: Float) {
    println("R7c3SideBar $case: navigazione ${before.navigation} -> ${after.navigation}, pagina ${before.page} -> ${after.page}")
    assertEquals("$case: la navigazione si sposta dal bordo dei tasti", by, after.navigation.left - before.navigation.left, .6f)
    assertEquals("$case: la pagina comincia dopo la navigazione e i tasti", by, after.page.left - before.page.left, .6f)
  }

  @Test fun `il rail e la pagina stanno dopo i tasti di sistema a sinistra`() {
    show(sidebar = false)
    val before = place(sidebar = false)
    systemBar(leftPx = (48 * density).toInt(), rightPx = 0)
    assertShifted("rail", before, place(sidebar = false), 48f)
  }

  @Test fun `la barra laterale con le sezioni e la pagina stanno dopo i tasti di sistema a sinistra`() {
    show(sidebar = true)
    val before = place(sidebar = true)
    systemBar(leftPx = (48 * density).toInt(), rightPx = 0)
    assertShifted("barra laterale", before, place(sidebar = true), 48f)
  }

  @Test fun `da destra a sinistra il rail sta prima dei tasti di sistema a destra`() {
    show(sidebar = false, rtl = true)
    val before = place(sidebar = false)
    systemBar(leftPx = 0, rightPx = (48 * density).toInt())
    val after = place(sidebar = false)
    println("R7c3SideBar rtl: navigazione ${before.navigation} -> ${after.navigation}, pagina ${before.page} -> ${after.page}")
    assertEquals("rtl: il rail si sposta a sinistra dei tasti", -48f, after.navigation.right - before.navigation.right, .6f)
    assertEquals("rtl: la pagina finisce prima del rail e dei tasti", -48f, after.page.right - before.page.right, .6f)
  }

  @Test fun `i tasti a destra non spostano il rail che sta a sinistra`() {
    show(sidebar = false)
    val before = place(sidebar = false)
    systemBar(leftPx = 0, rightPx = (48 * density).toInt())
    assertShifted("tasti a destra", before, place(sidebar = false), 0f)
  }

  /**
   * Il pannello accanto al rail (F8.79) comincia dopo il rail: con il rail spostato dai tasti si sposta con lui. Sulla base
   * stavano tutti e due sotto i tasti (0 dp), e questa prova è rossa per quello; con il solo rail corretto il pannello
   * gli sarebbe finito sopra per 48 dp.
   */
  @Test fun `il pannello accanto al rail sta dopo i tasti di sistema come il rail`() {
    show(sidebar = false, drawer = true)
    fun panel() = box(
      compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Cartelle"), useUnmergedTree = true)
        .fetchSemanticsNodes().single().boundsInRoot,
    )
    val before = panel()
    systemBar(leftPx = (48 * density).toInt(), rightPx = 0)
    val after = panel()
    println("R7c3SideBar pannello: ${before} -> ${after}")
    assertEquals("il pannello si sposta dal bordo dei tasti con il rail", 48f, after.left - before.left, .6f)
  }

  @Test fun `i tasti gia tolti dall'app al contenitore non si contano due volte`() {
    show(sidebar = false)
    val before = place(sidebar = false)
    compose.runOnUiThread { consumedOutside = true }
    systemBar(leftPx = (48 * density).toInt(), rightPx = 0)
    // Il contenitore comincia dopo i tasti (48 dp): rail e pagina con lui, non altri 48 dp.
    assertShifted("già tolti", before, place(sidebar = false), 48f)
  }
}
