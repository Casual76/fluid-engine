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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalCoveredGlassView
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.theme.LocalRouteMotionSignals
import kotlin.coroutines.coroutineContext
import kotlin.math.sign

/**
 * Le pagine delle schede di una tab bar, **tenute vive** (4.0): una pagina già visitata resta composta, col suo stato e
 * le sue liste, e tornarci non la ricostruisce. Al tocco su una scheda la pagina nuova si costruisce **subito**, nascosta
 * sotto quella di prima, e **si dissolve** mentre la bolla della tab bar si posa, come in iOS (M5c, Apple Music su iOS 26:
 * la lente resta piena [FluidMotion.TabSwitchHoldMillis] dalla sua partenza, poi si sgonfia, e la pagina si dissolve in
 * [FluidMotion.TabSwitchDissolveMillis] sulla curva [FluidMotion.TabSwitchDissolve]). Il fotogramma caro (la pagina che si
 * compone) cade prima che la bolla parta; la dissolvenza è solo un'alfa. Per tutto il cambio la chrome rifrange le pagine
 * come stanno sullo schermo (la vecchia sopra la nuova, con la sua alfa).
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
 * **Dentro una pagina di un host** (`FluidNavHost`, [FluidPageHost]), dove la barra in alto la disegna l'host, la barra
 * (titolo grande, titolo agganciato, tasti) è sempre **quella della pagina in vista**, dal fotogramma del cambio (F8.50,
 * richiesta M-58 di Pampa Mail): ogni pagina ha il suo posto della barra, e una nascosta non lo passa all'host, come non
 * gli offre il fondale. Le pagine che l'host apre sopra (lo stack di `FluidNavHost`) hanno la loro barra come sempre, e
 * vince la loro finché sono in cima. Fino alla F8.50 vinceva l'ultima pagina registrata, e con più pagine vive la barra
 * poteva restare quella di un'altra scheda.
 *
 * **La chiave deve avere lo stesso `hashCode()` in ogni processo** (4.0, R10-A). Ogni pagina sta sotto `key(chiave)`, e
 * lo stato salvato dei suoi `rememberSaveable` si ritrova per la chiave composta della posizione, che contiene
 * `hashCode()` della chiave. Vanno bene le stringhe, i numeri, le costanti di un enum passate così come sono (dalla R10-A
 * l'engine le tiene per nome, [tabPageSaveKey]: prima il porta-stato usava il loro `hashCode()` e una scheda con una
 * chiave enum tornava vuota dopo `am kill`) e le data class fatte di stringhe e numeri. **Non** va bene una data class con
 * dentro un enum o un oggetto senza `hashCode()` suo (`data class Pagina(val voce: Voce)` con `Voce` enum): il suo
 * `hashCode()` è quello dell'oggetto, diverso dopo che Android ha ucciso il processo, e la pagina torna vuota (il visore
 * chiuso, il testo scritto perso). Nella stessa JVM il numero resta uguale, quindi una prova con `recreate()` non lo vede.
 * Una chiave così fa il suo `hashCode()` dal nome (`voce.name.hashCode()`), come `GalleryEntry` della galleria; e per
 * tenere lo stato di una pagina nascosta la chiave si salva in un `Bundle` (`Serializable` o `Parcelable`).
 *
 * Il costo è la memoria delle pagine visitate, e il lavoro di quelle che nascoste continuano a muoversi da sole: una
 * pagina con un'animazione infinita la ferma quando non è davanti, come sotto un host di pagine.
 *
 * Non è un host di pagine: niente pila, niente back. Una scheda con le sue pagine sopra mette qui le schede (e, se vuole,
 * anche le pagine che le coprono, con [keepAlive] che tiene vive solo le schede), oppure un [FluidPageHost] per scheda.
 *
 * @param selected la chiave della pagina in vista. Deve restare uguale (`equals`) fra una composizione e l'altra, e avere lo
 *   stesso `hashCode()` in un processo nuovo (vedi sopra).
 * @param modifier il posto delle pagine.
 * @param keepAlive quali chiavi restano vive quando non sono in vista (di serie tutte). Una chiave che non resta viva
 *   esce di composizione appena non è più scelta, o finito il passo laterale.
 * @param step il cambio da `from` a `to`: `0` (di serie) è il cambio di iOS, **la dissolvenza** con la bolla (dalla M5c;
 *   fino alla R14 era un cambio in un fotogramma); `1` o `-1` è il **passo
 *   laterale** dell'engine fra schede, verso la fine o verso l'inizio della fila (la pagina che arriva viene da quel lato,
 *   opaca e sopra, per il 13% della larghezza; quella che esce va dall'altra parte dello stesso tanto e sfuma in 150 ms:
 *   `FluidMotion.PeerSlideFraction`, `DurationPeer`, `DurationPeerFadeOut`, come fra schede in `FluidPageHost`). È il
 *   passo delle app quando si cambia scheda lasciando una pagina aperta dentro un'altra. Col movimento ridotto il cambio
 *   è sempre in un fotogramma. Nel passo e col movimento ridotto, sotto una chrome che rifrange le pagine, la pagina nuova
 *   si vede dal fotogramma dopo il tocco, insieme al vetro che la rifrange (M5b; il passo laterale dalla R6-C3); nella
 *   dissolvenza il vetro rifrange le due pagine come stanno sullo schermo (M5c).
 * @param content la pagina di una chiave, anche di una che sta uscendo col passo o dissolvendosi.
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
  // M5b: il fondale che la chrome rifrange adesso, letto qui perché la consegna finisca nella composizione in cui cambia:
  // è la stessa in cui la shell lo passa alla barra (`activeBackdrop`).
  val chrome = LocalFluidChromeController.current
  val elected = chrome?.activeBackdrop?.value
  // F8.50 · Dentro una pagina di un host la barra in alto la disegna l'host: ogni scheda ha il suo posto, e al posto della
  // pagina arriva solo la barra della scheda in vista. Fuori da un host non c'è niente da fare.
  val hostBar = LocalFluidPageBar.current
  val bar = remember(hostBar) { hostBar?.let { FluidTabPagesBar(it) } }

  // Il cambio si decide qui, in composizione: la pagina che arriva col passo deve stare al suo 13% già nel primo
  // fotogramma in cui c'è. Campi semplici, scritti e letti in questa stessa composizione; la fine del passo ricompone
  // con [FluidTabPagesState.ended].
  pages.ended
  val last = pages.current
  if (last != null && last != selected) {
    val direction = if (reduced) 0 else step(last, selected).sign
    // M5c · Il cambio di iOS è una dissolvenza: la pagina di prima resta sopra, intera, finché la lente della bolla non
    // comincia a sgonfiarsi, poi sfuma sopra la nuova (vedi [FluidTabPagesDissolve]). Un secondo cambio durante una
    // dissolvenza: la pagina che si vede ancora quasi tutta resta quella che sfuma; se è proprio quella scelta adesso, non
    // c'è niente da dissolvere. Il tempo letto senza osservarlo: cambia a ogni fotogramma.
    val dissolves = direction == 0 && !reduced
    val previous = pages.dissolve
    val stillShowing = pages.dissolving?.takeIf {
      previous != null && Snapshot.withoutReadObservation { FluidMotion.TabSwitchDissolve.transform(previous.time) } < 0.5f
    }
    pages.dissolving = when {
      !dissolves -> null
      stillShowing == selected -> null
      stillShowing != null -> stillShowing
      else -> last
    }
    pages.dissolve = if (pages.dissolving != null) FluidTabPagesDissolve() else null
    pages.leaving = if (direction != 0) last else null
    pages.direction = direction * layoutSign
    pages.clock = if (direction != 0) FluidTabPagesClock() else null
    // M5b · Il cambio in un fotogramma lascia la pagina di prima a vista ancora per questo fotogramma (vedi
    // [TabPageRole.Handover]): la pagina nuova è già composta e posata, e registra il suo fondale, ma si vede dal
    // prossimo, insieme al vetro della barra che la rifrange. R6-C3 (review R6 W3, il sospetto di Sol): anche il passo
    // laterale, quando c'è una chrome che rifrange le pagine. Fino alla R6-C3 la consegna c'era solo col cambio in un
    // fotogramma, e col passo la pagina nuova si vedeva (al suo 13%) dal fotogramma del tocco con sotto il vetro della barra
    // la pagina di prima. Ora il passo comincia dal fotogramma dopo, insieme al vetro nuovo; il suo orologio parte comunque
    // da lì (il primo fotogramma non conta tempo). Senza chrome non c'è un vetro da aspettare, e il passo parte subito.
    val handsOver = !dissolves && (direction == 0 || chrome != null)
    pages.handover = if (handsOver) last else null
    pages.handoverElected = elected
    if (handsOver) pages.handoverToken++
  } else if (pages.handover != null && elected !== pages.handoverElected) {
    // La chrome ha eletto il fondale della pagina nuova (registrato nel fotogramma del cambio): da questa composizione la
    // barra lo rifrange, e la pagina nuova si vede insieme a lei.
    pages.handover = null
    // Solo il disegno lo legge: niente lettura qui, che farebbe ricomporre questa funzione per la sua stessa scrittura.
    Snapshot.withoutReadObservation { pages.handoverDrawn++ }
  }
  pages.current = selected
  // F8.50 · La barra della scheda in vista, e di nessun'altra, va all'host (vedi [FluidTabPagesBar]): scritta qui, prima
  // delle pagine e della barra dell'host, vale dal fotogramma del cambio.
  bar?.show(selected)
  if (keepAlive(selected) && selected !in pages.visited) pages.visited += selected
  val leaving = pages.leaving
  val handover = pages.handover
  val dissolving = pages.dissolving
  pages.visited.removeAll { it != selected && it != leaving && it != handover && it != dissolving && !keepAlive(it) }

  val dissolve = pages.dissolve
  if (dissolve != null) LaunchedEffect(dissolve) {
    // M5c · Il tempo della dissolvenza parte con la bolla della tab bar, che parte `TabPuckPageFrames` fotogrammi dopo il
    // tocco: questo effetto nasce nella composizione del fotogramma del tocco, e il suo primo fotogramma è il seguente.
    // Da lì il tempo è quello dell'orologio, come per la bolla (un fotogramma lungo salta avanti tutte e due insieme).
    repeat(FluidMotion.TabPuckPageFrames - 1) { withFrameNanos { } }
    val start = withFrameNanos { it }
    val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (scale > 0f) {
      val hold = FluidMotion.TabSwitchHoldMillis * scale
      val length = FluidMotion.TabSwitchDissolveMillis * scale
      do {
        val now = withFrameNanos { it }
        dissolve.time = (((now - start) / 1_000_000f - hold) / length).coerceIn(0f, 1f)
      } while (dissolve.time < 1f)
    } else {
      dissolve.time = 1f
    }
    if (pages.dissolve === dissolve) {
      pages.dissolving = null
      pages.dissolve = null
      pages.ended++
    }
  }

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

  // M5b: la consegna dura finché la chrome non ha eletto il fondale della pagina nuova, cioè un fotogramma. La chrome (la
  // tab bar che prende `activeBackdrop`) riceve il fondale nuovo dalla ricomposizione della shell, al fotogramma dopo quello
  // in cui la pagina nuova lo registra: fino a M5b, in quel fotogramma la pagina era già nuova e sotto il vetro della barra
  // c'era ancora la vecchia (Tab S9: due fotogrammi a ogni cambio, uno di consegna e uno del contenitore della barra, che
  // M5b toglie a parte in `FluidFloatingTabBar`). Se l'elezione non cambia (una pagina che non registra un fondale), la
  // consegna finisce comunque al fotogramma dopo.
  if (handover != null) LaunchedEffect(pages.handoverToken) {
    withFrameNanos { }
    if (pages.handover === handover) {
      pages.handover = null
      pages.handoverDrawn++
      pages.ended++
    }
  }

  val composed = (pages.visited + listOfNotNull(leaving, handover, dissolving, selected)).distinct()
  // Lo stato salvato di una pagina che non resta viva se ne va con lei: riaperta, riparte da capo.
  SideEffect {
    for (gone in pages.composed) if (gone !in composed) holder.removeState(tabPageSaveKey(gone))
    pages.composed = composed
  }

  // M5c · Durante la dissolvenza la chrome (la tab bar) rifrange le pagine **come stanno sullo schermo**: la registrazione
  // di questo contenitore, con la pagina di prima sopra e la sua alfa (come l'host delle pagine nei suoi passi,
  // `setTransitionBackdrop`). Senza, il vetro della barra mostrava la pagina nuova per tutta l'attesa della bolla, con quella
  // di prima ancora a vista. Si registra solo finché qualcuno la legge, e solo durante il cambio: a riposo l'albero è quello
  // di sempre. Nel primo fotogramma la barra ha ancora il fondale della pagina di prima, che è quella a vista. La
  // registrazione parte dal fotogramma del tocco e non al primo lettore: la barra la legge dal fotogramma dopo, e la trova
  // pronta (su richiesta sarebbe arrivata un fotogramma più tardi, con la barra ferma sulla cattura di prima).
  val stack = if (dissolving != null && chrome != null) {
    rememberGlassBackdrop().also { state -> remember(state) { state.layerBackdrop?.onDemand = false } }
  } else {
    null
  }
  if (stack != null && chrome != null) {
    val owner = remember { Any() }
    DisposableEffect(chrome, stack) {
      chrome.setTransitionBackdrop(owner, stack)
      onDispose { chrome.setTransitionBackdrop(owner, null) }
    }
  }

  Box(if (stack != null) modifier.glassBackdropSource(stack) else modifier) {
    for (page in composed) {
      // R6-C3: nel fotogramma della consegna la pagina di prima è intera anche quando poi esce col passo laterale (prima
      // la consegna, poi la striscia che esce).
      val role = when (page) {
        selected -> TabPageRole.Shown
        handover -> TabPageRole.Handover
        dissolving -> TabPageRole.Dissolving
        leaving -> TabPageRole.Leaving
        else -> TabPageRole.Hidden
      }
      key(page) {
        TabPageSlot(page, role, pages, parentFront, view, holder, bar, content)
      }
    }
  }
}

/**
 * Il posto di una pagina. [Handover] (M5b) è la pagina di prima nel fotogramma del cambio senza passo: a vista, sopra e
 * opaca come prima, ma già fuori dalla chrome (non è davanti, non registra il fondale), senza tocchi né TalkBack; quella
 * nuova sta sotto, composta e posata ma trasparente. Dal fotogramma dopo è nascosta come le altre.
 *
 * [Dissolving] (M5c) è la pagina di prima nel cambio di iOS: sopra, fuori dalla chrome come nella consegna, senza tocchi
 * né TalkBack; intera finché la lente della bolla resta piena, poi sfuma (l'alfa di [FluidTabPagesDissolve]). Quella nuova
 * sta sotto, intera, già davanti.
 */
