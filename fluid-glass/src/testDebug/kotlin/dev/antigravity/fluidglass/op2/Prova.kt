@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op2

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.physicsFieldPlan
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassShaderSources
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
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue

/** Quello che si sente: ogni colpo, in ordine. */
internal class Tatto : FluidHaptics {
  val played = ArrayList<FluidHapticEvent>()
  override val engine = FluidHapticEngine.Off
  override fun play(event: FluidHapticEvent) { played += event }
  fun count(event: FluidHapticEvent) = played.count { it == event }
}

/** L'app intera sul banco, con un passo da cui partire. Il dito e' quello vero di Compose, un evento per fotogramma. */
internal class Prova(private val compose: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>) {
  lateinit var journey: Journey; private set
  val tatto = Tatto()
  var size by mutableStateOf<DpSize?>(null)
  /** Il testo di sistema; nullo: quello della prova. */
  var fontScale by mutableStateOf<Float?>(null)

  private class SabbiaFinta(private val first: Step, private val ready: CompletableDeferred<Unit>?) : World {
    override suspend fun prepare(step: Step, size: IntSize) { if (step != first) ready?.await() }
    override fun DrawScope.draw(from: Step, to: Step, front: Front?, input: WorldInput) { input.stones; input.hour; input.place; input.ripples; input.trace }
  }

  /** @param real la sabbia vera, per guardare. @param ready finche' non e' completato e' pronto solo il primo passo. */
  fun show(step: Step, settings: EngineSettings = EngineSettings(), real: Boolean = false, ready: CompletableDeferred<Unit>? = null) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val base = LocalDensity.current; val text = fontScale; val density = remember(base, text) { if (text == null) base else Density(base.density, text) }
      CompositionLocalProvider(LocalDensity provides density) {
        FluidTheme(settings, systemBars = false, haptics = tatto) {
          val context = LocalContext.current
          val world = remember { if (real) SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } else SabbiaFinta(step, ready) }
          Box(size?.let { Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(it) } ?: Modifier.fillMaxSize()) { JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it }) }
        }
      }
    }
    if (ready == null) rest() else { while (!::journey.isInitialized || journey.toPrepare == step) frame(); frames(3) }
  }

  val guide get() = journey.guide
  val stage get() = journey.stage
  fun center(piece: Int = 0): Offset = guide.pieces[piece].frame.center
  fun ui(block: () -> Unit) = compose.runOnUiThread(block)
  fun frame() = Banco.frame(compose.mainClock)
  fun frames(n: Int) = repeat(n) { frame() }

  /** Finche' passaggio, vetro e preparazione sono fermi. */
  fun rest(limit: Long = 90) {
    val stop = System.nanoTime() + limit * 1_000_000_000L; var n = 0
    do {
      frame(); n++
      if (n > 200) Thread.sleep(2)
      check(System.nanoTime() < stop) { "non si ferma: ${if (::journey.isInitialized) "${journey.step}, ${journey.passage?.time}, ${journey.guide.isResting}, ${journey.toPrepare}" else "mai nata"}" }
    } while (!::journey.isInitialized || journey.passage != null || !journey.guide.isResting || journey.toPrepare != null)
    frames(3)
  }

  /** Una finestra nuova: telefono, tablet, schermo diviso. */
  fun window(to: DpSize, text: Float) { ui { size = to; fontScale = text }; rest() }

  /** Il vetro che tocca una scritta o un comando del guscio, o che esce dallo schermo. Vuoto: va bene. */
  fun touching(): String = touching(stage, journey.step, guide.pieces)

  /** Al passo [step], fino in fondo. */
  fun go(step: Step) { ui { journey.go(step, null, false) }; while (journey.step != step) { frame(); Thread.sleep(1) }; rest() }

  fun touch(block: TouchInjectionScope.() -> Unit) = compose.onRoot().performTouchInput(block)
  fun click(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick); frame() }
  fun shot() = Banco.shot(compose.activity.window)

  /** Un trascinamento, un fotogramma alla volta. [each] si chiama dopo ogni fotogramma. */
  fun drag(from: Offset, to: Offset, steps: Int = 20, lift: Boolean = true, pointer: Int = 0, each: (Int) -> Unit = {}) {
    touch { down(pointer, from) }; frame()
    for (i in 1..steps) { move(from + (to - from) * (i / steps.toFloat()), pointer); each(i) }
    if (lift) up(pointer)
  }
  fun move(to: Offset, pointer: Int = 0) { touch { updatePointerTo(pointer, to); move(16) }; frame() }
  fun up(pointer: Int = 0) { touch { up(pointer) }; frame() }

  /** Un secondo dopo lo stop nessuno chiede piu' fotogrammi. */
  fun still(where: String) {
    frames(63)
    val from = compose.mainClock.currentTime
    compose.mainClock.autoAdvance = true; compose.waitForIdle(); compose.mainClock.autoAdvance = false
    assertTrue("$where: ${compose.mainClock.currentTime - from} ms di animazioni da fermo", compose.mainClock.currentTime - from <= 16)
  }

  /** Quanti dei prossimi [n] fotogrammi qualcuno ha chiesto: li conta chi li da'. Diversamente da [still] vede anche chi dorme e poi si risveglia. */
  fun asked(n: Int): Int = (1..n).count { frame(); Recomposer.runningRecomposers.value.any { it.hasPendingWork } }

  /** Il campo che l'engine disegna in questo fotogramma. */
  fun field(): Campo = Campo().also { physicsFieldPlan(guide.physics.ensurePlan(), 1f, it.plan) }

  companion object {
    /** Telefono, tablet sdraiato e in piedi, e le due finestre divise. */
    val Windows = listOf(DpSize(360.dp, 780.dp), DpSize(1205.dp, 753.dp), DpSize(753.dp, 1205.dp), DpSize(360.dp, 390.dp), DpSize(602.dp, 753.dp))

    fun touching(stage: Stage, step: Step, pieces: List<FluidForm.Slab>): String = pieces.withIndex().flatMap { (i, g) ->
      val f = g.frame; val out = f.left < -.5f || f.top < -.5f || f.right > stage.size.width + .5f || f.bottom > stage.size.height + .5f
      stage.taken(step).filter { Stage.distance(g, it) < 0f }.map { "pezzo $i $f e guscio ${it.frame}" } + if (out) listOf("pezzo $i $f fuori da ${stage.size}") else emptyList()
    }.joinToString("\n")
  }
}

