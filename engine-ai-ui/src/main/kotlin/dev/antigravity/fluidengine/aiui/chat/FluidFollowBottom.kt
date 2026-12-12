package dev.antigravity.fluidengine.aiui.chat

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Margine per riagganciarsi tornando verso il fondo. Una risalita stacca anche dentro il margine. */
private val FollowSlack = 48.dp

/** Il tetto dell'attesa della prima misura, all'apertura: poi la lista si mostra comunque. */
private const val FirstLayoutTimeoutMillis = 600L

/** Cosa fare dopo aver guardato la lista: niente, andare in fondo (con la molla), o inseguire la crescita senza animare. */
enum class FluidFollowAction { None, ScrollToEnd, ChaseGrowth }

/** L'esito di [FluidFollowRule.decide]: il nuovo stato del seguito e cosa fare. */
data class FluidFollowDecision(val follow: Boolean, val action: FluidFollowAction)

/** Le due regole pure del fondo. La lista usa [observe], che conosce il verso del lettore. */
object FluidFollowRule {
  /**
   * Regola storica di sola prossimità. Durante lo scorrimento o a seguito spento, una distanza
   * entro [slackPx] basta per seguire. Per distinguere la risalita dal ritorno usa [observe].
   */
  fun decide(
    follow: Boolean,
    scrolling: Boolean,
    distance: Int?,
    newItems: Boolean,
    grew: Boolean,
    revealed: Boolean,
    slackPx: Int,
  ): FluidFollowDecision = when {
    revealed -> FluidFollowDecision(true, FluidFollowAction.ScrollToEnd)
    scrolling -> FluidFollowDecision(distance != null && distance <= slackPx, FluidFollowAction.None)
    !follow -> FluidFollowDecision(distance != null && distance <= slackPx, FluidFollowAction.None)
    distance == null || (newItems && distance > slackPx) -> FluidFollowDecision(true, FluidFollowAction.ScrollToEnd)
    grew -> FluidFollowDecision(true, FluidFollowAction.ChaseGrowth)
    else -> FluidFollowDecision(true, FluidFollowAction.None)
  }

  /**
   * Regola direzionale della lista. [direction] è negativa quando si risale, positiva verso
   * il fondo, zero nelle soste e nelle variazioni di misura. Un passo del lettore prevale
   * anche quando arriva un altro elemento. Solo al ritorno vale il margine [slackPx].
   */
  fun observe(
    follow: Boolean, scrolling: Boolean, direction: Int, distance: Int?, newItems: Boolean, grew: Boolean,
    revealed: Boolean, slackPx: Int,
  ): FluidFollowDecision = when {
    direction < 0 -> FluidFollowDecision(false, FluidFollowAction.None)
    direction > 0 -> FluidFollowDecision(distance != null && distance <= slackPx, FluidFollowAction.None)
    scrolling || !follow && !revealed -> FluidFollowDecision(follow, FluidFollowAction.None)
    else -> decide(follow, false, distance, newItems, grew, revealed, slackPx)
  }

  /**
   * Regola storica per chi campiona una colonna con una tolleranza in entrambi i versi.
   * [FluidFollowAnswer] osserva anche le risalite più piccole e usa il margine solo al ritorno.
   */
  fun followColumn(follow: Boolean, value: Int, last: Int, max: Int, slackPx: Int): Boolean {
    var next = follow
    if (value < last - slackPx) next = false
    if (value >= max - slackPx) next = true
    return next
  }
}

/**
 * La lista di una conversazione e cio' che sa del fondo.
 *
 * [positioned] e' falso finche' la lista appena aperta non e' stata portata in fondo: fino ad
 * allora non si disegna (sono uno o due fotogrammi), cosi' non si vede la cima della conversazione
 * un attimo prima del salto. [follow] dice se la si sta seguendo; si salva con la posizione, perche'
 * tornando dalle impostazioni a meta' risposta il seguito deve riprendere da solo.
 */
@Stable
class FluidChatScroll(val list: LazyListState, positioned: Boolean, follow: Boolean) {
  var positioned by mutableStateOf(positioned)
  private val attached = mutableStateOf(follow)

  /** Il tasto per tornare in fondo è dell'app. Lo può mostrare quando questo stato è falso. */
  val following: State<Boolean> get() = attached
  var follow: Boolean by attached

