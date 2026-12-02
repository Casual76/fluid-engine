package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidFirstUseMemory
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.media.FluidAttachmentPanel
import dev.antigravity.fluidengine.media.FluidAttachmentPanelDefaults
import dev.antigravity.fluidengine.media.FluidAttachmentPanelTags
import dev.antigravity.fluidengine.media.FluidAttachmentSource
import dev.antigravity.fluidengine.media.FluidDeviceMediaSource
import dev.antigravity.fluidengine.media.FluidFakeMediaSource
import dev.antigravity.fluidengine.media.FluidMediaDelivery
import dev.antigravity.fluidengine.media.FluidMediaItem
import dev.antigravity.fluidengine.media.FluidMediaLabels
import dev.antigravity.fluidengine.media.FluidMediaPage
import dev.antigravity.fluidengine.media.FluidMediaProgress
import dev.antigravity.fluidengine.media.FluidMediaQuery
import dev.antigravity.fluidengine.media.FluidMediaRequest
import dev.antigravity.fluidengine.media.FluidMediaSource
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.IOException
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * R4 · La striscia delle foto recenti del pannello degli allegati, i casi aggiunti dopo la prima consegna di R4-allegati:
 * - controllo delle correzioni 3, difetto 4: toccando un video del telefono la durata non sparisce per qualche
 *   fotogramma;
 * - W3 muse 31: una striscia che non arriva (il NAS spento) dice «… non è disponibile» con «Riprova», invece di restare
 *   vuota;
 * - W4 muse 5, la metà dei doppioni: una sorgente che dà due volte lo stesso elemento non fa cadere la striscia;
 * - W3 muse 33: una rotazione durante una consegna lenta non la annulla in silenzio, la foto arriva lo stesso.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-420dpi")
