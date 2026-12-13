package dev.antigravity.fluidengine.ui.glass.field

import dev.antigravity.fluidengine.ui.glass.backdrop.RuntimeShaderCacheImpl
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il corpo a otto pezzi si scalda anche nel disegno di [GlassBodyFallback] che aspetta la lettura della memoria: lo stesso
 * programma come pennello sul suo ingresso trasparente. Senza, sul Galaxy S25 il primo push o il primo zoom dopo
 * l'installazione compilava quel programma nel suo fotogramma (12/12/2026).
 *
 * Il compilatore AGSL di Robolectric non accetta i programmi del corpo: qui il disegno si prova con un programma piccolo
 * che ha lo stesso ingresso `content`. Robolectric compila davvero l'AGSL solo con la grafica nativa.
 */
@RunWith(RobolectricTestRunner::class)
class GlassWarmUpWaitingBodyTest {

  private val body = """
    uniform shader content;
    half4 main(float2 coord) { return content.eval(coord) + half4(0.1); }
  """.trimIndent()

  @Test
  @Config(sdk = [35])
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theWaitingBodyIsOneMoreDrawingOfTheSameFrame() {
    val shader = RuntimeShaderCacheImpl().obtainRuntimeShader("prova", body)
    val frame = GlassOffscreenWarmer.Frame(116, 116)
    try {
      frame.recordWaitingBody(shader, padding = 12.6f, density = 2.625f)
      frame.recordWaitingBody(shader, padding = 0f, density = 2.625f)
      assertEquals(2, frame.drawings)
      frame.finishRecording()
    } finally {
      frame.release()
    }
  }

  @Test
  @Config(sdk = [35])
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theSlabBodyKeepsItsSingleDrawing() {
    val frame = GlassOffscreenWarmer.record(listOf(GlassWarmStep.SlabBody), 3f)
    try {
      assertEquals(1, frame.drawings)
    } finally {
      frame.release()
    }
  }
}
