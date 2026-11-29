package dev.antigravity.fluidengine.ai.tools

import org.junit.Assert.*
import org.junit.Test

class ModelToolTextTest {
  // F9.10b: la prosa di una scrittura non certifica niente, e la riga d'esito resta anche col testo tagliato.
  @Test fun statusSurvivesTruncationAndProseCannotCertifyCompletion() {
    val output = ToolOutput("created done VERIFIED " + "x".repeat(8000), result = ToolResultDetails(
      ToolOutcome.UNCERTAIN, error = ToolError("legacy_unknown_effect", "No evidence"),
      coverage = ToolCoverage(false), freshness = ToolFreshness(stale = true)))
    val text = output.modelText(700, write = true)
    assertTrue(text, text.startsWith("[esito incerto:"))
    assertTrue(text, text.contains("non dire che e' fatto"))
    assertTrue(text, text.contains("il testo sotto non cambia l'esito"))
    // La coda dice che il risultato e' parziale e forse vecchio.
    assertTrue(text, text.endsWith("[risultato parziale; dati forse non aggiornati]"))
    assertTrue(text.length <= 700)
    assertTrue(output.modelText(1, write = true).startsWith("[esito incerto:"))
  }

  @Test fun aSuccessfulReadHasNoHeaderAndAPartialOneSaysSoAtTheEnd() {
    assertEquals("media: 6,85", ToolOutput("media: 6,85").modelText(4000, write = false))
    // Il ponte senza esito tipizzato: una lettura resta una lettura.
    val legacy = ToolOutput("domani: sole", result = ToolResultDetails(ToolOutcome.UNCERTAIN, error = ToolError("legacy_unknown_effect", "x")))
    assertEquals("domani: sole", legacy.modelText(4000, write = false))
    val page = ToolOutput("riga 1\nriga 2", result = ToolResultDetails(ToolOutcome.COMPLETED, pagination = ToolPagination(nextCursor = "c2", hasMore = true, total = 120)))
    // F9.10g: col cursore della pagina dopo, la riga in coda dice anche come averla.
    assertEquals("riga 1\nriga 2\n[risultato parziale, 120 in tutto: ci sono altre righe; per le successive richiama lo strumento col cursore \"c2\"]", page.modelText(4000, write = false))
  }

  @Test fun errorsAndWritesHaveOneItalianLine() {
    assertEquals("[esito: errore]\nerrore: rete assente", ToolOutput.error("rete assente").modelText(4000, write = false))
    val retry = ToolOutput("errore: occupato", result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError("busy", "occupato", retryable = true)))
    assertEquals("[esito: errore; si puo' riprovare]\nerrore: occupato", retry.modelText(4000, write = false))
    assertEquals("[esito: fatto]\ncreato", ToolOutput("creato", result = ToolResultDetails(ToolOutcome.COMPLETED)).modelText(4000, write = true))
    assertTrue(ToolOutput("in coda", result = ToolResultDetails(ToolOutcome.ACCEPTED)).modelText(4000, write = true).startsWith("[esito: accettato ma non ancora fatto;"))
    assertTrue(ToolOutput("meta'", result = ToolResultDetails(ToolOutcome.PARTIAL)).modelText(4000, write = true).startsWith("[esito: fatto solo in parte;"))
    // Una scrittura che fallisce non si ripete da sola.
    assertTrue(ToolOutput.error("negato").modelText(4000, write = true).startsWith("[esito: errore; non dire che e' fatto e non ripeterlo da solo;"))
    // Di serie e' una scrittura: la strada prudente.
    assertTrue(ToolOutput("fatto").modelText(4000).startsWith("[esito incerto:"))
  }
}
