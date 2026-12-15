package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.AiErrorMapper
import dev.antigravity.fluidengine.ai.net.RateLimitInfo
import dev.antigravity.fluidengine.ai.net.HttpStart
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Atomic app-owned admission and durable settlement; no pricing or domain policy in the engine. */
interface ProviderAttemptLifecycle {
  suspend fun beforeAttempt(attempt: ProviderAttempt) {}
  suspend fun afterAttempt(settlement: ProviderSettlement) {}
  object None : ProviderAttemptLifecycle
}

/** Inherited by chat and transcription calls, including internally constructed helper/router requests. */
class ProviderExecutionContext(
  val executionId: String,
  val purpose: String,
  val lifecycle: ProviderAttemptLifecycle,
  val beforeDispatch: suspend (ProviderDispatch) -> Unit = {},
) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<ProviderExecutionContext>
}

/**
 * Ultimo consenso dell'ospite per ciascun tentativo. Si installa nel contesto della coroutine insieme a
 * [ProviderExecutionContext]. Dopo le ammissioni e i controlli locali, prima di aprire HTTP, [onDispatch] può
 * registrare la partenza in modo durevole o fermarla lanciando. Nessun lock del motore durante la chiamata.
 * Fa fede [ProviderSettlement.certainty] se durante la scrittura interviene una revoca o una cancellazione.
 */
class ProviderTransportStart(
  val onDispatch: (ProviderAttempt) -> Unit,
) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<ProviderTransportStart>
}

/**
 * Diniego locale di ammissione (P-31c / P-37): estende intenzionalmente [CancellationException] affinché un blocco
 * di fatturazione (`key_billing`), di selezione (`selection_changed`) o di budget attraversi le barriere di
 * cancellazione senza venire mangiato come failover silenzioso o replay verso altri provider cloud.
 *
 * I chiamanti che usano `catch (e: CancellationException) { throw e }` e vogliono gestire `key_billing` (ad esempio
 * chiedere lo stato di fatturazione della chiave o ripiegare su STT locale/Android nella dettatura breve) devono
 * intercettare [ProviderAdmissionDenied] **prima** di [CancellationException].
 *
 * **R39 · P-88 · Il servizio.** [provider] dice quale servizio ha negato l'ammissione, per i log di un'app con piu' servizi
 * (`DualSttEngine`). Lo mette chi lancia il diniego quando lo sa; se chi lo lancia non lo sa (un `SelectionRevision`, il
 * registro del budget dell'app) lo mette il primo passaggio che lo sa: il tentativo (`ProviderAttempt.dispatch`), la
 * costruzione del servizio (`ProviderFactory`) o [dev.antigravity.fluidengine.ai.speech.Transcriber]. Resta nullo solo per
 * un diniego che non ha attraversato nessuno di questi. Il messaggio resta il solo [reason]: niente chiavi, niente dati
 * dell'utente. Il costruttore `(reason)` di R38 resta com'era nel bytecode.
 */
class ProviderAdmissionDenied @JvmOverloads constructor(
  val reason: String,
  provider: ProviderId? = null,
) : CancellationException(reason) {
  /** Il servizio che ha negato, se si sa. Si scrive una sola volta: il primo che lo sa vince. */
  @Volatile var provider: ProviderId? = provider
    private set

  /** Mette il servizio se non c'e' ancora, e ritorna lo stesso diniego (stessa traccia dello stack, stesso oggetto). */
  internal fun attributedTo(service: ProviderId?): ProviderAdmissionDenied {
    if (provider == null && service != null) provider = service
    return this
  }
}

/** R39 · P-88: dentro [block] un diniego senza servizio prende questo. Rilancia lo stesso oggetto. */
internal inline fun <T> ProviderId.naming(block: () -> T): T =
  try {
    block()
  } catch (denied: ProviderAdmissionDenied) {
    throw denied.attributedTo(this)
  }

/** Control signal raised when an app-owned attempt observer fails; crosses cancellation barriers without replay. */
class ProviderObserverFailure(val attemptId: String, cause: Throwable) : CancellationException("Provider observer failed for $attemptId") {
  init { initCause(cause) }
}

/** Distingue la spesa per operazione indipendentemente dallo scopo scelto dall’ospite. */
enum class ProviderAttemptKind { CHAT, TRANSCRIPTION, IMAGE_EDIT }

