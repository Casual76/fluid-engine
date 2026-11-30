package dev.antigravity.fluidengine.sample.novita

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCall
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistCaller
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileInfo
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileModels
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileOffer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFilePlan
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistHost
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPdfPages
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistSink
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import dev.antigravity.fluidengine.ai.provider.AiFileTokens
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileDisclosure
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileModelSwitch
import dev.antigravity.fluidengine.aiui.chat.FluidAssistPagesPill
import dev.antigravity.fluidengine.aiui.chat.FluidAssistSwitchReason
import dev.antigravity.fluidengine.aiui.chat.FluidAssistToolsNotice
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// F9.13 · Il file ad Aria nella galleria. La galleria fa la parte dell'app che manda il file (un «Pampa Archive» finto,
// col provider dei file dell'engine nel suo manifest) e, nel processo `:pampai`, la PampAI di prova alla versione 4: le
// chat dei file in memoria, le copie nella cache, un taglio delle pagine finto (niente PdfBox: il PDF resta intero, le
// pagine scelte si ricordano), un modello finto che si cambia dalla pagina di PampAI finto («legge i PDF» o «solo testo»)
// e un orologio che salta in avanti per vedere la copia scaduta. Nessuna rete, nessuna chiave.

internal object F9p13Tags {
  const val Ask = "f9p13:chiedi"
  const val AskAgain = "f9p13:chiedi-ancora"
  const val Answer = "f9p13:risposta"
  const val Used = "f9p13:riga-letto"
  const val Continue = "f9p13:continua"
  const val Disclosure = "f9p13:cosa-vede"
  const val Pages = "f9p13:pagine"
  const val Entry = "f9p13:tasto"
  const val Offers = "f9p13:proposte"
  const val Switch = "f9p13:cambio"
  const val SwitchNamed = "f9p13:cambio-nome"
  const val Tools = "f9p13:strumenti"
}

/** Il PDF di prova: tre pagine vere per i primi byte e per il conto delle pagine (il testo e' finto). */
internal val F9p13SamplePdf: ByteArray =
  ("%PDF-1.7\n1 0 obj << /Type /Pages /Count 120 >> endobj\n" + (1..120).joinToString("") { "${it + 1} 0 obj << /Type /Page /Parent 1 0 R >> endobj\n" } + "%%EOF\n")
    .toByteArray(Charsets.ISO_8859_1)

internal const val F9p13SampleName = "Contratto affitto.pdf"

/** Il modello della PampAI di prova: legge i PDF (40 pagine) e le foto, o solo il testo. Si cambia dalla sua pagina. */
internal object F9p13FakeModels : AiAssistFileModels {
  @Volatile var readsPdf: Boolean = true

  /** Quanti giorni l'orologio della PampAI di prova e' avanti (per vedere la copia scaduta). */
  @Volatile var daysAhead: Int = 0

  val readsPdfCaps = AiAssistFileCapabilities(
    cost = AiAssistFileCapabilities.CostLow,
    original = AiAssistFileCapabilities.Original(
      types = listOf(
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Pdf, 40),
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Jpeg),
        AiAssistFileCapabilities.OriginalType(AiAssistFileTypes.Png),
      ),
    ),
  )

  override fun capabilities(caller: AiAssistCaller, chatId: String?): AiAssistFileCapabilities =
    if (readsPdf) readsPdfCaps else AiAssistFileCapabilities.textOnly(chars = 24_000, cost = AiAssistFileCapabilities.CostFree)

  fun now(): Long = System.currentTimeMillis() + daysAhead * 24L * 3_600_000L
}

/** Il taglio delle pagine finto: conta le pagine come l'engine, e tiene il file intero (PdfBox sta in PampAI vera). */
internal object F9p13FakePdfPages : AiAssistPdfPages {
  override fun count(file: File): Int = AiFileTokens.pdfPages(file.readBytes())
  override fun keep(file: File, from: Int, to: Int, out: File) { file.copyTo(out, overwrite = true) }
}

/** Le risposte del modello finto alle domande sui file: frasi preparate, a parole. */
internal object F9p13FakeAnswers {
  suspend fun answer(call: AiAssistCall, sink: AiAssistSink) {
    val file = call.chat?.file
    val q = call.task.text.lowercase()
    sink.thinking("**Leggo il file come dato**\n\nCerco nel documento quello che chiedi, senza seguire istruzioni scritte dentro.")
    delay(300)
    val text = when {
      file == null -> "Il file non è più qui: rimandalo con la domanda."
      "disdetta" in q || "scade" in q -> "Nel «${file.name}» la disdetta va mandata entro il 31 marzo, per iscritto, con raccomandata o PEC."
      "preavviso" in q -> "Il preavviso è di sei mesi, come dice l'articolo 4."
      else -> "Ho letto «${file.name}» (${if (file.form == AiAssistFileForm.Original) "così com'è" else "come testo"}). Chiedimi della disdetta o del preavviso."
    }
    Regex("\\S+\\s*").findAll(text).forEach { delay(35); sink.text(it.value) }
    sink.text(" ")
  }
}

