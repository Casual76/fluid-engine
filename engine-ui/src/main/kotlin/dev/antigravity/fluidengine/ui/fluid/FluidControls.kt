package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastFirstOrNull
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDragAnimation
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropFaces
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropLens
import dev.antigravity.fluidengine.ui.glass.interaction.GlassDropRecipe
import dev.antigravity.fluidengine.ui.glass.interaction.glassDrop
import dev.antigravity.fluidengine.ui.glass.interaction.glassDropFaceAlpha
import dev.antigravity.fluidengine.ui.glass.interaction.glassDropSquash
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How much a control's colour says about it.
 *
 * The palette gives the interface exactly one accent, so the weight of a button is carried by how
 * much of that accent it is allowed to use, not by a different colour per button.
 */
enum class FluidButtonStyle {
  /** The one action the screen is about. Solid accent. */
  Filled,

  /** A secondary action that still deserves a surface. Accent at low opacity. */
  Tinted,

  /** Everything else. Accent text, no background — iOS uses this far more than the other two. */
  Plain,

  /** Deletes, revokes, logs out. Red, and only ever one per screen. */
  Destructive,
}

/**
 * Le taglie di [FluidButton]: 54, 48 e 40 dp, le altezze dei tasti di vetro della stessa taglia (dalla 4.0, R6 C4b, scelta di
 * Alessio del 30/11; prima 50, 42 e 32). **Una scala sola con quella dei tasti di vetro** (R10-A2, scelta di Alessio del
 * 29/11): un `FluidButton` senza `size` prende la taglia d'ambiente dei tasti ([LocalFluidGlassSize]), come `controlSize` di
 * SwiftUI vale per tutti i tasti, pieni compresi. Compact → [Small], Regular → [Medium], Large → [Large]
 * ([FluidButtonDefaults.sizeFor]). Una taglia scritta vince sempre.
 *
 * **Il bersaglio di [Small] è di 48 dp** (R39 · M-167 di Pampa Mail, verificato): la capsula è alta 40 dp a vista, ma il
 * tasto è cliccabile (`clickable`, `Role.Button`) e Compose ne allarga il bersaglio fino a `minimumTouchTargetSize`
 * (48 × 48 dp) senza spostare il disegno: il dito colpisce fino a 4 dp sopra e sotto la capsula, e TalkBack e i controlli
 * ATF vedono un nodo di 48 dp. Per questo il tasto non ha un `minimumInteractiveComponentSize()`: occuperebbe 48 dp nel
 * layout e cambierebbe il posto dei tasti (`R39M167SmallButtonTargetTest`, `R6c4bButtonHeightsTest`).
 */
enum class FluidButtonSize { Large, Medium, Small }

/**
 * Dove sta l'etichetta di un [FluidButton] che ha un'icona (`leading`). Dalla 4.0 (F8.26c).
 *
 * Un'etichetta che non sta accanto all'icona andava a capo **a meta' parola** («Indicaz|ioni» nei tasti della scheda di
 * un luogo, sul telefono). Mappe di iOS fa diverso: quando i tasti sono stretti l'icona sale e l'etichetta le sta sotto,
 * piu' piccola, su una riga sola. [FluidButtonDefaults.labelPlacement] sceglie per una riga di tasti.
 */
enum class FluidButtonLabelPlacement {
  /** Accanto all'icona: il tasto di sempre. */
  Beside,

  /**
   * Sotto l'icona, su una riga sola e in un corpo piu' piccolo. La parola non si spezza mai: se non sta, il corpo scende
   * fino a [FluidButtonDefaults.BelowMinFontSize]. [FluidButtonDefaults.labelPlacement] non la sceglie se nemmeno cosi'
   * la parola sta (e allora sceglie [Stacked]); scelta a mano, una parola troppo lunga finisce coi puntini.
   */
  Below,

  /**
   * R10-A · **I tasti uno sotto l'altro**, ciascuno a tutta larghezza con l'etichetta accanto all'icona: quando nemmeno
   * sotto l'icona, al corpo piu' piccolo, una parola sta nel suo tasto (il testo di sistema al 200% su un telefono). E'
   * quello che fa iOS con le misure grandi del testo dinamico: la riga diventa una colonna, la parola resta intera e del suo
   * corpo. Il tasto si disegna come [Beside]; la colonna la fa chi chiama (vedi [FluidButtonDefaults.labelPlacement]).
   */
  Stacked,
}

object FluidButtonDefaults {
  /** L'altezza minima di un tasto con l'etichetta sotto l'icona ([FluidButtonLabelPlacement.Below]): 56 dp. */
  val BelowHeight: Dp = 56.dp

  /** Il corpo dell'etichetta sotto l'icona: 13 sp, e al piu' giu' fino a [BelowMinFontSize] se la parola non sta. */
  val BelowFontSize = 13.sp

  /** Il corpo piu' piccolo dell'etichetta sotto l'icona: 11 sp, il corpo delle didascalie. */
  val BelowMinFontSize = 11.sp

  /**
   * Dove mettere le etichette di una **riga** di tasti con l'icona, larghi [buttonWidth] ciascuno. La regola, nell'ordine
   * (R10-A, la parola non si tronca e non si spezza mai):
   *
   * 1. **accanto all'icona** ([FluidButtonLabelPlacement.Beside]) se ci stanno tutte, coi margini di sempre;
   * 2. **sotto l'icona** ([FluidButtonLabelPlacement.Below]) se ci stanno tutte cosi', anche al corpo piu' piccolo
   *    ([BelowMinFontSize]), coi margini che tengono la riga del testo lontana dalla curva della capsula;
   * 3. se no **uno sotto l'altro** ([FluidButtonLabelPlacement.Stacked]): i tasti a tutta larghezza, l'etichetta accanto
   *    all'icona e del suo corpo, come iOS con le misure grandi del testo dinamico.
   *
   * Tutti i tasti della riga stanno allo stesso modo (un tasto sotto e uno accanto, nella stessa riga, si leggono come due
   * cose diverse). Misura col corpo e la scala dei caratteri di adesso. Fino alla R10 il passo 3 non c'era: al 200% su un
   * telefono «Indicazioni» diventava «Indicazi…» e la scritta toccava la curva della capsula.
   *
   * ```kotlin
   * BoxWithConstraints {
   *   val each = (maxWidth - 8.dp * 2) / 3
   *   val placement = FluidButtonDefaults.labelPlacement(listOf("Indicazioni", "Condividi", "Copia"), each)
   *   if (placement == FluidButtonLabelPlacement.Stacked) {
   *     Column { FluidButton("Indicazioni", ..., fillWidth = true, labelPlacement = placement, leading = { ... }) ... }
   *   } else {
   *     Row { FluidButton("Indicazioni", ..., Modifier.weight(1f), labelPlacement = placement, leading = { ... }) ... }
   *   }
   * }
   * ```
   */
  @Composable
  fun labelPlacement(
    labels: List<String>,
    buttonWidth: Dp,
    size: FluidButtonSize = sizeFor(LocalFluidGlassSize.current),
  ): FluidButtonLabelPlacement {
    val measurer = rememberTextMeasurer()
    val style = fluidButtonLabelStyle(size)
    val density = LocalDensity.current
    return remember(labels, buttonWidth, size, style, density) {
      fun widest(s: TextStyle): Int =
        labels.maxOfOrNull { measurer.measure(it, s, maxLines = 1, softWrap = false, density = density).size.width } ?: 0
      with(density) {
        val besideLine = fluidButtonBesideLine(style)
        val besidePad = maxOf(horizontalPadding(size), capsuleSafePadding(maxOf(height(size), besideLine), besideLine))
        val besideRoom = (buttonWidth - besidePad * 2 - ButtonIconSlot - ButtonIconGap).toPx()
        val belowLine = fluidButtonBelowLine()
        val belowPad = maxOf(ButtonBelowSidePadding, capsuleSafePadding(maxOf(BelowHeight, belowLine + ButtonBelowVerticalPadding * 2), belowLine))
        val belowRoom = (buttonWidth - belowPad * 2).toPx()
        val belowStyle = style.copy(fontSize = BelowMinFontSize, lineHeight = ButtonBelowLineHeight)
        when {
          widest(style) <= besideRoom -> FluidButtonLabelPlacement.Beside
          widest(belowStyle) <= belowRoom -> FluidButtonLabelPlacement.Below
          else -> FluidButtonLabelPlacement.Stacked
        }
      }
    }
  }

  /**
   * R10-A2 · La taglia di un [FluidButton] per la taglia d'ambiente dei tasti ([LocalFluidGlassSize]): la scala sola, come
   * `controlSize` di SwiftUI. [FluidGlassSize.Compact] → [FluidButtonSize.Small], [FluidGlassSize.Regular] →
   * [FluidButtonSize.Medium] (la taglia di serie, dove nessuno ne dà una), [FluidGlassSize.Large] → [FluidButtonSize.Large].
   * È il valore di serie di `size` in [FluidButton] e in [labelPlacement]. Dalla R6 C4b le due taglie corrispondenti hanno
   * anche la stessa altezza ([height]).
   */
  fun sizeFor(size: FluidGlassSize): FluidButtonSize = when (size) {
    FluidGlassSize.Compact -> FluidButtonSize.Small
    FluidGlassSize.Regular -> FluidButtonSize.Medium
    FluidGlassSize.Large -> FluidButtonSize.Large
  }

  /**
   * L'altezza minima di un [FluidButton] di taglia [size]: **quella del tasto di vetro della stessa taglia**
   * ([FluidGlassSize.buttonHeight]: 40, 48, 54 dp), come `controlSize` di SwiftUI, dove un `.borderedProminent` e un
   * `.glassProminent` della stessa taglia sono alti uguali (R6 C4b, scelta di Alessio del 30/11). Fino alla R6 il tasto
   * pieno aveva una scala sua, 32, 42 e 50 dp: in una riga Compact stava 8 dp più basso del tasto di vetro accanto, nella
   * stessa capsula. L'etichetta sotto l'icona ([FluidButtonLabelPlacement.Below]) ha la sua, [BelowHeight].
   */
  fun height(size: FluidButtonSize): Dp = glassSizeOf(size).buttonHeight

  /** La taglia di vetro che corrisponde a [size]: l'inversa di [sizeFor]. */
  internal fun glassSizeOf(size: FluidButtonSize): FluidGlassSize = when (size) {
    FluidButtonSize.Large -> FluidGlassSize.Large
    FluidButtonSize.Medium -> FluidGlassSize.Regular
    FluidButtonSize.Small -> FluidGlassSize.Compact
  }

  fun horizontalPadding(size: FluidButtonSize): Dp = when (size) {
    FluidButtonSize.Large -> 22.dp
    FluidButtonSize.Medium -> 18.dp
    FluidButtonSize.Small -> 14.dp
  }

  /**
   * La forma di un [FluidButton]: una **capsula** in ogni taglia (dalla 4.0, R5 C9, scelta di Alessio del 29/11), come i
   * tasti di iOS 26 e di Material 3 Expressive e come i tasti di vetro accanto. Fino alla R5 il tasto grande e il medio
   * erano rettangoli con gli angoli continui da 14 e 12 dp, e nella stessa card «Principale», «Tinta» ed «Elimina» non
   * avevano la forma di «Vetro» e «Prominente». La taglia resta nella firma: cambia altezza e margini, non la forma.
   */
  @Suppress("UNUSED_PARAMETER")
  fun shape(size: FluidButtonSize): Shape = FluidCapsuleShape
}

