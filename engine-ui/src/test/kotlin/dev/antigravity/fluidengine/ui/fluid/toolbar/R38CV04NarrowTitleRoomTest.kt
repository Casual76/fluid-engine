package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.runtime.mutableStateOf
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.fluidSearchTitleDocked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · CV-04 (ClasseViva, la ricerca nella barra; nella coda R38 era scritto «CV-02», numero già usato in R36 per le
 * notifiche). Nei pannelli stretti (~360 dp) la ricerca della barra in alto teneva il posto del titolo agganciato anche col
 * titolo grande in vista (D-91, F8.107): restava un buco che sembrava un tasto mancante.
 *
 * **La regola (D1 a di Alessio, resa continua):** il campo vale `max(free − posto del titolo, min(pavimento, free))`, con
 * pavimento **120 dp col titolo agganciato** (F8.107) e **200 dp col titolo grande ancora in vista**. Sopra i 200 dp D-91
 * resta com'è; sotto, il campo prende il posto del titolo fino a 200 dp, **senza salti** in `free`: il segno del sync che nasce
 * o se ne va, la colonna che si muove, non lo fanno saltare. Il campo non diventa mai la lente (D-82 di Mail). Il titolo si
 * aggancia a 0,5 e si stacca a 0,4 (isteresi).
 */
internal class R38CV04NarrowTitleRoomTest {
  private val spec = FluidSearchSpec("", {}).copy(placement = FluidSearchPlacement.TopBar, behavior = FluidSearchBehavior.AlwaysVisible)
  private val avatar = FluidToolbarModel(listOf(FluidToolbarItem("account", placement = FluidToolbarPlacement.PinnedTrailing)))
  private val withSync = FluidToolbarModel(listOf(
    FluidToolbarItem("sync", placement = FluidToolbarPlacement.Trailing),
    FluidToolbarItem("account", placement = FluidToolbarPlacement.PinnedTrailing),
  ))
  private val metrics = fluidToolbarMetrics()

  /** Col solo avatar la riga libera è la barra meno 90 dp. Il posto del titolo è la sua larghezza più 16 dp di respiro. */
  private fun pose(title: Float, width: Float, docked: Boolean?, active: Boolean = false, model: FluidToolbarModel = avatar) = ToolbarSearch(
    spec.copy(active = active), FluidToolbarBar.Top, true, titleWidthDp = title,
    titleDocked = if (docked == null) TitleAlwaysDocked else mutableStateOf(docked),
  ).layout(model, width, metrics)

  private fun field(title: Float, width: Float, docked: Boolean, model: FluidToolbarModel = avatar) = pose(title, width, docked, model = model).width

  @Test fun `i pavimenti sono 120 dp agganciato e 200 dp col titolo grande in vista`() {
    assertEquals(120f, ToolbarSearchTitledFieldMin.value, 0f)
    assertEquals(200f, ToolbarSearchNarrowFieldMin.value, 0f)
    assertEquals(120f, toolbarSearchFieldFloor(docked = true), 0f)
    assertEquals(200f, toolbarSearchFieldFloor(docked = false), 0f)
  }

  @Test fun `a 360 dp con un titolo medio il buco si chiude - il campo prende il posto del titolo fino a 200 dp`() {
    // Il caso di ClasseViva: titolo da 100 dp. Col posto del titolo il campo era 154, e restava un buco di 116 dp.
    val undocked = field(100f, 360f, docked = false)
    val docked = field(100f, 360f, docked = true)
    val alone = field(0f, 360f, docked = false)
    assertEquals("col titolo grande in vista il campo arriva a 200", 200f, undocked, 0.01f)
    assertEquals("agganciato è quello di D-91", 154f, docked, 0.01f)
    assertTrue("il buco che resta (${alone - undocked}) è minore di quello di prima (${alone - docked})", alone - undocked < alone - docked)
  }

  @Test fun `a 360 dp con un titolo lungo il campo prende 200 dp e agganciato si ferma a 120`() {
    val undocked = field(180f, 360f, docked = false)
    val docked = field(180f, 360f, docked = true)
    assertEquals(200f, undocked, 0.01f)
    assertEquals(ToolbarSearchTitledFieldMin.value, docked, 0.01f)
  }

  @Test fun `Mail sul Tab S9 - agganciato il campo di D-91 e il titolo intero, col titolo grande 200 dp`() {
    val undocked = pose(180f, 426f, docked = false)
    val docked = pose(180f, 426f, docked = true)
    assertEquals("col titolo grande 200 dp", 200f, undocked.width, 0.01f)
    assertEquals("agganciato 140 dp: lo spazio che il titolo lascia", 140f, docked.width, 0.01f)
    assertEquals("il titolo intero col suo respiro sta fra il margine e il campo", metrics.edgeMarginDp + 180f + 16f, docked.left, 0.5f)
  }

