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
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import dev.antigravity.fluidengine.media.FluidMediaProgress
import dev.antigravity.fluidengine.media.FluidMediaRequest
import dev.antigravity.fluidengine.media.FluidMediaSource
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidFirstUseMemory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred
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
 * R4 · La foto che si sta consegnando nel pannello degli allegati (review R4, W3 opus difetto 3, R3-M1), col disegno vero
 * (PixelCopy) nel formato del telefono (411 × 891 dp a 420 dpi, il 1080 × 2340 di Alessio):
 * - la foto toccata non prende il velo del tetto, che resta sulle altre;
 * - all'inizio della consegna è rumore coi colori della foto, alla fine resta solo la foto, uguale a prima;
 * - una barra sul bordo inferiore si riempie con l'avanzamento vero, e va da sola quando l'avanzamento non si sa;
 * - una consegna svelta (il telefono) non fa lampi;
 * - con «Riduci movimento» il rumore sta fermo.
 *
 * Con la variabile `R4_ALLEGATI_FRAMES` (una cartella) la prova dei fotogrammi scrive anche la sequenza intera, chiaro e
 * scuro, per la ripresa del rapporto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class R4AttachmentDeliveryTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private val attached = mutableStateListOf<String>()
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

  /** Una sorgente del telefono che consegna solo quando [gate] si apre; con [bytes] dice l'avanzamento in byte. */
  private class Gated(private val inner: FluidFakeMediaSource) : FluidMediaSource by inner {
    var gate = CompletableDeferred<Unit>()
    var bytes: Float? = null

    override suspend fun deliver(items: List<FluidMediaItem>, request: FluidMediaRequest, onProgress: (FluidMediaProgress) -> Unit): FluidMediaDelivery {
      val b = bytes
      onProgress(if (b != null) FluidMediaProgress(0, items.size, (b * 1_000).toLong(), 1_000) else FluidMediaProgress(0, items.size))
      gate.await()
      return inner.deliver(items, request, onProgress)
    }
  }

  private fun photos(): List<Bitmap> {
    val res = compose.activity.resources
    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
    return listOf(R.drawable.viewer_astronaut, R.drawable.viewer_flower, R.drawable.viewer_rocket).map { BitmapFactory.decodeResource(res, it, opts) }
  }

  private fun source(): Gated {
    val photos = photos()
    val base = FluidFakeMediaSource.sample(id = FluidDeviceMediaSource.SourceId, label = "Telefono", count = 12)
    val fake = FluidFakeMediaSource(
      id = base.id, label = base.label, entries = base.entries,
      thumbnails = { item, size ->
        val n = item.id.filter { it.isDigit() }.toInt()
        val photo = photos[n % photos.size]
        val scale = size.toFloat() / maxOf(photo.width, photo.height)
        Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt().coerceAtLeast(1), (photo.height * scale).toInt().coerceAtLeast(1), true)
      },
    )
    return Gated(fake)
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

  private fun show(source: FluidMediaSource, dark: Boolean = false, reduced: Boolean = false, max: Int = Int.MAX_VALUE) {
    compose.setContent {
      view = LocalView.current
      val mode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT
      FluidTheme(settings = remember { EngineSettings(themeMode = mode, dynamicColorEnabled = false) }) {
        val host = rememberFluidGlassModalHostState()
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalFluidFirstUseMemory provides remember { FluidFirstUseMemory.inMemory() },
          LocalFluidMotionPolicy provides FluidMotionPolicy(if (reduced) 0f else 1f),
        ) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(FluidAttachmentPanelDefaults.Height)) {
              FluidAttachmentPanel(
                recents = source,
                sources = listOf(
                  FluidAttachmentSource.camera(onClick = {}),
                  FluidAttachmentSource.photos(onClick = {}),
                  FluidAttachmentSource.files(onClick = {}),
                ),
                attached = attached,
                onAttach = { attached += it.item!!.key },
                onRemove = { attached.remove(it) },
                maxAttachments = max,
              )
            }
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    // Le miniature arrivano e si mettono a fuoco (300 ms).
    advance(1_000)
    finger = MaterialFinger(view)
  }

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

  private fun dp(v: Float) = v * density

  /** La foto senza il segno in alto a destra (34 dp) e senza la fascia in basso dove sta la barra (12 dp). */
  private fun photoArea(cell: Rect) = Rect(cell.left + dp(3f), cell.top + dp(34f), cell.right - dp(34f), cell.bottom - dp(12f))

  /**
   * Il posto della barra, una capsula alta 3 dp a 8 dp dai lati e 6 dp dal fondo: la sua riga di mezzo (2 dp), senza le
   * punte tonde (10 dp per lato); [lift] la alza (per la fascia di foto appena sopra).
   */
  private fun barStrip(cell: Rect, from: Float = 0f, to: Float = 1f, lift: Float = 0f): Rect {
    val l = cell.left + dp(10f)
    val w = cell.width - dp(20f)
    return Rect(l + w * from, cell.bottom - dp(8.5f + lift), l + w * to, cell.bottom - dp(6.5f + lift))
  }

  private class Stats(val r: Double, val g: Double, val b: Double) {
    val luma get() = 0.2126 * r + 0.7152 * g + 0.0722 * b
  }

  private fun Bitmap.pixels(area: Rect): IntArray {
    val x = area.left.toInt().coerceAtLeast(0)
    val y = area.top.toInt().coerceAtLeast(0)
    val w = (area.right.toInt() - x).coerceAtMost(width - x)
    val h = (area.bottom.toInt() - y).coerceAtMost(height - y)
    return IntArray(w * h).also { getPixels(it, 0, w, x, y, w, h) }
  }

  private fun Bitmap.mean(area: Rect): Stats {
    val px = pixels(area)
    var r = 0.0
    var g = 0.0
    var b = 0.0
    for (c in px) {
      r += (c shr 16 and 0xFF) / 255.0
      g += (c shr 8 and 0xFF) / 255.0
      b += (c and 0xFF) / 255.0
    }
    return Stats(r / px.size, g / px.size, b / px.size)
  }

  /** La differenza media e la massima per canale fra due catture, in [area] (0..1). */
  private fun diff(a: Bitmap, b: Bitmap, area: Rect): Pair<Double, Double> {
    val pa = a.pixels(area)
    val pb = b.pixels(area)
    var sum = 0.0
    var top = 0
    for (i in pa.indices) {
      for (shift in intArrayOf(16, 8, 0)) {
        val d = abs((pa[i] shr shift and 0xFF) - (pb[i] shr shift and 0xFF))
        sum += d
        top = max(top, d)
      }
    }
    return sum / (pa.size * 3 * 255.0) to top / 255.0
  }

  private fun save(bitmap: Bitmap, dir: File, name: String) {
    dir.mkdirs()
    File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private val reports = File("build/reports/r4-allegati")

  // --- Il velo del tetto ---------------------------------------------------------------------------------------------

  @Test
  fun `la foto in consegna non prende il velo del tetto, le altre si`() {
    val source = source()
    show(source, max = 1)
    val key = "device/m000"
    val other = "device/m001"
    val rest = window()
    tap(key)
    advance(700)
    val during = window()
    save(during, reports, "velo-durante.png")
    val mine = during.mean(photoArea(cell(key))).luma - rest.mean(photoArea(cell(key))).luma
    val theirs = during.mean(photoArea(cell(other))).luma - rest.mean(photoArea(cell(other))).luma
    assertTrue("le altre foto, a tetto pieno, si velano (luma +$theirs)", theirs > 0.12)
    assertTrue("la foto in consegna non si vela: luma cambiata di $mine", abs(mine) < 0.10)
    source.gate.complete(Unit)
    advance(900)
    assertEquals(listOf(key), attached.toList())
  }

  // --- Il rumore -----------------------------------------------------------------------------------------------------

  @Test
  fun `la consegna parte dal rumore coi colori della foto e finisce nella foto`() {
    val source = source()
    show(source)
    val key = "device/m000"
    val rest = window()
    val area = photoArea(cell(key))
    tap(key)
    advance(700)
    val during = window()
    val (meanNoise, _) = diff(during, rest, area)
    assertTrue("durante la consegna la foto è rumore (scarto medio $meanNoise)", meanNoise > 0.08)
    val a = rest.mean(area)
    val b = during.mean(area)
    assertTrue(
      "i colori del rumore vengono dalla foto (media ${"%.3f %.3f %.3f".format(a.r, a.g, a.b)} → ${"%.3f %.3f %.3f".format(b.r, b.g, b.b)})",
      abs(a.r - b.r) < 0.09 && abs(a.g - b.g) < 0.09 && abs(a.b - b.b) < 0.09,
    )
    source.gate.complete(Unit)
    advance(900)
    val after = window()
    val (meanAfter, maxAfter) = diff(after, rest, area)
    assertTrue("a consegna finita resta solo la foto (scarto medio $meanAfter, massimo $maxAfter)", maxAfter <= 3 / 255.0)
    assertEquals(listOf(key), attached.toList())
  }

  @Test
  fun `una consegna svelta non fa lampi`() {
    val source = source()
    source.gate.complete(Unit)
    show(source)
    val key = "device/m000"
    val rest = window()
    val area = photoArea(cell(key))
    val wide = Rect(cell(key).left, cell(key).top + dp(34f), cell(key).right - dp(34f), cell(key).bottom)
    tap(key)
    for (frame in 0 until 20) {
      advance(16)
      val now = window()
      val (_, top) = diff(now, rest, wide)
      assertTrue("fotogramma $frame dopo il tocco: la foto è cambiata (massimo $top)", top <= 3 / 255.0)
    }
    assertEquals(listOf(key), attached.toList())
    assertTrue(diff(window(), rest, area).second <= 3 / 255.0)
  }

  // --- La barra ------------------------------------------------------------------------------------------------------

  @Test
  fun `la barra si riempie con l'avanzamento vero`() {
    val source = source()
    source.bytes = 0.5f
    show(source)
    val key = "device/m000"
    val rest = window()
    tap(key)
    advance(900)
    val during = window()
    save(during, reports, "barra-meta.png")
    val c = cell(key)
    val filled = during.mean(barStrip(c, 0.05f, 0.35f)).luma
    val empty = during.mean(barStrip(c, 0.65f, 0.95f)).luma
    val above = during.mean(barStrip(c, 0.65f, 0.95f, lift = 3.5f)).luma
    assertTrue("la parte fatta è chiara (luma $filled)", filled > 0.85)
    assertTrue("la parte da fare è la pista scura (luma $empty contro $above appena sopra)", empty < above * 0.8 && empty < filled - 0.3)
    source.gate.complete(Unit)
    advance(900)
    assertTrue("a consegna finita la barra se n'è andata", diff(window(), rest, barStrip(c)).second <= 3 / 255.0)
  }

  @Test
  fun `senza avanzamento la barra va da sola`() {
    val source = source()
    show(source)
    val key = "device/m000"
    tap(key)
    advance(700)
    val a = window()
    advance(320)
    val b = window()
    val c = cell(key)
    val strip = barStrip(c)
    val (moved, _) = diff(a, b, strip)
    assertTrue("il tratto della barra si sposta (scarto $moved)", moved > 0.02)
    val lit = a.pixels(strip).count { (it shr 16 and 0xFF) > 230 && (it shr 8 and 0xFF) > 230 && (it and 0xFF) > 230 }
    assertTrue("c'è un tratto pieno ($lit pixel chiari)", lit > 20)
    source.gate.complete(Unit)
    advance(900)
  }

  // --- Riduci movimento ----------------------------------------------------------------------------------------------

  @Test
  fun `con riduci movimento il rumore sta fermo`() {
    val source = source()
    show(source, reduced = true)
    val key = "device/m000"
    val rest = window()
    val area = photoArea(cell(key))
    tap(key)
    advance(800)
    val a = window()
    advance(400)
    val b = window()
    assertTrue("c'è il rumore", diff(a, rest, area).first > 0.04)
    val (_, still) = diff(a, b, area)
    assertTrue("il rumore non cambia (massimo $still)", still <= 1 / 255.0)
    source.gate.complete(Unit)
    advance(900)
    assertTrue("alla fine resta la foto", diff(window(), rest, area).second <= 3 / 255.0)
  }

  // --- I fotogrammi per il rapporto ----------------------------------------------------------------------------------

  @Test
  fun `fotogrammi della consegna in chiaro`() = frames(dark = false)

  @Test
  fun `fotogrammi della consegna in scuro`() = frames(dark = true)

  /**
   * La consegna di una foto da una sorgente lenta, dal tocco all'arrivo (la sorgente risponde a 2,8 s), con un'altra foto
   * già scelta: la striscia delle foto ritagliata nei momenti chiave, e con `R4_ALLEGATI_FRAMES` ogni fotogramma intero.
   */
  private fun frames(dark: Boolean) {
    val dir = System.getenv("R4_ALLEGATI_FRAMES")?.let(::File)
    val theme = if (dark) "scuro" else "chiaro"
    val source = source()
    show(source, dark = dark, max = 3)
    val key = "device/m000"
    val panel = compose.onNodeWithTag(FluidAttachmentPanelTags.Recents, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val strip = Rect(0f, panel.top - dp(12f), view.width.toFloat(), panel.bottom + dp(12f))
    fun crop(b: Bitmap) = Bitmap.createBitmap(b, 0, strip.top.toInt(), b.width, strip.height.toInt())
    source.gate.complete(Unit)
    tap("device/m002")
    advance(600)
    source.gate = CompletableDeferred()
    save(crop(window()), reports, "$theme-0-riposo.png")
    tap(key)
    var t = 0
    val marks = mapOf(96 to "1-tocco", 320 to "2-rumore", 1_200 to "3-meta", 2_400 to "4-quasi", 3_104 to "5-arrivata", 3_696 to "6-dopo")
    while (t < 3_700) {
      if (t == 2_800) source.gate.complete(Unit)
      advance(16)
      t += 16
      val name = marks[t]
      if (name != null || dir != null) {
        val frame = window()
        if (name != null) save(crop(frame), reports, "$theme-$name.png")
        if (dir != null) save(frame, File(dir, theme), "f%04d.png".format(t / 16))
      }
    }
    assertEquals(listOf("device/m002", key), attached.toList())
  }
}
