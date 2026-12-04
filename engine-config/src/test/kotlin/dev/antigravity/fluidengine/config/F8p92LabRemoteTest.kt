package dev.antigravity.fluidengine.config

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import dev.antigravity.fluidengine.net.EngineHttp
import dev.antigravity.fluidengine.storage.EngineConfigCache
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * F8.92 · Il Laboratorio che segue il file di controllo vero di `engine-config` (la cache DataStore vera, la rete finta):
 * il kill switch arriva col refresh e spegne senza perdere la scelta; un refresh che fallisce non cambia niente; il
 * manifest che lo rispegne riporta la funzione com'era.
 */
@RunWith(RobolectricTestRunner::class)
class F8p92LabRemoteTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  private var body: String? = null

  private val http = object : EngineHttp() {
    override suspend fun readText(url: String, headers: Map<String, String>): String = body ?: throw IOException("niente rete")
  }

  private val soloist = FluidExperiment("soloist", "Soloist", "Spotify's official player.")

  @After
  fun tearDown() {
    scope.cancel()
  }

  private fun manifest(off: Boolean) =
    """{"engine":{"schema":1,"flags":{"experiment.soloist.off": $off}}}"""

  /** Aspetta (al massimo 5 s) che il Laboratorio arrivi a [wanted]. */
  private fun FluidLab.awaitStatus(wanted: FluidExperimentStatus) = runBlocking {
    withTimeout(5_000) { while (status(soloist) != wanted) yield() }
  }

  @Test
  fun `il kill switch arriva col refresh e la scelta resta`() = runBlocking {
    val remote = EngineRemoteConfig(
      http = http,
      cache = EngineConfigCache(context),
      source = EngineConfigSource(manifestUrl = "https://example.invalid/manifest.json", applicationId = "dev.antigravity.fluidify"),
    )
    val store = FluidLabStore.inMemory(mapOf("soloist" to true))
    val lab = FluidLab(listOf(soloist), store, LocalDate.of(2026, 12, 3))
    lab.followRemoteConfig(remote, scope)
    assertTrue("prima di ogni manifest vale la scelta", lab.isEnabled(soloist))

    // Senza rete: la risposta resta quella di prima.
    assertTrue(remote.refresh().isFailure)
    assertTrue(lab.isEnabled(soloist))

    body = manifest(off = true)
    assertTrue(remote.refresh().isSuccess)
    lab.awaitStatus(FluidExperimentStatus.TurnedOffRemotely)
    assertFalse(lab.isEnabled(soloist))
    assertEquals("la scelta non si tocca", mapOf("soloist" to true), store.readAll())

    // La rete cade di nuovo: resta spenta (l'ultima risposta valida, senza scadenza).
    body = null
    assertTrue(remote.refresh().isFailure)
    assertFalse(lab.isEnabled(soloist))

    // Il manifest la riaccende: torna com'era.
    body = manifest(off = false)
    assertTrue(remote.refresh().isSuccess)
    lab.awaitStatus(FluidExperimentStatus.Available)
    assertTrue(lab.isEnabled(soloist))

    // Un Laboratorio nuovo (un altro avvio) legge subito la copia in cache, senza rete.
    body = manifest(off = true)
    assertTrue(remote.refresh().isSuccess)
    body = null
    val next = FluidLab(listOf(soloist), store, LocalDate.of(2026, 12, 3))
    next.followRemoteConfig(remote, scope)
    next.awaitStatus(FluidExperimentStatus.TurnedOffRemotely)
    assertFalse(next.isEnabled(soloist))
    assertTrue(next.state.value.isChosen("soloist"))
  }
}
