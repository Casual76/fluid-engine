package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import kotlin.math.abs
import kotlin.math.min

// Il foglio di vetro con i detent (4.0, piano «iOS in Android», F5B.2): l'API che ricalca `sheet` +
// `presentationDetents` di SwiftUI, e la logica pura del suo moto. Il disegno sta in `FluidGlassModalSheet.kt`,
// che l'host chiama per ogni foglio: questo file dichiara, quello disegna.

/**
 * Un'altezza di riposo di un [FluidGlassSheet] (in SwiftUI `PresentationDetent`).
 *
 * Le altezze si risolvono sulla finestra: [Large] arriva fin sotto la barra di stato, [Medium] è circa metà dello
 * schermo, [Fraction] è una frazione di [Large], [Height] un'altezza fissa. Un'altezza oltre [Large] vale [Large].
 */
@Immutable
sealed class FluidSheetDetent {
  /** Circa metà dello schermo: il 52% della finestra, come il foglio di Apple misurato (WWDC25 323, f12203). */
  data object Medium : FluidSheetDetent()

  /** Tutta l'altezza: il foglio diventa opaco e si attacca ai bordi. È il detent di serie, come in SwiftUI. */
  data object Large : FluidSheetDetent()

  /** Una frazione dell'altezza di [Large], fra 0 e 1. */
  data class Fraction(val fraction: Float) : FluidSheetDetent()

  /** Un'altezza fissa del foglio, dal suo bordo alto al fondo dello schermo. */
  data class Height(val height: Dp) : FluidSheetDetent()

  companion object {
    /**
     * R6-C3 · Un detent in uno stato salvabile (`rememberSaveable(stateSaver = FluidSheetDetent.Saver)`), come testo:
     * il **tipo** e il suo valore, non la sua posizione fra i detent. La posizione cambia quando la finestra cambia forma
     * (ruotando, `Medium` passa sotto un `Height(200.dp)`); il detent resta lui. È come il foglio stesso salva il suo
     * detent di riposo, e come la mappa di `engine-map` salva quello del suo foglio.
     */
    val Saver: Saver<FluidSheetDetent, String> = Saver(
      save = { fluidSheetDetentKey(it) },
      restore = { fluidSheetDetentOfKey(it) },
    )
  }
}

/** R6-C3 · Il testo di un detent per lo stato salvato: `medium`, `large`, `fraction:0.5`, `height:200.0` (dp). */
internal fun fluidSheetDetentKey(detent: FluidSheetDetent): String = when (detent) {
  FluidSheetDetent.Medium -> "medium"
  FluidSheetDetent.Large -> "large"
  is FluidSheetDetent.Fraction -> "fraction:${detent.fraction}"
  is FluidSheetDetent.Height -> "height:${detent.height.value}"
}

/** Il detent di [key] ([fluidSheetDetentKey]); null per un testo che non è un detent. */
internal fun fluidSheetDetentOfKey(key: String): FluidSheetDetent? = when {
  key == "medium" -> FluidSheetDetent.Medium
  key == "large" -> FluidSheetDetent.Large
  key.startsWith("fraction:") -> key.removePrefix("fraction:").toFloatOrNull()?.let { FluidSheetDetent.Fraction(it) }
  key.startsWith("height:") -> key.removePrefix("height:").toFloatOrNull()?.let { FluidSheetDetent.Height(it.dp) }
  else -> null
}

/**
 * Come un [FluidGlassSheet] entra e se ne va.
 *
 * [Slide] sale dal basso con la molla del foglio. [CrossFade] compare in dissolvenza sopra il contenuto, al suo posto
 * (iOS 27, `navigationTransition(.crossFade)`): Apple lo documenta ma non lo mostra in nessun video, quindi tempi e
 * curva sono quelli della molla del foglio letti come opacità, a occhio (F5B.2, 2026-11-18).
 */
enum class FluidSheetTransition { Slide, CrossFade }

