package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Il servizio di chat scelto in PampAI. Chiedere JSON strutturato se disponibile. Una sola chiamata. */
fun interface AiAssistCorrector {
  suspend fun correct(caller: AiAssistCaller, opId: String, prompt: AiAssistPrompt): AiAssistCorrectOutput
}

class AiAssistCorrectOutput(val json: String, val receipt: AiAssistCorrectionReceipt) {
  override fun toString() = "AiAssistCorrectOutput()"
}

private fun AiAssistCorrectRequest.wire(): JsonObject {
  AiAssistCorrect.check(this)
  return buildJsonObject {
    put("protocol", 5); put("history", "none"); put("opId", opId); put("lang", uiLanguage)
    put("correct", buildJsonObject {
      put("language", language); put("title", title); put("notes", notes)
      put("segments", AiAssistCorrect.segments(this@wire))
      put("vocabulary", JsonArray(vocabulary.map(::JsonPrimitive)))
    })
  }.also { if (it.toString().length >= 60_000) assistFail(AiAssistError.TooLarge) }
}

private fun correctionRequest(root: JsonObject): AiAssistCorrectRequest {
  if (root.toString().length >= 60_000) assistFail(AiAssistError.TooLarge)
  val obj = root["correct"] as? JsonObject ?: assistFail("failed")
  val segments = (obj["segments"] as? JsonArray)?.map {
    val s = it as? JsonObject ?: assistFail("failed")
    AiAssistCorrectSegment(s.string("id").orEmpty(), s.string("text") ?: assistFail("failed"))
  } ?: assistFail("failed")
  return AiAssistCorrectRequest(segments, obj.string("language").orEmpty(), obj.string("title").orEmpty(),
    obj.string("notes").orEmpty(), obj.strings("vocabulary"), root.string("opId").orEmpty(), root.string("lang") ?: "en")
    .also(AiAssistCorrect::check)
}

private fun AiAssistCorrection.wire(receipt: AiAssistCorrectionReceipt) = buildJsonObject {
  put("type", "done")
  put("replacements", buildJsonArray {
    replacements.forEach { r -> add(buildJsonObject {
      put("segment", r.segment); put("from", r.from); put("to", r.to)
      r.occurrence?.let { put("occurrence", it) }
    }) }
  })
  put("rejected", JsonObject(rejected.mapValues { JsonPrimitive(it.value) }))
  put("receipt", buildJsonObject { put("service", receipt.service); put("cost", receipt.cost); put("spent", receipt.spent) })
}

internal fun AiAssistReply.checked(): JsonObject {
  if (this !is AiAssistReply.Ok || json == null || AiAssistProtocol.errorOf(json) != null) throw AiAssistException(error())
  return json
}

/** Registro delle sole correzioni di PampAI, anche con la sola capacità correct. */
fun interface AiAssistCorrectionBudget {
  fun status(packageName: String, key: String?): AiAssistBudgetStatus
}