  /** Cresce a ogni richiesta, anche se la posizione della lista è la stessa. */
  var reveals by mutableIntStateOf(0)
    private set

  internal var anchor by mutableStateOf<ChatAnchor?>(null)
    private set

  internal var pending: ChatDestination? = null
  internal var savedDistance: Int? = null
  // Valorizzata solo quando l'invio ha lasciato una domanda alta in cima. Una
  // riduzione della finestra non equivale a nuovo testo sotto la domanda.
  internal var heldContentHeight: Int? = null
  internal var heldContentWidth: Int? = null
  private var reader: ReadingPosition? = null
  private var restoringReader = false
  // requestScrollToItem aggiorna indice e scarto prima della misura della riga.
  internal var appPosition by mutableStateOf<Pair<Int, Int>?>(null)
  // Indice e scarto possono già coincidere sulla riga di prima, ma alla
  // prossima misura quella riga può essersi accorciata. Serve il nuovo layout.
  private var layoutBeforePosition: LazyListLayoutInfo? = null
  internal fun hasPositionMeasure(info: LazyListLayoutInfo): Boolean = info !== layoutBeforePosition
  private var positionScope: CoroutineScope? = null
  private var measurement: Job? = null
  private var measuredPosition: ReadingPosition? = null

  // Il flusso principale può ricevere la nuova misura e un delta esterno
  // insieme. Conserviamo il primo riferimento coerente solo per questa scelta.
  private fun capturePosition() {
    measurement = positionScope?.launch(Dispatchers.Main.immediate, start = CoroutineStart.UNDISPATCHED) {
      measuredPosition = snapshotFlow {
        if (!hasPositionMeasure(list.layoutInfo)) null
        else list.measuredFirstItem()?.let { ReadingPosition(it.index, -it.offset, it.key) }
      }.first { it != null }
    }
  }

  internal fun observePositions(scope: CoroutineScope?) {
    positionScope = scope
    if (scope == null) endPosition() else if (appPosition != null) capturePosition()
  }

  internal fun endPosition(): ReadingPosition? {
    measurement?.cancel()
    measurement = null
    appPosition = null
    layoutBeforePosition = null
    return measuredPosition.also { measuredPosition = null }
  }

