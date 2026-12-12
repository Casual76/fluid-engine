package dev.antigravity.fluidengine.ai.provider

import dev.antigravity.fluidengine.ai.keys.*
import dev.antigravity.fluidengine.ai.net.AiError
import dev.antigravity.fluidengine.ai.net.TinyHttpServer
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Tutti i listini, gli errori e il credito sono sintetici. Nessuna richiesta esce dal loopback. */
class R38P8PublicationTest {
  @get:Rule val folder = TemporaryFolder()
  private val id = ProviderId.OPENROUTER
  private val start = 1_000_000_000L
  private val model = "openai/whisper-1"
  private val audio = "/api/v1/audio/transcriptions"
  private val models = "/api/v1/models"
  private val voice = """{"data":[{"id":"$model","supported_parameters":{"response_format":{"values":["json"]}}}]}"""
  private fun general(price: Double) = """{"data":[{"id":"chat","supported_parameters":["tools"],
    "architecture":{"output_modalities":["text"]}},{"id":"$model","architecture":{"output_modalities":["transcription"]},
    "pricing":{"audio":"$price"}}]}"""

  private class Gate {
    val reached = CompletableDeferred<Unit>()
    val release = CountDownLatch(1)
    fun pause() {
      reached.complete(Unit)
      check(release.await(8, TimeUnit.SECONDS))
    }
    suspend fun waitUntilPaused() = withTimeout(5000) { reached.await() }
  }

  private class Reply(
    val price: Double = 0.0, val main: Int = 200, val speech: Int = 200, val credit: Int = 1,
    val gate: Gate? = null, val cancelBeforeGet: Boolean = false, val holdMain: Boolean = false,
  )

  private inner class Fixture(val server: TinyHttpServer) {
    val directory = folder.newFolder()
    val current = AtomicReference(Reply())
    val mainGets = AtomicInteger()
    val speechGets = AtomicInteger()
    val opens = AtomicInteger()
    val posts = AtomicInteger()
    val file = folder.newFile().apply { writeBytes(byteArrayOf(1)) }
    @Volatile var now = start
    val http = server.localHttp {
      // P-73: il catalogo generale si legge con le modalita' (OpenRouterProvider.MODELS_PATH); le immagini hanno la loro query.
      if (it.path == models && it.query == "output_modalities=text,transcription") mainGets.incrementAndGet()
      if (it.path == audio) opens.incrementAndGet()
    }
    val c = R38Clients(directory, http)
    init {
      server.handle(models) { _, r ->
        val plan = current.get()
        if (plan.main != 200 || plan.holdMain) plan.gate?.pause()
        r.reply(plan.main, general(plan.price), mapOf("Retry-After" to "120"))
      }
      server.handle("$audio/models") { _, r ->
        speechGets.incrementAndGet()
        r.reply(current.get().speech, voice, mapOf("Retry-After" to "300"))
      }
      server.handle("/api/v1/key") { _, r ->
        val plan = current.get()
        plan.gate?.pause()
        r.reply(200, """{"data":{"usage":${plan.credit}}}""")
      }
      server.handle(audio) { _, r -> posts.incrementAndGet(); r.reply(200, """{"text":"ok"}""") }
    }

    fun factory(store: ModelCatalogStore?, decorated: Boolean = false) =
      ProviderFactory(http, c.keys, c.settings, "", "", store, decorate = { client ->
        val plan = current.get()
        if (plan.cancelBeforeGet) plan.gate!!.pause()
        if (decorated) object : ChatProvider by client {} else client
      }, clock = { now })

    fun verifier(store: ModelCatalogStore = c.catalogs, connected: Boolean = true, decorated: Boolean = false) =
      AiKeyVerifier(c.keys, c.settings, factory(if (connected) store else null, decorated), store) { now }

    fun reopen(): ModelCatalogStore {
      val copy = folder.newFolder()
      val name = "models-openrouter.json"
      File(directory, name).copyTo(File(copy, name))
      return ModelCatalogStore(copy)
    }

    suspend fun send(client: ChatProvider) =
      client.transcribe(file, "audio/wav", TranscribeOptions(model, "it", null, longJob = true))

    suspend fun checkBlocked(old: ChatProvider, expected: ModelCatalogue) {
      val copy = reopen()
      assertEquals(expected, copy.load(id))
      assertEquals(expected, c.catalogs.load(id))
      assertTrue(c.settings.current().modelStyle.freeOnly)
      for (store in listOf(ModelCatalogStore(directory), copy)) {
        val selected = factory(store).ordered(ProviderFactory.Kind.STT)
        selected.singleOrNull()?.let { send(it.provider) }
        assertEquals(0, posts.get())
        assertTrue(selected.isEmpty())
      }
      assertTrue(runCatching { send(old) }.exceptionOrNull() is ProviderAdmissionDenied)
      assertEquals(0, opens.get())
    }

    suspend fun recover(store: ModelCatalogStore, whenDue: Long) {
      val v = verifier(store, connected = false)
      current.set(Reply())
      now = whenDue
      val recovered = v.refreshIfStale(id, true)!!
      assertTrue(recovered.stt.single().free)
      assertNull(recovered.sttRetryAtMillis)
      val actual = factory(store).ordered(ProviderFactory.Kind.STT).single()
      assertEquals("ok", send(actual.provider).text)
      assertEquals(1, opens.get())
      assertEquals(1, posts.get())
    }
  }

