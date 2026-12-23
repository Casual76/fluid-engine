package dev.antigravity.fluidengine.ui.page

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import androidx.compose.ui.text.TextStyle
import dev.antigravity.fluidengine.ui.fluid.FluidBarShadeSink
import dev.antigravity.fluidengine.ui.fluid.FluidTitleMorphState
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarDeclaration
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarMinimizeProgress
import dev.antigravity.fluidengine.ui.fluid.toolbar.ToolbarSearch
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarTitleMode
import dev.antigravity.fluidengine.ui.fluid.toolbar.buildFluidToolbar
import dev.antigravity.fluidengine.ui.glass.backdrop.backdrops.LayerBackdrop
import dev.antigravity.fluidengine.ui.page.FluidPageHostState.PageRole
import kotlin.math.roundToInt

/**
 * Quello che una pagina dice della sua barra (3.0, fase 8): titolo, tasto indietro, azioni e i
 * numeri del titolo che si aggancia. Dentro un [FluidPageHost] la barra non si disegna nella pagina:
 * la disegna l'host, **una per host**, ancorata sopra le pagine, e la fa passare da una pagina
 * all'altra mentre le pagine si muovono. Fuori da un host `FluidScreen` disegna la sua come sempre.
 *
 * [context] e' il `CompositionLocalContext` della pagina: le azioni si compongono nella barra
 * dell'host ma vedono quello che vedevano nella pagina (tema, ViewModel della voce, host dei modali).
 */
internal data class FluidPageBarSpec(
  val title: String,
  val activeFacet: State<String?>,
  val onBack: (() -> Unit)?,
  val actions: @Composable RowScope.() -> Unit,
  val context: CompositionLocalContext,
  /** Identità stabile della schermata che ha catturato [context] (R39.1 · PS-04): resta uguale ai cambi di tema/locali statici, cambia al cambio di scheda o pagina. */
  val contextOwner: Any = context,
  val collapseProgress: State<Float>,
  val glassIntensity: State<Float>,
  /** Null per una pagina senza titolo grande ([FluidPageChrome]): il titolo e' solo quello agganciato. */
  val morphState: FluidTitleMorphState?,
  val compactStyle: TextStyle,
  val contentTranslation: () -> Float,
  val fontScale: Float,
  val reducedMotion: Boolean,
  val onTapTitle: (() -> Unit)?,
  val barTint: GlassTint?,
  /** La registrazione della pagina che il vetro della barra rifrange; null: niente vetro. */
  val backdrop: GlassBackdropState?,
  /**
   * La barra **dichiarata** della pagina (F4A.3), o null per una pagina con lo slot `actions` di sempre. Con il modello
   * l'host non compone più una riga di azioni per pagina: disegna **una barra sola** dal modello della pagina in cima
   * alla pila richiesta, e quando la cima cambia la differenza fra i due modelli diventa un cambio di stato del suo
   * contenitore (i tasti restano al loro posto e si trasformano). [actions] allora non conta.
   */
  val toolbar: FluidToolbarDeclaration? = null,
  /** La dichiarazione è già registrata anche da FluidScreen: il sottotitolo arriva senza una seconda registrazione. */
  val subtitle: String? = toolbar?.subtitle,
  /**
   * La barra che si ritira scorrendo (F4A.4), se la pagina la chiede (`barMinimize`): null per una pagina che non si
   * ritira. Il titolo e le azioni di sempre della pagina la leggono dal suo contesto; l'host la fonde con quella dell'altra
   * pagina per ciò che è suo ([fluidPageBarMinimizeProgressOf]: l'indietro, la barra del modello, l'area toccabile).
   */
  val minimize: FluidToolbarMinimizeProgress? = null,
  /** Il campo di questa pagina, anche quando il ritiro prende il posto del titolo ancorato. */
  internal val search: ToolbarSearch? = null,
  /**
   * F7.33f · Dove la pagina vuole la striscia della barra dell'host quando la barra legge la sua registrazione (il visore
   * di file, per l'ora e le icone di sistema). Null: la pagina non la chiede.
   */
  internal val shadeSink: FluidBarShadeSink? = null,
  /**
   * R38 · P-77 · Quanto la pagina accorcia il velo in alto della barra con la tastiera aperta
   * ([dev.antigravity.fluidengine.ui.fluid.FluidTopVeilWithIme]), letto al disegno; null: il velo intero.
   */
  internal val topVeilShortening: State<Float>? = null,
)

/**
 * Quanto è ritirata la barra dell'host (giro di correzione di F4A, B1 e C8). L'indietro, la barra disegnata dal modello e
 * l'area che riporta in cima sono **uno per host**: a riposo seguono la pagina sopra, mentre due pagine si muovono la
 * corsa di ognuna pesata come lo sfondo della barra ([anchoredBarPageWeight]), così fra una pagina con la barra ritirata
 * e una con la barra aperta i tasti compaiono e se ne vanno con la pagina invece che in un fotogramma. [entries] sono le
 * pagine che la barra mostra, col loro ruolo e la loro corsa (0 per una pagina che non si ritira). Pura.
 *
 * Il titolo e le azioni di sempre restano della loro pagina: si ritirano con la corsa della pagina a cui appartengono.
 */
internal fun fluidPageBarMinimizeProgressOf(
  entries: List<Pair<PageRole, Float>>,
  moving: Boolean,
  frontFraction: Float,
): Float {
  val upper = entries.firstOrNull { it.first == PageRole.Upper }?.second ?: 0f
  if (!moving) return upper.coerceIn(0f, 1f)
  var weight = 0f
  var sum = 0f
  for ((role, progress) in entries) {
    val w = anchoredBarPageWeight(role, frontFraction)
    weight += w
    sum += w * progress.coerceIn(0f, 1f)
  }
  return if (weight > 0f) (sum / weight).coerceIn(0f, 1f) else upper.coerceIn(0f, 1f)
}