  internal var restoredReaderKey: Any?
    get() = reader?.key
    set(key) {
      reader = key?.let { ReadingPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, it) }
    }

  // Prima della misura solo l'app può aver sostituito la posizione salvata.
  // Se invece il seguito entra a lista già montata, prevale il punto del lettore.
  internal suspend fun checkReaderAtMount() {
    val saved = reader ?: return
    if (list.layoutInfo.totalItemsCount != 0) {
      reader = null
      return
    }
    restoringReader = true
    val remapped = snapshotFlow {
      when {
        follow || list.layoutInfo.totalItemsCount > 0 -> false
        saved.index != list.firstVisibleItemIndex || saved.offset != list.firstVisibleItemScrollOffset -> true
        else -> null
      }
    }.first { it != null }
    if (remapped == true) reader = null
  }

  internal suspend fun restoreReader() {
    restoringReader = false
    val saved = reader ?: return
    reader = null
    if (follow || list.isScrollInProgress || list.lastScrolledBackward || list.lastScrolledForward) return
    // requestScrollToItem cambia subito la posizione, la misura invece arriva
    // dopo. Ricontrolliamo anche lo scarto prima di correggere la normalizzazione.
    if (list.measuredFirstItem() == null) return
    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == saved.key } ?: return
    // L'indice salvato può cadere su una riga più corta. Compose ha già
    // consumato parte dello scarto, anche se ora l'indice sembra corretto.
    if (item.index != list.firstVisibleItemIndex || saved.offset != list.firstVisibleItemScrollOffset) {
      guarded { list.scrollToItem(item.index, saved.offset) }
    }
  }

  internal fun endReaderObservation() {
    restoringReader = false
  }

  /**
   * Sceglie il punto di lettura dell'app e sospende il seguito. Come [LazyListState.requestScrollToItem],
   * richiede [index] con lo scarto [scrollOffset] in pixel alla prossima misura. Annulla anche un
   * ripristino pendente quando le coordinate richieste coincidono con quelle provvisorie del layout.
   * Compose può distribuire lo scarto fra più righe e le loro spaziature. Il seguito resta
   * spento anche scegliendo il fondo. Per riagganciare usa [jumpToEndAndFollow].
   * Se la riga cambia altezza valgono le misure successive al comando anche quando
   * la posizione richiesta coincide con quella che il lettore occupa già.
   */
  fun requestReadingPosition(index: Int, scrollOffset: Int = 0) {
    require(index >= 0)
    restoredReaderKey = null
    pending = null
    savedDistance = null
    hold(null)
    follow = false
    positioned = true
    endPosition()
    layoutBeforePosition = list.layoutInfo
    appPosition = index to scrollOffset
    list.requestScrollToItem(index, scrollOffset)
    capturePosition()
  }

  // Solo durante il primo allineamento la posizione misurata può essere
  // provvisoria. Se il seguito entra tardi, il punto è già del lettore.
  private fun provisionalReader(): ReadingPosition? {
    val saved = reader ?: return null
    if (!restoringReader || follow || list.isScrollInProgress ||
      list.lastScrolledBackward || list.lastScrolledForward || list.measuredFirstItem() == null) return null
    val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == saved.key } ?: return null
    return saved.copy(index = item.index)
  }

  /** Una domanda senza ancora porta in fondo, come nelle chat con un item per messaggio. */
  fun revealLatest() {
    anchor = null
    jumpToEndAndFollow()
  }

  /**
   * Mostra l'inizio dell'ultimo [fluidChatTurn], anche se è più alto dell'area utile.
   * L'item può arrivare dopo l'invio. Si attende la sua chiave fino a una risalita
   * del lettore, un altro comando o un cambio di conversazione.
   */
  fun revealTurn(anchorKey: Any) {
    anchor = ChatAnchor(anchorKey)
    request(ChatDestination.Question)
  }

  /**
   * Riaggancia e va alla fine della risposta, anche se la domanda è più alta della finestra.
   * Se sostituisce [requestReadingPosition] prima della posa, va in fondo alla prima misura utile.
   */
  fun jumpToEndAndFollow() = request(ChatDestination.End)

  private fun request(destination: ChatDestination) {
    // Un posizionamento già consegnato alla lista sarà comunque misurato.
    // Ne conserviamo il riferimento fino a quella misura, così non consuma
    // il comando più recente come se il lettore si fosse mosso.
    heldContentHeight = null
    heldContentWidth = null
    restoredReaderKey = null
    pending = destination
    follow = true
    reveals++
  }

  companion object {
    // I primi quattro valori e la chiave restano leggibili anche dai salvataggi precedenti.
    val Saver: Saver<FluidChatScroll, Any> = saverFor(null)

    internal fun saverFor(conversation: String?) = listSaver<FluidChatScroll, Any?>(
      save = { scroll ->
        // Salvataggio possibile anche tra la misura e la correzione della riga.
        val list = scroll.list
        val provisional = scroll.provisionalReader()
        val index = provisional?.index ?: list.firstVisibleItemIndex
        val offset = provisional?.offset ?: list.firstVisibleItemScrollOffset
        val reader = when {
          scroll.follow -> null
          provisional != null -> provisional.key
          list.layoutInfo.totalItemsCount == 0 ->
            scroll.reader?.takeIf { it.index == index && it.offset == offset }?.key
          else -> list.measuredFirstItem()?.key?.takeIf { canBeSaved(it) }
        }
        listOf(
          index, offset,
          if (scroll.positioned) 1 else 0, if (scroll.follow) 1 else 0, scroll.anchor?.key,
          scroll.pending?.name, scroll.list.remaining(), scroll.heldContentHeight, conversation,
          scroll.heldContentWidth, reader,
        )
      },
      restore = { saved ->
        // Gli input di rememberSaveable cambiano in composizione, ma non validano
        // uno stato già salvato quando la pagina viene ricreata per un'altra chat.
        val owner = saved.getOrNull(8)
        if (owner != null && conversation != null && owner != conversation) return@listSaver null
        FluidChatScroll(LazyListState(saved[0] as Int, saved[1] as Int), positioned = saved[2] == 1, follow = saved[3] == 1)
          .apply {
            anchor = saved.getOrNull(4)?.let(::ChatAnchor)
            if (follow) {
              pending = ChatDestination.entries.find { it.name == saved.getOrNull(5) }
              savedDistance = saved.getOrNull(6) as? Int
              heldContentHeight = saved.getOrNull(7) as? Int
              heldContentWidth = saved.getOrNull(9) as? Int
              // La prima misura può contenere solo la cronologia o avere un altro prefisso.
              // La cima raggiunta ha ancora la sua misura, a differenza di un invio nuovo.
              if (heldContentHeight != null && anchor != null) pending = ChatDestination.Question
            } else {
              restoredReaderKey = saved.getOrNull(10)
            }
          }
      },
    )
  }
}

