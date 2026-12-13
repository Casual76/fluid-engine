package dev.antigravity.fluidengine.viewer

import androidx.compose.runtime.collectAsState
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidStyledTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidTextSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/**
 * Un file da mostrare: dove sta e cosa ne sa l'app. [sizeBytes] `null` è ignoto, zero è vuoto.
 *
 * F8.89 (E-60) · [revision] è la revisione del file per l'app (un'impronta, l'ETag del server, un numero che cresce a ogni
 * modifica): entra nella chiave delle miniature, anche nella cache su disco dell'app ([FluidThumbnailKey]). Null: valgono
 * la dimensione e la data di modifica, come prima.
 */
@Immutable
data class FluidViewerFile(
  val uri: Uri,
  val name: String,
  val mimeType: String? = null,
  val sizeBytes: Long? = null,
  val modifiedAtMillis: Long? = null,
  val revision: String? = null,
) {
  /** Le informazioni per lo sconosciuto e per il pannello: nome, MIME, dimensione e il tipo di `FluidFileKind`. */
  val info: FluidFileInfo get() = FluidFileInfo(name, mimeType, sizeBytes, modifiedAtMillis = modifiedAtMillis)

  /** Il tipo per il visore, da MIME e nome (senza leggere il file). */
  val type: FluidViewerType get() = FluidViewerType.of(mimeType, name)
}

/**
 * I tetti con cui il modulo apre un file. I valori di serie sono quelli dei singoli decodificatori.
 *
 * R38 · Non è più una `data class`: dalla R38 ha quattro campi in più ([families], [familiesFromBytes], [extensions],
 * [innerFiles]) e tiene a mano, per chi è compilato contro la R37, il costruttore, `copy` e `component1`…`component9` di
 * prima (regola 3 del piano della R38, come `FluidSearchSpec`). `equals`, `hashCode` e `toString` restano quelli di una
 * `data class`, con i campi nuovi in coda.
 */
