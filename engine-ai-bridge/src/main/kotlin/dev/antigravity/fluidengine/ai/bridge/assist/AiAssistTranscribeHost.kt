package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.*

/**
 * P-36a. Una istanza nel grafo di PampAI, anche quando lo avvia un lavoratore. Solo i passaggi tra stati
 * sono serializzati sulla tabella. Codec e servizio girano fuori dal monitor. Ogni ritorno controlla ancora
 * il lavoro e il tentativo prima di scrivere. Né la morte del cliente né una lettura dello stato inviano audio.
 */
class AiAssistTranscriptionHost(
  private val jobs: AiAssistTranscribeJobs,
  private val cloud: AiAssistLongTranscriber,
  private val temps: AiAssistTranscribeTemps,
  private val events: AiAssistTranscribeEvents,
  private val clock: () -> Long = System::currentTimeMillis,
) : AiAssistHostPart() {
  private var device: AiAssistDeviceTranscriber? = null

  /** R38 · P-36b · Forma con trascrittore sul dispositivo (`where = "device"`), compatibile col lambda `clock` finale. */
  constructor(
    jobs: AiAssistTranscribeJobs,
    cloud: AiAssistLongTranscriber,
    temps: AiAssistTranscribeTemps,
    events: AiAssistTranscribeEvents,
    device: AiAssistDeviceTranscriber?,
    clock: () -> Long = System::currentTimeMillis,
  ) : this(jobs, cloud, temps, events, clock) {
    this.device = device
  }

  internal override val feature = AiAssistFeatures.Transcribe
  private val need = setOf(feature.needs)
  @Volatile private lateinit var host: AiAssistHost
  private var dataReady: () -> Boolean = { true }
  private val registry get() = checkNotNull(host.results)
  private val settlements get() = registry.transcriptionSettlements
  private val listeners = mutableMapOf<Pair<String, String>, Progress>()
  private val reservations = mutableMapOf<Pair<String, String>, AiAssistResultReservation>()
  private val running = mutableMapOf<Pair<String, String>, Job>()
  private val preparing = Mutex()
  private val sending = Mutex()
  // Un solo invio per grafo. Sotto jobs, la prenotazione appartiene al tentativo fino alla
  // consegna del suo esito. Dopo la morte del processo non esiste più un proprietario locale.
  private var ownerId: String? = null
  private var ownerWithdrawal: String? = null
  /** R38 · P-39 / P-36b: vero mentre una dettatura a pezzi col nano e' aperta (ha precedenza sui lavori device). */
  private var dictationActive = false

  private class Progress(val listener: AiAssistListener, var seq: Long = 0, var last: Long = -1000L)

  /**
   * Prima di passare la parte ad AiAssistHost, rinvia la lettura finché [ready] è falsa.
   * Utile se un deposito in apertura mostrerebbe un elenco vuoto provvisorio.
   * Di serie si tenta subito. Dopo il primo avvio riuscito la condizione non serve più.
   */
  fun deferUntil(ready: () -> Boolean): AiAssistTranscriptionHost = apply {
    check(!::host.isInitialized)
    dataReady = ready
  }

  /** Avvia o riprova dopo l'apertura dei dati. Anche richieste e worker lo fanno automaticamente. */
  fun retryAttach(): Boolean = ::host.isInitialized && host.ensureAttached(this)

  override fun attach(host: AiAssistHost) {
    this.host = host
    require(host.results != null) { "assist_transcribe richiede il registro dei risultati" }
    check(dataReady())
    synchronized(jobs) {
      // Il consenso e il termine originali precedono qualsiasi avanzamento, anche un ultimo gap.
      sweepJobs()
      val owners = buildMap {
        for (j in jobs.all().filterNot { it.released || revoked(it) }) {
          j.resultId?.let { put(it, j.key) }
          j.control.previousResults.filterValues { it > clock() }.keys.forEach { put(it, j.key) }
        }
      }
      registry.reconcileTranscripts(owners)
      registry.sweep(startup = true)
      jobs.all().forEach(::limitPartial)
      jobs.all().filterNot { it.finished || revoked(it) }.forEach { j ->
        if (j.attempt != null && !stopIfDue(j)) interrupted(j)
        else if (j.reason in AiAssistTranscribe.Choices && j.control.decisionId == null) save(j)
      }
      // Ripristinare gli impegni già presi prima di ammettere altri lavori o parziali.
      jobs.all().filterNot { it.released || revoked(it) }.forEach { j ->
        if (!j.finished || j.resultId == null || j.partialAt != null) {
          try { reserve(j) } catch (_: AiAssistException) { /* Il definitivo già pagato resta consegnabile. */ }
        }
      }
      val live = jobs.all().filterNot { it.finished || revoked(it) }
      temps.cleanOrphans(live)
      live.forEach { j -> events.enqueue(j.packageName, j.jobId, nextCheck(j) ?: clock()) }
    }
  }

  /**
   * R39-AB · Lo stop di un lavoro mentre l'archivio si apre. Lo si ricorda (anche su disco) e lo si applica in [sweepJobs],
   * che viene prima di ogni invio. La risposta resta un rifiuto temporaneo, perché com'è il lavoro ancora non si sa.
   */
  internal override fun whileOpening(packageName: String, method: String, request: JsonObject?): AiAssistError? {
    val id = request?.string("jobId").orEmpty()
    if (method != "transcribe_cancel" || !host.supportsHistory || request?.number("protocol") != 5L ||
      !AiAssistDictation.validOpId(id) || host.results?.transcriptionLedger?.keepStop(packageName, id) != true) return null
    return AiAssistError(AiAssistError.NotReady, retryAfterMillis = 1_000, reason = AiAssistTranscribe.ReasonStopKept, needs = need)
  }

  private fun capabilities(pkg: String): AiAssistTranscribeCapabilities {
    val c = cloud.capabilities(pkg)
    val rows = jobs.all().filter { it.packageName == pkg && !it.finished && !revoked(it) }
    val consentBlocked = host.consentRefusal(pkg, need) != null
    val cloudReason = when {
      consentBlocked -> "consent_required"
      !host.readyForAssist() || !c.ready -> c.reason ?: "not_ready"
      c.services.isEmpty() -> "no_key"
      c.freeOnly && c.services.none { it.effectiveCost in setOf("free", "ask") } -> "free_only_blocked"
      else -> null
    }
    val cloudReady = cloudReason == null
    val devCaps = device?.let { dev ->
      val raw = dev.capabilities(pkg)
      when {
        consentBlocked -> raw.copy(ready = false, reason = "consent_required")
        dictationActive && raw.ready -> raw.copy(ready = false, reason = AiAssistError.DeviceBusy)
        else -> raw
      }
    }
    val ready = cloudReady || devCaps?.ready == true
    val reason = if (ready) null else cloudReason ?: devCaps?.reason
    val busy = if (rows.any { it.state == "transcribing" }) 1 else 0
    return c.copy(
      ready = ready, reason = reason, running = busy, waiting = rows.size - busy,
      device = devCaps, cloudReady = cloudReady, cloudReason = cloudReason,
    )
  }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? = synchronized(jobs) {
    if (AiAssistPolicy.ScopeTranscribe !in entry.scopes) null else AiAssistTranscribeWire.capabilities(capabilities(caller.packageName))
  }

  internal override val methods = listOf("transcribe", "transcribe_status", "transcribe_resume", "transcribe_release",
    "transcribe_cancel", "transcribe_list", "transcribe_estimate").associateWith { method ->
    AiAssistPartMethod { caller, request, listener ->
      val pkg = caller.packageName
      val answer = try {
        synchronized(jobs) { dispatch(pkg, method, request, listener) }
      } catch (e: AiAssistException) {
        buildJsonObject {
          AiAssistProtocol.errorResponse(e.error).forEach { (k, v) -> put(k, v) }; put("type", "refused")
          if (e.error.code == "budget_invalid") put("expectedCurrency", cloud.capabilities(pkg).currency)
          if (e.error.code == AiAssistError.ModelNotInstalled) {
            put("install", device?.capabilities(pkg)?.install ?: AiAssistTranscribe.DefaultInstallUri)
          }
        }
      }
      AiAssistHost.AskOutcome(answer, null)
    }
  }

  internal fun budget(packageName: String, key: String?) = cloud.budget(packageName, key, feature.needs)

  private fun dispatch(pkg: String, method: String, o: JsonObject?, listener: AiAssistListener?): JsonObject {
    val kind = feature.needs
    val id = o?.string("jobId").orEmpty()
    val refusal = host.consentRefusal(pkg, setOf(kind))
    if (refusal != null) {
      // Dopo il no si legge solo la ricevuta dell'annullamento, mai il contenuto o lo stato degli altri.
      if (method == "transcribe_status" && host.policy.allows(pkg, feature.needs) && AiAssistDictation.validOpId(id) &&
        jobs.get(pkg, id)?.reason == "consent_revoked") {
        return AiAssistTranscribeWire.status(AiAssistTranscriptionStatus(id, "cancelled", "consent_revoked", audioReleased = true))
      }
      throw AiAssistException(refusal)
    }
    if (!host.supportsHistory || o?.number("protocol") != 5L) {
      throw AiAssistException(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(kind)))
    }
    if (method == "transcribe_cancel" && AiAssistDictation.validOpId(id)) {
      // Con chiamante e protocollo già verificati si può ritirare la copia in memoria
      // anche se la prima lettura del deposito non è disponibile.
      withdrawCopies(pkg to id)
    }
    sweep()
    when (method) {
      "transcribe_estimate" -> {
        val duration = o.number("durationMillis") ?: assistFail("failed")
        if (duration !in 1..AiAssistTranscribe.MaxDurationMillis) assistFail("audio_too_long")
        val where = if ("where" in o) o.string("where") ?: assistFail("failed") else AiAssistTranscribe.WhereCloud
        if (where !in setOf(AiAssistTranscribe.WhereCloud, AiAssistTranscribe.WhereDevice)) assistFail("not_ready")
        val c = capabilities(pkg)
        if (where == AiAssistTranscribe.WhereDevice) {
          val dev = device ?: assistFail(AiAssistError.DeviceUnsupported)
          val dc = dev.capabilities(pkg)
          if (dc.reason == AiAssistError.ModelNotInstalled) assistFail(AiAssistError.ModelNotInstalled)
          if (dc.reason == AiAssistError.DeviceUnsupported) assistFail(AiAssistError.DeviceUnsupported)
          if (!dc.ready && !dc.installed) assistFail(dc.reason ?: AiAssistError.NotReady)
          return buildJsonObject {
            put("minMicros", 0L); put("maxMicros", 0L)
            put("unknown", false); put("currency", c.currency); put("service", AiAssistTranscribe.WhereDevice)
          }
        }
        val r = AiAssistTranscribeRequest(AiAssistDictation.newOpId(), "audio/mp4", duration,
          timestamps = o.string("timestamps") ?: "word")
        r.check()
        val options = options(pkg, r, c, estimate = true)
        val prices = options.mapNotNull { it.price(duration) }
        return buildJsonObject {
          // Il pezzo lungo può usare la tariffa più alta e quello breve un altro minimo.
          val margin = options.mapNotNull { it.price(1) }.maxOrNull()
          val maxima = if (margin == null) emptyList() else options.mapNotNull { it.upperBound(duration, margin) }
          val maximum = maxima.maxOrNull().takeIf { maxima.size == options.size }
          put("minMicros", prices.minOrNull()); put("maxMicros", maximum)
          put("unknown", maximum == null); put("currency", c.currency); put("service", options.first().service)
        }
      }
      "transcribe_list" -> return buildJsonObject {
        put("jobs", buildJsonArray {
          jobs.all().filter { it.packageName == pkg && !it.released && !revoked(it) }.forEach { row ->
            add(buildJsonObject {
              put("jobId", row.jobId); put("state", row.state); put("createdAt", row.createdAt); put("expiresAt", row.expiresAt)
            })
          }
        })
      }
    }
    if (!AiAssistDictation.validOpId(id)) assistFail("failed")
    val row = jobs.get(pkg, id)
    if (row != null && !row.released && revoked(row)) assistFail("not_authorized")
    if (method == "transcribe") {
      val (r, a) = AiAssistTranscribeWire.requestOf(pkg, o)
      if (row != null) {
        val old = row.audio
        if (old != null && (old.bytes != a.bytes || (old.fingerprint != null && a.fingerprint != null &&
          old.fingerprint != a.fingerprint) || (old.uri != a.uri && (old.fingerprint == null || a.fingerprint == null)))) {
          assistFail("job_conflict")
        }
      }
      if (listener != null && row?.finished != true) listeners[pkg to id] = Progress(listener)
      val current = try { row ?: accept(pkg, r, a) } catch (e: Exception) {
        listeners.remove(pkg to id)
        throw e
      }
      return JsonObject(status(current) + ("type" to JsonPrimitive("started")))
    }
    val j = row ?: assistFail(AiAssistError.ResultGone)
    val next = when (method) {
      "transcribe_cancel" -> cancel(j, "by_app")
      "transcribe_release" -> if (!j.finished) assistFail("busy") else release(j)
      "transcribe_resume" -> resume(j, o, fromApp = true)
      else -> if (j.reason in AiAssistTranscribe.Choices && !j.read) save(j.copy(read = true)) else j
    }
    return status(next, method == "transcribe_status" && o.flag("partial") == true)
  }

  private fun budgets(pkg: String, r: AiAssistTranscribeRequest) = listOfNotNull(
    cloud.budget(pkg, null, "transcribe"), r.budget.key?.let { cloud.budget(pkg, it, "transcribe") })

  private fun options(
    pkg: String, r: AiAssistTranscribeRequest, c: AiAssistTranscribeCapabilities, estimate: Boolean = false,
  ): List<AiAssistTranscribeService> {
    if (!c.cloudReady) assistFail("not_ready")
    if ((r.budget.maxMicros != null || r.budget.currency != null) && r.budget.currency != c.currency) assistFail("budget_invalid")
    var rows = c.services.filter { !c.freeOnly || it.effectiveCost in setOf("free", "ask") }
    if (!estimate && r.language == "auto") rows = rows.filter { it.auto }.ifEmpty { assistFail("language_unsupported") }
    if (r.budget.maxMicros != null || budgets(pkg, r).any { it.capMicros != null }) {
      rows = rows.filter { it.effectiveCost == "ask" || it.price(1) != null }.ifEmpty { assistFail("price_unknown_with_cap") }
    }
    val ordered = rows.sortedByDescending { AiAssistTranscribe.Timings.indexOf(it.timing) >= AiAssistTranscribe.Timings.indexOf(r.timestamps) }
      .ifEmpty { assistFail("not_ready") }
    if (!c.freeOnly) return ordered
    val (free, pending) = ordered.partition { it.effectiveCost == "free" }
    return free + pending
  }

  private fun spaceFor(duration: Long?) =
    200_000_000L + (duration ?: AiAssistTranscribe.MaxDurationMillis) * 62 / 10

  private fun accept(pkg: String, r: AiAssistTranscribeRequest, a: AiAssistTranscribeAudio): AiAssistTranscribeJob {
    val c = capabilities(pkg)
    if (c.waiting >= AiAssistTranscribe.MaxWaiting) assistFail("queue_full")
    if (r.where == AiAssistTranscribe.WhereDevice) {
      val dev = device ?: assistFail(AiAssistError.DeviceUnsupported)
      val dc = dev.capabilities(pkg)
      if (dc.reason == AiAssistError.ModelNotInstalled) assistFail(AiAssistError.ModelNotInstalled)
      if (dc.reason == AiAssistError.DeviceUnsupported) assistFail(AiAssistError.DeviceUnsupported)
      if (dc.reason == AiAssistError.ForegroundNotAllowed) assistFail(AiAssistError.ForegroundNotAllowed)
      if (!dc.ready && !dc.installed) assistFail(dc.reason ?: AiAssistError.NotReady)
      if (!dc.speaks(r.language)) assistFail(AiAssistError.LanguageUnsupported)
      if (r.mode !in dc.modes) assistFail("failed")
      if (!dev.startForeground(pkg, r.jobId)) assistFail(AiAssistError.ForegroundNotAllowed)
      val missing = spaceFor(r.durationMillis) - temps.availableBytes().coerceAtLeast(0)
      if (missing > 0) throw AiAssistException(AiAssistError(AiAssistError.NoSpace, maxBytes = missing))
      val row = AiAssistTranscribeJob(pkg, r.jobId, clock(), r, a, AiAssistTranscriptionReceipt(c.currency),
        control = AiAssistTranscribeControl(consentRevision = revision(pkg)))
      if (revoked(row)) assistFail("consent_required")
      reserve(row)
      try {
        val j = save(row)
        events.enqueue(pkg, r.jobId, clock())
        return j
      } catch (e: Exception) {
        reservations.remove(row.key)?.close()
        throw e
      }
    }
    val services = options(pkg, r, c)
    val missing = spaceFor(r.durationMillis) - temps.availableBytes().coerceAtLeast(0)
    if (missing > 0) throw AiAssistException(AiAssistError(AiAssistError.NoSpace, maxBytes = missing))
    val row = AiAssistTranscribeJob(pkg, r.jobId, clock(), r, a, AiAssistTranscriptionReceipt(c.currency),
      control = AiAssistTranscribeControl(consentRevision = revision(pkg)))
    if (revoked(row)) assistFail("consent_required")
    reserve(row)
    try {
      val j = approval(row, services) ?: save(row)
      events.enqueue(pkg, r.jobId, clock())
      return j
    } catch (e: Exception) {
      reservations.remove(row.key)?.close()
      throw e
    }
  }

  private fun approval(j: AiAssistTranscribeJob, services: List<AiAssistTranscribeService>): AiAssistTranscribeJob? {
    val first = services.first()
    if (first.effectiveCost == "ask") {
      // La pausa identifica la chiave di quel momento anche se cambia l'ordine dei servizi.
      val quote = AiAssistSpendQuote(first.service, first.model, first.keyRevision, null, j.receipt.currency)
      return pause(j.copy(control = j.control.copy(quote = quote)), "key_billing")
    }
    val candidates = services.filter { service ->
      val billed = service.service.lowercase() in setOf("gemini", "groq") && service.effectiveCost == "paid"
      val unknown = service.price(1) == null
      val ceiling = j.control.approvedCeilings[service.consentKey]
      val covered = if (unknown) service.consentKey in j.approvedModels || cloud.approved(j.packageName, service)
        else ceiling != null && (service.remaining(j) ?: Long.MAX_VALUE) <= ceiling - j.receipt.spentMicros
      service.effectiveCost != "ask" && (billed && j.audioReleased || unknown) && !covered
    }
    val selected = candidates.firstOrNull() ?: return null
    // Prezzo noto con chiave fatturata: autorizzare il servizio effettivo dopo la misura dei tagli.
    val amount = if (j.audioReleased) selected.remaining(j) else null
    val quote = AiAssistSpendQuote(selected.service, selected.model, selected.keyRevision, amount, j.receipt.currency)
    return pause(j.copy(confirmModels = setOf(selected.consentKey), control = j.control.copy(quote = quote)), "price_confirm")
  }

  // La prenotazione accompagna il lavoro anche mentre il servizio risponde. Si rinnova dopo la morte
  // del processo o dopo un'attesa lunga. Il parziale può usare solo un altro posto libero.
  private fun reserve(j: AiAssistTranscribeJob): AiAssistResultReservation {
    reservations[j.key]?.takeIf { it.active }?.let { return it }
    val estimate = ((j.durationMillis ?: AiAssistTranscribe.MaxDurationMillis) / 4 + 4096).coerceAtMost(AiAssistResultReader.MaxTranscriptBytes)
    return when (val admission = registry.admit(j.packageName, AiAssistResult.KindTranscript, estimate, feature.needs)) {
      is AiAssistResultAdmission.Refused -> throw AiAssistException(admission.error)
      is AiAssistResultAdmission.Admitted -> admission.reservation.also { reservations[j.key] = it }
    }
  }

  private fun deviceCanTakeOver(j: AiAssistTranscribeJob): Boolean {
    val dev = device ?: return false
    val dc = dev.capabilities(j.packageName)
    val lang = j.request?.language ?: "auto"
    return dc.installed && dc.speaks(lang)
  }

  private fun status(j: AiAssistTranscribeJob, partial: Boolean = false): JsonObject {
    val stamp = host.admissionStamp(j.packageName, feature.needs)
    if (!j.released && revoked(j)) assistFail("not_authorized")
    val show = j.state == "done" || j.reason == "expired" || (partial && j.chunks.isNotEmpty() && !j.finished)
    val result = if (show && !j.released) result(j, stamp) else null
    val choices = when (j.reason) {
      "uncertain_spend" -> listOf("retry", "skip")
      "words_quota" -> listOfNotNull(
        "wait", "continue_without_words",
        AiAssistTranscribe.WhereDevice.takeIf { deviceCanTakeOver(j) },
        "other_service".takeIf { j.fallback != null },
      )
      "waiting_foreground", AiAssistError.DeviceTimeLimit -> listOf("resume")
      "key_billing" -> listOf("free", "billing", "billing_assumed")
      "price_confirm" -> listOf("confirm", "cancel")
      else -> emptyList()
    }
    val answer = when (j.reason) {
      "price_confirm", "key_billing" -> "pampai"
      "words_quota", "uncertain_spend", "waiting_foreground", AiAssistError.DeviceTimeLimit -> j.request?.ui?.answerIn
      else -> null
    }
    val install = if (j.reason == AiAssistError.ModelNotInstalled) {
      device?.capabilities(j.packageName)?.install ?: AiAssistTranscribe.DefaultInstallUri
    } else null
    val position = if (j.finished || j.state == "transcribing") null else jobs.all()
      .filter { it.packageName == j.packageName && !it.finished && !revoked(it) }.indexOfFirst { it.key == j.key } + 1
    val s = AiAssistTranscriptionStatus(j.jobId, j.state, j.reason, position, j.parts.lastOrNull()?.endMillis ?: 0,
      j.durationMillis, j.chunks.count { it.status == "done" }, j.parts.size, j.chunks.lastOrNull()?.endMillis ?: 0,
      j.audioReleased, j.eligibleAt, j.expiresAt, choices, answer,
      if (answer == "pampai") events.confirmUri(j.packageName, j.jobId) else null,
      j.fallback, j.receipt, resultGone = j.released, decisionId = j.control.decisionId,
      estimatedMicros = j.control.quote?.estimatedMicros, install = install,
      where = j.request?.where ?: AiAssistTranscribe.WhereCloud,
      service = j.control.quote?.service.takeIf { j.reason == "key_billing" })
    val ref = result?.let {
      val now = clock()
      val ttl = minOf((it.expiresAtMillis - now).coerceAtLeast(0L), registry.limits.transcriptGrantMillis)
      JsonObject(it.json(now) + ("expiresInMillis" to JsonPrimitive(ttl)))
    }
    return AiAssistTranscribeWire.status(s, ref)
  }

  private fun result(j: AiAssistTranscribeJob, stamp: List<Long>): AiAssistResult? {
    val now = clock()
    if (j.resultId != null && (j.partialAt == null || !j.finished && now - j.partialAt < 60_000)) {
      registry.regrant(j.packageName, j.resultId)?.let { return it }
    }
    val missing = buildList {
      if (j.reason == "expired") {
        j.parts.drop(j.chunks.size).forEach { part ->
          add(AiAssistTranscriptionChunk(size + j.chunks.size, part.startMillis, part.endMillis, "missing"))
        }
        val from = j.parts.lastOrNull()?.endMillis ?: 0L
        if (j.durationMillis != null && from < j.durationMillis) {
          add(AiAssistTranscriptionChunk(size + j.chunks.size, from, j.durationMillis, "missing"))
        }
      }
    }
    val transcript = AiAssistTranscriptionResult(j.jobId, j.state == "done", j.durationMillis ?: 0,
      j.language, j.languageSource, j.chunks + missing, j.segments)
    val kind = AiAssistResult.KindTranscript
    val bytes = transcript.json().toByteArray()
    val place = if (!j.finished) {
      // Un parziale è facoltativo. Non consuma mai il posto del definitivo, nemmeno durante l'invio.
      try { reserve(j) } catch (_: AiAssistException) { return null }
      when (val admission = registry.admit(j.packageName, kind, bytes.size.toLong(), feature.needs)) {
        is AiAssistResultAdmission.Admitted -> admission.reservation
        is AiAssistResultAdmission.Refused -> return j.resultId?.let { registry.regrant(j.packageName, it) }
      }
    } else {
      // Come in P-31a, la consegna pagata non ripete l'ammissione. Al riavvio può essere
      // scaduta la prenotazione in memoria, oppure il vecchio parziale può occupare l'ultimo posto.
      reservations.remove(j.key)?.takeIf { it.active }
    }
    return place.use {
      val file = registry.newFile(kind)
      val ref = try {
        file.writeBytes(bytes)
        host.publishIfCurrent(stamp, j.packageName, feature.needs, kind, "application/json", file,
          ttlMillis = if (j.finished) (j.expiresAt - now).coerceAtLeast(1) else registry.limits.transcriptGrantMillis,
          opId = j.jobId, reservation = place)
      } finally { file.delete() }
      val previous = j.control.previousResults.filterValues { it > now }.toMutableMap()
      // I parziali già letti restano validi per la durata annunciata. Scadono da soli nel registro.
      j.resultId?.let { id ->
        registry.get(j.packageName, id)?.let { previous[id] = minOf(it.expiresAtMillis, now + registry.limits.transcriptGrantMillis) }
      }
      try {
        jobs.put(j.copy(resultId = ref.id, partialAt = now.takeUnless { j.finished },
          control = j.control.copy(previousResults = previous)))
      } catch (e: Exception) {
        if (jobs.get(j.packageName, j.jobId)?.resultId != ref.id) registry.release(j.packageName, listOf(ref.id))
        throw e
      }
      // Se il commit ha atteso mentre il consenso veniva revocato, non consegnare l'ID ritirato.
      registry.get(j.packageName, ref.id)
    }
  }

  /**
   * Riapertura nello stesso processo. Si ripropone solo il saldo del tentativo ancora aperto,
   * senza ricalcolare importo, quota o ID della decisione. Un nuovo no prevale sul testo anche
   * se il deposito continua a rifiutare la liquidazione.
   */
  private fun reconcile(proof: AiAssistSettlement, withdrawal: String? = null): AiAssistTranscribeJob {
    val safe = if (withdrawal == null) proof else withdrawn(proof, withdrawal, clock()).also(settlements::remember)
    val current = settlements.read(jobs, safe)
    observeRemoval(current)
    if (!safe.matches(current)) return confirmed(safe, current)
    val j = safe.proposed
    val cancelled = safe.revoked || !j.released && (current.released || revoked(j))
    val now = clock()
    val pending = when {
      cancelled -> withdrawn(safe, if (safe.revoked) "consent_revoked" else current.reason ?: "consent_revoked", now)
      !j.finished && now >= safe.deadline -> safe.withRow(j.copy(state = "failed", reason = "expired",
        audioReleased = true, finishedAt = now, expiresAt = now + AiAssistTranscribe.Lifetime, eligibleAt = null,
        control = j.control.copy(decisionId = null, checkAt = null, quote = null)))
      else -> safe
    }
    if (pending !== safe) settlements.remember(pending)
    if (pending.proposed.state == "cancelled") dropFiles(current)
    val saved = writeSettlement(current, pending) ?: throw AiAssistSettlementPending()
    return confirmed(pending, saved)
  }

  /** La proposta di rilascio è già priva dei riferimenti. Prima di ogni scrittura,
   * anche alla ripresa, li prendiamo dalla riga ancora aperta dello stesso tentativo.
   * Se manca la rilettura restano in attesa della prima osservazione attendibile. */
  private fun writeSettlement(current: AiAssistTranscribeJob, proof: AiAssistSettlement): AiAssistTranscribeJob? {
    if (!proof.matches(current)) throw AiAssistSettlementPending()
    if (proof.proposed.released) settlements.awaitRemoval(current)
    val saved = settlements.write(jobs, proof)
    if (saved != null) observeRemoval(saved)
    else if (proof.verifiedOpen(current)) observeRemoval(current)
    return saved
  }

  /** La prima lettura utile può arrivare dopo un commit già riuscito. In entrambi i percorsi
   * la prova rimane fino al controllo della proroga e all'eventuale chiusura senza altro saldo.
   * Una riga di un'altra generazione o un avanzamento ulteriore non sono questa proposta. */
  private fun confirmed(proof: AiAssistSettlement, saved: AiAssistTranscribeJob): AiAssistTranscribeJob {
    val result = if (proof.revoked && !saved.released && saved.createdAt == proof.proposed.createdAt &&
      saved.control.consentRevision == proof.consentRevision && saved.attempt == null) {
      finish(saved, "cancelled", "consent_revoked")
    } else if (saved == proof.proposed && !saved.finished && saved.expiresAt > proof.deadline) {
      when {
        revoked(saved) -> finish(saved, "cancelled", "consent_revoked")
        clock() >= proof.deadline -> finish(saved, "failed", "expired")
        else -> saved
      }
    } else saved
    settlements.confirmed(proof)
    return result
  }

  private fun withdrawn(proof: AiAssistSettlement, reason: String, now: Long): AiAssistSettlement {
    val row = proof.proposed
    return proof.withRow(stripped(row).copy(state = "cancelled", reason = reason, audioReleased = true,
      finishedAt = row.finishedAt ?: now, expiresAt = if (row.finished) row.expiresAt else now + AiAssistTranscribe.Lifetime,
      eligibleAt = null))
  }

  private fun reconcilePending() {
    completeRetirements()
    for (result in settlements.received()) applyReturn(result)
    for (proof in settlements.pending()) {
      val row = reconcile(proof)
      if (!row.released && !row.finished) {
        if (row.notified && row.reason in AiAssistTranscribe.Choices) {
          runCatching { events.notifyChoice(row.packageName, row.jobId) }
        }
        events.enqueue(row.packageName, row.jobId, nextCheck(row) ?: clock())
      }
    }
  }

  private fun save(j: AiAssistTranscribeJob, settlement: String? = null, progress: Boolean = false): AiAssistTranscribeJob {
    val old = jobs.get(j.packageName, j.jobId)
    val changed = old?.state != j.state || old.reason != j.reason ||
      old.fallback != j.fallback || old.control.fallbackRoute != j.control.fallbackRoute
    val attention = changed && (j.reason in AiAssistTranscribe.Choices ||
      j.reason in setOf("uri_lost", "charge_unresolved", "budget", AiAssistError.ModelNotInstalled))
    val notify = attention && j.request?.ui?.answerIn != "app"
    val id = when {
      j.reason !in AiAssistTranscribe.Choices -> null
      changed || j.control.decisionId == null -> AiAssistDictation.newOpId()
      else -> j.control.decisionId
    }
    val next = j.copy(control = j.control.copy(decisionId = id,
      quote = j.control.quote.takeIf { j.reason == "price_confirm" || j.reason == "key_billing" }))
    val updated = if (attention) next.copy(pauseScreenMillis = events.screenMillis(), read = false, notified = notify) else next
    // Le letture del deposito e del consenso possono attendere. Solo dopo l'ultima lettura si può
    // decidere e calcolare una proroga. Per la scrittura vale ancora il termine della riga iniziale.
    val row = if (progress) {
      if (revoked(j)) return finish(updated, "cancelled", "consent_revoked", settlement)
      val now = clock()
      if (now >= j.expiresAt) return finish(updated, "failed", "expired", settlement)
      updated.copy(expiresAt = now + AiAssistTranscribe.Lifetime)
    } else updated
    if (settlement == null) jobs.put(row) else {
      val attempt = checkNotNull(old?.attempt)
      // Le due letture della riga devono riferirsi al medesimo tentativo fisico.
      if (settlements.received().any { it.job == j.key && it.attemptId != attempt.attemptId }) {
        throw AiAssistSettlementPending()
      }
      val proof = AiAssistSettlement(attempt.attemptId, settlement, old.expiresAt, row)
      // Un solo secondo tentativo dopo un rollback accertato. Un ulteriore errore risale
      // al chiamante. Il prossimo ingresso riparte dalla prova, mai dal solo marcatore.
      val saved = writeSettlement(old, proof)?.let { confirmed(proof, it) } ?: reconcile(proof)
      if (saved != row) return saved
    }
    if (progress && settlement == null) {
      // La scrittura ha già liquidato il tentativo. Un termine attraversato durante il commit
      // chiude il lavoro senza liquidare di nuovo e senza perdere il pezzo ricevuto.
      if (revoked(row)) return finish(row, "cancelled", "consent_revoked")
      if (clock() >= j.expiresAt) return finish(row, "failed", "expired")
    }
    if ((attention || (changed && j.finished)) && (j.request ?: old?.request)?.ui?.bell == true) {
      runCatching { events.bell(j.packageName, j.jobId, j.state) }
    }
    if (notify) runCatching { events.notifyChoice(j.packageName, j.jobId) }
    val channel = listeners[j.key] ?: return row
    if (changed && (j.reason == "price_confirm" || old?.reason == "price_confirm")) {
      send(channel, buildJsonObject {
        put("type", "confirm"); put("seq", ++channel.seq); put("state", if (j.reason == "price_confirm") "waiting" else "done")
      })
    }
    if (j.finished || clock() - channel.last >= 1000) {
      channel.last = clock()
      val alive = send(channel, buildJsonObject {
        put("type", if (j.finished) j.state else "progress"); put("seq", ++channel.seq); put("state", j.state)
        put("chunksDone", j.chunks.count { it.status == "done" }); put("chunksTotal", j.parts.size)
        put("coveredMillis", j.chunks.lastOrNull()?.endMillis ?: 0)
      })
      if (!alive || j.finished) {
        listeners.remove(j.key)
        runCatching { channel.listener.closed() }
      }
    }
    return row
  }

  private fun send(channel: Progress, event: JsonObject) = runCatching { channel.listener.deliver(event.toString()) }.getOrDefault(false)

  private fun nextCheck(j: AiAssistTranscribeJob): Long? {
    if (j.reason != "waiting_quota") return j.control.checkAt
    return j.control.checkAt ?: j.eligibleAt ?: j.control.quotas[j.control.waitRoute]?.checkAt
      ?: j.control.quotas.values.minOfOrNull { it.checkAt }
  }

  private fun pause(
    j: AiAssistTranscribeJob, reason: String, at: Long? = null, fallback: String? = null, settlement: String? = null,
    checkAt: Long? = null,
  ): AiAssistTranscribeJob {
    val now = clock()
    val waiting = reason == "waiting_quota" || checkAt != null
    // Un giro senza modelli o senza rete non è una decisione sulla rotta. Conservare
    // il risveglio anche se una pausa tecnica sostituisce il motivo mostrato sul filo.
    val pending = reason != "words_quota" && j.control.fallbackRoute == null &&
      (j.control.waitRoute != null || j.control.checkAt != null)
    val real = (at ?: j.eligibleAt?.takeIf { pending })?.takeIf { it > now }
    val check = if (waiting) {
      // Un altro «aspetta» a finestra già trascorsa richiede un risveglio futuro. La data
      // interna non va sul filo come se provenisse dal servizio.
      (checkAt ?: real ?: j.control.quotas[j.control.waitRoute]?.checkAt)?.takeIf { it > now } ?: (now + 60_000L)
    } else j.control.checkAt?.takeIf { pending && it > now }
    val row = save(j.copy(state = "paused", reason = reason, eligibleAt = real, fallback = fallback,
      control = j.control.copy(checkAt = check)), settlement)
    nextCheck(row)?.let { events.enqueue(row.packageName, row.jobId, it) }
    return row
  }

  private fun wake(j: AiAssistTranscribeJob, settlement: String? = null): AiAssistTranscribeJob {
    val next = save(j.copy(state = if (j.audioReleased) "queued" else "preparing", reason = null,
      eligibleAt = null, fallback = null, resumed = true, pauseScreenMillis = null), settlement)
    events.enqueue(j.packageName, j.jobId, clock())
    return next
  }

  /** Solo dal foglio di PampAI, mai da una scelta passata sul filo. Il sì riguarda i modelli mostrati. */
  fun confirmPrice(packageName: String, jobId: String, approved: Boolean): AiAssistChoiceOutcome =
    confirmPrice(packageName, jobId, approved, null)

  /**
   * R39-AB · L'esito dice se la risposta è salvata. Con [AiAssistChoiceOutcome.NotReady] (Aria sta aprendo i suoi archivi) il
   * lavoro è ancora in pausa e niente si spende: tenere il foglio e riprovare. Con [AiAssistChoiceOutcome.Stale] il prezzo
   * mostrato non vale più: rileggere il lavoro.
   */
  fun confirmPrice(packageName: String, jobId: String, approved: Boolean, decisionId: String?): AiAssistChoiceOutcome = synchronized(jobs) {
    if (!retryAttach()) return@synchronized AiAssistChoiceOutcome.NotReady
    val j = jobs.get(packageName, jobId)?.takeIf { it.reason == "price_confirm" } ?: return@synchronized AiAssistChoiceOutcome.Stale
    if (stopIfDue(j) || decisionId == null || decisionId != j.control.decisionId) return@synchronized AiAssistChoiceOutcome.Stale
    if (approved) {
      val estimate = j.control.quote?.estimatedMicros
      val ceilings = if (estimate == null) j.control.approvedCeilings else {
        j.control.approvedCeilings + j.confirmModels.associateWith { Math.addExact(j.receipt.spentMicros, estimate) }
      }
      wake(j.copy(approvedModels = j.approvedModels + j.confirmModels, confirmModels = emptySet(),
        control = j.control.copy(approvedCeilings = ceilings)))
    } else cancel(j, "price_refused")
    AiAssistChoiceOutcome.Applied
  }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("confirmPrice")
  fun confirmPriceWithoutOutcome(packageName: String, jobId: String, approved: Boolean) { confirmPrice(packageName, jobId, approved) }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("confirmPrice")
  fun confirmPriceWithoutOutcome(packageName: String, jobId: String, approved: Boolean, decisionId: String?) {
    confirmPrice(packageName, jobId, approved, decisionId)
  }

  /** Dopo la scelta in Chiavi. Prima di spendere si rilegge comunque la chiave corrente. L'esito come in [confirmPrice]. */
  fun billingChanged(packageName: String, jobId: String): AiAssistChoiceOutcome = synchronized(jobs) {
    if (!retryAttach()) return@synchronized AiAssistChoiceOutcome.NotReady
    val j = jobs.get(packageName, jobId)?.takeIf { it.reason == "key_billing" && !stopIfDue(it) }
      ?: return@synchronized AiAssistChoiceOutcome.Stale
    wake(j)
    AiAssistChoiceOutcome.Applied
  }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("billingChanged")
  fun billingChangedWithoutOutcome(packageName: String, jobId: String) { billingChanged(packageName, jobId) }

  /** Solo PampAI, dopo il sì nel foglio. La ripetizione del lavoro originale non cambia mai il tetto. */
  fun raiseJobCap(packageName: String, jobId: String, maxMicros: Long, currency: String): Boolean = synchronized(jobs) {
    if (!retryAttach()) return@synchronized false
    val j = jobs.get(packageName, jobId)?.takeIf { it.reason == "budget" } ?: return@synchronized false
    val r = j.request ?: return@synchronized false
    val old = r.budget.maxMicros ?: return@synchronized false
    if (maxMicros <= old || currency != j.receipt.currency || stopIfDue(j)) return@synchronized false
    wake(j.copy(request = r.copy(budget = r.budget.copy(maxMicros = maxMicros))))
    true
  }

  /** Scelte mostrate da PampAI. La vecchia firma non può autorizzare una ripetizione a pagamento. */
  fun choose(packageName: String, jobId: String, choice: String): AiAssistChoiceOutcome = choose(packageName, jobId, choice, null)

  /**
   * L'esito come in [confirmPrice]. [AiAssistChoiceOutcome.Stale] anche quando il servizio proposto è cambiato mentre la
   * persona sceglieva: il lavoro chiede di nuovo, con un altro `decisionId`. Una scelta che il lavoro non ammette resta
   * un'[AiAssistException], come prima.
   */
  fun choose(packageName: String, jobId: String, choice: String, decisionId: String?): AiAssistChoiceOutcome = synchronized(jobs) {
    if (!retryAttach()) return@synchronized AiAssistChoiceOutcome.NotReady
    val row = jobs.get(packageName, jobId) ?: return@synchronized AiAssistChoiceOutcome.Stale
    if (row.finished || row.reason !in setOf("words_quota", "uncertain_spend", "waiting_foreground", AiAssistError.DeviceTimeLimit) || stopIfDue(row)) return@synchronized AiAssistChoiceOutcome.Stale
    val next = resume(row, buildJsonObject {
      decisionId?.let { put("decisionId", it) }
      when (row.reason) {
        "words_quota" -> put("words", choice)
        "uncertain_spend" -> put("uncertain", choice)
        "waiting_foreground", AiAssistError.DeviceTimeLimit -> {
          if (choice != "resume") assistFail("failed")
          put("resume", true)
        }
      }
    }, false)
    // resume lascia la riga com'è solo per una risposta a una decisione superata. N2: se invece l'alternativa mostrata è
    // cambiata, il lavoro fa la stessa domanda con una decisione nuova, e la risposta data non vale per quella.
    val askedAgain = next.reason == "words_quota" && next.control.decisionId != row.control.decisionId
    if (next === row || askedAgain) AiAssistChoiceOutcome.Stale else AiAssistChoiceOutcome.Applied
  }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("choose")
  fun chooseWithoutOutcome(packageName: String, jobId: String, choice: String) { choose(packageName, jobId, choice) }

  @Deprecated("Senza esito, mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  @JvmName("choose")
  fun chooseWithoutOutcome(packageName: String, jobId: String, choice: String, decisionId: String?) {
    choose(packageName, jobId, choice, decisionId)
  }

  /**
   * R38 · P-36b · Chiamato da `Service.onTimeout` (Android 15+, limite 6 ore `mediaProcessing`): ferma il pezzo
   * locale in corso senza spesa incerta e mette il lavoro in `paused / device_time_limit` con `needsChoice = true`.
   */
  fun onDeviceTimeout(packageName: String, jobId: String) =
    onDevicePaused(packageName, jobId, AiAssistError.DeviceTimeLimit)

  /**
   * R38 · P-36b · Segnala una pausa del servizio o del dispositivo su un lavoro `where = device`
   * (`waiting_foreground`, `device_time_limit`, `battery`, `thermal`, `device_busy`, `model_not_installed`).
   */
  fun onDevicePaused(packageName: String, jobId: String, reason: String) {
    require(reason in setOf(
      AiAssistError.Battery, AiAssistError.Thermal, AiAssistError.DeviceBusy,
      AiAssistError.DeviceTimeLimit, "waiting_foreground", AiAssistError.ModelNotInstalled,
      AiAssistError.DeviceUnsupported,
    ))
    if (!retryAttach()) return
    synchronized(jobs) {
      val j = jobs.get(packageName, jobId) ?: return@synchronized
      if (j.finished || revoked(j) || j.request?.where != AiAssistTranscribe.WhereDevice) return@synchronized
      running[j.key]?.cancel()
      val cleared = if (j.attempt != null) j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)) else j
      pause(cleared, reason, settlement = if (j.attempt != null) "NOT_DISPATCHED" else null)
    }
  }

  /** R38 · P-39 / P-36b · Vero mentre una dettatura a pezzi col nano e' aperta. */
  internal fun isDictationActive(): Boolean = synchronized(jobs) { dictationActive }

  /** R38 · P-39 / P-36b · La dettatura col nano ha la precedenza: mette in pausa `device_busy` i lavori locali. */
  internal fun onDictationStarted() = synchronized(jobs) {
    dictationActive = true
    if (!retryAttach()) return@synchronized
    for (j in jobs.all()) {
      if (!j.finished && !revoked(j) && j.request?.where == AiAssistTranscribe.WhereDevice &&
        j.audioReleased && j.state in setOf("transcribing", "queued")) {
        running[j.key]?.cancel()
        val cleared = if (j.attempt != null) j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)) else j
        pause(cleared, AiAssistError.DeviceBusy, settlement = if (j.attempt != null) "NOT_DISPATCHED" else null)
      }
    }
  }

  /** R38 · P-39 / P-36b · Finita o annullata la dettatura col nano: riprendono i lavori fermi in `device_busy`. */
  internal fun onDictationFinished() = synchronized(jobs) {
    dictationActive = false
    if (!retryAttach()) return@synchronized
    for (j in jobs.all()) {
      if (!j.finished && !revoked(j) && j.reason == AiAssistError.DeviceBusy) {
        wake(j)
      }
    }
  }

  private fun resume(j: AiAssistTranscribeJob, o: JsonObject, fromApp: Boolean): AiAssistTranscribeJob {
    if (j.state != "paused" || listOf("uri", "uncertain", "words", "resume").count { it in o } != 1) assistFail("failed")
    if (j.reason in setOf("uncertain_spend", "words_quota", "waiting_foreground", AiAssistError.DeviceTimeLimit) &&
      (j.control.decisionId == null || j.control.decisionId != o.string("decisionId"))) {
      return j // tocco obsoleto o duplicato, anche dopo un riavvio
    }
    if (fromApp && j.reason !in setOf("uri_lost", AiAssistError.ModelNotInstalled) && j.request?.ui?.answerIn != "app") {
      assistFail("not_authorized")
    }
    return when (j.reason) {
      "uri_lost" -> {
        val uri = o.string("uri") ?: assistFail("failed")
        AiAssistTranscribe.checkUri(j.packageName, uri)
        wake(j.copy(audio = j.audio!!.copy(uri = uri)))
      }
      "waiting_foreground", AiAssistError.DeviceTimeLimit, AiAssistError.ModelNotInstalled -> {
        if (o.flag("resume") != true) assistFail("failed")
        val dev = device ?: assistFail(AiAssistError.DeviceUnsupported)
        val dc = dev.capabilities(j.packageName)
        if (dc.reason == AiAssistError.ModelNotInstalled) assistFail(AiAssistError.ModelNotInstalled)
        if (dc.reason == AiAssistError.DeviceUnsupported) assistFail(AiAssistError.DeviceUnsupported)
        if (!dc.ready && !dc.installed) assistFail(dc.reason ?: AiAssistError.NotReady)
        if (!dev.startForeground(j.packageName, j.jobId)) assistFail(AiAssistError.ForegroundNotAllowed)
        wake(j)
      }
      "words_quota" -> when (o.string("words")) {
        "wait" -> {
          val route = j.control.waitRoute ?: lastModel(j)
          val limit = route?.let { deadlines(listOf(it))[it] }
          pause(j.copy(request = j.request!!.copy(timestamps = "word"),
            control = j.control.copy(waitRoute = route, fallbackRoute = null, waitTiming = "word")),
            "waiting_quota", limit?.eligibleAt ?: j.eligibleAt, checkAt = limit?.checkAt)
        }
        "continue_without_words" -> {
          val request = j.request!!.copy(timestamps = "segment")
          val services = try { options(j.packageName, request, capabilities(j.packageName)) }
            catch (_: AiAssistException) { emptyList() }
          val candidates = available(services)
          val offer = Alternatives.decode(j.control.fallbackRoute)
          val segment = segmentOption(j, candidates)
            ?: candidates.firstOrNull { it.choiceKey == offer?.word }
            ?: candidates.firstOrNull()
          // La risposta riguarda la precisione. Anche il servizio già scelto può aver perso le
          // parole. Se nel frattempo è cambiata l'alternativa, serve una decisione nuova.
          when {
            offer == null || (offer.segment ?: offer.word) != segment?.choiceKey -> offerWords(j, candidates, j.eligibleAt)
            segment != null -> wake(j.copy(request = request, preferred = segment.key,
              control = j.control.copy(waitRoute = null, fallbackRoute = segment.choiceKey,
                checkAt = null, waitTiming = "segment")))
            else -> pause(j.copy(request = request, control = j.control.copy(fallbackRoute = null,
              waitTiming = "segment")), "waiting_quota", j.eligibleAt)
          }
        }
        AiAssistTranscribe.WhereDevice -> {
          val dev = device ?: assistFail(AiAssistError.DeviceUnsupported)
          val dc = dev.capabilities(j.packageName)
          if (dc.reason == AiAssistError.ModelNotInstalled) assistFail(AiAssistError.ModelNotInstalled)
          if (!dc.installed) assistFail(dc.reason ?: AiAssistError.DeviceUnsupported)
          if (!dc.speaks(j.request!!.language)) assistFail(AiAssistError.LanguageUnsupported)
          if (!dev.startForeground(j.packageName, j.jobId)) assistFail(AiAssistError.ForegroundNotAllowed)
          wake(j.copy(
            request = j.request.copy(where = AiAssistTranscribe.WhereDevice),
            preferred = null,
            control = j.control.copy(waitRoute = null, fallbackRoute = null, checkAt = null, waitTiming = null),
          ))
        }
        "other_service" -> {
          val request = j.request!!.copy(timestamps = "word")
          val services = try { options(j.packageName, request, capabilities(j.packageName)) }
            catch (_: AiAssistException) { emptyList() }
          val candidates = available(services)
          val offer = Alternatives.decode(j.control.fallbackRoute)
          val chosen = candidates.find { it.key == j.fallback && it.choiceKey == offer?.word && it.timing == "word" }
          if (chosen == null) offerWords(j, candidates, j.eligibleAt)
          else wake(j.copy(preferred = chosen.key, request = request,
            control = j.control.copy(fallbackRoute = chosen.choiceKey, waitTiming = "word")))
        }
        else -> assistFail("failed")
      }
      "uncertain_spend" -> {
        val next = when (o.string("uncertain")) {
          "retry" -> wake(j)
          "skip" -> gap(j.copy(receipt = j.receipt.copy(skippedChunks = j.receipt.skippedChunks + 1)), "skipped")
          else -> assistFail("failed")
        }
        unblock(j.packageName)
        next
      }
      else -> assistFail("not_authorized")
    }
  }

  private fun unblock(pkg: String) {
    val live = jobs.all().filter { it.packageName == pkg && !it.finished && !revoked(it) }
    if (live.none { it.reason == "uncertain_spend" }) live.filter { it.reason == "charge_unresolved" }.forEach { wake(it) }
  }

  private fun stripped(j: AiAssistTranscribeJob) = j.withoutContent()

  private fun dropFiles(j: AiAssistTranscribeJob, ids: Set<String>? = null) {
    reservations.remove(j.key)?.close()
    registry.forgetTranscript(j.packageName, j.jobId, ids)
    runCatching { temps.delete(j, null) }
  }

  /** L'elenco sotto il monitor può confermare un rilascio già scritto. Il saldo
   * confermato non deve tornare in coda, nemmeno se get è ancora indisponibile. */
  private fun observeRemoval(row: AiAssistTranscribeJob) {
    settlements.observeRemoval(row) { ids ->
      dropFiles(row, ids)
      if (row.finished && row.attempt == null) {
        settlements.pending().filter { it.proposed == row }.forEach(settlements::confirmed)
      }
    }
  }

  private inline fun afterRemoval(j: AiAssistTranscribeJob, write: () -> AiAssistTranscribeJob): AiAssistTranscribeJob {
    // Anche i rilasci senza saldo (esplicito o con trasporto ancora in volo)
    // devono poter essere completati dall'elenco dopo una conferma persa.
    settlements.awaitRemoval(j)
    val saved = try { write() } catch (e: Exception) {
      val stored = try { jobs.get(j.packageName, j.jobId) } catch (_: Exception) { null }
      if (stored != null) observeRemoval(stored)
      throw e
    }
    observeRemoval(saved)
    return saved
  }

  private fun release(j: AiAssistTranscribeJob): AiAssistTranscribeJob =
    afterRemoval(j) { stripped(j).also { jobs.put(it) } }

  private fun finish(j: AiAssistTranscribeJob, state: String, reason: String?, settlement: String? = null): AiAssistTranscribeJob {
    val now = clock()
    val terminal = j.copy(state = state, reason = reason, attempt = null, audioReleased = true, eligibleAt = null,
      finishedAt = j.finishedAt ?: now, expiresAt = if (j.finished) j.expiresAt else now + AiAssistTranscribe.Lifetime)
    if (state == "done" || reason == "expired") {
      val done = save(terminal, settlement)
      runCatching { temps.delete(j, null) }
      return done
    }
    // Cancellazione e saldo nella stessa riga. Anche un arresto prima di dropFiles è recuperabile.
    return afterRemoval(j) { save(stripped(terminal), settlement) }
  }

  private fun cancel(j: AiAssistTranscribeJob, reason: String): AiAssistTranscribeJob {
    if (ownerId != null && j.attempt?.attemptId == ownerId) ownerWithdrawal = reason
    j.attempt?.attemptId?.let { settlements.received(it) }?.let { result ->
      result.withdraw(reason)
      applyReturn(result)
      return jobs.get(j.packageName, j.jobId) ?: throw AiAssistSettlementPending()
    }
    j.attempt?.attemptId?.let { settlements.pending(it) }?.let {
      val saved = reconcile(it, reason)
      return if (saved.released) saved else cancel(saved, reason)
    }
    if (j.state == "cancelled" && j.released) { dropFiles(j); return j }
    running[j.key]?.cancel()
    val pending = j.attempt
    if (pending != null && pending.dispatched && pending.attemptId == ownerId) {
      // La revoca chiude immediatamente l'accesso, non il conto del trasporto che sta tornando.
      // Lasciamo al proprietario il solo identificativo e i dati per il saldo. Al riavvio senza
      // risposta, il marcatore conservato prova il rischio di addebito.
      val now = clock()
      val accounting = pending.copy(part = pending.part.copy(fileKey = "", sha256 = ""),
        request = AiAssistTranscribeRequest(j.jobId, pending.request.mime))
      val closed = stripped(j).copy(state = "cancelled", reason = reason, attempt = accounting,
        audioReleased = true, eligibleAt = null, finishedAt = now, expiresAt = now + AiAssistTranscribe.Lifetime)
      return afterRemoval(j) { save(closed) }
    }
    val (row, settlement) = closeAttempt(j)
    val cancelled = finish(row, "cancelled", reason, settlement)
    if (j.reason == "uncertain_spend") unblock(j.packageName)
    return cancelled
  }

  private fun revision(pkg: String) = host.consents.transcriptionRevisionOf(pkg) ?: 0L

  private fun revoked(j: AiAssistTranscribeJob) =
    j.control.consentRevision != revision(j.packageName) || host.consentRefusal(j.packageName, need) != null

  private fun limitPartial(j: AiAssistTranscribeJob) {
    if (j.partialAt != null && j.resultId != null) registry.limitPartial(j.packageName, j.jobId, j.resultId, j.partialAt)
  }

  private fun stopIfDue(j: AiAssistTranscribeJob): Boolean {
    if (revoked(j)) {
      cancel(j, "consent_revoked")
      return true
    }
    return stopIfDue(j, clock())
  }

  // Solo confronto del termine. Tutte le letture che possono attendere precedono il campione.
  private fun stopIfDue(j: AiAssistTranscribeJob, checkedAt: Long): Boolean {
    if (checkedAt < j.expiresAt) return false
    expire(j)
    return true
  }

  private fun expire(j: AiAssistTranscribeJob) {
    running[j.key]?.cancel()
    val (closed, settlement) = closeAttempt(j)
    finish(closed, "failed", "expired", settlement)
    if (j.reason == "uncertain_spend") unblock(j.packageName)
  }

  // La mancata scrittura di una riga non interrompe le revoche successive. Una riga non
  // ripulita resta esclusa dalla lettura anche se nel frattempo è stato registrato un nuovo sì.
  private fun removeRevokedRow(j: AiAssistTranscribeJob): Boolean = try {
    cancel(j, "consent_revoked")
    true
  } catch (_: Exception) {
    reservations.remove(j.key)?.close()
    registry.forgetTranscript(j.packageName, j.jobId)
    false
  }

  internal fun removeRevoked(pkg: String): Boolean = synchronized(jobs) {
    // L'invio ammesso è noto anche se jobs.all() non riesce. La cancellazione della
    // coroutine resta fuori dai monitor dell'ospite e delle prove in memoria.
    settlements.revokedOwner(pkg)?.let { key ->
      ownerWithdrawal = "consent_revoked"
      running[key]?.cancel()
    }
    // Ritirare anche la copia in memoria se il deposito non può più leggere le righe.
    for (result in settlements.received()) {
      if (result.job.first == pkg && (result.consentRevision?.let { it != revision(pkg) } == true ||
          host.consentRefusal(pkg, need) != null)) result.withdraw("consent_revoked")
    }
    for (proof in settlements.pending()) {
      val row = proof.proposed
      if (row.packageName == pkg && !row.released && revoked(row)) {
        settlements.remember(withdrawn(proof, "consent_revoked", clock()))
      }
    }
    if (!retryAttach()) return@synchronized false
    var complete = true
    for (j in jobs.all()) {
      if (j.packageName == pkg && !j.released && revoked(j) && !removeRevokedRow(j)) complete = false
    }
    complete
  }

  override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
    if (need in setOf(feature.needs, AiAssistError.NeedsApp)) removeRevoked(packageName)
  }

  override fun inFlight(packageName: String) = synchronized(jobs) {
    if (!retryAttach()) return@synchronized 0
    jobs.all().count { it.packageName == packageName && !it.finished && !revoked(it) }
  }

  /** Senza ID l'ospite ritira solo i lavori attivi. Una proposta terminale potrebbe
   * essere già stata confermata dal deposito, anche se la risposta alla scrittura è persa. */
  private fun withdrawCopies(explicit: Pair<String, String>? = null) {
    for (result in settlements.received()) {
      if (explicit == null || explicit == result.job) {
        // Il riscontro precedente alla proposta appartiene ancora a un tentativo aperto.
        // Nessuna scrittura del saldo è stata avviata per questo ID.
        result.withdraw("by_app")
        registry.forgetTranscript(result.job.first, result.job.second)
      }
    }
    for (proof in settlements.pending()) {
      val j = proof.proposed
      if (j.released || explicit != null && explicit != j.key) continue
      settlements.retire(j, explicit != null)
      if (explicit != null || !j.finished) {
        settlements.remember(withdrawn(proof, "by_app", clock()))
        registry.forgetTranscript(j.packageName, j.jobId)
      }
    }
  }

  override fun cancelAll() = synchronized(jobs) {
    settlements.requestList()
    withdrawCopies()
    if (ownerId != null) ownerWithdrawal = "by_app"
    running.values.toList().forEach { it.cancel() }
    check(retryAttach()) // requestList resta pendente anche con il deposito in apertura
    completeRetirements()
  }

  /** Prima fissiamo il gruppo da ritirare. Ogni riga ha poi una conferma indipendente.
   * Un errore non interrompe le visite e una riapertura non riavvia le righe rimaste. */
  private fun completeRetirements() {
    // Solo l'elenco di questa visita, sotto il monitor dei lavori, prova che la
    // generazione è attiva. Un'intenzione pendente può appartenere a un vecchio ID.
    val listedActive = if (settlements.needsList()) {
      val active = mutableMapOf<Pair<String, String>, Long>()
      val terminal = settlements.pending().filter { it.proposed.finished && !it.proposed.released }
        .associateBy { it.proposed.key to it.proposed.createdAt }
      for (row in jobs.all()) {
        observeRemoval(row)
        if (row.finished || row.released) continue
        settlements.retire(row)
        val proof = terminal[row.key to row.createdAt]
        if (proof != null) {
          // L'elenco da solo non certifica un rollback. Deve confermare lo stesso tentativo
          // rimasto aperto alla rilettura puntuale dopo l'ultima scrittura.
          if (!proof.verifiedOpen(row)) continue
          settlements.remember(withdrawn(proof, "by_app", clock()))
        }
        active[row.key] = row.createdAt
      }
      settlements.listed()
      active
    } else emptyMap()
    var incomplete = false
    for ((key, createdAt) in settlements.retiring()) {
      var active = listedActive[key] == createdAt
      try {
        val row = jobs.get(key.first, key.second)
        if (row != null && row.createdAt == createdAt && !row.released) {
          active = !row.finished || settlements.explicit(key, createdAt)
          if (!active) {
            // Le conferme differite di un lavoro concluso non richiedono un secondo saldo.
            if (row.attempt == null) settlements.pending().filter {
              it.proposed.key == key && it.proposed.createdAt == createdAt
            }.forEach { confirmed(it, row) }
          } else {
            cancel(row, "by_app")
          }
        }
        settlements.retired(key, createdAt)
      } catch (_: Exception) {
        incomplete = true
        // Chiudere subito anche i riferimenti precedenti se l'elenco basta a provare
        // l'attività. Il ritiro della riga resta pendente fino alla conferma del deposito.
        if (active) {
          reservations.remove(key)?.close()
          registry.forgetTranscript(key.first, key.second)
        }
      }
    }
    if (incomplete) throw java.io.IOException("Annullamento della trascrizione incompleto")
  }

  /** Chiamare anche alla pulizia periodica di PampAI e al raggiungimento dell'ora di schermo acceso. */
  fun sweep() {
    if (retryAttach()) synchronized(jobs) { sweepJobs() }
  }

  private fun sweepJobs() {
    reconcilePending()
    // R39-AB: se un annullamento non riesce l'errore risale, e in questo giro non parte nessun invio.
    registry.transcriptionLedger.applyStops { stopped ->
      for (j in jobs.all()) if (!j.released && stopped(j.packageName, j.jobId)) cancel(j, "by_app")
    }
    val now = clock()
    registry.transcriptionLedger.transfer(emptyMap(), now)
    for (row in jobs.all()) {
      observeRemoval(row)
      val j = jobs.get(row.packageName, row.jobId) ?: continue
      if (!j.released && revoked(j)) { removeRevokedRow(j); continue }
      limitPartial(j)
      when {
        j.state == "cancelled" && j.attempt != null -> {
          if (ownerId != j.attempt.attemptId) {
            val (closed, outcome) = closeAttempt(j)
            finish(closed, "cancelled", j.reason, outcome)
          }
        }
        j.finished -> {
          when {
            j.released -> registry.forgetTranscript(j.packageName, j.jobId)
            j.state == "cancelled" || j.state == "failed" && j.reason != "expired" || now >= j.expiresAt -> release(j)
          }
          if (now - j.finishedAt!! >= AiAssistTranscribe.ReceiptLifetime) {
            // Ritirare la sorgente solo dopo il passaggio dei termini ancora validi.
            if (registry.transcriptionLedger.transfer(j.control.quotas, now)) jobs.remove(j.packageName, j.jobId)
          }
        }
        // Una lettura di stato può osservare il termine prima che il trasporto renda il saldo.
        // Il vincolo temporale blocca ogni nuova partenza. Solo il proprietario chiude questa riga.
        j.attempt != null && j.attempt.attemptId == ownerId -> Unit
        stopIfDue(j) -> Unit
        j.reason in AiAssistTranscribe.Choices && !j.read && !j.notified && j.pauseScreenMillis != null &&
          events.screenMillis() - j.pauseScreenMillis >= 3_600_000 -> {
          jobs.put(j.copy(notified = true))
          events.notifyChoice(j.packageName, j.jobId)
        }
      }
    }
  }

  /** Un giro di WorkManager, al massimo otto minuti. true se restano lavori per un altro giro. */
  suspend fun runWorker(): Boolean {
    if (!retryAttach()) return true // il deposito non ha ancora confermato che la coda sia vuota
    val start = System.nanoTime()
    // Lascia fino a cinque minuti all'ultimo invio. Non ciclare su un errore prima della rete.
    while ((System.nanoTime() - start) / 1_000_000 < 180_000 && step()) {
      currentCoroutineContext().ensureActive()
      if (synchronized(jobs) { jobs.all().any { it.reason in setOf("waiting_network", "not_ready") } }) break
    }
    return synchronized(jobs) { jobs.all().any { !it.finished && !revoked(it) } }
  }

  /** Al massimo un checkpoint di preparazione o una richiesta. Le due corsie hanno ciascuna un posto. */
  suspend fun step(): Boolean = supervisorScope {
    if (!retryAttach()) return@supervisorScope false
    sweep()
    val child = async {
      if (preparing.tryLock()) {
        try {
          val job = synchronized(jobs) {
            jobs.all().firstOrNull {
              !it.audioReleased && !it.finished && !revoked(it) && (it.reason in setOf(null, "price_confirm", "key_billing") ||
                it.reason == "no_space" && temps.availableBytes() >= spaceFor(it.durationMillis))
            }
              ?.also { running[it.key] = coroutineContext.job }
          }
          if (job != null) {
            try { return@async prepare(job) } finally { synchronized(jobs) { running.remove(job.key) } }
          }
        } finally { preparing.unlock() }
      }
      if (!sending.tryLock()) return@async false
      try {
        val next = synchronized(jobs) {
          nextAttempt()?.also {
            running[it.packageName to it.jobId] = coroutineContext.job
            ownerId = it.attemptId
          }
        } ?: return@async false
        try {
          sendPiece(next)
        } finally {
          synchronized(jobs) {
            check(ownerId == next.attemptId)
            settlements.unbind(next.attemptId)
            ownerId = null
            ownerWithdrawal = null
            running.remove(next.packageName to next.jobId)
          }
        }
        true
      } finally { sending.unlock() }
    }
    try { child.await() } catch (e: CancellationException) {
      currentCoroutineContext().ensureActive()
      false
    }
  }

  private suspend fun prepare(job: AiAssistTranscribeJob): Boolean {
    try {
      val audio = withTimeout(120_000L) { temps.prepare(job) }
      return synchronized(jobs) {
        val j = jobs.get(job.packageName, job.jobId)?.takeIf { !it.finished } ?: run {
          temps.delete(job, null)
          return@synchronized false
        }
        if (stopIfDue(j)) return@synchronized false
        val a = j.audio!!
        val parts = audio.parts.toList()
        val error = when {
          a.bytes != audio.bytes || a.fingerprint != null && a.fingerprint != audio.fingerprint -> "audio_changed"
          audio.mime != j.request!!.mime || !audio.fingerprint.matches(Regex("[0-9a-f]{64}")) -> "audio_unreadable"
          audio.durationMillis > AiAssistTranscribe.MaxDurationMillis -> "audio_too_long"
          parts.isEmpty() || parts.first().startMillis != 0L || parts.last().endMillis > audio.durationMillis ||
            audio.complete && parts.last().endMillis != audio.durationMillis ||
            parts.zipWithNext().any { (x,y) -> x.endMillis != y.startMillis } ||
            parts.take(j.parts.size) != j.parts || parts.size <= j.parts.size -> "audio_unreadable"
          else -> null
        }
        if (error != null) finish(j, "failed", error)
        else {
          val pending = j.reason in setOf("price_confirm", "key_billing")
          val state = if (pending) "paused" else if (audio.complete) "queued" else "preparing"
          save(j.copy(audio = a.copy(fingerprint = audio.fingerprint), audioReleased = audio.complete,
            state = state, reason = j.reason.takeIf { pending }, durationMillis = audio.durationMillis,
            parts = parts, receipt = j.receipt.copy(chunks = parts.size)), progress = true)
        }
        true
      }
    } catch (e: Exception) {
      if (e is CancellationException && e !is TimeoutCancellationException) throw e
      val reason = when (e) {
        is AiAssistException -> e.error.code
        is SecurityException, is java.io.FileNotFoundException, is TimeoutCancellationException -> "uri_lost"
        else -> "audio_unreadable"
      }
      synchronized(jobs) {
        jobs.get(job.packageName, job.jobId)?.takeUnless { it.finished }?.let {
          if (reason in setOf("uri_lost", "no_space")) pause(it, reason) else finish(it, "failed", reason)
        }
      }
      return false
    }
  }

  private fun nextAttempt(): AiAssistTranscribeAttempt? {
    // Un passo concorrente può aver lasciato un saldo fra sweep e l'acquisizione di sending.
    reconcilePending()
    val rows = jobs.all().filter { !it.finished && it.audioReleased && !revoked(it) }
      .sortedWith(compareByDescending<AiAssistTranscribeJob> { it.resumed }.thenByDescending { it.state == "transcribing" }.thenBy { it.createdAt })
    for (storedRow in rows) {
      // Recupero di una vecchia attesa nata dalla precisione senza waitRoute.
      val j = if (storedRow.control.waitRoute == null && storedRow.control.checkAt != null) {
        storedRow.copy(control = storedRow.control.copy(waitRoute = lastModel(storedRow)))
      } else storedRow
      if (j.reason in AiAssistTranscribe.Choices || j.reason == "uri_lost" || j.reason == AiAssistError.ModelNotInstalled) continue
      if (stopIfDue(j)) continue
      if (j.attempt != null) {
        // Il mutex degli invii è nostro. Una prenotazione rimasta dopo un commit dall'esito
        // ignoto si recupera anche senza dover riavviare il processo.
        if (j.key !in running) interrupted(j)
        continue
      }
      val r = j.request!!
      if (r.where == AiAssistTranscribe.WhereDevice) {
        nextDeviceAttempt(j)?.let { return it }
        continue
      }
      val caps = capabilities(j.packageName)
      if (caps.currency != j.receipt.currency) { pause(j, "budget"); continue }
      val services = try { options(j.packageName, r, caps) } catch (_: AiAssistException) {
        pause(j, "not_ready", checkAt = nextCheck(j))
        continue
      }
      val service = selectAvailable(j, services) ?: continue
      if (service.effectiveCost != "free" && jobs.all().any { it.packageName == j.packageName && it.reason == "uncertain_spend" && !revoked(it) }) {
        pause(j, "charge_unresolved")
        continue
      }
      val blocked = cloud.blockedBy(j)
      if (blocked != null) {
        pause(j, blocked.takeIf { it in setOf("waiting_network", "not_ready", "busy", "budget") } ?: "not_ready")
        continue
      }
      val index = j.chunks.size
      val part = j.parts[index]
      if (part.bytes > service.maxBytes / 10 * 9) { split(j, part); continue }
      val price = service.price(part.endMillis - part.startMillis)
      val remaining = service.remaining(j)
      if (price != null && remaining == null) { pause(j, "budget"); continue }
      val budget = r.budget.maxMicros
      if (service.effectiveCost != "free" && remaining != null && (budget != null && budget - j.receipt.spentMicros < remaining ||
        budgets(j.packageName, r).any { it.capMicros != null && it.capMicros - it.spentMicros < remaining })) {
        pause(j, "budget")
        continue
      }
      if (approval(j, listOf(service)) != null) continue
      try { reserve(j) } catch (_: AiAssistException) { pause(j, "no_space"); continue }
      // Il riesame vincola la rotta di origine anche durante il tentativo eccezionale
      // di una revisione diversa. Solo la fine del pezzo o una nuova scelta lo consumano.
      val boundUntil = j.control.checkAt?.takeIf { j.control.waitRoute != null && it > clock() }
      if (stopIfDue(j)) continue
      val a = AiAssistTranscribeAttempt(AiAssistDictation.newOpId(), j.packageName, j.jobId, index, part,
        service, price ?: 0L, r.copy(vocabulary = if (service.vocabulary) r.vocabulary else emptyList()))
      // Il passaggio a sending e la prenotazione sono una sola transazione del registro.
      val proposed = j.copy(attempt = a, state = "transcribing", reason = null, eligibleAt = null, preferred = service.key,
        // La prenotazione non autorizza un altro modello. Anche un veto dopo il marcatore
        // o un 413 lasciano intatte la scelta e la precisione prima della nuova selezione.
        control = j.control.copy(checkAt = boundUntil,
          waitTiming = if (r.timestamps == "word" && service.timing == "word")
          "word" else j.control.waitTiming),
        receipt = j.receipt.copy(reservedMicros = a.reservedMicros), resumed = false)
      val outcome = if (jobs is AiAssistAtomicTranscribeJobs) jobs.reserve(proposed) else try {
        save(proposed)
        AiAssistAdmission.Committed
      } catch (e: AiAssistException) {
        // Adattatori precedenti: solo un diniego esplicito senza scrittura è un rifiuto.
        if (e.error.code !in setOf("budget", "busy") || jobs.get(j.packageName, j.jobId) != j) throw e
        AiAssistAdmission.Refused(e.error.code)
      }
      if (outcome is AiAssistAdmission.Refused) {
        check(jobs.get(j.packageName, j.jobId)?.attempt == null)
        pause(j, outcome.reason)
        continue
      }
      val stored = current(a)
      check(stored != null && stored.attempt?.dispatched == false) { "Prenotazione non confermata" }
      if (stopIfDue(stored)) continue
      settlements.bind(a, stored.control.consentRevision)
      return a
    }
    return null
  }

  private fun split(j: AiAssistTranscribeJob, p: AiAssistTranscribePart, settlement: String? = null) {
    val halves = if (p.split) emptyList() else temps.split(j, p)
    if (halves.size != 2 || halves.first().startMillis != p.startMillis || halves.last().endMillis != p.endMillis ||
      halves.first().endMillis != halves.last().startMillis) {
      finish(j, "failed", "audio_too_large", settlement)
      return
    }
    val parts = j.parts.toMutableList()
    parts.removeAt(j.chunks.size)
    parts.addAll(j.chunks.size, halves.map { it.copy(split = true) })
    save(j.copy(parts = parts, receipt = j.receipt.copy(chunks = parts.size)), settlement)
    temps.delete(j, p)
  }

  private fun current(a: AiAssistTranscribeAttempt) =
    jobs.get(a.packageName, a.jobId)?.takeIf { it.attempt?.attemptId == a.attemptId }

  private fun nextDeviceAttempt(j: AiAssistTranscribeJob): AiAssistTranscribeAttempt? {
    val r = j.request!!
    val dev = device ?: run { pause(j, AiAssistError.DeviceUnsupported); return null }
    if (dictationActive) { pause(j, AiAssistError.DeviceBusy); return null }
    val dc = dev.capabilities(j.packageName)
    if (dc.reason == AiAssistError.ModelNotInstalled) { pause(j, AiAssistError.ModelNotInstalled); return null }
    if (dc.reason == AiAssistError.DeviceUnsupported) { pause(j, AiAssistError.DeviceUnsupported); return null }
    if (!dc.ready) {
      pause(j, dc.reason?.takeIf { it in DevicePauseReasons } ?: AiAssistError.NotReady)
      return null
    }
    if (!dc.speaks(r.language)) { finish(j, "failed", AiAssistError.LanguageUnsupported); return null }
    val blocked = dev.blockedBy(j)
    if (blocked != null) {
      pause(j, blocked.takeIf { it in DevicePauseReasons } ?: AiAssistError.NotReady)
      return null
    }
    try { reserve(j) } catch (_: AiAssistException) { pause(j, "no_space"); return null }
    if (stopIfDue(j)) return null
    val index = j.chunks.size
    val part = j.parts[index]
    val deviceService = AiAssistTranscribeService(
      service = AiAssistTranscribe.WhereDevice, model = dc.model, timing = dc.timing, cost = "free",
      vocabulary = false, auto = dc.auto, maxBytes = AiAssistTranscribe.MaxBytes,
    )
    // Il nano non accetta vocabolario (P-36 § 2): lo si passa vuoto e la correzione passa da P-40.
    val a = AiAssistTranscribeAttempt(
      AiAssistDictation.newOpId(), j.packageName, j.jobId, index, part, deviceService, 0L,
      r.copy(vocabulary = emptyList()),
    )
    val proposed = j.copy(
      attempt = a, state = "transcribing", reason = null, eligibleAt = null,
      preferred = deviceService.key, receipt = j.receipt.copy(reservedMicros = 0L), resumed = false,
    )
    val outcome = if (jobs is AiAssistAtomicTranscribeJobs) jobs.reserve(proposed) else try {
      save(proposed)
      AiAssistAdmission.Committed
    } catch (e: AiAssistException) {
      if (e.error.code !in setOf("budget", "busy") || jobs.get(j.packageName, j.jobId) != j) throw e
      AiAssistAdmission.Refused(e.error.code)
    }
    if (outcome is AiAssistAdmission.Refused) {
      check(jobs.get(j.packageName, j.jobId)?.attempt == null)
      pause(j, outcome.reason)
      return null
    }
    val stored = current(a)
    check(stored != null && stored.attempt?.dispatched == false) { "Prenotazione locale non confermata" }
    if (stopIfDue(stored)) return null
    settlements.bind(a, stored.control.consentRevision)
    return a
  }

  private suspend fun sendPiece(a: AiAssistTranscribeAttempt) {
    if (a.request.where == AiAssistTranscribe.WhereDevice) {
      sendDevicePiece(a)
      return
    }
    var returned = false
    try {
      withTimeout(300_000L) {
        val piece = cloud.transcribe(a) {
          synchronized(jobs) {
            val stamp = host.admissionStamp(a.packageName, feature.needs)
            val j = current(a) ?: throw CancellationException()
            check(!j.attempt!!.dispatched)
            // Il ritiro in memoria resta vincolante anche se la scrittura è stata respinta.
            ownerWithdrawal?.let { reason ->
              cancel(j, reason)
              throw CancellationException()
            }
            if (stopIfDue(j)) throw CancellationException()
            // La chiave, il servizio o il prezzo possono essere cambiati durante la prenotazione.
            val caps = capabilities(a.packageName)
            val same = caps.services.any { it == a.service }
            if (!caps.cloudReady || !same || caps.currency != j.receipt.currency || caps.freeOnly && a.service.effectiveCost != "free") {
              pause(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), "not_ready", settlement = "NOT_DISPATCHED")
              throw CancellationException()
            }
            if (stopIfDue(j)) throw CancellationException()
            // Il fornitore può inviare solo dopo la scrittura durevole. Un arresto da qui in poi è incerto.
            jobs.put(j.copy(attempt = a.copy(dispatched = true)))
            // La scrittura può aver atteso Room. Finché il callback non torna, sappiamo che non è
            // uscito un byte. In caso di revoca o scadenza chiudiamo la prenotazione senza addebito.
            if (current(a) == null || ownerId != a.attemptId) throw CancellationException()
            val refused = host.consentRefusal(a.packageName, need) != null ||
              revision(a.packageName) != j.control.consentRevision
            // Le letture possono aver campionato il vecchio sì anche dopo il marcatore.
            // La revoca e l'ultimo campione di T sono ordinati dallo stesso lock dell'ospite.
            val checkedAt = if (refused) null else host.dispatchTime(a.packageName, feature.needs, stamp, clock)
            if (checkedAt == null) {
              cancel(j, "consent_revoked")
              throw CancellationException()
            }
            if (stopIfDue(j, checkedAt)) throw CancellationException()
          }
        }
        returned = true
        // Prima di uscire dal timeout, anche se la coroutine è stata annullata nel frattempo.
        val result = AiAssistTransportResult(a, clock(), piece, null)
        synchronized(jobs) { capture(result) }
      }
    } catch (e: Exception) {
      if (returned || e is AiAssistSettlementPending) throw e
      val result = AiAssistTransportResult(a, clock(), null, e)
      synchronized(jobs) { capture(result) }
      if (e is CancellationException && e !is TimeoutCancellationException) throw e
    }
  }

  private suspend fun sendDevicePiece(a: AiAssistTranscribeAttempt) {
    val dev = device ?: return
    val ok = synchronized(jobs) {
      val j = current(a) ?: return@synchronized false
      ownerWithdrawal?.let { reason ->
        cancel(j, reason)
        return@synchronized false
      }
      if (stopIfDue(j)) return@synchronized false
      if (dictationActive) {
        pause(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), AiAssistError.DeviceBusy, settlement = "NOT_DISPATCHED")
        return@synchronized false
      }
      val dc = dev.capabilities(a.packageName)
      if (!dc.ready) {
        val reason = dc.reason?.takeIf { it in DevicePauseReasons } ?: AiAssistError.NotReady
        pause(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), reason, settlement = "NOT_DISPATCHED")
        return@synchronized false
      }
      true
    }
    if (!ok) return
    try {
      val rawPiece = withTimeout(600_000L) { dev.transcribe(a) }
      val detected = if (rawPiece.language == null && a.request.language == "auto" && rawPiece.text.isNotBlank()) {
        runCatching { dev.detectLanguage(rawPiece.text) }.getOrNull()?.takeIf { AiAssistWriting.validLanguage(it) }
      } else null
      val piece = if (detected != null) {
        AiAssistPiece(rawPiece.text, rawPiece.segments, detected, chargedMicros = 0L, languageSource = "detected_text", timing = rawPiece.timing)
      } else rawPiece
      synchronized(jobs) {
        val j = current(a) ?: return@synchronized
        val withdrawal = ownerWithdrawal
        if (withdrawal != null || j.state == "cancelled" || revoked(j)) {
          val reason = withdrawal ?: if (j.state == "cancelled") j.reason else "consent_revoked"
          finish(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), "cancelled", reason, "NOT_DISPATCHED")
          return@synchronized
        }
        receivedDevice(j, a, piece)
      }
    } catch (e: AiAssistDevicePause) {
      synchronized(jobs) {
        val j = current(a) ?: return@synchronized
        if (j.state == "cancelled" || revoked(j)) {
          finish(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), "cancelled", j.reason ?: "consent_revoked", "NOT_DISPATCHED")
        } else {
          pause(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), e.reason, settlement = "NOT_DISPATCHED")
        }
      }
    } catch (e: CancellationException) {
      synchronized(jobs) {
        val j = current(a) ?: return@synchronized
        if (ownerWithdrawal != null) {
          cancel(j, ownerWithdrawal!!)
        } else if (j.state == "cancelled") {
          finish(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), "cancelled", j.reason, "NOT_DISPATCHED")
        } else if (revoked(j)) {
          finish(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), "cancelled", "consent_revoked", "NOT_DISPATCHED")
        } else if (dictationActive) {
          pause(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), AiAssistError.DeviceBusy, settlement = "NOT_DISPATCHED")
        } else if (!j.finished) {
          wake(j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0)), settlement = "NOT_DISPATCHED")
        }
      }
      if (e !is TimeoutCancellationException) throw e
    } catch (e: Exception) {
      val code = (e as? AiAssistException)?.error?.code
      synchronized(jobs) {
        val j = current(a) ?: return@synchronized
        val closed = j.copy(attempt = null, receipt = j.receipt.copy(reservedMicros = 0))
        when {
          j.state == "cancelled" -> finish(closed, "cancelled", j.reason, "NOT_DISPATCHED")
          revoked(j) -> finish(closed, "cancelled", "consent_revoked", "NOT_DISPATCHED")
          code != null && code in DevicePauseReasons -> pause(closed, code, settlement = "NOT_DISPATCHED")
          code != null -> finish(closed, "failed", code, "NOT_DISPATCHED")
          else -> finish(closed, "failed", "failed", "NOT_DISPATCHED")
        }
      }
    }
  }

  private fun receivedDevice(j: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, piece: AiAssistPiece) {
    // Su dispositivo nessuna spesa ne' rete: conserviamo spent/cost di eventuali pezzi cloud precedenti.
    val receipt = j.receipt.copy(reservedMicros = 0)
    val from = a.part.startMillis
    val segments = piece.segments.map { s ->
      s.copy(startMillis = from + s.startMillis, endMillis = from + s.endMillis, chunk = a.index,
        words = s.words.map { it.copy(startMillis = from + it.startMillis, endMillis = from + it.endMillis) })
    }
    fun normalized(text: String) = text.filter { it.isLetterOrDigit() }.lowercase()
    val coverage = when {
      segments.isEmpty() -> "none"
      segments.any { it.words.isNotEmpty() } && segments.all { it.text.isBlank() || it.words.isNotEmpty() } &&
        normalized(piece.text) == normalized(segments.flatMap { it.words }.joinToString("") { it.text }) -> "word"
      else -> "segment"
    }
    val timing = listOfNotNull(coverage, piece.timing).minBy { AiAssistTranscribe.Timings.indexOf(it) }
    val chunk = AiAssistTranscriptionChunk(a.index, from, a.part.endMillis, "done", a.service.service, a.service.model, timing, piece.text)
    val language = piece.language?.let { tag ->
      tag.takeIf { AiAssistWriting.validLanguage(it) } ?: java.util.Locale.getISOLanguages().firstOrNull {
        java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH).equals(tag, ignoreCase = true)
      }
    }
    val requested = j.request!!.language.takeUnless { it == "auto" }
    val origins = listOf("unknown", "requested", "detected_text", "service")
    val takeNew = language != null && origins.indexOf(piece.languageSource) >= origins.indexOf(j.languageSource)
    val next = j.copy(
      receipt = receipt,
      attempt = null, chunks = j.chunks + chunk, segments = j.segments + segments,
      language = if (takeNew) language else j.language ?: requested,
      languageSource = when {
        takeNew -> piece.languageSource
        j.language != null -> j.languageSource
        requested != null -> "requested"
        else -> "unknown"
      },
    )
    advance(next, "RESPONSE_RECEIVED")
  }

  private fun capture(result: AiAssistTransportResult) {
    ownerWithdrawal?.let { result.withdraw(it) }
    settlements.capture(result)
    applyReturn(result)
  }

  /** Ripetibile finché save non ha promosso il riscontro a proposta di liquidazione.
   * Anche se il primo get o quello di save falliscono, la prova rimane nel grafo. */
  private fun applyReturn(result: AiAssistTransportResult) {
    val (pkg, id) = result.job
    val current = jobs.get(pkg, id) ?: throw AiAssistSettlementPending()
    val a = current.attempt
    if (a == null || a.attemptId != result.attemptId) {
      settlements.forget(result)
      return
    }
    if (current.released || current.state == "cancelled") result.withdraw(current.reason ?: "by_app")
    else if (result.consentRevision?.let { it != current.control.consentRevision } == true || revoked(current)) {
      result.withdraw("consent_revoked")
    }
    val row = result.withdrawal?.let { current.copy(state = "cancelled", reason = it) } ?: current
    result.deliver(row, a, ::received, ::settleFailure)
  }

  /** La certezza di invio, il costo e la quota si determinano prima del termine del lavoro.
   * Una sola scrittura chiude la prenotazione e conserva il vincolo anche per i lavori successivi. */
  private fun settleFailure(original: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, result: AiAssistTransportResult) {
    val row = if (result.quota) recordQuota(original, a, result.eligibleAt, result.observedAt) else original
    val stopped = result.stopped
    val unsupported = result.unsupported
    val charge = result.charged
    val (closed, outcome) = when {
      stopped -> row.copy(attempt = null, receipt = row.receipt.copy(reservedMicros = 0)) to "NOT_DISPATCHED"
      charge != null -> {
        val receipt = row.receipt
        val paid = receipt.copy(reservedMicros = 0, spent = receipt.spent || charge > 0,
          spentMicros = Math.addExact(receipt.spentMicros, charge),
          cost = if (charge > 0 && receipt.cost != "unknown") "paid" else receipt.cost)
        row.copy(attempt = null, receipt = paid) to "RESPONSE_RECEIVED"
      }
      else -> closeAttempt(if (result.status == null) row else row.copy(attempt = a.copy(dispatched = true)))
    }
    when {
      row.state == "cancelled" -> finish(closed, "cancelled", row.reason, outcome)
      revoked(row) -> finish(closed, "cancelled", "consent_revoked", outcome)
      clock() >= row.expiresAt -> finish(closed, "failed", "expired", outcome)
      stopped -> pause(closed, "not_ready", settlement = outcome)
      outcome == "NOT_DISPATCHED" -> pause(closed, "waiting_network", settlement = outcome)
      charge == null -> uncertain(closed, outcome)
      charge > 0L -> finish(closed, "failed", "failed", outcome)
      unsupported -> finish(closed, "failed", "language_unsupported", outcome)
      result.quota -> quota(closed, a)
      result.status == 401 -> pause(closed, "not_ready", settlement = outcome)
      result.status == 413 -> split(closed, a.part, outcome)
      else -> finish(closed, "failed", "failed", outcome)
    }
  }

  // La quota riguarda il servizio e la revisione della chiave, non il lavoro che ha ricevuto il 429.
  // Vale anche se il primo lavoro è finito nel frattempo. Il registro di PampAI resta autoritativo.
  private fun deadlines(routes: List<String>): Map<String, AiAssistServiceQuota> {
    val now = clock()
    val result = mutableMapOf<String, AiAssistServiceQuota>()
    for (route in routes) registry.transcriptionLedger.carried(route, now)?.let { result[route] = it }
    for (job in jobs.all()) for ((route, q) in job.control.quotas) {
      if (q.checkAt > now && q.checkAt > (result[route]?.checkAt ?: 0L)) result[route] = q
    }
    return result
  }

  private fun available(services: List<AiAssistTranscribeService>): List<AiAssistTranscribeService> {
    val blocked = deadlines(services.map { it.route })
    return services.filter { it.route !in blocked }
  }

  /** Prima la scelta con le sue condizioni, poi l'ordine dei modelli disponibili.
   * In particolare, togliere il solo servizio con parole perché in quota non vale come un sì
   * a perdere le parole. Un veto prima del corpo lascia il ripiego vincolato alla stessa tariffa.
   */
  private fun selectAvailable(
    j: AiAssistTranscribeJob, services: List<AiAssistTranscribeService>,
  ): AiAssistTranscribeService? {
    val r = j.request!!
    val c = j.control
    val selected = c.fallbackRoute
    val waiting = j.reason == "waiting_quota" || c.checkAt != null
    val waited = c.waitRoute
    val limits = deadlines(services.map { it.route } + listOfNotNull(waited))
    val now = clock()
    val allowed = services.filter { it.route !in limits }
    if ((waited != null || waiting) && selected == null) {
      // La preferenza corrente può ancora indicare il ripiego B dopo un veto o un 413.
      // Un'altra chiave riapre solo il modello atteso, mai l'intero elenco dei servizi.
      val compatible = allowed.filter {
        val same = if (waited == null) it.key == j.preferred
          else it.route.substringBeforeLast('@') == waited.substringBeforeLast('@')
        same && (c.waitTiming != "word" || it.timing == "word")
      }
      val due = maxOf(nextCheck(j) ?: 0L, limits[waited]?.checkAt ?: 0L)
      if (due <= now) {
        (compatible.firstOrNull { it.route == waited } ?: compatible.firstOrNull())?.let { return it }
      } else {
        // Un secondo «aspetta» vale anche dopo la scadenza del 429. Solo una diversa revisione
        // numerica dello stesso modello, con la stessa precisione, può anticipare il riesame.
        val revision = waited?.substringAfterLast('@')?.toLongOrNull()
        if (revision != null) {
          compatible.firstOrNull { it.keyRevision != revision && it.timing == c.waitTiming }?.let { return it }
        }
      }
      if (due > now) {
        if (j.reason != "waiting_quota" || due != c.checkAt) {
          pause(j, "waiting_quota", limits[waited]?.eligibleAt, checkAt = due)
        } else events.enqueue(j.packageName, j.jobId, due)
      } else if (allowed.isNotEmpty() || c.waitTiming == "word" && r.timestamps == "word") {
        offerWords(j, allowed, null)
      } else {
        pause(j, "waiting_quota")
      }
      return null
    }
    if (selected != null) {
      val chosen = allowed.firstOrNull {
        it.choiceKey == selected && (c.waitTiming == "segment" || it.timing == "word")
      }
      if (chosen != null) return chosen
      if (allowed.isNotEmpty()) offerWords(j, allowed, limits[waited]?.eligibleAt)
      else waitForQuota(j, services)
      return null
    }

    val withWords = services.filter { it.timing == "word" }
    val preserve = r.timestamps == "word" && r.onWordsQuota != "continue_without_words" &&
      (withWords.isNotEmpty() || c.waitTiming == "word" || j.chunks.any { it.timing == "word" })
    if (preserve) {
      val words = allowed.filter { it.timing == "word" }
      if (words.isNotEmpty()) return words.find { it.key == j.preferred } ?: words.first()
      val route = withWords.minByOrNull { limits.getValue(it.route).checkAt }?.route
      val limit = limits[route]
      val row = j.copy(control = c.copy(waitTiming = "word", waitRoute = route ?: waited))
      // Se nessuna alternativa è utilizzabile l'attesa ereditata ha già un termine.
      // Chiedere prima di perdere precisione, oppure al termine se manca ancora il modello.
      if (limit == null || (!waiting && r.onWordsQuota == "ask" && allowed.isNotEmpty())) {
        offerWords(row, allowed, limit?.eligibleAt)
      } else {
        waitForQuota(row, withWords)
      }
      return null
    }
    if (allowed.isEmpty()) {
      waitForQuota(j, services)
      return null
    }
    return allowed.find { it.key == j.preferred } ?: allowed.first()
  }

  private fun waitForQuota(
    j: AiAssistTranscribeJob, services: List<AiAssistTranscribeService>, settlement: String? = null,
  ) {
    val bound = j.control.waitRoute
    if (bound != null) {
      val q = deadlines(listOf(bound))[bound] ?: j.control.quotas[bound]
      pause(j, "waiting_quota", q?.eligibleAt, settlement = settlement, checkAt = q?.checkAt)
      return
    }
    val active = deadlines(services.map { it.route })
    val now = clock()
    val first = services.mapNotNull { service ->
      val q = listOfNotNull(active[service.route], j.control.quotas[service.route]?.takeIf { it.checkAt > now })
        .maxByOrNull { it.checkAt }
      q?.let { service to it }
    }.minByOrNull { it.second.checkAt }
    val service = first?.first
    val q = first?.second
    val control = j.control.copy(waitRoute = service?.route ?: j.control.waitRoute,
      waitTiming = j.control.waitTiming ?: service?.timing)
    pause(j.copy(control = control), "waiting_quota", q?.eligibleAt, settlement = settlement, checkAt = q?.checkAt)
  }

  private fun recordQuota(j: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, at: Long?, now: Long): AiAssistTranscribeJob {
    val r = a.request
    val real = at?.takeIf { it > now }
    val route = a.service.route
    val failures = minOf(7, (j.control.quotas[route]?.failures ?: 0) + 1)
    // Senza una data vera, controllo differito da un minuto a un'ora. Mai una data finta sul filo.
    val check = real ?: (now + minOf(3_600_000L, 60_000L shl (failures - 1)))
    val limits = j.control.quotas.filterValues { it.checkAt > now } + (route to AiAssistServiceQuota(real, check, failures))
    // Un'altra revisione può ricevere la propria quota durante il riesame anticipato.
    // Si aggiunge il suo limite senza trasferirle la scelta di attesa già in corso.
    if (j.control.waitRoute != null && j.control.waitRoute != route && (j.control.checkAt ?: 0L) > now) {
      return j.copy(control = j.control.copy(quotas = limits))
    }
    val waitFor = if (r.onWordsQuota in setOf("ask", "wait")) route else null
    // Un altro 429 non annulla la rinuncia ai tempi delle parole già accettata.
    val timing = if (r.timestamps == "segment" && j.control.waitTiming == "segment") "segment" else a.service.timing
    return j.copy(control = j.control.copy(quotas = limits, waitRoute = waitFor,
      waitTiming = timing, fallbackRoute = null))
  }

  // Il pezzo già consegnato conserva servizio e modello, senza la revisione della chiave.
  // Il suffisso non numerico distingue questa identità da una quota di una chiave specifica.
  private fun lastModel(j: AiAssistTranscribeJob): String? {
    val part = j.chunks.lastOrNull { it.status == "done" } ?: return null
    val service = part.service ?: return null
    val model = part.model ?: return null
    return "${service.length}:$service$model@*"
  }

  // La verifica della destinazione comprende anche capacità e limiti. L'autorizzazione
  // economica usa separatamente consentKey e il tetto residuo.
  private val AiAssistTranscribeService.choiceKey: String
    get() {
      val fields = "$consentKey:$timing:$vocabulary:$auto:$maxBytes:$minimumBillableMillis"
      val digest = java.security.MessageDigest.getInstance("SHA-256").digest(fields.toByteArray())
      return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

  /** Durante la domanda persistono entrambe le alternative, incluse le assenze. Dopo il sì
   * resta soltanto l'impronta scelta. Una vecchia offerta incompleta va formulata di nuovo. */
  private class Alternatives(val word: String?, val segment: String?) {
    fun encode() = "v2|${word.orEmpty()}|${segment.orEmpty()}"

    companion object {
      fun decode(value: String?): Alternatives? {
        val fields = value?.split('|') ?: return null
        if (fields.size != 3 || fields.first() != "v2") return null
        return Alternatives(fields[1].ifEmpty { null }, fields[2].ifEmpty { null })
      }
    }
  }

  private fun segmentOption(j: AiAssistTranscribeJob, choices: List<AiAssistTranscribeService>) =
    choices.firstOrNull { it.key == j.preferred && it.timing != "word" }
      ?: choices.firstOrNull { it.timing != "word" }

  private fun offerWords(
    j: AiAssistTranscribeJob, choices: List<AiAssistTranscribeService>, at: Long?, settlement: String? = null,
  ): AiAssistTranscribeJob {
    val fallback = choices.firstOrNull { it.timing == "word" }
    val offered = Alternatives(fallback?.choiceKey, segmentOption(j, choices)?.choiceKey)
    val row = j.copy(control = j.control.copy(waitRoute = j.control.waitRoute ?: lastModel(j),
      fallbackRoute = offered.encode(), waitTiming = "word"))
    return pause(row, "words_quota", at, fallback?.key, settlement)
  }

  private fun quota(row: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt) {
    val r = row.request!!
    val route = a.service.route
    val bound = row.control.waitRoute
    val due = row.control.checkAt
    if (bound != null && bound != route && due != null) {
      if (due > clock()) {
        pause(row, "waiting_quota", row.control.quotas[bound]?.eligibleAt,
          settlement = "RESPONSE_RECEIVED", checkAt = due)
      } else wake(row, "RESPONSE_RECEIVED")
      return
    }
    val real = row.control.quotas.getValue(route).eligibleAt
    val candidates = try {
      options(row.packageName, r, capabilities(row.packageName))
    } catch (_: AiAssistException) { emptyList() }
    val others = available(candidates).filter { it.route != route }
    if (r.timestamps == "word" && a.service.timing == "word" && r.onWordsQuota == "ask") {
      offerWords(row, others.sortedByDescending { it.model == "cohere/transcribe-2" }, real, "RESPONSE_RECEIVED")
    } else if (r.onWordsQuota == "continue_without_words" && others.isNotEmpty()) {
      val next = segmentOption(row, others) ?: others.first()
      wake(row.copy(request = r.copy(timestamps = "segment"), preferred = next.key,
        control = row.control.copy(waitTiming = "segment", waitRoute = null, checkAt = null,
          fallbackRoute = next.choiceKey)), "RESPONSE_RECEIVED")
    } else waitForQuota(row, if (others.isEmpty()) candidates.ifEmpty { listOf(a.service) } else listOf(a.service), "RESPONSE_RECEIVED")
  }

  private fun received(original: AiAssistTranscribeJob, a: AiAssistTranscribeAttempt, piece: AiAssistPiece) {
    val j = if (a.dispatched) original else original.copy(attempt = a.copy(dispatched = true)).also { jobs.put(it) }
    val charged = piece.chargedMicros ?: a.reservedMicros
    val cost = when {
      j.receipt.cost == "unknown" || piece.chargedMicros == null && a.service.price(1) == null -> "unknown"
      j.receipt.cost == "paid" || a.service.effectiveCost != "free" || charged > 0 -> "paid"
      else -> "free"
    }
    val receipt = j.receipt.copy(spent = true, spentMicros = Math.addExact(j.receipt.spentMicros, charged),
      reservedMicros = 0, cost = cost)
    if (j.state == "cancelled" || revoked(j)) {
      val reason = if (j.state == "cancelled") j.reason else "consent_revoked"
      finish(j.copy(receipt = receipt), "cancelled", reason, "RESPONSE_RECEIVED")
      return
    }
    val from = a.part.startMillis
    val withoutWords = a.request.timestamps == "segment" && j.control.waitTiming == "segment"
    val segments = piece.segments.map { s ->
      s.copy(startMillis = from + s.startMillis, endMillis = from + s.endMillis, chunk = a.index,
        words = if (withoutWords) emptyList() else s.words.map {
          it.copy(startMillis = from + it.startMillis, endMillis = from + it.endMillis)
        })
    }
    // Come Transcript.timing in P-37. Le parole parziali restano consultabili, senza
    // dichiarare una precisione superiore alla copertura effettiva del parlato.
    fun normalized(text: String) = text.filter { it.isLetterOrDigit() }.lowercase()
    val coverage = when {
      segments.isEmpty() -> "none"
      segments.any { it.words.isNotEmpty() } && segments.all { it.text.isBlank() || it.words.isNotEmpty() } &&
        normalized(piece.text) == normalized(segments.flatMap { it.words }.joinToString("") { it.text }) -> "word"
      else -> "segment"
    }
    val timing = listOfNotNull(coverage, piece.timing).minBy { AiAssistTranscribe.Timings.indexOf(it) }
    val chunk = AiAssistTranscriptionChunk(a.index, from, a.part.endMillis, "done", a.service.service, a.service.model, timing, piece.text)
    val language = piece.language?.let { tag ->
      tag.takeIf { AiAssistWriting.validLanguage(it) } ?: java.util.Locale.getISOLanguages().firstOrNull {
        java.util.Locale.forLanguageTag(it).getDisplayLanguage(java.util.Locale.ENGLISH).equals(tag, ignoreCase = true)
      }
    }
    val requested = j.request!!.language.takeUnless { it == "auto" }
    val origins = listOf("unknown", "requested", "detected_text", "service")
    val takeNew = language != null && origins.indexOf(piece.languageSource) >= origins.indexOf(j.languageSource)
    val next = j.copy(
      receipt = receipt,
      attempt = null, chunks = j.chunks + chunk, segments = j.segments + segments,
      language = if (takeNew) language else j.language ?: requested,
      languageSource = when {
        takeNew -> piece.languageSource
        j.language != null -> j.languageSource
        requested != null -> "requested"
        else -> "unknown"
      },
    )
    advance(next, "RESPONSE_RECEIVED")
  }

  private fun closeAttempt(j: AiAssistTranscribeJob): Pair<AiAssistTranscribeJob, String?> {
    val a = j.attempt ?: return j to null
    // Mai dedurre un addebito dal marcatore finché esiste una liquidazione non confermata.
    if (settlements.pending(a.attemptId) != null) throw AiAssistSettlementPending()
    val receipt = j.receipt.copy(reservedMicros = 0)
    if (!a.dispatched || a.request.where == AiAssistTranscribe.WhereDevice) {
      return j.copy(attempt = null, receipt = receipt) to "NOT_DISPATCHED"
    }
    return j.copy(attempt = null, receipt = receipt.copy(
      spent = true, cost = if (a.service.price(1) == null) "unknown" else if (a.service.effectiveCost == "free") receipt.cost else "paid",
      spentMicros = receipt.spentMicros + a.reservedMicros, uncertainMicros = receipt.uncertainMicros + a.reservedMicros,
      uncertainChunks = receipt.uncertainChunks + 1,
    )) to "MAY_HAVE_DISPATCHED"
  }

  private fun interrupted(j: AiAssistTranscribeJob) {
    val (row, settlement) = closeAttempt(j)
    if (j.attempt?.request?.where == AiAssistTranscribe.WhereDevice) {
      // Un pezzo locale interrotto non crea mai uncertain_spend ne' waiting_network: riparte dal pezzo giusto.
      wake(row, settlement)
      return
    }
    if (j.attempt?.dispatched != true) pause(row, "waiting_network", settlement = settlement)
    else uncertain(row, settlement)
  }

  private companion object {
    val DevicePauseReasons = setOf(
      AiAssistError.Battery, AiAssistError.Thermal, AiAssistError.DeviceBusy,
      AiAssistError.DeviceTimeLimit, "waiting_foreground", AiAssistError.ModelNotInstalled,
      AiAssistError.DeviceUnsupported,
    )
  }

  private fun uncertain(row: AiAssistTranscribeJob, settlement: String?) {
    if (row.request!!.budget.onUnknownCharge == "continue") gap(row, "unresolved", settlement)
    else pause(row, "uncertain_spend", settlement = settlement)
  }

  private fun gap(j: AiAssistTranscribeJob, status: String, settlement: String? = null): AiAssistTranscribeJob {
    val index = j.chunks.size
    val part = j.parts[index]
    val chunk = AiAssistTranscriptionChunk(index, part.startMillis, part.endMillis, status)
    return advance(j.copy(chunks = j.chunks + chunk, resumed = true), settlement)
  }

  private fun advance(j: AiAssistTranscribeJob, settlement: String?): AiAssistTranscribeJob {
    if (revoked(j)) return finish(j, "cancelled", "consent_revoked", settlement)
    val now = clock()
    if (now >= j.expiresAt) return finish(j, "failed", "expired", settlement)
    // Dopo un 413 la scelta del pezzo vale anche per la seconda metà.
    val nextIndex = j.chunks.size
    val samePiece = j.parts[nextIndex - 1].split && j.parts.getOrNull(nextIndex)?.split == true
    val control = if (samePiece) j.control else j.control.copy(waitRoute = null, fallbackRoute = null, checkAt = null)
    val next = j.copy(state = "transcribing", reason = null, control = control)
    if (j.chunks.size == j.parts.size) return finish(next, "done", null, settlement)
    val saved = save(next, settlement, progress = true)
    runCatching { temps.delete(j, j.parts[j.chunks.lastIndex]) }
    return saved
  }
}
