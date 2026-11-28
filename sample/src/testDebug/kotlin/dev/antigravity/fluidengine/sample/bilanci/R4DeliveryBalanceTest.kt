package dev.antigravity.fluidengine.sample.bilanci

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.media.FluidAttachmentPanel
import dev.antigravity.fluidengine.media.FluidAttachmentPanelDefaults
import dev.antigravity.fluidengine.media.FluidAttachmentPanelTags
import dev.antigravity.fluidengine.media.FluidAttachmentSource
import dev.antigravity.fluidengine.media.FluidDeviceMediaSource
import dev.antigravity.fluidengine.media.FluidFakeMediaSource
import dev.antigravity.fluidengine.media.FluidMediaDelivery
import dev.antigravity.fluidengine.media.FluidMediaItem
import dev.antigravity.fluidengine.media.FluidMediaProgress
import dev.antigravity.fluidengine.media.FluidMediaRequest
import dev.antigravity.fluidengine.media.FluidMediaSource
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R4 (W3 opus difetto 3) · Il costo delle foto in consegna nel pannello degli allegati, con le guardie di F7.28: tre foto
 * in consegna insieme da una sorgente lenta, il rumore che cambia e la barra che va.
 * - All'inizio della consegna nasce al più il programma del rumore (uno per processo), nessun layer né bitmap.
 * - Nel moto (il rumore e la barra, 60 fotogrammi) nessuna fabbrica a fotogramma, nessun filtro, nessuna registrazione
 *   doppia, e la composizione non si rifà: l'orologio scrive solo stati letti nel disegno.
 * - Arrivate le foto, il disegno si ferma: due campioni separati da 2 s senza ridisegni (`posa:dopo`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
  sdk = [35],
  qualifiers = "w411dp-h891dp-420dpi",
  application = GlassBenchDevice::class,
  shadows = [
    GlassBenchHeap::class, CountingRenderNode::class, CountingBitmap::class, CountingRenderEffect::class,
    CountingRuntimeShader::class,
  ],
)
class R4DeliveryBalanceTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val harness = BalanceHarness(compose)
  private lateinit var restore: AutoCloseable

  @Before
  fun start() {
    compose.mainClock.autoAdvance = false
    restore = harness.install()
  }

  @After
  fun stop() = restore.close()

  private class Gated(private val inner: FluidFakeMediaSource) : FluidMediaSource by inner {
    val gate = CompletableDeferred<Unit>()

    override suspend fun deliver(items: List<FluidMediaItem>, request: FluidMediaRequest, onProgress: (FluidMediaProgress) -> Unit): FluidMediaDelivery {
      onProgress(FluidMediaProgress(0, items.size))
      gate.await()
      return inner.deliver(items, request, onProgress)
    }
  }

  private fun source(): Gated {
    val res = compose.activity.resources
    val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
    val photos = listOf(R.drawable.viewer_astronaut, R.drawable.viewer_flower, R.drawable.viewer_rocket).map { BitmapFactory.decodeResource(res, it, opts) }
    val base = FluidFakeMediaSource.sample(id = FluidDeviceMediaSource.SourceId, label = "Telefono", count = 12)
    return Gated(
      FluidFakeMediaSource(
        id = base.id, label = base.label, entries = base.entries,
        thumbnails = { item, size ->
          val photo = photos[item.id.filter { it.isDigit() }.toInt() % photos.size]
          val scale = size.toFloat() / maxOf(photo.width, photo.height)
          Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt().coerceAtLeast(1), (photo.height * scale).toInt().coerceAtLeast(1), true)
        },
      ),
    )
  }

  @OptIn(ExperimentalComposeRuntimeApi::class)
  private fun changes(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

  @Test
  fun `tre foto in consegna insieme costano solo il disegno, e dopo si fermano`() {
    val source = source()
    val attached = mutableStateListOf<String>()
    harness.show {
      FluidTheme(settings = remember { EngineSettings() }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(LocalFluidGlassModalHostState provides host) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FluidAttachmentPanelDefaults.Height)) {
              FluidAttachmentPanel(
                recents = source,
                sources = listOf(FluidAttachmentSource.camera(onClick = {}), FluidAttachmentSource.files(onClick = {})),
                attached = attached,
                onAttach = { attached += it.item!!.key },
                onRemove = { attached.remove(it) },
              )
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    repeat(40) { harness.frame() }
    harness.idle(1_000, drawEvery = 8)
    val keys = listOf("device/m000", "device/m001", "device/m002")
    val finger = MaterialFinger(harness.view())

    // L'inizio delle tre consegne: i tocchi, l'attesa e la foto che diventa rumore.
    val meter = harness.meter("r4-consegna")
    meter.begin("entrata:consegna")
    for (key in keys) {
      val at = compose.onNodeWithTag(FluidAttachmentPanelTags.recent(key), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
      harness.runOnUi { finger.down(at) }
      repeat(3) { harness.frame(meter) }
      harness.runOnUi { finger.up(at) }
      harness.frame(meter)
    }
    repeat(36) { harness.frame(meter) }
    val entry = meter.end()

    // Il moto: il rumore che cambia 12 volte al secondo e la barra che va, a ogni fotogramma.
    val before = changes()
    meter.begin("moto:consegna", stableFrames = 0..59)
    repeat(60) { harness.frame(meter) }
    val motion = meter.end()
    val recomposed = changes() - before
    // La prova che il moto c'era: in 2 s di consegna la cella si registra a ogni fotogramma (la cadenza del rumore).
    harness.quiet(meter, "posa:in-consegna")
    val during = meter.results.getValue("posa:in-consegna")

    source.gate.complete(Unit)
    harness.idle(1_200, drawEvery = 1)
    harness.quiet(meter, "posa:dopo")
    val after = meter.results.getValue("posa:dopo")

    println("R4 consegna | entrata $entry | moto $motion (ricomposizioni $recomposed) | in consegna $during | posa:dopo $after | note ${meter.notes}")
    assertTrue("durante la consegna la cella si ridisegna (${during[BalanceColumn.Redraws]})", (during[BalanceColumn.Redraws] ?: 0) >= 100)
    assertTrue("invarianti: ${meter.violations}", meter.violations.isEmpty())
    assertTrue("all'inizio al più il programma del rumore (${entry[BalanceColumn.Factories]})", (entry[BalanceColumn.Factories] ?: 0) <= 1)
    assertEquals("nessun filtro nuovo all'inizio", 0L, entry[BalanceColumn.Effects])
    assertEquals("nel moto nessuna fabbrica a fotogramma", 0L, motion[BalanceColumn.Factories])
    assertEquals("nel moto nessun filtro", 0L, motion[BalanceColumn.Effects])
    assertTrue("nel moto la composizione non si rifà ($recomposed volte in 60 fotogrammi)", recomposed <= 2)
    assertEquals("arrivate le foto il disegno si ferma", 0L, after[BalanceColumn.Redraws])
    assertEquals(keys, attached.toList())
  }
}
