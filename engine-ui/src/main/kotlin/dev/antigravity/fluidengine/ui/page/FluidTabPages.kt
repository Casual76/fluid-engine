/*
 * Le pagine delle schede di una tab bar, tenute vive (4.0, M5 del movimento, scelte di Alessio del 28/11).
 *
 * Il difetto che chiude: a ogni tocco su una scheda la pagina si componeva da zero, e per 100–190 ms il telefono non
 * disegnava niente (F1B.0, difetto 5; di nuovo il 28/11, «la pillola salta alla fine»). La regola per le app c'era («le
 * pagine delle schede restano vive o precomposte», `regole.md`), l'aiuto dell'engine no: due pagine composte
 * registravano tutte e due il fondale della barra, e la galleria per questo pagava lo stallo.
 */
package dev.antigravity.fluidengine.ui.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.MotionDurationScale
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalCoveredGlassView
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import kotlin.coroutines.coroutineContext
import kotlin.math.sign

/**
 * Le pagine delle schede di una tab bar, **tenute vive** (4.0): una pagina già visitata resta composta, col suo stato e
 * le sue liste, e tornarci non la ricostruisce. Al tocco su una scheda la pagina cambia **subito**, come in iOS, e la
 * bolla della tab bar viaggia insieme: senza una pagina da costruire non c'è un fotogramma lungo che le tagli l'arrivo.
 *
 * ```kotlin
 * FluidTabPages(selected = route) { key ->
 *   when (key) { "oggi" -> OggiScreen(); "raccolta" -> RaccoltaScreen(); else -> CercaScreen() }
 * }
 * ```
 *
 * Una pagina nascosta è composta e misurata ma **non posata**: non si disegna (il suo vetro non cattura niente), non
 * prende tocchi, è fuori dall'albero di TalkBack, il suo ciclo di vita resta a `CREATED`, non è «davanti»
 * (`LocalFluidRouteFront`), e la sua `FluidScreen` non offre il proprio fondale alla barra: è il vincolo per cui prima
 * non si poteva, perché due pagine composte lo registravano tutte e due. Lo stato salvabile di ogni pagina (le chiavi
 * che si salvano in un `Bundle`) sopravvive anche alla ricreazione dell'attività.
 *
 * Il costo è la memoria delle pagine visitate, e il lavoro di quelle che nascoste continuano a muoversi da sole: una
 * pagina con un'animazione infinita la ferma quando non è davanti, come sotto un host di pagine.
 *
 * Non è un host di pagine: niente pila, niente back. Una scheda con le sue pagine sopra mette qui le schede (e, se vuole,
 * anche le pagine che le coprono, con [keepAlive] che tiene vive solo le schede), oppure un [FluidPageHost] per scheda.
 *
 * @param selected la chiave della pagina in vista. Deve restare uguale (`equals`) fra una composizione e l'altra.
 * @param modifier il posto delle pagine.
 * @param keepAlive quali chiavi restano vive quando non sono in vista (di serie tutte). Una chiave che non resta viva
 *   esce di composizione appena non è più scelta, o finito il passo laterale.
 * @param step il cambio da `from` a `to`: `0` (di serie) è il cambio di iOS, in un fotogramma; `1` o `-1` è il **passo
 *   laterale** dell'engine fra schede, verso la fine o verso l'inizio della fila (la pagina che arriva viene da quel lato,
 *   opaca e sopra, per il 13% della larghezza; quella che esce va dall'altra parte dello stesso tanto e sfuma in 150 ms:
 *   `FluidMotion.PeerSlideFraction`, `DurationPeer`, `DurationPeerFadeOut`, come fra schede in `FluidPageHost`). È il
 *   passo delle app quando si cambia scheda lasciando una pagina aperta dentro un'altra. Col movimento ridotto il cambio
 *   è sempre in un fotogramma.
 * @param content la pagina di una chiave, anche di una che sta uscendo col passo.
 */
