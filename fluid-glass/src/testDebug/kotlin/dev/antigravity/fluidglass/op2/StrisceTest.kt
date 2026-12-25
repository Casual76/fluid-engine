@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.op2

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.steps.s05.DrawScene
import kotlin.math.abs
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le strisce da guardare, con sabbia e vetro veri. Il PC disegna solo i primi due pezzi di vetro: il filo rosa e' la sagoma che l'engine
 * chiede alla scheda grafica, con tutti i pezzi e i ponti. Finiscono nella cartella della proprieta' `fg4.out`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class StrisceTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val p by lazy { Prova(compose) }
  private var glass: VetroSulPc? = null
  private val shots = ArrayList<Bitmap>()

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step) { if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc(); p.show(step, real = true) }

  /** Un fotogramma, col filo della sagoma vera. */
  private fun take(outline: Boolean = true) {
    val b = p.shot()
    if (outline && Build.VERSION.SDK_INT >= 33) {
      val f = p.field(); val row = IntArray(b.width * b.height); b.getPixels(row, 0, b.width, 0, 0, b.width, b.height)
      for (y in 0 until b.height) for (x in 0 until b.width) if (abs(f.at(x + .5f, y + .5f)) < .8f) row[y * b.width + x] = 0xFFFF4FD8.toInt()
      b.setPixels(row, 0, b.width, 0, 0, b.width, b.height)
    }
    shots += b
  }
  private fun strip(name: String) { Banco.strip(shots, "$name.png", 620); shots.forEach { it.recycle() }; shots.clear() }
  private fun still(name: String) { val b = Banco.look(compose.activity.window, compose.mainClock); Banco.save(b, "$name.png"); b.recycle() }
  private fun every(n: Int, of: Int, outline: Boolean = true) = repeat(of) { if (it % n == 0) take(outline); p.frame() }

  private fun split(folder: String) {
    show(Step.Shade); p.ui { p.journey.next() }; every(6, 60); strip("$folder/3-4-arrivo"); p.rest(); still("$folder/4-fermo")
    val from = p.center(1); val to = if (p.stage.landscape) Offset(p.stage.px(p.stage.width / 2f + 260f), p.stage.px(p.stage.height * .45f - 70f)) else Offset(p.stage.px(p.stage.width * .77f), p.stage.px(p.stage.height * .235f))
    p.drag(from, to, 36, lift = false) { if (it % 4 == 0) take() }; p.frames(1); take(); p.frames(3); take(); p.up(); strip("$folder/4-tira"); p.rest(); still("$folder/4-staccata")
    for (i in 1..24) { if (i == 1) { p.touch { down(p.center(1)) }; p.frame() }; p.move(to + (from + Offset(p.stage.px(16f), -p.stage.px(6f)) - to) * (i / 24f)); if (i % 3 == 0) take() }; p.up(); p.frames(8); take(); strip("$folder/4-riattacca"); p.rest()
    // Avanti, a meta' indietro, e di nuovo avanti.
    p.ui { p.journey.next() }; every(5, 20); p.ui { p.journey.commitBack() }; every(6, 24); p.ui { p.journey.next() }; every(6, 24); strip("$folder/4-5-ripensato"); p.rest()
  }

  private fun draw(folder: String) {
    show(Step.Split); p.ui { p.journey.next() }; every(6, 60); strip("$folder/4-5-arrivo"); p.rest(); still("$folder/5-fermo")
    fun at(u: Float) = DrawScene.sample(p.stage, u, 0).let { p.stage.at(it.x, it.y) }
    p.touch { down(at(0f)) }; p.frame(); for (i in 1..48) { p.move(at(i / 48f)); if (i % 6 == 0) take() }; p.up(); p.frames(5); take(); p.frames(8); take(); strip("$folder/5-disegna"); p.rest(); still("$folder/5-disegnato")
  }

  @Test fun gocceTelefono() = split("telefono")
  /** Il ponte da vicino, senza filo rosa: si guardano le strisce sotto il vetro. */
  @Test fun ponteTelefono() {
    show(Step.Split); val from = p.center(1); p.drag(from, from + Offset(56f, -86f), 24, lift = false) { if (it >= 9 && it % 3 == 0) take(outline = false) }; p.up(); strip("telefono/4-ponte")
  }
  @Test fun disegnoTelefono() {
    draw("telefono")
    for (n in 1..5) { val y = 150f + 90f * n; p.drag(Offset(60f + 10f * n, y), Offset(290f - 12f * n, y - 30f), 10); p.frames(3) }
    p.touch { down(Offset(60f, 610f)) }; p.frame()
    for (i in 1..42) { p.move(Offset(60f + 5.6f * i, 610f)); Thread.sleep(4); if (i % 6 == 0) take(outline = false) }; p.up(); p.frames(10); take(outline = false); strip("telefono/5-si-richiude"); p.rest()
    p.ui { p.journey.next() }; every(6, 24); p.ui { p.journey.commitBack() }; every(6, 30); strip("telefono/5-6-ripensato"); p.rest()
  }

  private fun drop(folder: String, rolls: Boolean = true) {
    show(Step.Drop)
    if (rolls) { take(outline = false); every(9, 90, outline = false); strip("$folder/1-rotola") }; p.rest(); still("$folder/1-fermo")
    val from = p.center(); val to = Offset(p.stage.size.width * .32f, p.stage.px(p.stage.sand.titleBaseline - p.stage.sand.titleSize * if (p.stage.landscape) .2f else 1.1f))
    p.drag(from, to, 28) { if (it % 4 == 0) take(outline = false) }; p.rest(); strip("$folder/1-legge")
    p.touch { down(p.center()) }; p.frames(5); take(outline = false); p.up(); every(5, 55, outline = false); strip("$folder/1-2-tocco"); p.rest()
  }

  @Test fun gocciaTelefono() = drop("telefono")
  // Il tablet ha tre volte i pixel, e qui li fa tutti il processore: pochi fotogrammi scelti.
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun tabletSdraiato() {
    show(Step.Drop); p.shot().recycle(); p.frames(30); take(outline = false); p.rest(); take(outline = false); p.go(Step.Split); val from = p.center(1)
    p.drag(from, from + Offset(150f, -60f), 24, lift = false) { if (it == 9 || it == 13 || it == 24) take() }; p.up(); p.rest(); strip("tablet-sdraiato/1-e-4")
    p.ui { p.journey.next() }; p.frames(10); take(); p.rest(); p.click("Disegna una linea"); p.frames(70); take(); p.frames(60); p.rest(); take(); strip("tablet-sdraiato/5")
  }
  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun inPiedi() {
    show(Step.Drop); p.shot().recycle(); p.rest(); still("tablet-in-piedi/1"); p.go(Step.Split); p.click("Stacca una goccia"); p.rest(); still("tablet-in-piedi/4")
    p.ui { p.journey.next() }; p.rest(); p.click("Disegna una linea"); p.frames(120); p.rest(); still("tablet-in-piedi/5")
  }
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun testoGrande() {
    show(Step.Drop); p.shot().recycle(); p.rest(); still("testo-200/1"); p.go(Step.Split); p.click("Pull a drop away"); p.rest(); still("testo-200/4")
    p.ui { p.journey.next() }; p.rest(); p.click("Draw a line"); p.frames(120); p.rest(); still("testo-200/5")
  }
  /** Lo schermo diviso: i tre passi appena arrivati e a gesto fatto, una striscia per finestra. */
  private fun divisa(name: String, window: DpSize, text: Float) {
    p.size = window; p.fontScale = text
    show(Step.Drop); p.shot().recycle(); p.rest(); take(); p.go(Step.Split); take(); repeat(2) { p.click("Stacca una goccia"); p.rest() }; take()
    p.ui { p.journey.next() }; p.rest(); take(); p.click("Disegna una linea"); p.frames(120); p.rest(); take(); strip("finestre-divise/$name")
  }
  @Test fun mezza() = divisa("mezza", DpSize(360.dp, 390.dp), 1f)
  @Test fun mezzaTestoGrande() = divisa("mezza-testo-200", DpSize(360.dp, 390.dp), 2f)
  @Test @Config(qualifiers = "it-w602dp-h753dp-port-mdpi") fun dueTerzi() = divisa("due-terzi", DpSize(602.dp, 753.dp), 1f)
  @Test @Config(qualifiers = "it-w602dp-h753dp-port-mdpi") fun dueTerziTestoGrande() = divisa("due-terzi-testo-200", DpSize(602.dp, 753.dp), 2f)

  @Test @Config(sdk = [32]) fun android12() { drop("android-12"); p.go(Step.Split); vecchio("android-12") }
  @Test @Config(sdk = [28]) fun android9() { show(Step.Split); vecchio("android-9") }

  private fun vecchio(folder: String) {
    val from = p.center(1); p.drag(from, from + Offset(100f, -100f), 24) { if (it % 6 == 0) take() }; p.rest(); strip("$folder/4-tira"); still("$folder/4")
    p.ui { p.journey.next() }; p.rest(); p.click("Disegna una linea"); p.frames(120); p.rest(); still("$folder/5")
  }
}
