package dev.antigravity.fluidengine.ui.fluid.viewer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * F8.31 · Le parti del preset delle pagine che nascono dalle capacità della sorgente (FluidPageCapabilities.kt): la
 * richiesta della password, il foglio dell'indice, i collegamenti toccabili e la selezione del testo. Sono interne: il
 * preset le mette da sé quando la sorgente le dichiara.
 */

/**
 * La richiesta della password al posto delle pagine: il titolo, la frase col nome del file, il campo, «Apri» e l'errore
 * che si legge anche con TalkBack. Un tentativo sbagliato svuota il campo e lascia il fuoco lì, come lo sblocco di
 * Anteprima.
 *
 * F8.61 (E-44 di Pampa Archive): **lo sfoglio passa al file accanto anche partendo dal campo.** Il campo di testo tiene
 * per sé ogni trascinamento che comincia su di lui, e nel visore di una cartella la pagina della password diventava un
 * vicolo cieco: il campo è largo quanto la colonna, e uno scorrimento a metà schermo ci passava sopra. Finché il campo non
 * ha il fuoco, sopra di lui sta [ViewerPasswordTapOnly]: prende solo il tocco (che dà il fuoco e la tastiera) e lascia lo
 * sfoglio al pager. L'occhio che mostra la password resta scoperto. Col fuoco il campo è di nuovo tutto suo (il cursore,
 * la pressione lunga per incollare).
 */
@Composable
internal fun ViewerPagesPassword(
  source: FluidPagePassword,
  fileName: String?,
  strings: FluidPagesPresetStrings,
  modifier: Modifier = Modifier,
) {
  var password by remember(source) { mutableStateOf("") }
  var wrong by remember(source) { mutableStateOf(false) }
  var failed by remember(source) { mutableStateOf(false) }
  var working by remember(source) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  val submit = submit@{
    if (working || password.isEmpty()) return@submit
    working = true
    val attempt = password
    scope.launch {
      try {
        val opened = source.unlock(attempt)
        wrong = !opened
        failed = false
        if (!opened) password = ""
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        failed = true
      } finally {
        working = false
      }
    }
    Unit
  }
  Box(modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
    Column(
      Modifier.widthIn(max = ViewerMixProfile.ColumnWidth).fillMaxWidth().padding(horizontal = FluidScreenDefaults.HorizontalPadding),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(strings.passwordTitle, Modifier.semantics { heading() }, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.titleLarge.viewerSize(20f, FontWeight.Bold))
      Text(fileName?.let(strings.passwordMessageFor) ?: strings.passwordMessage, textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium.viewerSize(15f))
      val focus = remember { FocusRequester() }
      var fieldFocused by remember(source) { mutableStateOf(false) }
      Box(Modifier.fillMaxWidth()) {
        FluidPasswordField(
          value = password,
          onValueChange = { password = it; if (it.isNotEmpty()) wrong = false },
          modifier = Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { fieldFocused = it.hasFocus },
          rules = null,
          newPassword = false,
          label = strings.password,
          enabled = !working,
          isError = wrong || failed,
          supportingText = null,
          keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        if (!fieldFocused && !working) ViewerPasswordTapOnly(focus, Modifier.matchParentSize())
      }
      val message = when {
        failed -> strings.passwordFailed
        wrong -> strings.passwordWrong
        else -> null
      }
      if (message != null) Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium.viewerSize(14f))
      FluidButton(strings.unlock, { submit() }, enabled = password.isNotEmpty() && !working, loading = working, fillWidth = true)
    }
  }
}

/**
 * F8.61 · Lo strato sopra il campo della password che prende solo il tocco: dà il fuoco al campo (e la tastiera) e non
 * trattiene i trascinamenti, che arrivano al pager del visore come sul resto della pagina. Lascia scoperta la fine del
 * campo, dove sta l'occhio che mostra la password. Non ha semantica: TalkBack arriva al campo come prima.
 */
@Composable
private fun ViewerPasswordTapOnly(focus: FocusRequester, modifier: Modifier) {
  val keyboard = LocalSoftwareKeyboardController.current
  Box(modifier.padding(end = ViewerPasswordEyeReserve).pointerInput(focus) {
    detectTapGestures(onTap = {
      focus.requestFocus()
      keyboard?.show()
    })
  })
}

/**
 * La fine del campo lasciata scoperta: solo il tasto dell'occhio (24 dp) e il margine del campo dopo di lui (12 dp). Il
 * tasto è un tasto: come «Apri», lascia passare lo sfoglio. Il resto del campo, fino al tasto, sta sotto lo strato.
 */
