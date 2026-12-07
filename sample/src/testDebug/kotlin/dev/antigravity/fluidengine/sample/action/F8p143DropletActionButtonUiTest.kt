@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.action

import android.graphics.RenderNode
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.sample.novita.F8p143DropletActionScene
import dev.antigravity.fluidengine.sample.novita.F8p143Tags
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionButton
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionPreset
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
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
 * Prove UI, catture, accessibilità TalkBack e `reducedMotion` per F8.143 ([FluidDropletActionButton] e overload
 * `FluidActionButton(..., droplet = true)`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h720dp-mdpi")
class F8p143DropletActionButtonUiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      val step = minOf(left, 16L)
      compose.mainClock.advanceTimeBy(step)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
      Snapshot.sendApplyNotifications()
      left -= step
    }
  }

  private fun SemanticsNodeInteraction.config() = fetchSemanticsNode().config
  private fun SemanticsNodeInteraction.live(): LiveRegionMode? = config().getOrNull(SemanticsProperties.LiveRegion)
  private fun SemanticsNodeInteraction.disabled(): Boolean = config().contains(SemanticsProperties.Disabled)

  @Test
  fun `ciclo completo Idle Working Succeeded resetKey e resetAfterMillis con TalkBack e aptica`() {
    var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
    var resetKey by mutableIntStateOf(0)
    var resetAfter by mutableStateOf(0L)
    var clicks = 0
    var resets = 0
    val hapticsLog = mutableListOf<FluidHapticEvent>()
    val recorder = object : FluidHaptics {
      override val engine: FluidHapticEngine = FluidHapticEngine.Platform
      override fun play(event: FluidHapticEvent) {
        hapticsLog += event
      }
    }

    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidHaptics provides recorder) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color(0xFFE6ECF4)))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              FluidDropletActionButton(
                label = "Pubblica",
                pendingLabel = "Pubblicazione…",
                successLabel = "Pubblicato",
                errorLabel = "Riprova",
                state = state,
                onClick = { clicks++ },
                resetAfterMillis = resetAfter,
                resetKey = resetKey,
                onReset = { resets++ },
                size = FluidGlassSize.Compact,
                backdrop = page,
                modifier = Modifier.testTag("droplet"),
              )
            }
          }
        }
      }
    }
    advance(120)

    // 1. Idle: goccia separata (larghezza maggiore di quando fusa), nessuna liveRegion, bersaglio >= 48 dp, cliccabile.
    var node = compose.onNodeWithContentDescription("Pubblica")
    node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
    assertEquals(Role.Button, node.config().getOrNull(SemanticsProperties.Role))
    assertNull("a riposo nessuna liveRegion", node.live())
    assertFalse(node.disabled())
    val idleWidth = compose.onNodeWithTag("droplet").fetchSemanticsNode().boundsInRoot.width
    node.performClick()
    advance(64)
    assertEquals(1, clicks)

    // 2. Working (determinato): si fonde nel corpo (più compatto a parità di testo corto), disabilitato, liveRegion + 50%.
    var prog by mutableFloatStateOf(0.55f)
    compose.runOnUiThread { state = FluidActionState.Working { prog } }
    advance(600)
    node = compose.onNodeWithContentDescription("Pubblicazione…")
    assertEquals(LiveRegionMode.Polite, node.live())
    assertTrue("disabilitato mentre lavora", node.disabled())
    assertEquals("50%", node.config().getOrNull(SemanticsProperties.StateDescription))
    node.performClick()
    advance(48)
    assertEquals("nessun doppio click mentre lavora", 1, clicks)

    // 3. Succeeded: resta fuso, mostra spunta + successLabel, suona Success, bloccato fino al reset.
    compose.runOnUiThread { state = FluidActionState.Succeeded }
    advance(700)
    node = compose.onNodeWithContentDescription("Pubblicato")
    assertEquals(LiveRegionMode.Polite, node.live())
    assertTrue("bloccato su Succeeded fino al reset", node.disabled())
    assertTrue("aptica Success suonata", FluidHapticEvent.Success in hapticsLog)
    val mergedSuccessWidth = compose.onNodeWithTag("droplet").fetchSemanticsNode().boundsInRoot.width
    assertTrue("da fuso è più compatto o diverso dal separato ($mergedSuccessWidth vs $idleWidth)", mergedSuccessWidth != idleWidth)

    // 4. Cambio resetKey: la goccia si risepara pulita e torna a Pubblica cliccabile!
    compose.runOnUiThread { resetKey++ }
    advance(650)
    assertEquals(1, resets)
    node = compose.onNodeWithContentDescription("Pubblica")
    assertNull("dopo reset torna a Idle senza liveRegion", node.live())
    assertFalse("dopo reset è di nuovo cliccabile", node.disabled())
    val splitAfterResetWidth = compose.onNodeWithTag("droplet").fetchSemanticsNode().boundsInRoot.width
    assertEquals("dopo resetKey la larghezza torna esattamente a quella separata", idleWidth, splitAfterResetWidth, 2f)

    // 5. Failed: la goccia si risepara, suona Error, mostra errorLabel ed è cliccabile per riprovare.
    compose.runOnUiThread { state = FluidActionState.Working() }
    advance(400)
    compose.runOnUiThread { state = FluidActionState.Failed }
    advance(650)
    node = compose.onNodeWithContentDescription("Riprova")
    assertEquals(LiveRegionMode.Polite, node.live())
    assertFalse("su Failed accetta il nuovo tocco", node.disabled())
    assertTrue("aptica Error suonata", FluidHapticEvent.Error in hapticsLog)
    node.performClick()
    advance(48)
    assertEquals("il tocco dopo errore rilancia l'azione", 2, clicks)

    // 6. resetAfterMillis: dopo Succeeded si risepara da solo allo scadere del timer.
    compose.runOnUiThread {
      resetAfter = 400L
      state = FluidActionState.Succeeded
    }
    advance(200)
    compose.onNodeWithContentDescription("Pubblicato").assertExists()
    advance(700)
    assertEquals(2, resets)
    compose.onNodeWithContentDescription("Pubblica").assertExists()
  }

  @Test
  fun `spinner a regime non ricattura il vetro`() {
    val enabled = FluidGlassDiagnostics.enabled
    val warm = FluidGlassDiagnostics.warmUpEnabled
    FluidGlassDiagnostics.enabled = true
    FluidGlassDiagnostics.warmUpEnabled = false
    // Come in F8p60 / F8p76 / M1c2: il compilatore SkSL di Robolectric rifiuta i programmi a otto lastre
    // («program is too large»); si mantiene AGSL attivo sulla pipeline `drawBackdrop` reale con sonde `totalCaptures`.
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(
      accept = true,
      refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"),
    )
    var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
    var progress by mutableFloatStateOf(0f)
    try {
      compose.mainClock.autoAdvance = false
      compose.setContent {
        FluidTheme(settings = remember { EngineSettings() }) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.Gray))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              FluidDropletActionButton(
                label = "Invia",
                pendingLabel = "Invio…",
                successLabel = "Inviato",
                errorLabel = "Riprova",
                state = state,
                onClick = {},
                backdrop = page,
              )
            }
          }
        }
      }
      repeat(30) { advance(16) }
      val view = compose.activity.window.decorView
      val node = RenderNode("F8.143")
      node.setPosition(0, 0, view.width, view.height)
      fun draw() = compose.runOnUiThread {
        val canvas = node.beginRecording()
        try { view.draw(canvas) } finally { node.endRecording() }
      }
      fun step() {
        advance(16)
        draw()
      }
      try {
        val start = FluidGlassDiagnostics.totalCaptures
        draw(); advance(16); draw()
        val ready = FluidGlassDiagnostics.totalCaptures
        assertTrue("controllo positivo: cattura iniziale del vetro (${ready - start})", ready - start >= 1)

        // 1. Riposo in Idle: 0 catture extra.
        repeat(24) { step() }
        val afterRest = FluidGlassDiagnostics.totalCaptures
        assertEquals("a riposo in Idle nessuna ricattura", ready, afterRest)

        // 2. Transizione a Working (spinner indeterminato) + assestamento molla fusione.
        compose.runOnUiThread { state = FluidActionState.Working() }
        repeat(60) { step() }
        val settledWorkingCaptures = FluidGlassDiagnostics.totalCaptures

        // 3. Spinner indeterminato a regime per 60 fotogrammi: ZERO ricatture!
        repeat(60) { step() }
        val afterSpinCaptures = FluidGlassDiagnostics.totalCaptures
        assertEquals("spinner indeterminato a regime: 0 ricatture", settledWorkingCaptures, afterSpinCaptures)

        // 4. Progresso determinato continuo (60 fotogrammi 0..100%): ZERO ricatture!
        compose.runOnUiThread { state = FluidActionState.Working { progress } }
        repeat(6) { step() }
        val detStartCaptures = FluidGlassDiagnostics.totalCaptures
        repeat(60) { i ->
          progress = (i + 1) / 60f
          step()
        }
        val detEndCaptures = FluidGlassDiagnostics.totalCaptures
        println(
          "F8.143 catture: iniziali=${ready - start} riposo=${afterRest - ready} " +
            "fusione=${settledWorkingCaptures - afterRest} spinner=${afterSpinCaptures - settledWorkingCaptures} " +
            "determinato=${detEndCaptures - detStartCaptures}",
        )
        assertEquals("progresso determinato a regime: 0 ricatture", detStartCaptures, detEndCaptures)
      } finally {
        node.discardDisplayList()
      }
    } finally {
      FluidGlassDiagnostics.resetForTesting()
      FluidGlassDiagnostics.enabled = enabled
      FluidGlassDiagnostics.warmUpEnabled = warm
    }
  }

  @Test
  fun `reducedMotion scatta subito fra gli stati e l'overload FluidActionButton droplet delega correttamente`() {
    var state by mutableStateOf<FluidActionState>(FluidActionState.Idle)
    var clicks = 0
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f),
        ) {
          val page = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassBackdropSource(page).background(Color.White))
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              FluidActionButton(
                preset = FluidActionPreset.Save,
                state = state,
                onClick = { clicks++ },
                label = "Salva",
                droplet = true,
                style = FluidGlassButtonStyle.Prominent,
                backdrop = page,
                modifier = Modifier.testTag("reduced-droplet"),
              )
            }
          }
        }
      }
    }
    advance(32)
    val idleW = compose.onNodeWithTag("reduced-droplet").fetchSemanticsNode().boundsInRoot.width
    compose.onNodeWithContentDescription("Salva").performClick()
    assertEquals(1, clicks)

    // Con reducedMotion la fusione scatta in un solo fotogramma senza attese di molla.
    compose.runOnUiThread { state = FluidActionState.Working() }
    advance(32)
    val workNode = compose.onNodeWithContentDescription("Salvataggio in corso…")
    assertTrue(workNode.disabled())
    val workW = compose.onNodeWithTag("reduced-droplet").fetchSemanticsNode().boundsInRoot.width
    assertTrue("in reducedMotion il layout passa subito alla posa fusa ($workW vs $idleW)", workW != idleW)

    // Su Succeeded non risponde al doppio tocco TalkBack finché non torna a Idle.
    compose.runOnUiThread { state = FluidActionState.Succeeded }
    advance(32)
    val okNode = compose.onNodeWithContentDescription("Salvato")
    assertTrue(okNode.disabled())
    if (okNode.config().contains(SemanticsActions.OnClick)) {
      okNode.performSemanticsAction(SemanticsActions.OnClick)
    }
    assertEquals(1, clicks)
  }

  @Test
  fun `la scena autonoma F8p143DropletActionScene si compone e risponde al tocco`() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        F8p143DropletActionScene(onBack = {})
      }
    }
    advance(120)
    compose.onNodeWithTag(F8p143Tags.Scene).assertExists()
    compose.onNodeWithTag(F8p143Tags.PrimaryDroplet).assertExists().performClick()
    advance(250)
    compose.onNodeWithContentDescription("Pubblicazione…").assertExists()
    advance(1_400)
    compose.onNodeWithContentDescription("Pubblicato").assertExists()
    compose.onNodeWithTag(F8p143Tags.ResetButton).performClick()
    advance(700)
    compose.onNodeWithContentDescription("Pubblica").assertExists()
  }
}
