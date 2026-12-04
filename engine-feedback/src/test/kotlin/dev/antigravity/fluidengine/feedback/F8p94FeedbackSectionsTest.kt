package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.diagnostics.FluidDiagnostics
import dev.antigravity.fluidengine.diagnostics.FluidLog
import dev.antigravity.fluidengine.diagnostics.FluidReportSectionStatus
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.94 (FY-04 di Fluidify) · La sezione di testo dell'app in «Segnala un problema», senza interfaccia: all'apertura solo il
 * nome, la funzione chiamata all'invio, lo ZIP (il file della sezione, LEGGIMI.txt, il JSON), la issue, le sezioni spente,
 * l'errore e il tempo massimo, l'indirizzo troppo lungo.
 */
@RunWith(RobolectricTestRunner::class)
// F8.53: le parole di serie seguono la lingua; queste prove leggono quelle italiane.
@Config(qualifiers = "it")
class F8p94FeedbackSectionsTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val github = FluidFeedbackGitHub("Casual76", "fluid-engine")
  private val config = FluidFeedbackConfig("Fluidify", github)
  private val calls = AtomicInteger()
  private val draft = FluidFeedbackDraft(description = "Soloist non parte")

  @After
  fun tearDown() {
    FluidReportSections.clear()
    FluidLog.clear()
  }

  private fun addSoloist(text: () -> String = { "2026-12-03 12:00:01.123 engine avvio\n2026-12-03 12:00:02.000 process uscita 139" }) {
    FluidDiagnostics.addSection("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
      calls.incrementAndGet()
      text()
    }
  }

  private fun collectInfo() = FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.ITALY)

  private fun unzip(file: File): Map<String, String> = ZipInputStream(file.inputStream()).use { zip ->
    generateSequence { zip.nextEntry }.map { it.name to String(zip.readBytes(), Charsets.UTF_8) }.toList()
  }.toMap()

  private fun body(url: String): String = URI(url).rawQuery.split("&").map { it.split("=", limit = 2) }
    .first { it[0] == "body" }.let { URLDecoder.decode(it[1], "UTF-8") }

  @Test
  fun `all'apertura c'è solo il nome e l'anteprima non chiama la funzione`() {
    addSoloist()
    val info = collectInfo()
    assertEquals(listOf("soloist"), info.appSections.map { it.key })
    assertEquals("Registro di Soloist", info.appSections.single().title)
    assertEquals(FluidReportSectionStatus.Pending, info.appSections.single().status)
    val preview = FluidFeedbackText.issueBody(draft, info)
    assertTrue(preview, preview.contains("<details><summary>Registro di Soloist</summary>"))
    assertTrue(preview, preview.contains("(Il testo si prende quando mandi: al massimo 24000 caratteri, senza dati personali.)"))
    // Nemmeno lo ZIP scritto a mano senza chiedere il testo la mette.
    val entries = FluidFeedbackFile.entries(draft, info, null)
    assertEquals(listOf("LEGGIMI.txt", "segnalazione.json"), entries.map { it.first })
    assertEquals("la funzione non si è ancora chiamata", 0, calls.get())
  }

  @Test
  fun `l'invio chiede il testo una volta e lo mette nello ZIP`() = runBlocking<Unit> {
    addSoloist { "2026-12-03 12:00:01.123 engine avvio\naccount marta.rossi@example.com\ntoken=abc123segretissimo" }
    val info = collectInfo()
    val file = FluidFeedbackFile.writeToFile(context, draft, info, locale = Locale.ITALY)
    assertEquals(1, calls.get())
    val zip = unzip(file)
    assertEquals(listOf("LEGGIMI.txt", "segnalazione.json", "sezione-soloist.txt"), zip.keys.toList())
    // Una riga per evento, coi fine riga di Windows e le date che restano date.
    assertEquals(
      "2026-12-03 12:00:01.123 engine avvio\r\naccount «[email]»\r\ntoken=«[nascosto]»\r\n", zip.getValue("sezione-soloist.txt"),
    )
    val readme = zip.getValue("LEGGIMI.txt")
    assertTrue(readme, readme.contains("- sezione-soloist.txt: Registro di Soloist\r\n"))
    val section = Json.parseToJsonElement(zip.getValue("segnalazione.json")).jsonObject["appSections"]!!.jsonArray.single().jsonObject
    assertEquals("soloist", section["key"]!!.jsonPrimitive.content)
    assertEquals("Registro di Soloist", section["title"]!!.jsonPrimitive.content)
    assertEquals("collected", section["status"]!!.jsonPrimitive.content)
    assertTrue(section["text"]!!.jsonPrimitive.content.contains("engine avvio"))
    val all = zip.values.joinToString("\n")
    for (secret in listOf("marta", "abc123segretissimo")) assertFalse("$secret è uscito", all.contains(secret))
    // Le informazioni del foglio non cambiano: un secondo invio chiede il testo di nuovo.
    assertEquals(FluidReportSectionStatus.Pending, info.appSections.single().status)
    FluidFeedbackFile.writeToFile(context, draft, info, locale = Locale.ITALY)
    assertEquals(2, calls.get())
  }

  @Test
  fun `le informazioni gia complete non richiamano la funzione`() = runBlocking<Unit> {
    addSoloist()
    val full = collectInfo().collectAppSections(draft)
    assertEquals(1, calls.get())
    assertSame(full, full.collectAppSections(draft))
    FluidFeedbackFile.writeToFile(context, draft, full, locale = Locale.ITALY)
    assertEquals(1, calls.get())
  }

  @Test
  fun `una sezione spenta non si chiede e non parte`() = runBlocking<Unit> {
    addSoloist { "testo-di-soloist" }
    FluidReportSections.add("rete", title = "Rete") { "testo-di-rete" }
    val off = draft.copy(excludedSections = setOf("soloist"))
    val info = collectInfo()
    val zip = unzip(FluidFeedbackFile.writeToFile(context, off, info, locale = Locale.ITALY))
    assertEquals(0, calls.get())
    assertEquals(listOf("LEGGIMI.txt", "segnalazione.json", "sezione-rete.txt"), zip.keys.toList())
    val all = zip.values.joinToString("\n")
    assertFalse(all.contains("soloist"))
    assertFalse(all.contains("Soloist log") || all.contains("Registro di Soloist"))
    val issue = FluidFeedbackText.issueBody(off, info.collectAppSections(off))
    assertFalse(issue.contains("Registro di Soloist"))
    assertTrue(issue.contains("testo-di-rete"))
    assertEquals(0, calls.get())
  }

  @Test
  fun `l'errore e il tempo massimo di una sezione non rompono il rapporto`() = runBlocking<Unit> {
    FluidReportSections.add("rotta") { throw IllegalStateException("la chiave segreta di Marta") }
    FluidReportSections.add("lenta") { delay(30_000); "mai" }
    FluidReportSections.add("vuota") { "  \n " }
    addSoloist { "il registro" }
    val file = FluidFeedbackFile.writeToFile(context, draft, collectInfo(), locale = Locale.ITALY)
    val zip = unzip(file)
    assertEquals("(Non raccolta: l'app ha dato un errore, IllegalStateException.)\r\n", zip.getValue("sezione-rotta.txt"))
    assertEquals("(Non raccolta: l'app non ha risposto in 2 s.)\r\n", zip.getValue("sezione-lenta.txt"))
    assertEquals("(L'app non ha dato testo.)\r\n", zip.getValue("sezione-vuota.txt"))
    assertEquals("il registro\r\n", zip.getValue("sezione-soloist.txt"))
    assertTrue(zip.getValue("LEGGIMI.txt").contains("Soloist non parte"))
    val json = Json.parseToJsonElement(zip.getValue("segnalazione.json")).jsonObject["appSections"]!!.jsonArray.map { it.jsonObject }
    assertEquals(listOf("failed", "timedOut", "empty", "collected"), json.map { it["status"]!!.jsonPrimitive.content })
    assertEquals("IllegalStateException", json[0]["error"]!!.jsonPrimitive.content)
    assertFalse(zip.values.joinToString().contains("Marta"))
  }

  @Test
  fun `una sezione tolta dopo l'apertura non parte e una nata dopo non entra`() = runBlocking<Unit> {
    addSoloist { "testo-di-soloist" }
    val info = collectInfo()
    FluidReportSections.remove("soloist")
    FluidReportSections.add("nuova") { "testo-nuovo" }
    val full = info.collectAppSections(draft)
    assertTrue(full.appSections.isEmpty())
    assertEquals(0, calls.get())
    assertFalse(FluidFeedbackText.issueBody(draft, full).contains("testo-nuovo"))
  }

  @Test
  fun `la issue ha la sezione in un blocco richiudibile e il taglio scritto`() = runBlocking<Unit> {
    addSoloist { (1..3_000).joinToString("\n") { "riga %05d con ``` dentro".format(it) } }
    val full = collectInfo().collectAppSections(draft)
    val body = FluidFeedbackText.issueBody(draft, full)
    assertTrue(body.contains("<details><summary>Registro di Soloist</summary>"))
    assertTrue(body.contains("«… tagliato: l'app ha dato"))
    assertTrue("i tre apici non chiudono il blocco", body.contains("riga 00001 con ''' dentro"))
    assertFalse(body.contains("``` dentro"))
    assertTrue(body.endsWith("Segnalato con «Segnala un problema» di Fluidify. Grazie!"))
  }

  @Test
  fun `l'indirizzo troppo lungo tiene la fine della sezione dopo aver tolto gli eventi`() = runBlocking<Unit> {
    repeat(40) { FluidLog.event("prova", "evento del registro numero $it") }
    addSoloist { (1..600).joinToString("\n") { "riga %05d di soloist".format(it) } }
    val full = collectInfo().collectAppSections(draft)
    val url = FluidFeedbackText.issueUrl(draft, full, github)
    assertTrue("${url.length}", url.length <= FluidFeedbackText.MaxIssueUrlLength)
    val body = body(url)
    assertTrue("la fine resta", body.contains("riga 00600 di soloist"))
    assertFalse("l'inizio va via", body.contains("riga 00001 di soloist"))
    assertTrue(body.contains("(Qui c'è solo la fine: il testo intero non sta nell'indirizzo di GitHub.)"))
    assertFalse("gli eventi vanno via per primi", body.contains("evento del registro"))
    assertTrue(body.contains("Soloist non parte"))
    // Un indirizzo piccolissimo: resta il nome con la frase, e ci sta.
    val tiny = FluidFeedbackText.issueUrl(draft.copy(includeDevice = false), full, github, maxLength = 900)
    assertTrue("${tiny.length}", tiny.length <= 900)
    assertTrue(body(tiny).contains("(Il testo non sta nell'indirizzo di GitHub.)"))
  }

  @Test
  fun `senza sezioni tutto resta come prima`() = runBlocking<Unit> {
    val info = collectInfo()
    assertTrue(info.appSections.isEmpty())
    assertSame(info, info.collectAppSections(draft))
    val zip = unzip(FluidFeedbackFile.writeToFile(context, draft, info, locale = Locale.ITALY))
    assertEquals(listOf("LEGGIMI.txt", "segnalazione.json"), zip.keys.toList())
    assertFalse(Json.parseToJsonElement(zip.getValue("segnalazione.json")).jsonObject.containsKey("appSections"))
    assertFalse(FluidFeedbackText.issueBody(draft, info).contains("<details>"))
  }

  @Test
  @Config(qualifiers = "en")
  fun `in inglese il nome e le frasi sono inglesi`() = runBlocking<Unit> {
    addSoloist { "" }
    val info = FluidFeedbackInfo.collect(context, config, diagnostics = null, locale = Locale.US)
    assertEquals("Soloist log", info.appSections.single().title)
    val labels = FluidFeedbackLabels.of(FluidLanguage.English)
    val full = info.collectAppSections(draft, labels)
    assertTrue(FluidFeedbackText.issueBody(draft, full, labels).contains("(The app gave no text.)"))
  }
}
