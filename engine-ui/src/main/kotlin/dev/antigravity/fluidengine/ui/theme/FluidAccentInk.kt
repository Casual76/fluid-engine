package dev.antigravity.fluidengine.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import dev.antigravity.fluidengine.ui.fluid.accentTextInk

/**
 * R7-C3 (M-107 di Pampa Mail) · L'accento come inchiostro di **testo** su una superficie piena [surface]: [accent]
 * portato verso il bianco su una superficie scura e verso il nero su una chiara, del minimo che serve per 4,5:1;
 * [accent] com'è se ci arriva già. Lo schema non cambia: `primary` resta il colore scelto (Iris `#504CC7` / `#8A89E2`,
 * i preset come sono), e cambia solo il tono con cui un componente scrive su una superficie rialzata dove l'accento
 * pieno non si legge. È la regola della scritta della pillola e della barra laterale (R7-C3) e dell'inchiostro dei
 * controlli tinti (F8.91b).
 *
 * Perché un tono e non «niente accento su quella superficie»: l'etichetta in accento dice qualcosa (la categoria di un
 * numero, l'occhiello di un titolo, il «Riprova» che si tocca) e diventare grigia la confonderebbe col testo che le sta
 * accanto. Il tono tiene la tinta e cambia la luce quanto basta: in scuro Iris su `surfaceContainerHighest` passa da
 * 4,04:1 a 4,5:1 diventando circa `#9393E5`, il Blu da 3,48:1 con circa `#4B9CFF`; l'Arancio e il Verde ci arrivano già.
 *
 * @param surface opaca; il lato (verso il bianco o verso il nero) lo dice la sua luminanza.
 */
internal fun fluidAccentTextOn(accent: Color, surface: Color): Color =
  accentTextInk(accent, surface, onDarkSide = surface.luminance() < AccentInkPivotLuminance)

/**
 * La luminanza a cui il bianco e il nero contrastano uguale (circa 4,58:1 tutti e due): sotto, una superficie è del lato
 * scuro e l'inchiostro va verso il bianco.
 */
private const val AccentInkPivotLuminance = 0.179f

/**
 * R7-C3 (M-107) · La superficie piena sotto il contenuto di un componente dell'engine che la stende (oggi
 * [FluidEditorialCard], col suo `color`), per i testi in accento dell'engine dentro di lei ([FluidAccentLabel],
 * l'occhiello di [FluidSectionTitle]): con una superficie nota scrivono in [fluidAccentTextOn], senza in `primary` come
 * prima. `Color.Unspecified` fuori da una card: sulla pagina niente cambia.
 */
internal val LocalFluidAccentSurface = compositionLocalOf { Color.Unspecified }

/**
 * L'inchiostro dei testi in accento dell'engine qui: `primary` portato a 4,5:1 sulla superficie della card che li
 * contiene ([LocalFluidAccentSurface]), o `primary` com'è fuori da una card.
 */
@Composable
internal fun fluidAccentTextHere(): Color {
  val primary = MaterialTheme.colorScheme.primary
  val surface = LocalFluidAccentSurface.current
  return remember(primary, surface) { if (surface.isSpecified) fluidAccentTextOn(primary, surface) else primary }
}

/** [color] come superficie opaca: una tinta trasparente si legge sopra il fondo della pagina. */
@Composable
internal fun fluidOpaqueSurface(color: Color): Color =
  if (color.alpha >= 1f) color else color.compositeOver(MaterialTheme.colorScheme.background)
