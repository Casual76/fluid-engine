package dev.antigravity.fluidengine.ai.bridge.assist

// F9.1 · Il contratto inverso: un'app chiede a PampAI e riceve la risposta. Qui i tipi che attraversano il confine,
// visti dall'app (la richiesta, la pagina, il risultato) e dall'ospite (la chiamata verificata e l'esecutore).
// Il contratto per intero: `skill/fluid-engine/references/moduli/ai-bridge.md`, sezione «L'assistenza».

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.net.URI
import java.net.URISyntaxException

/**
 * Cosa l'app chiede a PampAI: il tipo ([kind]), il testo (la domanda, o il testo da riscrivere o riassumere) e, per
 * riscrivere e riassumere, lo stile. I valori sono testi e non un enum: un compito nuovo si aggiunge senza rompere chi
 * c'era, e un ospite che non lo conosce risponde `needs_update`.
 *
 * Gli stili sono quelli di Writing Tools di Apple Intelligence (iOS 18.1+, presenti in iOS 26: Correggi, Riscrivi,
 * Cordiale, Professionale, Breve; Riassunto, Punti chiave, Elenco, Tabella). Fiducia alta sull'elenco.
 *
 * **F8.63 · gli strumenti di scrittura della tastiera (K-02, protocollo 5).** Solo in una richiesta con `history`
 * (`AiAssistRequest.history`): lo stile [StyleClarify] («Rendi più chiaro»), [StyleCustom] con l'[instruction] libera
 * («Riscrivi con un'istruzione»), il compito [KindTranslate] con la lingua di arrivo ([targetLanguage]) e quella di
 * partenza ([textLanguage], o rilevata). La lingua del testo è separata da quella dell'interfaccia
 * (`AiAssistRequest.language`, le frasi e gli errori).
 *
 * @param instruction K-02: l'istruzione di [StyleCustom], al più [MaxInstructionChars] caratteri, scritta dall'utente.
 *   Il testo da riscrivere resta un dato: le istruzioni nascoste dentro non valgono (`AiAssistWriting`).
 * @param textLanguage K-02: la lingua del testo in BCP-47 («it», «en-GB»), se l'app la sa (la tastiera attiva); per
 *   [KindTranslate] la lingua di partenza. Null: la rileva PampAI, e torna in `AiAssistProgress.textLanguage`.
 * @param targetLanguage K-02: per [KindTranslate], la lingua di arrivo in BCP-47.
 */
data class AiAssistTask(
  val kind: String,
  val text: String,
  val style: String? = null,
  val instruction: String? = null,
  val textLanguage: String? = null,
  val targetLanguage: String? = null,
) {
  /** Serve il protocollo 5 (K-02): un compito, uno stile o un campo che il 3 e il 4 non conoscono. */
  internal val needsV5: Boolean
    get() = kind !in Kinds || (kind == KindRewrite && style != null && style !in RewriteStyles) ||
      instruction != null || textLanguage != null || targetLanguage != null

  companion object {
    /** Una domanda libera. Ambito [AiAssistPolicy.ScopeAnswer]. */
    const val KindAnswer = "answer"

    /** Riscrivere un testo dell'utente con uno stile `Style*`. Ambito [AiAssistPolicy.ScopeRewrite]. */
    const val KindRewrite = "rewrite"

    /** Riassumere un testo in una forma `Form*`. Ambito [AiAssistPolicy.ScopeSummarize]. */
    const val KindSummarize = "summarize"

    /** Correggi: ortografia e grammatica, senza cambiare il tono. */
    const val StyleProofread = "proofread"

    /** Riscrivi: lo stesso significato, parole nuove. */
    const val StyleRewrite = "rewrite"

    /** Cordiale. */
    const val StyleFriendly = "friendly"

    /** Professionale. */
    const val StyleProfessional = "professional"

    /** Breve. */
    const val StyleConcise = "concise"

    /** Un riassunto in un paragrafo. */
    const val FormSummary = "summary"

    /** I punti chiave, uno per riga. */
    const val FormKeyPoints = "key_points"

    /** Un elenco. */
    const val FormList = "list"

    /** Una tabella. */
    const val FormTable = "table"

    /**
     * K-02 · Tradurre un testo dell'utente nella lingua [targetLanguage] (BCP-47). Solo nel protocollo 5, ambito
     * [AiAssistPolicy.ScopeTranslate].
     */
    const val KindTranslate = "translate"

    /** K-02 · Rendi più chiaro: più chiaro e riordinato, **nessun contenuto tolto**. Solo nel protocollo 5. */
    const val StyleClarify = "clarify"

    /** K-02 · Riscrivi con l'[instruction] dell'utente. Solo nel protocollo 5. */
    const val StyleCustom = "custom"

    /** K-02 · Il tetto dell'istruzione di [StyleCustom]. */
    const val MaxInstructionChars = 500

    /** I compiti che conoscono il protocollo 3 e il 4. */
    val Kinds: Set<String> = setOf(KindAnswer, KindRewrite, KindSummarize)

    /**
     * K-02 · I compiti di `assist_ask` nel protocollo 5: quelli di prima e [KindTranslate]. [KindDictate] non ci sta: la
     * dettatura ha il suo metodo (`dictate`, F8.64).
     */
    val KindsV5: Set<String> = Kinds + KindTranslate

    /**
     * F8.64 (K-01) · La pulizia di una dettatura, come la vede l'esecutore di PampAI (`AiAssistCall.task`): [text] e' il
     * testo grezzo, [style] uno di `AiAssistDictation.Styles`. Ambito [AiAssistPolicy.ScopeDictate]. Non passa da
     * `assist_ask`: l'app la manda con `AiAssistClient.dictate`, e l'ospite chiama l'esecutore col turno gia' montato
     * (`AiAssistDictation.prompt`), sempre con `history = none`.
     */
    const val KindDictate = "dictate"

    /** Gli stili di [KindRewrite], nell'ordine di Writing Tools. */
    val RewriteStyles: List<String> = listOf(StyleProofread, StyleRewrite, StyleFriendly, StyleProfessional, StyleConcise)

    /** K-02 · Gli stili di [KindRewrite] nel protocollo 5: quelli di Writing Tools, [StyleClarify] e [StyleCustom]. */
    val WritingStyles: List<String> = RewriteStyles + StyleClarify + StyleCustom

    /** Le forme di [KindSummarize], nell'ordine di Writing Tools. */
    val SummaryForms: List<String> = listOf(FormSummary, FormKeyPoints, FormList, FormTable)

    fun answer(question: String): AiAssistTask = AiAssistTask(KindAnswer, question)

    fun rewrite(text: String, style: String = StyleRewrite): AiAssistTask = AiAssistTask(KindRewrite, text, style)

    fun summarize(text: String, form: String = FormSummary): AiAssistTask = AiAssistTask(KindSummarize, text, form)

    /** K-02 · Correggi: solo ortografia, grammatica e punteggiatura (D-04), nella lingua [textLanguage] se si sa. */
    fun proofread(text: String, textLanguage: String? = null): AiAssistTask = AiAssistTask(KindRewrite, text, StyleProofread, textLanguage = textLanguage)

    /** K-02 · Rendi più chiaro. */
    fun clarify(text: String, textLanguage: String? = null): AiAssistTask = AiAssistTask(KindRewrite, text, StyleClarify, textLanguage = textLanguage)

    /** K-02 · Riscrivi con un'istruzione libera ([MaxInstructionChars] al più). */
    fun rewriteWith(text: String, instruction: String, textLanguage: String? = null): AiAssistTask =
      AiAssistTask(KindRewrite, text, StyleCustom, instruction = instruction, textLanguage = textLanguage)

    /** K-02 · Traduci in [to] (BCP-47), dalla lingua [from] se si sa (altrimenti la rileva PampAI). */
    fun translate(text: String, to: String, from: String? = null): AiAssistTask =
      AiAssistTask(KindTranslate, text, textLanguage = from, targetLanguage = to)
  }
}

/**
 * K-05 · Il testo del campo in cui l'utente scrive, da aggiungere a una domanda (Chiedi ad Aria della tastiera). **Solo
 * col sì di quella domanda**: [ofThisQuestion] da' null se l'utente non ha acceso «Testo del campo» per questa domanda,
 * e l'app non ha altro modo di farlo. Il sì non passa da una domanda all'altra.
 *
 * Arriva al modello solo come **dato**, dentro la domanda montata dall'ospite (`AiAssistPrompt`), e **non si salva**:
 * nemmeno in una chat con `history = full` (PampAI tiene la domanda e la risposta, non il campo). Una domanda dopo,
 * senza il sì, non lo vede. Il turno intero, domanda e campo, sta sotto i 24.000 caratteri (`AiAssistLimits.maxInputChars`).
 */
class AiAssistField internal constructor(val text: String) {
  override fun equals(other: Any?): Boolean = other is AiAssistField && other.text == text
  override fun hashCode(): Int = text.hashCode()

  /** Il testo del campo non va nei log. */
  override fun toString(): String = "AiAssistField(chars=${text.length})"

