package dev.antigravity.fluidengine.ai.live.testing

import java.util.Base64
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * P-65a · **I messaggi del servizio Gemini Live**, costruiti sullo schema del riferimento pubblico
 * (https://aistudio.google.com/api-reference/live, `BidiGenerateContentServerMessage`, letto il 12/12/2026). Non sono
 * risposte vere registrate: sono l'esempio minimo di ogni campo, per far parlare il WebSocket finto.
 */
object GeminiLiveMessages {
  fun setupComplete(): String = """{"setupComplete":{}}"""

  /** Un pezzo di audio di Aria: PCM 16 bit a 24 kHz in base64, in `serverContent.modelTurn.parts[].inlineData`. */
  fun audio(pcm: ByteArray): String = buildJsonObject {
    putJsonObject("serverContent") {
      putJsonObject("modelTurn") {
        putJsonArray("parts") {
          add(
            buildJsonObject {
              putJsonObject("inlineData") {
                put("mimeType", "audio/pcm;rate=24000")
                put("data", Base64.getEncoder().encodeToString(pcm))
              }
            },
          )
        }
      }
    }
  }.toString()

  /** La trascrizione di Aria; con [startMillis]/[endMillis] i tempi (`startOffset`/`endOffset`, durate come «1.5s»). */
  fun outputTranscription(text: String, startMillis: Long? = null, endMillis: Long? = null): String = buildJsonObject {
    putJsonObject("serverContent") {
      putJsonObject("outputTranscription") {
        put("text", text)
        startMillis?.let { put("startOffset", seconds(it)) }
        endMillis?.let { put("endOffset", seconds(it)) }
      }
    }
  }.toString()

  /** La trascrizione di chi parla. */
  fun inputTranscription(text: String): String = buildJsonObject {
    putJsonObject("serverContent") { putJsonObject("inputTranscription") { put("text", text) } }
  }.toString()

  fun interimInputTranscription(text: String): String = buildJsonObject {
    putJsonObject("serverContent") { putJsonObject("interimInputTranscription") { put("text", text) } }
  }.toString()

  fun interrupted(): String = """{"serverContent":{"interrupted":true}}"""
  fun generationComplete(): String = """{"serverContent":{"generationComplete":true}}"""
  fun turnComplete(): String = """{"serverContent":{"turnComplete":true}}"""

  /** `toolCall.functionCalls[]` con un solo strumento. */
  fun toolCall(id: String, name: String, args: JsonObject = JsonObject(emptyMap())): String = toolCalls(listOf(Triple(id, name, args)))

  fun toolCalls(calls: List<Triple<String, String, JsonObject>>): String = buildJsonObject {
    putJsonObject("toolCall") {
      putJsonArray("functionCalls") {
        calls.forEach { (id, name, args) -> add(buildJsonObject { put("id", id); put("name", name); put("args", args) }) }
      }
    }
  }.toString()

  fun toolCallCancellation(vararg ids: String): String = buildJsonObject {
    putJsonObject("toolCallCancellation") { put("ids", buildJsonArray { ids.forEach { add(JsonPrimitive(it)) } }) }
  }.toString()

  /** `goAway.timeLeft`, una durata come «5s». */
  fun goAway(timeLeftMillis: Long): String = buildJsonObject { putJsonObject("goAway") { put("timeLeft", seconds(timeLeftMillis)) } }.toString()

  fun resumption(handle: String, resumable: Boolean = true): String = buildJsonObject {
    putJsonObject("sessionResumptionUpdate") {
      put("newHandle", if (resumable) handle else "")
      put("resumable", resumable)
    }
  }.toString()

  /**
   * `usageMetadata` coi dettagli per tipo (`promptTokensDetails`, `responseTokensDetails`: `modality` e `tokenCount`). Nel
   * riferimento sta accanto agli altri campi del messaggio; qui da solo.
   */
  fun usage(audioIn: Long = 0, textIn: Long = 0, audioOut: Long = 0, textOut: Long = 0, thoughts: Long? = null): String = buildJsonObject {
    putJsonObject("usageMetadata") {
      put("promptTokenCount", audioIn + textIn)
      put("responseTokenCount", audioOut + textOut)
      put("totalTokenCount", audioIn + textIn + audioOut + textOut + (thoughts ?: 0))
      thoughts?.let { put("thoughtsTokenCount", it) }
      putJsonArray("promptTokensDetails") {
        if (audioIn > 0) add(buildJsonObject { put("modality", "AUDIO"); put("tokenCount", audioIn) })
        if (textIn > 0) add(buildJsonObject { put("modality", "TEXT"); put("tokenCount", textIn) })
      }
      putJsonArray("responseTokensDetails") {
        if (audioOut > 0) add(buildJsonObject { put("modality", "AUDIO"); put("tokenCount", audioOut) })
        if (textOut > 0) add(buildJsonObject { put("modality", "TEXT"); put("tokenCount", textOut) })
      }
    }
  }.toString()

  /** Solo i totali, senza i dettagli per tipo. */
  fun usageTotalsOnly(total: Long): String = """{"usageMetadata":{"totalTokenCount":$total}}"""

  fun voiceActivityEnd(): String = """{"voiceActivity":{"type":"ACTIVITY_END"}}"""

  private fun seconds(millis: Long): String = "${millis / 1000}.${(millis % 1000).toString().padStart(3, '0')}s"
}

/** Audio di prova, sempre PCM 16 bit little-endian mono. */
object LivePcmSamples {
  /** Un tono di [hz] Hz lungo [millis] ms alla frequenza [rate], ampiezza 0–1. */
  fun tone(hz: Double, millis: Long, rate: Int, amplitude: Double = 0.5): ByteArray {
    val n = (rate * millis / 1000).toInt()
    val out = ByteArray(n * 2)
    for (i in 0 until n) {
      val v = (amplitude * 32767 * sin(2 * PI * hz * i / rate)).roundToInt()
      out[2 * i] = v.toByte()
      out[2 * i + 1] = (v shr 8).toByte()
    }
    return out
  }

  fun silence(millis: Long, rate: Int): ByteArray = ByteArray((rate * millis / 1000).toInt() * 2)

  fun toShorts(pcm: ByteArray): ShortArray = ShortArray(pcm.size / 2) {
    ((pcm[2 * it].toInt() and 0xFF) or (pcm[2 * it + 1].toInt() shl 8)).toShort()
  }
}
