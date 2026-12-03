package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R4 · W2 opus, difetto 4: il filtro dei nomi dei modelli toccava anche i nomi delle persone nelle righe di stato
 * («Scrivo a Gemma Rossi» diventava «Scrivo a [modello] Rossi»), e il resto della frase (il cognome, il testo della
 * persona) usciva lo stesso verso l'app che chiama.
 *
 * La prima prova e' quella rossa sul codice della base: usa solo `AiAssistSink.status`, la strada di prima. Le altre
 * provano la correzione (le frasi fisse di `AiStatusPhrases`, `thinking` e `tool`). I dati si cercano come parole isolate
 * (nessuna lettera prima o dopo), non come pezzi che possono comparire per caso; una chiave come un suo tratto di 8.
 */
@Suppress("DEPRECATION")
class AiAssistR4StatoTest {

  /** Le righe di stato come arrivano all'app, sul filo. */
  private fun statusLines(listener: RecordingListener): List<String> =
    listener.events.filter { it.type == AiAssistProtocol.TYPE_STATUS }.mapNotNull { it.line }

  /** [word] come parola isolata, senza badare alle maiuscole. */
  private fun isolated(word: String) = Regex("(?i)(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])")

  private val people = listOf("Gemma", "Rossi", "Claude", "Martin", "Kimi", "gemmazione")
  private val models = listOf("llama-3.1-8b-instant", "Groq", "llama")

