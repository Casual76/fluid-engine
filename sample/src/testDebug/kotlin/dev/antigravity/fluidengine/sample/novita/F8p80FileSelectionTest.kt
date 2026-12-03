package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFileRow
import dev.antigravity.fluidengine.files.FluidFileTile
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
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
 * F8.80 (E-53 di Pampa Archive) · una riga di file **scelta** ha il velo dell'accento di `FluidListRow(selected = true)`,
 * di serie, e dice «selezionato» a TalkBack come lei; la tessera della griglia ha lo stesso velo, dietro tutta la tessera.
 * Prima la riga scelta aveva solo il segno a sinistra e il velo lo rifaceva l'app con un `drawBehind`.
 *
 * Il velo si misura sui pixel (come in `F8p62FileRowTest`): un punto della riga dove non c'è né testo né miniatura, della
 * riga scelta contro la stessa riga non scelta.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi")
class F8p80FileSelectionTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val file = FluidFileItem("file", "nota.txt", mimeType = "text/plain", sizeBytes = 2048)
  private val chosen = file.copy(id = "scelto", name = "scelto.txt")
  private val folder = FluidFileItem("cartella", "corpus", isFolder = true, childCount = 3)
  private val plainFolder = folder.copy(id = "cartella-2", name = "altra")
  private var selecting by mutableStateOf(true)
  private var picked by mutableStateOf(true)

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  private fun showRows() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Column(Modifier.fillMaxWidth()) {
          FluidListGroup {
            // La riga di file scelta, quella non scelta, una cartella (non si sceglie) e una riga qualunque scelta.
            FluidFileRow(chosen, selecting = selecting, selected = picked) {}
            FluidFileRow(file, selecting = selecting, selected = false) {}
            FluidFileRow(folder, selecting = selecting, selected = picked) {}
            FluidListRow("Una riga qualunque", "scelta", selected = true)
          }
        }
      }
    }
    advance(500)
  }

  /** Il colore della finestra a [dx] dp dal bordo destro della riga [tag], a metà altezza: dove non c'è inchiostro. */
  private fun pixelNearEnd(image: Bitmap, tag: String, fromRightDp: Float = 70f): Int {
    val node = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
    val density = compose.activity.resources.displayMetrics.density
    return image.getPixel((node.right - fromRightDp * density).toInt(), (node.top + node.height / 2).toInt())
  }

  private fun distance(a: Int, b: Int) = abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
    abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
    abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))

  @Test fun `la riga di file scelta ha il velo dell'accento, come una FluidListRow scelta`() {
    showRows()
    val image = capture()
    val picked = pixelNearEnd(image, FluidFileBrowserTags.item(chosen.id))
    val plain = pixelNearEnd(image, FluidFileBrowserTags.item(file.id))
    assertTrue("la riga scelta è velata rispetto a quella non scelta (${distance(picked, plain)})", distance(picked, plain) >= 12)
    // La riga qualunque (FluidListRow selected = true) è la misura del velo: la riga di file ha lo stesso colore, a un
    // soffio, perché è lo stesso velo.
    val bareRow = image.getPixel(
      (200 * compose.activity.resources.displayMetrics.density).toInt(),
      compose.onNodeWithText("Una riga qualunque").fetchSemanticsNode().boundsInWindow.let { (it.top + it.height / 2).toInt() },
    )
    assertTrue("il velo della riga di file è quello di FluidListRow (${distance(picked, bareRow)})", distance(picked, bareRow) <= 6)
  }

  @Test fun `la riga scelta dice selezionato a TalkBack, e una cartella o una riga fuori dalla selezione non è velata`() {
    showRows()
    val config = compose.onNodeWithTag(FluidFileBrowserTags.item(chosen.id)).fetchSemanticsNode().config
    assertEquals(true, config[SemanticsProperties.Selected])
    val image = capture()
    val folderPixel = pixelNearEnd(image, FluidFileBrowserTags.item(folder.id))
    val plain = pixelNearEnd(image, FluidFileBrowserTags.item(file.id))
    assertTrue("una cartella non si sceglie: niente velo (${distance(folderPixel, plain)})", distance(folderPixel, plain) <= 4)

    // Fuori dalla selezione `selected` non conta: né velo né «selezionato».
    selecting = false
    advance(500)
    val outside = pixelNearEnd(capture(), FluidFileBrowserTags.item(chosen.id))
    val outsidePlain = pixelNearEnd(capture(), FluidFileBrowserTags.item(file.id))
    assertTrue("fuori dalla selezione niente velo (${distance(outside, outsidePlain)})", distance(outside, outsidePlain) <= 4)
    assertTrue(!compose.onNodeWithTag(FluidFileBrowserTags.item(chosen.id)).fetchSemanticsNode().config.contains(SemanticsProperties.Selected))
  }

  @Test fun `il velo si spegne quando la riga non è più scelta`() {
    showRows()
    picked = false
    advance(500)
    val image = capture()
    val a = pixelNearEnd(image, FluidFileBrowserTags.item(chosen.id))
    val b = pixelNearEnd(image, FluidFileBrowserTags.item(file.id))
    assertTrue("tolta la scelta il velo se ne va (${distance(a, b)})", distance(a, b) <= 4)
  }

  @Test fun `la tessera della griglia scelta ha lo stesso velo dietro tutta la tessera`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
          FluidFileTile(chosen, Modifier.weight(1f), selecting = selecting, selected = true) {}
          FluidFileTile(file, Modifier.weight(1f), selecting = selecting, selected = false) {}
          FluidFileTile(folder, Modifier.weight(1f), selecting = selecting, selected = true) {}
          FluidFileTile(plainFolder, Modifier.weight(1f), selecting = selecting, selected = false) {}
        }
      }
    }
    advance(500)
    val image = capture()
    val density = compose.activity.resources.displayMetrics.density
    // Un punto dentro la tessera, a 1,5 dp dal bordo sinistro: fuori dalla miniatura (che sta al 92 %, centrata).
    fun edge(tag: String): Int {
      val node = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow
      return image.getPixel((node.left + 1.5f * density).toInt(), (node.top + node.width / 2).toInt())
    }
    val a = edge(FluidFileBrowserTags.item(chosen.id))
    val b = edge(FluidFileBrowserTags.item(file.id))
    // La cartella disegnata riempie la tessera in larghezza: si confronta con un'altra cartella, non con un file.
    val c = edge(FluidFileBrowserTags.item(folder.id))
    val d = edge(FluidFileBrowserTags.item(plainFolder.id))
    assertTrue("la tessera scelta è velata (${distance(a, b)})", distance(a, b) >= 12)
    assertTrue("una cartella non si sceglie: la tessera non è velata (${distance(c, d)})", distance(c, d) <= 4)
    assertEquals(true, compose.onNodeWithTag(FluidFileBrowserTags.item(chosen.id)).fetchSemanticsNode().config[SemanticsProperties.Selected])
  }
}