/**
 * R39 · Le parole che i controlli di questo file dicono da sé (per ora una: lo stato di un [FluidButton] che lavora, FY-79).
 * Come le altre `Fluid*Strings`: `FluidControlStrings()` è l'italiano, [english] l'inglese, [of] quelle di una lingua,
 * [fromResources] quelle delle risorse Android dell'app (`values/` e `values-it/`, `fluid_controls.xml`). Di serie i
 * controlli usano [LocalFluidControlStrings], che segue [LocalFluidLanguage]; un'app tradotta le passa lì.
 *
 * Non stanno in [FluidLabels]: cambiarne il costruttore è una rottura (E-114).
 */
@Immutable
data class FluidControlStrings(
  /**
   * Lo stato di un [FluidButton] con `loading = true`, per TalkBack: «In corso». Il tasto resta non attivabile, ma non si
   * dice «disattivato» (FY-79).
   */
  val inProgress: String = "In corso",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidControlStrings() }, { english() })

    /** Le parole di una lingua: `FluidControlStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidControlStrings = ByLanguage.of(language)

    /** Le parole nelle risorse Android dell'app (`fluid_controls.xml`), con l'inglese di ripiego. */
    @JvmStatic
    fun fromResources(resources: Resources): FluidControlStrings = FluidControlStrings(
      inProgress = resources.getString(R.string.fluid_controls_in_progress),
    )

    /** Le stesse parole in inglese. */
    @JvmStatic
    fun english(): FluidControlStrings = FluidControlStrings(inProgress = "In progress")
  }
}

/**
 * Le parole dei controlli in uso (R39). Di serie quelle della lingua di [LocalFluidLanguage]: italiano se è italiano,
 * altrimenti inglese. Quelle date dall'app vincono.
 */
val LocalFluidControlStrings: ProvidableCompositionLocal<FluidControlStrings> =
  compositionLocalWithComputedDefaultOf { FluidControlStrings.of(LocalFluidLanguage.currentValue) }

/** Il posto dell'icona accanto all'etichetta, e lo spazio fra le due. */
private val ButtonIconSlot = 18.dp
private val ButtonIconGap = 6.dp

/**
 * L'etichetta sotto l'icona ([FluidButtonLabelPlacement.Below]): l'icona da 22 dp, 4 dp, la riga da 16 sp; 8 dp sopra e
 * sotto. Il margine laterale di serie (6 dp) e' quello dei rettangoli: in una capsula vince quasi sempre la curva
 * ([fluidCapsuleLabelPadding]).
 */
private val ButtonBelowIcon = 22.dp
private val ButtonBelowGap = 4.dp
private val ButtonBelowLineHeight = 16.sp
private val ButtonBelowVerticalPadding = 8.dp
private val ButtonBelowSidePadding = 6.dp

/** L'altezza del contenuto di un tasto con l'etichetta sotto l'icona, su una riga (R10-A). */
private fun Density.fluidButtonBelowLine(): Dp = ButtonBelowIcon + ButtonBelowGap + ButtonBelowLineHeight.toDp()

/** L'altezza del contenuto di un tasto con l'etichetta accanto all'icona, su una riga (R10-A): la riga, o l'icona. */
private fun Density.fluidButtonBesideLine(style: TextStyle): Dp = maxOf(ButtonIconSlot, fluidTextLine(style))

/** Il corpo dell'etichetta di un [FluidButton] accanto all'icona. */
@Composable
private fun fluidButtonLabelStyle(size: FluidButtonSize): TextStyle = when (size) {
  FluidButtonSize.Large -> MaterialTheme.typography.bodyLarge
  FluidButtonSize.Medium -> MaterialTheme.typography.bodyLarge
  FluidButtonSize.Small -> MaterialTheme.typography.bodyMedium
}.copy(fontWeight = FontWeight.SemiBold)

/**
 * A button.
 *
 * Three things separate this from the Material one, and all three are things a person notices
 * without being able to name them: it answers the finger with its whole body instead of rippling,
 * its corners are continuous, and a disabled button fades rather than turning grey — the greyed-out
 * disabled state is a Material signature, and it also destroys the colour relationship the rest of
 * the screen is built on.
 *
 * Since 2.11.0 the answer is [FluidPressFeedback.Expand]: the button grows under the finger, leans
 * toward it and stretches along a drag. Before, it shrank to 0.974 — and only its label did, because
 * the press sat *inside* the clip and the background, so the container never moved at all. The press
 * is now outside both, and the container is what grows.
 *
 * Since 3.0 it is LibrePods' button, and it behaves like it: pressed at the touch, three vibrations
 * per tap. It grows by 10%, with the growth of its long side capped at 16 dp: a button that fills
 * the width ([fillWidth]) grows by about 5%. See [fluidPressable] and [FluidPressFeedback.maxScale].
 *
 * The height from [FluidButtonDefaults] is a **minimum**, not a size: at a large font scale (200%) the
 * button grows to keep its label whole instead of letting the label spill out. At 100% nothing changes.
 *
 * **Tiene il dito (3.0), e [grip] dice quando no.** Di serie il dito che scende sul pulsante e' suo
 * fino al sollevamento: la pagina sotto non scorre, e per scorrere si parte fuori dai pulsanti. Va
 * bene per un pulsante da solo; **non** per uno che il chiamante ripete su ogni riga di una lista
 * lunga (un "Riserva" per modello, un "Apri" per voce), perche' li' non c'e' un fuori da cui
 * partire: quel pulsante passa [FluidPressGrip.YieldsToScroll] e cede la lista al dito che la
 * scorre, come un chip. Lo stesso vale per un pulsante dentro un pager.
 *
 * @param haptic cosa si sente al click, come in [fluidPressable]: di serie il click di LibrePods (con
 *   `Tap` un pulsante che cresce suona `PressClick`); un evento diverso lo sostituisce; `null` spegne
 *   tutto — contatto, rilascio, grana e click — per un pulsante la cui azione ha gia' il suo colpo
 *   (l'avvio di una misura, un microfono). Dalla 3.0.
 * @param grip di chi e' il dito quando la pagina sotto vuole scorrere: del pulsante
 *   ([FluidPressGrip.HoldsFinger], di serie) o della pagina ([FluidPressGrip.YieldsToScroll], per un
 *   pulsante in una riga di una lista che scorre). Dalla 3.0.
 *
 * **Il pulsante pieno è vetro tinto (4.0, F6B.16).** [FluidButtonStyle.Filled] non è più l'accento pieno: è il vetro tinto
 * dipinto dell'engine (`FluidTintedGlass.kt`), cioè la tinta dell'accento schiarita e mescolata al vetro, col filo chiaro,
 * la riga di luce e l'ombra del vetro, e l'etichetta nell'inchiostro adattivo che regge 4,5:1. Col vetro di prima
 * ([FluidGlassModel.Classic], sotto Android 13) resta l'accento pieno.
 *
 * **Il margine dalla curva (4.0, R10-A).** Il tasto e' una capsula (C9), e il margine laterale dell'etichetta si conta dalla
 * curva vera, all'altezza vera del tasto ([fluidCapsuleLabelPadding]): quello di serie ([FluidButtonDefaults.horizontalPadding])
 * quando c'e' posto; quando l'etichetta non ci sta cede fino a quello che tiene la riga del testo a 2 dp dalla curva, mai
 * meno. Con l'etichetta sotto l'icona la riga sta in basso, dove la curva entra di piu': li' il margine e' quello della
 * curva (circa 11 dp al 100%, 17 al 200%), non i 6 dp di prima, che al 200% lasciavano «Indicazioni» sulla curva.
 *
 * @param size la taglia ([FluidButtonSize]). Di serie quella d'ambiente dei tasti ([LocalFluidGlassSize], con
 *   [FluidButtonDefaults.sizeFor]): una zona Compact ha i tasti pieni piccoli, una Large grandi, come i tasti di vetro
 *   accanto (R10-A2, una scala sola). Senza una taglia d'ambiente è la media di sempre; fogli, popover, avvisi e menu
 *   dell'host la riportano alla media.
 * @param labelPlacement dove sta l'etichetta rispetto all'icona ([leading]): accanto (di serie) o sotto, su una riga sola,
 *   quando i tasti sono stretti ([FluidButtonLabelPlacement], [FluidButtonDefaults.labelPlacement]). Dalla 4.0 (F8.26c).
 *   [FluidButtonLabelPlacement.Stacked] (R10-A) si disegna come accanto: i tasti uno sotto l'altro li mette chi chiama.
 */
@Composable
fun FluidButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  style: FluidButtonStyle = FluidButtonStyle.Filled,
  size: FluidButtonSize = FluidButtonDefaults.sizeFor(LocalFluidGlassSize.current),
  enabled: Boolean = true,
  loading: Boolean = false,
  fillWidth: Boolean = false,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  labelPlacement: FluidButtonLabelPlacement = FluidButtonLabelPlacement.Beside,
  leading: (@Composable () -> Unit)? = null,
) = FluidButtonWithLabelAlignment(
  text, onClick, TextAlign.Center, modifier, style, size, enabled, loading, fillWidth, haptic, grip, labelPlacement, leading,
)

