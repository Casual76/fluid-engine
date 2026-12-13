package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMarkDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMode
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.GlassContentCurves
import dev.antigravity.fluidengine.ui.fluid.GlassContentDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassContentRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassContentBlurRadiusPx
import dev.antigravity.fluidengine.ui.fluid.glassContentSigmaPx
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Drafts
import dev.antigravity.fluidengine.ui.fluid.icons.DriveFileMove
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailUnread
import dev.antigravity.fluidengine.ui.fluid.icons.PhotoAlbum
import dev.antigravity.fluidengine.ui.fluid.icons.VisibilityOff
import kotlin.math.max
import kotlin.math.roundToInt
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

// ================================================================================================================
// La barra delle azioni di selezione (piano «iOS in Android», F6B.1)
//
// La pagina scrive lo stato con un `if`, come per ogni altra barra dichiarata: «sfoglia» con il tasto «Seleziona»,
// «seleziona» con `selection { }`. La barra fa il resto con il suo modello: «Seleziona» e «Fine» sono lo stesso tasto
// (lo stesso `id`, lo stesso vetro che cambia larghezza e scambia la scritta sfocandola), il conteggio prende il posto
// del titolo agganciato, «Seleziona tutto» nasce a sinistra al posto dell'indietro, le azioni scendono nella barra in
// basso (o restano in alto). È `EditMode` + `List(selection:)` + `ToolbarItemGroup(placement: .bottomBar)` di SwiftUI.
// ================================================================================================================

/**
 * Dove stanno le azioni di una selezione dichiarata con [selection].
 *
 * Non è un `enum` di proposito (regola 3.11 del piano): le posizioni nuove si aggiungono come valori nuovi di questa
 * classe senza rompere i `when` delle app.
 *
 * - [ReplacingTabBar]: in basso, **al posto della tab bar**. La schermata pubblica la sua barra in basso alla shell con il
 *   segno «sostituisce la tab bar» ([dev.antigravity.fluidengine.ui.fluid.FluidChromeController]); finché la tab bar
 *   non la prende (F6B.2) e dove una tab bar non c'è (una pagina senza schede, il pannello della lista su un tablet con
 *   la barra laterale) la disegna la schermata, nella sua barra in basso. È il caso di Mail, Note e File.
 * - [AboveTabBar]: in basso, sopra la tab bar, che resta.
 * - [Top]: nella barra in alto, accanto a «Fine»: per le pagine senza una barra in basso. Le azioni vanno in «Altro» quando
 *   i tre gruppi sono pieni; «Seleziona tutto» resta a sinistra finché c'è posto (scelta di Alessio, 22 novembre 2026).
 * - [Floating]: in basso, una capsula che galleggia sul contenuto e sopra la tab bar, che resta; la pagina non le
 *   riserva spazio in fondo alla lista (la griglia di Gallery le passa sotto).
 */
@JvmInline
value class FluidSelectionBarPlacement private constructor(private val value: Int) {

  /** Le azioni stanno nella barra in basso (tutte le posizioni tranne [Top]). */
  internal val atBottom: Boolean get() = value != TopValue

  /** La barra in basso chiede di prendere il posto della tab bar. */
  internal val replacesTabBar: Boolean get() = value == ReplacingValue

  /** La lista lascia in fondo lo spazio della barra delle azioni. */
  internal val reservesSpace: Boolean get() = value != FloatingValue

  override fun toString(): String = when (value) {
    ReplacingValue -> "ReplacingTabBar"
    AboveValue -> "AboveTabBar"
    TopValue -> "Top"
    else -> "Floating"
  }

  companion object {
    private const val ReplacingValue = 0
    private const val AboveValue = 1
    private const val TopValue = 2
    private const val FloatingValue = 3

    /** In basso, al posto della tab bar (la posizione di serie). */
    val ReplacingTabBar: FluidSelectionBarPlacement = FluidSelectionBarPlacement(ReplacingValue)

    /** In basso, sopra la tab bar. */
    val AboveTabBar: FluidSelectionBarPlacement = FluidSelectionBarPlacement(AboveValue)

    /** Nella barra in alto. */
    val Top: FluidSelectionBarPlacement = FluidSelectionBarPlacement(TopValue)

    /** In basso, in una capsula che galleggia sul contenuto. */
    val Floating: FluidSelectionBarPlacement = FluidSelectionBarPlacement(FloatingValue)
  }
}

/**
 * Le identità che la selezione dà ai suoi tasti. Contano fra due stati della barra: **lo stesso id è lo stesso vetro**.
 * «Seleziona» ([selectButton]) e «Fine» hanno di serie [Toggle], così il vetro che diceva «Seleziona» si stringe e dice
 * «Fine» (lo scambio sfocato di R7 dentro un vetro che cambia larghezza, R4 B2) invece di sparire e rinascere.
 */
object FluidSelectionToolbarIds {
  /** «Seleziona» e «Fine»: lo stesso tasto che cambia scritta. */
  val Toggle: Any = FluidToolbarRoleId("selection")

  /** «Seleziona tutto» e «Deseleziona tutto». */
  val SelectAll: Any = FluidToolbarRoleId("selection-all")

  /** Il conteggio al centro della barra, al posto del titolo agganciato. */
  val Count: Any = FluidToolbarRoleId("selection-count")

  /** Il gruppo delle azioni. */
  val Actions: Any = FluidToolbarRoleId("selection-actions")
}

/**
 * Le parole della selezione. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese;
 * `FluidSelectionLabels()` resta l'italiano, [english] l'inglese. Un'app in un'altra lingua, o che vuole «3 note» invece
 * di «3 selezionati», passa le sue.
 *
 * @property count il titolo con N elementi scelti (N ≥ 1).
 * @property none il titolo a zero: la selezione è aperta ma niente è scelto ancora.
 * @property all il titolo di «tutto» quando il numero non si conosce (una lista paginata senza `count`).
 * @property allBut il titolo di «tutto tranne N» quando il numero non si conosce.
 */
