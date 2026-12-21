package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * R38 · P-32 · **L'ospite della modifica delle foto** (`assist_image_edit`), il pezzo che PampAI riempie e passa
 * all'ospite (`AiAssistHost(results = …, parts = listOf(AiAssistImageEditHost(…)))`). Senza di lui la capacita' non si
 * offre e l'app mostra «Aggiorna PampAI» senza creare l'indirizzo della foto. Richiede il registro dei risultati (P-31a) e
 * il protocollo 5.
 *
 * **PampAI da':** il servizio ([editor]: modello, «Solo gratuiti», il sì, la chiamata), chi apre gli indirizzi
 * ([reader], `AiAssistContentFileReader`), lo spazio delle foto in arrivo ([temps]), le ricevute durevoli ([receipts], Room)
 * e il lavoro accelerato ([work], WorkManager). L'engine fa il resto.
 *
 * **La strada di una richiesta** (proposta P-32 § 7: prima si legge, poi il sì, poi il posto):
 * 1. i controlli senza la foto, **prima** di aprire l'indirizzo: tabella e ambito (`not_authorized`), consenso
 *    (`consent_required` con `[app, image_edit]`: un foglio solo), capacita' e protocollo (`needs_update`), PampAI pronta
 *    (`not_ready`), modello (`image_no_model`), «Solo gratuiti» (`image_free_only`), limiti (`busy`, `limit_reached`),
 *    istruzione e tipo (`too_large`, `file_unsupported`), peso dichiarato (`file_too_large`), l'indirizzo dell'app che
 *    chiama (`not_authorized`), il posto per il risultato (`no_space`);
 * 2. `accepted`, e subito la lettura di foto e maschera (`receiving`) col cancello: tetti **durante** la lettura, peso
 *    dichiarato, formato dai primi byte, misura e orientamento dall'intestazione; la maschera controllata (proporzioni,
 *    vuota). La foto non lascia il telefono: e' una copia locale;
 * 3. il sì, quando serve (A2 e A3 per la galleria, H2 e H4 per la tastiera), con un'attesa
 *    sua ([AiAssistImageEditLimits.confirmMillis]). Il «no» dà `cancelled` senza spesa.
 * 4. il posto: una modifica in corso in tutto, presa **dopo** il sì; in coda al piu' una per app e due in tutto, per 60 s;
 * 5. il lavoro accelerato ([work]): la ricevuta passa a `scheduled`; se Android non lo prende o non lo fa partire entro
 *    10 s, `busy` senza spesa. In [runWork], dopo [AiAssistImageEditor.prepare], la ricevuta passa a `editing` **prima della rete**, poi il
 *    servizio (120 s), la ricomposizione e la consegna (insieme al massimo 60 s), `done`.
 *    Dopo la risposta, lo stop di Android non interrompe la consegna. L'annullamento e la revoca restano validi.
 *
 * **La morte dell'app** non ferma una modifica presa (si riprende con `image_edit_status`, che riconsegna con un permesso
 * nuovo). Se PampAI si chiude, all'avvio recupera una foto già indicizzata. Senza foto la ricevuta incompleta
 * diventa `interrupted` (con la spesa se era in `editing`). Niente riparte da solo.
 *
 * **Niente contenuto fuori**: l'istruzione e la foto non vanno nei registri, nelle ricevute, nei `toString`, negli eventi;
 * nessun byte di immagine passa mai sul filo; la frase di un servizio non diventa mai un `reason`.
 */