  private suspend fun fixture(block: suspend Fixture.() -> Unit) {
    TinyHttpServer().use { server ->
      val f = Fixture(server)
      f.c.use {
        it.ready(id, AiKeyBilling.Unknown, true)
        f.block()
      }
    }
  }

  @Test fun failedGetCannotEraseOnlyPaidPrice() = two(200, false, false)
  @Test fun cancellationCannotEraseOnlyPaidPrice() = two(200, false, true)
  @Test fun failedGetCannotEraseVoiceDelay() = two(429, false, false)
  @Test fun cancellationCannotEraseVoiceDelay() = two(503, false, true)
  @Test fun failedGetCannotEraseMainDelay() = two(503, true, false)
  @Test fun cancellationCannotEraseMainDelay() = two(429, true, true)

  private fun two(code: Int, main: Boolean, cancel: Boolean) = runBlocking {
    for (force in listOf(false, true)) for (aFirst in listOf(false, true)) fixture {
      val v = verifier()
      val free = v.refreshIfStale(id, true)!!
      assertTrue(free.stt.single().free)
      val original = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      if (!force) now += AiKeyVerifier.DAY_MILLIS + 1
      val aGate = Gate()
      val bGate = Gate()
      current.set(Reply(0.02, if (main) code else 200, if (main) 200 else code, 2, aGate))
      val a = async(Dispatchers.IO) { v.refreshIfStale(id, force) }
      val effective = try {
        aGate.waitUntilPaused()
        val second = if (force) verifier(ModelCatalogStore(File(directory, "."))) else v
        val before = mainGets.get()
        current.set(Reply(main = 500, gate = bGate, cancelBeforeGet = cancel))
        val b = async(Dispatchers.IO) { second.refreshIfStale(id, force) }
        bGate.waitUntilPaused()
        if (aFirst) { aGate.release.countDown(); a.await() }
        if (cancel) b.cancel()
        bGate.release.countDown()
        if (cancel) { b.join(); assertTrue(b.isCancelled) }
        else assertEquals(if (aFirst) a.await() else free, b.await())
        assertEquals(before + if (cancel) 0 else 1, mainGets.get())
        aGate.release.countDown()
        a.await()!!
      } finally {
        aGate.release.countDown()
        bGate.release.countDown()
      }
      checkBlocked(original, effective)
      val deadline = now + if (main) 120000 else 300000
      if (code == 200) assertEquals(0.02, effective.stt.single().pricing["audio"])
      else {
        assertEquals(deadline, effective.sttRetryAtMillis)
        val before = if (main) mainGets.get() else speechGets.get()
        now = deadline - 1
        current.set(Reply())
        verifier(reopen()).refreshIfStale(id, true)
        assertEquals(before, if (main) mainGets.get() else speechGets.get())
      }
      assertEquals(if (main) 1.0 else 2.0, v.keyInfo.value[id]?.usageUsd)
      recover(c.catalogs, deadline)
    }
  }

