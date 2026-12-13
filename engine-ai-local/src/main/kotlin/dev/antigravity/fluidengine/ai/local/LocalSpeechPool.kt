package dev.antigravity.fluidengine.ai.local

import java.io.Closeable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Un uso del modello preso da [LocalSpeechPool.acquire]: si restituisce con [close] (una volta sola). */
class LocalSpeechLease internal constructor(
  val model: LocalSpeechModel,
  val route: LocalSpeechRoute,
  private val pool: LocalSpeechPool,
) : Closeable {
  @Volatile private var closed = false

  override fun close() {
    if (closed) return
    closed = true
    pool.release(this)
  }
}

/**
 * **Una sola copia del modello caricata** per tutto il processo (rilievo R-14 di PampAI): la sessione di dettatura e un
 * lavoro di Notes la condividono, invece di caricarne due (oltre 1 GB). Si carica al primo [acquire] con [loader] e si
 * libera [idleMillis] dopo l'ultimo uso (60 s); un [acquire] nel frattempo la tiene.
 *
 * - [dictating] dice se una dettatura la sta usando: un lavoro lungo allora si mette in pausa con `device_busy` (la
 *   dettatura ha la precedenza, P-36 § 3).
 * - [isUsing] dice al gestore dei modelli quale versione e' in uso: l'aggiornamento non la toglie mentre lavora
 *   ([LocalModelStore.commit]). Dopo un aggiornamento, [reloadWhenIdle] fa caricare la versione nuova al prossimo uso.
 *
 * @param scope dove gira l'attesa prima di liberare il modello (quello del processo, in PampAI).
 */
class LocalSpeechPool(
  private val loader: suspend () -> LocalSpeechModel,
  private val scope: CoroutineScope,
  val idleMillis: Long = 60_000L,
) {
  private val mutex = Mutex()
  private val lock = Any()
  private var model: LocalSpeechModel? = null
  private var users = 0
  private var dictations = 0
  private var stale = false
  private var idle: Job? = null

  /** Cresce a ogni presa e a ogni rilascio: un'attesa d'inattivita' vecchia non chiude il modello di un uso nuovo. */
  private var generation = 0L

  /** Vero mentre [loader] e [LocalSpeechModel.load] stanno caricando una copia (la versione non si sa ancora). */
  private var loading = false
  private val _dictating = MutableStateFlow(false)

  /** Quante volte il modello e' stato caricato (le prove contano che sia una). */
  @Volatile
  var loads: Int = 0
    private set

  /** Vero mentre una dettatura usa il modello. */
  val dictating: StateFlow<Boolean> = _dictating.asStateFlow()

  /** Vero se il modello e' in memoria adesso. */
  val isLoaded: Boolean get() = synchronized(lock) { model != null }

  /** Quanti usi sono aperti adesso. */
  val activeUsers: Int get() = synchronized(lock) { users }

  /**
   * Prende il modello per [route]: lo carica se non c'e' (con [loader] e [LocalSpeechModel.load], che legge centinaia di
   * MB: si chiama fuori dal thread principale), se no da' la stessa copia. Si restituisce con [LocalSpeechLease.close].
   */
  suspend fun acquire(route: LocalSpeechRoute): LocalSpeechLease {
    mutex.withLock {
      // La copia che c'e', presa insieme all'uso nello stesso blocco: l'attesa d'inattivita' non la puo' chiudere in mezzo
      // (R3 della revisione).
      synchronized(lock) {
        idle?.cancel()
        idle = null
        generation++
        val current = model
        if (current != null) return take(current, route)
        loading = true
        stale = false
      }
      val loaded = try {
        loader().also { it.load() }
      } catch (error: Throwable) {
        synchronized(lock) {
          loading = false
          stale = false
        }
        throw error
      }
      synchronized(lock) {
        loading = false
        model = loaded
        loads++
        return take(loaded, route)
      }
    }
  }

  /** Conta l'uso di [loaded] per [route]; si chiama col lock preso. */
  private fun take(loaded: LocalSpeechModel, route: LocalSpeechRoute): LocalSpeechLease {
    users++
    if (route == LocalSpeechRoute.Dictation) dictations++
    _dictating.value = dictations > 0
    return LocalSpeechLease(loaded, route, this)
  }

  /** Fa [block] col modello per [route], e lo restituisce alla fine. */
  suspend fun <T> use(route: LocalSpeechRoute, block: suspend (LocalSpeechModel) -> T): T {
    val lease = acquire(route)
    return try {
      block(lease.model)
    } finally {
      lease.close()
    }
  }

  /**
   * Vero se la versione [version] e' caricata e qualcuno la sta usando, **o se una copia si sta caricando** (qualunque
   * versione: mentre ONNX Runtime apre i file la versione non si sa ancora, e un aggiornamento non deve togliere la
   * cartella sotto di lui).
   */
  fun isUsing(version: Int): Boolean = synchronized(lock) { loading || (users > 0 && model?.model?.version == version) }

  /** Dopo un aggiornamento: la copia in memoria si libera appena nessuno la usa, e il prossimo uso carica la nuova. */
  fun reloadWhenIdle() {
    val toClose = synchronized(lock) {
      if (users == 0 && !loading) {
        idle?.cancel()
        idle = null
        model.also { model = null }
      } else {
        stale = true
        null
      }
    }
    toClose?.close()
  }

  internal fun release(lease: LocalSpeechLease) {
    val closeNow = synchronized(lock) {
      users--
      if (lease.route == LocalSpeechRoute.Dictation) dictations--
      _dictating.value = dictations > 0
      if (users > 0) return
      if (stale) {
        stale = false
        model.also { model = null }
      } else {
        val mine = ++generation
        idle = scope.launch {
          delay(idleMillis)
          // Solo se nessuno l'ha presa nel frattempo: un uso nuovo cambia la generazione.
          val expired = synchronized(lock) {
            if (users == 0 && generation == mine) model.also { model = null } else null
          }
          expired?.close()
        }
        null
      }
    }
    closeNow?.close()
  }

  /** Libera il modello subito (alla chiusura del servizio). */
  fun close() {
    val loaded = synchronized(lock) {
      idle?.cancel()
      idle = null
      model.also { model = null }
    }
    loaded?.close()
  }
}