/**
 * L'engine come sul dispositivo, per quello che si misura: risulta accettato solo il programma a coppie, quindi la sua sagoma ha un raggio per coppia come
 * [dev.antigravity.fluidglass.guide.Bridges]. Gli altri risultano rifiutati, e quello che si disegna resta il vetro di prima: accettandoli tutti, alla
 * prima fotografia lo Skia del PC cadrebbe sui programmi a otto lastre. Da togliere con `FluidGlassDiagnostics.resetForTesting()`.
 */
internal fun acceptPairs() {
  FluidGlassDiagnostics.resetForTesting()
  FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true, refusing = GlassShaderSources.all.map { it.name }.toSet() - GlassShaderSources.BodyPairs8.name)
}

/**
 * La sagoma del vetro dell'engine, punto per punto: sul PC si disegnano solo i primi due pezzi, coi numeri si vedono tutti. La legge e' la sua, non una
 * copia: con un raggio per coppia vale solo se il compilatore accetta il suo programma ([acceptPairs]).
 */
internal class Campo(val plan: GlassFieldPlan = GlassFieldPlan()) {
  fun at(x: Float, y: Float): Float = GlassFieldGeometry.distance(plan, x, y)

  /**
   * Quante sagome separate si vedono, contate allagando una griglia fitta un pixel e mezzo. [of] dice in quale sta ogni pezzo.
   * E' la verita' dello schermo, senza passare dalla legge del ponte.
   */
  fun islands(of: IntArray? = null): Int {
    val step = 1.5f; val m = 4f
    var l = Float.MAX_VALUE; var t = l; var r = -l; var b = -l
    for (i in 0 until plan.count) { val o = i * 4; l = min(l, plan.rects[o] - plan.rects[o + 2]); r = max(r, plan.rects[o] + plan.rects[o + 2]); t = min(t, plan.rects[o + 1] - plan.rects[o + 3]); b = max(b, plan.rects[o + 1] + plan.rects[o + 3]) }
    val w = ((r - l + 2 * m) / step).toInt() + 1; val h = ((b - t + 2 * m) / step).toInt() + 1
    val mark = IntArray(w * h); for (y in 0 until h) for (x in 0 until w) mark[y * w + x] = if (at(l - m + x * step, t - m + y * step) < 0f) -1 else 0
    var n = 0; val stack = ArrayDeque<Int>()
    for (s in mark.indices) if (mark[s] == -1) {
      n++; mark[s] = n; stack += s
      while (stack.isNotEmpty()) { val c = stack.removeLast(); val x = c % w; val y = c / w
        fun go(nx: Int, ny: Int) { if (nx in 0 until w && ny in 0 until h && mark[ny * w + nx] == -1) { mark[ny * w + nx] = n; stack += ny * w + nx } }
        go(x - 1, y); go(x + 1, y); go(x, y - 1); go(x, y + 1) }
    }
    if (of != null) for (i in 0 until min(of.size, plan.count)) of[i] = mark[((plan.rects[i * 4 + 1] - t + m) / step).toInt() * w + ((plan.rects[i * 4] - l + m) / step).toInt()]
    return n
  }
}

/** La strada piu' lunga fatta in un fotogramma da un bordo di un pezzo, in pixel. Un pezzo che nasce non conta. */
internal class Salti(private val prova: Prova, private val without: Int = -1) {
  private var before: List<FluidForm.Slab> = prova.guide.pieces
  var worst = 0f; private set; var where = ""; private set
  fun look(at: String = "") {
    val now = prova.guide.pieces
    for (i in 0 until min(before.size, now.size)) {
      if (i == without) continue
      val a = before[i].frame; val b = now[i].frame
      val d = maxOf(kotlin.math.abs(a.left - b.left), kotlin.math.abs(a.top - b.top), maxOf(kotlin.math.abs(a.right - b.right), kotlin.math.abs(a.bottom - b.bottom)))
      if (d > worst) { worst = d; where = "pezzo $i, $at" }
    }
    before = now
  }
}
