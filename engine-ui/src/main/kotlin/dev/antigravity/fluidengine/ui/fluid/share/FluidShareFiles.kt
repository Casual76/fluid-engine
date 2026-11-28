package dev.antigravity.fluidengine.ui.fluid.share

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Il FileProvider dell'engine per cio' che l'app manda fuori (4.0, F8.10): le immagini da condividere, i PDF, le copie
 * preparate. Una sottoclasse propria, con l'autorita' `<applicationId>.fluid.share`, cosi' non litiga con il
 * `FileProvider` che l'app dichiara gia' (due provider con lo stesso nome di classe non si fondono nel manifest).
 * Non esportato: chi riceve legge solo l'Uri che gli si passa, con `FLAG_GRANT_READ_URI_PERMISSION`.
 */
class FluidShareFileProvider : FileProvider()

/**
 * La cartella delle uscite dell'engine: `cacheDir/fluid-share/<una cartella per uscita>/<nome>`. Una cartella per file
 * tiene il nome leggibile («Voto di matematica.png») senza che due uscite con lo stesso nome si sovrascrivano. Sta nella
 * cache: Android la puo' svuotare, e [clean] toglie le uscite vecchie (di serie un giorno).
 */
object FluidShareFiles {
  /** La cartella sotto `cacheDir`, la stessa di `res/xml/fluid_share_paths.xml`. */
  const val Folder: String = "fluid-share"

  /** L'autorita' del FileProvider dell'engine per questa app. */
  fun authority(context: Context): String = "${context.packageName}.fluid.share"

  /** La radice delle uscite. */
  fun root(context: Context): File = File(context.cacheDir, Folder)

  /** Un file nuovo e vuoto per un'uscita chiamata [name] (il nome si ripulisce dai caratteri che un file non ammette). */
  fun newFile(context: Context, name: String): File {
    val dir = File(root(context), UUID.randomUUID().toString().take(12))
    dir.mkdirs()
    return File(dir, fluidSafeFileName(name))
  }

  /**
   * L'Uri `content://` di un file sotto [root] (o un'altra cartella dichiarata nel provider dell'engine). Per un file
   * fuori lancia `IllegalArgumentException`: per un file qualsiasi dell'app c'e' [FluidShareItem.file], che lo copia qui
   * al momento della condivisione.
   */
  fun uriFor(context: Context, file: File): Uri =
    fluidShareUrisForTesting?.invoke(file) ?: FileProvider.getUriForFile(context, authority(context), file)

  /**
   * Vero se [file] sta sotto [root], dove il FileProvider dell'engine lo espone senza copia. Il confronto e' sui percorsi
   * canonici, cartella per cartella: `fluid-share2/` non e' dentro `fluid-share/`, e `..` non fa uscire.
   */
  fun isShareable(context: Context, file: File): Boolean = fluidIsUnder(root(context), file)

  /**
   * Il tetto di serie di una copia per la condivisione: 512 MB. Un file dell'app fuori da [root] si copia qui prima di
   * partire, e oltre il tetto il foglio dice perche' non parte invece di riempire la cache. A occhio (24 novembre 2026):
   * un video di qualche minuto in 4K ci sta, un archivio intero no.
   */
  const val DefaultCopyLimitBytes: Long = 512L * 1024 * 1024

  /**
   * Prepara [item] per la consegna: i suoi [FluidShareItem.localFiles] fuori da [root] si copiano qui (una cartella per
   * file, il nome resta), quelli gia' dentro si espongono cosi' come sono, e tutti diventano Uri `content://` del
   * provider dell'engine. Lavora su `Dispatchers.IO` e si puo' annullare (la copia a meta' si cancella).
   *
   * **Non lancia mai**: un file che non c'e', che non si legge, oltre [limitBytes] o senza spazio libero torna come
   * [FluidShareStaged.Failed], con il motivo per un messaggio umano. Il foglio lo fa da se'; chi manda con
   * [FluidShareIntents] senza il foglio chiama questo prima.
   */
  suspend fun stage(context: Context, item: FluidShareItem, limitBytes: Long = DefaultCopyLimitBytes): FluidShareStaged =
    fluidStage(context, item, limitBytes, keep = null).staged

