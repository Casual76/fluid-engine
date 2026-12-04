package dev.antigravity.fluidengine.sample.novita

import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidStories
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesState
import dev.antigravity.fluidengine.ui.fluid.FluidStoriesTags
import dev.antigravity.fluidengine.ui.fluid.FluidStory
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidGlassModalObscured
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidStoriesState
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.99 (FY-10 di Fluidify) · Il visore di storie in un albero vero, con l'host dei modali e una «tab bar» finta sotto:
 * il tocco avanti e indietro (e rovesciato in arabo, da destra a sinistra), il dito tenuto fermo che ferma la storia e
 * nasconde le barre, il trascinamento giù che chiude (e quello corto che torna), il tempo che fa avanzare le storie (anche
 * allungato dal «Tempo per agire»), fermo con TalkBack, le azioni di TalkBack, il movimento ridotto (niente scorre),
 * Indietro che chiude, l'aptica a ogni cambio solo se chiesta, e le storie sopra la tab bar. La lingua è l'italiano
 * (le prove leggono le parole italiane).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h640dp-mdpi")
class F8p99StoriesUiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(true)
  private var dismissed = 0
  private lateinit var state: FluidStoriesState
  private val played = mutableListOf<FluidHapticEvent>()
  private val recorder = object : FluidHaptics {
    override val engine = FluidHapticEngine.Platform
    override fun play(event: FluidHapticEvent) {
      played += event
    }
  }

  private val grounds = listOf(Color(0xFF0B1E3F), Color(0xFF1ED760), Color(0xFFFFD6E3), Color(0xFF121212))

  private fun stories(count: Int = 3, millis: Long = 7_000L) = (0 until count).map { i ->
    FluidStory(key = "s$i", description = "Storia numero ${i + 1}", durationMillis = millis, ground = grounds[i % grounds.size]) {
      Text("Storia ${i + 1}")
    }
  }

  private fun show(
    list: List<FluidStory> = stories(),
    reduced: Boolean = false,
    rtl: Boolean = false,
    haptic: Boolean = false,
    initial: Int = 0,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        val host = rememberFluidGlassModalHostState()
        val policy = if (reduced) FluidMotionPolicy(durationScale = 0f) else FluidMotionPolicy.Default
        CompositionLocalProvider(
          LocalFluidGlassModalHostState provides host,
          LocalFluidMotionPolicy provides policy,
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
          LocalFluidHaptics provides recorder,
        ) {
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().fluidGlassModalObscured()) {
              // La «tab bar» dell'app, in fondo: le storie le stanno sopra.
              Box(Modifier.align(Alignment.BottomCenter).height(64.dp).testTag(TabBar)) { Text("Schede") }
            }
            state = rememberFluidStoriesState(initial)
            FluidStories(
              visible = open,
              stories = list,
              onDismissRequest = {
                dismissed++
                open = false
              },
              state = state,
              title = "Wrapped 2026",
              hapticOnChange = haptic,
            )
            FluidGlassModalHost(state = host, backdrop = null)
          }
        }
      }
    }
    advance(1_000)
  }

  private fun advance(millis: Long) {
    shadowOf(android.os.Looper.getMainLooper()).idle()
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeBy(millis)
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
  }

  private fun storyNode() = compose.onNodeWithTag(FluidStoriesTags.Story)

  private fun description(): String =
    storyNode().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()

  private fun tapAt(fraction: Float) {
    storyNode().performTouchInput { click(Offset(width * fraction, height / 2f)) }
    advance(16)
  }

  private fun rootTop(): Float = compose.onNodeWithTag(FluidStoriesTags.Root).fetchSemanticsNode().positionInRoot.y

  @Test
  fun tocchiAvantiEIndietro() {
    show()
    assertEquals(0, state.index)
    assertEquals("Storia numero 1", description())
    tapAt(0.8f)
    assertEquals("un tocco a destra va avanti", 1, state.index)
    assertEquals("TalkBack rilegge la storia nuova", "Storia numero 2", description())
    tapAt(0.5f)
    assertEquals("anche nel mezzo", 2, state.index)
    tapAt(0.1f)
    assertEquals("un tocco a sinistra torna indietro", 1, state.index)
    tapAt(0.1f)
    tapAt(0.1f)
    assertEquals("sulla prima resta la prima", 0, state.index)
    assertEquals(0, dismissed)
  }

  @Test
  fun rovesciatoInArabo() {
    show(rtl = true, initial = 1)
    assertEquals(1, state.index)
    tapAt(0.9f)
    assertEquals("da destra a sinistra, un tocco a destra torna indietro", 0, state.index)
    tapAt(0.1f)
    assertEquals("e a sinistra va avanti", 1, state.index)
    tapAt(0.5f)
    assertEquals("nel mezzo avanti", 2, state.index)
  }

  @Test
  fun ilDitoTenutoFermaLaStoriaENascondeLeBarre() {
    show()
    advance(2_000)
    storyNode().performTouchInput { down(center) }
    advance(16)
    val atPress = state.progress
    assertTrue("il dito ferma la storia", state.held)
    advance(200)
    assertFalse("non ancora una pressione lunga: le barre restano", state.barsHidden)
    advance(1_500)
    assertTrue("dopo una pressione lunga le barre si nascondono", state.barsHidden)
    assertEquals("ferma sotto il dito", atPress, state.progress, 0.0001f)
    storyNode().performTouchInput { up() }
    advance(16)
    assertFalse(state.held)
    assertFalse("le barre tornano", state.barsHidden)
    assertEquals("alzare il dito dopo una pressione lunga non cambia storia", 0, state.index)
    advance(500)
    assertTrue("e riparte", state.progress > atPress)
  }

  @Test
  fun trascinareGiuChiudeEPocoTorna() {
    show()
    // Poco e piano: segue il dito, poi torna su.
    storyNode().performTouchInput {
      down(Offset(width / 2f, 200f))
      moveBy(Offset(0f, 30f), delayMillis = 200)
      moveBy(Offset(0f, 30f), delayMillis = 200)
    }
    advance(16)
    val pulled = rootTop()
    assertTrue("la storia segue il dito giù: $pulled", pulled > 20f && pulled <= 60f)
    compose.mainClock.advanceTimeBy(1_000)
    storyNode().performTouchInput {
      moveBy(Offset.Zero, delayMillis = 300)
      up()
    }
    advance(1_000)
    assertEquals(0, dismissed)
    assertEquals("lasciata presto torna su", 0f, rootTop(), 0.5f)
    // In su cede solo un poco.
    storyNode().performTouchInput {
      down(Offset(width / 2f, 400f))
      moveBy(Offset(0f, -30f))
      moveBy(Offset(0f, -300f))
    }
    advance(16)
    assertTrue("in su al più l'elastico: ${rootTop()}", rootTop() < 0f && rootTop() >= -48f)
    storyNode().performTouchInput { up() }
    advance(1_000)
    assertEquals(0, dismissed)
    // Oltre la soglia chiude.
    storyNode().performTouchInput { swipeDown(startY = 150f, endY = 450f, durationMillis = 300) }
    advance(16)
    assertEquals("trascinata giù si chiude", 1, dismissed)
  }

  @Test
  fun ilTempoFaAvanzareLeStorieEFinisceChiudendo() {
    show(stories(count = 2))
    // L'ingresso (1 s in show) conta già: la storia parte quando compare.
    advance(5_000)
    assertEquals("prima dei 7 secondi resta", 0, state.index)
    advance(1_200)
    assertEquals("dopo 7 secondi la successiva", 1, state.index)
    state.pause()
    advance(10_000)
    assertEquals("in pausa non avanza", 1, state.index)
    state.resume()
    advance(7_200)
    assertEquals("dopo l'ultima le storie si chiudono", 1, dismissed)
  }

  @Test
  fun ilTempoPerAgireAllungaLeStorie() {
    val manager = compose.activity.getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setNonInteractiveUiTimeout(20_000)
    show()
    advance(8_000)
    assertEquals("col «Tempo per agire» a 20 s la storia resta", 0, state.index)
    advance(12_400)
    assertEquals("e va avanti dopo 20 s", 1, state.index)
  }

  @Test
  fun conTalkBackNonAvanzaDaSola() {
    val manager = compose.activity.getSystemService(AccessibilityManager::class.java)
    shadowOf(manager).setEnabled(true)
    shadowOf(manager).setTouchExplorationEnabled(true)
    show()
    advance(30_000)
    assertEquals("con TalkBack la storia non va avanti da sola", 0, state.index)
    assertEquals(0f, state.progress, 0f)
    // I due tasti che con TalkBack ci sono.
    compose.onNodeWithTag(FluidStoriesTags.Next).performClick()
    advance(16)
    assertEquals(1, state.index)
    compose.onNodeWithTag(FluidStoriesTags.Previous).performClick()
    advance(16)
    assertEquals(0, state.index)
  }

  @Test
  fun leAzioniDiTalkBack() {
    show()
    fun actions(): List<String> =
      storyNode().fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
    fun perform(label: String) {
      val action = storyNode().fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == label }
      compose.runOnUiThread { action.action() }
      advance(16)
    }
    assertEquals(listOf("Successiva", "Precedente", "Pausa", "Chiudi"), actions())
    perform("Successiva")
    assertEquals(1, state.index)
    perform("Precedente")
    assertEquals(0, state.index)
    perform("Pausa")
    assertTrue(state.paused)
    assertEquals("la pausa diventa «Riprendi»", listOf("Successiva", "Precedente", "Riprendi", "Chiudi"), actions())
    val stateWords = storyNode().fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
    assertEquals("In pausa", stateWords)
    perform("Riprendi")
    assertFalse(state.paused)
    perform("Chiudi")
    assertEquals(1, dismissed)
  }

  @Test
  fun ilMovimentoRidottoNonScorre() {
    show(reduced = false)
    tapAt(0.8f)
    advance(50)
    val sliding = compose.onNodeWithTag(FluidStoriesTags.page(1)).fetchSemanticsNode().positionInRoot.x
    assertTrue("di serie la nuova storia scorre da destra: $sliding", sliding > 1f)
    advance(1_000)
    assertEquals(0f, compose.onNodeWithTag(FluidStoriesTags.page(1)).fetchSemanticsNode().positionInRoot.x, 0.5f)
  }

  @Test
  fun ilMovimentoRidottoSoloDissolvenze() {
    show(reduced = true)
    tapAt(0.8f)
    advance(50)
    val incoming = compose.onNodeWithTag(FluidStoriesTags.page(1)).fetchSemanticsNode().positionInRoot.x
    assertEquals("col movimento ridotto la nuova storia non scorre", 0f, incoming, 0.5f)
    advance(1_000)
    assertEquals(1, state.index)
  }

  @Test
  fun indietroChiude() {
    show()
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    advance(16)
    assertEquals(1, dismissed)
  }

  @Test
  fun aptichaSoloSeChiesta() {
    show(haptic = true)
    played.clear()
    tapAt(0.8f)
    assertTrue("un colpo leggero al cambio: $played", FluidHapticEvent.Tick in played)
  }

  @Test
  fun aptichaDiSerieNiente() {
    show(haptic = false)
    played.clear()
    tapAt(0.8f)
    assertFalse("di serie nessun colpo al cambio: $played", FluidHapticEvent.Tick in played)
  }

  @Test
  fun sopraLaTabBarEATuttoSchermo() {
    show()
    val root = compose.onNodeWithTag(FluidStoriesTags.Root).fetchSemanticsNode()
    val window = compose.activity.window.decorView
    assertEquals("a tutto schermo", window.width.toFloat(), root.size.width.toFloat(), 1f)
    assertEquals(window.height.toFloat(), root.size.height.toFloat(), 1f)
    // Un tocco dove sta la tab bar arriva alle storie, non alla tab bar.
    storyNode().performTouchInput { click(Offset(width * 0.8f, height - 30f)) }
    advance(16)
    assertEquals(1, state.index)
    open = false
    advance(1_000)
    open = true
    advance(1_000)
    assertEquals("riaperte ripartono dalla prima", 0, state.index)
  }

  private companion object {
    const val TabBar = "f8p99:tab-bar"
  }
}