  @Test fun thirdFailedStartCannotSuppressMiddleEvidenceOrReviveFirstPrice() = runBlocking {
    for (aFirst in listOf(true, false)) fixture {
      val v = verifier()
      v.refreshIfStale(id, true)
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val first = Gate()
      val middle = Gate()
      try {
        current.set(Reply(0.0, gate = first))
        val a = async(Dispatchers.IO) { v.refreshIfStale(id, true) }
        first.waitUntilPaused()
        current.set(Reply(0.03, credit = 3, gate = middle))
        val b = async(Dispatchers.IO) { verifier(ModelCatalogStore(directory)).refreshIfStale(id, true) }
        middle.waitUntilPaused()
        current.set(Reply(main = 500))
        v.refreshIfStale(id, true)
        if (aFirst) { first.release.countDown(); a.await() }
        middle.release.countDown()
        val winner = b.await()!!
        first.release.countDown()
        if (!aFirst) assertEquals(winner, a.await())
        checkBlocked(old, winner)
        assertEquals(0.03, winner.stt.single().pricing["audio"])
        assertEquals(3.0, v.keyInfo.value[id]?.usageUsd)
      } finally {
        first.release.countDown()
        middle.release.countDown()
      }
    }
  }

  @Test fun explicitReplacementWinsButOtherServicesAndProfilesDoNotSupersede() = runBlocking {
    for (replace in listOf(false, true)) fixture {
      val verifier = verifier()
      val free = verifier.refreshIfStale(id, true)!!
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val independent = ModelCatalogStore(folder.newFolder())
      val gate = Gate()
      current.set(Reply(if (replace) 0.0 else 0.02, gate = gate))
      val pending = async(Dispatchers.IO) { verifier.refreshIfStale(id, true) }
      val replacement = free.waitForTest()
      try {
        gate.waitUntilPaused()
        independent.save(id, free)
        c.catalogs.save(ProviderId.GROQ, ModelCatalogue(emptyList(), emptyList()))
        if (replace) ModelCatalogStore(File(directory, ".")).save(id, replacement)
      } finally {
        gate.release.countDown()
      }
      val result = pending.await()!!
      checkBlocked(old, result)
      assertEquals(free, independent.load(id))
      if (replace) assertEquals(replacement, result) else assertEquals(0.02, result.stt.single().pricing["audio"])
    }
  }

  private fun ModelCatalogue.waitForTest() = copy(
    stt = stt.map { it.copy(free = false, pricing = emptyMap()) }, sttRetryAtMillis = start + 45000,
  )

  @Test fun cancellationDuringSecondGetCannotEraseMainDelay() = runBlocking {
    for (aFirst in listOf(false, true)) fixture {
      val v = verifier()
      v.refreshIfStale(id, true)
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val first = Gate()
      val second = Gate()
      current.set(Reply(main = 503, gate = first))
      val a = async(Dispatchers.IO) { v.refreshIfStale(id, true) }
      try {
        first.waitUntilPaused()
        current.set(Reply(main = 500, gate = second))
        val b = async(Dispatchers.IO) { v.refreshIfStale(id, true) }
        second.waitUntilPaused()
        if (aFirst) { first.release.countDown(); a.await() }
        b.cancel()
        second.release.countDown()
        b.join()
        assertTrue(b.isCancelled)
      } finally {
        first.release.countDown()
        second.release.countDown()
      }
      val result = a.await()!!
      assertEquals(start + 120000, result.sttRetryAtMillis)
      checkBlocked(old, result)
    }
  }

  @Test fun mainAndSpeechDeadlinesWithOptionalFactoryStore() = runBlocking {
    for (connected in listOf(false, true)) for (verify in listOf(true, false)) fixture {
      val v = verifier()
      current.set(Reply(speech = 429))
      v.refreshIfStale(id, true)
      now += 1000
      current.set(Reply(main = 503))
      val waiting = v.refreshIfStale(id, true)!!
      assertEquals(start + 300000, waiting.sttRetryAtMillis)
      val disk = reopen()
      assertEquals(waiting, disk.load(id))
      val next = verifier(disk, connected, decorated = !verify)
      current.set(Reply())
      now = start + 120999
      assertTrue(next.verify(id) is VerifyResult.Failed)
      next.refreshIfStale(id, true)
      assertEquals(2, mainGets.get())
      now++
      if (verify) assertTrue(next.verify(id) is VerifyResult.Ok) else next.refreshIfStale(id)
      assertEquals(3, mainGets.get())
      assertEquals(1, speechGets.get())
      assertTrue(factory(disk).ordered(ProviderFactory.Kind.STT).isEmpty())
      now = start + 299999
      next.refreshIfStale(id, true)
      assertEquals(1, speechGets.get())
      recover(disk, now + 1)
      assertEquals(2, speechGets.get())
    }
  }

