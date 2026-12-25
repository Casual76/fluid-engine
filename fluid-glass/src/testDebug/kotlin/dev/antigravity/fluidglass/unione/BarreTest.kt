package dev.antigravity.fluidglass.unione

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.view.ViewGroup
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.so1.BancoVero
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'ora e le icone di Android si leggono in ogni passo, anche arrivandoci dal primo: nella prima 4.0.0 restavano per sempre del colore del passo da cui
 * si era partiti. Il fondo si misura **nei pixel** della finestra, dove stanno l'ora, le icone di destra e la barra in basso; il colore delle icone e'
 * quello che la finestra ha chiesto ad Android, coi toni di Android: bianco, o nero al 60%.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h780dp-port-mdpi", application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class BarreTest : BancoVero() {
  private class Spot(val name: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
  private val wrong = ArrayList<String>()
  private var least = 99.0

  /** Le barre di un telefono coi tre tasti: 24 dp in alto, 48 in basso. Coi gesti la maniglia prende da sola il colore che ci vuole: non si prova. */
  private fun open(step: Step) { show(step); bars() }
  /** Robolectric le rimette a zero quando la finestra le richiede: si guarda ogni volta. */
  private fun bars() {
    if (journey.stage.insets.bottom != 48) {
      val bars = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 24, 0, 0)).setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 48)).build()
      ui { ViewCompat.dispatchApplyWindowInsets(compose.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0), bars) }; settle()
    }
    assertEquals("le barre della prova", 24 to 48, journey.stage.insets.let { it.top to it.bottom })
  }

  /** A un punto per dp: l'ora, le icone di destra, i tre tasti. */
  private fun spots(b: Bitmap) = listOf(Spot("ora", 28, 4, 58, 20), Spot("icone", b.width - 58, 4, b.width - 28, 20)) +
    listOf("indietro" to 1, "home" to 2, "recenti" to 3).map { (name, k) -> (b.width * k / 4).let { Spot(name, it - 12, b.height - 36, it + 12, b.height - 12) } }

  private fun linear(v: Double): Double = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
  private fun light(r: Double, g: Double, b: Double) = .2126 * linear(r) + .7152 * linear(g) + .0722 * linear(b)

  /** I contrasti delle icone sui quadretti di sei punti di [spot], dal peggiore. */
  private fun contrasts(b: Bitmap, spot: Spot, lightIcons: Boolean): List<Double> {
    val out = ArrayList<Double>()
    for (y in spot.top..spot.bottom - 6 step 5) for (x in spot.left..spot.right - 6 step 6) {
      var r = 0.0; var g = 0.0; var c = 0.0
      for (j in 0 until 6) for (i in 0 until 6) b.getPixel(x + i, y + j).let { r += Color.red(it); g += Color.green(it); c += Color.blue(it) }
      r /= 36 * 255; g /= 36 * 255; c /= 36 * 255; val under = light(r, g, c)
      out += if (lightIcons) 1.05 / (under + .05) else (under + .05) / (light(r * .4, g * .4, c * .4) + .05)
    }
    return out.sorted()
  }

  private fun lightIcons(spot: Spot) = WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView).let { !(if (spot.top < 100) it.isAppearanceLightStatusBars else it.isAppearanceLightNavigationBars) }

  /** Fermi: ogni quadretto a 3:1. */
  private fun check(where: String) {
    bars(); val b = shot()
    for (spot in spots(b)) {
      val worst = contrasts(b, spot, lightIcons(spot)).first(); least = minOf(least, worst)
      if (worst < 3.0) wrong += "$where, ${spot.name}: %.1f".format(worst)
    }
    // Da guardare, con `-Pfg4Out=<cartella>`: la sfumatura sotto i tre tasti.
    if (journey.step == Step.Engine && System.getProperty("fg4.out") != null) Banco.save(b, "barre/${b.width}-${settings.themeMode.name.lowercase()}-${where.replace(' ', '-')}.png")
    b.recycle()
  }
  private fun verdict(name: String) { println("BARRE $name: contrasto minimo %.1f, sbagliate ${wrong.size}".format(least)); assertEquals("", wrong.joinToString("\n")) }

  private fun click(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick); frame() }
  private fun turn(name: String, hour: Float) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.SetProgress) { it(hour) }; settle() }

  /** Dal primo passo alla fine, senza mai ripartire: a ogni passo arrivato, a gesto fatto, e alle ore che cambiano la sabbia. */
  private fun walk(name: String, theme: ThemeMode) {
    settings = EngineSettings(themeMode = theme); open(Step.Drop); check("passo 1")
    for (to in Step.entries.drop(1)) {
      if (to == Step.Collect) { click("Cratere"); frames(75); check("luogo aperto"); while (journey.step != to) frame() } else ui { journey.next() }
      settle(); check("passo ${to.ordinal + 1}")
      when (to) {
        Step.Sun -> for (hour in listOf(0f, 5f, 6f, 7f, 9f, 12f, 16f, 18f, 19f, 20f, 21f)) { turn("Ora del giorno", hour); check("passo 2 alle $hour") }
        Step.Shade -> { click("Porta la targa all’ombra"); settle(); check("passo 3 fatto") }
        Step.Split -> { click("Stacca una goccia"); settle(); check("passo 4 fatto") }
        Step.Draw -> { click("Disegna una linea"); frames(70); settle(); check("passo 5 fatto") }
        Step.Throw -> { click("Lancia la goccia"); frames(200); settle(); check("passo 6 fatto") }
        Step.Collect -> { ui { journey.next() }; settle(); check("passo 8 fatto"); for (hour in listOf(2f, 7f, 12f, 17.4f, 20f)) { turn("Ora del luogo", hour); frames(90); check("passo 8 alle $hour") } }
        else -> {}
      }
    }
    // La fine scorre sotto le barre, fino in fondo: scheda, testi e pannelli ci passano tutti.
    val end = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).fetchSemanticsNodes().first().config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
    var y = 0f
    while (y < end) { y = minOf(y + 97f, end); ui { journey.input.scroll = y }; frames(4); check("fine scorsa di ${y.toInt()}") }
    println("BARRE $name: la fine scorre di ${end.toInt()} dp")
    verdict(name)
  }

  @Test fun `percorrendo l'app dall'inizio alla fine le icone si leggono in ogni passo`() = walk("telefono chiaro", ThemeMode.LIGHT)
  @Test fun `anche in tema scuro`() = walk("telefono scuro", ThemeMode.DARK)
  @Test @Config(qualifiers = "it-w1205dp-h753dp-land-mdpi") fun `e sul tablet sdraiato`() = walk("tablet", ThemeMode.LIGHT)
  // Senza shader la sabbia e' un'immagine e il velo dei luoghi lo mette Compose.
  @Test @Config(sdk = [32]) fun `e su Android 12`() = walk("Android 12", ThemeMode.LIGHT)

  // --- mentre si passa

  private var late = HashMap<String, Int>()

  /**
   * Una fotografia ogni tre fotogrammi: l'ora e la barra in basso non stanno mai a lungo dalla parte sbagliata. Un punto e' sbagliato se meno di meta'
   * dei suoi quadretti si legge; due fotografie di fila sono il bordo mosso del fronte, tre sono un ritardo. Le icone di destra possono avere sotto un
   * altro colore dell'ora mentre il fronte passa: li' non c'e' una scelta giusta per tutte. In basso conta il tasto di mezzo, per lo stesso motivo.
   */
  private fun film(name: String, until: () -> Boolean) {
    late.clear(); var n = 0
    while (!until()) {
      frame(); if (n++ % 3 != 0) continue
      val b = shot()
      for (spot in spots(b).filter { it.name == "ora" || it.name == "home" }) {
        val all = contrasts(b, spot, lightIcons(spot)); val run = if (all.count { it >= 3.0 } * 2 < all.size) (late[spot.name] ?: 0) + 1 else 0
        late[spot.name] = run; if (run == 3) wrong += "$name, ${spot.name}: sbagliata al fotogramma $n"
      }
      b.recycle(); check(n < 700) { "$name non finisce" }
    }
  }
  private fun crossed(to: Step) = { journey.step == to && journey.passage == null }

  @Test fun `andando avanti cambiano quando il colore ci passa sotto`() {
    open(Step.Drop)
    for (to in Step.entries.drop(1)) {
      val name = "${to.ordinal} → ${to.ordinal + 1}"
      if (to == Step.Collect) { click("Cratere"); film(name, crossed(to)); ui { journey.next() }; film("raccogliendo") { journey.guide.isResting && journey.current.isDone } } else { ui { journey.next() }; film(name, crossed(to)) }
      settle()
    }
    verdict("avanti")
  }

  @Test fun `e tornando indietro`() {
    open(Step.Engine)
    for (to in Step.entries.dropLast(1).reversed()) { ui { compose.activity.onBackPressedDispatcher.onBackPressed() }; frame(); film("${to.ordinal + 2} → ${to.ordinal + 1}", crossed(to)); settle() }
    verdict("indietro")
  }

  // --- Android che ci mette le mani

  @Test fun `girando il telefono o cambiando tema al sistema tornano le nostre`() {
    open(Step.Split); check("passo 4"); val clock = Spot("ora", 28, 4, 58, 20)
    // `enableEdgeToEdge` ascolta la configurazione della finestra, e a ogni cambio rifa' tutto da capo: qui lo si rifa' a mano, nello stesso momento.
    // Andava anche prima: e' una guardia, perche' adesso l'effetto riparte solo se cambia una delle sue chiavi.
    for (night in listOf(Configuration.UI_MODE_NIGHT_YES, Configuration.UI_MODE_NIGHT_NO)) {
      val next = Configuration(compose.activity.resources.configuration).apply { uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night }
      ui { compose.activity.window.decorView.dispatchConfigurationChanged(next); compose.activity.enableEdgeToEdge() }
      assertEquals("Android ha messo le sue, scure: se no la prova non prova niente", false, lightIcons(clock))
      frames(4); check("tema di sistema $night")
    }
    verdict("configurazione")
  }
}
