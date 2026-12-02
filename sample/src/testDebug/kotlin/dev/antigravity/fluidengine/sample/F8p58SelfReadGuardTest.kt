@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.LayerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.layerBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.58 · La protezione dal giro chiuso di RenderNode: un vetro che sta **dentro** il contenuto che un fondale registra non
 * disegna quel fondale (`LayerBackdrop.sourceFor` risponde null). Lo disegnerebbe dentro la propria registrazione: il
 * RenderNode del fondale contiene il vetro, e il vetro contiene il RenderNode del fondale. Sul Tab S9, nella R16, il
 * RenderThread lo percorreva finché lo stack non finiva (sei crash in dieci minuti col cambio di scheda veloce).
 *
 * Sulla base (`1fc4ca7`) la registrazione si dava anche al vetro di dentro: questa prova cade. Un vetro fuori la legge come
 * sempre, e un layer che non registra i figli del suo nodo (la scena del foglio, `rememberSheetScene`: registra la pagina
 * sotto) si legge anche da dentro.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class F8p58SelfReadGuardTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `un vetro dentro la registrazione di un fondale non la disegna, uno fuori si`() {
    lateinit var state: GlassBackdropState
    lateinit var scene: LayerBackdrop
    var inside: LayoutCoordinates? = null
    var deeper: LayoutCoordinates? = null
    var outside: LayoutCoordinates? = null
    var insideScene: LayoutCoordinates? = null
    compose.setContent {
      state = rememberGlassBackdrop()
      // Come la scena del foglio: registra un'altra cosa, non i figli del suo nodo.
      scene = rememberLayerBackdrop { drawRect(Color.Red) }
      Column {
        Box(Modifier.size(200.dp).glassBackdropSource(state)) {
          Box(Modifier.size(80.dp).onGloballyPositioned { inside = it }) {
            Box(Modifier.size(40.dp).onGloballyPositioned { deeper = it })
          }
        }
        Box(Modifier.size(40.dp).onGloballyPositioned { outside = it })
        Box(Modifier.size(120.dp).layerBackdrop(scene)) {
          Box(Modifier.size(40.dp).onGloballyPositioned { insideScene = it })
        }
      }
    }
    compose.waitForIdle()
    val layer = checkNotNull(state.layerBackdrop)
    // Una sorgente dell'engine registra solo per chi la legge (`onDemand`): un lettore, come un vetro sopra.
    compose.runOnIdle { layer.addReader() }
    compose.waitForIdle()
    try {
      compose.runOnIdle {
        assertNotNull("un vetro fuori legge la registrazione", layer.sourceFor(checkNotNull(outside)))
        assertNull("un vetro dentro non la legge: sarebbe un giro chiuso di RenderNode", layer.sourceFor(checkNotNull(inside)))
        assertNull("nemmeno uno più giù", layer.sourceFor(checkNotNull(deeper)))
        assertNotNull("la scena che registra un altro fondale si legge anche da dentro", scene.sourceFor(checkNotNull(insideScene)))
      }
    } finally {
      compose.runOnIdle { layer.removeReader() }
    }
  }
}
