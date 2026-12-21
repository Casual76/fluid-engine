/*
 * Il selettore a ruota (4.0, F8.2): la ruota di iOS, `Picker` con `.pickerStyle(.wheel)`, `UIPickerView`, `UIDatePicker`
 * a ruota e la durata del timer di Orologio. Codice del Fluid Engine.
 *
 * La costruzione e' quella di `UIPickerView`, che disegna la ruota in tre strati: la fascia di selezione, le voci fuori
 * dalla fascia (piu' tenui, curve sul cilindro) e le voci dentro la fascia (piene, appena ingrandite: il valore scelto).
 * La fascia e' un **grigio piatto**, il `quaternarySystemFill` di iOS, ferma: non galleggia sul contenuto, quindi non e'
 * vetro (F8.2c; in F8.2 e F8.2b era vetro dell'engine). Si muove solo il contenuto, e ridisegnarlo costa una
 * registrazione piccola quanto la ruota (mai lo schermo intero).
 *
 * Il moto e' quello di UIKit (`FluidDetentInertia.kt`): il lancio decelera come una lista di iOS e finisce esattamente
 * su una voce, il dito che tocca una ruota che gira la ferma, un tocco su una voce la porta al centro. Un tic aptico per
 * voce, con la rete dei 55 ms dei gesti continui.
 */
package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.fastFirstOrNull
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Una colonna di un [FluidWheelPicker]: [count] voci, quella scelta, e come si chiama ognuna.
 *
 * Il valore e' del chiamante, come in `FluidSlider`: la ruota mostra [selected] e chiede di cambiarlo con
 * [onSelectedChange] **quando si ferma** su una voce (come `pickerView(_:didSelectRow:inComponent:)`, non a ogni voce
 * che passa). Un chiamante che rifiuta (non aggiorna [selected]) vede la ruota tornare dov'era.
 *
 * @param count quante voci. Le lunghissime (gli anni) vanno bene: si disegnano e si misurano solo quelle in vista.
 * @param selected la voce scelta, da 0 a `count − 1`.
 * @param onSelectedChange la ruota si e' fermata su un'altra voce.
 * @param label il testo della voce: una funzione pura dell'indice. Se cambia (un'altra lingua), passane una nuova.
 * @param cyclic la ruota gira all'infinito, come le ore e i minuti di iOS: dopo l'ultima voce torna la prima.
 * @param unit una parola ferma accanto al valore nella fascia, come «ore» e «min» nel timer di Orologio.
 * @param contentDescription il nome della colonna per TalkBack («Ore»).
 * @param stateDescription cosa legge TalkBack come valore; di serie il testo della voce e [unit].
 * @param weight quanta larghezza prende, rispetto alle altre colonne.
 * @param textAlign dove sta il testo nella colonna; di serie al centro, o a destra del centro con [unit].
 * @param isEnabled le voci che si possono scegliere (un minimo e un massimo, come `UIDatePicker`): le altre sono piu'
 *   tenui, e una ruota che si ferma su una di loro scivola alla piu' vicina che si puo'. Null: tutte.
 */
@Immutable
class FluidWheelColumn(
  val count: Int,
  val selected: Int,
  val onSelectedChange: (Int) -> Unit,
  val label: (Int) -> String,
  val cyclic: Boolean = false,
  val unit: String? = null,
  val contentDescription: String? = null,
  val stateDescription: ((Int) -> String)? = null,
  val weight: Float = 1f,
  val textAlign: TextAlign = if (unit != null) TextAlign.End else TextAlign.Center,
  val isEnabled: ((Int) -> Boolean)? = null,
) {
  /**
   * Interno (F8.2d): chi vuole sapere anche **quante voci ha fatto la ruota**, col segno, per arrivare alla voce dove si e'
   * fermata. E' l'ora in 12 ore di [FluidTimeWheel]: AM e PM girano dal moto vero della colonna, non dalla strada corta
   * fra due voci (che su 6 voci e' ambigua, e oltre sbaglia). Se c'e', la ruota chiama questa e non [onSelectedChange],
   * anche quando un giro intero torna sulla stessa voce. Si mette una volta, appena creata la colonna ([withTravel]).
   */
  internal var onTravel: ((index: Int, rows: Int) -> Unit)? = null
    private set

  /** La stessa colonna, che dice anche le voci fatte a [onTravel]. Solo appena creata: poi la colonna non cambia. */
  internal fun withTravel(onTravel: (index: Int, rows: Int) -> Unit): FluidWheelColumn = apply { this.onTravel = onTravel }

  /** R39-AC · Chi gira insieme a questa colonna ([withGear]). */
  internal var gear: FluidWheelGear? = null
    private set

  /** R39-AC · La voce che vale adesso per una colonna mossa da un'altra ([withLive]). */
  internal var live: (() -> Int)? = null
    private set

  /** La stessa colonna, che mentre gira per il dito muove anche [gear]. Solo appena creata, come [withTravel]. */
  internal fun withGear(gear: FluidWheelGear): FluidWheelColumn = apply { this.gear = gear }

  /**
   * La stessa colonna, mossa da un'altra mentre quella gira ([FluidWheelDriver.gearTo]): [live] dice la voce che vale adesso, o
   * −1 se l'altra e' ferma e vale [selected]. Quando si posa chiama sempre [onSelectedChange]: decide chi la chiama se cambia
   * qualcosa. Solo appena creata, come [withTravel].
   */
  internal fun withLive(live: () -> Int): FluidWheelColumn = apply { this.live = live }
}

/**
 * R39-AC · Una ruota che ne muove un'altra mentre gira per il dito, come due ruote dentate: le ore che passano le 12 girano AM e
 * PM. Si chiama solo a ruota in moto: a riposo non costa niente.
 */
internal interface FluidWheelGear {
  /** La ruota e' stata presa, o si e' mossa. */
  fun turned()

  /** Si e' fermata, e il suo valore e' di chi l'ha chiesto. */
  fun rested()
}

/** Le misure di serie della ruota, per chi le deve riservare. */
object FluidWheelDefaults {
  /** 216 dp: l'altezza di `UIPickerView` e di `UIDatePicker` a ruota (Apple, fiducia alta). */
  val Height: Dp = 216.dp

  /**
   * L'altezza di una voce: 32 dp, quella di `UIPickerView` (fiducia media: non documentata da Apple, misurata dalle
   * schermate; con il testo grande cresce con la scala del carattere, fino a 1,6).
   */
  val RowHeight: Dp = 32.dp
}

/**
 * L'aspetto della ruota (F8.2), con la fonte di ogni numero. Le misure in dp sono quelle in punti di iOS.
 *
 * Le schermate misurate (`artifacts/liquid-glass/sessioni/f8-2/riferimenti/`, 23 novembre 2026) sono il timer di
 * Orologio di iOS 27 e 26 (guida dell'iPhone, ~1,15 px a punto) e la ruota dell'ora delle HIG «Pickers» (@2x). Il
 * confronto con il codice di Flutter che imita iOS (`cupertino/picker.dart`, `date_picker.dart`, misure prese da Apple
 * con «Debug View Hierarchy») e' nel rapporto di F8.2.
 */
internal object FluidWheelLook {
  /** La fascia: 34 pt su voci da 32 (Flutter da iOS; 39 px ≈ 34 pt nel timer di iOS 27). Fiducia alta. */
  val BandExtra: Dp = 2.dp

  /**
   * Il margine della fascia dai bordi della ruota: 45 pt, quello di iOS 26 e 27 (F8.2b). Misurato sulle schermate del
   * timer di Orologio (iOS 27 e 26: la fascia va da 73 a 415 px su uno schermo da 22 a 466 px, a 1,13 px a punto: 45 pt
   * per lato) e sulla ruota delle HIG (44,5 pt dal bordo della scheda). Fiducia alta. Fino a iOS 18 era di 9 pt, ed era
   * il valore di F8.2: la fascia andava quasi da bordo a bordo.
   */
  val BandInset: Dp = 45.dp

  /**
   * Su una ruota stretta (un popover, una colonna sola) il margine non supera questa frazione della larghezza: 45 pt su
   * 393 sono l'11,5%, e una ruota da 200 dp tiene cosi' una fascia di 152. A occhio, 24 novembre 2026.
   */
  const val BandInsetMaxFraction: Float = 0.12f

  /**
   * Il raggio del cilindro, come frazione dell'altezza della ruota: 0,39, cioe' 84 pt su 216. Dalle schermate: le voci
   * stanno a `R·sin(n·a)` dal centro con a ≈ 0,38 rad a voce (32 pt di arco) e R ≈ 84 pt (timer di iOS 27: 30,9, 57,8,
   * 76,5, 86 pt per le voci 1–4; HIG: 29,8, 55, 73, 82 pt a scala @2x). Tre voci piene per lato e una quarta schiacciata,
   * come iOS. Fiducia alta sulla forma, media sul valore (±4 pt).
   */
  const val RadiusFraction: Float = 0.39f

  /**
   * Quanto la fascia ingrandisce il valore scelto: 1,12. iOS ingrandisce la voce nella fascia: Flutter 2,35/2,1 = 1,12
   * per la ruota delle date, 25/21 pt per iOS 13, 34/32 per il timer; nelle HIG le altezze delle voci danno ~1,16.
   * Fiducia media (fra 1,06 e 1,19).
   */
  const val Magnification: Float = 1.12f

