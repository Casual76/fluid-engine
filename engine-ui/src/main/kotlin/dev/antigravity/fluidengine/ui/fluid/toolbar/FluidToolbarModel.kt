package dev.antigravity.fluidengine.ui.fluid.toolbar

import kotlin.math.abs
import kotlin.math.max

/** Posizioni semantiche: la pagina dichiara l'intento e la barra sceglie il lato, anche nel trabocco. */
enum class FluidToolbarPlacement {
  Automatic, Navigation, Leading, Principal, Trailing, PrimaryAction, SecondaryAction,
  ConfirmationAction, CancellationAction, DestructiveAction,
  /** Comando della barra inferiore. Una testata usata da sola lo conserva nel proprio menu «Altro». */
  BottomBar,
  /** Fissato al bordo. Il passaggio nel menu durante la ricerca attiva sarà collegato al campo in F4B.2. */
  PinnedTrailing,
}

/** Il posto si libera dal meno importante; a parità resta prima il tasto più esterno (R5 B11). */
enum class FluidToolbarPriority { Low, Automatic, High }

/** Il fisso separa due vetri, il flessibile distribuisce i comandi agli estremi (R1 B2). */
enum class FluidToolbarSpacing { Fixed, Flexible }

/** Il ruolo mantiene riconoscibili conferma, uscita e azioni distruttive senza imporre icone all'app. */
enum class FluidButtonRole { Confirm, Close, Cancel, Destructive }

internal enum class FluidToolbarRole {
  Action, Back, Close, Confirm, Primary, Text, Search, FixedSpacer, FlexibleSpacer, Group, Overflow,
}

internal enum class FluidToolbarSide { Leading, Center, Trailing }
internal enum class FluidToolbarBar { Top, Bottom, TopOnly, Keyboard }
internal enum class FluidToolbarTransition { Automatic, Materialize, Identity }
internal enum class FluidToolbarMotion { Full, Reduced, Identity }
internal enum class FluidToolbarTrigger {
  State, Push, Pop, TabChange, PredictiveBackPreview, PredictiveBackCancelled, PredictiveBackCommitted,
}

/** Valori di contenuto, senza Color, ImageVector o stato Compose: li traduce la DSL, non il risolutore. */
internal data class FluidToolbarBadge(val text: String? = null)

/**
 * **Il punto unico di registrazione degli elementi nuovi della barra** (F6B.3a), lato modello.
 *
 * Un elemento nuovo (il tasto con esito di F6B.3a; poi la pillola di attività di F6B.10, il tasto diviso di F6B.11) non è
 * un ruolo nuovo di [FluidToolbarRole] e non tocca [resolveFluidToolbar] né [diffFluidToolbar]: è un elemento
 * ordinario (un ruolo che c'è già, una larghezza, una priorità, un vetro suo o condiviso) che porta in [FluidToolbarItem.kind]
 * **che cosa è** e **che cosa mostra adesso**. Il modello ne ricava due chiavi, e basta:
 *
 * - la chiave del **contenuto** ([FluidToolbarItem.content]): comprende lo stato ([state]). Quando cambia, la differenza
 *   lo dice (`BlurReplace`) e un tasto non viaggia fra due posti con due facce diverse;
 * - la chiave del **vetro** ([FluidToolbarItem.glassContent]): solo l'identità ([identity]). Un cambio di stato non fa
 *   respirare il tondo (F4A.5b): il vetro resta fermo e i vicini non saltano (scelta di Alessio del 21 novembre 2026).
 *
 * La larghezza è [widthDp] (null: quella di serie del tasto, la lente). Dev'essere **fissa fra gli stati** (la più larga):
 * il piano non regge un pezzo la cui misura segue un valore continuo (`piano-flottante.md`, «Cosa non fa ancora»).
 *
 * La resa e le parole del tipo stanno nel suo lato Compose (`FluidToolbarElementType`, in `FluidToolbar.kt`). Un tipo
 * nuovo: una classe che implementa questa interfaccia (pura, confrontabile per valore), una che estende
 * `FluidToolbarElementType`, una funzione della DSL che aggiunge un `FluidToolbarButtonEntry` con il suo `type`, e una
 * riga in [FluidToolbarKinds].
 */
internal interface FluidToolbarKind {
  /** Il nome del tipo, da [FluidToolbarKinds]: due tipi diversi non hanno mai lo stesso contenuto. */
  val type: String

  /** Che cosa è, fra due stati: cambia solo se l'elemento diventa un altro (un preset diverso). Confrontabile per valore. */
  val identity: Any?

  /** Che cosa mostra adesso (la faccia, senza valori continui). Confrontabile per valore. */
  val state: Any?

  /** La larghezza fissa che l'elemento chiede, in dp, o null per quella di serie. */
  val widthDp: Float? get() = null

  /**
   * La forma **più stretta** dello stesso elemento (F6B.10: la pillola di attività minima, il solo anello), o null se non
   * ne ha una. [resolveFluidToolbarFitting] la prende prima di far uscire un tasto: un elemento che sa stringersi cede
   * spazio prima di cederlo agli altri. Ha lo stesso [type] e una [widthDp] minore.
   */
  val narrower: FluidToolbarKind? get() = null

  /**
   * Vero per un elemento che sta **al posto del titolo** (F6B.10, la pillola di attività): come il titolo, non conta nel
   * tetto dei tre gruppi (R5 B11), che vale per i tasti. Occupa comunque la sua larghezza.
   */
  val takesTitlePlace: Boolean get() = false

  /**
   * Vero se il vetro dell'elemento compare e se ne va **sul posto**, anche accanto a un altro vetro
   * (`MaterializeWhenAlone`), con la **comparsa morbida** (`fluidGlassSoftMaterialize`, F6B.10 terzo giro): vetro e lente
   * insieme, senza il contorno più largo, e la scritta che entra ed esce sfocata con R7 invece che due volte più grande.
   * Con lo stesso `id` resta lo stesso vetro fermo. La pillola di attività.
   */
  val materializes: Boolean get() = false

  /**
   * La larghezza che l'elemento aggiunge **dopo** la sua scritta misurata, in dp (F6B.11: il filo e la zona della freccia
   * del tasto diviso). Vale solo con una scritta e senza [widthDp]; di serie zero.
   */
  val trailingDp: Float get() = 0f
}

/** I tipi registrati ([FluidToolbarKind.type]). Uno per riga, in ordine d'arrivo. */
internal object FluidToolbarKinds {
  /** Il tasto con esito (F6B.3a): `button`, `primary` e `confirm` con `action` e `state`. */
  const val Action: String = "action"
  /** Il contatore di «Trova» accanto alle frecce della barra della tastiera. */
  const val KeyboardFindCounter: String = "keyboard-find-counter"
  /** La pillola di attività (F6B.10): al posto del titolo, compatta o minima. */
  const val Activity: String = "activity"
  /** Il tasto diviso (F6B.11): l'azione e la freccia del menu in un vetro solo, divise da un filo. */
  const val Split: String = "split"
}

private data class FluidToolbarKindContent(val type: String, val value: Any?, val identity: Any?, val state: Any?)

/**
 * Un id esplicito diverso vieta l'euristica: [matchId] è null solo per chiavi locali generate dalla DSL.
 * [symbol] identifica il simbolo, non la sua istanza grafica; [widthDp] è la misura fornita dal chiamante
 * per testo/campi/contenuto libero. Tinta ARGB, badge e selezione appartengono al singolo elemento.
 * [children] serve solo a Group; il modello ne prende una copia, comprese le liste annidate.
 */