  companion object {
    /**
     * Il campo per **questa** domanda: [yesForThisQuestion] e' il sì dato per questa domanda (il chip «Testo del campo»
     * acceso); falso, o un campo vuoto, danno null. I caratteri di controllo si tolgono, gli a capo restano.
     */
    fun ofThisQuestion(text: String?, yesForThisQuestion: Boolean): AiAssistField? {
      if (!yesForThisQuestion || text == null) return null
      val clean = clean(text)
      return if (clean.isBlank()) null else AiAssistField(clean)
    }

    private val Control = Regex("[\\p{Cc}&&[^\\n\\t]]")

    internal fun clean(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n').replace(Control, "")
  }
}

/**
 * La pagina che l'utente ha davanti, scritta dall'app (`assistente-vede-la-pagina`): un titolo, un tipo facoltativo,
 * le righe visibili e la selezione. **Nient'altro**: il formato non ha posto per identificativi, indirizzi o dati
 * nascosti. Corta per costruzione: ogni campo ha un tetto e il totale non supera [MaxTotalChars] caratteri (circa 600
 * gettoni); ciò che sfora si taglia, prima la coda delle righe e poi la selezione, e [truncated] lo dice. I caratteri di
 * controllo si tolgono, gli spazi si ricompattano (nella selezione restano gli a capo).
 *
 * Parte solo dentro una domanda (`AiAssistRequest.page`), solo col sì dell'utente per quell'app, e il chip «Questa
 * pagina» di `engine-ai-ui` ne mostra [preview], lo stesso testo che passa.
 *
 * I tetti sono «a occhio» (26/11/2026): un titolo di una riga, le righe di una schermata di telefono, una selezione di
 * qualche paragrafo.
 */
class AiAssistPage(
  title: String,
  lines: List<String> = emptyList(),
  selection: String? = null,
  kind: String? = null,
  address: String? = null,
) {
  val title: String
  val lines: List<String>
  val selection: String?
  val kind: String?

  /** F8.122: indirizzo F8.12 per riaprire la pagina nell'app che chiama. Vale lo stesso sì della pagina. */
  val address: String? = pageAddress(address)

  /** Vero se qualcosa e' stato tagliato per stare nei tetti. */
  val truncated: Boolean

  init {
    var cut = false
    fun clip(value: String, max: Int): String = if (value.length <= max) value else { cut = true; value.take(max - 1).trimEnd() + "…" }
    this.title = clip(oneLine(title), MaxTitleChars)
    this.kind = kind?.let { clip(oneLine(it), MaxKindChars) }?.takeIf { it.isNotEmpty() }
    val cleanLines = lines.map { oneLine(it) }.filter { it.isNotEmpty() }
    if (cleanLines.size > MaxLines) cut = true
    val kept = ArrayList<String>()
    var total = this.title.length + (this.kind?.length ?: 0)
    for (line in cleanLines.take(MaxLines)) {
      val clipped = clip(line, MaxLineChars)
      if (total + clipped.length > MaxTotalChars) { cut = true; break }
      kept += clipped
      total += clipped.length
    }
    this.lines = java.util.Collections.unmodifiableList(kept)
    val room = (MaxTotalChars - total).coerceAtLeast(0)
    this.selection = selection?.let { multiLine(it) }?.takeIf { it.isNotEmpty() }?.let { sel ->
      val max = minOf(MaxSelectionChars, room)
      when {
        max <= 1 -> { cut = true; null }
        else -> clip(sel, max)
      }
    }
    this.truncated = cut
  }

  /** Quanti caratteri passano in tutto. */
  val length: Int get() = title.length + (kind?.length ?: 0) + lines.sumOf { it.length } + (selection?.length ?: 0)

  /**
   * Il testo che passa a PampAI, come lo legge una persona: il titolo, le righe e la selezione. Lo mostra il chip
   * «Questa pagina» quando si chiede cosa passa.
   */
  fun preview(): String = buildString {
    append(title)
    lines.forEach { append('\n').append("• ").append(it) }
    selection?.let { append("\n\n«").append(it).append('»') }
  }

  override fun equals(other: Any?): Boolean =
    other is AiAssistPage && other.title == title && other.lines == lines && other.selection == selection &&
      other.kind == kind && other.address == address

  override fun hashCode(): Int {
    val textHash = ((title.hashCode() * 31 + lines.hashCode()) * 31 + (selection?.hashCode() ?: 0)) * 31 + (kind?.hashCode() ?: 0)
    return address?.let { textHash * 31 + it.hashCode() } ?: textHash
  }

  override fun toString(): String = "AiAssistPage(title=$title, lines=${lines.size}, selection=${selection?.length ?: 0}, truncated=$truncated)"

  companion object {
    const val MaxTitleChars = 120
    const val MaxKindChars = 40
    const val MaxLines = 8
    const val MaxLineChars = 160
    const val MaxSelectionChars = 2_000
    const val MaxTotalChars = 2_400

    private val NonPageSchemes = setOf("http", "file", "content", "intent", "android-app")
    private const val MaxAddressChars = 2_048

    private fun pageAddress(value: String?): String? {
      if (value.isNullOrEmpty() || value.length > MaxAddressChars) return null
      val uri = try {
        URI(value)
      } catch (_: URISyntaxException) {
        return null
      }
      val scheme = uri.scheme?.lowercase() ?: return null
      if (uri.host == null || uri.rawUserInfo != null || uri.port != -1 || uri.rawFragment != null || scheme in NonPageSchemes) return null
      val decoded = "$scheme://${uri.authority}${uri.path}" + uri.query?.let { "?$it" }.orEmpty()
      if (Control.containsMatchIn(decoded) || '\n' in decoded) return null
      return value.takeIf { AiAssistRedaction.scrub(it) == it && AiAssistRedaction.scrub(decoded) == decoded }
    }

    private val Control = Regex("[\\p{Cc}\\p{Cf}&&[^\\n]]")
    private val Spaces = Regex("[ \\t\\u00A0]+")

    private fun oneLine(value: String): String =
      value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').replace(Control, "").replace(Spaces, " ").trim()

    private fun multiLine(value: String): String =
      value.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ').replace(Control, "").replace(Spaces, " ")
        .replace(Regex("\\n{3,}"), "\n\n").trim()
  }
}

/** F8.122: il contesto in cui l'app ha avviato la domanda (per esempio un riepilogo programmato). */
object AiAssistOrigin {
  const val Foreground = "foreground"
  const val Background = "background"

