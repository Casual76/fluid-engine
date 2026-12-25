package dev.antigravity.fluidglass.so1

import android.graphics.Rect
import androidx.compose.ui.geometry.Offset
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.steps.s02.SunScene
import dev.antigravity.fluidglass.steps.s03.ShadeScene
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Il contrasto nel punto peggiore di quello che SO1 mette sul vetro, con sabbia e vetro veri: il simbolo del sole a ore diverse (3:1, e' un
 * simbolo) e la scritta della targa a cavallo del confine (3:1, e' grande; il piano chiede 4,5:1 e il numero si legge nel rapporto). Ogni riga
 * va in un file appena misurata.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class ContrastoTest : BancoVero() {

  private fun area() = piece.let { Rect(it.left.toInt().coerceAtLeast(0), it.top.toInt().coerceAtLeast(0), it.right.toInt(), it.bottom.toInt()) }

  /** Solo dove sta il simbolo (largo 0,92 raggi, al centro della goccia): il bordo e il filo della pista non sono «attorno alle lettere». */
  private fun symbolArea() = piece.let {
    val half = journey.stage.sand.sunRadius * journey.stage.unit * .55f
    Rect((it.center.x - half).toInt(), (it.center.y - half).toInt(), (it.center.x + half).toInt() + 1, (it.center.y + half).toInt() + 1)
  }
  private val report = StringBuilder()
  private var lowest = 99.0

  private fun note(file: String, what: String, ratio: Pair<Double, Double>?) {
    report.append("$what: minimo ${ratio?.first?.let { "%.2f".format(it) }}, 1% ${ratio?.second?.let { "%.2f".format(it) }}\n")
    if (ratio != null) lowest = minOf(lowest, ratio.first) else lowest = 0.0
    Banco.out.mkdirs(); File(Banco.out, file).writeText(report.toString())
  }

  @Test fun `contrasto di sole e luna sul vetro`() {
    show(Step.Sun)
    for (hour in listOf(0f, 4.5f, 5.5f, 6f, 7f, 12f, 18.4f, 19.5f)) {
      val scene = journey.current.scene as SunScene
      // Fermo da un pezzo: la coda della molla sposta la goccia di meno di un punto, e il bordo lucido cambierebbe fra le due foto.
      ui { scene.icon = true }; setHour(hour); settle(); frames(90)
      val a = shot()
      ui { scene.icon = false }; frames(8)
      val b = shot()
      note("contrasto-sole.txt", "ora $hour", worstContrast(a, b, symbolArea()))
      Banco.save(a, "contrasto/sole-$hour.png"); Banco.save(b, "contrasto/sole-$hour-senza.png")
      a.recycle(); b.recycle()
    }
    println(report)
    assertTrue("simbolo sotto 3:1:\n$report", lowest >= 3.0)
  }

  /** La targa portata col dito a [y] e lasciata: la foto con la scritta e senza, nello stesso stato. */
  private fun plate(file: String, y: Float) {
    val scene = journey.current.scene as ShadeScene
    ui { scene.words = true }; frames(4)
    down(piece.center); move(Offset(180f, y)); frames(20); up()
    watch(70, 8); settle(); wake()
    val a = shot(); val light = journey.current.guide.isOnDark
    ui { scene.words = false }; frames(8)
    val b = shot()
    note(file, "targa a y=${y.toInt()} (${ShadeScene.inShade(journey.stage, piece.center).let { if (it) "centro in ombra" else "centro al sole" }}), scritta ${if (light) "chiara" else "scura"}", worstContrast(a, b, area()))
    Banco.save(a, "contrasto/${file.removeSuffix(".txt")}-${y.toInt()}.png")
    a.recycle(); b.recycle()
  }

  @Test fun `contrasto della targa a cavallo del confine`() {
    show(Step.Shade)
    for (y in listOf(199f, 340f, 385f, 400f, 415f, 500f)) plate("contrasto-targa.txt", y)
    println(report)
    assertTrue("scritta sotto 3:1:\n$report", lowest >= 3.0)
  }

  @Test fun `contrasto della targa in tema scuro, al sole e all'ombra`() {
    settings = EngineSettings(themeMode = ThemeMode.DARK)
    show(Step.Shade)
    for (y in listOf(199f, 500f)) plate("contrasto-targa-scuro.txt", y)
    println(report)
    assertTrue("scritta sotto 3:1:\n$report", lowest >= 3.0)
  }
}
