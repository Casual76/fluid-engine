package dev.antigravity.fluidengine.account.crypto

import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115 · M-41 · Quanto costa Argon2id coi due profili, con Bouncy Castle, sulla JVM del PC (il numero va nel rapporto;
 * sul telefono si misura con lo Store vero). Tre giri per profilo dopo uno di riscaldamento; il risultato si legge
 * nell'uscita della prova e in `build/f8-115-argon2.txt`.
 */
class PampaSealsCostTest {
  @Test
  fun `il costo di Argon2id coi due profili, misurato`() {
    val salt = ByteArray(PampaSeals.SALT_BYTES) { it.toByte() }
    val lines = ArrayList<String>()
    PampaSeals.stretch("riscaldamento della jvm", salt, SealKdf.LIGHT)
    for (kdf in listOf(SealKdf.LIGHT, SealKdf.STRONG)) {
      val times = (1..3).map {
        val start = System.nanoTime()
        PampaSeals.stretch("tre parole qualunque $it", salt, kdf)
        (System.nanoTime() - start) / 1_000_000
      }
      lines += "${kdf.name} ${kdf.memoryKiB / 1024} MiB, t=${kdf.iterations}, p=${kdf.parallelism}: ${times.joinToString(", ")} ms (mediana ${times.sorted()[1]} ms)"
      // Un tetto largo: se Argon2id costasse un minuto sul PC, sul telefono il rito sarebbe inusabile.
      assertTrue(lines.last(), times.sorted()[1] < 60_000)
    }
    val text = lines.joinToString("\n") + "\nJVM: " + System.getProperty("java.vm.name") + " " + System.getProperty("java.version") +
      ", processori " + Runtime.getRuntime().availableProcessors() + "\n"
    println(text)
    runCatching { File("build").takeIf { it.isDirectory }?.let { File(it, "f8-115-argon2.txt").writeText(text) } }
  }
}