private enum class TabPageRole { Shown, Leaving, Handover, Dissolving, Hidden }

/**
 * M5b · La striscia della pagina che esce col passo laterale che la pagina in arrivo non copre ancora, da [left] a
 * [right] nelle coordinate del suo layer. Il resto è sotto una pagina opaca: disegnarlo era lavoro buttato.
 */
private class TabPagesStrip(private val left: Float, private val right: Float) : Shape {
  override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
    val l = left.coerceIn(0f, size.width)
    val r = right.coerceIn(l, size.width)
    return Outline.Rectangle(Rect(l, 0f, r, size.height))
  }

  override fun equals(other: Any?) = other is TabPagesStrip && other.left == left && other.right == right
  override fun hashCode() = 31 * left.hashCode() + right.hashCode()
}

/**
 * M5b · La striscia scoperta della pagina che esce nel passo laterale, nelle coordinate del suo layer (che si sposta di
 * [departing]): la pagina in arrivo, opaca e sopra, sta spostata di [arriving] nel verso [direction] e lascia scoperto il
 * lato da cui viene. Pura.
 */
internal fun tabPagesLeavingStrip(width: Float, arriving: Float, departing: Float, direction: Int): Pair<Float, Float> =
  if (direction > 0) {
    -departing to arriving - departing
  } else {
    width + arriving - departing to width - departing
  }

