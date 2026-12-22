package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.antigravity.fluidengine.ui.glass.quality.android.ObserveGlassWindow
import dev.antigravity.fluidengine.ui.glass.field.GlassPaintedScrim
import dev.antigravity.fluidengine.ui.glass.field.LocalGlassPaintedPanel
import dev.antigravity.fluidengine.ui.glass.field.glassPainted
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedPanelBody
import dev.antigravity.fluidengine.ui.glass.field.glassPaintedSeen
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A modal sheet.
 *
 * Material's sheet is kept underneath for the drag gesture, the predictive-back handling and the
 * accessibility wiring — all of which are genuinely hard to redo — but nothing it draws survives:
 * the corners are continuous and much larger, the grabber is a short capsule rather than Material's
 * wide bar, and the scrim is darker so the sheet reads as being in front of the app rather than
 * merely on top of it.
 *
 * **What it cannot do is glass.** `ModalBottomSheet` owns a separate platform window, and a separate
 * window cannot read the app's `GraphicsLayer` — so this falls back to [fluidStaticGlassSurface],
 * which paints gradients. That is a system boundary and not a defect, but it does mean a sheet is
 * now the one surface in the interface made of a different material from everything around it.
 * [FluidGlassModalPortal] lives inside the app's composition and does not have the problem.
 *
 * **So with a host it is the glass sheet (3.0, fase 9).** When the app has a [FluidGlassModalHost]
 * at its root (`LocalFluidGlassModalHostState`) this does not open a platform window at all: it asks
 * the host for the glass sheet ([FluidGlassModalPresentation.Sheet]) and the content stands on a
 * refracting pane instead of a painted copy, in the one material every other sheet has. What goes
 * with the window is what the window was: [sheetState] and [modifier] are ignored (the glass sheet
 * has its own drag, its own grabber and its own insets), and [showGrabber] is too — the glass sheet
 * always carries its grabber. On dismissal (the scrim, back, a drag down) the sheet leaves with the
 * animation of the host and **only then** calls [onDismissRequest], the order the platform sheet
 * kept: whoever takes it out of composition sooner loses the exit, and nothing else.
 *
 * Without a host there is nowhere to draw it, and it is the platform sheet it has always been — still
 * right for anything that genuinely needs its own window.
 */
