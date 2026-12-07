package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics

/**
 * La sagoma del segno di selezione [FluidSelectionMark] e della casella [FluidCheckbox] (F8.135).
 */
enum class FluidSelectionMarkShape {
  /** Il cerchio di sempre: liste in selezione multipla, miniature e foto. */
  Circle,

  /** Il quadrato ad angoli continui morbidi ([ContinuousCornerShape]): caselle di spunta e opzioni. */
  Rounded,
}

/** Le misure e le parole del [FluidSelectionMark] e di [FluidCheckbox]. */
object FluidSelectionMarkDefaults {
  /** Il lato: 24 dp, quanto l'icona di una riga. */
  val Size: Dp = 24.dp

  /** Lo spessore dell'anello a [Size]: 1,75 dp, e scala con il lato. */
  val RingWidth: Dp = 1.75.dp

  /**
   * Quanto il velo scuro sotto l'anello di un segno [FluidSelectionMark] sopra una foto: abbastanza da
   * leggere l'anello bianco su un cielo, poco da non far sembrare la foto sporca.
   */
  const val PhotoScrimAlpha: Float = 0.28f

  /** Raggio continuo del quadrato [FluidSelectionMarkShape.Rounded] in frazione del lato (~7,2 dp su 24 dp). */
  internal const val RoundedCornerFraction: Float = 0.30f

  /** Leggero rigonfiamento tattile alla pressione (+10%): presente, ma calibrato e sobrio. */
  internal const val PressSwell: Float = 0.10f

  /** Contrasto minimo garantito per spunta e trattino indeterminato (WCAG AA 4,5:1). */
  internal const val CheckMinContrast: Float = 4.5f

  /** Picco del velo speculare in corrispondenza della zona centrale della spunta, usato per il conto del contrasto. */
  internal const val GlassCapCheckAreaSheen: Float = 0.04f

  /**
   * Cosa legge TalkBack, per stato. F8.53 · Nella lingua del telefono ([FluidLanguage.current]): [FluidLabels.selected] e
   * [FluidLabels.notSelected], «Selezionato» e «Non selezionato» in italiano. Un'app in un'altra lingua passa la sua.
   */
  fun description(selected: Boolean): String =
    FluidLabels.of(FluidLanguage.current).let { if (selected) it.selected else it.notSelected }

  /**
   * Cosa legge TalkBack per un segno col numero d'ordine (F8.14): «Selezionato, numero 2». Senza numero, come
   * [description].
   */
  fun description(selected: Boolean, number: Int?): String =
    description(FluidLabels.of(FluidLanguage.current), selected, number)

  /** F8.53 · Lo stesso con le parole [labels] (`FluidLabels.selectedNumber`: «Selezionato, numero 2», «Selected, number 2»). */
  internal fun description(labels: FluidLabels, selected: Boolean, number: Int?): String = when {
    selected && number != null -> String.format(java.util.Locale.ROOT, labels.selectedNumber, number)
    selected -> labels.selected
    else -> labels.notSelected
  }
}

/**
 * Il colore della spunta sopra un disco pieno di [fill]: scuro se il disco e' chiaro, bianco se e'
 * scuro. Pura, perche' e' il caso che un colore passato dall'app (la tinta di una materia, di una
 * cartella) trasforma in una spunta invisibile se nessuno la guarda.
 *
 * Calcolata sul contrasto effettivo WCAG (non su una soglia fissa di luminanza): cosi' anche gli accenti
 * vivaci come arancione o verde chiaro tengono almeno 4,5:1.
 */
internal fun fluidSelectionCheckColor(fill: Color): Color {
  val opaque = fill.copy(alpha = 1f)
  val darkInk = Color.Black.copy(alpha = 0.87f)
  val darkContrast = fluidContrastRatio(darkInk.compositeOver(opaque), opaque)
  val whiteContrast = fluidContrastRatio(Color.White, opaque)
  return if (darkContrast > whiteContrast) darkInk else Color.White
}

