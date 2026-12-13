package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidZoomState
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import kotlin.math.roundToInt

/*
 * R6 (scelta di Alessio del 30 novembre 2026) · La selezione del testo dei visori è una sola: quella di «Leggi testo»
 * (engine-viewer-ocr, F8.17), che ora usa anche il testo vero dei PDF (FluidPagesFeatures.kt, F8.31). Qui stanno i pezzi
 * comuni: le maniglie di iOS (la sbarra col pallino), il menu di vetro con «Copia», «Seleziona tutto» e «Condividi», e
 * il posto del menu, dentro l'immagine e dentro lo schermo. Spostati da `FluidLiveTextOverlay` senza cambiarne l'aspetto,
 * i numeri né i gesti; chi li usa tiene il suo modello del testo (le parole riconosciute, i caratteri del PDF).
 */

/** Le misure della selezione del testo dei visori ([drawFluidTextSelectionHandles], [FluidTextSelectionMenu]). */
object FluidTextSelectionDefaults {
  /** Quanto lontano dal centro di una maniglia il dito la prende ancora: 28 dp sullo schermo, a ogni zoom. */
  val HandleSlop: Dp = 28.dp

  /**
   * Il menu della selezione resta almeno 8 dp dentro l'immagine e lo schermo, e si sposta invece di tagliarsi: come il
   * menu di modifica di iOS, che sta sempre almeno 8 punti dentro lo schermo (dalle catture di Foto, fiducia media; R1).
   */
  val MenuEdgeMargin: Dp = 8.dp
}

/** Un capo della selezione: l'inizio (la maniglia in alto a sinistra) o la fine (in basso a destra). */
enum class FluidTextSelectionEdge { Start, End }

/**
 * I tag delle prove del menu della selezione: la capsula ([menu]) e le tre voci; null, nessun tag. Di serie [Default];
 * «Leggi testo» passa i suoi (`FluidLiveTextTags`).
 */
@Immutable
data class FluidTextSelectionMenuTags(val menu: String, val copy: String?, val selectAll: String?, val share: String?) {
  companion object {
    val Default = FluidTextSelectionMenuTags(
      menu = "fluid:selezione:menu", copy = "fluid:selezione:copia", selectAll = "fluid:selezione:tutto",
      share = "fluid:selezione:condividi",
    )
  }
}

/**
 * Le maniglie di iOS: una sbarra col pallino, all'inizio in alto ([startTop] → [startBottom], il lato sinistro del primo
 * pezzo) e alla fine in basso ([endTop] → [endBottom], il lato destro dell'ultimo), lungo il lato della riga (storto, se la
 * riga è storta in una foto). [scale] è la scala con cui il disegno sarà ingrandito (lo zoom del visore): la sbarra resta
 * di 2 dp e il pallino di 5 dp sullo schermo.
 */
fun DrawScope.drawFluidTextSelectionHandles(
  startTop: Offset,
  startBottom: Offset,
  endTop: Offset,
  endBottom: Offset,
  color: Color,
  scale: Float = 1f,
) {
  val bar = 2.dp.toPx() / scale
  val dot = 5.dp.toPx() / scale
  drawLine(color, startTop, startBottom, bar)
  drawCircle(color, dot, startTop + (startTop - startBottom).unit() * dot)
  drawLine(color, endTop, endBottom, bar)
  drawCircle(color, dot, endBottom + (endBottom - endTop).unit() * dot)
}

/**
 * Quale maniglia di [drawFluidTextSelectionHandles] sta sotto [position]: quella il cui centro (il mezzo della sbarra) è
 * entro [slop] dal dito, prima la fine e poi l'inizio; null se nessuna. Stesse coordinate delle maniglie.
 */
fun fluidTextSelectionHandleAt(
  position: Offset,
  startTop: Offset,
  startBottom: Offset,
  endTop: Offset,
  endBottom: Offset,
  slop: Float,
): FluidTextSelectionEdge? {
  val start = (startTop + startBottom) / 2f
  val end = (endTop + endBottom) / 2f
  return when {
    (position - end).getDistance() <= slop -> FluidTextSelectionEdge.End
    (position - start).getDistance() <= slop -> FluidTextSelectionEdge.Start
    else -> null
  }
}