@Composable
fun <K : Any> FluidTabPages(
  selected: K,
  modifier: Modifier = Modifier,
  keepAlive: (K) -> Boolean = { true },
  step: (from: K, to: K) -> Int = { _, _ -> 0 },
  content: @Composable (K) -> Unit,
) {
  val holder = rememberSaveableStateHolder()
  val pages = remember { FluidTabPagesState<K>() }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val layoutSign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
  val parentFront = LocalFluidRouteFront.current
  val view = LocalView.current

  // Il cambio si decide qui, in composizione: la pagina che arriva col passo deve stare al suo 13% già nel primo
  // fotogramma in cui c'è. Campi semplici, scritti e letti in questa stessa composizione; la fine del passo ricompone
  // con [FluidTabPagesState.ended].
  pages.ended
  val last = pages.current
  if (last != null && last != selected) {
    val direction = if (reduced) 0 else step(last, selected).sign
    pages.leaving = if (direction != 0) last else null
    pages.direction = direction * layoutSign
    pages.clock = if (direction != 0) FluidTabPagesClock() else null
  }
  pages.current = selected
  if (keepAlive(selected) && selected !in pages.visited) pages.visited += selected
  val leaving = pages.leaving
  pages.visited.removeAll { it != selected && it != leaving && !keepAlive(it) }

  val clock = pages.clock
  if (clock != null) LaunchedEffect(clock) {
    // Il tempo del passo, sommato fotogramma per fotogramma. I primi passi hanno il tetto del piano
    // (`PlaneFirstStepMillis`): un fotogramma lungo alla partenza (la pagina che arriva alla prima visita) è tempo perso,
    // non moto saltato.
    var previous = -1L
    var elapsed = 0f
    var steps = 0
    do {
      withFrameNanos { frame ->
        if (previous >= 0L) {
          var delta = (frame - previous).coerceAtLeast(0L) / 1_000_000f
          if (steps < FluidMotion.PlaneFirstSteps) delta = delta.coerceAtMost(FluidMotion.PlaneFirstStepMillis.toFloat())
          elapsed += delta
          steps++
        }
        previous = frame
      }
      val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
      clock.time = if (scale > 0f) (elapsed / (FluidMotion.DurationPeer * scale)).coerceIn(0f, 1f) else 1f
    } while (clock.time < 1f)
    if (pages.clock === clock) {
      pages.leaving = null
      pages.clock = null
      pages.ended++
    }
  }

  val composed = (pages.visited + listOfNotNull(leaving, selected)).distinct()
  // Lo stato salvato di una pagina che non resta viva se ne va con lei: riaperta, riparte da capo.
  SideEffect {
    for (gone in pages.composed) if (gone !in composed) holder.removeState(gone)
    pages.composed = composed
  }

  Box(modifier) {
    for (page in composed) {
      val role = when (page) {
        selected -> TabPageRole.Shown
        leaving -> TabPageRole.Leaving
        else -> TabPageRole.Hidden
      }
      key(page) {
        TabPageSlot(page, role, pages, parentFront, view, holder, content)
      }
    }
  }
}

private enum class TabPageRole { Shown, Leaving, Hidden }

/** Il tempo del passo laterale, 0..1 (lineare): letto in disegno dai due strati. */
@Stable
private class FluidTabPagesClock {
  var time by mutableFloatStateOf(0f)
}

@Stable
private class FluidTabPagesState<K : Any> {
  var current: K? = null
  val visited = mutableListOf<K>()
  var leaving: K? = null
  var direction = 0
  var clock: FluidTabPagesClock? = null
  var ended by mutableIntStateOf(0)
  var composed: List<K> = emptyList()
}

@Composable
private fun <K : Any> TabPageSlot(
  page: K,
  role: TabPageRole,
  pages: FluidTabPagesState<K>,
  parentFront: State<Boolean>,
  view: android.view.View,
  holder: SaveableStateHolder,
  content: @Composable (K) -> Unit,
) {
  val hidden = role == TabPageRole.Hidden
  val shown = role == TabPageRole.Shown
  val signals = LocalRouteMotionSignals.current
  val front = remember(parentFront, shown) { derivedStateOf { shown && parentFront.value } }
  Box(
    Modifier
      .fillMaxSize()
      // Chi arriva sta sopra, opaco: chi esce si vede solo nella striscia che l'altro non copre ancora.
      .zIndex(if (shown) 2f else if (role == TabPageRole.Leaving) 1f else 0f)
      .then(
        if (hidden) {
          Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            // Misurata e non posata: non si disegna e non prende tocchi (come la pagina preparata di `FluidPageHost`).
            layout(placeable.width, placeable.height) { }
          }
        } else {
          Modifier.graphicsLayer {
            val clock = pages.clock ?: return@graphicsLayer
            val time = clock.time
            val (arriving, departing, fade) = FluidPageMotion.peerFrame(
              time, FluidMotion.EaseEmphasized.transform(time), size.width, pages.direction,
            )
            if (shown) {
              translationX = arriving
              // Due pagine si attraversano: il vetro scende come in uno scorrimento veloce, come fra schede nell'host.
              if (time < 1f) signals.markMoving()
            } else {
              translationX = departing
              alpha = fade
            }
          }
        },
      )
      .then(
        if (role == TabPageRole.Leaving) {
          Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
              while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
          }
        } else {
          Modifier
        },
      )
      .then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
  ) {
    CompositionLocalProvider(
      LocalFluidPagePreparing provides (!shown || LocalFluidPagePreparing.current),
      LocalCoveredGlassView provides (if (hidden) view else LocalCoveredGlassView.current),
      LocalFluidRouteFront provides front,
    ) {
      CappedLifecycle(capped = hidden) {
        val registry = LocalSaveableStateRegistry.current
        if (registry == null || registry.canBeSaved(page)) {
          holder.SaveableStateProvider(page) { content(page) }
        } else {
          content(page)
        }
      }
    }
  }
}
