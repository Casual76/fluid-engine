package dev.antigravity.fluidengine.sample.novita

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarRow
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarSection
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRail
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.79 (M-94, Pampa Mail) · Il testo grande nelle barre laterali. Al 200% una voce della barra laterale (e del pannello)
 * si leggeva «Posta in ar…» (`maxLines = 1`), e il rail spezzava «Raccolte» in «Racco / lte». Col testo grande le voci vanno
 * a capo **a parola intera** (due o tre righe), come una lista di iOS; al 100% non cambia niente.
 *
 * Sono le righe vere dentro un albero Compose vero: il testo lo misura Compose (`TextLayoutResult`), non una stima. Frasi
 * italiane e inglesi, perché le parole cambiano la lunghezza e dove si va a capo. La colonna è larga come una barra laterale
 * da 280 dp (la colonna delle cartelle di Mail sul tablet): il testo di una voce ha 178 dp, con l'icona e i margini della riga.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class F8p79LargeTextBarsTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Il testo del posto: la colonna meno i margini (12 + 12), l'icona (26) e la distanza (12): 178 dp, come in una barra da 280 dp. */
  private val column = 178.dp + 12.dp + 12.dp + 26.dp + 12.dp

  private fun show(fontScale: Float, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
          content()
        }
      }
    }
    compose.waitForIdle()
  }

  private fun layoutOf(text: String, index: Int = 0): TextLayoutResult {
    val nodes = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
    val results = mutableListOf<TextLayoutResult>()
    nodes[index].config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  /**
   * Il testo c'è tutto e a capo solo fra le parole: nessuna riga finisce coi puntini, nessuna parola è spezzata a metà.
   * [minLines] e [maxLines] dicono quante righe ci si aspetta.
   */
  private fun assertWhole(text: String, minLines: Int, maxLines: Int, index: Int = 0) {
    val l = layoutOf(text, index)
    assertTrue("«$text» sta su ${l.lineCount} righe, attese $minLines..$maxLines", l.lineCount in minLines..maxLines)
    assertFalse("«$text» esce dalla riga in altezza", l.didOverflowHeight)
    for (i in 0 until l.lineCount) assertFalse("«$text»: la riga $i finisce coi puntini", l.isLineEllipsized(i))
    assertEquals("«$text» si legge tutto", text.length, l.getLineEnd(l.lineCount - 1, visibleEnd = true))
    for (i in 0 until l.lineCount - 1) {
      val end = l.getLineEnd(i)
      val atSpace = text.getOrNull(end - 1)?.isWhitespace() == true || text.getOrNull(end)?.isWhitespace() == true
      assertTrue("«$text»: la riga $i finisce a meta' di una parola ($end)", atSpace)
    }
  }

  private fun rowHeight(tag: String): Dp = compose.onNodeWithTag(tag).getBoundsInRoot().height

  @Composable
  private fun Rows(vararg labels: String) {
    Column(Modifier.width(column)) {
      labels.forEachIndexed { i, label ->
        FluidSidebarRow(label, selected = i == 0, onClick = {}, icon = Icons.Rounded.Inbox, modifier = Modifier.testTag("row$i"))
      }
    }
  }

  @Test
  fun `al 200 per cento in italiano le voci vanno a capo a parola intera e la riga si alza`() {
    show(2f) { Rows("Bozze", "Posta in arrivo", "Messaggi contrassegnati", "Contrassegnati") }
    assertWhole("Bozze", 1, 1)
    assertWhole("Posta in arrivo", 2, 3)
    assertWhole("Messaggi contrassegnati", 2, 3)
    // Una parola sola, piu' larga di quanto il testo grande lascia: sta su una riga (piu' piccola), non e' tagliata ne' spezzata.
    assertWhole("Contrassegnati", 1, 1)
    val one = rowHeight("row0")
    val two = rowHeight("row1")
    assertTrue("la riga di due righe di testo e' piu' alta di quella da una ($two contro $one)", two >= one + 35.dp)
    assertTrue("e la riga da una resta alta quanto il testo grande la fa", one > FluidSidebarDefaults.RowHeight)
  }

  @Test
  fun `al 200 per cento in inglese lo stesso`() {
    show(2f) { Rows("Drafts", "Flagged messages", "Mail from your contacts", "Unsubscribable") }
    assertWhole("Drafts", 1, 1)
    assertWhole("Flagged messages", 2, 3)
    assertWhole("Mail from your contacts", 2, 3)
    assertWhole("Unsubscribable", 1, 1)
    assertTrue(rowHeight("row1") >= rowHeight("row0") + 35.dp)
  }

  @Test
  fun `a 130 per cento le voci lunghe vanno a capo, a 125 no`() {
    show(1.3f) { Rows("Messaggi in arrivo da tutte le caselle") }
    assertWhole("Messaggi in arrivo da tutte le caselle", 2, 3)
  }

  @Test
  fun `a 125 per cento la voce e' quella di sempre, una riga coi puntini`() {
    show(1.25f) { Rows("Messaggi in arrivo da tutte le caselle di tutti gli account") }
    val l = layoutOf("Messaggi in arrivo da tutte le caselle di tutti gli account")
    assertEquals(1, l.lineCount)
    assertTrue("coi puntini, come prima", l.isLineEllipsized(0))
  }

  @Test
  fun `al 100 per cento non cambia niente, una riga alta 44 dp anche per una frase lunghissima`() {
    show(1f) {
      Column(Modifier.width(column)) {
        FluidSidebarRow(
          "Messaggi in arrivo da tutte le caselle di tutti gli account",
          selected = false, onClick = {}, modifier = Modifier.testTag("long"),
        )
        FluidSidebarRow("Posta in arrivo", selected = false, onClick = {}, modifier = Modifier.testTag("short"))
      }
    }
    val l = layoutOf("Messaggi in arrivo da tutte le caselle di tutti gli account")
    assertEquals(1, l.lineCount)
    assertTrue(l.isLineEllipsized(0))
    assertEquals(FluidSidebarDefaults.RowHeight, rowHeight("long"))
    assertEquals(FluidSidebarDefaults.RowHeight, rowHeight("short"))
  }

  @Test
  fun `il titolo di una sezione al 200 per cento va a capo fra le parole`() {
    show(2f) {
      Column(Modifier.width(column)) {
        FluidSidebarSection(title = "Tutte le caselle di posta di tutti gli account", uppercase = false)
        FluidSidebarSection(title = "Account", detail = "anna.rossi@esempio.it", uppercase = false)
      }
    }
    assertWhole("Tutte le caselle di posta di tutti gli account", 2, 4)
  }

  // --- Il rail -----------------------------------------------------------------------------------------

  private fun items(vararg labels: String) = labels.mapIndexed { i, label ->
    FluidTabItem(route = "r$i", label = label, icon = if (i % 2 == 0) Icons.Rounded.Folder else Icons.Rounded.Settings)
  }

  private fun showRail(fontScale: Float, vararg labels: String) = show(fontScale) {
    val backdrop = rememberGlassBackdrop()
    FluidTabRail(items(*labels), selectedRoute = "r0", onSelect = {}, backdrop = backdrop, modifier = Modifier.fillMaxHeight())
  }

  /** Il disegno del nome di una scheda del rail: il nodo della scheda vera (la copia ad accento e la gemella piena sono mute). */
  private fun railLabel(text: String): TextLayoutResult {
    val nodes = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
    val candidates = nodes.filter { SemanticsActions.GetTextLayoutResult in it.config }
    assertTrue("«$text» non e' nel rail", candidates.isNotEmpty())
    val results = mutableListOf<TextLayoutResult>()
    candidates.first().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
    return results.single()
  }

  @Test
  fun `al 200 per cento in italiano il rail non spezza Raccolte a meta'`() {
    showRail(2f, "Posta", "Raccolte", "Chat", "Archivio")
    for (word in listOf("Posta", "Raccolte", "Chat", "Archivio")) {
      val l = railLabel(word)
      assertEquals("«$word» sta su una riga: nessuna parola spezzata (taglia ${l.layoutInput.style.fontSize}, larga ${l.size})", 1, l.lineCount)
      assertEquals("«$word» si legge tutta", word.length, l.getLineEnd(0, visibleEnd = true))
    }
    // Tutte le schede hanno la stessa taglia. La taglia e' in sp e il telefono la moltiplica per 2: in dp non scende sotto
    // quella del 100% (11) e sta sotto il testo grande intero (22), perche' la parola piu' lunga ci stia.
    val sizes = listOf("Posta", "Raccolte", "Chat", "Archivio").map { railLabel(it).layoutInput.style.fontSize.value * 2f }
    assertEquals("la stessa taglia per tutte", 1, sizes.distinct().size)
    assertTrue("mai sotto la taglia del 100%: ${sizes[0]} dp", sizes[0] >= 11f - 0.01f)
    assertTrue("piu' piccola del testo grande intero (22 dp): ${sizes[0]} dp", sizes[0] < 22f)
  }

  @Test
  fun `al 200 per cento in inglese il rail non spezza le parole`() {
    showRail(2f, "Inbox", "Collections", "Chat", "Settings")
    for (word in listOf("Inbox", "Collections", "Chat", "Settings")) {
      val l = railLabel(word)
      assertEquals("«$word» sta su una riga", 1, l.lineCount)
      assertEquals("«$word» si legge tutta", word.length, l.getLineEnd(0, visibleEnd = true))
    }
  }

  @Test
  fun `un nome di piu' parole nel rail va a capo fra le parole`() {
    showRail(2f, "Posta in arrivo", "Raccolte")
    val l = railLabel("Posta in arrivo")
    assertTrue("a capo: ${l.lineCount} righe", l.lineCount in 2..3)
    assertEquals(1, railLabel("Raccolte").lineCount)
    for (i in 0 until l.lineCount - 1) {
      val end = l.getLineEnd(i)
      val text = "Posta in arrivo"
      assertTrue("la riga $i finisce a meta' di una parola ($end)", text[end - 1].isWhitespace() || text[end].isWhitespace())
    }
  }

  @Test
  fun `al 100 per cento il rail e' quello di sempre, taglia 11 sp per tutti`() {
    showRail(1f, "Posta", "Raccolte", "Chat", "Impostazioni")
    for (word in listOf("Posta", "Raccolte", "Chat")) {
      val l = railLabel(word)
      assertEquals(1, l.lineCount)
      assertEquals(11f, l.layoutInput.style.fontSize.value, 0.01f)
    }
  }
}
