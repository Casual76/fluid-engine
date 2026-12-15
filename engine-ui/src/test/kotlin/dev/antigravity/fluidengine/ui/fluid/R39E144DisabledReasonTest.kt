package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · E-144 · Il meccanismo comune del motivo (`FluidDisabledReason.kt`), quello che usano le voci del menu e, dopo, i tasti
 * della barra (R39-D): lo stato (un motivo alla volta, il tempo di uno vecchio non spegne uno nuovo), dove sta il fumetto, il
 * tocco che sceglie fra l'azione e il motivo, il tempo a schermo.
 */
class R39E144DisabledReasonTest {

  @Test fun `lo stato tiene un motivo alla volta e il tempo di uno vecchio non spegne uno nuovo`() {
    val state = FluidDisabledReasonState()
    assertNull(state.shown)
    state.show("Serve la connessione", Rect(10f, 20f, 110f, 68f))
    val first = state.shown!!
    assertEquals("Serve la connessione", first.reason)
    assertEquals(Rect(10f, 20f, 110f, 68f), first.anchor)
    state.show("Solo il proprietario", Rect(10f, 80f, 110f, 128f))
    val second = state.shown!!
    assertEquals("l'ultimo prende il posto", "Solo il proprietario", second.reason)
    assertNotEquals(first.serial, second.serial)
    state.dismiss(first.serial)
    assertEquals("il tempo del primo non tocca il secondo", second, state.shown)
    state.dismiss(second.serial)
    assertNull(state.shown)
    state.show("Di nuovo", Rect.Zero)
    state.dismiss()
    assertNull(state.shown)
    state.show("   ", Rect.Zero)
    assertNull("un motivo vuoto non mostra niente", state.shown)
  }

  @Test fun `il fumetto sta sopra il comando, centrato e dentro i margini`() {
    val window = IntSize(1000, 2000)
    val bubble = IntSize(300, 80)
    // Sopra, centrato sul comando, a 12 px.
    assertEquals(IntOffset(350, 1000 - 12 - 80), fluidDisabledReasonPlacement(Rect(400f, 1000f, 600f, 1100f), window, bubble, 12, 32))
    // Sopra non ci sta: sotto.
    assertEquals(IntOffset(350, 112), fluidDisabledReasonPlacement(Rect(400f, 40f, 600f, 100f), window, bubble, 12, 32))
    // Contro il bordo sinistro e destro: tenuto ai margini.
    assertEquals(32, fluidDisabledReasonPlacement(Rect(0f, 1000f, 40f, 1040f), window, bubble, 12, 32).x)
    assertEquals(1000 - 32 - 300, fluidDisabledReasonPlacement(Rect(960f, 1000f, 1000f, 1040f), window, bubble, 12, 32).x)
    // Piu' largo dello spazio: attaccato al margine sinistro, senza eccezioni.
    assertEquals(32, fluidDisabledReasonPlacement(Rect(400f, 1000f, 600f, 1100f), window, IntSize(990, 80), 12, 32).x)
    // Ne' sopra ne' sotto (un comando alto quanto la finestra): dentro, in fondo.
    assertEquals(2000 - 32 - 80, fluidDisabledReasonPlacement(Rect(0f, 50f, 1000f, 1990f), window, bubble, 12, 32).y)
  }

  @Test fun `il tocco fa l'azione se acceso, mostra il motivo se spento, e niente senza motivo`() {
    val state = FluidDisabledReasonState()
    var clicks = 0
    val anchor = Rect(0f, 0f, 100f, 48f)
    assertFalse(fluidDisabledReasonTap(enabled = true, reason = "ignorato", state = state, anchor = { anchor }) { clicks++ })
    assertEquals(1, clicks)
    assertNull(state.shown)
    assertTrue(fluidDisabledReasonTap(enabled = false, reason = "Serve la connessione", state = state, anchor = { anchor }) { clicks++ })
    assertEquals("spento non chiama mai l'azione", 1, clicks)
    assertEquals("Serve la connessione", state.shown?.reason)
    state.dismiss()
    assertFalse(fluidDisabledReasonTap(enabled = false, reason = null, state = state, anchor = { anchor }) { clicks++ })
    assertNull("senza motivo niente", state.shown)
    assertFalse(fluidDisabledReasonTap(enabled = false, reason = "x", state = state, anchor = { null }) { clicks++ })
    assertNull("senza un posto niente", state.shown)
    assertEquals(1, clicks)
  }

  @Test fun `il tempo a schermo cresce col motivo e ha un tetto`() {
    assertEquals(FluidDisabledReasonDefaults.BaseTimeoutMillis, FluidDisabledReasonDefaults.timeoutMillis("Serve la connessione"))
    assertEquals(4_000L + 60 * 50L, FluidDisabledReasonDefaults.timeoutMillis("x".repeat(100)))
    assertEquals(FluidDisabledReasonDefaults.MaxTimeoutMillis, FluidDisabledReasonDefaults.timeoutMillis("x".repeat(1000)))
    assertEquals("FluidDisabledReasonBubble", FluidDisabledReasonBubbleTag)
  }
}