/** Il ritiro della barra dell'host: [fluidPageBarMinimizeProgressOf] sulle pagine che la barra mostra, letto in disegno. */
@Stable
internal class FluidPageBarMinimize(
  private val state: FluidPageHostState,
  private val shown: State<List<Pair<Any, FluidPageBarSpec>>>,
  override val reducedMotion: Boolean,
) : FluidToolbarMinimizeProgress {
  override val progress: Float
    get() = fluidPageBarMinimizeProgressOf(
      shown.value.map { (page, spec) -> state.roleOf(page) to (spec.minimize?.progress ?: 0f) },
      moving = state.isMoving,
      frontFraction = state.frontFraction(),
    )
}

// ================================================================================================================
// La barra dell'host disegnata dal modello (F4A.3)
// ================================================================================================================

/**
 * La pagina che dà i tasti alla barra dell'host: **la cima della pila richiesta** ([FluidPageHostState.interactionPage]),
 * non la pagina che il dito o la molla mostrano davanti. È la regola di R7 (M12) e la risposta D1 di Alessio in una riga:
 *
 *  - in un push la pila cambia al tocco: i tasti partono subito verso quelli della pagina nuova, col loro tempo;
 *  - in un pop col tasto, lo stesso verso la pagina sotto;
 *  - nel gesto indietro la pila **non** cambia finché il rilascio non conferma (`commit` chiama `onBack`, e l'app
 *    accorcia la pila): durante il trascinamento la barra resta quella della pagina in cima, al rilascio che conferma
 *    parte la trasformazione intera, all'annullo la pila non è mai cambiata e non succede niente;
 *  - un push interrotto da un gesto: la barra continua verso la pagina in cima e riparte da dove si trova alla conferma;
 *  - un cambio di scheda (D4) è un cambio di cima come un altro, senza verso.
 *
 * Prima della prima pila (stato non ancora inizializzato) vale la pagina che l'host disegna sopra. Pura.
 */
internal fun fluidPageBarPage(interactionPage: Any?, upper: Any?): Any? = interactionPage ?: upper

/**
 * Se la barra dell'host si disegna dal modello: basta che una delle pagine che mostra ([specs]) abbia dichiarato la sua
 * barra. Fra due pagine con lo slot `actions` di sempre la barra è quella di prima, identica (F4A-c). Pura.
 */
internal fun fluidPageBarUsesModel(specs: Iterable<FluidPageBarSpec?>): Boolean = fluidPageBarUsesModelOf(specs.map { it?.toolbar })

/** La parte pura di [fluidPageBarUsesModel], sulle sole barre dichiarate (null: una pagina di sempre, o nessuna). */
internal fun fluidPageBarUsesModelOf(toolbars: Iterable<FluidToolbarDeclaration?>): Boolean = toolbars.any { it != null }

/**
 * Ciò che la barra disegnata dal modello mostra per la pagina [spec]: la sua barra dichiarata, oppure, per una pagina con
 * le `actions` di sempre accanto a una dichiarata, il solo tasto indietro (se ce l'ha). Così l'indietro è **uno**, con la
 * stessa identità ([dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarIds.Back]) nelle due pagine, e resta fermo
 * al pixel anche fra una pagina vecchia e una nuova; le azioni della pagina vecchia passano come prima, in dissolvenza.
 */
internal fun fluidPageBarDeclaration(spec: FluidPageBarSpec): FluidToolbarDeclaration =
  fluidPageBarDeclarationOf(spec.toolbar, spec.onBack)

/** La parte pura di [fluidPageBarDeclaration]: la barra dichiarata [toolbar], o il solo indietro di [onBack]. */
internal fun fluidPageBarDeclarationOf(toolbar: FluidToolbarDeclaration?, onBack: (() -> Unit)?): FluidToolbarDeclaration =
  toolbar ?: buildFluidToolbar(onBack) { }

/**
 * R39.2 · M-201 · La pagina della barra non ha **ancora** detto la sua: il suo posto [slot] non c'è, o è alla prima
 * composizione (una `FluidScreen` si registra nella misura dello stesso fotogramma). Dura un fotogramma. Una pagina che una
 * barra non ce l'ha non è attesa: il suo posto è [FluidPageBarSlot.settled] e vuoto.
 */
internal fun fluidPageBarAwaited(page: Any?, slot: FluidPageBarSlot?): Boolean =
  page != null && (slot == null || !slot.described && !slot.settled)

/** Una barra senza tasti: una pagina che non ne ha. */
internal val FluidPageBarEmpty: FluidToolbarDeclaration =
  FluidToolbarDeclaration(emptyList(), FluidToolbarTitleMode.Large, null, null, null)

/**
 * La dichiarazione da disegnare per la pagina della barra, dato ciò che il registro dice di lei. Pura.
 *
 * - [registered] falso: la pagina non è ancora composta (la cima nuova arriva allo stato dopo la composizione, o una
 *   pagina di più indietro si compone al fotogramma dopo). Non dice ancora niente: resta l'ultima dichiarazione ([last]),
 *   così i tasti non muoiono per rinascere un fotogramma dopo.
 * - composta ma senza barra ([spec] null): durante un movimento resta l'ultima (una barra che si registra più tardi non
 *   fa morire e rinascere i tasti); a riposo, nessun tasto.
 * - altrimenti la sua ([fluidPageBarDeclaration]).
 */
