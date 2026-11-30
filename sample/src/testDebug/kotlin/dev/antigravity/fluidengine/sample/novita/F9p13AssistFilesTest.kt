package dev.antigravity.fluidengine.sample.novita

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAttachmentProvider
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistAttachments
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistContentFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileReader
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistIncoming
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * F9.13, pezzo 8 · Il file ad Aria nella galleria, con Android vero (Robolectric): la galleria manda il file col provider
 * dell'engine dichiarato nel suo manifest, la PampAI di prova (alla 4) lo legge dall'indirizzo usa e getta, lo salva nella
 * chat e risponde. Un PDF, una foto, un testo, la domanda dopo, la X che non ferma, il visore chiuso a meta' e l'app
 * riaperta che ritrova la risposta, il rimando come testo quando il modello
 * cambia, la copia scaduta; e il provider dei file con Android (prima stava nel ponte, che resta senza Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F9p13AssistFilesTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val pkg get() = context.packageName
  private val client by lazy { F9p1FakePampai.client(context) }

  @Before fun allow() {
    // Prima di nascere, la PampAI di prova prende il lettore che aspetta l'app (vedi F9p13PatientReader).
    F9p1FakePampai.fileReaderForTests = { F9p13PatientReader(AiAssistContentFileReader(it)) }
    val host = F9p1FakePampai.host(context)
    host.setAppConsent(pkg, AiAssistConsentState.Allowed)
    host.setFileConsent(pkg, AiAssistConsentState.Allowed)
    F9p13FakeModels.readsPdf = true
    F9p13FakeModels.daysAhead = 0
  }

  @After fun stop() {
    F9p1FakePampai.host(context).cancelAll()
    F9p13FakeModels.readsPdf = true
    F9p13FakeModels.daysAhead = 0
    F9p1FakePampai.fileReaderForTests = null
    ShadowBinder.reset()
  }

  private fun file(bytes: ByteArray = F9p13SamplePdf, type: String = AiAssistFileTypes.Pdf, form: String = AiAssistFileForm.Original, name: String = F9p13SampleName, pages: AiAssistPageRange? = AiAssistPageRange(1, 40, 120)) =
    AiAssistFile(name, type, form, AiAssistFileSource.bytes(bytes), pages)

  private fun start(question: String, chat: AiAssistChat, file: AiAssistFile? = null): AiAssistStart = runBlocking {
    withTimeout(20_000) { client.start(AiAssistRequest(AiAssistTask.answer(question), chat = chat, file = file)) }
  }

  private fun finish(ticket: AiAssistTicket): AiAssistProgress = runBlocking { withTimeout(30_000) { client.observe(ticket).last() } }

  private fun started(r: AiAssistStart): AiAssistTicket = (r as? AiAssistStart.Started)?.ticket ?: throw AssertionError("rifiutata: ${(r as AiAssistStart.Refused).error}")

  @Test fun `le scene sono nell'indice`() {
    assertEquals(listOf("file-ad-aria", "file-cambio-modello"), F9p13Section.scenes.map { it.id })
    assertTrue(NewElementSections.contains(F9p13Section))
    assertEquals(3, F9p13TryItems.size)
  }

  @Test fun `un PDF - letto, salvato nella chat, le pagine scelte, la risposta, e l'indirizzo chiuso`() {
    val ticket = started(start("Quando scade la disdetta?", AiAssistChat.New, file()))
    val last = finish(ticket)
    assertTrue("$last", last.done)
    assertEquals(F9p13SamplePdf.size.toLong(), last.fileReceivedBytes)
    assertEquals(AiAssistFileForm.Original, last.fileUse?.form)
    assertEquals(AiAssistPageRange(1, 40, 120), last.fileUse?.pages)
    assertTrue(last.text, last.text.contains("31 marzo"))
    val info = runBlocking { client.chatInfo(ticket.chatId!!) }
    assertTrue(info.exists)
    assertTrue(info.filePresent)
    assertEquals(1, info.questions)
  }

  @Test fun `una foto e un testo`() {
    val jpeg = ByteArray(3_000) { i -> when (i) { 0 -> 0xFF.toByte(); 1 -> 0xD8.toByte(); 2 -> 0xFF.toByte(); else -> 7 } }
    val photo = finish(started(start("Cosa c'è?", AiAssistChat.New, file(jpeg, AiAssistFileTypes.Jpeg, name = "foto.jpg", pages = null))))
    assertTrue("$photo", photo.done)
    assertEquals(AiAssistFileForm.Original, photo.fileUse?.form)
    val text = finish(started(start("Quando scade la disdetta?", AiAssistChat.New, file("[Pagina 1]\nLa disdetta entro il 31 marzo.".toByteArray(), "text/plain", AiAssistFileForm.Text, "note.txt", pages = null))))
    assertTrue("$text", text.done)
    assertEquals(AiAssistFileForm.Text, text.fileUse?.form)
  }

  @Test fun `la domanda dopo, e la X che non ferma`() {
    val first = started(start("Quando scade la disdetta?", AiAssistChat.New, file()))
    finish(first)
    val second = started(start("E il preavviso?", AiAssistChat.Existing(first.chatId!!)))
    // La X: si guarda il primo stato e si smette di raccogliere.
    runBlocking { withTimeout(20_000) { client.observe(second).first() } }
    val last = finish(second)
    assertTrue("$last", last.done)
    assertTrue(last.text, last.text.contains("preavviso"))
    assertEquals(2, runBlocking { client.chatInfo(first.chatId!!) }.questions)
  }

  @Test fun `il visore chiuso a meta - la risposta finisce, e l'app riaperta la ritrova`() {
    // Il visore si chiude subito dopo l'invio: nessuno osserva, la domanda continua.
    val ticket = started(start("Quando scade la disdetta?", AiAssistChat.New, file()))
    // L'app riaperta: un cliente nuovo, che il biglietto non lo conosce e si riattacca a PampAI.
    val reopened = F9p1FakePampai.client(context)
    val last = runBlocking { withTimeout(30_000) { reopened.observe(ticket).last() } }
    assertTrue("$last", last.done)
    assertTrue(last.text, last.text.contains("31 marzo"))
    assertEquals(1, runBlocking { reopened.chatInfo(ticket.chatId!!) }.questions)
  }

  @Test fun `il modello cambia - il visore propone il testo, e il rimando nella stessa chat risponde`() {
    val first = started(start("Quando scade la disdetta?", AiAssistChat.New, file()))
    finish(first)
    F9p13FakeModels.readsPdf = false
    val refused = start("E il preavviso?", AiAssistChat.Existing(first.chatId!!)) as AiAssistStart.Refused
    assertEquals(AiAssistError.FileNeedsText, refused.error.code)
    val asText = file("[Pagina 1]\nIl preavviso è di sei mesi.".toByteArray(), form = AiAssistFileForm.Text)
    val again = finish(started(start("E il preavviso?", AiAssistChat.Existing(first.chatId!!), asText)))
    assertTrue("$again", again.done)
    assertEquals(AiAssistFileForm.Text, again.fileUse?.form)
  }

  @Test fun `la copia scaduta - file_expired, e si rimanda`() {
    val first = started(start("Quando scade la disdetta?", AiAssistChat.New, file()))
    finish(first)
    F9p13FakeModels.daysAhead = 31
    F9p1FakePampai.host(context).sweepFiles()
    assertTrue(!runBlocking { client.chatInfo(first.chatId!!) }.filePresent)
    val refused = start("E adesso?", AiAssistChat.Existing(first.chatId!!)) as AiAssistStart.Refused
    assertEquals(AiAssistError.FileExpired, refused.error.code)
    val resent = finish(started(start("E adesso?", AiAssistChat.Existing(first.chatId!!), file())))
    assertTrue("$resent", resent.done)
  }

  @Test fun `il provider dei file - senza dichiararlo un errore chiaro, solo lettura, solo l'uid di PampAI`() {
    // Un'app che non lo dichiara: un altro pacchetto, nessun provider nel manifest.
    val other = object : ContextWrapper(context) { override fun getPackageName(): String = "dev.prova.senza.provider" }
    try {
      AiAssistAttachments.offer(other, AiAssistFileSource.bytes(F9p13SamplePdf), pkg, 10_123)
      fail("senza il provider")
    } catch (e: IllegalStateException) {
      assertTrue(e.message, e.message!!.contains("AiAssistAttachmentProvider") && e.message!!.contains("grantUriPermissions"))
    }
    // La galleria lo dichiara: l'indirizzo nasce, e il provider serve solo in lettura e solo all'uid legato al gettone.
    val handle = AiAssistAttachments.offer(context, AiAssistFileSource.bytes(F9p13SamplePdf), pkg, 10_123)
    val provider = Robolectric.buildContentProvider(AiAssistAttachmentProvider::class.java)
      .create(ProviderInfo().apply { authority = "$pkg.ai.attach.prova"; grantUriPermissions = true; exported = false }).get()
    val uri = Uri.parse(handle.uri)
    try { provider.openFile(uri, "w"); fail("scrittura") } catch (e: SecurityException) { }
    ShadowBinder.setCallingUid(10_999)
    try { provider.openFile(uri, "r"); fail("un altro uid") } catch (e: SecurityException) { }
    handle.close()
    ShadowBinder.setCallingUid(10_123)
    try { provider.openFile(uri, "r"); fail("chiuso") } catch (e: java.io.FileNotFoundException) { }
    assertNotNull(provider)
  }
}

