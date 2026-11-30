package dev.antigravity.fluidengine.viewer.pdf

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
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
 */
internal class FluidPdfConnection private constructor(
  private val context: Context,
  private val connection: ServiceConnection,
  val binder: IBinder,
  val instance: String,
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
        throw PdfEngineDied("Il motore PDF è caduto", inFlight = true, cause = e)
      } catch (e: RemoteException) {
        throw PdfEngineDied("Il motore PDF non risponde", inFlight = true, cause = e)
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

  override fun close() {
    if (unbound) return
    unbound = true
    try { context.unbindService(connection) } catch (_: IllegalArgumentException) { }
  }

  companion object {
    private val instances = AtomicLong(0)

    /** Quanto si aspetta il processo nuovo: 15 s, a occhio (29/11/2026). Un avvio a freddo sta sotto il mezzo secondo. */
    const val BindTimeoutMillis: Long = 15_000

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
      return FluidPdfConnection(app, connection, binder, instance)
    }
  }
}

/** Il processo del motore è caduto. [inFlight] vero se cadeva mentre lavorava a una domanda (colpa probabile del file). */
internal class PdfEngineDied(message: String, val inFlight: Boolean, cause: Throwable? = null) : java.io.IOException(message, cause)

/** Il motore ha risposto con uno stato diverso da `Ok` ([PdfProtocol.Status]). */
internal class PdfEngineAnswer(val status: Int, message: String, cause: Throwable? = null) : java.io.IOException(message, cause)
