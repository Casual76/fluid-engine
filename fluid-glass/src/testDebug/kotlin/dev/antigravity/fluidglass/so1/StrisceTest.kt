package dev.antigravity.fluidglass.so1

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.BackEventCompat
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
import dev.antigravity.fluidengine.foundation.ThemeMode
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
import dev.antigravity.fluidglass.steps.s02.SunScene
import dev.antigravity.fluidglass.steps.s02.SunTrack
import dev.antigravity.fluidglass.steps.s03.ShadeScene
import dev.antigravity.fluidglass.world.SandWorld
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le strisce e le fotografie dei passi 2 e 3, con sabbia e vetro veri, e le misure di contrasto nel punto peggiore. Le immagini si guardano;
 * i contrasti si stampano e sotto soglia la prova cade. Finiscono nella cartella della proprieta' `fg4.out`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class StrisceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var glass: VetroSulPc? = null
  private var settings = EngineSettings()

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step) {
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

  private fun frame() = Banco.frame(compose.mainClock)
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun settle() {
    val stop = System.nanoTime() + 90_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(20)
  }

  private fun shot() = Banco.shot(compose.activity.window)
  private fun look() = Banco.look(compose.activity.window, compose.mainClock)
  private fun save(name: String) = look().let { Banco.save(it, name); it.recycle() }
  private fun ui(block: () -> Unit) = compose.runOnUiThread(block)
  private fun sheet(frames: List<Bitmap>, name: String, height: Int = 520) { Banco.strip(frames, name, height); frames.forEach { it.recycle() } }

  private val piece get() = journey.guide.pieces.first().frame
  private fun track(hour: Float): Offset {
    val s = journey.stage.sand; val a = SunTrack.angleOf(hour)
    return Offset((s.orbitX + kotlin.math.cos(a) * s.orbitA) * journey.stage.unit, (s.orbitY + kotlin.math.sin(a) * s.orbitB) * journey.stage.unit)
  }

  private fun down(at: Offset) { compose.onRoot().performTouchInput { down(at) } }
  private fun move(at: Offset) { compose.onRoot().performTouchInput { moveTo(at, 16) } }
  private fun up() { compose.onRoot().performTouchInput { up() } }
  private fun action(name: String) = compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick)
  private fun setHour(hour: Float) = compose.onNodeWithContentDescription("Ora del giorno").performSemanticsAction(SemanticsActions.SetProgress) { it(hour) }

  /** Fotogrammi per [n] giri, uno ogni [every]. */
  private fun film(n: Int, every: Int, into: MutableList<Bitmap>) = repeat(n) { i -> frame(); if (i % every == 0) into += shot() }

  // --- passaggio 1 → 2

  @Test fun `passaggio 1 a 2, avanti, indietro a meta' e preso in volo`() {
    show(Step.Drop)
    var frames = ArrayList<Bitmap>()
    ui { journey.next() }; film(72, 6, frames); sheet(frames, "passaggio-1-2-avanti.png")
    settle(); ui { journey.go(Step.Drop, null, false) }; settle()

    frames = ArrayList()
    ui { journey.next() }; film(24, 4, frames); ui { journey.commitBack() }; film(48, 5, frames); sheet(frames, "passaggio-1-2-indietro-a-meta.png")
    settle()

    frames = ArrayList()
    ui { journey.next() }; film(20, 5, frames)
    down(piece.center); film(2, 1, frames)
    for (i in 1..24) { move(track(7.5f + i * .25f)); frame(); if (i % 3 == 0) frames += shot() }
    up(); film(30, 5, frames); sheet(frames, "passaggio-1-2-preso-in-volo.png")
  }

  // --- passaggio 2 → 3

  @Test fun `passaggio 2 a 3, avanti, indietro a meta' e anteprima annullata`() {
    show(Step.Sun)
    setHour(16.5f); settle()
    var frames = ArrayList<Bitmap>()
    ui { journey.next() }; film(72, 6, frames); sheet(frames, "passaggio-2-3-avanti.png")
    settle(); ui { journey.go(Step.Sun, null, false) }; settle()

    frames = ArrayList()
    ui { journey.next() }; film(24, 4, frames); ui { journey.commitBack() }; film(48, 5, frames); sheet(frames, "passaggio-2-3-indietro-a-meta.png")
    settle()
    ui { journey.next() }; settle()

    frames = ArrayList()
    val back = compose.activity.onBackPressedDispatcher
    ui { back.dispatchOnBackStarted(BackEventCompat(0f, 400f, 0f, BackEventCompat.EDGE_LEFT)) }; frames += shot()
    for (i in 1..6) { ui { back.dispatchOnBackProgressed(BackEventCompat(i * 20f, 400f, i / 6f, BackEventCompat.EDGE_LEFT)) }; frame(); frames += shot() }
    ui { back.dispatchOnBackCancelled() }; film(36, 6, frames); sheet(frames, "passaggio-3-2-anteprima-annullata.png")
  }

  // --- passo 2

  @Test fun `dodici ore del passo 2`() {
    show(Step.Sun)
    val frames = ArrayList<Bitmap>()
    for (hour in listOf(0f, 2f, 4.5f, 5.5f, 6f, 7f, 9f, 12f, 15f, 18.4f, 20f, 23.97f)) { setHour(hour); settle(); frames += look() }
    sheet(frames.subList(0, 6), "passo2-dodici-ore-a.png", 780); sheet(frames.subList(6, 12), "passo2-dodici-ore-b.png", 780)
  }

  // --- passo 3

  @Test fun `la targa attraversa il confine sotto il dito`() {
    show(Step.Shade)
    val frames = ArrayList<Bitmap>()
    down(piece.center); frames += look()
    for ((i, y) in listOf(250f, 300f, 340f, 365f, 385f, 400f, 415f, 440f, 480f).withIndex()) {
      move(Offset(180f, y)); frames(2)
      // Il vetro legge lo sfondo sotto di se' e gira: gli si da' il tempo, disegnando.
      repeat(8) { frame(); shot().recycle() }; repeat(30) { frame() }
      frames += shot()
    }
    up()
    sheet(frames, "passo3-targa-a-cavallo.png", 640)
  }

  // --- le altre finestre

  private fun both(folder: String) {
    show(Step.Sun); save("$folder/passo2.png")
    setHour(20f); settle(); save("$folder/passo2-notte.png")
    setHour(0f); settle(); save("$folder/passo2-mezzanotte.png")
    ui { journey.go(Step.Shade, null, false) }; settle(); save("$folder/passo3.png")
    action(compose.activity.getString(dev.antigravity.fluidglass.R.string.action_shade)); repeat(60) { frame(); if (it % 6 == 0) shot().recycle() }; settle(); save("$folder/passo3-ombra.png")
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun `tablet sdraiato`() = both("tablet-sdraiato")
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun `tablet in piedi`() = both("tablet-in-piedi")
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun `testo al 200 per cento in inglese`() = both("testo-200-inglese")
  @Test fun `tema scuro`() { settings = EngineSettings(themeMode = ThemeMode.DARK); both("tema-scuro") }
  @Test @Config(sdk = [32]) fun `android 12`() = both("android-12")
  @Test @Config(sdk = [28]) fun `android 9`() = both("android-9")

  // --- il contrasto nel punto peggiore

  private fun lin(v: Int): Double { val c = v / 255.0; return if (c <= .04045) c / 12.92 else Math.pow((c + .055) / 1.055, 2.4) }
  private fun luma(p: Int) = .2126 * lin(p shr 16 and 255) + .7152 * lin(p shr 8 and 255) + .0722 * lin(p and 255)
  private fun contrast(a: Double, b: Double) = (maxOf(a, b) + .05) / (minOf(a, b) + .05)
  private fun diff(a: Int, b: Int) = maxOf(kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)), kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)), kotlin.math.abs((a and 255) - (b and 255)))

  /**
   * Il rapporto piu' basso attorno alle lettere: [with] ha l'inchiostro, [without] la stessa cosa senza. L'inchiostro e' quello pieno (il
   * colore mediano dei punti che cambiano di piu'); il fondo, per ogni punto del tratto, la media 3x3 della foto senza scritte.
   */
  private fun worst(with: Bitmap, without: Bitmap, area: android.graphics.Rect): Pair<Double, Double>? {
    val points = ArrayList<IntArray>(); var top = 0
    for (y in area.top until area.bottom) for (x in area.left until area.right) {
      val d = diff(with.getPixel(x, y), without.getPixel(x, y))
      if (d > 24) { points += intArrayOf(x, y, d); if (d > top) top = d }
    }
    if (points.size < 20) return null
    val full = points.filter { it[2] >= .8 * top }.map { luma(with.getPixel(it[0], it[1])) }.sorted()
    val ink = full[full.size / 2]
    val ratios = points.filter { it[2] >= .5 * top }.map { (x, y) ->
      var sum = 0.0
      for (j in -1..1) for (i in -1..1) sum += luma(without.getPixel((x + i).coerceIn(0, without.width - 1), (y + j).coerceIn(0, without.height - 1)))
      contrast(ink, sum / 9.0)
    }.sorted()
    return ratios.first() to ratios[ratios.size / 100]
  }

  private fun area() = piece.let { android.graphics.Rect(it.left.toInt().coerceAtLeast(0), it.top.toInt().coerceAtLeast(0), it.right.toInt(), it.bottom.toInt()) }

  @Test fun `contrasto di sole e luna sul vetro a dodici ore`() {
    show(Step.Sun)
    val report = StringBuilder(); var lowest = 99.0
    for (hour in listOf(0f, 2f, 4.5f, 5.5f, 6f, 7f, 9f, 12f, 15f, 18.4f, 19.5f, 20f, 23.97f)) {
      val scene = journey.current.scene as SunScene
      ui { scene.icon = true }; setHour(hour); settle()
      val a = look()
      ui { scene.icon = false }; frames(30)
      val b = look()
      val r = worst(a, b, area())
      report.append("ora $hour: minimo ${r?.first?.let { "%.2f".format(it) }}, 1% ${r?.second?.let { "%.2f".format(it) }}\n")
      if (r != null) lowest = minOf(lowest, r.first)
      a.recycle(); b.recycle()
    }
    ui { (journey.current.scene as SunScene).icon = true }
    println(report); Banco.out.mkdirs(); java.io.File(Banco.out, "contrasto-sole.txt").writeText(report.toString())
    org.junit.Assert.assertTrue("simbolo sotto 3:1:\n$report", lowest >= 3.0)
  }

  @Test fun `contrasto della targa a cavallo del confine`() {
    show(Step.Shade)
    val report = StringBuilder(); var lowest = 99.0
    for (y in listOf(199f, 300f, 340f, 365f, 385f, 400f, 415f, 440f, 500f)) {
      val scene = journey.current.scene as ShadeScene
      ui { scene.words = true }; frames(4)
      down(piece.center); move(Offset(180f, y)); frames(20); up()
      repeat(12) { frame(); shot().recycle() }; settle()
      val a = look(); val side = journey.current.guide.isOnDark
      ui { scene.words = false }; frames(30)
      val b = look()
      val r = worst(a, b, area())
      report.append("targa a y=$y (centro ${piece.center}), scritta ${if (side) "chiara" else "scura"}: minimo ${r?.first?.let { "%.2f".format(it) }}, 1% ${r?.second?.let { "%.2f".format(it) }}\n")
      if (r != null) lowest = minOf(lowest, r.first)
      Banco.save(a, "contrasto/targa-${y.toInt()}.png")
      a.recycle(); b.recycle()
    }
    println(report); java.io.File(Banco.out, "contrasto-targa.txt").writeText(report.toString())
    org.junit.Assert.assertTrue("scritta sotto 3:1:\n$report", lowest >= 3.0)
  }
}
