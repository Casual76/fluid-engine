package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidGlassAppearance
import java.util.PriorityQueue
import java.util.UUID
import kotlin.math.ceil

// «Chiedi ad Aria», la superficie (F9.16): lo stato e le regole, senza interfaccia. Il progetto e le scelte di Alessio
// del 29 novembre 2026 sono in `artifacts/liquid-glass/sessioni/aria-identita/superficie.md`; F9.16b sono le correzioni
// della review dedicata (un identificatore per invio, l'attesa dell'app, il recupero dopo una ricreazione).

/**
 * Dove si trova la superficie «Chiedi ad Aria».
 *
 * - [Closed]: di Aria c'è solo la goccia, nel posto scelto dalla pagina ([FluidAskAriaHome]); mostra lo stato col solo
 *   logo, senza scritte.
 * - [Field]: il campo in fondo, con la goccia subito sopra e, a campo vuoto e prima della prima domanda, i suggerimenti.
 * - [Working]: Aria pensa o usa strumenti; restano il campo e la goccia in una pillola con la frase di stato.
 * - [Brief]: la risposta in due righe, nello stesso vetro del campo.
 * - [Open]: la risposta intera (o i passaggi svolti, mentre lavora) nello stesso vetro del campo.
 */
enum class FluidAskAriaStage { Closed, Field, Working, Brief, Open }

/**
 * Che cosa dice una riga piccola sotto la risposta. **L'esito si dice sempre**: una spunta su un'azione che non è certa
 * la farebbe credere conclusa (review di Aria, 30/11/2026).
 *
 * - [Done]: una cosa fatta («Aggiunto al calendario»): la spunta.
 * - [Info]: un'informazione («Aria ha letto le pagine 1–40 di 120»).
 * - [Uncertain]: un'azione di cui non si sa l'effetto (la risposta si è persa): da verificare nell'app, mai da ripetere.
 * - [Failed]: un'azione non riuscita.
 */
enum class FluidAskAriaNoteKind { Done, Info, Uncertain, Failed }

/** Una riga piccola sotto la risposta, col suo esito: una ricevuta, «Aria ha letto le pagine 1–40 di 120». */
@Immutable
data class FluidAskAriaNote(val text: String, val kind: FluidAskAriaNoteKind)

/**
 * Un invio dal campo (o da un suggerimento): il testo e **l'identificatore che la superficie gli dà**. L'app manda la
 * domanda e, da lì, passa alla superficie una [FluidAskAriaTurn] con lo stesso [id]: è così che la superficie sa quale
 * domanda sta guardando, anche se ne parte un'altra mentre la prima scrive, o se la stessa viene rimandata.
 */
@Immutable
data class FluidAskAriaRequest(val id: String, val text: String)

/**
 * Una domanda ad Aria e quello che se ne sa adesso, **intera e immutabile**. In una conversazione l'ultimo turno
 * guida la Perla e le azioni, quelli precedenti restano leggibili nel vetro.
 * Non conosce né il ponte né l'orchestratore: l'app la riempie da `AiAssistProgress` (le app che chiamano PampAI) o
 * dallo stato del suo assistente; [fluidAskAriaState] dà lo stato della Perla dai quattro fatti che servono.
 *
 * @property id l'identificatore dell'invio: quello di [FluidAskAriaRequest] per una domanda partita dal campo, uno
 *   dell'app per una domanda che l'app fa partire da sé. Due domande diverse non hanno mai lo stesso; gli aggiornamenti
 *   della stessa domanda lo tengono.
 * @property question la domanda, così come si legge in testa alla risposta.
 * @property state che cosa sta facendo Aria: è quello che mostra la Perla.
 * @property status la frase di stato («Guardo nel registro…»), accanto alla goccia mentre lavora. Si vede solo in chat.
 * @property answer il testo arrivato finora (Markdown). Mentre [state] è `Answering` compare carattere per carattere.
 * @property steps la sequenza di cosa ha fatto (ragionamenti e strumenti): «Ci ho lavorato 6 s», e i passaggi svolti
 *   che si aprono toccando la pillola mentre lavora.
 * @property workMillis quanto ha lavorato prima di rispondere; null finché non si sa.
 * @property notes le righe piccole sotto la risposta, ognuna col suo esito.
 * @property error cosa è andato storto, a parole; null se niente.
 * @property retryable se offrire «Riprova».
 */
@Immutable
data class FluidAskAriaTurn(
  val id: String,
  val question: String,
  val state: FluidAriaState,
  val status: String? = null,
  val answer: String = "",
  val steps: List<AiStatusStep> = emptyList(),
  val workMillis: Long? = null,
  val notes: List<FluidAskAriaNote> = emptyList(),
  val error: String? = null,
  val retryable: Boolean = false,
  /** Il turno sta aspettando di partire. La coda e il passaggio al turno successivo sono dell'app. */
  val queued: Boolean = false,
) {
  // Conserviamo anche le due firme con maschera dei valori di serie. La data class continua
  // a generare i dieci componentN di prima con gli stessi tipi e nello stesso ordine.
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    id: String, question: String, state: FluidAriaState, status: String? = null, answer: String = "",
    steps: List<AiStatusStep> = emptyList(), workMillis: Long? = null, notes: List<FluidAskAriaNote> = emptyList(),
    error: String? = null, retryable: Boolean = false,
  ) : this(id, question, state, status, answer, steps, workMillis, notes, error, retryable, queued = false)

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    id: String = this.id, question: String = this.question, state: FluidAriaState = this.state,
    status: String? = this.status, answer: String = this.answer, steps: List<AiStatusStep> = this.steps,
    workMillis: Long? = this.workMillis, notes: List<FluidAskAriaNote> = this.notes,
    error: String? = this.error, retryable: Boolean = this.retryable,
  ): FluidAskAriaTurn = FluidAskAriaTurn(id, question, state, status, answer, steps, workMillis, notes, error, retryable, queued)

  /** La domanda è finita, bene o male. */
  val finished: Boolean get() = !queued && (state == FluidAriaState.Done || state == FluidAriaState.Error)

  /** La domanda è in coda o Aria ci sta lavorando (ascolta, pensa, usa strumenti, scrive). */
  val working: Boolean get() = queued || !finished && state != FluidAriaState.Idle

  /** La risposta sta arrivando: da qui si vede subito, col testo che compare (scelta di Alessio del 29/11/2026). */
  val writing: Boolean get() = !queued && state == FluidAriaState.Answering

  /** C'è qualcosa da leggere: del testo, o un errore. */
  val readable: Boolean get() = answer.isNotBlank() || finished
}

/**
 * Lo stato della Perla dai fatti di una domanda. Pura. [failed] vince su tutto; poi la fine; poi il testo che arriva
 * ([hasText]); altrimenti pensa ([thinking]) o usa uno strumento.
 */
fun fluidAskAriaState(finished: Boolean, failed: Boolean, hasText: Boolean, thinking: Boolean): FluidAriaState = when {
  failed -> FluidAriaState.Error
  finished -> FluidAriaState.Done
  hasText -> FluidAriaState.Answering
  thinking -> FluidAriaState.Thinking
  else -> FluidAriaState.UsingTools
}

/**
 * Le parole della superficie. [mark] sono le frasi di stato della Perla.
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano su un telefono (o un'app) in italiano, inglese in tutti
 * gli altri casi ([of]). `FluidAskAriaStrings()` resta l'italiano, [english] l'inglese (con [mark] in inglese).
 */