private val ViewerPasswordEyeReserve = FluidFieldTrailingSize + FluidTextFieldHorizontalPadding

/** Il foglio dell'indice: le voci rientrate per livello, il numero della pagina in fondo, un tocco porta lì. */
@Composable
internal fun ViewerOutlineSheet(
  visible: Boolean,
  items: List<FluidPageOutlineItem>,
  count: Int,
  strings: FluidPagesPresetStrings,
  onGo: (Int) -> Unit,
  onDismiss: () -> Unit,
) {
  val rows = remember(items) { items.flatMap { it.flatten() } }
  FluidGlassSheet(visible = visible, onDismissRequest = onDismiss, paneTitle = strings.outline,
    detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large)) {
    LazyColumn(Modifier.fillMaxSize()) {
      item {
        Text(strings.outline, Modifier.padding(FluidScreenDefaults.HorizontalPadding).semantics { heading() },
          style = MaterialTheme.typography.titleLarge.viewerSize(18f, FontWeight.Bold))
      }
      items(rows) { (depth, item) ->
        val page = item.page?.takeIf { it in 0 until count }
        Row(
          Modifier.fillMaxWidth().heightIn(min = FluidGlassSize.Regular.touchTarget)
            .then(if (page != null) Modifier.fluidPressable(onClick = { onGo(page) }, role = Role.Button) else Modifier)
            .semantics(mergeDescendants = true) {
              if (page != null) contentDescription = strings.outlineEntry(item.title, page + 1)
            }
            .padding(start = FluidScreenDefaults.HorizontalPadding + OutlineIndent * depth.coerceAtMost(OutlineMaxIndent),
              end = FluidScreenDefaults.HorizontalPadding, top = 8.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(item.title.ifBlank { strings.outlineUntitled }, Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = (if (depth == 0) MaterialTheme.typography.bodyLarge.viewerSize(16f, FontWeight.SemiBold)
              else MaterialTheme.typography.bodyLarge.viewerSize(15f)))
          if (page != null) Text("${page + 1}", Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium.viewerSize(14f).copy(fontFeatureSettings = "tnum"))
        }
      }
    }
  }
}

private val OutlineIndent = 18.dp
private const val OutlineMaxIndent = 6

/**
 * I collegamenti della pagina, sopra di lei: un bersaglio trasparente per ognuno, grande almeno quanto il riquadro del
 * documento, con il nome per TalkBack («Vai a pagina 3», «Collegamento: esempio.it»). Uno esterno con uno schema non
 * ammesso non c'è.
 */
@Composable
internal fun ViewerPageLinks(
  links: List<FluidPageLink>,
  count: Int,
  strings: FluidPagesPresetStrings,
  onGoTo: (page: Int, top: Float?) -> Unit,
) {
  val uri = LocalUriHandler.current
  // R38 · E-139: nel visore sigillato un collegamento esterno non si apre (e non c'è): restano quelli fra le pagine.
  val sealed = currentFluidViewerSealed()
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val width = constraints.maxWidth.toFloat()
    val height = constraints.maxHeight.toFloat()
    for (link in links) {
      val page = link.page?.takeIf { it in 0 until count }
      val external = link.uri?.takeIf { page == null && link.isSafeExternal && !sealed }
      if (page == null && external == null) continue
      val b = link.bounds
      val left = (b.left.coerceIn(0f, 1f) * width).roundToInt()
      val top = (b.top.coerceIn(0f, 1f) * height).roundToInt()
      val w = ((b.right.coerceIn(0f, 1f) - b.left.coerceIn(0f, 1f)) * width).coerceAtLeast(1f)
      val h = ((b.bottom.coerceIn(0f, 1f) - b.top.coerceIn(0f, 1f)) * height).coerceAtLeast(1f)
      val label = if (page != null) strings.linkToPage(page + 1) else strings.linkExternal(linkHost(external!!))
      Box(
        Modifier.offset { IntOffset(left, top) }
          .size(with(density) { w.toDp() }, with(density) { h.toDp() })
          .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = label) {
            if (page != null) onGoTo(page, link.top)
            else try { uri.openUri(external!!.trim()) } catch (_: Exception) { }
          }
          .semantics { contentDescription = label },
      )
    }
  }
}

