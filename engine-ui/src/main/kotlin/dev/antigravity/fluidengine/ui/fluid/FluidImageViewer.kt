package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.SemanticsModifierNode
import androidx.compose.ui.node.invalidateSemantics
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluid.viewer.LocalViewerPage
import dev.antigravity.fluidengine.ui.fluid.viewer.rememberViewerPage
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Il visualizzatore di immagini (3.0, fase 12c). Tre app ne avevano uno, tutti dentro un `Dialog` di
// piattaforma: `ImageViewer` di PampAI (pizzico e doppio tocco, un tocco chiude), `PhotoViewer` di Codex e
// `ZoomableMedia` di MyCloud (lo zoom dentro un pager). Nessuno dei tre aveva i limiti del pan —
// l'immagine si poteva spingere fuori dallo schermo —, e tutti e tre passavano il dito al pager o al
// congedo con la regola «se non e' zoomato, non consumo» scritta a mano e in modo diverso.

/**
 * I conti dello zoom, puri e provati (`FluidZoomTest`): quanto si puo' ingrandire, dove l'immagine si
 * puo' spingere, dove si deve spostare per tenere fermo il punto che si pizzica.
 *
 * Il sistema di riferimento e' **il centro del contenitore**: l'immagine, a scala 1, e' centrata, e la
 * posizione di un suo punto `q` (rispetto al centro) e' `scala * q + traslazione`. E' lo stesso modo in cui un
 * `graphicsLayer` scala (attorno al centro) e trasla (dopo la scala): i numeri di qui sono quelli che il layer
 * usa, senza una conversione in mezzo.
 */
object FluidZoom {

  /** Piu' piccola di cosi' l'immagine non va: a scala 1 sta tutta nel contenitore. */
  const val MinScale: Float = 1f

  /** Quanto si puo' ingrandire, di serie: quattro volte l'immagine adattata al contenitore. */
  const val DefaultMaxScale: Float = 4f

  /** Dove porta un doppio tocco, partendo da scala 1. */
  const val DoubleTapScale: Float = 2.5f

  /** Sotto questa differenza da 1 l'immagine non e' "ingrandita": un pizzico lasciato a 1,004 non toglie il dito al pager. */
  private const val ZoomedEpsilon = 0.01f

  fun isZoomed(scale: Float): Boolean = scale > MinScale + ZoomedEpsilon

  /** La scala tenuta fra [MinScale] e [maxScale] (mai sotto 1, anche se qualcuno passa un massimo minore). */
  fun clampScale(scale: Float, maxScale: Float = DefaultMaxScale): Float =
    scale.coerceIn(MinScale, max(MinScale, maxScale))

  /**
   * La taglia a cui l'immagine sta, a scala 1, dentro [container] **adattata** (tutta visibile, senza
   * tagliare): da qui si vede quanto e' grande davvero, e quindi fin dove si puo' spingere.
   *
   * Senza il rapporto d'aspetto ([aspectRatio] nullo o non positivo) l'immagine e' il contenitore intero: i
   * limiti sono quelli del riquadro, e un'immagine piu' stretta lascia le sue bande vuote spingibili. E'
   * il caso di chi non sa le misure del contenuto, e il motivo per cui si possono passare.
   */
  fun fitSize(container: Size, aspectRatio: Float?): Size {
    if (aspectRatio == null || aspectRatio <= 0f || container.width <= 0f || container.height <= 0f) return container
    val containerRatio = container.width / container.height
    return if (aspectRatio > containerRatio) {
      Size(container.width, container.width / aspectRatio)
    } else {
      Size(container.height * aspectRatio, container.height)
    }
  }

  /**
   * Di quanto si puo' spingere l'immagine, per asse: quanto la sua taglia in scala eccede il contenitore,
   * diviso due (la meta' per lato). **Zero** se in scala sta ancora dentro: un'immagine piu' piccola del
   * contenitore resta al centro, non si porta in un angolo.
   */
  fun maxPan(container: Size, content: Size, scale: Float): Offset = Offset(
    x = max(0f, (content.width * scale - container.width) / 2f),
    y = max(0f, (content.height * scale - container.height) / 2f),
  )

