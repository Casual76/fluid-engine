package dev.antigravity.fluidengine.viewer.pdf

import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import io.legere.pdfiumandroid.api.PdfiumSource
import java.io.FileDescriptor
import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * F8.31c · Come si legge un file che può essere lento o sparire per un attimo: un descrittore proxy
 * (`StorageManager.openProxyFileDescriptor`) del NAS dell'archivio o della cassaforte.
 *
 * - **Passeggero** è un errore che può non ripetersi: `EIO` (il Wi-Fi, il NAS che non risponde entro la sua scadenza),
 *   `EAGAIN`, `EINTR`, `ETIMEDOUT`, la rete giù. Si ritenta [Attempts] volte dopo il primo, con le attese di [backoff].
 * - **Definitivo** è tutto il resto, e in particolare `EACCES`, `EPERM` e `EBADF`: la cassaforte chiusa, il permesso tolto.
 *   Non si ritenta: per la cassaforte è la revoca, e il processo isolato chiude il suo duplicato subito.
 *
 * Pure le regole ([transient], [backoff]): le provano i test sulla JVM.
 */
internal object PdfRead {
  /** I tentativi dopo il primo: 2, a occhio (30/11/2026). Col NAS (15 s di scadenza per lettura) il caso peggio è ~46 s. */
  const val Attempts: Int = 2

  /** L'attesa prima del tentativo [attempt] (da 0): 250 ms, poi 1 s. */
  fun backoff(attempt: Int): Long = if (attempt <= 0) 250L else 1_000L

  private val transientErrors: Set<Int> = setOfNotNull(
    OsConstants.EIO, OsConstants.EAGAIN, OsConstants.EINTR, OsConstants.ETIMEDOUT, OsConstants.ENOTCONN,
    OsConstants.ECONNRESET, OsConstants.ECONNABORTED, OsConstants.ENETDOWN, OsConstants.ENETUNREACH,
    OsConstants.EHOSTUNREACH, OsConstants.EBUSY, OsConstants.ENOMEM,
  )

  /** Vero se l'errore [errno] può passare da solo (si ritenta); falso se è definitivo (la revoca, il file sparito). */
  fun transient(errno: Int): Boolean = errno in transientErrors

  /** Il nome di [errno] («EACCES»), per i messaggi. */
  fun name(errno: Int): String = try { OsConstants.errnoName(errno) ?: "errno $errno" } catch (_: Throwable) { "errno $errno" }

  /** Come è andata una prova di lettura. */
  sealed interface State {
    object Ok : State
    /** Non si legge e non si leggerà: la revoca della cassaforte, il permesso tolto, il descrittore chiuso. */
    class Revoked(val errno: Int) : State { override fun toString() = name(errno) }
    /** Non si legge adesso, anche dopo i tentativi: può tornare (il NAS, il Wi-Fi). */
    class Transient(val errno: Int) : State { override fun toString() = name(errno) }
  }

  /**
   * Un `pread` di [length] byte all'offset [offset] con i tentativi sugli errori passeggeri. Ritorna i byte letti (0 alla
   * fine del file), o lancia l'[ErrnoException] dell'ultimo tentativo. [watch] segna la lettura in corso per la guardia.
   */
  fun pread(io: PdfPread, buffer: ByteArray, at: Int, length: Int, offset: Long, watch: PdfIo? = null,
    attempts: Int = Attempts, sleep: (Long) -> Unit = SystemClock::sleep): Int {
    var attempt = 0
    watch?.begin()
    try {
      while (true) {
        val errno = try {
          return io.read(buffer, at, length, offset)
        } catch (e: ErrnoException) {
          e.errno
        } catch (_: InterruptedIOException) {
          OsConstants.EINTR
        }
        if (!transient(errno) || attempt >= attempts) throw ErrnoException("pread", errno)
        sleep(backoff(attempt))
        attempt++
      }
    } finally {
      watch?.end()
    }
  }

