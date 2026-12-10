package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.sp

/**
 * F8.79 (M-94, Pampa Mail) · Da questa scala del testo in su le voci delle barre laterali e del pannello vanno a capo
 * (fino a [FluidSidebarWrapLines] righe) invece di tagliarsi con i puntini: 130%, la stessa soglia delle voci del menu
 * (F8.71, M-80). Sotto, la voce e' quella di sempre: una riga.
 */
internal const val FluidSidebarLargeTextScale: Float = 1.3f

/** Le righe che una voce di barra laterale prende col testo grande: tre, come le voci del menu. */
internal const val FluidSidebarWrapLines: Int = 3

/** Quante righe prende l'etichetta di una voce di barra laterale alla scala del testo [fontScale]: una, o tre col testo grande. Pura. */
internal fun fluidSidebarWrapLines(fontScale: Float): Int =
  if (fontScale >= FluidSidebarLargeTextScale) FluidSidebarWrapLines else 1

/**
 * F8.79 (M-94) · La taglia (in sp) alla quale **la parola piu' lunga sta su una riga** larga [availablePx], senza essere
 * spezzata a meta'. Pura: [widthOf] dice quanto e' larga una parola a una certa taglia (in pixel).
 *
 * - **Non rimpicciolisce mai al 100%**: con [fontScale] a 1 o meno la taglia e' quella data, e una parola piu' larga della
 *   riga si spezza come prima. Il rimedio e' per il testo grande.
 * - **Non scende sotto la taglia del 100%** ([fontSizeSp] diviso [fontScale]): il testo grande resta piu' grande di quello
 *   di serie, anche se per un nome molto lungo la parola non ci sta.
 * - **Solo quanto basta**: se la parola piu' lunga ci sta gia', la taglia e' quella data.
 *
 * La larghezza di una parola cresce con la taglia, ma non a rigore (l'arrotondamento dei glifi): si misura di nuovo e si
 * stringe ancora, al piu' tre volte.
 */
internal fun fluidFitWordSize(
  words: List<String>,
  fontSizeSp: Float,
  fontScale: Float,
  availablePx: Int,
  widthOf: (word: String, sizeSp: Float) -> Float,
): Float {
  if (fontScale <= 1f || availablePx <= 0 || words.isEmpty() || fontSizeSp <= 0f) return fontSizeSp
  val floor = fontSizeSp / fontScale
  var size = fontSizeSp
  repeat(4) {
    val widest = words.maxOf { widthOf(it, size) }
    if (widest <= availablePx) return size
    if (size <= floor) return floor
    size = maxOf(floor, size * availablePx / widest * 0.99f)
  }
  return size
}

/** Le parole di un'etichetta: quello che sta fra gli spazi. Una parola sola resta una parola sola. */
internal fun fluidWordsOf(text: String): List<String> = text.split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * F8.79 (M-94) · Lo stile di [style] alla taglia che fa stare su una riga larga [availablePx] la parola piu' lunga di
 * [labels] ([fluidFitWordSize]): lo stesso stile, rimpicciolito quanto serve, mai sotto la taglia del 100%. Con piu'
 * etichette (le schede del rail) vale la piu' stretta, cosi' le schede restano della stessa taglia. Uno stile senza
 * taglia in `sp` resta com'e'.
 */
internal fun fluidFitWordStyle(
  measurer: TextMeasurer,
  labels: List<String>,
  style: TextStyle,
  availablePx: Int,
  density: Density,
): TextStyle {
  if (density.fontScale <= 1f || style.fontSize.type != TextUnitType.Sp) return style
  val words = labels.flatMap(::fluidWordsOf)
  val size = fluidFitWordSize(words, style.fontSize.value, density.fontScale, availablePx) { word, sizeSp ->
    measurer.measure(word, style.copy(fontSize = sizeSp.sp), softWrap = false, maxLines = 1).size.width.toFloat()
  }
  if (size == style.fontSize.value) return style
  val ratio = size / style.fontSize.value
  val lineHeight = if (style.lineHeight.type == TextUnitType.Sp) TextUnit(style.lineHeight.value * ratio, TextUnitType.Sp) else style.lineHeight
  return style.copy(fontSize = size.sp, lineHeight = lineHeight)
}

/**
 * F8.79 (M-94) · L'etichetta di una voce di barra laterale **col testo grande**: va a capo a parola intera (fino a
 * [maxLines] righe, poi i puntini; TalkBack legge sempre il testo intero) e, se la parola piu' lunga non ci sta nella
 * larghezza che la riga le da', il testo si rimpicciolisce quanto basta, mai sotto la taglia del 100%
 * ([fluidFitWordStyle]): nessuna parola spezzata a meta', come in una lista di iOS.
 *
 * Si usa solo dove la scala e' alta ([fluidSidebarWrapLines] > 1); alla scala di serie la voce e' il `Text` di sempre. La
 * larghezza e' quella del posto (`BoxWithConstraints`): il modificatore e' di solito `Modifier.weight(1f)` della riga.
 */
@Composable
internal fun FluidWrappedLabel(
  text: String,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  fontWeight: FontWeight? = null,
  maxLines: Int = FluidSidebarWrapLines,
) {
  FluidWrappedLabel(AnnotatedString(text), style, color, modifier, fontWeight, maxLines)
}

/**
 * R38 · P-57 · [FluidWrappedLabel] col testo che porta i suoi stili (le parole evidenziate di `FluidSidebarRow(label:
 * AnnotatedString)`). La taglia si adatta sul testo semplice: gli stili non cambiano le parole né dove vanno a capo, e
 * senza stili è la stessa etichetta di quella con `String`, pixel per pixel.
 */
@Composable
internal fun FluidWrappedLabel(
  text: AnnotatedString,
  style: TextStyle,
  color: Color,
  modifier: Modifier = Modifier,
  fontWeight: FontWeight? = null,
  maxLines: Int = FluidSidebarWrapLines,
) {
  val measurer = rememberTextMeasurer(cacheSize = 4)
  val density = LocalDensity.current
  BoxWithConstraints(modifier = modifier) {
    val base = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
    val fitted = remember(text.text, base, width, density) { fluidFitWordStyle(measurer, listOf(text.text), base, width, density) }
    Text(text = text, style = fitted, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
  }
}