  /** [pan] tenuto dentro [maxPan]: l'immagine non lascia mai uno spazio vuoto fra il suo bordo e quello dello schermo. */
  fun clampPan(pan: Offset, container: Size, content: Size, scale: Float): Offset {
    val limit = maxPan(container, content, scale)
    // `+ 0f`: con un limite zero `coerceIn(-0f, 0f)` puo' tornare -0f, che non e' lo stesso `Offset` di zero.
    return Offset(pan.x.coerceIn(-limit.x, limit.x) + 0f, pan.y.coerceIn(-limit.y, limit.y) + 0f)
  }

  /**
   * La traslazione nuova quando la scala passa da [scale] a [newScale] **tenendo fermo il punto [focal]**
   * (rispetto al centro): il punto dell'immagine sotto le dita resta sotto le dita. E' la ragione per cui un
   * pizzico ingrandisce *li'* e non verso il centro. Il punto fermo `q = (focal - pan) / scale` va a
   * `focal = newScale * q + newPan`, quindi `newPan = focal - (newScale / scale) * (focal - pan)`.
   */
  fun zoomAbout(scale: Float, pan: Offset, newScale: Float, focal: Offset): Offset {
    if (scale <= 0f) return pan
    val ratio = newScale / scale
    return Offset(focal.x - ratio * (focal.x - pan.x), focal.y - ratio * (focal.y - pan.y))
  }

  /** Dove porta un doppio tocco: da ingrandita torna a 1, da 1 va a [tapScale] (mai oltre [maxScale]). */
  fun doubleTapTarget(
    scale: Float,
    maxScale: Float = DefaultMaxScale,
    tapScale: Float = DoubleTapScale,
  ): Float = if (isZoomed(scale)) MinScale else clampScale(tapScale, maxScale)

  /**
   * Il livello dopo [scale] per i comandi a gradini (le azioni per TalkBack, la tastiera): 1, [DoubleTapScale],
   * [maxScale]. Ingrandire da un livello va al successivo, ridurre al precedente; dagli estremi non si muove.
   */
  fun step(scale: Float, zoomIn: Boolean, maxScale: Float = DefaultMaxScale): Float {
    val levels = listOf(MinScale, clampScale(DoubleTapScale, maxScale), clampScale(maxScale, maxScale)).distinct()
    return if (zoomIn) {
      levels.firstOrNull { it > scale + ZoomedEpsilon } ?: levels.last()
    } else {
      levels.lastOrNull { it < scale - ZoomedEpsilon } ?: levels.first()
    }
  }
}

/**
 * Lo stato dello zoom di un'immagine: la scala e lo spostamento, e come cambiano.
 *
 * Uno per immagine ([rememberFluidZoomState]). La scala e lo spostamento sono stato di snapshot e si leggono
 * nel `layerBlock` di [fluidZoomable]: il pizzico non ricompone niente.
 */
