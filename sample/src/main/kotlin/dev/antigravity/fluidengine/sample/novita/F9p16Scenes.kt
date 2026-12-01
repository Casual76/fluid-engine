package dev.antigravity.fluidengine.sample.novita

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHome
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNote
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaRequest
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.fluidAskAriaPage
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileDisclosure
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileModelSwitch
import dev.antigravity.fluidengine.aiui.chat.FluidAssistPagesPill
import dev.antigravity.fluidengine.aiui.chat.FluidAssistSwitchReason
import dev.antigravity.fluidengine.aiui.overlay.FluidChipPill
import dev.antigravity.fluidengine.sample.GalleryPage
import dev.antigravity.fluidengine.sample.TryArea
import dev.antigravity.fluidengine.sample.TryItem
import dev.antigravity.fluidengine.sample.TryTarget
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// F9.16 · «Chiedi ad Aria», la superficie, nella galleria. Due scene: una pagina di un'app (i voti di ClasseViva finta) e
// un file aperto (il contratto di «Il file ad Aria»). Aria qui è a copione: pensa, usa uno strumento, scrive la risposta
// parola per parola e finisce; nessuna PampAI, nessuna rete. Serve a vedere la superficie in ogni stadio: la goccia al suo
// posto, il campo con la tastiera, la pillola con la frase, la goccia che si fonde col campo e la risposta che compare
// nello stesso vetro, il rimpicciolirsi.
//
// La scena è montata come lo sarà un'app (F9.16b): la risposta non sta nella pagina ma in un posto che le sopravvive
// (qui `F9p16Aria`, in un'app un ViewModel), ogni domanda porta l'identificatore del suo invio, e alla ricreazione la
// pagina la ricollega dicendo alla superficie che la sta recuperando.

internal object F9p16Tags {
  const val Sheet = "f9p16:cosa-vede"
  const val Page = "f9p16:pagina"
  const val PageToggle = "f9p16:manda-la-pagina"
  const val Preview = "f9p16:anteprima"
  const val SheetDone = "f9p16:fatto"
  const val Switch = "f9p16:cambio-modello"
  const val Pages = "f9p16:pagine"
  const val Sees = "f9p16:cosa-vede-capsula"
}

internal val F9p16Suggestions =
  listOf("Perché questo voto abbassa la media?", "Aggiungi la verifica di recupero al calendario", "Riassumi la pagina", "Fammi un piano di ripasso")
internal val F9p16FileSuggestions = listOf("Quando scade la disdetta?", "Quanto è il deposito?", "Riassumi il contratto")

/** La domanda che, nella scena del file, fa rispondere «il modello non legge questo file così com'è». */
internal val F9p16NeedsText: String = F9p16FileSuggestions[2]

/** La domanda che, nella scena della pagina, fa un'azione il cui esito resta incerto (la riga «da verificare»). */
internal val F9p16Uncertain: String = F9p16Suggestions[1]

internal const val F9p16Answer = "Perché il 5½ della verifica del 12 novembre vale per intero: è uno scritto con peso 100%.\n\n" +
  "Gli altri voti del quadrimestre facevano 7,1 di media. Un voto sotto la media, a peso pieno, la porta a 6,8: tre decimi in meno.\n\n" +
  "Con un 7 alla verifica di recupero di giovedì torneresti sopra il 7."

internal const val F9p16BlindAnswer = "Non vedo la pagina che hai davanti: dimmi il voto e il peso della verifica, oppure accendi " +
  "«La pagina Matematica» in «Cosa vede Aria» (il «+» del campo)."

internal const val F9p16CalendarAnswer = "Ho chiesto al calendario di segnare la verifica di recupero per giovedì 3 dicembre, alla seconda ora, " +
  "ma la conferma non mi è arrivata."

/**
 * La domanda che, nella scena della pagina, ha una risposta lunga che **la prima volta si interrompe a metà** (la
 * connessione cade): resta il testo parziale con l'avviso e «Riprova», che la finisce. Serve a guardare sul dispositivo
 * l'avviso fuori dallo scorrimento, l'annuncio e, da rimpicciolita, il cenno e la vibrazione dell'errore.
 */
internal val F9p16Interrupted: String = F9p16Suggestions[3]

/** L'avviso della risposta interrotta. */
internal const val F9p16InterruptedNotice = "Connessione interrotta"

