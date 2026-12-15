package dev.antigravity.fluidengine.sample.action

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionButton
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionLabels
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.LocalFluidActionLabels
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-68 (Fluidify). `FluidActionButton(onCancel = …)` dall'albero, chiamato da fuori del modulo:
 * - in `Working`, con `onCancel`, il tasto resta toccabile e il tocco chiama **solo** `onCancel`; TalkBack ha l'azione
 *   «Interrompi» («Stop» in inglese) e dice ancora «in corso» in un'area viva;
 * - senza `onCancel` è com'era: spento, il tocco e il doppio tocco non fanno niente;
 * - sotto soglia (il lavoro non si vede ancora) e nei preset che non mostrano il lavoro (Copia) resta spento, così un
 *   doppio tocco non annulla un'operazione appena partita;
 * - a riposo e dopo l'esito il tocco è quello di sempre.
 * Come si disegna lo stop è in `R39FY68ActionButtonStopMarkTest`.
 */
// La prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class R39FY68ActionButtonCancelTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
  private var clicks = 0
  private var cancels = 0

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /**
   * Un lavoro «sotto soglia»: lo scrive solo l'esecutore, quindi il costruttore con `pending` non e' pubblico. Qui, e solo qui,
   * lo si prende da dentro per provare il tasto; il resto del file usa solo l'API pubblica.
   */
  @Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
  private fun pendingWork(): FluidActionState = FluidActionState.Working(null, pending = true)

  private fun settle() {
    Snapshot.sendApplyNotifications()
    compose.waitForIdle()
    advance(64)
  }

  private fun show(preset: FluidActionPreset, withCancel: Boolean, labels: FluidActionLabels? = null) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val content = @androidx.compose.runtime.Composable {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            FluidActionButton(
              preset = preset,
              state = state,
              onClick = { clicks++ },
              onCancel = if (withCancel) ({ cancels++ }) else null,
            )
          }
        }
        if (labels != null) CompositionLocalProvider(LocalFluidActionLabels provides labels) { content() } else content()
      }
    }
    settle()
  }

  private fun button(name: String): SemanticsNodeInteraction = compose.onNodeWithContentDescription(name)

  private fun SemanticsNodeInteraction.disabled() = fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
  private fun SemanticsNodeInteraction.hasClick() = fetchSemanticsNode().config.contains(SemanticsActions.OnClick)
  private fun SemanticsNodeInteraction.clickLabel(): String? =
    fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick)?.label

  @Test fun `al lavoro con onCancel il tasto si tocca e chiama solo onCancel`() {
    show(FluidActionPreset.Download, withCancel = true)
    state = FluidActionState.Working(progress = { 0.4f })
    settle()
    val node = button("Scaricamento in corso…")
    assertFalse("non e' spento: si puo' interrompere", node.disabled())
    assertTrue(node.hasClick())
    assertEquals("l'azione di TalkBack", "Interrompi", node.clickLabel())
    assertEquals("e dice ancora che lavora, in un'area viva", LiveRegionMode.Polite,
      node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.LiveRegion))
    node.performClick()
    settle()
    assertEquals(1, cancels)
    assertEquals("il tocco non e' un clic: onClick non parte", 0, clicks)
    // E il doppio tocco di TalkBack, che passa dall'azione: la stessa cosa.
    node.performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(2, cancels)
    assertEquals(0, clicks)
  }

  @Test fun `l'app che riceve onCancel mette lo stato annullato e il tasto torna a riposo`() {
    show(FluidActionPreset.Save, withCancel = true)
    state = FluidActionState.Working()
    settle()
    button("Salvataggio in corso…").performClick()
    settle()
    assertEquals(1, cancels)
    state = FluidActionState.Cancelled
    settle()
    val rest = button("Salvataggio annullato")
    assertFalse(rest.disabled())
    state = FluidActionState.Idle
    settle()
    button("Salva").performClick()
    settle()
    assertEquals("a riposo il tocco e' quello di sempre", 1, clicks)
    assertEquals(1, cancels)
  }

  @Test fun `senza onCancel il tasto che lavora resta spento come prima`() {
    show(FluidActionPreset.Download, withCancel = false)
    state = FluidActionState.Working(progress = { 0.4f })
    settle()
    val node = button("Scaricamento in corso…")
    assertTrue("spento mentre lavora", node.disabled())
    node.performClick()
    if (node.hasClick()) node.performSemanticsAction(SemanticsActions.OnClick)
    settle()
    assertEquals(0, cancels)
    assertEquals(0, clicks)
  }

  @Test fun `sotto soglia il lavoro non si vede e il tasto resta spento, anche con onCancel`() {
    show(FluidActionPreset.Save, withCancel = true)
    state = pendingWork()
    settle()
    val node = button("Salvataggio in corso…")
    assertTrue(node.disabled())
    node.performClick()
    settle()
    assertEquals(0, cancels)
    assertEquals(0, clicks)
  }

  @Test fun `copia non mostra il lavoro - niente da interrompere`() {
    show(FluidActionPreset.Copy, withCancel = true)
    state = FluidActionState.Working()
    settle()
    val node = button("Copia in corso…")
    assertTrue(node.disabled())
    node.performClick()
    settle()
    assertEquals(0, cancels)
  }

  @Test fun `in pausa si interrompe ancora`() {
    show(FluidActionPreset.Download, withCancel = true)
    state = FluidActionState.Working(progress = { 0.3f }, paused = true)
    settle()
    val node = button("In pausa")
    assertFalse(node.disabled())
    assertEquals("Interrompi", node.clickLabel())
    node.performClick()
    settle()
    assertEquals(1, cancels)
  }

  @Test fun `a riposo e dopo l'esito onCancel non c'entra - il tocco e' onClick`() {
    show(FluidActionPreset.Send, withCancel = true)
    button("Invia").performClick()
    settle()
    assertEquals(1, clicks)
    assertEquals(0, cancels)
    assertNull("a riposo l'azione e' quella di sempre, senza parola nuova", button("Invia").clickLabel())
    state = FluidActionState.Succeeded
    settle()
    button("Inviato").performClick()
    settle()
    assertEquals(2, clicks)
    assertEquals(0, cancels)
  }

  @Test fun `la parola di TalkBack segue la lingua - Stop in inglese`() {
    show(FluidActionPreset.Download, withCancel = true, labels = FluidActionLabels.english())
    state = FluidActionState.Working()
    settle()
    assertEquals("Stop", button("Downloading…").clickLabel())
  }

  @Test fun `un'app in un'altra lingua passa la sua parola`() {
    show(FluidActionPreset.Download, withCancel = true, labels = FluidActionLabels.english().copy(stop = "Arrêter"))
    state = FluidActionState.Working()
    settle()
    assertEquals("Arrêter", button("Downloading…").clickLabel())
  }
}