internal data class FluidToolbarItem(
  val id: Any,
  val role: FluidToolbarRole = FluidToolbarRole.Action,
  val placement: FluidToolbarPlacement = FluidToolbarPlacement.Automatic,
  val symbol: Any? = null,
  val label: String? = null,
  val priority: FluidToolbarPriority = FluidToolbarPriority.Automatic,
  val overflow: Boolean = false,
  val sharedBackground: Boolean = true,
  val badge: FluidToolbarBadge? = null,
  val tintArgb: Long? = null,
  val selected: Boolean = false,
  val enabled: Boolean = true,
  val prominent: Boolean = false,
  val widthDp: Float? = null,
  val children: List<FluidToolbarItem> = emptyList(),
  val matchId: Any? = id,
  val bornFrom: Any? = null,
  val transition: FluidToolbarTransition = FluidToolbarTransition.Automatic,
  val contentKey: Any? = null,
  /** Il tipo registrato dell'elemento, se ne ha uno ([FluidToolbarKind], F6B.3a); null: un tasto di sempre. */
  val kind: FluidToolbarKind? = null,
  val keyboardContext: Any? = null,
  /**
   * F8.110 (M-117) · La forma **corta** della scritta ([label]), o null: il conteggio della selezione ha il solo numero.
   * Quando la barra non ci sta il risolutore la prende **prima** di mandare l'elemento in «Altro» ([shortWidthDp] è la sua
   * larghezza, già col margine): una scritta che può stringersi cede posto prima di sparire.
   */
  val shortLabel: String? = null,
  val shortWidthDp: Float? = null,
  /**
   * F8.110 (M-119, M-120) · La forma **più ricca** dello stesso elemento, o null: la scritta sotto l'icona delle azioni
   * della capsula, la scritta «Seleziona tutto» al posto del tondo. Ha lo stesso [id] (è lo stesso tasto che cambia faccia).
   * [resolveFluidToolbarFitting] la prende **solo se** non costa niente agli altri tasti: se la barra deve mandare in
   * «Altro» anche solo un tasto in più, o accorciare un conteggio, resta la forma semplice. Mai annidata: la forma ricca
   * non ne ha una a sua volta.
   */
  val richer: FluidToolbarItem? = null,
  /** La scritta sotto l'icona, quando c'è posto (la forma ricca di un'azione della capsula, M-119). */
  val caption: String? = null,
  /** L'altezza che la barra prende con questo elemento in forma ricca (la capsula con le scritte), o null: quella di serie. */
  val heightDp: Float? = null,
) {
  init {
    require(widthDp == null || widthDp.isFinite() && widthDp >= 0f)
    require(role == FluidToolbarRole.Group || children.isEmpty())
    require(tintArgb == null || tintArgb in 0L..0xffffffffL)
  }

  val isSpacer: Boolean get() = role == FluidToolbarRole.FixedSpacer || role == FluidToolbarRole.FlexibleSpacer
  val isPrimary: Boolean get() = prominent || role == FluidToolbarRole.Primary || role == FluidToolbarRole.Confirm ||
    placement == FluidToolbarPlacement.PrimaryAction || placement == FluidToolbarPlacement.ConfirmationAction
  val isExit: Boolean get() = role == FluidToolbarRole.Back || role == FluidToolbarRole.Close

  /** Che cosa mostra il posto, stato del tipo compreso: quando cambia, il contenuto si scambia sfocato. */
  val content: Any? get() = faceKey(kind?.state)

  /**
   * Che cosa porta il vetro (F4A.5b, il respiro del tondo che cambia simbolo): come [content], ma **senza** lo stato di un
   * tipo registrato ([FluidToolbarKind]). Per un tasto senza tipo è [content].
   */
  val glassContent: Any? get() = faceKey(null)

  private fun faceKey(state: Any?): Any {
    val face = contentKey ?: kind?.let { FluidToolbarKindContent(it.type, symbol ?: label, it.identity, state) }
      ?: ToolbarContentKey(symbol != null, symbol ?: label)
    return keyboardContext?.let { ToolbarKeyboardContent(it, face) } ?: face
  }
}

private data class ToolbarContentKey(val isSymbol: Boolean, val value: Any?)
private data class ToolbarKeyboardContent(val context: Any, val face: Any)

internal data class FluidToolbarTitles(val inline: String? = null, val large: String? = null, val subtitle: String? = null)
internal enum class FluidToolbarPresentationKind { Menu, Sheet }
internal data class FluidToolbarPresentation(val sourceId: Any, val kind: FluidToolbarPresentationKind)

/** Snapshot strutturale: ricrearlo non cambia l'identità e modificare la lista dell'app non riscrive il passato. */
internal class FluidToolbarModel(
  items: List<FluidToolbarItem> = emptyList(),
  val titles: FluidToolbarTitles = FluidToolbarTitles(),
  val presentation: FluidToolbarPresentation? = null,
) {
  val items: List<FluidToolbarItem> = items.map { it.snapshot() }

  init {
    val all = this.items.flatMap { it.tree() }
    require(all.map { it.id }.distinct().size == all.size) { "id duplicati nella barra" }
    require(all.none { it.id == FluidToolbarOverflowId }) { "id del trabocco riservato" }
    require(all.count { it.role != FluidToolbarRole.Group && it.isPrimary } <= 1) { "una sola azione principale" }
    val explicit = all.filter { it.role != FluidToolbarRole.Group && !it.isSpacer }.mapNotNull { it.matchId }
    require(explicit.distinct().size == explicit.size) { "identità di accoppiamento duplicate" }
    require(presentation == null || all.any { it.id == presentation.sourceId && !it.isSpacer && it.role != FluidToolbarRole.Group })
  }

  override fun equals(other: Any?): Boolean = other is FluidToolbarModel &&
    items == other.items && titles == other.titles && presentation == other.presentation
  override fun hashCode(): Int = 31 * (31 * items.hashCode() + titles.hashCode()) + (presentation?.hashCode() ?: 0)
}

private fun FluidToolbarItem.snapshot(): FluidToolbarItem = copy(children = children.map { it.snapshot() })

/** F8.110 · Il modello ha almeno un elemento con una forma più ricca ([FluidToolbarItem.richer]): la barra può prendere un'altra altezza. */
internal val FluidToolbarModel.hasRicherForms: Boolean get() = items.flatMap { it.tree() }.any { it.richer != null }
private fun FluidToolbarItem.tree(): List<FluidToolbarItem> = listOf(this) + children.flatMap { it.tree() }

/**
 * L'adattatore F4A.2 passa GroupItemPitch, GroupSpacing, ScreenEdgeMargin e GlassButtonLens di FluidMetrics.
 * Il modello non importa neppure Dp: è compilabile con la sola libreria standard Kotlin.
 */
internal data class FluidToolbarMetrics(
  val itemPitchDp: Float,
  val groupSpacingDp: Float,
  val edgeMarginDp: Float,
  val buttonWidthDp: Float,
  /**
   * F8.110 (M-119) · L'altezza della barra quando non è quella del tasto: la capsula con le scritte sotto le icone è più
   * alta di un tondo. Null (di serie) la barra è alta quanto un tasto ([buttonWidthDp]); [heightDp] è il valore da usare.
   */
  val tallDp: Float? = null,
) {
  init {
    require(listOf(itemPitchDp, buttonWidthDp).all { it.isFinite() && it > 0f })
    require(listOf(groupSpacingDp, edgeMarginDp).all { it.isFinite() && it >= 0f })
    require(tallDp == null || tallDp.isFinite() && tallDp > 0f)
  }

  /** L'altezza della riga dei tasti: [tallDp] se la barra ha preso una forma più alta, se no quella di un tasto. */
  val heightDp: Float get() = tallDp ?: buttonWidthDp
}

internal object FluidToolbarOverflowId
internal data class FluidToolbarGroupId(val members: Set<Any>)
internal data class FluidToolbarGroup(
  val id: FluidToolbarGroupId,
  val side: FluidToolbarSide,
  val items: List<FluidToolbarItem>,
  val leftDp: Float,
  val widthDp: Float,
  val sharedBackground: Boolean,
)

internal data class FluidToolbarElement(
  val item: FluidToolbarItem,
  val side: FluidToolbarSide,
  val groupId: FluidToolbarGroupId?,
  val leftDp: Float,
  val widthDp: Float,
  val inOverflow: Boolean = false,
) {
  val centerDp: Float get() = leftDp + widthDp / 2f
}