  internal fun of(value: String?): String = if (value == Background) Background else Foreground
}

/**
 * Una domanda a PampAI.
 *
 * @param page la pagina, solo se l'utente ha lasciato acceso il chip «Questa pagina» (e PampAI ha il sì per l'app).
 * @param tools quali tool usa PampAI: [ToolsCaller] (di serie: i tool dell'app che chiama sono la base, le altre app
 *   restano raggiungibili ma non caricate, nota di Alessio su `connettori-mcp`), [ToolsCallerOnly], [ToolsNone].
 * @param timeoutMillis il tempo massimo; PampAI lo tiene fra 1 e 120 secondi. Con un file conta **dalla ricevuta**
 *   (l'evento `attachment received`), non dall'invio.
 * @param chat F9.13 (protocollo 4): la chat della domanda, [AiAssistChat.New] (nasce col [file]) o
 *   [AiAssistChat.Existing]. Una domanda con una chat o un file passa **solo** da `AiAssistClient.start`; `ask` resta per
 *   le domande di testo della 3. Nella versione 1 solo [AiAssistTask.KindAnswer], senza pagina, e gli strumenti li
 *   decide PampAI: dall'app **nessuno**.
 * @param file F9.13: il file della domanda, con una chat nuova o per un **rimando** nella stessa chat (§ 8.4).
 * @param language la lingua **dell'interfaccia**: delle frasi fisse di stato e degli errori. La lingua del testo e' un'altra
 *   cosa (`AiAssistTask.textLanguage`, K-02). F8.86: di serie la lingua del telefono ([FluidLanguage.current]: `it` su un
 *   telefono in italiano, `en` su tutti gli altri), non piu' `it` fisso; va sempre nel campo `lang` del messaggio, come
 *   prima, e una PampAI di prima capisce sia `it` sia `en`.
 * @param history F8.63 (K-05, protocollo 5): cosa resta in PampAI di questa domanda. [HistoryNone]: **niente** (nessun turno
 *   durevole, nessuna voce in «Dalle app», nemmeno se la domanda va in errore; niente chat). [HistoryFull]: la domanda
 *   crea ([AiAssistChat.New], anche senza file) o allunga ([AiAssistChat.Existing]) una chat di testo dell'app, che si
 *   riprende in PampAI (`AiAssistClient.openChatIntent`); solo per [AiAssistTask.KindAnswer] e solo da `start`. Null: la
 *   domanda della 3 o della 4, come prima. Con `history` la domanda parte **solo** verso un PampAI che parla il 5:
 *   uno di prima riceve niente, e l'app mostra «Aggiorna PampAI».
 * @param field K-05: il testo del campo, solo col sì di questa domanda ([AiAssistField.ofThisQuestion]); serve `history`.
 * @param origin F8.122: [AiAssistOrigin.Background] per una domanda avviata in sottofondo. Valgono gli stessi sì e limiti.
 * @param untrusted F8.123 (M-15 di Mail, P-02 di PampAI): la domanda porta testo arrivato **da fuori** (una mail
 *   ricevuta, un allegato, gli estratti di una ricerca): l'app lo mette domanda per domanda, nel dubbio vero. Allora
 *   valgono **solo le letture dell'app che chiede**: nessuna azione, neanche confermata; niente strumenti delle altre app
 *   o di PampAI, connettori, rete, memoria (`AiAssistToolRules`). Lo fa valere l'engine, non il testo: e' un campo a se'
 *   sul filo, che niente dentro la domanda puo' togliere. Una domanda non fidata parte **solo** verso un PampAI che lo
 *   capisce (la capacita' `assist_untrusted`); a uno di prima non arriva niente, e l'app riceve `needs_update` con
 *   `needs = [untrusted]`. Falso (di serie): come prima.
 */
data class AiAssistRequest(
  val task: AiAssistTask,
  val page: AiAssistPage? = null,
  val tools: String = ToolsCaller,
  val language: String = FluidLanguage.current.tag,
  val timeoutMillis: Long = DefaultTimeoutMillis,
  val chat: AiAssistChat? = null,
  val file: AiAssistFile? = null,
  val history: String? = null,
  val field: AiAssistField? = null,
  val origin: String = AiAssistOrigin.Foreground,
  val untrusted: Boolean = false,
  /** R38 · P-35: opzioni immagini per la tastiera (solo protocollo 5 e `assist_images`). */
  val images: AiAssistImageOptions? = null,
  /** R38 · P-35 (H3): ricerca web di testo per la tastiera (solo protocollo 5 e `assist_web`). */
  val web: AiAssistWebOptions? = null,
) {
  /** La firma della R37, senza [images] e [web]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    task: AiAssistTask,
    page: AiAssistPage? = null,
    tools: String = ToolsCaller,
    language: String = FluidLanguage.current.tag,
    timeoutMillis: Long = DefaultTimeoutMillis,
    chat: AiAssistChat? = null,
    file: AiAssistFile? = null,
    history: String? = null,
    field: AiAssistField? = null,
    origin: String = AiAssistOrigin.Foreground,
    untrusted: Boolean = false,
  ) : this(task, page, tools, language, timeoutMillis, chat, file, history, field, origin, untrusted, null, null)

  /** La `copy` della R37, senza [images] e [web] (che restano quelli di questa richiesta): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    task: AiAssistTask = this.task,
    page: AiAssistPage? = this.page,
    tools: String = this.tools,
    language: String = this.language,
    timeoutMillis: Long = this.timeoutMillis,
    chat: AiAssistChat? = this.chat,
    file: AiAssistFile? = this.file,
    history: String? = this.history,
    field: AiAssistField? = this.field,
    origin: String = this.origin,
    untrusted: Boolean = this.untrusted,
  ): AiAssistRequest = AiAssistRequest(task, page, tools, language, timeoutMillis, chat, file, history, field, origin, untrusted, images, web)

  /** La domanda del protocollo 5 (K-05): porta `history`. */
  internal val v5: Boolean get() = history != null

  /** La domanda usa qualcosa che esiste solo nel 5 (K-02, K-05, P-35). */
  internal val needsV5: Boolean get() = task.needsV5 || this.field != null || images != null || web != null

  companion object {
    const val ToolsCaller = "caller"
    const val ToolsCallerOnly = "caller_only"
    const val ToolsNone = "none"

    /**
     * R38 · P-35 · Modalita' degli strumenti della tastiera (`assist_images`, `assist_web`), impostata **solo
     * dall'ospite**: un'app che scrive `"tools": "keyboard"` nella richiesta riceve `needs_update` (V3-4).
     */
    const val ToolsKeyboard = "keyboard"

    /** I soli valori di `tools` che un client puo' scrivere nella richiesta (mai [ToolsKeyboard]). */
    internal val ClientTools: Set<String> = setOf(ToolsCaller, ToolsCallerOnly, ToolsNone)

    /** 60 s: a occhio (26/11/2026), una risposta con due giri di tool. Il tetto dell'ospite e' 120 s. */
    const val DefaultTimeoutMillis = 60_000L

    /** K-05 · Non resta niente: dettatura, strumenti di scrittura, incognito, campi privati (D-16). */
    const val HistoryNone = "none"

    /** K-05 · La domanda crea o allunga una chat di testo dell'app in PampAI (Chiedi ad Aria, D-16). */
    const val HistoryFull = "full"

    /** I valori di `history` che questa versione conosce. */
    val Histories: Set<String> = setOf(HistoryNone, HistoryFull)
  }
}

/**
 * La riga di cosa fa PampAI (F9.4, R4). [line] e' una **frase fissa** dell'engine (`AiStatusPhrases`: «Leggo il
 * meteo», «Ci ragiono…»), mai testo libero del modello o di un tool; [app] e' l'app di cui PampAI usa gli strumenti,
 * per l'icona (Fluid Weather accanto a «Leggo il meteo»).
 *
 * Dalla R4, in coda: [kind] dice se PampAI pensa o usa uno strumento (`AiStatusPhrases.KindThinking`, `KindTool`;
 * null da un PampAI di prima); [icon] e' la chiave del glifo da disegnare quando l'icona dell'app non c'e' (`weather`,
 * `grades`, `calendar`…); [thought] e [title] sono il **riassunto del ragionamento**, quando il modello lo da' (il
 * testo a paragrafi e il titolo in grassetto con cui comincia): testo del modello come la risposta, senza chiavi e
 * senza nomi di modelli o fornitori (se ne compare uno, il riassunto non esce). La riga chiusa ne mostra solo l'inizio;
 * la sequenza aperta (`AiAssistProgress.steps`) tutto. In Compose: `FluidAssistantReasoning` di `engine-ai-ui`.
 */
data class AiAssistStatusLine(
  val line: String,
  val app: String? = null,
  val kind: String? = null,
  val icon: String? = null,
  val thought: String? = null,
  val title: String? = null,
) {
  /** PampAI pensa (non usa uno strumento). */
  val thinking: Boolean get() = kind == AiStatusPhrases.KindThinking

  /** Lo stesso, come passo della sequenza. */
  fun step(): AiStatusStep = AiStatusStep(
    kind = kind ?: if (app != null) AiStatusPhrases.KindTool else AiStatusPhrases.KindThinking,
    line = line,
    app = app,
    icon = icon,
    title = title,
    text = thought,
  )
}

/** La ricevuta di un'azione fatta durante la domanda: una riga, l'app, l'esito. */
data class AiAssistReceipt(val line: String, val app: String? = null, val outcome: String = OutcomeDone) {
  companion object {
    const val OutcomeDone = "done"

    /** L'effetto non e' certo (una risposta persa): da verificare nell'app, mai da ripetere da soli. */
    const val OutcomeUncertain = "uncertain"
    const val OutcomeFailed = "failed"
  }
}

/**
 * Un errore dell'assistenza: un **codice fisso**, mai il testo di un'eccezione o di un fornitore (che potrebbe portare
 * una chiave). Le parole le mette l'engine ([message]).
 *
 * @param retryAfterMillis per [LimitReached] e [Busy], quando si sa.
 * @param reason per [NotReady], la riga di PampAI («aggiungi una chiave»), corta e ripulita.
 * @param needs per [ConsentRequired] (F9.1b): quali sì mancano, [NeedsApp] (la prima volta che l'app usa PampAI) e/o
 *   [NeedsPage] (la pagina), e da F9.13 [NeedsFile] (i file). L'app apre la domanda di PampAI con
 *   `AiAssistClient.consentIntent(page = NeedsPage in needs, file = NeedsFile in needs)`: un foglio solo. Per
 *   [NeedsUpdate], [NeedsFile] vuol dire «PampAI va aggiornata per leggere i file» (parla la 3, non la 4).
 * @param maxBytes per [FileTooLarge] (F9.13): il tetto annunciato, da cui le parole prendono il numero.
 * @param pages per [FilePages] (F9.13): le pagine che il modello legge al piu'.
 */
data class AiAssistError(
  val code: String,
  val retryAfterMillis: Long? = null,
  val reason: String? = null,
  val needs: Set<String> = emptySet(),
  val maxBytes: Long? = null,
  val pages: Int? = null,
) {
  /** Le parole per l'utente, in italiano o in inglese (di serie nella lingua del telefono, F8.86). */
  fun message(language: String = FluidLanguage.current.tag): String = AiAssistTexts.message(this, language)

  /**
   * Se ha senso offrire «Riprova» con la stessa domanda (F9.1d). Sì quando la stessa domanda puo' andare dopo: [Timeout],
   * [Interrupted], [Failed] (e ogni codice sconosciuto), [Busy] e [LimitReached] (dopo [retryAfterMillis]),
   * [ConsentRequired] (riprovare riapre il foglio del sì). No quando non cambierebbe niente: [NotAuthorized] (PampAI o
   * l'utente hanno detto di no, e il tasto si spegne: [AiAssistEntry]), [NotInstalled], [NeedsUpdate] e [NotReady] (serve
   * prima l'azione del tasto spento), [TooLarge] (la stessa domanda sarebbe ancora troppo lunga), [Cancelled] (l'ha
   * fermata l'utente) e [Withdrawn] (la pagina è cambiata prima dell'invio). R39-AB: no anche per [Interrupted] col motivo
   * [ReasonSendUnknown]: la domanda può essere arrivata, e rifarla può costare due volte; e no per un [Timeout] col motivo
   * [AiAssistImageEdit.ReasonDeliveryTimeout]: la foto è già pagata e può ancora arrivare, si rilegge lo stato.
   */
  val retryable: Boolean
    get() = when (code) {
      NotAuthorized, NotInstalled, NeedsUpdate, NotReady, TooLarge, Cancelled, Withdrawn, ImportUnsupported -> false
      Interrupted -> reason != ReasonSendUnknown
      Timeout -> reason != AiAssistImageEdit.ReasonDeliveryTimeout
      // F9.13: questi chiedono un'azione diversa (scegliere le pagine, mandare il testo, rimandare il file, aprire PampAI).
      FileUnsupported, FileTooLarge, FilePages, FileNeedsText, FileNoReader, FileNoText, FileExpired, ChatNotFound, FileSensitive -> false
      // F8.64: la stessa dettatura darebbe lo stesso esito (si detta di nuovo, o si cambia lingua o formato).
      NoSpeech, LanguageUnsupported, AudioUnsupported, AudioTooLong -> false
      // R38 · P-31a: un risultato che non c'e' piu' si richiede (non si rifa' la stessa lettura); lo spazio va liberato prima.
      ResultGone, NoSpace, in TranscriptionCodes -> false
      // R38 · P-36b / P-39: il modello mancante, il dispositivo non adatto, il primo piano negato e un pezzo fuori ordine o oltre 35 s non cambiano riprovando uguale.
      ModelNotInstalled, DeviceUnsupported, ForegroundNotAllowed, ChunkOutOfOrder, ChunkTooLong -> false
      // R38 · P-32: nessun modello, «Solo gratuiti», il rifiuto del servizio: la stessa modifica darebbe lo stesso esito.
      ImageNoModel, ImageFreeOnly, ImageRefused -> false
      // R38 · P-35: uno scaricamento fallito per rete, galleria bloccata o NAS irraggiungibile si puo' riprovare;
      // formato sbagliato, troppo grande o rifiutato no.
      ImageFetchFailed -> reason !in setOf(AiAssistImages.FetchUnsupported, AiAssistImages.FetchTooLarge, AiAssistImages.FetchRefused)
      else -> true
    }

  /** F8.63 (K-05): PampAI va aggiornata al protocollo 5 per questa app o questa domanda ([NeedsHistory]). */
  val needsHistory: Boolean get() = code == NeedsUpdate && NeedsHistory in needs

  /** F8.64 (K-01): PampAI va aggiornata per la dettatura ([NeedsDictate]). */
  val needsDictate: Boolean get() = code == NeedsUpdate && NeedsDictate in needs

  /** R38 · P-39: PampAI va aggiornata per la dettatura a pezzi col nano ([NeedsDictateChunks]). */
  val needsDictateChunks: Boolean get() = code == NeedsUpdate && NeedsDictateChunks in needs

  companion object {
    const val NotInstalled = "not_installed"
    const val NeedsUpdate = "needs_update"
    const val NotAuthorized = "not_authorized"
    const val ConsentRequired = "consent_required"
    const val NotReady = "not_ready"
    const val LimitReached = "limit_reached"
    const val Busy = "busy"
    const val TooLarge = "too_large"
    const val Cancelled = "cancelled"
    /** R39 · MG-25. L'app ha ritirato l'invio. È un esito locale, escluso da [Codes] per non accettarlo dall'ospite. */
    const val Withdrawn = "withdrawn"
    const val Timeout = "timeout"
    const val Interrupted = "interrupted"
    const val Failed = "failed"
    const val ImportUnsupported = "unsupported"

    // ── F9.13 · i file e le chat (protocollo 4) ──────────────────────────────────────────────────────────────

    /** Il tipo non si legge in nessuna forma, o i primi byte sono di un altro tipo. */
    const val FileUnsupported = "file_unsupported"

    /** Oltre il tetto della forma ([maxBytes]), anche scoperto durante la lettura. */
    const val FileTooLarge = "file_too_large"

    /** Piu' pagine di quelle che il modello legge ([pages]), anche a una domanda dopo. */
    const val FilePages = "file_pages"

    /** A una domanda dopo, il modello non legge l'originale della chat: serve il testo. */
    const val FileNeedsText = "file_needs_text"

    /** Una foto, e un modello che non guarda le foto. */
    const val FileNoReader = "file_no_reader"

    /** Il testo e' vuoto (un PDF scansito senza «Leggi testo»). */
    const val FileNoText = "file_no_text"

    /** L'indirizzo scaduto o chiuso, la sorgente ferma, il tubo con un errore, il file rovinato. */
    const val FileUnreadable = "file_unreadable"

    /** Sono arrivati piu' o meno byte del peso dichiarato: il file e' cambiato mentre partiva. */
    const val FileChanged = "file_changed"

    /** La copia del file nella chat e' scaduta (30 giorni dall'ultima domanda): va rimandato. */
    const val FileExpired = "file_expired"

    /** La chat non c'e' (tolta, d'altri, o mai pronta). */
    const val ChatNotFound = "chat_not_found"

    /**
     * Il file sta nella cartella sicura: **solo nell'app**, non passa mai sul filo. Il provider dell'engine e
     * l'estrazione del testo rifiutano una sorgente `sensitive` prima di creare qualunque indirizzo.
     */
    const val FileSensitive = "file_sensitive"

    /** I codici dei file (F9.13). */
    val FileCodes: Set<String> = setOf(FileUnsupported, FileTooLarge, FilePages, FileNeedsText, FileNoReader, FileNoText, FileUnreadable, FileChanged, FileExpired, ChatNotFound, FileSensitive)

    // ── F8.64 · la dettatura (K-01) ──────────────────────────────────────────────────────────────────────────

    /** Nell'audio non c'e' una voce (silenzio, o il servizio non ha trascritto niente). */
    const val NoSpeech = "no_speech"

    /** La lingua chiesta (o `auto`) non e' sostenuta dal servizio di trascrizione scelto in PampAI. */
    const val LanguageUnsupported = "language_unsupported"

    /** L'audio non e' nel formato canonico (WAV PCM16LE 16 kHz mono) ne' in uno che il servizio dichiara. */
    const val AudioUnsupported = "audio_unsupported"

    /** L'audio supera il tetto (9.600.044 byte: 5 minuti di WAV). */
    const val AudioTooLong = "audio_too_long"

    /** L'audio non e' arrivato: l'indirizzo chiuso o scaduto, il tubo con un errore, piu' o meno byte del peso dichiarato. */
    const val AudioUnreadable = "audio_unreadable"

    /** I codici della dettatura (F8.64). */
    val DictationCodes: Set<String> = setOf(NoSpeech, LanguageUnsupported, AudioUnsupported, AudioTooLong, AudioUnreadable)

    // ── R38 · P-31a · i risultati di PampAI (`<pampai>.ai.result`) ───────────────────────────────────────────

    /**
     * Il risultato non c'e' piu': il gettone e' scaduto, rilasciato, gia' letto (modo `once`), o non e' mai esistito.
     * L'app lo richiede (un'immagine trovata si rifa'; una modifica o una trascrizione si rileggono dal loro stato).
     */
    const val ResultGone = "result_gone"

    /**
     * Non c'e' spazio per un risultato nuovo: il telefono (con [maxBytes] i byte da liberare: «Libera 300 MB e riprova»)
     * o i tetti di PampAI per i risultati, pieni di modifiche e trascrizioni che non si tolgono mai da sole.
     */
    const val NoSpace = "no_space"

    /** Le voci dei risultati dell'app sono tutte trascrizioni ancora vive: un lavoro nuovo aspetta che ne finisca una. */
    const val QueueFull = "queue_full"

    const val AudioTooLarge = "audio_too_large"
    const val AudioChanged = "audio_changed"
    const val UriLost = "uri_lost"
    const val JobConflict = "job_conflict"
    const val BudgetInvalid = "budget_invalid"
    const val PriceUnknownWithCap = "price_unknown_with_cap"
    const val InvalidOutput = "invalid_output"
    const val Expired = "expired"
    val TranscriptionCodes = setOf(AudioTooLarge, AudioChanged, UriLost, JobConflict, BudgetInvalid, PriceUnknownWithCap, InvalidOutput, Expired)

    /**
     * R38 · P-31a · Il motivo di un [FileChanged] scoperto dall'app leggendo **un risultato di PampAI** (l'impronta o il
     * peso non tornano), non mandando un file: le parole cambiano.
     */
    const val ReasonResult = "result"

    /** I codici dei risultati (R38, P-31a). */
    val ResultCodes: Set<String> = setOf(ResultGone, NoSpace, QueueFull)

    /**
     * R37 · PN-06 · Il motivo di un [NotInstalled] in una **build di sviluppo** dell'app: PampAI c'e' sul telefono ma ha una
     * firma diversa da quella dell'app (e non e' una firma di sviluppo di [AiAssistClientConfig.devHostSigners]), quindi
     * l'app non si fida e per lei «non c'e'». Lo mette `AiAssistLocator.locate()` solo se l'app e' `debuggable` (o
     * [AiAssistClientConfig.devBuild] e' vero): in una build vera un [NotInstalled] non ha mai questo motivo, uguale a quello
     * di una PampAI mancante. Chi lo legge cambia solo le parole; il codice e il tasto «Installa PampAI» restano.
     */
    const val ReasonSignatureMismatch = "signature_mismatch"

    /**
     * R39-AB · Il motivo di un [Interrupted] quando la domanda è partita ma la risposta di PampAI si è persa: non si sa se è
     * arrivata, e può avere già speso. [Withdrawn] invece vuol dire che non è mai partita.
     *
     * Rifare la domanda **può costare due volte**: lo decide la persona, mai l'app da sola. Con **lo stesso** `sendId` PampAI
     * riconosce la domanda e risponde con quella di prima, ma solo se valgono tutte: non sono passati dieci minuti, il suo
     * processo è ancora lo stesso (la memoria non è su disco), e la domanda è di `start` o di `ask` con `history`. Se PampAI
     * è ripartita, ed è il caso più comune quando una risposta si perde, la domanda è nuova.
     */
    const val ReasonSendUnknown = "send_unknown"

    // ── R38 · P-32 · la modifica delle foto (`assist_image_edit`) ─────────────────────────────────────────────────

    /** Nessun servizio configurato in PampAI sa modificare le foto. Tasto «Apri PampAI». */
    const val ImageNoModel = "image_no_model"

    /**
     * «Solo modelli gratuiti» e' acceso e non c'e' un modello gratuito che modifica le foto (il 9/12 nessuno lo e', E2):
     * **sempre prima della rete**. Tasto «Apri PampAI»; spegnerlo vale anche per la trascrizione e per Aria.
     */
    const val ImageFreeOnly = "image_free_only"

    /** Il servizio ha rifiutato la richiesta per le sue regole sui contenuti. La sua frase non si inoltra mai. */
    const val ImageRefused = "image_refused"

    /** Il servizio ha risposto senza un'immagine, o con proporzioni sbagliate (`reason: misaligned`). Si puo' riprovare. */
    const val ImageNoResult = "image_no_result"

    /** I codici della modifica delle foto (R38, P-32). */
    val ImageEditCodes: Set<String> = setOf(ImageNoModel, ImageFreeOnly, ImageRefused, ImageNoResult)

    // ── R38 · P-35 · le immagini per la tastiera (`assist_images`) ────────────────────────────────────────────────

    /**
     * R38 · P-35 § 9 · Scaricamento o consegna dell'immagine intera fallito (`images_fetch`): con [reason] in
     * [AiAssistImages.FetchReasons] (`network`, `unsupported`, `too_large`, `locked`, `unreachable`, `refused`).
     */
    const val ImageFetchFailed = "image_fetch_failed"

    /** I codici delle immagini per la tastiera (R38, P-35). */
    val ImagesCodes: Set<String> = setOf(ImageFetchFailed)

    // ── R38 · P-36b / P-39 · il nano sul dispositivo (`where = device`, `assist_dictate_chunks`) ─────────────────

    /** Il modello locale (nano) non e' installato in PampAI (con collegamento `install`). */
    const val ModelNotInstalled = "model_not_installed"

    /** Il dispositivo non puo' eseguire il nano (ABI, RAM o RTF sopra la soglia). */
    const val DeviceUnsupported = "device_unsupported"

    /** Android ha rifiutato l'avvio del servizio in primo piano per la trascrizione sul dispositivo. */
    const val ForegroundNotAllowed = "foreground_not_allowed"

    /** Il modello locale e' occupato (es. dettatura a pezzi in corso o altra sessione attiva). */
    const val DeviceBusy = "device_busy"

    /** Scaduto il limite Android di 6 ore (`Service.onTimeout` su `mediaProcessing`). */
    const val DeviceTimeLimit = "device_time_limit"

    /** Pausa o rifiuto per batteria scarica (< 20% non in carica) o risparmio energetico attivo. */
    const val Battery = "battery"

    /** Pausa o rifiuto per stato termico `SEVERE` o peggiore. */
    const val Thermal = "thermal"

    /** I codici del nano sul dispositivo (R38, P-36b e P-39). */
    val DeviceCodes: Set<String> = setOf(
      ModelNotInstalled, DeviceUnsupported, ForegroundNotAllowed, DeviceBusy, DeviceTimeLimit, Battery, Thermal,
    )

    // ── R38 · P-39 · la dettatura a pezzi col nano (`assist_dictate_chunks`) ─────────────────────────────────────

    /** Un pezzo della dettatura e' arrivato con un buco nell'indice. */
    const val ChunkOutOfOrder = "chunk_out_of_order"

    /** Un pezzo della dettatura supera i 35 s o il tetto WAV equivalente. */
    const val ChunkTooLong = "chunk_too_long"

    /** I codici propri della dettatura a pezzi (R38, P-39). */
    val DictateChunksCodes: Set<String> = setOf(ChunkOutOfOrder, ChunkTooLong)

    /** I codici usati dal protocollo. Un codice sconosciuto si legge come [Failed]. */
    val Codes: Set<String> = setOf(NotInstalled, NeedsUpdate, NotAuthorized, ConsentRequired, NotReady, LimitReached, Busy, TooLarge, Cancelled, Timeout, Interrupted, Failed, ImportUnsupported) + FileCodes + DictationCodes + ResultCodes + TranscriptionCodes + ImageEditCodes + ImagesCodes + DeviceCodes + DictateChunksCodes

    /** Manca il sì per usare PampAI da quest'app (la prima volta, F9.1b). */
    const val NeedsApp = "app"

    /** Manca il sì per la pagina. */
    const val NeedsPage = "page"

    /** Manca il sì per i file (F9.13); con [NeedsUpdate], manca la 4. */
    const val NeedsFile = "file"

    /**
     * F8.63 (K-05): con [NeedsUpdate], PampAI non parla il protocollo 5 (`history`, le chat di testo, gli strumenti
     * della tastiera). L'app non le manda niente e mostra «Aggiorna PampAI».
     */
    const val NeedsHistory = "history"

    /**
     * F8.64 (K-01): con [NeedsUpdate], PampAI non sa la dettatura (`assist_dictate`): l'app non crea l'indirizzo
     * dell'audio, non manda niente e mostra «Aggiorna PampAI».
     */
    const val NeedsDictate = "dictate"

    /**
     * R38 · P-39: con [NeedsUpdate], PampAI non sa la dettatura a pezzi col nano (`assist_dictate_chunks`): l'app
     * non crea indirizzi audio, non manda niente e mostra «Aggiorna PampAI». Non aggiunge un foglio di consenso nuovo.
     */
    const val NeedsDictateChunks = "dictate_chunks"

    /**
     * F8.123 (M-15): con [NeedsUpdate], PampAI non capisce le domande non fidate (`assist_untrusted`): l'app non le manda
     * la domanda (che PampAI farebbe come fidata) e mostra «Aggiorna PampAI».
     */
    const val NeedsUntrusted = "untrusted"

    // ── R38 · P-31c · i sì nuovi, per bisogno (`AiAssistClient.consentIntent(needs)`, [AiAssistConsentNeeds]) ──

    /** Il sì per modificare le foto con Aria (P-32). Con [NeedsUpdate]: PampAI non sa `assist_image_edit`. */
    const val NeedsImageEdit = "image_edit"

    /** Il sì perche' Aria cerchi immagini per l'app (P-35). */
    const val NeedsImages = "images"

    /** Il sì perche' Aria cerchi sul web per l'app (P-35, H3). */
    const val NeedsWeb = "web"

    /** Il sì perche' Aria cerchi anche nelle foto di MyCloud Gallery (P-35 § 4, E6): l'interruttore del foglio unico. */
    const val NeedsGallery = "gallery"

    /** Il sì per la trascrizione lunga (P-36). */
    const val NeedsTranscribe = "transcribe"

    /** Il sì per la correzione delle trascrizioni col Vocabolario (P-40). */
    const val NeedsCorrect = "correct"
  }
}

/**
 * Lo stato di una domanda, **intero** e immutabile: il testo arrivato finora, la riga di stato, le ricevute, se e'
 * finita e come. `AiAssistClient.ask` ne emette uno a ogni novita'; in Compose basta mostrare l'ultimo. L'ultimo
 * elemento del flusso ha [done] vero o un [error].
 *
 * Dalla R4, in coda: [steps], la **sequenza** di cosa ha fatto PampAI (i ragionamenti coi loro riassunti e gli
 * strumenti, in ordine), che resta anche a domanda finita e che l'app mostra aperta al tocco; [workMillis], quanto ha
 * lavorato prima di rispondere (dalla domanda al primo pezzo di risposta, o alla fine se una risposta non c'e'), null
 * finche' non si sa: «Ci ho lavorato 8 s».
 */
data class AiAssistProgress(
  val text: String = "",
  val status: AiAssistStatusLine? = null,
  val receipts: List<AiAssistReceipt> = emptyList(),
  val done: Boolean = false,
  val error: AiAssistError? = null,
  val steps: List<AiStatusStep> = emptyList(),
  val workMillis: Long? = null,
  /** F9.13: il nome segreto della chat della domanda (protocollo 4), null per una domanda della 3. */
  val chatId: String? = null,
  /** F9.13: i byte del file che PampAI ha ricevuto, controllato e salvato (`attachment received`); null prima. */
  val fileReceivedBytes: Long? = null,
  /** F9.13: cosa Aria ha avuto del file in questa domanda (`attachment used`): la riga piccola della card. */
  val fileUse: AiAssistFileUse? = null,
  /**
   * F8.63 (K-02): a domanda finita, la lingua del testo in BCP-47: quella data dall'app o quella rilevata da PampAI
   * (per Traduci, la lingua di partenza). Null se non si sa.
   */
  val textLanguage: String? = null,
  /**
   * F8.63 (K-02): a domanda finita, per gli strumenti di scrittura, cosa **non** e' arrivato intatto nel risultato
   * (`AiAssistWriting.Lost*`: a capo, emoji, menzioni, indirizzi e-mail, indirizzi web). Vuoto: tutto conservato. L'app
   * lo dice prima di sostituire («Aria ha cambiato una menzione: controlla»).
   */
  val lost: Set<String> = emptySet(),
  /**
   * F8.123 (P-02 d): PampAI aspetta il sì dell'utente per uno strumento dell'app (l'evento `confirm`). Intanto il tempo
   * massimo della domanda e' **fermo**, in PampAI e qui, e riprende col tempo rimasto quando l'attesa finisce. L'app puo'
   * dire «Aspetto la tua conferma» al posto della riga di stato. Mai in una domanda non fidata.
   */
  val awaitingConfirmation: Boolean = false,
  /** R38 · P-35 § 2: i gruppi di immagini arrivati con gli eventi `images` (senza byte; miniature P-31a `ttl`). */
  val images: List<AiAssistImageBatch> = emptyList(),
  /** R38 · P-35 § 6: le modifiche avviate durante la domanda (`edit_started`), da seguire con `image_edit_status`. */
  val editStarted: List<AiAssistImageEditStarted> = emptyList(),
) {
  /** La firma della R37, senza [images] e [editStarted]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    text: String = "",
    status: AiAssistStatusLine? = null,
    receipts: List<AiAssistReceipt> = emptyList(),
    done: Boolean = false,
    error: AiAssistError? = null,
    steps: List<AiStatusStep> = emptyList(),
    workMillis: Long? = null,
    chatId: String? = null,
    fileReceivedBytes: Long? = null,
    fileUse: AiAssistFileUse? = null,
    textLanguage: String? = null,
    lost: Set<String> = emptySet(),
    awaitingConfirmation: Boolean = false,
  ) : this(text, status, receipts, done, error, steps, workMillis, chatId, fileReceivedBytes, fileUse, textLanguage, lost, awaitingConfirmation, emptyList(), emptyList())

  /** La `copy` della R37, senza [images] e [editStarted]: firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    text: String = this.text,
    status: AiAssistStatusLine? = this.status,
    receipts: List<AiAssistReceipt> = this.receipts,
    done: Boolean = this.done,
    error: AiAssistError? = this.error,
    steps: List<AiStatusStep> = this.steps,
    workMillis: Long? = this.workMillis,
    chatId: String? = this.chatId,
    fileReceivedBytes: Long? = this.fileReceivedBytes,
    fileUse: AiAssistFileUse? = this.fileUse,
    textLanguage: String? = this.textLanguage,
    lost: Set<String> = this.lost,
    awaitingConfirmation: Boolean = this.awaitingConfirmation,
  ): AiAssistProgress = AiAssistProgress(text, status, receipts, done, error, steps, workMillis, chatId, fileReceivedBytes, fileUse, textLanguage, lost, awaitingConfirmation, images, editStarted)

  val finished: Boolean get() = done || error != null

  /**
   * Se offrire «Riprova» per questa domanda: come [AiAssistError.retryable], ma **non dopo una scrittura** (R3-S1). Una
   * ricevuta fatta o da verificare vuol dire che un tool ha gia' scritto qualcosa (un evento, un promemoria): rifare la
   * stessa domanda lo rifarebbe. Allora decide l'utente, guardando le ricevute.
   */
  val retryable: Boolean
    get() = error?.retryable == true && receipts.none { it.outcome != AiAssistReceipt.OutcomeFailed }
}

/**
 * Una scelta dell'utente nel registro di PampAI: il sì per usare PampAI da un'app (la prima volta, F9.1b) e il sì per la
 * pagina. «No» si ricorda: PampAI non chiede piu', e si cambia da «App che usano PampAI».
 */
enum class AiAssistConsentState { NotAsked, Allowed, Denied }

/**
 * R39-AB · Che cosa è stato di una scelta fatta in PampAI (il sì di un'app, la conferma di un prezzo). Solo con [Applied] il
 * foglio si può chiudere come fatto: gli altri esiti non cambiano niente e non autorizzano nessuna spesa.
 */
enum class AiAssistChoiceOutcome {
  /** La scelta è salvata. */
  Applied,