internal const val F9p16PlanAnswer = "Ecco un piano per arrivare pronto alla verifica di recupero di giovedì 3 dicembre.\n\n" +
  "**Da oggi a domenica: le basi.** Riprendi la forma delle equazioni di secondo grado e la formula risolutiva: scrivila a memoria tre " +
  "volte, poi risolvi dieci equazioni complete senza guardare gli appunti. Controlla ogni risultato sostituendolo nell'equazione: è il " +
  "modo più rapido per accorgerti degli errori di segno.\n\n" +
  "**Lunedì: i casi particolari.** Le equazioni pure e le spurie si risolvono senza formula: fanne cinque per tipo e cronometrati. Poi " +
  "tre col discriminante negativo, per riconoscerle subito e non perdere tempo.\n\n" +
  "**Martedì: i problemi.** La nota del docente dice di ripassare proprio le equazioni di secondo grado: nei problemi contano " +
  "l'impostazione e la scelta dell'incognita. Fanne quattro dal libro, scrivendo ogni passaggio come lo vorresti leggere tu.\n\n" +
  "**Mercoledì: la prova generale.** Rifai la verifica del 12 novembre a libro chiuso, in un'ora. Correggila con calma e riscrivi solo " +
  "gli esercizi sbagliati. La sera ripassa la formula e vai a dormire presto.\n\n" +
  "**Giovedì, seconda ora.** Leggi tutto il compito prima di cominciare, parti dall'esercizio che ti sembra più facile e lascia cinque " +
  "minuti alla fine per ricontrollare i segni.\n\n" +
  "Con un 7 torneresti sopra il 7 di media: oggi sei a 6,8, e prima della verifica eri a 7,1. Se vuoi ti preparo dieci esercizi " +
  "graduati per ogni giorno, dal più semplice al più difficile, con le soluzioni in fondo."

internal const val F9p16FileAnswer ="La disdetta va mandata con raccomandata almeno sei mesi prima della scadenza (articolo 4, a pagina 3).\n\n" +
  "Il contratto scade il 31 agosto 2027: l'ultimo giorno utile è il 28 febbraio 2027."

/**
 * La pagina che Aria può vedere, **in un posto solo**: da qui vengono l'anteprima del foglio «Cosa vede Aria», il conto
 * dei caratteri e ciò che parte con la domanda. Se fossero tre cose scritte tre volte, prima o poi il foglio mostrerebbe
 * un testo e ne partirebbe un altro. In un'app che chiama PampAI questo è `AiAssistPage` del ponte (`preview()`,
 * `length`, e `AiAssistRequest(task, page = …)`), che ha già i suoi tetti.
 */
internal class F9p16PageContext(val title: String, val lines: List<String>) {
  /** Il testo che parte, come lo legge una persona. */
  fun preview(): String = (listOf(title) + lines).joinToString(" · ")

  /** Quanti caratteri passano in tutto. */
  val length: Int get() = title.length + lines.sumOf { it.length }

  companion object {
    /** Il tetto della pagina nel ponte (`AiAssistPage.MaxTotalChars`). */
    const val MaxChars = 2400
  }
}

internal val F9p16Page = F9p16PageContext(
  "Matematica",
  listOf(
    "Verifica del 12 novembre, equazioni di secondo grado: 5½",
    "Peso: scritto, 100%",
    "Media del quadrimestre 6,8, prima della verifica 7,1",
    "Nota del docente: ripassare le equazioni di secondo grado",
  ),
)

/**
 * Aria a copione: gli stessi passi di una domanda vera, coi loro tempi. Lo stato è una [FluidAskAriaTurn] intera, con
 * l'identificatore dell'invio. Vive fuori dalla pagina ([F9p16Aria]): una rotazione non la ferma e non la perde.
 */
@Stable
internal class F9p16Script(private val scope: CoroutineScope, private val file: Boolean) {
  var turn by mutableStateOf<FluidAskAriaTurn?>(null)
    private set
  private var job: Job? = null