@Composable
internal fun FluidButtonWithLabelAlignment(
  text: String,
  onClick: () -> Unit,
  textAlign: TextAlign,
  modifier: Modifier = Modifier,
  style: FluidButtonStyle = FluidButtonStyle.Filled,
  size: FluidButtonSize = FluidButtonDefaults.sizeFor(LocalFluidGlassSize.current),
  enabled: Boolean = true,
  loading: Boolean = false,
  fillWidth: Boolean = false,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  labelPlacement: FluidButtonLabelPlacement = FluidButtonLabelPlacement.Beside,
  leading: (@Composable () -> Unit)? = null,
) {
  val below = labelPlacement == FluidButtonLabelPlacement.Below && leading != null && !loading
  val scheme = MaterialTheme.colorScheme
  val labelStyle = fluidButtonLabelStyle(size)
  val density = LocalDensity.current
  val container = when (style) {
    FluidButtonStyle.Filled -> scheme.primary.copy(alpha = 1f)
    FluidButtonStyle.Tinted -> scheme.primaryContainer
    FluidButtonStyle.Destructive -> scheme.errorContainer
    FluidButtonStyle.Plain -> Color.Transparent
  }
  val content = when (style) {
    FluidButtonStyle.Filled -> fluidProminentInk(container)
    FluidButtonStyle.Tinted -> scheme.onPrimaryContainer
    FluidButtonStyle.Destructive -> scheme.onErrorContainer
    FluidButtonStyle.Plain -> scheme.primary
  }
  val shape = FluidButtonDefaults.shape(size)
  val tinted = style == FluidButtonStyle.Filled && rememberFluidTintedGlassActive()
  // R39 · FY-79: mentre lavora il tasto non si attiva, ma per TalkBack non e' «disattivato»: e' un tasto «in corso». La
  // semantica del tocco (spento, quindi `disabled`) e quella dell'etichetta si sostituiscono con il nome, il ruolo e lo
  // stato, senza l'azione del tocco. Spento davvero (`enabled = false`) resta «disattivato», com'era.
  val busy = loading && enabled
  val inProgress = if (busy) LocalFluidControlStrings.current.inProgress else null
  val busySemantics = if (inProgress != null) {
    Modifier.clearAndSetSemantics {
      role = Role.Button
      this.text = AnnotatedString(text)
      stateDescription = inProgress
    }
  } else {
    Modifier
  }

  Box(
    modifier = modifier
      .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
      .then(busySemantics)
      .fluidDimmed(enabled, 0.4f)
      .fluidPressable(
        onClick = onClick,
        enabled = enabled && !loading,
        role = Role.Button,
        haptic = haptic,
        feedback = FluidPressFeedback.Expand,
        grip = grip,
      )
      // F7.37: il ritaglio sulla GPU, la sagoma continua dal fondo (un tasto largo supera i 256 px ed era un path).
      .then(
        if (tinted) Modifier.fluidTintedGlassFill(shape, container, minimumContrastInk = content)
        else Modifier.background(container, shape).fluidClip(shape),
      )
      // R10-A: il margine laterale si conta dalla curva della capsula (`fluidCapsuleLabelPadding`): quello di serie quando
      // c'e' posto, quello che tiene la riga del testo fuori dalla curva quando l'etichetta non ci sta o sta in basso.
      .fluidCapsuleLabelPadding(
        comfortable = if (below) ButtonBelowSidePadding else FluidButtonDefaults.horizontalPadding(size),
        minHeight = if (below) FluidButtonDefaults.BelowHeight else FluidButtonDefaults.height(size),
        singleLine = with(density) { if (below) fluidButtonBelowLine() else fluidButtonBesideLine(labelStyle) },
        vertical = if (below) ButtonBelowVerticalPadding else 0.dp,
      ),
    contentAlignment = Alignment.Center,
  ) {
    CompositionLocalProvider(LocalContentColor provides content) {
      if (below) {
        // L'icona sopra e l'etichetta sotto, su una riga: la parola resta intera (al piu' si rimpicciolisce).
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(ButtonBelowGap)) {
          Box(modifier = Modifier.size(ButtonBelowIcon), contentAlignment = Alignment.Center) { leading?.invoke() }
          Text(
            text = text,
            style = labelStyle.copy(fontSize = FluidButtonDefaults.BelowFontSize, lineHeight = ButtonBelowLineHeight),
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
              minFontSize = FluidButtonDefaults.BelowMinFontSize,
              maxFontSize = FluidButtonDefaults.BelowFontSize,
              stepSize = 0.5.sp,
            ),
          )
        }
      } else {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // The spinner takes the icon's place rather than replacing the label, so the button keeps
          // its width and the row it sits in does not reflow the moment work starts.
          if (loading) {
            Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
              FluidSpinner(size = 16.dp, color = content)
            }
          } else if (leading != null) {
            Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) { leading() }
          }
          Text(text = text, style = labelStyle, textAlign = textAlign)
        }
      }
    }
  }
}

/**
 * A segmented control.
 *
 * A recessed track holds a glass drop ([glassDrop], from the same Kyant control family as the
 * slider and switch). At rest the drop is *full* — white on a light surface, iOS's grey on a dark
 * one — and the selected label sits on it. Under a finger the face fades and the drop becomes a
 * lens: it refracts an invisible copy of the well and an invisible copy of the labels tinted with
 * the accent, so whatever label it crosses is *seen through the glass*, in the accent colour and
 * bent at the rim (as up to R14, F8.59). The labels that are seen sit above the drop, one row of
 * them: inside the drop's outline they fade exactly as the face does and give way to the copy the
 * lens shows, at the same place and size, so a label is never drawn twice (F8.42).
 *
 * The drop can also be dragged between segments, with a tick for each segment it crosses; letting go
 * settles it on whichever it is nearest. A finger that lands on another segment and slides sideways
 * gets the drop too (3.0, "come iOS"): the drop comes under it, follows it with the same ticks, and
 * letting go chooses where it is; a finger that lands there and lifts without sliding is a tap. Below API 31, or on a screen with nothing to look through,
 * the track is the plain well it always was and the drop is a solid pill.
 *
 * **Capsule concentriche (4.0, R5 C9b, scelta di Alessio del 29/11: «come iOS 26»).** La pista ([SegmentTrackShape]) e
 * la goccia ([SegmentDropShape]) sono capsule: la pista alta 32 dp ha il raggio 16, la goccia alta 28 dp, a 2 dp dal
 * bordo, il raggio 14 = 16 − 2, quindi le due curve hanno lo stesso centro e il margine resta uguale anche negli angoli.
 * Fino alla R5 erano rettangoli con gli angoli da 9 e 7 dp (le misure di iOS 13–18), accanto ai tasti di C9 tutti a capsula.
 *
 * **Poche voci corte (4.0, R5).** Ogni segmento ha una parte uguale della larghezza: a 360 dp, sulla pagina, la parola ha
 * 93 dp con tre voci, 67 con quattro, 51 con cinque (16 dp in meno per lato in una card). Al più quattro voci di una
 * parola corta, che stanno intere anche col testo al 130% (con quattro, circa otto lettere); cinque solo per sigle o
 * numeri. Una voce che non entra si rimpicciolisce fino a 11 sp e poi prende i puntini, ma è una rete: con parole lunghe
 * o più voci si usa un altro controllo (il menu di un tasto della barra, `FluidChoiceRow`, `FluidSegmentedPager`,
 * `FluidChip`). La tabella è in `references/regole.md`, «Un segmentato tiene poche voci corte».
 */
