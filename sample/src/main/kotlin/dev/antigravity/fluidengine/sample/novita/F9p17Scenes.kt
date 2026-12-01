package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNote
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaRequest
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.sample.viewer.VisoreFile
import dev.antigravity.fluidengine.sample.viewer.VisoreTipo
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// F9.17 · «Chiedi ad Aria» **dentro i visori** (le richieste E-15 ed E-17 di Pampa Archive, il gestore file che nasce
// sull'engine 4.0). La superficie di F9.16 sta nello slot `overlay` di `FluidFileViewer`: il suo vetro rifrange il file, il
// campo sta sopra la capsula degli strumenti e non salta quando le barre si nascondono, il tocco sul file la
// rimpicciolisce senza nascondere le barre, l'indietro la rimpicciolisce prima di chiudere lo strumento e il visore. La
// goccia sta in un tasto della barra del visore; con un file che Aria non può leggere (la cartella sicura), o senza
// PampAI, resta lì **spenta**, e al tocco mostra una riga e un'azione al posto del campo.

internal val F9p17Section = NewElementSection(
  pack = "F9.17",
  title = "Aria nei visori",
  scenes = listOf(
    NewElementScene(
      "aria-nel-visore", "Chiedi ad Aria su un file",
      "Pampa Archive · La goccia nella barra del visore, il campo sopra la capsula degli strumenti, una foto e un PDF; " +
        "e la goccia spenta, con la riga e l'azione, per la cartella sicura e quando PampAI manca",
    ) { onBack -> F9p17Scene(onBack) },
  ),
  detail = "La superficie di F9.16 nello slot del visore, nel foglio e a tutto schermo",
)

internal val F9p17TryItems = listOf(
  TryItem(
    "f9-17-visore", TryArea.Pages, "Aria sopra un file",
    "Apri la foto, tocca la goccia in alto e guarda il campo fermarsi sopra la fila dei tasti in basso, poi tocca la foto: " +
      "Aria rientra nella goccia e le barre restano, e solo il tocco dopo le nasconde.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi ad Aria su un file"),
  ),
  TryItem(
    "f9-17-indietro", TryArea.Pages, "L'indietro con Aria aperta",
    "Apri la foto, chiama Aria e fai il gesto indietro: la prima volta rientra Aria nella goccia e il foglio resta, la " +
      "seconda si chiude il foglio.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi ad Aria su un file"),
  ),
  TryItem(
    "f9-17-spenta", TryArea.Pages, "La goccia spenta",
    "Scegli «Manca» in cima alla pagina, apri un file e tocca la goccia: resta al suo posto attenuata, e in fondo " +
      "compare la riga «PampAI non c'è» col tasto «Installa PampAI», senza campo e senza tastiera.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi ad Aria su un file"),
  ),
  TryItem(
    "f9-17-sicura", TryArea.Pages, "Un file della cartella sicura",
    "Con «Pronta» apri «Foto riservata» e tocca la goccia: è spenta e dice che Aria non legge i file della cartella " +
      "sicura, senza nessuna azione da fare.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi ad Aria su un file"),
  ),
)

/** I tag delle prove. */
internal object F9p17Tags {
  const val Scene = "f9p17:scena"
  const val Form = "f9p17:forma"
  const val Pampai = "f9p17:pampai"
  const val Preparing = "f9p17:preparo"

  fun file(id: String): String = "f9p17:file:$id"
}

/** I file della scena: una foto, un PDF, e la stessa foto come se stesse nella cartella sicura (lì Aria non legge). */
internal object F9p17Files {
  const val SecureId = "riservato"

  /** La cartella in cui si copiano, come fa un'app coi file che apre. */
  const val Scene = "f9p17"

  private val photo = VisoriFiles.gallery.first { it.id == "lancio" }

  val files: List<VisoreFile> = listOf(
    photo,
    VisoriFiles.gallery.first { it.id == "quaderno" },
    photo.copy(id = SecureId, title = "Foto riservata", name = "Foto riservata.jpg",
      credit = "La stessa foto, come se stesse nella cartella sicura"),
  )
}