data class ProviderAttempt(
  val attemptId: String,
  val executionId: String?,
  val purpose: String?,
  val dispatch: ProviderDispatch,
  val streaming: Boolean,
  val payloadBytes: Int,
  val maxOutputTokens: Int?,
  val toolCount: Int,
  val binaryInputBytes: Long,
  val webSearch: Boolean,
  val webSearchMaxResults: Int?,
  val documents: Boolean,
  val structuredOutput: Boolean,
  /** Encoded candidates, including server-side model fallbacks; no claim of remote model confirmation. */
  val modelCandidates: List<String> = listOf(dispatch.model),
  /** Unknown without a trustworthy model tokenizer/media bound. Payload bytes are not a token bound. */
  val inputTokenUpperBound: Int? = null,
  val kind: ProviderAttemptKind = ProviderAttemptKind.CHAT,
) {
  constructor(
    attemptId: String,
    executionId: String?,
    purpose: String?,
    dispatch: ProviderDispatch,
    streaming: Boolean,
    payloadBytes: Int,
    maxOutputTokens: Int?,
    toolCount: Int,
    binaryInputBytes: Long,
    webSearch: Boolean,
    webSearchMaxResults: Int?,
    documents: Boolean,
    structuredOutput: Boolean,
    modelCandidates: List<String> = listOf(dispatch.model),
    inputTokenUpperBound: Int? = null,
  ) : this(
    attemptId, executionId, purpose, dispatch, streaming,
    payloadBytes, maxOutputTokens, toolCount, binaryInputBytes, webSearch,
    webSearchMaxResults, documents, structuredOutput, modelCandidates, inputTokenUpperBound,
    ProviderAttemptKind.CHAT,
  )

  fun copy(
    attemptId: String = this.attemptId,
    executionId: String? = this.executionId,
    purpose: String? = this.purpose,
    dispatch: ProviderDispatch = this.dispatch,
    streaming: Boolean = this.streaming,
    payloadBytes: Int = this.payloadBytes,
    maxOutputTokens: Int? = this.maxOutputTokens,
    toolCount: Int = this.toolCount,
    binaryInputBytes: Long = this.binaryInputBytes,
    webSearch: Boolean = this.webSearch,
    webSearchMaxResults: Int? = this.webSearchMaxResults,
    documents: Boolean = this.documents,
    structuredOutput: Boolean = this.structuredOutput,
    modelCandidates: List<String> = this.modelCandidates,
    inputTokenUpperBound: Int? = this.inputTokenUpperBound,
  ): ProviderAttempt = ProviderAttempt(
    attemptId, executionId, purpose, dispatch, streaming,
    payloadBytes, maxOutputTokens, toolCount, binaryInputBytes, webSearch,
    webSearchMaxResults, documents, structuredOutput, modelCandidates, inputTokenUpperBound,
    kind,
  )
}
enum class ProviderAttemptOutcome { SUCCESS, FAILED, CANCELLED, NOT_DISPATCHED }
enum class ProviderDispatchCertainty { NOT_DISPATCHED, MAY_HAVE_DISPATCHED, RESPONSE_RECEIVED }
data class ProviderSettlement(
  val attempt: ProviderAttempt,
  val outcome: ProviderAttemptOutcome,
  val certainty: ProviderDispatchCertainty,
  val usage: Usage?,
  val rateLimit: RateLimitInfo,
  val httpStatus: Int?,
  val retryAfterSec: Double?,
  val errorType: String?,
  val partialResponse: Boolean,
  /** Errore applicativo in una risposta HTTP riuscita. Il codice del trasporto rimane in httpStatus. */
  val applicationStatus: Int? = null,
) {
  constructor(
    attempt: ProviderAttempt, outcome: ProviderAttemptOutcome, certainty: ProviderDispatchCertainty, usage: Usage?,
    rateLimit: RateLimitInfo, httpStatus: Int?, retryAfterSec: Double?, errorType: String?, partialResponse: Boolean,
  ) : this(attempt, outcome, certainty, usage, rateLimit, httpStatus, retryAfterSec, errorType, partialResponse, null)

  fun copy(
    attempt: ProviderAttempt = this.attempt,
    outcome: ProviderAttemptOutcome = this.outcome,
    certainty: ProviderDispatchCertainty = this.certainty,
    usage: Usage? = this.usage,
    rateLimit: RateLimitInfo = this.rateLimit,
    httpStatus: Int? = this.httpStatus,
    retryAfterSec: Double? = this.retryAfterSec,
    errorType: String? = this.errorType,
    partialResponse: Boolean = this.partialResponse,
  ) = ProviderSettlement(attempt, outcome, certainty, usage, rateLimit, httpStatus, retryAfterSec, errorType, partialResponse, applicationStatus)
}

