package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/*
 * F8.71b (M-98, Pampa Mail): col testo molto grande le voci del menu vanno a capo quanto serve, e un menu piu' alto della
 * finestra scorre invece di uscire dallo schermo. Qui la parte pura: i limiti delle righe, l'altezza del pannello, le celle
 * che scorrono e si ritagliano, la velocita' dal bordo, lo stato dello scorrimento e la voce sotto un dito fermo.
 */
class F8p71bMenuScrollTest {

  private val metrics = FluidMenuStructureMetrics(
    rowHeightPx = 100f,
    subtitleRowHeightPx = 140f,
    tileHeightPx = 120f,
    paddingPx = 10f,
    sectionGapPx = 20f,
  )

  private fun rows(n: Int) = fluidMenuEntries(List(n) { FluidContextAction("Voce $it") {} }, FluidMenuElementSize.Large, reversed = false)

  @Test
  fun `M-98 - fino al 130 per cento come prima, dal 150 nessun tetto di righe`() {
    assertEquals(FluidMenuWrapLimits(label = 1, subtitle = 2), fluidMenuWrapLimits(1f))
    assertEquals(FluidMenuWrapLimits(label = 1, subtitle = 2), fluidMenuWrapLimits(1.15f))
    assertEquals(FluidMenuWrapLimits(label = 3, subtitle = 3), fluidMenuWrapLimits(1.3f))
    assertEquals(FluidMenuWrapLimits(label = FluidMenuNoLineLimit, subtitle = FluidMenuNoLineLimit), fluidMenuWrapLimits(1.5f))
    assertEquals(FluidMenuWrapLimits(label = FluidMenuNoLineLimit, subtitle = FluidMenuNoLineLimit), fluidMenuWrapLimits(2f))
  }

  @Test
  fun `M-98 - col testo molto grande la misura da' tutte le righe che servono`() {
    val list = fluidMenuEntries(
      listOf(FluidContextAction("Pampa Account", subtitle = "With Pampa Store, share theme, glass and icon. Tap to install it") {}),
      FluidMenuElementSize.Large,
      reversed = false,
    )
    // Una misura finta: dieci caratteri per riga, fino al massimo chiesto.
    val measure = { text: String, _: Boolean, _: Boolean, _: Int, maxLines: Int -> ((text.length + 9) / 10).coerceAtMost(maxLines) }
    val huge = FluidMenuTextWrap.counting(fluidMenuWrapLimits(2f), sidePx = 16, columnPx = 34, measure = measure).lines(list, 300f)
    assertArrayEquals(intArrayOf(2), huge.label)
    assertArrayEquals(intArrayOf(7), huge.subtitle)
    val large = FluidMenuTextWrap.counting(fluidMenuWrapLimits(1.3f), sidePx = 16, columnPx = 34, measure = measure).lines(list, 300f)
    assertArrayEquals("al 130% resta il tetto di tre", intArrayOf(3), large.subtitle)
  }

  @Test
  fun `M-98 - la riga che va a capo e' alta quanto il testo misurato piu' il suo respiro, le altre come prima`() {
    val m = metrics.copy(labelLinePx = 48f, subtitleLinePx = 40f, labelPaddingPx = 24f, subtitlePaddingPx = 16f)
    val list = fluidMenuEntries(
      listOf(
        FluidContextAction("Pampa Account", subtitle = "Una frase lunga") {},
        FluidContextAction("Una casella dal nome lungo") {},
        FluidContextAction("Impostazioni") {},
      ),
      FluidMenuElementSize.Large,
      reversed = false,
    )
    // La misura: righe e altezze vere (il sottotitolo su sei righe da 76 px, l'etichetta della casella su due da 79).
    val measured = { text: String, _: Boolean, subtitle: Boolean, _: Int, maxLines: Int ->
      when {
        subtitle -> FluidMenuMeasuredText(6, 456f)
        text == "Una casella dal nome lungo" -> FluidMenuMeasuredText(2, 158f)
        else -> FluidMenuMeasuredText(1, 79f)
      }.also { check(it.lines <= maxLines) }
    }
    val lines = FluidMenuTextWrap(fluidMenuWrapLimits(2f), sidePx = 16, columnPx = 34, measureText = measured).lines(list, 300f)
    val s = fluidMenuStructure(list, m, lines)
    assertEquals("79 + 456 + 16: piu' di righe per lineHeight (140 + 5 x 40 = 340)", 551f, s.heights[0], 0f)
    assertEquals(158f + 24f, s.heights[1], 0f)
    assertEquals("una riga che non va a capo resta quella di sempre", 100f, s.heights[2], 0f)
    // Mai meno della riga di sempre.
    val short = fluidMenuStructure(list, m, FluidMenuTextLines(intArrayOf(1, 2, 1), intArrayOf(1, 1, 1), floatArrayOf(0f, 20f, 0f), floatArrayOf(0f, 0f, 0f)))
    assertEquals(100f, short.heights[1], 0f)
  }

