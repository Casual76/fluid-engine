package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.acceptsTap
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentDefaults
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Search

/** La ricerca appartiene alla barra: Automatic sceglierà basso su telefono e alto su tablet (F4B.2). */
enum class FluidSearchPlacement { Automatic, TopBar, BottomBar, Principal }

/** L'app può chiedere il campo sempre visibile o il tasto iniziale, senza animarlo da sola. */
enum class FluidSearchBehavior { Automatic, AlwaysVisible, CollapseToButton }

/** Distingue ricerca e inserimento generico mantenendo un solo contratto per la DSL (piano F4B). */
enum class FluidSearchPurpose { Search, Input }

/** In alto il campo può inglobare i vicini oppure raggiungere la tastiera; il viaggio nasce in F4B.2. */
enum class FluidSearchExpansion { Automatic, StayAtTop, AboveKeyboard }

/**
 * Che cosa fa il campo dopo l'invio (F6B.6), cioè dopo aver chiamato [FluidSearchSpec.onSearch]: il tasto della
 * tastiera o il tasto «Invia» del campo.
 *
 * Un tipo a sé e non un valore nuovo di un enum di prima (piano 3.11: un valore nuovo rompe i `when` esaustivi delle app).
 */
enum class FluidSearchSubmit {
  /** Conferma e chiude: la tastiera scende e il campo torna a riposo, con la parola (la ricerca, la nota). */
  Close,

  /** Conferma e resta aperto, con la tastiera: il messaggio appena inviato, il risultato successivo di «trova». */
  StayOpen,
}

/**
 * Perché il campo di ricerca si chiude (R38 · P-56, PampAI, Pampa Mail, Pampa Archive): il motivo che
 * [FluidSearchSpec.onClose] riceve **prima** di `onActiveChange(false)`. L'app lo usa per decidere che cosa farne: la ✕ svuota
 * la ricerca e torna alla lista ([Cancel]), l'invio la tiene ([Submit]), la tastiera che scende e Indietro la lasciano
 * com'è ([KeyboardDismissed], [Back]).
 *
 * **Un tipo con i valori nel companion, non un enum** (piano 3.11, come [FluidSearchTrailing]; [FluidSearchSubmit], invece, è un
 * enum, e un valore nuovo rompe i `when` esaustivi): un motivo nuovo in futuro non rompe un `when` delle app, che da subito
 * ha il suo `else`:
 *
 * ```
 * onClose = { reason ->
 *   when (reason) {
 *     FluidSearchCloseReason.Cancel -> clearQuery()
 *     else -> Unit
 *   }
 * }
 * ```
 *
 * I motivi di oggi, ognuno chiamato **una volta sola** per chiusura:
 * - [Cancel]: il tocco sul tasto ✕ (prima di lui `onCloseClick`, M-144);
 * - [Submit]: l'invio dalla tastiera o il tasto «Invia», quando [FluidSearchSubmit.Close] chiude il campo;
 * - [KeyboardDismissed]: la tastiera scende mentre il campo è aperto (il campo che a riposo non c'è, «trova», resta aperto);
 * - [Back]: Indietro, o Esc.
 *
 * **Quando non arriva.** [FluidSearchSpec.onClose] dice come **il campo** si chiude. Se è l'app a chiuderlo (scrive
 * `active = false`), non arriva niente: l'app sa già perché. E nella ricerca principale ([FluidSearchPlacement.Principal])
 * non c'è mai [KeyboardDismissed]: la tastiera che scende non la chiude.
 *
 * È [java.io.Serializable] e torna lo stesso valore da una copia deserializzata (`readResolve`): passa in un `Bundle` e in un
 * `SavedStateHandle` come `Serializable`, e il confronto con `==` regge.
 */
@Immutable
class FluidSearchCloseReason private constructor(private val name: String) : java.io.Serializable {
  override fun toString(): String = "FluidSearchCloseReason.$name"

  /** Una copia deserializzata è il valore del companion: il confronto per identità regge. */
  private fun readResolve(): Any = when (name) {
    "Cancel" -> Cancel
    "Submit" -> Submit
    "KeyboardDismissed" -> KeyboardDismissed
    "Back" -> Back
    else -> this
  }

  companion object {
    /** Il tocco sul tasto ✕. */
    val Cancel: FluidSearchCloseReason = FluidSearchCloseReason("Cancel")

    /** L'invio, dalla tastiera o dal tasto «Invia», con un campo che si chiude dopo l'invio. */
    val Submit: FluidSearchCloseReason = FluidSearchCloseReason("Submit")

    /** La tastiera che scende mentre il campo è aperto. */
    val KeyboardDismissed: FluidSearchCloseReason = FluidSearchCloseReason("KeyboardDismissed")

    /** Indietro (il gesto, il tasto di sistema, Esc). */
    val Back: FluidSearchCloseReason = FluidSearchCloseReason("Back")
  }
}

/** Che cosa fa il tasto a destra: interno, così una faccia nuova non rompe i `when` delle app (piano 3.11). */
internal enum class FluidSearchTrailingKind { Clear, Send, Voice, Stop }

/**
 * Il tasto a destra dentro il campo (F6B.6, F6B.7).
 *
 * Il tasto è **uno solo, sulla stessa sagoma**: le sue facce si scambiano sfocate (R7) e non sono mai due tasti. Le
 * facce dipendono da questo valore e dal testo:
 * - [Clear]: il cerchio che svuota il testo e la X che chiude; la ricerca di sempre;
 * - [Send]: la X che chiude diventa «Invia» appena c'è del testo, e torna X quando il testo si svuota;
 * - [voice] (F6B.7, il composer): il microfono a campo vuoto, «Invia» appena c'è del testo; si vede anche a riposo, come
 *   in Messaggi;
 * - [stop] (F6B.7): lo stop, per esempio mentre l'assistente lavora o mentre si ascolta; l'invio della tastiera con del
 *   testo resta l'invio.
 *
 * **Un tipo con i valori nel companion, non un enum** (F6B.7, piano 3.11): era un enum in F6B.6, mai uscito in una
 * versione; le facce nuove non sono valori aggiunti a un enum pubblico, e chi scrive `FluidSearchTrailing.Clear` o
 * `FluidSearchTrailing.Send` scrive come prima.
 *
 * **Niente doppio invio.** Con un tasto che invia, l'invio a testo vuoto non fa niente; mentre [sending] lavora
 * ([FluidActionState.Working], il cambio di stato di F6B.3a) il tasto è spento; e subito dopo un invio il campo non ne
 * accetta un altro dello stesso testo, né un tocco sul tasto che sta cambiando faccia, finché la faccia nuova non si
 * legge.
 *
 * @property onVoice il microfono ([voice]): l'app avvia la dettatura.
 * @property onStop lo stop ([stop]).
 * @property sending lo stato dell'invio (F6B.3a) sulla faccia «Invia»: l'anello mentre lavora, la spunta, il fallimento.
 *   Di serie a riposo.
 * @property stopLabel il nome dello stop per TalkBack; null: «Interrompi» ([FluidSearchLabels.stop]).
 * @property stopIcon il simbolo dello stop; null: il quadrato pieno.
 * @property voiceLabel il nome del microfono per TalkBack. Null usa [FluidSearchLabels.dictate].
 */