/**
 * Un foglio di vetro con detent, maniglia e chiusura col dito (in SwiftUI `sheet` + `presentationDetents` +
 * `presentationDragIndicator`).
 *
 * **Vetro a mezza altezza, opaco a tutta altezza.** A un detent parziale il foglio è una lastra di vetro staccata dai
 * bordi (pochi dp di rientro) con gli angoli bassi concentrici a quelli dello schermo: la pagina si intravede attorno.
 * Salendo verso [FluidSheetDetent.Large] il rientro si chiude e un velo del colore della pagina cresce fino a opaco, in
 * continuo con l'altezza (non a scatto) e con un piccolo ritardo nel tempo, così il bianco arriva subito dopo il foglio:
 * a tutta altezza il foglio è una pagina attaccata ai bordi. È ciò che fa il foglio di iOS 26 (WWDC25 323, 6:47: vetro a
 * metà e per tutta la salita, bianco e a filo in cima).
 *
 * **I detent li decide il dito.** Il foglio segue il dito al pixel, anche fra un detent e l'altro; al rilascio va al
 * detent più vicino a dove lo porterebbe lo slancio, con una molla che supera appena (R4 B8). Sotto il detent più basso
 * il foglio scende intero e si chiude oltre una soglia o con un colpo verso il basso. Uno scorrimento verso l'alto del
 * contenuto, finché il foglio non è al detent più alto, alza il foglio invece di scorrere la lista; verso il basso,
 * quando la lista è in cima, lo abbassa. Toccare la maniglia passa al detent successivo. Il dito può riprendere il
 * foglio mentre si muove: la molla si ferma dov'è e il dito continua da lì.
 *
 * **La pagina sotto non si muove.** Il foglio di iOS 26 non fa rientrare la pagina che lo presenta (323 f12225, 284
 * f25440: a tutta altezza la pagina resta dov'era, scurita): qui la scurisce lo scrim dell'host con un nero al 23% (31%
 * sullo scuro), senza sfocarla, quanto Apple sotto i suoi fogli.
 *
 * **Sempre dal basso** (M1, scelta di Alessio del 28/11/2026). Il foglio entra ed esce dal fondo dello schermo,
 * qualunque tasto lo apra, come il foglio di serie di iOS 26 e quello dell'engine 3: il tasto che lo apre resta al suo
 * posto, con la sua icona, per tutto il tempo. La nascita dal tasto (il vetro che cresce dalla sua capsula) è di menu,
 * pop-up e popover, non dei fogli: dalla 4.0 F5B.3 la faceva anche il foglio con una sorgente, e il foglio «esplodeva» da
 * un tasto in alto per poi parcheggiarsi sulla sua capsula, vuoto, prima di sparire (le diagnosi `foglio-dal-tasto` e
 * `rientro-senza-icone`).
 *
 * Sotto c'è [FluidGlassModalPortal] con [FluidGlassModalPresentation.Sheet]: serve un `FluidGlassModalHost` alla radice,
 * senza il quale il foglio non si apre e non va in crash. Il contenuto è una colonna alta quanto il foglio al detent in
 * cui sta, già scostata dalla barra di navigazione: una `LazyColumn` con `Modifier.weight(1f)` ci scorre dentro.
 *
 * @param detents le altezze di riposo; vuoto vale `Large`. Il foglio si apre al più basso, come in SwiftUI.
 * @param selectedDetent il detent da tenere, se l'app lo vuole decidere: cambiarlo porta il foglio lì con la molla.
 *   Null: lo decide il dito.
 * @param onSelectedDetentChange il detent in cui il foglio si è fermato dopo un gesto o un tocco sulla maniglia, e
 *   (R6-C3) quello in cui torna dopo la ricreazione dell'attività, se l'app ne sceglie un altro: un detent tenuto in un
 *   `remember` riparte dal suo valore iniziale, il foglio no.
 * @param dragIndicator la maniglia in cima (36 × 5 dp). Il foglio si trascina comunque da ogni punto.
 * @param transition vedi [FluidSheetTransition].
 */
@Composable
fun FluidGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  content: @Composable ColumnScope.() -> Unit,
) = FluidGlassSheet(
  visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = null, content = content,
)

/**
 * Il [FluidGlassSheet] con la sorgente di F5B.3: **superato**, la sorgente è ignorata e il foglio sale dal basso.
 *
 * Perché: un foglio dal basso entra ed esce sempre dal basso, qualunque tasto lo apra (M1, scelta di Alessio del
 * 28/11/2026). La nascita dal tasto resta a menu, pop-up e popover. Il parametro resta perché le app compilino; si toglie
 * in una versione dopo.
 */
@Deprecated(
  "Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`; per un pannello che nasce dal tasto " +
    "usa un popover (FluidGlassModalPortal con source).",
  ReplaceWith(
    "FluidGlassSheet(visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator, " +
      "transition, paneTitle, paneTint, content = content)",
  ),
)
@Composable
fun FluidGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?,
  content: @Composable ColumnScope.() -> Unit,
) = FluidGlassSheet(
  visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = null, content = content,
)

/**
 * Lascia la pagina attiva fino a [undimmedUpTo], incluso. Sopra quella quota il foglio diventa modale e la pagina si
 * scurisce man mano che il foglio sale verso il detent sopra, dove il velo è intero (come UIKit con
 * `largestUndimmedDetentIdentifier`). Usalo per un lavoro che può accompagnare la pagina.
 */
@Composable
fun FluidGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  undimmedUpTo: FluidSheetDetent?,
  content: @Composable ColumnScope.() -> Unit,
) = FluidHeldGlassSheet(
  visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo, held = null, content = content,
)

/**
 * F8.72 · [FluidGlassSheet] che il contenuto può **tenere**: finché [held] è vero il dito non lo trascina e lo scorrimento
 * annidato non lo abbassa (come `interactiveDismissDisabled` di SwiftUI). Il back e lo scrim chiamano comunque
 * [onDismissRequest]: chi tiene il foglio li ignora lì. [held] va passato **sempre lo stesso** (un `remember` che legge
 * uno stato): la specifica del foglio si confronta per uguaglianza, e una lambda nuova a ogni composizione la rifarebbe.
 */
@Composable
internal fun FluidHeldGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  undimmedUpTo: FluidSheetDetent? = null,
  held: (() -> Boolean)?,
  content: @Composable ColumnScope.() -> Unit,
) {
  val spec = FluidSheetSpec(detents.toList(), selectedDetent, dragIndicator, transition, undimmedUpTo,
    edgeToEdge = LocalFluidSheetEdgeToEdge.current, held = held)
  FluidGlassModalPortal(
    visible = visible,
    onDismissRequest = onDismissRequest,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = paneTitle,
    paneTint = paneTint,
    mode = FluidPresentationMode.Modal,
  ) {
    FluidSheetDeclaration(spec, onSelectedDetentChange)
    FluidSheetBody(content)
  }
}

/** [FluidGlassSheet] con `undimmedUpTo` e la sorgente di F5B.3: **superato**, la sorgente è ignorata (vedi sopra). */
@Deprecated(
  "Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.",
  ReplaceWith(
    "FluidGlassSheet(visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator, " +
      "transition, paneTitle, paneTint, undimmedUpTo = undimmedUpTo, content = content)",
  ),
)
@Composable
fun FluidGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?,
  undimmedUpTo: FluidSheetDetent?,
  content: @Composable ColumnScope.() -> Unit,
) = FluidGlassSheet(
  visible, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = undimmedUpTo, content = content,
)

