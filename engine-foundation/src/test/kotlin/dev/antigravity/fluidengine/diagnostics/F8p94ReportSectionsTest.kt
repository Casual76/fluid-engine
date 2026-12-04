package dev.antigravity.fluidengine.diagnostics

import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.94 (FY-04 di Fluidify) · Le sezioni di testo diagnostico dell'app: la funzione chiamata solo alla raccolta, i limiti
 * di dimensione (per sezione e per l'insieme, col taglio scritto) e di tempo, l'errore che non rompe il resto, i filtri dei
 * dati personali prima del taglio, più sezioni insieme.
 */
class F8p94ReportSectionsTest {

  @After
  fun tearDown() = FluidReportSections.clear()

  /** La raccolta coi limiti piccoli di una prova. */
  private fun collect(
    maxSection: Int = FluidReportSections.MaxSectionChars,
    maxTotal: Int = FluidReportSections.MaxTotalChars,
    timeoutMillis: Long = FluidReportSections.TimeoutMillis,
  ): List<FluidReportSectionResult> = runBlocking {
    withTimeout(20_000) {
      FluidReportSections.collectWith(
        FluidReportSections.sections(), FluidLanguage.Italian, { length, max -> "[tagliato $length/$max]" },
        maxSection, maxTotal, timeoutMillis,
      )
    }
  }

  private fun lines(from: Int, to: Int): String = (from..to).joinToString("\n") { "riga %05d evento".format(it) }

  @Test
  fun `la funzione si chiama solo quando si raccoglie`() = runBlocking<Unit> {
    val calls = AtomicInteger()
    FluidReportSections.add("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
      "chiamata ${calls.incrementAndGet()}"
    }
    // Registrare, elencare e leggere il nome non chiamano niente.
    val section = FluidReportSections.sections().single()
    assertEquals("Registro di Soloist", section.title(FluidLanguage.Italian))
    assertEquals("Soloist log", section.title(FluidLanguage.English))
    assertEquals(0, calls.get())
    val first = FluidReportSections.collect().single()
    assertEquals(FluidReportSectionStatus.Collected, first.status)
    assertEquals("chiamata 1", first.text)
    assertEquals(10, first.originalLength)
    // Un rapporto nuovo chiede il testo di nuovo.
    assertEquals("chiamata 2", FluidReportSections.collect().single().text)
  }

  @Test
  fun `si chiamano solo le sezioni chieste`() = runBlocking<Unit> {
    val calls = ArrayList<String>()
    FluidReportSections.add("uno") { synchronized(calls) { calls += "uno" }; "a" }
    FluidReportSections.add("due") { synchronized(calls) { calls += "due" }; "b" }
    val results = FluidReportSections.collect(keys = listOf("due", "che-non-c-e"))
    assertEquals(listOf("due"), results.map { it.key })
    assertEquals(listOf("due"), calls)
  }

  @Test
  fun `piu sezioni insieme tornano in ordine e si chiedono insieme`() {
    val secondStarted = CompletableDeferred<Unit>()
    // La prima aspetta la seconda: una raccolta una dopo l'altra non finirebbe.
    FluidReportSections.add("prima") { secondStarted.await(); "testo della prima" }
    FluidReportSections.add("seconda") { secondStarted.complete(Unit); "testo della seconda" }
    FluidReportSections.add("terza") { "" }
    val results = collect(timeoutMillis = 5_000)
    assertEquals(listOf("prima", "seconda", "terza"), results.map { it.key })
    assertEquals(listOf("testo della prima", "testo della seconda", ""), results.map { it.text })
    assertEquals(FluidReportSectionStatus.Empty, results[2].status)
  }

  @Test
  fun `sostituire tiene il posto e togliere toglie`() {
    FluidReportSections.add("a") { "1" }
    FluidReportSections.add("b") { "2" }
    FluidReportSections.add("a") { "3" }
    assertEquals(listOf("3", "2"), collect().map { it.text })
    FluidReportSections.remove("a")
    FluidReportSections.remove("che-non-c-e")
    assertEquals(listOf("b"), collect().map { it.key })
  }

  @Test
  fun `un nome non valido non entra`() {
    for (bad in listOf("", "Soloist", "due parole", "../fuori", "a/b", "x".repeat(49))) {
      assertTrue(bad, runCatching { FluidReportSections.add(bad) { "" } }.isFailure)
    }
    assertTrue(FluidReportSections.sections().isEmpty())
    // Il nome mostrato sta su una riga, filtrato, e non è mai vuoto.
    FluidReportSections.add("chi", title = "Registro di\nmario@example.com") { "" }
    FluidReportSections.add("vuoto", title = "   ") { "" }
    assertEquals(listOf("Registro di «[email]»", "vuoto"), FluidReportSections.sections().map { it.title(FluidLanguage.English) })
  }

  @Test
  fun `un errore della funzione non rompe le altre e il messaggio non esce`() {
    FluidReportSections.add("rotta") { error("la password di Marta è segreta") }
    FluidReportSections.add("a-fondo") { throw StackOverflowError() }
    // Un withTimeout dentro la funzione è un errore suo, non l'annullamento di chi raccoglie.
    FluidReportSections.add("a-tempo") { withTimeout(10) { delay(5_000) }; "mai" }
    FluidReportSections.add("buona") { "tutto bene" }
    val results = collect()
    assertEquals(
      listOf(FluidReportSectionStatus.Failed, FluidReportSectionStatus.Failed, FluidReportSectionStatus.Failed, FluidReportSectionStatus.Collected),
      results.map { it.status },
    )
    assertEquals("IllegalStateException", results[0].error)
    assertEquals("StackOverflowError", results[1].error)
    assertEquals("TimeoutCancellationException", results[2].error)
    assertEquals("", results[0].text)
    assertEquals("tutto bene", results[3].text)
    assertNull(results[3].error)
    assertFalse(results.joinToString { it.text + it.error + it.title }.contains("Marta"))
  }

  @Test
  fun `una funzione lenta si lascia dopo il tempo massimo`() {
    FluidReportSections.add("lenta") { delay(30_000); "mai" }
    FluidReportSections.add("svelta") { "eccomi" }
    val start = System.nanoTime()
    val results = collect(timeoutMillis = 200)
    val elapsed = (System.nanoTime() - start) / 1_000_000
    assertEquals(FluidReportSectionStatus.TimedOut, results[0].status)
    assertEquals("", results[0].text)
    assertEquals("eccomi", results[1].text)
    assertTrue("$elapsed ms", elapsed < 10_000)
  }

  @Test
  fun `una funzione che blocca il filo non blocca il rapporto e non si richiama finche gira`() {
    val calls = AtomicInteger()
    FluidReportSections.add("bloccata") {
      calls.incrementAndGet()
      // Non si può annullare: è il caso peggiore.
      Thread.sleep(3_000)
      "tardi"
    }
    val start = System.nanoTime()
    assertEquals(FluidReportSectionStatus.TimedOut, collect(timeoutMillis = 200).single().status)
    assertEquals(FluidReportSectionStatus.TimedOut, collect(timeoutMillis = 200).single().status)
    val elapsed = (System.nanoTime() - start) / 1_000_000
    assertTrue("non si aspetta la funzione bloccata: $elapsed ms", elapsed < 2_500)
    assertEquals("la seconda volta non ne parte un'altra", 1, calls.get())
    // Finita quella, si richiama.
    Thread.sleep(3_200)
    assertEquals(FluidReportSectionStatus.TimedOut, collect(timeoutMillis = 100).single().status)
    assertEquals(2, calls.get())
  }

  @Test
  fun `chi raccoglie si puo annullare`() = runBlocking<Unit> {
    val started = CompletableDeferred<Unit>()
    val cancelled = CompletableDeferred<Unit>()
    FluidReportSections.add("ferma") {
      try {
        started.complete(Unit)
        delay(30_000)
        "mai"
      } finally {
        cancelled.complete(Unit)
      }
    }
    val job = async { FluidReportSections.collect() }
    withTimeout(5_000) { started.await() }
    job.cancel()
    // La funzione che si lascia annullare si ferma anche lei.
    withTimeout(5_000) { cancelled.await() }
    assertTrue(job.isCancelled)
  }

  @Test
  fun `una sezione troppo lunga si taglia tenendo inizio e fine e lo scrive`() {
    val text = lines(1, 200)
    FluidReportSections.add("lunga") { text }
    val result = collect(maxSection = 2_000).single()
    assertEquals(FluidReportSectionStatus.Cut, result.status)
    assertEquals(text.length, result.originalLength)
    assertTrue("${result.text.length}", result.text.length <= 2_000)
    assertTrue(result.text.startsWith("riga 00001 evento\n"))
    assertTrue(result.text.endsWith("riga 00200 evento"))
    assertTrue(result.text, result.text.contains("\n[tagliato ${text.length}/2000]\n"))
    assertFalse(result.text.contains("riga 00100 "))
    // La fine pesa più dell'inizio, e le righe restano intere.
    val (head, tail) = result.text.split("[tagliato ${text.length}/2000]")
    assertTrue(tail.length > head.length * 2)
    assertTrue(result.text.lines().all { it.startsWith("[tagliato") || it.matches(Regex("riga \\d{5} evento")) })
  }

  @Test
  fun `un testo enorme si riduce a righe intere`() {
    val text = lines(1, 20_000)
    FluidReportSections.add("enorme") { text }
    val result = collect().single()
    assertEquals(FluidReportSectionStatus.Cut, result.status)
    assertTrue("${result.text.length}", result.text.length in 20_000..FluidReportSections.MaxSectionChars)
    assertTrue(result.text.startsWith("riga 00001 evento\n"))
    assertTrue(result.text.endsWith("riga 20000 evento"))
    assertTrue(result.text.lines().all { it.startsWith("[tagliato") || it.matches(Regex("riga \\d{5} evento")) })
  }

  @Test
  fun `senza righe un testo enorme non si spezza a meta`() {
    FluidReportSections.add("una-riga") { "parola ".repeat(20_000) }
    val result = collect(maxSection = 500).single()
    assertEquals(FluidReportSectionStatus.Cut, result.status)
    assertEquals("[tagliato 140000/500]", result.text)
  }

  @Test
  fun `la frase del taglio di serie segue la lingua`() = runBlocking<Unit> {
    FluidReportSections.add("lunga") { lines(1, 3_000) }
    val italian = FluidReportSections.collect(language = FluidLanguage.Italian).single().text
    assertTrue(italian.contains("«… tagliato: l'app ha dato 53999 caratteri, qui al massimo 24000"))
    val english = FluidReportSections.collect(language = FluidLanguage.English).single().text
    assertTrue(english.contains("«… cut: the app gave 53999 characters, at most 24000"))
  }

  @Test
  fun `il tetto dell'insieme si divide fra le sezioni lunghe e le corte restano intere`() {
    FluidReportSections.add("a") { lines(1, 100) }
    FluidReportSections.add("corta") { "poche parole" }
    FluidReportSections.add("b") { lines(101, 200) }
    val results = collect(maxSection = 2_000, maxTotal = 1_500)
    assertTrue("${results.sumOf { it.text.length }}", results.sumOf { it.text.length } <= 1_500)
    assertEquals("poche parole", results[1].text)
    assertEquals(FluidReportSectionStatus.Collected, results[1].status)
    assertEquals(listOf(FluidReportSectionStatus.Cut, FluidReportSectionStatus.Cut), listOf(results[0].status, results[2].status))
    assertTrue(results[0].text.contains("[tagliato ${lines(1, 100).length}/"))
    assertTrue(results[0].text.endsWith("riga 00100 evento"))
    assertTrue(results[2].text.endsWith("riga 00200 evento"))
    // Sotto il tetto non si tocca niente.
    assertEquals(lines(1, 100), collect().first().text)
  }

  @Test
  fun `i dati personali si tolgono`() {
    FluidReportSections.add("dati") {
      listOf(
        "utente marta.rossi@example.com collegato",
        "telefono +39 333 123 4567",
        "Authorization: Bearer abcDEF123._-xyz",
        "token=abc123segretissimo",
        "\"api_key\": \"k-9f8e7d6c5b4a\"",
        "download https://cdn.example.com/utenti/marta/file.bin?sig=abc ok",
        "indirizzo 192.168.1.20",
        "file /data/data/dev.lelonio.square/files/chiave.txt",
        "sha256=3f2a9c1b7e4d5a6b8c9d0e1f2a3b4c5d6e7f80912a3b4c5d6e7f8091a2b3c4d5",
        "sha corto 3f2a9c1b7e4d",
        "blocco " + "QUJDREVGRw+/".repeat(200) + " fine",
        "\u001B[33mcolorata\u001B[0m e\u0007 pulita",
      ).joinToString("\r\n")
    }
    val text = collect().single().text
    for (secret in listOf("marta", "333 123 4567", "abcDEF123", "abc123segretissimo", "k-9f8e7d6c5b4a", "sig=abc", "192.168.1.20",
      "chiave.txt", "3f2a9c1b7e4d5a6b", "QUJDREVGRw")) {
      assertFalse("$secret è uscito: $text", text.contains(secret))
    }
    assertTrue(text, text.contains("«[email]»"))
    assertTrue(text, text.contains("«[telefono]»"))
    assertTrue(text, text.contains("https://cdn.example.com/«…»"))
    assertTrue(text, text.contains("«[ip]»"))
    assertTrue(text, text.contains("sha corto 3f2a9c1b7e4d"))
    assertTrue(text, text.contains("blocco «[blocco lungo tolto]» fine"))
    assertTrue(text, text.contains("colorata e pulita"))
    assertFalse(text.contains('\r'))
  }

  @Test
  fun `il filtro passa prima del taglio e nessun pezzo di segreto resta`() {
    val secret = "sk_live_${""}Abc123Def456Ghi789Jkl012Mno345Pqr678" // spezzato: il ramo è pubblico
    // Il segreto cade a ogni distanza dai due punti del taglio.
    for (filler in 0..120 step 3) {
      FluidReportSections.clear()
      val text = buildString {
        repeat(40) { append("riga numero $it senza niente\n") }
        append("x".repeat(filler)).append(" chiave ").append(secret).append(" usata\n")
        repeat(40) { append("altra riga $it senza niente\n") }
      }
      FluidReportSections.add("s") { text }
      for (max in listOf(200, 600, 1_000, 1_400)) {
        val out = collect(maxSection = max).single().text
        for (i in 0..secret.length - 8) {
          assertFalse("filler $filler, max $max: ${secret.substring(i, i + 8)}", out.contains(secret.substring(i, i + 8)))
        }
      }
    }
  }

  @Test
  fun `un blocco enorme senza spazi non fa aspettare`() {
    FluidReportSections.add("blocco") { "inizio\n" + "a1".repeat(40_000) + "\n" + "b.".repeat(10_000) + "@\nfine" }
    val start = System.nanoTime()
    val result = collect().single()
    val elapsed = (System.nanoTime() - start) / 1_000_000
    assertTrue("$elapsed ms", elapsed < 8_000)
    assertTrue(result.text, result.text.startsWith("inizio"))
    assertTrue(result.text, result.text.endsWith("fine"))
    assertFalse(result.text.contains("a1a1a1"))
  }

  @Test
  fun `le date non sono numeri di telefono`() {
    val keep = listOf(
      "2026-12-03 12:00:01.123 engine start",
      "2026-12-03T12:00:08Z engine iso",
      "2026-12-03T12:00:08.5+01:00 engine fuso",
      "3/12/2026 14:05 avvio",
      "03.12.2026, 14:05:09 avvio",
      "scade il 2026-12-31.",
      "[2026-12-03 09:07] due date 2026-12-04 10:00",
    )
    for (line in keep) assertEquals(line, FluidPrivacyScrubber.scrub(line))
  }

  @Test
  fun `accanto a una data i dati personali si tolgono lo stesso`() {
    assertEquals("2026-12-03 «[telefono]»", FluidPrivacyScrubber.scrub("2026-12-03 333 123 4567"))
    assertEquals(
      "il 2026-12-03 12:00 chiamo «[telefono]»", FluidPrivacyScrubber.scrub("il 2026-12-03 12:00 chiamo +39 333 123 4567"),
    )
    // Una data che è l'inizio di una mail resta alla mail.
    assertEquals("«[email]»", FluidPrivacyScrubber.scrub("2026-12-03@example.com"))
    assertEquals("«[email]»", FluidPrivacyScrubber.scrub("2026-12-03-marta@example.com"))
    // Una data dentro il valore di una credenziale o in un indirizzo web sparisce con loro.
    assertEquals("password: «[nascosto]»", FluidPrivacyScrubber.scrub("password: 2026-12-03"))
    assertEquals("https://x.example.com/«…»", FluidPrivacyScrubber.scrub("https://x.example.com/log/2026-12-03/segreto"))
    // Un numero che non è una data resta un numero di telefono.
    assertEquals("«[telefono]»", FluidPrivacyScrubber.scrub("2026 333 1234"))
  }
}