@Immutable
class FluidSearchTrailing private constructor(
  internal val kind: FluidSearchTrailingKind,
  val onVoice: (() -> Unit)? = null,
  val onStop: (() -> Unit)? = null,
  val sending: FluidActionState = FluidActionState.Idle,
  val stopLabel: String? = null,
  val stopIcon: ImageVector? = null,
  val voiceLabel: String? = null,
) {
  override fun equals(other: Any?): Boolean = this === other || other is FluidSearchTrailing && other.kind == kind &&
    other.onVoice === onVoice && other.onStop === onStop && other.sending == sending && other.stopLabel == stopLabel &&
    other.stopIcon == stopIcon && other.voiceLabel == voiceLabel

  override fun hashCode(): Int {
    var h = kind.hashCode()
    h = 31 * h + System.identityHashCode(onVoice)
    h = 31 * h + System.identityHashCode(onStop)
    h = 31 * h + sending.hashCode()
    h = 31 * h + (stopLabel?.hashCode() ?: 0)
    h = 31 * h + (stopIcon?.hashCode() ?: 0)
    return 31 * h + (voiceLabel?.hashCode() ?: 0)
  }

  override fun toString(): String = "FluidSearchTrailing.$kind"

  companion object {
    /** Il cerchio che svuota il testo e la X che chiude: la ricerca di sempre. */
    val Clear: FluidSearchTrailing = FluidSearchTrailing(FluidSearchTrailingKind.Clear)

    /** «Invia»: con del testo la X diventa il tasto che invia, e l'invio chiama [FluidSearchSpec.onSearch]. */
    val Send: FluidSearchTrailing = FluidSearchTrailing(FluidSearchTrailingKind.Send)

    /** «Invia» con lo stato dell'invio (F6B.3a): mentre [sending] lavora il tasto è spento e mostra l'anello. */
    fun send(sending: FluidActionState): FluidSearchTrailing =
      FluidSearchTrailing(FluidSearchTrailingKind.Send, sending = sending)

    /**
     * Il tasto del composer (F6B.7): il microfono a campo vuoto ([onVoice]), «Invia» appena c'è del testo, sulla stessa
     * sagoma. C'è anche a riposo. [label] sostituisce «Dettatura» per TalkBack.
     */
    fun voice(onVoice: () -> Unit, sending: FluidActionState = FluidActionState.Idle, label: String? = null): FluidSearchTrailing =
      FluidSearchTrailing(FluidSearchTrailingKind.Voice, onVoice = onVoice, sending = sending, voiceLabel = label)

    @Deprecated("Firma della R38.", level = DeprecationLevel.HIDDEN)
    fun voice(onVoice: () -> Unit, sending: FluidActionState = FluidActionState.Idle): FluidSearchTrailing =
      voice(onVoice, sending, label = null)

    /**
     * Lo stop sulla stessa sagoma (F6B.7): l'assistente lavora, o si sta ascoltando. [label] e [icon] cambiano nome e
     * simbolo (per esempio «Zittisci» con l'altoparlante barrato).
     */
    fun stop(onStop: () -> Unit, label: String? = null, icon: ImageVector? = null): FluidSearchTrailing =
      FluidSearchTrailing(FluidSearchTrailingKind.Stop, onStop = onStop, stopLabel = label, stopIcon = icon)
  }
}

/**
 * Ciò che si disegna **attorno al vetro** del campo di un composer (F6B.7): l'alone del composer dell'assistente. Il
 * campo lo chiama a ogni disegno con la sagoma del vetro **dov'è adesso**, anche in viaggio o mentre cresce, nelle
 * coordinate della riga.
 *
 * Il disegno sta nella barra, sopra la pagina: **non entra nella cattura del vetro**, che rifrange la pagina e non la
 * barra, quindi un alone che si muove non fa ricatturare niente. Chi anima l'alone legge il suo tempo dentro il disegno
 * (non in composizione) e a riposo non chiede fotogrammi.
 */
@Stable
interface FluidComposerHalo {
  /** Dietro al vetro: dentro la sagoma il vetro lo copre, fuori sborda. [glass] è la sagoma del vetro, in px. */
  fun DrawScope.drawBehindGlass(glass: RoundRect) {}

  /** Sopra al vetro: di solito un filo sul bordo della sagoma. */
  fun DrawScope.drawOverGlass(glass: RoundRect) {}

  /**
   * Il campo dice se è aperto (col fuoco e la tastiera), a ogni cambio, anche quando la sua apertura la tiene lo schermo e
   * non l'app: un alone che si anima solo a campo attivo lo sa da qui.
   */
  fun fieldActiveChanged(active: Boolean) {}
}

/**
 * Le parti del composer dentro il campo (F6B.7, piano F6B §7), per [FluidSearchSpec.message] e
 * [FluidSearchSpec.assistant]. Il campo cresce di riga in riga fino a `maxLines` e poi scorre dentro: il bordo dalla
 * parte della tastiera resta fermo e sale quello opposto (in basso, quello alto).
 *
 * @property leading lo slot a sinistra, al posto dell'icona del preset: il «+». Sta in fondo, accanto all'ultima riga.
 * @property attachments il vassoio degli allegati, dentro il vetro e sopra il testo: cresce verso l'alto e, quando l'app
 *   lo toglie (null), il suo contenuto esce sfocato e il vetro si richiude senza spostare il bordo dalla parte della
 *   tastiera. Una fila che scorre usa [fluidComposerTrayScroll] al posto di `horizontalScroll` (F8.34b): scorre fino al
 *   bordo del vetro, come in Messaggi, e da ferma tiene il margine del vassoio.
 * @property trailing il tasto a destra a stati ([FluidSearchTrailing.voice], [FluidSearchTrailing.stop], «Invia»); null:
 *   «Invia» ([FluidSearchTrailing.Send]).
 * @property voiceLine la riga della voce, **al posto del testo**, finché c'è: l'app la dà solo mentre ascolta. Il testo
 *   esce sfocato e la riga entra sfocata (R7), poi il contrario.
 * @property beforeTrailing comando indipendente da 48 dp prima del tasto finale. A riposo la bozza mostra
 *   una riga. Quando manca lo spazio, il tasto dei comandi apre una fila temporanea nel vetro con [leading]
 *   e questo slot. In lente o a campo nascosto il comando non viene composto.
 *   Per esempio un `FluidCapsuleAction` con `size = FluidSearchFieldDefaults.ActionSize`.
 * @property halo ciò che si disegna attorno al vetro ([FluidComposerHalo]): l'alone del composer dell'assistente.
 */
@Immutable
data class FluidComposerSlots(
  val leading: (@Composable () -> Unit)? = null,
  val attachments: (@Composable () -> Unit)? = null,
  val trailing: FluidSearchTrailing? = null,
  val voiceLine: (@Composable () -> Unit)? = null,
  val halo: FluidComposerHalo? = null,
  val beforeTrailing: (@Composable () -> Unit)? = null,
) {
  // Le firme con e senza maschera dei default. I primi cinque componentN restano quelli della data class.
  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    leading: (@Composable () -> Unit)? = null, attachments: (@Composable () -> Unit)? = null,
    trailing: FluidSearchTrailing? = null, voiceLine: (@Composable () -> Unit)? = null, halo: FluidComposerHalo? = null,
  ) : this(leading, attachments, trailing, voiceLine, halo, beforeTrailing = null)

  @Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    leading: (@Composable () -> Unit)? = this.leading, attachments: (@Composable () -> Unit)? = this.attachments,
    trailing: FluidSearchTrailing? = this.trailing, voiceLine: (@Composable () -> Unit)? = this.voiceLine,
    halo: FluidComposerHalo? = this.halo,
  ): FluidComposerSlots = FluidComposerSlots(leading, attachments, trailing, voiceLine, halo, beforeTrailing)
}

/**
 * Il vassoio degli allegati del composer ([FluidComposerSlots.attachments]) visto da chi ci sta dentro (F8.27c,
 * 28/11/2026).
 */
object FluidComposerTray {
  /**
   * **Lo spazio di vetro che un elemento del vassoio vuole sopra di sé.** L'elemento mette questa riga dove deve arrivare il
   * vetro, sopra il suo bordo alto (un valore negativo: −16 dp vuol dire 16 dp di vetro sopra); il campo del composer la
   * legge dal contenuto del vassoio e ne alza il margine alto, di serie 6 dp, quanto basta. Senza la riga il vassoio è
   * quello di sempre; fra più elementi vale il più alto. La riga sale da sola dai figli ai genitori (una `Row`, uno
   * scorrevole), quindi l'app non deve fare niente. **Dalla F8.34 lo stesso margine vale ai lati** (29/11/2026): il vassoio
   * ha un margine solo, sopra, a sinistra e a destra, così un allegato sta alla stessa distanza dal bordo alto e da quello
   * di lato e il suo angolo è concentrico a quello del campo ([FieldRadius]). Una fila con [fluidComposerTrayScroll]
   * (F8.34b) tiene il margine ai lati dentro il suo scorrimento, deciso nella stessa misura; per un altro contenuto il
   * vassoio lo legge dalla misura di prima, e quando la riga compare o sparisce i lati si adeguano al fotogramma dopo.
   *
   * La usa [FluidComposerAttachment]: il bersaglio della X di una foto è un cerchio da 48 dp che sporge di
   * 16 dp sopra la foto, e oltre il bordo del vetro il campo non lascia passare il tocco. Scelta di Alessio (F8.27c, 28/11):
   * con gli allegati il campo è 10 dp più alto, così il cerchio sta tutto nel vetro.
   */
  val RoomAbove: HorizontalAlignmentLine = HorizontalAlignmentLine(::minOf)