internal fun fluidPageBarTarget(
  registered: Boolean,
  spec: FluidPageBarSpec?,
  moving: Boolean,
  last: FluidToolbarDeclaration?,
): FluidToolbarDeclaration = fluidPageBarTargetOf(registered, spec != null, spec?.toolbar, spec?.onBack, moving, last)

/** La parte pura di [fluidPageBarTarget]: [described] dice se la pagina ha registrato una barra. */
internal fun fluidPageBarTargetOf(
  registered: Boolean,
  described: Boolean,
  toolbar: FluidToolbarDeclaration?,
  onBack: (() -> Unit)?,
  moving: Boolean,
  last: FluidToolbarDeclaration?,
): FluidToolbarDeclaration = when {
  !registered -> last ?: FluidPageBarEmpty
  !described -> if (moving) last ?: FluidPageBarEmpty else FluidPageBarEmpty
  else -> fluidPageBarDeclarationOf(toolbar, onBack)
}

/**
 * La memoria della barra disegnata dal modello fra due composizioni: la pagina che mostra, la sua dichiarazione e il suo
 * contesto (ciò che vedeva la pagina: tema, ViewModel della voce, host dei modali). Si aggiorna in composizione.
 */
internal class FluidPageBarTargetMemory {
  var page: Any? = null
    private set
  var declaration: FluidToolbarDeclaration? = null
    private set
  var context: CompositionLocalContext? = null
    private set
  var contextOwner: Any? = null
    private set

  /**
   * R39.2 · M-201 · L'ultima pagina che ha detto la sua barra, e il suo titolo: è lei che si vede nella barra nel fotogramma
   * in cui la pagina nuova non l'ha ancora detta ([fluidPageBarAwaited]).
   */
  var described: Any? = null
    private set
  var title: String? = null
    private set

  /**
   * Se l'host disegna dal modello: da quando una delle pagine che mostra ha dichiarato la barra, **e da lì in poi**. Così
   * la barra del modello non si monta e smonta a ogni passaggio fra una pagina di sempre e una dichiarata (ogni volta un
   * fotogramma senza indietro): succede una volta sola per host. Un host che non ha mai visto una barra dichiarata resta
   * quello di prima, identico; in uno che l'ha vista, l'indietro di ogni pagina è del modello e le azioni delle pagine di
   * sempre restano nella loro riga (fra due pagine di sempre col viaggio dei pezzi di prima).
   */
  var hostModel: Boolean = false
    private set

  /** [modelMode]: se le pagine che la barra mostra adesso ne hanno una dichiarata. Torna [hostModel]. */
  fun noteModel(modelMode: Boolean): Boolean {
    if (modelMode) hostModel = true
    return hostModel
  }

  fun update(page: Any?, registered: Boolean, spec: FluidPageBarSpec?, moving: Boolean): FluidToolbarDeclaration {
    val next = fluidPageBarTarget(registered, spec, moving, declaration)
    if (registered) this.page = page
    declaration = next
    if (spec != null) {
      context = spec.context
      contextOwner = spec.contextOwner
      described = page
      title = spec.title
    }
    return next
  }
}

/** Chi dice una barra a un posto: la registrazione di una schermata, o le pagine di [FluidTabPages] (F8.50). */
internal interface FluidPageBarSource {
  /** La barra che dice adesso, o null. */
  val spec: FluidPageBarSpec?

  /**
   * F8.103b · Una barra col campo della ricerca che non è quella in vista ma la cui pagina è ancora composta (una scheda
   * tenuta viva da [FluidTabPages]), o null: la barra dell'host tiene il suo campo composto e nascosto, e tornando alla
   * scheda il campo c'è dal primo fotogramma.
   */
  val kept: FluidPageBarSpec? get() = null
}

/**
 * Il posto della barra di una pagina, dato dall'host a ogni pagina. Piu' registrazioni nella stessa
 * pagina (una `FluidScreen` dentro un'altra cosa che ne ha gia' una): vince l'ultima.
 *
 * F8.50 · Anche ogni pagina di [FluidTabPages] dentro una pagina dell'host ha un posto così ([tabSlot]), che l'host non
 * conosce: al posto della pagina dell'host arriva solo la barra della scheda in vista ([FluidTabPagesBar]). [page] resta
 * quella dell'host, e [host] è il posto che l'host conosce (l'identità dei tasti della barra, per lo zoom che parte da
 * uno di loro).
 */