  /**
   * [stage] che ricorda le copie fatte (R4): con [keep] (le copie dello stesso oggetto, gia' fatte prima di una
   * rotazione) e i file ancora al loro posto e col loro peso, non copia niente di nuovo. Il foglio la usa per non
   * ricopiare un video a ogni rotazione e non lasciare la copia di prima orfana nella cache.
   */
  internal suspend fun fluidStage(context: Context, item: FluidShareItem, limitBytes: Long, keep: FluidShareStagedFiles?): FluidStageOutcome =
    withContext(Dispatchers.IO) {
      if (!item.needsCopy) return@withContext FluidStageOutcome(FluidShareStaged.Ready(item), null)
      // R2 · Un `file://` messo fra gli Uri si copia come un file dell'app: fuori dall'app parte solo `content://`.
      val fileUris = item.uris.filter(::fluidIsFileUri)
      val locals = item.localFiles + fileUris.map(::fluidFileOf)
      val root = root(context)
      root.mkdirs()
      val key = "${fluidShareOrigin(item)}|$limitBytes"
      val reuse = keep?.takeIf { it.key == key }
      val kept = reuse?.filesUnder(root, locals.size)
      val files: List<File>
      val total: Long
      if (reuse != null && kept != null) {
        files = kept
        total = reuse.totalBytes
      } else {
        when (val result = fluidStageFiles(root, locals, limitBytes, root.usableSpace) { newFile(context, it) }) {
          is FluidStageResult.Problem -> return@withContext FluidStageOutcome(
            FluidShareStaged.Failed(result.problem, result.file.name, result.sizeBytes, limitBytes), null,
          )
          is FluidStageResult.Done -> {
            files = result.files
            total = result.totalBytes
          }
        }
      }
      val uris = try {
        files.map { uriFor(context, it) }
      } catch (_: IllegalArgumentException) {
        return@withContext FluidStageOutcome(FluidShareStaged.Failed(FluidShareFileProblem.Unreadable, locals.first().name, null, limitBytes), null)
      }
      // Il peso detto dall'app vale per i file che non si sono copiati; quello delle copie e' quello vero (R2: un file
      // che cresceva mentre si copiava mostrava il peso di prima).
      val size = if (item.uris.size == fileUris.size) total else item.sizeBytes ?: total
      FluidStageOutcome(
        FluidShareStaged.Ready(item.copy(uris = (item.uris - fileUris.toSet()) + uris, localFiles = emptyList(), sizeBytes = size)),
        FluidShareStagedFiles(key, files.map { it.path }, files.map { it.length() }, total),
      )
    }

  /**
   * Solo per le prove: sul JVM di Windows il `FileProvider` non trova le sue radici (cerca «/» e i percorsi hanno «\»),
   * quindi le prove del foglio danno qui un Uri finto per ogni file. `null` torna al provider vero. Mai in un'app.
   */
  fun overrideUrisForTesting(uriFor: ((File) -> Uri)?) {
    fluidShareUrisForTesting = uriFor
  }

  /** Toglie le uscite piu' vecchie di [olderThanMillis]. Da chiamare fuori dal thread principale. */
  fun clean(context: Context, olderThanMillis: Long = 24L * 60 * 60 * 1000, now: Long = System.currentTimeMillis()) {
    root(context).listFiles()?.forEach { dir ->
      if (now - dir.lastModified() > olderThanMillis) dir.deleteRecursively()
    }
  }
}

/** Perche' un file dell'app non si puo' condividere (4.0, F8.10): il foglio lo dice con parole sue ([FluidShareLabels]). */
enum class FluidShareFileProblem {
  /** Il file non c'e' piu' (spostato, cancellato). */
  Missing,

  /** C'e' ma non si legge (una cartella, un permesso, un errore di lettura a meta' copia). */
  Unreadable,

  /** Oltre il tetto della copia ([FluidShareFiles.DefaultCopyLimitBytes], o quello di [FluidShareOptions]). */
  TooLarge,

  /** Non c'e' spazio libero per la copia. */
  NoSpace,
}

/** L'esito di [FluidShareFiles.stage]. */
sealed class FluidShareStaged {
  /** Pronto: [item] ha solo Uri `content://` e nessun file locale. */
  class Ready(val item: FluidShareItem) : FluidShareStaged()

  /** Non parte, per [problem]. [sizeBytes] e' il peso da copiare quando conta (oltre il tetto, senza spazio). */
  class Failed(
    val problem: FluidShareFileProblem,
    val fileName: String,
    val sizeBytes: Long?,
    val limitBytes: Long,
  ) : FluidShareStaged()
}

@Volatile
private var fluidShareUrisForTesting: ((File) -> Uri)? = null

/** L'esito di [FluidShareFiles.fluidStage]: la consegna, e le copie da ricordare (null se non c'e' niente da ricordare). */
internal class FluidStageOutcome(val staged: FluidShareStaged, val files: FluidShareStagedFiles?)

/**
 * R4 · Le copie pronte di un oggetto, da ricordare nello stato salvato del foglio: per quale oggetto e tetto ([key]), i
 * file sotto la cartella dell'engine nell'ordine dell'oggetto, il peso di ognuno e il peso in tutto.
 */