/**
 * [FluidGlassSheet] che presenta **un dato** e resta intero mentre esce: la forma a `item` del portale
 * ([FluidGlassModalPortal]), con le stesse ragioni. Aperto quando [item] non è nullo.
 */
@Composable
fun <T : Any> FluidGlassSheet(
  item: T?,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  content: @Composable ColumnScope.(T) -> Unit,
) = FluidGlassSheet(
  item, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = null, content = content,
)

/** [FluidGlassSheet] di un dato con la sorgente di F5B.3: **superato**, la sorgente è ignorata (vedi sopra). */
@Deprecated(
  "Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.",
  ReplaceWith(
    "FluidGlassSheet(item, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator, " +
      "transition, paneTitle, paneTint, content = content)",
  ),
)
@Composable
fun <T : Any> FluidGlassSheet(
  item: T?,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?,
  content: @Composable ColumnScope.(T) -> Unit,
) = FluidGlassSheet(
  item, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = null, content = content,
)

/** Foglio aperto da un dato, con la pagina attiva fino a [undimmedUpTo]. */
@Composable
fun <T : Any> FluidGlassSheet(
  item: T?,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  undimmedUpTo: FluidSheetDetent?,
  content: @Composable ColumnScope.(T) -> Unit,
) {
  val spec = FluidSheetSpec(detents.toList(), selectedDetent, dragIndicator, transition, undimmedUpTo)
  FluidGlassModalPortal(
    item = item,
    onDismissRequest = onDismissRequest,
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = paneTitle,
    paneTint = paneTint,
    mode = FluidPresentationMode.Modal,
  ) { shown ->
    FluidSheetDeclaration(spec, onSelectedDetentChange)
    FluidSheetBody { content(shown) }
  }
}

/** [FluidGlassSheet] di un dato con `undimmedUpTo` e la sorgente di F5B.3: **superato**, la sorgente è ignorata. */
@Deprecated(
  "Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.",
  ReplaceWith(
    "FluidGlassSheet(item, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator, " +
      "transition, paneTitle, paneTint, undimmedUpTo = undimmedUpTo, content = content)",
  ),
)
@Composable
fun <T : Any> FluidGlassSheet(
  item: T?,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),
  selectedDetent: FluidSheetDetent? = null,
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,
  transition: FluidSheetTransition = FluidSheetTransition.Slide,
  paneTitle: String? = null,
  paneTint: Color? = null,
  @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?,
  undimmedUpTo: FluidSheetDetent?,
  content: @Composable ColumnScope.(T) -> Unit,
) = FluidGlassSheet(
  item, onDismissRequest, detents, selectedDetent, onSelectedDetentChange, dragIndicator,
  transition, paneTitle, paneTint, undimmedUpTo = undimmedUpTo, content = content,
)

/**
 * Il contenuto di un foglio con detent: alto quanto il foglio, sopra la barra di navigazione, con i tasti alla taglia,
 * allo stile e alla larghezza di serie (F6.4: in iOS 27 un foglio non eredita `controlSize` e `buttonSizing` della barra
 * che lo apre). L'host li riporta gia' per ogni presentazione; il foglio lo dice anche da se', per il suo contenuto.
 */
@Composable
private fun ColumnScope.FluidSheetBody(content: @Composable ColumnScope.() -> Unit) {
  CompositionLocalProvider(*fluidGlassButtonDefaults()) {
    Column(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)),
      content = content,
    )
  }
}

// --- Dichiarazione: dal contenuto al foglio che lo disegna ---------------------------------------------------------

internal val LocalFluidSheetEdgeToEdge = staticCompositionLocalOf { false }

/** Ciò che un [FluidGlassSheet] chiede al foglio dell'host. Uguaglianza per valore: ricrearlo non invalida niente. */
@Immutable
internal data class FluidSheetSpec(
  val detents: List<FluidSheetDetent>,
  val selected: FluidSheetDetent?,
  val dragIndicator: Boolean,
  val transition: FluidSheetTransition,
  // M1 (28/11): niente sorgente. Il foglio sale e scende sempre dal basso; lo zoom dalla sorgente di F5B.3 è tolto.
  val undimmedUpTo: FluidSheetDetent? = null,
  val edgeToEdge: Boolean = false,
  /**
   * F8.27 · Il foglio è una **pagina** ([FluidGlassPageSheet]): alto fino in cima, a tutta larghezza, senza vetro né scena
   * (il contenuto dipinge il suo fondo), senza maniglia e senza lo spazio della barra di navigazione; il velo della pagina
   * sotto segue la sua corsa, anche sotto il dito.
   */
  val page: Boolean = false,
  /**
   * F8.27 · Per un foglio pagina: vero mentre il contenuto tiene il foglio (il visore col pannello info o uno strumento
   * aperti). Il dito allora non lo trascina e lo scorrimento annidato non lo abbassa. Letta nella composizione e nei
   * gesti: legge stati. F8.72: anche per un foglio normale ([FluidHeldGlassSheet]), il benvenuto con un passo da fare.
   */
  val held: (() -> Boolean)? = null,
)

/**
 * F8.27 · Il foglio come pagina (il visore di file «di serie», come Quick Look in Mail di iOS 26): sale dal basso fino
 * sotto la barra di stato, la pagina dietro si scurisce col velo dei fogli (23%, 31% sullo scuro) in proporzione a quanto
 * il foglio è salito, e si chiude tirandolo giù o da [onDismissRequest]. È lo stesso foglio di [FluidGlassSheet] con
 * `detents = Large` (molle, soglie della chiusura, back predittivo), con tre differenze: non disegna vetro (il contenuto è
 * opaco e ha il suo fondo, e a tutta altezza il vetro sarebbe coperto: niente sorgenti a schermo intero in più), il
 * contenuto riempie il foglio fino al fondo dello schermo (la barra di navigazione è del contenuto) e non c'è la maniglia.
 */
