package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Visibility
import dev.antigravity.fluidengine.ui.fluid.icons.VisibilityOff
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneShape
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneTouch
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Stile di presentazione del messaggio d'errore sotto [FluidTextField] (Ondata B · P6 · F8.142b).
 *
 * - [Inline] (di serie): testo in linea sotto il campo, 100% retrocompatibile con le app esistenti.
 * - [Pill]: pillola fluttuante [FluidInputErrorPill] in vero vetro liquido tinto AGSL con entrata morbida dal basso
 *   e uscita in sfocatura.
 */
enum class FluidTextFieldErrorStyle {
  Inline,
  Pill,
}

/**
 * A text field.
 *
 * Material's outlined field carries a floating label that animates into the border, an indicator
 * line, and a focus colour change — three moving parts announcing a box you can type in. iOS gives
 * it a quiet filled rect and lets the caret do the talking. The one piece of interaction it does add
 * is the clear button, which appears only while there is something to clear.
 *
 * Questa e' la forma a [String]: comoda per un campo che vuole solo il testo. Chi ha bisogno del
 * cursore — un editor con i pulsanti di formattazione, che devono scrivere dove si sta scrivendo e
 * non in fondo — usa l'overload a [TextFieldValue], di cui questo e' un guscio: la selezione vive
 * qui dentro e il chiamante continua a vedere una stringa.
 *
 * **Ondata B · P6 (F8.142b):**
 * - **Vero vetro liquido AGSL (`GlassBody8`)** ([glass] = `true` di serie): usa un unico campo SDF reale
 *   dell'engine (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`, zero 3D finto dipinto in Canvas, zero gradienti
 *   a bolla) con rifrazione ottica, filo speculare e `backdrop` risolto in automatico via
 *   `currentCanvasBackdrop() ?: currentGlassBackdrop()`. Sopra un pannello di vetro esistente
 *   (`LocalFluidCanvasIsGlass`) mantiene il pozzo opaco per evitare vetro-su-vetro. Con `glass = false` resta il
 *   pozzo piatto classico.
 * - **Pulsante `×` a goccia liquida nel campo SDF** ([clearDroplet] = `true` di serie): a campo vuoto è una sola
 *   lastra di vetro liquido puro; appena compare testo (e viceversa quando si svuota) la goccia `×` si stacca e si
 *   rifonde attraverso il **vero ponte liquido smooth-minimum del kernel `GlassBody8`**, specchiato in RTL, con
 *   diametro limitato a `48 dp` anche al 200% di scala del testo e **0 ricatture extra del fondale a riposo**.
 * - **Scossa errore secca `200 ms`** ([shakeOnError] = `true` di serie): spostamento `[0, -2, 2, -2, 2, 0] dp` con
 *   `easeIn` per passo quando [isError] diventa vero o cambia [errorTrigger], rispettando `reducedMotion`.
 * - **Pillola errore in vero vetro tinto** ([errorStyle] = [FluidTextFieldErrorStyle.Pill]): mostra
 *   [FluidInputErrorPill] sullo stesso `backdrop` invece del testo errore classico in linea (`Inline` resta il default).
 *
 * @param secret un campo che contiene un segreto (una password, una chiave, un token): il testo e'
 *   puntini, e un occhio a destra lo mostra e lo nasconde.
 * @param glass abilita il vero vetro liquido AGSL; falso ripristina il pozzo piatto classico.
 * @param clearDroplet abilita il pulsante `×` a goccia liquida che si stacca e si rifonde col testo.
 * @param shakeOnError abilita la scossa orizzontale da 200 ms all'ingresso in stato di errore.
 * @param errorTrigger contatore opzionale da incrementare per ripetere scossa e ingresso pillola su invii falliti ripetuti.
 * @param errorStyle stile del testo di errore ([FluidTextFieldErrorStyle.Inline] di serie, oppure [FluidTextFieldErrorStyle.Pill]).
 * @param backdrop fondale opzionale da rifrangere quando [glass] è attivo; null usa `currentCanvasBackdrop() ?: currentGlassBackdrop()`.
 */
@Composable
fun FluidTextField(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  label: String? = null,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  isError: Boolean = false,
  supportingText: String? = null,
  minHeight: androidx.compose.ui.unit.Dp = FluidTextFieldDefaults.MinHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  showClearButton: Boolean = singleLine,
  secret: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  glass: Boolean = true,
  clearDroplet: Boolean = true,
  shakeOnError: Boolean = true,
  errorTrigger: Int = 0,
  errorStyle: FluidTextFieldErrorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop: GlassBackdropState? = null,
) {
  FluidTextFieldText(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = placeholder,
    label = label,
    enabled = enabled,
    readOnly = readOnly,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    isError = isError,
    supportingText = supportingText,
    minHeight = minHeight,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    visualTransformation = visualTransformation,
    showClearButton = showClearButton,
    secret = secret,
    leading = leading,
    trailing = trailing,
    extras = null,
    glass = glass,
    clearDroplet = clearDroplet,
    shakeOnError = shakeOnError,
    errorTrigger = errorTrigger,
    errorStyle = errorStyle,
    backdrop = backdrop,
  )
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidTextField(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  label: String? = null,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  isError: Boolean = false,
  supportingText: String? = null,
  minHeight: androidx.compose.ui.unit.Dp = FluidTextFieldDefaults.MinHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  showClearButton: Boolean = singleLine,
  secret: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) = FluidTextField(
  value = value,
  onValueChange = onValueChange,
  modifier = modifier,
  placeholder = placeholder,
  label = label,
  enabled = enabled,
  readOnly = readOnly,
  singleLine = singleLine,
  minLines = minLines,
  maxLines = maxLines,
  isError = isError,
  supportingText = supportingText,
  minHeight = minHeight,
  keyboardOptions = keyboardOptions,
  keyboardActions = keyboardActions,
  visualTransformation = visualTransformation,
  showClearButton = showClearButton,
  secret = secret,
  leading = leading,
  trailing = trailing,
  glass = true,
  clearDroplet = true,
  shakeOnError = true,
  errorTrigger = 0,
  errorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop = null,
)

/**
 * Le estensioni interne del campo (F8.3): quello che i campi speciali (password, unità, incolla) aggiungono al campo di
 * sempre senza un aspetto loro. Null in [FluidTextField]: il campo di prima, nodo per nodo.
 */
internal class FluidTextFieldExtras(
  val contentType: ContentType? = null,
  val revealed: MutableState<Boolean>? = null,
  val fieldModifier: Modifier = Modifier,
  val leadingWide: (@Composable () -> Unit)? = null,
  val trailingWide: (@Composable () -> Unit)? = null,
  val supporting: (@Composable () -> Unit)? = null,
)

/** La forma a [String] con le [extras] interne (F8.3). */
@Composable
internal fun FluidTextFieldText(
  value: String,
  onValueChange: (String) -> Unit,
  modifier: Modifier,
  placeholder: String?,
  label: String?,
  enabled: Boolean,
  readOnly: Boolean,
  singleLine: Boolean,
  minLines: Int,
  maxLines: Int,
  isError: Boolean,
  supportingText: String?,
  minHeight: Dp,
  keyboardOptions: KeyboardOptions,
  keyboardActions: KeyboardActions,
  visualTransformation: VisualTransformation,
  showClearButton: Boolean,
  secret: Boolean,
  leading: (@Composable () -> Unit)?,
  trailing: (@Composable () -> Unit)?,
  extras: FluidTextFieldExtras?,
  glass: Boolean = true,
  clearDroplet: Boolean = true,
  shakeOnError: Boolean = true,
  errorTrigger: Int = 0,
  errorStyle: FluidTextFieldErrorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop: GlassBackdropState? = null,
) {
  var fieldValue by remember { mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length))) }
  val current = fieldValue.copy(text = value)
  SideEffect {
    if (current.selection != fieldValue.selection || current.composition != fieldValue.composition) {
      fieldValue = current
    }
  }
  var lastText by remember(value) { mutableStateOf(value) }

  FluidTextFieldCore(
    value = current,
    onValueChange = { new ->
      fieldValue = new
      val changed = lastText != new.text
      lastText = new.text
      if (changed) onValueChange(new.text)
    },
    modifier = modifier,
    placeholder = placeholder,
    label = label,
    enabled = enabled,
    readOnly = readOnly,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    isError = isError,
    supportingText = supportingText,
    minHeight = minHeight,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    visualTransformation = visualTransformation,
    showClearButton = showClearButton,
    secret = secret,
    leading = leading,
    trailing = trailing,
    extras = extras,
    glass = glass,
    clearDroplet = clearDroplet,
    shakeOnError = shakeOnError,
    errorTrigger = errorTrigger,
    errorStyle = errorStyle,
    backdrop = backdrop,
  )
}

