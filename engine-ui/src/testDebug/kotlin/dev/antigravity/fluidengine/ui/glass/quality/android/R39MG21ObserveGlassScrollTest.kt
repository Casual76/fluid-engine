package dev.antigravity.fluidengine.ui.glass.quality.android

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshots.Snapshot
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.util.ReflectionHelpers

/**
 * R39 · MG-21 (MyCloud Gallery). Il vetro osserva lo scorrimento di **qualunque** `ScrollableState`
 * ([FluidObserveGlassScroll]; per una `LazyListState` anche [ObserveGlassScroll], quella che usa `FluidScreen`): mentre
 * lo stato scorre la finestra è «in moto» e la politica del vetro vota i fotogrammi; a scorrimento finito il segnale si
 * toglie. E **senza ricomporre il contenuto**: la lettura di `isScrollInProgress` sta dentro la funzione, non nel
 * chiamante.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R39MG21ObserveGlassScrollTest {
  private val app: Application get() = RuntimeEnvironment.getApplication()

  @Before fun newProcess() {
    RuntimeEnvironment.getApplication()
    // Come FluidGlassTouchShieldTest: senza un Choreographer fermo che avanza a passi, la composizione non ricompone.
    ShadowChoreographer.setPaused(true)
    ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    ReflectionHelpers.setStaticField(FluidGlassResources::class.java, "process", null)
  }

  private class Scene(val activity: ComponentActivity) {
    var recompositions = 0
    lateinit var scope: CoroutineScope
    val window get() = activity.window
  }

  /** Avanza di [frames] fotogrammi da 16 ms, applicando i cambi di stato a ogni passo (come `advance` di FluidGlassTouchShieldTest). */
  private fun idle(frames: Int = 8) {
    repeat(frames) {
      Snapshot.sendApplyNotifications()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
  }

  /** L'attività, con il Choreographer fermo (vedi `newProcess`): la finestra si aggancia solo quando i fotogrammi avanzano ([settle]). */
  private fun visibleActivity(): ComponentActivity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()

  /** Fa avanzare i fotogrammi fino a finestra agganciata e, come Robolectric non fa da solo, la dichiara visibile. */
  private fun settle(activity: ComponentActivity) {
    idle()
    val decor = activity.window.decorView
    val info = ReflectionHelpers.getField<Any?>(decor, "mAttachInfo")
    if (info != null) {
      ReflectionHelpers.setField(info, "mWindowVisibility", View.VISIBLE)
      decor.dispatchWindowVisibilityChanged(View.VISIBLE)
    }
    idle()
  }

  /** Mette in scena [observe] accanto a un contenuto che conta le sue ricomposizioni e, se [readInContent], legge lo stato nel chiamante. */
  private fun stage(readInContent: Boolean = false, observe: @Composable (ScrollableState) -> Unit): Pair<Scene, () -> ScrollableState> {
    val scene = Scene(visibleActivity())
    var current: ScrollableState? = null
    scene.activity.setContent {
      val s = rememberScrollableState { it }
      current = s
      scene.scope = rememberCoroutineScope()
      Box {
        observe(s)
        // Un contenuto che non deve ricomporsi: `SideEffect` gira a ogni ricomposizione di questa lambda.
        SideEffect { scene.recompositions++ }
        Text(if (readInContent && s.isScrollInProgress) "scorre" else "fermo")
      }
    }
    settle(scene.activity)
    return scene to { checkNotNull(current) }
  }

  /** Tiene lo stato «in corso» finché [release] non si completa: come un dito o un lancio che non finiscono. */
  private fun hold(scene: Scene, state: ScrollableState, release: CompletableDeferred<Unit>) {
    scene.scope.launch { state.scroll { release.await() } }
    idle()
  }

  private fun scrolling(scene: Scene): Boolean = FluidGlassResources.get(app).renderState(scene.window).scrolling

  @Test fun `mentre lo stato scorre il vetro e' in moto, finito il segnale si toglie`() {
    val (scene, state) = stage { FluidObserveGlassScroll(it) }
    assertFalse("fermo: nessun segnale", scrolling(scene))
    val release = CompletableDeferred<Unit>()
    hold(scene, state(), release)
    assertTrue("lo stato scorre", state().isScrollInProgress)
    assertTrue("il vetro e' in moto", scrolling(scene))
    release.complete(Unit)
    idle()
    assertFalse("scorrimento finito", state().isScrollInProgress)
    assertFalse("il segnale e' tolto", scrolling(scene))
  }

  @Test fun `la lettura di isScrollInProgress non ricompone il contenuto`() {
    val (scene, state) = stage { FluidObserveGlassScroll(it) }
    val before = scene.recompositions
    assertEquals("il contenuto si e' composto una volta", 1, before)
    val release = CompletableDeferred<Unit>()
    hold(scene, state(), release)
    assertTrue(scrolling(scene))
    release.complete(Unit)
    idle()
    assertFalse(scrolling(scene))
    assertEquals("nessuna ricomposizione del contenuto durante lo scorrimento", before, scene.recompositions)
  }

  @Test fun `controllo - leggere lo stato nel contenuto lo ricompone, e la prova se ne accorge`() {
    // Senza FluidObserveGlassScroll, con la lettura nel chiamante: il contenuto si ricompone a ogni cambio. Se questa
    // prova passasse con 1, la prova sopra non misurerebbe niente.
    val (scene, state) = stage(readInContent = true) { }
    val release = CompletableDeferred<Unit>()
    hold(scene, state(), release)
    release.complete(Unit)
    idle()
    assertTrue("il contenuto che legge lo stato si e' ricomposto: ${scene.recompositions}", scene.recompositions > 1)
  }

  @Test fun `due osservatori sullo stesso gesto fanno un segnale solo e lo tolgono insieme`() {
    val (scene, state) = stage { FluidObserveGlassScroll(it); FluidObserveGlassScroll(it) }
    val release = CompletableDeferred<Unit>()
    hold(scene, state(), release)
    assertTrue(scrolling(scene))
    release.complete(Unit)
    idle()
    assertFalse("finito il gesto nessun segnale resta appeso", scrolling(scene))
  }

  @Test fun `la versione per LazyListState, quella di FluidScreen, resta e fa lo stesso`() {
    val scene = Scene(visibleActivity())
    lateinit var list: LazyListState
    scene.activity.setContent {
      list = rememberLazyListState()
      scene.scope = rememberCoroutineScope()
      Box {
        ObserveGlassScroll(list)
        SideEffect { scene.recompositions++ }
        // Senza una lista che si misura, `LazyListState.scroll` aspetta il primo layout e non parte.
        LazyColumn(state = list, modifier = Modifier.size(200.dp)) { items(40) { Text("riga $it") } }
      }
    }
    settle(scene.activity)
    val release = CompletableDeferred<Unit>()
    hold(scene, list, release)
    assertTrue(scrolling(scene))
    release.complete(Unit)
    idle()
    assertFalse(scrolling(scene))
    assertEquals("nessuna ricomposizione del contenuto", 1, scene.recompositions)
  }

  @Test fun `serve anche a una griglia`() {
    val scene = Scene(visibleActivity())
    lateinit var grid: LazyGridState
    scene.activity.setContent {
      grid = rememberLazyGridState()
      scene.scope = rememberCoroutineScope()
      Box {
        FluidObserveGlassScroll(grid)
        LazyVerticalGrid(GridCells.Fixed(2), state = grid, modifier = Modifier.size(200.dp)) { items(80) { Text("cella $it") } }
      }
    }
    settle(scene.activity)
    val release = CompletableDeferred<Unit>()
    hold(scene, grid, release)
    assertTrue("la griglia scorre", grid.isScrollInProgress)
    assertTrue(scrolling(scene))
    release.complete(Unit)
    idle()
    assertFalse(scrolling(scene))
  }
}