  /** Aria sta ancora aprendo i suoi archivi, o non li legge: la scelta non è salvata. Tenere il foglio e riprovare. */
  NotReady,

  /** La domanda non c'è più o è cambiata (un'altra scelta, una revoca, un altro prezzo): rileggere e chiedere di nuovo. */
  Stale,

  /** Il registro dei consensi di PampAI non sa tenere questo bisogno. */
  Unsupported,
}

/**
 * Cosa l'app puo' fare con PampAI adesso (`AiAssistClient.check`): se e' pronta, quali compiti puo' chiedere, se puo'
 * usare i suoi tool e mandare la pagina, il sì per la pagina e (F9.1b) il sì per usare PampAI. Con [error] il tasto
 * «Chiedi ad Aria» si vede spento ([AiAssistEntry.of]). Un'app che l'utente ha rifiutato o bloccato riceve solo
 * `not_authorized`, senza nient'altro.
 */
data class AiAssistStatus(
  val ready: Boolean,
  val tasks: Set<String> = emptySet(),
  val tools: Boolean = false,
  val page: Boolean = false,
  val pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val error: AiAssistError? = null,
  val hostPackage: String? = null,
  /** Il sì per usare PampAI da quest'app: [AiAssistConsentState.NotAsked] vuol dire che la prima domanda aprira' il foglio. */
  val appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  /** F9.13: il protocollo concordato con PampAI (3 o 4); null se non si e' parlato. */
  val protocol: Int? = null,
  /**
   * F9.13: le capacita' dei file per la prossima domanda dell'app (il blocco `files` di `assist_scope`), solo se PampAI
   * parla la 4 con `assist_files` e l'app ha l'ambito `file`; null altrimenti. Il tasto del visore usa
   * [AiAssistFileEntry.of].
   */
  val files: AiAssistFileCapabilities? = null,
  /** F9.13: PampAI parla la 4 ma con un blocco `files` di una versione che questo engine non conosce. */
  val filesVersionUnknown: Boolean = false,
  /**
   * F8.63 (K-05): PampAI parla il protocollo 5 (`assist_history`): sa non tenere niente di una domanda (`history =
   * none`) e tenere le chat di testo. Falso: nessun testo con `history` parte.
   */
  val history: Boolean = false,
  /** F8.63 (K-05): l'app puo' aprire chat di testo senza file (l'ambito `chat`), con un PampAI che parla il 5. */
  val chats: Boolean = false,
  /**
   * F8.64 (K-01): cosa sa fare la dettatura adesso (il blocco `dictate`), solo se PampAI ha concordato `assist_dictate` e
   * l'app ha l'ambito `dictate`; null altrimenti (il tasto del microfono: [AiAssistEntry.forDictation]).
   */
  val dictation: AiAssistDictationCapabilities? = null,
  /**
   * R38 · P-31a: i blocchi delle **capacita' nuove del 5** in `assist_scope` (`imageEdit`, `transcribe`, `images`, …),
   * per nome del blocco, solo per le capacita' concordate che questo engine conosce ([AiAssistFeatures.Known]) e con una
   * versione che sa leggere. Ognuna ha la sua lettura tipizzata nel suo pacchetto; qui ci sono versione, pronto e motivo.
   * Vuoto con un PampAI di prima.
   */
  val blocks: Map<String, AiAssistCapabilityBlock> = emptyMap(),
) {
  /** La firma della R37, senza [blocks]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    ready: Boolean,
    tasks: Set<String> = emptySet(),
    tools: Boolean = false,
    page: Boolean = false,
    pageConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
    error: AiAssistError? = null,
    hostPackage: String? = null,
    appConsent: AiAssistConsentState = AiAssistConsentState.NotAsked,
    protocol: Int? = null,
    files: AiAssistFileCapabilities? = null,
    filesVersionUnknown: Boolean = false,
    history: Boolean = false,
    chats: Boolean = false,
    dictation: AiAssistDictationCapabilities? = null,
  ) : this(ready, tasks, tools, page, pageConsent, error, hostPackage, appConsent, protocol, files, filesVersionUnknown, history, chats, dictation, emptyMap())

  /** La `copy` della R37, senza [blocks] (che restano quelli di questo stato): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    ready: Boolean = this.ready,
    tasks: Set<String> = this.tasks,
    tools: Boolean = this.tools,
    page: Boolean = this.page,
    pageConsent: AiAssistConsentState = this.pageConsent,
    error: AiAssistError? = this.error,
    hostPackage: String? = this.hostPackage,
    appConsent: AiAssistConsentState = this.appConsent,
    protocol: Int? = this.protocol,
    files: AiAssistFileCapabilities? = this.files,
    filesVersionUnknown: Boolean = this.filesVersionUnknown,
    history: Boolean = this.history,
    chats: Boolean = this.chats,
    dictation: AiAssistDictationCapabilities? = this.dictation,
  ): AiAssistStatus = AiAssistStatus(ready, tasks, tools, page, pageConsent, error, hostPackage, appConsent, protocol, files, filesVersionUnknown, history, chats, dictation, blocks)
}

/**
 * R38 · P-31a · Il blocco di una capacita' nuova del 5 in `assist_scope`, come l'ha mandato PampAI: il nome ([name], come
 * `imageEdit`), la versione, se e' pronta e il motivo (gia' nella lingua della domanda). Il resto lo legge il pacchetto
 * della capacita' (P-32, P-35, P-36…), senza cambiare [AiAssistStatus]. Uguale se nome, versione, pronto, motivo e
 * contenuto sono uguali.
 */
class AiAssistCapabilityBlock internal constructor(
  val name: String,
  val version: Int,
  val ready: Boolean,
  val reason: String?,
  internal val content: kotlinx.serialization.json.JsonObject,
) {
  /** Un campo numerico del blocco (per la lettura tipizzata del pacchetto della capacita'). */
  internal fun long(key: String): Long? = with(AiAssistProtocol) { content[key].long() }

  /** Un campo di testo del blocco. */
  internal fun string(key: String): String? = with(AiAssistProtocol) { content[key].str() }

  /** Un campo booleano del blocco. */
  internal fun bool(key: String): Boolean? = with(AiAssistProtocol) { content[key].bool() }

  override fun equals(other: Any?): Boolean = other is AiAssistCapabilityBlock && other.name == name && other.content == content
  override fun hashCode(): Int = name.hashCode() * 31 + content.hashCode()
  override fun toString(): String = "AiAssistCapabilityBlock(name=$name, version=$version, ready=$ready)"
}

/**
 * Come si mostra il tasto «Chiedi ad Aria» (F9.1b, scelta di Alessio del 26/11/2026: **spento, non nascosto**, quando
 * PampAI non c'e'). [enabled] dice se si puo' toccare; [note] e' la riga sotto («PampAI non c'è»); [action] il tasto
 * accanto: [ActionInstall] («Installa PampAI», `AiAssistClient.installIntent()`), [ActionUpdate] («Aggiorna PampAI»,
 * lo stesso Store), [ActionOpen] («Apri PampAI», per aggiungere una chiave), o null.
 *
 * Un'app **non autorizzata** (fuori tabella, rifiutata o bloccata dall'utente) ha il tasto spento con «Aria non è
 * autorizzata per quest'app» (F9.11b) e **nessuna azione**: non le si propone di installare una PampAI che c'e', ne' le si dice
 * altro di lei.
 */
data class AiAssistEntry(val enabled: Boolean, val note: String? = null, val action: String? = null, val actionLabel: String? = null) {
  companion object {
    const val ActionInstall = "install"
    const val ActionUpdate = "update"
    const val ActionOpen = "open"

    /**
     * Il tasto per [status] nella lingua [language] (di serie quella del telefono, F8.86); null (non ancora controllato) e'
     * spento, senza parole.
     */
    fun of(status: AiAssistStatus?, language: String = FluidLanguage.current.tag): AiAssistEntry {
      status ?: return AiAssistEntry(enabled = false)
      val error = status.error ?: return if (status.ready) AiAssistEntry(enabled = true) else AiAssistEntry(false, AiAssistTexts.message(AiAssistError(AiAssistError.NotReady), language))
      val note = error.message(language)
      return when (error.code) {
        AiAssistError.NotInstalled -> AiAssistEntry(false, note, ActionInstall, AiAssistTexts.action(ActionInstall, language))
        AiAssistError.NeedsUpdate -> AiAssistEntry(false, note, ActionUpdate, AiAssistTexts.action(ActionUpdate, language))
        AiAssistError.NotReady -> AiAssistEntry(false, note, ActionOpen, AiAssistTexts.action(ActionOpen, language))
        else -> AiAssistEntry(false, note)
      }
    }

    /**
     * F8.64 (K-01) · Il tasto della dettatura con Aria per [status]: come [of], e in piu' spento con «Per dettare con Aria,
     * PampAI va aggiornata» e «Aggiorna PampAI» quando PampAI non sa la dettatura ([AiAssistStatus.dictation] null). Con
     * [needsAudio] (la tastiera registra lei) serve anche il servizio di trascrizione pronto; senza (la strada di solo
     * testo) basta Aria.
     */
    fun forDictation(status: AiAssistStatus?, language: String = FluidLanguage.current.tag, needsAudio: Boolean = true): AiAssistEntry {
      val base = of(status, language)
      if (!base.enabled) return base
      val caps = status?.dictation
      if (caps == null) {
        val error = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictate))
        return AiAssistEntry(false, error.message(language), ActionUpdate, AiAssistTexts.action(ActionUpdate, language))
      }
      if (needsAudio && !caps.audio) {
        val error = AiAssistError(AiAssistError.NotReady)
        return AiAssistEntry(false, error.message(language), ActionOpen, AiAssistTexts.action(ActionOpen, language))
      }
      return base
    }
  }
}

