package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex

// F9.13 · Le chat dei file, dalla parte di PampAI (§ 2.2, § 2.3, § 2.5, § 8 della bozza). L'engine tiene le regole (il
// cancello del file, la fila, i 30 giorni, i rimandi, la forma per il modello); PampAI da' il registro delle chat (il suo
// database), lo spazio delle copie, il taglio delle pagine (PdfBox), chi apre gli indirizzi e le capacita' del modello.

/**
 * La copia del file di una chat, come la tiene PampAI: [path] della copia (un nome a caso, mai quello del file), il nome
 * e il tipo per la persona, la forma, il MIME della copia, i byte, l'impronta SHA-256, le pagine tenute di un PDF, i
 * caratteri del testo, e la **scadenza** ([untilMillis]: 30 giorni dopo l'ultima domanda che l'ha data al modello).
 */
data class AiAssistChatFile(
  val path: String,
  val name: String,
  val type: String,
  val form: String,
  val mime: String,
  val bytes: Long,
  val sha256: String,
  val pages: AiAssistPageRange? = null,
  val chars: Int? = null,
  val untilMillis: Long,
) {
  /** Il nome e il percorso non vanno nei log (SEC-35). */
  override fun toString(): String = "AiAssistChatFile(form=$form, mime=$mime, bytes=$bytes, pages=$pages, chars=$chars)"
}

/**
 * Una chat dei file nel registro di PampAI (la tabella `assist_chats` di F12): il nome segreto, l'app che l'ha creata,
 * se e' **pronta** (il file salvato: solo allora si vede e si riprende), la copia del file (null prima del file, o dopo
 * la scadenza: [fileRemovedAtMillis] lo dice), le domande, l'ultima, e i gettoni veri del file (§ 11.3, per il
 * contatore di PampAI).
 */
data class AiAssistChatRecord(
  val chatId: String,
  val owner: String,
  val ready: Boolean,
  val createdAtMillis: Long,
  val file: AiAssistChatFile? = null,
  val fileRemovedAtMillis: Long? = null,
  val questions: Int = 0,
  val lastAtMillis: Long? = null,
  val last: AiAssistChatLast? = null,
  val fileTokens: Int? = null,
  /** Il nome e il tipo del file della chat, che restano anche dopo la scadenza (per controllare un rimando). */
  val fileName: String? = null,
  val fileType: String? = null,
  /**
   * F8.63 (K-05): una chat di **testo** (protocollo 5, `history = full`), nata senza file: le domande dopo non chiedono
   * un file, e un file non ci entra. E' pronta quando PampAI ha dato la prima domanda al modello.
   */
  val text: Boolean = false,
  /**
   * F8.123b (M-15): la chat ha avuto una domanda **non fidata** (un allegato o un testo di una mail ricevuta). Il segno
   * resta: ogni domanda dopo, nella stessa chat, e' non fidata anche se l'app non lo dice, anche dopo un riavvio. PampAI lo
   * salva nel suo registro (fa parte di `AiAssistExecutor.untrustedContract`).
   */
  val untrusted: Boolean = false,
  /**
   * R38 · P-35 § 1 (H3, V2-1, V2-4, V3-6): la chat e' stata **toccata** da testo non fidato del web (`cerca_web`,
   * `leggi_pagina`, `wikipedia`, `definizione`), dal testo del campo (`<field-…>`) o da una richiesta `untrusted`.
   * E' un bit monotono che puo' solo salire, salvato subito in qualunque turno e con qualunque esito (anche fermato o
   * continuato in PampAI): in una chat toccata nessuna modifica o spesa parte da sola.
   */
  val touched: Boolean = false,
) {
  /** La firma della R37, senza [touched]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    chatId: String,
    owner: String,
    ready: Boolean,
    createdAtMillis: Long,
    file: AiAssistChatFile? = null,
    fileRemovedAtMillis: Long? = null,
    questions: Int = 0,
    lastAtMillis: Long? = null,
    last: AiAssistChatLast? = null,
    fileTokens: Int? = null,
    fileName: String? = null,
    fileType: String? = null,
    text: Boolean = false,
    untrusted: Boolean = false,
  ) : this(chatId, owner, ready, createdAtMillis, file, fileRemovedAtMillis, questions, lastAtMillis, last, fileTokens, fileName, fileType, text, untrusted, false)

  /** La `copy` della R37, senza [touched] (che resta quello di questa chat): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    chatId: String = this.chatId,
    owner: String = this.owner,
    ready: Boolean = this.ready,
    createdAtMillis: Long = this.createdAtMillis,
    file: AiAssistChatFile? = this.file,
    fileRemovedAtMillis: Long? = this.fileRemovedAtMillis,
    questions: Int = this.questions,
    lastAtMillis: Long? = this.lastAtMillis,
    last: AiAssistChatLast? = this.last,
    fileTokens: Int? = this.fileTokens,
    fileName: String? = this.fileName,
    fileType: String? = this.fileType,
    text: Boolean = this.text,
    untrusted: Boolean = this.untrusted,
  ): AiAssistChatRecord = AiAssistChatRecord(chatId, owner, ready, createdAtMillis, file, fileRemovedAtMillis, questions, lastAtMillis, last, fileTokens, fileName, fileType, text, untrusted, touched)

  /** La copia c'era ed e' stata tolta (i 30 giorni dall'ultima domanda). */
  val fileExpired: Boolean get() = ready && file == null && fileRemovedAtMillis != null

  override fun toString(): String = "AiAssistChatRecord(ready=$ready, text=$text, untrusted=$untrusted, touched=$touched, file=$file, questions=$questions)"
}

