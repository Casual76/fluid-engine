package dev.antigravity.fluidengine.ai.live

import dev.antigravity.fluidengine.ai.live.testing.GeminiLiveMessages
import dev.antigravity.fluidengine.ai.live.testing.LivePcmSamples
import dev.antigravity.fluidengine.ai.orchestrator.AiConfirmationGate
import dev.antigravity.fluidengine.ai.provider.ToolSpec
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import java.util.Collections
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P-65a § 9.1 prova 4: gli strumenti per id, la conferma col tocco, la cancellazione, il rifiuto. */
class P65aToolsTest {
  private val specs = listOf(
    ToolSpec("meteo", "Il meteo", buildJsonObject { put("type", "object") }),
    ToolSpec("cancella_promemoria", "Cancella un promemoria", buildJsonObject { put("type", "object") }),
    ToolSpec("lento", "Ci mette tanto", buildJsonObject { put("type", "object") }),
    ToolSpec("salva_nota", "Salva una nota", buildJsonObject { put("type", "object") }),
  )

  private fun LiveHarness.Opened.responses(): List<JsonObject> = connection.sentJson().flatMap { m ->
    (m["toolResponse"] as? JsonObject)?.get("functionResponses")?.jsonArray.orEmpty().map { it.jsonObject }
  }

  private fun LiveHarness.Opened.clientTexts(): List<JsonObject> = connection.sentJson().mapNotNull { it["clientContent"] as? JsonObject }

  @Test
  fun `toolCall arriva all'app e la risposta torna con lo stesso id`() = runTest {
    val h = LiveHarness(this)
    val calls = Collections.synchronizedList(mutableListOf<LiveToolCall>())
    val opened = h.open(h.config(tools = specs, asyncTools = setOf("salva_nota")), tools = { call ->
      calls += call
      LiveToolReply.Done(ToolOutput(if (call.name == "meteo") "sole, 14 gradi" else "salvata"))
    })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("fc-7", "meteo", buildJsonObject { put("citta", "Firenze") }))
    runCurrent()
    assertEquals(listOf("fc-7"), calls.map { it.callId })
    assertEquals("Firenze", calls[0].args["citta"]!!.jsonPrimitive.content)
    assertTrue(calls[0].execution.operationId.endsWith("fc-7"))
    val response = opened.responses().single()
    assertEquals("fc-7", response["id"]!!.jsonPrimitive.content)
    assertEquals("meteo", response["name"]!!.jsonPrimitive.content)
    assertEquals("sole, 14 gradi", response["response"]!!.jsonObject["output"]!!.jsonPrimitive.content)
    assertNull(response["response"]!!.jsonObject["scheduling"]) // sincrono: niente scheduling
    assertEquals(listOf(LiveEvent.ToolStarted("fc-7", "meteo")), h.events.filterIsInstance<LiveEvent.ToolStarted>())

