package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F8.71 (M-80, M-81, Pampa Mail): le voci del menu vanno a capo col testo grande, e il segno a inizio riga puo' essere un
 * avatar. Qui la parte pura: fin quante righe, quanto resta al testo di una riga, chi misura, e l'altezza delle celle. Un
 * menu che sta su una riga deve avere le celle di prima, al bit: le prove e i bilanci del menu misurano quelle.
 */
class F8p71MenuWrapTest {

  private val metrics = FluidMenuStructureMetrics(
    rowHeightPx = 100f,
    subtitleRowHeightPx = 140f,
    tileHeightPx = 120f,
    paddingPx = 10f,
    sectionGapPx = 20f,
    labelLinePx = 48f,
    subtitleLinePx = 40f,
  )

  private fun entries(vararg actions: FluidContextAction) =
    fluidMenuEntries(actions.toList(), FluidMenuElementSize.Large, reversed = false)

  @Test
  fun `M-80 - al testo di serie l'etichetta resta su una riga e il sottotitolo va a capo una volta, col testo grande tre righe`() {
    assertEquals(FluidMenuWrapLimits(label = 1, subtitle = 2), fluidMenuWrapLimits(1f))
    assertEquals(FluidMenuWrapLimits(label = 1, subtitle = 2), fluidMenuWrapLimits(1.15f))
    assertEquals(FluidMenuWrapLimits(label = 3, subtitle = 3), fluidMenuWrapLimits(FluidMenuLargeTextScale))
    // F8.71b (M-98): dal 150% nessun tetto (vedi F8p71bMenuScrollTest).
    assertEquals(FluidMenuWrapLimits(label = FluidMenuNoLineLimit, subtitle = FluidMenuNoLineLimit), fluidMenuWrapLimits(2f))
  }

  @Test
  fun `M-80 - al testo resta la riga meno i lati e le colonne che la riga disegna`() {
    val side = 16
    val column = 22 + 12
    val plain = entries(FluidContextAction("Impostazioni") {}).single()
    assertEquals(300 - 32, fluidMenuTextWidthPx(plain, leadingColumn = false, rowWidthPx = 300, sidePx = side, columnPx = column))
    // La colonna del segno vale anche per chi non ha il segno, se il livello ce l'ha.
    assertEquals(300 - 32 - column, fluidMenuTextWidthPx(plain, leadingColumn = true, rowWidthPx = 300, sidePx = side, columnPx = column))
    val full = entries(FluidContextAction("Griglia", icon = FluidIcons.Settings, selected = true) {}).single()
    assertEquals(300 - 32 - 3 * column, fluidMenuTextWidthPx(full, leadingColumn = true, rowWidthPx = 300, sidePx = side, columnPx = column))
    // L'intestazione di un sottomenu ha il gallone, mai la spunta.
    val parent = FluidContextAction("Ordina", selected = true, children = listOf(FluidContextAction("Per data") {})) {}
    val header = fluidMenuSubmenuEntries(parent, reversed = false).first()
    assertEquals(FluidMenuCellKind.Header, header.kind)
    assertEquals(300 - 32 - column, fluidMenuTextWidthPx(header, leadingColumn = false, rowWidthPx = 300, sidePx = side, columnPx = column))
  }

  /** Una misura finta: [perLine] caratteri per riga ogni 100 px, fino a `maxLines`. Ricorda chi ha chiesto cosa. */
  private class FakeMeasure(val perLine: Int = 10) {
    val asked = mutableListOf<String>()

    fun measure(text: String, header: Boolean, subtitle: Boolean, widthPx: Int, maxLines: Int): Int {
      asked += (if (subtitle) "s:" else if (header) "h:" else "l:") + text
      val chars = (widthPx / 100) * perLine
      val lines = (text.length + chars - 1) / chars
      return lines.coerceIn(1, maxLines)
    }
  }

  @Test
  fun `M-80 - al testo di serie si misurano i sottotitoli (e l'etichetta solo se il sottotitolo va a capo), col testo grande anche le etichette`() {
    val list = entries(
      FluidContextAction("Account Pampa del telefono di Alessio", subtitle = "Tema, vetro e icona con Pampa Store, in ogni app") {},
      FluidContextAction("Impostazioni", icon = FluidIcons.Settings, startsSection = true) {},
    )
    val normal = FakeMeasure()
    val wrapNormal = FluidMenuTextWrap.counting(fluidMenuWrapLimits(1f), sidePx = 16, columnPx = 34, measure = normal::measure)
    // 332 px di riga: 300 di testo, 30 caratteri per riga.
    val lines = wrapNormal.lines(list, panelWidthPx = 332f)
    // F8.71b: il sottotitolo va a capo, quindi si misura anche l'etichetta (su una riga), per l'altezza della riga.
    assertEquals(listOf("s:Tema, vetro e icona con Pampa Store, in ogni app", "l:Account Pampa del telefono di Alessio"), normal.asked)
    assertArrayEquals(intArrayOf(1, 1), lines.label)
    assertArrayEquals(intArrayOf(2, 1), lines.subtitle)

    val large = FakeMeasure()
    val wrapLarge = FluidMenuTextWrap.counting(fluidMenuWrapLimits(2f), sidePx = 16, columnPx = 34, measure = large::measure)
    val big = wrapLarge.lines(list, panelWidthPx = 332f)
    assertArrayEquals(intArrayOf(2, 1), big.label)
    assertArrayEquals(intArrayOf(2, 1), big.subtitle)
    // «Impostazioni» ha l'icona: il suo testo ha 34 px in meno, e ci sta lo stesso.
    assertTrue(large.asked.contains("l:Impostazioni"))
  }