@Deprecated(
  message = "Un pop-up in vetro deve stare dentro la composizione dell'app: usa " +
    "FluidGlassModalPortal, che rifrange la pagina invece di dipingerne una copia. FluidSheet " +
    "resta per i casi che hanno davvero bisogno di una finestra di piattaforma separata.",
  replaceWith = ReplaceWith("FluidGlassModalPortal"),
  level = DeprecationLevel.WARNING,
)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FluidSheet(
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  title: String? = null,
  showGrabber: Boolean = true,
  content: @Composable ColumnScope.() -> Unit,
) {
  // Un host nella radice: il foglio e' quello di vetro, dentro la composizione. Il ramo e' deciso da
  // quello che c'e' in scope e non cambia mentre il foglio e' aperto (l'host sta alla radice).
  if (LocalFluidGlassModalHostState.current != null) {
    FluidSheetInHost(
      onDismissRequest = onDismissRequest,
      title = title,
      content = content,
    )
    return
  }
  val sheetShape = ContinuousCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
  val darkSide = GlassDefaults.isDarkSurface()
  val page = fluidOpaqueThemeBackground(darkSide)
  // Il materiale del dipinto, con la regola di ogni altro vetro: sotto Android 13 e con `Classic` il foglio della 3.x,
  // intero (contenitore al 92%, scrim al 42%, il dipinto di prima, nessuna ombra). Mai un ibrido.
  val liquid = rememberPaintedGlassLiquid(LocalFluidGlassModel.current)
  // Il cursore dell'utente (giro di correzione di F2): il velo del dipinto lo segue come quello del foglio di vetro
  // vero.
  val preference = LocalFluidGlassPreference.current
  // Il vetro dipinto del foglio (F1B.5, `glass/field/GlassPaintedProfile.kt`): il corpo e' il colore pieno che il
  // foglio di vetro ha sopra la pagina del tema sotto lo scrim, e lo dipinge il contenitore, che copre anche la
  // maniglia. Prima il contenitore era la superficie al 92%: dal foglio si leggeva la pagina dietro, nitida.
  val accessibility = rememberGlassMaterialAccessibility().value
  val body = remember(page, darkSide, preference, accessibility) {
    glassPaintedPanelBody(page, darkSide, preference = preference, accessibility = accessibility)
  }
  val seen = remember(page, darkSide) { glassPaintedSeen(page, darkSide) }
  // Dove comincia il contenuto sotto la maniglia: il bordo dipinto sale fin li', alla cima vera del foglio.
  var contentTop by remember { mutableFloatStateOf(0f) }
  val bottomBleed = with(LocalDensity.current) { SheetBottomBleed.toPx() }
  ModalBottomSheet(
    onDismissRequest = onDismissRequest,
    // L'ombra del vetro, fuori dal ritaglio del foglio (il `modifier` sta prima della `Surface` del foglio). Non
    // segue lo scatto del gesto indietro predittivo, che Material applica dentro: si vede appena, sopra lo scrim.
    modifier = if (liquid) modifier.paintedSheetShadow(sheetState, sheetShape) else modifier,
    sheetState = sheetState,
    shape = sheetShape,
    // ModalBottomSheet owns a separate platform window, so it cannot sample a FluidScreen's
    // GraphicsLayer: the painted glass below stands in for it; the live-backdrop path remains
    // reserved for in-root overlays.
    containerColor = if (liquid) body else MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
    contentColor = MaterialTheme.colorScheme.onSurface,
    scrimColor = if (liquid) GlassPaintedScrim.color(darkSide) else Color.Black.copy(alpha = ClassicSheetScrimAlpha),
    tonalElevation = 0.dp,
    dragHandle = if (showGrabber) {
      { FluidGrabber() }
    } else {
      null
    },
    contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
  ) {
    ObserveGlassWindow()
    Column(
      modifier = if (liquid) {
        Modifier
          .fillMaxWidth()
          .onPlaced { contentTop = it.positionInParent().y }
          // Filo, riflesso e ombreggiatura sulla sagoma di tutto il foglio: dalla cima (sopra la maniglia) a oltre
          // il fondo, che sta a filo dello schermo e non ha bordo. Il corpo lo dipinge il contenitore.
          .glassPainted(
            shape = sheetShape,
            darkSide = darkSide,
            seen = seen,
            largeVeil = 1f,
            drawBody = false,
            extendTop = { contentTop },
            extendBottomPx = bottomBleed,
            preference = preference,
            accessibility = accessibility,
          )
      } else {
        // Il foglio di prima: il dipinto della 3.x sotto la maniglia (lo sceglie lo stesso `fluidStaticGlassSurface`).
        Modifier
          .fillMaxWidth()
          .fluidStaticGlassSurface(shape = sheetShape)
      },
    ) {
      // Un foglio sta davanti alla tab bar in alto della navigazione adattiva: le barre al suo interno non ne contano la
      // fascia (F6B.12).
      CompositionLocalProvider(LocalGlassPaintedPanel provides if (liquid) body else null, LocalFluidTopChromeBand provides 0.dp) {
        if (title != null) {
          Text(
            text = title,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
          )
        }
        content()
      }
    }
  }
}

/**
 * L'ombra del foglio dipinto, **dove sta il foglio** (F1B, chiusura).
 *
 * Il `modifier` di `ModalBottomSheet` sta prima dello spostamento con cui Material porta il foglio alla sua
 * altezza: un'ombra messa li' e basta si disegnava in cima alla finestra, grande quanto il foglio, ferma per
 * tutto il tempo in cui il foglio era aperto (visto sul tablet nella sessione finale di F1B). Qui il disegno
 * dell'ombra e' spostato dello scostamento del foglio, letto in disegno (segue il foglio fotogramma per
 * fotogramma senza ricomporre), e cio' che viene dopo nella catena, cioe' il foglio, e' riportato indietro
 * della stessa misura: resta dove Material lo mette.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.paintedSheetShadow(sheetState: SheetState, shape: Shape): Modifier {
  val offset = remember(sheetState) {
    {
      // `requireOffset` lancia finche' il foglio non ha una misura: fino ad allora l'ombra sta fuori schermo.
      val y = try {
        sheetState.requireOffset()
      } catch (_: IllegalStateException) {
        Float.NaN
      }
      if (y.isFinite()) y else SheetShadowAway
    }
  }
  return this
    .drawWithContent { translate(top = offset()) { this@drawWithContent.drawContent() } }
    .glassShadow(shape, GlassDefaults.panelOptics())
    .drawWithContent { translate(top = -offset()) { this@drawWithContent.drawContent() } }
}

/** Dove sta l'ombra del foglio dipinto finche' il foglio non ha una posizione: ben oltre il fondo di ogni schermo. */
private const val SheetShadowAway = 100_000f

