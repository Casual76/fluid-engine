@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M3 · il vetro dell'anteprima (diagnosi `sessioni/movimento/anteprima-vetro`). Nello zoom di una card la barra cambia
 * fondale a metà del viaggio dei suoi tasti (`zoomBelowBar`): fino a R8 il contenitore **congelava** il fondale all'inizio
 * del viaggio e i tasti mostravano la griglia sotto la pagina fino all'arrivo, e il gruppo che se ne andava la mostrava
 * fino all'ultimo fotogramma.
 *
 * Qui il caso nudo: un contenitore con tre vetri che cambia (uno resta, uno se ne va lontano, uno compare lontano), e a
 * metà del viaggio il fondale del punto (`LocalGlassBackdrop`) passa da A a B. Si legge **chi campiona** ciascuno dei
 * due: i fondali dell'engine registrano su richiesta e contano i loro lettori (`LayerBackdrop.readerCount`). Entro due
 * fotogrammi dal cambio B deve avere i suoi lettori e A nessuno, mentre il viaggio è ancora in corso.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class M3ContainerBackdropJourneyTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private var useB by mutableStateOf(false)
  private var changed by mutableStateOf(false)

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame(ms: Long = 16) {
    compose.mainClock.advanceTimeBy(ms)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun readers(backdrop: GlassBackdropState): Int = backdrop.layerBackdrop!!.readerCount

  @Test fun `nel viaggio il vetro guarda il fondale di adesso, anche quello che se ne va`() {
    lateinit var a: GlassBackdropState
    lateinit var b: GlassBackdropState
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        a = rememberGlassBackdrop()
        b = rememberGlassBackdrop()
        val ns = rememberFluidGlassNamespace()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().glassBackdropSource(a).background(Color(0xFF2F6FD8)))
          Box(Modifier.fillMaxSize().glassBackdropSource(b).background(Color(0xFFF4F4F4)))
          CompositionLocalProvider(LocalGlassBackdrop provides if (useB) b else a) {
            FluidGlassContainer(Modifier.fillMaxWidth().height(80.dp)) {
              Row {
                Box(Modifier.fluidGlassId("resta", ns).fluidGlass().size(44.dp))
                Spacer(Modifier.width(120.dp))
                if (!changed) Box(Modifier.fluidGlassId("va", ns).fluidGlass().size(44.dp))
                else Spacer(Modifier.width(44.dp))
                Spacer(Modifier.width(120.dp))
                if (changed) Box(Modifier.fluidGlassId("viene", ns).fluidGlass().size(44.dp))
              }
            }
          }
        }
      }
    }
    advance(600)
    assertTrue("a riposo il vetro legge A", readers(a) > 0)
    assertEquals("a riposo nessuno legge B", 0, readers(b))
    val arrivals = FluidGlassContainerDiagnostics.totalArrivals
    compose.runOnUiThread { changed = true }
    Snapshot.sendApplyNotifications()
    advance(96)
    assertEquals("il viaggio è in corso", arrivals, FluidGlassContainerDiagnostics.totalArrivals)
    compose.runOnUiThread { useB = true }
    Snapshot.sendApplyNotifications()
    advance(32)
    assertEquals("il viaggio è ancora in corso", arrivals, FluidGlassContainerDiagnostics.totalArrivals)
    assertTrue("entro due fotogrammi il palco legge B (lettori di B: ${readers(b)})", readers(b) > 0)
    assertEquals("e nessuno legge più A, nemmeno il vetro che se ne va", 0, readers(a))
    advance(800)
    assertTrue("all'arrivo legge B", readers(b) > 0)
    assertEquals("all'arrivo nessuno legge A", 0, readers(a))
  }
}
