package dev.antigravity.fluidengine.viewer.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.abs

/**
 * R6-C1b · I due difetti trovati da Alessio col dito sulla R13 (Tab S9 in formato telefono):
 *
 * - **il PDF non si ingrandisce con due dita.** Le prove di prima ingrandivano con l'azione di TalkBack, mai col
 *   pizzico; qui il pizzico vero, a due dita che si muovono insieme nello stesso evento (come sul vetro), in quattro
 *   modi: di lato, in verticale, con un dito fermo, e dopo una sosta più lunga della presa lunga. Il visore ha tre file
 *   (il pager fra i file, come nella galleria) e il PDF ha il testo (lo strato della selezione sopra la pagina, come il
 *   «Quaderno di campo»). Poi, come in File di iOS, il punto sotto le dita resta sotto le dita, e dopo il pizzico la
 *   presa lunga seleziona la parola;
 * - **le miniature cambiano numero di colonne con l'altezza del foglio**: 2 a metà, 3 in cima. Il numero di colonne
 *   dipende solo dalla larghezza, e non salta mentre il foglio sale.
 *
 * Telefono 411 dp, xxhdpi.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R6c1bPdfPinchUiTest {
  @get:Rule val compose = createComposeRule()

  /** [pages] pagine A4; [text] su una riga della prima, da [left] della pagina con un carattere ogni [step]. */
  private class LinePdf(
    private val text: String,
    private val left: Float = 0.1f,
    private val step: Float = 0.025f,
    private val pages: Int = 3,
  ) : FluidPageSource, FluidPageText {
    override val count: Int get() = pages
    override val countFinal: Boolean get() = true
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
    override suspend fun pageText(index: Int): FluidPageTextLayout {
      if (index != 0) return FluidPageTextLayout.Empty
      val boxes = FloatArray(text.length * 4)
      for (i in text.indices) {
        val l = left + i * step
        boxes[i * 4] = l; boxes[i * 4 + 1] = 0.15f; boxes[i * 4 + 2] = l + step * 0.9f; boxes[i * 4 + 3] = 0.19f
      }
      return FluidPageTextLayout(text, boxes)
    }
  }

  private val phrase = "Il gatto dorme sul divano."

  /** Tre file, il PDF in mezzo: il pager dei file c'è da tutte e due le parti, come nella galleria. */
  private fun show(pdf: LinePdf = LinePdf(phrase)) {
    val other = FluidViewerContent.Pages(LinePdf("Un altro documento."))
    val content = FluidViewerContent.Pages(pdf)
    compose.setContent {
      FluidTheme(EngineSettings()) {
        CompositionLocalProvider(LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) {} }) {
          FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo("quaderno.pdf", "application/pdf", 4218)) }) {
            FluidFileViewer(count = 3, initial = 1, onBack = {}, content = { if (it == 1) content else other },
              modifier = Modifier.fillMaxSize())
          }
        }
      }
    }
    advance(1500)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    repeat(80) {
      if (condition()) return
      advance(100)
      Thread.sleep(5)
    }
    assertTrue("non arriva: $what", condition())
  }

  private fun textNode(text: String) = SemanticsMatcher("il testo della pagina") { n ->
    n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
  }

  /** Il riquadro della prima pagina (lo strato del testo è grande quanto la pagina), nella finestra. */
  private fun page(): Rect {
    val node = compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().first()
    return Rect(node.positionInRoot, androidx.compose.ui.geometry.Size(node.size.width.toFloat(), node.size.height.toFloat()))
  }

  private fun zoom(): Int {
    val state = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
      .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.StateDescription) }
      .firstOrNull { it.startsWith("Zoom") } ?: return -1
    return state.removePrefix("Zoom ").removeSuffix("%").trim().toInt()
  }

  private fun ready(): Rect {
    show()
    waitFor("il testo della pagina") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    assertEquals("all'apertura la pagina sta nella larghezza", 100, zoom())
    return page()
  }

  /**
   * Due dita da [a0]/[b0] a [a1]/[b1] in [steps] passi da 16 ms, mosse nello stesso evento come sul vetro; prima una
   * sosta di [holdMs] con le dita giù e ferme.
   */
  private fun TouchInjectionScope.twoFingers(a0: Offset, b0: Offset, a1: Offset, b1: Offset, steps: Int = 24, holdMs: Long = 0) {
    down(0, a0)
    down(1, b0)
    if (holdMs > 0) {
      advanceEventTime(holdMs)
      move()
    }
    for (i in 1..steps) {
      val t = i / steps.toFloat()
      updatePointerTo(0, a0 + (a1 - a0) * t)
      updatePointerTo(1, b0 + (b1 - b0) * t)
      move()
    }
    up(0)
    up(1)
  }

  private fun pinchAndRead(what: String, gesture: TouchInjectionScope.(center: Offset) -> Unit): Int {
    val before = ready()
    val center = Offset(before.left + before.width * 0.55f, before.top + before.height * 0.3f)
    compose.onRoot().performTouchInput { gesture(center) }
    advance(900)
    val after = zoom()
    println("R6C1B pizzico $what: zoom $after%, pagina prima $before, dopo ${page()}")
    return after
  }

  @Test fun `il pizzico di lato ingrandisce la pagina`() {
    val z = pinchAndRead("di lato") { c ->
      twoFingers(c - Offset(80f, 0f), c + Offset(80f, 0f), c - Offset(240f, 0f), c + Offset(240f, 0f))
    }
    assertTrue("il pizzico di lato ingrandisce (zoom $z%)", z >= 200)
  }

  @Test fun `il pizzico in verticale ingrandisce la pagina`() {
    val z = pinchAndRead("in verticale") { c ->
      twoFingers(c - Offset(0f, 80f), c + Offset(0f, 80f), c - Offset(0f, 240f), c + Offset(0f, 240f))
    }
    assertTrue("il pizzico in verticale ingrandisce (zoom $z%)", z >= 200)
  }

  @Test fun `il pizzico con un dito fermo ingrandisce la pagina`() {
    val z = pinchAndRead("con un dito fermo") { c ->
      // Il pollice resta, l'indice va in diagonale verso l'alto a destra: il primo dito non si muove mai.
      twoFingers(c + Offset(-60f, 60f), c + Offset(60f, -60f), c + Offset(-60f, 60f), c + Offset(300f, -300f))
    }
    assertTrue("il pizzico con un dito fermo ingrandisce (zoom $z%)", z >= 200)
  }

  @Test fun `il pizzico dopo una sosta ingrandisce la pagina e non seleziona il testo`() {
    val z = pinchAndRead("dopo una sosta") { c ->
      // Le dita giù e ferme più a lungo della presa lunga (sulla riga del testo), poi si allargano.
      twoFingers(c - Offset(80f, 0f), c + Offset(80f, 0f), c - Offset(240f, 0f), c + Offset(240f, 0f), holdMs = 700)
    }
    assertTrue("il pizzico dopo una sosta ingrandisce (zoom $z%)", z >= 200)
    assertTrue("due dita non selezionano il testo", compose.onAllNodesWithText("Copia").fetchSemanticsNodes().isEmpty())
  }

  @Test fun `il punto sotto le dita resta sotto le dita, come in File di iOS`() {
    val before = ready()
    val center = Offset(before.left + before.width * 0.7f, before.top + before.height * 0.3f)
    val fx = (center.x - before.left) / before.width
    val fy = (center.y - before.top) / before.height
    compose.onRoot().performTouchInput {
      twoFingers(center - Offset(70f, 0f), center + Offset(70f, 0f), center - Offset(210f, 0f), center + Offset(210f, 0f))
    }
    advance(900)
    val after = page()
    val gx = (center.x - after.left) / after.width
    val gy = (center.y - after.top) / after.height
    println("R6C1B punto fermo: zoom ${zoom()}%, prima ($fx, $fy), dopo ($gx, $gy), pagina $before -> $after")
    assertTrue("ingrandita (zoom ${zoom()}%)", zoom() >= 200)
    assertTrue("di lato il punto sotto le dita resta lì: prima $fx, dopo $gx", abs(gx - fx) < 0.03f)
    assertTrue("in altezza il punto sotto le dita resta lì: prima $fy, dopo $gy", abs(gy - fy) < 0.03f)
  }

  @Test fun `dopo il pizzico la presa lunga seleziona la parola sotto il dito`() {
    val before = ready()
    // Il pizzico sulla parola «gatto» (caratteri 3–7, da 0,175 a 0,3 della pagina), all'altezza della riga.
    val center = Offset(before.left + before.width * 0.24f, before.top + before.height * 0.17f)
    compose.onRoot().performTouchInput {
      twoFingers(center - Offset(60f, 0f), center + Offset(60f, 0f), center - Offset(150f, 0f), center + Offset(150f, 0f))
    }
    advance(900)
    assertTrue("ingrandita (zoom ${zoom()}%)", zoom() >= 200)
    val after = page()
    val clipboard = ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("", "vuoto"))
    // La «a» di «gatto» (carattere 4).
    val at = Offset(after.left + after.width * (0.1f + 4 * 0.025f + 0.011f), after.top + after.height * 0.17f)
    println("R6C1B presa lunga dopo il pizzico a $at, pagina $after")
    compose.onRoot().performTouchInput { longClick(at) }
    advance(900)
    val copy = { compose.onAllNodesWithText("Copia").fetchSemanticsNodes().firstOrNull { SemanticsActions.OnClick in it.config } }
    waitFor("il menu della selezione dopo il pizzico") { copy() != null }
    val action = copy()!!.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(900)
    assertEquals("dopo il pizzico la presa lunga copia «gatto»", "gatto", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
  }

  // --- Le miniature ---------------------------------------------------------------------------------------------------

  private fun thumbnails(): List<SemanticsNode> = compose.onAllNodes(SemanticsMatcher("una miniatura") { n ->
    SemanticsActions.OnClick in n.config &&
      n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { Regex("Pagina \\d+ di 6").matches(it) }
  }).fetchSemanticsNodes()

  /** Le colonne della griglia: le miniature della prima fila. */
  private fun columns(): Int {
    val cells = thumbnails()
    if (cells.isEmpty()) return 0
    val top = cells.minOf { it.positionInRoot.y }
    return cells.count { abs(it.positionInRoot.y - top) < 2f }
  }

  private fun openThumbnails() {
    show(LinePdf(phrase, pages = 6))
    waitFor("il testo della pagina") { compose.onAllNodes(textNode(phrase)).fetchSemanticsNodes().isNotEmpty() }
    val capsule = compose.onAllNodes(SemanticsMatcher("la capsula delle miniature") { n ->
      n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Miniature delle pagine") &&
        SemanticsActions.OnClick in n.config
    }).fetchSemanticsNodes().first()
    val action = capsule.config[SemanticsActions.OnClick].action
    compose.runOnUiThread { action?.invoke() }
    Snapshot.sendApplyNotifications()
    advance(1500)
    waitFor("le miniature") { thumbnails().size >= 3 }
  }

  /** La maniglia del foglio: 21 dp in cima, sopra il margine di 17 dp della griglia. */
  private fun grabber(): Offset {
    val first = thumbnails().minBy { it.positionInRoot.y }
    val density = compose.density.density
    return Offset(compose.onRoot().fetchSemanticsNode().size.width / 2f, first.positionInRoot.y - (17f + 10.5f) * density)
  }

  @Test fun `le miniature hanno le stesse colonne a meta' foglio e in cima`() {
    openThumbnails()
    val medium = columns()
    val mediumTop = thumbnails().minOf { it.positionInRoot.y }
    // Toccata, la maniglia porta il foglio al detent dopo: in cima.
    val at = grabber()
    compose.onRoot().performTouchInput { click(at) }
    advance(1500)
    val largeTop = thumbnails().minOf { it.positionInRoot.y }
    val large = columns()
    println("R6C1B miniature: $medium colonne a metà (cima a $mediumTop), $large in cima (cima a $largeTop)")
    assertTrue("il foglio è salito ($mediumTop -> $largeTop)", largeTop < mediumTop - 100f)
    assertEquals("a 411 dp, in cima", 3, large)
    assertEquals("le colonne non dipendono dall'altezza del foglio", large, medium)
  }

  @Test fun `le colonne delle miniature non saltano mentre il foglio sale`() {
    openThumbnails()
    val mediumTop = thumbnails().minOf { it.positionInRoot.y }
    val seen = mutableListOf(columns())
    val tops = mutableListOf(mediumTop)
    // Toccata, la maniglia porta il foglio in cima: le colonne fotogramma per fotogramma. In Robolectric il foglio arriva
    // in cima già al primo fotogramma, quindi le larghezze intermedie (il rientro da 5 a 0 dp per lato) le prova
    // `R6c1bSheetColumnsTest` in engine-ui, sul conto delle colonne.
    val at = grabber()
    compose.onRoot().performTouchInput { click(at) }
    repeat(60) {
      advance(16)
      seen += columns()
      tops += thumbnails().minOf { it.positionInRoot.y }
    }
    advance(1000)
    seen += columns()
    val largeTop = thumbnails().minOf { it.positionInRoot.y }
    println("R6C1B colonne mentre il foglio sale: $seen; cime $tops")
    assertTrue("il foglio è salito in cima ($mediumTop -> $largeTop)", largeTop < mediumTop - 1000f)
    assertEquals("sempre le stesse colonne mentre il foglio sale: $seen", 1, seen.toSet().size)
    assertEquals("a 411 dp, 3 colonne", 3, seen.first())
  }
}
