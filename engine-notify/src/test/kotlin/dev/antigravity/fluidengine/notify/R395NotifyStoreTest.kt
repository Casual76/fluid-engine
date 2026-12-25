package dev.antigravity.fluidengine.notify

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39.5 · IA-1 · I promemoria in programma stanno in un file solo. Se all'avvio il disco non risponde per un istante la
 * memoria sembrava vuota, e la prima scrittura toglieva tutti i promemoria. Qui il file c'è e il disco non sa dirlo: al suo
 * posto, per la durata di un blocco, c'è un collegamento che gira su sé stesso (`ELOOP`).
 */
class R395NotifyStoreTest {
  private val dir: File = Files.createTempDirectory("notify-ia1").toFile()
  private val file = File(dir, "fluid_notify.json")
  private val good =
    """{"v":1,"reminders":[{"id":"buono","at":4102444800000,"content":{"title":"Buono","actions":[]},"exact":true,"alarm":false}]}"""

  private fun ids(f: File) = FluidNotifyCodec.decode(f.readText()).reminders.map { it.id }

  @Test
  fun `un disco che non risponde all'avvio non cancella i promemoria`() {
    file.writeText(good)
    val kept = File(dir, "tenuto")
    Files.move(file.toPath(), kept.toPath())
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    val store = FluidNotifyStore(file)
    assertTrue("adesso non si sa", store.read().reminders.isEmpty())
    Files.delete(file.toPath())
    Files.move(kept.toPath(), file.toPath())

    // Il disco risponde di nuovo: il cambio dopo parte da quello che c'era.
    store.update { it.copy(digestTimes = listOf(9 * 60)) }
    store.flush()
    assertEquals(listOf("buono"), ids(file))
    assertEquals(listOf("buono"), store.read().reminders.map { it.id })
  }

  @Test
  fun `se continua a non rispondere, il file di prima va accanto e non si copre`() {
    file.writeText(good)
    val kept = File(dir, "tenuto")
    Files.move(file.toPath(), kept.toPath())
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    val store = FluidNotifyStore(file)
    store.update { it.copy(digestTimes = listOf(9 * 60)) }
    store.flush()
    val aside = File(dir, "fluid_notify.json.bak")
    assertTrue("quello che non si leggeva è accanto", Files.isSymbolicLink(aside.toPath()))
    assertEquals(listOf(9 * 60), FluidNotifyCodec.decode(file.readText()).digestTimes)
    assertEquals("e la pagina «Le notifiche non arrivano?» lo dice", -1, store.unreadable)
    Files.move(kept.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING)
    assertEquals(listOf("buono"), ids(aside))
  }

  @Test
  fun `un file che manca davvero è una memoria vuota senza avvisi`() {
    val store = FluidNotifyStore(file)
    assertTrue(store.read().reminders.isEmpty())
    assertEquals(0, store.unreadable)
    store.update { it.copy(digestTimes = listOf(9 * 60)) }
    store.flush()
    assertTrue(file.isFile)
    assertFalse(File(dir, "fluid_notify.json.bak").exists())
  }
}