@Immutable
data class FluidSelectionLabels(
  val select: String = "Seleziona",
  val done: String = "Fine",
  val selectAll: String = "Seleziona tutto",
  val deselectAll: String = "Deseleziona tutto",
  val none: String = "0 selezionati",
  val count: (Int) -> String = { if (it == 1) "1 selezionato" else "$it selezionati" },
  val all: String = "Tutti selezionati",
  val allBut: (Int) -> String = { "Tutti tranne $it" },
  /**
   * F8.110 (M-117) · La forma **corta** del conteggio: solo il numero. La barra la prende da sé quando la forma intera non
   * ci sta (testo grande, telefono stretto), prima di mandare il conteggio in «Altro»; TalkBack continua a leggere quella
   * intera ([count]). Un'app con un'altra parola per il conteggio («3 note») può dare la sua forma corta; di serie il numero.
   */
  val countShort: (Int) -> String = { it.toString() },
  /** La forma corta di [all] («Tutti selezionati»), per lo stesso motivo di [countShort]. */
  val allShort: String = "Tutti",
  /** La forma corta di [allBut] («Tutti tranne 3»), per lo stesso motivo di [countShort]. */
  val allButShort: (Int) -> String = { "Tutti −$it" },
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidSelectionLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidSelectionLabels()` in italiano, [english] in inglese. Di serie la barra usa quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidSelectionLabels = ByLanguage.of(language)

    /** Le parole inglesi della barra, comprese le selezioni di cui non si conosce il totale. */
    fun english(): FluidSelectionLabels = FluidSelectionLabels(
      select = "Select",
      done = "Done",
      selectAll = "Select all",
      deselectAll = "Deselect all",
      none = "0 selected",
      count = { "$it selected" },
      all = "All selected",
      allBut = { "All except $it" },
      allShort = "All",
      allButShort = { "All −$it" },
    )
  }
}

/**
 * Il tasto che apre la selezione: una scritta, di serie «Seleziona». Ha di serie lo stesso id di «Fine»
 * ([FluidSelectionToolbarIds.Toggle]): quando la pagina passa a [selection] è lo stesso vetro che cambia scritta.
 */
fun FluidToolbarScope.selectButton(
  onClick: () -> Unit,
  label: String = FluidSelectionDefaultLabels.select,
  id: Any = FluidSelectionToolbarIds.Toggle,
  placement: FluidToolbarPlacement = FluidToolbarPlacement.Automatic,
  enabled: Boolean = true,
) {
  text(id, label, onClick, placement = placement, enabled = enabled)
}

/**
 * La barra in selezione, in una riga (F6B.1). Si scrive al posto della barra di «sfoglia», con un `if`:
 *
 * ```
 * FluidScreen(title = "Posta in arrivo", toolbar = {
 *   if (selecting) {
 *     selection(state, count = state.countIn(total), onSelectAll = { state.selectAll(snapshot) },
 *       onDone = { selecting = false },
 *       actions = FluidSelectionActions.mail(onMove = move, onArchive = archive, onDelete = delete))
 *   } else {
 *     selectButton(onClick = { selecting = true })
 *   }
 * }) { … }
 * ```
 *
 * Che cosa dichiara:
 * - **il conteggio** al centro della barra, al posto del titolo agganciato («3 selezionati», [FluidSelectionLabels]):
 *   quando cambia, la scritta si scambia sfocandosi. Per TalkBack è un'area viva: ogni cambio si annuncia. **Se la forma
 *   intera non ci sta** (testo grande, telefono stretto) la barra la **accorcia da sé al solo numero**
 *   ([FluidSelectionLabels.countShort]) prima di mandarlo in «Altro» (F8.110, M-117): l'app non deve più dare una forma
 *   corta secondo la scala del testo, e TalkBack continua a leggere la frase intera;
 * - **«Seleziona tutto»** a sinistra, se c'è [onSelectAll]: **la scritta «Seleziona tutto» quando c'è posto**, il tondo
 *   col segno della selezione (il cerchio spuntato delle righe) quando non ce n'è (F8.110, M-120). Con tutto scelto
 *   (`AllExcept` senza esclusioni) si accende e diventa **«Deseleziona tutto»** (svuota la selezione e la lascia aperta).
 *   La scritta si prende solo se non costa niente: nessun tasto in più in «Altro», nessun conteggio accorciato; su un
 *   telefono stretto o con il testo grande resta il tondo (la barra ha tre gruppi e centra il conteggio, R5 B11). Le
 *   parole sono comunque il suo nome per TalkBack e la sua voce nel menu. Su una lista paginata «Seleziona tutto» resta
 *   la forma `AllExcept` dello stato ([FluidSelectionState.selectAll]): l'engine non conta e non carica righe;
 * - **«Fine»** a destra, che esce dalla selezione: svuota [state] e chiama [onDone];
 * - **le azioni** ([actions]: tasti, gruppi, spaziatori, priorità e trabocco della barra; i preset in
 *   [FluidSelectionActions]) nella posizione [placement]. Le azioni dei preset si spengono da sole a zero elementi
 *   ([selectionHasItems]);
 * - **il back della selezione**: con una selezione dichiarata il back (il tasto, il gesto del sistema, il dito dal
 *   bordo) esce dalla selezione e non dalla pagina, come «Fine». Niente cambia finché il gesto indietro non è
 *   confermato (D1): un gesto annullato lascia la selezione com'era. Il tasto indietro della pagina non c'è: a sinistra
 *   sta «Seleziona tutto».
 *
 * Una selezione sola per barra. Le azioni in basso non possono contenere un'azione principale (`primary`, `confirm`):
 * il modello ne vuole una sola, e la barra la riserva alle pagine. Un'azione con `role = FluidButtonRole.Destructive`
 * dentro una selezione in basso passa `placement = FluidToolbarPlacement.BottomBar`: il ruolo distruttivo, da solo, la
 * metterebbe in alto (è il posto di `DestructiveAction`). I preset lo fanno già.
 *
 * Funziona in `FluidScreen(toolbar = …)` (anche dentro un host di pagine) e in `FluidPageChrome(toolbar = …)`.
 *
 * @param state lo stato della selezione: «Fine», il back e «Deseleziona tutto» lo svuotano.
 * @param count quante righe sono scelte, se l'app lo sa ([FluidSelectionState.countIn] col totale della query). Null:
 *   lo conta lo stato quando può (forma esplicita), altrimenti il titolo dice «Tutti selezionati».
 * @param onSelectAll «Seleziona tutto»; null, il tasto non c'è.
 * @param onDone l'uscita dalla selezione (dopo che [state] è stato svuotato): la pagina torna a «sfoglia».
 * @param placement dove stanno le azioni ([FluidSelectionBarPlacement]).
 * @param labels le parole.
 * @param doneId l'identità di «Fine»: di serie quella di [selectButton].
 * @param captions F8.110 (M-119): le azioni dei preset di [FluidSelectionActions] in una barra in basso hanno la **scritta
 *   sotto l'icona quando c'è posto** (capsula alta 62 dp, la stessa larghezza per tutte); false le toglie e la capsula è
 *   fatta di sole icone, alta 48 dp. Senza posto (testo grande oltre ~1,5, barra stretta) restano le icone da sole.
 */
fun FluidToolbarScope.selection(
  state: FluidSelectionState<*>,
  count: Int?,
  onSelectAll: (() -> Unit)?,
  onDone: () -> Unit,
  placement: FluidSelectionBarPlacement = FluidSelectionBarPlacement.ReplacingTabBar,
  labels: FluidSelectionLabels = FluidSelectionDefaultLabels,
  doneId: Any = FluidSelectionToolbarIds.Toggle,
  captions: Boolean = true,
  actions: FluidToolbarScope.() -> Unit,
) {
  require(entries.none { it.selectionCarrier() != null }) { "una sola selezione per barra" }
  val shown = fluidSelectionCount(state.mode, count)
  val allSelected = fluidSelectionAllSelected(state.mode)
  val title = fluidSelectionTitle(state.mode, count, labels)
  val exit: () -> Unit = {
    state.clear()
    onDone()
  }
  val declaration = FluidSelectionDeclaration(placement, title, shown, allSelected, exit, captions)
  // Il portatore: un gruppo vuoto, inerte per il modello (niente vetri, niente spazio, niente tasti), che fa viaggiare
  // la selezione con la dichiarazione fino alla schermata, all'host delle pagine e alla shell.
  entries += FluidToolbarGroupEntry(
    id = FluidSelectionCarrier(declaration),
    placement = FluidToolbarPlacement.Automatic,
    priority = FluidToolbarPriority.Automatic,
    overflow = false,
    sharedBackground = true,
    children = emptyList(),
  )
  if (onSelectAll != null) {
    // Un tondo quando non c'è posto, la scritta quando c'è (F8.110, M-120): la barra ha tre gruppi e centra il conteggio
    // (R5 B11), e «Seleziona tutto» scritto per esteso lo spingerebbe in «Altro» su un telefono stretto: la scritta si
    // prende solo se non costa niente ([FluidToolbarItem.richer]). Il tondo è il segno delle righe (il cerchio spuntato),
    // non l'elenco spuntato che nessuno riconosceva. Con tutto scelto lo stesso tasto è acceso (la pellicola della
    // selezione) e dice «Deseleziona tutto». Le parole restano il suo nome e la voce del menu se ci finisce.
    // Sta dove stava l'indietro e conta come lui nel tetto dei tre gruppi ([holdsNavigationSlot]).
    val selectAllLabel = if (allSelected) labels.deselectAll else labels.selectAll
    entries += FluidToolbarButtonEntry(
      id = FluidSelectionToolbarIds.SelectAll,
      role = FluidToolbarRole.Action,
      placement = FluidToolbarPlacement.Leading,
      priority = FluidToolbarPriority.High,
      icon = FluidIcons.CheckCircle,
      label = selectAllLabel,
      onClick = if (allSelected) ({ state.clear() }) else onSelectAll,
      selected = allSelected,
      richText = selectAllLabel,
    )
  }
  val previous = CurrentSelection.get()
  CurrentSelection.set(declaration)
  try {
    group(
      id = FluidSelectionToolbarIds.Actions,
      placement = if (placement.atBottom) FluidToolbarPlacement.BottomBar else FluidToolbarPlacement.Automatic,
      content = actions,
    )
  } finally {
    CurrentSelection.set(previous)
  }
  // Il conteggio al centro, senza vetro: prende il posto del titolo agganciato (il titolo cede il posto a ciò che sta al
  // centro). Il nome per TalkBack lo dà l'area viva della schermata, non questa faccia: due letture sarebbero una di troppo.
  // Dopo le azioni e prima di «Fine» di proposito: quando il posto non basta la barra fa uscire prima le azioni, poi il
  // conteggio, e «Fine» per ultimo (a parità di priorità, fra centro e destra esce prima chi viene prima; a sinistra il
  // più interno). «Seleziona tutto» esce solo se nemmeno lui ci sta (F6B.12). Come in iOS, i tasti contano più del titolo.
  entries += FluidToolbarButtonEntry(
    id = FluidSelectionToolbarIds.Count,
    role = FluidToolbarRole.Text,
    placement = FluidToolbarPlacement.Principal,
    priority = FluidToolbarPriority.High,
    text = title,
    label = null,
    onClick = null,
    sharedBackground = false,
    // F8.110 (M-117): la forma corta, il solo numero, che la barra prende prima di mandare il conteggio in «Altro».
    shortText = fluidSelectionShortTitle(state.mode, count, labels).takeIf { it != title },
  )
  text(id = doneId, text = labels.done, onClick = exit, priority = FluidToolbarPriority.High)
}

/**
 * Se c'è almeno un elemento scelto nella selezione che si sta dichiarando: vero fuori da [selection]. Le azioni dei
 * preset lo leggono per spegnersi a zero; un'azione su misura fa lo stesso con `enabled = selectionHasItems`.
 */
val FluidToolbarScope.selectionHasItems: Boolean
  get() = CurrentSelection.get()?.hasItems ?: true

/**
 * Le parole delle azioni dei preset. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti
 * inglese; `FluidSelectionActionLabels()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidSelectionActionLabels(
  val share: String = "Condividi",
  val delete: String = "Elimina",
  val move: String = "Sposta",
  val archive: String = "Archivia",
  val markRead: String = "Segna come letti",
  val favorite: String = "Preferiti",
  val addToAlbum: String = "Aggiungi all'album",
  val hide: String = "Nascondi",
  val duplicate: String = "Duplica",
  val compress: String = "Comprimi",
  /** F8.110 (M-118) · Il nome dell'azione di Mail quando tutto ciò che è scelto è già letto: porta a «non letti». */
  val markUnread: String = "Segna come non letti",
  /** F8.110 (M-119) · Le scritte brevi sotto le icone della capsula, dove la frase intera non ci sta: una parola. */
  val markReadShort: String = "Letti",
  val markUnreadShort: String = "Non letti",
  val addToAlbumShort: String = "Album",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidSelectionActionLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidSelectionActionLabels()` in italiano, [english] in inglese. Di serie i preset usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidSelectionActionLabels = ByLanguage.of(language)

    /** Le stesse in inglese, come le barre di Mail, Foto e File. */
    fun english(): FluidSelectionActionLabels = FluidSelectionActionLabels(
      share = "Share",
      delete = "Delete",
      move = "Move",
      archive = "Archive",
      markRead = "Mark as read",
      favorite = "Favorite",
      addToAlbum = "Add to album",
      hide = "Hide",
      duplicate = "Duplicate",
      compress = "Compress",
      markUnread = "Mark as unread",
      markReadShort = "Read",
      markUnreadShort = "Unread",
      addToAlbumShort = "Album",
    )
  }
}

/**
 * I preset delle azioni di selezione (F6B.1): funzioni che ricevono le callback e scrivono azioni, priorità e trabocco
 * per [selection]. Un'azione con la callback null non c'è. Si spengono da sole a zero elementi scelti.
 *
 * **In basso** le azioni si dividono ai due estremi della barra con uno spazio flessibile, in tre gruppi al più, «Altro»
 * compreso (il tetto della barra, R5 B11): quando il posto non basta escono prima le azioni a priorità bassa. **In alto**
 * ([FluidSelectionBarPlacement.Top]) la barra ha già il conteggio e «Fine», e ancora tre gruppi in tutto: le azioni
 * prendono il gruppo che resta, accanto a «Fine», quando ci stanno, se no finiscono in «Altro» e restano raggiungibili da
 * lì e da TalkBack. «Seleziona tutto» non conta nei tre gruppi (sta al posto dell'indietro) e resta in barra finché c'è
 * posto.
 *
 * Nessuna azione dei preset ha priorità alta: in alto i posti della selezione («Seleziona tutto», il conteggio, «Fine»)
 * restano finché c'è un'azione da far uscire.
 *
 * Le icone e l'ordine vengono dalle barre di selezione di iOS 26 (Mail: segna, sposta, archivia, elimina; Foto:
 * condividi, preferiti, album, elimina; File: condividi, duplica, sposta, elimina, con «Altro»), viste nei fermi della
 * ricerca F6B.0 (`artifacts/liquid-glass/sessioni/f6b-0/ricerca-f6b.md`, §1): fiducia alta sull'anatomia; i gruppi e le
 * priorità sono una scelta dell'engine.
 */
object FluidSelectionActions {

  /**
   * Mail: «Segna come letti» a sinistra; «Sposta» e «Archivia» insieme; «Elimina» col suo vetro, a destra.
   *
   * F8.110 (M-118) · Il tasto di «letta / non letta» ha **l'icona dello stato verso cui porta**: la busta aperta per
   * «Segna come letti», la busta chiusa col pallino per «Segna come non letti». Con una selezione mista (qualcuna letta e
   * qualcuna no) **vince «letti»**: l'azione che serve ancora a qualcuna, come il menu «Segna» di Mail su iOS (che offre
   * «Segna come letta» finché c'è almeno una non letta; non verificato qui, vedi `ricerca-f6b.md`). [selectionAllRead] è
   * vero solo quando **tutte** le scelte sono già lette: allora il tasto diventa «Segna come non letti» (stessa identità
   * `"mark"`, quindi lo stesso vetro, e la callback [onMarkRead] la stessa che l'app già dà: decide lei cosa farne).
   *
   * @param selectionAllRead tutte le email scelte sono già lette: il tasto porta a «non letti».
   */
  fun mail(
    onDelete: () -> Unit,
    onArchive: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
    onMarkRead: (() -> Unit)? = null,
    labels: FluidSelectionActionLabels = FluidSelectionActionLabels.of(FluidLanguage.current),
    selectionAllRead: Boolean = false,
  ): FluidToolbarScope.() -> Unit = {
    val enabled = selectionHasItems
    val at = selectionActionPlacement()
    val bottom = at == FluidToolbarPlacement.BottomBar
    onMarkRead?.let {
      button("mark", if (selectionAllRead) FluidIcons.MarkEmailUnread else FluidIcons.Drafts,
        if (selectionAllRead) labels.markUnread else labels.markRead, it, placement = at,
        priority = FluidToolbarPriority.Low, enabled = enabled,
        caption = captionOf(if (selectionAllRead) labels.markUnreadShort else labels.markReadShort))
      if (bottom) flexibleSpacer()
    }
    onMove?.let { button("move", FluidIcons.DriveFileMove, labels.move, it, placement = at, enabled = enabled, caption = captionOf(labels.move)) }
    onArchive?.let { button("archive", FluidIcons.Archive, labels.archive, it, placement = at, enabled = enabled, caption = captionOf(labels.archive)) }
    if (bottom && (onMove != null || onArchive != null)) spacer()
    button("delete", FluidIcons.Delete, labels.delete, onDelete, placement = at, role = FluidButtonRole.Destructive,
      enabled = enabled, caption = captionOf(labels.delete))
  }

  /**
   * Gallery (Foto): «Condividi» a sinistra; «Preferiti», «Aggiungi all'album» ed «Elimina» insieme a destra;
   * «Nascondi» e «Duplica» sempre in «Altro».
   */
  fun gallery(
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onFavorite: (() -> Unit)? = null,
    onAddToAlbum: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    labels: FluidSelectionActionLabels = FluidSelectionActionLabels.of(FluidLanguage.current),
  ): FluidToolbarScope.() -> Unit = {
    val enabled = selectionHasItems
    val at = selectionActionPlacement()
    button("share", FluidIcons.IosShare, labels.share, onShare, placement = at, enabled = enabled, caption = captionOf(labels.share))
    if (at == FluidToolbarPlacement.BottomBar) flexibleSpacer()
    onFavorite?.let {
      button("favorite", FluidIcons.Favorite, labels.favorite, it, placement = at, enabled = enabled,
        caption = captionOf(labels.favorite))
    }
    onAddToAlbum?.let {
      button("album", FluidIcons.PhotoAlbum, labels.addToAlbum, it, placement = at,
        priority = FluidToolbarPriority.Low, enabled = enabled, caption = captionOf(labels.addToAlbumShort))
    }
    button("delete", FluidIcons.Delete, labels.delete, onDelete, placement = at, role = FluidButtonRole.Destructive,
      enabled = enabled, caption = captionOf(labels.delete))
    if (onHide != null || onDuplicate != null) overflow {
      onHide?.let { button("hide", FluidIcons.VisibilityOff, labels.hide, it, placement = at, enabled = enabled) }
      onDuplicate?.let { button("duplicate", FluidIcons.ContentCopy, labels.duplicate, it, placement = at, enabled = enabled) }
    }
  }

  /** File: «Condividi» e «Duplica» a sinistra; «Sposta» ed «Elimina» a destra; «Comprimi» sempre in «Altro». */
  fun files(
    onShare: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: (() -> Unit)? = null,
    onCompress: (() -> Unit)? = null,
    labels: FluidSelectionActionLabels = FluidSelectionActionLabels.of(FluidLanguage.current),
  ): FluidToolbarScope.() -> Unit = {
    val enabled = selectionHasItems
    val at = selectionActionPlacement()
    button("share", FluidIcons.IosShare, labels.share, onShare, placement = at, enabled = enabled, caption = captionOf(labels.share))
    onDuplicate?.let {
      button("duplicate", FluidIcons.ContentCopy, labels.duplicate, it, placement = at,
        priority = FluidToolbarPriority.Low, enabled = enabled, caption = captionOf(labels.duplicate))
    }
    if (at == FluidToolbarPlacement.BottomBar) flexibleSpacer()
    button("move", FluidIcons.DriveFileMove, labels.move, onMove, placement = at, enabled = enabled, caption = captionOf(labels.move))
    button("delete", FluidIcons.Delete, labels.delete, onDelete, placement = at, role = FluidButtonRole.Destructive,
      enabled = enabled, caption = captionOf(labels.delete))
    onCompress?.let { compress ->
      overflow { button("compress", FluidIcons.FolderZip, labels.compress, compress, placement = at, enabled = enabled) }
    }
  }

  /** Solo «Elimina», a destra (una lista di cronologia, di bozze). */
  fun deleteOnly(
    onDelete: () -> Unit,
    label: String = FluidSelectionActionLabels.of(FluidLanguage.current).delete,
  ): FluidToolbarScope.() -> Unit = {
    button("delete", FluidIcons.Delete, label, onDelete, placement = selectionActionPlacement(),
      role = FluidButtonRole.Destructive, enabled = selectionHasItems, caption = captionOf(label))
  }
}

/**
 * Le parole di serie, una volta sola per lingua. F8.53 · Quelle della lingua del telefono ([FluidLanguage.current]): la
 * barra si dichiara fuori dalla composizione, quindi non legge `LocalFluidLanguage`.
 */
internal val FluidSelectionDefaultLabels: FluidSelectionLabels get() = FluidSelectionLabels.of(FluidLanguage.current)

/**
 * Il tasto occupa il posto dell'indietro e non conta nel tetto dei tre gruppi della barra (R5 B11: «indietro più tre
 * vetri»): le uscite (indietro, Chiudi) e, in selezione, «Seleziona tutto», che prende il posto dell'indietro (F6B.1).
 *
 * Scelta di Alessio del 22 novembre 2026, sulle riprese di F6B.12: con le azioni in alto «Seleziona tutto» resta un tasto
 * visibile quando la barra ha posto (tablet, telefono largo) e va in «Altro» solo se lo spazio non basta. Prima contava
 * come un gruppo e, con conteggio, «Fine» e «Altro», usciva anche su un tablet. Il tetto per gli altri tasti non cambia.
 * Quando la larghezza non basta il trabocco toglie ancora per primo «Seleziona tutto», ma se toglierlo non libera posto
 * (sta sul lato corto, e a non starci è il conteggio al centro) il tasto torna in barra: esce solo il conteggio.
 */
internal val FluidToolbarItem.holdsNavigationSlot: Boolean
  get() = isExit || id == FluidSelectionToolbarIds.SelectAll

/**
 * La posizione esplicita di un'azione dei preset: la barra in basso per le selezioni in basso (un ruolo distruttivo,
 * da solo, la metterebbe in alto), quella del gruppo in alto.
 */
private fun selectionActionPlacement(): FluidToolbarPlacement =
  if (CurrentSelection.get()?.placement?.atBottom == false) FluidToolbarPlacement.Automatic else FluidToolbarPlacement.BottomBar

/**
 * F8.110 (M-119) · La scritta sotto l'icona di un'azione dei preset: la [text] quando la selezione sta in basso e le
 * scritte non sono spente ([selection] `captions = false`), altrimenti null (l'icona resta da sola, come prima).
 */
private fun captionOf(text: String): String? =
  text.takeIf { CurrentSelection.get()?.let { it.captions && it.placement.atBottom } == true }

/**
 * La selezione che si sta dichiarando, per i preset e per [selectionHasItems]. Le azioni girano dentro [selection], in
 * modo sincrono: un `ThreadLocal` perché due composizioni su due thread non si leggano a vicenda.
 */
private val CurrentSelection = ThreadLocal<FluidSelectionDeclaration?>()

/**
 * Ciò che la barra sa di una selezione dichiarata: dove stanno le azioni, il titolo, il numero, se è scelto tutto e
 * come si esce. Viaggia con la [FluidToolbarDeclaration] ([selection]).
 */
@Stable
internal class FluidSelectionDeclaration(
  val placement: FluidSelectionBarPlacement,
  /** Il titolo che la barra mostra al centro e che TalkBack annuncia. */
  val title: String,
  /** Il numero scelto, se si conosce. */
  val count: Int?,
  val allSelected: Boolean,
  /** Svuota lo stato e chiama `onDone`: «Fine» e il back. */
  val exit: () -> Unit,
  /** F8.110 (M-119): i preset danno la scritta sotto l'icona delle azioni in basso. */
  val captions: Boolean = true,
) {
  /** C'è almeno un elemento scelto, o non si sa (tutto tranne qualcuno, senza il totale). */
  val hasItems: Boolean get() = count == null || count > 0
}

/**
 * La chiave del gruppo che porta la selezione. Uguale a ogni altra della sua classe: due composizioni della stessa
 * barra danno lo stesso modello anche se le callback dentro sono nuove, e il modello non vede la selezione cambiare
 * quando cambiano solo le callback.
 */
private class FluidSelectionCarrier(val selection: FluidSelectionDeclaration) {
  override fun equals(other: Any?): Boolean = other is FluidSelectionCarrier
  override fun hashCode(): Int = 0x5E1EC7
  override fun toString(): String = "fluid:selection"
}

private fun FluidToolbarEntry.selectionCarrier(): FluidSelectionCarrier? =
  (this as? FluidToolbarGroupEntry)?.id as? FluidSelectionCarrier

/** La selezione dichiarata in questa barra, o null. */
internal val FluidToolbarDeclaration.selection: FluidSelectionDeclaration?
  get() = entries.firstNotNullOfOrNull { it.selectionCarrier()?.selection }

/** La barra in basso di questa dichiarazione chiede il posto della tab bar. */
internal val FluidToolbarDeclaration.bottomReplacesTabBar: Boolean
  get() = hasBottomBar && selection?.placement?.replacesTabBar == true

/** La lista deve lasciare in fondo lo spazio della barra in basso di questa dichiarazione. */
internal val FluidToolbarDeclaration.bottomReservesSpace: Boolean
  get() = hasBottomBar && selection?.placement?.reservesSpace != false

/**
 * La barra di una schermata (`FluidScreen`, `FluidPageChrome`). Come [buildFluidToolbar], tranne una cosa: con una
 * [selection] dichiarata la barra **non** aggiunge l'indietro della schermata. In selezione il back esce dalla selezione
 * ([FluidSelectionBackEffect]) e a sinistra sta «Seleziona tutto»: un chevron che togliesse la pagina direbbe il
 * contrario del back. Senza selezione il risultato è quello di [buildFluidToolbar], voce per voce.
 */
internal fun buildFluidScreenToolbar(onBack: (() -> Unit)?, block: FluidToolbarScope.() -> Unit): FluidToolbarDeclaration {
  val declared = buildFluidToolbar(null, block)
  if (onBack == null || declared.selection != null) return declared
  return buildFluidToolbar(onBack) {
    entries += declared.entries
    titleMode = declared.titleMode
    subtitle = declared.subtitle
    search = declared.search
    overflowLabel = declared.overflowLabel
    keyboard = declared.keyboard
    // F6B.11: il titolo che diventa selettore.
    titleSelector = declared.titleSelector
    // R38 · P-82 (R-1): conserva sottotitolo in linea e icona opzionale anche quando `onBack != null`.
    inlineSubtitle = declared.inlineSubtitle
    titleIcon = declared.titleIcon
  }
}

/** Il numero scelto: quello dell'app, o quello che lo stato sa contare da solo (la forma esplicita). */
internal fun fluidSelectionCount(mode: FluidSelectionMode<*>, count: Int?): Int? = count?.coerceAtLeast(0) ?: when (mode) {
  is FluidSelectionMode.Explicit -> mode.keys.size
  is FluidSelectionMode.AllExcept -> null
}

/** È scelto tutto: «Seleziona tutto» senza esclusioni. L'engine non conosce il totale, quindi la forma esplicita no. */
internal fun fluidSelectionAllSelected(mode: FluidSelectionMode<*>): Boolean =
  mode is FluidSelectionMode.AllExcept && mode.excluded.isEmpty()

/** Il titolo della barra in selezione. */
internal fun fluidSelectionTitle(mode: FluidSelectionMode<*>, count: Int?, labels: FluidSelectionLabels): String {
  val shown = fluidSelectionCount(mode, count)
  return when {
    shown == null && mode is FluidSelectionMode.AllExcept ->
      if (mode.excluded.isEmpty()) labels.all else labels.allBut(mode.excluded.size)
    shown == null || shown == 0 -> labels.none
    else -> labels.count(shown)
  }
}

/**
 * F8.110 (M-117) · La forma corta del titolo, per quando la barra non ha il posto della frase intera: il solo numero
 * ([FluidSelectionLabels.countShort]), «Tutti» per la selezione senza totale, «Tutti −3» con le esclusioni. A zero «0».
 */
internal fun fluidSelectionShortTitle(mode: FluidSelectionMode<*>, count: Int?, labels: FluidSelectionLabels): String {
  val shown = fluidSelectionCount(mode, count)
  return when {
    shown == null && mode is FluidSelectionMode.AllExcept ->
      if (mode.excluded.isEmpty()) labels.allShort else labels.allButShort(mode.excluded.size)
    shown == null || shown == 0 -> labels.countShort(0)
    else -> labels.countShort(shown)
  }
}

// ================================================================================================================
// Il back della selezione (D1)
// ================================================================================================================

internal object FluidSelectionBackInfo : NavigationEventInfo()

/**
 * Il back che esce dalla selezione: un gestore del dispatcher di navigationevent, lo stesso su cui stanno l'host delle
 * pagine e i `BackHandler` dell'app.
 *
 * **D1: niente cambia finché il gesto non è confermato.** Inizio, avanzamento e annullo del back predittivo non fanno
 * niente: la selezione, il titolo e la barra restano come sono mentre il dito decide. Solo il completamento esce. È
 * anche quello che fa un `BackHandler`, che però non si può provare senza Compose: qui la regola è scritta e un test la
 * prova col dispatcher vero ([dev.antigravity.fluidengine.ui.fluid.toolbar], `FluidSelectionToolbarTest`).
 *
 * Il dito dentro l'app (il bordo di un host di pagine) segue la stessa strada: l'host porta la pagina sotto il dito e,
 * al rilascio oltre la soglia, manda al dispatcher lo stesso «indietro completato»; risponde questo gestore, la pagina
 * torna al suo posto con la molla dell'annullo, e la selezione si chiude.
 */
internal class FluidSelectionBackGesture(enabled: Boolean = true, onExit: () -> Unit) :
  NavigationEventHandler<FluidSelectionBackInfo>(FluidSelectionBackInfo, enabled) {

  var onExit: () -> Unit = onExit

  override fun onBackStarted(event: NavigationEvent) = Unit

  override fun onBackProgressed(event: NavigationEvent) = Unit

  override fun onBackCancelled() = Unit

  override fun onBackCompleted() {
    onExit()
  }
}

/**
 * Compone il back della selezione: [onExit] al back confermato, finché [enabled].
 *
 * Si registra come un `BackHandler` (sul dispatcher di navigationevent della composizione, acceso col ciclo di vita
 * almeno a `STARTED`), quindi rispetta l'ordine del back dell'engine: menu → pannello → selezione → pagina. Va composto
 * quando la selezione si apre, non prima: entra nella fila quando è composto, sopra la pagina e l'host, sotto i menu che
 * si apriranno dopo. Senza un dispatcher di navigationevent ripiega sul `BackHandler`.
 *
 * R37.1 · E-135 · **Entra nella fila quando è composto e si accende col ciclo di vita**, come i `BackHandler` di androidx
 * 1.13: quando il ciclo di vita si ferma e riparte (la scheda nascosta e tornata, la pagina coperta e scoperta, l'app in
 * sottofondo e di nuovo davanti) si spegne e si riaccende **dov'è**. Fino alla R37.1 entrava nella fila a `START`, ne
 * usciva a `STOP` e rientrava **in cima** a ogni `START`: passava davanti ai gestori composti dopo di lui. Nel visore era
 * l'Indietro che chiude lo strumento, davanti al `BackHandler` in testa al corpo dello strumento (l'editor dell'app che
 * chiede «Salvare le modifiche?»): lo strumento si chiudeva senza domanda, anche per un visore e uno strumento aperti
 * mentre la loro scheda era nascosta (revisione della R37.1).
 */
@Composable
internal fun FluidSelectionBackEffect(enabled: Boolean, onExit: () -> Unit) =
  FluidCompletedBackEffect(enabled, gate = null, onExit = onExit)

/**
 * R37.1 · E-135 · Un secondo interruttore di un [FluidCompletedBackEffect], letto **subito** quando cambia: [blocks] dice
 * se il gestore deve restare spento, [watch] chiama il suo argomento a ogni cambio e restituisce come smettere. Lo usa la
 * chrome, che si fa da parte nello stesso istante in cui un host davanti dice di avere una pagina da togliere, non alla
 * ricomposizione dopo (`FluidChromeReturnBack`).
 */
internal class FluidBackGate(val blocks: () -> Boolean, val watch: (onChange: () -> Unit) -> () -> Unit)

/** R37.1 · E-135 · Acceso = voluto dalla composizione, ciclo di vita partito e cancello aperto. Non è stato. */
private class CompletedBackSwitch(private val gesture: FluidSelectionBackGesture, var wanted: Boolean) {
  var started = false
  var gate: FluidBackGate? = null

  fun refresh() {
    gesture.isBackEnabled = wanted && started && gate?.blocks?.invoke() != true
  }
}

/**
 * Un gestore che risponde solo al back **confermato** ([FluidSelectionBackGesture], D1), acceso finché [enabled], col
 * ciclo di vita almeno a `STARTED` e con [gate] aperto. Entra nella fila del dispatcher quando è composto e ci resta, al
 * suo posto, fino a quando esce di composizione (vedi [FluidSelectionBackEffect]).
 */
@Composable
internal fun FluidCompletedBackEffect(enabled: Boolean, gate: FluidBackGate?, onExit: () -> Unit) {
  val current by rememberUpdatedState(onExit)
  val gesture = remember { FluidSelectionBackGesture(false) { current() } }
  val switch = remember(gesture) { CompletedBackSwitch(gesture, enabled) }
  SideEffect {
    switch.wanted = enabled
    switch.refresh()
  }
  val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher
  if (dispatcher == null) {
    FluidBackHandler(enabled = enabled && gate?.blocks?.invoke() != true) { current() }
    return
  }
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(switch, dispatcher, lifecycleOwner, gate) {
    // Nella fila adesso, quando è composto (spento finché il ciclo di vita non parte): l'ordine è quello di composizione,
    // come per i `BackHandler` di androidx 1.13, anche col ciclo di vita ancora fermo (una scheda nascosta).
    dispatcher.addHandler(gesture)
    switch.gate = gate
    val unwatch = gate?.watch { switch.refresh() }
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> {
          switch.started = true
          switch.refresh()
        }
        Lifecycle.Event.ON_STOP -> {
          switch.started = false
          switch.refresh()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      unwatch?.invoke()
      switch.started = false
      switch.gate = null
      switch.refresh()
      gesture.remove()
    }
  }
}

// ================================================================================================================
// Il titolo che cede il posto al conteggio, l'annuncio, il segno nelle righe
// ================================================================================================================

/**
 * Quanto il titolo agganciato ha lasciato il posto a ciò che sta al centro della barra (il conteggio della selezione):
 * 0 il titolo c'è, 1 è uscito. Corre sul tempo dello scambio del contenuto (R7: [GlassContentDefaults.DurationMs]),
 * lineare: la forma la dà la curva di chi esce ([fluidTitleHandoffLayer]). Al primo stato non si anima niente: una
 * pagina che nasce col centro occupato non ha un titolo da far uscire. Con il movimento ridotto cambia di colpo.
 */
@Composable
internal fun rememberFluidTitleHandoff(hidden: Boolean): State<Float> {
  val policy = LocalFluidMotionPolicy.current
  val progress = remember { Animatable(if (hidden) 1f else 0f) }
  LaunchedEffect(hidden, policy.reducedMotion) {
    val target = if (hidden) 1f else 0f
    if (policy.reducedMotion) {
      progress.snapTo(target)
    } else {
      val millis = (GlassContentDefaults.DurationMs * GlassContentDefaults.ExitEnd * policy.specScale).roundToInt()
      progress.animateTo(target, tween(millis.coerceAtLeast(0), easing = LinearEasing))
    }
  }
  return progress.asState()
}

/**
 * Il titolo che esce sfocandosi (R7: chi esce si sfoca, rimpicciolisce appena e svanisce) mentre il conteggio entra al
 * centro con lo scambio della barra. [progress] va da 0 a 1 su [GlassContentDefaults.ExitEnd] di T, la parte della
 * curva in cui chi esce c'è ancora; al ritorno la stessa curva all'indietro. [referencePx] è l'altezza della riga del
 * titolo, su cui si misura la sfocatura.
 */
internal fun GraphicsLayerScope.fluidTitleHandoffLayer(progress: Float, referencePx: Float) {
  if (progress <= 0f) return
  val u = progress.coerceIn(0f, 1f) * GlassContentDefaults.ExitEnd
  val blurAvailable = android.os.Build.VERSION.SDK_INT >= 31
  alpha *= GlassContentCurves.alpha(GlassContentRole.Exit, u, blurAvailable)
  val scale = GlassContentCurves.exitScale.at(u)
  scaleX *= scale
  scaleY *= scale
  if (blurAvailable) {
    val radius = glassContentBlurRadiusPx(
      glassContentSigmaPx(GlassContentCurves.blur(GlassContentRole.Exit, u) * GlassContentDefaults.PeakBlur, referencePx),
    )
    renderEffect = if (radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
  }
}

/**
 * L'annuncio del conteggio per TalkBack: un'area viva grande quanto il centro della barra, con il titolo della
 * selezione come nome. Ogni cambio del titolo si annuncia, con garbo (`Polite`), senza spostare il fuoco.
 */
@Composable
internal fun FluidSelectionAnnouncement(text: String, modifier: Modifier = Modifier) {
  Box(
    modifier.semantics {
      liveRegion = LiveRegionMode.Polite
      contentDescription = text
    },
  )
}

/** Le misure del [FluidSelectionLeading]. */
object FluidSelectionLeadingDefaults {
  /** Il segno: quello della selezione multipla, quanto l'icona di una riga. */
  val MarkSize: Dp = FluidSelectionMarkDefaults.Size

  /**
   * Quanto spazio prende il segno in una riga che non ha niente nello spazio `leading`: il segno più 8 dp prima del
   * testo. **A occhio** (F6B.1, 21 novembre 2026): Mail di iOS sposta il testo della riga di circa un tondo e mezzo.
   */
  val InsetWithoutContent: Dp = 32.dp
}

/**
 * Lo spazio `leading` di una riga in una lista selezionabile (F6B.1): fuori selezione mostra [content] (la piastrella,
 * l'avatar); in selezione il segno ([FluidSelectionMark]) prende **il suo posto, nella stessa misura**, così la riga
 * non cambia altezza e la lista non salta. Il passaggio è lo scambio sfocato del contenuto (R7: chi esce si sfoca e
 * svanisce, chi entra arriva sfocato e si fa nitido), sul tempo della barra che cambia insieme.
 *
 * Senza [content] la riga non ha niente a sinistra fuori selezione: allora lo spazio si apre (il testo si sposta di
 * [FluidSelectionLeadingDefaults.InsetWithoutContent]) con lo stesso tempo, e il segno nasce dentro.
 *
 * In una `FluidListRow` va con `leadingTile = false` (la piastrella, se serve, la mette [content]):
 * ```
 * FluidListRow(title, subtitle, leadingTile = false, onClick = { if (selecting) state.toggle(id) else open(id) },
 *   leading = { FluidSelectionLeading(selecting, state.isSelected(id)) { FluidToneTile(tone) { Icon(…) } } })
 * ```
 */
@Composable
fun FluidSelectionLeading(
  selecting: Boolean,
  selected: Boolean,
  modifier: Modifier = Modifier,
  markSize: Dp = FluidSelectionLeadingDefaults.MarkSize,
  content: (@Composable () -> Unit)? = null,
) {
  val policy = LocalFluidMotionPolicy.current
  val progress = remember { Animatable(if (selecting) 1f else 0f) }
  LaunchedEffect(selecting, policy.reducedMotion) {
    val target = if (selecting) 1f else 0f
    if (policy.reducedMotion) {
      progress.snapTo(target)
    } else {
      val millis = (GlassContentDefaults.DurationMs * GlassContentDefaults.EnterEnd * policy.specScale).roundToInt()
      progress.animateTo(target, tween(millis.coerceAtLeast(0), easing = LinearEasing))
    }
  }
  val inset = FluidSelectionLeadingDefaults.InsetWithoutContent
  // Il segno c'è da quando la selezione si apre a quando ha finito di uscire: letto così, la riga ricompone due volte
  // per passaggio, non a ogni fotogramma (una lista ne ha decine).
  val markShown by remember { derivedStateOf { progress.value > 0f } }
  Layout(
    modifier = modifier,
    content = {
      if (content != null) {
        Box(Modifier.graphicsLayer {
          // Chi esce quando la selezione si apre: lo stesso tempo, all'indietro quando si chiude.
          leadingSwapLayer(GlassContentRole.Exit, progress.value, markSize.toPx())
        }) { content() }
      }
      Box(Modifier.graphicsLayer {
        leadingSwapLayer(if (content != null) GlassContentRole.Enter else GlassContentRole.Born, progress.value, markSize.toPx())
      }) {
        if (selecting || markShown) FluidSelectionMark(selected = selected, size = markSize)
      }
    },
  ) { measurables, constraints ->
    val loose = constraints.copy(minWidth = 0, minHeight = 0)
    val placeables = measurables.map { it.measure(loose) }
    val mark = placeables.last()
    val body = if (content != null) placeables.first() else null
    val width: Int
    val height: Int
    if (body != null) {
      // La misura è la più grande delle due, sempre: lo scambio non sposta il testo della riga.
      width = max(body.width, markSize.roundToPx())
      height = max(body.height, markSize.roundToPx())
    } else {
      // Lo spazio si apre col progresso: niente salti, e fuori selezione la riga è quella di prima, al pixel.
      width = (inset.roundToPx() * leadingOpening(progress.value)).roundToInt()
      height = markSize.roundToPx()
    }
    val w = constraints.constrainWidth(width)
    val h = constraints.constrainHeight(height)
    layout(w, h) {
      body?.place((w - body.width) / 2, (h - body.height) / 2)
      val markX = if (body != null) (w - mark.width) / 2 else 0
      mark.place(markX, (h - mark.height) / 2)
    }
  }
}

/** L'apertura dello spazio di una riga senza `leading`: una smoothstep sul tempo dello scambio, piena a T. */
internal fun leadingOpening(progress: Float): Float {
  val u = (progress * GlassContentDefaults.EnterEnd).coerceIn(0f, 1f)
  return u * u * (3f - 2f * u)
}

/**
 * Uno strato dello scambio nel segno della riga: [progress] 0 → 1 copre [GlassContentDefaults.EnterEnd] di T (chi
 * entra è nitido e pieno solo lì). Chi esce ([GlassContentRole.Exit]) è pieno a 0, chi entra a 1.
 */
private fun GraphicsLayerScope.leadingSwapLayer(role: GlassContentRole, progress: Float, referencePx: Float) {
  val u = progress.coerceIn(0f, 1f) * GlassContentDefaults.EnterEnd
  val blurAvailable = android.os.Build.VERSION.SDK_INT >= 31
  val shown = when (role) {
    GlassContentRole.Exit -> u <= GlassContentDefaults.ExitEnd
    else -> u >= GlassContentDefaults.EnterAt
  }
  if (!shown) {
    alpha = 0f
    return
  }
  // A riposo (tutto fuori o tutto dentro) niente strati: lo stato fermo è quello di sempre, al pixel.
  val resting = (role == GlassContentRole.Exit && u <= 0f) || (role != GlassContentRole.Exit && u >= GlassContentDefaults.EnterEnd)
  if (resting) return
  alpha = GlassContentCurves.alpha(role, u, blurAvailable)
  val scale = when (role) {
    GlassContentRole.Exit -> GlassContentCurves.exitScale.at(u)
    GlassContentRole.Enter -> GlassContentCurves.enterScale.at(u)
    else -> GlassContentCurves.bornScale.at(u)
  }
  scaleX = scale
  scaleY = scale
  if (blurAvailable) {
    val radius = glassContentBlurRadiusPx(
      glassContentSigmaPx(GlassContentCurves.blur(role, u) * GlassContentDefaults.PeakBlur, referencePx),
    )
    renderEffect = if (radius > 0.05f) BlurEffect(radius, radius, TileMode.Decal) else null
  }
}