@Immutable
data class FluidAskAriaStrings(
  val ask: String = "Chiedi ad Aria",
  val placeholder: String = "Chiedi ad Aria…",
  val placeholderAgain: String = "Chiedi ancora…",
  val add: String = "Aggiungi",
  val send: String = "Invia",
  val stop: String = "Ferma",
  val voice: String = "Parla",
  val stopListening: String = "Ho finito",
  val suggestions: String = "Suggerimenti",
  val openAnswer: String = "Apri la risposta",
  val reduce: String = "Riduci a due righe",
  val close: String = "Chiudi Aria",
  val answerPane: String = "Risposta di Aria",
  val ready: String = "Risposta pronta",
  val retry: String = "Riprova",
  val copy: String = "Copia",
  val continueInPampai: String = "Continua in PampAI",
  val showSteps: String = "Mostra i passaggi",
  val sendHome: String = "Rimanda Aria al suo posto",
  val mark: FluidAriaStrings = FluidAriaStrings(),
  /** F9.17 · Che cosa fa il tocco sulla goccia spenta ([FluidAskAriaUnavailable]), per TalkBack. */
  val showWhy: String = "Mostra perché",
  val hideWhy: String = "Nascondi il motivo",
  /** F9.16d · Che cosa fa il tocco sul logo di Aria sopra il campo o in testa alla risposta, per TalkBack. */
  val newChat: String = "Nuova chat",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidAskAriaStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidAskAriaStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidAskAriaStrings = ByLanguage.of(language)

    fun english(): FluidAskAriaStrings = FluidAskAriaStrings(
      ask = "Ask Aria",
      placeholder = "Ask Aria…",
      placeholderAgain = "Ask again…",
      add = "Add",
      send = "Send",
      stop = "Stop",
      voice = "Speak",
      stopListening = "Done speaking",
      suggestions = "Suggestions",
      openAnswer = "Open the answer",
      reduce = "Shrink to two lines",
      close = "Close Aria",
      answerPane = "Aria's answer",
      ready = "Answer ready",
      retry = "Try again",
      copy = "Copy",
      continueInPampai = "Continue in PampAI",
      showSteps = "Show the steps",
      sendHome = "Send Aria back to its place",
      mark = FluidAriaStrings.english(),
      showWhy = "Show why",
      hideWhy = "Hide the reason",
      newChat = "New chat",
    )
  }
}

/**
 * Aria qui non si può chiamare, e perché (F9.17, la richiesta E-17 di Pampa Archive): **una riga** e, se c'è qualcosa da
 * fare, **un'azione**. Si dà al posto della goccia ([FluidAskAriaHome], [FluidAskAriaHomeMark]): la goccia resta al suo
 * posto, **spenta e non nascosta** (la scelta di Alessio del 26/11/2026 per il tasto di F9.1b); un tocco non apre il
 * campo, mostra la riga e l'azione dove sarebbe comparso il campo, e un altro tocco le toglie.
 *
 * Le parole le dà l'app. Di solito vengono da `AiAssistEntry` di `engine-ai-bridge` (`note` e `actionLabel`: «PampAI
 * non c'è» e «Installa PampAI», «PampAI va aggiornata» e «Aggiorna PampAI», «Aria non legge i file della cartella
 * sicura»), oppure sono sue («Non sei a casa»). La regola delle parole è quella di Aria: **PampAI è l'app, Aria
 * l'assistente** («Installa PampAI», mai «Installa Aria»).
 *
 * Finché c'è, dalla superficie non parte niente: il campo non si apre e nessun invio arriva all'app.
 *
 * @param note la riga che dice perché.
 * @param actionLabel il tasto accanto alla riga; null: nessuna azione (non c'è niente che la persona possa fare qui).
 * @param onAction che cosa fa il tasto: apre lo Store, apre PampAI.
 */
@Stable
class FluidAskAriaUnavailable(
  val note: String,
  val actionLabel: String? = null,
  val onAction: (() -> Unit)? = null,
)

/**
 * Chi scrive la bozza della superficie (F8.68, la richiesta K-07.2 della Fluid Keyboard).
 *
 * - [Field]: il campo di serie. Lo scrive la tastiera del telefono: la superficie chiede il fuoco e la tastiera quando
 *   serve ([FluidAskAriaState.keyboard]), e l'Invio della tastiera manda la domanda.
 * - [External]: **il campo esterno**. La bozza la scrive chi ospita la superficie, coi suoi tasti, in
 *   [FluidAskAriaState.draft], e la manda con [FluidAskAriaState.submit] (il suo Invio). La superficie non chiede mai il
 *   fuoco né una tastiera, [FluidAskAriaState.keyboard] resta falso, e il cursore lo disegna lei, dove dice chi ospita. È
 *   il caso di una tastiera che ospita «Chiedi ad Aria» nella sua finestra (un `InputMethodService`): lì un campo vero
 *   non riceve nessuna tastiera, e non avrebbe mai un cursore.
 */
@Stable
sealed interface FluidAskAriaInput {
  /** Il campo di serie, scritto dalla tastiera del telefono. */
  object Field : FluidAskAriaInput

  /**
   * Il campo esterno: la bozza la scrive chi ospita.
   *
   * @param selection dove sta il cursore di chi ospita nella bozza (`TextRange(n)`), o la parte selezionata
   *   (`TextRange(da, a)`), in caratteri di [FluidAskAriaState.draft]. Null: il cursore in fondo alla bozza. Oltre la
   *   bozza si ferma al suo bordo.
   * @param active vero mentre i tasti di chi ospita scrivono qui: solo allora si vedono il cursore (che lampeggia, ed è
   *   fermo con «Riduci movimento») o la selezione.
   * @param onPlaceCursor un tocco nel campo: il carattere più vicino al dito, perché chi ospita ci sposti il suo cursore.
   *   Null: il tocco nel campo non fa niente.
   */
  class External(
    val selection: TextRange? = null,
    val active: Boolean = true,
    val onPlaceCursor: ((Int) -> Unit)? = null,
  ) : FluidAskAriaInput
}

/** Le misure della superficie: quelle del campo di F8.34 e del progetto. */
object FluidAskAriaDefaults {
  /** Il campo a una riga: una capsula alta 52 dp, come il campo della barra (F8.34). */
  val FieldHeight: Dp = 52.dp

  /** Il raggio del campo, anche quando cresce: metà della riga, come in F8.34. */
  val FieldRadius: Dp = 26.dp

  /** I tasti tondi del campo («+», microfono, Invia, Ferma) e della testata: bersaglio tattile da 48 dp (R40 · E-214) a 2 dp dal bordo, col centro a 26 dp. */
  val ActionSize: Dp = 48.dp
  val ActionInset: Dp = 2.dp

  /** Il margine del campo dai lati dello schermo. */
  val SideMargin: Dp = 16.dp

  /** Lo spazio fra il campo e la più alta fra la tastiera e la barra di sistema: 8 dp, sempre. */
  val KeyboardGap: Dp = 8.dp

  /**
   * Il gesto «trascina in giù»: quanta strada deve fare la superficie sotto il suo posto perché, lasciata, si
   * rimpicciolisca nella goccia. Poco più dell'altezza del campo a una riga: un trascinamento voluto, non uno sfioro.
   */
  val PullTravel: Dp = 64.dp

  /** O quanto in fretta, in dp al secondo: un colpo verso il basso la rimpicciolisce comunque (la soglia dei fogli). */
  val PullVelocity: Dp = 900.dp

  /** La superficie non si allarga oltre questa misura (tablet, orizzontale) e sta al centro. */
  val MaxWidth: Dp = 520.dp

  /** La goccia sopra il campo: un tondo da 40 dp in un bersaglio da 48, a 6 dp dal campo, sull'asse del «+». */
  val PillHeight: Dp = 40.dp
  val PillTarget: Dp = 48.dp
  val PillGap: Dp = 6.dp

  /** La Perla nella pillola e in testa alla risposta. */
  val MarkSize: Dp = 24.dp

  /** Il tasto tondo di [FluidAskAriaHome]. */
  val HomeSize: Dp = 44.dp

  /** La risposta aperta è alta al più questa parte dello schermo, poi scorre dentro (col testo grande: tutto il posto). */
  const val OpenMaxFraction: Float = 0.6f

  /** Sotto questa altezza non c'è posto per la risposta (orizzontale con la tastiera): resta la goccia. */
  val TrayMinRoom: Dp = 72.dp

