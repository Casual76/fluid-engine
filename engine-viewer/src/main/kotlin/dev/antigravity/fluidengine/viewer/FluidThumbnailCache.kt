package dev.antigravity.fluidengine.viewer

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * F8.89 (E-60 di Pampa Archive) · **Una miniatura già fatta**, come la dà una sorgente o la cache dell'app: i byte di
 * un'immagine (JPEG, PNG, WebP) e, se si sa, se riempie la tessera ([fillsFrame]: vero per una foto, un fotogramma, una
 * copertina; falso per un foglio o un simbolo). Null: lo decide il tipo del file (le immagini e i video riempiono, il
 * resto sta intero).
 *
 * L'engine la decodifica fuori dal filo principale, rimpicciolita al lato della tessera, dentro lo stesso tetto di
 * memoria delle sue miniature. Byte oltre [MaxBytes] o che non sono un'immagine valgono come «non c'è».
 */
class FluidThumbnailData(
  val bytes: ByteArray,
  val fillsFrame: Boolean? = null,
) {
  companion object {
    /** Il peso massimo di una miniatura già fatta: 4 MB, a occhio (3 dicembre 2026). Una tessera ne pesa decine di KB. */
    const val MaxBytes: Int = 4 * 1024 * 1024
  }
}

/**
 * F8.89 (E-60) · **Chi dà la miniatura di un file prima che la faccia l'engine**: il provider dell'app, la sorgente dei
 * file, un server che le tiene già pronte. La tessera la chiede per prima; se dà null (o lancia), l'engine la fa da sé
 * leggendo il file, come prima.
 *
 * Si chiama **fuori dal filo principale**, al più [FluidFileThumbnails.Parallelism] alla volta e dentro il tempo massimo
 * della tessera; l'annullamento (la tessera che esce dallo schermo) arriva come quello di una coroutine.
 *
 * ```kotlin
 * // Il provider dell'app che serve le sue miniature con openTypedAssetFile (Pampa Archive):
 * CompositionLocalProvider(LocalFluidThumbnailSource provides FluidThumbnailSource.Provider) { FluidFileBrowser(…) }
 *
 * // O una sorgente sua:
 * val nas = FluidThumbnailSource { _, file, sizePx -> archivio.miniatura(file.uri, sizePx)?.let { FluidThumbnailData(it) } }
 * ```
 */
fun interface FluidThumbnailSource {
  /** La miniatura di [file], col lato lungo di circa [sizePx] pixel (può essere più piccola), o null se non c'è. */
  suspend fun thumbnail(context: Context, file: FluidViewerFile, sizePx: Int): FluidThumbnailData?

  companion object {
    /**
     * **Il provider dell'indirizzo**: `ContentResolver.openTypedAssetFileDescriptor(uri, "image/…", misura)`, la stessa
     * strada di `ContentResolver.loadThumbnail`. Vale per un `content://` il cui provider dà le miniature: un
     * `DocumentsProvider` con `FLAG_SUPPORTS_THUMBNAIL`, o il provider dell'app che le serve dalla sua cache. Per gli
     * altri indirizzi dà null.
     *
     * Un provider che non sa fare le miniature può rispondere col file intero (è il comportamento di serie di Android per
     * un'immagine): oltre [FluidThumbnailData.MaxBytes] la lettura si ferma e vale null. Per questo non è di serie: la
     * sceglie l'app per i provider che conosce.
     */
    val Provider: FluidThumbnailSource = FluidThumbnailSource { context, file, sizePx -> providerThumbnail(context, file, sizePx) }
  }
}

/**
 * F8.89 (E-60) · La sorgente delle miniature per le tessere sotto: [rememberFluidFileThumbnail] la usa di serie, e quindi
 * anche `FluidFileTile`, `FluidFileRow` e lo sfoglia-file di engine-files (che ci mette quella della sua sorgente,
 * `FluidFileSource.thumbnails`, quando ne ha una). Di serie null: le miniature le fa l'engine, come prima.
 */
val LocalFluidThumbnailSource: ProvidableCompositionLocal<FluidThumbnailSource?> = staticCompositionLocalOf { null }

