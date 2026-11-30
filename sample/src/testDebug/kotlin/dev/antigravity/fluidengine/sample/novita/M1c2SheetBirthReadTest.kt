@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.FluidGlassProbeDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeFence
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeWindowReader
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/**
 * M1c2 · **Perché sul Tab S9 il foglio saliva chiaro anche con M1c.** Il lettore vero della finestra legge solo col
 * RenderThread libero (F7.25, `GlassProbeReadGate`): lo dice un ping dietro il fotogramma della finestra. In Robolectric
 * il RenderThread non c'è e il lettore legge subito dopo il disegno; per questo al PC M1c era verde. Sul tablet, mentre un
 * foglio di vetro sale, il RenderThread disegna a ogni fotogramma: la lettura salta e parte solo al tetto, **250 ms**
 * (F7.25d), quando il foglio è quasi arrivato, e la prima misura arriva «tardi» (la regola di M1b: oltre 150 ms dal primo
 * disegno il grande scurisce piano).
 *
 * Qui il lettore vero, con il ping finto di un RenderThread sempre occupato (come `F7p25ProbeTimingTest`, «indietro»):
 * dopo il tocco, la prima lettura deve partire **alla nascita** del foglio, entro il tetto corto delle letture di nascita
 * (33 ms, `GlassProbeUrgentCeilingNanos`: in Robolectric un fotogramma di Choreographer dura 15 ms, quindi 3–4
 * fotogrammi aspettati), non al tetto di 250 ms (17–18). Si contano i fotogrammi aspettati dal lettore
 * (`FluidGlassProbeDiagnostics.timedFrames`), non i passi della prova: un passo (`frame()`) copre più fotogrammi di
 * Choreographer, e l'ora vera la dice `SystemClock`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-notnight-xhdpi")
class M1c2SheetBirthReadTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var diagnosticsWere = false
  private var warmUpWas = true
  private val fences = mutableListOf<BusyFence>()

  /** Il ping di un RenderThread sempre occupato: non torna mai, nemmeno nell'attesa breve. */
  private class BusyFence : GlassProbeFence {
    override val returned: Int = 0
    override val healthy: Boolean = true
    var pings = 0

    override fun ping(seq: Int) {
      pings++
    }

    override fun await(seq: Int, timeoutNanos: Long): Boolean = false

    override fun release() = Unit
  }

  @Before fun start() {
    warmUpWas = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
    diagnosticsWere = FluidGlassDiagnostics.enabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    GlassProbeWindowReader.fenceForTesting = { _ -> BusyFence().also { fences += it } }
    org.robolectric.shadows.ShadowLog.setLoggable("FluidSheetProbe", android.util.Log.DEBUG)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    GlassProbeWindowReader.fenceForTesting = null
    FluidGlassDiagnostics.enabled = diagnosticsWere
    FluidGlassDiagnostics.warmUpEnabled = warmUpWas
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassProbeDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  @Test fun `col RenderThread occupato la prima lettura del foglio parte alla nascita`() {
    val open = mutableStateOf(false)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color.Black))
            FluidGlassSheet(visible = open.value, onDismissRequest = { open.value = false },
              detents = setOf(FluidSheetDetent.Medium), paneTitle = "Condividi") {
              Text("Condividi la foto", Modifier.fillMaxWidth().height(120.dp))
            }
            FluidGlassModalHost(state = host, backdrop = backdrop)
          }
        }
      }
    }
    repeat(12) { frame() }
    val before = FluidGlassProbeDiagnostics.timedReads()
    val framesBefore = FluidGlassProbeDiagnostics.timedFrames()
    val tapAt = android.os.SystemClock.uptimeMillis()
    val pingsBefore = fences.sumOf { it.pings }
    val readersBefore = fences.size
    compose.runOnUiThread { open.value = true }
    // Per ogni fotogramma dopo il tocco: le letture partite, per strada.
    val started = ArrayList<Pair<Int, Map<String, Long>>>()
    val waitedFrames = ArrayList<String>()
    val waits = ArrayList<Int>()
    val clock = ArrayList<Long>()
    var last = before
    var lastFrames = framesBefore
    for (i in 1..40) {
      frame()
      val now = FluidGlassProbeDiagnostics.timedReads()
      val delta = now.mapValues { (k, v) -> v - (last[k] ?: 0L) }.filterValues { it > 0L }
      if (delta.isNotEmpty()) {
        started += i to delta
        clock += android.os.SystemClock.uptimeMillis() - tapAt
        // Quanti fotogrammi ha aspettato ciascuna di queste letture (la casella del contatore `timedFrames`).
        val nowFrames = FluidGlassProbeDiagnostics.timedFrames()
        val buckets = nowFrames.indices.filter { nowFrames[it] > lastFrames[it] }
        buckets.forEach { b -> repeat((nowFrames[b] - lastFrames[b]).toInt()) { waits += b } }
        waitedFrames += "passo $i: " + buckets.joinToString { "${nowFrames[it] - lastFrames[it]} dopo $it fotogrammi" }
        lastFrames = nowFrames
      }
      last = now
    }
    val frameMillis = ShadowChoreographer.getFrameDelay().toMillis()
    val table = started.withIndex().joinToString("\n") { (k, v) -> "  passo ${v.first} (${clock[k]} ms dal tocco): ${v.second}" }
    println("M1c2 · letture col RenderThread occupato (fotogramma di Choreographer $frameMillis ms, ping " +
      "${fences.sumOf { it.pings }}, lettori ${fences.size}):\n$table\nprima del tocco: letture $before, ping $pingsBefore, " +
      "lettori $readersBefore\nattese: ${waitedFrames.joinToString("; ")}\nregistro FluidSheetProbe:\n" +
      org.robolectric.shadows.ShadowLog.getLogsForTag("FluidSheetProbe").joinToString("\n") { "  " + it.msg })
    assertTrue("nessuna lettura partita dopo il tocco\n$table", started.isNotEmpty())
    val (_, firstPaths) = started.first()
    // Il tetto corto (33 ms) in fotogrammi di Choreographer, più quello in cui la lettura comincia ad aspettare e uno di
    // margine: 5 con 15 ms. Al tetto di sempre sono 17–18.
    val allowed = ((33L + frameMillis - 1) / frameMillis).toInt() + 2
    val firstWait = waits.firstOrNull() ?: Int.MAX_VALUE
    assertTrue(
      "la prima lettura del foglio ha aspettato $firstWait fotogrammi ($firstPaths), oltre il tetto corto ($allowed)\n$table",
      firstWait <= allowed,
    )
    assertTrue("la prima lettura non è quella di nascita: $firstPaths\n$table", "Glass.sonda alla nascita" in firstPaths)
  }
}
