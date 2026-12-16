package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiFreeOnly
import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import dev.antigravity.fluidengine.ai.keys.AiKeyCost
import dev.antigravity.fluidengine.ai.keys.AiKeyUse
import dev.antigravity.fluidengine.ai.provider.ProviderId
import kotlin.math.abs

/** P-36a. Tutti i tempi dell'audio sono millisecondi, tutte le cifre micro-unità della valuta di PampAI. */
object AiAssistTranscribe {
  const val MaxBytes = 4_294_967_296L
  const val MaxDurationMillis = 86_400_000L
  const val Lifetime = 7L * 86_400_000
  const val ReceiptLifetime = 30L * 86_400_000
  const val MaxWaiting = 20
  /**
   * R39-AB · Il motivo di un `not_ready` in risposta a `cancelTranscription` mentre Aria apre i suoi archivi: lo stop è
   * preso e vale anche dopo un riavvio. Il lavoro si ferma prima di altri invii, senza chiederlo di nuovo.
   */
  const val ReasonStopKept = "stop_kept"
  const val WhereCloud = "cloud"
  const val WhereDevice = "device"
  const val DefaultInstallUri = "pampai://modelli/trascrizione"
  const val DefaultNanoModel = "cohere-transcribe-2-nano"
  val NanoLanguages: List<String> = listOf("it", "en", "fr", "de", "es", "pt", "nl", "pl", "el", "zh", "ja", "ko", "vi", "ar")
  val Formats = setOf("audio/mp4", "audio/aac", "audio/mpeg", "audio/ogg", "audio/flac", "audio/wav",
    "audio/3gpp", "audio/amr-wb", "audio/webm")
  val Timings = listOf("none", "segment", "word")
  internal val Choices = setOf("price_confirm", "key_billing", "words_quota", "uncertain_spend", "waiting_foreground", "device_time_limit")
  internal val End = setOf("done", "cancelled", "failed")

  /** Punti di taglio per il preparatore. Gli estremi sono inclusi, i pezzi sono intervalli semiaperti. */
  fun cuts(durationMillis: Long, silences: List<Long>): List<Long> = buildList {
    require(durationMillis in 1..MaxDurationMillis)
    add(0L)
    while (durationMillis - last() > 600_000L) {
      val target = last() + 600_000
      add(silences.filter { it in (target - 30_000)..(target + 30_000) && it < durationMillis }
        .minByOrNull { abs(it - target) } ?: target)
    }
    add(durationMillis)
  }

  internal fun checkUri(pkg: String, uri: String) {
    val prefix = "content://$pkg.ai.attach/j/"
    if (!uri.startsWith(prefix) || !AiAssistDictation.validOpId(uri.removePrefix(prefix))) assistFail(AiAssistError.NotAuthorized)
  }
}

data class AiAssistTranscribeBudget(
  val key: String? = null,
  val label: String? = null,
  val maxMicros: Long? = null,
  val currency: String? = null,
  val onUnknownCharge: String = "stop",
) {
  override fun toString() = "AiAssistTranscribeBudget()"
}

data class AiAssistTranscribeUi(val choices: String = "pampai", val bell: Boolean = false) {
  val answerIn: String get() = if (bell && choices == "app") "app" else "pampai"
}

/**
 * Con tempi per parola e quota esaurita [onWordsQuota] chiede di serie la scelta ("ask").
 * "wait" aspetta il modello. "continue_without_words" accetta i segmenti anche da un
 * servizio che produce parole, senza usare i tempi delle parole dopo il passaggio.
 * Restano validi quota, consenso alla spesa e tetti.
 */
