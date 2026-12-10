package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import java.nio.file.Files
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
import org.junit.Before
import org.junit.Test

/**
 * R38 · P-31a, terzo seguito della revisione (`e226c84e`, sonde P1–P6) · **La pubblicazione a tre tempi nei casi rari.**
 * Una voce scaduta tolta in `reveal` non fa scrivere Room sotto il lucchetto dell'ospite (P1); la rilettura dell'indice fra
 * `stage` e `reveal` non riprende la riga appena scritta ne' cancella il file in pubblicazione (P2, P2b); un registro del
 * consenso che lancia non lascia la pubblicazione aperta (P3, P3b); il «no» a un altro bisogno non fa perdere un risultato
 * pagato (P4); la rilettura fra la rimozione e la sistemazione di una voce non la riprende (P5); le prenotazioni scadono con
 * un orologio che non salta (P6).
 */
class R38P31aStagingTest {
  private val gallery = Apps.School
  private val keyboard = "dev.pampa.keyboard"
  private val uids = mapOf(keyboard to 10_200, gallery to 10_300, Apps.Weather to 10_500)
  private var now = 1_764_000_000_000L
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a-staging").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  private fun registry(
    index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
    revoke: (String, String) -> Unit = { _, _ -> },
    limits: AiAssistResultLimits = AiAssistResultLimits(),
    directory: File = dir,
  ) = AiAssistResultRegistry("dev.pampa.pampai.ai.result", directory, index, uidOf = { uids[it] }, revoke = revoke, limits = limits, clock = { now })

  private fun AiAssistResultRegistry.put(pkg: String, kind: String, size: Int, opId: String? = null): AiAssistResult {
    val f = newFile(kind)
    f.writeBytes(ByteArray(size))
    return publish(pkg, kind, "image/png", f, opId = opId)
  }

  private fun files(d: File = dir) = d.walkTopDown().filter { it.isFile }.count()

  private val policy = AiAssistPolicy(
    mapOf(gallery to AiAssistPolicy.Entry(gallery, "Galleria", AiAssistPolicy.AllScopes + AiAssistPolicy.ScopeImageEdit + AiAssistPolicy.ScopeImages)),
  )

  private fun TestScope.host(results: AiAssistResultRegistry, consents: AiAssistConsentStore) = AiAssistHost(
    ScriptedExecutor { _, _ -> }, consents, policy, scope = this, io = StandardTestDispatcher(testScheduler),
    texts = AiAssistTextChats(InMemoryAiAssistChatStore()), results = results,
  )

  private fun consents() = allowedConsents().apply { setNeedConsent(gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed) }

  /** Un indice dove [flaky] fa fallire la lettura (Room occupato all'avvio). */
  private class FlakyIndex(val durable: InMemoryAiAssistResultIndex = InMemoryAiAssistResultIndex()) : AiAssistResultIndex by durable {
    var fail = true
    override fun all(): List<AiAssistResultRecord> = if (fail) throw IllegalStateException("occupato") else durable.all()
  }

  // ── P1 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P1 una voce scaduta tolta durante la pubblicazione non fa scrivere Room sotto il lucchetto dell'ospite`() = runTest {
    val inside = CountDownLatch(1)
    var slowRemove = false
    var removedAfterPublish = false
    val slow = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun remove(id: String) {
        if (slowRemove) { inside.countDown(); Thread.sleep(1_500); removedAfterPublish = true }
      }
    }
    val r = registry(slow)
    r.put(gallery, AiAssistResult.KindEdit, 10, opId = "vecchia")
    now += 3_600_001L // la modifica e' scaduta, e nessuna pulizia e' passata
    slowRemove = true
    val host = host(r, consents())
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val t = Thread { host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f) }.apply { start() }
    assertTrue("la riga scaduta si toglie", inside.await(5, TimeUnit.SECONDS))
    Thread.sleep(50)
    val t0 = System.nanoTime()
    host.inFlight(Apps.Weather)
    val hostMs = (System.nanoTime() - t0) / 1_000_000
    t.join()
    assertTrue("una chiamata dell'ospite aspetta $hostMs ms", hostMs < 400)
    assertTrue(removedAfterPublish)
    assertEquals(1, r.live(gallery))
  }

  // ── P2, P2b ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P2 la rilettura dell'indice fra stage e reveal non riprende la riga, e la revoca in mezzo vale`() {
    val idx = FlakyIndex()
    val r = registry(idx)
    r.sweep(startup = true)
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(20)) }
    val p = r.prepare(gallery, AiAssistResult.KindEdit, "image/png", f, opId = "op", need = AiAssistError.NeedsImageEdit)
    val s = r.stage(p)
    r.revokeNeed(gallery, AiAssistError.NeedsImageEdit) // la revoca arriva mentre la riga e' scritta
    idx.fail = false
    r.sweep() // la rilettura riprova
    assertNull("niente voce ripresa dalla riga in pubblicazione", r.get(gallery, p.record.id))
    val out = r.reveal(s)
    assertTrue(out is AiAssistResultRegistry.Revealed.Rejected)
    r.abandon(s)
    assertNull(r.get(gallery, p.record.id))
    assertTrue(r.forOp(gallery, "op").isEmpty())
    assertEquals(0, r.live(gallery))
    assertEquals(0, files())
    assertTrue(idx.durable.all().isEmpty())
  }

  @Test fun `P2b la rilettura con keep falso non cancella il file in pubblicazione`() {
    val idx = FlakyIndex()
    val r = registry(idx)
    r.sweep(startup = true, keep = { false })
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(20)) }
    val p = r.prepare(gallery, AiAssistResult.KindEdit, "image/png", f)
    val s = r.stage(p)
    idx.fail = false
    r.sweep()
    assertTrue(p.file.exists())
    assertEquals(1, idx.durable.all().size)
    val out = r.reveal(s)
    assertTrue(out is AiAssistResultRegistry.Revealed.Ok)
    assertEquals(20, r.open(p.record.id, uids.getValue(gallery)).length())
  }

  // ── P3, P3b ────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P3 un registro del consenso che lancia non lascia la pubblicazione aperta`() = runTest {
    val idx = InMemoryAiAssistResultIndex()
    val inner = consents()
    var boom = false
    val throwing = object : AiAssistConsentStore by inner {
      override fun needConsent(packageName: String, need: String): AiAssistConsentState =
        if (boom) throw IllegalStateException("db") else inner.needConsent(packageName, need)
    }
    val r = registry(idx)
    val host = host(r, throwing)
    val res = (r.admit(gallery, AiAssistResult.KindEdit, 10) as AiAssistResultAdmission.Admitted).reservation
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    boom = true
    val out = runCatching { host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f, reservation = res) }
    boom = false
    assertTrue(out.exceptionOrNull() is IllegalStateException)
    assertTrue("niente riga", idx.all().isEmpty())
    assertEquals("niente file", 0, files())
    assertFalse("niente prenotazione", res.active)
    val staging = AiAssistResultRegistry::class.java.getDeclaredField("staging").apply { isAccessible = true }.get(r) as List<*>
    assertTrue("nessuna pubblicazione aperta", staging.isEmpty())
    // P3b · le revoche dopo non si accumulano, e al riavvio la voce mai verificata non c'e'.
    repeat(5) { r.revokeAll("altro.$it") }
    val revocations = AiAssistResultRegistry::class.java.getDeclaredField("revocations").apply { isAccessible = true }.get(r) as List<*>
    assertTrue(revocations.isEmpty())
    val restarted = registry(idx).also { it.sweep(startup = true) }
    assertEquals(0, restarted.live(gallery))
  }

  // ── P4 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P4 il no a un altro bisogno durante la scrittura dell'indice non fa perdere un risultato pagato`() = runTest {
    lateinit var host: AiAssistHost
    var hook = true
    val idx = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun put(record: AiAssistResultRecord) {
        if (hook) { hook = false; host.setPageConsent(gallery, AiAssistConsentState.Denied) }
      }
    }
    val r = registry(idx)
    host = host(r, consents())
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val result = host.publishResult(gallery, AiAssistError.NeedsImageEdit, AiAssistResult.KindEdit, "image/png", f)
    assertNotNull(r.get(gallery, result.id))
    assertEquals(1, files())
    // Il «no» al bisogno della voce (o a quello che lo contiene) la ferma ancora.
    var hook2 = true
    val idx2 = object : AiAssistResultIndex by InMemoryAiAssistResultIndex() {
      override fun put(record: AiAssistResultRecord) {
        if (hook2) { hook2 = false; host2.setNeedConsent(gallery, AiAssistError.NeedsImages, AiAssistConsentState.Denied) }
      }
      lateinit var host2: AiAssistHost
    }
    val d2 = File(dir, "b").apply { mkdirs() }
    val r2 = registry(idx2, directory = d2)
    val host2 = host(r2, consents().apply {
      setNeedConsent(gallery, AiAssistError.NeedsImages, AiAssistConsentState.Allowed)
      setNeedConsent(gallery, AiAssistError.NeedsGallery, AiAssistConsentState.Allowed)
    })
    idx2.host2 = host2
    // Un tipo pagato, cosi' la riga dell'indice si scrive (e il «no» arriva proprio mentre si scrive).
    val g = r2.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(10)) }
    val refused = runCatching { host2.publishResult(gallery, AiAssistError.NeedsGallery, AiAssistResult.KindEdit, "image/png", g) }
    assertTrue("il no alle immagini copre la galleria", refused.exceptionOrNull() is AiAssistException)
    assertEquals(0, files(d2))
  }

  // ── P5 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P5 la rilettura fra la rimozione e la sistemazione di una voce non la riprende`() {
    val idx = FlakyIndex()
    lateinit var r: AiAssistResultRegistry
    var hook = false
    r = registry(idx, revoke = { _, _ -> if (hook) { hook = false; idx.fail = false; r.sweep() } })
    r.sweep(startup = true)
    val e = r.put(gallery, AiAssistResult.KindEdit, 30, opId = "op")
    hook = true
    assertEquals(1, r.release(gallery, listOf(e.id)))
    assertNull(r.get(gallery, e.id))
    assertTrue(r.forOp(gallery, "op").isEmpty())
    assertEquals(0, files())
    assertTrue(idx.durable.all().isEmpty())
  }

  // ── P6 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `P6 una prenotazione non scade perche' l'ora del telefono salta`() {
    val r = registry(limits = AiAssistResultLimits(maxPerApp = 1))
    val a = (r.admit(gallery, AiAssistResult.KindTranscript, 10) as AiAssistResultAdmission.Admitted).reservation
    now += 36L * 3_600_000L // l'ora dell'epoca salta in avanti (cambio di fuso, ora di rete)
    assertTrue(a.active)
    assertTrue(r.admit(gallery, AiAssistResult.KindTranscript, 10) is AiAssistResultAdmission.Refused)
    val fa = r.newFile(AiAssistResult.KindTranscript).apply { writeBytes(ByteArray(10)) }
    r.publish(gallery, AiAssistResult.KindTranscript, "application/json", fa, reservation = a)
    assertEquals(1, r.live(gallery))
  }
}
