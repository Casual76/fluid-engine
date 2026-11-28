package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4, Muse W4 4: due segnaposto con lo stesso id facevano cadere la mappa. La mappa tiene il primo di ogni id, come
 * l'elenco dei file e quello delle foto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FluidMapR4RitTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val engine = FluidSketchMapEngine()
  private val signoria = FluidGeoPoint(43.76956, 11.25581)
  private val duomo = FluidGeoPoint(43.77310, 11.25600)
  private val lontano = FluidGeoPoint(45.4642, 9.1900)

  private fun show(content: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalFluidMapEngine provides engine) {
          val host = rememberFluidGlassModalHostState()
          CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
            Box(Modifier.fillMaxSize()) {
              content()
              FluidGlassModalHost(state = host, backdrop = null)
            }
          }
        }
      }
    }
    settle()
  }

  private fun settle(ms: Long = 1_200) {
    var t = 0L
    while (t < ms) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      t += 16
    }
    compose.waitForIdle()
  }

  /** I grappoli si calcolano in sottofondo: si aspetta in tempo vero, al piu' [timeoutMs]. */
  private fun awaitMarker(id: String, timeoutMs: Long = 10_000) {
    val deadline = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < deadline) {
      if (compose.onAllNodesWithTag(FluidMapTags.marker(id), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) return
      settle(48)
      Thread.sleep(20)
    }
  }

  @Test
  fun `due segnaposto con lo stesso id non fanno cadere la mappa e resta il primo`() {
    val markers = listOf(
      FluidMapMarker("signoria", signoria, "Piazza della Signoria"),
      FluidMapMarker("signoria", lontano, "Doppione lontano"),
      FluidMapMarker("duomo", duomo, "Duomo"),
    )
    val state = FluidMapState(FluidMapCamera(FluidGeoPoint(43.7713, 11.2559), 15.6))
    show { FluidMap(state, Modifier.fillMaxSize(), markers = markers, selectedMarkerId = "signoria") }
    awaitMarker("signoria")
    settle()

    val shown = compose.onAllNodesWithTag(FluidMapTags.marker("signoria"), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("il segnaposto non c'e', o c'e' due volte", 1, shown.size)
    assertEquals(1, compose.onAllNodesWithTag(FluidMapTags.marker("duomo"), useUnmergedTree = true).fetchSemanticsNodes().size)

    // «Mostra tutti i luoghi» guarda gli stessi segnaposto: il doppione scartato non allarga la mappa fino a Milano.
    val actions = compose.onNodeWithTag(FluidMapTags.Map).fetchSemanticsNode().let { map ->
      (listOf(map) + map.children).firstNotNullOf { it.config.getOrNull(SemanticsActions.CustomActions) }
    }
    compose.runOnUiThread { actions.single { it.label == FluidMapLabels().showAll }.action() }
    settle(3_000)
    assertEquals(11.2559, state.camera.center.longitude, 0.01)
  }
}
