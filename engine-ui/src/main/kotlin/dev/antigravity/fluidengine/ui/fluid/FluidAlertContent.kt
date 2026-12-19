package dev.antigravity.fluidengine.ui.fluid

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.SweepGradient
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Misure, raggi concentrici e soglie del dialogo moderno (4.0, F8.136): condivisi al bit fra
 * [FluidAlertDialog] (finestra di piattaforma) e `FluidAlertCard` (vetro vivo nell'host).
 *
 * Geometria concentrica iOS 26:
 * - tasti a capsula alti [ButtonMinHeight] (`48 dp`, raggio `24 dp`), distanziati [ButtonPadding] (`14 dp`)
 *   dai bordi esterno e inferiore del pannello → raggio esterno del pannello `14 + 24 = 38 dp`
 *   ([OuterCornerRadius], uguale a [FluidRadius.Sheet]);
 * - testo (icona opzionale + titolo + messaggio) allineato a inizio riga (`Start`, specchiato in RTL)
 *   con respiro più rientrato dei tasti ([HeaderHorizontalPadding] `22 dp`, [HeaderTopPadding] `23 dp`).
 */
internal object FluidAlertDefaults {
  /** Margine dei tasti a capsula rispetto ai bordi laterali e inferiore del pannello. */
  val ButtonPadding: Dp = 14.dp

  /** Altezza minima di ogni tasto a capsula: un bersaglio comodo per il dito. */
  val ButtonMinHeight: Dp = 48.dp

  /** Raggio concentrico di ogni tasto a capsula: metà di [ButtonMinHeight] (`24 dp`). */
  val ButtonCornerRadius: Dp = 24.dp

  /** Raggio esterno del pannello: esattamente `ButtonPadding + ButtonCornerRadius = 38 dp`. */
  val OuterCornerRadius: Dp = fluidAlertConcentricOuterRadius(ButtonMinHeight, ButtonPadding)

  /** Spazio fra due tasti a capsula (sia affiancati sia impilati). */
  val ButtonGap: Dp = 10.dp

  /** Margine interno orizzontale della scritta dentro ciascuna capsula. */
  val ButtonHorizontalPadding: Dp = 16.dp

  /** Margine interno verticale della scritta dentro ciascuna capsula (quando va su due righe al 200%). */
  val ButtonVerticalPadding: Dp = 10.dp

  /** Margine orizzontale della testata (icona, titolo, messaggio, contenuto). */
  val HeaderHorizontalPadding: Dp = 22.dp

  /** Margine superiore della testata. */
  val HeaderTopPadding: Dp = 23.dp

  /** Respiro fra testata/contenuto e area dei tasti. */
  val HeaderToActionsSpacing: Dp = 18.dp

  /** Larghezza massima di un avviso compatto senza contenuto personalizzato. */
  val CompactMaxWidth: Dp = 320.dp

  /** Larghezza massima su schermi larghi (tablet) quando c'è un `content` personalizzato o un modulo. */
  val ContentMaxWidth: Dp = 420.dp

  /** Margine minimo dai lati dello schermo (`16 dp` per lato = `32 dp` totali). */
  val ScreenHorizontalMargin: Dp = 16.dp

  /** Frazione massima dell'altezza dello schermo occupabile prima che il corpo scorra. */
  const val MaxHeightFraction: Float = 0.86f

  /** Soglia di scala testo (accessibilità) oltre cui 2 scelte si impilano sempre a piena larghezza (come iOS AX). */
  const val AutoStackFontScale: Float = 1.6f

  /** Contrasto minimo WCAG AA garantito per tutte le etichette dei tasti (con piccolo margine di sicurezza). */
  const val MinLabelContrast: Float = 4.5f

  /** Contrasto bersaglio del risolutore interno per restare stabilmente sopra 4,5:1 su ogni tema. */
  internal const val TargetLabelContrast: Float = 4.6f

  /** Diametro del medaglione dell'icona opzionale in testa al dialogo. */
  val IconBadgeSize: Dp = 44.dp

  /** Taglia del simbolo dentro il medaglione. */
  val IconGlyphSize: Dp = 22.dp

  /** Forma del pannello esterno (raccordo continuo a 38 dp). */
  val PanelShape: ContinuousCornerShape = ContinuousCornerShape(OuterCornerRadius)

  /**
   * Forma concentrica dei tasti a capsula: dentro `fluidContainerShape(PanelShape)` risolve a
   * `38 − 14 = 24 dp`, quindi è una capsula esatta a 48 dp e resta concentrica anche quando il testo al 200%
   * fa crescere il tasto in altezza.
   */
  val ButtonShape: FluidConcentricShape = FluidConcentricShape(minimum = ButtonCornerRadius)
}

/** Raggio esterno concentrico del pannello a partire da altezza dei tasti e margine attorno ai tasti. */
internal fun fluidAlertConcentricOuterRadius(
  buttonHeight: Dp = FluidAlertDefaults.ButtonMinHeight,
  buttonPadding: Dp = FluidAlertDefaults.ButtonPadding,
): Dp = buttonPadding + buttonHeight / 2f

/** Larghezza massima del dialogo: compatto (`320 dp`) senza contenuto, fino a `420 dp` con contenuto/form su tablet. */
internal fun fluidAlertMaxWidth(hasContent: Boolean): Dp =
  if (hasContent) FluidAlertDefaults.ContentMaxWidth else FluidAlertDefaults.CompactMaxWidth

/** Larghezza risolta del dialogo su uno schermo largo [availableScreenWidth], tenendo [FluidAlertDefaults.ScreenHorizontalMargin] per lato. */
internal fun fluidAlertResolvedWidth(
  availableScreenWidth: Dp,
  hasContent: Boolean,
): Dp = minOf(
  fluidAlertMaxWidth(hasContent),
  (availableScreenWidth - FluidAlertDefaults.ScreenHorizontalMargin * 2).coerceAtLeast(1.dp),
)

/** Scala del dialogo durante l'entrata (da 0,92 a 1,0, estesa in modo continuo all'oltrepasso morbido della molla). */
internal fun fluidAlertEnterScaleAt(progress: Float): Float =
  lerp(FluidMotion.DialogEnterScale, 1f, progress)

/** Scala del dialogo durante l'uscita (da 1,0 a 0,97 mentre `progress` scende da 1 a 0). */
internal fun fluidAlertExitScaleAt(progress: Float): Float =
  lerp(FluidMotion.DialogExitScale, 1f, progress.coerceIn(0f, 1f))

/**
 * Decide se le azioni del dialogo devono impilarsi in colonna invece di stare affiancate.
 *
 * - 0 o 1 azione: una riga piena (non affiancata).
 * - 3 o più azioni, o conferma con `forceStack` (`FluidConfirmationDialog`): sempre in colonna.
 * - 2 azioni: affiancate a pari larghezza solo se **entrambe** le etichette entrano comodamente su una
 *   sola riga dentro [slotWidthPx]; altrimenti (etichette lunghe, schermo stretto, testo al 200%) impilate.
 */
internal fun fluidAlertShouldStackActions(
  actionCount: Int,
  forceStack: Boolean,
  slotWidthPx: Int,
  intrinsicWidthsPx: List<Int>,
  fontScale: Float = 1f,
): Boolean {
  if (actionCount <= 1) return true
  if (actionCount > 2 || forceStack) return true
  if (fontScale >= FluidAlertDefaults.AutoStackFontScale) return true
  if (intrinsicWidthsPx.size < 2) return true
  return intrinsicWidthsPx[0] > slotWidthPx || intrinsicWidthsPx[1] > slotWidthPx
}

/**
 * Ordine degli indici originali delle azioni quando 2 azioni di un avviso (dichiarate in ordine di riga,
 * es. `[Annulla, Conferma]` o `[Annulla, Elimina]`) si impilano automaticamente per mancanza di spazio:
 * porta l'azione principale/distruttiva in alto e Annulla in fondo, come iOS 26.
 *
 * Se la prima azione ha già enfasi (`Preferred` o `Destructive`) e la seconda è `Normal`, l'ordine
 * è già dall'alto in basso e resta invariato. Per 3+ azioni o per `FluidConfirmationDialog` (`forceStack`)
 * si conserva l'ordine dichiarato (che ha già la principale in cima e Annulla in fondo).
 */
internal fun fluidAlertStackedOrder(
  actions: List<FluidAlertAction>,
  forceStack: Boolean,
): List<Int> {
  if (actions.size != 2 || forceStack) return actions.indices.toList()
  val firstEmphasized = actions[0].emphasis != FluidAlertAction.Emphasis.Normal
  val secondNormal = actions[1].emphasis == FluidAlertAction.Emphasis.Normal
  return if (firstEmphasized && secondNormal) listOf(0, 1) else listOf(1, 0)
}

// --- Capsule a tinta unita piatta con bordicino perimetrale vetroso sottile e contrasto garantito (>= 4,5:1) -------

/**
 * Palette risolta per un tasto a capsula del dialogo moderno (4.0, F8.136b):
 * - riempimento [fill] 100% piatto a tinta unita (nessun gradiente verticale, nessun riflesso a cupola);
 * - bordicino perimetrale vetroso sottile confinato al solo contorno (`~0,75–1,20 dp`):
 *   un filo perimetrale continuo ([rimBase]) e un accento speculare diagonale lungo il solo bordo
 *   ([rimSpecularPeak] a NO, [rimSpecularCounter] a SE, [rimSpecularMid] sui fianchi/bordi,
 *   [rimSpecularQuiet] sugli angoli in quiete NE/SO);
 * - ombra esterna appena sussurrata ([contactShadow], più lieve alone sul tasto `Preferred`);
 * - inchiostro dell'etichetta [labelColor] garantito >= 4,5:1 rispetto al riempimento piatto effettivo.
 */
@Immutable
internal data class FluidAlertButtonPalette(
  val fill: Color,
  val rimBase: Color,
  val rimBaseWidthDp: Float,
  val rimSpecularPeak: Color,
  val rimSpecularCounter: Color,
  val rimSpecularMid: Color,
  val rimSpecularQuiet: Color,
  val rimSpecularWidthDp: Float,
  val rimBaseIsOuterHairline: Boolean,
  val ambientShadow: Color,
  val contactShadow: Color,
  val shadowOffsetYDp: Float,
  val shadowBlurDp: Float,
  val labelColor: Color,
  val pressOverlay: Color,
)

/**
 * Superficie media attesa del pannello del dialogo dietro le capsule, usata per calcolare e verificare
 * il contrasto effettivo delle capsule neutre (`Normal` e `Destructive`).
 */
internal fun fluidAlertPanelGround(scheme: ColorScheme, darkSide: Boolean): Color =
  if (darkSide) {
    lerp(scheme.surfaceContainerHigh, Color.White, 0.04f).copy(alpha = 1f)
  } else {
    lerp(scheme.surfaceContainerHigh, Color.White, 0.35f).copy(alpha = 1f)
  }

/**
 * Calcola il riempimento piatto a tinta unita, il bordicino perimetrale vetroso sottile e l'inchiostro
 * ad alto contrasto (>= 4,5:1) per uno dei tre tipi di tasto (`Normal`, `Preferred`, `Destructive`),
 * in chiaro, scuro e alto contrasto.
 *
 * `Normal` e `Destructive` condividono lo stesso identico corpo neutro e lo stesso bordicino vetroso:
 * cambia solo il colore del testo (`scheme.error` garantito >= 4,5:1), senza sfumature rosa.
 *
 * Pura: verificata da `F8p136ModernDialogTest` su tutti i preset, chiaro/scuro/AMOLED/alto contrasto e colori arbitrari.
 */
internal fun fluidAlertButtonPalette(
  emphasis: FluidAlertAction.Emphasis,
  scheme: ColorScheme,
  darkSide: Boolean,
  highContrast: Boolean = false,
  enabled: Boolean = true,
): FluidAlertButtonPalette {
  val panelGround = fluidAlertPanelGround(scheme, darkSide)
  val pressOverlay = if (darkSide) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)

  val palette = when (emphasis) {
    FluidAlertAction.Emphasis.Preferred -> {
      val rawBase = scheme.primary.copy(alpha = 1f)
      // Su accenti saturi medio-scuri (come il blu di sistema #007AFF / #0A84FF, indaco o viola, L <= 0,26)
      // la scritta bianca è molto più nitida e fedele allo stile Apple rispetto al nero su blu:
      // con riempimento piatto basta approfondire quel minimo che tiene il bianco >= 4,6:1.
      val prefersLightInk = rawBase.luminance() <= 0.26f
      val fill = if (prefersLightInk) {
        legibleFill(rawBase, listOf(Color.White), minContrast = FluidAlertDefaults.TargetLabelContrast).copy(alpha = 1f)
      } else {
        rawBase
      }
      val ink = if (prefersLightInk) {
        Color.White
      } else {
        resolvePrimaryAlertInk(fill, scheme.onPrimary)
      }
      val veryBrightLightFill = !darkSide && fill.luminance() > 0.60f
      val rimTint = lerp(fill, Color.White, 0.84f)
      FluidAlertButtonPalette(
        fill = fill,
        rimBase = if (veryBrightLightFill) {
          Color.Black.copy(alpha = if (highContrast) 0.22f else 0.07f)
        } else {
          rimTint.copy(alpha = if (highContrast) 0.36f else if (darkSide) 0.16f else 0.20f)
        },
        rimBaseWidthDp = if (highContrast) 1.15f else 0.75f,
        rimSpecularPeak = rimTint.copy(alpha = if (highContrast) 0.90f else if (darkSide) 0.78f else 0.86f),
        rimSpecularCounter = rimTint.copy(alpha = if (highContrast) 0.76f else if (darkSide) 0.62f else 0.70f),
        rimSpecularMid = rimTint.copy(alpha = if (highContrast) 0.38f else if (darkSide) 0.24f else 0.30f),
        rimSpecularQuiet = rimTint.copy(alpha = if (highContrast) 0.14f else 0.03f),
        rimSpecularWidthDp = if (highContrast) 1.35f else 1.12f,
        rimBaseIsOuterHairline = veryBrightLightFill,
        ambientShadow = fill.copy(alpha = if (darkSide) 0.14f else 0.10f),
        contactShadow = Color.Black.copy(alpha = if (darkSide) 0.16f else 0.06f),
        shadowOffsetYDp = 1.0f,
        shadowBlurDp = 2.6f,
        labelColor = ink,
        pressOverlay = pressOverlay,
      )
    }

    FluidAlertAction.Emphasis.Normal,
    FluidAlertAction.Emphasis.Destructive,
    -> {
      // Tinta unita piatta e OPACA (nessuna macchia dello sfondo che filtra sulla faccia del tasto),
      // identica per secondario e distruttivo: cambia solo l'etichetta rossa su Elimina/Non salvare.
      val fill = if (darkSide) {
        lerp(scheme.surfaceContainerHigh, Color.White, if (highContrast) 0.21f else 0.155f).copy(alpha = 1f)
      } else {
        lerp(scheme.surface, scheme.onSurface, if (highContrast) 0.16f else 0.125f).copy(alpha = 1f)
      }
      val backgrounds = listOf(
        fill.compositeOver(panelGround),
        fill.compositeOver(scheme.surfaceContainerHigh),
      )
      val requestedInk = if (emphasis == FluidAlertAction.Emphasis.Destructive) {
        scheme.error.copy(alpha = 1f)
      } else {
        scheme.onSurface.copy(alpha = 1f)
      }
      val ink = legibleFill(
        color = requestedInk,
        backgrounds = backgrounds,
        minContrast = FluidAlertDefaults.TargetLabelContrast,
      )
      FluidAlertButtonPalette(
        fill = fill,
        rimBase = if (darkSide) {
          Color.White.copy(alpha = if (highContrast) 0.22f else 0.06f)
        } else {
          scheme.onSurface.copy(alpha = if (highContrast) 0.22f else 0.06f)
        },
        rimBaseWidthDp = if (highContrast) 1.05f else 0.72f,
        rimSpecularPeak = if (darkSide) {
          Color.White.copy(alpha = if (highContrast) 0.38f else 0.27f)
        } else {
          Color.White.copy(alpha = if (highContrast) 0.90f else 0.84f)
        },
        rimSpecularCounter = if (darkSide) {
          Color.White.copy(alpha = if (highContrast) 0.30f else 0.20f)
        } else {
          Color.White.copy(alpha = if (highContrast) 0.72f else 0.64f)
        },
        rimSpecularMid = if (darkSide) {
          Color.White.copy(alpha = if (highContrast) 0.16f else 0.08f)
        } else {
          Color.White.copy(alpha = if (highContrast) 0.36f else 0.28f)
        },
        rimSpecularQuiet = if (darkSide) {
          Color.White.copy(alpha = if (highContrast) 0.05f else 0.015f)
        } else {
          Color.White.copy(alpha = if (highContrast) 0.08f else 0.02f)
        },
        rimSpecularWidthDp = if (highContrast) 1.30f else 1.05f,
        rimBaseIsOuterHairline = !darkSide,
        ambientShadow = Color.Transparent,
        contactShadow = Color.Black.copy(alpha = if (darkSide) 0.14f else 0.045f),
        shadowOffsetYDp = 0.75f,
        shadowBlurDp = 1.8f,
        labelColor = ink,
        pressOverlay = pressOverlay,
      )
    }
  }

  if (enabled) return palette
  // F8.85: niente Modifier.alpha (che creava un layer offscreen e un fotogramma vuoto al cambio di stato/tema);
  // si attenuano direttamente i colori della capsula e dell'etichetta mantenendo sempre inchiostro leggibile.
  return palette.copy(
    fill = palette.fill.copy(alpha = palette.fill.alpha * 0.52f),
    rimBase = palette.rimBase.copy(alpha = palette.rimBase.alpha * 0.55f),
    rimSpecularPeak = palette.rimSpecularPeak.copy(alpha = palette.rimSpecularPeak.alpha * 0.50f),
    rimSpecularCounter = palette.rimSpecularCounter.copy(alpha = palette.rimSpecularCounter.alpha * 0.50f),
    rimSpecularMid = palette.rimSpecularMid.copy(alpha = palette.rimSpecularMid.alpha * 0.50f),
    rimSpecularQuiet = palette.rimSpecularQuiet.copy(alpha = palette.rimSpecularQuiet.alpha * 0.50f),
    ambientShadow = palette.ambientShadow.copy(alpha = 0f),
    contactShadow = palette.contactShadow.copy(alpha = palette.contactShadow.alpha * 0.45f),
    labelColor = palette.labelColor.copy(alpha = palette.labelColor.alpha * 0.48f),
  )
}