/** Che cosa la scena finge di sapere di PampAI: per vedere la goccia accesa e i modi in cui si spegne. */
internal enum class F9p17Pampai(val label: String) {
  Ready("Pronta"), Missing("Manca"), Old("Vecchia"), Away("Fuori casa")
}

/**
 * Il tasto «Chiedi ad Aria» per il file aperto, come lo darebbe `engine-ai-bridge` a un'app vera
 * (`AiAssistFileEntry.of(status, plan)`): qui a copione. «Non sei a casa» è una riga dell'app (il file sta sul NAS e la
 * rete di casa non c'è): la scrive lei, con la stessa forma.
 */
internal fun f9p17Entry(pampai: F9p17Pampai, secure: Boolean): AiAssistEntry = when {
  pampai == F9p17Pampai.Missing -> AiAssistEntry.of(AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotInstalled)))
  pampai == F9p17Pampai.Old -> AiAssistEntry.of(AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NeedsUpdate)))
  pampai == F9p17Pampai.Away -> AiAssistEntry(false, "Non sei a casa")
  // La cartella sicura: PampAI c'è, ma quel file non esce dall'app in nessuna forma (F9.13).
  secure -> AiAssistEntry(false, AiAssistError(AiAssistError.FileSensitive).message())
  else -> AiAssistEntry(enabled = true)
}

/**
 * **La ricetta per le app**: dal tasto di `engine-ai-bridge` alla goccia. Acceso: Aria si può chiamare (null). Spento: la
 * riga e l'azione che [AiAssistEntry] porta già, con le parole di Aria (PampAI è l'app, Aria l'assistente). [onAction]
 * riceve `AiAssistEntry.ActionInstall`, `ActionUpdate` o `ActionOpen`: l'app apre lo Store o PampAI.
 */
internal fun AiAssistEntry.toUnavailable(onAction: (String) -> Unit): FluidAskAriaUnavailable? {
  if (enabled) return null
  val action = action
  return FluidAskAriaUnavailable(
    note = note ?: "Aria non è disponibile",
    actionLabel = actionLabel,
    onAction = if (action == null) null else ({ onAction(action) }),
  )
}

/** L'ultima azione toccata nella riga della goccia spenta: la galleria non apre lo Store, lo dice in pagina. */
internal object F9p17Actions {
  var last by mutableStateOf<String?>(null)
}

/** Aria a copione su un file: pensa, legge il file, scrive. Una per file, fuori dalle pagine ([F9p17Aria]). */
@Stable
internal class F9p17Session(private val scope: CoroutineScope, private val file: VisoreFile) {
  var turn by mutableStateOf<FluidAskAriaTurn?>(null)
    private set
  private var job: Job? = null

  private val photo: Boolean get() = file.tipo == VisoreTipo.Foto

  val suggestions: List<String>
    get() = if (photo) listOf("Che cosa si vede nella foto?", "Scrivi una didascalia") else listOf("Riassumi il quaderno", "Quante pagine ha?")

  fun ask(request: FluidAskAriaRequest) {
    job?.cancel()
    job = scope.launch {
      var now = FluidAskAriaTurn(request.id, request.text, FluidAriaState.Thinking, status = "Sto pensando…")
      turn = now
      delay(ThinkMillis)
      now = now.copy(state = FluidAriaState.UsingTools, status = if (photo) "Guardo la foto…" else "Leggo il file…")
      turn = now
      delay(ReadMillis)
      val text = if (photo) F9p17PhotoAnswer else F9p17NotesAnswer
      var shown = ""
      Regex("\\S+\\s*").findAll(text).forEach { word ->
        delay(WordMillis)
        shown += word.value
        now = now.copy(state = FluidAriaState.Answering, status = "Scrivo la risposta…", answer = shown, workMillis = ThinkMillis + ReadMillis)
        turn = now
      }
      turn = now.copy(
        state = FluidAriaState.Done, status = null, answer = text,
        notes = listOf(FluidAskAriaNote(if (photo) "Aria ha guardato la foto «${file.name}»" else "Aria ha letto le 6 pagine di «${file.name}»", FluidAskAriaNoteKind.Info)),
      )
    }
  }