data class AiAssistTranscribeRequest(
  val jobId: String,
  val mime: String,
  val durationMillis: Long? = null,
  val language: String = "auto",
  val mode: String = "verbatim",
  val vocabulary: List<String> = emptyList(),
  val timestamps: String = "word",
  val onWordsQuota: String = "ask",
  val budget: AiAssistTranscribeBudget = AiAssistTranscribeBudget(),
  val ui: AiAssistTranscribeUi = AiAssistTranscribeUi(),
  val uiLanguage: String = dev.antigravity.fluidengine.foundation.FluidLanguage.current.tag,
  val where: String = AiAssistTranscribe.WhereCloud,
) {
  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    jobId: String,
    mime: String,
    durationMillis: Long? = null,
    language: String = "auto",
    mode: String = "verbatim",
    vocabulary: List<String> = emptyList(),
    timestamps: String = "word",
    onWordsQuota: String = "ask",
    budget: AiAssistTranscribeBudget = AiAssistTranscribeBudget(),
    ui: AiAssistTranscribeUi = AiAssistTranscribeUi(),
    uiLanguage: String = dev.antigravity.fluidengine.foundation.FluidLanguage.current.tag,
  ) : this(jobId, mime, durationMillis, language, mode, vocabulary, timestamps, onWordsQuota, budget, ui, uiLanguage, AiAssistTranscribe.WhereCloud)

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    jobId: String = this.jobId,
    mime: String = this.mime,
    durationMillis: Long? = this.durationMillis,
    language: String = this.language,
    mode: String = this.mode,
    vocabulary: List<String> = this.vocabulary,
    timestamps: String = this.timestamps,
    onWordsQuota: String = this.onWordsQuota,
    budget: AiAssistTranscribeBudget = this.budget,
    ui: AiAssistTranscribeUi = this.ui,
    uiLanguage: String = this.uiLanguage,
  ) = AiAssistTranscribeRequest(jobId, mime, durationMillis, language, mode, vocabulary, timestamps, onWordsQuota, budget, ui, uiLanguage, where)

  override fun toString() = "AiAssistTranscribeRequest()"

  internal fun check() {
    if (!AiAssistDictation.validOpId(jobId) || where !in setOf(AiAssistTranscribe.WhereCloud, AiAssistTranscribe.WhereDevice) ||
      mode !in setOf("verbatim", "clean") ||
      timestamps !in AiAssistTranscribe.Timings || onWordsQuota !in setOf("ask", "wait", "continue_without_words") ||
      ui.choices !in setOf("app", "pampai") || uiLanguage.length > 35) assistFail("failed")
    if (mime !in AiAssistTranscribe.Formats) assistFail("audio_unreadable")
    if (durationMillis != null && durationMillis !in 1..AiAssistTranscribe.MaxDurationMillis) assistFail("audio_too_long")
    if (!AiAssistDictation.validLanguage(language)) assistFail("language_unsupported")
    if (budget.key?.isBlank() == true || budget.onUnknownCharge !in setOf("stop", "continue") || (budget.maxMicros ?: 0) < 0 ||
      (budget.key?.length ?: 0) > 256 || (budget.label?.length ?: 0) > 200) assistFail("budget_invalid")
    vocabularyChecked(vocabulary)
  }
}