/** Il nome breve di un indirizzo per TalkBack: l'host di un `https://…`, l'indirizzo di un `mailto:`, il numero di un `tel:`. */
internal fun linkHost(uri: String): String {
  val trimmed = uri.trim()
  val scheme = trimmed.substringBefore(':').lowercase()
  return when (scheme) {
    "mailto", "tel" -> trimmed.substringAfter(':').substringBefore('?')
    else -> trimmed.substringAfter("://", trimmed).substringBefore('/').substringBefore('?').removePrefix("www.")
  }.ifBlank { trimmed }
}

/** La selezione del testo nel documento: una pagina sola, da [anchor] a [focus] (estremi compresi). */
@Stable
internal class ViewerTextSelection {
  var page: Int by mutableIntStateOf(-1)
    private set
  var anchor: Int by mutableIntStateOf(-1)
  var focus: Int by mutableIntStateOf(-1)
  var layout: FluidPageTextLayout? by mutableStateOf(null)
    private set

  val active: Boolean get() = page >= 0 && anchor >= 0 && focus >= 0
  val range: IntRange get() = if (!active) IntRange.EMPTY else min(anchor, focus)..max(anchor, focus)
  val text: String get() = layout?.textOf(range).orEmpty()

  fun select(page: Int, layout: FluidPageTextLayout, range: IntRange) {
    if (range.isEmpty()) return clear()
    this.page = page
    this.layout = layout
    anchor = range.first
    focus = range.last
  }

  fun clear() {
    page = -1
    anchor = -1
    focus = -1
    layout = null
  }
}

/**
 * Il testo della pagina sopra di lei: TalkBack la legge come testo (e ha «Copia il testo della pagina»), una presa lunga
 * seleziona la parola e il dito che resta giù allarga la selezione. Un tocco altrove la toglie; il tocco breve non si
 * consuma: resta del visore (le barre).
 *
 * R6 (scelta di Alessio del 30/11): la selezione è quella di «Leggi testo», dal pezzo comune di [FluidTextSelectionMenu].
 * Le maniglie sono quelle di iOS ([drawFluidTextSelectionHandles]: la sbarra col pallino, all'inizio in alto e alla fine
 * in basso) e il dito le prende e le sposta subito, un carattere alla volta. Il menu è di vetro, con «Copia», «Seleziona
 * tutto» e «Condividi», nel livello dello schermo del visore: resta intero e almeno 8 dp dentro lo schermo, e segue la
 * selezione mentre la colonna scorre ([viewport]).
 */