/** One instance per actual transport invocation. Never wraps retries as one reservation. */
internal class ProviderWireAttempt private constructor(
  private val attempt: ProviderAttempt,
  private val observers: List<ProviderAttemptLifecycle>,
) {
  var usage: Usage? = null
  var rateLimit = RateLimitInfo.EMPTY
  var httpStatus: Int? = null
  var partialResponse = false
  private var httpRetryAfter: Double? = null
  @Volatile private var certainty = ProviderDispatchCertainty.NOT_DISPATCHED

  // Il contesto è del singolo tentativo, anche per il lettore SSE che gira sul dispatcher di rete.
  val transport = HttpStart {
    val context = currentCoroutineContext()
    context.ensureActive()
    // R39 · P-88: la revisione della scelta non sa di che servizio e'; lo sa il tentativo.
    val service = attempt.dispatch.provider
    val read = service.naming { context[DispatchCheck]?.validate?.invoke(attempt.kind) }
    context.ensureActive()
    try {
      context[ProviderTransportStart]?.onDispatch?.invoke(attempt)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      throw ProviderObserverFailure(attempt.attemptId, e)
    }
    context.ensureActive()
    if (read == null) markPossibleDispatch() else service.naming { read.handOff(this, context) }
  }

  internal fun markPossibleDispatch() {
    check(certainty == ProviderDispatchCertainty.NOT_DISPATCHED)
    certainty = ProviderDispatchCertainty.MAY_HAVE_DISPATCHED
  }

  fun response(status: Int = 200) { certainty = ProviderDispatchCertainty.RESPONSE_RECEIVED; httpStatus = status }

  fun response(status: Int, headers: Map<String, String>) {
    response(status)
    rateLimit = AiErrorMapper.parseRateLimit(headers)
    httpRetryAfter = AiErrorMapper.parseRetryAfter(headers, null, "")
  }

  suspend fun <T> execute(block: suspend ProviderWireAttempt.() -> T): T {
    var failure: Throwable? = null
    try {
      currentCoroutineContext().ensureActive()
      // Lo stream installa transport a monte con flowOn, senza cambiare il contesto di emit.
      return if (attempt.streaming) block() else withContext(transport) { block() }
    } catch (t: Throwable) {
      failure = t
      if (t is AiError && certainty != ProviderDispatchCertainty.NOT_DISPATCHED) {
        if (httpStatus == null) t.httpCode?.let { response(it) }
        if (t is AiError.RateLimited) rateLimit = t.rateLimit
      }
      throw t
    } finally {
      settle(when {
        certainty == ProviderDispatchCertainty.NOT_DISPATCHED -> ProviderAttemptOutcome.NOT_DISPATCHED
        failure is CancellationException -> ProviderAttemptOutcome.CANCELLED
        failure != null -> ProviderAttemptOutcome.FAILED
        else -> ProviderAttemptOutcome.SUCCESS
      }, failure)
    }
  }

  private suspend fun settle(outcome: ProviderAttemptOutcome, failure: Throwable?) {
    val settlement = ProviderSettlement(attempt, outcome, certainty, usage, rateLimit, httpStatus,
      (failure as? AiError.RateLimited)?.retryAfterSec ?: httpRetryAfter, failure?.javaClass?.simpleName, partialResponse,
      (failure as? AiError)?.httpCode?.takeIf { (httpStatus ?: 0) in 200..299 && it in 400..599 })
    var observerFailure: Throwable? = null
    withContext(NonCancellable) {
      observers.forEach { observer ->
        try { observer.afterAttempt(settlement) } catch (t: Throwable) {
          if (observerFailure == null) observerFailure = t else observerFailure!!.addSuppressed(t)
        }
      }
    }
    observerFailure?.let { throw ProviderObserverFailure(attempt.attemptId, it).also { signal -> failure?.let(signal::addSuppressed) } }
  }

  companion object {
    suspend fun begin(request: ChatRequest, dispatch: ProviderDispatch, payload: JsonObject, streaming: Boolean): ProviderWireAttempt {
      val context = currentCoroutineContext()[ProviderExecutionContext]
      val generation = payload["generationConfig"] as? JsonObject
      val binary = request.messages.filterIsInstance<Message.User>().sumOf { msg -> msg.parts.sumOf { part ->
        when (part) { is ContentPart.Image -> part.bytes.size.toLong(); is ContentPart.Document -> part.bytes.size.toLong(); else -> 0L }
      } }
      val webPlugin = (payload["plugins"] as? JsonArray)?.filterIsInstance<JsonObject>()
        ?.firstOrNull { it["id"]?.jsonPrimitive?.contentOrNull == "web" }
      val models = (payload["models"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
      // Su Gemini le dichiarazioni delle funzioni stanno nello stesso elemento di tools.
      val tools = if (dispatch.provider == ProviderId.GROQ && request.webSearch) 1 else request.tools.size
      val attempt = ProviderAttempt(UUID.randomUUID().toString(), context?.executionId, context?.purpose, dispatch,
        streaming, payload.toString().toByteArray(Charsets.UTF_8).size,
        (payload["max_completion_tokens"] ?: generation?.get("maxOutputTokens"))?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
        tools, binary, request.webSearch, webPlugin?.get("max_results")?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
        request.hasDocuments, payload["response_format"] != null || generation?.get("responseMimeType") != null,
        (listOf(dispatch.model) + models).distinct())
      return admit(attempt, context, request.lifecycle, request.beforeDispatch)
    }

    suspend fun beginTranscription(
      provider: ProviderId,
      model: String,
      payloadBytes: Long,
      audioBytes: Long,
    ) = beginMedia(provider, model, payloadBytes, audioBytes, ProviderAttemptKind.TRANSCRIPTION)

    suspend fun beginImageEdit(provider: ProviderId, request: ImageEditRequest, payloadBytes: Long, binaryBytes: Long) =
      beginMedia(provider, request.model, payloadBytes, binaryBytes, ProviderAttemptKind.IMAGE_EDIT, request.lifecycle)

    private suspend fun beginMedia(
      provider: ProviderId,
      model: String,
      payloadBytes: Long,
      binaryBytes: Long,
      kind: ProviderAttemptKind,
      lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None,
    ): ProviderWireAttempt {
      val context = currentCoroutineContext()[ProviderExecutionContext]
      val attempt = ProviderAttempt(
        attemptId = UUID.randomUUID().toString(),
        executionId = context?.executionId,
        purpose = context?.purpose,
        dispatch = ProviderDispatch(provider, model, ReasoningLevel.NONE, effective = null, support = "OMITTED"),
        streaming = false,
        payloadBytes = payloadBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        maxOutputTokens = null,
        toolCount = 0,
        binaryInputBytes = binaryBytes,
        webSearch = false,
        webSearchMaxResults = null,
        documents = false,
        structuredOutput = false,
        kind = kind,
      )
      return admit(attempt, context, lifecycle)
    }

    private suspend fun admit(
      attempt: ProviderAttempt,
      context: ProviderExecutionContext?,
      lifecycle: ProviderAttemptLifecycle = ProviderAttemptLifecycle.None,
      beforeDispatch: (suspend (ProviderDispatch) -> Unit)? = null,
    ): ProviderWireAttempt {
      try {
        context?.beforeDispatch?.invoke(attempt.dispatch)
        beforeDispatch?.invoke(attempt.dispatch)
      } catch (t: Throwable) {
        if (t is CancellationException) throw (t as? ProviderAdmissionDenied)?.attributedTo(attempt.dispatch.provider) ?: t
        throw ProviderObserverFailure(attempt.attemptId, t)
      }
      val admitted = mutableListOf<ProviderAttemptLifecycle>()
      val wire = ProviderWireAttempt(attempt, admitted)
      try {
        val inherited = context?.lifecycle
        listOfNotNull(inherited, lifecycle.takeUnless { it === inherited })
          .filter { it !== ProviderAttemptLifecycle.None }.forEach {
          currentCoroutineContext().ensureActive()
          it.beforeAttempt(attempt)
          admitted += it
        }
      } catch (t: Throwable) {
        (t as? ProviderAdmissionDenied)?.attributedTo(attempt.dispatch.provider)
        wire.settle(ProviderAttemptOutcome.NOT_DISPATCHED, t)
        if (t is CancellationException) throw t
        throw ProviderObserverFailure(attempt.attemptId, t)
      }
      return wire
    }
  }
}