internal enum class ChatDestination { Question, End }

/** Il tipo dell'item distingue la misura del testo da quella dello spazio riservato. */
internal class ChatAnchor(val key: Any) {
  var contentSize by mutableStateOf(IntSize.Zero)
  val contentHeight: Int get() = contentSize.height
  var approachedCount: Int? = null
}

/**
 * Un turno della lista, con la domanda per prima e la risposta sotto. Solo il turno indicato da
 * [FluidChatScroll.revealTurn] occupa almeno l'area utile della lista. Il minimo è quello della LazyColumn
 * al netto dei due padding, anche in FluidScreen, e cambia insieme alla tastiera. Il segnaposto dietro
 * al testo non aggiunge né un item né un nodo per TalkBack.
 */
fun LazyListScope.fluidChatTurn(scroll: FluidChatScroll, key: Any, content: @Composable ColumnScope.() -> Unit) {
  val anchor = scroll.anchor?.takeIf { it.key == key }
  item(key = key, contentType = anchor) {
    Box {
      if (anchor != null) Spacer(Modifier.fillParentMaxHeight())
      // Registriamo insieme il vincolo orizzontale e l'altezza naturale. La larghezza
      // occupata da una riga di testo può cambiare anche solo perché Aria sta scrivendo.
      val measure = if (anchor == null) Modifier else Modifier.layout { measurable, constraints ->
        val body = measurable.measure(constraints)
        anchor.contentSize = IntSize(constraints.maxWidth, body.height)
        layout(body.width, body.height) { body.place(0, 0) }
      }
      Column(measure, content = content)
    }
  }
}

/**
 * Una lista per conversazione. La chiave viene da [FluidChatScrollKeys]: cambia quando si apre un'altra
 * conversazione o una chat nuova, e allora la lista riparte e si porta in fondo; resta quando si
 * torna da un'altra pagina, e allora la posizione salvata torna com'era.
 */
@Composable
fun rememberFluidChatScroll(key: String): FluidChatScroll {
  val saver = remember(key) { FluidChatScroll.saverFor(key) }
  return rememberSaveable(key, saver = saver) { FluidChatScroll(LazyListState(), positioned = false, follow = true) }
}

/**
 * Quale lista mostra la chat. Di solito una per conversazione; l'eccezione e' la chat nuova che
 * nasce su disco mentre l'assistente le risponde: e' la stessa pagina, e cambiarle lista vorrebbe
 * dire rifarla da capo (e nasconderla per un fotogramma) proprio mentre la prima risposta arriva.
 * Allora la conversazione appena nata eredita la chiave della chat nuova.
 *
 * Campi semplici e non stato: li scrive la composizione con gli stessi ingressi e lo stesso esito,
 * e si salvano con la pagina ([Saver]). Pura, e provata da `FluidChatScrollKeysTest`.
 */
class FluidChatScrollKeys(
  private var epoch: Int = 0,
  private var last: Long? = null,
  private var adopted: Long? = null,
  private var bornHere: Boolean = false,
) {
  fun keyFor(conversationId: Long?, liveShown: Boolean): String {
    if (conversationId == null) {
      if (last != null) {
        epoch++
        last = null
        adopted = null
      }
      // Una chat nuova con una domanda in corso: quando nascera' su disco sara' ancora lei.
      bornHere = liveShown
      return "nuova-$epoch"
    }
    if (conversationId != last) {
      adopted = if (last == null && bornHere) conversationId else null
      bornHere = false
      last = conversationId
    }
    return if (conversationId == adopted) "nuova-$epoch" else "c-$conversationId"
  }

  companion object {
    val Saver: Saver<FluidChatScrollKeys, Any> = listSaver<FluidChatScrollKeys, Long>(
      save = { listOf(it.epoch.toLong(), it.last ?: NoId, it.adopted ?: NoId, if (it.bornHere) 1L else 0L) },
      restore = { FluidChatScrollKeys(it[0].toInt(), it[1].takeIf { id -> id != NoId }, it[2].takeIf { id -> id != NoId }, it[3] == 1L) },
    )
    private const val NoId = Long.MIN_VALUE
  }
}