@Immutable
class FluidViewerOptions(
  val textLimitBytes: Int = FluidTextDocument.DefaultLimitBytes,
  val textMaxLineChars: Int = FluidTextDocument.DefaultMaxLineChars,
  val imageMaxPixels: Long = FluidDecodedImage.DefaultMaxPixels,
  /** Falso: GIF e WebP animate si mostrano ferme sul primo fotogramma. */
  val animateImages: Boolean = true,
  val pdfMaxCopyBytes: Long = FluidPdfPageSource.DefaultMaxCopyBytes,
  /**
   * F6C.8: il tetto della copia in cache di una sorgente che non si può spostare (una pipe, un flusso), quando una
   * famiglia o un preset chiede `FluidViewerSource.seekable`.
   */
  val sourceMaxCopyBytes: Long = FluidViewerSource.DefaultMaxCopyBytes,
  /**
   * F8.89 (E-61 di Pampa Archive) · Il file sta su una sorgente lenta (il NAS) e la sua famiglia lo legge da una copia
   * privata: il visore lo **scarica prima**, mostrando quanto pesa, l'avanzamento e «Annulla» ([FluidViewerCopy]), con
   * [sourceMaxCopyBytes] come tetto; poi la famiglia lo legge in locale. Vale per un `content://` (un file dell'app è già
   * qui). Di serie falso: il visore apre il file com'è, come prima. Ha senso per file per file, con
   * `rememberFluidViewerFiles(optionsFor = …)`: per un video, un audio o un PDF che si leggono a pezzi no.
   */
  val copyBeforeOpen: Boolean = false,
  /**
   * F8.89 (E-61) · Il file si guarda e basta: il menu del file del visore non ha «Rinomina», «Sposta» ed «Elimina»
   * (anche se l'app li dà in `FluidViewerFileCommands`). Condividi, Apri con…, Copia e Duplica restano. Di serie falso.
   */
  val readOnly: Boolean = false,
  /**
   * F8.102 (E-77 di Pampa Archive) · **I file accanto.** Un file può nominarne altri nella sua cartella: un OBJ il suo
   * materiale (`mtllib cubo.mtl`) e le texture, un glTF i suoi `.bin` e le sue immagini. Da un `content://` il visore non
   * sa trovarli: li chiede qui, con il [FluidViewerFile] aperto e il percorso **già ripulito** dall'engine (relativo alla
   * cartella del file, con `/`, mai con `..`, assoluto o con uno schema: [FluidViewerRelativePath]). L'app dà un flusso
   * nuovo (lo chiude chi legge) o `null` per «non c'è»; un suo errore vale `null`. La famiglia legge col suo tetto e fa
   * senza ciò che manca: un OBJ resta grigio, una texture assente lascia il colore del materiale. Di serie `null`: come
   * prima. Vale per tutte le famiglie (oggi la usa il 3D), per l'apertura, la copia privata e le miniature.
   *
   * ```kotlin
   * FluidViewerOptions(relative = { file, path -> archivio.vicino(file.uri, path)?.let(contentResolver::openInputStream) })
   * ```
   */
  val relative: (suspend (file: FluidViewerFile, path: String) -> InputStream?)? = null,
  /**
   * R38 · E-136 di Pampa Archive (sicurezza) · **Le famiglie ammesse per questo visore**, per `id` («archive», «data»,
   * «office», «pdf»…). Una famiglia fuori dall'elenco per questi file non esiste: non apre, non fa miniature, non decide
   * il tipo; i preset di serie di `engine-viewer` (foto, video e audio col player dell'app, PDF, testo) restano sempre.
   * `null` (di serie): tutte le famiglie dell'app, come prima; vuoto: solo i preset di serie. Vale anche per i file
   * dentro i file (la voce di un archivio, l'allegato di una mail), che le famiglie aprono con le stesse opzioni.
   *
   * ```kotlin
   * // La cartella sicura: le foto, i video, i PDF e i dati, nient'altro.
   * FluidViewerOptions(families = setOf("pdf", "data"), familiesFromBytes = false, sourceMaxCopyBytes = 0)
   * ```
   */
  val families: Set<String>? = null,
  /**
   * R38 · E-136 (sicurezza) · Falso: **nessuna famiglia scelta solo dai byte.** Una famiglia apre il file solo se lo
   * riconosce dal nome (l'estensione) o dal MIME; la firma dei primi byte o di una voce dello ZIP la conferma, non la
   * sceglie. Così `vacanze.jpg` che dentro è uno ZIP non apre gli archivi e un `.txt` che è un EPUB non apre la famiglia
   * dei dati: aggirerebbero l'elenco positivo dei tipi di chi li mostra. Il preset di serie della foto, del PDF e del
   * testo tiene i suoi ripieghi (F6C.4). Di serie vero: come prima.
   */
  val familiesFromBytes: Boolean = true,
  /**
   * R38 · E-138 di Pampa Archive · Falso: **le estensioni dei visori** ([FluidViewerExtension], come «Leggi testo» di
   * `engine-viewer-ocr`) non aggiungono niente ai file di questo visore. Vale per visore (e per file, con
   * `rememberFluidViewerFiles(optionsFor = …)`): un secondo visore nella stessa app, anche in finestre affiancate, tiene le
   * sue. `FluidLiveText.enabled` resta l'interruttore di tutta l'app. Di serie vero.
   */
  val extensions: Boolean = true,
  /**
   * R38 · E-140 di Pampa Archive · Falso: **i file dentro i file non escono.** Un archivio mostra l'elenco delle voci ma
   * non le apre, non ne fa le anteprime delle righe e non offre «Estrai tutto»; una mail mostra il corpo e l'elenco degli
   * allegati ma non li apre. Niente copie delle voci nella cache dell'app (la cartella sicura). Di serie vero.
   */
  val innerFiles: Boolean = true,
) {
  /** La firma della R37 (nove campi), per chi è compilato contro di lei. */
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    textLimitBytes: Int = FluidTextDocument.DefaultLimitBytes,
    textMaxLineChars: Int = FluidTextDocument.DefaultMaxLineChars,
    imageMaxPixels: Long = FluidDecodedImage.DefaultMaxPixels,
    animateImages: Boolean = true,
    pdfMaxCopyBytes: Long = FluidPdfPageSource.DefaultMaxCopyBytes,
    sourceMaxCopyBytes: Long = FluidViewerSource.DefaultMaxCopyBytes,
    copyBeforeOpen: Boolean = false,
    readOnly: Boolean = false,
    relative: (suspend (file: FluidViewerFile, path: String) -> InputStream?)? = null,
  ) : this(textLimitBytes, textMaxLineChars, imageMaxPixels, animateImages, pdfMaxCopyBytes, sourceMaxCopyBytes,
    copyBeforeOpen, readOnly, relative, null, true, true, true)

  operator fun component1(): Int = textLimitBytes
  operator fun component2(): Int = textMaxLineChars
  operator fun component3(): Long = imageMaxPixels
  operator fun component4(): Boolean = animateImages
  operator fun component5(): Long = pdfMaxCopyBytes
  operator fun component6(): Long = sourceMaxCopyBytes
  operator fun component7(): Boolean = copyBeforeOpen
  operator fun component8(): Boolean = readOnly
  operator fun component9(): (suspend (file: FluidViewerFile, path: String) -> InputStream?)? = relative
  operator fun component10(): Set<String>? = families
  operator fun component11(): Boolean = familiesFromBytes
  operator fun component12(): Boolean = extensions
  operator fun component13(): Boolean = innerFiles

  fun copy(
    textLimitBytes: Int = this.textLimitBytes,
    textMaxLineChars: Int = this.textMaxLineChars,
    imageMaxPixels: Long = this.imageMaxPixels,
    animateImages: Boolean = this.animateImages,
    pdfMaxCopyBytes: Long = this.pdfMaxCopyBytes,
    sourceMaxCopyBytes: Long = this.sourceMaxCopyBytes,
    copyBeforeOpen: Boolean = this.copyBeforeOpen,
    readOnly: Boolean = this.readOnly,
    relative: (suspend (file: FluidViewerFile, path: String) -> InputStream?)? = this.relative,
    families: Set<String>? = this.families,
    familiesFromBytes: Boolean = this.familiesFromBytes,
    extensions: Boolean = this.extensions,
    innerFiles: Boolean = this.innerFiles,
  ): FluidViewerOptions = FluidViewerOptions(textLimitBytes, textMaxLineChars, imageMaxPixels, animateImages, pdfMaxCopyBytes,
    sourceMaxCopyBytes, copyBeforeOpen, readOnly, relative, families, familiesFromBytes, extensions, innerFiles)

  /** Il `copy` della R37 (nove campi): i campi nuovi restano quelli di questo oggetto. */
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    textLimitBytes: Int = this.textLimitBytes,
    textMaxLineChars: Int = this.textMaxLineChars,
    imageMaxPixels: Long = this.imageMaxPixels,
    animateImages: Boolean = this.animateImages,
    pdfMaxCopyBytes: Long = this.pdfMaxCopyBytes,
    sourceMaxCopyBytes: Long = this.sourceMaxCopyBytes,
    copyBeforeOpen: Boolean = this.copyBeforeOpen,
    readOnly: Boolean = this.readOnly,
    relative: (suspend (file: FluidViewerFile, path: String) -> InputStream?)? = this.relative,
  ): FluidViewerOptions = copy(textLimitBytes, textMaxLineChars, imageMaxPixels, animateImages, pdfMaxCopyBytes,
    sourceMaxCopyBytes, copyBeforeOpen, readOnly, relative, families, familiesFromBytes, extensions, innerFiles)

  override fun equals(other: Any?): Boolean = this === other || other is FluidViewerOptions &&
    textLimitBytes == other.textLimitBytes && textMaxLineChars == other.textMaxLineChars &&
    imageMaxPixels == other.imageMaxPixels && animateImages == other.animateImages &&
    pdfMaxCopyBytes == other.pdfMaxCopyBytes && sourceMaxCopyBytes == other.sourceMaxCopyBytes &&
    copyBeforeOpen == other.copyBeforeOpen && readOnly == other.readOnly && relative == other.relative &&
    families == other.families && familiesFromBytes == other.familiesFromBytes && extensions == other.extensions &&
    innerFiles == other.innerFiles

  override fun hashCode(): Int {
    var h = textLimitBytes
    h = 31 * h + textMaxLineChars
    h = 31 * h + imageMaxPixels.hashCode()
    h = 31 * h + animateImages.hashCode()
    h = 31 * h + pdfMaxCopyBytes.hashCode()
    h = 31 * h + sourceMaxCopyBytes.hashCode()
    h = 31 * h + copyBeforeOpen.hashCode()
    h = 31 * h + readOnly.hashCode()
    h = 31 * h + (relative?.hashCode() ?: 0)
    h = 31 * h + (families?.hashCode() ?: 0)
    h = 31 * h + familiesFromBytes.hashCode()
    h = 31 * h + extensions.hashCode()
    h = 31 * h + innerFiles.hashCode()
    return h
  }

  override fun toString(): String = "FluidViewerOptions(textLimitBytes=$textLimitBytes, textMaxLineChars=$textMaxLineChars, " +
    "imageMaxPixels=$imageMaxPixels, animateImages=$animateImages, pdfMaxCopyBytes=$pdfMaxCopyBytes, " +
    "sourceMaxCopyBytes=$sourceMaxCopyBytes, copyBeforeOpen=$copyBeforeOpen, readOnly=$readOnly, relative=$relative, " +
    "families=$families, familiesFromBytes=$familiesFromBytes, extensions=$extensions, innerFiles=$innerFiles)"
}

