package dev.antigravity.fluidengine.sample.adaptive

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import dev.antigravity.fluidengine.sample.isDockedTitle
import dev.antigravity.fluidengine.sample.isLargeTitle
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.107 · Il controllo di Pampa Mail sul Tab S9 del 5/12 (R28, scena 2b, 12:38): dopo aver aperto e chiuso qualche mail
 * con la lista in cima, **scorrendo la lista col dito** il titolo grande se ne va ma il titolo piccolo «Po… ⌄» non compare
 * accanto al campo, finché non si chiude una mail o non si fa il giro Chat → Posta.
 *
 * Qui la stessa sequenza nel guscio di F8.103, col vetro di riserva (che si disegna): lista in cima, due mail aperte e
 * chiuse, poi un trascinamento vero col dito (non l'azione di scorrimento), e l'inchiostro scuro sul posto del titolo
 * agganciato (il suo nodo, nella riga della barra). Per confronto, lo stesso dopo l'azione di scorrimento. Le immagini e i
 * numeri in `build/f8-107/dito/`.
 *
 * **In Robolectric il difetto non si riproduce**, né sulla base `base-r29i` né con F8.107: il titolo agganciato c'è e si
 * disegna. Resta come guardia; la causa sul tablet (vetro vero, RenderThread) è da cercare a parte.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p107FingerScrollTitleTest : F8p103ShellTest() {
  private val out = File("build/f8-107/dito").apply { mkdirs() }

  private fun listMatcher() = SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config } and
    hasAnyDescendant(hasText("Giulio Fontana", substring = true))

  /** L'inchiostro dove sta il titolo agganciato, e se il titolo grande è ancora sotto la barra. */
  private fun look(label: String): Pair<Int, String> {
    val image = frame() ?: error("la copia della finestra non riesce")
    val column = listColumn() ?: error("la colonna della lista non c'è")
    val large = nodes(hasText("Posta in arrivo") and isLargeTitle).firstOrNull()?.boundsInRoot
    // Il titolo agganciato: nella colonna della lista (la voce della barra laterale ha lo stesso testo) e largo più di zero.
    val docked = nodes(hasText("Posta in arrivo") and isDockedTitle).map { it.boundsInRoot }
      .firstOrNull { it.top < 130f && it.width > 0f && it.left >= column.left }
    val box = docked?.let { pixels(image, Rect(it.left, 0f, it.right, BarRowPx)) }
    val ink = box?.let { ink(image, it) } ?: 0
    save(image, File(out, "$label.png"))
    image.recycle()
    val note = "$label: inchiostro del titolo agganciato $ink nel riquadro $box · nodo agganciato $docked · titolo grande $large · " +
      "lista a ${shell.list?.firstVisibleItemIndex}/${shell.list?.firstVisibleItemScrollOffset}"
    println("F8.107 dito $note")
    return ink to note
  }

  private fun drag(distancePx: Float, millis: Long) {
    compose.onNode(listMatcher()).performTouchInput {
      swipe(Offset(centerX, centerY + distancePx / 2), Offset(centerX, centerY - distancePx / 2), millis)
    }
    settle(1_500)
  }

  private fun openAndCloseAtTop() {
    repeat(2) {
      shell.open = "mail-1"
      settle(1_500)
      shell.open = null
      settle(1_500)
    }
  }

  private fun write(name: String, lines: List<String>) = File(out, "$name.txt").writeText(lines.joinToString("\n") + "\n")

  @Test fun `trascinando col dito dopo aver aperto e chiuso una mail il titolo agganciato si vede`() {
    show(healthy = false)
    val notes = mutableListOf<String>()
    openAndCloseAtTop()
    notes += look("cima").second
    drag(distancePx = 300f, millis = 300)
    val (afterDrag, note) = look("dopo-il-dito")
    notes += note
    write("dopo-aperture", notes)
    assertTrue("col dito il titolo agganciato non si vede\n${notes.joinToString("\n")}", afterDrag > Seen)
  }

  @Test fun `trascinando col dito appena aperta la Posta il titolo agganciato si vede`() {
    show(healthy = false)
    val notes = mutableListOf<String>()
    drag(distancePx = 300f, millis = 120)
    val (afterDrag, note) = look("dito-subito")
    notes += note
    // Per confronto: l'azione di scorrimento (quella delle prove di F8.103).
    scroll()
    notes += look("azione").second
    write("subito", notes)
    assertTrue("col dito il titolo agganciato non si vede\n${notes.joinToString("\n")}", afterDrag > Seen)
  }

  private companion object {
    /** La riga della barra in alto, in px (46 dp a 1,5). */
    const val BarRowPx = 69f

    /** «Po…» e il disco: ben più di qualche pixel scuro del fondo velato. */
    const val Seen = 40
  }
}