  /**
   * L'inchiostro delle voci fuori dalla fascia, accanto ad essa: 0,447 (Flutter, «off-center opacity»; le HIG,
   * estrapolate a zero gradi, danno 0,44). Uguale in chiaro e in scuro, come nelle HIG. Fiducia alta.
   */
  const val OuterInk: Float = 0.447f

  /**
   * La dissolvenza verso i bordi: l'inchiostro fuori dalla fascia cala come `exp(−FadePerRadian·|angolo|)`. Le HIG
   * danno 1,2 (0,28, 0,18, 0,11, 0,07 alle voci 1–4), la schermata del timer, piu' piccola e ricampionata, ~0,5. 0,9 sta
   * fra le due. Fiducia media.
   */
  const val FadePerRadian: Float = 0.9f

  /** L'inchiostro di una voce che non si puo' scegliere, sopra quello che avrebbe: la `tertiaryLabel` di iOS. */
  const val DisabledInk: Float = 0.35f

  /** Lo spazio fra il numero e la sua unita' («5 ore»): ~6 pt nel timer di Orologio di iOS 27. Fiducia media. */
  val UnitGap: Dp = 6.dp

  /** Sopra questa velocita' (voci al secondo) un tic per voce e' il `DragTick` leggero, sotto il `Tick` di un aggancio. */
  const val FastTickRowsPerSecond: Float = 8f

  /** Fino a che scala del carattere crescono le voci (oltre, la ruota mostrerebbe tre voci). */
  const val MaxRowScale: Float = 1.6f

  /**
   * Il riempimento della fascia (F8.2c): il `quaternarySystemFill` di UIKit, un grigio piatto e trasparente, senza bordo
   * di luce ne' sfumature. Misurato sulle schermate di `riferimenti/`: sullo scuro (pagina 28, 28, 30) la fascia del timer
   * di iOS 27 e quella delle HIG sono 44, 44, 47–48, cioe' 118, 118, 128 al 18%; sul chiaro (pagina bianca) la fascia
   * delle HIG e' 244, 244, 245, cioe' 116, 116, 128 all'8%. Fiducia alta: sono i valori di UIKit al livello.
   */
  val BandFillLight: Color = Color(red = 116, green = 116, blue = 128).copy(alpha = 0.08f)
  val BandFillDark: Color = Color(red = 118, green = 118, blue = 128).copy(alpha = 0.18f)
}

/** Il grigio della fascia sul chiaro o sullo scuro: [FluidWheelLook.BandFillLight], [FluidWheelLook.BandFillDark]. */
internal fun fluidWheelBandFill(dark: Boolean): Color = if (dark) FluidWheelLook.BandFillDark else FluidWheelLook.BandFillLight

/**
 * Lo stile delle voci, da quello dei titoli ([base], `headlineSmall`): il **peso normale**, come tutte le voci di iOS,
 * anche quella scelta (solo l'unita' e' semibold), con le cifre tabulari. Il taglio e' quello del testo
 * ([FluidFontFamily]): Inter Display nell'engine ha solo il semigrassetto e il grassetto, e il peso normale chiesto a
 * Display diventava semigrassetto (F8.2c: le voci sembravano in grassetto).
 */
