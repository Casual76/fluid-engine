package dev.antigravity.fluidengine.ai.bridge.assist

import android.content.ContentProviderClient
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Dove l'app cerca PampAI.
 *
 * @param hostPackage PampAI vera.
 * @param devHostPackage PampAI di sviluppo (stessa firma `pampa.jks`): una build di sviluppo dell'app la prova per
 *   prima, una build vera la ignora (come lo Store dell'Account Pampa). Null: solo [hostPackage].
 * @param devBuild l'app e' una build di sviluppo? Null: lo dice il flag `debuggable` dell'app.
 * @param pollIntervalMillis 0 (di serie): i pezzi arrivano sul canale di ritorno, subito. Piu' di 0: l'app li chiede
 *   lei ogni tanti millisecondi con `assist_poll` (la riserva; la galleria la usa per le misure).
 * @param graceMillis quanto l'app aspetta oltre il tempo della domanda prima di chiudere da sola con `timeout`.
 * @param storePackage / [devStorePackage] Pampa Store, per «Installa PampAI» (F9.1b): la stessa precedenza di PampAI.
 * @param limits F9.13: i tempi dei file (apertura, fermo, trasferimento), gli stessi dell'ospite, per la guardia.
 * @param devHostSigners F10.13: **solo in una build di sviluppo dell'app**, gli ospiti di cui fidarsi anche con un'altra
 *   firma, con le impronte SHA-256 del loro certificato (la PampAI di prova della galleria: [galleryHost]). Una build
 *   vera lo ignora: li' PampAI dev'essere firmata come l'app.
 * @param requireHistory F8.63 (K-05): l'app parla con PampAI **solo** col protocollo 5 (la tastiera). `check` risponde
 *   `needs_update` con `needs = [history]` a un PampAI di prima («Aggiorna PampAI»), e una domanda senza `history`
 *   non parte.
 */
data class AiAssistClientConfig(
  val hostPackage: String = PampaiPackage,
  val devHostPackage: String? = PampaiDevPackage,
  val devBuild: Boolean? = null,
  val pollIntervalMillis: Long = 0L,
  val graceMillis: Long = 5_000L,
  val storePackage: String = StorePackage,
  val devStorePackage: String? = StoreDevPackage,
  val limits: AiAssistLimits = AiAssistLimits(),
  val devHostSigners: Map<String, Set<String>> = emptyMap(),
  val requireHistory: Boolean = false,
) {
  companion object {
    const val PampaiPackage = "dev.pampa.pampai"
    const val PampaiDevPackage = "dev.pampa.pampai.debug"
    const val StorePackage = "com.pampa.store"
    const val StoreDevPackage = "com.pampa.store.debug"

    /**
     * Come si apre Pampa Store alla pagina di un'app: l'azione dell'Account Pampa (`dev.pampa.account.OPEN`) con la
     * sezione `app` e il pacchetto in `app`. E' il contratto di F9.1b per lo Store (che lo impara col passaggio
     * all'engine 4.0); uno Store che non lo conosce si apre sulla sua prima pagina.
     */
    const val StoreActionOpen = "dev.pampa.account.OPEN"
    const val StoreExtraSection = "section"
    const val StoreSectionApp = "app"
    const val StoreExtraApp = "app"

    /** F10.13: la galleria (Fluid Glass) di debug e la bench, con la PampAI di prova dentro. */
    const val GalleryDebugPackage = "dev.antigravity.fluidglass.debug"
    const val GalleryBenchPackage = "dev.antigravity.fluidglass.bench"

    /**
     * F10.13: l'impronta SHA-256 del certificato con cui sono firmate la debug e la bench della galleria **sul PC di
     * Alessio** (la chiave di debug di Android Studio, CN=Android Debug). Un'altra macchina ha un'altra chiave: allora
     * l'impronta si aggiunge in [devHostSigners]. Un dato pubblico, non un segreto.
     */
    const val GalleryDebugCertSha256 = "d7a409a3686ee645449d08741e8015af3f2fef436058167b0b86b6003e12497e"

    /**
     * F10.13: la configurazione di una build di sviluppo che parla con la PampAI di prova della galleria ([bench]: la
     * bench, se no la debug), che ha un'altra firma. Fuori da una build di sviluppo il cliente la ignora.
     */
    fun galleryHost(bench: Boolean = false, extraCertificates: Set<String> = emptySet()): AiAssistClientConfig {
      val pkg = if (bench) GalleryBenchPackage else GalleryDebugPackage
      return AiAssistClientConfig(devHostPackage = pkg, devHostSigners = mapOf(pkg to (setOf(GalleryDebugCertSha256) + extraCertificates)))
    }
  }
}

/** PampAI trovata: il pacchetto, l'autorita' dell'ospite dell'assistenza, l'uid (per riconoscere i suoi invii). */
data class AiAssistHostInfo(val packageName: String, val authority: String, val uid: Int)

/** F9.13: chi crea l'indirizzo usa e getta di un file per PampAI (di serie [AiAssistAttachments]). */
internal fun interface AiAssistAttacher {
  fun offer(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle

  /**
   * F8.64: l'indirizzo dell'audio di una dettatura: lo stesso meccanismo (sola lettura, una lettura, solo PampAI), che
   * scade col passo del trasferimento ([transferMillis]) se PampAI non lo apre o non lo finisce.
   */
  fun offerAudio(source: AiAssistFileSource, host: AiAssistHostInfo, transferMillis: Long): AiAssistAttachmentHandle = offer(source, host)
}

/** Ogni quanto l'app controlla con `assist_poll` se PampAI tace: un tool lungo, o un invio perso (a occhio, 26/11/2026). */
internal const val IdlePollMillis = 2_000L

/** R40 · P-114: quanti errori transitori consecutivi su `assist_poll` prima di chiudere localmente con `interrupted`. */
internal const val MaxPollFailures = 3

/** R38 · P-32: il tempo dell'indirizzo di una foto o di una maschera (aprirlo e leggerlo), come il passo del trasferimento. */
internal const val ImageEditTransferMillis = 60_000L

/** F9.13: ogni quanto `observe` chiede i pezzi a PampAI quando si riattacca senza il canale di ritorno. */
internal const val ReattachPollMillis = 250L

/**
 * Il cliente dell'assistenza, per le app: chiede a PampAI e riceve la risposta (F9.1).
 *
 * ```kotlin
 * val pampai = AiAssistClient(context)
 * pampai.ask(AiAssistRequest(AiAssistTask.answer("Perché questo voto abbassa la media?"), page = page))
 *   .collect { p -> testo = p.text; riga = p.status?.line; errore = p.error?.message() }
 * ```
 *
 * - **PampAI si controlla prima di parlarle**: il pacchetto atteso, il provider `<pacchetto>.ai.assist` col meta-data
 *   dell'assistenza, e **la stessa firma dell'app**. Una PampAI firmata da altri per l'app «non c'è»
 *   ([AiAssistError.NotInstalled]) e non riceve niente; una PampAI senza l'ospite dell'assistenza «va aggiornata».
 * - [ask] da' lo stato intero a ogni novita' ([AiAssistProgress]); l'ultimo ha `done` o `error`. Cancellare chi raccoglie
 *   annulla la domanda in PampAI (che smette di spendere). Il tempo massimo e' quello della richiesta; se PampAI tace
 *   oltre, piu' [AiAssistClientConfig.graceMillis], l'app chiude con `timeout`; se PampAI muore, con `interrupted`.
 * - Le chiamate a PampAI sono Binder: il flusso le fa su `Dispatchers.IO`, chi raccoglie riceve gli stati nel suo
 *   contesto (in Compose, sul filo principale).
 *
 * **F9.13 · il file aperto e una chat** (protocollo 4). Una domanda con una chat o un file passa da [start], che
 * **avvia** e da' un biglietto; [observe] la **osserva** (smettere di raccogliere non ferma niente: la X, il visore
 * chiuso); [cancel] la ferma (solo Ferma):
 *
 * ```kotlin
 * val plan = status.files!!.plan(AiAssistFileInfo("Contratto affitto.pdf", "application/pdf", size, pageCount = 120), viewedPage = 3)
 * val file = AiAssistFile("Contratto affitto.pdf", "application/pdf", plan.form!!, AiAssistFileSource.descriptor(pfd), plan.pages)
 * when (val s = pampai.start(AiAssistRequest(AiAssistTask.answer("Quando scade la disdetta?"), chat = AiAssistChat.New, file = file))) {
 *   is AiAssistStart.Started -> pampai.observe(s.ticket).collect { p -> … }
 *   is AiAssistStart.Refused -> mostra(s.error.message())
 * }
 * ```
 *
 * Il ponte **non manda mai file a un ospite che non parla la 4**: senza `protocol = 4`, `assist_files` e una
 * `files.version` conosciuta, [start] non crea l'indirizzo e risponde subito `needs_update`.
 *
 * **F8.63 · il protocollo 5** (K-05). Una domanda con `history` ([AiAssistRequest.history]) parte **solo** verso un
 * PampAI che ha concordato il 5 con `assist_history`; a uno di prima non arriva niente, e l'app riceve `needs_update`
 * con `needs = [history]` («Aggiorna PampAI»). Con `none` passa da [ask] (fermarla e' smettere di raccogliere); con
 * `full` da [start], anche con una chat nuova senza file, e la chat si apre in PampAI con [openChatIntent]:
 *
 * ```kotlin
 * pampai.ask(AiAssistRequest(AiAssistTask.proofread(testo, "it"), history = AiAssistRequest.HistoryNone, language = "it"))
 * pampai.start(AiAssistRequest(AiAssistTask.answer(domanda), chat = AiAssistChat.New, history = AiAssistRequest.HistoryFull,
 *   field = AiAssistField.ofThisQuestion(campo, yesForThisQuestion = chipAcceso)))
 * ```
 *
 * **F8.123 · le domande non fidate (M-15).** Una domanda con testo arrivato da fuori (una mail ricevuta) porta
 * `untrusted = true`, e parte **solo** verso un PampAI che ha concordato `assist_untrusted`; a uno di prima non arriva
 * niente (`needs_update`, `needs = [untrusted]`). Quando PampAI aspetta il sì per uno strumento
 * ([AiAssistProgress.awaitingConfirmation]) anche il tempo massimo dell'app si ferma, e riprende col rimasto.
 *
 * ```kotlin
 * pampai.ask(AiAssistRequest(AiAssistTask.summarize(corpoDellaMail), untrusted = true))
 * ```
 */
class AiAssistClient internal constructor(
  val config: AiAssistClientConfig,
  private val locate: () -> Located,
  private val connector: AiAssistConnector,
  private val io: CoroutineDispatcher,
  private val install: () -> Intent? = { null },
  private val launch: (String) -> Intent? = { null },
  private val attacher: AiAssistAttacher = AiAssistAttacher { _, _ -> throw IllegalStateException("nessun provider dei file") },
  /** F8.123: l'orologio del tempo massimo dell'app, che si ferma durante un'attesa del sì (le prove passano il loro). */
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  /** R38 · P-31a: le capacita' della tabella che questo cliente conosce (le prove passano le loro). */
  private val features: List<AiAssistFeature> = AiAssistFeatures.Known,
) {
  constructor(context: Context, config: AiAssistClientConfig = AiAssistClientConfig()) : this(
    config = config,
    locate = { AiAssistLocator(config, AiAssistLocator.isDebuggable(context), AiAssistLocator.systemProbe(context)).locate() },
    connector = AndroidConnector(context.applicationContext),
    io = Dispatchers.IO,
    install = { AiAssistLocator.storeIntent(context.applicationContext, config, AiAssistLocator.isDebuggable(context)) },
    launch = { pkg -> try { context.packageManager.getLaunchIntentForPackage(pkg) } catch (e: Exception) { null } },
    attacher = object : AiAssistAttacher {
      override fun offer(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle =
        AiAssistAttachments.offer(context, source, host.packageName, host.uid, config.limits)

      override fun offerAudio(source: AiAssistFileSource, host: AiAssistHostInfo, transferMillis: Long): AiAssistAttachmentHandle =
        AiAssistAttachments.offer(context, source, host.packageName, host.uid, config.limits, transferMillis, transferMillis)
    },
  )

  /** F9.13: le domande avviate con [start] da questo cliente, per [observe] e [cancel] (pacchetto dell'invio → stato). */
  private val tickets = ConcurrentHashMap<String, LiveTicket>()
  private val background = CoroutineScope(SupervisorJob() + io)
  private val random = SecureRandom()

  /** PampAI, se c'e' e ha la firma giusta. */
  fun host(): AiAssistHostInfo? = (locate() as? Located.Found)?.host

  /** R38 · P-32: le modifiche delle foto avviate da questo cliente (opId → stato), per `observeImageEdit`. */
  internal val imageEdits = ConcurrentHashMap<String, AiAssistImageEditLive>()

  /** R38 · P-32: l'indirizzo usa e getta di una foto o di una maschera (sola lettura, una lettura, solo PampAI, 60 s). */
  internal fun offerForImageEdit(source: AiAssistFileSource, host: AiAssistHostInfo): AiAssistAttachmentHandle =
    attacher.offerAudio(source, host, ImageEditTransferMillis)

  /**
   * Cosa l'app puo' fare adesso: se mostrare il tasto «Chiedi ad Aria», quali compiti, il sì per la pagina. F9.13: con
   * una PampAI che parla la 4, anche le capacita' dei file ([AiAssistStatus.files]) per il modello della prossima domanda.
   */
  suspend fun check(): AiAssistStatus = withContext(io) {
    val host = when (val l = locate()) {
      is Located.Found -> l.host
      is Located.Missing -> return@withContext AiAssistStatus(false, error = l.error)
    }
    val connection = connector.open(host) ?: return@withContext AiAssistStatus(false, error = AiAssistError(AiAssistError.NotInstalled), hostPackage = host.packageName)
    try {
      val agreement = when (val n = negotiateAgreement(connection)) {
        is Negotiated.Agreed -> n.agreement
        is Negotiated.Refused -> return@withContext AiAssistStatus(false, error = n.error, hostPackage = host.packageName)
      }
      // F8.63: un'app che parla solo il 5 (la tastiera) con un PampAI di prima: «Aggiorna PampAI», e non gli chiede altro.
      if (config.requireHistory && !agreement.history) {
        return@withContext AiAssistStatus(false, error = needsHistory(), hostPackage = host.packageName, protocol = agreement.protocol)
      }
      when (val reply = connection.call(AiAssistProtocol.METHOD_SCOPE, AiAssistProtocol.scopeRequest(agreement.usable))) {
        is AiAssistReply.Ok -> AiAssistProtocol.statusOf(reply.json, host.packageName, agreement, features)
        else -> AiAssistStatus(false, error = reply.error(), hostPackage = host.packageName, protocol = agreement.protocol)
      }
    } finally {
      connection.close()
    }
  }

  /**
   * Chiede a PampAI. Il primo stato e' quello vuoto (la domanda e' partita, o sta per), poi uno a ogni novita'; l'ultimo
   * e' finito ([AiAssistProgress.finished]). F9.13: solo per le domande di testo; una domanda con una chat o un file va
   * con [start].
   */
  fun ask(request: AiAssistRequest): Flow<AiAssistProgress> = ask(request, sendId = null)

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun ask(request: AiAssistRequest, sendId: String?): Flow<AiAssistProgress> = ask(request, sendId, beforeSend = null)

  /**
   * Come [ask], con il [sendId] dell'invio. Ripetilo solo per rimandare la stessa domanda dopo un errore (P-35).
   * R39 · MG-25. [beforeSend] viene eseguito sul filo del produttore subito prima dell'invio. Se restituisce
   * `false` o lancia un'eccezione, la domanda resta nell'app e il flusso termina con [AiAssistError.Withdrawn].
   * R39-AB · Se la risposta all'invio si perde, l'errore è [AiAssistError.Interrupted] con [AiAssistError.ReasonSendUnknown],
   * e rifare la domanda può costare due volte. Il [sendId] la fa riconoscere solo con [AiAssistRequest.history] (protocollo
   * 5), per dieci minuti e finché il processo di PampAI resta vivo. Senza `history` il [sendId] non parte nemmeno.
   */
  fun ask(request: AiAssistRequest, sendId: String? = null, beforeSend: (() -> Boolean)? = null): Flow<AiAssistProgress> {
    require(request.chat == null && request.file == null) { "una domanda con una chat o un file passa da start() (F9.13)" }
    checkV5(request)
    require(request.history != AiAssistRequest.HistoryFull) { "history = full vuole una chat: passa da start() (F8.63)" }
    return channelFlow {
      val assembler = AiAssistAssembler()
      suspend fun fail(code: String) { assembler.fail(AiAssistError(code)); send(assembler.progress) }

      currentCoroutineContext().ensureActive()
      val host = when (val l = locate()) {
        is Located.Found -> l.host
        is Located.Missing -> { assembler.fail(l.error); send(assembler.progress); return@channelFlow }
      }
      currentCoroutineContext().ensureActive()
      val connection = connector.open(host) ?: run { fail(AiAssistError.NotInstalled); return@channelFlow }
      var requestId: String? = null
      // Vero se la fine l'ha decisa l'app (tempo scaduto, PampAI muta o morta) e non PampAI: allora va annullata li'.
      var endedHere = false
      try {
        currentCoroutineContext().ensureActive()
        val agreement = when (val n = negotiateAgreement(connection)) {
          is Negotiated.Agreed -> n.agreement
          is Negotiated.Refused -> { assembler.fail(n.error); send(assembler.progress); return@channelFlow }
        }
        currentCoroutineContext().ensureActive()
        // F8.63: una domanda con `history` non parte verso un PampAI che non parla il 5 (salverebbe tutto).
        if (request.v5 && !agreement.history) { assembler.fail(needsHistory()); send(assembler.progress); return@channelFlow }
        // F8.123 (M-15): una domanda non fidata non parte verso un PampAI che la farebbe come fidata.
        if (request.untrusted && !agreement.untrusted) { assembler.fail(needsUntrusted()); send(assembler.progress); return@channelFlow }
        // R38 · P-35 § 1 (nota 2 della tastiera): manda `images.accept`/`web.accept` solo se PampAI ha concordato la
        // relativa capacita'; senza, Aria risponde in testo e nessun «Aggiorna PampAI» solo per questo.
        val wireRequest = filterKeyboardCapabilities(request, agreement)
        val inbox = Channel<String>(Channel.UNLIMITED)
        val hostDied = CompletableDeferred<Unit>()
        val polled = config.pollIntervalMillis > 0
        val reply = askOn(connection, AiAssistProtocol.askRequest(wireRequest, sendId), inbox, hostDied, polled, beforeSend)
          ?: run { fail(AiAssistError.Withdrawn); return@channelFlow }
        val json = (reply as? AiAssistReply.Ok)?.json
        val refused = when (reply) {
          is AiAssistReply.Ok -> AiAssistProtocol.errorOf(json)
          AiAssistReply.Failed -> sendUnknown()
          else -> reply.error()
        }
        if (refused != null) { assembler.fail(refused); send(assembler.progress); return@channelFlow }
        val id = AiAssistProtocol.requestIdOf(json) ?: run { fail(AiAssistError.Failed); return@channelFlow }
        requestId = id
        send(assembler.progress)
        val limit = request.timeoutMillis.coerceIn(1_000L, 120_000L) + config.graceMillis
        endedHere = follow(connection, id, assembler, inbox, hostDied, polled, limit) { send(it) }
      } finally {
        val id = requestId
        if (id != null && (!assembler.progress.finished || endedHere)) cancelQuietly(connection, id) else connection.close()
      }
    }.flowOn(io)
  }

  /** La domanda è uscita e non si sa se PampAI l'ha presa. */
  private fun sendUnknown() = AiAssistError(AiAssistError.Interrupted, reason = AiAssistError.ReasonSendUnknown)

  /** Un solo punto di invio per ask, start e il suo secondo tentativo. Null se l'app ritira questo invio. */
  private suspend fun askOn(
    connection: AiAssistConnection,
    json: JsonObject,
    inbox: Channel<String>,
    hostDied: CompletableDeferred<Unit>,
    polled: Boolean,
    beforeSend: (() -> Boolean)?,
  ): AiAssistReply? {
    currentCoroutineContext().ensureActive()
    if (beforeSend != null) {
      val allowed = try { beforeSend() } catch (_: Exception) { false }
      // Anche il controllo dell'app può aver richiesto tempo o annullato la domanda.
      currentCoroutineContext().ensureActive()
      if (!allowed) return null
    }
    return connection.call(
      AiAssistProtocol.METHOD_ASK, json,
      onBatch = if (polled) null else { batch -> inbox.trySend(batch) },
      onHostDied = { hostDied.complete(Unit) },
    )
  }

  /**
   * Segue una domanda fino alla fine: gli invii del canale di ritorno, `assist_poll` quando PampAI tace o manca un
   * invio, la morte di PampAI, il tempo [limit]. Vero se la fine l'ha decisa l'app (allora la domanda va annullata in
   * PampAI).
   */
  private suspend fun <P> follow(
    connection: AiAssistConnection,
    id: String,
    assembler: AiAssistEventAssembler<P>,
    inbox: Channel<String>,
    hostDied: CompletableDeferred<Unit>,
    polled: Boolean,
    limit: Long,
    emit: suspend (P) -> Unit,
  ): Boolean {
    var endedHere = false
    var pollFailures = 0
    suspend fun drainAndFail(error: AiAssistError, local: Boolean): Boolean {
      var changed = false
      while (true) {
        val rest = inbox.tryReceive().getOrNull() ?: break
        if (handle(assembler, rest)) changed = true
      }
      if (assembler.finished) {
        if (changed) emit(assembler.progress)
        return true
      }
      if (assembler.fail(error)) {
        if (local) endedHere = true
        emit(assembler.progress)
      } else if (changed) {
        emit(assembler.progress)
      }
      return false
    }
    suspend fun poll(after: Long): Boolean {
      val r = connection.call(AiAssistProtocol.METHOD_POLL, AiAssistProtocol.pollRequest(id, after))
      if (r is AiAssistReply.Ok) {
        pollFailures = 0
        val body = r.json
        val error = AiAssistProtocol.errorOf(body)
        if (error != null) return drainAndFail(error, local = false)
        if (assembler.add(AiAssistProtocol.eventsOf(body?.get("events") as? JsonArray))) emit(assembler.progress)
        return true
      }
      // R40 · P-114: una singola lettura assist_poll fallita in modo transitorio non chiude la domanda finche'
      // il servizio e' vivo; se gli errori persistono (o il servizio muore / rifiuta), si chiude qui con
      // endedHere = true cosi' il collegamento manda assist_cancel prima di chiudersi.
      val transient = r is AiAssistReply.Failed && !hostDied.isCompleted
      if (transient && ++pollFailures < MaxPollFailures) return true
      return drainAndFail(AiAssistError(AiAssistError.Interrupted), local = true)
    }

    /**
     * Segue gli eventi finche' la domanda finisce (vero), si ferma (PampAI morta o muta: falso), o (F8.123b) arriva un
     * evento `confirm` dopo i [seen] gia' visti (null: il tempo va rifatto sui numeri dell'ultimo).
     */
    suspend fun pump(seen: Int): Boolean? {
      while (!assembler.finished) {
        if (assembler.confirmations != seen) return null
        if (polled) {
          val died = withTimeoutOrNull(config.pollIntervalMillis) { hostDied.await(); true } == true
          if (died) return drainAndFail(AiAssistError(AiAssistError.Interrupted), local = true)
          if (!poll(assembler.last)) return false
          continue
        }
        val next: Any = withTimeoutOrNull(IdlePollMillis) {
          select<Any> {
            inbox.onReceive { it }
            hostDied.onAwait { HostDied }
          }
        } ?: Idle
        if (next === Idle) {
          // PampAI tace da un po' (un tool lungo, o un invio perso): si controlla.
          if (!poll(assembler.last)) return false
          continue
        }
        if (next === HostDied) {
          // PampAI e' morta: forse l'ultimo invio e' gia' nella casella. Se c'era la fine, l'ultimo stato e' lei (R3-S1).
          return drainAndFail(AiAssistError(AiAssistError.Interrupted), local = true)
        }
        val batch = next as String
        if (handle(assembler, batch)) {
          pollFailures = 0
          emit(assembler.progress)
        }
        // Un invio perso (un buco nei numeri): lo si chiede.
        val gap = assembler.missingAfter
        if (gap != null && !poll(gap)) return false
      }
      return true
    }

    // F8.123 (P-02 d): il tempo [limit] corre solo fuori dalle attese del sì. F8.123b: a ogni evento `confirm` (anche
    // piu' d'uno nello stesso invio o nello stesso `assist_poll`) la guardia si rifa' sui numeri dell'ospite
    // nell'ultimo: durante un'attesa l'attesa che resta (il tetto e' di tutte le attese insieme), fuori il tempo di lavoro
    // che resta; sempre con la grazia. Senza numeri (un ospite di F8.123) si conta da se', come prima.
    var budget = limit
    var paused = assembler.awaitingConfirmation
    var seen = assembler.confirmations
    var window = limit
    while (true) {
      val started = clock()
      val outcome = withTimeoutOrNull(window) { pump(seen) ?: Toggled }
      if (outcome == null) {
        if (assembler.fail(AiAssistError(AiAssistError.Timeout))) { endedHere = true; emit(assembler.progress) }
        break
      }
      if (!paused) budget = (budget - (clock() - started)).coerceAtLeast(0L)
      if (outcome !== Toggled) break
      seen = assembler.confirmations
      paused = assembler.awaitingConfirmation
      window = if (paused) {
        (assembler.confirmPauseMillis ?: config.limits.confirmMillis) + config.graceMillis
      } else {
        assembler.confirmRemainingMillis?.let { (it + config.graceMillis).also { b -> budget = b } } ?: budget
      }
    }
    return endedHere
  }

  /** Chiede e aspetta la fine: l'ultimo stato. */
  suspend fun run(request: AiAssistRequest): AiAssistProgress = ask(request).last()

  /** Una domanda libera, con la pagina se c'e'. */
  suspend fun answer(question: String, page: AiAssistPage? = null): AiAssistProgress = run(AiAssistRequest(AiAssistTask.answer(question), page))

  // ── F9.13 · avvia, osserva, ferma ─────────────────────────────────────────────────────────────────────────

  /**
   * **Avvia** una domanda con una chat ([AiAssistRequest.chat]) e, se c'e', un file ([AiAssistRequest.file]): torna il
   * biglietto ([AiAssistStart.Started]) o il rifiuto ([AiAssistStart.Refused]). La domanda va avanti da sola: la si
   * segue con [observe] e la si ferma solo con [cancel].
   *
   * Nell'ordine: PampAI con la firma giusta; la negoziazione (`[4, 3]`): **senza la 4, `assist_files` e una
   * `files.version` conosciuta, nessun indirizzo** e `needs_update`; la cartella sicura rifiutata; l'indirizzo usa e
   * getta e il permesso; `assist_ask` col `sendId`. Se la risposta di `assist_ask` si perde (PampAI morta o la
   * chiamata non andata), si richiama **una volta** con lo stesso `sendId`: PampAI da' la stessa domanda e la stessa chat,
   * se il suo processo e' ancora quello di prima (R39-AB: il ricordo non e' su disco).
   */
  suspend fun start(request: AiAssistRequest): AiAssistStart = start(request, sendId = null)

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  suspend fun start(request: AiAssistRequest, sendId: String?): AiAssistStart = start(request, sendId, beforeSend = null)

  /**
   * Come [start], con il [sendId] scelto dall'app solo per questa domanda (P-35). R39 · MG-25. [beforeSend] si
   * esegue sul filo dell'invio prima di ogni tentativo, anche dopo una risposta persa. Con `false` o un'eccezione
   * salta quel tentativo, chiude l'allegato e restituisce [AiAssistStart.Refused] con [AiAssistError.Withdrawn].
   *
   * R39-AB · [AiAssistError.Withdrawn] vuol dire che la domanda non è mai partita. Se un primo invio c'è stato e la sua
   * risposta si è persa, il rifiuto è [AiAssistError.Interrupted] con [AiAssistError.ReasonSendUnknown]: PampAI può averla
   * presa e averla già pagata. Richiamare [start] con lo stesso [sendId] la ritrova solo finché PampAI se ne ricorda: lo
   * tiene in memoria dieci minuti, e se nel frattempo il suo processo si è chiuso non lo sa più. Allora la domanda riparte,
   * e può costare una seconda volta.
   */
  suspend fun start(request: AiAssistRequest, sendId: String? = null, beforeSend: (() -> Boolean)? = null): AiAssistStart = withContext(io) {
    val chat = request.chat
    require(chat != null) { "start() vuole una chat: AiAssistChat.New col file, o AiAssistChat.Existing" }
    checkV5(request)
    if (request.v5) {
      // F8.63: nel 5 le chat sono di testo, e solo `full` ne ha una.
      require(request.history == AiAssistRequest.HistoryFull) { "con history = none niente chat: passa da ask() (F8.63)" }
      require(request.file == null) { "nel protocollo 5 le chat sono di testo, senza file (F8.63)" }
    } else {
      require(chat !is AiAssistChat.New || request.file != null) { "una chat nuova nasce col file (versione 1), o senza file col protocollo 5" }
    }
    val file = request.file
    // Prima di offer la sorgente è nostra, poi la chiude l'indirizzo. Solo un biglietto prende in carico entrambi
    // i riferimenti aperti (connessione e indirizzo). Ogni altra uscita, anche l'annullamento, passa dal finally.
    var unofferedSource = file?.source
    var connection: AiAssistConnection? = null
    var handle: AiAssistAttachmentHandle? = null
    try {
      if (unofferedSource?.sensitive == true) return@withContext AiAssistStart.Refused(AiAssistError(AiAssistError.FileSensitive))
      currentCoroutineContext().ensureActive()
      val host = when (val l = locate()) {
        is Located.Found -> l.host
        is Located.Missing -> return@withContext AiAssistStart.Refused(l.error)
      }
      currentCoroutineContext().ensureActive()
      connection = connector.open(host) ?: return@withContext AiAssistStart.Refused(AiAssistError(AiAssistError.NotInstalled))
      currentCoroutineContext().ensureActive()
      val agreement = when (val n = negotiateAgreement(connection)) {
        is Negotiated.Agreed -> n.agreement
        is Negotiated.Refused -> return@withContext AiAssistStart.Refused(n.error)
      }
      currentCoroutineContext().ensureActive()
      if (request.v5 && !agreement.history) return@withContext AiAssistStart.Refused(needsHistory())
      if (!request.v5 && !agreement.files) {
        // Senza la 4 nessun indirizzo e nessun assist_ask.
        return@withContext AiAssistStart.Refused(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsFile)))
      }
      if (request.untrusted && !agreement.untrusted) return@withContext AiAssistStart.Refused(needsUntrusted())
      if (file != null) {
        unofferedSource = null
        handle = try {
          attacher.offer(file.source, host)
        } catch (e: AiAssistAttachmentRefused) {
          return@withContext AiAssistStart.Refused(e.error)
        }
      }
      val effectiveSendId = sendId?.takeIf { AiAssistChatIds.valid(it) }
        ?: Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { random.nextBytes(it) })
      val wireRequest = filterKeyboardCapabilities(request, agreement)
      val json = AiAssistProtocol.askRequest(wireRequest, effectiveSendId, handle?.uri)
      val inbox = Channel<String>(Channel.UNLIMITED)
      val hostDied = CompletableDeferred<Unit>()
      val polled = config.pollIntervalMillis > 0
      var reply = askOn(connection, json, inbox, hostDied, polled, beforeSend)
      if (reply is AiAssistReply.Failed) {
        // Risposta persa. Un solo nuovo tentativo con lo stesso sendId e lo stesso indirizzo.
        connection.close()
        connection = null
        currentCoroutineContext().ensureActive()
        // Da qui il primo invio resta incerto: solo una risposta di PampAI a questo sendId dice com'è andata.
        connection = connector.open(host) ?: return@withContext AiAssistStart.Refused(sendUnknown())
        reply = askOn(connection, json, inbox, hostDied, polled, beforeSend)
        if (reply == null || reply is AiAssistReply.Failed || reply is AiAssistReply.Missing) {
          return@withContext AiAssistStart.Refused(sendUnknown())
        }
      }
      if (reply == null) return@withContext AiAssistStart.Refused(AiAssistError(AiAssistError.Withdrawn))
      val body = (reply as? AiAssistReply.Ok)?.json
      val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
      val requestId = AiAssistProtocol.requestIdOf(body)
      if (error != null || requestId == null) {
        return@withContext AiAssistStart.Refused(error ?: AiAssistError(AiAssistError.Failed))
      }
      val chatId = AiAssistProtocol.chatIdOf(body) ?: (chat as? AiAssistChat.Existing)?.chatId
      val ticket = AiAssistTicket(effectiveSendId, requestId, chatId)
      val live = LiveTicket(ticket, connection, handle)
      connection = null
      handle = null
      tickets[effectiveSendId] = live
      live.job = background.launch {
        var endedHere = false
        try {
          live.state.value = live.assembler.progress
          endedHere = follow(live.connection, requestId, live.assembler, inbox, hostDied, polled, guardMillis(request)) { p ->
            // La ricevuta: PampAI ha letto, controllato e salvato il file. L'indirizzo si chiude subito.
            if (p.fileReceivedBytes != null) live.handle?.close()
            live.state.value = p
          }
        } finally {
          live.handle?.close()
          val finished = live.assembler.progress.finished
          if (!finished || endedHere) cancelQuietly(live.connection, requestId) else live.connection.close()
          live.state.value = live.assembler.progress
          live.closed = true
          // Il biglietto resta un minuto, per un observe che arriva tardi; poi c'e' assist_chat.
          background.launch { delay(config.limits.keepMillis); tickets.remove(effectiveSendId, live) }
        }
      }
      AiAssistStart.Started(ticket)
    } finally {
      handle?.close()
      connection?.close()
      unofferedSource?.let { runCatching { it.close() } }
    }
  }

  /**
   * **Osserva** una domanda avviata con [start]: gli stati interi, l'ultimo finito. Smettere di raccogliere **non** ferma
   * la domanda (la X, il visore chiuso): la fermano solo [cancel], la revoca, il blocco o il tempo. Su un biglietto di
   * un altro processo (l'app riaperta) si riattacca con `assist_poll` finche' PampAI tiene la domanda (60 s dopo la
   * fine); oltre, da' il risultato salvato **di questa domanda** (`assist_chat`, `last` col suo `requestId`), o
   * `interrupted`. Prima della R6-C2 prendeva l'ultima risposta della chat chiunque l'avesse chiesta: una seconda domanda
   * fallita prima del modello ricompariva riuscita, con la risposta della prima.
   */
  fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress> = flow {
    val live = tickets[ticket.sendId]
    if (live != null) {
      emitAll(live.state.transformWhile { emit(it); !it.finished })
      return@flow
    }
    reattach(ticket) { emit(it) }
  }.flowOn(io)

  private suspend fun reattach(ticket: AiAssistTicket, emit: suspend (AiAssistProgress) -> Unit) {
    val assembler = AiAssistAssembler(chatId = ticket.chatId)
    val host = (locate() as? Located.Found)?.host ?: run { assembler.fail(AiAssistError(AiAssistError.NotInstalled)); emit(assembler.progress); return }
    val connection = connector.open(host) ?: run { assembler.fail(AiAssistError(AiAssistError.NotInstalled)); emit(assembler.progress); return }
    try {
      emit(assembler.progress)
      while (!assembler.progress.finished) {
        val r = connection.call(AiAssistProtocol.METHOD_POLL, AiAssistProtocol.pollRequest(ticket.requestId, assembler.last))
        val body = (r as? AiAssistReply.Ok)?.json
        val error = if (r is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else AiAssistError(AiAssistError.Interrupted)
        if (error != null) {
          // PampAI non tiene piu' la domanda: il suo risultato salvato, se l'ultima della chat e' lei (R6-C2). Un'altra
          // domanda, o un ospite che non dice quale, da' l'interruzione.
          val last = ticket.chatId?.let { id -> chatInfoOn(connection, id) }?.last?.takeIf { it.requestId == ticket.requestId }
          if (last != null) {
            val outcome = last.outcome
            emit(AiAssistProgress(text = last.answer, done = outcome == AiAssistHistoryEntry.OutcomeDone, error = if (outcome == AiAssistHistoryEntry.OutcomeDone) null else AiAssistError(outcome.takeIf { it in AiAssistError.Codes } ?: AiAssistError.Failed), chatId = ticket.chatId))
          } else {
            assembler.fail(error)
            emit(assembler.progress)
          }
          return
        }
        if (assembler.add(AiAssistProtocol.eventsOf(body?.get("events") as? JsonArray))) emit(assembler.progress)
        if (body?.get("finished").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } && assembler.progress.finished) break
        delay(ReattachPollMillis)
      }
    } finally {
      connection.close()
    }
  }

  /**
   * **Ferma** la domanda del biglietto (solo Ferma): `assist_cancel` a PampAI, che smette di lavorare; un file non ancora
   * intero si butta con la chat in attesa. Vero se PampAI l'ha fermata.
   */
  suspend fun cancel(ticket: AiAssistTicket): Boolean = withContext(io) {
    val live = tickets[ticket.sendId]
    live?.handle?.close()
    val connection = live?.connection?.takeUnless { live.closed } ?: run {
      val host = (locate() as? Located.Found)?.host ?: return@withContext false
      connector.open(host) ?: return@withContext false
    }
    val reply = connection.call(AiAssistProtocol.METHOD_CANCEL, AiAssistProtocol.cancelRequest(ticket.requestId))
    if (live == null || live.closed) connection.close()
    val body = (reply as? AiAssistReply.Ok)?.json
    body?.get("cancelled").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" }
  }

  /**
   * F9.13 · Una chat dei file vista dall'app proprietaria (`assist_chat`): se c'e', la copia del file, l'ultima domanda e
   * la sua risposta. A un'app bloccata o non autorizzata, solo `not_authorized` ([AiAssistChatInfo.error]).
   */
  suspend fun chatInfo(chatId: String): AiAssistChatInfo = withContext(io) {
    val host = when (val l = locate()) {
      is Located.Found -> l.host
      is Located.Missing -> return@withContext AiAssistChatInfo(false, error = l.error)
    }
    val connection = connector.open(host) ?: return@withContext AiAssistChatInfo(false, error = AiAssistError(AiAssistError.NotInstalled))
    try {
      val agreement = when (val n = negotiateAgreement(connection)) {
        is Negotiated.Agreed -> n.agreement
        is Negotiated.Refused -> return@withContext AiAssistChatInfo(false, error = n.error)
      }
      // F8.63: anche le chat di testo, con un PampAI che parla il 5.
      if (!agreement.files && !agreement.history) {
        val needs = if (config.requireHistory) AiAssistError.NeedsHistory else AiAssistError.NeedsFile
        return@withContext AiAssistChatInfo(false, error = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(needs)))
      }
      chatInfoOn(connection, chatId)
    } finally {
      connection.close()
    }
  }

  /**
   * Importa fotografie complete di conversazioni. Un filo usa una o piu' chiamate, senza troncare i turni.
   * In caso di interruzione si puo' rimandare lo stesso filo con lo stesso id, anche dopo un riavvio dell'ospite.
   * Per liberare la copia originale, usare solo [AiAssistImportResult.confirmedIds].
   *
   * **R38 · FW-16 (2) · un filo importato non si apre con [openChatIntent].** L'esito dice solo lo stato di ogni filo, per
   * il suo [AiAssistImportThread.externalId] (l'id dell'app): **non** porta il nome segreto di una chat (`chatId`). Il filo
   * finisce nell'archivio delle conversazioni importate di PampAI (`AiAssistChatImporter`), che non e' il registro delle
   * chat del ponte; e [openChatIntent] apre solo una chat **del ponte**, pronta e di quest'app, con l'ambito `file` (chat
   * dei file) o `chat` (chat di testo del 5): PampAI controlla tutto in `AiAssistChatLink.resolve`, e con un id che non e'
   * una sua chat apre PampAI senza la chat. Un'app che importa i suoi fili (ambito `import`) li ritrova in PampAI, ma il
   * ponte oggi non ha un modo per aprirne uno da fuori, ne' per creare una chat con un turno gia' fatto senza chiamare il
   * modello: e' fuori dalla R38 (piano R38, § 4).
   */
  suspend fun importChats(threads: List<AiAssistImportThread>): AiAssistImportResult = withContext(io) {
    if (threads.isEmpty()) return@withContext AiAssistImportResult(emptyList())
    val host = when (val located = locate()) {
      is Located.Found -> located.host
      is Located.Missing -> return@withContext importRefused(threads, located.error)
    }
    val first = connector.open(host)
      ?: return@withContext importRefused(threads, AiAssistError(AiAssistError.NotInstalled))
    var connection: AiAssistConnection? = first
    try {
      val negotiation = first.call(AiAssistProtocol.METHOD_NEGOTIATE, AiAssistProtocol.negotiationRequest())
      if (negotiation !is AiAssistReply.Ok) return@withContext importRefused(threads, negotiation.error())
      val agreement = AiAssistProtocol.agreement(negotiation.json)
        ?: return@withContext importRefused(threads, AiAssistError(AiAssistError.NeedsUpdate))
      if (AiAssistProtocol.CAP_IMPORT !in agreement.capabilities || !AiAssistImportProtocol.supported(negotiation.json)) {
        return@withContext importRefused(threads, AiAssistError(AiAssistError.ImportUnsupported))
      }
      val duplicates = threads.groupingBy { it.externalId }.eachCount().filterValues { it > 1 }.keys
      AiAssistImportResult(threads.map { thread ->
        coroutineContext.ensureActive()
        val id = thread.externalId
        if (id in duplicates) {
          return@map AiAssistImportThreadResult(id, AiAssistImportStatus.Rejected, AiAssistError(AiAssistError.Failed, reason = "duplicate_id"))
        }
        val chunks = AiAssistImportProtocol.plan(thread)
          ?: return@map AiAssistImportThreadResult(id, AiAssistImportStatus.Rejected, AiAssistError(AiAssistError.Failed, reason = "invalid_thread"))
        val active = connection ?: connector.open(host)?.also { connection = it }
          ?: return@map AiAssistImportThreadResult(id, AiAssistImportStatus.Incomplete, AiAssistError(AiAssistError.NotInstalled))
        var result = importThreadOn(active, chunks)
        if (result.error?.code == AiAssistError.Interrupted) {
          active.close()
          connection = null
          // Una risposta puo' perdersi dopo il commit. Si ripete dall'inizio con la stessa impronta.
          coroutineContext.ensureActive()
          connector.open(host)?.let { retry ->
            connection = retry
            result = importThreadOn(retry, chunks)
            if (result.error?.code == AiAssistError.Interrupted) {
              retry.close()
              connection = null
            }
          }
        }
        result
      })
    } finally {
      connection?.close()
    }
  }

  private fun importRefused(threads: List<AiAssistImportThread>, error: AiAssistError): AiAssistImportResult =
    AiAssistImportResult(threads.map { AiAssistImportThreadResult(it.externalId, AiAssistImportStatus.Rejected, error) }, error)

  private suspend fun importThreadOn(
    connection: AiAssistConnection,
    chunks: List<AiAssistImportProtocol.Chunk>,
  ): AiAssistImportThreadResult {
    val id = chunks.first().header.externalId
    for (chunk in chunks) {
      currentCoroutineContext().ensureActive()
      val reply = connection.call(AiAssistProtocol.METHOD_IMPORT, AiAssistImportProtocol.json(chunk))
      val json = (reply as? AiAssistReply.Ok)?.json
      val error = if (reply is AiAssistReply.Ok) AiAssistImportProtocol.failureOf(json) else reply.error()
      val status = AiAssistImportProtocol.statusOf(json, chunk)
      if (error == null && !chunk.last && status == AiAssistImportProtocol.Status.Pending) continue
      val result = when {
        error?.code == AiAssistError.NotAuthorized || error?.code == AiAssistError.ImportUnsupported ||
          error?.code == AiAssistError.TooLarge || status == AiAssistImportProtocol.Status.Rejected -> AiAssistImportStatus.Rejected
        error == null && chunk.last && status == AiAssistImportProtocol.Status.Imported -> AiAssistImportStatus.Imported
        error == null && chunk.last && status == AiAssistImportProtocol.Status.AlreadyImported -> AiAssistImportStatus.AlreadyImported
        else -> AiAssistImportStatus.Incomplete
      }
      val resultError = if (result == AiAssistImportStatus.Incomplete || result == AiAssistImportStatus.Rejected) {
        error ?: AiAssistError(AiAssistError.Failed, reason = "invalid_response")
      } else null
      return AiAssistImportThreadResult(id, result, resultError)
    }
    return AiAssistImportThreadResult(id, AiAssistImportStatus.Incomplete, AiAssistError(AiAssistError.Interrupted))
  }

  private fun chatInfoOn(connection: AiAssistConnection, chatId: String): AiAssistChatInfo =
    when (val reply = connection.call(AiAssistProtocol.METHOD_CHAT, AiAssistProtocol.chatRequest(chatId))) {
      is AiAssistReply.Ok -> AiAssistProtocol.chatInfoOf(reply.json)
      else -> AiAssistChatInfo(false, error = reply.error())
    }

  /**
   * La guardia dell'app (§ 2.1): somma i tempi del file (apertura e trasferimento, se c'e' un file), la fila (una domanda
   * prima nella stessa chat), la risposta e la grazia. Oltre, l'app chiude da sola con `timeout`.
   */
  internal fun guardMillis(request: AiAssistRequest): Long {
    val limits = config.limits
    val answer = request.timeoutMillis.coerceIn(limits.minTimeoutMillis, limits.maxTimeoutMillis)
    val file = if (request.file != null) limits.fileOpenMillis + limits.fileTransferMillis else 0L
    val queue = if (request.chat is AiAssistChat.Existing) limits.fileOpenMillis + limits.fileTransferMillis + limits.maxTimeoutMillis else 0L
    return file + queue + answer + config.graceMillis
  }

  /**
   * L'Activity di PampAI che chiede il sì: la prima volta per usare PampAI da quest'app, e per la pagina se [page]
   * (**un foglio solo** per le due domande, F9.1b). Da aprire con `ActivityResultContracts.StartActivityForResult`
   * (solo cosi' PampAI sa dal sistema chi chiede); il risultato si legge con [AiAssistConsent.resultOf]. Null se
   * PampAI non c'e'. Un'app gia' rifiutata non viene richiesta: il foglio si chiude subito col «no». F9.13: con [file],
   * il sì per mandare il file aperto (il terzo). R38 · P-31c: e' un involucro di [consentIntent] coi bisogni, e da' lo
   * stesso Intent della R37.
   */
  fun consentIntent(page: Boolean = false, file: Boolean = false): Intent? =
    consentIntent(AiAssistConsent.legacyNeeds(page, file))

  /**
   * R38 · P-31c · L'Activity di PampAI che chiede i sì di [needs] in **un foglio solo** ([AiAssistConsentNeeds]: `page`,
   * `file`, `image_edit`, `images`, `web`, `gallery`, `transcribe`, `correct`); il sì per usare PampAI da quest'app si
   * chiede comunque la prima volta, senza dirlo. Per esempio, dopo `consent_required`: `consentIntent(error.needs)`.
   *
   * - Si apre con `StartActivityForResult`; la risposta si legge con [AiAssistConsent.resultOf] e
   *   [AiAssistConsentAnswer.state]. Null se PampAI non c'e'.
   * - **Chiedere non basta per avere**: PampAI chiede solo i bisogni per cui quest'app ha l'ambito nella sua tabella, e
   *   decide sempre dal suo registro. Un bisogno sconosciuto si ignora.
   * - Con un PampAI di prima: la pagina e il file restano negli extra di sempre, e i bisogni nuovi valgono «non chiesto»;
   *   la capacita' che li usa, li', non e' comunque concordata («Aggiorna PampAI»).
   * - Coi soli `page` e `file` l'Intent e' identico a quello di [consentIntent] della R37.
   */
  fun consentIntent(needs: Set<String>): Intent? = host()?.let {
    val intent = Intent(AiAssistConsent.ACTION).setPackage(it.packageName)
      .putExtra(AiAssistConsent.EXTRA_WITH_PAGE, AiAssistError.NeedsPage in needs)
      .putExtra(AiAssistConsent.EXTRA_WITH_FILE, AiAssistError.NeedsFile in needs)
    val extended = AiAssistConsentNeeds.Extended.filter { n -> n in needs }
    if (extended.isNotEmpty()) {
      val all = AiAssistConsentNeeds.All.filter { n -> n in needs && n != AiAssistError.NeedsApp }
      intent.putExtra(AiAssistConsent.EXTRA_NEEDS, all.toTypedArray())
    }
    intent
  }

  /**
   * R38 · P-31a · `result_release`: l'app ha copiato i risultati [ids] (col lettore, [AiAssistResultReader]) e PampAI
   * toglie il permesso e cancella i file. Si puo' ripetere. Vero se PampAI ha risposto; **falso senza chiamare** se PampAI
   * non ha concordato una capacita' che porta risultati (un PampAI di prima non riceve mai questo metodo: R-13), o se non
   * c'e'.
   */
  suspend fun releaseResults(ids: Collection<String>): Boolean = withContext(io) {
    if (ids.isEmpty()) return@withContext true
    val host = (locate() as? Located.Found)?.host ?: return@withContext false
    val connection = connector.open(host) ?: return@withContext false
    try {
      val agreement = (negotiateAgreement(connection) as? Negotiated.Agreed)?.agreement ?: return@withContext false
      if (!agreement.results) return@withContext false
      val reply = connection.call(AiAssistProtocol.METHOD_RESULT_RELEASE, AiAssistResultProtocol.releaseRequest(ids))
      reply is AiAssistReply.Ok && AiAssistProtocol.errorOf(reply.json) == null
    } finally {
      connection.close()
    }
  }

  /**
   * F9.13 · «Continua in PampAI» e «Apri PampAI» delle proposte: l'Activity di passaggio di PampAI, che apre la chat
   * [chatId] dentro «Dalle app» se e' di quest'app (§ 9). Da aprire con `StartActivityForResult`, cosi' PampAI sa dal
   * sistema chi chiede. Null se PampAI non c'e'.
   *
   * **R38 · FW-16 (2):** [chatId] e' il nome segreto di una chat **del ponte** (`AiAssistProgress.chatId`, `AiAssistTicket`),
   * pronta e di quest'app, con l'ambito `file` (chat dei file) o `chat` (chat di testo del 5). **Un filo importato con
   * [importChats] non si apre da qui**: l'importazione non da' un `chatId` (solo l'id dell'app,
   * [AiAssistImportThread.externalId]) e i fili importati stanno nell'archivio delle importazioni di PampAI, non fra le
   * chat del ponte. Con un id che non e' una chat del ponte di quest'app PampAI si apre senza la chat, senza dire altro.
   */
  fun openChatIntent(chatId: String): Intent? = host()?.let {
    Intent(AiAssistChatLink.ACTION).setPackage(it.packageName).putExtra(AiAssistChatLink.EXTRA_CHAT, chatId)
  }

  /**
   * «Installa PampAI» (F9.1b): Pampa Store alla pagina di PampAI, se lo Store c'e' ed e' firmato come l'app; uno Store
   * che non conosce ancora quella pagina si apre sulla sua prima pagina. Null se lo Store non c'e': l'app mostra
   * [AiAssistTexts.installHint]. Va usato solo per [AiAssistEntry.ActionInstall] e [AiAssistEntry.ActionUpdate], cioe'
   * quando PampAI non c'e' o e' vecchia: mai per un'app non autorizzata.
   */
  fun installIntent(): Intent? = install()

  /** «Apri PampAI» (per aggiungere una chiave, [AiAssistEntry.ActionOpen]); null se PampAI non c'e'. */
  fun openIntent(): Intent? = host()?.let { launch(it.packageName) }

  // ── F8.64 · la dettatura (K-01) ───────────────────────────────────────────────────────────────────────────

  /** F8.64: le dettature avviate da questo cliente (opId → stato), per [observeDictation] e [cancelDictation]. */
  private val dictations = ConcurrentHashMap<String, LiveDictation>()

  /** F8.64: gli opId che l'app ha annullato prima che PampAI li prendesse. */
  private val cancelledHere: MutableSet<String> = ConcurrentHashMap.newKeySet()

  /**
   * F8.64 · **Manda una dettatura** ad Aria, a registrazione finita: l'audio ([AiAssistDictationRequest.audio]) o il testo
   * del riconoscitore del telefono ([AiAssistDictationRequest.text]). Torna [AiAssistDictationStart.Started] (la si segue
   * con [observeDictation]; smettere di seguirla non la ferma) o [AiAssistDictationStart.Refused].
   *
   * Nell'ordine: PampAI con la firma giusta; la negoziazione: **senza il 5 e `assist_dictate`, nessun indirizzo e niente
   * mandato** (`needs_update` con `needs = [history]` o `[dictate]`); l'indirizzo usa e getta dell'audio (sola lettura,
   * una lettura, solo PampAI, scade col passo del trasferimento); `dictate` con l'identificativo dell'app. Se la risposta
   * si perde, si richiama **una volta** con lo stesso identificativo (PampAI scarta il doppione). Alla ricevuta dell'audio
   * l'indirizzo si chiude (il permesso si toglie) e la tastiera cancella il suo file. **Mai** una dettatura nuova da sola:
   * un esito pagato incerto ([AiAssistDictationProgress.spent]) non fa ripartire niente.
   */
  suspend fun dictate(request: AiAssistDictationRequest): AiAssistDictationStart = withContext(io) {
    checkDictation(request)
    val opId = request.opId
    fun refused(error: AiAssistError): AiAssistDictationStart {
      runCatching { request.audio?.source?.close() }
      return AiAssistDictationStart.Refused(opId, error)
    }
    if (opId in cancelledHere) return@withContext refused(AiAssistError(AiAssistError.Cancelled))
    val host = when (val l = locate()) {
      is Located.Found -> l.host
      is Located.Missing -> return@withContext refused(l.error)
    }
    var connection = connector.open(host) ?: return@withContext refused(AiAssistError(AiAssistError.NotInstalled))
    val agreement = when (val n = negotiateAgreement(connection)) {
      is Negotiated.Agreed -> n.agreement
      is Negotiated.Refused -> { connection.close(); return@withContext refused(n.error) }
    }
    // La negoziazione prima dell'audio: un PampAI che non sa la dettatura non riceve niente, nemmeno l'indirizzo.
    if (!agreement.history) { connection.close(); return@withContext refused(needsHistory()) }
    if (!agreement.dictate) { connection.close(); return@withContext refused(needsDictate()) }
    if (opId in cancelledHere) { connection.close(); return@withContext refused(AiAssistError(AiAssistError.Cancelled)) }
    val handle = try {
      request.audio?.let { attacher.offerAudio(it.source, host, config.limits.dictateTransferMillis) }
    } catch (e: AiAssistAttachmentRefused) {
      connection.close()
      return@withContext AiAssistDictationStart.Refused(opId, e.error)
    }
    val json = AiAssistDictationProtocol.dictateRequest(request, handle?.uri)
    val inbox = Channel<String>(Channel.UNLIMITED)
    val hostDied = CompletableDeferred<Unit>()
    val polled = config.pollIntervalMillis > 0
    fun dictateOn(c: AiAssistConnection) = c.call(
      AiAssistProtocol.METHOD_DICTATE, json,
      onBatch = if (polled) null else { batch -> inbox.trySend(batch) },
      onHostDied = { hostDied.complete(Unit) },
    )
    var reply = dictateOn(connection)
    if (reply is AiAssistReply.Failed) {
      // La risposta persa: una volta sola, lo stesso opId (PampAI scarta il doppione, non trascrive due volte).
      connection.close()
      connection = connector.open(host) ?: run { handle?.close(); return@withContext AiAssistDictationStart.Refused(opId, AiAssistError(AiAssistError.Interrupted)) }
      reply = dictateOn(connection)
    }
    val body = (reply as? AiAssistReply.Ok)?.json
    val error = if (reply is AiAssistReply.Ok) AiAssistProtocol.errorOf(body) else reply.error()
    if (error != null) {
      handle?.close()
      connection.close()
      return@withContext AiAssistDictationStart.Refused(opId, error)
    }
    val requestId = AiAssistProtocol.requestIdOf(body)
    if (requestId == null) {
      // Un doppione che PampAI non tiene piu': resta la sua ricevuta, senza contenuto. Niente riparte.
      handle?.close()
      connection.close()
      val status = body?.get("status") as? JsonObject ?: return@withContext AiAssistDictationStart.Refused(opId, AiAssistError(AiAssistError.Failed))
      val live = LiveDictation(opId, null, null)
      live.state.value = AiAssistDictationProtocol.progressOfReceipt(opId, status)
      live.closed = true
      dictations[opId] = live
      background.launch { delay(config.limits.keepMillis); dictations.remove(opId, live) }
      return@withContext AiAssistDictationStart.Started(opId, null)
    }
    val live = LiveDictation(opId, connection, handle)
    dictations[opId] = live
    live.job = background.launch {
      var endedHere = false
      try {
        live.state.value = live.assembler.progress
        endedHere = follow(connection, requestId, live.assembler, inbox, hostDied, polled, dictationGuardMillis()) { p ->
          // La ricevuta dell'audio: l'indirizzo si chiude subito e il permesso si toglie.
          if (p.audioReceived) live.handle?.close()
          live.state.value = p
        }
      } finally {
        live.handle?.close()
        val finished = live.assembler.finished
        if (!finished || endedHere) cancelDictationQuietly(connection, opId) else connection.close()
        live.state.value = live.assembler.progress
        live.closed = true
        background.launch { delay(config.limits.keepMillis); dictations.remove(opId, live) }
      }
    }
    AiAssistDictationStart.Started(opId, requestId)
  }

  /**
   * F8.64 · **Segue** una dettatura: gli stati interi, l'ultimo finito. Smettere di raccogliere non la ferma (la tastiera
   * nascosta, la finestra ricreata). Per una dettatura di un altro processo (la tastiera ricreata dopo una caduta) si
   * riaggancia con `dictate_status` finche' PampAI la tiene; poi l'esito dalla ricevuta, senza il testo.
   */
  fun observeDictation(opId: String): Flow<AiAssistDictationProgress> = flow {
    val live = dictations[opId]
    if (live != null) {
      emitAll(live.state.transformWhile { emit(it); !it.finished })
      return@flow
    }
    reattachDictation(opId) { emit(it) }
  }.flowOn(io)

  /**
   * F8.64 · Lo stato di una dettatura **adesso**, dal suo identificativo (`dictate_status`): per sapere dopo una caduta
   * se era stata presa, se e' finita e com'e' andata. Se PampAI non la conosce, [AiAssistDictationProgress.known] e' falso
   * (mai presa: niente speso).
   */
  suspend fun dictationStatus(opId: String): AiAssistDictationProgress = withContext(io) {
    dictations[opId]?.let { return@withContext it.state.value }
    val host = when (val l = locate()) {
      is Located.Found -> l.host
      is Located.Missing -> return@withContext AiAssistDictationProgress(opId, error = l.error)
    }
    val connection = connector.open(host) ?: return@withContext AiAssistDictationProgress(opId, error = AiAssistError(AiAssistError.NotInstalled))
    try {
      negotiatedForDictation(connection)?.let { return@withContext AiAssistDictationProgress(opId, error = it) }
      val r = connection.call(AiAssistProtocol.METHOD_DICTATE_STATUS, AiAssistDictationProtocol.statusRequest(opId))
      val body = (r as? AiAssistReply.Ok)?.json
      if (r !is AiAssistReply.Ok) return@withContext AiAssistDictationProgress(opId, error = r.error())
      when (val status = AiAssistDictationProtocol.statusOf(opId, body)) {
        is AiAssistDictationProtocol.Status.Final -> status.progress
        is AiAssistDictationProtocol.Status.Live -> AiAssistDictationAssembler(opId).also { it.add(status.events) }.progress
      }
    } finally {
      connection.close()
    }
  }

  /**
   * F8.64 · **Annulla** una dettatura. Prima che PampAI l'abbia presa, il cliente non la manda piu' e PampAI se lo ricorda
   * (una dettatura con lo stesso identificativo arrivata dopo si rifiuta prima di leggere: «annullata prima
   * dell'accettazione»); dopo, PampAI smette (il servizio si ferma, la copia dell'audio se ne va: «annullata dopo»).
   * Vero se PampAI l'ha fermata o se la ricorda annullata.
   */
  suspend fun cancelDictation(opId: String): Boolean = withContext(io) {
    val live = dictations[opId]
    if (live == null) cancelledHere += opId
    live?.handle?.close()
    val own = live?.connection?.takeUnless { live.closed }
    val connection = own ?: run {
      val host = (locate() as? Located.Found)?.host ?: return@withContext live == null
      connector.open(host) ?: return@withContext live == null
    }
    val reply = connection.call(AiAssistProtocol.METHOD_DICTATE_CANCEL, AiAssistDictationProtocol.cancelRequest(opId))
    if (own == null) connection.close()
    val body = (reply as? AiAssistReply.Ok)?.json
    body?.get("cancelled").let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content == "true" } || live == null
  }

  private suspend fun reattachDictation(opId: String, emit: suspend (AiAssistDictationProgress) -> Unit) {
    val assembler = AiAssistDictationAssembler(opId)
    val host = (locate() as? Located.Found)?.host ?: run { assembler.fail(AiAssistError(AiAssistError.NotInstalled)); emit(assembler.progress); return }
    val connection = connector.open(host) ?: run { assembler.fail(AiAssistError(AiAssistError.NotInstalled)); emit(assembler.progress); return }
    try {
      negotiatedForDictation(connection)?.let { assembler.fail(it); emit(assembler.progress); return }
      emit(assembler.progress)
      while (!assembler.finished) {
        val r = connection.call(AiAssistProtocol.METHOD_DICTATE_STATUS, AiAssistDictationProtocol.statusRequest(opId, assembler.last))
        if (r !is AiAssistReply.Ok) { assembler.fail(r.error()); emit(assembler.progress); return }
        when (val status = AiAssistDictationProtocol.statusOf(opId, r.json)) {
          is AiAssistDictationProtocol.Status.Final -> { emit(status.progress); return }
          is AiAssistDictationProtocol.Status.Live -> {
            if (assembler.add(status.events)) emit(assembler.progress)
            if (status.finished && assembler.finished) break
          }
        }
        delay(ReattachPollMillis)
      }
    } finally {
      connection.close()
    }
  }

  /** La negoziazione per la dettatura: null se si puo' chiedere, altrimenti l'errore («Aggiorna PampAI»). */
  private fun negotiatedForDictation(connection: AiAssistConnection): AiAssistError? = when (val n = negotiateAgreement(connection)) {
    is Negotiated.Refused -> n.error
    is Negotiated.Agreed -> when {
      !n.agreement.history -> needsHistory()
      !n.agreement.dictate -> needsDictate()
      else -> null
    }
  }

  /** La guardia dell'app per una dettatura: i tre passi (60 + 60 + 30 s) e la grazia. */
  internal fun dictationGuardMillis(): Long =
    config.limits.dictateTransferMillis + config.limits.dictateTranscribeMillis + config.limits.dictateCleanMillis + config.graceMillis

  /** Le regole della dettatura dalla parte dell'app, prima di parlare con PampAI. */
  private fun checkDictation(request: AiAssistDictationRequest) {
    require((request.audio != null) != (request.text != null)) { "una dettatura manda l'audio o il testo, uno dei due (F8.64)" }
    require(AiAssistDictation.validOpId(request.opId)) { "opId: 16–64 caratteri base64url (AiAssistDictation.newOpId())" }
    require(request.style in AiAssistDictation.Styles) { "lo stile e' uno di ${AiAssistDictation.Styles} (F8.64)" }
    require(AiAssistDictation.validLanguage(request.language)) { "la lingua e' un BCP-47 o \"auto\" (F8.64)" }
    if (request.style == AiAssistDictation.StyleCustom) {
      val clean = AiAssistWriting.cleanInstruction(request.instruction.orEmpty())
      require(clean.isNotEmpty() && clean.length <= AiAssistDictation.MaxInstructionChars) { "lo stile custom vuole un'istruzione di al piu' 500 caratteri" }
    } else {
      require(request.instruction == null) { "l'istruzione va solo con lo stile custom" }
    }
    request.text?.let { require(it.isNotBlank()) { "il testo della dettatura e' vuoto" } }
    request.audio?.let { require(it.size != null) { "l'audio della dettatura dice il suo peso (PampAI controlla il tetto prima di leggere)" } }
  }

  /** L'annullamento di una dettatura esce anche se chi segue e' stato cancellato, entro due secondi. */
  private suspend fun cancelDictationQuietly(connection: AiAssistConnection, opId: String) = withContext(NonCancellable) {
    val cleanup = CoroutineScope(SupervisorJob() + io)
    val job = cleanup.launch {
      try { connection.call(AiAssistProtocol.METHOD_DICTATE_CANCEL, AiAssistDictationProtocol.cancelRequest(opId)) } catch (_: Exception) { }
      connection.close()
    }
    withTimeoutOrNull(2_000L) { job.join() }
    Unit
  }

  /** F8.64: «PampAI va aggiornata» per la dettatura. */
  private fun needsDictate() = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsDictate))

  /** Una dettatura avviata da questo cliente: la connessione tenuta aperta, l'indirizzo dell'audio, gli stati. */
  private class LiveDictation(opId: String, val connection: AiAssistConnection?, val handle: AiAssistAttachmentHandle?) {
    val assembler = AiAssistDictationAssembler(opId)
    val state = MutableStateFlow(assembler.progress)
    @Volatile var job: Job? = null
    @Volatile var closed = false
  }

  private fun handle(assembler: AiAssistEventAssembler<*>, batch: String): Boolean {
    val parsed = AiAssistProtocol.batchOf(batch) ?: return false
    return assembler.add(parsed.events)
  }

  /**
   * F8.63: le regole del 5 dalla parte dell'app, prima di parlare con PampAI. Una domanda con un compito, uno stile o un
   * campo del 5 deve dire `history`; un'app che parla solo il 5 ([AiAssistClientConfig.requireHistory]) non manda
   * niente senza; la pagina non va nel 5; l'istruzione sta nei suoi 500 caratteri.
   */
  private fun filterKeyboardCapabilities(request: AiAssistRequest, agreement: AiAssistProtocol.Agreement): AiAssistRequest {
    val images = request.images?.takeIf { it.accept && agreement.has(AiAssistFeatures.Images) }
    val web = request.web?.takeIf { it.accept && agreement.has(AiAssistFeatures.Web) }
    return if (images === request.images && web === request.web) request else request.copy(images = images, web = web)
  }

  private fun checkV5(request: AiAssistRequest) {
    require(request.v5 || !request.needsV5) { "questa domanda usa il protocollo 5: dille history (none o full) (F8.63)" }
    require(request.v5 || !config.requireHistory) { "quest'app parla solo col protocollo 5: ogni domanda dice history (F8.63)" }
    if (!request.v5) return
    require(request.history in AiAssistRequest.Histories) { "history: none o full (F8.63)" }
    require(request.page == null) { "nel protocollo 5 la pagina non c'e' (F8.63)" }
    request.task.instruction?.let { require(AiAssistWriting.cleanInstruction(it).length <= AiAssistTask.MaxInstructionChars) { "l'istruzione sta in 500 caratteri" } }
  }

  /** F8.63: «PampAI va aggiornata» per il 5. */
  private fun needsHistory() = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsHistory))

  internal val clientIo: CoroutineDispatcher get() = io
  internal val clientBackground: CoroutineScope get() = background

  internal fun offerDictationAudio(source: AiAssistFileSource, host: AiAssistHostInfo, ttlMillis: Long): AiAssistAttachmentHandle =
    attacher.offerAudio(source, host, ttlMillis)

  /**
   * R38 · P-39 (R-14) · Apre una connessione persistente negoziata per [feature]: chi chiama la tiene aperta per
   * tutta la sessione e la chiude alla fine o all'errore.
   */
  internal suspend fun openFeature(feature: AiAssistFeature): Pair<AiAssistHostInfo, AiAssistConnection> = withContext(io) {
    val host = when (val located = locate()) {
      is Located.Found -> located.host
      is Located.Missing -> throw AiAssistException(located.error)
    }
    val connection = connector.open(host) ?: throw AiAssistException(AiAssistError(AiAssistError.NotInstalled))
    try {
      val negotiated = negotiateAgreement(connection)
      if (negotiated is Negotiated.Refused) throw AiAssistException(negotiated.error)
      val agreed = negotiated as Negotiated.Agreed
      if (!agreed.agreement.history) throw AiAssistException(needsHistory())
      if (!agreed.agreement.has(feature)) {
        if (feature.capability in agreed.denied) throw AiAssistException(AiAssistError(AiAssistError.NotAuthorized))
        throw AiAssistException(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(feature.needs)))
      }
      host to connection
    } catch (e: Throwable) {
      connection.close()
      throw e
    }
  }

  /** Trasporto delle capacità del 5. Mai ricreare o rimandare un lavoro dopo un errore del trasporto. */
  internal suspend fun <T> withFeature(
    feature: AiAssistFeature,
    run: suspend (AiAssistHostInfo, AiAssistConnection) -> T,
  ): T = withContext(io) {
    val host = when (val located = locate()) {
      is Located.Found -> located.host
      is Located.Missing -> throw AiAssistException(located.error)
    }
    val connection = connector.open(host) ?: throw AiAssistException(AiAssistError(AiAssistError.NotInstalled))
    try {
      val negotiated = negotiateAgreement(connection)
      if (negotiated is Negotiated.Refused) throw AiAssistException(negotiated.error)
      if (!(negotiated as Negotiated.Agreed).agreement.has(feature)) {
        if (feature.capability in negotiated.denied) throw AiAssistException(AiAssistError(AiAssistError.NotAuthorized))
        throw AiAssistException(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(feature.needs)))
      }
      run(host, connection)
    } finally { connection.close() }
  }

  private fun needsUntrusted() = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsUntrusted))

  private sealed interface Negotiated {
    class Agreed(val agreement: AiAssistProtocol.Agreement, val denied: List<String>) : Negotiated {
      constructor(agreement: AiAssistProtocol.Agreement) : this(agreement, emptyList())
    }
    class Refused(val error: AiAssistError) : Negotiated
  }

  /** La negoziazione `[5, 4, 3]` (R38: con le capacita' della tabella che conosce): cosa si e' concordato, o l'errore. */
  private fun negotiateAgreement(connection: AiAssistConnection): Negotiated =
    when (val reply = connection.call(AiAssistProtocol.METHOD_NEGOTIATE, AiAssistProtocol.negotiationRequest(features))) {
      is AiAssistReply.Ok -> AiAssistProtocol.agreement(reply.json, features)?.let { Negotiated.Agreed(it, runCatching { reply.json?.strings("denied").orEmpty() }.getOrDefault(emptyList())) } ?: Negotiated.Refused(AiAssistError(AiAssistError.NeedsUpdate))
      else -> Negotiated.Refused(reply.error())
    }

  /**
   * L'annullamento esce anche se chi raccoglie e' stato cancellato, e non lo fa aspettare piu' di due secondi: una
   * chiamata Binder puo' bloccarsi anche quando la coroutine e' cancellata (come `RemoteTool.cancelJob`).
   */
  private suspend fun cancelQuietly(connection: AiAssistConnection, requestId: String) = withContext(NonCancellable) {
    val cleanup = CoroutineScope(SupervisorJob() + io)
    val job = cleanup.launch {
      try { connection.call(AiAssistProtocol.METHOD_CANCEL, AiAssistProtocol.cancelRequest(requestId)) } catch (_: Exception) { }
      connection.close()
    }
    withTimeoutOrNull(2_000L) { job.join() }
    Unit
  }

  /** Una domanda avviata con [start] in questo processo: la connessione tenuta aperta, l'indirizzo, gli stati. */
  private class LiveTicket(val ticket: AiAssistTicket, val connection: AiAssistConnection, val handle: AiAssistAttachmentHandle?) {
    val assembler = AiAssistAssembler(chatId = ticket.chatId)
    val state = MutableStateFlow(assembler.progress)
    @Volatile var job: Job? = null
    @Volatile var closed = false
  }

  private object HostDied
  private object Idle

  /** F8.123: l'attesa del sì e' cominciata o finita: il tempo si conta in un altro modo. */
  private object Toggled

  internal sealed interface Located {
    data class Found(val host: AiAssistHostInfo) : Located
    data class Missing(val error: AiAssistError) : Located
  }
}

