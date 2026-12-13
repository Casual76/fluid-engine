package dev.antigravity.fluidengine.ai.local

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · pacchetto 10 dopo la revisione (prove del revisore capovolte e completate): il tokenizer veloce verificato (R4),
 * gli id che non escono dalla cartella dei modelli (R5), la `.staging` della versione in uso (M3), il pool senza corse e
 * che conta il caricamento in corso (R3).
 */
class R38P10RevisioneLocalTest {
  private lateinit var tmp: File

  @Before fun setUp() { tmp = Files.createTempDirectory("r38-p10-local").toFile() }
  @After fun tearDown() { tmp.deleteRecursively() }

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private val encoder = ByteArray(2048) { (it * 7).toByte() }
  private val alignBytes get() = Synth.alignmentJson.toByteArray()

  private fun manifest(id: String = "nano") = LocalModelManifest(
    id = id, version = 1, title = "Nano", license = "Apache-2.0",
    files = listOf(
      LocalModelFile("encoder.onnx", sha(encoder), encoder.size.toLong(), "https://example.org/e", LocalModelFile.Encoder),
      LocalModelFile("alignment_tokenizer/tokenizer.json", sha(alignBytes), alignBytes.size.toLong(), "https://example.org/a", LocalModelFile.AlignmentTokenizer),
    ),
  )

  private suspend fun install(store: LocalModelStore, m: LocalModelManifest) {
    val e = File(tmp, "in-e").apply { writeBytes(encoder) }
    val a = File(tmp, "in-a").apply { writeBytes(alignBytes) }
    assertTrue(store.receive(m, "encoder.onnx", e))
    assertTrue(store.receive(m, "alignment_tokenizer/tokenizer.json", a))
    assertTrue(store.commit(m).committed)
  }

