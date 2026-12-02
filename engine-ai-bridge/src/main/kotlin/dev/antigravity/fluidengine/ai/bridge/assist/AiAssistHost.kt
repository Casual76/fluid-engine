package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.ReadyState
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import java.util.ArrayDeque
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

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
) {
  private val lock = Any()
  private val sessions = LinkedHashMap<String, Session>()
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

  init {
    // All'avvio di PampAI si puliscono le chat in attesa e i temporanei rimasti, e si tolgono le copie scadute (§ 8.1).
    // F8.63: anche le chat di testo mai partite.
    if (files != null || texts != null) runCatching { sweepFiles(startup = true) }
  }

  // ── per PampAI (le impostazioni) ──────────────────────────────────────────────────────────────────────────

  /**
   * Il sì per usare PampAI da un'app (F9.1b). Il «no» ([AiAssistConsentState.Denied]) e' anche il blocco: da subito
   * `not_authorized`, e le sue domande in corso si fermano.
   */
  fun setAppConsent(packageName: String, consent: AiAssistConsentState) {
    // Sotto il lucchetto delle domande (R3-S1): una domanda che sta entrando vede gia' il no, o e' gia' registrata e la
    // ferma [stopAll] qui sotto.
    synchronized(lock) { consents.setAppConsent(packageName, consent) }
    if (consent == AiAssistConsentState.Denied) stopAll(packageName, AiAssistError(AiAssistError.NotAuthorized)) { true }
  }

  /** Blocca (il «no» di [setAppConsent]) o sblocca (il sì) un'app. */
  fun setBlocked(packageName: String, blocked: Boolean) =
    setAppConsent(packageName, if (blocked) AiAssistConsentState.Denied else AiAssistConsentState.Allowed)

  /** Il sì per la pagina di un'app. Toglierlo ferma le sue domande in corso che hanno una pagina. */
  fun setPageConsent(packageName: String, consent: AiAssistConsentState) {
    synchronized(lock) { consents.setPageConsent(packageName, consent) }
    if (consent != AiAssistConsentState.Allowed) stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired)) { it.hasPage }
  }

  /**
   * F9.13: il sì per i file di un'app («Può mandare i file»). Toglierlo ferma le sue domande con un file in corso e
   * blocca le domande **dall'app** nelle chat che ci sono (`consent_required`, `needs: ["file"]`). In PampAI la persona
   * continua come vuole.
   */
  fun setFileConsent(packageName: String, consent: AiAssistConsentState) {
    synchronized(lock) { consents.setFileConsent(packageName, consent) }
    if (consent != AiAssistConsentState.Allowed) {
      // F8.63: le chat di testo non hanno file: il sì per i file non le tocca.
      stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsFile))) { it.chatId != null && !it.textChat }
    }
  }

  /** Dimentica un'app: tutte le scelte tornano «da chiedere»; le sue domande in corso si fermano. */
  fun forget(packageName: String) {
    synchronized(lock) { consents.forget(packageName) }
    stopAll(packageName, AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp))) { true }
  }

  /** Le domande in corso di [packageName]. */
  fun inFlight(packageName: String): Int = synchronized(lock) { sessions.values.count { it.caller.packageName == packageName && !it.finished } }

  /** Le domande che l'ospite tiene ancora: in corso, o finite da meno di `keepMillis` (per `assist_poll`). Per le prove. */
  internal fun retained(): Int = synchronized(lock) { sessions.size }

  /** Ferma tutte le domande in corso (PampAI chiude, l'utente spegne l'assistenza). */
  fun cancelAll() {
    val all = synchronized(lock) { sessions.values.filter { !it.finished } }
    all.forEach { stop(it, AiAssistError(AiAssistError.Cancelled)) }
  }

  // ── per il provider ───────────────────────────────────────────────────────────────────────────────────────

  internal fun negotiate(request: JsonObject?): JsonObject = AiAssistProtocol.negotiate(request, files = files != null, history = texts != null)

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
    return AiAssistProtocol.scopeResponse(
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
    )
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
    // F8.63: una domanda con `history` segue la strada del 5.
    parsed?.takeIf { it.v5 }?.let { return askV5(caller, it, listener) }
    // F9.13: una domanda con una chat o un file segue la strada della 4.
    parsed?.takeIf { it.v4 }?.let { return askChat(caller, it, listener) }
    refusal(caller, request)?.let { return AskOutcome(AiAssistProtocol.errorResponse(it), null) }
    val ask = AiAssistProtocol.askOf(request)!!
    val entry = policy.entryFor(caller.packageName)!!
    val writing = ask.task.kind != AiAssistTask.KindAnswer
    val tools = when {
      writing || AiAssistPolicy.ScopeTools !in entry.scopes -> AiAssistRequest.ToolsNone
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
        it.language = ask.language
        sessions[id] = it
      }
    }
    val call = AiAssistCall(id, caller, ask.task, ask.page, tools, ask.language, timeout)
    session.watchdog = scope.launch {
      delay(timeout)
      stop(session, AiAssistError(AiAssistError.Timeout))
    }
    // Il lavoro parte solo dopo aver avuto il suo Job: una revoca arrivata prima lo trova e lo ferma (R3-S1).
    session.job = scope.launch(start = CoroutineStart.LAZY) {
      val sink = SessionSink(session)
      val error: AiAssistError? = try {
        executor.execute(call, sink)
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
    synchronized(lock) { s.listener = null }
    if (s.chatId != null) { note("chiamante sparito: la chat continua"); return }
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
    return AiAssistProtocol.chatResponse(
      AiAssistChatInfo(
        exists = true,
        text = fresh.text,
        filePresent = fresh.file != null,
        fileUntilMillis = fresh.file?.untilMillis,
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

  private fun expireIfDue(f: AiAssistFileHost, record: AiAssistChatRecord): AiAssistChatRecord {
    val file = record.file ?: return record
    val now = wallClock()
    if (now < file.untilMillis) return record
    runCatching { f.storage.delete(file.path) }
    val expired = record.copy(file = null, fileRemovedAtMillis = now)
    f.chats.put(expired)
    note("copia scaduta tolta")
    return expired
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
    class Ok(val chatId: String?, val file: IncomingFile?) : ChatCheck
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
        it.chatId = chatId
        it.newChat = plan.chatId == null
        sessions[id] = it
        if (sendKey != null) sent[sendKey] = Sent(id, chatId, clock())
      }
    } ?: return resend(sendKey!!, listener) ?: refuse(AiAssistError(AiAssistError.Failed))
    if (session.newChat) {
      // La chat nasce **in attesa**: non si vede e non si riprende finche' il file non e' salvato (§ 8.1).
      val file = plan.file!!
      f.chats.put(AiAssistChatRecord(chatId, caller.packageName, ready = false, createdAtMillis = wallClock(), fileName = AiAssistFileNames.clean(file.name), fileType = file.type))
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
    return ChatCheck.Ok(record?.chatId, incoming)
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
      val incoming = plan.file
      if (incoming != null) {
        sink.tool(stepFor(incoming))
        when (val r = receive(s, incoming, f)) {
          is AiAssistGateResult.Refused -> return@withChat r.error
          is AiAssistGateResult.Ok -> {
            if (synchronized(lock) { s.finished }) return@withChat AiAssistError(AiAssistError.Cancelled)
            commit(s, chatId, incoming, r, f)
            attachmentEvent(s, AiAssistProtocol.ATTACHMENT_RECEIVED, incoming.form, bytes = r.bytes)
          }
        }
      }
      val record = f.chats.get(chatId) ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
      val current = record.file ?: return@withChat AiAssistError(AiAssistError.FileExpired)
      // Il modello puo' essere cambiato mentre la domanda aspettava: si ricontrolla qui, prima di chiamarlo (§ 4.3).
      val caps = fileCapabilities(s.caller, chatId)
      AiAssistFileChecks.formFor(current, caps)?.let { return@withChat it }
      if (consents.fileConsent(s.caller.packageName) != AiAssistConsentState.Allowed) {
        return@withChat AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsFile))
      }
      // Ogni domanda che da' il file al modello rinnova la scadenza (22 bis.2).
      val now = wallClock()
      val file = current.copy(untilMillis = now + limits.fileKeepDays * DayMillis)
      f.chats.put(record.copy(file = file))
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
      )
      executor.execute(call, sink)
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
    val stopped = synchronized(lock) { s.incoming = incoming; s.finished }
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
  private fun commit(s: Session, chatId: String, incoming: IncomingFile, r: AiAssistGateResult.Ok, f: AiAssistFileHost) {
    val kept = f.storage.keep(r.temp)
    s.temp = null
    val now = wallClock()
    val name = AiAssistFileNames.clean(incoming.name)
    val file = AiAssistChatFile(kept.path, name, incoming.type, incoming.form, incoming.mime, r.bytes, r.sha256, r.pages, r.chars, untilMillis = now + limits.fileKeepDays * DayMillis)
    val previous = f.chats.get(chatId)
    val base = previous ?: AiAssistChatRecord(chatId, s.caller.packageName, ready = false, createdAtMillis = now)
    f.chats.put(base.copy(ready = true, file = file, fileRemovedAtMillis = null, fileName = name, fileType = incoming.type, fileTokens = null))
    previous?.file?.let { old -> if (old.path != kept.path) runCatching { f.storage.delete(old.path) } }
    synchronized(lock) { s.committed = true }
    note("chat pronta col file: ${r.bytes} byte")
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

  // ── F8.63 · la strada del 5 ─────────────────────────────────────────────────────────────────────────────────

  private sealed interface V5Check {
    class Ok(val task: AiAssistTask, val chatId: String?, val prompt: AiAssistPrompt) : V5Check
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
    val session = synchronized(lock) {
      // I si' e il conto si rileggono sotto il lucchetto delle revoche (come per la 3 e la 4).
      consentRefusal(pkg, pageSent = false)?.let { return refuse(it) }
      admission(pkg)?.let { return refuse(it) }
      if (sendKey != null && sent[sendKey] != null) return@synchronized null
      starts.getOrPut(pkg) { ArrayDeque() }.addLast(clock())
      Session(id, caller, false, listener).also {
        it.task = plan.task
        it.language = ask.language
        it.v5 = true
        it.textLanguage = plan.task.textLanguage
        it.chatId = chatId
        it.textChat = full
        it.newChat = full && plan.chatId == null
        sessions[id] = it
        if (sendKey != null) sent[sendKey] = Sent(id, chatId, clock())
      }
    } ?: return resend(sendKey!!, listener) ?: refuse(AiAssistError(AiAssistError.Failed))
    if (session.newChat) {
      // La chat di testo nasce **in attesa**: non si vede e non si riprende finche' la domanda non arriva al modello.
      texts!!.chats.put(AiAssistChatRecord(chatId!!, pkg, ready = false, createdAtMillis = wallClock(), text = true))
    }
    val timeout = ask.timeoutMillis.coerceIn(limits.minTimeoutMillis, limits.maxTimeoutMillis)
    val call = AiAssistCall(
      requestId = id,
      caller = caller,
      task = plan.task,
      page = null,
      // Dall'app nessuno strumento, mai (come nella 4).
      tools = AiAssistRequest.ToolsNone,
      language = ask.language,
      timeoutMillis = timeout,
      chat = chatId?.let { AiAssistChatTurn(it, session.newChat, file = null, textChars = null, intro = null) },
      history = ask.history,
      prompt = plan.prompt,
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
        if (full) runTextChat(session, call, sink, timeout) else { executor.execute(call, sink); null }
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
        chatId = (ownedChat(pkg, ask.chatId)?.takeIf { it.text } ?: return no(AiAssistError.ChatNotFound)).chatId
      }
    }
    // 6. il turno montato (domanda, campo, istruzione, regole) sta sotto i 24.000 caratteri
    val task = raw.copy(instruction = instruction)
    val prompt = AiAssistWriting.prompt(task, field)
    if (prompt.length > limits.maxInputChars) return no(AiAssistError.TooLarge)
    // 7. i sì
    consentRefusal(pkg, pageSent = false)?.let { return V5Check.Refused(it) }
    // 8. PampAI pronta, non occupata, non al limite
    val state = ready()
    if (!state.ready) return V5Check.Refused(AiAssistError(AiAssistError.NotReady, reason = state.reason?.let { AiAssistRedaction.reason(it) }))
    synchronized(lock) { admission(pkg) }?.let { return V5Check.Refused(it) }
    return V5Check.Ok(task, chatId, prompt)
  }

  /**
   * Una domanda `full`, in fila nella sua chat di testo: quando tocca a lei la chat (se e' nuova) diventa pronta, poi
   * l'esecutore. I 120 s della risposta partono dall'uscita dalla fila. **Nessun controllo di file**: una chat di testo
   * non ne ha (prima di F8.63 l'esecutore rispondeva `file_expired`).
   */
  private suspend fun runTextChat(s: Session, call: AiAssistCall, sink: SessionSink, timeout: Long): AiAssistError? {
    val chatId = s.chatId!!
    val store = texts!!.chats
    return chatQueue.withChat(chatId, onQueued = { sink.tool(AiStatusPhrases.StepQueued) }) {
      if (synchronized(lock) { s.finished }) return@withChat AiAssistError(AiAssistError.Cancelled)
      val record = runCatching { store.get(chatId) }.getOrNull()?.takeIf { it.text && it.owner == s.caller.packageName }
        ?: return@withChat AiAssistError(AiAssistError.ChatNotFound)
      // La domanda arriva al modello: la chat nuova diventa pronta.
      if (!record.ready) store.put(record.copy(ready = true))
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
      executor.execute(call, sink)
      null
    }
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
    if (ask.tools !in setOf(AiAssistRequest.ToolsCaller, AiAssistRequest.ToolsCallerOnly, AiAssistRequest.ToolsNone)) return AiAssistError(AiAssistError.NeedsUpdate)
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
  private fun blocked(packageName: String): Boolean = consents.appConsent(packageName) == AiAssistConsentState.Denied

  /** Quante insieme e quante al minuto. Sotto [lock]. */
  private fun admission(packageName: String): AiAssistError? {
    val running = sessions.values.filter { !it.finished }
    if (running.size >= limits.maxTotal || running.count { it.caller.packageName == packageName } >= limits.maxPerApp) {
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
    }
  }

  private fun stopAll(packageName: String, error: AiAssistError, which: (Session) -> Boolean) {
    val list = synchronized(lock) { sessions.values.filter { it.caller.packageName == packageName && !it.finished && which(it) } }
    list.forEach { stop(it, error) }
  }

  /** Chiude [s] con [error] subito, poi ferma l'esecutore. Vero se era ancora aperta. */
  private fun stop(s: Session, error: AiAssistError): Boolean {
    val closed = finish(s, error)
    // F9.13: un file a meta' si chiude subito, cosi' la lettura bloccata si sblocca (Ferma, la revoca, il tempo).
    synchronized(lock) { s.incoming }?.let { runCatching { it.close() } }
    s.job?.cancel()
    return closed
  }

  /** La fine: il testo trattenuto esce, poi `done` (col testo intero mandato) o `failed`. Una volta sola. */
  private fun finish(s: Session, error: AiAssistError?): Boolean {
    val entry: AiAssistHistoryEntry?
    synchronized(lock) {
      if (s.finished) return false
      // Fermata o tagliata dal tetto, l'ultima parola puo' essere mezza chiave: esce nascosta (R3-S1).
      val rest = s.stream.drain(complete = error == null && !s.overflow)
      if (rest.isNotEmpty()) appendText(s, rest)
      s.events += if (error == null) {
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
    s.watchdog?.cancel()
    flush(s, urgent = true)
    entry?.let { e -> runCatching { history?.record(e) } }
    if (s.chatId != null) {
      if (s.textChat) recordTextChat(s, error) else recordChat(s, error)
      note("domanda di una chat finita: ${error?.code ?: AiAssistHistoryEntry.OutcomeDone}")
    }
    return true
  }

  /**
   * Sotto [lock]: la voce della chat «Dalle app» (F9.1c). La domanda, o il testo da riscrivere o riassumere, **intero**;
   * della pagina **solo il titolo**; la risposta intera, com'e' arrivata all'app; le ricevute.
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
            if (s.chatId == null) stop(s, AiAssistError(AiAssistError.Cancelled))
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

    override fun receipt(receipt: AiAssistReceipt) {
      val clean = AiAssistRedaction.scrub(receipt.line.replace('\n', ' ').trim()).take(MaxLineChars)
      if (clean.isEmpty()) return
      val outcome = receipt.outcome.takeIf { it in Outcomes } ?: AiAssistReceipt.OutcomeUncertain
      synchronized(lock) {
        if (s.finished) return
        s.events += AiAssistWireEvent(++s.seq, AiAssistProtocol.TYPE_RECEIPT, line = clean, app = receipt.app?.takeIf { PackageName.matches(it) }, outcome = outcome)
      }
      flush(s, urgent = false)
    }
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

    /** Per la cronologia: il compito e il titolo della pagina (solo il titolo). */
    var task: AiAssistTask? = null
    var pageTitle: String? = null

    /** Il gettone che il provider da' all'app (un `Binder`): vive quanto la domanda. */
    @Volatile var token: Any? = null

    /** R4: la lingua delle frasi fisse, quella della domanda. */
    var language: String = "it"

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
  }

  /** Il nome di un'app Pampa per «Uso …», quando l'esecutore non lo passa: la tabella di [policy], PampAI e Fluidify. */
  private fun knownAppName(packageName: String): String? {
    val base = AiAssistPolicy.DEV_SUFFIXES.firstNotNullOfOrNull { s -> packageName.takeIf { it.endsWith(s) }?.removeSuffix(s) } ?: packageName
    return (policy.apps[base] ?: AiAssistPolicy.DEFAULT[base])?.name ?: ExtraAppNames[base]
  }

  private companion object {
    const val MaxLineChars = 160
    const val DayMillis = 24L * 60L * 60L * 1000L
    val PackageName = Regex("[A-Za-z0-9_.]{1,128}")

    /** Le app Pampa che forniscono strumenti ma non chiedono a PampAI (fuori dalla tabella delle domande). */
    val ExtraAppNames = mapOf("dev.pampa.pampai" to "PampAI", "dev.pampa.fluidify" to "Fluidify")
    val Outcomes = setOf(AiAssistReceipt.OutcomeDone, AiAssistReceipt.OutcomeUncertain, AiAssistReceipt.OutcomeFailed)
  }
}
