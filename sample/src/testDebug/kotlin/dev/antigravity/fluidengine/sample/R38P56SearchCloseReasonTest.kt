@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.view.View
import androidx.activity.ComponentActivity
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchCloseReason
import dev.antigravity.fluidengine.ui.fluid.FluidSearchLabels
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R38 · P-56 (PampAI, Pampa Mail, Pampa Archive). Il motivo per cui la ricerca di [FluidScreen] si chiude:
 * `FluidSearchSpec.onClose(reason)`, chiamato **prima** di `onActiveChange(false)` e una volta sola per chiusura.
 *
 * - [FluidSearchCloseReason.Cancel]: il tocco sulla ✕ (e prima, come in R36 · M-144, `onCloseClick`);
 * - [FluidSearchCloseReason.Submit]: l'invio dalla tastiera, o il tasto «Invia», che chiude il campo;
 * - [FluidSearchCloseReason.KeyboardDismissed]: la tastiera che scende mentre il campo è aperto;
 * - [FluidSearchCloseReason.Back]: Indietro.
 *
 * Il campo nella barra e la ricerca principale (`FluidSearchPlacement.Principal`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w412dp-h915dp-port-xhdpi")
class R38P56SearchCloseReasonTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var active by mutableStateOf(false)
  private var query by mutableStateOf("")
  private val log = mutableListOf<String>()
  private lateinit var root: View

  @Before fun reset() {
    log.clear()
    active = false
    query = ""
  }

  private fun name(reason: FluidSearchCloseReason): String = when (reason) {
    FluidSearchCloseReason.Cancel -> "Cancel"
    FluidSearchCloseReason.Submit -> "Submit"
    FluidSearchCloseReason.KeyboardDismissed -> "KeyboardDismissed"
    FluidSearchCloseReason.Back -> "Back"
    else -> "?"
  }

  private fun show(placement: FluidSearchPlacement, withReason: Boolean = true) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      root = LocalView.current
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        Box(Modifier.width(412.dp)) {
          FluidScreen(title = "Archivio", toolbar = {
            search(
              FluidSearchSpec.search(
                query, { query = it }, prompt = "Cerca", onSearch = { log += "cerca" },
                placement = placement, behavior = FluidSearchBehavior.AlwaysVisible,
                active = active, onActiveChange = { active = it; log += "attivo:$it" },
                onCloseClick = { log += "croce" },
                onClose = if (withReason) { { log += "chiusa:${name(it)}" } } else null,
              ),
            )
          }) { item { Box(Modifier.height(600.dp)) } }
        }
      }
    }
    compose.frames(40)
    compose.runOnIdle { active = true }
    compose.frames(40)
    log.clear()
  }

  private fun keyboard(heightDp: Int) {
    compose.runOnUiThread {
      val px = (heightDp * root.resources.displayMetrics.density).toInt()
      ViewCompat.dispatchApplyWindowInsets(root, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px))
        .setVisible(WindowInsetsCompat.Type.ime(), px > 0)
        .build())
    }
    compose.frames(30)
  }

  private fun cross() {
    compose.onNodeWithContentDescription(FluidSearchLabels().close).performClick()
    compose.frames(30)
  }

  private fun submit() {
    compose.onNode(hasSetTextAction()).performTextInput("fattura")
    compose.frames(10)
    compose.onNode(hasSetTextAction()).performImeAction()
    compose.frames(30)
  }

  private fun back() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.frames(30)
  }

  // --- il campo nella barra ------------------------------------------------------------------------------------

  @Test fun `barra · la croce chiude con Cancel, dopo onCloseClick e prima di onActiveChange`() {
    show(FluidSearchPlacement.TopBar)
    cross()
    assertEquals(listOf("croce", "chiusa:Cancel", "attivo:false"), log)
  }

  @Test fun `barra · l'invio dalla tastiera chiude con Submit`() {
    show(FluidSearchPlacement.TopBar)
    submit()
    assertEquals(listOf("cerca", "chiusa:Submit", "attivo:false"), log.filterNot { it == "attivo:true" })
  }

  @Test fun `barra · Indietro chiude con Back`() {
    show(FluidSearchPlacement.TopBar)
    back()
    assertEquals(listOf("chiusa:Back", "attivo:false"), log)
  }

  @Test fun `barra · la tastiera che scende chiude con KeyboardDismissed`() {
    show(FluidSearchPlacement.TopBar)
    keyboard(320)
    keyboard(0)
    assertEquals(listOf("chiusa:KeyboardDismissed", "attivo:false"), log)
  }

  @Test fun `barra · senza onClose le chiusure sono quelle di sempre`() {
    show(FluidSearchPlacement.TopBar, withReason = false)
    cross()
    assertEquals(listOf("croce", "attivo:false"), log)
  }

  // --- la ricerca principale -----------------------------------------------------------------------------------

  @Test fun `principale · la croce chiude con Cancel`() {
    show(FluidSearchPlacement.Principal)
    cross()
    assertEquals(listOf("croce", "chiusa:Cancel", "attivo:false"), log)
  }

  @Test fun `principale · l'invio chiude con Submit`() {
    show(FluidSearchPlacement.Principal)
    submit()
    assertEquals(listOf("cerca", "chiusa:Submit", "attivo:false"), log.filterNot { it == "attivo:true" })
  }

  @Test fun `principale · Indietro chiude con Back`() {
    show(FluidSearchPlacement.Principal)
    back()
    assertEquals(listOf("chiusa:Back", "attivo:false"), log)
  }
}