  @Test fun reusedClientRetainsEarlierPaidPriceWhenNewerGetFails() = runBlocking {
    fixture {
      verifier().refreshIfStale(id, true)
      val client = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val gate = Gate()
      val first = AtomicInteger()
      server.handle("$audio/models") { _, r ->
        if (first.incrementAndGet() == 1) gate.pause()
        r.reply(200, voice)
      }
      current.set(Reply(0.02))
      val a = async(Dispatchers.IO) { client.listModels() }
      try {
        gate.waitUntilPaused()
        current.set(Reply(main = 500))
        assertEquals(500, (runCatching { client.listModels() }.exceptionOrNull() as AiError).httpCode)
      } finally {
        gate.release.countDown()
      }
      val result = a.await()
      assertTrue(runCatching { send(client) }.exceptionOrNull() is ProviderAdmissionDenied)
      assertEquals(0, opens.get())
      assertEquals(0.02, result.stt.single().pricing["audio"])
      current.set(Reply())
      assertTrue(client.listModels().stt.single().free)
      send(client)
      assertEquals(1, posts.get())
    }
  }

  private enum class Mode { CHECK, FORCED, DAILY }

  @Test fun verificationThenPrice() = overlap(Reply(0.027, credit = 2))
  @Test fun verificationThenMain429() = overlap(Reply(main = 429))
  @Test fun verificationThenMain503() = overlap(Reply(main = 503))
  @Test fun verificationThenVoice429() = overlap(Reply(speech = 429, credit = 2))
  @Test fun verificationThenVoice503() = overlap(Reply(speech = 503, credit = 2))
  @Test fun paidVerificationThenLegitimateFreePrice() = overlap(Reply(credit = 2), paidFirst = true)