internal data class FluidToolbarResolved(
  val groups: List<FluidToolbarGroup>,
  val elements: List<FluidToolbarElement>,
  val overflow: List<FluidToolbarItem>,
  val widthDp: Float,
  val requiredWidthDp: Float,
  val fits: Boolean,
  val metrics: FluidToolbarMetrics,
  val titles: FluidToolbarTitles,
  val presentation: FluidToolbarPresentation?,
  /** F8.110 (M-117) · Gli elementi che hanno preso la loro forma corta ([FluidToolbarItem.shortLabel]) per starci. */
  val shortened: Set<Any> = emptySet(),
) {
  val overflowElement: FluidToolbarElement? get() = elements.firstOrNull { it.item.id == FluidToolbarOverflowId }
  fun element(id: Any): FluidToolbarElement? = elements.firstOrNull { it.item.id == id }
}

private data class ToolbarToken(val item: FluidToolbarItem, val side: FluidToolbarSide, val groupPath: List<Any>)
private data class ToolbarDraft(val side: FluidToolbarSide, val path: List<Any>, val items: MutableList<FluidToolbarItem>, val gap: Float)

private fun FluidToolbarItem.side(): FluidToolbarSide = when {
  isPrimary -> FluidToolbarSide.Trailing
  placement == FluidToolbarPlacement.Principal -> FluidToolbarSide.Center
  placement in listOf(FluidToolbarPlacement.Navigation, FluidToolbarPlacement.Leading, FluidToolbarPlacement.CancellationAction) ->
    FluidToolbarSide.Leading
  placement == FluidToolbarPlacement.PinnedTrailing -> FluidToolbarSide.Trailing
  isExit -> FluidToolbarSide.Leading
  else -> FluidToolbarSide.Trailing
}

private fun toolbarTokens(items: List<FluidToolbarItem>, bar: FluidToolbarBar): List<ToolbarToken> {
  val flat = ArrayList<ToolbarToken>()
  fun add(item: FluidToolbarItem, path: List<Any>, parent: FluidToolbarItem?) {
    val inherited = if (parent == null) item else item.copy(
      placement = if (item.placement == FluidToolbarPlacement.Automatic) parent.placement else item.placement,
      priority = if (item.priority == FluidToolbarPriority.Automatic) parent.priority else item.priority,
      overflow = item.overflow || parent.overflow,
      sharedBackground = item.sharedBackground && parent.sharedBackground,
    )
    if (inherited.role == FluidToolbarRole.Group) {
      inherited.children.forEach { add(it, path + inherited.id, inherited) }
    } else if (bar == FluidToolbarBar.Keyboard || bar == FluidToolbarBar.TopOnly ||
      (bar == FluidToolbarBar.Bottom) == (inherited.placement == FluidToolbarPlacement.BottomBar)) {
      val lowerFallback = bar == FluidToolbarBar.TopOnly && inherited.placement == FluidToolbarPlacement.BottomBar
      if (!lowerFallback || !inherited.isSpacer) {
        flat += ToolbarToken(if (lowerFallback) inherited.copy(overflow = true) else inherited, inherited.side(), path)
      }
    }
  }
  items.forEach { add(it, emptyList(), null) }
  // Prima/dopo uno spazio flessibile sono estremi diversi, non due vetri sovrapposti sullo stesso lato.
  val totals = flat.filter { it.item.role == FluidToolbarRole.FlexibleSpacer }.groupingBy { it.side }.eachCount()
  val seen = mutableMapOf<FluidToolbarSide, Int>()
  return flat.map { token ->
    val total = totals[token.side] ?: 0
    val count = seen[token.side] ?: 0
    if (token.item.role == FluidToolbarRole.FlexibleSpacer) seen[token.side] = count + 1
    val side = when {
      total == 0 || token.item.isPrimary || token.item.isExit || token.item.placement == FluidToolbarPlacement.PinnedTrailing -> token.side
      count == 0 -> FluidToolbarSide.Leading
      count == total -> FluidToolbarSide.Trailing
      else -> FluidToolbarSide.Center
    }
    val keyboardLeading = bar == FluidToolbarBar.Keyboard && total == 0 &&
      token.item.placement == FluidToolbarPlacement.Automatic && !token.item.isPrimary && !token.item.isExit
    token.copy(side = if (keyboardLeading) FluidToolbarSide.Leading else side)
  }
}

private fun FluidToolbarItem.canShare(): Boolean = sharedBackground && !isPrimary && !isExit &&
  placement != FluidToolbarPlacement.PinnedTrailing &&
  role in listOf(FluidToolbarRole.Action, FluidToolbarRole.Search)

private fun toolbarDrafts(tokens: List<ToolbarToken>, hidden: Set<Any>, more: Boolean, metrics: FluidToolbarMetrics): List<ToolbarDraft> {
  val result = ArrayList<ToolbarDraft>()
  for (side in FluidToolbarSide.entries) {
    var current: ToolbarDraft? = null
    var gap = metrics.groupSpacingDp
    for (token in tokens.filter { it.side == side }) {
      val item = token.item
      if (item.isSpacer) {
        current = null
        gap = max(gap, item.widthDp ?: metrics.groupSpacingDp)
        continue
      }
      if (item.id in hidden) continue
      if (current != null && current.path == token.groupPath && current.items.last().canShare() && item.canShare()) {
        current.items += item
      } else {
        current = ToolbarDraft(side, token.groupPath, arrayListOf(item), gap)
        result += current
        gap = metrics.groupSpacingDp
      }
    }
  }
  if (more) result += ToolbarDraft(FluidToolbarSide.Trailing, emptyList(), arrayListOf(
    FluidToolbarItem(FluidToolbarOverflowId, FluidToolbarRole.Overflow, symbol = FluidToolbarOverflowId),
  ), metrics.groupSpacingDp)
  // L'azione principale è esterna; PinnedTrailing è il bordo destro anche se è dichiarato prima.
  return result.sortedWith(compareBy<ToolbarDraft>({ it.side.ordinal }, {
    if (it.side != FluidToolbarSide.Trailing) 0 else when {
      it.items.any { item -> item.placement == FluidToolbarPlacement.PinnedTrailing } -> 3
      it.items.any { item -> item.isPrimary } -> 2
      it.items.any { item -> item.role == FluidToolbarRole.Overflow } -> 1
      else -> 0
    }
  }))
}

private fun FluidToolbarItem.width(metrics: FluidToolbarMetrics): Float = max(metrics.buttonWidthDp, widthDp ?: metrics.buttonWidthDp)
private fun ToolbarDraft.width(metrics: FluidToolbarMetrics): Float =
  items.sumOf { it.width(metrics).toDouble() }.toFloat() + (items.size - 1) * (metrics.itemPitchDp - metrics.buttonWidthDp)

private fun List<ToolbarDraft>.sideWidth(side: FluidToolbarSide, metrics: FluidToolbarMetrics): Float {
  val row = filter { it.side == side }
  return row.sumOf { it.width(metrics).toDouble() }.toFloat() + row.drop(1).sumOf { it.gap.toDouble() }.toFloat()
}

private fun List<ToolbarDraft>.requiredWidth(metrics: FluidToolbarMetrics): Float {
  val leading = sideWidth(FluidToolbarSide.Leading, metrics)
  val center = sideWidth(FluidToolbarSide.Center, metrics)
  val trailing = sideWidth(FluidToolbarSide.Trailing, metrics)
  val inside = if (center > 0f && centerTakesTitlePlace()) {
    // Al posto del titolo (F6B.10): come il titolo di UIKit, sta al centro se ci sta, se no nello spazio che resta fra i
    // due lati. Chiede solo la sua larghezza, non quella del lato più largo ripetuta dall'altra parte.
    leading + center + trailing + (if (leading > 0f) metrics.groupSpacingDp else 0f) + if (trailing > 0f) metrics.groupSpacingDp else 0f
  } else if (center > 0f) center + 2f * max(
    if (leading > 0f) leading + metrics.groupSpacingDp else 0f,
    if (trailing > 0f) trailing + metrics.groupSpacingDp else 0f,
  ) else leading + trailing + if (leading > 0f && trailing > 0f) metrics.groupSpacingDp else 0f
  return if (inside == 0f) 0f else metrics.edgeMarginDp * 2f + inside
}

