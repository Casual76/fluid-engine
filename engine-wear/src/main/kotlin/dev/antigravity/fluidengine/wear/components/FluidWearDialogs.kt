package dev.antigravity.fluidengine.wear.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassSurface
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.glass.FluidGlassDisc
import dev.antigravity.fluidengine.wear.glass.FluidWearGlass
import dev.antigravity.fluidengine.wear.glass.fluidGlassBurst
import dev.antigravity.fluidengine.wear.glass.rememberFluidGlassBurstState
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens
import kotlinx.coroutines.delay

/** I valori di serie dei dialoghi dell'orologio. */
object FluidWearDialogDefaults {
  /**
   * Quanto resta aperto [FluidWearSuccessDialog] prima di chiudersi da solo: quattro secondi, come
   * `SuccessConfirmationDialog` di Wear M3 (`ConfirmationDialogDefaults.DurationMillis`).
   */
  const val SuccessDurationMillis: Long = 4_000L
}

/**
 * R39 · FY-71. Il dialogo di conferma dell'orologio: un titolo, un testo se serve, e due tasti rotondi di vetro, la spunta
 * che conferma e la croce che rinuncia. Prende il posto di `AlertDialog` di Wear M3 nello stile Fluid.
 *
 * **Non dipende dai dialoghi di Wear M3**: è una finestra a tutto schermo (`androidx.compose.ui.window.Dialog`) col vetro
 * e i colori di `FluidWearTheme`, e per chiudersi con lo scorrimento a destra usa solo il `BasicSwipeToDismissBox` della
 * libreria di base di Wear. Si chiude anche col tasto Indietro, con la croce e con l'azione «Chiudi» di TalkBack: tutte
 * chiamano [onDismissRequest].
 *
 * **Il dialogo non si chiude da solo.** [onConfirm] e [onDismissRequest] sono quello che l'app deve fare: chi conferma
 * porta anche [show] a falso, come con ogni dialogo di Wear. La spunta chiama [onConfirm] e basta; la croce, lo
 * scorrimento e Indietro chiamano [onDismissRequest] e basta.
 *
 * **Per TalkBack** i due tasti sono bottoni col nome di [confirmLabel] e [cancelLabel] (sullo schermo hanno il segno, non la
 * parola: su un cerchio da 200 dp due parole affiancate non ci stanno), e il pannello ha come titolo [title], che viene
 * annunciato all'apertura. Ogni tasto ha un bersaglio di almeno 48 dp.
 *
 * Titolo, frase e tasti scorrono insieme con il dito o la ghiera, anche con testo grande. Quando non ci sta tutto, sul
 * bordo destro c'è l'indicatore di scorrimento di Wear, fin dall'apertura: dice che c'è altro sotto, di solito i tasti.
 *
 * @param show falso: non disegna niente.
 * @param onDismissRequest chiamata dalla croce, dallo scorrimento a destra, da Indietro e dall'azione «Chiudi».
 * @param title il titolo completo.
 * @param onConfirm chiamata dalla spunta.
 * @param text una frase facoltativa sotto il titolo, senza limite di righe.
 * @param icon un'icona sopra il titolo (24 dp). Senza, il titolo sta da solo.
 * @param destructive vero: la spunta ha il colore dell'errore (un'azione che cancella e non si annulla).
 * @param confirmLabel il nome della spunta; di serie «Conferma» / «Confirm» ([FluidWearStrings.confirm]).
 * @param cancelLabel il nome della croce; di serie «Annulla» / «Cancel» ([FluidWearStrings.cancel]).
 */
