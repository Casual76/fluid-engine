package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt

/**
 * Le misure di una pagina elenco+dettaglio.
 *
 * L'elenco non e' una frazione fissa della finestra: e' largo quanto serve a leggere una riga di
 * lista senza andare a capo a ogni parola ([listMin]), cresce un poco con la finestra
 * ([listFraction]) e smette a [listMax], perche' oltre quello le righe diventano lunghe e il
 * dettaglio — che e' la cosa che si legge — perde spazio per niente.
 */
@Immutable
data class FluidListDetailSizes(
  val listMin: Dp = 360.dp,
  val listMax: Dp = 500.dp,
  val listFraction: Float = 0.4f,
  /** Sotto questa larghezza il dettaglio non e' piu' una pagina da leggere: si torna a uno solo. */
  val detailMin: Dp = 480.dp,
)

/**
 * Ricava il minimo del dettaglio a partire dalla larghezza della finestra [twoPaneFrom].
 * [reservedWidth] è la larghezza già occupata accanto ai pannelli a quella soglia, per esempio
 * [FluidPaneSizes.rail]. Il resto, tolto [FluidListDetailSizes.listMin], è lo spazio per il dettaglio.
 *
 * Usare le misure ottenute con [FluidListDetailScaffold] nel pannello già ristretto dalla navigazione,
 * oppure con [fluidListDetailLayout] passando la larghezza effettiva del pannello.
 *
 * @throws IllegalArgumentException se la larghezza riservata non è finita o è negativa, oppure
 *   se alla soglia non resta uno spazio finito e positivo per il dettaglio.
 */
fun FluidListDetailSizes.withWindowBreakpoint(twoPaneFrom: Dp, reservedWidth: Dp): FluidListDetailSizes {
  val detailWidth = twoPaneFrom - reservedWidth - listMin
  require(reservedWidth.value.isFinite() && reservedWidth >= 0.dp && detailWidth.value.isFinite() && detailWidth > 0.dp) {
    "The window breakpoint must leave room for both panes after reserving the navigation width."
  }
  return copy(detailMin = detailWidth)
}

/** Cosa sta in scena in una pagina elenco+dettaglio: uno o due pannelli, e quanto larghi. */
@Immutable
data class FluidListDetailLayout(
  val twoPane: Boolean,
  val listWidth: Dp,
  val detailWidth: Dp,
)

/**
 * Quanto e' largo l'elenco in [available] dp, e se accanto c'e' posto per il dettaglio.
 *
 * Due pannelli solo quando **tutti e due** restano quello che sono: un elenco di almeno
 * [FluidListDetailSizes.listMin] e un dettaglio di almeno [FluidListDetailSizes.detailMin]. Un
 * tablet in verticale (800 dp) non ci arriva e resta una pagina sola, piu' larga: e' meglio di due
 * colonne strette, entrambe da telefono. In orizzontale ci arriva sempre.
 *
 * Una larghezza non finita da' un pannello solo: meglio una pagina da telefono per un fotogramma
 * che due pannelli che spariscono subito dopo.
 */
fun fluidListDetailLayout(
  available: Dp,
  sizes: FluidListDetailSizes = FluidListDetailSizes(),
): FluidListDetailLayout {
  if (!available.isFinite || available < sizes.listMin + sizes.detailMin) {
    return FluidListDetailLayout(twoPane = false, listWidth = available, detailWidth = 0.dp)
  }
  val list = fluidListDetailListWidth(available, sizes)
  return FluidListDetailLayout(twoPane = true, listWidth = list, detailWidth = available - list)
}

/**
 * La larghezza dell'elenco accanto al dettaglio in [available] dp, senza chiedersi se i due pannelli ci stanno: la regola di
 * [fluidListDetailLayout] (una frazione della finestra, fra il minimo e il massimo, lasciando al dettaglio il suo minimo).
 * Continua nella larghezza: F8.81 la legge a ogni fotogramma mentre la barra laterale cambia la larghezza della pagina.
 */
