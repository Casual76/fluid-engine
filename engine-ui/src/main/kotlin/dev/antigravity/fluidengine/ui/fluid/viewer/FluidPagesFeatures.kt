package dev.antigravity.fluidengine.ui.fluid.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.*
import kotlinx.coroutines.CancellationException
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
      FluidPasswordField(
        value = password,
        onValueChange = { password = it; if (it.isNotEmpty()) wrong = false },
        modifier = Modifier.fillMaxWidth(),
        rules = null,
        newPassword = false,
        label = strings.password,
        enabled = !working,
        isError = wrong || failed,
        supportingText = null,
        keyboardActions = KeyboardActions(onDone = { submit() }),
      )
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
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val width = constraints.maxWidth.toFloat()
    val height = constraints.maxHeight.toFloat()
    for (link in links) {
      val page = link.page?.takeIf { it in 0 until count }
      val external = link.uri?.takeIf { page == null && link.isSafeExternal }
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
 * seleziona la parola e il dito che resta giù allarga la selezione; due maniglie la spostano; sopra, «Copia» e
 * «Seleziona tutto». Un tocco altrove la toglie. Il tocco breve non si consuma: resta del visore (le barre).
 */
@Composable
internal fun ViewerPageTextLayer(
  index: Int,
  layout: FluidPageTextLayout,
  selection: ViewerTextSelection,
  strings: FluidPagesPresetStrings,
) {
  val clipboard = LocalClipboardManager.current
  val mine = selection.page == index
  val highlight = MaterialTheme.colorScheme.primary
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = constraints.maxWidth.toFloat()
    val height = constraints.maxHeight.toFloat()
    val density = LocalDensity.current
    val rects = if (mine) layout.rects(selection.range) else emptyList()
    Box(
      Modifier.fillMaxSize()
        .semantics {
          if (!layout.isBlank) {
            text = AnnotatedString(layout.textOf(layout.text.indices))
            customActions = listOf(CustomAccessibilityAction(strings.copyPageText) {
              clipboard.setText(AnnotatedString(layout.textOf(layout.text.indices))); true
            })
          }
        }
        .drawBehind {
          for (r in rects) drawRect(highlight.copy(alpha = SelectionAlpha), Offset(r.left * size.width, r.top * size.height),
            Size(r.width * size.width, r.height * size.height))
        }
        .pointerInput(index, layout) {
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var finished = false
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
              waitForUpOrCancellation().also { finished = true }
            }
            if (finished) {
              // Un tocco breve: toglie la selezione di questa pagina e lascia il tocco al visore.
              if (up != null && selection.page == index) selection.clear()
              return@awaitEachGesture
            }
            val start = layout.charAt(down.position.x / width, down.position.y / height)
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
              val at = layout.charAt(change.position.x / width, change.position.y / height)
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
      SelectionHandle(Offset(first.left * width, first.bottom * height), start = true, label = strings.selectionStart) { position ->
        val at = layout.charAt(position.x / width, position.y / height, tolerance = 0.06f)
        if (at >= 0) moveEdge(selection, at, start = true)
      }
      SelectionHandle(Offset(last.right * width, last.bottom * height), start = false, label = strings.selectionEnd) { position ->
        val at = layout.charAt(position.x / width, position.y / height, tolerance = 0.06f)
        if (at >= 0) moveEdge(selection, at, start = false)
      }
      val menuTop = with(density) { (first.top * height).toDp() } - MenuLift
      SelectionMenu(
        Modifier.offset(x = with(density) { (first.left * width).toDp() }, y = if (menuTop < 0.dp) with(density) {
          (last.bottom * height).toDp() + HandleSize
        } else menuTop),
        strings = strings,
        onCopy = {
          clipboard.setText(AnnotatedString(selection.text))
          selection.clear()
        },
        onSelectAll = { selection.select(index, layout, layout.text.indices) },
      )
    }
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

@Composable
private fun SelectionHandle(at: Offset, start: Boolean, label: String, onDrag: (Offset) -> Unit) {
  val density = LocalDensity.current
  val color = MaterialTheme.colorScheme.primary
  val half = with(density) { (HandleSize / 2).toPx() }
  val position by rememberUpdatedState(at)
  val drag by rememberUpdatedState(onDrag)
  Box(
    Modifier.offset { IntOffset((at.x - half).roundToInt(), at.y.roundToInt()) }
      .size(HandleSize)
      .semantics { contentDescription = label }
      .pointerInput(start) {
        var finger = Offset.Zero
        detectDragGestures(
          onDragStart = { finger = position },
          onDrag = { change, amount ->
            change.consume()
            finger += amount
            // Il punto sopra la maniglia: il carattere della riga, non quello sotto il dito.
            drag(Offset(finger.x, finger.y - half))
          },
        )
      }
      // Il punto si vede piccolo (come le maniglie del testo di Android) e copre poco la riga sotto; il bersaglio resta grande.
      .drawBehind {
        val dot = size.minDimension / 4f
        drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, dot), strokeWidth = 2.dp.toPx())
        drawCircle(color, radius = dot, center = Offset(size.width / 2, dot * 1.6f))
      },
  )
}

@Composable
private fun SelectionMenu(modifier: Modifier, strings: FluidPagesPresetStrings, onCopy: () -> Unit, onSelectAll: () -> Unit) {
  // Pieno e non di vetro: dentro la colonna delle pagine il vetro campionerebbe la sorgente stessa (la trappola di
  // «Leggi testo», F7.33d). Come la barra della selezione del testo di Android.
  Row(
    modifier.wrapContentSize().shadow(6.dp, FluidCapsuleShape).background(MaterialTheme.colorScheme.inverseSurface, FluidCapsuleShape),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    MenuItem(strings.copy, onCopy)
    Spacer(Modifier.size(1.dp, 20.dp).background(MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = .25f)))
    MenuItem(strings.selectAll, onSelectAll)
  }
}

@Composable
private fun MenuItem(label: String, onClick: () -> Unit) {
  Text(label, Modifier.heightIn(min = FluidGlassSize.Regular.touchTarget)
    .fluidPressable(onClick = onClick, role = Role.Button).padding(horizontal = 14.dp).wrapContentSize(Alignment.Center),
    color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge.viewerSize(15f, FontWeight.SemiBold))
}

private val HandleSize: Dp = 22.dp
private val MenuLift: Dp = 52.dp
private const val SelectionAlpha = 0.32f

/** Le capacità che una pagina della colonna disegna sopra di sé, raccolte dal preset una volta per documento. */
@Stable
internal class ViewerPageFeatures(
  val text: FluidPageText?,
  val links: FluidPageLinks?,
  val selection: ViewerTextSelection,
  val count: Int,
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
  layout?.takeIf { !it.isBlank }?.let { ViewerPageTextLayer(index, it, features.selection, strings) }
  links?.takeIf { it.isNotEmpty() }?.let { ViewerPageLinks(it, features.count, strings, features.goTo) }
}

/** Il testo di tutte le pagine, fino a [maxChars]: «Copia il testo» del documento. Le pagine senza testo si saltano. */
internal suspend fun FluidPageText.documentText(count: Int, maxChars: Int): String? {
  val out = StringBuilder()
  for (page in 0 until count) {
    val text = pageText(page).textOf(0 until Int.MAX_VALUE)
    if (text.isEmpty()) continue
    if (out.isNotEmpty()) out.append("\n\n")
    out.append(text)
    if (out.length > maxChars) return null
  }
  return out.toString()
}
