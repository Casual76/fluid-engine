package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.people.PersonLockedException
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132c · Sol B7 · **Il recupero non butta l'unica copia buona**: il file dei gruppi si apre e si legge prima di buttare
 * le copie accanto (`.prima`, `.nuovo`). Un file che c'è ma è tronco o guasto va da parte (`.rotto-*`) e si riprende la
 * copia intera; con la persona chiusa l'errore sale senza toccare niente.
 */
class F8p132cArchivioTest {
  private val dir: File = Files.createTempDirectory("gruppi-archivio-c").toFile()
  private val file = File(dir, "gruppi.bin")
  private val old = File(dir, "gruppi.bin.prima")
  private val tmp = File(dir, "gruppi.bin.nuovo")
  private val vault = MemoryPersonVault()

  private fun archive(v: MemoryPersonVault = vault) = GroupArchive(file, v)

  private fun GroupArchive.has(group: String): Boolean = peek { it.get(group) != null }

  private fun broken(): List<File> = dir.listFiles { x -> x.name.startsWith("gruppi.bin.rotto-") }.orEmpty().toList()

  @Test
  fun `file tronco e copia di prima intera - il guasto va da parte e torna la copia di prima`() {
    archive().edit { it.add("gita") }
    val good = file.readBytes()
    // Lo scambio senza ATOMIC_MOVE: la copia di prima è intera, il file nuovo è rimasto a metà.
    old.writeBytes(good)
    val half = good.copyOf(good.size / 2)
    file.writeBytes(half)

    val again = archive()
    assertTrue("lo stato torna dalla copia di prima", again.has("gita"))
    assertArrayEquals("il file guasto resta com'era, da parte", half, broken().single().readBytes())
    assertArrayEquals(good, file.readBytes())
    assertFalse(old.exists())
    // E da qui si scrive come sempre.
    again.edit { it.add("altro") }
    assertTrue(archive().has("gita"))
    assertTrue(archive().has("altro"))
  }

  @Test
  fun `file guasto e copia nuova intera - torna la copia nuova`() {
    archive().edit { it.add("gita") }
    val good = file.readBytes()
    tmp.writeBytes(good)
    file.writeBytes(ByteArray(good.size) { 7 })

    val again = archive()
    assertTrue(again.has("gita"))
    assertEquals(1, broken().size)
    assertFalse(tmp.exists())
    assertArrayEquals(good, file.readBytes())
  }

  @Test
  fun `file intero - le copie accanto si buttano solo dopo averlo letto`() {
    archive().edit { it.add("gita") }
    old.writeBytes(file.readBytes())
    archive().edit { it.add("altro") }
    assertTrue(archive().has("altro"))
    assertFalse(old.exists())
    assertEquals(emptyList<File>(), broken())
  }

  @Test
  fun `file tronco e persona chiusa - l'errore sale e nessun file si muove`() {
    archive().edit { it.add("gita") }
    val good = file.readBytes()
    old.writeBytes(good)
    val half = good.copyOf(good.size / 2)
    file.writeBytes(half)
    val locked = MemoryPersonVault().also { it.allLocked = true }

    val err = runCatching { archive(locked).peek { it.get("gita") } }.exceptionOrNull()
    assertTrue(err is PersonLockedException)
    assertArrayEquals("il file resta dov'è", half, file.readBytes())
    assertArrayEquals("e la copia di prima pure", good, old.readBytes())
    assertEquals(emptyList<File>(), broken())
    // Sbloccata, la copia di prima torna.
    assertTrue(archive().has("gita"))
  }
}