  fun pread(fd: FileDescriptor, buffer: ByteArray, at: Int, length: Int, offset: Long, watch: PdfIo? = null): Int =
    pread(PdfPread.of(fd), buffer, at, length, offset, watch)

  /**
   * Il `pread` più grande che si chiede in una volta: 256 KiB. Una lettura grande (una foto di qualche MB in un PDF) si fa
   * a pezzi, e ogni pezzo segna il suo avanzamento: per un descrittore proxy un `pread` da 4 MB sono decine di giri fino al
   * fornitore, e la guardia lo prenderebbe per una lettura appesa anche mentre i byte arrivano (visto sull'emulatore).
   */
  const val MaxPread: Int = 256 * 1024

  /** Riempie [length] byte da [offset], coi tentativi, a pezzi di al più [MaxPread]. Falso se il file finisce prima. */
  fun readFully(io: PdfPread, buffer: ByteArray, at: Int, length: Int, offset: Long, watch: PdfIo? = null,
    sleep: (Long) -> Unit = SystemClock::sleep): Boolean {
    var filled = 0
    while (filled < length) {
      val n = pread(io, buffer, at + filled, min(length - filled, MaxPread), offset + filled, watch, sleep = sleep)
      if (n <= 0) return false
      filled += n
    }
    return true
  }

  /** Un byte all'inizio del file, coi tentativi: si legge ancora? */
  fun probe(io: PdfPread, watch: PdfIo? = null, sleep: (Long) -> Unit = SystemClock::sleep): State = try {
    pread(io, ByteArray(1), 0, 1, 0, watch, sleep = sleep)
    State.Ok
  } catch (e: ErrnoException) {
    if (transient(e.errno)) State.Transient(e.errno) else State.Revoked(e.errno)
  } catch (_: Exception) {
    State.Revoked(OsConstants.EBADF)
  }

  fun probe(fd: FileDescriptor, watch: PdfIo? = null): State = probe(PdfPread.of(fd), watch)
}

/** F8.31c · Un `pread` sul file: quello vero ([of]), o uno finto nelle prove sulla JVM. Lancia `ErrnoException`. */
internal fun interface PdfPread {
  fun read(buffer: ByteArray, at: Int, length: Int, offset: Long): Int

  companion object {
    fun of(fd: FileDescriptor) = PdfPread { buffer, at, length, offset -> Os.pread(fd, buffer, at, length, offset) }
  }
}

/**
 * F8.31c · Le letture del file in corso nel processo isolato, per la guardia di [FluidPdfService]: quando è cominciata la
 * lettura in corso ([readingSince], 0 se nessuna) e quando è finita l'ultima ([lastProgress]). Un motore che aspetta il
 * file **non è** un motore che gira a vuoto.
 */
internal class PdfIo {
  private val inFlight = AtomicInteger(0)
  val readingSince = AtomicLong(0L)
  val lastProgress = AtomicLong(0L)

  fun begin() {
    if (inFlight.getAndIncrement() == 0) readingSince.set(SystemClock.elapsedRealtime())
  }

  fun end() {
    lastProgress.set(SystemClock.elapsedRealtime())
    if (inFlight.decrementAndGet() == 0) readingSince.set(0L)
  }

  companion object {
    /** Quella del processo: le letture di tutti i documenti (un processo per documento, o quello delle miniature). */
    val process = PdfIo()
  }
}

/**
 * F8.31c · PDFium legge il file da qui (`FPDF_LoadCustomDocument`), non più col `pread` nativo: così ogni lettura passa
 * dai tentativi di [PdfRead] e segna il suo avanzamento per la guardia.
 *
 * - **I blocchi.** Le letture piccole (PDFium chiede pezzi da poche centinaia di byte) si servono da blocchi di
 *   [BlockSize] tenuti in memoria, al più [MaxBlocks]: con un descrittore proxy ogni `pread` è un giro fino al fornitore,
 *   e i blocchi ne tolgono la gran parte. Le letture grandi vanno dritte al file.
 * - **Gli errori.** Una lettura che fallisce anche dopo i tentativi dà a PDFium un errore (la domanda fallisce, il motore
 *   resta in piedi) e lo conta in [failures]; un errore definitivo ricorda il suo `errno` in [revoked].
 *
 * Le chiamate arrivano col lucchetto del motore ([PdfiumEngine.lock]): un filo alla volta.
 */