/**
 * The text field, with the caret.
 *
 * E' la forma da usare quando qualcosa fuori dal campo deve sapere dov'e' il cursore o cambiare la
 * selezione: i pulsanti di un editor Markdown, un «inserisci qui». Le operazioni tipiche stanno in
 * [FluidTextEdit], pure, cosi' il chiamante non ricalcola gli indici a mano.
 */
@Composable
fun FluidTextField(
  value: TextFieldValue,
  onValueChange: (TextFieldValue) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  label: String? = null,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  isError: Boolean = false,
  supportingText: String? = null,
  minHeight: androidx.compose.ui.unit.Dp = FluidTextFieldDefaults.MinHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  showClearButton: Boolean = singleLine,
  secret: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  glass: Boolean = true,
  clearDroplet: Boolean = true,
  shakeOnError: Boolean = true,
  errorTrigger: Int = 0,
  errorStyle: FluidTextFieldErrorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop: GlassBackdropState? = null,
) {
  FluidTextFieldCore(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = placeholder,
    label = label,
    enabled = enabled,
    readOnly = readOnly,
    singleLine = singleLine,
    minLines = minLines,
    maxLines = maxLines,
    isError = isError,
    supportingText = supportingText,
    minHeight = minHeight,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    visualTransformation = visualTransformation,
    showClearButton = showClearButton,
    secret = secret,
    leading = leading,
    trailing = trailing,
    extras = null,
    glass = glass,
    clearDroplet = clearDroplet,
    shakeOnError = shakeOnError,
    errorTrigger = errorTrigger,
    errorStyle = errorStyle,
    backdrop = backdrop,
  )
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidTextField(
  value: TextFieldValue,
  onValueChange: (TextFieldValue) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  label: String? = null,
  enabled: Boolean = true,
  readOnly: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  isError: Boolean = false,
  supportingText: String? = null,
  minHeight: androidx.compose.ui.unit.Dp = FluidTextFieldDefaults.MinHeight,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  showClearButton: Boolean = singleLine,
  secret: Boolean = false,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) = FluidTextField(
  value = value,
  onValueChange = onValueChange,
  modifier = modifier,
  placeholder = placeholder,
  label = label,
  enabled = enabled,
  readOnly = readOnly,
  singleLine = singleLine,
  minLines = minLines,
  maxLines = maxLines,
  isError = isError,
  supportingText = supportingText,
  minHeight = minHeight,
  keyboardOptions = keyboardOptions,
  keyboardActions = keyboardActions,
  visualTransformation = visualTransformation,
  showClearButton = showClearButton,
  secret = secret,
  leading = leading,
  trailing = trailing,
  glass = true,
  clearDroplet = true,
  shakeOnError = true,
  errorTrigger = 0,
  errorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop = null,
)

/**
 * FY-58 · Decide se [FluidTextField] usa il vero vetro liquido AGSL e quale fondale campiona:
 * - se sta su un pannello gia' di vetro (`onGlass == true`, es. `FluidListGroup(glass = true)`, `FluidCard(glass = true)`,
 *   foglio modale), resta pozzo opaco (evita vetro-su-vetro e ombra ritagliata);
 * - se sta in un contenitore opaco (`FluidListGroup(glass = false)` / `FluidCard(glass = false)`), i fondali d'ambiente
 *   e di chrome in scope sono nulli (`explicitBackdrop == null && canvasBackdrop == null && chromeBackdrop == null`),
 *   quindi resta pozzo opaco e non campiona mai lo sfondo dietro la card opaca (niente effetto raggi X).
 */
internal fun fluidTextFieldResolveGlass(
  glass: Boolean,
  onGlass: Boolean,
  explicitBackdrop: GlassBackdropState?,
  canvasBackdrop: GlassBackdropState?,
  chromeBackdrop: GlassBackdropState?,
): Pair<Boolean, GlassBackdropState?> {
  val resolved = explicitBackdrop ?: canvasBackdrop ?: chromeBackdrop
  val useRealGlass = glass && !onGlass && resolved != null
  return useRealGlass to resolved
}

/**
 * Il pozzo del campo di testo, del colore che [FluidTextField] si dà dove sta: velato sulla pagina, opaco del colore del
 * pannello sopra il vetro, tinto d'errore con [isError]. Lo usano i campi che disegnano più pozzi (il campo a codice,
 * F8.3), così una casella del codice è lo stesso incavo del campo accanto.
 *
 * **Sopra il vetro è un incavo, in tutti e due i temi (R39 · M-175).** In chiaro è la pellicola scurita verso l'inchiostro
 * (come prima); in scuro è la pellicola scurita verso il nero ([FluidTextFieldDarkRecess]). Prima in scuro andava verso
 * `onSurface`, cioè si **schiariva** (`#5C5C61` sulla pellicola): una piastra più chiara del pannello, non un incavo, e col
 * testo secondario a 2,88:1. Il segnaposto lo porta a 4,5:1 contro questo colore [fluidTextFieldPlaceholderColor].
 */
@Composable
internal fun fluidTextFieldWellColor(isError: Boolean): Color {
  val scheme = MaterialTheme.colorScheme
  val onGlass = LocalFluidCanvasIsGlass.current
  val film = GlassDefaults.glassFilm()
  return when {
    onGlass && isError -> lerp(film, scheme.error, 0.22f)
    onGlass -> if (GlassDefaults.isDarkSurface()) lerp(film, Color.Black, FluidTextFieldDarkRecess) else lerp(film, scheme.onSurface, 0.18f)
    isError -> scheme.error.copy(alpha = 0.10f)
    else -> scheme.onSurface.copy(alpha = fluidQuietFillAlpha(GlassDefaults.isDarkSurface()))
  }
}

/** Quanto la pellicola del vetro scuro si scurisce verso il nero per fare l'incavo del campo (R39 · M-175). */
internal const val FluidTextFieldDarkRecess: Float = 0.40f

/**
 * Il contrasto che il segnaposto raggiunge contro il pozzo: 4,5:1 (WCAG 1.4.3) più un filo, perché il bordo sfumato del
 * testo non lo porti sotto la soglia quando lo si misura sui pixel.
 */
internal const val FluidTextFieldPlaceholderContrast: Float = 4.6f

/**
 * Il colore del segnaposto di un campo con un pozzo piatto (R39 · M-175): [base] (di serie `onSurfaceVariant`) se contro il pozzo
 * fa già [FluidTextFieldPlaceholderContrast]; altrimenti **del minimo che serve** verso [onSurface], o verso il nero o il
 * bianco se nemmeno `onSurface` ci arriva, così resta lo stesso grigio, solo più netto. Pura: aritmetica di colori.
 *
 * @param well il pozzo; se è velato (fuori dal vetro) si legge composto su [ground].
 * @param ground la pagina sotto un pozzo velato (`surface`).
 */
internal fun fluidTextFieldPlaceholderColor(base: Color, well: Color, ground: Color, onSurface: Color): Color {
  val seen = well.compositeOver(ground)
  fun ratio(c: Color) = fluidContrastRatio(c, seen)
  if (ratio(base) >= FluidTextFieldPlaceholderContrast) return base
  val extreme = if (seen.luminance() > 0.18f) Color.Black else Color.White
  val target = if (ratio(onSurface) >= FluidTextFieldPlaceholderContrast) onSurface else extreme
  var low = 0f
  var high = 1f
  repeat(14) {
    val mid = (low + high) / 2f
    if (ratio(lerp(base, target, mid)) >= FluidTextFieldPlaceholderContrast) high = mid else low = mid
  }
  return lerp(base, target, high)
}

/** Il segnaposto di un campo: [fluidTextFieldPlaceholderColor] sul suo pozzo piatto, o `onSurfaceVariant` se il pozzo è vetro vero. */
@Composable
private fun fluidTextFieldPlaceholder(well: Color?): Color {
  val scheme = MaterialTheme.colorScheme
  if (well == null) return scheme.onSurfaceVariant
  return remember(scheme.onSurfaceVariant, scheme.onSurface, scheme.surface, well) {
    fluidTextFieldPlaceholderColor(scheme.onSurfaceVariant, well, scheme.surface, scheme.onSurface)
  }
}

// ================================================================================================================
// Geometria pura del campo SDF `GlassBody8` a 2 lastre (corpo campo + goccia circolare `×`)
// ================================================================================================================

/**
 * Geometria risolta in pixel locali del campo [FluidTextField] con goccia liquida `×`. Pura, deterministica e
 * identica fra Compose (`PhysicsPlaneShape` -> `GlassBody8`) e il banco AGSL (`tools/glassbench/render.py`).
 *
 * @property bodyRect rettangolo locale della capsula principale del campo.
 * @property dropletRect rettangolo locale della goccia circolare `×` (centrata verticalmente, tetto `48 dp`).
 * @property bodyWidthPx larghezza attuale della capsula principale.
 * @property dropletDiameterPx diametro della goccia circolare `×` (min(altezza, `48 dp`)).
 * @property gapPx varco fra corpo e goccia a riposo staccato (`0,25 × diameter`).
 * @property apartPx spostamento totale riservato a fine riga a goccia staccata (`diameter + gap`).
 * @property singleMergedSlab vero a campo vuoto: il campo SDF ha una sola lastra continua.
 * @property neck coordinata del collo liquido (`-1` separati, `0` rottura, `+1` menisco pieno) per `GlassBody8`.
 * @property isResting vero quando il campo è fermo (vuoto o goccia separata): abilita 0 ricatture extra.
 */
@Immutable
internal data class FluidTextFieldDropletGeometry(
  val bodyRect: Rect,
  val dropletRect: Rect,
  val bodyWidthPx: Float,
  val dropletDiameterPx: Float,
  val gapPx: Float,
  val apartPx: Float,
  val singleMergedSlab: Boolean,
  val neck: Float,
  val isResting: Boolean,
  val dropletScale: Float = 1f,
  val dropletKickPx: Float = 0f,
) {
  /** Costruisce il [PhysicsPlaneShape] reale per `fluidPhysicsSurfaceInked` (`GlassBody8`), traslato del margine palco. */
  fun toPlaneShape(
    offsetX: Float,
    offsetY: Float,
    nominalBlendPx: Float,
    touch: PhysicsPlaneTouch? = null,
    motion: Float = 0f,
  ): PhysicsPlaneShape {
    val shiftedBody = bodyRect.translate(offsetX, offsetY)
    val bodyRadius = shiftedBody.minDimension * 0.5f
    val bodySlab = FluidForm.Slab(
      frame = shiftedBody,
      cornerRadii = FluidCornerRadii.all(bodyRadius),
      smoothing = 0f,
    )
    val slabs = if (singleMergedSlab) {
      listOf(bodySlab)
    } else {
      val shiftedDrop = dropletRect.translate(offsetX, offsetY)
      val dropRadius = shiftedDrop.minDimension * 0.5f
      listOf(
        bodySlab,
        FluidForm.Slab(
          frame = shiftedDrop,
          cornerRadii = FluidCornerRadii.all(dropRadius),
          smoothing = 0f,
        ),
      )
    }
    return PhysicsPlaneShape(
      slabs = slabs,
      nominalBlend = if (singleMergedSlab) 0f else nominalBlendPx,
      neck = if (singleMergedSlab) -1f else neck,
      pinch = PhysicsPlaneNeckPinch,
      motion = motion,
      resting = isResting,
      touch = touch,
      recipeShortPx = bodyRect.height.coerceAtLeast(1f),
    )
  }
}

/**
 * Calcola la geometria a 1 o 2 lastre del campo di testo con goccia `×` al progresso [detach] (`0` = capsula unica
 * vuota, `1` = goccia `×` staccata), verso [merging] e direzione [rtl]. Pura.
 *
 * Il ritiro quadratico del corpo (`bodyPull = 1 - (1 - p)²`) apre il varco geometrico intorno a `detach ≈ 0,55`, così
 * per tutta la finestra `0,55..0,84` le due lastre reali si parlano attraverso il ponte smooth-minimum di `GlassBody8`
 * con rifrazione ottica autentica prima della strozzatura finale.
 */
internal fun fluidTextFieldDropletGeometry(
  totalWidthPx: Float,
  heightPx: Float,
  maxDropletPx: Float,
  detach: Float,
  merging: Boolean = false,
  rtl: Boolean = false,
): FluidTextFieldDropletGeometry {
  val safeW = if (totalWidthPx.isFinite()) totalWidthPx.coerceAtLeast(1f) else 1f
  val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(1f) else 1f
  val safeMaxDrop = if (maxDropletPx.isFinite()) maxDropletPx.coerceAtLeast(1f) else safeH
  val diameter = min(safeH, safeMaxDrop)
  val gap = diameter * FluidInputMotion.DropletGapRatio
  val apart = diameter + gap
  val minBody = max(safeH, safeW * 0.45f).coerceAtMost(safeW)
  val effectiveApart = (safeW - minBody).coerceIn(0f, apart)

  val safeDetach = if (detach.isFinite()) detach.coerceIn(0f, 1.20f) else 0f
  val clamped = safeDetach.coerceIn(0f, 1f)
  val bodyPull = 1f - (1f - clamped) * (1f - clamped)
  val overshoot = if (merging) 0f else (safeDetach - 1f).coerceAtLeast(0f)
  val bodyWidth = (safeW - effectiveApart * (bodyPull + overshoot * FluidInputMotion.DropletBodyOvershootGain))
    .coerceIn(minBody, safeW)

  val singleMergedSlab = clamped <= FluidInputMotion.RestMergedThreshold
  val neck = if (singleMergedSlab) -1f else FluidInputMotion.dropletNeck(clamped, merging)
  val isResting = singleMergedSlab ||
    (clamped >= FluidInputMotion.RestApartThreshold && !merging && neck <= -0.999f && overshoot <= 0.001f)

  val apartFraction = if (apart > 0f) (effectiveApart / apart).coerceIn(0f, 1f) else 0f
  val dropletScale = FluidInputMotion.dropletLandingScale(safeDetach, merging)
  val dropletKick = FluidInputMotion.dropletLandingKickPx(gap, diameter, safeDetach, merging) * apartFraction
  val scaledHalfDrop = (diameter * 0.5f) * dropletScale
  val dropCenterX = safeW - diameter * 0.5f + dropletKick
  val dropCenterY = safeH * 0.5f

  val rawBody = Rect(0f, 0f, bodyWidth, safeH)
  val rawDrop = Rect(
    left = dropCenterX - scaledHalfDrop,
    top = dropCenterY - scaledHalfDrop,
    right = dropCenterX + scaledHalfDrop,
    bottom = dropCenterY + scaledHalfDrop,
  )

  fun mirror(rect: Rect): Rect = if (!rtl) rect else Rect(
    left = safeW - rect.right,
    top = rect.top,
    right = safeW - rect.left,
    bottom = rect.bottom,
  )

  return FluidTextFieldDropletGeometry(
    bodyRect = mirror(rawBody),
    dropletRect = mirror(rawDrop),
    bodyWidthPx = bodyWidth,
    dropletDiameterPx = diameter,
    gapPx = gap,
    apartPx = effectiveApart,
    singleMergedSlab = singleMergedSlab,
    neck = neck,
    isResting = isResting,
    dropletScale = dropletScale,
    dropletKickPx = dropletKick,
  )
}

/** Raggio di fusione nominale per il ponte liquido `GlassBody8` di [FluidTextField]: copre l'intero varco. */
internal fun fluidTextFieldNominalBlendPx(dropletDiameterPx: Float, density: Float): Float =
  max(18f * density.coerceAtLeast(0.5f), dropletDiameterPx * 0.45f)

private object FieldDropletStageSlot
private object FieldDropletContentSlot

@Stable
private class FieldDropletShapeCache {
  private var lastW = Float.NaN
  private var lastH = Float.NaN
  private var lastMaxDrop = Float.NaN
  private var lastBleed = Float.NaN
  private var lastDetach = Float.NaN
  private var lastMerging = false
  private var lastRtl = false
  private var lastPress = Float.NaN
  private var lastTouchX = Float.NaN
  private var lastTouchY = Float.NaN
  private var lastReduced = false
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(
    widthPx: Float,
    heightPx: Float,
    maxDropletPx: Float,
    density: Float,
    bleedPx: Float,
    detach: Float,
    merging: Boolean,
    rtl: Boolean,
    pressProgress: Float,
    touchX: Float,
    touchY: Float,
    reducedMotion: Boolean,
  ): PhysicsPlaneShape {
    val cached = lastShape
    val effectivePress = if (reducedMotion) pressProgress * 0.4f else pressProgress
    if (cached != null &&
      lastW == widthPx &&
      lastH == heightPx &&
      lastMaxDrop == maxDropletPx &&
      lastBleed == bleedPx &&
      lastDetach == detach &&
      lastMerging == merging &&
      lastRtl == rtl &&
      lastPress == effectivePress &&
      sameFloat(lastTouchX, touchX) &&
      sameFloat(lastTouchY, touchY) &&
      lastReduced == reducedMotion
    ) {
      return cached
    }
    val geo = fluidTextFieldDropletGeometry(
      totalWidthPx = widthPx,
      heightPx = heightPx,
      maxDropletPx = maxDropletPx,
      detach = detach,
      merging = merging,
      rtl = rtl,
    )
    val touch = if (effectivePress > 0.001f) {
      PhysicsPlaneTouch(
        amount = effectivePress.fastCoerceIn(0f, 1f),
        x = if (touchX.isFinite()) touchX + bleedPx else Float.NaN,
        y = if (touchY.isFinite()) touchY + bleedPx else Float.NaN,
        fill = 0f,
      )
    } else {
      null
    }
    val clamped = detach.coerceIn(0f, 1f)
    val overshoot = if (merging) 0f else (detach - 1f).coerceAtLeast(0f)
    val motion = if (reducedMotion || geo.isResting) 0f else {
      val travelWeight = (4f * clamped * (1f - clamped)).coerceIn(0f, 1f) * 0.45f
      val bounceWeight = (overshoot / FluidInputMotion.DropletDetachPeakOvershoot).coerceIn(0f, 1f) * 0.18f
      max(travelWeight, bounceWeight)
    }
    val built = geo.toPlaneShape(
      offsetX = bleedPx,
      offsetY = bleedPx,
      nominalBlendPx = fluidTextFieldNominalBlendPx(geo.dropletDiameterPx, density),
      touch = touch,
      motion = motion,
    )
    lastW = widthPx
    lastH = heightPx
    lastMaxDrop = maxDropletPx
    lastBleed = bleedPx
    lastDetach = detach
    lastMerging = merging
    lastRtl = rtl
    lastPress = effectivePress
    lastTouchX = touchX
    lastTouchY = touchY
    lastReduced = reducedMotion
    lastShape = built
    return built
  }

  private fun sameFloat(a: Float, b: Float): Boolean =
    (a.isNaN() && b.isNaN()) || a == b
}

// ================================================================================================================
// Nucleo di composizione e resa di FluidTextField
// ================================================================================================================

/** Il corpo del campo, con le [extras] interne dei campi speciali (F8.3); null è il campo di sempre. */
@Composable
internal fun FluidTextFieldCore(
  value: TextFieldValue,
  onValueChange: (TextFieldValue) -> Unit,
  modifier: Modifier,
  placeholder: String?,
  label: String?,
  enabled: Boolean,
  readOnly: Boolean,
  singleLine: Boolean,
  minLines: Int,
  maxLines: Int,
  isError: Boolean,
  supportingText: String?,
  minHeight: Dp,
  keyboardOptions: KeyboardOptions,
  keyboardActions: KeyboardActions,
  visualTransformation: VisualTransformation,
  showClearButton: Boolean,
  secret: Boolean,
  leading: (@Composable () -> Unit)?,
  trailing: (@Composable () -> Unit)?,
  extras: FluidTextFieldExtras?,
  glass: Boolean = true,
  clearDroplet: Boolean = true,
  shakeOnError: Boolean = true,
  errorTrigger: Int = 0,
  errorStyle: FluidTextFieldErrorStyle = FluidTextFieldErrorStyle.Inline,
  backdrop: GlassBackdropState? = null,
) {
  val scheme = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val motionPolicy = LocalFluidMotionPolicy.current
  val reducedMotion = motionPolicy.reducedMotion
  val interactionSource = remember { MutableInteractionSource() }

  val oneLine = singleLine && minLines <= 1
  val lineCap = if (oneLine) 1 else maxLines.takeIf { it > 1 && it >= minLines } ?: Int.MAX_VALUE
  val clearButton = showClearButton && oneLine && !secret
  val useDroplet = clearButton && clearDroplet
  val dropletOut = useDroplet && value.text.isNotEmpty() && enabled && !readOnly

  val localRevealed = remember { mutableStateOf(false) }
  val revealState = extras?.revealed ?: localRevealed
  var revealed by revealState
  val masked = secret && !revealed
  val transformation = if (masked) PasswordVisualTransformation() else visualTransformation
  val options = if (secret && keyboardOptions == KeyboardOptions.Default) {
    FluidSecretKeyboardOptions
  } else {
    keyboardOptions
  }

  // --- Scossa errore secca 200 ms ([0, -2, 2, -2, 2, 0] dp, easeIn per passo, rispetto reducedMotion) ---
  val shakeTimeMs = remember { Animatable(0f) }
  var previousError by remember { mutableStateOf(isError) }
  var previousTrigger by remember { mutableStateOf(errorTrigger) }
  LaunchedEffect(isError, errorTrigger, shakeOnError, reducedMotion) {
    val newlyErrored = isError && !previousError
    val retriggered = isError && errorTrigger != previousTrigger
    previousError = isError
    previousTrigger = errorTrigger
    if (shakeOnError && (newlyErrored || retriggered)) {
      if (reducedMotion) {
        shakeTimeMs.snapTo(0f)
      } else {
        shakeTimeMs.snapTo(0f)
        val duration = (FluidInputMotion.ShakeDurationMillis * motionPolicy.specScale)
          .roundToInt().coerceAtLeast(1)
        shakeTimeMs.animateTo(
          targetValue = FluidInputMotion.ShakeDurationMillis.toFloat(),
          animationSpec = tween(durationMillis = duration, easing = LinearEasing),
        )
        shakeTimeMs.snapTo(0f)
      }
    }
  }

  // --- Progresso della goccia `×` (0 = 1 lastra continua, 1 = 2 lastre separate nel campo SDF `GlassBody8`) ---
  val dropletProgress = remember { Animatable(if (dropletOut) 1f else 0f) }
  var merging by remember { mutableStateOf(false) }
  LaunchedEffect(dropletOut, reducedMotion) {
    val target = if (dropletOut) 1f else 0f
    if (reducedMotion) {
      merging = false
      dropletProgress.snapTo(target)
    } else {
      merging = !dropletOut && dropletProgress.value > FluidInputMotion.RestMergedThreshold
      dropletProgress.animateTo(
        targetValue = target,
        animationSpec = if (dropletOut) {
          FluidInputMotion.dropletDetachSpec()
        } else {
          FluidInputMotion.dropletMergeSpec()
        },
      )
      merging = false
    }
  }

  val onGlass = LocalFluidCanvasIsGlass.current
  val darkSide = GlassDefaults.isDarkSurface()
  val wellColor = fluidTextFieldWellColor(isError)
  val wellShape = if (oneLine) FluidCapsuleShape else FluidTextFieldMultilineShape
  val (useRealGlass, availableBackdrop) = fluidTextFieldResolveGlass(
    glass = glass,
    onGlass = onGlass,
    explicitBackdrop = backdrop,
    canvasBackdrop = currentCanvasBackdrop(),
    chromeBackdrop = LocalGlassBackdrop.current,
  )
  // R39 · M-175: sul pozzo piatto (dentro un gruppo sul vetro, o fuori dal vetro) il segnaposto arriva a 4,5:1 contro il pozzo.
  val placeholderColor = fluidTextFieldPlaceholder(if (useRealGlass) null else wellColor)
  val resolvedBackdrop = availableBackdrop ?: currentGlassBackdrop()
  val neutralTint = GlassDefaults.floatingTint()
  val fieldTint = remember(isError, scheme.error, darkSide, wellColor, neutralTint) {
    if (isError) {
      GlassTint(
        overlay = scheme.error.copy(alpha = if (darkSide) 0.22f else 0.14f),
        fallback = wellColor,
        hairline = scheme.error.copy(alpha = 0.42f),
        mode = GlassTintMode.Colored,
      )
    } else {
      neutralTint
    }
  }
  val fieldInk = rememberGlassInk()
  val maxDropletPx = with(density) { FluidTextFieldDefaults.MaxDropletDiameter.toPx() }

  Column(
    modifier = modifier
      .fillMaxWidth()
      .fluidDimmed(enabled, 0.38f)
      .graphicsLayer {
        val dxDp = FluidInputMotion.shakeOffsetDp(shakeTimeMs.value)
        translationX = if (dxDp == 0f) 0f else with(density) { dxDp.dp.toPx() }
      },
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    BasicTextField(
      value = value,
      onValueChange = onValueChange,
      modifier = if (extras == null) {
        Modifier.fillMaxWidth().fluidNotificationFocusedField()
      } else {
        val type = extras.contentType
        Modifier.fillMaxWidth().fluidNotificationFocusedField().then(extras.fieldModifier)
          .then(if (type != null) Modifier.semantics { contentType = type } else Modifier)
      },
      enabled = enabled,
      readOnly = readOnly,
      singleLine = oneLine,
      minLines = minLines,
      maxLines = lineCap,
      textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
      cursorBrush = SolidColor(if (isError) scheme.error else scheme.primary),
      keyboardOptions = options,
      keyboardActions = keyboardActions,
      visualTransformation = transformation,
      interactionSource = interactionSource,
      decorationBox = { innerTextField ->
        val fieldSurface: @Composable () -> Unit = {
          if (!useDroplet) {
            // Percorso senza goccia (multiline, secret, showClearButton = false o clearDroplet = false):
            // vero vetro liquido AGSL dell'engine quando `useRealGlass`, pozzo piatto classico quando `glass = false` o sopra vetro.
            val surfaceModifier = if (useRealGlass) {
              Modifier
                .fillMaxWidth()
                .glassSurfaceInked(
                  ink = fieldInk,
                  state = resolvedBackdrop,
                  tint = fieldTint,
                  shape = wellShape,
                  role = GlassRole.Floating,
                  optics = GlassDefaults.optics(GlassRole.Floating),
                )
                .fluidClip(wellShape)
            } else {
              Modifier
                .fillMaxWidth()
                .background(wellColor, wellShape)
                .fluidClip(wellShape)
            }
            Row(
              modifier = surfaceModifier
                .heightIn(min = minHeight)
                .padding(horizontal = FluidTextFieldHorizontalPadding, vertical = FluidTextFieldVerticalPadding),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              GlassInkContent(fieldInk, scheme.onSurface) {
                if (leading != null) {
                  CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
                    Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) { leading() }
                  }
                }
                extras?.leadingWide?.let { wide ->
                  CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) { wide() }
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                  if (value.text.isEmpty() && placeholder != null) {
                    Text(
                      text = placeholder,
                      style = MaterialTheme.typography.bodyLarge,
                      color = placeholderColor,
                      maxLines = if (oneLine) 1 else Int.MAX_VALUE,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  innerTextField()
                }
                if (clearButton) {
                  AnimatedVisibility(
                    visible = value.text.isNotEmpty() && enabled && !readOnly,
                    enter = fadeIn(FluidMotion.fadeIn(140)) + scaleIn(FluidMotion.snappy(), initialScale = 0.6f),
                    exit = fadeOut(FluidMotion.fadeOut(120)) + scaleOut(FluidMotion.fadeOut(120), targetScale = 0.6f),
                  ) {
                    FluidClearButton(onClick = { onValueChange(TextFieldValue("")) })
                  }
                }
                if (trailing != null) {
                  CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
                    Box(modifier = Modifier.size(FluidFieldTrailingSize), contentAlignment = Alignment.Center) { trailing() }
                  }
                }
                extras?.trailingWide?.let { wide ->
                  CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) { wide() }
                }
                if (secret) {
                  CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
                    FluidRevealButton(revealed = revealed, enabled = enabled, onToggle = { revealed = !revealed })
                  }
                }
              }
            }
          } else {
            // Percorso a goccia `×`: UNICO campo SDF AGSL `GlassBody8` a 1 o 2 lastre (`fluidPhysicsSurfaceInked` +
            // `PhysicsPlaneShape`), con palco vetro e contenuto fratelli nello stesso `Layout` (0 ricatture a riposo).
            FluidDropletTextFieldHost(
              minHeight = minHeight,
              maxDropletPx = maxDropletPx,
              detach = { dropletProgress.value },
              merging = { merging },
              dropletInteractive = dropletOut,
              useRealGlass = useRealGlass,
              backdrop = resolvedBackdrop,
              tint = fieldTint,
              ink = fieldInk,
              wellColor = wellColor,
              reducedMotion = reducedMotion,
              onClear = { onValueChange(TextFieldValue("")) },
            ) {
              FluidTextFieldInnerRow(
                value = value,
                placeholder = placeholder,
                placeholderColor = placeholderColor,
                oneLine = oneLine,
                leading = leading,
                trailing = trailing,
                extras = extras,
                innerTextField = innerTextField,
              )
            }
          }
        }
        if (label != null) {
          // R40 · ST-01: l'etichetta sta dentro la decorationBox del BasicTextField (pattern Material 3 TextField)
          // cosi' Compose la lega al nodo EditText per TalkBack senza usare contentDescription (che in Compose 1.10.5
          // sostituisce EditableText nella navigazione per carattere/parola/riga/pagina e nei campi password).
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.bodyMedium,
              color = scheme.onSurfaceVariant,
              modifier = Modifier.padding(start = 4.dp),
            )
            fieldSurface()
          }
        } else {
          fieldSurface()
        }
      },
    )

    extras?.supporting?.invoke()
    val hasSupporting = !supportingText.isNullOrBlank()
    if (errorStyle == FluidTextFieldErrorStyle.Pill) {
      FluidInputErrorPill(
        message = supportingText,
        visible = isError && hasSupporting,
        trigger = errorTrigger,
        backdrop = resolvedBackdrop,
        modifier = Modifier.align(Alignment.CenterHorizontally),
      )
      if (!isError && hasSupporting) {
        Text(
          text = supportingText!!,
          style = MaterialTheme.typography.bodySmall,
          color = scheme.onSurfaceVariant,
          modifier = Modifier.padding(start = 4.dp),
        )
      }
    } else if (hasSupporting) {
      Text(
        text = supportingText!!,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) scheme.error else scheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
      )
    }
  }
}

