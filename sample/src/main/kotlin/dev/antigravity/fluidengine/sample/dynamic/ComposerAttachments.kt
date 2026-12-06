package dev.antigravity.fluidengine.sample.dynamic

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.fluidengine.sample.viewer.VisoreFile
import dev.antigravity.fluidengine.sample.viewer.VisoriFiles
import dev.antigravity.fluidengine.viewer.FluidFileThumbnailImage
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import dev.antigravity.fluidengine.viewer.rememberFluidFileThumbnail

// F6B.16: gli allegati del composer con l'anteprima. Le scene «Messaggio» e «assistente» allegano file veri della galleria
// «Visori» (una foto e il PDF del quaderno), copiati nella cartella dell'app come fa un'app vera, e l'anteprima è la
// miniatura di `FluidFileThumbnails` (F6C.17): la foto ritagliata, la prima pagina del PDF.

/** I file che le scene del composer allegano: due foto e un PDF della galleria «Visori». */
internal object ComposerAttachmentFiles {
  val photos: List<VisoreFile> = VisoriFiles.gallery.filter { it.id == "lancio" || it.id == "collins" }
  val document: VisoreFile = VisoriFiles.gallery.first { it.id == "quaderno" }
  val all: List<VisoreFile> = photos + document

  /** La cartella in cui si copiano. */
  const val Scene: String = "composer"
}

/** I file allegabili, pronti nella cartella dell'app (null finché la copia non è finita). */
@Composable
internal fun rememberComposerAttachmentFiles(): State<Map<String, FluidViewerFile>?> {
  val context = LocalContext.current
  return produceState<Map<String, FluidViewerFile>?>(null, context) {
    val files = ComposerAttachmentFiles.all
    value = files.map { it.id }.zip(VisoriFiles.prepare(context, files, ComposerAttachmentFiles.Scene)).toMap()
  }
}

/**
 * F8.34 · Le proporzioni di una foto della galleria (larghezza su altezza), lette dalle misure del file senza decodificarlo:
 * il riquadro nasce già largo quanto la foto, prima che arrivi la miniatura. Un'app vera le ha dal file o da MediaStore.
 */
@Composable
internal fun rememberPhotoAspect(source: VisoreFile): Float? {
  val context = LocalContext.current
  return remember(source.id) {
    val resource = source.resource ?: return@remember null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resource, bounds)
    if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else null
  }
}

/**
 * Un allegato del vassoio con l'anteprima vera: [file] (null finché non è pronto) dà la miniatura di `FluidFileThumbnails`
 * alla misura del riquadro. Una foto riempie il riquadro, gli altri file stanno accanto al nome.
 */
@Composable
internal fun ComposerFileAttachment(
  file: FluidViewerFile?,
  label: String,
  photo: Boolean,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
  /** F8.27: il tocco sul riquadro apre l'allegato nel foglio del visore ([ComposerAttachmentPreview]). */
  onOpen: (() -> Unit)? = null,
  /** F8.34: le proporzioni di una foto ([rememberPhotoAspect]): la foto si vede intera; null, il quadrato. */
  aspectRatio: Float? = null,
) {
  // F8.34: la miniatura grande quanto il lato lungo del riquadro, così una foto larga non si ingrandisce sfocata.
  val side = FluidComposerAttachmentDefaults.Height * if (photo && aspectRatio != null && aspectRatio.isFinite() && aspectRatio > 1f)
    aspectRatio.coerceAtMost(FluidComposerAttachmentDefaults.MaxPhotoAspect) else 1f
  val px = with(LocalDensity.current) { side.roundToPx() }
  FluidComposerAttachment(
    label = label,
    onRemove = onRemove,
    onOpen = onOpen,
    modifier = modifier,
    style = if (photo) FluidComposerAttachmentStyle.Photo else FluidComposerAttachmentStyle.File,
    aspectRatio = if (photo) aspectRatio else null,
  ) {
    val thumbnail = rememberFluidFileThumbnail(file, px)
    if (thumbnail != null) FluidFileThumbnailImage(thumbnail, Modifier.fillMaxSize(), contentDescription = null)
  }
}

/**
 * F8.27 · L'anteprima di un allegato del composer nel foglio del visore (il modo di serie per aprire un file, come Quick
 * Look in Messaggi e in Mail): la X in alto a sinistra, condividi a destra. Niente se [file] è null.
 */
@Composable
internal fun ComposerAttachmentPreview(file: FluidViewerFile?, onDismiss: () -> Unit) {
  if (file == null) return
  key(file) {
    val opened = rememberFluidViewerFiles(remember(file) { listOf(file) })
    FluidViewerInfoProvider(info = { i -> opened.document(i)?.let { FluidViewerInfo(it.file.info) } }) {
      FluidFileViewer(count = opened.count, content = opened::content, fileActions = { i -> opened.fileActions(i) },
        onDismissRequest = onDismiss)
    }
  }
}
