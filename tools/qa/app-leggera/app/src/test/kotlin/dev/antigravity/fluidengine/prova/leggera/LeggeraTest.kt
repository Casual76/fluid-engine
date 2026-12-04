package dev.antigravity.fluidengine.prova.leggera

import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidPrivacyScrubber
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.feedback.FluidFeedbackConfig
import dev.antigravity.fluidengine.feedback.FluidFeedbackDraft
import dev.antigravity.fluidengine.feedback.FluidFeedbackFile
import dev.antigravity.fluidengine.feedback.FluidFeedbackInfo
import dev.antigravity.fluidengine.feedback.FluidFeedbackModules
import dev.antigravity.fluidengine.feedback.FluidFeedbackText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.69 (K-07.11) · «Segnala un problema» in un'app che NON ha engine-diagnostics ne' engine-ink: lo stesso codice di una
 * tastiera, girato davvero. Prova che senza i due moduli nessuna strada tocca una classe che non c'e' (niente
 * `NoClassDefFoundError`), che le informazioni si raccolgono, che il filtro dei dati personali c'e' lo stesso e che lo ZIP si
 * scrive.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LeggeraTest {

  private fun present(className: String): Boolean = runCatching { Class.forName(className) }.isSuccess

  @Test
  fun `le due classi dei moduli facoltativi non ci sono nell'app`() {
    assertFalse("engine-diagnostics non deve esserci", present("dev.antigravity.fluidengine.diagnostics.FluidDiagnostics"))
    assertFalse("il registro e' di engine-diagnostics", present("dev.antigravity.fluidengine.diagnostics.FluidLog"))
    assertFalse("engine-ink non deve esserci", present("dev.antigravity.fluidengine.ink.FluidInkEditor"))
    // Il filtro dei dati personali, invece, c'e' sempre: sta in engine-foundation.
    assertTrue(present("dev.antigravity.fluidengine.diagnostics.FluidPrivacyScrubber"))
  }

  @Test
  fun `la segnalazione dice cosa non ha`() {
    assertFalse(FluidFeedbackModules.hasDiagnostics)
    assertFalse(FluidFeedbackModules.hasInk)
    assertEquals(false to false, Leggera.offre())
  }

  @Test
  fun `le informazioni si raccolgono senza diagnostica, senza arresti e senza registro`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val info = Leggera.raccogli(context)
    assertEquals("Prova leggera", info.appName)
    assertEquals(context.packageName, info.appId)
    assertTrue(info.crashes.isEmpty())
    assertTrue(info.log.isEmpty())
    // L'unico valore possibile per `diagnostics` e' null, e la chiamata con il nome passa.
    val named = FluidFeedbackInfo.collect(context, FluidFeedbackConfig("Prova"), diagnostics = null)
    assertTrue(named.log.isEmpty())
  }

  @Test
  fun `il filtro dei dati personali funziona e passa dal testo della issue`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val info = Leggera.raccogli(context)
    val draft = FluidFeedbackDraft(description = "Non va, scrivetemi a mario.rossi@example.com")
    assertFalse(FluidPrivacyScrubber.scrub(draft.description).contains("example.com"))
    val body = FluidFeedbackText.issueBody(draft, info)
    assertFalse("la mail non deve uscire", body.contains("example.com"))
    assertTrue(body.contains("«[email]»"))
    assertTrue(FluidFeedbackText.title(draft, info).startsWith("[Prova leggera"))
  }

  @Test
  fun `la sezione di testo dell'app entra nella segnalazione anche senza diagnostica`() = runBlocking<Unit> {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    // F8.94 · Il registro delle sezioni sta in engine-foundation, accanto al filtro.
    FluidReportSections.add("tastiera") { "layout it, scrivimi a mario.rossi@example.com" }
    try {
      val draft = FluidFeedbackDraft(description = "La tastiera non si apre")
      val info = Leggera.raccogli(context).collectAppSections(draft)
      val entries = FluidFeedbackFile.entries(draft, info, screenshot = null)
      val text = String(entries.single { it.first == FluidFeedbackFile.Names.appSection("tastiera") }.second, Charsets.UTF_8)
      assertEquals("layout it, scrivimi a «[email]»\r\n", text)
    } finally {
      FluidReportSections.clear()
    }
  }

  @Test
  fun `lo ZIP della segnalazione si scrive anche senza i due moduli`() {
    val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    val info = Leggera.raccogli(context)
    val draft = FluidFeedbackDraft(description = "La tastiera non si apre")
    val name = FluidFeedbackText.fileName(info, "zip")
    assertNotNull(name)
    assertTrue(name.startsWith("Segnalazione-prova-leggera-"))
    val out = java.io.File(FluidFeedbackFile.workDir(context), name)
    try {
      val entries = FluidFeedbackFile.entries(draft, info, screenshot = null)
      // Il registro non c'e' (nessuno lo scrive senza engine-diagnostics): lo ZIP ha il LEGGIMI e il JSON, e basta.
      assertEquals(listOf(FluidFeedbackFile.Names.Readme, FluidFeedbackFile.Names.Json), entries.map { it.first })
      out.outputStream().use { stream -> FluidFeedbackFile.writeZip(stream, entries, info.createdAtMillis) }
      assertTrue(out.length() > 0)
    } catch (e: NoClassDefFoundError) {
      fail("una classe dei moduli facoltativi e' stata cercata: ${e.message}")
    }
  }
}