@Composable
fun rememberFluidChatScrollKeys(): FluidChatScrollKeys = rememberSaveable(saver = FluidChatScrollKeys.Saver) { FluidChatScrollKeys() }

/**
 * Segue la risposta finché il lettore non risale. Si compone una volta accanto alla lista che usa
 * [FluidChatScroll.list]. Per la domanda in cima usa [fluidChatTurn] e passa la sua chiave a
 * [FluidChatScroll.revealTurn]. A riposo `snapshotFlow` non chiede fotogrammi.
 */
@Composable
fun FluidFollowBottom(scroll: FluidChatScroll) {
  val slack = with(LocalDensity.current) { FollowSlack.toPx() }.toInt()
  // Cambiare la preferenza durante una corsa non deve cancellarne la destinazione.
  val reduced by rememberUpdatedState(LocalFluidMotionPolicy.current.reducedMotion)
  val positionScope = rememberCoroutineScope()
  DisposableEffect(scroll) {
    scroll.observePositions(positionScope)
    onDispose { scroll.observePositions(null) }
  }
  // LaunchedEffect può partire quando il primo layout ha già normalizzato lo scarto.
  // Ascoltiamo subito gli eventuali requestScrollToItem dell'app, solo fino a quella
  // misura. Lo scorrimento resta nel normale effetto della lista.
  if (scroll.restoredReaderKey != null) {
    DisposableEffect(scroll) {
      val check = positionScope.launch(Dispatchers.Main.immediate, start = CoroutineStart.UNDISPATCHED) { scroll.checkReaderAtMount() }
      onDispose {
        check.cancel()
        scroll.endReaderObservation()
      }
    }
  }
  LaunchedEffect(scroll, slack) {
    val list = scroll.list
    val count = snapshotFlow { list.layoutInfo.totalItemsCount }
    if (scroll.positioned) {
      // Anche se un comando sostituisce il lettore durante il caricamento,
      // il primo riferimento deve essere una misura con dati.
      count.first { it > 0 }
      scroll.restoreReader()
    } else {
      withTimeoutOrNull(FirstLayoutTimeoutMillis) { count.first { it > 0 } }
      // Durante l'attesa l'app può aver già scelto un punto di lettura.
      if (!scroll.positioned && scroll.pending == null) scroll.follow = guarded { list.jumpToEnd() }
      scroll.positioned = true
    }
    var previous = scroll.sample()
    // Al fondo interessa la distanza salvata. Quando la domanda alta è ancora
    // in cima conta invece l'altezza del contenuto, escluso lo spazio di riserva.
    scroll.savedDistance?.let { previous = previous.copy(distance = it) }
    scroll.savedDistance = null
    snapshotFlow { scroll.sample() }.collect { sample ->
      var before = previous
      previous = sample
      sample.appPosition?.let { (index, offset) ->
        // Finché lo stato anticipa la geometria, la distanza è ancora quella
        // vecchia. La posizione scelta non è un gesto verso il fondo.
        if (!sample.measured) return@collect
        val measured = scroll.endPosition()
        // Compose può consumare lo scarto sulle righe precedenti, anche se
        // nello stesso giro cambiano altezza. Se la riga chiesta è ancora
        // misurata, la sua posizione include già gli spazi e ogni delta
        // intervenuto. Altrimenti la prima misura è il nuovo riferimento.
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        val origin = if (item != null) {
          val delta = -item.offset - offset
          sample.position.copy(offset = sample.position.offset - delta)
        } else {
          measured ?: sample.position
        }
        before = sample.copy(position = origin)
      }
      val resized = sample.resizedFrom(before)
      val reference = sample.referenceIndex(before, list)
      val direction = sample.readerDirection(before, reference)
      if (!scroll.follow && resized && direction == 0 && sample.position.directionFrom(reference, before.position.offset) < 0 && !sample.scrolling) {
        // La LazyColumn può aver limitato la posizione al vecchio minimo del turno per una
        // misura. Quando lo spazio si allarga di nuovo, mantieni il punto del lettore.
        guarded { list.scrollToItem(reference, before.position.offset) }
        previous = scroll.sample()
        return@collect
      }
      val holding = scroll.heldContentHeight != null && scroll.follow && direction == 0
      val atQuestion = sample.anchor != null && sample.anchor === scroll.anchor
      val contentGrew = holding && atQuestion && scroll.grewAtSameWidth(sample)
      if (holding && atQuestion && !contentGrew) {
        if (sample.scrolling) return@collect
        scroll.pending = null
        scroll.hold(sample)
        if (sample.questionOffset != 0) {
          scroll.follow = guarded { list.scrollToItem(sample.count - 1) }
          previous = scroll.sample()
        }
        return@collect
      }
      // Durante il ripristino il turno corretto può non essere ancora presente.
      // Solo un gesto, un comando diverso o la crescita reale liberano la cima.
      if (contentGrew) scroll.pending = null
      if (!holding || scroll.pending != ChatDestination.Question) scroll.hold(null)
      val decision = FluidFollowRule.observe(
        scroll.follow, sample.scrolling, direction, sample.distance,
        sample.count > before.count && (sample.lastKey == null || sample.lastKey != before.lastKey),
        contentGrew || sample.distance != null && sample.distance > (before.distance ?: 0), scroll.pending != null, slack,
      )
      scroll.follow = decision.follow
      if (!decision.follow || direction != 0) scroll.pending = null
      if (decision.action == FluidFollowAction.None || sample.count == 0) return@collect
      val target = scroll.pending ?: ChatDestination.End
      // Da lontano possiamo avvicinarci una volta all'ultimo indice noto. Se
      // appartiene al turno precedente aspettiamo la misura della chiave giusta.
      if (target == ChatDestination.Question && sample.anchor !== scroll.anchor &&
        (sample.distance != null || scroll.anchor?.approachedCount == sample.count)
      ) return@collect
      scroll.pending = target
      // Il salto chiesto nello stesso giro sostituisce la posa di lettura.
      // Completiamo quel posizionamento una sola volta, già sul fondo voluto.
      val replacesReading = target == ChatDestination.End && sample.appPosition != null
      val finished = guarded {
        scroll.travel(sample, target, immediate = { reduced || holding || replacesReading || decision.action == FluidFollowAction.ChaseGrowth })
      }
      val after = scroll.sample()
      if (after.reveals == sample.reveals) {
        if (!finished) scroll.follow = false
        when {
          !scroll.follow -> {
            scroll.pending = null
            scroll.hold(null)
          }
          after.count != sample.count -> Unit // nuova destinazione da misurare
          target == ChatDestination.End -> scroll.pending = null
          after.anchor !== scroll.anchor -> scroll.anchor?.approachedCount = after.count
          after.questionOffset == 0 -> {
            scroll.pending = null
            // Il prefisso può aver spinto l'item fuori vista. Solo ora conosciamo
            // la misura da confrontare con quella salvata prima dello smontaggio.
            if (scroll.grewAtSameWidth(after)) {
              scroll.hold(null)
              scroll.follow = guarded { list.jumpToEnd() }
            } else if (holding || after.contentHeight > after.room) {
              scroll.hold(after)
            }
          }
        }
      }
      previous = scroll.sample().copy(reveals = sample.reveals, count = sample.count)
    }
  }
}