/** Vero se al centro ci sono solo elementi al posto del titolo ([FluidToolbarKind.takesTitlePlace], F6B.10). */
private fun List<ToolbarDraft>.centerTakesTitlePlace(): Boolean {
  val center = filter { it.side == FluidToolbarSide.Center }
  return center.isNotEmpty() && center.all { draft -> draft.items.all { it.kind?.takesTitlePlace == true } }
}

/**
 * R1 B1–B10, R5 B11: icone insieme, testo/uscita/principale isolati, tre gruppi e menu compreso nel conto.
 * Le uscite (indietro e Chiudi) non contano nei tre: R5 B11 mostra indietro più tre vetri (F4A.2b). Nemmeno «Seleziona
 * tutto», che in selezione sta al posto dell'indietro ([holdsNavigationSlot], F6B.12).
 * I pareggi espellono dall'interno verso l'esterno; l'ordine nel menu resta quello dichiarato.
 * Con vincoli impossibili (es. finestra più stretta di un fissato) [FluidToolbarResolved.fits] è false:
 * non si perde in silenzio un comando protetto. Nessuna misura di testo viene indovinata dal modello.
 */
internal fun resolveFluidToolbar(
  model: FluidToolbarModel,
  widthDp: Float,
  searchActive: Boolean = false,
  metrics: FluidToolbarMetrics,
  bar: FluidToolbarBar = FluidToolbarBar.Top,
): FluidToolbarResolved {
  require(widthDp.isFinite() && widthDp >= 0f)
  val tokens = toolbarTokens(model.items, bar)
  val actions = tokens.filter { !it.item.isSpacer }
  require(actions.count { it.item.isPrimary } <= 1) { "un gruppo non può dichiarare più azioni principali" }
  val hidden = actions.filter { it.item.overflow || searchActive && it.item.placement == FluidToolbarPlacement.PinnedTrailing }
    .mapTo(linkedSetOf()) { it.item.id }
  val candidates = actions.filter { !it.item.isExit && !it.item.isPrimary && it.item.placement != FluidToolbarPlacement.PinnedTrailing }
    .sortedWith(compareBy<ToolbarToken>({ it.item.priority.ordinal }, {
      val index = actions.indexOf(it)
      if (it.side == FluidToolbarSide.Leading) -index else index
    }))
  // F8.110 (M-117): un elemento con una forma corta ([FluidToolbarItem.shortLabel]) la prende **prima che esca qualunque
  // cosa**, non al suo turno: accorciare non toglie niente a nessuno, mentre far uscire un tasto prima porta in barra il
  // «···» (46 dp) e, col conteggio al centro, quei 46 dp si pagano due volte (la barra centra il conteggio, R5 B11), e la
  // forma corta non ci starebbe più. I token di [current] hanno le forme corte di chi le ha già prese; [tokens] resta
  // com'è dichiarato (le voci di «Altro» le leggono intere).
  val shortened = linkedSetOf<Any>()
  var current = tokens
  fun fits(list: List<ToolbarDraft>) = list.count { draft -> draft.countsInCap() } <= 3 && list.requiredWidth(metrics) <= widthDp
  var drafts = toolbarDrafts(current, hidden, hidden.isNotEmpty(), metrics)
  for (candidate in candidates) {
    if (fits(drafts)) break
    if (candidate.item.shortLabel != null && shortened.add(candidate.item.id)) {
      current = tokens.map { if (it.item.id in shortened) it.copy(item = it.item.shortForm()) else it }
      drafts = toolbarDrafts(current, hidden, hidden.isNotEmpty(), metrics)
    }
  }
  for (candidate in candidates) {
    if (fits(drafts)) break
    if (hidden.add(candidate.item.id)) drafts = toolbarDrafts(current, hidden, true, metrics)
  }
  // «Seleziona tutto» esce solo se lo spazio non basta (F6B.12): se è uscito senza liberare posto, torna.
  for (slot in candidates.filter { it.item.holdsNavigationSlot && !it.item.overflow && it.item.id in hidden }) {
    hidden.remove(slot.item.id)
    val back = toolbarDrafts(current, hidden, hidden.isNotEmpty(), metrics)
    if (fits(back)) {
      drafts = back
    } else hidden.add(slot.item.id)
  }
  // La conferma localizzata può essere più larga della finestra. Si misura la riga
  // dopo il trabocco e si accorcia la scritta fino alla lente, conservando il nome intero nel bersaglio.
  val requestedWidth = drafts.requiredWidth(metrics)
  if (requestedWidth > widthDp && hidden.isNotEmpty()) {
    var excess = requestedWidth - widthDp
    for (draft in drafts) for ((index, item) in draft.items.withIndex()) {
      if (item.symbol != null || item.contentKey != null || item.widthDp == null) continue
      val shrink = minOf(excess, (item.width(metrics) - metrics.buttonWidthDp).coerceAtLeast(0f))
      if (shrink > 0f) {
        draft.items[index] = item.copy(widthDp = item.width(metrics) - shrink)
        excess -= shrink
      }
    }
  }
  val inner = drafts.requiredWidth(metrics) - metrics.edgeMarginDp * 2f
  val margin = ((widthDp - inner) / 2f).coerceIn(0f, metrics.edgeMarginDp)
  // Se anche le sole lenti si sovrappongono, Altro è l'accesso a tutti i comandi.
  // L'uscita ha la precedenza finché c'è posto per entrambi.
  if (inner > widthDp && drafts.size > 1) {
    for (token in actions.sortedBy { it.item.isExit }) {
      if (hidden.add(token.item.id)) drafts = toolbarDrafts(current, hidden, true, metrics)
      if (drafts.requiredWidth(metrics) - metrics.edgeMarginDp * 2f <= widthDp) break
    }
  }
  val groups = ArrayList<FluidToolbarGroup>()
  val elements = ArrayList<FluidToolbarElement>()
  val titlePlace = drafts.centerTakesTitlePlace()
  for (side in FluidToolbarSide.entries) {
    val row = drafts.filter { it.side == side }
    val rowWidth = drafts.sideWidth(side, metrics)
    var left = when (side) {
      FluidToolbarSide.Leading -> margin
      FluidToolbarSide.Center -> if (titlePlace) {
        // Al centro se ci sta; se no accanto al lato più largo, nello spazio libero (F6B.10, come il titolo di UIKit).
        val leading = drafts.sideWidth(FluidToolbarSide.Leading, metrics)
        val trailing = drafts.sideWidth(FluidToolbarSide.Trailing, metrics)
        val from = margin + if (leading > 0f) leading + metrics.groupSpacingDp else 0f
        val to = widthDp - margin - (if (trailing > 0f) trailing + metrics.groupSpacingDp else 0f) - rowWidth
        ((widthDp - rowWidth) / 2f).coerceIn(from, max(from, to))
      } else {
        (widthDp - rowWidth) / 2f
      }
      FluidToolbarSide.Trailing -> widthDp - margin - rowWidth
    }
    row.forEachIndexed { index, draft ->
      if (index > 0) left += draft.gap
      val onlySlot = drafts.size == 1 && draft.items.size == 1
      val groupWidth = if (onlySlot) minOf(draft.width(metrics), widthDp) else draft.width(metrics)
      if (onlySlot) left = left.coerceIn(0f, widthDp - groupWidth)
      val groupId = FluidToolbarGroupId(draft.items.mapTo(linkedSetOf()) { it.id })
      groups += FluidToolbarGroup(groupId, side, draft.items.toList(), left, groupWidth, draft.items.first().sharedBackground)
      var itemLeft = left
      for (item in draft.items) {
        elements += FluidToolbarElement(item, side, groupId, itemLeft, if (onlySlot) groupWidth else item.width(metrics))
        itemLeft += item.width(metrics) + metrics.itemPitchDp - metrics.buttonWidthDp
      }
      left += groupWidth
    }
  }
  val overflow = actions.filter { it.item.id in hidden }.map { it.item }
  elements += actions.filter { it.item.id in hidden }.map {
    FluidToolbarElement(it.item, it.side, null, 0f, it.item.width(metrics), inOverflow = true)
  }
  val required = drafts.requiredWidth(metrics)
  return FluidToolbarResolved(groups, elements, overflow, widthDp, required,
    groups.count { group -> group.items.none { it.holdsNavigationSlot || it.kind?.takesTitlePlace == true } } <= 3 &&
      required <= widthDp,
    metrics, model.titles, model.presentation, shortened - hidden)
}

