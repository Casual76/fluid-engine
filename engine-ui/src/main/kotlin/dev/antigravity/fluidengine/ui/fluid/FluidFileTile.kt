package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.icons.AudioFile
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Code
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Draft
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.FolderZip
import dev.antigravity.fluidengine.ui.fluid.icons.Image
import dev.antigravity.fluidengine.ui.fluid.icons.PictureAsPdf
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Slideshow
import dev.antigravity.fluidengine.ui.fluid.icons.TableChart
import dev.antigravity.fluidengine.ui.fluid.icons.VideoFile
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import java.util.Locale

/** Spaziatura interna di [FluidFileTile]: 16 dp orizzontali come [FluidListRow] e `FluidCard`, 12 dp verticali. */
internal val FluidFileTileHorizontalPadding = 16.dp
internal val FluidFileTileVerticalPadding = 12.dp

/** I valori di serie di [FluidFileTile]. */
object FluidFileTileDefaults {
  /**
   * La spaziatura interna di serie della tessera: 16 dp ai lati, come [FluidListRow] e `FluidCard`, e 12 dp sopra e
   * sotto. Un'app che mette le tessere sotto un titolo senza rientro passa `PaddingValues(horizontal = 0.dp, vertical = 12.dp)`
   * perché il contenuto parta dallo stesso filo del titolo.
   */
  val ContentPadding: PaddingValues = PaddingValues(
    horizontal = FluidFileTileHorizontalPadding,
    vertical = FluidFileTileVerticalPadding,
  )
}

/** Stato deciso dall'app: nessun download, accesso URI o caricamento immagini viene avviato dall'engine. */
@Stable
sealed interface FluidFileStatus {
  data object Remote : FluidFileStatus
  data object Ready : FluidFileStatus
  /** Lettura differita: passare { state.value }, senza leggere il progresso nella riga chiamante. Null = indeterminato. */
  class Transferring(val progress: () -> Float? = { null }) : FluidFileStatus
  data object Failed : FluidFileStatus
}

/**
 * File in un gruppo di contenuto. Nome fino a due righe, estensione finale conservata e nome intero per TalkBack.
 * [thumbnail] e [trailingMenu] sono dell'app: il menu deve usare gli host Fluid, la miniatura non deve sostituire
 * l'avviso sugli eseguibili. [onClick] scarica Remote o apre Ready; durante trasferimento/errore e disabilitato.
 * Estensioni patologiche piu larghe di due righe richiedono al chiamante spazio sufficiente per essere leggibili.
 * [locale] scrive il peso; di serie (F8.53) [fluidFormatLocale], quella delle frasi dell'engine: il peso sta nella frase
 * di TalkBack con le parole dell'engine.
 * [contentPadding] (R37 · P-09) è la spaziatura interna della tessera, [FluidFileTileDefaults.ContentPadding] di serie
 * (16 dp ai lati e 12 sopra e sotto, come prima): serve a chi mette le tessere sotto un titolo senza rientro. Sta in coda
 * perché le chiamate posizionali di prima restino quelle di prima.
 * [statusText] (R39 · M-156) è la scritta di stato decisa dall'app («Pronto: parte con la mail»): sta nella riga sotto il
 * nome, dopo il peso, **al posto** della parola di stato dell'engine («Scaricato», «Da scaricare», «Errore», «In corso»), e
 * è la stessa frase che legge TalkBack. Di serie `null`: la riga è quella di sempre; vuota o di soli spazi vale come `null`.
 * Non cambia ciò che la tessera fa: [status] decide ancora il tocco, la barra d'avanzamento e i tasti.
 */
