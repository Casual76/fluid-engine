package dev.antigravity.fluidglass.op1

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandWorld
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le fotografie della consegna: i nove passi e le strisce dei passaggi, con sabbia e vetro veri. Non dicono di si' o di no: si guardano.
 * Finiscono nella cartella della proprieta' `fg4.out`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class FotoTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var glass: VetroSulPc? = null
  private var settings = EngineSettings()
  private var solid = false

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings, systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current
        val world = remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
        CompositionLocalProvider(LocalFluidReduceTransparency provides solid) { JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it }) }
      }
    }
    settle(step)
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun settle(at: Step) {
    val stop = System.nanoTime() + 60_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.step != at || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    repeat(30) { frame() }
  }
  private fun shot(name: String) = Banco.look(compose.activity.window, compose.mainClock).let { Banco.save(it, name); it.recycle() }

  private fun click(name: Int) = compose.onNodeWithContentDescription(compose.activity.getString(name)).performSemanticsAction(SemanticsActions.OnClick)

  /** I passi fermi e, per quelli in [strips], sette fotogrammi del passaggio che ci arriva. */
  private fun all(folder: String, strips: Set<Step> = emptySet()) {
    show(Step.Drop); shot("$folder/1-drop.png")
    for (to in Step.entries.drop(1)) {
      // Nel comando si entra solo da un luogo scelto.
      if (to == Step.Collect) click(R.string.place_crater) else compose.runOnUiThread { journey.go(to, null, seamless = false) }
      if (to in strips) {
        val frames = ArrayList<Bitmap>()
        repeat(56) { i -> frame(); if (i % 8 == 0) frames += Banco.shot(compose.activity.window) }
        Banco.strip(frames, "$folder/passaggio-${to.ordinal}-${to.number}.png"); frames.forEach { it.recycle() }
      }
      settle(to); shot("$folder/${to.number}-${to.key}.png")
      // Due passi si guardano anche a gesto fatto: la targa all'ombra e il comando raccolto.
      if (to == Step.Collect) { compose.runOnUiThread { journey.next() }; settle(to); shot("$folder/8-collect-raccolto.png") }
      if (to == Step.Shade && strips.isNotEmpty()) {
        click(R.string.action_shade); settle(to); shot("$folder/3-shade-ombra.png")
      }
    }
  }

  // Ogni fotografia costa qualche secondo (la sabbia la disegna il processore): una prova per finestra, da lanciare a gruppi.
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun telefono() = all("telefono", Step.entries.toSet())
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun tabletSdraiato() = all("tablet-sdraiato", setOf(Step.Sun))
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun tabletInPiedi() = all("tablet-in-piedi")
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun testoGrande() = all("testo-200-inglese")
  @Test @Config(qualifiers = "it-w360dp-h390dp-mdpi") fun mezzoTelefono() = all("mezzo-telefono")
  @Test @Config(qualifiers = "it-w602dp-h753dp-port-mdpi") fun mezzoTablet() = all("mezzo-tablet")
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun menoTrasparenza() { solid = true; all("riduci-trasparenza") }
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun contrastoAlto() { settings = EngineSettings(highContrast = true); all("contrasto-alto") }
  @Test @Config(sdk = [32], qualifiers = "it-w360dp-h780dp-port-mdpi") fun android12() = all("android-12")
  @Test @Config(sdk = [28], qualifiers = "it-w360dp-h780dp-port-mdpi") fun android9() = all("android-9")
}
