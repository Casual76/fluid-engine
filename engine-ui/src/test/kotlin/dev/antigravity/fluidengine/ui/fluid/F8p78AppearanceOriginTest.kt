package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.78 (M-92 di Pampa Mail, D-81) · Le regole della sezione Aspetto con Pampa Store, senza disegnare: sotto ogni voce
 * «Da Pampa Store» o «Solo in quest'app», la riga «Torna a seguire Pampa Store» solo con un'eccezione, niente senza
 * Store; le parole in italiano e in inglese.
 */
class F8p78AppearanceOriginTest {
  private val it = FluidAppearanceStrings.of(FluidLanguage.Italian)
  private val en = FluidAppearanceStrings.of(FluidLanguage.English)

  private val store = EngineAppearanceOrigin(
    shared = setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Accent),
    local = setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Glass),
  )

  @Test
  fun `chi decide ogni voce, in parole`() {
    assertEquals("Solo in quest'app", FluidAppearance.originLabel(EngineAppearanceItem.Theme, store, it))
    assertEquals("Da Pampa Store", FluidAppearance.originLabel(EngineAppearanceItem.Accent, store, it))
    // Un'eccezione su una voce che lo Store non sceglie è comunque dell'app.
    assertEquals("Solo in quest'app", FluidAppearance.originLabel(EngineAppearanceItem.Glass, store, it))
    // Lo Store non sceglie e l'app non l'ha toccata: niente da dire, vale l'app come sempre.
    assertNull(FluidAppearance.originLabel(EngineAppearanceItem.TextScale, store, it))
    // Senza Store: la sezione di sempre.
    assertNull(FluidAppearance.originLabel(EngineAppearanceItem.Theme, null, it))
  }

  @Test
  fun `il sottotitolo prende chi decide su una riga sua`() {
    assertEquals("Arancio\nDa Pampa Store", FluidAppearance.withOrigin("Arancio", it.fromShared))
    assertEquals("Solo in quest'app", FluidAppearance.withOrigin("", it.localChoice))
    assertEquals("Arancio", FluidAppearance.withOrigin("Arancio", null))
  }

  @Test
  fun `la riga per tornare a seguire lo Store c'e' solo con un'eccezione e chi la tocca`() {
    assertTrue(FluidAppearance.showsFollowShared(store, hasCallback = true))
    assertFalse(FluidAppearance.showsFollowShared(store, hasCallback = false))
    assertFalse(FluidAppearance.showsFollowShared(store.copy(local = emptySet()), hasCallback = true))
    assertFalse(FluidAppearance.showsFollowShared(null, hasCallback = true))
  }

  @Test
  fun `le parole in italiano e in inglese`() {
    assertEquals("Da Pampa Store", it.fromShared)
    assertEquals("Solo in quest'app", it.localChoice)
    assertEquals("Torna a seguire Pampa Store", it.followShared)
    assertEquals(FluidAppearanceStrings(), it)
    assertEquals("From Pampa Store", en.fromShared)
    assertEquals("Only in this app", en.localChoice)
    assertEquals("Follow Pampa Store again", en.followShared)
    assertEquals("Choices made in this app go back to the ones in Pampa Store.", en.followSharedDetail)
  }
}
