package dev.antigravity.fluidengine.ai.local

import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceCatalog
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePackState
import dev.antigravity.fluidengine.transfer.FluidResourcePacks
import dev.antigravity.fluidengine.transfer.FluidTransferConfig
import dev.antigravity.fluidengine.transfer.FluidTransfers
import dev.antigravity.fluidengine.transfer.InMemoryFluidTransferStore
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-38b · `engine-ai-local`, le prove 1–6 e 8–10 di P-38 § 7 con un motore finto, un server locale finto e un
 * tokenizer dei tempi sintetico (la prova 7 e' quella sul Tab S9, col modello vero). Solo dati sintetici.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class R38P38bLocalStoreTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val requests = CopyOnWriteArrayList<RecordedRequest>()
  private val bodies = HashMap<String, ByteArray>()
  private val corrupt = HashSet<String>()
  private val opened = ArrayList<FluidTransfers>()

  @Before fun setUp() {
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        requests += request
        val body = bodies[request.path] ?: return MockResponse().setResponseCode(404)
        val sent = if (request.path in corrupt) body.copyOf().also { it[0] = (it[0] + 1).toByte() } else body
        return MockResponse().setBody(Buffer().write(sent))
      }
    }
    server.start()
    folder = Files.createTempDirectory("p38b").toFile()
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Il corredo: un modello sintetico servito dal server finto, il deposito e il gestore
  // -----------------------------------------------------------------------------------------------------------------

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  /** Un modello sintetico alla versione [version]: i file «ONNX» sono byte a caso, i tokenizer sono quello sintetico. */
  private fun manifest(version: Int, alignment: Boolean = true, seed: Int = version): LocalModelManifest {
    val random = Random(seed)
    val files = buildList {
      add("preprocessor.onnx" to (random.nextBytes(2_000) to LocalModelFile.Preprocessor))
      add("encoder.q8f.onnx" to (random.nextBytes(6_000) to LocalModelFile.Encoder))
      add("encoder.q8f.onnx.data" to (random.nextBytes(20_000) to LocalModelFile.Data))
      add("decoder.q8.onnx" to (random.nextBytes(3_000) to LocalModelFile.Decoder))
      add("tokenizer.json" to (Synth.alignmentJson.toByteArray() to LocalModelFile.Tokenizer))
      if (alignment) add("alignment_tokenizer/tokenizer.json" to (Synth.alignmentJson.toByteArray() to LocalModelFile.AlignmentTokenizer))
    }
    return LocalModelManifest(
      id = "nano",
      version = version,
      title = "Cohere Transcribe 2 nano (sintetico)",
      license = "Apache-2.0",
      languages = listOf("it", "en"),
      modes = listOf(LocalSpeechMode.Verbatim, LocalSpeechMode.Clean),
      files = files.map { (path, value) ->
        val (bytes, role) = value
        val url = "/v$version-$seed/$path"
        bodies[url] = bytes
        LocalModelFile(path, sha(bytes), bytes.size.toLong(), server.url(url).toString(), role)
      },
    )
  }

  private fun transfers(): FluidTransfers = FluidTransfers(
    store = InMemoryFluidTransferStore(),
    conditions = { FluidConditions(online = true, connected = true) },
    config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
    dispatcher = Dispatchers.IO,
    conditionChanges = null,
  ).also(opened::add)

  private fun store(free: Long = Long.MAX_VALUE / 4) = LocalModelStore(File(folder, "models"), freeSpace = { free })

  private fun packs(transfers: FluidTransfers, vararg manifests: LocalModelManifest) =
    FluidResourcePacks(FluidResourceCatalog(manifests.map { it.toResourcePack() }), File(folder, "fluid-resources"), transfers)

  private val consent = FluidResourceConsent.givenByUser(acceptedBytes = 10_000_000L)

  private suspend fun FluidTransfers.drain() {
    repeat(6) {
      settle()
      runQueue()
    }
    settle()
  }

  /** Scarica [manifest] dal server finto, lo riceve nel gestore e lo rende la versione in uso. */
  private suspend fun install(store: LocalModelStore, manifest: LocalModelManifest): LocalModelCommit {
    val transfers = transfers()
    val packs = packs(transfers, manifest)
    assertTrue(store.download(manifest, packs, consent).started)
    transfers.drain()
    assertEquals(FluidResourcePackState.Ready, packs.status(manifest.packId).state)
    assertTrue(store.receiveFrom(packs, manifest))
    return store.commit(manifest)
  }

  private suspend fun loadedModel(store: LocalModelStore, engine: FakeSpeechEngine = FakeSpeechEngine()): LocalSpeechModel {
    val installed = assertNotNullAnd(store.open("nano"))
    return LocalSpeechModel(installed, engine).also { it.load() }
  }

  private fun <T> assertNotNullAnd(value: T?): T {
    assertNotNull(value)
    return value!!
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 1 · Un file con l'impronta sbagliata non viene mai caricato
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `1 un'impronta sbagliata dal server non arriva mai al gestore`() = runBlocking {
    val manifest = manifest(1)
    corrupt += bodies.keys.first { it.endsWith("encoder.q8f.onnx") }
    val store = store()
    val transfers = transfers()
    val packs = packs(transfers, manifest)
    store.download(manifest, packs, consent)
    transfers.drain()
    assertEquals(FluidResourcePackState.Failed, packs.status(manifest.packId).state)
    assertFalse(store.receiveFrom(packs, manifest))
    assertEquals(LocalModelCommit.Incomplete, store.commit(manifest).state)
    assertNull(store.installed("nano"))
    assertNull(store.open("nano"))
  }

  @Test fun `1 un file ricevuto con l'impronta sbagliata non si scambia e si toglie`() = runBlocking {
    val manifest = manifest(1)
    val store = store()
    for (file in manifest.files) {
      val bytes = bodies.getValue(file.url.substringAfter(server.url("/").toString().removeSuffix("/")))
      val received = File(folder, "arrivato").apply { writeBytes(bytes) }
      if (file.role == LocalModelFile.Encoder) received.writeBytes(bytes.copyOf().also { it[10] = (it[10] + 1).toByte() })
      assertTrue(store.receive(manifest, file.path, received))
    }
    val commit = store.commit(manifest)
    assertEquals(LocalModelCommit.Damaged, commit.state)
    assertEquals(listOf("encoder.q8f.onnx"), commit.paths)
    assertNull(store.installed("nano"))
    assertFalse(File(folder, "models/nano/1.staging/encoder.q8f.onnx").exists())
  }

  @Test fun `1 un file rovinato sul disco dopo l'installazione non si carica`() = runBlocking {
    val store = store()
    assertTrue(install(store, manifest(1)).committed)
    val encoder = File(folder, "models/nano/1/encoder.q8f.onnx")
    encoder.writeBytes(encoder.readBytes().also { it[0] = (it[0] + 1).toByte() })
    val engine = FakeSpeechEngine()
    val pool = LocalSpeechPool(
      loader = { LocalSpeechModel(store.open("nano") ?: throw IllegalStateException(LocalDeviceGate.ModelNotInstalled), engine) },
      scope = kotlinx.coroutines.CoroutineScope(Dispatchers.Unconfined),
    )
    val error = runCatching { pool.acquire(LocalSpeechRoute.LongJob) }.exceptionOrNull()
    assertEquals(LocalDeviceGate.ModelNotInstalled, error?.message)
    assertEquals("il motore non ha mai visto il file", 0, engine.loads)
    assertFalse("il file rovinato si toglie", encoder.exists())
    assertNull(store.installed("nano"))
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 2 · Un aggiornamento interrotto lascia la versione vecchia funzionante
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `2 un aggiornamento interrotto o rovinato lascia la versione vecchia`() = runBlocking {
    val first = store()
    assertTrue(install(first, manifest(1)).committed)
    val v2 = manifest(2)
    // La versione 2 arriva a meta': solo l'encoder, poi il processo muore.
    val encoder = v2.files.first { it.role == LocalModelFile.Encoder }
    val partial = File(folder, "enc").apply { writeBytes(bodies.getValue("/v2-2/${encoder.path}")) }
    assertTrue(first.receive(v2, encoder.path, partial))
    val restarted = store()
    assertEquals(1, restarted.currentVersion("nano"))
    assertEquals(1, restarted.open("nano")!!.version)
    assertEquals(LocalModelCommit.Incomplete, restarted.commit(v2).state)
    assertEquals(1, restarted.open("nano")!!.version)
    // Arriva tutto, ma un file e' sbagliato: niente scambio.
    for (file in v2.files.filter { it.path != encoder.path }) {
      val bytes = bodies.getValue("/v2-2/${file.path}")
      val received = File(folder, "x").apply { writeBytes(if (file.role == LocalModelFile.Decoder) bytes.reversedArray() else bytes) }
      assertTrue(restarted.receive(v2, file.path, received))
    }
    assertEquals(LocalModelCommit.Damaged, restarted.commit(v2).state)
    assertEquals(1, restarted.open("nano")!!.version)
    assertNotNull(loadedModel(restarted))
    // Il file giusto: lo scambio, con la vecchia in uso che resta finche' serve.
    val decoder = v2.files.first { it.role == LocalModelFile.Decoder }
    assertTrue(restarted.receive(v2, decoder.path, File(folder, "y").apply { writeBytes(bodies.getValue("/v2-2/${decoder.path}")) }))
    val commit = restarted.commit(v2, inUse = { it == 1 })
    assertTrue(commit.committed)
    assertEquals(2, restarted.open("nano")!!.version)
    assertTrue("la 1 in uso resta", File(folder, "models/nano/1").isDirectory)
    restarted.pruneOld("nano")
    assertFalse(File(folder, "models/nano/1").exists())
    assertFalse(File(folder, "models/nano/2.staging").exists())
  }

  @Test fun `le cartelle del modello le crea il gestore, col manifesto e il tokenizer veloce`() = runBlocking {
    val store = store()
    assertFalse(File(folder, "models").exists())
    val manifest = manifest(1)
    assertTrue(install(store, manifest).committed)
    val dir = File(folder, "models/nano/1")
    assertTrue(File(dir, "alignment_tokenizer").isDirectory)
    assertEquals(manifest, LocalModelManifest.fromJson(File(dir, LocalModelManifest.ManifestFile).readText()))
    assertTrue(File(dir, "tokenizer.json${LocalTokenizer.CacheSuffix}").isFile)
    assertTrue(File(dir, "alignment_tokenizer/tokenizer.json${LocalTokenizer.CacheSuffix}").isFile)
    assertEquals("1", File(folder, "models/nano/current").readText())
    // Il deposito dei pacchetti ha dato i file al gestore (spostati, non copiati).
    assertTrue(File(folder, "fluid-resources").listFiles().orEmpty().none { it.length() > 1_000 })
    // Disinstallare: no mentre lavora, si' dopo.
    assertFalse(store.remove("nano", inUse = { true }))
    assertTrue(store.remove("nano"))
    assertNull(store.installed("nano"))
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 3 · Lo spazio insufficiente si dice prima di scaricare
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `3 lo spazio che manca si dice prima di scaricare`() = runBlocking {
    val manifest = manifest(1)
    val needed = manifest.sizeBytes + LocalModelStore.DefaultMarginBytes
    val store = store(free = needed - 1)
    val space = store.space(manifest)
    assertFalse(space.enough)
    assertEquals(needed, space.neededBytes)
    val transfers = transfers()
    val result = store.download(manifest, packs(transfers, manifest), consent)
    assertEquals(LocalModelDownload.Space, result.refusal)
    transfers.drain()
    assertEquals(0, requests.size)
    assertTrue(transfers.items.value.isEmpty())
    // Col consenso troppo piccolo: nemmeno.
    val small = store(free = needed).download(manifest, packs(transfers, manifest), FluidResourceConsent.givenByUser(10L))
    assertEquals(LocalModelDownload.Consent, small.refusal)
    transfers.drain()
    assertEquals(0, requests.size)
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 4 · Finestre oltre i 35 s rifiutate; clean e verbatim passano; il tetto ai gettoni
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `4 finestre oltre i 35 s rifiutate, clean e verbatim passano`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val engine = FakeSpeechEngine()
    val model = loadedModel(store, engine)
    assertEquals("4 fili e arena spenta di serie (P-38a)", 4, engine.lastOptions!!.threads)
    assertFalse(engine.lastOptions!!.cpuArena)
    val long = FloatArray(35_001 * Synth.Rate / 1000)
    val error = runCatching { model.transcribe(long) }.exceptionOrNull() as LocalSpeechException
    assertEquals(LocalSpeechException.WindowTooLong, error.reason)
    val words = Synth.sentence(listOf("ciao", "ehm", "mondo"), startMillis = 300L)
    val clip = Synth.clip(35_000L, words + Synth.sentence(listOf("casa", "domani"), startMillis = 33_000L))
    val verbatim = model.transcribe(clip, language = "it", mode = LocalSpeechMode.Verbatim)
    assertEquals("ciao ehm mondo casa domani", verbatim.text)
    assertEquals(LocalSpeechMode.Verbatim, engine.lastMode)
    assertEquals("it", engine.lastLanguage)
    val clean = model.transcribe(clip, language = "auto", mode = LocalSpeechMode.Clean)
    assertEquals("ciao mondo casa domani", clean.text)
    assertNull("auto: la lingua la sceglie il modello", engine.lastLanguage)
    val language = runCatching { model.transcribe(clip, language = "xx") }.exceptionOrNull() as LocalSpeechException
    assertEquals(LocalSpeechException.LanguageUnsupported, language.reason)
  }

  @Test fun `4 il tetto ai gettoni ferma un giro come n046`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val engine = FakeSpeechEngine()
    val model = loadedModel(store, engine)
    val clip = Synth.clip(4_000L, listOf(Synth.Placed(Synth.Loop, 1_000L, 1_600L)))
    val result = model.transcribe(clip)
    // 4 s di audio meno il silenzio in testa tagliato: al piu' 6 gettoni al secondo, almeno 16.
    val seconds = (clip.size - result.trimmedMillis * Synth.Rate / 1000).toDouble() / Synth.Rate
    val cap = maxOf(16, kotlin.math.ceil(seconds * 6.0).toInt())
    assertEquals(cap, engine.lastMaxTokens)
    assertTrue(result.truncated)
    assertTrue(result.tokens <= cap)
    assertEquals(LocalTiming.Segment, result.timing)
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 5 · Il taglio di un audio lungo: nessuna finestra oltre i 30 s, tagli nei silenzi
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `5 nessuna finestra oltre i 30 s, tagli nei silenzi noti`() {
    // 95 s di «parlato» continuo (parole da 400 ms senza pause vere) con sei silenzi noti da 600 ms.
    val silences = listOf(12_000L, 25_000L, 41_000L, 58_000L, 70_000L, 88_000L)
    val words = ArrayList<Synth.Placed>()
    var t = 0L
    var w = 0
    while (t < 95_000L) {
      val silence = silences.firstOrNull { it in t until t + 400L }
      if (silence != null) {
        t = silence + 600L
        continue
      }
      words += Synth.Placed(Synth.Words[w++ % Synth.Words.size], t, t + 400L)
      t += 400L
    }
    val pcm = Synth.clip(95_000L, words, noise = 0.003f)
    val windows = LocalSpeechCutter().cut(pcm)
    assertEquals(0, windows.first().startSample)
    assertEquals(pcm.size, windows.last().endSample)
    windows.zipWithNext().forEach { (a, b) -> assertEquals("senza buchi", a.endSample, b.startSample) }
    assertTrue(windows.toString(), windows.all { it.durationMillis <= 30_000L })
    for (window in windows.dropLast(1)) {
      assertFalse(window.hardCut)
      val cut = window.endMillis
      assertTrue("taglio a $cut fuori dai silenzi", silences.any { cut in it..it + 600L })
    }
    // Senza nessuna pausa: tagli netti a 30 s.
    val solid = Synth.clip(70_000L, (0 until 175).map { Synth.Placed("casa", it * 400L, it * 400L + 400L) })
    val hard = LocalSpeechCutter().cut(solid)
    assertEquals(listOf(30_000L, 30_000L, 10_000L), hard.map { it.durationMillis })
    assertTrue(hard.dropLast(1).all { it.hardCut })
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 6 · Il cancello: batteria, temperatura e ABI simulati danno i motivi giusti
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `6 batteria, temperatura, memoria e ABI danno i motivi giusti`() {
    val gate = LocalDeviceGate()
    val good = LocalDeviceSnapshot(80, charging = false, powerSave = false, thermalStatus = 0, totalMemoryBytes = 8_000_000_000L, abis = listOf("arm64-v8a"))
    fun snap(
      battery: Int = 80, charging: Boolean = false, powerSave: Boolean = false, thermal: Int = 0,
      memory: Long = 8_000_000_000L, abis: List<String> = listOf("arm64-v8a", "armeabi-v7a"),
    ) = LocalDeviceSnapshot(battery, charging, powerSave, thermal, memory, abis)
    assertTrue(gate.check(good, LocalSpeechRoute.Dictation).ready)
    assertEquals(listOf(LocalDeviceGate.DeviceUnsupported), gate.check(snap(abis = listOf("x86_64")), LocalSpeechRoute.LongJob).reasons)
    assertEquals(listOf(LocalDeviceGate.DeviceUnsupported), gate.check(snap(memory = 3_800_000_000L), LocalSpeechRoute.LongJob).reasons)
    assertTrue("un telefono da 6 GB passa", gate.check(snap(memory = 5_600_000_000L), LocalSpeechRoute.LongJob).ready)
    assertEquals(listOf(LocalDeviceGate.Thermal), gate.check(snap(thermal = 3), LocalSpeechRoute.LongJob).reasons)
    assertEquals(listOf(LocalDeviceGate.Thermal), gate.check(snap(thermal = 5), LocalSpeechRoute.Dictation).reasons)
    val moderate = gate.check(snap(thermal = 2), LocalSpeechRoute.LongJob)
    assertTrue(moderate.ready && moderate.slow)
    assertEquals(listOf(LocalDeviceGate.Battery), gate.check(snap(battery = 19), LocalSpeechRoute.LongJob).reasons)
    assertTrue(gate.check(snap(battery = 19, charging = true), LocalSpeechRoute.LongJob).ready)
    assertEquals(listOf(LocalDeviceGate.Battery), gate.check(snap(powerSave = true, charging = true), LocalSpeechRoute.LongJob).reasons)
    // Chi era fermo per la batteria riparte sopra il 30% o in carica.
    assertEquals(listOf(LocalDeviceGate.Battery), gate.check(snap(battery = 25), LocalSpeechRoute.LongJob, pausedForBattery = true).reasons)
    assertTrue(gate.check(snap(battery = 31), LocalSpeechRoute.LongJob, pausedForBattery = true).ready)
    assertTrue(gate.check(snap(battery = 25, charging = true), LocalSpeechRoute.LongJob, pausedForBattery = true).ready)
    // Piu' motivi insieme: il piu' importante prima.
    assertEquals(
      listOf(LocalDeviceGate.DeviceUnsupported, LocalDeviceGate.Thermal, LocalDeviceGate.Battery),
      gate.check(snap(abis = listOf("armeabi-v7a"), thermal = 4, battery = 5), LocalSpeechRoute.Dictation).reasons,
    )
    // La velocita' misurata: oltre 0,2 niente dettatura, oltre 0,5 niente lavori lunghi.
    val medium = LocalSpeechSpeed(0.3, 0.35, 30_000L, 9_000L)
    assertEquals(listOf(LocalDeviceGate.DeviceUnsupported), gate.check(good, LocalSpeechRoute.Dictation, medium).reasons)
    assertTrue(gate.check(good, LocalSpeechRoute.LongJob, medium).ready)
    assertEquals(listOf(LocalDeviceGate.DeviceUnsupported), gate.check(good, LocalSpeechRoute.LongJob, LocalSpeechSpeed(0.6, 0.7, 1L, 1L)).reasons)
  }

  @Test fun `la misura breve da' il fattore, i cancelli e i pezzi della dettatura`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val clock = LongArray(1)
    val model = loadedModel(store, FakeSpeechEngine(rtf = 0.125, clock = clock))
    val clip = Synth.clip(30_000L, Synth.sentence(listOf("ciao", "mondo", "sono", "qui"), startMillis = 200L))
    val speed = LocalSpeechBenchmark(clock = { clock[0] }).measure(model, listOf(clip, clip, clip))
    assertEquals(0.125, speed.rtf, 0.01)
    assertTrue(speed.dictationReady && speed.longJobsReady)
    assertEquals("1,5 s ÷ 0,125", 12_000L, speed.targetChunkMillis)
    assertEquals(6_000L, LocalSpeechSpeed(0.4, 0.4, 1L, 1L).targetChunkMillis)
    assertEquals(30_000L, LocalSpeechSpeed(0.02, 0.02, 1L, 1L).targetChunkMillis)
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 8 · Il tokenizer dei tempi
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `8 coi tempi di riferimento lo scarto mediano sta sotto 100 ms e nessuna parola oltre 500`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val model = loadedModel(store)
    assertTrue(model.wordTiming)
    val reference = Synth.sentence(listOf("ciao", "mondo", "sono", "qui", "domani", "casa", "mondo", "ciao"), startMillis = 150L, wordMillis = 520L, gapMillis = 240L)
    val result = model.transcribe(Synth.clip(8_000L, reference))
    assertEquals(LocalTiming.Word, result.timing)
    assertEquals(reference.map { it.word }, result.words.map { it.text })
    val errors = result.words.zip(reference).flatMap { (got, want) ->
      listOf(abs(got.startMillis - want.startMillis), abs(got.endMillis - want.endMillis))
    }.sorted()
    assertTrue("scarto mediano ${errors[errors.size / 2]} ms", errors[errors.size / 2] < 100L)
    assertTrue("scarto massimo ${errors.last()} ms", errors.last() < 500L)
  }

  @Test fun `8 senza alignment_tokenizer il motore da' segment, mai tempi spostati`() = runBlocking {
    val store = store()
    assertTrue(install(store, manifest(1, alignment = false)).committed)
    val model = loadedModel(store)
    assertFalse(model.wordTiming)
    val result = model.transcribe(Synth.clip(5_000L, Synth.sentence(listOf("ciao", "mondo"), startMillis = 500L)))
    assertEquals("ciao mondo", result.text)
    assertEquals(LocalTiming.Segment, result.timing)
    assertEquals(LocalTiming.AlignmentTokenizerMissing, result.timingReason)
    assertTrue(result.words.isEmpty())
  }

  @Test fun `8 il tokenizer veloce da' gli stessi id del JSON e si rifa' se il JSON cambia`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val json = File(folder, "models/nano/1/alignment_tokenizer/tokenizer.json")
    val sha = sha(json.readBytes())
    val fast = assertNotNullAnd(LocalTokenizer.readCache(File(json.path + LocalTokenizer.CacheSuffix), sha))
    val slow = LocalTokenizer.fromJson(json.readText(), sha)
    for (word in Synth.Words + listOf("qui", "Ciao.", "zzz")) {
      assertTrue(word, slow.encodeWord(word).contentEquals(fast.encodeWord(word)))
    }
    assertTrue(intArrayOf(slow.id("▁qu")!!, slow.id("i")!!).contentEquals(fast.encodeWord("qui")))
    assertEquals("ciao mondo", fast.decode(fast.encodeWord("ciao") + intArrayOf(0) + fast.encodeWord("mondo")))
    // Un formato veloce d'un altro JSON non vale: si torna al JSON.
    assertNull(LocalTokenizer.readCache(File(json.path + LocalTokenizer.CacheSuffix), "0".repeat(64)))
    val reloaded = LocalTokenizer.load(json, sha)
    assertTrue(reloaded.encodeWord("casa").contentEquals(slow.encodeWord("casa")))
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 9 · Il silenzio in testa
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `9 cinque secondi di silenzio in testa, zeri e fondo`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val model = loadedModel(store)
    val sentence = listOf("ciao", "sono", "qui")
    val plain = model.transcribe(Synth.clip(2_500L, Synth.sentence(sentence, startMillis = 100L)))
    for (noise in listOf(0f, 0.02f)) {
      val words = Synth.sentence(sentence, startMillis = 5_000L)
      val result = model.transcribe(Synth.clip(7_200L, words, noise = noise))
      assertEquals("fondo $noise", plain.text, result.text)
      assertTrue("fondo $noise: tagliato ${result.trimmedMillis}", result.trimmedMillis in 4_700L..4_900L)
      assertTrue("prima parola a ${result.words.first().startMillis}", abs(result.words.first().startMillis - 5_000L) <= 200L)
    }
  }

  @Test fun `9 una finestra in mezzo a un file lungo che comincia con 5 s di silenzio`() = runBlocking {
    val store = store()
    install(store, manifest(1))
    val engine = FakeSpeechEngine()
    val model = loadedModel(store, engine)
    // Il file: 20 s di parole, 5 s di silenzio, 8 s di parole. La finestra parte dall'inizio del silenzio.
    val before = Synth.sentence(List(33) { Synth.Words[it % 4] }, startMillis = 100L)
    val after = Synth.sentence(listOf("domani", "casa", "ciao", "mondo"), startMillis = 25_000L)
    val file = Synth.clip(33_000L, before + after, noise = 0.004f)
    val windowStart = 20_000L
    val window = file.copyOfRange((windowStart * Synth.Rate / 1000).toInt(), file.size)
    val result = model.transcribe(window)
    assertEquals("domani casa ciao mondo", result.text)
    val firstAbsolute = windowStart + result.words.first().startMillis
    assertTrue("prima parola a $firstAbsolute", abs(firstAbsolute - 25_000L) <= 200L)
    assertTrue("il motore ha ricevuto la finestra senza il silenzio", engine.lastSamples < window.size - 4 * Synth.Rate)
    // Senza il taglio (soglia oltre la finestra) il difetto del modello si vede: la prima parola dentro il silenzio.
    val untrimmed = LocalSpeechModel(model.model, FakeSpeechEngine(), LocalSpeechOptions(trimAfterMillis = 60_000L)).also { it.load() }
    val wrong = untrimmed.transcribe(window)
    assertTrue("senza taglio: ${wrong.words.first().startMillis}", wrong.words.first().startMillis < 1_000L)
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Prova 10 · Una sola copia del modello per la dettatura e un lavoro di Notes
  // -----------------------------------------------------------------------------------------------------------------

  @Test fun `10 dettatura e lavoro di Notes non caricano due copie`() = runTest {
    val store = store()
    runBlocking { install(store, manifest(1)) }
    val installed = runBlocking { store.open("nano")!! }
    val engines = ArrayList<FakeSpeechEngine>()
    val pool = LocalSpeechPool(
      loader = { LocalSpeechModel(installed, FakeSpeechEngine().also(engines::add)) },
      scope = backgroundScope,
      idleMillis = 60_000L,
    )
    val notes = pool.acquire(LocalSpeechRoute.LongJob)
    assertFalse(pool.dictating.value)
    val dictation = pool.acquire(LocalSpeechRoute.Dictation)
    assertTrue("la dettatura ha la precedenza: il lavoro va in device_busy", pool.dictating.value)
    assertSame(notes.model, dictation.model)
    assertEquals(1, pool.loads)
    assertEquals(1, engines.size)
    assertTrue(pool.isUsing(1))
    dictation.close()
    dictation.close() // una seconda volta non conta
    assertFalse(pool.dictating.value)
    assertEquals(1, pool.activeUsers)
    notes.close()
    // Libero solo dopo 60 s senza uso; un uso nel frattempo tiene la stessa copia.
    advanceTimeBy(30_000L)
    runCurrent()
    assertTrue(pool.isLoaded)
    pool.use(LocalSpeechRoute.Dictation) { assertSame(notes.model, it) }
    assertEquals(1, pool.loads)
    advanceTimeBy(60_001L)
    runCurrent()
    assertFalse(pool.isLoaded)
    assertEquals(1, engines.single().closes)
    pool.use(LocalSpeechRoute.LongJob) { }
    assertEquals(2, pool.loads)
    // Dopo un aggiornamento: la copia si libera appena nessuno la usa.
    val lease = pool.acquire(LocalSpeechRoute.LongJob)
    pool.reloadWhenIdle()
    assertTrue(pool.isLoaded)
    lease.close()
    assertFalse(pool.isLoaded)
    pool.close()
  }
}
