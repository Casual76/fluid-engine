package dev.antigravity.fluidengine.vault

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.ClosedChannelException
import java.nio.channels.NonWritableChannelException
import java.nio.channels.SeekableByteChannel
import java.security.GeneralSecurityException
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.withLock

/**
 * Una lettura aperta di un file della cassaforte, che la sezione ferma quando si chiude (F8.32): [VaultFileChannel], e
 * attraverso lui il flusso e il descrittore.
 */
internal interface VaultOpenReader {
  /** La sezione si è chiusa: azzera la chiave e il chiaro, e da adesso ogni lettura è un errore. */
  fun revoke()
}

/**
 * Una lettura aperta di un file della cassaforte ([VaultFile.openChannel], [VaultFile.openInputStream],
 * [VaultFile.openFileDescriptor]) si è fermata perché **la sezione si è chiusa**: [VaultSection.lock], la richiusura a
 * tempo, lo schermo spento, il blocco dell'app, [VaultSection.reset]. Il file non è rovinato: si riapre dopo aver riaperto
 * la sezione. La causa è [VaultException.Locked], così l'app ha la sua frase ([VaultLabels.locked]).
 */
class VaultLockedStreamException(
  /** Il nome della sezione che si è chiusa. */
  val section: String,
) : IOException("la sezione «$section» si è chiusa: il file non si legge più", VaultException.Locked(section))

/**
 * F8.32 · **Un file della cassaforte letto a intervalli**: si legge un pezzo qualunque senza decifrare quello che c'è
 * prima, come il `SeekableByteChannel` dello «streaming AEAD» di Tink. È un `SeekableByteChannel` di sola lettura: si
 * sposta con [position], legge con [read] o, senza spostarsi, con [readAt] (anche da più fili insieme, uno alla volta).
 *
 * Funziona sul formato di sempre (`"FVS1"`, i pezzi da 64 KiB di [VaultFile]): ogni pezzo è AES-256-GCM con il suo numero
 * e il segno «ultimo» nel nonce, quindi dalla lunghezza del file si sa dove sta e si autentica da solo. Niente formato
 * nuovo: i file scritti dalla 4.0 in poi si leggono così senza riscriverli.
 *
 * - **All'apertura** si decifra l'ultimo pezzo: la grandezza ([size]) è autenticata prima di dare un byte, e un file
 *   accorciato, allungato o col pezzo finale tolto non si apre ([VaultCorruptStreamException]). L'ultimo pezzo resta pronto
 *   (il `PdfRenderer` legge per prima cosa la coda del PDF).
 * - **Un pezzo toccato, spostato o di un altro file** si scopre quando lo si legge: [VaultCorruptStreamException] per
 *   quell'intervallo, gli altri pezzi restano leggibili.
 * - **In memoria** c'è un pezzo solo in chiaro (64 KiB), quello letto per ultimo; niente va su disco.
 * - **La sezione che si chiude ferma il canale**: la chiave del file e il pezzo in chiaro si azzerano, e da quando
 *   [VaultSection.lock] torna ogni lettura dà [VaultLockedStreamException] ([isRevoked] diventa vero). Una lettura a metà
 *   finisce al più il pezzo che stava decifrando.
 * - **Leggere conta come usare la sezione**: in una sezione all'impronta sposta in avanti la richiusura (al più una volta
 *   al secondo). Un video che scorre la tiene aperta; un visore fermo no, e alla richiusura smette di leggere.
 * - **Il file letto è quello che c'era all'apertura**: una [VaultFile.write] intanto mette il nuovo al suo posto, e il
 *   canale continua a leggere il vecchio finché non si chiude (su Android; sul computer di prova Windows non lascia
 *   sostituire un file aperto).
 *
 * Si chiude con [close]: chi lo apre lo chiude. Le letture sono bloccanti (un pezzo dal disco e la sua decifratura,
 * frazioni di millisecondo): fuori dal thread principale.
 */
