@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so3

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.aspetto.AspettoSheet
import dev.antigravity.fluidglass.contract.Front
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.contract.World
import dev.antigravity.fluidglass.contract.WorldInput
import dev.antigravity.fluidglass.engine.EngineScene
import dev.antigravity.fluidglass.engine.FrameSample
import dev.antigravity.fluidglass.engine.FrameSource
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.sceneOf
import org.junit.rules.TestRule

/**
 * Il banco della fine: il percorso vero (il guscio di OP1 e le sue scene), aperto su un passo, con l'orologio di prova fermo. La fine
 * prende i fotogrammi della misura da [frames], che la prova puo' riempire.
 */
internal class Fine<R : TestRule>(private val compose: AndroidComposeTestRule<R, ComponentActivity>) {
  lateinit var journey: Journey
  var settings by mutableStateOf(EngineSettings())
  var fontScale by mutableStateOf<Float?>(null)
  var rtl by mutableStateOf(false)
  /** La finestra, quando non e' quella dello schermo di prova; si puo' cambiare a percorso aperto. */
  var size by mutableStateOf<DpSize?>(null)
  /** «Riduci trasparenza». */
  var solid = false
  /** La sabbia: di serie una finta che non disegna, per chi prova i comportamenti. */
  var world: (@Composable () -> World)? = null
  var frames: List<FrameSample> = emptyList()

  private val source = FrameSource { on -> frames.forEach(on); {} }

  private object Still : World {
    override suspend fun prepare(step: Step, size: IntSize) {}
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; input.place; input.scroll }
  }

  fun show(step: Step = Step.Engine, place: String? = null, hour: Float? = null) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val base = LocalDensity.current
      val density = remember(fontScale, base) { fontScale?.let { Density(base.density, it) } ?: base }
      val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
      CompositionLocalProvider(LocalDensity provides density, LocalLayoutDirection provides direction, LocalFluidReduceTransparency provides solid) {
        FluidTheme(settings, systemBars = false) {
          val context = LocalContext.current
          val sand = world?.invoke() ?: Still
          // In alto a sinistra: una finestra piu' grande dello schermo di prova, se no, starebbe in mezzo.
          Box(size?.let { Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(it) } ?: Modifier.fillMaxSize()) {
            JourneyApp(
              remember { JourneyPrefs(context) }, sand, RegiaStart(step, place = place, hour = hour),
              scenes = { if (it == Step.Engine) EngineScene { source } else sceneOf(it) }, watch = { journey = it },
              sheet = { open, close -> AspettoSheet(open, close, settings) { settings = it } },
            )
          }
        }
      }
    }
    settle(step)
  }

  fun frame() = Banco.frame(compose.mainClock)
  fun frames(n: Int) = repeat(n) { frame() }

  /** Fino a passaggio finito e vetro fermo, con quello che i fili accanto finiscono nel frattempo. */
  fun settle(at: Step? = null) {
    val stop = System.nanoTime() + 90_000_000_000L
    do {
      frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma: ${if (::journey.isInitialized) journey.step else null}" }
    } while (!::journey.isInitialized || at != null && journey.step != at || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(20)
  }

  /** Fotogrammi finche' [ready] non dice di si'. */
  fun await(what: String, ready: () -> Boolean) {
    val stop = System.nanoTime() + 60_000_000_000L
    var n = 0
    while (!ready()) { frame(); Thread.sleep(3); check(n++ < 2000 && System.nanoTime() < stop) { "mai: $what" } }
    frames(2)
  }

  fun ui(block: () -> Unit) = compose.runOnUiThread(block)

  val stage: Stage get() = journey.stage
  val scene get() = journey.current.scene
  /** Il riquadro del vetro-guida. */
  val card: Rect get() = journey.guide.pieces.first().frame

  fun nodes(unmerged: Boolean = false): List<SemanticsNode> =
    compose.onAllNodes(SemanticsMatcher("tutti") { true }, useUnmergedTree = unmerged).fetchSemanticsNodes()

  private fun SemanticsNode.words(): List<String> =
    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

  private fun SemanticsNode.says(text: String, exact: Boolean) = words().let { w -> if (exact) text in w else w.joinToString(" ").contains(text) }

  fun find(text: String, exact: Boolean = false): SemanticsNode? = nodes().firstOrNull { it.says(text, exact) }

  fun has(text: String) = find(text) != null

  /** L'azione del primo nodo cliccabile che dice [text]; con [last] l'ultimo (un tasto che si chiama come la sua scheda). */
  fun click(text: String, exact: Boolean = false, last: Boolean = false) {
    val matching = nodes().filter { SemanticsActions.OnClick in it.config && it.says(text, exact) }
    val node = (if (last) matching.lastOrNull() else matching.firstOrNull())
      ?: error("nessun tasto «$text»: ${nodes().filter { SemanticsActions.OnClick in it.config }.map { it.words() }}")
    ui { node.config[SemanticsActions.OnClick].action!!.invoke() }
    frames(3)
  }

  /** Di quanto si puo' scorrere la fine, in pixel. */
  val scrollMax: Float get() =
    nodes().firstNotNullOf { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }.maxValue()

  fun scrollTo(y: Float) { ui { journey.input.scroll = y.coerceIn(0f, scrollMax) }; frames(4) }

  /** Le scritte, una per nodo, con la loro impaginazione. */
  fun texts(): List<Pair<SemanticsNode, TextLayoutResult>> = nodes(unmerged = true).mapNotNull { node ->
    val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: return@mapNotNull null
    val out = ArrayList<TextLayoutResult>()
    ui { action(out) }
    out.firstOrNull()?.let { node to it }
  }

  fun centre(node: SemanticsNode): Offset = node.boundsInRoot.center
}
