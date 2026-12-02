package dev.antigravity.fluidengine.aiui.aria

import android.app.Application
import android.graphics.PixelFormat
import android.os.Looper
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.68 · «Chiedi ad Aria» in una finestra **senza Activity**, come quella di una tastiera (un `InputMethodService`):
 * una `ComposeView` aggiunta dal `WindowManager` con il contesto dell'applicazione, sotto la superficie i tasti di chi
 * ospita. Il ciclo di vita, lo stato salvato (che nessuno salva mai: un servizio non chiama `performSave`) e l'indietro li
 * dà chi ospita, come fa oggi la Fluid Keyboard (l'indietro senza proprietario è K-07.1, di F8.67). La rotazione è la
 * finestra che rinasce: via la vista, e una nuova con un ciclo di vita nuovo.
 *
 * Sulla base (`f748c6b`) non compila: il campo esterno, `submit`, il costruttore pubblico e `windowInsets` non ci sono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class F8p68AskAriaWindowHostTest {
  @get:Rule val compose = createComposeRule()

  /** Il servizio finto: il ciclo di vita acceso, uno stato salvato che nessuno salva, e l'indietro. */
  private class ServiceOwners : OnBackPressedDispatcherOwner, SavedStateRegistryOwner {
    private val life = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = life
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val onBackPressedDispatcher = OnBackPressedDispatcher()

    init {
      saved.performAttach()
      saved.performRestore(null)
      life.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
      life.currentState = Lifecycle.State.DESTROYED
    }
  }

  private val context: Application get() = ApplicationProvider.getApplicationContext()
  private val windows: WindowManager get() = context.getSystemService(WindowManager::class.java)

  private lateinit var state: FluidAskAriaState
  private var turn by mutableStateOf<FluidAskAriaTurn?>(null)

  /** Il cursore di chi ospita: in fondo a quello che i suoi tasti hanno scritto. */
  private var caret by mutableIntStateOf(0)
  private val requests = ArrayList<FluidAskAriaRequest>()
  private val played = ArrayList<FluidHapticEvent>()
  private var id = "dell-app"
  private val question = "Che tempo fa domani?"
  private val answer = "Domani sole al mattino e qualche nuvola nel pomeriggio, fra 9 e 16 gradi. Niente pioggia."

  private val haptics = object : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Off
    override fun play(event: FluidHapticEvent) { played += event }
  }

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  /** La finestra della tastiera: Aria sopra, i tasti sotto. [held] è lo stato del servizio, o null: quello della pagina. */
  @Composable
  private fun Keyboard(held: FluidAskAriaState?) {
    FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT)) {
      CompositionLocalProvider(LocalFluidHaptics provides haptics) {
        val aria = held ?: rememberFluidAskAriaState()
        state = aria
        val backdrop = rememberGlassBackdrop()
        Column(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxWidth().weight(1f)) {
            FluidAskAriaHome(aria, Modifier.align(Alignment.BottomEnd).padding(8.dp), backdrop = backdrop)
            FluidAskAria(
              state = aria, turn = turn, backdrop = backdrop,
              onSend = { request ->
                requests += request
                id = request.id
                turn = FluidAskAriaTurn(request.id, request.text, FluidAriaState.Thinking, status = "Sto pensando…")
              },
              onClose = { turn = null },
              input = FluidAskAriaInput.External(TextRange(caret)),
              windowInsets = WindowInsets(0),
              maxHeight = 320.dp,
            )
          }
          Box(Modifier.fillMaxWidth().height(KeysHeight).testTag("tasti"))
        }
      }
    }
  }

  private class Window(val view: ComposeView, val owners: ServiceOwners)

  /** La finestra della tastiera che compare: una vista nuova, con un servizio che non ha salvato niente. */
  private fun mount(held: FluidAskAriaState?): Window {
    val owners = ServiceOwners()
    val view = ComposeView(context)
    compose.runOnUiThread {
      view.setViewTreeLifecycleOwner(owners)
      view.setViewTreeSavedStateRegistryOwner(owners)
      view.setViewTreeOnBackPressedDispatcherOwner(owners)
      view.setContent { Keyboard(held) }
      windows.addView(
        view,
        WindowManager.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT,
        ),
      )
    }
    advance(400)
    // La barra di sistema sta sotto i tasti: per la superficie non conta (K-07.3).
    compose.runOnUiThread {
      val d = context.resources.displayMetrics.density
      ViewCompat.dispatchApplyWindowInsets(view.rootView, WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, (48 * d).toInt()))
        .build())
    }
    advance(400)
    return Window(view, owners)
  }

  /** La rotazione: la finestra se ne va (la composizione esce di scena) e il servizio ne fa un'altra. */
  private fun rotate(window: Window, held: FluidAskAriaState?): Window {
    compose.runOnUiThread {
      windows.removeView(window.view)
      window.owners.destroy()
    }
    advance(200)
    return mount(held)
  }

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      compose.waitForIdle()
    }
  }

  private fun act(block: FluidAskAriaState.() -> Unit) {
    compose.runOnUiThread { state.block() }
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  /** I tasti di chi ospita: la bozza cresce e il suo cursore la segue. */
  private fun type(text: String) = act {
    draft += text
    caret = draft.length
  }

  /** L'Invio di chi ospita. */
  private fun submit(): FluidAskAriaRequest? {
    val request = compose.runOnUiThread { state.submit() }
    if (request != null) caret = 0
    Snapshot.sendApplyNotifications()
    advance(900)
    return request
  }

  private fun set(next: FluidAskAriaTurn?) {
    turn = next
    Snapshot.sendApplyNotifications()
    advance(900)
  }

  private val px: Float get() = context.resources.displayMetrics.density
  private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
  private fun exists(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  private fun marks(): Int = compose.onAllNodesWithTag(FluidAskAriaTags.Mark, useUnmergedTree = true).fetchSemanticsNodes().size
  private fun focused(): Boolean =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test fun `senza Activity il campo esterno scrive, manda e non chiede niente al sistema`() {
    val aria = FluidAskAriaState()
    val window = mount(aria)
    act { onHome() }
    assertEquals(FluidAskAriaStage.Field, state.stage)
    assertFalse("la tastiera è chi ospita: la superficie non la vuole", state.keyboard)
    type("Che tempo")
    type(" fa domani?")
    assertEquals(question, state.draft)
    assertTrue("il cursore disegnato dalla superficie", exists(FluidAskAriaTags.Cursor))
    val glass = bounds(FluidAskAriaTags.Glass)
    val keys = bounds("tasti")
    assertEquals("il campo a 8 dp dai tasti, anche con la barra di sistema sotto di loro", 8f, (keys.top - glass.bottom) / px, 0.6f)
    assertFalse("nessun nodo ha il fuoco", focused())
    assertFalse("nessuna tastiera chiesta al sistema", shadowOf(context.getSystemService(InputMethodManager::class.java)).isSoftInputVisible)
    // L'Invio della tastiera.
    val request = submit()
    assertEquals(question, request?.text)
    assertEquals(listOf(question), requests.map { it.text })
    assertEquals(FluidAskAriaStage.Working, state.stage)
    set(FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = answer))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    assertTrue(exists(FluidAskAriaTags.AnswerText))
    val top = bounds(FluidAskAriaTags.Glass).top
    assertTrue("la superficie sta nel suo tetto: ${(keys.top - top) / px} dp", keys.top - top <= 320 * px + 1f)
    // L'indietro della tastiera chiude Aria subito: non c'è una tastiera di sistema da togliere prima.
    compose.runOnUiThread { window.owners.onBackPressedDispatcher.onBackPressed() }
    advance(900)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    compose.runOnUiThread { windows.removeView(window.view) }
  }

  @Test fun `senza Activity lo stato del servizio sopravvive alla rotazione`() {
    val aria = FluidAskAriaState()
    var window = mount(aria)
    act { onHome() }
    type(question)
    submit()
    set(FluidAskAriaTurn(id, question, FluidAriaState.Done, answer = answer))
    assertEquals(FluidAskAriaStage.Open, state.stage)
    type("E dopodomani?")
    played.clear()

    window = rotate(window, aria)
    assertSame(aria, state)
    assertEquals("aperta prima, aperta dopo", FluidAskAriaStage.Open, state.stage)
    assertEquals("la bozza resta", "E dopodomani?", state.draft)
    assertTrue("e la risposta", exists(FluidAskAriaTags.AnswerText))
    assertEquals("un'Aria sola", 1, marks())
    assertTrue("nessuna vibrazione ripetuta", played.isEmpty())
    assertTrue(exists(FluidAskAriaTags.Cursor))
    // L'Invio arriva alla superficie della finestra nuova.
    assertEquals("E dopodomani?", submit()?.text)
    assertEquals(2, requests.size)
    compose.runOnUiThread { windows.removeView(window.view) }
  }

  /** Il difetto di K-07.4 com'era: lo stato della pagina, in un servizio, dopo la rotazione è chiuso e senza bozza. */
  @Test fun `senza Activity lo stato della pagina non sopravvive alla rotazione`() {
    var window = mount(null)
    act { onHome() }
    type("ciao")
    assertEquals(FluidAskAriaStage.Field, state.stage)
    window = rotate(window, null)
    assertEquals(FluidAskAriaStage.Closed, state.stage)
    assertEquals("", state.draft)
    compose.runOnUiThread { windows.removeView(window.view) }
  }

  private companion object {
    /** I tasti di chi ospita, sotto la superficie. */
    val KeysHeight = 260.dp
  }
}