// Se larghezza e contenuto cambiano nella stessa misura, il testo ridisposto
// diventa il nuovo riferimento. La prima crescita a larghezza stabile segue il fondo.
private fun FluidChatScroll.grewAtSameWidth(sample: FollowSample): Boolean {
  val height = heldContentHeight ?: return false
  return (heldContentWidth == null || heldContentWidth == sample.contentWidth) && sample.contentHeight > height
}

private fun FluidChatScroll.hold(sample: FollowSample?) {
  heldContentHeight = sample?.contentHeight
  heldContentWidth = sample?.contentWidth
}

private fun LazyListState.measuredFirstItem() = layoutInfo.visibleItemsInfo.firstOrNull {
  it.index == firstVisibleItemIndex && it.offset == -firstVisibleItemScrollOffset
}

internal data class ReadingPosition(val index: Int, val offset: Int, val key: Any?) {
  fun directionFrom(previousIndex: Int, previousOffset: Int): Int =
    if (index == previousIndex) offset.compareTo(previousOffset) else index.compareTo(previousIndex)
}

private data class FollowSample(
  val position: ReadingPosition, val scrolling: Boolean, val distance: Int?, val count: Int, val reveals: Int,
  val room: Int, val lastSize: Int, val lastKey: Any?, val anchor: ChatAnchor?,
  val contentHeight: Int, val contentWidth: Int, val questionOffset: Int?,
  val appPosition: Pair<Int, Int>?, val measured: Boolean,
) {
  fun resizedFrom(before: FollowSample): Boolean = room != before.room

  // Un inserimento in testa sposta gli indici. Se insieme è cambiata anche
  // la prima riga, cerchiamo il nuovo indice della vecchia riga di riferimento.
  fun referenceIndex(before: FollowSample, list: LazyListState): Int {
    val old = before.position
    if (old.key == null) return old.index
    if (old.key == position.key) return position.index
    if (count == before.count) return old.index
    return list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == old.key }?.index ?: old.index
  }

  fun readerDirection(before: FollowSample, reference: Int): Int {
    if (before.count == 0 || count == 0) return 0
    val direction = position.directionFrom(reference, before.position.offset)
    // Quando il viewport si allarga Compose arretra fino al bordo del contenuto. Nel
    // turno corto può usare ancora l'altezza minima della misura precedente. Il delta
    // che oltrepassa quel bordo è invece una risalita, anche senza DragInteraction.
    if (direction < 0 && distance == 0) return 0
    if (direction < 0 && resizedFrom(before) && distance != null &&
      distance <= (lastSize - before.lastSize).coerceAtLeast(0)
    ) return 0
    return direction
  }
}

