/*
 * Il vetro che si adatta (piano «iOS in Android», 3.9, F2.2 e F2.3): il cursore dell'utente fra trasparente e colorato,
 * ciò che un vetro sa dello sfondo che ha dietro, lo stato che porta la misura della sonda al materiale, il giro
 * chiaro/scuro dei piccoli e l'inchiostro che lo segue.
 *
 * Chi misura è la sonda (`ui/glass/field/GlassProbe.kt`, F2.1); chi trasforma la misura in numeri del materiale è la
 * ricetta (`glassRecipe`, con `GlassAdaptiveMaterial`). Qui c'è il tratto in mezzo: i bersagli della sonda, che
 * arrivano poche volte al secondo, diventano valori animati coi tempi di Apple, letti dalla superficie in disegno.
 *
 * **Il giro (F2.3).** Un vetro piccolo sopra uno sfondo che passa da chiaro a scuro gira lato: il corpo scende in
 * 300 ms, l'inchiostro attraversa il corpo (un fotogramma a contrasto zero) e risale dall'altra parte (R4 B6). La legge
 * è [GlassFlipLaw], pura; lo stato ([GlassAdaptiveState]) la fa correre sull'orologio dei fotogrammi e scrive due numeri
 * che si leggono **in disegno**: il lato del corpo (la ricetta) e la trasparenza dell'inchiostro (il contenuto). La
 * composizione vede solo **da che parte** sta l'inchiostro, che cambia una volta per giro, nel fotogramma in cui il
 * contenuto è trasparente: nessuna ricomposizione per fotogramma.
 *
 * **Chi gira.** Solo un vetro il cui contenuto segue l'inchiostro ([GlassInk]): un vetro che girasse con il testo scuro
 * del tema sopra diventerebbe illeggibile proprio nel lato in cui doveva aiutare. Lo forniscono i componenti dell'engine
 * che sanno cosa disegnano dentro (i tasti di vetro, la capsula flottante); un `glassSurface` qualunque resta del lato
 * del tema, col materiale adattivo di F2.2.
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveMaterial
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTuning
import dev.antigravity.fluidengine.ui.glass.field.GlassAdaptiveTarget
import dev.antigravity.fluidengine.ui.glass.field.GlassBackdropStats
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidAdaptiveMillis
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidLargeDarkenMillis
import dev.antigravity.fluidengine.ui.glass.field.GlassLiquidProfile
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeReadSide
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeState
import dev.antigravity.fluidengine.ui.glass.field.GlassProbeStatsSide
import dev.antigravity.fluidengine.ui.glass.field.glassAdaptiveDarkLevel
import dev.antigravity.fluidengine.ui.glass.field.glassBlackShare
import dev.antigravity.fluidengine.ui.glass.field.glassFilmCeilingAlpha
import dev.antigravity.fluidengine.ui.theme.LocalFluidThemeSides
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine

// ------------------------------------------------------------------------------------------------------------
// Il cursore dell'utente
// ------------------------------------------------------------------------------------------------------------

/**
 * I punti notevoli del cursore del vetro: in iOS 27 è in Impostazioni › Aspetto › Liquid Glass, e ha sostituito la
 * scelta a due della 26.1 (R5 M2). Il valore va da [Transparent] a [Default], il vetro dell'engine così com'è, al bit.
 *
 * **Un cursore solo** (F10.8c, scelta di Alessio del 25/11/2026): lo stesso nello Store e nelle app, da «trasparente» a
 * «di serie». La metà colorata di prima (da [Default] a [Colored]) non c'è più: un valore salvato lassù da un'app con la
 * riga del cursore della 4.0 **si legge [Default]**, senza sorprese (vedi [effective]): il vetro torna quello di serie,
 * e la riga di `fluidAppearanceSection` mette il cursore in cima, «Di serie». Il valore salvato non si riscrive da solo:
 * lo cambia l'utente quando muove il cursore.
 */
object FluidGlassPreference {
  /**
   * Trasparente. Dalla F10.8b (scelta di Alessio del 25/11/2026) i **tasti e i pezzi piccoli** non sfocano affatto, e le
   * **superfici grandi** (menu, fogli) restano sfocate per la leggibilità, come i menu e i fogli di iOS 26.1 con
   * «Trasparente»; in mezzo vale la regola della taglia dell'engine (64–320 dp di lato corto). Il velo scende come prima.
   */
  const val Transparent: Float = 0f

  /** Di serie: il vetro del profilo, senza ritocchi. È anche la cima del cursore. */
  const val Default: Float = 0.5f

  /**
   * L'estremo colorato di prima. **Dalla F10.8c non c'è più** e si legge [Default] (vedi [effective]): resta, con lo
   * stesso valore, per le app che lo nominano o l'hanno salvato.
   */
  @Deprecated("F10.8c: il vetro colorato non c'è più, e questo valore si legge Default", ReplaceWith("FluidGlassPreference.Default"))
  const val Colored: Float = 1f

  /**
   * F10.8b · Il cursore della **chiarezza** del vetro dell'aspetto comune (Pampa Store, `appearance.glass`): da 0
   * «perfettamente trasparente» a 1 «più sfocato, come ora», **di serie 1**, come il cursore Liquid Glass di iOS 27
   * (Impostazioni › Aspetto, R5 M2). È questo stesso cursore misurato da 0 a 1: 0 → [Transparent], 1 → [Default], in
   * linea.
   */
  fun fromClarity(clarity: Float): Float = if (clarity.isFinite()) clarity.coerceIn(0f, 1f) * Default else Default

  /**
   * Il contrario di [fromClarity]: la chiarezza di un valore del cursore. 1 per [Default] e per un valore salvato oltre
   * (la metà colorata di prima, vedi [effective]).
   */
  fun clarityOf(preference: Float): Float = if (preference.isFinite()) (preference / Default).coerceIn(0f, 1f) else 1f

  /**
   * F10.8c · Il valore che il vetro usa davvero per [preference]: fra [Transparent] e [Default]. Sotto lo zero si legge
   * trasparente; **oltre [Default] si legge [Default]**, cioè un valore salvato nella metà colorata di prima (fino a
   * [Colored], e oltre) torna al vetro di serie, al bit; un valore non finito è [Default]. Lo applicano la ricetta del
   * vetro e la riga del cursore di `fluidAppearanceSection`: chi fornisce `LocalFluidGlassPreference` non deve
   * correggere niente.
   */
  fun effective(preference: Float): Float = if (preference.isFinite()) preference.coerceIn(Transparent, Default) else Default
}

/**
 * Il cursore del vetro per questo sottoalbero, da [FluidGlassPreference.Transparent] (0) a
 * [FluidGlassPreference.Default] (0,5), che è anche il valore di serie. Dalla F10.8c non va oltre: un valore più alto
 * (la metà colorata di prima) si legge di serie ([FluidGlassPreference.effective]).
 *
 * Muove insieme la diffusione e il velo di ogni vetro del materiale nuovo, soprattutto la diffusione (in iOS 27 il velo
 * cambia poco fra gli estremi): le lastre ferme (`glassSurface`, `glassControlSurface`), le superfici di Fluid-physics
 * (menu, pop-up, fogli in viaggio), la pillola della tab bar, le gocce dei controlli (della goccia, che non sfoca, il
 * solo tono) e il vetro dipinto di fogli e avvisi di piattaforma (il solo velo). Dalla 4.0 G1: prima arrivava solo alle
 * lastre ferme, e a cursore non di serie un menu si apriva diverso dal suo tasto. Non tocca la variante limpida, il vetro di prima ([FluidGlassModel.Classic]) né il
 * vetro sotto Android 13. **Il valore lo conserva l'app**: la riga facoltativa di `fluidAppearanceSection`
 * (`glassPreference`, `onGlassPreferenceChange`) disegna il cursore e restituisce il valore, e l'app lo fornisce qui
 * attorno al suo contenuto, come fa con il resto dell'aspetto:
 *
 *     CompositionLocalProvider(LocalFluidGlassPreference provides settings.glassPreference) { content() }
 *
 * Un valore sotto lo zero si legge trasparente, uno oltre [FluidGlassPreference.Default] o non finito si legge di serie.
 */
val LocalFluidGlassPreference: ProvidableCompositionLocal<Float> = compositionLocalOf { FluidGlassPreference.Default }

// ------------------------------------------------------------------------------------------------------------
// Ciò che un vetro sa dello sfondo
// ------------------------------------------------------------------------------------------------------------

/**
 * Ciò che un vetro del materiale nuovo sa di sé e dello sfondo che ha dietro, per chi disegna **sopra** di lui: da quale
 * lato sta (chiaro o scuro), quanto è scurito, e quanto è luminoso lo sfondo.
 *
 * Non si costruisce: lo fornisce il vetro al suo contenuto con [LocalFluidGlassAppearance], insieme all'inchiostro
 * (`LocalContentColor`) del suo lato. Fuori da un vetro adattivo non c'è. Cambia **una volta per giro**, nel momento in
 * cui l'inchiostro passa dall'altra parte: non è un valore che scorre durante l'animazione (quella si disegna senza
 * ricomporre), e i suoi numeri sono quelli della lettura che ha deciso il lato.
 *
 * @property isDark se il vetro sta sul lato scuro: il contenuto sopra deve essere chiaro.
 * @property darkness quanto il vetro è scurito, 0..1. Un vetro piccolo gira e passa da 0 a 1 nel giro; uno grande
 *   (pannelli, fogli) scurisce in continuo con la quota di nero che ha sotto e può stare in mezzo. [isDark] è vero da
 *   metà in su.
 * @property backdropLuminance la luminanza media dello sfondo sotto il vetro, 0..1, o `NaN` finché non è misurata.
 * @property isMeasured falso finché la sonda non ha letto lo sfondo: fino ad allora il lato è quello del tema.
 */
@Immutable
class FluidGlassAppearance internal constructor(
  val isDark: Boolean,
  val darkness: Float,
  val backdropLuminance: Float,
  val isMeasured: Boolean,
) {
  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FluidGlassAppearance) return false
    return isDark == other.isDark &&
      darkness == other.darkness &&
      (backdropLuminance == other.backdropLuminance || (backdropLuminance.isNaN() && other.backdropLuminance.isNaN())) &&
      isMeasured == other.isMeasured
  }

  override fun hashCode(): Int {
    var result = isDark.hashCode()
    result = 31 * result + darkness.hashCode()
    result = 31 * result + (if (backdropLuminance.isNaN()) 0 else backdropLuminance.hashCode())
    result = 31 * result + isMeasured.hashCode()
    return result
  }

  override fun toString(): String =
    "FluidGlassAppearance(isDark=$isDark, darkness=$darkness, backdropLuminance=$backdropLuminance, " +
      "isMeasured=$isMeasured)"
}

/**
 * L'aspetto del vetro su cui sta questo contenuto, o `null` fuori da un vetro adattivo. Lo fornisce il vetro (F2.3).
 * `GlassDefaults.isDarkSurface()` lo legge per primo: dentro un vetro misurato il lato è quello del vetro.
 */
val LocalFluidGlassAppearance: ProvidableCompositionLocal<FluidGlassAppearance?> = staticCompositionLocalOf { null }

/**
 * L'aspetto da un bersaglio della sonda e dal lato continuo [darkness] (non finito = il lato del bersaglio, che prima
 * della misura è quello del tema). Pura.
 */
internal fun fluidGlassAppearance(target: GlassAdaptiveTarget, darkness: Float = Float.NaN): FluidGlassAppearance {
  val d = if (darkness.isFinite()) darkness.coerceIn(0f, 1f) else if (target.dark) 1f else 0f
  return FluidGlassAppearance(
    isDark = d >= 0.5f,
    darkness = d,
    backdropLuminance = if (target.measured) target.luminance else Float.NaN,
    isMeasured = target.measured,
  )
}