/**
 * F8.63 (K-05) · Cio' che PampAI da' all'ospite per il **protocollo 5**: il registro delle chat di testo ([chats], puo'
 * essere lo stesso dei file). Senza, l'ospite non parla il 5 e un'app che lo chiede (la tastiera) non gli manda niente.
 *
 * Darlo e' una **promessa** di PampAI, che l'engine da solo non puo' controllare: il suo esecutore rispetta
 * `AiAssistCall.history`.
 * - `none`: niente di durevole. Niente conversazione nel database, niente ricordi (`engine-ai-memory`), niente registri
 *   col testo; i consumi solo come numeri. Il contesto svanisce a domanda finita, anche in errore.
 * - `full`: la domanda (`AiAssistCall.task.text`) e la risposta nella chat `AiAssistCall.chat.chatId`, da riprendere in
 *   PampAI. **Mai il testo del campo**, che sta solo in `AiAssistCall.prompt`.
 * - In tutti e due i casi, al modello va `AiAssistCall.prompt` cosi' com'e' (per una chat, dopo i turni di prima).
 */
class AiAssistTextChats(val chats: AiAssistChatStore)

/**
 * Il registro delle chat dei file, in PampAI. [put] **sostituisce** la voce intera in una volta (una transazione): cosi'
 * la copia e i suoi dati diventano pronti insieme (§ 8.1). L'engine non lo legge da altri fili oltre all'ospite.
 */
interface AiAssistChatStore {
  fun get(chatId: String): AiAssistChatRecord?
  fun put(record: AiAssistChatRecord)
  fun remove(chatId: String)
  fun all(): List<AiAssistChatRecord>
}

/** Il registro in memoria: per le prove e per la PampAI di prova della galleria. */
class InMemoryAiAssistChatStore : AiAssistChatStore {
  private val map = ConcurrentHashMap<String, AiAssistChatRecord>()
  override fun get(chatId: String): AiAssistChatRecord? = map[chatId]
  override fun put(record: AiAssistChatRecord) { map[record.chatId] = record }
  override fun remove(chatId: String) { map.remove(chatId) }
  override fun all(): List<AiAssistChatRecord> = map.values.toList()
}

/**
 * Lo spazio delle copie, in PampAI (`filesDir/attachments/`): un temporaneo per ogni file in arrivo, la copia tenuta
 * (un nome a caso), la pulizia dei temporanei all'avvio.
 */
