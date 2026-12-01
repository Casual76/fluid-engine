package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.40 (M-06, Pampa Mail): il segno a inizio riga di una voce di menu. La colonna vale per tutte le righe del livello
 * se una sola ce l'ha (le etichette restano allineate), non per le tessere, e il pannello si allarga di lei come per
 * l'icona a destra. Densita' 1, cosi' i pixel sono dp.
 */
class F8p40MenuLeadingWidthTest {

  private val metrics = FluidMenuPanelMetrics(
    widthPx = 252f,
    rowHeightPx = 48f,
    paddingPx = 6f,
    sectionGapPx = 8f,
    radiusPx = 22f,
    gapPx = 10f,
    marginPx = 16f,
    edgeMinPx = 6f,
    refHeightPx = 240f,
  )

  private fun row(action: FluidContextAction) = FluidMenuEntry(action, FluidMenuCellKind.Row, false, 0)
  private fun tile(action: FluidContextAction) = FluidMenuEntry(action, FluidMenuCellKind.Tile, false, 0)

  @Test
  fun `una riga col segno da' la colonna a tutto il livello, una tessera no`() {
    val dot = FluidContextAction("Mario", leading = FluidContextLeading.Dot(Color(0xFF34C759))) {}
    val plain = FluidContextAction("Impostazioni") {}
    assertTrue(fluidMenuHasLeadingColumn(listOf(row(plain), row(dot))))
    assertFalse(fluidMenuHasLeadingColumn(listOf(row(plain), row(plain))))
    assertFalse(fluidMenuHasLeadingColumn(listOf(tile(dot), row(plain))))
  }

  @Test
  fun `il segno allarga il pannello di una colonna da 22 dp e dei 12 dall'etichetta`() {
    val without = fluidMenuPanelWidth(metrics, listOf(220f), hasIcon = false, hasCheck = false, density = 1f, hostWidthPx = 1080f)
    val with = fluidMenuPanelWidth(metrics, listOf(220f), hasIcon = false, hasCheck = false, density = 1f, hostWidthPx = 1080f, hasLeading = true)
    assertEquals(FluidMenuRowGlyph.value + FluidMenuRowGap.value, with - without, 0.01f)
    // Il livello lo legge dalle righe.
    val entries = listOf(row(FluidContextAction("Mario", leading = FluidContextLeading.Icon(Icons.Rounded.Delete)) {}))
    val level = fluidMenuLevelWidth(entries, metrics, { 220f }, { 0f }, 1f, 1080f)
    assertEquals(with, level, 0.01f)
  }
}