@Composable
internal fun ViewerPageTextLayer(
  index: Int,
  layout: FluidPageTextLayout,
  selection: ViewerTextSelection,
  strings: FluidPagesPresetStrings,
  viewport: ViewerViewport? = null,
) {
  val clipboard = LocalClipboardManager.current
  val context = LocalContext.current
  val sealed = currentFluidViewerSealed()
  val mine = selection.page == index
  val highlight = MaterialTheme.colorScheme.primary
  val tracking: (() -> Unit)? = remember(viewport) { viewport?.let { v -> { v.track() } } }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = constraints.maxWidth.toFloat()
    val height = constraints.maxHeight.toFloat()
    val rects = if (mine) layout.rects(selection.range) else emptyList()
    Box(
      Modifier.fillMaxSize()
        .semantics {
          if (!layout.isBlank) {
            text = AnnotatedString(layout.textOf(layout.text.indices))
            // R38 · E-139: il testo resta per TalkBack; nel visore sigillato senza «Copia il testo della pagina».
            if (!sealed) customActions = listOf(CustomAccessibilityAction(strings.copyPageText) {
              clipboard.setText(AnnotatedString(layout.textOf(layout.text.indices))); true
            })
          }
        }
        .drawBehind {
          for (r in rects) drawRect(highlight.copy(alpha = SelectionAlpha), Offset(r.left * size.width, r.top * size.height),
            Size(r.width * size.width, r.height * size.height))
          if (rects.isNotEmpty()) {
            val first = rects.first()
            val last = rects.last()
            drawFluidTextSelectionHandles(
              Offset(first.left * size.width, first.top * size.height), Offset(first.left * size.width, first.bottom * size.height),
              Offset(last.right * size.width, last.top * size.height), Offset(last.right * size.width, last.bottom * size.height),
              highlight,
            )
          }
        }
        .pointerInput(index, layout) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // R6 (review W1, difetto 1): le misure del nodo adesso (`size`), non quelle della composizione in cui il gesto
            // è nato. Lo zoom e una finestra che cambia larghezza senza ricreazione (una rotazione con `configChanges`, la
            // finestra divisa) non riavviano il gesto: con la larghezza di prima, a 400% il dito cadeva su un carattere
            // al quadruplo della distanza, fuori dal testo, e non si selezionava niente.
            val nowWidth = size.width.toFloat()
            val nowHeight = size.height.toFloat()
            // R6: le maniglie di «Leggi testo». Un dito su una maniglia ne sposta il capo, subito e senza presa lunga.
            val edge = if (selection.page == index) {
              handleUnder(layout, selection.range, down.position, nowWidth, nowHeight, FluidTextSelectionDefaults.HandleSlop.toPx())
            } else null
            if (edge != null) {
              down.consume()
              while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                  change.consume()
                  break
                }
                val at = layout.charAt(change.position.x / nowWidth, change.position.y / nowHeight, tolerance = HandleTolerance)
                if (at >= 0) moveEdge(selection, at, start = edge == FluidTextSelectionEdge.Start)
                change.consume()
              }
              return@awaitEachGesture
            }
            var finished = false
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
              waitForUpOrCancellation().also { finished = true }
            }
            if (finished) {
              // Un tocco breve: toglie la selezione di questa pagina e lascia il tocco al visore.
              if (up != null && selection.page == index) selection.clear()
              return@awaitEachGesture
            }
            val start = layout.charAt(down.position.x / nowWidth, down.position.y / nowHeight)
            if (start < 0) return@awaitEachGesture
            selection.select(index, layout, layout.wordAt(start))
            down.consume()
            // Il dito resta giù: allarga la selezione fin dove arriva, e la lista non scorre.
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (!change.pressed) {
                change.consume()
                break
              }
              val at = layout.charAt(change.position.x / nowWidth, change.position.y / nowHeight)
              if (at >= 0) {
                val word = layout.wordAt(at)
                val anchorWord = layout.wordAt(start)
                if (at >= start) {
                  selection.anchor = anchorWord.first
                  selection.focus = word.last
                } else {
                  selection.anchor = anchorWord.last
                  selection.focus = word.first
                }
              }
              change.consume()
            }
          }
        },
    )
    if (mine && rects.isNotEmpty()) {
      val first = rects.first()
      val last = rects.last()
      val selected = Rect(rects.minOf { it.left } * width, first.top * height, rects.maxOf { it.right } * width, last.bottom * height)
      FluidTextSelectionMenu(
        selected = selected,
        copy = strings.copy,
        selectAll = strings.selectAll,
        share = strings.share,
        onCopy = {
          clipboard.setText(AnnotatedString(selection.text))
          selection.clear()
        },
        onSelectAll = { selection.select(index, layout, layout.text.indices) },
        onShare = { shareViewerText(context, selection.text) },
        tracking = tracking,
      )
    }
  }
}

/**
 * R6 · Lo scorrimento della colonna delle pagine, in giù e di lato (le pagine ingrandite): il menu della selezione, che
 * sta nel livello dello schermo del visore, lo legge nella sua posa ([track]) e segue la selezione mentre la colonna corre.
 */
@Stable
internal class ViewerViewport(private val pages: LazyListState, private val horizontal: ScrollState) {
  fun track() {
    pages.firstVisibleItemIndex
    pages.firstVisibleItemScrollOffset
    horizontal.value
  }
}

/** La maniglia di [drawFluidTextSelectionHandles] sotto [position] (pixel della pagina larga [w] e alta [h]), o null. */
private fun handleUnder(layout: FluidPageTextLayout, range: IntRange, position: Offset, w: Float, h: Float, slop: Float): FluidTextSelectionEdge? {
  val rects = layout.rects(range)
  val first = rects.firstOrNull() ?: return null
  val last = rects.last()
  return fluidTextSelectionHandleAt(position, Offset(first.left * w, first.top * h), Offset(first.left * w, first.bottom * h),
    Offset(last.right * w, last.top * h), Offset(last.right * w, last.bottom * h), slop)
}