// ------------------------------------------------------------------------------------------------------------
// Il giro dei piccoli (F2.3)
// ------------------------------------------------------------------------------------------------------------

/**
 * I tempi di un giro chiaro/scuro, contati dall'istante in cui il filtro della sonda decide il lato.
 *
 * Il ritardo di R4 B6 (130 ms fra lo scuro che copre tutto il tasto e il corpo che si muove) **lo dà già il filtro**: la
 * media mobile e la cadenza delle letture decidono il lato 130–160 ms dopo la copertura piena, sulla stessa scena di
 * B6 (simulazione in `artifacts/liquid-glass/bench/f2-3/giro.md`). Un ritardo in più qui raddoppierebbe quello di
 * Apple: di serie è zero, e resta per le varianti.
 *
 * @param bodyDelayMillis quanto aspetta il corpo dopo la decisione.
 * @param bodyMillis quanto ci mette il corpo da un lato all'altro (curva [GlassFlipBodyEasing]).
 * @param inkCrossMillis quando l'inchiostro vecchio è svanito nel corpo: il fotogramma a contrasto zero, dove
 *   l'inchiostro cambia lato.
 * @param inkMillis quando l'inchiostro nuovo è pieno.
 */
@Immutable
internal data class GlassFlipTiming(
  val bodyDelayMillis: Int,
  val bodyMillis: Int,
  val inkCrossMillis: Int,
  val inkMillis: Int,
) {
  init {
    require(bodyDelayMillis >= 0 && bodyMillis > 0) { "tempi del corpo non validi" }
    require(inkCrossMillis in 1 until inkMillis) { "l'inchiostro deve attraversare il corpo prima di finire" }
  }
}

/** Le varianti dei tempi del giro (tavola `artifacts/liquid-glass/tavole/f2/giro/`, la prima). */
internal object GlassFlipTimings {
  /**
   * **Di serie** dalla F7.33b (D3, scelta di Alessio del 27/11/2026: «i tempi di Apple»; di serie fino a S3, poi manopola
   * `fliptime=ios26`). I tempi di R4 B6 (alta), misurati sull'interfaccia vera a 6:52 e ricontati qui dalla decisione del
   * filtro (~146 ms dopo la copertura piena: le 130 ms di attesa di Apple le dà il filtro, non un ritardo in più): corpo
   * in 300 ms, quasi tutto nei primi 200; l'inchiostro scuro svanisce nel corpo in 110 ms (Apple: contrasto zero a
   * 230–270 ms dalla copertura piena) e quello chiaro è pieno a 700 ms (Apple: 90% a 600, coda fino a 830).
   */
  val Ios26: GlassFlipTiming =
    GlassFlipTiming(bodyDelayMillis = 0, bodyMillis = 300, inkCrossMillis = 110, inkMillis = 700)

  /**
   * Il giro svelto (`fliptime=swift`): di serie dalla 4.0 G1 (scelta 1 di S3) fino alla F7.33b. Corpo in 200 ms,
   * l'inchiostro vecchio svanisce in 70, quello nuovo pieno a 450. Sul tablet, nel caso veloce (un riquadro scuro che
   * passa sotto la tab bar in mezzo secondo) faceva meno giri accavallati di [Ios26]; l'attesa del filtro resta 200 ms
   * (con 100 ms giri e doppi giri crescono: `sessioni/f2-g1/`).
   */
  val Swift: GlassFlipTiming =
    GlassFlipTiming(bodyDelayMillis = 0, bodyMillis = 200, inkCrossMillis = 70, inkMillis = 450)

  /** I tempi di serie: [Ios26] dalla F7.33b (prima [Swift], dalla G1). Il punto da cambiare per tornare al giro svelto. */
  val Shipped: GlassFlipTiming get() = Ios26

  /**
   * Più lento (S3): corpo in 450 ms, inchiostro pieno a 1000; l'inchiostro vecchio svanisce in 160 ms, nella stessa
   * proporzione di [Ios26] (110 su 700). Da confrontare sul tablet, non una scelta.
   */
  val Slow: GlassFlipTiming =
    GlassFlipTiming(bodyDelayMillis = 0, bodyMillis = 450, inkCrossMillis = 160, inkMillis = 1000)

  /** Le varianti per nome, come le chiede la manopola di debug `fliptime` (`GlassAdaptiveTuning`). */
  val Named: Map<String, GlassFlipTiming> = linkedMapOf("ios26" to Ios26, "swift" to Swift, "slow" to Slow)
}

/**
 * La curva del corpo nel giro: la curva di Bézier che meglio segue il corpo del tasto di Apple a 6:52 (R4 B6, misurato
 * fotogramma per fotogramma su `wwdc2025-219`, f12360–f12373: scarto quadratico medio di 0,6 su 93 livelli). Al 67%
 * del tempo è al 92%: «quasi tutto nei primi 200 ms».
 */
internal val GlassFlipBodyEasing: Easing = CubicBezierEasing(0.25f, 0.15f, 0.3f, 1f)

/**
 * Quanto resta dell'inchiostro vecchio a [s] (0..1) della sua dissolvenza: lento all'inizio e svelto alla fine, perché
 * il tratto illeggibile attorno al contrasto zero duri il meno possibile.
 */
internal fun glassFlipInkFade(s: Float): Float {
  val u = s.coerceIn(0f, 1f)
  return 1f - u * u
}

/**
 * Quanto c'è dell'inchiostro nuovo a [s] (0..1) della sua comparsa: svelto all'inizio (si legge presto), con la coda
 * lunga di Apple (R4 B6: 90% della luminanza a 600 ms, pieno a 830).
 */
internal fun glassFlipInkRise(s: Float): Float {
  val u = s.coerceIn(0f, 1f)
  return 1f - (1f - u).pow(GlassFlipInkRisePower)
}

/** L'esponente della comparsa: con la dissolvenza di [GlassFlipTimings.Ios26] dà il 90% della luminanza a 454 ms. */
private const val GlassFlipInkRisePower: Float = 2.5f

/**
 * La legge del giro di **un** vetro, pura: due canali che vanno da un lato all'altro, il **corpo** (0 = il lato
 * chiaro della ricetta, 1 = lo scuro) e l'**inchiostro** (0 = l'inchiostro del vetro chiaro, pieno; 0,5 = svanito nel
 * corpo; 1 = l'inchiostro del vetro scuro, pieno). Gli istanti glieli dà chi chiama.
 *
 * - **Nessun salto**: un giro che cambia idea a metà riparte dai valori di quell'istante, e torna indietro in un tempo
 *   proporzionale alla strada che resta (un giro fatto a metà si disfa in metà tempo).
 * - **Monotona**: dentro un giro ogni canale va solo verso il lato di arrivo.
 * - **L'inchiostro non si mescola**: è sempre uno dei due inchiostri, più o meno trasparente sopra il corpo
 *   ([inkAlpha]); passa dall'uno all'altro solo da trasparente, cioè nel fotogramma a contrasto zero di R4 B6.
 */
internal class GlassFlipLaw(private val timing: GlassFlipTiming = GlassFlipTimings.Shipped) {

  /** Il lato verso cui si va: 0 chiaro, 1 scuro. */
  var target: Float = 0f
    private set

  private var startAt = 0L
  private var bodyFrom = 0f
  private var inkFrom = 0f

  /** Si mette subito su un lato, senza animazione: la prima misura, un cambio di tema. */
  fun snap(dark: Boolean) {
    target = if (dark) 1f else 0f
    bodyFrom = target
    inkFrom = target
    startAt = 0L
  }

  /**
   * Il filtro ha deciso il lato [dark] a [nowMillis]. Falso se ci si stava già andando (o ci si è già): niente cambia.
   * Altrimenti il giro riparte da dove sono i due canali adesso.
   */
  fun turn(nowMillis: Long, dark: Boolean): Boolean {
    val to = if (dark) 1f else 0f
    if (to == target) return false
    bodyFrom = body(nowMillis)
    inkFrom = ink(nowMillis)
    target = to
    startAt = nowMillis
    return true
  }

  /** Il corpo a [nowMillis]. */
  fun body(nowMillis: Long): Float {
    val distance = abs(target - bodyFrom)
    if (distance <= 0f) return target
    val delay = timing.bodyDelayMillis * distance
    val duration = max(1f, timing.bodyMillis * distance)
    val s = (nowMillis - startAt - delay) / duration
    if (s <= 0f) return bodyFrom
    if (s >= 1f) return target
    return bodyFrom + (target - bodyFrom) * GlassFlipBodyEasing.transform(s)
  }

  /** L'inchiostro a [nowMillis], 0..1 (vedi la classe). */
  fun ink(nowMillis: Long): Float {
    val toSign = if (target >= 0.5f) 1f else -1f
    // L'inchiostro come alfa con segno: -1 quello del vetro chiaro pieno, +1 quello del vetro scuro pieno.
    val from = 2f * inkFrom - 1f
    val elapsed = (nowMillis - startAt).toFloat()
    val riseMillis = (timing.inkMillis - timing.inkCrossMillis).toFloat()
    val signed = if (from * toSign < 0f) {
      // Ancora dalla parte di partenza: svanisce nel corpo, poi compare dall'altra.
      val cross = timing.inkCrossMillis * abs(from)
      if (elapsed < cross) {
        from * glassFlipInkFade(elapsed / cross)
      } else {
        toSign * glassFlipInkRise((elapsed - cross) / riseMillis)
      }
    } else {
      // Già dalla parte d'arrivo (o trasparente): cresce da dov'è.
      val a0 = abs(from)
      val duration = riseMillis * (1f - a0)
      if (duration <= 0f) toSign else toSign * (a0 + (1f - a0) * glassFlipInkRise(elapsed / duration))
    }
    return ((signed + 1f) / 2f).coerceIn(0f, 1f)
  }

  /** Vero quando a [nowMillis] i due canali sono arrivati. */
  fun settled(nowMillis: Long): Boolean = body(nowMillis) == target && ink(nowMillis) == target

  companion object {
    /** La trasparenza del contenuto per un inchiostro [ink] (0..1): piena ai lati, zero a metà. */
    fun inkAlpha(ink: Float): Float = abs(2f * ink.coerceIn(0f, 1f) - 1f)

    /** Da che parte sta l'inchiostro [ink]: vero = quello del vetro scuro (chiaro). */
    fun inkOnDark(ink: Float): Boolean = ink >= 0.5f
  }
}

/** L'inchiostro sul vetro chiaro che ha girato da un tema scuro: il testo del tema chiaro dell'engine (R4 A6: 14–20). */
internal val FluidGlassInkOnLight: Color = Color(0xFF121214)

/** L'inchiostro sul vetro scuro che ha girato da un tema chiaro: il testo del tema scuro dell'engine (R4 A6: 236). */
internal val FluidGlassInkOnDark: Color = Color(0xFFF2F2F5)

/**
 * Il testo secondario dove sotto non c'e' la pagina del tema (R4, W4 opus 6 e 7): il vetro sopra una foto, lo sfondo
 * vivo. Prende l'inchiostro pieno del contenuto (`onSurface`) a questa opacita', invece del grigio del tema
 * (`onSurfaceVariant`), che e' fatto per il fondo piatto: sul vetro grigio medio di una foto chiara il valore delle
 * sezioni scendeva a 1,7:1 e il sottotitolo sullo sfondo vivo a 1,8–2:1. All'85% resta un gradino sotto il titolo e
 * segue il fondo come lui; all'80% il sottotitolo sull'aurora in scuro restava al filo del 3:1 (il titolo bianco stesso
 * li' non arriva a 4:1). Misure in `R4ElementiGraficaTest` (sample).
 */
internal const val FluidSecondaryInkOnBusy: Float = 0.85f

// ------------------------------------------------------------------------------------------------------------
// Dalla sonda al materiale
// ------------------------------------------------------------------------------------------------------------