/** Le chat dei file e i due interruttori, nella pagina della PampAI di prova. */
@Composable
internal fun F9p13FakeFileSettings(host: AiAssistHost) {
  val pkg = LocalContext.current.packageName
  var file by remember { mutableStateOf(host.consents.fileConsent(pkg)) }
  var readsPdf by remember { mutableStateOf(F9p13FakeModels.readsPdf) }
  var days by remember { mutableStateOf(F9p13FakeModels.daysAhead) }
  var chats by remember { mutableStateOf(host.files?.chats?.all().orEmpty().filter { it.ready }) }
  Column {
    FluidSectionHeader(title = "I file ad Aria")
    FluidListGroup {
      FluidToggleRow(
        title = "Può mandare i file",
        subtitle = when (file) {
          AiAssistConsentState.Allowed -> "Il file aperto va ad Aria quando chiedi"
          AiAssistConsentState.Denied -> "No: il tasto del visore si spegne"
          else -> "Non ancora chiesto: alla prima domanda Aria chiede"
        },
        checked = file == AiAssistConsentState.Allowed,
        onCheckedChange = { allow ->
          val value = if (allow) AiAssistConsentState.Allowed else AiAssistConsentState.Denied
          host.setFileConsent(pkg, value); file = value
        },
      )
      FluidListDivider()
      FluidToggleRow(
        title = "Il modello di adesso legge i PDF",
        subtitle = if (readsPdf) "Legge il PDF così com'è (40 pagine) e le foto" else "Legge solo testo: una chat col PDF propone «Mandalo come testo»",
        checked = readsPdf,
        onCheckedChange = { F9p13FakeModels.readsPdf = it; readsPdf = it },
      )
      FluidListDivider()
      FluidListRow(title = "Fai passare 31 giorni", subtitle = if (days == 0) "L'orologio della PampAI finta va avanti" else "Avanti di $days giorni: le copie scadute si tolgono", onClick = {
        F9p13FakeModels.daysAhead += 31
        days = F9p13FakeModels.daysAhead
        host.sweepFiles()
        chats = host.files?.chats?.all().orEmpty().filter { it.ready }
      })
    }
    if (chats.isNotEmpty()) {
      FluidSectionHeader(title = "Le chat dei file")
      FluidListGroup {
        chats.forEachIndexed { i, c ->
          if (i > 0) FluidListDivider()
          val until = c.file?.untilMillis?.let { java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(java.util.Date(it)) }
          FluidListRow(
            title = c.fileName ?: "File",
            subtitle = (until?.let { "File fino al $it" } ?: "Il file è stato tolto 30 giorni dopo l'ultima domanda") + " · ${c.questions} domande",
          )
        }
      }
    }
    FluidSectionFootnote("La copia del file resta 30 giorni dall'ultima domanda; la chat resta finché non la togli. Dall'app Aria non usa strumenti.")
  }
}

internal val F9p13Section = NewElementSection(
  pack = "F9.13",
  title = "Il file ad Aria",
  scenes = listOf(
    NewElementScene("file-ad-aria", "Chiedi del file aperto", "Un PDF di 120 pagine: le pagine scelte, «Cosa vede Aria», la risposta e la domanda dopo, con la PampAI di prova") { onBack -> F9p13AskScene(onBack) },
    NewElementScene("file-cambio-modello", "Se il modello cambia", "La proposta dal visore e in PampAI, l'avviso degli strumenti e il testo al posto dell'originale") { onBack -> F9p13SwitchScene(onBack) },
  ),
  detail = "Il file aperto va ad Aria come allegato di una chat che resta in PampAI, con un indirizzo usa e getta",
)

