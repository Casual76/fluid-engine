package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Le funzioni pure dello stepper (F6.6): il passo dentro i capi, la meta' toccata, la ripetizione. Il tocco vero, col
 * vetro che cresce e si accende, si guarda sul dispositivo (`riprese.md` di F6.6).
 */
class FluidStepperTest {

  @Test
  fun `un passo in su e uno in giu', dentro i capi`() {
    assertEquals(4, fluidStepperNext(3, 1, 0..10, up = true))
    assertEquals(2, fluidStepperNext(3, 1, 0..10, up = false))
    assertEquals(10, fluidStepperNext(9, 5, 0..10, up = true))
    assertEquals(0, fluidStepperNext(2, 5, 0..10, up = false))
  }

  @Test
  fun `al capo la meta' non fa niente`() {
    assertFalse(fluidStepperCanStep(10, 1, 0..10, up = true))
    assertTrue(fluidStepperCanStep(10, 1, 0..10, up = false))
    assertFalse(fluidStepperCanStep(0, 1, 0..10, up = false))
  }

  @Test
  fun `senza capi il conto non gira`() {
    val all = Int.MIN_VALUE..Int.MAX_VALUE
    assertEquals(Int.MAX_VALUE, fluidStepperNext(Int.MAX_VALUE - 1, 5, all, up = true))
    assertEquals(Int.MIN_VALUE, fluidStepperNext(Int.MIN_VALUE + 1, 5, all, up = false))
    assertFalse(fluidStepperCanStep(Int.MAX_VALUE, 1, all, up = true))
  }

  @Test
  fun `un valore fuori dai capi ci torna al primo passo`() {
    assertEquals(10, fluidStepperNext(40, 1, 0..10, up = false))
    assertEquals(0, fluidStepperNext(-7, 1, 0..10, up = true))
  }

  @Test
  fun `la meta' sinistra e' il meno, e da destra a sinistra si scambiano`() {
    assertEquals(FluidStepperSide.Decrement, fluidStepperSide(10f, 188f, rtl = false))
    assertEquals(FluidStepperSide.Increment, fluidStepperSide(150f, 188f, rtl = false))
    assertEquals(FluidStepperSide.Increment, fluidStepperSide(10f, 188f, rtl = true))
    assertEquals(FluidStepperSide.Decrement, fluidStepperSide(150f, 188f, rtl = true))
  }

  @Test
  fun `tenuto premuto accelera, e mai sotto i 50 ms`() {
    assertEquals(150L, fluidStepperRepeatDelayMillis(0))
    assertEquals(100L, fluidStepperRepeatDelayMillis(5))
    assertEquals(50L, fluidStepperRepeatDelayMillis(20))
    var previous = Long.MAX_VALUE
    for (n in 0..100) {
      val d = fluidStepperRepeatDelayMillis(n)
      assertTrue(d <= previous)
      assertTrue(d >= 50L)
      previous = d
    }
  }

  @Test
  fun `il down, che il clickable ha gia' consumato, non e' una lista che prende il dito`() {
    // La causa trovata da S9: il primo Final e' quello del down, consumato dal clickable; contato come «preso» fermava
    // la ripetizione prima del primo passo.
    assertFalse(fluidStepperFingerLost(pressed = true, previousPressed = false, consumed = true))
    assertFalse(fluidStepperFingerLost(pressed = true, previousPressed = false, consumed = false))
  }

  @Test
  fun `uno spostamento consumato dopo il down e' una lista che prende il dito`() {
    assertTrue(fluidStepperFingerLost(pressed = true, previousPressed = true, consumed = true))
  }

  @Test
  fun `un dito fermo e non consumato resta dello stepper, uno sollevato no`() {
    assertFalse(fluidStepperFingerLost(pressed = true, previousPressed = true, consumed = false))
    assertTrue(fluidStepperFingerLost(pressed = false, previousPressed = true, consumed = false))
    assertTrue(fluidStepperFingerLost(pressed = false, previousPressed = true, consumed = true))
  }

  @Test
  fun `la capsula ha le misure di UIStepper`() {
    assertEquals(94f, FluidStepperWidth.value, 0f)
    assertEquals(32f, FluidStepperHeight.value, 0f)
  }

  @Test
  fun `una pressione vale solo se nasce accesa, e chiusa non si riapre`() {
    val plus = FluidStepperSide.Increment
    // Accesa: ripete e clicca; alzata: clicca soltanto.
    val press = FluidStepperPress(plus, enabled = true)
    assertTrue(press.held && press.counts)
    press.lift()
    assertTrue(!press.held && press.counts)
    // Chiusa dopo il rilascio, o prima: non clicca, e il rilascio non la riapre.
    press.end()
    assertFalse(press.counts)
    val ended = FluidStepperPress(plus, enabled = true).apply { end(); lift() }
    assertTrue(!ended.held && !ended.counts)
    // Nata da spenta: come chiusa.
    val dark = FluidStepperPress(plus, enabled = false).apply { lift() }
    assertTrue(!dark.held && !dark.counts)
  }

  @Test
  fun `il dito e' del suo segno fino a sedici dp oltre, nei due versi di lettura`() {
    val size = Size(94f, 32f)
    fun on(x: Float, y: Float, side: FluidStepperSide, rtl: Boolean = false) = fluidStepperOnSide(Offset(x, y), size, side, rtl, 16f)
    assertTrue(on(70f, 16f, FluidStepperSide.Increment))
    assertTrue(on(110f, 47f, FluidStepperSide.Increment))
    assertFalse(on(111f, 16f, FluidStepperSide.Increment))
    assertFalse(on(70f, 49f, FluidStepperSide.Increment))
    assertTrue(on(32f, 16f, FluidStepperSide.Increment))
    assertFalse(on(30f, 16f, FluidStepperSide.Increment))
    assertTrue(on(30f, 16f, FluidStepperSide.Decrement))
    assertFalse(on(64f, 16f, FluidStepperSide.Decrement))
    assertTrue(on(30f, 16f, FluidStepperSide.Increment, rtl = true))
    assertFalse(on(70f, 16f, FluidStepperSide.Increment, rtl = true))
  }
}
