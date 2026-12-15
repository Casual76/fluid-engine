package dev.antigravity.fluidengine.wear.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicyProvider
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R39 · FY-70 (Fluidify, post-R38): `FluidWearToggleRow`, la riga con interruttore dell'orologio.
 *
 * Provata come la vede chi la usa: dentro `FluidWearTheme`, con la regola di Compose di Robolectric. Il tocco su tutta la
 * riga commuta; per TalkBack è un interruttore (`Role.Switch`) con lo stato letto; spenta non risponde; il bersaglio è
 * almeno 48 dp; il pomello scivola, e con «Riduci animazioni» (scala a zero) arriva subito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w200dp-h200dp-round-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R39FY70ToggleRowTest {
  @get:Rule val compose = createComposeRule()

  /** Un'aptica che si limita a ricordare cosa le è stato chiesto di suonare. */
  private class RecordingHaptics : FluidHaptics {
    override val engine: FluidHapticEngine = FluidHapticEngine.Composition
    val played = mutableListOf<FluidHapticEvent>()
    override fun play(event: FluidHapticEvent) {
      played += event
    }
  }

  @Composable
  private fun Host(
    haptics: FluidHaptics = RecordingHaptics(),
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
  ) {
    FluidWearTheme {
      FluidMotionPolicyProvider(FluidMotionPolicy(durationScale = if (reducedMotion) 0f else 1f)) {
        CompositionLocalProvider(LocalFluidHaptics provides haptics) { content() }
      }
    }
  }

  private val isSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

  @Test
  fun `il tocco sulla riga commuta e dice il valore nuovo`() {
    var checked by mutableStateOf(false)
    val reported = mutableListOf<Boolean>()
    compose.setContent {
      Host {
        FluidWearToggleRow(
          label = "Modalità aereo",
          checked = checked,
          onCheckedChange = { reported += it; checked = it },
        )
      }
    }
    compose.onNodeWithText("Modalità aereo").performClick()
    assertEquals(listOf(true), reported)
    compose.onNodeWithText("Modalità aereo").performClick()
    assertEquals(listOf(true, false), reported)
  }

  @Test
  fun `il tocco vale su tutta la riga, anche ai due bordi e sulla seconda riga`() {
    var checked by mutableStateOf(false)
    var calls = 0
    compose.setContent {
      Host {
        FluidWearToggleRow(
          label = "Luminosità automatica",
          secondaryLabel = "Segue la luce intorno",
          checked = checked,
          onCheckedChange = { calls++; checked = it },
        )
      }
    }
    val row = compose.onNodeWithText("Luminosità automatica")
    row.performTouchInput { click(Offset(4f, height / 2f)) }
    assertEquals(1, calls)
    row.performTouchInput { click(Offset(width - 4f, height / 2f)) }
    assertEquals(2, calls)
    row.performTouchInput { click(Offset(width / 2f, height - 4f)) }
    assertEquals(3, calls)
  }

  @Test
  fun `per TalkBack e un interruttore con lo stato letto e il nome in un nodo solo`() {
    var checked by mutableStateOf(false)
    compose.setContent {
      Host {
        FluidWearToggleRow(
          label = "Vibrazione",
          secondaryLabel = "Sul polso",
          checked = checked,
          onCheckedChange = { checked = it },
        )
      }
    }
    val row = compose.onNodeWithText("Vibrazione")
    row.assert(isSwitch).assertIsOff().assertHasClickAction()
    // Il nome e la seconda riga stanno nello stesso nodo (uno solo da leggere, non tre).
    val texts = row.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
    assertEquals(listOf("Vibrazione", "Sul polso"), texts)

    compose.runOnIdle { checked = true }
    row.assert(isSwitch).assertIsOn()
    compose.runOnIdle { checked = false }
    row.assertIsOff()
  }

  @Test
  fun `spenta la riga non risponde e lo dice, ma lo stato resta leggibile`() {
    val reported = mutableListOf<Boolean>()
    val haptics = RecordingHaptics()
    compose.setContent {
      Host(haptics) {
        FluidWearToggleRow(
          label = "Solo carica",
          checked = true,
          onCheckedChange = { reported += it },
          enabled = false,
        )
      }
    }
    val row = compose.onNodeWithText("Solo carica")
    row.assertIsNotEnabled().assertIsOn()
    row.performClick()
    assertTrue("una riga spenta non chiama niente", reported.isEmpty())
    assertTrue("e non vibra", haptics.played.isEmpty())
  }

  @Test
  fun `il bersaglio e di almeno 48 dp anche per una riga di una riga sola`() {
    compose.setContent {
      Host {
        FluidWearToggleRow(label = "Ok", checked = false, onCheckedChange = {})
      }
    }
    compose.onNodeWithText("Ok").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
  }

  @Test
  fun `l'icona facoltativa sta nella riga e non cambia il tocco`() {
    var calls = 0
    compose.setContent {
      Host {
        FluidWearToggleRow(
          label = "Con icona",
          checked = false,
          onCheckedChange = { calls++ },
          icon = { Box(Modifier.size(24.dp)) },
        )
      }
    }
    compose.onNodeWithText("Con icona").performTouchInput { click(Offset(8f, height / 2f)) }
    assertEquals(1, calls)
  }

  @Test
  fun `una vibrazione sola per cambio, quella dell'interruttore, e verso dove va`() {
    var checked by mutableStateOf(false)
    val haptics = RecordingHaptics()
    compose.setContent {
      Host(haptics) {
        FluidWearToggleRow(label = "Suoni", checked = checked, onCheckedChange = { checked = it })
      }
    }
    compose.onNodeWithText("Suoni").performClick()
    assertEquals(listOf(FluidHapticEvent.ToggleOn), haptics.played)
    compose.onNodeWithText("Suoni").performClick()
    assertEquals(listOf(FluidHapticEvent.ToggleOn, FluidHapticEvent.ToggleOff), haptics.played)
  }

  /** La x del pomello nella radice, letta dal nodo col suo marchio. */
  private fun thumbX(): Float =
    compose.onNodeWithTag(FluidWearSwitchThumbTag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.x

  private fun thumbAfterFourFrames(reducedMotion: Boolean): Triple<Float, Float, Float> {
    var checked by mutableStateOf(false)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      Host(reducedMotion = reducedMotion) {
        FluidWearToggleRow(label = "Moto", checked = checked, onCheckedChange = { checked = it })
      }
    }
    compose.mainClock.advanceTimeByFrame()
    val before = thumbX()
    // Con l'orologio fermo lo stato si cambia sul thread principale, e `waitForIdle` fa arrivare la notifica alla ricomposizione
    // (senza avanzare il tempo: l'animazione parte solo coi fotogrammi che seguono).
    compose.runOnUiThread { checked = true }
    compose.waitForIdle()
    // Quattro fotogrammi (64 ms): uno per ricomporre, uno per far partire l'animazione, gli altri per vederla muoversi.
    repeat(4) { compose.mainClock.advanceTimeByFrame() }
    val early = thumbX()
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    return Triple(before, early, thumbX())
  }

  @Test
  fun `il pomello scivola, non salta`() {
    val (before, early, end) = thumbAfterFourFrames(reducedMotion = false)
    assertTrue("il pomello deve andare a destra ($before -> $end)", end > before)
    assertTrue("dopo quattro fotogrammi e in cammino ($before < $early < $end)", early > before && early < end)
  }

  @Test
  fun `con Riduci animazioni il pomello arriva subito`() {
    val (before, early, end) = thumbAfterFourFrames(reducedMotion = true)
    assertTrue("il pomello deve andare a destra ($before -> $end)", end > before)
    assertEquals("con la scala a zero il pomello e gia dov'e deve stare", end, early, 0.5f)
  }
}