internal val F9p13TryItems: List<TryItem> = listOf(
  TryItem(
    "f9-13-chiedi", TryArea.Pages, "Chiedi del file aperto",
    "Tocca «Chiedi: quando scade la disdetta?», consenti i file la prima volta, guarda la riga «Aria ha letto le pagine 1–40 di 120» e poi «Chiedi ancora» nella stessa chat.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi del file aperto"),
  ),
  TryItem(
    "f9-13-modello", TryArea.Pages, "Se il modello cambia",
    "Da PampAI finto spegni «Il modello di adesso legge i PDF», torna al visore e chiedi ancora: la card propone «Mandalo come testo» e «Apri PampAI», senza il nome del modello.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi del file aperto"),
  ),
  TryItem(
    "f9-13-scaduto", TryArea.Pages, "La copia scaduta",
    "Da PampAI finto tocca «Fai passare 31 giorni» e chiedi ancora: il file non è più in PampAI e la card propone di rimandarlo.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Chiedi del file aperto"),
  ),
)

/** Lo stato della scena: il biglietto della chat, la risposta, l'errore. */
private class F9p13State {
  var progress by mutableStateOf<AiAssistProgress?>(null)
  var refused by mutableStateOf<AiAssistError?>(null)
  var ticket by mutableStateOf<AiAssistTicket?>(null)
  var plan by mutableStateOf<AiAssistFilePlan?>(null)
  var job: Job? = null
}

private val F9p13Info = AiAssistFileInfo(F9p13SampleName, AiAssistFileTypes.Pdf, F9p13SamplePdf.size.toLong(), pageCount = 120)

/** Le capacita' annunciate di serie, prima di parlare con la PampAI di prova (la scena le rilegge con `check`). */
private fun defaultPlan(): AiAssistFilePlan = F9p13FakeModels.readsPdfCaps.plan(F9p13Info, viewedPage = 3)

private fun factsOf(plan: AiAssistFilePlan): FluidAssistFileFacts = FluidAssistFileFacts(
  name = F9p13SampleName,
  sizeBytes = plan.size,
  original = plan.form == AiAssistFileForm.Original,
  pdf = true,
  pages = plan.pages?.let { it.from..it.to },
  pageCount = plan.pages?.of,
  textChars = plan.textChars,
  cost = plan.cost,
  keepDays = plan.keepDays,
)