/** F8.110 (M-117) · L'elemento nella sua forma corta ([FluidToolbarItem.shortLabel]): la scritta e la larghezza della corta. */
private fun FluidToolbarItem.shortForm(): FluidToolbarItem =
  copy(label = shortLabel, widthDp = shortWidthDp ?: widthDp, shortLabel = null, shortWidthDp = null)

/**
 * Se il gruppo conta nel tetto dei tre (R5 B11): le uscite no (F4A.2b), «Seleziona tutto» al posto dell'indietro no
 * (F6B.12), e nemmeno chi sta al posto del titolo (F6B.10).
 */
private fun ToolbarDraft.countsInCap(): Boolean = items.none { it.holdsNavigationSlot || it.kind?.takesTitlePlace == true }

/**
 * [resolveFluidToolbar] per un modello con elementi che sanno stringersi ([FluidToolbarKind.narrower], F6B.10: la pillola
 * di attività che diventa il solo anello). La risoluzione non cambia: si risolve con la forma larga e, se serve, con quella
 * stretta, e si sceglie.
 *
 * - [narrow] vero: sempre la forma stretta. È la barra che si ritira (F4A.4): [FluidToolbarBar] lo passa da quando il
 *   ritiro lascia lo zero a quando ci torna (`rememberFluidToolbarRetracting`).
 * - Altrimenti la forma larga **se** non fa uscire più tasti di quella stretta e l'elemento ci sta intero (non accorciato,
 *   non nel menu «Altro»); se no la stretta. È il ripiego del piano: la pillola diventa minima **prima** di far uscire un
 *   tasto `Automatic`.
 *
 * Senza elementi che sanno stringersi è [resolveFluidToolbar], al bit. Pura.
 */
internal fun resolveFluidToolbarFitting(
  model: FluidToolbarModel,
  widthDp: Float,
  searchActive: Boolean = false,
  metrics: FluidToolbarMetrics,
  bar: FluidToolbarBar = FluidToolbarBar.Top,
  narrow: Boolean = false,
): FluidToolbarResolved {
  // F8.110 · Le forme più ricche ([FluidToolbarItem.richer]): la scritta sotto l'icona, «Seleziona tutto» scritto. Solo per
  // quelle che stanno in questa barra; senza, è la risoluzione di sempre, al bit.
  val here = toolbarTokens(model.items, bar).filter { it.item.richer != null }.map { it.item.id }.toSet()
  if (here.isEmpty()) return resolveFluidToolbarNarrowing(model, widthDp, searchActive, metrics, bar, narrow)
  val plain = resolveFluidToolbarNarrowing(model.withRicher(emptySet()), widthDp, searchActive, metrics, bar, narrow)
  // Con le forme ricche in barra, e alta quanto la più alta di loro (la capsula con le scritte è più alta di un tondo).
  val richModel = model.withRicher(here)
  val tall = toolbarTokens(richModel.items, bar).filter { it.item.id in here }.mapNotNull { it.item.heightDp }.maxOrNull()
  val richMetrics = if (tall == null || tall <= metrics.heightDp) metrics else metrics.copy(tallDp = tall)
  val rich = resolveFluidToolbarNarrowing(richModel, widthDp, searchActive, richMetrics, bar, narrow)
  // La forma ricca si prende **solo se non costa niente**: nessun tasto in più in «Altro», nessuna scritta accorciata in
  // più, tutti i suoi elementi in barra e interi, e la riga ci sta se ci stava. Se no restano le icone di sempre.
  fun evicted(resolved: FluidToolbarResolved) = resolved.overflow.count { !it.overflow }
  val whole = here.all { id ->
    val element = rich.element(id)
    val wanted = richModel.items.flatMap { it.tree() }.firstOrNull { it.id == id }?.widthDp
    element != null && !element.inOverflow && (wanted == null || element.widthDp >= wanted - FluidToolbarWidthToleranceDp)
  }
  return if (whole && evicted(rich) <= evicted(plain) && (rich.shortened - plain.shortened).isEmpty() &&
    (rich.fits || !plain.fits)) rich else plain
}

/** Il modello con le forme ricche di [ids] al posto di quelle semplici; con nessun id, senza nessuna forma ricca. */
private fun FluidToolbarModel.withRicher(ids: Set<Any>): FluidToolbarModel =
  FluidToolbarModel(items.map { it.withRicher(ids) }, titles, presentation)

private fun FluidToolbarItem.withRicher(ids: Set<Any>): FluidToolbarItem {
  val rich = richer
  return when {
    role == FluidToolbarRole.Group -> copy(children = children.map { it.withRicher(ids) })
    rich != null && id in ids -> rich.copy(richer = null)
    rich != null -> copy(richer = null)
    else -> this
  }
}

/** [resolveFluidToolbarFitting] senza le forme ricche: il ripiego delle forme che sanno stringersi ([FluidToolbarKind.narrower]). */
private fun resolveFluidToolbarNarrowing(
  model: FluidToolbarModel,
  widthDp: Float,
  searchActive: Boolean,
  metrics: FluidToolbarMetrics,
  bar: FluidToolbarBar,
  narrow: Boolean,
): FluidToolbarResolved {
  val wide = model.items.flatMap { it.tree() }.filter { it.kind?.narrower != null }
  if (wide.isEmpty()) return resolveFluidToolbar(model, widthDp, searchActive, metrics, bar)
  val slim = FluidToolbarModel(model.items.map { it.narrowed() }, model.titles, model.presentation)
  val slimResolved = resolveFluidToolbar(slim, widthDp, searchActive, metrics, bar)
  if (narrow) return slimResolved
  val wideResolved = resolveFluidToolbar(model, widthDp, searchActive, metrics, bar)
  fun evicted(resolved: FluidToolbarResolved) = resolved.overflow.count { !it.overflow && it.kind?.narrower == null }
  // Un elemento che non sta in questa barra (la pillola in una barra in basso) non ha posto né nell'una né nell'altra.
  val whole = wide.all { item ->
    val element = wideResolved.element(item.id)
    element == null || !element.inOverflow && element.widthDp >= (item.widthDp ?: element.widthDp) - FluidToolbarWidthToleranceDp
  }
  return if (whole && evicted(wideResolved) <= evicted(slimResolved) && (wideResolved.fits || !slimResolved.fits)) {
    wideResolved
  } else {
    slimResolved
  }
}

/** L'elemento nella sua forma stretta ([FluidToolbarKind.narrower]), e così i figli di un gruppo. */
private fun FluidToolbarItem.narrowed(): FluidToolbarItem {
  val slim = kind?.narrower
  val children = children.map { it.narrowed() }
  return if (slim == null) copy(children = children) else copy(kind = slim, widthDp = slim.widthDp, children = children)
}

/** Due misure più vicine di così (dp) sono la stessa: le somme del modello possono differire di un ulp. */
private const val FluidToolbarWidthToleranceDp = 0.01f