@Stable
class FluidZoomState internal constructor(
  /** L'ingrandimento massimo. */
  val maxScale: Float,
  private val scope: CoroutineScope,
  private val reducedMotion: () -> Boolean,
) {
  var scale: Float by mutableFloatStateOf(FluidZoom.MinScale)
    private set
  var panX: Float by mutableFloatStateOf(0f)
    private set
  var panY: Float by mutableFloatStateOf(0f)
    private set

  /** La taglia del contenitore: la scrive [fluidZoomable] a ogni misura. */
  internal var containerSize: Size = Size.Zero

  /** Il rapporto d'aspetto del contenuto, se lo si conosce; vedi [FluidZoom.fitSize]. */
  internal var contentAspectRatio: Float? = null

  /**
   * R39 · A11-E24 · Ciò che TalkBack deve trovare sullo strato dello zoom ([fluidZoomLayer]): lo scrive [fluidZoomInput].
   * Null quando il nodo per TalkBack è un altro (le pagine di [FluidImageViewer]).
   */
  internal var a11y by mutableStateOf<FluidZoomA11y?>(null)

  /** R39 · A11-E24 · Quanti strati [fluidZoomLayer] ha questo zoom: con uno strato, le azioni stanno lì. */
  internal var layers by mutableIntStateOf(0)

  private var animation: Job? = null

  val isZoomed: Boolean get() = FluidZoom.isZoomed(scale)

  private val contentSize: Size get() = FluidZoom.fitSize(containerSize, contentAspectRatio)

  /** Torna a scala 1, senza animazione: per un'immagine che esce di scena. */
  fun reset() {
    animation?.cancel()
    scale = FluidZoom.MinScale
    panX = 0f
    panY = 0f
  }

  /**
   * Applica un passo del gesto: [zoom] (fattore) e [pan] (spostamento delle dita) attorno a [focal]
   * (rispetto al centro). Vero se qualcosa si e' mosso: chi legge il gesto lo consuma solo allora.
   */
  internal fun transformBy(zoom: Float, pan: Offset, focal: Offset): Boolean {
    animation?.cancel()
    val newScale = FluidZoom.clampScale(scale * zoom, maxScale)
    val anchored = FluidZoom.zoomAbout(scale, Offset(panX, panY), newScale, focal) + pan
    val clamped = FluidZoom.clampPan(anchored, containerSize, contentSize, newScale)
    val moved = newScale != scale || clamped.x != panX || clamped.y != panY
    scale = newScale
    panX = clamped.x
    panY = clamped.y
    return moved
  }

  /**
   * Porta la scala a [target] tenendo fermo il punto [focal]: un doppio tocco, un gradino. Con le animazioni
   * ridotte arriva subito; altrimenti una molla critica (un'immagine che ingrandisce non rimbalza).
   */
  fun zoomTo(target: Float, focal: Offset = Offset.Zero) {
    animation?.cancel()
    val startScale = scale
    val startPan = Offset(panX, panY)
    val end = FluidZoom.clampScale(target, maxScale)
    val apply = { progress: Float ->
      val s = startScale + (end - startScale) * progress
      val pan = FluidZoom.clampPan(
        FluidZoom.zoomAbout(startScale, startPan, s, focal),
        containerSize,
        contentSize,
        s,
      )
      scale = s
      panX = pan.x
      panY = pan.y
    }
    if (reducedMotion()) {
      apply(1f)
      return
    }
    animation = scope.launch {
      animate(0f, 1f, animationSpec = FluidMotion.snappy()) { value, _ -> apply(value) }
    }
  }

  /** Il doppio tocco: da ingrandita torna a 1, da 1 va a [FluidZoom.DoubleTapScale], attorno al punto toccato. */
  internal fun toggleAt(focal: Offset) = zoomTo(FluidZoom.doubleTapTarget(scale, maxScale), focal)

  /** Un gradino di zoom (azioni per TalkBack): attorno al centro. */
  internal fun stepZoom(zoomIn: Boolean) = zoomTo(FluidZoom.step(scale, zoomIn, maxScale))
}

/** Lo stato dello zoom di un'immagine. */
@Composable
fun rememberFluidZoomState(maxScale: Float = FluidZoom.DefaultMaxScale): FluidZoomState {
  val scope = rememberCoroutineScope()
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val currentReduced by rememberUpdatedState(reduced)
  return remember(maxScale, scope) { FluidZoomState(maxScale, scope) { currentReduced } }
}

/**
 * Rende ingrandibile quello che il modificatore avvolge: pizzico, doppio tocco, spostamento limitato al
 * contenuto.
 *
 * **Di chi e' il dito.** E' la parte che i tre visualizzatori delle app sbagliavano:
 *
 *  - a **scala 1 con un dito solo** non consuma niente: lo scorrimento laterale e' del pager, quello verso il
 *    basso e' del congedo (il foglio che segue il dito);
 *  - con **due dita** consuma sempre: un pizzico e' dell'immagine e di nessun altro;
 *  - da **ingrandita** con un dito sposta l'immagine, e consuma il gesto solo se l'immagine si e' mossa — o se
 *    e' verticale, perche' un'immagine ingrandita non si chiude trascinando giu' per sbaglio: al bordo laterale
 *    il resto del gesto passa al pager, e si cambia pagina.
 *
 * Il doppio tocco alterna 1 e [FluidZoom.DoubleTapScale] attorno al punto toccato, e un tocco solo va a [onTap] se
 * c'e'. Dopo un pizzico o uno spostamento l'immagine non lascia mai un vuoto fra il suo bordo e quello del
 * contenitore ([FluidZoom.clampPan]).
 *
 * **Accessibilita'**: due azioni, «Ingrandisci» e «Riduci» ([FluidImageViewerStrings]), a gradini, e lo
 * zoom come stato («Zoom 250%»), con il nome [contentDescription] se c'è (R39 · A11-E24). TalkBack si ferma su un nodo
 * che parla e **non** su un contenitore grande quanto la finestra con dei figli: su un'immagine a tutto schermo con
 * dentro altri nodi, dai un nome e lascia un nodo che parla (o usa [FluidImageViewer], che ha già il suo).
 *
 * Va messo su un nodo che ha le misure del contenitore (il contenuto, dentro, e' adattato).
 *
 * @param contentAspectRatio larghezza su altezza del contenuto, se si sa: i limiti dello spostamento
 *   seguono l'immagine e non il riquadro. Nullo: il riquadro intero.
 * @param contentDescription R39 · A11-E24: il nome del nodo dello zoom per TalkBack (il nome del file, «Foto»…); null
 *   come prima, senza nome.
 */
