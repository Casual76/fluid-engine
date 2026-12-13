package dev.antigravity.fluidengine.ui.fluid.viewer

import android.os.Build
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareActions
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareItem
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareOptions
import dev.antigravity.fluidengine.ui.fluid.share.FluidShareSheet
import dev.antigravity.fluidengine.ui.fluid.share.rememberFluidNoOtherAppNotice
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
import dev.antigravity.fluidengine.ui.page.FluidPageChromeContent
import dev.antigravity.fluidengine.ui.page.LocalSharedPage
import dev.antigravity.fluidengine.ui.page.LocalFluidPageBar
import dev.antigravity.fluidengine.ui.page.LocalFluidPagePreparing
import dev.antigravity.fluidengine.ui.theme.LocalFluidRouteFront
import dev.antigravity.fluidengine.ui.theme.LocalFluidStatusBarSide
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

data class FluidViewerStrings(
  val counter: (current: Int, count: Int) -> String = { current, count -> "$current di $count" },
  val info: String = "Informazioni",
  val done: String = "Fine",
  val empty: String = "Nessun file",
  val showControls: String = "Mostra controlli",
  val hideControls: String = "Nascondi controlli",
  val close: String = "Chiudi",
  val copy: String = "Copia valore",
  val file: String = "File",
  val name: String = "Nome",
  val type: String = "Tipo",
  val size: String = "Dimensione",
  val openWith: String = "Apri con…",
  val share: String = "Condividi",
  val actionFailed: String = "Impossibile completare l’azione",
  val pages: (Int) -> String = { if (it == 1) "1 pagina" else "$it pagine" },
  // R5 (visto nelle catture di C1): al singolare, come `pages` di R4. Prima «1 righe» sotto un testo di una riga.
  val lines: (Int) -> String = { if (it == 1) "1 riga" else "$it righe" },
  val location: String = "Luogo",
  val coordinates: String = "Coordinate",
  val openMap: String = "Apri in Mappe",
  val chapters: String = "Capitoli",
  val more: String = "Altro",
  /** R5: al singolare, come [pages]; prima un CSV diceva «1 fogli». */
  val sheets: (Int) -> String = { if (it == 1) "1 foglio" else "$it fogli" },
  /** F6C.19 · Le voci del menu del file ([FluidViewerFileActions]) e ciò che TalkBack dice del titolo che lo apre. */
  val copyFile: String = "Copia",
  val print: String = "Stampa",
  val rename: String = "Rinomina",
  val move: String = "Sposta",
  val duplicate: String = "Duplica",
  val delete: String = "Elimina",
  val fileMenu: String = "Mostra le azioni del file",
  /** F8.27 · La riga del foglio di condivisione che apre il file nell'app che Android usa di serie per quel tipo. */
  val openInDefaultApp: String = "Apri nell'app predefinita",
  /** F8.30 · L'avviso di [openInDefaultApp] quando nessun'altra app apre il file (questa app non si riapre mai). */
  val noOtherApp: String = "Nessun'altra app apre questo file",
  /**
   * F8.49 (E-34) · La voce con cui un'app porta alla cartella del file (la mette in `FluidViewerFileCommands.more`): la
   * parola c'è qui perché l'app non la riscriva, l'engine non la disegna da sé.
   */
  val showInFolder: String = "Mostra nella cartella",
  /** F8.52 · Il nome nella coda di stampa di un documento senza titolo («documento.pdf»). */
  val printFallbackName: String = "documento",
) {
  companion object {
    /** F8.49 (E-34) · Le stesse parole in inglese. */
    fun english(): FluidViewerStrings = FluidViewerStrings(
      counter = { current, count -> "$current of $count" },
      info = "Info",
      done = "Done",
      empty = "No files",
      showControls = "Show controls",
      hideControls = "Hide controls",
      close = "Close",
      copy = "Copy value",
      file = "File",
      name = "Name",
      type = "Kind",
      size = "Size",
      openWith = "Open with…",
      share = "Share",
      actionFailed = "Couldn’t complete the action",
      pages = { if (it == 1) "1 page" else "$it pages" },
      lines = { if (it == 1) "1 line" else "$it lines" },
      location = "Location",
      coordinates = "Coordinates",
      openMap = "Open in Maps",
      chapters = "Chapters",
      more = "More",
      sheets = { if (it == 1) "1 sheet" else "$it sheets" },
      copyFile = "Copy",
      print = "Print",
      rename = "Rename",
      move = "Move",
      duplicate = "Duplicate",
      delete = "Delete",
      fileMenu = "Show file actions",
      openInDefaultApp = "Open in Default App",
      noOtherApp = "No other app opens this file",
      showInFolder = "Show in Folder",
      printFallbackName = "document",
    )
  }
}

internal class ViewerTool(
  val id: String, val icon: ImageVector, val label: String,
  val actions: FluidToolbarScope.(Int) -> Unit,
  val body: @Composable (Int) -> Unit,
  /** F8.15 · Chiamato da «Fine» (non da indietro): lo strumento salva. */
  val onDone: ((Int) -> Unit)? = null,
  /** R37 · E-107 · Il veto alla chiusura da «Fine» e da Indietro: `false` lo tiene aperto. */
  val onCloseRequest: ((Int, FluidViewerToolCloseReason) -> Boolean)? = null,
)

class FluidViewerToolsScope internal constructor() {
  internal val items = mutableListOf<ViewerTool>()