/** P-40. Risposta sul canale della sola chiamata, senza cronologia. */
class AiAssistCorrectHost(
  private val corrector: AiAssistCorrector,
  private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) : AiAssistHostPart() {
  internal var budget: AiAssistCorrectionBudget? = null
    private set

  internal val correctorRef: AiAssistCorrector get() = corrector

  constructor(
    corrector: AiAssistCorrector, budget: AiAssistCorrectionBudget,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    clock: () -> Long = { System.nanoTime() / 1_000_000L },
  ) : this(corrector, scope, clock) { this.budget = budget }

  internal override val feature = AiAssistFeatures.Correct
  private lateinit var host: AiAssistHost
  private val active = mutableMapOf<Pair<String, String>, Job>()
  private val starts = mutableMapOf<Pair<String, String>, Long>()
  override fun attach(host: AiAssistHost) { this.host = host }

  override fun scopeBlock(caller: AiAssistCaller, entry: AiAssistPolicy.Entry): JsonObject? =
    if (AiAssistPolicy.ScopeCorrect !in entry.scopes) null else buildJsonObject {
      put("version", 1)
      put("ready", host.readyForAssist() && host.consentRefusal(caller.packageName, setOf(feature.needs)) == null)
    }

  internal override val methods = mapOf("correct_transcript" to AiAssistPartMethod { caller, request, listener ->
    val answer = try {
      val pkg = caller.packageName
      host.consentRefusal(pkg, setOf(feature.needs))?.let { throw AiAssistException(it) }
      if (!host.supportsHistory || request?.number("protocol") != 5L || request.string("history") != "none" || listener == null) {
        throw AiAssistException(AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(feature.needs)))
      }
      if (!host.readyForAssist()) assistFail(AiAssistError.NotReady)
      val input = correctionRequest(request)
      val key = pkg to input.opId
      val job = synchronized(active) {
        val now = clock()
        starts.entries.removeAll { now - it.value >= 60_000 }
        if (key in starts || key in active || inFlight(pkg) >= 2) assistFail(AiAssistError.Busy)
        if (starts.keys.count { it.first == pkg } >= 10) assistFail(AiAssistError.LimitReached)
        starts[key] = now
        scope.launch(start = CoroutineStart.LAZY) {
          val event = try {
            host.consentRefusal(pkg, setOf(feature.needs))?.let { throw AiAssistException(it) }
            val output = withTimeout(60_000) { corrector.correct(caller, input.opId, AiAssistCorrect.prompt(input)) }
            val accepted = AiAssistCorrect.validate(input, output.json)
            ensureActive()
            host.consentRefusal(pkg, setOf(feature.needs))?.let { throw AiAssistException(it) }
            accepted.wire(output.receipt)
          } catch (e: Exception) {
            val error = when (e) {
              is AiAssistException -> e.error
              is TimeoutCancellationException -> AiAssistError(AiAssistError.Timeout)
              is CancellationException -> AiAssistError(AiAssistError.Cancelled)
              else -> AiAssistError(AiAssistError.Failed)
            }
            JsonObject(AiAssistProtocol.errorResponse(error) + ("type" to JsonPrimitive("failed")))
          }
          runCatching { listener.deliver(event.toString()) }
        }.also { active[key] = it }
      }
      job.invokeOnCompletion {
        synchronized(active) { active.remove(key) }
        listener.closed()
      }
      job.start()
      buildJsonObject { put("type", "started"); put("opId", input.opId) }
    } catch (e: AiAssistException) { AiAssistProtocol.errorResponse(e.error) }
    AiAssistHost.AskOutcome(answer, null)
  })

  override fun inFlight(packageName: String) = synchronized(active) { active.keys.count { it.first == packageName } }
  override fun cancelAll() = synchronized(active) { active.values.toList() }.forEach { it.cancel() }
  override fun consentChanged(packageName: String, need: String, consent: AiAssistConsentState) {
    if (consent != AiAssistConsentState.Allowed && (need == feature.needs || need == AiAssistError.NeedsApp)) {
      synchronized(active) { active.filterKeys { it.first == packageName }.values }.forEach { it.cancel() }
    }
  }
}

/** Solleva [AiAssistException] all'errore. Nessun secondo invio, neppure se si perde il canale. */
suspend fun AiAssistClient.correctTranscript(request: AiAssistCorrectRequest): AiAssistCorrection =
  withFeature(AiAssistFeatures.Correct) { _, connection ->
    val reply = CompletableDeferred<String>()
    connection.call("correct_transcript", request.wire(), { reply.complete(it) },
      { reply.completeExceptionally(AiAssistException(AiAssistError(AiAssistError.Interrupted))) }).checked()
    val raw = withTimeoutOrNull(60_000 + config.graceMillis) { reply.await() } ?: assistFail(AiAssistError.Timeout)
    val obj = AiAssistProtocol.parse(raw) ?: assistFail(AiAssistError.InvalidOutput)
    AiAssistProtocol.errorOf(obj)?.let { throw AiAssistException(it) }
    if (obj.string("type") != "done") assistFail(AiAssistError.InvalidOutput)
    val result = AiAssistCorrect.validate(request, buildJsonObject {
      put("replacements", obj["replacements"] ?: assistFail(AiAssistError.InvalidOutput))
    }.toString())
    val counts = (obj["rejected"] as? JsonObject)?.mapValues {
      it.value.jsonPrimitive.intOrNull?.takeIf { n -> n >= 0 } ?: assistFail(AiAssistError.InvalidOutput)
    }.orEmpty().toMutableMap()
    result.rejected.forEach { (key, n) -> counts[key] = n + (counts[key] ?: 0) }
    val receipt = (obj["receipt"] as? JsonObject)?.let {
      AiAssistCorrectionReceipt(it.string("service").orEmpty(), it.string("cost") ?: "unknown", it.flag("spent") ?: true)
    }
    AiAssistCorrection(result.replacements, counts, receipt)
  }
