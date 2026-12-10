package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.editor.FluidEditorSource
import dev.antigravity.fluidengine.editor.FluidImageEditor
import dev.antigravity.fluidengine.editor.rememberFluidImageEditorState
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ink.FluidInkEditor
import dev.antigravity.fluidengine.ink.FluidInkSheet
import dev.antigravity.fluidengine.ink.FluidInkSheetLoad
import dev.antigravity.fluidengine.ink.FluidInkState
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R37 · E-110 (Pampa Archive, dentro l'audit di E-108): l'Indietro interno dell'editor delle foto (`FluidImageEditor`) e
 * di quello del disegno (`FluidInkEditor`) è della pagina **davanti**. Dove la rotta dice che la pagina non è davanti ma
 * il suo ciclo di vita resta acceso (un pannello affiancato non scelto, una pagina in movimento, una rotta dell'app) il
 * loro gestore prendeva Indietro alla pagina che si vede. Qui il «davanti» si dà a mano, come in
 * `R36E106SelectionBackFrontTest`.
 *
 * Un modale aperto dopo l'editor resta davanti anche quando la pagina dell'editor torna davanti: il gestore dell'editor
 * si accende e si spegne al suo posto, non rientra in cima.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R37E110EditorBackFrontTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var cancels = 0
  private var modalHits = 0

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun installFrontPageBack(): IntArray {
    val received = intArrayOf(0)
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
          received[0]++
        }
      })
    }
    return received
  }

  private fun pressBack() {
    compose.runOnIdle {
      compose.activity.onBackPressedDispatcher.onBackPressed()
      // Quello che il gestore ha scritto (la pila accorciata) arriva subito alla composizione.
      Snapshot.sendApplyNotifications()
    }
    advance(300)
  }

  private fun setFront(front: MutableState<Boolean>, value: Boolean) {
    compose.runOnIdle { front.value = value; Snapshot.sendApplyNotifications() }
    advance(300)
  }

  private fun show(front: MutableState<Boolean>, modal: MutableState<Boolean>? = null, editor: @Composable () -> Unit) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidRouteFront provides front) { editor() }
        // Un modale aperto dopo l'editor: il suo gestore nasce dopo quello dell'editor.
        if (modal?.value == true) FluidBackHandler { modalHits++ }
      }
    }
    advance(600)
  }

  private fun check(editor: @Composable () -> Unit) {
    val page = installFrontPageBack()
    val front = mutableStateOf(false)
    show(front, editor = editor)

    pressBack()
    assertEquals("coperto, l'editor lascia Indietro alla pagina davanti", 0, cancels)
    assertEquals(1, page[0])

    setFront(front, true)
    pressBack()
    assertEquals("davanti, Indietro è dell'editor", 1, cancels)
    assertEquals(1, page[0])
  }

  private fun checkModalOrder(editor: @Composable () -> Unit) {
    val front = mutableStateOf(false)
    val modal = mutableStateOf(false)
    show(front, modal, editor)
    compose.runOnIdle { modal.value = true; Snapshot.sendApplyNotifications() }
    advance(300)
    setFront(front, true)
    pressBack()
    assertEquals("il modale aperto dopo resta davanti", 1, modalHits)
    assertEquals(0, cancels)
  }

  @Composable
  private fun Ink() {
    val state = remember { FluidInkState() }
    FluidInkEditor(state = state, sheet = remember { FluidInkSheetLoad.Ready(FluidInkSheet.blank()) },
      onCancel = { cancels++ }, onDone = {})
  }

  @Composable
  private fun Photo() {
    val source = remember {
      FluidEditorSource.bitmap(Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF3366CC.toInt()) })
    }
    FluidImageEditor(state = rememberFluidImageEditorState(source, previewMaxSide = 300), onCancel = { cancels++ }, onDone = {})
  }

  @Test fun `E-110 FluidInkEditor non davanti non prende Indietro`() = check { Ink() }

  @Test fun `E-110 FluidImageEditor non davanti non prende Indietro`() = check { Photo() }

  @Test fun `E-110 FluidInkEditor tornato davanti resta sotto un modale aperto dopo`() = checkModalOrder { Ink() }

  @Test fun `E-110 FluidImageEditor tornato davanti resta sotto un modale aperto dopo`() = checkModalOrder { Photo() }
}