internal class FluidPageBarSlot private constructor(
  val page: Any,
  private val registry: SnapshotStateMap<Any, FluidPageBarSlot>,
  /** La chiave in [registry]: la pagina dell'host, o la scheda per il posto di una pagina di [FluidTabPages]. */
  private val key: Any,
  host: FluidPageBarSlot?,
) : RememberObserver {

  constructor(page: Any, registry: SnapshotStateMap<Any, FluidPageBarSlot>) : this(page, registry, page, null)

  /** Il posto che l'host conosce: questo, o per il posto di una scheda quello della pagina dell'host che la contiene. */
  val host: FluidPageBarSlot = host ?: this

  private val registrations = mutableStateListOf<FluidPageBarSource>()

  /** La barra che la pagina chiede adesso, o null se la pagina non ne ha una. */
  val spec: FluidPageBarSpec? get() = registrations.lastOrNull()?.spec

  /** F8.103b · La barra col campo di una scheda viva e non in vista ([FluidPageBarSource.kept]), o null. */
  val kept: FluidPageBarSpec? get() = registrations.lastOrNull()?.kept

  /** Se qualcuno ha già detto qualcosa a questo posto (anche una barra che non c'è ancora). */
  internal val described: Boolean get() = registrations.isNotEmpty()

  /**
   * F8.50 · Il posto ha passato la sua prima composizione. Prima, un posto vuoto non dice ancora niente: la sua pagina
   * può registrarsi più tardi nello stesso fotogramma (una `FluidScreen` lo fa sempre: sta dentro un `BoxWithConstraints`,
   * che si compone nella misura). Dopo, un posto vuoto è una pagina senza barra.
   */
  internal var settled: Boolean by mutableStateOf(false)
    private set

  /**
   * F8.87 (M-100 di Pampa Mail) · La navigazione adattiva **dentro** questa pagina, se ce n'è una ([FluidPageBarNavigation]):
   * la scrive la navigazione, la legge la barra dell'host, che così comincia dopo la sua colonna e non passa sotto la
   * barra laterale aperta a mano. Null per le pagine senza (quasi tutte).
   */
  internal var navigation: FluidPageBarNavigation? by mutableStateOf(null)

  /**
   * E-105 (Pampa Archive, R36) · La barra dell'host ha **ceduto il titolo agganciato** di questa pagina: al suo posto, al
   * centro della barra, c'è altro (la pillola di attività che l'host mette anche in una pagina senza `toolbar { }`, o un
   * elemento `Principal` della barra dichiarata). Lo scrive la barra dell'host ([fluidBarTitleCeded]), lo legge in disegno
   * il titolo grande della pagina (`FluidLargeTitle.standsAlone`), che allora resta lui, visibile, invece di lasciare il
   * posto a una copia della barra che non c'è. Fino alla R36 la pagina lo deduceva dalla sola barra dichiarata: senza
   * `toolbar { }` le due copie del titolo grande andavano a zero insieme.
   */
  internal var titleCeded: Boolean by mutableStateOf(false)

  internal fun add(source: FluidPageBarSource) {
    registrations += source
  }

  internal fun remove(source: FluidPageBarSource) {
    registrations.remove(source)
  }

  /** F8.50 · Il posto della scheda [tab] di un [FluidTabPages] dentro questo, tenuto in [tabs]. */
  internal fun tabSlot(tab: Any, tabs: FluidPageBarRegistry): FluidPageBarSlot = FluidPageBarSlot(page, tabs, tab, this.host)

  init {
    // In composizione: la barra dell'host si compone dopo le pagine e trova il posto subito.
    registry[key] = this
  }

  override fun onRemembered() {
    settled = true
  }

  override fun onForgotten() {
    if (registry[key] === this) registry.remove(key)
  }

  override fun onAbandoned() = onForgotten()
}

/**
 * F8.50 (richiesta M-58 di Pampa Mail) · Le pagine di un [FluidTabPages] dentro una pagina di un host. Ogni scheda ha il suo
 * posto della barra ([slots], dato da [slotFor]): le schede nascoste restano composte e registrano la loro barra lì, dove
 * l'host non guarda. Al posto della pagina dell'host ([slot]) arriva una registrazione sola, questa, che dice la barra
 * della scheda in vista ([show]) e di nessun'altra: è lo stesso isolamento del fondale della chrome, che una scheda
 * nascosta non offre.
 *
 * Fino alla F8.50 le schede registravano tutte nel posto della pagina dell'host, e vinceva l'ultima registrata: con le
 * schede vive, tornando a una scheda già vista la barra (titolo grande, titolo agganciato, tasti) restava quella dell'ultima
 * scheda aperta per la prima volta; con una scheda sola viva, quella che usciva toglieva la sua registrazione dopo la
 * composizione, e la barra la disegnava ancora per un fotogramma sopra la pagina nuova.
 *
 * La scheda in vista cambia nella composizione di [FluidTabPages], prima delle pagine e della barra dell'host (che si
 * compone dopo le pagine). F8.82: nel fotogramma del cambio a vista c'è ancora la pagina di prima (la consegna, M5b), e
 * la barra resta la sua ([show] con `handover`); la barra di una scheda già composta vale dal fotogramma in cui la sua
 * pagina compare, insieme a lei. Un'eccezione sola:
 * una scheda alla sua prima composizione (la prima visita, o ogni visita di una che non resta viva) non ha ancora detto
 * niente, perché la sua `FluidScreen` si registra nella misura dello stesso fotogramma (vedi [FluidPageBarSlot.settled]);
 * per quel fotogramma resta la barra della scheda di prima, che è ancora a vista (la consegna, o la dissolvenza), e dal
 * fotogramma dopo c'è la sua. Senza, la barra dell'host spariva per un fotogramma a ogni prima visita.
 */
/** F8.103b · Quante schede [FluidTabPagesBar] ricorda per [FluidTabPagesBar.kept]. */
private const val RecentTabs = 8

internal class FluidTabPagesBar(private val slot: FluidPageBarSlot) : FluidPageBarSource, RememberObserver {
  /** I posti delle schede composte, dalla loro chiave. */
  private val slots: FluidPageBarRegistry = mutableStateMapOf()

  /** La scheda in vista. Scritta in composizione, prima delle pagine: la legge la barra dell'host, che viene dopo. */
  private var shown: Any? by mutableStateOf(null)

  /** La scheda in vista prima dell'ultimo cambio (vedi sopra); non uno stato, la si legge solo dopo [shown]. */
  private var previous: Any? = null

  /**
   * F8.82 · La scheda di prima mentre dura la consegna di [FluidTabPages] (il fotogramma del cambio, in cui a vista c'è
   * ancora lei), o null.
   */
  private var handingOver: Any? by mutableStateOf(null)

  override val spec: FluidPageBarSpec?
    get() {
      val page = shown ?: return null
      // F8.82: nel fotogramma della consegna si vede ancora la pagina di prima, e la barra è la sua (titolo grande
      // compreso, che la barra disegna sopra la pagina). Dal fotogramma in cui si vede la pagina nuova, la sua.
      handingOver?.let { held ->
        val slot = slots[held]
        if (slot != null && (slot.described || slot.settled)) return slot.spec
      }
      val current = slots[page]
      if (current != null && (current.described || current.settled)) return current.spec
      return previous?.let { slots[it] }?.spec
    }