  private fun overlap(result: Reply, paidFirst: Boolean = false) = runBlocking {
    for (mode in Mode.entries) for (aFirst in listOf(true, false)) for (beforeGet in listOf(false, true)) fixture {
      val first = verifier()
      val second = if (beforeGet) verifier(ModelCatalogStore(File(directory, "."))) else first
      val initial = first.refreshIfStale(id, true)!!
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      now += AiKeyVerifier.DAY_MILLIS + 100
      val ga = Gate()
      val gb = Gate()
      val plan = Reply(result.price, result.main, result.speech, result.credit, gb, beforeGet, holdMain = !beforeGet)
      current.set(Reply(if (paidFirst) 0.04 else 0.0, gate = ga))
      val a = async(Dispatchers.IO) { first.verify(id) }
      val bResult = try {
        ga.waitUntilPaused()
        val count = mainGets.get()
        current.set(plan)
        val b = async(Dispatchers.IO) {
          when (mode) {
            Mode.CHECK -> second.verify(id)
            else -> second.refreshIfStale(id, mode == Mode.FORCED)
          }
        }
        gb.waitUntilPaused()
        assertEquals(if (beforeGet) 0 else 1, mainGets.get() - count)
        if (beforeGet) {
          current.set(Reply(main = 500))
          assertEquals(initial, second.refreshIfStale(id, true))
          current.set(plan)
        }
        if (aFirst) {
          ga.release.countDown()
          assertTrue(a.await() is VerifyResult.Ok)
          if (beforeGet) assertEquals(count + 1, mainGets.get()) // solo C
        }
        now += 1000
        gb.release.countDown()
        b.await()
      } finally {
        ga.release.countDown()
        gb.release.countDown()
      }
      if (!aFirst) assertTrue(a.await() is VerifyResult.Failed)
      val currentCat = c.catalogs.load(id)!!
      if (mode == Mode.CHECK) {
        if (result.main == 200) {
          assertTrue(bResult is VerifyResult.Ok)
          assertEquals(currentCat, (bResult as VerifyResult.Ok).catalogue)
        } else assertEquals(result.main, (bResult as VerifyResult.Failed).error?.httpCode)
      } else assertEquals(currentCat, bResult)
      assertEquals(currentCat, reopen().load(id))
      assertEquals(result.credit.toDouble(), first.keyInfo.value[id]?.usageUsd)
      assertEquals(second.keyInfo.value, first.keyInfo.value)
      val expectedDate = if (result.main == 200) now else if (aFirst) now - 1000 else start
      assertEquals(expectedDate, c.settings.current().modelsRefreshedAt[id])
      val deadline = when {
        result.main != 200 -> now + 120000
        result.speech != 200 -> now + 300000
        else -> null
      }
      assertEquals(deadline, currentCat.sttRetryAtMillis)
      assertEquals(if (deadline == null) result.price else null, currentCat.stt.single().pricing["audio"])
      val observers = R38Calls()
      var markers = 0
      val copy = folder.newFolder()
      for (name in listOf("models-openrouter.json", "settings.preferences_pb", "keys.preferences_pb")) {
        File(directory, name).copyTo(File(copy, name))
      }
      withContext(ProviderExecutionContext("task", "piece", observers) + ProviderTransportStart { markers++ }) {
        suspend fun inspect(factory: ProviderFactory) {
          val selected = factory.ordered(ProviderFactory.Kind.STT)
          selected.singleOrNull()?.let { send(it.provider) }
          assertEquals(paidFirst, selected.isNotEmpty())
        }
        inspect(factory(ModelCatalogStore(directory)))
        R38Clients(copy, http).use { other ->
          assertEquals(currentCat, other.catalogs.load(id))
          assertTrue(other.settings.current().modelStyle.freeOnly)
          inspect(other.factory)
        }
        if (paidFirst && !aFirst && mode != Mode.CHECK) assertEquals("ok", send(old).text)
        else assertTrue(runCatching { send(old) }.exceptionOrNull() is ProviderAdmissionDenied)
      }
      // Due fabbriche indipendenti e un controllo separato sul client creato prima di A.
      val n = if (!paidFirst) 0 else if (!aFirst && mode != Mode.CHECK) 3 else 2
      assertEquals(listOf(n, n, n, n, n), listOf(opens.get(), posts.get(), markers, observers.attempts.size, observers.settlements.size))
      assertTrue(observers.settlements.all { it.outcome == ProviderAttemptOutcome.SUCCESS })
      if (deadline != null) {
        val disk = ModelCatalogStore(copy)
        val v = verifier(disk)
        current.set(Reply())
        val counter = if (result.main != 200) mainGets else speechGets
        val before = counter.get()
        now = deadline - 1
        v.refreshIfStale(id, true)
        assertEquals(before, counter.get())
        assertTrue(factory(disk).ordered(ProviderFactory.Kind.STT).isEmpty())
        now++
        v.refreshIfStale(id)
        assertEquals(before + 1, counter.get())
        assertEquals("ok", send(factory(disk).ordered(ProviderFactory.Kind.STT).single().provider).text)
        assertEquals(1, posts.get())
      }
    }
  }

  @Test fun thirdVerificationPublishesBetweenTwoOlderResponses() = runBlocking {
    for (cFirst in listOf(false, true)) fixture {
      val v = verifier()
      v.refreshIfStale(id, true)
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val ga = Gate()
      val gb = Gate()
      current.set(Reply(gate = ga))
      val a = async(Dispatchers.IO) { v.verify(id) }
      try {
        ga.waitUntilPaused()
        current.set(Reply(gate = gb))
        val b = async(Dispatchers.IO) { v.verify(id) }
        gb.waitUntilPaused()
        current.set(Reply(0.04, credit = 3))
        val other = verifier(ModelCatalogStore(directory))
        if (!cFirst) { ga.release.countDown(); assertTrue(a.await() is VerifyResult.Ok) }
        val third = other.verify(id) as VerifyResult.Ok
        gb.release.countDown()
        assertTrue(b.await() is VerifyResult.Failed)
        ga.release.countDown()
        if (cFirst) assertTrue(a.await() is VerifyResult.Failed)
        checkBlocked(old, third.catalogue)
        assertEquals(3.0, v.keyInfo.value[id]?.usageUsd)
      } finally {
        ga.release.countDown()
        gb.release.countDown()
      }
    }
  }