  /**
   * F8.68 · I margini di sistema di serie della superficie: la barra di stato, la barra di sistema e la tastiera. La
   * superficie sta fra la barra di stato e la più alta fra la tastiera e la barra di sistema (K-07.3: dentro una tastiera,
   * che ha la barra di sistema sotto i suoi tasti, si passa `WindowInsets(0)`).
   */
  val windowInsets: WindowInsets
    @Composable get() = WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.ime)
}

/** I tag delle prove: gli stessi nell'engine e nelle app. */
object FluidAskAriaTags {
  const val Home: String = "ask-aria-home"
  const val Mark: String = "ask-aria-mark"
  const val Dock: String = "ask-aria-dock"
  const val Field: String = "ask-aria-field"
  const val Glass: String = "ask-aria-glass"
  const val Add: String = "ask-aria-add"
  const val Send: String = "ask-aria-send"
  const val Stop: String = "ask-aria-stop"
  const val Voice: String = "ask-aria-voice"
  const val Pill: String = "ask-aria-pill"
  const val Status: String = "ask-aria-status"
  const val Retry: String = "ask-aria-retry"
  const val Suggestions: String = "ask-aria-suggestions"
  const val Brief: String = "ask-aria-brief"
  const val Answer: String = "ask-aria-answer"
  const val AnswerText: String = "ask-aria-answer-text"
  const val Reduce: String = "ask-aria-reduce"
  const val Close: String = "ask-aria-close"

  /** L'avviso breve di una risposta interrotta, con «Riprova»: sta fuori dallo scorrimento, sempre in vista. */
  const val Notice: String = "ask-aria-notice"

  /** «Continua in PampAI»: la capsula con la scritta sotto la risposta. */
  const val Continue: String = "ask-aria-continue"
  const val Copy: String = "ask-aria-copy"

  /** F9.17 · La riga del perché Aria non si può chiamare, e il suo tasto. */
  const val Unavailable: String = "ask-aria-unavailable"
  const val UnavailableAction: String = "ask-aria-unavailable-action"

  /** F9.16d · Il logo di Aria sopra il campo o in testa alla risposta: un tocco comincia una chat nuova. */
  const val Logo: String = "ask-aria-logo"

  /** F8.68 · Il cursore e la selezione del campo esterno ([FluidAskAriaInput.External]), disegnati dalla superficie. */
  const val Cursor: String = "ask-aria-cursor"
  const val Selection: String = "ask-aria-selection"
  fun suggestion(index: Int): String = "ask-aria-suggestion-$index"
}

// ---- le regole, pure -----------------------------------------------------------------------------------------------

/** Dove sta la superficie e che cosa ha attorno: lo stadio, la tastiera voluta, una risposta non ancora vista, i passaggi aperti. */
internal data class AskAriaPose(
  val stage: FluidAskAriaStage,
  val keyboard: Boolean = false,
  val unread: Boolean = false,
  val steps: Boolean = false,
)

/**
 * Il tocco sulla goccia al suo posto. Pura.
 *
 * - Aria è scesa: toccare il posto vuoto la rimanda su.
 * - Niente da leggere: il campo, e **la tastiera sale subito** (scelta 1a).
 * - Una risposta, anche a metà: torna la risposta col campo, e la tastiera **non** sale da sola.
 * - Aria lavora senza aver ancora scritto: il campo e la pillola con la frase.
 */
internal fun fluidAskAriaOnHome(pose: AskAriaPose, turn: FluidAskAriaTurn?): AskAriaPose = when {
  pose.stage != FluidAskAriaStage.Closed -> AskAriaPose(FluidAskAriaStage.Closed)
  turn == null -> AskAriaPose(FluidAskAriaStage.Field, keyboard = true)
  turn.readable || turn.writing -> AskAriaPose(FluidAskAriaStage.Open)
  turn.working -> AskAriaPose(FluidAskAriaStage.Working)
  else -> AskAriaPose(FluidAskAriaStage.Field, keyboard = true)
}

/**
 * La pagina toccata: tutto rientra nella goccia, niente si ferma. Pura. Scorrerla no (F9.16d, scelta di Alessio del
 * 30/11 dal tablet): la chat resta aperta in basso, vedi [fluidAskAriaPage].
 */
internal fun fluidAskAriaOnPage(pose: AskAriaPose): AskAriaPose =
  if (pose.stage == FluidAskAriaStage.Closed) pose else AskAriaPose(FluidAskAriaStage.Closed)

/**
 * La domanda è cambiata (da [before] a [now]). Pura. [fresh] dice che [now] è **un'altra domanda** (un altro
 * identificatore, o la prima): lo stadio riparte, qualunque cosa mostrasse quella di prima.
 *
 * - **Rimpicciolita cambia solo il logo**: se finisce mentre si usa l'app la superficie resta chiusa e segna la risposta
 *   come non vista ([AskAriaPose.unread]: il cenno e la vibrazione, una volta), senza scritte (scelta 5a).
 * - Una domanda nuova: via la tastiera, il campo e la pillola con la frase; anche se quella di prima stava scrivendo e il
 *   pannello era aperto (review di Aria: una domanda nuova non eredita il pannello della vecchia).
 * - **Appena scrive, la risposta si vede** (scelta 6): dalla pillola al pannello aperto, col testo che compare.
 * - Finita senza aver scritto (solo ricevute, o un errore con del testo): il pannello aperto. Un errore senza testo
 *   resta nella pillola, con «Riprova».
 * - La domanda dimenticata (null): resta il campo.
 */
internal fun fluidAskAriaOnTurn(pose: AskAriaPose, before: FluidAskAriaTurn?, now: FluidAskAriaTurn?, fresh: Boolean): AskAriaPose {
  if (now == null) {
    return when (pose.stage) {
      FluidAskAriaStage.Working, FluidAskAriaStage.Brief, FluidAskAriaStage.Open -> AskAriaPose(FluidAskAriaStage.Field)
      else -> pose.copy(unread = false, steps = false)
    }
  }
  if (pose.stage == FluidAskAriaStage.Closed) {
    val justFinished = now.finished && (fresh || before?.finished != true)
    return pose.copy(unread = if (fresh && !now.finished) false else pose.unread && !fresh || justFinished)
  }
  if (fresh) {
    return AskAriaPose(if (now.writing || now.readable) FluidAskAriaStage.Open else FluidAskAriaStage.Working)
  }
  if (pose.stage == FluidAskAriaStage.Field && now.working) return AskAriaPose(FluidAskAriaStage.Working)
  if (pose.stage == FluidAskAriaStage.Working) {
    val failedSilently = now.state == FluidAriaState.Error && now.answer.isBlank()
    if (now.writing || now.finished && !failedSilently) return AskAriaPose(FluidAskAriaStage.Open)
  }
  return pose
}

/**
 * La prima domanda che la superficie vede dopo essere nata o **ricreata**: lo stadio è quello salvato, e la domanda è
 * quella che l'app ha ricollegato. Pura. Niente riparte: due righe restano due righe, niente cenno. Lo stadio si corregge
 * solo dove non può più valere (lavorava, e intanto ha scritto o finito; due righe di una risposta che non ha testo).
 */
internal fun fluidAskAriaOnRestore(pose: AskAriaPose, now: FluidAskAriaTurn?): AskAriaPose {
  if (now == null) {
    val needsTurn = pose.stage == FluidAskAriaStage.Working || pose.stage == FluidAskAriaStage.Brief || pose.stage == FluidAskAriaStage.Open
    return if (needsTurn) AskAriaPose(FluidAskAriaStage.Field) else pose
  }
  return when (pose.stage) {
    FluidAskAriaStage.Working -> if (now.writing || now.readable) AskAriaPose(FluidAskAriaStage.Open) else pose
    FluidAskAriaStage.Brief -> if (now.answer.isBlank()) AskAriaPose(FluidAskAriaStage.Open) else pose
    else -> pose
  }
}

/** Dove sta la Perla: una sola, sempre. */
internal enum class AskAriaMarkPlace { Home, Pill, Header }

