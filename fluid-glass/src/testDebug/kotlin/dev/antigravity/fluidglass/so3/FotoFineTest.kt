@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidglass.so3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.control.clockText
import dev.antigravity.fluidglass.engine.FrameSample
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.op1.VetroSulPc
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le immagini della fine, con sabbia e vetro veri (shader sul PC, o le immagini di Android 12). La pagina intera si compone scorrendo: ogni
 * scatto successivo aggiunge quello che sta sotto la barra di stato e i tasti fissi. Non dicono di si' o di no: si guardano. Finiscono nella
 * cartella della proprieta' `fg4.out`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class FotoFineTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val fine by lazy { Fine(compose) }
  private var glass: VetroSulPc? = null

  @After fun stop() { glass?.close(); FluidGlassDiagnostics.resetForTesting() }

  private fun show(step: Step = Step.Engine, hour: Float? = null) {
    if (Build.VERSION.SDK_INT >= 33) glass = VetroSulPc()
    fine.world = {
      val context = LocalContext.current; val density = LocalDensity.current
      remember { SandWorld(density.density, Stage.largeText(density.fontScale), context.assets) { null } }
    }
    fine.show(step, hour = hour)
  }

  private fun look(): Bitmap = Banco.look(compose.activity.window, compose.mainClock)
  private fun save(name: String, bitmap: Bitmap = look()) { Banco.save(bitmap, name); bitmap.recycle() }

  /** La pagina intera in una colonna: scatti a scorrimenti successivi, cuciti dove non c'e' niente di fisso. */
  private fun whole(name: String) {
    val window = compose.activity.window.decorView
    val h = window.height; val max = fine.scrollMax.roundToInt()
    val cut = fine.stage.px(120f).roundToInt()
    val sheet = Bitmap.createBitmap(window.width, h + max, Bitmap.Config.ARGB_8888); val canvas = Canvas(sheet)
    var at = 0
    while (true) {
      fine.scrollTo(at.toFloat()); val shot = look()
      if (at == 0) canvas.drawBitmap(shot, 0f, 0f, null)
      else canvas.drawBitmap(shot, Rect(0, cut, window.width, h), Rect(0, at + cut, window.width, at + h), null)
      shot.recycle()
      if (at >= max) break
      at = minOf(max, at + h - cut - fine.stage.px(20f).roundToInt())
    }
    Banco.save(sheet, name); sheet.recycle()
    fine.scrollTo(0f)
  }

  private fun shoot(times: List<Float>) {
    for (hour in times) {
      fine.ui { fine.journey.story.hour = hour }; fine.frames(3)
      fine.click(if (compose.activity.resources.configuration.locales[0].language == "it") "Scatta la foto" else "Take the photo")
      val clock = clockText(hour)
      fine.await("foto delle $clock") { fine.nodes().any { n -> n.config.toString().contains("Foto delle $clock") || n.config.toString().contains("Photo at $clock") } }
      fine.frames(40)
    }
    fine.ui { fine.journey.story.hour = 17.4f }; fine.frames(3)
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-xhdpi") fun telefono() {
    show(hour = 17.4f)
    shoot(listOf(7f, 12f))
    save("telefono/fine.png"); whole("telefono/fine-intera.png")
    fine.click("Installa", exact = true); whole("telefono/installa.png")
    fine.click("Elenco", exact = true); fine.click("Controlli,"); whole("telefono/elenco.png")
    fine.frames = List(220) { FrameSample(3_800_000L + (it % 17) * 180_000L, 8_333_333L) } + List(6) { FrameSample(9_400_000L, 8_333_333L) }
    fine.click("Misura", exact = true); fine.click("Misura", exact = true, last = true); fine.await("misura") { fine.has("Fotogramma tipico") }
    whole("telefono/misura.png")
    fine.click("Codice", exact = true); fine.click("import…"); whole("telefono/codice-import.png")
    fine.scrollTo(fine.scrollMax / 2f); save("telefono/scorsa-a-meta.png")
    fine.scrollTo(0f)
    fine.click("Aspetto, licenze e aggiornamenti"); fine.await("foglio") { fine.has("Chiaro") }; fine.frames(60); save("telefono/aspetto.png")
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-night-xhdpi") fun telefonoScuro() {
    fine.settings = EngineSettings(themeMode = ThemeMode.DARK)
    show()
    shoot(listOf(7f))
    whole("telefono-scuro/fine-intera.png")
    fine.click("Aspetto, licenze e aggiornamenti"); fine.await("foglio") { fine.has("Chiaro") }; fine.frames(60); save("telefono-scuro/aspetto.png")
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun tabletSdraiato() {
    show()
    shoot(listOf(7f, 12f))
    save("tablet-sdraiato/fine.png")
    fine.click("Elenco", exact = true); save("tablet-sdraiato/elenco.png")
    fine.click("Installa", exact = true); save("tablet-sdraiato/installa.png")
  }

  @Test @Config(qualifiers = "it-w753dp-h1205dp-port-mdpi") fun tabletInPiedi() {
    show()
    shoot(listOf(7f, 12f, 21f))
    whole("tablet-in-piedi/fine-intera.png")
  }

  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi", fontScale = 2f) fun testoGrande() {
    show()
    shoot(listOf(7f))
    whole("testo-200-inglese/fine-intera.png")
    fine.scrollTo(0f); fine.click("List", exact = true); fine.click("Controls,"); whole("testo-200-inglese/elenco.png")
    fine.click("Appearance, licenses and updates"); fine.await("sheet") { fine.has("Light") }; fine.frames(60); save("testo-200-inglese/aspetto.png")
  }

  @Test @Config(sdk = [32], qualifiers = "it-w360dp-h780dp-port-xhdpi") fun android12() {
    show()
    shoot(listOf(7f, 12f))
    whole("android-12/fine-intera.png")
  }

  @Test @Config(sdk = [28], qualifiers = "it-w360dp-h780dp-port-mdpi") fun android9() { show(); save("android-9/fine.png") }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun contrastoAlto() {
    fine.settings = EngineSettings(highContrast = true); show(); save("contrasto-alto/fine.png"); whole("contrasto-alto/fine-intera.png")
  }

  @Test @Config(qualifiers = "it-w360dp-h780dp-port-mdpi") fun menoTrasparenza() {
    fine.solid = true; show(); save("riduci-trasparenza/fine.png"); whole("riduci-trasparenza/fine-intera.png")
  }

  /** Mezzo telefono in alto: la finestra piu' stretta per cui la fine deve reggere. */
  @Test @Config(qualifiers = "it-w360dp-h390dp-mdpi") fun mezzoTelefono() { show(); save("mezzo-telefono/fine.png"); whole("mezzo-telefono/fine-intera.png") }

  /** Dal passo 8 alla fine: la goccia diventa la scheda, il comando ci si posa sopra. */
  @Test @Config(qualifiers = "it-w360dp-h780dp-port-xhdpi") fun passaggioDalPasso8() {
    show(Step.Collect)
    fine.ui { fine.journey.next() }; fine.settle(Step.Collect)
    save("passaggio/passo-8.png")
    fine.ui { fine.journey.next() }
    val frames = ArrayList<Bitmap>()
    for (i in 0..56) { fine.frame(); if (i % 6 == 0) frames += Banco.shot(compose.activity.window) }
    Banco.strip(frames, "passaggio/8-fine.png", 900); frames.forEach { it.recycle() }
    fine.settle(Step.Engine); save("passaggio/fine-arrivata.png")
  }

  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun passaggioDalPasso8Tablet() {
    show(Step.Collect)
    fine.ui { fine.journey.next() }; fine.settle(Step.Collect)
    fine.ui { fine.journey.next() }
    val frames = ArrayList<Bitmap>()
    for (i in 0..56) { fine.frame(); if (i % 8 == 0) frames += Banco.shot(compose.activity.window) }
    Banco.strip(frames, "passaggio/8-fine-tablet.png", 500); frames.forEach { it.recycle() }
    fine.settle(Step.Engine); save("passaggio/fine-arrivata-tablet.png")
  }
}