  /**
   * **Dove finisce, a destra, quello che di un elemento del vassoio si vede** (F8.34c, 30/11/2026). Un elemento che tiene
   * dello spazio vuoto alla sua destra mette questa riga sul bordo di quello che si vede: la foto di
   * [FluidComposerAttachment], che a destra tiene 16 dp per il bersaglio della sua X. La fila di
   * [fluidComposerTrayScroll] la legge, e **alla fine della fila quel vuoto entra nel margine**: l'ultima foto si ferma a
   * 16 dp dal bordo del vetro, come la prima all'inizio. Prima i due si sommavano, e sul Tab S9 si vedevano 32 dp fra la
   * foto e il vetro. Il bersaglio della X resta nel vetro.
   *
   * Fra più elementi vale la riga più a destra. Un vuoto più largo del margine vuol dire che dopo l'elemento c'è altro (un
   * file, un tasto senza la riga) e non conta: la fila tiene il suo margine dopo l'ultimo. Senza la riga, la fila è quella
   * di sempre. Come [RoomAbove], la riga sale da sola dai figli ai genitori.
   */
  val SeenRight: VerticalAlignmentLine = VerticalAlignmentLine(::maxOf)

  /**
   * Come [SeenRight], a sinistra (F8.34c): da destra a sinistra il vuoto della X di una foto sta alla sua sinistra, e alla
   * fine della fila, che lì è a sinistra, entra nel margine. Fra più elementi vale la riga più a sinistra.
   */
  val SeenLeft: VerticalAlignmentLine = VerticalAlignmentLine(::minOf)

  /**
   * **Il raggio del campo del composer** (F8.34, scelta di Alessio del 29/11/2026): metà del campo a una riga (52 dp), cioè
   * 26 dp. Su una riga il campo è una capsula vera; quando cresce (righe di testo, una foto, un file) gli angoli restano
   * questi, come in Messaggi di iOS. Prima il campo che cresce aveva i 20 dp di `FluidTextFieldDefaults.MultilineRadius`
   * (la capsula del campo da 40) anche su una riga: un rettangolo con gli angoli arrotondati.
   *
   * Dentro il campo tutto è **concentrico** a questi angoli (raggio interno = 26 − distanza dal bordo): i tasti tondi da
   * 44 dp stanno a 4 dp dal bordo, col centro nel centro dell'angolo; il vassoio tiene lo stesso margine sopra e ai lati
   * (6 dp, la capsula da 40 di un chip; 16 con gli allegati, che lo chiedono con [RoomAbove]), e un allegato a 16 dp ha il
   * raggio 26 − 16 = 10 dp ([FluidComposerAttachmentDefaults.Radius]).
   */
  val FieldRadius: Dp = FluidSearchFieldDefaults.BarFieldHeight / 2

  /**
   * Il margine del vassoio senza richieste ([RoomAbove]), sopra e ai lati: a occhio (F6B.7, 21 novembre 2026), un quarto di
   * riga. Un chip da 40 dp a 6 dp dal bordo è concentrico alla capsula (raggio 20 = 26 − 6).
   */
  internal val BaseInset: Dp = 6.dp
}

/**
 * Il margine del vassoio in px: [base], o quanto chiede un elemento con [FluidComposerTray.RoomAbove] ([asked], negativo,
 * o `AlignmentLine.Unspecified`). Lo stesso sopra e ai lati (F8.34). Pura.
 */
internal fun fluidComposerTrayInsetPx(asked: Int, base: Int): Int =
  if (asked == AlignmentLine.Unspecified) base else maxOf(base, -asked)

/** Il segno che il contenuto del vassoio scorre fino al bordo e tiene da sé il suo margine ([fluidComposerTrayScroll]). */
internal object FluidComposerTrayEdge

private object FluidComposerTrayEdgeData : ParentDataModifier {
  override fun Density.modifyParentData(parentData: Any?): Any = FluidComposerTrayEdge
}

/**
 * Quanto del vuoto [room] che resta dopo quello che si vede, a un'estremità della fila, entra nel margine [inset], in px
 * (F8.34c): tutto, se c'è e non supera il margine; niente se è più largo, perché dopo l'elemento che ha messo la riga
 * ([FluidComposerTray.SeenRight], [FluidComposerTray.SeenLeft]) c'è altro. Pura.
 */
internal fun fluidComposerTrayRoomPx(room: Int, inset: Int): Int = if (room in 1..inset) room else 0

/**
 * Il margine dentro lo scorrimento: il contenuto si allarga di [FluidComposerTray.BaseInset], o di quanto chiede con
 * [FluidComposerTray.RoomAbove], a sinistra e a destra. Letto nella stessa misura del contenuto: niente fotogrammi a metà.
 * F8.34c: a un'estremità dove l'ultimo elemento tiene un vuoto dopo quello che si vede (la X di una foto), il vuoto entra
 * nel margine ([fluidComposerTrayRoomPx]), così quello che si vede sta al margine alle due estremità.
 */
private val FluidComposerTrayContentInset: Modifier = Modifier.layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val inset = fluidComposerTrayInsetPx(placeable[FluidComposerTray.RoomAbove], FluidComposerTray.BaseInset.roundToPx())
  val seenLeft = placeable[FluidComposerTray.SeenLeft]
  val seenRight = placeable[FluidComposerTray.SeenRight]
  val left = inset - if (seenLeft == AlignmentLine.Unspecified) 0 else fluidComposerTrayRoomPx(seenLeft, inset)
  val right = inset - if (seenRight == AlignmentLine.Unspecified) 0 else fluidComposerTrayRoomPx(placeable.width - seenRight, inset)
  // Le due estremità possono essere diverse: si posa senza specchiare (sinistra e destra sono già quelle vere).
  layout(placeable.width + left + right, placeable.height) { placeable.place(left, 0) }
}

/**
 * **La fila del vassoio che scorre fino al bordo del vetro** (F8.34b, scelta di Alessio del 29/11/2026: «come in Messaggi
 * di iOS»). Al posto di `horizontalScroll(state)` sulla `Row` degli allegati ([FluidComposerSlots.attachments]):
 *
 * ```
 * attachments = { Row(Modifier.fluidComposerTrayScroll(rememberScrollState()), horizontalArrangement = …) { … } }
 * ```
 *
 * La finestra della fila è larga quanto il vetro del campo: **mentre scorre, gli allegati arrivano fino al bordo curvo e
 * ci spariscono dietro** (li taglia la sagoma del vetro). **Da ferma la fila tiene il margine del vassoio**: il primo
 * elemento all'inizio e l'ultimo alla fine stanno a 6 dp dal bordo, o a 16 con gli allegati (quello che chiedono con
 * [FluidComposerTray.RoomAbove]), come sopra. Il margine sta dentro lo scorrimento, e si decide nella stessa misura del
 * contenuto: c'è dal primo fotogramma. Conta quello che si vede (F8.34c, 30/11/2026): se l'ultimo elemento tiene un vuoto
 * dopo di sé (la X di una foto, che lo dice con [FluidComposerTray.SeenRight]), il vuoto entra nel margine, e l'ultima
 * foto si ferma a 16 dp dal vetro come la prima, non a 32.
 *
 * Con `horizontalScroll`, com'era prima, la fila funziona lo stesso ma si ferma al margine: la finestra comincia e finisce
 * a 16 dp dal bordo, e lì il contenuto si taglia di netto; e il margine ai lati arriva un fotogramma dopo il primo
 * allegato (il vassoio lo legge dalla misura di prima).
 */
fun Modifier.fluidComposerTrayScroll(state: ScrollState, enabled: Boolean = true): Modifier =
  this.then(FluidComposerTrayEdgeData).horizontalScroll(state, enabled).then(FluidComposerTrayContentInset)

