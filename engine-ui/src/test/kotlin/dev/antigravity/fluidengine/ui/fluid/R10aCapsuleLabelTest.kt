package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.page.tabPageSaveKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R10-A · I conti puri dei ritocchi del turno A: quanto la curva di una capsula entra sul testo, il margine che ne tiene
 * fuori la riga, e la chiave con cui `FluidTabPages` salva lo stato di una pagina con una chiave enum.
 */
class R10aCapsuleLabelTest {

  @Test fun unContenutoNellaFasciaDirittaNonSenteLaCurva() {
    assertEquals(0f, capsuleCurveInset(height = 42f, contentHeight = 0f), 1e-4f)
    assertEquals(0f, capsuleCurveInset(height = 0f, contentHeight = 20f), 1e-4f)
  }

  @Test fun unContenutoAltoQuantoLaCapsulaSenteTuttoIlRaggio() {
    assertEquals(21f, capsuleCurveInset(height = 42f, contentHeight = 42f), 1e-4f)
    // Più alto della capsula: si ferma al raggio.
    assertEquals(21f, capsuleCurveInset(height = 42f, contentHeight = 60f), 1e-4f)
  }

  @Test fun ilTastoMedioAlCentoPerCentoTieneIlSuoMargine() {
    // 42 dp, la riga di bodyLarge (24 sp) al centro: la curva entra di circa 3,8 dp, il margine di serie è 18.
    val safe = capsuleSafePadding(42.dp, 24.dp)
    assertEquals(3.77f + 2f, safe.value, 0.05f)
    assertTrue(safe < FluidButtonDefaults.horizontalPadding(FluidButtonSize.Medium))
  }

  @Test fun lEtichettaSottoLIconaVuoleIlMargineDellaCurva() {
    // Il tasto con l'icona sopra al 100%: 22 + 4 + 16 = 42 dp di contenuto, 8 sopra e 8 sotto, capsula da 58 dp. La riga
    // del testo sta in basso, dove la curva entra di 9 dp: i 6 dp di prima la lasciavano sulla curva.
    val safe = capsuleSafePadding(58.dp, 42.dp)
    assertEquals(9f + 2f, safe.value, 0.05f)
    // Al 200% (la riga da 16 sp a 32 dp): capsula da 74, curva a 14 dp.
    assertEquals(14.05f + 2f, capsuleSafePadding(74.dp, 58.dp).value, 0.1f)
  }

  private enum class Scheda { Oggi, Raccolta { override fun toString() = "R" } }

  @Test fun unaChiaveEnumSiSalvaPerNome() {
    val oggi = tabPageSaveKey(Scheda.Oggi)
    assertTrue("una stringa: $oggi", oggi is String)
    assertTrue(oggi.toString().endsWith("Scheda.Oggi"))
    // Una costante con un corpo suo è una sottoclasse: la chiave resta quella della sua enum.
    assertTrue(tabPageSaveKey(Scheda.Raccolta).toString().endsWith("Scheda.Raccolta"))
    assertEquals(oggi.hashCode(), oggi.toString().hashCode())
  }

  @Test fun leAltreChiaviRestanoComeSono() {
    val rotta = "oggi"
    assertSame(rotta, tabPageSaveKey(rotta))
    assertEquals(7, tabPageSaveKey(7))
  }
}