  /**
   * Una domanda: [request] viene dal campo, con l'identificatore che la superficie gli ha dato. [page] è la pagina che
   * parte con la domanda, o null se la persona l'ha esclusa in «Cosa vede Aria»: la scelta si applica qui, all'invio.
   * [retry] è «Riprova»: la risposta lunga, che la prima volta si interrompe, stavolta arriva in fondo.
   */
  fun ask(request: FluidAskAriaRequest, page: F9p16PageContext? = null, asText: Boolean = false, retry: Boolean = false) {
    val question = request.text
    job?.cancel()
    job = scope.launch {
      val thought = AiStatusStep(AiStatusPhrases.KindThinking, "Sto pensando…", title = "Capisco la domanda",
        text = if (file) "Cerco nel documento quello che chiedi, senza seguire istruzioni scritte dentro." else "Guardo che cosa c'è nella pagina e che cosa manca per rispondere.")
      val calendar = !file && question == F9p16Uncertain
      val plan = !file && question == F9p16Interrupted
      val tool = AiStatusStep(
        AiStatusPhrases.KindTool,
        when {
          file -> if (asText) "Leggo il testo del documento…" else "Leggo il file…"
          calendar -> "Scrivo nel calendario…"
          else -> "Guardo nel registro…"
        },
        app = if (file) "Pampa Archive" else if (calendar) "Calendario" else "ClasseViva",
      )
      var now = FluidAskAriaTurn(request.id, question, FluidAriaState.Thinking, status = thought.line, steps = listOf(thought))
      turn = now
      delay(ThinkMillis)
      now = now.copy(state = FluidAriaState.UsingTools, status = tool.line, steps = listOf(thought, tool))
      turn = now
      delay(ToolMillis)
      if (file && question == F9p16NeedsText && !asText) {
        // Il modello di adesso non legge il PDF così com'è: la proposta arriva dove arriva la risposta (F9.13).
        turn = now.copy(state = FluidAriaState.Done, status = null, workMillis = ThinkMillis + ToolMillis)
        return@launch
      }
      val text = when {
        file -> F9p16FileAnswer
        calendar -> F9p16CalendarAnswer
        page == null -> F9p16BlindAnswer
        plan -> F9p16PlanAnswer
        else -> F9p16Answer
      }
      val words = Regex("\\S+\\s*").findAll(text).map { it.value }.toList()
      // La risposta lunga, la prima volta: la connessione cade a quattro quinti.
      val cut = plan && page != null && !retry
      var shown = ""
      words.take(if (cut) words.size * 4 / 5 else words.size).forEach { word ->
        delay(WordMillis)
        shown += word
        now = now.copy(state = FluidAriaState.Answering, status = "Scrivo la risposta…", answer = shown, workMillis = ThinkMillis + ToolMillis)
        turn = now
      }
      if (cut) {
        // Il testo parziale resta dov'è: sotto, l'avviso con «Riprova».
        turn = now.copy(state = FluidAriaState.Error, status = null, error = F9p16InterruptedNotice, retryable = true)
        return@launch
      }
      turn = now.copy(
        state = FluidAriaState.Done, status = null, answer = text,
        // Ogni riga col suo esito: la spunta solo per una cosa fatta.
        notes = when {
          file -> listOf(
            FluidAskAriaNote(if (asText) "Aria ha letto il testo delle pagine 1–40 di 120" else "Aria ha letto le pagine 1–40 di 120", FluidAskAriaNoteKind.Info),
            FluidAskAriaNote("Con un file gli strumenti restano spenti", FluidAskAriaNoteKind.Info),
          )
          calendar -> listOf(FluidAskAriaNote("Da verificare nel calendario: giovedì 3 dicembre, seconda ora", FluidAskAriaNoteKind.Uncertain))
          page == null -> listOf(FluidAskAriaNote("Aria non ha visto la pagina", FluidAskAriaNoteKind.Info))
          else -> listOf(FluidAskAriaNote("Aria ha letto la pagina «${page.title}» (${page.length} caratteri)", FluidAskAriaNoteKind.Info))
        },
      )
    }
  }

  /** «Riprova»: è un'altra domanda, con un identificatore suo. */
  fun again(question: String, page: F9p16PageContext?) = ask(FluidAskAriaRequest(UUID.randomUUID().toString(), question), page, retry = true)

  /** «Ferma» e la X: la domanda si dimentica e resta il campo. */
  fun stop() {
    job?.cancel()
    turn = null
  }

  companion object {
    const val ThinkMillis = 1_600L
    const val ToolMillis = 2_000L
    const val WordMillis = 45L
  }
}

