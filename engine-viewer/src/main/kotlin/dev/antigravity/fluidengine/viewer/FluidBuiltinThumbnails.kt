package dev.antigravity.fluidengine.viewer

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.icons.AudioFile
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

// F6C.17 · Le miniature di engine-viewer di serie e il giro sui candidati del registro. Il registro le usa per
// `FluidViewerRegistry.thumbnail` (testo, codice, APK e le famiglie) e `FluidFileThumbnails` per tutto il resto
// (immagini, PDF, video, audio e l'icona del documento).

/** Quanti byte di un testo legge la miniatura: le prime righe stanno nei primi 16 KB. */
private const val ThumbnailTextBytes = 16 * 1024

/** Le righe più lunghe si tagliano: la miniatura ne mostra al più qualche decina di caratteri. */
private const val ThumbnailLineChars = 240

/**
 * La miniatura di [source] come la dà il registro: la famiglia che lo apre (nell'ordine dei candidati di F6C.8), poi il
 * preset di serie. [everything] falso tiene solo testo, codice e APK (le foto e i PDF sono dell'app, come in
 * `FluidViewerRegistry.thumbnail`); vero aggiunge immagini, PDF, video e audio. `null` se niente dà un'immagine. Non
 * chiude [source] e non lancia, se non per l'annullamento.
 */
internal suspend fun fluidThumbnailOf(
  context: Context,
  source: FluidViewerSource,
  sizePx: Int,
  options: FluidViewerOptions,
  everything: Boolean,
): FluidFileThumbnail? {
  val app = context.applicationContext ?: context
  val size = max(1, sizePx)
  val start = FluidViewerType.builtin(source.mimeType, source.name, null).type
  // Un eseguibile non arriva mai a una famiglia e non si apre: di un APK si legge solo l'icona, come fa il preset
  // sconosciuto per il suo avviso.
  if (start.executable) return if (fluidIsApk(source)) thumbnailSafely { apkThumbnail(app, source, size, options) } else null
  // R38 · E-136: le miniature seguono le famiglie ammesse dell'apertura, e la stessa regola sui byte.
  val families = fluidFamiliesFor(options)
  val needsHeader = start.preset == FluidViewerPreset.Unknown && start.mimeType == null
  val probe = FluidViewerProbe.read(source, families, always = needsHeader)
  val candidates = FluidViewerResolver.candidates(families, source.mimeType, source.name, probe.header, probe.entries,
    fromBytes = options.familiesFromBytes)

  for (candidate in candidates) {
    val made = thumbnailSafely {
      val family = candidate.family
      if (family != null) {
        val request = FluidViewerRequest(app, source, requireNotNull(candidate.familyType), options, null, null, null)
        family.thumbnail(request, size)?.let { FluidFileThumbnail.of(it, fillsByKind = candidate.type.fillsFrame) }
      } else {
        builtinThumbnail(app, source, candidate.type, size, everything)
      }
    }
    if (made != null) return made
  }
  // Un file senza nome né MIME che si legge come testo: come il preset di serie, che in fondo prova il testo.
  if (needsHeader && candidates.isEmpty()) {
    return thumbnailSafely { textThumbnail(source, FluidViewerType(FluidViewerPreset.Text, FluidFileKind.Text, null, null), size) }
  }
  return null
}

/** L'icona del documento con l'estensione di [name], come File: il ripiego di ogni miniatura. */
internal fun fluidPlaceholderThumbnail(name: String, sizePx: Int): FluidFileThumbnail {
  val leaf = name.substringAfterLast('/').substringAfterLast('\\')
  val extension = if (leaf.lastIndexOf('.') > 0) leaf.substringAfterLast('.') else ""
  return FluidFileThumbnail.of(FluidThumbnailPainter.documentIcon(extension, sizePx), fillsByKind = false)
}

internal fun fluidIsApk(source: FluidViewerSource): Boolean =
  source.name.lowercase(Locale.ROOT).endsWith(".apk") ||
    FluidViewerType.normalizeMime(source.mimeType) == "application/vnd.android.package-archive"

