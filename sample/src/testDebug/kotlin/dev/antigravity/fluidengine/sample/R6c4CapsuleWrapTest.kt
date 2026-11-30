package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSizing
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSize
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassSize
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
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
 * R6 · C4 (w4 opus 1): il margine dei tasti a capsula di R10-A sparisce quando l'etichetta va a capo. Il margine cede fino
 * a quello che tiene **una** riga fuori dalla curva (circa 5 dp in un tasto da 48), il testo a capo prende tutta la
 * larghezza che gli si dà, e così la prima lettera di ogni riga stava sulla curva, dove a quell'altezza la capsula entra di
 * 8–10 dp: proprio quello che R10-A voleva togliere. Prima di R10-A il margine era fisso (20 dp nel tasto di vetro, 18 nel
 * pieno).
 *
 * Qui un'etichetta su due righe in un [FluidGlassButton] flessibile e in un [FluidButton] pieno, col testo al 100%
 * (larghi 170 dp) e al 200% (larghi 200 dp: a tutta larghezza la parola sta su una riga). Per ogni riga il primo e
 * l'ultimo pixel delle lettere (dall'impaginazione del testo: l'inizio e la fine della riga, dalla cima delle lettere
 * alte alla linea di base) stanno fuori dalla curva. Sulla base (R12 provvisoria) il tasto di vetro aveva la prima
 * lettera a 5 dp dal bordo contro una curva di 8,6 dp al 100%, e a 10 dp contro 15,7 al 200%.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class R6c4CapsuleWrapTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  @Test fun dueRigheAl100PerCentoNonToccanoLaCurva() = check(fontScale = 1f, width = 170)

  @Test fun dueRigheAl200PerCentoNonToccanoLaCurva() = check(fontScale = 2f, width = 200)

  /**
   * R6 · C4b: dalla scelta di Alessio del 30/11 i tasti pieni hanno l'altezza del vetro della stessa taglia (40, 48, 54
   * dp). Il margine a capo vale in ogni taglia d'ambiente, per il tasto di vetro e per il pieno; a 140 dp, perché in Compact
   * (15 sp) a 170 la parola sta su una riga.
   */
  @Test fun dueRigheInOgniTagliaNonToccanoLaCurva() = check(fontScale = 1f, width = 140, sizes = FluidGlassSize.entries)

  private fun check(fontScale: Float, width: Int, sizes: List<FluidGlassSize> = listOf(FluidGlassSize.Regular)) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
          Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val wide = Modifier.width(width.dp)
            for (size in sizes) {
              CompositionLocalProvider(LocalFluidGlassSize provides size) {
                FluidGlassButton(Label, onClick = {}, modifier = wide.testTag("$Glass-$size"), sizing = FluidButtonSizing.Flexible)
                FluidButton(Label, onClick = {}, modifier = wide.testTag("$Filled-$size"))
              }
            }
          }
        }
      }
    }
    compose.mainClock.autoAdvance = false
    repeat(40) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    val problems = ArrayList<String>()
    val notes = ArrayList<String>()
    val texts = compose.onAllNodesWithText(Label, useUnmergedTree = true).fetchSemanticsNodes()
    for (tag in sizes.flatMap { listOf("$Glass-$it", "$Filled-$it") }) {
      val button = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
      val text = texts.single { button.contains(it.boundsInRoot.center) }
      val results = ArrayList<TextLayoutResult>()
      text.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
      val layout = results.single()
      problems += touches("$tag ${(fontScale * 100).toInt()}%", button, text.boundsInRoot, layout, notes)
    }
    println("R6 C4 capsula a capo: " + notes.joinToString("; "))
    assertTrue("lettere sulla curva della capsula:\n" + problems.joinToString("\n"), problems.isEmpty())
  }

  /**
   * Le righe di [layout] (il testo a [textBox] nel tasto [button]) contro la curva della capsula alta quanto il tasto: le
   * lettere vanno dalla linea di base fin sopra le maiuscole (le ascendenti di Inter, 0,76 del corpo).
   */
  private fun touches(name: String, button: Rect, textBox: Rect, layout: TextLayoutResult, notes: MutableList<String>): List<String> {
    val problems = ArrayList<String>()
    if (layout.lineCount < 2) problems += "$name: l'etichetta non va a capo (${layout.lineCount} riga): la prova non prova niente"
    val font = with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
    val r = button.height / 2f
    val dp = compose.activity.resources.displayMetrics.density
    for (line in 0 until layout.lineCount) {
      val baseline = textBox.top - button.top + layout.getLineBaseline(line)
      val top = baseline - Ascender * font
      val inset = max(curve(r, top), curve(r, baseline))
      val left = textBox.left - button.left + layout.getLineLeft(line)
      val right = button.width - (textBox.left - button.left + layout.getLineRight(line))
      notes += "$name riga $line: sinistra ${"%.1f".format(left / dp)} dp, destra ${"%.1f".format(right / dp)} dp, curva ${"%.1f".format(inset / dp)} dp"
      if (left < inset) problems += "$name riga $line: la prima lettera a ${"%.1f".format(left / dp)} dp dal bordo, la curva entra ${"%.1f".format(inset / dp)} dp"
      if (right < inset) problems += "$name riga $line: l'ultima lettera a ${"%.1f".format(right / dp)} dp dal bordo, la curva entra ${"%.1f".format(inset / dp)} dp"
    }
    return problems
  }

  /** Quanto entra dai lati la curva di una capsula di raggio [r] all'altezza [y] dall'alto. */
  private fun curve(r: Float, y: Float): Float {
    val d = abs(r - y)
    return if (d >= r) r else r - sqrt(r * r - d * d)
  }

  private companion object {
    /**
     * Una parola lunga che va a capo in tutte e due le larghezze e a tutte e due le scale: la prima riga riempie la
     * larghezza del testo, anche nel tasto pieno, dove il testo è centrato e una riga corta starebbe lontana dalla curva.
     */
    const val Label = "Autosincronizzazione"
    const val Glass = "capsula:vetro"
    const val Filled = "capsula:pieno"

    /** Le ascendenti di Inter (la «l», la «d»), in frazione del corpo. */
    const val Ascender = 0.76f
  }
}
