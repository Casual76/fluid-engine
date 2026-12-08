package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R36 · MG-04 · Il dito prende lo scorrimento rapido su **tutta** la striscia di
 * [FluidFastScrollerDefaults.AccessibilityStrip] (48 dp) all'altezza della maniglia, non solo sulla goccia che si vede
 * (28 dp, staccata 4 dp dal bordo). Geometria pura di [FluidFastScroll.grabZone], la stessa con cui il composable posa
 * la sua zona dei tocchi.
 */
class R36CloseFastScrollGrabTest {

  // Densità 2: 48 dp = 96 px, la maniglia 28 × 52 dp = 56 × 104 px, 4 dp dal bordo = 8 px.
  private val density = 2f
  private val widthPx = 400f
  private val stripPx = FluidFastScrollerDefaults.AccessibilityStrip.value * density
  private val thumbWidthPx = FluidFastScrollerDefaults.ThumbWidth.value * density
  private val thumbPx = FluidFastScrollerDefaults.ThumbHeight.value * density
  private val insetPx = FluidFastScrollerDefaults.EdgeInset.value * density
  private val thumbTopPx = 300f
  private val middleY = thumbTopPx + thumbPx / 2f

  /** La goccia che si vede: dove prima, e solo li', il dito prendeva la maniglia. */
  private fun visibleThumb(rtl: Boolean): Rect {
    val left = if (rtl) insetPx else widthPx - insetPx - thumbWidthPx
    return Rect(left, thumbTopPx, left + thumbWidthPx, thumbTopPx + thumbPx)
  }

  @Test
  fun `MG-04 la zona dei tocchi e' larga quanto la striscia da 48 dp e alta almeno 48 dp`() {
    val zone = FluidFastScroll.grabZone(widthPx, stripPx, thumbTopPx, thumbPx, rtl = false)

    assertEquals(stripPx, zone.width, 0f)
    assertEquals(widthPx, zone.right, 0f)
    assertTrue("alta almeno quanto la striscia: ${zone.height}", zone.height >= stripPx)
    assertEquals("centrata sulla maniglia", middleY, zone.center.y, 0.001f)
  }

  @Test
  fun `MG-04 un tocco sul bordo esterno della striscia prende la maniglia`() {
    val zone = FluidFastScroll.grabZone(widthPx, stripPx, thumbTopPx, thumbPx, rtl = false)
    val atScreenEdge = Offset(widthPx - 0.5f, middleY)
    val atStripStart = Offset(widthPx - stripPx, middleY)

    assertTrue("sul bordo dello schermo, fuori dalla goccia staccata 4 dp", zone.contains(atScreenEdge))
    assertTrue("sul margine interno della striscia da 48 dp", zone.contains(atStripStart))
    assertFalse("prima la goccia sola non lo prendeva", visibleThumb(rtl = false).contains(atScreenEdge))
    assertFalse("prima la goccia sola non lo prendeva", visibleThumb(rtl = false).contains(atStripStart))
    assertTrue("e la goccia resta dentro la zona", zone.contains(visibleThumb(rtl = false).center))
  }

  @Test
  fun `MG-04 fuori dalla striscia, sopra o sotto la maniglia, il dito resta della lista`() {
    val zone = FluidFastScroll.grabZone(widthPx, stripPx, thumbTopPx, thumbPx, rtl = false)

    assertFalse(zone.contains(Offset(widthPx - stripPx - 1f, middleY)))
    assertFalse(zone.contains(Offset(widthPx - 1f, thumbTopPx - 20f)))
    assertFalse(zone.contains(Offset(widthPx - 1f, thumbTopPx + thumbPx + 20f)))
  }

  @Test
  fun `MG-04 da destra a sinistra la striscia sta a sinistra`() {
    val zone = FluidFastScroll.grabZone(widthPx, stripPx, thumbTopPx, thumbPx, rtl = true)

    assertEquals(0f, zone.left, 0f)
    assertEquals(stripPx, zone.right, 0f)
    assertTrue(zone.contains(Offset(0.5f, middleY)))
    assertTrue(zone.contains(Offset(stripPx - 0.5f, middleY)))
    assertFalse(visibleThumb(rtl = true).contains(Offset(0.5f, middleY)))
  }

  @Test
  fun `MG-04 una maniglia piu' bassa di 48 dp ha comunque una zona da 48 dp centrata su di lei`() {
    val short = 30f * density
    val zone = FluidFastScroll.grabZone(widthPx, stripPx, thumbTopPx, short, rtl = false)

    assertEquals(stripPx, zone.height, 0f)
    assertEquals(thumbTopPx + short / 2f, zone.center.y, 0.001f)
  }
}