@Composable
internal fun FluidGlassPageSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  paneTitle: String?,
  held: () -> Boolean = { false },
  content: @Composable () -> Unit,
) {
  val heldNow = androidx.compose.runtime.rememberUpdatedState(held)
  val spec = remember {
    FluidSheetSpec(listOf(FluidSheetDetent.Large), null, false, FluidSheetTransition.Slide, page = true,
      held = { heldNow.value() })
  }
  // F8.27b: l'host sa che è un foglio pagina prima di comporlo (`pageSheet`), così il primo fotogramma lo compone già
  // nella sua forma e il primo della salita non ricompone il contenuto.
  FluidGlassModalPortalEntry(
    visible = visible,
    onDismissRequest = onDismissRequest,
    origin = { null },
    presentation = FluidGlassModalPresentation.Sheet,
    paneTitle = paneTitle,
    paneTint = null,
    footer = null,
    pageColor = null,
    source = null,
    mode = FluidPresentationMode.Modal,
    pageSheet = true,
  ) {
    FluidSheetDeclaration(spec) {}
    androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxWidth()) { content() }
  }
}

/**
 * Ciò che il foglio dice all'host della pagina sotto di lui, scritto dal suo layout a ogni fotogramma.
 *
 * Due grandezze, perché il velo e la modalità cambiano in modo diverso: [undimmed] è un sì o no (il tocco e il fuoco
 * passano alla pagina o no, e non c'è un tocco a metà), [dim] è continuo (quanto del velo si vede), così che la pagina
 * si scurisca mentre il foglio sale oltre la soglia invece di passare di colpo al velo intero.
 */
@Stable
internal class FluidSheetBackground {
  /** La pagina resta attiva: il foglio sta a [FluidGlassSheet] `undimmedUpTo` o sotto. */
  var undimmed by mutableStateOf(false)

  /** La frazione del velo, da 0 (pagina chiara) a 1 (velo intero): vedi [fluidSheetDim]. Letta solo nel disegno. */
  var dim by mutableFloatStateOf(1f)

  /**
   * F8.27 · Per un foglio pagina ([FluidSheetSpec.page]): quanto del foglio è in scena, da 0 (sotto lo schermo) a 1 (al
   * suo posto), letto nel disegno dello scrim. Il velo della pagina segue la corsa del foglio invece della sola
   * dissolvenza (Apple: WWDC25 284, f25409–f25417, il velo arriva al 22,5% con il foglio), e si schiarisce col dito che lo
   * tira giù. Null per gli altri fogli: il velo resta quello di [dim] (e del dito, [finger]). Un campo semplice, non uno
   * stato: la lambda legge stati che il disegno osserva.
   */
  var travel: (() -> Float)? = null

  /**
   * R6-C3b (review R6 W3, Opus 3; scelta di Alessio del 30/11, 6:30) · Per i fogli che non sono pagine: la parte del foglio
   * ancora in scena sotto il dito che lo tira giù oltre il detent più basso ([fluidSheetFingerVeil]), da 1 a 0. L'host la
   * moltiplica nell'intensità del velo (il velo dei fogli e lo scrim di vetro dei fogli alti quanto il contenuto): il velo
   * si schiarisce mentre il foglio scende, torna se il dito lo riporta su, e all'uscita parte da lì. Null: 1, come prima.
   */
  var finger: (() -> Float)? = null
}

internal fun fluidSheetIsUndimmed(positionPx: Float, limitPx: Float?): Boolean =
  limitPx != null && positionPx <= limitPx + 0.5f

/**
 * Il detent sopra la soglia [limitPx] di `undimmedUpTo`: il primo di [stops] più alto di mezzo pixel. È dove il velo
 * diventa intero. Null se la soglia è al detent più alto o sopra: allora la pagina non si scurisce mai, nemmeno col foglio
 * tirato oltre la cima con l'elastico.
 */
internal fun fluidSheetDimCeilingPx(stops: FluidSheetStops, limitPx: Float): Float? =
  stops.heights.firstOrNull { it > limitPx + 0.5f }

/**
 * Quanto del velo si vede col foglio alla posizione [positionPx], da 0 a 1: la strada fatta fra la soglia [limitPx] di
 * `undimmedUpTo` e il detent sopra [ceilingPx], con una curva morbida ai due capi (la stessa S della «grandezza» del velo
 * bianco, [fluidSheetLargeness]).
 *
 * Prima il velo si accendeva intero nel fotogramma in cui il foglio lasciava la soglia: 30 livelli di luce in 16,7 ms
 * sul banco (F5B.4, `foglio-soglia`). UIKit fa così (WWDC21 10063, la demo con `largestUndimmedDetentIdentifier =
 * .medium`, a 7:44): il velo parte quando il foglio lascia il detent medio e cresce col dito, piano all'inizio (≈2 punti
 * di velo a un quarto della strada), e arriva intero al detent grande. Di iOS 26 Apple non mostra la scena.
 *
 * Senza soglia ([limitPx] null) vale 1: il foglio di sempre scurisce a ogni altezza e il velo arriva con la presenza
 * dell'host. A mezzo pixel dalla soglia o sotto vale 0, come [fluidSheetIsUndimmed]; senza un detent sopra vale 0.
 */
internal fun fluidSheetDim(positionPx: Float, limitPx: Float?, ceilingPx: Float?): Float {
  if (limitPx == null) return 1f
  if (ceilingPx == null || fluidSheetIsUndimmed(positionPx, limitPx)) return 0f
  val span = ceilingPx - limitPx
  if (span <= 0.5f) return 1f
  val t = ((positionPx.finiteOr(limitPx) - limitPx) / span).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}

