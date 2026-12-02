package dev.antigravity.fluidengine.viewer.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.61 · E-43 di Pampa Archive, la parte che si prova sul JVM (libarchive qui non si carica; la prova con la libreria
 * vera e i due archivi del corpus è `F8p61ArchiveNamesDeviceTest`):
 * - i nomi escono in NFC, anche quando arrivano in NFD (i file del Mac) da un decodificatore che non normalizza;
 * - l'avviso di libarchive su un nome che non si converte si riconosce, e non è un errore;
 * - un errore di lettura del file resta distinguibile da un archivio rotto.
 */
class F8p61ArchiveNamesTest {
  @Test fun `names come out in NFC, emoji and Japanese untouched`() {
    assertEquals("Mac/Città scritta in NFD.txt", archiveSafePath("Mac/Città scritta in NFD.txt"))
    assertEquals("Città/emoji 📁/foto 🌅.txt", archiveSafePath("Città/emoji 📁/foto 🌅.txt"))
    assertEquals("Città/日本語のフォルダ/ファイル.txt", archiveSafePath("Città/日本語のフォルダ/ファイル.txt"))
    val deep = (1..8).joinToString("/") { "livello$it" } + "/fondo.txt"
    assertEquals(deep, archiveSafePath(deep))
    // Un nome coi byte che non si leggono (il carattere sostitutivo) resta fuori, e si conta fra i nascosti.
    assertNull(archiveSafePath("Citt�/nota.txt"))
  }

  @Test fun `the name warning of libarchive is recognized, other messages are not`() {
    assertTrue(archiveNameWarning("Pathname cannot be converted from UTF-8 to current locale."))
    assertTrue(archiveNameWarning("Pathname cannot be converted from UTF-16LE to current locale."))
    assertTrue(archiveNameWarning("Linkname can't be converted from UTF-8 to current locale."))
    assertFalse(archiveNameWarning("Truncated ZIP file data"))
    assertFalse(archiveNameWarning("Damaged 7-Zip archive"))
    assertFalse(archiveNameWarning(null))
  }

  @Test fun `a read error is not a broken archive, a format error is`() {
    // EIO, EACCES, EBADF: il file non si legge.
    for (errno in listOf(5, 13, 9)) assertEquals("errno $errno", ArchiveProblem.Unreadable, archiveProblem(errno, "Error reading fd 42"))
    // ARCHIVE_ERRNO_FILE_FORMAT (EILSEQ), ARCHIVE_ERRNO_MISC, EINVAL: l'archivio è rotto.
    assertEquals(ArchiveProblem.Broken, archiveProblem(84, "Truncated ZIP file data"))
    assertEquals(ArchiveProblem.Broken, archiveProblem(-1, "Damaged 7-Zip archive"))
    assertEquals(ArchiveProblem.Broken, archiveProblem(22, "Invalid header"))
    assertEquals(ArchiveProblem.Broken, archiveProblem(12, "Can't allocate memory"))
    assertEquals(ArchiveProblem.Locked, archiveProblem(84, "Passphrase required for this entry"))
  }
}
