package dev.antigravity.fluidengine.ui.fluid

import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · E-139 (revisione C2) · La WebView sigillata (`ClosedWebView.sealed`) scarta i tasti che copiano o tagliano dal
 * contenuto, qualunque cosa dica il CSS della pagina; il resto (le frecce, Tab, Ctrl+F) passa. Lato puro: la WebView non
 * gira sul JVM delle prove. Rossa sul commit `8cc5cf1e` per compilazione.
 */
class R38E139SealedWebKeysTest {
  @Test fun `copia e taglia con Ctrl o Meta, e i tasti Copia e Taglia, si scartano`() {
    assertTrue(fluidSealedWebKey(KeyEvent.KEYCODE_C, modifier = true))
    assertTrue(fluidSealedWebKey(KeyEvent.KEYCODE_X, modifier = true))
    assertTrue(fluidSealedWebKey(KeyEvent.KEYCODE_INSERT, modifier = true))
    assertTrue(fluidSealedWebKey(KeyEvent.KEYCODE_COPY, modifier = false))
    assertTrue(fluidSealedWebKey(KeyEvent.KEYCODE_CUT, modifier = false))
  }

  @Test fun `le lettere senza modificatore e gli altri tasti passano`() {
    assertFalse(fluidSealedWebKey(KeyEvent.KEYCODE_C, modifier = false))
    assertFalse(fluidSealedWebKey(KeyEvent.KEYCODE_F, modifier = true))
    assertFalse(fluidSealedWebKey(KeyEvent.KEYCODE_DPAD_DOWN, modifier = false))
    assertFalse(fluidSealedWebKey(KeyEvent.KEYCODE_TAB, modifier = false))
  }
}