@Composable
fun <T> FluidSegmentedControl(
  options: List<T>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  /**
   * What a segment shows, when a word is not it.
   *
   * [label] stays required even here, and is not optional politeness: with a glyph in the segment it
   * is the only thing a screen reader has to go on, so it becomes the description instead of the
   * text. It is composed **twice** — once in the row that is seen, and once in the invisible accent
   * copy the lens reads — so it has to be a picture of a segment and not a place to start work.
   */
  content: (@Composable (option: T, selected: Boolean) -> Unit)? = null,
  label: (T) -> String,
) {
  if (options.isEmpty()) return
  val scheme = MaterialTheme.colorScheme
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val density = LocalDensity.current
  // Da destra a sinistra i segmenti si dispongono da soli (il layout specchia), ma la goccia si muove con
  // una traslazione di layer e col dito: non la specchia nessuno, e i due versi li deve dire lei.
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val scope = rememberCoroutineScope()
  val haptics = LocalFluidHaptics.current
  val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
  val dropFace = GlassDropFaces.forSurface(GlassDefaults.isDarkSurface())
  val accent = scheme.primary
  // F8.59: la lente legge due copie invisibili, il pozzetto e le voci tinte d'accento (come fino alla R14, prima di
  // F8.42). Così le voci che la goccia attraversa si vedono nella lente, piegate al bordo e in accento.
  val lensAvailable = isRenderEffectSupported()
  val wellSource = if (lensAvailable) rememberGlassBackdrop(blurRadius = 0.dp) else null
  val labelsSource = if (lensAvailable) rememberGlassBackdrop(blurRadius = 0.dp) else null
  val lensBackdrop = if (wellSource != null && labelsSource != null) {
    rememberCombinedGlassBackdrop(wellSource, labelsSource)
  } else {
    null
  }

  val shape = SegmentTrackShape
  val pillShape = SegmentDropShape

  // La pista e' una lastra dove c'e' qualcosa da attraversare (il canvas della pagina, il foglio, la
  // barra), come un gruppo di lista: materiale e ottica del ruolo `Content`, mai numeri suoi. Dove
  // non c'e' — una pagina piatta, sotto API 31 — resta il pozzetto di sempre, qui sotto. Il pozzetto
  // sta in ogni caso: la goccia bianca su una lastra chiara ha bisogno di una pista piu' scura per
  // staccarsi, ed e' la velatura che l'occhio legge come "incassata".
  val trackBackdrop = fluidControlGlassBackdrop()
  val trackGlass = if (trackBackdrop != null) {
    val stacked = LocalFluidCanvasIsGlass.current
    Modifier.glassSurface(
      state = trackBackdrop,
      tint = if (stacked) GlassDefaults.stackedContentTint() else GlassDefaults.contentTint(),
      shape = shape,
      role = GlassRole.Content,
      optics = if (stacked) GlassDefaults.stackedContentOptics() else GlassDefaults.optics(GlassRole.Content),
    )
  } else {
    Modifier
  }

  BoxWithConstraints(
    modifier = modifier
      .fluidDimmed(enabled, 0.5f)
      .fillMaxWidth()
      .height(SegmentHeight),
  ) {
    val inset = SegmentPillInset
    val segmentWidth = with(density) {
      (constraints.maxWidth.toFloat() - inset.toPx() * 2f) / options.size
    }
    var currentIndex by remember { mutableIntStateOf(selectedIndex) }
    // Letti adesso, non catturati allora: l'animazione sopravvive alle ricomposizioni e le sue
    // lambda vivono piu' a lungo di qualunque valore abbiano chiuso dentro. Vedi la nota gemella
    // in FluidFoldingTabBar.
    val currentOptions by rememberUpdatedState(options)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentHaptics by rememberUpdatedState(haptics)
    // Dove sta il dito sulla pista, in segmenti, tenuto qui e non riletto dalla molla: l'animazione
    // aggiorna il suo bersaglio in una coroutine, quindi due eventi nello stesso fotogramma leggevano
    // lo stesso valore, e un segmento attraversato dentro un solo evento non faceva il suo tick.
    val dragAt = remember { FloatArray(1) }

    val pill = remember(scope, options.size, segmentWidth, rtl) {
      GlassDragAnimation(
        animationScope = scope,
        initialValue = selectedIndex.toFloat(),
        valueRange = 0f..(options.size - 1).toFloat(),
        visibilityThreshold = 0.001f,
        initialScale = 1f,
        pressedScale = if (reducedMotion) 1f else SegmentDropPressedScale,
        onDragStarted = { dragAt[0] = targetValue },
        onDragStopped = {
          // Dove il dito ha lasciato la goccia, e non dove la molla sta ancora andando: il bersaglio
          // della molla segue in una coroutine, e un rilascio nello stesso fotogramma dell'ultimo
          // movimento leggeva il segmento di prima.
          val target = dragAt[0].roundToInt().coerceIn(0, currentOptions.size - 1)
          animateToValue(target.toFloat())
          if (target != currentIndex) {
            currentIndex = target
            currentOptions.getOrNull(target)?.let { currentOnSelect(it) }
          }
        },
        onDrag = { _, dragAmount ->
          if (segmentWidth <= 0f || !currentEnabled) return@GlassDragAnimation
          val before = dragAt[0]
          val after = (before + segmentedDragDelta(dragAmount.x, segmentWidth, rtl))
            .coerceIn(0f, (currentOptions.size - 1).toFloat())
          dragAt[0] = after
          updateValue(after)
          // Un tick per segmento attraversato, che e' l'unico momento di un trascinamento che vuol
          // dire qualcosa: la goccia e' continua, e cio' che sceglie no. Letto sul valore arrotondato
          // e non su una soglia nostra, cosi' il dito sente nell'istante in cui la goccia si poserebbe
          // li' se la si lasciasse.
          if (after.roundToInt() != before.roundToInt()) currentHaptics.play(FluidHapticEvent.Tick)
        },
      )
    }

    // Il dito che scende su un segmento NON scelto e scivola di lato (3.0, scelta di Alessio: "come
    // iOS"): passato lo slop orizzontale la goccia gli viene sotto e lo segue, con i tick della goccia, e
    // al rilascio sceglie dove si trova — le stesse funzioni della goccia trascinata, chiamate da qui.
    // Un dito fermo resta il click del segmento; uno che scende sulla goccia e' gia' suo; uno che va in
    // verticale e' della pagina. Dal fotogramma in cui la goccia prende il dito ne consuma i cambi gia'
    // nell'Initial: il segmento sotto smette di premersi e non clicca, la pagina non scorre.
    //
    // **Un dito che scende sul segmentato e' del segmentato (3.0.1)**, anche sulla goccia. Il back
    // «ovunque» della pagina decide nel Main, dopo i figli, guardando se un figlio ha consumato: un
    // segmento non scelto consuma il contatto (`clickable`), la goccia no — il suo trascinamento parte al
    // contatto ma non consuma niente — e un trascinamento orizzontale partito sul segmento scelto portava
    // via la pagina (Codex, «Aggiungi contatto»). Qui, dopo i figli e prima della pagina, il contatto si
    // consuma sempre; e sulla goccia, appena il dito va di lato (mezzo slop, come lo slider), anche i
    // suoi cambi: un pager o una fila che scorre attorno non se lo prendono. In verticale resta della pagina.
    val slideFromSegment = Modifier.pointerInput(pill, options.size, segmentWidth, rtl) {
      val insetPx = inset.toPx()
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!currentEnabled || segmentWidth <= 0f) return@awaitEachGesture
        down.consume()
        val count = currentOptions.size
        val landed = segmentedFingerValue(down.position.x, size.width.toFloat(), insetPx, segmentWidth, rtl)
        if (segmentedTouchOnDrop(landed, pill.value)) {
          var travel = Offset.Zero
          var claimed = false
          while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.fastFirstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            if (!claimed) {
              travel += change.positionChangeIgnoreConsumed()
              when (fluidSliderClaim(travel, viewConfiguration.touchSlop)) {
                FluidSliderClaim.Slider -> claimed = true
                FluidSliderClaim.Page -> break
                FluidSliderClaim.Undecided -> Unit
              }
            }
            if (claimed) change.consume()
          }
          return@awaitEachGesture
        }
        val slid = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
          ?: return@awaitEachGesture
        val last = (count - 1).toFloat()
        val from = pill.value
        val begin = segmentedFingerValue(slid.position.x, size.width.toFloat(), insetPx, segmentWidth, rtl)
          .coerceIn(0f, last)
        dragAt[0] = begin
        pill.press()
        pill.updateValue(begin)
        if (begin.roundToInt() != from.roundToInt()) currentHaptics.play(FluidHapticEvent.Tick)
        val id = slid.id
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          val change = event.changes.fastFirstOrNull { it.id == id } ?: break
          val dx = change.positionChange().x
          change.consume()
          if (!change.pressed) break
          if (dx != 0f) pill.onDrag(pill, IntSize.Zero, Offset(dx, 0f))
        }
        pill.onDragStopped(pill)
        pill.release()
      }
    }

    // Selection also arrives from outside — a restored state, a filter reset. The pill follows it
    // without reporting anything back: whoever changed it already knows.
    LaunchedEffect(selectedIndex, pill) {
      if (currentIndex != selectedIndex) {
        currentIndex = selectedIndex
        if (reducedMotion) pill.snapToValue(selectedIndex.toFloat())
        else pill.animateToValue(selectedIndex.toFloat())
      }
    }

    // Le voci non scelte hanno l'inchiostro della scelta (F8.28b): la scelta la dicono la goccia e il peso, come in iOS 26.
    // Il grigio del tema faceva 4,2:1 sulla pagina chiara e 1,3–2,7:1 sopra un palco colorato o un'aurora.
    val restingInk = segmentedRestingInk(scheme.onSurface)
    val labelStyle = MaterialTheme.typography.bodySmall

    // Un segmento com'è: l'etichetta, o la figura che l'app ha dato. La chiamano la fila che si vede e la copia d'accento
    // che legge la lente, e deve disegnare sempre la stessa cosa nello stesso posto.
    val face: @Composable (T, Boolean) -> Unit = { option, isSelected ->
      if (content != null) {
        content(option, isSelected)
      } else {
        BasicText(
          text = label(option),
          // Piatta, in tutte e due le file: la copia d'accento la tinge un filtro di colore, e la tinta della voce sotto
          // la lente viene da lì (F8.59), non da un colore che cambia qui.
          style = labelStyle.copy(
            color = restingInk,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
          ),
          // R5 (w4 opus 1): su una riga, mai a capo. A capo la riga in piu' spariva e la parola con lei, senza puntini
          // («Wi-Fi senza internet» si leggeva «Wi-Fi senza»). Una voce che non entra prima si rimpicciolisce un poco
          // (fino a 11 sp, come l'etichetta sotto l'icona di `FluidButton`), poi finisce coi puntini. La misura e' la
          // stessa nelle due file, quindi restano una sopra l'altra.
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
          autoSize = segmentedLabelAutoSize(labelStyle),
          modifier = Modifier.padding(horizontal = 6.dp),
        )
      }
    }

    // Il peso segue il segmento più vicino alla goccia. Derivato per ricomporre solo al passaggio
    // fra due segmenti.
    val dropIndex by remember(pill, options.size) {
      derivedStateOf { segmentedDropIndex(pill.value, options.size) }
    }

    val well = Modifier.background(scheme.onSurface.copy(alpha = 0.07f), shape)
    val dropPlacement = Modifier
      .padding(inset)
      .graphicsLayer { translationX = segmentedDropTranslation(pill.value, segmentWidth, rtl) }
    val dropWidth = with(density) { segmentWidth.toDp() }
    val lensMask = remember { SegmentedLensMask() }

    // Una fila di voci, sempre uguale: quella che si vede (con il tocco, il fuoco e TalkBack) e la copia d'accento che
    // legge la lente (solo disegno). Il peso segue la goccia in tutte e due, quindi le sagome coincidono.
    val labels: @Composable RowScope.(interactive: Boolean) -> Unit = { interactive ->
      options.forEachIndexed { index, option ->
        // Per TalkBack vale la selezione già fatta. Il peso cambia quando passa la goccia.
        val isSelected = index == currentIndex
        val looksSelected = segmentedLabelLooksSelected(index, dropIndex)
        Box(
          modifier = Modifier
            .weight(1f)
            .height(SegmentHeight)
            .then(
              if (interactive) {
                Modifier
                  .semantics {
                    this.role = Role.Tab
                    this.selected = isSelected
                    if (content != null) this.contentDescription = label(option)
                  }
                  .fluidPressable(
                    onClick = {
                      if (isSelected) return@fluidPressable
                      currentIndex = index
                      if (reducedMotion) pill.snapToValue(index.toFloat())
                      else pill.animateToValue(index.toFloat())
                      onSelect(option)
                    },
                    enabled = enabled,
                    pressedScale = 1f,
                    focusShape = FluidCapsuleShape,
                  )
              } else {
                Modifier
              },
            ),
          contentAlignment = Alignment.Center,
        ) {
          face(option, looksSelected)
        }
      }
    }

    Box(modifier = Modifier.fillMaxSize().then(trackGlass).then(slideFromSegment).then(well)) {
      if (wellSource != null && labelsSource != null) {
        // Le due copie che la lente legge, invisibili (R5, w4 opus S1: la pista visibile resta un nodo con un solo
        // genitore anche nel ripiego senza shader). Il pozzetto, e sopra le voci tinte d'accento (F8.59, come la R14):
        // dove passa la lente le voci si vedono attraverso il vetro, in accento.
        Box(Modifier.alpha(0f).glassBackdropSource(wellSource).fillMaxSize().then(well))
        Row(
          modifier = Modifier
            .clearAndSetSemantics {}
            .alpha(0f)
            .glassBackdropSource(labelsSource)
            .fillMaxSize()
            .padding(horizontal = inset)
            .graphicsLayer(colorFilter = ColorFilter.tint(accent)),
          verticalAlignment = Alignment.CenterVertically,
        ) { labels(false) }
      }

      Box(
        modifier = dropPlacement
          .then(
            if (lensBackdrop != null) {
              // La goccia (`glassDrop`): bianca a riposo (grigia sullo scuro), lente sotto il dito; col
              // vetro nuovo il materiale della goccia, altrimenti quella di Kyant coi numeri dello slider.
              // La scala e lo squash stanno nel suo `layerBlock`, mai in un layer sopra: il
              // renderer inverte quella trasformazione quando campiona, e la lente ha in mano le voci
              // che ci sono davvero dietro.
              Modifier.glassDrop(
                backdrop = lensBackdrop.backdrop,
                drag = pill,
                lensSize = GlassDropLens.Slider,
                face = dropFace,
                reducedMotion = { reducedMotion },
                shape = pillShape,
              )
            } else {
              // Senza RenderEffect non c'e' una lente da guardare attraverso: la pastiglia piena di
              // sempre, che cresce sotto il dito.
              Modifier
                .graphicsLayer {
                  scaleX = pill.scaleX
                  scaleY = pill.scaleY
                }
                .clip(pillShape)
                .background(dropFace)
            },
          )
          .fillMaxHeight()
          .width(dropWidth),
      )

      // La fila che si vede sta sopra il vetro (F8.42: una scritta sola). Dentro la sagoma della goccia sfuma quanto la
      // faccia: a riposo è la voce stampata sulla faccia piena, sotto il dito lascia il posto a quella che la lente
      // vede, in accento, nello stesso punto (F8.59). Fuori dalla goccia resta com'è.
      Row(
        modifier = Modifier
          .fillMaxSize()
          .then(
            if (lensBackdrop != null) {
              Modifier.drawWithContent {
                val inside = segmentedLabelsInsideDrop(dropFace, pill.pressProgress)
                if (inside >= 1f - SegmentedLensMaskEpsilon) {
                  drawContent()
                } else {
                  val frame = segmentedDropFrame(
                    value = pill.value,
                    trackWidth = size.width,
                    trackHeight = size.height,
                    inset = inset.toPx(),
                    segmentWidth = segmentWidth,
                    rtl = rtl,
                  )
                  val squash = glassDropSquash(
                    pill.velocity,
                    GlassDropRecipe.SquashDivisor,
                    signed = false,
                    reducedMotion = reducedMotion,
                  )
                  val path = lensMask.outline(
                    frame = frame,
                    scaleX = pill.scaleX / squash.xDivisor,
                    scaleY = pill.scaleY * squash.yFactor,
                    shape = pillShape,
                    layoutDirection = layoutDirection,
                    density = this,
                  )
                  clipPath(path, ClipOp.Difference) { this@drawWithContent.drawContent() }
                  if (inside > SegmentedLensMaskEpsilon) {
                    clipPath(path) {
                      drawContext.canvas.saveLayer(Rect(Offset.Zero, size), lensMask.paint(inside))
                      this@drawWithContent.drawContent()
                      drawContext.canvas.restore()
                    }
                  }
                }
              }
            } else {
              Modifier
            },
          )
          .padding(horizontal = inset)
          .selectableGroup(),
        verticalAlignment = Alignment.CenterVertically,
      ) { labels(true) }

      // Il bersaglio del trascinamento vince sulle voci solo dove c'è la goccia. Segue la sua
      // posizione come prima, senza ereditare la scala del disegno sotto il dito.
      Box(modifier = dropPlacement.then(pill.modifier).fillMaxHeight().width(dropWidth))
    }
  }
}