internal fun fluidListDetailListWidth(available: Dp, sizes: FluidListDetailSizes): Dp =
  (available * sizes.listFraction)
    .coerceIn(sizes.listMin, sizes.listMax)
    .coerceAtMost(available - sizes.detailMin)
    .coerceAtLeast(0.dp)

/**
 * Una pagina che elenca cose e ne mostra una: su un telefono l'elenco e basta, su uno schermo
 * largo l'elenco a sinistra e la cosa scelta accanto.
 *
 * Tre decisioni, e ognuna risponde a un modo in cui un tablet si rompe.
 *
 *  * **Un fondale solo.** I due pannelli stanno dentro una [FluidAmbientSurface]: ogni
 *    [FluidScreen] al loro interno smette di dipingere il suo, e la finestra si legge come una
 *    pagina divisa in colonne, non come due telefoni accostati con una cucitura nel mezzo. Il
 *    motivo del fondale compare una volta, per la finestra, e non cambia scegliendo un'altra cosa.
 *  * **La chrome dell'app guarda l'elenco.** La barra delle schede galleggia in basso a sinistra,
 *    cioe' sopra l'elenco: e' quello che deve rifrangere. Il dettaglio non si registra presso il
 *    controller, cosi' non puo' vincere l'elezione e far vedere alla pillola una pagina che non ha
 *    sotto.
 *  * **Il dettaglio non esiste finche' non serve.** Su un pannello solo [detail] non viene composto:
 *    li' la cosa scelta si apre come si apriva prima — un pop-up dalla riga, una pagina — e il
 *    parametro di [list] dice quale dei due mondi e' questo.
 *
 * @param list l'elenco; riceve `true` quando il dettaglio gli sta accanto, e da quello decide se
 *   una riga toccata *seleziona* o *apre*.
 * @param detail il pannello destro: di solito una [FluidScreen], o [FluidDetailPlaceholder] quando
 *   non c'e' niente di scelto. Composto solo su due pannelli.
 */
@Composable
fun FluidListDetailScaffold(
  ambient: FluidAmbient?,
  modifier: Modifier = Modifier,
  sizes: FluidListDetailSizes = FluidListDetailSizes(),
  list: @Composable (twoPane: Boolean) -> Unit,
  detail: @Composable () -> Unit,
) = ListDetailScaffold(ambient, showDetail = true, modifier, sizes, list, detail)

/**
 * F8.81 (M-97, D-84 di Pampa Mail) · La pagina elenco+dettaglio **col dettaglio solo quando c'è qualcosa di aperto**: su
 * uno schermo largo, con [showDetail] falso l'elenco prende tutta la larghezza («la posta in largo»), con [showDetail] vero
 * si stringe alla sua misura e il dettaglio entra da destra accanto a lui. Le due larghezze cambiano insieme, nello stesso
 * movimento della barra laterale della navigazione adattiva ([FluidNavigationSidebar], con la stessa molla): l'app che apre
 * una mail passa `showDetail = true` e `collapsed = true` nello stesso momento, e il bordo della barra, quello della lista
 * e quello della mail arrivano insieme. Nessun salto: l'elenco è sempre lo stesso (si sposta, non si rifà), il dettaglio
 * entra della sua misura d'arrivo e non va a capo di nuovo a ogni fotogramma, e uno o due pannelli si decidono sulla misura
 * d'arrivo (a metà corsa la scelta non cambia). Col movimento ridotto il cambio è in un fotogramma.
 *
 * Su un pannello solo (un telefono, un tablet in verticale stretto) è l'altra firma: [list] riceve `false` e [detail] non si
 * compone. Su uno schermo largo [list] riceve `true` anche col dettaglio chiuso: la finestra **può** tenerlo accanto, quindi
 * una riga toccata *seleziona* (l'app passa `showDetail = true`) e non apre una pagina. Il dettaglio resta composto mentre
 * esce, poi se ne va.
 *
 * Un overload e non un parametro in coda: [detail] è l'ultimo (la lambda finale) e [showDetail], obbligatorio e al secondo
 * posto, non lascia arrivare qui nessuna chiamata di prima.
 */