@Composable
fun FluidWearConfirmDialog(
  show: Boolean,
  onDismissRequest: () -> Unit,
  title: String,
  onConfirm: () -> Unit,
  modifier: Modifier = Modifier,
  text: String? = null,
  icon: (@Composable () -> Unit)? = null,
  destructive: Boolean = false,
  confirmLabel: String = LocalFluidWearStrings.current.confirm,
  cancelLabel: String = LocalFluidWearStrings.current.cancel,
) {
  FluidWearDialogHost(show = show, onDismissRequest = onDismissRequest, modifier = modifier, paneTitle = title) {
    val scheme = MaterialTheme.colorScheme
    val accent = fluidWearConfirmAccent(scheme, destructive)
    val backdrop = rememberEmptyGlassBackdrop()
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(focus) { focus.requestFocus() }
    Column(
      modifier = Modifier
        .rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus)
        .verticalScroll(scroll)
        .padding(horizontal = DialogPaddingHorizontal, vertical = DialogPaddingVertical),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (icon != null) {
        Box(Modifier.size(FluidWearDimens.IconMedium), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(GapSmall))
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = scheme.onSurface,
        textAlign = TextAlign.Center,
      )
      if (!text.isNullOrEmpty()) {
        Spacer(Modifier.height(GapSmall))
        Text(
          text = text,
          style = MaterialTheme.typography.bodySmall,
          color = scheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
      Spacer(Modifier.height(GapLarge))
      Row(horizontalArrangement = Arrangement.spacedBy(ButtonGap), verticalAlignment = Alignment.CenterVertically) {
        // A sinistra la rinuncia, a destra la conferma: come l'AlertDialog di Wear.
        FluidGlassDisc(
          onClick = onDismissRequest,
          backdrop = backdrop,
          contentDescription = cancelLabel,
          size = FluidWearDimens.DiscMedium,
          haptic = FluidHapticEvent.Tap,
        ) { Icon(imageVector = CloseGlyph, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconMedium)) }
        FluidGlassDisc(
          onClick = onConfirm,
          backdrop = backdrop,
          contentDescription = confirmLabel,
          size = FluidWearDimens.DiscMedium,
          haptic = FluidHapticEvent.Confirm,
          tint = FluidWearGlass.tint(accent = accent),
          contentColor = accent,
        ) { Icon(imageVector = CheckGlyph, contentDescription = null, modifier = Modifier.size(FluidWearDimens.IconMedium)) }
      }
    }
    if (scroll.canScrollForward || scroll.canScrollBackward) ScrollIndicator(state = scroll, modifier = Modifier.align(Alignment.CenterEnd))
  }
}

/**
 * R39 · FY-71. Il dialogo di successo dell'orologio: un disco di vetro con un segno di spunta (o la tua [icon]) e il
 * [message] sotto, che **si chiude da solo** dopo [durationMillis]. Prende il posto di `SuccessConfirmationDialog` di Wear M3
 * nello stile Fluid, e come quello non dipende da altri dialoghi: finestra a tutto schermo, vetro e colori di
 * `FluidWearTheme`.
 *
 * Da solo vuol dire che chiama [onDismissRequest] allo scadere del tempo, non che porta [show] a falso: lo fa chi lo usa. Se
 * chi lo usa lo chiude prima, il conto si ferma; riaperto, riparte da zero. Si chiude prima anche con lo scorrimento a
 * destra, con Indietro e con l'azione «Chiudi» di TalkBack.
 *
 * **Si vede e si sente.** Il disco entra da un po' più piccolo e sfumato (`FluidMotion.snappy`) e un lampo di luce parte dal
 * suo centro (`FluidGlassBurst`). Col movimento ridotto (la scala di animazione a zero) e in ambient non anima e non lampeggia:
 * compare finito. Dopo l'entrata non disegna più niente fino alla chiusura. **TalkBack** annuncia il messaggio appena
 * compare (`liveRegion = Polite`).
 *
 * @param show falso: non disegna niente, e il conto non gira.
 * @param onDismissRequest chiamata allo scadere di [durationMillis], dallo scorrimento, da Indietro e dall'azione «Chiudi».
 * @param message la frase sotto il disco (tre righe al massimo); di serie «Fatto» / «Done» ([FluidWearStrings.done]).
 * @param icon il segno dentro il disco (30 dp, nel colore dell'accento); di serie una spunta.
 * @param durationMillis dopo quanto si chiude: di serie [FluidWearDialogDefaults.SuccessDurationMillis], quattro secondi.
 */