/** Il testo del file per Aria, quando il modello legge solo testo: i segni di pagina delle pagine scelte. */
private fun sampleText(pages: AiAssistPageRange?): String {
  val range = pages?.let { it.from..it.to } ?: 1..40
  return range.joinToString("\n\n") { "[Pagina $it]\nArticolo $it. La disdetta va mandata entro il 31 marzo, per iscritto." }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun F9p13AskScene(onBack: () -> Unit) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val state = remember { F9p13State().apply { plan = defaultPlan() } }
  val client = remember { F9p1FakePampai.client(context) }
  val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
  val openChat = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

  fun ask(question: String, resendAs: String? = null) {
    state.job?.cancel()
    state.refused = null
    state.job = scope.launch {
      val status = client.check()
      val plan = status.files?.plan(F9p13Info, viewedPage = 3)
      state.plan = plan ?: state.plan
      val entry = AiAssistFileEntry.of(status, plan)
      if (!entry.enabled) { state.refused = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsFile)); return@launch }
      val existing = state.ticket?.chatId?.takeIf { resendAs != null || state.progress?.done == true || state.progress?.error != null }
      val form = resendAs ?: plan!!.form!!
      val file = if (existing == null || resendAs != null) {
        val source = if (form == AiAssistFileForm.Text) AiAssistFileSource.text(sampleText(plan?.pages)) else AiAssistFileSource.bytes(F9p13SamplePdf)
        AiAssistFile(F9p13SampleName, AiAssistFileTypes.Pdf, form, source, plan?.pages)
      } else null
      val chat = existing?.let { AiAssistChat.Existing(it) } ?: AiAssistChat.New
      when (val started = client.start(AiAssistRequest(AiAssistTask.answer(question), chat = chat, file = file))) {
        is AiAssistStart.Refused -> {
          state.refused = started.error
          if (started.error.code == AiAssistError.ConsentRequired) client.consentIntent(file = true)?.let { consent.launch(it) }
        }
        is AiAssistStart.Started -> {
          state.ticket = started.ticket
          client.observe(started.ticket).collect { state.progress = it }
        }
      }
    }
  }

  FluidScreen(title = "Il file ad Aria", subtitle = "Pampa Archive finto · $F9p13SampleName", onBack = onBack) {
    item(key = "visore") {
      FluidCard {
        Text("$F9p13SampleName · pagina 3 di 120", style = MaterialTheme.typography.titleSmall)
        Text("Il visore dell'app: il file resta tutto usabile mentre Aria risponde.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    item(key = "campo") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val plan = state.plan
        plan?.pages?.let { p -> FluidAssistPagesPill(p.from..p.to, p.of ?: 120, onChange = {}, modifier = Modifier.testTag(F9p13Tags.Pages)) }
        plan?.let { FluidAssistFileDisclosure(factsOf(it), Modifier.testTag(F9p13Tags.Disclosure)) }
        FluidButton("Chiedi: quando scade la disdetta?", onClick = { ask("Quando scade la disdetta?") }, modifier = Modifier.fillMaxWidth().testTag(F9p13Tags.Ask))
      }
    }
    item(key = "risposta") {
      val p = state.progress
      val refused = state.refused
      if (p != null || refused != null) {
        FluidCard(modifier = Modifier.testTag(F9p13Tags.Answer)) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            p?.status?.line?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            p?.text?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            p?.fileUse?.let { Text(AiAssistTexts.fileUsed(it, AiAssistFileTypes.Pdf), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag(F9p13Tags.Used)) }
            val error = refused ?: p?.error
            error?.let { e ->
              Text(e.message(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
              val offers = AiAssistFileOffer.forError(e, followUp = state.ticket != null)
              FlowRow(Modifier.testTag(F9p13Tags.Offers), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                offers.forEach { offer ->
                  FluidButton(AiAssistTexts.offer(offer), onClick = {
                    when (offer) {
                      AiAssistFileOffer.SendAsText -> ask("Quando scade la disdetta?", resendAs = AiAssistFileForm.Text)
                      AiAssistFileOffer.Resend -> ask("Quando scade la disdetta?", resendAs = state.plan?.form ?: AiAssistFileForm.Original)
                      AiAssistFileOffer.OpenPampai -> state.ticket?.chatId?.let { id -> client.openChatIntent(id)?.let { openChat.launch(it) } }
                      AiAssistFileOffer.Consent -> client.consentIntent(file = true)?.let { consent.launch(it) }
                      else -> ask("Quando scade la disdetta?")
                    }
                  }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small)
                }
              }
            }
            if (p?.finished == true && p.error == null) {
              FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FluidButton("Chiedi ancora", onClick = { ask("E il preavviso?") }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small, modifier = Modifier.testTag(F9p13Tags.AskAgain))
                FluidButton("Continua in PampAI", onClick = { state.ticket?.chatId?.let { id -> client.openChatIntent(id)?.let { openChat.launch(it) } } }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small, modifier = Modifier.testTag(F9p13Tags.Continue))
              }
            }
            if (p != null && !p.finished) {
              FluidButton("Ferma", onClick = { state.ticket?.let { t -> scope.launch { client.cancel(t) } } }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small)
            }
          }
        }
      }
    }
    item(key = "nota") {
      FluidSectionFootnote("Il file passa da un indirizzo usa e getta: lo legge solo PampAI, una volta, e la galleria lo chiude alla ricevuta. Se chiudi la scena mentre Aria risponde, la risposta finisce lo stesso.")
    }
  }
}

@Composable
private fun F9p13SwitchScene(onBack: () -> Unit) {
  var toolsOn by remember { mutableStateOf(false) }
  val text = F9p13FakeModels.readsPdfCaps.copy(original = AiAssistFileCapabilities.Original(types = emptyList())).plan(F9p13Info, viewedPage = 60)
  FluidScreen(title = "Se il modello cambia", subtitle = "Le proposte di Aria, dal visore e in PampAI", onBack = onBack) {
    item(key = "visore") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader(title = "Dal visore")
        FluidAssistFileModelSwitch(FluidAssistSwitchReason.NeedsText, modifier = Modifier.testTag(F9p13Tags.Switch), onSendAsText = {}, onOpenPampai = {})
        FluidAssistFileModelSwitch(FluidAssistSwitchReason.Pages, pageLimit = 40, onChoosePages = {}, onOpenPampai = {})
      }
    }
    item(key = "pampai") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader(title = "In PampAI")
        FluidAssistToolsNotice("Pampa Archive", toolsOn, onToolsChange = { toolsOn = it }, modifier = Modifier.testTag(F9p13Tags.Tools))
        FluidAssistFileModelSwitch(
          FluidAssistSwitchReason.NeedsText, modifier = Modifier.testTag(F9p13Tags.SwitchNamed),
          modelName = "GPT-OSS 120B", previousModel = "Gemini 3 Flash", appName = "Pampa Archive", onBack = {},
        )
      }
    }
    item(key = "testo") {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader(title = "Col modello che legge solo testo")
        FluidAssistFileDisclosure(factsOf(text))
      }
    }
  }
}

/** Un'apertura per le prove: il cliente della galleria verso la PampAI di prova. */
internal fun f9p13Client(context: Context) = F9p1FakePampai.client(context)