internal fun fluidWheelRowStyle(base: TextStyle): TextStyle =
  base.copy(fontFamily = FluidFontFamily, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

/**
 * Un selettore a ruota di una sola colonna. Vedi l'altra forma di [FluidWheelPicker] per il comportamento.
 *
 * @param state stato pubblico opzionale (R40 · P-119) per sapere se la ruota gira ([FluidWheelPickerState.turning]),
 *   leggere l'indice al centro ([FluidWheelPickerState.selectedIndex]) e fermarla subito su un tasto di conferma
 *   ([FluidWheelPickerState.stop]).
 */
@Composable
fun FluidWheelPicker(
  count: Int,
  selected: Int,
  onSelectedChange: (Int) -> Unit,
  label: (Int) -> String,
  modifier: Modifier = Modifier,
  cyclic: Boolean = false,
  unit: String? = null,
  contentDescription: String? = null,
  stateDescription: ((Int) -> String)? = null,
  enabled: Boolean = true,
  state: FluidWheelPickerState = rememberFluidWheelPickerState(),
) {
  FluidWheelPicker(
    columns = listOf(
      FluidWheelColumn(
        count = count,
        selected = selected,
        onSelectedChange = onSelectedChange,
        label = label,
        cyclic = cyclic,
        unit = unit,
        contentDescription = contentDescription,
        stateDescription = stateDescription,
      ),
    ),
    modifier = modifier,
    enabled = enabled,
    state = state,
  )
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWheelPicker(
  count: Int,
  selected: Int,
  onSelectedChange: (Int) -> Unit,
  label: (Int) -> String,
  modifier: Modifier = Modifier,
  cyclic: Boolean = false,
  unit: String? = null,
  contentDescription: String? = null,
  stateDescription: ((Int) -> String)? = null,
  enabled: Boolean = true,
) = FluidWheelPicker(
  count = count,
  selected = selected,
  onSelectedChange = onSelectedChange,
  label = label,
  modifier = modifier,
  cyclic = cyclic,
  unit = unit,
  contentDescription = contentDescription,
  stateDescription = stateDescription,
  enabled = enabled,
  state = rememberFluidWheelPickerState(),
)

/**
 * Il selettore a ruota di iOS: una o piu' colonne di voci che girano col dito su un cilindro e si fermano a scatti sotto
 * una fascia grigia, che ingrandisce appena il valore scelto. Piu' colonne affiancate fanno una durata, un'ora, un
 * valore con la sua unita' (le forme pronte: [FluidDurationWheel], [FluidTimeWheel]).
 *
 * **Le misure sono quelle di `UIPickerView`**, prese dalle schermate di iOS 26 e 27: alta 216 dp, voci da 32 dp su un
 * cilindro di 84 dp di raggio (tre voci piene per lato e una quarta schiacciata, accorciate col coseno dell'angolo), la
 * fascia a capsula alta 34 dp e rientrata di 45 dp per lato come in iOS 26 (le colonne stanno dentro quello spazio),
 * grigia e piatta come in iOS (`quaternarySystemFill`, niente vetro), la voce scelta ingrandita di 1,12 e in peso normale
 * come le altre (solo l'unita' e' semibold), le voci fuori dalla fascia al 45% dell'inchiostro e piu' tenui verso i
 * bordi. Vedi [FluidWheelLook].
 *
 * **Il gesto.**
 *  - Un trascinamento in verticale la gira, 1:1 col dito; oltre la prima e l'ultima voce cede con l'elastico di UIKit.
 *  - Lasciata con velocita' **decelera come una lista di iOS** (0,998 a millisecondo) e si ferma esattamente su una voce:
 *    il punto proiettato si porta sulla voce piu' vicina e il moto si ritocca per arrivarci, senza rimbalzo. L'ultimo
 *    pixel lo chiude la molla dell'assestamento: il valore arriva ~0,13 s dopo che la ruota sembra ferma (F8.2c).
 *  - Un dito su una ruota che gira la **ferma**; sollevato senza muoversi, la posa sulla voce piu' vicina.
 *  - Un **tocco** su una voce sopra o sotto la fascia la porta al centro.
 *  - La ruota si prende il dito quando va in verticale per mezzo slop prima che di lato; se va prima di lato e' di chi
 *    sta sotto (un pager). Da li' consuma il gesto: dentro un foglio che si trascina, gira la ruota e non il foglio.
 *  - Un tic aptico per voce che passa sotto la fascia, con la rete dei 55 ms dei gesti continui: a un lancio veloce se ne
 *    sentono alcuni, non un ronzio, e sono i `DragTick` leggeri.
 *
 * **Il movimento ridotto** toglie l'inerzia lunga: un lancio porta al piu' una voce oltre quella sotto il dito, con un
 * assestamento di 0,20 s; lo scatto resta. Un valore cambiato da fuori si posa senza viaggio.
 *
 * **TalkBack**: ogni colonna e' un nodo regolabile (il nome, il valore detto, l'intervallo, «aumenta» e «diminuisci»
 * con le parole di `FluidLabels`, che su una ruota che gira all'infinito passano dall'ultima alla prima).
 *
 * **Tastiera fisica** (R39-AC): il Tab (o il D-pad) arriva a ogni colonna, con un anello dell'accento attorno al valore
 * scelto; freccia giù porta al centro la voce sotto (come `NumberPicker`), freccia su quella sopra, tenute premute
 * ripetono; sinistra e destra passano da una colonna all'altra. La fascia si porta in vista da sé. Col dito e col mouse la
 * ruota non prende il fuoco.
 *
 * **A riposo non ridisegna niente**; mentre gira si ridisegnano solo le voci (in disegno, nessuna ricomposizione) e il
 * moto non alloca per fotogramma. Le voci si misurano una volta. Le voci restano **nitide** anche durante l'inerzia:
 * le muove il dito (F8.2b).
 *
 * @param columns le colonne, da sinistra (da destra a sinistra si specchiano).
 * @param enabled spenta, la ruota e' a meta' opacita' e non risponde.
 * @param state stato pubblico opzionale (R40 · P-119) per leggere i valori al centro mentre gira ([FluidWheelPickerState.indices])
 *   e fermarla subito alla conferma ([FluidWheelPickerState.stop]).
 */
@Composable
fun FluidWheelPicker(
  columns: List<FluidWheelColumn>,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  state: FluidWheelPickerState = rememberFluidWheelPickerState(),
) {
  state.Bind(columns)
  FluidWheelColumns(columns, hold = state.hold, modifier, enabled)
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidWheelPicker(
  columns: List<FluidWheelColumn>,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) = FluidWheelPicker(
  columns = columns,
  modifier = modifier,
  enabled = enabled,
  state = rememberFluidWheelPickerState(),
)

/**
 * R40 · P-119 · Stato pubblico di [FluidWheelPicker]: dice se una colonna sta girando ([turning]), quali indici sono al
 * centro adesso ([indices], [selectedIndex], [showing]) e permette di fermare la ruota al volo alla conferma ([stop]),
 * senza aspettare la fine dell'inerzia.
 */
@Stable
class FluidWheelPickerState {
  internal val hold = FluidWheelHold()
  private var bindOwner: Any? = null
  private var attached: Boolean = false
  private var boundColumns: List<FluidWheelColumn> = emptyList()
  private var composedSelected: List<Int> = emptyList()
  private var snapshotSelected: List<Int>? by mutableStateOf(null)
  private var pendingSelected: List<Int>? by mutableStateOf(null)
  private var pendingFrom: List<Int>? = null
  private var attachedVersion: Int by mutableIntStateOf(0)
  private var readBeforeAttach: Boolean = false
  private var scope: CoroutineScope? = null
  private var pendingJob: Job? = null

  /** Vero mentre almeno una colonna gira per il dito e il suo valore non e' ancora arrivato al chiamante. */
  val turning: Boolean get() = hold.turning

  private fun currentBase(): List<Int> {
    @Suppress("UNUSED_VARIABLE")
    val version = attachedVersion
    @Suppress("UNUSED_VARIABLE")
    val snap = snapshotSelected
    val pending = pendingSelected
    if (!attached) {
      readBeforeAttach = true
      return emptyList()
    }
    if (hold.turning) return composedSelected
    return pending?.takeIf { pendingFrom == composedSelected } ?: composedSelected
  }

  /**
   * Gli indici al centro adesso per ogni colonna collegata: per una colonna che gira la voce nella fascia (o la piu' vicina
   * abilitata), per le altre quella gia' scelta. Vuoto se lo stato non e' collegato a nessun [FluidWheelPicker].
   */
  val indices: List<Int>
    get() = currentBase().mapIndexed { i, chosen -> showing(i, chosen) }

  /** L'indice al centro della prima colonna (comodo per un [FluidWheelPicker] a colonna singola); nullo se scollegato. */
  val selectedIndex: Int? get() = currentBase().firstOrNull()?.let { showing(0, it) }

  /** La voce nella fascia della colonna [column] se gira; se no [chosen], quella gia' scelta. */
  fun showing(column: Int, chosen: Int): Int =
    hold.drivers.getOrNull(column)?.takeIf { it.turning }?.restingIndex ?: chosen

  /**
   * Ferma ogni colonna che gira sulla voce al centro (rispettando `isEnabled`) e restituisce gli indici risultanti,
   * **senza** richiamare `onSelectedChange`: chi lo chiama adotta gli indici restituiti.
   */
  fun stop(chosen: List<Int>): List<Int> =
    chosen.mapIndexed { i, v -> showing(i, v) }.also { hold.stop() }

  /**
   * Ferma ogni colonna che gira sulla voce al centro, la consegna alle callback delle colonne cambiate e restituisce
   * gli indici risultanti. A ruota ferma restituisce gli indici correnti senza richiamare nessuna callback; due conferme
   * di fila danno gli stessi indici. Se il chiamante rifiuta/ignora il valore proposto, al rientro della ruota lo stato
   * e le chiamate successive a `stop()` tornano fedelmente al valore reale.
   */
  fun stop(): List<Int> {
    if (!attached) return emptyList()
    val cols = boundColumns
    if (cols.isEmpty()) return emptyList()
    val drivers = hold.drivers
    val before = pendingSelected?.takeIf { pendingFrom == composedSelected } ?: composedSelected
    val turningNow = BooleanArray(cols.size) { i -> drivers.getOrNull(i)?.turning == true }
    val landed = IntArray(cols.size) { i ->
      val d = drivers.getOrNull(i)
      if (turningNow[i] && d != null) d.restingIndex else before.getOrElse(i) { cols[i].selected }
    }
    val travelRows = IntArray(cols.size) { i ->
      val d = drivers.getOrNull(i)
      if (turningNow[i] && d != null) d.restingRows else 0
    }
    val result = landed.toList()
    if (turningNow.any { it }) {
      val changed = result != before || turningNow.indices.any { i ->
        turningNow[i] && cols[i].onTravel != null && travelRows[i] != 0
      }
      hold.stop(recheckRejection = changed)
      if (result != before) setPending(result, composedSelected)
      for (i in cols.indices) {
        if (!turningNow[i]) continue
        val col = cols[i]
        val travel = col.onTravel
        if (travel != null) {
          if (travelRows[i] != 0) travel(landed[i], travelRows[i])
        } else if (landed[i] != before.getOrElse(i) { col.selected }) {
          col.onSelectedChange(landed[i])
        }
      }
    }
    return result
  }

  private fun setPending(next: List<Int>, from: List<Int>) {
    pendingJob?.cancel()
    pendingFrom = from
    pendingSelected = next
    pendingJob = scope?.launch {
      withFrameNanos { }
      withFrameNanos { }
      pendingJob = null
      pendingFrom = null
      if (pendingSelected != null) pendingSelected = null
    }
  }

  private fun clearPending() {
    pendingJob?.cancel()
    pendingJob = null
    pendingFrom = null
    if (pendingSelected != null) pendingSelected = null
  }

  @Composable
  internal fun Bind(columns: List<FluidWheelColumn>) {
    val selected = columns.map { it.selected }
    val bindScope = rememberCoroutineScope()
    val token = remember { Any() }
    val changed = attached && composedSelected != selected
    bindOwner = token
    attached = true
    boundColumns = columns
    composedSelected = selected
    scope = bindScope
    SideEffect {
      if (changed) {
        clearPending()
        if (snapshotSelected != selected) snapshotSelected = selected
      } else if (readBeforeAttach) {
        readBeforeAttach = false
        if (snapshotSelected != selected) snapshotSelected = selected
        attachedVersion++
      }
    }
    DisposableEffect(this, token) {
      onDispose {
        if (bindOwner === token) {
          bindOwner = null
          attached = false
          boundColumns = emptyList()
          composedSelected = emptyList()
          scope = null
          readBeforeAttach = false
          clearPending()
          if (snapshotSelected != null) snapshotSelected = null
          attachedVersion++
        }
      }
    }
  }
}

/** R40 · P-119 · Crea e ricorda un [FluidWheelPickerState] per leggere o fermare un [FluidWheelPicker] alla conferma. */
@Composable
fun rememberFluidWheelPickerState(): FluidWheelPickerState = remember { FluidWheelPickerState() }

/**
 * R39-AC · Che cosa mostra adesso una ruota, per chi deve saperlo senza aspettare che si fermi. La ruota avvisa solo da ferma, e
 * un lancio dura anche tre secondi: chi ha un tasto che conferma, o la chiude, in mezzo avrebbe ancora il valore di prima del
 * gesto, mentre chi guarda ne vede un altro.
 *
 * Il modo di usarla e' uno: se [turning], leggere [shown] per ogni colonna, chiamare [stop] e fare di quei valori la scelta.
 * Lo fanno il foglio data e ora, il pannello «Ripeti», la capsula della durata e le ruote del mese e dell'anno.
 *
 * [turning] e [shown] leggono stati della ruota: chi li legge nella composizione si aggiorna mentre gira, mai a riposo.
 */
@Stable
internal class FluidWheelHold {
  private var boundDrivers: List<FluidWheelDriver> = emptyList()
  private var driversVersion: Int by mutableIntStateOf(0)
  private var readBeforeBind: Boolean = false

  internal val drivers: List<FluidWheelDriver>
    get() {
      @Suppress("UNUSED_VARIABLE")
      val version = driversVersion
      if (boundDrivers.isEmpty()) readBeforeBind = true
      return boundDrivers
    }

  /** Vero mentre almeno una colonna gira per il dito e il suo valore non e' ancora arrivato al chiamante. */
  val turning: Boolean get() = drivers.any { it.turning }

  /** La voce nella fascia della colonna [column] se gira; se no [chosen], quella gia' scelta. */
  fun shown(column: Int, chosen: Int): Int = drivers.getOrNull(column)?.takeIf { it.turning }?.centred ?: chosen

  /** Ferma ogni colonna che gira sulla voce che sta al centro, senza avvisare il chiamante: i valori li ha letti da [shown]. */
  @JvmOverloads
  fun stop(recheckRejection: Boolean = false) = boundDrivers.forEach { it.stopOnCentre(recheckRejection) }

  /** La ruota composta adesso; finche' resta. */
  @Composable
  fun Bind(drivers: List<FluidWheelDriver>) {
    val changed = boundDrivers.isNotEmpty() && boundDrivers !== drivers
    boundDrivers = drivers
    SideEffect {
      if (changed || readBeforeBind) {
        readBeforeBind = false
        driversVersion++
      }
    }
    DisposableEffect(this, drivers) {
      onDispose {
        if (boundDrivers === drivers) {
          boundDrivers = emptyList()
          readBeforeBind = false
          driversVersion++
        }
      }
    }
  }
}

/**
 * R39-AC · Il posto di un tasto che conferma quello che mostra una ruota: [onPress] arriva quando il dito (o il tasto del
 * mouse) **scende** su [content]. Li' si ferma la ruota: fra il tocco e il rilascio un lancio farebbe un'altra voce, e si
 * consegnerebbe un valore che chi ha premuto non aveva visto. Non consuma niente, il tasto resta com'e'.
 */
@Composable
internal fun FluidWheelConfirmBox(onPress: () -> Unit, content: @Composable BoxScope.() -> Unit) {
  val press by rememberUpdatedState(onPress)
  Box(
    Modifier.pointerInput(Unit) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        press()
      }
    },
    content = content,
  )
}

/** [FluidWheelPicker], con [hold] che dice le voci al centro mentre gira. */
@Composable
internal fun FluidWheelColumns(
  columns: List<FluidWheelColumn>,
  hold: FluidWheelHold?,
  modifier: Modifier,
  enabled: Boolean,
) {
  val driverScope = rememberCoroutineScope()
  val drivers = remember(columns.size, driverScope) { List(columns.size) { i -> FluidWheelDriver(driverScope, columns[i]) } }
  hold?.Bind(drivers)
  val scheme = MaterialTheme.colorScheme
  val density = LocalDensity.current
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val haptics = LocalFluidHaptics.current
  val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
  val labels = LocalFluidLabels.current.dateTime
  val rowPx = with(density) { fluidWheelRowHeight(density.fontScale).toPx() }
  val bandPx = rowPx + with(density) { FluidWheelLook.BandExtra.toPx() }

  SideEffect {
    for (i in drivers.indices) drivers[i].update(columns[i], rowPx, reducedMotion, haptics, enabled)
  }

  val rowStyle = fluidWheelRowStyle(MaterialTheme.typography.headlineSmall)
  val unitStyle = MaterialTheme.typography.titleMedium
  val measurer = rememberTextMeasurer(cacheSize = 0)
  val ink = scheme.onSurface
  val bandFill = fluidWheelBandFill(GlassDefaults.isDarkSurface())
  val unitGapPx = with(density) { FluidWheelLook.UnitGap.toPx() }

  BoxWithConstraints(
    modifier
      .fluidDimmed(enabled, 0.5f)
      .fillMaxWidth()
      .height(FluidWheelDefaults.Height),
  ) {
    // La fascia rientra come in iOS 26, e le colonne stanno nello stesso spazio: il valore scelto resta dentro la capsula.
    val inset = fluidWheelBandInset(maxWidth)
    // 1. La fascia, ferma: una capsula alta 34 dp, rientrata, grigia e piatta come in iOS 26 e 27 (timer di Orologio,
    // HIG; fino a iOS 18 era un rettangolo a raggio 8). Non galleggia sul contenuto: non e' vetro (F8.2c).
    Box(
      Modifier
        .align(Alignment.Center)
        .fillMaxWidth()
        .padding(horizontal = inset)
        .height(with(density) { bandPx.toDp() })
        .background(bandFill, FluidCapsuleShape),
    )
    // 2. Le voci fuori dalla fascia.
    Row(Modifier.matchParentSize().padding(horizontal = inset)) {
      columns.forEachIndexed { i, column ->
        key(i) {
          val texts = rememberWheelLabels(measurer, rowStyle, unitStyle, column)
          WheelCanvas(drivers[i], texts, column, bandPx, inner = false, ink, isLtr, unitGapPx)
        }
      }
    }
    // 3. Le voci dentro la fascia, sopra; i gesti e i nodi per TalkBack, una colonna per nodo.
    Row(Modifier.matchParentSize().padding(horizontal = inset)) {
      columns.forEachIndexed { i, column ->
        key(i) {
          val driver = drivers[i]
          val texts = rememberWheelLabels(measurer, rowStyle, unitStyle, column)
          LaunchedEffect(driver, column.selected, column.count, column.cyclic) { driver.follow(column.selected) }
          Box(
            Modifier
              .weight(column.weight.coerceAtLeast(0.01f))
              .fillMaxHeight()
              .wheelSemantics(driver, column, enabled, labels.increase, labels.decrease)
              .wheelKeys(driver, enabled, bandPx, rowPx, scheme.primary)
              .then(if (enabled) Modifier.wheelGesture(driver) else Modifier),
          ) {
            WheelCanvasBox(driver, texts, column, bandPx, ink, isLtr, unitGapPx)
          }
        }
      }
    }
  }
}

/** Quanto e' alta una voce col testo a [fontScale]: [FluidWheelDefaults.RowHeight], che cresce fino a [FluidWheelLook.MaxRowScale]. */
internal fun fluidWheelRowHeight(fontScale: Float): Dp =
  FluidWheelDefaults.RowHeight * fontScale.coerceIn(1f, FluidWheelLook.MaxRowScale)

/** Quanto e' alta la fascia del valore scelto col testo a [fontScale]. */
internal fun fluidWheelBandHeight(fontScale: Float): Dp = fluidWheelRowHeight(fontScale) + FluidWheelLook.BandExtra

/**
 * Il margine della fascia (e delle colonne) su una ruota larga [width]: [FluidWheelLook.BandInset], 45 dp come iOS 26,
 * ma mai oltre [FluidWheelLook.BandInsetMaxFraction] della larghezza.
 */
internal fun fluidWheelBandInset(width: Dp): Dp =
  minOf(FluidWheelLook.BandInset, width * FluidWheelLook.BandInsetMaxFraction)

// ---------------------------------------------------------------------------------------------
// Il disegno
// ---------------------------------------------------------------------------------------------

@Composable
private fun RowScope.WheelCanvas(
  driver: FluidWheelDriver,
  texts: WheelLabels,
  column: FluidWheelColumn,
  bandPx: Float,
  inner: Boolean,
  ink: Color,
  isLtr: Boolean,
  unitGapPx: Float,
) {
  Canvas(Modifier.weight(column.weight.coerceAtLeast(0.01f)).fillMaxHeight()) {
    drawWheel(driver, texts, column, bandPx, inner, ink, isLtr, unitGapPx)
  }
}

@Composable
private fun WheelCanvasBox(
  driver: FluidWheelDriver,
  texts: WheelLabels,
  column: FluidWheelColumn,
  bandPx: Float,
  ink: Color,
  isLtr: Boolean,
  unitGapPx: Float,
) {
  Canvas(Modifier.fillMaxSize()) {
    drawWheel(driver, texts, column, bandPx, inner = true, ink, isLtr, unitGapPx)
  }
}

/**
 * Le voci di una colonna in vista, sul cilindro. Fuori dalla fascia ([inner] falso) si ritaglia via la fascia, dentro si
 * ritaglia la fascia e si ingrandisce attorno al centro. Legge la posizione qui, in disegno: girare la ruota ridisegna e
 * basta.
 */
private fun DrawScope.drawWheel(
  driver: FluidWheelDriver,
  texts: WheelLabels,
  column: FluidWheelColumn,
  bandPx: Float,
  inner: Boolean,
  ink: Color,
  isLtr: Boolean,
  unitGapPx: Float,
) {
  val position = driver.position
  val rowPx = driver.rowPx
  if (rowPx <= 0f || column.count <= 0) return
  val w = size.width
  val h = size.height
  val center = h / 2f
  val radius = fluidWheelRadius(h)
  val bandTop = center - bandPx / 2f
  val bandBottom = center + bandPx / 2f
  val anchor = texts.anchorX(w, column, isLtr, unitGapPx)
  if (inner) {
    clipRect(0f, bandTop, w, bandBottom) {
      withTransform({ scale(FluidWheelLook.Magnification, FluidWheelLook.Magnification, Offset(anchor.pivot, center)) }) {
        drawRows(driver, texts, column, position, rowPx, radius, center, anchor, inner = true, ink)
      }
      // L'unita' sta ferma nella fascia: e' della colonna, non della voce.
      val unit = texts.unit
      if (unit != null) {
        val x = if (isLtr) anchor.number + unitGapPx else anchor.number - unitGapPx - unit.size.width
        drawText(unit, color = ink, topLeft = Offset(x, center - unit.size.height / 2f))
      }
    }
  } else {
    clipRect(0f, bandTop, w, bandBottom, clipOp = ClipOp.Difference) {
      drawRows(driver, texts, column, position, rowPx, radius, center, anchor, inner = false, ink)
    }
  }
}

private fun DrawScope.drawRows(
  driver: FluidWheelDriver,
  texts: WheelLabels,
  column: FluidWheelColumn,
  position: Float,
  rowPx: Float,
  radius: Float,
  center: Float,
  anchor: WheelAnchor,
  inner: Boolean,
  ink: Color,
) {
  val count = column.count
  val reach = ceil((PI / 2.0) * radius / rowPx).toInt() + 1
  val base = floor(position).toInt()
  val enabled = column.isEnabled
  for (row in base - reach..base + reach + 1) {
    val index = if (column.cyclic) fluidDetentWrap(row, count) else row
    if (index < 0 || index >= count) continue
    val angle = fluidWheelAngle(row - position, rowPx, radius)
    if (abs(angle) >= HalfPi) continue
    // Sul cilindro: a `R·sin` dal centro, accorciata del coseno (le schermate di iOS non mostrano altra prospettiva).
    val y = center + radius * sin(angle)
    val scaleY = cos(angle)
    var alpha = if (inner) 1f else FluidWheelLook.OuterInk * fluidWheelFade(angle)
    if (enabled != null && !enabled(index)) alpha *= FluidWheelLook.DisabledInk
    if (alpha <= 0.004f) continue
    val layout = texts.row(index)
    val left = anchor.left(layout.size.width.toFloat())
    withTransform({
      scale(1f, scaleY, Offset(anchor.pivot, y))
    }) {
      drawText(layout, color = ink, topLeft = Offset(left, y - layout.size.height / 2f), alpha = alpha.coerceIn(0f, 1f))
    }
  }
  // Per le prove di riposo: quante volte una colonna e' stata disegnata (un campo, non uno stato: non ricompone).
  driver.drawnFrames++
}

/** L'angolo sul cilindro di una voce che dista [offsetRows] voci dal centro, su una ruota di raggio [radiusPx]. */
internal fun fluidWheelAngle(offsetRows: Float, rowPx: Float, radiusPx: Float): Float =
  if (radiusPx <= 0f) 0f else offsetRows * rowPx / radiusPx

/** Il raggio del cilindro di una ruota alta [heightPx]: [FluidWheelLook.RadiusFraction] dell'altezza. */
internal fun fluidWheelRadius(heightPx: Float): Float = heightPx * FluidWheelLook.RadiusFraction

/** La dissolvenza delle voci fuori dalla fascia all'[angle] dal centro: `exp(−FadePerRadian·|angolo|)`. */
internal fun fluidWheelFade(angle: Float): Float = exp(-FluidWheelLook.FadePerRadian * abs(angle))

/**
 * Quale voce sta sotto un tocco a [dyPx] dal centro (in giu' positivo), su una ruota a [position]: l'inverso del cilindro.
 * Un tocco oltre il bordo prende la voce di bordo.
 */
internal fun fluidWheelRowAt(dyPx: Float, position: Float, rowPx: Float, radiusPx: Float): Float {
  if (rowPx <= 0f || radiusPx <= 0f) return fluidDetentRound(position)
  val s = (dyPx / radiusPx).coerceIn(-1f, 1f)
  // La prospettiva sposta appena le voci verso il centro: l'inverso esatto non serve a un dito largo 40 dp.
  val angle = asin(s)
  return fluidDetentRound(position + angle * radiusPx / rowPx)
}

private const val HalfPi: Float = (PI / 2.0).toFloat()

/** Dove si allinea il testo di una colonna: il bordo sinistro di una voce larga `width`, e il perno delle scale. */
private class WheelAnchor {
  var align: Int = AlignCenter
  var x: Float = 0f
  var pivot: Float = 0f
  var number: Float = 0f

  fun left(width: Float): Float = when (align) {
    AlignStart -> x
    AlignEnd -> x - width
    else -> x - width / 2f
  }

  companion object {
    const val AlignStart = 0
    const val AlignCenter = 1
    const val AlignEnd = 2
  }
}

/**
 * Le voci misurate di una colonna, una volta sola: le piccole (fino a [DirectCapacity] voci, i minuti) in un elenco
 * diretto, le lunghe in un anello delle ultime [RingCapacity]. Misurare a ogni fotogramma allocherebbe un testo per voce.
 */
private class WheelLabels(
  private val measurer: TextMeasurer,
  private val style: TextStyle,
  private val column: FluidWheelColumn,
  unitStyle: TextStyle,
) {
  private val direct: Array<TextLayoutResult?>? = if (column.count in 1..DirectCapacity) arrayOfNulls(column.count) else null
  private val ringKeys = IntArray(RingCapacity) { -1 }
  private val ringValues = arrayOfNulls<TextLayoutResult>(RingCapacity)
  private var ringNext = 0
  private val anchor = WheelAnchor()
  private var widest = -1f

  val unit: TextLayoutResult? = column.unit?.let { measurer.measure(it, unitStyle, maxLines = 1, softWrap = false) }

  fun row(index: Int): TextLayoutResult {
    val table = direct
    if (table != null) {
      return table[index] ?: measure(index).also { table[index] = it }
    }
    for (i in 0 until RingCapacity) if (ringKeys[i] == index) return ringValues[i]!!
    val layout = measure(index)
    ringKeys[ringNext] = index
    ringValues[ringNext] = layout
    ringNext = (ringNext + 1) % RingCapacity
    return layout
  }

  private fun measure(index: Int): TextLayoutResult =
    measurer.measure(column.label(index), style, maxLines = 1, softWrap = false)

  /** Il punto d'allineamento in una colonna larga [width]: calcolato una volta per larghezza. */
  fun anchorX(width: Float, column: FluidWheelColumn, isLtr: Boolean, unitGapPx: Float): WheelAnchor {
    if (widest < 0f) {
      // La voce piu' larga fra la prima e l'ultima: con le cifre tabulari, quella con piu' cifre.
      widest = max(row(0).size.width, row(column.count - 1).size.width).toFloat()
    }
    val unitWidth = unit?.size?.width?.toFloat() ?: 0f
    val align = column.textAlign
    val start = if (isLtr) WheelAnchor.AlignStart else WheelAnchor.AlignEnd
    val end = if (isLtr) WheelAnchor.AlignEnd else WheelAnchor.AlignStart
    if (unit != null) {
      // Il numero e la sua unita' come un blocco centrato nella colonna; il numero allineato al suo bordo verso l'unita'.
      val block = widest + unitGapPx + unitWidth
      val blockStart = (width - block) / 2f
      anchor.align = end
      anchor.x = if (isLtr) blockStart + widest else width - blockStart - widest
      anchor.number = anchor.x
      anchor.pivot = anchor.x
      return anchor
    }
    when (align) {
      // A un lato, staccate dal bordo della colonna di due spazi d'unita': le colonne di un'ora si stringono al centro
      // della ruota (ore a destra, minuti a sinistra), come in iOS.
      TextAlign.Start, TextAlign.Left -> {
        anchor.align = start
        anchor.x = if (isLtr) unitGapPx * 2f else width - unitGapPx * 2f
      }
      TextAlign.End, TextAlign.Right -> {
        anchor.align = end
        anchor.x = if (isLtr) width - unitGapPx * 2f else unitGapPx * 2f
      }
      else -> {
        anchor.align = WheelAnchor.AlignCenter
        anchor.x = width / 2f
      }
    }
    anchor.number = anchor.x
    anchor.pivot = if (anchor.align == WheelAnchor.AlignCenter) width / 2f else anchor.x
    return anchor
  }

  companion object {
    const val DirectCapacity = 400
    const val RingCapacity = 48
  }
}

/**
 * Da quante voci di distanza dallo zero una ruota che gira torna nel primo giro, a ruota ferma: 16 384. Li' il passo di un
 * Float e' 1/512 di voce (un decimo di pixel su una voce di 64 px): nessun salto si vede, e prima nessuna posizione cambia.
 */
internal const val RebaseRows: Float = 16_384f

@Composable
private fun rememberWheelLabels(
  measurer: TextMeasurer,
  style: TextStyle,
  unitStyle: TextStyle,
  column: FluidWheelColumn,
): WheelLabels = remember(measurer, style, unitStyle, column.label, column.count, column.unit, column.textAlign) {
  WheelLabels(measurer, style, column, unitStyle)
}

// ---------------------------------------------------------------------------------------------
// Il moto
// ---------------------------------------------------------------------------------------------

/**
 * Lo stato vivo di una colonna: dove sta la ruota, chi la muove, cosa suona. La posizione e' in voci (la voce `i` al
 * centro a `i`), e su una ruota che gira all'infinito non ha limiti: l'indice e' quello modulo [count].
 */
@Stable
internal class FluidWheelDriver(
  private val scope: CoroutineScope,
  column: FluidWheelColumn,
) {
  /**
   * La posizione disegnata, in voci. Letta solo in disegno. Su una ruota che non gira nasce dentro le voci: una scelta
   * fuori (100 su 10 voci) parte dall'ultima, non da una ruota vuota (R2, difetto 31).
   */
  var position: Float
    get() = drawn.floatValue
    private set(value) {
      drawn.floatValue = value
      if (turning) gear?.turned()
    }
  private val drawn = mutableFloatStateOf(fluidWheelBirthRow(column))

  /** Quante volte una colonna e' stata disegnata (per le prove di riposo): non uno stato, non ricompone. */
  var drawnFrames: Int = 0

  var rowPx: Float = 0f
    private set
  var count: Int = column.count
    private set
  var cyclic: Boolean = column.cyclic
    private set
  private var selected: Int = column.selected
  private var onSelectedChange: (Int) -> Unit = column.onSelectedChange
  private var onTravel: ((Int, Int) -> Unit)? = column.onTravel
  private var isEnabled: ((Int) -> Boolean)? = column.isEnabled
  private var gear: FluidWheelGear? = column.gear
  private var live: (() -> Int)? = column.live

  /**
   * La posizione (in voci, senza modulo) della voce scelta, da cui si contano le voci fatte (F8.2d): la ruota che si
   * ferma dice a [onTravel] `posa − ancora`, col segno. Si sposta quando la scelta cambia: alla posa, e quando la ruota
   * segue un valore da fuori.
   */
  private var anchorRow: Float = fluidWheelBirthRow(column)
  private var reducedMotion = false
  private var haptics: FluidHaptics? = null
  private var enabled = true

  private val inertia = FluidDetentInertia().apply { snapTo(fluidWheelBirthRow(column)) }
  private val notches = FluidSliderNotchGate()
  private var job: Job? = null
  private val frame: (Long) -> Long = { it }

  /** Vero mentre il dito la tiene. */
  var dragging: Boolean = false
    private set

  /** Vero mentre si muove da sola (lancio, assestamento, tocco). */
  val moving: Boolean get() = job?.isActive == true

  /**
   * R39-AC · Vero da quando il dito la prende a quando il chiamante sa dove si e' fermata: in mezzo la voce al centro
   * ([centred]) e la scelta del chiamante sono due cose diverse, e chi guarda vede la prima. Falso mentre insegue un valore
   * gia' scelto (l'app, TalkBack, la tastiera). E' uno stato, e cambia due volte a gesto: a riposo non scrive niente.
   */
  var turning: Boolean
    get() = spinning.value
    private set(value) {
      if (spinning.value == value) return
      spinning.value = value
      if (value) gear?.turned() else gear?.rested()
    }
  private val spinning = mutableStateOf(false)

  /** R39-AC · Vero mentre la muove un'altra ruota ([gearTo]): la posizione e' di quella, e nessuna scelta la richiama. */
  private var geared = false

  /** R39-AC · Le voci fatte dalla scelta a quella al centro, col segno: quelle che la posa dira' a [onTravel]. */
  val turnedRows: Int get() = (fluidDetentRound(position) - anchorRow).roundToInt()

  /** La voce scelta, o quella che vale adesso se la colonna la muove un'altra. */
  private fun chosen(index: Int = selected): Int = live?.invoke()?.takeIf { it >= 0 } ?: index

  /** L'altezza del cilindro, per l'elastico e per il tocco: la scrive il gesto. */
  var heightPx: Float = 0f

  fun update(column: FluidWheelColumn, rowPx: Float, reducedMotion: Boolean, haptics: FluidHaptics, enabled: Boolean) {
    this.rowPx = rowPx
    this.count = column.count
    this.cyclic = column.cyclic
    this.selected = column.selected
    this.onSelectedChange = column.onSelectedChange
    this.onTravel = column.onTravel
    this.isEnabled = column.isEnabled
    this.gear = column.gear
    this.live = column.live
    this.reducedMotion = reducedMotion
    this.haptics = haptics
    this.enabled = enabled
  }

  /** L'indice della voce al centro adesso. */
  val centred: Int get() = indexOf(fluidDetentRound(position))

  /** R40 · P-119 · L'indice su cui [stopOnCentre] fermera' la colonna (al centro, o la piu' vicina abilitata). */
  val restingIndex: Int get() = indexOf(restRow())

  /** R40 · P-119 · Le voci fatte dalla scelta fino alla riga su cui [stopOnCentre] si ferma, col segno. */
  val restingRows: Int get() = (restRow() - anchorRow).roundToInt()

  /** R39-AC · La riga (senza modulo) su cui fermarsi adesso: quella al centro, o la piu' vicina che si puo' scegliere. */
  private fun restRow(): Float {
    val row = fluidDetentRound(position).let { if (cyclic) it else it.coerceIn(0f, lastIndex) }
    val allowed = isEnabled ?: return row
    val index = indexOf(row)
    if (allowed(index)) return row
    val other = fluidWheelNearestEnabled(index, count, cyclic, allowed)
    return if (other < 0) row else fluidDetentNearest(row, other, count, cyclic)
  }

  /**
   * R39-AC · Ferma qui la ruota che il dito ha lasciato andare: la voce al centro resta al centro, e la corsa non cambia
   * piu' il valore da sola. Non avvisa il chiamante: lo chiama chi il valore se lo prende adesso («Conferma» del foglio data
   * e ora). Se nessun gesto e' in corso non fa niente.
   */
  @JvmOverloads
  fun stopOnCentre(recheckRejection: Boolean = false) {
    if (!turning || count <= 0) return
    val row = restRow()
    anchorRow = row
    glideTo(row, recheckRejection)
  }

  /** La ruota raggiunge [row], gia' scelta: un assestamento corto che non avvisa nessuno. */
  private fun glideTo(row: Float, recheckRejection: Boolean = false) {
    job?.cancel()
    job = null
    turning = false
    val landed = indexOf(row)
    if (dragging || reducedMotion || rowPx <= 0f || position == row) {
      inertia.snapTo(row)
      position = row
      notches.restart(landed)
      if (!dragging && (recheckRejection || chosen() != landed)) {
        job = scope.launch {
          withFrameNanos(frame)
          withFrameNanos(frame)
          job = null
          if (!dragging && !turning && chosen() != landed) follow(selected)
        }
      }
    } else {
      run(row, 0f, settle = true, report = false, recheckDelay = recheckRejection)
    }
  }

  // --- Mossa da un'altra ruota (R39-AC) --------------------------------------------------------

  /** Un'altra ruota, che gira per il dito, porta questa a [row]. Il dito che la tiene, o il suo lancio, vince. */
  fun gearTo(row: Float) {
    if (dragging || turning || count <= 0) return
    if (!geared) {
      job?.cancel()
      job = null
      geared = true
    }
    anchorRow = fluidDetentRound(row)
    position = row
  }

  /**
   * L'altra ruota si e' fermata. Due fotogrammi dopo, quando il chiamante ha risposto, questa va sulla sua scelta: di solito
   * c'e' gia'; se l'ha rifiutata torna indietro, e se e' rimasta fra due voci finisce il passo.
   */
  fun gearRest() {
    if (!geared) return
    geared = false
    inertia.snapTo(position)
    notches.restart(centred)
    job = scope.launch {
      withFrameNanos(frame)
      withFrameNanos(frame)
      job = null
      follow(selected)
    }
  }

  private fun indexOf(row: Float): Int {
    val r = row.roundToInt()
    return if (cyclic) fluidDetentWrap(r, count) else r.coerceIn(0, max(0, count - 1))
  }

  private val lastIndex: Float get() = max(0, count - 1).toFloat()

  // --- Il dito ----------------------------------------------------------------------------------

  /** Il dito e' sceso: la ruota si ferma dov'e'. Vero se si stava muovendo. */
  fun grab(): Boolean {
    val wasMoving = moving
    job?.cancel()
    job = null
    inertia.snapTo(position)
    notches.restart(centred)
    return wasMoving
  }

  fun startDrag() {
    dragging = true
    geared = false
    turning = true
    notches.restart(centred)
  }

  /** La posizione «grezza», senza elastico, da cui si misura il trascinamento. */
  fun rawPosition(): Float {
    if (cyclic || rowPx <= 0f) return position
    val dimension = heightPx
    return when {
      position < 0f -> -inverseRubberBandTranslation(-position * rowPx, dimension) / rowPx
      position > lastIndex -> lastIndex + inverseRubberBandTranslation((position - lastIndex) * rowPx, dimension) / rowPx
      else -> position
    }
  }

  /** Il dito porta la ruota a [raw] (in voci, senza elastico). */
  fun dragTo(raw: Float, uptimeMillis: Long, speed: Float) {
    turning = true
    position = if (cyclic || rowPx <= 0f) raw else {
      val dimension = heightPx
      when {
        raw < 0f -> -rubberBandTranslation(-raw * rowPx, dimension) / rowPx
        raw > lastIndex -> lastIndex + rubberBandTranslation((raw - lastIndex) * rowPx, dimension) / rowPx
        else -> raw
      }
    }
    tick(uptimeMillis, speed)
  }

  /** Il dito si e' alzato con [speed] voci al secondo. */
  fun release(speed: Float) {
    dragging = false
    val lower = if (cyclic) null else 0f
    val upper = if (cyclic) null else lastIndex
    val outside = !cyclic && (position < 0f || position > lastIndex)
    if (outside) {
      run(position.coerceIn(0f, lastIndex), speed, settle = true)
      return
    }
    val target = fluidDetentLanding(position, speed, reducedMotion, lower, upper)
    if (reducedMotion) {
      run(target, 0f, settle = true, response = FluidDetentMotion.ReducedSettleResponseSeconds)
    } else {
      run(target, speed, settle = false)
    }
  }

  /** Un tocco a [dyPx] dal centro: la voce che sta li' viene al centro. */
  fun tapAt(dyPx: Float) {
    var target = fluidWheelRowAt(dyPx, position, rowPx, fluidWheelRadius(heightPx))
    if (!cyclic) target = target.coerceIn(0f, lastIndex)
    if (target == fluidDetentRound(position) && position == target) return
    run(target, 0f, settle = true, response = if (reducedMotion) FluidDetentMotion.ReducedSettleResponseSeconds else FluidDetentMotion.SettleResponseSeconds)
  }

  // --- Da fuori ---------------------------------------------------------------------------------

  /** Il chiamante dice che la voce scelta e' [index]: la ruota ci va, se non c'e' gia' e il dito non la sta muovendo. */
  fun follow(index: Int) {
    if (dragging || turning || geared || count <= 0) return
    val wanted = chosen(index).coerceIn(0, count - 1)
    if (moving) {
      // R39-AC: sta gia' inseguendo una scelta e ne arriva un'altra (una freccia tenuta premuta): cambia meta adesso, dalla
      // meta di prima, senza aspettare di arrivarci. Se no il valore corre e la ruota mostra ancora quello vecchio.
      val next = fluidDetentNearest(inertia.target, wanted, count, cyclic)
      if (next == inertia.target) return
      anchorRow = next
      run(next, inertia.velocity, settle = true, response = FluidDetentMotion.FollowResponseSeconds, report = false)
      return
    }
    // Una ruota che non gira e sta fuori dalle sue voci (nata fuori, o con meno voci di prima) non mostrerebbe niente:
    // centred, gia' portato dentro, direbbe «ci sono» (R2, difetto 31). Torna dentro di colpo: non e' un moto da vedere.
    val outside = !cyclic && (position < 0f || position > lastIndex)
    if (!outside && centred == wanted && position == fluidDetentRound(position)) {
      anchorRow = position
      return
    }
    val target = fluidDetentNearest(position, wanted, count, cyclic)
    // La scelta e' gia' quella nuova: le voci del prossimo gesto si contano da li', anche se il dito la prende a meta'.
    anchorRow = target
    if (outside || reducedMotion || rowPx <= 0f) {
      inertia.snapTo(target)
      position = target
      notches.restart(wanted)
      return
    }
    run(target, 0f, settle = true, response = FluidDetentMotion.FollowResponseSeconds, report = false)
  }

  /**
   * TalkBack, un'azione: la voce [index] e' chiesta subito al chiamante; la ruota la segue quando arriva. [rows] sono le
   * voci fatte per arrivarci (un passo: ±1); di serie la strada corta. R39-AC: se la ruota sta ancora girando per un lancio,
   * l'azione la ferma; prima la corsa finiva dopo e riscriveva il valore appena scelto.
   */
  fun select(index: Int, rows: Int? = null): Boolean {
    if (!enabled || count <= 0) return false
    val wanted = if (cyclic) fluidDetentWrap(index, count) else index.coerceIn(0, count - 1)
    val allowed = isEnabled
    if (allowed != null && !allowed(wanted)) return false
    // Senza passi, la strada corta: dalla voce scelta o, se la ruota gira, da quella al centro dopo le voci gia' fatte.
    val moved = rows ?: if (turning) turnedRows + fluidWheelShortestRows(centred, wanted, count, cyclic)
      else fluidWheelShortestRows(selected, wanted, count, cyclic)
    if (turning) {
      val row = fluidDetentNearest(position, wanted, count, cyclic)
      anchorRow = row
      glideTo(row)
    }
    val travel = onTravel
    if (travel != null) {
      if (moved != 0) travel(wanted, moved)
    } else if (wanted != selected || live != null) {
      onSelectedChange(wanted)
    }
    return true
  }

  /** Un passo di [delta] voci dal valore scelto o, se il dito l'ha lanciata e gira ancora, da quello che sta al centro. */
  fun step(delta: Int): Boolean {
    if (!enabled || count <= 0) return false
    val row = if (turning) restRow() else null
    val from = if (row != null) indexOf(row) else chosen()
    val done = if (row != null) (row - anchorRow).roundToInt() else 0
    val next = from + delta
    if (!cyclic && (next < 0 || next >= count)) return row != null && select(from, rows = done)
    return select(next, rows = done + delta)
  }

  // --- Il motore --------------------------------------------------------------------------------

  private fun run(
    target: Float,
    speed: Float,
    settle: Boolean,
    response: Double = FluidDetentMotion.SettleResponseSeconds,
    report: Boolean = true,
    recheckDelay: Boolean = false,
  ) {
    job?.cancel()
    geared = false
    turning = report
    if (settle) inertia.springTo(position, speed, target, rowPx, response) else inertia.flingTo(position, speed, target, rowPx)
    job = scope.launch {
      val self = coroutineContext[Job]
      val glide: suspend () -> Unit = {
        var last = -1L
        while (inertia.moving) {
          val now = withFrameNanos(frame)
          val dt = if (last < 0L) 0f else (now - last) / 1e9f
          last = now
          inertia.step(dt)
          position = inertia.position
          // Un valore cambiato da fuori (l'app, TalkBack) non vibra: il dito non ha fatto niente, come nello scrubber.
          if (report) tick(now / 1_000_000L, inertia.velocity)
        }
        position = inertia.position
        if (report) {
          land()
        } else {
          notches.restart(centred)
          if (recheckDelay) {
            withFrameNanos(frame)
            withFrameNanos(frame)
          }
          // R2 (difetto 32): un secondo cambio da fuori arrivato mentre questa molla correva non aveva trovato la ruota
          // libera; a ruota ferma si ricontrolla, e se la scelta non e' quella al centro la ruota la raggiunge.
          if (!dragging) {
            job = null
            follow(selected)
          }
        }
        // Ferma davvero: nessuna corsa nuova partita da qui (un rifiuto, il secondo cambio).
        if (job == null || job === self) rebase()
      }
      // F8.1b: la corsa partita dal dito (lancio, assestamento, tocco), posa compresa, conta come il dito: il numero che
      // mostra la voce scelta cambia di colpo, nitido. Quella che segue un valore dell'app no.
      if (report) fluidFingerMotion(glide) else glide()
    }
  }

  /** La ruota si e' fermata: una voce che non si puo' scegliere scivola alla piu' vicina; poi lo si dice al chiamante. */
  private suspend fun land() {
    val index = centred
    val allowed = isEnabled
    if (allowed != null && !allowed(index)) {
      val alternative = fluidWheelNearestEnabled(index, count, cyclic, allowed)
      if (alternative >= 0 && alternative != index) {
        val target = fluidDetentNearest(position, alternative, count, true).let { if (cyclic) it else alternative.toFloat() }
        inertia.springTo(position, 0f, target, rowPx, FluidDetentMotion.SettleResponseSeconds)
        var last = -1L
        while (inertia.moving) {
          val now = withFrameNanos(frame)
          val dt = if (last < 0L) 0f else (now - last) / 1e9f
          last = now
          inertia.step(dt)
          position = inertia.position
          tick(now / 1_000_000L, 0f)
        }
        position = inertia.position
      }
    }
    val landed = centred
    val landedRow = fluidDetentRound(position)
    // Le voci fatte davvero dalla scelta di prima, col segno (F8.2d): un lancio di 6 ore, o di 18, o un giro intero.
    val rows = (landedRow - anchorRow).roundToInt()
    val travel = onTravel
    val asked = if (travel != null) rows != 0 else landed != selected || live != null
    anchorRow = landedRow
    if (asked) {
      if (travel != null) travel(landed, rows) else onSelectedChange(landed)
    }
    // Da qui la scelta del chiamante e' quella al centro (R39-AC).
    turning = false
    if (asked) {
      // Il chiamante puo' rifiutare: due fotogrammi dopo (la ricomposizione e' passata) la ruota torna alla sua voce.
      withFrameNanos(frame)
      withFrameNanos(frame)
      if (!dragging && chosen() != landed) {
        job = null
        follow(selected)
      }
    }
    // R4 (Muse 19): le voci sono calate mentre la ruota correva (una lista filtrata dalla rete) e l'app aveva gia' portato
    // la scelta dentro. La posa e' fuori dalle voci e la ruota sarebbe vuota: nessun cambio la richiamerebbe, perche' la
    // scelta e' gia' quella al centro. Torna sulla scelta come fa `follow`.
    if (!dragging && !cyclic && (position < 0f || position > lastIndex)) {
      job = null
      follow(selected)
    }
  }

  /**
   * A ruota ferma, su una ruota che gira e che si e' allontanata di [RebaseRows] voci, la posizione torna nel primo giro
   * (meno k giri interi): una ruota girata a lungo non cresce fino a perdere la frazione dei Float (gia' a 2^20 voci il
   * passo di un Float e' un ottavo di voce; oltre 2^24 il conto delle voci fatte sbaglia, R2). Il disegno e le voci fatte
   * non cambiano, perche' ancora e posizione si spostano insieme; sotto la soglia la posizione resta continua.
   */
  private fun rebase() {
    if (!cyclic || count <= 0 || dragging || abs(position) < RebaseRows) return
    val turns = kotlin.math.floor(position / count)
    if (turns == 0f) return
    val shift = turns * count
    position -= shift
    anchorRow -= shift
    inertia.snapTo(position)
  }

  /** Un tic se la voce al centro e' cambiata, con la rete dei 55 ms. */
  private fun tick(nowMillis: Long, speed: Float) {
    if (count <= 0) return
    if (notches.land(centred, nowMillis)) {
      val event = if (abs(speed) > FluidWheelLook.FastTickRowsPerSecond) FluidHapticEvent.DragTick else FluidHapticEvent.Tick
      haptics?.play(event)
    }
  }
}

/** Dove nasce una colonna: la sua scelta, portata dentro le voci se la ruota non gira (R2, difetto 31). */
internal fun fluidWheelBirthRow(column: FluidWheelColumn): Float =
  if (column.cyclic) column.selected.toFloat() else column.selected.coerceIn(0, max(0, column.count - 1)).toFloat()

/**
 * Le voci da [from] a [to] per la strada corta, col segno: su una ruota che gira all'infinito al piu' mezzo giro (a
 * meta' esatta, nel verso della differenza), su una che non gira la differenza. E' il moto di un'azione di TalkBack
 * senza passi («imposta»).
 */
internal fun fluidWheelShortestRows(from: Int, to: Int, count: Int, cyclic: Boolean): Int {
  var delta = to - from
  if (!cyclic || count <= 0) return delta
  val half = count / 2
  if (delta > half) delta -= count
  if (delta < -half) delta += count
  return delta
}

/** La voce piu' vicina a [index] che si puo' scegliere, o −1 se nessuna. A pari distanza vince quella prima. */
internal fun fluidWheelNearestEnabled(index: Int, count: Int, cyclic: Boolean, allowed: (Int) -> Boolean): Int {
  if (count <= 0) return -1
  if (allowed(index)) return index
  for (d in 1 until count) {
    val before = index - d
    val after = index + d
    val b = if (cyclic) fluidDetentWrap(before, count) else before
    val a = if (cyclic) fluidDetentWrap(after, count) else after
    if (b in 0 until count && allowed(b)) return b
    if (a in 0 until count && allowed(a)) return a
  }
  return -1
}

// ---------------------------------------------------------------------------------------------
// Il gesto e TalkBack
// ---------------------------------------------------------------------------------------------

// F8.1b: il dito muove un valore (un numero che lo mostra resta nitido, `FluidFingerDrive`).
private fun Modifier.wheelGesture(driver: FluidWheelDriver): Modifier = fluidFingerDrivesValue().pointerInput(driver) {
  val tracker = VelocityTracker()
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    driver.heightPx = size.height.toFloat()
    val wasMoving = driver.grab()
    tracker.resetTracking()
    tracker.addPosition(down.uptimeMillis, down.position)
    var claimed = wasMoving
    if (claimed) down.consume()
    var travel = Offset.Zero
    var anchorY = down.position.y
    var anchorRaw = driver.rawPosition()
    var pointer = down.id
    var released = false
    try {
      while (!claimed) {
        val event = awaitPointerEvent()
        val change = event.changes.fastFirstOrNull { it.id == pointer } ?: return@awaitEachGesture
        if (change.isConsumed) return@awaitEachGesture
        if (!change.pressed) {
          change.consume()
          released = true
          driver.tapAt(down.position.y - size.height / 2f)
          return@awaitEachGesture
        }
        tracker.addPosition(change.uptimeMillis, change.position)
        travel += change.positionChange()
        // Lo stesso arbitro dello slider, con gli assi scambiati: la ruota a mezzo slop in verticale, la pagina a uno
        // slop di lato.
        when (fluidSliderClaim(Offset(travel.y, travel.x), viewConfiguration.touchSlop)) {
          FluidSliderClaim.Slider -> {
            change.consume()
            claimed = true
            anchorY = change.position.y
            anchorRaw = driver.rawPosition()
          }
          FluidSliderClaim.Page -> return@awaitEachGesture
          FluidSliderClaim.Undecided -> Unit
        }
      }
      driver.startDrag()
      while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.fastFirstOrNull { it.id == pointer }
          ?: event.changes.fastFirstOrNull { it.pressed }?.also {
            pointer = it.id
            anchorY = it.position.y
            anchorRaw = driver.rawPosition()
          }
          ?: break
        // R39-AC: un gesto annullato arriva come un dito che si alza, gia' consumato. Non e' un lancio: la ruota si posa.
        if (!change.pressed && change.isConsumed) return@awaitEachGesture
        if (!change.pressed) {
          tracker.addPosition(change.uptimeMillis, change.position)
          change.consume()
          break
        }
        tracker.addPosition(change.uptimeMillis, change.position)
        val rowPx = driver.rowPx
        if (rowPx > 0f) {
          val speed = -tracker.calculateVelocity().y / rowPx
          driver.dragTo(anchorRaw + (anchorY - change.position.y) / rowPx, change.uptimeMillis, speed)
        }
        change.consume()
      }
      released = true
      val maxFling = viewConfiguration.maximumFlingVelocity
      val vy = tracker.calculateVelocity().y.coerceIn(-maxFling, maxFling)
      val rowPx = driver.rowPx
      driver.release(if (rowPx > 0f) -vy / rowPx else 0f)
    } finally {
      // Annullato a meta' (la pagina che se ne va, un altro gesto): la ruota si posa sulla voce piu' vicina.
      if (!released) driver.release(0f)
    }
  }
}

