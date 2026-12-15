package dev.antigravity.fluidengine.ui.glass.quality.android

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.Window
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.startup.Initializer
import java.io.Closeable
import java.util.IdentityHashMap

/** AndroidX Startup inizializza prima dell'Activity, anche se il primo elemento è un visore senza tema. */
internal class GlassStartup : Initializer<FluidGlassResources> {
  override fun create(context: Context) = FluidGlassResources.get(context)
  override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}

internal class GlassActivities(private val process: FluidGlassResources) : Application.ActivityLifecycleCallbacks {
  private val started = IdentityHashMap<Activity, Closeable>()

  override fun onActivityStarted(activity: Activity) {
    process.foreground()
    if (!started.containsKey(activity)) started[activity] = process.acquire(activity.window)
  }
  override fun onActivityStopped(activity: Activity) { started.remove(activity)?.close() }
  override fun onActivityDestroyed(activity: Activity) { started.remove(activity)?.close() }
  // F7.26: nelle build di prova l'extra del profilo simulato, prima del contenuto dell'Activity (in release niente).
  override fun onActivityCreated(activity: Activity, state: Bundle?) = process.launchedWith(activity)
  override fun onActivityResumed(activity: Activity) = Unit
  override fun onActivityPaused(activity: Activity) = Unit
  override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
}

/** Le Dialog Compose hanno un decor proprio ma ereditano i CompositionLocal dell'Activity.
 * Risolvere la Window dalla View della composizione evita di addebitare i frame a quella sottostante. */
internal val LocalGlassHostView = staticCompositionLocalOf<View?> { null }

@Composable
internal fun ObserveGlassWindow(activityToo: Boolean = false) {
  val view = LocalView.current
  if (LocalInspectionMode.current || LocalGlassHostView.current === view) return
  val window = remember(view, activityToo) { glassWindowFor(view, activityToo) } ?: return
  val process = remember(view) { FluidGlassResources.get(view.context) }
  DisposableEffect(process, window) {
    val lease = process.acquire(window)
    onDispose { lease.close() }
  }
}

/** Segnale diretto dello scroll Compose, inclusa l'inerzia. Un solo handle per gesto, condiviso fra host annidati. */
@Composable
internal fun ObserveGlassScroll(list: LazyListState) = FluidObserveGlassScroll(list)

/**
 * R39 · MG-21 · Dice al vetro che [state] sta scorrendo, **senza far ricomporre il contenuto**: il vetro (la finestra) passa
 * in moto per tutto il gesto e per l'inerzia che segue (la politica vota i fotogrammi, il vetro rimanda alla posa i suoi
 * cambi), e torna a riposo quando lo scorrimento finisce. Più liste che scorrono insieme (host annidati, una lista e una
 * griglia) contano come un solo gesto: la finestra torna a riposo quando l'ultima si ferma.
 *
 * **Perché una funzione a parte.** Chi legge `state.isScrollInProgress` dentro il proprio composable lo ricompone a ogni
 * inizio e fine di scorrimento, e con lui tutto ciò che contiene. Questa funzione non restituisce niente, quindi ha un
 * ambito di ricomposizione suo, e lo stato si legge **là dentro**: la lista, le celle e tutto il resto restano fermi. È ciò che
 * la `FluidScreen` fa per le sue liste (`ObserveGlassScroll`); serve a chi scrive una lista, una griglia, un pager o un
 * `Modifier.verticalScroll` suo, su vetro, e vuole lo stesso trattamento.
 *
 * ```kotlin
 * val grid = rememberLazyGridState()
 * FluidObserveGlassScroll(grid)          // una riga, accanto alla griglia: niente altro da fare
 * LazyVerticalGrid(GridCells.Fixed(4), state = grid) { items(12_000) { Cella(it) } }
 * ```
 *
 * Va chiamata **una volta per contenitore** e può stare dove si vuole nella stessa composizione (non deve avvolgere la lista).
 * In anteprima (`LocalInspectionMode`) non fa niente. Dentro una `Dialog` Compose conta la finestra della Dialog, non quella
 * dell'Activity sotto: la risolve dalla vista della composizione.
 *
 * @param state lo stato di scorrimento: `LazyListState`, `LazyGridState`, `ScrollState`, `PagerState`, qualunque
 *   [ScrollableState].
 */
@Composable
fun FluidObserveGlassScroll(state: ScrollableState) {
  if (LocalInspectionMode.current || !state.isScrollInProgress) return
  val view = LocalView.current
  DisposableEffect(view, state) {
    val lease = glassWindowFor(view, true)?.let { FluidGlassResources.get(view.context).scrollStarted(it) }
    onDispose { lease?.close() }
  }
}

/**
 * F7.26h · Lo stesso segnale di [ObserveGlassScroll] per un gesto che muove il vetro senza scorrere una lista: il foglio
 * trascinato dal dito e la molla che lo porta al detent. Finché [moving] è vero la finestra è in moto, come durante uno
 * scorrimento: la politica vota i fotogrammi e il vetro rimanda alla posa i suoi cambi (il gradino più basso compreso).
 */
@Composable
internal fun ObserveGlassMotion(moving: Boolean) {
  if (LocalInspectionMode.current || !moving) return
  val view = LocalView.current
  DisposableEffect(view) {
    val lease = glassWindowFor(view, true)?.let { FluidGlassResources.get(view.context).scrollStarted(it) }
    onDispose { lease?.close() }
  }
}

internal fun glassWindowFor(view: View, activityToo: Boolean): Window? {
  var parent: View? = view
  while (parent != null) {
    if (parent is DialogWindowProvider) return parent.window
    parent = parent.parent as? View
  }
  if (activityToo) {
    var context = view.context
    while (context is android.content.ContextWrapper) {
      if (context is Activity) return context.window
      context = context.baseContext
    }
  }
  return null
}
