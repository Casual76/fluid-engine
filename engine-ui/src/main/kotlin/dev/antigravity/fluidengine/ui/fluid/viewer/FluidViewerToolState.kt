package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * R37 · E-107 · Perché uno strumento del visore ([FluidViewerToolsScope.tool]) si chiude.
 */
enum class FluidViewerToolCloseReason {
  /** «Fine» nella capsula dello strumento: lo strumento conferma (l'editor delle foto salva). */
  Done,

  /** Indietro: il tasto, il gesto di sistema (anche predittivo), la X del visore. Lo strumento esce senza confermare. */
  Back,

  /**
   * Il visore chiude lo strumento da sé, senza chiedere il veto ([FluidViewerToolsScope.tool], `onCloseRequest`). Parte
   * solo con un visore **in composizione**:
   * - la lista dei file è vuota, il file sotto lo strumento non c'è più (il visore è passato a un altro file), l'app non
   *   offre più lo strumento;
   * - l'attività **finisce** davvero mentre il visore è in composizione;
   * - un visore **diverso** da quello che l'ha aperto compone con lo stesso stato ([FluidViewerToolState]): la selezione
   *   vecchia è scaduta, si svuota e l'avviso parte adesso, in ritardo, una volta, prima che il visore nuovo mostri
   *   qualcosa.
   *
   * Quando parte, la selezione è vuota, anche quella salvata. Il visore che **esce** dalla composizione (coperto da due o
   * più pagine, perché l'host tiene composta quella subito sotto la cima; la sua pagina tolta, il foglio chiuso, la scheda
   * cambiata con `saveState`, l'attività rifatta) non manda niente e la selezione resta: se il suo visore torna, lo
   * strumento si riapre. Un visore composto in anticipo (`precomposePage`) non è in scena: non prende né fa scadere la
   * selezione finché non è promosso. Il visore di una scheda nascosta di `FluidTabPages` tiene composto il suo strumento
   * e non decide niente finché la scheda non torna davanti (R37.1 · E-134). Il limite: se la pagina del visore viene
   * tolta mentre è coperta, l'avviso arriva la prossima volta che un visore usa lo stesso stato, oppure mai.
   */
  Forced,
}

/**
 * R37 · E-107 · Lo strumento aperto nel visore, in mano all'app: da creare con [rememberFluidViewerToolState] e da passare a
 * `FluidFileViewer(toolState = …)`.
 *
 * - [selected] è l'id dello strumento aperto, o `null`.
 * - [select] apre uno strumento come il suo tasto nella capsula; [close] lo chiude **senza chiedere il veto** (è l'app che
 *   lo decide) e senza mandare un Indietro al dispatcher: gli altri gestori del back non se ne accorgono.
 * - L'avviso `onToolDismissed` di [rememberFluidViewerToolState] arriva per ogni chiusura che l'app non ha chiesto con
 *   [close]: «Fine» e Indietro accettati ([FluidViewerToolCloseReason.Done], [FluidViewerToolCloseReason.Back]) e i casi
 *   forzati ([FluidViewerToolCloseReason.Forced]).
 *
 * **La regola** (revisione della R37, terzo giro). L'avviso e lo stato coincidono sempre: se parte `Forced` la selezione è
 * vuota, anche quella salvata; se la selezione resta, al ritorno del suo visore lo strumento si riapre e nessun avviso è
 * partito. La selezione ricorda **di quale visore** è (un'identità del visore, salvata con lei): un visore che esce dalla
 * composizione e torna (la sua pagina scoperta, `restoreState`, una rotazione) la ritrova; un visore diverso la trova
 * scaduta ([FluidViewerToolCloseReason.Forced]). Uno stato per visore: con due visori in scena insieme sullo stesso stato,
 * quello che compone dopo trova scaduta la selezione dell'altro.
 *
 * **Dove tenerlo.** Dentro la pagina del visore (accanto a `FluidFileViewer`), a meno che l'app non debba chiamare
 * [close] o [select] da fuori: lì nasce e muore con la sua pagina, e non resta mai una selezione che nessuno vede. Tenuto
 * fuori, la selezione di un visore tolto mentre era coperto resta finché un altro visore non usa lo stato.
 *
 * Sopravvive alla ricreazione dell'attività, come lo strumento aperto del visore di sempre.
 */