/**
 * Dichiarazione del campo, condivisa da schermata e toolbar: F4A.2 la posa, F4B.2 ne possiede il comportamento.
 *
 * Nessuna tastiera, stato interno o animazione viene avviata da questo tipo. I primi sei parametri seguono
 * il contratto del piano; i campi successivi permettono suggerimenti, ambiti in linea e inserimento generico
 * senza un secondo metodo nella DSL. Con [purpose] Input, [onSearch] è la conferma dell'inserimento.
 *
 * **I preset d'uso (F6B.6).** Le funzioni del companion danno il campo già deciso per un uso: [search], [message],
 * [note], [assistant] e [findInPage]. Ognuna sceglie l'icona, il segnaposto, il tasto a destra ([trailing]), che cosa
 * fa l'invio ([onSubmit]) e se il testo va a capo ([maxLines]); il resto si passa per nome. Chi costruisce il tipo a
 * mano, come prima di F6B.6, ha i campi nuovi ai valori di serie e lo stesso campo di prima.
 *
 * @property query il testo posseduto dall'app; il componente non ne conserva una copia privata.
 * @property onQueryChange restituisce le modifiche all'app.
 * @property placement la posizione di riposo richiesta.
 * @property behavior se partire dal campo o dal tasto.
 * @property prompt il segnaposto; null usa le parole del campo dell'engine.
 * @property onSearch la conferma della ricerca o dell'inserimento: l'invio della tastiera o il tasto «Invia».
 * @property suggestions il contenuto dei suggerimenti, disegnato dal futuro slot unico.
 * @property scopes gli ambiti, sulla riga del campo anziché su una seconda barra.
 * @property purpose ricerca oppure inserimento generico.
 * @property expansion dove va il campo attivo; Automatic delega al componente.
 * @property active lo stato di apertura posseduto dall'app.
 * @property onActiveChange la richiesta di apertura/chiusura, senza cambiare stato nel modello.
 * @property navigation (F6B.6) il contatore «3/12» e le frecce dei risultati dentro il campo aperto, come in
 *   [FluidSearchField]; null: niente. Il contatore è un'area viva per TalkBack («3 di 12»).
 * @property onSubmit (F6B.6) che cosa fa il campo dopo l'invio. Null, il valore di serie, è il comportamento di prima
 *   di F6B.6: con [onSearch] il campo resta aperto, senza [onSearch] si chiude.
 * @property maxLines (F6B.6) quante righe tiene il testo: 1 (di serie) è una riga sola che scorre di lato; di più, il
 *   testo va a capo e scorre dentro il campo. Il campo che cresce di riga in riga arriva con il composer (F6B.7).
 * @property icon (F6B.6) l'icona a sinistra, che è anche il glifo del tasto a riposo; null: la lente per
 *   [FluidSearchPurpose.Search], la matita per [FluidSearchPurpose.Input].
 * @property trailing (F6B.6) il tasto a destra del campo aperto: cancella (di serie) o invia.
 * @property showsAtRest (F6B.6) falso per un campo che a riposo non c'è, né tasto né campo, e compare solo con
 *   [active], come «trova» ([findInPage]): nasce per lente nella sua riga, non tocca la barra in alto e, quando si
 *   chiude, svanisce per lente con il contenuto sfocato. Un campo così vuole [onActiveChange].
 * @property composer (F6B.7) le parti del composer: lo slot a sinistra, il vassoio degli allegati, il tasto a destra a
 *   stati, la riga della voce e l'alone ([FluidComposerSlots]). Null: niente. Un campo con più righe ([maxLines]) o con
 *   il composer **cresce** di riga in riga: il vetro sale dal bordo opposto alla tastiera, e il piano lo segue senza
 *   viaggio (`FluidGlassAnimation.None`, la scheda del piano flottante).
 * @property tokens (F6B.8b) i gettoni dentro il campo, prima del testo: SwiftUI `searchable(text:tokens:)`. Posseduti
 *   dall'app, come [query]: il campo non ne tiene una copia. Il testo scorre dopo di loro; se non ci stanno con un po' di
 *   testo, i primi si raccolgono in un gettone «+N» (come il campo «A:» di Mail). Il campo di una riga li mostra; un campo
 *   che cresce (il composer) no.
 * @property onTokensChange (F6B.8b) i gettoni nuovi: una pillola di [filters] scelta (aggiunta in fondo), un gettone
 *   toccato o tolto col tasto «cancella» a testo vuoto (il primo colpo lo sceglie, il secondo lo toglie, come in iOS).
 *   Null: i gettoni si vedono ma non cambiano.
 * @property filters (F6B.8b) i gettoni suggeriti, SwiftUI `suggestedTokens`: una fila di pillole di vetro accanto al campo
 *   aperto (sopra il campo in basso, sotto quello in alto). La pillola scelta **diventa gettone** con un viaggio: il suo
 *   vetro vola dentro il campo e diventa il gettone, e il suo posto nella fila si richiude; il gettone tolto rifà il
 *   viaggio al contrario e torna pillola. Le pillole che sono già gettoni (stesso id) non stanno nella fila. In
 *   [FluidFilterMode.Single] un gettone della fila prende il posto dell'altro. Il preset è [FluidFilterPresets.tokens].
 * @property onCloseClick (M-144 di Pampa Mail, R36) il tocco **sul tasto ✕** che chiude il campo aperto, chiamato prima
 *   di [onActiveChange] `(false)`. Solo lì: la tastiera che scende, Indietro e l'invio chiudono il campo con il solo
 *   [onActiveChange], così l'app distingue la ✕ («svuota e torna alla lista») da una chiusura qualsiasi. Null (di serie):
 *   la ✕ chiude e basta, come prima.
 * @property onClose (R38 · P-56) il **motivo** di ogni chiusura ([FluidSearchCloseReason]: [FluidSearchCloseReason.Cancel] la
 *   ✕, [FluidSearchCloseReason.Submit] l'invio, [FluidSearchCloseReason.KeyboardDismissed] la tastiera che scende,
 *   [FluidSearchCloseReason.Back] Indietro), chiamato prima di [onActiveChange] `(false)`. Per la ✕ viene dopo [onCloseClick].
 *   Null (di serie): le chiusure sono quelle di sempre. Non arriva quando è l'app a chiudere il campo (`active = false`), e
 *   nella ricerca principale non c'è mai [FluidSearchCloseReason.KeyboardDismissed].
 */