interface AiAssistFileStorage {
  fun newTemp(): File
  /** Sposta [temp] fra le copie tenute e ne da' il percorso. */
  fun keep(temp: File): File
  /** Toglie la copia; se esiste ancora, deve lanciare, così l'ospite conserva il percorso e riprova. */
  fun delete(path: String)
  /** Toglie tutti i temporanei rimasti (all'avvio di PampAI). */
  fun cleanTemps()
}

/** Lo spazio in una cartella: `tmp/` per i temporanei, `kept/` per le copie, nomi a caso. */
class DirectoryAiAssistFileStorage(private val root: File) : AiAssistFileStorage {
  private val random = SecureRandom()
  private val temps = File(root, "tmp")
  private val kept = File(root, "kept")

  private fun name(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(12).also { random.nextBytes(it) })

  override fun newTemp(): File {
    temps.mkdirs()
    return File(temps, name() + ".part")
  }

  override fun keep(temp: File): File {
    kept.mkdirs()
    val target = File(kept, name() + ".bin")
    if (!temp.renameTo(target)) {
      temp.copyTo(target, overwrite = true)
      temp.delete()
    }
    return target
  }

  override fun delete(path: String) {
    val f = File(path)
    // Solo dentro lo spazio delle copie. Un file già assente conta come cancellato.
    if (!f.canonicalPath.startsWith(root.canonicalPath + File.separator)) throw IOException("Copia fuori dalla cartella")
    Files.deleteIfExists(f.toPath())
  }

  override fun cleanTemps() {
    temps.listFiles()?.forEach { it.delete() }
  }
}

/**
 * Il taglio delle pagine di un PDF, in PampAI (PdfBox, con tetti di pagine, memoria e tempo). Un PDF che lo fa cadere
 * da' `file_unreadable` e non chiude PampAI: l'engine prende ogni eccezione.
 */
interface AiAssistPdfPages {
  /** Quante pagine ha [file]; lancia se il PDF e' rovinato. */
  fun count(file: File): Int

  /** Scrive in [out] solo le pagine [from]–[to] (da 1) di [file]. Il resto non resta in PampAI. */
  fun keep(file: File, from: Int, to: Int, out: File)
}

/** Un file in arrivo da un indirizzo dell'app: il flusso, e alla fine il controllo dell'errore del tubo. */
interface AiAssistIncoming {
  val stream: InputStream

  /** Dopo la fine del flusso: lancia se l'app ha chiuso con un errore (`ParcelFileDescriptor.checkError`). */
  fun checkError()
  fun close()
}

/**
 * Chi apre gli indirizzi dei file, in PampAI: [providerOwner] dice di chi e' il provider di un'autorita'
 * (`resolveContentProvider`), [open] apre l'indirizzo in sola lettura.
 */
interface AiAssistFileReader {
  fun providerOwner(authority: String): String?
  fun open(uri: String): AiAssistIncoming
}

/**
 * Le capacita' dei file del modello che PampAI usera' per la prossima domanda di [caller] nella chat [chatId] (null:
 * una chat nuova). PampAI le calcola dal modello di «Domande difficili, foto e documenti» (F9.12) o da quello scelto per
 * la chat. Null: i file ora non si possono leggere (nessun modello pronto).
 */
fun interface AiAssistFileModels {
  fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities?
}

/**
 * Cio' che PampAI da' all'ospite per i file (F9.13). Senza, l'ospite parla solo la 3 e a un'app nuova risponde 3:
 * il ponte non le manda niente.
 *
 * @param openActivity PampAI ha l'Activity di passaggio (`OPEN_ASSIST_CHAT`): `files.open` nelle capacita'.
 */
class AiAssistFileHost(
  val chats: AiAssistChatStore,
  val storage: AiAssistFileStorage,
  val pdfPages: AiAssistPdfPages,
  val reader: AiAssistFileReader,
  val models: AiAssistFileModels,
  val openActivity: Boolean = true,
)