@Composable
private fun FluidTextFieldInnerRow(
  value: TextFieldValue,
  placeholder: String?,
  placeholderColor: Color,
  oneLine: Boolean,
  leading: (@Composable () -> Unit)?,
  trailing: (@Composable () -> Unit)?,
  extras: FluidTextFieldExtras?,
  innerTextField: @Composable () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = FluidTextFieldHorizontalPadding, vertical = FluidTextFieldVerticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (leading != null) {
      CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
        Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) { leading() }
      }
    }
    extras?.leadingWide?.let { wide ->
      CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) { wide() }
    }
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
      if (value.text.isEmpty() && placeholder != null) {
        Text(
          text = placeholder,
          style = MaterialTheme.typography.bodyLarge,
          color = placeholderColor,
          maxLines = if (oneLine) 1 else Int.MAX_VALUE,
          overflow = TextOverflow.Ellipsis,
        )
      }
      innerTextField()
    }
    if (trailing != null) {
      CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) {
        Box(modifier = Modifier.size(FluidFieldTrailingSize), contentAlignment = Alignment.Center) { trailing() }
      }
    }
    extras?.trailingWide?.let { wide ->
      CompositionLocalProvider(LocalContentColor provides scheme.onSurfaceVariant) { wide() }
    }
  }
}

