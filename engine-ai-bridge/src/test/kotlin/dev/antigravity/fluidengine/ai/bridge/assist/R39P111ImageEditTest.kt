@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P111ImageEditTest {
  @get:Rule val dir = TemporaryFolder()
  private fun request() = imageRequest(P32.png(16, 12), 16, 12)

  @Test fun conLaTastieraInCorsoUnaSolaFotoDellaGalleriaInCoda() = runTest {
    val k = P32Kit(this, dir.root)
    val stop = CompletableDeferred<Unit>()
    k.editor.script = { stop.await(); AiAssistImageEditOutput(it.image, it.mime) }
    val keyboard = k.client(P32.Keyboard)
    val gallery = k.client()
    keyboard.editImage(request())
    runCurrent()
    val first = request()
    gallery.editImage(first)
    runCurrent()
    assertEquals(1, gallery.imageEditStatus(first.opId).position)
    val extra = gallery.editImage(request())
    runCurrent()
    assertEquals(AiAssistError.Busy, (extra as? AiAssistImageEditStart.Refused)?.error?.code)
    assertEquals(2, k.opened.size)
    val last = request()
    keyboard.editImage(last)
    runCurrent()
    assertEquals(2, keyboard.imageEditStatus(last.opId).position)
    stop.complete(Unit)
    runCurrent()
    assertEquals(listOf(P32.Keyboard, P32.Gallery, P32.Keyboard), k.editor.calls.map { it.caller.packageName })
  }

  @Test fun ilLimiteTotaleValeAnchePerAppDiverse() = runTest {
    val k = P32Kit(this, dir.root, limits = AiAssistImageEditLimits(queueTotal = 1))
    val stop = CompletableDeferred<Unit>()
    k.editor.script = { stop.await(); AiAssistImageEditOutput(it.image, it.mime) }
    k.client(P32.Keyboard).editImage(request())
    runCurrent()
    k.client().editImage(request())
    runCurrent()
    val reply = k.client(P32.Keyboard).editImage(request())
    assertEquals(AiAssistError.Busy, (reply as? AiAssistImageEditStart.Refused)?.error?.code)
    stop.complete(Unit)
    runCurrent()
  }

  @Test fun duePostiConfiguratiAvvianoDueLavori() = runTest {
    val k = P32Kit(this, dir.root, limits = AiAssistImageEditLimits(running = 2))
    val stop = CompletableDeferred<Unit>()
    k.editor.script = { stop.await(); AiAssistImageEditOutput(it.image, it.mime) }
    k.client(P32.Keyboard).editImage(request())
    k.client().editImage(request())
    runCurrent()
    assertEquals(2, k.editor.calls.size)
    stop.complete(Unit)
    runCurrent()
  }

  @Test fun letturaFermaScadeEChiudeIlDescrittoreAncheSenzaUnByte() = runTest {
    val reading = CountDownLatch(1)
    val unlock = CountDownLatch(1)
    val closes = AtomicInteger()
    val incoming = object : AiAssistIncoming {
      override val stream = object : InputStream() {
        override fun read(): Int {
          reading.countDown()
          unlock.await(5, TimeUnit.SECONDS)
          return -1
        }
      }
      override fun close() { closes.incrementAndGet(); unlock.countDown() }
      override fun checkError() {}
    }
    val reader = object : AiAssistFileReader {
      override fun providerOwner(authority: String) = P32.Gallery
      override fun open(uri: String) = incoming
    }
    val b = EditBench(this, dir.root, reader = reader, io = Dispatchers.IO,
      limits = AiAssistImageEditLimits(transferMillis = 500))
    try {
      b.start()
      runCurrent()
      assertTrue(reading.await(3, TimeUnit.SECONDS))
      advanceTimeBy(501)
      runCurrent()
      assertTrue("lettura ancora ferma", unlock.await(1, TimeUnit.SECONDS))
      runCurrent()
      assertEquals(1, closes.get())
      val receipt = b.kit.receipts.all().single()
      assertEquals(AiAssistError.FileUnreadable, receipt.outcome)
      assertFalse(receipt.spent)
      assertTrue(b.kit.tempsEmpty())
      assertTrue(b.kit.editor.calls.isEmpty())
    } finally {
      unlock.countDown()
      b.kit.process.cancel()
    }
  }

  @Test fun istruzioneAssenteDalLavoroFinitoAncheSenzaAltreRichieste() = runTest {
    val b = EditBench(this, dir.root)
    b.start()
    runCurrent()
    assertTrue(b.kit.receipts.all().single().finished)
    val jobs = b.part.javaClass.getDeclaredField("jobs").apply { isAccessible = true }.get(b.part) as Map<*, *>
    for (op in jobs.values.filterNotNull()) {
      val parsed = op.javaClass.getDeclaredField("request").apply { isAccessible = true }.get(op) as? AiAssistImageEditWire.Parsed
      assertTrue("istruzione ancora raggiungibile", parsed?.instruction == null)
    }
  }

  @Test fun logRicevuteEdErroriNonConservanoIlTesto() = runTest {
    val b = EditBench(this, dir.root)
    b.kit.editor.script = { throw AiAssistException(AiAssistError(AiAssistError.ImageRefused, reason = it.instruction)) }
    b.start()
    runCurrent()
    val receipt = b.kit.receipts.all().single()
    assertEquals(AiAssistError.ImageRefused, receipt.outcome)
    assertNull(receipt.reason)
    val messages = b.kit.wire + b.log + listOf(receipt.toString(), b.kit.editor.calls.single().toString())
    assertTrue(messages.none { b.request.instruction in it || "content://" in it })
  }
}
