package dev.antigravity.fluidglass.op1

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le fotografie della consegna: i nove passi e le strisce dei passaggi, con sabbia e vetro veri. Non dicono di si' o di no: si guardano.
 * Finiscono nella cartella data con `-Pfg4Out=<cartella>`. Senza, si saltano: tutte insieme costano piu' di venti minuti.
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

  @Before fun asked() = assumeTrue("foto non chieste", System.getProperty("fg4.out") != null)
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
    // La goccia del passo 1 parte quando la finestra si disegna davvero: la si fa partire, e si aspetta che arrivi.
    if (step == Step.Drop) { Banco.shot(compose.activity.window).recycle(); repeat(10) { frame() }; settle(step) }
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun settle(at: Step) {
    val stop = System.nanoTime() + 60_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.step != at || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    repeat(30) { frame() }
  }
  private fun shot(name: String) = Banco.look(compose.activity.window, compose.mainClock).let { Banco.save(it, name); it.recycle() }

  private fun click(name: Int) = compose.onNodeWithContentDescription(compose.activity.getString(name)).performSemanticsAction(SemanticsActions.OnClick)

  /** Al passo [to], e la foto a cose ferme; con [film] anche sette fotogrammi del passaggio. */
  private fun go(to: Step, folder: String, film: Boolean) {
    // Nel comando si entra solo da un luogo scelto.
    if (to == Step.Collect) click(R.string.place_crater) else compose.runOnUiThread { journey.go(to, null, seamless = false) }
    if (film) strip("$folder/passaggio-${journey.passage?.from?.number ?: (to.number - 1)}-${to.number}.png")
    settle(to); shot("$folder/${to.number}-${to.key}.png")
  }

  private fun strip(name: String) {
    val frames = ArrayList<Bitmap>()
    repeat(56) { i -> frame(); if (i % 8 == 0) frames += Banco.shot(compose.activity.window) }
    Banco.strip(frames, name); frames.forEach { it.recycle() }
  }

  /** I passi fermi e, per quelli in [strips], il passaggio che ci arriva. */
  private fun all(folder: String, strips: Set<Step> = emptySet()) {
    show(Step.Drop); shot("$folder/1-drop.png")
    for (to in Step.entries.drop(1)) {
      go(to, folder, to in strips)
      // Due passi si guardano anche a gesto fatto: la targa all'ombra e il comando raccolto.
      if (to == Step.Collect) { compose.runOnUiThread { journey.next() }; settle(to); shot("$folder/8-collect-raccolto.png") }
      if (to == Step.Shade && (strips.isNotEmpty() || Build.VERSION.SDK_INT < 33 || solid || settings.highContrast)) { click(R.string.action_shade); settle(to); shot("$folder/3-shade-ombra.png") }
    }
  }

  /** Il ponte del passo 4 che si allunga e si rompe: sotto il vetro le strisce della sabbia non si devono spezzare. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun ponte() {
    show(Step.Split); val from = journey.guide.pieces[1].frame.center; val frames = ArrayList<Bitmap>()
    for (i in 0..24) {
      compose.runOnUiThread { journey.current.guide.hold(1, from + Offset(110f, -66f) * (i / 24f)) }; frame()
      if (i % 4 == 0) frames += Banco.shot(compose.activity.window)
    }
    Banco.strip(frames, "telefono/ponte-che-si-allunga.png", 700); frames.forEach { it.recycle() }
  }

  /** Il disegno del passo 5 resta nella sua sabbia: andando al 6 e tornando al 4. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun solco() {
    show(Step.Draw)
    for (to in listOf(Step.Throw, Step.Split)) {
      if (journey.step != Step.Draw) { compose.runOnUiThread { journey.go(Step.Draw, null, seamless = false) }; settle(Step.Draw) }
      compose.runOnUiThread { journey.input.trace = drawing() }; frame()
      compose.runOnUiThread { journey.go(to, null, seamless = false) }
      strip("telefono/disegno-5-${to.number}.png"); settle(to)
    }
  }

  /** Una riga a onde, larga come il dito, con il bordo che scende come nel solco vero. */
  private fun drawing(): ImageBitmap = Bitmap.createBitmap(360, 780, Bitmap.Config.ARGB_8888).also { b ->
    b.eraseColor(android.graphics.Color.BLACK); val c = android.graphics.Canvas(b)
    val path = android.graphics.Path().apply { moveTo(70f, 480f); for (i in 1..60) lineTo(70f + i * 3.6f, 420f + 90f * kotlin.math.cos(i * .1f)) }
    for ((width, level) in listOf(44f to 85, 32f to 170, 20f to 255)) c.drawPath(path, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      style = android.graphics.Paint.Style.STROKE; strokeWidth = width; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND; color = android.graphics.Color.rgb(level, level, level)
    })
  }.asImageBitmap()

  /** Lasciando la targa all'ombra la scritta svanisce com'e': stessa misura, stesso colore, niente a capo. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun lasciandoLaTarga() {
    // Il vetro legge lo sfondo quando la finestra si disegna: senza, la targa all'ombra direbbe ancora «Al sole».
    show(Step.Shade); click(R.string.action_shade); settle(Step.Shade); Banco.look(compose.activity.window, compose.mainClock).recycle(); settle(Step.Shade); go(Step.Split, "telefono", true)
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
