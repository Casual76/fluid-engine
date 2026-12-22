package dev.antigravity.fluidengine.viewer.archive

import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageRead
import androidx.compose.runtime.collectAsState
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerSealed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAlertInitialFocus
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSearchNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSizeRange
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerCustomScope
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerFileActions
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoAction
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.page.FluidPageMove
import dev.antigravity.fluidengine.ui.page.LocalFluidPageTransition
import dev.antigravity.fluidengine.ui.theme.FluidGroupSegment
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.viewer.FluidFileThumbnailImage
import dev.antigravity.fluidengine.viewer.rememberFluidThumbnailLook
import java.text.Collator
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

/** The D Mix archive wash, chosen by eye on 22 November 2026. */
private object ArchiveMixProfile {
  const val Tint = .20f
  /** The last 12% is the viewer backdrop window chosen in F6C.1. */
  const val BackdropStart = .88f
  // Tiles in D: graphite for plain documents, violet for code, blue/red/green for file types.
  val NeutralTile = Color(0xFF67676E)
  val CodeTile = Color(0xFF6947D8)
  val MediaTile = Color(0xFF177C60)
  val PdfTile = Color(0xFFAD3937)
  val ArchiveTile = Color(0xFF376DA2)
}

internal fun archiveBackdropAlpha(move: FluidPageMove?, progress: Float): Float = when (move) {
  null, FluidPageMove.None -> 1f
  FluidPageMove.Push -> {
    val fraction = ((progress - ArchiveMixProfile.BackdropStart) / (1f - ArchiveMixProfile.BackdropStart)).coerceIn(0f, 1f)
    fraction * fraction * (3f - 2f * fraction)
  }
  else -> 0f
}

private enum class ArchiveSort { Name, Size, Date }
private enum class ArchiveFilter { All, Folders, Files, Protected }
internal enum class ArchiveMenu { Sort, Filter, Encoding }

private fun FluidArchiveStrings.sortName(sort: ArchiveSort) = when (sort) {
  ArchiveSort.Name -> byName
  ArchiveSort.Size -> bySize
  ArchiveSort.Date -> byDate
}

private fun FluidArchiveStrings.filterName(filter: ArchiveFilter) = when (filter) {
  ArchiveFilter.All -> showAll
  ArchiveFilter.Folders -> showFolders
  ArchiveFilter.Files -> showFiles
  ArchiveFilter.Protected -> showEncrypted
}

internal class ArchiveFind(private val session: ArchiveSession) : FluidViewerFind {
  override val label: String get() = session.strings.find
  override var query by mutableStateOf("")
    private set
  var current by mutableStateOf(0)
    private set
  val results: List<ArchiveItem>
    get() = query.trim().takeIf(String::isNotEmpty)?.let { phrase ->
      session.index.items.filter { it.kind != ArchiveKind.Folder && it.path.contains(phrase, ignoreCase = true) }
    }.orEmpty()
  override val navigation: FluidSearchNavigation
    get() {
      val count = results.size
      fun step(direction: Int) { if (count > 0) current = (current + direction).mod(count) }
      return FluidSearchNavigation(current.coerceIn(0, (count - 1).coerceAtLeast(0)), count, { step(-1) }, { step(1) })
    }
  override fun onQueryChange(query: String) { this.query = query; current = 0 }
}