/**
 * Lo stato adattivo di **una** superficie: i bersagli della sonda trasformati in valori animati, che la ricetta legge
 * in disegno con [fill]. Lo crea [rememberGlassAdaptiveState].
 *
 * Tre tempi: i bersagli continui del materiale (luminanza, sua deviazione, trama, colore) li raggiunge in
 * [GlassLiquidAdaptiveMillis] (il corpo del giro, R4 B6); il lato dei **grandi** in [GlassLiquidLargeDarkenMillis]
 * (R4 A6: da 143 a 48 su nero in ≈1,5 s); il lato dei **piccoli** che girano con la legge del giro ([GlassFlipLaw]).
 * **La prima misura non si anima**: un vetro che nasce sopra una foto scura non deve prima mostrarsi del lato del tema
 * e poi cambiare (come fa il filtro della sonda col lato). **Salvo l'ombra sul testo** (M4, B2): alla prima lettura
 * sopra uno sfondo con trama entra in [GlassLiquidAdaptiveMillis], come a ogni altra lettura.
 *
 * I bersagli continui si inseguono con [GlassChase] (G1, rilievo A-R1): una lettura nuova sposta il bersaglio senza far
 * ripartire da fermo ciò che si stava muovendo. Fino a F2.3c ogni lettura ripartiva con un `tween` da 1,5 s, e sopra uno
 * sfondo che cambia senza fermarsi (una fascia che sale, una lista sotto un foglio) il lato di un grande restava indietro
 * di ≈0,45 di quota: sul tablet il pannello girava a quota 0,97 invece che a metà.
 *
 * Con il movimento ridotto ([reducedMotion], o la scala di sistema a zero) tutto va subito al bersaglio, corpo e
 * inchiostro insieme (G1, rilievi C-R3 e D-R2).
 *
 * Nessuna animazione gira se niente cambia: a riposo la superficie non paga niente (F1A-f).
 */
@Stable
internal class GlassAdaptiveState(private val timing: GlassFlipTiming = GlassFlipTimings.Shipped) {
  private var measured by mutableStateOf(false)
  private var drivesDarkness by mutableStateOf(false)
  private val luminance = GlassChase(GlassLiquidAdaptiveMillis)
  private val deviation = GlassChase(GlassLiquidAdaptiveMillis)
  private val texture = GlassChase(GlassLiquidAdaptiveMillis)
  private val red = GlassChase(GlassLiquidAdaptiveMillis)
  private val green = GlassChase(GlassLiquidAdaptiveMillis)
  private val blue = GlassChase(GlassLiquidAdaptiveMillis)

  /** AD-6 · Impostato in composizione solo per la sonda del menu chiaro. */
  internal var menuProbe = false

  /**
   * AD-4 · Minimo della miniatura per il solo contrasto sulla pellicola. NaN senza celle.
   * AD-6 · Quando le lamelle sono parallele alla griglia la cella più scura può cogliere solo parte
   * del nero. Sui bordi isolati riserviamo al massimo una deviazione, solo nella misura in cui la
   * cella scende oltre una deviazione dalla media. La trama diffusa della foto annulla il margine.
   * Dipende dalla sola lettura corrente, anche quando si torna al piatto e non ne arriverà un'altra.
   */
  private var darkestCell by mutableFloatStateOf(Float.NaN)

  private fun filmDarkLevel(stats: GlassBackdropStats, texture: Float): Float {
    val low = stats.darkestCell
    if (!menuProbe || !low.isFinite() || low <= 0f || texture >= 1f) return low
    val spread = stats.deviation
    val margin = (stats.luminance - low - spread).coerceIn(0f, spread)
    return max(0f, low - margin * (1f - texture))
  }

  /**
   * M4 (B2, scelta del 28/11 «l'ombra sul testo sempre in dissolvenza, 300 ms, anche alla prima lettura»): quanta parte
   * dell'ombra sul testo la ricetta mette ([GlassAdaptiveMaterial.onTextFade]). Uno, salvo nei 300 ms dopo la **prima**
   * lettura sopra uno sfondo con trama, dove sale da zero. Prima ([follow]) la prima lettura faceva scattare tutto, e
   * l'ombra di un vetro comparso sopra testo o una foto passava da 0,09 a 0,45 in un fotogramma. Sta prima di [darkness],
   * che [adopt] vuole ultimo.
   */
  private val onText = GlassChase(GlassLiquidAdaptiveMillis)

  /**
   * R6-C3d · Quanta parte della ricetta misurata la superficie mette ([GlassAdaptiveMaterial.measureShare]): uno, salvo
   * nei ~300 ms ([GlassLiquidAdaptiveMillis]) dopo una **prima** lettura arrivata tardi, col vetro già visto senza misura
   * ([GlassAdaptiveLateFirstReadingMillis]), dove sale da zero, e dopo [enterFrom]. Sul Tab S9, chiudendo «Duna» al buio,
   * la decisione della barra nata senza misura all'inizio della chiusura leggeva a +209–300 ms, e i tasti che ospita
   * passavano da 94 a 63 livelli fra due vsync. Sta prima di [darkness], che [adopt] vuole ultimo.
   */
  private val measureFade = GlassChase(GlassLiquidAdaptiveMillis).also { it.snap(1f) }
  private val darkness = GlassChase(GlassLiquidLargeDarkenMillis)
  private val chases = arrayOf(luminance, deviation, texture, red, green, blue, onText, measureFade, darkness)

  /** L'istante dell'ultimo passo degli inseguitori; `Long.MIN_VALUE` quando sono fermi. */
  private var chasedAt = Long.MIN_VALUE

  /**
   * M1b · Quando la superficie si è disegnata la prima volta senza misura ([fill]), sull'orologio [nowMillis];
   * `Long.MIN_VALUE` se non è ancora successo. Dice se la prima lettura arriva tardi ([GlassAdaptiveLateFirstReadingMillis]).
   */
  private var shownUnmeasuredAt = Long.MIN_VALUE

  /** L'orologio di [shownUnmeasuredAt]: quello del sistema; le prove senza Android ne danno uno loro. */
  internal var nowMillis: () -> Long = { android.os.SystemClock.uptimeMillis() }

  /**
   * La luminanza dello sfondo dell'ultima lettura, **senza** inseguirla: il corpo di un grande che si vede adesso è il
   * suo velo sopra lo sfondo di adesso (la rifrazione è viva), e il suo inchiostro passa di lato su quel corpo.
   */
  private var backdropNow by mutableFloatStateOf(Float.NaN)

  /** Il profilo con cui la ricetta disegna questa superficie: serve a stimare il corpo di un grande ([wanted]). */
  // AD-4: stato, perché [filmGround] lo legge in un `derivedStateOf`.
  internal var profile: GlassLiquidProfile by mutableStateOf(GlassLiquidProfile.Default)

  /**
   * R39 · AD-2 (E-179) · La pellicola fissa dipinta al posto del velo (il menu e l'avviso, ogni tinta col contrasto di
   * sistema alzato), o `Unspecified`. Resta del suo colore anche sopra il nero: l'inchiostro di un grande guarda il corpo
   * con lei ([glassLargeBodyLuma]).
   */
  internal var film: Color by mutableStateOf(Color.Unspecified)

  /** R39 · AD-1 (E-179) · Ciò che la superficie dipinge **sopra** il vetro (la pagina di un foglio a tutta altezza). */
  internal var cover: FluidSheetPageVeil? by mutableStateOf(null)

  private fun coverShare(): Float =
    cover?.let { if (it.contentOwnsInk) 0f else it.alpha() }?.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f

  /** Il lato dell'inchiostro di un grande che sta al lato continuo [side], sul corpo che si vede: vetro, pellicola, pagina. */
  private fun largeInkSide(side: Float, onDark: Boolean): Int {
    val share = coverShare()
    val over = cover?.color ?: Color.Unspecified
    if (share >= 1f && over.isSpecifiedColor()) return glassLargeInkSideByBody(glassLuma(over), onDark)
    val backdrop = backdropNow
    if (backdrop.isNaN()) return glassLargeInkSide(side, onDark)
    val body = glassLargeBodyLuma(backdrop, side, profile, film)
    return glassLargeInkSideByBody(if (share > 0f) body + (glassLuma(over) - body) * share else body, onDark)
  }

  /**
   * Il movimento ridotto chiesto dall'app o dall'utente (`LocalFluidMotionPolicy`): il giro, l'inchiostro e lo
   * scurimento vanno subito al bersaglio. Lo scrive [rememberGlassAdaptiveState]; anche la scala di sistema a zero,
   * letta nel contesto degli effetti, fa lo stesso.
   */
  internal var reducedMotion: Boolean = false

  // ---- Il giro e l'inchiostro (F2.3) ----
  private val law = GlassFlipLaw(timing)
  private var flips by mutableStateOf(false)
  private var inks by mutableStateOf(false)
  private var sideMeasured = false
  private var body by mutableFloatStateOf(0f)
  private var ink by mutableFloatStateOf(0f)

  /**
   * Il lato per la composizione è quello già pubblicato da [noteInkSide] nel callback del frame.
   * Derivarlo da [ink] avviava una passata condizionale del Recomposer a ogni passo, anche quando il valore
   * booleano restava uguale e tutti i gruppi venivano poi saltati. [appearance] cambia solo all'attraversamento
   * (o alla prima misura): il disegno continua invece a leggere l'inchiostro e il corpo animati.
   */
  val inkOnDark: Boolean get() = appearance.isDark

  /**
   * F7.33c · Il gruppo di un contenitore sta a cavallo di un confine sul tema scuro (D7, [FluidGlassGroupReading]): il
   * vetro resta del tema e prende il soffitto del velo dei grandi, come chi non gira. Scritto dal principale a ogni
   * lettura della sonda, letto in disegno.
   */
  var groupHoldsSide: Boolean by mutableStateOf(false)

  /**
   * M3c · Quanta parte di quel soffitto il vetro prende adesso (0..1, [GlassAdaptiveMaterial.holdShare]): insegue
   * [groupHoldsSide] in ~300 ms ([GlassLiquidAdaptiveMillis], come le letture della sonda). Il soffitto arrivava in un
   * fotogramma: sul Tab S9 al buio il corpo dell'indietro toccato passava da 101 a 70 (il fondo è 71), e quello del gruppo
   * all'inizio dello zoom da lattiginoso a scuro, ogni volta che il fondale della barra cambiava (M3b) e il gruppo passava a
   * cavallo di un confine.
   */
  private val hold = GlassChase(GlassLiquidAdaptiveMillis)

  /**
   * M3c · Fa correre [hold] verso [groupHoldsSide] sull'orologio dei fotogrammi, finché vive (lo lancia il
   * contenitore che lo scrive, `FluidGlassContainer`). Senza misura o col movimento ridotto ci va subito, come la prima lettura ([follow]): un
   * vetro che nasce già a cavallo non deve schiarire e poi scurirsi.
   */
  internal suspend fun runHold() {
    snapshotFlow { groupHoldsSide }.collectLatest { holds -> holdTo(if (holds) 1f else 0f) }
  }

  private suspend fun holdTo(to: Float) {
    if (!measured || reducedNow()) {
      hold.snap(to)
      return
    }
    var at = Long.MIN_VALUE
    if (to < hold.target) {
      // Lasciare il soffitto aspetta [GlassHoldReleaseMillis] di conferma: una lettura sola senza il gruppo a cavallo (il
      // palco che lascia il vetro al riposo, l'anello dell'indietro che sparisce) faceva lampeggiare chiari per due
      // fotogrammi gruppo e striscia, al buio (Tab S9, fine della chiusura di «Duna»). Se il gruppo torna a cavallo prima,
      // `collectLatest` cancella l'attesa e non cambia niente.
      var waited = 0L
      while (waited < GlassHoldReleaseMillis) {
        withFrameMillis { now ->
          if (at != Long.MIN_VALUE) waited += (now - at).coerceIn(0L, GlassChaseMaxStepMillis)
          at = now
        }
      }
    }
    hold.aim(to)
    while (true) {
      // Scrive nel callback, come [chase]: il disegno del fotogramma legge il valore nuovo.
      val moving = withFrameMillis { now ->
        val step = if (at == Long.MIN_VALUE) 0L else (now - at).coerceIn(0L, GlassChaseMaxStepMillis)
        at = now
        hold.step(step)
        !hold.settled
      }
      if (!moving) return
    }
  }

