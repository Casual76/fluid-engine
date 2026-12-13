package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.provider.Message
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** P-65a § 9.1 prova 1: il primo messaggio, e la chiave che non compare mai fuori dall'intestazione. */
class P65aSetupTest {
  private val meteo = ToolSpec(
    "meteo", "Il meteo di oggi",
    buildJsonObject {
      put("type", "object")
      put("additionalProperties", false)
      putJsonObject("properties") { putJsonObject("citta") { put("type", "string"); put("default", "Firenze") } }
    },
  )
  private val promemoria = ToolSpec("crea_promemoria", "Crea un promemoria", buildJsonObject { put("type", "object") })

  @Test
  fun `il setup porta modello, prompt, strumenti con behavior, VAD, trascrizioni, compressione e ripresa`() = runTest {
    val h = LiveHarness(this)
    val context = listOf(Message.User("Che tempo fa?"), Message.Assistant("Sole su Firenze."), Message.System("non va mandato"))
    val opened = h.open(h.config(tools = listOf(meteo, promemoria), asyncTools = setOf("crea_promemoria"), context = context))
    val setup = opened.setup["setup"]!!.jsonObject

    assertEquals("models/gemini-4-live", setup["model"]!!.jsonPrimitive.content)
    val generation = setup["generationConfig"]!!.jsonObject
    assertEquals(listOf("AUDIO"), generation["responseModalities"]!!.jsonArray.map { it.jsonPrimitive.content })
    assertEquals("it-IT", generation["speechConfig"]!!.jsonObject["languageCode"]!!.jsonPrimitive.content)
    assertEquals(
      "Sei Aria. Rispondi in italiano.",
      setup["systemInstruction"]!!.jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content,
    )

    val declarations = setup["tools"]!!.jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray.map { it.jsonObject }
    assertEquals(listOf("meteo", "crea_promemoria"), declarations.map { it["name"]!!.jsonPrimitive.content })
    assertEquals("BLOCKING", declarations[0]["behavior"]!!.jsonPrimitive.content)
    assertEquals("NON_BLOCKING", declarations[1]["behavior"]!!.jsonPrimitive.content)
    // Lo schema passa dal filtro di GeminiSchema: Gemini risponde 400 ad additionalProperties e default.
    val params = declarations[0]["parameters"]!!.jsonObject
    assertFalse("additionalProperties" in params)
    assertFalse("default" in params["properties"]!!.jsonObject["citta"]!!.jsonObject)

    val vad = setup["realtimeInputConfig"]!!.jsonObject
    assertEquals("START_OF_ACTIVITY_INTERRUPTS", vad["activityHandling"]!!.jsonPrimitive.content)
    val auto = vad["automaticActivityDetection"]!!.jsonObject
    assertEquals("START_SENSITIVITY_HIGH", auto["startOfSpeechSensitivity"]!!.jsonPrimitive.content)
    assertEquals(700, auto["silenceDurationMs"]!!.jsonPrimitive.content.toInt())
    assertEquals(300, auto["prefixPaddingMs"]!!.jsonPrimitive.content.toInt())

    assertEquals(JsonObject(emptyMap()), setup["sessionResumption"]) // sessione nuova: nessuna maniglia
    assertTrue(setup["contextWindowCompression"]!!.jsonObject.containsKey("slidingWindow"))
    assertTrue(setup.containsKey("inputAudioTranscription"))
    assertEquals(JsonObject(emptyMap()), setup["outputAudioTranscription"]) // wordTimestamp solo se chiesto

    // La chat da cui si parte arriva dopo setupComplete, senza far rispondere il modello.
    val client = opened.connection.sentJson().mapNotNull { it["clientContent"] as? JsonObject }
    assertEquals(1, client.size)
    assertEquals(false, client[0]["turnComplete"]!!.jsonPrimitive.content.toBoolean())
    assertEquals(listOf("user", "model"), client[0]["turns"]!!.jsonArray.map { it.jsonObject["role"]!!.jsonPrimitive.content })

    assertEquals(LiveState.Listening, opened.session.state.value)
    opened.session.close()
  }

  @Test
  fun `la chiave sta solo nell'intestazione, mai nell'indirizzo, nei registri o nei toString`() = runTest {
    val h = LiveHarness(this)
    val provider = h.provider()
    val audio = h.audio()
    val opened = h.open(h.config(tools = listOf(meteo)), audio)
    val connection = opened.connection
    assertEquals(GeminiLiveProtocol.URL, connection.url)
    assertEquals(FAKE_KEY, connection.headers["x-goog-api-key"])
    assertFalse(connection.url.contains("key="))

    // Un servizio che ripete la chiave nel motivo della chiusura (succede): non arriva ai registri ne' agli eventi.
    audio.push(dev.antigravity.fluidengine.ai.live.PcmFrame(ByteArray(640), 16_000))
    connection.socket.serverSend(GeminiLiveMessages.inputTranscription("ciao"))
    runCurrent()
    connection.socket.serverClose(1008, "API key not valid: $FAKE_KEY")
    runCurrent()
    val summary = opened.session.close()

    val visible = buildList {
      addAll(h.logs)
      addAll(h.transport.connections.map { it.url })
      addAll(connection.socket.sent) // tutto quello che e' andato al servizio, setup compreso
      add(provider.toString())
      add(opened.session.toString())
      add(h.options.toString())
      add(LiveKey(FAKE_KEY).toString())
      add(h.config().toString())
      add(summary.toString())
      addAll(h.events.map { it.toString() })
      h.events.filterIsInstance<LiveEvent.Failed>().forEach { add(it.error.message.orEmpty()); add(it.error.providerMessage.orEmpty()) }
    }
    visible.forEach { assertFalse("la chiave compare in: ${it.take(80)}", it.contains(FAKE_KEY) || it.contains("AIzaSyFAKE")) }
    assertTrue(h.events.any { it is LiveEvent.Failed && it.error is dev.antigravity.fluidengine.ai.net.AiError.Unauthorized })
  }

  @Test
  fun `il toString della configurazione e degli eventi non porta il testo`() {
    val config = LiveSessionConfig(models = listOf("gemini-4-live"), systemInstruction = "SEGRETO del prompt")
    assertFalse(config.toString().contains("SEGRETO"))
    assertFalse(LiveEvent.Heard("u1", "SEGRETO detto", true).toString().contains("SEGRETO"))
    assertFalse(LiveEvent.Said("a1", "SEGRETO detto", true).toString().contains("SEGRETO"))
    assertFalse(LiveTurn("a1", LiveWho.Assistant, "SEGRETO", false, 0).toString().contains("SEGRETO"))
    val call = LiveToolCall("c1", "meteo", buildJsonObject { put("citta", "SEGRETO") }, dev.antigravity.fluidengine.ai.tools.ToolExecution("op"))
    assertFalse(call.toString().contains("SEGRETO"))
  }
}