/**
 * Palco a due slot fratelli per [FluidTextField] con goccia `×`:
 * - [FieldDropletStageSlot]: un unico nodo `fluidPhysicsSurfaceInked` (`GlassBody8` a 1 o 2 lastre, allargato del
 *   `bleedDp >= 24 dp` per l'ombra del vetro e la pressione senza alterare il layout);
 * - [FieldDropletContentSlot]: il testo e il bersaglio accessibile `48 × 48 dp` della goccia `×` con croce animata.
 *
 * I due slot sono fratelli: quando il campo è fermo (`FieldDropletShapeCache`) il cursore e il contenuto non
 * provocano alcuna ricattura del fondale GPU. Quando `useRealGlass` è falso (o sopra un altro vetro) disegna il solo
 * riempimento piatto classico senza alcun gradiente 3D finto.
 */
@Composable
private fun FluidDropletTextFieldHost(
  minHeight: Dp,
  maxDropletPx: Float,
  detach: () -> Float,
  merging: () -> Boolean,
  dropletInteractive: Boolean,
  useRealGlass: Boolean,
  backdrop: GlassBackdropState,
  tint: GlassTint,
  ink: GlassInk,
  wellColor: Color,
  reducedMotion: Boolean,
  onClear: () -> Unit,
  fieldContent: @Composable () -> Unit,
) {
  val labels = LocalFluidLabels.current
  val density = LocalDensity.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val scheme = MaterialTheme.colorScheme
  val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

  val interactiveState = rememberUpdatedState(dropletInteractive)
  val showDropletLayer by remember(detach) {
    derivedStateOf { interactiveState.value || detach() > FluidInputMotion.RestMergedThreshold }
  }

  val dropletPress = rememberFluidPressState(FluidPressFeedback.Expand)
  val shadowReachDp = remember { glassTravelShadowReachDp(GlassDefaults.buttonOptics()) }
  val bleedDp = remember(shadowReachDp) { max(24f, shadowReachDp + 8f).dp }
  val bleedPx = with(density) { bleedDp.toPx() }
  val minHeightPx = with(density) { minHeight.toPx() }
  val halfTouchTargetPx = with(density) { 24.dp.toPx() }

  // Misura corrente del campo letta in fase di disegno dal palco AGSL senza ricomporre;
  // `measuredHeightPx` si aggiorna solo quando cambia l'altezza (es. scala testo 200%, mai a riposo).
  val measuredBounds = remember { floatArrayOf(320f, minHeightPx) }
  var measuredHeightPx by remember(minHeightPx) { mutableFloatStateOf(minHeightPx) }
  val shapeCache = remember { FieldDropletShapeCache() }
  val initialShape = remember(density, bleedPx, minHeightPx, maxDropletPx, rtl) {
    val g = fluidTextFieldDropletGeometry(
      totalWidthPx = 320f,
      heightPx = minHeightPx,
      maxDropletPx = maxDropletPx,
      detach = if (dropletInteractive) 1f else 0f,
      merging = false,
      rtl = rtl,
    )
    g.toPlaneShape(
      offsetX = bleedPx,
      offsetY = bleedPx,
      nominalBlendPx = fluidTextFieldNominalBlendPx(g.dropletDiameterPx, density.density),
    )
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      val w = measuredBounds[0]
      val h = measuredBounds[1]
      val d = detach()
      val m = merging()
      val pressProgress = if (interactiveState.value) dropletPress.progress.fastCoerceIn(0f, 1f) else 0f
      val diameter = min(h, maxDropletPx)
      val dropCenterX = if (rtl) diameter * 0.5f else w - diameter * 0.5f
      val dropCenterY = h * 0.5f
      val touchPos = dropletPress.glow
      val stageTouchX = if (touchPos.isSpecified) dropCenterX + (touchPos.x - halfTouchTargetPx) else dropCenterX
      val stageTouchY = if (touchPos.isSpecified) dropCenterY + (touchPos.y - halfTouchTargetPx) else dropCenterY
      shapeCache.shape(
        widthPx = w,
        heightPx = h,
        maxDropletPx = maxDropletPx,
        density = density.density,
        bleedPx = bleedPx,
        detach = d,
        merging = m,
        rtl = rtl,
        pressProgress = pressProgress,
        touchX = if (pressProgress > 0.001f) stageTouchX else Float.NaN,
        touchY = if (pressProgress > 0.001f) stageTouchY else Float.NaN,
        reducedMotion = reducedMotion,
      )
    },
    progress = { 1f },
  )

  Layout(
    modifier = Modifier.fillMaxWidth(),
    content = {
      // 1. Palco vetro AGSL `GlassBody8` (o pozzo piatto puro se `glass = false` / sopra vetro).
      if (useRealGlass) {
        Box(
          Modifier
            .layoutId(FieldDropletStageSlot)
            .fluidPhysicsSurfaceInked(
              state = physicsState,
              backdrop = backdrop,
              tint = tint,
              role = GlassRole.Interactive,
              optics = GlassDefaults.buttonOptics(),
              pressState = null,
              ink = ink,
              planeJourney = false,
            ),
        )
      } else {
        FieldGlasslessDropletSurface(
          modifier = Modifier.layoutId(FieldDropletStageSlot),
          fill = wellColor,
          bleedPx = bleedPx,
          geometry = {
            fluidTextFieldDropletGeometry(
              totalWidthPx = measuredBounds[0],
              heightPx = measuredBounds[1],
              maxDropletPx = maxDropletPx,
              detach = detach(),
              merging = merging(),
              rtl = rtl,
            )
          },
        )
      }

      // 2. Contenuto del campo + bersaglio goccia `×` (fratello del palco vetro -> 0 ricatture a riposo).
      Box(
        modifier = Modifier
          .layoutId(FieldDropletContentSlot)
          .fillMaxWidth()
          .heightIn(min = minHeight),
        contentAlignment = Alignment.CenterStart,
      ) {
        GlassInkContent(ink, scheme.onSurface) {
          val adaptiveInk = LocalContentColor.current
          // Corpo testo: si stringe pulito sul lato finale al crescere di `detach`.
          Box(
            modifier = Modifier
              .layout { measurable, constraints ->
                val totalW = constraints.maxWidth.coerceAtLeast(1)
                val minHPx = minHeight.roundToPx()
                val baseH = max(measuredBounds[1], minHPx.toFloat())
                val geo = fluidTextFieldDropletGeometry(
                  totalWidthPx = totalW.toFloat(),
                  heightPx = baseH,
                  maxDropletPx = maxDropletPx,
                  detach = detach(),
                  merging = merging(),
                  rtl = rtl,
                )
                val bodyW = geo.bodyWidthPx.roundToInt().coerceIn(1, totalW)
                val placeable = measurable.measure(
                  Constraints(
                    minWidth = bodyW,
                    maxWidth = bodyW,
                    minHeight = constraints.minHeight.coerceAtLeast(minHPx),
                    maxHeight = constraints.maxHeight,
                  ),
                )
                layout(totalW, placeable.height) {
                  placeable.placeRelative(0, 0)
                }
              }
              .fluidClip(FluidCapsuleShape),
            contentAlignment = Alignment.CenterStart,
          ) {
            fieldContent()
          }

          // Goccia `×` sul lato finale: bersaglio accessibile >= 48 × 48 dp, croce nitida sopra il vetro.
          if (showDropletLayer) {
            val diameterDp = with(density) { min(measuredHeightPx, maxDropletPx).toDp() }
            Box(
              modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(diameterDp.coerceAtLeast(minHeight.coerceAtMost(FluidTextFieldDefaults.MaxDropletDiameter))),
              contentAlignment = Alignment.Center,
            ) {
              val touchModifier = if (dropletInteractive) {
                Modifier
                  .requiredSize(48.dp)
                  .semantics { contentDescription = labels.clear }
                  .fluidPressable(
                    onClick = onClear,
                    role = Role.Button,
                    feedback = FluidPressFeedback.Expand,
                    pressState = dropletPress,
                  )
              } else {
                Modifier.clearAndSetSemantics {}
              }
              Box(modifier = touchModifier, contentAlignment = Alignment.Center) {
                val crossColor = adaptiveInk.copy(alpha = 0.78f)
                Canvas(
                  modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer {
                      val p = detach()
                      val isMerging = merging()
                      val a = if (reducedMotion) {
                        if (dropletInteractive) 1f else 0f
                      } else {
                        FluidInputMotion.dropletCrossAlpha(p)
                      }
                      val s = if (reducedMotion) 1f else FluidInputMotion.dropletCrossScale(p, merging = isMerging)
                      val diameter = min(measuredBounds[1], maxDropletPx)
                      val gap = diameter * FluidInputMotion.DropletGapRatio
                      val kickPx = if (reducedMotion) {
                        0f
                      } else {
                        FluidInputMotion.dropletLandingKickPx(gap, diameter, p, merging = isMerging)
                      }
                      alpha = a
                      scaleX = s
                      scaleY = s
                      translationX = if (rtl) -kickPx else kickPx
                      val blurPx = if (reducedMotion) 0f else with(density) { FluidInputMotion.dropletCrossBlurDp(p).dp.toPx() }
                      renderEffect = if (blurSupported && blurPx > 0.25f) {
                        BlurEffect(blurPx, blurPx, TileMode.Decal)
                      } else {
                        null
                      }
                    },
                ) {
                  val arm = size.minDimension * 0.30f
                  val stroke = 2.0.dp.toPx()
                  drawLine(
                    color = crossColor,
                    start = center + Offset(-arm, -arm),
                    end = center + Offset(arm, arm),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                  )
                  drawLine(
                    color = crossColor,
                    start = center + Offset(-arm, arm),
                    end = center + Offset(arm, -arm),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                  )
                }
              }
            }
          }
        }
      }
    },
  ) { measurables, constraints ->
    val contentMeasurable = measurables.first { it.layoutId === FieldDropletContentSlot }
    val stageMeasurable = measurables.first { it.layoutId === FieldDropletStageSlot }
    val contentPlaceable = contentMeasurable.measure(constraints)
    val w = contentPlaceable.width.coerceAtLeast(1)
    val h = contentPlaceable.height.coerceAtLeast(1)
    measuredBounds[0] = w.toFloat()
    measuredBounds[1] = h.toFloat()
    if (kotlin.math.abs(measuredHeightPx - h.toFloat()) > 0.5f) {
      measuredHeightPx = h.toFloat()
    }
    val bleedInt = ceil(bleedPx).toInt()
    val stagePlaceable = stageMeasurable.measure(
      Constraints.fixed(w + bleedInt * 2, h + bleedInt * 2),
    )
    layout(w, h) {
      stagePlaceable.place(-bleedInt, -bleedInt)
      contentPlaceable.place(0, 0)
    }
  }
}

