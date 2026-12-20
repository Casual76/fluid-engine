@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.1 · MG-35 · Una consegna in ritardo non riporta una foto che nel frattempo è stata scartata: anche se lo scarto cade proprio
 * mentre la foto si pubblica, se dopo il «no» arriva un altro sì, o se l'assistenza si spegne. Nate come sonde della revisione
 * indipendente del 20/12/2026, rosse sulla prima versione della correzione.
 */
class R391MG35LateDiscardTest {
  @get:Rule val dir = TemporaryFolder()

  private fun ask(k: P32Kit, id: String, method: String) {
    AiAssistHostProvider.dispatchExtension(method, k.host, P32.caller(P32.Gallery), AiAssistImageEditWire.statusRequest(id), null)
  }

  /** Il servizio ha risposto, la decodifica supera la scadenza, e [then] succede lì dentro: la foto non è ancora pubblicata. */
  private suspend fun TestScope.late(
    index: AiAssistResultIndex = InMemoryAiAssistResultIndex(),
    before: (P32Kit) -> Unit = {},
    then: (P32Kit, String) -> Unit,
  ): Pair<P32Kit, String> {
    var paid = false
    lateinit var k: P32Kit
    lateinit var id: String
    val codec = object : AiAssistImageCodec by TestImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
        if (paid) {
          paid = false
          testScheduler.advanceTimeBy(60_001)
          then(k, id)
        }
        return TestImageCodec.decode(bytes, maxPixels)
      }
    }
    k = P32Kit(this, dir.newFolder(), codec = codec, index = index)
    before(k)
    k.editor.script = { call -> paid = true; AiAssistImageEditOutput(call.image, call.mime) }
    val request = imageRequest(P32.png(64, 48), 64, 48)
    id = request.opId
    k.client().editImage(request)
    runCurrent()
    runCurrent()
    assertEquals(1, k.editor.calls.size)
    return k to id
  }

  private fun photos(k: P32Kit, id: String) = k.results.forOp(P32.Gallery, id).size

  @Test fun senzaScartoLaFotoArriva() = runTest {
    val (k, id) = late { _, _ -> }
    assertEquals(1, photos(k, id))
  }

  @Test fun unNoSeguitoDaUnSiNonRiapreQuellaFoto() = runTest {
    val (k, id) = late { k, _ ->
      k.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
      k.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Allowed)
    }
    assertEquals("foto arrivata dopo un «no»", 0, photos(k, id))
  }

  @Test fun conLAssistenzaSpentaLaFotoNonArriva() = runTest {
    val (k, id) = late { k, _ -> k.host.cancelAll() }
    assertEquals("foto arrivata dopo cancelAll", 0, photos(k, id))
  }

  @Test fun loScartoMentreLaConsegnaPubblica() = runTest { race(AiAssistImageEdit.MethodRelease) }

  @Test fun lAnnulloMentreLaConsegnaPubblica() = runTest { race(AiAssistImageEdit.MethodCancel) }

  /** Chi scarta ha già cercato la foto e non l'ha trovata, ma non ha ancora lasciato il segno: la consegna pubblica in mezzo. */
  private suspend fun TestScope.race(method: String) {
    val inside = CountDownLatch(1)
    val go = CountDownLatch(1)
    var armed = false
    val base = InMemoryAiAssistResultIndex()
    val index = object : AiAssistResultIndex by base {
      override fun remove(id: String) {
        base.remove(id)
        if (armed) { armed = false; inside.countDown(); assertTrue(go.await(20, TimeUnit.SECONDS)) }
      }
    }
    lateinit var other: Thread
    var entered = false
    val (k, id) = late(index, before = { k ->
      // Un'altra foto della stessa app che scade nel frattempo: `forOp` la toglie fuori dal lucchetto, e lì ci si ferma.
      val f = k.results.newFile(AiAssistResult.KindEdit).apply { writeBytes(byteArrayOf(1, 2, 3)) }
      k.results.publish(P32.Gallery, AiAssistResult.KindEdit, AiAssistFileTypes.Png, f, ttlMillis = 30_000, opId = "altra-foto-000000")
    }) { k, id ->
      armed = true
      other = thread { ask(k, id, method) }
      entered = inside.await(20, TimeUnit.SECONDS)
    }
    val before = photos(k, id)
    go.countDown()
    other.join(20_000)
    assertFalse(other.isAlive)
    assertTrue("la prova non è entrata nella finestra", entered)
    assertEquals("la consegna deve aver pubblicato dentro la finestra", 1, before)
    assertEquals("foto rimasta dopo $method", 0, photos(k, id))
    assertTrue(base.all().isEmpty())
  }
}
