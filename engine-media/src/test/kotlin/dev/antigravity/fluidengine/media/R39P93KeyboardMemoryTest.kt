package dev.antigravity.fluidengine.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R39 · P-93 · La regola pura di `FluidKeyboardMemory`: quale altezza della tastiera ricordare, dalla sequenza dei valori
 * dell'inset `ime` (uno nuovo solo quando cambia: `snapshotFlow` non ripete due valori uguali). Senza Android e senza
 * orologio: «fermo» è `onSettled`, che il pannello chiama dopo `SettleMillis` senza cambi.
 */
class R39P93KeyboardMemoryTest {

  /** Dà in pasto [values] e raccoglie quello che la regola vuole ricordare, nell'ordine. */
  private fun remembered(vararg values: Int, memory: FluidKeyboardMemory = FluidKeyboardMemory()): List<Int> =
    values.asList().mapNotNull { memory.onInset(it) }

  @Test
  fun `senza tastiera non si ricorda niente`() {
    assertEquals(emptyList<Int>(), remembered(0, 0, 0))
  }

  @Test
  fun `su e giu subito (0, 765, 0) ricorda 765 quando comincia a calare`() {
    assertEquals(listOf(765), remembered(0, 765, 0))
  }

  @Test
  fun `la sequenza della ripresa (0, 765, 765, 0) e' quella di sopra, il doppione non si emette`() {
    // snapshotFlow sopprime il secondo 765: la memoria non lo vede, e non ne ha bisogno.
    assertEquals(listOf(765), remembered(0, 765, 0))
    // E se arrivasse comunque, non cambia niente.
    assertEquals(listOf(765), remembered(0, 765, 765, 0))
  }

  @Test
  fun `la salita e la discesa fotogramma per fotogramma ricordano solo il massimo, una volta`() {
    assertEquals(listOf(765), remembered(0, 80, 220, 400, 620, 765, 700, 520, 300, 120, 0))
  }

  @Test
  fun `una tastiera che sale e basta non ricorda niente da sola, ricorda quando si ferma`() {
    val memory = FluidKeyboardMemory()
    assertEquals(emptyList<Int>(), remembered(0, 200, 500, 765, memory = memory))
    assertEquals(765, memory.onSettled(765))
  }

  @Test
  fun `fermarsi a zero non ricorda niente`() {
    val memory = FluidKeyboardMemory()
    assertNull(memory.onSettled(0))
  }

  @Test
  fun `una tastiera che cambia altezza lascia l'ultima ferma`() {
    val memory = FluidKeyboardMemory()
    assertEquals(emptyList<Int>(), remembered(0, 765, memory = memory))
    assertEquals(765, memory.onSettled(765))
    // Si passa a una tastiera piu' bassa: la discesa ricorda il 765 di prima (gia' ricordato), poi si ferma a 700.
    assertEquals(listOf(765), remembered(700, memory = memory))
    assertEquals(700, memory.onSettled(700))
    // Si chiude: il 700 fermo e' quello che resta.
    assertEquals(listOf(700), remembered(0, memory = memory))
  }

  @Test
  fun `una discesa che torna su non ricorda i valori di mezzo`() {
    val memory = FluidKeyboardMemory()
    // 765 → 700: comincia a calare, si ricorda il 765. Poi risale a 765: niente di nuovo, e quando si ferma vale 765.
    assertEquals(listOf(765), remembered(0, 765, 700, memory = memory))
    assertEquals(emptyList<Int>(), remembered(765, memory = memory))
    assertEquals(765, memory.onSettled(765))
  }

  @Test
  fun `una tastiera aperta a meta' e richiusa ricorda il punto raggiunto, e la prossima apertura ferma lo corregge`() {
    val memory = FluidKeyboardMemory()
    assertEquals(listOf(300), remembered(0, 120, 300, 0, memory = memory))
    // Poi si apre davvero e si ferma a 765.
    assertEquals(emptyList<Int>(), remembered(200, 765, memory = memory))
    assertEquals(765, memory.onSettled(765))
  }

  @Test
  fun `due aperture e chiusure di fila ricordano ognuna la sua altezza`() {
    val memory = FluidKeyboardMemory()
    assertEquals(listOf(765, 560), remembered(0, 765, 0, 300, 560, 0, memory = memory))
  }

  @Test
  fun `il tempo di quiete e' un attimo, piu' corto di un tocco`() {
    // L'animazione degli inset cambia a ogni fotogramma (circa 16 ms): 120 ms di quiete sono sette fotogrammi uguali.
    assertEquals(120L, FluidKeyboardMemory.SettleMillis)
  }
}