/**
 * R10-A · La chiave con cui lo stato salvabile di [page] sta nel `SaveableStateHolder`. Il porta-stato mette ogni pagina
 * sotto `ReusableContent(chiave)`, e lì Compose usa `hashCode()` della chiave per la chiave composta (non l'ordinale,
 * come fa `key()` con un enum): l'`hashCode()` di un enum è quello dell'oggetto, diverso in ogni processo, e dopo che Android
 * aveva ucciso il processo la pagina con una chiave enum tornava vuota. Un enum diventa il suo nome con la sua classe, una
 * stringa uguale in ogni processo; ogni altra chiave resta com'è. Pura.
 */
internal fun tabPageSaveKey(page: Any): Any =
  if (page is Enum<*>) "${page.javaClass.let { if (it.isEnum) it else it.superclass }.name}.${page.name}" else page

/** Il tempo del passo laterale, 0..1 (lineare): letto in disegno dai due strati. */
@Stable
private class FluidTabPagesClock {
  var time by mutableFloatStateOf(0f)
}

/**
 * M5c · La dissolvenza del cambio di iOS: [time] 0..1 lineare, 0 per tutta l'attesa della bolla
 * ([FluidMotion.TabSwitchHoldMillis]), poi in [FluidMotion.TabSwitchDissolveMillis]. Letto in disegno dalla pagina che sfuma,
 * con la curva [FluidMotion.TabSwitchDissolve].
 */