/** Lo scrim del foglio di piattaforma col vetro di prima ([FluidGlassModel.Classic]): quello della 3.x. */
private const val ClassicSheetScrimAlpha = 0.42f

/**
 * Di quanto la sagoma dipinta del foglio scende oltre il suo fondo: piu' del filo, della riga chiara, dell'alone e
 * dell'ombreggiatura (7 dp di rientro, 22 di ombreggiatura), cosi' il fondo a filo dello schermo non ha un bordo.
 */
private val SheetBottomBleed = 48.dp

/**
 * Il foglio di [FluidSheet] nell'host: la presentazione `Sheet` del portale, per la durata della
 * composizione di chi lo chiama.
 *
 * Chi chiama [FluidSheet] ne ha il contratto "composto = aperto", e il portale vuole un `visible`:
 * il ponte e' uno stato locale. Alla richiesta di chiusura (scrim, indietro, trascinamento) lo stato
 * passa a "chiuso", il foglio esce con l'animazione dell'host, e **a uscita finita** si chiama
 * [onDismissRequest] — che e' l'ordine del foglio di piattaforma, e cio' che permette al chiamante di
 * togliere il foglio dalla composizione senza che l'uscita diventi un taglio. Se e' il chiamante a
 * toglierlo da solo (un tasto dentro il foglio che spegne il suo stato) il portale si ritira subito:
 * uscita secca, come la `Dialog` di prima.
 */
@Composable
private fun FluidSheetInHost(
  onDismissRequest: () -> Unit,
  title: String?,
  content: @Composable ColumnScope.() -> Unit,
) {
  val scope = rememberCoroutineScope()
  val currentDismiss by rememberUpdatedState(onDismissRequest)
  var open by remember { mutableStateOf(true) }

  FluidGlassModalPortal(
    visible = open,
    onDismissRequest = {
      // Una volta sola: lo scrim, indietro e il trascinamento possono arrivare nello stesso istante.
      if (open) {
        open = false
        scope.launch {
          delay(FluidSheetExitMillis)
          currentDismiss()
        }
      }
    },
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = title,
  ) {
    if (title != null) {
      Text(
        text = title,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp, vertical = 4.dp),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
      )
    }
    CompositionLocalProvider(LocalFluidTopChromeBand provides 0.dp) { content() }
  }
}

/**
 * Quanto aspetta [FluidSheetInHost] prima di dire al chiamante che il foglio e' chiuso: l'uscita del
 * foglio dell'host (dissolvenza di 240 ms, molla critica a 420) e' finita, o quasi, a questo punto.
 */
private const val FluidSheetExitMillis = 300L

/**
 * The grabber.
 *
 * 36 x 5, centred, at 18% of the text colour. Material's default is nearly twice as wide and sits in
 * a much taller strip, which is the first thing that gives a sheet away.
 */
@Composable
fun FluidGrabber(modifier: Modifier = Modifier) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .padding(top = 8.dp, bottom = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Box(
      modifier = Modifier
        .size(width = 36.dp, height = 5.dp)
        .clip(FluidCapsuleShape)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)),
    )
  }
}

/** One button in a [FluidAlert]. */
data class FluidAlertAction(
  val label: String,
  val onClick: () -> Unit,
  val emphasis: Emphasis = Emphasis.Normal,
  val enabled: Boolean = true,
) {
  enum class Emphasis { Normal, Preferred, Destructive }
}

/** Dove entra il fuoco all'apertura di un avviso con contenuto, anche dopo una ricreazione. */
@Immutable
class FluidAlertInitialFocus private constructor() {
  companion object {
    /** L'avviso attende un tocco o il Tab. Di serie in [FluidAlert]. */
    val Card = FluidAlertInitialFocus()

    /** Il primo controllo che accetta il fuoco, per esempio il campo di [FluidPromptAlert]. */
    val FirstControl = FluidAlertInitialFocus()
  }
}