internal class FluidShareStagedFiles(val key: String, val paths: List<String>, val sizes: List<Long>, val totalBytes: Long) {
  /** I file, se sono ancora tutti sotto [root], quanti ne servono ([count]) e col loro peso; altrimenti null. */
  fun filesUnder(root: File, count: Int): List<File>? {
    if (paths.size != count || sizes.size != count) return null
    val files = paths.map(::File)
    val intact = files.indices.all { i -> files[i].isFile && files[i].length() == sizes[i] && fluidIsUnder(root, files[i]) }
    return files.takeIf { intact }
  }

  /** Nel `Bundle`: solo stringhe e numeri. */
  fun save(): ArrayList<Any?> = arrayListOf(key, ArrayList(paths), ArrayList(sizes), totalBytes)

  companion object {
    /** Il contrario di [save]; null per niente di salvato o per una forma che non e' questa. */
    fun restore(saved: Any?): FluidShareStagedFiles? = runCatching {
      val list = saved as? List<*> ?: return null
      FluidShareStagedFiles(
        list[0] as String,
        (list[1] as List<*>).map { it as String },
        (list[2] as List<*>).map { (it as Number).toLong() },
        (list[3] as Number).toLong(),
      )
    }.getOrNull()
  }
}

/**
 * F8.29b · Il file dietro un Uri del FileProvider dell'engine (`content://<app>.fluid.share/fluid_share/…`, la cartella
 * di `res/xml/fluid_share_paths.xml`), o null per un Uri di altri. Il file puo' non esserci: lo guarda chi chiama. Un Uri
 * dell'engine fuori da quella cartella, o con `.` e `..` nel percorso, da' la radice stessa, che non e' un file: il
 * FileProvider non lo aprirebbe. Niente percorsi canonici: sul PC costano un millisecondo a file, e il nome che il
 * FileProvider da' non ha mai `..`.
 */
internal fun fluidShareOwnFile(context: Context, uri: Uri): File? {
  if (!"content".equals(uri.scheme, ignoreCase = true) || uri.authority != FluidShareFiles.authority(context)) return null
  val root = FluidShareFiles.root(context)
  val segments = uri.pathSegments
  if (segments.size < 2 || segments[0] != FluidShareProviderPath) return root
  val rest = segments.drop(1)
  if (rest.any { it == ".." || it == "." || it.isEmpty() }) return root
  return File(root, rest.joinToString(File.separator))
}

/** Il nome della cartella nel FileProvider dell'engine (`name` in `res/xml/fluid_share_paths.xml`). */
internal const val FluidShareProviderPath: String = "fluid_share"

/**
 * F8.29b · Vero se a [item] manca un file da mandare: un Uri dell'engine il cui file non c'e' piu', o un file dell'app
 * sparito senza una copia intatta in [staged] (quella partirebbe al suo posto). Gli Uri di altri non si guardano: li
 * legge chi riceve, come all'apertura. Legge il disco (un `stat` per file): una volta, dopo una ricreazione.
 */
internal fun fluidShareLost(context: Context, item: FluidShareItem, staged: FluidShareStagedFiles?): Boolean {
  val gone = item.uris.any { uri -> fluidShareOwnFile(context, uri)?.isFile == false }
  if (gone) return true
  val locals = item.localFiles + item.uris.filter(::fluidIsFileUri).map(::fluidFileOf)
  if (locals.all { it.isFile }) return false
  return staged?.filesUnder(FluidShareFiles.root(context), locals.size) == null
}

/** L'esito della copia dei file, senza Android: la prova al JVM la legge cosi' com'e'. */
internal sealed class FluidStageResult {
  class Done(val files: List<File>, val totalBytes: Long) : FluidStageResult()
  class Problem(val problem: FluidShareFileProblem, val file: File, val sizeBytes: Long?) : FluidStageResult()
}

/** Il margine che una copia lascia libero sul disco, oltre al suo peso: 16 MB. A occhio, perche' il telefono non resti a zero. */
internal const val FluidStageSpareBytes: Long = 16L * 1024 * 1024

/**
 * Vero se [file] sta dentro [root] (non [root] stesso): percorsi canonici, confrontati cartella per cartella risalendo i
 * genitori, cosi' vale con «/» e con «\» e un nome che comincia come la radice (`fluid-share2`) non passa.
 */
internal fun fluidIsUnder(root: File, file: File): Boolean {
  val base = runCatching { root.canonicalFile }.getOrElse { root.absoluteFile }
  var parent = runCatching { file.canonicalFile }.getOrElse { file.absoluteFile }.parentFile
  while (parent != null) {
    if (parent == base) return true
    parent = parent.parentFile
  }
  return false
}

