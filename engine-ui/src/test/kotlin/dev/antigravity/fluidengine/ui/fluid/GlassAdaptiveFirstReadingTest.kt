package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassRecipe
import dev.antigravity.fluidengine.ui.glass.field.glassRecipe
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M4 · B2 (diagnosi `sessioni/movimento/ombre-pop`, scelta del 28/11: «l'ombra sul testo sempre in dissolvenza, 300 ms,
 * anche alla prima lettura; nel movimento resta quella di partenza e si aggiorna dolce all'arrivo»).
 *
 * Fino a R8 la **prima** lettura della sonda faceva scattare tutti gli inseguitori al valore letto, trama compresa. La
 * trama serve solo all'ombra sul testo (×4,9, tetto 0,45 sulla somma delle alfa): un vetro che compare sopra testo o una
 * foto passava dall'ombra di serie a quella sul testo **in un fotogramma**, 100–300 ms dopo essere comparso. Adesso
 * l'ombra sul testo entra in [GlassLiquidAdaptiveMillis] anche alla prima lettura, in chiaro e in scuro (dove il tetto
 * la ferma prima: la dissolvenza va sull'effetto, non sulla trama); luminanza, colore e lato decidono subito come prima.
 * Le prove leggono l'ombra della ricetta, non i campi dello stato.
 */
class GlassAdaptiveFirstReadingTest {

  private val frameMillis = 8L

  private fun stats(l: Float) = GlassBackdropStats(l, 0.02f, 0.4f, l, l, l, 1f)

  private fun reading(l: Float, texture: Float) = GlassAdaptiveTarget(
    dark = l < 0.45f, luminance = l, smoothedLuminance = l, texture = texture, color = Color(l, l, l), measured = true,
  )

  /** La capsula di serie (`fluidGlass()`), con ciò che lo stato dice adesso. */
  private fun capsule(material: GlassAdaptiveMaterial?, dark: Boolean): GlassRecipe = glassRecipe(
    role = GlassRole.Floating, widthDp = 156f, heightDp = 56f, darkSide = dark, adaptive = material,
  )

  private fun GlassRecipe.shadowTotal() = (shadowContactAlpha + shadowAmbientAlpha) * shadowColor.alpha

  private class Sample(val t: Long, val measured: Boolean, val luminance: Float, val texture: Float, val recipe: GlassRecipe) {
    val shadow: Float get() = (recipe.shadowContactAlpha + recipe.shadowAmbientAlpha) * recipe.shadowColor.alpha
  }

  private fun frames(untilMillis: Long, onFrame: (Long) -> Unit, block: suspend CoroutineScope.() -> Unit) {
    val clock = BroadcastFrameClock()
    runBlocking(clock) {
      var t = 0L
      val job: Job = launch { block() }
      while (t <= untilMillis) {
        repeat(3) { yield() }
        clock.sendFrame((10_000L + t) * 1_000_000L)
        repeat(3) { yield() }
        onFrame(t)
        t += frameMillis
      }
      job.cancel()
    }
  }

  /** Lo stato segue le letture come in `rememberGlassAdaptiveState`: una nuova cancella l'inseguimento di prima. */
  private fun run(
    readings: List<Pair<Long, GlassAdaptiveTarget>>,
    untilMillis: Long,
    dark: Boolean = false,
    setup: (GlassAdaptiveState) -> Unit = {},
  ): List<Sample> {
    val state = GlassAdaptiveState()
    state.reset(darkSide = dark, flipping = false, inking = false)
    setup(state)
    val out = GlassAdaptiveMaterial()
    val samples = mutableListOf<Sample>()
    frames(untilMillis, onFrame = { t ->
      val m = state.fill(out)
      samples += Sample(t, m.measured, m.luminance, m.texture, capsule(m, dark))
    }) {
      var follow: Job? = null
      for ((at, target) in readings) {
        while (true) {
          val now = withFrameMillis { it } - 10_000L
          if (now + frameMillis >= at) break
        }
        follow?.cancel()
        follow = launch { state.follow(target, stats(target.luminance), darkSide = dark, continuous = false) }
      }
    }
    return samples
  }

  private fun List<Sample>.worstStep(): Float = zipWithNext { a, b -> abs(b.shadow - a.shadow) }.maxOrNull() ?: 0f

  private fun firstReading(dark: Boolean) {
    val page = if (dark) 0.12f else 0.85f
    val samples = run(listOf(100L to reading(page, 1f)), untilMillis = 700L, dark = dark)
    val theme = if (dark) "scuro" else "chiaro"
    val rest = samples.first().shadow
    val firstMeasured = samples.first { it.measured }
    val final = samples.last().shadow
    val change = final - rest
    println("M4B2 $theme | ombra a riposo $rest, al primo fotogramma misurato ${firstMeasured.shadow}, alla fine $final")
    for (s in samples.filter { it.t in 80L..420L }) {
      println("M4B2 $theme | t=${s.t} misurato=${s.measured} ombra=${"%.4f".format(s.shadow)}")
    }
    // La luminanza della lettura arriva subito: il velo e l'inchiostro del primo fotogramma misurato sono quelli giusti.
    assertEquals("$theme: la luminanza decide subito", page, firstMeasured.luminance, 1e-6f)
    assertTrue("$theme: l'ombra arriva all'ombra sul testo: $final contro $rest", change > rest)
    // Il primo fotogramma misurato ha ancora l'ombra di prima: niente salto.
    assertTrue("$theme: ombra al primo fotogramma misurato ${firstMeasured.shadow}", firstMeasured.shadow - rest <= change * 0.1f)
    // In dissolvenza: a 120 Hz nessun fotogramma porta più di un decimo del cambio (R8: tutto in uno).
    val worst = samples.worstStep()
    println("M4B2 $theme | salto più grande fra due fotogrammi: $worst su $change")
    assertTrue("$theme: salto d'ombra fra due fotogrammi: $worst su $change", worst <= change * 0.1f)
    // Si vede per circa 300 ms, come le altre letture: dal 10 al 90 % del cambio passano almeno 100 ms, e alla fine c'è.
    val at = firstMeasured.t
    val from = samples.first { it.shadow >= rest + change * 0.1f }.t
    val to = samples.first { it.shadow >= rest + change * 0.9f }.t
    val settled = samples.first { it.shadow >= rest + change * 0.99f }.t - at
    println("M4B2 $theme | dal 10 al 90 %: ${to - from} ms, arrivata in $settled ms")
    assertTrue("$theme: dal 10 al 90 % in ${to - from} ms", to - from >= 100L)
    assertTrue("$theme: arrivata in $settled ms", settled in 150L..340L)
  }

  @Test
  fun laPrimaLetturaSopraIlTestoFaEntrareLOmbraInDissolvenza() = firstReading(dark = false)

  @Test
  fun laPrimaLetturaSopraIlTestoFaEntrareLOmbraInDissolvenzaAncheInScuro() = firstReading(dark = true)

  @Test
  fun laDissolvenzaToccaSoloLOmbraIlCorpoNonSiRifa() {
    for (dark in listOf(false, true)) {
      val samples = run(listOf(100L to reading(if (dark) 0.12f else 0.85f, 1f)), untilMillis = 500L, dark = dark)
        .filter { it.measured }
      val first = samples.first().recipe
      for (s in samples) {
        val r = s.recipe
        val where = "scuro=$dark t=${s.t}"
        assertEquals("$where: velo", first.veilColor, r.veilColor)
        assertEquals("$where: tinta", first.tintColor, r.tintColor)
        assertEquals("$where: ombreggiatura", first.bodyShade, r.bodyShade)
        assertEquals("$where: sfocatura", first.blurDp, r.blurDp, 0f)
        assertEquals("$where: lente", first.refractionDp, r.refractionDp, 0f)
        assertEquals("$where: filo", first.rimDark, r.rimDark)
        assertEquals("$where: riflesso", first.reflexStrength, r.reflexStrength, 0f)
        assertEquals("$where: mescola", first.mix, r.mix, 0f)
        assertEquals("$where: raggi dell'ombra", first.shadowAmbientRadiusDp, r.shadowAmbientRadiusDp, 0f)
      }
    }
  }

  @Test
  fun dopoIlMovimentoLaLetturaDellArrivoSiAggiornaDolce() {
    // La sonda tace mentre il vetro viaggia: resta l'ombra della partenza. All'arrivo legge una pagina piatta.
    val samples = run(listOf(100L to reading(0.85f, 1f), 600L to reading(0.9f, 0f)), untilMillis = 1_100L)
    val departure = samples.last { it.t < 590L }.shadow
    val rest = samples.first().shadow
    val change = departure - rest
    assertTrue("prima dell'arrivo resta quella di partenza: $departure", change > rest)
    val worst = samples.worstStep()
    assertTrue("salto d'ombra fra due fotogrammi: $worst su $change", worst <= change * 0.1f)
    assertEquals("all'arrivo torna quella di serie", rest, samples.last().shadow, 0.002f)
  }

  @Test
  fun unPannelloNatoDaUnTastoGiaMisuratoTieneLaSuaOmbra() {
    // La staffetta (G1, C-R2): il pannello prende la misura del tasto, ombra sul testo compresa. Niente dissolvenza da
    // capo: la sua ombra al primo fotogramma è quella che il tasto ha adesso.
    val button = GlassAdaptiveState()
    button.reset(darkSide = false, flipping = false, inking = false)
    frames(untilMillis = 500L, onFrame = {}) {
      button.follow(reading(0.85f, 1f), stats(0.85f), darkSide = false, continuous = false)
    }
    val buttonShadow = capsule(button.fill(GlassAdaptiveMaterial()), false).shadowTotal()
    val panel = GlassAdaptiveState()
    panel.reset(darkSide = false, flipping = false, inking = true)
    panel.adopt(button, continuous = true)
    val panelShadow = capsule(panel.fill(GlassAdaptiveMaterial()), false).shadowTotal()
    assertEquals("il pannello nasce con l'ombra del tasto", buttonShadow, panelShadow, 0.005f)
    assertTrue("e il tasto aveva l'ombra sul testo: $buttonShadow", buttonShadow > 0.2f)
  }

  @Test
  fun colMovimentoRidottoLaPrimaLetturaVaSubito() {
    // G1 (C-R3, D-R2): col movimento ridotto tutto va subito al bersaglio, ombra sul testo compresa.
    val samples = run(listOf(100L to reading(0.85f, 1f)), untilMillis = 200L) { it.reducedMotion = true }
    val end = run(listOf(100L to reading(0.85f, 1f)), untilMillis = 600L).last().shadow
    assertEquals(end, samples.first { it.measured }.shadow, 1e-4f)
  }
}