class VaultFileChannel private constructor(
  private val section: VaultSection,
  /** Il nome del file nella sezione. */
  val name: String,
  private val raf: RandomAccessFile,
  private val layout: Layout,
  private val key: ByteArray,
) : SeekableByteChannel, VaultOpenReader {
  private val lock = ReentrantLock()
  @Volatile private var revoked = false
  @Volatile private var closed = false
  private var spec: SecretKeySpec? = SecretKeySpec(key, "AES")
  private val cipher: Cipher = Cipher.getInstance("AES/GCM/NoPadding")
  private val stored = ByteArray(layout.segmentSize + VaultCrypto.TagBytes)
  // Più grande del pezzo: il GCM di qualche fornitore chiede spazio anche per il tag prima di toglierlo.
  private val plain = ByteArray(layout.segmentSize + VaultCrypto.TagBytes)
  private var cachedIndex = -1L
  private var cachedLength = 0
  private var position = 0L

  /** Per le prove: quanti pezzi si sono decifrati finora (l'ultimo, all'apertura, compreso). */
  internal var decryptedSegments = 0
    private set

  /** Vero se la sezione si è chiusa mentre il canale era aperto: ogni lettura dà [VaultLockedStreamException]. */
  val isRevoked: Boolean get() = revoked

  /** Aperto: né chiuso da chi l'ha aperto né fermato dalla sezione. */
  override fun isOpen(): Boolean = !closed && !revoked

  /** La grandezza del file in chiaro, autenticata all'apertura. */
  override fun size(): Long {
    ensureReadable()
    return layout.plainSize
  }

  override fun position(): Long {
    ensureReadable()
    return lock.withLock { position }
  }

  /** Sposta la lettura a [newPosition] (anche oltre la fine: [read] darà -1). */
  override fun position(newPosition: Long): VaultFileChannel {
    require(newPosition >= 0) { "posizione negativa: $newPosition" }
    ensureReadable()
    lock.withLock { position = newPosition }
    return this
  }

  /** La posizione, senza controlli: per [asInputStream], il cui `mark` non può lanciare. */
  internal val currentPosition: Long get() = lock.withLock { position }

  /**
   * Legge dalla posizione corrente in [dst] e la sposta avanti. Riempie [dst] quanto può (attraversa i pezzi), -1 alla
   * fine del file.
   *
   * @throws VaultLockedStreamException se la sezione si è chiusa.
   * @throws VaultCorruptStreamException se un pezzo letto non torna.
   * @throws ClosedChannelException dopo [close].
   */
  override fun read(dst: ByteBuffer): Int {
    section.beforeReaderRead()
    lock.withLock {
      ensureReadable()
      if (!dst.hasRemaining()) return 0
      val n = copyOut(position, dst.remaining()) { source, offset, length -> dst.put(source, offset, length) }
      if (n > 0) position += n
      return n
    }
  }

  /**
   * Legge al più [length] byte da [position] in [dst] a partire da [offset], **senza spostare** la posizione del canale:
   * quello che serve a un descrittore o a chi legge da più fili. Riempie quanto può; -1 se [position] è alla fine o oltre.
   *
   * @throws VaultLockedStreamException se la sezione si è chiusa.
   * @throws VaultCorruptStreamException se un pezzo letto non torna.
   * @throws ClosedChannelException dopo [close].
   */
  fun readAt(position: Long, dst: ByteArray, offset: Int = 0, length: Int = dst.size - offset): Int {
    require(position >= 0) { "posizione negativa: $position" }
    if (offset < 0 || length < 0 || offset > dst.size - length) throw IndexOutOfBoundsException("offset $offset, length $length, dst ${dst.size}")
    section.beforeReaderRead()
    lock.withLock {
      ensureReadable()
      if (length == 0) return 0
      var written = 0
      return copyOut(position, length) { source, from, n ->
        System.arraycopy(source, from, dst, offset + written, n)
        written += n
      }
    }
  }

  /** Non si scrive: il file si riscrive intero con [VaultFile.write]. */
  override fun write(src: ByteBuffer): Int = throw NonWritableChannelException()

  /** Non si scrive: il file si riscrive intero con [VaultFile.write]. */
  override fun truncate(size: Long): SeekableByteChannel = throw NonWritableChannelException()

  /**
   * Un `InputStream` sopra il canale, dalla posizione corrente: legge e sposta il canale, `skip` salta senza decifrare,
   * `mark` e `reset` funzionano (i decodificatori di immagini li usano). Chiuderlo chiude il canale.
   */
  fun asInputStream(): InputStream = VaultChannelInputStream(this)

  /** Chiude il canale: la chiave del file e il pezzo in chiaro si azzerano, il file sul disco si chiude. */
  override fun close() {
    if (closed) return
    closed = true
    lock.withLock { wipe() }
    section.untrack(this)
  }

  override fun revoke() {
    // Prima il segno (la lettura in corso lo vede al pezzo dopo), poi il monitor: quando torna, niente più chiaro qui.
    revoked = true
    lock.withLock { wipe() }
    // Fuori dal monitor: il descrittore fa buttare al kernel le pagine che tiene (VaultFileDescriptor.kt).
    afterRevoke?.invoke()
  }

  /** Chi sta sopra il canale e tiene una copia sua da buttare alla revoca: il descrittore. */
  @Volatile internal var afterRevoke: (() -> Unit)? = null

  /** Per le prove: vero se la chiave e il pezzo in chiaro sono a zero. */
  internal val isWiped: Boolean get() = lock.withLock { key.all { it == 0.toByte() } && plain.all { it == 0.toByte() } && spec == null }

  private fun ensureReadable() {
    if (closed) throw ClosedChannelException()
    if (revoked) throw VaultLockedStreamException(section.name)
  }

  /** Da [from], al più [max] byte, pezzo dopo pezzo; [sink] riceve il chiaro e lo copia dove serve. Col monitor preso. */
  private inline fun copyOut(from: Long, max: Int, sink: (ByteArray, Int, Int) -> Unit): Int {
    if (from >= layout.plainSize) return -1
    var at = from
    var remaining = minOf(max.toLong(), layout.plainSize - from)
    var total = 0
    while (remaining > 0) {
      // A ogni pezzo: una chiusura arrivata a metà ferma qui, prima di decifrare o copiare altro.
      ensureReadable()
      val index = at / layout.segmentSize
      val within = (at - index * layout.segmentSize).toInt()
      val length = load(index)
      if (within >= length) throw VaultCorruptStreamException("pezzo $index più corto del previsto")
      val n = minOf(remaining, (length - within).toLong()).toInt()
      sink(plain, within, n)
      total += n
      at += n
      remaining -= n
      afterSegmentForTests?.invoke(index)
    }
    return total
  }

  /** Per le prove: chiamato dopo ogni pezzo copiato, col monitor preso (per chiudere la sezione a metà lettura). */
  @Volatile internal var afterSegmentForTests: ((Long) -> Unit)? = null

  /** Il pezzo [index] in chiaro in [plain] (decifrato adesso, o già pronto): la sua lunghezza. Col monitor preso. */
  private fun load(index: Long): Int {
    if (index == cachedIndex) return cachedLength
    cachedIndex = -1
    val last = index == layout.segments - 1
    val storedLength = if (last) layout.lastStored else layout.segmentSize + VaultCrypto.TagBytes
    val offset = VaultFile.HeaderBytes + index * (layout.segmentSize + VaultCrypto.TagBytes.toLong())
    try {
      raf.seek(offset)
      raf.readFully(stored, 0, storedLength)
    } catch (e: EOFException) {
      throw VaultCorruptStreamException("pezzo $index troncato", e)
    }
    val length = try {
      cipher.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(VaultCrypto.TagBits, VaultFile.nonce(layout.prefix, index.toInt(), last)))
      cipher.updateAAD(layout.header)
      cipher.doFinal(stored, 0, storedLength, plain, 0)
    } catch (e: AEADBadTagException) {
      plain.fill(0)
      throw VaultCorruptStreamException("pezzo $index non valido", VaultException.Corrupt(cause = e))
    } catch (e: GeneralSecurityException) {
      plain.fill(0)
      throw VaultCorruptStreamException("pezzo $index non valido", VaultException.Corrupt(cause = e))
    }
    // Dietro un pezzo corto (l'ultimo) non resta il chiaro del pezzo letto prima.
    plain.fill(0, length, plain.size)
    cachedIndex = index
    cachedLength = length
    decryptedSegments++
    return length
  }

  private fun wipe() {
    key.fill(0)
    plain.fill(0)
    cachedIndex = -1
    cachedLength = 0
    // La copia della chiave dentro `SecretKeySpec` non si azzera (Java non lo permette): si lascia al GC.
    spec = null
    try {
      raf.close()
    } catch (_: IOException) {
    }
  }

  /**
   * Dove stanno i pezzi, dalla lunghezza del file: l'intestazione, `n` pezzi pieni da `grandezza + 16`, l'ultimo da 16 a
   * `grandezza + 16` byte (16 se il file è vuoto). È lo schema di [VaultFile] da sempre.
   */
  internal class Layout(
    val header: ByteArray,
    val segmentSize: Int,
    val salt: ByteArray,
    val prefix: ByteArray,
    val segments: Long,
    val lastStored: Int,
    val plainSize: Long,
  ) {
    companion object {
      fun read(raf: RandomAccessFile): Layout {
        val length = raf.length()
        if (length < VaultFile.HeaderBytes) throw VaultCorruptStreamException("intestazione troncata")
        val header = ByteArray(VaultFile.HeaderBytes)
        raf.seek(0)
        raf.readFully(header)
        val buffer = ByteBuffer.wrap(header)
        val magic = ByteArray(4).also { buffer.get(it) }
        if (!magic.contentEquals(VaultFile.Magic)) throw VaultCorruptStreamException("non è un file della cassaforte")
        val segmentSize = buffer.int
        if (segmentSize !in 16..(16 * 1024 * 1024)) throw VaultCorruptStreamException("pezzi di $segmentSize byte")
        val salt = ByteArray(VaultFile.SaltBytes).also { buffer.get(it) }
        val prefix = ByteArray(VaultFile.PrefixBytes).also { buffer.get(it) }
        val body = length - VaultFile.HeaderBytes
        if (body < VaultCrypto.TagBytes) throw VaultCorruptStreamException("file troncato")
        val stride = segmentSize + VaultCrypto.TagBytes.toLong()
        val segments = (body + stride - 1) / stride
        val lastStored = body - (segments - 1) * stride
        if (lastStored < VaultCrypto.TagBytes) throw VaultCorruptStreamException("ultimo pezzo troncato")
        if (segments > Int.MAX_VALUE) throw VaultCorruptStreamException("troppi pezzi: $segments")
        return Layout(header, segmentSize, salt, prefix, segments, lastStored.toInt(), body - segments * VaultCrypto.TagBytes)
      }
    }
  }

  internal companion object {
    /**
     * Apre [file] con la chiave della sezione [sectionKey] (non la tiene: tiene solo la chiave derivata del file) e
     * decifra l'ultimo pezzo. Non registra il canale nella sezione: lo fa [VaultFile.openChannel].
     *
     * @throws java.io.FileNotFoundException se il file non c'è.
     * @throws VaultCorruptStreamException se l'intestazione, la lunghezza o l'ultimo pezzo non tornano.
     */
    fun open(section: VaultSection, name: String, file: File, sectionKey: ByteArray): VaultFileChannel {
      val raf = RandomAccessFile(file, "r")
      try {
        val layout = Layout.read(raf)
        val key = VaultFile.fileKey(sectionKey, layout.salt, name.toByteArray(Charsets.UTF_8))
        val channel = VaultFileChannel(section, name, raf, layout, key)
        try {
          channel.lock.withLock { channel.load(layout.segments - 1) }
        } catch (t: Throwable) {
          channel.close()
          throw t
        }
        return channel
      } catch (t: Throwable) {
        try {
          raf.close()
        } catch (_: IOException) {
        }
        throw t
      }
    }
  }
}

