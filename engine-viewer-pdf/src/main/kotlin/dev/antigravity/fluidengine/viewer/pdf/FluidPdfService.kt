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
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * F8.31 · Il motore PDF nel suo processo, **isolato** (`android:isolatedProcess="true"` nel manifesto del modulo): nessun
 * permesso, nessun file dell'app, nessuna rete; riceve il descrittore del file e risponde con le pagine, il testo, i
 * collegamenti. Un PDF ostile che fa cadere PDFium fa cadere questo processo e basta: l'app riceve un `DeadObjectException`
 * e mostra «Non riesco ad aprirlo». Da Android 10 ogni documento ha il suo processo ([FluidPdfConnection]), così un
 * documento non legge mai la memoria di un altro.
 *
 * **La guardia** (F8.31c, [PdfGuard]). Conta il tempo in cui il motore lavora **senza leggere il file**: oltre
 * [PdfGuard.Limits.idleMillis] (un PDF fatto per non finire mai) il processo esce, come prima. Un motore che aspetta il
 * file (il NAS lento) non è fermo: esce solo se una lettura non torna da [PdfGuard.Limits.stalledReadMillis], o se la
 * domanda supera [PdfGuard.Limits.callMillis]. Prima di uscire dice perché all'ascoltatore dell'app ([PdfProtocol.Listen]):
 * un file lento non fa passare il documento a «rotto».
 *
 * **Le letture** passano da [PdfFileReader]: gli errori passeggeri si ritentano; un errore che resta dà
 * [PdfProtocol.Status.Retry] e il documento resta aperto (si riapre nel motore prima della domanda dopo); la revoca
 * (`EACCES`, la cassaforte chiusa) chiude il documento e il duplicato subito ([PdfProtocol.Status.Unreadable]).
 *
 * Il protocollo è in [PdfProtocol]. Non si usa da fuori: lo lega [FluidPdfConnection].
 */
class FluidPdfService : Service() {
  private val documents = ConcurrentHashMap<Int, PdfiumEngine.Document>()
  private val handles = AtomicInteger(0)
  private val busySince = AtomicLong(0L)
  private val listeners = CopyOnWriteArrayList<IBinder>()
  @Volatile private var limits = PdfGuard.Limits()
  @Volatile private var spins = 0L

  override fun onCreate() {
    super.onCreate()
    // La guardia: un filo che guarda la domanda in corso e le letture del file.
    Thread({
      while (true) {
        SystemClock.sleep(limits.tickMillis)
        val io = PdfIo.process
        val reason = PdfGuard.verdict(SystemClock.elapsedRealtime(), busySince.get(), io.readingSince.get(),
          io.lastProgress.get(), limits)
        if (reason != 0) exit(reason)
      }
    }, "FluidPdfWatchdog").apply { isDaemon = true }.start()
  }

