@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.FluidStandaloneAnchor
import dev.antigravity.fluidengine.ui.fluid.FluidTabBarFold
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.39 · Richiesta M-04 di Pampa Mail (UX-NAV-01, D-49): «Scrivi» accanto alla pillola, **fermo**.
 *
 * Con `standaloneTab(anchor = FluidStandaloneAnchor.PinnedEnd)` il tasto sta al bordo finale della barra, alto quanto la
 * barra aperta (62 dp), e non si muove quando la barra si ripiega: stesso rettangolo, al pixel. La scheda ripiegata va
 * verso `foldAlignment` nello spazio che resta, e il bordo dello scorrimento delle schermate segue l'altezza della barra
 * aperta. In una lingua da destra a sinistra il bordo finale e' a sinistra. Il controllo: il tasto di sempre
 * (`FollowsBar`, di serie) a barra ripiegata si sposta e passa a 52 dp, come prima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class F8p39PinnedActionTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var bar: FluidFloatingTabBarScrollConnection
  private lateinit var view: View
  private var writes = 0

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun show(
    anchor: FluidStandaloneAnchor?,
    rtl: Boolean = false,
    foldAlignment: Alignment.Horizontal = Alignment.Start,
    glass: Boolean = false,
  ) {
    if (glass) FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.setContent {
      view = LocalView.current
      CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        FluidTheme(settings = remember { EngineSettings() }) {
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          bar = scroll
          val backdrop = if (glass) rememberGlassBackdrop() else null
          Box(Modifier.fillMaxSize().nestedScroll(scroll)) {
            FluidFloatingTabBar(
              selectedTabKey = "mail",
              scrollConnection = scroll,
              backdrop = backdrop,
              foldAlignment = foldAlignment,
              modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 14.dp, vertical = 16.dp).testTag("barra"),
            ) {
              tab(key = "mail", title = { Text("Posta") }, icon = { Icon(Icons.Rounded.Inbox, "Posta") }, onClick = {})
              tab(key = "search", title = { Text("Cerca") }, icon = { Icon(Icons.Rounded.Search, null) }, onClick = {})
              tab(key = "chat", title = { Text("Chat") }, icon = { Icon(Icons.Rounded.Forum, null) }, onClick = {})
              if (anchor == null) {
                standaloneTab(key = "write", icon = { Icon(Icons.Rounded.Edit, "Scrivi") }, onClick = { writes++ })
              } else {
                standaloneTab(key = "write", icon = { Icon(Icons.Rounded.Edit, "Scrivi") }, anchor = anchor, onClick = { writes++ })
              }
            }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun write(): Rect = compose.onNodeWithContentDescription("Scrivi").fetchSemanticsNode().boundsInRoot
  private fun barRect(): Rect = compose.onNodeWithTag("barra").fetchSemanticsNode().boundsInRoot
  private fun inlineTab(): Rect = compose.onNodeWithContentDescription("Posta").fetchSemanticsNode().boundsInRoot
  private fun px(dp: Float): Float = dp * compose.activity.resources.displayMetrics.density
  private fun folded(): Boolean = compose.runOnIdle { FluidTabBarFold.of(view).value }

  private fun fold() {
    compose.runOnIdle { bar.inline() }
    compose.waitForIdle()
  }

  private fun assertSame(what: String, expected: Rect, actual: Rect) {
    val off = maxOf(abs(expected.left - actual.left), abs(expected.top - actual.top),
      abs(expected.right - actual.right), abs(expected.bottom - actual.bottom))
    assertTrue("$what: $expected contro $actual", off <= 1f)
  }

  private fun pinnedStaysPut(glass: Boolean) {
    show(FluidStandaloneAnchor.PinnedEnd, glass = glass)
    val open = write()
    val side = px(FluidFloatingTabBarDefaults.OpenHeight.value)
    assertEquals("aperta, il tasto e' alto quanto la barra", side, open.height, 1f)
    assertEquals("aperta, il tasto e' tondo", side, open.width, 1f)
    assertEquals("aperta, il tasto sta al bordo finale della barra", barRect().right, open.right, 1f)
    assertTrue("aperta, la pillola sta prima del tasto", inlineTab().right <= open.left)

    fold()
    assertSame("ripiegata, il tasto non si muove e non cambia taglia", open, write())
    assertEquals("ripiegata, la scheda va all'inizio", barRect().left, inlineTab().left, 1f)
    assertTrue("ripiegata, fra scheda e tasto c'e' aria", inlineTab().right < write().left)
    assertFalse("ripiegata col tasto fermo la barra resta alta quanto la barra aperta", folded())

    compose.runOnIdle { bar.expand() }
    compose.waitForIdle()
    assertSame("riaperta, ancora lo stesso posto", open, write())
  }

  @Test
  fun scriviFermoAllaStessaTagliaABarraApertaERipiegata() = pinnedStaysPut(glass = false)

  @Test
  fun scriviFermoAncheColVetroDellaBarra() = pinnedStaysPut(glass = true)

  @Test
  fun scriviFermoRestaUnPulsanteCheSiTocca() {
    show(FluidStandaloneAnchor.PinnedEnd)
    fold()
    compose.onNodeWithContentDescription("Scrivi")
      .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
      .performClick()
    compose.waitForIdle()
    assertEquals(1, writes)
  }

  @Test
  fun conFoldAlignmentEndLaSchedaRipiegataStaAccantoAlTasto() {
    show(FluidStandaloneAnchor.PinnedEnd, foldAlignment = Alignment.End)
    val open = write()
    fold()
    assertSame("il tasto non si muove", open, write())
    val gap = write().left - inlineTab().right
    assertTrue("la scheda sta accanto al tasto ($gap px)", gap > 0f && gap <= px(10f))
  }

  @Test
  fun daDestraASinistraIlBordoFinaleEASinistra() {
    show(FluidStandaloneAnchor.PinnedEnd, rtl = true)
    val open = write()
    assertEquals("aperta, al bordo sinistro", barRect().left, open.left, 1f)
    fold()
    assertSame("ripiegata, fermo", open, write())
    assertEquals("ripiegata, la scheda all'inizio (a destra)", barRect().right, inlineTab().right, 1f)
  }

  /** Il controllo: il tasto di sempre, che a barra ripiegata si sposta verso la scheda e passa a 52 dp. */
  @Test
  fun diSerieIlTastoSegueLaBarraComePrima() {
    show(anchor = null)
    val open = write()
    assertEquals(px(FluidFloatingTabBarDefaults.OpenHeight.value), open.height, 1f)
    fold()
    val shut = write()
    assertEquals("ripiegato passa a 52 dp", px(FluidFloatingTabBarDefaults.FoldedHeight.value), shut.height, 1f)
    assertTrue("ripiegato si sposta", abs(open.right - shut.right) > px(20f))
    assertTrue("e la barra dice alle schermate che e' ripiegata", folded())
  }
}
