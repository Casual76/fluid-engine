package dev.antigravity.fluidengine.ui.haptics

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * R19 · Le forme di [fluidHapticsFor] che le app scrivono compilano tutte, e l'interruttore arriva dove deve.
 *
 * F8.66 aveva messo `strength` in coda con un valore di serie: `fluidHapticsFor(context) { prefs.hapticsEnabled }`, la
 * forma della scheda dell'aptica, dava la lambda a `strength` e non compilava più (trovato dalla Fluid Keyboard). Questa
 * prova è prima di tutto una prova di compilazione: se una firma torna a rubare la lambda finale, il modulo non compila.
 */
@RunWith(RobolectricTestRunner::class)
class R19HapticsForSignatureTest {
  private val context: Context = RuntimeEnvironment.getApplication()

  @Test
  fun leFormeDiSempreEQuelleConLaForzaCompilano() {
    var enabledReads = 0
    val trailing = fluidHapticsFor(context) { enabledReads++; true }
    val bare = fluidHapticsFor(context)
    val positional = fluidHapticsFor(context, { true })
    val named = fluidHapticsFor(context, enabled = { true })
    val withStrength = fluidHapticsFor(context, enabled = { true }, strength = { 1.5f })
    val withStrengthPositional = fluidHapticsFor(context, { true }, { 0.5f })
    listOf(trailing, bare, positional, named, withStrength, withStrengthPositional).forEach { assertNotNull(it) }

    // La lambda finale è l'interruttore: un evento la legge.
    trailing.play(FluidHapticEvent.KeyTap)
    assertEquals(1, enabledReads)
  }
}
