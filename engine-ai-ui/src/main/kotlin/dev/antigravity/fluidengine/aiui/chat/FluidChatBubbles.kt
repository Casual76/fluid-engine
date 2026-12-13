package dev.antigravity.fluidengine.aiui.chat

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.ai.orchestrator.AnswerChip
import dev.antigravity.fluidengine.ai.orchestrator.AssistantState
import dev.antigravity.fluidengine.ai.orchestrator.PendingConfirmation
import dev.antigravity.fluidengine.aiui.markdown.FluidAssistantMarkdownOptions
import dev.antigravity.fluidengine.aiui.overlay.FluidConfirmationRow
import dev.antigravity.fluidengine.aiui.overlay.fluidDefaultChipLabel
import dev.antigravity.fluidengine.aiui.strings.FluidAssistantStrings
import dev.antigravity.fluidengine.aiui.strings.FluidAssistantTexts
import dev.antigravity.fluidengine.aiui.strings.FluidChatStrings
import dev.antigravity.fluidengine.aiui.strings.queuedAttachmentsText
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdown
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMarkdownStyle
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.FluidTextExit
import dev.antigravity.fluidengine.ui.fluid.FluidTextMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.theme.FluidCard
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Come si disegna un messaggio: **Bubble** (PampAI) — la domanda e' una bolla colorata a destra, la
 * risposta e' testo a tutta larghezza sulla pagina, senza card — oppure **Card** (ClasseViva) — una
 * carta per messaggio, con "Tu" e "Assistente" sopra. In una conversazione le due voci si distinguono
 * per forma prima che per etichetta, e per questo la bolla e' di serie: una domanda che occupa la riga
 * intera quanto la risposta toglie proprio quel segnale. La carta resta per chi ha una pagina fatta di
 * carte (un registro, un elenco) e non vuole una chat in mezzo.
 */
enum class FluidMessageStyle { Bubble, Card }

/** Un'azione su un messaggio: voce del menu di pressione lunga **e** azione personalizzata per TalkBack. */
@Immutable
data class FluidMessageAction(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector? = null, val onClick: () -> Unit)

