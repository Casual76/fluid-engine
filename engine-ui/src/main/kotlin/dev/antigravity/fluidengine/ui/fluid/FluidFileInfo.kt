package dev.antigravity.fluidengine.ui.fluid

import android.icu.text.RelativeDateTimeFormatter
import dev.antigravity.fluidengine.foundation.FluidByteStyle
import dev.antigravity.fluidengine.foundation.FluidFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.chrono.IsoChronology
import java.util.Locale

private val PlainTextExtensions = setOf("txt", "text", "log", "md")
private val CodeExtensions = setOf("json", "xml", "html", "css", "js", "ts", "kt", "java", "py", "c", "cpp", "yaml", "yml")
private val CodeMimeTypes = setOf(
  "application/json", "application/xml", "application/javascript", "application/typescript",
  "text/html", "text/xml", "text/css", "text/javascript", "text/typescript",
  "text/x-kotlin", "text/x-java-source", "text/x-python", "text/x-c", "text/x-c++",
  "text/yaml", "text/x-yaml",
)

private fun fileExtensionKey(fileName: String): String =
  fluidFileExtension(fileName).removePrefix(".").lowercase(Locale.ROOT)

private fun fileMimeKey(mimeType: String?): String =
  mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()

internal fun fluidFileIsCode(fileName: String, mimeType: String?): Boolean {
  val extension = fileExtensionKey(fileName)
  return extension in CodeExtensions || extension !in PlainTextExtensions && fileMimeKey(mimeType) in CodeMimeTypes
}

/** Categoria visiva generica; non certifica la sicurezza o il contenuto del file. */
enum class FluidFileKind {
  Image, Pdf, Document, Spreadsheet, Presentation, Archive, Audio, Video, Text, Executable, Other;

  companion object {
    /** L'ultima estensione prevale; un MIME eseguibile non viene mai declassato da un nome innocuo. */
    fun from(mimeType: String?, fileName: String): FluidFileKind {
      val extension = fileExtensionKey(fileName)
      val byExtension = when (extension) {
        "apk", "apks", "xapk", "aab", "exe", "msi", "com", "bat", "cmd", "ps1", "sh", "jar", "deb", "rpm", "dmg", "pkg", "appimage", "scr", "vbs", "lnk", "desktop", "app", "ipa", "appx", "msix", "msixbundle" -> Executable
        "jpg", "jpeg", "png", "gif", "webp", "heic", "avif", "svg", "bmp", "tiff" -> Image
        "pdf" -> Pdf
        "doc", "docx", "odt", "rtf" -> Document
        "xls", "xlsx", "ods", "csv" -> Spreadsheet
        "ppt", "pptx", "odp" -> Presentation
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> Archive
        "mp3", "wav", "ogg", "flac", "aac", "m4a", "opus" -> Audio
        "mp4", "mkv", "webm", "mov", "avi", "m4v" -> Video
        else -> if (extension in PlainTextExtensions || extension in CodeExtensions) Text else Other
      }
      val mime = fileMimeKey(mimeType)
      val byMime = when {
        mime in setOf("application/vnd.android.package-archive", "application/x-msdownload", "application/x-msdos-program", "application/x-dosexec", "application/x-executable", "application/x-sh", "application/x-shellscript", "text/x-shellscript", "application/x-powershell", "application/x-bat", "application/java-archive", "application/x-msi", "application/vnd.microsoft.portable-executable", "application/x-debian-package", "application/x-rpm", "application/x-apple-diskimage") -> Executable
        mime == "application/pdf" -> Pdf
        mime.startsWith("image/") -> Image
        mime.startsWith("audio/") -> Audio
        mime.startsWith("video/") -> Video
        "spreadsheet" in mime || "excel" in mime || mime == "text/csv" -> Spreadsheet
        "presentation" in mime || "powerpoint" in mime -> Presentation
        "wordprocessing" in mime || mime in setOf("application/msword", "application/rtf", "application/vnd.oasis.opendocument.text") -> Document
        mime in setOf("application/zip", "application/x-7z-compressed", "application/x-rar-compressed", "application/gzip", "application/x-tar", "application/vnd.rar") -> Archive
        mime.startsWith("text/") || mime in CodeMimeTypes -> Text
        else -> Other
      }
      return if (byExtension == Executable || byMime == Executable) Executable
      else if (byExtension != Other) byExtension else byMime
    }
  }
}

/**
 * Dimensione decimale (1000 byte = 1 KB), una cifra decimale al massimo; ignoto va rappresentato con null dal chiamante.
 * Usa [FluidFormat.bytes] con lo stile dei file: lo spazio unificatore tiene insieme numero e unità.
 */
fun fluidFormatFileSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
  require(bytes >= 0) { "La dimensione non puo essere negativa" }
  return FluidFormat.bytes(bytes, FluidByteStyle.File, locale)
}

/** The original and expanded sizes share a unit when both values use the same one. */
fun fluidFormatFileSizeRange(before: Long?, after: Long?, locale: Locale = Locale.getDefault()): String? {
  val a = before?.takeIf { it >= 0 }?.let { fluidFormatFileSize(it, locale) }
  val b = after?.takeIf { it >= 0 }?.let { fluidFormatFileSize(it, locale) }
  if (a == null || b == null) return a ?: b
  val first = if (a.substringAfterLast('\u00A0') == b.substringAfterLast('\u00A0')) a.substringBeforeLast('\u00A0') else a
  return "$first → $b"
}

/** A file timestamp in the user's time zone. The current day and its predecessor use the locale's relative names. */
fun fluidFormatFileDate(
  instant: Instant,
  locale: Locale = Locale.getDefault(),
  zone: ZoneId = ZoneId.systemDefault(),
  today: LocalDate = LocalDate.now(zone),
  includeTime: Boolean = false,
): String {
  val time = instant.atZone(zone)
  val direction = when (time.toLocalDate()) {
    today -> RelativeDateTimeFormatter.Direction.THIS
    today.minusDays(1) -> RelativeDateTimeFormatter.Direction.LAST
    else -> null
  }
  val date = direction?.let {
    RelativeDateTimeFormatter.getInstance(locale).format(it, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
  } ?: time.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
  if (!includeTime) return date
  val pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, locale)
  return "$date ${time.format(DateTimeFormatter.ofPattern(pattern.replace("HH", "H"), locale))}"
}

internal fun fluidFileExtension(name: String): String {
  val leaf = name.substringAfterLast('/').substringAfterLast('\\')
  val dot = leaf.lastIndexOf('.')
  return if (dot > 0 && dot < leaf.lastIndex) leaf.substring(dot) else ""
}

// Code point boundaries avoid producing half an emoji. The suffix is never sacrificed to a budget.
internal fun fluidTruncateFileName(name: String, maxCharacters: Int): String {
  val points = name.codePoints().toArray()
  if (points.size <= maxCharacters.coerceAtLeast(0)) return name
  val extension = fluidFileExtension(name)
  val suffixCount = extension.codePointCount(0, extension.length)
  val keep = (maxCharacters.coerceAtLeast(0) - suffixCount - 1).coerceAtLeast(0)
  return String(points, 0, keep.coerceAtMost(points.size - suffixCount)) + "…" + extension
}