@Composable
internal fun ArchivePage(session: ArchiveSession, viewer: FluidViewerCustomScope, find: ArchiveFind) {
  val index = session.index
  val strings = session.strings
  // R38 · E-136: «Apri con…» delle voci e dell'archivio dal contesto di questa composizione, non da quello dell'app; la
  // sessione lo lascia quando la pagina esce (revisione M4: non tiene l'attività dopo l'uscita o la ricreazione).
  val composition = LocalContext.current
  DisposableEffect(session, composition) {
    session.uiContext = composition
    onDispose { if (session.uiContext === composition) session.uiContext = null }
  }
  // R38 · E-139 (revisione C3): nel visore sigillato la voce aperta non ha «Condividi» né «Apri con…» dati dall'engine.
  val sealedViewer = currentFluidViewerSealed()
  SideEffect { session.sealed = sealedViewer }
  val states = remember(session) { mutableMapOf<String, LazyListState>() }

  var folder by rememberSaveable { mutableStateOf("") }
  var sort by rememberSaveable { mutableStateOf(ArchiveSort.Name) }
  var filter by rememberSaveable { mutableStateOf(ArchiveFilter.All) }
  ArchiveRestoresPreview(session)
  // F8.33 · La selezione e l'impronta del file a cui appartiene sopravvivono alla pagina ricreata (il processo ucciso, la
  // rotazione); un altro file al loro posto le fa cadere, col percorso aperto, e la pagina lo dice.
  // R6-C1 (`review/R6/w1/sol.md` 1, `opus.md` 3): la selezione si salva come insieme di bit sui numeri delle voci
  // ([ArchiveChoice.words]: 1,25 KB a 10.000 voci), mai i percorsi (prima ~2 MB a 10.000 voci, oltre il limite del `Bundle`).
  var savedFingerprint by rememberSaveable { mutableStateOf<String?>(null) }
  var savedChoice by rememberSaveable { mutableStateOf<LongArray?>(null) }
  var savedSelecting by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(session) {
    if (!session.restore(savedFingerprint, savedChoice, savedSelecting)) folder = ""
    savedFingerprint = session.fingerprint?.encode()
    snapshotFlow { session.selecting to session.choice }.collect { (selecting, choice) ->
      savedSelecting = selecting
      savedChoice = choice.words().takeIf { it.isNotEmpty() }
    }
  }
  val menu = session.pageMenu
  LaunchedEffect(index) {
    if (folder.isNotEmpty() && index.tree.children(folder.substringBeforeLast('/', "")).none { it.path == folder }) folder = ""
  }
  FluidBackHandler(enabled = viewer.active && !viewer.finding && folder.isNotEmpty() && session.preview == null && session.pending == null && menu == null) {
    folder = folder.substringBeforeLast('/', "")
  }
  // F8.33 · Il back esce prima dalla selezione, poi dalle cartelle (composto dopo: vince).
  FluidBackHandler(enabled = viewer.active && session.selecting && session.preview == null && session.pending == null && menu == null) {
    session.endSelection()
  }

  val collator = remember { Collator.getInstance() }
  val (folders, listedFiles) = remember(index, folder, sort, filter, collator) {
    val shown = index.tree.children(folder).filter {
      when (filter) {
        ArchiveFilter.All -> true
        ArchiveFilter.Folders -> it.kind == ArchiveKind.Folder
        ArchiveFilter.Files -> it.kind == ArchiveKind.File
        ArchiveFilter.Protected -> it.encrypted || it.kind == ArchiveKind.Folder
      }
    }.sortedWith(compareBy<ArchiveItem> {
      when (sort) {
        ArchiveSort.Name -> 0L
        ArchiveSort.Size -> -(it.bytes ?: -1L)
        ArchiveSort.Date -> -(it.modifiedSeconds ?: 0L)
      }
    }.thenComparator { first, second -> collator.compare(first.name, second.name) })
    shown.partition { it.kind == ArchiveKind.Folder }
  }

  val flat = archiveSolidMaterial()
  val scheme = MaterialTheme.colorScheme
  val transition = LocalFluidPageTransition.current
  val backdrop = rememberGlassBackdrop()
  val wash = Brush.verticalGradient(listOf(scheme.primary.copy(alpha = ArchiveMixProfile.Tint),
    scheme.surface, scheme.tertiary.copy(alpha = ArchiveMixProfile.Tint)))
  val top = viewer.contentPadding.calculateTopPadding()
  val bottom = viewer.contentPadding.calculateBottomPadding()
  val fontScale = LocalDensity.current.fontScale
  val locale = fluidFormatLocale()
  val today = rememberCurrentDate()
  val searching = viewer.finding && find.query.isNotBlank()
  val files = if (searching) remember(index, find.query) { find.results } else listedFiles
  // R6-C1 · Le righe che si vedono sono il perimetro di «Seleziona tutto» (scelta di Alessio del 30/11).
  SideEffect { session.shownItems = files }
  val searchList = remember { LazyListState() }
  val position = if (searching) searchList else states.getOrPut(folder) { LazyListState() }
  LaunchedEffect(searching, find.current, files.size) {
    if (searching && files.isNotEmpty()) searchList.scrollToItem(find.current.coerceIn(files.indices))
  }
  BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Box(Modifier.matchParentSize().glassBackdropSource(backdrop).drawBehind {
      val alpha = archiveBackdropAlpha(transition?.kind, transition?.progress ?: 1f)
      if (alpha > 0f) {
        if (flat) drawRect(scheme.surface, alpha = alpha) else drawRect(wash, alpha = alpha)
      }
    })
    val columns = ((minOf(maxWidth.value, 552f) - 22f) / (110f * fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 3)
    LazyColumn(
      modifier = Modifier.widthIn(max = 552.dp).fillMaxSize(),
      state = position,
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 2.dp, bottom = bottom),
    ) {
      if (!searching) item("archive-heading") {
        Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(60.dp).background(scheme.surfaceContainerHighest, ContinuousCornerShape(16.dp)),
              contentAlignment = Alignment.Center) {
              Icon(FluidIcons.FolderZip, null, Modifier.size(30.dp), tint = scheme.onSurface)
            }
            Column(Modifier.weight(1f)) {
              Text(session.request.source.name.substringBeforeLast('.').replaceFirstChar { it.titlecase() },
                Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
              val sizes = fluidFormatFileSizeRange(index.compressedSize, index.expandedSize, locale)
              val count = strings.items(index.items.size, NumberFormat.getIntegerInstance(locale).format(index.items.size))
              Text(listOfNotNull(session.request.type.label, count, sizes).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
          }
          if (folder.isNotEmpty()) ArchiveBreadcrumbs(folder, strings.root, { folder = it })
        }
      }
      if (!searching || index.problem == ArchiveProblem.Unsupported || (index.sevenZipFallback && session.problem != null)) {
        item("archive-status") { ArchiveStatus(session) }
      }
      if (!searching) items(folders.chunked(columns), key = { "folder:${it.first().path}" }) { tiles ->
        Row(Modifier.fillMaxWidth().padding(bottom = if (tiles.last() == folders.last()) 18.dp else 10.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          for (tile in tiles) {
            ArchiveFolderTile(tile, index.tree.children(tile.path).size, index.tree.bytesIn(tile.path), flat, backdrop,
              locale, strings, Modifier.weight(1f)) {
              folder = tile.path
            }
          }
          repeat(columns - tiles.size) { Spacer(Modifier.weight(1f)) }
        }
      }
      items(files.size, key = { "entry:${files[it].ordinal}" }) { i ->
        val item = files[i]
        val open: (() -> Unit)? = when {
          session.busy -> null
          // F8.33 · In selezione il tocco sceglie, e solo le voci che si estraggono.
          session.selecting -> if (session.canChoose(item)) ({ session.toggle(item) }) else null
          index.unsupported(item) || session.canOpen(item) -> ({ session.requestOpen(item) })
          else -> null
        }
        // The segments share one silhouette while the list composes only the visible rows.
        FluidListGroup(segment = when {
          files.size == 1 -> FluidGroupSegment.Whole
          i == 0 -> FluidGroupSegment.First
          i == files.lastIndex -> FluidGroupSegment.Last
          else -> FluidGroupSegment.Middle
        }) {
          if (i != 0) FluidListDivider(Modifier.padding(start = 42.dp))
          ArchiveFileRow(session, item, locale, today, active = viewer.active && !session.busy,
            path = item.parent.takeIf { searching && it.isNotBlank() }, selected = searching && i == find.current, open = open)
        }
      }
      if (files.isEmpty() && folders.isEmpty() && index.problem == null && index.protection != ArchiveProtection.Rar &&
        index.protection != ArchiveProtection.SevenZipHeaders) item("empty") {
        Text(if (filter == ArchiveFilter.All) strings.emptyFolder else strings.emptyFilter,
          Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium)
      }
    }
  }
  menu?.let { current ->
    val close = { session.pageMenu = null }
    when (current) {
      ArchiveMenu.Sort -> ArchiveChoices(strings.sortTitle, ArchiveSort.entries, sort, strings::sortName, strings.cancel,
        close) { sort = it }
      ArchiveMenu.Filter -> ArchiveChoices(strings.filterTitle, ArchiveFilter.entries, filter, strings::filterName,
        strings.cancel, close) { filter = it }
      ArchiveMenu.Encoding -> ArchiveChoices(strings.encodingTitle, ArchiveEncoding.entries, session.encoding,
        { it.label }, strings.cancel, close) { session.changeEncoding(it) }
    }
  }
  if (session.pending != null) ArchivePassword(session)
  if (viewer.active) session.preview?.let { document ->
    val preview: @Composable () -> Unit = {
      FluidViewerInfoProvider(info = {
        document.fluidArchiveViewerInfo() ?: FluidViewerInfo(document.file.info, actions = listOfNotNull(
          (document.content as? FluidViewerContent.Unknown)?.openWith?.takeUnless { sealedViewer }
            ?.let { FluidViewerInfoAction(strings.openWith, it) },
        ))
      }) {
        // R5 (`review/R5/w2/sol.md` W2-S2, `opus.md` 3): in alto a destra condividi, col file della voce; con lui
        // «Apri nell'app predefinita» e «Salva in File» del foglio di condivisione.
        FluidFileViewer(count = 1, initial = 0, content = { document.content }, onBack = session::dismissPreview,
          fileActions = { FluidViewerFileActions(shareItem = session.previewShare?.takeUnless { sealedViewer }) },

          onDismissRequest = session::dismissPreview, modifier = Modifier.fillMaxSize())
      }
    }
    // F8.27: un file dentro l'archivio si apre nel foglio del visore (il modo di serie), sopra l'archivio, e l'archivio
    // chiude il documento a uscita finita. Senza un host dei modali (una prova del modulo da sola) resta la finestra di
    // prima con la sovrapposizione.
    if (LocalFluidGlassModalHostState.current != null) {
      // R5: la chiave è la voce, non il documento (che dopo la ricreazione è un altro): lo stato del foglio si ritrova.
      androidx.compose.runtime.key(session.previewItem?.ordinal ?: document) { preview() }
    } else {
      Dialog(session::dismissPreview, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        preview()
      }
    }
  }
}