private val FluidViewerType.fillsFrame: Boolean
  get() = preset == FluidViewerPreset.Image || preset == FluidViewerPreset.Video

private suspend fun thumbnailSafely(block: suspend () -> FluidFileThumbnail?): FluidFileThumbnail? = try {
  block()
} catch (e: CancellationException) {
  throw e
} catch (_: Exception) {
  null
} catch (_: LinkageError) {
  // La libreria nativa di una famiglia non si carica su questo dispositivo: niente miniatura da lei.
  null
} catch (_: OutOfMemoryError) {
  null
} catch (_: StackOverflowError) {
  null
}

private suspend fun builtinThumbnail(
  context: Context,
  source: FluidViewerSource,
  type: FluidViewerType,
  size: Int,
  everything: Boolean,
): FluidFileThumbnail? = when (type.preset) {
  FluidViewerPreset.Text -> textThumbnail(source, type, size)
  FluidViewerPreset.Image -> if (everything) imageThumbnail(source, size) else null
  FluidViewerPreset.Pages -> if (everything) pdfThumbnail(source, size) else null
  FluidViewerPreset.Video -> if (everything) videoThumbnail(source, size) else null
  FluidViewerPreset.Audio -> if (everything) audioThumbnail(source, size) else null
  else -> null
}

/**
 * Le prime righe di un testo su un foglio: il codice (con una lingua riconosciuta) a spaziatura fissa coi colori di
 * Xcode, senza a capo; il testo semplice come prosa che va a capo. Un file che non è testo non ha miniatura.
 */
private suspend fun textThumbnail(source: FluidViewerSource, type: FluidViewerType, size: Int): FluidFileThumbnail? {
  val document = withContext(Dispatchers.IO) {
    source.open().use { input ->
      FluidTextDecoder.read(input, source.name, source.mimeType, source.sizeBytes, ThumbnailTextBytes, ThumbnailLineChars,
        language = type.language ?: FluidSyntax.languageFor(source.name, source.mimeType))
    }
  } ?: return null
  val language = document.language
  val image = if (language == null) {
    FluidThumbnailPainter.prosePage(document.lines.take(48).joinToString("\n"), size)
  } else {
    FluidThumbnailPainter.codePage(document.lines.take(FluidThumbnailPainter.CodeLinesPerPage + 1),
      FluidSyntax.highlighter(language), size)
  }
  return FluidFileThumbnail.of(image, fillsByKind = false)
}

/** Un'immagine ridotta al lato [size], col suo orientamento EXIF. */
private suspend fun imageThumbnail(source: FluidViewerSource, size: Int): FluidFileThumbnail? = withContext(Dispatchers.IO) {
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  source.open().use { BitmapFactory.decodeStream(it, null, bounds) }
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
  var sample = 1
  while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
  val decoded = source.open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    ?: return@withContext null
  val degrees = try {
    when (source.open().use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }) {
      android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90
      android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180
      android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270
      else -> 0
    }
  } catch (_: Exception) {
    0
  }
  FluidFileThumbnail.of(FluidThumbnailPainter.picture(fit(decoded, size, degrees)), fillsByKind = true)
}

/** La prima pagina di un PDF, su carta bianca. */
private suspend fun pdfThumbnail(source: FluidViewerSource, size: Int): FluidFileThumbnail? {
  val memory = ViewerMemory.get()
  return memory.pdf.run(kotlinx.coroutines.currentCoroutineContext()[OptionalViewerWork] != null) {
    source.seekable().use { descriptor ->
      PdfRendererBackend(descriptor).use { document ->
        if (document.pageCount <= 0) return@run null
        val page = document.pageSize(0)
        val scale = size.toFloat() / max(page.width, page.height).coerceAtLeast(1)
        val target = IntSize(max(1, (page.width * scale).roundToInt()), max(1, (page.height * scale).roundToInt()))
        val bitmap = document.render(0, target).asAndroidBitmap()
        FluidFileThumbnail.of(FluidThumbnailPainter.tag(bitmap, fills = false, placeholder = false), fillsByKind = false)
      }
    }
  }
}