/**
 * Inchiostro garantito >= 4,5:1 su [fill] piatto per l'azione principale (`Preferred`), usando `fluidFilledInk`.
 */
private fun resolvePrimaryAlertInk(fill: Color, requested: Color): Color {
  val opaque = fill.copy(alpha = 1f)
  val preferred = fluidFilledInk(opaque, requested)
  if (fluidContrastRatio(preferred, opaque) >= FluidAlertDefaults.TargetLabelContrast) return preferred
  val blackRatio = fluidContrastRatio(Color.Black, opaque)
  val whiteRatio = fluidContrastRatio(Color.White, opaque)
  val extreme = if (blackRatio >= whiteRatio) Color.Black else Color.White
  return if (fluidContrastRatio(extreme, opaque) > fluidContrastRatio(preferred, opaque)) extreme else preferred
}

// --- Contenuto e tasti condivisi fra FluidAlertDialog e FluidAlertInHost -------------------------------------------

/**
 * Il corpo moderno del dialogo (testata allineata a inizio riga + corpo scorrevole + area tasti a capsula
 * piatta con bordicino vetroso sottile e disposizione automatica affiancata/impilata). Usato identico sia
 * in [FluidAlertDialog] sia in `FluidAlertCard`.
 */
@Composable
internal fun FluidAlertPanelContent(
  title: String,
  message: String?,
  icon: ImageVector?,
  actions: List<FluidAlertAction>,
  forceStackActions: Boolean,
  showHeader: Boolean,
  modifier: Modifier = Modifier,
  actionsAreaModifier: Modifier = Modifier,
  hoveredIndex: (() -> Int)? = null,
  onActionPlaced: ((Int, LayoutCoordinates) -> Unit)? = null,
  onActionClick: (Int) -> Unit,
  content: (@Composable ColumnScope.() -> Unit)? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val darkSide = GlassDefaults.isDarkSurface()
  val highContrast = LocalFluidSystemContrast.current >= FluidSystemContrast.Medium
  val hasTitle = title.isNotBlank()
  val hasMessage = !message.isNullOrBlank()
  val hasBody = showHeader && (icon != null || hasTitle || hasMessage || content != null)
  val hasActions = actions.isNotEmpty()

  Column(modifier = modifier.fillMaxWidth()) {
    if (hasBody) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          // Il corpo scorre nello spazio che i tasti lasciano: i tasti sono l'unica uscita e restano sempre raggiungibili.
          .weight(1f, fill = false)
          .verticalScroll(rememberScrollState())
          .padding(
            start = FluidAlertDefaults.HeaderHorizontalPadding,
            end = FluidAlertDefaults.HeaderHorizontalPadding,
            top = FluidAlertDefaults.HeaderTopPadding,
            bottom = if (hasActions) FluidAlertDefaults.HeaderToActionsSpacing else FluidAlertDefaults.HeaderTopPadding,
          ),
        horizontalAlignment = Alignment.Start,
      ) {
        if (icon != null) {
          FluidAlertIconBadge(
            icon = icon,
            scheme = scheme,
            darkSide = darkSide,
            highContrast = highContrast,
            modifier = Modifier.padding(bottom = 12.dp),
          )
        }
        if (hasTitle) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Start,
            color = scheme.onSurface,
            modifier = Modifier
              .fillMaxWidth()
              .semantics { heading() },
          )
        }
        if (hasMessage) {
          // AD-3 (E-179): sotto la pellicola chiara fissa il messaggio si scurisce quanto serve al fondo vero.
          val messageColor = fluidInkOnFilmGround(
            if (highContrast) scheme.onSurface else scheme.onSurfaceVariant,
            LocalFluidFilmGround.current,
            FluidFilmGroundMessageContrast,
          )
          Text(
            text = message!!,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Start,
            color = messageColor,
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = if (hasTitle) 6.dp else 0.dp),
          )
        }
        if (content != null) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = if (hasTitle || hasMessage || icon != null) 12.dp else 0.dp),
            horizontalAlignment = Alignment.Start,
          ) {
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
              content()
            }
          }
        }
      }
    }

    if (hasActions) {
      FluidAlertActionsSection(
        actions = actions,
        forceStack = forceStackActions,
        scheme = scheme,
        darkSide = darkSide,
        highContrast = highContrast,
        hoveredIndex = hoveredIndex,
        onActionPlaced = onActionPlaced,
        onActionClick = onActionClick,
        modifier = actionsAreaModifier
          .fillMaxWidth()
          .padding(
            start = FluidAlertDefaults.ButtonPadding,
            end = FluidAlertDefaults.ButtonPadding,
            top = if (hasBody) 0.dp else FluidAlertDefaults.ButtonPadding,
            bottom = FluidAlertDefaults.ButtonPadding,
          ),
      )
    }
  }
}