/**
 * R5 (`review/R5/w2/sol.md` W2-S3, `opus.md` 5) · La voce aperta nel foglio resta aperta quando Android rifà l'attività
 * (una rotazione in un'app senza `configChanges`, il tema, «Non conservare attività»): si salvano il suo ordinale e il suo
 * percorso, e la sessione nuova (l'archivio riaperto) la riapre, fuori dal thread UI, se c'è ancora uguale. Una voce
 * protetta da password non si riapre: la password non si salva, e la domanda non deve comparire da sola dopo una rotazione.
 * Prima tornava la lista dell'archivio.
 */
@Composable
private fun ArchiveRestoresPreview(session: ArchiveSession) {
  var saved by rememberSaveable { mutableStateOf<Pair<Int, String>?>(null) }
  LaunchedEffect(session) {
    val entry = saved
    if (entry != null && session.previewItem == null) {
      val item = session.index.items.firstOrNull { it.ordinal == entry.first && it.path == entry.second }
      if (item != null && !item.encrypted && !session.index.sevenZipFallback && session.canOpen(item)) session.requestOpen(item)
      else saved = null
    }
    var last = session.previewItem
    snapshotFlow { session.previewItem }.collect { item ->
      if (item != null) saved = item.ordinal to item.path
      else if (last != null) saved = null
      last = item
    }
  }
}