class R4AttachmentStripTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private val attached = mutableStateListOf<String>()
  private val labels = FluidMediaLabels()
  private val density get() = compose.density.density

  @Before
  fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  /**
   * La sorgente del telefono, con le foto di prova: consegna quando [gate] si apre; la pagina lancia finché [failing] è
   * vero, e con [doubled] porta due volte i primi elementi.
   */
  private class Phone(private val inner: FluidFakeMediaSource) : FluidMediaSource by inner {
    var gate = CompletableDeferred<Unit>().apply { complete(Unit) }
    @Volatile var failing = false
    @Volatile var doubled = false
    var asked = 0

    override suspend fun page(query: FluidMediaQuery, cursor: String?, limit: Int): FluidMediaPage {
      asked++
      if (failing) throw IOException("Il NAS non risponde")
      val page = inner.page(query, cursor, limit)
      return if (doubled) page.copy(items = page.items.take(3) + page.items) else page
    }

    override suspend fun deliver(items: List<FluidMediaItem>, request: FluidMediaRequest, onProgress: (FluidMediaProgress) -> Unit): FluidMediaDelivery {
      onProgress(FluidMediaProgress(0, items.size))
      gate.await()
      return inner.deliver(items, request, onProgress)
    }
  }

  private fun phone(): Phone {
    val res = compose.activity.resources
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    val photos = listOf(R.drawable.viewer_astronaut, R.drawable.viewer_flower, R.drawable.viewer_rocket).map { BitmapFactory.decodeResource(res, it, opts) }
    val base = FluidFakeMediaSource.sample(id = FluidDeviceMediaSource.SourceId, label = "Telefono", count = 12)
    return Phone(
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

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun content(source: FluidMediaSource): @Composable () -> Unit = {
    view = LocalView.current
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      val host = rememberFluidGlassModalHostState()
      CompositionLocalProvider(
        LocalFluidGlassModalHostState provides host,
        LocalFluidFirstUseMemory provides remember { FluidFirstUseMemory.inMemory() },
      ) {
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

  private fun show(source: FluidMediaSource) {
    compose.setContent(content(source))
    advance(1_000)
    finger = MaterialFinger(view)
  }

  private fun exists(tag: String): Boolean =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun shown(text: String): Boolean =
    compose.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  private fun cell(key: String): Rect = compose.onNodeWithTag(FluidAttachmentPanelTags.recent(key), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun tap(key: String) {
    val at = cell(key).center
    finger.down(at)
    advance(48)
    finger.up(at)
  }

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    PixelCopy.request(
      compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { assertEquals(PixelCopy.SUCCESS, it) }, Handler(Looper.getMainLooper()),
    )
    shadowOf(Looper.getMainLooper()).idle()
    return bitmap
  }

  private fun maxDiff(a: Bitmap, b: Bitmap, area: Rect): Double {
    val x = area.left.toInt()
    val y = area.top.toInt()
    val w = area.width.toInt()
    val h = area.height.toInt()
    val pa = IntArray(w * h).also { a.getPixels(it, 0, w, x, y, w, h) }
    val pb = IntArray(w * h).also { b.getPixels(it, 0, w, x, y, w, h) }
    var top = 0
    for (i in pa.indices) for (shift in intArrayOf(16, 8, 0)) top = max(top, abs((pa[i] shr shift and 0xFF) - (pb[i] shr shift and 0xFF)))
    return top / 255.0
  }

  // --- Controllo delle correzioni 3, difetto 4 ----------------------------------------------------------------------

  @Test
  fun `toccando un video del telefono la durata non sparisce`() {
    val phone = phone()
    show(phone)
    // Nella sorgente finta i video sono m003 e m008: la durata sta in basso a sinistra.
    val key = "device/m003"
    assertTrue("la durata del video c'è", shown("0:"))
    val c = cell(key)
    val label = Rect(c.left, c.bottom - 22f * density, c.left + 40f * density, c.bottom)
    val rest = window()
    tap(key)
    for (frame in 0 until 20) {
      advance(16)
      val top = maxDiff(window(), rest, label)
      assertTrue("fotogramma $frame dopo il tocco: la durata è cambiata (massimo $top)", top <= 3 / 255.0)
    }
    assertEquals(listOf(key), attached.toList())
  }

  // --- W3 muse 31 ----------------------------------------------------------------------------------------------------

  @Test
  fun `una striscia che non arriva lo dice e riprova`() {
    val phone = phone()
    phone.failing = true
    show(phone)
    assertTrue("dice che la sorgente non risponde, invece di una striscia vuota", shown(labels.unavailableTitle("Telefono")))
    assertFalse(exists(FluidAttachmentPanelTags.recent("device/m000")))
    val asked = phone.asked
    phone.failing = false
    compose.onAllNodes(hasText(labels.retry), useUnmergedTree = false).onFirst().performSemanticsAction(SemanticsActions.OnClick)
    advance(1_000)
    assertTrue("riprovando la pagina si chiede di nuovo", phone.asked > asked)
    assertTrue("riprovando arrivano le foto", exists(FluidAttachmentPanelTags.recent("device/m000")))
    assertFalse(shown(labels.unavailableTitle("Telefono")))
  }

  // --- W4 muse 5, i doppioni -----------------------------------------------------------------------------------------

  @Test
  fun `una sorgente coi doppioni non fa cadere la striscia`() {
    val phone = phone()
    phone.doubled = true
    show(phone)
    val nodes = compose.onAllNodes(hasTestTag(FluidAttachmentPanelTags.recent("device/m000")), useUnmergedTree = true).fetchSemanticsNodes()
    assertEquals("la foto doppia è una cella sola", 1, nodes.size)
    assertTrue(exists(FluidAttachmentPanelTags.recent("device/m004")))
  }

  // --- W3 muse 33 ----------------------------------------------------------------------------------------------------

  @Test
  fun `una rotazione durante la consegna lenta non la perde`() {
    val phone = phone()
    phone.gate = CompletableDeferred()
    show(phone)
    tap("device/m000")
    advance(500)
    assertTrue(attached.isEmpty())
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(content(phone))
    advance(1_000)
    // Dopo la rotazione la foto è ancora in consegna (TalkBack lo dice), senza un altro tocco.
    val node = compose.onNodeWithTag(FluidAttachmentPanelTags.recent("device/m000"), useUnmergedTree = true).fetchSemanticsNode()
    assertTrue("dopo la rotazione la foto è ancora in consegna", SemanticsProperties.ProgressBarRangeInfo in node.config)
    phone.gate.complete(Unit)
    advance(1_000)
    assertEquals("la consegna partita prima della rotazione arriva, una volta sola", listOf("device/m000"), attached.toList())
  }
}
