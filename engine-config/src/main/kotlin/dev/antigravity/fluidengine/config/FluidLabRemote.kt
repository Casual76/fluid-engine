package dev.antigravity.fluidengine.config

import dev.antigravity.fluidengine.foundation.lab.FluidLab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// F8.92 · Il legame fra le funzioni sperimentali (il Laboratorio di `engine-foundation`) e il file di controllo di
// `engine-config`. Ogni funzione ha due flag suoi, che l'app non deve dichiarare: `experiment.<key>.off` la spegne (il kill
// switch per funzione) e `experiment.<key>.hidden` la nasconde. Nessuno dei due tocca la scelta dell'utente.

/**
 * F8.92 · Fa seguire a questo Laboratorio il manifest di [remote]: a ogni risposta (la copia in cache subito, poi ogni
 * refresh riuscito) chiama [FluidLab.applyRemote]. Torna il lavoro, che vive quanto [scope] (di solito lo scope
 * dell'`Application`).
 *
 * ```kotlin
 * val lab = FluidLab.create(this, Experiments.all)
 * lab.followRemoteConfig(remoteConfig, applicationScope)
 * applicationScope.launch { remoteConfig.refreshIfStale() }
 * ```
 *
 * Senza rete vale l'ultima risposta valida; senza una risposta mai riuscita valgono i default dei flag: le funzioni
 * valgono, e quelle dichiarate `hiddenUntilRemote` restano nascoste, come il giorno in cui l'app è uscita.
 *
 * La copia in cache arriva da DataStore, quindi qualche millisecondo dopo la nascita del Laboratorio: chi legge
 * [FluidLab.isEnabled] prima di allora vede i default dei flag. Per una funzione che decide il primo fotogramma e deve
 * rispettare il kill switch anche lì, l'app può aspettare `remote.current()` prima di leggerla.
 */
fun FluidLab.followRemoteConfig(remote: EngineRemoteConfig, scope: CoroutineScope): Job =
  scope.launch { remote.config.collect { applyRemote(it) } }