@Stable
class FluidViewerToolState internal constructor(initial: String?, initialOwner: String? = null) {
  /** L'id dello strumento aperto, o `null` se il visore mostra i file. */
  var selected: String? by mutableStateOf(initial)
    internal set

  /** Il file su cui lo strumento si è aperto (-1: nessuno). Se il visore passa a un altro file lo strumento si chiude. */
  internal var openedAt = -1

  internal var onDismissed: (String, FluidViewerToolCloseReason) -> Unit = { _, _ -> }

  /**
   * Revisione della R37, terzo giro · Il visore a cui appartiene la selezione (la sua identità, salvata col visore e con
   * questo stato), o `null` se non l'ha ancora presa nessuno (aperta dall'app senza un visore in scena). Non è stato.
   */
  internal var owner: String? = initialOwner

  /** Revisione della R37, terzo giro · Il visore in composizione con questo stato, se c'è. Non è stato. */
  internal var viewer: String? = null

  /**
   * Revisione della R37, secondo giro · L'ultimo valore salvato di questo stato, finché nessuno l'ha letto da un `Bundle`.
   * [close] lo vuota: una chiusura dopo il salvataggio (l'app che chiama [close] con la pagina del visore salvata) vale
   * anche per la selezione salvata.
   */
  internal var savedAs: ArrayList<String>? = null

  /** Apre lo strumento [id] sul file in vista. Il visore lo mostra se lo offre e ha file; altrimenti si richiude. */
  fun select(id: String) {
    if (selected != id) openedAt = -1
    owner = viewer
    selected = id
  }

  /** Chiude lo strumento aperto: niente veto, niente Indietro nel dispatcher, niente avviso. */
  fun close() {
    selected = null
    openedAt = -1
    owner = null
    savedAs?.clear()
    savedAs = null
  }

  /** Lo strumento si chiude per [reason] (non dall'app): lo stato torna ai file e l'app riceve l'avviso. */
  internal fun dismiss(reason: FluidViewerToolCloseReason) {
    val id = selected ?: return
    close()
    onDismissed(id, reason)
  }

  internal companion object {
    /**
     * Senza strumento aperto non si salva niente, e lo stato rinasce vuoto. Si salvano lo strumento e il suo visore, in una
     * lista che lo stato tiene ([savedAs]).
     */
    val Saver: Saver<FluidViewerToolState, ArrayList<String>> = Saver(
      save = { state -> state.selected?.let { id -> arrayListOf(id, state.owner.orEmpty()).also { state.savedAs = it } } },
      restore = { FluidViewerToolState(it.getOrNull(0), it.getOrNull(1)?.takeIf(String::isNotEmpty)) },
    )
  }
}

/**
 * R37 · E-107 · Lo stato dello strumento del visore ([FluidViewerToolState]). [onToolDismissed] riceve l'id dello
 * strumento e il perché di ogni chiusura che l'app non ha chiesto con [FluidViewerToolState.close]; con
 * [FluidViewerToolCloseReason.Forced] la selezione è già vuota (vedi [FluidViewerToolCloseReason.Forced]: quando parte e
 * quando no). Da tenere nella pagina del visore, a meno che l'app non debba chiamare `close()` o `select()` da fuori.
 */
@Composable
fun rememberFluidViewerToolState(
  onToolDismissed: (id: String, reason: FluidViewerToolCloseReason) -> Unit = { _, _ -> },
): FluidViewerToolState {
  val callback by rememberUpdatedState(onToolDismissed)
  val state = rememberSaveable(saver = FluidViewerToolState.Saver) { FluidViewerToolState(null) }
  state.onDismissed = { id, reason -> callback(id, reason) }
  return state
}
