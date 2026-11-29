package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import java.time.Duration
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
 * M5 · `FluidTabPages`, il contenitore delle pagine delle schede tenute vive: lo stato resta, le nascoste non si vedono, non
 * sono nell'albero e non sono davanti; il passo laterale parte dal 13% e la pagina che esce se ne va alla fine.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-xhdpi")
class M5TabPagesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var selected by mutableStateOf("a")
  private val created = mutableMapOf<String, Int>()
  private val disposed = mutableMapOf<String, Int>()
  private val front = mutableMapOf<String, Boolean>()
  private val counters = mutableMapOf<String, () -> Int>()
  private val bump = mutableMapOf<String, () -> Unit>()

  private fun show(keepAlive: (String) -> Boolean = { true }, step: (String, String) -> Int = { _, _ -> 0 }) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize(), keepAlive = keepAlive, step = step) { key ->
          var count by rememberSaveable { mutableIntStateOf(0) }
          counters[key] = { count }
          bump[key] = { count++ }
          front[key] = LocalFluidRouteFront.current.value
          DisposableEffect(Unit) {
            created[key] = (created[key] ?: 0) + 1
            onDispose { disposed[key] = (disposed[key] ?: 0) + 1 }
          }
          Box(Modifier.fillMaxSize().testTag("pagina-$key")) { Text("Pagina $key") }
        }
      }
    }
    compose.waitForIdle()
  }

  private fun frame() {
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

  @Test fun `una scheda visitata resta viva, nascosta e fuori dall'albero`() {
    show()
    compose.runOnIdle { bump.getValue("a")() ; bump.getValue("a")() }
    compose.runOnIdle { selected = "b" }
    compose.waitForIdle()
    assertTrue(shown("Pagina b"))
    assertFalse("la nascosta non è nell'albero", shown("Pagina a"))
    assertEquals("la nascosta non è davanti", false, front["a"])
    assertEquals("quella in vista è davanti", true, front["b"])
    compose.runOnIdle { selected = "a" }
    compose.waitForIdle()
    assertEquals("composta una volta sola", 1, created["a"])
    assertEquals("mai smontata", null, disposed["a"])
    assertEquals("lo stato è rimasto", 2, counters.getValue("a")())
    assertTrue(shown("Pagina a"))
    assertFalse(shown("Pagina b"))
  }

  @Test fun `una chiave che non resta viva esce appena non e' piu' scelta`() {
    show(keepAlive = { it != "p" })
    compose.runOnIdle { selected = "p" }
    compose.waitForIdle()
    compose.runOnIdle { bump.getValue("p")() }
    compose.runOnIdle { selected = "a" }
    compose.waitForIdle()
    assertEquals("la pagina è uscita", 1, disposed["p"])
    assertEquals("la scheda sotto è rimasta", null, disposed["a"])
    compose.runOnIdle { selected = "p" }
    compose.waitForIdle()
    assertEquals("riaperta, riparte da capo", 0, counters.getValue("p")())
  }

  @Test fun `il passo laterale parte dal 13 per cento e finisce in 280 ms`() {
    show(keepAlive = { it != "p" }, step = { from, _ -> if (from == "p") 1 else 0 })
    compose.runOnIdle { selected = "p" }
    compose.waitForIdle()
    compose.mainClock.autoAdvance = false
    compose.runOnUiThread { selected = "b" }
    // Due fotogrammi: nel primo la pagina nuova si compone, nel secondo è nell'albero (e il passo non è ancora partito).
    frame()
    frame()
    val width = compose.activity.window.decorView.width.toFloat()
    val first = compose.onAllNodesWithText("Pagina b", useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot.left
    assertTrue("la pagina che arriva parte dal 13% ($first su $width)", first > 0.10f * width && first <= 0.13f * width + 1f)
    assertEquals("la pagina che esce è ancora composta", null, disposed["p"])
    repeat(24) { frame() }
    val last = compose.onAllNodesWithText("Pagina b", useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot.left
    assertEquals("arrivata", 0f, last, 0.5f)
    assertEquals("la pagina che esce se ne va alla fine del passo", 1, disposed["p"])
  }
}
