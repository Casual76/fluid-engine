package dev.antigravity.fluidengine.feedback

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.antigravity.fluidengine.diagnostics.FluidPrivacyScrubber
import dev.antigravity.fluidengine.diagnostics.FluidReportSectionResult
import dev.antigravity.fluidengine.diagnostics.FluidReportSectionStatus
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareFiles
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Il file di una segnalazione (F8.24b, scelta di Alessio): **uno ZIP** da mandare su WhatsApp come documento, col foglio
 * Condividi dell'engine. Dentro, nell'ordine:
 * - `LEGGIMI.txt`, il primo, da leggere senza programmi: la frase, l'app e il telefono, le funzioni in prova, gli ultimi
 *   arresti, i ringraziamenti, e cosa c'è negli altri file;
 * - `segnalazione.json`, gli stessi dati per i programmi (lo schema [JsonSchema]);
 * - `screenshot.png`, lo screenshot segnato, se c'è e se è acceso;
 * - `registro.txt`, gli ultimi eventi dell'app, se acceso;
 * - `sezione-<chiave>.txt` (F8.94), un file per ogni sezione di testo dell'app accesa.
 *
 * I dati personali sono tolti **prima di entrare nello ZIP**: il registro e gli arresti escono già puliti da
 * [FluidFeedbackInfo.collect], e la frase e il nome passano qui da [FluidPrivacyScrubber]. Le parti spente non ci sono, in
 * nessun file.
 */
object FluidFeedbackFile {
  /** Il tipo dello ZIP: WhatsApp lo manda come documento. */
  const val MimeType: String = "application/zip"

  /** La versione di `segnalazione.json`. */
  const val JsonSchema: Int = 1

  /** I nomi dei file dentro lo ZIP. */
  object Names {
    const val Readme: String = "LEGGIMI.txt"
    const val Json: String = "segnalazione.json"
    const val Screenshot: String = "screenshot.png"
    const val Log: String = "registro.txt"

    /** F8.94 · Il file della sezione dell'app [key]. */
    fun appSection(key: String): String = "sezione-$key.txt"
  }

  /**
   * I file dello ZIP, nell'ordine in cui entrano (`LEGGIMI.txt` per primo), ognuno coi suoi byte. Puro: lo provano i test
   * senza scrivere niente. [screenshot] sono i byte del PNG segnato (nulla per nessuno).
   */
  fun entries(
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    screenshot: ByteArray?,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
    locale: Locale = labels.locale ?: FluidLanguage.current.formatLocale(Locale.getDefault()),
  ): List<Pair<String, ByteArray>> {
    val withShot = screenshot != null && draft.includeScreenshot
    val withLog = draft.includeLog && info.log.isNotEmpty()
    val out = ArrayList<Pair<String, ByteArray>>()
    out += Names.Readme to readme(draft, info, labels, locale, withShot, withLog).toByteArray(Charsets.UTF_8)
    out += Names.Json to json(draft, info, withShot).toByteArray(Charsets.UTF_8)
    if (withShot) out += Names.Screenshot to screenshot!!
    if (withLog) out += Names.Log to (info.log.joinToString("\r\n") + "\r\n").toByteArray(Charsets.UTF_8)
    for (section in sections(draft, info)) {
      val text = section.note(labels).replace("\n", "\r\n") + "\r\n"
      out += Names.appSection(section.key) to text.toByteArray(Charsets.UTF_8)
    }
    return out
  }

  /**
   * F8.94 · Le sezioni dell'app che entrano nello ZIP: quelle accese e già chieste. [entries] non chiama nessuna funzione:
   * lo fa prima [FluidFeedbackInfo.collectAppSections] ([writeToFile] da sé).
   */
  private fun sections(draft: FluidFeedbackDraft, info: FluidFeedbackInfo): List<FluidReportSectionResult> =
    info.appSections.filter { draft.includesSection(it.key) && it.status != FluidReportSectionStatus.Pending }