  /** «Ferma» e la X: la domanda si dimentica e resta il campo. */
  fun stop() {
    job?.cancel()
    turn = null
  }

  companion object {
    const val ThinkMillis = 1_400L
    const val ReadMillis = 1_800L
    const val WordMillis = 45L
  }
}

internal const val F9p17PhotoAnswer = "È la foto di un lancio: un razzo sulla rampa, con le torri attorno.\n\n" +
  "Una didascalia breve potrebbe essere «Pronti al lancio»."

internal const val F9p17NotesAnswer = "Il quaderno ha sei pagine: quattro in verticale e due in orizzontale.\n\n" +
  "Sono appunti presi sul campo, una pagina per uscita."

/** Dove stanno le domande della scena: fuori dalle pagine, una sessione per file (in un'app: il ViewModel del visore). */
internal object F9p17Aria {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val sessions = HashMap<String, F9p17Session>()

  fun session(file: VisoreFile): F9p17Session = sessions.getOrPut(file.id) { F9p17Session(scope, file) }

  /** Una visita nuova alla scena comincia senza domande (e così ogni prova). */
  fun reset() {
    sessions.values.forEach { it.stop() }
    F9p17Actions.last = null
  }
}

private val FormLabels = listOf("Foglio", "Tutto schermo")

@Composable
internal fun F9p17Scene(
  onBack: () -> Unit,
  initialForm: FluidViewerPresentation = FluidViewerPresentation.Sheet,
  initialPampai: F9p17Pampai = F9p17Pampai.Ready,
) {
  val context = LocalContext.current
  val files by produceState<List<FluidViewerFile>?>(null, context) {
    value = VisoriFiles.prepare(context, F9p17Files.files, F9p17Files.Scene)
  }
  var form by rememberSaveable { mutableStateOf(initialForm.name) }
  var pampai by rememberSaveable { mutableStateOf(initialPampai.name) }
  var open by rememberSaveable { mutableStateOf<Int?>(null) }
  // Una visita nuova comincia pulita; una pagina ricreata (una rotazione) ritrova le sue domande.
  var visited by rememberSaveable { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    if (!visited) {
      F9p17Aria.reset()
      visited = true
    }
  }
  val list = files
  FluidScreen(
    title = "Aria nei visori",
    subtitle = "F9.17 · aria-nel-visore · Pampa Archive",
    onBack = onBack,
    modifier = Modifier.testTag(F9p17Tags.Scene),
  ) {
    item(key = "pampai") {
      Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        FluidSegmentedControl(
          options = F9p17Pampai.entries.map { it.label },
          selected = F9p17Pampai.valueOf(pampai).label,
          onSelect = { label -> pampai = F9p17Pampai.entries.first { it.label == label }.name },
          modifier = Modifier.fillMaxWidth().testTag(F9p17Tags.Pampai),
          label = { it },
        )
        FluidSectionFootnote("PampAI, per prova. Con «Pronta» la goccia chiama Aria; con le altre resta al suo posto, spenta, e dice perché.")
      }
    }
    item(key = "forma") {
      Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        FluidSegmentedControl(
          options = FormLabels,
          selected = if (form == FluidViewerPresentation.Overlay.name) FormLabels[1] else FormLabels[0],
          onSelect = { form = if (it == FormLabels[1]) FluidViewerPresentation.Overlay.name else FluidViewerPresentation.Sheet.name },
          modifier = Modifier.fillMaxWidth().testTag(F9p17Tags.Form),
          label = { it },
        )
      }
    }
    item(key = "file") {
      Column {
        FluidSectionHeader(title = "I file")
        if (list == null) {
          Box(Modifier.fillMaxWidth().padding(24.dp).testTag(F9p17Tags.Preparing), contentAlignment = Alignment.Center) {
            FluidSpinner()
          }
        } else {
          FluidListGroup {
            F9p17Files.files.forEachIndexed { i, file ->
              if (i > 0) FluidListDivider()
              FluidListRow(
                title = file.name,
                subtitle = file.credit,
                leading = { F9p17Thumbnail(list.getOrNull(i)) },
                onClick = { open = i },
                modifier = Modifier.testTag(F9p17Tags.file(file.id)),
              )
            }
          }
        }
        FluidSectionFootnote(
          "Nel visore la goccia sta nella barra in alto. Aria qui è a copione. Il campo si ferma sopra la fila dei tasti in " +
            "basso; toccando il file Aria rientra nella goccia e le barre restano." +
            (F9p17Actions.last?.let { " L'ultima azione toccata: «$it»." } ?: ""),
        )
      }
    }
  }
  val index = open
  if (list != null && index != null) {
    val opened = rememberFluidViewerFiles(list)
    var page by rememberSaveable(index) { mutableIntStateOf(index) }
    val aria = rememberFluidAskAriaState()
    val current = F9p17Files.files.getOrNull(page)
    // Il tasto del file in vista: acceso, o spento con la sua riga. Cambia col file (la cartella sicura) e con PampAI.
    val unavailable = f9p17Entry(F9p17Pampai.valueOf(pampai), secure = current?.id == F9p17Files.SecureId).toUnavailable { action ->
      // Un'app qui apre lo Store o PampAI (`AiAssistClient.installIntent()`); la galleria lo dice in pagina.
      F9p17Actions.last = when (action) {
        AiAssistEntry.ActionInstall -> "Installa PampAI"
        AiAssistEntry.ActionUpdate -> "Aggiorna PampAI"
        else -> action
      }
      aria.onPageInteraction()
    }
    // La domanda è del file: sfogliando verso un altro file la superficie mostra la sua, o niente.
    val session = current?.let { F9p17Aria.session(it) }
    FluidViewerInfoProvider(info = { i -> opened.document(i)?.let { FluidViewerInfo(it.file.info) } }) {
      FluidFileViewer(
        count = opened.count,
        initial = index,
        content = opened::content,
        fileActions = { i -> opened.fileActions(i) },
        // Il posto della goccia: un tasto della barra del visore, con la Perla dentro. Il tocco è del tasto.
        toolbar = {
          item(F9p17Key, if (unavailable == null) "Chiedi ad Aria" else "Chiedi ad Aria: ${unavailable.note}", onClick = { aria.onHome() }) {
            FluidAskAriaHomeMark(aria, announce = false, unavailable = unavailable)
          }
        },
        onBack = { open = null },
        onPageChange = { page = it },
        onDismissRequest = { open = null },
        presentation = FluidViewerPresentation.valueOf(form),
        // Lo slot del visore: il fondale è il file, il fondo è la cima della capsula in basso.
        overlay = { glass ->
          FluidAskAria(
            state = aria,
            turn = session?.turn,
            backdrop = glass,
            onSend = { request -> session?.ask(request) },
            onStop = { session?.stop() },
            onClose = { session?.stop() },
            suggestions = session?.suggestions.orEmpty(),
            onCopy = {},
            onContinue = {},
          )
        },
      )
    }
  }
}

/** L'identità del tasto di Aria nella barra del visore. */
internal const val F9p17Key = "f9p17:aria"

@Composable
private fun F9p17Thumbnail(file: FluidViewerFile?) {
  val px = with(LocalDensity.current) { 40.dp.roundToPx() }
  val thumbnail = rememberFluidFileThumbnail(file, px)
  Box(Modifier.size(40.dp).clip(ContinuousCornerShape(FluidRadius.Control)), contentAlignment = Alignment.Center) {
    if (thumbnail != null) FluidFileThumbnailImage(thumbnail, Modifier.fillMaxSize(), contentDescription = null)
  }
}
