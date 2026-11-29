package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToIndex
import dev.antigravity.fluidengine.foundation.EngineSettings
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
 * M5 · Le schede della galleria (scelte di Alessio del 28/11): le schede già visitate restano vive, un tocco su una scheda
 * dalla radice cambia la pagina subito (come iOS), e un tocco su un'altra scheda mentre si è dentro una pagina fa il passo
 * laterale dell'engine fra schede (13% della larghezza, la pagina che esce sfuma in 150 ms).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xhdpi")
class M5GalleryTabsTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var nav: GalleryNav

  private val settingsMark = "Aspetto, canvas ambientale"
  private val materialMark = "Ogni superficie qui sopra"

  private fun show(initial: List<GalleryEntry>) {
    nav = GalleryNav(initial)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Gallery(settings = EngineSettings(), onSettingsChange = {}, nav = nav, tools = GalleryTools())
      }
    }
    compose.waitForIdle()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private val pageList = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToIndexAction()

  private fun scrolled(): Float =
    compose.onAllNodes(pageList).onFirst().fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

  private fun bounds(text: String): Rect? =
    compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
      .firstOrNull { it.boundsInRoot.width > 0f }?.boundsInRoot

  private fun shown(text: String): Boolean =
    compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun `una scheda gia' visitata torna dov'era`() {
    show(listOf(GalleryEntry.Tab(RouteMaterial)))
    compose.onAllNodes(pageList).onFirst().performScrollToIndex(12)
    compose.waitForIdle()
    val before = scrolled()
    assertTrue("la pagina Materiale è scorsa ($before)", before > 0f)

    compose.runOnIdle { nav.selectTab(RouteSettings) }
    compose.waitForIdle()
    assertTrue("si vede Impostazioni", shown(settingsMark))
    assertTrue("Materiale non è nell'albero mentre è nascosta", !shown(materialMark))

    compose.runOnIdle { nav.selectTab(RouteMaterial) }
    compose.waitForIdle()
    assertEquals("Materiale ritrova lo scorrimento", before, scrolled(), 1f)
    assertTrue("Impostazioni non è nell'albero mentre è nascosta", !shown(settingsMark))
  }

  @Test
  fun `dalla radice un'altra scheda arriva subito, senza passo`() {
    show(listOf(GalleryEntry.Tab(RouteMaterial)))
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { nav.selectTab(RouteSettings) }
    frame()
    val first = bounds(settingsMark)
    repeat(30) { frame() }
    val rest = bounds(settingsMark)
    assertTrue("Impostazioni è composta al primo fotogramma", first != null && rest != null)
    assertEquals("al primo fotogramma Impostazioni è già al suo posto", rest!!.left, first!!.left, 1f)
  }

  @Test
  fun `dentro una pagina, un'altra scheda arriva col passo laterale`() {
    show(listOf(GalleryEntry.Tab(RouteMaterial), GalleryEntry.Page(GalleryPage.Gaps)))
    assertTrue("si vede la pagina", shown("I buchi delle app"))
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { nav.selectTab(RouteSettings) }
    frame()
    frame()
    val early = bounds(settingsMark)
    repeat(30) { frame() }
    val rest = bounds(settingsMark)
    assertTrue("Impostazioni è composta", early != null && rest != null)
    val width = compose.activity.window.decorView.width.toFloat()
    val offset = early!!.left - rest!!.left
    assertTrue("nei primi fotogrammi Impostazioni arriva da destra (scarto ${offset / width} della larghezza)",
      offset > 0.03f * width && offset <= 0.13f * width + 1f)
    assertTrue("finito il passo, la pagina è uscita", !shown("I buchi delle app"))
  }
}