  @Test
  fun `M-98 - il pannello e' alto quanto le celle se ci stanno, altrimenti la finestra meno i margini`() {
    assertEquals(500f, fluidMenuViewportHeight(500f, hostHeight = 1280f, marginPx = 32f), 0f)
    assertEquals(1216f, fluidMenuViewportHeight(1216f, hostHeight = 1280f, marginPx = 32f), 0f)
    assertEquals(1216f, fluidMenuViewportHeight(3000f, hostHeight = 1280f, marginPx = 32f), 0f)
    // Una finestra senza posto non fa un pannello negativo.
    assertEquals(300f, fluidMenuViewportHeight(300f, hostHeight = 40f, marginPx = 32f), 0f)
    assertFalse(fluidMenuScrolls(500f, 500.4f))
    assertFalse("mezzo pixel di arrotondamento non fa scorrere", fluidMenuScrolls(500.4f, 500f))
    assertTrue(fluidMenuScrolls(501f, 500f))
  }

  @Test
  fun `M-98 - un menu che ci sta ha le celle di sempre, uno che scorre le ha spostate e ritagliate sul pannello`() {
    val fits = fluidMenuStructure(rows(3), metrics) // 10 + 3 x 100 + 10 = 320
    val panel = Rect(40f, 200f, 440f, 200f + fits.height)
    assertEquals(fits.geometry(panel), fits.geometry(panel, scrollPx = 77f))
    assertEquals(0f, fits.geometry(panel, scrollPx = 77f).scrollPx, 0f)

    val tall = fluidMenuStructure(rows(10), metrics) // 1020 px di celle
    val window = Rect(40f, 100f, 440f, 500f) // 400 px di pannello
    val top = tall.geometry(window)
    assertEquals(Rect(40f, 110f, 440f, 210f), top.cells[0])
    // La quarta riga (310..410) si vede solo fino al bordo; dalla quinta in giu' non si vede e non e' sotto il dito.
    assertEquals(Rect(40f, 410f, 440f, 500f), top.cells[3])
    assertEquals(Rect.Zero, top.cells[4])
    assertEquals(-1, fluidMenuCellAt(top, Offset(200f, 700f)))

    val scrolled = tall.geometry(window, scrollPx = 620f) // le celle salgono di 620: l'ultima (910..1010) a 390..490
    assertEquals(620f, scrolled.scrollPx, 0f)
    assertEquals(Rect.Zero, scrolled.cells[0])
    assertEquals(Rect(40f, 390f, 440f, 490f), scrolled.cells[9])
    assertEquals(9, fluidMenuCellAt(scrolled, Offset(200f, 450f)))
  }