/**
 * Chi chiama, come lo vede l'ospite: **verificato dal sistema** (uid di Binder, firma, un pacchetto solo), mai scritto
 * dall'app. [toolsAuthority] e' l'ospite dei tool dell'app chiamante, trovato da PampAI nel suo pacchetto (il provider
 * col meta-data `TOOL_HOST`), null se l'app non ne ha.
 */
data class AiAssistCaller(val packageName: String, val label: String, val toolsAuthority: String? = null)

/**
 * Una domanda accettata, come arriva all'esecutore di PampAI: chi chiama, il compito, la pagina **solo se** l'utente ha
 * detto sì per quell'app e l'app l'ha mandata, quali tool, la lingua, la scadenza (in millisecondi dell'orologio
 * dell'ospite).
 */
class AiAssistCall(
  val requestId: String,
  val caller: AiAssistCaller,
  val task: AiAssistTask,
  val page: AiAssistPage?,
  val tools: String,
  val language: String,
  val timeoutMillis: Long,
  /**
   * F9.13: la chat dei file di questa domanda (protocollo 4), null per una domanda della 3. Dall'app gli strumenti sono
   * **sempre** [AiAssistRequest.ToolsNone]: lo decide l'ospite, qualunque cosa chieda l'app. F8.63: anche una chat di
   * testo (protocollo 5, `history = full`), con `file` null.
   */
  val chat: AiAssistChatTurn? = null,
  /**
   * F8.63 (K-05): cosa PampAI puo' tenere di questa domanda. [AiAssistRequest.HistoryNone]: **niente** di durevole
   * (niente conversazione, niente ricordi, niente registro col testo): il contesto svanisce a domanda finita.
   * [AiAssistRequest.HistoryFull]: la domanda e la risposta nella chat di testo [chat] (mai il testo del campo, che sta solo
   * in [prompt]). Null: una domanda della 3 o della 4, come prima.
   */
  val history: String? = null,
  /**
   * F8.63 (K-02, K-05): nel protocollo 5, il turno **montato dall'ospite**, da dare al modello cosi' com'e': per gli
   * strumenti di scrittura le regole (`system`) e il testo dell'utente chiuso come dato (`user`), con la guardia contro
   * le istruzioni nascoste; per una domanda col testo del campo, la domanda e il campo chiuso come dato. Null per la 4.
   *
   * F8.123 (P-02 a): **anche nel protocollo 3** (`AiAssistWriting.promptV3`): il testo da riscrivere o riassumere e la
   * pagina stanno chiusi come dati, col loro sigillo. [task] e [page] restano grezzi (servono alla cronologia); il turno
   * da dare al modello e' questo. L'esecutore lo prende con `AiAssistWriting.turn(call)`, che non incornicia mai due volte.
   */
  val prompt: AiAssistPrompt? = null,
  /** F8.122: [AiAssistOrigin.Foreground] o [AiAssistOrigin.Background], come dichiarato dall'app. */
  val origin: String = AiAssistOrigin.Foreground,
  /**
   * F8.123 (M-15, P-02 b): la domanda e' **non fidata** (`AiAssistRequest.untrusted`, letto dall'ospite sul filo). Cosa
   * puo' usare l'esecutore lo dice [rules]: solo le letture dell'app che chiede.
   */
  val untrusted: Boolean = false,
  /** R38 · P-35 (V3-5): il `sendId` dell'invio, se mandato dall'app (usato per derivare l'`opId` delle modifiche). */
  val sendId: String? = null,
  /** R38 · P-35: opzioni del gruppo immagini se acceso in `tools = keyboard`; null altrimenti. */
  val images: AiAssistImageCallOptions? = null,
  /** R38 · P-35 (H3): vero se il gruppo web e' acceso in `tools = keyboard`. */
  val web: Boolean = false,
  /**
   * R38 · P-35 § 1 (H3, V2-1, V2-4, V3-6): la domanda (o la sua chat) e' gia' «toccata» da contenuti del web, testo
   * del campo `<field-…>` o `untrusted`. Lo stato vivo durante la domanda sta in `AiAssistSink.touched`.
   */
  val touched: Boolean = false,
  /**
   * R38 · P-35 § 6 (V2-10): l'origine per il seguito di modifica: senza `origin` esplicito sul filo vale
   * [AiAssistOrigin.Background] (chiede il sì).
   */
  val editOrigin: String = AiAssistOrigin.Background,
) {
  /** La firma della R37 (12 parametri): mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    requestId: String,
    caller: AiAssistCaller,
    task: AiAssistTask,
    page: AiAssistPage?,
    tools: String,
    language: String,
    timeoutMillis: Long,
    chat: AiAssistChatTurn? = null,
    history: String? = null,
    prompt: AiAssistPrompt? = null,
    origin: String = AiAssistOrigin.Foreground,
    untrusted: Boolean = false,
  ) : this(requestId, caller, task, page, tools, language, timeoutMillis, chat, history, prompt, origin, untrusted, null, null, false, untrusted, AiAssistOrigin.Background)

  /**
   * F8.123b: il segno della domanda non fidata ([FluidUntrusted]) che l'ospite mette nel contesto dell'esecutore. Lo
   * stesso oggetto di [rules]: il catalogo filtrato ci scrive i nomi ammessi, che l'orchestratore controlla.
   */
  @Volatile internal var gate: FluidUntrusted? = null

  /**
   * F8.123: gli strumenti e i servizi che l'esecutore puo' usare per questa domanda, decisi dall'engine
   * ([AiAssistToolRules]). L'esecutore costruisce il catalogo con [AiAssistToolRules.registry], **prima** di avvolgere
   * gli strumenti nei suoi involucri (un tracciamento): il filtro riconosce gli strumenti remoti dell'app che chiede.
   * F8.123b: un oggetto solo per domanda.
   */
  val rules: AiAssistToolRules by lazy { AiAssistToolRules(untrusted, tools, caller, gate, images = images != null, web = web) }
}