  /** La parte che il contenuto ha composto per ultima ([noteComposedInk]), letta in disegno. */
  // Stato dalla 4.0 (F2.3c): chi legge [inkAlpha] in disegno (un `graphicsLayer`) deve rileggerlo quando la composizione
  // annota la parte nuova. Da campo semplice, un vetro che nasceva già sul lato opposto (la prima lettura scatta, e
  // l'inchiostro poi non si muove più) lasciava la scheda scelta della tab bar trasparente per sempre: il suo layer
  // aveva letto «trasparente» prima dell'annotazione, e niente lo rileggeva.
  private var composedInkOnDark by mutableStateOf(false)

  /** Il lato dei piccoli e dei grandi, adesso, per i vetri annidati che lo prendono da qui. Letto in disegno. */
  val sideNow: Float
    get() = when {
      drivesDarkness -> darkness.value
      flips -> body
      else -> Float.NaN
    }

  /** AD-2 · La pellicola chiara del tema chiaro, che resta chiara da sola anche sul nero; ogni altra (e il tema scuro) no. */
  private val filmStaysLight: Boolean
    get() = drivesDarkness && !themeDark && film.isSpecifiedColor() &&
      glassLuma(film) * film.alpha >= GlassLargeInkEqualContrastLuma

  /**
   * AD-3, AD-4 (E-179) · La pellicola chiara sopra la cella più scura dell'ultima lettura. Senza celle si stima
   * la parte scura da media e deviazione. Quota di nero e livello della cella sono arrotondati per difetto, a
   * ottavi e sedicesimi. È una stima di zona. Per scegliere il colore del testo si usa [filmInkGround].
   */
  val filmGround: Color
    get() = filmGroundState.value

  private val filmGroundState = derivedStateOf {
    if (!measured || !filmStaysLight) return@derivedStateOf Color.Unspecified
    val side = darkness.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val dark = darkestCell.takeIf { it.isFinite() }
      ?: glassAdaptiveDarkLevel(luminance.value, deviation.value, profile.adaptive.darkLevelSpread)
    if (!dark.isFinite()) return@derivedStateOf Color.Unspecified
    val share = floor(side * FluidFilmGroundSideSteps) / FluidFilmGroundSideSteps
    val level = (floor(dark.coerceIn(0f, 1f) * FluidFilmGroundLevelSteps) / FluidFilmGroundLevelSteps)
    val alpha = film.alpha + (1f - film.alpha) * share
    film.copy(alpha = alpha).compositeOver(Color(level, level, level))
  }

  /**
   * AD-5 · Una fascia può cadere fra i punti della sonda o dividersi fra due celle. Sul lato letto a 64 punti
   * e ridotto a 16 celle, una riga di campioni su quattro può fare la differenza anche se la lettura sembra
   * uniforme. Riserviamo quella quota della luce trasmessa e usiamo il peso delle tre righe restanti per
   * attenuare anche i salti tra letture. Il minimo è la pellicola di serie sul nero, prima del rinforzo animato.
   * È un margine per il colore del testo. La pellicola disegnata e la frequenza delle letture restano invariate.
   */
  val filmInkGround: Color
    get() {
      val sampled = filmGround
      if (!sampled.isSpecified) return sampled
      val minimum = film.compositeOver(Color.Black)
      val row = GlassProbeStatsSide.toFloat() / GlassProbeReadSide
      val reserve = row * (1f - film.alpha)
      return Color(
        red = max(minimum.red, sampled.red - reserve),
        green = max(minimum.green, sampled.green - reserve),
        blue = max(minimum.blue, sampled.blue - reserve),
        alpha = 1f - row,
      ).compositeOver(minimum)
    }

  /**
   * Il lato per i vetri **annidati** in questa superficie. È [sideNow], salvo quando una pellicola fissa o la pagina del
   * foglio (AD-1, AD-2) tengono il corpo dall'altra parte: lì vale il lato dell'inchiostro, o un tasto resterebbe scuro
   * sotto il testo scuro.
   */
  val hostSide: Float
    get() {
      val side = sideNow
      if (!drivesDarkness || (side >= 0.5f) == (body >= 0.5f)) return side
      val share = if (film.isSpecifiedColor()) 1f else coverShare()
      return side + (body - side) * share
    }

  /**
   * Riempie [out] coi valori di adesso, per una ricetta. Letture di stato: chiamata dentro un disegno o dagli effetti,
   * li iscrive ai valori, e un'animazione li ridisegna. Restituisce [out].
   */
  fun fill(out: GlassAdaptiveMaterial, profile: GlassLiquidProfile = GlassLiquidProfile.Default): GlassAdaptiveMaterial {
    noteDrawn()
    val side = sideNow
    GlassFrameDiagnostics.event("fill", this) { "body=$side ink=$ink" }
    if (!measured) {
      // M1b: il primo disegno senza misura (vedi [GlassAdaptiveLateFirstReadingMillis]). Un confronto, nel disegno.
      if (shownUnmeasuredAt == Long.MIN_VALUE) shownUnmeasuredAt = nowMillis()
      out.unmeasured()
    } else {
      out.measure(
        luminance = luminance.value,
        deviation = deviation.value,
        texture = texture.value,
        color = Color(red.value.coerceIn(0f, 1f), green.value.coerceIn(0f, 1f), blue.value.coerceIn(0f, 1f)),
        spread = profile.adaptive.darkLevelSpread,
      )
      out.onTextFade = onText.value
      out.measureShare = measureFade.value
      out.filmStaysLight = filmStaysLight
    }
    out.darkness = side
    // Un piccolo che non gira (il contenuto non segue l'inchiostro) tiene il lato del tema: sul lato scuro prende il
    // soffitto del velo dei grandi (GlassRecipe). F7.33c: anche un gruppo a cavallo di un confine sul tema scuro; M3c: ci
    // arriva e ne torna in ~300 ms ([hold]), non in un fotogramma.
    val held = if (!flips) 1f else hold.value.coerceIn(0f, 1f)
    out.holdsSide = held > 0f
    out.holdShare = held
    return out
  }

  /**
   * Quanto è visibile il contenuto adesso: uno a riposo, zero nel fotogramma in cui l'inchiostro cambia lato. Letto
   * **in disegno**. Se la composizione non ha ancora l'inchiostro della parte giusta (il fotogramma del cambio), zero:
   * mai un fotogramma con l'inchiostro sbagliato.
   */
  fun inkAlpha(): Float {
    if (!inks) return 1f
    val p = ink
    if (GlassFlipLaw.inkOnDark(p) != composedInkOnDark) return 0f
    return GlassFlipLaw.inkAlpha(p)
  }

  /** Il contenuto ha composto l'inchiostro della parte [onDark]. Da un `SideEffect`, prima del disegno. */
  fun noteComposedInk(onDark: Boolean) {
    GlassFrameDiagnostics.event("inkComposed", this) { "dark=$onDark ink=$ink" }
    composedInkOnDark = onDark
  }

  /**
   * L'aspetto da dare al contenuto. Cambia **solo** quando l'inchiostro cambia parte (o arriva la prima misura): le
   * letture della sonda che non spostano il lato non lo toccano, e il contenuto non si ricompone a ogni lettura. I suoi
   * numeri sono quelli della lettura che ha deciso.
   */
  var appearance: FluidGlassAppearance by mutableStateOf(themeAppearance(false))
    private set

  private fun themeAppearance(darkSide: Boolean) =
    FluidGlassAppearance(isDark = darkSide, darkness = if (darkSide) 1f else 0f, backdropLuminance = Float.NaN, isMeasured = false)

  /** Riscrive [appearance] se la parte dell'inchiostro di adesso non è quella che dice. */
  private fun noteInkSide(luminance: Float) {
    val onDark = GlassFlipLaw.inkOnDark(ink)
    val current = appearance
    if (current.isMeasured && current.isDark == onDark) return
    appearance = FluidGlassAppearance(
      isDark = onDark,
      darkness = if (drivesDarkness) darkness.value else if (onDark) 1f else 0f,
      backdropLuminance = luminance,
      isMeasured = true,
    )
  }

  /**
   * Insegue una lettura nuova. [continuous] vero = questa superficie scurisce in continuo (un grande), e il suo lato è
   * la quota di nero ([glassBlackShare]) sul tema chiaro, lo scuro pieno sul tema scuro ([darkSide]): i grandi
   * scuriscono, non schiariscono (R4 A6 misura solo quello).
   */
  suspend fun follow(target: GlassAdaptiveTarget, stats: GlassBackdropStats?, darkSide: Boolean, continuous: Boolean) {
    val darkTarget = if (darkSide) 1f else if (target.measured && stats != null) glassBlackShare(stats.luminance, stats.variance) else 0f
    if (!target.measured || stats == null) {
      // Nato da un altro stato ([adopt]): tiene quello finché la sua sonda non legge, invece di tornare al tema.
      if (adopted) {
        // M6b: salvo il lato di un grande sul tema scuro, che e' lo scuro anche senza lettura: ci va subito, dal lato del
        // tasto, nella nascita del menu. Sul Tab S9 la prima lettura del pannello arrivava a ~0,9 s, a menu fermo (la sonda
        // aspetta che il vetro si fermi), e il corpo restava fino ad allora quello chiaro del tasto.
        if (continuous && darkSide && darkness.target < 1f) {
          // Dal primo fotogramma in cui il pannello si disegna, cioe' dalla nascita: il menu tenuto pronto (F7.30) si compone
          // gia' alla pressione e resta parcheggiato, e il corpo non deve arrivare allo scuro prima di nascere.
          awaitDrawn()
          darkness.aim(1f)
          if (reducedNow()) {
            darkness.snap(1f)
          } else {
            darkness.retime(GlassLiquidAdaptiveMillis)
            catchingUp = true
            chase()
          }
        }
        return
      }
      measured = false
      drivesDarkness = continuous
      darkness.snap(if (darkSide) 1f else 0f)
      backdropNow = Float.NaN
      darkestCell = Float.NaN
      chasedAt = Long.MIN_VALUE
      return
    }
    val first = !measured
    // M6b: la prima lettura di un pannello nato da un tasto ([adopt]) sul tema scuro: il suo lato (lo scuro) lo raggiunge in
    // [GlassLiquidAdaptiveMillis], non nei 1,5 s di un grande gia' aperto sopra uno sfondo che cambia. Sul tema chiaro il lato
    // dipende dalla lettura, e la prima insegue da dove e' nato come prima (G1, C-R2).
    val fromAdoption = adopted
    adopted = false
    if (fromAdoption && continuous && !first && themeDark) {
      darkness.retime(GlassLiquidAdaptiveMillis)
      catchingUp = true
    }
    val color = target.color
    val r = if (color.isSpecifiedColor()) color.red else stats.red
    val g = if (color.isSpecifiedColor()) color.green else stats.green
    val b = if (color.isSpecifiedColor()) color.blue else stats.blue
    luminance.aim(stats.luminance)
    deviation.aim(stats.deviation)
    texture.aim(target.texture)
    red.aim(r)
    green.aim(g)
    blue.aim(b)
    darkness.aim(darkTarget)
    onText.aim(1f)
    backdropNow = stats.luminance
    darkestCell = filmDarkLevel(stats, target.texture)
    val reduced = reducedNow()
    if (first || !drivesDarkness && continuous || reduced) {
      // La prima misura (e il passaggio a una superficie che scurisce) decidono subito; col movimento ridotto, sempre.
      // M1b: salvo il lato di un grande che la sua prima lettura trova già in scena da un po' (il foglio di condivisione
      // sopra il visore nero: la sonda tace mentre il foglio sale, e legge a foglio fermo). Si vedeva chiaro e diventava
      // scuro in un fotogramma (da 135–142 a 48 sul Tab S9): ora scurisce coi tempi dei grandi (R4 A6, ≈1,5 s), come
      // quando un grande passa sopra il nero. Corpo, colore e trama decidono subito come prima: sopra il nero il corpo
      // chiaro misurato è quello che si vedeva senza misura (≈140, `bench/f2-2/misure.md`).
      // R6-C3d: una prima lettura tardi, per ogni superficie: la misura entra in [GlassLiquidAdaptiveMillis] ([measureFade]).
      val lateFirst = first && !reduced && shownUnmeasuredAt != Long.MIN_VALUE &&
        nowMillis() - shownUnmeasuredAt > GlassAdaptiveLateFirstReadingMillis
      val late = lateFirst && continuous
      // M1c2, il registro spento di serie: come un grande prende la sua prima misura.
      if (first && continuous) dev.antigravity.fluidengine.ui.glass.field.GlassSheetProbeLog.d {
        val shown = if (shownUnmeasuredAt == Long.MIN_VALUE) "mai disegnato" else "${nowMillis() - shownUnmeasuredAt} ms dopo il primo disegno"
        "grande ${System.identityHashCode(this)}: prima lettura $shown, " +
          (if (late) "tardi: scurisce piano" else "subito") + ", luce ${stats.luminance}, nero ${darkTarget}"
      }
      for (chase in chases) if (!late || chase !== darkness) chase.snap(chase.target)
      // M6b: una rincorsa del pannello nato da un tasto finisce qui; il lato tardivo di M1b va col passo dei grandi.
      endCatchUp()
      chasedAt = Long.MIN_VALUE
      measured = true
      drivesDarkness = continuous
      // M4 (B2): tutto subito, salvo l'ombra sul testo della prima lettura, che entra in 300 ms come ogni altra lettura.
      // Sopra uno sfondo senza trama non c'è niente da far entrare, e nessun fotogramma in più si paga.
      val shadowFades = first && !reduced && target.texture > 0f
      if (shadowFades) {
        onText.snap(0f)
        onText.aim(1f)
      }
      // R6-C3d: il vetro si è visto senza misura per più di [GlassAdaptiveLateFirstReadingMillis]: la ricetta misurata
      // entra da zero in ~300 ms, come il soffitto del gruppo (M3c) e l'ombra sul testo (M4), invece che in un fotogramma.
      // Una lettura che arriva col vetro (i primi due o tre fotogrammi) decide subito come prima.
      if (lateFirst) {
        measureFade.snap(0f)
        measureFade.aim(1f)
      }
      if (shadowFades || late || lateFirst) chase()
      return
    }
    drivesDarkness = continuous
    chase()
  }