/**
 * R38 · E-136 (revisione M8) · Il tipo di [file] dal nome e dal MIME, con le sole famiglie che [options] ammette: quello
 * che il visore mostra prima di aprire (la pagina d'attesa, l'icona, il ripiego dopo una copia fallita).
 */
internal fun fluidTypeFor(file: FluidViewerFile, options: FluidViewerOptions): FluidViewerType {
  if (options.families == null) return file.type
  val builtin = FluidViewerType.builtin(file.mimeType, file.name, null)
  if (builtin.type.executable) return builtin.type
  return FluidViewerResolver.candidates(fluidFamiliesFor(options), file.mimeType, file.name, null, null).firstOrNull()?.type
    ?: builtin.type
}

/**
 * R38 · E-136 · Le famiglie che [options] ammette, fra quelle dell'app ([FluidViewerRegistry.families]): tutte con
 * `families` null, altrimenti solo quelle nominate.
 */
internal fun fluidFamiliesFor(options: FluidViewerOptions, all: List<FluidViewerFamily> = FluidViewerRegistry.families): List<FluidViewerFamily> {
  val allowed = options.families ?: return all
  return all.filter { it.id in allowed }
}

/** F8.102 · L'aggancio dei file accanto di [options] per [file], come lo vuole una sorgente. */
internal fun fluidRelativeOf(options: FluidViewerOptions, file: FluidViewerFile): (suspend (String) -> InputStream?)? =
  options.relative?.let { open -> { path: String -> open(file, path) } }

/**
 * Un file aperto dal modulo: il contenuto per il visore, il tipo, e se qualcosa è andato storto il motivo. Va chiuso
 * quando la pagina esce ([close]): libera il PDF e le sue copie. Il ripiego è sempre lo sconosciuto con «Apri con…»
 * e «Condividi» dell'app, mai un vicolo cieco.
 */
class FluidViewerDocument internal constructor(
  val file: FluidViewerFile,
  /** Il tipo che ha deciso la lettura: può differire da [FluidViewerFile.type] se i byte dicevano altro. */
  val type: FluidViewerType,
  val content: FluidViewerContent,
  /** Il motivo per cui il file è finito allo sconosciuto, `null` se si è aperto o se è sconosciuto davvero. */
  val failure: FluidViewerException?,
  private val resource: Closeable?,
  /**
   * F6C.8: le righe del pannello info date dalla famiglia che l'ha aperto («Pagine 9»); vuote per i preset di serie.
   * Possono cambiare dopo l'apertura ([FluidViewerLiveDetails]): per una copia ferma, [FluidViewerLiveDetails.current].
   */
  val details: List<FluidViewerDetail> = emptyList(),
) : Closeable {
  override fun close() {
    resource?.close()
  }
}

/** Legge un file di testo da un `Uri`, con [FluidTextDecoder.read]; `null` se i byte non sono testo. */
suspend fun fluidReadTextFile(
  context: Context,
  uri: Uri,
  fileName: String,
  mimeType: String? = null,
  sizeBytes: Long? = null,
  limitBytes: Int = FluidTextDocument.DefaultLimitBytes,
  maxLineChars: Int = FluidTextDocument.DefaultMaxLineChars,
): FluidTextDocument? = withContext(Dispatchers.IO) {
  val input = try {
    context.applicationContext.contentResolver.openInputStream(uri)
  } catch (e: FileNotFoundException) {
    throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.textUnreadable(fileName), e)
  } catch (e: SecurityException) {
    throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.permissionDeniedFor(fileName), e)
  } ?: throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.textUnreadable(fileName))
  input.use { FluidTextDecoder.read(it, fileName, mimeType, sizeBytes, limitBytes, maxLineChars) }
}