private fun FluidChatScroll.sample(): FollowSample {
  val info = list.layoutInfo
  val index = list.firstVisibleItemIndex
  // Il primo item di visibleItemsInfo può essere nel padding sotto la barra.
  val first = info.visibleItemsInfo.firstOrNull { it.index == index }
  val last = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 }
  val marker = last?.contentType as? ChatAnchor
  return FollowSample(
    ReadingPosition(index, list.firstVisibleItemScrollOffset, first?.key),
    list.isScrollInProgress, list.remaining(), info.totalItemsCount, reveals,
    info.viewportEndOffset - info.afterContentPadding, last?.size ?: 0, last?.key, marker,
    marker?.contentHeight ?: 0, marker?.contentSize?.width ?: 0, last?.offset,
    appPosition, appPosition == null || hasPositionMeasure(info) && first?.offset == -list.firstVisibleItemScrollOffset,
  )
}

/**
 * Distanza in pixel dal fondo della risposta al bordo sopra il composer. Lo spazio libero di
 * [fluidChatTurn] non conta. Null quando l'ultimo item è fuori vista.
 */
fun LazyListState.distanceToEnd(): Int? = remaining(includeSpace = false)

// La corsa verso la domanda, a differenza della misura del contenuto, include il posto sotto di lei.
private fun LazyListState.remaining(includeSpace: Boolean = true): Int? {
  val info = layoutInfo
  val last = info.visibleItemsInfo.lastOrNull() ?: return null
  if (last.index != info.totalItemsCount - 1) return null
  val size = if (includeSpace) last.size else (last.contentType as? ChatAnchor)?.contentHeight ?: last.size
  return (last.offset + size + info.afterContentPadding - info.viewportEndOffset).coerceAtLeast(0)
}

/** Va in fondo in un solo fotogramma, anche quando l'ultimo messaggio è più alto dello schermo. */
suspend fun LazyListState.jumpToEnd() {
  val total = layoutInfo.totalItemsCount
  if (total == 0) return
  if (remaining() == null) scrollToItem(total - 1)
  remaining()?.takeIf { it > 0 }?.let { scrollBy(it.toFloat()) }
}

/**
 * Una sola mutazione dalla prima riga lontana fino all'ultimo pixel. Finché il turno non è
 * visibile Compose stima la distanza. Appena entra nel viewport usiamo il bordo richiesto,
 * rimisurato a ogni passo anche se la risposta cresce. Ogni fotogramma confronta la posizione
 * con quella lasciata da noi prima di cambiare obiettivo o passare al movimento ridotto.
 */