/**
 * Superficie piatta senza vetro per `glass = false` o campi sopra un pannello di vetro esistente (`LocalFluidCanvasIsGlass`).
 * Solo colore pieno [fill] — zero gradienti 3D finti, zero ombre finte, zero riflessi dipinti.
 */
@Composable
private fun FieldGlasslessDropletSurface(
  fill: Color,
  bleedPx: Float,
  geometry: () -> FluidTextFieldDropletGeometry,
  modifier: Modifier = Modifier,
) {
  val bridgePath = remember { Path() }
  Box(
    modifier = modifier.drawBehind {
      val geo = geometry()
      val body = geo.bodyRect.translate(bleedPx, bleedPx)
      val bodyR = body.minDimension * 0.5f
      drawRoundRect(
        color = fill,
        topLeft = body.topLeft,
        size = body.size,
        cornerRadius = CornerRadius(bodyR, bodyR),
      )
      if (!geo.singleMergedSlab) {
        val drop = geo.dropletRect.translate(bleedPx, bleedPx)
        val dropR = drop.minDimension * 0.5f
        drawRoundRect(
          color = fill,
          topLeft = drop.topLeft,
          size = drop.size,
          cornerRadius = CornerRadius(dropR, dropR),
        )
        if (geo.neck > 0f) {
          val leftRect = if (body.left <= drop.left) body else drop
          val rightRect = if (body.left <= drop.left) drop else body
          val r1 = leftRect.minDimension * 0.5f
          val r2 = rightRect.minDimension * 0.5f
          val x1 = leftRect.right - r1
          val x2 = rightRect.left + r2
          if (x2 > x1 + 1f) {
            val cy = (leftRect.center.y + rightRect.center.y) * 0.5f
            val waist = min(r1, r2) * kotlin.math.sqrt(geo.neck.coerceIn(0f, 1f))
            val midX = (leftRect.right + rightRect.left) * 0.5f
            bridgePath.reset()
            bridgePath.moveTo(x1, cy - r1)
            bridgePath.cubicTo(
              (x1 + midX) * 0.5f, cy - r1,
              (x1 + midX) * 0.5f, cy - waist,
              midX, cy - waist,
            )
            bridgePath.cubicTo(
              (midX + x2) * 0.5f, cy - waist,
              (midX + x2) * 0.5f, cy - r2,
              x2, cy - r2,
            )
            bridgePath.lineTo(x2, cy + r2)
            bridgePath.cubicTo(
              (midX + x2) * 0.5f, cy + r2,
              (midX + x2) * 0.5f, cy + waist,
              midX, cy + waist,
            )
            bridgePath.cubicTo(
              (x1 + midX) * 0.5f, cy + waist,
              (x1 + midX) * 0.5f, cy + r1,
              x1, cy + r1,
            )
            bridgePath.close()
            drawPath(bridgePath, color = fill)
          }
        }
      }
    },
  )
}

