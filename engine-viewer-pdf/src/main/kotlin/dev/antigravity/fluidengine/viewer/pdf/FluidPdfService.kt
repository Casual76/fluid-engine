package dev.antigravity.fluidengine.viewer.pdf

import android.app.Service
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * F8.31 · Il motore PDF nel suo processo, **isolato** (`android:isolatedProcess="true"` nel manifesto del modulo): nessun
 * permesso, nessun file dell'app, nessuna rete; riceve il descrittore del file e risponde con le pagine, il testo, i
 * collegamenti. Un PDF ostile che fa cadere PDFium fa cadere questo processo e basta: l'app riceve un `DeadObjectException`
 * e mostra «Non riesco ad aprirlo». Da Android 10 ogni documento ha il suo processo ([FluidPdfConnection]), così un
 * documento non legge mai la memoria di un altro.
 *
 * **La guardia.** Una chiamata che resta nel motore oltre [WatchdogMillis] (un PDF fatto per non finire mai) fa uscire il
 * processo: l'app non resta appesa a un binder che non risponde.
 *
 * Il protocollo è in [PdfProtocol]. Non si usa da fuori: lo lega [FluidPdfConnection].
 */
class FluidPdfService : Service() {
  private val documents = ConcurrentHashMap<Int, PdfiumEngine.Document>()
  private val handles = AtomicInteger(0)
  private val busySince = java.util.concurrent.atomic.AtomicLong(0L)

  override fun onCreate() {
    super.onCreate()
    // La guardia: un filo che guarda la chiamata in corso.
    Thread({
      while (true) {
        SystemClock.sleep(1_000)
        val since = busySince.get()
        if (since != 0L && SystemClock.elapsedRealtime() - since > WatchdogMillis) {
          Log.w(Tag, "Una chiamata al motore PDF dura da più di ${WatchdogMillis / 1000} s: il processo esce")
          Process.killProcess(Process.myPid())
        }
      }
    }, "FluidPdfWatchdog").apply { isDaemon = true }.start()
  }

  override fun onBind(intent: Intent?): IBinder = engine

  override fun onDestroy() {
    documents.values.forEach { it.close() }
    documents.clear()
    super.onDestroy()
  }

  private val debuggable: Boolean
    get() = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