/**
 * Il menu della selezione del testo («Copia», «Seleziona tutto», «Condividi»): una capsula di vetro sopra la selezione
 * [selected] (pixel del riquadro che lo contiene, l'immagine o la pagina), o sotto se sopra non c'è posto. Va messo
 * **dentro** quel riquadro, che riempie.
 *
 * - **Nel visore** sta nel livello dello schermo della pagina ([FluidViewerPageLayer], F7.33d): il suo vetro campiona la
 *   pagina del visore e non la foto stessa (sul Tab S9, dentro la foto, restava del tema sopra la carta bianca: 1,7:1).
 *   Resta almeno [FluidTextSelectionDefaults.MenuEdgeMargin] dentro lo schermo e segue lo zoom del visore.
 * - **Fuori dal visore** sta qui, alla stessa misura sullo schermo a ogni zoom (si rimpicciolisce quanto lo zoom
 *   ingrandisce, e quanto [contentScale]), almeno 8 dp dentro il riquadro e dentro lo schermo; in un riquadro più stretto
 *   del menu sta al centro (R1).
 *
 * @param contentScale la scala che il riquadro ha già oltre allo zoom del visore («Leggi testo»: la foto che fa posto ai
 *   comandi); letta nel disegno e nella posa.
 * @param tracking letto nella posa del menu: chi lo contiene in una lista che scorre (le pagine di un PDF) ci legge la
 *   posizione dello scorrimento, e il menu segue la selezione.
 */
@Composable
fun FluidTextSelectionMenu(
  selected: Rect,
  copy: String,
  selectAll: String,
  share: String,
  onCopy: () -> Unit,
  onSelectAll: () -> Unit,
  onShare: () -> Unit,
  contentScale: () -> Float = { 1f },
  tracking: (() -> Unit)? = null,
  tags: FluidTextSelectionMenuTags = FluidTextSelectionMenuTags.Default,
) {
  val zoom = currentFluidViewerZoom()
  // R38 · E-139: nel visore sigillato il menu ha solo «Seleziona tutto»: niente «Copia» e «Condividi». Letto qui, dove il
  // menu è chiesto: il livello dello schermo lo compone altrove.
  val sealed = currentFluidViewerSealed()
  // Il nodo del riquadro (grande quanto lui): da qui il livello dello schermo sa dove sta la selezione, zoom compreso.
  val anchor = remember { SelectionAnchor() }
  Box(Modifier.fillMaxSize().onPlaced { anchor.coordinates = it })
  val hosted = FluidViewerPageLayer {
    ScreenSelectionMenu(anchor, selected, zoom, tracking) {
      SelectionMenuRow(copy, selectAll, share, onCopy, onSelectAll, onShare, tags, sealed)
    }
  }
  if (hosted) return
  val top = selected.top
  val bottom = selected.bottom
  val center = (selected.left + selected.right) / 2f
  Layout(content = {
    // F7.33: un contenitore con un pezzo solo, come i tasti e le barre. Sopra la carta bianca in tema scuro il vetro passa
    // al chiaro e le voci al nero (Apple, HIG «Liquid Glass color»: i vetri piccoli girano col contenuto sotto).
    FluidGlassContainer(Modifier.graphicsLayer {
      // La misura sullo schermo resta la stessa a ogni zoom: il menu si rimpicciolisce quanto lo zoom ingrandisce.
      // R4: anche la scala con cui la foto fa posto ai comandi (`contentScale`).
      val s = 1f / ((zoom?.scale ?: 1f) * contentScale())
      scaleX = s; scaleY = s
    }) {
      SelectionMenuRow(copy, selectAll, share, onCopy, onSelectAll, onShare, tags, sealed)
    }
  }) { measurables, constraints ->
    val menu = measurables.first().measure(Constraints())
    layout(constraints.maxWidth, constraints.maxHeight) {
      tracking?.invoke()
      val scale = (zoom?.scale ?: 1f) * contentScale()
      val w = constraints.maxWidth.toFloat()
      val gap = 10.dp.toPx() / scale
      val visualH = menu.height / scale
      val above = top - gap - visualH
      // Il layer scala attorno al centro: la posizione si corregge di metà della differenza.
      val y = if (above >= 0f) above - (menu.height - visualH) / 2f else bottom + gap - (menu.height - visualH) / 2f
      // Il menu si vede largo visualW (il layer lo rimpicciolisce attorno al centro) e resta almeno MenuEdgeMargin dentro
      // l'immagine e dentro lo schermo: R1, dal tablet (sulla foto della lettera arrivava a 3 px dal bordo).
      val visualW = menu.width / scale
      val margin = FluidTextSelectionDefaults.MenuEdgeMargin.toPx() / scale
      val here = coordinates
      val root = here?.findRootCoordinates()
      // Lo schermo visto da qui, con lo zoom del visore: dove cadono i suoi due bordi nelle coordinate dell'immagine.
      val screenLeft = if (here != null && root != null) here.localPositionOf(root, Offset.Zero).x else Float.NEGATIVE_INFINITY
      val screenRight = if (here != null && root != null) here.localPositionOf(root, Offset(root.size.width.toFloat(), 0f)).x else Float.POSITIVE_INFINITY
      val lo = maxOf(margin, screenLeft + margin)
      val hi = minOf(w - margin, screenRight - margin) - visualW
      val visualLeft = if (hi >= lo) {
        (center - visualW / 2f).coerceIn(lo, hi)
      } else {
        // R1: più largo dell'immagine (uno scontrino lungo sul telefono): l'intervallo era vuoto e coerceIn faceva cadere
        // l'app alla prima parola selezionata. Al centro dell'immagine, e dentro lo schermo se ci sta.
        val middle = w / 2f - visualW / 2f
        val screenLo = screenLeft + margin
        val screenHi = screenRight - margin - visualW
        if (screenHi >= screenLo) middle.coerceIn(screenLo, screenHi) else middle
      }
      val x = visualLeft - (menu.width - visualW) / 2f
      menu.place(x.roundToInt(), y.roundToInt())
    }
  }
}