// Il richiedente precede il modificatore della card. Se manca un bersaglio proprio,
// il gruppo inoltra la richiesta al primo controllo. Gli avvisi di soli comandi restano invariati.
private fun Modifier.alertTarget(initialFocus: FluidAlertInitialFocus, hasContent: Boolean): Modifier =
  if (hasContent && initialFocus == FluidAlertInitialFocus.Card) focusable() else this

/**
 * Dialogo di avviso moderno (4.0, F8.136).
 *
 * Pannello in vetro liquido con angoli perfettamente concentrici (`38 dp` esterni = `14 dp` di margine +
 * `24 dp` di raggio delle capsule alte `48 dp`), testata pulita allineata a inizio riga (RTL-aware) e tasti
 * a capsula con finitura tattile leggermente tridimensionale e contrasto garantito >= 4,5:1 su `Normal`,
 * `Preferred` e `Destructive`.
 *
 * Due scelte corte stanno affiancate a pari larghezza; tre o più scelte, etichette lunghe o testo al 200%
 * si impilano automaticamente in colonna senza troncature né flicker.
 *
 * **Dentro l'host (3.0+).** Con un [FluidGlassModalHost] in scope l'avviso non apre una finestra di
 * piattaforma: sta nell'host su vetro vero (`panelOptics`), entra con scala `0,92 → 1,0` a molla morbida ed
 * esce con `1,0 → 0,97` in `150 ms` anche dopo la rimozione dalla composizione. Senza host, o con [inHost]
 * falso, usa la `Dialog` di piattaforma con lo stesso identico layout e vetro dipinto.
 *
 * @param initialFocus con un contenuto, [FluidAlertInitialFocus.Card] attende il tocco o il Tab.
 *   Per scrivere subito, metti il campo per primo e passa [FluidAlertInitialFocus.FirstControl].
 * @param inHost falso per restare nella finestra di piattaforma anche con l'host. Dalla 3.0.
 * @param dismissOnClickOutside vero di serie: un tocco fuori dall'avviso chiama [onDismissRequest].
 *   Con falso il tocco fuori non chiude l'avviso (nella finestra di piattaforma e nell'host), mentre
 *   Indietro continua sempre a chiamare [onDismissRequest] (R39.2 · P-141).
 */
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, source = null, content = content,
  initialFocus = initialFocus, dismissOnClickOutside = dismissOnClickOutside,
)

/** Un avviso che prende il posto di [source] mentre chiede una decisione e vi rientra al congedo. */
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource?,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
) = FluidAlert(
  onDismissRequest = onDismissRequest,
  title = title,
  icon = null,
  modifier = modifier,
  message = message,
  actions = actions,
  inHost = inHost,
  source = source,
  content = content,
  initialFocus = initialFocus,
  dismissOnClickOutside = dismissOnClickOutside,
)

/** Un avviso moderno con icona opzionale in testa (4.0, F8.136). */
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  icon: ImageVector?,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
) {
  val card = modifier.alertTarget(initialFocus, content != null)
  val host = LocalFluidGlassModalHostState.current
  if (inHost && host != null) {
    FluidAlertInHost(
      host = host,
      onDismissRequest = onDismissRequest,
      spec = FluidAlertSpec(
        title = title,
        message = message,
        actions = actions,
        content = content,
        modifier = card,
        icon = icon,
        dismissOnClickOutside = dismissOnClickOutside,
      ),
      source = source,
    )
    return
  }
  FluidAlertDialog(
    onDismissRequest, title, card, message, actions, content,
    icon = icon, dismissOnClickOutside = dismissOnClickOutside,
  )
}

