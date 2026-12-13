package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.bridge.assist.testing.FakeAiAssistImageEditor
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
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
 * R38 · P-32 · **`assist_image_edit`**: la modifica delle foto con la maschera (proposta § P-32, Allegato A).
 *
 * Le prove di P-32 § 11 (1–16), quelle dell'Allegato A § 10 che toccano l'engine, e le 5–5f di P-31a con le ricevute vere
 * e il lavoro accelerato finto: la galleria che muore durante `editing`, PampAI chiusa dopo `delivering`, PampAI uccisa
 * durante `editing`, il lavoratore rilanciato (una sola chiamata al servizio finto) e la quota finita. In piu' il registro
 * del consenso di prima (fail-closed, aggiunte § C) e i blocchi nuovi di [AiAssistStatus].
 */
class R38P32ImageEditTest {
  private lateinit var dir: File

  @Before fun setUp() { dir = Files.createTempDirectory("r38p32").toFile() }

  @After fun tearDown() { dir.deleteRecursively() }

  /** Manda, poi segue fino alla fine. */
  private suspend fun AiAssistClient.edit(request: AiAssistImageEditRequest): AiAssistImageEditProgress =
    when (val s = editImage(request)) {
      is AiAssistImageEditStart.Refused -> AiAssistImageEditProgress(request.opId, error = s.error)
      is AiAssistImageEditStart.Started -> observeImageEdit(request.opId).toList().last()
    }

  private fun small() = P32.png(64, 48)

  // ── negoziazione e scope (A § 10, 1–6) ────────────────────────────────────────────────────────────────────

  @Test fun `1-4 negoziazione - la capacita' col pezzo, e senza nessun indirizzo creato`() = runTest {
    val kit = P32Kit(this, dir)
    val agreed = AiAssistProtocol.agreement(kit.host.negotiate(AiAssistProtocol.negotiationRequest(AiAssistFeatures.Known)))!!
    assertTrue(agreed.has(AiAssistFeatures.ImageEdit))
    assertEquals(1, agreed.features[AiAssistProtocol.CAP_IMAGE_EDIT])
    assertTrue("porta risultati: result_release c'e'", agreed.results)
    // Un client di F9.13 (4, 3): niente.
    assertFalse(AiAssistProtocol.CAP_IMAGE_EDIT in AiAssistProtocol.agreement(kit.host.negotiate(AiAssistProtocol.negotiationRequestV4()))!!.capabilities)
    // Un blocco di versione sconosciuta vale assente.
    val future = AiAssistProtocol.parse("""{"protocol":5,"capabilities":["assist","assist_history","assist_image_edit"],"imageEdit":{"version":9}}""")
    assertFalse(AiAssistProtocol.agreement(future, AiAssistFeatures.Known)!!.has(AiAssistFeatures.ImageEdit))

    // Un PampAI senza il pezzo: «Aggiorna PampAI», nessun indirizzo creato, nessun image_edit sul filo.
    val old = P32Kit(this, File(dir, "old"), withPart = false)
    val r = old.client().editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.NeedsUpdate, r.error.code)
    assertEquals(setOf(AiAssistError.NeedsImageEdit), r.error.needs)
    assertEquals("Per modificare le foto con Aria, PampAI va aggiornata", r.error.message("it"))
    assertEquals(0, old.offered)
    assertFalse(AiAssistImageEdit.MethodEdit in old.methods)
    assertEquals(AiAssistImageEdit.ActionUpdate, AiAssistImageEdit.actionFor(r.error))
    // E un image_edit mandato a mano a un ospite di prima: «metodo sconosciuto», niente letto.
    val raw = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, old.host, P32.caller(P32.Gallery), JsonObject(emptyMap()), null)
    assertNotNull(raw.response["error"])
    assertTrue(old.opened.isEmpty())
  }

  @Test fun `5 e 42 scope - il blocco imageEdit per galleria e tastiera, niente per Notes, solo gratuiti spegne il tasto`() = runTest {
    val kit = P32Kit(this, dir)
    assertTrue(AiAssistPolicy.ScopeImageEdit in AiAssistPolicy.DEFAULT.getValue(P32.Gallery).scopes)
    assertTrue(AiAssistPolicy.ScopeImageEdit in AiAssistPolicy.DEFAULT.getValue(P32.Keyboard).scopes)
    assertFalse(AiAssistPolicy.ScopeImageEdit in AiAssistPolicy.DEFAULT.getValue(P32.Notes).scopes)
    assertFalse(AiAssistPolicy.ScopeImageEdit in AiAssistPolicy.AllScopes)

    kit.editor.caps = AiAssistImageEditCapabilities(ready = true, cost = AiAssistImageEdit.CostPaid, service = "Gemini", model = "Nano Banana 3", nativeMask = true, longSide = 2048)
    val status = kit.client().check()
    val block = status.imageEdit!!
    assertTrue(block.ready)
    assertEquals(1, block.version)
    assertEquals(AiAssistConsentState.Allowed, block.consent)
    assertEquals(AiAssistImageEdit.CostPaid, block.cost)
    assertEquals("Gemini", block.service)
    assertEquals("Nano Banana 3", block.model)
    assertTrue(block.maskAccepted && block.maskNative)
    assertEquals(20L * 1024 * 1024, block.maxBytes)
    assertEquals(50_000_000L, block.maxPixels)
    assertEquals(4L * 1024 * 1024, block.maskMaxBytes)
    assertEquals(2048, block.longSide)
    assertEquals(listOf(60_000L, 120_000L, 3_600_000L), listOf(block.transferMillis, block.editMillis, block.deliverMillis))
    assertTrue(status.blocks.containsKey("imageEdit"))
    assertTrue(AiAssistEntry.forImageEdit(status, "it").enabled)

    // Notes: non autorizzata, nessun blocco, niente letto.
    val notes = kit.client(P32.Notes)
    assertNull(notes.check().imageEdit)
    val refused = notes.editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.NotAuthorized, refused.error.code)

    // «Solo gratuiti» acceso e il catalogo del 9/12 (nessun modello d'immagine gratuito): spento col motivo e «Apri PampAI».
    kit.editor.caps = AiAssistImageEditCapabilities(ready = false, refusal = AiAssistError.ImageFreeOnly)
    val off = kit.client().check()
    assertFalse(off.imageEdit!!.ready)
    assertEquals(AiAssistError.ImageFreeOnly, off.imageEdit!!.code)
    val entry = AiAssistEntry.forImageEdit(off, "it")
    assertFalse(entry.enabled)
    assertEquals(AiAssistEntry.ActionOpen, entry.action)
    assertEquals(AiAssistError(AiAssistError.ImageFreeOnly).message("it"), entry.note)
    // Un PampAI di prima: il tasto spento con «Aggiorna PampAI».
    val old = P32Kit(this, File(dir, "old"), withPart = false)
    assertEquals(AiAssistEntry.ActionUpdate, AiAssistEntry.forImageEdit(old.client().check(), "it").action)
    advanceUntilIdle()
    assertTrue(kit.editor.calls.isEmpty())
    assertTrue(kit.opened.isEmpty())
  }

  @Test fun `6 la debug della galleria vale solo con un ospite di sviluppo`() {
    assertFalse(AiAssistPolicy().allows("${P32.Gallery}.debug", AiAssistPolicy.ScopeImageEdit))
    assertTrue(AiAssistPolicy(devBuild = true).allows("${P32.Gallery}.debug", AiAssistPolicy.ScopeImageEdit))
  }

  // ── consenso e conferma (7–9, 41, § 11.10–13) ─────────────────────────────────────────────────────────────

  @Test fun `7 la prima volta un foglio solo con app e image_edit, e il servizio non si chiama`() = runTest {
    val kit = P32Kit(this, dir, consents = InMemoryAiAssistConsentStore())
    val r = kit.client().editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.ConsentRequired, r.error.code)
    assertEquals(setOf(AiAssistError.NeedsApp, AiAssistError.NeedsImageEdit), r.error.needs)
    assertEquals(AiAssistImageEdit.ActionConsent, AiAssistImageEdit.actionFor(r.error))
    // Il foglio: un Intent solo coi due sì (P-31c).
    assertEquals(setOf(AiAssistError.NeedsApp, AiAssistError.NeedsImageEdit), r.error.needs)
    advanceUntilIdle()
    assertTrue(kit.editor.calls.isEmpty())
    assertTrue(kit.opened.isEmpty())
    assertEquals("l'indirizzo dell'app si chiude subito", 0, kit.sides.getValue(P32.Gallery).live())
  }

  @Test fun `8 consenso negato e revoche durante la modifica - via file e permessi`() = runTest {
    val denied = P32Kit(this, dir, consents = P32.consents().apply { setAppConsent(P32.Gallery, AiAssistConsentState.Denied) })
    assertEquals(AiAssistError.NotAuthorized, (denied.client().editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused).error.code)

    for ((need, code) in listOf(AiAssistError.NeedsImageEdit to AiAssistError.ConsentRequired, AiAssistError.NeedsApp to AiAssistError.NotAuthorized)) {
      val gate = CompletableDeferred<Unit>()
      val kit = P32Kit(this, File(dir, need), editor = FakeAiAssistImageEditor(script = { gate.await(); error("mai") }))
      val client = kit.client()
      val req = imageRequest(small(), 64, 48)
      assertTrue(client.editImage(req) is AiAssistImageEditStart.Started)
      runCurrent()
      assertEquals(1, kit.editor.calls.size)
      if (need == AiAssistError.NeedsApp) kit.host.setAppConsent(P32.Gallery, AiAssistConsentState.Denied)
      else kit.host.setNeedConsent(P32.Gallery, need, AiAssistConsentState.Denied)
      advanceUntilIdle()
      val p = client.imageEditStatus(req.opId)
      assertEquals(code, p.error?.code)
      assertTrue(p.spent)
      assertTrue(kit.tempsEmpty())
      assertEquals(0, kit.results.live(P32.Gallery))
    }
  }

  @Test fun `9 41 e 11-10 11-12 la conferma - a pagamento ogni volta, gratuita e fidata no, non fidata sempre, il no non spende`() = runTest {
    val kit = P32Kit(this, dir, limits = AiAssistImageEditLimits(perMinute = 100))
    val client = kit.client()
    // Gratuita e fidata: nessuna conferma.
    assertNotNull(client.edit(imageRequest(small(), 64, 48)).result)
    assertTrue(kit.editor.confirmations.isEmpty())
    // A pagamento: ogni volta (A2), anche la seconda.
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostPaid, service = "Gemini")
    assertNotNull(client.edit(imageRequest(small(), 64, 48)).result)
    assertNotNull(client.edit(imageRequest(small(), 64, 48)).result)
    assertEquals(2, kit.editor.confirmations.size)
    val c = kit.editor.confirmations.last()
    assertEquals("MyCloud Gallery vuole modificare una foto con Gemini. Può costare", c.text("it"))
    assertFalse("solo testo: niente istruzione", "persona" in c.text("it") || "persona" in c.toString())
    // Costo sconosciuto: come a pagamento.
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostUnknown)
    client.edit(imageRequest(small(), 64, 48))
    assertEquals(3, kit.editor.confirmations.size)
    // Non fidata, gratuita: chiede (l'opposto del broker delle scritture).
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostFree)
    client.edit(imageRequest(small(), 64, 48, untrusted = true))
    assertEquals(4, kit.editor.confirmations.size)
    // In secondo piano: chiede.
    client.edit(imageRequest(small(), 64, 48, origin = AiAssistOrigin.Background))
    assertEquals(5, kit.editor.confirmations.size)
    // Il no: cancelled, spent falso, nessuna chiamata in piu'.
    val calls = kit.editor.calls.size
    kit.editor.answer = { false }
    val no = client.edit(imageRequest(small(), 64, 48, untrusted = true))
    assertTrue("la copia di PampAI se ne va anche senza chiamata, e lo dice", no.imageDeleted)
    assertEquals(AiAssistError.Cancelled, no.error?.code)
    assertFalse(no.spent)
    assertTrue(no.accepted)
    assertEquals(calls, kit.editor.calls.size)
    assertTrue(kit.tempsEmpty())
  }

  @Test fun `11-11 conferma data dopo 90 s riesce, e la seconda in coda 50 s poi confermata riesce`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostPaid)
    kit.editor.answer = { delay(90_000); true }
    val client = kit.client()
    val first = client.edit(imageRequest(small(), 64, 48))
    assertNotNull("la foto era gia' letta: l'indirizzo scaduto dopo 60 s non conta", first.result)
    // La seconda: la prima lavora 50 s, la seconda e' gia' confermata e aspetta il posto in coda.
    kit.editor.answer = { true }
    kit.editor.script = { call -> delay(50_000); AiAssistImageEditOutput(call.image, call.mime, null, "S", "M", AiAssistImageEdit.CostPaid) }
    val a = imageRequest(small(), 64, 48)
    val b = imageRequest(small(), 64, 48)
    client.editImage(a)
    runCurrent()
    client.editImage(b)
    advanceTimeBy(1_000)
    assertEquals(AiAssistImageEdit.PhaseQueued, client.imageEditStatus(b.opId).phase)
    advanceUntilIdle()
    assertNotNull(client.imageEditStatus(a.opId).result)
    assertNotNull(client.imageEditStatus(b.opId).result)
  }

  @Test fun `11-13 il posto si prende dopo il sì - la tastiera lavora mentre la galleria aspetta`() = runTest {
    val kit = P32Kit(this, dir)
    val wait = CompletableDeferred<Boolean>()
    kit.editor.answer = { wait.await() }
    val gallery = kit.client()
    val g = imageRequest(small(), 64, 48, untrusted = true)
    gallery.editImage(g)
    runCurrent()
    assertTrue(gallery.imageEditStatus(g.opId).awaitingConfirmation)
    // La tastiera: senza maschera, fidata, gratuita, in primo piano.
    val kb = kit.client(P32.Keyboard).edit(imageRequest(small(), 64, 48))
    assertNotNull(kb.result)
    wait.complete(true)
    advanceUntilIdle()
    assertNotNull(gallery.imageEditStatus(g.opId).result)
  }

  // ── «Solo gratuiti» e modelli (10–12) ─────────────────────────────────────────────────────────────────────

  @Test fun `10 11 image_no_model e image_free_only prima della rete, senza aprire l'indirizzo`() = runTest {
    for (code in listOf(AiAssistError.ImageNoModel, AiAssistError.ImageFreeOnly)) {
      val kit = P32Kit(this, File(dir, code))
      kit.editor.caps = AiAssistImageEditCapabilities(ready = false, refusal = code)
      val r = kit.client().editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
      assertEquals(code, r.error.code)
      assertFalse(r.error.retryable)
      assertEquals(AiAssistImageEdit.ActionOpen, AiAssistImageEdit.actionFor(r.error))
      advanceUntilIdle()
      assertTrue(kit.opened.isEmpty())
      assertTrue(kit.editor.calls.isEmpty())
      assertEquals(0, kit.sides.getValue(P32.Gallery).live())
    }
    assertEquals("Con «Solo modelli gratuiti» acceso nessun servizio può modificare le foto. Puoi spegnerlo in PampAI: vale anche per Aria e per la trascrizione",
      AiAssistError(AiAssistError.ImageFreeOnly).message("it"))
    assertEquals("With “Free models only” on, no service can edit photos. You can turn it off in PampAI: it also applies to Aria and to transcription",
      AiAssistError(AiAssistError.ImageFreeOnly).message("en"))
    assertEquals("Nessun modello in PampAI sa modificare le foto", AiAssistError(AiAssistError.ImageNoModel).message("it"))
    assertEquals("No model in PampAI can edit photos", AiAssistError(AiAssistError.ImageNoModel).message("en"))
  }

  @Test fun `12 il modello cambia fra scope e invio - la guardia ferma all'invio, senza spendere`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.answer = { kit.editor.caps = AiAssistImageEditCapabilities(ready = false, refusal = AiAssistError.ImageFreeOnly); true }
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostPaid)
    val p = kit.client().edit(imageRequest(small(), 64, 48))
    assertEquals(AiAssistError.ImageFreeOnly, p.error?.code)
    assertFalse(p.spent)
    assertTrue(kit.editor.calls.isEmpty())
  }

  // ── la foto in arrivo (15–21) ─────────────────────────────────────────────────────────────────────────────

  @Test fun `15-20 la foto in arrivo - peso, formato, pixel, proprietario, sensibile`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val img = small()
    // Byte diversi dal dichiarato.
    val lie = AiAssistImageEditRequest("x", AiAssistImageEditInput(AiAssistFileSource.bytes(img), AiAssistFileTypes.Png, img.size + 10L, 64, 48), language = "it")
    assertEquals(AiAssistError.FileChanged, client.edit(lie).error?.code)
    // Oltre i 20 MiB dichiarati: subito, senza leggere.
    val opened = kit.opened.size
    val big = AiAssistImageEditRequest("x", AiAssistImageEditInput(AiAssistFileSource.bytes(img), AiAssistFileTypes.Png, 21L * 1024 * 1024, 64, 48), language = "it")
    val tooBig = client.editImage(big) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.FileTooLarge, tooBig.error.code)
    assertEquals(20L * 1024 * 1024, tooBig.error.maxBytes)
    assertEquals(opened, kit.opened.size)
    // I primi byte non sono del tipo dichiarato.
    assertEquals(AiAssistError.FileUnsupported, client.edit(imageRequest(img, 64, 48, mime = AiAssistFileTypes.Jpeg)).error?.code)
    // Oltre 50 MP nell'intestazione, anche se dichiarati meno.
    val header = P32.pngHeaderOnly(10_000, 6_000)
    assertEquals(AiAssistError.FileTooLarge, client.edit(imageRequest(header, 100, 60)).error?.code)
    // Un tipo che non e' una foto: subito.
    assertEquals(AiAssistError.FileUnsupported, (client.editImage(imageRequest(img, 64, 48, mime = "image/gif")) as AiAssistImageEditStart.Refused).error.code)
    // L'istruzione vuota o troppo lunga.
    assertEquals(AiAssistError.TooLarge, (client.editImage(imageRequest(img, 64, 48, instruction = "a".repeat(1_001))) as AiAssistImageEditStart.Refused).error.code)
    // Una sorgente sensibile: file_sensitive nell'app, senza indirizzo.
    val offered = kit.offered
    assertEquals(AiAssistError.FileSensitive, (client.editImage(imageRequest(img, 64, 48, sensitive = true)) as AiAssistImageEditStart.Refused).error.code)
    assertEquals(offered, kit.offered)
    // Un indirizzo d'altri (la tastiera offre, la galleria lo manda come suo): not_authorized, niente letto.
    val other = kit.sides.getValue(P32.Keyboard).offer(AiAssistFileSource.bytes(img), P32.PampAI, P32.pampai.uid)
    val json = AiAssistImageEditWire.request(imageRequest(img, 64, 48), other.uri, null)
    val before = kit.opened.size
    val out = AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, kit.host, P32.caller(P32.Gallery), json, null).response
    assertEquals(AiAssistError.NotAuthorized, AiAssistProtocol.errorOf(out)?.code)
    assertEquals(before, kit.opened.size)
    advanceUntilIdle()
    assertTrue(kit.editor.calls.isEmpty())
    assertTrue(kit.tempsEmpty())
  }

  @Test fun `21 image deleted e la cartella in vuota dopo ogni esito`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val ok = client.edit(imageRequest(small(), 64, 48))
    assertTrue(ok.imageDeleted)
    assertTrue(kit.tempsEmpty())
    kit.editor.script = { throw AiAssistException(AiAssistError(AiAssistError.ImageRefused, reason = "Il servizio dice: contenuto vietato")) }
    val refused = client.edit(imageRequest(small(), 64, 48))
    assertEquals(AiAssistError.ImageRefused, refused.error?.code)
    assertNull("la frase del servizio non si inoltra", refused.error?.reason)
    assertFalse(refused.error!!.retryable)
    assertTrue(refused.spent)
    assertTrue(kit.tempsEmpty())
    kit.editor.script = { awaitCancellation() }
    val r = imageRequest(small(), 64, 48)
    client.editImage(r)
    runCurrent()
    val cancelled = client.cancelImageEdit(r.opId)
    assertEquals(AiAssistError.Cancelled, cancelled.error?.code)
    assertTrue(cancelled.spent)
    advanceUntilIdle()
    assertTrue(kit.tempsEmpty())
    val t = client.edit(imageRequest(small(), 64, 48))
    assertEquals(AiAssistError.Timeout, t.error?.code)
    assertTrue(t.spent)
    assertTrue(kit.tempsEmpty())
  }

  // ── il ritorno (22–28) ────────────────────────────────────────────────────────────────────────────────────

  @Test fun `22-26 il risultato si riapre fino al rilascio, solo da chi ha chiesto, e sparisce alla scadenza`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val p = client.edit(imageRequest(small(), 64, 48))
    val ref = p.result!!.ref
    assertEquals(AiAssistResult.KindEdit, ref.kind)
    assertEquals(3_600_000L, ref.expiresInMillis)
    val bytes = kit.open(ref)
    assertEquals(ref.sha256, java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
    // Una lettura interrotta si rifa'.
    assertTrue(kit.open(ref).contentEquals(bytes))
    // Un altro uid no.
    try { kit.open(ref, P32.Keyboard); fail("un altro uid") } catch (e: SecurityException) { }
    // Il permesso andato solo alla galleria.
    assertEquals(setOf(P32.Gallery), kit.grants.map { it.first }.toSet())
    assertTrue(client.releaseImageEdit(p.opId))
    try { kit.open(ref); fail("rilasciato") } catch (e: FileNotFoundException) { assertEquals(AiAssistError.ResultGone, e.message) }
    assertTrue("il permesso tolto", kit.revokes.any { it.first == P32.Gallery })
    // La scadenza dell'ora.
    val q = client.edit(imageRequest(small(), 64, 48))
    advanceTimeBy(3_600_001)
    try { kit.open(q.result!!.ref); fail("scaduto") } catch (e: FileNotFoundException) { }
    assertEquals(AiAssistError.ResultGone, client.imageEditStatus(q.opId).error?.code)
  }

  @Test fun `23 impronta sbagliata - file_changed nel cliente`() = runTest {
    val kit = P32Kit(this, dir)
    val p = kit.client().edit(imageRequest(small(), 64, 48))
    val ref = p.result!!.ref
    val bad = kit.open(ref).also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
    val err = AiAssistResultCopy.copyTo(ref, bad.inputStream(), File(dir, "copia.png"))
    assertEquals(AiAssistError.FileChanged, err?.code)
    assertEquals(AiAssistError.ReasonResult, err?.reason)
  }

  @Test fun `27 28 nessun byte di immagine sul filo e il risultato senza EXIF`() = runTest {
    val kit = P32Kit(this, dir)
    val jpeg = P32.withOrientation(P32.jpeg(64, 48), 1)
    assertTrue(String(jpeg, Charsets.ISO_8859_1).contains("Exif"))
    // Il servizio risponde con un JPEG che ha l'EXIF: l'engine deve ricodificarlo comunque.
    kit.editor.script = { AiAssistImageEditOutput(P32.withOrientation(P32.jpeg(64, 48), 1), AiAssistFileTypes.Jpeg, null, "S", "M") }
    val p = kit.client().edit(imageRequest(jpeg, 64, 48, mime = AiAssistFileTypes.Jpeg))
    val out = kit.open(p.result!!.ref)
    assertFalse("nessun EXIF nel risultato", String(out, Charsets.ISO_8859_1).contains("Exif"))
    assertFalse("nessun EXIF a chi modifica", String(kit.editor.calls.single().image, Charsets.ISO_8859_1).contains("Exif"))
    assertEquals(AiAssistFileTypes.Jpeg, p.result!!.ref.mime)
    for (w in kit.wire) {
      assertTrue("ogni invio e' piccolo", w.length < 4_000)
      assertFalse("niente PNG in base64", "iVBOR" in w)
      assertFalse("niente JPEG in base64", "/9j/" in w)
      assertFalse("niente istruzione nelle risposte", "persona" in w && "instruction" !in w)
    }
  }

  // ── annullare, doppioni (29–30) ───────────────────────────────────────────────────────────────────────────

  @Test fun `29 annullare prima dell'accettazione non spende, dopo editing si`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val r = imageRequest(small(), 64, 48)
    val before = client.cancelImageEdit(r.opId)
    assertFalse(before.accepted)
    assertFalse(before.spent)
    // La stessa richiesta arrivata dopo: rifiutata prima di leggere.
    val late = client.editImage(r) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.Cancelled, late.error.code)
    assertTrue(kit.opened.isEmpty())
    assertTrue(kit.editor.calls.isEmpty())
  }

  @Test fun `30 lo stesso opId due volte - duplicate, una sola chiamata`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val r = imageRequest(small(), 64, 48)
    assertNotNull(client.edit(r).result)
    val again = imageRequest(small(), 64, 48, opId = r.opId)
    val s = client.editImage(again)
    assertTrue(s is AiAssistImageEditStart.Started && s.duplicate)
    advanceUntilIdle()
    assertEquals(1, kit.editor.calls.size)
    assertNotNull(client.imageEditStatus(r.opId).result)
  }

  // ── limiti (33–36) ────────────────────────────────────────────────────────────────────────────────────────

  @Test fun `33-36 coda e busy, sette al minuto, tetto del giorno, e le modifiche contano nelle domande`() = runTest {
    val kit = P32Kit(this, dir)
    val gate = CompletableDeferred<Unit>()
    kit.editor.script = { call -> gate.await(); AiAssistImageEditOutput(call.image, call.mime, null, "S", "M") }
    val client = kit.client()
    val a = imageRequest(small(), 64, 48)
    val b = imageRequest(small(), 64, 48)
    client.editImage(a); runCurrent()
    client.editImage(b); runCurrent()
    assertEquals(AiAssistImageEdit.PhaseQueued, client.imageEditStatus(b.opId).phase)
    val c = client.editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.Busy, c.error.code)
    // Le domande: la galleria ha 2 posti, gia' presi dalle modifiche in corso.
    assertEquals(2, kit.host.inFlight(P32.Gallery))
    val ask = kit.host.ask(P32.caller(P32.Gallery), askJson(AiAssistRequest(AiAssistTask.answer("ciao"))), null)
    assertEquals(AiAssistError.Busy, ask.response.errorCode())
    gate.complete(Unit)
    advanceUntilIdle()
    // Sei partenze al minuto: la settima aspetta, con retryAfterMillis.
    val fresh = P32Kit(this, File(dir, "f"))
    val fc = fresh.client()
    repeat(6) { assertNotNull(fc.edit(imageRequest(small(), 64, 48)).result) }
    val seventh = fc.editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.LimitReached, seventh.error.code)
    assertNotNull(seventh.error.retryAfterMillis)
    // Il tetto del giorno (qui 7, come lo imposta PampAI).
    fresh.editor.caps = fresh.editor.caps.copy(perDay = 7)
    advanceTimeBy(61_000)
    assertNotNull(fc.edit(imageRequest(small(), 64, 48)).result)
    advanceTimeBy(61_000)
    val day = fc.editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.LimitReached, day.error.code)
    assertTrue(day.error.retryAfterMillis!! > 60_000)
  }

  // ── privacy (37–39) ───────────────────────────────────────────────────────────────────────────────────────

  @Test fun `37-39 toString senza istruzione ne' indirizzi, e la frase del servizio non esce`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = { call ->
      assertFalse("togli la persona" in call.toString())
      assertFalse("content://" in call.toString())
      throw AiAssistException(AiAssistError(AiAssistError.ImageNoResult, reason = "il modello ha detto: ciao Marco"))
    }
    val req = imageRequest(small(), 64, 48)
    assertFalse("togli la persona" in req.toString())
    val p = kit.client().edit(req)
    assertEquals(AiAssistError.ImageNoResult, p.error?.code)
    assertTrue(p.error!!.retryable)
    assertNull(p.error?.reason)
    for (r in kit.receipts.all()) assertFalse("togli" in r.toString())
    assertFalse(AiAssistError(AiAssistError.ImageRefused).retryable)
  }

  // ── la tastiera (40) ──────────────────────────────────────────────────────────────────────────────────────

  @Test fun `40 la tastiera - senza maschera passa, sempre history none, niente in Dalle app`() = runTest {
    val kit = P32Kit(this, dir)
    val p = kit.client(P32.Keyboard).edit(imageRequest(small(), 64, 48))
    assertNotNull(p.result)
    assertTrue(kit.wire.filter { it.contains("\"imageEdit\"") && it.contains("instruction") }.all { it.contains("\"history\":\"none\"") })
    // L'origine mancante della tastiera vale secondo piano (V2-10): chiede il sì.
    val json = AiAssistImageEditWire.request(imageRequest(small(), 64, 48), "content://${P32.Keyboard}.ai.attach/f/x", null)
    assertEquals(AiAssistOrigin.Background, AiAssistImageEditWire.originOf(JsonObject(json - "origin"), keyboard = true))
    assertEquals(AiAssistOrigin.Foreground, AiAssistImageEditWire.originOf(JsonObject(json - "origin"), keyboard = false))
  }

  // ── la maschera (P-32 § 11.1–8, 14, 15; A § 10, 43–50) ────────────────────────────────────────────────────

  private fun serviceRed(longSide: Int = 1024): suspend (AiAssistImageEditCall) -> AiAssistImageEditOutput = { call ->
    val w: Int
    val h: Int
    if (call.width >= call.height) { w = longSide; h = Math.round(longSide.toDouble() * call.height / call.width).toInt() }
    else { h = longSide; w = Math.round(longSide.toDouble() * call.width / call.height).toInt() }
    AiAssistImageEditOutput(P32.solid(w, h, P32.Red), AiAssistFileTypes.Png, "Fatto.", "S", "M")
  }

  @Test fun `11-1 la maschera di altra misura con le stesse proporzioni si ridimensiona, con altre no`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = serviceRed()
    val img = P32.png(400, 300)
    val half = P32.mask(200, 150) { x, y -> x in 90..110 && y in 60..90 }
    assertNotNull(kit.client().edit(imageRequest(img, 400, 300, mask = half, maskW = 200, maskH = 150)).result)
    val square = P32.mask(200, 200) { x, y -> x in 90..110 && y in 60..90 }
    val p = kit.client().edit(imageRequest(img, 400, 300, mask = square, maskW = 200, maskH = 200))
    assertEquals(AiAssistError.FileUnsupported, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonMaskSize, p.error?.reason)
    assertEquals(1, kit.editor.calls.size)
  }

  @Test fun `11-2 maschera vuota - failed mask_empty e zero chiamate, tutta bianca vale come nessuna`() = runTest {
    val kit = P32Kit(this, dir)
    val img = P32.png(400, 300)
    val p = kit.client().edit(imageRequest(img, 400, 300, mask = P32.mask(400, 300) { _, _ -> false }))
    assertEquals(AiAssistError.Failed, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonMaskEmpty, p.error?.reason)
    assertFalse(p.spent)
    assertTrue(kit.editor.calls.isEmpty())
    val all = kit.client().edit(imageRequest(img, 400, 300, mask = P32.mask(400, 300) { _, _ -> true }))
    assertNotNull(all.result)
    assertNull(kit.editor.calls.single().mask)
    assertNull(all.result!!.mask)
    assertEquals(400, kit.editor.calls.single().width)
  }

  @Test fun `11-3 11-4 11-5 la ricomposizione - fuori dalla zona i pixel dell'originale, la misura dell'originale, al servizio il ritaglio`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = serviceRed(1024)
    val (w, h) = 2000 to 1500
    val img = P32.png(w, h)
    val inside = { x: Int, y: Int -> x in 900 until 1000 && y in 700 until 800 }
    val p = kit.client().edit(imageRequest(img, w, h, mask = P32.mask(w, h, inside), instruction = "togli questa persona"))
    val result = p.result!!
    assertEquals(AiAssistImageEdit.MaskComposited, result.mask)
    assertEquals(w to h, result.width to result.height)
    // Al servizio il ritaglio: la zona (100×100) piu' il margine (almeno 256 px per lato), non tutta la foto.
    val call = kit.editor.calls.single()
    assertEquals(612 to 612, call.width to call.height)
    assertNull("composited: la maschera non va al servizio", call.mask)
    val out = P32.decode(kit.open(result.ref))
    assertEquals(w to h, out.width to out.height)
    val orig = P32.decode(img)
    // Fuori dalla zona e dal bordo sfumato (al piu' 24 px): identici.
    for ((x, y) in listOf(0 to 0, 899 - 30 to 750, 1000 + 30 to 750, 950 to 699 - 30, 950 to 800 + 30, 1999 to 1499, 700 to 500)) {
      assertEquals("($x,$y)", orig.pixels[y * w + x], out.pixels[y * w + x])
    }
    // Dentro: quello del servizio.
    assertEquals(P32.Red, out.pixels[750 * w + 950])
    assertEquals(AiAssistFileTypes.Png, result.ref.mime)
  }

  @Test fun `11-6 proporzioni della risposta sbagliate - image_no_result misaligned, spent`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = { AiAssistImageEditOutput(P32.solid(1024, 512, P32.Red), AiAssistFileTypes.Png, null, "S", "M") }
    val img = P32.png(2000, 1500)
    val p = kit.client().edit(imageRequest(img, 2000, 1500, mask = P32.mask(2000, 1500) { x, y -> x in 900 until 1000 && y in 700 until 800 }))
    assertEquals(AiAssistError.ImageNoResult, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonMisaligned, p.error?.reason)
    assertTrue(p.spent)
    assertTrue(kit.tempsEmpty())
  }

  @Test fun `11-7 modello native - la maschera arriva al servizio e si ricompone lo stesso`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.caps = kit.editor.caps.copy(nativeMask = true)
    kit.editor.script = serviceRed(612)
    val (w, h) = 2000 to 1500
    val img = P32.png(w, h)
    val p = kit.client().edit(imageRequest(img, w, h, mask = P32.mask(w, h) { x, y -> x in 900 until 1000 && y in 700 until 800 }))
    val call = kit.editor.calls.single()
    assertNotNull(call.mask)
    assertEquals(AiAssistImageEdit.MaskNative, call.maskMode)
    val m = P32.decode(call.mask!!)
    assertEquals(call.width to call.height, m.width to m.height)
    assertEquals(AiAssistImageEdit.MaskNative, p.result!!.mask)
    val out = P32.decode(kit.open(p.result!!.ref))
    val orig = P32.decode(img)
    assertEquals(orig.pixels[100 * w + 100], out.pixels[100 * w + 100])
    assertEquals(orig.pixels[750 * w + 1100], out.pixels[750 * w + 1100])
    assertEquals(P32.Red, out.pixels[750 * w + 950])
  }

  @Test fun `11-8 e 11-15 l'orientamento EXIF a 90 gradi - la maschera cade nello stesso posto`() = runTest {
    val (w, h) = 600 to 400
    val shown = P32.pattern(w, h)
    val inside = { x: Int, y: Int -> x in 100 until 160 && y in 300 until 360 }
    val mask = P32.mask(w, h, inside)
    // La stessa foto: dritta senza EXIF, e salvata girata con Orientation = 6.
    val straight = P32.jpeg(w, h, shown)
    // Girata: i pixel salvati sono la foto mostrata ruotata di 90° in senso antiorario (400×600).
    val stored = P32.withOrientation(P32.jpeg(h, w) { sx, sy -> shown(w - 1 - sy, sx) }, 6)
    val outs = listOf(straight, stored).mapIndexed { i, bytes ->
      val kit = P32Kit(this, File(dir, "o$i"))
      kit.editor.script = serviceRed(512)
      val p = kit.client().edit(imageRequest(bytes, w, h, mime = AiAssistFileTypes.Jpeg, mask = mask, output = AiAssistFileTypes.Png))
      P32.decode(kit.open(p.result!!.ref))
    }
    for (o in outs) {
      assertEquals(w to h, o.width to o.height)
      assertEquals(P32.Red, o.pixels[330 * w + 130])
      // Lontano dalla zona: la foto, non il rosso.
      assertTrue(o.pixels[50 * w + 500] != P32.Red)
      assertTrue(o.pixels[330 * w + 500] != P32.Red)
    }
  }

  @Test fun `11-14 JPEG con la maschera esce JPEG, un PNG troppo pesante esce JPEG con recompressed`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = serviceRed(256)
    val (w, h) = 800 to 600
    val m = P32.mask(w, h) { x, y -> x in 300 until 400 && y in 200 until 300 }
    val j = kit.client().edit(imageRequest(P32.jpeg(w, h), w, h, mime = AiAssistFileTypes.Jpeg, mask = m))
    assertEquals(AiAssistFileTypes.Jpeg, j.result!!.ref.mime)
    assertFalse(j.result!!.recompressed)
    val tight = P32Kit(this, File(dir, "t"), limits = AiAssistImageEditLimits(outputMaxBytes = 60_000))
    tight.editor.script = serviceRed(256)
    val p = tight.client().edit(imageRequest(P32.png(w, h, P32.noise()), w, h, mask = m))
    assertEquals("mai un rifiuto dopo la spesa", AiAssistFileTypes.Jpeg, p.result!!.ref.mime)
    assertTrue(p.result!!.recompressed)
  }

  // ── P-31a 5–5f con le ricevute vere e il lavoro accelerato ────────────────────────────────────────────────

  @Test fun `5 e 11-16 la galleria muore durante editing - rinasce e lo stato riconsegna con un permesso nuovo`() = runTest {
    val gate = CompletableDeferred<Unit>()
    val kit = P32Kit(this, dir, work = FakeWork())
    kit.editor.script = { call -> gate.await(); AiAssistImageEditOutput(call.image, call.mime, null, "S", "M") }
    val req = imageRequest(small(), 64, 48)
    kit.client().editImage(req)
    runCurrent()
    assertEquals(AiAssistImageEdit.PhaseEditing, kit.client().imageEditStatus(req.opId).phase)
    // La galleria muore: il canale di ritorno non c'e' piu'.
    kit.appAlive = false
    kit.host.callerGone("x", P32.Gallery)
    gate.complete(Unit)
    advanceUntilIdle()
    // Rinasce (un cliente nuovo): lo stato riconsegna, con un permesso nuovo, per l'ora.
    val grants = kit.grants.size
    val back = kit.client().imageEditStatus(req.opId)
    assertNotNull(back.result)
    assertTrue(kit.grants.size > grants)
    assertTrue(kit.open(back.result!!.ref).isNotEmpty())
    assertEquals(1, kit.editor.calls.size)
    assertEquals(1, kit.work!!.enqueued.size)
  }

  @Test fun `5b galleria chiusa e PampAI in cache - la modifica finisce dentro il lavoro accelerato`() = runTest {
    val kit = P32Kit(this, dir, work = FakeWork().apply { start = false })
    val req = imageRequest(small(), 64, 48)
    kit.client().editImage(req)
    runCurrent()
    kit.appAlive = false
    kit.host.callerGone("x", P32.Gallery)
    // Android fa partire il lavoro accelerato: il lavoratore chiama runWork.
    assertEquals(AiAssistImageEditWorkResult.Success, kit.part!!.runWork(P32.Gallery, req.opId))
    advanceUntilIdle()
    assertNotNull(kit.client().imageEditStatus(req.opId).result)
  }

  @Test fun `5c PampAI chiusa dopo delivering - al riavvio la voce resta e lo stato riconsegna entro l'ora`() = runTest {
    val receipts = InMemoryAiAssistImageEditReceipts()
    val index = InMemoryAiAssistResultIndex()
    val first = P32Kit(this, dir, receipts = receipts, index = index)
    val req = imageRequest(small(), 64, 48)
    val done = first.client().edit(req)
    assertNotNull(done.result)
    first.process.cancel()
    // PampAI riparte: stessa cartella, stesso indice, stesse ricevute.
    val second = P32Kit(this, dir, receipts = receipts, index = index)
    val again = second.client().imageEditStatus(req.opId)
    assertNotNull(again.result)
    assertEquals(done.result!!.ref.sha256, again.result!!.ref.sha256)
    assertTrue(second.open(again.result!!.ref).isNotEmpty())
    assertTrue(second.editor.calls.isEmpty())
  }

  @Test fun `5d PampAI uccisa durante editing - interrupted con spent, e niente riparte da solo`() = runTest {
    val receipts = InMemoryAiAssistImageEditReceipts()
    val index = InMemoryAiAssistResultIndex()
    val first = P32Kit(this, dir, receipts = receipts, index = index)
    first.editor.script = { awaitCancellation() }
    val req = imageRequest(small(), 64, 48)
    first.client().editImage(req)
    runCurrent()
    assertEquals(1, first.editor.calls.size)
    first.process.cancel()
    val second = P32Kit(this, dir, receipts = receipts, index = index)
    advanceUntilIdle()
    val p = second.client().imageEditStatus(req.opId)
    assertEquals(AiAssistError.Interrupted, p.error?.code)
    assertTrue(p.spent)
    assertTrue(p.accepted)
    assertTrue(second.editor.calls.isEmpty())
    assertTrue(second.tempsEmpty())
  }

  @Test fun `5e processo ucciso dopo editing scritta - il lavoratore rilanciato chiude interrupted con failure, una sola chiamata`() = runTest {
    val receipts = InMemoryAiAssistImageEditReceipts()
    val index = InMemoryAiAssistResultIndex()
    val calls = ArrayList<AiAssistImageEditCall>()
    val first = P32Kit(this, dir, receipts = receipts, index = index, work = FakeWork())
    first.editor.script = { call -> calls += call; awaitCancellation() }
    val req = imageRequest(small(), 64, 48)
    first.client().editImage(req)
    runCurrent()
    assertEquals(AiAssistImageEdit.StateEditing, receipts.all().single().state)
    assertTrue("prima la scrittura, poi la rete", receipts.all().single().spent)
    first.process.cancel()
    // WorkManager rilancia il lavoratore nel processo nuovo. L'ospite e' gia' nato: il suo avvio ha chiuso la ricevuta in
    // `interrupted` con la spesa, e il lavoratore la trova finita (il ramo `editing` lo prova la R2b, nello stesso processo).
    val second = P32Kit(this, dir, receipts = receipts, index = index, work = FakeWork())
    second.editor.script = { call -> calls += call; error("mai una seconda chiamata") }
    assertEquals(AiAssistImageEditWorkResult.Failure, second.part!!.runWork(P32.Gallery, req.opId))
    assertEquals(AiAssistImageEditWorkResult.Failure, second.part!!.runWork(P32.Gallery, req.opId))
    advanceUntilIdle()
    assertEquals("una sola chiamata al servizio finto in tutto", 1, calls.size)
    val p = second.client().imageEditStatus(req.opId)
    assertEquals(AiAssistError.Interrupted, p.error?.code)
    assertTrue(p.spent)
    // Il ramo del lavoratore da solo: una ricevuta ancora in `editing` (il lavoratore arrivato prima dell'ospite).
    val raw = InMemoryAiAssistImageEditReceipts()
    val op = AiAssistImageEdit.newOpId()
    val key = AiAssistImageEdit.receiptKey(P32.Gallery, op)
    raw.put(AiAssistImageEditReceipt(key, P32.Gallery, op, 0L, AiAssistImageEdit.StateEditing, spent = true))
    val never = FakeAiAssistImageEditor(script = { error("mai") })
    val lone = AiAssistImageEditHost(never, second.reader, second.temps, raw, codec = TestImageCodec)
    assertEquals(AiAssistImageEditWorkResult.Failure, lone.runWork(P32.Gallery, op))
    assertEquals(AiAssistImageEdit.StateFailed, raw.get(key)!!.state)
    assertEquals(AiAssistError.Interrupted, raw.get(key)!!.outcome)
    assertTrue(raw.get(key)!!.spent)
    assertTrue(never.calls.isEmpty())
    // E WorkManager prima dell'ospite, con una ricevuta ancora `scheduled`: chiusa senza spesa e senza rete.
    val op2 = AiAssistImageEdit.newOpId()
    val key2 = AiAssistImageEdit.receiptKey(P32.Gallery, op2)
    raw.put(AiAssistImageEditReceipt(key2, P32.Gallery, op2, 0L, AiAssistImageEdit.StateScheduled))
    assertEquals(AiAssistImageEditWorkResult.Failure, lone.runWork(P32.Gallery, op2))
    assertEquals(AiAssistError.Interrupted, raw.get(key2)!!.outcome)
    assertFalse(raw.get(key2)!!.spent)
    assertTrue(never.calls.isEmpty())
  }

  @Test fun `5f quota dei lavori accelerati finita - busy senza spesa prima di editing, e niente parte dopo`() = runTest {
    val work = FakeWork().apply { accept = false }
    val kit = P32Kit(this, dir, work = work)
    val p = kit.client().edit(imageRequest(small(), 64, 48))
    assertEquals(AiAssistError.Busy, p.error?.code)
    assertFalse(p.spent)
    assertNotNull(p.error?.retryAfterMillis)
    assertTrue(kit.editor.calls.isEmpty())
    assertTrue(kit.tempsEmpty())
    // Accodato ma mai partito entro 10 s: busy; il lavoratore che parte tardi non chiama il servizio.
    work.accept = true
    work.start = false
    val late = imageRequest(small(), 64, 48)
    val q = kit.client().edit(late)
    assertEquals(AiAssistError.Busy, q.error?.code)
    assertFalse(q.spent)
    assertEquals(AiAssistImageEditWorkResult.Failure, kit.part!!.runWork(P32.Gallery, late.opId))
    advanceUntilIdle()
    assertTrue(kit.editor.calls.isEmpty())
    assertEquals(AiAssistError.Busy, kit.client().imageEditStatus(late.opId).error?.code)
  }

  @Test fun `PampAI muore mentre l'app segue - lo stato chiesto di nuovo chiude con interrupted`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.script = { awaitCancellation() }
    val client = kit.client()
    val req = imageRequest(small(), 64, 48)
    assertTrue(client.editImage(req) is AiAssistImageEditStart.Started)
    runCurrent()
    kit.process.cancel()
    kit.hostDead = true
    val last = client.observeImageEdit(req.opId).toList().last()
    assertEquals(AiAssistError.Interrupted, last.error?.code)
  }

  // ── i rilievi della revisione (oltre alle R1–R5 in R38P32RevisioneTest) ─────────────────────────────────────

  @Test fun `A2 all'invio - il servizio cambiato dopo il si non parte senza un si nuovo`() = runTest {
    val work = FakeWork().apply { start = false }
    val kit = P32Kit(this, dir, work = work)
    kit.editor.caps = kit.editor.caps.copy(cost = AiAssistImageEdit.CostPaid, service = "Gemini")
    val req = imageRequest(small(), 64, 48)
    kit.client().editImage(req)
    runCurrent()
    assertEquals(1, kit.editor.confirmations.size)
    kit.editor.caps = kit.editor.caps.copy(service = "OpenRouter")
    assertEquals(AiAssistImageEditWorkResult.Failure, kit.part!!.runWork(P32.Gallery, req.opId))
    advanceUntilIdle()
    val p = kit.client().imageEditStatus(req.opId)
    assertEquals(AiAssistError.Failed, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonModelChanged, p.error?.reason)
    assertFalse(p.spent)
    assertTrue(kit.editor.calls.isEmpty())
    assertEquals(AiAssistImageEdit.ActionRetry, AiAssistImageEdit.actionFor(p.error!!))
    assertEquals("Il modello scelto in PampAI è cambiato: riprova per confermare", p.error!!.message("it"))
    // Lo stesso servizio e lo stesso costo: parte.
    kit.editor.caps = kit.editor.caps.copy(service = "Gemini")
    work.start = true
    assertNotNull(kit.client().edit(imageRequest(small(), 64, 48)).result)
  }

  /** Un codec che ricorda quanti pixel gli si chiedono al piu', e che sa finire la memoria. */
  private class MemoryCodec(var oom: Boolean = false) : AiAssistImageCodec {
    val asked = ArrayList<Long>()
    override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
      asked += maxPixels
      if (oom) throw OutOfMemoryError("finto")
      return TestImageCodec.decode(bytes, maxPixels)
    }
    override fun encode(raster: AiAssistRaster, mime: String, quality: Int) = TestImageCodec.encode(raster, mime, quality)
  }

  @Test fun `memoria - la decodifica chiede al piu' il tetto di lavoro, e la memoria finita e' un esito pulito senza spesa`() = runTest {
    val codec = MemoryCodec()
    val kit = P32Kit(this, dir, codec = codec, limits = AiAssistImageEditLimits(maxOutputPixels = 10_000))
    kit.editor.script = { call -> AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, null, "S", "M") }
    val p = kit.client().edit(imageRequest(P32.png(400, 300), 400, 300, mask = P32.mask(400, 300) { x, y -> x in 100..120 && y in 100..120 }))
    assertNotNull(p.result)
    assertTrue("pixel chiesti al codec: ${codec.asked}", codec.asked.isNotEmpty() && codec.asked.all { it <= 10_000 })
    assertEquals(100 to 75, AiAssistImageOps.sampled(400, 300, 10_000))
    assertEquals(4_000 to 3_000, AiAssistImageOps.sampled(8_000, 6_000, AiAssistImageEditLimits().maxOutputPixels))
    // La memoria finita: nella maschera e nella foto, mai un errore fuori, mai una spesa.
    for (withMask in listOf(true, false)) {
      val escaped = java.util.Collections.synchronizedList(ArrayList<Throwable>())
      val process = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(testScheduler) +
        kotlinx.coroutines.CoroutineExceptionHandler { _, e -> escaped += e })
      val out = P32Kit(this, File(dir, "oom$withMask"), codec = MemoryCodec(oom = true), process = process)
      val q = out.client().edit(imageRequest(P32.png(400, 300), 400, 300, mask = if (withMask) P32.mask(400, 300) { x, y -> x == 5 && y == 5 } else null))
      assertTrue("$escaped", escaped.isEmpty())
      assertEquals(AiAssistError.FileTooLarge, q.error?.code)
      assertEquals(AiAssistImageEdit.ReasonMemory, q.error?.reason)
      assertFalse(q.spent)
      assertTrue(out.editor.calls.isEmpty())
      assertTrue(out.tempsEmpty())
      assertEquals("La foto è troppo grande per la memoria del telefono: prova con una foto più piccola", q.error!!.message("it"))
    }
  }

  @Test fun `proporzioni del modello - un ritaglio che non ci arriva si chiude prima della spesa`() = runTest {
    val kit = P32Kit(this, dir)
    kit.editor.caps = kit.editor.caps.copy(aspectRatios = listOf("1:1"))
    kit.editor.script = { call -> AiAssistImageEditOutput(P32.solid(call.width, call.height, P32.Red), AiAssistFileTypes.Png, null, "S", "M") }
    // Un panorama con una zona larga: il quadrato non ci sta.
    val p = kit.client().edit(imageRequest(P32.png(2000, 500), 2000, 500, mask = P32.mask(2000, 500) { x, y -> x in 250 until 1750 && y in 50 until 450 }))
    assertEquals(AiAssistError.Failed, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonCropAspect, p.error?.reason)
    assertFalse(p.spent)
    assertTrue(p.imageDeleted)
    assertTrue(kit.editor.calls.isEmpty())
    // Una zona piccola: il ritaglio quadrato c'e', e parte.
    val q = kit.client().edit(imageRequest(P32.png(2000, 1500), 2000, 1500, mask = P32.mask(2000, 1500) { x, y -> x in 900 until 1000 && y in 700 until 800 }))
    assertNotNull(q.result)
    assertEquals(kit.editor.calls.single().width, kit.editor.calls.single().height)
  }

  @Test fun `pixel e righe - file_too_large per i pixel senza i byte, la riga dopo il sì non dice ancora che modifica`() = runTest {
    val kit = P32Kit(this, dir)
    val p = kit.client().edit(imageRequest(P32.pngHeaderOnly(10_000, 6_000), 100, 60))
    assertEquals(AiAssistError.FileTooLarge, p.error?.code)
    assertEquals(AiAssistImageEdit.ReasonPixels, p.error?.reason)
    assertNull(p.error?.maxBytes)
    assertEquals("La foto ha troppi pixel per Aria (massimo 50 MP)", p.error!!.message("it"))
    assertEquals("The photo has too many pixels for Aria (50 MP at most)", p.error!!.message("en"))
    val afterYes = AiAssistImageEditProgress("x", phase = AiAssistImageEdit.PhaseConfirming)
    assertEquals("Preparo la modifica", AiAssistTexts.imageEditLine(afterYes, "it"))
    assertEquals("Aspetto la conferma in PampAI", AiAssistTexts.imageEditLine(afterYes.copy(awaitingConfirmation = true), "it"))
    assertEquals("Aria sta modificando la foto", AiAssistTexts.imageEditLine(afterYes.copy(phase = AiAssistImageEdit.PhaseEditing), "it"))
  }

  @Test fun `le modifiche finite escono dalla memoria e lo stato resta dalle ricevute`() = runTest {
    val kit = P32Kit(this, dir)
    val client = kit.client()
    val req = imageRequest(small(), 64, 48)
    assertNotNull(client.edit(req).result)
    advanceTimeBy(AiAssistImageEditHost.KeepMillis + 1)
    // La prossima richiesta fa pulizia; lo stato della prima viene dalla ricevuta e riconsegna.
    assertNotNull(client.edit(imageRequest(small(), 64, 48)).result)
    assertNotNull(client.imageEditStatus(req.opId).result)
    assertTrue(kit.wire.none { "persona" in it && "instruction" !in it })
  }

  // ── aggiunte § C: il registro del consenso di prima, AiAssistStatus ──────────────────────────────────────

  /** Un registro scritto per la R37: non sa niente dei bisogni nuovi (non sovrascrive needConsent ne' setNeedConsent). */
  private class R37Store : AiAssistConsentStore {
    private val apps = HashMap<String, AiAssistConsentState>()
    override fun appConsent(packageName: String) = apps[packageName] ?: AiAssistConsentState.NotAsked
    override fun setAppConsent(packageName: String, consent: AiAssistConsentState) { apps[packageName] = consent }
    override fun pageConsent(packageName: String) = AiAssistConsentState.NotAsked
    override fun setPageConsent(packageName: String, consent: AiAssistConsentState) {}
    override fun forget(packageName: String) { apps.remove(packageName) }
    override fun known(): Set<String> = apps.keys
  }

  @Test fun `C2 un registro R37 col bisogno nuovo risponde non concesso, PampAI non cade`() = runTest {
    val store = R37Store().apply { setAppConsent(P32.Gallery, AiAssistConsentState.Allowed) }
    assertEquals(AiAssistConsentState.Denied, store.needConsent(P32.Gallery, AiAssistError.NeedsImageEdit))
    store.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed) // non lancia
    assertFalse(store.supportsNeed(AiAssistError.NeedsImageEdit))
    val kit = P32Kit(this, dir, consents = store)
    val r = kit.client().editImage(imageRequest(small(), 64, 48)) as AiAssistImageEditStart.Refused
    assertEquals(AiAssistError.ConsentRequired, r.error.code)
    val block = kit.client().check().imageEdit!!
    assertEquals(AiAssistConsentState.Denied, block.consent)
    // Il sì scritto da «App che usano PampAI» non passa e non lancia.
    kit.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    advanceUntilIdle()
    assertTrue(kit.editor.calls.isEmpty())
  }

  @Test fun `azioni degli errori - Allegato A § 5 e § 7`() {
    fun a(code: String, needs: Set<String> = emptySet()) = AiAssistImageEdit.actionFor(AiAssistError(code, needs = needs))
    assertEquals(AiAssistImageEdit.ActionOpen, a(AiAssistError.ImageFreeOnly))
    assertEquals(AiAssistImageEdit.ActionOpen, a(AiAssistError.ImageNoModel))
    assertEquals(AiAssistImageEdit.ActionOpen, a(AiAssistError.NotReady))
    assertEquals(AiAssistImageEdit.ActionUpdate, a(AiAssistError.NeedsUpdate, setOf(AiAssistError.NeedsImageEdit)))
    assertEquals(AiAssistImageEdit.ActionInstall, a(AiAssistError.NotInstalled))
    assertEquals(AiAssistImageEdit.ActionConsent, a(AiAssistError.ConsentRequired, setOf(AiAssistError.NeedsImageEdit)))
    assertEquals(AiAssistImageEdit.ActionRetry, a(AiAssistError.ImageNoResult))
    assertEquals(AiAssistImageEdit.ActionRetry, a(AiAssistError.Busy))
    assertEquals(AiAssistImageEdit.ActionRetry, a(AiAssistError.LimitReached))
    assertEquals(AiAssistImageEdit.ActionOpen, a(AiAssistError.NoSpace))
    assertNull(a(AiAssistError.ImageRefused))
    assertNull(a(AiAssistError.NotAuthorized))
    assertNull(a(AiAssistError.FileSensitive))
    for (code in AiAssistError.ImageEditCodes) {
      assertTrue(code in AiAssistError.Codes)
      for (lang in listOf("it", "en")) assertFalse(AiAssistError(code).message(lang) == AiAssistError(AiAssistError.Failed).message(lang))
    }
    assertEquals("La maschera è vuota: segna la zona da cambiare", AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonMaskEmpty).message("it"))
    assertEquals("The mask is empty: mark the area to change", AiAssistError(AiAssistError.Failed, reason = AiAssistImageEdit.ReasonMaskEmpty).message("en"))
  }
}