/**
 * Quanto si scurisce la pagina sotto un foglio, al massimo: un nero al 23% sul chiaro (al 31% sullo scuro), senza
 * sfocatura. È più dei modali (`GlassPaintedScrim`, 12 e 20%) perché così fa Apple, e solo sotto un foglio: misurato sul
 * chiaro in due video, la pagina di Mail sopra il foglio «Sposta» a tutta altezza (WWDC25 284 f25385 → f25440: bianco da
 * 252 a 196 livelli, nero a 4, cioè 22,7%), il modulo grigio sotto il foglio a metà e a 180 pt (323 f12203 e f12100:
 * `#F2F2F7` a 186 livelli, 23%; 183 nella prima demo, f11449). Sullo scuro Apple non mostra un foglio in nessuna delle
 * clip guardate (WWDC25 219, 256, 284, 323; WWDC26 250, 251, 269, 278, 292): 31% è una scelta, lo stesso passo che i
 * modali hanno fra chiaro e scuro, perché un nero sopra una pagina scura si vede meno (F5B, giro di correzione,
 * 2026-11-19).
 */
internal const val FluidSheetDimLight: Float = 0.23f
internal const val FluidSheetDimDark: Float = 0.31f

/**
 * R6-C3b · Quanto del velo resta col foglio sceso intero di [sunkPx] sotto il detent più basso, alto [heightPx]: la parte
 * del foglio ancora in scena, da 1 (al suo posto) a 0 (sceso di tutta la sua altezza). Il dito che chiude un foglio lo
 * schiarisce così, come il foglio del visore (F8.27) e come iOS.
 */
internal fun fluidSheetFingerVeil(sunkPx: Float, heightPx: Float): Float =
  if (heightPx <= 0f || !sunkPx.isFinite()) 1f else (1f - sunkPx.coerceAtLeast(0f) / heightPx).coerceIn(0f, 1f)

/** Il velo della pagina sotto un foglio, intero: vedi [FluidSheetDimLight]. */
internal fun fluidSheetDimColor(darkSide: Boolean): Color =
  Color.Black.copy(alpha = if (darkSide) FluidSheetDimDark else FluidSheetDimLight)

/**
 * Il canale fra il contenuto di un foglio e il foglio che lo disegna (`FluidGlassModalSheet`).
 *
 * Esiste perché il portale consegna all'host solo il contenuto: un [FluidGlassSheet] non ha altro modo di dire al foglio
 * quali detent vuole senza toccare host e portale. Il foglio lo mette a disposizione del suo contenuto
 * ([LocalFluidSheetSink]); il contenuto ci scrive la sua [spec] mentre si compone, e il foglio la legge **solo** al
 * layout, nel disegno e nei gesti, mai in composizione: così la scrittura arriva prima di ogni lettura dello stesso
 * fotogramma e non c'è una scrittura all'indietro. Senza [spec] (un portale `Sheet` di oggi, `FluidConfirmSheet`) il
 * foglio è alto quanto il suo contenuto, come prima.
 */
@Stable
internal class FluidSheetSink {
  var spec: FluidSheetSpec? by mutableStateOf(null)

  /** Un campo semplice: una lambda cambia identità a ogni ricomposizione e non deve invalidare il layout. */
  var onDetentChange: (FluidSheetDetent) -> Unit = {}
}

/** Vedi [FluidSheetSink]. Null fuori da un foglio dell'host. */
internal val LocalFluidSheetSink: ProvidableCompositionLocal<FluidSheetSink?> = staticCompositionLocalOf { null }

@Composable
private fun FluidSheetDeclaration(spec: FluidSheetSpec, onDetentChange: (FluidSheetDetent) -> Unit) {
  val sink = LocalFluidSheetSink.current ?: return
  sink.onDetentChange = onDetentChange
  // Scritto senza leggerlo: uno stato con uguaglianza strutturale ignora un valore uguale.
  sink.spec = spec
}

// --- Numeri ---------------------------------------------------------------------------------------------------------

/**
 * Il rientro del foglio a un detent parziale, dai lati e dal fondo: ≈4,5 pt nel foglio di Apple (WWDC25 323 f12203,
 * 4–5 px su uno schermo largo 432 px per 402 pt; media). Scelta di gusto aperta (piano, F5B: «rientro del foglio a
 * mezza altezza»).
 */
internal val FluidSheetFloatingInset: Dp = 5.dp

/**
 * Lo spazio fra la barra di stato e il foglio a tutta altezza: ≈3 pt in iOS 26 (323 f12225: il bordo alto del foglio a
 * 71 px dal bordo dello schermo, 64 pt contro i 62 dell'area sicura; media). Qui 6 dp, a occhio (2026-11-18): le icone
 * della barra di stato di Android stanno più in basso, nel centro di una barra più corta.
 */
internal val FluidSheetLargeTopGap: Dp = 6.dp

/** [FluidSheetDetent.Medium] come frazione della finestra: 52% (323 f12203, 496 px su 946; media). */
internal const val FluidSheetMediumFraction: Float = 0.52f

/** Il foglio più basso che un detent può chiedere: sotto, la maniglia e il bordo non lasciano spazio a niente. */
internal val FluidSheetMinDetentHeight: Dp = 64.dp

/**
 * La fascia, in frazione del tratto fra il detent parziale più alto e [FluidSheetDetent.Large], in cui il rientro si
 * chiude e il foglio si attacca ai bordi: Apple apre i lati dalla metà del tratto in su (323 f12210–f12214). Metà del
 * tratto, con una curva morbida ai due capi.
 */
