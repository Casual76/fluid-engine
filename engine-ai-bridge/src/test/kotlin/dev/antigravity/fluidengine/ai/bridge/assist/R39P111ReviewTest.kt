@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P111ReviewTest {
  @get:Rule val dir = TemporaryFolder()

  @Test fun dopoIlSiDueRichiesteGiaPreseNonPossonoEntrareInCodaInsieme() = runTest {
    val k = P32Kit(this, dir.root)
    val yes = CompletableDeferred<Boolean>()
    val unblock = CompletableDeferred<Unit>()
    k.editor.answer = { yes.await() }
    k.editor.script = { unblock.await(); AiAssistImageEditOutput(it.image, it.mime) }
    val gallery = k.client()
    val ids = List(2) { gallery.editImage(imageRequest(P32.png(16, 12), 16, 12, untrusted = true)).opId }
    runCurrent()
    assertTrue(ids.all { gallery.imageEditStatus(it).awaitingConfirmation })
    k.client(P32.Keyboard).editImage(imageRequest(P32.png(16, 12), 16, 12))
    runCurrent()
    yes.complete(true)
    runCurrent()
    val states = ids.map { gallery.imageEditStatus(it) }
    assertEquals(1, states.count { it.position == 1 })
    assertEquals(1, states.count { it.error?.code == AiAssistError.Busy && !it.spent })
    unblock.complete(Unit)
    runCurrent()
    assertEquals(2, k.editor.calls.size)
  }

  @Test fun annulloAllaFineDelSiNonLasciaUnPostoOccupato() = runTest {
    val b = EditBench(this, dir.root)
    val unblock = CompletableDeferred<Unit>()
    b.kit.editor.script = { unblock.await(); AiAssistImageEditOutput(it.image, it.mime) }
    b.start()
    runCurrent()
    val pkg = P32.Gallery
    val r = imageRequest(P32.png(16, 12), 16, 12, untrusted = true)
    val h = b.kit.sides.getValue(pkg).offer(r.image.source, P32.PampAI, P32.pampai.uid)
    fun status(method: String) = AiAssistImageEditWire.progressOf(r.opId, AiAssistHostProvider.dispatchExtension(
      method, b.host, P32.caller(pkg), AiAssistImageEditWire.statusRequest(r.opId), null).response)
    AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodEdit, b.host, P32.caller(pkg),
      AiAssistImageEditWire.request(r, h.uri, null), AiAssistListener { batch ->
        val event = AiAssistProtocol.batchOf(batch)!!.events.single()
        if (event.type == AiAssistProtocol.TYPE_CONFIRM && event.state == AiAssistProtocol.CONFIRM_DONE) {
          status(AiAssistImageEdit.MethodCancel)
        }
        true
      })
    runCurrent()
    val stopped = status(AiAssistImageEdit.MethodStatus)
    assertEquals(AiAssistError.Cancelled, stopped.error?.code)
    assertNull(stopped.position)
    assertNotEquals(AiAssistImageEdit.PhaseQueued, stopped.phase)
    unblock.complete(Unit)
    runCurrent()
    assertEquals(1, b.kit.editor.calls.size)
  }

  @Test fun seOpenTornaDopoLaScadenzaIlDescrittoreSiChiudeSenzaLeggere() = runTest {
    val entered = CountDownLatch(1)
    val unblock = CountDownLatch(1)
    val closed = CountDownLatch(1)
    val reads = AtomicInteger()
    val incoming = object : AiAssistIncoming {
      override val stream: java.io.InputStream get() { reads.incrementAndGet(); return byteArrayOf().inputStream() }
      override fun close() { closed.countDown() }
      override fun checkError() {}
    }
    val reader = object : AiAssistFileReader {
      override fun providerOwner(authority: String) = P32.Gallery
      override fun open(uri: String): AiAssistIncoming {
        entered.countDown()
        unblock.await(10, TimeUnit.SECONDS)
        return incoming
      }
    }
    val b = EditBench(this, dir.root, reader = reader, io = Dispatchers.IO,
      limits = AiAssistImageEditLimits(transferMillis = 100))
    try {
      b.start()
      runCurrent()
      assertTrue(entered.await(5, TimeUnit.SECONDS))
      advanceTimeBy(101)
      runCurrent()
      assertEquals(AiAssistError.FileUnreadable, b.kit.receipts.all().single().outcome)
    } finally {
      unblock.countDown()
    }
    assertTrue(closed.await(5, TimeUnit.SECONDS))
    assertEquals(0, reads.get())
    assertTrue(b.kit.tempsEmpty())
    assertTrue(b.kit.editor.calls.isEmpty())
  }
}