  /** F8.103b · Le schede state in vista, dalla più recente (al più [RecentTabs]): per [kept]. */
  private val recent = ArrayList<Any>(RecentTabs)

  /**
   * F8.103b · La barra col campo della ricerca della scheda vista più di recente fra quelle ancora composte e non in vista
   * (la Posta mentre si vede la Chat). La barra dell'host tiene composto e nascosto il suo campo, che ha un contenitore del
   * vetro suo: un contenitore che nasce posa vetro e contenuto al suo primo passo d'orologio, cioè dal fotogramma dopo, e
   * tornando dalla Chat alla Posta il campo e l'avatar arrivavano un fotogramma dopo la pagina. Null se la scheda in vista
   * ha il suo campo, se nessuna scheda viva ne ha uno, o se la ricerca di quella più recente è aperta: nascosto, il campo
   * terrebbe il fuoco e la tastiera sopra una pagina senza campo, e torna a nascere come prima.
   */
  override val kept: FluidPageBarSpec?
    get() {
      val now = shown ?: return null
      for (tab in recent) {
        if (tab == now) continue
        val slot = slots[tab]?.takeIf { it.described } ?: continue
        val spec = slot.spec ?: continue
        val search = spec.search ?: continue
        return if (search.spec.active) null else spec
      }
      return null
    }

  /**
   * La scheda [page] è quella in vista; [handover] è quella di prima finché la consegna di [FluidTabPages] la tiene a
   * vista (un fotogramma), poi null.
   */
  fun show(page: Any, handover: Any? = null) {
    if (Snapshot.withoutReadObservation { handingOver } != handover) handingOver = handover
    val before = Snapshot.withoutReadObservation { shown }
    if (before == page) return
    previous = before
    shown = page
    recent.remove(page)
    recent.add(0, page)
    if (recent.size > RecentTabs) recent.removeAt(recent.lastIndex)
  }

  /** Il posto della scheda [page], da dare alla sua pagina come `LocalFluidPageBar`. */
  fun slotFor(page: Any): FluidPageBarSlot = slot.tabSlot(page, slots)

  /**
   * F8.84 · Nel fotogramma della consegna la barra dell'host mostra ancora la scheda di prima; dal fotogramma dopo il suo
   * vetro (la striscia in cima, i tasti) rifrange il fondale di [page]. Quel fondale si registra solo se qualcuno lo
   * guarda (`LayerBackdrop.onDemand`): se il primo a guardarlo è la barra, nel fotogramma in cui la pagina compare la
   * registrazione nasce vuota, e la barra (che Compose registra prima della pagina, se la pagina non ha altro da rifare)
   * la trova vuota e resta senza striscia per un fotogramma. Qui lo si guarda già durante la consegna, come la chrome
   * guarda la pagina nuova da M5b: la pagina, posata e trasparente, lo registra, e la barra lo trova pronto.
   *
   * Solo per una scheda già composta che ha detto la sua barra (una scheda viva); alla prima visita la pagina si
   * registra nella misura di questo stesso fotogramma, e la barra resta quella di sempre.
   */
  @Composable
  fun ReadAhead(page: Any) {
    val backdrop = slots[page]?.takeIf { it.described || it.settled }?.spec?.backdrop ?: return
    DisposableEffect(backdrop) {
      val sources = ArrayList<LayerBackdrop>(1)
      backdrop.backdrop.forEachPart { part -> if (part is LayerBackdrop && part.onDemand && part !in sources) sources += part }
      sources.forEach { it.addReader() }
      onDispose { sources.forEach { it.removeReader() } }
    }
  }

  init {
    // Nella composizione, come una registrazione: la barra dell'host la trova già nel primo fotogramma.
    slot.add(this)
  }

  override fun onRemembered() = Unit

  override fun onForgotten() {
    slot.remove(this)
  }

  override fun onAbandoned() {
    slot.remove(this)
  }
}

/** Una registrazione: entra nel posto mentre si ricorda, ne esce quando la composizione la dimentica. */
internal class FluidPageBarRegistration(private val slot: FluidPageBarSlot) : FluidPageBarSource, RememberObserver {
  override var spec: FluidPageBarSpec? by mutableStateOf(null)

  init {
    // Nella composizione, non in un effetto: la barra dell'host si compone dopo le pagine nello
    // stesso passaggio, e cosi' la vede gia' al primo fotogramma della pagina.
    slot.add(this)
  }

  override fun onRemembered() = Unit

  override fun onForgotten() {
    slot.remove(this)
  }

  override fun onAbandoned() {
    slot.remove(this)
  }
}

/** Il posto della barra della pagina che contiene questo punto dell'albero, o null fuori da un host. */
internal val LocalFluidPageBar = staticCompositionLocalOf<FluidPageBarSlot?> { null }

/** Registra [spec] nel posto: la barra la disegna l'host. */
@Composable
internal fun RegisterFluidPageBar(slot: FluidPageBarSlot, spec: FluidPageBarSpec) {
  val registration = remember(slot) { FluidPageBarRegistration(slot) }
  // Scritta in composizione per la stessa ragione della registrazione; uguale a quella di prima
  // (data class) non invalida niente.
  registration.spec = spec
}

