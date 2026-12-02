package dev.antigravity.fluidengine.sample.adaptive

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarInlineBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Search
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
 * F8.45 · La pillola di `FluidAdaptiveNavigation` si rimpicciolisce scorrendo (richiesta E-27 di Pampa Archive). Sotto i
 * 600 dp lo scorrimento della pagina attiva (una `FluidScreen`, senza niente collegato dall'app) arriva alla pillola, come
 * nella barra a DSL con `rememberFluidFloatingTabBarScrollConnection`: in giù si rimpicciolisce, in su torna grande.
 * `tabBarInlineBehavior = Never` la tiene grande. Sopra i 600 dp lo scorrimento non tocca la navigazione.
 *
 * Rimpicciolita, la pillola mostra solo la scheda scelta: le scritte delle altre («Cartelle») escono dall'albero.
 * La finestra è larga 1280 dp; la navigazione riceve la larghezza di un `Box` (telefono 400, rail 800).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi")
class F8p45AdaptiveMinimizeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var route by mutableStateOf("posta")
  private var width by mutableStateOf(400.dp)

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("cartelle", "Cartelle", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun settle(ms: Long = 800) {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    advance(ms)
    compose.waitForIdle()
  }

  @androidx.compose.runtime.Composable
  private fun Page() {
    FluidScreen(title = "Elenco", onBack = {}, modifier = Modifier.testTag("pagina")) {
      items(60) { Text("Riga $it", Modifier.fillMaxWidth().height(56.dp)) }
    }
  }

  /** [search] true: la firma della ricerca (F8.37), col campo nel tondo. */
  private fun show(start: Dp, search: Boolean = false, behavior: FluidFloatingTabBarInlineBehavior? = null) {
    width = start
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Box(Modifier.width(width).fillMaxHeight()) {
          when {
            search -> FluidAdaptiveNavigation(
              items, route, { route = it.route },
              searchActivation = FluidTabSearchActivation.SearchTabSelection,
              searchBarContent = { field -> FluidSearchField("", {}, field, placeholder = "Cerca", autoFocus = false) },
            ) { Page() }
            behavior != null -> FluidAdaptiveNavigation(items, route, { route = it.route }, tabBarInlineBehavior = behavior) {
              Page()
            }
            else -> FluidAdaptiveNavigation(items, route, { route = it.route }) { Page() }
          }
        }
      }
    }
    settle()
  }

  private fun labels(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

  private fun scrollDown() {
    compose.onNodeWithTag("pagina").performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.3f) }
    settle(1_200)
  }

  private fun scrollUpALittle() {
    compose.onNodeWithTag("pagina").performTouchInput { swipeDown(startY = bottom * 0.3f, endY = bottom * 0.45f) }
    settle(1_200)
  }

  @Test fun `telefono - scorrendo in giu' la pillola si rimpicciolisce, in su torna grande`() {
    show(400.dp)
    assertTrue("aperta, la pillola mostra «Cartelle»", labels("Cartelle") > 0)
    scrollDown()
    assertEquals("scorrendo in giù la pillola si rimpicciolisce: «Cartelle» non c'è più", 0, labels("Cartelle"))
    scrollUpALittle()
    assertTrue("scorrendo un po' in su torna grande", labels("Cartelle") > 0)
  }

  @Test fun `telefono con la ricerca - anche la firma della ricerca rimpicciolisce la pillola`() {
    show(400.dp, search = true)
    assertTrue(labels("Cartelle") > 0)
    scrollDown()
    assertEquals("la firma di F8.37 riceve lo scorrimento come l'altra", 0, labels("Cartelle"))
    scrollUpALittle()
    assertTrue(labels("Cartelle") > 0)
  }

  @Test fun `Never tiene la pillola grande`() {
    show(400.dp, behavior = FluidFloatingTabBarInlineBehavior.Never)
    scrollDown()
    assertTrue("con Never la pillola resta grande", labels("Cartelle") > 0)
  }

  @Test fun `sopra i 600 dp lo scorrimento non tocca la navigazione, e tornando sotto la pillola e' grande`() {
    show(400.dp)
    scrollDown()
    assertEquals(0, labels("Cartelle"))
    // Il rail: lo scorrimento non lo tocca, le righe restano.
    compose.runOnIdle { width = 800.dp }
    settle()
    assertTrue("il rail mostra «Cartelle»", labels("Cartelle") > 0)
    scrollDown()
    assertTrue("scorrendo, il rail non cambia", labels("Cartelle") > 0)
    // Di nuovo sotto i 600 dp la pillola riparte grande, non rimpicciolita da prima.
    compose.runOnIdle { width = 400.dp }
    settle()
    assertTrue("tornata la pillola, è grande", labels("Cartelle") > 0)
  }
}
