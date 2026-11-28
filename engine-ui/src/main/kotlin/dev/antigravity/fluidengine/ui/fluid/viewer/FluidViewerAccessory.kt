package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop

// F8.17 · Gli agganci del testo nelle immagini (engine-viewer-ocr), senza che engine-ui sappia leggere niente: il posto
// dello schermo per l'accessorio di una pagina (il tasto di Testo attivo di VisionKit, in basso a destra sopra la fila
// dei comandi) e le capacità facoltative di una sorgente di pagine (il disegno sopra ogni pagina e la ricerca). Come
// FluidAudioSpeed e FluidPageNotes, un contratto che chi non lo implementa non vede.

/**
 * F8.17 · Un accessorio della pagina del visore, **nello spazio dello schermo**: non segue lo zoom né il pager, sta in
 * basso a destra sopra la fila dei comandi (come il tasto di Testo attivo e le azioni rapide di VisionKit,
 * `ImageAnalysisInteraction`) e si ritira con le barre al tocco. Lo chiama il contenuto di una pagina (dentro
 * `FluidViewerContent.Image.draw` o una pagina `Custom`); vale solo per la pagina ferma. Fuori dal visore non fa niente.
 */
@Composable
fun FluidViewerPageAccessory(content: @Composable BoxScope.() -> Unit) {
  val page = LocalViewerPage.current ?: return
  val accessories = LocalViewerAccessories.current ?: return
  val current = rememberUpdatedState(content)
  val stable: @Composable BoxScope.() -> Unit = remember(current) { { current.value(this) } }
  DisposableEffect(accessories, page.index, stable) {
    accessories.set(page.index, stable)
    onDispose { accessories.remove(page.index, stable) }
  }
}

/**
 * F7.33d · Un livello della pagina del visore **nello spazio dello schermo**, grande quanto il visore: sopra la foto e
 * sopra il telaio (dalla F7.33d2: sotto, la striscia della barra in alto lo copriva), sotto il pannello informazioni e i
 * modali. Il vetro che ci sta campiona la pagina del visore, come i tasti del telaio e l'accessorio
 * ([FluidViewerPageAccessory]); dentro la foto, invece, un vetro non ha la pagina sotto di sé (la foto è la sorgente
 * stessa) e sul Tab S9 il menu della selezione di «Leggi testo» restava del tema sopra la carta bianca (1,7:1). Non
 * segue lo zoom né si ritira con le barre: chi ci disegna si mette dove serve (per esempio sopra una parola della foto
 * ingrandita, con le coordinate del suo nodo). Vale solo per la pagina ferma.
 *
 * @return vero se il contenuto va nel livello; falso fuori dal visore, dove il chiamante lo disegna al suo posto.
 */
@Composable
fun FluidViewerPageLayer(content: @Composable BoxScope.() -> Unit): Boolean {
  val page = LocalViewerPage.current ?: return false
  val accessories = LocalViewerAccessories.current ?: return false
  val current = rememberUpdatedState(content)
  val stable: @Composable BoxScope.() -> Unit = remember(current) { { current.value(this) } }
  DisposableEffect(accessories, page.index, stable) {
    accessories.setLayer(page.index, stable)
    onDispose { accessories.removeLayer(page.index, stable) }
  }
  return true
}

/** Gli accessori delle pagine composte, uno per pagina; il telaio mostra quello della pagina corrente. */
@Stable
internal class ViewerAccessories {
  private val blocks = mutableStateMapOf<Int, @Composable BoxScope.() -> Unit>()

  /** F7.33d · I livelli dello schermo delle pagine ([FluidViewerPageLayer]), uno per pagina. */
  private val layers = mutableStateMapOf<Int, @Composable BoxScope.() -> Unit>()

  fun layerOf(index: Int): (@Composable BoxScope.() -> Unit)? = layers[index]

  fun setLayer(index: Int, block: @Composable BoxScope.() -> Unit) {
    layers[index] = block
  }