/**
 * R39-AC · La tastiera fisica su una colonna: il Tab ci arriva, freccia su e giu' girano di una voce. Come `clickable`, la
 * colonna e' un punto del fuoco solo con la tastiera: col dito aprire un foglio non deve portare il fuoco (e lo scorrimento)
 * sulla ruota. Fuoco e modo si leggono nel disegno: nessuna ricomposizione.
 */
@Composable
private fun Modifier.wheelKeys(driver: FluidWheelDriver, enabled: Boolean, bandPx: Float, rowPx: Float, ring: Color): Modifier {
  val modes = LocalInputModeManager.current
  val scope = rememberCoroutineScope()
  val requester = remember { BringIntoViewRequester() }
  var focused by remember { mutableStateOf(false) }
  var size by remember { mutableStateOf(Size.Zero) }
  return this
    .onSizeChanged { size = it.toSize() }
    .bringIntoViewRequester(requester)
    .onFocusChanged { state ->
      if (state.isFocused && !focused) {
        // Il fuoco porta in vista la colonna intera; in un corpo piu' basso della ruota se ne vedrebbe un pezzo a caso.
        // Queste due richieste dicono che cosa conta: la fascia con una voce per lato, o almeno la fascia.
        for (reach in floatArrayOf(bandPx / 2f + rowPx, bandPx / 2f + rowPx / 4f)) scope.launch {
          requester.bringIntoView(Rect(0f, size.height / 2f - reach, size.width, size.height / 2f + reach))
        }
      }
      focused = state.isFocused
    }
    .drawWithContent {
      drawContent()
      if (focused && modes.inputMode == InputMode.Keyboard) {
        val line = FocusRingWidth.toPx()
        drawRoundRect(
          color = ring,
          topLeft = Offset(line / 2f, (this.size.height - bandPx + line) / 2f),
          size = Size(this.size.width - line, bandPx - line),
          cornerRadius = CornerRadius((bandPx - line) / 2f),
          style = Stroke(line),
        )
      }
    }
    .onKeyEvent { event ->
      val delta = when (event.key) {
        Key.DirectionDown -> 1
        Key.DirectionUp -> -1
        else -> return@onKeyEvent false
      }
      if (!enabled || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return@onKeyEvent false
      // Anche il rilascio e' suo, e cosi' un capo della ruota: se no la freccia sposterebbe il fuoco a meta' di una pressione.
      if (event.type == KeyEventType.KeyDown) driver.step(delta)
      true
    }
    .focusProperties { canFocus = modes.inputMode == InputMode.Keyboard }
    .focusable(enabled)
}

/** Lo spessore dell'anello del fuoco da tastiera: quello della maniglia di `FluidScrubber`. */
private val FocusRingWidth: Dp = 2.dp

private fun Modifier.wheelSemantics(
  driver: FluidWheelDriver,
  column: FluidWheelColumn,
  enabled: Boolean,
  increaseLabel: String,
  decreaseLabel: String,
  // F7.24: la voce si dice a TalkBack quando il dito e la ruota si fermano (vedi fluidSettledSemantics).
): Modifier = fluidSettledSemantics {
  val count = column.count
  val selected = column.selected.coerceIn(0, max(0, count - 1))
  column.contentDescription?.let { contentDescription = it }
  stateDescription = column.stateDescription?.invoke(selected)
    ?: if (count > 0) column.label(selected) + (column.unit?.let { " $it" } ?: "") else ""
  progressBarRangeInfo = ProgressBarRangeInfo(
    current = selected.toFloat(),
    range = 0f..max(0, count - 1).toFloat(),
    steps = max(0, count - 2),
  )
  if (enabled && count > 0) {
    setProgress { target -> driver.select(target.roundToInt()) }
    customActions = listOf(
      CustomAccessibilityAction(increaseLabel) { driver.step(1) },
      CustomAccessibilityAction(decreaseLabel) { driver.step(-1) },
    )
  } else {
    disabled()
  }
}

/** Le colonne non piu' larghe del necessario non esistono: ma una ruota di zero voci non deve rompersi. */
internal fun fluidWheelSafeIndex(index: Int, count: Int): Int = if (count <= 0) 0 else min(max(index, 0), count - 1)