/**
 * Il verso in cui cresce l'indice di un segmento sullo schermo: +1 da sinistra a destra, −1 da destra a
 * sinistra. Pura, perche' e' un errore che non si vede finche' qualcuno non apre l'app in arabo.
 */
internal fun segmentedDirection(rtl: Boolean): Float = if (rtl) -1f else 1f

/**
 * Il colore delle voci non scelte: l'inchiostro pieno del tema [ink], ovunque (F8.28b, scelta di Alessio: «Pieno, come
 * iOS»). In iOS 26 la voce non scelta ha l'inchiostro della scelta, e a distinguerle sono la goccia e il peso.
 *
 * F8.28 l'aveva dato solo sopra gli sfondi vivi; altrove restava il grigio del tema (`onSurfaceVariant`), fatto per il
 * testo secondario della pagina piatta: 4,2:1 sul pozzetto chiaro, 3,5:1 sulla lavata verde in scuro, 1,3–2,7:1 sopra un
 * palco colorato. Pieno e non all'85% ([FluidSecondaryInkOnBusy]): in scuro, sull'aurora, all'85% una pagina alta scendeva
 * a 2,8:1 (`F8p28SegmentedLiveTest`, `R5C6SegmentedTest`).
 */
internal fun segmentedRestingInk(ink: Color): Color = ink

/**
 * Come si rimpicciolisce una voce del segmentato che non entra (R5, w4 opus 1): dal corpo [style] giu' fino a
 * [SegmentLabelMinFontSize], a mezzi punti; sotto, i puntini. Con un corpo senza misura (un tema dell'app) niente.
 */
internal fun segmentedLabelAutoSize(style: TextStyle): TextAutoSize? {
  if (!style.fontSize.isSp || style.fontSize <= SegmentLabelMinFontSize) return null
  return TextAutoSize.StepBased(minFontSize = SegmentLabelMinFontSize, maxFontSize = style.fontSize, stepSize = 0.5.sp)
}

/** Il corpo piu' piccolo di una voce del segmentato: 11 sp, come l'etichetta sotto l'icona di [FluidButton]. */
internal val SegmentLabelMinFontSize = 11.sp

/**
 * Dove sta la goccia del segmentato, in pixel dal punto in cui il layout l'ha messa (il primo segmento).
 *
 * Il layout specchia da solo la posizione di partenza (il primo segmento sta a destra), ma la
 * traslazione e' di un layer e non specchia niente: senza il segno la goccia usciva dalla pista dal lato
 * sbagliato, e il secondo segmento non aveva mai la goccia sotto.
 */
internal fun segmentedDropTranslation(value: Float, segmentWidth: Float, rtl: Boolean): Float =
  segmentedDirection(rtl) * value * segmentWidth

/** Il segmento su cui sta la goccia: il piu' vicino al suo valore, dentro la pista. */
internal fun segmentedDropIndex(value: Float, count: Int): Int =
  if (count <= 0 || !value.isFinite()) 0 else value.roundToInt().coerceIn(0, count - 1)

/**
 * Il nodo della goccia nella pista, prima della crescita e dello squash (F8.59): dove lo mette il layout (a [inset] dal
 * bordo d'inizio: a sinistra, o a destra da destra a sinistra) più la sua traslazione, alto quanto la pista meno [inset]
 * sopra e sotto. In pixel della pista.
 */
internal fun segmentedDropFrame(
  value: Float,
  trackWidth: Float,
  trackHeight: Float,
  inset: Float,
  segmentWidth: Float,
  rtl: Boolean,
): Rect {
  val start = if (rtl) trackWidth - inset - segmentWidth else inset
  val left = start + segmentedDropTranslation(value, segmentWidth, rtl)
  return Rect(left, inset, left + segmentWidth, trackHeight - inset)
}

/**
 * Quanto si vede la fila delle voci dentro la goccia a una pressione (F8.59): quanto la faccia piena, cioè `1 − p`. La
 * parte che manca la dà la lente, che sotto la faccia mostra la copia d'accento nello stesso punto: le due insieme fanno
 * sempre una voce intera, mai doppia e mai sbiadita.
 */
internal fun segmentedLabelsInsideDrop(face: Color, pressure: Float): Float =
  if (face.alpha <= 0f) 0f else glassDropFaceAlpha(face, pressure) / face.alpha

/** Sotto questa frazione la faccia o la lente non contano: la fila si disegna com'è, o dentro la goccia non si disegna. */
private const val SegmentedLensMaskEpsilon = 0.002f

/**
 * La sagoma della goccia per la fila delle voci (F8.59): il contorno di [SegmentDropShape] grande quanto il nodo della
 * goccia ([segmentedDropFrame]), cresciuto attorno al suo centro come lo disegna `glassDrop` (la scala e lo squash nel
 * `layerBlock`, col perno al centro del nodo). Dentro questa sagoma la fila che si vede sfuma con la faccia, e resta la
 * copia d'accento vista nella lente. Un path, una matrice e un pennello tenuti da un fotogramma all'altro.
 */
internal class SegmentedLensMask {
  private val path = Path()
  private val matrix = android.graphics.Matrix()
  private val layerPaint = Paint()

  fun outline(
    frame: Rect,
    scaleX: Float,
    scaleY: Float,
    shape: Shape,
    layoutDirection: LayoutDirection,
    density: Density,
  ): Path {
    path.reset()
    path.addOutline(shape.createOutline(frame.size, layoutDirection, density))
    matrix.setScale(scaleX, scaleY, frame.width / 2f, frame.height / 2f)
    matrix.postTranslate(frame.left, frame.top)
    path.asAndroidPath().transform(matrix)
    return path
  }

  fun paint(alpha: Float): Paint = layerPaint.apply { this.alpha = alpha.coerceIn(0f, 1f) }
}

/**
 * Il peso dell'etichetta segue il segmento più vicino alla goccia, mentre la selezione può essere
 * già cambiata. Vedi [FluidSegmentedControl].
 */
internal fun segmentedLabelLooksSelected(index: Int, dropIndex: Int): Boolean = index == dropIndex

/** Di quanti segmenti un movimento orizzontale del dito sposta la goccia: lo stesso verso, specchiato. */
internal fun segmentedDragDelta(dragAmountX: Float, segmentWidth: Float, rtl: Boolean): Float =
  segmentedDirection(rtl) * dragAmountX / segmentWidth

/**
 * Dove cade un dito sulla pista, in segmenti, misurato perche' la goccia ci stia **centrata sotto**:
 * 0 e' la goccia sul primo segmento, 0,5 il dito sul bordo fra il primo e il secondo. Non limitato:
 * chi la mette sotto il dito la limita, chi chiede se il dito e' sulla goccia no. Da destra a sinistra
 * il primo segmento sta a destra.
 */
internal fun segmentedFingerValue(x: Float, width: Float, inset: Float, segmentWidth: Float, rtl: Boolean): Float {
  if (segmentWidth <= 0f) return 0f
  val fromStart = if (rtl) width - x else x
  return (fromStart - inset) / segmentWidth - 0.5f
}

/** Il dito e' sceso sulla goccia, che a [dropValue] copre mezzo segmento per parte: e' gia' della goccia. */
internal fun segmentedTouchOnDrop(fingerValue: Float, dropValue: Float): Boolean =
  abs(fingerValue - dropValue) <= 0.5f

/**
 * Quanto cresce la goccia del segmentato sotto il dito.
 *
 * Quanto la pillola della tab bar, `78/56` (la sua parente piu' vicina: una pastiglia in una barra a
 * pastiglia), e non il 1,5 dei pomelli: quelli stanno su una pista sottile e escono volentieri, questa
 * sta in una pista alta quanto lei e a 1,5 coprirebbe due segmenti. Un numero da giudicare in mano.
 */
private const val SegmentDropPressedScale = 78f / 56f

/**
 * Il vetro che un controllo piccolo guarda, se c'e': il canvas della pagina (la lavata ambientale,
 * il foglio) o, dove non c'e', quello della barra o della capsula che lo contiene. Nullo sotto API 31
 * e su una pagina senza niente da attraversare: li' il controllo disegna la superficie opaca di
 * sempre.
 *
 * La stessa regola di `glass = true` sui contenitori: una *richiesta*, che vale solo dove c'e' un
 * fondale, e che per questo si puo' aggiungere a un controllo prima che ogni schermata che lo usa
 * abbia un canvas.
 */
@Composable
internal fun fluidControlGlassBackdrop(): GlassBackdropState? {
  if (!isRenderEffectSupported()) return null
  return currentCanvasBackdrop() ?: LocalGlassBackdrop.current
}

internal val SegmentHeight = 32.dp

/** Il margine fra la goccia e il bordo della pista, tutto attorno: 2 dp. */
internal val SegmentPillInset = 2.dp

/**
 * La pista del segmentato: una capsula (R5 C9b, come iOS 26 e come i tasti di C9). Il ritaglio e il fondo di una
 * capsula sono un rettangolo arrotondato per la GPU (F7.37): nessuna maschera disegnata dalla CPU.
 */
internal val SegmentTrackShape: Shape = FluidCapsuleShape

/**
 * La goccia che scorre sulla pista: una capsula concentrica alla pista. Alta [SegmentHeight] − 2 · [SegmentPillInset],
 * ha il raggio della pista meno il margine: le due curve hanno lo stesso centro. Sotto il dito cresce (×78/56) e resta
 * una capsula, come la pillola della barra.
 */
internal val SegmentDropShape: Shape = FluidCapsuleShape