  /**
   * Fa avanzare gli inseguitori un fotogramma alla volta finché non arrivano. Cancellabile: una lettura nuova (il
   * `collectLatest` di [rememberGlassAdaptiveState]) cambia i bersagli e riparte da qui, con posizione e velocità di
   * adesso e il tempo dall'ultimo passo.
   */
  private suspend fun chase() {
    while (true) {
      // Scrive nel callback: la continuazione del collectLatest può riprendere dopo la passata di Compose.
      // Restituire soltanto l'istante qui lasciava il materiale un frame indietro (o più, con UI occupata).
      val moving = withFrameMillis { now ->
        val step = if (chasedAt == Long.MIN_VALUE) 0L else (now - chasedAt).coerceIn(0L, GlassChaseMaxStepMillis)
        chasedAt = now
        var pending = false
        for (chase in chases) {
          chase.step(step)
          if (!chase.settled) pending = true
        }
        if (catchingUp && darkness.settled) endCatchUp()
        if (!pending) chasedAt = Long.MIN_VALUE
        pending
      }
      if (!moving) return
    }
  }

  /**
   * M6b: il lato di un pannello nato da un tasto sta raggiungendo il suo ([follow]): l'inchiostro guarda dove va il lato
   * ([wanted]), non dove passa, e il lato corre in [GlassLiquidAdaptiveMillis].
   */
  private var catchingUp = false

  /** Il lato e' arrivato: torna al passo dei grandi ([GlassLiquidLargeDarkenMillis]). */
  private fun endCatchUp() {
    if (!catchingUp) return
    catchingUp = false
    darkness.retime(GlassLiquidLargeDarkenMillis)
  }

  /** Il tema di questa superficie, dall'ultimo [reset]: sul tema scuro un grande va sempre al lato scuro ([follow]). */
  // AD-4: stato, perché [filmGround] lo legge in un `derivedStateOf`: da campo semplice, un tema cambiato con la stessa
  // pellicola lasciava il fondo di prima.
  private var themeDark by mutableStateOf(false)

  /** M6b: falso da [adopt] al primo [fill], cioe' al primo disegno della superficie; chi lo aspetta in [drawWaiter]. */
  private var drawnSinceAdopt = true
  private var drawWaiter: CancellableContinuation<Unit>? = null

  /** M6b: la superficie si disegna ([fill]): sveglia chi aspettava il primo disegno dopo [adopt]. Dal disegno, una volta. */
  private fun noteDrawn() {
    if (drawnSinceAdopt) return
    drawnSinceAdopt = true
    val waiter = drawWaiter ?: return
    drawWaiter = null
    waiter.resume(Unit)
  }

  /** M6b: aspetta il primo disegno dopo [adopt], senza chiedere fotogrammi (un menu parcheggiato non ne chiede). */
  private suspend fun awaitDrawn() {
    if (drawnSinceAdopt) return
    suspendCancellableCoroutine { c ->
      drawWaiter = c
      c.invokeOnCancellation { if (drawWaiter === c) drawWaiter = null }
    }
  }

  /** Vero se adesso il movimento è ridotto: dall'app ([reducedMotion]) o dalla scala di sistema a zero. */
  private suspend fun reducedNow(): Boolean =
    reducedMotion || coroutineContext[MotionDurationScale]?.scaleFactor == 0f

  /**
   * Il modo del giro: [flipping] = un piccolo il cui contenuto segue l'inchiostro (gira corpo e inchiostro);
   * [inking] = il contenuto segue l'inchiostro (un grande lo cambia quando il suo lato continuo passa metà). Si torna
   * sul lato del tema [darkSide], senza animazione.
   */
  /** Vero dopo [adopt], finché la sonda non ha letto: la misura e il lato sono quelli presi. */
  private var adopted = false

  /**
   * Nasce dove [from] è adesso (4.0, G1, rilievo C-R2): il pannello di un menu che parte da un tasto già girato, o a metà
   * giro, prende la sua misura, il suo lato e il suo inchiostro, e la sua prima lettura insegue da lì invece di
   * scattare (prima partiva dal tema e la prima misura scattava: la sagoma del tasto, scura, tornava chiara nel primo
   * fotogramma del viaggio). [continuous]: questo scurisce in continuo (un grande). Senza misura in [from] non fa niente.
   * Dopo [reset], in composizione, alla nascita.
   */
  fun adopt(from: GlassAdaptiveState, continuous: Boolean) {
    if (!from.measured) return
    for (i in 0 until chases.size - 1) chases[i].snap(from.chases[i].value)
    // R6-C3d: una misura che entrava in [from] continua a entrare da dove è, alla prossima corsa degli inseguitori.
    measureFade.aim(1f)
    val side = from.sideNow
    darkness.snap(if (side.isFinite()) side.coerceIn(0f, 1f) else from.darkness.value)
    backdropNow = from.backdropNow
    darkestCell = from.darkestCell
    chasedAt = Long.MIN_VALUE
    measured = true
    drivesDarkness = continuous
    val onDark = from.inkOnDark
    law.snap(onDark)
    body = if (flips && side.isFinite()) side.coerceIn(0f, 1f) else law.target
    ink = law.target
    sideMeasured = true
    composedInkOnDark = onDark
    appearance = from.appearance
    adopted = true
    drawnSinceAdopt = false
    // M6b: sul tema scuro un grande va sempre al lato scuro ([follow]): il pannello di un menu nato da un tasto che sopra
    // uno sfondo chiaro era girato sul chiaro ci arriva, e il suo inchiostro sara' quello del corpo scuro. Lo prende **subito**:
    // le voci nascono dopo, gia' col colore giusto, e il corpo continua dal lato del tasto e raggiunge il suo. Prima
    // l'inchiostro restava quello del tasto finche' il corpo, inseguito in 1,5 s, non passava meta': sul Tab S9 le voci di
    // «Azione» e «Ordina» in scuro nascevano nere e diventavano bianche fra ~0,9 e ~1,5 s, a menu gia' fermo.
    // AD-2: lo stesso con una pellicola fissa, che tiene il pannello del suo colore da qualunque tasto nasca.
    if (continuous && (themeDark || film.isSpecifiedColor())) {
      val endsDark = largeInkSide(if (themeDark) 1f else darkness.value, onDark) == 1
      if (endsDark != onDark) {
        law.snap(endsDark)
        ink = law.target
        composedInkOnDark = endsDark
        appearance = FluidGlassAppearance(
          isDark = endsDark,
          darkness = from.appearance.darkness,
          backdropLuminance = from.backdropNow,
          isMeasured = true,
        )
      }
    }
  }

  /**
   * M1c2 · Nasce già misurato da [target] e [stats] (la misura condivisa di un foglio che sale, `LocalGlassProbeShared`,
   * che la sonda ferma del foglio ha già riempito): tutto subito, il lato compreso, e l'inchiostro del contenuto dalla
   * parte giusta dal primo fotogramma. Senza, un vetro che il foglio rifà nei primi fotogrammi nasceva sul lato del tema
   * e lo cambiava alla sua prima lettura. Dopo [reset], in composizione, alla nascita. Senza misura non fa niente.
   */
  fun seed(target: GlassAdaptiveTarget, stats: GlassBackdropStats, darkSide: Boolean, continuous: Boolean) {
    if (!target.measured) return
    val color = target.color
    luminance.snap(stats.luminance)
    deviation.snap(stats.deviation)
    texture.snap(target.texture)
    red.snap(if (color.isSpecifiedColor()) color.red else stats.red)
    green.snap(if (color.isSpecifiedColor()) color.green else stats.green)
    blue.snap(if (color.isSpecifiedColor()) color.blue else stats.blue)
    onText.snap(1f)
    measureFade.snap(1f)
    darkness.snap(if (darkSide) 1f else glassBlackShare(stats.luminance, stats.variance))
    backdropNow = stats.luminance
    darkestCell = filmDarkLevel(stats, target.texture)
    chasedAt = Long.MIN_VALUE
    measured = true
    drivesDarkness = continuous
    adopted = false
    if (inks) {
      val side = wanted(target)
      if (side >= 0) {
        val dark = side == 1
        law.snap(dark)
        body = law.target
        ink = law.target
        sideMeasured = true
        composedInkOnDark = dark
        noteInkSide(stats.luminance)
      }
    }
  }

  /**
   * R6-C3d · Quanta misura questa superficie mostra adesso, 0..1, per chi le succede ([enterFrom]): zero se si è vista
   * senza misura, la parte della misura che sta entrando se ne sta entrando una, uno altrimenti (e se non si è mai vista).
   * Lettura di stato: chi la legge in composizione la legge senza osservarla.
   */
  val measureShareNow: Float
    get() = when {
      !measured -> if (shownUnmeasuredAt == Long.MIN_VALUE) 1f else 0f
      else -> measureFade.value.coerceIn(0f, 1f)
    }

