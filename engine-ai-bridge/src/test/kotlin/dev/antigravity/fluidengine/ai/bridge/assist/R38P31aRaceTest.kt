package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-31a, secondo seguito della revisione (`3b4111c6`) · **Le corse del registro dei risultati.** La pulizia che
 * arriva mentre un risultato pagato si pubblica (N1, N1b), la scrittura lenta dell'indice che non deve tenere i lucchetti
 * (N3), la revoca che arriva mentre l'indice scrive, la voce rilasciata che torna come fantasma alla ripresa dell'indice
 * (N2c), `prepare` che lascia prenotazione e temporaneo (N5), la pulizia e `regrant` sul permesso (N6), `schedule` che
 * lancia in `regrant`, e la pubblicazione con la revoca in parallelo su fili veri (N7).
 */
class R38P31aRaceTest {
  private val gallery = Apps.School
  private val keyboard = "dev.pampa.keyboard"
  private val notes = "dev.pampa.pampanotes"
  private val uids = mapOf(keyboard to 10_200, gallery to 10_300, notes to 10_400, Apps.Weather to 10_500)
  private var now = 1_764_000_000_000L
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a-race").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun registry(
    index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
    limits: AiAssistResultLimits = AiAssistResultLimits(),
    schedule: (Long, () -> Unit) -> (() -> Unit) = { _, _ -> {} },
    grant: (String, String) -> Unit = { _, _ -> },
    revoke: (String, String) -> Unit = { _, _ -> },
  ) = AiAssistResultRegistry("dev.pampa.pampai.ai.result", dir, index, uidOf = { uids[it] }, grant = grant, revoke = revoke, limits = limits, clock = { now }, schedule = schedule)

  private fun AiAssistResultRegistry.put(pkg: String, kind: String, size: Int, opId: String? = null): AiAssistResult {
    val f = newFile(kind)
    f.writeBytes(ByteArray(size) { it.toByte() })
    return publish(pkg, kind, "image/png", f, opId = opId)
  }

  private fun files() = dir.walkTopDown().filter { it.isFile }.count()

  private val policy = AiAssistPolicy(
    mapOf(gallery to AiAssistPolicy.Entry(gallery, "Galleria", AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeImages)),
  )

  private fun TestScope.host(results: AiAssistResultRegistry, consents: AiAssistConsentStore) = AiAssistHost(
    ScriptedExecutor { _, _ -> }, consents, policy, scope = this, io = StandardTestDispatcher(testScheduler),
    texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results,
  )

  private fun consents() = allowedConsents().apply { setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed) }

  // ── 1 · N1, N1b ───────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `1 la pulizia che arriva mentre un risultato pagato si pubblica non cancella il suo file`() {
    val durable = InMemoryAiAssistResultIndex()
    var fail = true
    val flaky = object : AiAssistResultIndex by durable {
      override fun all(): List<AiAssistResultRecord> = if (fail) throw IllegalStateException("occupato") else durable.all()
    }
    val r = registry(flaky)
    r.sweep(startup = true) // l'indice non si legge: si riprovera' alla pulizia dopo
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(64)) }
    val prepared = r.prepare(gallery, AiAssistResult.KindEdit, "image/png", f)
    fail = false
    r.sweep() // un tempo qualunque: l'indice ora si legge, e la pulizia dei file senza voce gira
    assertTrue("il file preparato c'e' ancora", prepared.file.exists())
    val result = r.commit(prepared)
    assertEquals(64, r.open(result.id, uids.getValue(gallery)).length())
  }

  @Test fun `1 la prima pulizia d'avvio non cancella un'immagine preparata e non ancora visibile`() {
    val broken = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun all(): List<AiAssistResultRecord> = throw IllegalStateException("occupato")
    }
    val r = registry(broken)
    val f = r.newFile(AiAssistResult.KindImage).apply { writeBytes(ByteArray(64)) }
    val prepared = r.prepare(keyboard, AiAssistResult.KindImage, "image/png", f)
    r.sweep(startup = true)
    assertTrue(prepared.file.exists())
    assertNotNull(r.commit(prepared))
    // Un risultato scartato (o pubblicato) non resta fra i «nati qui»: la pulizia dopo lo vede come gli altri.
    val g = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(4)) }
    val other = r.prepare(gallery, AiAssistResult.KindEdit, "image/png", g)
    r.discard(other.file, other.reservation)
    assertFalse(other.file.exists())
  }

  // ── 2 · N3 e la revoca durante la scrittura dell'indice ─────────────────────────────────────────────────────

  /** Un indice che ci mette [millis] a scrivere, e dice quando ha cominciato. */
  private class SlowIndex(val millis: Long, val inner: AiAssistResultIndex = InMemoryAiAssistResultIndex(), val onPut: () -> Unit = {}) : AiAssistResultIndex by inner {
    val inside = CountDownLatch(1)
    override fun put(record: AiAssistResultRecord) {
      inside.countDown()
      onPut()
      Thread.sleep(millis)
      inner.put(record)
    }
  }

  @Test fun `2 un indice lento non blocca getType, query ne' le chiamate dell'ospite`() = runTest {
    val slow = SlowIndex(1_500)
    val r = registry(slow)
    val other = r.put(keyboard, AiAssistResult.KindImage, 10)
    val host = host(r, consents())
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val publishing = Thread { host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f) }.apply { start() }
    assertTrue(slow.inside.await(5, TimeUnit.SECONDS))
    var infoMs = -1L
    var hostMs = -1L
    val ti = Thread { val t0 = System.nanoTime(); r.info(other.id, uids.getValue(keyboard)); infoMs = (System.nanoTime() - t0) / 1_000_000 }
    val th = Thread { val t1 = System.nanoTime(); host.inFlight(Apps.Weather); host.consentRefusal(gallery, setOf(AiAssistError.NeedsImageEdit)); hostMs = (System.nanoTime() - t1) / 1_000_000 }
    ti.start(); th.start(); ti.join(); th.join()
    publishing.join()
    assertTrue("getType/query aspetta $infoMs ms", infoMs in 0..400)
    assertTrue("una chiamata dell'ospite aspetta $hostMs ms", hostMs in 0..400)
    assertEquals(1, r.live(gallery))
    // Anche la pubblicazione diretta del registro scrive l'indice fuori dal lucchetto.
    val slow2 = SlowIndex(1_500)
    val r2 = AiAssistResultRegistry("x.ai.result", File(dir, "b").apply { mkdirs() }, slow2, uidOf = { uids[it] }, clock = { now })
    val img = r2.put(keyboard, AiAssistResult.KindImage, 10)
    val g = r2.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val p2 = Thread { r2.publish(gallery, AiAssistResult.KindEdit, "image/png", g) }.apply { start() }
    assertTrue(slow2.inside.await(5, TimeUnit.SECONDS))
    val t2 = System.nanoTime()
    r2.info(img.id, uids.getValue(keyboard))
    val ms2 = (System.nanoTime() - t2) / 1_000_000
    p2.join()
    assertTrue("getType durante publish diretto aspetta $ms2 ms", ms2 in 0..400)
  }

  @Test fun `2 la revoca che arriva mentre l'indice scrive toglie riga, file e niente permesso`() = runTest {
    lateinit var host: AiAssistHost
    val durable = InMemoryAiAssistResultIndex()
    var revokeInPut = false
    val idx = SlowIndex(0, durable) {
      if (revokeInPut) { revokeInPut = false; host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied) }
    }
    val grants = Collections.synchronizedList(ArrayList<String>())
    val revokes = Collections.synchronizedList(ArrayList<String>())
    val r = registry(idx, grant = { _, u -> grants += u }, revoke = { _, u -> revokes += u })
    host = host(r, consents())
    revokeInPut = true
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    try {
      host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f)
      fail("revocato mentre l'indice scriveva")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.ConsentRequired, e.error.code)
    }
    assertEquals(0, r.live(gallery))
    assertTrue("niente righe nell'indice", durable.all().isEmpty())
    assertEquals(0, files())
    assertTrue("nessun permesso rimasto", (grants.toSet() - revokes.toSet()).isEmpty())
  }

  @Test fun `2 un «no» all'app arrivato mentre il registro scrive l'indice non lascia la voce`() {
    lateinit var r: AiAssistResultRegistry
    val durable = InMemoryAiAssistResultIndex()
    var revokeInPut = false
    val idx = SlowIndex(0, durable) { if (revokeInPut) { revokeInPut = false; r.revokeAll(gallery) } }
    r = registry(idx)
    revokeInPut = true
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    try {
      r.publish(gallery, AiAssistResult.KindEdit, "image/png", f)
      fail("revocato mentre l'indice scriveva")
    } catch (e: AiAssistException) {
      assertEquals(AiAssistError.NotAuthorized, e.error.code)
    }
    assertEquals(0, r.live(gallery))
    assertTrue(durable.all().isEmpty())
    assertEquals(0, files())
  }

  // ── 3 · N2c ─────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `3 una voce rilasciata mentre l'indice si rilegge non torna come fantasma`() {
    val durable = InMemoryAiAssistResultIndex()
    var fail = true
    lateinit var r: AiAssistResultRegistry
    var releaseNow = false
    val flaky = object : AiAssistResultIndex by durable {
      override fun all(): List<AiAssistResultRecord> = if (fail) throw IllegalStateException("x") else durable.all()
    }
    r = registry(flaky)
    r.sweep(startup = true, keep = { rec ->
      if (releaseNow) { releaseNow = false; r.release(gallery, listOf(rec.id)) }
      true
    })
    val edit = r.put(gallery, AiAssistResult.KindEdit, 50, opId = "op")
    releaseNow = true
    fail = false
    r.sweep()
    assertNull(r.get(gallery, edit.id))
    assertTrue(r.forOp(gallery, "op").isEmpty())
    assertTrue(durable.all().isEmpty())
    assertEquals(0, files())
  }

  // ── 5 · N5 ─────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `5 prepare che rifiuta i suoi argomenti non lascia ne' la prenotazione ne' il temporaneo`() {
    val r = registry()
    val a = (r.admit(gallery, AiAssistResult.KindImage, 10) as AiAssistResultAdmission.Admitted).reservation
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    try { r.publish(gallery, AiAssistResult.KindEdit, "image/png", f, reservation = a); fail() } catch (e: IllegalArgumentException) { }
    assertFalse(a.active)
    assertFalse(f.exists())
    val b = (r.admit(gallery, AiAssistResult.KindEdit, 10) as AiAssistResultAdmission.Admitted).reservation
    val g = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    try { r.publish(gallery, AiAssistResult.KindEdit, "image/png", g, ttlMillis = 0, reservation = b); fail() } catch (e: IllegalArgumentException) { }
    assertFalse(b.active)
    assertFalse(g.exists())
    assertEquals(0, files())
  }

  // ── 6 · N6 e le note ────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `6 se un regrant arriva mentre la pulizia toglie il permesso scaduto, l'ultima parola e' il permesso`() {
    val events = Collections.synchronizedList(ArrayList<String>())
    lateinit var r: AiAssistResultRegistry
    var t: AiAssistResult? = null
    var once = true
    r = registry(
      limits = AiAssistResultLimits(transcriptGrantMillis = 10),
      grant = { _, _ -> events += "grant" },
      revoke = { _, _ ->
        if (once && t != null) { once = false; r.regrant(notes, t!!.id) }
        events += "revoke"
      },
    )
    t = r.put(notes, AiAssistResult.KindTranscript, 10)
    events.clear()
    now += 20
    r.sweep()
    assertEquals("il sistema deve finire col permesso dato: $events", "grant", events.last())
    assertNotNull(r.open(t!!.id, uids.getValue(notes)))
  }

  @Test fun `7 regrant non lancia se schedule lancia`() {
    var throwing = false
    val r = registry(schedule = { _, _ -> if (throwing) throw IllegalStateException("esecutore chiuso"); {} })
    val t = r.put(notes, AiAssistResult.KindTranscript, 10)
    throwing = true
    assertNotNull(r.regrant(notes, t.id))
  }

  // ── N7 · pubblicazione e revoca in parallelo, fili veri ────────────────────────────────────────────────────

  @Test fun `pubblicazione e revoca in parallelo non lasciano voci, righe, file o permessi`() = runTest {
    val idx = InMemoryAiAssistResultIndex()
    val grants = Collections.synchronizedList(ArrayList<String>())
    val revokes = Collections.synchronizedList(ArrayList<String>())
    val r = registry(idx, grant = { _, u -> grants += u }, revoke = { _, u -> revokes += u })
    val host = host(r, allowedConsents())
    var leaks = 0
    repeat(150) {
      host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
      val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(2_000)) }
      val go = CountDownLatch(1)
      val a = Thread { go.await(); runCatching { host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f) } }
      val b = Thread { go.await(); host.setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied) }
      a.start(); b.start(); go.countDown(); a.join(); b.join()
      if (r.live(gallery) != 0 || idx.all().isNotEmpty()) leaks++
    }
    assertEquals(0, leaks)
    assertEquals(0, files())
    assertTrue((grants.toSet() - revokes.toSet()).isEmpty())
  }
}