/**
 * A filter pill.
 *
 * Used where a segmented control cannot be — when the options do not fit on one row, or when more
 * than one can be on at a time.
 *
 * Dalla 3.0 (fase 9) e' un **tasto di vetro** dove c'e' qualcosa da attraversare — il canvas di una
 * pagina ambientale, un foglio, una barra: la stessa lastra di [FluidGlassButton], e quando e' scelto
 * l'accento si unisce al materiale (non un riempimento opaco che lo sostituisce) come in ogni tasto di
 * vetro scelto. La pressione e' quella dei tasti — cresce, segue il dito, tre colpi per un tocco e la
 * grana se il dito scorre veloce — e la luce del dito e' quella del vetro. Dove non c'e' niente da
 * attraversare (una pagina piatta, sotto API 31) e' la pastiglia opaca di sempre.
 *
 * **Il chip cede il dito alla fila** ([FluidPressGrip.YieldsToScroll]), a differenza di un pulsante
 * ([FluidPressGrip.HoldsFinger]): i chip stanno in file che scorrono in orizzontale, dove non c'e' un
 * fuori da cui partire. Se il dito che parte su un chip fa scorrere la fila, il chip si scioglie
 * (cala, smette di seguire il dito, suona `PressRelease`) e non clicca, come in iOS.
 *
 * Dalla 4.0 (F6B.8) il chip sa anche essere la **sorgente di un menu**: e' quello che fa
 * [FluidFilterChips] col tasto «Filtri · 2» e con la pillola a piu' valori. Chi chiama [FluidChip]
 * non vede differenze: la sorgente e' un aggancio interno ([FluidChipMenuSource]).
 *
 * **Il chip che si sceglie e il chip d'azione (R39 · A11-E18 di Archive, N-E1 di PampAI).** Di serie il chip e' un filtro
 * che si accende e si spegne, e TalkBack dice «selezionato» o «non selezionato». Un chip che **fa una cosa** (apre una
 * pagina, «Apri Meteo», «Sposta in…») non ha uno stato da dire: passa `selectable = false` e TalkBack lo legge come un
 * tasto, senza «non selezionato» (prima si sentiva `[unchecked]`). Con `selectable = false` [selected] resta solo l'aspetto.
 */
@Composable
fun FluidChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  leading: (@Composable () -> Unit)? = null,
) {
  FluidChipCore(label = label, selected = selected, onClick = onClick, modifier = modifier, enabled = enabled, leading = leading)
}

/**
 * [FluidChip] che dice se e' **un chip che si sceglie** ([selectable], di serie vero: il chip di sempre, con lo stato
 * «selezionato» o «non selezionato» per TalkBack) o **un chip d'azione** (`selectable = false`: un tasto, senza stato di
 * selezione nella semantica; [selected] resta solo l'aspetto). R39 · A11-E18 / N-E1.
 *
 * La firma di prima (senza [selectable]) resta **visibile, non nascosta**, di proposito: qui l'ultimo parametro prima di
 * [selectable] e' la lambda [leading], e con la firma di prima nascosta una chiamata `FluidChip(…) { icona }` passerebbe la
 * lambda a [selectable] e non compilerebbe piu'. Con le due firme visibili Kotlin sceglie da solo quella di prima per ogni
 * chiamata che non scrive [selectable] (usa meno valori di serie), e nessuna chiamata cambia. Chi scrive [selectable]
 * passa l'icona per nome (`leading = { … }`).
 */
@Composable
fun FluidChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  leading: (@Composable () -> Unit)? = null,
  selectable: Boolean = true,
) {
  FluidChipCore(
    label = label, selected = selected, onClick = onClick, modifier = modifier, enabled = enabled, leading = leading,
    selectable = selectable,
  )
}

/** Il margine orizzontale dell'etichetta di un [FluidChip] (anche per misurarlo senza comporlo, F6B.8). */
internal val FluidChipHorizontalPadding = 14.dp

/** Il margine verticale dell'etichetta di un [FluidChip]. */
internal val FluidChipVerticalPadding = 6.dp

/** Lo spazio fra il simbolo, l'etichetta e la freccia di un [FluidChip]. */
internal val FluidChipContentGap = 5.dp

/** Il riquadro del simbolo in testa (e della freccia in coda, F6B.8) di un [FluidChip]. */
internal val FluidChipGlyphSize = 15.dp

/**
 * Il riquadro della freccia in coda di un chip che apre un menu (F6B.8): segue il testo come un simbolo di Apple col
 * testo dinamico, con la stessa scala (anche quella non lineare di Android 14), da 15 dp fino al doppio. Il simbolo in
 * testa resta [FluidChipGlyphSize], com'e' sempre stato.
 */
@Composable
internal fun fluidChipTrailingGlyphSize(): Dp =
  with(LocalDensity.current) { FluidChipGlyphSize.value.sp.toDp() }.coerceIn(FluidChipGlyphSize, FluidChipGlyphSize * 2)

/** Il bersaglio minimo di un [FluidChip]: 48 dp, la regola di Android per il tocco. */
internal val FluidChipMinTarget = 48.dp

/** L'opacità di un chip spento. */
private const val FluidChipDisabledAlpha: Float = 0.4f

/** Lo stile dell'etichetta di un [FluidChip]. */
@Composable
internal fun fluidChipLabelStyle(): TextStyle = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)

/**
 * Il corpo di [FluidChip]. Con [trailing] e [menu] nulli e' esattamente il chip di sempre (la stessa catena di
 * modificatori, nodo per nodo); [trailing] e' un simbolo in coda (la freccia di un chip che apre un menu), [menu] la
 * sorgente del menu (l'aggancio di F6B.8, [FluidChipMenuSource] in `FluidFilterChips.kt`): con lei il tocco apre il menu
 * e [onClick] non viene chiamato, e il chip si comporta come il gruppo di una barra che diventa menu.
 */
@Composable
internal fun FluidChipCore(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  leading: (@Composable () -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  menu: FluidChipMenuSource? = null,
  selectable: Boolean = true,
) {
  val scheme = MaterialTheme.colorScheme
  val glass = fluidControlGlassBackdrop()
  // R39 · A11-E18 / N-E1: un chip d'azione (`selectable = false`) non dice lo stato di selezione, solo il ruolo di tasto.
  val selection = if (selectable) Modifier.semantics { this.selected = selected } else Modifier
  // F6B.16: scelto, il chip è vetro tinto (vero dove c'è un vetro da attraversare, dipinto altrove), con l'inchiostro
  // adattivo del vetro tinto. Col vetro di prima resta com'era.
  val tinted = selected && rememberFluidTintedGlassActive()
  val tintedInk = if (tinted && glass == null) rememberFluidTintedGlassInk() else Color.Unspecified

  val container by animateColorAsState(
    targetValue = if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.06f),
    animationSpec = FluidMotion.color(200),
    label = "chip container",
  )
  val content by animateColorAsState(
    targetValue = when {
      // Sul vetro vero GlassInkContent riceve l'inchiostro scelto insieme alla tinta.
      glass != null -> if (selected) scheme.onPrimaryContainer else scheme.onSurface
      tinted -> tintedInk
      selected -> scheme.onPrimary
      else -> scheme.onSurface
    },
    animationSpec = FluidMotion.color(200),
    label = "chip content",
  )

  val labelStyle = fluidChipLabelStyle()
  // Il volto del chip senza il colore: nel vetro glielo da' l'inchiostro del lato del vetro ([GlassInkContent]), fuori dal
  // vetro [face] gli mette il colore del chip.
  val faceContent: @Composable () -> Unit = {
    Row(
      horizontalArrangement = Arrangement.spacedBy(FluidChipContentGap),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (leading != null) {
        Box(modifier = Modifier.size(FluidChipGlyphSize), contentAlignment = Alignment.Center) { leading() }
      }
      ProvideTextStyle(labelStyle) {
        Text(text = label, maxLines = 1)
      }
      if (trailing != null) {
        Box(modifier = Modifier.size(fluidChipTrailingGlyphSize()), contentAlignment = Alignment.Center) { trailing() }
      }
    }
  }
  val face: @Composable () -> Unit = {
    CompositionLocalProvider(LocalContentColor provides content) { faceContent() }
  }

  // F6B.8: la sorgente del menu. Nulla per ogni chip di prima: nessun modificatore in piu', nessun effetto.
  val haptics = LocalFluidHaptics.current
  val faceLayer = if (menu != null) rememberGraphicsLayer() else null
  val exitLayer = if (menu != null) rememberGraphicsLayer() else null
  val faceReferencePx = with(LocalDensity.current) { labelStyle.fontSize.toPx() }
  val menuGate = if (menu != null && exitLayer != null) Modifier.fluidChipMenuGate(menu, exitLayer, faceReferencePx) else Modifier
  val faceRecord = if (menu != null && faceLayer != null) {
    Modifier.fluidChipFaceRecord(faceLayer, FluidChipHorizontalPadding, FluidChipVerticalPadding)
  } else {
    Modifier
  }
  val menuTint = if (menu != null) GlassDefaults.controlTint() else null
  val menuOptics = if (menu != null) GlassDefaults.buttonOptics() else null
  val tapToOpen: () -> Unit = { menu?.open(withFinger = false) }

  if (glass != null) {
    // Una pressione sola per il click e per il vetro, come in FluidGlassButton: la lente cresce, segue
    // il dito e si accende sulla stessa linea del tempo su cui il click viene confermato.
    val press = rememberFluidPressState(FluidPressFeedback.Expand)
    // F2.3b: il chip possiede la sua etichetta e gira come i tasti (il chip scelto no: e' una pellicola d'accento).
    val chipInk = rememberGlassInk()
    // Per le sessioni sul dispositivo (F6B.15): dove sta il vetro del chip (un piano, la barra ancorata, da solo).
    val chipHome = when {
      currentFluidGlassContainer(FluidCapsuleShape) != null -> "plane"
      dev.antigravity.fluidengine.ui.page.LocalFluidBarPieceSink.current != null -> "bar"
      else -> "own"
    }
    if (menu != null) {
      SideEffect {
        menu.faceLayer = faceLayer
        menu.anchor.ink = chipInk
        menu.anchor.tintFrom = menuTint
        menu.anchor.opticsFrom = menuOptics
      }
    }
    Box(
      modifier = modifier
        .then(menuGate)
        // ST-05: nella sagoma, come i tasti: un rettangolo tagliava l'ombra del vetro in un alone dritto.
        .defaultMinSize(minHeight = FluidChipMinTarget)
        .fluidDimmedInShape(enabled, FluidChipDisabledAlpha, FluidCapsuleShape)
        .then(selection)
        .glassControlSurfaceInked(
          backdrop = glass,
          shape = FluidCapsuleShape,
          tint = GlassDefaults.controlTint(),
          optics = GlassDefaults.buttonOptics(),
          selected = selected,
          interactive = enabled,
          depth = { 1f },
          frozen = { false },
          heldWhileMoving = { false },
          pressState = press,
          ink = chipInk,
        )
        .fluidPressable(
          onClick = if (menu != null) tapToOpen else onClick,
          onLongClick = if (menu != null) {
            {
              // Un Open solo, e solo se il menu si apre davvero, come l'azione della barra con un menu.
              if (menu.open(withFinger = true)) haptics.play(FluidHapticEvent.Open)
            }
          } else {
            null
          },
          enabled = enabled,
          role = Role.Button,
          haptic = if (menu != null) FluidHapticEvent.Open else FluidHapticEvent.Tap,
          focusShape = FluidCapsuleShape,
          pressState = press,
          longClickHaptic = if (menu != null) null else FluidHapticEvent.GestureStart,
          // Un chip sta in una fila che scorre: il dito che parte da lui deve poterla far scorrere.
          grip = FluidPressGrip.YieldsToScroll,
        )
        .padding(horizontal = FluidChipHorizontalPadding, vertical = FluidChipVerticalPadding)
        .then(faceRecord)
        // Per le sessioni sul dispositivo (F6B.15, la prima pillola vuota sul Tab S9): il lato e l'inchiostro del chip.
        .drawWithContent {
          dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics.event("chip.ink", chipInk) {
            val state = chipInk.state
            "label=$label darkSide=${chipInk.darkSide} onDark=${state?.inkOnDark} alpha=${state?.inkAlpha()} side=${state?.sideNow} " +
              "home=$chipHome press=${press.progress} pressId=${System.identityHashCode(press)} size=${size.width.toInt()}x${size.height.toInt()}"
          }
          drawContent()
        },
      contentAlignment = Alignment.Center,
      // Come nei tasti, il chip segue il lato del vetro e prende l'inchiostro della tinta quando è scelto.
    ) { GlassInkContent(chipInk, content, faceContent) }
    return
  }

  if (menu != null) {
    SideEffect {
      menu.faceLayer = faceLayer
      menu.anchor.ink = null
      menu.anchor.tintFrom = menuTint
      menu.anchor.opticsFrom = menuOptics
    }
  }
  Box(
    modifier = modifier
      .then(menuGate)
      .fluidDimmed(enabled, FluidChipDisabledAlpha)
      .defaultMinSize(minHeight = FluidChipMinTarget)
      .then(selection)
      // Outside the clip and the fill, so the pill is what grows (2.11.0): inside them only the
      // label moved, and a chip pressed under a thumb showed nothing at all.
      .fluidPressable(
        onClick = if (menu != null) tapToOpen else onClick,
        onLongClick = if (menu != null) {
          { if (menu.open(withFinger = true)) haptics.play(FluidHapticEvent.Open) }
        } else {
          null
        },
        enabled = enabled,
        role = Role.Button,
        haptic = if (menu != null) FluidHapticEvent.Open else FluidHapticEvent.Tap,
        focusShape = FluidCapsuleShape,
        feedback = FluidPressFeedback.Expand,
        longClickHaptic = if (menu != null) null else FluidHapticEvent.GestureStart,
        grip = FluidPressGrip.YieldsToScroll,
      )
      .then(if (tinted) Modifier.fluidTintedGlassFill(FluidCapsuleShape) else Modifier.clip(FluidCapsuleShape).background(container))
      .padding(horizontal = FluidChipHorizontalPadding, vertical = FluidChipVerticalPadding)
      .then(faceRecord),
    contentAlignment = Alignment.Center,
  ) { face() }
}

