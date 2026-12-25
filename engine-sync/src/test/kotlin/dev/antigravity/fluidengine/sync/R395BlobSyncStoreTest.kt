package dev.antigravity.fluidengine.sync

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.5 · IA-1 · Il registro salvato come un blob non scrive quando non c'è niente di nuovo: leggere i luoghi non deve
 * riscrivere il file, perché un registro letto vuoto per sbaglio coprirebbe quello buono alla prima lettura.
 */
class R395BlobSyncStoreTest {
  private var blob: ByteArray? = null
  private var saves = 0
  private var broken = false

  private fun space(): SyncSpace {
    val store = BlobSyncStore(load = { if (broken) throw IOException("il disco non risponde") else blob }, save = { saves++; blob = it })
    return FluidSync(store, MemorySyncRelay(), AesTestSealer(), "dispositivo_a").space(SyncSpaceId("luoghi"))
  }

  @Test
  fun `leggere non scrive, cambiare si`() = runBlocking {
    val empty = space()
    empty.load()
    assertEquals("un registro nuovo solo letto non nasce sul disco", 0, saves)

    val id = empty.create { text("name", "Casa") }
    assertTrue(saves > 0)
    val before = saves
    val again = space()
    again.load()
    assertEquals("Casa", again.document(id)!!.text("name"))
    assertEquals("rileggere non riscrive", before, saves)
    again.edit(id) { text("name", "Casa nuova") }
    assertTrue(saves > before)
    assertEquals("Casa nuova", space().document(id)!!.text("name"))
  }

  @Test
  fun `una lettura fallita non si ricorda come vuota`() = runBlocking {
    val id = space().create { text("name", "Casa") }
    val before = saves
    val space = space()
    broken = true
    assertTrue(runCatching { space.load() }.exceptionOrNull() is IOException)
    broken = false
    space.load()
    assertEquals("Casa", space.document(id)!!.text("name"))
    assertEquals(before, saves)
  }
}
