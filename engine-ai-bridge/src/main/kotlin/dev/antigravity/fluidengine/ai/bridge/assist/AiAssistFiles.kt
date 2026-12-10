package dev.antigravity.fluidengine.ai.bridge.assist

// F9.13 · Aria col file aperto e una chat (protocollo 4 del ponte, `files.version` 1). Qui i tipi che l'app e PampAI si
// scambiano per i file: le capacita' del modello, la scelta della forma (`plan`), il file da mandare, la chat, il
// biglietto di una domanda. Il contratto per intero: `skill/fluid-engine/references/moduli/ai-bridge.md`, sezione
// «L'assistenza», e la bozza `sessioni/archivio/f9-13/bozza.md` (versione 3).

/**
 * Un intervallo di pagine di un PDF, da 1: [from]–[to] di [of] pagine del file (null se non si sa). [count] e' quante
 * pagine sono.
 */
data class AiAssistPageRange(val from: Int, val to: Int, val of: Int? = null) {
  val count: Int get() = (to - from + 1).coerceAtLeast(0)

  /** Vero se le pagine stanno nel file: da 1, [to] non prima di [from], non oltre [of]. */
  val valid: Boolean get() = from >= 1 && to >= from && (of == null || to <= of)

  /** Tutte le pagine del file? */
  val whole: Boolean get() = of != null && from == 1 && to == of

  companion object {
    /**
     * L'intervallo di serie (§ 6 della bozza): lungo al piu' [limit] pagine, **attorno alla pagina guardata**
     * [viewed] (da 1), dentro le [of] pagine del file. Con un file corto, tutto il file.
     */
    fun around(viewed: Int, limit: Int, of: Int): AiAssistPageRange {
      val total = of.coerceAtLeast(1)
      val length = limit.coerceIn(1, total)
      val page = viewed.coerceIn(1, total)
      val start = (page - (length - 1) / 2).coerceIn(1, total - length + 1)
      return AiAssistPageRange(start, start + length - 1, total)
    }
  }
}

/**
 * Le capacita' dei file per la **prossima domanda** dell'app, come le annuncia PampAI in `assist_scope` (blocco `files`,
 * § 4.2 della bozza): descrivono il modello che PampAI usera' per quella domanda, senza nomi di modelli ne' di servizi.
 *
 * @param version la versione del blocco (`files.version`): questa e' la 1.
 * @param consent il sì per i file di quest'app.
 * @param open «Continua in PampAI» si puo' aprire (PampAI ha l'Activity di passaggio).
 * @param keepDays i giorni della copia **dall'ultima domanda** (30).
 * @param routed il modello lo sceglie un router: nessun tipo nativo garantito.
 * @param cost il segno di costo del modello, le chiavi delle parole di F9.12 (`free`, `low`, `medium`, `high`); null se
 *   non si sa.
 * @param original i tipi che **questo modello** legge cosi' come sono, col tetto di un originale.
 * @param text il tetto del testo che l'app manda e quanto Aria ne legge.
 */