/**
 * Il lettore della PampAI di prova per Robolectric. Nel telefono il tubo di Android (`createReliablePipe`) aspetta che
 * l'app scriva; in Robolectric 4.17 e' un file temporaneo, e chi legge puo' trovare la fine prima che l'app abbia scritto
 * un byte (il file arriva «cambiato», o vuoto). Qui la fine vale solo se dura [quietMillis]: le prove non dipendono piu'
 * da chi arriva prima. Il resto (il proprietario del provider, l'errore dell'app) e' quello dell'engine.
 */
internal class F9p13PatientReader(private val inner: AiAssistFileReader, private val quietMillis: Long = 400) : AiAssistFileReader {
  override fun providerOwner(authority: String): String? = inner.providerOwner(authority)

  override fun open(uri: String): AiAssistIncoming {
    val incoming = inner.open(uri)
    val patient = object : java.io.InputStream() {
      override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
      }

      override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        var quietSince = -1L
        while (true) {
          val n = incoming.stream.read(b, off, len)
          if (n != -1) return n
          val now = System.nanoTime() / 1_000_000
          if (quietSince < 0) quietSince = now else if (now - quietSince >= quietMillis) return -1
          Thread.sleep(10)
        }
      }

      override fun close() = incoming.stream.close()
    }
    return object : AiAssistIncoming {
      override val stream: java.io.InputStream = patient
      override fun checkError() = incoming.checkError()
      override fun close() = incoming.close()
    }
  }
}
