package dev.antigravity.fluidengine.ui.theme

import android.content.res.Resources
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Warning

// ================================================================================================================
// R39 · M-157 · I colori dei toni, pubblici
//
// Fino alla R38 i colori dei sei toni di `FluidTone` nascevano in una funzione privata di FluidComponents.kt: un'app che
// voleva l'arancio dell'avviso (la barra della quota quasi piena di Pampa Mail) doveva prenderlo dall'icona d'avviso
// dell'engine, o scriverlo a mano. Adesso li legge da qui: `fluidToneColors()` dentro la composizione,
// `fluidToneColorsFor(colorScheme, isDark)` fuori (un widget, una prova).
//
// I valori sono quelli di sempre: questo file li mette in un posto solo e li dichiara, non li cambia.
// ================================================================================================================

/**
 * Il colore di un tono e quello che gli sta sopra e sotto. Si legge da [fluidToneColors] o da [FluidToneColors.get].
 *
 * - [color]: il colore del tono, per un segno, una barra, un'icona o un titolo. Fa almeno 3:1 su ogni superficie del tema
 *   (WCAG 1.4.11, i segni) e almeno 4,5:1 sul [container] per `Success` e `Warning`.
 * - [onColor]: il testo o l'icona **sopra un riempimento pieno** di [color] (una barra col numero dentro, un badge
 *   pieno). Fa almeno 4,5:1 su [color] (WCAG 1.4.3, il testo piccolo), in chiaro, in scuro e in AMOLED.
 * - [container]: il velo tenue del tono, il fondo di una pillola o di una piastrella.
 * - [onContainer]: il testo **sopra il [container]** e sulle card che lo portano. Fa almeno 4,5:1. Coincide con [color] per
 *   tutti i toni che ci arrivano già; per `Danger` il rosso di `error` non arriva a 4,5:1 su almeno uno di quei fondi (la prova lo misura nei tre temi), quindi qui sta un rosso
 *   appena più scuro (tema chiaro) o più chiaro (scuro): [color] resta il rosso di sempre, e i componenti dell'engine
 *   continuano a usare quello.
 */
@Immutable
class FluidToneColor internal constructor(
  val color: Color,
  val onColor: Color,
  val container: Color,
  val onContainer: Color,
) {
  override fun equals(other: Any?): Boolean =
    this === other || (
      other is FluidToneColor && color == other.color && onColor == other.onColor &&
        container == other.container && onContainer == other.onContainer
      )

  override fun hashCode(): Int {
    var result = color.hashCode()
    result = 31 * result + onColor.hashCode()
    result = 31 * result + container.hashCode()
    result = 31 * result + onContainer.hashCode()
    return result
  }

  override fun toString(): String = "FluidToneColor(color=$color, onColor=$onColor, container=$container, onContainer=$onContainer)"
}

/**
 * I colori dei sei toni di [FluidTone], come li disegnano i componenti dell'engine nel tema in cui sono letti (chiaro,
 * scuro o AMOLED: il lato lo decide il tema, come per il resto del vetro). I quattro dei messaggi sono [info] (informazione),
 * [warning] (avviso), [danger] (errore) e [success] (successo); [primary] segue l'accento e [neutral] la superficie.
 *
 * ```
 * val tones = fluidToneColors()
 * Box(Modifier.background(tones.warning.color)) { Text("92%", color = tones.warning.onColor) }
 * val bar = fluidToneColors()[FluidTone.Danger].color
 * ```
 *
 * Un `Danger` o un `Warning` dell'app si legge da qui, non da un esadecimale scritto a mano: se il tema cambia, cambiano
 * insieme alle icone d'avviso, ai badge e ai messaggi dell'engine.
 */
@Immutable
class FluidToneColors internal constructor(
  val primary: FluidToneColor,
  val success: FluidToneColor,
  val warning: FluidToneColor,
  val danger: FluidToneColor,
  val info: FluidToneColor,
  val neutral: FluidToneColor,
) {
  /** I colori di un tono. */
  operator fun get(tone: FluidTone): FluidToneColor = when (tone) {
    FluidTone.Primary -> primary
    FluidTone.Success -> success
    FluidTone.Warning -> warning
    FluidTone.Danger -> danger
    FluidTone.Info -> info
    FluidTone.Neutral -> neutral
  }

  override fun equals(other: Any?): Boolean =
    this === other || (
      other is FluidToneColors && primary == other.primary && success == other.success && warning == other.warning &&
        danger == other.danger && info == other.info && neutral == other.neutral
      )

  override fun hashCode(): Int {
    var result = primary.hashCode()
    result = 31 * result + success.hashCode()
    result = 31 * result + warning.hashCode()
    result = 31 * result + danger.hashCode()
    result = 31 * result + info.hashCode()
    result = 31 * result + neutral.hashCode()
    return result
  }

  override fun toString(): String =
    "FluidToneColors(primary=$primary, success=$success, warning=$warning, danger=$danger, info=$info, neutral=$neutral)"
}

