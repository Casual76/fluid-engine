package dev.antigravity.fluidengine.vault

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · Irr19 · La scheda di una sezione rovinata vuol dire che **tutta** la sezione non si apre più, e l'unica strada è
 * `reset()`. Un valore rovinato no. Prima uscivano uguali (`Corrupt`), e un'app non poteva proporre la cosa giusta.
 */
class R395Irr19CardTest {
  @get:Rule val tmp = TemporaryFolder()

  private val keys = MemoryVaultKeystore(clock = { 1_000L })
  private val dir: File by lazy { tmp.newFolder("cassaforte") }
  private val card: File get() = File(dir, "note.key")

  private fun section() = FluidVault.create(dir = dir, keystore = keys, labels = VaultLabels(), clock = { 1_000L }).section("note")

  private suspend fun reading(): Throwable? = try {
    section().values.getString("parola")
    null
  } catch (e: Exception) {
    e
  }

  private fun assertCard(what: String, e: Throwable?) {
    assertTrue("$what: chi gestisce Corrupt continua a farlo, è $e", e is VaultException.Corrupt)
    assertEquals(what, "CorruptSection", e!!.javaClass.simpleName)
  }

  @Test fun `una scheda rovinata si distingue da un valore rovinato`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    val good = card.readBytes()

    card.writeBytes(ByteArray(0))
    assertCard("vuota", reading())
    card.writeBytes(good.copyOf(good.size / 2))
    assertCard("a metà", reading())
    card.writeBytes(ByteArray(good.size) { 0x5A })
    assertCard("altro", reading())
    // La chiave della sezione sta nella scheda: un byte cambiato e non si apre più niente.
    val at = String(good, Charsets.ISO_8859_1).indexOf(".k1") + 3 + 4 + 20
    card.writeBytes(good.copyOf().also { it[at] = (it[at] + 1).toByte() })
    assertCard("un byte della chiave", reading())

    card.writeBytes(good)
    assertEquals("Gardenia", section().values.getString("parola"))
    val values = File(dir, "note/values.fv")
    values.writeBytes(values.readBytes().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() })
    val e = reading()
    assertEquals("Corrupt", e!!.javaClass.simpleName)
  }

  @Test fun `una scheda di una versione più nuova non è rovinata`() = runBlocking {
    section().values.putString("parola", "Gardenia")
    val newer = card.readBytes().also { it[7] = 9 }
    card.writeBytes(newer)
    assertEquals("l'app nuova la apre: niente da buttare", "Corrupt", reading()!!.javaClass.simpleName)
  }
}
