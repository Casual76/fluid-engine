package dev.antigravity.fluidengine.sample.novita

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R6 · C4 · Il calendario della galleria, i due rilievi di Sol in `review/R6/w4/sol.md`:
 *
 * - **5**: un periodo di un giorno (lo stesso giorno toccato due volte) si chiudeva senza che TalkBack sentisse un cambio:
 *   dopo il primo e dopo il secondo gesto il giorno diceva «inizio dell'intervallo». Ora dopo il secondo dice che il periodo
 *   comincia e finisce lì.
 * - **6**: «I giorni da giustificare» scriveva «1 giorni» con un giorno solo acceso.
 *
 * I tocchi sono quelli di TalkBack (l'azione del nodo), come in [F8p35RangeCapsuleTest]. R6-C4b aggiunge le iniziali
 * col testo grande, viste tagliate sul Tab S9.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R6c4CalendarTest : R4EgPhoneBase() {

  @Test fun unPeriodoDiUnGiornoCambiaStatoAlSecondoGesto() {
    mount("calendario-intervallo", dark = false)
    // La scena parte dal 9 al 20: il primo tocco ricomincia, il secondo sullo stesso giorno chiude il periodo.
    tapDay(12)
    assertEquals("dopo il primo gesto", "inizio dell'intervallo", state(12))
    assertEquals("dopo il primo gesto il giorno è scelto", true, dayNode(12).config.getOrNull(SemanticsProperties.Selected))
    tapDay(12)
    assertEquals("la scena dice il periodo chiuso", "Dal 12/11 al 12/11: 1 giorno, 24 ore", readout())
    assertEquals("dopo il secondo gesto TalkBack sente che il periodo comincia e finisce qui", "inizio e fine dell'intervallo",
      state(12))
    // Un periodo di due giorni resta come prima: l'inizio e la fine, ognuno col suo stato.
    tapDay(12)
    tapDay(13)
    assertEquals("inizio dell'intervallo", state(12))
    assertEquals("fine dell'intervallo", state(13))
  }

  @Test fun iGiorniSparsiContanoUnGiornoAlSingolare() {
    mount("calendario-giorni", dark = false)
    assertEquals("due giorni", "2 giorni: 12/11, 21/11", readout())
    tapDay(21)
    assertEquals("un giorno", "1 giorno: 12/11", readout())
    tapDay(12)
    assertEquals("nessuno", "Nessun giorno", readout())
  }

  /**
   * R6 · C4b (Tab S9, `sessioni/unione-r11/tablet/tablet.md`, punto 2): al 200% di sistema la parte bassa di «LUN», «MAR»,
   * «MER» e «GIO» era tagliata. La fila delle iniziali era alta 20 dp fissi e la riga del testo, al 200%, ne vuole 32: il
   * testo si impaginava in 20 dp e si tagliava. Al 130% e al 200% ogni iniziale sta intera nella sua riga.
   */
  @Test fun leInizialiStannoIntereColTestoGrande() {
    val problems = ArrayList<String>()
    for (scale in listOf(1.3f, 2f)) {
      mount(null, dark = false) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
          NewElementsPageAt(onBack = {}, initial = "calendario-intervallo")
        }
      }
      for (letter in listOf("LUN", "MAR", "MER", "GIO", "VEN", "SAB", "DOM")) {
        val node = compose.onAllNodesWithText(letter, useUnmergedTree = true).fetchSemanticsNodes().single()
        val results = ArrayList<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val layout = results.single()
        if (layout.didOverflowHeight) {
          problems += "$letter al ${(scale * 100).toInt()}%: la riga vuole ${layout.multiParagraph.height / px} dp, ne ha ${layout.size.height / px}"
        }
      }
    }
    assertTrue("iniziali tagliate in basso:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  private fun readout(): String = compose.onNodeWithTag(F8p8Tags.Readout, useUnmergedTree = true).fetchSemanticsNode()
    .config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()

  private fun state(day: Int): String? = dayNode(day).config.getOrNull(SemanticsProperties.StateDescription)

  private fun dayNode(day: Int): SemanticsNode = compose.onAllNodes(
    SemanticsMatcher("il giorno $day novembre") { node ->
      node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == "$day novembre" || it.startsWith("$day novembre,") } == true
    },
  ).fetchSemanticsNodes().first()

  private fun tapDay(day: Int) {
    val node = dayNode(day)
    compose.runOnUiThread { node.config[SemanticsActions.OnClick].action?.invoke() }
    advance(400)
  }
}