  /** R4 · Un tokenizer veloce diverso da quello scritto al commit non si usa mai: si torna al JSON verificato. */
  @Test fun `un tokenizer veloce falso non si carica`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val other = File(tmp, "altro/tokenizer.json").apply {
      parentFile?.mkdirs()
      writeText("""{"model":{"type":"BPE","vocab":{"<blank>":0,"x":1},"merges":[]}}""")
    }
    // Un formato veloce valido d'un altro tokenizer, con l'intestazione che dice l'impronta del JSON giusto.
    val forged = LocalTokenizer.writeCache(other, sha(alignBytes))
    val json = store.open("nano")!!.fileFor(LocalModelFile.AlignmentTokenizer)!!
    val cache = File(json.path + LocalTokenizer.CacheSuffix)
    forged.copyTo(cache, overwrite = true)
    val opened = assertNotNullAnd(store.open("nano"))
    // Il modello carica il tokenizer dei tempi giusto (dal JSON), e la parola ha i suoi id.
    val model = LocalSpeechModel(opened, FakeSpeechEngine()).also { it.load() }
    assertTrue(model.wordTiming)
    val result = model.transcribe(Synth.clip(3_000L, Synth.sentence(listOf("ciao", "mondo"), startMillis = 100L)))
    assertEquals(listOf("ciao", "mondo"), result.words.map { it.text })
    assertTrue("tempi veri, non parole senza gettoni", result.words.all { it.endMillis > it.startMillis })
    val reloaded = LocalTokenizer.load(json, sha(alignBytes))
    assertEquals(Synth.alignment.size, reloaded.size)
    assertTrue(Synth.alignment.encodeWord("ciao").contentEquals(reloaded.encodeWord("ciao")))
  }

  /** F2 · R4: se fluid-derived.tsv manca, un .fluidtok contraffatto non si carica (fail-closed). */
  @Test fun `senza fluid-derived un tokenizer veloce falso non si carica`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val other = File(tmp, "altro/tokenizer.json").apply {
      parentFile?.mkdirs()
      writeText("""{"model":{"type":"BPE","vocab":{"<blank>":0,"x":1},"merges":[]}}""")
    }
    val forged = LocalTokenizer.writeCache(other, sha(alignBytes))
    val folder = File(tmp, "nb/models/nano/1")
    val json = File(folder, "alignment_tokenizer/tokenizer.json")
    val cache = File(json.path + LocalTokenizer.CacheSuffix)
    forged.copyTo(cache, overwrite = true)
    assertTrue(File(folder, LocalModelStore.DerivedFile).delete())
    // Anche passando da installed() (senza open), manca l'impronta registrata -> fail-closed sul JSON.
    val fromInstalled = assertNotNullAnd(store.installed("nano")!!.tokenizer(LocalModelFile.AlignmentTokenizer))
    assertEquals(Synth.alignment.size, fromInstalled.size)
    assertTrue(Synth.alignment.encodeWord("ciao").contentEquals(fromInstalled.encodeWord("ciao")))
    // Ripiantiamo il falso e apriamo con open(): non si carica mai.
    forged.copyTo(cache, overwrite = true)
    val opened = assertNotNullAnd(store.open("nano"))
    val fromOpened = assertNotNullAnd(opened.tokenizer(LocalModelFile.AlignmentTokenizer))
    assertEquals(Synth.alignment.size, fromOpened.size)
    assertTrue(Synth.alignment.encodeWord("ciao").contentEquals(fromOpened.encodeWord("ciao")))
  }

  /** N4 · M11: open(fullCheck = false) usa il segno dell'ultima verifica e scopre un file cambiato. */
  @Test fun `open con fullCheck falso usa il segno e scopre un file cambiato`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val dir = File(tmp, "nb/models/nano/1")
    val stamp = File(dir, LocalModelStore.VerifiedFile)
    assertTrue(stamp.isFile)
    assertNotNull(store.open("nano", fullCheck = false))
    // Un file riscritto con data diversa: il segno non torna, si rilegge lo SHA e il file rovinato viene tolto.
    val enc = File(dir, "encoder.onnx")
    enc.writeBytes(encoder.copyOf().also { it[0] = (it[0] + 1).toByte() })
    enc.setLastModified(enc.lastModified() + 5_000L)
    assertNull(store.open("nano", fullCheck = false))
    assertFalse(enc.exists())
    assertFalse(stamp.exists())
  }

  private fun <T> assertNotNullAnd(value: T?): T {
    assertNotNull(value)
    return value!!
  }

  /** R5 · L'id «..» (e gli altri nomi che escono) non passa ne' nel manifesto ne' nel gestore. */
  @Test fun `gli id dei modelli non escono dalla cartella dei modelli`() = runBlocking {
    val nb = File(tmp, "nb")
    val sibling = File(nb, "fluid-resources/blob").apply { parentFile?.mkdirs(); writeText("deposito") }
    val store = LocalModelStore(File(nb, "models"), freeSpace = { Long.MAX_VALUE / 4 })
    File(nb, "models").mkdirs()
    for (id in listOf("..", ".", ".a", "a.", "a..b", "a/b", "a\\b", "../fluid-resources", "")) {
      assertTrue("manifesto «$id»", runCatching { manifest(id) }.exceptionOrNull() is IllegalArgumentException)
      assertTrue("remove «$id»", runCatching { store.remove(id) }.exceptionOrNull() is IllegalArgumentException)
      assertTrue("open «$id»", runCatching { store.open(id) }.exceptionOrNull() is IllegalArgumentException)
      assertTrue("installed «$id»", runCatching { store.installed(id) }.exceptionOrNull() is IllegalArgumentException)
      assertTrue("currentVersion «$id»", runCatching { store.currentVersion(id) }.exceptionOrNull() is IllegalArgumentException)
      assertTrue("pruneOld «$id»", runCatching { store.pruneOld(id) }.exceptionOrNull() is IllegalArgumentException)
    }
    assertTrue(sibling.exists())
    assertTrue(File(nb, "models").isDirectory)
    assertEquals("nano.it-2_x", manifest("nano.it-2_x").id)
  }

  /** M3 · pruneOld lascia la `.staging` della versione in uso (la reinstallazione di una versione rovinata). */
  @Test fun `pruneOld lascia la staging della versione in uso, e la reinstallazione la scambia`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    val m = manifest()
    install(store, m)
    val e = File(tmp, "in-e2").apply { writeBytes(encoder) }
    assertTrue(store.receive(m, "encoder.onnx", e))
    val staging = File(tmp, "nb/models/nano/1.staging")
    store.pruneOld("nano")
    assertTrue(staging.isDirectory)
    // Arriva anche il resto, e la stessa versione si reinstalla al suo posto.
    assertTrue(store.receive(m, "alignment_tokenizer/tokenizer.json", File(tmp, "in-a2").apply { writeBytes(alignBytes) }))
    assertTrue(store.commit(m).committed)
    assertFalse(staging.exists())
    assertTrue(File(tmp, "nb/models/nano").list()!!.none { it.endsWith(".old") })
    assertEquals(1, store.open("nano")!!.version)
  }

  /** R3 · La corsa fra acquire e il rilascio per inattivita' (prova del revisore): nessun uso col modello chiuso. */
  @Test fun `corsa fra acquire e rilascio per inattivita'`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val installed = store.open("nano")!!
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val pool = LocalSpeechPool({ LocalSpeechModel(installed, FakeSpeechEngine()) }, scope, idleMillis = 0L)
    val clip = FloatArray(1600)
    val broken = AtomicInteger()
    repeat(50_000) {
      val lease = pool.acquire(LocalSpeechRoute.Dictation)
      try {
        lease.model.transcribe(clip, timestamps = false)
      } catch (e: LocalSpeechException) {
        if (e.reason == LocalSpeechException.NotLoaded) broken.incrementAndGet() else throw e
      } finally {
        lease.close()
      }
    }
    scope.cancel()
    assertEquals(0, broken.get())
  }

  /** R3 · Mentre il modello si carica, la versione conta come in uso: un aggiornamento non toglie la cartella. */
  @Test fun `il caricamento in corso conta come uso`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val installed = store.open("nano")!!
    val loading = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val pool = LocalSpeechPool({
      loading.complete(Unit)
      release.await()
      LocalSpeechModel(installed, FakeSpeechEngine())
    }, scope)
    val lease = scope.async { pool.acquire(LocalSpeechRoute.LongJob) }
    loading.await()
    assertTrue("mentre si carica", pool.isUsing(1))
    release.complete(Unit)
    val taken = lease.await()
    assertTrue(pool.isUsing(1))
    taken.close()
    assertFalse(pool.isUsing(1))
    pool.close()
    scope.cancel()
  }

  /** N1 · reloadWhenIdle chiamato mentre loader() sta ancora caricando scarica subito il modello appena finisce l'uso. */
  @Test fun `reloadWhenIdle durante il caricamento scarica il modello appena finisce l'uso`() = runBlocking {
    val store = LocalModelStore(File(tmp, "nb/models"), freeSpace = { Long.MAX_VALUE / 4 })
    install(store, manifest())
    val installed = store.open("nano")!!
    val loading = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val pool = LocalSpeechPool({
      loading.complete(Unit)
      release.await()
      LocalSpeechModel(installed, FakeSpeechEngine())
    }, scope, idleMillis = 60_000L)
    val lease = scope.async { pool.acquire(LocalSpeechRoute.LongJob) }
    loading.await()
    pool.reloadWhenIdle()
    release.complete(Unit)
    val taken = lease.await()
    assertTrue(pool.isLoaded)
    taken.close()
    assertFalse("dopo reloadWhenIdle durante il caricamento il modello si chiude subito", pool.isLoaded)
    pool.close()
    scope.cancel()
  }
}