internal const val FluidSheetInsetBand: Float = 0.5f

/**
 * La fascia in cui il velo opaco cresce: l'ultimo decimo del tratto. Il foglio di Apple resta vetro per tutta la salita
 * e diventa bianco dopo essere arrivato (323, con t = 0 a f12203: vetro fino a 400 ms, 53% a 434, 80% a 467, 92% a 500,
 * pieno a 534; in cima a 367). Con questa fascia e il ritardo di [FluidSheetVeilLagMillis] il velo del banco, sul dito di
 * Apple, fa 4% a 367 ms, 62% a 434, 88% a 500, 93% a 534 (`sessioni/f5b-2`, scelta fra le fasce 0,1–0,5 e i ritardi
 * 0–110 ms). Resta continuo con l'altezza: un dito fermo nell'ultimo decimo lascia il velo a metà.
 */
internal const val FluidSheetOpaqueBand: Float = 0.1f

/**
 * Il ritardo con cui il velo insegue l'altezza, come costante di tempo di un inseguimento esponenziale: è ciò che porta
 * il bianco dopo l'arrivo come in Apple, e che rende morbido un velo che, a dito veloce, attraverserebbe la sua fascia in
 * due fotogrammi. Vedi [FluidSheetOpaqueBand].
 */
internal const val FluidSheetVeilLagMillis: Float = 60f

/**
 * Quanto si può tirare un foglio oltre il suo detent più alto, come asintoto dell'elastico di UIKit
 * ([rubberBandTranslation]), in frazione della finestra. A occhio (2026-11-18).
 */
internal const val FluidSheetStretchFraction: Float = 0.06f

/** Lo slancio che il rilascio proietta in avanti per scegliere il detent: 0,15 s di velocità. A occhio (2026-11-18). */
internal const val FluidSheetProjectionSeconds: Float = 0.15f

/** Quanto va spinto in giù il foglio, sotto il detent più basso, perché il rilascio lo chiuda invece di riportarlo su. */
internal val FluidSheetDismissTravel: Dp = 110.dp

/** O quanto in fretta, in dp al secondo: un colpo verso il basso vicino al detent più basso lo chiude comunque. */
internal val FluidSheetDismissVelocity: Dp = 900.dp

/**
 * La molla di un foglio che va a un detent: smorzamento 0,8 e rigidezza 290, cioè 95% a 200 ms, ≈1,5% di superamento
 * con la punta a ≈310 ms, entro mezzo punto da ≈420. Tarata sul foglio di Apple che sale dal tocco (WWDC25 219,
 * f7362–f7374: 60% a 100 ms, 88% a 167, 95% a 200, superamento appena visibile, fermo a ≈400 ms; R4 B8 dice ≈330 ms a
 * occhio; fiducia media, la clip è un render). Apple parte più svelto (23% a 33 ms contro 12): il tocco gli dà una
 * spinta che una molla da ferma non ha. È quasi la
 * molla con cui l'host porta in scena il foglio (`FluidMotion.PopoverOpenY`, 0,74 e 260): entrare e cambiare detent si
 * muovono allo stesso modo. Da spostare in `FluidMotion` quando quel file si potrà toccare (F5B.2 non lo ha).
 */
internal val FluidSheetDetentSpring: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 290f, visibilityThreshold = 0.5f)

/**
 * La molla di un foglio che scende a un detent più basso: la stessa rigidezza, smorzamento critico. Il foglio di Apple che
 * si richiude non rimbalza sotto il detent, ci arriva da sopra (WWDC25 219, f7422–f7434: 35% a 100 ms, 70% a 167, 88% a
 * 233, 97% a 300, fermo a ≈400); questa fa 51%, 78%, 91%, 96%, 99% a 400 ms. Con la molla della salita il foglio
 * scendeva più svelto e superava il detent dell'1,5%. Fiducia media (un render).
 */
internal val FluidSheetDetentSpringDown: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 290f, visibilityThreshold = 0.5f)

/**
 * Il chiarore del dito su un foglio premuto, al massimo: un velo bianco al 9% sul chiaro (al 6% sullo scuro), largo
 * quanto il foglio attorno al dito. Il foglio di Apple si schiarisce sotto il dito prima di muoversi (323 f12200–f12204:
 * +21 di luminanza in 130 ms; 219 f7357–f7362). È un sostituto: la luce del dito vera del materiale
 * (`GlassTouchLight`) non arriva a `glassSurfaceInked`. A occhio (2026-11-18).
 */
internal const val FluidSheetPressGlowLight: Float = 0.09f
internal const val FluidSheetPressGlowDark: Float = 0.06f

// --- Logica pura ----------------------------------------------------------------------------------------------------

/** L'altezza di [FluidSheetDetent.Large]: la finestra meno la barra di stato e [FluidSheetLargeTopGap]. */
internal fun fluidSheetLargeHeightPx(windowHeightPx: Float, topInsetPx: Float, density: Float): Float =
  (windowHeightPx - topInsetPx - FluidSheetLargeTopGap.value * density).coerceAtLeast(0f)

/** L'altezza di un detent, in pixel, fra [FluidSheetMinDetentHeight] e [largePx]. */
internal fun fluidSheetDetentHeightPx(
  detent: FluidSheetDetent,
  windowHeightPx: Float,
  largePx: Float,
  density: Float,
): Float {
  val raw = when (detent) {
    FluidSheetDetent.Large -> largePx
    FluidSheetDetent.Medium -> windowHeightPx * FluidSheetMediumFraction
    is FluidSheetDetent.Fraction -> largePx * detent.fraction.finiteOr(1f).coerceIn(0f, 1f)
    is FluidSheetDetent.Height -> detent.height.value.finiteOr(0f) * density
  }
  val floor = min(FluidSheetMinDetentHeight.value * density, largePx)
  return raw.coerceIn(floor, largePx)
}