@Stable
private class FluidTabPagesDissolve {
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
  /** M5b: la pagina di prima nel fotogramma della consegna (vedi [TabPageRole.Handover]), e il suo numero. */
  var handover: K? = null
  var handoverToken = 0
  var handoverElected: Any? = null
  /** Cresce quando una consegna finisce: lo legge solo il disegno della pagina nuova (scritto anche in composizione). */
  var handoverDrawn by mutableIntStateOf(0)
  var composed: List<K> = emptyList()
  /** M5c: la pagina di prima che sfuma sopra la nuova (vedi [TabPageRole.Dissolving]), e il suo tempo. */
  var dissolving: K? = null
  var dissolve: FluidTabPagesDissolve? = null
}

@Composable
private fun <K : Any> TabPageSlot(
  page: K,
  role: TabPageRole,
  pages: FluidTabPagesState<K>,
  parentFront: State<Boolean>,
  view: android.view.View,
  holder: SaveableStateHolder,
  bar: FluidTabPagesBar?,
  content: @Composable (K) -> Unit,
) {
  // F8.50 · Il posto della barra di questa scheda: la sua `FluidScreen` si registra qui, e l'host lo legge solo da scheda
  // in vista.
  val pageBar = remember(bar) { bar?.slotFor(page) }
  val hidden = role == TabPageRole.Hidden
  val shown = role == TabPageRole.Shown
  val handingOver = role == TabPageRole.Handover
  val dissolvingOut = role == TabPageRole.Dissolving
  val signals = LocalRouteMotionSignals.current
  // M5b · Lo stesso stato «davanti» per tutta la vita della pagina: cambia il suo valore, non l'oggetto. `LocalFluidRouteFront`
  // è un locale **statico**, e fino a M5b ogni cambio di scheda forniva uno stato nuovo alle due pagine (quella che arriva
  // e quella che si nasconde): Compose ricomponeva tutte e due da capo, senza saltare niente, righe delle liste comprese
  // (le loro sottocomposizioni, rifatte nella misura). Sul Tab S9 il fotogramma del tocco costava 34–64 ms (misura 13–36,
  // ricomposizione 12–19). Ora ricompone solo chi legge il valore. Scritto qui, prima del contenuto che lo legge.
  val shownNow = remember { mutableStateOf(shown) }
  shownNow.value = shown
  val front = remember(parentFront) { derivedStateOf { shownNow.value && parentFront.value } }
  Box(
    Modifier
      .fillMaxSize()
      // Chi arriva sta sopra, opaco: chi esce si vede solo nella striscia che l'altro non copre ancora.
      .zIndex(if (handingOver || dissolvingOut) 3f else if (shown) 2f else if (role == TabPageRole.Leaving) 1f else 0f)
      .then(
        if (hidden) {
          Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            // Misurata e non posata: non si disegna e non prende tocchi (come la pagina preparata di `FluidPageHost`).
            layout(placeable.width, placeable.height) { }
          }
        } else {
          Modifier.graphicsLayer {
            // M5b: la pagina nuova, nel fotogramma della consegna, c'è ma non si vede (la copre quella di prima). Letto
            // `handoverDrawn` perché il blocco giri di nuovo quando la consegna finisce.
            pages.handoverDrawn
            // M5c: la pagina di prima sopra la nuova, intera per l'attesa della bolla e poi sfumata, in uno **strato fisso dal
            // fotogramma del tocco** (`Offscreen`): la pagina è ferma (coperta, sotto), lo strato si disegna una volta e poi si
            // compone con l'alfa, una dissolvenza vera. Provate sotto Robolectric le altre strade: con la composizione di serie
            // lo strato nasceva al primo fotogramma della dissolvenza e in quel fotogramma la pagina di prima spariva (si vedeva
            // tutta la nuova, poi di nuovo la vecchia al 65%); con la pagina nuova sopra che compare, spariva la nuova; con
            // l'alfa su ogni disegno (`ModulateAlpha`) i disegni uno sull'altro trasparivano e la pagina schiariva a bande.
            if (dissolvingOut) {
              val dissolve = pages.dissolve
              alpha = if (dissolve == null) 0f else 1f - FluidMotion.TabSwitchDissolve.transform(dissolve.time)
              compositingStrategy = CompositingStrategy.Offscreen
              return@graphicsLayer
            }
            if (shown && pages.handover != null) {
              alpha = 0f
              return@graphicsLayer
            }
            val clock = pages.clock ?: return@graphicsLayer
            val time = clock.time
            val (arriving, departing, fade) = FluidPageMotion.peerFrame(
              time, FluidMotion.EaseEmphasized.transform(time), size.width, pages.direction,
            )
            if (shown) {
              translationX = arriving
              // Due pagine si attraversano: il vetro scende come in uno scorrimento veloce, come fra schede nell'host.
              if (time < 1f) signals.markMoving()
            } else if (role == TabPageRole.Leaving) {
              translationX = departing
              alpha = fade
              // M5b · Della pagina che esce si vede solo la striscia che quella in arrivo non copre ancora (dal 13% della
              // larghezza a zero): solo quella si disegna, e la dissolvenza va su ogni disegno invece che in uno strato
              // grande quanto lo schermo rifatto a ogni fotogramma. Sul Tab S9 il passo verso Fisica faceva 18
              // fotogrammi in 400 ms (RenderThread e GPU fino a 68 ms): ogni fotogramma disegnava due pagine intere.
              compositingStrategy = CompositingStrategy.ModulateAlpha
              val (left, right) = tabPagesLeavingStrip(size.width, arriving, departing, pages.direction)
              shape = TabPagesStrip(left, right)
              clip = true
            }
          }
        },
      )
      .then(
        if (role == TabPageRole.Leaving || handingOver || dissolvingOut) {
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
      // M5c: la pagina che sfuma è già «coperta» dal fotogramma del tocco (ciclo di vita a `CREATED`, le sonde del vetro
      // lasciano la casella), come sarà da nascosta. Sono due locali statici: cambiati alla fine della dissolvenza facevano
      // ricomporre tutta la pagina (al PC ~4.500 composable, 4 ms) subito dopo l'animazione; cambiati qui cadono nel
      // fotogramma del tocco, che la bolla aspetta, e il passaggio a nascosta cambia solo la posa.
      LocalCoveredGlassView provides (if (hidden || dissolvingOut) view else LocalCoveredGlassView.current),
      LocalFluidRouteFront provides front,
      LocalFluidPageBar provides (pageBar ?: LocalFluidPageBar.current),
    ) {
      CappedLifecycle(capped = hidden || dissolvingOut) {
        val registry = LocalSaveableStateRegistry.current
        val saveKey = tabPageSaveKey(page)
        if (registry == null || registry.canBeSaved(saveKey)) {
          holder.SaveableStateProvider(saveKey) { content(page) }
        } else {
          content(page)
        }
      }
    }
  }
}