/** La risposta di una chiamata a PampAI, prima di leggerne il JSON. */
internal sealed interface AiAssistReply {
  class Ok(val json: JsonObject?) : AiAssistReply

  /** `SecurityException`: PampAI non si fida di quest'app (la firma, o un uid condiviso). */
  data object Denied : AiAssistReply

  /** Il provider non c'e' (PampAI disinstallata nel frattempo, o senza l'ospite). */
  data object Missing : AiAssistReply

  /** Il processo di PampAI e' morto, o la chiamata non e' andata. */
  data object Failed : AiAssistReply

  fun error(): AiAssistError = when (this) {
    is Ok -> AiAssistProtocol.errorOf(json) ?: AiAssistError(AiAssistError.Failed)
    Denied -> AiAssistError(AiAssistError.NotAuthorized)
    Missing -> AiAssistError(AiAssistError.NotInstalled)
    Failed -> AiAssistError(AiAssistError.Interrupted)
  }
}

/** Una connessione a PampAI per una domanda: le chiamate, e il canale di ritorno di `assist_ask`. */
internal interface AiAssistConnection {
  fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)? = null, onHostDied: (() -> Unit)? = null): AiAssistReply
  fun close()
}

internal fun interface AiAssistConnector {
  fun open(host: AiAssistHostInfo): AiAssistConnection?
}