/**
 * F8.89 (E-60) · La chiave di una miniatura nella cache dell'app: il file ([uri]) alla sua [revision], la misura
 * ([sizePx], il lato lungo arrotondato a 32 px) e il resto che cambia il disegno (i colori, i moduli presenti). [id] è
 * un nome stabile per un file su disco (64 cifre esadecimali), uguale fra un avvio e l'altro.
 *
 * La revisione è quella del file (`FluidViewerFile.revision`) o, senza, la dimensione e la data di modifica: un file
 * che cambia ha una chiave nuova, e la miniatura vecchia non torna. Un file senza nessuna delle tre non va in cache.
 */
class FluidThumbnailKey internal constructor(
  val uri: String,
  val revision: String,
  val sizePx: Int,
  private val variant: String,
) {
  /** Il nome per il disco: SHA-256 di tutte le parti, in esadecimale. */
  val id: String by lazy {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(listOf(FormatVersion, uri, revision, sizePx.toString(), variant).joinToString("\n").toByteArray(Charsets.UTF_8))
    digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
  }

  override fun equals(other: Any?): Boolean =
    other is FluidThumbnailKey && uri == other.uri && revision == other.revision && sizePx == other.sizePx && variant == other.variant

  override fun hashCode(): Int = ((uri.hashCode() * 31 + revision.hashCode()) * 31 + sizePx) * 31 + variant.hashCode()

  override fun toString(): String = "FluidThumbnailKey($uri@$revision, $sizePx px)"

  internal companion object {
    /** Cambia quando cambia il disegno delle miniature dell'engine: le vecchie nella cache dell'app non valgono più. */
    const val FormatVersion = "fluid-thumbnail-1"

    fun of(file: FluidViewerFile, sizePx: Int, look: FluidThumbnailLook, families: String): FluidThumbnailKey? {
      val revision = file.revision ?: if (file.sizeBytes == null && file.modifiedAtMillis == null) return null
        else "${file.sizeBytes ?: ""}:${file.modifiedAtMillis ?: ""}"
      val variant = listOf(look.accent.toArgb(), look.accentSecondary.toArgb(), look.surface.toArgb(), if (look.dark) 1 else 0)
        .joinToString(",") + "|" + families
      return FluidThumbnailKey(file.uri.toString(), revision, sizePx, variant)
    }
  }
}

/**
 * F8.89 (E-60) · **La cache su disco dell'app** per le miniature dei file, che l'engine legge prima di tutto e riempie con
 * quelle che fa lui. Si aggancia una volta all'avvio, per tutte le tessere:
 *
 * ```kotlin
 * FluidFileThumbnails.appCache = object : FluidThumbnailCache {
 *   override suspend fun read(key: FluidThumbnailKey) = cache.leggi(key.id)?.let { FluidThumbnailData(it.bytes, it.riempie) }
 *   override suspend fun write(key: FluidThumbnailKey, data: FluidThumbnailData) = cache.scrivi(key.id, data.bytes, data.fillsFrame)
 * }
 * ```
 *
 * - [read] si chiama fuori dal filo principale, prima della sorgente e del file; null: non c'è.
 * - [write] riceve le miniature **fatte dall'engine** leggendo il file (WebP con la trasparenza, PNG prima di Android 11),
 *   mai le icone di ripiego né quelle venute dalla sorgente (che le ha già). Si chiama dopo che la tessera le mostra, in
 *   sottofondo. [FluidThumbnailData.fillsFrame] è sempre detto: conviene tenerlo.
 * - Un'eccezione di tutte e due vale come «non c'è»: la tessera non resta mai vuota per la cache.
 * - Il tetto, la pulizia e lo svuotamento sono dell'app; la chiave ([FluidThumbnailKey]) ha già la revisione del file.
 */
interface FluidThumbnailCache {
  suspend fun read(key: FluidThumbnailKey): FluidThumbnailData?

  suspend fun write(key: FluidThumbnailKey, data: FluidThumbnailData)
}

