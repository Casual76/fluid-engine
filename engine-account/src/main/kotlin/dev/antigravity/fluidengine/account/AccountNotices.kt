package dev.antigravity.fluidengine.account

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * F8.72 (K-09.4) · Gli avvisi `dev.pampa.account.CHANGED` che arrivano dal ricevitore, verso lo Store **al più uno ogni
 * [minIntervalMillis]**.
 *
 * L'avviso è solo un suggerimento: l'app non si fida del suo contenuto e rilegge dallo Store, la cui firma è controllata
 * a ogni chiamata. Il ricevitore resta esportato senza permesso perché lo Store installato (`com.pampa.store`) manda
 * l'avviso così, senza permessi e senza dire chi è: un permesso sul ricevitore lo zittirebbe. Quindi chiunque può
 * mandarlo, e qui si limita quanto costa: una raffica di avvisi (veri o falsi) diventa **una** rilettura subito e, se
 * nel frattempo ne sono arrivati altri, **una** alla fine dell'intervallo, con tutti i loro `what` insieme. Nessun avviso
 * si perde: ognuno è servito al più [minIntervalMillis] dopo, più il tempo della rilettura.
 *
 * Un avviso senza `what` vuol dire «rileggi»: da solo resta vuoto; unito ad altri aggiunge `state`, che rilegge lo stato
 * e i luoghi come farebbe da solo.
 */
internal class AccountNoticeGate(
  private val minIntervalMillis: Long = MIN_INTERVAL_MILLIS,
  private val elapsed: () -> Long = { SystemClock.elapsedRealtime() },
  private val pause: suspend (Long) -> Unit = { delay(it) },
) {
  private val lock = Mutex()
  private val pending = LinkedHashSet<String>()
  private var pendingAll = false
  private var waiting = false
  private var lastServedAt: Long? = null

  /** Quante volte gli avvisi sono arrivati allo Store da quando c'è questo oggetto. */
  @Volatile
  var served: Int = 0
    private set

  /**
   * Un avviso con i suoi [what]: torna quando è stato servito, da lui o da chi l'ha preso con sé. [serve] riceve i `what`
   * di tutti gli avvisi che sono in attesa in quel momento.
   */
  suspend fun deliver(what: List<String>, serve: suspend (List<String>) -> Unit) {
    synchronized(pending) {
      if (what.isEmpty()) pendingAll = true else pending += what
      waiting = true
    }
    lock.withLock {
      // Già servito da chi teneva la serratura prima: niente da fare, e niente attesa.
      if (!synchronized(pending) { waiting }) return
      val last = lastServedAt
      if (last != null) {
        val wait = last + minIntervalMillis - elapsed()
        if (wait > 0) pause(wait)
      }
      val batch = synchronized(pending) {
        val all = pendingAll
        val listed = pending.toList()
        pending.clear()
        pendingAll = false
        waiting = false
        when {
          !all -> listed
          listed.isEmpty() -> emptyList()
          else -> (listed + AccountProtocol.What.STATE).distinct()
        }
      }
      lastServedAt = elapsed()
      served++
      serve(batch)
    }
  }

  companion object {
    /**
     * Fra una rilettura per un avviso e la successiva: **1 secondo**. Lo Store manda un avviso per cambio (un tema, un
     * permesso, un luogo); una raffica più fitta è un'altra app, e paga al più una lettura del provider al secondo.
     */
    const val MIN_INTERVAL_MILLIS: Long = 1_000L
  }
}
