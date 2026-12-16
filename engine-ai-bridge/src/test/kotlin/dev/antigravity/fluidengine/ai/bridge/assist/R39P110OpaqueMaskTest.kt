@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P110OpaqueMaskTest {
  @get:Rule val dir = TemporaryFolder()

  private suspend fun TestScope.maskCase(mask: ByteArray): P32Kit {
    val k = P32Kit(this, dir.newFolder())
    k.client().editImage(imageRequest(P32.png(320, 240), 320, 240, mask = mask))
    runCurrent()
    return k
  }

  @Test fun m1_operaNeraNessunaZona() = runTest {
    val k = maskCase(P32.png(320, 240) { _, _ -> 0xFF000000.toInt() })
    assertTrue(k.editor.calls.isEmpty())
    val receipt = k.receipts.all().single()
    assertEquals(AiAssistImageEdit.ReasonMaskEmpty, receipt.reason)
    assertFalse(receipt.spent)
  }

  @Test fun m2_quasiNera() = runTest {
    val k = maskCase(P32.png(320, 240) { x, y -> if (x == 3 && y == 3) 0xFF010101.toInt() else 0xFF000000.toInt() })
    assertTrue(k.editor.calls.isEmpty())
    val receipt = k.receipts.all().single()
    assertEquals(AiAssistImageEdit.ReasonMaskEmpty, receipt.reason)
    assertFalse(receipt.spent)
  }

  @Test fun m3_quasiBianca() = runTest {
    val k = maskCase(P32.png(320, 240) { x, _ -> if (x % 2 == 0) 0xFFFEFEFE.toInt() else -1 })
    assertNull(k.editor.calls.single().maskMode)
  }

  @Test fun m4_bordoSfumato() = runTest {
    val k = maskCase(P32.png(320, 240) { x, y ->
      val d = maxOf(kotlin.math.abs(x - 160), kotlin.math.abs(y - 120)); val v = (255 - (d - 20).coerceAtLeast(0) * 16).coerceIn(0, 255)
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    })
    assertEquals("composited", k.editor.calls.single().maskMode)
  }

  @Test fun biancaUniformeValeMascheraPiena() = runTest {
    val k = maskCase(P32.png(320, 240) { _, _ -> -1 })
    assertNull(k.editor.calls.single().maskMode)
    assertEquals(AiAssistImageEdit.StateDone, k.receipts.all().single().state)
  }
}