/**
 * I colori dei toni nel tema in scope: [MaterialTheme.colorScheme] e il lato (chiaro o scuro) che il tema ha scelto per
 * questo punto della composizione, come [GlassDefaults.isDarkSurface]. Il tema AMOLED è un lato scuro con le superfici
 * nere: ha i colori dello scuro.
 */
@Composable
fun fluidToneColors(): FluidToneColors {
  val scheme = MaterialTheme.colorScheme
  val dark = GlassDefaults.isDarkSurface()
  return remember(scheme, dark) { fluidToneColorsFor(scheme, dark) }
}

/** I colori di un solo tono nel tema in scope: lo stesso di `fluidToneColors()[tone]`, senza calcolare gli altri cinque. */
@Composable
fun fluidToneColor(tone: FluidTone): FluidToneColor {
  val scheme = MaterialTheme.colorScheme
  val dark = GlassDefaults.isDarkSurface()
  return remember(tone, scheme, dark) { fluidToneColorFor(tone, scheme, dark) }
}

/**
 * I colori dei toni di un [colorScheme] e del suo lato ([isDark]), senza composizione: per chi non ha un tema in scope (un
 * widget con `fluidColorScheme(settings, isDark)`, una prova). È la stessa regola di [fluidToneColors].
 */
fun fluidToneColorsFor(colorScheme: ColorScheme, isDark: Boolean): FluidToneColors = FluidToneColors(
  primary = fluidToneColorFor(FluidTone.Primary, colorScheme, isDark),
  success = fluidToneColorFor(FluidTone.Success, colorScheme, isDark),
  warning = fluidToneColorFor(FluidTone.Warning, colorScheme, isDark),
  danger = fluidToneColorFor(FluidTone.Danger, colorScheme, isDark),
  info = fluidToneColorFor(FluidTone.Info, colorScheme, isDark),
  neutral = fluidToneColorFor(FluidTone.Neutral, colorScheme, isDark),
)

internal fun fluidToneColorFor(tone: FluidTone, scheme: ColorScheme, isDark: Boolean): FluidToneColor {
  val (container, color) = when (tone) {
    FluidTone.Primary -> scheme.primaryContainer to scheme.onPrimaryContainer
    // Verde: lo scuro scuro con la foglia chiara, il chiaro pallido col pino.
    FluidTone.Success -> if (isDark) Color(0xFF0F2D1D) to Color(0xFF81C784) else Color(0xFFE8F5E9) to Color(0xFF1B5E20)
    // F8.40 (M-11, Pampa Mail): in chiaro l'arancio e' #B64000, la stessa tinta di #E65100 (21 gradi) piu' scura quanto
    // basta per 4,5:1 su ogni superficie chiara che lo porta: 5,1:1 sul suo contenitore, 4,5:1 sulla card in evidenza
    // anche con l'accento piu' scuro. #E65100 stava fra 3,0 e 3,8:1. Lo scuro non cambia.
    FluidTone.Warning -> if (isDark) Color(0xFF332000) to Color(0xFFFFB74D) else Color(0xFFFFF3E0) to Color(0xFFB64000)
    // Il colore e' `error`, non `onErrorContainer`: questo colore va sulla piastrella di una riga e sul suo occhiello,
    // sopra il gruppo, e `onErrorContainer` sul chiaro e' un bruno quasi nero. Una verifica o una nota disciplinare
    // finivano con la piastrella grigio scuro accanto al badge rosso della stessa riga: due segni per la stessa cosa,
    // di due colori diversi.
    FluidTone.Danger -> scheme.errorContainer to scheme.error
    FluidTone.Info -> scheme.secondaryContainer to scheme.onSecondaryContainer
    FluidTone.Neutral -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
  }
  // Il testo sul contenitore si legge anche sulla card in evidenza, sulla superficie e sul fondo che lo portano. Una superficie
  // trasparente (un'app che dipinge un'immagine dietro le pagine) non e' un fondo da misurare: sarebbe nera.
  val grounds = listOf(container, scheme.surfaceContainerHigh, scheme.surface, scheme.background).filter { it.alpha >= 1f }
  return FluidToneColor(
    color = color,
    onColor = fluidLegibleInk(color),
    container = container,
    onContainer = fluidToneInkOn(color, grounds, isDark),
  )
}

