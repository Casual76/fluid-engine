package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · Prove unitarie pure per i nuovi componenti UI del pacchetto 16:
 * - E-116 ([FluidSearchPickerSheet]): ordinamento `featured`, filtro per categoria, ricerca multi-parola senza accenti
 *   su 380 voci e testo badge;
 * - E-121 ([FluidSettingsPanes]): soglia esatta a 840 dp (839 dp una colonna, 840 dp due pannelli).
 */
class R38ArchiveUiComponentsTest {
  @Test fun `E-116 porta le sezioni featured in cima e filtra 380 voci senza accenti e per badge`() {
    val families = (1..7).map { g ->
      val items = (1..53).map { i ->
        val id = if (g == 7 && i == 53) "last-accent" else "g$g-$i"
        val title = if (id == "last-accent") "Città JSON-LD" else "Formato $g.$i"
        FluidSearchResultItem(id = id, title = title, subtitle = "Gruppo $g", categoryId = "fam-$g")
      }
      FluidSearchPickerSection(id = "fam-$g", title = "Famiglia $g", items = items)
    }
    val featured = FluidSearchPickerSection(
      id = "consigliati",
      title = "Consigliati",
      featured = true,
      items = (1..9).map { i ->
        FluidSearchResultItem(id = "rec-$i", title = "Top $i", subtitle = "Consigliato", categoryId = "fam-1")
      },
    )
    // 7 * 53 + 9 = 380 voci, con Consigliati passato in fondo.
    val all = families + featured
    assertEquals(380, all.sumOf { it.items.size })
    val badges = mapOf("last-accent" to FluidSearchPickerBadge("Offline", Color(0xFF2E7D32)))

    val unfiltered = fluidSearchPickerFilterSections(all, query = "", selectedCategoryId = null, badges = badges)
    assertEquals("consigliati", unfiltered.first().id)
    assertEquals(8, unfiltered.size)

    val byCategory = fluidSearchPickerFilterSections(all, query = "", selectedCategoryId = "fam-3", badges = badges)
    assertEquals(listOf("fam-3"), byCategory.map { it.id })

    val byAccentAndBadge = fluidSearchPickerFilterSections(
      all,
      query = "citta offline",
      selectedCategoryId = null,
      badges = badges,
    )
    assertEquals(1, byAccentAndBadge.size)
    assertEquals(listOf("last-accent"), byAccentAndBadge.single().items.map { it.id })
  }

  @Test fun `E-121 usa la soglia esatta di 840 dp per i due pannelli`() {
    assertEquals(840.dp, FluidSettingsPanesDefaults.TwoPaneBreakpoint)
    assertFalse(fluidListDetailLayout(839.dp, FluidSettingsPanesDefaults.Sizes).twoPane)
    val at840 = fluidListDetailLayout(840.dp, FluidSettingsPanesDefaults.Sizes)
    assertTrue(at840.twoPane)
    assertEquals(360.dp, at840.listWidth)
    assertEquals(480.dp, at840.detailWidth)
  }
}