/**
 * Il posto della Perla per lo stadio. Pura. Chiusa sta dove dice la pagina; col campo o mentre lavora sta nella pillola
 * sopra il campo; con qualcosa da leggere sta in testa al vetro del campo. Se per la risposta non c'è posto
 * ([squeezed]: in orizzontale con la tastiera), o la domanda non c'è ancora ([hasTurn] falso: l'app la sta
 * ricollegando), resta nella pillola.
 */
internal fun fluidAskAriaMarkPlace(stage: FluidAskAriaStage, squeezed: Boolean, hasTurn: Boolean = true): AskAriaMarkPlace = when (stage) {
  FluidAskAriaStage.Closed -> AskAriaMarkPlace.Home
  FluidAskAriaStage.Field, FluidAskAriaStage.Working -> AskAriaMarkPlace.Pill
  FluidAskAriaStage.Brief, FluidAskAriaStage.Open -> if (squeezed || !hasTurn) AskAriaMarkPlace.Pill else AskAriaMarkPlace.Header
}

/**
 * Lo stato che la Perla mostra. Pura. È quello della domanda; chiusa, con una risposta già vista, torna a riposo: il
 * segno di «Finito» resta al suo posto solo per una risposta che non si è ancora aperta.
 */
internal fun fluidAskAriaMarkState(pose: AskAriaPose, turn: FluidAskAriaTurn?): FluidAriaState = when {
  turn == null -> FluidAriaState.Idle
  turn.queued -> FluidAriaState.UsingTools
  pose.stage == FluidAskAriaStage.Closed && turn.finished && !pose.unread -> FluidAriaState.Idle
  else -> turn.state
}

/**
 * I suggerimenti si vedono solo col campo vuoto e prima della prima domanda: alla prima lettera spariscono, e **spariscono
 * appena uno parte** ([sending]: l'invio è registrato prima di chiamare l'app, review di Aria). Pura.
 */
internal fun fluidAskAriaShowsSuggestions(
  stage: FluidAskAriaStage, draft: String, turn: FluidAskAriaTurn?, count: Int, sending: Boolean = false,
): Boolean = stage == FluidAskAriaStage.Field && draft.isEmpty() && turn == null && count > 0 && !sending

/** Che cosa sta sopra la riga di scrittura, nello stesso vetro. */
internal enum class AskAriaTray { None, Chips, Brief, Open }

/**
 * Il contenuto del vassoio per lo stadio. Pura. Senza posto ([squeezed]) o senza la domanda ([hasTurn] falso: l'app la
 * sta ricollegando) la risposta non si mostra.
 */
internal fun fluidAskAriaTray(stage: FluidAskAriaStage, hasChips: Boolean, squeezed: Boolean, hasTurn: Boolean = true): AskAriaTray = when (stage) {
  FluidAskAriaStage.Open -> if (squeezed || !hasTurn) AskAriaTray.None else AskAriaTray.Open
  FluidAskAriaStage.Brief -> if (squeezed || !hasTurn) AskAriaTray.None else AskAriaTray.Brief
  FluidAskAriaStage.Field -> if (hasChips) AskAriaTray.Chips else AskAriaTray.None
  else -> AskAriaTray.None
}

/** Se la goccia sta nella sua pillola sopra il campo. Pura: è la stessa regola del posto della Perla, a superficie aperta. */
internal fun fluidAskAriaShowsPill(stage: FluidAskAriaStage, squeezed: Boolean, hasTurn: Boolean): Boolean =
  stage != FluidAskAriaStage.Closed && fluidAskAriaMarkPlace(stage, squeezed, hasTurn) == AskAriaMarkPlace.Pill

/**
 * Che cosa fare di una domanda che l'app passa alla superficie. Pura.
 *
 * - [Wait]: non è una novità per la superficie. Una domanda che l'app non ha ancora (null) mentre un invio aspetta o
 *   mentre l'app la sta ricollegando; un aggiornamento **tardivo** di una domanda già sostituita.
 * - [Same]: un aggiornamento della domanda che si sta guardando.
 * - [Fresh]: un'altra domanda (o la prima): lo stadio riparte.
 * - [Forget]: l'app non ha più nessuna domanda.
 */
internal enum class AskAriaIntake { Wait, Same, Fresh, Forget }

/** Che cosa fa la superficie trascinata in giù quando il dito la lascia. */
internal enum class AskAriaPullEnd { Back, Shrink }

/**
 * La superficie è scesa di [offsetPx] sotto il suo posto e il dito la lascia con [velocityPx] (px al secondo, positiva
 * verso il basso). Si rimpicciolisce nella goccia se ha fatto più strada di [travelPx], o con un colpo verso il basso
 * più veloce di [flingPx]; un colpo verso l'alto la riporta su comunque, anche da lontano (ci si è ripensato). Sotto le
 * due soglie torna al suo posto. Pura.
 */
internal fun fluidAskAriaPullEnd(offsetPx: Float, velocityPx: Float, travelPx: Float, flingPx: Float): AskAriaPullEnd = when {
  offsetPx <= 0f -> AskAriaPullEnd.Back
  velocityPx <= -flingPx -> AskAriaPullEnd.Back
  offsetPx >= travelPx || velocityPx >= flingPx -> AskAriaPullEnd.Shrink
  else -> AskAriaPullEnd.Back
}

/**
 * @param current la domanda che la superficie sta guardando.
 * @param pendingId l'identificatore dell'invio partito dal campo che l'app non ha ancora accettato, o null.
 * @param replaced gli identificatori delle domande sostituite o fermate: i loro aggiornamenti non contano più.
 * @param recovering l'app sta ricollegando la domanda (dopo una ricreazione): un null non vuol dire «nessuna».
 */
internal fun fluidAskAriaIntake(
  current: FluidAskAriaTurn?, pendingId: String?, replaced: Collection<String>, now: FluidAskAriaTurn?, recovering: Boolean,
): AskAriaIntake = when {
  now == null -> if (pendingId != null || recovering) AskAriaIntake.Wait else if (current == null) AskAriaIntake.Wait else AskAriaIntake.Forget
  pendingId != null -> if (now.id == pendingId) AskAriaIntake.Fresh else AskAriaIntake.Wait
  now.id in replaced -> AskAriaIntake.Wait
  current == null || current.id != now.id -> AskAriaIntake.Fresh
  else -> AskAriaIntake.Same
}

/** La riga di scrittura e il margine sopra e sotto il testo, in pixel interi: la regola di F8.34 (`toolbarSearchTextLine`). */
@Immutable
internal data class AskAriaTextLine(val row: Dp, val padding: Dp)

/**
 * [AskAriaTextLine] per una riga di testo alta [line] in un campo alto [height]. Pura. Il centro della riga del testo sta
 * sulla linea dei tasti; il margine si conta in pixel interi perché i due margini insieme non superino mai la riga (il
 * mezzo pixel di F8.34: vedi `toolbarSearchTextLine` in engine-ui, che è la stessa regola per il campo della barra).
 */
internal fun fluidAskAriaTextLine(height: Dp, line: Dp, density: Density): AskAriaTextLine = with(density) {
  val row = maxOf(height, line + 16.dp)
  val rowPx = row.roundToPx()
  val linePx = ceil(line.toPx()).toInt()
  val padPx = ((rowPx - linePx) / 2).coerceAtLeast(0)
  AskAriaTextLine(row, padPx.toDp())
}

// ---- lo stato ------------------------------------------------------------------------------------------------------

/**
 * Lo stato di «Chiedi ad Aria», tenuto dalla pagina con [rememberFluidAskAriaState]. La pagina lo dà a [FluidAskAria] (la
 * superficie), a [FluidAskAriaHome] (il posto della goccia) e, se vuole che toccare la pagina rimpicciolisca Aria, a
 * [fluidAskAriaPage].
 *
 * **Fuori dalla composizione** (F8.68, K-07.4): chi non ha uno stato salvato con la pagina (un servizio, come la finestra
 * di una tastiera, non salva mai niente) lo crea con il costruttore pubblico e lo tiene lui, accanto al resto del suo
 * stato. Lo stesso oggetto si dà alla superficie a ogni composizione, anche a quella di una finestra nuova dopo una
 * rotazione: lo stadio, la bozza, l'invio che aspetta e la domanda accettata restano.
 */
