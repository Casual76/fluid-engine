package dev.antigravity.fluidengine.viewer.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * F8.31 · Il collegamento dell'app a un processo isolato del motore PDF ([FluidPdfService]).
 *
 * - **Un processo per documento** da Android 10 (`bindIsolatedService` con un nome d'istanza): un PDF ostile che riuscisse a
 *   prendere il motore non vede la memoria degli altri documenti, e se lo fa cadere cade solo lui. Sotto Android 10 c'è un
 *   processo isolato solo, condiviso (un documento che cade fa riaprire gli altri).
 * - **Le chiamate bloccano** il filo che le fa: le fa la coda del documento (il suo thread), mai il thread principale.
 * - **La caduta** (`DeadObjectException`, un binder morto) diventa [PdfEngineDied]: chi chiama decide se è colpa del
 *   documento (la chiamata era in corso) o del sistema (il processo è stato chiuso mentre non lavorava).
 * - F8.31c · **Le ultime parole.** Il collegamento dà al processo un ascoltatore ([PdfProtocol.Listen]): se la guardia lo
 *   ferma, il processo dice perché prima di uscire, e [PdfEngineDied.exitReason] lo porta a chi chiama (un file lento non è
 *   un PDF ostile). Una transazione che fallisce col processo ancora vivo (il binder che non passa un descrittore) è
 *   [PdfTransportFailed], non una caduta.
 */
internal class FluidPdfConnection private constructor(
  private val context: Context,
  private val connection: ServiceConnection,
  val binder: IBinder,
  val instance: String,
  private val listener: Listener,
) : Closeable {
  @Volatile private var unbound = false

  /** Vero finché il processo è vivo. */
  val alive: Boolean get() = !unbound && binder.isBinderAlive

  /**
   * Una domanda al motore: [write] scrive gli argomenti, [read] legge la risposta dopo lo stato `Ok`. Uno stato diverso
   * diventa [PdfEngineAnswer]; la caduta del processo [PdfEngineDied]; una risposta che non si legge [PdfEngineAnswer].
   */
  fun <T> call(code: Int, write: (Parcel) -> Unit, read: (Parcel) -> T): T {
    if (unbound) throw PdfEngineDied("Il collegamento al motore è chiuso", inFlight = false)
    val data = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
      data.writeInterfaceToken(PdfProtocol.Descriptor)
      write(data)
      try {
        binder.transact(code, data, reply, 0)
      } catch (e: DeadObjectException) {
        // Il processo è vivo: è fallita la transazione, non il motore (il binder non ha passato il descrittore, una risposta
        // troppo grande). Si chiede con un ping, che su un processo morto risponde subito di no.
        if (pingAlive()) throw PdfTransportFailed("La domanda non è arrivata al motore", e)
        throw PdfEngineDied("Il motore PDF è caduto", inFlight = true, cause = e, exitReason = listener.await())
      } catch (e: RemoteException) {
        throw PdfEngineDied("Il motore PDF non risponde", inFlight = true, cause = e, exitReason = listener.await())
      }
      val status = try { reply.readInt() } catch (e: RuntimeException) { throw PdfEngineAnswer(PdfProtocol.Status.Failed, "Risposta vuota", e) }
      if (status != PdfProtocol.Status.Ok) throw PdfEngineAnswer(status, runCatching { reply.readString() }.getOrNull().orEmpty())
      return try {
        read(reply)
      } catch (e: PdfEngineAnswer) {
        throw e
      } catch (e: RuntimeException) {
        // Una risposta che non torna (fuori misura, troncata) vale un documento rotto, mai un'eccezione strana.
        throw PdfEngineAnswer(PdfProtocol.Status.Corrupt, "Risposta del motore non valida", e)
      }
    } finally {
      data.recycle()
      reply.recycle()
    }
  }

  private fun pingAlive(): Boolean = !unbound && try { binder.pingBinder() } catch (_: Exception) { false }

  override fun close() {
    if (unbound) return
    unbound = true
    try { context.unbindService(connection) } catch (_: IllegalArgumentException) { }
  }

  /** F8.31c · L'ascoltatore delle ultime parole del processo: una sola, prima che la guardia lo fermi. */
  private class Listener : Binder() {
    private val said = CountDownLatch(1)
    @Volatile var reason: Int = 0
      private set

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
      if (code != PdfProtocol.LastWords) return super.onTransact(code, data, reply, flags)
      data.enforceInterface(PdfProtocol.ListenerDescriptor)
      val told = data.readInt()
      if (reason == 0 && told in PdfProtocol.ExitReason.Idle..PdfProtocol.ExitReason.TooLong) reason = told
      said.countDown()
      return true
    }

    /**
     * Il motivo detto dal processo, aspettato al più [LastWordsWaitMillis]: le parole partono prima che il processo esca, ma
     * il filo del binder dell'app che le riceve può arrivare un attimo dopo la caduta. Un processo caduto da solo (un PDF
     * che fa cadere PDFium) non dice niente: 0.
     */
    fun await(): Int {
      if (reason == 0) try { said.await(LastWordsWaitMillis, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { }
      return reason
    }
  }

  companion object {
    private val instances = AtomicLong(0)

    /** Quanto si aspetta il processo nuovo: 15 s, a occhio (29/11/2026). Un avvio a freddo sta sotto il mezzo secondo. */
    const val BindTimeoutMillis: Long = 15_000

    /** Quanto si aspettano le ultime parole dopo una caduta: 1 s (il processo le dice 250 ms prima di uscire). */
    const val LastWordsWaitMillis: Long = 1_000

    /** F8.31c · Solo per le prove (app di debug): le soglie della guardia date a ogni processo nuovo. */
    @Volatile internal var limitsForTest: PdfGuard.Limits? = null

    /**
     * Lega un processo nuovo del motore ([shared] il processo comune delle miniature). `null` se il motore non c'è: sulla
     * JVM delle prove, o se il sistema rifiuta il servizio o non lo avvia entro [timeoutMillis].
     */
    suspend fun bind(context: Context, shared: String? = null, timeoutMillis: Long = BindTimeoutMillis): FluidPdfConnection? {
      if (!FluidPdfIsolation.engineAvailable) return null
      val app = context.applicationContext ?: context
      val instance = shared ?: "doc${instances.incrementAndGet()}"
      val ready = CompletableDeferred<IBinder?>()
      val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) { ready.complete(service) }
        override fun onServiceDisconnected(name: ComponentName?) { }
        override fun onNullBinding(name: ComponentName?) { ready.complete(null) }
        override fun onBindingDied(name: ComponentName?) { ready.complete(null) }
      }
      val intent = Intent(app, FluidPdfService::class.java)
      val bound = try {
        if (Build.VERSION.SDK_INT >= 29) {
          app.bindIsolatedService(intent, Context.BIND_AUTO_CREATE, instance, { it.run() }, connection)
        } else {
          app.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }
      } catch (_: SecurityException) {
        false
      } catch (_: IllegalArgumentException) {
        false
      }
      if (!bound) {
        try { app.unbindService(connection) } catch (_: IllegalArgumentException) { }
        return null
      }
      val binder = try {
        withTimeoutOrNull(timeoutMillis) { ready.await() }
      } catch (t: Throwable) {
        try { app.unbindService(connection) } catch (_: IllegalArgumentException) { }
        throw t
      }
      if (binder == null) {
        try { app.unbindService(connection) } catch (_: IllegalArgumentException) { }
        return null
      }
      val listener = Listener()
      return FluidPdfConnection(app, connection, binder, instance, listener).also { made ->
        // Le ultime parole: senza, una caduta per la guardia vale come un PDF ostile (la sicurezza di prima).
        try { made.call(PdfProtocol.Listen, { it.writeStrongBinder(listener) }) { } } catch (_: IOException) { }
        limitsForTest?.let { limits ->
          made.call(PdfProtocol.Tune, {
            it.writeLong(limits.idleMillis); it.writeLong(limits.stalledReadMillis); it.writeLong(limits.callMillis)
            it.writeLong(limits.tickMillis)
          }) { }
        }
      }
    }
  }
}

/**
 * Il processo del motore è caduto. [inFlight] vero se cadeva mentre lavorava a una domanda (colpa probabile del file);
 * [exitReason] il motivo detto dalla guardia prima di uscire ([PdfProtocol.ExitReason]), 0 se il processo non ha detto niente.
 */
internal class PdfEngineDied(message: String, val inFlight: Boolean, cause: Throwable? = null, val exitReason: Int = 0) :
  java.io.IOException(message, cause)

/** Il motore ha risposto con uno stato diverso da `Ok` ([PdfProtocol.Status]). */
internal class PdfEngineAnswer(val status: Int, message: String, cause: Throwable? = null) : java.io.IOException(message, cause)

/** F8.31c · La domanda non è arrivata al motore, che è vivo: il binder non ha passato il descrittore (o la risposta). */
internal class PdfTransportFailed(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)