/**
 * La connessione vera: un `ContentProviderClient` *unstable* (un ospite che muore non uccide l'app), tenuto aperto per
 * tutta la domanda (cosi' il processo di PampAI resta alla priorita' dell'app), e un [AiAssistReceiver] come canale.
 */
internal class AndroidConnector(private val context: Context) : AiAssistConnector {
  override fun open(host: AiAssistHostInfo): AiAssistConnection? {
    val client = runCatching { context.contentResolver.acquireUnstableContentProviderClient(host.authority) }.getOrNull() ?: return null
    return AndroidConnection(client, host)
  }

  private class AndroidConnection(private val client: ContentProviderClient, private val host: AiAssistHostInfo) : AiAssistConnection {
    private var token: IBinder? = null
    private var recipient: IBinder.DeathRecipient? = null

    override fun call(method: String, json: JsonObject, onBatch: ((String) -> Unit)?, onHostDied: (() -> Unit)?): AiAssistReply = try {
      val extras = Bundle().apply {
        putString(AiAssistProtocol.KEY_JSON, json.toString())
        if (onBatch != null) putBinder(AiAssistProtocol.KEY_CALLBACK, AiAssistReceiver(host.uid, onBatch))
      }
      val bundle = client.call(method, null, extras)
      if (bundle == null) AiAssistReply.Failed else {
        if (onHostDied != null) bundle.getBinder(AiAssistProtocol.KEY_TOKEN)?.let { watch(it, onHostDied) }
        AiAssistReply.Ok(AiAssistProtocol.parse(bundle.getString(AiAssistProtocol.KEY_JSON)))
      }
    } catch (e: SecurityException) {
      AiAssistReply.Denied
    } catch (e: DeadObjectException) {
      AiAssistReply.Failed
    } catch (e: Exception) {
      AiAssistReply.Failed
    }