@Stable
class FluidSearchSpec(
  query: String,
  val onQueryChange: (String) -> Unit,
  val placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
  val behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
  val prompt: String? = null,
  val onSearch: (() -> Unit)? = null,
  val suggestions: (@Composable () -> Unit)? = null,
  val scopes: (@Composable () -> Unit)? = null,
  val purpose: FluidSearchPurpose = FluidSearchPurpose.Search,
  val expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
  val active: Boolean = false,
  val onActiveChange: ((Boolean) -> Unit)? = null,
  val navigation: FluidSearchNavigation? = null,
  val onSubmit: FluidSearchSubmit? = null,
  val maxLines: Int = 1,
  val icon: ImageVector? = null,
  val trailing: FluidSearchTrailing = FluidSearchTrailing.Clear,
  val showsAtRest: Boolean = true,
  val composer: FluidComposerSlots? = null,
  val tokens: List<FluidToken> = emptyList(),
  val onTokensChange: ((List<FluidToken>) -> Unit)? = null,
  val filters: FluidFilterSet? = null,
  val onCloseClick: (() -> Unit)? = null,
  val onClose: ((FluidSearchCloseReason) -> Unit)? = null,
) {
  private val fixedQuery = query
  // Impostato soltanto sulla copia appena creata, prima di restituirla. La sorgente non si sostituisce
  // su una specifica già in uso: identità e hash restano fermi durante la digitazione.
  private var queryState: State<String>? = null

  /** Il testo attuale. Con [withQuery] solo chi lo legge osserva la bozza. */
  val query: String get() = queryState?.value ?: fixedQuery

  /**
   * R39 · P-89. Una copia che legge il testo da [state] direttamente nel campo. [onQueryChange] aggiorna lo stesso
   * stato. Una [copy] che cambia il testo torna a un valore fisso. Per cambiare la sorgente basta richiamare [withQuery].
   */
  fun withQuery(state: State<String>): FluidSearchSpec = copy(query = "").also { it.queryState = state }

  internal val hasLiveQuery: Boolean get() = queryState != null

  init {
    require(maxLines >= 1) { "maxLines deve essere almeno 1: $maxLines" }
    require(tokens.map { it.id }.toSet().size == tokens.size) { "FluidSearchSpec: gli id dei gettoni devono essere unici" }
  }

  /** La firma di prima di M-144 (R36), senza [onCloseClick]: mantenuta per la compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    query: String,
    onQueryChange: (String) -> Unit,
    placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
    behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
    prompt: String? = null,
    onSearch: (() -> Unit)? = null,
    suggestions: (@Composable () -> Unit)? = null,
    scopes: (@Composable () -> Unit)? = null,
    purpose: FluidSearchPurpose = FluidSearchPurpose.Search,
    expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
    active: Boolean = false,
    onActiveChange: ((Boolean) -> Unit)? = null,
    navigation: FluidSearchNavigation? = null,
    onSubmit: FluidSearchSubmit? = null,
    maxLines: Int = 1,
    icon: ImageVector? = null,
    trailing: FluidSearchTrailing = FluidSearchTrailing.Clear,
    showsAtRest: Boolean = true,
    composer: FluidComposerSlots? = null,
    tokens: List<FluidToken> = emptyList(),
    onTokensChange: ((List<FluidToken>) -> Unit)? = null,
    filters: FluidFilterSet? = null,
  ) : this(
    query, onQueryChange, placement, behavior, prompt, onSearch, suggestions, scopes, purpose, expansion, active,
    onActiveChange, navigation, onSubmit, maxLines, icon, trailing, showsAtRest, composer, tokens, onTokensChange, filters,
    onCloseClick = null, onClose = null,
  )

  /** La firma della R36 (M-144) con [onCloseClick] e senza [onClose]: mantenuta per la compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(
    query: String,
    onQueryChange: (String) -> Unit,
    placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
    behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
    prompt: String? = null,
    onSearch: (() -> Unit)? = null,
    suggestions: (@Composable () -> Unit)? = null,
    scopes: (@Composable () -> Unit)? = null,
    purpose: FluidSearchPurpose = FluidSearchPurpose.Search,
    expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
    active: Boolean = false,
    onActiveChange: ((Boolean) -> Unit)? = null,
    navigation: FluidSearchNavigation? = null,
    onSubmit: FluidSearchSubmit? = null,
    maxLines: Int = 1,
    icon: ImageVector? = null,
    trailing: FluidSearchTrailing = FluidSearchTrailing.Clear,
    showsAtRest: Boolean = true,
    composer: FluidComposerSlots? = null,
    tokens: List<FluidToken> = emptyList(),
    onTokensChange: ((List<FluidToken>) -> Unit)? = null,
    filters: FluidFilterSet? = null,
    onCloseClick: (() -> Unit)? = null,
  ) : this(
    query, onQueryChange, placement, behavior, prompt, onSearch, suggestions, scopes, purpose, expansion, active,
    onActiveChange, navigation, onSubmit, maxLines, icon, trailing, showsAtRest, composer, tokens, onTokensChange, filters,
    onCloseClick = onCloseClick, onClose = null,
  )

  // M-144 (R36, review): non più una `data class`. Un campo in coda a una data class cambia le firme JVM di `copy` e
  // `copy$default`, e un binario della R35 che le chiama cade (NoSuchMethodError). Qui ci sono a mano, come le scriveva
  // il compilatore, accanto a quelle di prima ([copy] nascosto): uguaglianza, hash, testo e `componentN` sono quelli di allora.
  operator fun component1(): String = query
  operator fun component2(): (String) -> Unit = onQueryChange
  operator fun component3(): FluidSearchPlacement = placement
  operator fun component4(): FluidSearchBehavior = behavior
  operator fun component5(): String? = prompt
  operator fun component6(): (() -> Unit)? = onSearch
  operator fun component7(): (@Composable () -> Unit)? = suggestions
  operator fun component8(): (@Composable () -> Unit)? = scopes
  operator fun component9(): FluidSearchPurpose = purpose
  operator fun component10(): FluidSearchExpansion = expansion
  operator fun component11(): Boolean = active
  operator fun component12(): ((Boolean) -> Unit)? = onActiveChange
  operator fun component13(): FluidSearchNavigation? = navigation
  operator fun component14(): FluidSearchSubmit? = onSubmit
  operator fun component15(): Int = maxLines
  operator fun component16(): ImageVector? = icon
  operator fun component17(): FluidSearchTrailing = trailing
  operator fun component18(): Boolean = showsAtRest
  operator fun component19(): FluidComposerSlots? = composer
  operator fun component20(): List<FluidToken> = tokens
  operator fun component21(): ((List<FluidToken>) -> Unit)? = onTokensChange
  operator fun component22(): FluidFilterSet? = filters
  operator fun component23(): (() -> Unit)? = onCloseClick
  operator fun component24(): ((FluidSearchCloseReason) -> Unit)? = onClose

  /** Una copia con i campi cambiati, come la `copy` di una data class. */
  fun copy(
    query: String = this.query,
    onQueryChange: (String) -> Unit = this.onQueryChange,
    placement: FluidSearchPlacement = this.placement,
    behavior: FluidSearchBehavior = this.behavior,
    prompt: String? = this.prompt,
    onSearch: (() -> Unit)? = this.onSearch,
    suggestions: (@Composable () -> Unit)? = this.suggestions,
    scopes: (@Composable () -> Unit)? = this.scopes,
    purpose: FluidSearchPurpose = this.purpose,
    expansion: FluidSearchExpansion = this.expansion,
    active: Boolean = this.active,
    onActiveChange: ((Boolean) -> Unit)? = this.onActiveChange,
    navigation: FluidSearchNavigation? = this.navigation,
    onSubmit: FluidSearchSubmit? = this.onSubmit,
    maxLines: Int = this.maxLines,
    icon: ImageVector? = this.icon,
    trailing: FluidSearchTrailing = this.trailing,
    showsAtRest: Boolean = this.showsAtRest,
    composer: FluidComposerSlots? = this.composer,
    tokens: List<FluidToken> = this.tokens,
    onTokensChange: ((List<FluidToken>) -> Unit)? = this.onTokensChange,
    filters: FluidFilterSet? = this.filters,
    onCloseClick: (() -> Unit)? = this.onCloseClick,
    onClose: ((FluidSearchCloseReason) -> Unit)? = this.onClose,
  ): FluidSearchSpec = FluidSearchSpec(
    query = query, onQueryChange = onQueryChange, placement = placement, behavior = behavior, prompt = prompt, onSearch = onSearch,
    suggestions = suggestions, scopes = scopes, purpose = purpose, expansion = expansion, active = active, onActiveChange = onActiveChange,
    navigation = navigation, onSubmit = onSubmit, maxLines = maxLines, icon = icon, trailing = trailing, showsAtRest = showsAtRest,
    composer = composer, tokens = tokens, onTokensChange = onTokensChange, filters = filters, onCloseClick = onCloseClick,
    onClose = onClose,
  ).also { copy -> copy.queryState = queryState?.takeIf { it.value == query } }

  /** La `copy` della R36, con [onCloseClick] e senza [onClose] (che resta quello di questa specifica): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    query: String = this.query,
    onQueryChange: (String) -> Unit = this.onQueryChange,
    placement: FluidSearchPlacement = this.placement,
    behavior: FluidSearchBehavior = this.behavior,
    prompt: String? = this.prompt,
    onSearch: (() -> Unit)? = this.onSearch,
    suggestions: (@Composable () -> Unit)? = this.suggestions,
    scopes: (@Composable () -> Unit)? = this.scopes,
    purpose: FluidSearchPurpose = this.purpose,
    expansion: FluidSearchExpansion = this.expansion,
    active: Boolean = this.active,
    onActiveChange: ((Boolean) -> Unit)? = this.onActiveChange,
    navigation: FluidSearchNavigation? = this.navigation,
    onSubmit: FluidSearchSubmit? = this.onSubmit,
    maxLines: Int = this.maxLines,
    icon: ImageVector? = this.icon,
    trailing: FluidSearchTrailing = this.trailing,
    showsAtRest: Boolean = this.showsAtRest,
    composer: FluidComposerSlots? = this.composer,
    tokens: List<FluidToken> = this.tokens,
    onTokensChange: ((List<FluidToken>) -> Unit)? = this.onTokensChange,
    filters: FluidFilterSet? = this.filters,
    onCloseClick: (() -> Unit)? = this.onCloseClick,
  ): FluidSearchSpec = FluidSearchSpec(
    query = query, onQueryChange = onQueryChange, placement = placement, behavior = behavior, prompt = prompt, onSearch = onSearch,
    suggestions = suggestions, scopes = scopes, purpose = purpose, expansion = expansion, active = active, onActiveChange = onActiveChange,
    navigation = navigation, onSubmit = onSubmit, maxLines = maxLines, icon = icon, trailing = trailing, showsAtRest = showsAtRest,
    composer = composer, tokens = tokens, onTokensChange = onTokensChange, filters = filters, onCloseClick = onCloseClick,
    onClose = this.onClose,
  )

  /** La `copy` della R35, senza [onCloseClick] (che resta quello di questa specifica): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(
    query: String = this.query,
    onQueryChange: (String) -> Unit = this.onQueryChange,
    placement: FluidSearchPlacement = this.placement,
    behavior: FluidSearchBehavior = this.behavior,
    prompt: String? = this.prompt,
    onSearch: (() -> Unit)? = this.onSearch,
    suggestions: (@Composable () -> Unit)? = this.suggestions,
    scopes: (@Composable () -> Unit)? = this.scopes,
    purpose: FluidSearchPurpose = this.purpose,
    expansion: FluidSearchExpansion = this.expansion,
    active: Boolean = this.active,
    onActiveChange: ((Boolean) -> Unit)? = this.onActiveChange,
    navigation: FluidSearchNavigation? = this.navigation,
    onSubmit: FluidSearchSubmit? = this.onSubmit,
    maxLines: Int = this.maxLines,
    icon: ImageVector? = this.icon,
    trailing: FluidSearchTrailing = this.trailing,
    showsAtRest: Boolean = this.showsAtRest,
    composer: FluidComposerSlots? = this.composer,
    tokens: List<FluidToken> = this.tokens,
    onTokensChange: ((List<FluidToken>) -> Unit)? = this.onTokensChange,
    filters: FluidFilterSet? = this.filters,
  ): FluidSearchSpec = FluidSearchSpec(
    query = query, onQueryChange = onQueryChange, placement = placement, behavior = behavior, prompt = prompt, onSearch = onSearch,
    suggestions = suggestions, scopes = scopes, purpose = purpose, expansion = expansion, active = active, onActiveChange = onActiveChange,
    navigation = navigation, onSubmit = onSubmit, maxLines = maxLines, icon = icon, trailing = trailing, showsAtRest = showsAtRest,
    composer = composer, tokens = tokens, onTokensChange = onTokensChange, filters = filters, onCloseClick = this.onCloseClick,
    onClose = this.onClose,
  )

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is FluidSearchSpec) return false
    if (queryState != other.queryState || queryState == null && fixedQuery != other.fixedQuery) return false
    if (onQueryChange != other.onQueryChange) return false
    if (placement != other.placement) return false
    if (behavior != other.behavior) return false
    if (prompt != other.prompt) return false
    if (onSearch != other.onSearch) return false
    if (suggestions != other.suggestions) return false
    if (scopes != other.scopes) return false
    if (purpose != other.purpose) return false
    if (expansion != other.expansion) return false
    if (active != other.active) return false
    if (onActiveChange != other.onActiveChange) return false
    if (navigation != other.navigation) return false
    if (onSubmit != other.onSubmit) return false
    if (maxLines != other.maxLines) return false
    if (icon != other.icon) return false
    if (trailing != other.trailing) return false
    if (showsAtRest != other.showsAtRest) return false
    if (composer != other.composer) return false
    if (tokens != other.tokens) return false
    if (onTokensChange != other.onTokensChange) return false
    if (filters != other.filters) return false
    if (onCloseClick != other.onCloseClick) return false
    if (onClose != other.onClose) return false
    return true
  }

  override fun hashCode(): Int {
    var result = queryState?.hashCode() ?: fixedQuery.hashCode()
    result = 31 * result + (onQueryChange.hashCode())
    result = 31 * result + (placement.hashCode())
    result = 31 * result + (behavior.hashCode())
    result = 31 * result + (prompt?.hashCode() ?: 0)
    result = 31 * result + (onSearch?.hashCode() ?: 0)
    result = 31 * result + (suggestions?.hashCode() ?: 0)
    result = 31 * result + (scopes?.hashCode() ?: 0)
    result = 31 * result + (purpose.hashCode())
    result = 31 * result + (expansion.hashCode())
    result = 31 * result + (active.hashCode())
    result = 31 * result + (onActiveChange?.hashCode() ?: 0)
    result = 31 * result + (navigation?.hashCode() ?: 0)
    result = 31 * result + (onSubmit?.hashCode() ?: 0)
    result = 31 * result + (maxLines.hashCode())
    result = 31 * result + (icon?.hashCode() ?: 0)
    result = 31 * result + (trailing.hashCode())
    result = 31 * result + (showsAtRest.hashCode())
    result = 31 * result + (composer?.hashCode() ?: 0)
    result = 31 * result + (tokens.hashCode())
    result = 31 * result + (onTokensChange?.hashCode() ?: 0)
    result = 31 * result + (filters?.hashCode() ?: 0)
    result = 31 * result + (onCloseClick?.hashCode() ?: 0)
    result = 31 * result + (onClose?.hashCode() ?: 0)
    return result
  }

  override fun toString(): String =
    "FluidSearchSpec(query=$query, onQueryChange=$onQueryChange, placement=$placement, behavior=$behavior, " +
      "prompt=$prompt, onSearch=$onSearch, suggestions=$suggestions, scopes=$scopes, " +
      "purpose=$purpose, expansion=$expansion, active=$active, onActiveChange=$onActiveChange, " +
      "navigation=$navigation, onSubmit=$onSubmit, maxLines=$maxLines, icon=$icon, " +
      "trailing=$trailing, showsAtRest=$showsAtRest, composer=$composer, tokens=$tokens, " +
      "onTokensChange=$onTokensChange, filters=$filters, onCloseClick=$onCloseClick, onClose=$onClose)"

  /**
   * I preset d'uso del campo (F6B.6, piano F6B §5 e §6). Le parole di serie sono quelle italiane di
   * [FluidSearchLabels]. F8.52: un preset senza `prompt` mostra la parola di `FluidLabels.search` di chi lo disegna
   * (con `FluidLabels.english()` «Find on Page», «Message»…); un `prompt` dell'app vince.
   */
  companion object {
    // F8.52: il segnaposto di serie di ogni preset è una stringa **sua** (stesso testo, oggetto diverso da ogni altro),
    // così chi disegna il campo sa che l'app non ha dato il suo e ci mette la parola della lingua di FluidLabels
    // ([fluidSearchPresetPrompt]). `prompt` resta la stessa parola italiana di prima per chi lo legge.
    internal val DefaultMessagePrompt: String = fluidSearchDefaultPrompt(FluidSearchLabels().message)
    internal val DefaultNotePrompt: String = fluidSearchDefaultPrompt(FluidSearchLabels().note)
    internal val DefaultAssistantPrompt: String = fluidSearchDefaultPrompt(FluidSearchLabels().assistant)
    internal val DefaultFindInPagePrompt: String = fluidSearchDefaultPrompt(FluidSearchLabels().findInPage)

    /**
     * La ricerca di sempre: la lente, «Cerca», il cerchio che svuota; l'invio chiama [onSearch] e **chiude**,
     * lasciando la parola nel campo a riposo. Una riga.
     *
     * Con [tokens] e [filters] (F6B.8b) è la ricerca a gettoni di SwiftUI (`searchable(text:tokens:suggestedTokens:)`):
     * le pillole di [filters] stanno accanto al campo aperto e, scelte, diventano gettoni nel campo; [onTokensChange]
     * riceve i gettoni nuovi. Il preset dei gettoni suggeriti è [FluidFilterPresets.tokens] («da: persona»).
     */
    fun search(
      query: String,
      onQueryChange: (String) -> Unit,
      prompt: String? = null,
      onSearch: (() -> Unit)? = null,
      placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
      behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
      expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
      suggestions: (@Composable () -> Unit)? = null,
      scopes: (@Composable () -> Unit)? = null,
      active: Boolean = false,
      onActiveChange: ((Boolean) -> Unit)? = null,
      tokens: List<FluidToken> = emptyList(),
      onTokensChange: ((List<FluidToken>) -> Unit)? = null,
      filters: FluidFilterSet? = null,
      /** M-144 · Il tocco sulla ✕ che chiude il campo aperto (vedi [FluidSearchSpec.onCloseClick]). */
      onCloseClick: (() -> Unit)? = null,
      /** R38 · P-56 · Il motivo di ogni chiusura (vedi [FluidSearchSpec.onClose]). */
      onClose: ((FluidSearchCloseReason) -> Unit)? = null,
    ): FluidSearchSpec = FluidSearchSpec(
      query = query, onQueryChange = onQueryChange, placement = placement, behavior = behavior, prompt = prompt,
      onSearch = onSearch, suggestions = suggestions, scopes = scopes, purpose = FluidSearchPurpose.Search,
      expansion = expansion, active = active, onActiveChange = onActiveChange,
      onSubmit = FluidSearchSubmit.Close, maxLines = 1, icon = FluidIcons.Search, trailing = FluidSearchTrailing.Clear,
      tokens = tokens, onTokensChange = onTokensChange, filters = filters, onCloseClick = onCloseClick, onClose = onClose,
    )

    /** La firma della R36 (M-144), con [onCloseClick] e senza [onClose]: mantenuta per la compatibilità binaria. */
    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun search(
      query: String,
      onQueryChange: (String) -> Unit,
      prompt: String? = null,
      onSearch: (() -> Unit)? = null,
      placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
      behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
      expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
      suggestions: (@Composable () -> Unit)? = null,
      scopes: (@Composable () -> Unit)? = null,
      active: Boolean = false,
      onActiveChange: ((Boolean) -> Unit)? = null,
      tokens: List<FluidToken> = emptyList(),
      onTokensChange: ((List<FluidToken>) -> Unit)? = null,
      filters: FluidFilterSet? = null,
      onCloseClick: (() -> Unit)? = null,
    ): FluidSearchSpec = search(
      query, onQueryChange, prompt, onSearch, placement, behavior, expansion, suggestions, scopes, active, onActiveChange,
      tokens, onTokensChange, filters, onCloseClick, onClose = null,
    )

    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun search(
      query: String,
      onQueryChange: (String) -> Unit,
      prompt: String? = null,
      onSearch: (() -> Unit)? = null,
      placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
      behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
      expansion: FluidSearchExpansion = FluidSearchExpansion.Automatic,
      suggestions: (@Composable () -> Unit)? = null,
      scopes: (@Composable () -> Unit)? = null,
      active: Boolean = false,
      onActiveChange: ((Boolean) -> Unit)? = null,
      tokens: List<FluidToken> = emptyList(),
      onTokensChange: ((List<FluidToken>) -> Unit)? = null,
      filters: FluidFilterSet? = null,
    ): FluidSearchSpec = search(
      query, onQueryChange, prompt, onSearch, placement, behavior, expansion, suggestions, scopes, active, onActiveChange,
      tokens, onTokensChange, filters, onCloseClick = null, onClose = null,
    )

    /**
     * Il campo di un messaggio: i due fumetti, «Messaggio», il tasto «Invia» che prende il posto della X appena c'è del
     * testo. L'invio chiama [onSend] e **resta aperto**, con la tastiera, pronto per il prossimo: svuotare il testo
     * dopo l'invio è dell'app. Il testo va a capo e il campo **cresce** di riga in riga fino a [maxLines], poi scorre
     * dentro (F6B.7). Di serie sta in basso, sempre visibile, e sale sopra la tastiera.
     *
     * Con [composer] (F6B.7) è il composer dentro il campo: il «+» a sinistra, gli allegati sopra il testo, il tasto a
     * destra a stati (di serie «Invia»: [FluidComposerSlots.trailing]) e la riga della voce.
     */
    fun message(
      text: String,
      onTextChange: (String) -> Unit,
      onSend: () -> Unit,
      prompt: String = DefaultMessagePrompt,
      placement: FluidSearchPlacement = FluidSearchPlacement.BottomBar,
      behavior: FluidSearchBehavior = FluidSearchBehavior.AlwaysVisible,
      expansion: FluidSearchExpansion = FluidSearchExpansion.AboveKeyboard,
      maxLines: Int = 5,
      active: Boolean = false,
      onActiveChange: ((Boolean) -> Unit)? = null,
      composer: FluidComposerSlots? = null,
    ): FluidSearchSpec = FluidSearchSpec(
      query = text, onQueryChange = onTextChange, placement = placement, behavior = behavior, prompt = prompt,
      onSearch = onSend, purpose = FluidSearchPurpose.Input, expansion = expansion, active = active,
      onActiveChange = onActiveChange, onSubmit = FluidSearchSubmit.StayOpen, maxLines = maxLines,
      icon = FluidIcons.Forum, trailing = composer?.trailing ?: FluidSearchTrailing.Send, composer = composer,
    )

    /**
     * Una nota breve: la matita, «Nota», il cerchio che svuota; «Fine» sulla tastiera chiama [onDone] e **chiude**. Il
     * testo va a capo. Di serie parte dalla barra come la ricerca e sale sopra la tastiera.
     */
    fun note(
      text: String,
      onTextChange: (String) -> Unit,
      onDone: (() -> Unit)? = null,
      prompt: String = DefaultNotePrompt,
      placement: FluidSearchPlacement = FluidSearchPlacement.Automatic,
      behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
      expansion: FluidSearchExpansion = FluidSearchExpansion.AboveKeyboard,
      maxLines: Int = 4,
      active: Boolean = false,
      // M-144 (review): niente `onCloseClick` qui. In coda avrebbe preso la lambda finale che nella R35 è [onActiveChange]
      // (`note(t, f) { … }`), e prima di lei avrebbe rotto le chiamate per posizione: una nota lo prende con `copy`.
      onActiveChange: ((Boolean) -> Unit)? = null,
    ): FluidSearchSpec = FluidSearchSpec(
      query = text, onQueryChange = onTextChange, placement = placement, behavior = behavior, prompt = prompt,
      onSearch = onDone, purpose = FluidSearchPurpose.Input, expansion = expansion, active = active,
      onActiveChange = onActiveChange, onSubmit = FluidSearchSubmit.Close, maxLines = maxLines,
      icon = FluidIcons.Edit, trailing = FluidSearchTrailing.Clear,
    )

    /**
     * Una domanda all'assistente: la scintilla, «Chiedi all'assistente», «Invia» al posto della X; l'invio chiama
     * [onAsk] e **resta aperto**, per la domanda dopo. Il testo va a capo e il campo cresce (F6B.7). Di serie sta in
     * basso e sale sopra la tastiera. Con [composer] è il composer: il composer dell'assistente, con l'alone, lo dà
     * già pieno `fluidAssistantField` di engine-ai-ui (F6B.7).
     */
    fun assistant(
      question: String,
      onQuestionChange: (String) -> Unit,
      onAsk: () -> Unit,
      prompt: String = DefaultAssistantPrompt,
      placement: FluidSearchPlacement = FluidSearchPlacement.BottomBar,
      behavior: FluidSearchBehavior = FluidSearchBehavior.Automatic,
      expansion: FluidSearchExpansion = FluidSearchExpansion.AboveKeyboard,
      maxLines: Int = 6,
      suggestions: (@Composable () -> Unit)? = null,
      active: Boolean = false,
      onActiveChange: ((Boolean) -> Unit)? = null,
      composer: FluidComposerSlots? = null,
    ): FluidSearchSpec = FluidSearchSpec(
      query = question, onQueryChange = onQuestionChange, placement = placement, behavior = behavior, prompt = prompt,
      onSearch = onAsk, suggestions = suggestions, purpose = FluidSearchPurpose.Input, expansion = expansion,
      active = active, onActiveChange = onActiveChange, onSubmit = FluidSearchSubmit.StayOpen, maxLines = maxLines,
      icon = FluidIcons.AutoAwesome, trailing = composer?.trailing ?: FluidSearchTrailing.Send, composer = composer,
    )

    /**
     * «Trova nella pagina» (SwiftUI `findNavigator(isPresented:)`, UIKit `UIFindInteraction`): la lente, «Trova nella
     * pagina», «3/12» con le frecce e il cerchio che svuota. A riposo non c'è; con [active] nasce in fondo, **sale sopra
     * la tastiera e non tocca la barra in alto**, che resta com'è (WWDC25 231). L'invio passa al risultato successivo
     * ([FluidSearchNavigation.onNext]) e resta aperto. [rememberFluidFindState] dà [navigation] per un testo semplice;
     * le app con contenuti complessi la calcolano da sé.
     */
    fun findInPage(
      query: String,
      onQueryChange: (String) -> Unit,
      navigation: FluidSearchNavigation,
      active: Boolean,
      onActiveChange: (Boolean) -> Unit,
      prompt: String = DefaultFindInPagePrompt,
      /** M-144 · Il tocco sulla ✕ che chiude il campo aperto (vedi [FluidSearchSpec.onCloseClick]). */
      onCloseClick: (() -> Unit)? = null,
      /** R38 · P-56 · Il motivo di ogni chiusura (vedi [FluidSearchSpec.onClose]). */
      onClose: ((FluidSearchCloseReason) -> Unit)? = null,
    ): FluidSearchSpec = FluidSearchSpec(
      query = query, onQueryChange = onQueryChange, placement = FluidSearchPlacement.BottomBar,
      behavior = FluidSearchBehavior.AlwaysVisible, prompt = prompt, onSearch = navigation.onNext,
      purpose = FluidSearchPurpose.Search, expansion = FluidSearchExpansion.AboveKeyboard, active = active,
      onActiveChange = onActiveChange, navigation = navigation, onSubmit = FluidSearchSubmit.StayOpen, maxLines = 1,
      icon = FluidIcons.Search, trailing = FluidSearchTrailing.Clear, showsAtRest = false, onCloseClick = onCloseClick,
      onClose = onClose,
    )

    /** La firma della R36 (M-144), con [onCloseClick] e senza [onClose]: mantenuta per la compatibilità binaria. */
    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun findInPage(
      query: String,
      onQueryChange: (String) -> Unit,
      navigation: FluidSearchNavigation,
      active: Boolean,
      onActiveChange: (Boolean) -> Unit,
      prompt: String = DefaultFindInPagePrompt,
      onCloseClick: (() -> Unit)? = null,
    ): FluidSearchSpec = findInPage(query, onQueryChange, navigation, active, onActiveChange, prompt, onCloseClick, onClose = null)

    @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
    fun findInPage(
      query: String,
      onQueryChange: (String) -> Unit,
      navigation: FluidSearchNavigation,
      active: Boolean,
      onActiveChange: (Boolean) -> Unit,
      prompt: String = DefaultFindInPagePrompt,
    ): FluidSearchSpec = findInPage(query, onQueryChange, navigation, active, onActiveChange, prompt, onCloseClick = null, onClose = null)
  }
}

