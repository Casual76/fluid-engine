package dev.antigravity.fluidengine.ai.tools

import kotlinx.serialization.json.JsonObject

/** Evidence about execution, independent of the human/model-facing text. Null means legacy. */
enum class ToolOutcome { ACCEPTED, COMPLETED, PARTIAL, UNCERTAIN, ERROR }

data class ToolEntityRef(val source: String, val type: String, val id: String, val uri: String? = null)
data class ToolOperationRef(val id: String, val source: String? = null)
data class ToolSourceRef(val id: String, val uri: String? = null, val account: String? = null)
/** Null fields mean unknown, never complete or current by assumption. Times are epoch milliseconds. */
data class ToolCoverage(val complete: Boolean? = null, val from: String? = null, val to: String? = null)
data class ToolFreshness(val observedAtMillis: Long? = null, val syncedAtMillis: Long? = null, val stale: Boolean? = null)
data class ToolPagination(val nextCursor: String? = null, val hasMore: Boolean? = null, val total: Long? = null)
data class ToolError(val code: String, val message: String, val retryable: Boolean = false)
data class ToolResultDetails(
  val outcome: ToolOutcome,
  val data: JsonObject? = null,
  val entities: List<ToolEntityRef> = emptyList(),
  val operation: ToolOperationRef? = null,
  val sources: List<ToolSourceRef> = emptyList(),
  val coverage: ToolCoverage? = null,
  val freshness: ToolFreshness? = null,
  val pagination: ToolPagination? = null,
  val error: ToolError? = null,
  val card: ToolCard? = null,
)

/** Caller persists this identity before dispatch and reuses it on reconciliation/retry.
 * Identity alone provides no deduplication or durable execution guarantee. */
data class ToolExecution(val operationId: String) {
  init { require(operationId.isNotBlank()) }
}

/**
 * Il risultato di uno strumento come lo legge il modello, entro [maxChars] (4.0, F9.10b; scelta di Alessio del 27/11).
 *
 * - **Una lettura riuscita** ([write] falso, nessun errore) arriva com'e', senza intestazione. Prima ogni lettura
 *   senza esito tipizzato (quasi tutte: gli strumenti di PampAI e quelli delle altre app dal ponte) arrivava con
 *   `[execution evidence: outcome=UNCERTAIN; ... do not claim completion ...]`, e un meteo o una media dei voti
 *   riusciti sembravano dati dubbi: il modello ne dubitava, o riprovava. Una lettura non ha effetti da verificare.
 * - **Una scrittura** ([write] vero) ha sempre una riga d'esito in italiano prima del testo: «fatto» solo con un esito
 *   [ToolOutcome.COMPLETED]; senza esito, o con un esito incerto, accettato o parziale, la riga dice di non dire che
 *   e' fatto e di non ripeterla da sola. Il testo dello strumento viene dopo e **non cambia l'esito**: una frase come
 *   «fatto, verificato» scritta dallo strumento non vale come prova.
 * - **Un errore** (esito [ToolOutcome.ERROR], o un testo che comincia con «errore», come [ToolOutput.error]) ha la riga
 *   dell'errore, per le letture e per le scritture. Per una scrittura un esito tipizzato diverso da `ERROR` vale piu' del
 *   testo: l'app che muore a meta' («errore: l'app non risponde», esito `UNCERTAIN`) da' la riga dell'esito incerto.
 * - Quando l'esito tipizzato dice che il risultato e' **parziale** (altre righe, copertura incompleta) o **forse vecchio**,
 *   una riga breve lo dice in coda.
 *
 * Le righe stanno nel tetto anche quando il testo no: si taglia il testo, mai l'esito. [write] di serie e' vero, la
 * strada prudente per chi non sa cosa ha davanti; l'orchestratore lo sa (`AiTool.isAction` o `needsConfirmation`).
 */
fun ToolOutput.modelText(maxChars: Int, write: Boolean = true): String {
  val evidence = result
  val status = evidence?.outcome
  val failed = status == ToolOutcome.ERROR || text.trimStart().startsWith("errore")
  val header = when {
    // Per una scrittura l'esito tipizzato vale piu' del testo: un'app morta a meta' scrittura e' «incerta», non «fallita».
    write && status != null && status != ToolOutcome.ERROR -> ToolResultLines.write(status)
    failed -> ToolResultLines.error(write, evidence?.error?.retryable == true)
    write -> ToolResultLines.write(ToolOutcome.UNCERTAIN)
    else -> null
  }
  val note = if (failed) null else ToolResultLines.partial(evidence)
  val head = header?.let { it + "\n" }.orEmpty()
  val tail = note?.let { "\n" + it }.orEmpty()
  // L'esito resta anche con un tetto piccolissimo: si taglia il testo. Dalla F9.10g a righe intere, col segno del taglio e
  // la strada per il resto ([ToolText.forModel]): prima un taglio a mano toglieva proprio il segno «altre N righe omesse».
  return head + ToolText.forModel(text, (maxChars - head.length - tail.length).coerceAtLeast(0)) + tail
}

/** Le righe d'esito di [modelText] (4.0, F9.10b), in italiano: una sola prima del testo, una sola in coda. */
object ToolResultLines {
  private const val PROSE = "il testo sotto non cambia l'esito"

  /** Un cursore piu' lungo non si scrive nella riga: tagliato non servirebbe (4.0, F9.10g). */
  private const val CURSOR_MAX_CHARS = 200

  fun write(status: ToolOutcome): String = when (status) {
    ToolOutcome.COMPLETED -> "[esito: fatto]"
    ToolOutcome.ACCEPTED -> "[esito: accettato ma non ancora fatto; non dire che e' fatto; $PROSE]"
    ToolOutcome.PARTIAL -> "[esito: fatto solo in parte; non dire che e' tutto fatto; $PROSE]"
    ToolOutcome.UNCERTAIN -> "[esito incerto: non si sa se e' avvenuto; non dire che e' fatto e non ripeterlo da solo; $PROSE]"
    ToolOutcome.ERROR -> error(write = true, retryable = false)
  }

  fun error(write: Boolean, retryable: Boolean): String = when {
    retryable -> "[esito: errore; si puo' riprovare]"
    write -> "[esito: errore; non dire che e' fatto e non ripeterlo da solo; $PROSE]"
    else -> "[esito: errore]"
  }

  /**
   * La riga in coda di un risultato riuscito ma parziale o forse vecchio; null se l'esito non dice niente del genere. Con il
   * cursore della pagina dopo (4.0, F9.10g) dice anche come averla.
   */
  fun partial(evidence: ToolResultDetails?): String? {
    if (evidence == null) return null
    val parts = buildList {
      val more = evidence.pagination?.hasMore == true
      if (more || evidence.coverage?.complete == false) {
        add("risultato parziale" + (evidence.pagination?.total?.let { ", $it in tutto" } ?: "") + if (more) ": ci sono altre righe" else "")
      }
      evidence.pagination?.nextCursor?.takeIf { more && it.isNotBlank() && it.length <= CURSOR_MAX_CHARS }?.let { cursor ->
        add("per le successive richiama lo strumento col cursore \"$cursor\"")
      }
      if (evidence.freshness?.stale == true) add("dati forse non aggiornati")
    }
    return if (parts.isEmpty()) null else "[" + parts.joinToString("; ") + "]"
  }
}