internal enum class FluidToolbarMatch { Id, Role, Symbol, OutsideOrder }
internal enum class FluidToolbarElementChange {
  Matched, BornFromNeighbour, MergeIntoNeighbour, Materialize, Dematerialize, IntoOverflow, OutOfOverflow, InOverflow, Identity,
}
internal enum class FluidToolbarContentChange { None, BlurReplace, BlurAppear, BlurDisappear, Crossfade, Identity }
internal data class FluidToolbarElementDiff(
  val from: FluidToolbarElement?,
  val to: FluidToolbarElement?,
  val change: FluidToolbarElementChange,
  val content: FluidToolbarContentChange,
  val matchedBy: FluidToolbarMatch? = null,
  val neighbourId: Any? = null,
  val insideGroup: Boolean = false,
) {
  val moved: Boolean get() = from != null && to != null && !from.inOverflow && !to.inOverflow && from.leftDp != to.leftDp
  val appearanceChanged: Boolean get() = from != null && to != null &&
    (from.item.tintArgb != to.item.tintArgb || from.item.selected != to.item.selected || from.item.badge != to.item.badge ||
      from.item.isPrimary != to.item.isPrimary)
}

internal enum class FluidToolbarGroupChange { Matched, Split, Merge, Reconfigured, BornFromNeighbour, MergeIntoNeighbour, Materialize, Dematerialize }
internal data class FluidToolbarGroupDiff(
  val from: List<FluidToolbarGroup>,
  val to: List<FluidToolbarGroup>,
  val change: FluidToolbarGroupChange,
  val neighbourId: FluidToolbarGroupId? = null,
  val animateShape: Boolean = true,
  /**
   * Vero per **un vetro che cambia nello stesso posto** (F6B.11, scelta di Alessio del 22 novembre 2026: «un tasto della
   * barra che cambia resta un vetro solo»): un gruppo che se ne va e uno che arriva al suo posto, senza un tasto in
   * comune, sono lo stesso vetro ([FluidToolbarGroupChange.Matched]). Vedi [fluidToolbarInPlace].
   */
  val inPlace: Boolean = false,
)

/**
 * **Un tasto che cambia nello stesso posto resta un vetro solo** (F6B.11; Alessio, 22 novembre 2026, sulle riprese della
 * selezione: «i tasti della barra quando cambiano non cambiano solo icona, ma è come se ci fossero due tasti durante lo
 * scambio»). Fra i gruppi di [from] e di [to] che nessuna corrispondenza ha legato (nessun tasto in comune: [oldGroups] e
 * [newGroups]), le coppie che stanno **nello stesso posto**: lo stesso lato e sovrapposti per almeno metà del più stretto
 * ([FluidToolbarInPlaceOverlap]), la coppia più sovrapposta per prima.
 *
 * Solo dove il piano non le fa già essere un vetro: quando uno dei due vetri compare e se ne va **per lente**, cioè
 * un'uscita (indietro, Chiudi) o un elemento che chiede la lente ([FluidToolbarKind.materializes], la pillola di attività).
 * Lì oggi il vetro vecchio esce per lente mentre il nuovo nasce sul posto, e per qualche fotogramma si vedono due contorni
 * uno dentro l'altro (l'indietro che diventa «Seleziona tutto»). Fra due vetri ordinari nello stesso posto il piano fa già
 * la staffetta (F3.11: chi confluisce nel vetro che nasce da lui è lo stesso vetro che cambia identità), e resta così.
 *
 * Restano fuori, e tengono la lente: chi nasce o se ne va **davvero** (nessuno al suo posto), un tasto che c'è nei due stati
 * (anche se il modello lo fa ripartire per lente: troppo lontano, incrociato), un contatore temporaneo che chiede la lente
 * ([FluidToolbarTransition.Materialize]) e un tasto senza vetro. Pura.
 */
internal fun fluidToolbarInPlace(
  from: FluidToolbarResolved,
  to: FluidToolbarResolved,
  oldGroups: List<FluidToolbarGroup>,
  newGroups: List<FluidToolbarGroup>,
): List<Pair<FluidToolbarGroup, FluidToolbarGroup>> {
  val before = from.elements.mapTo(HashSet()) { it.item.id }
  val after = to.elements.mapTo(HashSet()) { it.item.id }
  fun FluidToolbarGroup.lens(): Boolean = items.any { it.isExit || it.kind?.materializes == true }
  fun FluidToolbarGroup.eligible(): Boolean = sharedBackground && items.none { !it.sharedBackground ||
    it.transition == FluidToolbarTransition.Materialize || it.transition == FluidToolbarTransition.Identity }
  fun overlap(a: FluidToolbarGroup, b: FluidToolbarGroup): Float {
    val shared = minOf(a.leftDp + a.widthDp, b.leftDp + b.widthDp) - maxOf(a.leftDp, b.leftDp)
    val narrow = minOf(a.widthDp, b.widthDp)
    return if (narrow <= 0f) 0f else shared / narrow
  }
  val candidates = ArrayList<Triple<FluidToolbarGroup, FluidToolbarGroup, Float>>()
  for (old in oldGroups) {
    if (!old.eligible() || old.items.any { it.id in after }) continue
    for (new in newGroups) {
      if (new.side != old.side || !new.eligible() || new.items.any { it.id in before }) continue
      if (!old.lens() && !new.lens()) continue
      val share = overlap(old, new)
      if (share >= FluidToolbarInPlaceOverlap) candidates += Triple(old, new, share)
    }
  }
  val result = ArrayList<Pair<FluidToolbarGroup, FluidToolbarGroup>>()
  for ((old, new, _) in candidates.sortedByDescending { it.third }) {
    if (result.any { it.first === old || it.second === new }) continue
    result += old to new
  }
  return result
}

/**
 * Quanto due vetri devono sovrapporsi, in parte del più stretto, per stare «nello stesso posto» ([fluidToolbarInPlace]):
 * metà. L'indietro e «Seleziona tutto» si coprono per intero; due tasti vicini (12 dp fra l'uno e l'altro) per niente.
 * A occhio, 23 novembre 2026.
 */
internal const val FluidToolbarInPlaceOverlap: Float = 0.5f

internal enum class FluidToolbarTitleKind { Inline, Large, Subtitle }
internal enum class FluidToolbarTitleChange { BlurReplace, BlurAppear, BlurDisappear, PageContent }
internal data class FluidToolbarTitleDiff(val kind: FluidToolbarTitleKind, val change: FluidToolbarTitleChange, val from: String?, val to: String?)
internal data class FluidToolbarPresentationDiff(
  val request: FluidToolbarPresentation,
  val sourceGroupId: FluidToolbarGroupId,
  val opening: Boolean,
)

internal data class FluidToolbarDiff(
  val elements: List<FluidToolbarElementDiff>,
  val groups: List<FluidToolbarGroupDiff>,
  val titles: List<FluidToolbarTitleDiff>,
  val presentations: List<FluidToolbarPresentationDiff>,
  val startsNow: Boolean,
  val motion: FluidToolbarMotion,
)

private data class ToolbarPair(val from: FluidToolbarElement, val to: FluidToolbarElement, val by: FluidToolbarMatch)

private fun FluidToolbarElement.semanticRole(): Any? = when {
  item.isExit -> "exit"
  item.isPrimary -> "primary"
  item.role == FluidToolbarRole.Overflow -> "overflow"
  item.role == FluidToolbarRole.Search -> "search"
  item.role == FluidToolbarRole.Text -> "text"
  else -> null
}