  @Test fun independentVerificationCannotAuthorizeAnObsoleteFreePrice() = runBlocking {
    for (change in listOf("verify", "reinsert", "replace", "revoke")) fixture {
      val v = verifier()
      val free = v.refreshIfStale(id, true)!!
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      val gate = Gate()
      current.set(Reply(0.05, credit = 2, gate = gate))
      val b = async(Dispatchers.IO) { v.refreshIfStale(id, true) }
      try {
        gate.waitUntilPaused()
        if (change == "reinsert" || change == "revoke") c.keys.set(id, null)
        if (change == "reinsert") c.keys.set(id, "fixture")
        if (change == "replace") c.keys.set(id, "fixture-2")
        if (change != "revoke") c.keys.markVerified(id, 1)
      } finally {
        gate.release.countDown()
      }
      b.await()
      assertEquals(1.0, v.keyInfo.value[id]?.usageUsd)
      assertEquals(free, c.catalogs.load(id))
      checkBlocked(old, free)
      if (change != "revoke") recover(c.catalogs, now + 1)
    }
  }

  @Test fun reinsertDuringFirstVerificationDoesNotVerifyTheNewEntry() = runBlocking {
    fixture {
      c.keys.set(id, "fixture")
      val gate = Gate()
      current.set(Reply(gate = gate))
      val v = verifier()
      val pending = async(Dispatchers.IO) { v.verify(id) }
      try {
        gate.waitUntilPaused()
        c.keys.set(id, null)
        c.keys.set(id, "fixture")
      } finally {
        gate.release.countDown()
      }
      assertTrue(pending.await() is VerifyResult.Failed)
      assertFalse(c.keys.currentStates().getValue(id).verified)
      assertNull(c.catalogs.load(id))
    }
  }

  @Test fun ordinaryRenewalRestoresPricingAfterIndependentCheck() = runBlocking {
    fixture {
      val v = verifier()
      val prior = v.refreshIfStale(id, true)!!
      val old = c.factory.ordered(ProviderFactory.Kind.STT).single().provider
      c.keys.markVerified(id, 1)
      checkBlocked(old, prior)
      val before = mainGets.get()
      v.refreshIfStale(id)
      assertEquals(before + 1, mainGets.get())
      assertEquals("ok", send(c.factory.ordered(ProviderFactory.Kind.STT).single().provider).text)
      assertEquals(1, posts.get())
    }
  }

  @Test fun threeSuccessfulChecksAdvanceTheSameLineageInOrder() = runBlocking {
    fixture {
      val gates = List(3) { Gate() }
      val v = verifier()
      try {
        val checks = gates.mapIndexed { i, gate ->
          current.set(Reply(if (i == 2) 0.06 else 0.0, credit = i + 1, gate = gate))
          async(Dispatchers.IO) { v.verify(id) }.also { gate.waitUntilPaused() }
        }
        var previous: ChatProvider? = null
        checks.forEachIndexed { i, result ->
          gates[i].release.countDown()
          assertTrue(result.await() is VerifyResult.Ok)
          assertEquals((i + 1).toDouble(), v.keyInfo.value[id]?.usageUsd)
          previous?.let { assertTrue(runCatching { send(it) }.exceptionOrNull() is ProviderAdmissionDenied) }
          val latest = c.factory.ordered(ProviderFactory.Kind.STT).singleOrNull()
          assertEquals(i < 2, latest != null)
          previous = latest?.provider
        }
        assertEquals(0.06, reopen().load(id)!!.stt.single().pricing["audio"])
        assertEquals(0, opens.get())
      } finally {
        gates.forEach { it.release.countDown() }
      }
    }
  }

  @Test fun oldUnboundV2PriceNeedsConfirmationButExplicitSaveIsAuthoritative() = runBlocking {
    fixture {
      val free = verifier().refreshIfStale(id, true)!!
      val path = folder.newFolder()
      val name = "models-openrouter.json"
      // La v2 precedente scriveva il solo risultato del codec, senza revisione del prezzo.
      File(path, name).writeText(ModelCatalogStore.encode(free).toString())
      val old = ModelCatalogStore(path)
      assertTrue(factory(old).ordered(ProviderFactory.Kind.STT).isEmpty())
      val before = mainGets.get()
      verifier(old).refreshIfStale(id)
      assertEquals(before + 1, mainGets.get())
      assertEquals(1, factory(old).ordered(ProviderFactory.Kind.STT).size)
      old.save(id, free)
      val clone = folder.newFolder()
      File(path, name).copyTo(File(clone, name))
      assertEquals(1, factory(ModelCatalogStore(clone)).ordered(ProviderFactory.Kind.STT).size)
    }
  }
}
