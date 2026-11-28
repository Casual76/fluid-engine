/*
 * F7.33e · LA FINESTRA CHE DISEGNA: il cambio che nessuna sorgente annuncia.
 *
 * La sonda (`GlassProbe.kt`) rilegge lo sfondo quando una sorgente si registra di nuovo (una revisione), quando il vetro
 * si sposta, e quando un figlio della sorgente scorre o si ingrandisce. Non sapeva niente di un cambio **dentro lo strato
 * di un figlio**: in Compose 1.10 ogni riga di una lista pigra e ogni pagina di un pager si posano con uno strato suo
 * (`placeWithLayer`), e così la foto e il video del visore (lo strato dello zoom). Un video che va, una foto o una pagina
 * che finisce di caricarsi, un contenuto che si aggiorna da solo ridisegnano solo quello strato: la registrazione della
 * sorgente lo tiene per riferimento e si vede già nuova sullo schermo, ma nessuno si registra di nuovo e nessuno avvisa.
 * Sul Tab S9 (prova di F7.33d, 27/11/2026) la barra sopra restava col colore e con l'inchiostro di prima finché qualcosa
 * non scorreva: sopra una pagina passata da scura a chiara, le scritte restavano chiare sul chiaro.
 *
 * Compose non dice quale strato si è registrato di nuovo, ma la finestra lo sa: ogni strato che cambia chiede un
 * fotogramma, e la finestra disegna (`ViewTreeObserver.OnDrawListener`). Un fotogramma della finestra è quindi un **cambio
 * possibile** sotto ogni vetro di quella finestra, come una revisione. Questo file è il ponte, uno per finestra:
 *
 * - **a pagina ferma niente**: la finestra non disegna, e qui non arriva niente (nessun timer, nessun fotogramma chiesto);
 * - **un avviso per lettura, non per fotogramma**: una sonda si «arma» quando parte una sua lettura, e il primo fotogramma
 *   dopo la sveglia una volta sola; i fotogrammi seguenti la trovano già in attesa e costano un confronto. Un video a
 *   30 fotogrammi al secondo dà a ogni sonda al più un avviso ogni 120 ms (la cadenza massima, la stessa dello zoom, la
 *   scelta 4 A di F7.33);
 * - **il riposo di sempre** (F7.4, [GlassProbeRest]): se le letture tornano uguali (la finestra disegna per qualcosa che
 *   sta altrove: un indicatore che gira, il vetro che gira lui stesso) lo spazio fra due letture raddoppia fino a 480 ms. Un
 *   fotogramma che arriva dopo un silenzio della finestra più lungo di [GlassProbeRestFreshMillis] (la foto che finisce di
 *   caricarsi su una pagina ferma) è un cambio vero e si legge subito;
 * - **niente sfarfallio**: il lato lo decide il filtro di sempre (le soglie 0,45 e 0,62 sulla media di 200 ms, 1 s di
 *   permanenza, i tempi di Apple): un video che cambia di poco sposta la media dentro la fascia e la barra non gira.
 *
 * Le sorgenti che non avvisano (un `CanvasBackdrop`) hanno già la loro cadenza fissa: per loro l'avviso non cambia niente.
 * Dopo una lettura saltata (la sorgente non ancora disegnata) la sonda si riarma; oltre il tetto delle letture a vuoto di
 * fila (F2.3c, [GlassProbeMaxRetries]) il fotogramma non chiede più niente: non è un avviso vero, e non azzera quel conto
 * ([GlassProbeScheduler.onWindowFrame]).
 * La leva è `GlassFieldLevers.probeFrames` (`log.tag.FluidF733eNoProbeFrames` la spegne, per il prima e dopo sul tablet).
 */
package dev.antigravity.fluidengine.ui.glass.field

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.MainThread
import java.util.WeakHashMap

/** Chi vuole sapere del prossimo fotogramma della finestra (una sonda). Dal filo principale. */
internal fun interface GlassProbeFrameClient {
  /**
   * La finestra disegna a [nowMillis]; [quietMillis] è da quanto non disegnava prima di questo fotogramma (`Long.MAX_VALUE`
   * al primo). Arriva dentro il disegno della finestra: chi lo riceve lascia un segnale e basta, non tocca le viste.
   */
  fun onWindowFrame(nowMillis: Long, quietMillis: Long)
}