data class AiAssistFileCapabilities(
  val version: Int = Version,
  val consent: AiAssistConsentState = AiAssistConsentState.NotAsked,
  val open: Boolean = false,
  val keepDays: Int = DefaultKeepDays,
  val routed: Boolean = false,
  val cost: String? = null,
  val original: Original = Original(),
  val text: Text = Text(),
) {
  /** Un tipo letto cosi' com'e': il MIME e, per un PDF, quante pagine al piu'. */
  data class OriginalType(val mime: String, val pages: Int? = null)

  /** Gli originali: il tetto in byte (25 MB, o meno se il servizio regge meno) e i tipi. */
  data class Original(val maxBytes: Long = DefaultOriginalMaxBytes, val types: List<OriginalType> = emptyList()) {
    /** Il tipo [mime] fra quelli letti cosi' come sono (senza parametri, minuscolo), se c'e'. */
    fun type(mime: String): OriginalType? {
      val key = AiAssistFileTypes.baseMime(mime)
      return types.firstOrNull { AiAssistFileTypes.baseMime(it.mime) == key || (AiAssistFileTypes.isHeif(key) && AiAssistFileTypes.isHeif(AiAssistFileTypes.baseMime(it.mime))) }
    }
  }

  /**
   * Il testo: [maxBytes] il tetto in UTF-8 di quello che l'app manda (2 MiB), [chars] i caratteri che Aria legge davvero
   * con questo modello, [pages] le pagine di un PDF mandato come testo, al piu'.
   */
  data class Text(val maxBytes: Long = DefaultTextMaxBytes, val chars: Int = DefaultTextChars, val pages: Int = DefaultTextPages)

  /** Il modello di adesso guarda le foto? */
  val seesPhotos: Boolean get() = original.types.any { AiAssistFileTypes.isPhoto(it.mime) }

  /**
   * La forma da mandare per [file] (§ 4.3): l'**originale** se il tipo e' fra [Original.types] e sta nel tetto, se no il
   * **testo** (se il file ne ha), se no niente, col motivo. Per un PDF piu' lungo di quello che il modello legge, le
   * pagine di serie stanno attorno a [viewedPage].
   */
  fun plan(file: AiAssistFileInfo, viewedPage: Int = 1): AiAssistFilePlan = AiAssistFilePlanner.plan(this, file, viewedPage)

  companion object {
    const val Version = 1

    /** Le versioni del blocco `files` che questo engine sa parlare. */
    val KnownVersions: Set<Int> = setOf(Version)

    const val DefaultKeepDays = 30

    /** 25 MB (scelta 6 di Alessio, § 22): il tetto di un originale. */
    const val DefaultOriginalMaxBytes: Long = 25L * 1024 * 1024

    /** 2 MiB in UTF-8: il tetto del testo che l'app manda. */
    const val DefaultTextMaxBytes: Long = 2L * 1024 * 1024

    /** I caratteri che Aria legge di serie, a occhio (29/11): il valore vero viene da `fileTextChars` del modello. */
    const val DefaultTextChars = 120_000

    /** Le pagine di un PDF mandato come testo, al piu'. */
    const val DefaultTextPages = 100

    const val CostFree = "free"
    const val CostLow = "low"
    const val CostMedium = "medium"
    const val CostHigh = "high"
    val Costs: Set<String> = setOf(CostFree, CostLow, CostMedium, CostHigh)

    /**
     * Il blocco `files` per un modello (§ 18.6, per PampAI): i tipi che [reading] legge cosi' come sono (con le pagine
     * di un PDF), il tetto di un originale (il minore fra i 25 MB e quello del servizio), i caratteri del testo
     * ([textChars], da `AiOrchestratorConfig.fileTextChars`) e il segno di costo ([cost], da `AiFileCost`). Il sì e
     * `open` li mette l'ospite.
     */
    fun forModel(reading: dev.antigravity.fluidengine.ai.provider.AiFileReading, textChars: Int, cost: String?): AiAssistFileCapabilities =
      AiAssistFileCapabilities(
        routed = reading.routed,
        cost = cost?.takeIf { it in Costs },
        original = Original(
          maxBytes = minOf(DefaultOriginalMaxBytes, reading.maxBytes),
          types = reading.nativeTypes.sorted().map { mime -> OriginalType(mime, if (AiAssistFileTypes.isPdf(mime)) reading.pdfPages else null) },
        ),
        text = Text(chars = textChars),
      )

    /** Le capacita' prudenti, quando un servizio non e' verificato: solo testo (§ 21). */
    fun textOnly(chars: Int = DefaultTextChars, cost: String? = null): AiAssistFileCapabilities =
      AiAssistFileCapabilities(cost = cost, original = Original(types = emptyList()), text = Text(chars = chars))
  }
}

/**
 * Il file aperto nel visore, come lo descrive l'app per scegliere la forma ([AiAssistFileCapabilities.plan]). Niente
 * percorsi: il nome della pillola, il tipo, il peso se si sa, le pagine di un PDF, e se ha un testo.
 *
 * @param type il MIME del file (o quello dedotto dall'estensione).
 * @param size il peso in byte; null se non si sa (`OpenableColumns.SIZE` assente, un file dentro un archivio).
 * @param pageCount le pagine di un PDF; null se non e' un PDF o non si sa.
 * @param hasText falso se si sa che non c'e' testo (un PDF scansito senza «Leggi testo»); null se non si sa.
 * @param sensitive il file sta nella cartella sicura: non va mai ad Aria, in nessuna forma (22.4).
 */