/**
 * F8.85 · La riga di una voce che in selezione non si sceglie: sbiadita **senza un livello di disegno suo**, come i
 * controlli disattivati dell'engine (`fluidDimmed`). Con `Modifier.alpha`, entrando in selezione, la riga spariva per un
 * fotogramma.
 */
private fun Modifier.archiveDimmed(dimmed: Boolean): Modifier = if (!dimmed) this else drawWithCache {
  val bounds = size.toRect()
  val paint = Paint().apply { alpha = .45f }
  onDrawWithContent {
    drawIntoCanvas { canvas ->
      canvas.saveLayer(bounds, paint)
      drawContent()
      canvas.restore()
    }
  }
}

@Composable
private fun ArchiveFileRow(session: ArchiveSession, item: ArchiveItem, locale: Locale, today: LocalDate,
  active: Boolean, path: String?, selected: Boolean, open: (() -> Unit)?) {
  val scheme = MaterialTheme.colorScheme
  val look = rememberFluidThumbnailLook()
  val edge = with(LocalDensity.current) { 40.dp.roundToPx() }
  val index = session.index
  val visible by session.uiVisible.collectAsState()
  val reader = remember(session, item, index, look, edge, active, visible) { FluidPageRead() }
  val preview by androidx.compose.runtime.key(reader) {
    produceState<ArchiveRowPreview?>(null) {
      if (active && visible) value = session.rowPreview(item, edge, look, reader)
    }
  }
  val unsupported = index.unsupported(item)
  val subtitle = if (unsupported) session.strings.unsupported
    else listOfNotNull(archiveRowSubtitle(item, preview, locale, today, session.strings), path).joinToString(" · ")
  val choosing = session.selecting
  val chosen = choosing && session.isChosen(item)
  val action = if (open == null) Modifier else Modifier.fluidPressable(onClick = open,
    role = if (choosing) Role.Checkbox else Role.Button, grip = FluidPressGrip.YieldsToScroll)
  Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).then(action).drawBehind {
    if (selected) drawRect(scheme.primary.copy(alpha = .12f))
  }.semantics(mergeDescendants = true) {
    if (selected) this.selected = true
    if (choosing && session.canChoose(item)) this.selected = chosen
  }.archiveDimmed(choosing && !session.canChoose(item))
    .padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically) {
    if (choosing) FluidSelectionMark(chosen, contentDescription = null)
    val thumb = preview?.thumbnail
    Box(Modifier.size(40.dp).clip(ContinuousCornerShape(10.dp)).then(
      if (thumb == null) Modifier.background(archiveFileTileColor(item)) else Modifier),
      contentAlignment = Alignment.Center) {
      if (thumb != null) FluidFileThumbnailImage(thumb)
      else Icon(fileIcon(item), null, Modifier.size(22.dp), tint = Color.White)
    }
    Column(Modifier.weight(1f)) {
      // Le misure delle righe di lista dell'engine (`FluidListRow`): 17 sp il nome, 15 sp la riga sotto.
      Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant, maxLines = if (unsupported) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
    }
    item.bytes?.let { size ->
      Text(fluidFormatFileSize(size, locale), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
        color = scheme.onSurfaceVariant, maxLines = 1, softWrap = false)
    }
  }
}