@Composable
fun FluidListDetailScaffold(
  ambient: FluidAmbient?,
  showDetail: Boolean,
  modifier: Modifier = Modifier,
  sizes: FluidListDetailSizes = FluidListDetailSizes(),
  list: @Composable (twoPane: Boolean) -> Unit,
  detail: @Composable () -> Unit,
) = ListDetailScaffold(ambient, showDetail, modifier, sizes, list, detail)

@Composable
private fun ListDetailScaffold(
  ambient: FluidAmbient?,
  showDetail: Boolean,
  modifier: Modifier,
  sizes: FluidListDetailSizes,
  list: @Composable (twoPane: Boolean) -> Unit,
  detail: @Composable () -> Unit,
) {
  // L'elenco e' lo stesso nei due mondi, e deve restarlo: scritto due volte, in due punti diversi
  // dell'albero, ogni cosa ricordata dentro (lo scorrimento, la scheda scelta) ricominciava da capo
  // a ogni rotazione che attraversa la soglia. Spostato, se la porta dietro.
  val currentList by rememberUpdatedState(list)
  val movableList = remember { movableContentOf { twoPane: Boolean -> currentList(twoPane) } }
  // F8.81: quanto il dettaglio e' in scena (0 l'elenco da solo, 1 accanto), con la molla della barra laterale.
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val split = remember { Animatable(if (showDetail) 1f else 0f) }
  // ENG-NEW-01: la corsa di `split` cambia la larghezza dei due pannelli; acceso dal fotogramma della decisione (qui, in
  // composizione) fino a un fotogramma dopo che la corsa si è fermata. Una corsa interrotta resta accesa.
  val resize = remember { FluidPaneResize() }
  val run = remember(resize, showDetail) { resize.ask() }
  LaunchedEffect(split, showDetail, reduced) {
    val to = if (showDetail) 1f else 0f
    if (reduced) split.snapTo(to) else split.animateTo(to, FluidSidebarTravel)
    resize.settle(run)
  }
  val drift = LocalFluidAdaptiveColumnDrift.current
  // Anche il dettaglio cambia larghezza quando la barra laterale si apre a mano col dettaglio aperto: ai due pannelli va
  // la corsa di qui o quella del genitore. Dato qui fuori e non dentro i pannelli: dentro si comporrebbe solo in misura, e
  // le righe lo vedrebbero un fotogramma dopo.
  val parentResizing = LocalFluidPaneResizing.current
  // R38 · E-121: `LocalFluidRouteFront` di chi sta dentro i pannelli segue quello del genitore (es. `FluidTabPages`),
  // e per il pannello destro si spegne subito appena `showDetail` diventa falso (anche mentre il pannello sta uscendo),
  // cosi' eventuali host di navigazione/back dentro il dettaglio uscente non intercettano Indietro.
  val parentFront = LocalFluidRouteFront.current
  val showDetailState = remember { mutableStateOf(showDetail) }
  showDetailState.value = showDetail
  val detailFront = remember(parentFront) { derivedStateOf { showDetailState.value && parentFront.value } }
  CompositionLocalProvider(LocalFluidPaneResizing provides (parentResizing || resize.resizing(run))) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
      // F8.81: mentre la barra laterale si apre o si ripiega la pagina cambia larghezza a ogni fotogramma: uno o due pannelli
      // si decidono sulla larghezza d'arrivo, cosi' a meta' corsa la scelta non cambia.
      val restWidth = maxWidth + (drift?.invoke() ?: 0.dp)
      val layout = fluidListDetailLayout(restWidth, sizes)
      if (!layout.twoPane) {
        // Su un pannello solo `split` non cambia la larghezza di nessuno: conta solo il genitore.
        CompositionLocalProvider(LocalFluidPaneResizing provides parentResizing) { movableList(false) }
        return@BoxWithConstraints
      }
      // La larghezza del dettaglio quando arriva a riposo; mentre esce resta quella che aveva (scivola via della sua misura).
      val shown = remember { DetailWidth() }
      if (showDetail) shown.width = layout.detailWidth
      val detailRest = shown.width
      // Il dettaglio c'e' finche' e' chiesto o sta ancora uscendo. Derivato: si ricompone al passaggio dello zero.
      val leaving by remember(split) { derivedStateOf { split.value > 0f } }
      // M-147: i due pannelli sono un posto già mostrato dal fotogramma dopo la loro nascita: la barra di una mail che
      // passa da «caricamento» a «caricata», o il dettaglio che entra in un colpo col movimento ridotto, nascono in vista
      // senza una transizione che li copra, e i loro vetri nascono col vetro (`FluidGlassBirthRegion`). Revisione della R37:
      // solo qui, coi due pannelli affiancati; il pannello solo del telefono mostra l'elenco e basta, e la zona avvolgeva
      // anche lui. Un host di pagine dentro un pannello la spegne per le sue pagine (`PageLayer`), che hanno la loro
      // transizione.
      FluidGlassBirthRegion {
        FluidAmbientSurface(ambient = ambient) {
          Layout(
            modifier = Modifier.fillMaxSize().drawWithContent {
              // Il dettaglio che entra o esce sta per un tratto oltre il bordo destro: si ritaglia quel lato solo (un fondale
              // che l'elenco continua sotto la barra, `fluidBackgroundExtension`, resta intero), senza uno strato in piu'.
              clipRect(left = -Clip, top = -Clip, right = size.width, bottom = size.height + Clip) {
                this@drawWithContent.drawContent()
              }
            },
            content = {
              // Su due pannelli ognuno ha la sua barra, in cima al suo pannello (3.0): dentro un host di
              // pagine la barra ancorata e' una per pagina, e due FluidScreen affiancate che le si
              // registrassero entrambe ne mostrerebbero una sola, larga quanto la finestra.
              Box {
                CompositionLocalProvider(
                  LocalFluidPaneRole provides FluidPaneRole.List,
                  LocalFluidPageBar provides null,
                  // F8.57: un pannello non è lo schermo; un visore qui dentro lascia la navigazione dov'è.
                  LocalFluidAdaptiveFullScreen provides null,
                  LocalFluidRouteFront provides parentFront,
                ) { movableList(true) }
              }
              if (showDetail || leaving) {
                Box {
                  CompositionLocalProvider(
                    LocalFluidPaneRole provides FluidPaneRole.Detail,
                    LocalFluidChromeController provides null,
                    LocalFluidPageBar provides null,
                    LocalFluidAdaptiveFullScreen provides null,
                    LocalFluidRouteFront provides detailFront,
                  ) { detail() }
                }
              }
            },
          ) { measurables, constraints ->
            val width = constraints.maxWidth
            // Alta quanto lo spazio, come la fila di prima (`fillMaxSize`); in uno spazio senza fondo, quanto il piu' alto.
            val bounded = constraints.hasBoundedHeight
            val minHeight = if (bounded) constraints.maxHeight else constraints.minHeight
            fun pane(width: Int) = Constraints(width, width, minHeight, constraints.maxHeight)
            // L'elenco va dalla larghezza intera alla sua misura accanto al dettaglio, calcolata sulla larghezza di adesso
            // (continua anche mentre la barra laterale cambia la pagina). Il dettaglio gli sta accanto dal suo bordo destro, in
            // ogni fotogramma, della sua misura d'arrivo (non va a capo di nuovo a ogni passo); se la pagina e' piu' larga di
            // quanto sara' (la barra che si apre a mano col dettaglio aperto) si allarga fino al bordo: mai un vuoto a destra.
            val beside = fluidListDetailListWidth(width.toDp(), sizes).roundToPx().coerceIn(0, width)
            val t = split.value.coerceIn(0f, 1f)
            val listWidth = (width + (beside - width) * t).roundToInt().coerceIn(0, width)
            val listPane = measurables[0].measure(pane(listWidth))
            val detailWidth = maxOf(detailRest.roundToPx(), width - listWidth).coerceAtLeast(0)
            val detailPane = measurables.getOrNull(1)?.measure(pane(detailWidth))
            val height = if (bounded) constraints.maxHeight else maxOf(listPane.height, detailPane?.height ?: 0)
            layout(width, height) {
              listPane.placeRelative(0, 0)
              detailPane?.placeRelative(listWidth, 0)
            }
          }
        }
      }
    }
  }
}