  /** Dice all'app perché il processo esce, le dà il tempo di sentirlo, ed esce. */
  private fun exit(reason: Int) {
    val message = when (reason) {
      PdfProtocol.ExitReason.Idle -> "Il motore lavora da più di ${limits.idleMillis / 1000} s senza leggere il file"
      PdfProtocol.ExitReason.StalledRead -> "Una lettura del file non torna da più di ${limits.stalledReadMillis / 1000} s"
      else -> "Una domanda dura da più di ${limits.callMillis / 1000} s"
    }
    Log.w(Tag, "$message: il processo esce")
    for (listener in listeners) {
      val data = Parcel.obtain()
      try {
        data.writeInterfaceToken(PdfProtocol.ListenerDescriptor)
        data.writeInt(reason)
        data.writeString(message)
        listener.transact(PdfProtocol.LastWords, data, null, IBinder.FLAG_ONEWAY)
      } catch (_: RemoteException) {
      } finally {
        data.recycle()
      }
    }
    if (listeners.isNotEmpty()) SystemClock.sleep(LastWordsMillis)
    Process.killProcess(Process.myPid())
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
      if (code !in PdfProtocol.FirstCode..PdfProtocol.LastCode) return super.onTransact(code, data, reply, flags)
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
      PdfProtocol.Listen -> {
        data.readStrongBinder()?.let { if (listeners.size < MaxListeners) listeners += it }
        out.writeInt(PdfProtocol.Status.Ok)
        return
      }
      PdfProtocol.Tune -> {
        if (!debuggable) return failed(out, "Solo nelle app di debug")
        limits = PdfGuard.Limits(data.readLong(), data.readLong(), data.readLong(), data.readLong())
        out.writeInt(PdfProtocol.Status.Ok)
        return
      }
      PdfProtocol.Spin -> {
        if (!debuggable) return failed(out, "Solo nelle app di debug")
        val until = SystemClock.elapsedRealtime() + data.readLong().coerceIn(0L, 600_000L)
        // Il motore che gira senza leggere, come un PDF fatto per non finire mai.
        while (SystemClock.elapsedRealtime() < until) spins++
        out.writeInt(PdfProtocol.Status.Ok)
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
          // F8.31c · Solo nelle app di debug: il descrittore rifiutato come da un telefono che non lo lascia leggere qui.
          val refuse = data.dataAvail() >= 4 && data.readInt() == 1 && debuggable
          PdfiumEngine.loadFailure?.let {
            out.writeInt(PdfProtocol.Status.Unavailable)
            out.writeString(it.toString())
            return
          }
          if (refuse) {
            out.writeInt(PdfProtocol.Status.Unreadable)
            out.writeString("pread: EACCES (rifiuto finto della prova)")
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
            is PdfiumEngine.Opened.Unreadable -> {
              out.writeInt(if (opened.transient) PdfProtocol.Status.Retry else PdfProtocol.Status.Unreadable)
              out.writeString(opened.message)
            }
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
    val document = documents[handle] ?: return answer(out, PdfProtocol.Status.NotOpen, "Documento $handle non aperto")
    when (val state = document.readable()) {
      is PdfRead.State.Revoked -> {
        // Il file non si legge più (la sezione della cassaforte chiusa, il permesso tolto): il duplicato si chiude adesso.
        documents.remove(handle)?.close()
        return answer(out, PdfProtocol.Status.Unreadable, "Il file non si legge più: $state")
      }
      is PdfRead.State.Transient -> return answer(out, PdfProtocol.Status.Retry, "Il file non risponde: $state")
      PdfRead.State.Ok -> Unit
    }
    // Dopo una lettura fallita il documento si riapre nel motore, dallo stesso descrittore.
    if (!document.refresh()) return answer(out, PdfProtocol.Status.Retry, "Il documento non si riapre dopo una lettura fallita")
    try {
      answerDocument(code, document, data, out)
    } catch (e: PdfiumEngine.ReadFailed) {
      out.setDataPosition(0)
      out.setDataSize(0)
      if (e.revoked) {
        documents.remove(handle)?.close()
        answer(out, PdfProtocol.Status.Unreadable, e.message.orEmpty())
      } else {
        answer(out, PdfProtocol.Status.Retry, e.message.orEmpty())
      }
    }
  }

  private fun answerDocument(code: Int, document: PdfiumEngine.Document, data: Parcel, out: Parcel) {
    // Una lettura fallita durante la domanda (anche se PDFium ha risposto lo stesso, magari senza una foto) non dà una
    // risposta a metà: [PdfiumEngine.Document.checkReads] la trasforma in Retry prima di scrivere.
    val before = document.failedReads
    when (code) {
      PdfProtocol.PageSize -> {
        val size = document.size(data.readInt())
        document.checkReads(before)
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
          document.checkReads(before)
          out.writeInt(PdfProtocol.Status.Ok)
          // Una bitmap grande viaggia nella memoria condivisa (ashmem), non nel binder.
          bitmap.writeToParcel(out, 0)
        } finally {
          bitmap.recycle()
        }
      }
      PdfProtocol.Text -> {
        val layout = document.text(data.readInt())
        document.checkReads(before)
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeText(out, layout)
      }
      PdfProtocol.Links -> {
        val links = document.links(data.readInt())
        document.checkReads(before)
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeLinks(out, links)
      }
      PdfProtocol.Outline -> {
        val outline = document.outline()
        document.checkReads(before)
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeOutline(out, outline)
      }
      PdfProtocol.Search -> {
        val query = data.readString().orEmpty().take(PdfProtocol.MaxStringChars)
        val from = data.readInt()
        val to = data.readInt()
        val limit = data.readInt().coerceIn(0, PdfProtocol.MaxMatches)
        val matches = document.search(query, from, to, limit)
        document.checkReads(before)
        out.writeInt(PdfProtocol.Status.Ok)
        PdfProtocol.writeMatches(out, matches)
      }
      else -> failed(out, "Domanda sconosciuta $code")
    }
  }

  private fun failed(out: Parcel, message: String) = answer(out, PdfProtocol.Status.Failed, message)

  private fun answer(out: Parcel, status: Int, message: String) {
    out.writeInt(status)
    out.writeString(message)
  }

  internal companion object {
    const val Tag = "FluidPdfService"
    /** Quanto il processo aspetta, dopo le ultime parole, prima di uscire: 250 ms, perché l'app le senta prima della caduta. */
    const val LastWordsMillis: Long = 250
    /** Gli ascoltatori di un processo: uno per collegamento; quello delle miniature ne ha uno solo anche lui. */
    const val MaxListeners: Int = 8
    /** Il tempo senza leggere oltre cui il processo esce: [PdfGuard.Limits.idleMillis] di serie. */
    const val WatchdogMillis: Long = 30_000
  }
}