/** Medaglione circolare piatto con bordicino vetroso sottile per l'icona opzionale in testa al dialogo. */
@Composable
private fun FluidAlertIconBadge(
  icon: ImageVector,
  scheme: ColorScheme,
  darkSide: Boolean,
  highContrast: Boolean,
  modifier: Modifier = Modifier,
) {
  val fill = if (darkSide) {
    lerp(scheme.surfaceContainerHigh, Color.White, if (highContrast) 0.21f else 0.155f).copy(alpha = 1f)
  } else {
    lerp(scheme.surface, scheme.onSurface, if (highContrast) 0.16f else 0.125f).copy(alpha = 1f)
  }
  val outerContour = if (darkSide) {
    Color.White.copy(alpha = if (highContrast) 0.22f else 0.06f)
  } else {
    scheme.onSurface.copy(alpha = if (highContrast) 0.22f else 0.06f)
  }
  val peakRim = if (darkSide) {
    Color.White.copy(alpha = if (highContrast) 0.38f else 0.27f)
  } else {
    Color.White.copy(alpha = if (highContrast) 0.90f else 0.84f)
  }
  val counterRim = if (darkSide) {
    Color.White.copy(alpha = if (highContrast) 0.30f else 0.20f)
  } else {
    Color.White.copy(alpha = if (highContrast) 0.72f else 0.64f)
  }
  val midRim = if (darkSide) {
    Color.White.copy(alpha = if (highContrast) 0.16f else 0.08f)
  } else {
    Color.White.copy(alpha = if (highContrast) 0.36f else 0.28f)
  }
  val quietRim = Color.White.copy(alpha = if (darkSide) 0.015f else 0.02f)
  Box(
    modifier = modifier
      .size(FluidAlertDefaults.IconBadgeSize)
      .background(fill, FluidCapsuleShape)
      .drawWithCache {
        val baseStrokePx = (if (highContrast) 1.05f else 0.72f).dp.toPx()
        val specStrokePx = (if (highContrast) 1.25f else 1.00f).dp.toPx()
        val circlePath = Path().apply {
          addRoundRect(
            RoundRect(
              Rect(Offset.Zero, size),
              CornerRadius(size.minDimension / 2f, size.minDimension / 2f),
            ),
          )
        }
        val sweep = ShaderBrush(
          SweepGradient(
            0f,
            0f,
            intArrayOf(
              midRim.toArgb(),
              counterRim.toArgb(),
              midRim.toArgb(),
              quietRim.toArgb(),
              midRim.toArgb(),
              peakRim.toArgb(),
              midRim.toArgb(),
              quietRim.toArgb(),
              midRim.toArgb(),
            ),
            floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f),
          ).apply {
            val matrix = Matrix().apply {
              setTranslate(size.width / 2f, size.height / 2f)
            }
            setLocalMatrix(matrix)
          },
        )
        onDrawBehind {
          val radius = size.minDimension / 2f
          clipPath(circlePath) {
            drawCircle(
              brush = sweep,
              radius = radius,
              alpha = 0.45f,
              style = Stroke(width = specStrokePx * 2.2f),
            )
            drawCircle(
              brush = sweep,
              radius = radius,
              alpha = 0.90f,
              style = Stroke(width = specStrokePx * 1.4f),
            )
            drawCircle(
              color = outerContour,
              radius = radius,
              style = Stroke(width = baseStrokePx * 1.6f),
            )
          }
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = scheme.onSurface,
      modifier = Modifier.size(FluidAlertDefaults.IconGlyphSize),
    )
  }
}