@Composable
fun Modifier.fluidZoomable(
  state: FluidZoomState,
  contentAspectRatio: Float? = null,
  enabled: Boolean = true,
  onTap: (() -> Unit)? = null,
  strings: FluidImageViewerStrings = LocalFluidLabels.current.viewer.imageViewer,
  contentDescription: String? = null,
): Modifier {
  return fluidZoomInput(state, contentAspectRatio, enabled, onTap, strings, contentDescription = contentDescription,
    defaultName = false).fluidZoomLayer(state)
}

/** R39 · A11-E24: la firma di prima, senza `contentDescription`, per chi è compilato contro la R38. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun Modifier.fluidZoomable(
  state: FluidZoomState,
  contentAspectRatio: Float? = null,
  enabled: Boolean = true,
  onTap: (() -> Unit)? = null,
  strings: FluidImageViewerStrings = LocalFluidLabels.current.viewer.imageViewer,
): Modifier = fluidZoomable(state, contentAspectRatio, enabled, onTap, strings, contentDescription = null)

/** R39 · A11-E24 · Il nome, le parole e se le azioni ci sono: ciò che TalkBack trova sul nodo dello zoom. */
@Immutable
internal class FluidZoomA11y(val strings: FluidImageViewerStrings, val enabled: Boolean, val name: String?)

/** R39 · A11-E24 · Il nome, lo stato e le due azioni dello zoom su questo nodo. */
private fun SemanticsPropertyReceiver.zoomSemantics(state: FluidZoomState, a11y: FluidZoomA11y) {
  a11y.name?.let { contentDescription = it }
  stateDescription = a11y.strings.zoomState((state.scale * 100f).roundToInt())
  if (a11y.enabled) {
    customActions = listOf(
      CustomAccessibilityAction(a11y.strings.zoomIn) { state.stepZoom(zoomIn = true); true },
      CustomAccessibilityAction(a11y.strings.zoomOut) { state.stepZoom(zoomIn = false); true },
    )
  }
}

/**
 * Keep player controls outside the scaled layer while sharing the image gesture recognizer.
 *
 * R39 · A11-E24 · **Dove stanno le azioni di TalkBack.** Con uno strato [fluidZoomLayer] (la foto del visore dei file)
 * il nome, lo stato e le azioni stanno sullo strato: è grande quanto la foto, non quanto la finestra, e TalkBack ci si
 * ferma. Senza strato restano su questo nodo, come prima. Con [describe] falso non stanno né qui né sullo strato: le
 * mette chi chiama su un nodo suo ([FluidZoomA11yNode], le pagine di [FluidImageViewer]).
 *
 * @param contentDescription il nome; null con [defaultName] vuol dire «Foto» per una foto ([immediateTap] falso) e
 *   nessun nome per un video.
 */