/** Il lato dello slot a destra di un campo: l'altezza del contenuto di un campo da 40 dp. */
internal val FluidFieldTrailingSize = 24.dp

/** I valori di serie di [FluidTextField]. */
object FluidTextFieldDefaults {
  /**
   * L'altezza minima del campo: 40 dp, i 40,0 pt del campo pieno di iOS 27 (147 px a 3,67 px/pt, sessione 278 a 11:15;
   * fiducia alta). Era 44. Col contenuto di 24 dp e 8 dp sopra e sotto il campo non cresce per l'icona a destra.
   */
  val MinHeight: Dp = 40.dp

  /** Il raggio di un campo su piu' righe: 20 dp, quello della capsula a una riga. */
  val MultilineRadius: Dp = 20.dp

  /** Diametro massimo della goccia `×` quando il testo cresce (es. 200% di accessibilità). */
  val MaxDropletDiameter: Dp = 48.dp
}

/** Il margine ai lati del testo: 12 dp (Apple: l'icona a 13 pt dal bordo, il testo a 37). */
internal val FluidTextFieldHorizontalPadding = 12.dp

/** Il margine sopra e sotto: 8 dp, cosi' 40 dp lasciano al contenuto i 24 dello slot a destra. */
internal val FluidTextFieldVerticalPadding = 8.dp

