package dev.antigravity.fluidengine.ui.page

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.87 (M-100 di Pampa Mail) · La regola pura di quanto la barra dell'host lascia libero per la navigazione adattiva che sta
 * dentro le sue pagine: a riposo la colonna della pagina in cima, mentre due pagine si muovono ognuna col peso dello sfondo
 * della barra (`anchoredBarPageWeight`).
 */
internal class F8p87HostBarInsetTest {
  @Test fun aRiposoValeLaColonnaDellaPaginaInCima() {
    assertEquals(112f, fluidPageBarNavigationInset(moving = false, frontFraction = 0f, upper = 112f, lower = 0f), 0f)
    // La pagina sotto non conta a riposo: una mail aperta come pagina copre la navigazione.
    assertEquals(0f, fluidPageBarNavigationInset(moving = false, frontFraction = .7f, upper = 0f, lower = 304f), 0f)
    // Un numero negativo (una colonna mai misurata) non sposta la barra all'indietro.
    assertEquals(0f, fluidPageBarNavigationInset(moving = false, frontFraction = 0f, upper = -3f, lower = 0f), 0f)
  }

  @Test fun inMovimentoOgniPaginaPesaComeLoSfondoDellaBarra() {
    // Una pagina che copre la navigazione arriva (push): all'inizio vale la colonna della pagina sotto, alla fine niente.
    assertEquals(112f, fluidPageBarNavigationInset(moving = true, frontFraction = 1f, upper = 0f, lower = 112f), 1e-4f)
    assertEquals(56f, fluidPageBarNavigationInset(moving = true, frontFraction = .5f, upper = 0f, lower = 112f), 1e-4f)
    assertEquals(0f, fluidPageBarNavigationInset(moving = true, frontFraction = 0f, upper = 0f, lower = 112f), 1e-4f)
    // Due pagine con la loro navigazione: in mezzo, la media pesata.
    assertEquals(208f, fluidPageBarNavigationInset(moving = true, frontFraction = .5f, upper = 112f, lower = 304f), 1e-4f)
  }
}
