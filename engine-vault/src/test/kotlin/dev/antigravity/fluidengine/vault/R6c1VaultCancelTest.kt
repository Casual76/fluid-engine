package dev.antigravity.fluidengine.vault

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R6-C1 (`review/R6/w1/sol.md` 4) · Chi apre un file della cassaforte e intanto viene annullato (si esce dal visore, si
 * cambia file) non lascia il canale aperto. Il canale nasce sul filo della cassaforte; se chi l'ha chiesto è annullato
 * proprio mentre il risultato torna, `withContext` lo scarta: prima restava nel registro delle letture aperte della
 * sezione (e con lui la chiave del file e il pezzo in chiaro) fino alla chiusura della sezione.
 */
class R6c1VaultCancelTest {
  @get:Rule val tmp = TemporaryFolder()

  private val io = Executors.newSingleThreadExecutor { Thread(it, "vault-io") }.asCoroutineDispatcher()
  private val callerThread = Executors.newSingleThreadExecutor { Thread(it, "chi-apre") }
  private val caller = callerThread.asCoroutineDispatcher()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private val keystore = MemoryVaultKeystore()

  @After fun stop() {
    scope.cancel()
    io.close()
    caller.close()
  }

  private fun vault(dir: File = tmp.newFolder()) =
    FluidVault.create(dir = dir, keystore = keystore, clock = { System.nanoTime() / 1_000_000 }, scope = scope, io = io,
      secretIterations = 1_000)

  @Test fun `un'apertura annullata mentre il canale torna non lascia il canale aperto`() = runBlocking {
    val section = vault().section()
    section.file("referto.pdf").write(ByteArray(3 * VaultFile.SegmentSize) { it.toByte() })
    section.withKey { } // la sezione è aperta: l'apertura non chiede niente
    assertEquals(0, section.openReaders)

    // Il filo della cassaforte fermo: l'apertura aspetta lì.
    val ioHeld = CountDownLatch(1)
    io.executor.execute { ioHeld.await(10, TimeUnit.SECONDS) }
    val job = scope.launch(caller) { section.file("referto.pdf").openChannel() }
    // Chi apre è sospeso sul filo della cassaforte (il suo filo è libero: questo compito passa).
    callerThread.submit { }.get(10, TimeUnit.SECONDS)
    // Ora si ferma il filo di chi apre: il canale nato sulla cassaforte tornerà lì, dietro a questo compito.
    val callerHeld = CountDownLatch(1)
    callerThread.execute { callerHeld.await(10, TimeUnit.SECONDS) }
    ioHeld.countDown()
    val end = System.currentTimeMillis() + 10_000
    while (section.openReaders == 0) {
      check(System.currentTimeMillis() < end) { "il canale non si è aperto" }
      Thread.sleep(5)
    }
    // Chi apre esce prima di ricevere il canale.
    job.cancel()
    callerHeld.countDown()
    job.join()
    assertTrue(job.isCancelled)
    assertEquals("letture aperte dopo un'apertura annullata", 0, section.openReaders)
  }
}
