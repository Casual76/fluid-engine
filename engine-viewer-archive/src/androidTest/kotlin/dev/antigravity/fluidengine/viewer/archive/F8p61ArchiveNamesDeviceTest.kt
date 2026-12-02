package dev.antigravity.fluidengine.viewer.archive

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.Normalizer

/**
 * F8.61 · E-43 di Pampa Archive, con la libreria nativa vera: `archivi/cartelle-annidate-accentate.zip` (nomi UTF-8, bit
 * 11) e `.7z` (LZMA2, nomi UTF-16) del corpus dell'archivio davano «Archivio danneggiato» con 0 voci. Dentro: accenti,
 * giapponese, emoji fuori dal piano base, un nome in NFD (come i file del Mac) e otto livelli di cartelle. Le 23 voci
 * tornano tutte, coi nomi giusti (in NFC), e si estraggono.
 */
@RunWith(AndroidJUnit4::class)
class F8p61ArchiveNamesDeviceTest {
  private val instrumentation = InstrumentationRegistry.getInstrumentation()

  private val files = mapOf(
    "Città/Perché è così/Ünïcödé — prova/file più profondo.txt" to "Il file più in fondo.\n",
    "Città/Caffè & tè/menù.txt" to "Caffè, tè, cioccolata.\n",
    "Città/Àncora/Ò.txt" to "Nome di una lettera sola.\n",
    "Città/日本語のフォルダ/ファイル.txt" to "Nomi non latini.\n",
    "Città/emoji 📁/foto 🌅.txt" to "Emoji nel nome.\n",
    // Nell'archivio il nome è in NFD (la «a» e l'accento combinante): esce in NFC, come lo scrive una tastiera.
    "Mac/Città scritta in NFD.txt" to "Il nome usa la a più l'accento combinato, come i file del Mac.\n",
    "livello1/livello2/livello3/livello4/livello5/livello6/livello7/livello8/fondo.txt" to "Otto livelli di cartelle.\n",
  )

  @Test fun accented_japanese_emoji_and_nfd_names_list_and_extract_from_zip_and_7z() = runBlocking(Dispatchers.IO) {
    for ((name, format) in listOf("cartelle-annidate-accentate.zip" to ArchiveFormat.Zip,
      "cartelle-annidate-accentate.7z" to ArchiveFormat.SevenZip)) {
      fixture(name, format) { reader ->
        val index = reader.index(ArchiveEncoding.Cp437)
        assertNull("$name: nessun problema (era «danneggiato»)", index.problem)
        assertEquals("$name: le 23 voci (cartelle comprese)", 23, index.items.size)
        assertEquals("$name: nessuna voce nascosta", 0, index.hiddenPaths)
        val paths = index.files.map { it.path }.toSet()
        assertEquals("$name: i file coi loro nomi", files.keys, paths)
        for (path in paths) assertTrue("$name: $path è in NFC", Normalizer.isNormalized(path, Normalizer.Form.NFC))
        val folders = index.items.filter { it.kind == ArchiveKind.Folder }.map { it.path.trimEnd('/') }.toSet()
        assertTrue("$name: l'ottavo livello di cartelle ($folders)",
          "livello1/livello2/livello3/livello4/livello5/livello6/livello7/livello8" in folders)
        for (item in index.files) {
          val sink = ByteArrayOutputStream()
          reader.extract(listOf(item), ArchiveEncoding.Cp437, null) { _, write -> write(sink) }
          assertEquals("$name: il contenuto di ${item.path}", files[item.path], sink.toString(Charsets.UTF_8.name()))
        }
      }
    }
  }

  private suspend fun fixture(name: String, format: ArchiveFormat, action: suspend (NativeArchive) -> Unit) {
    val file = File.createTempFile("archive-", ".fixture", instrumentation.targetContext.cacheDir)
    try {
      instrumentation.context.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
      FluidViewerSource.of(file, name).use { source -> action(NativeArchive(source, format)) }
    } finally { file.delete() }
  }
}