private val FluidTextFieldMultilineShape = ContinuousCornerShape(FluidTextFieldDefaults.MultilineRadius)

/**
 * Il grigio di riempimento dei controlli quieti nel contenuto (campi, stepper opaco), come alfa di `onSurface`: l'8% sul
 * chiaro e il 12% sullo scuro. E' il `tertiarySystemFill` di Apple (118, 118, 128 al 12% sul chiaro, al 24% sullo
 * scuro, UIKit) portato sull'inchiostro dell'engine: sul bianco l'8% di `onSurface` toglie 18 livelli, quelli che si
 * misurano sotto il campo di ricerca di iOS 27 (pagina 253, campo 235); sullo scuro il 12% ne aggiunge ~28. Prima 6%.
 */
internal fun fluidQuietFillAlpha(dark: Boolean): Float = if (dark) 0.12f else 0.08f

/**
 * La tastiera di un campo segreto quando il chiamante non ne ha scelta una: quella delle password
 * (niente suggerimenti che finiscono nel dizionario dell'utente) e senza correzione automatica.
 */
internal val FluidSecretKeyboardOptions = KeyboardOptions(
  keyboardType = KeyboardType.Password,
  autoCorrectEnabled = false,
)

/**
 * L'occhio che mostra e nasconde un campo segreto. Cresce sotto il dito come ogni pulsante, e per chi
 * legge lo schermo dice cosa fara' toccandolo, non cosa e' adesso.
 */