    private fun watch(binder: IBinder, onHostDied: () -> Unit) {
      val r = IBinder.DeathRecipient { onHostDied() }
      try {
        binder.linkToDeath(r, 0)
        token = binder
        recipient = r
      } catch (e: Exception) {
        onHostDied()
      }
    }

    override fun close() {
      val t = token
      val r = recipient
      if (t != null && r != null) runCatching { t.unlinkToDeath(r, 0) }
      token = null
      recipient = null
      runCatching { client.close() }
    }
  }
}

/**
 * Il canale di ritorno, nell'app: un `Binder` che riceve gli invii di PampAI (transazioni a senso unico). Accetta solo
 * quelle che vengono dall'uid di PampAI e col segno giusto; il resto lo ignora.
 */
internal class AiAssistReceiver(private val hostUid: Int, private val onBatch: (String) -> Unit) : Binder() {
  override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
    if (code != AiAssistProtocol.CODE_EVENTS) return super.onTransact(code, data, reply, flags)
    // PampAI, o il nostro stesso processo (la galleria tiene l'ospite finto nell'APK).
    val from = getCallingUid()
    if (from != hostUid && from != android.os.Process.myUid()) return false
    if (data.readInt() != AiAssistProtocol.CALLBACK_MAGIC) return false
    data.readString()?.let(onBatch)
    return true
  }
}