private suspend fun FluidChatScroll.travel(start: FollowSample, target: ChatDestination, immediate: () -> Boolean) {
  val index = start.count - 1
  list.scroll {
    val scope = LazyLayoutScrollScope(list, this)
    fun remaining(): Int {
      val item = list.layoutInfo.visibleItemsInfo.lastOrNull { it.index == index }
        ?: return scope.calculateDistanceTo(index)
      return if (target == ChatDestination.Question) item.offset else list.remaining() ?: 0
    }
    fun arrive() {
      if (list.remaining() == null) scope.snapToItem(index)
      scrollBy(remaining().toFloat())
    }
    if (immediate()) {
      arrive()
      return@scroll
    }
    val initial = remaining().toFloat()
    if (initial == 0f) return@scroll
    var expected = start
    var previous = 0f
    AnimationState(0f).animateTo(initial, FollowSpec) {
      val now = sample()
      when {
        now.readerDirection(expected, now.referenceIndex(expected, list)) < 0 -> {
          follow = false
          cancelAnimation()
        }
        reveals != start.reveals || !follow || now.count != start.count -> cancelAnimation()
        immediate() || value == initial -> {
          arrive()
          cancelAnimation()
        }
        else -> {
          val fraction = ((value - previous) / (initial - previous)).coerceIn(0f, 1f)
          scrollBy(remaining() * fraction)
          previous = value
          expected = sample()
          if (remaining() == 0) cancelAnimation()
        }
      }
    }
  }
}

private val FollowSpec: AnimationSpec<Float> = FluidMotion.snappy()

/** Una corsa interrotta dal dito stacca il seguito senza cancellare l'ascolto della lista. */
private suspend inline fun guarded(block: () -> Unit): Boolean = try {
  block()
  true
} catch (e: CancellationException) {
  currentCoroutineContext().ensureActive()
  false
}

/**
 * Il corpo di una risposta. Anche quando Aria è in attesa, una risalita stacca il seguito.
 * Il margine di 12 dp conta solo al ritorno. Senza crescita non ci sono sveglie periodiche.
 */
@Composable
fun FluidFollowAnswer(scroll: ScrollState, following: Boolean) {
  FollowAnswer(scroll, following, remember(scroll) { mutableStateOf(true) })
}

/** Nel vetro di Aria il punto scelto dal lettore sopravvive alla ricreazione del pannello. */
@Composable
internal fun FollowAnswer(scroll: ScrollState, following: Boolean, attached: MutableState<Boolean>) {
  val slack = with(LocalDensity.current) { 12.dp.toPx() }.toInt()
  val enabled by rememberUpdatedState(following)
  val reduced by rememberUpdatedState(LocalFluidMotionPolicy.current.reducedMotion)
  LaunchedEffect(scroll, slack, attached) {
    var follow by attached
    var last = scroll.value
    snapshotFlow { Triple(scroll.value, scroll.maxValue, enabled) }.collect { (value, max, writing) ->
      if (value < last && value < max && last != Int.MAX_VALUE) follow = false
      if (value > last && value >= max - slack) follow = true
      last = value
      if (!writing || !follow || max == Int.MAX_VALUE || value >= max || scroll.isScrollInProgress) return@collect
      if (!reduced) delay(FollowIntervalMillis)
      // Il lettore può aver richiamato la risposta precedente durante l'attesa.
      if (!enabled || !follow || scroll.value != value || scroll.isScrollInProgress) return@collect
      follow = scroll.followAnswerToEnd { reduced }
      last = scroll.value
    }
  }
}

// Come nella lista, un delta grezzo non annulla la mutazione di Compose. Verifichiamo
// la posizione prima di ogni passo, compreso quello conclusivo.
private suspend fun ScrollState.followAnswerToEnd(reduced: () -> Boolean): Boolean {
  if (reduced()) return guarded { scrollTo(maxValue) }
  var interrupted = false
  val finished = guarded {
    scroll {
      val start = value
      val distance = (maxValue - start).toFloat()
      var expected = start
      var previous = 0f
      AnimationState(0f).animateTo(distance, FollowSpec) {
        val current = this@followAnswerToEnd.value
        when {
          current < expected && current < maxValue -> {
            interrupted = true
            cancelAnimation()
          }
          reduced() || value == distance -> {
            scrollBy((maxValue - current).toFloat())
            cancelAnimation()
          }
          else -> {
            // Un avanzamento esterno accorcia la strada. Ripartire dalla
            // traiettoria assoluta riporterebbe indietro il testo sotto il dito.
            val fraction = ((value - previous) / (distance - previous)).coerceIn(0f, 1f)
            scrollBy((maxValue - current) * fraction)
            previous = value
            expected = this@followAnswerToEnd.value
          }
        }
      }
    }
  }
  return finished && !interrupted
}

/** Ogni quanto si torna in fondo nella card. */
private const val FollowIntervalMillis = 120L
