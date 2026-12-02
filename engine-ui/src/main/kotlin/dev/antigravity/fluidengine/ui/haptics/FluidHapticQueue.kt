package dev.antigravity.fluidengine.ui.haptics

import android.os.Handler
import android.os.Looper
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8.74 (K-10 della Fluid Keyboard) · **La vibrazione che non ferma il filo di chi chiama.**
 *
 * Sul Tab S9 (niente primitive, niente ampiezza) `play(KeyTap)` della tastiera teneva fermo il filo principale 2-3 ms per
 * tasto, fino a 10: il tempo della chiamata al vibratore del sistema (`Vibrator.vibrate`, che attraversa il processo di
 * sistema). Le reti dell'engine costano centesimi di millisecondo; era il vibratore.
 *
 * **Cosa resta sul filo di chi chiama.** Tutto quello che decide: l'interruttore e la forza (letti a ogni evento), la rete
 * dei 70 ms, il passo dei tick e del Cancella tenuto, il tetto della grana, quale strada prende il colpo. [FluidHapticsImpl]
 * lo fa come prima, sul filo e nel momento dell'evento. **Cosa si sposta.** Solo la consegna del colpo già deciso al
 * vibratore (la composizione, il colpo d'ampiezza, l'effetto di fabbrica): finisce in questa coda, e un filo solo per
 * processo la svuota in ordine.
 *
 * - **L'ordine** è quello degli eventi: una coda sola per tutto il processo (il motore della tastiera e quello del tema
 *   insieme), svuotata da un filo solo, primo entrato primo uscito.
 * - **Nessun colpo perso o doppio**: ogni colpo entra una volta e una volta esce. L'unico limite è [maxPending] colpi in
 *   attesa (di serie 1024): ci si arriva solo con un vibratore bloccato da secondi, e allora il colpo nuovo si scarta e si
 *   conta ([overflowed]) invece di accodarsi a un ritardo che nessuno sentirebbe più.
 * - **Niente allocazioni per colpo**: i colpi stanno in un anello di array già pronti (raddoppia solo se si riempie, e
 *   non torna più piccolo); un colpo è un motore, un evento, un numero, delle bandiere e un'epoca.
 * - **Il filo**: uno per processo, a priorità alta (quella di Android per ciò che segue il display), demone. Parte al
 *   primo colpo e **si ferma da solo** dopo [idleMillis] senza colpi (di serie 10 s): una tastiera o un servizio che si
 *   chiude non lascia fili vivi, e da fermo il filo non tiene niente (i posti dell'anello si svuotano a ogni consegna).
 *   Riparte al colpo dopo: la partenza costa al chiamante la creazione di un filo, una volta ogni pausa lunga.
 */
internal class FluidHapticQueue(
  /** Dopo quanti millisecondi senza colpi il filo si ferma. */
  private val idleMillis: Long = IdleMillis,
  /** Quanti colpi al più aspettano: oltre, il colpo nuovo si scarta (vedi la classe). */
  private val maxPending: Int = MaxPending,
  /** Cosa fa il filo appena parte: alzarsi di priorità. Le prove lo lasciano com'è. */
  private val onWorkerStart: () -> Unit = ::raiseHapticWorkerPriority,
) {
  private val lock = Object()

  // L'anello: una potenza di due, cosi' l'indice si piega con una maschera.
  private var targets = arrayOfNulls<FluidHapticsImpl>(InitialCapacity)
  private var events = arrayOfNulls<FluidHapticEvent>(InitialCapacity)
  private var values = FloatArray(InitialCapacity)
  private var flags = IntArray(InitialCapacity)
  private var epochs = IntArray(InitialCapacity)
  private var head = 0
  private var size = 0

  /** Il filo sta consegnando un colpo (gia' tolto dall'anello). */
  private var inFlight = false
  private var worker: Thread? = null

  /** Quanti colpi la coda ha consegnato al motore (scartati per l'interruttore compresi). */
  @Volatile
  var delivered: Long = 0L
    private set

  /** Quanti colpi non sono entrati perche' la coda era piena (vedi [maxPending]). */
  @Volatile
  var overflowed: Long = 0L
    private set

  /** Quante volte il filo e' partito: alla prima volta e dopo ogni pausa piu' lunga di [idleMillis]. */
  @Volatile
  var workerStarts: Int = 0
    private set

  /** Accoda un colpo gia' deciso. Torna subito; falso se la coda e' piena (il colpo non entra). */
  fun offer(target: FluidHapticsImpl, event: FluidHapticEvent?, value: Float, flag: Int, epoch: Int): Boolean {
    synchronized(lock) {
      if (size >= maxPending) {
        overflowed++
        return false
      }
      if (size == targets.size) grow()
      val index = (head + size) and (targets.size - 1)
      targets[index] = target
      events[index] = event
      values[index] = value
      flags[index] = flag
      epochs[index] = epoch
      size++
      if (worker == null) startWorker() else lock.notifyAll()
    }
    return true
  }

  /** Vero se non c'e' niente da consegnare: anello vuoto e nessun colpo in mano al filo. */
  fun isIdle(): Boolean = synchronized(lock) { size == 0 && !inFlight }

  /** Aspetta al piu' [timeoutMillis] che la coda sia vuota e il filo libero. Per le prove e le misure. */
  fun awaitIdle(timeoutMillis: Long): Boolean {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
    synchronized(lock) {
      while (size > 0 || inFlight) {
        val left = deadline - System.nanoTime()
        if (left <= 0) return false
        lock.wait(TimeUnit.NANOSECONDS.toMillis(left).coerceAtLeast(1))
      }
      return true
    }
  }

  /** Vero se il filo della coda c'e' ed e' vivo. Per le prove: dopo [idleMillis] senza colpi torna falso. */
  val workerAlive: Boolean get() = synchronized(lock) { worker?.isAlive == true }

  /** Il filo, se c'e' (per le prove: per aspettare che finisca). */
  internal fun workerThread(): Thread? = synchronized(lock) { worker }

  private fun grow() {
    val old = targets.size
    val bigger = old * 2
    val newTargets = arrayOfNulls<FluidHapticsImpl>(bigger)
    val newEvents = arrayOfNulls<FluidHapticEvent>(bigger)
    val newValues = FloatArray(bigger)
    val newFlags = IntArray(bigger)
    val newEpochs = IntArray(bigger)
    for (i in 0 until size) {
      val from = (head + i) and (old - 1)
      newTargets[i] = targets[from]
      newEvents[i] = events[from]
      newValues[i] = values[from]
      newFlags[i] = flags[from]
      newEpochs[i] = epochs[from]
    }
    targets = newTargets
    events = newEvents
    values = newValues
    flags = newFlags
    epochs = newEpochs
    head = 0
  }

  private fun startWorker() {
    val thread = Thread(::drain, WorkerName)
    thread.isDaemon = true
    thread.priority = Thread.MAX_PRIORITY
    worker = thread
    workerStarts++
    thread.start()
  }

  private fun drain() {
    runCatching(onWorkerStart)
    while (awaitWork()) deliverNext()
  }

  /** Aspetta un colpo al piu' [idleMillis]; falso se non ne arriva e il filo deve fermarsi (e allora si e' gia' tolto). */
  private fun awaitWork(): Boolean = synchronized(lock) {
    inFlight = false
    if (size > 0) return true
    // Niente da fare: chi aspetta la coda vuota si sveglia, e il filo resta al piu' [idleMillis].
    lock.notifyAll()
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(idleMillis)
    while (size == 0) {
      val left = deadline - System.nanoTime()
      if (left <= 0) {
        worker = null
        return false
      }
      lock.wait(TimeUnit.NANOSECONDS.toMillis(left).coerceAtLeast(1))
    }
    true
  }

  /**
   * Toglie il primo colpo dall'anello e lo consegna. In una funzione sua: le variabili locali (il motore, la sua porta)
   * finiscono con lei, e un filo che aspetta non tiene in vita niente.
   */
  private fun deliverNext() {
    val target: FluidHapticsImpl
    val event: FluidHapticEvent?
    val value: Float
    val flag: Int
    val epoch: Int
    synchronized(lock) {
      val index = head
      target = targets[index]!!
      event = events[index]
      value = values[index]
      flag = flags[index]
      epoch = epochs[index]
      // Il posto si svuota subito: un filo fermo non tiene in vita ne' il motore ne' la sua porta.
      targets[index] = null
      events[index] = null
      head = (head + 1) and (targets.size - 1)
      size--
      inFlight = true
    }
    try {
      target.deliverQueued(event, value, flag, epoch)
    } catch (_: Throwable) {
      // Un vibratore che rifiuta non ferma la coda: il colpo dopo arriva lo stesso.
    }
    delivered++
  }

  companion object {
    const val IdleMillis = 10_000L
    const val MaxPending = 1024
    const val InitialCapacity = 32
    const val WorkerName = "FluidHaptics"

    /** La coda del processo: una sola, per ogni motore che consegna fuori dal filo di chi chiama. */
    val Process: FluidHapticQueue by lazy { FluidHapticQueue() }
  }
}

/**
 * La priorita' del filo della coda: quella che Android da' a cio' che deve stare al passo col display. Su un JVM (le prove)
 * `android.os.Process` non c'e' davvero, e resta la priorita' massima di Java data alla partenza.
 */
private fun raiseHapticWorkerPriority() {
  android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)
}