  @Test fun `sopra i 200 dp resta D-91 - agganciato o no il campo e' lo stesso`() {
    // Il campo di D-91 supera i 200 dp da 486 dp in su (col solo avatar, titolo da 180): 90 di riga + 196 di titolo + 200.
    for (width in listOf(486f, 520f, 600f, 840f, 1200f)) {
      val undocked = pose(180f, width, docked = false)
      val docked = pose(180f, width, docked = true)
      assertEquals("barra da $width dp: stessa riga mentre si scorre", docked.width, undocked.width, 0.01f)
      assertEquals(docked.left, undocked.left, 0.01f)
      assertTrue("e il posto del titolo c'e' (${undocked.left})", undocked.left >= metrics.edgeMarginDp + 180f + 16f - 0.5f)
    }
  }

  @Test fun `il campo e' continuo e non decresce al crescere della riga, in ogni stato`() {
    // Nessun salto: l'avanzata di 1 dp della barra sposta il campo di 0..1 dp, mai di più, mai all'indietro. Vale ai confini
    // di prima (399 e 400 dp: allora saltava di 189 dp).
    for (docked in listOf(false, true)) for (title in listOf(0f, 40f, 100f, 140f, 180f, 240f)) {
      var previous = field(title, 300f, docked)
      var width = 301f
      while (width <= 900f) {
        val now = field(title, width, docked)
        assertTrue("titolo $title, agganciato $docked, ${width - 1} -> $width dp: $previous -> $now", now - previous >= -0.01f && now - previous <= 1.01f)
        previous = now
        width += 1f
      }
    }
  }

  @Test fun `il segno del sync che compare non fa crescere ne saltare il campo`() {
    // Un tasto che arriva toglie 58 dp alla riga libera: il campo può solo accorciarsi, di quanto serve, mai crescere.
    for (docked in listOf(false, true)) for (title in listOf(40f, 100f, 180f, 240f)) for (width in listOf(320f, 360f, 399f, 400f, 426f, 600f)) {
      val before = field(title, width, docked)
      val after = field(title, width, docked, model = withSync)
      assertTrue("titolo $title, agganciato $docked, $width dp: $before -> $after", after <= before + 0.5f)
      assertTrue("e di non piu' dei 58 dp del segno ($before -> $after)", before - after <= 58f + 0.5f)
    }
  }

  @Test fun `col titolo grande in vista il campo non e' mai piu' corto che agganciato`() {
    for (title in listOf(40f, 100f, 180f, 240f)) for (width in listOf(320f, 360f, 399f, 400f, 426f, 600f)) {
      assertTrue("titolo $title, $width dp", field(title, width, docked = false) >= field(title, width, docked = true) - 0.01f)
    }
  }

  @Test fun `senza il segnale del titolo il campo e' quello di D-91, come prima`() {
    // Le barre che non lo danno (il visore, i chiamanti di prima) tengono sempre il posto.
    val unknown = pose(180f, 360f, docked = null)
    val docked = pose(180f, 360f, docked = true)
    assertEquals(docked.width, unknown.width, 0.01f)
    assertEquals(docked.left, unknown.left, 0.01f)
  }

  @Test fun `il campo non diventa mai la lente`() {
    for (width in listOf(300f, 360f, 412f, 600f, 840f)) for (docked in listOf(false, true)) {
      assertFalse("barra da $width dp, titolo agganciato $docked", pose(180f, width, docked).compact)
    }
  }

  @Test fun `aperto il campo e' quello di prima, agganciato o no`() {
    assertEquals(pose(180f, 360f, docked = false, active = true).width, pose(180f, 360f, docked = true, active = true).width, 0.01f)
  }

  @Test fun `l'isteresi - si aggancia a 0,5 e si stacca a 0,4`() {
    // Salendo: sotto 0,5 non è agganciato.
    assertFalse(fluidSearchTitleDocked(0.45f, wasDocked = false))
    assertTrue(fluidSearchTitleDocked(0.5f, wasDocked = false))
    // Scendendo: agganciato resta fino a 0,4 escluso.
    assertTrue(fluidSearchTitleDocked(0.45f, wasDocked = true))
    assertTrue(fluidSearchTitleDocked(0.4f, wasDocked = true))
    assertFalse(fluidSearchTitleDocked(0.39f, wasDocked = true))
    // Col dito fermo a metà (0,45) non va avanti e indietro: la risposta è quella di prima.
    var state = false
    for (p in listOf(0.2f, 0.45f, 0.45f, 0.45f)) state = fluidSearchTitleDocked(p, state)
    assertFalse(state)
    for (p in listOf(0.6f, 0.45f, 0.45f, 0.45f)) state = fluidSearchTitleDocked(p, state)
    assertTrue(state)
  }
}