/**
 * Copia sotto [root] i [files] che stanno fuori ([newFile] da' il posto della copia per un nome), dopo aver controllato
 * che ci siano tutti, che si leggano, che il peso da copiare stia sotto [limitBytes] e che [freeBytes] basti (con
 * [FluidStageSpareBytes] di margine). Torna i file nello stesso ordine (l'originale se gia' dentro, la copia se fuori).
 * Un errore a meta' cancella le copie fatte; l'annullamento anche.
 */
internal suspend fun fluidStageFiles(
  root: File,
  files: List<File>,
  limitBytes: Long,
  freeBytes: Long,
  newFile: (String) -> File,
): FluidStageResult {
  for (file in files) {
    if (!file.exists()) return FluidStageResult.Problem(FluidShareFileProblem.Missing, file, null)
    if (!file.isFile || !file.canRead()) return FluidStageResult.Problem(FluidShareFileProblem.Unreadable, file, null)
  }
  val outside = files.filter { !fluidIsUnder(root, it) }
  val toCopy = outside.sumOf { it.length() }
  val inside = files.filter { it !in outside }.sumOf { it.length() }
  if (toCopy > limitBytes) return FluidStageResult.Problem(FluidShareFileProblem.TooLarge, outside.maxBy { it.length() }, toCopy)
  if (outside.isNotEmpty() && toCopy + FluidStageSpareBytes > freeBytes) {
    return FluidStageResult.Problem(FluidShareFileProblem.NoSpace, outside.first(), toCopy)
  }
  val made = mutableListOf<File>()
  // R2 · I byte si contano copiando: un file che cresce mentre si copia (un video ancora in registrazione) si ferma al
  // tetto e allo spazio libero invece di superarli, e il peso che torna e' quello vero.
  var copied = 0L
  var current: File? = null
  try {
    val staged = files.map { file ->
      if (file !in outside) return@map file
      current = file
      val target = newFile(file.name)
      made += target
      file.inputStream().use { input ->
        target.outputStream().use { output ->
          val buffer = ByteArray(64 * 1024)
          while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            copied += read
            if (copied > limitBytes) throw FluidStageStop(FluidShareFileProblem.TooLarge)
            if (copied + FluidStageSpareBytes > freeBytes) throw FluidStageStop(FluidShareFileProblem.NoSpace)
            output.write(buffer, 0, read)
          }
        }
      }
      target
    }
    return FluidStageResult.Done(staged, inside + copied)
  } catch (stop: FluidStageStop) {
    made.forEach { it.delete() }
    return FluidStageResult.Problem(stop.problem, current ?: files.first(), copied)
  } catch (e: IOException) {
    made.forEach { it.delete() }
    // Il disco pieno a meta' copia e' «non c'e' spazio», non «non si legge».
    val problem = if (fluidIsNoSpace(e)) FluidShareFileProblem.NoSpace else FluidShareFileProblem.Unreadable
    return FluidStageResult.Problem(problem, current ?: files.first(), if (problem == FluidShareFileProblem.NoSpace) copied else null)
  } catch (e: CancellationException) {
    made.forEach { it.delete() }
    throw e
  }
}

/**
 * Il file di un Uri `file://`. Android fa assoluto il percorso di ogni Uri con schema: un percorso di Windows (le prove
 * sul JVM) arriva come «/C:\…», e la barra in testa si toglie. Su Android il percorso e' quello che e'.
 */
internal fun fluidFileOf(uri: Uri): File {
  val path = uri.path.orEmpty()
  val windows = path.length > 2 && path[0] == '/' && path[1].isLetter() && path[2] == ':'
  return File(if (windows) path.substring(1) else path)
}

/** La copia si ferma per [problem] a meta' strada. */
private class FluidStageStop(val problem: FluidShareFileProblem) : IOException(problem.name)

/** Vero se [error] (o una sua causa) e' il disco pieno: `ENOSPC`, «No space left on device». */
internal fun fluidIsNoSpace(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(8).any { t ->
  val message = t.message.orEmpty()
  "ENOSPC" in message || message.contains("No space left", ignoreCase = true)
}

/** Un nome di file valido su Android e su un PC: niente separatori ne' caratteri riservati, al massimo 120 caratteri. */
internal fun fluidSafeFileName(name: String): String {
  val cleaned = name.trim().map { c -> if (c in "\\/:*?\"<>|" || c.code < 32) '_' else c }.joinToString("")
    .trim('.', ' ')
  val bounded = if (cleaned.length <= 120) cleaned else {
    val dot = cleaned.lastIndexOf('.')
    if (dot > 0 && cleaned.length - dot <= 10) cleaned.take(120 - (cleaned.length - dot)) + cleaned.substring(dot) else cleaned.take(120)
  }
  return bounded.ifEmpty { "file" }
}