/**
 * Dove si consegna un colpo per un motore (F8.74): la [queue], e per la costante di piattaforma il filo principale se la
 * porta ne ha bisogno ([mainThread]).
 *
 * @property mainThread nullo: la porta suona anche la costante di piattaforma da qualunque filo (la porta senza `View`
 *   di `fluidHapticsFor`, che usa gli effetti di fabbrica del vibratore). Non nullo: la costante passa dal
 *   `HapticFeedback` di Compose, cioe' da un `View`, che vuole il filo principale (il tema). Allora la costante resta
 *   **sul filo di chi chiama** quando la coda e' vuota (il caso di ogni giorno: non c'e' niente da superare), e passa dal
 *   filo principale, in ordine, quando davanti c'e' ancora un colpo da consegnare.
 */
internal class FluidHapticDelivery(
  val queue: FluidHapticQueue,
  val mainThread: FluidHapticMainThread?,
) {
  companion object {
    /** Per `fluidHapticsFor`: la coda del processo, la costante dal filo della coda. */
    val Viewless: FluidHapticDelivery by lazy { FluidHapticDelivery(FluidHapticQueue.Process, null) }

    /** Per il tema: la coda del processo, la costante sul filo principale. */
    val Theme: FluidHapticDelivery by lazy { FluidHapticDelivery(FluidHapticQueue.Process, AndroidMainThreadHop()) }
  }
}