@Composable
private fun FluidRevealButton(revealed: Boolean, enabled: Boolean, onToggle: () -> Unit) {
  val labels = LocalFluidLabels.current
  val description = if (revealed) labels.hideSecret else labels.showSecret
  Box(
    modifier = Modifier
      .size(FluidFieldTrailingSize)
      .semantics { contentDescription = description }
      .fluidPressable(
        onClick = onToggle,
        enabled = enabled,
        role = Role.Button,
        feedback = FluidPressFeedback.Expand,
      ),
    contentAlignment = Alignment.Center,
  ) {
    FluidIcon(
      imageVector = if (revealed) FluidIcons.VisibilityOff else FluidIcons.Visibility,
      contentDescription = null,
      modifier = Modifier.size(FluidFieldTrailingSize),
    )
  }
}

/**
 * The filled circle with a cross through it. Drawn rather than shipped as an icon asset.
 *
 * Il disegno resta di 28 dp. Il bersaglio del dito e' di 48 dp, la misura minima che Material chiede a un
 * tasto: sta sopra il disegno senza occupare spazio, quindi il campo non cresce e il testo non si restringe.
 * Per TalkBack e' un pulsante con il nome di [FluidLabels.clear].
 */
@Composable
private fun FluidClearButton(onClick: () -> Unit) {
  val color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
  val glyph = MaterialTheme.colorScheme.surface
  val labels = LocalFluidLabels.current
  Box(
    modifier = Modifier.size(28.dp),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .requiredSize(48.dp)
        .semantics { contentDescription = labels.clear }
        .fluidPressable(onClick = onClick, role = Role.Button, feedback = FluidPressFeedback.Expand),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.size(17.dp)) {
        val radius = size.minDimension / 2f
        drawCircle(color = color, radius = radius)
        val arm = radius * 0.44f
        val stroke = radius * 0.2f
        listOf(
          Offset(-arm, -arm) to Offset(arm, arm),
          Offset(-arm, arm) to Offset(arm, -arm),
        ).forEach { (from, to) ->
          drawLine(
            color = glyph,
            start = center + from,
            end = center + to,
            strokeWidth = stroke,
            cap = StrokeCap.Round,
          )
        }
      }
    }
  }
}