/**
 * M-144 (Pampa Mail, R36) · Il tocco **sul tasto ✕** del campo aperto: prima [FluidSearchSpec.onCloseClick], perché l'app
 * sappia con certezza che è la ✕ (svuota la query e torna alla lista), poi [close], la chiusura di sempre
 * (`onActiveChange(false)`). Le altre chiusure (la tastiera che scende, Indietro, l'invio) chiamano [close] e basta.
 */
internal fun fluidSearchCloseKey(spec: FluidSearchSpec, close: () -> Unit) {
  spec.onCloseClick?.invoke()
  fluidSearchClose(spec, FluidSearchCloseReason.Cancel, close)
}

/**
 * R38 · P-56 · Ogni chiusura del campo passa da qui: dice il motivo all'app ([FluidSearchSpec.onClose], se c'è) e poi
 * chiude con [close] (`onActiveChange(false)`). Il motivo viene **prima** della chiusura, così l'app lo legge mentre lo stato
 * di prima (la parola, il campo aperto) c'è ancora.
 */
internal fun fluidSearchClose(spec: FluidSearchSpec, reason: FluidSearchCloseReason, close: () -> Unit) {
  spec.onClose?.invoke(reason)
  close()
}

/** Una copia di [word] che è un oggetto a sé: [fluidSearchPresetPrompt] la riconosce (F8.52). */
private fun fluidSearchDefaultPrompt(word: String): String = String(word.toCharArray())

