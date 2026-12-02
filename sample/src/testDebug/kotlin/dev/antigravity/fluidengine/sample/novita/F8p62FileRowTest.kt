package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.antigravity.fluidengine.files.FluidFileBrowserTags
import dev.antigravity.fluidengine.files.FluidFileItem
import dev.antigravity.fluidengine.files.FluidFileRow
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandMore
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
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
 * F8.62 · Le richieste **E-48 ed E-49 di Pampa Archive** su `FluidFileRow`, per togliere la riga dell'Elenco
 * dell'archivio: il tasto «⌄» del menu a fine riga con la freccia delle cartelle accanto (o tolta), e il sottotitolo
 * dell'app (quello di «Recenti»: cartella d'origine e data), che TalkBack dice al posto di «data · dimensione».
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xhdpi")
class F8p62FileRowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val folder = FluidFileItem("cartella", "corpus", isFolder = true, childCount = 3)
  private val bare = FluidFileItem("nuda", "senza freccia", isFolder = true, childCount = 3)
  private val file = FluidFileItem("file", "nota.txt", mimeType = "text/plain", sizeBytes = 2048)
  private val log = mutableListOf<String>()
  private var selecting by mutableStateOf(false)

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private val menu: @androidx.compose.runtime.Composable (String) -> Unit = { id ->
    FluidIcon(FluidIcons.ExpandMore, null, Modifier.clearAndSetSemantics {}
      .fluidPressable(onClick = { log += "menu:$id" }))
  }

  private fun show() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        Column(Modifier.fillMaxWidth()) {
          FluidListGroup {
            FluidFileRow(folder, selecting = selecting, menuButton = { menu(folder.id) }) { log += "apri:${folder.id}" }
            FluidFileRow(bare, selecting = selecting, disclosure = false, menuButton = { menu(bare.id) }) { log += "apri:${bare.id}" }
            FluidFileRow(file, selecting = selecting, subtitle = "Download › Lavoro · 1 dic 2026",
              menuButton = { menu(file.id) }) { log += "apri:${file.id}" }
            FluidFileRow(file.copy(id = "di-serie")) { log += "apri:di-serie" }
          }
        }
      }
    }
    advance(400)
  }

  /** La finestra com'è disegnata adesso (come in `F8p56FilesUiTest`: `captureToImage` aspetta un fotogramma che con l'orologio fermo non arriva). */
  private fun capture(): Bitmap {
    val window = compose.activity.window
    val image = Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888)
    var result = -1
    compose.runOnUiThread { PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper())) }
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    return image
  }

  /** I pixel d'inchiostro nella striscia a fine riga (gli ultimi 36 dp prima del bordo della riga), dove sta la freccia. */
  private fun inkAtEnd(image: Bitmap, id: String): Int {
    val row = compose.onNodeWithTag(FluidFileBrowserTags.item(id)).fetchSemanticsNode().boundsInWindow
    val density = compose.activity.resources.displayMetrics.density
    val right = row.right.toInt() - (4 * density).toInt()
    val left = row.right.toInt() - (36 * density).toInt()
    val top = (row.top + row.height / 4).toInt()
    val bottom = (row.bottom - row.height / 4).toInt()
    val ground = image.getPixel(right, (row.top + row.height / 2).toInt())
    var ink = 0
    for (x in left until right) for (y in top until bottom) {
      val c = image.getPixel(x, y)
      val d = abs(android.graphics.Color.red(c) - android.graphics.Color.red(ground)) +
        abs(android.graphics.Color.green(c) - android.graphics.Color.green(ground)) +
        abs(android.graphics.Color.blue(c) - android.graphics.Color.blue(ground))
      if (d > 40) ink++
    }
    return ink
  }

  @Test fun `E-48 la freccia delle cartelle resta accanto al menu, e si puo togliere`() {
    show()
    val image = capture()
    val withArrow = inkAtEnd(image, folder.id)
    val without = inkAtEnd(image, bare.id)
    val fileRow = inkAtEnd(image, file.id)
    assertTrue("la cartella ha la freccia accanto al «⌄» ($withArrow pixel)", withArrow > 20)
    assertTrue("con disclosure = false la freccia non c'è ($without pixel)", without <= 2)
    assertTrue("un file non ha la freccia ($fileRow pixel)", fileRow <= 2)

    // Il «⌄» sta dopo la riga, 48 × 48 dp, e il suo tocco è suo.
    val row = compose.onNodeWithTag(FluidFileBrowserTags.item(folder.id)).getBoundsInRoot()
    val button = compose.onNodeWithTag(FluidFileBrowserTags.itemMenu(folder.id), useUnmergedTree = true).getBoundsInRoot()
    assertEquals(48f, button.width.value, .5f)
    assertEquals(48f, button.height.value, .5f)
    assertTrue("il «⌄» sta dopo la riga", button.left >= row.right - 0.5.dp)
    compose.onNodeWithTag(FluidFileBrowserTags.itemMenu(folder.id), useUnmergedTree = true).performClick()
    advance(200)
    compose.onNodeWithTag(FluidFileBrowserTags.item(folder.id)).performClick()
    advance(200)
    assertEquals(listOf("menu:cartella", "apri:cartella"), log)

    // In selezione il «⌄» non c'è e la riga prende tutta la larghezza, come quella senza tasto.
    val full = compose.onNodeWithTag(FluidFileBrowserTags.item("di-serie")).getBoundsInRoot()
    selecting = true
    advance(400)
    compose.onNodeWithTag(FluidFileBrowserTags.itemMenu(folder.id), useUnmergedTree = true).assertDoesNotExist()
    assertEquals(full.width.value, compose.onNodeWithTag(FluidFileBrowserTags.item(folder.id)).getBoundsInRoot().width.value, .5f)
  }

  @Test fun `E-49 il sottotitolo dell'app al posto di data e dimensione, anche per TalkBack`() {
    show()
    assertEquals(1, compose.onAllNodesWithText("Download › Lavoro · 1 dic 2026", useUnmergedTree = true)
      .fetchSemanticsNodes().size)
    val said = compose.onNodeWithTag(FluidFileBrowserTags.item(file.id)).fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription].single()
    assertTrue("TalkBack dice il nome ($said)", said.startsWith("nota.txt, "))
    assertTrue("TalkBack dice il sottotitolo ($said)", said.endsWith(", Download › Lavoro · 1 dic 2026"))
    // Di serie resta «data · dimensione», e TalkBack dice la dimensione: quella non sta nella riga col sottotitolo.
    val plain = compose.onNodeWithTag(FluidFileBrowserTags.item("di-serie")).fetchSemanticsNode()
      .config[SemanticsProperties.ContentDescription].single()
    val size = plain.substringAfterLast(", ")
    assertTrue("la riga di serie dice tipo e dimensione ($plain)", plain.startsWith("nota.txt, ") && plain.count { it == ',' } == 2)
    assertTrue("la riga col sottotitolo non dice la dimensione ($said)", size !in said)
    assertEquals("la riga di serie mostra la dimensione", 1,
      compose.onAllNodesWithText(size, substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
  }
}