@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidUserBubble(
  text: String,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  actions: List<FluidMessageAction> = emptyList(),
  extraAccessibilityActions: List<CustomAccessibilityAction> = emptyList(),
  leading: (@Composable () -> Unit)? = null,
  attachments: (@Composable ColumnScope.() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  glass: Boolean = false,
  maxWidthFraction: Float = 0.86f,
) = FluidUserBubble(
  text, modifier, style, actions, extraAccessibilityActions, leading, attachments, below, strings, glass,
  maxWidthFraction, markdown = false,
)

/**
 * La domanda: una bolla colorata a destra, come in una chat. Non e' una card di vetro a tutta
 * larghezza: in una conversazione le due voci si distinguono per forma prima che per etichetta.
 *
 * Il dominio entra dagli slot, e li scrive l'app: [leading] (la matita "modifica" di PampAI, fuori a
 * sinistra e solo sull'ultima domanda), [attachments] (le miniature vere, con coil, che l'engine non
 * conosce), [below] (le frecce "‹ 2/3 ›" delle versioni). [actions] sono le voci del menu di pressione
 * lunga sulla bolla (Copia, Modifica e rinvia…): le stesse le legge TalkBack fra le azioni.
 *
 * @param extraAccessibilityActions altre azioni solo per TalkBack (le versioni, in PampAI).
 * @param markdown attiva il sottoinsieme leggero con gli a capo della domanda originale.
 * @param collapse soglie della vista compatta, null per mostrare sempre il testo completo.
 * @param messageKey identità della domanda quando si riusa la stessa posizione della lista.
 * @param shape sagoma della bolla, uguale su vetro e fondo opaco. Per la coda usare [FluidBubbleDefaults.TailShape].
 * @param colors coppia della bolla, ad esempio [FluidBubbleDefaults.neutralColors].
 * @param maxWidthFraction quanto della riga puo' prendere la bolla.
 * @param expanded se la domanda compatta ([collapse]) e' aperta. Null (di serie): lo stato lo tiene e lo salva la bolla,
 *   per [messageKey] o, senza, per il testo. Passato dall'app, comanda l'app.
 * @param onExpandedChange riceve ogni richiesta di aprire o chiudere, dal tocco o da TalkBack, anche quando lo stato e' della bolla.
 * @param tail P-83: la codina che sporge sotto l'angolo in basso dal lato di chi parla, speculare in RTL, col vetro e senza.
 *   E' dipinta nello spazio fra i messaggi e non cambia la misura della bolla. Va con [FluidBubbleDefaults.TailShape].
 *   Spenta di serie. La superficie della bolla ha il tag di prova [FluidBubbleDefaults.SurfaceTestTag].
 */
@Composable
fun FluidUserBubble(
  text: String,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  actions: List<FluidMessageAction> = emptyList(),
  extraAccessibilityActions: List<CustomAccessibilityAction> = emptyList(),
  leading: (@Composable () -> Unit)? = null,
  attachments: (@Composable ColumnScope.() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  glass: Boolean = false,
  maxWidthFraction: Float = 0.86f,
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
  expanded: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
  tail: Boolean = false,
) {
  UserQuestion(text, modifier, style, actions, extraAccessibilityActions, leading, attachments, below, strings,
    glass, maxWidthFraction, markdown, collapse, shape, colors, onLinkClick, links, messageKey, expanded, onExpandedChange, tail)
}

/** La firma della R38 fino a C-6b3, senza `expanded`, `onExpandedChange` e `tail`. */
@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidUserBubble(
  text: String,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  actions: List<FluidMessageAction> = emptyList(),
  extraAccessibilityActions: List<CustomAccessibilityAction> = emptyList(),
  leading: (@Composable () -> Unit)? = null,
  attachments: (@Composable ColumnScope.() -> Unit)? = null,
  below: (@Composable () -> Unit)? = null,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  glass: Boolean = false,
  maxWidthFraction: Float = 0.86f,
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
) = FluidUserBubble(
  text, modifier, style, actions, extraAccessibilityActions, leading, attachments, below, strings, glass,
  maxWidthFraction, markdown, collapse, shape, colors, messageKey, onLinkClick, links, expanded = null,
)

@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidQueuedBubble(
  text: String,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  attachmentCount: Int = 0,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
) = FluidQueuedBubble(
  text, onCancel, modifier, attachmentCount, strings, markdown = false,
)

/**
 * Una domanda scritta mentre l'assistente lavorava, che aspetta il suo turno: la bolla della
 * domanda, piu' tenue, con sotto "In coda" e la X che la riporta nel campo. Parte da sola quando
 * l'assistente finisce. Il concetto di coda e' dell'app (un runtime che la tiene): qui c'e' solo come si vede.
 * `expanded`, `onExpandedChange` e `tail` (P-83) valgono come in [FluidUserBubble].
 */
@Composable
fun FluidQueuedBubble(
  text: String,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  attachmentCount: Int = 0,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  glass: Boolean = false,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
  expanded: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
  tail: Boolean = false,
) {
  Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
    // Conserva l'aspetto storico solo per la coda senza personalizzazioni. Un vetro,
    // la codina P-83 o una coppia di colori esplicita non deve perdere contrasto né subire ritagli dal genitore.
    val legacy = !glass && !markdown && !tail && collapse == null && shape == ContinuousCornerShape(FluidRadius.Card) &&
      colors == FluidBubbleDefaults.colors()
    FluidUserBubble(
      modifier = if (legacy) Modifier.graphicsLayer { alpha = QueuedAlpha; clip = false } else Modifier,
      text = text, strings = strings, markdown = markdown, collapse = collapse, shape = shape,
      glass = glass, colors = colors, onLinkClick = onLinkClick, links = links, messageKey = messageKey,
      expanded = expanded, onExpandedChange = onExpandedChange, tail = tail,
      attachments = if (attachmentCount <= 0) null else ({
        Text(strings.queuedAttachmentsText(attachmentCount), style = MaterialTheme.typography.labelSmall, color = colors.content)
      }),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
      FluidIcon(FluidIcons.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
      Spacer(Modifier.width(6.dp))
      Text(strings.queued, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      FluidSmallAction(FluidIcons.Close, strings.queuedRemove, onCancel)
    }
  }
}

/** La firma della R38 fino a C-6b3, senza `expanded`, `onExpandedChange` e `tail`. */
@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidQueuedBubble(
  text: String,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  attachmentCount: Int = 0,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  glass: Boolean = false,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
) = FluidQueuedBubble(
  text, onCancel, modifier, attachmentCount, strings, markdown, collapse, shape, colors, messageKey, glass,
  onLinkClick, links, expanded = null,
)

private const val QueuedAlpha = 0.6f

/**
 * Come finisce una risposta senza (o oltre) il suo testo. La stessa tabella di decisioni che
 * PampAI aveva scritta nel mezzo di `AssistantMessage`: **pura**, in [fluidOutcomeLines], perche' e' la
 * parte che si dimentica un caso (una risposta fermata a meta' che sembra tronca per un guasto).
 */
sealed interface FluidBubbleOutcome {
  /** Niente da dire: la risposta e' quella che si legge, o sta ancora arrivando. */
  data object None : FluidBubbleOutcome

  /** E' fallita; [message] e' la frase (di [FluidAssistantTexts.failure]). */
  data class Failed(val message: String) : FluidBubbleOutcome

  /** L'utente l'ha fermata. */
  data object Cancelled : FluidBubbleOutcome

  /** Il servizio ha chiuso senza scrivere niente. */
  data object Empty : FluidBubbleOutcome

  /** L'app si e' chiusa prima della fine e nessuno la sta piu' scrivendo. */
  data object Interrupted : FluidBubbleOutcome
}

/** Una riga di esito: il testo, se e' un errore, se e' la riga piccola sotto il testo. */
@Immutable
data class FluidOutcomeLine(val text: String, val error: Boolean)

/** Le due righe di esito: al posto del testo (se non c'e') e in coda ad esso (se c'e'). */
@Immutable
data class FluidOutcomeLines(val instead: FluidOutcomeLine?, val after: FluidOutcomeLine?)

/**
 * Cosa dire di un esito.
 *  - Senza testo: la frase dell'esito al suo posto (un errore in rosso, il resto in grigio).
 *  - Con testo e fallita: il testo resta e sotto, piccola e rossa, la frase dell'errore.
 *  - Con testo e fermata, a lavoro finito ([settled]): sotto, "Fermata qui" — una risposta fermata a
 *    meta' finisce a meta' frase, e senza la riga sembra tronca per un guasto.
 *  - Mentre lavora ([busy]) niente: lo dice la riga di stato.
 */
fun fluidOutcomeLines(outcome: FluidBubbleOutcome, hasText: Boolean, busy: Boolean, settled: Boolean, strings: FluidChatStrings): FluidOutcomeLines {
  if (hasText) {
    return when (outcome) {
      is FluidBubbleOutcome.Failed -> FluidOutcomeLines(null, FluidOutcomeLine(outcome.message, error = true))
      FluidBubbleOutcome.Cancelled -> FluidOutcomeLines(null, if (settled) FluidOutcomeLine(strings.cancelledHere, error = false) else null)
      else -> FluidOutcomeLines(null, null)
    }
  }
  return when (outcome) {
    is FluidBubbleOutcome.Failed -> FluidOutcomeLines(FluidOutcomeLine(outcome.message, error = true), null)
    FluidBubbleOutcome.Cancelled -> FluidOutcomeLines(FluidOutcomeLine(strings.cancelledBeforeAnswer, error = false), null)
    FluidBubbleOutcome.Empty -> if (busy) FluidOutcomeLines(null, null) else FluidOutcomeLines(FluidOutcomeLine(strings.noAnswer, error = false), null)
    FluidBubbleOutcome.Interrupted -> if (busy) FluidOutcomeLines(null, null) else FluidOutcomeLines(FluidOutcomeLine(strings.interrupted, error = false), null)
    FluidBubbleOutcome.None -> FluidOutcomeLines(null, null)
  }
}

@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAssistantBubble(
  text: String,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  streaming: Boolean = false,
  settled: Boolean = !streaming,
  contentKey: Any? = null,
  status: String? = null,
  statusError: Boolean = false,
  header: (@Composable ColumnScope.() -> Unit)? = null,
  confirmation: PendingConfirmation? = null,
  onConfirm: (Long, Boolean) -> Unit = { _, _ -> },
  outcome: FluidBubbleOutcome = FluidBubbleOutcome.None,
  busy: Boolean = streaming,
  chips: List<AnswerChip> = emptyList(),
  chipLabel: (AnswerChip) -> String = ::fluidDefaultChipLabel,
  onChip: (AnswerChip) -> Unit = {},
  switchLine: String? = null,
  actions: (@Composable RowScope.() -> Unit)? = null,
  animateSize: Boolean = streaming,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  assistantStrings: FluidAssistantStrings = FluidAssistantStrings.of(fluidLanguage()),
  markdownStyle: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  glass: Boolean = false,
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
) = FluidAssistantBubble(
  text, modifier, style, streaming, settled, contentKey, status, statusError, header, confirmation,
  onConfirm, outcome, busy, chips, chipLabel, onChip, switchLine, actions, animateSize, strings,
  assistantStrings, markdownStyle, glass, arrival, selectable = false,
)

/**
 * La risposta: testo a tutta larghezza, senza card. Una risposta chiusa in un riquadro si legge
 * come una scheda; una conversazione vuole che le parole stiano sulla pagina. Sopra, quando c'e'
 * stato del lavoro, la riga di stato ([status]) e l'eventuale traccia ([header]); sotto stanno i chip,
 * la riga del servizio che ha risposto ([switchLine]) e le azioni ([actions]), che sfumano dentro
 * a risposta finita.
 *
 * **La fine della risposta e' un movimento, non cinque.** Prima, al "fatto", la riga di stato
 * spariva di colpo, la traccia compariva, i paragrafi diventavano Markdown, la riga delle azioni
 * spuntava e la misura animata si spegneva a meta'. Qui il testo e' lo stesso nodo ([FluidMarkdown]
 * con `streaming` che torna falso), le azioni e i chip sfumano dentro, e la colonna anima la sua
 * misura finche' la risposta e' viva ([animateSize]).
 *
 * Quello che resta all'app e' il dominio: la **traccia dei passi** ([header]), le **azioni** sotto
 * ([actions]: Copia, Condividi, Rigenera con…, versioni, telemetria; `FluidSmallAction` e
 * `FluidPillAction` sono pronte), cosa e' un chip. Il testo, lo stato, l'esito li passa chi chiama
 * (da una riga su disco, da `AssistantState`: nessuno dei due e' dell'engine).
 *
 * **Una risposta nuova parte dal vuoto** (M7). Quando [contentKey] cambia, o il testo torna vuoto, la risposta di prima
 * lascia il posto alla nuova: esce sfocandosi mentre la nuova arriva, oppure sparisce di colpo se `arrival.exit` e'
 * [FluidTextExit.Cut] (una risposta rigenerata). La nuova arriva carattere per carattere dal primo, anche se il suo primo
 * pezzo e' gia' li' al primo passaggio. L'altezza segue il testo con una molla **senza ritagliarlo**: la riga nuova non
 * esce tagliata a meta' mentre la bolla si allunga, e la molla finisce anche dopo la fine della risposta.
 *
 * @param streaming il testo sta arrivando: i caratteri nuovi arrivano sfocati, uno dopo l'altro.
 * @param contentKey l'identita' del messaggio (il suo id): "e' nato adesso?" si decide al primo
 *   passaggio per messaggio, e una versione vecchia ritrovata con le frecce e' gia' letta, non si rivela.
 * @param settled il lavoro su questa risposta e' finito (azioni e chip si mostrano).
 * @param confirmation un'azione in attesa del si'.
 * @param markdownOptions le opzioni della risposta, compresi i tipi di chip dell'app durante lo stream.
 * @param selectable abilita la selezione del solo testo a lavoro concluso.
 * @param selectionActions voci aggiuntive nel menu nativo della selezione.
 * @param links falso disattiva anche gli indirizzi nudi. Prevale il valore più restrittivo fra questo e le opzioni.
 * @param onLinkClick riceve il tocco su un link attivo. Se manca lo apre il sistema.
 * @param below contenuto dell'app a risposta conclusa, ad esempio i suggerimenti di seguito. Entra ed esce come chip e azioni:
 *   sfuma, con 8 dp sopra; con Riduci movimento senza animazione (C-6b3).
 * @param arrival come arriva il testo e come esce quello di prima (M7). Di serie carattere per carattere, qualche
 *   millisecondo dietro al testo arrivato, e la risposta di prima che esce sfocandosi. Una risposta rigenerata vuole
 *   `FluidTextArrival.Streaming.copy(exit = FluidTextExit.Cut)`; un ritardo piu' lungo (`lagMillis`) lascia al Markdown
 *   il tempo di sapere che blocco e' prima che il testo compaia.
 */
@Composable
fun FluidAssistantBubble(
  text: String,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  streaming: Boolean = false,
  settled: Boolean = !streaming,
  contentKey: Any? = null,
  status: String? = null,
  statusError: Boolean = false,
  header: (@Composable ColumnScope.() -> Unit)? = null,
  confirmation: PendingConfirmation? = null,
  onConfirm: (Long, Boolean) -> Unit = { _, _ -> },
  outcome: FluidBubbleOutcome = FluidBubbleOutcome.None,
  busy: Boolean = streaming,
  chips: List<AnswerChip> = emptyList(),
  chipLabel: (AnswerChip) -> String = ::fluidDefaultChipLabel,
  onChip: (AnswerChip) -> Unit = {},
  switchLine: String? = null,
  actions: (@Composable RowScope.() -> Unit)? = null,
  animateSize: Boolean = streaming,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  assistantStrings: FluidAssistantStrings = FluidAssistantStrings.of(fluidLanguage()),
  markdownStyle: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  glass: Boolean = false,
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
  selectable: Boolean = false,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
  selectionActions: List<FluidMessageAction> = emptyList(),
  markdownOptions: FluidMarkdownOptions = FluidAssistantMarkdownOptions,
  below: (@Composable () -> Unit)? = null,
) {
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  // L'identità del testo: il messaggio, e una risposta nuova ogni volta che il testo torna vuoto (M7).
  val answer = remember { BubbleAnswer() }
  val identity = answer.identity(contentKey, text)
  // Una per risposta: se al primo passaggio il testo c'era gia' ed e' fermo (chat riaperta) e' gia' letto; se sta
  // arrivando e' nato adesso, anche quando il suo primo pezzo e' gia' qui (fino a M7 restava fermo).
  val freshStart = remember(identity) { text.isBlank() || streaming }
  // L'altezza segue il testo senza ritagliarlo (M7), e la molla finisce anche dopo la fine della risposta. La carta resta
  // un contenitore che si apre e ritaglia.
  val sizing = Modifier.fluidGrowingHeight(animate = animateSize && !reducedMotion, clip = style == FluidMessageStyle.Card)
  val lines = fluidOutcomeLines(outcome, hasText = text.isNotBlank(), busy = busy, settled = settled, strings = strings)

  @Composable
  fun Content() {
    Column(Modifier.fillMaxWidth().then(sizing)) {
      header?.invoke(this)
      if (!status.isNullOrBlank()) {
        Text(
          text = status,
          style = MaterialTheme.typography.bodyMedium,
          color = if (statusError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Medium,
          modifier = Modifier.padding(bottom = 6.dp),
        )
      }
      if (confirmation != null) {
        FluidConfirmationRow(confirmation, onConfirm = { onConfirm(confirmation.id, it) }, strings = assistantStrings, modifier = Modifier.padding(bottom = 8.dp))
      }
      val canSelect = selectable && settled && !streaming && !busy
      FluidAnswerText(identity, text, exit = if (reducedMotion) FluidTextExit.Cut else arrival.exit, peakBlurPx = answerPeakBlur(markdownStyle)) { shown, leaving, modifier ->
        FluidMarkdown(
          shown,
          modifier = if (canSelect && !leaving) modifier.messageActions(selectionActions) else modifier,
          streaming = streaming && !leaving,
          animateFirst = freshStart && !leaving,
          style = markdownStyle,
          options = if (links) markdownOptions else markdownOptions.copy(links = false),
          selectable = canSelect && !leaving,
          onLinkClick = onLinkClick,
          arrival = arrival,
        )
      }
      lines.instead?.let { OutcomeText(it) }
      lines.after?.let {
        Spacer(Modifier.height(6.dp))
        OutcomeText(it, small = true)
      }
      // I chip arrivano con il messaggio finale: sfumano dentro invece di comparire di colpo.
      AnimatedVisibility(
        visible = chips.isNotEmpty(),
        enter = if (reducedMotion) EnterTransition.None else fadeIn(FluidMotion.fadeIn()),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(FluidMotion.fadeOut()),
      ) {
        Column {
          Spacer(Modifier.height(10.dp))
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { chip -> FluidChip(label = chipLabel(chip), selected = false, onClick = { onChip(chip) }) }
          }
        }
      }
      // La riserva automatica e' accesa di default: un servizio diverso da quello scelto che risponde
      // senza dirlo e' un modello che cambia in silenzio.
      if (!switchLine.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(switchLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      // Come chip e azioni: sfuma dentro e fuori, con 8 dp sopra; con Riduci movimento compare e sparisce e basta.
      if (below != null) {
        AnimatedVisibility(
          visible = settled && !streaming,
          enter = if (reducedMotion) EnterTransition.None else fadeIn(FluidMotion.fadeIn()),
          exit = if (reducedMotion) ExitTransition.None else fadeOut(FluidMotion.fadeOut()),
        ) {
          Column {
            Spacer(Modifier.height(8.dp))
            below()
          }
        }
      }
      if (actions != null) {
        AnimatedVisibility(
          visible = settled,
          enter = if (reducedMotion) EnterTransition.None else fadeIn(FluidMotion.fadeIn()),
          exit = if (reducedMotion) ExitTransition.None else fadeOut(FluidMotion.fadeOut()),
        ) {
          Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
        }
      }
    }
  }

  if (style == FluidMessageStyle.Card) {
    FluidCard(modifier = modifier, highlighted = outcome is FluidBubbleOutcome.Failed, glass = glass) {
      Text(strings.assistantLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Spacer(Modifier.height(4.dp))
      Content()
    }
  } else {
    Box(modifier.fillMaxWidth()) { Content() }
  }
}

/**
 * L'identità del testo di una bolla (M7): il messaggio ([contentKey]) e il giro, che cresce ogni volta che il testo torna
 * vuoto (una risposta rigenerata nello stesso messaggio). Si decide in composizione, una volta per passaggio.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Modifier.messageActions(actions: List<FluidMessageAction>): Modifier {
  if (actions.isEmpty()) return this
  return appendTextContextMenuComponents {
    separator()
    actions.forEach { action ->
      item(key = action, label = action.label) {
        close()
        action.onClick()
      }
    }
  }
}

private class BubbleAnswer {
  private var key: Any? = null
  private var round = 0
  private var blank = true

  fun identity(contentKey: Any?, text: String): Any {
    if (contentKey != key) {
      key = contentKey
      round++
    } else if (text.isBlank() && !blank) {
      round++
    }
    blank = text.isBlank()
    return round
  }
}

/** La risposta che esce, finché esce. */
private class LeavingAnswer(val text: String, val id: Int) {
  val progress = Animatable(0f)
}

/**
 * Il testo di una risposta con la sua identità (M7). Quando [identity] cambia, il testo di prima non resta fermo (fino a
 * M7 il prefisso comune restava e il resto spariva in un fotogramma): con [FluidTextExit.Cut] sparisce di colpo e la
 * risposta nuova arriva sul vuoto; con [FluidTextExit.Blur] il testo di prima resta dietro, fuori dal conto
 * dell'altezza, ed esce sfocandosi ([FluidTextMotion.exitOpacity], [FluidTextMotion.exitBlur]) in
 * [FluidTextMotion.ExitMillis] mentre la nuova arriva.
 */
@Composable
private fun FluidAnswerText(
  identity: Any,
  text: String,
  exit: FluidTextExit,
  peakBlurPx: Float,
  content: @Composable (text: String, leaving: Boolean, modifier: Modifier) -> Unit,
) {
  val state = remember { AnswerTextState() }
  if (identity != state.identity) {
    if (state.identity != null && exit == FluidTextExit.Blur && state.text.isNotBlank()) {
      state.leaving.value = LeavingAnswer(state.text, state.nextId++)
    } else if (exit == FluidTextExit.Cut) {
      state.leaving.value = null
    }
    state.identity = identity
  }
  if (text.isNotBlank()) state.text = text
  val leaving = state.leaving.value
  Box {
    if (leaving != null) {
      key(leaving.id) {
        LaunchedEffect(Unit) {
          leaving.progress.animateTo(1f, tween(FluidTextMotion.ExitMillis, easing = LinearEasing))
          if (state.leaving.value === leaving) state.leaving.value = null
        }
        content(leaving.text, true, Modifier.leavingAnswer(leaving, peakBlurPx))
      }
    }
    key(identity) {
      if (text.isNotBlank()) content(text, false, Modifier)
    }
  }
}

private class AnswerTextState {
  var identity: Any? = null
  var text: String = ""
  var nextId = 0
  val leaving = mutableStateOf<LeavingAnswer?>(null)
}

/** Fuori dal conto dell'altezza (la bolla misura la risposta nuova), sfocata e trasparente come chi esce in R7. */
private fun Modifier.leavingAnswer(leaving: LeavingAnswer, peakBlurPx: Float): Modifier =
  layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placeable.width, 0) { placeable.place(0, 0) }
  }.graphicsLayer {
    val progress = leaving.progress.value
    alpha = FluidTextMotion.exitOpacity(progress, blurred = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val sigma = peakBlurPx * FluidTextMotion.exitBlur(progress)
    // Il raggio di Skia per σ: σ = 0,57735 · raggio + 0,5 (come `RevealGhost.radiusForSigma`).
    val radius = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0.5f)
    renderEffect = if (sigma >= 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
  }

/** σ massima della risposta che esce: quella dell'arrivo ([FluidTextMotion.ArrivalPeakBlur]) sul corpo del testo. */
@Composable
private fun answerPeakBlur(style: FluidMarkdownStyle): Float {
  val density = LocalDensity.current
  val size = style.body.fontSize.takeIf { it.isSpecified } ?: 16.sp
  return with(density) { size.toPx() } * FluidTextMotion.ArrivalPeakBlur * FluidTextMotion.CapHeight
}

/**
 * L'altezza che segue il contenuto con una molla, **senza ritagliarlo** se [clip] è falso (M7): `animateContentSize`
 * ritaglia ai limiti animati, e la riga nuova di una risposta usciva tagliata in orizzontale mentre la bolla si allungava.
 * Qui il contenuto si posa intero e solo l'altezza che la bolla dice a chi sta sotto segue la molla (`DampingChrome`,
 * `ResponseSnappy`, quella di prima). Con [animate] falso un cambio nuovo è subito, ma una molla già partita finisce: la
 * fine della risposta non fa saltare l'altezza a metà.
 */
private fun Modifier.fluidGrowingHeight(animate: Boolean, clip: Boolean): Modifier =
  (if (clip) this.clipToBounds() else this) then GrowingHeightElement(animate)

private data class GrowingHeightElement(val animate: Boolean) : ModifierNodeElement<GrowingHeightNode>() {
  override fun create() = GrowingHeightNode(animate)

  override fun update(node: GrowingHeightNode) {
    node.animate = animate
  }
}

private class GrowingHeightNode(var animate: Boolean) : Modifier.Node(), LayoutModifierNode {
  private var height: Animatable<Float, AnimationVector1D>? = null
  private var target = -1

  override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
    val placeable = measurable.measure(constraints)
    val wanted = placeable.height
    val current = height ?: Animatable(wanted.toFloat()).also {
      height = it
      target = wanted
    }
    val moving = current.isRunning
    if (wanted != target) {
      target = wanted
      coroutineScope.launch {
        if (animate || moving) current.animateTo(wanted.toFloat(), FluidMotion.pixels(FluidMotion.DampingChrome, FluidMotion.ResponseSnappy)) else current.snapTo(wanted.toFloat())
      }
    }
    // Senza molla (né accesa né in corsa) l'altezza è subito quella giusta, non un fotogramma dopo.
    val value = if (!animate && !moving) wanted.toFloat() else current.value
    val shown = value.roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
    return layout(placeable.width, shown) { placeable.place(0, 0) }
  }
}

@Composable
private fun OutcomeText(line: FluidOutcomeLine, small: Boolean = false) {
  Text(
    text = line.text,
    style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
    color = if (line.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidLiveBubble(
  state: AssistantState,
  pending: PendingConfirmation?,
  onConfirm: (Long, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  assistantStrings: FluidAssistantStrings = FluidAssistantStrings.of(fluidLanguage()),
  chipLabel: (AnswerChip) -> String = ::fluidDefaultChipLabel,
  onChip: (AnswerChip) -> Unit = {},
  markdownStyle: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
) = FluidLiveBubble(
  state, pending, onConfirm, modifier, style, strings, assistantStrings, chipLabel, onChip, markdownStyle,
  arrival, markdown = false,
)

/**
 * La risposta in corso quando la conversazione e' nuova e non c'e' ancora un messaggio salvato: la
 * domanda (dallo stato, finche' la riga non arriva) e sotto la riga di stato e il testo. Mostra anche
 * il testo di `Done`, `Failed` e `Cancelled`: fra la fine della risposta e il primo messaggio salvato
 * passa un fotogramma, e in quel fotogramma il testo non deve sparire.
 *
 * Tutto dallo [AssistantState]: l'app che non ha una riga su disco (ClasseViva a conversazione
 * nuova, PampAI alla prima domanda) lo mette in lista cosi'. La bolla della domanda e' la stessa che
 * [FluidUserBubble] disegnera' un attimo dopo, nello stesso posto: il cambio non si vede. Per questo `expanded`,
 * `onExpandedChange` e `tail` (P-83) valgono come in [FluidUserBubble]: passa gli stessi valori alle due.
 */
@Composable
fun FluidLiveBubble(
  state: AssistantState,
  pending: PendingConfirmation?,
  onConfirm: (Long, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  assistantStrings: FluidAssistantStrings = FluidAssistantStrings.of(fluidLanguage()),
  chipLabel: (AnswerChip) -> String = ::fluidDefaultChipLabel,
  onChip: (AnswerChip) -> Unit = {},
  markdownStyle: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  glass: Boolean = false,
  selectable: Boolean = false,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
  selectionActions: List<FluidMessageAction> = emptyList(),
  markdownOptions: FluidMarkdownOptions = FluidAssistantMarkdownOptions,
  below: (@Composable () -> Unit)? = null,
  expanded: Boolean? = null,
  onExpandedChange: ((Boolean) -> Unit)? = null,
  tail: Boolean = false,
) {
  val text = FluidAssistantTexts.bodyText(state).orEmpty()
  val question = FluidAssistantTexts.question(state)
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
    if (!question.isNullOrBlank()) FluidUserBubble(
      text = question, style = style, strings = strings, glass = glass, markdown = markdown, collapse = collapse,
      shape = shape, colors = colors, onLinkClick = onLinkClick, links = links && markdownOptions.links, messageKey = messageKey,
      expanded = expanded, onExpandedChange = onExpandedChange, tail = tail,
    )
    FluidAssistantBubble(
      text = text,
      style = style,
      streaming = state is AssistantState.Answering,
      settled = !state.isBusy,
      contentKey = "live",
      status = FluidAssistantTexts.statusLine(state, assistantStrings),
      statusError = state is AssistantState.Failed,
      confirmation = pending,
      onConfirm = onConfirm,
      busy = state.isBusy,
      chips = (state as? AssistantState.Done)?.chips.orEmpty(),
      chipLabel = chipLabel,
      onChip = onChip,
      switchLine = (state as? AssistantState.Done)?.let { FluidAssistantTexts.switchLine(it.switches, assistantStrings) },
      animateSize = true,
      strings = strings,
      assistantStrings = assistantStrings,
      markdownStyle = markdownStyle,
      arrival = arrival,
      markdownOptions = markdownOptions,
      selectable = selectable && state is AssistantState.Done,
      onLinkClick = onLinkClick,
      links = links,
      selectionActions = selectionActions,
      below = below,
    )
  }
}

/** La firma della R38 fino a C-6b3, senza `expanded`, `onExpandedChange` e `tail`. */
@Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidLiveBubble(
  state: AssistantState,
  pending: PendingConfirmation?,
  onConfirm: (Long, Boolean) -> Unit,
  modifier: Modifier = Modifier,
  style: FluidMessageStyle = FluidMessageStyle.Bubble,
  strings: FluidChatStrings = FluidChatStrings.of(fluidLanguage()),
  assistantStrings: FluidAssistantStrings = FluidAssistantStrings.of(fluidLanguage()),
  chipLabel: (AnswerChip) -> String = ::fluidDefaultChipLabel,
  onChip: (AnswerChip) -> Unit = {},
  markdownStyle: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
  markdown: Boolean = false,
  collapse: FluidBubbleCollapse? = null,
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  colors: FluidBubbleColors = FluidBubbleDefaults.colors(),
  messageKey: Any? = null,
  glass: Boolean = false,
  selectable: Boolean = false,
  onLinkClick: ((String) -> Unit)? = null,
  links: Boolean = true,
  selectionActions: List<FluidMessageAction> = emptyList(),
  markdownOptions: FluidMarkdownOptions = FluidAssistantMarkdownOptions,
  below: (@Composable () -> Unit)? = null,
) = FluidLiveBubble(
  state, pending, onConfirm, modifier, style, strings, assistantStrings, chipLabel, onChip, markdownStyle, arrival,
  markdown, collapse, shape, colors, messageKey, glass, selectable, onLinkClick, links, selectionActions,
  markdownOptions, below, expanded = null,
)

/**
 * La pagina vuota di una chat: un segno, il nome al centro e una frase sotto, e dei suggerimenti
 * toccabili. La frase e i suggerimenti li sceglie l'app (PampAI li ricava dall'ora del giorno): sono
 * dominio, e si scelgono **una volta per apertura**, non a ogni ricomposizione, che e' esattamente il
 * contrario di un saluto. In una lista passa `Modifier.fillParentMaxHeight()`.
 */
@Composable
fun FluidEmptyGreeting(
  title: String,
  greeting: String,
  suggestions: List<String>,
  onSuggestion: (String) -> Unit,
  modifier: Modifier = Modifier,
  mark: (@Composable () -> Unit)? = null,
  bottomInset: androidx.compose.ui.unit.Dp = 96.dp,
) {
  Box(
    modifier
      .fillMaxWidth()
      .padding(bottom = bottomInset),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      mark?.let {
        it()
        Spacer(Modifier.height(6.dp))
      }
      Text(title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
      Spacer(Modifier.height(8.dp))
      Text(greeting, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
      if (suggestions.isNotEmpty()) {
        Spacer(Modifier.height(24.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.padding(horizontal = 8.dp),
        ) {
          suggestions.forEach { suggestion -> FluidChip(label = suggestion, selected = false, onClick = { onSuggestion(suggestion) }) }
        }
      }
    }
  }
}