/** La misura del dettaglio a riposo, tenuta per l'uscita: scritta in composizione, letta in layout. Non è stato. */
private class DetailWidth {
  var width: Dp = 0.dp
}

/**
 * ENG-NEW-01 (Pampa Mail, R37) · **Un pannello che l'engine sta allargando o stringendo.** Acceso per tutta la corsa del bordo
 * fra l'elenco e il dettaglio (`FluidListDetailScaffold`) e di quella della barra laterale che si apre o si ripiega accanto
 * alla pagina (`FluidAdaptiveNavigation`), più un fotogramma. In quel tempo le righe dell'engine (`fluidGroupedItems`,
 * `fluidReorderable`) non usano la molla di posizione della lista: una riga che va a capo in modo diverso cambia altezza, e
 * le righe sotto vanno subito al posto nuovo invece di arrivarci con la molla da quello vecchio (i vuoti chiudendo una mail,
 * le righe coperte aprendola). L'entrata e l'uscita delle righe restano; la geometria dei pannelli non cambia.
 *
 * Interno: un `animateItem` scritto dall'app non lo vede. La rotazione e la finestra divisa cambiano la larghezza senza una
 * corsa dell'engine: lì le righe tengono la loro molla.
 */
internal val LocalFluidPaneResizing = compositionLocalOf { false }