@Composable
internal fun Modifier.fluidZoomInput(
  state: FluidZoomState, contentAspectRatio: Float?, enabled: Boolean = true,
  onTap: (() -> Unit)? = null, strings: FluidImageViewerStrings = LocalFluidLabels.current.viewer.imageViewer,
  immediateTap: Boolean = false, describe: Boolean = true, contentDescription: String? = null,
  defaultName: Boolean = true,
): Modifier {
  state.contentAspectRatio = contentAspectRatio
  val haptics = rememberFluidHaptics()
  val currentOnTap by rememberUpdatedState(onTap)
  val hasTap = onTap != null
  val photo = fluidZoomWords().photo
  val name = contentDescription ?: if (defaultName && !immediateTap) photo else null
  val a11y = remember(strings, enabled, name) { FluidZoomA11y(strings, enabled, name) }
  SideEffect { state.a11y = if (describe) a11y else null }
  return this
    .onSizeChanged { state.containerSize = Size(it.width.toFloat(), it.height.toFloat()) }
    .semantics {
      // Con uno strato le tiene lo strato (vedi sopra); qui solo se lo strato non c'è.
      if (describe && state.layers == 0) zoomSemantics(state, a11y)
    }
    // I gesti fuori dal layer, nelle coordinate del contenitore: dentro il layer ingrandito il dito, visto
    // dall'immagine, correrebbe a una velocita' diversa da quella a cui si muove sullo schermo.
    .then(
      if (enabled) {
        Modifier
          .pointerInput(state, hasTap, immediateTap) {
            val doubleTap: (Offset) -> Unit = { at ->
              haptics.play(FluidHapticEvent.Tap)
              state.toggleAt(Offset(at.x - size.width / 2f, at.y - size.height / 2f))
            }
            if (immediateTap) {
              // Video transport reacts at release. A double tap restores the original visibility
              // on the second release and uses the same zoom as an image.
              detectTapGestures(onDoubleTap = doubleTap, onPress = {
                if (tryAwaitRelease()) currentOnTap?.invoke()
              })
            } else {
              detectTapGestures(onDoubleTap = doubleTap, onTap = if (hasTap) ({ _: Offset -> currentOnTap?.invoke() }) else null)
            }
          }
          .pointerInput(state) { zoomGesture(state) }
      } else {
        Modifier
      },
    )
}

internal fun Modifier.fluidZoomLayer(state: FluidZoomState): Modifier = graphicsLayer {
  scaleX = state.scale
  scaleY = state.scale
  translationX = state.panX
  translationY = state.panY
}.then(FluidZoomLayerElement(state))

/**
 * R39 · A11-E24 · Lo strato dello zoom per TalkBack: si conta in [FluidZoomState.layers] finché è attaccato, e porta il
 * nome, lo stato e le azioni che [fluidZoomInput] gli lascia ([FluidZoomState.a11y]). Le letture stanno nella semantica:
 * lo zoom che cambia la ricalcola, non ricompone niente.
 */
private class FluidZoomLayerElement(private val state: FluidZoomState) : ModifierNodeElement<FluidZoomLayerNode>() {
  override fun create(): FluidZoomLayerNode = FluidZoomLayerNode(state)

  override fun update(node: FluidZoomLayerNode) = node.follow(state)

  override fun InspectorInfo.inspectableProperties() {
    name = "fluidZoomLayer"
  }

  override fun equals(other: Any?): Boolean = other is FluidZoomLayerElement && other.state === state

  override fun hashCode(): Int = System.identityHashCode(state)
}

private class FluidZoomLayerNode(private var state: FluidZoomState) : Modifier.Node(), SemanticsModifierNode {
  override fun onAttach() {
    state.layers++
  }

  override fun onDetach() {
    state.layers--
  }

  fun follow(next: FluidZoomState) {
    if (next === state) return
    if (isAttached) state.layers--
    state = next
    if (isAttached) state.layers++
    invalidateSemantics()
  }

  override fun SemanticsPropertyReceiver.applySemantics() {
    val a11y = state.a11y ?: return
    zoomSemantics(state, a11y)
  }
}

/**
 * R39 · A11-E24 · **Il nodo dello zoom per TalkBack**, sotto il contenuto di una pagina: una foglia grande quanto la
 * pagina con il nome ([name]), lo stato dello zoom e «Ingrandisci»/«Riduci». Una foglia che parla è un nodo su cui
 * TalkBack si ferma sempre, anche grande quanto la finestra e anche con la foto ingrandita: il contenitore della pagina,
 * con dei figli, non lo era mai. Sta sotto il contenuto, così l'esplorazione al tatto trova prima i nodi della pagina
 * (un tasto di un video, un'immagine col suo nome) e il dito resta del contenitore.
 */