  /**
   * Il testo di `LEGGIMI.txt`, coi fine riga di Windows (si apre bene anche nel Blocco note). F8.53: di serie le parole
   * e la Locale della data sono quelle della lingua del processo (su un telefono francese parole e mesi inglesi). F8.98: con
   * le parole dell'app la Locale è la loro ([FluidFeedbackLabels.locale]).
   */
  fun readme(
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
    locale: Locale = labels.locale ?: FluidLanguage.current.formatLocale(Locale.getDefault()),
    withScreenshot: Boolean = draft.attachedScreenshot != null,
    withLog: Boolean = draft.includeLog && info.log.isNotEmpty(),
  ): String {
    val created = DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT, locale).format(Date(info.createdAtMillis))
    val lines = ArrayList<String>()
    // R3 · Con «L'app e il telefono» spento resta solo il nome dell'app (di che app è la segnalazione), senza versione.
    lines += "${labels.fileTitle} · ${info.appName}" + if (draft.includeDevice) " ${info.appVersion}" else ""
    lines += created
    lines += ""
    lines += feedbackCaps(labels.whatsWrong, locale)
    lines += FluidPrivacyScrubber.scrub(draft.description.trim()).ifBlank { labels.noDescription }
    if (draft.includeDevice) {
      lines += ""
      lines += feedbackCaps(labels.where, locale)
      info.deviceRows(labels).forEach { (label, value) -> lines += "$label: $value" }
    }
    if (draft.includeExperiments && info.experiments.isNotEmpty()) {
      lines += ""
      lines += feedbackCaps(labels.experiments, locale)
      info.experimentLines().forEach { lines += "- $it" }
    }
    if (draft.includeCrashes && info.crashes.isNotEmpty()) {
      lines += ""
      lines += feedbackCaps(labels.crashes, locale)
      info.crashes.forEach { lines += "- $it" }
    }
    val credit = FluidPrivacyScrubber.scrub(draft.credit.trim())
    if (credit.isNotBlank()) {
      lines += ""
      lines += labels.fileCredit(credit)
    }
    lines += ""
    lines += feedbackCaps(labels.readmeContents, locale)
    lines += labels.readmeJson(Names.Json)
    if (withScreenshot) lines += labels.readmeScreenshot(Names.Screenshot)
    if (withLog) lines += labels.readmeLog(Names.Log, info.log.size)
    sections(draft, info).forEach { lines += labels.readmeAppSection(Names.appSection(it.key), it.title) }
    lines += ""
    lines += labels.readmePrivacy
    return lines.joinToString("\r\n") + "\r\n"
  }

  /**
   * Il testo di `segnalazione.json`: gli stessi dati di `LEGGIMI.txt`, per i programmi. Le parti spente non ci sono:
   * con «L'app e il telefono» spento `app` ha solo `name` (R3).
   */
  fun json(draft: FluidFeedbackDraft, info: FluidFeedbackInfo, withScreenshot: Boolean): String = buildJsonObject {
    put("schema", JsonSchema)
    put("createdAt", info.createdAtMillis)
    putJsonObject("app") {
      put("name", info.appName)
      if (draft.includeDevice) {
        put("id", info.appId)
        put("version", info.appVersion)
        put("code", info.versionCode)
        put("build", info.buildType)
        put("engine", info.engineVersion)
      }
    }
    put("description", FluidPrivacyScrubber.scrub(draft.description.trim()))
    if (draft.includeDevice) {
      putJsonObject("device") {
        put("phone", info.device)
        put("android", info.android)
        put("language", info.language)
        put("screen", info.screen)
        put("appearance", info.appearance)
      }
    }
    if (draft.includeExperiments) put("experiments", JsonArray(info.experiments.map { JsonPrimitive(it) }))
    // F8.98 · Le chiavi stabili, accanto ai nomi: i nomi cambiano con la lingua di chi segnala.
    if (draft.includeExperiments && info.experimentKeys.isNotEmpty()) {
      put("experimentKeys", JsonArray(info.experimentKeys.map { JsonPrimitive(it) }))
    }
    if (draft.includeCrashes) put("crashes", JsonArray(info.crashes.map { JsonPrimitive(it) }))
    if (draft.includeLog) put("log", JsonArray(info.log.map { JsonPrimitive(it) }))
    val appSections = sections(draft, info)
    if (appSections.isNotEmpty()) {
      put(
        "appSections",
        JsonArray(
          appSections.map { section ->
            buildJsonObject {
              put("key", section.key)
              put("title", section.title)
              put("status", section.status.wire)
              if (section.hasText) put("text", section.text)
              section.error?.let { put("error", it) }
            }
          },
        ),
      )
    }
    put("screenshot", if (withScreenshot) JsonPrimitive(Names.Screenshot) else JsonNull)
    FluidPrivacyScrubber.scrub(draft.credit.trim()).takeIf { it.isNotBlank() }?.let { put("credit", it) }
  }.toString()

  /**
   * Scrive lo ZIP con [entries] in [out]. Le voci hanno l'ora della segnalazione ([timeMillis]): lo stesso ZIP due volte
   * ha gli stessi byte. Da un filo in sottofondo.
   */
  fun writeZip(out: OutputStream, entries: List<Pair<String, ByteArray>>, timeMillis: Long) {
    writeZip(out, entries, timeMillis) {}
  }

  internal fun writeZip(
    out: OutputStream,
    entries: List<Pair<String, ByteArray>>,
    timeMillis: Long,
    checkActive: () -> Unit,
  ) {
    ZipOutputStream(out).use { zip ->
      for ((name, bytes) in entries) {
        checkActive()
        val entry = ZipEntry(name)
        entry.time = timeMillis
        zip.putNextEntry(entry)
        zip.write(bytes)
        zip.closeEntry()
        checkActive()
      }
    }
  }

  /**
   * Lo ZIP della segnalazione in un file nuovo della cartella delle uscite di engine-ui (quella del foglio Condividi), col
   * nome chiaro `Segnalazione-<app>-<AAAAMMGG-hhmm>.zip`. Legge lo screenshot segnato dal suo file. Su `Dispatchers.IO`.
   * F8.94 · È un invio: le sezioni dell'app non ancora chieste si chiedono qui ([FluidFeedbackInfo.collectAppSections]).
   * FW-03 · Controlla la cancellazione prima e durante la scrittura: se annullato, elimina il file parziale e rilancia
   * [CancellationException].
   */
  suspend fun writeToFile(
    context: Context,
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.of(context)),
    locale: Locale = labels.locale ?: FluidLanguage.of(context).formatLocale(Locale.getDefault()),
  ): File = withContext(Dispatchers.IO) {
    coroutineContext.ensureActive()
    val ready = info.collectAppSections(draft, labels)
    coroutineContext.ensureActive()
    val shot = draft.attachedScreenshot?.readBytes()
    coroutineContext.ensureActive()
    val zipEntries = entries(draft, ready, shot, labels, locale)
    coroutineContext.ensureActive()
    val file = FluidShareFiles.newFile(context, FluidFeedbackText.fileName(ready, "zip"))
    try {
      file.outputStream().buffered().use { out ->
        writeZip(out, zipEntries, ready.createdAtMillis) { coroutineContext.ensureActive() }
      }
      coroutineContext.ensureActive()
      file
    } catch (e: Throwable) {
      runCatching { file.delete() }
      throw e
    }
  }

  /** Lo screenshot di [file] per la miniatura del foglio, ridotto a [maxSide] pixel. Da un filo in sottofondo. */
  fun loadScreenshot(file: File, maxSide: Int = 1600): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    decode(file, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val bitmap = decode(file, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    return bitmap.asImageBitmap()
  }

  /**
   * R7 · Il PNG si legge con un flusso nostro, chiuso appena letto, e non con `BitmapFactory.decodeFile`: la miniatura non
   * tiene aperto il file, che si cancella subito quando «Segna» o «Togli» lo sostituiscono (lo scanner fa lo stesso dal
   * R4). Sul telefono `decodeFile` lo chiude da sé; in Robolectric il suo descrittore resta aperto fino al prossimo giro
   * del garbage collector, e su Windows un file aperto non si cancella.
   */
  private fun decode(file: File, options: BitmapFactory.Options): Bitmap? =
    runCatching { file.inputStream().buffered().use { BitmapFactory.decodeStream(it, null, options) } }.getOrNull()

  /**
   * Copia lo screenshot nella cartella Download del telefono col nome [name], per allegarlo alla issue di GitHub dal
   * browser. Android 10+, senza permessi (MediaStore). Torna l'Uri, o nulla sui telefoni più vecchi.
   */
  suspend fun saveToDownloads(context: Context, file: File, name: String): Uri? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < 29) return@withContext null
    coroutineContext.ensureActive()
    val resolver = context.contentResolver
    val values = ContentValues().apply {
      put(MediaStore.MediaColumns.DISPLAY_NAME, name)
      put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
      put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
      put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
    try {
      coroutineContext.ensureActive()
      val outStream = resolver.openOutputStream(uri) ?: throw IOException("Download non scrivibile")
      outStream.use { out ->
        file.inputStream().use { input ->
          val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
          while (true) {
            coroutineContext.ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
          }
        }
      }
      coroutineContext.ensureActive()
      resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
      uri
    } catch (e: CancellationException) {
      runCatching { resolver.delete(uri, null, null) }
      throw e
    } catch (_: Exception) {
      runCatching { resolver.delete(uri, null, null) }
      null
    }
  }

  /** La cartella dei file di lavoro delle segnalazioni, nella cache dell'app (Android la svuota se serve spazio). */
  fun workDir(context: Context): File = File(context.cacheDir, WorkDirName).apply { mkdirs() }

  private const val WorkDirName = "fluid-feedback"

  /**
   * R3 · Quando questo processo ha toccato per la prima volta la cartella di lavoro: ogni file che ci scrive nasce dopo
   * ([workDir] passa da qui), quindi uno più vecchio è di un processo di prima.
   */
  private val processStartMillis = System.currentTimeMillis()

  /** R4 · La cartella di lavoro è quella della cache dell'app, anche se un'altra cartella ha lo stesso nome. */
  internal fun deleteWorkFile(file: File, cacheDir: File, keep: File? = null) {
    runCatching {
      val root = File(cacheDir.canonicalFile, WorkDirName)
      if (file.parentFile?.canonicalFile != root) return@runCatching
      val candidate = file.canonicalFile
      if (candidate.parentFile == root && candidate != keep?.canonicalFile && file.isFile) {
        file.delete()
      }
    }
  }

  /**
   * R3 · Cancella i file di lavoro di un processo di prima: uno screenshot scritto e poi rimasto lì perché il processo
   * è stato ucciso prima che la bozza partisse o si dimenticasse. Quelli di questo processo restano (una bozza aperta
   * li usa). Da un filo in sottofondo. R5 · [keep] resta anche se è di prima: è lo screenshot della bozza tornata dal
   * `Bundle` dopo un processo ripreso.
   */
  internal fun deleteOrphanWorkFiles(context: Context, keep: File? = null) {
    val cacheDir = context.cacheDir
    for (file in File(cacheDir, WorkDirName).listFiles().orEmpty()) {
      if (file.isFile && file.lastModified() < processStartMillis) deleteWorkFile(file, cacheDir, keep)
    }
  }
}

/**
 * Lo screenshot di una finestra dell'app (F8.24): `PixelCopy` di ciò che la finestra mostra, con il vetro e tutto,
 * senza permessi e senza vedere le altre app. Android 8+.
 */
object FluidFeedbackCapture {
  /** Copia i pixel della finestra di [activity] in una bitmap. Dal thread principale; la copia la fa il sistema. */
  suspend fun window(activity: Activity): Bitmap {
    val window = activity.window ?: throw IOException("Nessuna finestra")
    val view = window.decorView
    if (view.width <= 0 || view.height <= 0) throw IOException("Finestra senza misura")
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    return suspendCancellableCoroutine { continuation ->
      PixelCopy.request(window, bitmap, { result ->
        if (result == PixelCopy.SUCCESS) continuation.resume(bitmap) else continuation.resumeWithException(IOException("PixelCopy: $result"))
      }, Handler(Looper.getMainLooper()))
    }
  }

  /** Scrive [bitmap] in PNG in [file]. Da un filo in sottofondo. */
  fun writePng(bitmap: Bitmap, file: File) {
    file.parentFile?.mkdirs()
    file.outputStream().buffered().use { out ->
      if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("PNG non scritto")
    }
  }
}
