package dev.antigravity.fluidglass.unione

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op2.Prova
import dev.antigravity.fluidglass.op2.acceptPairs
import dev.antigravity.fluidglass.steps.s03.ShadeScene
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'invito mostra un gesto che riesce. Si copia **il dito che si vede** (`InviteGesture.shown`), non la strada calcolata: il 25/12 le prove misuravano quella,
 * piu' lunga di un terzo, e l'invito del passo 4 copiato alla lettera sul telefono non staccava la goccia.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi")
class InvitoMostratoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val p by lazy { Prova(compose) }

  @Before fun start() = acceptPairs()
  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val gestures = listOf(Step.Sun, Step.Shade, Step.Split, Step.Draw, Step.Throw, Step.Collect)
  /** Le finestre intere: li' bastano anche tre quarti. Nelle meta' schermo il gesto copiato per intero. */
  private val whole = Prova.Windows.take(3)
  private fun shown(): (Float) -> Offset { val gesture = checkNotNull(p.journey.current.scene.invite(p.journey.current)) { "nessun invito in ${p.journey.step}" }; return { gesture.shown(it) } }

  /** Al passo [step] da capo, qualunque cosa fosse successa. */
  private fun fresh(step: Step) { p.go(if (step == Step.Shade) Step.Draw else Step.Shade); p.go(step) }

  /** Il dito percorre [share] di quello che l'invito mostra, e si alza. Un lancio e' svelto, gli altri gesti no. Vero se il gesto e' riuscito. */
  private fun copy(share: Float): Boolean {
    val steps = if (p.journey.step == Step.Throw) 12 else 40; val road = shown().let { at -> List(steps + 1) { at(share * it / steps) } }
    p.touch { down(road.first()) }; p.frame(); road.drop(1).forEach { p.move(it) }; p.up(); p.rest()
    return p.journey.current.isDone
  }

  private fun everywhere(settings: EngineSettings = EngineSettings(), look: (DpSize, String) -> Unit) {
    p.show(Step.Shade, settings)
    for (window in Prova.Windows) for (text in listOf(1f, 2f)) { p.window(window, text); look(window, "${window.width.value.toInt()}x${window.height.value.toInt()}, testo $text") }
  }

  @Test fun `chi copia il dito mostrato riesce, per intero ovunque e per tre quarti a schermo intero`() {
    val wrong = ArrayList<String>()
    everywhere { window, where ->
      for (step in gestures - Step.Shade) {
        fresh(step); val at = shown(); val long = (0..39).sumOf { (at((it + 1) / 40f) - at(it / 40f)).getDistance().toDouble() } / p.stage.unit
        val all = copy(1f); fresh(step); val most = copy(.75f)
        println("COPIATO $where, $step: si vedono ${long.toInt()} dp, intero ${if (all) "riesce" else "NO"}, tre quarti ${if (most) "riesce" else "NO"}")
        if (!all) wrong += "$where, $step: copiato per intero non riesce (${long.toInt()} dp)"
        if (!most && window in whole) wrong += "$where, $step: per tre quarti non riesce (${long.toInt()} dp)"
      }
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  /**
   * Il passo 3 da solo: qui la sabbia e' finta, e l'engine non puo' leggere il viola. Col contrasto alto il lato della targa lo decide la duna, la stessa
   * curva della sabbia. Non basta passare il confine: la targa ci finisce tutta sotto, cosi' anche l'engine, che legge i colori, la da' all'ombra.
   */
  @Test fun `chi copia il dito mostrato nel passo 3 porta la targa tutta nell'ombra`() {
    val wrong = ArrayList<String>()
    everywhere(EngineSettings(highContrast = true)) { window, where ->
      for (share in listOf(1f, .75f)) {
        fresh(Step.Shade); val done = copy(share); val f = p.guide.pieces.single().frame; val u = p.stage.unit
        val deep = f.top / u - ShadeScene.boundary(p.stage, f.center.x / u); val line = "$where, copiato per $share: ${if (done) "riesce" else "NO"}, bordo alto della targa ${deep.toInt()} dp sotto il confine"
        println("OMBRA $line"); if ((share == 1f || window in whole) && (!done || deep < 0f)) wrong += line
      }
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  /** Il cerchio intero: sullo schermo, lontano da tasti, contatore e frase, e col centro fuori dai lati dove Android ascolta il gesto Indietro. */
  private fun covered(where: String): List<String> {
    val s = p.stage; val at = shown(); val r = Finger * s.unit; val back = 24f * s.density.density; val wrong = LinkedHashSet<String>()
    for (k in 0..40) {
      val c = at(k / 40f); val disc = s.circle(c.x / s.unit, c.y / s.unit, Finger)
      if (c.x < r || c.y < r || c.x > s.size.width - r || c.y > s.size.height - r) wrong += "$where: esce dallo schermo"
      if (c.x < back || c.x > s.size.width - back) wrong += "$where: nella fascia del gesto Indietro"
      s.taken(p.journey.step).forEachIndexed { i, busy -> if (Stage.distance(disc, busy) < 0f) wrong += "$where: sopra il pezzo $i del guscio, ${busy.frame}" }
    }
    return wrong.toList()
  }

  @Test fun `il dito mostrato non copre tasti, contatore e frase, e non esce dallo schermo`() {
    val wrong = ArrayList<String>()
    everywhere { _, where -> for (step in gestures) { fresh(step); wrong += covered("$where, $step") } }
    assertEquals("", wrong.joinToString("\n"))
  }

  /** Dopo un tentativo corto la goccia e' altrove, ancora attaccata: l'invito parte da li' e deve bastare lo stesso. */
  @Test fun `anche dopo un tentativo corto l'invito del passo 4 basta e non copre niente`() {
    val wrong = ArrayList<String>()
    everywhere { _, where ->
      fresh(Step.Split)
      if (copy(.4f)) wrong += "$where: staccata gia' al primo tentativo" else { wrong += covered("$where, secondo tentativo"); if (!copy(1f)) wrong += "$where: al secondo tentativo, per intero, non riesce" }
    }
    assertEquals("", wrong.joinToString("\n"))
  }

  private companion object { /** Il raggio del dito mostrato, in dp della sabbia (`Invite.kt`). */ const val Finger = 21f }
}