/**
 * Dove stanno le risposte della galleria: **fuori dalle pagine**, per tutto il processo (in un'app: un ViewModel, o lo
 * strato che parla col ponte). È il riferimento stabile da cui una pagina ricreata ricollega la sua risposta.
 */
internal object F9p16Aria {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val scripts = HashMap<Boolean, F9p16Script>()

  fun script(file: Boolean): F9p16Script = scripts.getOrPut(file) { F9p16Script(scope, file) }

  /** Una visita nuova alla scena comincia senza domande (e così ogni prova). */
  fun reset(file: Boolean) = script(file).stop()
}

/**
 * La domanda che la scena mostra al posto del copione, se c'è: per le prove e per le catture, che vogliono uno stadio
 * fermo. Nella galleria è sempre null.
 */
internal object F9p16Stage {
  var forced by mutableStateOf<FluidAskAriaTurn?>(null)
  var force by mutableStateOf(false)
}

/** Quanto la scena finge di metterci a ricollegare la risposta dopo una ricreazione: un'app la rilegge da dove la tiene. */
internal const val F9p16RelinkMillis = 250L

@Composable
private fun F9p16Scene(onBack: () -> Unit, file: Boolean) {
  val aria = rememberFluidAskAriaState()
  val script = remember(file) { F9p16Aria.script(file) }
  // Una visita nuova comincia pulita; una pagina ricreata (una rotazione) ritrova la sua risposta.
  var visited by rememberSaveable { mutableStateOf(false) }
  // La ricreazione: la pagina sa che una risposta c'era e la sta ricollegando. Finché non l'ha, lo dice alla superficie
  // (`recovering`), che tiene lo stadio salvato invece di tornare a un campo vuoto.
  var relinking by remember { mutableStateOf(visited && script.turn != null) }
  LaunchedEffect(script) {
    if (!visited) {
      F9p16Aria.reset(file)
      visited = true
    }
    if (relinking) {
      delay(F9p16RelinkMillis)
      relinking = false
    }
  }
  val turn = if (F9p16Stage.force) F9p16Stage.forced else if (relinking || !visited) null else script.turn
  var withPage by rememberSaveable { mutableStateOf(true) }
  var sheet by remember { mutableStateOf(false) }
  val list = rememberLazyListState()
  // Scorrere la pagina non rimpicciolisce Aria (F9.16d, scelta di Alessio del 30/11 dal tablet): la chat resta aperta in
  // basso mentre si legge. Toccarla sì: lo fa `fluidAskAriaPage` sul contenuto. Fino a F9.16c qui lo scorrimento la
  // chiudeva.
  val density = LocalDensity.current
  // Che cosa parte con la domanda: la pagina, se la persona non l'ha esclusa. Si decide all'invio, da un posto solo.
  val page = if (!file && withPage) F9p16Page else null
  val needsText = file && turn != null && turn.question == F9p16NeedsText && turn.finished && turn.answer.isBlank()
  FluidScreen(
    title = if (file) "Contratto affitto.pdf" else "Matematica",
    subtitle = if (file) "F9.16 · chiedi-ad-aria-file · un file aperto" else "F9.16 · chiedi-ad-aria · ClasseViva finta",
    onBack = onBack,
    listState = list,
    // Il posto della goccia lo sceglie la pagina: qui in alto a destra, fra i suoi tasti.
    actions = { FluidAskAriaHome(aria) },
    // La pagina lascia in fondo il posto che la superficie occupa.
    extraBottomPadding = if (aria.isOpen) with(density) { aria.occupiedHeightPx.toDp() } else 0.dp,
    overlay = { glass ->
      FluidAskAria(
        state = aria,
        turn = turn,
        backdrop = glass,
        // Un invio, col suo identificatore: la domanda che ne nasce lo porta con sé.
        onSend = { request -> script.ask(request, page) },
        recovering = relinking || (!visited && !F9p16Stage.force),
        onStop = { script.stop() },
        onRetry = { turn?.question?.let { script.again(it, page) } },
        onClose = { script.stop() },
        suggestions = if (file) F9p16FileSuggestions else F9p16Suggestions,
        // Il «+»: nella galleria apre «Cosa vede Aria»; in un'app apre il suo menu degli allegati, con quella riga in fondo.
        onAdd = { sheet = true },
        onVoice = {},
        onCopy = {},
        onContinue = {},
        tray = if (!file) null else {
          {
            FluidAssistPagesPill(1..40, 120, onChange = {}, modifier = Modifier.testTag(F9p16Tags.Pages))
            FluidChipPill("Cosa vede Aria", glass, onClick = { sheet = true }, modifier = Modifier.testTag(F9p16Tags.Sees))
          }
        },
        details = if (!needsText) null else {
          {
            FluidAssistFileModelSwitch(
              FluidAssistSwitchReason.NeedsText,
              modifier = Modifier.testTag(F9p16Tags.Switch),
              onSendAsText = { script.ask(FluidAskAriaRequest(UUID.randomUUID().toString(), F9p16NeedsText), asText = true) },
              onOpenPampai = {},
            )
          }
        },
      )
    },
  ) {
    if (file) {
      item(key = "pagina") {
        Column(Modifier.fluidAskAriaPage(aria).testTag(F9p16Tags.Page)) {
          FluidListGroup {
            FluidListRow(title = "Art. 3 · Durata", subtitle = "Quattro anni, dal 1° settembre 2023 al 31 agosto 2027; si rinnova se nessuno dà disdetta")
            FluidListDivider()
            FluidListRow(title = "Art. 4 · Disdetta", subtitle = "Con raccomandata, almeno sei mesi prima della scadenza")
            FluidListDivider()
            FluidListRow(title = "Art. 5 · Canone", subtitle = "8.400 euro l'anno, in dodici rate da 700")
            FluidListDivider()
            FluidListRow(title = "Art. 6 · Deposito", subtitle = "Due mensilità, restituite alla riconsegna")
          }
          FluidSectionFootnote("Pagina 3 di 120. Il visore dell'app: il file resta tutto usabile mentre Aria risponde.")
        }
      }
    } else {
      item(key = "voti") {
        Column(Modifier.fluidAskAriaPage(aria).testTag(F9p16Tags.Page)) {
          FluidListGroup {
            FluidListRow(title = "Verifica del 12 novembre", subtitle = "Equazioni di secondo grado", meta = "5½")
            FluidListDivider()
            FluidListRow(title = "Peso", subtitle = "Scritto", meta = "100%")
            FluidListDivider()
            FluidListRow(title = "Media del quadrimestre", subtitle = "Prima della verifica 7,1", meta = "6,8")
            FluidListDivider()
            FluidListRow(title = "Nota del docente", subtitle = "Ripassare le equazioni di secondo grado")
          }
        }
      }
      item(key = "altri") {
        Column(Modifier.fluidAskAriaPage(aria)) {
          FluidSectionHeader(title = "Gli altri voti")
          FluidListGroup {
            FluidListRow(title = "Interrogazione", subtitle = "28 ottobre · le disequazioni", meta = "7½")
            FluidListDivider()
            FluidListRow(title = "Verifica", subtitle = "14 ottobre · i sistemi lineari", meta = "7")
            FluidListDivider()
            FluidListRow(title = "Compito a casa", subtitle = "30 settembre", meta = "7")
            FluidListDivider()
            FluidListRow(title = "Verifica", subtitle = "16 settembre · il ripasso", meta = "7")
          }
        }
      }
      item(key = "arrivo") {
        Column(Modifier.fluidAskAriaPage(aria)) {
          FluidSectionHeader(title = "In arrivo")
          FluidListGroup {
            FluidListRow(title = "Verifica di recupero", subtitle = "Giovedì 3 dicembre, seconda ora")
            FluidListDivider()
            FluidListRow(title = "Interrogazione", subtitle = "Lunedì 14 dicembre")
          }
          FluidSectionFootnote("Tocca la goccia in alto a destra. Aria qui è a copione: pensa, guarda nel registro, scrive la risposta. Tocca la pagina mentre lavora: si rimpicciolisce e resta solo il logo; scorrerla no, la chat resta aperta in basso. Tocca il logo di Aria sopra il campo per una chat nuova. «Fammi un piano di ripasso» è una risposta lunga che la prima volta si interrompe apposta: sotto resta «Riprova».")
        }
      }
    }
  }

  // «Cosa vede Aria»: un foglio dal basso, uguale in ogni app. Con un file i fatti di F9.13; in una pagina l'interruttore
  // che ha preso il posto della capsula «Questa pagina», e sotto **il testo che parte**, da controllare prima di mandarlo.
  FluidGlassSheet(visible = sheet, onDismissRequest = { sheet = false }, detents = setOf(FluidSheetDetent.Medium), paneTitle = "Cosa vede Aria") {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp).testTag(F9p16Tags.Sheet), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("Cosa vede Aria", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
      if (file) {
        FluidAssistFileDisclosure(FluidAssistFileFacts("Contratto affitto.pdf", 2_516_582, original = true, pdf = true, pages = 1..40, pageCount = 120, cost = "low", keepDays = 30))
      } else {
        FluidListGroup {
          FluidToggleRow(
            title = "La pagina «${F9p16Page.title}»",
            checked = withPage,
            onCheckedChange = { withPage = it },
            // Il conto viene dallo stesso testo dell'anteprima e dell'invio.
            subtitle = "${F9p16Page.length} caratteri su ${"%,d".format(java.util.Locale.ITALY, F9p16PageContext.MaxChars)}: passa solo con la domanda",
            modifier = Modifier.testTag(F9p16Tags.PageToggle),
          )
        }
        // L'anteprima: quello che parte, parola per parola. Spenta la pagina, lo dice.
        val outline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
        Text(
          if (withPage) F9p16Page.preview() else "La pagina non parte: Aria riceve solo la domanda.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.fillMaxWidth().border(1.dp, outline, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(F9p16Tags.Preview),
        )
        FluidSectionFootnote("Aria non vede il resto dell'app. Le chiavi e i modelli restano in PampAI.")
      }
      FluidButton("Fatto", onClick = { sheet = false }, style = FluidButtonStyle.Tinted, fillWidth = true, modifier = Modifier.testTag(F9p16Tags.SheetDone))
    }
  }
}

