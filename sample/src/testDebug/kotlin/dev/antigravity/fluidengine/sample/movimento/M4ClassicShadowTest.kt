@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.movimento

import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassQuality
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsShadowLayers
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurface
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.shadow.Shadow
import dev.antigravity.fluidengine.ui.glass.backdrop.shadow.ShadowElement
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M4 · B1 per il vetro di prima (scelta B di Alessio del 28/11 sera: «anche il vetro Classic tiene l'ombra piena» mentre la
 * pagina corre). Le due ombre del vetro di prima: quella di `glassSurface` (la [Shadow] di `drawBackdrop`, letta dalla sua
 * lambda) e quella di una superficie di Fluid-physics (le maschere di [PhysicsShadowLayers], lette dalla sonda di prova
 * [PhysicsShadowLayers.physicsShadowDrawProbe] a ogni disegno). La pagina parte per un lancio ([FluidGlassQuality] al
 * pavimento, 0,25): fino a R8 tutte e due perdevano i tre quarti in un fotogramma, come il vetro nuovo fino a M4.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class M4ClassicShadowTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val display = RenderNode("M4 classico")
  private val drawn = mutableListOf<Float>()

  @Before fun hooks() {
    FluidGlassDiagnostics.resetForTesting()
    // Il vetro di prima ovunque, anche per le superfici fisiche.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(false)
    PhysicsShadowLayers.physicsShadowDrawProbe = { drawn += it }
  }

  @After fun release() {
    PhysicsShadowLayers.physicsShadowDrawProbe = null
    FluidGlassDiagnostics.resetForTesting()
    display.discardDisplayList()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    compose.runOnUiThread {
      val view = compose.activity.window.decorView
      display.setPosition(0, 0, view.width, view.height)
      val canvas = display.beginRecording()
      try { view.draw(canvas) } finally { display.endRecording() }
    }
  }

  @Test
  fun lOmbraDelVetroDiPrimaNonSiAssottigliaMentreLaPaginaCorre() {
    lateinit var quality: FluidGlassQuality
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        quality = rememberFluidGlassQuality()
        val backdrop = rememberGlassBackdrop()
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Classic,
          LocalFluidGlassQuality provides quality,
          LocalGlassBackdrop provides backdrop,
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(backdrop).background(Color(0xFFF2F2F7)))
            Column(Modifier.padding(24.dp)) {
              Box(
                Modifier.testTag("classico").size(156.dp, 56.dp)
                  .glassSurface(state = backdrop, tint = GlassDefaults.floatingTint(), shape = FluidCapsuleShape),
              )
              val physics = rememberFluidPhysicsState(FluidForm.circle(Offset(120f, 120f), 120f))
              Box(
                Modifier.padding(top = 24.dp).size(120.dp)
                  .fluidPhysicsSurface(state = physics, backdrop = backdrop, tint = GlassDefaults.floatingTint()),
              )
            }
          }
        }
      }
    }
    repeat(3) { frame() }
    val element: ShadowElement = compose.onNodeWithTag("classico").fetchSemanticsNode().layoutInfo.getModifierInfo()
      .map { it.modifier }.filterIsInstance<ShadowElement>().single()
    // Il tipo scritto: con la soppressione della visibilità K2 non risolve `invoke` sul tipo dedotto.
    val slabShadow: () -> Shadow? = element.shadow
    val restSlab: Shadow = checkNotNull(slabShadow()) { "la capsula del vetro di prima ha l'ombra" }
    check(drawn.isNotEmpty()) { "la superficie fisica ha disegnato la sua ombra" }
    val restPhysics = drawn.last()

    // Il primo fotogramma di un lancio: la qualità scende al pavimento in un fotogramma.
    compose.runOnUiThread { quality.onScrollDelta(FluidGlassQuality.MinQualityVelocity * 2f) }
    frame()
    assertEquals("la pagina corre", FluidGlassQuality.ScrollingFloor, quality.level, 1e-4f)
    val movingSlab: Shadow = checkNotNull(slabShadow()) { "la capsula ha ancora l'ombra" }
    val movingPhysics = drawn.last()
    println("M4CLASSICO | capsula ${restSlab.alpha} → ${movingSlab.alpha}, superficie fisica $restPhysics → $movingPhysics, disegni ${drawn.size}")
    assertTrue("l'ombra della capsula c'è: ${restSlab.alpha}", restSlab.alpha > 0.01f)
    assertEquals("la capsula tiene l'ombra piena mentre la pagina corre", restSlab.alpha, movingSlab.alpha, 1e-5f)
    assertEquals("la superficie fisica tiene l'ombra piena mentre la pagina corre", restPhysics, movingPhysics, 1e-5f)
  }
}