  /**
   * Stable [id] restores the editor after recreation. Its actions share one capsule with Done.
   *
   * F8.15 · [onDone] arriva quando si tocca «Fine» (lo strumento conferma: l'editor delle foto salva), non quando si
   * esce con indietro (lo strumento si chiude senza confermare, come «Annulla»).
   */
  fun tool(
    id: String,
    icon: ImageVector,
    label: String,
    actions: FluidToolbarScope.(index: Int) -> Unit = {},
    onDone: ((index: Int) -> Unit)? = null,
    content: @Composable (index: Int) -> Unit,
  ) {
    require(items.none { it.id == id }) { "Duplicate viewer tool: $id" }
    items += ViewerTool(id, icon, label, actions, content, onDone)
  }

  /**
   * R37 · E-107 · Lo strumento col **veto alla chiusura**: [onCloseRequest] riceve il file e il perché
   * ([FluidViewerToolCloseReason.Done] da «Fine», [FluidViewerToolCloseReason.Back] da Indietro, compreso il gesto
   * predittivo) e risponde se lo strumento può chiudersi. Con `false` resta aperto, e con «Fine» [onDone] non parte: parte
   * solo se la chiusura è accettata. Null: si chiude sempre, come nell'altra firma.
   *
   * I casi forzati ([FluidViewerToolCloseReason.Forced]: la lista vuota, il file sparito, il visore che esce) non chiedono
   * il veto; l'avviso arriva a `rememberFluidViewerToolState(onToolDismissed = …)`. La chiusura dall'app
   * ([FluidViewerToolState.close]) non lo chiede nemmeno: è l'app che decide.
   */
  fun tool(
    id: String,
    icon: ImageVector,
    label: String,
    actions: FluidToolbarScope.(index: Int) -> Unit = {},
    onDone: ((index: Int) -> Unit)? = null,
    onCloseRequest: ((index: Int, reason: FluidViewerToolCloseReason) -> Boolean)?,
    content: @Composable (index: Int) -> Unit,
  ) {
    require(items.none { it.id == id }) { "Duplicate viewer tool: $id" }
    items += ViewerTool(id, icon, label, actions, content, onDone, onCloseRequest)
  }
}

/** Timing of a tap on the file. R5 V5, medium confidence (scroll grammar applied to a tap). */
internal object ViewerChromeMotion {
  const val HideMillis = 200
  const val ShowMillis = 350

  fun duration(hidden: Boolean, distance: Float, scale: Float): Int =
    ((if (hidden) HideMillis else ShowMillis) * distance.coerceIn(0f, 1f) * scale).roundToInt()
}

private enum class ViewerButton { Info, Tools, Done, More, BoardDock, TextShare, TextReading, Share }
private data class ToolButton(val id: String)
internal val ViewerBoardTopInset = 44.dp