internal class PdfFileReader(
  private val io: PdfPread,
  override val length: Long,
  private val watch: PdfIo = PdfIo.process,
  private val sleep: (Long) -> Unit = SystemClock::sleep,
) : PdfiumSource {
  constructor(fd: FileDescriptor, length: Long) : this(PdfPread.of(fd), length)

  private val blocks = object : LinkedHashMap<Long, ByteArray>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?) = size > MaxBlocks
  }

  /** Quante letture sono fallite dopo i tentativi, da quando il documento è aperto. */
  val failures = AtomicInteger(0)

  /** L'`errno` di un errore definitivo (la revoca), o `null`. */
  @Volatile var revoked: Int? = null
    private set

  /** Vero dopo una lettura fallita: il documento nel motore va riaperto prima della domanda dopo. */
  @Volatile var dirty: Boolean = false

  override fun read(position: Long, buffer: ByteArray, size: Int): Int {
    if (position < 0 || size <= 0 || position > length - size) return -1
    return try {
      if (size >= BlockSize) {
        if (PdfRead.readFully(io, buffer, 0, size, position, watch, sleep)) size else failed(null)
      } else {
        var copied = 0
        while (copied < size) {
          val at = position + copied
          val index = at / BlockSize
          val block = block(index) ?: return failed(null)
          val offset = (at - index * BlockSize).toInt()
          val n = min(size - copied, block.size - offset)
          if (n <= 0) return failed(null)
          System.arraycopy(block, offset, buffer, copied, n)
          copied += n
        }
        size
      }
    } catch (e: ErrnoException) {
      failed(e.errno)
    }
  }

  private fun block(index: Long): ByteArray? {
    blocks[index]?.let { return it }
    val start = index * BlockSize
    val size = min(BlockSize.toLong(), length - start).toInt()
    if (size <= 0) return null
    val block = ByteArray(size)
    if (!PdfRead.readFully(io, block, 0, size, start, watch, sleep)) return null
    blocks[index] = block
    return block
  }

  private fun failed(errno: Int?): Int {
    failures.incrementAndGet()
    dirty = true
    if (errno != null && !PdfRead.transient(errno)) revoked = errno
    return -1
  }

  /** I byte da [offset], al più [length], senza i blocchi (per la versione e la cifratura). */
  fun readDirect(offset: Long, length: Int): ByteArray {
    val buffer = ByteArray(length)
    var filled = 0
    while (filled < length) {
      val n = try { PdfRead.pread(io, buffer, filled, length - filled, offset + filled, watch, sleep = sleep) } catch (_: ErrnoException) { break }
      if (n <= 0) break
      filled += n
    }
    return buffer.copyOf(filled)
  }

  /** Si legge ancora? Un byte all'inizio, dal file e non dai blocchi. */
  fun probe(): PdfRead.State = PdfRead.probe(io, watch, sleep).also { if (it is PdfRead.State.Revoked) revoked = it.errno }

  /** Butta i blocchi: dopo una lettura fallita, e alla chiusura. */
  fun forget() = blocks.clear()

  override fun close() = forget()

  companion object {
    /** 64 KiB, a occhio (30/11/2026): un giro fino al fornitore porta 64 KiB invece di qualche centinaio di byte. */
    const val BlockSize: Int = 64 * 1024
    /** 32 blocchi, 2 MiB per documento nel processo isolato. */
    const val MaxBlocks: Int = 32
  }
}
