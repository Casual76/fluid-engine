package dev.antigravity.fluidengine.viewer

import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.36 · E-19 di Pampa Archive: l'elenco pubblico dei tipi che i preset di serie aprono ([FluidViewerType.builtinTypes])
 * e [FluidViewerType.of] dicono la stessa cosa, nei due versi. Ogni estensione e ogni MIME dell'elenco si aprono col loro
 * preset; nessun tipo che `of` apre da solo (per estensione o per MIME, su un campionario largo) manca dall'elenco; un
 * eseguibile non c'è mai. E la parte «builtin» di `engine-viewer/viewer-types.json`, quella che una build legge, è
 * l'elenco di adesso.
 */
class F8p36ViewerTypesTest {

  private val types = FluidViewerType.builtinTypes
  private val opened = types.map { it.preset }.toSet()

  @Test fun `l'elenco ha un gruppo per preset, con id stabili`() {
    assertEquals(listOf("image", "video", "audio", "pdf", "text"), types.map { it.id })
    assertEquals(listOf(FluidViewerPreset.Image, FluidViewerPreset.Video, FluidViewerPreset.Audio, FluidViewerPreset.Pages,
      FluidViewerPreset.Text), types.map { it.preset })
    for (type in types) {
      assertTrue("${type.id}: estensioni", type.extensions.isNotEmpty())
      assertTrue("${type.id}: MIME", type.mimeTypes.isNotEmpty())
      for (e in type.extensions) assertEquals("${type.id}: «$e» minuscola e senza punto", e.lowercase().removePrefix("."), e)
    }
    val all = types.flatMap { it.extensions }
    assertEquals("un'estensione sta in un gruppo solo", all.size, all.toSet().size)
  }

  @Test fun `ogni voce dell'elenco si apre col suo preset, come dice of`() {
    val wrong = ArrayList<String>()
    for (type in types) {
      for (e in type.extensions) {
        val resolved = FluidViewerType.of(null, "file.$e")
        if (resolved.preset != type.preset) wrong += ".$e → ${resolved.preset}, l'elenco dice ${type.preset}"
        if (resolved.executable) wrong += ".$e è un eseguibile"
      }
      for (m in type.mimeTypes) {
        val mime = if (m.endsWith("/*")) m.removeSuffix("*") + "x-prova-f8p36" else m
        val resolved = FluidViewerType.of(mime, "senza-estensione")
        if (resolved.preset != type.preset) wrong += "$m → ${resolved.preset}, l'elenco dice ${type.preset}"
      }
      for (m in type.excludedMimeTypes) {
        assertNotEquals("$m è un'eccezione di ${type.id}", type.preset, FluidViewerType.of(m, "senza-estensione").preset)
      }
      for (s in type.mimeSuffixes) {
        assertEquals("il suffisso $s", type.preset, FluidViewerType.of("application/x-prova$s", "senza-estensione").preset)
      }
    }
    assertTrue("L'elenco e FluidViewerType.of non sono d'accordo:\n" + wrong.joinToString("\n"), wrong.isEmpty())
  }

  @Test fun `niente di quello che of apre da solo manca dall'elenco`() {
    val missing = ArrayList<String>()
    for (e in ExtensionSample) {
      val preset = FluidViewerType.of(null, "file.$e").preset
      if (preset in opened && types.none { e in it.extensions && it.preset == preset }) missing += ".$e ($preset)"
    }
    for (m in MimeSample) {
      val preset = FluidViewerType.of(m, "senza-estensione").preset
      if (preset in opened && types.none { it.covers(m) && it.preset == preset }) missing += "$m ($preset)"
    }
    assertTrue("Si aprono ma l'elenco non li dice:\n" + missing.joinToString("\n"), missing.isEmpty())
  }

  @Test fun `un eseguibile non c'e' mai`() {
    for (type in types) for (e in type.extensions) {
      assertFalse(".$e", FluidFileKind.from(null, "file.$e") == FluidFileKind.Executable)
    }
    for (e in listOf("apk", "exe", "sh", "bat", "ps1", "msi", "jar", "dex")) {
      assertTrue(".$e fuori dall'elenco", types.none { e in it.extensions })
    }
  }

  @Test fun `la parte builtin di viewer-types json e' l'elenco di adesso`() {
    val module = File(System.getProperty("user.dir") ?: ".").canonicalFile
    val file = module.resolve("viewer-types.json")
    assertTrue("manca ${file.path}", file.isFile)
    val disk = file.readText().replace("\r\n", "\n")
    val expected = FluidViewerType.typesJson(emptyList())
    fun builtin(text: String) = text.substringAfter("\"builtin\": [").substringBefore("\n  ],")
    assertEquals("Rigenera engine-viewer/viewer-types.json (FLUID_VIEWER_TYPES_WRITE=1 con F8p36ViewerTypesJsonTest della galleria)",
      builtin(expected), builtin(disk))
    assertTrue(disk.contains("\"families\": ["))
  }

  private fun FluidViewerBuiltinType.covers(mime: String): Boolean =
    mime !in excludedMimeTypes && (mime in mimeTypes || mimeTypes.any { it.endsWith("/*") && mime.startsWith(it.removeSuffix("*")) } ||
      mimeSuffixes.any { mime.endsWith(it) })

  private companion object {
    // Un campionario largo, scritto a mano: estensioni comuni di ogni genere, anche quelle che vanno allo sconosciuto.
    val ExtensionSample = listOf(
      "jpg", "jpeg", "jpe", "jfif", "png", "apng", "gif", "webp", "bmp", "dib", "heic", "heif", "avif", "ico", "wbmp", "svg",
      "tif", "tiff", "psd", "raw", "dng", "cr2", "nef", "jxl", "mp4", "m4v", "mkv", "webm", "mov", "3gp", "3g2", "avi", "wmv",
      "flv", "ts", "mpg", "mpeg", "mp3", "m4a", "m4b", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "weba", "wma", "mid",
      "pdf", "txt", "text", "log", "md", "markdown", "json", "jsonc", "json5", "xml", "html", "htm", "css", "js", "kt", "kts",
      "java", "py", "c", "h", "cpp", "swift", "go", "rs", "rb", "php", "sql", "yaml", "yml", "toml", "ini", "csv", "tsv", "srt",
      "vtt", "diff", "patch", "tex", "gradle", "properties", "env", "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "ppt",
      "pptx", "odp", "epub", "mobi", "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "zst", "usdz", "glb", "gltf", "obj", "stl",
      "ttf", "otf", "woff", "woff2", "db", "sqlite", "bin", "eml", "ics", "vcf", "apk", "exe", "sh", "bat",
    )
    val MimeSample = listOf(
      "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif",
      "image/x-icon", "image/svg+xml", "image/tiff", "video/mp4", "video/webm", "video/quicktime", "video/x-matroska",
      "audio/mpeg", "audio/mp4", "audio/ogg", "audio/flac", "audio/wav", "application/pdf", "application/x-pdf", "text/plain",
      "text/html", "text/csv", "text/markdown", "text/x-kotlin", "text/rtf", "application/json", "application/xml",
      "application/javascript", "application/ld+json", "application/atom+xml", "application/x-yaml", "application/sql",
      "application/zip", "application/msword", "application/vnd.android.package-archive", "application/epub+zip",
    )
  }
}