  @Test
  fun `M-80 - la riga che va a capo si alza di una riga di testo per ogni riga in piu', le altre restano com'erano al bit`() {
    val list = entries(
      FluidContextAction("Account Pampa", subtitle = "Tema, vetro e icona con Pampa Store") {},
      FluidContextAction("Posta in arrivo") {},
      FluidContextAction("Impostazioni", startsSection = true) {},
    )
    val before = fluidMenuStructure(list, metrics)
    // Tutto su una riga: le celle di prima, al bit, anche passando le righe.
    val ones = FluidMenuTextLines(intArrayOf(1, 1, 1), intArrayOf(1, 1, 1))
    val single = fluidMenuStructure(list, metrics, ones)
    assertTrue(ones.single)
    assertArrayEquals(before.tops, single.tops, 0f)
    assertArrayEquals(before.heights, single.heights, 0f)
    assertEquals(before.height, single.height, 0f)

    // L'etichetta su due righe e il sottotitolo su tre: +48 e +2 × 40.
    val wrapped = fluidMenuStructure(list, metrics, FluidMenuTextLines(intArrayOf(2, 3, 1), intArrayOf(3, 3, 1)))
    assertEquals(140f + 48f + 80f, wrapped.heights[0], 0f)
    // «Posta in arrivo» non ha sottotitolo: le righe del sottotitolo non contano.
    assertEquals(100f + 2 * 48f, wrapped.heights[1], 0f)
    assertEquals(100f, wrapped.heights[2], 0f)
    assertArrayEquals(intArrayOf(2, 3, 1), wrapped.labelLines)
    assertArrayEquals(intArrayOf(3, 1, 1), wrapped.subtitleLines)
    // Le celle sotto scendono di quanto sono cresciute quelle sopra, e la banda della sezione con loro.
    val grown = (48f + 80f) + 2 * 48f
    assertEquals(before.tops[2] + grown, wrapped.tops[2], 0f)
    assertEquals(before.sectionBands[0] + grown, wrapped.sectionBands[0], 0f)
    assertEquals(before.height + grown, wrapped.height, 0f)
    assertFalse(fluidMenuCellsUniform(wrapped))
  }

  @Test
  fun `M-80 - le tessere della fila non vanno a capo`() {
    val actions = listOf(
      FluidContextAction("Copia", icon = FluidIcons.Settings) {},
      FluidContextAction("Incolla", icon = FluidIcons.Settings) {},
      FluidContextAction("Elimina", startsSection = true) {},
    )
    val list = fluidMenuEntries(actions, FluidMenuElementSize.Small, reversed = false)
    assertEquals(FluidMenuCellKind.Tile, list[0].kind)
    val before = fluidMenuStructure(list, metrics)
    val wrapped = fluidMenuStructure(list, metrics, FluidMenuTextLines(intArrayOf(3, 3, 2), intArrayOf(3, 3, 3)))
    assertEquals(before.heights[0], wrapped.heights[0], 0f)
    assertEquals(before.heights[1], wrapped.heights[1], 0f)
    assertEquals(1, wrapped.labelLines[0])
    assertEquals(before.heights[2] + 48f, wrapped.heights[2], 0f)
  }

  @Test
  fun `M-81 - l'avatar e' un segno a inizio riga, e la colonna c'e' per tutte`() {
    val avatar = FluidContextLeading.Avatar("Alessio Pampaloni", key = "acc_1")
    assertEquals("acc_1", avatar.key)
    assertEquals(Color.Unspecified, avatar.color)
    assertEquals("la chiave di serie e' il nome", "Mario", FluidContextLeading.Avatar("Mario").key)
    val list = entries(
      FluidContextAction("Alessio Pampaloni", subtitle = "Account Pampa", leading = avatar) {},
      FluidContextAction("Impostazioni", startsSection = true) {},
    )
    assertTrue(fluidMenuHasLeadingColumn(list))
  }
}
