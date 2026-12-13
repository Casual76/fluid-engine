package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · P-75 · **Il segno di una lastra col patto dell'inchiostro sciolto.** La lastra moltiplica il suo contenuto per la
 * dissolvenza del giro ([GlassAdaptiveState.inkAlpha]), che è zero finché la composizione non ha annotato l'inchiostro
 * della parte nuova ([GlassAdaptiveState.noteComposedInk]). L'annotazione la fa [GlassInkContent] solo se il patto è
 * legato ([GlassInk.state]). Se la lastra non misura (annidata sopra un pannello che pubblica il materiale, o ospitata da
 * un vetro adattivo: `probes` falso, [GlassInk.unbind]) e il suo stato cambia parte lo stesso (una misura presa prima di
 * sciogliersi, le letture della misura condivisa), nessuno annota più niente: l'alfa resta zero per sempre, mentre il
 * contenuto, slegato, ha già l'inchiostro del tema e non ha niente da dissolvere.
 *
 * Qui l'ordine si forza a mano sullo stato vero, con la regola che la lastra usa ([glassContentInkAlpha]); la lastra
 * vera, un `FluidGlassIconButton` ospitato, è in `R38P75HostedInkSurfaceTest` della sample. Il «+» di PampAI (D-A) non
 * è annidato e ha il patto legato: non è questo caso, e resta da guardare sul dispositivo.
 */
class R38P75InkUnboundTest {

  /** Un fotogramma ogni [step] ms. */
  private class Frames(private val step: Long) : MonotonicFrameClock {
    var now = 10_000L
    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
      now += step
      return onFrame(now * 1_000_000L)
    }
  }

  private fun boundState(ink: GlassInk): GlassAdaptiveState {
    val state = GlassAdaptiveState()
    state.reset(darkSide = false, flipping = true, inking = true)
    ink.bind(state, darkSide = false)
    return state
  }

  /** La prima misura (scuro) arriva, e nello stesso giro la lastra scopre di essere annidata: il contenuto non annota. */
  @Test fun `sciolta prima che il contenuto annoti la parte nuova, il contenuto resta visibile`() {
    val ink = GlassInk()
    val state = boundState(ink)
    runBlocking(Frames(16L)) { state.turn(1, darkSide = false) { 0.1f } }
    // La lastra trova sotto di sé il materiale pubblicato del pannello: `probes` falso, il patto si scioglie.
    ink.unbind()
    assertNull(ink.state)
    // Il meccanismo: lo stato aspetta ancora l'annotazione della parte scura, che non arriverà.
    assertTrue(state.inkOnDark)
    assertEquals(0f, state.inkAlpha(), 0f)
    // Il contenuto, slegato, è quello del tema e deve vedersi intero.
    assertEquals(1f, glassContentInkAlpha(ink, state), 0f)
  }

  /**
   * Slegata, la lastra continua a ricevere letture (la misura condivisa di un foglio, `LocalGlassProbeShared`): lo stato
   * gira, l'annotazione resta quella di prima.
   */
  @Test fun `slegata, un giro dello stato non spegne il contenuto`() {
    val ink = GlassInk()
    val state = boundState(ink)
    runBlocking(Frames(16L)) { state.turn(0, darkSide = false) { 0.9f } }
    state.noteComposedInk(state.inkOnDark)
    assertEquals(1f, glassContentInkAlpha(ink, state), 0f)
    ink.unbind()
    runBlocking(Frames(16L)) { state.turn(1, darkSide = false) { 0.1f } }
    assertEquals("lo stato è sulla parte scura, l'annotazione su quella chiara", 0f, state.inkAlpha(), 0f)
    assertEquals(1f, glassContentInkAlpha(ink, state), 0f)
  }

  /** Legata, la regola è quella di sempre: il fotogramma a contrasto zero del giro c'è, e alla fine il contenuto è pieno. */
  @Test fun `legata, la dissolvenza del giro resta quella di sempre`() {
    val ink = GlassInk()
    val state = boundState(ink)
    runBlocking(Frames(16L)) { state.turn(0, darkSide = false) { 0.9f } }
    var composed = state.inkOnDark
    state.noteComposedInk(composed)
    val alphas = mutableListOf<Float>()
    val frames = object : MonotonicFrameClock {
      var now = 20_000L
      override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
        alphas += glassContentInkAlpha(ink, state)
        assertEquals(state.inkAlpha(), alphas.last(), 0f)
        if (composed != state.inkOnDark) {
          composed = state.inkOnDark
          state.noteComposedInk(composed)
        }
        now += 16L
        return onFrame(now * 1_000_000L)
      }
    }
    runBlocking(frames) { state.turn(1, darkSide = false) { 0.1f } }
    assertTrue("un fotogramma a contrasto zero: $alphas", alphas.any { it == 0f })
    assertEquals(1f, glassContentInkAlpha(ink, state), 0f)
    // Senza patto (`ink` null) il contenuto non segue l'inchiostro: sempre intero.
    assertEquals(1f, glassContentInkAlpha(null, state), 0f)
  }

  /** Legata di nuovo, segue di nuovo lo stato: il contenuto annota la parte e torna pieno. */
  @Test fun `legata di nuovo, segue di nuovo lo stato`() {
    val ink = GlassInk()
    val state = boundState(ink)
    runBlocking(Frames(16L)) { state.turn(1, darkSide = false) { 0.1f } }
    ink.unbind()
    ink.bind(state, darkSide = false)
    assertEquals("finché il contenuto non annota, la regola del giro", 0f, glassContentInkAlpha(ink, state), 0f)
    state.noteComposedInk(state.inkOnDark)
    assertEquals(1f, glassContentInkAlpha(ink, state), 0f)
  }
}