/**
 * Apre [FluidViewerFile] col decodificatore del suo tipo: l'immagine (anche animata), il PDF, il testo. Un video o
 * un audio ha bisogno del player dell'app: [media] lo trasforma in contenuto (per esempio con [fluidMedia3Content]),
 * e senza [media] il file va allo sconosciuto.
 *
 * I ripieghi, nell'ordine: un eseguibile va subito allo sconosciuto (con l'avviso, mai letto); un file senza tipo
 * dal nome o dal MIME si riconosce dai primi byte; un file che il suo decodificatore rifiuta prova il tipo dei suoi
 * primi byte e poi il testo; se niente lo apre, lo sconosciuto con il motivo in [FluidViewerDocument.failure].
 *
 * F6C.8: con un modulo di famiglia nell'app ([FluidViewerRegistry.families]) decide il registro, con le sue regole
 * (firma, estensione, MIME, priorità, ripiego al candidato dopo); i preset di serie sono uno dei candidati, con i
 * ripieghi di sopra. Senza famiglie è esattamente l'apertura di F6C.4.
 */
suspend fun FluidViewerFile.open(
  context: Context,
  options: FluidViewerOptions = FluidViewerOptions(),
  openWith: (() -> Unit)? = null,
  share: (() -> Unit)? = null,
  media: ((FluidViewerType) -> FluidViewerContent?)? = null,
): FluidViewerDocument = openDocument(context, options, openWith, share, media).withFileDuration(context, this)

/**
 * F8.96 (E-67 di Pampa Archive) · Un audio aperto col player dell'app ([FluidViewerContent.Media] senza superficie video)
 * riceve la durata letta dal file ([FluidViewerContent.Media.fileDuration]), se non ne ha già una: la scheda la mostra
 * prima di Play anche quando la sessione dell'app non la sa. Si legge solo quando la scheda la chiede.
 */
internal fun FluidViewerDocument.withFileDuration(context: Context, file: FluidViewerFile): FluidViewerDocument {
  val media = content as? FluidViewerContent.Media ?: return this
  if (media.videoSurface == null && media.fileDuration == null) {
    val app = context.applicationContext ?: context
    media.fileDuration = { fluidMediaDurationMillis(app, file.uri) }
  }
  return this
}

/** F8.96 (E-67) · La durata in millisecondi dai metadati del file (`MediaMetadataRetriever`), senza un player. */
internal suspend fun fluidMediaDurationMillis(context: Context, uri: Uri): Long? = withContext(Dispatchers.IO) {
  val retriever = MediaMetadataRetriever()
  try {
    retriever.setDataSource(context, uri)
    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.trim()?.toLongOrNull()?.takeIf { it > 0L }
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    // Un provider che non dà un descrittore, un formato che la piattaforma non legge: la durata resta da sapere.
    null
  } finally {
    try {
      retriever.release()
    } catch (_: Exception) {
    }
  }
}

private suspend fun FluidViewerFile.openDocument(
  context: Context,
  options: FluidViewerOptions,
  openWith: (() -> Unit)?,
  share: (() -> Unit)?,
  media: ((FluidViewerType) -> FluidViewerContent?)?,
): FluidViewerDocument {
  val app = context.applicationContext
  // F8.89 (E-61): con FluidViewerOptions.copyBeforeOpen prima la copia privata (qui senza pagina: la mostra il visore).
  if (fluidCopiesBeforeOpen(this, options)) {
    val copy = FluidViewerCopy(this, options.sourceMaxCopyBytes).apply { start() }
    return fluidOpenAfterCopy(app, this, copy, options, openWith, share, media, documentOwnsCopy = true)
  }
  ViewerMemory.get(app)
  val families = fluidFamiliesFor(options)
  if (families.isNotEmpty() || type.executable) {
    val source = FluidViewerSource.of(app, uri, name, mimeType, sizeBytes, options.sourceMaxCopyBytes,
      relative = fluidRelativeOf(options, this))
    return fluidOpenSource(app, this, source, families, options, openWith, share, media)
  }
  val unknown = FluidViewerContent.Unknown(info, openWith, share)
  val failures = FluidViewerFailures()
  val result = fluidOpenBuiltin(type, mimeType, name, FluidUriAccess(app, this, options), failures, media)
  val attempt = result.attempt ?: return FluidViewerDocument(this, result.type, unknown, failures.first, null)
  return FluidViewerDocument(this, attempt.type, attempt.content, null, attempt.resource)
}

/** Come il preset di serie legge un file: dall'`Uri` dell'app come in F6C.4, o da una sorgente del registro. */
internal interface FluidBuiltinAccess {
  /** I primi byte, `null` se il file non si legge. */
  suspend fun header(): ByteArray?
  suspend fun image(): FluidDecodedImage
  suspend fun pages(): FluidPdfPageSource
  /** `null` se i byte non sono testo. */
  suspend fun text(): FluidTextDocument?
}

/** L'esito del preset di serie: il tipo a cui è arrivato (anche dai primi byte) e, se ha aperto, il tentativo. */
internal class FluidBuiltinResult(val type: FluidViewerType, val attempt: FluidViewerAttempt?)

