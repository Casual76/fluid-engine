package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabStore
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.98 · La diagnostica riconosce una funzione dalla **chiave**, mai dal nome tradotto. La funzione ha gli id di risorse
 * che non esistono: se la diagnostica provasse a leggere un testo, la prova cadrebbe. Con un telefono in tedesco la
 * chiave è la stessa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class F8p98ExperimentKeysDiagnosticsTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var directory: File

  @Before
  fun setUp() {
    directory = File(context.cacheDir, "diagnostica-f8p98").apply { deleteRecursively() }
    context.getSharedPreferences(FluidDiagnostics.PreferencesName, Context.MODE_PRIVATE).edit().clear().commit()
  }

  @After
  fun tearDown() {
    FluidDiagnostics.resetForTesting()
    directory.deleteRecursively()
  }

  @Test
  fun `il crash porta la chiave di una funzione con le parole nelle risorse`() = runBlocking {
    val soloist = FluidExperiment(key = "soloist", titleRes = 11, summaryRes = 12, warningRes = 13)
    val lab = FluidLab(listOf(soloist), FluidLabStore.inMemory(), LocalDate.of(2026, 12, 4))
    val d = FluidDiagnostics.create(
      context,
      FluidDiagnosticsConfig(appName = "Prova", endpoint = null),
      transport = { _, _ -> 200 },
      clock = { 1_795_702_800_000L },
      io = Dispatchers.Unconfined,
      directory = directory,
    )
    d.includeExperiments(lab)
    lab.setEnabled(soloist, true)
    d.recordCrash(IllegalStateException("x"), mainThread = true)
    assertEquals(listOf("soloist"), d.queue.records().single().experiments)
  }
}
