package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.120 (W3 di Fluidify sul Tab S9) · Le regole pure dell'avviso in basso con la tastiera: la barra agganciata sopra la
 * tastiera conta anche nella metà alta della finestra, il campo con il fuoco non si copre, con poco posto la card si fa
 * compatta e senza posto aspetta. I numeri sono quelli del Tab S9 in orizzontale a densità 1: 1205 × 753, con PixelBoard
 * alta 360 e la barra di ricerca di Fluidify (64) 8 sopra di lei.
 */
class FluidNotificationKeyboardTest {
  private val height = 753f
  private val keyboard = 360f
  private val visible = height - keyboard // 393: il fondo della fascia sopra la tastiera
  private val gap = 8f
  private val systemRoom = keyboard + gap
  private val bar = Rect(26f, visible - 8f - 64f, 1179f, visible - 8f) // 321–385, centro 353: metà alta della finestra

  private fun room(vararg avoided: Rect, visibleBottom: Float = visible) =
    fluidNotificationBottomRoom(0f, height, 322f, 882f, avoided.toList(), systemRoom, gap, visibleBottom)

  // --- La barra agganciata sopra la tastiera --------------------------------------------------------------------------

  @Test fun `la barra sopra una tastiera alta mezzo schermo conta, anche nella metà alta della finestra`() {
    // Il difetto di W3: con la metà della finestra (376,5) la barra, centro a 353, non contava e la card la copriva.
    assertEquals(systemRoom, fluidNotificationBottomRoom(0f, height, 322f, 882f, listOf(bar), systemRoom, gap), 0f)
    assertEquals(height - bar.top + gap, room(bar), 0f)
  }

  @Test fun `un pezzo tutto dietro la tastiera non conta`() {
    // La pillola di una app che non sale con la tastiera: resta sotto, e la card sta sopra la tastiera.
    val pill = Rect(26f, 680f, 1179f, 745f)
    assertEquals(systemRoom, room(pill), 0f)
  }

  @Test fun `senza tastiera la metà è quella della finestra, come in F8_106`() {
    val high = Rect(26f, 300f, 1179f, 360f)
    assertEquals(48f, fluidNotificationBottomRoom(0f, height, 322f, 882f, listOf(high), 48f, gap, visibleBottom = height), 0f)
  }

  // --- Il posto e la forma --------------------------------------------------------------------------------------------

  private fun slot(floor: Float, vararg fields: ClosedFloatingPointRange<Float>, full: Float = 136f, compact: Float = 64f, open: Boolean = true) =
    fluidNotificationBottomSlot(8f, floor, fields.toList(), gap, full, compact, open)

  @Test fun `con tanto posto la card è piena, col fondo sul pavimento`() {
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, 572f), slot(572f, open = true))
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, 745f), slot(745f, open = false))
  }

  @Test fun `a tastiera aperta la card piena che prende più di un terzo del posto si fa compatta`() {
    // W3: fra la barra di stato e la barra di ricerca restano 305 dp; la card piena (136) ne prenderebbe il 45%.
    val floor = bar.top - gap
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Compact, floor), slot(floor))
    // A tastiera chiusa con lo stesso posto resta piena: la forma compatta è per la tastiera.
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, floor), slot(floor, open = false))
  }

  @Test fun `la card piena che non ci sta si fa compatta anche senza tastiera`() {
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Compact, 120f), slot(120f, open = false))
  }

  @Test fun `il campo con il fuoco non si copre, la card va nel tratto libero più basso`() {
    // Campo 480–520 sopra una tastiera da 320 (pavimento 572): sotto restano 44, sopra 464.
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, 472f), slot(572f, 480f..520f))
    // Con 70 sotto il campo la compatta ci sta, e vince sul tratto sopra.
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Compact, 572f), slot(572f, 430f..494f))
  }

  @Test fun `un campo in alto lascia la card in basso`() {
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, 572f), slot(572f, 100f..140f))
  }

  @Test fun `due campi vicini si sommano`() {
    // Fra i due campi, coi margini, restano 24 px: la card non ci sta e va sopra il primo (compatta: 284 a tastiera aperta).
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Compact, 292f), slot(572f, 300f..380f, 420f..560f))
    assertEquals(FluidNotificationSlot(FluidNotificationForm.Full, 292f), slot(572f, 300f..380f, 420f..560f, open = false))
  }

  @Test fun `senza posto nemmeno per la compatta la card aspetta`() {
    assertEquals(FluidNotificationForm.Waiting, slot(60f).form)
    assertEquals(FluidNotificationForm.Waiting, slot(572f, 40f..560f).form)
    assertEquals(FluidNotificationForm.Waiting, slot(-20f).form)
  }
}
