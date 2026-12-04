package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.testing.FluidDiagnosticsTesting
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * F8.94 · `FluidDiagnostics.addSection` è il registro delle sezioni di «Segnala un problema»; i rapporti automatici (la
 * coda e il server) non chiamano la funzione e non portano il suo testo.
 */
@RunWith(RobolectricTestRunner::class)
class F8p94AddSectionTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @After
  fun tearDown() {
    FluidReportSections.clear()
    FluidDiagnosticsTesting.reset()
  }

  @Test
  fun `addSection registra senza chiamare e removeSection toglie`() = runBlocking<Unit> {
    val calls = AtomicInteger()
    FluidDiagnostics.addSection("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
      "avvio ${calls.incrementAndGet()}"
    }
    assertEquals(listOf("soloist"), FluidReportSections.sections().map { it.key })
    assertEquals("Registro di Soloist", FluidReportSections.sections().single().title(FluidLanguage.Italian))
    assertEquals(0, calls.get())
    assertEquals("avvio 1", FluidReportSections.collect().single().text)
    FluidDiagnostics.removeSection("soloist")
    assertEquals(emptyList<String>(), FluidReportSections.sections().map { it.key })
  }

  @Test
  fun `i rapporti automatici non chiamano la sezione e non ne portano il testo`() = runBlocking<Unit> {
    val calls = AtomicInteger()
    FluidDiagnostics.addSection("soloist") { calls.incrementAndGet(); "testo-della-sezione" }
    val posts = ArrayList<String>()
    val diagnostics = FluidDiagnosticsTesting.create(
      context, FluidDiagnosticsConfig("Prova", endpoint = "http://127.0.0.1:8787/v1/reports", sendExperiments = true),
      transport = { _, body -> posts += String(body); 200 },
    )
    FluidDiagnosticsTesting.recordCrash(diagnostics, IllegalStateException())
    FluidDiagnosticsTesting.frame(diagnostics, "pagina", 40, 30, isJank = true)
    FluidDiagnosticsTesting.flushFrames(diagnostics)
    val queued = diagnostics.queue.records().joinToString { it.toJsonString() }
    diagnostics.setConsent(true)
    diagnostics.send()
    assertTrue("i rapporti sono partiti", posts.isNotEmpty())
    assertEquals("la funzione non si è mai chiamata", 0, calls.get())
    assertFalse(queued.contains("soloist"))
    assertFalse(queued.contains("testo-della-sezione"))
    assertFalse(posts.joinToString().contains("testo-della-sezione"))
    assertFalse(posts.joinToString().contains("soloist"))
  }
}
