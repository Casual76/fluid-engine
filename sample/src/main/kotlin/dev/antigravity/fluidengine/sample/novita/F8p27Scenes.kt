package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.sample.viewer.VisoriFiles
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.viewer.FluidFileThumbnailImage
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.rememberFluidFileThumbnail
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles

// F8.27 · Il visore in un foglio (l'idea di Alessio del 28 novembre 2026): gli allegati di un messaggio si aprono in un
// foglio che sale dal basso fino in cima, come Quick Look in Mail di iOS 26. In alto a sinistra la X, a destra il foglio
// di condivisione con «Apri nell'app predefinita»; «i», «•••» e gli strumenti in basso. La scena tiene anche la forma di
// prima, per confrontarle: «Sovrapposizione».

internal val F8p27Section = NewElementSection(
  pack = "F8.27",
  title = "Il visore in un foglio",
  scenes = listOf(
    NewElementScene(
      "visore-foglio", "Gli allegati in un foglio",
      "Mail, PampAI, ClasseViva · Un allegato si apre in un foglio che sale dal basso, con la X e condividi in cima, " +
        "come Quick Look; si chiude tirandolo giù",
    ) { onBack -> F8p27AttachmentsScene(onBack) },
  ),
  detail = "Il modo di serie per aprire un file: il foglio. Le griglie restano con lo zoom dalla miniatura",
)

internal val F8p27TryItems = listOf(
  TryItem(
    "f8-27-foglio", TryArea.Pages, "Il visore in un foglio",
    "Tocca un allegato: il foglio sale dal basso e la pagina dietro si scurisce; di lato sfogli gli altri allegati, in " +
      "su apri le informazioni, in giù chiudi (anche col dito veloce il foglio continua a scendere), e con la foto " +
      "ingrandita il dito sposta la foto, non il foglio.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Gli allegati in un foglio"),
  ),
  TryItem(
    "f8-27-condividi", TryArea.Pages, "Condividi e l'app predefinita",
    "Nel foglio tocca il tasto in alto a destra: il foglio di condivisione nasce dal tasto, e in fondo alla lista " +
      "«Apri nell'app predefinita» apre il file nell'app che Android usa per quel tipo (o Android chiede quale).",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Gli allegati in un foglio"),
  ),
  TryItem(
    "f8-27-bordi", TryArea.Pages, "I tasti agli angoli del foglio",
    "Tieni premuta la X (o condividi, o un tasto della fila in basso) e trascina il dito verso l'angolo e fuori dallo " +
      "schermo: il vetro cresce e segue il dito, ma resta intero dentro il foglio, schiacciato contro il bordo.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Gli allegati in un foglio"),
  ),
)

/** I tag delle prove. */
internal object F8p27Tags {
  const val Scene = "f8p27:scena"
  const val Form = "f8p27:forma"
  const val Preparing = "f8p27:preparo"

  fun attachment(id: String): String = "f8p27:allegato:$id"
}

/** Gli allegati del messaggio di prova: una foto, il quaderno in PDF, un testo, un file che nessun modulo apre. */
internal object F8p27Files {
  val attachments = VisoriFiles.gallery.filter { it.id in setOf("lancio", "quaderno", "diario", "scena") }

  /** La cartella in cui si copiano, come fa un'app con gli allegati scaricati. */
  const val Scene = "f8p27"
}

private val FormLabels = listOf("Foglio", "Sovrapposizione")

@Composable
internal fun F8p27AttachmentsScene(onBack: () -> Unit, initialForm: FluidViewerPresentation = FluidViewerPresentation.Sheet) {
  val context = LocalContext.current
  val files by produceState<List<FluidViewerFile>?>(null, context) {
    value = VisoriFiles.prepare(context, F8p27Files.attachments, F8p27Files.Scene)
  }
  var form by rememberSaveable { mutableStateOf(initialForm.name) }
  var open by rememberSaveable { mutableStateOf<Int?>(null) }
  val list = files
  FluidScreen(
    title = "Allegati",
    subtitle = "F8.27 · il visore in un foglio",
    onBack = onBack,
    modifier = Modifier.testTag(F8p27Tags.Scene),
  ) {
    item(key = "forma") {
      Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        FluidSegmentedControl(
          options = FormLabels,
          selected = if (form == FluidViewerPresentation.Overlay.name) FormLabels[1] else FormLabels[0],
          onSelect = { form = if (it == FormLabels[1]) FluidViewerPresentation.Overlay.name else FluidViewerPresentation.Sheet.name },
          modifier = Modifier.fillMaxWidth().testTag(F8p27Tags.Form),
          label = { it },
        )
      }
    }
    item(key = "messaggio") {
      Column {
        FluidSectionHeader(title = "Da Marta · Il preventivo del trasloco")
        if (list == null) {
          Box(Modifier.fillMaxWidth().padding(24.dp).testTag(F8p27Tags.Preparing), contentAlignment = Alignment.Center) {
            FluidSpinner()
          }
        } else {
          FluidListGroup {
            F8p27Files.attachments.forEachIndexed { i, attachment ->
              if (i > 0) FluidListDivider()
              val file = list.getOrNull(i)
              FluidListRow(
                title = attachment.name,
                subtitle = attachment.credit,
                leading = { F8p27Thumbnail(file) },
                onClick = { open = i },
                modifier = Modifier.testTag(F8p27Tags.attachment(attachment.id)),
              )
            }
          }
        }
        FluidSectionFootnote(
          "Il foglio è il modo di serie: sale fino in cima, la pagina dietro si scurisce. La griglia delle foto e lo " +
            "sfoglia-file restano con lo zoom dalla miniatura.",
        )
      }
    }
  }
  val index = open
  if (list != null && index != null) {
    val opened = rememberFluidViewerFiles(list)
    FluidViewerInfoProvider(info = { i -> opened.document(i)?.let { FluidViewerInfo(it.file.info) } }) {
      FluidFileViewer(
        count = opened.count,
        initial = index,
        content = opened::content,
        fileActions = { i -> opened.fileActions(i) },
        // La sovrapposizione dentro una pagina della galleria: il suo indietro chiude il visore, non la scena.
        onBack = { open = null },
        onDismissRequest = { open = null },
        presentation = FluidViewerPresentation.valueOf(form),
      )
    }
  }
}

@Composable
private fun F8p27Thumbnail(file: FluidViewerFile?) {
  val px = with(LocalDensity.current) { 40.dp.roundToPx() }
  val thumbnail = rememberFluidFileThumbnail(file, px)
  Box(Modifier.size(40.dp).clip(ContinuousCornerShape(FluidRadius.Control)), contentAlignment = Alignment.Center) {
    if (thumbnail != null) FluidFileThumbnailImage(thumbnail, Modifier.fillMaxSize(), contentDescription = null)
  }
}