  /**
   * R6-C3d · Una superficie già misurata alla nascita ([seed]) che prende il posto di un'altra sullo schermo (la decisione
   * della barra tornata sul fondale di una pagina, dalla memoria di R6-C3c) continua da quanta misura mostrava quella
   * ([share], da [measureShareNow]): la sua misura entra da lì in ~300 ms, alla prima corsa degli inseguitori (la prima
   * lettura che segue, `rememberGlassAdaptiveState`). Prima, se la decisione della transizione non aveva ancora letto o
   * stava ancora entrando, i tasti ospitati cambiavano aspetto nel fotogramma del cambio. Con [share] a uno non fa niente.
   * Dopo [seed], in composizione, alla nascita.
   */
  fun enterFrom(share: Float) {
    if (!measured || !(share < 1f)) return
    measureFade.snap(share.coerceIn(0f, 1f))
    measureFade.aim(1f)
  }

  fun reset(darkSide: Boolean, flipping: Boolean, inking: Boolean) {
    adopted = false
    measureFade.snap(1f)
    drawnSinceAdopt = true
    themeDark = darkSide
    endCatchUp()
    flips = flipping
    inks = inking
    sideMeasured = false
    law.snap(darkSide)
    body = law.target
    ink = law.target
    composedInkOnDark = darkSide
    appearance = themeAppearance(darkSide)
  }

  /**
   * Dove vuole andare il lato adesso: -1 senza misura (il lato del tema), 0 chiaro, 1 scuro. Per un piccolo è il lato
   * del filtro; per un grande, se il suo lato continuo ha passato metà. Letture di stato: per `snapshotFlow`.
   */
  fun wanted(target: GlassAdaptiveTarget): Int = when {
    !target.measured -> -1
    drivesDarkness -> {
      // M6b: mentre il lato di un pannello nato da un tasto raggiunge il suo, l'inchiostro guarda dove va (una volta sola),
      // non dove passa: altrimenti girerebbe due volte, sul lato del tasto e poi sul suo.
      val side = if (catchingUp) darkness.target else darkness.value
      largeInkSide(side, GlassFlipLaw.inkOnDark(ink))
    }
    else -> if (target.dark) 1 else 0
  }

  /**
   * Va verso il lato [wanted] (vedi [wanted]) con la legge del giro, scrivendo corpo e inchiostro a ogni fotogramma
   * finché non arrivano. La prima misura ci va subito. Cancellabile: un lato nuovo riparte da dove si è.
   */
  suspend fun turn(wanted: Int, darkSide: Boolean, luminance: () -> Float) {
    if (!flips && !inks) return
    if (wanted < 0) {
      if (sideMeasured) return // una misura persa non rimette il lato del tema: resta l'ultimo deciso
      law.snap(darkSide)
      body = law.target
      ink = law.target
      return
    }
    val dark = wanted == 1
    if (!sideMeasured) {
      sideMeasured = true
      law.snap(dark)
      body = law.target
      ink = law.target
      noteInkSide(luminance())
      return
    }
    if (reducedNow()) {
      // Movimento ridotto: corpo e inchiostro insieme, subito, senza passare dal trasparente.
      val to = if (dark) 1f else 0f
      if (law.target == to && body == to && ink == to) return
      law.snap(dark)
      body = law.target
      ink = law.target
      noteInkSide(luminance())
      return
    }
    // Corpo, alfa e lato da ricomporre vanno pubblicati prima che il Recomposer applichi il frame. Riprendere
    // fuori dal callback rinviava le scritture alla coda del dispatcher: pochi campioni e inchiostro a zero
    // mentre la composizione aspettava ancora il lato nuovo. La legge e i suoi tempi restano gli stessi.
    var settled = withFrameMillis { now ->
      if (!law.turn(now, dark)) true else advanceTurn(now, luminance)
    }
    while (!settled) {
      settled = withFrameMillis { now -> advanceTurn(now, luminance) }
    }
  }

  private fun advanceTurn(now: Long, luminance: () -> Float): Boolean {
    body = law.body(now)
    ink = law.ink(now)
    noteInkSide(luminance())
    GlassFrameDiagnostics.event("turn", this) { "frame=${now * 1_000_000} body=$body ink=$ink alpha=${inkAlpha()}" }
    return law.settled(now)
  }

  private fun Color.isSpecifiedColor(): Boolean = this != Color.Unspecified
}

/**
 * Dove passa l'inchiostro di un **grande** (F2.3b): il suo lato continuo ([GlassAdaptiveMaterial.darkness], la quota di
 * nero animata) passa metà, con un'isteresi di [GlassLargeInkHysteresis] per parte. Un foglio fermo sopra uno sfondo
 * a metà (la quota oscilla di qualche centesimo da una lettura all'altra) non fa ballare il tema del suo contenuto: va
 * sullo scuro a 0,5 + h e torna sul chiaro a 0,5 − h. Pura: 1 scuro, 0 chiaro.
 *
 * @param darkness il lato continuo adesso, 0..1.
 * @param onDark se l'inchiostro adesso è quello del lato scuro.
 */
internal fun glassLargeInkSide(darkness: Float, onDark: Boolean): Int {
  val d = if (darkness.isFinite()) darkness else 0f
  return if (onDark) {
    if (d > GlassLargeInkTurn - GlassLargeInkHysteresis) 1 else 0
  } else {
    if (d >= GlassLargeInkTurn + GlassLargeInkHysteresis) 1 else 0
  }
}

// ------------------------------------------------------------------------------------------------------------
// L'inseguitore che non riparte da fermo e l'inchiostro dei grandi sul corpo (G1)
// ------------------------------------------------------------------------------------------------------------

/**
 * `ωT` di una molla con smorzamento critico che su un gradino arriva al 99,5% in `T`: `(1 + x)·e^(−x) = 0,005` dà
 * `x ≈ 7,43`. Con `T` = 1500 ms (il lato di un grande, R4 A6: «da 143 a 48 in ≈1,5 s») a metà tempo è all'88%.
 */
internal const val GlassChaseSettleOmegaT: Float = 7.43f

/** Il passo più lungo che un inseguitore accetta fra due fotogrammi: un fotogramma perso non fa saltare il valore. */
internal const val GlassChaseMaxStepMillis: Long = 64L

/** Sotto questa distanza dal bersaglio (mezzo livello su 255) e questa velocità (unità al secondo) è arrivato. */
internal const val GlassChaseRest: Float = 0.002f
internal const val GlassChaseRestVelocity: Float = 0.02f

/**
 * Un inseguitore che **non riparte da fermo** (G1, rilievo A-R1): una molla con smorzamento critico, risolta in forma
 * chiusa a ogni passo (esatta per qualunque passo, mai instabile), che tiene posizione **e velocità** quando il bersaglio
 * cambia. Su un gradino arriva al 99,5% in [settleMillis] senza oscillare; su una rampa di bersagli (letture ogni
 * 100–150 ms di uno sfondo che cambia senza fermarsi) insegue con un ritardo costante di `2·v/ω`: con il lato di un
 * grande (1500 ms) e una fascia che sale di 0,125 al secondo, ≈0,05 di quota. Il `tween` che ripartiva a ogni lettura,
 * con la sua pendenza nulla all'avvio, restava indietro di ≈0,45.
 *
 * Pura: il tempo lo dà chi chiama ([step]). Il valore è uno stato di snapshot, letto in disegno dalla ricetta.
 */
@Stable
internal class GlassChase(settleMillis: Int) {
  private var omega: Float = omegaFor(settleMillis)

  private fun omegaFor(settleMillis: Int): Float = GlassChaseSettleOmegaT / (settleMillis.coerceAtLeast(1) / 1000f)

  /**
   * M6b: da adesso arriva in [settleMillis] invece del tempo con cui e' nato, da dove si trova e con la velocita' che ha
   * (il lato di un pannello appena nato da un tasto, che raggiunge il suo in [GlassLiquidAdaptiveMillis]).
   */
  fun retime(settleMillis: Int) {
    omega = omegaFor(settleMillis)
  }

  /** Il valore adesso. */
  var value: Float by mutableFloatStateOf(0f)
    private set

  /** La velocità adesso, in unità al secondo. */
  var velocity: Float = 0f
    private set

  /** Dove sta andando. */
  var target: Float = 0f
    private set

  /** Vero se è arrivato e fermo. */
  val settled: Boolean
    get() = abs(value - target) <= GlassChaseRest && abs(velocity) <= GlassChaseRestVelocity

  /** Va subito a [to], fermo. */
  fun snap(to: Float) {
    value = to
    target = to
    velocity = 0f
  }

  /** Cambia il bersaglio senza toccare posizione e velocità. */
  fun aim(to: Float) {
    target = to
  }

  /** Avanza di [dtMillis]. */
  fun step(dtMillis: Long) {
    if (dtMillis <= 0L) return
    if (settled) {
      if (value != target) value = target
      velocity = 0f
      return
    }
    val t = dtMillis / 1000f
    val e = value - target
    val k = velocity + omega * e
    val decay = exp(-omega * t)
    val nextE = (e + k * t) * decay
    val nextV = (velocity - omega * k * t) * decay
    value = target + nextE
    velocity = nextV
    if (settled) {
      value = target
      velocity = 0f
    }
  }
}

/**
 * La luminanza relativa del corpo in cui l'inchiostro chiaro e quello scuro hanno lo stesso contrasto:
 * `√((Lscuro + 0,05)·(Lchiaro + 0,05)) − 0,05` con gli inchiostri del giro ([FluidGlassInkOnLight] e
 * [FluidGlassInkOnDark]): ≈0,18, cioè ≈0,46 in luma codificata (≈118 su 255).
 */
