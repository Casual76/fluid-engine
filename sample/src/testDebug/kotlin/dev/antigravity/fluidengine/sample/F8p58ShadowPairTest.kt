@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.graphics.RenderNode
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassLayerKind
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.58 · Le ombre di due lastre uguali che cambiano forma insieme (le due barre della dissolvenza della tab bar della
 * 3.x, sugli stessi limiti per tutta la piega). Prima la seconda raggiungeva a ogni passo la maschera nuova della prima e
 * liberava la sua: un layer creato e uno liberato a ogni fotogramma del moto, la «fabbrica a ogni fotogramma» del bilancio
 * di `ricerca-adattiva` (F7.29). Ora dal secondo passo insieme ognuna aggiorna la sua sul posto. Il ritorno di una lastra
 * alla forma dell'altra, e la separazione e la riunione di `GlassCostScenarioTest.sharedShadowSeparatesRejoinsAndReleases`,
 * restano come prima.
 *
 * Sulla base (`1fc4ca7`) la prova cade: otto passi insieme, otto layer d'ombra nuovi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1280dp-mdpi", application = GlassBenchDevice::class, shadows = [GlassBenchHeap::class])
class F8p58ShadowPairTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `due lastre uguali che si muovono insieme non rifanno l'ombra a ogni passo, e si riuniscono come prima`() {
    val diag = FluidGlassDiagnostics
    val wasEnabled = diag.enabled
    diag.resetForTesting()
    diag.enabled = true
    diag.forceShaderVerdictsForTesting(true)
    val first = mutableIntStateOf(120)
    val second = mutableIntStateOf(120)
    val target = RenderNode("F8.58 ombre in coppia")
    try {
      compose.setContent {
        FluidTheme(settings = remember { EngineSettings() }) {
          val source = rememberGlassBackdrop()
          Column {
            for (width in listOf(first, second)) {
              Box(
                Modifier.size(width.intValue.dp, 48.dp).glassSurface(
                  state = source, shape = FluidCapsuleShape, role = GlassRole.Floating,
                  optics = GlassDefaults.optics(GlassRole.Floating), tint = GlassDefaults.floatingTint(),
                ),
              )
            }
          }
        }
      }
      // Un fotogramma: la finestra disegnata in un nodo, come fa `sharedShadowSeparatesRejoinsAndReleases`.
      fun frame(): Pair<Int, Int> = compose.runOnIdle {
        val view = compose.activity.window.decorView
        target.setPosition(0, 0, view.width, view.height)
        val canvas = target.beginRecording()
        try { view.draw(canvas) } finally { target.endRecording() }
        diag.liveLayers.getValue(FluidGlassLayerKind.Shadow) to diag.madeLayers.getValue(FluidGlassLayerKind.Shadow)
      }

      val (restLive, madeAtRest) = frame()
      assertEquals("nate uguali, una maschera sola", 1, restLive)

      // Otto passi insieme: le due lastre si allargano nello stesso modo.
      var live = restLive
      for (width in 130..200 step 10) {
        compose.runOnIdle {
          first.intValue = width
          second.intValue = width
        }
        live = frame().first
      }
      val made = frame().second - madeAtRest
      assertTrue("al più due maschere nuove nei primi due passi, nessuna dopo; nate: $made in 8 passi", made <= 2)
      assertEquals("finché si muovono insieme ognuna ha la sua", 2, live)

      // Il ritorno: la seconda torna a 120 da sola, poi la prima la raggiunge e la riunione libera la sua.
      compose.runOnIdle { second.intValue = 120 }
      assertEquals(2, frame().first)
      compose.runOnIdle { first.intValue = 120 }
      val (rejoined, madeAfter) = frame()
      assertEquals("la prima raggiunge la forma della seconda: di nuovo una maschera", 1, rejoined)
      assertEquals("riunirsi non crea niente", made + madeAtRest, madeAfter)

      // La separazione e la riunione di sempre (il tasto premuto che torna a riposo).
      compose.runOnIdle { second.intValue = 130 }
      assertEquals(2, frame().first)
      compose.runOnIdle { second.intValue = 120 }
      assertEquals(1, frame().first)
    } finally {
      target.discardDisplayList()
      diag.enabled = wasEnabled
      diag.resetForTesting()
    }
  }
}