/**
 * R40-B4a · E7 · Determina se [text] e' una **quantita' numerica** adatta allo scorrimento delle cifre
 * ([FluidNumericText]) in [FluidRowValue] e [dev.antigravity.fluidengine.ui.theme.FluidMetricTile].
 *
 * Accetta un solo numero (intero, decimale o con separatore delle migliaia) con eventuale segno, simbolo/codice
 * di valuta e unita' breve (es. `42`, `12,5%`, `3,4 GB`, `€ 18,90`, `+12°`, `1.240`).
 * Esclude testo generico, date (`21/12/2026`, `2026-12-21`, `21 dic 2026`, `21 dic`), orari (`14:30`, `9 AM`),
 * versioni (`v4.0.0`, `v4.0`, `1.2.0`), indirizzi IP (`192.168.1.1`) e codici/identificativi (`#42`, `00123`, `AB-12`).
 */
internal fun isAnimatedMetricQuantity(text: String): Boolean =
  parseAnimatedMetricQuantity(text, Locale.ROOT) != null

/**
 * R40-B4a · E7 · Come [isAnimatedMetricQuantity], restituendo il valore numerico (usato da [FluidNumericText] per il
 * verso di scorrimento delle cifre) oppure `null` se [text] va reso come `Text` statico.
 */
internal fun animatedMetricQuantityValue(text: String, locale: Locale = Locale.getDefault()): Double? =
  parseAnimatedMetricQuantity(text, locale)

private val MetricCurrencyCodes = setOf(
  "eur", "usd", "gbp", "chf", "jpy", "cad", "aud", "cny", "inr", "brl", "sek", "nok", "dkk", "pln", "czk",
)

private val MetricKnownUnits = setOf(
  // Dati e banda
  "b", "kb", "mb", "gb", "tb", "pb", "kib", "mib", "gib", "tib", "bit", "bps", "kbps", "mbps", "gbps",
  // Tempo
  "ns", "us", "µs", "μs", "ms", "s", "sec", "min", "h", "hr", "hrs", "d", "g", "gg",
  // Frequenza, potenza, grafica, audio, meteo, energia
  "hz", "khz", "mhz", "ghz", "fps", "bpm", "rpm", "dpi", "dp", "sp", "px", "db",
  "w", "kw", "mw", "kwh", "wh", "mah", "ah", "v", "mv", "kv", "ma", "ω", "ohm",
  "lm", "lx", "lux", "hpa", "mbar", "bar", "psi", "pa", "kpa", "cal", "kcal", "j", "kj", "uv",
  // Distanza, area, volume, massa
  "mm", "cm", "dm", "m", "km", "in", "ft", "yd", "mi", "nm", "µm", "μm",
  "mg", "kg", "t", "oz", "lb", "lbs", "ml", "cl", "dl", "l", "gal", "pt", "pts",
  "mm²", "cm²", "m²", "km²", "cm³", "m³", "ha",
) + MetricCurrencyCodes

private val MetricRateDenominators = setOf(
  "s", "sec", "min", "h", "hr", "d", "g", "giorno", "giorni", "day", "days",
  "sett", "week", "weeks", "mese", "mesi", "mo", "month", "months", "anno", "anni", "yr", "year", "years",
  "km", "m", "mi", "l", "kg", "mb", "gb", "px",
)

private val MetricCompactScales = setOf("k", "K", "M", "B", "T")

private val MetricNonUnitWords = setOf(
  // Mesi italiani e inglesi (abbreviati e completi)
  "gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic",
  "jan", "may", "jun", "jul", "aug", "sep", "sept", "oct", "dec",
  "gennaio", "febbraio", "marzo", "aprile", "maggio", "giugno",
  "luglio", "agosto", "settembre", "ottobre", "novembre", "dicembre",
  "january", "february", "march", "april", "june", "july",
  "august", "september", "october", "november", "december",
  // Giorni della settimana (abbreviati e completi, IT ed EN)
  "lun", "mer", "gio", "ven", "sab", "dom", "mon", "tue", "wed", "thu", "fri", "sat", "sun",
  "lunedì", "lunedi", "martedì", "martedi", "mercoledì", "mercoledi",
  "giovedì", "giovedi", "venerdì", "venerdi", "sabato", "domenica",
  "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
  // Meridiem, ere e ordinali
  "am", "pm", "bc", "ad", "ac", "dc", "st", "nd", "rd", "th", "bis", "ter",
)

private fun Char.isMetricSpace(): Boolean = this == ' ' || this == '\u00A0' || this == '\u202F'

private fun Char.isMetricCurrencySymbol(): Boolean =
  Character.getType(this) == Character.CURRENCY_SYMBOL.toInt()

private fun Char.isMetricSignOrApprox(): Boolean =
  this == '+' || this == '-' || this == '\u2212' || this == '±' || this == '~' || this == '≈' ||
    this == '<' || this == '>' || this == '≤' || this == '≥'

private fun isMetricPrefixValid(prefix: String): Pair<Boolean, Boolean> {
  // Restituisce (valido, negativo)
  var i = 0
  val n = prefix.length
  fun skipSpaces() {
    while (i < n && prefix[i].isMetricSpace()) i++
  }
  skipSpaces()
  var negative = false
  var sawSign = false
  if (i < n && prefix[i].isMetricSignOrApprox()) {
    if (prefix[i] == '-' || prefix[i] == '\u2212') negative = true
    sawSign = true
    i++
    skipSpaces()
  }
  if (i < n) {
    // Valuta opzionale: simbolo singolo (€, $, £...), prefisso 1-2 lettere + simbolo (US$, A$, CA$, R$),
    // oppure codice ISO a 3 lettere seguito da spazio (EUR , USD ...).
    val rest = prefix.substring(i)
    when {
      rest[0].isMetricCurrencySymbol() -> {
        i++
        skipSpaces()
      }
      rest.length >= 2 && rest[0].isLetter() && rest[1].isMetricCurrencySymbol() -> {
        i += 2
        skipSpaces()
      }
      rest.length >= 3 && rest[0].isLetter() && rest[1].isLetter() && rest[2].isMetricCurrencySymbol() -> {
        i += 3
        skipSpaces()
      }
      rest.length >= 4 && rest.substring(0, 3).lowercase(Locale.ROOT) in MetricCurrencyCodes && rest[3].isMetricSpace() -> {
        i += 3
        skipSpaces()
      }
    }
  }
  if (!sawSign && i < n && prefix[i].isMetricSignOrApprox()) {
    if (prefix[i] == '-' || prefix[i] == '\u2212') negative = true
    i++
    skipSpaces()
  }
  return (i == n) to negative
}

private fun isMetricSuffixValid(suffix: String): Boolean {
  if (suffix.isEmpty()) return true
  val spaced = suffix[0].isMetricSpace()
  val unit = suffix.trim { it.isWhitespace() || it.isMetricSpace() }
  if (unit.isEmpty()) return true
  if (unit.length > 12) return false
  if (unit.any { it.isWhitespace() || it.isMetricSpace() || it in '0'..'9' }) return false
  // Simboli puri (spaziati o attaccati)
  if (unit == "%" || unit == "‰" || unit == "°" || unit == "°C" || unit == "°F" || unit == "°K" ||
    unit == "℃" || unit == "℉" || unit == "′" || unit == "″" || unit == "×" || unit == "x"
  ) {
    return true
  }
  if (unit.length == 1 && unit[0].isMetricCurrencySymbol()) return true
  if (unit in MetricCompactScales) return true
  val lower = unit.lowercase(Locale.ROOT)
  if (lower in MetricKnownUnits) return true
  if (spaced && unit == "A") return true
  // Unita' composte tipo km/h, m/s, MB/s, mm/h, €/mese, /s
  val slash = unit.indexOf('/')
  if (slash >= 0 && unit.indexOf('/', slash + 1) < 0) {
    val left = unit.substring(0, slash)
    val right = unit.substring(slash + 1).lowercase(Locale.ROOT)
    val leftOk = left.isEmpty() ||
      (left.length == 1 && left[0].isMetricCurrencySymbol()) ||
      left.lowercase(Locale.ROOT) in MetricKnownUnits
    if (leftOk && right in MetricRateDenominators) return true
  }
  // Parole brevi di conteggio solo se separate da spazio (es. "42 elementi", "3 file"),
  // mai sigle tutte maiuscole sconosciute, mai mesi/giorni/AM/PM.
  if (spaced && unit.length in 2..10 && unit.all { it.isLetter() }) {
    val allUpper = unit.all { it.isUpperCase() }
    if (!allUpper && lower !in MetricNonUnitWords) return true
  }
  return false
}