  @Test fun `difetto 4 - le righe di stato non storpiano i nomi e non portano il testo della persona`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.status("Scrivo a Gemma Rossi", "dev.pampa.mail")
      delay(60)
      sink.status("Leggo la mail di Claude Martin", "dev.pampa.mail")
      delay(60)
      sink.status("Apro il calendario di Kimi")
      delay(60)
      sink.status("Cerco gemmazione nel libro")
      delay(60)
      sink.status("Chiedo a llama-3.1-8b-instant su Groq")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val lines = statusLines(listener)
    lines.forEach { println("riga di stato sul filo: «$it»") }
    assertEquals("una riga per ogni passo: $lines", 5, lines.size)
    for (line in lines) {
      assertFalse("un segnaposto al posto di un nome: «$line»", line.contains("[modello]"))
      for (p in people) assertFalse("il testo della persona («$p») e' arrivato all'app: «$line»", isolated(p).containsMatchIn(line))
      for (m in models) assertFalse("il modello o il fornitore («$m») e' arrivato all'app: «$line»", isolated(m).containsMatchIn(line))
    }
    assertTrue(listener.progress().done)
  }

  // ── Dopo la correzione: le frasi fisse, il ragionamento, la privacy ───────────────────────────────────────────

  private fun statusEvents(listener: RecordingListener) = listener.events.filter { it.type == AiAssistProtocol.TYPE_STATUS }

  /** Tutto cio' che e' arrivato all'app, come testo: ogni campo di ogni invio. */
  private fun wire(listener: RecordingListener) = listener.batches.joinToString("\n") { AiAssistProtocol.batch(it.second.requestId, it.second.events) }

  @Test fun `uno strumento ha la sua frase fissa e l'icona della sua app`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      delay(60)
      sink.tool("evento_crea", "dev.pampa.pampai")
      delay(60)
      sink.tool("motore_stato", "com.p2r3.convert")
      delay(60)
      sink.tool(AiStatusPhrases.StepPage)
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val status = statusEvents(listener).map { AiAssistStatusLine(it.line!!, it.app, it.kind, it.icon, it.thought) }
    assertEquals(
      listOf(
        AiAssistStatusLine("Leggo il meteo", "dev.pampa.fluidweather", AiStatusPhrases.KindTool, "weather"),
        AiAssistStatusLine("Aggiungo un evento", "dev.pampa.pampai", AiStatusPhrases.KindTool, "calendar"),
        AiAssistStatusLine("Uso Universal Converter", "com.p2r3.convert", AiStatusPhrases.KindTool, AiStatusPhrases.IconTool),
        AiAssistStatusLine("Leggo la pagina", null, AiStatusPhrases.KindTool, "page"),
      ),
      status,
    )
  }

  @Test fun `uno strumento fuori catalogo - Uso col nome dell'app, mai un nome che non sia un nome d'app`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("motore_stato", "dev.pampa.nuova", appName = "Fluid\nWeather")
      delay(60)
      sink.tool("motore_stato", "dev.pampa.nuova", appName = "Gemma")
      delay(60)
      sink.tool("motore_stato", "dev.pampa.nuova", appName = "Un nome troppo lungo per essere quello di un'app")
      delay(60)
      sink.tool("motore_stato", "dev.pampa.nuova")
      delay(60)
      sink.tool("motore_stato")
      delay(60)
      sink.tool("motore_stato", "dev.pampa.fluidweather.debug")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(
      listOf("Uso Fluid Weather", "Uso un'app", "Uso un'app", "Uso un'app", "Uso uno strumento", "Uso Fluid Weather"),
      statusLines(listener),
    )
  }

  @Test fun `in inglese le frasi sono inglesi`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      delay(60)
      sink.thinking()
      delay(60)
      sink.text("Done. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "en")), listener)
    advanceUntilIdle()
    val lines = statusLines(listener)
    assertEquals("Reading the weather", lines[0])
    assertTrue(lines[1], AiStatusPhrases.thinkingIndexOf(lines[1]) != null && AiStatusPhrases.thinking(AiStatusPhrases.thinkingIndexOf(lines[1])!!, "en") == lines[1])
  }

  @Test fun `il ragionamento - una frase sola per ragionamento, il riassunto col titolo, la sequenza e la durata`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      sink.thinking()
      delay(60)
      sink.thinking("**Capire il peso del voto**\n\nIl 5½ ha peso pieno")
      delay(60)
      sink.thinking("**Capire il peso del voto**\n\nIl 5½ ha peso pieno e la media scende")
      delay(60)
      sink.tool("scuola_voti_materia", Apps.School)
      delay(60)
      sink.thinking("Confronto i voti del quadrimestre")
      delay(60)
      sink.text("Ecco. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val events = statusEvents(listener)
    assertEquals(5, events.size)
    val first = events[0]
    assertEquals(AiStatusPhrases.KindThinking, first.kind)
    assertEquals(AiStatusPhrases.IconThinking, first.icon)
    assertNull(first.thought)
    assertTrue(first.line!!, AiStatusPhrases.thinkingIndexOf(first.line!!) != null)
    assertEquals("la stessa frase mentre pensa", first.line, events[1].line)
    assertEquals("la stessa frase mentre pensa", first.line, events[2].line)
    assertEquals("Capire il peso del voto", events[1].title)
    assertEquals("Il 5½ ha peso pieno", events[1].thought)
    assertEquals("Il 5½ ha peso pieno e la media scende", events[2].thought)
    assertEquals("Controllo i voti", events[3].line)
    assertNotEquals("il ragionamento dopo ha un'altra frase", first.line, events[4].line)
    assertEquals("Confronto i voti del quadrimestre", events[4].thought)
    val mid = AiAssistAssembler().also { it.add(listener.events.filter { e -> e.seq <= events[4].seq }) }.progress
    assertTrue(mid.status!!.thinking)
    assertEquals("Confronto i voti del quadrimestre", mid.status!!.thought)
    assertNull("prima della risposta il lavoro non ha ancora una durata", mid.workMillis)
    // La sequenza: il primo ragionamento (un passo solo, col riassunto cresciuto), lo strumento, il secondo ragionamento.
    val end = listener.progress()
    assertEquals(
      listOf(
        AiStatusStep(AiStatusPhrases.KindThinking, first.line!!, icon = AiStatusPhrases.IconThinking, title = "Capire il peso del voto", text = "Il 5½ ha peso pieno e la media scende"),
        AiStatusStep(AiStatusPhrases.KindTool, "Controllo i voti", app = Apps.School, icon = "grades"),
        AiStatusStep(AiStatusPhrases.KindThinking, events[4].line!!, icon = AiStatusPhrases.IconThinking, text = "Confronto i voti del quadrimestre"),
      ),
      end.steps,
    )
    assertTrue("a risposta finita la sequenza resta", end.done && end.steps.size == 3)
    assertTrue("e ha la sua durata: ${end.workMillis}", end.workMillis != null && end.workMillis!! >= 0)
  }

  @Test fun `un riassunto che si aggiorna a ogni pezzo non riempie la coda - una riga ogni 50 ms al piu'`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      val words = StringBuilder()
      repeat(200) {
        words.append("parola ").append(it).append(' ')
        sink.thinking(words.toString())
        delay(2)
      }
      sink.text("Fine. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val n = statusEvents(listener).size
    assertTrue("righe di stato mandate: $n su 200 aggiornamenti in 400 ms", n in 2..12)
    val long = statusEvents(listener).mapNotNull { it.thought }.filter { it.length > AiStatusPhrases.ThoughtTextMaxChars }
    assertEquals("riassunti oltre il tetto: $long", emptyList<String>(), long)
    assertEquals((1L..listener.events.size).toList(), listener.events.map { it.seq })
    assertEquals("un riassunto che cresce e' un passo solo della sequenza", 1, listener.progress().steps.size)
  }

  @Test fun `un passo nuovo non si perde anche se arriva prima dell'invio`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      // Tutto nello stesso istante: nessun invio in mezzo, eppure i tre passi restano tre.
      sink.thinking("**Primo**")
      sink.tool("meteo_previsioni", "dev.pampa.fluidweather")
      sink.thinking("**Secondo**")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    assertEquals(listOf("Primo", null, "Secondo"), listener.progress().steps.map { it.title })
    assertEquals("Leggo il meteo", listener.progress().steps[1].line)
  }

  /**
   * La privacy della R4, con espressioni isolate: per la strada delle righe di stato non escono ne' il testo della
   * persona (gli argomenti di un tool, i nomi), ne' il nome del modello o del fornitore, ne' una chiave (nemmeno un
   * tratto di 8 caratteri). Il riassunto del ragionamento con un nome di modello o una chiave non esce per niente.
   */
  @Test fun `privacy - nessun nome di persona, modello o chiave esce dalle righe di stato`() = runTest {
    val key = "R7tY2uI9oP4aS1dF6gH3jK8lZ5xC0vB2nM"
    val host = host(ScriptedExecutor { _, sink ->
      sink.tool("scrivi_a_Gemma_Rossi", "dev.pampa.mail")
      delay(60)
      sink.tool("mail_cerca gsk_${""}$key")
      delay(60)
      @Suppress("DEPRECATION") sink.status("Scrivo a Gemma Rossi", "dev.pampa.mail")
      delay(60)
      @Suppress("DEPRECATION") sink.status("Chiedo a llama-3.1-8b-instant su Groq")
      delay(60)
      sink.thinking("**Chiedo a Llama** di capire la domanda di Gemma Rossi")
      delay(60)
      sink.thinking("Uso la chiave gsk_${""}$key per entrare")
      delay(60)
      sink.thinking("Preparo la bozza con Authorization: Bearer $key")
      delay(60)
      sink.thinking("Ragiono con openai/gpt-oss-120b sui voti")
      delay(60)
      sink.text("Fatto. ")
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val events = statusEvents(listener)
    assertEquals(8, events.size)
    val out = events.joinToString("\n") { listOfNotNull(it.line, it.title, it.thought, it.icon, it.kind).joinToString(" | ") }
    for (p in people) assertFalse("il testo della persona («$p») e' arrivato all'app:\n$out", isolated(p).containsMatchIn(out))
    for (m in models + listOf("gpt-oss-120b", "openai", "Llama")) assertFalse("il modello («$m») e' arrivato all'app:\n$out", isolated(m).containsMatchIn(out))
    key.windowed(8).firstOrNull { it in wire(listener) }?.let { throw AssertionError("un tratto della chiave («$it») e' arrivato all'app") }
    // Le righe sono frasi del catalogo, o «Uso» col nome dell'app (dalla tabella delle app Pampa, non dalla riga).
    assertTrue("le righe sono tutte frasi fisse:\n$out", events.all { AiStatusPhrases.isPhrase(it.line!!) || it.line == "Uso Pampa Mail" })
    assertTrue("i riassunti con un modello o una chiave non escono:\n$out", events.all { it.thought == null && it.title == null })
  }

  @Test fun `il motivo con un modello si toglie intero, senza segnaposto`() = runTest {
    val host = host(ScriptedExecutor { _, _ ->
      delay(10)
      throw AiAssistException(AiAssistError(AiAssistError.LimitReached, retryAfterMillis = 1_000, reason = "Gemma Rossi ha finito i crediti di OpenRouter"))
    })
    val listener = RecordingListener({ testScheduler.currentTime })
    host.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), listener)
    advanceUntilIdle()
    val error = listener.progress().error!!
    assertEquals(AiAssistError.LimitReached, error.code)
    assertNull("il motivo con un fornitore non esce: ${error.reason}", error.reason)
    val ok = host(ScriptedExecutor { _, _ -> }, ready = { ReadyState(false, "aggiungi una chiave") })
    assertEquals("aggiungi una chiave", AiAssistProtocol.errorOf(ok.ask(Apps.school, askJson(AiAssistRequest(AiAssistTask.answer("q"), language = "it")), null).response)!!.reason)
  }

  @Test fun `un'app di prima - riga e app ci sono, i campi nuovi si ignorano`() {
    val event = AiAssistWireEvent(1, AiAssistProtocol.TYPE_STATUS, line = "Leggo il meteo", app = "dev.pampa.fluidweather", kind = "tool", icon = "weather", thought = null)
    val json = event.toJson()
    assertEquals("tool", (json["kind"] as kotlinx.serialization.json.JsonPrimitive).content)
    val back = AiAssistWireEvent.of(json)!!
    assertEquals(event, back)
    // Un PampAI di prima della R4: solo riga e app.
    val old = AiAssistWireEvent.of(AiAssistWireEvent(1, AiAssistProtocol.TYPE_STATUS, line = "Controllo i voti", app = Apps.School).toJson())!!
    val p = AiAssistAssembler().also { it.add(listOf(old)) }.progress
    assertEquals(AiAssistStatusLine("Controllo i voti", Apps.School), p.status)
    assertFalse(p.status!!.thinking)
  }
}