/**
 * ENG-NEW-01 · Le corse di un pannello che cambia larghezza, per [LocalFluidPaneResizing]. Ogni bersaglio nuovo è una corsa
 * col suo numero ([ask], dentro `remember(bersaglio)`: nel fotogramma della decisione, prima che la larghezza cambi); la
 * corsa arrivata e non cancellata la spegne un fotogramma dopo ([settle]). Una corsa interrotta da un'altra lascia acceso:
 * la spegne solo l'ultima, quando arriva.
 */
internal class FluidPaneResize {
  /** I numeri dati, in composizione. Non è stato: lo legge solo [ask]. */
  private var asked = 0

  /** L'ultima corsa arrivata. La prima è arrivata da sola: il pannello nasce fermo. */
  private var settled by mutableIntStateOf(1)

  /** Il numero di una corsa nuova. */
  fun ask(): Int = ++asked

  /** Acceso finché la corsa [run] non è arrivata. Legge uno stato: chi lo chiede si ricompone quando si spegne. */
  fun resizing(run: Int): Boolean = settled != run

  /**
   * La corsa [run] è arrivata. Si spegne un fotogramma dopo: nel fotogramma in cui la molla si ferma la lista misura ancora
   * l'ultimo passo della larghezza, e le righe devono andarci dritte.
   */
  suspend fun settle(run: Int) {
    withFrameNanos {}
    if (run > settled) settled = run
  }
}

/** Quanto il ritaglio del dettaglio lascia libero sopra, sotto e a sinistra: tutto (si ritaglia il bordo destro). */
private const val Clip = 100_000f