@Stable
class FluidAskAriaState internal constructor(
  initial: AskAriaPose, draft: String, pending: FluidAskAriaRequest? = null,
) {
  /**
   * F8.68 · Uno stato nuovo, chiuso, con [draft] nel campo: per chi lo tiene **fuori dalla composizione** (vedi sopra).
   * Dentro una pagina resta [rememberFluidAskAriaState], che lo salva con la pagina.
   */
  constructor(draft: String = "") : this(AskAriaPose(FluidAskAriaStage.Closed), draft)

  /**
   * F8.68 · Vero se la bozza la scrive chi ospita ([FluidAskAriaInput.External]): lo dice la superficie a ogni
   * composizione. Allora la superficie non vuole mai la tastiera, e lo stadio non la chiede.
   */
  private var external = false

  private var poseState by mutableStateOf(initial)

  internal var pose: AskAriaPose
    get() = poseState
    // Col campo esterno la tastiera è di chi ospita: lo stadio non la vuole mai (K-07.2: prima restava «su» per sempre).
    set(value) {
      poseState = if (external && value.keyboard) value.copy(keyboard = false) else value
    }

  /** Dove si trova la superficie. */
  val stage: FluidAskAriaStage get() = pose.stage

  /** Vero se Aria è scesa: c'è il campo. */
  val isOpen: Boolean get() = pose.stage != FluidAskAriaStage.Closed

  /** Vero se la superficie vuole la tastiera. Col campo esterno ([FluidAskAriaInput.External]) mai. */
  val keyboard: Boolean get() = pose.keyboard

  /** Vero se c'è una risposta finita mentre si usava l'app e non ancora aperta. */
  val unread: Boolean get() = pose.unread

  /** La bozza nel campo: si salva con la pagina. */
  var draft by mutableStateOf(draft)

  /** Quanto fondo occupa la superficie, in px (campo, goccia e margini): la pagina lo usa per il suo margine in basso. */
  var occupiedHeightPx by mutableIntStateOf(0)
    internal set

  /**
   * L'invio partito dal campo che l'app non ha ancora accettato, o null. Finché c'è, il campo non manda altro: un
   * secondo tocco sullo stesso suggerimento non parte. Si chiude quando l'app passa una [FluidAskAriaTurn] con lo stesso
   * identificatore (accettato), o chiama [release] (rifiutato o annullato).
   */
  var pending: FluidAskAriaRequest? by mutableStateOf(pending)
    private set

  /** La domanda accettata che la superficie sta guardando (non quella che l'app passa: una tardiva non conta). */
  internal var accepted by mutableStateOf<FluidAskAriaTurn?>(null)

  /**
   * La domanda che la superficie **mostra**: quella accettata o, mentre un invio aspetta l'app, quella appena mandata
   * (Aria pensa, senza frase).
   */
  internal val turn: FluidAskAriaTurn?
    get() = pending?.let { FluidAskAriaTurn(it.id, it.text, FluidAriaState.Thinking) } ?: accepted

  /** I turni che precedono quello accettato, in ordine di invio. La cronologia resta dell'app. */
  internal var earlier by mutableStateOf(emptyList<FluidAskAriaTurn>())
    private set

  internal var squeezed by mutableStateOf(false)

  // Dove sta la Perla adesso (da ferma) e dove sono i suoi tre posti, in coordinate di radice.
  // Una pagina ricreata non ha ancora la sua domanda (la ricollega l'app): fino ad allora la goccia sta sopra il campo.
  internal var markPlace by mutableStateOf(fluidAskAriaMarkPlace(initial.stage, false, hasTurn = pending != null))
  internal var flying by mutableStateOf(false)
  internal var homeCenter by mutableStateOf(Offset.Unspecified)
  internal var pillCenter by mutableStateOf(Offset.Unspecified)
  internal var headerCenter by mutableStateOf(Offset.Unspecified)
  internal var homeMarkSize by mutableStateOf(FluidAskAriaDefaults.MarkSize)

  // Il lato (chiaro o scuro) del vetro in cui sta la Perla al suo posto e sopra il campo: in volo sta fuori da ogni
  // vetro, e senza questo prenderebbe il lato del tema per mezzo secondo (un lampo, sopra un PDF bianco nel tema scuro).
  internal var homeSide: FluidGlassAppearance? = null
  internal var dockSide: FluidGlassAppearance? = null

  /**
   * Vero mentre la goccia entra nel campo o ne esce (un terzo di secondo e la sua coda): solo lì il vetro della
   * superficie viaggia col piano flottante. Il resto del tempo segue il contenuto senza viaggio, come ogni pannello che
   * cresce.
   */
  internal var fusing by mutableStateOf(false)
  internal var fusions by mutableIntStateOf(0)

  /** Cresce a ogni risposta finita mentre Aria era rimpicciolita: il cenno e la vibrazione, una volta. */
  internal var nudges by mutableIntStateOf(0)

  /** F9.16d · Cresce a ogni tocco sul logo: la Perla fa il suo tuffo, una volta (`LocalAriaPearlCue`). */
  internal var cues by mutableIntStateOf(0)

  /**
   * F9.16d · Vero quando la risposta già scritta sta per espandersi (dalle due righe, o riaperta dalla goccia): il suo
   * testo entra carattere per carattere, col testo che appare di M7, come quando arrivava. Lo spegne la risposta aperta,
   * appena lo legge. Non lo accende una ricreazione: una risposta che torna dopo una rotazione non riparte.
   */
  internal var arrive by mutableStateOf(false)

  /** Se l'ultimo cenno era per un errore: un'altra vibrazione e un altro colore. */
  internal var nudgeFailed by mutableStateOf(false)

  /**
   * Identità di questa apertura della conversazione. Cambia con Nuova chat e quando
   * lo stato viene ricreato. L'app associa la chiave alla sorgente dei turni quando
   * la collega e la riconsegna con ogni elenco, comprese le risposte asincrone.
   */
  var conversationKey: String by mutableStateOf(UUID.randomUUID().toString())
    private set

  // Solo ID, mai testi ritirati. La generazione precedente copre anche il tempo
  // in cui l'app sostituisce la vecchia lista dopo il tocco su Nuova chat.
  private var retired = mutableSetOf<String>()
  private var previousConversation: Set<String> = emptySet()
  private var recoveryOrder: RecoveryOrder? = null
  internal var recoveringTurns by mutableStateOf(false)
    private set
  // Finché l'app decide sull'invio, la Perla rappresenta quello. Ricordiamo solo
  // l'ID del turno sottostante che ha finito a superficie chiusa.
  private var finishedWhileWaiting: String? = null

  private val hasTurn: Boolean get() = turn != null
  internal val markState: FluidAriaState get() = fluidAskAriaMarkState(pose, turn)
  internal val targetPlace: AskAriaMarkPlace get() = fluidAskAriaMarkPlace(pose.stage, squeezed, hasTurn)
  internal val showsPill: Boolean get() = fluidAskAriaShowsPill(pose.stage, squeezed, hasTurn)

  internal fun centerOf(place: AskAriaMarkPlace): Offset = when (place) {
    AskAriaMarkPlace.Home -> homeCenter
    AskAriaMarkPlace.Pill -> pillCenter
    AskAriaMarkPlace.Header -> headerCenter
  }

  internal fun sideOf(place: AskAriaMarkPlace): FluidGlassAppearance? = if (place == AskAriaMarkPlace.Home) homeSide else dockSide

  /** La Perla, **una sola**: lo stesso nodo che si sposta fra i suoi posti senza ricominciare (`movableContentOf`). */
  private val markContent = movableContentOf<FluidAriaState, Dp, Boolean, () -> Float> { aria, size, announce, level ->
    FluidAriaMark(state = aria, modifier = Modifier.testTag(FluidAskAriaTags.Mark), size = size, level = level, announce = announce)
  }

  @Composable
  internal fun Mark(size: Dp, announce: Boolean, level: () -> Float) {
    CompositionLocalProvider(LocalAriaPearlCue provides cues, LocalAriaQueued provides (turn?.queued == true)) {
      markContent(markState, size, announce, level)
    }
  }

  /**
   * Un cambio dello stato: se a superficie aperta la goccia entra nel campo o ne esce, il vetro viaggia per quel cambio
   * (la fusione). Aprire e chiudere non lo sono: lì campo e goccia compaiono e sfumano insieme. [quiet]: il primo giro
   * di una pagina appena nata, che non anima niente.
   */
  private inline fun change(quiet: Boolean = false, block: () -> Unit) {
    val stage = pose.stage
    val pill = showsPill
    block()
    if (!quiet && stage != FluidAskAriaStage.Closed && pose.stage != FluidAskAriaStage.Closed && pill != showsPill) {
      fusing = true
      fusions++
    }
  }

  private fun move(next: AskAriaPose) {
    if (next != pose) change { pose = next }
  }

  /** Lo spazio per la risposta c'è o non c'è (lo misura la superficie): cambia chi porta la Perla. */
  internal fun squeeze(value: Boolean) {
    if (squeezed != value) change { squeezed = value }
  }

  /**
   * Perché Aria qui non si può chiamare, o null se si può (F9.17). Lo scrive il posto della goccia ([FluidAskAriaHome],
   * [FluidAskAriaHomeMark]). Finché c'è, la superficie resta chiusa: il campo non si apre e nessun invio arriva all'app.
   */
  var unavailable: FluidAskAriaUnavailable? by mutableStateOf(null)
    private set

  /** Vero mentre la riga del perché è in vista: un tocco sulla goccia spenta la mostra, un altro la toglie. */
  var showsWhy: Boolean by mutableStateOf(false)
    private set

  /** Il tasto della riga del perché: l'ultimo che l'app ha dato (non è stato, così un'azione nuova non ricompone niente). */
  internal var unavailableAction: (() -> Unit)? = null

  /**
   * Il posto della goccia dice se Aria si può chiamare. Diventata non disponibile mentre era aperta (si è passati a un
   * file che Aria non può leggere), rientra nella goccia. Lo stato cambia solo se cambiano le parole.
   */
  internal fun unavailableIs(reason: FluidAskAriaUnavailable?) {
    val before = unavailable
    unavailableAction = reason?.onAction
    if (reason == null) {
      if (before != null) {
        unavailable = null
        showsWhy = false
      }
      return
    }
    if (before == null || before.note != reason.note || before.actionLabel != reason.actionLabel) unavailable = reason
    if (isOpen) move(AskAriaPose(FluidAskAriaStage.Closed))
  }

  /**
   * Il tocco sulla goccia al suo posto: la chiama, o la rimanda su. Con la goccia spenta ([unavailable]) non apre il
   * campo: mostra la riga del perché, o la toglie.
   */
  fun onHome() {
    if (unavailable != null) {
      showsWhy = !showsWhy
      return
    }
    val next = fluidAskAriaOnHome(pose, turn).withHistory()
    if (pose.stage == FluidAskAriaStage.Closed && next.stage == FluidAskAriaStage.Open) arrive = turn.hasWritten()
    move(next)
  }

  /** La risposta c'è già scritta (non sta arrivando): quella che, espandendosi, entra carattere per carattere. */
  private fun FluidAskAriaTurn?.hasWritten(): Boolean = this != null && answer.isNotBlank() && !writing

  /** Apre il campo senza tastiera (per esempio prima di far partire l'ascolto). Con la goccia spenta non fa niente. */
  fun openField() {
    if (unavailable != null) return
    if (pose.stage == FluidAskAriaStage.Closed) move(AskAriaPose(FluidAskAriaStage.Field))
  }

  /**
   * La pagina è stata toccata, o non è più davanti (un'altra scheda): Aria si rimpicciolisce, senza fermare niente. La
   * domanda resta a disposizione della goccia. Anche la riga del perché se ne va. **Scorrere la pagina non la chiama**
   * (F9.16d): la chat resta aperta in basso mentre si legge la pagina.
   */
  fun onPageInteraction() {
    showsWhy = false
    move(fluidAskAriaOnPage(pose))
  }

  /** La risposta intera. Se era in due righe, il suo testo entra carattere per carattere (F9.16d). */
  fun expand() {
    if (unavailable != null) return
    val now = turn
    if (now?.readable == true) {
      if (pose.stage != FluidAskAriaStage.Open) arrive = now.hasWritten()
      move(AskAriaPose(FluidAskAriaStage.Open))
    }
  }

  /**
   * Il tocco sul logo di Aria, sopra il campo o in testa alla risposta (F9.16d, scelta di Alessio del 30/11 dal tablet):
   * **una chat nuova**. La conversazione in corso si azzera qui, subito: la domanda (anche un invio che l'app non ha
   * ancora accettato) non si mostra più, e un suo aggiornamento tardivo non conta. Resta il campo, pronto, con la
   * tastiera; la bozza resta. La Perla fa il suo tuffo ([cues]).
   *
   * Dà la domanda che c'era, o null se non ce n'era: **dimenticarla è dell'app** (`onNewChat` della superficie, che di
   * serie è `onClose`), e se Aria ci lavorava ancora la superficie chiede prima di fermarla (`onStop`).
   */
  internal fun newChat(): FluidAskAriaTurn? {
    if (unavailable != null || !isOpen) return null
    val before = turn
    cues++
    change {
      pending?.let {
        pending = null
        retire(it.id)
      }
      earlier.forEach { retire(it.id) }
      accepted?.let { retire(it.id) }
      previousConversation = retired
      retired = mutableSetOf()
      recoveryOrder = null
      recoveringTurns = false
      finishedWhileWaiting = null
      conversationKey = UUID.randomUUID().toString()
      accepted = null
      earlier = emptyList()
      arrive = false
      pose = AskAriaPose(FluidAskAriaStage.Field, keyboard = true)
    }
    return before
  }

  /** La risposta in due righe. */
  fun brief() {
    if (pose.stage == FluidAskAriaStage.Open && turn?.answer?.isNotBlank() == true) move(AskAriaPose(FluidAskAriaStage.Brief))
  }

  /** Chiude Aria: la goccia torna al suo posto. Dimenticare la domanda è dell'app (`onClose` della superficie). */
  fun close() {
    showsWhy = false
    move(AskAriaPose(FluidAskAriaStage.Closed))
  }

  /**
   * L'app **non manda** l'invio [id] (l'ha rifiutato: manca il sì, non c'è PampAI) o l'ha annullato prima di dare la sua
   * prima [FluidAskAriaTurn]. Il campo si sblocca e, con [restoreDraft], il testo torna nel campo: la persona non lo
   * riscrive. Se il pannello mostrava l'attesa, riprende subito il turno rimasto, anche se sta
   * ancora lavorando. Un invio che non è quello in attesa non cambia niente.
   */
  fun release(id: String, restoreDraft: Boolean = true) {
    val waiting = pending ?: return
    if (waiting.id != id) return
    change {
      pending = null
      retire(id)
      if (restoreDraft && draft.isEmpty()) draft = waiting.text
      // Il superstite può essere già stato aggiornato durante l'attesa.
      // L'app potrebbe non doverlo pubblicare una seconda volta.
      pose = fluidAskAriaOnRestore(pose, accepted).withHistory()
      val survivor = accepted
      if (!isOpen && !unread && survivor != null && survivor.id == finishedWhileWaiting && survivor.finished) {
        pose = pose.copy(unread = true)
        nudge(survivor)
      }
      finishedWhileWaiting = null
    }
  }

  /** Il tocco sulla pillola: mentre lavora apre i passaggi svolti (scelta 6); a riposo rimanda Aria al suo posto. */
  internal fun onPill() {
    val now = turn
    move(when {
      pose.stage == FluidAskAriaStage.Working && now != null && now.state != FluidAriaState.Error && pending == null ->
        AskAriaPose(FluidAskAriaStage.Open, steps = true)
      pose.stage == FluidAskAriaStage.Field -> AskAriaPose(FluidAskAriaStage.Closed)
      else -> pose
    })
  }

  internal fun focusField() {
    if (isOpen && !pose.keyboard) pose = pose.copy(keyboard = true)
  }

  internal fun keyboardGone() {
    if (pose.keyboard) pose = pose.copy(keyboard = false)
  }

  /**
   * Un invio dal campo o da un suggerimento: **uno solo**. Registra l'invio prima che l'app sia chiamata (da qui i
   * suggerimenti non ci sono più e un secondo tocco non parte), toglie la tastiera e mostra subito Aria che pensa. Dà
   * null se un invio aspetta già, o se non c'è niente da mandare.
   */
  internal fun send(text: String): FluidAskAriaRequest? {
    val clean = text.trim()
    // Con la goccia spenta non parte niente, nemmeno se un invio arrivasse da un campo che sta ancora uscendo.
    if (clean.isEmpty() || pending != null || unavailable != null) return null
    val request = FluidAskAriaRequest(UUID.randomUUID().toString(), clean)
    change {
      pending = request
      draft = ""
      if (pose.stage != FluidAskAriaStage.Closed) pose = AskAriaPose(FluidAskAriaStage.Working)
    }
    return request
  }

  /** F8.68 · Chi riceve gli invii di [submit]: la superficie composta con questo stato (il suo `onSend`), o nessuno. */
  private var sender: ((FluidAskAriaRequest) -> Unit)? = null

  /**
   * F8.68 · Manda la bozza, come il tasto «Invia»: è l'Invio di chi la scrive da sé (il campo esterno,
   * [FluidAskAriaInput.External], K-07.2), e vale anche col campo di serie. L'invio arriva all'app dall'`onSend` della
   * superficie, col suo identificatore, e lo stato fa quello che fa col tasto: i suggerimenti spariscono, la bozza si
   * svuota, Aria pensa.
   *
   * Dà l'invio, o null se non parte niente: la superficie non è composta o è chiusa, la bozza è vuota (o solo spazi), un
   * invio aspetta già l'app, o Aria qui non si può chiamare ([unavailable]). Chi tiene un suo cursore lo rimette
   * all'inizio quando l'invio parte: la bozza adesso è vuota.
   */
  fun submit(): FluidAskAriaRequest? {
    val deliver = sender ?: return null
    if (!isOpen) return null
    val request = send(draft) ?: return null
    deliver(request)
    return request
  }

  /** F8.68 · La superficie dice chi scrive la bozza. Col campo esterno una tastiera voluta prima si lascia. */
  internal fun inputIs(external: Boolean) {
    if (this.external == external) return
    this.external = external
    if (external && pose.keyboard) pose = pose.copy(keyboard = false)
  }

  /** Quante superfici sono in scena con questo stato: di solito una, due per un attimo se la superficie cambia posto. */
  private var surfaces = 0

  /** F8.68 · La superficie entra in scena con questo stato: gli invii di [submit] vanno a lei (all'ultima arrivata). */
  internal fun attach(deliver: (FluidAskAriaRequest) -> Unit) {
    surfaces++
    sender = deliver
  }

  /**
   * F8.68 · La superficie esce di scena. Lo stato può restarle dopo (lo tiene chi ospita, K-07.4): quello che era della
   * sua composizione non resta a metà. Una Perla in volo si posa nel suo posto, e i posti sopra il campo si
   * dimenticano: la superficie che torna (in una finestra nuova, dopo una rotazione) non riparte da un volo vecchio
   * con le coordinate di una finestra che non c'è più. Il vetro smette di viaggiare. Se intanto è entrata un'altra
   * superficie, i posti e il volo sono già suoi, e restano.
   */
  internal fun detach(deliver: (FluidAskAriaRequest) -> Unit) {
    if (sender === deliver) sender = null
    surfaces = (surfaces - 1).coerceAtLeast(0)
    if (surfaces > 0) return
    flying = false
    markPlace = targetPlace
    fusing = false
    pillCenter = Offset.Unspecified
    headerCenter = Offset.Unspecified
  }

  /** «Ferma» mentre l'invio aspetta ancora l'app: l'invio si chiude qui, e una sua risposta tardiva non conta. */
  internal fun stopPending(): Boolean {
    val waiting = pending ?: return false
    release(waiting.id, restoreDraft = false)
    return true
  }

  /** Una domanda sostituita, fermata o rifiutata: da qui un suo aggiornamento non conta più. */
  private fun retire(id: String) {
    retired.add(id)
  }

  // Con più turni anche durante l'attesa si può rileggere la risposta di prima.
  private fun AskAriaPose.withHistory(): AskAriaPose =
    if (stage == FluidAskAriaStage.Working && earlier.isNotEmpty()) copy(stage = FluidAskAriaStage.Open) else this

  internal fun syncTurns(turns: List<FluidAskAriaTurn>, recovering: Boolean, key: String = conversationKey) {
    if (key != conversationKey) return
    // Una vecchia lista completa che termina con un ritiro non è un ordine
    // di ritirare anche i turni successivi.
    if (!recovering && turns.lastOrNull()?.let { isRetired(it.id) } == true) return
    recoveringTurns = recovering
    if (!recovering) recoveryOrder = null
    val waiting = pending?.id
    if (waiting == null && !recovering && earlier.isEmpty() && turns.size <= 1) {
      sync(turns.lastOrNull(), recovering = false)
      return
    }

    // L'ID atteso conferma l'invio anche in una pagina parziale. Le assenze
    // valgono come ritiro solo nell'elenco completo, anche se l'invio aspetta.
    val received = linkedMapOf<String, FluidAskAriaTurn>()
    for (turn in turns) if (!isRetired(turn.id)) received[turn.id] = turn
    val confirmed = waiting != null && waiting in received
    val before = accepted
    val known = earlier + listOfNotNull(before)
    val ordered = if (recovering) {
      val order = recoveryOrder ?: RecoveryOrder(known).also { recoveryOrder = it }
      order.merge(known, received)
    } else received.values.toList()
    // Una pagina di soli precedenti non sostituisce la domanda attiva.
    // Se contiene la domanda attiva o l'invio, può già indicarne il successore.
    val current = if (recovering && !confirmed && before != null && before.id !in received) before
      else ordered.lastOrNull()
    val history = ordered.filterNot { it.id == current?.id }
    if (!recovering) {
      for (old in known) if (old.id !in received) retire(old.id)
    }
    if (waiting != null && !confirmed) {
      // La superficie mostra ancora l'invio in attesa. Il turno da ritrovare
      // se l'app lo rifiuta deve però essere già quello superstite.
      // Aprire l'attesa non espone il superstite. Finché l'invio è pendente,
      // il pannello mostra la domanda in attesa e non la risposta accettata.
      finishedWhileWaiting = when {
        current == null || !current.finished || before == null || before.id != current.id -> null
        !before.finished -> current.id
        else -> finishedWhileWaiting
      }
      accepted = current
      earlier = history
      return
    }
    if (confirmed) {
      finishedWhileWaiting = null
      pending = null
    }
    sync(current, recovering, retirePrevious = false)
    earlier = history
    move(pose.withHistory())
  }

  /**
   * Solo le precedenze esplicite tra ID contano durante il recupero. L'ordine scelto a
   * parità di informazioni resta provvisorio. Conserviamo ogni coppia una volta sola,
   * senza le pagine o i loro testi, fino alla lista completa o alla nuova chat.
   */
  private class RecoveryOrder(initial: List<FluidAskAriaTurn>) {
    private val successors = mutableMapOf<String, MutableSet<String>>()

    init { record(initial.map { it.id }) }

    private fun record(ids: Collection<String>): Boolean {
      var previous: String? = null
      var changed = false
      for (id in ids) {
        if (previous != null && successors.getOrPut(previous) { mutableSetOf() }.add(id)) changed = true
        previous = id
      }
      return changed
    }

    fun merge(known: List<FluidAskAriaTurn>, page: Map<String, FluidAskAriaTurn>): List<FluidAskAriaTurn> {
      val turns = known.associateByTo(linkedMapOf()) { it.id }
      turns.putAll(page)
      // Le riconsegne e il testo che cresce non richiedono un nuovo ordinamento.
      if (!record(page.keys)) return turns.values.toList()
      val rank = turns.keys.withIndex().associate { it.value to it.index }
      if (page.keys.zipWithNext().all { (a, b) -> rank.getValue(a) < rank.getValue(b) }) return turns.values.toList()

      // Ordinamento topologico stabile. Un ID assente da questa pagina può
      // dover precedere uno dei suoi elementi in virtù di una pagina precedente.
      val missing = IntArray(turns.size)
      for (next in successors.values) for (id in next) missing[rank.getValue(id)]++
      val ready = PriorityQueue<String>(compareBy { rank.getValue(it) })
      for (id in turns.keys) if (missing[rank.getValue(id)] == 0) ready.add(id)
      val ordered = ArrayList<FluidAskAriaTurn>(turns.size)
      while (ready.isNotEmpty()) {
        val id = ready.remove()
        ordered.add(turns.getValue(id))
        for (next in successors[id].orEmpty()) {
          if (--missing[rank.getValue(next)] == 0) ready.add(next)
        }
      }
      // Anche una fonte contraddittoria deve lasciare tutti i testi leggibili.
      return if (ordered.size == turns.size) ordered else turns.values.toList()
    }
  }

  private fun isRetired(id: String): Boolean = id in retired || id in previousConversation

  private var synced = false

  /** Vero se la pagina appena nata ha già mostrato l'attesa (un invio salvato, una domanda che l'app ricollega). */
  private var waited = false

  /**
   * La domanda di adesso: la superficie la passa a ogni composizione. La prima che vede (la pagina appena nata, o
   * ricreata) non è un cambio: lo stadio salvato resta, niente cenno per una risposta che c'era già; se l'app la sta
   * ancora ricollegando ([recovering]) si aspetta, senza tornare al campo.
   */
  internal fun sync(now: FluidAskAriaTurn?, recovering: Boolean = false) = sync(now, recovering, retirePrevious = true)

  private fun sync(now: FluidAskAriaTurn?, recovering: Boolean, retirePrevious: Boolean) {
    if (now != null && now.id in previousConversation) return
    val before = accepted
    when (fluidAskAriaIntake(before, pending?.id, retired, now, recovering)) {
      AskAriaIntake.Wait -> {
        if (synced) return
        if (now == null && pending == null && !recovering) {
          // Niente da ricollegare e niente in attesa: è il primo giro di una pagina senza domanda.
          synced = true
          change(quiet = true) { pose = fluidAskAriaOnRestore(pose, null) }
        } else {
          waited = true
        }
      }
      AskAriaIntake.Same -> {
        if (before == now) return
        val next = fluidAskAriaOnTurn(pose, before, now, fresh = false)
        if (next.unread && !pose.unread) nudge(now)
        change {
          accepted = now
          pose = next
        }
      }
      AskAriaIntake.Fresh -> {
        val first = !synced
        synced = true
        // Una pagina appena nata con la sua domanda già lì non anima niente; se ha mostrato l'attesa, la goccia che
        // aspettava sopra il campo ci confluisce quando la risposta torna.
        change(quiet = first && !waited) {
          if (pending?.id == now?.id) pending = null
          if (retirePrevious && before != null && before.id != now?.id) retire(before.id)
          accepted = now
          if (first) {
            // La domanda ricollegata dopo una ricreazione: lo stadio salvato, senza ripartire e senza cenno.
            pose = fluidAskAriaOnRestore(pose, now)
          } else {
            val next = fluidAskAriaOnTurn(pose, before, now, fresh = true)
            if (next.unread && !pose.unread) nudge(now)
            pose = next
          }
        }
      }
      AskAriaIntake.Forget -> {
        synced = true
        change {
          if (retirePrevious && before != null) retire(before.id)
          accepted = null
          pose = fluidAskAriaOnTurn(pose, before, null, fresh = false)
        }
      }
    }
  }

  private fun nudge(now: FluidAskAriaTurn?) {
    nudgeFailed = now?.state == FluidAriaState.Error
    nudges++
  }

  companion object {
    /** Quanti caratteri della bozza si salvano con la pagina: abbastanza per una domanda lunga, non per un libro. */
    internal const val SavedChars = 8_000

    /**
     * Si salvano lo stadio, la bozza, la risposta non vista e l'invio che aspetta l'app; la tastiera no: dopo una
     * rotazione non risale da sola. La domanda è dell'app: la ricollega lei (`recovering` di [FluidAskAria]). Della bozza
     * si salvano i primi 8.000 caratteri.
     */
    val Saver: Saver<FluidAskAriaState, List<String>> = Saver(
      save = {
        // Una bozza incollata può essere enorme, e lo stato salvato di un'attività ha un tetto: oltre, Android la chiude.
        listOf(it.pose.stage.name, it.draft.take(SavedChars), it.pose.unread.toString(), it.pending?.id.orEmpty(), it.pending?.text.orEmpty().take(SavedChars))
      },
      restore = { saved ->
        val stage = runCatching { FluidAskAriaStage.valueOf(saved[0]) }.getOrDefault(FluidAskAriaStage.Closed)
        val id = saved.getOrElse(3) { "" }
        FluidAskAriaState(
          AskAriaPose(stage, unread = saved.getOrNull(2) == "true"),
          saved.getOrElse(1) { "" },
          if (id.isEmpty()) null else FluidAskAriaRequest(id, saved.getOrElse(4) { "" }),
        )
      },
    )
  }
}