/**
 * Il segnaposto di [spec] nella lingua di [words] (F8.52). Per un preset a cui l'app non ha dato il suo `prompt`, la
 * parola di [words]; altrimenti il `prompt` dell'app, o null se non c'è (chi disegna il campo mette la sua parola).
 */
internal fun fluidSearchPresetPrompt(spec: FluidSearchSpec, words: FluidSearchLabels): String? {
  val prompt = spec.prompt ?: return null
  return when {
    prompt === FluidSearchSpec.DefaultMessagePrompt -> words.message
    prompt === FluidSearchSpec.DefaultNotePrompt -> words.note
    prompt === FluidSearchSpec.DefaultAssistantPrompt -> words.assistant
    prompt === FluidSearchSpec.DefaultFindInPagePrompt -> words.findInPage
    else -> prompt
  }
}

/** L'icona a sinistra del campo e del tasto a riposo: quella del preset, o la lente e la matita di sempre. */
internal fun fluidSearchIcon(spec: FluidSearchSpec): ImageVector =
  spec.icon ?: if (spec.purpose == FluidSearchPurpose.Search) FluidIcons.Search else FluidIcons.Edit

/** Il tasto della tastiera: «Invia» col tasto a destra che invia, la lente per la ricerca, «Fine» per l'inserimento. */
internal fun fluidSearchImeAction(spec: FluidSearchSpec): ImeAction = when {
  fluidSearchSendsText(spec) -> ImeAction.Send
  spec.purpose == FluidSearchPurpose.Search -> ImeAction.Search
  else -> ImeAction.Done
}

