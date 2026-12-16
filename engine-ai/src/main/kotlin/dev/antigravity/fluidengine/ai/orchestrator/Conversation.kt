package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.provider.AiFileTokens
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ProviderId
import dev.antigravity.fluidengine.ai.provider.displayName
import dev.antigravity.fluidengine.ai.tools.AiToolCategory
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ToolText

/**
 * Uno scambio finito, per la card: la domanda, la risposta, i chip. [attachments] sono le parti
 * (immagini, documenti) che l'utente aveva messo nella domanda: il compattatore le ripropone solo
 * per l'ultimo scambio, cosi' "e a destra cosa c'e'?" trova ancora lo screenshot.
 */
data class Exchange(
  val question: String,
  val answer: String,
  val chips: List<AnswerChip>,
  val provider: ProviderId,
  val atMillis: Long,
  val attachments: List<ContentPart> = emptyList(),
  /**
   * Lo scambio **com'e' partito** verso il modello (4.0, F9.10e): il messaggio della domanda col suo contesto e i suoi
   * allegati, le chiamate e i risultati dei tool come il modello li ha letti, e in fondo la risposta come l'ha scritta (coi
   * marcatori dei chip). Lo scrive l'orchestratore alla fine della domanda, e la storia lunga lo ripete identico alle
   * domande dopo: cosi' la richiesta nuova comincia con la richiesta di prima e i fornitori la riprendono dalla cache.
   * Vuoto in uno scambio ricostruito dall'app: allora tornano la domanda e la risposta, intere.
   * R39-AB · Senza i pensieri del modello, quindi si puo' salvare com'e'.
   */
  val messages: List<Message> = emptyList(),
  /**
   * F8.123d (P-02, M-15) · Il sigillo dei blocchi di dati (`<tool-…>`, `<file-…>`, `<request-…>`) con cui lo scambio e'
   * partito, se era una domanda non fidata (`FluidUntrusted.fence`); null per uno scambio fidato. Riletto in una domanda
   * non fidata dopo, l'orchestratore rifa' quei blocchi col sigillo nuovo, perche' le regole di adesso conoscono solo
   * quello. Un'app che salva [messages] o [question] di uno scambio non fidato salva anche questo.
   */
  val fence: String? = null,
  /**
   * R38 · P-46 · I suggerimenti di seguito (`[[segue:…]]`) di questa risposta, **a parte** dai [chips] d'azione: chip con id
   * `segue` e il suggerimento come valore. L'orchestratore li scrive solo se l'app li ha chiesti (`AskInput.followUps`); una
   * app che ricostruisce uno scambio dal suo archivio li passa com'erano.
   */
  val followUps: List<AnswerChip> = emptyList(),
) {
  /** La firma di R37, senza [followUps] (R38, P-46): resta per chi e' compilato su R37. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    question: String,
    answer: String,
    chips: List<AnswerChip>,
    provider: ProviderId,
    atMillis: Long,
    attachments: List<ContentPart> = emptyList(),
    messages: List<Message> = emptyList(),
    fence: String? = null,
  ) : this(question, answer, chips, provider, atMillis, attachments, messages, fence, emptyList())

  /** La `copy` di R37, senza [followUps] (R38, P-46): i suggerimenti di questo scambio restano com'erano. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    question: String = this.question,
    answer: String = this.answer,
    chips: List<AnswerChip> = this.chips,
    provider: ProviderId = this.provider,
    atMillis: Long = this.atMillis,
    attachments: List<ContentPart> = this.attachments,
    messages: List<Message> = this.messages,
    fence: String? = this.fence,
  ): Exchange = Exchange(question, answer, chips, provider, atMillis, attachments, messages, fence, followUps)
}

/**
 * R39-AB · I messaggi di una domanda finita, senza i pensieri del modello. I `reasoning_details` di OpenRouter (col testo e
 * le firme) si rimandano solo finche' la domanda gira fra uno strumento e l'altro: dopo non servono al servizio e non devono
 * uscire verso l'app, che puo' salvare i messaggi. Le parti di Gemini restano: portano le firme e mai i pensieri
 * (`GeminiCodec.StreamState.parts`).
 */
internal fun List<Message>.withoutReasoning(): List<Message> = map { message ->
  if (message is Message.Assistant && message.rawProvider == ProviderId.OPENROUTER) message.copy(raw = null, rawProvider = null) else message
}

/**
 * F8.123d · Come rileggere la storia in una domanda non fidata: [fence] il sigillo di adesso, [earlier] la riga (nel suo
 * blocco) di un allegato di uno scambio vecchio, [summary] il riassunto dei turni vecchi nel suo blocco.
 */
internal class HistoryFrame(
  val fence: String,
  val earlier: (ContentPart) -> String,
  val summary: (String) -> String,
) {
  /**
   * Il testo di uno scambio partito col sigillo [old]: il sigillo di adesso, se c'e' dentro, si toglie; poi i blocchi di
   * [old] diventano blocchi di [fence]. Nel testo di uno scambio [old] c'e' solo nei suoi blocchi (l'ospite e
   * l'orchestratore lo tolgono dai dati), quindi si sostituisce esatto, senza cercare tag che gli somiglino.
   */
  fun text(text: String, old: String?): String {
    val clean = text.replace(fence, "")
    return if (old.isNullOrEmpty() || old == fence) clean else clean.replace(old, fence)
  }

  /** Un messaggio dello scambio [old]: la domanda e i risultati degli strumenti; le risposte del modello restano. */
  fun message(message: Message, old: String?): Message = when (message) {
    is Message.User -> Message.User(message.parts.map { part -> if (part is ContentPart.Text) ContentPart.Text(text(part.text, old)) else part })
    is Message.ToolResult -> message.copy(content = text(message.content, old))
    else -> message
  }
}

/**
 * Il riassunto dei turni vecchi di una conversazione (4.0, F9.10e; scelta di Alessio del 27/11): quando la storia non sta
 * piu' nella sua parte della finestra del modello, gli scambi piu' vecchi diventano questo testo, **scritto una volta** e
 * poi ripetuto identico a ogni domanda, finche' non serve riassumere ancora. [exchanges] sono gli scambi coperti, dal
 * primo; [lastAtMillis] e [lastQuestion] dicono qual era l'ultimo, e se la conversazione e' stata ricostruita diversa il
 * riassunto non vale piu' (l'orchestratore lo rifa'). [byModel] e' falso quando la chiamata del riassunto non e' riuscita
 * e il testo l'ha messo insieme l'engine, dalle domande e dall'inizio delle risposte.
 */
data class HistorySummary(
  val text: String,
  val exchanges: Int,
  val lastAtMillis: Long,
  val lastQuestion: String,
  val byModel: Boolean = true,
)

/**
 * La conversazione in memoria: gli scambi conclusi, il traffico tool dell'ultima domanda (per i
 * "e domani?"), i gruppi gia' aperti, il provider su cui si e' finiti. L'engine la tiene solo in
 * memoria; un'app che vuole conservarla la ricostruisce da cio' che ha salvato ([exchanges] basta,
 * il traffico tool si perde e va bene cosi'; con un catalogo gerarchico vale la pena salvare anche
 * gli id di [loadedGroups], e ridarglieli con `registry.group(id)`). Dalla 4.0 (F9.10e) chi vuole che la cache dei fornitori
 * riparta da dove era salva anche [Exchange.messages] e [summary]: senza, gli scambi tornano come domanda e risposta intere.
 */
class Conversation(val id: Long, val startedAtMillis: Long) {
  val exchanges = mutableListOf<Exchange>()

  /**
   * `Assistant(toolCalls)` + `ToolResult` dell'ultima domanda. Con la storia di prima della 4.0 si ripropone una volta sola;
   * con la storia lunga (F9.10e) il traffico tool di ogni domanda sta nel suo [Exchange.messages], e questo serve solo a uno
   * scambio che l'app ha ricostruito senza messaggi.
   */
  var lastToolRound: List<Message> = emptyList()

  /** I gruppi dell'ultima domanda: il ripiego del router quando non capisce quella dopo. */
  var lastGroups: Set<AiToolGroup> = emptySet()

  /**
   * I nomi degli schemi dell'ultima domanda, nell'ordine in cui sono partiti (4.0, F9.10c): la domanda dopo riparte da qui,
   * coi nuovi in coda, cosi' l'inizio della richiesta resta quello di prima e i fornitori lo riprendono dalla cache. Solo
   * in memoria: una conversazione riletta dal disco riparte dall'ordine del catalogo, e va bene cosi'.
   */
  var lastToolNames: List<String> = emptyList()

  /**
   * I gruppi aperti in questa conversazione (1.26.0), dal meno al piu' recente uso. Restano aperti
   * finche' la conversazione vive: quello che il modello ha chiesto una volta non lo richiede a ogni
   * domanda. L'orchestratore ne toglie dalla testa solo quando i loro tool superano il tetto
   * (`AiOrchestratorConfig.maxLoadedTools`).
   */
  val loadedGroups: LinkedHashSet<AiToolGroup> = linkedSetOf()

  /** Le categorie aperte: quelle dei gruppi aperti, piu' quelle aperte senza sottocategoria. */
  val loadedCategories: LinkedHashSet<AiToolCategory> = linkedSetOf()

  /**
   * I tool caricati uno per uno dalla ricerca (4.0, F9.2: `cerca_strumenti` e il precaricamento), per
   * nome, dal meno al piu' recente. Restano per la conversazione come i gruppi aperti, entro il tetto
   * `AiOrchestratorConfig.maxSearchedTools` (cadono i piu' vecchi). Un'app che salva la conversazione
   * salva anche questi nomi e li rimette qui.
   */
  val loadedTools: LinkedHashSet<String> = linkedSetOf()

  /**
   * Il riassunto dei turni vecchi (4.0, F9.10e), null finche' la storia ci sta intera. Lo scrive l'orchestratore all'inizio
   * della domanda che non ci starebbe, e resta anche se quella domanda poi fallisce: vale per gli scambi gia' finiti. Un'app
   * che salva la conversazione puo' salvarlo e rimetterlo qui: col testo di prima la cache dei fornitori riparte da dove era.
   */
  var summary: HistorySummary? = null

  var lastActivityMillis: Long = startedAtMillis
  var provider: ProviderId? = null

  /** Segna questi gruppi come usati adesso: vanno in coda, e sono gli ultimi a cadere. */
  fun touch(groups: Collection<AiToolGroup>) {
    groups.forEach { group ->
      loadedGroups.remove(group)
      loadedGroups.add(group)
    }
  }

  fun isExpired(nowMillis: Long, ttlMillis: Long = TTL_MILLIS): Boolean = nowMillis - lastActivityMillis > ttlMillis

  companion object {
    const val TTL_MILLIS: Long = 10 * 60_000L
  }
}

/**
 * Cosa del passato si manda al modello. Dalla 4.0 (F9.10e) di serie e' la **storia lunga** ([replay], [foldPoint],
 * [shortened]): ogni scambio com'e' partito, e un riassunto scritto una volta per i turni che non ci stanno piu'. Con
 * `AiOrchestratorConfig.longHistory` spento, e per chi la chiama da se', [compact] e' la storia di prima: le coppie
 * domanda/risposta (solo testo, le vecchie accorciate), il traffico tool dell'ultima domanda al suo posto, gli allegati
 * dell'ultima domanda, e una guardia sui token (prima cadono gli allegati, poi il traffico tool, poi le coppie piu' vecchie,
 * mai l'ultima). In tutte e due un `Assistant` con tool call resta sempre insieme ai suoi risultati: i provider rispondono
 * 400 a un risultato orfano.
 *
 * R36 · P-30a: nessuna delle due scrive un messaggio vuoto. Un turno orfano (importato con la sola domanda o la sola
 * risposta) torna con la parte che ha; quando lo scambio ha i suoi [Exchange.messages], [compact] e [shortened] li leggono
 * come [replayOf]: la domanda o la risposta vuote si prendono da li', e [compact] ci trova il traffico tool dell'ultimo
 * scambio di una conversazione riletta dal disco (con `Conversation.lastToolRound` vuoto).
 */
object HistoryCompactor {

  const val MAX_PAIRS = 8
  const val OLD_ANSWER_CHARS = 600
  const val CHARS_PER_TOKEN = 3.5

  /** Sotto questo tetto un risultato riproposto non dice piu' niente (4.0, F9.2). */
  const val MIN_REPLAY_CHARS = 200

  fun compact(
    conversation: Conversation,
    budgetTokens: Int,
    includeToolRound: Boolean = true,
    includeAttachments: Boolean = true,
    toolResultChars: Int = Int.MAX_VALUE,
    provider: ProviderId? = null,
    model: String? = null,
  ): List<Message> = compact(conversation, budgetTokens, includeToolRound, includeAttachments, toolResultChars, provider, model, null)

  /** F8.123d · [compact] con [frame] per una domanda non fidata: le domande e il traffico tool col sigillo di adesso. */
  internal fun compact(
    conversation: Conversation,
    budgetTokens: Int,
    includeToolRound: Boolean = true,
    includeAttachments: Boolean = true,
    /**
     * Il tetto di ogni risultato di tool riproposto (4.0, F9.2): il traffico tool dell'ultima domanda
     * torna con la testa dei suoi risultati, non per intero. `Int.MAX_VALUE` = intero, come prima.
     */
    toolResultChars: Int = Int.MAX_VALUE,
    /** F9.13: il servizio e il modello, per pesare gli allegati come li legge lui ([AiFileTokens.part]). */
    provider: ProviderId?,
    model: String?,
    frame: HistoryFrame?,
  ): List<Message> {
    val exchanges = conversation.exchanges.takeLast(MAX_PAIRS)
    if (exchanges.isEmpty()) return emptyList()
    val lastFence = exchanges.last().fence
    // R36 · P-30a: il traffico tool dell'ultimo scambio e' quello in memoria; in una conversazione riletta dal disco
    // (`lastToolRound` vuoto, sta solo in memoria) e' quello dei suoi messaggi, come lo rilegge [replayOf].
    val round = conversation.lastToolRound.ifEmpty { toolRoundOf(exchanges.last()) }
    val toolRound = (
      if (toolResultChars == Int.MAX_VALUE) round else round.map { message ->
        if (message is Message.ToolResult && message.content.length > toolResultChars) {
          message.copy(content = ToolText.limit(message.content, toolResultChars.coerceAtLeast(MIN_REPLAY_CHARS)))
        } else {
          message
        }
      }
      ).map { message -> frame?.message(message, lastFence) ?: message }
    fun build(pairs: List<Exchange>, withToolRound: Boolean, withAttachments: Boolean): List<Message> {
      val out = mutableListOf<Message>()
      pairs.forEachIndexed { index, exchange ->
        val last = index == pairs.lastIndex
        // R36 · P-30a: un turno orfano torna con la parte che ha; niente `User("")`, niente `Assistant("")`.
        val question = questionOf(exchange, frame)
        val attachments = if (last && withAttachments) exchange.attachments else emptyList()
        when {
          attachments.isNotEmpty() -> out += Message.User(listOfNotNull(question?.let(ContentPart::Text)) + attachments)
          question != null -> out += Message.User(question)
        }
        if (last && withToolRound) out += toolRound
        answerOf(exchange)?.let { answer -> out += Message.Assistant(text = if (last) answer else answer.take(OLD_ANSWER_CHARS)) }
      }
      return out
    }
    var pairs = exchanges
    var withToolRound = includeToolRound && toolRound.isNotEmpty()
    var withAttachments = includeAttachments && exchanges.last().attachments.isNotEmpty()
    while (true) {
      val messages = build(pairs, withToolRound, withAttachments)
      if (estimateTokens(messages, provider, model) <= budgetTokens || (pairs.size == 1 && !withToolRound && !withAttachments)) return messages
      when {
        withAttachments -> withAttachments = false
        withToolRound -> withToolRound = false
        else -> pairs = pairs.drop(1)
      }
    }
  }

  /**
   * La storia lunga (4.0, F9.10e; scelta di Alessio del 27/11): il riassunto dei turni vecchi, se c'e', poi **ogni scambio
   * com'e' partito** ([Exchange.messages]): la domanda col suo contesto, le chiamate e i risultati dei tool interi, la
   * risposta intera. Niente tetto di scambi, niente risposte accorciate: la storia di una domanda e' quella della domanda
   * prima piu' lo scambio nuovo, in coda, e i fornitori riprendono dalla cache tutto quello che c'era gia'. Quanta ne entra lo
   * decide [foldPoint]. Gli allegati dell'utente tornano interi solo con l'ultimo scambio; dopo, una riga dice che c'erano.
   */
  fun replay(conversation: Conversation, language: String = "it"): List<Message> = replay(conversation, language, null)

  /**
   * F8.123c (AI-50) · [replay] con [earlier], la riga che prende il posto di un allegato di uno scambio vecchio: in una
   * domanda non fidata l'orchestratore la chiude nel blocco `<file-…>`, perche' il nome del file e' dato.
   */
  internal fun replay(conversation: Conversation, language: String, frame: HistoryFrame?): List<Message> {
    val covered = covered(conversation)
    val out = mutableListOf<Message>()
    summaryMessage(conversation, covered, language, frame)?.let { out += it }
    val exchanges = conversation.exchanges
    for (index in covered until exchanges.size) {
      out += replayOf(exchanges[index], index == exchanges.lastIndex, language, conversation.lastToolRound, frame)
    }
    return out
  }

  /**
   * Uno scambio come torna nella storia lunga (4.0, F9.10e): i suoi [Exchange.messages], con le parti binarie degli
   * allegati al posto loro solo se e' l'[last] (il piu' recente); se l'app l'ha ricostruito senza messaggi, la domanda e la
   * risposta intere (e, per l'ultimo, il [toolRound] che l'app avesse rimesso in `Conversation.lastToolRound`).
   */
  fun replayOf(exchange: Exchange, last: Boolean, language: String = "it", toolRound: List<Message> = emptyList()): List<Message> =
    replayOf(exchange, last, language, toolRound, null)

  /**
   * F8.123c · [replayOf] con [frame] per una domanda non fidata (vedi [replay]): F8.123d, i blocchi dello scambio col
   * sigillo di adesso, e la riga di un allegato di prima nel suo blocco.
   */
  internal fun replayOf(
    exchange: Exchange,
    last: Boolean,
    language: String,
    toolRound: List<Message>,
    frame: HistoryFrame?,
  ): List<Message> {
    val fix: (Message) -> Message = { m -> frame?.message(m, exchange.fence) ?: m }
    if (exchange.messages.isEmpty()) {
      // R36 · P-30a: una domanda o una risposta vuote (un turno orfano importato) non diventano messaggi vuoti.
      val text = questionOf(exchange, frame)
      val question = when {
        last && exchange.attachments.isNotEmpty() -> Message.User(listOfNotNull(text?.let(ContentPart::Text)) + exchange.attachments)
        text != null -> Message.User(text)
        else -> null
      }
      return listOfNotNull(question) + (if (last) toolRound.map(fix) else emptyList()) +
        listOfNotNull(answerOf(exchange)?.let { Message.Assistant(text = it) })
    }
    if (last) return exchange.messages.map(fix)
    val earlier = frame?.earlier
    // Prima i blocchi col sigillo di adesso, poi le righe nuove degli allegati (gia' col sigillo di adesso).
    return exchange.messages.map(fix).map { message ->
      if (message is Message.User && message.hasBinaryParts) {
        Message.User(
          message.parts.map { part ->
            if (part.isText) part else ContentPart.Text(earlier?.invoke(part) ?: AiPrompts.attachmentEarlier(language, part.displayName))
          },
        )
      } else {
        message
      }
    }
  }

  /**
   * Fin dove riassumere (4.0, F9.10e): quanti scambi, dal primo, devono finire nel riassunto perche' la storia stia in
   * [budgetTokens]. Se ci sta gia', quelli che il riassunto copre adesso (niente da fare). Se no, si riassume dal piu'
   * vecchio finche' il resto, col posto per il riassunto ([summaryTokens]), sta in [keepShare] del budget: cosi' il
   * riassunto si riscrive di rado, e fra un riassunto e l'altro la storia cresce solo in coda. L'ultimo scambio non si
   * riassume mai: e' quello di "modificalo".
   */
  fun foldPoint(
    conversation: Conversation,
    budgetTokens: Int,
    language: String = "it",
    summaryTokens: Int = 700,
    keepShare: Double = 0.5,
    /** F9.13: il servizio e il modello, per pesare gli allegati come li legge lui ([AiFileTokens.part]). */
    provider: ProviderId? = null,
    model: String? = null,
  ): Int {
    val exchanges = conversation.exchanges
    val covered = covered(conversation)
    if (exchanges.size - covered <= 1) return covered
    val costs = exchanges.indices.map { index -> estimateTokens(replayOf(exchanges[index], index == exchanges.lastIndex, language, conversation.lastToolRound), provider, model) }
    var rest = costs.drop(covered).sum()
    val summary = summaryMessage(conversation, covered, language)?.let { estimateTokens(listOf(it)) } ?: 0
    if (summary + rest <= budgetTokens) return covered
    val target = (budgetTokens * keepShare).toInt()
    var fold = covered
    while (fold < exchanges.lastIndex && rest + summaryTokens > target) {
      rest -= costs[fold]
      fold++
    }
    return fold
  }

  /** Quanti scambi copre il riassunto della conversazione: 0 se non c'e', o se gli scambi non sono piu' quelli (4.0, F9.10e). */
  fun covered(conversation: Conversation): Int {
    val summary = conversation.summary ?: return 0
    val count = summary.exchanges
    if (count <= 0 || count > conversation.exchanges.size) return 0
    val last = conversation.exchanges[count - 1]
    return if (last.atMillis == summary.lastAtMillis && last.question == summary.lastQuestion) count else 0
  }

  /**
   * Il testo da riassumere (4.0, F9.10e): il riassunto di prima, se c'e', poi gli scambi [exchanges] in chiaro (la domanda,
   * gli strumenti usati con l'inizio dei loro risultati, la risposta intera). E' l'ingresso della chiamata del riassunto.
   */
  fun transcript(previous: String?, exchanges: List<Exchange>, language: String = "it"): String = buildString {
    val italian = language == "it"
    previous?.takeIf { p -> p.isNotBlank() }?.let { p -> append(if (italian) "Riassunto di prima:\n" else "Earlier summary:\n").append(p.trim()).append("\n\n") }
    exchanges.forEach { exchange ->
      append(if (italian) "Utente: " else "User: ").append(exchange.question.trim()).append('\n')
      exchange.messages.filterIsInstance<Message.ToolResult>().forEach { result ->
        append(if (italian) "(strumento " else "(tool ").append(result.name).append(": ")
          .append(result.content.replace('\n', ' ').take(TRANSCRIPT_TOOL_CHARS).trim()).append(")\n")
      }
      append(if (italian) "Assistente: " else "Assistant: ").append(exchange.answer.trim()).append("\n\n")
    }
  }.trim()

  /**
   * Il riassunto senza modello (4.0, F9.10e): quando la chiamata del riassunto non riesce, le domande e l'inizio delle
   * risposte, in righe. Anche lui si scrive una volta e poi resta.
   */
  fun digest(previous: String?, exchanges: List<Exchange>, maxChars: Int = 2_400, language: String = "it"): String {
    val italian = language == "it"
    val lines = exchanges.map { exchange ->
      "- " + (if (italian) "D: " else "Q: ") + exchange.question.replace('\n', ' ').trim().take(DIGEST_QUESTION_CHARS) +
        (if (italian) " — R: " else " — A: ") + exchange.answer.replace('\n', ' ').trim().take(DIGEST_ANSWER_CHARS)
    }
    val head = previous?.trim()?.takeIf { p -> p.isNotEmpty() }
    // Se non ci sta tutto restano le righe piu' recenti: il riassunto di prima e' il primo a cedere.
    val kept = ArrayDeque<String>()
    var length = 0
    for (line in lines.asReversed()) {
      if (kept.isNotEmpty() && length + line.length + 1 > maxChars) break
      kept.addFirst(line)
      length += line.length + 1
    }
    val body = kept.joinToString("\n")
    return if (head != null && head.length + body.length + 1 <= maxChars) head + "\n" + body else body
  }

  /**
   * La storia corta per una richiesta che non ci stava (4.0, F9.10e, l'accorciamento di [FailoverDecision.TrimAndRetry]):
   * il riassunto, poi le coppie domanda/risposta piu' recenti che stanno in [budgetTokens], senza contesto, senza traffico
   * tool e senza allegati. Almeno l'ultima.
   */
  fun shortened(conversation: Conversation, budgetTokens: Int, language: String = "it"): List<Message> =
    shortened(conversation, budgetTokens, language, null)

  /** F8.123d · [shortened] con [frame] per una domanda non fidata: le domande col sigillo di adesso, il riassunto nel suo blocco. */
  internal fun shortened(conversation: Conversation, budgetTokens: Int, language: String, frame: HistoryFrame?): List<Message> {
    val covered = covered(conversation)
    val summary = summaryMessage(conversation, covered, language, frame)
    // R36 · P-30a: la domanda e la risposta che ci sono (anche dai messaggi dello scambio); un turno orfano resta a meta'.
    val pairs = conversation.exchanges.drop(covered).map { exchange ->
      listOfNotNull(questionOf(exchange, frame)?.let { Message.User(it) }, answerOf(exchange)?.let { Message.Assistant(text = it) })
    }.filter { it.isNotEmpty() }
    val kept = ArrayDeque<List<Message>>()
    var tokens = summary?.let { estimateTokens(listOf(it)) } ?: 0
    for (pair in pairs.asReversed()) {
      val cost = estimateTokens(pair)
      if (kept.isNotEmpty() && tokens + cost > budgetTokens) break
      kept.addFirst(pair)
      tokens += cost
    }
    return listOfNotNull(summary) + kept.flatten()
  }

  /**
   * R36 · P-30a · La domanda di [exchange] per la storia corta ([compact], [shortened]) e per [replayOf] senza messaggi:
   * [Exchange.question] quando non e' bianca; se lo e' (un turno orfano importato, una domanda col solo allegato) e lo
   * scambio ha i suoi [Exchange.messages], il testo del messaggio dell'utente com'e' partito (col sigillo di adesso, con
   * [frame]); altrimenti null. Mai un `Message.User("")`: i fornitori rispondono 400 a un testo vuoto.
   */
  private fun questionOf(exchange: Exchange, frame: HistoryFrame?): String? {
    if (exchange.question.isNotBlank()) return frame?.text(exchange.question, exchange.fence) ?: exchange.question
    val sent = exchange.messages.firstOrNull { it is Message.User } ?: return null
    return ((frame?.message(sent, exchange.fence) ?: sent) as Message.User).text.takeIf { it.isNotBlank() }
  }

  /**
   * R36 · P-30a · La risposta di [exchange]: [Exchange.answer] quando non e' bianca; se lo e' (un turno orfano, una
   * risposta fatta solo di chip) la risposta finale dei suoi [Exchange.messages], com'e' arrivata; altrimenti null. Mai un
   * `Message.Assistant("")`.
   */
  private fun answerOf(exchange: Exchange): String? {
    if (exchange.answer.isNotBlank()) return exchange.answer
    val final = exchange.messages.lastOrNull { it is Message.Assistant && it.toolCalls.isEmpty() } as Message.Assistant?
    return final?.text?.takeIf { it.isNotBlank() }
  }

  /**
   * R36 · P-30a · Il traffico tool di [exchange] dai suoi [Exchange.messages]: quello che sta fra il messaggio dell'utente e
   * la risposta finale (le chiamate coi loro risultati, le righe dei file letti), come l'ha letto il modello. Una parte
   * binaria rimasta diventa il suo testo; un messaggio dell'utente senza testo cade. Vuoto senza messaggi.
   */
  private fun toolRoundOf(exchange: Exchange): List<Message> {
    val messages = exchange.messages
    val start = messages.indexOfFirst { it is Message.User }
    if (start < 0) return emptyList()
    val final = messages.indexOfLast { it is Message.Assistant && it.toolCalls.isEmpty() }
    val end = if (final > start) final else messages.size
    return messages.subList(start + 1, end).mapNotNull { message ->
      when {
        message !is Message.User || !message.hasBinaryParts -> message
        message.text.isNotBlank() -> Message.User(message.text)
        else -> null
      }
    }
  }

  /** F8.123d: con [frame] (una domanda non fidata) il testo del riassunto, del modello o dell'engine, sta nel suo blocco. */
  private fun summaryMessage(conversation: Conversation, covered: Int, language: String, frame: HistoryFrame? = null): Message.User? =
    conversation.summary?.takeIf { covered > 0 }?.let { Message.User(AiPrompts.historySummary(language, frame?.summary?.invoke(it.text) ?: it.text, covered)) }

  private const val TRANSCRIPT_TOOL_CHARS = 600
  private const val DIGEST_QUESTION_CHARS = 200
  private const val DIGEST_ANSWER_CHARS = 400

  /**
   * I gettoni stimati di [messages]. F9.13: gli allegati pesano per quello che sono, per il servizio [provider] e il
   * modello [model] ([AiFileTokens.part]: una foto, un PDF per le sue pagine), non piu' 4.000 caratteri l'uno.
   */
  fun estimateTokens(messages: List<Message>, provider: ProviderId? = null, model: String? = null): Int =
    (messages.sumOf { chars(it, provider, model) } / CHARS_PER_TOKEN).toInt() + messages.size * 4

  fun estimateTokens(text: String): Int = (text.length / CHARS_PER_TOKEN).toInt()

  private fun chars(message: Message, provider: ProviderId?, model: String?): Int = when (message) {
    is Message.System -> message.text.length
    // F9.13: un'immagine o un documento pesano per quello che sono e per chi li legge (una stima, non un conto).
    is Message.User -> message.text.length + message.parts.filter { !it.isText }.sumOf { (AiFileTokens.part(it, provider, model) * CHARS_PER_TOKEN).toInt() }
    is Message.Assistant -> (message.text?.length ?: 0) + message.toolCalls.sumOf { it.name.length + it.arguments.toString().length + 12 }
    is Message.ToolResult -> message.content.length + message.name.length + 12
  }
}