@Composable
internal fun BoxScope.ViewerChrome(
  index: Int, count: Int, ink: Color, visible: Boolean, backdrop: GlassBackdropState,
  toolbar: FluidToolbarScope.(Int) -> Unit, tools: List<ViewerTool>, tool: ViewerTool?,
  select: (String?) -> Unit, onBack: () -> Unit, onInfo: (() -> Unit)?, strings: FluidViewerStrings,
  preset: (FluidToolbarScope.() -> Unit)? = null, width: Dp = Dp.Infinity, fileName: String? = null,
  documentRoute: Boolean = false,
  file: FluidViewerContent? = null, info: FluidViewerInfo? = null,
  /** F6C.19 · Le azioni del file della pagina e la stampa del visore: il menu che nasce dal nome. */
  fileActions: FluidViewerFileActions? = null, print: (() -> Unit)? = null,
  /** F6C.19 · «Nascondi controlli» nel «•••» di una pagina che non ha azioni del tipo. */
  onHideControls: (() -> Unit)? = null,
  /** F9.17 · Il telaio dice qui se ha la capsula in basso: lo slot `overlay` del visore finisce sulla sua cima. */
  bottomBar: MutableState<Boolean>? = null,
) {
  val policy = LocalFluidMotionPolicy.current
  val progress = remember { Animatable(if (visible) 0f else 1f) }
  LaunchedEffect(visible, policy) {
    val target = if (visible) 0f else 1f
    if (policy.reducedMotion) progress.snapTo(target) else progress.animateTo(target, tween(
      ViewerChromeMotion.duration(!visible, abs(target - progress.value), policy.specScale), easing = LinearEasing,
    ))
  }
  val space = LocalSharedPage.current
  val arrival = remember { Animatable(0f) }
  LaunchedEffect(documentRoute, space, policy) {
    val host = space?.host ?: return@LaunchedEffect
    if (!documentRoute || policy.reducedMotion) {
      arrival.snapTo(0f)
      return@LaunchedEffect
    }
    snapshotFlow { host.upper == space.page && host.isMoving && host.opening }.collectLatest { entering ->
      if (entering) {
        arrival.snapTo(1f)
        arrival.animateTo(0f, tween(ViewerChromeMotion.duration(false, 1f, policy.specScale), easing = LinearEasing))
      } else if (arrival.value > 0f) {
        // The spring can finish before V5 has brought the bars into focus.
        arrival.animateTo(0f, tween(ViewerChromeMotion.duration(false, arrival.value, policy.specScale),
          easing = LinearEasing))
      }
    }
  }
  val minimize = remember(progress, arrival, policy, space) {
    object : FluidToolbarMinimizeProgress {
      override val progress get() =
        maxOf(progress.value, arrival.value, 1f - (space?.let { it.host.backdropArrival(it.page) } ?: 1f))
      override val reducedMotion = policy.reducedMotion
    }
  }
  // Both lines have to fit the shared glass row. At large font scales give the title its whole height.
  val singleLineTitle = LocalDensity.current.fontScale >= 1.5f
  // R4: con un file solo non c'e' una posizione da dire. Vuoto, il contatore sparisce da ogni punto della barra: niente
  // «1 di 1» sotto il nome, nel titolo o per TalkBack, per tutti i tipi di file.
  val counter = if (count > 1) strings.counter(index + 1, count) else ""
  val board = fileName != null && file !is FluidViewerContent.Image &&
    (file !is FluidViewerContent.Media || file.videoSurface == null)
  val isText = file is FluidViewerContent.Text
  val language = (file as? FluidViewerContent.Text)?.source?.language?.takeIf(String::isNotBlank)
  val splitDock = board && tool == null && file !is FluidViewerContent.Unknown
  val isArchive = info?.file?.kind == FluidFileKind.Archive
  val isPdf = file is FluidViewerContent.Pages && info?.file?.kind == FluidFileKind.Pdf
  var actionFailed by remember(index, fileName) { mutableStateOf(false) }
  val measure = rememberTextMeasurer()
  val density = LocalDensity.current
  val faceStyle = MaterialTheme.typography.labelLarge.viewerSize(14.5f, FontWeight.SemiBold)
  val faceWidth: (String) -> Dp = { label ->
    with(density) { measure.measure(label, faceStyle, maxLines = 1).size.width.toDp() + 45.dp }
  }
  // F6C.19: il nome senza estensione con «⌄» apre il menu del file (il titolo selettore di F6B.11), con le voci di
  // File e Quick Look di iOS 26. Un'azione che fallisce lo dice sotto la barra, come quelle di «•••».
  val runFileAction: (() -> Unit) -> Unit = { action ->
    actionFailed = false
    fluidRunFileAction(action) { actionFailed = true }
  }
  val wantsFileMenu = fileName != null && count > 0 && tool == null
  val printAllowed = LocalFluidViewerPolicy.current.print
  val fileMenu: (Set<String>) -> List<ViewerFileEntry>? = { dock ->
    if (!wantsFileMenu) null
    else viewerFileMenuEntries(fileActions, info?.actions.orEmpty(), print, onInfo, dock, strings, printAllowed).ifEmpty { null }
  }
  // F8.27 · Nel foglio (il modo di serie per aprire un file): la X a sinistra, condividi a destra (il foglio di
  // condivisione, con «Apri nell'app predefinita»), «i» nella fila in basso al posto di condividi.
  val sheet = LocalViewerSheet.current
  // F8.27b (trovato da F8.29b): il foglio di condivisione aperto resta aperto quando Android rifà la pagina (una
  // rotazione, il tema). Si salva solo l'«aperto»: l'oggetto da condividere torna da sé dalle azioni del file.
  var sharing by rememberSaveable(index) { mutableStateOf(false) }
  val engineShare = fileActions?.shareItem.takeIf { sheet != null && count > 0 }
  // F8.49 (E-35): lo stesso tasto quando l'indirizzo si dà solo al tocco (`shareItemAtTap`). L'oggetto si chiede una volta,
  // al tocco, e si salva finché il foglio è aperto: dopo una ricreazione torna da qui, senza chiederlo (e concedere) di
  // nuovo.
  val askShare = fileActions?.shareItemAtTap.takeIf { sheet != null && count > 0 && engineShare == null }
  var asked by rememberSaveable(index, stateSaver = FluidShareItem.Saver) { mutableStateOf<FluidShareItem?>(null) }
  val declarationBase = buildFluidToolbar(onBack) {
    var menu: List<ViewerFileEntry>? = null
    // L'azione del tasto in alto a destra nel foglio: il «Condividi» della barra dell'app se c'è (R5), poi il foglio di
    // condivisione dell'engine se il file ha un indirizzo, poi quello delle azioni del file o del pannello.
    var appShare: (() -> Unit)? = null
    var infoPlaced = false
    if (sheet != null) close(onBack, strings.close)
    if (count > 0 && tool == null) {
      if (splitDock) {
        val app = FluidToolbarScope().apply { toolbar(index) }
        val page = FluidToolbarScope().apply { preset?.invoke(this) }
        search = page.search ?: app.search
        keyboard = page.keyboard ?: app.keyboard
        overflowLabel = page.overflowLabel ?: app.overflowLabel
        // Un titolo selettore dichiarato dall'app vince sul menu del file.
        titleSelector = app.titleSelector
        val share = app.entries.filterIsInstance<FluidToolbarButtonEntry>().firstOrNull {
          it.placement == FluidToolbarPlacement.BottomBar && (it.icon == FluidIcons.IosShare || it.icon == FluidIcons.Share)
        }
        // F8.27: nel foglio condividi sta in alto a destra; il posto a destra della fila va a «i».
        val dockShare = if (sheet != null) null else share
        if (sheet != null) appShare = share?.onClick
        val sheetShareLabel = strings.share.takeIf { sheet != null && (engineShare != null || share != null || fileActions?.share != null) }
        val archiveSearch = page.entries.filterIsInstance<FluidToolbarButtonEntry>().firstOrNull {
          isArchive && it.id == CustomPresetButton.Find
        }
        // F6C.19: il «•••» della pagina, con le azioni del suo tipo (`viewerTypeActions`, o un «•••» con menu come quello
        // dell'archivio di prima).
        val typeEntry = page.entries.filterIsInstance<FluidToolbarButtonEntry>().firstOrNull {
          it.id == ViewerTypeActionsId || it.icon == FluidIcons.MoreHoriz && it.menu != null
        }
        menu = fileMenu(viewerEntryLabels(page.entries.filter { it.declaresBottomAction(false) && it !== typeEntry }) +
          listOfNotNull(share?.label, sheetShareLabel))
        // «•••» tiene solo le azioni del tipo: quelle del file stanno nel titolo, senza doppioni.
        val typeMenu = typeEntry?.withoutMenuLabels(menu?.mapTo(HashSet()) { it.label }.orEmpty())
        entries += app.entries.filterNot { it === share }
        entries += page.entries.filter { !it.declaresBottomAction(false) }
        // F6C.20: il testo e il codice hanno «•••» come gli altri tipi (scelta di Alessio del 23 novembre 2026), a
        // sinistra, con le capsule di lettura al centro e condividi a destra. Senza azioni del tipo resta la fila di prima.
        val textDock = isText && typeEntry == null
        group(ViewerButton.BoardDock, placement = FluidToolbarPlacement.BottomBar) {
          if (textDock) flexibleSpacer()
          else if (onInfo != null) {
            if (typeMenu != null) entries += typeMenu
            // Scelta di Alessio del 23 novembre: «•••» c'è sempre. Una pagina senza azioni del tipo ha la sola che vale
            // per ogni pagina, «Nascondi controlli» (il tocco sul file, per chi non lo conosce e per TalkBack).
            else if (menu != null) {
              if (onHideControls != null) action(ViewerButton.More, FluidIcons.MoreHoriz, strings.more) {
                listOf(FluidContextAction(strings.hideControls, onClick = onHideControls))
              }
            } else action(ViewerButton.More, FluidIcons.MoreHoriz, strings.more) {
              info?.actions.orEmpty().filterNot { it.label == strings.share && share != null }
                .map { item ->
                  FluidContextAction(item.label) {
                    actionFailed = false
                    fluidRunFileAction(item.onClick) { actionFailed = true }
                  }
                }
                .ifEmpty { listOf(FluidContextAction(strings.info, onClick = onInfo)) }
            }
            flexibleSpacer()
          }
          val center = page.entries.filter { it.declaresBottomAction(false) && it !== archiveSearch && it !== typeEntry }
            .map { it.withViewerLabels(faceWidth, faceStyle) }
          // F6C.20: col «•••» del testo i gruppi sarebbero quattro («•••», «Aa» e a capo, «Trova», condividi) e la barra ne
          // tiene tre (R5 B11): le capsule di lettura e «Trova» stanno in un vetro solo, e nessun tasto esce.
          if (isText && !textDock) group(ViewerButton.TextReading, placement = FluidToolbarPlacement.BottomBar) {
            entries += center.flatMap { (it as? FluidToolbarGroupEntry)?.children ?: listOf(it) }
          } else entries += center
          if (textDock) {
            if (sheet != null && onInfo != null) {
              group(ViewerButton.TextShare) { button(ViewerButton.Info, FluidIcons.Info, strings.info, onInfo) }
              infoPlaced = true
            } else if (dockShare != null) group(ViewerButton.TextShare) { entries += dockShare }
            flexibleSpacer()
          } else {
            flexibleSpacer()
            when {
              archiveSearch != null -> entries += archiveSearch
              sheet != null && onInfo != null -> {
                button(ViewerButton.Info, FluidIcons.Info, strings.info, onInfo)
                infoPlaced = true
              }
              dockShare != null -> entries += dockShare
            }
          }
        }
      } else {
        toolbar(index)
        preset?.invoke(this)
        var sheetShareLabel: String? = null
        if (sheet != null) {
          // F8.27: il «Condividi» che l'app mette nella fila sale in alto a destra (se l'engine non ha il suo foglio).
          val bottomShare = entries.filterIsInstance<FluidToolbarButtonEntry>().firstOrNull {
            it.placement == FluidToolbarPlacement.BottomBar && (it.icon == FluidIcons.IosShare || it.icon == FluidIcons.Share)
          }
          if (bottomShare != null) {
            entries.remove(bottomShare)
            appShare = bottomShare.onClick
          }
          if (engineShare != null || appShare != null || fileActions?.share != null) sheetShareLabel = strings.share
        }
        menu = fileMenu(viewerEntryLabels(entries.filter { it.declaresBottomAction(false) }) + listOfNotNull(sheetShareLabel))
      }
    }
    val fileEntries = menu
    if (fileEntries != null && titleSelector == null) {
      title(titleMode, menu = { fileEntries.toContextActions(runFileAction) }, selectorHint = strings.fileMenu)
    }
    if (fileName != null && count > 0 && !singleLineTitle) {
      val line = when (file) {
        is FluidViewerContent.Text -> listOfNotNull(language?.replaceFirstChar { it.titlecase() }, file.source.lineCount?.let(strings.lines))
          .joinToString(" · ").ifBlank { counter }
        is FluidViewerContent.Grid -> listOfNotNull(info?.subtitle, strings.sheets(file.source.sheets.size))
          .joinToString(" · ")
        // R4 (`review/R4/w5/opus.md` D4, le scelte di Alessio del 27/11/2026): sotto il nome di un PDF solo quante pagine
        // ha. La pagina che si legge sta nella capsula in basso, e prima «6 di 10» (il file) stava sopra «1 di 6» (la
        // pagina); in una raccolta la posizione la dice TalkBack, dal `subtitleOrdinal`.
        // F8.31: un PDF ancora chiuso dalla password (o che non si è aperto) non ha pagine da contare: niente «0 pagine».
        is FluidViewerContent.Pages -> if (isPdf) file.source.count.takeIf { it > 0 }?.let(strings.pages).orEmpty()
          else info?.subtitle ?: counter
        is FluidViewerContent.Custom -> info?.subtitle?.takeUnless { isArchive } ?: counter
        else -> counter
      }
      // Senza niente da dire non c'e' la seconda riga: il nome resta al centro della barra.
      if (line.isNotEmpty()) subtitle(line)
    }
    if (tool == null && onInfo != null && !infoPlaced) button(ViewerButton.Info, FluidIcons.Info, strings.info,
      placement = if (sheet != null && !splitDock) FluidToolbarPlacement.BottomBar else FluidToolbarPlacement.Trailing,
      onClick = onInfo)
    if (sheet != null && tool == null && count > 0) {
      // R5 (`review/R5/w2/sol.md` W2-S1): il «Condividi» che l'app mette nella sua barra vince sul foglio dell'engine.
      val shareClick: (() -> Unit)? = when {
        appShare != null -> appShare
        engineShare != null -> ({ sharing = true })
        // Un file che non esce lancia, e la barra lo dice (`runFileAction`).
        askShare != null -> ({ asked = checkNotNull(askShare()) { "Il file non si può condividere" } })
        fileActions?.share != null -> fileActions.share
        else -> info?.actions?.firstOrNull { it.label == strings.share }?.onClick
      }
      if (shareClick != null) button(ViewerButton.Share, FluidIcons.IosShare, strings.share,
        placement = FluidToolbarPlacement.Trailing, onClick = { runFileAction(shareClick) })
    }
    group(ViewerButton.Tools, placement = FluidToolbarPlacement.BottomBar) {
      if (tool == null) {
        if (count > 0) for (item in tools) button(ToolButton(item.id), item.icon, item.label, { select(item.id) })
      } else {
        tool.actions(this, index)
        // R37 · E-107: `select(null)` è «Fine»: il visore chiede il veto allo strumento e, col sì, chiama `onDone`.
        button(ViewerButton.Done, FluidIcons.Check, strings.done, { select(null) })
      }
    }
  }
  val accent = language?.let { MaterialTheme.colorScheme.tertiary }
  val declaration = if (!board) declarationBase else FluidToolbarDeclaration(
    declarationBase.entries, declarationBase.titleMode, declarationBase.subtitle, declarationBase.search,
    declarationBase.overflowLabel, declarationBase.keyboard, declarationBase.titleSelector, viewerLayout = true,
    subtitleAccent = accent,
    subtitleOrdinal = counter.takeIf { count > 1 && declarationBase.subtitle != null && declarationBase.subtitle != counter },
  )
  // F6C.19: il nome senza estensione, come in Quick Look.
  val shownName = fileName?.let(::fluidViewerTitleName)
  val title = when {
    shownName == null -> counter
    // Coi caratteri grandi la riga e' una sola: la posizione, quando c'e', sta davanti al nome.
    singleLineTitle -> if (counter.isEmpty()) shownName else "$counter · $shownName"
    else -> shownName
  }
  val front by LocalFluidRouteFront.current
  val chrome = if (LocalFluidPagePreparing.current) null else LocalFluidChromeController.current
  val replacement = remember { FluidBottomReplacement() }
  val anchored = LocalFluidPageBar.current != null
  CompositionLocalProvider(LocalContentColor provides ink, LocalFluidToolbarMinimize provides minimize) {
    // The shell renders these very slots on its existing glass when it has a tab bar (F6B.2).
    replacement.declaration = declaration
    // F8.105 (E-78 di Pampa Archive): il visore chiede sempre il posto della tab bar, anche senza tasti in basso (la foto, il
    // file sconosciuto). Con i tasti la pillola diventa la sua capsula (F6B.2); senza, la pillola si ritira e al suo posto
    // non c'è niente, come in Foto di iOS. Fino alla F8.105 lo chiedeva solo con i tasti, e sul telefono la pillola restava
    // sopra la parte bassa della foto.
    replacement.replacesTabBar = true
    replacement.context = currentCompositionLocalContext
    replacement.minimize = minimize
    DisposableEffect(chrome, backdrop, replacement) {
      chrome?.registerBackdrop(replacement, backdrop)
      chrome?.setBottomReplacement(replacement, replacement)
      onDispose { chrome?.unregisterBackdrop(replacement) }
    }
    SideEffect { chrome?.setBackdropFront(replacement, front) }
    // Una ricerca dichiarata (F6C.2, «trova» del preset testo): la disegna la barra dell'host, o qui fuori da un host.
    val search = key(index) {
      rememberToolbarSearch(rememberOwnedSearch(declaration.search), width, declared = true)
    }
    // F9.17: detto mentre il telaio si compone, prima dello slot che lo legge (nessuna lettura di prima da rifare). La
    // capsula conta anche quando le barre sono nascoste: il posto sopra di lei non salta.
    val hasBottomBar = declaration.hasBottomBar && search?.occupiesBottom != true
    if (bottomBar != null && bottomBar.value != hasBottomBar) bottomBar.value = hasBottomBar
    if (count > 1 && !anchored) {
      val veil = rememberGlassBackdrop()
      ViewerPagerTopVeil(veil, board, minimize)
      CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
        FluidPageChromeContent(title, Modifier.align(Alignment.TopCenter).glassContainer(veil), onBack, backdrop = null,
          barTint = null, toolbar = declaration, actions = {}, minimize = minimize, search = search)
      }
    } else {
      FluidPageChromeContent(title, Modifier.align(Alignment.TopCenter), onBack, backdrop,
        barTint = null, toolbar = declaration, actions = {}, minimize = minimize, search = search)
    }
    if (!anchored) {
      // Due file non sono due stati della stessa capsula. La memoria della barra anima solo i cambi
      // interni allo stesso file (per esempio da lettura a ricerca), con il suo vetro e le sue azioni.
      key(index) {
        if (search?.occupiesBottom != true && (count <= 1 || hasBottomBar)) {
          FluidBottomBar(declaration, backdrop, minimize, Modifier.align(Alignment.BottomCenter))
        }
        if (search != null) FluidToolbarSearchOverlay(search, declaration, backdrop, minimize)
      }
    }
    // F8.27: il foglio di condivisione del tasto in alto a destra, con «Apri nell'app predefinita». M1 (28/11): sale dal
    // basso come ogni foglio; il tasto resta al suo posto.
    if (engineShare != null || askShare != null) {
      val context = LocalContext.current
      // F8.30b: senza un'altra app l'avviso è la notifica di vetro dell'engine (il Toast solo senza la sua notifica).
      val notice = rememberFluidNoOtherAppNotice(strings.noOtherApp)
      val openDefault = remember(context, strings.openInDefaultApp, strings.noOtherApp, notice) {
        FluidShareActions.openInDefaultApp(context, strings.openInDefaultApp, noOtherApp = strings.noOtherApp,
          onNoOtherApp = { item -> notice(item.fileName ?: item.title) })
      }
      FluidShareSheet(
        item = if (engineShare != null) engineShare.takeIf { sharing } else asked,
        onDismissRequest = {
          sharing = false
          asked = null
        },
        actions = listOf(openDefault),
        // R38 · E-137 (revisione C1): con `FluidViewerPolicy(print = false)` neanche il foglio di condivisione del visore
        // offre «Stampa». La regola si legge qui, fuori dal foglio (che l'host compone altrove).
        options = FluidShareOptions(print = printAllowed),
        // F8.49: il foglio parla la lingua del visore.
        labels = LocalFluidLabels.current.viewer.share,

      )
    }
    if (actionFailed && visible) Text(strings.actionFailed,
      Modifier.align(Alignment.BottomCenter).padding(bottom = viewerBottomCapsuleTop() + 16.dp)
        .background(MaterialTheme.colorScheme.surface, FluidCapsuleShape).padding(horizontal = 14.dp, vertical = 6.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error,
      style = MaterialTheme.typography.bodyMedium)
  }
}