/**
 * Come l'app trova PampAI e decide se fidarsi (come `StoreLocator` dell'Account Pampa): la precedenza (le build di
 * sviluppo provano prima PampAI di sviluppo), il provider dell'assistenza col meta-data, e **la stessa firma dell'app**.
 */
internal class AiAssistLocator(private val config: AiAssistClientConfig, devBuild: Boolean, private val probe: Probe) {
  private val dev = config.devBuild ?: devBuild

  interface Probe {
    fun installed(packageName: String): Boolean

    /** Il provider di [authority] se appartiene a [packageName]: il valore del meta-data dell'assistenza e l'uid. */
    fun provider(packageName: String, authority: String): Pair<Int, Int>?
    fun sameSignature(packageName: String): Boolean

    /** F10.13: le impronte SHA-256 dei certificati di [packageName] (per la firma di sviluppo). */
    fun certificates(packageName: String): Set<String> = emptySet()
  }

  fun candidates(): List<String> = listOfNotNull(config.devHostPackage?.takeIf { dev }, config.hostPackage).distinct()

  fun locate(): AiAssistClient.Located {
    var installedWithout = false
    var otherSignature = false
    for (pkg in candidates()) {
      if (!probe.installed(pkg)) continue
      if (!probe.sameSignature(pkg) && !devSigned(pkg)) { otherSignature = true; continue }
      val found = probe.provider(pkg, pkg + AiAssistProtocol.AUTHORITY_SUFFIX)
      if (found == null) { installedWithout = true; continue }
      val (version, uid) = found
      if (version < AiAssistProtocol.PROTOCOL) { installedWithout = true; continue }
      return AiAssistClient.Located.Found(AiAssistHostInfo(pkg, pkg + AiAssistProtocol.AUTHORITY_SUFFIX, uid))
    }
    // R37 · PN-06 · «c'e' ma ha un'altra firma» si distingue da «non c'e'» solo in una build di sviluppo; una build vera dà
    // sempre lo stesso `not_installed`, senza motivo (chi sta in produzione non scopre quali app altrui sono installate).
    // Un ospite con la firma giusta ma da aggiornare vince sul resto.
    val error = when {
      installedWithout -> AiAssistError(AiAssistError.NeedsUpdate)
      dev && otherSignature -> AiAssistError(AiAssistError.NotInstalled, reason = AiAssistError.ReasonSignatureMismatch)
      else -> AiAssistError(AiAssistError.NotInstalled)
    }
    return AiAssistClient.Located.Missing(error)
  }