/** Un fotogramma del video a un secondo (o al primo), ridotto. */
private suspend fun videoThumbnail(source: FluidViewerSource, size: Int): FluidFileThumbnail? = withContext(Dispatchers.IO) {
  source.seekable().use { descriptor ->
    val retriever = MediaMetadataRetriever()
    try {
      retriever.setDataSource(descriptor.fileDescriptor)
      val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return@withContext null
      val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return@withContext null
      if (w <= 0 || h <= 0) return@withContext null
      val scale = minOf(1.0, size.toDouble() / max(w, h))
      val frame = if (Build.VERSION.SDK_INT >= 27) {
        retriever.getScaledFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
          (w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
      } else if (max(w, h) <= size) retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
      else null
      if (frame == null) return@withContext null
      FluidFileThumbnail.of(FluidThumbnailPainter.picture(fit(frame, size, 0)), fillsByKind = true)
    } finally {
      retriever.release()
    }
  }
}

/** La copertina di un audio; senza, il simbolo dell'audio nella tinta dell'app (dice il tipo, non il contenuto). */
private suspend fun audioThumbnail(source: FluidViewerSource, size: Int): FluidFileThumbnail? {
  val memory = ViewerMemory.get()
  val picture = withContext(Dispatchers.IO) {
    source.seekable().use { descriptor ->
      // embeddedPicture restituisce tutto il payload insieme. statSize è un limite superiore letto dal file aperto.
      val length = descriptor.statSize.takeIf { it > 0 } ?: return@withContext null
      val pending = memory.reserve(dev.antigravity.fluidengine.foundation.memory.FluidMemoryCategory.THUMBNAILS, length, true)
        ?: return@withContext null
      pending.use {
        val retriever = MediaMetadataRetriever()
        val cover = try {
          retriever.setDataSource(descriptor.fileDescriptor)
          retriever.embeddedPicture
        } finally { retriever.release() } ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(cover, 0, cover.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight).toLong() / sample / 2 >= size) sample *= 2
        BitmapFactory.decodeByteArray(cover, 0, cover.size, BitmapFactory.Options().apply { inSampleSize = sample })
      }
    }
  }
  if (picture != null) return FluidFileThumbnail.of(FluidThumbnailPainter.picture(fit(picture, size, 0)), fillsByKind = true)
  val extension = source.name.substringAfterLast('.', "")
  return FluidFileThumbnail.of(FluidThumbnailPainter.kindSymbol(FluidIcons.AudioFile, extension, size,
    FluidThumbnailLook.current(), placeholder = true), fillsByKind = false)
}

/**
 * L'icona di un APK, letta dal pacchetto come fa il preset sconosciuto per il suo avviso, con un alone del suo colore
 * (§5.1, «l'eseguibile con l'icona e l'alone»). Il pacchetto non si installa e non si esegue.
 */
private suspend fun apkThumbnail(context: Context, source: FluidViewerSource, size: Int, options: FluidViewerOptions): FluidFileThumbnail? {
  val glyph = fluidApkIcon(context, source, (size * .56f).roundToInt(), options.sourceMaxCopyBytes) ?: return null
  val halo = averageColor(glyph)
  val image = FluidThumbnailPainter.symbol(size) { canvas, side ->
    val edge = glyph.width.toFloat()
    val left = (side - edge) / 2f
    val top = (side - edge) / 2f
    canvas.drawCircle(side / 2f, side / 2f, side * 0.48f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
      shader = RadialGradient(side / 2f, side / 2f, side * 0.48f,
        intArrayOf(Color.argb(110, Color.red(halo), Color.green(halo), Color.blue(halo)), Color.TRANSPARENT),
        floatArrayOf(0.35f, 1f), Shader.TileMode.CLAMP)
    })
    canvas.drawBitmap(glyph, null, RectF(left, top, left + edge, top + edge), Paint(Paint.FILTER_BITMAP_FLAG))
  }
  return FluidFileThumbnail.of(image, fillsByKind = false)
}

