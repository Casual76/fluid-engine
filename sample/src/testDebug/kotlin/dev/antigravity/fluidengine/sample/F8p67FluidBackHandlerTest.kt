package dev.antigravity.fluidengine.sample

import android.graphics.PixelFormat
import android.os.Looper
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidPredictiveBackHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * F8.67 · K-07.1: `FluidBackHandler` e `FluidPredictiveBackHandler`. Con un proprietario del back sono `BackHandler` e
 * `PredictiveBackHandler` di androidx (l'ultimo composto e acceso risponde per primo, spento non risponde); senza, in una
 * finestra senza Activity come quella di una tastiera, non fanno niente e lo scrivono una volta nel log di debug
 * (`FluidBack`), invece di far cadere l'app.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class F8p67FluidBackHandlerTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var backs = 0
  private var predictive = 0
  private var enabled by mutableStateOf(true)

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
  }

  @Test fun `con un proprietario e' il BackHandler di sempre`() {
    compose.setContent {
      FluidBackHandler { backs++ }
      FluidBackHandler(enabled = enabled) { backs += 10 }
      Text("Pagina")
    }
    compose.waitForIdle()
    back()
    assertEquals("risponde l'ultimo composto e acceso", 10, backs)
    compose.runOnIdle { enabled = false }
    // Il gestore si spegne con la ricomposizione: prima di lei il back andrebbe ancora a lui.
    compose.waitForIdle()
    back()
    assertEquals("spento non risponde: risponde quello prima", 11, backs)
  }

  @Test fun `con un proprietario il predittivo riceve il back`() {
    compose.setContent {
      FluidPredictiveBackHandler { events ->
        events.collect { }
        predictive++
      }
      Text("Pagina")
    }
    compose.waitForIdle()
    back()
    assertEquals(1, predictive)
  }

  @Test fun `senza proprietario non cade e lo scrive nel log di debug`() {
    ShadowLog.clear()
    var shown: ComposeView? = null
    var composed = false
    compose.runOnUiThread {
      val activity = compose.activity
      val view = ComposeView(activity.applicationContext).apply {
        setViewTreeLifecycleOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setContent {
          FluidBackHandler { backs++ }
          FluidPredictiveBackHandler { events -> events.collect { } }
          Text("Tastiera")
          composed = true
        }
      }
      shown = view
      activity.windowManager.addView(view, WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_APPLICATION, 0, PixelFormat.TRANSLUCENT,
      ))
    }
    compose.waitForIdle()
    shadowOf(Looper.getMainLooper()).idle()
    assertTrue("composto", composed)
    val logs = ShadowLog.getLogsForTag("FluidBack")
    assertEquals("una riga per gestore: ${logs.map { it.msg }}", 2, logs.size)
    assertTrue(logs.all { it.type == android.util.Log.DEBUG })
    assertEquals("nessun back arriva", 0, backs)
    compose.runOnUiThread { compose.activity.windowManager.removeViewImmediate(shown) }
  }
}