/**
 * Dove i tasti di vetro della barra dicono dove stanno, e chiedono se il loro materiale va spento.
 *
 * Mentre le pagine cambiano i tasti non disegnano il loro vetro: lo disegna **una** superficie di
 * Fluid-physics fra il vetro della barra e le icone, che porta i pezzi della pagina che esce sui
 * pezzi di quella che arriva. Ogni `glassControlSurface` dentro la barra si iscrive qui (posizione
 * della lente, forma) e legge [suppressed] alla staffetta del materiale, lasciando disegnare le icone.
 */
internal class FluidBarPieceSink(
  /** Se il vetro dei tasti va spento adesso; cambia solo quando il morph prende o restituisce i pezzi. */
  val suppressed: () -> Boolean,
  /** Chiamato quando un pezzo si iscrive, si sposta o se ne va. */
  val onChanged: () -> Unit,
) {
  internal val pieces = ArrayList<FluidBarPiece>()

  internal fun add(piece: FluidBarPiece) {
    pieces += piece
    onChanged()
  }

  internal fun remove(piece: FluidBarPiece) {
    pieces.remove(piece)
    onChanged()
  }
}

/** Un tasto di vetro nella barra: dove sta la lente, e se e' una capsula (il campo fuso parla solo quelle). */
internal class FluidBarPiece(val capsule: Boolean) {
  var coordinates: LayoutCoordinates? = null
}

/** Il collettore dei pezzi della barra in cui ci si trova, o null fuori dalla barra ancorata. */
internal val LocalFluidBarPieceSink = staticCompositionLocalOf<FluidBarPieceSink?> { null }

/** Il registro dei posti di un host, dalla chiave della pagina. */
internal typealias FluidPageBarRegistry = SnapshotStateMap<Any, FluidPageBarSlot>

/**
 * F8.87 (M-100 di Pampa Mail) · Quanto occupa, dal bordo d'inizio della pagina, la `FluidAdaptiveNavigation` che sta
 * **dentro** una pagina di un host: il guscio di Mail ha un host solo, e la navigazione sta nella sua pagina delle zone. Lì
 * la barra in alto di una pagina a una colonna (una zona, la lista senza dettaglio accanto) la disegna l'host, sopra la
 * pagina intera e quindi sopra la navigazione: la fascia «Torna all'inizio» copriva la metà alta del ☰ della barra laterale
 * e il vetro della fascia ci passava sopra.
 *
 * [column] è la colonna che la navigazione toglie alla pagina (il rail, la barra laterale ripiegata o aperta accanto, anche
 * mentre si apre); [cover] quanto copre sopra la pagina, cioè la colonna o, aperta a mano, la barra laterale più larga.
 * In px, letti a ogni fotogramma (in layout e in disegno). Le scrive la navigazione ([FluidPageBarSlot.navigation]).
 */
@Stable
internal class FluidPageBarNavigation {
  var column: () -> Float by mutableStateOf({ 0f })
  var cover: () -> Float by mutableStateOf({ 0f })

  /**
   * F8.87b · Il velo della barra laterale aperta a mano, col suo alfa già in proporzione alla corsa (trasparente da chiusa):
   * la barra dell'host lo stende sopra di sé, come la navigazione sopra la pagina. Letto in disegno.
   */
  var veil: () -> Color by mutableStateOf({ Color.Transparent })

  /** F8.87b · La barra laterale è aperta a mano: la barra dell'host sta sotto il velo, non risponde e TalkBack non la legge. */
  var modal: Boolean by mutableStateOf(false)

  /** F8.87b · Richiude la barra laterale aperta a mano: un tocco sul velo sopra la barra dell'host. */
  var dismiss: () -> Unit = {}

  /**
   * F8.93 (M-104 di Pampa Mail) · Il vetro della barra laterale aperta a mano, o null se non è aperta a mano. La barra
   * dell'host si taglia **con la forma di questo vetro** e non più con una striscia alta quanto lei fino a [cover]: sopra il
   * vetro (la barra di stato e il margine) e nel margine alla sua destra la barra c'è, con la sua fascia, come sul resto
   * della pagina. Letto in disegno, a ogni fotogramma della corsa.
   */
  var glass: () -> FluidPageBarGlass? by mutableStateOf({ null })

  /**
   * PS-03 (Pampa Sounds, R36) · La fascia in alto che la navigazione occupa sopra le pagine sotto la barra di stato
   * (`LocalFluidTopChromeBand`: nella forma «tab bar in alto», da 1000 dp, la capsula con i suoi margini, 64 dp; col campo
   * della ricerca in cima anche lui). Le `FluidScreen` dentro la navigazione la contano già (la loro lista comincia sotto la
   * capsula), ma la loro barra la disegna l'host, che sta fuori dalla navigazione e non la vedeva: la riga dei tasti, il
   * titolo agganciato e la striscia finivano sopra la pillola delle schede. La scrive la navigazione, in composizione; la
   * legge la barra dell'host ([fluidPageBarTopBand]). Zero di serie e nelle altre forme.
   */
  var topBand: Dp by mutableStateOf(0.dp)
}

/**
 * PS-03 · La fascia in alto che la barra dell'host lascia alla navigazione della pagina [page] (la pagina della barra):
 * [FluidPageBarNavigation.topBand], o zero se la pagina non ha una navigazione dentro. Si somma alla barra di stato come
 * `LocalFluidTopChromeBand` fa per una `FluidScreen` fuori da un host. Legge stato: va letta in composizione.
 */
internal fun fluidPageBarTopBand(registry: FluidPageBarRegistry, page: Any?): Dp =
  page?.let { registry[it]?.navigation?.topBand }?.coerceAtLeast(0.dp) ?: 0.dp

/**
 * F8.93 (M-104) · Dove sta il vetro della barra laterale aperta a mano, in px nelle coordinate della navigazione: [start] e
 * [end] dal bordo d'inizio, [top] dall'alto (la barra di stato più il margine). Il fondo è sempre molto sotto la barra
 * dell'host, e non serve. [shape] è la forma del vetro.
 */