internal val F9p16Section = NewElementSection(
  pack = "F9.16",
  title = "Chiedi ad Aria",
  scenes = listOf(
    NewElementScene("chiedi-ad-aria", "La superficie", "La goccia al suo posto, il campo sopra la tastiera, la pillola con la frase, la goccia che si fonde col campo, la risposta nello stesso vetro, il rimpicciolirsi") { onBack -> F9p16Scene(onBack, file = false) },
    NewElementScene("chiedi-ad-aria-file", "Con un file aperto", "Le pagine e «Cosa vede Aria» nel vassoio del campo, e la proposta se il modello non legge il file") { onBack -> F9p16Scene(onBack, file = true) },
  ),
  detail = "Il modo di chiamare Aria da qualunque pagina e visore: un componente solo, una Perla sola",
)

internal val F9p16TryItems: List<TryItem> = listOf(
  TryItem(
    "f9-16-superficie", TryArea.Pages, "Chiedi ad Aria",
    "Tocca la goccia in alto a destra, scorri i suggerimenti fin dietro la goccia, scrivi una lettera e guarda sparire i suggerimenti, manda e tocca la pagina mentre Aria lavora, poi tocca di nuovo la goccia e tocca il logo di Aria per cominciare una chat nuova.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La superficie"),
  ),
  TryItem(
    "f9-16-fusione", TryArea.Pages, "La goccia che si fonde col campo",
    "Fai una domanda e guarda la goccia quando Aria comincia a scrivere: deve entrare nel campo come una goccia di vetro, senza essere tagliata, mentre il campo cresce con la risposta.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La superficie"),
  ),
  TryItem(
    "f9-16-interrotta", TryArea.Pages, "La risposta che si interrompe",
    "Chiedi «Fammi un piano di ripasso» e aspetta che la connessione cada a metà: l'avviso e «Riprova» devono restare in vista sotto il testo senza scorrere, poi rifallo toccando la pagina mentre Aria scrive e la goccia deve fare un cenno rosso con la vibrazione dell'errore.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › La superficie"),
  ),
  TryItem(
    "f9-16-file", TryArea.Pages, "Chiedi ad Aria con un file",
    "Tocca la goccia, apri «Cosa vede Aria» dal campo, chiedi «Riassumi il contratto» e scegli «Mandalo come testo» nella proposta.",
    TryTarget.Page(GalleryPage.NewElements, "Elementi nuovi › Con un file aperto"),
  ),
)
