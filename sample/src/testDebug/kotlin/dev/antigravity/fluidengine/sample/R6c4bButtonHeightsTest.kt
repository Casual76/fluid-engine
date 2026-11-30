package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidButtonLabelPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import org.junit.After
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
 * R6 · C4b (la scelta di Alessio del 30/11, 6:30, sulla domanda 1 di `review/R6/w4/opus.md`): i tasti pieni e quelli di
 * vetro della stessa taglia hanno **la stessa altezza, quella del vetro**, come `controlSize` di SwiftUI. Compact 40 dp,
 * Regular 48, Large 54 ([FluidGlassSize.buttonHeight]); prima il pieno era 32, 42 e 50, e in una riga Compact il tasto
 * pieno stava 8 dp più basso del tasto di vetro accanto.
 *
 * Qui ogni stile del tasto pieno (pieno, tinto, rosso, solo testo, con l'icona, con la taglia scritta) in ogni taglia
 * d'ambiente. L'etichetta sotto l'icona ([FluidButtonLabelPlacement.Below]) ha la sua altezza minima, 56 dp (col contenuto
 * al 100% è 58), e non segue la scala.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R6c4bButtonHeightsTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Test fun ogniTastoPienoHaLAltezzaDelVetroDellaSuaTaglia() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          for (size in FluidGlassSize.entries) {
            CompositionLocalProvider(LocalFluidGlassSize provides size) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FluidButton("Principale", onClick = {}, modifier = Modifier.testTag("pieno-$size"))
                FluidButton("Tinta", onClick = {}, modifier = Modifier.testTag("tinta-$size"), style = FluidButtonStyle.Tinted)
                FluidButton("Elimina", onClick = {}, modifier = Modifier.testTag("rosso-$size"), style = FluidButtonStyle.Destructive)
              }
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FluidButton("Testo", onClick = {}, modifier = Modifier.testTag("testo-$size"), style = FluidButtonStyle.Plain)
                FluidButton("Aggiungi", onClick = {}, modifier = Modifier.testTag("icona-$size"),
                  leading = { FluidIcon(FluidIcons.Add, contentDescription = null) })
                FluidButton("Scritta", onClick = {}, modifier = Modifier.testTag("scritta-$size"),
                  size = FluidButtonDefaults.sizeFor(size))
              }
            }
          }
          FluidButton("Sotto", onClick = {}, modifier = Modifier.testTag("sotto"), labelPlacement = FluidButtonLabelPlacement.Below,
            leading = { FluidIcon(FluidIcons.Add, contentDescription = null) })
        }
      }
    }
    compose.mainClock.autoAdvance = false
    repeat(30) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    val dp = compose.activity.resources.displayMetrics.density
    fun height(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size.height / dp
    val problems = ArrayList<String>()
    val seen = ArrayList<String>()
    for (size in FluidGlassSize.entries) {
      for (kind in listOf("pieno", "tinta", "rosso", "testo", "icona", "scritta")) {
        val h = height("$kind-$size")
        seen += "$kind $size ${"%.1f".format(h)}"
        if (abs(h - size.buttonHeight.value) > 0.5f) {
          problems += "$kind $size: ${"%.1f".format(h)} dp, il vetro della stessa taglia ${size.buttonHeight.value} dp"
        }
      }
    }
    val below = height("sotto")
    seen += "sotto ${"%.1f".format(below)}"
    if (below < FluidButtonDefaults.BelowHeight.value - 0.5f) problems += "sotto l'icona: ${"%.1f".format(below)} dp, sotto i 56"
    println("R6 C4b altezze (dp): " + seen.joinToString("; "))
    assertTrue("tasti pieni fuori dalla scala del vetro:\n" + problems.joinToString("\n"), problems.isEmpty())
  }
}
