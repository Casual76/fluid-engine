package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132b · Sol M2, Neon M5 · **L'archivio dei gruppi non perde l'ultima copia**: lo scambio della copia nuova in un
 * colpo solo, il recupero di una scrittura caduta a metà (`.nuovo`, `.prima`) e il file che non si apre messo da parte
 * (`.rotto-*`) invece di essere scritto sopra con un archivio vuoto.
 */
class F8p132bArchivioTest {
  private val dir: File = Files.createTempDirectory("gruppi-archivio").toFile()
  private val file = File(dir, "gruppi.bin")
  private val vault = MemoryPersonVault()

  private fun archive(v: MemoryPersonVault = vault) = GroupArchive(file, v)

  private fun GroupArchive.has(group: String): Boolean = peek { it.get(group) != null }

  private fun broken(): List<File> = dir.listFiles { x -> x.name.startsWith("gruppi.bin.rotto-") }.orEmpty().toList()

  @Test
  fun `il file che non si apre va da parte com'è e non si scrive sopra`() {
    archive().edit { it.add("gita") }
    val bytes = file.readBytes()
    // Un'altra cassaforte (le chiavi del telefono cambiate): il file c'è ma non si apre.
    val other = archive(MemoryPersonVault())
    assertFalse(other.has("gita"))
    other.edit { it.add("nuovo") }
    val aside = broken().single()
    assertArrayEquals("la copia illeggibile resta intera", bytes, aside.readBytes())
    // Con la cassaforte giusta la copia messa da parte si apre ancora.
    Files.copy(aside.toPath(), File(dir, "ripresa.bin").toPath())
    assertTrue(GroupArchive(File(dir, "ripresa.bin"), vault).has("gita"))
  }

  @Test
  fun `una scrittura caduta prima dello scambio - al riavvio vale la copia nuova`() {
    archive().edit { it.add("gita") }
    // Lo scambio non è avvenuto: c'è solo la copia nuova intera.
    Files.move(file.toPath(), File(dir, "gruppi.bin.nuovo").toPath())
    val again = archive()
    assertTrue(again.has("gita"))
    assertTrue(file.exists())
    assertFalse(File(dir, "gruppi.bin.nuovo").exists())
    assertEquals(emptyList<File>(), broken())
  }

  @Test
  fun `copia nuova a metà e quella di prima - si riprende quella di prima`() {
    archive().edit { it.add("gita") }
    Files.move(file.toPath(), File(dir, "gruppi.bin.prima").toPath())
    File(dir, "gruppi.bin.nuovo").writeBytes(ByteArray(40) { 3 })
    val again = archive()
    assertTrue(again.has("gita"))
    assertFalse(File(dir, "gruppi.bin.nuovo").exists())
    assertFalse(File(dir, "gruppi.bin.prima").exists())
  }

  @Test
  fun `gli avanzi accanto a un file intero si buttano e il file resta`() {
    archive().edit { it.add("gita") }
    File(dir, "gruppi.bin.nuovo").writeBytes(ByteArray(40) { 3 })
    val again = archive()
    assertTrue(again.has("gita"))
    assertFalse(File(dir, "gruppi.bin.nuovo").exists())
    again.edit { it.add("altro") }
    assertTrue(archive().has("altro"))
    assertNull(dir.listFiles { x -> x.name.endsWith(".nuovo") || x.name.endsWith(".prima") }?.firstOrNull())
  }

  @Test
  fun `telefono bloccato - l'errore sale e il file non va da parte`() {
    archive().edit { it.add("gita") }
    val locked = MemoryPersonVault().also { it.allLocked = true }
    val err = runCatching { archive(locked).peek { it.get("gita") } }.exceptionOrNull()
    assertNotNull(err)
    assertTrue(err is PersonLockedException)
    assertTrue(file.exists())
    assertEquals(emptyList<File>(), broken())
  }
}