/**
 * Vero se il tasto a destra è di un campo che **invia** il suo testo ([FluidSearchTrailing.Send], [voice]
 * [FluidSearchTrailing.voice], [stop][FluidSearchTrailing.stop]): l'invio a testo vuoto non fa niente e un invio non si
 * ripete (F6B.7).
 */
internal fun fluidSearchSendsText(spec: FluidSearchSpec): Boolean = spec.trailing.kind != FluidSearchTrailingKind.Clear

/**
 * Vero se il campo **cresce** di riga in riga (F6B.7): più di una riga, o le parti del composer. Un campo di una riga
 * senza composer resta quello di F6B.6, al pixel.
 */
internal fun fluidSearchGrows(spec: FluidSearchSpec): Boolean = spec.maxLines > 1 || spec.composer != null

/**
 * Quanto il vetro del campo che cresce supera la sua riga, in px (F6B.7): l'altezza naturale del contenuto (il vassoio
 * degli allegati e le righe del testo, al più `maxLines`) meno quella della riga. Mai negativo; zero per un campo chiuso
 * in una lente o assente.
 */
internal fun fluidSearchFieldExtraPx(contentPx: Int, rowPx: Int, compact: Boolean): Int =
  if (compact) 0 else (contentPx - rowPx).coerceAtLeast(0)

/**
 * L'altezza naturale del contenuto del campo che cresce, in px (F6B.7): la regola del suo layout. Il testo sta fra due
 * margini di [padPx] e tiene [lines] righe alte [linePx], al più [maxLines]: oltre,
 * scorre dentro e il campo non cresce più. Mai meno della riga ([rowPx], 40 dp). Sopra, il vassoio degli allegati
 * ([trayPx], zero senza). Pura: la usano le prove e le tracce del banco; il campo la ottiene dal layout. I margini del
 * campo vero, dalla F8.34, mettono il centro della riga del testo su quella dei tasti: (52 − 23) / 2 = 14,5 dp col testo di
 * serie (`toolbarSearchTextLine`); le tracce di F6B.7 del banco tengono gli 8 dp del campo di testo di allora.
 */
internal fun fluidSearchFieldContentPx(lines: Int, maxLines: Int, linePx: Int, rowPx: Int, padPx: Int, trayPx: Int = 0): Int =
  maxOf(rowPx, 2 * padPx + lines.coerceIn(1, maxOf(1, maxLines)) * linePx) + trayPx.coerceAtLeast(0)

/** Vero se dopo l'invio il campo si chiude: [FluidSearchSpec.onSubmit], o senza la regola di prima di F6B.6. */
internal fun fluidSearchClosesOnSubmit(spec: FluidSearchSpec): Boolean = when (spec.onSubmit) {
  FluidSearchSubmit.Close -> true
  FluidSearchSubmit.StayOpen -> false
  null -> spec.onSearch == null
}

/**
 * Vero se il tasto a destra mostra «Invia»: un tasto che invia ([FluidSearchTrailing.Send] o il microfono del composer)
 * e qualcosa da inviare. A testo vuoto c'è la X o il microfono.
 */
internal fun fluidSearchCanSend(spec: FluidSearchSpec): Boolean =
  (spec.trailing.kind == FluidSearchTrailingKind.Send || spec.trailing.kind == FluidSearchTrailingKind.Voice) &&
    spec.query.isNotBlank()

/**
 * Vero se l'invio può partire adesso (F6B.7): un campo che invia ha del testo, e il suo invio non sta già lavorando
 * ([FluidSearchTrailing.sending], F6B.3a). Un campo che non invia (la ricerca, «trova») conferma sempre.
 */
internal fun fluidSearchSubmittable(spec: FluidSearchSpec): Boolean =
  !fluidSearchSendsText(spec) || spec.query.isNotBlank() && spec.trailing.sending.acceptsTap

/**
 * L'invio, dalla tastiera o dal tasto «Invia»: chiama [FluidSearchSpec.onSearch] e poi chiude se [onSubmit][FluidSearchSpec.onSubmit]
 * lo dice. Col tasto a destra che invia, a testo vuoto o con l'invio che lavora non succede niente (non si manda un
 * messaggio vuoto, né due volte lo stesso).
 */
internal fun fluidSearchSubmit(spec: FluidSearchSpec, close: () -> Unit) {
  if (!fluidSearchSubmittable(spec)) return
  spec.onSearch?.invoke()
  if (fluidSearchClosesOnSubmit(spec)) fluidSearchClose(spec, FluidSearchCloseReason.Submit, close)
}

/**
 * Il cancello dell'invio del campo che invia (F6B.7, «senza doppio invio»): subito dopo un invio il campo non ne accetta
 * un altro **dello stesso testo**, né un tocco sul tasto a destra, per [windowMs]: il tempo in cui la faccia del tasto
 * cambia (da «Invia» al microfono, a testo svuotato) e non si legge ancora. Così un doppio tocco su «Invia» non manda due
 * volte il messaggio e non avvia la dettatura col secondo tocco. Un testo diverso passa subito.
 *
 * Di serie [windowMs] è lo scambio sfocato del contenuto fino alla faccia nuova piena
 * ([GlassContentDefaults.DurationMs] × [GlassContentDefaults.EnterEnd], 345 ms; R7, fiducia alta sul tempo dello scambio).
 */
@Stable
internal class FluidSearchSubmitGate(
  private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
  private val windowMs: Long = FluidSearchSubmitGateMs,
) {
  private var lastAt = Long.MIN_VALUE / 2
  private var lastText: String? = null

  /** Vero se l'invio di [text] può partire, e allora lo segna. */
  fun trySubmit(text: String): Boolean {
    val now = clockMs()
    if (text == lastText && now - lastAt < windowMs) return false
    lastAt = now
    lastText = text
    return true
  }

  /** Vero se il tasto a destra risponde a un tocco: non nella finestra dopo un invio. */
  fun tapAllowed(): Boolean = clockMs() - lastAt >= windowMs
}

/** La finestra del cancello: lo scambio sfocato fino alla faccia nuova piena (R7). */
internal val FluidSearchSubmitGateMs: Long =
  kotlin.math.round(GlassContentDefaults.DurationMs * GlassContentDefaults.EnterEnd).toLong()