  /**
   * F10.13: solo in una build di sviluppo dell'app, un ospite di [AiAssistClientConfig.devHostSigners] con una delle
   * impronte dell'elenco vale anche con un'altra firma (la PampAI di prova della galleria). Una build vera: mai.
   */
  private fun devSigned(packageName: String): Boolean {
    if (!dev) return false
    val expected = config.devHostSigners[packageName]?.map { it.lowercase().replace(":", "") }?.toSet() ?: return false
    return probe.certificates(packageName).any { it.lowercase() in expected }
  }

  companion object {
    fun isDebuggable(context: Context): Boolean = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    /**
     * Pampa Store alla pagina di PampAI ([AiAssistClient.installIntent]): lo Store di sviluppo prima, in una build di
     * sviluppo; solo uno Store con la firma dell'app; la sua pagina se la sa aprire, se no la sua prima pagina.
     */
    @Suppress("DEPRECATION")
    fun storeIntent(context: Context, config: AiAssistClientConfig, debuggable: Boolean): Intent? {
      val pm = context.packageManager
      val dev = config.devBuild ?: debuggable
      val stores = listOfNotNull(config.devStorePackage?.takeIf { dev }, config.storePackage).distinct()
      for (store in stores) {
        val installed = runCatching { pm.getPackageInfo(store, 0); true }.getOrDefault(false)
        if (!installed) continue
        val same = runCatching { pm.checkSignatures(context.packageName, store) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false)
        if (!same) continue
        val page = Intent(AiAssistClientConfig.StoreActionOpen).setPackage(store)
          .putExtra(AiAssistClientConfig.StoreExtraSection, AiAssistClientConfig.StoreSectionApp)
          .putExtra(AiAssistClientConfig.StoreExtraApp, config.hostPackage)
        if (runCatching { pm.resolveActivity(page, 0) }.getOrNull() != null) return page
        val home = runCatching { pm.getLaunchIntentForPackage(store) }.getOrNull() ?: continue
        return home.putExtra(AiAssistClientConfig.StoreExtraSection, AiAssistClientConfig.StoreSectionApp)
          .putExtra(AiAssistClientConfig.StoreExtraApp, config.hostPackage)
      }
      return null
    }

    @Suppress("DEPRECATION")
    fun systemProbe(context: Context): Probe = object : Probe {
      private val pm = context.packageManager

      override fun installed(packageName: String): Boolean = runCatching { pm.getPackageInfo(packageName, 0); true }.getOrDefault(false)

      override fun provider(packageName: String, authority: String): Pair<Int, Int>? {
        val info = runCatching { pm.resolveContentProvider(authority, PackageManager.GET_META_DATA) }.getOrNull()
          ?: runCatching {
            pm.getPackageInfo(packageName, PackageManager.GET_PROVIDERS or PackageManager.GET_META_DATA).providers
              ?.firstOrNull { p -> p.authority?.split(';')?.contains(authority) == true }
          }.getOrNull()
          ?: return null
        if (info.packageName != packageName) return null
        // Il valore del meta-data e' un numero; un manifest che lo scrive come testo vale lo stesso.
        val raw = info.metaData?.get(AiAssistProtocol.META_ASSIST_HOST)
        val version = (raw as? Number)?.toInt() ?: (raw as? String)?.trim()?.toIntOrNull() ?: 0
        return version to info.applicationInfo.uid
      }

      override fun sameSignature(packageName: String): Boolean =
        packageName == context.packageName ||
          runCatching { pm.checkSignatures(context.packageName, packageName) == PackageManager.SIGNATURE_MATCH }.getOrDefault(false)

      override fun certificates(packageName: String): Set<String> = AiAssistSigners.certificates(pm, packageName)
    }
  }
}
