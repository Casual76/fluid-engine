@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import java.io.File
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P109LateDeliveryTest {
  @get:Rule val dir = TemporaryFolder()

  private class Bench(val kit: P32Kit, val client: AiAssistClient, val id: String)

  /** Il servizio ha già risposto. La scadenza arriva durante la decodifica per la ricomposizione. */
  private suspend fun TestScope.bench(
    mask: ByteArray? = null,
    afterTimeout: (P32Kit, String) -> Unit = { _, _ -> },
  ): Bench {
    var paid = false
    lateinit var k: P32Kit
    lateinit var id: String
    val codec = object : AiAssistImageCodec by TestImageCodec {
      override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
        if (paid) {
          paid = false
          testScheduler.advanceTimeBy(60_001)
          afterTimeout(k, id)
        }
        return TestImageCodec.decode(bytes, maxPixels)
      }
    }
    k = P32Kit(this, dir.newFolder(), codec = codec)
    k.editor.script = { call -> paid = true; AiAssistImageEditOutput(call.image, call.mime) }
    val request = imageRequest(P32.png(320, 240), 320, 240, mask = mask)
    id = request.opId
    val client = k.client()
    client.editImage(request)
    runCurrent()
    runCurrent()
    assertEquals(1, k.editor.calls.size)
    val receipt = k.receipts.all().single()
    assertEquals(AiAssistImageEdit.ReasonDeliveryTimeout, receipt.reason)
    assertTrue(receipt.spent)
    return Bench(k, client, id)
  }

  private suspend fun TestScope.slotFree(k: P32Kit) {
    k.editor.script = { AiAssistImageEditOutput(it.image, it.mime) }
    val c = k.client(P32.Keyboard)
    val id = c.editImage(imageRequest(P32.png(16, 12), 16, 12)).opId
    runCurrent()
    assertTrue("posto occupato", c.imageEditStatus(id).done)
  }

  @Test fun t1_scadenzaDuranteRicomposizioneSenzaMaschera() = runTest {
    val b = bench()
    val state = b.client.imageEditStatus(b.id)
    slotFree(b.kit)
    assertNotNull(state.result)
  }

  @Test fun t1b_scadenzaDuranteRicomposizioneConMaschera() = runTest {
    val b = bench(mask = P32.mask(320, 240) { x, _ -> x < 40 })
    assertNotNull(b.client.imageEditStatus(b.id).result)
  }

  @Test fun t9_scadenzaInRicomposizionePoiAnnullo() = runTest {
    val b = bench { k, id ->
      AiAssistHostProvider.dispatchExtension(AiAssistImageEdit.MethodCancel, k.host, P32.caller(P32.Gallery),
        AiAssistImageEditWire.statusRequest(id), null)
    }
    assertNull(b.client.imageEditStatus(b.id).result)
    assertTrue(b.kit.index.all().isEmpty())
    assertEquals(0, File(b.kit.dir, "results/edit").list()?.size ?: 0)
  }

  @Test fun t9b_scadenzaInRicomposizionePoiRevoca() = runTest {
    val b = bench { k, _ ->
      k.host.setNeedConsent(P32.Gallery, AiAssistError.NeedsImageEdit, AiAssistConsentState.Denied)
    }
    assertNull(b.client.imageEditStatus(b.id).result)
    assertTrue(b.kit.index.all().isEmpty())
    assertEquals(0, File(b.kit.dir, "results/edit").list()?.size ?: 0)
    assertTrue(b.kit.grants.isEmpty())
  }
}