/**
 * Nel pager il fondo dietro il titolo può contenere due file alla volta. Il velo prende il colore
 * dalla stessa pagina che dà titolo e inchiostro, e lo offre anche alle lenti dei controlli.
 */
@Composable
private fun BoxScope.ViewerPagerTopVeil(veil: GlassBackdropState, board: Boolean, minimize: FluidToolbarMinimizeProgress) {
  val minimum = if (board && LocalViewerSheet.current == null) ViewerBoardTopInset else 0.dp
  val inset = maxOf(fluidTopChromeInset(), minimum)
  val height = fluidTopBarChromeHeight(inset, fluidChromeScrollEdge())
  val rowEnd = (inset + FluidScreenDefaults.ControlRowHeight) / height
  val color = MaterialTheme.colorScheme.surface
  Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(height).glassMaterialSource(veil)
    .drawWithCache {
      val brush = Brush.verticalGradient(rowEnd to color, 1f to color.copy(alpha = 0f))
      onDrawBehind { drawRect(brush, alpha = 1f - minimize.progress.coerceIn(0f, 1f)) }
    })
}

/** Le etichette dei tasti di [entries], anche dentro i gruppi: la barra in basso le ha già, il menu del file no. */
private fun viewerEntryLabels(entries: List<FluidToolbarEntry>): Set<String> = buildSet {
  fun visit(list: List<FluidToolbarEntry>) {
    for (entry in list) when (entry) {
      is FluidToolbarButtonEntry -> {
        entry.label?.let(::add)
        entry.text?.let(::add)
      }
      is FluidToolbarGroupEntry -> visit(entry.children)
      else -> Unit
    }
  }
  visit(entries)
}

