package dev.antigravity.fluidglass.unione

import android.graphics.Bitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.op1.Banco
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.op1.MemoriaDiProva
import dev.antigravity.fluidglass.so1.BancoVero
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * L'app unita, da guardare: ogni passo appena arrivato e a gesto fatto, e gli otto passaggi avanti e indietro. Un'app sola che si percorre, non un passo
 * alla volta: quello che stona fra un passo e l'altro si vede solo cosi'. Solo se richiesto, con `-Pfg4Out=<cartella>`.
 *
 * Il PC disegna solo i primi due vetri di un gruppo: nel passo 4 alle altre gocce manca il bordo, nel 7 alla terza.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = Telefono, application = DispositivoDiProva::class, shadows = [MemoriaDiProva::class])
class StrisceTest : BancoVero() {
  @Before fun onlyIfAsked() = assumeTrue(System.getProperty("fg4.out") != null)

  private fun click(name: String) { compose.onNodeWithContentDescription(name).performSemanticsAction(SemanticsActions.OnClick); frame() }

  /** Il gesto di ogni passo, fatto dall'azione del lettore di schermo. */
  private fun gesture(step: Step) = when (step) {
    Step.Sun -> repeat(6) { click("Ora del giorno"); settle() }
    Step.Shade -> click("Porta la targa all’ombra")
    Step.Split -> click("Stacca una goccia")
    Step.Draw -> { click("Disegna una linea"); frames(70) }
    Step.Throw -> { click("Lancia la goccia"); frames(200) }
    Step.Collect -> ui { journey.next() }
    else -> {}
  }

  /** Il percorso da [from] a [until], un'immagine a grandezza vera per ogni momento fermo. */
  private fun steps(folder: String, theme: ThemeMode, from: Step = Step.Drop, until: Step = Step.Engine) {
    settings = EngineSettings(themeMode = theme); show(from); shot().recycle(); frames(110); settle(); if (from == Step.Drop) save("$folder/1-goccia.png")
    for (to in Step.entries.filter { it > from && it <= until }) {
      if (to == Step.Collect) { click("Cratere"); frames(75); shot().let { Banco.save(it, "$folder/7-entrando.png"); it.recycle() }; while (journey.step != to) frame() } else ui { journey.next() }
      settle(); val n = to.ordinal + 1; save("$folder/$n-${to.key}.png")
      if (to == Step.Place || to == Step.Engine) continue
      gesture(to); settle(); frames(20); save("$folder/$n-${to.key}-fatto.png")
    }
  }

  @Test fun telefonoChiaro() = steps("passi/telefono-chiaro", ThemeMode.LIGHT)
  @Test fun telefonoScuro() = steps("passi/telefono-scuro", ThemeMode.DARK)
  // Il tablet ha tre volte i punti: in due meta', che un lotto resti breve.
  @Test @Config(qualifiers = Tablet) fun tabletChiaroPrima() = steps("passi/tablet-chiaro", ThemeMode.LIGHT, until = Step.Draw)
  @Test @Config(qualifiers = Tablet) fun tabletChiaroDopo() = steps("passi/tablet-chiaro", ThemeMode.LIGHT, from = Step.Draw)
  @Test @Config(qualifiers = Tablet) fun tabletScuroPrima() = steps("passi/tablet-scuro", ThemeMode.DARK, until = Step.Draw)
  @Test @Config(qualifiers = Tablet) fun tabletScuroDopo() = steps("passi/tablet-scuro", ThemeMode.DARK, from = Step.Draw)
  @Test @Config(qualifiers = Mezzo) fun mezzoChiaro() = steps("passi/mezzo-chiaro", ThemeMode.LIGHT)
  @Test @Config(qualifiers = Mezzo) fun mezzoScuro() = steps("passi/mezzo-scuro", ThemeMode.DARK)
  @Test @Config(sdk = [32]) fun telefonoAndroid12() = steps("passi/android-12", ThemeMode.LIGHT)

  /** Un passaggio: [go] lo fa partire, poi un fotogramma ogni [every] fino a [length]. */
  private fun passage(name: String, height: Int, length: Int = 66, every: Int = 6, go: () -> Unit) {
    val taken = ArrayList<Bitmap>(); go(); film(length, every, taken); sheet(taken, name, height); settle()
  }

  private fun forward(folder: String, height: Int, every: Int, from: Step = Step.Drop, until: Step = Step.Engine) {
    settings = EngineSettings(); show(from); shot().recycle(); frames(110); settle()
    for (to in Step.entries.filter { it > from && it <= until }) {
      val n = to.ordinal
      if (to == Step.Collect) enter(folder, height, every) else passage("$folder/$n-${n + 1}-avanti.png", height, every = every) { ui { journey.next() } }
      check(journey.step == to); settle()
      if (to != Step.Place && to != Step.Engine) { gesture(to); settle() }
    }
  }

  /** Si entra nel luogo, la luce lo attraversa, e il passo 8 comincia da solo: tre momenti, tre strisce. */
  private fun enter(folder: String, height: Int, every: Int) {
    val taken = ArrayList<Bitmap>(); click("Cratere"); film(66, every, taken); sheet(taken, "$folder/7-8-a-entrata.png", height)
    film(72, every * 2, taken.also { it.clear() }); sheet(taken, "$folder/7-8-b-luce.png", height)
    while (journey.step != Step.Collect) frame()
    film(66, every, taken.also { it.clear() }); sheet(taken, "$folder/7-8-avanti.png", height); settle()
  }
  @Test @Config(qualifiers = TelefonoLeggero) fun entrataTelefono() { settings = EngineSettings(); show(Step.Place); look().recycle(); enter("passaggi/telefono", 780, 6) }

  /** Dalla fine all'inizio, col tasto Indietro. */
  private fun backward(folder: String, height: Int, every: Int) {
    settings = EngineSettings(); show(Step.Engine); look().recycle()
    for (to in Step.entries.dropLast(1).reversed()) {
      val n = to.ordinal + 1; passage("$folder/$n-${n + 1}-indietro.png", height, every = every) { ui { compose.activity.onBackPressedDispatcher.onBackPressed() } }
      check(journey.step == to) { "tornando a $to si e' in ${journey.step}" }
    }
  }

  // A un punto per dp: sono piu' di duecento disegni, e qui li fa il processore.
  @Test @Config(qualifiers = TelefonoLeggero) fun avantiTelefono() = forward("passaggi/telefono", 780, 6)
  @Test @Config(qualifiers = TelefonoLeggero) fun indietroTelefono() = backward("passaggi/telefono", 780, 6)
  @Test @Config(qualifiers = Tablet) fun avantiTabletPrima() = forward("passaggi/tablet", 420, 11, until = Step.Throw)
  @Test @Config(qualifiers = Tablet) fun avantiTabletDopo() = forward("passaggi/tablet", 420, 11, from = Step.Throw)
  @Test @Config(qualifiers = Tablet) fun indietroTablet() = backward("passaggi/tablet", 420, 11)
}

private const val Telefono = "it-w360dp-h780dp-port-xhdpi"
private const val TelefonoLeggero = "it-w360dp-h780dp-port-mdpi"
private const val Tablet = "it-w1205dp-h753dp-land-mdpi"
private const val Mezzo = "it-w360dp-h390dp-xhdpi"