internal val GlassLargeInkEqualContrastLuma: Float = run {
  fun lin(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
  fun rel(c: Color) = 0.2126f * lin(c.red) + 0.7152f * lin(c.green) + 0.0722f * lin(c.blue)
  val equal = sqrt((rel(FluidGlassInkOnLight) + 0.05f) * (rel(FluidGlassInkOnDark) + 0.05f)) - 0.05f
  // Da luminanza relativa a luma codificata, la stessa scala in cui la ricetta mescola i veli.
  if (equal <= 0.0031308f) equal * 12.92f else 1.055f * equal.pow(1f / 2.4f) - 0.055f
}

/** La luma codificata di un colore, coi pesi dei veli della ricetta. L'alfa non conta. */
private fun glassLuma(color: Color): Float = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue

/** Metà della fascia (in luma codificata) in cui l'inchiostro di un grande non cambia: ≈8 livelli per parte. */
internal const val GlassLargeInkBodyHysteresis: Float = 0.03f

/**
 * Il corpo di un grande adesso, in luma codificata (0..1), stimato come lo mescola la ricetta (G1, rilievo A-R6): il
 * velo chiaro (col pavimento del velo, `lightFloor`) e il velo scuro dei grandi (col suo soffitto, `darkCeiling`) sopra
 * lo sfondo di luminanza media [backdrop], mescolati per il lato continuo [darkness]. Non è il pixel del corpo (la
 * smerigliatura, l'ombra e il filo non ci sono): serve a decidere **quando** il contenuto cambia tema, cioè quando il
 * corpo passa il punto in cui i due inchiostri hanno lo stesso contrasto ([GlassLargeInkEqualContrastLuma]). Pura.
 *
 * Con una pellicola fissa ([film]) i veli non ci sono: il corpo è lei sopra lo sfondo, e sul lato scuro si fa più densa
 * del suo colore quanto chiede la ricetta ([glassFilmCeilingAlpha]). Una pellicola chiara resta chiara anche sopra il nero.
 */
internal fun glassLargeBodyLuma(
  backdrop: Float,
  darkness: Float,
  profile: GlassLiquidProfile,
  film: Color = Color.Unspecified,
): Float {
  val b = if (backdrop.isFinite()) backdrop.coerceIn(0f, 1f) else 0f
  val d = if (darkness.isFinite()) darkness.coerceIn(0f, 1f) else 0f
  fun over(veil: Color): Float = glassLuma(veil) * veil.alpha + b * (1f - veil.alpha)
  val adapt = profile.adaptive
  if (film != Color.Unspecified) {
    val dense = film.copy(alpha = max(film.alpha, glassFilmCeilingAlpha(film, b, adapt.darkCeiling)))
    return over(film) + (over(dense) - over(film)) * d
  }
  val light = max(over(profile.lightVeil.color), adapt.lightFloor)
  val dark = over(profile.darkLargeVeil.color).let { if (adapt.darkCeiling < 1f) min(it, adapt.darkCeiling) else it }
  return light + (dark - light) * d
}

/**
 * Dove passa l'inchiostro di un **grande** dalla 4.0 G1: sul suo corpo ([glassLargeBodyLuma]), dove inchiostro chiaro e
 * scuro hanno lo stesso contrasto, con un'isteresi di [GlassLargeInkBodyHysteresis] per parte. Il contenuto cambia tema
 * quando il corpo passa quel punto, non dopo: fino a F2.3c aspettava che il lato continuo (inseguito in 1,5 s) passasse
 * 0,56, e la riga secondaria restava sotto 3:1 per 1,5 s a ogni passaggio. Pura: 1 scuro, 0 chiaro.
 */
internal fun glassLargeInkSideByBody(bodyLuma: Float, onDark: Boolean): Int {
  if (!bodyLuma.isFinite()) return if (onDark) 1 else 0
  return if (onDark) {
    if (bodyLuma < GlassLargeInkEqualContrastLuma + GlassLargeInkBodyHysteresis) 1 else 0
  } else {
    if (bodyLuma <= GlassLargeInkEqualContrastLuma - GlassLargeInkBodyHysteresis) 1 else 0
  }
}

/** Che cosa fa il lato di una superficie col materiale nuovo e la sonda (F2.3b): vedi [glassInkMode]. */
internal enum class GlassInkMode {
  /** Resta del lato del tema: nessun patto dell'inchiostro, o una pellicola fissa. Il velo e l'ombra seguono lo stesso. */
  Theme,

  /** Gira, corpo e inchiostro, con la legge del giro ([GlassFlipLaw]): i piccoli, le barre, la tab bar. */
  Flip,

  /** Scurisce in continuo con la quota di nero, e l'inchiostro passa di lato a metà ([glassLargeInkSide]): i grandi. */
  Continuous,
}

/**
 * La regola, pura (F2.3b). Senza il patto dell'inchiostro ([inkFollows] falso) il vetro non sa di che colore è ciò che
 * gli sta sopra, e resta del tema. Con il patto, un grande ([large]: pannelli, fogli, menu, il pannello laterale)
 * scurisce in continuo; un piccolo gira, salvo che [flipAllowed] sia falso (la pellicola fissa del tasto tinto o della
 * selezione d'accento: il suo colore è la sua informazione).
 */
internal fun glassInkMode(inkFollows: Boolean, large: Boolean, flipAllowed: Boolean): GlassInkMode = when {
  !inkFollows -> GlassInkMode.Theme
  large -> GlassInkMode.Continuous
  flipAllowed -> GlassInkMode.Flip
  else -> GlassInkMode.Theme
}

/**
 * Il lato continuo a cui l'inchiostro di un grande passa di lato: metà. Il contenuto segue la parte più grande del
 * pannello; sopra uno sfondo diviso a metà nessun inchiostro va bene su tutte e due le parti (R4 A6, F2-e in
 * `artifacts/liquid-glass/bench/f2-3b/contrasto.md`).
 */
internal const val GlassLargeInkTurn: Float = 0.5f

/**
 * Metà della fascia in cui l'inchiostro di un grande non cambia (F2.3b): 0,06 di lato continuo, cioè circa sei punti di
 * quota di nero. La quota stimata da una miniatura ferma trema di meno di un punto (`bench/f2-1/probe_stats.md`), e la
 * banda morta delle letture (`GlassReadingDeadBand`) ne toglie già un centesimo.
 */
internal const val GlassLargeInkHysteresis: Float = 0.06f

/**
 * Lo stato adattivo di una superficie radice che porta la sonda [probe]: segue `probe.target` e `probe.stats` e li anima
 * per la ricetta (vedi [GlassAdaptiveState]).
 *
 * @param role il ruolo della superficie: decide se scurisce in continuo (`GlassLiquidAdaptive.continuous`) o gira.
 * @param darkSide il lato del tema (`GlassDefaults.isDarkSurface()`).
 * @param inkFollows se il contenuto di questa superficie segue l'inchiostro del suo lato ([GlassInk]). Solo allora i
 *   piccoli girano e i grandi scuriscono davvero con la quota di nero: un pannello chiaro che scurisce sopra il nero
 *   con il testo scuro del tema lo renderebbe illeggibile (il conto in `artifacts/liquid-glass/bench/f2-2/contrasto.md`).
 * @param flipAllowed falso per un vetro che non deve girare anche se l'inchiostro lo seguirebbe (una pellicola fissa,
 *   come la selezione d'accento).
 * @param large se la superficie scurisce in continuo invece di girare: di serie lo dice il ruolo
 *   (`GlassLiquidAdaptive.continuous`: pannelli, fogli, card); un componente lo può dire da sé (F2.3b: la barra
 *   laterale è `Floating` ma è un pannello laterale, e i pannelli laterali di Apple non girano).
 * @param timing i tempi del giro: di serie [GlassFlipTimings.Swift] (G1), o quelli della manopola di debug `fliptime` (S3).
 */
@Composable
internal fun rememberGlassAdaptiveState(
  probe: GlassProbeState,
  role: GlassRole,
  darkSide: Boolean,
  profile: GlassLiquidProfile = GlassLiquidProfile.Default,
  inkFollows: Boolean = false,
  flipAllowed: Boolean = true,
  timing: GlassFlipTiming = GlassAdaptiveTuning.flipTiming,
  large: Boolean = profile.adaptive.darkensContinuously(role),
  /** G1: nasce dove questo stato è adesso (il tasto da cui parte un menu): vedi [GlassAdaptiveState.adopt]. */
  adoptFrom: GlassAdaptiveState? = null,
  /**
   * M1c2: se [probe] ha già una misura alla nascita, nasce già misurato ([GlassAdaptiveState.seed]). Lo chiede il vetro di
   * un foglio che sale, che usa la misura condivisa del foglio.
   */
  seedFromProbe: Boolean = false,
  /** AD-2: la pellicola fissa della superficie, o `Unspecified` ([GlassAdaptiveState.film]). */
  film: Color = Color.Unspecified,
  /** AD-1: ciò che è dipinto sopra il vetro ([GlassAdaptiveState.cover]). */
  cover: FluidSheetPageVeil? = null,
): GlassAdaptiveState {
  val adaptive = remember(probe, timing) { GlassAdaptiveState(timing) }
  // Il profilo (per la stima del corpo di un grande) e il movimento ridotto si leggono in composizione: valgono per le
  // letture e i giri che vengono dopo.
  if (adaptive.profile != profile) adaptive.profile = profile
  if (adaptive.film != film) adaptive.film = film
  if (adaptive.cover !== cover) adaptive.cover = cover
  adaptive.reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val mode = glassInkMode(inkFollows = inkFollows, large = large, flipAllowed = flipAllowed)
  val continuous = mode == GlassInkMode.Continuous
  val flipping = mode == GlassInkMode.Flip
  val inking = flipping || continuous
  // Il modo si fissa in composizione, non in un effetto: il primo fotogramma deve già stare sul lato del tema (un
  // effetto arriva dopo il primo disegno, e il lato di partenza dello stato è il chiaro).
  val state = remember(adaptive, darkSide, flipping, inking) {
    adaptive.apply {
      reset(darkSide, flipping, inking)
      if (adoptFrom != null && inking) adopt(adoptFrom, continuous)
      if (seedFromProbe) {
        // Letta senza osservarla: la misura che cambia dopo la segue l'effetto qui sotto, non questo blocco.
        Snapshot.withoutReadObservation {
          val target = probe.target
          val stats = probe.stats
          if (target.measured && stats != null) seed(target, stats, darkSide, continuous)
        }
      }
    }
  }
  // Le letture della sonda si seguono fuori dalla composizione: lette qui, ricomporrebbero chi possiede il vetro a ogni
  // lettura (fino a otto volte al secondo mentre lo sfondo scorre).
  LaunchedEffect(state, darkSide, continuous) {
    snapshotFlow { probe.target to probe.stats }
      // Una lettura quasi uguale all'ultima seguita non rianima niente: ogni ripartenza sono 300 ms di fotogrammi e una
      // catena del corpo rifatta a ogni fotogramma, per un cambio che non si vede.
      .distinctUntilChanged { old, new -> glassReadingsAlike(old.first, old.second, new.first, new.second) }
      .collectLatest { (target, stats) -> state.follow(target, stats, darkSide, continuous) }
  }
  LaunchedEffect(state, darkSide, flipping, inking) {
    if (!inking) return@LaunchedEffect
    snapshotFlow { state.wanted(probe.target) }.collectLatest { wanted ->
      state.turn(wanted, darkSide) { Snapshot.withoutReadObservation { probe.target.luminance } }
    }
  }
  return state
}

/**
 * M1b · Oltre quanto, dal primo disegno senza misura, la **prima** lettura di un grande arriva tardi: il vetro si è già
 * visto sul lato del tema, e il suo lato continuo (lo scurimento) la insegue invece di saltarle addosso (vedi
 * [GlassAdaptiveState.follow]). Una lettura che arriva con il vetro (la sonda chiede al primo posizionamento, il lettore
 * risponde in 10–30 ms: due o tre fotogrammi, il quarto o il quinto dopo un primo fotogramma caro) resta sotto e decide
 * subito come prima; il foglio di condivisione che sale sopra il visore la riceve a ~350 ms (la sonda tace mentre il
 * vetro vola, poi aspetta 100 ms di quiete).
 */
internal const val GlassAdaptiveLateFirstReadingMillis: Long = 150L

/**
 * M3c · Quanto aspetta il gruppo di un contenitore prima di lasciare il soffitto del velo dei grandi quando non è più a
 * cavallo di un confine ([GlassAdaptiveState.groupHoldsSide]): la media del filtro del lato (200 ms). Una lettura isolata
 * non lo fa uscire; per entrarci non aspetta.
 */
internal const val GlassHoldReleaseMillis: Long = 200L

/**
 * Quanto può cambiare una lettura della sonda senza che il materiale la insegua (F2.3): un centesimo di luminanza e di
 * deviazione, due di trama e di colore. Sotto, il corpo cambia di meno di un livello su 255.
 */
internal const val GlassReadingDeadBand: Float = 0.01f

/**
 * Vero se due letture della sonda chiedono lo stesso materiale, a meno di [GlassReadingDeadBand]: stesso stato di
 * misura, stesso lato, stessi numeri entro la banda. Pura. La media del filtro (`smoothedLuminance`) non conta: decide il
 * lato, e il lato è già confrontato.
 */
internal fun glassReadingsAlike(
  a: GlassAdaptiveTarget,
  aStats: GlassBackdropStats?,
  b: GlassAdaptiveTarget,
  bStats: GlassBackdropStats?,
  band: Float = GlassReadingDeadBand,
): Boolean {
  if (a.measured != b.measured || a.dark != b.dark) return false
  if (!a.measured) return true
  if ((aStats == null) != (bStats == null)) return false
  fun near(x: Float, y: Float, tolerance: Float) = x == y || abs(x - y) < tolerance
  if (!near(a.luminance, b.luminance, band) || !near(a.texture, b.texture, 2f * band)) return false
  if (a.color != b.color && (!near(a.color.red, b.color.red, 2f * band) ||
      !near(a.color.green, b.color.green, 2f * band) || !near(a.color.blue, b.color.blue, 2f * band))
  ) {
    return false
  }
  if (aStats != null && bStats != null) {
    if (!near(aStats.luminance, bStats.luminance, band) || !near(aStats.deviation, bStats.deviation, band)) return false
    // AD-4: il fondo più scuro sotto una pellicola chiara ([GlassAdaptiveState.filmGround]) viene dalla cella più scura.
    val aDark = aStats.darkestCell
    val bDark = bStats.darkestCell
    if (aDark.isNaN() != bDark.isNaN() || !aDark.isNaN() && !near(aDark, bDark, band)) return false
  }
  return true
}

// ------------------------------------------------------------------------------------------------------------
// L'inchiostro che segue il lato (F2.3)
// ------------------------------------------------------------------------------------------------------------

/**
 * Il patto fra un vetro e il contenuto che ci sta sopra: il contenuto **segue l'inchiostro** del lato del vetro.
 *
 * Lo crea il componente che possiede sia il vetro sia il contenuto ([rememberGlassInk]), lo passa alla superficie, e
 * avvolge il contenuto in [GlassInkContent]. Solo con questo patto un vetro gira (vedi [rememberGlassAdaptiveState]):
 * la superficie lega qui il suo stato quando ha una sonda, e lo slega quando non l'ha più (vetro di prima, annidato,
 * sotto Android 13).
 */
@Stable
internal class GlassInk(
  /**
   * Se il contenuto è quello di un pannello **grande** che scurisce in continuo (F2.3b), o null: lo dice il ruolo della
   * superficie (`GlassLiquidAdaptive.continuous`). Un componente lo dice da sé quando il ruolo non basta (la barra
   * laterale, `Floating` ma pannello laterale).
   */
  val large: Boolean? = null,
) {
  /** Lo stato della superficie che gira, o null se non gira. Scritto in composizione dalla superficie. */
  var state: GlassAdaptiveState? by mutableStateOf(null)
    private set

  // AD-6 · Solo il pannello delle azioni. Anche l'avviso è Modal con pellicola fissa.
  private var menuPanel = false

  companion object {
    fun menu(): GlassInk = GlassInk().apply { menuPanel = true }
  }

  fun samplesMenu(role: GlassRole, dark: Boolean, tint: GlassTint): Boolean =
    menuPanel && role == GlassRole.Modal && !dark && glassTintLiquidMode(tint) == GlassTintMode.Fixed

  /** AD-1: la pagina che il componente dipinge sopra il vetro, se c'è ([GlassAdaptiveState.cover]). Scritta in composizione. */
  var cover: FluidSheetPageVeil? by mutableStateOf(null)

  /** L'inchiostro scelto insieme alla tinta del controllo, indipendente dal lato del gruppo. */
  var selectedTintInk: Color by mutableStateOf(Color.Unspecified)

  /** Il lato del tema della superficie. */
  var darkSide: Boolean by mutableStateOf(false)
    private set

  /**
   * La superficie ha una sonda e il suo stato: il contenuto segue [state]. Chiamata in composizione dalla superficie,
   * prima che il contenuto si componga: scrive solo se cambia qualcosa.
   */
  fun bind(state: GlassAdaptiveState, darkSide: Boolean) {
    if (this.state !== state) this.state = state
    if (this.darkSide != darkSide) this.darkSide = darkSide
  }

  /** La superficie non misura (vetro di prima, annidata, senza sonda): il contenuto resta col suo inchiostro. */
  fun unbind() {
    if (state != null) state = null
  }
}

/** Un [GlassInk] che vive quanto il componente. [large]: vedi [GlassInk.large]. */
@Composable
internal fun rememberGlassInk(large: Boolean? = null): GlassInk = remember(large) { GlassInk(large) }

/**
 * Lo stato adattivo del vetro che ospita questo contenuto, per i vetri **annidati** dentro di lui: prendono il lato dal
 * suo, in continuo, invece di misurare lo sfondo che non vedono (3.9). Lo fornisce [GlassInkContent].
 */
internal val LocalGlassAdaptiveHost: ProvidableCompositionLocal<GlassAdaptiveState?> = staticCompositionLocalOf { null }

/**
 * La dissolvenza dell'inchiostro del vetro che contiene (F2.3b), da leggere **in disegno**: uno a riposo, zero nel
 * fotogramma in cui l'inchiostro cambia lato. Il contenuto disegnato nel nodo del vetro la riceve già; serve a ciò che il
 * vetro mostra senza disegnarlo nel suo contenuto: la riga d'accento nascosta della tab bar, che il puck campiona da un
 * suo layer. Fuori da un vetro col patto, sempre uno. Lo fornisce [GlassInkContent].
 */
internal val LocalGlassInkFade: ProvidableCompositionLocal<() -> Float> = staticCompositionLocalOf { NoInkFade }

private val NoInkFade: () -> Float = { 1f }

/**
 * Un ospite che sta **sullo stesso fondale** dei vetri che ospita (4.0, F2.3c): la barra in alto di una schermata, la
 * cui striscia legge la pagina sotto la barra, e i tasti che stanno sulla striscia. I tasti ospitati prendono da lui
 * il lato **e la misura** (la pagina sotto la barra è anche quella sotto di loro), e il loro contenuto svanisce e
 * risale con la sua dissolvenza ([fade], in disegno): non sta dentro un vetro che lo dissolve per loro.
 *
 * Diverso dall'ospite di un foglio o di un pop-up ([LocalGlassAdaptiveHost] e basta): lì il vetro annidato sta sul
 * materiale dell'ospite, non sulla pagina, e prende solo il lato.
 */
internal class GlassSharedHost(val fade: () -> Float)

/** Vedi [GlassSharedHost]. Null fuori da una barra che lo fornisce. */
internal val LocalGlassSharedHost: ProvidableCompositionLocal<GlassSharedHost?> = staticCompositionLocalOf { null }

/**
 * AD-5 (E-179) · Il fondo di riferimento per il testo con una pellicola chiara fissa (il menu dal tasto, il
 * contestuale, l'avviso): [GlassAdaptiveState.filmInkGround]. Lo mette [GlassInkContent]; `Unspecified` altrove. Chi lo legge
 * scurisce un colore del minimo che serve per 4,5:1 su quel fondo ([fluidInkOnFilmGround]), e lo lascia com'è se basta.
 */
internal val LocalFluidFilmGround = compositionLocalOf { Color.Unspecified }

/** 4,5:1 (WCAG 1.4.3) sul fondo di [LocalFluidFilmGround], con un margine per l'arrotondamento dei pixel. */
internal const val FluidFilmGroundContrast = 4.55f

/**
 * AD-4 · I gradini del fondo di [LocalFluidFilmGround]: il lato (la quota di nero) a ottavi, la cella più scura a
 * sedicesimi. Pochi, perché ogni gradino ricompone il testo e ne cambia il colore mentre lo sfondo si muove.
 */
internal const val FluidFilmGroundSideSteps = 8f
internal const val FluidFilmGroundLevelSteps = 16f

/**
 * Lo stesso per il messaggio di un avviso: è un testo piccolo e sottile, e i suoi pixel più scuri non arrivano al colore
 * pieno (sul telefono 4,43 misurati contro 4,55 calcolati). Sopra una pagina bianca il messaggio sta già a ≈4,8.
 */
internal const val FluidFilmGroundMessageContrast = 4.75f

/** [ink] col contrasto [target] su [ground] (opaco): com'è se basta, se no verso il nero (o il bianco) del minimo. */
internal fun fluidInkOnFilmGround(ink: Color, ground: Color, target: Float = FluidFilmGroundContrast): Color {
  if (!ground.isSpecified || !ink.isSpecified) return ink
  fun ratio(candidate: Color) = fluidContrastRatio(candidate.compositeOver(ground), ground)
  if (ratio(ink) >= target) return ink
  val toward = if (fluidContrastRatio(Color.Black, ground) >= fluidContrastRatio(Color.White, ground)) Color.Black else Color.White
  for (step in 1..50) {
    val candidate = lerp(ink, toward, step / 50f)
    if (ratio(candidate) >= target) return candidate
  }
  return toward
}

/**
 * Il contenuto di un vetro che segue l'inchiostro [ink]: `LocalContentColor` del lato del vetro ([themeInk] sul lato
 * del tema, al pixel di oggi; dall'altro lato [FluidGlassInkOnLight] o [FluidGlassInkOnDark]),
 * [LocalFluidGlassAppearance] e [LocalGlassAdaptiveHost]. La struttura non cambia mai, legato o no: il contenuto non
 * perde stato quando la superficie trova (o perde) la sonda.
 *
 * **Il tema del lato del vetro** (F2.3b). Quando l'inchiostro è dall'altro lato del tema, dentro il vetro c'è anche lo
 * schema di colori di quel lato, con lo stesso accento ([LocalFluidThemeSides], da `FluidTheme`), e
 * `LocalFluidSurfaceSide` dice quel lato: così segue anche il contenuto che legge `MaterialTheme.colorScheme` (il testo
 * di un foglio, una riga di un menu, la voce scelta della tab bar), non solo chi legge `LocalContentColor`. Cambia
 * **una volta per attraversamento**, nel fotogramma in cui il contenuto è trasparente (la dissolvenza la fa la
 * superficie in disegno, `glassContentFade`): mai una ricomposizione per fotogramma, mai un fotogramma col testo del
 * lato sbagliato ([GlassAdaptiveState.inkAlpha]). Il `MaterialTheme` c'è sempre, girato o no, perché la struttura non
 * cambi; lo stile del testo e l'indicazione di chi sta fuori passano com'erano (`MaterialTheme` li rimetterebbe di
 * serie). Fuori da `FluidTheme` resta solo l'inchiostro.
 *
 * Un colore scritto dall'app (un `tint`, un `color` passato a mano) resta quello dell'app: chi vuole seguire il vetro
 * legge [LocalFluidGlassAppearance].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GlassInkContent(ink: GlassInk, themeInk: Color, content: @Composable () -> Unit) {
  val state = ink.state
  val darkSide = ink.darkSide
  val onDark = state?.inkOnDark ?: darkSide
  val flipped = state != null && onDark != darkSide
  val color = when {
    ink.selectedTintInk.isSpecified -> ink.selectedTintInk
    !flipped -> themeInk
    onDark -> FluidGlassInkOnDark
    else -> FluidGlassInkOnLight
  }
  // Un vetro che non gira (annidato, di prima, senza sonda) lascia passare l'aspetto e l'ospite di chi lo contiene.
  val appearance = state?.appearance ?: LocalFluidGlassAppearance.current
  val host = state ?: LocalGlassAdaptiveHost.current
  if (state != null) SideEffect { state.noteComposedInk(onDark) }
  val sides = LocalFluidThemeSides.current
  val scheme = if (flipped && sides != null) sides.scheme(onDark) else MaterialTheme.colorScheme
  val side = if (flipped) onDark else LocalFluidSurfaceSide.current
  val textStyle = LocalTextStyle.current
  val indication = LocalIndication.current
  val fade = remember(state) { if (state == null) NoInkFade else { { state.inkAlpha() } } }
  MaterialTheme(
    colorScheme = scheme,
    motionScheme = MaterialTheme.motionScheme,
    shapes = MaterialTheme.shapes,
    typography = MaterialTheme.typography,
  ) {
    CompositionLocalProvider(
      LocalTextStyle provides textStyle,
      LocalIndication provides indication,
      LocalContentColor provides color,
      LocalFluidSurfaceSide provides side,
      LocalFluidGlassAppearance provides appearance,
      LocalGlassAdaptiveHost provides host,
      LocalGlassInkFade provides fade,
      LocalFluidFilmGround provides (state?.filmInkGround ?: Color.Unspecified),
      content = content,
    )
  }
}