    // Uno strumento asincrono riceve la risposta con WHEN_IDLE: Aria la dice quando ha finito.
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("fc-8", "salva_nota"))
    runCurrent()
    assertEquals("WHEN_IDLE", opened.responses().last()["response"]!!.jsonObject["scheduling"]!!.jsonPrimitive.content)
    assertEquals(LiveState.Thinking, opened.session.state.value)
    opened.session.close()
  }

  @Test
  fun `AwaitingTap risponde subito «in attesa» e manda l'esito vero dopo il tocco, quando Aria ha finito di parlare`() = runTest {
    val h = LiveHarness(this)
    val gate = AiConfirmationGate()
    val done = Collections.synchronizedList(mutableListOf<String>())
    val opened = h.open(h.config(tools = specs), tools = { call ->
      LiveTools.awaitingTap(gate, ConfirmationText("Cancello «dentista»?"), backgroundScope) {
        done += call.callId
        ToolOutput("cancellato il promemoria «dentista»")
      }
    })
    val socket = opened.connection.socket
    socket.serverSend(GeminiLiveMessages.toolCall("fc-1", "cancella_promemoria"))
    runCurrent()
    val pending = opened.responses().single()
    assertEquals("fc-1", pending["id"]!!.jsonPrimitive.content)
    assertEquals("in_attesa_di_conferma", pending["response"]!!.jsonObject["stato"]!!.jsonPrimitive.content)
    assertEquals("Cancello «dentista»?", gate.current.value!!.title)
    assertTrue(done.isEmpty()) // un «sì» a voce non c'e' modo di farlo valere: decide il tocco

    // Aria sta dicendo «te l'ho messo sullo schermo»: il tocco arriva mentre parla.
    socket.serverSend(GeminiLiveMessages.outputTranscription("Te l'ho messo sullo schermo, tocca Conferma"))
    socket.serverSend(GeminiLiveMessages.audio(LivePcmSamples.tone(440.0, 100, 24_000)))
    runCurrent()
    gate.resolve(gate.current.value!!.id, confirmed = true)
    runCurrent()
    assertEquals(listOf("fc-1"), done)
    assertTrue(opened.clientTexts().none { it["turnComplete"]!!.jsonPrimitive.content == "true" }) // non la interrompe

    socket.serverSend(GeminiLiveMessages.turnComplete())
    runCurrent()
    val outcome = opened.clientTexts().single { it["turnComplete"]!!.jsonPrimitive.content == "true" }
    val text = outcome["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
    assertTrue(text, text.contains("fc-1") && text.contains("cancellato il promemoria"))
    assertEquals(1, opened.responses().size) // l'id ha una sola toolResponse
    opened.session.close()
  }

  @Test
  fun `senza tocco entro il tempo il modello sa che non e' stato fatto`() = runTest {
    val h = LiveHarness(this)
    val gate = AiConfirmationGate(timeoutMillis = 60_000)
    val opened = h.open(h.config(tools = specs), tools = {
      LiveTools.awaitingTap(gate, ConfirmationText("Cancello?"), backgroundScope) { ToolOutput("cancellato") }
    })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("fc-1", "cancella_promemoria"))
    runCurrent()
    advanceTimeBy(60_001)
    runCurrent()
    val text = opened.clientTexts().last()["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
    assertTrue(text, text.contains("non fatto") && !text.contains("cancellato"))
    opened.session.close()
  }

  @Test
  fun `toolCallCancellation prima della partenza ferma lo strumento, dopo dice che e' gia' partito`() = runTest {
    val h = LiveHarness(this)
    val started = Collections.synchronizedList(mutableListOf<String>())
    val release = CompletableDeferred<Unit>()
    val opened = h.open(h.config(tools = specs), tools = { call ->
      started += call.callId
      if (call.name == "lento") awaitCancellation()
      release.await()
      LiveToolReply.Done(ToolOutput("fatto"))
    })
    val socket = opened.connection.socket
    // Due chiamate nello stesso giro: si eseguono in ordine, la seconda aspetta la prima.
    socket.serverSend(
      GeminiLiveMessages.toolCalls(listOf(Triple("c1", "lento", JsonObject(emptyMap())), Triple("c2", "salva_nota", JsonObject(emptyMap())))),
    )
    runCurrent()
    assertEquals(listOf("c1"), started)
    assertEquals(LiveState.UsingTools(listOf("lento", "salva_nota")), opened.session.state.value)

    socket.serverSend(GeminiLiveMessages.toolCallCancellation("c2"))
    runCurrent()
    socket.serverSend(GeminiLiveMessages.toolCallCancellation("c1"))
    runCurrent()
    release.complete(Unit)
    runCurrent()

    assertEquals(listOf("c1"), started) // c2 non e' mai partito
    assertEquals(
      listOf(LiveEvent.ToolCancelled("c2", alreadyRan = false), LiveEvent.ToolCancelled("c1", alreadyRan = true)),
      h.events.filterIsInstance<LiveEvent.ToolCancelled>(),
    )
    assertTrue(opened.responses().isEmpty()) // nessuna risposta per chiamate annullate
    assertFalse(opened.session.state.value is LiveState.UsingTools)
    opened.session.close()
  }

  @Test
  fun `Refused arriva al modello come errore con la frase dell'app`() = runTest {
    val h = LiveHarness(this)
    val opened = h.open(h.config(tools = specs), tools = { LiveToolReply.Refused("il telefono e' bloccato: chiedi di sbloccarlo") })
    opened.connection.socket.serverSend(GeminiLiveMessages.toolCall("c9", "salva_nota"))
    runCurrent()
    val response = opened.responses().single()
    assertEquals("c9", response["id"]!!.jsonPrimitive.content)
    assertEquals("il telefono e' bloccato: chiedi di sbloccarlo", response["response"]!!.jsonObject["error"]!!.jsonPrimitive.content)
    opened.session.close()
  }
}
