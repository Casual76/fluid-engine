package dev.antigravity.fluidengine.viewer.archive

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFamily
import dev.antigravity.fluidengine.viewer.FluidViewerFamilyType
import dev.antigravity.fluidengine.viewer.FluidViewerOpened
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.85 · La riga di una voce che non si può scegliere, entrando in selezione nella pagina dell'archivio, **non ha un
 * fotogramma vuoto** (come la riga «Nero assoluto» di F8.80: si attenuava con `Modifier.alpha`, che cambiava il modo di
 * disegno a metà). Un fotogramma alla volta (16 ms), contando i pixel d'inchiostro della riga con `PixelCopy`; i numeri
 * vanno in `build/f8-85/misura.txt`, le immagini in `build/f8-85/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-mdpi")
class F8p85ArchiveRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var mode by mutableStateOf(ThemeMode.LIGHT)

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(16)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) { frame(); left -= 16 }
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy $result" }
    return image
  }

  /**
   * A riposo. Sotto Robolectric la finestra si disegna solo quando la si cattura: il primo disegno dopo un cambio (quello
   * che può uscire vuoto) si consuma con una cattura a perdere, altrimenti finirebbe nella misura «a riposo».
   */
  private fun rest(ms: Long) {
    advance(ms)
    capture()
    frame()
  }

  /** La riga (un nodo solo per l'accessibilità) della prima voce che si chiama [name]. */
  private fun row(name: String): Rect = compose.onAllNodesWithText(name).fetchSemanticsNodes().first().boundsInWindow

  /**
   * I pixel d'inchiostro della riga [bounds]: quelli che differiscono dal fondo della loro linea, preso 8 dp dentro i due
   * lati (la riga ne ha 16 di margine), senza il primo e l'ultimo sesto d'altezza (il filo fra le righe e le curve).
   */
  private fun ink(image: Bitmap, bounds: Rect): Int {
    val inset = (8 * compose.activity.resources.displayMetrics.density).toInt()
    val left = bounds.left.toInt().coerceIn(0, image.width - 1) + inset
    val top = bounds.top.toInt().coerceIn(0, image.height - 1)
    val width = (bounds.right.toInt().coerceAtMost(image.width) - inset - left).coerceAtLeast(8)
    val height = (bounds.bottom.toInt().coerceAtMost(image.height) - top).coerceAtLeast(1)
    val pixels = IntArray(width * height)
    image.getPixels(pixels, 0, width, left, top, width, height)
    var n = 0
    for (y in height / 6 until height - height / 6) {
      val a = pixels[y * width]
      val b = pixels[y * width + width - 1]
      for (x in 1 until width - 1) {
        val t = x.toFloat() / width
        val c = pixels[y * width + x]
        val d = abs(Color.red(c) - (Color.red(a) + (Color.red(b) - Color.red(a)) * t)) +
          abs(Color.green(c) - (Color.green(a) + (Color.green(b) - Color.green(a)) * t)) +
          abs(Color.blue(c) - (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t))
        if (d > 18f) n++
      }
    }
    return n
  }

  private fun save(image: Bitmap, bounds: Rect, name: String) {
    val top = bounds.top.toInt().coerceIn(0, image.height - 1)
    val height = (bounds.bottom.toInt() - top).coerceIn(1, image.height - top)
    val dir = File("build/f8-85").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use {
      Bitmap.createBitmap(image, 0, top, image.width, height).compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  @Test fun `entrando in selezione la riga che non si sceglie non si vuota`() = withArchive { session ->
    val failures = mutableListOf<String>()
    fun change(name: String, from: Pair<ThemeMode, Boolean>, to: Pair<ThemeMode, Boolean>) {
      fun apply(target: Pair<ThemeMode, Boolean>) {
        mode = target.first
        compose.runOnUiThread { if (target.second) session.startSelection() else session.endSelection() }
      }
      apply(from)
      rest(RestMillis)
      val before = ink(capture(), row(Doubled))
      apply(to)
      val frames = mutableListOf<Int>()
      for (i in 0 until FrameCount) {
        frame()
        val image = capture()
        if (i == 0) save(image, row(Doubled), "$name-primo")
        frames += ink(image, row(Doubled))
      }
      rest(RestMillis)
      val image = capture()
      save(image, row(Doubled), "$name-riposo")
      val settled = ink(image, row(Doubled))
      val floor = minOf(before, settled)
      val worst = frames.indexOf(frames.min())
      val blank = frames.min() < floor * 0.5
      File("build/f8-85").mkdirs()
      File("build/f8-85/misura.txt").appendText("archivio | $name | prima=$before riposo=$settled minimo=${frames.min()} " +
        "al=$worst ${if (blank) "VUOTO" else "ok"} | $frames\n")
      if (floor < 60) failures += "$name: troppo poco inchiostro per misurare (prima $before, riposo $settled)"
      else if (blank) failures += "$name: il fotogramma $worst ha ${frames[worst]} pixel contro $floor"
    }
    change("si-spegne", ThemeMode.LIGHT to false, ThemeMode.LIGHT to true)
    change("spento-verso-chiaro", ThemeMode.DARK to true, ThemeMode.LIGHT to true)
    change("si-spegne-col-tema", ThemeMode.DARK to false, ThemeMode.LIGHT to true)
    assertTrue("archivio: $failures", failures.isEmpty())
  }

  private fun withArchive(body: (ArchiveSession) -> Unit) {
    val context = compose.activity
    val spec = FluidViewerFamilyType("f8p85", "Archivio ZIP", setOf("f8p85"), kind = FluidFileKind.Archive)
    var opened: ArchiveSession? = null
    val family = object : FluidViewerFamily {
      override val id = "archive-f8p85-test"
      override val types = listOf(spec)

      override suspend fun open(request: FluidViewerRequest): FluidViewerOpened {
        // Un nome doppio non si estrae, quindi in selezione la sua riga si attenua.
        val files = listOf("relazione.pdf", Doubled, Doubled, "foto.jpg").mapIndexed { index, name ->
          ArchiveItem(index, name, ArchiveKind.File, 4_000L, 1_764_000_000L)
        }
        val index = ArchiveIndex("ZIP", null, 8_000L, files, ArchiveProtection.None, null)
        val session = ArchiveSession(request, ArchiveFormat.Zip, NativeArchive(request.source, ArchiveFormat.Zip), index,
          readRowFile = { _, _ -> throw java.io.IOException("nessuna miniatura in questa prova") }, onExtractAll = null,
          onExtract = {})
        opened = session
        return FluidViewerOpened(archivePageContent(session), onClose = session::close)
      }
    }
    FluidViewerRegistry.install(family)
    val file = File.createTempFile("archive-f8p85", ".f8p85", context.cacheDir).apply { writeText("prova") }
    try {
      val opening: FluidViewerDocument = runBlocking {
        FluidViewerRegistry.open(context, FluidViewerSource.of(file, "Progetto.f8p85"))
      }
      opening.use { document ->
        val metadata = FluidViewerInfo(document.file.info.copy(name = "Progetto.zip", kind = FluidFileKind.Archive))
        compose.setContent {
          FluidTheme(settings = EngineSettings(themeMode = mode, dynamicColorEnabled = false), systemBars = false) {
            FluidViewerInfoProvider({ metadata }) { FluidFileViewer(1, content = { document.content }) }
          }
        }
        compose.waitUntil(10_000) {
          compose.onAllNodesWithText(Doubled).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        advance(RestMillis)
        val session = requireNotNull(opened)
        assertTrue("l'archivio di prova lascia scegliere", session.canSelect)
        body(session)
      }
    } finally {
      FluidViewerRegistry.uninstall(family.id)
      file.delete()
    }
  }

  private companion object {
    const val Doubled = "doppio.txt"
    const val FrameCount = 3
    const val RestMillis = 480L
  }
}