  private val engine = object : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
      if (code == INTERFACE_TRANSACTION) return super.onTransact(code, data, reply, flags)
      if (code !in PdfProtocol.Open..PdfProtocol.Probe) return super.onTransact(code, data, reply, flags)
      data.enforceInterface(PdfProtocol.Descriptor)
      val out = reply ?: return true
      busySince.set(SystemClock.elapsedRealtime())
      try {
        answer(code, data, out)
      } catch (e: Exception) {
        // Una domanda che il motore non regge (una pagina rotta) è una risposta, non una caduta del processo.
        out.setDataPosition(0)
        out.setDataSize(0)
        out.writeInt(PdfProtocol.Status.Failed)
        out.writeString(e.javaClass.simpleName + ": " + (e.message ?: ""))
      } finally {
        busySince.set(0L)
      }
      return true
    }
  }

  private fun answer(code: Int, data: Parcel, out: Parcel) {
    when (code) {
      PdfProtocol.Probe -> {
        out.writeInt(PdfProtocol.Status.Ok)
        out.writeInt(if (Build.VERSION.SDK_INT >= 28 && Process.isIsolated()) 1 else 0)
        out.writeInt(Process.myUid())
        out.writeInt(Process.myPid())
        // Prova a leggere un file dell'app: dal processo isolato non deve riuscire.
        val path = data.readString()
        val read = path?.let { runCatching { File(it).readBytes().size }.getOrNull() }
        out.writeInt(read ?: -1)
        out.writeString(PdfiumEngine.loadFailure?.toString())
        // Quanti documenti (e quindi quanti descrittori ricevuti) il processo tiene aperti adesso.
        out.writeInt(documents.size)
        return
      }
      PdfProtocol.Exit -> {
        if (!debuggable) return failed(out, "Solo nelle app di debug")
        out.writeInt(PdfProtocol.Status.Ok)
        Log.w(Tag, "Uscita chiesta dalla prova: il processo cade come con un PDF ostile")
        Process.killProcess(Process.myPid())
        return
      }
      PdfProtocol.Open -> {
        val descriptor = if (data.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(data) else null
        if (descriptor == null) return failed(out, "Nessun file")
        // Il contratto dei descrittori ricevuti: il processo chiude il suo duplicato **sempre** (apertura che fallisce,
        // documento chiuso dall'app, file che smette di leggersi, errore), così un descrittore della cassaforte non resta
        // leggibile da qui dopo che la sezione si è chiusa. Un documento aperto lo tiene e lo chiude con sé.
        var kept = false
        try {
          val password = data.readString()
          PdfiumEngine.loadFailure?.let {
            out.writeInt(PdfProtocol.Status.Unavailable)
            out.writeString(it.toString())
            return
          }
          when (val opened = PdfiumEngine.open(descriptor, password)) {
            is PdfiumEngine.Opened.Ok -> {
              val handle = handles.incrementAndGet()
              documents[handle] = opened.document
              kept = true
              val properties = try { opened.document.properties() } catch (e: Exception) {
                FluidPdfProperties(opened.document.pageCount)
              }
              out.writeInt(PdfProtocol.Status.Ok)
              out.writeInt(handle)
              PdfProtocol.writeProperties(out, properties)
            }
            PdfiumEngine.Opened.NeedsPassword -> { out.writeInt(PdfProtocol.Status.NeedsPassword); out.writeString("") }
            PdfiumEngine.Opened.WrongPassword -> { out.writeInt(PdfProtocol.Status.WrongPassword); out.writeString("") }
            is PdfiumEngine.Opened.Corrupt -> { out.writeInt(PdfProtocol.Status.Corrupt); out.writeString(opened.message) }
          }
        } finally {
          if (!kept) try { descriptor.close() } catch (_: java.io.IOException) { }
        }
        return
      }
    }
    val handle = data.readInt()
    if (code == PdfProtocol.Close) {
      documents.remove(handle)?.close()
      out.writeInt(PdfProtocol.Status.Ok)
      return
    }
    val document = documents[handle] ?: return failed(out, "Documento $handle non aperto")
    if (!document.readable()) {
      // Il file non si legge più (la sezione della cassaforte chiusa, il permesso tolto): il duplicato si chiude adesso.
      documents.remove(handle)?.close()
      return failed(out, "Il file non si legge più")
    }
    try {
      answerDocument(code, document, data, out)
    } catch (e: Exception) {
      if (!document.readable()) documents.remove(handle)?.close()
      throw e
    }
  }

  private fun answerDocument(code: Int, document: PdfiumEngine.Document, data: Parcel, out: Parcel) {
    when (code) {
      PdfProtocol.PageSize -> {
        val size = document.size(data.readInt())
        out.writeInt(PdfProtocol.Status.Ok)
        out.writeFloat(size[0])
        out.writeFloat(size[1])
      }
      PdfProtocol.Render -> {
        val index = data.readInt()
        val width = data.readInt()
        val height = data.readInt()
        val bitmap = document.render(index, width, height)
        try {
          out.writeInt(PdfProtocol.Status.Ok)
          // Una bitmap grande viaggia nella memoria condivisa (ashmem), non nel binder.
          bitmap.writeToParcel(out, 0)
        } finally {
          bitmap.recycle()
        }
      }
      PdfProtocol.Text -> {
        val layout = document.text(data.readInt())
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeText(out, layout)
      }
      PdfProtocol.Links -> {
        val links = document.links(data.readInt())
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeLinks(out, links)
      }
      PdfProtocol.Outline -> {
        val outline = document.outline()
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeOutline(out, outline)
      }
      PdfProtocol.Search -> {
        val query = data.readString().orEmpty().take(PdfProtocol.MaxStringChars)
        val from = data.readInt()
        val to = data.readInt()
        val limit = data.readInt().coerceIn(0, PdfProtocol.MaxMatches)
        val matches = document.search(query, from, to, limit)
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeMatches(out, matches)
      }
      else -> failed(out, "Domanda sconosciuta $code")
    }
  }

  private fun failed(out: Parcel, message: String) {
    out.writeInt(PdfProtocol.Status.Failed)
    out.writeString(message)
  }

  internal companion object {
    const val Tag = "FluidPdfService"
    /** Oltre questo una chiamata al motore fa uscire il processo: 30 s, a occhio (29/11/2026). Una pagina normale sta sotto il secondo. */
    const val WatchdogMillis: Long = 30_000
  }
}