@Composable
fun FluidWearSuccessDialog(
  show: Boolean,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  message: String = LocalFluidWearStrings.current.done,
  icon: (@Composable () -> Unit)? = null,
  durationMillis: Long = FluidWearDialogDefaults.SuccessDurationMillis,
) {
  val currentDismiss by rememberUpdatedState(onDismissRequest)
  // Dentro il `if`: il conto vive finché il dialogo è aperto, si ferma se lo si chiude, e riparte da zero se si riapre.
  if (show) {
    LaunchedEffect(durationMillis) {
      delay(durationMillis)
      currentDismiss()
    }
  }
  FluidWearDialogHost(show = show, onDismissRequest = onDismissRequest, modifier = modifier, paneTitle = null) {
    val scheme = MaterialTheme.colorScheme
    val still = LocalFluidMotionPolicy.current.reducedMotion || LocalFluidWearAmbient.current.isAmbient
    // 0 → 1: quanto il disco è entrato. Fermo (movimento ridotto, ambient) parte da 1 e non si muove mai.
    val entered = remember { Animatable(if (still) 1f else 0f) }
    val burst = rememberFluidGlassBurstState()
    LaunchedEffect(still) {
      if (still) {
        entered.snapTo(1f)
      } else {
        burst.fire()
        entered.animateTo(1f, FluidMotion.snappy())
      }
    }
    val startScale = fluidWearDialogScale(still)
    Column(
      modifier = Modifier.padding(horizontal = DialogPaddingHorizontal, vertical = DialogPaddingVertical),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier
          .graphicsLayer {
            val progress = entered.value
            val scale = startScale + (1f - startScale) * progress
            scaleX = scale
            scaleY = scale
            alpha = progress
          }
          .size(FluidWearDimens.DiscLarge)
          .glassSurface(
            state = rememberEmptyGlassBackdrop(),
            tint = FluidWearGlass.tint(accent = scheme.primary),
            shape = FluidCapsuleShape,
            role = GlassRole.Floating,
            optics = FluidWearGlass.Optics,
          )
          .fluidGlassBurst(burst, onDarkSurface = GlassDefaults.isDarkSurface(), enabled = !still),
        contentAlignment = Alignment.Center,
      ) {
        if (icon != null) {
          Box(Modifier.size(FluidWearDimens.IconLarge), contentAlignment = Alignment.Center) { icon() }
        } else {
          Icon(
            imageVector = CheckGlyph,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(FluidWearDimens.IconLarge),
          )
        }
      }
      Spacer(Modifier.height(GapLarge))
      Text(
        text = message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.titleMedium,
        color = scheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = TitleMaxLines,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * La finestra di un dialogo dell'orologio: a tutto schermo, sul nero del tema, con lo scorrimento a destra che chiude (il
 * `BasicSwipeToDismissBox` della libreria di base, non i dialoghi di Material 3) e l'azione «Chiudi» per TalkBack. Il
 * contenuto sta al centro.
 */
@Composable
private fun FluidWearDialogHost(
  show: Boolean,
  onDismissRequest: () -> Unit,
  modifier: Modifier,
  paneTitle: String?,
  content: @Composable BoxScope.() -> Unit,
) {
  if (!show) return
  val currentDismiss by rememberUpdatedState(onDismissRequest)
  val background = MaterialTheme.colorScheme.background
  Dialog(
    onDismissRequest = { currentDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    BasicSwipeToDismissBox(onDismissed = { currentDismiss() }, modifier = Modifier.fillMaxSize()) { isBackground ->
      // Sotto non c'è niente da mostrare: mentre si scorre, a vedersi è la schermata dell'app che sta dietro la finestra.
      if (!isBackground) {
        Box(
          modifier = modifier
            .fillMaxSize()
            .background(background)
            .testTag(FluidWearDialogTag)
            .semantics {
              if (paneTitle != null) this.paneTitle = paneTitle
              dismiss {
                currentDismiss()
                true
              }
            },
          contentAlignment = Alignment.Center,
          content = content,
        )
      }
    }
  }
}

/** La spunta, disegnata qui (nessun set di icone), più marcata di quella di una riga: sta dentro un disco. */
private val CheckGlyph: ImageVector by lazy {
  glyph("FluidWearCheck", "M4.5,12.5 L9.5,17.5 L19.5,6.5")
}

/** La croce di chi rinuncia. */
private val CloseGlyph: ImageVector by lazy {
  glyph("FluidWearClose", "M6.5,6.5 L17.5,17.5 M17.5,6.5 L6.5,17.5")
}

private fun glyph(name: String, path: String): ImageVector =
  ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    .apply {
      addPath(
        pathData = PathParser().parsePathString(path).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2.4f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      )
    }.build()

/** Il marchio del pannello del dialogo, per le prove. */
internal const val FluidWearDialogTag = "fluid-wear-dialog"

/** La scala da cui entra il disco del successo: un po' meno di 1, e esattamente 1 col movimento ridotto (solo la sfumatura è decorazione, e a riposo non c'è). */
internal fun fluidWearDialogScale(reducedMotion: Boolean): Float = if (reducedMotion) 1f else EnterScale

/** Il colore della spunta di conferma: l'errore se cancella, l'accento altrimenti. */
internal fun fluidWearConfirmAccent(scheme: ColorScheme, destructive: Boolean): Color =
  if (destructive) scheme.error else scheme.primary

private const val EnterScale = 0.8f
private const val TitleMaxLines = 3
private val DialogPaddingHorizontal = 24.dp
private val DialogPaddingVertical = 30.dp
private val GapSmall = 4.dp
private val GapLarge = 12.dp
private val ButtonGap = 14.dp
