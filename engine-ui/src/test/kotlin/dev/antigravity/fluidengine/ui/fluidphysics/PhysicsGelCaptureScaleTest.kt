@file:OptIn(ExperimentalCoroutinesApi::class)

package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback
import dev.antigravity.fluidengine.ui.fluid.FluidPressState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.GlassTintMode
import dev.antigravity.fluidengine.ui.fluid.sanitized
import dev.antigravity.fluidengine.ui.glass.backdrop.BackdropEffectScopeImpl
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.glassBodyProbe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F7.26h2 · **La punta del gel alla scala della cattura** (review di F7.26h, `FluidPhysicsEffects.kt`). Una superficie di
 * Fluid-physics premuta prende la posa del gel ([fluidGelPose]): crescita, deriva, flessione e la punta, il rigonfiamento
 * verso il dito. Il corpo la riceve nelle unità della cattura: la crescita attorno al centro scalato, la deriva per la
 * scala; la punta no, arrivava in pixel di layout. A uscita piena non cambia niente, ma con l'uscita ridotta (il campione
 * separato a metà o a un quarto sotto Pieno, a un ottavo al gradino più basso) il rigonfiamento era 2, 4 o 8 volte più
 * grande del dovuto. `glassSurface` la scalava già (`GlassFieldEffects`, `pose.tip * scale`).
 *
 * Il metro è la stessa superficie, nella stessa posa, a scala piena: alla scala `s` la punta vale quella per `s`. A scala
 * piena resta quella di prima, al bit.
 */
class PhysicsGelCaptureScaleTest {
  private val density = 2f
  /** Una capsula da 158 × 44 dp nel nodo (pixel di layout), come i tasti con un testo. */
  private val slab = FluidForm.Slab(Rect(40f, 56f, 356f, 144f), FluidCornerRadii(44f, 44f, 44f, 44f))
  private val shape = PhysicsPlaneShape(listOf(slab), nominalBlend = 0f, neck = -1f, resting = true)

  @Test fun `la punta del gel scende con la cattura come la deriva`() = runTest {
    val clock = BroadcastFrameClock()
    // Nel backgroundScope: la pressione resta tenuta fino alla fine, e la sua animazione non deve trattenere la prova.
    val press = FluidPressState(CoroutineScope(backgroundScope.coroutineContext + clock), FluidPressFeedback.Expand)
    press.bindGel(1)
    val state = FluidPhysicsState(shape.form()).apply { this.density = this@PhysicsGelCaptureScaleTest.density }
    state.driveByFrame({ shape }, { 1f })
    val surface = PhysicsLiquidSurface(
      state = state,
      role = GlassRole.Interactive,
      material = PhysicsMaterialSource(null, GlassDefaults.buttonOptics().sanitized()),
      darkSide = false,
      screenDensity = density,
      tint = NeutralTint,
      tintFrom = NeutralTint,
      pressState = press,
      glowWeight = 1f,
      profile = GlassLiquidProfile.Default,
      intensity = { 1f },
      tintBlend = { 1f },
      opticsBlend = { 1f },
      quality = { 1f },
      layoutWidth = { 400f },
      onPanel = { false },
    )
    val tips = HashMap<Float, Offset>()
    val centers = HashMap<Float, Offset>()
    var current = 0f
    val previous = glassBodyProbe
    glassBodyProbe = { _, inputs ->
      inputs.bodyGel?.let { tips[current] = it.tip }
      centers[current] = inputs.gelCenter
    }
    try {
      // Il dito scende vicino al bordo sinistro e scorre un poco: la punta guarda il dito.
      press.touchDown(Offset(60f, 44f), 0)
      press.press()
      for (k in 0..40) {
        if (k in 2..20) press.touchMove(Offset(-2f, 1f), k * 8L, 1f, false)
        runCurrent()
        clock.sendFrame(1_000_000_000L + k * 8_333_333L)
        runCurrent()
      }
      // La stessa posa, tre catture: piena, a metà, a un ottavo.
      for (scale in floatArrayOf(1f, 0.5f, 0.125f)) {
        current = scale
        val scope = object : BackdropEffectScopeImpl() { override val shape: Shape = RectangleShape }
        scope.size = Size(400f * scale, 200f * scale)
        scope.apply(surface.effects)
      }
      val full = checkNotNull(tips[1f]) { "a scala piena la superficie premuta non ha installato un corpo col gel" }
      println("F726H2 | punta del gel | piena $full, a metà ${tips[0.5f]}, a un ottavo ${tips[0.125f]} | centri $centers")
      // Su una capsula da 158 × 44 dp la punta è piccola (un terzo di pixel a scala piena): conta che ci sia, e che scenda
      // con la cattura. Su un pannello grande (un menu di Fluid-physics) arriva a qualche pixel.
      assertTrue("controllo: a scala piena la punta c'è ($full)", full.getDistance() > 0.1f)
      for (scale in floatArrayOf(0.5f, 0.125f)) {
        val tip = checkNotNull(tips[scale]) { "a scala $scale nessun corpo col gel" }
        assertEquals("scala $scale, la punta in x", full.x * scale, tip.x, 1e-3f)
        assertEquals("scala $scale, la punta in y", full.y * scale, tip.y, 1e-3f)
        // Il centro della flessione scende già con la cattura: la punta deve stare nella sua stessa unità.
        val center = checkNotNull(centers[scale])
        assertEquals("scala $scale, il centro", centers.getValue(1f).x * scale, center.x, 1e-3f)
      }
    } finally {
      glassBodyProbe = previous
      press.bindGel(-1)
    }
  }

  private companion object {
    val NeutralTint = GlassTint(
      overlay = Color.Transparent,
      fallback = Color.Transparent,
      hairline = Color.Transparent,
      mode = GlassTintMode.Neutral,
    )
  }
}
