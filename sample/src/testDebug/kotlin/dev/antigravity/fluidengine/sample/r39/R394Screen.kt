@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.HardwareRenderer
import android.graphics.RenderNode
import android.os.Looper
import android.view.View
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.node.LayoutNode
import androidx.compose.ui.node.NodeCoordinator
import dev.antigravity.fluidengine.sample.F8p149ComposeRule
import dev.antigravity.fluidengine.ui.glass.quality.GlassOptics
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import java.time.Duration
import org.robolectric.Shadows.shadowOf

/**
 * R39.4 · Quello che lo schermo riceve. Un fotogramma come in [dev.antigravity.fluidengine.sample.R391Window]: composizione, misura e disegno, i messaggi dopo. La differenza è
 * quando si guarda: [step] chiama `look` appena la finestra è registrata, prima di ogni altro messaggio, e [photo] è quella registrazione.
 *
 * Una foto rifatta dopo non va bene: leggere una registrazione le toglie i disegni dei livelli figli, più tardi e su un altro filo, quindi
 * sotto carico una foto può svuotare quella dopo. Se la finestra non si è ridisegnata sullo schermo c'è ancora la foto di prima.
 */
internal class R394Screen(private val compose: F8p149ComposeRule) {
  lateinit var view: View
  private val display = RenderNode("R394")
  private var taken: Bitmap? = null
  /** Quante volte la finestra si è registrata. */
  var records = 0
    private set

  /** [before] gira a composizione fatta e prima del disegno; [look] a registrazione fatta. */
  fun step(millis: Long = 16, before: () -> Unit = {}, look: () -> Unit = {}) {
    FluidGlassResources.get(compose.activity).renderState(compose.activity.window).optics = GlassOptics.Full
    Snapshot.sendApplyNotifications()
    if (millis == 16L) compose.mainClock.advanceTimeByFrame() else compose.mainClock.advanceTimeBy(millis)
    before()
    if (shadowOf(view).wasInvalidated() || !display.hasDisplayList() && taken == null) {
      shadowOf(view).clearWasInvalidated()
      val decor = compose.activity.window.decorView
      decor.viewTreeObserver.dispatchOnPreDraw()
      display.setPosition(0, 0, decor.width, decor.height)
      val canvas = display.beginRecording()
      try { decor.draw(canvas) } finally { display.endRecording() }
      records++
      taken = null
    }
    look()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis))
  }

  /** L'immagine sullo schermo adesso. Null se il banco non l'ha disegnata (tutta trasparente): non dice niente della pagina. */
  fun photo(): Bitmap? {
    val decor = compose.activity.window.decorView
    val image = taken ?: run {
      val hardware = Render.invoke(null, display, decor.width, decor.height) as Bitmap
      hardware.copy(Bitmap.Config.ARGB_8888, false)!!.also { hardware.recycle(); taken = it }
    }
    return image.takeIf { AndroidColor.alpha(it.getPixel(4, it.height / 2)) != 0 }
  }

  fun close() = display.discardDisplayList()

  companion object {
    private val Render = HardwareRenderer::class.java.getDeclaredMethod("createHardwareBitmap", RenderNode::class.java,
      Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    private val Update = NodeCoordinator::class.java.declaredMethods.single { it.name == "updateLayerParameters" && it.parameterCount == 1 }
      .apply { isAccessible = true }

    fun layerOf(owned: Any): GraphicsLayer? =
      generateSequence<Class<*>>(owned.javaClass) { it.superclass }.flatMap { it.declaredFields.asSequence() }
        .firstOrNull { it.name == "graphicsLayer" }?.apply { isAccessible = true }?.get(owned) as? GraphicsLayer

    /** I livelli da [start] alla radice, dal più interno. */
    fun layersAbove(start: LayoutNode): List<Pair<LayoutNode, GraphicsLayer>> = coordinatorsAbove(start).mapNotNull { (node, part) -> part.layer?.let(::layerOf)?.let { node to it } }

    /** Riesegue il blocco di ogni livello sopra [start], a scritture già applicate: chi aveva perso un aggiornamento lo riprende. */
    fun refreshLayersAbove(start: LayoutNode) = coordinatorsAbove(start).forEach { (_, part) -> if (part.layer != null) Update.invoke(part, false) }

    private fun coordinatorsAbove(start: LayoutNode): List<Pair<LayoutNode, NodeCoordinator>> = generateSequence(start) { it.parent }.flatMap { node ->
      val inner = node.innerCoordinator
      generateSequence(node.outerCoordinator) { part -> if (part === inner) null else part.wrapped }.toList().asReversed().asSequence().map { node to it }
    }.toList()

    /** Se il livello ha un disegno suo. Senza, chi lo contiene disegna il vuoto. */
    fun isDrawn(layer: GraphicsLayer): Boolean {
      val impl = layer.javaClass.getDeclaredField("impl").apply { isAccessible = true }.get(layer)!!
      return impl.javaClass.methods.first { it.name.startsWith("getHasDisplayList") }.apply { isAccessible = true }.invoke(impl) as Boolean
    }
  }
}