data class AiAssistFileInfo(
  val name: String,
  val type: String,
  val size: Long? = null,
  val pageCount: Int? = null,
  val hasText: Boolean? = null,
  val sensitive: Boolean = false,
) {
  override fun toString(): String = "AiAssistFileInfo(type=$type, size=$size, pages=$pageCount)"
}

/**
 * La scelta della forma per un file (§ 4.3). [form] e' [AiAssistFileForm.Original], [AiAssistFileForm.Text] o null
 * quando Aria non puo' leggerlo ([error] dice perche'). [pages] e' l'intervallo di un PDF quando il file ha piu' pagine
 * di quelle che il modello legge ([pageLimit]); [cost] e [keepDays] sono per «Cosa vede Aria».
 */
data class AiAssistFilePlan(
  val form: String?,
  val pages: AiAssistPageRange? = null,
  val pageLimit: Int? = null,
  val textChars: Int? = null,
  val size: Long? = null,
  val cost: String? = null,
  val keepDays: Int = AiAssistFileCapabilities.DefaultKeepDays,
  val error: AiAssistError? = null,
) {
  val sendable: Boolean get() = form != null && error == null

  /**
   * Le pagine scelte dalla persona nel foglio «cambia»: valgono se stanno nel file e non sono piu' di [pageLimit];
   * altrimenti l'errore `file_pages` col numero vero.
   */
  fun withPages(range: AiAssistPageRange): AiAssistFilePlan {
    val limit = pageLimit ?: return this
    if (!range.valid) return copy(error = AiAssistError(AiAssistError.FilePages, pages = limit))
    if (range.count > limit) return copy(error = AiAssistError(AiAssistError.FilePages, pages = limit))
    return copy(pages = range, error = null)
  }
}

/** Le forme di un file nella versione 1: una sola per chat. */
object AiAssistFileForm {
  /** Il file com'e' (il PDF, la foto): per un modello che lo legge. */
  const val Original = "original"

  /** Il testo estratto dall'app, sempre `text/plain; charset=utf-8`. */
  const val Text = "text"

  /** Il MIME della forma testo. */
  const val TextMime = "text/plain; charset=utf-8"

  val All: Set<String> = setOf(Original, Text)
}

/**
 * La chat di una domanda (protocollo 4): una nuova, che nasce col file, o una che c'e' gia', dal suo nome segreto.
 * F8.63 (K-05, protocollo 5): con `history = full` anche una chat di **testo**, che nasce senza file.
 *
 * **R38 · FW-16 (4) · il titolo in «Dalle app».** Il ponte **non porta un titolo di chat**: l'app non lo manda e non lo
 * riceve, e lo sceglie PampAI quando mostra la chat. Dal ponte PampAI ha soltanto:
 * - il **nome dell'app**, dalla sua tabella ([AiAssistPolicy.Entry.name]), mai da quello che dice l'app;
 * - per una **chat dei file**, il nome del file della domanda ([AiAssistFile.name], gia' ripulito di cartelle e
 *   caratteri di controllo e salvato in `AiAssistChatRecord.fileName`), che resta anche dopo la scadenza della copia;
 * - per una **domanda della 3** con la pagina, il titolo della pagina ([AiAssistPage.title], in
 *   `AiAssistHistoryEntry.pageTitle`);
 * - per una **chat di testo** del 5, nessun titolo: solo le domande e le risposte.
 *
 * Un filo importato ([AiAssistClient.importChats]) e' diverso: il suo titolo e' quello dell'app,
 * [AiAssistImportThread.title], e sta nell'archivio delle importazioni. Un'app che volesse dare un titolo a una chat del
 * ponte oggi non ha un campo per farlo: sarebbe una capacita' nuova del 5.
 */
sealed interface AiAssistChat {
  /** Una chat nuova: nasce col file della domanda, o (protocollo 5, `history = full`) senza file. */
  data object New : AiAssistChat

  /** Una chat che c'e' gia': [chatId] e' il nome segreto che PampAI ha dato all'app. */
  class Existing(val chatId: String) : AiAssistChat {
    override fun equals(other: Any?): Boolean = other is Existing && other.chatId == chatId
    override fun hashCode(): Int = chatId.hashCode()