private fun toolbarPairs(from: FluidToolbarResolved, to: FluidToolbarResolved): List<ToolbarPair> {
  val sources = from.elements.toMutableList()
  val targets = to.elements.toMutableList()
  val pairs = ArrayList<ToolbarPair>()
  fun accept(a: FluidToolbarElement, b: FluidToolbarElement, by: FluidToolbarMatch) {
    pairs += ToolbarPair(a, b, by)
    sources.remove(a)
    targets.remove(b)
  }
  for (b in targets.toList()) {
    val a = sources.firstOrNull { b.item.matchId != null && it.item.matchId == b.item.matchId && it.side == b.side }
    if (a != null) accept(a, b, FluidToolbarMatch.Id)
  }
  for (side in FluidToolbarSide.entries) {
    fun outside(element: FluidToolbarElement): Float = if (side == FluidToolbarSide.Trailing) -element.centerDp else element.centerDp
    for (by in listOf(FluidToolbarMatch.Role, FluidToolbarMatch.Symbol, FluidToolbarMatch.OutsideOrder)) {
      for (b in targets.filter { it.side == side && it.item.matchId == null && !it.inOverflow }.sortedBy { outside(it) }) {
        val eligible = sources.filter { it.side == side && it.item.matchId == null && !it.inOverflow }
        val key = if (by == FluidToolbarMatch.Role) b.semanticRole() else b.item.symbol
        val a = when (by) {
          FluidToolbarMatch.Role, FluidToolbarMatch.Symbol -> if (key == null) null else eligible.singleOrNull {
            (if (by == FluidToolbarMatch.Role) it.semanticRole() else it.item.symbol) == key
          }?.takeIf { targets.count { target -> target.side == side && target.item.matchId == null && !target.inOverflow &&
            (if (by == FluidToolbarMatch.Role) target.semanticRole() else target.item.symbol) == key } == 1 }
          else -> eligible.sortedBy { outside(it) }.firstOrNull()
        }
        if (a != null) accept(a, b, by)
      }
    }
  }
  return pairs
}

private fun toolbarGroupDiffs(from: FluidToolbarResolved, to: FluidToolbarResolved, pairs: List<ToolbarPair>): List<FluidToolbarGroupDiff> {
  val edges = linkedSetOf<Pair<FluidToolbarGroupId, FluidToolbarGroupId>>()
  for (pair in pairs) {
    val old = if (pair.from.inOverflow && !pair.to.inOverflow) from.overflowElement?.groupId else pair.from.groupId
    val new = if (pair.to.inOverflow && !pair.from.inOverflow) to.overflowElement?.groupId else pair.to.groupId
    if (old != null && new != null) edges += old to new
  }
  val remainingOld = from.groups.toMutableList()
  val remainingNew = to.groups.toMutableList()
  val result = ArrayList<FluidToolbarGroupDiff>()
  while (true) {
    val edge = edges.firstOrNull { e -> remainingOld.any { it.id == e.first } && remainingNew.any { it.id == e.second } } ?: break
    val oldIds = linkedSetOf(edge.first)
    val newIds = linkedSetOf(edge.second)
    do {
      val before = oldIds.size + newIds.size
      edges.forEach { (a, b) -> if (a in oldIds || b in newIds) { oldIds += a; newIds += b } }
    } while (before != oldIds.size + newIds.size)
    val old = remainingOld.filter { it.id in oldIds }
    val new = remainingNew.filter { it.id in newIds }
    result += FluidToolbarGroupDiff(old, new, when {
      old.size == 1 && new.size == 1 -> FluidToolbarGroupChange.Matched
      old.size == 1 -> FluidToolbarGroupChange.Split
      new.size == 1 -> FluidToolbarGroupChange.Merge
      else -> FluidToolbarGroupChange.Reconfigured
    })
    remainingOld.removeAll(old.toSet())
    remainingNew.removeAll(new.toSet())
  }
  // F6B.11: un vetro che cambia nello stesso posto resta lo stesso vetro (vedi [fluidToolbarInPlace]).
  for ((old, new) in fluidToolbarInPlace(from, to, remainingOld, remainingNew)) {
    result += FluidToolbarGroupDiff(listOf(old), listOf(new), FluidToolbarGroupChange.Matched, inPlace = true)
    remainingOld.remove(old)
    remainingNew.remove(new)
  }
  for (group in remainingNew) {
    val forced = group.items.any { it.transition != FluidToolbarTransition.Automatic || it.isExit }
    val explicit = group.items.firstNotNullOfOrNull { item -> item.bornFrom?.let { from.element(it)?.groupId } }
    val donor = from.groups.filter { it.side == group.side && it.sharedBackground && it.id != group.id }
      .minByOrNull { abs(it.leftDp + it.widthDp / 2f - group.leftDp - group.widthDp / 2f) }
    val neighbour = if (forced || !group.sharedBackground) null else explicit?.let { id -> from.groups.firstOrNull { it.id == id && it.side == group.side } } ?: donor
    result += FluidToolbarGroupDiff(emptyList(), listOf(group), if (neighbour == null) FluidToolbarGroupChange.Materialize else
      FluidToolbarGroupChange.BornFromNeighbour, neighbour?.id)
  }
  for (group in remainingOld) {
    val forced = group.items.any { it.transition != FluidToolbarTransition.Automatic || it.isExit }
    val neighbour = if (forced || !group.sharedBackground) null else to.groups.filter { it.side == group.side && it.sharedBackground && it.id != group.id }
      .minByOrNull { abs(it.leftDp + it.widthDp / 2f - group.leftDp - group.widthDp / 2f) }
    result += FluidToolbarGroupDiff(listOf(group), emptyList(), if (neighbour == null) FluidToolbarGroupChange.Dematerialize else
      FluidToolbarGroupChange.MergeIntoNeighbour, neighbour?.id)
  }
  return result
}

/**
 * Corrispondenze, non fotogrammi: il piano F3 possiede molle, colli, distanze dal vicino e catture.
 * D1 tiene ferma la barra durante il gesto, D2 conserva il contenuto dei gruppi che si dividono/uniscono,
 * D3 dichiara la parentela, D4 tratta il cambio scheda come uno stato senza verso.
 * Un grafo molti-a-molti non fa attraversare i gruppi: i membri trasferiti rinascono (M10).
 */