/** «Condividi» del menu della selezione: il testo scelto alle altre app, come in «Leggi testo». */
private fun shareViewerText(context: Context, text: String) {
  if (text.isEmpty()) return
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  try {
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (_: ActivityNotFoundException) {
  }
}

private fun moveEdge(selection: ViewerTextSelection, at: Int, start: Boolean) {
  val range = selection.range
  if (start) {
    selection.anchor = min(at, range.last)
    selection.focus = range.last
  } else {
    selection.anchor = range.first
    selection.focus = max(at, range.first)
  }
}

/**
 * Quanto lontano dalla riga il dito che sposta una maniglia trova ancora un carattere (frazioni della pagina): il pallino
 * della fine sta sotto la riga.
 */
private const val HandleTolerance = 0.06f
private const val SelectionAlpha = 0.32f

/**
 * Le capacità che una pagina della colonna disegna sopra di sé, raccolte dal preset **una volta per documento**: R6
 * (review W1, difetto 7) lo stesso oggetto per tutte le pagine e a ogni composizione, se no ogni pagina in vista si
 * ricomponeva a ogni pagina che entrava durante uno scorrimento. [viewport] è la parte della colonna che si vede.
 */
@Stable
internal class ViewerPageFeatures(
  val text: FluidPageText?,
  val links: FluidPageLinks?,
  val selection: ViewerTextSelection,
  val count: Int,
  val viewport: ViewerViewport?,
  val goTo: (Int, Float?) -> Unit,
)

/**
 * Il testo e i collegamenti di una pagina, chiesti alla sorgente la prima volta che la pagina è ferma in vista ([ready]):
 * mentre la colonna corre le pagine attraversate non chiedono niente (il bilancio di F8.18).
 */
@Composable
internal fun ViewerPageFeatureLayers(
  cache: ViewerPageRenderCache,
  index: Int,
  features: ViewerPageFeatures,
  strings: FluidPagesPresetStrings,
  ready: Boolean,
) {
  var layout by remember(cache, index) { mutableStateOf<FluidPageTextLayout?>(null) }
  var links by remember(cache, index) { mutableStateOf<List<FluidPageLink>?>(null) }
  androidx.compose.runtime.LaunchedEffect(cache, index, ready) {
    if (!ready) return@LaunchedEffect
    val text = features.text
    if (layout == null && text != null) layout = try { text.pageText(index) }
      catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { FluidPageTextLayout.Empty }
    val source = features.links
    if (links == null && source != null) links = try { source.links(index) }
      catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { emptyList() }
  }
  layout?.takeIf { !it.isBlank }?.let { ViewerPageTextLayer(index, it, features.selection, strings, features.viewport) }
  links?.takeIf { it.isNotEmpty() }?.let { ViewerPageLinks(it, features.count, strings, features.goTo) }
}

/**
 * Il testo del documento per «Copia il testo»: [text] (vuoto se nessuna pagina ne ha: una scansione); [truncated] se il
 * tetto l'ha tagliato, alla pagina [page] (da 1).
 */
internal class ViewerDocumentText(val text: String, val truncated: Boolean, val page: Int)

/**
 * Il testo di tutte le pagine, separate da una riga vuota, fino a [maxChars]: «Copia il testo» del documento. Le pagine
 * senza testo si saltano. R6 (review W1, difetto 6): oltre il tetto il testo si taglia lì, come `FluidPdfDocument.text`
 * di engine-viewer-pdf, e dice fino a che pagina è arrivato; prima un documento lungo non dava niente.
 */
internal suspend fun FluidPageText.documentText(count: Int, maxChars: Int): ViewerDocumentText {
  val out = StringBuilder()
  for (page in 0 until count) {
    val text = pageText(page).textOf(0 until Int.MAX_VALUE)
    if (text.isEmpty()) continue
    if (out.isNotEmpty()) out.append("\n\n")
    if (out.length + text.length > maxChars) {
      out.append(text, 0, (maxChars - out.length).coerceAtLeast(0))
      out.setLength(minOf(out.length, maxChars))
      return ViewerDocumentText(out.toString(), truncated = true, page = page + 1)
    }
    out.append(text)
  }
  return ViewerDocumentText(out.toString(), truncated = false, page = count)
}

/**
 * R6 (review W1, difetto 6) · Un avviso breve del visore («Questo documento non ha testo da copiare.»): la notifica di
 * vetro dell'engine se l'app ne ha una alla radice (`LocalFluidNotificationHostState`, col nome del file [title] come
 * titolo), se no il `Toast` di sistema. La strada dell'avviso «Nessun'altra app» del visore (F8.30b,
 * `rememberFluidNoOtherAppNotice`).
 */
@Composable
internal fun rememberViewerNotice(title: String?): (String) -> Unit {
  val host = LocalFluidNotificationHostState.current
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  return remember(host, context, scope, title) {
    val show: (String) -> Unit = { text ->
      if (host == null) {
        runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
      } else {
        // Subito nella coda: se il visore si chiude dopo il tocco, la notifica accodata resta (la coda è dell'app).
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
          host.show(FluidNotification(id = "fluid.viewer.notice:$text", title = title.orEmpty(), message = text,
            tone = FluidNotificationTone.Info))
        }
      }
    }
    show
  }
}
