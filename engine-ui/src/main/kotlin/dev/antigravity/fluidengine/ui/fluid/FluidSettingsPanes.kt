package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.autoSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront

/**
 * R38 · E-121 · Misure predefinite di [FluidSettingsPanes].
 *
 * Soglia esatta di **840 dp** (`listMin = 360.dp` + `detailMin = 480.dp = 840.dp`): da 840 dp in su due pannelli
 * affiancati, sotto 840 dp una colonna sola con transizione a pagine.
 */
object FluidSettingsPanesDefaults {
  /** Soglia minima di larghezza per i due pannelli affiancati. */
  val TwoPaneBreakpoint: Dp = 840.dp

  /** Misure dei due pannelli delle impostazioni (somma dei minimi = [TwoPaneBreakpoint]). */
  val Sizes: FluidListDetailSizes = FluidListDetailSizes(
    listMin = 360.dp,
    listMax = 440.dp,
    listFraction = 0.38f,
    detailMin = 480.dp,
  )
}

/** R38 · E-121 · Tag semantici e di test di [FluidSettingsPanes]. */
object FluidSettingsPanesTags {
  /** Radice del guscio adattivo delle impostazioni. */
  const val Root = "fluid-settings-panes:root"
  /** Pannello elenco delle sezioni. */
  const val ListPane = "fluid-settings-panes:list"
  /** Pannello dettaglio della sezione scelta. */
  const val DetailPane = "fluid-settings-panes:detail"
}

/**
 * R38 · E-121 · Stato salvabile di [FluidSettingsPanes]: ricorda la sezione scelta ([selected]) e, su schermo stretto
 * (< 840 dp), se il dettaglio è aperto sopra l'elenco ([showingDetail]).
 *
 * Creato tramite [rememberFluidSettingsPanesState], sopravvive a rotazioni (cambio larghezza) e ricreazione
 * dell'attività.
 */
@Stable
class FluidSettingsPanesState<S : Any> internal constructor(
  private val selectedState: MutableState<S>,
  private val showingDetailState: MutableState<Boolean>,
) {
  /** La sezione attualmente scelta (ricordata fra telefono e tablet e dopo la rotazione). */
  var selected: S
    get() = selectedState.value
    set(value) {
      selectedState.value = value
    }

  /**
   * Su schermo stretto (< 840 dp), indica se il pannello di dettaglio è aperto sopra l'elenco.
   * Sul tablet (≥ 840 dp) entrambi i pannelli sono sempre visibili affiancati.
   */
  var showingDetail: Boolean
    get() = showingDetailState.value
    set(value) {
      showingDetailState.value = value
    }

  /** Sceglie [section] e, su schermo stretto, apre il pannello dettaglio. */
  fun select(section: S) {
    selectedState.value = section
    showingDetailState.value = true
  }

  /** Su schermo stretto torna all'elenco mantenendo [selected] ricordata. */
  fun backToList() {
    showingDetailState.value = false
  }
}

/**
 * R38 · E-121 · Ricorda uno stato di [FluidSettingsPanes] che sopravvive a rotazioni e ricreazione dell'attività.
 *
 * @param initialSection sezione selezionata di serie all'apertura (mostrata subito a destra sul tablet).
 * @param saver [Saver] per [S]; di serie [autoSaver] (supporta `String`, `Enum`, `Parcelable`, primitivi).
 * @param initialShowingDetail su schermo stretto, se aprire subito sul dettaglio (di serie `false`: apre sull'elenco).
 */
@Composable
fun <S : Any> rememberFluidSettingsPanesState(
  initialSection: S,
  saver: Saver<S, Any> = autoSaver(),
  initialShowingDetail: Boolean = false,
): FluidSettingsPanesState<S> {
  val selectedState = rememberSaveable(stateSaver = saver) { mutableStateOf(initialSection) }
  val showingDetailState = rememberSaveable { mutableStateOf(initialShowingDetail) }
  return remember(selectedState, showingDetailState) {
    FluidSettingsPanesState(selectedState, showingDetailState)
  }
}

/**
 * **Guscio adattivo a due pannelli per le impostazioni** (R38 · E-121), costruito sopra [FluidListDetailScaffold] e
 * [FluidPageHost]:
 *
 * - **Due pannelli da 840 dp in su** ([FluidSettingsPanesDefaults.TwoPaneBreakpoint]): elenco delle sezioni a sinistra,
 *   sezione scelta a destra dentro [FluidDetailContent] con fondale condiviso.
 * - **Colonna sola sotto 840 dp**: le pagine di elenco e dettaglio vivono in un [FluidPageHost] con gesto indietro e
 *   transizione a pagina; la sezione scelta resta ricordata attraversando la soglia (rotazione o finestra ridimensionata)
 *   e nella ricreazione dello stato salvato.
 * - **Indietro pulito e `LocalFluidRouteFront`**:
 *   - sul telefono (< 840 dp), Indietro dalla prima pagina del dettaglio torna all'elenco (eventuali sottopagine aperte
 *     dentro [detail] con `FluidNavHost`/`FluidPageHost` si chiudono prima), e se il guscio si trova in una scheda
 *     nascosta di `FluidTabPages` (`LocalFluidRouteFront == false`) non intercetta il tasto Indietro;
 *   - sul tablet (≥ 840 dp), [detail] riceve `onBack = null` e dalla prima pagina del pannello destro Indietro passa al
 *     genitore/attività, mentre eventuali sottopagine dentro [detail] si chiudono normalmente prima.
 *
 * @param state stato salvabile creato con [rememberFluidSettingsPanesState].
 * @param modifier modificatore applicato alla radice.
 * @param ambient fondale condiviso fra i due pannelli sul tablet (null = sfondo del tema).
 * @param sizes misure dei pannelli; di serie [FluidSettingsPanesDefaults.Sizes] (soglia esatta 840 dp).
 * @param sectionKey identità della sezione per la transizione di [FluidDetailContent] sul tablet.
 * @param sectionOrder indice opzionale della sezione nell'elenco per la direzione dello scorrimento fra pari.
 * @param list elenco delle sezioni: riceve `twoPane`, la sezione `selected` e la callback `onSelect`.
 * @param detail contenuto della sezione: riceve la sezione, `twoPane` e `onBack` (non nullo sul telefono per tornare
 *   all'elenco, `null` sul tablet).
 */