/**
 * Disposizione automatica a passaggio singolo dei tasti a capsula:
 * - 1 azione: capsula piena;
 * - 2 azioni: affiancate a pari larghezza se entrambe entrano comodamente su una riga (rispettando RTL),
 *   altrimenti impilate in colonna con l'azione principale in alto e Annulla in fondo, senza flicker;
 * - 3+ azioni (o `FluidConfirmationDialog`): sempre impilate in colonna nell'ordine dichiarato.
 */
@Composable
private fun FluidAlertActionsSection(
  actions: List<FluidAlertAction>,
  forceStack: Boolean,
  scheme: ColorScheme,
  darkSide: Boolean,
  highContrast: Boolean,
  hoveredIndex: (() -> Int)?,
  onActionPlaced: ((Int, LayoutCoordinates) -> Unit)?,
  onActionClick: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val stackedOrder = remember(actions, forceStack) { fluidAlertStackedOrder(actions, forceStack) }
  val fontScale = LocalDensity.current.fontScale

  Layout(
    modifier = modifier,
    content = {
      actions.forEachIndexed { index, action ->
        FluidAlertCapsuleButton(
          action = action,
          scheme = scheme,
          darkSide = darkSide,
          highContrast = highContrast,
          hovered = hoveredIndex?.let { fn -> { fn() == index } },
          onPlaced = onActionPlaced?.let { cb -> { coords -> cb(index, coords) } },
          onClick = { onActionClick(index) },
        )
      }
    },
  ) { measurables, constraints ->
    val count = measurables.size
    if (count == 0) return@Layout layout(0, 0) {}

    val availableWidth = constraints.maxWidth.coerceAtLeast(1)
    val gapPx = FluidAlertDefaults.ButtonGap.roundToPx()
    val minHeightPx = FluidAlertDefaults.ButtonMinHeight.roundToPx()
    val slotWidth = ((availableWidth - gapPx) / 2).coerceAtLeast(1)

    val intrinsics = if (count == 2 && !forceStack) {
      listOf(
        measurables[0].maxIntrinsicWidth(Constraints.Infinity),
        measurables[1].maxIntrinsicWidth(Constraints.Infinity),
      )
    } else {
      emptyList()
    }
    val stacked = fluidAlertShouldStackActions(count, forceStack, slotWidth, intrinsics, fontScale)

    if (!stacked && count == 2) {
      val intrinsicRowHeight = max(
        max(measurables[0].maxIntrinsicHeight(slotWidth), measurables[1].maxIntrinsicHeight(slotWidth)),
        minHeightPx,
      ).coerceAtMost(constraints.maxHeight)
      val slotConstraints = Constraints(
        minWidth = slotWidth,
        maxWidth = slotWidth,
        minHeight = intrinsicRowHeight,
        maxHeight = constraints.maxHeight,
      )
      val p0 = measurables[0].measure(slotConstraints)
      val p1 = measurables[1].measure(slotConstraints)
      val rowHeight = max(max(p0.height, p1.height), minHeightPx)
      val secondX = availableWidth - slotWidth
      layout(availableWidth, rowHeight) {
        // placeRelative rispetta automaticamente LTR e RTL: azione 0 a inizio riga, azione 1 a fine riga.
        p0.placeRelative(0, (rowHeight - p0.height) / 2)
        p1.placeRelative(secondX, (rowHeight - p1.height) / 2)
      }
    } else {
      val fullConstraints = Constraints(
        minWidth = availableWidth,
        maxWidth = availableWidth,
        minHeight = minHeightPx,
        maxHeight = constraints.maxHeight,
      )
      val placeables = measurables.map { it.measure(fullConstraints) }
      val order = if (stackedOrder.size == count) stackedOrder else placeables.indices.toList()
      var totalHeight = 0
      order.forEachIndexed { pos, idx ->
        totalHeight += placeables[idx].height
        if (pos > 0) totalHeight += gapPx
      }
      layout(availableWidth, totalHeight) {
        var y = 0
        order.forEachIndexed { pos, idx ->
          if (pos > 0) y += gapPx
          placeables[idx].placeRelative(0, y)
          y += placeables[idx].height
        }
      }
    }
  }
}