@Composable
fun FluidFileTile(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  mimeType: String? = null,
  sizeBytes: Long? = null,
  status: FluidFileStatus = FluidFileStatus.Ready,
  onCancel: (() -> Unit)? = null,
  onRetry: (() -> Unit)? = null,
  onRemove: (() -> Unit)? = null,
  thumbnail: (@Composable () -> Unit)? = null,
  trailingMenu: (@Composable () -> Unit)? = null,
  locale: Locale = fluidFormatLocale(),
  contentPadding: PaddingValues = FluidFileTileDefaults.ContentPadding,
  statusText: String? = null,
) {
  val labels = LocalFluidLabels.current
  val kind = remember(name, mimeType) { FluidFileKind.from(mimeType, name) }
  val size = remember(sizeBytes, locale) { sizeBytes?.let { fluidFormatFileSize(it, locale) } }
  // La parola di stato: quella dell'app se ce n'e' una (M-156), altrimenti quella dell'engine.
  val stateLabel = statusText?.takeIf { it.isNotBlank() } ?: when (status) {
    FluidFileStatus.Remote -> labels.fileRemote
    FluidFileStatus.Ready -> labels.fileReady
    FluidFileStatus.Failed -> labels.fileFailed
    is FluidFileStatus.Transferring -> labels.fileTransferring
  }
  val description = listOfNotNull(name, labels.fileKind(kind), size, stateLabel).joinToString(", ")
  val hasTrailing = (status is FluidFileStatus.Transferring && onCancel != null) ||
    (status == FluidFileStatus.Failed && onRetry != null) ||
    onRemove != null ||
    trailingMenu != null
  Column(
    modifier.padding(contentPadding),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
          .fluidRowPressable(
            onClick = if (status == FluidFileStatus.Ready || status == FluidFileStatus.Remote) onClick else null,
            role = Role.Button,
            animateFeedback = LocalFluidMotionPolicy.current.allowDecorativeMotion,
          )
          .semantics(mergeDescendants = true) { contentDescription = description }
          .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(Modifier.clearAndSetSemantics {}) {
          if (thumbnail != null && kind != FluidFileKind.Executable) Box(Modifier.size(40.dp).clip(ContinuousCornerShape(FluidRadius.Small))) { thumbnail() }
          else FileIcon(kind, 40, fluidFileGlyph(kind, name, mimeType))
        }
        Column(Modifier.weight(1f).clearAndSetSemantics {}) {
          FileName(name, 2)
          Text(listOfNotNull(size, stateLabel).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (hasTrailing) {
        Column {
          if (status is FluidFileStatus.Transferring && onCancel != null) FileAction(labels.fileCancel, FluidIcons.Close, onCancel)
          if (status == FluidFileStatus.Failed && onRetry != null) FileAction(labels.fileRetry, FluidIcons.Refresh, onRetry)
          if (onRemove != null) FileAction(labels.fileRemove, FluidIcons.Delete, onRemove)
          trailingMenu?.invoke()
        }
      }
    }
    if (status is FluidFileStatus.Transferring) FileProgress(status)
  }
}

/** La firma della R37, con `contentPadding` e senza `statusText`: resta nel bytecode per chi è già compilato contro la R37 o la R38. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidFileTile(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  mimeType: String? = null,
  sizeBytes: Long? = null,
  status: FluidFileStatus = FluidFileStatus.Ready,
  onCancel: (() -> Unit)? = null,
  onRetry: (() -> Unit)? = null,
  onRemove: (() -> Unit)? = null,
  thumbnail: (@Composable () -> Unit)? = null,
  trailingMenu: (@Composable () -> Unit)? = null,
  locale: Locale = fluidFormatLocale(),
  contentPadding: PaddingValues = FluidFileTileDefaults.ContentPadding,
) = FluidFileTile(
  name = name,
  onClick = onClick,
  modifier = modifier,
  mimeType = mimeType,
  sizeBytes = sizeBytes,
  status = status,
  onCancel = onCancel,
  onRetry = onRetry,
  onRemove = onRemove,
  thumbnail = thumbnail,
  trailingMenu = trailingMenu,
  locale = locale,
  contentPadding = contentPadding,
  statusText = null,
)

/** La firma della R36, senza `contentPadding`: resta nel bytecode per chi è già compilato contro la R36. */
@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidFileTile(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  mimeType: String? = null,
  sizeBytes: Long? = null,
  status: FluidFileStatus = FluidFileStatus.Ready,
  onCancel: (() -> Unit)? = null,
  onRetry: (() -> Unit)? = null,
  onRemove: (() -> Unit)? = null,
  thumbnail: (@Composable () -> Unit)? = null,
  trailingMenu: (@Composable () -> Unit)? = null,
  locale: Locale = fluidFormatLocale(),
) = FluidFileTile(
  name = name,
  onClick = onClick,
  modifier = modifier,
  mimeType = mimeType,
  sizeBytes = sizeBytes,
  status = status,
  onCancel = onCancel,
  onRetry = onRetry,
  onRemove = onRemove,
  thumbnail = thumbnail,
  trailingMenu = trailingMenu,
  locale = locale,
  contentPadding = FluidFileTileDefaults.ContentPadding,
  statusText = null,
)

/**
 * File compatto per righe dense: superficie piu bassa del bersaglio tattile Compose da 48 dp, espanso fuori
 * dal layout tramite ViewConfiguration. Lasciare spazio fra chip per evitare bersagli sovrapposti.
 * Il gesto cede agli scroll degli antenati; l'estensione non viene sostituita da quella dichiarata dal MIME.
 */
@Composable
fun FluidFileChip(
  name: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  mimeType: String? = null,
) {
  val kind = remember(name, mimeType) { FluidFileKind.from(mimeType, name) }
  val labels = LocalFluidLabels.current
  val viewConfiguration = LocalViewConfiguration.current
  val touchConfiguration = remember(viewConfiguration) {
    object : ViewConfiguration by viewConfiguration {
      override val minimumTouchTargetSize = DpSize(
        maxOf(48.dp, viewConfiguration.minimumTouchTargetSize.width),
        maxOf(48.dp, viewConfiguration.minimumTouchTargetSize.height),
      )
    }
  }
  CompositionLocalProvider(LocalViewConfiguration provides touchConfiguration) {
    Row(
      modifier.widthIn(min = 48.dp, max = 240.dp)
        .fluidPressable(onClick = onClick, role = Role.Button, feedback = FluidPressFeedback.Expand, grip = FluidPressGrip.YieldsToScroll)
        .semantics { contentDescription = "$name, ${labels.fileKind(kind)}" }
        .clip(ContinuousCornerShape(FluidRadius.Control))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Box(Modifier.clearAndSetSemantics {}) { FileIcon(kind, 24, fluidFileGlyph(kind, name, mimeType)) }
      Box(Modifier.weight(1f, fill = false).clearAndSetSemantics {}) { FileName(name, 1) }
    }
  }
}

@Composable
private fun FileName(name: String, lines: Int) {
  val style = MaterialTheme.typography.bodyMedium
  val measurer = rememberTextMeasurer()
  BoxWithConstraints {
    val width = constraints.maxWidth
    val display = remember(name, width, style, lines, measurer) {
      fun fits(value: String) = !measurer.measure(value, style, maxLines = lines, constraints = Constraints(maxWidth = width)).hasVisualOverflow
      if (fits(name)) name else {
        var low = 0
        var high = name.codePointCount(0, name.length)
        while (low < high) {
          val mid = (low + high + 1) / 2
          if (fits(fluidTruncateFileName(name, mid))) low = mid else high = mid - 1
        }
        fluidTruncateFileName(name, low)
      }
    }
    Text(display, style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = lines)
  }
}

@Composable
private fun FileProgress(status: FluidFileStatus.Transferring) {
  // Unico scope che legge il valore: la riga e il nome non vengono ricomposti a ogni percentuale.
  val progress = status.progress()?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
  val semantics = Modifier.semantics {
    progressBarRangeInfo = progress?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
  }
  if (progress != null) FluidProgressBar(progress = { progress }, modifier = semantics)
  else if (LocalFluidMotionPolicy.current.reducedMotion) FluidProgressBar(progress = { 0.35f }, modifier = semantics)
  else FluidIndeterminateBar(modifier = semantics)
}

@Composable
private fun FileAction(label: String, icon: ImageVector, action: () -> Unit) {
  Box(Modifier.size(48.dp).fluidPressable(onClick = action, role = Role.Button, grip = FluidPressGrip.YieldsToScroll)
    .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
  }
}

@Composable
internal fun FileIcon(kind: FluidFileKind, size: Int, glyph: ImageVector = fluidFileGlyph(kind)) {
  FluidToneTile(if (kind == FluidFileKind.Executable) FluidTone.Warning else FluidTone.Primary, size = size.dp) {
    Icon(glyph, contentDescription = null)
  }
}

/**
 * L'icona di un tipo di file, la stessa in tutto l'engine: [FluidFileTile], il visore di un file che nessuno legge e lo
 * sfoglia-file di engine-files quando la miniatura non c'è (pubblica dalla F8.56).
 */
fun fluidFileGlyph(kind: FluidFileKind): ImageVector = when (kind) {
    FluidFileKind.Image -> FluidIcons.Image
    FluidFileKind.Pdf -> FluidIcons.PictureAsPdf
    FluidFileKind.Document -> FluidIcons.Description
    FluidFileKind.Spreadsheet -> FluidIcons.TableChart
    FluidFileKind.Presentation -> FluidIcons.Slideshow
    FluidFileKind.Archive -> FluidIcons.FolderZip
    FluidFileKind.Audio -> FluidIcons.AudioFile
    FluidFileKind.Video -> FluidIcons.VideoFile
    FluidFileKind.Text -> FluidIcons.Description
    FluidFileKind.Executable -> FluidIcons.Warning
    FluidFileKind.Other -> FluidIcons.Draft
}

/** Distingue il codice dal testo semplice quando sono disponibili il nome del file o il MIME. */
fun fluidFileGlyph(kind: FluidFileKind, fileName: String, mimeType: String? = null): ImageVector =
  if (kind == FluidFileKind.Text && fluidFileIsCode(fileName, mimeType)) FluidIcons.Code else fluidFileGlyph(kind)