/**
 * I detent di un foglio, risolti in pixel e messi in ordine dal più basso. Due detent che cadono alla stessa altezza
 * (entro un pixel) sono uno solo: il primo della lista che li chiedeva.
 */
@Immutable
internal class FluidSheetStops(val detents: List<FluidSheetDetent>, val heights: FloatArray) {
  val lowest: Float get() = heights.first()
  val highest: Float get() = heights.last()

  /** L'indice di [detent]; -1 se non c'è (o se un altro detent alla stessa altezza ha preso il suo posto). */
  fun indexOf(detent: FluidSheetDetent?): Int = if (detent == null) -1 else detents.indexOf(detent)
}

internal fun fluidSheetStops(
  detents: Collection<FluidSheetDetent>,
  windowHeightPx: Float,
  topInsetPx: Float,
  density: Float,
): FluidSheetStops {
  val asked = detents.ifEmpty { listOf(FluidSheetDetent.Large) }
  val large = fluidSheetLargeHeightPx(windowHeightPx, topInsetPx, density)
  val resolved = asked.map { it to fluidSheetDetentHeightPx(it, windowHeightPx, large, density) }.sortedBy { it.second }
  val kept = ArrayList<Pair<FluidSheetDetent, Float>>(resolved.size)
  for (pair in resolved) {
    if (kept.isEmpty() || abs(kept.last().second - pair.second) > 1f) kept += pair
  }
  return FluidSheetStops(kept.map { it.first }, FloatArray(kept.size) { kept[it].second })
}

/**
 * L'altezza visibile del foglio per una posizione del dito [positionPx] (l'altezza che il dito chiede): uguale fra il
 * detent più basso e il più alto; oltre il più alto si allunga con l'elastico di UIKit; sotto il più basso resta al più
 * basso, perché lì il foglio scende intero ([fluidSheetSinkPx]).
 */
internal fun fluidSheetVisibleHeight(positionPx: Float, stops: FluidSheetStops, windowHeightPx: Float): Float = when {
  positionPx > stops.highest ->
    stops.highest + rubberBandTranslation(positionPx - stops.highest, windowHeightPx * FluidSheetStretchFraction)
  positionPx < stops.lowest -> stops.lowest
  else -> positionPx
}

/** Quanto il foglio è sceso intero sotto il detent più basso (in pixel, verso il basso). */
internal fun fluidSheetSinkPx(positionPx: Float, stops: FluidSheetStops): Float = (stops.lowest - positionPx).coerceAtLeast(0f)

/** Il detent a cui andare al rilascio, o [FluidSheetDismiss] per chiudere. */
internal const val FluidSheetDismiss: Int = -1

/**
 * Dove va il foglio quando il dito lo lascia in [positionPx] con [velocityUpPxPerSecond] (positiva verso l'alto).
 *
 * Si chiude se è sceso oltre [FluidSheetDismissTravel] sotto il detent più basso, o con un colpo verso il basso più
 * veloce di [FluidSheetDismissVelocity] partito dalla metà bassa del primo tratto (un colpo dalla cima di un foglio a
 * due detent lo porta al detent più basso, non fuori). Altrimenti va al detent più vicino a dove lo slancio lo porterebbe
 * in [FluidSheetProjectionSeconds].
 */
internal fun fluidSheetSettleTarget(
  stops: FluidSheetStops,
  positionPx: Float,
  velocityUpPxPerSecond: Float,
  density: Float,
): Int {
  val heights = stops.heights
  val velocity = velocityUpPxPerSecond.finiteOr(0f)
  val travel = FluidSheetDismissTravel.value * density
  val fling = FluidSheetDismissVelocity.value * density
  if (positionPx < stops.lowest - travel) return FluidSheetDismiss
  val firstSpan = if (heights.size > 1) heights[1] - heights[0] else travel * 2f
  if (velocity <= -fling && positionPx <= stops.lowest + firstSpan / 2f) return FluidSheetDismiss
  val projected = positionPx + velocity * FluidSheetProjectionSeconds
  var best = 0
  var bestDistance = Float.MAX_VALUE
  for (i in heights.indices) {
    val distance = abs(heights[i] - projected)
    if (distance < bestDistance) {
      bestDistance = distance
      best = i
    }
  }
  return best
}

/**
 * Quanto il foglio è «grande» alla sua altezza visibile, da 0 (vetro rientrato) a 1 (in cima), nella fascia alta [band]
 * del tratto che va dal detent parziale più alto fino a [FluidSheetDetent.Large], con una curva morbida ai due capi: in
 * continuo con l'altezza, come Alessio chiede, e non a scatto all'arrivo. Il rientro usa [FluidSheetInsetBand], il velo
 * [FluidSheetOpaqueBand] (e poi il suo ritardo, [fluidSheetVeilStep]). Un foglio senza detent parziali conta da metà di
 * [largePx]. Un foglio che non arriva a [largePx] resta vetro (o quasi) a ogni altezza.
 */
internal fun fluidSheetLargeness(
  visibleHeightPx: Float,
  stops: FluidSheetStops,
  largePx: Float,
  band: Float = FluidSheetInsetBand,
): Float {
  if (largePx <= 0f) return 0f
  var lower = -1f
  for (h in stops.heights) if (h < largePx - 1f && h > lower) lower = h
  if (lower < 0f) lower = largePx * 0.5f
  val span = (largePx - lower) * band.coerceIn(0f, 1f)
  if (span <= 0.5f) return if (visibleHeightPx >= largePx - 0.5f) 1f else 0f
  val t = ((visibleHeightPx - (largePx - span)) / span).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}

