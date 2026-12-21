package dev.antigravity.fluidengine.wear.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.testing.FluidWearCapture
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R40 · FW-30 (`engine-wear`) · `FluidWearRefresh`: un gesto annullato (`CANCEL`) o interrotto dall'arrivo di un
 * secondo puntatore deve disarmare il refresh e far rientrare la lista/arco senza chiamare `onRefresh`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-w192dp-h192dp-round-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R40FW30WearRefreshCancelTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var calls = 0
  private var refreshing by mutableStateOf(false)
  private val events = mutableListOf<FluidHapticEvent>()
  private val haptics = object : FluidHaptics {
    override val engine = FluidHapticEngine.Composition
    override fun play(event: FluidHapticEvent) { events += event }
  }
  private val list get() = compose.onNode(hasScrollAction())

  private fun show() {
    calls = 0
    refreshing = false
    events.clear()
    compose.setContent {
      FluidWearTheme {
        CompositionLocalProvider(LocalFluidHaptics provides haptics) {
          FluidWearList(
            title = null,
            onRefresh = { calls++; refreshing = true },
            refreshing = refreshing,
            refreshFromBezel = false,
          ) {
            items((1..20).toList()) { Box(Modifier.fillMaxWidth().height(40.dp)) }
          }
        }
      }
    }
    compose.waitForIdle()
  }

  @Test fun `gesto annullato con CANCEL non avvia refresh e fa rientrare l arco`() {
    show()
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)

    list.performTouchInput {
      down(0, Offset(center.x, height * 0.22f))
      moveTo(0, Offset(center.x, height * 0.80f), 120)
    }
    compose.waitForIdle()
    assertEquals("mentre tira ancora 0 richieste", 0, calls)

    list.performTouchInput { cancel() }
    compose.waitForIdle()

    assertEquals("CANCEL deve disarmare: 0 richieste attese", 0, calls)
    assertEquals("nessuna vibrazione su CANCEL", emptyList<FluidHapticEvent>(), events)
    val after = FluidWearCapture.round(window)
    for (x in before.width / 4 until 3 * before.width / 4) {
      assertEquals("l'arco deve rientrare dopo CANCEL (x=$x)", before.getPixel(x, 4), after.getPixel(x, 4))
    }

    // Il gesto successivo normale continua a funzionare.
    list.performTouchInput {
      down(0, Offset(center.x, height * 0.22f))
      moveTo(0, Offset(center.x, height * 0.80f), 120)
      up(0)
    }
    compose.waitForIdle()
    assertEquals("un tiro normale dopo CANCEL funziona", 1, calls)
  }

  @Test fun `secondo puntatore durante il tiro disarma e non avvia refresh`() {
    show()
    val window = compose.activity.window
    val before = FluidWearCapture.round(window)

    list.performTouchInput {
      down(0, Offset(center.x, height * 0.22f))
      moveTo(0, Offset(center.x, height * 0.80f), 120)
    }
    compose.waitForIdle()
    assertEquals(0, calls)

    // Arriva un secondo dito mentre il primo ha già superato la soglia, poi entrambi si sollevano.
    list.performTouchInput {
      down(1, Offset(center.x + 12f, height * 0.45f))
      moveBy(0, Offset(0f, 16f), 40)
      up(1)
      up(0)
    }
    compose.waitForIdle()

    assertEquals("secondo dito deve disarmare: 0 richieste attese", 0, calls)
    assertEquals("nessuna vibrazione con secondo dito", emptyList<FluidHapticEvent>(), events)
    val after = FluidWearCapture.round(window)
    for (x in before.width / 4 until 3 * before.width / 4) {
      assertEquals("l'arco deve rientrare con secondo dito (x=$x)", before.getPixel(x, 4), after.getPixel(x, 4))
    }

    // Il gesto successivo normale continua a funzionare.
    list.performTouchInput {
      down(0, Offset(center.x, height * 0.22f))
      moveTo(0, Offset(center.x, height * 0.80f), 120)
      up(0)
    }
    compose.waitForIdle()
    assertEquals("un tiro normale dopo il secondo dito funziona", 1, calls)
  }
}