/** L'avviso compare quando [item] è presente. Il dato mostrato resta disponibile durante l'uscita. */
@Composable
fun <T : Any> FluidAlert(
  item: T?,
  onDismissRequest: () -> Unit,
  title: (T) -> String,
  modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null,
  actions: (T) -> List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.(T) -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
) {
  var lastItem by remember { mutableStateOf(item) }
  if (item != null) lastItem = item
  val shown = lastItem ?: return
  val spec = FluidAlertSpec(
    title(shown), message?.invoke(shown), actions(shown),
    content?.let { body -> { body(shown) } }, modifier.alertTarget(initialFocus, content != null),
    dismissOnClickOutside = dismissOnClickOutside,
  )
  val host = LocalFluidGlassModalHostState.current
  if (inHost && host != null) {
    FluidAlertInHost(host, onDismissRequest, spec, source, visible = item != null)
  } else if (item != null) {
    FluidAlertDialog(
      onDismissRequest, spec.title, spec.modifier, spec.message, spec.actions, spec.content,
      dismissOnClickOutside = dismissOnClickOutside,
    )
  }
}

// Anche FluidAlert(…) { … } resta valido. Il corpo è obbligatorio qui, così le chiamate
// senza contenuto e quelle con content = … scelgono sempre le firme sopra.
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
  body: (@Composable ColumnScope.() -> Unit),
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, source, body, initialFocus, dismissOnClickOutside,
)

@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  icon: ImageVector?,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
  body: (@Composable ColumnScope.() -> Unit),
) = FluidAlert(
  onDismissRequest, title, icon, modifier, message, actions, inHost, source, body, initialFocus, dismissOnClickOutside,
)

@Composable
fun <T : Any> FluidAlert(
  item: T?,
  onDismissRequest: () -> Unit,
  title: (T) -> String,
  modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null,
  actions: (T) -> List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
  body: (@Composable ColumnScope.(T) -> Unit),
) = FluidAlert(
  item, onDismissRequest, title, modifier, message, actions, inHost, source, body, initialFocus, dismissOnClickOutside,
)

