/*
 * Il fuoco di una pagina coperta (M-215, Pampa Mail).
 *
 * Una pagina coperta resta composta, per tornare subito sotto il dito, e una scheda nascosta resta viva. Fino alla R39.3 un
 * suo campo si teneva il fuoco: la tastiera restava su, a metà della pagina nuova, e le lettere battute finivano lì sotto.
 */
package dev.antigravity.fluidengine.ui.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/**
 * Quanti fotogrammi ha la pagina che arriva per chiedere il fuoco di un suo campo. Chiesto entro qui, passa da un campo
 * all'altro e la tastiera non si muove; tolto subito alla pagina coperta, scenderebbe per risalire.
 */
private const val CoveredFocusFrames = 2

/** Il fuoco della pagina più vicina, per un campo che quando lo perde scrive qualcosa ([PageFocus.leaving]). */
internal val LocalPageFocus = staticCompositionLocalOf<PageFocus?> { null }

/**
 * Il fuoco segue la pagina che si usa. Finché [inUse] è falso niente nella pagina lo prende: né Tab e frecce, né una
 * `requestFocus` in ritardo. Quando la pagina comincia a essere [covered] e il fuoco è suo, lo perde e la tastiera scende
 * con la transizione. Al ritorno non lo riprende da sola: se l'app lo rivuole, lo chiede.
 *
 * Un menu, un foglio o un avviso non coprono la pagina in questo senso, e qui non cambia niente. Il testo e il punto del
 * cursore restano; una selezione si chiude sul suo ultimo carattere, come in ogni campo di Compose che perde il fuoco.
 */
@Composable
internal fun rememberPageFocus(covered: Boolean, inUse: () -> Boolean): PageFocus {
  val outer = LocalPageFocus.current
  val focus = remember(outer) { PageFocus(outer) }
  focus.inUse = inUse
  // Senza il fuoco qui dentro non c'è niente da togliere, e nessun fotogramma da chiedere.
  if (covered && focus.held) {
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focus) {
      repeat(CoveredFocusFrames) { withFrameNanos { } }
      if (focus.held) {
        manager.clearFocus(force = true)
        // Per un campo Compose basta il fuoco; un `EditText` o una pagina web lascerebbero la tastiera dov'è.
        keyboard?.hide()
      }
    }
  }
  return focus
}

/** Chi ha il fuoco in una pagina e chi lo può prendere. Non è stato: si legge quando il fuoco si muove. */
internal class PageFocus(private val outer: PageFocus?) {
  var inUse: () -> Boolean = { true }

  /** Il fuoco è qui dentro. */
  var held = false
    private set

  private var mounted = true

  /**
   * Vero se la pagina è coperta, sta uscendo o si smonta. Un campo che perde il fuoco per questo non è stato lasciato da chi
   * scrive: quello che è a metà resta a metà. Compose stacca la pagina prima dei suoi figli, quindi qui lo si sa in tempo.
   */
  val leaving: Boolean get() = !mounted || !inUse() || outer?.leaving == true

  // Nessun `focusGroup`: un gruppo in più cambierebbe la strada delle frecce fra la barra e la pagina. Senza, la regola vale
  // per i figli diretti (`canFocus`) e per tutto ciò che sta nei gruppi che la pagina ha già, le liste (`onEnter`).
  val modifier: Modifier = Mounted { mounted = it } then Modifier
    .onFocusChanged { held = it.hasFocus }
    .focusProperties {
      // Letto senza osservare: un campo col fuoco lo perderebbe da solo, subito, senza il tempo di passarlo.
      if (!Snapshot.withoutReadObservation { inUse() }) {
        canFocus = false
        onEnter = { cancelFocusChange() }
      }
    }

  /** Dice quando la pagina entra nell'albero e quando ne esce. */
  private class Mounted(private val changed: (Boolean) -> Unit) : ModifierNodeElement<MountedNode>() {
    override fun create() = MountedNode(changed)
    override fun update(node: MountedNode) { node.changed = changed }
    override fun InspectorInfo.inspectableProperties() { name = "pageFocus" }
    override fun equals(other: Any?) = other is Mounted && other.changed === changed
    override fun hashCode() = changed.hashCode()
  }

  private class MountedNode(var changed: (Boolean) -> Unit) : Modifier.Node() {
    override fun onAttach() = changed(true)
    override fun onDetach() = changed(false)
  }
}