@Composable
internal fun FluidZoomA11yNode(
  state: FluidZoomState,
  name: String?,
  strings: FluidImageViewerStrings,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  val a11y = remember(strings, enabled, name) { FluidZoomA11y(strings, enabled, name) }
  Box(modifier.semantics { zoomSemantics(state, a11y) })
}

/**
 * R39 · A11-E24 · Il nome di serie del nodo dello zoom: «Foto», «Foto 2 di 5». Dalle risorse dell'app (`values/`,
 * `values-it/`), come le altre parole del visore; nella lingua dell'engine se l'app ne ha scelta un'altra (F8.53).
 */
private class FluidZoomWords(val photo: String, val photoOf: (page: Int, count: Int) -> String) {
  companion object {
    val ByLanguage = FluidLanguageWords(
      { FluidZoomWords("Foto") { page, count -> "Foto $page di $count" } },
      { FluidZoomWords("Photo") { page, count -> "Photo $page of $count" } },
    )
  }
}

@Composable
private fun fluidZoomWords(): FluidZoomWords {
  val language = fluidLanguage()
  val context = LocalContext.current
  val resources = LocalResources.current
  val configuration = LocalConfiguration.current
  return remember(language, context, resources, configuration) {
    if (language != FluidLanguage.of(context)) {
      FluidZoomWords.ByLanguage.of(language)
    } else {
      FluidZoomWords(resources.getString(R.string.fluid_zoom_photo)) { page, count ->
        resources.getString(R.string.fluid_zoom_photo_of, page, count)
      }
    }
  }
}

/** Il nome di serie di una pagina di [FluidImageViewer]: «Foto» con un'immagine sola, «Foto 2 di 5» con più. */
@Composable
internal fun rememberImageViewerPageDescription(): (page: Int, pageCount: Int) -> String? {
  val words = fluidZoomWords()
  return remember(words) { { page: Int, count: Int -> if (count > 1) words.photoOf(page + 1, count) else words.photo } }
}

/** Il pizzico e lo spostamento: vedi [fluidZoomable] per di chi e' il dito. */
private suspend fun PointerInputScope.zoomGesture(state: FluidZoomState) {
  awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    do {
      val event = awaitPointerEvent()
      val cancelled = event.changes.any { it.isConsumed }
      if (!cancelled) {
        val fingers = event.changes.count { it.pressed }
        if (fingers >= 2 || state.isZoomed) {
          val zoom = event.calculateZoom()
          val pan = event.calculatePan()
          val centroid = event.calculateCentroid(useCurrent = true)
          val focal = if (centroid.isSpecified) {
            Offset(centroid.x - size.width / 2f, centroid.y - size.height / 2f)
          } else {
            Offset.Zero
          }
          val moved = state.transformBy(zoom, pan, focal)
          val verticalHold = fingers < 2 && abs(pan.y) >= abs(pan.x)
          if (moved || fingers >= 2 || verticalHold) {
            event.changes.forEach { if (it.positionChanged()) it.consume() }
          }
        }
      }
    } while (!cancelled && event.changes.any { it.pressed })
  }
}

/** Il titolo di serie: il contatore del visore («2 di 5», `FluidLabels.viewer.frame.counter`), solo con più immagini. */
@Composable
private fun rememberImageViewerTitle(): (page: Int, pageCount: Int) -> String? {
  val counter = LocalFluidLabels.current.viewer.frame.counter
  return remember(counter) { { page: Int, count: Int -> if (count > 1) counter(page + 1, count) else null } }
}

/**
 * Le parole del visualizzatore. **F8.53 · Di serie seguono la lingua del telefono** (i componenti le leggono da
 * `FluidLabels.viewer.imageViewer` in scope): italiano se e' italiano, altrimenti inglese. `FluidImageViewerStrings()`
 * resta l'italiano, [english] l'inglese, [of] quelle di una lingua.
 */
@Immutable
data class FluidImageViewerStrings(
  val zoomIn: String = "Ingrandisci",
  val zoomOut: String = "Riduci",
  val zoomState: (percent: Int) -> String = { "Zoom $it%" },
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidImageViewerStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidImageViewerStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidImageViewerStrings = ByLanguage.of(language)

    /** F8.49 (E-34) · Le stesse parole in inglese. */
    fun english(): FluidImageViewerStrings = FluidImageViewerStrings(
      zoomIn = "Zoom in", zoomOut = "Zoom out", zoomState = { "Zoom $it%" },
    )
  }
}

