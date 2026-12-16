@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ai.bridge.assist

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class R39P110ReviewTest {
  @get:Rule val dir = TemporaryFolder()

  @Test fun d_mascheraRgbaOpaca() = runTest {
    val k = P32Kit(this, dir.root)
    val m = P32.png(32, 24) { x, _ -> if (x < 4) -1 else 0xFF000000.toInt() }
    val r = imageRequest(P32.png(32, 24), 32, 24, mask = m)
    k.client().editImage(r)
    runCurrent()
    val call = k.editor.calls.single()
    assertEquals(AiAssistImageEdit.MaskComposited, call.maskMode)
  }

  @Test fun sogliaLuminositaAncheConAlfaTuttaOpacaEColoreUniforme() {
    fun bits(vararg px: Int) = AiAssistMask.of(AiAssistRaster(px.size, 1, px), alpha = true).bits.toList()
    assertEquals(listOf(false, true), bits(0xFF7F7F7F.toInt(), 0xFF808080.toInt()))
    assertEquals(listOf(true, false), bits(0xFF000000.toInt(), 0x7FFFFFFF))
    assertEquals(listOf(false, false), bits(0xFF000000.toInt(), 0xFF000000.toInt()))
    assertEquals(listOf(false, false), bits(0xFF7F7F7F.toInt(), 0xFF7F7F7F.toInt()))
    assertEquals(listOf(true, true), bits(0xFF808080.toInt(), 0xFF808080.toInt()))
    assertEquals(listOf(false, false), bits(0, 0x00FFFFFF))
  }

  @Test fun ilServizioRiceveSoloIlRitaglioDellaMascheraOpaca() = runTest {
    val k = P32Kit(this, dir.root)
    val mask = P32.png(640, 480) { x, y -> if (x in 40..55 && y in 40..55) -1 else 0xFF000000.toInt() }
    val id = k.client().editImage(imageRequest(P32.png(640, 480), 640, 480, mask = mask)).opId
    runCurrent()
    val call = k.editor.calls.single()
    assertTrue(call.width < 640 && call.height < 480)
    val result = k.client().imageEditStatus(id).result!!
    assertEquals(640, result.width)
    assertEquals(480, result.height)
  }
}
