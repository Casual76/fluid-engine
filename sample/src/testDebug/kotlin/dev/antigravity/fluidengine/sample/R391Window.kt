@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.glass.quality.GlassQualityPolicy
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.glass.quality.android.GlassRenderState
import java.time.Duration
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Il livello lo decide la prova. Senza, ogni rilettura della memoria ripubblica quello della politica vera, che nel banco
 * è un altro: per un pezzo di fotogramma i vetri nascosti si svegliavano, e la prova contava disegni non suoi.
 */
@Implements(value = GlassRenderState::class, isInAndroidSdk = false)
internal class R391Optics {
  @Implementation
  @Suppress("UNUSED_PARAMETER")
  protected fun update(policy: GlassQualityPolicy) = Unit
}

/**
 * R39.1 · PS-04 · La finestra delle prove, un fotogramma alla volta, nell'ordine di Android: composizione, misura e disegno
 * nello stesso fotogramma, i messaggi dopo. Robolectric non disegna la finestra da solo: qui si registra soltanto quando
 * Compose l'ha chiesto, come fa il sistema, così un ridisegno mancato resta mancato.
 */
internal class R391Window(private val compose: F8p149ComposeRule) {
  lateinit var view: View
  var optics = GlassOptics.Full
  var frame = 0
    private set
  /** Quante volte la finestra si è registrata. */
  var draws = 0
    private set

  private val display = RenderNode("R391")

  fun step() {
    FluidGlassResources.get(compose.activity).renderState(compose.activity.window).optics = optics
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    val invalidated = shadowOf(view).wasInvalidated()
    shadowOf(view).clearWasInvalidated()
    if (invalidated || !display.hasDisplayList()) {
      val decor = compose.activity.window.decorView
      decor.viewTreeObserver.dispatchOnPreDraw()
      display.setPosition(0, 0, decor.width, decor.height)
      val canvas = display.beginRecording()
      try { decor.draw(canvas) } finally { display.endRecording() }
      draws++
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    frame++
  }

  /** L'ultimo fotogramma registrato, senza chiedere un altro disegno a nessuno. */
  fun image(): Bitmap {
    val decor = compose.activity.window.decorView
    val hardware = Render.invoke(null, display, decor.width, decor.height) as Bitmap
    return hardware.copy(Bitmap.Config.ARGB_8888, false)!!.also { hardware.recycle() }
  }

  fun close() = display.discardDisplayList()

  private companion object {
    val Render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
  }
}
