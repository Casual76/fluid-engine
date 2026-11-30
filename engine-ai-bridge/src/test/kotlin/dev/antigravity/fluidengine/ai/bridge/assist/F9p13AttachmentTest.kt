package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F9.13, pezzo 3 · Il provider dell'indirizzo usa e getta nell'app (la parte senza Android): solo l'uid di PampAI, una
 * lettura sola, le scadenze, le chiusure attive, il tubo che porta l'errore a chi legge, mai un byte oltre il peso
 * dichiarato, l'impronta, la cartella sicura rifiutata, nessun gettone dopo la morte dell'app. E il percorso chiesto
 * dall'archivio (29/11): **un PDF dentro uno ZIP**, la sorgente e' il flusso della voce e il peso e' `null`.
 */
class F9p13AttachmentTest {

  private val pampaiUid = 10_123
  private var now = 0L
  private val timers = ManualTimers { now }
  private val granted = ArrayList<String>()
  private val revoked = ArrayList<String>()

  private fun registry(run: (() -> Unit) -> Unit = { it() }) = AiAssistAttachmentRegistry(
    authority = "dev.prova.archivio.ai.attach",
    clock = { now },
    grant = { pkg, uri -> granted += "$pkg $uri" },
    revoke = { pkg, uri -> revoked += "$pkg $uri" },
    schedule = { d, t -> timers.schedule(d, t) },
    run = run,
  )

  private fun source(bytes: ByteArray, size: Long? = bytes.size.toLong(), sensitive: Boolean = false, closed: BooleanArray? = null) = object : AiAssistFileSource() {
    override val size: Long? = size
    override val sensitive: Boolean = sensitive
    override fun open(): InputStream = ByteArrayInputStream(bytes)
    override fun close() { closed?.set(0, true) }
  }

  private fun readAll(pipe: TestPipe): ByteArray {
    val out = ByteArrayOutputStream()
    pipe.input.copyTo(out)
    return out.toByteArray()
  }

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  @Test fun `l'indirizzo non dice niente del file, e il permesso e' di sola lettura per PampAI`() {
    val r = registry()
    val h = r.offer(source(fakePdf(3)), "dev.pampa.pampai", pampaiUid)
    assertTrue(h.uri.startsWith("content://dev.prova.archivio.ai.attach/f/"))
    assertFalse(h.uri.contains("Contratto") || h.uri.contains("pdf"))
    assertEquals(22, h.uri.substringAfterLast('/').length)
    assertEquals(listOf("dev.pampa.pampai ${h.uri}"), granted)
    assertFalse(h.toString().contains(h.uri))
  }

  @Test fun `una lettura da un altro uid, una seconda apertura, dopo 60 s, dopo la ricevuta, dopo Ferma - rifiutate`() {
    val r = registry()
    val h = r.offer(source(fakePdf(3)), "dev.pampa.pampai", pampaiUid)
    val token = r.tokenOf(h.uri)!!
    try { r.open(token, 10_999) { TestPipe().let { it.incoming() to it } }; fail("un altro uid") } catch (e: SecurityException) { }
    // La prima lettura vera va.
    val pipe = TestPipe()
    r.open(token, pampaiUid) { pipe.incoming() to pipe }
    assertEquals(sha(fakePdf(3)), sha(readAll(pipe)))
    assertEquals(sha(fakePdf(3)), h.sha256)
    assertEquals(AiAssistAttachmentHandle.State.Delivered, h.state)
    // Una seconda apertura: il gettone non c'e' piu'.
    try { r.open(token, pampaiUid) { TestPipe().let { it.incoming() to it } }; fail("seconda apertura") } catch (e: FileNotFoundException) { }
    assertTrue("il permesso tolto alla fine della lettura", revoked.contains("dev.pampa.pampai ${h.uri}"))

    // Mai aperto entro 60 s: il gettone muore da solo.
    val late = r.offer(source(fakePdf(1)), "dev.pampa.pampai", pampaiUid)
    now = 60_000
    timers.fire(now)
    assertEquals(AiAssistAttachmentHandle.State.Failed, late.state)
    try { r.open(r.tokenOf(late.uri)!!, pampaiUid) { TestPipe().let { it.incoming() to it } }; fail("dopo 60 s") } catch (e: FileNotFoundException) { }

    // Dopo la ricevuta (close) e dopo Ferma (close): rifiutate.
    val receipt = r.offer(source(fakePdf(1)), "dev.pampa.pampai", pampaiUid)
    receipt.close()
    try { r.open(r.tokenOf(receipt.uri)!!, pampaiUid) { TestPipe().let { it.incoming() to it } }; fail("dopo la ricevuta") } catch (e: FileNotFoundException) { }
    assertEquals(0, r.live())
  }

