package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * I numeri dell'ospite dell'assistenza. Quelli di serie sono «a occhio» (26/11/2026), coi motivi nel contratto di F9.1
 * (§ 6 e § 8): stanno lontani dal buffer di Binder (1 MB per processo, meta' per le transazioni a senso unico) e dal
 * contesto dei tre fornitori di PampAI.
 *
 * @param maxInputChars il testo di un compito: 24 000 caratteri, ~48 KB in un `Parcel`, ~6 000 gettoni.
 * @param maxOutputChars la risposta: oltre, l'ospite ferma l'esecutore e chiude con quello che ha.
 * @param maxPerApp le domande in corso di un'app; [maxTotal] di tutte.
 * @param startsPerMinute le domande che un'app puo' fare in un minuto: un'app che gira a vuoto non svuota la quota.
 * @param minTimeoutMillis / [maxTimeoutMillis] il tempo di una domanda, come lo tiene l'ospite.
 * @param flushMillis ogni quanto, al massimo, l'ospite manda i pezzi: 50 ms, un invio ogni tre fotogrammi a 60 Hz.
 * @param keepMillis quanto una domanda finita resta leggibile con `assist_poll`.
 * @param fileOpenMillis F9.13: il tempo per **aprire** l'indirizzo di un file, dal permesso (60 s, a occhio, 29/11).
 * @param fileStallMillis F9.13: il trasferimento **fermo**, nessun byte (15 s): tubo e sorgente si chiudono con un errore.
 * @param fileTransferMillis F9.13: il tempo di **tutto** il trasferimento (120 s).
 * @param fileKeepDays F9.13: i giorni della copia di PampAI **dall'ultima domanda** che ha dato il file al modello (30).
 * @param sendIdMillis F9.13: quanto l'ospite ricorda un `sendId`, per il nuovo tentativo con lo stesso id (10 min).
 * @param dictateTransferMillis F8.64 (K-01): il passo del **trasferimento** dell'audio di una dettatura, dall'accettazione
 *   all'audio ricevuto e controllato (60 s; anche la scadenza dell'indirizzo nell'app).
 * @param dictateTranscribeMillis F8.64: il passo della **trascrizione** (60 s).
 * @param dictateCleanMillis F8.64: il passo della **pulizia** (30 s); oltre, torna il testo grezzo.
 * @param dictateReceiptMillis F8.64: quanto restano le ricevute senza contenuto delle dettature, per i doppioni (24 ore).
 * @param confirmMillis F8.123 (P-02 d): il tetto delle **attese del sì** di una domanda (120 s, a occhio, 6/12/2026:
 *   il tempo di leggere una conferma; uguale al tetto delle domande). Durante un'attesa il tempo massimo della domanda e'
 *   fermo; oltre il tetto, `timeout`. F8.123b: il tetto e' di **tutte** le attese insieme, non di ognuna: due conferme
 *   da 90 s non stanno nei 120 s, e a tetto finito non se ne concedono altre.
 *
 * I tre passi della dettatura sono **separati** da [maxTimeoutMillis] (120 s, il tetto delle domande): una dettatura
 * lunga puo' arrivare a 150 s senza che un passo sfori il suo. Scelti in F8.64 (01/12/2026) coi numeri del piano della
 * tastiera: 5 minuti di WAV sono 9,6 MB, un minuto basta anche a una rete lenta; una trascrizione di 5 minuti con Whisper
 * ci sta; la pulizia e' una risposta corta.
 */
data class AiAssistLimits(
  val maxInputChars: Int = 24_000,
  val maxOutputChars: Int = 32_000,
  val maxPerApp: Int = 2,
  val maxTotal: Int = 4,
  val startsPerMinute: Int = 30,
  val minTimeoutMillis: Long = 1_000L,
  val maxTimeoutMillis: Long = 120_000L,
  val flushMillis: Long = 50L,
  val keepMillis: Long = 60_000L,
  val fileOpenMillis: Long = 60_000L,
  val fileStallMillis: Long = 15_000L,
  val fileTransferMillis: Long = 120_000L,
  val fileKeepDays: Int = AiAssistFileCapabilities.DefaultKeepDays,
  val sendIdMillis: Long = 600_000L,
  val dictateTransferMillis: Long = 60_000L,
  val dictateTranscribeMillis: Long = 60_000L,
  val dictateCleanMillis: Long = 30_000L,
  val dictateReceiptMillis: Long = 86_400_000L,
  val confirmMillis: Long = 120_000L,
)

/** Dove l'ospite manda gli invii di una domanda (il canale di ritorno dell'app). Falso: l'app non c'e' piu'. */
internal fun interface AiAssistListener {
  fun deliver(batch: String): Boolean

  /** La domanda e' finita e l'ultimo invio e' partito: il canale si puo' lasciare. */
  fun closed() {}
}

/**
 * L'ospite dell'assistenza, **senza Android**: il pezzo che PampAI tiene per tutta la vita del processo (nel suo grafo)
 * e che `AiAssistHostProvider` usa per ogni chiamata. Riceve chiamanti gia' verificati dal sistema ([AiAssistCaller]) e
 * decide, nell'ordine:
 *
 * 1. l'app e' nella tabella ([policy]) e l'utente non l'ha rifiutata o bloccata ([consents]): altrimenti
 *    `not_authorized`. **La prima volta** (F9.1b) la domanda riceve `consent_required` con `needs = [app]`, e
 *    all'esecutore non arriva niente finche' l'utente non dice sì nel foglio di PampAI;
 * 2. il compito e' conosciuto (`needs_update`) e concesso (`not_authorized`), il testo sta nei tetti (`too_large`);
 * 3. la pagina: solo con l'ambito `page` e col sì dell'utente per quell'app, altrimenti `consent_required` (con
 *    `needs = [page]`, o `[app, page]` la prima volta: un foglio solo) e **all'esecutore non arriva niente**;
 * 4. PampAI e' pronta ([ready]: `not_ready`), non ci sono troppe domande insieme (`busy`) ne' troppe al minuto
 *    (`limit_reached`).
 *
 * Poi fa partire l'[executor] e ne raccoglie i pezzi: testo a parole intere e ripulito dalle chiavi
 * ([AiAssistRedaction]), un invio ogni [AiAssistLimits.flushMillis] al massimo. Ferma l'esecutore quando l'app annulla,
 * quando l'app muore, quando scade il tempo, quando l'utente blocca l'app o le toglie il sì per la pagina; in tutti
 * questi casi l'app riceve subito la fine, anche se l'esecutore tarda a fermarsi. Gli errori dell'esecutore escono come
 * codici: un messaggio di eccezione non esce mai.
 *
 * Le impostazioni di PampAI («App che usano PampAI») passano da qui ([setAppConsent], [setPageConsent], [forget]), cosi'
 * una revoca ferma anche le domande in corso.
 *
 * **La chat «Dalle app»** (F9.1b, F9.1c): a ogni domanda finita (anche fermata o fallita, non quelle rifiutate prima di
 * partire) l'ospite consegna a [history] un [AiAssistHistoryEntry], col testo di partenza e la risposta interi e senza le
 * righe della pagina. Le voci restano finche' l'utente non le toglie.
 *
 * @param wallClock l'ora delle voci della cronologia (millisecondi dell'epoca), e da F9.13 delle scadenze delle copie.
 *
 * **F9.13 · i file e le chat (protocollo 4).** Con [files] l'ospite parla anche la 4: un'app con l'ambito `file` manda
 * il file aperto come allegato di una chat che resta in PampAI. L'ospite applica l'ordine dei controlli del § 12 della
 * bozza **prima** di aprire qualunque indirizzo e di chiamare l'esecutore; legge l'indirizzo col cancello del file
 * (tetti durante la lettura, byte in piu', fine del flusso e `checkError`, tipo dai primi byte, impronta, una scrittura);
 * rende la chat pronta solo col file salvato; mette in fila le domande della stessa chat; ricorda il `sendId`; continua
 * la risposta anche se l'app muore; controlla prima di ogni domanda che il modello legga la forma della chat; accetta i
 * rimandi solo nei tre casi del § 8.4; rinnova la scadenza della copia a ogni domanda e la toglie 30 giorni dopo
 * l'ultima. Dall'app **nessuno strumento**, qualunque cosa chieda.
 *
 * @param files le parti di PampAI per i file; null: solo la 3.
 * @param log un registro di codici e conteggi (mai nomi di file, `chatId` o indirizzi, SEC-35); null: niente.
 * @param io dove l'ospite legge gli indirizzi (letture bloccanti).
 *
 * **F8.63 · `history` e le chat di testo (protocollo 5, K-05).** Con [texts] l'ospite parla anche il 5. Una domanda del 5
 * porta `history`:
 * - `none`: **niente resta**. Nessuna voce in [history] (la chat «Dalle app»), nessuna chat, nemmeno se la domanda va
 *   in errore, si ferma o scade; l'esecutore riceve `AiAssistCall.history = none` e non salva niente. Con una chat (un
 *   `chat.id` durevole, o `chat.new`) si rifiuta.
 * - `full`: crea (`chat.new`, **anche senza file**, con l'ambito `chat`) o allunga (`chat.id`) una chat di testo
 *   dell'app, nella fila della chat come quelle dei file. La chat diventa pronta quando la prima domanda arriva al
 *   modello; la risposta continua anche se l'app muore. Solo `answer`.
 *
 * Nel 5 l'ospite **monta il turno** (`AiAssistCall.prompt`, [AiAssistWriting]): per gli strumenti di scrittura (K-02:
 * `clarify`, `custom` con l'istruzione, `translate` con le lingue BCP-47) le regole e il testo chiuso come dato; per una
 * domanda col testo del campo (solo col sì di quella domanda) la domanda e il campo chiuso come dato. Il turno intero sta
 * sotto `maxInputChars` (24.000), altrimenti `too_large` prima di partire. A domanda finita dice all'app la lingua del
 * testo e cosa uno strumento di scrittura non ha conservato (a capo, emoji, menzioni, indirizzi). Un'app con
 * `requiresHistory` (la tastiera) che manda una domanda della 3 o della 4 riceve `failed` e niente parte.
 *
 * @param texts F8.63: le chat di testo di PampAI (il protocollo 5); null: niente 5.
 *
 * **F8.64 · la dettatura (K-01).** Con [dictation] (e [texts]: la dettatura vive nel 5) l'ospite offre `assist_dictate`.
 * Una dettatura (`dictate`) passa i controlli **prima** di aprire l'indirizzo dell'audio e di chiamare qualunque servizio
 * (la tabella, il blocco, l'ambito `dictate`, `history = none`, lo stile, la lingua, il vocabolario, il testo prima del
 * cursore col suo sì, l'audio: l'indirizzo dell'app che chiama, il formato, il peso dichiarato sotto i 5 minuti; i sì;
 * pronta, non occupata). Poi tre passi coi loro limiti (`dictate*Millis`, separati dai 120 s): riceve l'audio col
 * cancello (WAV canonico controllato, silenzio riconosciuto senza chiamare il servizio), trascrive col servizio di
 * PampAI, **cancella subito la copia e lo conferma**, manda il testo grezzo, poi lo ripulisce con l'esecutore (il turno
 * montato da `AiAssistDictation.prompt`, `history = none`). Se la pulizia non riesce torna il grezzo. Niente in [history],
 * niente chat; i doppioni (chiamante + identificativo) si scartano anche dopo un riavvio, con le ricevute senza
 * contenuto; un annullamento arrivato prima dell'accettazione la ferma prima di leggere. Se l'app muore la dettatura
 * continua, e la si riprende con `dictate_status` finche' l'ospite la tiene (un minuto dopo la fine).
 *
 * @param dictation F8.64: le parti di PampAI per la dettatura (il servizio di trascrizione, chi apre gli indirizzi, lo
 *   spazio dell'audio, le ricevute); null: niente dettatura.
 *
 * **F8.123 · le domande non fidate e la conferma (M-15 di Mail, P-02 di PampAI).**
 * - Nel 3 l'ospite **monta il turno** con la cornice «è un dato» (`AiAssistWriting.promptV3`): il testo da riscrivere o
 *   riassumere e la pagina stanno fra i sigilli, e l'esecutore lo prende con `AiAssistWriting.turn`, mai due volte.
 * - Il campo `untrusted` (in ogni protocollo): l'esecutore riceve `AiAssistCall.untrusted` e le regole
 *   (`AiAssistCall.rules`: solo letture dell'app che chiede); nel 3 `tools` scende a `caller_only`. Se l'esecutore
 *   scrive una ricevuta, chiede una conferma o dice uno strumento che non e' dell'app che chiede (o la ricerca degli
 *   strumenti), l'ospite **ferma la domanda** con `failed` e quella cosa non arriva all'app.
 * - L'attesa del sì (`AiAssistSink.awaitingConfirmation`) ferma il tempo massimo e lo fa ripartire col rimasto
 *   (`confirm waiting` e `done` all'app), con un tetto per tutte le attese ([AiAssistLimits.confirmMillis]). Solo nel 3,
 *   fidata, con gli strumenti.
 *
 * **F8.123b · il seguito della review.**
 * - `assist_untrusted` si annuncia solo se l'esecutore applica il contratto (`AiAssistExecutor.untrustedContract`); se
 *   no una domanda marcata, o in una chat marcata, si rifiuta all'ingresso (`needs_update`, `needs = [untrusted]`).
 * - L'esecutore di una domanda non fidata gira con il segno `FluidUntrusted` nel contesto: l'orchestratore (solo gli
 *   strumenti ammessi dal catalogo filtrato, e che leggono), gli strumenti remoti (solo letture dell'app che chiede,
 *   niente scritture nemmeno col sì), i connettori, la memoria e la rete dell'engine si fermano prima di agire, e la
 *   domanda finisce con `failed`. Le risposte degli strumenti arrivano al modello in `<tool-…>`.
 * - Il segno resta con la chat (`AiAssistChatRecord.untrusted`) e con la voce di «Dalle app»: le domande dopo, nel 4 e
 *   nel 5, sono non fidate anche senza il campo.
 * - Nel 4 una domanda non fidata ha il suo turno (`AiAssistWriting.promptFile`), e il file si aggiunge con
 *   `AiAssistPrompt.file`; nel 5 la domanda libera non fidata sta in `<request-…>`.
 * - Gli eventi `confirm` portano `remainingMillis` e `pauseMillis`.
 *
 * **R38 · P-31a e P-31c · i pezzi comuni.**
 * - [results]: il registro dei risultati di PampAI (`<pampai>.ai.result`, [AiAssistResultRegistry]); l'ospite risponde a
 *   `result_release` (solo col cancello di sempre, solo i risultati dell'app che chiama) quando c'e' almeno un pezzo che
 *   porta risultati, e toglie i risultati di un'app col «no» all'app, con «Dimentica» e con la revoca del bisogno.
 * - [parts]: i pezzi che portano le capacita' nuove del 5 ([AiAssistHostPart]), coi loro metodi e i loro blocchi.
 * - I sì per bisogno ([setNeedConsent], [needConsent], [consentsOf], [consentRefusal]): una sola strada per `image_edit`,
 *   `images`, `web`, `gallery`, `transcribe`, `correct` e quelli di prima.
 *
 * @param results R38 · P-31a: il registro dei risultati; null: niente `result_release`.
 * @param parts R38 · P-31a: i pezzi delle capacita' nuove; vuoto: l'ospite di prima.
 */
class AiAssistHost(
  private val executor: AiAssistExecutor,
  val consents: AiAssistConsentStore,
  val policy: AiAssistPolicy = AiAssistPolicy(),
  val limits: AiAssistLimits = AiAssistLimits(),
  private val ready: () -> ReadyState = { ReadyState(true) },
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val history: AiAssistHistory? = null,
  private val wallClock: () -> Long = { System.currentTimeMillis() },
  val files: AiAssistFileHost? = null,
  private val log: ((String) -> Unit)? = null,
  private val io: CoroutineDispatcher = Dispatchers.IO,
  val texts: AiAssistTextChats? = null,
  val dictation: AiAssistDictationHost? = null,
  val results: AiAssistResultRegistry? = null,
  val parts: List<AiAssistHostPart> = emptyList(),
) {
  /** La firma della R37, senza [results] e [parts]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    executor: AiAssistExecutor,
    consents: AiAssistConsentStore,
    policy: AiAssistPolicy = AiAssistPolicy(),
    limits: AiAssistLimits = AiAssistLimits(),
    ready: () -> ReadyState = { ReadyState(true) },
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
    history: AiAssistHistory? = null,
    wallClock: () -> Long = { System.currentTimeMillis() },
    files: AiAssistFileHost? = null,
    log: ((String) -> Unit)? = null,
    io: CoroutineDispatcher = Dispatchers.IO,
    texts: AiAssistTextChats? = null,
    dictation: AiAssistDictationHost? = null,
  ) : this(executor, consents, policy, limits, ready, scope, clock, history, wallClock, files, log, io, texts, dictation, null, emptyList())

  private val lock = Any()
  /**
   * R38 · P-31a · Le revoche per pacchetto **e bisogno** («pacchetto|bisogno»), contate sotto il lucchetto: il «no» a un sì
   * alza il suo conto, il «no» all'app e «Dimentica» il conto dell'app (che vale per tutti). Una pubblicazione che ha scritto
   * l'indice fuori dal lucchetto ([publishResult]) non si vede se nel frattempo e' cambiato il conto dell'app o quello di un
   * bisogno che copre il suo ([AiAssistConsentNeeds.coveredBy]); il «no» a un altro bisogno non la tocca.
   */
  private val revokedCount = HashMap<String, Long>()
  private val denials = results?.transcriptionLedger ?: AiAssistTranscribeLedger(null)
  private val sessions = LinkedHashMap<String, Session>()
  private val importInbox = AiAssistImportInbox(clock)
  private val starts = HashMap<String, ArrayDeque<Long>>()

  /** F9.13: i `sendId` visti, per il nuovo tentativo con lo stesso id (pacchetto|sendId → la domanda). */
  private val sent = LinkedHashMap<String, Sent>()

  private class Sent(val requestId: String, val chatId: String?, val atMillis: Long)

  /**
   * F9.13: la fila delle chat (§ 8.2). PampAI la usa anche per le domande scritte nella stessa chat, cosi' vanno una
   * dopo l'altra con quelle dell'app.
   */
  val chatQueue: AiAssistChatQueue = AiAssistChatQueue()

  /** F9.13: i giorni della copia di un file dall'ultima domanda (per il foglio del sì). */
  val fileKeepDays: Int get() = limits.fileKeepDays

  // Assente = da agganciare, false = avvio in corso, true = pronto. Nessun lock dell'ospite
  // durante la lettura del deposito. Una chiamata concorrente o rientrante può riprovare.
  private val attached = ConcurrentHashMap<AiAssistHostPart, Boolean>()

  internal fun ensureAttached(part: AiAssistHostPart): Boolean {
    attached.putIfAbsent(part, false)?.let { return it }
    try {
      part.attach(this)
      attached[part] = true
      return true
    } catch (failure: Exception) {
      attached.remove(part)
      // Il registro P-31a mancante è un errore di configurazione permanente del costruttore.
      if (failure is IllegalArgumentException && results == null && part.feature.results) throw failure
      return false
    }
  }

  /** R38 · P-31a: i metodi dei pezzi (nome → chi risponde), controllati alla nascita. */
  private val partMethods: Map<String, AiAssistPartMethod> = buildMap {
    if (parts.any { it is AiAssistTranscriptionHost || it is AiAssistCorrectHost }) {
      put("budget_status", AiAssistPartMethod { caller, request, _ ->
        AskOutcome(budgetStatus(caller.packageName, request), null)
      })
    }
    for (part in parts) {
      for ((name, method) in part.methods) {
        require(name !in CoreMethods && name !in this) { "metodo del ponte gia' usato: $name" }
        put(name, AiAssistPartMethod { caller, request, listener ->
          val refused = if (ensureAttached(part)) null else openingRefusal(part, caller.packageName, name, request)
          if (refused == null) method.call(caller, request, listener)
          else AskOutcome(JsonObject(AiAssistProtocol.errorResponse(refused) + ("type" to JsonPrimitive("refused"))), null)
        })
      }
    }
  }

  /** Il pezzo non e' ancora agganciato: il rifiuto per l'app, o null se l'aggancio e' finito proprio adesso. */
  private fun openingRefusal(part: AiAssistHostPart, packageName: String, method: String, request: JsonObject?): AiAssistError? {
    consentRefusal(packageName, setOf(part.feature.needs))?.let { return it }
    val kept = part.whileOpening(packageName, method, request)
    // R39-AB: chi ha ricordato la richiesta riprova l'aggancio: se e' finito nel frattempo, il metodo risponde davvero.
    if (attached[part] == true || kept != null && ensureAttached(part)) return null
    return kept ?: AiAssistError(AiAssistError.NotReady, retryAfterMillis = 1_000,
      needs = if (part is AiAssistTranscriptionHost) setOf(AiAssistError.NeedsTranscribe) else emptySet())
  }

  init {
    require(parts.map { it.feature.capability }.distinct().size == parts.size) { "due pezzi con la stessa capacita'" }
    parts.forEach { ensureAttached(it) }
    // All'avvio di PampAI si puliscono le chat in attesa e i temporanei rimasti, e si tolgono le copie scadute (§ 8.1).
    // F8.63: anche le chat di testo mai partite.
    if (files != null || texts != null) runCatching { sweepFiles(startup = true) }
    // F8.64: l'audio rimasto da una caduta si toglie; una dettatura presa e mai finita era del processo di prima: interrotta.
    dictationParts?.let { dh ->
      runCatching { dh.temps.cleanTemps() }
      runCatching {
        dh.receipts.all().filter { it.accepted && !it.finished }.forEach {
          dh.receipts.put(it.copy(finished = true, outcome = AiAssistError.Interrupted, spent = true))
        }
      }
    }
  }

  // ── per PampAI (le impostazioni) ──────────────────────────────────────────────────────────────────────────

  /**
   * Il sì per usare PampAI da un'app (F9.1b). Il «no» ([AiAssistConsentState.Denied]) e' anche il blocco: da subito
   * `not_authorized`, e le sue domande in corso si fermano. R36 · P-30b: anche le sue importazioni (F8.148). Il no e il
   * salvataggio di un filo della stessa app (`AiAssistChatImporter.saveComplete`) passano uno alla volta: un filo non
   * ancora accolto resta fuori, e uno gia' in salvataggio finisce prima che questa chiamata ritorni (che quindi puo'
   * aspettare quella transazione).
   *
   * R39-AB · Torna l'esito: un sì dato mentre la trascrizione apre il suo archivio può non essere salvato
   * ([AiAssistChoiceOutcome.NotReady]), e allora va chiesto di nuovo.
   */
  fun setAppConsent(packageName: String, consent: AiAssistConsentState): AiAssistChoiceOutcome =
    setAppConsent(packageName, consent, stamp = null)

  internal fun setAppConsent(
    packageName: String,
    consent: AiAssistConsentState,
    stamp: List<Long>?,
    onlyIfNotAsked: Boolean = false,
  ): AiAssistChoiceOutcome {
    val need = AiAssistError.NeedsApp
    if (consent == AiAssistConsentState.Allowed) {
      val outcome = changeConsent(packageName, need, consent, explicitStamp = stamp, onlyIfNotAsked = onlyIfNotAsked) {
        consents.setAppConsent(packageName, consent)
      }
      if (outcome == AiAssistChoiceOutcome.Applied) parts.forEach { runCatching { it.consentChanged(packageName, need, consent) } }
      return outcome
    }
    // Come per la revoca dell'importazione, la scrittura è in fila con l'ultimo salvataggio.
    // Anche se fallisce si interrompono gli accessi, ma il chiamante riceve il fallimento.
    val retiring = ArrayList<AiAssistResultRegistry.Entry>()
    var outcome: AiAssistChoiceOutcome? = null
    try {
      importInbox.revokeIf(packageName) {
        val o = changeConsent(packageName, need, consent, retiring, explicitStamp = stamp, onlyIfNotAsked = onlyIfNotAsked) {
          consents.setAppConsent(packageName, consent)
        }
        outcome = o
        o != AiAssistChoiceOutcome.Stale
      }
      return outcome!!
    } finally {
      if (outcome != AiAssistChoiceOutcome.Stale) {
        stopAll(packageName, AiAssistError(AiAssistError.NotAuthorized)) { true }
        parts.forEach { runCatching { it.consentChanged(packageName, need, consent) } }
        results?.retire(retiring)
      }
    }
  }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("setAppConsent")
  fun setAppConsentWithoutOutcome(packageName: String, consent: AiAssistConsentState) { setAppConsent(packageName, consent) }

  /** Blocca (il «no» di [setAppConsent]) o sblocca (il sì) un'app. L'esito è quello di [setAppConsent]. */
  fun setBlocked(packageName: String, blocked: Boolean): AiAssistChoiceOutcome =
    setAppConsent(packageName, if (blocked) AiAssistConsentState.Denied else AiAssistConsentState.Allowed)

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("setBlocked")
  fun setBlockedWithoutOutcome(packageName: String, blocked: Boolean) { setBlocked(packageName, blocked) }

  /** Il sì per la pagina di un'app. Toglierlo ferma le sue domande in corso che hanno una pagina. */
  fun setPageConsent(packageName: String, consent: AiAssistConsentState) {
    setPageConsent(packageName, consent, stamp = null)
  }

  internal fun setPageConsent(
    packageName: String,
    consent: AiAssistConsentState,
    stamp: List<Long>?,
    onlyIfNotAsked: Boolean = false,
  ): AiAssistChoiceOutcome {
    synchronized(lock) {
      if (onlyIfNotAsked && needConsent(packageName, AiAssistError.NeedsPage) != AiAssistConsentState.NotAsked) {
        return AiAssistChoiceOutcome.Stale
      }
      if (stamp != null) {
        val expected = if (consent == AiAssistConsentState.Allowed) {
          revokedSnapshotLocked(packageName, AiAssistError.NeedsPage)
        } else {
          revokedSnapshotLocked(packageName, AiAssistError.NeedsApp)
        }
        if (stamp != expected || needConsent(packageName, AiAssistError.NeedsApp) != AiAssistConsentState.Allowed) {
          return AiAssistChoiceOutcome.Stale
        }
      }
      consents.setPageConsent(packageName, consent)
      if (consent != AiAssistConsentState.Allowed) revokedLocked(packageName, AiAssistError.NeedsPage)
    }
    if (consent != AiAssistConsentState.Allowed) stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired)) { it.hasPage }
    return AiAssistChoiceOutcome.Applied
  }

  /**
   * F9.13: il sì per i file di un'app («Può mandare i file»). Toglierlo ferma le sue domande con un file in corso e
   * blocca le domande **dall'app** nelle chat che ci sono (`consent_required`, `needs: ["file"]`). In PampAI la persona
   * continua come vuole.
   */
  fun setFileConsent(packageName: String, consent: AiAssistConsentState) {
    setFileConsent(packageName, consent, stamp = null)
  }

  internal fun setFileConsent(
    packageName: String,
    consent: AiAssistConsentState,
    stamp: List<Long>?,
    onlyIfNotAsked: Boolean = false,
  ): AiAssistChoiceOutcome {
    synchronized(lock) {
      if (onlyIfNotAsked && needConsent(packageName, AiAssistError.NeedsFile) != AiAssistConsentState.NotAsked) {
        return AiAssistChoiceOutcome.Stale
      }
      if (stamp != null) {
        val expected = if (consent == AiAssistConsentState.Allowed) {
          revokedSnapshotLocked(packageName, AiAssistError.NeedsFile)
        } else {
          revokedSnapshotLocked(packageName, AiAssistError.NeedsApp)
        }
        if (stamp != expected || needConsent(packageName, AiAssistError.NeedsApp) != AiAssistConsentState.Allowed) {
          return AiAssistChoiceOutcome.Stale
        }
      }
      consents.setFileConsent(packageName, consent)
      if (consent != AiAssistConsentState.Allowed) revokedLocked(packageName, AiAssistError.NeedsFile)
    }
    if (consent != AiAssistConsentState.Allowed) {
      // F8.63: le chat di testo non hanno file: il sì per i file non le tocca.
      stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsFile))) { it.chatId != null && !it.textChat }
    }
    return AiAssistChoiceOutcome.Applied
  }

  /** Dimentica un'app: tutte le scelte tornano «da chiedere»; le sue domande in corso si fermano. */
  fun forget(packageName: String) {
    val retiring = ArrayList<AiAssistResultRegistry.Entry>()
    try {
      changeConsent(packageName, AiAssistError.NeedsApp, AiAssistConsentState.NotAsked, retiring) { consents.forget(packageName) }
    } finally {
      importInbox.forget(packageName)
      stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp))) { true }
      parts.forEach { runCatching { it.consentChanged(packageName, AiAssistError.NeedsApp, AiAssistConsentState.NotAsked) } }
      results?.retire(retiring)
    }
  }

  /**
   * R38 · P-31c · Il sì di [packageName] per [need] ([AiAssistConsentNeeds]): una sola strada per tutti i bisogni. `app`,
   * `page` e `file` passano dai loro metodi di sempre (con le loro revoche); per i bisogni nuovi una revoca toglie subito i
   * risultati di quel bisogno ([AiAssistConsentNeeds.resultKinds]) e lo dice ai pezzi, che fermano il lavoro in corso. Lo
   * scrivono il foglio del sì ([AiAssistConsent.answer]) e «App che usano PampAI».
   *
   * R39-AB · Torna l'esito, come [setAppConsent].
   */
  fun setNeedConsent(packageName: String, need: String, consent: AiAssistConsentState): AiAssistChoiceOutcome =
    setNeedConsent(packageName, need, consent, stamp = null)

  internal fun setNeedConsent(
    packageName: String,
    need: String,
    consent: AiAssistConsentState,
    stamp: List<Long>?,
    onlyIfNotAsked: Boolean = false,
  ): AiAssistChoiceOutcome {
    when (need) {
      AiAssistError.NeedsApp -> return setAppConsent(packageName, consent, stamp, onlyIfNotAsked)
      AiAssistError.NeedsPage -> {
        val outcome = setPageConsent(packageName, consent, stamp, onlyIfNotAsked)
        if (outcome != AiAssistChoiceOutcome.Applied) return outcome
      }
      AiAssistError.NeedsFile -> {
        val outcome = setFileConsent(packageName, consent, stamp, onlyIfNotAsked)
        if (outcome != AiAssistChoiceOutcome.Applied) return outcome
      }
      else -> {
        require(AiAssistConsentNeeds.known(need)) { "bisogno sconosciuto" }
        val retiring = ArrayList<AiAssistResultRegistry.Entry>()
        var outcome: AiAssistChoiceOutcome? = null
        try {
          outcome = changeConsent(
            packageName, need, consent, retiring,
            explicitStamp = stamp,
            requireAppAllowed = stamp != null,
            onlyIfNotAsked = onlyIfNotAsked,
          ) { consents.setNeedConsent(packageName, need, consent) }
          if (outcome != AiAssistChoiceOutcome.Applied) return outcome!!
        } finally {
          if (consent != AiAssistConsentState.Allowed && outcome != AiAssistChoiceOutcome.Stale) {
            parts.forEach { runCatching { it.consentChanged(packageName, need, consent) } }
            results?.retire(retiring)
          }
        }
        if (consent != AiAssistConsentState.Allowed) return AiAssistChoiceOutcome.Applied
      }
    }
    parts.forEach { runCatching { it.consentChanged(packageName, need, consent) } }
    return AiAssistChoiceOutcome.Applied
  }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("setNeedConsent")
  fun setNeedConsentWithoutOutcome(packageName: String, need: String, consent: AiAssistConsentState) {
    setNeedConsent(packageName, need, consent)
  }

  /**
   * Un sì iniziato prima di una revoca non la può scavalcare. La verifica del registro precedente e
   * la pulizia usano il lock dei lavori solo FUORI da lock. Alla scrittura si confrontano di nuovo
   * i contatori di revoca. Il diniego provvisorio copre anche il rollback del deposito dei consensi.
   */
  private fun changeConsent(
    pkg: String, need: String, consent: AiAssistConsentState,
    retiring: MutableList<AiAssistResultRegistry.Entry> = ArrayList(),
    explicitStamp: List<Long>? = null,
    requireAppAllowed: Boolean = false,
    onlyIfNotAsked: Boolean = false,
    write: () -> Unit,
  ): AiAssistChoiceOutcome {
    val grant = consent == AiAssistConsentState.Allowed
    // Anche supportsNeed può attendere. Un sì deve portare la generazione che aveva all'ingresso (o prima di appAllowed, P-116).
    val stamp = explicitStamp ?: if (grant) admissionStamp(pkg, need) else null
    val supported = need == AiAssistError.NeedsApp || consents.supportsNeed(need)
    if (grant && !supported) return AiAssistChoiceOutcome.Unsupported
    if (grant && (need == AiAssistError.NeedsTranscribe || need == AiAssistError.NeedsApp)) {
      val clean = denials.denied(pkg, need) ||
        (consents.transcriptionRevisionOf(pkg) == null && consents.needConsent(pkg, need) != AiAssistConsentState.Allowed)
      if (clean && parts.filterIsInstance<AiAssistTranscriptionHost>().any { !it.removeRevoked(pkg) }) return AiAssistChoiceOutcome.NotReady
    }
    synchronized(lock) {
      if (onlyIfNotAsked && needConsent(pkg, need) != AiAssistConsentState.NotAsked) return AiAssistChoiceOutcome.Stale
      val expectedStamp = if (grant) revokedSnapshotLocked(pkg, need) else revokedSnapshotLocked(pkg, AiAssistError.NeedsApp)
      if (stamp != null && stamp != expectedStamp) return AiAssistChoiceOutcome.Stale
      if (requireAppAllowed && needConsent(pkg, AiAssistError.NeedsApp) != AiAssistConsentState.Allowed) {
        return AiAssistChoiceOutcome.Stale
      }
      if (!grant) {
        revokedLocked(pkg, need)
        if (need == AiAssistError.NeedsApp || need == AiAssistError.NeedsTranscribe) {
          results?.transcriptionSettlements?.revoke(pkg)
        }
        retiring += results?.beginRevocation(pkg, need).orEmpty()
        if (!supported) return AiAssistChoiceOutcome.Unsupported
        denials.beginDenial(pkg, need)
      }
      try {
        write()
        check(consents.needConsent(pkg, need) == consent)
        denials.committed(pkg, need, grant)
      } catch (_: Exception) {
        // Mai propagare il messaggio del deposito. Il no pendente resta anche se viene riletto Allowed.
        throw IllegalStateException("Scelta di consenso non salvata")
      }
    }
    return AiAssistChoiceOutcome.Applied
  }

  /** R40 · P-116 · Fotografia coerente sotto `lock` dello stato dei consensi per [AiAssistConsent.answer]. */
  internal fun consentSnapshot(packageName: String, asked: Set<String>): AiAssistConsent.Step.Decided = synchronized(lock) {
    val needs = if (asked.isEmpty()) emptyMap()
    else AiAssistConsentNeeds.Extended.filter { it in asked }.associateWith { needConsent(packageName, it) }
    AiAssistConsent.Step.Decided(
      needConsent(packageName, AiAssistError.NeedsApp),
      consents.pageConsent(packageName),
      consents.fileConsent(packageName),
      needs,
    )
  }

  /** R40 · P-116 · Timbri di un foglio scattati in un unico `synchronized(lock)` per evitare skew fra app, pagina, file e bisogni. */
  internal data class ConsentSheetStamps(
    val app: List<Long>,
    val page: List<Long>,
    val file: List<Long>,
    val needs: Map<String, List<Long>>,
  )

  internal fun consentSheetStamps(packageName: String, needs: Set<String>): ConsentSheetStamps = synchronized(lock) {
    ConsentSheetStamps(
      app = revokedSnapshotLocked(packageName, AiAssistError.NeedsApp),
      page = revokedSnapshotLocked(packageName, AiAssistError.NeedsPage),
      file = revokedSnapshotLocked(packageName, AiAssistError.NeedsFile),
      needs = if (needs.isEmpty()) emptyMap() else needs.associateWith { revokedSnapshotLocked(packageName, it) },
    )
  }

  internal fun admissionStamp(pkg: String, need: String) = synchronized(lock) { revokedSnapshotLocked(pkg, need) }

  /** Ultimo campione per la partenza. Nessuna lettura del deposito, callback ai pezzi o
   * acquisizione del monitor dei lavori sotto lock. null se il campione del consenso è superato. */
  internal fun dispatchTime(pkg: String, need: String, stamp: List<Long>, clock: () -> Long): Long? =
    synchronized(lock) { if (stamp == revokedSnapshotLocked(pkg, need)) clock() else null }

  /** R38 · P-31c · Il sì di [packageName] per [need], dal registro di PampAI. */
  fun needConsent(packageName: String, need: String): AiAssistConsentState =
    if (denials.denied(packageName, need)) AiAssistConsentState.Denied else consents.needConsent(packageName, need)

  /**
   * R38 · P-31c · Le righe di «App che usano PampAI» per [packageName]: un bisogno per ogni ambito dell'app nella tabella
   * (l'app per prima), col suo stato. Vuoto per un'app fuori tabella.
   */
  fun consentsOf(packageName: String): Map<String, AiAssistConsentState> {
    val entry = policy.entryFor(packageName) ?: return emptyMap()
    return AiAssistConsentNeeds.forApp(entry).filter { consents.supportsNeed(it) }
      .associateWithTo(LinkedHashMap()) { needConsent(packageName, it) }
  }

  /**
   * R38 · P-31a e P-31c · **Pubblica un risultato solo se il sì c'e' ancora**: prepara [file] (lo sposta, ne calcola peso e
   * impronta), scrive la riga dell'indice **fuori da ogni lucchetto** e poi, sotto il lucchetto delle revoche, ricontrolla
   * il sì di [packageName] per [need] ([consentRefusal]) e il conto delle revoche prima di renderlo visibile (solo in
   * memoria). Una revoca arrivata durante il lavoro (o mentre il file si prepara) lo ferma: il file se ne va,
   * nessun permesso, e l'errore esce come [AiAssistException] (`consent_required`, `not_authorized`). Una revoca arrivata
   * dopo lo toglie come gli altri risultati. E' la strada dei pezzi (P-32, P-35, P-36) per consegnare.
   *
   * @throws IllegalStateException senza [results].
   */
  fun publishResult(
    packageName: String,
    need: String,
    kind: String,
    mime: String,
    file: java.io.File,
    mode: String = AiAssistResult.defaultMode(kind),
    ttlMillis: Long? = null,
    grantMillis: Long? = null,
    opId: String? = null,
    reservation: AiAssistResultReservation? = null,
  ): AiAssistResult = publishIfCurrent(admissionStamp(packageName, need), packageName, need, kind, mime,
    file, mode, ttlMillis, grantMillis, opId, reservation)

  /** Per i lavori P-36 la generazione precede anche la composizione del testo e la creazione del file. */
  internal fun publishIfCurrent(
    before: List<Long>, packageName: String, need: String, kind: String, mime: String, file: java.io.File,
    mode: String = AiAssistResult.defaultMode(kind), ttlMillis: Long? = null, grantMillis: Long? = null,
    opId: String? = null, reservation: AiAssistResultReservation? = null,
  ): AiAssistResult {
    val registry = checkNotNull(results) { "AiAssistHost senza il registro dei risultati" }
    val prepared = registry.prepare(
      packageName, kind, mime, file, mode, ttlMillis ?: registry.limits.ttlOf(kind), grantMillis ?: registry.limits.grantOf(kind), opId, need, reservation,
    )
    // La riga dell'indice fuori da ogni lucchetto: una scrittura lenta di Room non ferma le domande ne' getType.
    val staged = registry.stage(prepared)
    // Poi, sotto il lucchetto delle revoche, il sì di adesso e i conti delle revoche: la voce si vede solo in memoria.
    // Qualunque cosa vada storta qui (anche un registro del consenso che lancia), la pubblicazione si chiude.
    val outcome: Any = try {
      synchronized(lock) {
        val refusal = consentRefusal(packageName, setOf(need))
          ?: AiAssistError(AiAssistError.ConsentRequired, needs = setOf(need)).takeIf { revokedSnapshotLocked(packageName, need) != before }
        refusal ?: registry.reveal(staged)
      }
    } catch (t: Throwable) {
      registry.abandon(staged)
      throw t
    }
    // Fuori dal lucchetto: le voci tolte da reveal (scadute, per fare posto) si sistemano qui (permessi, file, righe).
    if (outcome is AiAssistResultRegistry.Revealed) registry.finish(outcome)
    return when (outcome) {
      is AiAssistResultRegistry.Revealed.Ok -> outcome.result
      is AiAssistResultRegistry.Revealed.Rejected -> {
        registry.abandon(staged)
        throw AiAssistException(outcome.error)
      }
      is AiAssistError -> {
        registry.abandon(staged)
        throw AiAssistException(outcome)
      }
      else -> {
        registry.abandon(staged)
        error("esito sconosciuto")
      }
    }
  }

  /**
   * R38 · P-31c · Il controllo del sì per un lavoro di [packageName] che ha bisogno di [needs] (lo usano i pezzi prima di
   * leggere qualunque cosa): `not_authorized` per un'app fuori tabella, bloccata, o senza l'ambito di un bisogno (un'app
   * non allarga il consenso da sola); `consent_required` coi sì che mancano (l'app compresa la prima volta: un foglio solo);
   * null se ci sono tutti. Si decide **sempre** dal registro di PampAI.
   */
  fun consentRefusal(packageName: String, needs: Set<String>): AiAssistError? {
    val entry = policy.entryFor(packageName) ?: return AiAssistError(AiAssistError.NotAuthorized)
    if (blocked(packageName)) return AiAssistError(AiAssistError.NotAuthorized)
    if (needs.any { !AiAssistConsentNeeds.applies(entry, it) }) return AiAssistError(AiAssistError.NotAuthorized)
    val missing = LinkedHashSet<String>()
    if (consents.appConsent(packageName) != AiAssistConsentState.Allowed) missing += AiAssistError.NeedsApp
    needs.filter { it != AiAssistError.NeedsApp && needConsent(packageName, it) != AiAssistConsentState.Allowed }.forEach { missing += it }
    return if (missing.isEmpty()) null else AiAssistError(AiAssistError.ConsentRequired, needs = missing)
  }

  private fun revokedLocked(packageName: String, need: String = AiAssistError.NeedsApp) {
    val key = "$packageName|$need"
    revokedCount[key] = (revokedCount[key] ?: 0L) + 1
  }

  /** I conti che una pubblicazione per [need] guarda: quello dell'app e quelli dei bisogni che coprono [need]. */
  private fun revokedSnapshotLocked(packageName: String, need: String): List<Long> =
    (listOf(AiAssistError.NeedsApp) + AiAssistConsentNeeds.coveredBy(need)).map { revokedCount["$packageName|$it"] ?: 0L }

  /** Le domande in corso di [packageName]. R38 · P-31a: anche i lavori dei pezzi (una modifica, una trascrizione). */
  fun inFlight(packageName: String): Int =
    synchronized(lock) { sessions.values.count { it.caller.packageName == packageName && !it.finished } } +
      parts.sumOf { runCatching { it.inFlight(packageName) }.getOrDefault(0) }

  /** Le domande che l'ospite tiene ancora: in corso, o finite da meno di `keepMillis` (per `assist_poll`). Per le prove. */
  internal fun retained(): Int = synchronized(lock) { sessions.size }

  /** Ferma tutte le domande in corso (PampAI chiude, l'utente spegne l'assistenza).
   * Se l'elenco corrente conferma che la trascrizione è attiva e non c'è un saldo finale
   * dubbio, il ponte chiude subito tutti i parziali anche se la lettura della riga fallisce.
   * Un rollback già verificato vale solo per lo stesso tentativo e fino alla scrittura successiva.
   * Il primo elenco che conferma il rilascio chiude gli ID della generazione interessata
   * e libera il posto anche se il deposito ha salvato il saldo durante una ripresa.
   * Le trascrizioni già concluse nel deposito restano disponibili anche se manca la conferma
   * dell'ultimo saldo. Se la pulizia è incompleta segnala il guasto dopo aver visitato tutte le parti.
   * @throws IllegalStateException se una parte non conferma il ritiro.
   */
  fun cancelAll() {
    val all = synchronized(lock) { sessions.values.filter { !it.finished } }
    var incomplete = false
    fun attempt(block: () -> Unit) {
      try { block() } catch (_: Exception) { incomplete = true }
    }
    all.forEach { session -> attempt { stop(session, AiAssistError(AiAssistError.Cancelled)) } }
    parts.forEach { part -> attempt { part.cancelAll() } }
    attempt { results?.cancelReservations() }
    if (incomplete) throw IllegalStateException("Annullamento dell'assistenza incompleto")
  }

  // ── per il provider ───────────────────────────────────────────────────────────────────────────────────────

  internal fun negotiate(request: JsonObject?): JsonObject = negotiate(request, supportsImport = false)

  internal fun negotiate(request: JsonObject?, supportsImport: Boolean): JsonObject =
    negotiate(request, supportsImport, null)

  internal fun negotiate(request: JsonObject?, supportsImport: Boolean, verifiedPackage: String?): JsonObject {
    val denied = parts.map { it.feature }.filter { f ->
      verifiedPackage != null && f in setOf(AiAssistFeatures.Transcribe, AiAssistFeatures.Correct) &&
        (!policy.allows(verifiedPackage, f.needs) || blocked(verifiedPackage))
    }
    val response = AiAssistProtocol.negotiate(
      request, files = files != null, history = texts != null, dictation = dictationParts != null,
      untrusted = untrustedReady, imports = supportsImport,
      // R38 · P-31a: le capacita' dei pezzi, solo col 5 (e solo se il cliente le chiede).
      features = parts.map { it.feature } - denied.toSet(),
    )
    if (denied.isEmpty() || response.number("protocol") != 5L) return response
    val requested = request?.get("capabilities") as? JsonArray ?: return response
    val refused = denied.map { JsonPrimitive(it.capability) }.filter { it in requested }
    return if (refused.isEmpty()) response else JsonObject(response + ("denied" to JsonArray(refused)))
  }

  /**
   * R38 · P-31a · `result_release` (`{"ids": […]}`): toglie il permesso e cancella i risultati dell'app che chiama, dopo
   * il cancello del provider. Un'app fuori tabella o bloccata: `not_authorized`. I gettoni d'altri o che non ci sono si
   * ignorano; si puo' ripetere. **Senza un pezzo che porta risultati** (R-13) l'ospite risponde come uno di prima:
   * «metodo sconosciuto».
   */
  internal fun releaseResults(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    val registry = results?.takeIf { parts.any { it.feature.results } }
      ?: return BridgeProtocol.errorResponse("metodo sconosciuto: ${AiAssistProtocol.METHOD_RESULT_RELEASE}")
    if (policy.entryFor(caller.packageName) == null || blocked(caller.packageName)) {
      return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    }
    return AiAssistResultProtocol.releaseResponse(registry.release(caller.packageName, AiAssistResultProtocol.idsOf(request)))
  }

  /** Un solo metodo del 5. Ogni bisogno espone solo il proprio registro dopo il suo consenso. */
  private fun budgetStatus(pkg: String, request: JsonObject?): JsonObject {
    fun deny(code: String) = AiAssistProtocol.errorResponse(AiAssistError(code))
    if (!supportsHistory || request?.number("protocol") != 5L) return deny(AiAssistError.NeedsUpdate)
    val kind = if ("kind" in request) request.string("kind") ?: return deny(AiAssistError.NotAuthorized) else "transcribe"
    val part = parts.singleOrNull { it.feature.needs == kind } ?: return deny(AiAssistError.NotAuthorized)
    consentRefusal(pkg, setOf(kind))?.let { return AiAssistProtocol.errorResponse(it) }
    val key = request.string("key")
    if ("key" in request && (key.isNullOrBlank() || key.length > 256)) return deny(AiAssistError.BudgetInvalid)
    if (!ensureAttached(part)) return deny(AiAssistError.NotReady)
    val b = when (part) {
      is AiAssistCorrectHost -> part.budget?.status(pkg, key)
      is AiAssistTranscriptionHost -> part.budget(pkg, key)
      else -> null
    } ?: return deny(AiAssistError.NotReady)
    return buildJsonObject { put("spentMicros", b.spentMicros); put("capMicros", b.capMicros); put("currency", b.currency) }
  }

  internal val supportsHistory get() = texts != null
  internal fun readyForAssist() = ready().ready
  internal fun isBlocked(packageName: String): Boolean = blocked(packageName)

  /**
   * R38 · P-39 § 4 · Pulizia nello stile chiesto (Chat, Email, Note, Personalizzato) sul testo intero alla chiusura
   * della dettatura a pezzi, con `AiAssistDictation.prompt` e `history = none` (niente storia in PampAI).
   */
  internal suspend fun cleanDictationStyle(
    caller: AiAssistCaller,
    requestId: String,
    text: String,
    style: String,
    instruction: String?,
    language: String?,
    vocabulary: List<String>,
    context: String?,
    uiLanguage: String,
  ): String? {
    if (!readyForAssist()) return null
    val prompt = AiAssistDictation.prompt(text, style, instruction, language, vocabulary, context)
    if (prompt.length > limits.maxInputChars) return null
    val task = AiAssistTask(AiAssistTask.KindDictate, text, style, instruction = instruction, textLanguage = language)
    val call = AiAssistCall(
      requestId = requestId,
      caller = caller,
      task = task,
      page = null,
      tools = AiAssistRequest.ToolsNone,
      language = uiLanguage,
      timeoutMillis = limits.dictateCleanMillis,
      chat = null,
      history = AiAssistRequest.HistoryNone,
      prompt = prompt,
    )
    val out = StringBuilder()
    val sink = object : AiAssistSink {
      @Deprecated("Dalla R4 le righe di stato sono fisse")
      override fun status(line: String, app: String?) {}
      override fun text(delta: String) {
        val room = limits.maxOutputChars - out.length
        if (room > 0) out.append(if (delta.length <= room) delta else delta.substring(0, room))
      }
      override fun receipt(receipt: AiAssistReceipt) {}
    }
    val ok = try {
      withTimeoutOrNull(limits.dictateCleanMillis) { executor.execute(call, sink); true } == true
    } catch (_: TimeoutCancellationException) {
      false
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      false
    }
    if (!ok) return null
    return AiAssistRedaction.scrub(out.toString().trim()).takeIf { it.isNotBlank() }
  }

  /** R38 · P-31a · Il metodo [method] di un pezzo, se c'e'. */
  internal fun partMethod(method: String): AiAssistPartMethod? = partMethods[method]

  /** Migrazione locale dopo il cancello del provider. L'archivio riceve il pacchetto del sistema. */
  internal fun importChats(packageName: String, raw: String?, importer: AiAssistChatImporter?): JsonObject {
    if (!policy.allows(packageName, AiAssistPolicy.ScopeImport) || blocked(packageName)) {
      return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    }
    if (importer == null) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.ImportUnsupported))
    if (raw != null && !AiAssistImportProtocol.fits(raw)) {
      return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.TooLarge))
    }
    val chunk = AiAssistProtocol.parse(raw)?.let(AiAssistImportProtocol::chunkOf)
      ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed, reason = "invalid_chunk"))
    // R36 · P-30b: la tabella e il «no» si rileggono anche quando il filo e' intero, sotto il lucchetto dell'app.
    return importInbox.receive(packageName, chunk, importer) {
      policy.allows(packageName, AiAssistPolicy.ScopeImport) && !blocked(packageName)
    }
  }

  /**
   * F8.123b (P-02, M-15): l'esecutore applica il contratto delle domande non fidate
   * (`AiAssistExecutor.untrustedContract`). Senza, `assist_untrusted` non si annuncia e una domanda marcata (o in una chat
   * marcata) si rifiuta all'ingresso: l'esecutore non la riceve.
   */
  private val untrustedReady: Boolean get() = executor.untrustedContract >= AiAssistProtocol.UNTRUSTED_CONTRACT

  private fun untrustedRefusal(): AiAssistError = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsUntrusted))

  /**
   * F8.123b · L'esecutore, con il segno [FluidUntrusted] nel contesto se la domanda e' non fidata: l'orchestratore, gli
   * strumenti remoti, i connettori, la memoria e la rete dell'engine lo leggono e si fermano prima di agire. Un rifiuto
   * ferma la domanda ([untrustedStop]).
   */
  private suspend fun runExecutor(s: Session, call: AiAssistCall, sink: SessionSink) {
    if (!call.untrusted) { executor.execute(call, sink); return }
    // F8.123c: il segno sa se la domanda ha gli strumenti accesi (nel 3 con `caller_only`); con `none`, nel 4 e nel 5 no,
    // e allora non gira nessuno strumento, nemmeno una lettura dell'app che chiede chiamata direttamente.
    val tools = call.tools != AiAssistRequest.ToolsNone
    val gate = FluidUntrusted(call.caller.packageName, call.caller.toolsAuthority, call.prompt?.fence ?: AiAssistWriting.newFence(), tools) { use, what ->
      untrustedStop(s, "${use.name.lowercase()} $what")
    }
    call.gate = gate
    withContext(gate) { executor.execute(call, sink) }
  }

  internal fun scope(caller: AiAssistCaller, request: JsonObject? = null): JsonObject {
    val entry = policy.entryFor(caller.packageName)
    // Un'app rifiutata o bloccata riceve solo questo: niente compiti, niente stato di PampAI.
    if (entry == null || blocked(caller.packageName)) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    val state = ready()
    val protocol = request?.get("protocol").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() } ?: AiAssistProtocol.PROTOCOL
    val v4 = protocol >= AiAssistProtocol.PROTOCOL_FILES && files != null
    // F8.63: il 5 (history), se PampAI lo parla e l'app lo chiede; coi suoi compiti (translate).
    val v5 = protocol >= AiAssistProtocol.PROTOCOL_HISTORY && texts != null
    val kinds = if (v5) AiAssistTask.KindsV5 else AiAssistTask.Kinds
    val tasks = kinds.filterTo(HashSet()) { kind -> AiAssistPolicy.scopeFor(kind)?.let { it in entry.scopes } == true }
    // F9.13: il blocco dei file, solo con la 4 e l'ambito `file`, per il modello della prossima domanda di quest'app.
    val fileCaps = if (v4 && AiAssistPolicy.ScopeFile in entry.scopes) fileCapabilities(caller, null) else null
    // F8.64: la dettatura, col 5 e l'ambito `dictate`, per il servizio scelto adesso in PampAI.
    val dictationCaps = if (v5 && AiAssistPolicy.ScopeDictate in entry.scopes) dictationParts?.let { dictationCapabilities(it, caller) } else null
    if (dictationCaps != null) tasks += AiAssistTask.KindDictate
    val response = AiAssistProtocol.scopeResponse(
      tasks = tasks,
      tools = AiAssistPolicy.ScopeTools in entry.scopes,
      page = AiAssistPolicy.ScopePage in entry.scopes,
      consent = consents.pageConsent(caller.packageName),
      ready = state.ready,
      reason = state.reason?.let { AiAssistRedaction.reason(it) },
      app = consents.appConsent(caller.packageName),
      protocol = when {
        v5 -> AiAssistProtocol.PROTOCOL_HISTORY
        v4 -> AiAssistProtocol.PROTOCOL_FILES
        else -> AiAssistProtocol.PROTOCOL
      },
      files = fileCaps,
      history = v5,
      chats = v5 && AiAssistPolicy.ScopeChat in entry.scopes,
      dictation = dictationCaps,
    )
    // R38 · P-31a: i blocchi dei pezzi (`imageEdit`, `transcribe`, …), solo col 5. Un cliente di prima li ignora.
    if (!v5 || parts.isEmpty()) return response
    val blocks = parts.mapNotNull { part ->
      val block = when {
        ensureAttached(part) -> runCatching { part.scopeBlock(caller, entry) }.getOrNull()
        part is AiAssistTranscriptionHost && AiAssistPolicy.ScopeTranscribe in entry.scopes ->
          AiAssistTranscribeWire.capabilities(AiAssistTranscribeCapabilities(
            emptyList(), "XXX", ready = false, reason = AiAssistError.NotReady))
        else -> null
      }
      block?.let { part.feature.block to it }
    }
    return if (blocks.isEmpty()) response else JsonObject(response + blocks)
  }

  /** Le capacita' annunciate: quelle del modello (o le prudenti), col sì, `open` e i giorni dell'ospite. */
  private fun fileCapabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities? {
    val f = files ?: return null
    val caps = runCatching { f.models.capabilities(caller, chatId) }.getOrNull()
    return (caps ?: AiAssistFileCapabilities.textOnly()).copy(
      version = AiAssistFileCapabilities.Version,
      consent = consents.fileConsent(caller.packageName),
      open = f.openActivity,
      keepDays = limits.fileKeepDays,
    )
  }

  /** Una domanda: o `{requestId}` (e il lavoro parte), o `{error}`. */
  internal fun ask(caller: AiAssistCaller, request: JsonObject?, listener: AiAssistListener?): AskOutcome {
    prune()
    val parsed = AiAssistProtocol.askOf(request)
    // F8.123b: una domanda marcata non fidata a un esecutore che non applica il contratto non entra (in nessun protocollo).
    if (parsed?.untrusted == true && !untrustedReady) {
      note("assist_ask rifiutata: esecutore senza il contratto delle domande non fidate")
      return AskOutcome(AiAssistProtocol.errorResponse(untrustedRefusal()), null)
    }
    // F8.63: una domanda con `history` segue la strada del 5.
    parsed?.takeIf { it.v5 }?.let { return askV5(caller, it, listener) }
    // F9.13: una domanda con una chat o un file segue la strada della 4.
    parsed?.takeIf { it.v4 }?.let { return askChat(caller, it, listener) }
    refusal(caller, request)?.let { return AskOutcome(AiAssistProtocol.errorResponse(it), null) }
    val ask = AiAssistProtocol.askOf(request)!!
    val entry = policy.entryFor(caller.packageName)!!
    val writing = ask.task.kind != AiAssistTask.KindAnswer
    // F8.123 (M-15): una domanda non fidata scende almeno a `caller_only`, cosi' anche un esecutore che non legge
    // `AiAssistCall.untrusted` resta nell'app che chiede; le regole vere sono in `AiAssistCall.rules`.
    val untrusted = ask.untrusted
    val tools = when {
      writing || AiAssistPolicy.ScopeTools !in entry.scopes -> AiAssistRequest.ToolsNone
      untrusted && ask.tools != AiAssistRequest.ToolsNone -> AiAssistRequest.ToolsCallerOnly
      else -> ask.tools
    }
    val timeout = ask.timeoutMillis.coerceIn(limits.minTimeoutMillis, limits.maxTimeoutMillis)
    val id = UUID.randomUUID().toString()
    val session = synchronized(lock) {
      // I si' dell'utente si rileggono sotto il lucchetto, quello delle revoche (R3-S1): un no arrivato mentre la domanda
      // passava da `ready` la ferma qui, prima che l'esecutore veda la pagina.
      consentRefusal(caller.packageName, ask.pageSent)?.let { return AskOutcome(AiAssistProtocol.errorResponse(it), null) }
      // Il conto si rifa' sotto il lucchetto: due domande insieme non passano entrambe dall'ultimo posto.
      admission(caller.packageName)?.let { return AskOutcome(AiAssistProtocol.errorResponse(it), null) }
      starts.getOrPut(caller.packageName) { ArrayDeque() }.addLast(clock())
      Session(id, caller, ask.page != null, listener).also {
        it.task = ask.task
        it.pageTitle = ask.page?.title
        it.pageAddress = ask.page?.address
        it.language = ask.language
        it.origin = ask.origin
        it.tools = tools
        it.untrusted = untrusted
        sessions[id] = it
      }
    }
    // F8.123 (P-02 a): anche nel 3 il turno e' montato dall'ospite, col testo e la pagina chiusi come dati.
    val prompt = AiAssistWriting.promptV3(ask.task, ask.page, untrusted)
    val call = AiAssistCall(id, caller, ask.task, ask.page, tools, ask.language, timeout, prompt = prompt, origin = ask.origin, untrusted = untrusted)
    synchronized(lock) { startWatchdogLocked(session, timeout) }
    // Il lavoro parte solo dopo aver avuto il suo Job: una revoca arrivata prima lo trova e lo ferma (R3-S1).
    session.job = scope.launch(start = CoroutineStart.LAZY) {
      val sink = SessionSink(session)
      val error: AiAssistError? = try {
        runExecutor(session, call, sink)
        null
      } catch (e: CancellationException) {
        if (session.overflow) null else AiAssistError(AiAssistError.Cancelled)
      } catch (e: AiAssistException) {
        val code = e.error.code.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed
        AiAssistError(code, e.error.retryAfterMillis, e.error.reason?.let { AiAssistRedaction.reason(it) })
      } catch (e: Throwable) {
        AiAssistError(AiAssistError.Failed)
      }
      finish(session, error)
    }
    // Chiusa prima che il lavoro avesse il suo Job (il tempo minimo scaduto subito, una revoca): non parte nemmeno.
    if (synchronized(lock) { session.finished }) session.job?.cancel() else session.job?.start()
    return AskOutcome(AiAssistProtocol.askResponse(id), session)
  }

  /** Gli eventi dopo `after`, per chi non ha il canale o ha perso un invio. */
  internal fun poll(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    prune()
    val id = AiAssistProtocol.requestIdOf(request) ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val after = AiAssistProtocol.afterOf(request)
    return synchronized(lock) {
      val s = sessions[id]?.takeIf { it.caller.packageName == caller.packageName }
        ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Interrupted))
      AiAssistProtocol.pollResponse(s.events.filter { it.seq > after }, s.finished)
    }
  }

  /** L'app annulla una sua domanda (solo sua: quella di un'altra app non si tocca). */
  internal fun cancel(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    val id = AiAssistProtocol.requestIdOf(request)
    val s = synchronized(lock) { id?.let { sessions[it] }?.takeIf { it.caller.packageName == caller.packageName } }
    return AiAssistProtocol.cancelResponse(s?.let { stop(it, AiAssistError(AiAssistError.Cancelled)) } ?: false)
  }

  /**
   * Il canale di ritorno e' morto: l'app non c'e' piu', il lavoro si ferma. F9.13: **non** una domanda di una chat, che
   * finisce la risposta e la salva (§ 2.6); la fermano solo Ferma, la revoca, il blocco o il tempo.
   */
  internal fun callerGone(requestId: String) {
    val s = synchronized(lock) { sessions[requestId] } ?: return
    callerGone(requestId, s.caller.packageName)
  }

  /**
   * R38 · P-31a · L'app [packageName] e' morta (il canale di ritorno della richiesta [requestId]). Se la richiesta e'
   * dell'ospite (una domanda, una dettatura) vale quello che c'era; altrimenti e' di un pezzo, che riceve la notizia
   * ([AiAssistHostPart.callerGone]). In tutti e due i casi le immagini trovate dell'app se ne vanno (si rifanno), mentre
   * le modifiche e le trascrizioni restano ([AiAssistResultRegistry.callerGone]).
   */
  internal fun callerGone(requestId: String, packageName: String) {
    results?.callerGone(packageName)
    val s = synchronized(lock) { sessions[requestId] }
    if (s == null) {
      parts.forEach { runCatching { it.callerGone(packageName, requestId) } }
      return
    }
    // R38 · P-35 (prova 6): alla morte della tastiera le immagini tenute (web/galleria) spariscono subito.
    parts.filterIsInstance<AiAssistImagesHost>().forEach { runCatching { it.callerGone(packageName, requestId) } }
    synchronized(lock) { s.listener = null }
    if (s.chatId != null) { note("chiamante sparito: la chat continua"); return }
    // F8.64: una dettatura presa continua (si riprende con dictate_status); la fermano solo l'annullamento, la revoca, il tempo.
    if (s.dictation != null) { note("chiamante sparito: la dettatura continua"); return }
    stop(s, AiAssistError(AiAssistError.Cancelled))
  }

  /**
   * F9.13 · `assist_chat`: una chat vista dall'app proprietaria. Un'app fuori tabella, bloccata o senza l'ambito `file`
   * riceve solo `not_authorized`; una chat d'altri, tolta o mai pronta e' come se non ci fosse. F8.63: anche le chat di
   * testo, per un'app con l'ambito `chat`.
   */
  internal fun chat(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    val entry = policy.entryFor(caller.packageName)
    if (entry == null || blocked(caller.packageName) || (AiAssistPolicy.ScopeFile !in entry.scopes && AiAssistPolicy.ScopeChat !in entry.scopes)) {
      return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    }
    val id = request?.get("chatId").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content }
    val record = ownedChat(caller.packageName, id)
      ?.takeIf { if (it.text) AiAssistPolicy.ScopeChat in entry.scopes else AiAssistPolicy.ScopeFile in entry.scopes }
      ?: return AiAssistProtocol.chatResponse(AiAssistChatInfo(false))
    val fresh = files?.let { expireIfDue(it, record) } ?: record
    val current = fresh.file?.takeUnless { it.isDue() }
    return AiAssistProtocol.chatResponse(
      AiAssistChatInfo(
        exists = true,
        text = fresh.text,
        filePresent = current != null,
        fileUntilMillis = current?.untilMillis,
        questions = fresh.questions,
        lastAtMillis = fresh.lastAtMillis,
        last = fresh.last,
      ),
    )
  }

  /**
   * F9.13: la chat [chatId] se e' **pronta** e di [packageName], altrimenti null (anche per un'app bloccata: chi
   * chiama controlla il blocco prima). La usano `assist_ask`, `assist_chat` e l'Activity di passaggio.
   */
  fun ownedChat(packageName: String, chatId: String?): AiAssistChatRecord? {
    if (!AiAssistChatIds.valid(chatId)) return null
    // F8.63: nei registri dei file e delle chat di testo (possono essere lo stesso).
    val record = chatStores().firstNotNullOfOrNull { store -> runCatching { store.get(chatId!!) }.getOrNull() } ?: return null
    return record.takeIf { it.ready && it.owner == packageName }
  }

  /** F8.63: i registri delle chat, quello dei file e quello delle chat di testo, una volta sola se sono lo stesso. */
  private fun chatStores(): List<AiAssistChatStore> {
    val a = files?.chats
    val b = texts?.chats
    return when {
      a == null -> listOfNotNull(b)
      b == null || b === a -> listOf(a)
      else -> listOf(a, b)
    }
  }

  /**
   * F9.13: toglie le copie scadute (30 giorni dopo l'ultima domanda), e all'avvio ([startup]) le chat in attesa e i
   * temporanei rimasti. PampAI la chiama anche da un lavoro periodico: al piu' un giorno di ritardo.
   */
  fun sweepFiles(startup: Boolean = false) {
    val f = files
    if (startup && f != null) runCatching { f.storage.cleanTemps() }
    val running = synchronized(lock) { sessions.values.filter { !it.finished }.mapNotNullTo(HashSet()) { it.chatId } }
    // F8.63: anche le chat di testo in attesa (mai arrivate al modello); una chat di testo non ha copie da togliere.
    for (store in chatStores()) {
      for (record in store.all()) {
        if (!record.ready) {
          if (startup || record.chatId !in running) {
            store.remove(record.chatId)
            note("chat in attesa tolta")
          }
          continue
        }
        if (f != null) expireIfDue(f, record)
      }
    }
  }

  private fun AiAssistChatFile.isDue(): Boolean = untilMillis <= wallClock()

  private fun expireIfDue(f: AiAssistFileHost, record: AiAssistChatRecord): AiAssistChatRecord {
    if (record.file?.isDue() != true) return record
    return chatQueue.tryWithChat(record.chatId) { expireStoredFile(f, record.chatId) } ?: record
  }

  /** Sotto la fila di questa chat. Rileggere la voce evita di cancellare una copia nel frattempo rinnovata. */
  private fun expireStoredFile(f: AiAssistFileHost, chatId: String): AiAssistChatRecord? = synchronized(f.chats) {
    val record = f.chats.get(chatId) ?: return@synchronized null
    val file = record.file ?: return@synchronized record
    val now = wallClock()
    if (now < file.untilMillis) return@synchronized record
    if (runCatching { f.storage.delete(file.path) }.isFailure) {
      note("copia scaduta: cancellazione da riprovare")
      return@synchronized record
    }
    val expired = record.copy(file = null, fileRemovedAtMillis = now)
    f.chats.put(expired)
    note("copia scaduta tolta")
    expired
  }

  /** Il registro dell'ospite: solo codici e conteggi (SEC-35). */
  private fun note(line: String) {
    log?.let { runCatching { it(line) } }
  }

  internal class AskOutcome(val response: JsonObject, internal val session: Session?) {
    /** L'id della domanda accettata. */
    val requestId: String? get() = session?.id
  }

  // ── F9.13 · la strada della 4 ───────────────────────────────────────────────────────────────────────────────

  /** Un file da ricevere, come l'hanno lasciato passare i controlli, coi tetti della sua forma. */
  private class IncomingFile(
    val name: String,
    val type: String,
    val form: String,
    val mime: String,
    val uri: String,
    val declared: Long?,
    val pages: AiAssistPageRange?,
    var maxBytes: Long = 0L,
    var pageLimit: Int? = null,
  )

  private sealed interface ChatCheck {
    /** F8.123b: [untrusted] la chat che si riprende ha gia' avuto una domanda non fidata. */
    class Ok(val chatId: String?, val file: IncomingFile?, val untrusted: Boolean = false) : ChatCheck
    class Refused(val error: AiAssistError) : ChatCheck
  }

  private fun askChat(caller: AiAssistCaller, ask: AiAssistProtocol.AskIn, listener: AiAssistListener?): AskOutcome {
    fun refuse(e: AiAssistError): AskOutcome {
      note("assist_ask 4 rifiutata: ${e.code}")
      return AskOutcome(AiAssistProtocol.errorResponse(e), null)
    }
    // Il nuovo tentativo con lo stesso sendId (la risposta di prima si e' persa): la stessa domanda e la stessa chat,
    // niente seconda chat e niente seconda domanda al fornitore. Gli eventi ripartono dal primo: l'app scarta i doppioni.
    val sendKey = ask.sendId?.takeIf { AiAssistChatIds.valid(it) }?.let { "${caller.packageName}|$it" }
    if (sendKey != null) resend(sendKey, listener)?.let { return it }
    val f = files ?: return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsFile)))
    val plan = when (val checked = chatRefusal(caller, ask, f)) {
      is ChatCheck.Refused -> return refuse(checked.error)
      is ChatCheck.Ok -> checked
    }
    val id = UUID.randomUUID().toString()
    val chatId = plan.chatId ?: AiAssistChatIds.next()
    val session = synchronized(lock) {
      // I si' si rileggono sotto il lucchetto delle revoche, e il conto anche (come per la 3).
      chatConsentRefusal(caller.packageName)?.let { return refuse(it) }
      admission(caller.packageName)?.let { return refuse(it) }
      if (sendKey != null && sent[sendKey] != null) return@synchronized null
      starts.getOrPut(caller.packageName) { ArrayDeque() }.addLast(clock())
      Session(id, caller, false, listener).also {
        it.task = ask.task
        it.language = ask.language
        it.origin = ask.origin
        it.chatId = chatId
        it.newChat = plan.chatId == null
        // F8.123b: il segno della chat vale anche per questa domanda, se l'app non lo dice.
        it.untrusted = ask.untrusted || plan.untrusted
        sessions[id] = it
        if (sendKey != null) sent[sendKey] = Sent(id, chatId, clock())
      }
    } ?: return resend(sendKey!!, listener) ?: refuse(AiAssistError(AiAssistError.Failed))
    if (session.newChat) {
      // La chat nasce **in attesa**: non si vede e non si riprende finche' il file non e' salvato (§ 8.1).
      val file = plan.file!!
      f.chats.put(AiAssistChatRecord(chatId, caller.packageName, ready = false, createdAtMillis = wallClock(), fileName = AiAssistFileNames.clean(file.name), fileType = file.type, untrusted = session.untrusted))
    }
    val timeout = ask.timeoutMillis.coerceIn(limits.minTimeoutMillis, limits.maxTimeoutMillis)
    session.job = scope.launch(start = CoroutineStart.LAZY) {
      val sink = SessionSink(session)
      val error: AiAssistError? = try {
        runChat(session, plan, f, sink, timeout)
      } catch (e: CancellationException) {
        if (session.overflow) null else AiAssistError(AiAssistError.Cancelled)
      } catch (e: AiAssistException) {
        val code = e.error.code.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed
        AiAssistError(code, e.error.retryAfterMillis, e.error.reason?.let { AiAssistRedaction.reason(it) })
      } catch (e: Throwable) {
        AiAssistError(AiAssistError.Failed)
      } finally {
        // Niente di un file arrivato a meta': il temporaneo non salvato si toglie sempre.
        session.temp?.let { runCatching { it.delete() } }
        session.temp = null
      }
      finish(session, error)
    }
    if (synchronized(lock) { session.finished }) session.job?.cancel() else session.job?.start()
    note("assist_ask 4 accettata")
    return AskOutcome(AiAssistProtocol.askResponse(id, chatId), session)
  }

  /** La domanda gia' partita con [sendKey], se c'e': il canale nuovo prende il posto del vecchio. */
  private fun resend(sendKey: String, listener: AiAssistListener?): AskOutcome? {
    val found = synchronized(lock) {
      pruneSent()
      val prev = sent[sendKey] ?: return@synchronized null
      val s = sessions[prev.requestId]
      if (s != null && listener != null && !s.finished) { s.listener = listener; s.delivered = 0L }
      prev to s
    } ?: return null
    note("assist_ask 4: lo stesso invio, la stessa domanda")
    found.second?.let { if (!it.finished) flush(it, urgent = true) }
    return AskOutcome(AiAssistProtocol.askResponse(found.first.requestId, found.first.chatId), found.second)
  }

  /** Sotto [lock]: dimentica i `sendId` vecchi. */
  private fun pruneSent() {
    val now = clock()
    val it = sent.values.iterator()
    while (it.hasNext()) if (now - it.next().atMillis > limits.sendIdMillis) it.remove()
  }

  /**
   * L'ordine dei controlli del § 12, **prima** di aprire qualunque indirizzo e di chiamare l'esecutore: una domanda
   * rifiutata non fa leggere niente e non costa niente. (1, l'identita' dal sistema, l'ha gia' fatto il provider.)
   */
  private fun chatRefusal(caller: AiAssistCaller, ask: AiAssistProtocol.AskIn, f: AiAssistFileHost): ChatCheck {
    fun no(code: String, needs: Set<String> = emptySet()) = ChatCheck.Refused(AiAssistError(code, needs = needs))
    val pkg = caller.packageName
    // 2. la tabella e il blocco
    val entry = policy.entryFor(pkg) ?: return no(AiAssistError.NotAuthorized)
    if (blocked(pkg)) return no(AiAssistError.NotAuthorized)
    // F8.63: un'app che vuole sempre `history` non passa dalla 4.
    if (entry.requiresHistory) return no(AiAssistError.Failed)
    // 3. l'ambito `file`
    if (AiAssistPolicy.ScopeFile !in entry.scopes) return no(AiAssistError.NotAuthorized)
    // 4. compito, file e pagina (nella versione 1: solo `answer`, un file, una forma, niente pagina insieme al file)
    if (ask.protocol < AiAssistProtocol.PROTOCOL_FILES) return no(AiAssistError.Failed)
    // R38 · P-35 (V3-4): "tools": "keyboard" (o qualunque valore fuori da ClientTools) scritto dal client -> needs_update.
    if (ask.tools !in AiAssistRequest.ClientTools) return no(AiAssistError.NeedsUpdate)
    if (!AiAssistChatIds.valid(ask.sendId)) return no(AiAssistError.Failed)
    if (ask.task.kind != AiAssistTask.KindAnswer) return no(AiAssistError.Failed)
    if (ask.task.text.isBlank()) return no(AiAssistError.Failed)
    if (ask.task.text.length > limits.maxInputChars) return no(AiAssistError.TooLarge)
    if (ask.pageSent) return no(AiAssistError.Failed)
    if (ask.chatNew == (ask.chatId != null)) return no(AiAssistError.Failed)
    if (ask.files.size > 1) return no(AiAssistError.Failed)
    if (ask.filesSent && ask.files.isEmpty()) return no(AiAssistError.Failed)
    if (ask.chatNew && ask.files.isEmpty()) return no(AiAssistError.Failed)
    val incoming = ask.files.firstOrNull()?.let { fileIn ->
      val form = fileIn.forms.singleOrNull() ?: return no(AiAssistError.Failed)
      val name = fileIn.name?.takeIf { it.isNotBlank() } ?: return no(AiAssistError.Failed)
      val type = fileIn.type?.takeIf { it.isNotBlank() } ?: return no(AiAssistError.Failed)
      val kind = form.form?.takeIf { it in AiAssistFileForm.All } ?: return no(AiAssistError.Failed)
      val uri = form.uri ?: return no(AiAssistError.Failed)
      val rawMime = form.mime ?: return no(AiAssistError.Failed)
      val mime = AiAssistFileTypes.baseMime(rawMime)
      if (kind == AiAssistFileForm.Text) {
        if (mime != "text/plain") return no(AiAssistError.Failed)
        val charset = Regex("(?i)charset\\s*=\\s*\"?([A-Za-z0-9_-]+)").find(rawMime)?.groupValues?.get(1)
        if (charset != null && !charset.equals("utf-8", ignoreCase = true)) return no(AiAssistError.Failed)
      } else if (mime != AiAssistFileTypes.baseMime(type)) {
        return no(AiAssistError.Failed)
      }
      if (fileIn.pagesSent) {
        val p = fileIn.pages ?: return no(AiAssistError.Failed)
        if (!p.valid || !AiAssistFileTypes.isPdf(type)) return no(AiAssistError.Failed)
      }
      if (form.size != null && form.size < 0) return no(AiAssistError.Failed)
      IncomingFile(name, type, kind, if (kind == AiAssistFileForm.Text) AiAssistFileForm.TextMime else mime, uri, form.size, fileIn.pages)
    }
    // 5. la proprieta' della chat: d'altri, tolta o mai pronta e' come se non ci fosse (F8.63: e una chat di testo, per la 4)
    val record = ask.chatId?.let { id -> (ownedChat(pkg, id)?.takeIf { !it.text } ?: return no(AiAssistError.ChatNotFound)).let { expireIfDue(f, it) } }
    // Se la rimozione è in attesa, non si usa la copia e non si perde il suo percorso con un rimando.
    if (record?.file?.isDue() == true) return no(AiAssistError.FileExpired)
    // F8.123b: una chat marcata resta marcata; con un esecutore senza il contratto non si riprende.
    if (record?.untrusted == true && !untrustedReady) return ChatCheck.Refused(untrustedRefusal())
    // 6. l'autorita' e il proprietario del provider: solo `<chi chiama>.ai.attach`, e del pacchetto di chi chiama
    if (incoming != null) {
      val authority = pkg + AiAssistProtocol.ATTACH_AUTHORITY_SUFFIX
      if (!incoming.uri.startsWith("content://$authority/")) return no(AiAssistError.NotAuthorized)
      val owner = runCatching { f.reader.providerOwner(authority) }.getOrNull()
      if (owner != pkg) return no(AiAssistError.NotAuthorized)
    }
    // 7. tipo, forma, peso e pagine contro le capacita' del modello di questa domanda
    val caps = fileCapabilities(caller, ask.chatId) ?: AiAssistFileCapabilities.textOnly()
    if (incoming != null) {
      fileAgainst(incoming, caps)?.let { return ChatCheck.Refused(it) }
      // Un rimando (chat.id + files) solo nei tre casi del § 8.4, e solo per lo stesso file.
      if (record != null && !resendAllowed(record, incoming, caps)) return no(AiAssistError.Failed)
    }
    // 8. la forma della chat per il modello della domanda (una domanda dopo, senza file)
    if (record != null && incoming == null) {
      val file = record.file ?: return no(AiAssistError.FileExpired)
      AiAssistFileChecks.formFor(file, caps)?.let { return ChatCheck.Refused(it) }
    }
    // 9. i sì
    chatConsentRefusal(pkg)?.let { return ChatCheck.Refused(it) }
    // 10. PampAI pronta, non occupata, non al limite
    val state = ready()
    if (!state.ready) return ChatCheck.Refused(AiAssistError(AiAssistError.NotReady, reason = state.reason?.let { AiAssistRedaction.reason(it) }))
    synchronized(lock) { admission(pkg) }?.let { return ChatCheck.Refused(it) }
    return ChatCheck.Ok(record?.chatId, incoming, untrusted = record?.untrusted == true)
  }

  /** Il file contro le capacita': tipo, forma, peso dichiarato e pagine; fissa i tetti della lettura. */
  private fun fileAgainst(file: IncomingFile, caps: AiAssistFileCapabilities): AiAssistError? {
    if (file.form == AiAssistFileForm.Original) {
      val type = caps.original.type(file.mime) ?: return when {
        AiAssistFileTypes.isPhoto(file.mime) -> AiAssistError(AiAssistError.FileNoReader)
        AiAssistFileTypes.hasTextForm(file.type) -> AiAssistError(AiAssistError.FileNeedsText)
        else -> AiAssistError(AiAssistError.FileUnsupported)
      }
      if (file.declared != null && file.declared > caps.original.maxBytes) return AiAssistError(AiAssistError.FileTooLarge, maxBytes = caps.original.maxBytes)
      val pages = file.pages
      if (type.pages != null && pages != null && pages.count > type.pages) return AiAssistError(AiAssistError.FilePages, pages = type.pages)
      file.maxBytes = caps.original.maxBytes
      file.pageLimit = type.pages
    } else {
      if (!AiAssistFileTypes.hasTextForm(file.type)) return AiAssistError(AiAssistError.FileUnsupported)
      if (file.declared != null && file.declared > caps.text.maxBytes) return AiAssistError(AiAssistError.FileTooLarge, maxBytes = caps.text.maxBytes)
      val pages = file.pages
      if (pages != null && pages.count > caps.text.pages) return AiAssistError(AiAssistError.FilePages, pages = caps.text.pages)
      file.maxBytes = caps.text.maxBytes
      file.pageLimit = caps.text.pages
    }
    return null
  }

  /**
   * Un rimando nella stessa chat (§ 8.4) si accetta solo: (1) se la copia e' scaduta; (2) se il modello chiede il testo
   * e arriva il testo; (3) se arrivano pagine diverse dello stesso PDF. E deve essere lo stesso file (nome e tipo).
   */
  private fun resendAllowed(record: AiAssistChatRecord, file: IncomingFile, caps: AiAssistFileCapabilities): Boolean {
    val sameType = record.fileType?.let { AiAssistFileTypes.baseMime(it) == AiAssistFileTypes.baseMime(file.type) } ?: true
    val sameName = record.fileName?.let { it == AiAssistFileNames.clean(file.name) } ?: true
    if (!sameType || !sameName) return false
    val old = record.file ?: return true
    if (old.form == AiAssistFileForm.Original && file.form == AiAssistFileForm.Text && AiAssistFileChecks.formFor(old, caps)?.code == AiAssistError.FileNeedsText) return true
    val pages = file.pages
    if (AiAssistFileTypes.isPdf(file.type) && pages != null && (old.pages == null || old.pages.from != pages.from || old.pages.to != pages.to)) return true
    return false
  }

  /** I sì di una domanda dei file: il blocco, poi quelli che mancano (l'app e i file), insieme. */
  private fun chatConsentRefusal(packageName: String): AiAssistError? {
    if (blocked(packageName)) return AiAssistError(AiAssistError.NotAuthorized)
    val needs = LinkedHashSet<String>()
    if (consents.appConsent(packageName) != AiAssistConsentState.Allowed) needs += AiAssistError.NeedsApp
    if (consents.fileConsent(packageName) != AiAssistConsentState.Allowed) needs += AiAssistError.NeedsFile
    return if (needs.isEmpty()) null else AiAssistError(AiAssistError.ConsentRequired, needs = needs)
  }

  /**
   * Il lavoro di una domanda della 4, in fila nella sua chat: il file (se arriva), il controllo della forma per il
   * modello di **adesso**, la scadenza che si sposta, `attachment used`, poi l'esecutore senza strumenti.
   */
  private suspend fun runChat(s: Session, plan: ChatCheck.Ok, f: AiAssistFileHost, sink: SessionSink, timeout: Long): AiAssistError? {
    val chatId = s.chatId!!
    return chatQueue.withChat(chatId, onQueued = { sink.tool(AiStatusPhrases.StepQueued) }) {
      val before = expireStoredFile(f, chatId) ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
      if (before.file?.isDue() == true) return@withChat AiAssistError(AiAssistError.FileExpired)
      val incoming = plan.file
      if (incoming != null) {
        sink.tool(stepFor(incoming))
        when (val r = receive(s, incoming, f)) {
          is AiAssistGateResult.Refused -> return@withChat r.error
          is AiAssistGateResult.Ok -> {
            if (synchronized(lock) { s.finished }) return@withChat AiAssistError(AiAssistError.Cancelled)
            commit(s, chatId, incoming, r, f)?.let { return@withChat it }
            attachmentEvent(s, AiAssistProtocol.ATTACHMENT_RECEIVED, incoming.form, bytes = r.bytes)
          }
        }
      }
      val record = (if (incoming == null) before else f.chats.get(chatId))
        ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
      // F8.123c: la chat puo' essere stata marcata mentre questa domanda aspettava (una domanda marcata davanti a lei):
      // il segno si rilegge qui, prima di dare il file, il turno o la cronologia.
      markFromChat(s, record.untrusted)?.let { return@withChat it }
      val current = record.file?.takeUnless { it.isDue() } ?: return@withChat AiAssistError(AiAssistError.FileExpired)
      // Il modello puo' essere cambiato mentre la domanda aspettava: si ricontrolla qui, prima di chiamarlo (§ 4.3).
      val caps = fileCapabilities(s.caller, chatId)
      AiAssistFileChecks.formFor(current, caps)?.let { return@withChat it }
      if (consents.fileConsent(s.caller.packageName) != AiAssistConsentState.Allowed) {
        return@withChat AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsFile))
      }
      // Ogni domanda che da' il file al modello rinnova la scadenza (22 bis.2).
      val now = wallClock()
      val file = current.copy(untilMillis = now + limits.fileKeepDays * DayMillis)
      synchronized(f.chats) {
        val latest = f.chats.get(chatId) ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
        // F8.123b: il segno resta con la chat, prima che il file vada al modello.
        f.chats.put(latest.copy(file = file, untrusted = latest.untrusted || s.untrusted))
      }
      val textChars = if (file.form == AiAssistFileForm.Text) caps?.text?.chars else null
      attachmentEvent(
        s, AiAssistProtocol.ATTACHMENT_USED, file.form,
        pages = file.pages,
        chars = file.chars?.let { c -> textChars?.let { minOf(c, it) } ?: c },
        ofChars = file.chars,
      )
      synchronized(lock) { s.executorStarted = true }
      // I 120 s della risposta partono da qui: dalla ricevuta, o dall'uscita dalla fila.
      s.watchdog = scope.launch {
        delay(timeout)
        stop(s, AiAssistError(AiAssistError.Timeout))
      }
      val call = AiAssistCall(
        requestId = s.id,
        caller = s.caller,
        task = s.task!!,
        page = null,
        // Dall'app nessuno strumento, mai: lo decide l'ospite (AI-01, SEC-31).
        tools = AiAssistRequest.ToolsNone,
        language = s.language,
        timeoutMillis = timeout,
        chat = AiAssistChatTurn(chatId, s.newChat, file, textChars, AiAssistTexts.fileIntro(file.name, file.pages, s.language)),
        origin = s.origin,
        // F8.123b (P-02 a): una domanda non fidata ha il suo turno, con la domanda chiusa e le regole dei dati esterni; il
        // file lo aggiunge l'esecutore con `AiAssistPrompt.file`, col sigillo del turno.
        prompt = if (s.untrusted) AiAssistWriting.promptFile(s.task!!, file.name) else null,
        // F8.123 (M-15): un allegato di una mail ricevuta e' un dato non fidato anche qui.
        untrusted = s.untrusted,
      )
      runExecutor(s, call, sink)
      null
    }
  }

  private fun stepFor(file: IncomingFile): String = when {
    file.form == AiAssistFileForm.Text -> AiStatusPhrases.StepFileText
    AiAssistFileTypes.isPhoto(file.mime) -> AiStatusPhrases.StepFilePhoto
    else -> AiStatusPhrases.StepFile
  }

  /** Apre l'indirizzo e lo fa passare dal cancello, entro il tempo dell'apertura e del trasferimento. */
  private suspend fun receive(s: Session, file: IncomingFile, f: AiAssistFileHost): AiAssistGateResult {
    val incoming = try {
      withContext(io) { f.reader.open(file.uri) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      return AiAssistGateResult.Refused(AiAssistError(AiAssistError.FileUnreadable))
    }
    val stopped = synchronized(lock) {
      if (s.finished) true else {
        s.incoming = incoming
        false
      }
    }
    if (stopped) { runCatching { incoming.close() }; return AiAssistGateResult.Refused(AiAssistError(AiAssistError.Cancelled)) }
    val deadline = scope.launch {
      delay(limits.fileOpenMillis + limits.fileTransferMillis)
      s.receiveTimedOut = true
      runCatching { incoming.close() }
    }
    val temp = f.storage.newTemp()
    s.temp = temp
    val wanted = AiAssistFileGate.Wanted(file.form, file.mime, file.type, file.declared, file.maxBytes, file.pages, file.pageLimit)
    try {
      val result = withContext(io) { AiAssistFileGate.receive(incoming, temp, wanted, f.pdfPages) { s.finished || s.receiveTimedOut } }
      if (s.receiveTimedOut && result is AiAssistGateResult.Refused) return AiAssistGateResult.Refused(AiAssistError(AiAssistError.FileUnreadable))
      if (result is AiAssistGateResult.Refused) s.temp = null
      return result
    } finally {
      deadline.cancel()
      synchronized(lock) { s.incoming = null }
    }
  }

  /** La copia e i suoi dati si salvano insieme, e la chat diventa pronta (§ 8.1); un rimando sostituisce la copia. */
  private fun commit(s: Session, chatId: String, incoming: IncomingFile, r: AiAssistGateResult.Ok, f: AiAssistFileHost): AiAssistError? {
    val kept = f.storage.keep(r.temp)
    s.temp = null
    val previous = try {
      val now = wallClock()
      val name = AiAssistFileNames.clean(incoming.name)
      val file = AiAssistChatFile(kept.path, name, incoming.type, incoming.form, incoming.mime, r.bytes, r.sha256, r.pages, r.chars, untilMillis = now + limits.fileKeepDays * DayMillis)
      // Consenso e stato della sessione usano lo stesso lucchetto di forget e finish.
      synchronized(lock) {
        if (s.finished) return AiAssistError(AiAssistError.Cancelled)
        chatConsentRefusal(s.caller.packageName)?.let { return it }
        synchronized(f.chats) {
          val old = f.chats.get(chatId) ?: return AiAssistError(AiAssistError.ChatNotFound)
          f.chats.put(old.copy(ready = true, file = file, fileRemovedAtMillis = null, fileName = name, fileType = incoming.type, fileTokens = null, untrusted = old.untrusted || s.untrusted))
          s.committed = true
          old.file
        }
      }
    } finally {
      if (!s.committed) runCatching { f.storage.delete(kept.path) }
    }
    previous?.let { old -> if (old.path != kept.path) runCatching { f.storage.delete(old.path) } }
    note("chat pronta col file: ${r.bytes} byte")
    return null
  }

  /** Un evento `attachment` (`received`, `used`): esce subito. */
  private fun attachmentEvent(s: Session, state: String, form: String, bytes: Long? = null, pages: AiAssistPageRange? = null, chars: Int? = null, ofChars: Int? = null) {
    synchronized(lock) {
      if (s.finished) return
      s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_ATTACHMENT, state = state, form = form, bytes = bytes, pageRange = pages, chars = chars, ofChars = ofChars)
    }
    flush(s, urgent = true)
  }

  /**
   * A domanda finita, la chat ricorda l'ultima domanda (per `assist_chat`), solo se il modello e' stato chiamato, con
   * l'identita' della domanda (R6-C2): un cliente riaperto riprende da qui solo il suo biglietto.
   */
  private fun recordChat(s: Session, error: AiAssistError?) {
    val f = files ?: return
    val chatId = s.chatId ?: return
    synchronized(f.chats) {
      val record = runCatching { f.chats.get(chatId) }.getOrNull()
      if (s.newChat && !s.committed) {
        // Una chat nata in attesa e mai pronta non resta.
        if (record != null && !record.ready) runCatching { f.chats.remove(chatId) }
        return
      }
      if (!s.executorStarted || record == null) return
      val question = AiAssistRedaction.scrub((s.task?.text ?: "").trim())
      runCatching {
        f.chats.put(record.copy(
          questions = record.questions + 1,
          lastAtMillis = wallClock(),
          last = AiAssistChatLast(question, s.sent.toString(), error?.code ?: AiAssistHistoryEntry.OutcomeDone, requestId = s.id),
        ))
      }
    }
  }

  // ── R38 · P-35 · bit «toccata» e seguito di modifica (`startImageEditFor`) ──────────────────────────────────

  /**
   * R38 · P-35 § 1 (V3-6, prova 36) · Alza subito e in modo monotono il bit `touched` sulla chat [chatId] (anche per
   * turni continuati dentro PampAI con `origin = pampai`, o prima che un turno venga fermato o fallisca).
   */
  fun markChatTouched(chatId: String) {
    if (!AiAssistChatIds.valid(chatId)) return
    for (store in chatStores()) {
      synchronized(store) {
        val record = runCatching { store.get(chatId) }.getOrNull() ?: continue
        if (!record.touched) runCatching { store.put(record.copy(touched = true)) }
      }
    }
  }

  /**
   * R38 · P-35 § 6 (V2-3, V3-5, R-6) · Avvia una modifica delle foto per conto di [caller] da un'immagine tenuta in
   * PampAI ([source]). L'`opId` e' derivato da `(caller.packageName, sendId ?: requestId, resultId, itemId)`: la stessa
   * domanda rimandata da' `duplicate = true` e non spende due volte; una domanda nuova da' una modifica nuova.
   */
  fun startImageEditFor(
    caller: AiAssistCaller,
    source: AiAssistImageEditSource,
    instruction: String,
    origin: String,
    touched: Boolean,
    sendId: String? = null,
    requestId: String? = null,
    language: String = FluidLanguage.current.tag,
  ): AiAssistImageEditStart {
    val held = source as AiAssistImageEditSource.Held
    val discriminator = sendId?.takeIf { AiAssistChatIds.valid(it) }
      ?: requestId?.takeIf { it.isNotBlank() }
      ?: AiAssistImageEdit.newOpId()
    val opId = derivedEditOpId(caller.packageName, discriminator, held.resultId, held.itemId)
    val editHost = parts.filterIsInstance<AiAssistImageEditHost>().firstOrNull()
      ?: return AiAssistImageEditStart.Refused(opId, AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit)))
    if (!ensureAttached(editHost)) return AiAssistImageEditStart.Refused(opId, AiAssistError(AiAssistError.NotReady))
    val session = requestId?.let { id -> synchronized(lock) { sessions[id] } }
    if (session != null) {
      val prev = synchronized(lock) { session.startedEditOpId }
      // R-6 (prova 18): al piu' una modifica per domanda.
      if (prev != null && prev != opId) {
        return AiAssistImageEditStart.Refused(opId, AiAssistError(AiAssistError.LimitReached))
      }
    }
    val effectiveTouched = touched || (session != null && synchronized(lock) { session.touched })
    val started = editHost.startFor(caller, held, instruction, origin, effectiveTouched, opId, language)
    if (started is AiAssistImageEditStart.Started && session != null) {
      synchronized(lock) { session.startedEditOpId = started.opId }
    }
    return started
  }

  /**
   * R38 · P-35 § 6 · Variante comoda per l'esecutore di PampAI: usa [AiAssistCall.editOrigin], il bit vivo
   * `call.touched || sink.touched`, `call.sendId`/`call.requestId` (tetto di 1 modifica per domanda, R-6) e, se la
   * modifica parte, emette subito l'evento `edit_started` su [sink].
   */
  fun startImageEditFor(
    call: AiAssistCall,
    sink: AiAssistSink,
    source: AiAssistImageEditSource,
    instruction: String,
  ): AiAssistImageEditStart {
    val held = source as AiAssistImageEditSource.Held
    val result = startImageEditFor(
      caller = call.caller,
      source = held,
      instruction = instruction,
      origin = call.editOrigin,
      touched = call.touched || sink.touched,
      sendId = call.sendId,
      requestId = call.requestId,
      language = call.language,
    )
    if (result is AiAssistImageEditStart.Started) {
      sink.editStarted(
        AiAssistImageEditStarted(
          resultId = held.resultId,
          itemId = held.itemId,
          opId = result.opId,
          instruction = AiAssistRedaction.scrub(AiAssistImageEdit.cleanInstruction(instruction)),
        ),
      )
    }
    return result
  }

  private fun derivedEditOpId(packageName: String, discriminator: String, resultId: String, itemId: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
      .digest("p35_edit|$packageName|$discriminator|$resultId|$itemId".toByteArray(Charsets.UTF_8))
    return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest.copyOf(18))
  }

  // ── F8.63 · la strada del 5 ─────────────────────────────────────────────────────────────────────────────────

  private sealed interface V5Check {
    class Ok(
      val task: AiAssistTask,
      val chatId: String?,
      val prompt: AiAssistPrompt,
      val untrusted: Boolean = false,
      val field: String? = null,
      val tools: String = AiAssistRequest.ToolsNone,
      val images: AiAssistImageCallOptions? = null,
      val web: Boolean = false,
      val touched: Boolean = false,
    ) : V5Check
    class Refused(val error: AiAssistError) : V5Check
  }

  /**
   * Una domanda del 5 (K-05): i controlli **prima** di tutto ([v5Refusal]: una domanda rifiutata non lascia niente e non
   * costa niente), poi la sessione. Con `none` l'esecutore parte subito e a domanda finita non resta niente; con `full`
   * la domanda entra nella fila della sua chat di testo, che nasce in attesa se e' nuova.
   */
  private fun askV5(caller: AiAssistCaller, ask: AiAssistProtocol.AskIn, listener: AiAssistListener?): AskOutcome {
    fun refuse(e: AiAssistError): AskOutcome {
      note("assist_ask 5 rifiutata: ${e.code}")
      return AskOutcome(AiAssistProtocol.errorResponse(e), null)
    }
    val pkg = caller.packageName
    // Il nuovo tentativo con lo stesso sendId (la risposta di prima si e' persa): la stessa domanda, la stessa chat.
    val sendKey = ask.sendId?.takeIf { AiAssistChatIds.valid(it) }?.let { "$pkg|$it" }
    if (sendKey != null) resend(sendKey, listener)?.let { return it }
    val plan = when (val checked = v5Refusal(caller, ask)) {
      is V5Check.Refused -> return refuse(checked.error)
      is V5Check.Ok -> checked
    }
    val full = ask.history == AiAssistRequest.HistoryFull
    val id = UUID.randomUUID().toString()
    val chatId = if (full) plan.chatId ?: AiAssistChatIds.next() else null
    var startedAt = 0L
    val session = synchronized(lock) {
      // I si' e il conto si rileggono sotto il lucchetto delle revoche (come per la 3 e la 4).
      consentRefusal(pkg, pageSent = false)?.let { return refuse(it) }
      admission(pkg)?.let { return refuse(it) }
      if (sendKey != null && sent[sendKey] != null) return@synchronized null
      startedAt = clock()
      starts.getOrPut(pkg) { ArrayDeque() }.addLast(startedAt)
      Session(id, caller, false, listener).also {
        it.task = plan.task
        it.language = ask.language
        it.origin = ask.origin
        it.v5 = true
        it.textLanguage = plan.task.textLanguage
        it.chatId = chatId
        it.textChat = full
        it.newChat = full && plan.chatId == null
        it.tools = plan.tools
        it.untrusted = plan.untrusted
        it.touched = plan.touched
        it.sendId = ask.sendId
        sessions[id] = it
        if (sendKey != null) sent[sendKey] = Sent(id, chatId, clock())
      }
    } ?: return resend(sendKey!!, listener) ?: refuse(AiAssistError(AiAssistError.Failed))
    if (session.newChat) {
      // La chat di testo nasce **in attesa**: non si vede e non si riprende finche' la domanda non arriva al modello.
      // R7-C4 (W4 1): se il registro non la scrive, la domanda non e' mai partita: si toglie sotto lo stesso lucchetto
      // che l'ha ammessa (il posto fra le due della tastiera, l'invio, la partenza del minuto) e la risposta e' un
      // `failed` di questa domanda sola. Prima la sessione restava aperta senza un lavoro ne' un tempo che la chiudesse:
      // due errori del registro occupavano i due posti, e dopo anche una domanda nuova riceveva `busy`.
      val written = runCatching {
        texts!!.chats.put(
          AiAssistChatRecord(chatId!!, pkg, ready = false, createdAtMillis = wallClock(), text = true, untrusted = plan.untrusted, touched = plan.touched),
        )
      }.isSuccess
      if (!written) {
        synchronized(lock) {
          sessions.remove(id)
          if (sendKey != null && sent[sendKey]?.requestId == id) sent.remove(sendKey)
          starts[pkg]?.removeLastOccurrence(startedAt)
          session.finished = true
          session.finishedAt = clock()
        }
        // Una chat scritta a meta' (un registro che lancia dopo aver scritto) non resta in attesa per sempre.
        runCatching { val store = texts!!.chats; if (store.get(chatId!!)?.ready == false) store.remove(chatId) }
        return refuse(AiAssistError(AiAssistError.Failed))
      }
    }
    val timeout = ask.timeoutMillis.coerceIn(limits.minTimeoutMillis, limits.maxTimeoutMillis)
    val call = AiAssistCall(
      requestId = id,
      caller = caller,
      task = plan.task,
      page = null,
      // R38 · P-35: `tools = keyboard` impostata **solo** dall'ospite quando almeno un gruppo (images/web) e' acceso.
      tools = plan.tools,
      language = ask.language,
      timeoutMillis = timeout,
      chat = chatId?.let { AiAssistChatTurn(it, session.newChat, file = null, textChars = null, intro = null, touched = plan.touched) },
      history = ask.history,
      prompt = plan.prompt,
      origin = session.origin,
      untrusted = plan.untrusted,
      sendId = ask.sendId,
      images = plan.images,
      web = plan.web,
      touched = plan.touched,
      editOrigin = ask.editOrigin,
    )
    if (!full) {
      session.watchdog = scope.launch {
        delay(timeout)
        stop(session, AiAssistError(AiAssistError.Timeout))
      }
    }
    session.job = scope.launch(start = CoroutineStart.LAZY) {
      val sink = SessionSink(session)
      val error = guarded(session) {
        if (full) runTextChat(session, call, sink, timeout, plan.field) else { runExecutor(session, call, sink); null }
      }
      finish(session, error)
    }
    if (synchronized(lock) { session.finished }) session.job?.cancel() else session.job?.start()
    note("assist_ask 5 accettata: ${ask.history}")
    return AskOutcome(AiAssistProtocol.askResponse(id, chatId), session)
  }

  /**
   * L'ordine dei controlli del 5, **prima** di creare una chat e di chiamare l'esecutore: la tabella e il blocco; PampAI
   * parla il 5; `history`; il compito, il suo ambito e i suoi campi (lo stile, l'istruzione, le lingue BCP-47); il testo;
   * niente pagina e niente file; il campo, solo col sì di questa domanda e solo per `answer`; la chat (con `none`
   * nessuna; con `full` una nuova con l'ambito `chat`, o una di testo dell'app); il turno montato sotto `maxInputChars`;
   * i sì; PampAI pronta, non occupata, non al limite.
   */
  private fun v5Refusal(caller: AiAssistCaller, ask: AiAssistProtocol.AskIn): V5Check {
    fun no(code: String, needs: Set<String> = emptySet()) = V5Check.Refused(AiAssistError(code, needs = needs))
    val pkg = caller.packageName
    // 1. la tabella e il blocco
    val entry = policy.entryFor(pkg) ?: return no(AiAssistError.NotAuthorized)
    if (blocked(pkg)) return no(AiAssistError.NotAuthorized)
    // 2. PampAI parla il 5 (il cliente lo sa gia' dalla negoziazione: questa e' la seconda cintura)
    texts ?: return no(AiAssistError.NeedsUpdate, setOf(AiAssistError.NeedsHistory))
    if (ask.protocol < AiAssistProtocol.PROTOCOL_HISTORY) return no(AiAssistError.Failed)
    val history = ask.history ?: return no(AiAssistError.Failed)
    if (history !in AiAssistRequest.Histories) return no(AiAssistError.NeedsUpdate, setOf(AiAssistError.NeedsHistory))
    // R38 · P-35 (V3-4, prova 34): "tools": "keyboard" (o qualunque valore fuori da ClientTools) dal client -> needs_update.
    if (ask.tools !in AiAssistRequest.ClientTools) return no(AiAssistError.NeedsUpdate)
    // 3. il compito, il suo ambito e i suoi campi
    val raw = ask.task
    if (raw.kind !in AiAssistTask.KindsV5) return no(AiAssistError.NeedsUpdate)
    val scope = AiAssistPolicy.scopeFor(raw.kind) ?: return no(AiAssistError.NeedsUpdate)
    if (scope !in entry.scopes) return no(AiAssistError.NotAuthorized)
    val instruction = raw.instruction?.let { AiAssistWriting.cleanInstruction(it) }
    when (raw.kind) {
      AiAssistTask.KindRewrite -> {
        val style = raw.style ?: AiAssistTask.StyleRewrite
        if (style !in AiAssistTask.WritingStyles) return no(AiAssistError.NeedsUpdate)
        if (style == AiAssistTask.StyleCustom) {
          if (instruction.isNullOrBlank()) return no(AiAssistError.Failed)
          if (instruction.length > AiAssistTask.MaxInstructionChars) return no(AiAssistError.TooLarge)
        } else if (raw.instruction != null) {
          return no(AiAssistError.Failed)
        }
        if (raw.targetLanguage != null) return no(AiAssistError.Failed)
      }
      AiAssistTask.KindTranslate -> {
        if (!AiAssistWriting.validLanguage(raw.targetLanguage)) return no(AiAssistError.Failed)
        if (raw.style != null || raw.instruction != null) return no(AiAssistError.Failed)
      }
      AiAssistTask.KindSummarize -> {
        if (raw.style != null && raw.style !in AiAssistTask.SummaryForms) return no(AiAssistError.NeedsUpdate)
        if (raw.instruction != null || raw.targetLanguage != null) return no(AiAssistError.Failed)
      }
      else -> if (raw.style != null || raw.instruction != null || raw.targetLanguage != null) return no(AiAssistError.Failed)
    }
    if (raw.textLanguage != null && !AiAssistWriting.validLanguage(raw.textLanguage)) return no(AiAssistError.Failed)
    if (raw.text.isBlank()) return no(AiAssistError.Failed)
    if (raw.text.length > limits.maxInputChars) return no(AiAssistError.TooLarge)
    // Nel 5 niente pagina e niente file: le chat sono di testo.
    if (ask.pageSent || ask.filesSent) return no(AiAssistError.Failed)
    // 4. il testo del campo: solo col sì di questa domanda, solo dentro una domanda
    var field: String? = null
    if (ask.fieldSent) {
      if (raw.kind != AiAssistTask.KindAnswer) return no(AiAssistError.Failed)
      if (ask.fieldYes != AiAssistProtocol.FIELD_YES) return no(AiAssistError.Failed)
      field = ask.field?.let { AiAssistField.clean(it) }?.takeIf { it.isNotBlank() } ?: return no(AiAssistError.Failed)
    }
    // 5. history e chat
    var chatId: String? = null
    var marked = false
    var markedTouched = false
    if (history == AiAssistRequest.HistoryNone) {
      // Niente resta: un `none` con una chat (una nuova, o l'identificativo di una chat durevole) si rifiuta.
      if (ask.chatSent) return no(AiAssistError.Failed)
    } else {
      // `full`: solo le domande, sempre in una chat (nuova o dell'app), col suo sendId.
      if (raw.kind != AiAssistTask.KindAnswer) return no(AiAssistError.Failed)
      if (!ask.chatSent || ask.chatNew == (ask.chatId != null)) return no(AiAssistError.Failed)
      if (!AiAssistChatIds.valid(ask.sendId)) return no(AiAssistError.Failed)
      if (AiAssistPolicy.ScopeChat !in entry.scopes) return no(AiAssistError.NotAuthorized)
      if (ask.chatId != null) {
        // Una chat d'altri, tolta, mai pronta o dei file e' come se non ci fosse.
        val record = ownedChat(pkg, ask.chatId)?.takeIf { it.text } ?: return no(AiAssistError.ChatNotFound)
        chatId = record.chatId
        // F8.123b: una chat di testo marcata resta marcata; con un esecutore senza il contratto non si riprende.
        marked = record.untrusted
        markedTouched = record.touched
        if (marked && !untrustedReady) return V5Check.Refused(untrustedRefusal())
      }
    }
    // 6. il turno montato (domanda, campo, istruzione, regole) sta sotto i 24.000 caratteri
    val task = raw.copy(instruction = instruction)
    // F8.123 (M-15): una domanda non fidata porta anche le sue regole, dentro il tetto. F8.123b: e la domanda libera
    // chiusa in `<request-…>`; anche quella di una chat marcata prima.
    val untrusted = ask.untrusted || marked
    // R38 · P-35 § 1 (V2-4, V3-6): il testo del campo (`<field-…>`), `untrusted` o il bit salvato toccano la domanda.
    val touched = untrusted || markedTouched || field != null
    val prompt = if (untrusted) AiAssistWriting.promptUntrusted(task, field) else AiAssistWriting.prompt(task, field)
    if (prompt.length > limits.maxInputChars) return no(AiAssistError.TooLarge)
    // 7. i sì
    consentRefusal(pkg, pageSent = false)?.let { return V5Check.Refused(it) }
    // 8. PampAI pronta, non occupata, non al limite
    val state = ready()
    if (!state.ready) return V5Check.Refused(AiAssistError(AiAssistError.NotReady, reason = state.reason?.let { AiAssistRedaction.reason(it) }))
    synchronized(lock) { admission(pkg) }?.let { return V5Check.Refused(it) }
    // R38 · P-35 § 1: i due gruppi di `tools = keyboard` (impostata solo dall'ospite, mai con `untrusted`).
    val imagesHost = parts.filterIsInstance<AiAssistImagesHost>().firstOrNull()
    val webHost = parts.filterIsInstance<AiAssistWebHost>().firstOrNull()
    val imagesEnabled = !untrusted && raw.kind == AiAssistTask.KindAnswer && ask.images?.accept == true &&
      AiAssistPolicy.ScopeImages in entry.scopes && imagesHost != null && ensureAttached(imagesHost) &&
      needConsent(pkg, AiAssistError.NeedsImages) == AiAssistConsentState.Allowed
    val webEnabled = !untrusted && raw.kind == AiAssistTask.KindAnswer && ask.webAccept &&
      AiAssistPolicy.ScopeWeb in entry.scopes && webHost != null && ensureAttached(webHost) &&
      needConsent(pkg, AiAssistError.NeedsWeb) == AiAssistConsentState.Allowed
    val callImages = if (imagesEnabled) {
      val galleryAllowed = needConsent(pkg, AiAssistError.NeedsGallery) == AiAssistConsentState.Allowed
      val allowedSources = ask.images!!.sources.filterTo(LinkedHashSet()) { src ->
        src in AiAssistImages.Sources && (src != AiAssistImages.SourceGallery || galleryAllowed)
      }
      AiAssistImageCallOptions(
        max = ask.images.max.coerceIn(1, imagesHost!!.limits.maxImagesPerResponse),
        sources = allowedSources,
        galleryAllowed = galleryAllowed,
        context = imagesHost.resolveContext(pkg, ask.images.context),
      )
    } else null
    val tools = if (imagesEnabled || webEnabled) AiAssistRequest.ToolsKeyboard else AiAssistRequest.ToolsNone
    return V5Check.Ok(task, chatId, prompt, untrusted, field, tools, callImages, webEnabled, touched)
  }

  /**
   * Una domanda `full`, in fila nella sua chat di testo: quando tocca a lei la chat (se e' nuova) diventa pronta, poi
   * l'esecutore. I 120 s della risposta partono dall'uscita dalla fila. **Nessun controllo di file**: una chat di testo
   * non ne ha (prima di F8.63 l'esecutore rispondeva `file_expired`).
   */
  private suspend fun runTextChat(s: Session, call: AiAssistCall, sink: SessionSink, timeout: Long, field: String?): AiAssistError? {
    val chatId = s.chatId!!
    val store = texts!!.chats
    return chatQueue.withChat(chatId, onQueued = { sink.tool(AiStatusPhrases.StepQueued) }) {
      if (synchronized(lock) { s.finished }) return@withChat AiAssistError(AiAssistError.Cancelled)
      val record = runCatching { store.get(chatId) }.getOrNull()?.takeIf { it.text && it.owner == s.caller.packageName }
        ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
      // F8.123c / R38 P-35: la chat puo' essere diventata non fidata o toccata mentre questa domanda aspettava in coda:
      // se non fidata si spengono anche gli strumenti `keyboard`; se toccata il bit sale sul turno.
      var turn = call
      if (record.untrusted && !s.untrusted) {
        val prompt = AiAssistWriting.promptUntrusted(call.task, field)
        if (prompt.length > limits.maxInputChars) return@withChat AiAssistError(AiAssistError.TooLarge)
        markFromChat(s, true)?.let { return@withChat it }
        synchronized(lock) { s.tools = AiAssistRequest.ToolsNone; s.touched = true }
        turn = AiAssistCall(
          call.requestId, call.caller, call.task, call.page, AiAssistRequest.ToolsNone, call.language, call.timeoutMillis,
          chat = call.chat?.let { AiAssistChatTurn(it.chatId, it.newChat, it.file, it.textChars, it.intro, it.origin, touched = true) },
          history = call.history, prompt = prompt, origin = call.origin, untrusted = true,
          sendId = call.sendId, images = null, web = false, touched = true, editOrigin = call.editOrigin,
        )
      } else if (record.touched && !s.touched) {
        synchronized(lock) { s.touched = true }
        turn = AiAssistCall(
          call.requestId, call.caller, call.task, call.page, call.tools, call.language, call.timeoutMillis,
          chat = call.chat?.let { AiAssistChatTurn(it.chatId, it.newChat, it.file, it.textChars, it.intro, it.origin, touched = true) },
          history = call.history, prompt = call.prompt, origin = call.origin, untrusted = call.untrusted,
          sendId = call.sendId, images = call.images, web = call.web, touched = true, editOrigin = call.editOrigin,
        )
      }
      // La domanda arriva al modello: la chat nuova diventa pronta. F8.123b / P-35: e i segni restano con la chat.
      if (!record.ready || (s.untrusted && !record.untrusted) || (s.touched && !record.touched)) {
        store.put(record.copy(ready = true, untrusted = record.untrusted || s.untrusted, touched = record.touched || s.touched))
      }
      val go = synchronized(lock) { if (s.finished) false else { s.executorStarted = true; true } }
      if (!go) {
        // Fermata proprio adesso: una chat nata con lei non resta.
        if (s.newChat) runCatching { store.remove(chatId) }
        return@withChat AiAssistError(AiAssistError.Cancelled)
      }
      s.watchdog = scope.launch {
        delay(timeout)
        stop(s, AiAssistError(AiAssistError.Timeout))
      }
      runExecutor(s, turn, sink)
      null
    }
  }

  /**
   * F8.123c · Il segno della chat per una domanda che aspettava in coda: se la chat [marked] e la domanda no, la domanda
   * diventa non fidata da qui in poi (le spie, la cronologia, il turno). Senza un esecutore col contratto non parte:
   * `needs_update` con `[untrusted]`.
   */
  private fun markFromChat(s: Session, marked: Boolean): AiAssistError? {
    if (!marked || s.untrusted) return null
    if (!untrustedReady) return untrustedRefusal()
    synchronized(lock) { s.untrusted = true }
    note("domanda in coda: la chat e' non fidata")
    return null
  }

  /**
   * A domanda `full` finita: la chat ricorda la domanda (solo la domanda: **mai il testo del campo**) e la risposta,
   * con l'identita' della domanda. Una chat nata con questa domanda e mai arrivata al modello non resta.
   */
  private fun recordTextChat(s: Session, error: AiAssistError?) {
    val store = texts?.chats ?: return
    val chatId = s.chatId ?: return
    if (!s.executorStarted) {
      if (s.newChat) runCatching { store.remove(chatId) }
      return
    }
    val record = runCatching { store.get(chatId) }.getOrNull() ?: return
    val question = AiAssistRedaction.scrub((s.task?.text ?: "").trim())
    runCatching {
      store.put(record.copy(
        ready = true,
        questions = record.questions + 1,
        lastAtMillis = wallClock(),
        last = AiAssistChatLast(question, s.sent.toString(), error?.code ?: AiAssistHistoryEntry.OutcomeDone, requestId = s.id),
        touched = record.touched || s.touched,
      ))
    }
  }

  /** Il lavoro dell'esecutore, con gli errori come codici (mai un messaggio). */
  private suspend fun guarded(s: Session, block: suspend () -> AiAssistError?): AiAssistError? = try {
    block()
  } catch (e: CancellationException) {
    if (s.overflow) null else AiAssistError(AiAssistError.Cancelled)
  } catch (e: AiAssistException) {
    val code = e.error.code.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed
    AiAssistError(code, e.error.retryAfterMillis, e.error.reason?.let { AiAssistRedaction.reason(it) })
  } catch (e: Throwable) {
    AiAssistError(AiAssistError.Failed)
  }

  // ── F8.64 · la dettatura (K-01) ───────────────────────────────────────────────────────────────────────────────

  /** F8.64: le dettature che l'ospite tiene (pacchetto|opId → requestId), finche' tiene la sessione. */
  private val dictations = HashMap<String, String>()

  /** F8.64: le dettature annullate prima che PampAI le prendesse (pacchetto|opId → quando), per 10 minuti. */
  private val cancelledOps = LinkedHashMap<String, Long>()

  /** F8.64: la dettatura c'e' se PampAI ne ha dato le parti **e** parla il 5. */
  private val dictationParts: AiAssistDictationHost? get() = dictation?.takeIf { texts != null }

  private sealed interface DictationCheck {
    class Ok(val plan: DictationPlan) : DictationCheck
    class Refused(val error: AiAssistError) : DictationCheck
  }

  /** Cosa i controlli hanno lasciato passare: tutto ripulito, il vocabolario gia' tagliato al limite del servizio. */
  private class DictationPlan(
    val style: String,
    val instruction: String?,
    val language: String?,
    val vocabulary: List<String>,
    val context: String?,
    val text: String?,
    val audio: IncomingAudio?,
  )

  private class IncomingAudio(val uri: String, val mime: String, val size: Long, val maxBytes: Long)

  private sealed interface AudioReceive {
    class Ok(val file: java.io.File, val bytes: Long, val silent: Boolean) : AudioReceive
    class Refused(val error: AiAssistError) : AudioReceive
  }

  /** Le capacita' della dettatura per [caller] adesso: quelle del servizio, coi limiti e i tetti dell'ospite. */
  private fun dictationCapabilities(dh: AiAssistDictationHost, caller: AiAssistCaller): AiAssistDictationCapabilities {
    val caps = runCatching { dh.transcriber.capabilities(caller) }.getOrNull()
    val base = caps ?: AiAssistDictationCapabilities(audio = false, languages = emptyList())
    return base.copy(
      version = AiAssistDictationCapabilities.Version,
      formats = (listOf(AiAssistDictation.Wav) + base.formats.map { AiAssistDictation.mime(it) }.filter { it in AiAssistDictation.Compressed }).distinct(),
      maxBytes = minOf(base.maxBytes, AiAssistDictation.MaxWavBytes),
      text = true,
      transferMillis = limits.dictateTransferMillis,
      transcribeMillis = limits.dictateTranscribeMillis,
      cleanMillis = limits.dictateCleanMillis,
    )
  }

  /**
   * F8.64 · `dictate`: i controlli **prima** di aprire l'indirizzo dell'audio e di chiamare qualunque servizio, poi la
   * sessione e i tre passi. La stessa dettatura (chiamante + opId) non riparte mai: se l'ospite la tiene, il canale nuovo
   * prende il posto del vecchio; se resta solo la ricevuta, l'esito senza contenuto; se e' stata annullata prima,
   * `cancelled`.
   */
  internal fun dictate(caller: AiAssistCaller, request: JsonObject?, listener: AiAssistListener?): AskOutcome {
    prune()
    fun refuse(e: AiAssistError): AskOutcome {
      note("dictate rifiutata: ${e.code}")
      return AskOutcome(AiAssistProtocol.errorResponse(e), null)
    }
    val pkg = caller.packageName
    // Un'app fuori tabella o bloccata non sa niente, nemmeno dei doppioni.
    val entry = policy.entryFor(pkg) ?: return refuse(AiAssistError(AiAssistError.NotAuthorized))
    if (blocked(pkg)) return refuse(AiAssistError(AiAssistError.NotAuthorized))
    val dh = dictationParts ?: return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictate)))
    val d = AiAssistDictationProtocol.dictateOf(request) ?: return refuse(AiAssistError(AiAssistError.Failed))
    val opId = d.opId?.takeIf { AiAssistDictation.validOpId(it) } ?: return refuse(AiAssistError(AiAssistError.Failed))
    val key = "$pkg|$opId"
    val receiptKey = AiAssistDictation.receiptKey(pkg, opId)
    runCatching { dh.receipts.removeBefore(wallClock() - limits.dictateReceiptMillis) }
    duplicateDictation(dh, key, receiptKey, opId, listener)?.let { return it }
    val plan = when (val checked = dictationRefusal(caller, entry, dh, d)) {
      is DictationCheck.Refused -> return refuse(checked.error)
      is DictationCheck.Ok -> checked.plan
    }
    val id = UUID.randomUUID().toString()
    var startedAt = 0L
    val session = synchronized(lock) {
      // Annullata mentre passava dai controlli: niente letto, niente speso.
      if (cancelledOps.containsKey(key)) return refuse(AiAssistError(AiAssistError.Cancelled))
      consentRefusal(pkg, pageSent = false)?.let { return refuse(it) }
      admission(pkg)?.let { return refuse(it) }
      if (dictations[key] != null) return@synchronized null
      startedAt = clock()
      starts.getOrPut(pkg) { ArrayDeque() }.addLast(startedAt)
      Session(id, caller, false, listener).also {
        it.v5 = true
        it.language = d.language
        it.task = AiAssistTask(AiAssistTask.KindDictate, "", plan.style, instruction = plan.instruction, textLanguage = plan.language)
        it.textLanguage = plan.language
        it.dictation = DictationState(opId, key, receiptKey)
        it.events += AiAssistWireEvent(++it.seq, AiAssistProtocol.TYPE_PHASE, state = AiAssistDictation.PhaseAccepted)
        sessions[id] = it
        dictations[key] = id
      }
    } ?: return duplicateDictation(dh, key, receiptKey, opId, listener) ?: refuse(AiAssistError(AiAssistError.Failed))
    // La ricevuta senza contenuto, prima di fare qualunque cosa: un doppione dopo un riavvio la trova.
    // R7-C4 (W4 3): **solo** con la ricevuta scritta la dettatura parte. Prima partiva lo stesso: se poi falliva anche la
    // ricevuta finale, un PampAI riavviato non trovava niente e lo stesso `opId` rifaceva la pulizia (a pagamento). Senza
    // ricevuta la dettatura si toglie sotto lo stesso lucchetto che l'ha ammessa, e la risposta e' un `failed` di questa
    // sola: niente e' stato letto ne' speso.
    val admitted = runCatching {
      dh.receipts.put(AiAssistDictationReceipt(receiptKey, wallClock(), accepted = true, finished = false))
    }.isSuccess
    if (!admitted) {
      synchronized(lock) {
        sessions.remove(id)
        if (dictations[key] == id) dictations.remove(key)
        starts[pkg]?.removeLastOccurrence(startedAt)
        session.finished = true
        session.finishedAt = clock()
        session.dictation?.let { purgeLocked(it) }
      }
      note("dictate: la ricevuta non si scrive, non parte")
      return refuse(AiAssistError(AiAssistError.Failed))
    }
    // La rete di sicurezza: i tre passi hanno i loro limiti, questo li somma.
    val total = limits.dictateTransferMillis + limits.dictateTranscribeMillis + limits.dictateCleanMillis + DictationSlackMillis
    session.watchdog = scope.launch {
      delay(total)
      stop(session, AiAssistError(AiAssistError.Timeout))
    }
    session.job = scope.launch(start = CoroutineStart.LAZY) {
      val sink = SessionSink(session)
      val error = try {
        guarded(session) { runDictation(session, plan, dh, sink) }
      } finally {
        // Niente audio resta, qualunque cosa sia successa.
        synchronized(lock) { session.dictation?.let { purgeLocked(it) } }
      }
      finish(session, error)
    }
    if (synchronized(lock) { session.finished }) session.job?.cancel() else session.job?.start()
    flush(session, urgent = true)
    note("dictate accettata: ${if (plan.audio != null) "audio" else "testo"}")
    return AskOutcome(AiAssistDictationProtocol.dictateResponse(id, opId), session)
  }

  /** La stessa dettatura gia' vista: tenuta (il canale nuovo), annullata prima, o la sola ricevuta. Null: e' nuova. */
  private fun duplicateDictation(dh: AiAssistDictationHost, key: String, receiptKey: String, opId: String, listener: AiAssistListener?): AskOutcome? {
    val live = synchronized(lock) {
      val s = dictations[key]?.let { sessions[it] }
      if (s != null && listener != null) { s.listener = listener; s.delivered = 0L }
      s
    }
    if (live != null) {
      note("dictate: lo stesso opId, la stessa dettatura")
      flush(live, urgent = true)
      return AskOutcome(AiAssistDictationProtocol.dictateResponse(live.id, opId, duplicate = true), live)
    }
    if (synchronized(lock) { cancelledOps.containsKey(key) }) return AskOutcome(AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Cancelled)), null)
    // R7-C4 (W4 3): una lettura delle ricevute **fallita** non e' una ricevuta assente. Non si sa se questa operazione e'
    // gia' passata (e costata): si risponde `failed` senza far partire niente, invece di trattarla da nuova.
    val read = runCatching { dh.receipts.get(receiptKey) }
    if (read.isFailure) {
      note("dictate: le ricevute non si leggono, non parte")
      return AskOutcome(AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed)), null)
    }
    val receipt = read.getOrNull() ?: return null
    note("dictate: un doppione, dalla ricevuta")
    if (!receipt.accepted) return AskOutcome(AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Cancelled)), null)
    return AskOutcome(AiAssistDictationProtocol.duplicateResponse(opId, receipt), null)
  }

  /**
   * L'ordine dei controlli della dettatura, **prima** di aprire l'indirizzo e di chiamare il servizio: il 5 e `none`;
   * l'ambito `dictate`; o l'audio o il testo; lo stile e l'istruzione; la lingua; il vocabolario; il testo prima del cursore
   * col sì di questa dettatura; l'audio (l'indirizzo e il provider dell'app che chiama, il MIME, il peso dichiarato sotto i
   * 5 minuti, il servizio pronto, il formato, la lingua) o il testo; il turno sotto i 24.000; i sì; pronta, non occupata.
   */
  private fun dictationRefusal(caller: AiAssistCaller, entry: AiAssistPolicy.Entry, dh: AiAssistDictationHost, d: AiAssistDictationProtocol.DictateIn): DictationCheck {
    fun no(code: String, needs: Set<String> = emptySet()) = DictationCheck.Refused(AiAssistError(code, needs = needs))
    val pkg = caller.packageName
    // 1. il 5 e niente cronologia: con la dettatura in PampAI non resta niente
    if (d.protocol < AiAssistProtocol.PROTOCOL_HISTORY) return no(AiAssistError.Failed)
    if (d.history != AiAssistRequest.HistoryNone) return no(AiAssistError.Failed)
    // 2. l'ambito della dettatura
    if (AiAssistPolicy.ScopeDictate !in entry.scopes) return no(AiAssistError.NotAuthorized)
    // 3. o l'audio o il testo del riconoscitore del telefono
    if (d.audioSent == d.textSent) return no(AiAssistError.Failed)
    // 4. lo stile (un codice fisso) e l'istruzione, solo con custom
    val style = d.style ?: return no(AiAssistError.Failed)
    if (style !in AiAssistDictation.Styles) return no(AiAssistError.NeedsUpdate, setOf(AiAssistError.NeedsDictate))
    val instruction = d.instruction?.let { AiAssistWriting.cleanInstruction(it) }
    if (style == AiAssistDictation.StyleCustom) {
      if (instruction.isNullOrBlank()) return no(AiAssistError.Failed)
      if (instruction.length > AiAssistDictation.MaxInstructionChars) return no(AiAssistError.TooLarge)
    } else if (d.instruction != null) {
      return no(AiAssistError.Failed)
    }
    // 5. la lingua di chi parla
    val spoken = d.spokenLanguage ?: return no(AiAssistError.Failed)
    if (!AiAssistDictation.validLanguage(spoken)) return no(AiAssistError.Failed)
    // 6. il vocabolario: testi, al piu' 400 parole di 64 caratteri
    if (d.vocabularySent && d.vocabulary == null) return no(AiAssistError.Failed)
    val words = d.vocabulary.orEmpty().map { AiAssistDictation.cleanWord(it) }.filter { it.isNotEmpty() }
    if (words.size > AiAssistDictation.MaxVocabularyWords || words.any { it.length > AiAssistDictation.MaxWordChars }) return no(AiAssistError.TooLarge)
    // 7. il testo prima del cursore, solo col sì di questa dettatura
    var context: String? = null
    if (d.contextSent) {
      if (d.contextYes != AiAssistDictationProtocol.CONTEXT_YES) return no(AiAssistError.Failed)
      val clean = d.contextText?.let { AiAssistField.clean(it) }?.takeIf { it.isNotBlank() } ?: return no(AiAssistError.Failed)
      if (clean.length > AiAssistDictation.MaxContextChars) return no(AiAssistError.TooLarge)
      context = clean
    }
    // 8. l'ingresso: il testo, o l'audio (niente si apre prima di qui)
    val caps = runCatching { dh.transcriber.capabilities(caller) }.getOrNull()
    var text: String? = null
    var audio: IncomingAudio? = null
    if (d.textSent) {
      val clean = d.text?.let { AiAssistField.clean(it).trim() }?.takeIf { it.isNotEmpty() } ?: return no(AiAssistError.Failed)
      if (clean.length > limits.maxInputChars) return no(AiAssistError.TooLarge)
      text = clean
    } else {
      val uri = d.uri ?: return no(AiAssistError.Failed)
      // L'indirizzo dell'app che chiama, dal suo provider: mai quello di un'altra app.
      val authority = pkg + AiAssistProtocol.ATTACH_AUTHORITY_SUFFIX
      if (!uri.startsWith("content://$authority/")) return no(AiAssistError.NotAuthorized)
      if (runCatching { dh.reader.providerOwner(authority) }.getOrNull() != pkg) return no(AiAssistError.NotAuthorized)
      val mime = d.mime?.let { AiAssistDictation.mime(it) } ?: return no(AiAssistError.Failed)
      val size = d.size?.takeIf { it >= 0 } ?: return no(AiAssistError.Failed)
      val service = caps?.takeIf { it.audio } ?: return DictationCheck.Refused(AiAssistError(AiAssistError.NotReady))
      val maxBytes = minOf(service.maxBytes, AiAssistDictation.MaxWavBytes)
      if (size > maxBytes) return no(AiAssistError.AudioTooLong)
      if (!service.accepts(mime)) return no(AiAssistError.AudioUnsupported)
      if (!service.speaks(spoken)) return no(AiAssistError.LanguageUnsupported)
      if (mime == AiAssistDictation.Wav && size <= AiAssistDictation.WavHeaderBytes) return no(AiAssistError.NoSpeech)
      audio = IncomingAudio(uri, mime, size, maxBytes)
    }
    // 9. il vocabolario tagliato al limite del servizio (Whisper: 224 gettoni)
    val budget = caps?.vocabularyTokens ?: AiAssistDictation.DefaultVocabularyTokens
    val vocabulary = AiAssistDictation.cutVocabulary(words, budget) { t ->
      runCatching { dh.transcriber.countTokens(t) }.getOrElse { AiAssistDictation.estimateTokens(t) }
    }
    val language = spoken.takeIf { it != AiAssistDictation.LanguageAuto }
    // 10. col solo testo il turno della pulizia si conosce gia': sta sotto i 24.000 caratteri, regole comprese
    if (text != null && AiAssistDictation.prompt(text, style, instruction, language, vocabulary, context).length > limits.maxInputChars) {
      return no(AiAssistError.TooLarge)
    }
    // 11. i sì
    consentRefusal(pkg, pageSent = false)?.let { return DictationCheck.Refused(it) }
    // 12. pronta, non occupata, non al limite
    val state = ready()
    if (!state.ready) return DictationCheck.Refused(AiAssistError(AiAssistError.NotReady, reason = state.reason?.let { AiAssistRedaction.reason(it) }))
    synchronized(lock) { admission(pkg) }?.let { return DictationCheck.Refused(it) }
    return DictationCheck.Ok(DictationPlan(style, instruction, language, vocabulary, context, text, audio))
  }

  /**
   * I passi di una dettatura: l'audio (ricevuto col cancello, entro [AiAssistLimits.dictateTransferMillis]), la
   * trascrizione (entro [AiAssistLimits.dictateTranscribeMillis]; la copia si cancella appena torna, e lo si conferma),
   * il testo grezzo, la pulizia (entro [AiAssistLimits.dictateCleanMillis]; se non riesce, torna il grezzo). Null: finita
   * con un testo (ripulito o grezzo); altrimenti l'errore, col passo in cui si e' fermata.
   */
  private suspend fun runDictation(s: Session, plan: DictationPlan, dh: AiAssistDictationHost, sink: SessionSink): AiAssistError? {
    val d = s.dictation!!
    val raw: String
    val audio = plan.audio
    if (audio != null) {
      phaseEvent(s, AiAssistDictation.PhaseReceiving)
      val received = when (val r = receiveAudio(s, audio, dh)) {
        is AudioReceive.Refused -> return r.error
        is AudioReceive.Ok -> r
      }
      dictationEvent(s, AiAssistWireEvent(0L, AiAssistProtocol.TYPE_AUDIO, state = AiAssistProtocol.AUDIO_RECEIVED, bytes = received.bytes))
      // Il silenzio non va al servizio: nessuna voce, e non costa niente.
      if (received.silent) return AiAssistError(AiAssistError.NoSpeech)
      phaseEvent(s, AiAssistDictation.PhaseTranscribing, spent = true)
      val transcript = try {
        withTimeoutOrNull(limits.dictateTranscribeMillis) {
          dh.transcriber.transcribe(
            AiAssistTranscription(
              requestId = s.id,
              caller = s.caller,
              audio = received.file,
              mime = audio.mime,
              bytes = received.bytes,
              language = plan.language,
              vocabulary = plan.vocabulary,
              hint = AiAssistDictation.hint(plan.vocabulary),
              timeoutMillis = limits.dictateTranscribeMillis,
            ),
          )
        }
      } finally {
        // La trascrizione e' tornata (o si e' fermata): la copia di PampAI se ne va subito, e PampAI lo conferma.
        confirmDeleted(s)
      }
      transcript ?: return AiAssistError(AiAssistError.Timeout)
      transcript.language?.trim()?.takeIf { AiAssistWriting.validLanguage(it) }?.let { tag -> synchronized(lock) { s.textLanguage = tag } }
      raw = AiAssistRedaction.scrub(transcript.text.trim())
      if (raw.isBlank()) return AiAssistError(AiAssistError.NoSpeech)
    } else {
      raw = plan.text!!
    }
    val language = synchronized(lock) { s.textLanguage } ?: plan.language
    val task = AiAssistTask(AiAssistTask.KindDictate, raw, plan.style, instruction = plan.instruction, textLanguage = language)
    synchronized(lock) {
      d.raw = raw
      s.task = task
    }
    // Il testo grezzo esce come evento suo, prima della pulizia.
    dictationEvent(s, AiAssistWireEvent(0L, AiAssistProtocol.TYPE_RAW, text = raw))
    phaseEvent(s, AiAssistDictation.PhaseCleaning, spent = true)
    val prompt = AiAssistDictation.prompt(raw, plan.style, plan.instruction, language, plan.vocabulary, plan.context)
    if (prompt.length > limits.maxInputChars) {
      synchronized(lock) { d.cleanOk = false; d.cleanError = AiAssistError(AiAssistError.TooLarge) }
      return null
    }
    val call = AiAssistCall(
      requestId = s.id,
      caller = s.caller,
      task = task,
      page = null,
      tools = AiAssistRequest.ToolsNone,
      language = s.language,
      timeoutMillis = limits.dictateCleanMillis,
      chat = null,
      history = AiAssistRequest.HistoryNone,
      prompt = prompt,
    )
    val error: AiAssistError? = try {
      if (withTimeoutOrNull(limits.dictateCleanMillis) { executor.execute(call, sink); true } == null) AiAssistError(AiAssistError.Timeout) else null
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      AiAssistError(e.error.code.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed)
    } catch (e: Throwable) {
      AiAssistError(AiAssistError.Failed)
    }
    synchronized(lock) {
      // Una risposta vuota (o di soli spazi) non e' una pulizia: torna il grezzo.
      val blank = !d.cleanedVisible
      d.cleanOk = error == null && !blank
      d.cleanError = if (d.cleanOk == true) null else error ?: AiAssistError(AiAssistError.Failed)
    }
    return null
  }

  /**
   * Il passo del trasferimento: apre l'indirizzo dell'app e lo legge **a pezzi** col cancello dell'audio (il tetto e il
   * peso durante la lettura, l'errore del tubo alla fine, l'intestazione o i primi byte, il picco), nella copia di PampAI.
   * Oltre [AiAssistLimits.dictateTransferMillis] chiude l'indirizzo: `timeout`. Un rifiuto toglie la copia.
   */
  private suspend fun receiveAudio(s: Session, audio: IncomingAudio, dh: AiAssistDictationHost): AudioReceive {
    val d = s.dictation!!
    val deadline = scope.launch {
      delay(limits.dictateTransferMillis)
      d.transferTimedOut = true
      closeIncoming(s)
    }
    try {
      val incoming = try {
        withContext(io) {
          val opened = dh.reader.open(audio.uri)
          val stopped = synchronized(lock) {
            if (s.finished || d.transferTimedOut) true else {
              s.incoming = opened
              false
            }
          }
          if (stopped) {
            runCatching { opened.close() }
            null
          } else opened
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        return AudioReceive.Refused(AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.AudioUnreadable))
      }
      if (incoming == null) return AudioReceive.Refused(AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.Cancelled))
      val temp = try {
        dh.temps.newTemp()
      } catch (e: java.io.IOException) {
        return AudioReceive.Refused(AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.AudioUnreadable))
      }
      val accepted = synchronized(lock) {
        if (s.finished || d.transferTimedOut) false else {
          d.audioTemp = temp
          d.hadAudio = true
          true
        }
      }
      if (!accepted) {
        runCatching { temp.delete() }
        return AudioReceive.Refused(AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.Cancelled))
      }
      val gate = AiAssistAudioGate(audio.mime, audio.size, audio.maxBytes)
      var failure: AiAssistError? = null
      try {
        temp.outputStream().use { out ->
          val buffer = ByteArray(AudioChunkBytes)
          while (true) {
            if (d.transferTimedOut) { failure = AiAssistError(AiAssistError.Timeout); break }
            if (synchronized(lock) { s.finished }) { failure = AiAssistError(AiAssistError.Cancelled); break }
            val read = try {
              withContext(io) { incoming.stream.read(buffer) }
            } catch (e: CancellationException) {
              throw e
            } catch (e: java.io.IOException) {
              failure = AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
              break
            }
            if (read < 0) break
            // Un flusso che non da' niente (fermo): si riprova fra poco, finche' il tempo del passo non scade.
            if (read == 0) { delay(ReadPauseMillis); continue }
            gate.update(buffer, read)?.let { failure = it }
            if (failure != null) break
            out.write(buffer, 0, read)
          }
        }
        if (failure == null) {
          try {
            incoming.checkError()
          } catch (e: java.io.IOException) {
            failure = AiAssistError(AiAssistError.AudioUnreadable)
          }
        }
        if (failure == null) failure = gate.finish()
      } catch (e: java.io.IOException) {
        failure = failure ?: AiAssistError(if (d.transferTimedOut) AiAssistError.Timeout else AiAssistError.AudioUnreadable)
      }
      failure?.let { error ->
        synchronized(lock) { purgeLocked(d) }
        return AudioReceive.Refused(error)
      }
      return AudioReceive.Ok(temp, gate.count, gate.silent)
    } finally {
      deadline.cancel()
      closeIncoming(s)
    }
  }

  /** Libera l'indirizzo fuori dal lucchetto, anche se la lettura è ancora bloccata. */
  private fun closeIncoming(s: Session) {
    val incoming = synchronized(lock) { s.incoming.also { s.incoming = null } }
    incoming?.let { runCatching { it.close() } }
  }

  /** Un passo nuovo: esce subito. [spent]: il servizio sta per essere chiamato. */
  private fun phaseEvent(s: Session, phase: String, spent: Boolean = false) {
    synchronized(lock) {
      if (s.finished) return
      val d = s.dictation ?: return
      d.phase = phase
      if (spent) d.spent = true
      s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_PHASE, state = phase, spent = if (spent) true else null)
    }
    flush(s, urgent = true)
  }

  /** Un evento della dettatura (l'audio, il grezzo): esce subito. */
  private fun dictationEvent(s: Session, event: AiAssistWireEvent) {
    synchronized(lock) {
      if (s.finished) return
      s.events += event.copy(seq = ++s.seq)
    }
    flush(s, urgent = true)
  }

  /** Toglie la copia dell'audio di PampAI e, se c'era, lo conferma all'app (`audio deleted`). */
  private fun confirmDeleted(s: Session) {
    val sent = synchronized(lock) {
      val d = s.dictation ?: return
      val before = d.deletedSent
      confirmDeletedLocked(s, d)
      !before && d.deletedSent
    }
    if (sent) flush(s, urgent = true)
  }

  /** Sotto [lock]: toglie la copia e, se c'era ed e' sparita, aggiunge la conferma (una volta). */
  private fun confirmDeletedLocked(s: Session, d: DictationState) {
    purgeLocked(d)
    if (d.hadAudio && d.audioTemp == null && !d.deletedSent && !s.finished) {
      d.deletedSent = true
      s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_AUDIO, state = AiAssistProtocol.AUDIO_DELETED)
    }
  }

  /** Sotto [lock]: la copia dell'audio se ne va. */
  private fun purgeLocked(d: DictationState) {
    val temp = d.audioTemp ?: return
    runCatching { temp.delete() }
    if (!temp.exists()) d.audioTemp = null
  }

  /**
   * Sotto [lock]: la fine di una dettatura. Senza errore `done` col ripulito (`outcome: clean`) o col grezzo
   * (`outcome: raw`, col `code` della pulizia fallita); con l'errore `failed` col passo, `accepted` e `spent`.
   */
  private fun dictationEnd(s: Session, d: DictationState, error: AiAssistError?): AiAssistWireEvent {
    if (error == null) {
      // Tagliata dal tetto della risposta mentre puliva: e' il ripulito.
      val clean = d.cleanOk ?: s.sent.isNotBlank()
      return AiAssistWireEvent(
        ++s.seq, AiAssistProtocol.TYPE_DONE,
        text = if (clean) s.sent.toString() else d.raw.orEmpty(),
        outcome = if (clean) AiAssistDictation.OutcomeClean else AiAssistDictation.OutcomeRaw,
        code = if (clean) null else (d.cleanError ?: AiAssistError(AiAssistError.Failed)).code,
        textLanguage = s.textLanguage,
      )
    }
    return AiAssistWireEvent(
      ++s.seq, AiAssistProtocol.TYPE_FAILED, code = error.code, retryAfterMillis = error.retryAfterMillis, reason = error.reason,
      needs = error.needs, phase = d.phase, accepted = true, spent = d.spent,
    )
  }

  /**
   * F8.64 · `dictate_status`: una dettatura dal suo identificativo, per riagganciarsi dopo una caduta o una finestra
   * ricreata. Se l'ospite la tiene, il passo e gli eventi dopo `after`; altrimenti la ricevuta senza contenuto (l'esito, il
   * testo non c'e' piu'); altrimenti «non la conosco» (mai presa: niente speso). Solo le dettature di chi chiede.
   */
  internal fun dictationStatus(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    prune()
    val pkg = caller.packageName
    if (policy.entryFor(pkg) == null || blocked(pkg)) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    val dh = dictationParts ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictate)))
    val opId = AiAssistDictationProtocol.opIdOf(request)?.takeIf { AiAssistDictation.validOpId(it) }
      ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val after = AiAssistProtocol.afterOf(request)
    val key = "$pkg|$opId"
    synchronized(lock) {
      val s = dictations[key]?.let { sessions[it] }
      val d = s?.dictation
      if (s != null && d != null) {
        return AiAssistDictationProtocol.liveStatus(s.id, opId, d.phase, s.finished, d.spent, s.events.filter { it.seq > after })
      }
      if (cancelledOps.containsKey(key)) return AiAssistDictationProtocol.receiptStatus(opId, accepted = false, finished = true, outcome = AiAssistError.Cancelled, spent = false)
    }
    val receipt = runCatching { dh.receipts.get(AiAssistDictation.receiptKey(pkg, opId)) }.getOrNull()
      ?: return AiAssistDictationProtocol.unknownStatus(opId)
    return AiAssistDictationProtocol.receiptStatus(opId, receipt.accepted, receipt.finished, receipt.outcome, receipt.spent)
  }

  /**
   * F8.64 · `dictate_cancel`: ferma una dettatura dell'app. Presa: si ferma (`accepted: true`; il servizio smette e la
   * copia dell'audio se ne va). Non ancora presa: l'ospite se lo ricorda, e la dettatura che arriva dopo con lo stesso
   * identificativo si rifiuta **prima di leggere** (`cancelled`, `accepted: false`).
   */
  internal fun cancelDictation(caller: AiAssistCaller, request: JsonObject?): JsonObject {
    prune()
    val pkg = caller.packageName
    if (policy.entryFor(pkg) == null || blocked(pkg)) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    val dh = dictationParts ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictate)))
    val opId = AiAssistDictationProtocol.opIdOf(request)?.takeIf { AiAssistDictation.validOpId(it) }
      ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val key = "$pkg|$opId"
    val receiptKey = AiAssistDictation.receiptKey(pkg, opId)
    fun live(): Session? = synchronized(lock) { dictations[key]?.let { sessions[it] } }
    live()?.let { s ->
      note("dictate_cancel: dopo l'accettazione")
      return AiAssistDictationProtocol.cancelResponse(stop(s, AiAssistError(AiAssistError.Cancelled)), accepted = true)
    }
    runCatching { dh.receipts.get(receiptKey) }.getOrNull()?.let { r ->
      return AiAssistDictationProtocol.cancelResponse(cancelled = false, accepted = r.accepted)
    }
    synchronized(lock) { cancelledOps[key] = clock() }
    runCatching { dh.receipts.put(AiAssistDictationReceipt(receiptKey, wallClock(), accepted = false, finished = true, outcome = AiAssistError.Cancelled)) }
    // Presa proprio adesso, fra i controlli e il lucchetto: si ferma anche lei.
    live()?.let { s -> return AiAssistDictationProtocol.cancelResponse(stop(s, AiAssistError(AiAssistError.Cancelled)), accepted = true) }
    note("dictate_cancel: prima dell'accettazione")
    return AiAssistDictationProtocol.cancelResponse(cancelled = true, accepted = false)
  }

  /** K-02: cosa uno strumento di scrittura del 5 non ha conservato. */
  private fun lostOf(s: Session): Set<String> {
    val task = s.task ?: return emptySet()
    if (!s.v5 || (task.kind != AiAssistTask.KindRewrite && task.kind != AiAssistTask.KindTranslate)) return emptySet()
    return AiAssistWriting.lost(task.text, s.sent.toString())
  }

  // ── dentro ────────────────────────────────────────────────────────────────────────────────────────────────

  private fun refusal(caller: AiAssistCaller, request: JsonObject?): AiAssistError? {
    val entry = policy.entryFor(caller.packageName) ?: return AiAssistError(AiAssistError.NotAuthorized)
    if (blocked(caller.packageName)) return AiAssistError(AiAssistError.NotAuthorized)
    // F8.63: un'app che vuole sempre `history` (la tastiera) non passa dalla strada della 3, che salva in «Dalle app».
    if (entry.requiresHistory) return AiAssistError(AiAssistError.Failed)
    val ask = AiAssistProtocol.askOf(request) ?: return AiAssistError(AiAssistError.Failed)
    // F8.63: un compito del 5 (translate) non esiste nella 3.
    if (ask.task.kind !in AiAssistTask.Kinds) return AiAssistError(AiAssistError.NeedsUpdate)
    val scope = AiAssistPolicy.scopeFor(ask.task.kind) ?: return AiAssistError(AiAssistError.NeedsUpdate)
    if (scope !in entry.scopes) return AiAssistError(AiAssistError.NotAuthorized)
    val style = ask.task.style
    when (ask.task.kind) {
      AiAssistTask.KindRewrite -> if (style != null && style !in AiAssistTask.RewriteStyles) return AiAssistError(AiAssistError.NeedsUpdate)
      AiAssistTask.KindSummarize -> if (style != null && style !in AiAssistTask.SummaryForms) return AiAssistError(AiAssistError.NeedsUpdate)
    }
    if (ask.tools !in AiAssistRequest.ClientTools) return AiAssistError(AiAssistError.NeedsUpdate)
    if (ask.task.text.isBlank()) return AiAssistError(AiAssistError.Failed)
    if (ask.task.text.length > limits.maxInputChars) return AiAssistError(AiAssistError.TooLarge)
    if (ask.pageSent) {
      if (AiAssistPolicy.ScopePage !in entry.scopes) return AiAssistError(AiAssistError.NotAuthorized)
      if (ask.page == null) return AiAssistError(AiAssistError.Failed)
    }
    consentRefusal(caller.packageName, ask.pageSent)?.let { return it }
    val state = ready()
    if (!state.ready) return AiAssistError(AiAssistError.NotReady, reason = state.reason?.let { AiAssistRedaction.reason(it) })
    return synchronized(lock) { admission(caller.packageName) }
  }

  /**
   * I si' dell'utente per una domanda: il blocco, poi quelli che mancano, insieme (la prima volta con la pagina e' un
   * foglio solo). Si leggono prima di `ready` e di nuovo sotto [lock], nell'ordine delle revoche.
   */
  private fun consentRefusal(packageName: String, pageSent: Boolean): AiAssistError? {
    if (blocked(packageName)) return AiAssistError(AiAssistError.NotAuthorized)
    val needs = LinkedHashSet<String>()
    if (consents.appConsent(packageName) != AiAssistConsentState.Allowed) needs += AiAssistError.NeedsApp
    if (pageSent && consents.pageConsent(packageName) != AiAssistConsentState.Allowed) needs += AiAssistError.NeedsPage
    return if (needs.isEmpty()) null else AiAssistError(AiAssistError.ConsentRequired, needs = needs)
  }

  /** L'utente ha detto no a quest'app (o l'ha bloccata). */
  private fun blocked(packageName: String): Boolean = needConsent(packageName, AiAssistError.NeedsApp) == AiAssistConsentState.Denied

  /** Quante insieme e quante al minuto. Sotto [lock]. */
  private fun admission(packageName: String): AiAssistError? {
    val running = sessions.values.filter { !it.finished }
    // R38 · P-32: le modifiche delle foto in corso contano nei posti delle domande (Allegato A § 4).
    val partsAll = parts.sumOf { runCatching { it.askLoad(null) }.getOrDefault(0) }
    val partsMine = parts.sumOf { runCatching { it.askLoad(packageName) }.getOrDefault(0) }
    if (running.size + partsAll >= limits.maxTotal || running.count { it.caller.packageName == packageName } + partsMine >= limits.maxPerApp) {
      return AiAssistError(AiAssistError.Busy, retryAfterMillis = 2_000L)
    }
    val now = clock()
    val window = starts[packageName]
    if (window != null) {
      while (window.isNotEmpty() && now - window.peekFirst() >= 60_000L) window.pollFirst()
      if (window.size >= limits.startsPerMinute) return AiAssistError(AiAssistError.LimitReached, retryAfterMillis = 60_000L - (now - window.peekFirst()))
    }
    return null
  }

  private fun prune() {
    val now = clock()
    synchronized(lock) {
      sessions.values.removeAll { it.finished && now - it.finishedAt > limits.keepMillis }
      pruneSent()
      // F8.64: le dettature che l'ospite non tiene piu' (resta la ricevuta), e gli annullamenti di prima dei 10 minuti.
      dictations.values.removeAll { it !in sessions }
      val ops = cancelledOps.values.iterator()
      while (ops.hasNext()) if (now - ops.next() > limits.sendIdMillis) ops.remove()
    }
  }

  private fun stopAll(packageName: String, error: AiAssistError, which: (Session) -> Boolean) {
    val list = synchronized(lock) { sessions.values.filter { it.caller.packageName == packageName && !it.finished && which(it) } }
    list.forEach { stop(it, error) }
  }

  /**
   * F8.123 · Sotto [lock]: il cane da guardia del tempo massimo, che scade fra [millis] (la scadenza si ricorda, per
   * fermarla durante una conferma e farla ripartire col tempo rimasto).
   */
  private fun startWatchdogLocked(s: Session, millis: Long) {
    s.deadline = clock() + millis
    s.watchdog = scope.launch {
      delay(millis)
      stop(s, AiAssistError(AiAssistError.Timeout))
    }
  }

  /**
   * F8.123 (M-15) · Una domanda non fidata ha provato a fare quello che non puo' (un'azione, una conferma, uno strumento
   * fuori dall'app che chiede): si ferma con `failed`. Nel registro solo il motivo, mai il testo.
   */
  private fun untrustedStop(s: Session, what: String) {
    note("domanda non fidata fermata: $what")
    stop(s, AiAssistError(AiAssistError.Failed))
  }

  /** Chiude [s] con [error] subito, poi ferma l'esecutore. Vero se era ancora aperta. */
  private fun stop(s: Session, error: AiAssistError): Boolean {
    val closed = finish(s, error)
    s.job?.cancel()
    return closed
  }

  /** La fine: il testo trattenuto esce, poi `done` (col testo intero mandato) o `failed`. Una volta sola. */
  private fun finish(s: Session, error: AiAssistError?): Boolean {
    val entry: AiAssistHistoryEntry?
    var receipt: AiAssistDictationReceipt? = null
    synchronized(lock) {
      if (s.finished) return false
      // Fermata o tagliata dal tetto, l'ultima parola puo' essere mezza chiave: esce nascosta (R3-S1).
      val rest = s.stream.drain(complete = error == null && !s.overflow)
      if (rest.isNotEmpty()) appendText(s, rest)
      val d = s.dictation
      if (d != null) {
        // F8.64: la copia dell'audio di PampAI se ne va prima della fine, e la fine arriva dopo la conferma.
        confirmDeletedLocked(s, d)
        val end = dictationEnd(s, d, error)
        s.events += end
        receipt = AiAssistDictationReceipt(
          d.receiptKey, wallClock(), accepted = true, finished = true,
          outcome = if (end.type == AiAssistProtocol.TYPE_DONE) end.outcome else end.code, spent = d.spent,
        )
      } else s.events += if (error == null) {
        // F8.63: nel 5 anche la lingua del testo e, per la scrittura, cosa non e' arrivato intatto.
        AiAssistWireEvent(
          ++s.seq, AiAssistProtocol.TYPE_DONE, text = s.sent.toString(),
          textLanguage = s.textLanguage.takeIf { s.v5 }, lost = lostOf(s),
        )
      } else {
        AiAssistWireEvent(
          ++s.seq, AiAssistProtocol.TYPE_FAILED, code = error.code, retryAfterMillis = error.retryAfterMillis, reason = error.reason,
          needs = error.needs, maxBytes = error.maxBytes, pageLimit = error.pages,
        )
      }
      s.finished = true
      s.finishedAt = clock()
      // F9.13: le domande dei file non diventano anche voci singole di «Dalle app»: stanno nella loro chat.
      // F8.63: e una domanda del 5 mai: con `none` non resta niente (anche in errore), con `full` sta nella sua chat.
      entry = if (history != null && s.chatId == null && !s.v5) historyEntry(s, error) else null
    }
    closeIncoming(s)
    s.watchdog?.cancel()
    s.confirmWatch?.cancel()
    flush(s, urgent = true)
    entry?.let { e -> runCatching { history?.record(e) } }
    receipt?.let { r -> runCatching { dictation?.receipts?.put(r) } }
    if (s.chatId != null) {
      if (s.textChat) recordTextChat(s, error) else recordChat(s, error)
      note("domanda di una chat finita: ${error?.code ?: AiAssistHistoryEntry.OutcomeDone}")
    }
    return true
  }

  /**
   * Sotto [lock]: la voce della chat «Dalle app» (F9.1c). La domanda, o il testo da riscrivere o riassumere, **intero**;
   * della pagina titolo e indirizzo, se concesso; la risposta intera, com'e' arrivata all'app; le ricevute.
   */
  private fun historyEntry(s: Session, error: AiAssistError?): AiAssistHistoryEntry {
    val task = s.task ?: AiAssistTask(AiAssistTask.KindAnswer, "")
    val text = task.text.trim()
    val question = text
    val receipts = s.events.filter { it.type == AiAssistProtocol.TYPE_RECEIPT && it.line != null }
      .map { AiAssistReceipt(it.line!!, it.app, it.outcome ?: AiAssistReceipt.OutcomeDone) }
    return AiAssistHistoryEntry(
      requestId = s.id,
      app = s.caller.packageName,
      appName = s.caller.label,
      atMillis = wallClock(),
      kind = task.kind,
      style = task.style,
      question = AiAssistRedaction.scrub(question),
      inputChars = text.length,
      pageTitle = s.pageTitle?.let { AiAssistRedaction.scrub(it) },
      answer = s.sent.toString(),
      receipts = receipts,
      outcome = error?.code ?: AiAssistHistoryEntry.OutcomeDone,
      pageAddress = s.pageAddress,
      origin = s.origin,
      untrusted = s.untrusted,
    )
  }

  /** Sotto [lock]: un pezzo di testo gia' ripulito, unito all'ultimo evento di testo se non e' ancora partito. */
  private fun appendText(s: Session, text: String) {
    s.sent.append(text)
    val last = s.events.lastOrNull()
    if (last != null && last.type == AiAssistProtocol.TYPE_TEXT && last.seq > s.delivered) {
      s.events[s.events.size - 1] = last.copy(delta = (last.delta ?: "") + text)
    } else {
      s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_TEXT, delta = text)
    }
  }

  /** Un invio alla volta per domanda, al massimo ogni [AiAssistLimits.flushMillis]; la fine parte subito. */
  private fun flush(s: Session, urgent: Boolean) {
    synchronized(lock) {
      if (urgent) { s.urgent = true; s.wake.trySend(Unit) }
      if (s.flushing) return
      s.flushing = true
    }
    scope.launch {
      while (true) {
        val wait = synchronized(lock) { if (s.urgent) 0L else (s.lastFlush + limits.flushMillis - clock()).coerceAtLeast(0L) }
        if (wait > 0) {
          // Si aspetta il proprio turno, ma la fine sveglia subito.
          withTimeoutOrNull(wait) { s.wake.receive() }
          continue
        }
        val batch: List<AiAssistWireEvent>
        val listener: AiAssistListener?
        synchronized(lock) {
          batch = s.events.filter { it.seq > s.delivered }
          if (batch.isNotEmpty()) s.delivered = batch.last().seq
          s.lastFlush = clock()
          s.urgent = false
          listener = s.listener
        }
        if (batch.isNotEmpty() && listener != null) {
          val delivered = runCatching { listener.deliver(AiAssistProtocol.batch(s.id, batch)) }.getOrDefault(false)
          if (!delivered) {
            synchronized(lock) { if (s.listener === listener) s.listener = null }
            // F9.13: una domanda di una chat continua anche senza l'app (§ 2.6); la si ritrova con assist_poll.
            // F8.64: anche una dettatura, che si ritrova con dictate_status.
            if (s.chatId == null && s.dictation == null) stop(s, AiAssistError(AiAssistError.Cancelled))
          }
        }
        var closing: AiAssistListener? = null
        val idle = synchronized(lock) {
          if ((s.events.lastOrNull()?.seq ?: 0L) > s.delivered) return@synchronized false
          s.flushing = false
          // Finita e tutta mandata: il canale e il gettone si lasciano.
          if (s.finished) { closing = s.listener; s.listener = null; s.token = null }
          true
        }
        if (idle) { closing?.let { runCatching { it.closed() } }; return@launch }
      }
    }
  }

  /** Quello che l'esecutore scrive, filtrato: niente dopo la fine, testo a parole intere, il tetto della risposta. */
  private inner class SessionSink(private val s: Session) : AiAssistSink {
    /**
     * R4: la riga scritta a mano non esce mai. Se ne legge l'ambito e l'azione e si manda la frase fissa
     * ([AiStatusPhrases.fromLine]); se non parla di uno strumento e non c'e' un'app, e' una frase del ragionamento.
     */
    @Deprecated("Dalla R4 le righe di stato sono fisse: thinking(riassunto) o tool(nome, app)")
    override fun status(line: String, app: String?) {
      // F8.123: in una domanda non fidata, nessuna app che non sia quella che chiede.
      if (s.untrusted && app != null && app != s.caller.packageName) { untrustedStop(s, "strumento di un'altra app"); return }
      val pkg = app?.takeIf { PackageName.matches(it) }
      val phrase = AiStatusPhrases.fromLine(line.replace('\n', ' '), s.language, hasApp = pkg != null, seed = s.id.hashCode(), appName = pkg?.let { knownAppName(it) })
      if (phrase.kind == AiStatusPhrases.KindThinking) thinking(null) else statusEvent(phrase.line, pkg, phrase.kind, phrase.icon, null, null, repeatIsSame = true)
    }

    /**
     * La frase del ragionamento: la stessa finche' PampAI continua a pensare (le chiamate di fila aggiornano solo il
     * riassunto), un'altra a ogni ragionamento nuovo, a giro dalla prima di questa domanda.
     */
    override fun thinking(summary: String?) {
      val thought = AiAssistRedaction.thought(summary)
      val line = synchronized(lock) {
        if (s.finished) return
        // Una frase sola per ragionamento (scelta di Alessio): si sceglie quando comincia e resta.
        if (s.lastKind != AiStatusPhrases.KindThinking || s.thinkingIndex < 0) {
          s.thinkingIndex = if (s.thinkingIndex < 0) AiStatusPhrases.firstThinking(s.id.hashCode()) else AiStatusPhrases.nextThinking(s.thinkingIndex)
        }
        AiStatusPhrases.thinking(s.thinkingIndex, s.language)
      }
      statusEvent(line, null, AiStatusPhrases.KindThinking, AiStatusPhrases.IconThinking, thought?.text, thought?.title)
    }

    override fun tool(name: String, app: String?, appName: String?) {
      // F8.123 (M-15): in una domanda non fidata ogni strumento e' dell'app che chiede, o un passo fisso dell'engine (la
      // pagina, scrivere, il file…). Uno di un'altra app, uno di PampAI detto senza app, la ricerca degli strumenti: stop.
      if (s.untrusted && (if (app != null) app != s.caller.packageName else name !in UntrustedSteps)) {
        untrustedStop(s, "strumento fuori dall'app che chiede")
        return
      }
      // R38 · P-35 § 1 (H3, V3-6): gli strumenti web di testo libero alzano subito il bit monotono `touched`.
      if (name in AiAssistToolRules.TouchingWebTools) markTouched()
      val pkg = app?.takeIf { PackageName.matches(it) }
      val label = AiAssistRedaction.appName(appName) ?: pkg?.let { knownAppName(it) }
      val phrase = AiStatusPhrases.tool(name, s.language, hasApp = pkg != null, appName = label)
      statusEvent(phrase.line, pkg, phrase.kind, phrase.icon, null, null)
    }

    /**
     * Una riga di stato, che e' anche un passo della sequenza dell'app (`AiAssistProgress.steps`). Se l'ultima riga non e'
     * ancora partita e questa la **continua** (lo stesso ragionamento, col riassunto che cresce: `AiStatusStep.continues`)
     * ne prende il posto, con lo stesso numero: un riassunto che si aggiorna a ogni pezzo arriva al piu' ogni 50 ms. Un
     * passo nuovo invece si aggiunge sempre, anche se l'ultimo non e' partito: la sequenza non perde uno strumento.
     *
     * R5 C3 (W3 Sol 5): due chiamate di [tool] uguali sono due azioni e due passi. Con [repeatIsSame] (la riga scritta a
     * mano della strada di prima, [status]) una riga uguale all'ultima e' la stessa riga che resta, non un passo nuovo.
     */
    private fun statusEvent(line: String, app: String?, kind: String, icon: String, thought: String?, title: String?, repeatIsSame: Boolean = false) {
      synchronized(lock) {
        if (s.finished) return
        val event = AiAssistWireEvent(0L, AiAssistProtocol.TYPE_STATUS, line = line.take(MaxLineChars), app = app, kind = kind, icon = icon, thought = thought, title = title)
        val last = s.events.lastOrNull()
        if (repeatIsSame && last != null && last.type == AiAssistProtocol.TYPE_STATUS && last.step() == event.step()) return
        if (last != null && last.type == AiAssistProtocol.TYPE_STATUS && last.seq > s.delivered && AiStatusStep.continues(last.step(), event.step())) {
          val keep = if (thought == null && title == null) event.copy(thought = last.thought, title = last.title) else event
          s.events[s.events.size - 1] = keep.copy(seq = last.seq)
        } else {
          s.events += event.copy(seq = ++s.seq)
        }
        s.lastKind = kind
      }
      flush(s, urgent = false)
    }

    override fun text(delta: String) {
      if (delta.isEmpty()) return
      var overflow = false
      synchronized(lock) {
        if (s.finished) return
        val room = limits.maxOutputChars - s.sent.length - s.stream.pending
        val piece = if (delta.length > room) { overflow = true; delta.take(room.coerceAtLeast(0)) } else delta
        // F8.64: per la pulizia di una dettatura, se e' arrivato testo vero (non solo spazi).
        s.dictation?.let { d -> if (piece.any { !it.isWhitespace() }) d.cleanedVisible = true }
        val ready = s.stream.push(piece)
        if (ready.isNotEmpty()) appendText(s, ready)
        if (overflow) s.overflow = true
      }
      if (overflow) {
        finish(s, null)
        s.job?.cancel()
      } else {
        flush(s, urgent = false)
      }
    }

    /** F8.63 (K-02): la lingua rilevata, solo se e' un BCP-47; esce con la fine. */
    override fun textLanguage(tag: String) {
      val clean = tag.trim()
      if (!AiAssistWriting.validLanguage(clean)) return
      synchronized(lock) { if (!s.finished) s.textLanguage = clean }
    }

    /**
     * F8.123 (P-02 d): l'attesa del sì. Concessa solo a una domanda fidata del 3 con gli strumenti: il cane da guardia si
     * ferma col tempo rimasto, parte quello dell'attesa, l'app riceve `confirm waiting`. Attese annidate contano una
     * volta. Una domanda non fidata che chiede una conferma si ferma.
     *
     * F8.123b: [AiAssistLimits.confirmMillis] e' il tetto di **tutte** le attese della domanda insieme: ogni attesa
     * consuma il suo, e a tetto finito non se ne concedono altre (falso). Gli eventi `confirm` portano il tempo di lavoro e
     * l'attesa che restano, cosi' il cliente rifa' la sua guardia anche se ne riceve piu' d'uno insieme.
     */
    override fun awaitingConfirmation(): Boolean {
      var trip = false
      val ok = synchronized(lock) {
        when {
          s.finished -> false
          s.untrusted -> { trip = true; false }
          s.tools == AiAssistRequest.ToolsNone || s.tools == AiAssistRequest.ToolsKeyboard || s.deadline == null -> false
          s.confirming == 0 && (s.pauseLeft ?: limits.confirmMillis) <= 0L -> false
          else -> {
            if (s.confirming++ == 0) {
              val left = s.pauseLeft ?: limits.confirmMillis
              s.pauseLeft = left
              s.pauseStart = clock()
              s.remaining = (s.deadline!! - s.pauseStart).coerceAtLeast(0L)
              s.watchdog?.cancel()
              s.confirmWatch = scope.launch {
                delay(left)
                stop(s, AiAssistError(AiAssistError.Timeout))
              }
              s.events += AiAssistWireEvent(
                ++s.seq, AiAssistProtocol.TYPE_CONFIRM, state = AiAssistProtocol.CONFIRM_WAITING,
                remainingMillis = s.remaining, pauseMillis = left,
              )
            }
            true
          }
        }
      }
      if (trip) untrustedStop(s, "conferma chiesta")
      if (ok) flush(s, urgent = true)
      return ok
    }

    /** F8.123: l'attesa finita: il tempo massimo riparte da dove si era fermato, e l'app riceve `confirm done`. */
    override fun confirmationDone() {
      var expired = false
      synchronized(lock) {
        if (s.confirming == 0) return
        if (--s.confirming > 0) return
        s.confirmWatch?.cancel()
        s.confirmWatch = null
        val left = (s.pauseLeft ?: limits.confirmMillis) - (clock() - s.pauseStart)
        s.pauseLeft = left.coerceAtLeast(0L)
        if (s.finished) return
        // F8.123c: l'attesa ha consumato il tetto (anche se il timer non ha ancora chiuso, nello stesso istante): la
        // domanda finisce con `timeout` e il tempo non riparte.
        if (left <= 0L) {
          expired = true
        } else {
          startWatchdogLocked(s, s.remaining)
          s.events += AiAssistWireEvent(
            ++s.seq, AiAssistProtocol.TYPE_CONFIRM, state = AiAssistProtocol.CONFIRM_DONE,
            remainingMillis = s.remaining, pauseMillis = s.pauseLeft,
          )
        }
      }
      if (expired) { stop(s, AiAssistError(AiAssistError.Timeout)); return }
      flush(s, urgent = true)
    }

    override fun receipt(receipt: AiAssistReceipt) {
      // F8.123 (M-15): una ricevuta e' un'azione fatta o tentata: in una domanda non fidata non ce ne sono. Non esce.
      if (s.untrusted) { untrustedStop(s, "ricevuta di un'azione"); return }
      val clean = AiAssistRedaction.scrub(receipt.line.replace('\n', ' ').trim()).take(MaxLineChars)
      if (clean.isEmpty()) return
      val outcome = receipt.outcome.takeIf { it in Outcomes } ?: AiAssistReceipt.OutcomeUncertain
      synchronized(lock) {
        if (s.finished) return
        s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_RECEIPT, line = clean, app = receipt.app?.takeIf { PackageName.matches(it) }, outcome = outcome)
      }
      flush(s, urgent = false)
    }

    override fun images(batch: AiAssistImageBatch) {
      if (s.untrusted) { untrustedStop(s, "immagini in domanda non fidata"); return }
      synchronized(lock) {
        if (s.finished) return
        s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_IMAGES, imageBatch = batch)
      }
      flush(s, urgent = true)
    }

    override fun editStarted(started: AiAssistImageEditStarted) {
      if (s.untrusted) { untrustedStop(s, "modifica in domanda non fidata"); return }
      val clean = started.copy(instruction = AiAssistRedaction.scrub(AiAssistImageEdit.cleanInstruction(started.instruction)))
      synchronized(lock) {
        if (s.finished) return
        s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_EDIT_STARTED, editStarted = clean)
      }
      flush(s, urgent = true)
    }

    override fun markTouched() {
      val chatId = synchronized(lock) {
        s.touched = true
        s.chatId
      }
      if (chatId != null) markChatTouched(chatId)
    }

    override val touched: Boolean get() = synchronized(lock) { s.touched }
  }

  internal class Session(val id: String, val caller: AiAssistCaller, val hasPage: Boolean, @Volatile var listener: AiAssistListener?) {
    val events = ArrayList<AiAssistWireEvent>()
    val stream = AiAssistRedaction.Stream()
    val sent = StringBuilder()
    var seq = 0L
    var delivered = 0L
    var finished = false
    var finishedAt = 0L
    var overflow = false
    var flushing = false
    var urgent = false
    var lastFlush = Long.MIN_VALUE / 2
    val wake = Channel<Unit>(Channel.CONFLATED)
    @Volatile var job: Job? = null
    @Volatile var watchdog: Job? = null

    /** Per la cronologia: il compito, l'origine e i riferimenti della pagina concessa. */
    var task: AiAssistTask? = null
    var pageTitle: String? = null
    var pageAddress: String? = null
    var origin: String = AiAssistOrigin.Foreground

    /** Il gettone che il provider da' all'app (un `Binder`): vive quanto la domanda. */
    @Volatile var token: Any? = null

    /** R4: la lingua delle frasi fisse, quella della domanda (F8.86: prima di leggerla, quella del telefono). */
    var language: String = FluidLanguage.current.tag

    /** R4: la frase del ragionamento in corso (-1: nessuna ancora) e il tipo dell'ultima riga di stato. Sotto il lucchetto. */
    var thinkingIndex: Int = -1
    var lastKind: String? = null

    /** F9.13: la chat della domanda (null per una domanda della 3), e se e' nata con questa domanda. */
    @Volatile var chatId: String? = null
    @Volatile var newChat: Boolean = false

    /** F9.13: il file e' salvato e la chat e' pronta; l'esecutore e' partito (allora la chat ricorda la domanda). */
    @Volatile var committed: Boolean = false
    @Volatile var executorStarted: Boolean = false

    /** F9.13: l'indirizzo che si sta leggendo, il temporaneo, e il tempo della lettura scaduto. */
    @Volatile var incoming: AiAssistIncoming? = null
    @Volatile var temp: java.io.File? = null
    @Volatile var receiveTimedOut: Boolean = false

    /** F8.63: una domanda del 5 (mai in «Dalle app»); una domanda di una chat di testo; la lingua del testo. */
    @Volatile var v5: Boolean = false
    @Volatile var textChat: Boolean = false
    @Volatile var textLanguage: String? = null

    /** F8.64: lo stato di una dettatura (null per una domanda). */
    @Volatile var dictation: DictationState? = null

    /** F8.123: gli strumenti concessi all'esecutore (nel 3), e se la domanda e' non fidata (M-15). */
    @Volatile var tools: String = AiAssistRequest.ToolsNone
    @Volatile var untrusted: Boolean = false

    /** R38 · P-35: bit monotono «toccata», `sendId` dell'invio e modifica gia' avviata in questa domanda (R-6). */
    @Volatile var touched: Boolean = false
    @Volatile var sendId: String? = null
    var startedEditOpId: String? = null

    /**
     * F8.123 (P-02 d), sotto il lucchetto: la scadenza del tempo massimo (null: nessun cane da guardia che si possa
     * fermare), il tempo rimasto durante un'attesa del sì, quante attese sono aperte e il tetto dell'attesa.
     */
    var deadline: Long? = null
    var remaining: Long = 0L
    var confirming: Int = 0

    /** F8.123b, sotto il lucchetto: l'attesa del sì che resta alla domanda (null: tutta) e quando e' cominciata l'ultima. */
    var pauseLeft: Long? = null
    var pauseStart: Long = 0L
    @Volatile var confirmWatch: Job? = null
  }

  /**
   * F8.64 · Una dettatura in corso: il passo, se il servizio e' stato chiamato, il testo grezzo, com'e' andata la pulizia,
   * la copia dell'audio di PampAI (e se c'e' stata, e se la sua cancellazione e' stata confermata). Sotto il lucchetto.
   */
  internal class DictationState(val opId: String, val key: String, val receiptKey: String) {
    @Volatile var phase: String = AiAssistDictation.PhaseAccepted
    @Volatile var spent: Boolean = false
    @Volatile var raw: String? = null
    @Volatile var cleanOk: Boolean? = null
    @Volatile var cleanError: AiAssistError? = null
    @Volatile var audioTemp: java.io.File? = null
    @Volatile var hadAudio: Boolean = false
    @Volatile var deletedSent: Boolean = false
    @Volatile var transferTimedOut: Boolean = false

    /** La pulizia ha scritto qualcosa che non e' solo spazi. */
    @Volatile var cleanedVisible: Boolean = false
  }

  /** Il nome di un'app Pampa per «Uso …», quando l'esecutore non lo passa: la tabella di [policy], PampAI e Fluidify. */
  private fun knownAppName(packageName: String): String? {
    val base = AiAssistPolicy.DEV_SUFFIXES.firstNotNullOfOrNull { s -> packageName.takeIf { it.endsWith(s) }?.removeSuffix(s) } ?: packageName
    return (policy.apps[base] ?: AiAssistPolicy.DEFAULT[base])?.name ?: ExtraAppNames[base]
  }

  private companion object {
    /** R38 · P-31a · I metodi dell'ospite e della memoria: un pezzo non li puo' prendere. */
    val CoreMethods: Set<String> = setOf(
      AiAssistProtocol.METHOD_NEGOTIATE, AiAssistProtocol.METHOD_SCOPE, AiAssistProtocol.METHOD_ASK, AiAssistProtocol.METHOD_POLL,
      AiAssistProtocol.METHOD_CANCEL, AiAssistProtocol.METHOD_CHAT, AiAssistProtocol.METHOD_IMPORT, AiAssistProtocol.METHOD_DICTATE,
      AiAssistProtocol.METHOD_DICTATE_STATUS, AiAssistProtocol.METHOD_DICTATE_CANCEL, AiAssistProtocol.METHOD_RESULT_RELEASE,
    ) + dev.antigravity.fluidengine.ai.memory.AiMemoryProtocol.Methods
    const val MaxLineChars = 160
    const val DayMillis = 24L * 60L * 60L * 1000L

    /** F8.64: oltre la somma dei tre passi della dettatura, la rete di sicurezza aspetta ancora 5 s. */
    const val DictationSlackMillis = 5_000L

    /** F8.64: i pezzi dell'audio letti uno alla volta (ognuno e' un punto in cui fermarsi). */
    const val AudioChunkBytes = 64 * 1024

    /** F8.64: un flusso fermo (0 byte) si riprova dopo 10 ms, finche' il passo del trasferimento non scade. */
    const val ReadPauseMillis = 10L
    val PackageName = Regex("[A-Za-z0-9_.]{1,128}")

    /** Le app Pampa che forniscono strumenti ma non chiedono a PampAI (fuori dalla tabella delle domande). */
    val ExtraAppNames = mapOf("dev.pampa.pampai" to "PampAI", "dev.pampa.fluidify" to "Fluidify")
    val Outcomes = setOf(AiAssistReceipt.OutcomeDone, AiAssistReceipt.OutcomeUncertain, AiAssistReceipt.OutcomeFailed)

    /** F8.123: i passi fissi dell'engine che una domanda non fidata puo' dire senza app (non la ricerca degli strumenti). */
    val UntrustedSteps = setOf(
      AiStatusPhrases.StepPage, AiStatusPhrases.StepSummarize, AiStatusPhrases.StepRewrite, AiStatusPhrases.StepWrite,
      AiStatusPhrases.StepDeep, AiStatusPhrases.StepFile, AiStatusPhrases.StepFilePhoto, AiStatusPhrases.StepFileText,
      AiStatusPhrases.StepQueued,
    )
  }
}