/** F7.33d · Il nodo dell'immagine sotto la selezione, posato in layout: il livello dello schermo ci misura la selezione. */
private class SelectionAnchor {
  /** Scritto a ogni posa dal filo principale (sempre lo stesso oggetto: ogni scrittura deve far riposare il menu). */
  var coordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
}

/** Le tre voci del menu nella sua capsula di vetro. */
@Composable
private fun SelectionMenuRow(
  copy: String,
  selectAll: String,
  share: String,
  onCopy: () -> Unit,
  onSelectAll: () -> Unit,
  onShare: () -> Unit,
  tags: FluidTextSelectionMenuTags,
  sealed: Boolean = false,
) {
  Row(Modifier.fluidGlass(shape = FluidCapsuleShape).padding(horizontal = 4.dp).testTag(tags.menu)) {
    if (!sealed) MenuItem(copy, tags.copy, onCopy)
    MenuItem(selectAll, tags.selectAll, onSelectAll)
    if (!sealed) MenuItem(share, tags.share, onShare)
  }
}

/**
 * F7.33d · Il menu nel livello dello schermo del visore: sopra la selezione [selected] (pixel del nodo [anchor]) se c'è
 * posto, se no sotto, e almeno [FluidTextSelectionDefaults.MenuEdgeMargin] dentro lo schermo. Segue lo zoom e lo
 * spostamento della foto ([zoom], letto nella posa) e lo scorrimento di chi lo contiene ([tracking]) senza scalare: è già
 * alla scala dello schermo.
 */
@Composable
private fun BoxScope.ScreenSelectionMenu(
  anchor: SelectionAnchor,
  selected: Rect,
  zoom: FluidZoomState?,
  tracking: (() -> Unit)?,
  row: @Composable () -> Unit,
) {
  Layout(content = {
    FluidGlassContainer { row() }
  }, modifier = Modifier.matchParentSize()) { measurables, constraints ->
    val menu = measurables.first().measure(Constraints())
    layout(constraints.maxWidth, constraints.maxHeight) {
      if (zoom != null) {
        // Letti qui: lo zoom cambia solo lo strato della foto, e il menu deve riposarsi con lui.
        zoom.scale
        zoom.panX
        zoom.panY
      }
      tracking?.invoke()
      val here = coordinates ?: return@layout
      val there = anchor.coordinates?.takeIf { it.isAttached } ?: return@layout
      val start = here.localPositionOf(there, selected.topLeft)
      val end = here.localPositionOf(there, selected.bottomRight)
      val gap = 10.dp.toPx()
      val margin = FluidTextSelectionDefaults.MenuEdgeMargin.toPx()
      val above = minOf(start.y, end.y) - gap - menu.height
      val y = if (above >= margin) above else maxOf(start.y, end.y) + gap
      val center = (start.x + end.x) / 2f
      val hi = constraints.maxWidth - margin - menu.width
      val x = if (hi >= margin) (center - menu.width / 2f).coerceIn(margin, hi) else (constraints.maxWidth - menu.width) / 2f
      menu.place(x.roundToInt(), y.roundToInt())
    }
  }
}

@Composable
private fun MenuItem(label: String, tag: String?, onClick: () -> Unit) {
  Box(Modifier.fluidPressable(onClick = onClick).then(if (tag != null) Modifier.testTag(tag) else Modifier)
    .padding(horizontal = 14.dp, vertical = 11.dp)) {
    // Il tema del lato del vetro (F7.33): dentro il contenitore `onSurface` è quello del tema a riposo e quello dell'altro
    // lato quando il vetro gira. Non `LocalContentColor`: dentro una foto il visore lo dà bianco anche in tema chiaro.
    Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
  }
}

/** La direzione di questo vettore, lunga 1 (zero se è zero). */
private fun Offset.unit(): Offset {
  val d = getDistance()
  return if (d > 0f) this / d else Offset.Zero
}