/**
 * Il visualizzatore di immagini a tutto schermo, **dentro l'host dei modali** dell'engine: una o piu'
 * immagini, pizzico e doppio tocco per ingrandire, spostamento limitato all'immagine, congedo trascinando
 * in giu'.
 *
 * Non carica niente: [page] e' l'immagine che l'app disegna (con Coil, con un `Bitmap`, un `Image` di
 * Compose), e il visualizzatore la ingrandisce e la sposta. Nessuna libreria di immagini nell'engine.
 *
 * **Il preset immagine dei visori (F6C.2).** Le pagine sono quelle del preset immagine di
 * [dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer]: lo stesso zoom, la stessa regola del dito, la pagina
 * lasciata che torna a scala 1. Dentro [page] valgono quindi anche
 * [dev.antigravity.fluidengine.ui.fluid.viewer.FluidAnimatedImage] (parte solo sulla pagina ferma),
 * [dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerZoom] per un visore a tasselli e
 * [dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerPageActive]. Resta una sovrapposizione: la rotta con
 * il ritorno alla miniatura, le barre al tocco e le informazioni è il telaio.
 *
 * **Dove sta e perche'.** E' un [FluidGlassModalPortal] nella presentazione `FullScreen`, e tutto cio' che e'
 * del modale arriva da li' invece di essere riscritto: il tasto indietro (anche predittivo), il fuoco, la
 * pagina dietro nascosta ai servizi di accessibilita', la chiusura con il tasto in alto, e il **congedo
 * trascinando in giu'**, in cui la pagina intera segue il dito e al rilascio parte dalla sua velocita' (si
 * chiude oltre i 110 dp o con una spinta, altrimenti torna con una molla). Il visualizzatore sta nello slot
 * dei tasti fermi, **non nel corpo**: il corpo di una pagina intera scorre, e un contenuto che deve
 * riempire lo spazio non ha un'altezza da scorrere — il piede ne ha una vera, quello che resta sotto la
 * barra.
 *
 * **Di chi e' il dito**: vedi [fluidZoomable]. A scala 1 il gesto verso il basso non e' dell'immagine, e il
 * foglio lo prende da solo; da ingrandita no, e un pizzico lasciato a meta' non chiude niente.
 *
 * **Quello che non fa**, e il perche': lo sfondo e' la pagina opaca dell'host (il tema; nera o del colore
 * dell'app con [background], dalla 3.0.1), e lo scurimento dietro **non** e' proporzionale al trascinamento. Il fondale di un modale pagina intera e' un
 * velo fisso, e una presentazione con uno sfondo che si schiarisce col dito vorrebbe un'aggiunta all'host
 * (`FluidGlassModal.kt`), non un giro qui. Senza un `FluidGlassModalHost` in scope non si apre e non va in
 * crash (e' la regola del portale).
 *
 * @param pageCount quante immagini; con piu' di una c'e' il pager e il titolo «2 di 5».
 * @param initialPage da quale partire, a ogni apertura.
 * @param onPageChange la pagina in cui ci si e' fermati.
 * @param title il titolo della barra per la pagina corrente (il contatore, di serie); nullo: nessun titolo.
 * @param maxScale l'ingrandimento massimo.
 * @param contentAspectRatio il rapporto d'aspetto dell'immagine di una pagina, se si sa: i limiti dello spostamento
 *   seguono l'immagine (vedi [FluidZoom.fitSize]).
 * @param background il fondo al posto della pagina del tema (3.0.1): `Color.Black` per le foto, come la
 *   galleria del telefono. Il titolo e la chiusura in cima prendono il colore che ci si legge sopra. Null: il
 *   tema.
 * @param pageDescription R39 · A11-E24: il nome della pagina `n` per TalkBack (il nome del file, una didascalia), che
 *   sta sul nodo dello zoom insieme allo stato e a «Ingrandisci»/«Riduci». Di serie «Foto», o «Foto 2 di 5» con più
 *   immagini; null: nessun nome (TalkBack legge solo lo zoom).
 * @param page l'immagine della pagina `n`: riempie il contenitore, e il visualizzatore la adatta.
 */