/**
 * Dove l'esecutore scrive cosa sta facendo. Non sospende: l'ospite raccoglie e manda all'app ogni 50 ms, a parole
 * intere e ripulito ([AiAssistRedaction]). Si puo' chiamare da qualunque filo.
 *
 * **Le righe di stato sono fisse** (R4, scelta di Alessio del 27/11/2026): l'esecutore dice *cosa* fa, con [thinking] e
 * [tool], e l'ospite sceglie le parole da `AiStatusPhrases`, nella lingua della domanda. Nessun testo libero (un nome,
 * una mail, il modello) arriva all'app da questa strada.
 */
interface AiAssistSink {
  /**
   * Una riga scritta a mano. Dalla R4 **non esce com'e'**: l'ospite la legge e manda la frase fissa che le somiglia
   * («Controllo il meteo» → «Leggo il meteo», «Scrivo a …» con un'app → «Lavoro nell'app»), o una frase del
   * ragionamento se non parla di uno strumento.
   */
  @Deprecated("Dalla R4 le righe di stato sono fisse: thinking(riassunto) o tool(nome, app)", ReplaceWith("tool(line, app)"))
  fun status(line: String, app: String? = null)

  /**
   * PampAI pensa. La riga e' una frase del ragionamento, a giro fra tante; [summary] e' il riassunto del ragionamento del
   * modello, se lo da' (o l'ultimo pezzo del ragionamento che scorre): ne escono le prime parole su una riga, al posto
   * della frase. Chiamate di fila aggiornano il riassunto e tengono la stessa frase.
   */
  fun thinking(summary: String? = null) {
    @Suppress("DEPRECATION") status(AiStatusPhrases.thinking(0))
  }

