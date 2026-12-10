package dev.antigravity.fluidengine.ui.fluid

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidBackGate
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidCompletedBackEffect
import dev.antigravity.fluidengine.ui.page.LocalFluidPageTransition

// Una pagina e i suoi editor condividono un ramo del dispatcher. I layer del modale
// usano quello esterno: conservano il gesto predittivo, i sottomenu e i gestori del loro contenuto.
private class ModalBackScope(
  val host: FluidGlassModalHostState,
  val parent: NavigationEventDispatcherOwner?,
  val inPage: Boolean,
)

private val LocalModalBackScope = staticCompositionLocalOf<ModalBackScope?> { null }

@Composable
internal fun FluidPageModalBackScope(content: @Composable () -> Unit) {
  val host = LocalFluidGlassModalHostState.current
  if (host == null || LocalModalBackScope.current?.host === host) {
    content()
    return
  }
  val parent = LocalNavigationEventDispatcherOwner.current
  val scope = remember(host, parent) { ModalBackScope(host, parent, inPage = true) }
  CompositionLocalProvider(LocalModalBackScope provides scope) {
    if (parent == null) content() else {
      val pages = rememberFluidPagesDispatcherOwner(enabled = !host.isPresenting, parent = parent)
      CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides pages, content = content)
    }
  }
}

/**
 * Il ramo del dispatcher delle pagine (F8.67, richiesta M-75 di Pampa Mail): `rememberNavigationEventDispatcherOwner` di
 * androidx, ma chiuso **dopo** i gestori che contiene.
 *
 * `NavigationEventDispatcher.dispose` di androidx.navigationevent 1.0.0 scorre i suoi gestori e toglie ognuno, e togliere un
 * gestore lo leva dallo stesso insieme che sta scorrendo: con due o più gestori ancora registrati cade con
 * `ConcurrentModificationException`. Quelli che restano sono i gestori composti in sotto-composizioni (il contenuto di una
 * `FluidScreen`, di un `BoxWithConstraints`, di una lista), che la composizione smonta dopo questo ramo: smontando un
 * `FluidNavHost`, o quando cambia il dispatcher di sopra. Qui il ramo, quando esce di composizione, si spegne subito (non
 * riceve più il back) e si chiude al giro dopo del filo principale, quando quei gestori se ne sono andati da soli.
 */
@Composable
private fun rememberFluidPagesDispatcherOwner(
  enabled: Boolean,
  parent: NavigationEventDispatcherOwner,
): NavigationEventDispatcherOwner {
  val parentDispatcher = parent.navigationEventDispatcher
  val owner = remember(parentDispatcher) { FluidPagesDispatcherOwner(parentDispatcher) }
  LaunchedEffect(owner, enabled) { owner.navigationEventDispatcher.isEnabled = enabled }
  return owner
}

/** Il ramo delle pagine e la sua chiusura sicura: vedi [rememberFluidPagesDispatcherOwner]. */
internal class FluidPagesDispatcherOwner(
  parent: NavigationEventDispatcher,
  /** Dove va la chiusura: di serie il giro dopo del filo principale. Le prove la eseguono quando vogliono. */
  private val later: (Runnable) -> Unit = { Handler(Looper.getMainLooper()).post(it) },
) : NavigationEventDispatcherOwner, RememberObserver {
  override val navigationEventDispatcher: NavigationEventDispatcher = NavigationEventDispatcher(parent)
  private var retired = false

  override fun onRemembered() = Unit

  override fun onForgotten() = retire()

  override fun onAbandoned() = retire()

  private fun retire() {
    if (retired) return
    retired = true
    val dispatcher = navigationEventDispatcher
    // Spento subito: fino alla chiusura i gestori che restano non prendono il back della pagina che c'è dopo.
    runCatching { dispatcher.isEnabled = false }
    later(Runnable { disposeFluidPagesDispatcher(dispatcher) })
  }
}

