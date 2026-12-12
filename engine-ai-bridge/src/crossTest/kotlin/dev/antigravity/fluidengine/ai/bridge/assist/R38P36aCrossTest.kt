package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiKeyBilling
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.net.URLClassLoader
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

/** Esegue il bytecode dello snapshot separato, con un corpo di trasporto interamente sintetico. */
private class P8 : URLClassLoader(arrayOf(File(System.getProperty("p7.root"),
  "build/p7t/eight/engine-ai/build/tmp/kotlin-classes/debug").toURI().toURL()), RecoveryRig::class.java.classLoader) {
  override fun loadClass(name: String, resolve: Boolean): Class<*> {
    if (!name.startsWith("dev.antigravity.fluidengine.ai.")) return super.loadClass(name, resolve)
    return findLoadedClass(name) ?: findClass(name)
  }
  fun type(name: String) = loadClass("dev.antigravity.fluidengine.ai.provider." + name)
  fun value(type: String, name: String) = type(type).enumConstants!!.single { it.toString() == name }
  fun instance(name: String, field: String = "INSTANCE") = type(name).getField(field).get(null)!!
  fun denied() = type("ProviderAdmissionDenied").getConstructor(String::class.java).newInstance("selection_changed") as Throwable

  fun cost(provider: String, key: String, model: String): String =
    instance("TranscriptionModels").invokeP8("cost", value("ProviderId", provider),
      loadClass("dev.antigravity.fluidengine.ai.keys.AiKeyBilling").enumConstants!!.single { it.toString() == key },
      model, null).toString().lowercase()

  fun context(id: String, mark: (Any) -> Unit, observer: (String, Any) -> Unit): CoroutineContext {
    val lifecycle = Proxy.newProxyInstance(this, arrayOf(type("ProviderAttemptLifecycle"))) { _, method, args ->
      observer(method.name, args[0])
      Unit
    }
    val preliminary: suspend (Any) -> Unit = {}
    val execution = type("ProviderExecutionContext").constructors.single { it.parameterCount == 4 }
      .newInstance(id, "piece", lifecycle, preliminary) as CoroutineContext
    val start = type("ProviderTransportStart").constructors.single { it.parameterCount == 1 }
      .newInstance(mark) as CoroutineContext
    return execution + start
  }

  suspend fun begin() = instance("ProviderWireAttempt", "Companion").asyncP8(
    "beginTranscription", value("ProviderId", "OPENROUTER"), "A", 90L, 20L)
}

private fun Any.invokeP8(name: String, vararg args: Any?): Any? {
  val method = javaClass.methods.single { it.name == name && it.parameterCount == args.size }
  return try { method.invoke(this, *args) } catch (e: InvocationTargetException) { throw e.targetException }
}

// Esegue la stessa preparazione di AiHttp.post senza aprire alcuna connessione.
@Suppress("UNCHECKED_CAST")
private suspend fun Any.handoff() {
  val prepare = invokeP8("getTransport")!!.invokeP8("getPrepare") as suspend () -> Unit
  prepare()
}

private suspend fun Any.asyncP8(name: String, vararg args: Any?): Any =
  suspendCoroutineUninterceptedOrReturn { c -> invokeP8(name, *args, c)!! }

class R38P36aCrossTest {
  @Test fun flashConChiaveFreeETettoZero() = runTest {
    P8().use { p8 ->
      val model = "gemini-2.5-flash"
      val cost = p8.cost("GEMINI", "Free", model)
      assertEquals("paid", cost)
      scenario {
        services = listOf(free.copy(service = "Gemini", model = model, cost = cost, microsPerMinute = 100))
        assertTrue(client.transcriptionEstimate(120002).maxMicros!! > 0)
        start(request.copy(budget = AiAssistTranscribeBudget(maxMicros = 0, currency = "EUR")))
        steps(2)
        assertTrue(calls.isEmpty())
        assertEquals("budget", state().reason)
        assertTrue(worker.raiseJobCap(NotesP7, First, 500, "EUR"))
        steps()
        assertEquals("price_confirm", state().reason)
        worker.confirmPrice(NotesP7, First, true, state().decisionId)
        steps()
        assertEquals(101L, calls.single().reservedMicros)
      }
    }
  }