internal fun diffFluidToolbar(
  from: FluidToolbarResolved,
  to: FluidToolbarResolved,
  trigger: FluidToolbarTrigger = FluidToolbarTrigger.State,
  motion: FluidToolbarMotion = FluidToolbarMotion.Full,
): FluidToolbarDiff {
  if (trigger == FluidToolbarTrigger.PredictiveBackPreview || trigger == FluidToolbarTrigger.PredictiveBackCancelled) {
    return FluidToolbarDiff(emptyList(), emptyList(), emptyList(), emptyList(), false, motion)
  }
  val pairs = toolbarPairs(from, to)
  val rawGroups = toolbarGroupDiffs(from, to, pairs)
  val shapedSides = mutableSetOf<FluidToolbarSide>()
  val groups = rawGroups.map { group ->
    val side = (group.to.firstOrNull() ?: group.from.first()).side
    val shapeEvent = group.change !in listOf(FluidToolbarGroupChange.Matched, FluidToolbarGroupChange.Materialize, FluidToolbarGroupChange.Dematerialize)
    val animate = motion == FluidToolbarMotion.Full && group.from.plus(group.to).flatMap { it.items }
      .none { it.transition == FluidToolbarTransition.Identity } && (!shapeEvent || shapedSides.add(side))
    group.copy(animateShape = animate)
  }
  val continuations = mutableMapOf<FluidToolbarGroupId, FluidToolbarGroupId>()
  for (graph in groups.filter { it.change == FluidToolbarGroupChange.Reconfigured }) {
    val candidates = pairs.filter { pair -> graph.from.any { it.id == pair.from.groupId } && graph.to.any { it.id == pair.to.groupId } }
      .groupingBy { it.from.groupId!! to it.to.groupId!! }.eachCount().entries
      .sortedByDescending { it.value }
    for ((edge, _) in candidates) {
      if (edge.first !in continuations && edge.second !in continuations.values) continuations[edge.first] = edge.second
    }
  }
  val result = ArrayList<FluidToolbarElementDiff>()
  fun content(change: FluidToolbarContentChange, a: FluidToolbarElement?, b: FluidToolbarElement?): FluidToolbarContentChange = when {
    motion == FluidToolbarMotion.Identity || a?.item?.transition == FluidToolbarTransition.Identity || b?.item?.transition == FluidToolbarTransition.Identity -> FluidToolbarContentChange.Identity
    change == FluidToolbarContentChange.None -> change
    motion == FluidToolbarMotion.Reduced -> FluidToolbarContentChange.Crossfade
    else -> change
  }
  fun unmatched(element: FluidToolbarElement, born: Boolean, forceLens: Boolean = false) {
    val state = if (born) from else to
    val ownState = if (born) to else from
    val groupDiff = groups.firstOrNull { g -> (if (born) g.to else g.from).any { it.id == element.groupId } }
    val inside = groupDiff != null && groupDiff.from.isNotEmpty() && groupDiff.to.isNotEmpty()
    val sameGlass = if (born) groupDiff?.from else groupDiff?.to
    val explicit = element.item.bornFrom?.let { state.element(it) }?.takeIf { !it.inOverflow && it.side == element.side }
    val neighbours = state.elements.filter { !it.inOverflow && it.side == element.side && it.item.id != element.item.id }
    val nearby = neighbours.filter { it.groupId in sameGlass.orEmpty().map { group -> group.id } }
      .ifEmpty { neighbours }.minByOrNull { abs(it.centerDp - element.centerDp) }
    val shapeAllowed = groupDiff?.animateShape == true
    // F6B.11: nel vetro che cambia nello stesso posto il contenuto esce ed entra dentro lo stesso vetro (R7), senza lente:
    // il vicino è chi prende (o lascia) il suo posto.
    val inPlace = groupDiff?.inPlace == true && !forceLens
    val forced = !inPlace && (forceLens || element.item.transition != FluidToolbarTransition.Automatic || element.item.isExit ||
      !element.item.sharedBackground || (!inside && !shapeAllowed)) ||
      state.elements.any { it.item.matchId != null && it.item.matchId == element.item.matchId && it.side != element.side }
    val neighbour = when {
      forced -> null
      inPlace -> neighbours.filter { it.groupId in sameGlass.orEmpty().map { group -> group.id } }
        .minByOrNull { abs(it.centerDp - element.centerDp) }
      else -> explicit ?: nearby
    }
    val change = when {
      element.inOverflow -> FluidToolbarElementChange.InOverflow
      motion == FluidToolbarMotion.Identity || element.item.transition == FluidToolbarTransition.Identity -> FluidToolbarElementChange.Identity
      neighbour != null -> if (born) FluidToolbarElementChange.BornFromNeighbour else FluidToolbarElementChange.MergeIntoNeighbour
      else -> if (born) FluidToolbarElementChange.Materialize else FluidToolbarElementChange.Dematerialize
    }
    val a = if (born) null else element
    val b = if (born) element else null
    result += FluidToolbarElementDiff(a, b, change,
      content(if (element.inOverflow) FluidToolbarContentChange.None else if (born) FluidToolbarContentChange.BlurAppear else FluidToolbarContentChange.BlurDisappear, a, b),
      neighbourId = neighbour?.item?.id, insideGroup = inside && ownState.groups.any { it.id == element.groupId })
  }
  for (pair in pairs) {
    val a = pair.from
    val b = pair.to
    val graph = groups.firstOrNull { it.from.any { group -> group.id == a.groupId } && it.to.any { group -> group.id == b.groupId } }
    val crossing = pairs.any { other -> other !== pair && !a.inOverflow && !b.inOverflow && !other.from.inOverflow && !other.to.inOverflow &&
      a.side == other.from.side && b.side == other.to.side &&
      (a.centerDp - other.from.centerDp) * (b.centerDp - other.to.centerDp) < 0f }
    val transfer = graph?.change == FluidToolbarGroupChange.Reconfigured && continuations[a.groupId] != b.groupId
    // La larghezza può cambiare molto (ricerca/testo) restando ancorata allo stesso bordo: non è un viaggio lungo.
    // M-147 (Pampa Mail, R37): e il bordo si misura nella barra di ogni stato. Una barra che cambia larghezza in un passo
    // (la lista accanto alla mail, col movimento ridotto o con un fotogramma lungo) sposta di centinaia di dp un elemento
    // fissato in fondo, che resta allo stesso posto rispetto al suo bordo: misurato dall'inizio della barra era «troppo
    // lontano», usciva e rinasceva per lente, e per un fotogramma l'avatar di Mail mancava e il suo vetro vuoto restava al
    // posto di prima (sopra la «‹» della mail, o fra il campo e l'avatar).
    fun anchor(element: FluidToolbarElement, state: FluidToolbarResolved): Float = when (element.side) {
      FluidToolbarSide.Leading -> element.leftDp
      FluidToolbarSide.Center -> element.centerDp - state.widthDp / 2f
      FluidToolbarSide.Trailing -> state.widthDp - (element.leftDp + element.widthDp)
    }
    val tooFar = !a.inOverflow && !b.inOverflow && abs(anchor(a, from) - anchor(b, to)) > from.metrics.buttonWidthDp * 1.5f
    if (!a.inOverflow && !b.inOverflow && (crossing || transfer || tooFar ||
        a.item.transition == FluidToolbarTransition.Materialize || b.item.transition == FluidToolbarTransition.Materialize)) {
      unmatched(a, born = false, forceLens = true)
      unmatched(b, born = true, forceLens = true)
      continue
    }
    val identity = motion == FluidToolbarMotion.Identity || a.item.transition == FluidToolbarTransition.Identity || b.item.transition == FluidToolbarTransition.Identity
    val change = when {
      identity -> FluidToolbarElementChange.Identity
      a.inOverflow && b.inOverflow -> FluidToolbarElementChange.InOverflow
      a.inOverflow -> FluidToolbarElementChange.OutOfOverflow
      b.inOverflow -> FluidToolbarElementChange.IntoOverflow
      else -> FluidToolbarElementChange.Matched
    }
    val changed = a.item.content != b.item.content || a.item.tintArgb != b.item.tintArgb || a.item.selected != b.item.selected ||
      a.item.isPrimary != b.item.isPrimary
    result += FluidToolbarElementDiff(a, b, change, content(when {
      a.inOverflow && b.inOverflow -> FluidToolbarContentChange.None
      a.inOverflow -> FluidToolbarContentChange.BlurAppear
      b.inOverflow -> FluidToolbarContentChange.BlurDisappear
      changed -> FluidToolbarContentChange.BlurReplace
      else -> FluidToolbarContentChange.None
    }, a, b), pair.by, when (change) {
      FluidToolbarElementChange.IntoOverflow -> to.overflowElement?.item?.id
      FluidToolbarElementChange.OutOfOverflow -> from.overflowElement?.item?.id
      else -> null
    })
  }
  from.elements.filter { a -> pairs.none { it.from == a } }.forEach { unmatched(it, born = false) }
  to.elements.filter { b -> pairs.none { it.to == b } }.forEach { unmatched(it, born = true) }
  val titles = ArrayList<FluidToolbarTitleDiff>()
  fun title(kind: FluidToolbarTitleKind, old: String?, new: String?) {
    if (old != new) titles += FluidToolbarTitleDiff(kind, when {
      kind == FluidToolbarTitleKind.Large -> FluidToolbarTitleChange.PageContent
      old == null -> FluidToolbarTitleChange.BlurAppear
      new == null -> FluidToolbarTitleChange.BlurDisappear
      else -> FluidToolbarTitleChange.BlurReplace
    }, old, new)
  }
  title(FluidToolbarTitleKind.Inline, from.titles.inline, to.titles.inline)
  title(FluidToolbarTitleKind.Large, from.titles.large, to.titles.large)
  title(FluidToolbarTitleKind.Subtitle, from.titles.subtitle, to.titles.subtitle)
  val presentations = ArrayList<FluidToolbarPresentationDiff>()
  if (from.presentation != to.presentation) {
    fun presentation(state: FluidToolbarResolved, opening: Boolean) {
      val request = state.presentation ?: return
      val group = state.element(request.sourceId)?.groupId ?: return
      presentations += FluidToolbarPresentationDiff(request, group, opening)
    }
    presentation(from, false)
    presentation(to, true)
  }
  return FluidToolbarDiff(result, groups, titles, presentations, true, motion)
}