/**
 * Il colore accessibile della spunta (e del trattino indeterminato) sopra [fill], tenendo conto del
 * cappuccio di vetro calibrato e del contrasto di sistema ([systemContrast]): garantisce almeno 4,5:1
 * (e il contrasto massimo in alto contrasto) su ogni accento, in tema chiaro e in tema scuro.
 */
internal fun fluidSelectionAccessibleCheckColor(
  fill: Color,
  preferred: Color = Color.Unspecified,
  systemContrast: Float = 0f,
  glassCapActive: Boolean = true,
): Color {
  val opaque = fill.copy(alpha = 1f)
  val sheenSurface = if (glassCapActive) {
    Color.White.copy(alpha = FluidSelectionMarkDefaults.GlassCapCheckAreaSheen).compositeOver(opaque)
  } else {
    opaque
  }
  fun worstContrast(ink: Color): Float {
    val c1 = fluidContrastRatio(ink.compositeOver(opaque), opaque)
    val c2 = fluidContrastRatio(ink.compositeOver(sheenSurface), sheenSurface)
    return minOf(c1, c2)
  }

  val darkInk = Color.Black.copy(alpha = 0.87f)
  if (systemContrast > 0f) {
    val whiteScore = worstContrast(Color.White)
    val blackScore = worstContrast(Color.Black)
    return if (whiteScore >= blackScore) Color.White else Color.Black
  }
  if (preferred != Color.Unspecified && worstContrast(preferred) >= FluidSelectionMarkDefaults.CheckMinContrast) {
    return preferred
  }
  val candidates = listOf(Color.White, darkInk, Color.Black)
  for (candidate in candidates) {
    if (worstContrast(candidate) >= FluidSelectionMarkDefaults.CheckMinContrast) {
      return candidate
    }
  }
  return candidates.maxBy { worstContrast(it) }
}

/** Frazione del tratto della spunta disegnato (0..1) in funzione del riempimento [fillProgress]. */
internal fun fluidSelectionStrokeProgress(fillProgress: Float, reducedMotion: Boolean): Float {
  if (reducedMotion) return if (fillProgress >= 0.5f) 1f else 0f
  return ((fillProgress - 0.15f) / 0.85f).coerceIn(0f, 1f)
}

/** Fattore di rigonfiamento tattile alla pressione (1..1,10; sempre 1 con movimento ridotto). */
internal fun fluidSelectionPressScale(pressProgress: Float, reducedMotion: Boolean): Float {
  if (reducedMotion) return 1f
  val p = pressProgress.coerceIn(-0.15f, 1.25f)
  return 1f + FluidSelectionMarkDefaults.PressSwell * p
}

/**
 * La spunta come tre punti in un quadrato unitario (x, y, x, y, x, y): disegnata a mano e non con
 * un'icona, perche' il segno vive in una griglia di cento celle e un nodo `Icon` per cella, anche
 * spento, sono cento nodi per niente.
 *
 * Stanno tutti dentro il disco con lo spessore del tratto: lo prova un test.
 */
internal val FluidSelectionCheckPoints: FloatArray = floatArrayOf(
  0.30f, 0.52f,
  0.435f, 0.655f,
  0.70f, 0.365f,
)

/** Lo spessore del tratto della spunta, in frazione del lato. */
internal const val FluidSelectionCheckStroke: Float = 0.085f

