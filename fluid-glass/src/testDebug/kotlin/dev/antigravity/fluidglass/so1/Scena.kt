package dev.antigravity.fluidglass.so1

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEngine
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandLayout

/** Chi fa vibrare il telefono, per contarlo. */
internal class Aptica : FluidHaptics {
  val played = ArrayList<FluidHapticEvent>()
  override val engine = FluidHapticEngine.Platform
  override fun play(event: FluidHapticEvent) { played += event }
}

/** Una sabbia che non disegna niente: si prova come ci si muove, non come si vede. */
internal class SabbiaFinta : World {
  override suspend fun prepare(step: Step, size: IntSize) {}
  override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; input.hour; input.ripples }
}

/** La duna del passo 3 in due colori piatti: quello che il vetro legge sotto, senza il costo della sabbia. */
internal class DunaPiatta : World {
  override suspend fun prepare(step: Step, size: IntSize) {}
  override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) {
    input.stones
    val s = SandLayout(size.width.toInt(), size.height.toInt(), density, false)
    drawRect(Color(0xFFF4AF2B))
    val d = s.dune
    val path = Path().apply {
      moveTo(0f, size.height)
      var x = 0f
      while (x <= s.width + 2f) { lineTo(x * s.pxPerDp, (d[0] + d[1] * kotlin.math.sin(x * d[2] + d[3])) * s.pxPerDp); x += 2f }
      lineTo(size.width, size.height); close()
    }
    drawPath(path, Color(0xFF35205F))
  }
}

/** Il percorso, pronto in una finestra di prova che si puo' cambiare. */
internal class Scena(private val compose: AndroidComposeTestRule<*, ComponentActivity>) {
  lateinit var journey: Journey
  val haptics = Aptica()
  var size by mutableStateOf<DpSize?>(null)
  var settings by mutableStateOf(EngineSettings())
  var solid by mutableStateOf(false)
  var keyboard by mutableStateOf(false)
  var fontScale by mutableStateOf(1f)
  private val mode = object : InputModeManager {
    override val inputMode get() = if (keyboard) InputMode.Keyboard else InputMode.Touch
    override fun requestInputMode(inputMode: InputMode) = false
  }

  fun show(step: Step, world: World = SabbiaFinta(), window: DpSize? = null) {
    size = window
    compose.mainClock.autoAdvance = false
    compose.setContent { App(step, world) }
    rest()
  }

  @Composable
  private fun App(step: Step, world: World) {
    FluidTheme(settings, systemBars = false, haptics = haptics) {
      val context = LocalContext.current
      val w = size
      val app = @Composable {
        val base = LocalDensity.current; val density = remember(fontScale) { Density(base.density, fontScale) }
        CompositionLocalProvider(LocalFluidReduceTransparency provides solid, LocalInputModeManager provides mode, LocalDensity provides density) {
          JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it })
        }
      }
      if (w == null) app() else Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(w)) { app() }
    }
  }

  val started get() = ::journey.isInitialized

  fun frame() = Banco.frame(compose.mainClock)
  fun frames(n: Int) = repeat(n) { frame() }
  fun rest() {
    var n = 0
    do {
      frame(); Thread.sleep(1)
      check(n++ < 900) { "non si ferma: passo ${journey.step}, passaggio ${journey.passage?.time}, vetro fermo ${journey.guide.isResting}" }
    } while (!started || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(4)
  }

  fun ui(block: () -> Unit) = compose.runOnUiThread(block)

  /** Fermo il vetro **e** passato il tempo di una molla: il sole che parte da un'azione non ha ancora mosso niente al primo fotogramma. */
  fun arrived() { rest(); frames(60); rest() }

  val piece get() = journey.guide.pieces.first().frame
  val stage: Stage get() = journey.stage
  val hour get() = journey.input.hour

  fun down(at: Offset) { compose.onRoot().performTouchInput { down(at) }; frame() }
  fun move(at: Offset, millis: Long = 16) { compose.onRoot().performTouchInput { moveTo(at, millis) }; frame() }
  fun up() { compose.onRoot().performTouchInput { up() }; frame() }
  fun cancel() { compose.onRoot().performTouchInput { cancel() }; frame() }

  /** Il centro del sole sulla pista a quell'ora. */
  fun onTrack(hour: Float): Offset {
    val s = stage.sand; val a = dev.antigravity.fluidglass.steps.s02.SunTrack.angleOf(hour)
    return Offset((s.orbitX + kotlin.math.cos(a) * s.orbitA) * stage.unit, (s.orbitY + kotlin.math.sin(a) * s.orbitB) * stage.unit)
  }

  /** Niente chiede piu' fotogrammi, un secondo dopo lo stop. */
  fun still(where: String) {
    frames(63)
    val from = compose.mainClock.currentTime
    compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
    check(compose.mainClock.currentTime - from <= 16) { "$where: ${compose.mainClock.currentTime - from} ms di animazioni da fermo" }
  }

  /** Quante volte la composizione si e' rifatta finora. */
  fun recompositions(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

  fun said(description: String): String? = compose.onNodeWithContentDescription(description).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
}

/** Vero o falso se la targa col centro in [center] sta **tutta** da un lato (ombra o sole); nullo se sta a cavallo del confine. */
internal fun whollyOneSide(stage: Stage, center: Offset): Boolean? {
  val (w, h) = dev.antigravity.fluidglass.steps.s03.ShadeScene.plate(stage); val x = center.x / stage.unit; val y = center.y / stage.unit
  val edge = (0..8).map { dev.antigravity.fluidglass.steps.s03.ShadeScene.boundary(stage, x - w / 2f + w * it / 8f) }
  return when { y - h / 2f > edge.max() -> true; y + h / 2f < edge.min() -> false; else -> null }
}