    /** Il nome segreto non va mai nei log (SEC-35). */
    override fun toString(): String = "AiAssistChat.Existing(…)"
  }
}

/**
 * Il file da mandare con una domanda (`files[0]` di `assist_ask`): il nome della pillola (senza cartelle), il tipo del
 * file per la persona, la forma scelta con `plan`, le pagine di un PDF e la **sorgente gia' aperta dall'app**. L'app non
 * inoltra mai l'Uri di un'altra app: anche un file arrivato con «Apri con» lo apre lei e ne passa il flusso.
 */
class AiAssistFile(
  val name: String,
  val type: String,
  val form: String,
  val source: AiAssistFileSource,
  val pages: AiAssistPageRange? = null,
) {
  /** Il MIME della forma che passa: il tipo del file per l'originale, il testo in UTF-8 per il testo. */
  val mime: String get() = if (form == AiAssistFileForm.Text) AiAssistFileForm.TextMime else AiAssistFileTypes.baseMime(type)

  override fun toString(): String = "AiAssistFile(type=$type, form=$form, size=${source.size})"
}

/**
 * Il biglietto di una domanda partita con `AiAssistClient.start`: [sendId] (l'id dell'invio, dell'app), [requestId]
 * (della domanda, di PampAI) e [chatId] (il nome segreto della chat). Con il biglietto l'app osserva la domanda
 * (`observe`), anche dopo averla nascosta, e la ferma (`cancel`). [toString] non mostra il nome della chat.
 */
data class AiAssistTicket(val sendId: String, val requestId: String, val chatId: String?) {
  override fun toString(): String = "AiAssistTicket(requestId=$requestId)"
}

/** L'esito di `AiAssistClient.start`: la domanda e' partita ([Started]) o e' stata rifiutata prima ([Refused]). */
sealed interface AiAssistStart {
  data class Started(val ticket: AiAssistTicket) : AiAssistStart
  data class Refused(val error: AiAssistError) : AiAssistStart
}

/**
 * Cosa Aria ha avuto del file in una domanda (l'evento `attachment used`, la riga piccola della card): la forma e la
 * parte data al modello, le pagine di un PDF o i caratteri ([chars] di [ofChars]) di un testo.
 */
data class AiAssistFileUse(
  val form: String,
  val pages: AiAssistPageRange? = null,
  val chars: Int? = null,
  val ofChars: Int? = null,
  val type: String? = null,
)

/**
 * Una chat dei file come la vede l'app proprietaria (`assist_chat`, § 8.4 e § 13): se c'e', se la copia del file c'e'
 * ancora ([filePresent]) e fino a quando ([fileUntilMillis]), quante domande, l'ultima e la sua risposta ([last]: per
 * far ricomparire la risposta nel visore riaperto dopo che l'app e' morta, UX-153).
 */
data class AiAssistChatInfo(
  val exists: Boolean,
  /** F8.63 (K-05): una chat di testo (protocollo 5), senza file. */
  val text: Boolean = false,
  val filePresent: Boolean = false,
  val fileUntilMillis: Long? = null,
  val questions: Int = 0,
  val lastAtMillis: Long? = null,
  val last: AiAssistChatLast? = null,
  val error: AiAssistError? = null,
)

/**
 * L'ultima domanda di una chat, con la sua risposta e l'esito (`done` o il codice dell'errore).
 *
 * [requestId] (R6-C2) e' l'identita' della domanda (il `requestId` del suo biglietto): il cliente riprende un biglietto da
 * qui solo se e' il suo. Senza (un ospite di prima, o una domanda che non ha chiamato il modello) la ripresa da'
 * l'interruzione: la risposta di un'altra domanda non passa mai per quella chiesta. Come informazione della chat
 * (`chatInfo`, «Riprendi la conversazione») l'ultima risposta resta quella che era.
 */
data class AiAssistChatLast(val question: String, val answer: String, val outcome: String, val requestId: String? = null) {
  override fun toString(): String = "AiAssistChatLast(question=${question.length}, answer=${answer.length}, outcome=$outcome, requestId=${requestId != null})"
}
