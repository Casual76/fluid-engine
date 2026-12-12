package dev.antigravity.fluidengine.ai.provider

import java.util.WeakHashMap
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * La lettura di ciascun deposito può sospendersi. Una scrittura pubblica sia l'inizio sia la fine:
 * neppure una lettura iniziata durante una scrittura può ottenere un via libera per una versione vecchia.
 * Il monitor protegge soltanto i contatori e la consegna locale. Mai DataStore, callback o rete.
 */
internal class SelectionRevision {
  private var writers = 0
  private var revision = 0L

  suspend fun <T> changing(block: suspend () -> T): T {
    synchronized(monitor) { writers++ }
    return try {
      block()
    } finally {
      synchronized(monitor) {
        revision++
        writers--
      }
    }
  }

  class Read internal constructor(private val dependencies: List<SelectionRevision>) {
    private val versions = synchronized(monitor) { dependencies.map { it.stable() } }

    fun check() = synchronized(monitor) { checkLocked() }

    /** Punto di passaggio al trasporto. La scrittura di certezza è l'unico effetto dentro la sezione critica. */
    fun handOff(attempt: ProviderWireAttempt, context: CoroutineContext) = synchronized(monitor) {
      checkLocked()
      context.ensureActive()
      attempt.markPossibleDispatch()
    }

    private fun checkLocked() {
      for (i in dependencies.indices) {
        if (dependencies[i].stable() != versions[i]) throw ProviderAdmissionDenied("selection_changed")
      }
    }
  }

  private fun stable(): Long {
    if (writers != 0) throw ProviderAdmissionDenied("selection_changed")
    return revision
  }

  companion object {
    private val monitor = Any()
  }
}

/**
 * L'identità di un DataStore non è ricavabile da un delegato trasparente. Condividiamo solo
 * i contatori nel processo, per tipo di deposito e operazione. Nessun dato o identificatore
 * di credenziale. Una modifica concorrente di un altro profilo può richiedere una nuova selezione.
 */
internal class StoreRevisions private constructor() {
  val common = SelectionRevision()
  val voice = SelectionRevision()
  val provider = ProviderId.entries.associateWith { SelectionRevision() }

  companion object {
    private val stores = WeakHashMap<Any, StoreRevisions>()
    fun of(store: Any): StoreRevisions = synchronized(stores) { stores.getOrPut(store) { StoreRevisions() } }
  }
}

internal class DispatchCheck(
  val validate: suspend (ProviderAttemptKind) -> SelectionRevision.Read,
) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<DispatchCheck>
}
