package dev.antigravity.fluidengine.sample.fluid.viewer

import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolCloseReason
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerToolState
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberFluidViewerToolState
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Revisione della R37 · E-107 · **L'attività distrutta senza un cambio di configurazione** (il sistema la toglie in
 * secondo piano e la rifà dallo stato salvato, «Non conservare attività»): la R37 mandava all'app `Forced`, ma lo stato
 * salvato riapriva lo strumento, e l'avviso e lo schermo non coincidevano. Ora l'attività che si ricrea non chiude niente;
 * quella che **finisce** sì, perché lì il visore esce per sempre.
 *
 * Senza la regola delle prove di Compose: due attività vere di Robolectric, la prima salvata, fermata e distrutta senza
 * `finish()` (né cambio di configurazione), la seconda rifatta dal suo `Bundle`.
 *
 * Le attività fatte a mano non le chiude nessuno: a fine prova si chiudono qui ([close]), e le sonde del vetro devono
 * tornare a quante erano prima (`FluidGlassProbeDiagnostics.liveProbes`). Fino al quinto giro della revisione la seconda
 * attività restava aperta, col suo visore e le sue due sonde, per tutte le prove dopo nella stessa JVM: `PlanePageTest`,
 * che conta le sonde della sua pagina, ne trovava due in più.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-mdpi")
class R37E107ViewerToolRecreateTest {
  private val dismissed = mutableListOf<Pair<String, FluidViewerToolCloseReason>>()
  private val opened = mutableListOf<ActivityController<ComponentActivity>>()
  private var probesBefore = 0

  @Before fun count() {
    probesBefore = FluidGlassProbeDiagnostics.liveProbes
  }

  /** Chiude le attività della prova ancora aperte: le loro composizioni, e le sonde del vetro, se ne vanno con loro. */
  @After fun close() {
    for (controller in opened) {
      val activity = controller.get()
      if (activity.isDestroyed) continue
      activity.finish()
      controller.pause().stop().destroy()
    }
    idle()
    assertEquals("le sonde delle attività della prova se ne vanno con loro", probesBefore, FluidGlassProbeDiagnostics.liveProbes)
  }
  private var tools: FluidViewerToolState? = null
  private var editorShown = false

  private fun idle() {
    repeat(40) {
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun start(saved: Bundle?): ActivityController<ComponentActivity> {
    editorShown = false
    val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    opened += controller
    controller.create(saved)
    controller.get().setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val viewerTools = rememberFluidViewerToolState(onToolDismissed = { id, reason -> dismissed += id to reason })
        // Lo strumento aperto già nella prima composizione: la prova non dipende da una ricomposizione dopo (in un lotto,
        // dopo le prove con la regola di Compose, le attività fatte a mano di Robolectric non sempre ne ricevono).
        val state = remember(viewerTools) {
          viewerTools.apply { if (saved == null) select("crop") }
        }
        SideEffect { tools = state }
        FluidFileViewer(2, content = { FluidViewerContent.Image {} }, tools = {
          tool("crop", FluidIcons.Info, "Ritaglia", onCloseRequest = { _, _ -> false }) {
            SideEffect { editorShown = true }
            Text("Editor aperto")
          }
        }, toolState = state)
      }
    }
    controller.start()
    if (saved != null) controller.restoreInstanceState(saved)
    controller.postCreate(saved).resume().visible()
    idle()
    return controller
  }

  private fun assertToolOpen() {
    assertEquals("crop", tools!!.selected)
    assertTrue("lo strumento è aperto", editorShown)
  }

  @Test fun `attivita' distrutta senza cambio di configurazione - nessun Forced, lo strumento si riapre`() {
    val first = start(null)
    assertToolOpen()

    val saved = Bundle()
    first.pause().saveInstanceState(saved).stop().destroy()
    idle()
    assertEquals("l'attività che si ricrea non chiude lo strumento", emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)

    start(saved)
    assertToolOpen()
    assertEquals(emptyList<Pair<String, FluidViewerToolCloseReason>>(), dismissed)
  }

  @Test fun `attivita' che finisce - lo strumento si chiude come Forced`() {
    val first = start(null)
    assertToolOpen()
    val state = tools!!
    first.get().finish()
    first.pause().stop().destroy()
    idle()
    assertEquals(listOf("crop" to FluidViewerToolCloseReason.Forced), dismissed)
    assertNull(state.selected)
  }
}