/**
 * Chiude [dispatcher] senza far cadere l'app. Al giro dopo i gestori delle sotto-composizioni se ne sono andati e la
 * chiusura è quella di androidx, intera. Se uno resta lo stesso (una sotto-composizione mai smontata), androidx 1.0.0 cade
 * a metà: lo si lascia così, spento, e lo si scrive nel log invece di chiudere l'app. Un ramo già chiuso dal dispatcher di
 * sopra (che chiude anche i figli) non si chiude due volte.
 */
internal fun disposeFluidPagesDispatcher(dispatcher: NavigationEventDispatcher) {
  try {
    dispatcher.dispose()
  } catch (e: ConcurrentModificationException) {
    Log.w(FluidPagesLogTag, "dispatcher delle pagine chiuso con dei gestori ancora registrati (androidx.navigationevent)", e)
  } catch (_: IllegalStateException) {
    // Già chiuso dal dispatcher di sopra.
  }
}

private const val FluidPagesLogTag = "FluidPages"

@Composable
internal fun FluidLayerModalBackScope(host: FluidGlassModalHostState, content: @Composable () -> Unit) {
  val enclosing = LocalModalBackScope.current
  val parent = if (enclosing?.host === host) enclosing.parent else LocalNavigationEventDispatcherOwner.current
  val scope = remember(host, parent) { ModalBackScope(host, parent, inPage = false) }
  CompositionLocalProvider(LocalModalBackScope provides scope) {
    if (parent == null) content()
    else CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides parent, content = content)
  }
}

@Composable
internal fun rememberFluidGlassModalEntry(key: Any? = null): FluidGlassModalEntry {
  val scope = LocalModalBackScope.current
  val inPage = scope != null && scope.inPage && scope.host === LocalFluidGlassModalHostState.current &&
    LocalFluidPageTransition.current != null
  // F8.29: il punto della dichiarazione, lo stesso dopo una ricreazione. L'host ci da' il nome allo stato salvato dentro
  // il modale (vedi `FluidModalSavedState`).
  val declaration = currentCompositeKeyHashCode
  return remember(key, inPage) { FluidGlassModalEntry(atRoot = !inPage, declaration = declaration) }
}

/**
 * R37.1 · E-135 · Il «torna alla scheda di prima» della chrome (il tondo della ricerca della tab bar, il campo in cima alla
 * pagina di `FluidAdaptiveNavigation`): [onBack] al back confermato, con [enabled] e solo finché nessun host davanti ha
 * una pagina da togliere ([FluidChromeController.pageHoldsBack], senza gli host in [except], quelli che contengono la
 * chrome). L'ordine resta pagina → host → chrome (R37 · E-108).
 *
 * Il secondo pezzo si legge **subito**, quando l'host lo dice ([FluidChromeController.watchPageHoldsBack]). Fino alla R37.1
 * il gestore era un `FluidBackHandler(enabled = !pageHoldsBack)`, letto in composizione: il gestore nasce quando si
 * sceglie la ricerca, cioè nello stesso fotogramma in cui la scheda torna davanti e il suo host dice di avere una pagina,
 * e per quel fotogramma era acceso e sopra l'host. Indietro nel primo fotogramma del ritorno cambiava scheda invece di
 * chiudere la pagina (telefono e tablet). Senza chrome è un `FluidBackHandler` come prima.
 */
@Composable
internal fun FluidChromeReturnBack(
  chrome: FluidChromeController?,
  except: List<Any>,
  enabled: Boolean = true,
  onBack: () -> Unit,
) {
  if (chrome == null) {
    FluidBackHandler(enabled = enabled, onBack = onBack)
    return
  }
  val hosts = rememberUpdatedState(except)
  val gate = remember(chrome) {
    FluidBackGate(blocks = { chrome.pageHoldsBack(except = hosts.value) }, watch = chrome::watchPageHoldsBack)
  }
  FluidCompletedBackEffect(enabled, gate, onBack)
}