/**
 * Il contenuto del pannello di dettaglio, che cambia quando si sceglie un'altra cosa.
 *
 * Il cambio e' un movimento fra **pari**, lo stesso delle schede: due cose dello stesso elenco non
 * sono una dentro l'altra, quindi niente cresce e niente arretra. Quella nuova scorre di
 * [FluidMotion.PeerSlideFraction] dalla parte in cui sta nell'elenco ([order]: piu' in basso arriva
 * da destra, piu' in alto da sinistra), quella vecchia se ne va dall'altra parte sfumando.
 *
 * Quella nuova **non sfuma mai** — una pagina che arriva e' opaca dal primo fotogramma in cui si
 * vede. Ma dentro un fondale condiviso nessuna pagina e' opaca: il fondo e' della finestra. Per
 * questo compare solo quando quella vecchia se n'e' quasi andata, e le due non si leggono mai
 * l'una attraverso l'altra.
 *
 * @param item la cosa mostrata, o null se non ce n'e' una. Chi esce si tiene la *sua*: la pagina che
 *   se ne va non si riempie col contenuto di quella che arriva.
 * @param key l'identita' di [item]: cambia lei, parte il movimento; cambia solo il dato (una
 *   circolare appena segnata come letta) e la pagina si aggiorna dove sta.
 * @param order la posizione nell'elenco, per scegliere la direzione; null se non ne ha una.
 */
@Composable
fun <T> FluidDetailContent(
  item: T,
  modifier: Modifier = Modifier,
  key: (T) -> Any? = { it },
  order: (T) -> Int? = { null },
  content: @Composable (T) -> Unit,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedContent(
    targetState = item,
    modifier = modifier.fillMaxSize(),
    contentKey = key,
    transitionSpec = {
      if (reducedMotion) {
        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
      } else {
        val from = order(initialState)
        val to = order(targetState)
        val direction = if (from != null && to != null && to < from) -1 else 1
        fluidDetailPeerTransform(direction)
      }
    },
    label = "fluid-detail",
  ) { shown ->
    content(shown)
  }
}

private fun fluidDetailPeerTransform(direction: Int): ContentTransform {
  val slide = tween<androidx.compose.ui.unit.IntOffset>(
    durationMillis = FluidMotion.DurationPeer,
    easing = FluidMotion.EaseEmphasized,
  )
  val arriving = slideInHorizontally(slide) { width ->
    (width * FluidMotion.PeerSlideFraction * direction).roundToInt()
  } + fadeIn(tween(durationMillis = 1, delayMillis = DetailArrivalDelayMillis))
  val leaving = slideOutHorizontally(slide) { width ->
    -(width * FluidMotion.PeerSlideFraction * direction).roundToInt()
  } + fadeOut(tween(durationMillis = DetailArrivalDelayMillis, easing = FluidMotion.EaseIn))
  return (arriving togetherWith leaving).apply { targetContentZIndex = 1f }
}

/**
 * Quanto aspetta la cosa nuova prima di comparire: il tempo in cui quella vecchia se ne va.
 *
 * Corto, perche' il movimento e' di chi arriva e il tocco deve avere una risposta subito; lungo
 * abbastanza che le due pagine, entrambe senza fondo, non stiano mai leggibili insieme.
 */
private const val DetailArrivalDelayMillis = 110

/**
 * Il pannello di dettaglio quando non c'e' niente di scelto.
 *
 * Non e' uno stato d'errore e non deve sembrarlo: dice che cosa comparira' li', con un'icona
 * velata e due righe, al centro del pannello. Niente titolo grande e niente barra: una pagina vuota
 * con la chrome completa sembra una pagina che non ha finito di caricare.
 */
@Composable
fun FluidDetailPlaceholder(
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  icon: ImageVector? = null,
) {
  Box(
    modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 360.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (icon != null) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
          modifier = Modifier.padding(bottom = 4.dp).size(40.dp),
        )
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      if (message != null) {
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}