@Composable
fun <S : Any> FluidSettingsPanes(
  state: FluidSettingsPanesState<S>,
  modifier: Modifier = Modifier,
  ambient: FluidAmbient? = null,
  sizes: FluidListDetailSizes = FluidSettingsPanesDefaults.Sizes,
  sectionKey: (S) -> Any? = { it },
  sectionOrder: (S) -> Int? = { null },
  list: @Composable (twoPane: Boolean, selected: S, onSelect: (S) -> Unit) -> Unit,
  detail: @Composable (section: S, twoPane: Boolean, onBack: (() -> Unit)?) -> Unit,
) {
  val currentList by rememberUpdatedState(list)
  val currentDetail by rememberUpdatedState(detail)
  val currentSectionKey by rememberUpdatedState(sectionKey)

  // L'elenco resta lo stesso slot movibile attraversando la soglia 840 dp, preservando lo scorrimento alla rotazione.
  val movableList = remember {
    movableContentOf { twoPane: Boolean, selected: S, onSelect: (S) -> Unit ->
      Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.ListPane)) {
        currentList(twoPane, selected, onSelect)
      }
    }
  }

  FluidListDetailScaffold(
    ambient = ambient,
    modifier = modifier.fillMaxSize().testTag(FluidSettingsPanesTags.Root),
    sizes = sizes,
    list = { twoPane ->
      if (twoPane) {
        movableList(true, state.selected, state::select)
      } else {
        val stack = if (state.showingDetail) SinglePaneWithDetail else SinglePaneListOnly
        FluidPageHost(
          stack = stack,
          onBack = state::backToList,
          modifier = Modifier.fillMaxSize(),
        ) { page ->
          when (page) {
            SettingsPanePage.List -> movableList(false, state.selected, state::select)
            SettingsPanePage.Detail -> {
              Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.DetailPane)) {
                currentDetail(state.selected, false, state::backToList)
              }
            }
          }
        }
      }
    },
    detail = {
      val paneFront = LocalFluidRouteFront.current
      Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.DetailPane)) {
        FluidDetailContent(
          item = state.selected,
          key = sectionKey,
          order = sectionOrder,
        ) { shown ->
          // Durante lo scambio fra due sezioni sul tablet solo la sezione attiva resta «davanti» per Indietro.
          val shownKey = currentSectionKey(shown)
          val activeFront = remember(paneFront, state, shownKey) {
            derivedStateOf { paneFront.value && currentSectionKey(state.selected) == shownKey }
          }
          CompositionLocalProvider(LocalFluidRouteFront provides activeFront) {
            currentDetail(shown, true, null)
          }
        }
      }
    },
  )
}

/**
 * R38 · E-121 · Forma essenziale senza stato tipizzato di [FluidSettingsPanes], per chiamanti che gestiscono già la
 * sezione scelta fuori dal componente.
 *
 * Su schermo largo (≥ 840 dp) mostra sempre [list] e [detail] affiancati (`twoPane = true`, `onBack = null`);
 * sotto 840 dp usa un [FluidPageHost] che mostra [detail] quando [showingDetail] è vero e chiama [onBackToList] su
 * Indietro rispettando `LocalFluidRouteFront`.
 */
@Composable
fun FluidSettingsPanes(
  showingDetail: Boolean,
  onBackToList: () -> Unit,
  modifier: Modifier = Modifier,
  ambient: FluidAmbient? = null,
  sizes: FluidListDetailSizes = FluidSettingsPanesDefaults.Sizes,
  list: @Composable (twoPane: Boolean) -> Unit,
  detail: @Composable (twoPane: Boolean, onBack: (() -> Unit)?) -> Unit,
) {
  val currentList by rememberUpdatedState(list)
  val currentDetail by rememberUpdatedState(detail)
  val currentBack by rememberUpdatedState(onBackToList)

  val movableList = remember {
    movableContentOf { twoPane: Boolean ->
      Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.ListPane)) {
        currentList(twoPane)
      }
    }
  }

  FluidListDetailScaffold(
    ambient = ambient,
    modifier = modifier.fillMaxSize().testTag(FluidSettingsPanesTags.Root),
    sizes = sizes,
    list = { twoPane ->
      if (twoPane) {
        movableList(true)
      } else {
        val stack = if (showingDetail) SinglePaneWithDetail else SinglePaneListOnly
        FluidPageHost(
          stack = stack,
          onBack = { currentBack() },
          modifier = Modifier.fillMaxSize(),
        ) { page ->
          when (page) {
            SettingsPanePage.List -> movableList(false)
            SettingsPanePage.Detail -> {
              Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.DetailPane)) {
                currentDetail(false) { currentBack() }
              }
            }
          }
        }
      }
    },
    detail = {
      Box(Modifier.fillMaxSize().testTag(FluidSettingsPanesTags.DetailPane)) {
        currentDetail(true, null)
      }
    },
  )
}

private enum class SettingsPanePage { List, Detail }

private val SinglePaneListOnly = listOf(SettingsPanePage.List)
private val SinglePaneWithDetail = listOf(SettingsPanePage.List, SettingsPanePage.Detail)