/**
 * I fotogrammi di una finestra, per le sonde che ci stanno dentro. Uno per vista radice: nasce col primo cliente e si stacca
 * con l'ultimo. Vedi l'intestazione del file.
 */
internal class GlassProbeWindowFrames private constructor(private val root: View) : ViewTreeObserver.OnDrawListener {
  private val clients = ArrayList<GlassProbeFrameClient>(4)

  /** Chi aspetta il prossimo fotogramma. Una sonda ci entra a ogni lettura partita e ne esce al fotogramma dopo. */
  private var armed = arrayOfNulls<GlassProbeFrameClient>(4)
  private var armedCount = 0
  private var firing = arrayOfNulls<GlassProbeFrameClient>(4)

  private var observer: ViewTreeObserver? = null
  private var lastFrameAt = Long.MIN_VALUE

  /** Iscrive [client]: da ora può armarsi. */
  @MainThread
  fun add(client: GlassProbeFrameClient) {
    if (client !in clients) clients += client
    attach()
  }

  /** Lo cancella; l'ultimo stacca l'ascolto dalla finestra. */
  @MainThread
  fun remove(client: GlassProbeFrameClient) {
    clients.remove(client)
    disarm(client)
    if (clients.isEmpty()) {
      detach()
      if (instances[root] === this) instances.remove(root)
    }
  }

  /** [client] vuole sapere del prossimo fotogramma della finestra (una volta). */
  @MainThread
  fun arm(client: GlassProbeFrameClient) {
    if (client !in clients) return
    for (i in 0 until armedCount) if (armed[i] === client) return
    if (armedCount == armed.size) armed = armed.copyOf(armed.size * 2)
    armed[armedCount++] = client
    // La finestra può essersi rifatta (un'altra `ViewRootImpl`): l'ascolto torna sul suo osservatore vivo.
    if (observer?.isAlive != true) attach()
  }

  private fun disarm(client: GlassProbeFrameClient) {
    for (i in 0 until armedCount) {
      if (armed[i] === client) {
        armed[i] = armed[armedCount - 1]
        armed[--armedCount] = null
        return
      }
    }
  }

  override fun onDraw() {
    val now = SystemClock.uptimeMillis()
    val quiet = if (lastFrameAt == Long.MIN_VALUE) Long.MAX_VALUE else now - lastFrameAt
    lastFrameAt = now
    val count = armedCount
    if (count == 0) return
    // Si svuota prima di chiamare: chi riceve può riarmarsi (non lo fa: lascia un segnale), e l'elenco resta coerente.
    if (firing.size < count) firing = arrayOfNulls(armed.size)
    for (i in 0 until count) {
      firing[i] = armed[i]
      armed[i] = null
    }
    armedCount = 0
    for (i in 0 until count) {
      val client = firing[i]
      firing[i] = null
      client?.onWindowFrame(now, quiet)
    }
  }

  private fun attach() {
    val current = root.viewTreeObserver
    if (observer === current && current.isAlive) return
    release(observer)
    observer = null
    if (!current.isAlive) return
    try {
      current.addOnDrawListener(this)
      observer = current
    } catch (_: IllegalStateException) {
      // Dentro un `onDraw` di qualcun altro non si aggiunge (da Android 8 è un errore): si riprova al messaggio dopo.
      root.post { if (clients.isNotEmpty()) attach() }
    }
  }

  private fun detach() {
    release(observer)
    observer = null
    armedCount = 0
    armed.fill(null)
    lastFrameAt = Long.MIN_VALUE
  }

  private fun release(old: ViewTreeObserver?) {
    if (old == null || !old.isAlive) return
    try {
      old.removeOnDrawListener(this)
    } catch (_: IllegalStateException) {
      // Come sopra: fuori dal disegno, al messaggio dopo. Intanto l'ascolto resta, e senza clienti armati non fa niente.
      root.post { if (old.isAlive && observer !== old) old.removeOnDrawListener(this) }
    }
  }

  companion object {
    /** I ponti vivi, per vista radice. Solo dal principale. */
    private val instances = WeakHashMap<View, GlassProbeWindowFrames>()

    /** Il ponte della finestra di [view], creato se serve. */
    @MainThread
    fun obtain(view: View): GlassProbeWindowFrames {
      val root = view.rootView
      return instances.getOrPut(root) { GlassProbeWindowFrames(root) }
    }

    /** Quanti ponti sono aperti in questo processo (per le prove). */
    val liveCount: Int get() = instances.size
  }
}