/**
 * Un passo del velo che insegue il suo bersaglio [target] (la «grandezza» nella fascia del velo) dopo [dtMillis]: un
 * inseguimento esponenziale con costante [FluidSheetVeilLagMillis]. Non supera mai il bersaglio e non torna indietro.
 */
internal fun fluidSheetVeilStep(current: Float, target: Float, dtMillis: Float): Float {
  if (!current.isFinite() || dtMillis <= 0f) return if (current.isFinite()) current else target
  val k = 1f - kotlin.math.exp(-dtMillis / FluidSheetVeilLagMillis)
  return current + (target - current) * k
}

/** Il rientro dai lati e dal fondo a «grandezza» [largeness]: pieno a 0, a filo a 1. */
internal fun fluidSheetInsetPx(largeness: Float, density: Float): Float =
  FluidSheetFloatingInset.value * density * (1f - largeness.coerceIn(0f, 1f))

/**
 * Il raggio degli angoli bassi del foglio staccato, con la regola concentrica di F3.5 ([concentricCornerRadii]): lo
 * schermo è il contenitore, i suoi angoli quelli del display ([displayCornerPx], 0 dove non ce ne sono), il foglio sta a
 * [insetPx] dal fondo e dai lati. Un foglio più stretto della finestra (un tablet: sta in mezzo) è lontano dagli angoli
 * dello schermo e prende il raggio di sopra, [topRadiusPx]; così anche uno schermo ad angoli vivi.
 *
 * Il raggio non segue la «grandezza» del foglio: a filo dei bordi gli angoli dello schermo coprono quelli del foglio, che
 * sono più stretti, e un raggio che cambiasse a ogni fotogramma rifarebbe il vetro a ogni fotogramma.
 */
internal fun fluidSheetBottomRadiusPx(
  windowSize: Size,
  sheetWidthPx: Float,
  insetPx: Float,
  displayCornerPx: Float,
  topRadiusPx: Float,
  minimumPx: Float,
): Float {
  val spansWidth = sheetWidthPx >= windowSize.width - 2f * insetPx - 1f
  if (!spansWidth || displayCornerPx <= 0f) return topRadiusPx
  val piece = Rect(insetPx, 0f, windowSize.width - insetPx, windowSize.height - insetPx)
  val container = FluidCornerRadii(topLeft = 0f, topRight = 0f, bottomRight = displayCornerPx, bottomLeft = displayCornerPx)
  return concentricCornerRadii(container, windowSize, piece, minimumPx).bottomLeft
}

// M1 (28/11): qui c'erano i numeri e le funzioni dello zoom del foglio dalla sorgente (F5B.3). Un foglio sale e scende
// sempre dal basso: lo zoom è tolto. Le tracce storiche di F5B.3 le rifà il banco con una copia sua
// (`F5b3SheetZoomHistory.kt`, fra le prove).

/**
 * F8.27 · La corsa di un foglio pagina a viaggio [slide] della molla con cui l'host lo porta in scena. La molla supera
 * (0,74 / 260: 3% oltre, a 297 ms) e il foglio di sempre la taglia a 1: arrivava in cima a ≈2000 px/s e si fermava di colpo
 * nel fotogramma dopo. Qui l'ultimo quinto è un arrivo morbido (una cubica con la stessa pendenza all'ingresso e zero
 * all'arrivo): il foglio è al 99% a 198 ms come prima (Apple: 95% a 200 ms, WWDC25 219), atterra fermo in cima a 222 ms e
 * non la supera mai, nemmeno mentre la molla è oltre (i contenitori non rimbalzano). Monotona: la corsa non torna
 * indietro mentre la molla rientra. Pura.
 */
internal fun fluidPageSheetTravel(slide: Float): Float {
  val s = slide.finiteOr(1f)
  if (s <= FluidPageSheetLanding) return s.coerceAtLeast(0f)
  if (s >= 1f) return 1f
  val u = (s - FluidPageSheetLanding) / (1f - FluidPageSheetLanding)
  return FluidPageSheetLanding + (1f - FluidPageSheetLanding) * (u + u * u - u * u * u)
}

/** Dove comincia l'arrivo morbido del foglio pagina ([fluidPageSheetTravel]): l'ultimo quinto della corsa. A occhio. */
internal const val FluidPageSheetLanding: Float = 0.8f

/**
 * F8.27 · La discesa di un foglio pagina alto [height], abbassato dal dito di [sinkPx] e in scena per [course]
 * ([fluidPageSheetTravel]): l'uscita dell'host porta il foglio **da dove l'ha lasciato il dito** al fondo, invece di
 * sommare la sua corsa intera a quella del dito. Sommate, lasciato col dito il foglio usciva in tre fotogrammi (≈70 ms, un
 * passo di 970 px su 1800). Col dito fermo (`sinkPx = 0`) e col foglio in scena (`course = 1`) è la traslazione di sempre.
 * Pura.
 */
internal fun fluidPageSheetTranslation(sinkPx: Float, height: Float, course: Float): Float =
  sinkPx + (height - sinkPx) * (1f - course)

/**
 * La rigidezza della corsa del dito dopo il rilascio di un foglio pagina: quella della molla d'uscita dei fogli
 * (`FluidMotion.PopoverExit`, critica), così che il dito si spenga col ritmo dell'uscita che gli subentra.
 */
internal const val FluidPageSheetFlingStiffness: Float = 420f

/** L'opacità di un foglio che entra in dissolvenza ([FluidSheetTransition.CrossFade]) a viaggio [slide] della molla. */
internal fun fluidSheetCrossFadeAlpha(slide: Float): Float = slide.finiteOr(0f).coerceIn(0f, 1f)

private fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback
