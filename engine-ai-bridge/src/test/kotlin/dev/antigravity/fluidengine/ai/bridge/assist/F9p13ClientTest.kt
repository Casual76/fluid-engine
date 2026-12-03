package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F9.13, pezzo 2 · Il cliente delle app: `start` / `observe` / `cancel`. Con un ospite che parla la 3 nessun indirizzo
 * nasce; la risposta di `assist_ask` persa si recupera con lo stesso `sendId` senza una seconda domanda; smettere di
 * osservare non ferma niente e Ferma si'; `observe` si riattacca con `assist_poll`; `plan` sceglie la forma riga per
 * riga del § 5.2 e del § 4.1.
 */
class F9p13ClientTest {

  private val info = AiAssistHostInfo("dev.pampa.pampai", "dev.pampa.pampai.ai.assist", 10_123)

  /** L'app che manda: gli indirizzi li fa un provider vero (il registro), letto dall'ospite come farebbe PampAI. */
  private class AppSide(val kit: FilesKit) {
    var offered = 0
    val timers = ManualTimers { 0L }
    val registry = AiAssistAttachmentRegistry(
      authority = "${Archive.Pkg}.ai.attach",
      schedule = { d, t -> timers.schedule(d, t) },
      run = { it() },
    )
    val attacher = AiAssistAttacher { source, host -> offered++; registry.offer(source, host.packageName, host.uid) }

    /** PampAI legge l'indirizzo dal provider dell'app (lo stesso registro), con l'uid di PampAI. */
    val reader: AiAssistFileReader = object : AiAssistFileReader {
      override fun providerOwner(authority: String): String? = kit.archive.providerOwner(authority)
      override fun open(uri: String): AiAssistIncoming {
        val token = registry.tokenOf(uri) ?: throw java.io.FileNotFoundException()
        return registry.open(token, 10_123) { val p = TestPipe(); p.incoming() to p }
      }
    }
  }

  private fun TestScope.client(connector: AiAssistConnector, attacher: AiAssistAttacher) =
    AiAssistClient(AiAssistClientConfig(), { AiAssistClient.Located.Found(info) }, connector, StandardTestDispatcher(testScheduler), attacher = attacher)

  private fun kitWithApp(caps: AiAssistFileCapabilities? = Caps.readsPdf): Pair<FilesKit, AppSide> {
    val kit = FilesKit(caps)
    val app = AppSide(kit)
    return kit to app
  }

  private fun hostWith(kit: FilesKit, reader: AiAssistFileReader) = AiAssistFileHost(kit.chats, kit.storage, kit.pdf, reader, kit.models)

  private fun pdfFile(bytes: ByteArray = fakePdf(3), size: Long? = bytes.size.toLong(), form: String = AiAssistFileForm.Original) =
    AiAssistFile("Contratto affitto.pdf", AiAssistFileTypes.Pdf, form, object : AiAssistFileSource() {
      override val size: Long? = size
      override fun open(): InputStream = ByteArrayInputStream(bytes)
    })

  private fun words(n: Int) = ScriptedExecutor { call, sink ->
    // L'esecutore vede il file della chat a ogni domanda.
    assertNotNull(call.chat?.file)
    repeat(n) { delay(20); sink.text("parola$it ") }
  }

  @Test fun `un ospite 3 - needs_update e zero indirizzi creati`() = runTest {
    val (_, app) = kitWithApp()
    // L'ospite della 3: non sa niente dei file.
    val oldHost = host(words(3), Archive.consents(), policy = Archive.policy)
    val connector = DirectConnector(oldHost, Archive.caller)
    val result = client(connector, app.attacher).start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it"))
    val error = (result as AiAssistStart.Refused).error
    assertEquals(AiAssistError.NeedsUpdate, error.code)
    assertEquals(setOf(AiAssistError.NeedsFile), error.needs)
    assertEquals("Per leggere i file con Aria, PampAI va aggiornata", error.message("it"))
    assertEquals("nessun indirizzo creato", 0, app.offered)
    assertEquals(0, app.registry.live())
    assertFalse("nessun assist_ask", AiAssistProtocol.METHOD_ASK in connector.methods)
    // Anche una domanda dopo (senza file) non parte verso un ospite 3.
    val follow = client(connector, app.attacher).start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.Existing("chatDiProva0000000001"), language = "it"))
    assertEquals(AiAssistError.NeedsUpdate, (follow as AiAssistStart.Refused).error.code)
    // Un ospite che dice 4 ma con un blocco di versione sconosciuta: lo stesso.
    val future = DirectConnector(null, Archive.caller) {
      AiAssistProtocol.parse("""{"protocol":4,"capabilities":["assist","assist_stream","assist_files"],"files":{"version":9}}""")!!
    }
    assertEquals(AiAssistError.NeedsUpdate, (client(future, app.attacher).start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Refused).error.code)
    assertEquals(0, app.offered)
    // ask() resta chiuso ai file e alle chat.
    try {
      client(connector, app.attacher).ask(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it"))
      fail("ask con un file")
    } catch (e: IllegalArgumentException) { }
  }

  @Test fun `la cartella sicura - rifiutata prima di parlare con PampAI, senza indirizzo`() = runTest {
    val (kit, app) = kitWithApp()
    val host = filesHost(words(1), kit)
    val connector = DirectConnector(host, Archive.caller)
    val sensitive = AiAssistFile("Passaporto.pdf", AiAssistFileTypes.Pdf, AiAssistFileForm.Text, AiAssistFileSource.text("segreto", sensitive = true))
    val r = client(connector, app.attacher).start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = sensitive, language = "it"))
    assertEquals(AiAssistError.FileSensitive, (r as AiAssistStart.Refused).error.code)
    assertEquals("Aria non legge i file della cartella sicura", r.error.message("it"))
    assertEquals(0, app.offered)
    assertEquals(0, connector.opened)
  }

  @Test fun `la risposta di assist_ask persa - stesso requestId e chatId, una domanda sola dall'ospite`() = runTest {
    val (kit, app) = kitWithApp()
    val executor = words(3)
    val host = AiAssistHost(executor, Archive.consents(), Archive.policy, AiAssistLimits(), scope = this, clock = { testScheduler.currentTime },
      wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = hostWith(kit, app.reader), io = StandardTestDispatcher(testScheduler))
    val connector = DirectConnector(host, Archive.caller).apply { loseAskReplies = 1 }
    val started = client(connector, app.attacher).start(AiAssistRequest(AiAssistTask.answer("Quando scade?"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Started
    val asks = connector.wire.filter { it.contains("\"sendId\"") }
    assertEquals("due assist_ask, lo stesso invio", 2, asks.size)
    assertEquals(AiAssistProtocol.askOf(AiAssistProtocol.parse(asks[0]))!!.sendId, AiAssistProtocol.askOf(AiAssistProtocol.parse(asks[1]))!!.sendId)
    advanceUntilIdle()
    assertEquals("una domanda sola al fornitore", 1, executor.calls.size)
    assertEquals(1, kit.chats.all().size)
    assertEquals(started.ticket.chatId, kit.chats.all().single().chatId)
    assertEquals(started.ticket.requestId, executor.calls.single().requestId)
    assertEquals("un indirizzo solo", 1, app.offered)
  }

  @Test fun `smettere di osservare non manda assist_cancel, Ferma si'`() = runTest {
    val (kit, app) = kitWithApp()
    val executor = words(200)
    val host = AiAssistHost(executor, Archive.consents(), Archive.policy, AiAssistLimits(), scope = this, clock = { testScheduler.currentTime },
      wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = hostWith(kit, app.reader), io = StandardTestDispatcher(testScheduler))
    val connector = DirectConnector(host, Archive.caller)
    val c = client(connector, app.attacher)
    val ticket = (c.start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Started).ticket
    // La X: chi osserva smette.
    val watcher = launch { c.observe(ticket).collect { } }
    advanceTimeBy(500)
    watcher.cancel()
    advanceTimeBy(500)
    assertFalse("la X non ferma", AiAssistProtocol.METHOD_CANCEL in connector.methods)
    assertEquals(1, host.inFlight(Archive.Pkg))
    // Riosservare: la risposta continua e arriva intera.
    val last = c.observe(ticket).toList().last()
    assertTrue(last.done)
    assertEquals((0 until 200).joinToString("") { "parola$it " }, last.text)
    assertEquals(ticket.chatId, last.chatId)
    assertNotNull("la ricevuta del file", last.fileReceivedBytes)
    assertEquals(AiAssistFileForm.Original, last.fileUse?.form)

    // Ferma: assist_cancel, la domanda si ferma in PampAI.
    val second = (c.start(AiAssistRequest(AiAssistTask.answer("ancora"), chat = AiAssistChat.Existing(ticket.chatId!!), language = "it")) as AiAssistStart.Started).ticket
    advanceTimeBy(300)
    assertTrue(c.cancel(second))
    advanceUntilIdle()
    assertTrue(AiAssistProtocol.METHOD_CANCEL in connector.methods)
    assertEquals(AiAssistError.Cancelled, c.observe(second).toList().last().error?.code)
    assertEquals(0, host.inFlight(Archive.Pkg))
  }

  @Test fun `l'indirizzo si chiude alla ricevuta, e un'altra lettura e' rifiutata`() = runTest {
    val (kit, app) = kitWithApp()
    val host = AiAssistHost(words(5), Archive.consents(), Archive.policy, AiAssistLimits(), scope = this, clock = { testScheduler.currentTime },
      wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = hostWith(kit, app.reader), io = StandardTestDispatcher(testScheduler))
    val connector = DirectConnector(host, Archive.caller)
    val c = client(connector, app.attacher)
    val ticket = (c.start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Started).ticket
    c.observe(ticket).first { it.fileReceivedBytes != null }
    assertEquals("nessun gettone vivo dopo la ricevuta", 0, app.registry.live())
    val uri = connector.wire.mapNotNull { AiAssistProtocol.askOf(AiAssistProtocol.parse(it)) }.first().files.single().forms.single().uri!!
    try {
      app.reader.open(uri)
      fail("una seconda lettura")
    } catch (e: java.io.FileNotFoundException) { }
    advanceUntilIdle()
    assertTrue(c.observe(ticket).toList().last().done)
  }

  @Test fun `observe dopo una chiusura riprende con assist_poll, e oltre il minuto da' l'ultima risposta della chat`() = runTest {
    val (kit, app) = kitWithApp()
    val host = AiAssistHost(words(30), Archive.consents(), Archive.policy, AiAssistLimits(), scope = this, clock = { testScheduler.currentTime },
      wallClock = { 1_764_000_000_000L + testScheduler.currentTime }, files = hostWith(kit, app.reader), io = StandardTestDispatcher(testScheduler))
    val ticket = (client(DirectConnector(host, Archive.caller), app.attacher).start(AiAssistRequest(AiAssistTask.answer("q"), chat = AiAssistChat.New, file = pdfFile(), language = "it")) as AiAssistStart.Started).ticket
    advanceTimeBy(200)
    // Un cliente nuovo (l'app riaperta): non ha il biglietto in memoria, si riattacca col poll.
    val fresh = DirectConnector(host, Archive.caller)
    val reborn = client(fresh, app.attacher)
    val last = reborn.observe(ticket).toList().last()
    assertTrue(last.done)
    assertEquals((0 until 30).joinToString("") { "parola$it " }, last.text)
    assertTrue(AiAssistProtocol.METHOD_POLL in fresh.methods)
    // Oltre il minuto l'ospite non tiene piu' la domanda: c'e' l'ultima risposta della chat.
    advanceTimeBy(120_000)
    val later = DirectConnector(host, Archive.caller)
    val fromChat = client(later, app.attacher).observe(ticket).toList().last()
    assertTrue(fromChat.done)
    assertEquals(last.text, fromChat.text)
    assertTrue(AiAssistProtocol.METHOD_CHAT in later.methods)
    val info = client(DirectConnector(host, Archive.caller), app.attacher).chatInfo(ticket.chatId!!)
    assertTrue(info.exists)
    assertTrue(info.filePresent)
    assertEquals(1, info.questions)
    assertEquals("q", info.last?.question)
  }

  @Test fun `la guardia dei tempi somma apertura, trasferimento, risposta e grazia`() = runTest {
    val (_, app) = kitWithApp()
    val c = client(DirectConnector(null, Archive.caller), app.attacher)
    assertEquals(60_000L + 120_000L + 30_000L + 5_000L, c.guardMillis(AiAssistRequest(AiAssistTask.answer("q"), timeoutMillis = 30_000, chat = AiAssistChat.New, file = pdfFile(), language = "it")))
    // Una domanda dopo puo' aspettare in fila quella di prima.
    assertEquals(60_000L + 120_000L + 120_000L + 120_000L + 5_000L, c.guardMillis(AiAssistRequest(AiAssistTask.answer("q"), timeoutMillis = 120_000, chat = AiAssistChat.Existing("chatDiProva0000000001"), language = "it")))
  }

  @Test fun `plan - originale, testo, niente, pagine attorno alla pagina, peso sconosciuto`() {
    val caps = Caps.forty
    // Un PDF che il modello legge, corto: l'originale intero.
    val short = caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 10))
    assertEquals(AiAssistFileForm.Original, short.form)
    assertEquals(AiAssistPageRange(1, 10, 10), short.pages)
    // Lungo: 40 pagine attorno a quella guardata.
    val long = caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 120), viewedPage = 60)
    assertEquals(AiAssistPageRange(41, 80, 120), long.pages)
    assertEquals(40, long.pageLimit)
    assertEquals(AiAssistPageRange(1, 40, 120), caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 120), viewedPage = 3).pages)
    assertEquals(AiAssistPageRange(81, 120, 120), caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 120), viewedPage = 119).pages)
    // Le pagine scelte nel foglio: al piu' quelle annunciate.
    assertEquals(AiAssistError.FilePages, long.withPages(AiAssistPageRange(1, 60, 120)).error?.code)
    assertEquals(40, long.withPages(AiAssistPageRange(1, 60, 120)).error?.pages)
    assertNull(long.withPages(AiAssistPageRange(10, 49, 120)).error)
    // Peso sconosciuto: l'originale, il tetto si applica durante la lettura.
    val unknown = caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, size = null, pageCount = 3))
    assertEquals(AiAssistFileForm.Original, unknown.form)
    assertNull(unknown.size)
    // Troppo grande come originale: il testo al posto dell'originale.
    val big = caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 40L * 1024 * 1024, pageCount = 30))
    assertEquals(AiAssistFileForm.Text, big.form)
    // Una foto troppo grande non ha testo: l'errore col numero.
    val bigPhoto = caps.plan(AiAssistFileInfo("a.jpg", AiAssistFileTypes.Jpeg, 40L * 1024 * 1024))
    assertEquals(AiAssistError(AiAssistError.FileTooLarge, maxBytes = caps.original.maxBytes), bigPhoto.error)
    // Un modello che legge solo testo: un PDF va come testo, una foto no, uno scansito senza testo no.
    val text = Caps.textOnly
    assertEquals(AiAssistFileForm.Text, text.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 300), viewedPage = 150).form)
    assertEquals(AiAssistPageRange(101, 200, 300), text.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 300), viewedPage = 150).pages)
    assertEquals(AiAssistError.FileNoReader, text.plan(AiAssistFileInfo("a.jpg", AiAssistFileTypes.Jpeg, 1_000)).error?.code)
    assertEquals(AiAssistError.FileNoText, text.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 3, hasText = false)).error?.code)
    // Con un modello che legge il PDF, una scansione va bene.
    assertEquals(AiAssistFileForm.Original, caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, pageCount = 3, hasText = false)).form)
    // La matrice del § 5.2: Office, OpenDocument, RTF, EPUB, mail come testo; la famiglia «testo» sempre testo.
    listOf(AiAssistFileTypes.Docx, AiAssistFileTypes.Xlsx, AiAssistFileTypes.Pptx, AiAssistFileTypes.Odt, AiAssistFileTypes.Ods, AiAssistFileTypes.Odp,
      AiAssistFileTypes.Rtf, AiAssistFileTypes.RtfText, AiAssistFileTypes.Epub, AiAssistFileTypes.Eml, "text/markdown", "application/json", "text/x-kotlin", "text/csv").forEach {
      assertEquals(it, AiAssistFileForm.Text, caps.plan(AiAssistFileInfo("f", it, 1_000)).form)
    }
    // Archivi, audio, video, 3D, font: niente.
    listOf("application/zip", "audio/mpeg", "video/mp4", "model/gltf-binary", "font/ttf").forEach {
      assertEquals(it, AiAssistError.FileUnsupported, caps.plan(AiAssistFileInfo("f", it, 1_000)).error?.code)
    }
    // La cartella sicura: mai, in nessuna forma.
    assertEquals(AiAssistError.FileSensitive, caps.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, sensitive = true)).error?.code)
    // Il router: nessun tipo nativo garantito, le capacita' prudenti sono testo.
    assertEquals(AiAssistFileForm.Text, AiAssistFileCapabilities.textOnly().copy(routed = true).plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000)).form)
  }

  @Test fun `il tasto del visore - PampAI senza la 4, il no ai file, la cartella sicura, tutto a posto`() {
    val ready = AiAssistStatus(ready = true, tasks = setOf("answer"), protocol = 4, files = Caps.readsPdf.copy(consent = AiAssistConsentState.Allowed))
    assertTrue(AiAssistFileEntry.of(ready, ready.files!!.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000)), "it").enabled)
    val old = AiAssistFileEntry.of(AiAssistStatus(ready = true, tasks = setOf("answer"), protocol = 3), null, "it")
    assertEquals(AiAssistEntry(false, "Per leggere i file con Aria, PampAI va aggiornata", AiAssistEntry.ActionUpdate, "Aggiorna PampAI"), old)
    val denied = AiAssistFileEntry.of(ready.copy(files = Caps.readsPdf.copy(consent = AiAssistConsentState.Denied)), null, "it")
    assertEquals("Hai scelto di non mandare file ad Aria da quest'app", denied.note)
    assertEquals("Apri PampAI", denied.actionLabel)
    val secure = AiAssistFileEntry.of(ready, ready.files!!.plan(AiAssistFileInfo("a.pdf", AiAssistFileTypes.Pdf, 1_000, sensitive = true)), "it")
    assertEquals(AiAssistEntry(false, "Aria non legge i file della cartella sicura"), secure)
    val future = AiAssistFileEntry.of(AiAssistStatus(ready = true, protocol = 4, filesVersionUnknown = true), null, appName = "Pampa Archive", language = "it")
    assertEquals("Aggiorna Pampa Archive", future.actionLabel)
    // Le proposte della card: dal visore niente nomi di modelli, «Apri PampAI».
    assertEquals(listOf(AiAssistFileOffer.SendAsText, AiAssistFileOffer.OpenPampai), AiAssistFileOffer.forError(AiAssistError(AiAssistError.FileNeedsText)))
    assertEquals(listOf(AiAssistFileOffer.ChoosePages, AiAssistFileOffer.OpenPampai), AiAssistFileOffer.forError(AiAssistError(AiAssistError.FilePages, pages = 40), followUp = true))
    assertEquals(listOf(AiAssistFileOffer.OpenPampai), AiAssistFileOffer.forError(AiAssistError(AiAssistError.FileNoReader)))
  }
}