internal data class FluidPageBarGlass(val start: Float, val top: Float, val end: Float, val shape: Shape)

/** F8.87b · La navigazione della pagina in cima della barra dell'host: quella che può essere aperta a mano. */
private fun FluidPageBarRegistry.upperNavigation(pages: () -> Pair<Any?, Any?>): FluidPageBarNavigation? =
  pages().first?.let { this[it]?.navigation }

/**
 * F8.87 · Quanto della barra dell'host lascia libero, dal bordo d'inizio, la navigazione delle pagine che la barra mostra
 * ([upper] in cima, [lower] sotto), in px: a riposo quello della pagina in cima; mentre due pagine si muovono ognuna pesa
 * come lo sfondo della barra ([anchoredBarPageWeight]). Così una pagina che copre la navigazione (la mail come pagina sul
 * tablet in verticale) porta la barra a finestra intera mentre arriva, e uscendo la riporta dopo la colonna. Pura.
 */
internal fun fluidPageBarNavigationInset(moving: Boolean, frontFraction: Float, upper: Float, lower: Float): Float =
  if (!moving) {
    upper.coerceAtLeast(0f)
  } else {
    (anchoredBarPageWeight(PageRole.Upper, frontFraction) * upper.coerceAtLeast(0f) +
      anchoredBarPageWeight(PageRole.Lower, frontFraction) * lower.coerceAtLeast(0f)).coerceAtLeast(0f)
  }

/** [fluidPageBarNavigationInset] per l'host [state] adesso, con [of] che sceglie la colonna o quanto copre. Letto in layout e in disegno. */
internal fun fluidPageBarNavigationPx(
  state: FluidPageHostState,
  registry: FluidPageBarRegistry,
  upper: Any?,
  lower: Any?,
  of: (FluidPageBarNavigation) -> Float,
): Float {
  fun px(page: Any?): Float = page?.let { registry[it]?.navigation }?.let(of) ?: 0f
  val moving = state.isMoving
  return fluidPageBarNavigationInset(moving, if (moving) state.frontFraction() else 0f, px(upper), if (moving) px(lower) else 0f)
}

/**
 * F8.87 (M-100 di Pampa Mail) · La barra dell'host di [state] accanto alla navigazione adattiva che sta dentro le sue pagine
 * ([FluidPageBarNavigation]), con [pages] la pagina in cima e quella sotto:
 *
 * - **misurata e posata dopo la colonna**: il vetro della fascia, «Torna all'inizio», i tasti, il titolo agganciato (al
 *   centro della pagina, non della finestra), la barra in basso e il campo della ricerca. Il titolo grande resta dov'è: le
 *   sue ancore stanno nelle coordinate della pagina. I ritagli fra due pagine che si muovono lo sanno ([FluidPageHostState.barCoverage]);
 * - con la barra laterale **aperta a mano sopra la pagina**, più larga della colonna, **tagliata dove lei copre**: nel
 *   disegno e nei tocchi (il taglio è il ritaglio di un layer, che vale anche per chi si chiede chi sta sotto il dito);
 * - F8.87b · e **il resto sotto il velo** della barra laterale aperta a mano, come su iPadOS: il velo steso sopra quello
 *   che la barra disegna (solo sui suoi pixel: dove è trasparente si vede la pagina, già velata dalla navigazione, e il
 *   velo non si somma), e per TalkBack la barra sparisce coi suoi discendenti finché è aperta. I tocchi li prende
 *   [FluidPageBarModalCatcher]. Il velo si disegna nel layer della barra, dopo di lei: nessuna sorgente di vetro cambia.
 *
 * [navigated] falso (nessuna navigazione nelle pagine dell'host: quasi sempre) non aggiunge niente, nemmeno il layer.
 */
internal fun Modifier.fluidPageBarBesideNavigation(
  state: FluidPageHostState,
  registry: FluidPageBarRegistry,
  navigated: Boolean,
  pages: () -> Pair<Any?, Any?>,
): Modifier = if (!navigated) {
  this
} else {
  this
    .layout { measurable, constraints ->
      val (upper, lower) = pages()
      val dx = fluidPageBarNavigationPx(state, registry, upper, lower) { it.column() }.roundToInt().coerceIn(0, constraints.maxWidth)
      // Da destra a sinistra la barra si accorcia dal lato destro e il suo bordo sinistro resta quello dell'host.
      val start = if (layoutDirection == LayoutDirection.Ltr) dx.toFloat() else 0f
      if (state.barStartPx != start) state.barStartPx = start
      if (dx == 0) {
        val bar = measurable.measure(constraints)
        return@layout layout(bar.width, bar.height) { bar.place(0, 0) }
      }
      val bar = measurable.measure(constraints.offset(horizontal = -dx))
      layout(constraints.maxWidth, bar.height) { bar.placeRelative(dx, 0) }
    }
    .graphicsLayer {
      val (upper, lower) = pages()
      val column = fluidPageBarNavigationPx(state, registry, upper, lower) { it.column() }.roundToInt()
      val cut = fluidPageBarNavigationPx(state, registry, upper, lower) { it.cover() } - column
      clip = cut > .5f
      // F8.93 (M-104): a pagina ferma, con la barra laterale aperta a mano, il taglio è la forma del suo vetro.
      val glass = if (clip && !state.isMoving) upper?.let { registry[it]?.navigation }?.glass?.invoke() else null
      shape = when {
        !clip -> RectangleShape
        glass != null -> FluidPageBarGlassCut(glass, column.toFloat())
        else -> FluidPageBarCut(cut)
      }
      // F8.87b: il velo sta solo sui pixel della barra (SrcAtop), quindi la barra si compone a parte finché c'è.
      val veiled = (upper?.let { registry[it]?.navigation }?.veil?.invoke()?.alpha ?: 0f) > 0f
      compositingStrategy = if (veiled) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .then(FluidPageBarVeilElement(registry, pages))
}

/**
 * F8.87b · Il velo e il silenzio della barra dell'host sotto la barra laterale aperta a mano ([fluidPageBarBesideNavigation]).
 * Il velo si legge in disegno, fotogramma per fotogramma; lo stato aperto si osserva dal nodo, come
 * `fluidGlassModalObscuredQuietly`: aprire la barra rifà la semantica e non ricompone la barra.
 */
private data class FluidPageBarVeilElement(
  val registry: FluidPageBarRegistry,
  val pages: () -> Pair<Any?, Any?>,
) : ModifierNodeElement<FluidPageBarVeilNode>() {
  override fun create() = FluidPageBarVeilNode(registry, pages)

  override fun update(node: FluidPageBarVeilNode) {
    node.registry = registry
    node.pages = pages
    node.observe()
  }

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidPageBarVeil"
  }
}