// Firme R39.1 (senza dismissOnClickOutside) mantenute per i binari gia' compilati.
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, content, initialFocus, dismissOnClickOutside = true,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource?,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, source, content, initialFocus, dismissOnClickOutside = true,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  icon: ImageVector?,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
) = FluidAlert(
  onDismissRequest, title, icon, modifier, message, actions, inHost, source, content, initialFocus, dismissOnClickOutside = true,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun <T : Any> FluidAlert(
  item: T?,
  onDismissRequest: () -> Unit,
  title: (T) -> String,
  modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null,
  actions: (T) -> List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.(T) -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
) = FluidAlert(
  item, onDismissRequest, title, modifier, message, actions, inHost, source, content, initialFocus, dismissOnClickOutside = true,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  body: (@Composable ColumnScope.() -> Unit),
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, source, initialFocus, dismissOnClickOutside = true, body = body,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  icon: ImageVector?,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  body: (@Composable ColumnScope.() -> Unit),
) = FluidAlert(
  onDismissRequest, title, icon, modifier, message, actions, inHost, source, initialFocus, dismissOnClickOutside = true, body = body,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun <T : Any> FluidAlert(
  item: T?,
  onDismissRequest: () -> Unit,
  title: (T) -> String,
  modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null,
  actions: (T) -> List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  body: (@Composable ColumnScope.(T) -> Unit),
) = FluidAlert(
  item, onDismissRequest, title, modifier, message, actions, inHost, source, initialFocus, dismissOnClickOutside = true, body = body,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  content: (@Composable ColumnScope.() -> Unit)? = null,
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, content, FluidAlertInitialFocus.Card,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource?,
  content: (@Composable ColumnScope.() -> Unit)? = null,
) = FluidAlert(
  onDismissRequest, title, modifier, message, actions, inHost, source, content, FluidAlertInitialFocus.Card,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  icon: ImageVector?,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.() -> Unit)? = null,
) = FluidAlert(
  onDismissRequest, title, icon, modifier, message, actions, inHost, source, content, FluidAlertInitialFocus.Card,
)

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun <T : Any> FluidAlert(
  item: T?,
  onDismissRequest: () -> Unit,
  title: (T) -> String,
  modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null,
  actions: (T) -> List<FluidAlertAction>,
  inHost: Boolean = true,
  source: FluidTransitionSource? = null,
  content: (@Composable ColumnScope.(T) -> Unit)? = null,
) = FluidAlert(
  item, onDismissRequest, title, modifier, message, actions, inHost, source, content, FluidAlertInitialFocus.Card,
)

/**
 * L'avviso nell'host: una voce dell'host che dura quanto la composizione del chiamante, e un po' di
 * piu' — al `onDispose` si ritira (`retire`) invece di sparire, e la toglie il layer a uscita finita.
 */
@Composable
internal fun FluidAlertInHost(
  host: FluidGlassModalHostState,
  onDismissRequest: () -> Unit,
  spec: FluidAlertSpec,
  source: FluidTransitionSource? = null,
  /** Null: il chiamante governa l'avviso montando e smontando il composable. */
  visible: Boolean? = null,
) {
  val entry = rememberFluidGlassModalEntry()
  SideEffect {
    if (visible != false) {
      entry.alert = spec
      entry.paneTitle = spec.title
      entry.source = source
      entry.dismissOnClickOutside = spec.dismissOnClickOutside
    }
    entry.onDismissRequest = onDismissRequest
    if (visible != null) {
      if (visible && !entry.visible) entry.openedAt = host.nextSequence()
      entry.visible = visible
    }
  }
  DisposableEffect(host, entry) {
    // Prima della registrazione, non dopo: il layer sceglie che cosa disegnare da `alert`, e una voce
    // registrata senza sarebbe per un fotogramma un pop-up vuoto.
    entry.alert = spec
    entry.source = source
    entry.presentation = FluidGlassModalPresentation.Popover
    entry.onDismissRequest = onDismissRequest
    entry.paneTitle = spec.title
    entry.dismissOnClickOutside = spec.dismissOnClickOutside
    entry.retiring = false
    if (visible == null) {
      entry.openedAt = host.nextSequence()
      entry.visible = true
    }
    host.register(entry)
    onDispose { host.retire(entry) }
  }
}

@Composable
internal fun FluidAlertDialog(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier,
  message: String?,
  actions: List<FluidAlertAction>,
  content: (@Composable ColumnScope.() -> Unit)?,
  icon: ImageVector? = null,
  forceStackActions: Boolean = false,
  dismissOnClickOutside: Boolean = true,
) {
  val scheme = MaterialTheme.colorScheme
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val scaleProgress = remember { Animatable(if (reducedMotion) 1f else 0f, 0.001f) }
  val alpha = remember { Animatable(0f, 0.001f) }
  // F8.136 / F8.136d: entrata 0,92 → 1,0 con molla morbida (omega=16, zeta=0,6) e dissolvenza 200 ms CSS ease-out;
  // con reducedMotion solo fade secco senza scala.
  LaunchedEffect(reducedMotion) {
    if (reducedMotion) {
      scaleProgress.snapTo(1f)
      alpha.animateTo(1f, FluidMotion.reducedFade())
    } else {
      launch { alpha.animateTo(1f, FluidMotion.dialogFadeIn()) }
      scaleProgress.animateTo(1f, FluidMotion.dialogEnter())
    }
  }

  // I tasti restano sempre visibili in fondo; se il messaggio o il contenuto è alto, scorre solo il corpo.
  val density = LocalDensity.current
  val containerSize = LocalWindowInfo.current.containerSize
  val windowWidth = with(density) { containerSize.width.toDp() }
  val windowHeight = with(density) { containerSize.height.toDp() }
  val dialogWidth = if (containerSize.width > 0) {
    fluidAlertResolvedWidth(windowWidth, hasContent = content != null)
  } else {
    fluidAlertMaxWidth(hasContent = content != null)
  }
  val maxHeightModifier = if (containerSize.height > 0) {
    Modifier.heightIn(max = windowHeight * FluidAlertDefaults.MaxHeightFraction)
  } else {
    Modifier
  }

  val darkSide = GlassDefaults.isDarkSurface()
  val page = fluidOpaqueThemeBackground(darkSide)
  // Come il foglio: con `Classic` (e sotto Android 13) l'avviso della 3.x, col velo di piattaforma della `Dialog`.
  val liquid = rememberPaintedGlassLiquid(LocalFluidGlassModel.current)
  // Il cursore dell'utente, come nel foglio.
  val preference = LocalFluidGlassPreference.current
  val seen = remember(page, darkSide) { glassPaintedSeen(page, darkSide) }
  Dialog(
    onDismissRequest = onDismissRequest,
    properties = DialogProperties(
      dismissOnBackPress = true,
      dismissOnClickOutside = dismissOnClickOutside,
      usePlatformDefaultWidth = false,
    ),
  ) {
    ObserveGlassWindow()
    val accessibility = rememberGlassMaterialAccessibility().value
    val body = remember(page, darkSide, preference, accessibility) {
      glassPaintedPanelBody(page, darkSide, preference = preference, accessibility = accessibility)
    }
    // Lo scrim dei pannelli dipinti (F1B.5): lo stesso nero del foglio di piattaforma e dei modali di vetro, al
    // posto del velo di piattaforma della `Dialog`.
    val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
    // Il velo di piattaforma della finestra com'era prima che lo toccassimo: letto in composizione, alla prima, prima
    // di ogni `SideEffect`. Con `Classic` si rimette quello, anche se il modello cambia con la `Dialog` aperta (C, R12).
    val platformDim = remember(dialogWindow) { dialogWindow?.attributes?.dimAmount }
    SideEffect {
      val window = dialogWindow ?: return@SideEffect
      window.setDimAmount(paintedDialogDim(liquid, darkSide, platformDim ?: window.attributes.dimAmount))
    }
    val alertShape = FluidAlertDefaults.PanelShape
    // La finestra separata ha un albero del fuoco proprio. Chiedilo qui una sola volta,
    // quando il contenuto è montato, mai al ritorno da Indietro o dopo una modifica del testo.
    val card = if (content == null) modifier else {
      val requester = remember { FocusRequester() }
      LaunchedEffect(Unit) { runCatching { requester.requestFocus() } }
      Modifier.focusRequester(requester).then(modifier).focusGroup()
    }
    Column(
      modifier = card
        .graphicsLayer {
          val s = fluidAlertEnterScaleAt(scaleProgress.value)
          scaleX = s
          scaleY = s
          this.alpha = alpha.value.coerceIn(0f, 1f)
        }
        // L'ombra del vetro, fuori dal ritaglio. Il layer qui sopra scala un dipinto, non un vetro: si puo'.
        .then(if (liquid) Modifier.glassShadow(alertShape, GlassDefaults.panelOptics()) else Modifier)
        .width(dialogWidth)
        .then(maxHeightModifier)
        // F8.136: dichiara la sagoma esterna concentrica (38 dp) ai tasti a capsula (24 dp a 14 dp di margine).
        .fluidContainerShape(alertShape)
        // F7.35: un tasto premuto e trascinato resta dentro l'avviso.
        .fluidPressClip(alertShape)
        .clip(alertShape)
        // Dialog is another platform window: use the painted glass (F1B.5, the same material as the
        // glass alert in the host, painted) rather than pretending the screen's live sample can
        // cross that boundary. With `Classic`, the painted glass of 3.x over its 92% fill.
        .then(
          if (liquid) {
            Modifier.glassPainted(
              shape = alertShape,
              darkSide = darkSide,
              seen = seen,
              largeVeil = 1f,
              preference = preference,
              accessibility = accessibility,
            )
          } else {
            Modifier
              .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f))
              .fluidStaticGlassSurface(shape = alertShape)
          },
        ),
    ) {
      // Il contenuto dell'app sta sulla card, non sulla pagina del chiamante (3.0.1): `FluidAlertPanelContent`
      // fornisce `LocalContentColor = onSurface`, e qui un vetro dipinto dentro sa di stare sul corpo dell'avviso.
      CompositionLocalProvider(LocalGlassPaintedPanel provides if (liquid) body else null) {
        FluidAlertPanelContent(
          title = title,
          message = message,
          icon = icon,
          actions = actions,
          forceStackActions = forceStackActions,
          showHeader = !forceStackActions || title.isNotBlank() || icon != null || !message.isNullOrBlank() || content != null,
          onActionClick = { index -> actions.getOrNull(index)?.onClick?.invoke() },
          content = content,
        )
      }
    }
  }
}

/**
 * Il velo della `Dialog` di [FluidAlert] fuori dall'host: lo scrim dei pannelli dipinti col materiale nuovo, il velo di
 * piattaforma [platformDim] (quello che la finestra aveva) col vetro di prima.
 */
internal fun paintedDialogDim(liquid: Boolean, darkSide: Boolean, platformDim: Float): Float =
  if (liquid) GlassPaintedScrim.alpha(darkSide) else platformDim