/** Il flusso sopra un [VaultFileChannel]: si ferma con lui, e chiuderlo chiude il canale. */
private class VaultChannelInputStream(private val channel: VaultFileChannel) : InputStream() {
  private var mark = 0L

  override fun read(): Int {
    val one = ByteArray(1)
    while (true) {
      val n = read(one, 0, 1)
      if (n < 0) return -1
      if (n == 1) return one[0].toInt() and 0xFF
    }
  }

  override fun read(b: ByteArray, off: Int, len: Int): Int {
    if (off < 0 || len < 0 || off > b.size - len) throw IndexOutOfBoundsException()
    if (len == 0) return 0
    return channel.read(ByteBuffer.wrap(b, off, len))
  }

  /** Salta senza decifrare: sposta solo la posizione, fino alla fine al più. */
  override fun skip(n: Long): Long {
    if (n <= 0) return 0
    val from = channel.position()
    val size = channel.size()
    if (from >= size) return 0
    val to = if (n > size - from) size else from + n
    channel.position(to)
    return to - from
  }

  override fun available(): Int {
    val left = channel.size() - channel.position()
    return left.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
  }

  override fun markSupported(): Boolean = true

  override fun mark(readlimit: Int) {
    mark = channel.currentPosition
  }

  override fun reset() {
    channel.position(mark)
  }

  override fun close() = channel.close()
}
