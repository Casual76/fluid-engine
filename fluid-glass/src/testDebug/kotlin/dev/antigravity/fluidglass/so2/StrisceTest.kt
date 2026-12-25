@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so2

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidglass.JourneyApp
import dev.antigravity.fluidglass.contract.InviteGesture
import dev.antigravity.fluidglass.contract.RegiaStart
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.Journey
import dev.antigravity.fluidglass.invite.Invite
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.prefs.JourneyPrefs
import dev.antigravity.fluidglass.world.SandWorld
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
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
 * Le strisce da guardare: lanci, urti, ripresa al volo, passaggi 5>6 e 6>7, l'invito in ogni passo. Sabbia e vetro veri. Skia sul PC disegna
 * solo i primi pezzi di un vetro a piu' pezzi: quelli che mancano sono segnati con un **tratteggio bianco**, che nell'app non c'e'.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class StrisceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private lateinit var journey: Journey
  private var glass: VetroSulPc? = null
  private var overlay by mutableStateOf<InviteGesture?>(null)
  private val out = File(Banco.out, "so2")

  /** Come le foto di `FotoTest`: costano piu' di venti minuti, si fanno solo con `-Pfg4Out=<cartella>`. */
  @Before fun asked() = assumeTrue("strisce non chieste", System.getProperty("fg4.out") != null)
  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(), systemBars = false) {
        val context = LocalContext.current; val density = LocalDensity.current
        val world = remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
        Box(Modifier.fillMaxSize()) {
          JourneyApp(remember { JourneyPrefs(context) }, world, RegiaStart(step), watch = { journey = it })
          overlay?.let { Invite(it, 0, false) }
        }
      }
    }
    settle(step)
  }

  private fun frame() = Banco.frame(compose.mainClock)
  private fun frames(n: Int) = repeat(n) { frame() }
  private fun settle(at: Step) {
    val stop = System.nanoTime() + 90_000_000_000L
    do { frame(); Thread.sleep(2); check(System.nanoTime() < stop) { "non si ferma" } } while (!::journey.isInitialized || journey.step != at || journey.toPrepare != null || journey.passage != null || !journey.guide.isResting)
    frames(30)
  }
  /** La goccia ha smesso: la scena torna a offrire l'invito (`guide.isResting` puo' essere vero anche in volo). */
  private fun still() {
    var n = 0; var busy = true
    do { frame(); check(n++ < 900); compose.runOnUiThread { busy = journey.current.scene.invite(journey.current) == null } } while (busy)
    frames(3)
  }

  private fun head() = journey.guide.pieces.first().frame.center

  /** La foto di adesso, coi pezzi che Skia non disegna segnati. */
  private fun photo(): Bitmap {
    val shot = Banco.shot(compose.activity.window)
    val drawn = glass?.pieces ?: 8
    val hidden = journey.guide.pieces.drop(drawn)
    if (hidden.isEmpty()) return shot
    val b = shot.copy(Bitmap.Config.ARGB_8888, true)
    val c = Canvas(b); val s = journey.stage.density.density
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * s; color = 0xD0FFFFFF.toInt(); pathEffect = DashPathEffect(floatArrayOf(4f * s, 3f * s), 0f) }
    hidden.forEach { c.drawOval(RectF(it.frame.left, it.frame.top, it.frame.right, it.frame.bottom), p) }
    shot.recycle()
    return b
  }

  private fun sheet(rows: List<List<Bitmap>>, name: String, height: Int = 390) {
    val gap = 6; val w = rows.first().first().width * height / rows.first().first().height
    val columns = rows.maxOf { it.size }
    val image = Bitmap.createBitmap(columns * (w + gap) - gap, rows.size * (height + gap) - gap, Bitmap.Config.ARGB_8888)
    val c = Canvas(image); val p = Paint(Paint.FILTER_BITMAP_FLAG); c.drawColor(0xFF808080.toInt())
    rows.forEachIndexed { r, row -> row.forEachIndexed { i, b -> c.drawBitmap(b, null, android.graphics.Rect(i * (w + gap), r * (height + gap), i * (w + gap) + w, r * (height + gap) + height), p) } }
    Banco.save(image, "so2/$name"); image.recycle(); rows.forEach { row -> row.forEach { it.recycle() } }
  }

  /** Le foto ai fotogrammi dati, contando da adesso. */
  private fun film(vararg at: Int): List<Bitmap> {
    val frames = ArrayList<Bitmap>(); var now = 0
    for (t in at) { frames(t - now); now = t; frames += photo() }
    return frames
  }

  private fun flick(by: Offset, ms: Long = 96, from: Offset = head()) {
    compose.onRoot().performTouchInput { down(from); for (i in 1..8) moveTo(from + by * (i / 8f), delayMillis = ms / 8); up() }
  }

  /** La goccia torna al centro, senza lanciarla. */
  private fun center() {
    compose.runOnUiThread { journey.go(Step.Draw, null, false) }; settle(Step.Draw)
    compose.runOnUiThread { journey.go(Step.Throw, null, false) }; settle(Step.Throw)
  }

  private fun dp(x: Float, y: Float) = Offset(x, y) * journey.stage.density.density

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun dieciLanci() {
    show(Step.Throw)
    val rows = ArrayList<List<Bitmap>>()
    listOf(dp(150f, -200f), dp(-160f, 40f), dp(20f, 220f), dp(170f, 30f), dp(-120f, -190f), dp(0f, -240f), dp(-170f, 160f), dp(160f, 170f), dp(-60f, 230f), dp(120f, -90f)).forEachIndexed { i, way ->
      flick(way, ms = if (i % 3 == 0) 64 else 96)
      rows += film(3, 12, 30, 80)
      still()
    }
    sheet(rows, "dieci-lanci.png")
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun urtiSuiQuattroLati() {
    show(Step.Throw)
    val rows = ArrayList<List<Bitmap>>()
    for (way in listOf(dp(170f, 0f), dp(-170f, 0f), dp(0f, -200f), dp(0f, 150f))) {
      center()
      flick(way, ms = 56)
      rows += film(2, 5, 8, 14, 26)
    }
    sheet(rows, "urti-quattro-lati.png", 520)
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun ripresaAlVolo() {
    show(Step.Throw)
    flick(dp(160f, -120f), ms = 72)
    val rows = ArrayList<List<Bitmap>>()
    rows += film(3, 8, 14)
    val grab = head() + dp(25f, 15f)
    compose.onRoot().performTouchInput { down(grab) }
    rows += film(1, 6, 20)
    val drag = ArrayList<Bitmap>()
    for (i in 1..3) { compose.onRoot().performTouchInput { moveTo(grab + (dp(90f, 480f) - grab) * (i / 3f), delayMillis = 60) }; frames(4); drag += photo() }
    rows += drag
    compose.onRoot().performTouchInput { for (i in 1..6) moveTo(dp(90f, 480f) + dp(30f, -55f) * i.toFloat(), delayMillis = 12); up() }
    rows += film(4, 14, 40)
    sheet(rows, "ripresa-al-volo.png", 520)
  }

  private fun passage(to: Step, name: String) {
    val frames = ArrayList<Bitmap>()
    repeat(56) { i -> frame(); if (i % 11 == 0) frames += photo() }
    settle(to); frames += photo()
    sheet(listOf(frames), name, 520)
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun passaggi56e67() {
    show(Step.Draw)
    compose.runOnUiThread { journey.next() }
    passage(Step.Throw, "passaggio-5-6.png")
    flick(dp(150f, -200f)); still()
    compose.runOnUiThread { journey.next() }
    passage(Step.Place, "passaggio-6-7-dopo-il-lancio.png")
    compose.runOnUiThread { journey.go(Step.Throw, null, false) }; settle(Step.Throw)
    flick(dp(170f, 0f), ms = 48); frames(6)
    compose.runOnUiThread { journey.next() }
    passage(Step.Place, "passaggio-6-7-in-volo.png")
  }

  /** Il momento da copertina, grande, da mettere accanto a `6-lancia.jpg` della pagina. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-xhdpi") fun copertina() {
    show(Step.Throw)
    flick(dp(120f, -230f), ms = 72)
    film(9, 26).forEachIndexed { i, b -> Banco.save(b, "so2/copertina-${i + 1}.png"); b.recycle() }
  }

  // --- il lancio e l'invito sulle altre finestre

  private fun others(name: String) {
    show(Step.Throw)
    val rows = ArrayList<List<Bitmap>>()
    rows += run { compose.mainClock.advanceTimeBy(2200); film(10, 56, 84) }
    flick(dp(150f, -200f))
    rows += film(4, 20, 60)
    still()
    rows += film(1, 45)
    sheet(rows, "$name.png", if (journey.stage.landscape) 360 else 520)
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun tabletSdraiato() = others("tablet-sdraiato")
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun tabletInPiedi() = others("tablet-in-piedi")
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun testoGrande() = others("testo-200")
  @Test @Config(sdk = [32], qualifiers = "it-w360dp-h780dp-port-mdpi") fun android12() = others("android-12")

  /** L'invito su ogni passo, coi gesti della pagina (`gesti()` in `app.js`): gli altri passi li scrivera' chi li possiede. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun invitoInOgniPasso() {
    show(Step.Drop)
    val rows = ArrayList<List<Bitmap>>()
    for (step in Step.entries.dropLast(1)) {
      if (step != Step.Drop) {
        compose.runOnUiThread { journey.go(step, null, false) }
        if (step == Step.Collect) compose.runOnUiThread { journey.story.place = "cratere" }
        settle(step)
      }
      // Il passo 6 ha il suo, vero: gli altri ricevono quello della pagina, sopra l'app.
      if (step != Step.Throw) overlay = gestureOf(step)
      frame()
      compose.mainClock.advanceTimeBy(2200)
      rows += film(14, 56, 80)
      overlay = null
      frame()
    }
    sheet(rows, "invito-in-ogni-passo.png", 520)
  }

  private fun gestureOf(step: Step): InviteGesture {
    val stage = journey.stage; val w = stage.size.width.toFloat(); val h = stage.size.height.toFloat(); val cx = w / 2f
    fun piece(i: Int) = journey.guide.pieces[i.coerceAtMost(journey.guide.pieces.lastIndex)].frame.center
    fun straight(from: Offset, to: Offset, accompanies: Boolean = true) = InviteGesture(accompanies) { from + (to - from) * it }
    return when (step) {
      Step.Drop -> straight(piece(0), piece(0))
      Step.Sun -> {
        val sand = stage.sand; val a0 = sand.sunAngle(7.5f)
        InviteGesture(accompanies = false) { u -> val a = a0 + u * 3.55f; stage.at(sand.orbitX + cos(a) * sand.orbitA, sand.orbitY + sin(a) * sand.orbitB) }
      }
      Step.Shade -> straight(piece(0), Offset(cx + 8f, h * .66f))
      Step.Split -> straight(piece(1), Offset(cx + w * .27f, h * .235f))
      Step.Draw -> InviteGesture(accompanies = false) { u ->
        Offset(w * .24f + u * w * .54f, h * .50f - sin(u * PI.toFloat() * 1.95f) * h * .155f - u * h * .055f)
      }
      Step.Place -> straight(piece(1), piece(1))
      Step.Collect -> straight(Offset(cx, 106f), Offset(cx + 4f, h * .74f))
      else -> straight(piece(0), piece(0))
    }
  }
}