/** Suona una costante di piattaforma sul filo principale e aspetta che sia suonata (vedi [FluidHapticDelivery.mainThread]). */
internal interface FluidHapticMainThread {
  /** Chiamato solo dal filo della coda, un colpo alla volta. */
  fun platform(port: HapticPort, type: HapticFeedbackType)
}

/**
 * Il salto sul filo principale di Android: un `Runnable` solo, riusato (niente allocazioni per colpo), messo nella coda
 * del filo principale; il filo della coda aspetta che sia suonato, cosi' il colpo dopo non lo scavalca.
 *
 * Se il filo principale non risponde entro [timeoutMillis] (bloccato, o un `Looper` fermo) il colpo, se non e' ancora
 * partito, si ritira: un colpo che arriva mezzo secondo dopo il tocco non dice piu' niente, e la coda deve andare avanti.
 */
internal class AndroidMainThreadHop(
  private val timeoutMillis: Long = 500L,
) : FluidHapticMainThread, Runnable {
  private val handler by lazy { Handler(Looper.getMainLooper()) }
  private val state = AtomicInteger(Done)
  private val finished = Semaphore(0)

  @Volatile private var port: HapticPort? = null

  @Volatile private var type: HapticFeedbackType? = null

  override fun platform(port: HapticPort, type: HapticFeedbackType) {
    this.port = port
    this.type = type
    state.set(Pending)
    if (!handler.post(this)) {
      state.set(Done)
      clear()
      return
    }
    if (!finished.tryAcquire(timeoutMillis, TimeUnit.MILLISECONDS)) {
      if (state.compareAndSet(Pending, Cancelled)) {
        handler.removeCallbacks(this)
        clear()
        return
      }
      // E' gia' partito: lo si lascia finire, poi il colpo dopo.
      finished.acquireUninterruptibly()
    }
    clear()
  }

  override fun run() {
    if (!state.compareAndSet(Pending, Running)) return
    try {
      val p = port
      val t = type
      if (p != null && t != null) p.platform(t)
    } finally {
      state.set(Done)
      finished.release()
    }
  }

  private fun clear() {
    port = null
    type = null
  }

  private companion object {
    const val Pending = 0
    const val Running = 1
    const val Done = 2
    const val Cancelled = 3
  }
}