/**
 * Il segno della selezione multipla: un cerchio vuoto quando la riga si puo' scegliere, un disco
 * pieno con cappuccio di vetro calibrato e spunta disegnata fluida quando e' scelto. Nello spazio
 * `leading` di una `FluidListRow`, o sull'angolo di una miniatura in una griglia.
 *
 * Firma originale a 7 parametri mantenuta intatta per piena compatibilità binaria e sorgente con tutte le app;
 * per sagoma quadrata arrotondata, stato indeterminato o pressione tattile usa l'overload con
 * [FluidSelectionMarkShape] oppure il controllo completo [FluidCheckbox].
 *
 * **Un solo nodo** (senza numero) con `drawWithCache` senza allocazioni per fotogramma: anche in una
 * griglia di cento celle non ricompone e non alloca `Path` durante l'animazione.
 *
 * @param onPhoto sopra una foto a tutta cella l'anello e' bianco su un velo scuro
 *   ([FluidSelectionMarkDefaults.PhotoScrimAlpha]), qualunque sia la foto; il disco pieno resta
 *   dell'accento. Sopra una superficie normale l'anello e' quello del testo secondario.
 * @param tint il colore del disco pieno e dell'anello, quando sta sopra una superficie piena che
 *   l'accento non leggerebbe (la tessera colorata di una materia). La spunta prende da sola il colore
 *   che si legge sul disco con almeno 4,5:1 ([fluidSelectionAccessibleCheckColor]).
 * @param contentDescription cosa legge TalkBack per questo segno; di serie «Selezionato» o «Non
 *   selezionato» nella lingua del telefono (F8.53: [FluidLabels.selected] e [FluidLabels.notSelected] di
 *   [LocalFluidLabels]). Null lo rende muto — quando e' la riga
 *   a dire lo stato (`Modifier.semantics { selected = ... }`) e dirlo due volte e' rumore.
 * @param number il numero d'ordine della scelta (F8.14, la selezione ordinata del selettore di foto, come
 *   `PHPickerConfiguration.Selection.ordered` di iOS): a segno pieno il disco porta il numero al posto della spunta.
 */
@Composable
fun FluidSelectionMark(
  selected: Boolean,
  modifier: Modifier = Modifier,
  size: Dp = FluidSelectionMarkDefaults.Size,
  onPhoto: Boolean = false,
  tint: Color = Color.Unspecified,
  contentDescription: String? = LocalFluidLabels.current.let { if (selected) it.selected else it.notSelected },
  number: Int? = null,
) {
  FluidSelectionMarkCore(
    selected = selected,
    shape = FluidSelectionMarkShape.Circle,
    modifier = modifier,
    size = size,
    onPhoto = onPhoto,
    tint = tint,
    contentDescription = contentDescription,
    number = number,
    pressed = false,
    indeterminate = false,
    enabled = true,
  )
}

/**
 * Overload esteso di [FluidSelectionMark] (F8.135): aggiunge la sagoma ([FluidSelectionMarkShape.Circle] o
 * [FluidSelectionMarkShape.Rounded] ad angoli continui morbidi), la pressione tattile ([pressed]), lo stato
 * [indeterminate] (trattino orizzontale centrato) e lo stato disabilitato ([enabled]).
 */
@Composable
fun FluidSelectionMark(
  selected: Boolean,
  shape: FluidSelectionMarkShape,
  modifier: Modifier = Modifier,
  size: Dp = FluidSelectionMarkDefaults.Size,
  onPhoto: Boolean = false,
  tint: Color = Color.Unspecified,
  contentDescription: String? = LocalFluidLabels.current.let { if (selected) it.selected else it.notSelected },
  number: Int? = null,
  pressed: Boolean = false,
  indeterminate: Boolean = false,
  enabled: Boolean = true,
) {
  FluidSelectionMarkCore(
    selected = selected,
    shape = shape,
    modifier = modifier,
    size = size,
    onPhoto = onPhoto,
    tint = tint,
    contentDescription = contentDescription,
    number = number,
    pressed = pressed,
    indeterminate = indeterminate,
    enabled = enabled,
  )
}

/**
 * Casella di spunta interattiva con cappuccio di vetro calibrato e spunta fluida (F8.135).
 *
 * Riutilizza la stessa geometria, fisica e cappuccio di vetro sobrio di [FluidSelectionMark] in un controllo
 * pronto all'uso con bersaglio tattile minimo di 48 dp, semantica `Role.Checkbox` (`ToggleableState`), aptica
 * nativa (`ToggleOn` / `ToggleOff`), etichetta e descrizione opzionali.
 *
 * @param checked se la casella è selezionata.
 * @param onCheckedChange chiamato al tocco con il nuovo stato booleano.
 * @param modifier modificatore esterno.
 * @param label etichetta principale opzionale accanto alla casella.
 * @param description riga secondaria opzionale sotto [label].
 * @param enabled se falso sfuma al 45% e ignora i tocchi.
 * @param shape sagoma della casella: di serie [FluidSelectionMarkShape.Rounded] ad angoli continui morbidi.
 * @param size lato della casella (di serie 24 dp); il bersaglio tattile resta comunque almeno 48 dp.
 * @param tint colore d'accento personalizzato (di serie `MaterialTheme.colorScheme.primary`).
 * @param indeterminate se vero mostra lo stato parziale (trattino centrato) e segnala `ToggleableState.Indeterminate`.
 * @param contentDescription descrizione per TalkBack quando [label] è nullo.
 */