private class FluidPageBarVeilNode(var registry: FluidPageBarRegistry, var pages: () -> Pair<Any?, Any?>) :
  Modifier.Node(), DrawModifierNode, SemanticsModifierNode, ObserverModifierNode {
  private var modal = false

  // In Compose 1.10 `hideFromAccessibility()` nasconde solo il nodo che lo porta: i discendenti si tolgono qui.
  override val shouldClearDescendantSemantics: Boolean get() = modal

  override fun onAttach() = observe()

  override fun onObservedReadsChanged() = observe()

  fun observe() {
    var now = false
    observeReads { now = registry.upperNavigation(pages)?.modal == true }
    if (now != modal) {
      modal = now
      invalidateSemantics()
    }
  }

  override fun SemanticsPropertyReceiver.applySemantics() {
    if (modal) hideFromAccessibility()
  }

  override fun ContentDrawScope.draw() {
    drawContent()
    val veil = registry.upperNavigation(pages)?.veil?.invoke() ?: return
    if (veil.alpha > 0f) drawRect(veil, blendMode = BlendMode.SrcAtop)
  }
}

/**
 * F8.87b · Con la barra laterale aperta a mano, sopra la barra dell'host: prende ogni tocco fuori dalla barra laterale
 * (dove lei copre la barra dell'host è già tagliata via) e la richiude, e il tocco non arriva al controllo sotto (il campo
 * della ricerca, l'avatar), come il velo della navigazione sopra la pagina. Si compone solo mentre è aperta.
 */
@Composable
internal fun BoxScope.FluidPageBarModalCatcher(registry: FluidPageBarRegistry, pages: () -> Pair<Any?, Any?>) {
  val current by rememberUpdatedState(pages)
  val navigation by remember(registry) { derivedStateOf { registry.upperNavigation { current() }?.takeIf { it.modal } } }
  val open = navigation ?: return
  Box(Modifier.matchParentSize().pointerInput(open) { detectTapGestures { open.dismiss() } })
}

/**
 * Il riquadro della barra dell'host meno i primi [startPx] dal bordo d'inizio, dove la barra laterale aperta a mano copre la
 * pagina: il ritaglio del layer della barra. Largo sopra, sotto e dopo la barra, che non si taglia altrove.
 */
private class FluidPageBarCut(private val startPx: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val reach = size.width + size.height
    return Outline.Rectangle(
      if (layoutDirection == LayoutDirection.Ltr) {
        Rect(startPx, -reach, size.width + reach, size.height + reach)
      } else {
        Rect(-reach, -reach, size.width - startPx, size.height + reach)
      },
    )
  }

  override fun equals(other: Any?): Boolean = other is FluidPageBarCut && other.startPx == startPx

  override fun hashCode(): Int = startPx.hashCode()
}

/**
 * F8.93 (M-104 di Pampa Mail) · La barra dell'host **meno il vetro** della barra laterale aperta a mano ([glass], nelle
 * coordinate della navigazione; la barra comincia [column] px dopo il suo bordo d'inizio). Prima il taglio era una striscia
 * alta quanto la barra fino al bordo destro della colonna più il margine ([FluidPageBarCut]): sopra il vetro, che comincia
 * sotto la barra di stato e il margine, e nei 12 dp alla sua destra la barra mancava, e una riga della lista si vedeva
 * nitida, senza fascia. Il taglio è anche quello dei tocchi: un tocco sul vetro va alla barra laterale, fuori al velo.
 */
private class FluidPageBarGlassCut(private val glass: FluidPageBarGlass, private val column: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val reach = size.width + size.height
    val width = (glass.end - glass.start).coerceAtLeast(0f)
    // Il fondo del vetro è molto sotto la barra: i suoi angoli bassi restano fuori da tutto quello che la barra disegna.
    val height = size.height + reach * 2
    val left = if (layoutDirection == LayoutDirection.Ltr) glass.start - column else size.width + column - glass.end
    val pane = Path().apply {
      addOutline(glass.shape.createOutline(Size(width, height), layoutDirection, density))
      translate(Offset(left, glass.top))
    }
    val bar = Path().apply { addRect(Rect(-reach, -reach, size.width + reach, size.height + reach)) }
    return Outline.Generic(Path.combine(PathOperation.Difference, bar, pane))
  }

  override fun equals(other: Any?): Boolean = other is FluidPageBarGlassCut && other.glass == glass && other.column == column

  override fun hashCode(): Int = 31 * glass.hashCode() + column.hashCode()
}