/** Il rapporto di contrasto fra due colori opachi (WCAG 2.x). */
private fun toneContrast(a: Color, b: Color): Float {
  val la = a.luminance()
  val lb = b.luminance()
  return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/**
 * [ink] se fa almeno 4,5:1 su ogni fondo; altrimenti la tinta di [ink] spostata verso il nero (chiaro) o verso il bianco
 * (scuro), a passi del 2%, fino al primo valore che ci arriva. Non cambia il tono del colore: lo scurisce o lo schiarisce.
 */
private fun fluidToneInkOn(ink: Color, grounds: List<Color>, isDark: Boolean): Color {
  fun reads(candidate: Color) = grounds.all { toneContrast(candidate, it) >= FluidLegibleInkMinContrast }
  if (reads(ink)) return ink
  val toward = if (isDark) Color.White else Color.Black
  for (step in 1..50) {
    val candidate = lerp(ink, toward, step / 50f)
    if (reads(candidate)) return candidate
  }
  return toward
}

// ----------------------------------------------------------------------------------------------------------------
// M-153 · L'icona di serie di un messaggio, e il suo nome per TalkBack
// ----------------------------------------------------------------------------------------------------------------

/** L'icona di serie di un tono in un messaggio: l'informazione, l'avviso, l'errore, il successo; nessuna per gli altri due. */
internal fun fluidToneIcon(tone: FluidTone): ImageVector? = when (tone) {
  FluidTone.Info -> FluidIcons.Info
  FluidTone.Warning -> FluidIcons.Warning
  FluidTone.Danger -> FluidIcons.Error
  FluidTone.Success -> FluidIcons.CheckCircle
  FluidTone.Primary, FluidTone.Neutral -> null
}

/**
 * R39 · M-153 · I nomi dei toni, che TalkBack legge sull'icona di serie di [FluidInlineMessage] («Avviso, Rete lenta, …»).
 * Di serie (F8.53) seguono la lingua del telefono come il resto delle parole dell'engine: italiano se è italiano, altrimenti
 * inglese. `FluidToneStrings()` resta l'italiano, [english] l'inglese, [fromResources] legge le risorse `fluid_tone_*`
 * (`values/` e `values-it/`: un'app che aggiunge `values-fr/` con quei nomi li vede qui).
 */
@Immutable
data class FluidToneStrings(
  /** Il tono `Info`. */
  val information: String = "Informazione",
  /** Il tono `Warning`. */
  val warning: String = "Avviso",
  /** Il tono `Danger`. */
  val error: String = "Errore",
  /** Il tono `Success`. */
  val success: String = "Successo",
) {
  /** Il nome del tono, o `null` per quelli che non hanno un'icona di serie. */
  internal fun nameOf(tone: FluidTone): String? = when (tone) {
    FluidTone.Info -> information
    FluidTone.Warning -> warning
    FluidTone.Danger -> error
    FluidTone.Success -> success
    FluidTone.Primary, FluidTone.Neutral -> null
  }

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidToneStrings() }, { english() })

    /** Le parole di una lingua: `FluidToneStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidToneStrings = ByLanguage.of(language)

    /** Le stesse parole in inglese. */
    fun english(): FluidToneStrings = FluidToneStrings(
      information = "Information",
      warning = "Warning",
      error = "Error",
      success = "Success",
    )

    /** Le parole nelle risorse Android (`fluid_tone_information`, `fluid_tone_warning`, `fluid_tone_error`, `fluid_tone_success`). */
    fun fromResources(resources: Resources): FluidToneStrings = FluidToneStrings(
      information = resources.getString(R.string.fluid_tone_information),
      warning = resources.getString(R.string.fluid_tone_warning),
      error = resources.getString(R.string.fluid_tone_error),
      success = resources.getString(R.string.fluid_tone_success),
    )
  }
}

/**
 * I nomi dei toni nella lingua in scope: le risorse del telefono, se la lingua è quella che Android ha scelto per le
 * risorse; la lista di [FluidToneStrings] se l'app ha imposto un'altra lingua con `LocalFluidLanguage`. Come `LocalFluidLabels`.
 */
@Composable
internal fun fluidToneStrings(): FluidToneStrings {
  val context = LocalContext.current
  val resources = LocalResources.current
  val configuration = LocalConfiguration.current
  val language = fluidLanguage()
  return remember(language, configuration, context, resources) {
    if (language != FluidLanguage.of(context)) FluidToneStrings.of(language) else FluidToneStrings.fromResources(resources)
  }
}