@Composable
private fun ArchiveBreadcrumbs(folder: String, root: String, go: (String) -> Unit) {
  val parts = folder.split('/').filter(String::isNotEmpty)
  val scroll = rememberScrollState()
  LaunchedEffect(folder, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
  Row(Modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    FluidChip(root, parts.isEmpty(), { go("") })
    for ((i, part) in parts.withIndex()) {
      Icon(FluidIcons.ChevronRight, null, Modifier.size(16.dp))
      FluidChip(part, i == parts.lastIndex, { go(parts.take(i + 1).joinToString("/")) })
    }
  }
}

@Composable
private fun ArchiveFolderTile(item: ArchiveItem, count: Int, bytes: Long?, flat: Boolean, backdrop: GlassBackdropState,
  locale: Locale, strings: FluidArchiveStrings, modifier: Modifier, open: () -> Unit) {
  val scheme = MaterialTheme.colorScheme
  val shape = ContinuousCornerShape(FluidRadius.Group)
  val material = if (flat) Modifier.background(scheme.surfaceContainerHigh, shape)
  else Modifier.fluidGlass(FluidGlass.Regular, shape, backdrop)
  Column(modifier.heightIn(min = 100.dp).fluidPressable(onClick = open, role = Role.Button).then(material).padding(12.dp),
    verticalArrangement = Arrangement.SpaceBetween) {
    Icon(FluidIcons.Folder, null, Modifier.size(28.dp), tint = scheme.secondary)
    Column {
      Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(listOfNotNull(strings.folderItems(NumberFormat.getIntegerInstance(locale).format(count)),
        bytes?.let { fluidFormatFileSize(it, locale) }).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
  }
}

@Composable
private fun ArchiveStatus(session: ArchiveSession) {
  val archive = session.index
  val incomplete = archive.problem
  val rar = archive.protection == ArchiveProtection.Rar
  val locked = rar || (archive.sevenZipFallback && !SevenZipAes.available)
  val strings = session.strings
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    session.notice?.let { notice ->
      FluidListGroup(Modifier.padding(bottom = 8.dp)) {
        FluidListRow(notice, "", leading = { Icon(FluidIcons.Info, null) }, disclosure = false)
      }
    }
    if (locked || incomplete != null || archive.hiddenPaths > 0) {
      FluidListGroup(Modifier.padding(bottom = 8.dp)) {
        // F8.33 · Un RAR protetto lo dice per intero: qui non si apre (il decodificatore non è verificato per la sua
        // cifratura), e niente si estrae a metà.
        val label = if (rar) strings.rarProtected else if (locked) strings.protectedArchive
        else incomplete?.let { strings.problem(it) } ?: strings.ignoredPaths
        val note = when {
          locked || incomplete == ArchiveProblem.Unsupported -> strings.protectedArchiveDetail
          // R38 · E-129: con l'estrazione dell'app i limiti del visore non fermano l'elenco; un `Limit` è il tetto della
          // memoria, cioè un elenco letto in parte.
          incomplete == ArchiveProblem.Limit && !session.appExtracts -> strings.limitDetail
          incomplete != null -> strings.partialDetail
          else -> strings.ignoredPathsDetail(archive.hiddenPaths)
        }
        FluidListRow(label, note, leading = { Icon(FluidIcons.Warning, null) }, disclosure = false)
      }
    }
    // R38 · E-140 (revisione C4): niente «Apri con…» che copierebbe l'archivio intero quando le voci non escono.
    if ((locked || incomplete == ArchiveProblem.Limit || incomplete == ArchiveProblem.Unsupported) && session.canOpenOriginal) {
      FluidButton(strings.openWith, session::requestOpenOriginal, modifier = Modifier.padding(bottom = 8.dp),
        style = FluidButtonStyle.Tinted, enabled = !session.busy)
    }
    if (session.canUnlockHeaders) FluidButton(strings.enterPassword, session::requestUnlock, enabled = !session.busy)
    if (session.selecting) {
      val chosen = session.selectedItems
      Text(listOfNotNull(strings.selected(chosen.size),
        chosen.takeIf { it.isNotEmpty() && it.all { item -> item.bytes != null } }?.let { list -> fluidFormatFileSize(list.sumOf { it.bytes ?: 0L }) },
      ).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (archive.tree.ambiguous.isNotEmpty()) Text(strings.duplicatesDetail(archive.tree.ambiguous.size),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val progress = session.progress
    if (progress != null) {
      LinearProgressIndicator(progress = { progress.completedFiles.toFloat() / progress.totalFiles.coerceAtLeast(1) },
        modifier = Modifier.fillMaxWidth())
      Text(strings.extracting(progress.completedFiles, progress.totalFiles, fluidFormatFileSize(progress.writtenBytes)),
        style = MaterialTheme.typography.bodyMedium)
    } else if (session.busy) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(strings.reading, style = MaterialTheme.typography.bodyMedium)
      }
    }
    if (session.pending == null && session.preview == null) session.problemText?.let {
      Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    }
  }
}

@Composable
private fun ArchivePassword(session: ArchiveSession) {
  var value by remember { mutableStateOf("") }
  val submit = {
    if (value.isNotEmpty()) {
      session.submitPassword(value.toCharArray())
      value = ""
    }
  }
  val strings = session.strings
  FluidAlert(title = strings.passwordTitle, onDismissRequest = session::dismissPassword,
    message = session.problemText, actions = listOf(
      FluidAlertAction(label = strings.cancel, onClick = session::dismissPassword),
      FluidAlertAction(label = strings.open, enabled = value.isNotEmpty(), onClick = submit),
    ), initialFocus = FluidAlertInitialFocus.FirstControl) {
    FluidTextField(value = value, onValueChange = { if (it.length <= 256 && '\u0000' !in it) value = it },
      label = strings.password, secret = true, showClearButton = false,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { submit() }))
  }
}

@Composable
private fun <T> ArchiveChoices(title: String, values: List<T>, selected: T, label: (T) -> String, cancel: String,
  close: () -> Unit, choose: (T) -> Unit) {
  FluidAlert(title = title, onDismissRequest = close, actions = listOf(FluidAlertAction(label = cancel, onClick = close))) {
    FluidListGroup {
      for (value in values) FluidListRow(title = label(value), subtitle = "", selected = value == selected,
        disclosure = false, onClick = { choose(value); close() })
    }
  }
}

private fun fileIcon(item: ArchiveItem): ImageVector = when {
  item.kind == ArchiveKind.Link -> FluidIcons.Link
  item.encrypted -> FluidIcons.Lock
  item.name.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("kt", "kts", "js", "ts", "py") -> FluidIcons.Code
  else -> when (FluidFileKind.from(null, item.name)) {
    FluidFileKind.Pdf -> FluidIcons.PictureAsPdf
    FluidFileKind.Image -> FluidIcons.Image
    FluidFileKind.Archive -> FluidIcons.FolderZip
    else -> FluidIcons.Description
  }
}

private fun archiveFileTileColor(item: ArchiveItem): Color = when {
  item.encrypted || item.kind != ArchiveKind.File -> ArchiveMixProfile.NeutralTile
  fileIcon(item) == FluidIcons.Code -> ArchiveMixProfile.CodeTile
  else -> when (FluidFileKind.from(null, item.name)) {
    FluidFileKind.Pdf -> ArchiveMixProfile.PdfTile
    FluidFileKind.Image, FluidFileKind.Audio, FluidFileKind.Video -> ArchiveMixProfile.MediaTile
    FluidFileKind.Archive, FluidFileKind.Spreadsheet, FluidFileKind.Presentation -> ArchiveMixProfile.ArchiveTile
    else -> ArchiveMixProfile.NeutralTile
  }
}

@Composable
private fun archiveSolidMaterial(): Boolean {
  val resolver = LocalContext.current.contentResolver
  val keys = remember { buildList {
    if (Build.VERSION.SDK_INT >= 31) add("disable_window_blurs")
    if (Build.MANUFACTURER.equals("samsung", true)) add("accessibility_reduce_transparency")
  } }
  fun reduced() = keys.any { key -> runCatching { Settings.Global.getInt(resolver, key, 0) == 1 }.getOrDefault(false) }
  var system by remember(resolver) { mutableStateOf(reduced()) }
  DisposableEffect(resolver, keys) {
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
      override fun onChange(selfChange: Boolean) { system = reduced() }
    }
    for (key in keys) runCatching { resolver.registerContentObserver(Settings.Global.getUriFor(key), false, observer) }
    onDispose { if (keys.isNotEmpty()) resolver.unregisterContentObserver(observer) }
  }
  val focused = LocalWindowInfo.current.isWindowFocused
  LaunchedEffect(focused) { if (focused) system = reduced() }
  return system || LocalFluidReduceTransparency.current || LocalFluidSystemContrast.current >= FluidSystemContrast.High
}