/** Lo stato di «Chiedi ad Aria» di una pagina: chiusa, senza bozza. */
@Composable
fun rememberFluidAskAriaState(): FluidAskAriaState =
  rememberSaveable(saver = FluidAskAriaState.Saver) { FluidAskAriaState(AskAriaPose(FluidAskAriaStage.Closed), "") }

/**
 * Sul contenuto della pagina: un **tocco** **rimpicciolisce** Aria (la superficie rientra nella goccia, che torna al suo
 * posto), senza consumare il gesto: la pagina lo riceve come sempre. Va sul contenuto, non sulla radice che contiene
 * anche la superficie.
 *
 * **Scorrere la pagina no** (F9.16d, scelta di Alessio del 30/11 dal tablet): un dito che si sposta oltre la soglia del
 * tocco è uno scorrimento, e la chat resta aperta in basso, anche rimpicciolita in due righe. Il tocco conta quando il dito
 * si alza senza essersi spostato (anche dopo una pressione lunga). Per chiudere tutto restano il tocco, il gesto
 * «trascina giù» sulla superficie e l'indietro. Fino a F9.16c bastava il primo contatto, e lo scorrimento la chiudeva.
 */
fun Modifier.fluidAskAriaPage(state: FluidAskAriaState): Modifier = pointerInput(state) {
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val slop = viewConfiguration.touchSlop
    while (true) {
      val event = awaitPointerEvent(PointerEventPass.Initial)
      val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
      if (!change.pressed) {
        state.onPageInteraction()
        return@awaitEachGesture
      }
      // Oltre la soglia è uno scorrimento: la pagina scorre e Aria resta dov'è. Si guarda prima che la pagina si muova
      // (il passaggio iniziale), quando il dito è ancora dove la pagina lo vede.
      if ((change.position - down.position).getDistance() > slop) return@awaitEachGesture
    }
  }
}
