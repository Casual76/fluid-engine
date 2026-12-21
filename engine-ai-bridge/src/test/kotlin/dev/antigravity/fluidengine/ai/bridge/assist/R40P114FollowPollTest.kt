@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40 · P-114 · `AiAssistClient.follow` tollera una singola lettura `assist_poll` fallita in modo transitorio
 * (stesso `assist_ask`, stesso `requestId`, stesso limite), e quando chiude localmente per errore di trasporto
 * imposta `endedHere = true` così annulla il lavoro sull'ospite prima di chiudere il collegamento.
 */
class R40P114FollowPollTest {

  private val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  private class SimulatedConnector(
    private val host: AiAssistHost?,
    private val caller: AiAssistCaller = Apps.school,
  ) : AiAssistConnector {
    val methods = ArrayList<String>()
    val pollIds = ArrayList<String>()
    val cancelIds = ArrayList<String>()
    var failPolls: (Int) -> AiAssistReply? = { null }
    var dropBatches: Set<Int> = emptySet()
    var onHostDiedCallback: (() -> Unit)? = null
    var opened = 0
    var closed = 0
    private var pollCount = 0

    override fun open(host: AiAssistHostInfo): AiAssistConnection {
      opened++
      return object : AiAssistConnection {
        var batches = 0

        override fun call(
          method: String,
          json: JsonObject,
          onBatch: ((String) -> Unit)?,
          onHostDied: (() -> Unit)?,
        ): AiAssistReply {
          methods += method
          if (method == AiAssistProtocol.METHOD_ASK && onHostDied != null) onHostDiedCallback = onHostDied
          if (method == AiAssistProtocol.METHOD_POLL) {
            pollCount++
            AiAssistProtocol.requestIdOf(json)?.let { pollIds += it }
            failPolls(pollCount)?.let { return it }
          }
          if (method == AiAssistProtocol.METHOD_CANCEL) {
            AiAssistProtocol.requestIdOf(json)?.let { cancelIds += it }
          }
          val h = this@SimulatedConnector.host
          val response = when (method) {
            AiAssistProtocol.METHOD_NEGOTIATE -> h?.negotiate(json) ?: AiAssistProtocol.negotiate(json)
            AiAssistProtocol.METHOD_SCOPE -> h?.scope(caller, json)
            AiAssistProtocol.METHOD_ASK -> if (h == null) AiAssistProtocol.askResponse("muta-1") else {
              val listener = onBatch?.let { send ->
                AiAssistListener { batch ->
                  val idx = batches++
                  if (idx !in dropBatches) send(batch)
                  true
                }
              }
              h.ask(caller, json, listener).response
            }
            AiAssistProtocol.METHOD_POLL -> h?.poll(caller, json) ?: AiAssistProtocol.pollResponse(emptyList(), false)
            AiAssistProtocol.METHOD_CANCEL -> h?.cancel(caller, json) ?: AiAssistProtocol.cancelResponse(false)
            else -> BridgeProtocol.errorResponse("metodo sconosciuto: $method")
          }
          return AiAssistReply.Ok(response)
        }

        override fun close() { closed++ }
      }
    }
  }

  private fun TestScope.client(
    connector: AiAssistConnector,
    config: AiAssistClientConfig = AiAssistClientConfig(),
  ) = AiAssistClient(
    config = config,
    locate = { AiAssistClient.Located.Found(info) },
    connector = connector,
    io = StandardTestDispatcher(testScheduler),
    clock = { testScheduler.currentTime },
  )