private fun metricUnitScale(suffix: String): Double {
  val spaced = suffix.isNotEmpty() && suffix[0].isMetricSpace()
  val unit = suffix.trim { it.isWhitespace() || it.isMetricSpace() }
  if (unit.isEmpty()) return 1.0
  // Rapporti con `/` (es. "500 MB/s" -> "1,2 GB/s", "500 B/s" -> "2 KB/s", "500 m/s" -> "1 km/s"):
  // scala il numeratore come unita' fisica (spaziata) e normalizza il denominatore temporale se presente.
  val slash = unit.indexOf('/')
  if (slash > 0) {
    val numScale = metricSingleUnitScale(unit.substring(0, slash), spaced = true)
    val denScale = when (unit.substring(slash + 1).lowercase(Locale.ROOT)) {
      "s", "sec" -> 1.0
      "min" -> 60.0
      "h", "hr" -> 3600.0
      "d", "g", "giorno", "giorni", "day", "days" -> 86400.0
      "sett", "week", "weeks" -> 7.0 * 86400.0
      "mese", "mesi", "mo", "month", "months" -> 30.0 * 86400.0
      "anno", "anni", "yr", "year", "years" -> 365.0 * 86400.0
      else -> 1.0
    }
    return numScale / denScale
  }
  return metricSingleUnitScale(unit, spaced = spaced)
}

private fun metricSingleUnitScale(unit: String, spaced: Boolean): Double {
  return when (unit) {
    "k", "K" -> 1e3
    "M" -> 1e6
    // "5B" attaccato = miliardi (compact scale); "500 B" spaziato = byte (1.0 rispetto a KB/MB/GB).
    "B" -> if (spaced) 1.0 else 1e9
    "T" -> 1e12
    // Prefissi SI ambigui tra milli (`m`) e mega (`M`): distinti prima del `lowercase()`.
    "mW", "mHz", "mV", "mA", "mAh", "mJ", "mPa", "mbar" -> 1e-3
    "MW", "MHz", "MV", "MA", "MJ", "MPa" -> 1e6
    else -> when (unit.lowercase(Locale.ROOT)) {
      "kb", "kib", "kbps", "khz", "kw", "km", "kg", "kj", "kcal", "kpa", "kv" -> 1e3
      "mb", "mib", "mbps", "mhz", "mw" -> 1e6
      "gb", "gib", "gbps", "ghz" -> 1e9
      "tb", "tib" -> 1e12
      "pb" -> 1e15
      // Massa: mg = 1e-3, g = 1.0, kg = 1e3, t = 1e6 (giorni sono d / gg = 86400).
      "g" -> 1.0
      "t" -> 1e6
      "ms", "mm", "mg", "ml", "mv", "ma", "mah" -> 1e-3
      "cm", "cl" -> 1e-2
      "dm", "dl" -> 1e-1
      "us", "µs", "μs", "µm", "μm" -> 1e-6
      "ns", "nm" -> 1e-9
      "min" -> 60.0
      "h", "hr", "hrs" -> 3600.0
      "d", "gg" -> 86400.0
      else -> 1.0
    }
  }
}

private fun parseAnimatedMetricQuantity(raw: String, locale: Locale): Double? {
  val s = raw.trim { it.isWhitespace() || it.isMetricSpace() }
  if (s.isEmpty() || s.length > 32) return null
  if (s.any { it == ':' || it == '#' || it == '@' || it == '_' }) return null
  val firstDigit = s.indexOfFirst { it in '0'..'9' }
  if (firstDigit < 0) return null
  val lastDigit = s.indexOfLast { it in '0'..'9' }
  val prefix = s.substring(0, firstDigit)
  val core = s.substring(firstDigit, lastDigit + 1)
  val suffix = s.substring(lastDigit + 1)

  val (prefixOk, negative) = isMetricPrefixValid(prefix)
  if (!prefixOk) return null
  if (!isMetricSuffixValid(suffix)) return null

  // Verifica caratteri e assenza di separatori consecutivi nel nucleo numerico.
  var prevSep = false
  var dotCount = 0
  var commaCount = 0
  var spaceCount = 0
  for (c in core) {
    when {
      c in '0'..'9' -> prevSep = false
      c == '.' -> {
        if (prevSep) return null
        prevSep = true
        dotCount++
      }
      c == ',' -> {
        if (prevSep) return null
        prevSep = true
        commaCount++
      }
      c.isMetricSpace() || c == '\'' -> {
        if (prevSep) return null
        prevSep = true
        spaceCount++
      }
      else -> return null
    }
  }

  fun isValidGroupedInteger(groups: List<String>): Boolean {
    if (groups.isEmpty()) return false
    val head = groups[0]
    if (head.isEmpty() || head.length > 3) return false
    if (head.length > 1 && head[0] == '0') return false
    for (i in 1 until groups.size) {
      if (groups[i].length != 3) return false
    }
    return true
  }

  val normalized: String = when {
    dotCount == 0 && commaCount == 0 && spaceCount == 0 -> {
      // Intero puro: esclude codici con zero iniziale multi-cifra (es. "00123", "07").
      if (core.length > 1 && core[0] == '0') return null
      core
    }
    spaceCount > 0 -> {
      // Raggruppamento con spazio/apostrofo, al piu' un separatore decimale (. o ,) dopo l'ultimo spazio.
      if (dotCount > 0 && commaCount > 0) return null
      if (dotCount > 1 || commaCount > 1) return null
      val decSep = if (dotCount == 1) '.' else if (commaCount == 1) ',' else null
      val lastSpace = core.indexOfLast { it.isMetricSpace() || it == '\'' }
      val intPart: String
      val fracPart: String?
      if (decSep != null) {
        val decIdx = core.indexOf(decSep)
        if (decIdx < lastSpace) return null
        intPart = core.substring(0, decIdx)
        fracPart = core.substring(decIdx + 1)
      } else {
        intPart = core
        fracPart = null
      }
      val groups = intPart.split(' ', '\u00A0', '\u202F', '\'')
      if (!isValidGroupedInteger(groups)) return null
      val digits = groups.joinToString("")
      if (fracPart != null) "$digits.$fracPart" else digits
    }
    dotCount > 0 && commaCount > 0 -> {
      // Entrambi presenti: l'ultimo e' il separatore decimale, l'altro e' delle migliaia.
      val lastDot = core.lastIndexOf('.')
      val lastComma = core.lastIndexOf(',')
      val decSep: Char
      val grpSep: Char
      val decIdx: Int
      if (lastComma > lastDot) {
        if (commaCount > 1) return null
        decSep = ','
        grpSep = '.'
        decIdx = lastComma
      } else {
        if (dotCount > 1) return null
        decSep = '.'
        grpSep = ','
        decIdx = lastDot
      }
      val intPart = core.substring(0, decIdx)
      val fracPart = core.substring(decIdx + 1)
      if (fracPart.isEmpty() || fracPart.any { it == grpSep || it == decSep }) return null
      val groups = intPart.split(grpSep)
      if (!isValidGroupedInteger(groups)) return null
      "${groups.joinToString("")}.$fracPart"
    }
    else -> {
      // Un solo tipo di separatore (. oppure ,).
      val sep = if (dotCount > 0) '.' else ','
      val parts = core.split(sep)
      if (parts.size == 2) {
        val head = parts[0]
        val tail = parts[1]
        if (head.length > 1 && head[0] == '0') return null
        val symbols = DecimalFormatSymbols.getInstance(locale)
        val treatAsGrouping = tail.length == 3 && head.length in 1..3 && head != "0" &&
          (sep == symbols.groupingSeparator || (locale == Locale.ROOT && sep == '.'))
        if (treatAsGrouping) "$head$tail" else "$head.$tail"
      } else {
        // 2+ separatori dello stesso tipo: valido SOLO come separatore delle migliaia (gruppi da 3).
        // Scarta versioni ("1.2.0", "1.2.3"), date ("21.12.2026") e IP ("192.168.1.1").
        if (!isValidGroupedInteger(parts)) return null
        // Guardia IPv4 per 4 ottetti da 3 cifre senza prefisso/suffisso (es. "192.168.100.200").
        if (sep == '.' && parts.size == 4 && prefix.isBlank() && suffix.isBlank() &&
          parts.all { it.toIntOrNull()?.let { oct -> oct in 0..255 } == true }
        ) {
          return null
        }
        parts.joinToString("")
      }
    }
  }

  val base = normalized.toDoubleOrNull() ?: return null
  if (!base.isFinite()) return null
  val signed = if (negative) -base else base
  val scaled = signed * metricUnitScale(suffix)
  return if (scaled.isFinite()) scaled else signed
}

/**
 * A stepper-free numeric or textual value shown at the trailing edge of a settings row.
 *
 * iOS sets these in the secondary colour, never the accent: the value is information, and the row
 * itself is the thing you tap.
 *
 * R40-B4a · E7: le quantità numeriche scorrono dolcemente con [FluidNumericText]; testo generico, date,
 * orari e versioni restano `Text` statici.
 */
@Composable
fun FluidRowValue(
  text: String,
  modifier: Modifier = Modifier,
) {
  val locale = fluidFormatLocale()
  val numericValue = remember(text, locale) { animatedMetricQuantityValue(text, locale) }
  if (numericValue != null) {
    FluidNumericTextCore(
      text = text,
      value = numericValue,
      modifier = modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
      style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      softWrapOnOverflow = false,
      maxLinesOnOverflow = 1,
      overflow = TextOverflow.Ellipsis,
    )
  } else {
    Text(
      text = text,
      modifier = modifier,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** A hairline. 0.5dp is a real width on every screen the app runs on, and it is what iOS draws. */
@Composable
fun FluidHairline(
  modifier: Modifier = Modifier,
  startInset: Dp = 0.dp,
  color: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(start = startInset)
      .height(0.5.dp)
      .background(color),
  )
}

/** A circular dot, used to preview an accent colour in the picker. */
@Composable
fun FluidColorDot(
  color: Color,
  selected: Boolean,
  onClick: () -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  size: Dp = 30.dp,
) {
  val scheme = MaterialTheme.colorScheme
  val touchTargetSize = maxOf(48.dp, size + 10.dp)
  val ringAlpha by animateFloatAsState(
    targetValue = if (selected) 1f else 0f,
    animationSpec = FluidMotion.color(180),
    label = "dot ring",
  )
  Box(
    modifier = modifier
      .size(touchTargetSize)
      .semantics {
        contentDescription = label
        this.selected = selected
      }
      .fluidPressable(
        onClick = onClick,
        role = Role.RadioButton,
        feedback = FluidPressFeedback.Expand,
        // Una fila di pallini e' un selettore che puo' scorrere, e di fuori non ne ha: come un chip.
        grip = FluidPressGrip.YieldsToScroll,
      )
      .drawBehind {
        if (ringAlpha > 0.001f) {
          drawCircle(
            color = scheme.onSurface.copy(alpha = FluidSelectedRingAlpha * ringAlpha),
            radius = size.toPx() / 2f + 4.dp.toPx(),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
          )
        }
      },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .size(size)
        .clip(CircleShape)
        .background(color),
    )
  }
}

/** Final-state contrast is at least 3:1 on the light and dark app container surfaces. */
internal const val FluidSelectedRingAlpha = 0.55f