  @Test fun groqConMinimoDocumentato() = runTest {
    P8().use { p8 ->
      val model = "whisper-large-v3"
      val cost = p8.cost("GROQ", "Billing", model)
      assertEquals("paid", cost)
      scenario {
        services = listOf(free.copy(model = model, billing = AiKeyBilling.Billing, cost = cost, microsPerMinute = 60))
        assertEquals(10L, services.single().price(1000))
        assertTrue(client.transcriptionEstimate(1000).maxMicros!! >= 10)
      }
    }
  }

  @Test fun ammissioneETrasportoDistinti() = runTest {
    P8().use { p8 ->
      for (mode in listOf("observer", "decline", "marked", "429", "400", "billed", "eof")) scenario {
        var settlement: Any? = null
        var attempts = 0
        var sends = 0
        var markers = 0
        var physicalId: Any? = null
        val transport = object : AiAssistLongTranscriber by cloud {
          override suspend fun transcribe(attempt: AiAssistTranscribeAttempt, onDispatch: () -> Unit): AiAssistPiece {
            val ctx = p8.context(attempt.attemptId, { physical ->
              assertEquals(physicalId, physical.invokeP8("getAttemptId"))
              assertEquals(attempt.attemptId, physical.invokeP8("getExecutionId"))
              assertEquals("TRANSCRIPTION", physical.invokeP8("getKind").toString())
              assertEquals(attempt.service.model, physical.invokeP8("getDispatch")!!.invokeP8("getModel"))
              markers++
              onDispatch()
              if (mode == "marked") throw p8.denied()
            }) { event, data ->
              when (event) {
                "beforeAttempt" -> {
                  assertEquals(0, markers)
                  physicalId = data.invokeP8("getAttemptId")
                  attempts++
                  if (mode == "observer") throw p8.denied()
                }
                "afterAttempt" -> settlement = data
              }
            }
            return withContext(ctx) {
              val wire = try { p8.begin() } catch (e: Exception) {
                if (p8.type("ProviderAdmissionDenied").isInstance(e)) throw AiAssistNotDispatched()
                throw e
              }
              val block: suspend (Any) -> Unit = { w ->
                if (mode == "decline") throw p8.denied()
                w.handoff()
                assertEquals(1, markers)
                sends++
                when (mode) {
                  "429" -> w.invokeP8("response", 429, mapOf("retry-after" to "70"))
                  "400" -> w.invokeP8("response", 400)
                  "billed" -> {
                    w.invokeP8("response", 200)
                    val usage = p8.type("Usage").constructors.single { it.parameterCount == 6 }
                      .newInstance(0, 0, 0, 0.000007, null, null)
                    w.invokeP8("setUsage", usage)
                  }
                }
                throw IOException()
              }
              try { wire.asyncP8("execute", block); error("risposta inattesa") } catch (e: Exception) {
                val s = settlement!!
                if (s.invokeP8("getCertainty").toString() == "NOT_DISPATCHED") throw AiAssistNotDispatched()
                when (s.invokeP8("getHttpStatus")) {
                  429 -> throw AiAssistCloudFailure.refused(429, now + ((s.invokeP8("getRetryAfterSec") as Double) * 1000).toLong())
                  400 -> throw AiAssistCloudFailure.refused(400)
                  200 -> throw AiAssistCloudFailure.billed(200, ((s.invokeP8("getUsage")!!.invokeP8("getCostUsd") as Double) * 1_000_000).toLong())
                  else -> throw e
                }
              }
            }
          }
        }
        attach(service = transport)
        start(request.copy(onWordsQuota = "wait"))
        steps(2)
        assertEquals(1, attempts)
        val receipt = row().receipt
        if (mode != "observer") assertEquals(settlement!!.invokeP8("getCertainty").toString(), settled.single())
        when (mode) {
          "observer", "decline", "marked" -> {
            assertEquals(if (mode == "marked") 1 else 0, markers)
            assertEquals(0, sends)
            assertEquals("NOT_DISPATCHED", settled.single())
            assertEquals(0L, receipt.spentMicros)
          }
          "eof" -> assertEquals(11L, receipt.uncertainMicros)
          else -> {
            assertEquals("RESPONSE_RECEIVED", settled.single())
            assertEquals(if (mode == "billed") 7L else 0L, receipt.spentMicros)
            assertEquals(0L, receipt.uncertainMicros)
          }
        }
        if (mode == "429") assertEquals(now + 70_000, row().eligibleAt)
      }
    }
  }

  private fun P8.options() = type("TranscribeOptions").constructors.single { it.parameterCount == 5 }
    .newInstance("A", "en", null, value("TranscriptionTiming", "WORD"), true)