@Composable
fun FluidCheckbox(
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  label: String? = null,
  description: String? = null,
  enabled: Boolean = true,
  shape: FluidSelectionMarkShape = FluidSelectionMarkShape.Rounded,
  size: Dp = FluidSelectionMarkDefaults.Size,
  tint: Color = Color.Unspecified,
  indeterminate: Boolean = false,
  contentDescription: String? = null,
) {
  val haptics = LocalFluidHaptics.current
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val toggleState = when {
    indeterminate -> ToggleableState.Indeterminate
    checked -> ToggleableState.On
    else -> ToggleableState.Off
  }

  val containerModifier = modifier
    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
    .fluidDimmed(enabled, 0.45f)
    .semantics(mergeDescendants = true) {
      if (contentDescription != null) {
        this.contentDescription = contentDescription
      }
      if (!enabled) disabled()
    }
    .triStateToggleable(
      state = toggleState,
      enabled = enabled,
      role = Role.Checkbox,
      interactionSource = interactionSource,
      indication = null,
      onClick = {
        val next = if (indeterminate) true else !checked
        haptics.play(if (next) FluidHapticEvent.ToggleOn else FluidHapticEvent.ToggleOff)
        onCheckedChange(next)
      },
    )

  if (label == null && description == null) {
    Box(modifier = containerModifier, contentAlignment = Alignment.Center) {
      FluidSelectionMarkCore(
        selected = checked,
        shape = shape,
        modifier = Modifier,
        size = size,
        onPhoto = false,
        tint = tint,
        contentDescription = null,
        number = null,
        pressed = isPressed && enabled,
        indeterminate = indeterminate,
        enabled = true,
      )
    }
  } else {
    Row(
      modifier = containerModifier,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidSelectionMarkCore(
        selected = checked,
        shape = shape,
        modifier = Modifier,
        size = size,
        onPhoto = false,
        tint = tint,
        contentDescription = null,
        number = null,
        pressed = isPressed && enabled,
        indeterminate = indeterminate,
        enabled = true,
      )
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (label != null) {
          Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
        if (description != null) {
          Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun FluidSelectionMarkCore(
  selected: Boolean,
  shape: FluidSelectionMarkShape,
  modifier: Modifier,
  size: Dp,
  onPhoto: Boolean,
  tint: Color,
  contentDescription: String?,
  number: Int?,
  pressed: Boolean,
  indeterminate: Boolean,
  enabled: Boolean,
) {
  val scheme = MaterialTheme.colorScheme
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val systemContrast = FluidSystemContrast.level(LocalFluidSystemContrast.current)
  val reduceTransparency = currentFluidReduceTransparency()
  val darkSurface = GlassDefaults.isDarkSurface()
  // Cappuccio di vetro calibrato: attivo su Liquid (API >= 33) con trasparenza normale e non sopra foto.
  val glassCapActive = rememberPaintedGlassLiquid(LocalFluidGlassModel.current) &&
    !reduceTransparency &&
    !onPhoto

  val active = selected || indeterminate
  val fill = animateFloatAsState(
    targetValue = if (active) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.CheckboxFill,
    label = "fluid selection mark fill",
  )
  val pressAnim = animateFloatAsState(
    targetValue = if (pressed) 1f else 0f,
    animationSpec = if (reducedMotion) snap() else FluidMotion.CheckboxPress,
    label = "fluid selection mark press",
  )

  val hasTint = tint != Color.Unspecified
  val fillColor = if (hasTint) tint else scheme.primary
  val preferredCheck = if (hasTint) Color.Unspecified else scheme.onPrimary
  val checkColor = remember(fillColor, preferredCheck, systemContrast, glassCapActive) {
    fluidSelectionAccessibleCheckColor(
      fill = fillColor,
      preferred = preferredCheck,
      systemContrast = systemContrast,
      glassCapActive = glassCapActive,
    )
  }
  val idleRing = when {
    onPhoto -> Color.White
    hasTint -> tint
    systemContrast > 0f -> scheme.onSurface.copy(alpha = 0.88f)
    darkSurface -> scheme.onSurfaceVariant.copy(alpha = 0.72f)
    else -> scheme.onSurfaceVariant.copy(alpha = 0.70f)
  }
  val wellFill = when {
    onPhoto -> Color.Transparent
    darkSurface -> scheme.onSurface.copy(alpha = if (systemContrast > 0f) 0.14f else 0.08f)
    else -> scheme.onSurface.copy(alpha = if (systemContrast > 0f) 0.10f else 0.045f)
  }

  val described = modifier
    .fluidDimmed(enabled, 0.45f)
    .size(size)
    .then(
      if (contentDescription != null) {
        Modifier.semantics {
          this.contentDescription = contentDescription
          if (!enabled) disabled()
        }
      } else if (!enabled) {
        Modifier.semantics { disabled() }
      } else {
        Modifier
      },
    )

  if (number != null) {
    // F8.14: il numero d'ordine al posto della spunta. Il disco e l'anello restano un disegno solo; il numero e' un
    // testo a parte solo sui segni che lo portano (pochi: le scelte, non le cento celle).
    Box(described, contentAlignment = Alignment.Center) {
      FluidSelectionDisk(
        fill = { fill.value },
        press = { pressAnim.value },
        shape = shape,
        onPhoto = onPhoto,
        glassCapActive = glassCapActive,
        darkSurface = darkSurface,
        reducedMotion = reducedMotion,
        fillColor = fillColor,
        wellFill = wellFill,
        idleRing = idleRing,
        check = null,
        indeterminate = false,
        modifier = Modifier.matchParentSize(),
        ringAtRest = false,
      )
      val lit by remember { derivedStateOf { fill.value > 0.001f } }
      if (active || lit) {
        FluidNumericText(
          value = number,
          color = checkColor,
          style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
            textAlign = TextAlign.Center,
          ),
          modifier = Modifier.graphicsLayer {
            val p = fill.value.coerceIn(0f, 1f)
            val s = fluidSelectionPressScale(pressAnim.value, reducedMotion)
            alpha = p
            scaleX = p * s
            scaleY = p * s
          },
        )
      }
    }
    return
  }

  FluidSelectionDisk(
    fill = { fill.value },
    press = { pressAnim.value },
    shape = shape,
    onPhoto = onPhoto,
    glassCapActive = glassCapActive,
    darkSurface = darkSurface,
    reducedMotion = reducedMotion,
    fillColor = fillColor,
    wellFill = wellFill,
    idleRing = idleRing,
    check = checkColor,
    indeterminate = indeterminate,
    modifier = described,
  )
}

/**
 * Pozzetto incassato, cappuccio di vetro calibrato, anello e spunta/trattino progressivo di [FluidSelectionMark]:
 * un solo nodo con `drawWithCache` e zero allocazioni di `Path` o `Brush` durante l'animazione.
 */
@Composable
private fun FluidSelectionDisk(
  fill: () -> Float,
  press: () -> Float,
  shape: FluidSelectionMarkShape,
  onPhoto: Boolean,
  glassCapActive: Boolean,
  darkSurface: Boolean,
  reducedMotion: Boolean,
  fillColor: Color,
  wellFill: Color,
  idleRing: Color,
  check: Color?,
  indeterminate: Boolean,
  modifier: Modifier,
  ringAtRest: Boolean = true,
) {
  Box(
    modifier = modifier.drawWithCache {
      val w = size.width
      val h = size.height
      val minDim = size.minDimension
      val radius = minDim / 2f
      val scaleRatio = minDim / FluidSelectionMarkDefaults.Size.toPx()
      val ringPx = FluidSelectionMarkDefaults.RingWidth.toPx() * scaleRatio
      val cornerRadiusPx = if (shape == FluidSelectionMarkShape.Circle) {
        radius
      } else {
        minDim * FluidSelectionMarkDefaults.RoundedCornerFraction
      }
      val composeShape = if (shape == FluidSelectionMarkShape.Circle) {
        FluidCapsuleShape
      } else {
        ContinuousCornerShape(cornerRadiusPx.toDp())
      }
      val fullOutline = composeShape.createOutline(size, layoutDirection, this)
      val rimStrokePx = (0.85.dp.toPx() * scaleRatio).coerceAtLeast(0.75f)
      val insetSize = Size((w - ringPx).coerceAtLeast(0f), (h - ringPx).coerceAtLeast(0f))
      val insetShape = if (shape == FluidSelectionMarkShape.Circle) {
        FluidCapsuleShape
      } else {
        ContinuousCornerShape((cornerRadiusPx - ringPx / 2f).coerceAtLeast(0f).toDp())
      }
      val ringOutline = insetShape.createOutline(insetSize, layoutDirection, this)
      val rimInsetSize = Size((w - rimStrokePx).coerceAtLeast(0f), (h - rimStrokePx).coerceAtLeast(0f))
      val rimShape = if (shape == FluidSelectionMarkShape.Circle) {
        FluidCapsuleShape
      } else {
        ContinuousCornerShape((cornerRadiusPx - rimStrokePx / 2f).coerceAtLeast(0f).toDp())
      }
      val rimOutline = rimShape.createOutline(rimInsetSize, layoutDirection, this)

      // Pennelli pre-calcolati: cappuccio di vetro sobrio e calibrato (riflesso concentrato sul bordo superiore,
      // lasciando il centro nitido per il contrasto >= 4,5:1 della spunta).
      val wellDepthBrush = Brush.verticalGradient(
        0.0f to Color.Black.copy(alpha = if (darkSurface) 0.16f else 0.055f),
        0.36f to Color.Transparent,
        1.0f to Color.White.copy(alpha = if (darkSurface) 0.04f else 0.06f),
        startY = 0f,
        endY = h,
      )
      val capSheenBrush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = if (darkSurface) 0.16f else 0.21f),
        0.22f to Color.White.copy(alpha = if (darkSurface) 0.06f else 0.08f),
        0.38f to Color.White.copy(alpha = if (darkSurface) 0.02f else 0.03f),
        0.52f to Color.Transparent,
        0.84f to Color.Transparent,
        1.0f to Color.White.copy(alpha = if (darkSurface) 0.05f else 0.07f),
        startY = 0f,
        endY = h,
      )
      val capRimBrush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = if (darkSurface) 0.34f else 0.48f),
        0.46f to Color.White.copy(alpha = if (darkSurface) 0.05f else 0.08f),
        1.0f to Color.Black.copy(alpha = if (darkSurface) 0.24f else 0.12f),
        startY = 0f,
        endY = h,
      )
      val shadowOffsetPx = 1.25.dp.toPx() * scaleRatio
      val shadowColor = Color.Black.copy(alpha = if (darkSurface) 0.26f else 0.14f)

      // Tracciato pre-allocato della spunta + PathMeasure per il disegno progressivo a zero allocazioni.
      val checkFullPath = Path().apply {
        val p = FluidSelectionCheckPoints
        moveTo(p[0] * w, p[1] * h)
        lineTo(p[2] * w, p[3] * h)
        lineTo(p[4] * w, p[5] * h)
      }
      val checkMeasure = PathMeasure().apply { setPath(checkFullPath, false) }
      val checkTotalLength = checkMeasure.length
      val checkSegmentPath = Path()
      val checkStroke = Stroke(
        width = FluidSelectionCheckStroke * minDim,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
      )
      val ringStroke = Stroke(width = ringPx)
      val rimStroke = Stroke(width = rimStrokePx)

      onDrawBehind {
        val fillProgress = fill()
        val shown = fillProgress.coerceIn(0f, 1f)
        val pressProgress = press()

        // Col numero (ringAtRest falso) il segno spento non c'e': anello e velo arrivano col disco.
        if (!ringAtRest && shown <= 0f) return@onDrawBehind

        val pressScale = fluidSelectionPressScale(pressProgress, reducedMotion)
        scale(scaleX = pressScale, scaleY = pressScale, pivot = Offset(w / 2f, h / 2f)) {
          // 1. Ombra ambientale sobria quando il cappuccio di vetro è pieno.
          if (glassCapActive && shown > 0.01f) {
            translate(left = 0f, top = shadowOffsetPx) {
              drawOutline(outline = fullOutline, color = shadowColor, alpha = shown)
            }
          }

          // 2. Pozzetto incassato a riposo (o velo scuro sopra foto).
          if (onPhoto && shown < 1f && ringAtRest) {
            drawOutline(
              outline = fullOutline,
              color = Color.Black.copy(alpha = FluidSelectionMarkDefaults.PhotoScrimAlpha * (1f - shown)),
            )
          } else if (!onPhoto && ringAtRest && shown < 1f) {
            val restAlpha = 1f - shown
            drawOutline(outline = fullOutline, color = wellFill, alpha = restAlpha)
            if (glassCapActive) {
              drawOutline(outline = fullOutline, brush = wellDepthBrush, alpha = restAlpha)
            }
          }

          // 3. Riempimento pieno d'accento + cappuccio di vetro calibrato.
          if (shown > 0f) {
            drawOutline(outline = fullOutline, color = fillColor, alpha = shown)
            if (glassCapActive) {
              val pressGlow = (pressProgress.coerceIn(0f, 1f) * 0.06f)
              drawOutline(outline = fullOutline, brush = capSheenBrush, alpha = shown)
              if (pressGlow > 0.001f) {
                drawOutline(outline = fullOutline, color = Color.White, alpha = pressGlow * shown)
              }
              translate(left = rimStrokePx / 2f, top = rimStrokePx / 2f) {
                drawOutline(
                  outline = rimOutline,
                  brush = capRimBrush,
                  style = rimStroke,
                  alpha = shown,
                )
              }
            }
          }

          // 4. Anello di contorno (sulla foto l'anello bianco resta anche a segno pieno per staccare).
          val ringColor = if (onPhoto) idleRing else lerp(idleRing, fillColor, shown)
          val ringAlpha = when {
            !ringAtRest -> shown
            onPhoto -> 1f
            glassCapActive -> 1f - shown * 0.85f
            else -> 1f
          }
          if (ringAlpha > 0.001f) {
            translate(left = ringPx / 2f, top = ringPx / 2f) {
              drawOutline(
                outline = ringOutline,
                color = ringColor,
                style = ringStroke,
                alpha = ringAlpha,
              )
            }
          }

          // 5. Spunta progressiva fluida oppure trattino indeterminato centrato.
          if (shown > 0f && check != null) {
            val strokeProgress = fluidSelectionStrokeProgress(fillProgress, reducedMotion)
            if (strokeProgress > 0.001f) {
              if (indeterminate) {
                val halfSpan = 0.22f * w * strokeProgress
                val cy = h * 0.5f
                val cx = w * 0.5f
                drawLine(
                  color = check,
                  start = Offset(cx - halfSpan, cy),
                  end = Offset(cx + halfSpan, cy),
                  strokeWidth = checkStroke.width,
                  cap = StrokeCap.Round,
                  alpha = shown,
                )
              } else if (checkTotalLength > 0f) {
                checkSegmentPath.reset()
                checkMeasure.getSegment(0f, checkTotalLength * strokeProgress, checkSegmentPath, true)
                drawPath(
                  path = checkSegmentPath,
                  color = check,
                  alpha = shown,
                  style = checkStroke,
                )
              }
            }
          }
        }
      }
    },
  )
}