  @Test fun `una sorgente ferma 15 s si chiude con un errore, e l'errore arriva a chi legge`() {
    val r = registry(run = { Thread(it).apply { isDaemon = true }.start() })
    val release = CountDownLatch(1)
    val closedSource = BooleanArray(1)
    val stuck = object : AiAssistFileSource() {
      override val size: Long? = 10_000
      override fun open(): InputStream = object : InputStream() {
        var sent = 0
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (sent < 100) { sent += 100; return 100 }
          // Il NAS non risponde piu': si sblocca solo quando la sorgente viene chiusa.
          release.await(10, TimeUnit.SECONDS)
          throw IOException("chiusa")
        }
      }
      override fun close() { closedSource[0] = true; release.countDown() }
    }
    val h = r.offer(stuck, "dev.pampa.pampai", pampaiUid)
    val pipe = TestPipe()
    r.open(r.tokenOf(h.uri)!!, pampaiUid) { pipe.incoming() to pipe }
    // Arrivano i primi byte, poi niente: dopo 15 s il guardiano chiude.
    waitUntil { h.bytes == 100L }
    now = 15_000
    timers.fire(now)
    assertEquals("stalled", pipe.error)
    assertTrue(closedSource[0])
    assertEquals(AiAssistAttachmentHandle.State.Failed, h.state)
    val incoming = pipe.incoming()
    incoming.stream.readBytes()
    try { incoming.checkError(); fail("chi legge vede l'errore") } catch (e: IOException) { assertTrue(e.message!!.contains("stalled")) }
  }

  @Test fun `abort a meta', per il NAS che cade`() {
    val r = registry(run = { Thread(it).apply { isDaemon = true }.start() })
    val release = CountDownLatch(1)
    val nas = object : AiAssistFileSource() {
      override val size: Long? = null
      override fun open(): InputStream = object : InputStream() {
        var first = true
        override fun read(): Int = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
          if (first) { first = false; return 50 }
          release.await(10, TimeUnit.SECONDS)
          throw IOException("rete persa")
        }
      }
      override fun close() { release.countDown() }
    }
    val h = r.offer(nas, "dev.pampa.pampai", pampaiUid)
    val pipe = TestPipe()
    r.open(r.tokenOf(h.uri)!!, pampaiUid) { pipe.incoming() to pipe }
    waitUntil { h.bytes == 50L }
    h.abort()
    assertEquals("aborted", pipe.error)
    assertEquals(AiAssistAttachmentHandle.State.Failed, h.state)
    assertNull(h.sha256)
    assertTrue(revoked.any { it.endsWith(h.uri) })
  }

  @Test fun `nessun byte oltre il peso dichiarato, e meno byte e' un file cambiato`() {
    val r = registry()
    val more = r.offer(source(ByteArray(5_000) { 7 }, size = 3_000), "dev.pampa.pampai", pampaiUid)
    val pipe = TestPipe()
    r.open(r.tokenOf(more.uri)!!, pampaiUid) { pipe.incoming() to pipe }
    assertEquals("mai un byte oltre il peso", 3_000, readAll(pipe).size)
    assertEquals(AiAssistError.FileChanged, pipe.error)
    val fewer = r.offer(source(ByteArray(1_000) { 7 }, size = 3_000), "dev.pampa.pampai", pampaiUid)
    val p2 = TestPipe()
    r.open(r.tokenOf(fewer.uri)!!, pampaiUid) { p2.incoming() to p2 }
    assertEquals(1_000, readAll(p2).size)
    assertEquals(AiAssistError.FileChanged, p2.error)
  }

  @Test fun `un PDF dentro uno ZIP - il flusso della voce, peso null, impronta uguale`() {
    // L'archivio apre la voce dello ZIP (il peso della voce non e' affidabile) e passa il suo flusso.
    val pdf = fakePdf(12, filler = 30_000)
    val zip = ByteArrayOutputStream().also { out ->
      ZipOutputStream(out).use { z ->
        z.putNextEntry(ZipEntry("cartella/Bolletta.pdf")); z.write(pdf); z.closeEntry()
        z.putNextEntry(ZipEntry("altro.txt")); z.write("non deve passare".toByteArray()); z.closeEntry()
      }
    }.toByteArray()
    val entries = ZipInputStream(ByteArrayInputStream(zip))
    while (entries.nextEntry?.name != "cartella/Bolletta.pdf") Unit
    val r = registry()
    val h = r.offer(AiAssistFileSource.stream(entries, size = null), "dev.pampa.pampai", pampaiUid)
    val pipe = TestPipe()
    r.open(r.tokenOf(h.uri)!!, pampaiUid) { pipe.incoming() to pipe }
    val read = readAll(pipe)
    assertEquals("solo la voce, non il resto dello ZIP", sha(pdf), sha(read))
    assertEquals(sha(pdf), h.sha256)
    assertNull(pipe.error)

    // E dalla parte di PampAI il tetto vale durante la lettura: una voce oltre il tetto si ferma a maxBytes + 1.
    val big = fakePdf(2, filler = 200_000)
    val bigZip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { z -> z.putNextEntry(ZipEntry("Grande.pdf")); z.write(big); z.closeEntry() } }.toByteArray()
    val bigEntry = ZipInputStream(ByteArrayInputStream(bigZip)).also { it.nextEntry }
    val r2 = registry(run = { Thread(it).apply { isDaemon = true }.start() })
    val hb = r2.offer(AiAssistFileSource.stream(bigEntry, size = null), "dev.pampa.pampai", pampaiUid)
    val p2 = TestPipe(bufferBytes = 4_096)
    r2.open(r2.tokenOf(hb.uri)!!, pampaiUid) { p2.incoming() to p2 }
    val temp = java.io.File.createTempFile("f9p13", ".part")
    val wanted = AiAssistFileGate.Wanted(AiAssistFileForm.Original, AiAssistFileTypes.Pdf, AiAssistFileTypes.Pdf, declared = null, maxBytes = 100_000, pages = null, pageLimit = 100)
    val result = AiAssistFileGate.receive(p2.incoming(), temp, wanted, FakePdfPages()) { false }
    assertEquals(AiAssistError(AiAssistError.FileTooLarge, maxBytes = 100_000), (result as AiAssistGateResult.Refused).error)
    assertFalse("niente resta di un file arrivato a meta'", temp.exists())
    // Chi scrive smette: il lato di chi legge e' chiuso.
    waitUntil { hb.state == AiAssistAttachmentHandle.State.Failed || hb.state == AiAssistAttachmentHandle.State.Closed }
    assertTrue("non si legge oltre il tetto e il buffer", hb.bytes < 100_000 + 2 * 65_536 + 4_096)
  }

  @Test fun `una sorgente della cartella sicura e' rifiutata prima di creare l'indirizzo`() {
    val r = registry()
    val closed = BooleanArray(1)
    try {
      r.offer(source(fakePdf(1), sensitive = true, closed = closed), "dev.pampa.pampai", pampaiUid)
      fail("cartella sicura")
    } catch (e: AiAssistAttachmentRefused) {
      assertEquals(AiAssistError.FileSensitive, e.error.code)
    }
    assertTrue(closed[0])
    assertEquals(0, r.live())
    assertTrue(granted.isEmpty())
    // Anche il testo estratto di un file della cartella sicura.
    try { r.offer(AiAssistFileSource.text("dal passaporto", sensitive = true), "dev.pampa.pampai", pampaiUid); fail() } catch (e: AiAssistAttachmentRefused) { }
  }

  @Test fun `nessun gettone dopo la morte finta dell'app`() {
    val before = registry()
    val h = before.offer(source(fakePdf(1)), "dev.pampa.pampai", pampaiUid)
    // L'app muore: la tabella era solo in memoria. Il processo nuovo ha un registro vuoto.
    val after = registry()
    try { after.open(after.tokenOf(h.uri)!!, pampaiUid) { TestPipe().let { it.incoming() to it } }; fail() } catch (e: FileNotFoundException) { }
    assertEquals(0, after.live())
    // Un indirizzo di un'altra forma non e' nemmeno un gettone.
    assertNull(after.tokenOf("content://dev.prova.archivio.ai.attach/../f/x"))
    assertNull(after.tokenOf("content://altra.app.ai.attach/f/${h.uri.substringAfterLast('/')}"))
    assertNotNull(after.tokenOf(h.uri))
  }

  private fun waitUntil(condition: () -> Boolean) {
    val end = System.currentTimeMillis() + 5_000
    while (!condition()) {
      if (System.currentTimeMillis() > end) fail("tempo scaduto")
      Thread.sleep(5)
    }
  }
}
