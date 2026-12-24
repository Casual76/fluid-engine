package dev.antigravity.fluidglass.so1

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.steps.s02.SunTrack
import dev.antigravity.fluidglass.world.SandWorld
import org.junit.After
import org.junit.Rule
import org.robolectric.Shadows.shadowOf

/**
 * Il percorso con sabbia e vetro veri, per le strisce, le fotografie e i contrasti. Le immagini si guardano; finiscono nella cartella della
 * proprieta' `fg4.out`. Sul PC un fotogramma disegnato costa secondi: ogni classe sta sotto i 25 minuti del task.
 */
abstract class BancoVero {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  internal lateinit var journey: Journey
  private var glass: VetroSulPc? = null
  internal var settings = EngineSettings()
  private var sleeper: Bitmap? = null

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  internal fun show(step: Step) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings, systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current
        val world = remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
        JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it })
      }
    }
    settle()
  }

  internal fun frame() = Banco.frame(compose.mainClock)
  internal fun frames(n: Int) = repeat(n) { frame() }
  internal fun settle() {
    val stop = System.nanoTime() + 90_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(20)
  }

  internal fun shot() = Banco.shot(compose.activity.window)
  internal fun look() = Banco.look(compose.activity.window, compose.mainClock)
  internal fun save(name: String) = look().let { Banco.save(it, name); it.recycle() }
  internal fun ui(block: () -> Unit) = compose.runOnUiThread(block)
  internal fun sheet(frames: List<Bitmap>, name: String, height: Int = 520) { Banco.strip(frames, name, height); frames.forEach { it.recycle() } }

  /** Un disegno solo e buttato: serve alla sonda del vetro per leggere lo sfondo. */
  internal fun wake() {
    val window = compose.activity.window
    val bitmap = sleeper ?: Bitmap.createBitmap(window.decorView.width, window.decorView.height, Bitmap.Config.ARGB_8888).also { sleeper = it }
    var result = -1
    PixelCopy.request(window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    check(result == PixelCopy.SUCCESS) { "PixelCopy: $result" }
  }

  /** Il tempo passa e il vetro legge: [n] fotogrammi, con un disegno ogni [every]. */
  internal fun watch(n: Int, every: Int = 10) = repeat(n) { frame(); if (it % every == 0) wake() }

  internal val piece get() = journey.guide.pieces.first().frame
  internal fun track(hour: Float): Offset {
    val s = journey.stage.sand; val a = SunTrack.angleOf(hour)
    return Offset((s.orbitX + kotlin.math.cos(a) * s.orbitA) * journey.stage.unit, (s.orbitY + kotlin.math.sin(a) * s.orbitB) * journey.stage.unit)
  }

  internal fun down(at: Offset) { compose.onRoot().performTouchInput { down(at) } }
  internal fun move(at: Offset) { compose.onRoot().performTouchInput { moveTo(at, 16) } }
  internal fun up() { compose.onRoot().performTouchInput { up() } }
  internal fun shadeAction() = compose.onNodeWithContentDescription(compose.activity.getString(R.string.action_shade)).performSemanticsAction(SemanticsActions.OnClick)
  internal fun setHour(hour: Float) =
    compose.onNodeWithContentDescription(compose.activity.getString(R.string.action_sun)).performSemanticsAction(SemanticsActions.SetProgress) { it(hour) }

  /** [n] fotogrammi, con una fotografia ogni [every]. */
  internal fun film(n: Int, every: Int, into: MutableList<Bitmap>) = repeat(n) { i -> frame(); if (i % every == 0) into += shot() }
}