/**
 * I preset di serie con i ripieghi di F6C.4, senza Android: il preset di [start]; per un file senza tipo dal nome o
 * dal MIME, quello dei primi byte; per un'immagine, un PDF o un testo che non si apre, il tipo della firma e poi il
 * testo. Ogni motivo finisce in [failures] (il primo vince).
 */
internal suspend fun fluidOpenBuiltin(
  start: FluidViewerType,
  mimeType: String?,
  name: String,
  access: FluidBuiltinAccess,
  failures: FluidViewerFailures,
  media: ((FluidViewerType) -> FluidViewerContent?)?,
): FluidBuiltinResult {
  var type = start
  if (type.executable) return FluidBuiltinResult(type, null)
  if (type.preset == FluidViewerPreset.Unknown && type.mimeType == null) {
    val header = access.header()
    if (header != null) type = FluidViewerType.builtin(mimeType, name, header).type
  }
  val tried = mutableSetOf<FluidViewerPreset>()
  suspend fun attempt(preset: FluidViewerPreset): FluidViewerAttempt? {
    if (!tried.add(preset)) return null
    return try {
      when (preset) {
        FluidViewerPreset.Image -> {
          val image = access.image()
          FluidViewerAttempt(type.copy(preset = preset), image.content(name), emptyList(), null)
        }
        FluidViewerPreset.Pages -> {
          val pdf = access.pages()
          FluidViewerAttempt(type.copy(preset = preset), FluidViewerContent.Pages(pdf), emptyList(), pdf)
        }
        FluidViewerPreset.Text -> access.text()?.let {
          FluidViewerAttempt(type.copy(preset = preset, language = it.language), FluidViewerContent.Text(it), emptyList(), null)
        }
        FluidViewerPreset.Video, FluidViewerPreset.Audio ->
          media?.invoke(type)?.let { FluidViewerAttempt(type, it, emptyList(), null) }
        else -> null
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: FluidViewerException) {
      failures.record(e)
      null
    } catch (e: RuntimeException) {
      // Un decodificatore della piattaforma che cede in un modo non documentato (un PDF strano, un'immagine
      // patologica): è un file che non si apre, non un'app che cade.
      failures.record(FluidViewerException(FluidViewerFailure.Corrupt, FluidViewerErrorStrings.current.notOpened(name), e))
      null
    }
  }
  attempt(type.preset)?.let { return FluidBuiltinResult(it.type, it) }
  val decodable = type.preset == FluidViewerPreset.Image || type.preset == FluidViewerPreset.Pages ||
    type.preset == FluidViewerPreset.Text
  if (decodable) {
    access.header()?.let { FluidViewerType.sniff(it) }?.let { sniffed ->
      if (sniffed == FluidViewerPreset.Image || sniffed == FluidViewerPreset.Pages) attempt(sniffed)?.let { return FluidBuiltinResult(it.type, it) }
    }
    attempt(FluidViewerPreset.Text)?.let { return FluidBuiltinResult(it.type, it) }
  }
  return FluidBuiltinResult(type, null)
}

/** I preset di serie sull'`Uri` di un [FluidViewerFile], come in F6C.4. */
private class FluidUriAccess(
  private val context: Context,
  private val file: FluidViewerFile,
  private val options: FluidViewerOptions,
) : FluidBuiltinAccess {
  override suspend fun header(): ByteArray? = file.readHeader(context)
  override suspend fun image() = FluidDecodedImage.decode(context, file.uri, options.imageMaxPixels, options.animateImages)
  override suspend fun pages() = FluidPdfPageSource.open(context, file.uri, options.pdfMaxCopyBytes)
  override suspend fun text() = fluidReadTextFile(context, file.uri, file.name, file.mimeType, file.sizeBytes,
    options.textLimitBytes, options.textMaxLineChars)
}

/**
 * I preset di serie su una sorgente del registro: l'`Uri` dell'app passa dalle stesse funzioni di F6C.4, un file
 * dell'app dalle sue, un'altra sorgente dal suo flusso (l'immagine da una copia in cache, il PDF dal descrittore).
 */
internal fun fluidBuiltinAccess(
  context: Context,
  source: FluidViewerSource,
  options: FluidViewerOptions,
  header: ByteArray?,
): FluidBuiltinAccess = when (source) {
  is FluidViewerUriSource -> object : FluidBuiltinAccess {
    private val uri = FluidUriAccess(context, FluidViewerFile(source.uri, source.name, source.mimeType, source.sizeBytes), options)
    override suspend fun header() = header ?: uri.header()
    override suspend fun image() = uri.image()
    override suspend fun pages() = uri.pages()
    override suspend fun text() = uri.text()
  }
  is FluidViewerFileSource -> object : FluidBuiltinAccess {
    override suspend fun header() = header ?: FluidViewerProbe.readHeader(source)
    override suspend fun image() = FluidDecodedImage.decode(source.file, options.imageMaxPixels, options.animateImages)
    override suspend fun pages() = FluidPdfPageSource.open(source.file)
    override suspend fun text() = source.readText(options)
  }
  else -> object : FluidBuiltinAccess {
    override suspend fun header() = header ?: FluidViewerProbe.readHeader(source)

    override suspend fun image(): FluidDecodedImage {
      val copy = FluidSeekableCopy(File(context.cacheDir, "fluid-viewer"), options.sourceMaxCopyBytes, source.name) { source.open() }
      return copy.use {
        val file = withViewerCopyCredit(context) { it.file() }
        FluidDecodedImage.decode(file, options.imageMaxPixels, options.animateImages)
      }
    }

    override suspend fun pages(): FluidPdfPageSource {
      val descriptor = withViewerCopyCredit(context) { source.seekable() }
      return FluidPdfPageSource.open(descriptor)
    }

    override suspend fun text() = source.readText(options)
  }
}

private suspend fun <T> withViewerCopyCredit(context: Context, copy: suspend () -> T): T {
  val memory = ViewerMemory.get(context)
  val reservation = memory.reserve(dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory.VIEWER,
    65536L, false) ?: noViewerMemory()
  return reservation.use { copy() }
}

private suspend fun FluidViewerSource.readText(options: FluidViewerOptions): FluidTextDocument? = withContext(Dispatchers.IO) {
  try {
    open().use { FluidTextDecoder.read(it, name, mimeType, sizeBytes, options.textLimitBytes, options.textMaxLineChars) }
  } catch (e: FluidViewerException) {
    throw e
  } catch (e: IOException) {
    throw FluidViewerException(FluidViewerFailure.Unreadable, FluidViewerErrorStrings.current.textUnreadable(name), e)
  }
}

private suspend fun FluidViewerFile.readHeader(context: Context): ByteArray? = withContext(Dispatchers.IO) {
  try {
    context.contentResolver.openInputStream(uri)?.use { input ->
      val bytes = ByteArray(64)
      var filled = 0
      while (filled < bytes.size) {
        val read = input.read(bytes, filled, bytes.size - filled)
        if (read < 0) break
        filled += read
      }
      bytes.copyOf(filled)
    }
  } catch (_: Exception) {
    null
  }
}

/**
 * I file di un visore, aperti col modulo attorno alla pagina corrente: [content] dà il contenuto della pagina, e la
 * prima volta comincia ad aprirla. Tiene aperti i file entro [window] pagine dall'ultima chiesta e chiude gli altri
 * (un PDF lontano non tiene il suo renderer). Si crea con [rememberFluidViewerFiles]:
 *
 * ```kotlin
 * val files = rememberFluidViewerFiles(list, openWith = { open(it) }, share = { share(it) })
 * FluidFileViewer(count = files.count, content = files::content, info = { i -> Info(files.document(i)) })
 * ```
 *
 * Mentre si apre, una pagina mostra già il suo preset: il testo e le pagine aspettano i dati dentro il loro
 * sorgente (lo stesso oggetto resta quando arrivano), l'immagine è vuota sul nero finché non è decodificata.
 */
@Stable
class FluidViewerFiles internal constructor(
  private val context: Context,
  private val scope: CoroutineScope,
) {
  internal var files: List<FluidViewerFile> by mutableStateOf(emptyList())
  internal var shown by mutableStateOf(true)
  internal var options: FluidViewerOptions = FluidViewerOptions()
  /** F8.89 (E-61): le opzioni di un file, se l'app le dà; null vale [options]. */
  internal var optionsFor: ((FluidViewerFile) -> FluidViewerOptions?)? = null
  internal var window: Int = 1
  internal var openWith: ((FluidViewerFile) -> Unit)? = null
  internal var share: ((FluidViewerFile) -> Unit)? = null
  internal var media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null
  /** F8.18: chi vuole sapere che un file non si è aperto (la ripresa toglie la posizione di un file sparito). */
  internal var onFailure: ((FluidViewerFile, FluidViewerException) -> Unit)? = null

  private class Entry(val file: FluidViewerFile, val pending: Pending) {
    var document: FluidViewerDocument? = null
    var job: Job? = null
    /** F8.17: il contenuto in attesa con le aggiunte delle estensioni (per le pagine resta lo stesso oggetto). */
    var waiting: FluidViewerContent = pending.content
  }

  /**
   * F8.17: [content] con le aggiunte delle estensioni dei visori ([FluidViewerExtensions]), se ce ne sono. R38 · E-138: non
   * per un file con `FluidViewerOptions.extensions` falso (questo visore, o solo quel file con `optionsFor`).
   */
  private fun decorated(file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent =
    if (FluidViewerExtensions.extensions.isEmpty() || !optionsOf(file).extensions) content
    else FluidViewerExtensions.decorate(context, file, content)

  // Una mappa semplice, non uno stato di Compose: [content] la tocca durante la composizione, e una scrittura lì
  // ricomporrebbe chi legge. Chi legge si iscrive a [version], che cresce quando un file finisce di aprirsi.
  private val entries = HashMap<Int, Entry>()
  private var version by mutableIntStateOf(0)
  /** F8.89 (E-61): le copie private dei file lenti, finché la loro pagina è nella finestra (anche dopo un trim). */
  private val copies = HashMap<FluidViewerFile, FluidViewerCopy>()

  /** Quanti file. */
  val count: Int get() = files.size

  /** F8.89 (E-61): le opzioni con cui si apre [file]: quelle sue (`optionsFor`), o quelle di tutto il visore. */
  fun optionsOf(file: FluidViewerFile): FluidViewerOptions = optionsFor?.invoke(file) ?: options

  /**
   * F8.89 (E-61): la copia privata della pagina [index] mentre si scarica (o è stata annullata), per un file aperto con
   * [FluidViewerOptions.copyBeforeOpen]; null per gli altri e quando la pagina non c'è.
   */
  fun copy(index: Int): FluidViewerCopy? {
    version
    return (entries[index]?.takeIf { it.file == files.getOrNull(index) }?.pending as? PendingCopy)?.copy
  }

  /**
   * R38 · E-125 di Pampa Archive · **Il testo riconosciuto con «Leggi testo»** del file alla pagina [index], pagina per
   * pagina (da 1), per `FluidViewerText.pdf(…, ocr = files.ocrText(i))`: così l'offerta «Leggi il testo» di Aria per un PDF
   * scansito ha il testo che la persona ha già fatto leggere nel visore. Le pagine non ancora lette danno `null` (il
   * riconoscimento non riparte qui). Lo dà un'estensione dei visori ([FluidViewerExtension.recognizedText]: con
   * `engine-viewer-ocr` nell'app, «Leggi testo»); `null` senza estensioni, con `FluidViewerOptions.extensions` falso, per un
   * file non ancora aperto o che nessuna estensione legge. La sorgente è del visore: chiuderla non chiude niente.
   */
  fun ocrText(index: Int): FluidPdfTextSource? {
    version
    val entry = entries[index]?.takeIf { it.file == files.getOrNull(index) } ?: return null
    val content = entry.document?.content ?: entry.waiting
    return FluidViewerExtensions.recognizedText(entry.file, content)
  }

  /** Il file aperto alla pagina [index], `null` finché si apre. */
  fun document(index: Int): FluidViewerDocument? {
    version
    return entries[index]?.takeIf { it.file == files.getOrNull(index) }?.document
  }

  /** Il contenuto della pagina [index]. La prima volta comincia ad aprire il file e chiude quelli lontani. */
  fun content(index: Int): FluidViewerContent {
    version
    val file = files[index]
    val entry = entries[index]
    if (!shown) return entry?.document?.content ?: entry?.waiting ?: pendingContent(file).content
    if (entry != null && entry.file == file) return entry.document?.content ?: entry.waiting
    entry?.let { release(index, it) }
    val options = optionsOf(file)
    val created = Entry(file, if (fluidCopiesBeforeOpen(file, options))
      PendingCopy(copies.getOrPut(file) { FluidViewerCopy(file, options.sourceMaxCopyBytes) }) else pendingContent(file))
    // Le pagine e il testo restano lo stesso oggetto quando arrivano: le estensioni li decorano subito, una volta.
    if (created.pending.keepsContent) created.waiting = decorated(file, created.pending.content)
    entries[index] = created
    val openWith = openWith
    val share = share
    val media = media
    created.job = scope.launch {
      val fileOpenWith = openWith?.let { callback -> { callback(file) } }
      val fileShare = share?.let { callback -> { callback(file) } }
      val fileMedia = media?.let { callback -> { type: FluidViewerType -> callback(file, type) } }
      val pending = created.pending
      val document = if (pending is PendingCopy) {
        fluidOpenAfterCopy(context, file, pending.copy, options, fileOpenWith, fileShare, fileMedia, documentOwnsCopy = false)
          .withFileDuration(context, file)
      } else file.open(context, options, openWith = fileOpenWith, share = fileShare, media = fileMedia)
      if (entries[index] !== created || files.getOrNull(index) != file || !shown) {
        document.close()
        return@launch
      }
      document.failure?.let { failure -> onFailure?.invoke(file, failure) }
      created.pending.complete(document)
      // Il testo e le pagine restano lo stesso oggetto: chi li legge vede arrivare i dati. Il resto si sostituisce.
      created.document = if (created.pending.keeps()) {
        FluidViewerDocument(file, document.type, created.waiting, null, document, document.details)
      } else {
        val content = decorated(file, document.content)
        if (content === document.content) document
        else FluidViewerDocument(file, document.type, content, document.failure, document, document.details)
      }
      version++
    }
    evict(index)
    return created.waiting
  }

  private fun evict(around: Int) {
    for (key in entries.keys.toList()) {
      if (key < around - window || key > around + window || key >= files.size) entries[key]?.let { release(key, it) }
    }
    if (copies.isNotEmpty()) {
      val near = (around - window..around + window).mapNotNull { files.getOrNull(it) }.toSet()
      for (file in copies.keys.toList()) if (file !in near) copies.remove(file)?.dispose()
    }
  }

  private fun release(index: Int, entry: Entry, keepCopy: Boolean = false) {
    entry.job?.cancel()
    entry.document?.close()
    if (entries[index] === entry) entries.remove(index)
    // F8.89: la copia del file lento si cancella quando la pagina esce; dopo un trim resta, per non riscaricarla.
    if (!keepCopy && entry.pending is PendingCopy && entries.values.none { it.file == entry.file }) copies.remove(entry.file)?.dispose()
  }

  internal fun trim() {
    for ((key, entry) in entries.toList()) {
      // Il PDF tiene posizione e conteggio; la coda sa sganciare bitmap e renderer. F8.31: anche quello della famiglia
      // «pdf» (engine-viewer-pdf), che usa la stessa coda e chiude il documento nel processo isolato da sé: chiuderlo qui
      // farebbe ripartire il processo a ogni ritorno e chiederebbe di nuovo la password di un PDF cifrato.
      val keeps = entry.pending is PendingPages && entry.pending.keeps() || entry.document?.type?.family == "pdf"
      if (!(entry.document != null && keeps)) release(key, entry, keepCopy = true)
    }
    version++
  }

  internal fun closeAll() {
    for ((key, entry) in entries.toList()) release(key, entry)
    copies.values.forEach { it.dispose() }
    copies.clear()
  }

  private fun pendingContent(file: FluidViewerFile): Pending {
    // Revisione M8: il tipo con le famiglie che le opzioni ammettono (una famiglia esclusa non dà la sua pagina d'attesa).
    val type = fluidTypeFor(file, optionsOf(file))
    // F6C.8: un tipo di famiglia ha il suo contenuto, che arriva intero: intanto la pagina vuota del tema.
    if (type.family != null) return PendingFamily
    return when (type.preset) {
      FluidViewerPreset.Text -> PendingText(type.language)
      FluidViewerPreset.Pages -> PendingPages()
      FluidViewerPreset.Image, FluidViewerPreset.Video -> PendingImage
      else -> PendingFamily
    }
  }

  private interface Pending {
    val content: FluidViewerContent
    fun complete(document: FluidViewerDocument) {}
    fun keeps(): Boolean = false
    /** Vero per le forme che restano lo stesso oggetto quando il file arriva (il testo, le pagine). */
    val keepsContent: Boolean get() = false
  }

  private object PendingImage : Pending {
    override val content: FluidViewerContent = FluidViewerContent.Image(null) {}
  }

  private object PendingFamily : Pending {
    override val content: FluidViewerContent = FluidViewerContent.Custom {}
  }

  /** F8.89 (E-61): il file che si scarica prima di aprirlo: la pagina col peso, la barra e «Annulla». */
  private class PendingCopy(val copy: FluidViewerCopy) : Pending {
    override val content: FluidViewerContent = fluidCopyContent(copy)
  }

  /** Il testo che arriva: [FluidTextSource.readLines] aspetta il documento, [lineCount] è noto quando arriva. */
  private class PendingText(private val nameLanguage: String?) : Pending, FluidStyledTextSource {
    override val keepsContent: Boolean get() = true
    private var document by mutableStateOf<FluidTextDocument?>(null)
    override val content: FluidViewerContent = FluidViewerContent.Text(this)
    override val language: String? get() = document?.language ?: nameLanguage
    override val lineCount: Int? get() = document?.lineCount

    private suspend fun ready(): FluidTextDocument = document ?: snapshotFlow { document }.filterNotNull().first()

    override suspend fun readLines(start: Int, count: Int): List<String> = ready().readLines(start, count)

    /** Come [FluidTextDocument.readStyledLines], quando il documento arriva. */
    override suspend fun readStyledLines(start: Int, count: Int): List<AnnotatedString> = ready().readStyledLines(start, count)

    override fun complete(document: FluidViewerDocument) {
      this.document = ((document.content as? FluidViewerContent.Text)?.source as? FluidTextDocument)
    }

    override fun keeps() = document != null
  }

  /** Le pagine che arrivano: [count] è zero finché il PDF non è aperto, la resa aspetta. */
  private class PendingPages : Pending, FluidPageSource {
    override val keepsContent: Boolean get() = true
    private var source by mutableStateOf<FluidPdfPageSource?>(null)
    override val content: FluidViewerContent = FluidViewerContent.Pages(this)
    override val count: Int get() = source?.count ?: 0
    override val countFinal: Boolean get() = source != null

    private suspend fun ready(): FluidPdfPageSource = source ?: snapshotFlow { source }.filterNotNull().first()

    override suspend fun size(index: Int): IntSize = ready().size(index)
    override suspend fun render(index: Int, target: IntSize) = ready().render(index, target)

    override fun complete(document: FluidViewerDocument) {
      source = (document.content as? FluidViewerContent.Pages)?.source as? FluidPdfPageSource
    }

    override fun keeps() = source != null
  }
}

/**
 * I file di [files] per il visore, aperti col modulo attorno alla pagina corrente e chiusi quando la composizione
 * esce. [media] dà il contenuto di un video o di un audio col player dell'app (per esempio
 * `{ _, type -> fluidMedia3Content(session, video = type.preset == FluidViewerPreset.Video) }`); senza, i video vanno
 * allo sconosciuto. [openWith] e [share] diventano «Apri con…» e «Condividi» dello sconosciuto.
 *
 * F8.89 (E-61) · [optionsFor] dà le opzioni **di un file** (il tetto della copia privata, la copia prima di aprire per un
 * file del NAS, «solo lettura»); null per un file vale [options], quelle di tutto il visore. Di serie null: come prima.
 *
 * ```kotlin
 * val opened = rememberFluidViewerFiles(list, optionsFor = { file ->
 *   if (archivio.èDelNas(file.uri) && archivio.leggeDaUnaCopia(file)) FluidViewerOptions(sourceMaxCopyBytes = 200_000_000,
 *     copyBeforeOpen = true) else null
 * })
 * ```
 */
@Composable
fun rememberFluidViewerFiles(
  files: List<FluidViewerFile>,
  options: FluidViewerOptions = FluidViewerOptions(),
  window: Int = 1,
  openWith: ((FluidViewerFile) -> Unit)? = null,
  share: ((FluidViewerFile) -> Unit)? = null,
  media: ((FluidViewerFile, FluidViewerType) -> FluidViewerContent?)? = null,
  optionsFor: ((FluidViewerFile) -> FluidViewerOptions?)? = null,
): FluidViewerFiles {
  val context = LocalContext.current.applicationContext
  val scope = rememberCoroutineScope()
  val state = remember(context, scope) { FluidViewerFiles(context, scope) }
  val currentOpenWith by rememberUpdatedState(openWith)
  val currentShare by rememberUpdatedState(share)
  val currentMedia by rememberUpdatedState(media)
  val currentOptionsFor by rememberUpdatedState(optionsFor)
  state.files = files
  state.options = options
  state.optionsFor = optionsFor?.let { { file: FluidViewerFile -> currentOptionsFor?.invoke(file) } }
  state.window = window.coerceAtLeast(0)
  state.openWith = openWith?.let { { file: FluidViewerFile -> currentOpenWith?.invoke(file) } }
  state.share = share?.let { { file: FluidViewerFile -> currentShare?.invoke(file) } }
  state.media = media?.let { { file: FluidViewerFile, type: FluidViewerType -> currentMedia?.invoke(file, type) } }
  val resources = remember(context) { FluidGlassResources.get(context) }
  state.shown = resources.uiVisible.collectAsState().value
  DisposableEffect(state) {
    val trim = resources.observeTrim { level ->
      if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) state.trim()
    }
    onDispose { trim.close(); state.closeAll() }
  }
  return state
}