/**
 * F6C.19 · Il «•••» di una pagina senza le voci che il menu del file ha già ([labels]); null se non gli resta niente,
 * così non si apre un menu vuoto.
 */
private fun FluidToolbarButtonEntry.withoutMenuLabels(labels: Set<String>): FluidToolbarButtonEntry? {
  val original = menu ?: return this
  if (original().none { it.label !in labels }) return null
  if (labels.isEmpty()) return this
  return FluidToolbarButtonEntry(id, role, placement, priority, icon = icon, text = text, label = label, onClick = onClick,
    tint = tint, selected = selected, enabled = enabled, badgeCount = badgeCount, badgeDot = badgeDot,
    sharedBackground = sharedBackground, destructive = destructive, width = width, custom = custom,
    defaultLabel = defaultLabel, overflow = overflow, menu = { original().filterNot { it.label in labels } }, type = type,
    undo = undo, transientUndo = transientUndo)
}

private fun FluidToolbarEntry.withViewerLabels(width: (String) -> Dp, style: androidx.compose.ui.text.TextStyle): FluidToolbarEntry {
  if (this is FluidToolbarGroupEntry) return FluidToolbarGroupEntry(id, placement, priority, overflow, sharedBackground,
    children.map { it.withViewerLabels(width, style) })
  if (this !is FluidToolbarButtonEntry || onClick == null || menu != null || custom != null || type != null || undo != null ||
    icon == null || label == null || id == TextPresetButton.Wrap) return this
  return FluidToolbarButtonEntry(id, role, placement, priority, icon = icon, label = label, onClick = onClick,
    tint = tint, selected = selected, enabled = enabled, badgeCount = badgeCount, badgeDot = badgeDot,
    sharedBackground = sharedBackground, destructive = destructive, width = width(label), overflow = overflow,
    custom = {
      val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        FluidIcon(icon, null, tint = color, size = 18.dp)
        Text(label, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    })
}

@Composable
internal fun ViewerToolbarSubtitle(declaration: FluidToolbarDeclaration?, fallback: String) {
  val ink = LocalContentColor.current.copy(alpha = FluidToolbarDefaults.SubtitleInk)
  // Keep the position in the file collection available to accessibility while the visible
  // subtitle describes the document being read.
  val ordinal = declaration?.subtitleOrdinal
  val position = if (ordinal == null) Modifier else Modifier.semantics { text = AnnotatedString(ordinal) }
  Row(position, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    declaration?.subtitleAccent?.let { Box(Modifier.size(7.dp).background(it, FluidCapsuleShape)) }
    Text(fallback, style = if (declaration?.viewerLayout == true)
      MaterialTheme.typography.bodySmall.viewerSize(12f, FontWeight.Medium) else MaterialTheme.typography.bodySmall,
      color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/**
 * How far from the bottom of the screen the viewer's bottom capsule ends (F6C.15b): the navigation bar, the bar's own
 * lift ([fluidBottomBarLift]: above the app's tab bar when there is one ([LocalFluidBottomInset]), otherwise
 * [FluidBottomBarPlacement.ScreenEdgeDistance] from the screen edge) and its height. A row that floats above the capsule
 * (the sheet tabs of the grid) stands on this line plus a gap, and the content of a page that scrolls ends above both,
 * so at the end of the scroll nothing stays under a capsule. The navigation bar counts even while it is hidden with the
 * chrome, so the content does not jump.
 *
 * F6C.20: the same line where `FluidBottomBar` draws the viewer's row («•••», the centre capsule, share), on every
 * viewer page. Quick Look in iOS 26 puts that glass 28 pt from the bottom of the screen
 * (`artifacts/liquid-glass/ricerca/visori-2/apple/ql-pdf-pagina.png`), the same measure F6B.15 gave the pages' bottom bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun viewerBottomCapsuleTop(): Dp {
  val navigation = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
  return navigation + fluidBottomBarLift(LocalFluidBottomInset.current, navigation) + FluidFloatingCapsuleDefaults.ActionSize
}

@Composable
internal fun viewerPhotoSpace(compactInspector: Boolean): Float {
  val target = if (compactInspector) 1f - FluidSheetMediumFraction else 1f
  if (LocalFluidMotionPolicy.current.reducedMotion) return target
  return animateFloatAsState(target, FluidMotion.gentle(), label = "ViewerPhotoSpace").value
}

@Composable
internal fun BoxScope.ViewerInfo(
  open: Boolean, wide: Boolean, backdrop: GlassBackdropState, strings: FluidViewerStrings,
  close: () -> Unit, body: @Composable () -> Unit,
) {
  var large by rememberSaveable(open) { mutableStateOf(false) }
  if (!wide) {
    val pageColors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalFluidSheetEdgeToEdge provides true) {
      FluidGlassSheet(visible = open, onDismissRequest = close, paneTitle = strings.info,
        detents = setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large),
        selectedDetent = if (large) FluidSheetDetent.Large else FluidSheetDetent.Medium,
        onSelectedDetentChange = { large = it == FluidSheetDetent.Large },
        undimmedUpTo = FluidSheetDetent.Medium) {
        CompositionLocalProvider(LocalViewerInfoPageColors provides pageColors) { body() }
      }
    }
    return
  }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val side = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
  AnimatedVisibility(open, modifier = Modifier.align(Alignment.CenterEnd),
    enter = if (reduced) androidx.compose.animation.EnterTransition.None else slideInHorizontally(FluidMotion.gentle()) { it * side },
    exit = if (reduced) androidx.compose.animation.ExitTransition.None else slideOutHorizontally(FluidMotion.gentle()) { it * side }) {
    Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(FluidScreenDefaults.HorizontalPadding)
      .width(FluidDrawerDefaults.Width).fillMaxHeight()
      .glassSurface(backdrop, GlassDefaults.panelTint(), ContinuousCornerShape(FluidRadius.Sheet))
      .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } }
      .semantics { paneTitle = strings.info }) {
      body()
    }
  }
}

/**
 * Restore status and navigation visibility independently, including the host's original icon contrast.
 *
 * F7.33f (scelta di Alessio, D6 di F7.33: B) · **L'ora e le icone di sistema seguono la striscia della barra in alto**
 * ([bar]), come in `FluidScreen` e come Quick Look di iOS 26: scure sopra un file chiaro (la carta di una foto, una pagina
 * bianca, anche in tema scuro), chiare sopra una foto scura. La decisione è quella della barra, con la sua sonda e i suoi
 * tempi (il giro di F7.33, la rilettura quando la pagina cambia da sola di F7.33e): le icone cambiano una volta per giro,
 * nel fotogramma in cui il titolo della barra è trasparente. Finché la barra non ha letto, o senza la sonda (sotto
 * Android 13, `Classic`), il lato di partenza di sempre: chiare sulle foto, del tema sul resto; fra due letture (una
 * pagina che arriva, lo zoom di una rotta) resta l'ultima decisione, senza ripassare dal lato di partenza. Prima il
 * visore le fissava dal tipo di file: sul Tab S9, in scuro, l'ora era bianca sopra il PDF bianco.
 *
 * Le scrive il tema che governa la finestra (`FluidStatusBarSide.cover`): così una rotazione o un cambio di tema col
 * visore aperto non le rimette del tema, e all'uscita torna la richiesta della schermata sotto. Senza un tema che governa
 * la finestra le scrive il visore e le rimette com'erano.
 */
@Composable
@Suppress("DEPRECATION")
internal fun ViewerSystemBars(visible: Boolean, photo: Boolean, sheet: Boolean = false, bar: FluidBarShadeSink? = null) {
  val window = LocalActivity.current?.window ?: return
  val view = LocalView.current
  val light = !photo && MaterialTheme.colorScheme.surface.luminance() > 0.5f
  val controller = remember(window, view) { WindowCompat.getInsetsController(window, view) }
  // F8.27: nel foglio la barra di stato sta sopra la pagina dell'app scurita, non sopra il file: resta com'è (visibile,
  // coi colori dell'app). Il visore governa solo la barra di navigazione, che sta sopra il fondo del file. F7.33f: come
  // il foglio di Mail di iOS 26 (WWDC25 284, f25405–f25425): l'ora resta quella dell'app sopra la pagina scurita.
  val status = if (sheet) 0 else WindowInsetsCompat.Type.statusBars()
  val navigation = WindowInsetsCompat.Type.navigationBars()
  val side = if (sheet) null else LocalFluidStatusBarSide.current
  // Nessun tema governa la finestra: le icone della barra di stato le scrive il visore, e le rimette all'uscita.
  val ownsStatusIcons = !sheet && side == null
  DisposableEffect(window, view) {
    val original = ViewCompat.getRootWindowInsets(view)
    // Before R a gesture bar can have no inset even when requested. Preserve the actual window flags.
    val legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.R
    val flags = window.decorView.systemUiVisibility
    val statusVisible = if (legacy) flags and View.SYSTEM_UI_FLAG_FULLSCREEN == 0 &&
      window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN == 0 else original?.isVisible(status) != false
    val navigationVisible = if (legacy) flags and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION == 0 else original?.isVisible(navigation) != false
    val statusLight = controller.isAppearanceLightStatusBars
    val navigationLight = controller.isAppearanceLightNavigationBars
    onDispose {
      if (!sheet) if (statusVisible) controller.show(status) else controller.hide(status)
      if (navigationVisible) controller.show(navigation) else controller.hide(navigation)
      if (ownsStatusIcons) controller.isAppearanceLightStatusBars = statusLight
      controller.isAppearanceLightNavigationBars = navigationLight
    }
  }
  // R5 (`review/R5/w2/opus.md` 6, la «vista per caso» di F7.33f): la maniglia dei gesti la copre anche il tema, come
  // l'ora. Il tema rimette le barre a ogni cambio di configurazione (F6B.12): senza la copertura una rotazione col visore
  // sopra una foto nera rimetteva la maniglia del tema chiaro, scura sul nero. Anche nel foglio, dove il visore governa solo
  // questa barra.
  val navigationSide = LocalFluidStatusBarSide.current
  val navigationOwner = remember { Any() }
  LaunchedEffect(controller, visible, light) {
    navigationSide?.coverNavigation(navigationOwner, light)
    controller.isAppearanceLightNavigationBars = light
    if (visible) controller.show(status or navigation) else controller.hide(status or navigation)
  }
  if (navigationSide != null) DisposableEffect(navigationSide, navigationOwner) {
    onDispose { navigationSide.uncoverNavigation(navigationOwner) }
  }
  if (sheet) return
  val start by rememberUpdatedState(light)
  val owner = remember { Any() }
  LaunchedEffect(controller, side, owner, bar) {
    snapshotFlow { fluidStatusBarLightOver(bar?.shade) to start }.collect { (decided, fallback) ->
      if (decided != null) bar?.lastStatusLight = decided
      val lightIcons = bar?.lastStatusLight ?: fallback
      if (side != null) {
        side.cover(owner, darkUnder = !lightIcons)
      } else {
        controller.isAppearanceLightStatusBars = lightIcons
      }
    }
  }
  if (side != null) DisposableEffect(side, owner) { onDispose { side.uncover(owner) } }
}
