package dev.antigravity.fluidglass.op4

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.s07.PlaceScene
import dev.antigravity.fluidglass.world.SandWorld
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le strisce dei passi 7 e 8, con sabbia e vetro veri: si guardano accanto alla pagina. Finiscono nella cartella di `fg4.out`.
 *
 * Sul PC un gruppo disegna solo i primi due vetri: nel passo 7 alla terza goccia manca il bordo. Il luogo dentro c'e'.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class], qualifiers = "it-w360dp-h780dp-port-mdpi")
class StrisceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var glass: VetroSulPc? = null

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step, place: String = "cratere", hour: Float = 17.4f) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current
        val world = remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
        JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step, hour, place), watch = { journey = it })
      }
    }
    settle()
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun settle() {
    val stop = System.nanoTime() + 60_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(30)
  }
  private fun shot(name: String) = Banco.look(compose.activity.window, compose.mainClock).let { Banco.save(it, name); it.recycle() }
  private fun tap(at: Offset) { compose.onRoot().performTouchInput { down(at); advanceEventTime(30); up() } }
  private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
  private fun home(i: Int) = PlaceScene().pose(journey.stage).pieces[i].frame.center

  /** Una riga di fotogrammi: uno adesso, poi uno ogni [every], [count] in tutto. */
  private fun strip(name: String, count: Int, every: Int, height: Int = 520, step: (Int) -> Unit = {}) {
    val taken = ArrayList<Bitmap>()
    repeat(count) { i -> taken += Banco.shot(compose.activity.window); step(i); frames(every) }
    Banco.strip(taken, name, height); taken.forEach { it.recycle() }
  }
  private fun drag(from: Offset, to: Offset, steps: Int) {
    for (k in 1..steps) { compose.onRoot().performTouchInput { advanceEventTime(8); moveTo(from + (to - from) * (k / steps.toFloat())) }; frame() }
  }

  private fun enter(folder: String, i: Int, height: Int = 520) {
    show(Step.Place); shot("$folder/7-scegli.png"); tap(home(i)); strip("$folder/entrata.png", if (height < 500) 7 else 10, 4, height); if (height >= 500) strip("$folder/luce.png", 6, 18, height); settle(); shot("$folder/8-aperto.png")
  }

  @Test fun entrata() = enter("telefono", 1)
  @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") @Test fun entrataTablet() = enter("tablet-sdraiato", 2, 300)
  @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") @Test fun entrataInPiedi() = enter("tablet-in-piedi", 0)

  /** Una goccia ne fa tre, e la sabbia le segue; poi il ritorno, preso a meta'. */
  private fun split(folder: String, height: Int = 520) {
    show(Step.Throw); compose.runOnUiThread { journey.next() }; strip("$folder/da-6-a-7.png", 11, 5, height); settle()
    compose.runOnUiThread { journey.commitBack() }; strip("$folder/da-7-a-6.png", 9, 5, height); settle()
  }
  @Test fun daSeiASette() = split("telefono")
  @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") @Test fun daSeiASetteTablet() = split("tablet-sdraiato", 300)

  @Test fun uscita() {
    show(Step.Place); tap(home(2)); frames(70); back(); strip("telefono/uscita.png", 10, 4)
    settle(); tap(home(1)); frames(9); back(); strip("telefono/entrata-interrotta.png", 10, 3); settle(); shot("telefono/7-dopo-uscita.png")
  }

  @Test fun ritornoDalPasso8() { show(Step.Collect, "costa"); back(); strip("telefono/da-8-a-7.png", 12, 5); settle(); shot("telefono/7-tornando.png") }

  private fun gather(folder: String, place: String, height: Int = 520) {
    show(Step.Collect, place); val w = journey.stage.size.width.toFloat(); val h = journey.stage.size.height.toFloat(); val from = Offset(w * .5f, h * .13f); val to = Offset(w * .56f, h * .60f)
    compose.onRoot().performTouchInput { down(from) }; frame()
    var at = from; val n = if (height < 500 || w > 700f) 6 else 9; strip("$folder/raccolta-tirando.png", n, 0, height) { k -> val next = from + (to - from) * ((k + 1f) / n); drag(at, next, 54 / n); at = next }
    compose.onRoot().performTouchInput { advanceEventTime(120); up() }; strip("$folder/raccolta-posandosi.png", if (n < 9) 6 else 10, 5, height); settle(); shot("$folder/8-comando.png")
  }

  @Test fun raccolta() = gather("telefono", "cratere")
  @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") @Test fun raccoltaTablet() = gather("tablet-sdraiato", "costa", 300)
  @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") @Test fun raccoltaInPiedi() = gather("tablet-in-piedi", "duna")
  /** Le tre fotografie di una finestra: si sceglie, si e' dentro, il comando. */
  private fun still(folder: String) {
    show(Step.Place); shot("$folder/7-scegli.png"); compose.runOnUiThread { journey.go(Step.Collect, null, false) }; settle(); shot("$folder/8-aperto.png")
    compose.runOnUiThread { journey.next() }; settle(); shot("$folder/8-comando.png")
  }
  @Config(fontScale = 2f) @Test fun testoGrande() = still("testo-200")
  @Config(qualifiers = "it-w360dp-h390dp-mdpi") @Test fun mezzoTelefono() = still("mezzo-telefono")
  @Config(qualifiers = "it-w360dp-h390dp-mdpi", fontScale = 2f) @Test fun mezzoTelefonoTestoGrande() = still("mezzo-telefono-200")
  @Config(qualifiers = "it-w602dp-h753dp-port-mdpi") @Test fun mezzoTablet() = still("mezzo-tablet")

  @Test fun lasciatoAMeta() {
    show(Step.Collect, "duna", 12f); val from = Offset(180f, 100f); compose.onRoot().performTouchInput { down(from) }; frame(); drag(from, Offset(200f, 215f), 30)
    compose.onRoot().performTouchInput { advanceEventTime(8); up() }; strip("telefono/lasciato-a-meta.png", 9, 4)
  }

  /** I tre luoghi raccolti a cinque ore del giorno: si guarda la luce, e il colore della sabbia attorno. */
  @Test fun ore() {
    show(Step.Collect, "costa", 12f); compose.runOnUiThread { journey.next() }; settle()
    for (place in listOf("duna", "cratere", "costa")) {
      compose.runOnUiThread { journey.story.place = place }
      val taken = listOf(0f, 6.5f, 12f, 17.4f, 21f).map { hour -> turn(hour); Banco.shot(compose.activity.window) }
      Banco.strip(taken, "telefono/ore-$place.png"); taken.forEach { it.recycle() }
    }
  }
  @Test fun tramonto() { show(Step.Collect, "duna", 18.6f); compose.runOnUiThread { journey.next() }; settle(); set(20.6f); strip("telefono/tramonto.png", 8, 4) }
  private fun set(hour: Float) { compose.runOnUiThread { nodeOfHour()(hour) } }
  private fun turn(hour: Float) { set(hour); frames(70) }
  /** Il comando si muove come lo muove il lettore di schermo: dall'azione del cursore. */
  private fun nodeOfHour(): (Float) -> Boolean = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ora del luogo")).fetchSemanticsNodes().single().config[androidx.compose.ui.semantics.SemanticsActions.SetProgress].action!!

  @Test fun maniglia() {
    show(Step.Collect, "cratere", 12f); compose.runOnUiThread { journey.next() }; settle()
    val box = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ora del luogo")).fetchSemanticsNodes().single().boundsInRoot
    compose.onRoot().performTouchInput { down(box.center) }; frames(3); drag(box.center, box.center + Offset(24f, 0f), 10); shot("telefono/8-maniglia-tenuta.png")
    compose.onRoot().performTouchInput { up() }
  }

  @Config(sdk = [32]) @Test fun android12() { show(Step.Place); shot("android-12/7-scegli.png"); tap(home(0)); strip("android-12/entrata.png", 8, 5); settle(); shot("android-12/8-aperto.png"); compose.runOnUiThread { journey.next() }; settle(); shot("android-12/8-comando.png") }
  @Config(sdk = [28]) @Test fun android9() { show(Step.Place); shot("android-9/7-scegli.png"); tap(home(0)); strip("android-9/entrata.png", 8, 5); settle(); shot("android-9/8-aperto.png"); compose.runOnUiThread { journey.next() }; settle(); shot("android-9/8-comando.png") }
}
