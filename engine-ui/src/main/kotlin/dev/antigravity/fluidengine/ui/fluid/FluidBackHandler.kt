package dev.antigravity.fluidengine.ui.fluid

import android.util.Log
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.flow.Flow

/**
 * **Il gestore del back dell'engine** (4.0, K-07.1 della Fluid Keyboard): `BackHandler` di androidx.activity, ma senza un
 * proprietario del back **non fa niente** invece di far cadere l'app.
 *
 * `BackHandler` cerca un `NavigationEventDispatcherOwner` e poi un `OnBackPressedDispatcherOwner` (dal contesto, dalla
 * vista o da chi li fornisce); se non ne trova nessuno lancia `IllegalStateException`. In un'Activity ci sono sempre; in
 * un servizio no: una tastiera (`InputMethodService`), una finestra sopra le app, un'anteprima. Lì i componenti
 * dell'engine che hanno un back (il menu che si trasforma, «Chiedi ad Aria», la ricerca aperta, i fogli) cadevano appena
 * componevano il loro gestore. Ora il gestore c'è se c'è a chi registrarlo; se no il componente funziona lo stesso, il
 * tasto indietro non lo chiude, e il log di debug lo dice una volta (`FluidBack`). Per avere anche il back in un servizio
 * si dà un proprietario: vedi la ricetta «Ospitare l'engine in un servizio» della skill.
 *
 * Tutti i punti dell'engine usano questo al posto di `BackHandler`; un'app può fare lo stesso nei suoi componenti che
 * possono finire in un servizio.
 */
@Composable
fun FluidBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
  if (fluidHasBackOwner()) BackHandler(enabled = enabled, onBack = onBack) else FluidNoBackOwner("FluidBackHandler")
}

/**
 * [FluidBackHandler] per il back predittivo: `PredictiveBackHandler` di androidx.activity, che senza un proprietario del
 * back non fa niente (e lo dice nel log di debug) invece di far cadere l'app.
 */
@Composable
fun FluidPredictiveBackHandler(enabled: Boolean = true, onBack: suspend (progress: Flow<BackEventCompat>) -> Unit) {
  if (fluidHasBackOwner()) {
    PredictiveBackHandler(enabled = enabled, onBack = onBack)
  } else {
    FluidNoBackOwner("FluidPredictiveBackHandler")
  }
}

/** Se c'è a chi registrare un gestore del back: le due ricerche di `BackHandler`, nello stesso ordine. */
@Composable
internal fun fluidHasBackOwner(): Boolean =
  LocalNavigationEventDispatcherOwner.current != null || LocalOnBackPressedDispatcherOwner.current != null

@Composable
private fun FluidNoBackOwner(who: String) {
  LaunchedEffect(Unit) {
    Log.d(FluidBackLogTag, "$who senza proprietario del back (un servizio, una tastiera?): il back qui non fa niente")
  }
}

private const val FluidBackLogTag = "FluidBack"