  @Test fun precisioneCoperturaParzialeELinguaRilevata() = runTest {
    P8().use { p8 ->
      fun piece(full: Boolean): AiAssistPiece {
        val extra = if (full) """,{"word":"due","start":1.1,"end":1.9}""" else ""
        val body = AiAssistProtocol.parse("""{"text":"uno due","language":"it",
          "segments":[{"text":"uno","start":0,"end":1},{"text":"due","start":1,"end":2}],
          "words":[{"word":"uno","start":0.1,"end":0.9}$extra]}""")
        val out = p8.instance("TranscriptionCodec").invokeP8("parse", body, p8.options(), null, p8.value("ProviderId", "OPENROUTER"))!!
        val segments = (out.invokeP8("getSegments") as List<*>).map { raw ->
          val s = raw!!
          val words = (s.invokeP8("getWords") as List<*>).map { word ->
            AiAssistTimedWord(word!!.invokeP8("getText") as String, word.invokeP8("getStartMillis") as Long,
              word.invokeP8("getEndMillis") as Long)
          }
          AiAssistTimedSegment(s.invokeP8("getStartMillis") as Long, s.invokeP8("getEndMillis") as Long,
            s.invokeP8("getText") as String, words)
        }
        assertEquals(if (full) "WORD" else "SEGMENT", out.invokeP8("getTiming").toString())
        assertEquals("en", out.invokeP8("getLanguage"))
        return AiAssistPiece(out.invokeP8("getText") as String, segments, out.invokeP8("getDetectedLanguage") as String,
          timing = out.invokeP8("getTiming").toString().lowercase())
      }
      val partial = piece(false)
      val complete = piece(true)
      scenario {
        start(request.copy(language = "en"))
        answer = { if (it.index == 0) partial else complete }
        steps(2)
        assertEquals("segment", read(state(true)).timing)
        steps()
        restart()
        val result = read(state())
        assertEquals("segment", result.timing)
        assertEquals(listOf("segment", "word"), result.chunks.map { it.timing })
        assertEquals(listOf(1, 0, 1, 1), result.segments.map { it.words.size })
        assertEquals(60001L, result.segments[2].startMillis)
        assertEquals("it", result.language)
        assertEquals("service", result.languageSource)
      }
    }
  }

  @Test fun costoEAttesaRestanoIndipendentiDalloStatoApplicativo() = runTest {
    P8().use { p8 ->
      val body = AiAssistProtocol.parse("""{"error":{"code":429,"message":"synthetic"},"usage":{"cost":0.000007}}""")!!
      val usage = p8.instance("OpenAiCompatCodec").invokeP8("usage", body["usage"])
      var receipt: Any? = null
      val ctx = p8.context("test", {}) { event, data -> if (event == "afterAttempt") receipt = data }
      withContext(ctx) {
        val wire = p8.begin()
        val block: suspend (Any) -> Unit = { w ->
          w.handoff()
          w.invokeP8("response", 200, mapOf("retry-after" to "70"))
          w.invokeP8("setUsage", usage)
          p8.instance("TranscriptionCodec").invokeP8("parse", body, p8.options(), usage,
            p8.value("ProviderId", "OPENROUTER"), mapOf("retry-after" to "70"))
        }
        assertTrue(runCatching { wire.asyncP8("execute", block) }.isFailure)
      }
      val observed = receipt!!
      assertEquals(200, observed.invokeP8("getHttpStatus"))
      val appCode = observed.invokeP8("getApplicationStatus") as Int?
      val retry = observed.invokeP8("getRetryAfterSec") as Double
      val micros = ((observed.invokeP8("getUsage")!!.invokeP8("getCostUsd") as Double) * 1_000_000).toLong()
      assertEquals(70.0, retry, 0.0)
      assertEquals(7L, micros)
      assertEquals(429, appCode)
      for (sweepFirst in listOf(false, true)) scenario {
        start()
        answer = {
          if (sweepFirst) {
            now = row().expiresAt
            sweepOnAnotherThread(status = true)
          }
          throw AiAssistCloudFailure.response(200, appCode, micros, now + (retry * 1000).toLong())
        }
        steps(2)
        restart()
        assertEquals("RESPONSE_RECEIVED", settled.single())
        assertEquals(7L, row().receipt.spentMicros)
        assertEquals(0L, row().receipt.uncertainMicros)
        assertEquals(now + 70_000, row().control.quotas.values.single().eligibleAt)
      }
    }
  }
}