/** Il provider dell'indirizzo, con la misura nelle due chiavi che i provider leggono. */
private suspend fun providerThumbnail(context: Context, file: FluidViewerFile, sizePx: Int): FluidThumbnailData? {
  if (file.uri.scheme != ContentResolver.SCHEME_CONTENT) return null
  val resolver = (context.applicationContext ?: context).contentResolver
  return withContext(Dispatchers.IO) {
    val signal = CancellationSignal()
    val job = currentCoroutineContext()[Job]
    val watch = job?.invokeOnCompletion { if (it != null) signal.cancel() }
    try {
      val side = sizePx.coerceAtLeast(1)
      val options = Bundle().apply {
        // ContentResolver.EXTRA_SIZE (Android 10) e DocumentsContract.EXTRA_THUMBNAIL_SIZE (prima): la stessa misura.
        putParcelable("android.content.extra.SIZE", Point(side, side))
        putParcelable("thumbnail_size", Point(side, side))
      }
      resolver.openTypedAssetFileDescriptor(file.uri, "image/*", options, signal)?.use { asset ->
        val declared = asset.declaredLength
        if (declared > FluidThumbnailData.MaxBytes) return@use null
        asset.createInputStream().use { readThumbnailBytes(it) }?.let { FluidThumbnailData(it) }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Un provider senza miniature (FileNotFound), un permesso che manca, un tipo che non sa dare: la fa l'engine.
      null
    } finally {
      watch?.dispose()
    }
  }
}

/** I byte di [input], al più [FluidThumbnailData.MaxBytes]: oltre, null (è il file intero, non una miniatura). */
internal suspend fun readThumbnailBytes(input: InputStream): ByteArray? {
  val out = ByteArrayOutputStream(64 * 1024)
  val buffer = ByteArray(32 * 1024)
  while (true) {
    currentCoroutineContext().ensureActive()
    val n = input.read(buffer)
    if (n < 0) break
    if (out.size() + n > FluidThumbnailData.MaxBytes) return null
    out.write(buffer, 0, n)
  }
  return out.toByteArray().takeIf { it.isNotEmpty() }
}

/**
 * La miniatura di [data] col lato lungo al più [edge]: si legge prima la misura, poi si decodifica a un passo di due
 * (al più il doppio di [edge]) e si rimpicciolisce. Mai più grande di com'è. Null se i byte non sono un'immagine.
 */
internal fun decodeThumbnailData(data: FluidThumbnailData, edge: Int, fillsByKind: Boolean): FluidFileThumbnail? {
  val bytes = data.bytes
  if (bytes.isEmpty() || bytes.size > FluidThumbnailData.MaxBytes || edge <= 0) return null
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
  val width = bounds.outWidth
  val height = bounds.outHeight
  if (width <= 0 || height <= 0) return null
  var sample = 1
  while (max(width, height) / (sample * 2) >= edge) sample *= 2
  val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
    inSampleSize = sample
    inPreferredConfig = Bitmap.Config.ARGB_8888
  }) ?: return null
  val long = max(decoded.width, decoded.height)
  val bitmap = if (long <= edge) decoded else {
    val scale = edge.toFloat() / long
    val scaled = Bitmap.createScaledBitmap(decoded, max(1, (decoded.width * scale).roundToInt()),
      max(1, (decoded.height * scale).roundToInt()), true)
    if (scaled !== decoded) decoded.recycle()
    scaled
  }
  return FluidFileThumbnail(bitmap.asImageBitmap(), data.fillsFrame ?: fillsByKind, isPlaceholder = false)
}

/** La miniatura [thumbnail] da scrivere nella cache dell'app: WebP con la trasparenza (Android 11+), altrimenti PNG. */
internal fun encodeThumbnail(thumbnail: FluidFileThumbnail): FluidThumbnailData? = try {
  val bitmap = thumbnail.image.asAndroidBitmap()
  val out = ByteArrayOutputStream(32 * 1024)
  val webp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 88, out)
  if (!webp) {
    out.reset()
    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) null
    else FluidThumbnailData(out.toByteArray(), thumbnail.fillsFrame)
  } else FluidThumbnailData(out.toByteArray(), thumbnail.fillsFrame)
} catch (_: RuntimeException) {
  null
}

/** Se un file di questo tipo riempie la tessera quando nessuno lo dice: le immagini e i video. */
internal fun fillsByKind(file: FluidViewerFile): Boolean {
  val preset = file.type.preset
  return preset == FluidViewerPreset.Image || preset == FluidViewerPreset.Video
}