/** Tariffa per minuto arrotondata per eccesso. null su un modello a pagamento indica prezzo sconosciuto. */
data class AiAssistTranscribeService(
  val service: String,
  val model: String,
  val timing: String,
  val cost: String,
  val vocabulary: Boolean = false,
  val auto: Boolean = false,
  val microsPerMinute: Long? = null,
  val maxBytes: Long = 25_000_000,
  val billing: AiKeyBilling = AiKeyBilling.Unknown,
  val keyRevision: Long = 0,
  /** Minimo per singola richiesta, in millisecondi. Per Groq valgono almeno dieci secondi. */
  val minimumBillableMillis: Long = 0,
) {
  @Deprecated("Firma precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    service: String, model: String, timing: String, cost: String, vocabulary: Boolean = false,
    auto: Boolean = false, microsPerMinute: Long? = null, maxBytes: Long = 25_000_000,
    billing: AiKeyBilling = AiKeyBilling.Unknown, keyRevision: Long = 0,
  ) : this(service, model, timing, cost, vocabulary, auto, microsPerMinute, maxBytes, billing, keyRevision, 0)

  @Deprecated("Firma precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    service: String = this.service, model: String = this.model, timing: String = this.timing,
    cost: String = this.cost, vocabulary: Boolean = this.vocabulary, auto: Boolean = this.auto,
    microsPerMinute: Long? = this.microsPerMinute, maxBytes: Long = this.maxBytes,
    billing: AiKeyBilling = this.billing, keyRevision: Long = this.keyRevision,
  ) = AiAssistTranscribeService(service, model, timing, cost, vocabulary, auto, microsPerMinute, maxBytes,
    billing, keyRevision, minimumBillableMillis)

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    service: String, model: String, timing: String, cost: String, vocabulary: Boolean = false,
    auto: Boolean = false, microsPerMinute: Long? = null, maxBytes: Long = 25_000_000,
    billing: AiKeyBilling = AiKeyBilling.Unknown,
  ) : this(
    service, model, timing, cost, vocabulary, auto, microsPerMinute, maxBytes, billing, 0,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    service: String = this.service, model: String = this.model, timing: String = this.timing,
    cost: String = this.cost, vocabulary: Boolean = this.vocabulary, auto: Boolean = this.auto,
    microsPerMinute: Long? = this.microsPerMinute, maxBytes: Long = this.maxBytes,
    billing: AiKeyBilling = this.billing,
  ) = AiAssistTranscribeService(
    service, model, timing, cost, vocabulary, auto, microsPerMinute, maxBytes, billing, keyRevision, minimumBillableMillis,
  )

  init {
    require(timing in AiAssistTranscribe.Timings && cost in setOf("paid", "unknown", "free"))
    require(service.length in 1..64 && model.length in 1..200 && maxBytes > 0)
    require(minimumBillableMillis in 0..AiAssistTranscribe.MaxDurationMillis)
    require(microsPerMinute == null || microsPerMinute in 0..Long.MAX_VALUE / AiAssistTranscribe.MaxDurationMillis)
  }
  internal val key get() = "$service/$model"
  // keyRevision è il numero di revisione della credenziale dato da PampAI. Non attraversa il ponte.
  internal val route get() = "${service.length}:$service$model@$keyRevision"
  private val minimum get() = if (service.equals("Groq", true)) maxOf(10_000L, minimumBillableMillis) else minimumBillableMillis
  internal val consentKey get() = "$route:${billing.id}:$cost:$microsPerMinute:$minimum"
  internal val effectiveCost: String get() {
    val provider = when (service.lowercase()) {
      "groq" -> ProviderId.GROQ
      "gemini" -> ProviderId.GEMINI
      else -> return cost
    }
    return when (AiFreeOnly.cost(provider, billing, AiKeyUse.LongJob)) {
      AiKeyCost.Ask -> "ask"
      // Free descrive la chiave. Il costo del modello effettivo è già stato classificato dal fornitore.
      AiKeyCost.Free -> cost
      else -> if (cost == "unknown") "unknown" else "paid"
    }
  }
  internal fun price(duration: Long): Long? = when (effectiveCost) {
    "free" -> 0
    "paid" -> microsPerMinute?.takeIf { it > 0 }?.let {
      val n = it * maxOf(minimum, duration)
      n / 60_000 + if (n % 60_000 == 0L) 0 else 1
    }
    else -> null
  }

  internal fun remaining(j: AiAssistTranscribeJob): Long? {
    var total = 0L
    for (part in j.parts.drop(j.chunks.size)) {
      val amount = price(part.endMillis - part.startMillis) ?: return null
      if (amount > Long.MAX_VALUE - total) return null
      total += amount
    }
    return total
  }

  // Un pezzo al minuto più l'ultimo, con un solo frazionamento per pezzo. Ogni richiesta in più
  // può aggiungere il minimo arrotondato o, senza minimo, una micro-unità di arrotondamento.
  internal fun upperBound(duration: Long): Long? = price(1)?.let { upperBound(duration, it) }

  internal fun upperBound(duration: Long, margin: Long): Long? {
    val gross = price(duration) ?: return null
    val extra = 2L * ((duration + 59_999) / 60_000) - 1
    if (margin > (Long.MAX_VALUE - gross) / extra) return null
    return gross + extra * margin
  }

  override fun toString() = "AiAssistTranscribeService()"
}

