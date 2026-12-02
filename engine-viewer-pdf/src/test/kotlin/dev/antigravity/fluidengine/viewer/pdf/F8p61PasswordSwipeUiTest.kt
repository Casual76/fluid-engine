package dev.antigravity.fluidengine.viewer.pdf

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.61 · E-44 di Pampa Archive: nel visore di una cartella, sulla pagina «Documento protetto» di un PDF con la password
 * (`pdf/pdf-password-aes256.pdf` del corpus), lo scorrimento orizzontale non passava al file dopo né a quello prima.
 * Qui tre PDF chiusi uno accanto all'altro (la sorgente finta: il PDF vero sta nel processo isolato, che sulla JVM non
 * c'è), e lo sfoglio parte da tre punti della richiesta: il vuoto sopra il titolo, il campo e «Apri». Il campo prende
 * solo il tocco.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class F8p61PasswordSwipeUiTest {
  @get:Rule val compose = createComposeRule()

  private class LockedPdf : FluidPageSource, FluidPagePassword {
    private var open by mutableStateOf(false)
    override val count: Int get() = if (open) 3 else 0
    override val countFinal: Boolean get() = open
    override val locked: Boolean get() = !open
    override suspend fun unlock(password: String): Boolean = (password == "segreta").also { open = it }
    override suspend fun size(index: Int) = IntSize(595, 842)
    override suspend fun render(index: Int, target: IntSize): ImageBitmap = ImageBitmap(target.width, target.height)
  }

  private val names = listOf("pdf-modulo-compilato.pdf", "pdf-password-aes256.pdf", "pdf-password-rc4.pdf")
  private val documents = names.map { LockedPdf() }
  private var settled = -1

  private fun show(initial: Int) {
    compose.setContent {
      FluidTheme(EngineSettings()) {
        FluidViewerInfoProvider({ FluidViewerInfo(FluidFileInfo(names[it], "application/pdf", 3400)) }) {
          FluidFileViewer(count = names.size, initial = initial, onBack = {}, content = { FluidViewerContent.Pages(documents[it]) },
            onPageChange = { settled = it }, modifier = Modifier.fillMaxSize())
        }
      }
    }
    settle()
  }

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
  }

  private fun waitFor(what: String, condition: () -> Boolean) {
    val ok = runCatching { compose.waitUntil(10_000) { condition() } }.isSuccess
    assertTrue("non arriva: $what (pagina ferma $settled)", ok)
  }

  private fun nodes(matcher: SemanticsMatcher): List<SemanticsNode> = compose.onAllNodes(matcher).fetchSemanticsNodes()

  /** Il nodo di [matcher] che sta a vista (il pager compone anche le pagine accanto). */
  private fun visible(matcher: SemanticsMatcher): Rect {
    val width = compose.onRoot().fetchSemanticsNode().size.width
    return nodes(matcher).map { it.boundsInRoot }.first { it.left >= 0f && it.right <= width + 1f }
  }

  private val heading = SemanticsMatcher("il titolo «Documento protetto»") {
    it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Documento protetto" } == true
  }
  private val field = hasSetTextAction()
  private val openButton = SemanticsMatcher("«Apri»") {
    // A campo vuoto «Apri» è spento: il tasto c'è, ma senza l'azione del tocco.
    it.config.getOrNull(SemanticsProperties.Text)?.any { t -> t.text == "Apri" } == true
  }

  /** Uno sfoglio orizzontale lungo il 70% dello schermo, all'altezza [y] (la riga di [from]). */
  private fun swipeFrom(from: Rect, left: Boolean) {
    val width = compose.onRoot().fetchSemanticsNode().size.width.toFloat()
    // Il campo e «Apri» sono larghi quanto la colonna: a 15% e 85% della larghezza si parte dentro.
    val startX = if (left) width * 0.85f else width * 0.15f
    val endX = if (left) width * 0.15f else width * 0.85f
    if (from.width > width / 2) assertTrue("si parte dentro $from", startX in from.left..from.right)
    val row = y
    compose.onRoot().performTouchInput { swipe(Offset(startX, row), Offset(endX, row), durationMillis = 250) }
    settle()
  }

  private var y = 0f

  @Test fun `from the empty area above the title the swipe goes to the next file`() {
    show(initial = 1)
    waitFor("la pagina della password") { nodes(heading).isNotEmpty() && settled == 1 }
    val title = visible(heading)
    y = title.top / 2f
    swipeFrom(title, left = true)
    waitFor("il file dopo") { settled == 2 }
    y = title.top / 2f
    swipeFrom(title, left = false)
    waitFor("di nuovo quello di prima") { settled == 1 }
  }

  @Test fun `a swipe that starts on the password field goes to the next and to the previous file`() {
    show(initial = 1)
    waitFor("il campo della password") { nodes(field).isNotEmpty() && settled == 1 }
    val box = visible(field)
    y = box.center.y
    swipeFrom(box, left = true)
    waitFor("il file dopo, partendo dal campo") { settled == 2 }
    y = visible(field).center.y
    swipeFrom(visible(field), left = false)
    waitFor("il file prima, partendo dal campo") { settled == 1 }
    y = visible(field).center.y
    swipeFrom(visible(field), left = false)
    waitFor("il primo file, partendo dal campo") { settled == 0 }
  }

  @Test fun `a swipe that starts on Open goes to the next file, and the field still takes the tap`() {
    show(initial = 1)
    waitFor("«Apri»") { nodes(openButton).isNotEmpty() && settled == 1 }
    val button = visible(openButton)
    y = button.center.y
    swipeFrom(button, left = true)
    waitFor("il file dopo, partendo da «Apri»") { settled == 2 }
    // Il tocco sul campo resta del campo: prende il fuoco, e si scrive.
    val box = visible(field)
    compose.onRoot().performTouchInput { click(box.center) }
    settle()
    val focused = nodes(field).firstOrNull { it.config.getOrNull(SemanticsProperties.Focused) == true }
    assertTrue("il campo ha il fuoco dopo il tocco", focused != null)
    assertEquals(2, settled)
  }
}