/**
 * La chat dei file di una domanda, come la riceve l'esecutore di PampAI ([AiAssistCall.chat]). PampAI ci trova la storia
 * nel suo database (dal [chatId]), e da' al modello **a ogni domanda** il file della chat ([file], nella forma della chat
 * e con le sue pagine), introdotto come dato ([intro]). [textChars] sono i caratteri del testo che Aria legge con questo
 * modello. [origin] dice da dove viene la domanda: dall'app ([OriginApp]) niente strumenti, niente ricordi.
 *
 * F8.63 (K-05): in una chat di **testo** (protocollo 5) [file], [textChars] e [intro] sono null: c'e' solo la storia
 * della chat e il turno di `AiAssistCall.prompt`.
 */
class AiAssistChatTurn(
  val chatId: String,
  val newChat: Boolean,
  val file: AiAssistChatFile?,
  val textChars: Int?,
  val intro: String?,
  val origin: String = OriginApp,
  /** R38 · P-35 (V3-6): la chat aveva gia' il bit `touched` all'avvio di questo turno. */
  val touched: Boolean = false,
) {
  /** La firma della R37, senza [touched]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    chatId: String,
    newChat: Boolean,
    file: AiAssistChatFile?,
    textChars: Int?,
    intro: String?,
    origin: String = OriginApp,
  ) : this(chatId, newChat, file, textChars, intro, origin, false)

  override fun toString(): String = "AiAssistChatTurn(newChat=$newChat, file=$file, origin=$origin, touched=$touched)"

  companion object {
    const val OriginApp = "app"
    const val OriginPampai = "pampai"
  }
}

/**
 * La fila delle domande di una chat (§ 8.2): le domande della stessa chat, dall'app o scritte in PampAI, vanno **una
 * dopo l'altra**. PampAI usa la stessa fila per le sue ([AiAssistHost.chatQueue]).
 */
class AiAssistChatQueue {
  private val locks = ConcurrentHashMap<String, Mutex>()

  /** Esegue [block] quando tocca a lui; [onQueued] si chiama subito se prima c'e' un'altra domanda. */
  suspend fun <T> withChat(chatId: String, onQueued: () -> Unit = {}, block: suspend () -> T): T {
    val mutex = locks.getOrPut(chatId) { Mutex() }
    if (!mutex.tryLock()) {
      onQueued()
      mutex.lock()
    }
    try {
      return block()
    } finally {
      mutex.unlock()
    }
  }

  /** La pulizia può aspettare il prossimo passaggio se la chat è occupata. */
  internal fun <T> tryWithChat(chatId: String, block: () -> T): T? {
    val mutex = locks.getOrPut(chatId) { Mutex() }
    if (!mutex.tryLock()) return null
    try {
      return block()
    } finally {
      mutex.unlock()
    }
  }

  /** C'e' una domanda in corso in [chatId]? */
  fun busy(chatId: String): Boolean = locks[chatId]?.isLocked == true
}

/**
 * Il controllo della forma della chat per il modello della domanda (§ 4.4): **prima** di chiamare il modello. Null se il
 * modello legge la chat cosi' com'e'; altrimenti l'errore con cui PampAI propone cosa fare (`file_needs_text`,
 * `file_no_reader`, `file_pages`). Una chat col testo va sempre.
 */
object AiAssistFileChecks {
  fun formFor(file: AiAssistChatFile, caps: AiAssistFileCapabilities?): AiAssistError? {
    if (file.form == AiAssistFileForm.Text) {
      val pages = file.pages
      if (pages != null && caps != null && pages.count > caps.text.pages) return AiAssistError(AiAssistError.FilePages, pages = caps.text.pages)
      return null
    }
    caps ?: return AiAssistError(AiAssistError.FileNeedsText)
    val type = caps.original.type(file.mime)
    if (type == null) {
      return if (AiAssistFileTypes.isPhoto(file.mime)) AiAssistError(AiAssistError.FileNoReader) else AiAssistError(AiAssistError.FileNeedsText)
    }
    if (file.bytes > caps.original.maxBytes) {
      return if (AiAssistFileTypes.hasTextForm(file.type)) AiAssistError(AiAssistError.FileNeedsText) else AiAssistError(AiAssistError.FileTooLarge, maxBytes = caps.original.maxBytes)
    }
    val pages = file.pages
    if (type.pages != null && pages != null && pages.count > type.pages) return AiAssistError(AiAssistError.FilePages, pages = type.pages)
    return null
  }
}

/** Il risultato del cancello: la copia nel temporaneo, coi suoi dati, o l'errore. */
internal sealed interface AiAssistGateResult {
  class Ok(val temp: File, val bytes: Long, val sha256: String, val pages: AiAssistPageRange?, val chars: Int?) : AiAssistGateResult
  class Refused(val error: AiAssistError) : AiAssistGateResult
}

/**
 * Il cancello del file (§ 2.5): legge l'indirizzo applicando i tetti **durante** la lettura, conta i byte (anche quelli
 * in piu' del peso dichiarato), aspetta la fine del flusso e controlla l'errore del tubo, riconosce il tipo dai primi
 * byte, calcola l'impronta e scrive la copia **una volta sola**, nel temporaneo che PampAI gli da'. Kotlin puro.
 */
internal object AiAssistFileGate {

  class Wanted(val form: String, val mime: String, val type: String, val declared: Long?, val maxBytes: Long, val pages: AiAssistPageRange?, val pageLimit: Int?)

  /** [isClosed] dice se la domanda e' stata chiusa (Ferma, il tempo): la lettura si ferma al pezzo dopo. */
  fun receive(incoming: AiAssistIncoming, temp: File, wanted: Wanted, pdf: AiAssistPdfPages, isClosed: () -> Boolean): AiAssistGateResult {
    val digest = MessageDigest.getInstance("SHA-256")
    var count = 0L
    val head = ByteArray(1024)
    var headLength = 0
    // Ogni rifiuto esce dal giro prima di togliere il temporaneo: un file ancora aperto non si toglie (Windows).
    var failure: AiAssistError? = null
    try {
      temp.outputStream().use { out ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          if (isClosed()) { failure = AiAssistError(AiAssistError.Cancelled); break }
          val read = try { incoming.stream.read(buffer) } catch (e: IOException) { failure = AiAssistError(AiAssistError.FileUnreadable); break }
          if (read < 0) break
          if (read == 0) continue
          count += read
          // Il tetto durante la lettura: a maxBytes + 1 ci si ferma, senza una seconda copia (§ 5.3).
          if (count > wanted.maxBytes) { failure = AiAssistError(AiAssistError.FileTooLarge, maxBytes = wanted.maxBytes); break }
          // Piu' byte del peso dichiarato: il file e' cambiato.
          if (wanted.declared != null && count > wanted.declared) { failure = AiAssistError(AiAssistError.FileChanged); break }
          if (headLength < head.size) {
            val n = minOf(read, head.size - headLength)
            System.arraycopy(buffer, 0, head, headLength, n)
            headLength += n
          }
          out.write(buffer, 0, read)
          digest.update(buffer, 0, read)
        }
      }
      // La fine del flusso non basta: l'app puo' aver chiuso con un errore.
      if (failure == null) {
        try {
          incoming.checkError()
        } catch (e: IOException) {
          failure = AiAssistError(if (e.message?.contains(AiAssistError.FileChanged) == true) AiAssistError.FileChanged else AiAssistError.FileUnreadable)
        }
      }
    } catch (e: IOException) {
      failure = failure ?: AiAssistError(AiAssistError.FileUnreadable)
    } finally {
      runCatching { incoming.close() }
    }
    failure?.let { return refuse(temp, it) }
    if (wanted.declared != null && count != wanted.declared) return refuse(temp, AiAssistError.FileChanged)

    var pages = wanted.pages
    var chars: Int? = null
    var cutSha: String? = null
    if (wanted.form == AiAssistFileForm.Text) {
      val text = decodeUtf8(temp) ?: return refuse(temp, AiAssistError.FileUnsupported)
      if (text.isBlank()) return refuse(temp, AiAssistError.FileNoText)
      chars = text.length
    } else {
      val sniffed = AiAssistFileTypes.sniff(head, headLength)
      if (!AiAssistFileTypes.matches(wanted.mime, sniffed)) return refuse(temp, AiAssistError.FileUnsupported)
      if (AiAssistFileTypes.isPdf(wanted.mime)) {
        // PampAI tiene solo le pagine scelte, prima di salvare (§ 6). Un PDF che fa cadere PdfBox: file_unreadable.
        val outcome = try {
          pdfCut(temp, wanted, pdf)
        } catch (e: Exception) {
          null
        } catch (e: OutOfMemoryError) {
          null
        } catch (e: StackOverflowError) {
          null
        } ?: return refuse(temp, AiAssistError.FileUnreadable)
        when (outcome) {
          is PdfOutcome.Refused -> return refuse(temp, outcome.error)
          is PdfOutcome.Kept -> {
            pages = outcome.pages
            if (outcome.file != temp) {
              cutSha = try {
                replacePdf(outcome.file, temp)
                sha256(temp)
              } catch (e: IOException) {
                return refuse(temp, AiAssistError.FileUnreadable)
              } catch (e: SecurityException) {
                return refuse(temp, AiAssistError.FileUnreadable)
              }
            }
          }
        }
      }
    }
    val bytes = temp.length()
    val sha = cutSha ?: digest.digest().joinToString("") { "%02x".format(it) }
    return AiAssistGateResult.Ok(temp, bytes, sha, pages, chars)
  }

  private fun replacePdf(source: File, target: File) {
    val from = source.toPath()
    val to = target.toPath()
    try {
      Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      return
    } catch (e: AtomicMoveNotSupportedException) {
      // Some providers only support a regular move.
    } catch (e: FileAlreadyExistsException) {
      // ATOMIC_MOVE may ignore REPLACE_EXISTING on some providers.
    }
    Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
  }

  private sealed interface PdfOutcome {
    class Kept(val file: File, val pages: AiAssistPageRange) : PdfOutcome
    class Refused(val error: AiAssistError) : PdfOutcome
  }

  private fun pdfCut(temp: File, wanted: Wanted, pdf: AiAssistPdfPages): PdfOutcome {
    val of = pdf.count(temp)
    if (of < 1) return PdfOutcome.Refused(AiAssistError(AiAssistError.FileUnreadable))
    val limit = wanted.pageLimit
    val asked = wanted.pages?.let { AiAssistPageRange(it.from, it.to, of) } ?: AiAssistPageRange(1, of, of)
    if (!asked.valid) return PdfOutcome.Refused(AiAssistError(AiAssistError.FilePages, pages = limit ?: of))
    if (limit != null && asked.count > limit) return PdfOutcome.Refused(AiAssistError(AiAssistError.FilePages, pages = limit))
    if (asked.whole) return PdfOutcome.Kept(temp, asked)
    val out = File(temp.path + ".cut")
    pdf.keep(temp, asked.from, asked.to, out)
    if (!out.isFile || out.length() == 0L) return PdfOutcome.Refused(AiAssistError(AiAssistError.FileUnreadable))
    return PdfOutcome.Kept(out, asked)
  }

  private fun refuse(temp: File, code: String): AiAssistGateResult = refuse(temp, AiAssistError(code))

  private fun refuse(temp: File, error: AiAssistError): AiAssistGateResult {
    runCatching { temp.delete() }
    runCatching { File(temp.path + ".cut").delete() }
    return AiAssistGateResult.Refused(error)
  }

  /** Il testo in UTF-8, rigoroso (un byte sbagliato: null); niente caratteri nulli. */
  private fun decodeUtf8(file: File): String? = runCatching {
    val decoder = Charsets.UTF_8.newDecoder()
      .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
      .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
    val text = decoder.decode(java.nio.ByteBuffer.wrap(file.readBytes())).toString()
    text.takeIf { '\u0000' !in it }
  }.getOrNull()

  fun sha256(file: File): String {
    val d = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(64 * 1024)
      while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        d.update(buffer, 0, n)
      }
    }
    return d.digest().joinToString("") { "%02x".format(it) }
  }
}

/** I nomi segreti delle chat: 128 bit a caso, in base64url (§ 2.3). */
internal object AiAssistChatIds {
  private val random = SecureRandom()

  fun next(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { random.nextBytes(it) })

  private val Shape = Regex("[A-Za-z0-9_-]{16,64}")

  fun valid(id: String?): Boolean = id != null && Shape.matches(id)
}