/** R38 · P-36b · Stato del nano sul dispositivo nel blocco `transcribe.device` di `assist_scope`. */
data class AiAssistTranscribeDeviceCapabilities(
  val ready: Boolean,
  val reason: String? = null,
  val install: String? = if (reason == AiAssistError.ModelNotInstalled) AiAssistTranscribe.DefaultInstallUri else null,
  val model: String = AiAssistTranscribe.DefaultNanoModel,
  val languages: List<String> = AiAssistTranscribe.NanoLanguages,
  val timing: String = "word",
  val modes: List<String> = listOf("verbatim", "clean"),
  val auto: Boolean = true,
) {
  init {
    require(timing in AiAssistTranscribe.Timings)
    require(model.length in 1..200)
    require(modes.all { it in setOf("verbatim", "clean") })
  }

  /** Vero se il modello e' installato sul dispositivo (anche con blocco passeggero come battery/thermal/device_busy). */
  val installed: Boolean
    get() = ready || reason in setOf(
      AiAssistError.Battery, AiAssistError.Thermal, AiAssistError.DeviceBusy, AiAssistError.DeviceTimeLimit,
    )

  /** Vero se il nano supporta [language] (una delle 14 lingue, oppure `auto` con [auto]). */
  fun speaks(language: String): Boolean = when {
    language == AiAssistDictation.LanguageAuto -> auto
    languages.isEmpty() -> true
    else -> languages.any { AiAssistDictation.primaryLanguage(it) == AiAssistDictation.primaryLanguage(language) }
  }

  override fun toString() = "AiAssistTranscribeDeviceCapabilities(ready=$ready, reason=$reason)"
}

data class AiAssistTranscribeCapabilities(
  val services: List<AiAssistTranscribeService>,
  val currency: String,
  val freeOnly: Boolean = true,
  val ready: Boolean = true,
  val reason: String? = null,
  val running: Int = 0,
  val waiting: Int = 0,
  val device: AiAssistTranscribeDeviceCapabilities? = null,
  val cloudReady: Boolean = ready,
  val cloudReason: String? = reason,
) {
  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    services: List<AiAssistTranscribeService>,
    currency: String,
    freeOnly: Boolean = true,
    ready: Boolean = true,
    reason: String? = null,
    running: Int = 0,
    waiting: Int = 0,
  ) : this(services, currency, freeOnly, ready, reason, running, waiting, null, ready, reason)

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    services: List<AiAssistTranscribeService> = this.services,
    currency: String = this.currency,
    freeOnly: Boolean = this.freeOnly,
    ready: Boolean = this.ready,
    reason: String? = this.reason,
    running: Int = this.running,
    waiting: Int = this.waiting,
  ) = AiAssistTranscribeCapabilities(services, currency, freeOnly, ready, reason, running, waiting, device, ready, reason)

  val where get() = if (device != null) setOf(AiAssistTranscribe.WhereCloud, AiAssistTranscribe.WhereDevice) else setOf(AiAssistTranscribe.WhereCloud)
  val maxPerApp get() = AiAssistTranscribe.MaxWaiting
  val version get() = 1
  val formats get() = AiAssistTranscribe.Formats
  val maxBytes get() = AiAssistTranscribe.MaxBytes
  val maxDurationMillis get() = AiAssistTranscribe.MaxDurationMillis
  val timestamps get() = services.map { it.timing }.distinct()
  init { require(Regex("[A-Z]{3}").matches(currency)) }
  override fun toString() = "AiAssistTranscribeCapabilities(ready=$ready)"
}