/**
 * Singolo tasto a capsula del dialogo moderno (F8.136b):
 *
 * - Raggio concentrico [FluidAlertDefaults.ButtonCornerRadius] (`24 dp`), coincidente con una capsula a `48 dp`
 *   e coerente con l'angolo esterno `38 dp` del pannello (`38 − 14 = 24 dp`).
 * - Riempimento 100% piatto a tinta unita semplice + sottilissimo bordicino perimetrale vetroso
 *   (`~0,75–1,20 dp` confinato al solo bordo, zero gradiente o riflesso sulla faccia del tasto) e ombra
 *   appena sussurrata.
 * - Risposta morbida alla pressione (`scale 0.97f` in `150 ms` CSS `ease-out`, ridotta a sola tinta con
 *   `reducedMotion`), contenuta nel pannello.
 */
@Composable
private fun FluidAlertCapsuleButton(
  action: FluidAlertAction,
  scheme: ColorScheme,
  darkSide: Boolean,
  highContrast: Boolean,
  hovered: (() -> Boolean)?,
  onPlaced: ((LayoutCoordinates) -> Unit)?,
  onClick: () -> Unit,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val haptics = LocalFluidHaptics.current
  val interactionSource = remember { MutableInteractionSource() }
  val isInteractionPressed by interactionSource.collectIsPressedAsState()
  val pressAnim = remember { Animatable(0f, 0.001f) }

  LaunchedEffect(hovered, action.enabled, reducedMotion) {
    snapshotFlow {
      action.enabled && (isInteractionPressed || (hovered?.invoke() == true))
    }.collectLatest { active ->
      val target = if (active) 1f else 0f
      if (reducedMotion) {
        pressAnim.snapTo(target)
      } else {
        pressAnim.animateTo(target, FluidMotion.dialogButtonPress())
      }
    }
  }

  val palette = remember(action.emphasis, scheme, darkSide, highContrast, action.enabled) {
    fluidAlertButtonPalette(
      emphasis = action.emphasis,
      scheme = scheme,
      darkSide = darkSide,
      highContrast = highContrast,
      enabled = action.enabled,
    )
  }

  // Nell'host l'aptica `Tap` la suona `pick` (compatibile con `FluidMenuHandOffTest` e il trascinamento);
  // nella Dialog di piattaforma (`hovered == null`) la suona il click stesso.
  val handleClick = remember(onClick, hovered, haptics) {
    {
      if (hovered == null) haptics.play(FluidHapticEvent.Tap)
      onClick()
    }
  }

  Box(
    modifier = Modifier
      .then(if (onPlaced != null) Modifier.onGloballyPositioned(onPlaced) else Modifier)
      .graphicsLayer {
        if (!reducedMotion) {
          val p = pressAnim.value
          if (p > 0.0005f) {
            val s = lerp(1f, FluidMotion.DialogButtonPressedScale, p)
            scaleX = s
            scaleY = s
          }
        }
      }
      .fluidAlertCapsuleSurface(palette = palette, pressProgress = { pressAnim.value })
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = action.enabled,
        role = Role.Button,
        onClick = handleClick,
      )
      .heightIn(min = FluidAlertDefaults.ButtonMinHeight)
      .padding(
        horizontal = FluidAlertDefaults.ButtonHorizontalPadding,
        vertical = FluidAlertDefaults.ButtonVerticalPadding,
      ),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = action.label,
      style = MaterialTheme.typography.labelLarge.copy(
        fontWeight = FontWeight.SemiBold,
      ),
      color = palette.labelColor,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/**
 * Disegna la capsula del dialogo in un solo `drawWithCache` (zero allocazioni per frame):
 * 1. ombra esterna di contatto appena sussurrata (più tenue alone colorato sul tasto `Preferred`);
 * 2. riempimento 100% piatto a tinta unita semplice (zero gradiente, zero riflesso interno);
 * 3. velatura tattile alla pressione (`pressProgress`);
 * 4. sottilissimo bordicino perimetrale vetroso (`~0,75–1,20 dp`, confinato rigorosamente al solo contorno
 *    e ritagliato sulla sagoma della capsula, con accento speculare diagonale NO/SE in stile Apple).
 */
private fun Modifier.fluidAlertCapsuleSurface(
  palette: FluidAlertButtonPalette,
  pressProgress: () -> Float,
): Modifier = drawWithCache {
  val radiusPx = min(FluidAlertDefaults.ButtonCornerRadius.toPx(), size.minDimension / 2f)
  val corner = CornerRadius(radiusPx, radiusPx)
  val rimBaseWidthPx = palette.rimBaseWidthDp.dp.toPx()
  val rimSpecWidthPx = palette.rimSpecularWidthDp.dp.toPx()
  val pillPath = Path().apply {
    addRoundRect(RoundRect(Rect(Offset.Zero, size), corner))
  }

  // SweepGradient normalizzato all'aspect ratio della capsula:
  // 225° (0.625) cade sempre sulla curva alto-sinistra e 45° (0.125) sulla curva basso-destra,
  // sia su capsule affiancate sia su capsule impilate a piena larghezza.
  val rimSpecularBrush = ShaderBrush(
    SweepGradient(
      0f,
      0f,
      intArrayOf(
        palette.rimSpecularMid.toArgb(),
        palette.rimSpecularCounter.toArgb(),
        palette.rimSpecularMid.toArgb(),
        palette.rimSpecularQuiet.toArgb(),
        palette.rimSpecularMid.toArgb(),
        palette.rimSpecularPeak.toArgb(),
        palette.rimSpecularMid.toArgb(),
        palette.rimSpecularQuiet.toArgb(),
        palette.rimSpecularMid.toArgb(),
      ),
      floatArrayOf(0f, 0.125f, 0.25f, 0.375f, 0.5f, 0.625f, 0.75f, 0.875f, 1f),
    ).apply {
      val matrix = Matrix().apply {
        setScale((size.width / 2f).coerceAtLeast(1f), (size.height / 2f).coerceAtLeast(1f))
        postTranslate(size.width / 2f, size.height / 2f)
      }
      setLocalMatrix(matrix)
    },
  )

  val shadowInsetX = 1.dp.toPx()
  val shadowOffsetYPx = palette.shadowOffsetYDp.dp.toPx()
  val shadowBlurPx = palette.shadowBlurDp.dp.toPx()
  val contactBlurPx = (palette.shadowBlurDp * 0.55f).dp.toPx()
  val ambientPaint = if (palette.ambientShadow.alpha > 0.002f) {
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      style = android.graphics.Paint.Style.FILL
      color = palette.ambientShadow.toArgb()
      if (Build.VERSION.SDK_INT >= 28 && shadowBlurPx > 0.5f) {
        maskFilter = BlurMaskFilter(shadowBlurPx, BlurMaskFilter.Blur.NORMAL)
      }
    }
  } else {
    null
  }
  val contactPaint = if (palette.contactShadow.alpha > 0.002f) {
    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
      style = android.graphics.Paint.Style.FILL
      color = palette.contactShadow.toArgb()
      if (Build.VERSION.SDK_INT >= 28 && contactBlurPx > 0.5f) {
        maskFilter = BlurMaskFilter(contactBlurPx, BlurMaskFilter.Blur.NORMAL)
      }
    }
  } else {
    null
  }

  onDrawBehind {
    val p = pressProgress().coerceIn(0f, 1f)
    val liftFactor = lerp(1f, 0.35f, p)
    val dy = shadowOffsetYPx * liftFactor

    // 1. Ombra esterna appena sussurrata sotto la capsula.
    if (ambientPaint != null || contactPaint != null) {
      drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        if (ambientPaint != null) {
          ambientPaint.alpha = (palette.ambientShadow.alpha * lerp(1f, 0.50f, p) * 255f).roundToInt().coerceIn(0, 255)
          native.drawRoundRect(
            shadowInsetX,
            dy * 1.1f,
            size.width - shadowInsetX,
            size.height + dy * 1.1f,
            radiusPx,
            radiusPx,
            ambientPaint,
          )
        }
        if (contactPaint != null) {
          contactPaint.alpha = (palette.contactShadow.alpha * lerp(1f, 0.65f, p) * 255f).roundToInt().coerceIn(0, 255)
          native.drawRoundRect(
            shadowInsetX * 0.5f,
            dy * 0.7f,
            size.width - shadowInsetX * 0.5f,
            size.height + dy * 0.7f,
            radiusPx,
            radiusPx,
            contactPaint,
          )
        }
      }
    }

    // 2. Riempimento 100% piatto a tinta unita semplice (zero gradiente sulla faccia).
    drawRoundRect(
      color = palette.fill,
      topLeft = Offset.Zero,
      size = size,
      cornerRadius = corner,
    )

    // 3 & 4. Tutto il resto (pressione + bordicino vetroso) resta rigorosamente ritagliato dentro la sagoma.
    clipPath(pillPath) {
      if (p > 0.002f) {
        drawRect(
          color = palette.pressOverlay,
          alpha = p,
        )
      }

      val rimAlpha = lerp(1f, 0.75f, p)
      if (palette.rimBaseIsOuterHairline) {
        // Su tasti chiari/neutri in tema chiaro: bordicino vetroso bianco a filo sagoma (nessun doppio
        // anello staccato) chiuso sul filo più esterno dal micro-contorno scuro impercettibile.
        drawRoundRect(
          brush = rimSpecularBrush,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          alpha = rimAlpha * 0.48f,
          style = Stroke(width = rimSpecWidthPx * 2.2f),
        )
        drawRoundRect(
          brush = rimSpecularBrush,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          alpha = rimAlpha * 0.92f,
          style = Stroke(width = rimSpecWidthPx * 1.4f),
        )
        drawRoundRect(
          color = palette.rimBase,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          style = Stroke(width = rimBaseWidthPx * 1.6f),
        )
      } else {
        // Su primario (es. blu) e neutri in tema scuro: filo vetroso uniforme + doppio micro-tratto
        // speculare centrato sul bordo e ritagliato sulla sagoma (0 fuori, ~0,75–1,20 dp dentro).
        drawRoundRect(
          color = palette.rimBase,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          alpha = rimAlpha,
          style = Stroke(width = rimBaseWidthPx * 2f),
        )
        drawRoundRect(
          brush = rimSpecularBrush,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          alpha = rimAlpha * 0.44f,
          style = Stroke(width = rimSpecWidthPx * 2.25f),
        )
        drawRoundRect(
          brush = rimSpecularBrush,
          topLeft = Offset.Zero,
          size = size,
          cornerRadius = corner,
          alpha = rimAlpha * 0.92f,
          style = Stroke(width = rimSpecWidthPx * 1.45f),
        )
      }
    }
  }
}