/**
 * Read the actual declared application icon. The page and the thumbnail supply their own shape and halo.
 *
 * F8.38 · `PackageManager` legge un APK solo da un percorso. Un file dell'app si legge dal suo. Un'altra sorgente dal
 * percorso del suo descrittore **aperto per tutta la lettura** (`/proc/self/fd/N`): se Android non lo riapre (un
 * descrittore proxy del NAS o della cassaforte, un provider che non dà il permesso sul percorso), da una copia privata
 * in `cacheDir/fluid-viewer`, entro [maxCopyBytes] e al più [ApkIconCopyBytes], cancellata appena letta l'icona. Con
 * [maxCopyBytes] 0 (la cassaforte, `FluidViewerOptions(sourceMaxCopyBytes = 0)`) mai una copia: niente icona.
 */
internal suspend fun fluidApkIcon(context: Context, source: FluidViewerSource, size: Int, maxCopyBytes: Long = 0): Bitmap? =
  withContext(Dispatchers.IO) {
    val direct = when (source) {
      is FluidViewerFileSource -> source.file.takeIf { it.isFile }?.path
      is FluidViewerUriSource -> source.uri.takeIf { it.scheme == "file" }?.path?.takeIf { File(it).isFile }
      else -> null
    }
    if (direct != null) return@withContext apkIcon(context, direct, size)
    source.seekable().use { descriptor ->
      val path = "/proc/self/fd/${descriptor.fd}"
      // Android riapre il percorso? Se sì l'icona si legge da lì, col descrittore ancora aperto; se no si copia.
      val readable = try { File(path).inputStream().use { it.read() }; true } catch (_: java.io.IOException) { false } catch (_: SecurityException) { false }
      if (readable) return@withContext apkIcon(context, path, size)
    }
    val budget = minOf(maxCopyBytes, ApkIconCopyBytes)
    if (budget <= 0L) return@withContext null
    FluidSeekableCopy(File(context.cacheDir, "fluid-viewer"), budget, source.name) { source.open() }.use { copy ->
      val file = try { copy.file() } catch (_: FluidViewerException) { return@withContext null }
      apkIcon(context, file.path, size)
    }
  }

/** F8.38 · La copia privata di un APK per leggerne l'icona: al più 200 MB, a occhio (30/11/2026). */
internal const val ApkIconCopyBytes: Long = 200L * 1024 * 1024

private fun apkIcon(context: Context, path: String, size: Int): Bitmap? {
  val pm = context.packageManager
  val info = pm.getPackageArchiveInfo(path, PackageManager.GET_META_DATA) ?: return null
  val application = info.applicationInfo ?: return null
  application.sourceDir = path
  application.publicSourceDir = path
  if (application.icon == 0) return null
  val icon = pm.getDrawable(application.packageName, application.icon, application) ?: return null
  val edge = size.coerceIn(1, FluidThumbnailPainter.MaxSizePx)
  return Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888).also { bitmap ->
    icon.setBounds(0, 0, edge, edge)
    icon.draw(Canvas(bitmap))
  }
}

/** Il colore medio dei pixel visibili di [bitmap], su una griglia rada. */
private fun averageColor(bitmap: Bitmap): Int {
  var r = 0L
  var g = 0L
  var b = 0L
  var n = 0L
  val step = max(1, bitmap.width / 24)
  for (y in 0 until bitmap.height step step) for (x in 0 until bitmap.width step step) {
    val c = bitmap.getPixel(x, y)
    if (Color.alpha(c) < 128) continue
    r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
  }
  if (n == 0L) return Color.GRAY
  return Color.rgb((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}

/** [bitmap] girato di [degrees] e ridotto perché il lato lungo stia in [size]. */
private fun fit(bitmap: Bitmap, size: Int, degrees: Int): Bitmap {
  val scale = minOf(1f, size.toFloat() / max(bitmap.width, bitmap.height))
  if (scale >= 1f && degrees == 0) return bitmap
  val matrix = Matrix().apply {
    postScale(scale, scale)
    if (degrees != 0) postRotate(degrees.toFloat())
  }
  return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
    if (it !== bitmap) bitmap.recycle() // bitmap locale, ancora prima della pubblicazione
  }
}