  /**
   * PampAI usa lo strumento [name] (il nome del tool, con il dominio davanti per quelli delle altre app, o un passo
   * `AiStatusPhrases.Step*`) dell'app [app] (il pacchetto, per l'icona). La riga e' la frase fissa dello strumento
   * («Leggo il meteo»); uno strumento fuori catalogo dice «Uso [appName]» («Uso Fluid Weather»): [appName] e' l'etichetta
   * dell'app (`RemoteHost.label`), e senza l'ospite usa il nome che conosce per le app Pampa.
   */
  fun tool(name: String, app: String? = null, appName: String? = null) {
    @Suppress("DEPRECATION") status(AiStatusPhrases.tool(name, hasApp = app != null, appName = appName).line, app)
  }

  /** Un pezzo di testo della risposta, da aggiungere a quello di prima. */
  fun text(delta: String)

  /** La ricevuta di un'azione. */
  fun receipt(receipt: AiAssistReceipt)

  /**
   * F8.63 (K-02): la lingua del testo che PampAI ha rilevato, in BCP-47 («it», «en-GB»): per Traduci, la lingua di
   * partenza quando l'app non l'ha data. Torna all'app a domanda finita (`AiAssistProgress.textLanguage`). Un valore che
   * non e' un BCP-47 si scarta. Di serie non fa niente.
   */
  fun textLanguage(tag: String) {}