  @Test
  fun `M-98 - il dito vicino al bordo fa scorrere, piu' veloce piu' e' vicino, fermo nel mezzo`() {
    val edge = 50f
    val speed = 1000f
    assertEquals(0f, fluidMenuEdgeScrollVelocity(300f, top = 100f, bottom = 500f, edgePx = edge, maxSpeedPx = speed), 0f)
    assertEquals(-500f, fluidMenuEdgeScrollVelocity(125f, 100f, 500f, edge, speed), 0.01f)
    assertEquals(-1000f, fluidMenuEdgeScrollVelocity(60f, 100f, 500f, edge, speed), 0.01f)
    assertEquals(500f, fluidMenuEdgeScrollVelocity(475f, 100f, 500f, edge, speed), 0.01f)
    assertEquals(1000f, fluidMenuEdgeScrollVelocity(700f, 100f, 500f, edge, speed), 0.01f)
    // Un pannello piu' basso delle due bande non scorre dal bordo.
    assertEquals(0f, fluidMenuEdgeScrollVelocity(105f, 100f, 180f, edge, speed), 0f)
  }

  @Test
  fun `M-98 - lo scorrimento dal bordo chiede fotogrammi solo quando c'e' da scorrere`() {
    assertTrue(fluidMenuEdgeScrollWanted(held = true, velocity = 500f, value = 0f, max = 600f))
    assertTrue(fluidMenuEdgeScrollWanted(held = true, velocity = -500f, value = 10f, max = 600f))
    // Il dito nella banda alta di un menu gia' in cima (il caso del dito che apre il menu), o in basso e gia' in fondo.
    assertFalse(fluidMenuEdgeScrollWanted(held = true, velocity = -500f, value = 0f, max = 600f))
    assertFalse(fluidMenuEdgeScrollWanted(held = true, velocity = 500f, value = 600f, max = 600f))
    // Fuori dalle bande, senza dito, o un menu che non scorre.
    assertFalse(fluidMenuEdgeScrollWanted(held = true, velocity = 0f, value = 100f, max = 600f))
    assertFalse(fluidMenuEdgeScrollWanted(held = false, velocity = 500f, value = 0f, max = 600f))
    assertFalse(fluidMenuEdgeScrollWanted(held = true, velocity = 500f, value = 0f, max = 0f))
  }

  @Test
  fun `M-98 - lo scorrimento parte dall'inizio, o dalla fine per un menu capovolto, e resta nei limiti`() {
    val scroll = FluidMenuScroll()
    scroll.measure(contentHeight = 300f, panelHeight = 400f, fromEnd = false)
    assertEquals(0f, scroll.max, 0f)
    assertEquals(0f, scroll.scrollBy(50f), 0f)

    scroll.measure(contentHeight = 1000f, panelHeight = 400f, fromEnd = false)
    assertEquals(600f, scroll.max, 0f)
    assertEquals(0f, scroll.value, 0f)
    assertEquals(250f, scroll.scrollBy(250.4f), 0.5f)
    assertEquals(250, scroll.offsetPx)
    assertEquals(350f, scroll.scrollBy(10_000f), 0.5f)
    assertEquals(600f, scroll.value, 0f)
    // Il contenuto si accorcia (una voce sparita col menu aperto): lo scorrimento rientra.
    scroll.measure(contentHeight = 700f, panelHeight = 400f, fromEnd = false)
    assertEquals(300f, scroll.value, 0f)

    val reversed = FluidMenuScroll()
    reversed.measure(contentHeight = 1000f, panelHeight = 400f, fromEnd = true)
    assertEquals(600f, reversed.value, 0f)
    assertEquals(-600f, reversed.scrollBy(-1_000f), 0f)
  }

  @Test
  fun `M-98 - le celle che scorrono sotto un dito fermo accendono la voce che ci passa, col tick`() {
    val tall = fluidMenuStructure(rows(10), metrics)
    val window = Rect(0f, 0f, 400f, 400f)
    val selection = FluidMenuSelection()
    var ticks = 0
    selection.onTick = { ticks++ }
    selection.geometry = tall.geometry(window)
    selection.panelDown(Offset(200f, 350f)) // la quarta riga (310..410)
    assertEquals(3, selection.hovered)
    assertEquals(Offset(200f, 350f), selection.finger)
    selection.geometry = tall.geometry(window, scrollPx = 100f) // sale di una riga: sotto il dito c'e' la quinta
    selection.refresh()
    assertEquals(4, selection.hovered)
    assertEquals(1, ticks)
    selection.panelCancel()
    assertEquals(null, selection.finger)
  }
}