  fun removeLayer(index: Int, block: @Composable BoxScope.() -> Unit) {
    if (layers[index] === block) layers.remove(index)
  }

  fun of(index: Int): (@Composable BoxScope.() -> Unit)? = blocks[index]

  fun set(index: Int, block: @Composable BoxScope.() -> Unit) {
    blocks[index] = block
  }

  fun remove(index: Int, block: @Composable BoxScope.() -> Unit) {
    if (blocks[index] === block) blocks.remove(index)
  }
}

internal val LocalViewerAccessories = staticCompositionLocalOf<ViewerAccessories?> { null }

/**
 * L'accessorio della pagina [index], in basso a destra a 14 dp dal bordo e 12 dp sopra la fila dei comandi. Si ritira
 * con le barre (la stessa sfumatura del telaio, 200 ms per andare e 350 per tornare) e col movimento ridotto cambia
 * subito.
 *
 * F8.17b: l'accessorio riceve la larghezza dello schermo meno 14 dp per lato (e meno le barre di sistema ai lati, in
 * orizzontale), così una riga che si adatta sa quanto posto ha; e il vetro che ci sta dentro campiona [backdrop], la
 * pagina del visore, come i tasti del telaio: senza, un tasto di vetro prendeva il fondale d'ambiente dello schermo (o
 * nessuno) e lasciava la foto nitida sotto di sé.
 */
@Composable
internal fun BoxScope.ViewerAccessory(
  accessories: ViewerAccessories,
  index: Int,
  visible: Boolean,
  backdrop: GlassBackdropState,
) {
  val block = accessories.of(index) ?: return
  val motion = LocalFluidMotionPolicy.current
  val shown by animateFloatAsState(if (visible) 1f else 0f,
    if (motion.reducedMotion) tween(0) else tween(if (visible) ViewerChromeMotion.ShowMillis else ViewerChromeMotion.HideMillis),
    label = "ViewerAccessory")
  if (shown <= 0f && !visible) return
  Box(Modifier.align(Alignment.BottomEnd)
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    .padding(start = 14.dp, end = 14.dp, bottom = viewerBottomCapsuleTop() + 12.dp)
    .graphicsLayer { alpha = shown }, contentAlignment = Alignment.BottomEnd) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidCanvasBackdrop provides null) { block() }
  }
}

/**
 * F7.33d · Il livello dello schermo della pagina [index] ([FluidViewerPageLayer]), grande quanto il visore. Il vetro che
 * ci sta campiona [backdrop], la pagina del visore.
 */
@Composable
internal fun BoxScope.ViewerPageLayer(accessories: ViewerAccessories, index: Int, backdrop: GlassBackdropState) {
  val block = accessories.layerOf(index) ?: return
  Box(Modifier.matchParentSize()) {
    CompositionLocalProvider(LocalGlassBackdrop provides backdrop, LocalFluidCanvasBackdrop provides null) { block() }
  }
}

/**
 * F8.17 · Una capacità facoltativa di [FluidPageSource]: un disegno sopra ogni pagina del preset delle pagine, nelle
 * coordinate della pagina (la pagina intera è il riquadro del composable, che cresce col pizzico). Il testo nelle
 * immagini la usa per le righe riconosciute di un PDF scansito.
 */
interface FluidPageOverlays {
  /** Il disegno sopra la pagina [index]; [active] è vero mentre la pagina è in vista e ferma. */
  @Composable
  fun PageOverlay(index: Int, active: Boolean)
}

/**
 * F8.17 · Una capacità facoltativa di [FluidPageSource]: la ricerca nel testo delle pagine, quando l'app non ne dà una
 * ([FluidViewerInfo.searchPages] vince). Con lei il preset delle pagine mostra «Trova» anche senza il pannello info: un
 * PDF scansito si cerca nelle parole riconosciute.
 */
interface FluidPageTextSearch {
  /** Le pagine e i riquadri (0..1) di [query]. */
  suspend fun searchPages(query: String): List<FluidViewerPageMatch>
}