@Composable
fun FluidImageViewer(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  pageCount: Int = 1,
  initialPage: Int = 0,
  onPageChange: (page: Int) -> Unit = {},
  title: (page: Int, pageCount: Int) -> String? = rememberImageViewerTitle(),
  maxScale: Float = FluidZoom.DefaultMaxScale,
  contentAspectRatio: (page: Int) -> Float? = { null },
  strings: FluidImageViewerStrings = LocalFluidLabels.current.viewer.imageViewer,
  background: Color? = null,
  pageDescription: (page: Int, pageCount: Int) -> String? = rememberImageViewerPageDescription(),
  page: @Composable (page: Int) -> Unit,
) {
  if (pageCount <= 0) return
  val start = initialPage.coerceIn(0, pageCount - 1)
  val pagerState = rememberPagerState(initialPage = start, pageCount = { pageCount })
  val currentOnPageChange by rememberUpdatedState(onPageChange)

  // A ogni apertura si riparte dalla pagina chiesta: il pager e' del chiamante, e vive anche a visualizzatore chiuso.
  LaunchedEffect(visible, start) {
    if (visible && pagerState.currentPage != start) pagerState.scrollToPage(start)
  }
  LaunchedEffect(pagerState) {
    snapshotFlow { pagerState.settledPage }.collect { currentOnPageChange(it) }
  }

  FluidGlassModalPortal(
    visible = visible,
    onDismissRequest = onDismissRequest,
    presentation = FluidGlassModalPresentation.FullScreen,
    paneTitle = title(pagerState.currentPage, pageCount),
    pageColor = background,
    footer = {
      FluidImageViewerPager(
        pagerState = pagerState,
        maxScale = maxScale,
        contentAspectRatio = contentAspectRatio,
        strings = strings,
        pageDescription = pageDescription,
        modifier = modifier,
        page = page,
      )
    },
    content = {},
  )
}

/** R39 · A11-E24: la firma di prima, senza `pageDescription`, per chi è compilato contro la R38. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidImageViewer(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  pageCount: Int = 1,
  initialPage: Int = 0,
  onPageChange: (page: Int) -> Unit = {},
  title: (page: Int, pageCount: Int) -> String? = rememberImageViewerTitle(),
  maxScale: Float = FluidZoom.DefaultMaxScale,
  contentAspectRatio: (page: Int) -> Float? = { null },
  strings: FluidImageViewerStrings = LocalFluidLabels.current.viewer.imageViewer,
  background: Color? = null,
  page: @Composable (page: Int) -> Unit,
) = FluidImageViewer(
  visible, onDismissRequest, modifier, pageCount, initialPage, onPageChange, title, maxScale, contentAspectRatio,
  strings, background, rememberImageViewerPageDescription(), page,
)

@Composable
private fun FluidImageViewerPager(
  pagerState: androidx.compose.foundation.pager.PagerState,
  maxScale: Float,
  contentAspectRatio: (Int) -> Float?,
  strings: FluidImageViewerStrings,
  pageDescription: (page: Int, pageCount: Int) -> String?,
  modifier: Modifier,
  page: @Composable (Int) -> Unit,
) {
  HorizontalPager(
    state = pagerState,
    modifier = modifier.fillMaxSize(),
    key = { it },
  ) { index ->
    // La pagina del preset immagine del visore (F6C.2), la stessa del telaio: uno zoom per pagina che torna a
    // scala 1 quando la pagina si lascia, e il «ferma» che fa partire un'immagine animata solo qui.
    val pageScope = rememberViewerPage(pagerState, index, zoomable = true, bar = null, maxScale = maxScale)
    val zoom = pageScope.zoom
    // R39 · A11-E24: il dito resta del contenitore (lo zoom di `fluidZoomable`, diviso in due); il nome, lo stato e le
    // azioni stanno su una foglia sotto il contenuto, su cui TalkBack si ferma anche a tutto schermo e da ingrandita.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .fluidZoomInput(zoom, contentAspectRatio(index), strings = strings, describe = false),
      contentAlignment = Alignment.Center,
    ) {
      FluidZoomA11yNode(zoom, pageDescription(index, pagerState.pageCount), strings, Modifier.matchParentSize())
      Box(Modifier.matchParentSize().fluidZoomLayer(zoom), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalViewerPage provides pageScope) { page(index) }
      }
    }
  }
}
