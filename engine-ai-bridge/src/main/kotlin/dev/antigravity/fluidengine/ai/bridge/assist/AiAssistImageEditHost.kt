package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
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
 * 3. il sì, quando serve (A2 e A3, MyCloud Gallery: a pagamento o `unknown`, non fidata, in secondo piano), con un'attesa
 *    sua ([AiAssistImageEditLimits.confirmMillis]); il «no» da' `cancelled` senza spesa. **Il seguito della tastiera (H2,
 *    H4) non e' qui**: arriva con P-35; fino ad allora la tastiera segue la stessa regola;
 * 4. il posto: una modifica in corso in tutto, presa **dopo** il sì; in coda al piu' una per app e due in tutto, per 60 s;
 * 5. il lavoro accelerato ([work]): la ricevuta passa a `scheduled`; se Android non lo prende o non lo fa partire entro
 *    10 s, `busy` senza spesa. Il lavoratore chiama [runWork]: la ricevuta passa a `editing` **prima della rete**, poi il
 *    servizio (120 s), la ricomposizione, la consegna nel provider dei risultati (tipo `edit`, un'ora), `done`.
 *
 * **La morte dell'app** non ferma una modifica presa (si riprende con `image_edit_status`, che riconsegna con un permesso
 * nuovo). **La morte di PampAI**: all'avvio una ricevuta presa e non finita diventa `interrupted` (con la spesa se era in
 * `editing`) e niente riparte da solo; un lavoratore rilanciato da WorkManager la trova chiusa e torna `Failure`.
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

  /** Le modifiche che hanno il sì e aspettano il posto, in ordine; [runningOp] quella che lo ha. */
  private val queue = ArrayList<Op>()
  private var runningOp: Op? = null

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
    var position: Int? = null
    var receivedBytes: Long? = null
    var width: Int? = null
    var height: Int? = null
    var imageDeleted = false
    var finished = false
    var error: AiAssistError? = null
    var result: AiAssistResult? = null
    var done: JsonObject? = null
    var image: File? = null
    var maskFile: File? = null
    var info: AiAssistImageInfo? = null
    var mask: AiAssistMask? = null
    var caps: AiAssistImageEditCapabilities? = null
    var reservation: AiAssistResultReservation? = null
    var task: Job? = null
    var worker: Job? = null
    val started = CompletableDeferred<Unit>()
    val ended = CompletableDeferred<Unit>()
    val slot = CompletableDeferred<Unit>()
    var abandoned = false
    var receipt: AiAssistImageEditReceipt? = null

    /** Il sì dato dall'utente, e per quale costo, servizio e modello (A2 / PA-06 / H4: all'invio si ricontrollano). */
    var confirmed = false
    var confirmedCost: String? = null
    var confirmedService: String? = null
    var confirmedModel: String? = null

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
    // All'avvio di PampAI: via le foto rimaste da una caduta; le ricevute prese e mai finite erano del processo di prima.
    runCatching { temps.cleanTemps() }
    runCatching {
      receipts.removeBefore(wallClock() - limits.receiptMillis)
      receipts.all().filter { it.accepted && !it.finished }.forEach {
        val spent = it.spent || it.state == AiAssistImageEdit.StateEditing
        receipts.put(it.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted, spent = spent))
      }
    }
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? {
    if (AiAssistPolicy.ScopeImageEdit !in entry.scopes) return null
    val caps = capabilities(caller)
    val reason = if (caps.ready) null else caps.reason?.let { AiAssistRedaction.reason(it) }
      ?: AiAssistError(caps.refusal?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady).message()
    return AiAssistImageEditWire.scope(caps, consentOf(caller.packageName), limits, reason)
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

  private fun capabilities(caller: AiAssistCaller): AiAssistImageEditCapabilities =
    runCatching { editor.capabilities(caller) }.getOrNull() ?: AiAssistImageEditCapabilities(ready = false, refusal = AiAssistError.NotReady)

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
    val r = AiAssistImageEditWire.parse(json, keyboard) ?: return refuse(AiAssistError(AiAssistError.Failed))
    val key = AiAssistImageEdit.receiptKey(pkg, r.opId)
    // 1–2. La tabella, l'ambito, il blocco e i sì (un foglio solo).
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))?.let { return refuse(it) }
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
    receipts.get(key)?.let { old ->
      if (!old.accepted && old.outcome == AiAssistError.Cancelled) return refuse(AiAssistError(AiAssistError.Cancelled))
      return AiAssistHost.AskOutcome(duplicate(r.opId, null), null)
    }
    // 4. PampAI pronta.
    if (!host.readyForAssist()) return refuse(AiAssistError(AiAssistError.NotReady))
    sweepReceipts()
    // 5–6. Il modello e «Solo gratuiti», prima della rete.
    val caps = capabilities(caller)
    if (!caps.ready) return refuse(AiAssistError(caps.refusal?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady))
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
      if (AiAssistFileTypes.baseMime(m.mime) != AiAssistFileTypes.Png) return refuse(AiAssistError(AiAssistError.FileUnsupported, reason = AiAssistImageEdit.ReasonMask))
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
    val receiptsNow = runCatching { receipts.all() }.getOrDefault(emptyList())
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
    fun withdraw(e: AiAssistError): AiAssistHost.AskOutcome {
      op.reservation?.cancel()
      synchronized(lock) { if (jobs[key] === op) jobs.remove(key) }
      return refuse(e)
    }
    // 7 bis. Il posto per il risultato, prima di spendere (P-31a): prenotato.
    when (val a = registry.admit(pkg, AiAssistResult.KindEdit, limits.outputMaxBytes, AiAssistError.NeedsImageEdit)) {
      is AiAssistResultAdmission.Refused -> return withdraw(a.error)
      is AiAssistResultAdmission.Admitted -> op.reservation = a.reservation
    }
    val receipt = AiAssistImageEditReceipt(key, pkg, r.opId, op.acceptedAt, AiAssistImageEdit.StateAccepted, sourceKey = r.sourceKey)
    try {
      receipts.put(receipt)
    } catch (e: Exception) {
      return withdraw(AiAssistError(AiAssistError.Failed))
    }
    synchronized(lock) { op.receipt = receipt }
    note("image_edit: presa")
    op.task = scope.launch { process(op) }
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
    receipts.get(key)?.let { old ->
      if (!old.accepted && old.outcome == AiAssistError.Cancelled) return refuseStart(AiAssistError(AiAssistError.Cancelled))
      return AiAssistImageEditStart.Started(opId, duplicate = true)
    }
    if (!host.readyForAssist()) return refuseStart(AiAssistError(AiAssistError.NotReady))
    sweepReceipts()
    val caps = capabilities(caller)
    if (!caps.ready) return refuseStart(AiAssistError(caps.refusal?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady))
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
    val receiptsNow = runCatching { receipts.all() }.getOrDefault(emptyList())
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
    fun withdraw(e: AiAssistError): AiAssistImageEditStart {
      op.reservation?.cancel()
      synchronized(lock) { if (jobs[key] === op) jobs.remove(key) }
      return refuseStart(e)
    }
    when (val a = registry.admit(pkg, AiAssistResult.KindEdit, limits.outputMaxBytes, AiAssistError.NeedsImageEdit)) {
      is AiAssistResultAdmission.Refused -> return withdraw(a.error)
      is AiAssistResultAdmission.Admitted -> op.reservation = a.reservation
    }
    val receipt = AiAssistImageEditReceipt(key, pkg, opId, op.acceptedAt, AiAssistImageEdit.StateAccepted, sourceKey = sourceKey)
    try {
      receipts.put(receipt)
    } catch (_: Exception) {
      return withdraw(AiAssistError(AiAssistError.Failed))
    }
    synchronized(lock) { op.receipt = receipt }
    note("image_edit(held): presa")
    op.task = scope.launch { process(op) }
    return AiAssistImageEditStart.Started(opId, duplicate = false)
  }

  /** Le ricevute oltre le 24 ore se ne vanno, al piu' una volta all'ora (e all'avvio). */
  private fun sweepReceipts() {
    val now = wallClock()
    val due = synchronized(lock) { if (now - lastSweep < 3_600_000L) false else { lastSweep = now; true } }
    if (due) runCatching { receipts.removeBefore(now - limits.receiptMillis) }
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
    if (alive.count { it.caller.packageName == pkg } >= limits.running + limits.queuePerApp ||
      alive.size >= limits.running + limits.queueTotal) {
      return AiAssistError(AiAssistError.Busy, retryAfterMillis = 5_000L)
    }
    val now = wallClock()
    val keys = HashSet<String>()
    val starts = ArrayList<Long>()
    for (r in written) if (r.packageName == pkg && r.accepted && keys.add(r.key)) starts += r.atMillis
    for (o in jobs.values) if (o.caller.packageName == pkg && keys.add(o.key)) starts += o.acceptedAt
    val minute = starts.filter { it > now - 60_000L }
    if (minute.size >= limits.perMinute) return AiAssistError(AiAssistError.LimitReached, retryAfterMillis = (minute.min() + 60_000L - now).coerceAtLeast(1L))
    val day = starts.filter { it > now - 86_400_000L }
    val cap = caps.perDay ?: limits.perDay
    if (day.size >= cap) return AiAssistError(AiAssistError.LimitReached, retryAfterMillis = (day.min() + 86_400_000L - now).coerceAtLeast(1L))
    return null
  }

  /** Le modifiche finite da oltre un minuto escono dalla memoria (l'istruzione con loro): resta la ricevuta. */
  private fun pruneLocked() {
    val now = clock()
    jobs.values.removeAll { it.finished && it.finishedAt > 0 && now - it.finishedAt > KeepMillis && it.receipt != null }
  }

  // ── la strada: lettura, sì, posto, lavoro ──────────────────────────────────────────────────────────────────

  private suspend fun process(op: Op) {
    try {
      phase(op, AiAssistImageEdit.PhaseAccepted)
      phase(op, AiAssistImageEdit.PhaseReceiving)
      val readError = if (op.heldSource != null) {
        receiveHeld(op, op.heldSource)
      } else {
        try {
          withTimeout(limits.transferMillis) { withContext(io) { receive(op) } }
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
        synchronized(lock) { op.awaiting = true; op.phase = AiAssistImageEdit.PhaseConfirming }
        event(op, AiAssistProtocol.TYPE_CONFIRM, mapOf(
          "state" to AiAssistProtocol.CONFIRM_WAITING, "remainingMillis" to limits.editMillis, "confirmRemainingMillis" to limits.confirmMillis,
        ))
        val request = AiAssistImageEditConfirmation(
          op.caller, op.request.opId, caps.service, caps.model, caps.cost,
          op.request.untrusted || op.touched, background, decision.unknownPriceFirstTime,
        )
        val yes = try {
          withTimeoutOrNull(limits.confirmMillis) { editor.confirm(request) }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Throwable) {
          false
        }
        synchronized(lock) { op.awaiting = false }
        event(op, AiAssistProtocol.TYPE_CONFIRM, mapOf("state" to AiAssistProtocol.CONFIRM_DONE))
        if (yes == null) return fail(op, AiAssistError(AiAssistError.Timeout))
        if (!yes) return fail(op, AiAssistError(AiAssistError.Cancelled))
        // R38 · P-35 (H4/V3-13): approva permanentemente un modello `unknown` SOLO quando l'utente ha effettivamente
        // visto e accettato il foglio H4/V3-13 («senza un limite di spesa»), mai su conferme puntuali (`touched`,
        // `background` o `raffica`).
        if (decision.unknownPriceFirstTime) {
          runCatching { approvals.approve(op.caller.packageName, modelKey(caps)) }
        }
        synchronized(lock) {
          op.confirmed = true
          op.confirmedCost = costClass(caps.cost)
          op.confirmedService = caps.service
          op.confirmedModel = caps.model
        }
      }
      // Il posto, dopo il sì.
      if (!takeSlot(op)) return fail(op, AiAssistError(AiAssistError.Busy, retryAfterMillis = 5_000L))
      try {
        val scheduled = op.receipt!!.copy(state = AiAssistImageEdit.StateScheduled)
        try { receipts.put(scheduled) } catch (e: Exception) { return fail(op, AiAssistError(AiAssistError.Failed)) }
        op.receipt = scheduled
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
    val written = runCatching { receipts.all() }.getOrDefault(emptyList())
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

  /** Il costo come conta per il sì: gratuito, o a pagamento (`unknown` vale `paid`). */
  private fun costClass(cost: String): String = if (cost == AiAssistImageEdit.CostFree) AiAssistImageEdit.CostFree else AiAssistImageEdit.CostPaid

  /** Legge foto e maschera dagli indirizzi dell'app, col cancello. Null: tutto bene. */
  private fun receive(op: Op): AiAssistError? {
    val image = op.request.image!!
    val f = temps.newTemp()
    synchronized(lock) { op.image = f; op.hadInputs = true }
    val err = read(image, f, limits.maxBytes) ?: run {
      val head = head(f)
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
    val info = AiAssistImageHeader.read(head(m))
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

  /** Un indirizzo letto in [to]: il tetto e il peso dichiarato **durante** la lettura, poi `checkError`. */
  private fun read(file: AiAssistImageEditWire.File, to: File, max: Long): AiAssistError? {
    val incoming = try { reader.open(file.uri) } catch (e: SecurityException) {
      return AiAssistError(AiAssistError.NotAuthorized)
    } catch (e: Exception) {
      return AiAssistError(AiAssistError.FileUnreadable)
    }
    try {
      var count = 0L
      to.outputStream().use { out ->
        val buf = ByteArray(64 * 1024)
        while (true) {
          val n = incoming.stream.read(buf)
          if (n < 0) break
          count += n
          if (count > max) return AiAssistError(AiAssistError.FileTooLarge, maxBytes = max)
          if (count > file.size) return AiAssistError(AiAssistError.FileChanged)
          out.write(buf, 0, n)
        }
      }
      incoming.checkError()
      if (count != file.size) return AiAssistError(AiAssistError.FileChanged)
      return null
    } catch (e: IOException) {
      return AiAssistError(AiAssistError.FileUnreadable)
    } catch (e: Exception) {
      return AiAssistError(AiAssistError.FileUnreadable)
    } finally {
      runCatching { incoming.close() }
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
      if (runningOp == null && queue.isEmpty()) { runningOp = op; return true }
      queue += op
      op.position = queue.size
      op.phase = AiAssistImageEdit.PhaseQueued
    }
    event(op, AiAssistProtocol.TYPE_PHASE, mapOf("phase" to AiAssistImageEdit.PhaseQueued, "position" to op.position))
    val got = withTimeoutOrNull(limits.queueMillis) { op.slot.await() }
    if (got == null) {
      synchronized(lock) {
        if (runningOp === op) return true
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
      if (runningOp !== op) { renumberLocked(); return }
      runningOp = queue.removeFirstOrNull()
      renumberLocked()
      runningOp
    }
    next?.slot?.complete(Unit)
  }

  private fun renumberLocked() { queue.forEachIndexed { i, o -> o.position = i + 1 } }

  // ── il lavoro (P-31a: prima la ricevuta, poi la rete; mai riprovare) ───────────────────────────────────────

  /**
   * R38 · P-32 · **Il lavoratore** (V3-1): lo chiama il `doWork` del lavoro accelerato di PampAI, con pacchetto e `opId`.
   * Legge la ricevuta: se e' gia' in `editing` (o spesa) la chiude `interrupted` **senza richiamare il servizio**; se e'
   * finita, o se la modifica non e' di questo processo (PampAI riavviata: l'istruzione e la foto non c'erano piu'), torna
   * [AiAssistImageEditWorkResult.Failure]. Altrimenti scrive `editing` **prima** della rete, chiama il servizio, ricompone e
   * consegna. Torna `Success` solo col risultato consegnato. **Mai «riprova»**: `Result.failure()`, non `Result.retry()`.
   */
  suspend fun runWork(packageName: String, opId: String): AiAssistImageEditWorkResult {
    val key = AiAssistImageEdit.receiptKey(packageName, opId)
    val receipt = runCatching { receipts.get(key) }.getOrNull() ?: return AiAssistImageEditWorkResult.Failure
    if (receipt.finished) return AiAssistImageEditWorkResult.Failure
    if (receipt.state == AiAssistImageEdit.StateEditing || receipt.spent) {
      // Un lavoratore rilanciato dopo la morte del processo: chiude, senza richiamare il servizio.
      runCatching { receipts.put(receipt.copy(state = AiAssistImageEdit.StateFailed, outcome = AiAssistError.Interrupted, spent = true)) }
      synchronized(lock) { jobs[key] }?.let { fail(it, AiAssistError(AiAssistError.Interrupted)) }
      note("image_edit: lavoratore rilanciato, chiusa senza servizio")
      return AiAssistImageEditWorkResult.Failure
    }
    var relaunched: Op? = null
    val op = synchronized(lock) {
      val o = jobs[key]
      if (o != null && !o.finished && !o.abandoned && o.started.isCompleted) relaunched = o
      if (o == null || o.finished || o.abandoned || o.started.isCompleted) null else o.also { it.started.complete(Unit); it.worker = coroutineContext[Job] }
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
    if (!caps.ready) return fail(op, AiAssistError(caps.refusal?.takeIf { it in AiAssistError.Codes } ?: AiAssistError.NotReady))
    if (caps.cost == AiAssistImageEdit.CostUnknown && caps.spendingCapActive) {
      return fail(op, AiAssistError(AiAssistError.PriceUnknownWithCap))
    }
    // A2 / H2 / H4 / PA-06 all'invio: il costo, il servizio e il modello di adesso contro quelli del sì. Un modello
    // passato da gratuito a pagamento, un cambio servizio o un modello `unknown` non approvato sullo stesso servizio
    // dopo l'accettazione non partono senza un sì nuovo.
    val decisionNow = confirmationDecision(op, caps)
    val unknownUnapproved = op.keyboard && caps.cost == AiAssistImageEdit.CostUnknown &&
      !runCatching { approvals.isApproved(op.caller.packageName, modelKey(caps)) }.getOrDefault(false)
    val stale = synchronized(lock) {
      if (op.keyboard) {
        (decisionNow.needed && !op.confirmed) ||
          (op.confirmed && op.confirmedCost != costClass(caps.cost)) ||
          (op.confirmed && caps.cost != AiAssistImageEdit.CostFree && op.confirmedService != caps.service) ||
          (unknownUnapproved && (!op.confirmed || op.confirmedModel != caps.model))
      } else {
        decisionNow.needed && (!op.confirmed || op.confirmedCost != costClass(caps.cost) || (op.confirmedService != caps.service && caps.cost != AiAssistImageEdit.CostFree))
      }
    }
    if (stale) return fail(op, AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonModelChanged))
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
    // Prima la ricevuta, poi la rete (V3-1).
    val editing = op.receipt!!.copy(state = AiAssistImageEdit.StateEditing, spent = true, service = caps.service, model = caps.model, cost = caps.cost)
    try { receipts.put(editing) } catch (e: Exception) { return fail(op, AiAssistError(AiAssistError.Failed)) }
    synchronized(lock) { op.receipt = editing; op.spent = true }
    phase(op, AiAssistImageEdit.PhaseEditing, spent = true)
    val fence = AiAssistWriting.newFence()
    val prompt = if (op.request.untrusted) "<request-$fence>\n$instruction\n</request-$fence>" else instruction
    val call = AiAssistImageEditCall(op.caller, op.request.opId, instruction, prompt, plan.image, plan.mime, plan.width, plan.height, plan.mask, plan.maskMode, op.request.untrusted)
    val out = try {
      withTimeout(limits.editMillis) { editor.edit(call) }
    } catch (e: TimeoutCancellationException) {
      deleteInputs(op)
      return fail(op, AiAssistError(AiAssistError.Timeout))
    } catch (e: CancellationException) {
      deleteInputs(op)
      throw e
    } catch (e: AiAssistException) {
      deleteInputs(op)
      // Mai la frase del servizio: solo il codice (e i nostri motivi).
      val code = e.error.code.takeIf { it in AiAssistError.Codes && it != AiAssistError.FileSensitive } ?: AiAssistError.Failed
      return fail(op, AiAssistError(code, retryAfterMillis = e.error.retryAfterMillis, reason = e.error.reason?.takeIf { it in AiAssistImageEdit.Reasons }))
    } catch (e: Throwable) {
      deleteInputs(op)
      return fail(op, AiAssistError(AiAssistError.Failed))
    }
    // La foto in arrivo se ne va appena il servizio risponde.
    deleteInputs(op)
    val built = try {
      withContext(io) { build(op, plan, out) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: AiAssistException) {
      return fail(op, e.error)
    } catch (e: Exception) {
      return fail(op, AiAssistError(AiAssistError.ImageNoResult))
    }
    val file = registry.newFile(AiAssistResult.KindEdit)
    val result = try {
      withContext(io) {
        file.writeBytes(built.bytes)
        host.publishResult(
          op.caller.packageName, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, built.mime, file,
          ttlMillis = limits.deliverMillis, opId = op.request.opId, reservation = op.reservation,
        )
      }
    } catch (e: CancellationException) {
      runCatching { file.delete() }
      throw e
    } catch (e: AiAssistException) {
      runCatching { file.delete() }
      return fail(op, e.error)
    } catch (e: Exception) {
      runCatching { file.delete() }
      return fail(op, AiAssistError(AiAssistError.NoSpace))
    }
    val maskMode = plan.maskMode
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
      out.service ?: caps.service, out.model ?: caps.model,
      out.cost.takeIf { it != AiAssistImageEdit.CostUnknown } ?: caps.cost,
      maskMode, built.recompressed, editItem,
    )
    val finalReceipt = op.receipt!!.copy(
      state = AiAssistImageEdit.StateDone, resultId = result.id, expiresAtMillis = result.expiresAtMillis, service = out.service ?: caps.service,
      model = out.model ?: caps.model, cost = out.cost.takeIf { it != AiAssistImageEdit.CostUnknown } ?: caps.cost, mask = maskMode,
      recompressed = built.recompressed, mime = built.mime, width = built.width, height = built.height,
    )
    runCatching { receipts.put(finalReceipt) }
    val listener = synchronized(lock) {
      if (op.finished) {
        // Annullata o revocata mentre si consegnava: il risultato non resta.
        runCatching { registry.release(op.caller.packageName, listOf(result.id)) }
        if (editItem != null) runCatching { imagesHost?.removeEditResult(op.caller.packageName, op.request.opId) }
        return
      }
      op.receipt = finalReceipt
      op.result = result
      op.done = done
      op.finished = true
      op.finishedAt = clock()
      op.phase = AiAssistImageEdit.PhaseDelivering
      op.listener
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
      AiAssistCompositor.composite(original, op.mask!!, rect, fitted, AiAssistCompositor.feather(original.width, original.height))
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

  private fun fail(op: Op, error: AiAssistError) {
    val (listener, receipt) = synchronized(lock) {
      if (op.finished) return
      op.finished = true
      op.finishedAt = clock()
      op.error = error
      op.awaiting = false
      op.listener to op.receipt
    }
    op.reservation?.cancel()
    receipt?.let { r ->
      runCatching {
        receipts.put(r.copy(state = AiAssistImageEdit.StateFailed, outcome = error.code, reason = error.reason, retryAfterMillis = error.retryAfterMillis, spent = op.spent))
      }
    }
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

  /** Ferma [op] con [error]: il lavoro, la prenotazione, i file; il risultato gia' consegnato resta solo se [keepResult]. */
  private fun stop(op: Op, error: AiAssistError) {
    val already = synchronized(lock) { op.finished }
    if (!already) fail(op, error)
    op.task?.cancel()
    op.worker?.cancel()
    op.started.complete(Unit)
    op.ended.complete(Unit)
    freeSlot(op)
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
    synchronized(lock) { pruneLocked(); jobs[key] }?.let { op -> if (!op.finished || op.result == null) return opStatus(op) }
    val r = runCatching { receipts.get(key) }.getOrNull()
      ?: return AiAssistImageEditWire.status(opId, known = false, phase = null, accepted = false, spent = false)
    if (r.state == AiAssistImageEdit.StateDone) {
      if (!allowResult || r.released) return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, error = AiAssistError(AiAssistError.ResultGone))
      val result = r.resultId?.let { id -> runCatching { registry.regrant(pkg, id) }.getOrNull() }
        ?: return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, error = AiAssistError(AiAssistError.ResultGone))
      val editItem = host.parts.filterIsInstance<AiAssistImagesHost>().firstOrNull()?.editItemFor(pkg, opId)
      val done = AiAssistImageEditWire.done(result, wallClock(), r.width ?: 0, r.height ?: 0, null, r.service, r.model, r.cost ?: AiAssistImageEdit.CostUnknown, r.mask, r.recompressed, editItem)
      return AiAssistImageEditWire.status(opId, true, AiAssistImageEdit.PhaseDelivering, true, true, imageDeleted = true, done = done)
    }
    if (r.state == AiAssistImageEdit.StateFailed) {
      return AiAssistImageEditWire.status(opId, true, null, r.accepted, r.spent, imageDeleted = r.accepted,
        error = AiAssistError(r.outcome ?: AiAssistError.Failed, retryAfterMillis = r.retryAfterMillis, reason = r.reason))
    }
    // Presa in un processo che non c'e' piu' (dovrebbe averla chiusa l'avvio).
    return AiAssistImageEditWire.status(opId, true, null, true, r.spent, error = AiAssistError(AiAssistError.Interrupted))
  }

  private fun opStatus(op: Op): JsonObject = synchronized(lock) {
    AiAssistImageEditWire.status(
      op.request.opId, true, op.phase, true, op.spent, op.awaiting, op.position, op.receivedBytes,
      op.info?.shownWidth, op.info?.shownHeight, op.imageDeleted, op.done, op.error,
    )
  }

  private fun cancel(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    host.consentRefusal(pkg, setOf(AiAssistError.NeedsImageEdit))?.takeIf { it.code == AiAssistError.NotAuthorized && !host.policy.allows(pkg, AiAssistPolicy.ScopeImageEdit) }
      ?.let { return AiAssistProtocol.errorResponse(it) }
    gate(pkg, json)?.let { return AiAssistProtocol.errorResponse(it) }
    val opId = opIdOf(json) ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    val op = synchronized(lock) { jobs[key] }
    if (op != null) {
      if (!op.finished) stop(op, AiAssistError(AiAssistError.Cancelled))
      else op.result?.let { runCatching { registry.release(pkg, listOf(it.id)) }; markReleased(op) }
      return opStatus(op)
    }
    val r = runCatching { receipts.get(key) }.getOrNull()
    if (r == null) {
      // Prima dell'accettazione: PampAI se lo ricorda, e la stessa richiesta arrivata dopo si rifiuta prima di leggere.
      runCatching {
        receipts.put(AiAssistImageEditReceipt(key, pkg, opId, wallClock(), AiAssistImageEdit.StateFailed, accepted = false, outcome = AiAssistError.Cancelled))
      }
      return AiAssistImageEditWire.status(opId, true, null, accepted = false, spent = false, error = AiAssistError(AiAssistError.Cancelled))
    }
    if (r.state == AiAssistImageEdit.StateDone) {
      r.resultId?.let { runCatching { registry.release(pkg, listOf(it)) } }
      runCatching { receipts.put(r.copy(released = true)) }
    }
    return statusOf(pkg, opId, key, allowResult = false)
  }

  private fun release(caller: AiAssistCaller, json: JsonObject?): JsonObject {
    val pkg = caller.packageName
    if (host.policy.entryFor(pkg) == null) return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.NotAuthorized))
    gate(pkg, json)?.let { return AiAssistProtocol.errorResponse(it) }
    val opId = opIdOf(json) ?: return AiAssistProtocol.errorResponse(AiAssistError(AiAssistError.Failed))
    val key = AiAssistImageEdit.receiptKey(pkg, opId)
    val op = synchronized(lock) { jobs[key] }
    val r = runCatching { receipts.get(key) }.getOrNull()
    val id = op?.result?.id ?: r?.resultId
    val n = id?.let { runCatching { registry.release(pkg, listOf(it)) }.getOrDefault(0) } ?: 0
    op?.let { markReleased(it) }
    r?.takeIf { it.state == AiAssistImageEdit.StateDone }?.let { runCatching { receipts.put(it.copy(released = true)) } }
    return AiAssistResultProtocol.releaseResponse(n)
  }

  private fun markReleased(op: Op) {
    val r = synchronized(lock) {
      op.done = null
      op.result = null
      op.error = op.error ?: AiAssistError(AiAssistError.ResultGone)
      op.receipt
    }
    r?.let { runCatching { receipts.put(it.copy(released = true)) } }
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
      else op.result?.let { runCatching { registry.release(packageName, listOf(it.id)) }; markReleased(op) }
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
    val all = synchronized(lock) { jobs.values.filter { !it.finished } }
    all.forEach { stop(it, AiAssistError(AiAssistError.Cancelled)) }
  }

  private fun note(message: String) { log?.let { runCatching { it(message) } } }

  companion object {
    /** Quanto una modifica finita resta in memoria (per la frase del modello nello stato); poi resta la ricevuta. */
    internal const val KeepMillis = 60_000L

    /** La frase del modello: al piu' 2.000 caratteri, ripulita dalle chiavi. */
    const val MaxTextChars = 2_000
  }
}
