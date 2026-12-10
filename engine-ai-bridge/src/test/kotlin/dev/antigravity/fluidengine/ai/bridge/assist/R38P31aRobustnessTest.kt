package dev.antigravity.fluidengine.ai.bridge.assist

import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBinder

/**
 * R38 · P-31a, seguito della revisione di `04fa7f85` · **La robustezza del registro dei risultati**: l'indice che non si
 * legge all'avvio (i file pagati restano), l'indice che non scrive durante `publish`, una seconda pulizia d'avvio col lavoro
 * vivo, i tre tetti fino in fondo, i tempi che non crescono, l'app reinstallata, il nome del file, il file sparito prima di
 * aprirlo, `once` dal provider, aperture e rilasci in parallelo. Sono le sonde S1–S7 della revisione, con le asserzioni.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P31aRobustnessTest {
  private val gallery = "dev.pampa.mycloudgallery"
  private val keyboard = "dev.pampa.keyboard"
  private val notes = "dev.pampa.pampanotes"
  private val uids = HashMap(mapOf(keyboard to 10_200, gallery to 10_300, notes to 10_400))
  private val authority = "dev.pampa.pampai.ai.result"
  private var now = 1_764_000_000_000L
  private val timers = ManualTimers { now }
  private val granted = Collections.synchronizedList(ArrayList<String>())
  private val revoked = Collections.synchronizedList(ArrayList<String>())
  private val logs = Collections.synchronizedList(ArrayList<String>())
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a-rob").toFile() }

  @After fun tearDown() { TestResultProvider.registry = null; ShadowBinder.reset(); dir.setReadable(true); dir.walkTopDown().forEach { it.setReadable(true) }; dir.deleteRecursively() }

  private fun registry(
    index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
    limits: AiAssistResultLimits = AiAssistResultLimits(),
    schedule: (Long, () -> Unit) -> (() -> Unit) = { d, t -> timers.schedule(d, t) },
  ) = AiAssistResultRegistry(
    authority, dir, index, uidOf = { uids[it] }, grant = { p, u -> granted += "$p $u" }, revoke = { p, u -> revoked += "$p $u" },
    limits = limits, clock = { now }, schedule = schedule, log = { logs += it },
  )

  private fun AiAssistResultRegistry.put(pkg: String, kind: String, size: Int, opId: String? = null, mime: String = "image/png"): AiAssistResult {
    val f = newFile(kind)
    f.writeBytes(ByteArray(size) { (it * 7).toByte() })
    return publish(pkg, kind, mime, f, opId = opId)
  }

  private fun files() = dir.walkTopDown().filter { it.isFile }.toList()

  private fun bytesOnDisk() = files().sumOf { it.length() }

  // ── 1 · S1 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `1 l'indice che non si legge all'avvio non fa cancellare i file pagati`() {
    val durable = InMemoryAiAssistResultIndex()
    val first = registry(durable)
    val edit = first.put(gallery, AiAssistResult.KindEdit, 100, opId = "op")
    val transcript = first.put(notes, AiAssistResult.KindTranscript, 100, opId = "job", mime = "application/json")
    first.put(keyboard, AiAssistResult.KindImage, 50, mime = "image/jpeg")
    first.newFile(AiAssistResult.KindEdit).writeBytes(ByteArray(7)) // un temporaneo di un processo morto
    assertEquals(4, files().size)

    // PampAI riparte e Room non risponde (occupato, una migrazione, un errore passeggero).
    val broken = object : AiAssistResultIndex by durable { override fun all(): List<AiAssistResultRecord> = throw IllegalStateException("db occupato") }
    val second = registry(broken)
    second.sweep(startup = true)
    // Si tolgono solo le cose gratuite e i temporanei: le immagini trovate e il .part. I file pagati e l'indice restano.
    assertEquals(2, files().size)
    assertEquals(2, durable.all().size)
    assertTrue(logs.any { it.contains("indice") })

    // Al riavvio dopo, con l'indice di nuovo leggibile, la modifica e la trascrizione ci sono.
    val third = registry(durable).also { it.sweep(startup = true) }
    assertNotNull(third.get(gallery, edit.id))
    assertNotNull(third.get(notes, transcript.id))
  }

  @Test fun `1 l'indice illeggibile all'avvio si riprova alla pulizia dopo`() {
    val durable = InMemoryAiAssistResultIndex()
    val edit = registry(durable).put(gallery, AiAssistResult.KindEdit, 100, opId = "op")
    var fail = true
    val flaky = object : AiAssistResultIndex by durable {
      override fun all(): List<AiAssistResultRecord> = if (fail) throw IllegalStateException("db occupato") else durable.all()
    }
    val r = registry(flaky)
    r.sweep(startup = true)
    assertNull(r.get(gallery, edit.id))
    fail = false
    r.sweep()
    assertNotNull("ripresa dall'indice alla pulizia dopo", r.get(gallery, edit.id))
    assertEquals(1, files().size)
  }

  // ── 2 · S2 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `2 l'indice che non scrive durante publish - la modifica pagata si consegna lo stesso, in memoria`() {
    val failing = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun put(record: AiAssistResultRecord) = throw IllegalStateException("SQLiteFullException")
    }
    val r = registry(failing)
    val result = r.put(gallery, AiAssistResult.KindEdit, 50, opId = "pagata")
    // Si consegna (e' pagata), con un permesso solo, e si dice nel registro col codice; nessuna eccezione a chi produce.
    assertNotNull(r.get(gallery, result.id))
    assertEquals(1, r.forOp(gallery, "pagata").size)
    assertEquals(listOf("$gallery ${result.uri}"), granted.toList())
    assertTrue(logs.any { it.contains("indice non scritto") })
    assertEquals(1, files().size)
  }

  // ── 3 · S3 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `3 una seconda pulizia d'avvio non tocca le immagini vive ne' i temporanei di questo processo`() {
    val r = registry().also { it.sweep(startup = true) }
    val image = r.put(keyboard, AiAssistResult.KindImage, 10, mime = "image/jpeg")
    val part = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(30)) }
    r.sweep(startup = true)
    assertNotNull(r.get(keyboard, image.id))
    assertTrue(part.exists())
    assertNotNull(r.publish(gallery, AiAssistResult.KindEdit, "image/png", part, opId = "x"))
  }

  // ── 4 · S4 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `4 il tetto in tutto vale anche quando quello per app e' pieno di voci pagate`() {
    val r = registry(limits = AiAssistResultLimits(maxPerApp = 1, maxBytesPerApp = 10_000, maxBytesTotal = 1_000))
    r.put(keyboard, AiAssistResult.KindImage, 600, mime = "image/jpeg")
    r.put(gallery, AiAssistResult.KindEdit, 300)
    r.put(gallery, AiAssistResult.KindEdit, 300)
    assertEquals("l'immagine d'un'altra app si toglie per il tetto in tutto", 0, r.live(keyboard))
    assertTrue("byte vivi ${bytesOnDisk()}", bytesOnDisk() <= 1_000)
  }

  // ── 6 · S6 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `6 regrant ripetuto non accumula tempi, e il rilascio li toglie tutti`() {
    var active = 0
    val r = registry(schedule = { _, _ -> synchronized(this) { active++ }; { synchronized(this) { active-- } } })
    val t = r.put(notes, AiAssistResult.KindTranscript, 10, mime = "application/json")
    repeat(1_000) { r.regrant(notes, t.id) }
    assertTrue("tempi vivi dopo 1000 regrant: $active", active <= 2)
    r.release(notes, listOf(t.id))
    assertEquals(0, active)
  }

  // ── 7 · S7 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `7 un indice rovinato con un percorso fuori dalla cartella non fa toccare il file fuori`() {
    val outside = File(dir.parentFile, "fuori-${System.nanoTime()}.txt").apply { writeText("x") }
    try {
      val idx = InMemoryAiAssistResultIndex()
      idx.put(AiAssistResultRecord("AAAAAAAAAAAAAAAAAAAAAA", gallery, 10_300, AiAssistResult.KindEdit, "image/png", "../${outside.name}", 1, "a".repeat(64), "ttl", now, now + 1_000_000))
      registry(idx).sweep(startup = true)
      assertTrue(outside.exists())
      assertTrue(idx.all().isEmpty())
    } finally {
      outside.delete()
    }
  }

  // ── 11 · app reinstallata ─────────────────────────────────────────────────────────────────────────────────────

  @Test fun `11 un'app reinstallata (uid nuovo) non riceve un permesso per i risultati di prima`() {
    val r = registry()
    val edit = r.put(gallery, AiAssistResult.KindEdit, 20, opId = "op")
    uids[gallery] = 10_999
    assertNull(r.regrant(gallery, edit.id))
    assertNull(r.get(gallery, edit.id))
    assertTrue(files().isEmpty())
  }

  // ── 12 · il file ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `12 il nome del file non dice niente del gettone`() {
    val r = registry()
    val results = (1..20).map { r.put(gallery, AiAssistResult.KindEdit, 5) }
    val names = files().map { it.name }
    for (res in results) {
      for (n in 4..res.id.length) {
        val piece = res.id.substring(0, n)
        assertFalse("il nome di un file comincia col gettone: $piece", names.any { it.startsWith(piece) })
      }
    }
  }

  @Test fun `12 un file che non si apre fra il controllo e l'apertura da' result_gone`() {
    val r = registry()
    TestResultProvider.registry = r
    val provider = Robolectric.buildContentProvider(TestResultProvider::class.java).create(authority).get()
    val edit = r.put(gallery, AiAssistResult.KindEdit, 20)
    // Il file c'e' ma non si legge piu' (come un file tolto da un'altra pulizia nel momento sbagliato).
    files().single().setReadable(false)
    ShadowBinder.setCallingUid(uids.getValue(gallery))
    try {
      provider.openFile(Uri.parse(edit.uri), "r")
      fail("doveva dare result_gone")
    } catch (e: FileNotFoundException) {
      assertEquals(AiAssistError.ResultGone, e.message)
    }
  }

  @Test fun `once anche dal provider - la seconda apertura e' result_gone`() {
    val r = registry()
    TestResultProvider.registry = r
    val provider = Robolectric.buildContentProvider(TestResultProvider::class.java).create(authority).get()
    val image = r.put(keyboard, AiAssistResult.KindImage, 2_000, mime = "image/jpeg")
    ShadowBinder.setCallingUid(uids.getValue(keyboard))
    provider.openFile(Uri.parse(image.uri), "r")!!.use { pfd -> assertEquals(2_000, FileInputStream(pfd.fileDescriptor).readBytes().size) }
    try {
      provider.openFile(Uri.parse(image.uri), "r")
      fail("seconda apertura")
    } catch (e: FileNotFoundException) {
      assertEquals(AiAssistError.ResultGone, e.message)
    }
  }

  // ── in parallelo ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `aperture, rinnovi e rilasci in parallelo non lasciano voci, file o righe dell'indice`() {
    val index = InMemoryAiAssistResultIndex()
    val r = registry(index)
    val pool = Executors.newFixedThreadPool(8)
    try {
      repeat(30) { round ->
        val res = r.put(notes, AiAssistResult.KindTranscript, 64, opId = "job$round", mime = "application/json")
        val start = CountDownLatch(1)
        val errors = Collections.synchronizedList(ArrayList<Throwable>())
        val jobs = (0 until 8).map { k ->
          pool.submit {
            start.await()
            try {
              when (k % 4) {
                0 -> repeat(20) { runCatching { r.open(res.id, uids.getValue(notes)) }.exceptionOrNull()?.let { e -> if (e !is FileNotFoundException && e !is SecurityException) throw e } }
                1 -> repeat(20) { r.regrant(notes, res.id) }
                2 -> repeat(5) { r.release(notes, listOf(res.id)) }
                else -> repeat(20) { r.sweep() }
              }
            } catch (t: Throwable) { errors += t }
          }
        }
        start.countDown()
        jobs.forEach { it.get(10, TimeUnit.SECONDS) }
        assertTrue("errori: $errors", errors.isEmpty())
        assertNull(r.get(notes, res.id))
        assertNull("un rinnovo non rimette nell'indice una voce rilasciata", index.get(res.id))
      }
    } finally {
      pool.shutdownNow()
    }
    assertTrue(files().isEmpty())
    assertEquals(0, r.live())
  }
}
