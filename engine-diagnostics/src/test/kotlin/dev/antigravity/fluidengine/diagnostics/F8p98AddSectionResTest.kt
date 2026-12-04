package dev.antigravity.fluidengine.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F8.98 · `FluidDiagnostics.addSection` col nome nelle risorse dell'app (qui una stringa di sistema). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class F8p98AddSectionResTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @After
  fun tearDown() {
    FluidReportSections.clear()
  }

  @Test
  fun `il nome si legge dalle risorse e la funzione non si chiama`() = runBlocking<Unit> {
    val calls = AtomicInteger()
    FluidDiagnostics.addSection("soloist", titleRes = android.R.string.copy) { "avvio ${calls.incrementAndGet()}" }
    val section = FluidReportSections.sections().single()
    assertEquals(android.R.string.copy, section.titleRes)
    assertEquals(context.getString(android.R.string.copy), section.title(context))
    // La lingua dell'engine non conta quando il nome è una risorsa; senza Context resta la chiave.
    assertEquals(context.getString(android.R.string.copy), section.title(context, FluidLanguage.Italian))
    assertEquals("soloist", section.title(FluidLanguage.English))
    assertEquals(0, calls.get())
    assertEquals("avvio 1", FluidReportSections.collect().single().text)
  }

  @Test
  fun `le forme di prima restano e un id zero si rifiuta`() {
    FluidDiagnostics.addSection("soloist", "Soloist log") { "x" }
    assertEquals(0, FluidReportSections.sections().single().titleRes)
    assertEquals("Soloist log", FluidReportSections.sections().single().title(context))
    assertThrows(IllegalArgumentException::class.java) {
      FluidDiagnostics.addSection("sync", titleRes = 0) { "x" }
    }
    assertEquals(listOf("soloist"), FluidReportSections.sections().map { it.key })
  }
}