class AiAssistImageEditHost(
  val editor: AiAssistImageEditor,
  val reader: AiAssistFileReader,
  val temps: AiAssistImageTemps,
  val receipts: AiAssistImageEditReceipts = InMemoryAiAssistImageEditReceipts(),
  val work: AiAssistImageEditWork? = null,
  val codec: AiAssistImageCodec = AiAssistBitmapImageCodec,
  val limits: AiAssistImageEditLimits = AiAssistImageEditLimits(),
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val wallClock: () -> Long = { System.currentTimeMillis() },
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val log: ((String) -> Unit)? = null,
  /** R38 · P-35 (H4): prime conferme per modelli a prezzo sconosciuto nella tastiera. */
  val approvals: AiAssistImageEditApprovals = InMemoryAiAssistImageEditApprovals(),
) : AiAssistHostPart() {
  /** La firma di P-32 (12 parametri), senza [approvals]: mantenuta per la compatibilita' binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    editor: AiAssistImageEditor,
    reader: AiAssistFileReader,
    temps: AiAssistImageTemps,
    receipts: AiAssistImageEditReceipts = InMemoryAiAssistImageEditReceipts(),
    work: AiAssistImageEditWork? = null,
    codec: AiAssistImageCodec = AiAssistBitmapImageCodec,
    limits: AiAssistImageEditLimits = AiAssistImageEditLimits(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
    wallClock: () -> Long = { System.currentTimeMillis() },
    io: CoroutineDispatcher = Dispatchers.IO,
    log: ((String) -> Unit)? = null,
  ) : this(editor, reader, temps, receipts, work, codec, limits, scope, clock, wallClock, io, log, InMemoryAiAssistImageEditApprovals())
  internal override val feature = AiAssistFeatures.ImageEdit
  private lateinit var host: AiAssistHost
  private val registry get() = checkNotNull(host.results)
  private val lock = Any()
  private val jobs = LinkedHashMap<String, Op>()

  /** Le modifiche che hanno il sì e aspettano il posto, in ordine. */
  private val queue = ArrayList<Op>()
  private val running = LinkedHashSet<Op>()

  private class Op(
    val key: String,
    val caller: AiAssistCaller,
    val request: AiAssistImageEditWire.Parsed,
    val requestId: String,
    val keyboard: Boolean,
    @Volatile var listener: AiAssistListener?,
    val touched: Boolean = false,
    val heldSource: AiAssistImageEditSource.Held? = null,
  ) {
    var seq = 0L
    var phase = AiAssistImageEdit.PhaseAccepted
    var spent = false
    var awaiting = false
    var confirmUri: String? = null
    var position: Int? = null
    var receivedBytes: Long? = null
    var width: Int? = null
    var height: Int? = null
    var imageDeleted = false
    var finished = false
    var error: AiAssistError? = null
    var result: AiAssistResult? = null
    var image: File? = null
    var maskFile: File? = null
    var info: AiAssistImageInfo? = null
    var mask: AiAssistMask? = null
    var caps: AiAssistImageEditCapabilities? = null
    var reservation: AiAssistResultReservation? = null
    var task: Job? = null
    var worker: Job? = null

    /** R39.1 · MG-35 · La consegna è ancora in corso, anche se la richiesta si è già chiusa con `delivery_timeout`. */
    var delivering = false
    val started = CompletableDeferred<Unit>()
    val ended = CompletableDeferred<Unit>()
    val slot = CompletableDeferred<Unit>()
    var abandoned = false
    var receipt: AiAssistImageEditReceipt? = null

    /** Il sì dato dall'utente vale solo per il servizio, il modello e il costo in [caps]. */
    var confirmed = false

    /** Quando e' entrata (l'ora dell'epoca): conta nei limiti anche prima che la ricevuta sia scritta. */
    var acceptedAt = 0L

    /** Quando e' finita (l'orologio monotono): dopo un minuto esce dalla memoria (resta la ricevuta). */
    var finishedAt = 0L

    /** Sono esistiti file in arrivo (la foto, la maschera): l'evento `image deleted` si manda una volta. */
    var hadInputs = false
  }

  override fun attach(host: AiAssistHost) {
    this.host = host
    require(host.results != null) { "assist_image_edit richiede il registro dei risultati (P-31a)" }
    // All'avvio di PampAI: via le foto rimaste da una caduta e quelle già scartate con indice illeggibile; le ricevute
    // prese e mai finite erano del processo di prima.
    runCatching { temps.cleanTemps() }
    sweepReleased()
    runCatching { receipts.removeBefore(wallClock() - limits.receiptMillis) }
    runCatching { receipts.all() }.getOrDefault(emptyList()).filter { it.accepted && !it.finished }.forEach {
      if (recover(it) != null) return@forEach
      // R40 · P-125: una ricevuta rimasta in `editing` con `spent = false` non è mai partita verso il modello/rete.
      runCatching { receipts.put(it.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted, spent = it.spent)) }
    }
  }

  /** L'indice durevole lega già pacchetto, opId e foto. Se la seconda scrittura fallisce si può usare
   * quell'abbinamento anche al riavvio, senza inventare un nuovo risultato o rinnovare il permesso qui. */
  private fun saveDone(receipt: AiAssistImageEditReceipt, op: Op? = null) {
    try {
      if (op == null) receipts.put(receipt) else advanceReceipt(op, receipt)
    } catch (_: Exception) {
      note("image_edit: ricevuta da completare dall'indice")
    }
  }

  /**
   * Le ricevute che [recover] può far rinascere con la loro foto, anche se all'avvio l'indice non era ancora disponibile, o il
   * vecchio ospite ha già scritto interrupted. R39.1 · MG-35 · Per queste un annullo o uno scarto si scrive anche senza sapere
   * quale foto è: con l'indice illeggibile non si trova, e senza il segno tornerebbe appena l'indice si rilegge.
   */
  private fun recoverable(r: AiAssistImageEditReceipt): Boolean = r.accepted && !r.released && r.spent &&
    (r.state == AiAssistImageEdit.StateEditing || (r.state == AiAssistImageEdit.StateFailed &&
      (r.outcome == AiAssistError.Interrupted || r.reason == AiAssistImageEdit.ReasonDeliveryTimeout ||
        (r.outcome == AiAssistError.NoSpace && r.resultId != null))))

  private fun recover(r: AiAssistImageEditReceipt, retryIndex: Boolean = false, forRelease: Boolean = false): AiAssistImageEditReceipt? {
    if (!::host.isInitialized || !recoverable(r)) return null
    val result = registry.forOp(r.packageName, r.opId).singleOrNull {
      it.kind == AiAssistResult.KindEdit && (r.resultId == null || r.resultId == it.id)
    } ?: return null
    // Per scartare basta il gettone, anche se la voce è solo in memoria. Non dare un permesso
    // e non scrivere una ricevuta di consegna nel mezzo di un annullamento.
    if (forRelease) return r.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.ResultGone,
      spent = true, reason = null, resultId = result.id, expiresAtMillis = result.expiresAtMillis)
    fun saved() = registry.savedEditFile(r.packageName, r.opId, result.id)
    val file = saved() ?: if (retryIndex) {
      // regrant ritenta anche la scrittura dell'indice. Solo nello stato richiesto dall'app con il sì.
      registry.regrant(r.packageName, result.id) ?: return null
      saved() ?: return null
    } else return null
    val info = if (r.width == null || r.height == null) runCatching { AiAssistImageHeader.read(head(file)) }.getOrNull() else null
    return r.copy(state = AiAssistImageEdit.StateDone, spent = true, outcome = null, reason = null,
      resultId = result.id, expiresAtMillis = result.expiresAtMillis, mime = result.mime,
      width = r.width ?: info?.shownWidth, height = r.height ?: info?.shownHeight).also { saveDone(it) }
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? {
    if (AiAssistPolicy.ScopeImageEdit !in entry.scopes) return null
    val caps = capabilities(caller)
    val reason = if (caps.ready) null else caps.reason?.let { AiAssistRedaction.reason(it) } ?: capsRefusal(caps).message()
    return AiAssistImageEditWire.scope(caps, consentOf(caller.packageName), limits, reason, maskAllowed = !entry.requiresHistory)
  }

  /** R40 · P-126 · Conserva `retryAfterMillis` anche per i rifiuti arrivati da `capabilities` (es. `limit_reached`). */
  private fun capsRefusal(caps: AiAssistImageEditCapabilities): AiAssistError {
    val code = caps.refusal?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady
    val retry = caps.retryAfterMillis?.takeIf { it > 0L }
    return AiAssistError(code, retryAfterMillis = retry)
  }

  /** Il sì per le foto come lo vede l'app: un «no» all'app o alle foto vale «no»; tutti e due sì, sì. */
  private fun consentOf(pkg: String): AiAssistConsentState {
    val states = listOf(host.needConsent(pkg, AiAssistError.NeedsApp), runCatching { host.needConsent(pkg, AiAssistError.NeedsImageEdit) }.getOrDefault(AiAssistConsentState.Denied))
    return when {
      AiAssistConsentState.Denied in states -> AiAssistConsentState.Denied
      states.all { it == AiAssistConsentState.Allowed } -> AiAssistConsentState.Allowed
      else -> AiAssistConsentState.NotAsked
    }
  }

  private fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities {
    val caps = runCatching { editor.capabilities(caller) }.getOrNull()
      ?: return AiAssistImageEditCapabilities(ready = false, refusal = AiAssistError.NotReady)
    return when (caps.cost) {
      AiAssistImageEdit.CostFree, AiAssistImageEdit.CostPaid, AiAssistImageEdit.CostUnknown -> caps
      else -> caps.copy(cost = AiAssistImageEdit.CostUnknown)
    }
  }

  internal override val methods: Map<String, AiAssistPartMethod> = mapOf(
    AiAssistImageEdit.MethodEdit to AiAssistPartMethod { caller, request, listener -> edit(caller, request, listener) },
    AiAssistImageEdit.MethodStatus to AiAssistPartMethod { caller, request, _ -> AiAssistHost.AskOutcome(status(caller, request), null) },
    AiAssistImageEdit.MethodCancel to AiAssistPartMethod { caller, request, _ -> AiAssistHost.AskOutcome(cancel(caller, request), null) },
    AiAssistImageEdit.MethodRelease to AiAssistPartMethod { caller, request, _ -> AiAssistHost.AskOutcome(release(caller, request), null) },
  )

  // ── image_edit ────────────────────────────────────────────────────────────────────────────────────────────

  private fun refuse(e: AiAssistError) = AiAssistHost.AskOutcome(AiAssistProtocol.errorResponse(e), null)

  private fun edit(caller: AiAssistCaller, json: JsonObject?, listener: AiAssistListener?): AiAssistHost.AskOutcome {
    val pkg = caller.packageName
    val keyboard = host.policy.entryFor(pkg)?.requiresHistory == true
    // 1–2. La tabella, l'ambito, il blocco e i sì (un foglio solo).
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))?.let { return refuse(it) }
    val r = try {
      AiAssistImageEditWire.parse(json, keyboard) ?: return refuse(AiAssistError(AiAssistError.Failed))
    } catch (e: AiAssistException) {
      return refuse(e.error)
    }
    val key = AiAssistImageEdit.receiptKey(pkg, r.opId)
    // 3. La capacita' vive nel 5, sempre senza storia.
    if (!host.supportsHistory || r.protocol != AiAssistProtocol.PROTOCOL_HISTORY.toLong()) {
      return refuse(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit)))
    }
    if (r.history != AiAssistRequest.HistoryNone) return refuse(AiAssistError(AiAssistError.Failed))
    // I doppioni, anche dopo un riavvio (la ricevuta); un annullamento arrivato prima la ferma prima di leggere.
    synchronized(lock) { jobs[key] }?.let { op ->
      if (listener != null && !op.finished) op.listener = listener
      return AiAssistHost.AskOutcome(duplicate(op.request.opId, op.requestId), null)
    }
    runCatching { receipts.get(key) }.getOrElse { return refuse(AiAssistError(AiAssistError.NotReady)) }?.let { old ->
      if (!old.accepted && old.outcome == AiAssistError.Cancelled) return refuse(AiAssistError(AiAssistError.Cancelled))
      return AiAssistHost.AskOutcome(duplicate(r.opId, null), null)
    }
    // 4. PampAI pronta.
    if (!host.readyForAssist()) return refuse(AiAssistError(AiAssistError.NotReady))
    sweepReceipts()
    // 5–6. Il modello e «Solo gratuiti», prima della rete.
    val caps = capabilities(caller)
    if (!caps.ready) return refuse(capsRefusal(caps))
    // R38 · P-35 (H4, V2-9, prova 31): prezzo sconosciuto con tetto in denaro -> price_unknown_with_cap prima di leggere.
    if (caps.cost == AiAssistImageEdit.CostUnknown && caps.spendingCapActive) {
      return refuse(AiAssistError(AiAssistError.PriceUnknownWithCap))
    }
    // 8–9. L'istruzione, i tipi e i pesi dichiarati.
    val instruction = r.instruction?.let { AiAssistImageEdit.cleanInstruction(it) }
    if (instruction.isNullOrEmpty()) return refuse(AiAssistError(AiAssistError.Failed))
    if (instruction.length > AiAssistImageEdit.MaxInstructionChars) return refuse(AiAssistError(AiAssistError.TooLarge))
    val image = r.image ?: return refuse(AiAssistError(AiAssistError.Failed))
    if (!AiAssistFileTypes.isPhoto(image.mime)) return refuse(AiAssistError(AiAssistError.FileUnsupported))
    if (r.output != AiAssistImageEdit.OutputSame && r.output != AiAssistFileTypes.Png && r.output != AiAssistFileTypes.Jpeg) {
      return refuse(AiAssistError(AiAssistError.FileUnsupported))
    }
    r.mask?.let { m ->
      if (m.size > limits.maskMaxBytes) return refuse(AiAssistError(AiAssistError.FileTooLarge, maxBytes = limits.maskMaxBytes))
    }
    if (image.size > limits.maxBytes) return refuse(AiAssistError(AiAssistError.FileTooLarge, maxBytes = limits.maxBytes))
    if (image.width.toLong() * image.height > limits.maxPixels) return refuse(AiAssistError(AiAssistError.FileTooLarge, reason = AiAssistImageEdit.ReasonPixels))
    // Gli indirizzi sono dell'app che chiama (il proprietario del provider, dal sistema).
    for (f in listOfNotNull(image, r.mask)) {
      val authority = authorityOf(f.uri)
      if (authority == null || runCatching { reader.providerOwner(authority) }.getOrNull() != pkg) return refuse(AiAssistError(AiAssistError.NotAuthorized))
    }
    val requestId = UUID.randomUUID().toString()
    // R40 · P-129: se il deposito delle ricevute è illeggibile non azzerare i tetti su lista vuota.
    val receiptsNow = runCatching { receipts.all().toList() }.getOrElse { return refuse(AiAssistError(AiAssistError.NotReady)) }
    val op = synchronized(lock) {
      // Sotto lo stesso lucchetto: i limiti e il posto. Due richieste insieme non passano entrambe dall'ultimo posto, e una
      // richiesta che sta ancora scrivendo la sua ricevuta conta gia' nei limiti al minuto e al giorno.
      pruneLocked()
      jobs[key]?.let { return AiAssistHost.AskOutcome(duplicate(it.request.opId, it.requestId), null) }
      limitRefusal(pkg, caps, receiptsNow)?.let { return refuse(it) }
      Op(key, caller, r, requestId, keyboard, listener).also {
        it.caps = caps
        it.acceptedAt = wallClock()
        jobs[key] = it
      }
    }
    when (val start = accept(op)) {
      is AiAssistImageEditStart.Refused -> return refuse(start.error)
      is AiAssistImageEditStart.Started -> if (start.duplicate) return AiAssistHost.AskOutcome(duplicate(r.opId, null), null)
    }
    val session = AiAssistHost.Session(requestId, caller, false, listener)
    return AiAssistHost.AskOutcome(buildJsonObject { put("requestId", requestId); put("opId", r.opId) }, session)
  }

  /**
   * R38 · P-35 § 6 (V2-3, V3-5) · Ingresso dell'ospite (`AiAssistHost.startImageEditFor`): avvia una modifica da
   * un'immagine gia' tenuta da `AiAssistImagesHost`, senza `fileOpenMillis` e con le regole H2/H4 per la tastiera.
   */
  internal fun startFor(
    caller: AiAssistCaller,
    source: AiAssistImageEditSource.Held,
    instruction: String,
    origin: String,
    touched: Boolean,
    opId: String,
    language: String,
  ): AiAssistImageEditStart {
    val pkg = caller.packageName
    fun refuseStart(e: AiAssistError) = AiAssistImageEditStart.Refused(opId, e)
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))?.let { return refuseStart(it) }
    if (!host.supportsHistory) return refuseStart(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit)))
    val imagesHost = host.parts.filterIsInstance<AiAssistImagesHost>().firstOrNull()
      ?: return refuseStart(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImages)))
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    synchronized(lock) { jobs[key] }?.let { return AiAssistImageEditStart.Started(opId, duplicate = true) }
    runCatching { receipts.get(key) }.getOrElse { return refuseStart(AiAssistError(AiAssistError.NotReady)) }?.let { old ->
      if (!old.accepted && old.outcome == AiAssistError.Cancelled) return refuseStart(AiAssistError(AiAssistError.Cancelled))
      return AiAssistImageEditStart.Started(opId, duplicate = true)
    }
    if (!host.readyForAssist()) return refuseStart(AiAssistError(AiAssistError.NotReady))
    sweepReceipts()
    val caps = capabilities(caller)
    if (!caps.ready) return refuseStart(capsRefusal(caps))
    if (caps.cost == AiAssistImageEdit.CostUnknown && caps.spendingCapActive) {
      return refuseStart(AiAssistError(AiAssistError.PriceUnknownWithCap))
    }
    val clean = AiAssistImageEdit.cleanInstruction(instruction)
    if (clean.isEmpty()) return refuseStart(AiAssistError(AiAssistError.Failed))
    if (clean.length > AiAssistImageEdit.MaxInstructionChars) return refuseStart(AiAssistError(AiAssistError.TooLarge))
    if (!imagesHost.hasHeldItem(pkg, source.resultId, source.itemId)) {
      return refuseStart(AiAssistError(AiAssistError.ResultGone))
    }

    val keyboard = host.policy.entryFor(pkg)?.requiresHistory == true
    val effectiveOrigin = when (origin) {
      AiAssistOrigin.Foreground -> AiAssistOrigin.Foreground
      AiAssistOrigin.Background -> AiAssistOrigin.Background
      else -> if (keyboard) AiAssistOrigin.Background else AiAssistOrigin.Foreground
    }
    val sourceKey = AiAssistImageEditWire.sourceKeyOf(source.resultId, source.itemId)
    val parsed = AiAssistImageEditWire.Parsed(
      opId = opId,
      protocol = AiAssistProtocol.PROTOCOL_HISTORY.toLong(),
      history = AiAssistRequest.HistoryNone,
      language = language,
      untrusted = touched,
      origin = effectiveOrigin,
      instruction = clean,
      image = null,
      mask = null,
      maskOrigin = null,
      output = AiAssistImageEdit.OutputSame,
      sourceKey = sourceKey,
    )
    val requestId = UUID.randomUUID().toString()
    // R40 · P-129: se il deposito delle ricevute è illeggibile non azzerare i tetti su lista vuota.
    val receiptsNow = runCatching { receipts.all().toList() }.getOrElse { return refuseStart(AiAssistError(AiAssistError.NotReady)) }
    val op = synchronized(lock) {
      pruneLocked()
      jobs[key]?.let { return AiAssistImageEditStart.Started(opId, duplicate = true) }
      limitRefusal(pkg, caps, receiptsNow)?.let { return refuseStart(it) }
      Op(key, caller, parsed, requestId, keyboard, listener = null, touched = touched, heldSource = source).also {
        it.caps = caps
        it.acceptedAt = wallClock()
        jobs[key] = it
      }
    }
    return accept(op)
  }

  /** Sia per gli indirizzi sia per le foto già in PampAI. Dopo l'ingresso in jobs, un annullo
   * si vede sulla ricevuta oppure ferma il lavoro in memoria. Nessuna lettura o scrittura sotto lock. */
  private fun accept(op: Op): AiAssistImageEditStart {
    val pkg = op.caller.packageName
    val opId = op.request.opId
    fun withdraw(error: AiAssistError?): AiAssistImageEditStart {
      op.reservation?.cancel()
      synchronized(lock) { if (jobs[op.key] === op) jobs.remove(op.key) }
      return if (error == null) AiAssistImageEditStart.Started(opId, duplicate = true)
      else AiAssistImageEditStart.Refused(opId, error)
    }
    when (val a = registry.admit(pkg, AiAssistResult.KindEdit, limits.outputMaxBytes, AiAssistError.NeedsImageEdit)) {
      is AiAssistResultAdmission.Refused -> return withdraw(a.error)
      is AiAssistResultAdmission.Admitted -> op.reservation = a.reservation
    }
    val receipt = AiAssistImageEditReceipt(op.key, pkg, opId, op.acceptedAt, AiAssistImageEdit.StateAccepted, sourceKey = op.request.sourceKey)
    try {
      receipts.get(op.key)?.let { old ->
        return withdraw(if (!old.accepted && old.outcome == AiAssistError.Cancelled) AiAssistError(AiAssistError.Cancelled) else null)
      }
      if (!advanceReceipt(op, receipt)) return withdraw(op.error ?: AiAssistError(AiAssistError.Cancelled))
    } catch (_: Exception) {
      return withdraw(AiAssistError(AiAssistError.Failed))
    }
    note("image_edit: presa")
    op.task = scope.launch { process(op) }
    return AiAssistImageEditStart.Started(opId, duplicate = false)
  }

  /**
   * R40 · Pulizia periodica delle ricevute scadute e delle foto nell'indice la cui ricevuta risulta gia' `released`
   * (ereditate da uno scarto con indice illeggibile dopo un riavvio).
   */
  fun sweep() {
    if (!::host.isInitialized) return
    runCatching { registry.sweep() }
    sweepReleased()
    val now = wallClock()
    synchronized(lock) { lastSweep = now }
    runCatching { receipts.removeBefore(now - limits.receiptMillis) }
  }

  /** Seguito R39.1: toglie dall'indice e dal disco le foto di modifiche la cui ricevuta risulta già `released`. */
  private fun sweepReleased() {
    if (!::host.isInitialized) return
    val all = runCatching { receipts.all().toList() }.getOrNull() ?: return
    for (r in all) {
      if (!r.released) continue
      val ids = buildSet {
        r.resultId?.let { add(it) }
        runCatching {
          registry.forOp(r.packageName, r.opId)
            .filter { it.kind == AiAssistResult.KindEdit }
            .forEach { add(it.id) }
        }
      }
      if (ids.isNotEmpty()) runCatching { registry.release(r.packageName, ids) }
    }
  }

  /** Le ricevute oltre le 24 ore se ne vanno, al piu' una volta all'ora (e all'avvio). */
  private fun sweepReceipts() {
    val now = wallClock()
    val due = synchronized(lock) { if (now - lastSweep < 3_600_000L) false else { lastSweep = now; true } }
    if (due) {
      sweepReleased()
      runCatching { receipts.removeBefore(now - limits.receiptMillis) }
    }
  }

  private var lastSweep = Long.MIN_VALUE / 2

  private fun authorityOf(uri: String): String? = uri.removePrefix("content://").substringBefore('/').takeIf { uri.startsWith("content://") && it.isNotEmpty() }

  private fun duplicate(opId: String, requestId: String?) = buildJsonObject {
    requestId?.let { put("requestId", it) }
    put("opId", opId)
    put("duplicate", true)
  }

  /**
   * I limiti, sotto il lucchetto: la coda (1+1 per app, 1+2 in tutto), le partenze al minuto e il tetto del giorno. Contano
   * le ricevute ([written], lette prima del lucchetto) **e** le richieste in memoria che non le hanno ancora scritte.
   */
  private fun limitRefusal(pkg: String, caps: AiAssistImageEditCapabilities, written: List<AiAssistImageEditReceipt>): AiAssistError? {
    val alive = jobs.values.filter { !it.finished }
    // Un posto già occupato da un'altra app non può essere contato una seconda volta per questa.
    val othersRunning = running.count { it.caller.packageName != pkg }
    if (alive.count { it.caller.packageName == pkg } >= limits.running - othersRunning + limits.queuePerApp ||
      alive.size >= limits.running + limits.queueTotal) {
      return AiAssistError(AiAssistError.Busy, retryAfterMillis = 5_000L)
    }
    val now = wallClock()
    val keys = HashSet<String>()
    val minuteStarts = ArrayList<Long>()
    val dayStarts = ArrayList<Long>()
    // R40 · P-123: il limite al minuto resta invariato (tutti gli accettati). Per il tetto del giorno contano solo:
    // operazioni vive, `spent = true`, e chiusure legate alla conferma («no» della persona, conferma scaduta o annullo
    // durante PhaseConfirming, anti-spam consenso); esclusi gli altri `spent = false` (`not_sent`, `busy`, annulli
    // prima della conferma, `cancelAll` pre-conferma e `Timeout` di `prepare`). Prima `jobs` (stato più fresco sotto lock).
    for (o in jobs.values) {
      if (o.caller.packageName == pkg && o.receipt?.accepted != false && keys.add(o.key)) {
        minuteStarts += o.acceptedAt
        if (!o.finished || o.spent || o.receipt?.reason == ReasonConfirmClosed) {
          dayStarts += o.acceptedAt
        }
      }
    }
    for (r in written) {
      if (r.packageName == pkg && r.accepted && keys.add(r.key)) {
        minuteStarts += r.atMillis
        if (!r.finished || r.spent || r.reason == ReasonConfirmClosed) {
          dayStarts += r.atMillis
        }
      }
    }
    val minute = minuteStarts.filter { it > now - 60_000L }
    if (minute.size >= limits.perMinute) return AiAssistError(AiAssistError.LimitReached, retryAfterMillis = (minute.min() + 60_000L - now).coerceAtLeast(1L))
    val day = dayStarts.filter { it > now - 86_400_000L }
    val cap = caps.perDay ?: limits.perDay
    if (day.size >= cap) return AiAssistError(AiAssistError.LimitReached, retryAfterMillis = (day.min() + 86_400_000L - now).coerceAtLeast(1L))
    return null
  }

  /**
   * L'istruzione esce subito. Dopo un minuto resta solo la ricevuta.
   *
   * R39.1 · MG-35 (MyCloud Gallery) · Non prima che la consegna sia finita davvero: alla scadenza può ancora scrivere la foto, e
   * chiede qui ([discardRequested]) se nel frattempo è arrivato un annullo, uno scarto o un «no». Senza il suo lavoro quel
   * segno non avrebbe dove stare, e la foto scartata si registrerebbe lo stesso.
   */
  private fun pruneLocked() {
    val now = clock()
    jobs.values.removeAll { it.finished && !it.delivering && now - it.finishedAt > KeepMillis && it.receipt != null }
  }

  // ── la strada: lettura, sì, posto, lavoro ──────────────────────────────────────────────────────────────────

  private suspend fun process(op: Op) {
    try {
      if (synchronized(lock) { op.finished }) return
      phase(op, AiAssistImageEdit.PhaseAccepted)
      phase(op, AiAssistImageEdit.PhaseReceiving)
      val readError = if (op.heldSource != null) {
        receiveHeld(op, op.heldSource)
      } else {
        try {
          withTimeout(limits.transferMillis) { receive(op) }
        } catch (e: TimeoutCancellationException) {
          AiAssistError(AiAssistError.FileUnreadable)
        }
      }
      if (readError != null) return fail(op, readError)
      val info = op.info!!
      event(op, AiAssistImageEditWire.TypeImage, mapOf("state" to AiAssistImageEditWire.ImageReceived, "bytes" to op.receivedBytes, "width" to info.shownWidth, "height" to info.shownHeight))
      // La maschera: proporzioni, vuota (prima del sì e del servizio), piena (come nessuna).
      withContext(io) { prepareMask(op) }?.let { return fail(op, it) }
      // Il sì: A2/A3 per MyCloud Gallery; H2/H4 per Fluid Keyboard (raffica > 3 in 5 min, toccata/untrusted,
      // non nata da un tocco / background, prima volta per modello `unknown`).
      val caps = op.caps!!
      val background = op.request.origin == AiAssistOrigin.Background
      val decision = confirmationDecision(op, caps)
      if (decision.needed) {
        val uri = runCatching { editor.confirmUri(op.caller.packageName, op.request.opId) }.getOrNull()
          ?.let(AiAssistImageEdit::validConfirmUri)
        synchronized(lock) {
          if (op.finished) return
          op.awaiting = true
          op.confirmUri = uri
          op.phase = AiAssistImageEdit.PhaseConfirming
        }
        event(op, AiAssistProtocol.TYPE_CONFIRM, mapOf(
          "confirmUri" to uri,
          "state" to AiAssistProtocol.CONFIRM_WAITING, "remainingMillis" to limits.editMillis, "confirmRemainingMillis" to limits.confirmMillis,
        ))
        val request = AiAssistImageEditConfirmation(
          op.caller, op.request.opId, caps.service, caps.model, caps.cost,
          op.request.untrusted || op.touched, background, decision.unknownPriceFirstTime,
        )
        val yes = try {
          withTimeoutOrNull(limits.confirmMillis) { editor.confirm(request) }
        } catch (_: CancellationException) {
          // La domanda può essere stata chiusa in PampAI mentre il lavoro è ancora attivo.
          coroutineContext.ensureActive()
          false
        } catch (e: Throwable) {
          false
        } finally {
          synchronized(lock) { op.awaiting = false; op.confirmUri = null }
        }
        event(op, AiAssistProtocol.TYPE_CONFIRM, mapOf("state" to AiAssistProtocol.CONFIRM_DONE))
        if (yes == null) return fail(op, AiAssistError(AiAssistError.Timeout), confirmClosed = true)
        if (!yes) return fail(op, AiAssistError(AiAssistError.Cancelled), confirmClosed = true)
        synchronized(lock) { op.confirmed = true }
        // R38 · P-35 (H4/V3-13): approva permanentemente un modello `unknown` SOLO quando l'utente ha effettivamente
        // visto e accettato il foglio H4/V3-13 («senza un limite di spesa»), mai su conferme puntuali (`touched`,
        // `background` o `raffica`). R40 · P-128: passa anche `opId`.
        if (decision.unknownPriceFirstTime) {
          runCatching { approvals.approve(op.caller.packageName, modelKey(caps), op.request.opId) }
        }
      }
      // Il posto, dopo il sì.
      if (!takeSlot(op)) return fail(op, AiAssistError(AiAssistError.Busy, retryAfterMillis = 5_000L))
      try {
        val scheduled = op.receipt!!.copy(state = AiAssistImageEdit.StateScheduled)
        try {
          if (!advanceReceipt(op, scheduled)) return
        } catch (_: Exception) {
          return fail(op, AiAssistError(AiAssistError.Failed))
        }
        // Il lavoro accelerato di PampAI, prima di ogni spesa (DROP_WORK_REQUEST).
        val queued = work?.let { w -> runCatching { w.enqueue(op.caller.packageName, op.request.opId) }.getOrDefault(false) }
          ?: run { scope.launch { runWork(op.caller.packageName, op.request.opId) }; true }
        if (!queued) return fail(op, AiAssistError(AiAssistError.Busy, retryAfterMillis = 60_000L))
        val started = withTimeoutOrNull(limits.workStartMillis) { op.started.await() }
        if (started == null) {
          val late = synchronized(lock) { if (op.started.isCompleted) false else { op.abandoned = true; true } }
          if (late) return fail(op, AiAssistError(AiAssistError.Busy, retryAfterMillis = 60_000L))
        }
        op.ended.await()
        // Il lavoratore e' uscito senza chiudere (fermato da WorkManager e non rilanciato, o rilanciato e rifiutato): la
        // modifica non resta in corso per sempre. Con la spesa se era gia' in `editing`.
        if (!synchronized(lock) { op.finished }) fail(op, AiAssistError(AiAssistError.Interrupted))
      } finally {
        freeSlot(op)
      }
    } catch (e: CancellationException) {
      // Fermata da fuori (annullata, revocata) o il processo che chiude: la ricevuta la scrive chi ferma.
      throw e
    } catch (e: Throwable) {
      // Mai un errore fuori dalla coroutine (in PampAI chiuderebbe il processo): un esito pulito, senza nuova spesa.
      fail(op, errorOf(e))
    } finally {
      cleanInputs(op)
    }
  }

  private data class ConfirmDecision(val needed: Boolean, val unknownPriceFirstTime: Boolean = false)

  private fun modelKey(caps: AiAssistImageEditCapabilities): String = "${caps.service.orEmpty()}|${caps.model.orEmpty()}"

  /**
   * Regola del sì:
   * - **MyCloud Gallery** (`!keyboard`): A2/A3 (conferma ogni volta con modelli a pagamento o `unknown`, `untrusted`, `background`);
   * - **Fluid Keyboard** (`keyboard`): H2/H4 (nessun sì dopo il consenso all'app, salvo raffica > 3 in 5 min, domanda
   *   toccata/`untrusted`, origine non `foreground`, o prima volta per un modello `unknown`).
   */
  private fun confirmationDecision(op: Op, caps: AiAssistImageEditCapabilities): ConfirmDecision {
    val background = op.request.origin == AiAssistOrigin.Background
    val untrusted = op.request.untrusted || op.touched
    if (!op.keyboard) {
      val paid = caps.cost != AiAssistImageEdit.CostFree
      return ConfirmDecision(needed = paid || untrusted || background)
    }
    val burst = isKeyboardBurst(op)
    val unknownFirst = caps.cost == AiAssistImageEdit.CostUnknown && !runCatching {
      approvals.isApproved(op.caller.packageName, modelKey(caps))
    }.getOrDefault(false)
    val needed = burst || untrusted || background || unknownFirst
    return ConfirmDecision(needed = needed, unknownPriceFirstTime = unknownFirst && !burst && !untrusted && !background)
  }

  /** Vero se ci sono gia' almeno [AiAssistImageEditLimits.keyboardBurstCount] (3) modifiche della tastiera nella finestra di 5 min. */
  private fun isKeyboardBurst(op: Op): Boolean {
    val pkg = op.caller.packageName
    val cutoff = op.acceptedAt - limits.keyboardBurstWindowMillis
    val written = runCatching { receipts.all().toList() }.getOrElse { return true }
    val keys = HashSet<String>()
    var count = 0
    for (r in written) {
      if (r.packageName != pkg || r.key == op.key || !r.accepted) continue
      if (r.state == AiAssistImageEdit.StateFailed && r.outcome == AiAssistError.Cancelled && !r.spent) continue
      if (r.atMillis > cutoff && r.atMillis <= op.acceptedAt && keys.add(r.key)) count++
    }
    synchronized(lock) {
      for (o in jobs.values) {
        if (o.caller.packageName != pkg || o.key == op.key) continue
        if (o.finished && o.error?.code == AiAssistError.Cancelled && !o.spent) continue
        if (o.acceptedAt > cutoff && o.acceptedAt <= op.acceptedAt && keys.add(o.key)) count++
      }
    }
    return count >= limits.keyboardBurstCount
  }

  /** Legge l'immagine di partenza da `AiAssistImagesHost` (P-35 § 6, senza `fileOpenMillis`). */
  private suspend fun receiveHeld(op: Op, source: AiAssistImageEditSource.Held): AiAssistError? {
    val imagesHost = host.parts.filterIsInstance<AiAssistImagesHost>().firstOrNull()
      ?: return AiAssistError(AiAssistError.ResultGone)
    val fetched = try {
      imagesHost.fetchForEdit(op.caller, source.resultId, source.itemId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      return e.error
    } catch (_: Throwable) {
      return AiAssistError(AiAssistError.ImageFetchFailed, reason = AiAssistImages.FetchNetwork)
    }
    val f = temps.newTemp()
    try {
      withContext(io) { f.writeBytes(fetched.bytes) }
    } catch (_: Exception) {
      runCatching { f.delete() }
      return AiAssistError(AiAssistError.FileUnreadable)
    }
    synchronized(lock) {
      op.image = f
      op.hadInputs = true
      op.info = fetched.info
      op.receivedBytes = fetched.bytes.size.toLong()
    }
    return null
  }

  /** Un errore inatteso come esito: la memoria finita e' una foto troppo grande per il telefono; il resto `failed`. */
  private fun errorOf(e: Throwable): AiAssistError =
    if (e is OutOfMemoryError) AiAssistError(AiAssistError.FileTooLarge, reason = AiAssistImageEdit.ReasonMemory) else AiAssistError(AiAssistError.Failed)

  /** Legge foto e maschera dagli indirizzi dell'app, col cancello. Null: tutto bene. */
  private suspend fun receive(op: Op): AiAssistError? {
    val image = op.request.image!!
    val f = temps.newTemp()
    synchronized(lock) { op.image = f; op.hadInputs = true }
    val err = read(image, f, limits.maxBytes) ?: run {
      val head = withContext(io) { head(f) }
      val info = AiAssistImageHeader.read(head) ?: return AiAssistError(AiAssistError.FileUnsupported)
      if (!AiAssistFileTypes.matches(image.mime, info.type)) return AiAssistError(AiAssistError.FileUnsupported)
      if (info.pixels > limits.maxPixels || maxOf(info.width, info.height) > limits.maxLongSide) {
        return AiAssistError(AiAssistError.FileTooLarge, reason = AiAssistImageEdit.ReasonPixels)
      }
      synchronized(lock) { op.info = info; op.receivedBytes = f.length() }
      null
    }
    if (err != null) return err
    val mask = op.request.mask ?: return null
    val m = temps.newTemp()
    synchronized(lock) { op.maskFile = m; op.hadInputs = true }
    read(mask, m, limits.maskMaxBytes)?.let { return it }
    val info = AiAssistImageHeader.read(withContext(io) { head(m) })
    if (info == null || info.type != AiAssistFileTypes.Sniffed.Png) return AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMask)
    if (info.pixels > limits.maxPixels) return AiAssistError(AiAssistError.FileTooLarge, reason = AiAssistImageEdit.ReasonPixels)
    return null
  }

  private fun head(f: File): ByteArray = f.inputStream().use { input ->
    val buf = ByteArray(minOf(f.length(), AiAssistImageHeader.HeadBytes.toLong()).toInt())
    var n = 0
    while (n < buf.size) { val k = input.read(buf, n, buf.size - n); if (k < 0) break; n += k }
    buf.copyOf(n)
  }

  /** Una read bloccante non osserva la cancellazione. Chi aspetta chiude il descrittore anche a lettura ferma.
   * Il lettore tardivo non trattiene il lavoro né ne cambia lo stato e chiude anche una open tornata dopo il limite. */
  private suspend fun read(file: AiAssistImageEditWire.File, to: File, max: Long): AiAssistError? {
    val current = AtomicReference<AiAssistIncoming?>()
    fun close() { current.getAndSet(null)?.let { runCatching { it.close() } } }
    val transfer = scope.async(io) {
      val incoming = try { reader.open(file.uri) } catch (_: SecurityException) {
        return@async AiAssistError(AiAssistError.NotAuthorized)
      } catch (_: Exception) {
        return@async AiAssistError(AiAssistError.FileUnreadable)
      }
      current.set(incoming)
      try {
        coroutineContext.ensureActive()
        copy(incoming, to, file.size, max)
      } finally {
        close()
        if (!isActive) runCatching { to.delete() }
      }
    }
    return try {
      transfer.await()
    } finally {
      transfer.cancel()
      close()
    }
  }

  private suspend fun copy(incoming: AiAssistIncoming, to: File, size: Long, max: Long): AiAssistError? {
    try {
      var count = 0L
      to.outputStream().use { out ->
        val buf = ByteArray(64 * 1024)
        while (true) {
          coroutineContext.ensureActive()
          val n = incoming.stream.read(buf)
          if (n < 0) break
          count += n
          if (count > max) return AiAssistError(AiAssistError.FileTooLarge, maxBytes = max)
          if (count > size) return AiAssistError(AiAssistError.FileChanged)
          out.write(buf, 0, n)
        }
      }
      incoming.checkError()
      if (count != size) return AiAssistError(AiAssistError.FileChanged)
      return null
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      return AiAssistError(AiAssistError.FileUnreadable)
    }
  }

  /**
   * La misura su cui si lavora con la maschera: quella che il codec da' riducendo **in lettura** di potenze di due finche' i
   * pixel stanno in [AiAssistImageEditLimits.maxOutputPixels] (`inSampleSize`). Il tetto protegge cosi' la memoria della
   * decodifica, non solo il risultato: una foto da 50 MP (8000×6000) si lavora a 4000×3000.
   */
  private fun workSize(info: AiAssistImageInfo): Pair<Int, Int> = AiAssistImageOps.sampled(info.shownWidth, info.shownHeight, limits.maxOutputPixels)

  private fun prepareMask(op: Op): AiAssistError? {
    val m = op.maskFile ?: return null
    val info = op.info!!
    val headerInfo = AiAssistImageHeader.read(head(m))
    if (headerInfo == null || !AiAssistCompositor.sameProportions(headerInfo.width, headerInfo.height, info.shownWidth, info.shownHeight, AiAssistCompositor.MaskTolerance)) {
      return if (headerInfo == null) AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMask)
      else AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMaskSize)
    }
    val (w, h) = workSize(info)
    // La maschera si decodifica gia' ridotta alla misura di lavoro (mai la sua misura piena: fino a 50 MP).
    val raster = try { codec.decode(m.readBytes(), w.toLong() * h) } catch (e: OutOfMemoryError) {
      return AiAssistError(AiAssistError.FileTooLarge, reason = AiAssistImageEdit.ReasonMemory)
    } catch (e: Exception) {
      return AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMask)
    }
    val decoded = AiAssistMask.of(raster, headerInfo.pngAlpha)
    if (decoded.empty) return AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonMaskEmpty)
    if (decoded.full) {
      synchronized(lock) { op.mask = null }
    } else {
      // Ridotta con la regola «vero se un pixel della sua area lo e'»: una zona sottile non sparisce. Poi di nuovo vuota?
      val mask = decoded.resize(w, h)
      if (mask.empty) return AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonMaskEmpty)
      synchronized(lock) { op.mask = mask }
    }
    runCatching { m.delete() }
    return null
  }

  private suspend fun takeSlot(op: Op): Boolean {
    synchronized(lock) {
      if (op.finished) return false
      if (running.size < limits.running && queue.isEmpty()) { running += op; return true }
      // Durante la lettura o la conferma il posto libero può essere andato a un'altra app.
      if (queue.size >= limits.queueTotal || queue.count { it.caller.packageName == op.caller.packageName } >= limits.queuePerApp) return false
      queue += op
      op.position = queue.size
      op.phase = AiAssistImageEdit.PhaseQueued
    }
    event(op, AiAssistProtocol.TYPE_PHASE, mapOf("phase" to AiAssistImageEdit.PhaseQueued, "position" to op.position))
    val got = withTimeoutOrNull(limits.queueMillis) { op.slot.await() }
    if (got == null) {
      synchronized(lock) {
        if (op in running) return true
        queue -= op
        renumberLocked()
      }
      return false
    }
    return true
  }

  private fun freeSlot(op: Op) {
    val next = synchronized(lock) {
      queue -= op
      if (!running.remove(op)) { renumberLocked(); return }
      val first = queue.removeFirstOrNull()
      if (first != null) running += first
      renumberLocked()
      first
    }
    next?.slot?.complete(Unit)
  }

  private fun renumberLocked() { queue.forEachIndexed { i, o -> o.position = i + 1 } }

  // ── il lavoro (P-31a: prima la ricevuta, poi la rete; mai riprovare) ───────────────────────────────────────

  /** Una scrittura lenta può incrociare l'annullamento. Non trattenere il lock durante la scrittura.
   * Se la chiusura è arrivata nel frattempo, deve restare per ultima anche sul disco. */
  private fun advanceReceipt(op: Op, next: AiAssistImageEditReceipt): Boolean {
    if (synchronized(lock) { op.finished }) return false
    receipts.put(next)
    val closed = synchronized(lock) {
      if (!op.finished) {
        op.receipt = next
        op.spent = next.spent
        return true
      }
      op.receipt
    }
    closed?.let { receipts.put(it) }
    return false
  }

  /**
   * R38 · P-32 · **Il lavoratore** (V3-1): lo chiama il `doWork` del lavoro accelerato di PampAI, con pacchetto e `opId`.
   * Se il lavoratore precedente non è ancora terminato, il secondo esce con `Failure` senza interferire.
   * Se la ricevuta è già in `editing` (o spesa), recupera la foto indicizzata o chiude `interrupted` senza nuova spesa. Se è
   * finita, o se la modifica non e' di questo processo (PampAI riavviata: l'istruzione e la foto non c'erano piu'), torna
   * [AiAssistImageEditWorkResult.Failure]. Altrimenti scrive `editing` **prima** della rete, chiama il servizio, ricompone e
   * consegna. Torna `Success` solo col risultato consegnato. **Mai «riprova»**: `Result.failure()`, non `Result.retry()`.
   */
  suspend fun runWork(packageName: String, opId: String): AiAssistImageEditWorkResult {
    val key = AiAssistImageEdit.receiptKey(packageName, opId)
    // Anche un Job già cancellato può stare completando la consegna. Non aspettare una sua scrittura.
    if (synchronized(lock) { jobs[key]?.worker?.isCompleted == false }) return AiAssistImageEditWorkResult.Failure
    val receipt = runCatching { receipts.get(key) }.getOrNull() ?: return AiAssistImageEditWorkResult.Failure
    if (receipt.finished) return AiAssistImageEditWorkResult.Failure
    val alreadyEditing = receipt.state == AiAssistImageEdit.StateEditing || receipt.spent
    var relaunched: Op? = null
    val op = synchronized(lock) {
      val o = jobs[key]
      // Un altro lavoratore può avere preso il posto durante la lettura della ricevuta.
      if (o != null && (o.finished || o.worker?.isCompleted == false)) return AiAssistImageEditWorkResult.Failure
      if (alreadyEditing || o == null || o.abandoned) null
      else if (o.started.isCompleted) { relaunched = o; null }
      else o.also { it.started.complete(Unit); it.worker = coroutineContext[Job] }
    }
    if (alreadyEditing) {
      if (recover(receipt) != null) return AiAssistImageEditWorkResult.Failure
      // Un lavoratore rilanciato dopo la morte del processo: chiude, senza richiamare il servizio.
      // R40 · P-125: conserva `receipt.spent` senza forzarlo a true se non era mai partito verso la rete.
      runCatching { receipts.put(receipt.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted, spent = receipt.spent)) }
      synchronized(lock) { jobs[key] }?.let { fail(it, AiAssistError(AiAssistError.Interrupted)) }
      note("image_edit: lavoratore rilanciato, chiusa senza servizio")
      return AiAssistImageEditWorkResult.Failure
    }
    relaunched?.let {
      // Rilanciato nello stesso processo prima della rete (WorkManager l'aveva fermato): si chiude, senza spesa e senza rete.
      stop(it, AiAssistError(AiAssistError.Interrupted))
      note("image_edit: lavoratore rilanciato prima della rete, chiusa")
      return AiAssistImageEditWorkResult.Failure
    }
    if (op == null) {
      // La modifica non e' di questo processo (o non ha piu' il posto): niente rete. La ricevuta qui e' `accepted` o
      // `scheduled` (una ricevuta in `editing` l'ha chiusa il ramo sopra, con la spesa): non e' mai stata spesa.
      if (synchronized(lock) { jobs[key] } == null) {
        runCatching { receipts.put(receipt.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted, spent = false)) }
      }
      return AiAssistImageEditWorkResult.Failure
    }
    return try {
      editNow(op, AiAssistImageEdit.cleanInstruction(op.request.instruction.orEmpty()))
      if (op.result != null) AiAssistImageEditWorkResult.Success else AiAssistImageEditWorkResult.Failure
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      fail(op, errorOf(e))
      AiAssistImageEditWorkResult.Failure
    } finally {
      op.ended.complete(Unit)
    }
  }

  /** Cosa si manda al servizio: la foto o il ritaglio, gia' pronti; e, con la maschera, cosa serve per ricomporre. */
  private class Plan(
    val image: ByteArray,
    val mime: String,
    val width: Int,
    val height: Int,
    val mask: ByteArray?,
    val maskMode: String?,
    val original: AiAssistRaster?,
    val rect: AiAssistImageOps.Rect?,
  )

  private suspend fun editNow(op: Op, instruction: String) {
    // La guardia all'invio (PA-06): il modello effettivo di adesso, prima della rete.
    val caps = capabilities(op.caller)
    if (!caps.ready) return fail(op, capsRefusal(caps))
    if (caps.cost == AiAssistImageEdit.CostUnknown && caps.spendingCapActive) {
      return fail(op, AiAssistError(AiAssistError.PriceUnknownWithCap))
    }
    // A2 / H2 / H4 / PA-06 all'invio: il costo, il servizio e il modello di adesso contro quelli del sì. Un modello
    // passato da gratuito a pagamento, un cambio servizio o un modello `unknown` non approvato sullo stesso servizio
    // dopo l'accettazione non partono senza un sì nuovo.
    val accepted = op.caps!!
    val decisionNow = confirmationDecision(op, caps)
    val stale = decisionNow.needed && !synchronized(lock) { op.confirmed }
    if (stale || accepted.service != caps.service || accepted.model != caps.model || accepted.cost != caps.cost) {
      return fail(op, AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonModelChanged))
    }
    val plan = try {
      withContext(io) { plan(op, caps) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      return fail(op, e.error)
    } catch (e: OutOfMemoryError) {
      return fail(op, errorOf(e))
    } catch (e: Exception) {
      return fail(op, AiAssistError(AiAssistError.FileUnsupported))
    }
    val fence = AiAssistWriting.newFence()
    val prompt = if (op.request.untrusted) "<request-$fence>\n$instruction\n</request-$fence>" else instruction
    val call = AiAssistImageEditCall(op.caller, op.request.opId, instruction, prompt, plan.image, plan.mime,
      plan.width, plan.height, plan.mask, plan.maskMode, op.request.untrusted, accepted.service, accepted.model, accepted.cost)
    val out = try {
      withTimeout(limits.editMillis) { editor.prepare(call) }?.let { return fail(op, editorError(it)) }
      coroutineContext.ensureActive()
      // Prima la ricevuta, poi la rete (V3-1). La preparazione locale non ha speso.
      val editing = op.receipt!!.copy(state = AiAssistImageEdit.StateEditing, spent = true,
        service = call.service, model = call.model, cost = call.cost)
      try {
        if (!advanceReceipt(op, editing)) return
      } catch (_: Exception) {
        return fail(op, AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonNotSent))
      }
      phase(op, AiAssistImageEdit.PhaseEditing, spent = true)
      withTimeout(limits.editMillis) { editor.edit(call) }
    } catch (e: TimeoutCancellationException) {
      deleteInputs(op)
      return fail(op, AiAssistError(AiAssistError.Timeout))
    } catch (e: CancellationException) {
      deleteInputs(op)
      throw e
    } catch (e: AiAssistException) {
      deleteInputs(op)
      return fail(op, editorError(e.error))
    } catch (e: Throwable) {
      deleteInputs(op)
      return fail(op, AiAssistError(AiAssistError.Failed))
    }
    // La rete è finita. Il lavoro di Android può essere fermato, ma la foto può già essere costata.
    // La copia e il codec sono bloccanti. Il tempo limita l'attesa anche se l'I/O non risponde
    // alla cancellazione. Un annullo esplicito sveglia l'attesa tramite ended e chiude l'operazione.
    val finished = withContext(NonCancellable) {
      withTimeoutOrNull(DeliveryMillis) {
        synchronized(lock) { op.delivering = true }
        val delivery = scope.async(io) { deliver(op, plan, caps, out) }
        // Vale anche se lo scope è già chiuso e il blocco non parte mai: il segno non resta acceso per sempre.
        delivery.invokeOnCompletion { synchronized(lock) { op.delivering = false } }
        try {
          select<Unit> {
            delivery.onAwait { }
            op.ended.onAwait { }
          }
        } finally {
          delivery.cancel()
        }
      }
    }
    if (finished == null) fail(op, AiAssistError(AiAssistError.Timeout, reason = AiAssistImageEdit.ReasonDeliveryTimeout))
  }

  /** Eseguita sull'I/O dell'ospite. Un ritorno tardivo non può riaprire un lavoro chiuso. */
  private fun deliver(op: Op, plan: Plan, caps: AiAssistImageEditCapabilities, out: AiAssistImageEditOutput) {
    if (synchronized(lock) { op.finished }) return
    deleteInputs(op)
    val built = try {
      build(op, plan, out)
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      return fail(op, e.error)
    } catch (e: Exception) {
      return fail(op, AiAssistError(AiAssistError.ImageNoResult))
    }
    // Si salvano le caratteristiche prima di pubblicare, ancora in editing. Nessun contenuto nella ricevuta.
    if (discardRequested(op)) return
    val editing = synchronized(lock) { op.receipt!! }
    val metadata = editing.copy(service = out.service ?: caps.service, model = out.model ?: caps.model,
      cost = out.cost.takeIf { it == AiAssistImageEdit.CostFree || it == AiAssistImageEdit.CostPaid } ?: caps.cost,
      mask = plan.maskMode, recompressed = built.recompressed, mime = built.mime, width = built.width, height = built.height)
    val file = registry.newFile(AiAssistResult.KindEdit)
    val result = try {
      file.writeBytes(built.bytes)
      try {
        advanceReceipt(op, metadata)
      } catch (_: Exception) {
        note("image_edit: misura recuperabile dalla foto")
      }
      if (discardRequested(op)) return registry.discard(file, op.reservation)
      host.publishResult(
        op.caller.packageName, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, built.mime, file,
        ttlMillis = limits.deliverMillis, opId = op.request.opId, reservation = op.reservation,
      )
    } catch (e: AiAssistException) {
      registry.discard(file, op.reservation)
      return fail(op, e.error)
    } catch (e: Exception) {
      registry.discard(file, op.reservation)
      return fail(op, AiAssistError(AiAssistError.NoSpace))
    }
    val paired = metadata.copy(resultId = result.id, expiresAtMillis = result.expiresAtMillis)
    val stopped = synchronized(lock) {
      if (!op.finished) op.receipt = paired
      op.finished
    }
    if (stopped) {
      // Alla scadenza la foto già entrata nell'indice resta recuperabile per opId.
      if (discardRequested(op)) registry.release(paired.packageName, listOf(result.id))
      return
    }
    fun saved() = registry.savedEditFile(paired.packageName, paired.opId, result.id) != null
    if (!saved()) {
      // Una sola seconda scrittura dell'indice. Nessun nuovo invio al servizio.
      registry.regrant(paired.packageName, result.id)
      if (!saved()) return fail(op, AiAssistError(AiAssistError.NoSpace))
    }
    val text = out.text?.let { AiAssistRedaction.scrub(it).take(MaxTextChars) }?.takeIf { it.isNotBlank() }
    val now = wallClock()
    // R38 · P-35 (V3-15, prova 40): registra il risultato della modifica per la tastiera come elemento `source: "edit"`
    // PRIMA di segnare la modifica finita e di inviare `TYPE_DONE` (niente race), riusando `result.id` e trasmettendo
    // `editItem: {resultId, itemId}` sul filo cosi' la tastiera in processo separato puo' costruire `images.context`.
    val imagesHost = if (op.keyboard) host.parts.filterIsInstance<AiAssistImagesHost>().firstOrNull() else null
    val editItem = imagesHost?.let { ih ->
      runCatching {
        ih.registerEditResult(
          packageName = op.caller.packageName,
          opId = op.request.opId,
          bytes = built.bytes,
          mime = built.mime,
          width = built.width,
          height = built.height,
          expiresAtMillis = result.expiresAtMillis,
          resultId = result.id,
        )
      }.getOrNull()
    }
    val done = AiAssistImageEditWire.done(
      result, now, built.width, built.height, text,
      paired.service, paired.model, paired.cost ?: AiAssistImageEdit.CostUnknown, paired.mask, built.recompressed, editItem,
    )
    val finalReceipt = paired.copy(state = AiAssistImageEdit.StateDone)
    saveDone(finalReceipt, op)
    val listener: AiAssistListener?
    val closed = synchronized(lock) {
      listener = op.listener
      if (op.finished) true else {
        op.receipt = finalReceipt
        op.result = result
        op.request.forgetInputs()
        op.finished = true
        op.finishedAt = clock()
        op.phase = AiAssistImageEdit.PhaseDelivering
        op.listener = null
        false
      }
    }
    if (closed) {
      if (discardRequested(op)) {
        runCatching { registry.release(op.caller.packageName, listOf(result.id)) }
        if (editItem != null) runCatching { imagesHost?.removeEditResult(op.caller.packageName, op.request.opId) }
      }
      return
    }
    phaseTo(op, listener, AiAssistImageEdit.PhaseDelivering)
    send(op, listener, AiAssistImageEditWire.event(next(op), AiAssistProtocol.TYPE_DONE, done))
    listener?.closed()
    note("image_edit: consegnata")
  }

  private fun plan(op: Op, caps: AiAssistImageEditCapabilities): Plan {
    val info = op.info!!
    val bytes = op.image!!.readBytes()
    val mask = op.mask
    val sendMime = if (info.type == AiAssistFileTypes.Sniffed.Png) AiAssistFileTypes.Png else AiAssistFileTypes.Jpeg
    if (mask == null) {
      // Al servizio va al piu' `inputLongSide`: si decodifica gia' ridotta (al piu' il doppio per lato, poi si riduce).
      val hint = 4L * caps.inputLongSide * caps.inputLongSide
      val shown = AiAssistImageOps.orient(codec.decode(bytes, hint), info.orientation)
      val (w, h) = AiAssistImageOps.fit(shown.width, shown.height, caps.inputLongSide)
      val sent = AiAssistImageOps.resize(shown, w, h)
      return Plan(codec.encode(sent, sendMime, 95), sendMime, w, h, null, null, null, null)
    }
    val (ww, wh) = mask.width to mask.height
    val decoded = AiAssistImageOps.orient(codec.decode(bytes, ww.toLong() * wh), info.orientation)
    val original = AiAssistImageOps.resize(decoded, ww, wh)
    val rect = AiAssistCompositor.cropRect(mask, caps.aspectRatios)
    // Le proporzioni del modello si controllano prima della spesa: un ritaglio che non ci arriva non parte.
    if (!AiAssistCompositor.fitsRatios(rect, caps.aspectRatios)) {
      throw AiAssistException(AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonCropAspect))
    }
    val crop = AiAssistImageOps.crop(original, rect)
    val (w, h) = AiAssistImageOps.fit(crop.width, crop.height, caps.inputLongSide)
    val sent = AiAssistImageOps.resize(crop, w, h)
    val native = caps.nativeMask
    val maskBytes = if (native) codec.encode(mask.crop(rect).resize(w, h).raster(), AiAssistFileTypes.Png, 100) else null
    return Plan(
      codec.encode(sent, sendMime, 95), sendMime, w, h, maskBytes,
      if (native) AiAssistImageEdit.MaskNative else AiAssistImageEdit.MaskComposited, original, rect,
    )
  }

  private class Built(val bytes: ByteArray, val mime: String, val width: Int, val height: Int, val recompressed: Boolean)

  private fun build(op: Op, plan: Plan, out: AiAssistImageEditOutput): Built {
    val mask = synchronized(lock) { op.mask }
    val response = try { codec.decode(out.image, limits.maxOutputPixels) } catch (e: Exception) {
      throw AiAssistException(AiAssistError(AiAssistError.ImageNoResult))
    }
    val outMime = when (op.request.output) {
      AiAssistFileTypes.Png -> AiAssistFileTypes.Png
      AiAssistFileTypes.Jpeg -> AiAssistFileTypes.Jpeg
      else -> if (op.info!!.type == AiAssistFileTypes.Sniffed.Png) AiAssistFileTypes.Png else AiAssistFileTypes.Jpeg
    }
    val raster = if (plan.rect == null) response else {
      val rect = plan.rect
      if (!AiAssistCompositor.sameProportions(response.width, response.height, rect.width, rect.height, AiAssistCompositor.AlignTolerance)) {
        throw AiAssistException(AiAssistError(AiAssistError.ImageNoResult, reason = AiAssistImageEdit.ReasonMisaligned))
      }
      val fitted = AiAssistImageOps.resize(response, rect.width, rect.height)
      val original = plan.original!!
      AiAssistCompositor.composite(original, mask!!, rect, fitted, AiAssistCompositor.feather(original.width, original.height))
    }
    return encode(raster, outMime)
  }

  /** La codifica d'uscita: mai un rifiuto dopo la spesa. Un PNG oltre il tetto esce JPEG 95 (`recompressed`), poi si scende. */
  private fun encode(raster: AiAssistRaster, mime: String): Built {
    var bytes = codec.encode(raster, mime, 95)
    if (bytes.size <= limits.outputMaxBytes) return Built(bytes, mime, raster.width, raster.height, false)
    var r = raster
    for (q in intArrayOf(95, 85, 75)) {
      bytes = codec.encode(r, AiAssistFileTypes.Jpeg, q)
      if (bytes.size <= limits.outputMaxBytes) return Built(bytes, AiAssistFileTypes.Jpeg, r.width, r.height, true)
    }
    while (bytes.size > limits.outputMaxBytes && r.width > 64 && r.height > 64) {
      r = AiAssistImageOps.resize(r, (r.width * 0.8).toInt(), (r.height * 0.8).toInt())
      bytes = codec.encode(r, AiAssistFileTypes.Jpeg, 75)
    }
    return Built(bytes, AiAssistFileTypes.Jpeg, r.width, r.height, true)
  }

  // ── la fine, gli eventi ───────────────────────────────────────────────────────────────────────────────────

  /** Di un rifiuto dell'editor escono solo codici e motivi noti, anche prima della rete. */
  private fun editorError(error: AiAssistError) = AiAssistError(
    error.code.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed,
    retryAfterMillis = error.retryAfterMillis, reason = error.reason?.takeIf { it in AiAssistImageEdit.Reasons },
  )

  private fun fail(op: Op, error: AiAssistError, confirmClosed: Boolean = false) {
    val (listener, receipt, pending) = synchronized(lock) {
      if (op.finished) return
      val confirmOutcome = confirmClosed ||
        (!op.confirmed && (error.code == AiAssistError.Cancelled || error.code == AiAssistError.Timeout) &&
          (op.awaiting || op.phase == AiAssistImageEdit.PhaseConfirming))
      op.finished = true
      op.finishedAt = clock()
      op.error = error
      op.awaiting = false
      op.confirmUri = null
      op.request.forgetInputs()
      val previous = op.receipt ?: AiAssistImageEditReceipt(op.key, op.caller.packageName, op.request.opId,
        op.acceptedAt, AiAssistImageEdit.StateFailed, accepted = false)
      val receiptReason = if (confirmOutcome && error.reason == null) ReasonConfirmClosed else error.reason
      op.receipt = previous.copy(state = AiAssistImageEdit.StateFailed, outcome = error.code,
        reason = receiptReason, retryAfterMillis = error.retryAfterMillis, spent = op.spent)
      val listener = op.listener
      op.listener = null
      Triple(listener, op.receipt, previous.resultId)
    }
    op.reservation?.cancel()
    // R40 · P-122: se l'esito significa scarto/annullo, ritira file e indice PRIMA di scrivere la ricevuta e di emettere
    // l'evento terminale verso l'app, così una morte del processo subito dopo non lascia foto vive dopo «annullata».
    if (meansDiscard(error)) {
      val ids = buildSet {
        pending?.let { add(it) }
        if (op.spent) {
          runCatching {
            registry.forOp(op.caller.packageName, op.request.opId)
              .filter { it.kind == AiAssistResult.KindEdit }
              .forEach { add(it.id) }
          }
        }
      }
      if (ids.isNotEmpty()) runCatching { registry.release(op.caller.packageName, ids) }
    }
    receipt?.let { runCatching { receipts.put(it) } }
    cleanInputs(op)
    // A ogni esito la copia di PampAI se ne va, e lo si dice (Allegato A § 10, prova 21), anche prima della chiamata.
    val deleted = synchronized(lock) { (op.hadInputs && !op.imageDeleted).also { if (it) op.imageDeleted = true } }
    if (deleted) send(op, listener, AiAssistImageEditWire.event(next(op), AiAssistImageEditWire.TypeImage, mapOf("state" to AiAssistImageEditWire.ImageDeleted)))
    send(op, listener, AiAssistImageEditWire.failed(next(op), error, op.phase, op.spent))
    listener?.closed()
    // Un errore con dei bisogni (consent_required) li porta nello stato, che l'app rilegge.
    note("image_edit: finita con ${error.code}")
  }

  private fun next(op: Op): Long = synchronized(lock) { ++op.seq }

  private fun phase(op: Op, phase: String, spent: Boolean = false) {
    val listener = synchronized(lock) { op.phase = phase; op.position = null; op.listener }
    phaseTo(op, listener, phase, spent)
  }

  private fun phaseTo(op: Op, listener: AiAssistListener?, phase: String, spent: Boolean = false) {
    send(op, listener, AiAssistImageEditWire.event(next(op), AiAssistProtocol.TYPE_PHASE, mapOf("phase" to phase, "spent" to (if (spent) true else null))))
  }

  private fun event(op: Op, type: String, fields: Map<String, Any?>) {
    val listener = synchronized(lock) { op.listener }
    send(op, listener, AiAssistImageEditWire.event(next(op), type, fields))
  }

  /** Un invio all'app; se l'app non c'e' piu', si smette di mandarle (la modifica va avanti). */
  private fun send(op: Op, listener: AiAssistListener?, event: JsonObject) {
    listener ?: return
    val ok = runCatching { listener.deliver(AiAssistImageEditWire.batch(op.requestId, event)) }.getOrDefault(false)
    if (!ok) synchronized(lock) { if (op.listener === listener) op.listener = null }
  }

  private fun deleteInputs(op: Op) {
    val files = synchronized(lock) {
      val f = listOfNotNull(op.image, op.maskFile)
      op.image = null
      op.maskFile = null
      val first = !op.imageDeleted
      op.imageDeleted = true
      if (f.isEmpty() && !first) return
      f
    }
    files.forEach { runCatching { it.delete() } }
    event(op, AiAssistImageEditWire.TypeImage, mapOf("state" to AiAssistImageEditWire.ImageDeleted))
  }

  private fun cleanInputs(op: Op) {
    val files = synchronized(lock) {
      val f = listOfNotNull(op.image, op.maskFile)
      op.image = null
      op.maskFile = null
      op.mask = null
      f
    }
    files.forEach { runCatching { it.delete() } }
  }

  /**
   * Ferma il lavoro e ritira anche una foto già pubblicata mentre si scrive la ricevuta finale.
   *
   * R39.1 · MG-35 · Chi chiama ha visto il lavoro vivo, ma la scadenza può averlo chiuso un istante prima: allora [fail] non scrive
   * niente, e la consegna ancora in corso non saprebbe che la foto non si vuole più. Per questo in fondo si ricontrolla, e si
   * scarta. Solo se [error] significa «scarta»: dopo un'interruzione del sistema o una scadenza la foto resta recuperabile.
   */
  private fun stop(op: Op, error: AiAssistError) {
    fail(op, error)
    val pending = synchronized(lock) { op.receipt?.takeIf { it.state == AiAssistImageEdit.StateFailed }?.resultId }
    if (pending != null && discardRequested(op)) registry.release(op.caller.packageName, listOf(pending))
    op.task?.cancel()
    op.worker?.cancel()
    op.started.complete(Unit)
    op.ended.complete(Unit)
    freeSlot(op)
    val missed = synchronized(lock) {
      // La consegna in ritardo può anche essere appena finita, con la foto già salvata: lo dice il motivo nella ricevuta.
      val late = op.delivering || op.receipt?.reason == AiAssistImageEdit.ReasonDeliveryTimeout
      op.finished && late && op.result == null && !discardRequested(op)
    }
    if (missed && meansDiscard(error)) discard(op)
  }

  private fun discardRequested(op: Op): Boolean = synchronized(lock) { op.receipt?.released == true || meansDiscard(op.error) }

  /** Una scadenza o un'interruzione del sistema non significano «Scarta». */
  private fun meansDiscard(error: AiAssistError?): Boolean = when (error?.code) {
    AiAssistError.Cancelled, AiAssistError.NotAuthorized, AiAssistError.ConsentRequired, AiAssistError.ResultGone -> true
    else -> false
  }

  // ── status, cancel, release ───────────────────────────────────────────────────────────────────────────────

  private fun opIdOf(json: JsonObject?): String? = (json?.get("opId") as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { AiAssistDictation.validOpId(it) }

  private fun gate(pkg: String, json: JsonObject?): AiAssistError? {
    if (!host.supportsHistory || (json?.get("protocol") as? JsonPrimitive)?.content != "5") {
      return AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsImageEdit))
    }
    return null
  }

  private fun status(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    val refusal = host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))
    // Dopo un «no» si legge solo l'esito di una modifica finita, mai un risultato.
    if (refusal != null && !host.policy.allows(pkg, AiAssistPolicy.ScopeImageEdit)) return AiAssistProtocol.errorResponse(refusal)
    gate(pkg, json)?.let { return AiAssistProtocol.errorResponse(it) }
    val opId = opIdOf(json) ?: run {
      // R38 · P-35 § 6 (V2-3, prova 30): dall'immagine d'origine (al primo livello `{resultId, itemId}` o dentro `source`):
      // la modifica piu' recente di quell'immagine per questo pacchetto (sia in corso sia nelle ricevute).
      val source = AiAssistImageEditWire.sourceKeyOf(json)
        ?: AiAssistImageEditWire.sourceKeyOf(json?.get("source") as? JsonObject)
        ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
      val liveMatch = synchronized(lock) {
        pruneLocked()
        jobs.values.filter { it.caller.packageName == pkg && it.request.sourceKey == source }.maxByOrNull { it.acceptedAt }
      }
      val receiptMatch = runCatching { receipts.all() }.getOrDefault(emptyList())
        .filter { it.packageName == pkg && it.sourceKey == source }
        .maxByOrNull { it.atMillis }
      when {
        liveMatch != null && (receiptMatch == null || liveMatch.acceptedAt >= receiptMatch.atMillis) -> liveMatch.request.opId
        receiptMatch != null -> receiptMatch.opId
        else -> return AiAssistImageEditWire.status("", known = false, phase = null, accepted = false, spent = false)
      }
    }
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    return statusOf(pkg, opId, key, allowResult = refusal == null)
  }

  private fun statusOf(pkg: String, opId: String, key: String, allowResult: Boolean): JsonObject {
    val live = synchronized(lock) {
      pruneLocked()
      val op = jobs[key]
      if (op != null) {
        val recoverable = op.spent && (op.error?.code == AiAssistError.NoSpace || op.error?.code == AiAssistError.Interrupted ||
          op.error?.reason == AiAssistImageEdit.ReasonDeliveryTimeout)
        if (!op.finished || (op.result == null && !recoverable)) return opStatus(op)
      }
      op?.receipt
    }
    val stored = runCatching { receipts.get(key) }.getOrNull() ?: live
      ?: return AiAssistImageEditWire.status(opId, known = false, phase = null, accepted = false, spent = false)
    val r = if (allowResult) recover(stored, retryIndex = true) ?: stored else stored
    if (r.state == AiAssistImageEdit.StateDone) {
      if (!allowResult || r.released) return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, error = AiAssistError(AiAssistError.ResultGone))
      val result = r.resultId?.takeIf { registry.savedEditFile(pkg, opId, it) != null }
        ?.let { id -> runCatching { registry.regrant(pkg, id) }.getOrNull() }
        ?: return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, error = AiAssistError(AiAssistError.ResultGone))
      val editItem = host.parts.filterIsInstance<AiAssistImagesHost>().firstOrNull()?.editItemFor(pkg, opId)
      val done = AiAssistImageEditWire.done(result, wallClock(), r.width ?: 0, r.height ?: 0, null, r.service, r.model, r.cost ?: AiAssistImageEdit.CostUnknown, r.mask, r.recompressed, editItem)
      return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, imageDeleted = true, done = done)
    }
    if (r.state == AiAssistImageEdit.StateFailed) {
      val wireReason = r.reason?.takeUnless { it == ReasonConfirmClosed }
      return AiAssistImageEditWire.status(opId, true, null, r.accepted, r.spent, imageDeleted = r.accepted,
        error = AiAssistError(r.outcome ?: AiAssistError.Failed, retryAfterMillis = r.retryAfterMillis, reason = wireReason))
    }
    // Presa in un processo che non c'e' piu' (dovrebbe averla chiusa l'avvio).
    return AiAssistImageEditWire.status(opId, true, null, true, r.spent, error = AiAssistError(AiAssistError.Interrupted))
  }

  /**
   * Nell'attività di PampAI, prima di mostrare il foglio, ottenere il chiamante con
   * [AiAssistConsent.callerOf] passando la policy dell'ospite. Ignorare chiamanti non verificati e risultati null.
   * Consuma una sola volta l'indirizzo di quel pacchetto e restituisce l'opId ancora in attesa. Mostrare e
   * risolvere solo la relativa domanda di [AiAssistImageEditor.confirm], mai dedurre il sì dall'apertura.
   */
  fun claimConfirmation(packageName: String, uri: String): String? {
    if (!::host.isInitialized || AiAssistImageEdit.validConfirmUri(uri) == null ||
      host.consentRefusal(packageName, setOf(AiAssistError.NeedsImageEdit)) != null) return null
    return synchronized(lock) {
      val op = jobs.values.singleOrNull {
        it.caller.packageName == packageName && it.awaiting && !it.finished && it.confirmUri == uri
      } ?: return null
      op.confirmUri = null
      op.request.opId
    }
  }

  private fun opStatus(op: Op): JsonObject = synchronized(lock) {
    val state = AiAssistImageEditWire.status(
      op.request.opId, true, op.phase, op.receipt?.accepted ?: true, op.spent, op.awaiting, op.position, op.receivedBytes,
      op.info?.shownWidth, op.info?.shownHeight, op.imageDeleted, error = op.error,
    )
    op.confirmUri?.takeIf { op.awaiting }?.let { JsonObject(state + ("confirmUri" to JsonPrimitive(it))) } ?: state
  }

  private fun cancel(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))?.takeIf { it.code == AiAssistError.NotAuthorized && !host.policy.allows(pkg, AiAssistPolicy.ScopeImageEdit) }
      ?.let { return AiAssistProtocol.errorResponse(it) }
    gate(pkg, json)?.let { return AiAssistProtocol.errorResponse(it) }
    val opId = opIdOf(json) ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    fun cancelLive(op: Op): JsonObject {
      if (!synchronized(lock) { op.finished }) stop(op, AiAssistError(AiAssistError.Cancelled))
      val receipt = synchronized(lock) { op.receipt }
      if (receipt != null && receipt.outcome != AiAssistError.Cancelled) {
        val paired = recover(receipt, forRelease = true) ?: receipt
        paired.resultId?.let { registry.release(pkg, listOf(it)) }
        if (paired.resultId != null || paired.reason == AiAssistImageEdit.ReasonDeliveryTimeout || synchronized(lock) { op.delivering }) discard(op, paired)
      }
      return opStatus(op)
    }
    synchronized(lock) { jobs[key] }?.let { return cancelLive(it) }
    val r = runCatching { receipts.get(key) }.getOrNull()
    if (r == null) {
      // Prima dell'accettazione: PampAI se lo ricorda, e la stessa richiesta arrivata dopo si rifiuta prima di leggere.
      runCatching {
        receipts.put(AiAssistImageEditReceipt(key, pkg, opId, wallClock(), AiAssistImageEdit.StateFailed, accepted = false, outcome = AiAssistError.Cancelled))
      }
    }
    // Mentre leggevamo o scrivevamo la ricevuta, la richiesta può essere entrata in jobs.
    synchronized(lock) { jobs[key] }?.let { return cancelLive(it) }
    if (r == null) return AiAssistImageEditWire.status(opId, true, null, accepted = false, spent = false, error = AiAssistError(AiAssistError.Cancelled))
    val paired = recover(r, forRelease = true) ?: r
    if (paired.resultId != null) runCatching { registry.release(pkg, listOf(paired.resultId)) }
    if (paired.resultId != null || recoverable(paired)) runCatching { receipts.put(paired.copy(released = true)) }
    return statusOf(pkg, opId, key, allowResult = false)
  }

  private fun release(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    if (host.policy.entryFor(pkg) == null) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    gate(pkg, json)?.let { return AiAssistProtocol.errorResponse(it) }
    val opId = opIdOf(json) ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    val op = synchronized(lock) {
      val current = jobs[key]
      if (current != null && !current.finished) return AiAssistResultProtocol.releaseResponse(0)
      current
    }
    val r = runCatching { receipts.get(key) }.getOrNull()?.let { recover(it, forRelease = true) ?: it }
    val id = op?.result?.id ?: r?.resultId
    var n = id?.let { runCatching { registry.release(pkg, listOf(it)) }.getOrDefault(0) } ?: 0
    if (op != null) n += discard(op, r)
    else r?.takeIf { it.resultId != null || recoverable(it) }?.let { runCatching { receipts.put(it.copy(released = true)) } }
    return AiAssistResultProtocol.releaseResponse(n)
  }

  /**
   * R39.1 · MG-35 · Scarta un lavoro finito, anche mentre la sua consegna in ritardo sta pubblicando la foto. Prima il segno, poi si
   * guarda **di nuovo** nel registro: se la foto è entrata prima del segno la toglie questo, se entra dopo la consegna rilegge il
   * segno ([discardRequested]) e la toglie lei. Cercarla solo prima del segno lasciava in mezzo un momento in cui nessuno dei due
   * la vedeva, e restava fino alla scadenza. Restituisce quante foto ha tolto.
   */
  private fun discard(op: Op, paired: AiAssistImageEditReceipt? = null): Int {
    markReleased(op, paired)
    val pkg = op.caller.packageName
    return runCatching {
      val late = registry.forOp(pkg, op.request.opId).filter { it.kind == AiAssistResult.KindEdit }.map { it.id }
      if (late.isEmpty()) 0 else registry.release(pkg, late)
    }.getOrDefault(0)
  }

  private fun markReleased(op: Op, paired: AiAssistImageEditReceipt? = null) {
    val r = synchronized(lock) {
      op.result = null
      op.receipt = (paired?.takeIf { it.resultId != null } ?: op.receipt)?.copy(released = true)
      if (op.receipt?.resultId != null || op.error == null) op.error = AiAssistError(AiAssistError.ResultGone)
      op.receipt
    }
    r?.let { runCatching { receipts.put(it) } }
  }

  // ── la vita dell'ospite ───────────────────────────────────────────────────────────────────────────────────

  override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
    if (consent == AiAssistConsentState.Allowed) return
    if (need != AiAssistError.NeedsApp && need != AiAssistError.NeedsImageEdit) return
    runCatching { approvals.revoke(packageName) }
    val error = when {
      need == AiAssistError.NeedsApp && consent == AiAssistConsentState.Denied -> AiAssistError(AiAssistError.NotAuthorized)
      need == AiAssistError.NeedsApp -> AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp))
      else -> AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsImageEdit))
    }
    val mine = synchronized(lock) { jobs.values.filter { it.caller.packageName == packageName } }
    for (op in mine) {
      if (!op.finished) stop(op, error)
      // R39.1 · MG-35 · Anche chi sta ancora consegnando dopo la scadenza: un sì ridato prima della fine non riapre quella foto.
      else if (synchronized(lock) { op.result != null || op.delivering }) {
        op.result?.let { runCatching { registry.release(packageName, listOf(it.id)) } }
        discard(op)
      }
    }
    note("image_edit: revoca, fermate ${mine.size}")
  }

  /** La morte dell'app non ferma una modifica presa (si riprende con `image_edit_status`). */
  override fun callerGone(packageName: String, sessionId: String) {
    synchronized(lock) { jobs.values.firstOrNull { it.requestId == sessionId }?.listener = null }
  }

  override fun inFlight(packageName: String): Int = synchronized(lock) { jobs.values.count { it.caller.packageName == packageName && !it.finished } }

  override fun askLoad(packageName: String?): Int =
    synchronized(lock) { jobs.values.count { !it.finished && (packageName == null || it.caller.packageName == packageName) } }

  override fun cancelAll() {
    // R39.1 · MG-35 · In ritardo è chi non ha un risultato: `delivering` resta acceso anche mentre si manda `done`, e quella foto
    // l'app l'ha già avuta.
    val (alive, late) = synchronized(lock) {
      jobs.values.filter { !it.finished } to jobs.values.filter { it.finished && it.delivering && it.result == null }
    }
    alive.forEach { stop(it, AiAssistError(AiAssistError.Cancelled)) }
    late.forEach { discard(it) }
  }

  private fun note(message: String) { log?.let { runCatching { it(message) } } }

  companion object {
    /** R40 · P-123 · Segno interno nella ricevuta per chiusure legate alla conferma (anti-spam); mai esposto sul filo. */
    private const val ReasonConfirmClosed = "confirm_closed"

    /** Tempo massimo della consegna locale dopo la risposta, indipendente dalla vita del risultato. */
    private const val DeliveryMillis = 60_000L

    /** Quanto resta lo stato in memoria dopo la fine, senza istruzione o frase del modello. */
    internal const val KeepMillis = 60_000L

    /** La frase del modello: al piu' 2.000 caratteri, ripulita dalle chiavi. */
    const val MaxTextChars = 2_000
  }
}