data class AiAssistTranscriptionReceipt(
  val currency: String,
  val spentMicros: Long = 0,
  val reservedMicros: Long = 0,
  val uncertainMicros: Long = 0,
  val uncertainChunks: Int = 0,
  val skippedChunks: Int = 0,
  val chunks: Int = 0,
  val spent: Boolean = false,
  val cost: String = "free",
) {
  override fun toString() = "AiAssistTranscriptionReceipt(spent=$spent)"
}

data class AiAssistTranscriptionStatus(
  val jobId: String,
  val state: String,
  val reason: String? = null,
  val position: Int? = null,
  val preparedMillis: Long = 0,
  val durationMillis: Long? = null,
  val chunksDone: Int = 0,
  val chunksTotal: Int = 0,
  val coveredMillis: Long = 0,
  val audioReleased: Boolean = false,
  val eligibleAt: Long? = null,
  val expiresAt: Long = 0,
  val choices: List<String> = emptyList(),
  val answerIn: String? = null,
  val confirmUri: String? = null,
  val fallback: String? = null,
  val receipt: AiAssistTranscriptionReceipt? = null,
  val result: AiAssistResultRef? = null,
  val resultGone: Boolean = false,
  val error: AiAssistError? = null,
  val expectedCurrency: String? = null,
  val decisionId: String? = null,
  val estimatedMicros: Long? = null,
  val install: String? = null,
  val where: String = AiAssistTranscribe.WhereCloud,
  /** Servizio della pausa key_billing. Assente sui ponti precedenti. Nessuna credenziale sul filo. */
  val service: String? = null,
) {
  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    jobId: String, state: String, reason: String? = null, position: Int? = null, preparedMillis: Long = 0,
    durationMillis: Long? = null, chunksDone: Int = 0, chunksTotal: Int = 0, coveredMillis: Long = 0,
    audioReleased: Boolean = false, eligibleAt: Long? = null, expiresAt: Long = 0,
    choices: List<String> = emptyList(), answerIn: String? = null, confirmUri: String? = null,
    fallback: String? = null, receipt: AiAssistTranscriptionReceipt? = null, result: AiAssistResultRef? = null,
    resultGone: Boolean = false, error: AiAssistError? = null, expectedCurrency: String? = null,
    decisionId: String? = null, estimatedMicros: Long? = null, install: String? = null,
    where: String = AiAssistTranscribe.WhereCloud,
  ) : this(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, decisionId, estimatedMicros, install, where, null,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    jobId: String = this.jobId, state: String = this.state, reason: String? = this.reason,
    position: Int? = this.position, preparedMillis: Long = this.preparedMillis,
    durationMillis: Long? = this.durationMillis, chunksDone: Int = this.chunksDone,
    chunksTotal: Int = this.chunksTotal, coveredMillis: Long = this.coveredMillis,
    audioReleased: Boolean = this.audioReleased, eligibleAt: Long? = this.eligibleAt,
    expiresAt: Long = this.expiresAt, choices: List<String> = this.choices, answerIn: String? = this.answerIn,
    confirmUri: String? = this.confirmUri, fallback: String? = this.fallback,
    receipt: AiAssistTranscriptionReceipt? = this.receipt, result: AiAssistResultRef? = this.result,
    resultGone: Boolean = this.resultGone, error: AiAssistError? = this.error,
    expectedCurrency: String? = this.expectedCurrency, decisionId: String? = this.decisionId,
    estimatedMicros: Long? = this.estimatedMicros, install: String? = this.install, where: String = this.where,
  ) = AiAssistTranscriptionStatus(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, decisionId, estimatedMicros, install, where, service,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    jobId: String, state: String, reason: String? = null, position: Int? = null, preparedMillis: Long = 0,
    durationMillis: Long? = null, chunksDone: Int = 0, chunksTotal: Int = 0, coveredMillis: Long = 0,
    audioReleased: Boolean = false, eligibleAt: Long? = null, expiresAt: Long = 0,
    choices: List<String> = emptyList(), answerIn: String? = null, confirmUri: String? = null,
    fallback: String? = null, receipt: AiAssistTranscriptionReceipt? = null, result: AiAssistResultRef? = null,
    resultGone: Boolean = false, error: AiAssistError? = null, expectedCurrency: String? = null,
    decisionId: String? = null, estimatedMicros: Long? = null,
  ) : this(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, decisionId, estimatedMicros, null, AiAssistTranscribe.WhereCloud,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    jobId: String = this.jobId, state: String = this.state, reason: String? = this.reason,
    position: Int? = this.position, preparedMillis: Long = this.preparedMillis,
    durationMillis: Long? = this.durationMillis, chunksDone: Int = this.chunksDone,
    chunksTotal: Int = this.chunksTotal, coveredMillis: Long = this.coveredMillis,
    audioReleased: Boolean = this.audioReleased, eligibleAt: Long? = this.eligibleAt,
    expiresAt: Long = this.expiresAt, choices: List<String> = this.choices, answerIn: String? = this.answerIn,
    confirmUri: String? = this.confirmUri, fallback: String? = this.fallback,
    receipt: AiAssistTranscriptionReceipt? = this.receipt, result: AiAssistResultRef? = this.result,
    resultGone: Boolean = this.resultGone, error: AiAssistError? = this.error,
    expectedCurrency: String? = this.expectedCurrency, decisionId: String? = this.decisionId,
    estimatedMicros: Long? = this.estimatedMicros,
  ) = AiAssistTranscriptionStatus(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, decisionId, estimatedMicros, install, where, service,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  constructor(
    jobId: String, state: String, reason: String? = null, position: Int? = null, preparedMillis: Long = 0,
    durationMillis: Long? = null, chunksDone: Int = 0, chunksTotal: Int = 0, coveredMillis: Long = 0,
    audioReleased: Boolean = false, eligibleAt: Long? = null, expiresAt: Long = 0,
    choices: List<String> = emptyList(), answerIn: String? = null, confirmUri: String? = null,
    fallback: String? = null, receipt: AiAssistTranscriptionReceipt? = null, result: AiAssistResultRef? = null,
    resultGone: Boolean = false, error: AiAssistError? = null, expectedCurrency: String? = null,
  ) : this(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, null, null, null, AiAssistTranscribe.WhereCloud,
  )

  @Deprecated("Firma R38 precedente.", level = DeprecationLevel.HIDDEN)
  fun copy(
    jobId: String = this.jobId, state: String = this.state, reason: String? = this.reason,
    position: Int? = this.position, preparedMillis: Long = this.preparedMillis,
    durationMillis: Long? = this.durationMillis, chunksDone: Int = this.chunksDone,
    chunksTotal: Int = this.chunksTotal, coveredMillis: Long = this.coveredMillis,
    audioReleased: Boolean = this.audioReleased, eligibleAt: Long? = this.eligibleAt,
    expiresAt: Long = this.expiresAt, choices: List<String> = this.choices, answerIn: String? = this.answerIn,
    confirmUri: String? = this.confirmUri, fallback: String? = this.fallback,
    receipt: AiAssistTranscriptionReceipt? = this.receipt, result: AiAssistResultRef? = this.result,
    resultGone: Boolean = this.resultGone, error: AiAssistError? = this.error,
    expectedCurrency: String? = this.expectedCurrency,
  ) = AiAssistTranscriptionStatus(
    jobId, state, reason, position, preparedMillis, durationMillis, chunksDone, chunksTotal, coveredMillis,
    audioReleased, eligibleAt, expiresAt, choices, answerIn, confirmUri, fallback, receipt, result, resultGone,
    error, expectedCurrency, decisionId, estimatedMicros, install, where, service,
  )

  val finished get() = state in AiAssistTranscribe.End || state == "refused"
  val needsChoice get() = state == "paused" && reason in AiAssistTranscribe.Choices
  private val code get() = reason ?: error?.code ?: state
  internal val starting get() = error?.code == AiAssistError.NotReady && error.retryAfterMillis != null

  /** R39-AB · Lo stop chiesto mentre Aria si avvia: preso, da applicare appena l'archivio è aperto. Niente da riprovare. */
  private val stopKept get() = starting && error?.reason == AiAssistTranscribe.ReasonStopKept
  /** Per i rifiuti della trascrizione. Durante l'avvio riprovare con lo stesso jobId dopo retryAfterMillis. */
  val retryable get() = starting && !stopKept || error?.retryable == true
  val action get() = when {
    stopKept -> null
    starting -> "retry_transcribe"
    answerIn == "pampai" -> AiAssistEntry.ActionOpen
    code in setOf("waiting_foreground", AiAssistError.DeviceTimeLimit) -> "resume"
    needsChoice -> "choose"
    code == "uri_lost" -> "renew"
    code in setOf("consent_required", "consent_revoked") -> "consent"
    code == "needs_update" -> AiAssistEntry.ActionUpdate
    code == "not_installed" -> AiAssistEntry.ActionInstall
    code in setOf("audio_changed", "job_conflict", "audio_unreadable", "audio_too_large", "audio_too_long") -> "select_audio"
    code == "language_unsupported" -> "select_language"
    code == "expired" && !resultGone -> "save_partial"
    code in setOf("waiting_quota", "queue_full", "waiting_network", "busy",
      AiAssistError.Battery, AiAssistError.Thermal, AiAssistError.DeviceBusy) -> "wait"
    code in setOf("budget", "not_ready", "price_unknown_with_cap", "no_space", "budget_invalid",
      "charge_unresolved", "no_key", "free_only_blocked",
      AiAssistError.ModelNotInstalled, AiAssistError.DeviceUnsupported, AiAssistError.ForegroundNotAllowed) -> AiAssistEntry.ActionOpen
    else -> null
  }

  /** Usare questo testo anche per i rifiuti. La dettatura ha un limite diverso. */
  fun message(language: String = dev.antigravity.fluidengine.foundation.FluidLanguage.current.tag): String = when {
    stopKept -> AiAssistTexts.transcription(AiAssistTranscribe.ReasonStopKept, language)
    starting -> AiAssistTexts.transcription("transcribe_starting", language)
    code == "price_confirm" && estimatedMicros != null -> AiAssistTexts.transcription("confirm_estimate", language)
    error != null -> error.forTranscription().message(language)
    else -> AiAssistTexts.transcription(code, language)
  }

  fun actionLabel(language: String = dev.antigravity.fluidengine.foundation.FluidLanguage.current.tag): String? =
    action?.let { AiAssistTexts.action(it, language) }

  override fun toString() = "AiAssistTranscriptionStatus(state=$state)"
}

data class AiAssistTranscriptionSummary(val jobId: String, val state: String, val createdAt: Long, val expiresAt: Long) {
  override fun toString() = "AiAssistTranscriptionSummary(state=$state)"
}

data class AiAssistTranscriptionEstimate(
  val minMicros: Long?, val maxMicros: Long?, val unknown: Boolean, val currency: String, val service: String?,
) {
  override fun toString() = "AiAssistTranscriptionEstimate(unknown=$unknown)"
}

data class AiAssistBudgetStatus(val spentMicros: Long, val capMicros: Long?, val currency: String) {
  override fun toString() = "AiAssistBudgetStatus()"
}

internal fun AiAssistError.forTranscription() =
  if (code == AiAssistError.AudioTooLong) copy(reason = AiAssistError.NeedsTranscribe) else this