  /**
   * F8.123 (P-02 d): uno strumento dell'app che chiede sta per aspettare il sì dell'utente. L'ospite **ferma il tempo
   * massimo** della domanda e lo dice all'app (`AiAssistProgress.awaitingConfirmation`), fino a [confirmationDone]; le attese
   * di una domanda hanno un tetto insieme (`AiAssistLimits.confirmMillis`, F8.123b), e a tetto finito la risposta e' falso.
   * Vero: si puo' chiedere. **Falso: no**, e lo strumento non deve
   * chiedere ne' fare niente: una domanda non fidata (che l'ospite allora ferma), finita, o senza strumenti. Di serie falso.
   * Meglio [duringConfirmation], che chiude sempre l'attesa.
   */
  fun awaitingConfirmation(): Boolean = false

  /** F8.123: l'attesa del sì e' finita (detto sì, no, o scaduta): il tempo massimo riparte da dove era. */
  fun confirmationDone() {}

  /** R38 · P-35 § 2: consegna un evento `images` (senza byte; miniature P-31a) prima di `done`. */
  fun images(batch: AiAssistImageBatch) {}

  /** R38 · P-35 § 6: comunica alla tastiera che la modifica asincrona e' partita (`edit_started`). */
  fun editStarted(started: AiAssistImageEditStarted) {}

  /**
   * R38 · P-35 § 1 (V3-6): alza subito il bit monotono «toccata» sulla domanda (e sulla chat, persistito subito anche
   * se il turno verra' fermato o fallira'). Chiamato appena entra testo libero del web (`cerca_web`, `leggi_pagina`,
   * `wikipedia`, `definizione`).
   */
  fun markTouched() {}

  /** R38 · P-35 § 1: vero se la domanda (o la sua chat) e' attualmente «toccata». */
  val touched: Boolean get() = false
}

/**
 * F8.123 · [block] (la conferma dello strumento) con il tempo massimo fermo: null, e [block] non parte, se l'ospite non
 * concede l'attesa ([AiAssistSink.awaitingConfirmation] falso). L'attesa si chiude sempre, anche con un errore.
 */
suspend fun <T> AiAssistSink.duringConfirmation(block: suspend () -> T): T? {
  if (!awaitingConfirmation()) return null
  try {
    return block()
  } finally {
    confirmationDone()
  }
}

/**
 * L'esecutore che PampAI fornisce: fa la domanda al modello scelto dall'utente, con le chiavi che stanno solo li', e
 * scrive nel [AiAssistSink]. Finisce normalmente (risposta completa), lancia [AiAssistException] per un errore con il
 * suo codice, o viene cancellato (l'app ha annullato, e' morta, o e' scaduto il tempo): deve smettere di lavorare e di
 * spendere. Qualunque altra eccezione diventa [AiAssistError.Failed], **senza il suo messaggio**.
 */
fun interface AiAssistExecutor {
  suspend fun execute(call: AiAssistCall, sink: AiAssistSink)

  /**
   * F8.123b (P-02, M-15) · La versione del **contratto delle domande non fidate** che questo esecutore applica. Di serie
   * `0`: non lo applica, e l'ospite **non annuncia** `assist_untrusted` e rifiuta all'ingresso ogni domanda marcata
   * (`needs_update`, `needs = [untrusted]`): l'esecutore non la riceve mai. Con
   * [UNTRUSTED_CONTRACT] l'esecutore promette, per ogni domanda con `AiAssistCall.untrusted`:
   * 1. il catalogo da `call.rules.registry(...)`, **prima** dei suoi involucri, e azioni, conferme, connettori, rete,
   *    memoria e strumenti del telefono solo coi permessi `call.rules.allows*`;
   * 2. il turno da `AiAssistWriting.turn(call)`, e il file della chat (protocollo 4) da `AiAssistPrompt.file`;
   * 3. tutto il lavoro **dentro** la coroutine di [execute] (niente lanci in altri scope): li' c'e' il segno
   *    `FluidUntrusted` che l'orchestratore, gli strumenti remoti, i connettori, la memoria e la rete dell'engine
   *    controllano;
   * 4. il segno della chat salvato: `AiAssistChatRecord.untrusted` e `AiAssistHistoryEntry.untrusted` nel suo registro, e
   *    una chat riaperta in PampAI con quel segno resta non fidata;
   * 5. (F8.123c) ogni suo involucro degli strumenti (un tracciamento) dice cosa avvolge (`AiToolWrapper`): l'orchestratore
   *    fa girare solo l'oggetto ammesso dal catalogo filtrato, e un involucro muto non passa; lo stesso catalogo filtrato
   *    per tutta la domanda. F8.123d: e ogni involucro **delega davvero** a quell'oggetto (`run`, `describe`): l'engine
   *    controlla `wrapped`, ma a girare e' l'involucro;
   * 6. (F8.123d) i suoi lettori e ripieghi (l'estrazione del testo di un file, `attachmentFallback`, una pagina) non
   *    aprono la rete; la risposta si mostra senza caricare link, immagini o contenuti remoti;
   * 7. (F8.123d) la cronologia ricostruita tiene separati i dati dalle istruzioni: uno scambio non fidato salvato con
   *    `Exchange.messages` o `Exchange.question` si rimette con il suo `Exchange.fence` (o senza quei campi).
   *
   * Il fornitore scelto dalla persona per la risposta riceve la domanda: e' previsto. Il divieto riguarda i servizi
   * della domanda (strumenti, connettori, rete, ricordi), non la chiamata al modello.
   */
  val untrustedContract: Int get() = 0

  companion object {
    /** Versione da dichiarare in [untrustedContract] quando l'esecutore applica il contratto delle domande non fidate. */
    const val UNTRUSTED_CONTRACT: Int = 1
  }
}

/** Un errore con il suo codice, dall'esecutore (un 429 diventa [AiAssistError.LimitReached]). */
class AiAssistException(val error: AiAssistError) : Exception(error.code)

/**
 * Una domanda di un'app come la ricorda PampAI nella chat «Dalle app» (F9.1b e F9.1c, scelte di Alessio del 26/11/2026).
 * Si salva **tutto quello che serve a rileggere**: l'app, quando, il compito con lo stile, la domanda **intera** (per
 * riscrivere e riassumere, **il testo di partenza intero**), il titolo e l’indirizzo della pagina, l’origine, la risposta **intera**, le
 * ricevute e l'esito. **Non si salvano** le righe e la selezione della pagina, le righe di stato, i dati dei tool e
 * niente del fornitore o del modello (i consumi stanno a parte). Tutto il testo passa dalla pulizia delle chiavi.
 *
 * Le voci **restano finche' l'utente non le toglie**, una per una o tutte, come le altre chat di PampAI: l'engine non ne
 * cancella nessuna da solo.
 *
 * @param question la domanda, o il testo da riscrivere o riassumere, com'era (al massimo il tetto dei compiti,
 *   `AiAssistLimits.maxInputChars`).
 * @param inputChars i caratteri del testo di partenza.
 * @param answer la risposta come l'ha ricevuta l'app (al massimo `AiAssistLimits.maxOutputChars`).
 * @param outcome `done`, o il codice dell'errore (anche `cancelled`).
 * @param pageAddress indirizzo F8.12 della pagina concessa, se l'app lo ha mandato.
 * @param origin [AiAssistOrigin.Foreground] o [AiAssistOrigin.Background].
 */
data class AiAssistHistoryEntry(
  val requestId: String,
  val app: String,
  val appName: String,
  val atMillis: Long,
  val kind: String,
  val style: String?,
  val question: String,
  val inputChars: Int,
  val pageTitle: String?,
  val answer: String,
  val receipts: List<AiAssistReceipt>,
  val outcome: String,
  val pageAddress: String? = null,
  val origin: String = AiAssistOrigin.Foreground,
  /**
   * F8.123b (M-15, D-67 di Mail): la domanda era **non fidata** (conteneva testo d'altri, come una mail ricevuta).
   * PampAI lo salva con la voce, e una conversazione riaperta da qui resta non fidata: le regole di `AiAssistToolRules`.
   */
  val untrusted: Boolean = false,
) {
  companion object {
    const val OutcomeDone = "done"
  }
}

/**
 * Dove l'ospite consegna le domande finite per la chat «Dalle app». PampAI la scrive nel suo database; l'ospite la
 * chiama una volta per domanda, a domanda finita (anche fermata o fallita), mai per una domanda rifiutata prima di
 * partire. Non deve bloccare: si chiama dal filo che chiude la domanda.
 *
 * F8.63 (K-05): **mai** per una domanda del protocollo 5. Con `history = none` non resta niente, nemmeno in errore; con
 * `history = full` la domanda sta nella sua chat di testo, non come voce singola. F8.64 (K-01): mai per una dettatura.
 */
fun interface AiAssistHistory {
  fun record(entry: AiAssistHistoryEntry)
}

/**
 * La cronologia in memoria, per le prove e per un PampAI finto: dura quanto il processo. Come quella vera non toglie
 * niente da sola; [capacity] e' solo un tetto di memoria per chi lo vuole (di serie nessuno).
 */
class InMemoryAiAssistHistory(private val capacity: Int = Int.MAX_VALUE) : AiAssistHistory {
  private val list = ArrayList<AiAssistHistoryEntry>()

  override fun record(entry: AiAssistHistoryEntry) {
    synchronized(list) {
      list.add(0, entry)
      while (list.size > capacity) list.removeAt(list.size - 1)
    }
  }

  /** Toglie una domanda (la scelta dell'utente, una per una). Vero se c'era. */
  fun remove(requestId: String): Boolean = synchronized(list) { list.removeAll { it.requestId == requestId } }

  /** Le domande, la piu' nuova per prima (una copia). */
  fun entries(): List<AiAssistHistoryEntry> = synchronized(list) { java.util.Collections.unmodifiableList(ArrayList(list)) }

  /** Toglie le domande di un'app, o tutte. */
  fun forget(app: String? = null) {
    synchronized(list) { if (app == null) list.clear() else list.removeAll { it.app == app } }
  }
}
