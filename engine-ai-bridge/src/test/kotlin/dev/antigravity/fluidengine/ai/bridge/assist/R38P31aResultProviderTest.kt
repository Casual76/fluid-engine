package dev.antigravity.fluidengine.ai.bridge.assist

import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.nio.file.Files
import java.security.MessageDigest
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
 * R38 · P-31a · Il provider dei risultati di PampAI (`<pampai>.ai.result`): un file vero che si riapre e in cui si salta,
 * il permesso al solo pacchetto (e uid) che ha chiesto, i modi `once` e `ttl`, l'indice durevole delle modifiche e delle
 * trascrizioni, i tetti, la pulizia all'avvio, il lettore dell'app con l'impronta. Le prove 1–4 e 6–12 della proposta
 * (§ P-31a); le 5–5f con un **lavoratore finto** (le vere, con le ricevute e il lavoro accelerato, sono di P-32).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class R38P31aResultProviderTest {

  private val keyboard = "dev.pampa.keyboard"
  private val gallery = "dev.pampa.mycloudgallery"
  private val notes = "dev.pampa.pampanotes"
  private val uids = mapOf(keyboard to 10_200, gallery to 10_300, notes to 10_400)
  private val authority = "dev.pampa.pampai.ai.result"

  private var now = 1_764_000_000_000L
  private val timers = ManualTimers { now }
  private val granted = ArrayList<String>()
  private val revoked = ArrayList<String>()
  private val logs = ArrayList<String>()
  private lateinit var dir: File
  private val index = InMemoryAiAssistResultIndex()

  @Before fun setUp() { dir = Files.createTempDirectory("r38p31a").toFile() }

  @After fun tearDown() { TestResultProvider.registry = null; ShadowBinder.reset(); dir.deleteRecursively() }

  private fun registry(limits: AiAssistResultLimits = AiAssistResultLimits(), index: AiAssistResultIndex = this.index) = AiAssistResultRegistry(
    authority = authority,
    directory = dir,
    index = index,
    uidOf = { uids[it] },
    grant = { p, u -> granted += "$p $u" },
    revoke = { p, u -> revoked += "$p $u" },
    limits = limits,
    clock = { now },
    schedule = { d, t -> timers.schedule(d, t) },
    log = { logs += it },
  )

  private fun bytes(n: Int, seed: Int = 7): ByteArray = ByteArray(n) { ((it * 31 + seed) and 0xFF).toByte() }

  private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

  private fun AiAssistResultRegistry.put(pkg: String, kind: String, content: ByteArray, mime: String = "image/png", opId: String? = null): AiAssistResult {
    val f = newFile(kind)
    f.writeBytes(content)
    return publish(pkg, kind, mime, f, opId = opId)
  }

  private fun read(f: File): ByteArray = FileInputStream(f).use { it.readBytes() }

  private fun AiAssistResultAdmission.refusal(): AiAssistError? = (this as? AiAssistResultAdmission.Refused)?.error

  private fun gone(block: () -> Unit) {
    try { block(); fail("doveva essere result_gone") } catch (e: FileNotFoundException) { assertEquals(AiAssistError.ResultGone, e.message) }
  }

  private fun denied(block: () -> Unit) {
    try { block(); fail("doveva essere not_authorized") } catch (e: SecurityException) { assertEquals(AiAssistError.NotAuthorized, e.message) }
  }

  // ── 1 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `1 il permesso va solo a chi ha chiesto, e un altro uid non apre anche se indovina il gettone`() {
    val r = registry()
    val content = bytes(4_000)
    val result = r.put(gallery, AiAssistResult.KindEdit, content)
    assertTrue(result.uri.startsWith("content://$authority/r/"))
    assertEquals(result.id, result.uri.substringAfterLast('/'))
    assertEquals(22, result.id.length)
    assertEquals(listOf("$gallery ${result.uri}"), granted)
    assertEquals(content.size.toLong(), result.bytes)
    assertEquals(sha(content), result.sha256)
    assertEquals(now + 3_600_000L, result.expiresAtMillis)
    // Un altro uid: rifiutato anche col gettone giusto (la seconda cintura, oltre al permesso di Android).
    denied { r.open(result.id, uids.getValue(keyboard)) }
    // Chi ha chiesto apre il file vero.
    assertTrue(read(r.open(result.id, uids.getValue(gallery))).contentEquals(content))
    // L'indirizzo non dice niente del contenuto: un gettone a caso, nessun nome di file.
    assertFalse(result.uri.contains(".png") || result.uri.contains(gallery))
  }

  @Test fun `1 nel provider - solo lettura, solo l'uid della voce, tipo e OpenableColumns solo a lui`() {
    val r = registry()
    TestResultProvider.registry = r
    val provider = Robolectric.buildContentProvider(TestResultProvider::class.java).create(authority).get()
    val content = bytes(10_000)
    val result = r.put(gallery, AiAssistResult.KindEdit, content, mime = "image/jpeg")
    val uri = Uri.parse(result.uri)

    ShadowBinder.setCallingUid(uids.getValue(keyboard))
    try { provider.openFile(uri, "r"); fail("un altro uid") } catch (e: SecurityException) { }
    assertNull(provider.getType(uri))
    assertNull(provider.query(uri, null, null, null, null))

    ShadowBinder.setCallingUid(uids.getValue(gallery))
    try { provider.openFile(uri, "rw"); fail("scrittura") } catch (e: SecurityException) { }
    try { provider.openFile(uri, "w"); fail("scrittura") } catch (e: SecurityException) { }
    assertEquals("image/jpeg", provider.getType(uri))
    provider.query(uri, null, null, null, null)!!.use { c ->
      assertTrue(c.moveToFirst())
      val name = c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
      assertTrue(name, name.matches(Regex("aria-\\d+\\.jpg")))
      assertEquals(content.size.toLong(), c.getLong(c.getColumnIndexOrThrow(OpenableColumns.SIZE)))
    }
    // Un file vero: si legge e si salta (l'indice di un M4A, la fine di un JSON).
    provider.openFile(uri, "r")!!.use { pfd ->
      FileInputStream(pfd.fileDescriptor).use { input ->
        input.channel.position(9_990L)
        val tail = ByteArray(10)
        assertEquals(10, input.read(tail))
        assertTrue(tail.contentEquals(content.copyOfRange(9_990, 10_000)))
      }
    }
    // Un indirizzo d'altra forma, o di un gettone che non c'e': non trovato.
    try { provider.openFile(Uri.parse("content://$authority/r/../../etc"), "r"); fail() } catch (e: FileNotFoundException) { }
    try { provider.openFile(Uri.parse("content://$authority/r/AAAAAAAAAAAAAAAAAAAAAA"), "r"); fail() } catch (e: FileNotFoundException) { }
  }

  // ── 2 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `2 once - la seconda apertura e' result_gone e il file sparisce 30 s dopo`() {
    val r = registry()
    val result = r.put(keyboard, AiAssistResult.KindImage, bytes(2_000), mime = "image/jpeg")
    assertEquals(AiAssistResult.ModeOnce, result.mode)
    val file = r.open(result.id, uids.getValue(keyboard))
    assertTrue(file.exists())
    gone { r.open(result.id, uids.getValue(keyboard)) }
    assertTrue("il permesso si toglie alla prima lettura", revoked.contains("$keyboard ${result.uri}"))
    now += 29_000L; timers.fire(now)
    assertTrue("resta per 30 s", file.exists())
    now += 1_000L; timers.fire(now)
    assertFalse("poi sparisce", file.exists())
    // Una modifica o una trascrizione non si leggono mai «una volta sola»: sono pagate.
    val f = r.newFile(AiAssistResult.KindEdit).apply { writeBytes(bytes(10)) }
    try { r.publish(gallery, AiAssistResult.KindEdit, "image/png", f, mode = AiAssistResult.ModeOnce); fail() } catch (e: IllegalArgumentException) { }
  }

  // ── 3 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `3 ttl - aperture ripetute fino al rilascio o alla scadenza, anche dopo una lettura a meta'`() {
    val r = registry()
    val content = bytes(50_000)
    val result = r.put(gallery, AiAssistResult.KindEdit, content)
    assertEquals(AiAssistResult.ModeTtl, result.mode)
    // L'app apre, legge meta' e muore.
    FileInputStream(r.open(result.id, uids.getValue(gallery))).use { it.read(ByteArray(25_000)) }
    // Torna: riapre e legge tutto, con la stessa impronta.
    val again = read(r.open(result.id, uids.getValue(gallery)))
    assertEquals(sha(content), sha(again))
    assertTrue(read(r.open(result.id, uids.getValue(gallery))).contentEquals(content))
    // Alla scadenza (1 ora per una modifica) sparisce: result_gone, permesso tolto, file cancellato.
    val file = r.open(result.id, uids.getValue(gallery))
    now += 3_600_000L; timers.fire(now)
    gone { r.open(result.id, uids.getValue(gallery)) }
    assertTrue(revoked.contains("$gallery ${result.uri}"))
    assertFalse(file.exists())
    assertTrue(index.all().isEmpty())
  }

  // ── 4 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `4 result_release due volte non da' errore, e dopo il permesso non c'e' piu'`() {
    val r = registry()
    val result = r.put(gallery, AiAssistResult.KindEdit, bytes(100))
    val file = r.open(result.id, uids.getValue(gallery))
    // Un'altra app non rilascia (ne' vede) i risultati d'altri.
    assertEquals(0, r.release(keyboard, listOf(result.id)))
    assertTrue(file.exists())
    assertEquals(1, r.release(gallery, listOf(result.id, "gettoneCheNonCe000000")))
    assertEquals(0, r.release(gallery, listOf(result.id)))
    assertTrue(revoked.contains("$gallery ${result.uri}"))
    assertFalse(file.exists())
    gone { r.open(result.id, uids.getValue(gallery)) }
    assertNull(r.get(gallery, result.id))
    assertTrue(index.all().isEmpty())
  }

  // ── 5–5f · con un lavoratore finto ─────────────────────────────────────────────────────────────────────────

  /**
   * Il lavoratore finto delle modifiche: la ricevuta durevole passa a `editing` **prima** della chiamata al servizio,
   * all'avvio legge la ricevuta e chiude `interrupted` senza richiamare, il lavoro si accoda con la quota (DROP). E' la
   * forma che P-32 riempie con WorkManager; qui conta che il registro dei risultati la regga.
   */
  private class FakeEditWorker(val registry: AiAssistResultRegistry, val receipts: MutableMap<String, String>, val serviceCalls: IntArray) {
    /** L'accodamento: falso se Android scarta il lavoro (quota finita). */
    fun enqueue(opId: String, quota: Boolean): String {
      if (!quota) return "busy:spent=false"
      receipts[opId] = "queued"
      return "accepted"
    }

    /** Il lavoro: [die] simula la morte del processo dopo la scrittura di `editing` e prima della risposta. */
    fun run(opId: String, pkg: String, die: Boolean = false): String {
      when (receipts[opId]) {
        "editing" -> { receipts[opId] = "interrupted:spent=true"; return "failure" }
        "done" -> return "success"
        null -> return "failure"
      }
      receipts[opId] = "editing" // prima la scrittura, poi la rete
      serviceCalls[0]++
      if (die) throw IllegalStateException("processo ucciso")
      val f = registry.newFile(AiAssistResult.KindEdit).apply { writeBytes(ByteArray(64) { it.toByte() }) }
      registry.publish(pkg, AiAssistResult.KindEdit, "image/png", f, opId = opId)
      receipts[opId] = "done"
      return "success"
    }
  }

  @Test fun `5 e 5b la galleria muore durante editing - la modifica finisce, e al ritorno c'e' con un permesso nuovo`() {
    val r = registry()
    val receipts = HashMap<String, String>()
    val calls = IntArray(1)
    val worker = FakeEditWorker(r, receipts, calls)
    assertEquals("accepted", worker.enqueue("op1", quota = true))
    // La galleria muore: non tocca le modifiche (solo le immagini trovate).
    r.callerGone(gallery)
    // 5b: PampAI resta in cache, il lavoro accelerato finisce da solo.
    assertEquals("success", worker.run("op1", gallery))
    val result = r.forOp(gallery, "op1").single()
    assertEquals(1, granted.count { it == "$gallery ${result.uri}" })
    // La galleria rinasce: lo stato da' il risultato con un permesso nuovo, per tutta l'ora.
    val again = r.regrant(gallery, result.id)!!
    assertEquals(result.id, again.id)
    assertEquals(2, granted.count { it == "$gallery ${result.uri}" })
    assertEquals(64, read(r.open(result.id, uids.getValue(gallery))).size)
    assertEquals(1, calls[0])
    // Un'altra app non riceve un permesso per un risultato non suo.
    assertNull(r.regrant(keyboard, result.id))
  }

  @Test fun `5c PampAI chiusa dopo delivering - al riavvio la voce edit resta, ed entro l'ora si riconsegna`() {
    val first = registry()
    val content = bytes(300)
    val result = first.put(gallery, AiAssistResult.KindEdit, content, opId = "op2")
    // PampAI muore: un registro nuovo sulla stessa cartella e sullo stesso indice.
    now += 600_000L
    val second = registry()
    second.sweep(startup = true)
    val back = second.forOp(gallery, "op2").single()
    assertEquals(result.id, back.id)
    assertEquals(result.sha256, back.sha256)
    assertEquals(result.expiresAtMillis, back.expiresAtMillis)
    assertNotNull(second.regrant(gallery, back.id))
    assertTrue(read(second.open(back.id, uids.getValue(gallery))).contentEquals(content))
    // Dopo l'ora: niente.
    now += 3_000_000L
    second.sweep()
    assertNull(second.regrant(gallery, back.id))
  }

  @Test fun `5d e 5e PampAI uccisa durante editing - interrupted con spent, e il rilancio non richiama il servizio`() {
    val r = registry()
    val receipts = HashMap<String, String>()
    val calls = IntArray(1)
    FakeEditWorker(r, receipts, calls).let { w ->
      assertEquals("accepted", w.enqueue("op3", quota = true))
      try { w.run("op3", gallery, die = true); fail() } catch (e: IllegalStateException) { }
    }
    // 5e: WorkManager rilancia il lavoratore in un processo nuovo: legge `editing` e chiude, senza richiamare.
    val reborn = registry().also { it.sweep(startup = true) }
    assertEquals("failure", FakeEditWorker(reborn, receipts, calls).run("op3", gallery))
    assertEquals("interrupted:spent=true", receipts["op3"])
    assertEquals("una sola chiamata al servizio in tutto", 1, calls[0])
    assertEquals(0, reborn.live(gallery))
  }

  @Test fun `5f quota dei lavori accelerati finita - busy con spent false, e niente parte dopo`() {
    val r = registry()
    val receipts = HashMap<String, String>()
    val calls = IntArray(1)
    val w = FakeEditWorker(r, receipts, calls)
    assertEquals("busy:spent=false", w.enqueue("op4", quota = false))
    assertNull(receipts["op4"])
    assertEquals("failure", w.run("op4", gallery))
    assertEquals(0, calls[0])
    assertEquals(0, r.live(gallery))
  }

  // ── 6 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `6 Notes muore e rinasce fra due stati - il risultato c'e' ancora, con un permesso nuovo`() {
    val r = registry()
    val json = """{"segments":[]}""".toByteArray()
    val result = r.put(notes, AiAssistResult.KindTranscript, json, mime = "application/json", opId = "job1")
    assertEquals(now + 7L * 86_400_000L, result.expiresAtMillis)
    r.callerGone(notes)
    // Il permesso dura 10 minuti; il file resta fino al rilascio o 7 giorni.
    now += 600_000L; timers.fire(now); r.sweep()
    assertTrue(revoked.contains("$notes ${result.uri}"))
    denied { r.open(result.id, uids.getValue(notes)) }
    // Notes rinasce e chiede lo stato: un permesso nuovo, e il file si legge.
    assertNotNull(r.regrant(notes, result.id))
    assertTrue(read(r.open(result.id, uids.getValue(notes))).contentEquals(json))
  }

  // ── 7 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `7 la morte della tastiera cancella le sue immagini trovate e toglie i permessi`() {
    val r = registry()
    val image = r.put(keyboard, AiAssistResult.KindImage, bytes(100), mime = "image/jpeg")
    val thumb = r.put(keyboard, AiAssistResult.KindThumb, bytes(50), mime = "image/jpeg")
    val edit = r.put(keyboard, AiAssistResult.KindEdit, bytes(80))
    val other = r.put(gallery, AiAssistResult.KindThumb, bytes(40), mime = "image/jpeg")
    r.callerGone(keyboard)
    assertTrue(revoked.contains("$keyboard ${image.uri}"))
    assertTrue(revoked.contains("$keyboard ${thumb.uri}"))
    gone { r.open(image.id, uids.getValue(keyboard)) }
    gone { r.open(thumb.id, uids.getValue(keyboard)) }
    // Una modifica (pagata) resta; le immagini di un'altra app pure.
    assertNotNull(r.get(keyboard, edit.id))
    assertNotNull(r.get(gallery, other.id))
    assertEquals(2, dir.walkTopDown().count { it.isFile })
  }

  // ── 8 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `8 un byte cambiato da' file_changed nel cliente, e il file dell'app non si scrive`() {
    val r = registry()
    val content = bytes(5_000)
    val result = r.put(gallery, AiAssistResult.KindEdit, content)
    val ref = AiAssistResultRef.of(result.json(now))!!
    assertEquals(result.id, ref.id)
    assertEquals(3_600_000L, ref.expiresInMillis)

    // Letto bene: il file dell'app e' intero.
    val target = File(dir, "app/copia.png")
    assertNull(AiAssistResultCopy.copyTo(ref, r.open(result.id, uids.getValue(gallery)).inputStream(), target))
    assertTrue(target.readBytes().contentEquals(content))

    // Un byte cambiato nel file di PampAI: file_changed (il motivo «result»), e niente scritto.
    val file = r.open(result.id, uids.getValue(gallery))
    file.writeBytes(content.copyOf().also { it[123] = (it[123] + 1).toByte() })
    val bad = File(dir, "app/rovinata.png")
    val error = AiAssistResultCopy.copyTo(ref, file.inputStream(), bad)!!
    assertEquals(AiAssistError.FileChanged, error.code)
    assertEquals(AiAssistError.ReasonResult, error.reason)
    assertFalse(bad.exists())
    assertEquals(0, File(dir, "app").listFiles()!!.count { it.name != "copia.png" })
    // Un byte in piu' o in meno: lo stesso. Oltre il tetto dell'app: too_large, prima di leggere tutto.
    file.writeBytes(content + byteArrayOf(1))
    assertEquals(AiAssistError.FileChanged, AiAssistResultCopy.copyTo(ref, file.inputStream(), bad)!!.code)
    file.writeBytes(content)
    assertEquals(AiAssistError.TooLarge, AiAssistResultCopy.copyTo(ref, file.inputStream(), bad, maxBytes = 1_000)!!.code)
    assertFalse(bad.exists())
    // La frase dice del risultato, non del file mandato dall'app.
    assertEquals("Il risultato di Aria è arrivato rovinato: riprova", error.message("it"))
    assertEquals("Aria's result arrived damaged: try again", error.message("en"))
    // E un riferimento con un indirizzo d'altra forma non si legge nemmeno.
    assertNull(AiAssistResultRef.of(result.json(now).let { j -> kotlinx.serialization.json.JsonObject(j + ("uri" to kotlinx.serialization.json.JsonPrimitive("content://altro.ai.attach/f/${result.id}"))) }))
  }

  @Test fun `8 il lettore dell'app apre solo gli indirizzi del provider di PampAI`() {
    fun check(uri: String, id: String) = AiAssistResultReader.checkUri("dev.pampa.pampai", uri, id)
    assertNull(check("content://dev.pampa.pampai.ai.result/r/AAAAAAAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAA"))
    assertEquals(AiAssistError.NotAuthorized, check("content://dev.pampa.altra.ai.result/r/AAAAAAAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAA")!!.code)
    assertEquals(AiAssistError.NotAuthorized, check("content://dev.pampa.pampai.ai.result/r/AAAAAAAAAAAAAAAAAAAAAA", "BBBBBBBBBBBBBBBBBBBBBB")!!.code)
    assertEquals(AiAssistError.NotAuthorized, check("file:///data/data/dev.pampa.pampai/x", "AAAAAAAAAAAAAAAAAAAAAA")!!.code)
  }

  // ── 9 ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `9 all'avvio restano solo le trascrizioni dei lavori vivi e le modifiche nella loro ora`() {
    val first = registry()
    val liveEdit = first.put(gallery, AiAssistResult.KindEdit, bytes(10), opId = "vivo")
    now -= 4_000_000L
    val oldEdit = first.put(gallery, AiAssistResult.KindEdit, bytes(11), opId = "vecchio")
    now += 4_000_000L
    val liveJob = first.put(notes, AiAssistResult.KindTranscript, bytes(12), mime = "application/json", opId = "lavoroVivo")
    val deadJob = first.put(notes, AiAssistResult.KindTranscript, bytes(13), mime = "application/json", opId = "lavoroMorto")
    val noFile = first.put(notes, AiAssistResult.KindTranscript, bytes(14), mime = "application/json", opId = "senzaFile")
    val image = first.put(keyboard, AiAssistResult.KindImage, bytes(15), mime = "image/jpeg")
    first.open(noFile.id, uids.getValue(notes)).delete()
    // Un file senza voce e un temporaneo lasciato a meta' da una caduta.
    File(dir, "edit").mkdirs(); File(dir, "edit/orfano").writeBytes(bytes(9))
    first.newFile(AiAssistResult.KindTranscript).writeBytes(bytes(9))

    val second = registry()
    second.sweep(startup = true) { it.opId != "lavoroMorto" }
    assertNotNull(second.get(gallery, liveEdit.id))
    assertNull(second.get(gallery, oldEdit.id))
    assertNotNull(second.get(notes, liveJob.id))
    assertNull(second.get(notes, deadJob.id))
    assertNull(second.get(notes, noFile.id))
    assertNull("le immagini trovate stanno in memoria: all'avvio si cancellano", second.get(keyboard, image.id))
    assertEquals(setOf(liveEdit.id, liveJob.id), index.all().map { it.id }.toSet())
    assertEquals(2, dir.walkTopDown().count { it.isFile })
  }

  // ── 10 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `10 oltre il tetto delle voci si tolgono le immagini trovate piu' vecchie, mai una modifica`() {
    val r = registry(AiAssistResultLimits(maxPerApp = 4))
    val i1 = r.put(keyboard, AiAssistResult.KindImage, bytes(10), mime = "image/jpeg"); now += 1
    val edit = r.put(keyboard, AiAssistResult.KindEdit, bytes(10)); now += 1
    val i2 = r.put(keyboard, AiAssistResult.KindThumb, bytes(10), mime = "image/jpeg"); now += 1
    val i3 = r.put(keyboard, AiAssistResult.KindImage, bytes(10), mime = "image/jpeg"); now += 1
    val i4 = r.put(keyboard, AiAssistResult.KindImage, bytes(10), mime = "image/jpeg")
    assertNull("la piu' vecchia se ne va", r.get(keyboard, i1.id))
    assertTrue(revoked.contains("$keyboard ${i1.uri}"))
    listOf(edit, i2, i3, i4).forEach { assertNotNull(r.get(keyboard, it.id)) }
    assertEquals(4, r.live(keyboard))
    // Con le immagini che si possono togliere, un lavoro nuovo passa.
    assertTrue(r.admit(keyboard, AiAssistResult.KindEdit, 0) is AiAssistResultAdmission.Admitted)
  }

  @Test fun `10 con le sole modifiche e trascrizioni oltre il tetto, un lavoro nuovo si rifiuta`() {
    val r = registry(AiAssistResultLimits(maxPerApp = 2, maxBytesPerApp = 1_000, maxBytesTotal = 1_500))
    r.put(notes, AiAssistResult.KindTranscript, bytes(100), mime = "application/json")
    r.put(notes, AiAssistResult.KindTranscript, bytes(100), mime = "application/json")
    assertEquals(AiAssistError.QueueFull, r.admit(notes, AiAssistResult.KindTranscript, 0).refusal()!!.code)
    assertEquals(AiAssistError.NoSpace, r.admit(notes, AiAssistResult.KindEdit, 0).refusal()!!.code)
    assertEquals(AiAssistError.NoSpace, r.admit(notes, AiAssistResult.KindImage, 0).refusal()!!.code)
    // Lo spazio: per app...
    assertEquals(AiAssistError.NoSpace, r.admit(gallery, AiAssistResult.KindEdit, bytes = 1_001).refusal()!!.code)
    // ...e in tutto: le sole trascrizioni oltre il tetto non si tolgono mai, un lavoro nuovo dà no_space.
    r.put(gallery, AiAssistResult.KindTranscript, bytes(900), mime = "application/json")
    assertEquals(AiAssistError.NoSpace, r.admit(keyboard, AiAssistResult.KindEdit, bytes = 500).refusal()!!.code)
    // Le immagini trovate di un'altra app si tolgono per fare posto.
    r.put(keyboard, AiAssistResult.KindImage, bytes(300), mime = "image/jpeg")
    assertNull(r.admit(keyboard, AiAssistResult.KindEdit, bytes = 300).refusal())
    assertEquals(AiAssistError.QueueFull, r.admit(notes, AiAssistResult.KindTranscript, 0).refusal()!!.code)
    assertEquals("Aspetta che finisca un'altra trascrizione", r.admit(notes, AiAssistResult.KindTranscript, 0).refusal()!!.message("it"))
  }

  // ── la revoca e la scadenza ───────────────────────────────────────────────────────────────────────────────

  @Test fun `la revoca del consenso toglie i risultati del suo bisogno, o tutti col no all'app`() {
    val r = registry()
    val edit = r.put(gallery, AiAssistResult.KindEdit, bytes(10))
    val image = r.put(gallery, AiAssistResult.KindImage, bytes(10), mime = "image/jpeg")
    val transcript = r.put(gallery, AiAssistResult.KindTranscript, bytes(10), mime = "application/json")
    r.revoke(gallery, AiAssistConsentNeeds.resultKinds(AiAssistError.NeedsImageEdit))
    assertNull(r.get(gallery, edit.id))
    assertNotNull(r.get(gallery, image.id))
    r.revokeAll(gallery)
    assertNull(r.get(gallery, image.id))
    assertNull(r.get(gallery, transcript.id))
    assertEquals(0, dir.walkTopDown().count { it.isFile })
    assertTrue(index.all().isEmpty())
  }

  // ── 12 ─────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `12 nessun indirizzo, gettone o file nei registri e nei toString`() {
    val r = registry()
    val results = listOf(
      r.put(gallery, AiAssistResult.KindEdit, bytes(10), opId = "op9"),
      r.put(keyboard, AiAssistResult.KindImage, bytes(10), mime = "image/jpeg"),
      r.put(notes, AiAssistResult.KindTranscript, bytes(10), mime = "application/json"),
    )
    r.open(results[1].id, uids.getValue(keyboard))
    r.regrant(gallery, results[0].id)
    r.release(gallery, listOf(results[0].id))
    r.callerGone(keyboard)
    r.admit(notes, AiAssistResult.KindTranscript, 0)
    now += 8L * 86_400_000L; timers.fire(now); r.sweep(startup = true)
    assertTrue("qualcosa si registra", logs.isNotEmpty())
    val texts = logs + results.map { it.toString() } + results.map { AiAssistResultRef.of(it.json(now))!!.toString() } +
      index.all().map { it.toString() } + listOf(AiAssistResultRecord("tok", gallery, 1, "edit", "image/png", "edit/nome", 1, "a".repeat(64), "ttl", 0, 1).toString())
    for (t in texts) {
      results.forEach { res ->
        assertFalse("indirizzo in: $t", t.contains(res.uri) || t.contains(authority))
        assertFalse("gettone in: $t", t.contains(res.id))
      }
      assertFalse("percorso in: $t", t.contains(dir.path) || t.contains("edit/nome"))
      assertFalse("gettone in: $t", t.contains("tok,") || t.contains("=tok"))
    }
  }
}

/** Il provider dei risultati delle prove: il registro e' quello della prova. */
class TestResultProvider : AiAssistResultProvider() {
  override fun registry(): AiAssistResultRegistry = Companion.registry ?: error("nessun registro")

  companion object {
    @JvmStatic var registry: AiAssistResultRegistry? = null
  }
}