  @Test fun `singolo errore transitorio su assist_poll con 10 letture arriva alla risposta con stesso ask, ID e limite`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      repeat(10) { i ->
        delay(55)
        sink.text("p$i ")
      }
    })
    val connector = SimulatedConnector(host).apply {
      failPolls = { n -> if (n == 4) AiAssistReply.Failed else null }
    }
    val states = client(connector, AiAssistClientConfig(pollIntervalMillis = 50L))
      .ask(AiAssistRequest(AiAssistTask.answer("dimmi"), timeoutMillis = 5_000L, language = "it"))
      .toList()
    val last = states.last()

    assertTrue("deve finire con successo: ${last.error}", last.done)
    assertNull(last.error)
    assertEquals((0 until 10).joinToString("") { "p$it " }, last.text)
    assertEquals("un solo assist_ask", 1, connector.methods.count { it == AiAssistProtocol.METHOD_ASK })
    assertTrue("almeno 10 letture poll: ${connector.pollIds.size}", connector.pollIds.size >= 10)
    assertEquals("stesso requestId su tutte le letture", 1, connector.pollIds.toSet().size)
    assertTrue("nessun assist_cancel su domanda riuscita", connector.cancelIds.isEmpty())
    assertEquals(connector.opened, connector.closed)
  }

  @Test fun `stesso limite di tempo resta invariato dopo un singolo errore transitorio`() = runTest {
    val connector = SimulatedConnector(null).apply {
      failPolls = { n -> if (n == 2) AiAssistReply.Failed else null }
    }
    val started = testScheduler.currentTime
    val last = client(connector, AiAssistClientConfig(pollIntervalMillis = 500L, graceMillis = 5_000L))
      .run(AiAssistRequest(AiAssistTask.answer("silenzio"), timeoutMillis = 3_000L, language = "it"))

    assertEquals(AiAssistError.Timeout, last.error?.code)
    assertEquals("il limite resta esattamente timeout + grazia", 3_000L + 5_000L, testScheduler.currentTime - started)
    assertEquals(1, connector.methods.count { it == AiAssistProtocol.METHOD_ASK })
    assertEquals(1, connector.cancelIds.size)
    assertEquals(connector.opened, connector.closed)
  }

  @Test fun `errori ripetuti su assist_poll chiudono localmente con Interrupted e annullano il lavoro sull ospite`() = runTest {
    val executor = ScriptedExecutor { _, _ -> awaitCancellation() }
    val host = host(executor)
    val connector = SimulatedConnector(host).apply {
      failPolls = { n -> if (n >= 2) AiAssistReply.Failed else null }
    }
    val last = client(connector, AiAssistClientConfig(pollIntervalMillis = 50L))
      .run(AiAssistRequest(AiAssistTask.answer("lungo"), timeoutMillis = 10_000L, language = "it"))

    assertEquals(AiAssistError.Interrupted, last.error?.code)
    assertEquals("deve annullare il lavoro prima di chiudere il collegamento", 1, connector.cancelIds.size)
    assertEquals("stesso id annullato", connector.pollIds.first(), connector.cancelIds.single())
    assertEquals("l'esecutore deve essere fermato", 1, executor.cancelled)
    assertEquals(0, host.inFlight(Apps.School))
    assertEquals(connector.opened, connector.closed)
  }

  @Test fun `abbandono dopo un errore transitorio annulla il lavoro sull ospite`() = runTest {
    val executor = ScriptedExecutor { _, sink ->
      repeat(100) { i -> delay(50); sink.text("w$i ") }
    }
    val host = host(executor)
    val connector = SimulatedConnector(host).apply {
      failPolls = { n -> if (n == 2) AiAssistReply.Failed else null }
    }
    val job = launch {
      client(connector, AiAssistClientConfig(pollIntervalMillis = 50L))
        .ask(AiAssistRequest(AiAssistTask.answer("abbandona"), language = "it"))
        .collect { }
    }
    advanceTimeBy(120)
    job.cancel()
    advanceUntilIdle()

    assertEquals(1, connector.cancelIds.size)
    assertEquals(1, executor.cancelled)
    assertEquals(0, host.inFlight(Apps.School))
    assertEquals(connector.opened, connector.closed)
  }

  @Test fun `morte del servizio in modalita polling chiude subito con Interrupted e annulla`() = runTest {
    val executor = ScriptedExecutor { _, _ -> awaitCancellation() }
    val host = host(executor)
    val connector = SimulatedConnector(host)
    val states = ArrayList<AiAssistProgress>()
    val started = testScheduler.currentTime
    val job = launch {
      client(connector, AiAssistClientConfig(pollIntervalMillis = 2_000L))
        .ask(AiAssistRequest(AiAssistTask.answer("muore"), timeoutMillis = 20_000L, language = "it"))
        .collect { states += it }
    }
    advanceTimeBy(300)
    connector.onHostDiedCallback!!.invoke()
    advanceUntilIdle()
    job.join()

    assertEquals(AiAssistError.Interrupted, states.last().error?.code)
    assertTrue("deve chiudere subito alla morte, non aspettare 3 poll: ${testScheduler.currentTime - started}", testScheduler.currentTime - started < 1_000L)
    assertEquals(1, connector.cancelIds.size)
    assertEquals(connector.opened, connector.closed)
  }

  @Test fun `singolo errore transitorio durante conferma in corso non interrompe ne consuma il limite di lavoro`() = runTest {
    for (pollInterval in listOf(0L, 1_000L)) {
      val host = host(ScriptedExecutor { _, sink ->
        delay(500)
        sink.duringConfirmation { delay(10_000) }
        delay(500)
        sink.text("Confermata. ")
      })
      val connector = SimulatedConnector(host).apply {
        failPolls = { n -> if (n == 2) AiAssistReply.Failed else null }
      }
      val states = client(connector, AiAssistClientConfig(pollIntervalMillis = pollInterval, graceMillis = 5_000L))
        .ask(AiAssistRequest(AiAssistTask.answer("archivia"), timeoutMillis = 3_000L, language = "it"))
        .toList()
      val last = states.last()

      assertTrue("pollInterval=$pollInterval: attesa risposta completata, invece ${last.error}", last.done)
      assertEquals("Confermata. ", last.text)
      assertTrue("deve aver visto awaitingConfirmation", states.any { it.awaitingConfirmation })
      assertFalse(last.awaitingConfirmation)
      assertEquals(1, connector.methods.count { it == AiAssistProtocol.METHOD_ASK })
      assertTrue(connector.cancelIds.isEmpty())
      assertEquals(connector.opened, connector.closed)
    }
  }

  @Test fun `singolo errore transitorio su recupero buco in modalita callback recupera comunque la risposta`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      repeat(12) { i -> delay(60); sink.text("b$i ") }
    })
    val connector = SimulatedConnector(host).apply {
      dropBatches = setOf(2)
      failPolls = { n -> if (n == 1) AiAssistReply.Failed else null }
    }
    val last = client(connector, AiAssistClientConfig(pollIntervalMillis = 0L))
      .run(AiAssistRequest(AiAssistTask.answer("buco"), timeoutMillis = 10_000L, language = "it"))

    assertTrue("attesa risposta completa dopo errore transitorio sul buco: ${last.error}", last.done)
    assertEquals((0 until 12).joinToString("") { "b$it " }, last.text)
    assertEquals(1, connector.methods.count { it == AiAssistProtocol.METHOD_ASK })
    assertTrue("almeno due poll (uno fallito, uno riuscito)", connector.pollIds.size >= 2)
    assertTrue(connector.cancelIds.isEmpty())
  }

  @Test fun `modalita callback azzera pollFailures all arrivo di batch sani anche dopo 3 errori Idle isolati`() = runTest {
    val host = host(ScriptedExecutor { _, sink ->
      for (part in listOf("uno ", "due ", "tre ", "quattro ")) {
        delay(IdlePollMillis + 500L)
        sink.text(part)
      }
    })
    val connector = SimulatedConnector(host).apply {
      failPolls = { AiAssistReply.Failed }
    }
    val states = client(connector, AiAssistClientConfig(pollIntervalMillis = 0L))
      .ask(AiAssistRequest(AiAssistTask.answer("lento"), timeoutMillis = 30_000L, language = "it"))
      .toList()
    val last = states.last()

    assertTrue("attesa risposta completa dopo 4 errori Idle isolati separati da batch sani: ${last.error}", last.done)
    assertNull(last.error)
    assertEquals("uno due tre quattro ", last.text)
    assertTrue("devono essere arrivati batch intermedi sani sul callback", states.count { it.text.isNotEmpty() && !it.done } >= 3)
    assertTrue("almeno 3 poll Idle falliti e tollerati: ${connector.pollIds.size}", connector.pollIds.size >= 3)
    assertTrue("nessun assist_cancel", connector.cancelIds.isEmpty())
    assertEquals(connector.opened, connector.closed)
  }
}
