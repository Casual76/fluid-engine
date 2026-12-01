package dev.antigravity.fluidengine.richtext

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Da dove viene l'ultima modifica del documento: serve a un'app che salva di continuo per distinguere
 * cio' che l'utente ha scritto da cio' che ha messo lei (una firma, un testo generato) o dall'annulla.
 * **Puo' crescere**: niente `when` esaustivi senza `else`.
 */
enum class FluidRichTextChangeSource {
  /** Tastiera, IME, correzione automatica, dettatura: testo scritto o cancellato. */
  Typing,

  /** Uno stile messo o tolto (barra, scorciatoia, a capo che esce da un elenco). */
  Formatting,

  /** Incollato dagli appunti. */
  Paste,

  /** Dal codice dell'app ([FluidRichTextState.setDocument], [FluidRichTextState.replace]…). */
  Program,

  /** Annulla o ripeti. */
  History,
}

/**
 * Lo stato di un [FluidRichTextEditor]: il documento, il cursore, la cronologia per annullare, e cosa
 * mostra la barra di formattazione.
 *
 * **Chi lo possiede.** L'app, con [rememberFluidRichTextState]: sopravvive alla rotazione e alla morte
 * del processo (documento e selezione, lo stile scelto col cursore fermo e non ancora scritto, il foglio
 * del link aperto con cio' che vi si sta scrivendo; non la cronologia), e lo passa all'editor e alla barra, che
 * possono stare in due punti diversi dell'albero (l'editor nella pagina, la barra nell'overlay sopra la
 * tastiera).
 *
 * **Salvare di continuo.** [revision] cresce a ogni modifica del documento ed e' stato di Compose:
 * `snapshotFlow { state.revision }` e' il modo economico di sapere che c'e' qualcosa da salvare, senza
 * confrontare documenti; [document] e' immutabile e si legge in O(1). [lastChangeSource] dice chi ha
 * fatto l'ultima modifica. Il salvataggio vero (una bozza su disco) e' dell'app: lo stato salvato da
 * Android (`rememberSaveable`) serve a ricreare la schermata, non e' una garanzia contro la perdita di
 * testo. Il valore che il `Saver` restituisce, scritto in un `Parcel` con `writeValue`, pesa al massimo
 * 256 KB. Se lo stato completo supera il tetto, il foglio del link con le sue bozze viene escluso per
 * primo, poi lo stile in sospeso. Se il documento da solo supera il tetto in byte o [MaxSavedLength]
 * caratteri, l'app lo riapre dalla sua bozza su disco.
 *
 * **Modificarlo dal codice.** [setDocument], [replace], [insert], [replaceSelection] (una firma, il
 * risultato di un assistente), i comandi della barra ([toggle], [toggleList], [toggleQuote],
 * [increaseIndent], [decreaseIndent], [setLink], [removeLink]) e [undo]/[redo]: ogni modifica si annulla. Il testo non si cambia in altro modo: lo
 * stato del campo di testo sotto e' privato, cosi' testo e stili non possono divergere.
 */
@Stable
class FluidRichTextState(
  initial: FluidRichTextDocument = FluidRichTextDocument.Empty,
  initialSelection: TextRange = TextRange(initial.text.length),
) {
  internal val textFieldState: TextFieldState = TextFieldState(
    initial.text,
    initialSelection.clampTo(initial.text.length),
  )

  private var documentState by mutableStateOf(initial)

  /** Il documento com'e' adesso. */
  val document: FluidRichTextDocument get() = documentState

  /** Il cursore, o la selezione (`start` puo' essere dopo `end` se si e' selezionato all'indietro). */
  val selection: TextRange get() = textFieldState.selection

  /**
   * La parola che la tastiera sta ancora componendo (sottolineata da Gboard mentre si scrive o si
   * detta), o null. Un'app non deve sostituire il testo li' dentro: la tastiera la riscriverebbe.
   */
  val composition: TextRange? get() = textFieldState.composition

  /** Cresce di uno a ogni modifica del documento (testo o stile). Per salvare di continuo. */
  var revision: Long by mutableLongStateOf(0L)
    private set

  /** Chi ha fatto l'ultima modifica. */
  var lastChangeSource: FluidRichTextChangeSource by mutableStateOf(FluidRichTextChangeSource.Program)
    private set

  internal var pending: PendingFormat? by mutableStateOf(null)

  private val formatState = derivedStateOf { documentState.formatFor(textFieldState.selection, pending) }

  /** Cosa e' acceso al cursore o su tutta la selezione: vedi [FluidRichTextFormat]. */
  val format: FluidRichTextFormat get() = formatState.value

  /** Vero mentre l'editor ha il fuoco (la tastiera e' sua). */
  var isFocused: Boolean by mutableStateOf(false)
    internal set

  /**
   * Il tasto «Aa»: vero quando l'utente ha chiesto la barra di formattazione anche senza selezione.
   * Lo cambiano [FluidRichTextFormatButton] e il primo tasto della barra; un'app puo' scriverlo.
   */
  var isFormattingRequested: Boolean by mutableStateOf(false)

  internal var isEditable: Boolean by mutableStateOf(true)

  /** Vero quando la barra di formattazione deve stare sopra la tastiera: editor col fuoco e una selezione, o «Aa». */
  val isFormattingBarVisible: Boolean
    get() = isEditable && isFocused && (isFormattingRequested || !textFieldState.selection.collapsed)

  /**
   * Il bordo alto della barra di formattazione, in pixel nelle coordinate della radice di Compose (le
   * stesse per barra ed editor, e ferme anche quando Android sposta la finestra per la tastiera); `NaN` finche'
   * nessuna [FluidRichTextToolbar] con questo stato e' in composizione. Lo scrive la barra e lo legge
   * l'editor, che con la barra in scena porta la riga del cursore sopra di lei ([CaretBarAvoidance]):
   * barra ed editor stanno in due punti diversi dell'albero e questo stato e' l'unica cosa che condividono.
   * Vale solo mentre [isFormattingBarVisible] e' vero (una barra nascosta non ha un posto).
   */
  internal var formattingBarTop: Float by mutableFloatStateOf(Float.NaN)

  /** Il link che si sta modificando nel foglio della barra: null quando il foglio e' chiuso. */
  internal var linkRequest: FluidRichTextLinkRequest? by mutableStateOf(null)

  /**
   * Il testo e l'indirizzo che si stanno scrivendo nel foglio del link. Stanno qui e non nel foglio perche'
   * resistano alla rotazione con lui quando il [Saver] ha spazio per il foglio.
   */
  internal var linkDraftText: String by mutableStateOf("")
  internal var linkDraftAddress: String by mutableStateOf("")

  internal val focusRequester: FocusRequester = FocusRequester()

  /**
   * L'ultima selezione non vuota, col documento di quel momento: quando il campo copia o taglia, la
   * selezione puo' essere gia' chiusa (o il testo gia' tolto) prima che gli appunti vengano scritti, e
   * l'HTML della copia si ricava da qui. Il documento e' immutabile: tenerlo costa un riferimento.
   */
  internal var lastSelection: Pair<FluidRichTextDocument, TextRange>? = null

  /** Chiede il fuoco per l'editor (e quindi la tastiera). Senza un editor in scena non fa niente. */
  fun requestFocus() {
    runCatching { focusRequester.requestFocus() }
  }

  // --- cronologia ----------------------------------------------------------------------------------

  private class Snapshot(val document: FluidRichTextDocument, val selection: TextRange)

  private enum class UnitKind { Typing, Deleting, Other }

  private val undoStack = ArrayDeque<Snapshot>()
  private val redoStack = ArrayDeque<Snapshot>()
  private var undoCount by mutableIntStateOf(0)
  private var redoCount by mutableIntStateOf(0)
  private var openUnit: UnitKind? = null
  private var selectionAfterInput: TextRange? = null

  /** Vero se c'e' qualcosa da annullare. */
  val canUndo: Boolean get() = undoCount > 0

  /** Vero se c'e' qualcosa da ripetere. */
  val canRedo: Boolean get() = redoCount > 0

  private fun record(kind: UnitKind, selectionBefore: TextRange) {
    // Le lettere di una parola sono un passo solo: annullare toglie la parola, non una lettera. Si
    // chiude il passo a fine parola, quando cambia il tipo (scrivere/cancellare) o se il cursore si e'
    // spostato da dove l'aveva lasciato l'ultima modifica.
    val coalesce = kind != UnitKind.Other && kind == openUnit && selectionAfterInput == selectionBefore
    if (!coalesce) {
      undoStack.addLast(Snapshot(documentState, selectionBefore))
      while (undoStack.size > MaxHistory) undoStack.removeFirst()
    }
    openUnit = if (kind == UnitKind.Other) null else kind
    redoStack.clear()
    syncCounts()
  }

  private fun syncCounts() {
    undoCount = undoStack.size
    redoCount = redoStack.size
  }

  /** Annulla l'ultimo passo (una parola, uno stile, un incolla, un inserimento dal codice). */
  fun undo() {
    val snapshot = undoStack.removeLastOrNull() ?: return
    redoStack.addLast(Snapshot(documentState, selection))
    openUnit = null
    syncCounts()
    apply(snapshot.document, snapshot.selection, FluidRichTextChangeSource.History)
  }

  /** Ripete l'ultimo passo annullato. */
  fun redo() {
    val snapshot = redoStack.removeLastOrNull() ?: return
    undoStack.addLast(Snapshot(documentState, selection))
    openUnit = null
    syncCounts()
    apply(snapshot.document, snapshot.selection, FluidRichTextChangeSource.History)
  }

  /** Dimentica la cronologia (per esempio dopo aver aperto una bozza: non si annulla l'apertura). */
  fun clearHistory() {
    undoStack.clear()
    redoStack.clear()
    openUnit = null
    syncCounts()
  }

  // --- modifiche dal codice ------------------------------------------------------------------------

  /**
   * Sostituisce tutto il documento (una bozza riaperta, un testo generato accettato). Si annulla, a meno
   * che subito dopo l'app chiami [clearHistory]. Il cursore va dove dice [selection], di serie in fondo.
   */
  fun setDocument(document: FluidRichTextDocument, selection: TextRange = TextRange(document.text.length)) {
    commit(document, selection, FluidRichTextChangeSource.Program)
  }

  /**
   * Sostituisce `[start, end)` con [fragment], paragrafi e stili compresi, e mette il cursore dopo il
   * frammento. E' il modo di inserire o rimpiazzare un blocco noto: l'app sa dov'e' (cerca nel
   * [FluidRichTextDocument.text]) e lo sostituisce.
   */
  fun replace(start: Int, end: Int, fragment: FluidRichTextDocument) {
    val length = documentState.text.length
    val from = minOf(start, end).coerceIn(0, length)
    val to = maxOf(start, end).coerceIn(0, length)
    commit(documentState.replaceWith(from, to, fragment), TextRange(from + fragment.text.length), FluidRichTextChangeSource.Program)
  }

  /** Inserisce [fragment] in [offset]. */
  fun insert(offset: Int, fragment: FluidRichTextDocument) = replace(offset, offset, fragment)

  /** Mette [fragment] al posto della selezione (o al cursore). */
  fun replaceSelection(fragment: FluidRichTextDocument) = replace(selection.min, selection.max, fragment)

  internal fun paste(fragment: FluidRichTextDocument) {
    // Un frammento senza testo (un HTML con la sola immagine) non incolla niente: la selezione resta (R4).
    if (fragment.text.isEmpty()) return
    val from = selection.min
    val to = selection.max
    commit(documentState.replaceWith(from, to, fragment), TextRange(from + fragment.text.length), FluidRichTextChangeSource.Paste)
  }

  /**
   * Incolla un frammento che costa leggere (un HTML grande): [read] gira su [worker], fuori dal thread
   * principale, e il frammento entra (sul thread di [scope]) solo se documento e selezione sono ancora
   * quelli del momento dell'incolla. Se nel frattempo la persona ha scritto o spostato il cursore, la
   * lettura si butta: incollare li' sarebbe incollare nel posto sbagliato. R2, difetto 51.
   */
  internal fun pasteInBackground(scope: CoroutineScope, worker: CoroutineContext, read: () -> FluidRichTextDocument): Job {
    val documentAtPaste = documentState
    val selectionAtPaste = selection
    return scope.launch {
      val fragment = withContext(worker) { read() }
      if (documentState === documentAtPaste && selection == selectionAtPaste) paste(fragment)
    }
  }

  internal fun pastePlain(text: String) {
    val from = selection.min
    val to = selection.max
    val clean = normalizeEditorText(text)
    val format = pending?.takeIf { it.offset == from && from == to }?.format ?: documentState.typingFormatAt(from)
    commit(documentState.replaceText(from, to, clean, format), TextRange(from + clean.length), FluidRichTextChangeSource.Paste)
  }

  internal fun forceReconcile(fieldText: String) {
    documentState = documentState.reconcile(fieldText)
    bump(FluidRichTextChangeSource.Typing)
  }

  /** Sposta il cursore o la selezione. */
  fun select(selection: TextRange) {
    val length = documentState.text.length
    textFieldState.edit { this.selection = selection.clampTo(length) }
  }

  /** Il pezzo selezionato, con i suoi stili. Vuoto senza selezione. */
  fun selectedDocument(): FluidRichTextDocument = documentState.slice(selection.min, selection.max)

  // --- comandi della barra -------------------------------------------------------------------------

  /**
   * Accende o spegne [style]. Con una selezione vale per tutta (se era acceso su tutta si spegne,
   * altrimenti si accende su tutta); col cursore fermo vale per cio' che si scrivera' da li'.
   */
  fun toggle(style: FluidRichTextInlineStyle) {
    val current = selection
    if (current.collapsed) {
      val base = pending?.takeIf { it.offset == current.start }?.format ?: documentState.typingFormatAt(current.start)
      pending = PendingFormat(current.start, base.with(style, !base.has(style)))
      return
    }
    val on = !documentState.allInline(current.min, current.max) { it.has(style) }
    commit(documentState.mapInline(current.min, current.max) { it.with(style, on) }, null, FluidRichTextChangeSource.Formatting)
  }

  /**
   * Mette o toglie l'elenco [kind] ai paragrafi toccati dalla selezione.
   *
   * Se sono gia' tutti voci di un elenco [kind] (a qualunque livello) escono dagli elenchi: tornano
   * paragrafi, dentro le citazioni che avevano. Altrimenti diventano voci [kind]: una voce di un elenco
   * dell'altro tipo cambia tipo restando al suo livello, un paragrafo (anche citato) diventa una voce li'
   * dove sta.
   */
  fun toggleList(kind: FluidRichTextListKind) {
    val (first, last) = selectedParagraphs()
    val all = (first..last).all { documentState.paragraphStyles[it].list == kind }
    commit(
      documentState.mapParagraphs(first, last) { if (all) it.withoutList() else it.withList(kind) },
      null,
      FluidRichTextChangeSource.Formatting,
    )
  }

  /**
   * Mette o toglie la citazione ai paragrafi toccati dalla selezione: se stanno gia' tutti in una
   * citazione ne escono del tutto (anche dalle citazioni annidate; gli elenchi restano), altrimenti chi
   * non c'era entra in una citazione che lo contiene tutto (elenchi e sotto-elenchi compresi).
   */
  fun toggleQuote() {
    val (first, last) = selectedParagraphs()
    val all = (first..last).all { documentState.paragraphStyles[it].quote }
    commit(
      documentState.mapParagraphs(first, last) { if (all) it.withoutQuotes() else if (it.quote) it else it.wrappedInQuote() },
      null,
      FluidRichTextChangeSource.Formatting,
    )
  }

  /**
   * Aumenta di un livello il rientro dei paragrafi toccati che ne hanno uno: una voce diventa la voce di
   * un sotto-elenco dello stesso tipo (la numerazione riparte), un paragrafo citato una citazione nella
   * citazione. I paragrafi normali e quelli gia' a [FluidRichTextParagraphStyle.MaxDepth] restano dove
   * sono. Si annulla in un passo. Il tasto della barra e Tab da una tastiera fisica fanno questo; se non
   * cambierebbe niente ([FluidRichTextFormat.canIncreaseIndent] falso) non fa niente.
   */
  fun increaseIndent() {
    val (first, last) = selectedParagraphs()
    commit(documentState.mapParagraphs(first, last) { it.indented() }, null, FluidRichTextChangeSource.Formatting)
  }

  /**
   * Diminuisce di un livello il rientro dei paragrafi toccati: una voce di un sotto-elenco torna voce
   * dell'elenco sopra, una voce di primo livello torna paragrafo, una citazione annidata torna citazione
   * semplice, un paragrafo citato esce dalla citazione. Il tasto della barra e Maiusc+Tab.
   */
  fun decreaseIndent() {
    val (first, last) = selectedParagraphs()
    commit(documentState.mapParagraphs(first, last) { it.outdented() }, null, FluidRichTextChangeSource.Formatting)
  }

  /**
   * Fa della selezione un link a [url] (completato con [FluidRichTextLinks.fromUserInput]: `esempio.it`
   * va bene). Col cursore dentro un link ne cambia l'indirizzo; col cursore fermo altrove inserisce
   * [text] (o l'indirizzo) come link. Con [text] diverso dal testo attuale lo sostituisce, se la selezione
   * sta in un paragrafo solo: su piu' paragrafi il testo resta com'e' e diventa tutto link (sostituirlo
   * fonderebbe i paragrafi; anche il foglio del link, li', non offre il campo del testo).
   *
   * @return falso, senza cambiare niente, se l'indirizzo non e' sicuro (`javascript:`, vuoto…).
   */
  fun setLink(url: String, text: String? = null): Boolean {
    val safe = FluidRichTextLinks.fromUserInput(url) ?: return false
    val range = linkTargetRange()
    applyLink(range, safe, text)
    return true
  }

  /** Toglie il link dalla selezione, o dal link che il cursore tocca. Il testo resta. */
  fun removeLink() {
    val current = selection
    val range = if (current.collapsed) documentState.linkRangeAt(current.start) ?: return else TextRange(current.min, current.max)
    commit(documentState.mapInline(range.min, range.max) { it.copy(link = null) }, null, FluidRichTextChangeSource.Formatting)
  }

  internal fun linkTargetRange(): TextRange {
    val current = selection
    if (!current.collapsed) return TextRange(current.min, current.max)
    return documentState.linkRangeAt(current.start) ?: TextRange(current.start)
  }

  internal fun applyLink(range: TextRange, safeUrl: String, text: String?) {
    val doc = documentState
    val currentText = doc.text.substring(range.min, range.max)
    val wantedText = text?.let { normalizeEditorText(it).replace('\n', ' ') }?.takeIf { it.isNotEmpty() }
    val result: FluidRichTextDocument
    val end: Int
    // Il testo si sostituisce solo in un paragrafo: e' il limite scritto in [setLink] (R2), un punto solo.
    val replacesText = wantedText != null && wantedText != currentText && !currentText.contains('\n')
    if (range.collapsed || replacesText) {
      val shown = wantedText ?: FluidRichTextLinks.displayText(safeUrl)
      val base = if (range.collapsed) doc.typingFormatAt(range.min) else doc.formatAt(range.min)
      result = doc.replaceText(range.min, range.max, shown, base.copy(link = safeUrl))
      end = range.min + shown.length
    } else {
      result = doc.mapInline(range.min, range.max) { it.copy(link = safeUrl) }
      end = range.max
    }
    commit(result, TextRange(end), FluidRichTextChangeSource.Formatting)
  }

  /** Apre il foglio del link della barra sulla selezione (o sul link al cursore). */
  internal fun openLinkEditor() {
    val range = linkTargetRange()
    val doc = documentState
    val text = doc.text.substring(range.min, range.max)
    val url = if (range.collapsed) null else doc.allInline(range.min, range.max) { it.link != null }.let {
      if (it) doc.formatAt(range.min).link else null
    }
    val request = FluidRichTextLinkRequest(range, text, url ?: "", canEditText = !text.contains('\n'))
    // Un indirizzo di posta o un numero si mostrano come li si scrive; un indirizzo web intero.
    linkDraftText = request.text
    linkDraftAddress = request.url.let { if (it.startsWith("http")) it else FluidRichTextLinks.displayText(it) }
    linkRequest = request
  }

  /**
   * Vero se il foglio del link [request] parla ancora del documento di adesso: l'intervallo sta nel testo e
   * il testo li' e' ancora quello di quando il foglio si e' aperto. Se l'app ha cambiato il documento da
   * codice col foglio aperto (una sincronizzazione, un ripristino) il foglio non applica niente e si chiude:
   * prima la conferma cadeva fuori dal testo, o metteva il link sulle parole sbagliate (R2, difetto 53).
   */
  internal fun isLinkRequestCurrent(request: FluidRichTextLinkRequest): Boolean {
    val text = documentState.text
    val range = request.range
    return range.min >= 0 && range.max <= text.length && range.length == request.text.length &&
      text.regionMatches(range.min, request.text, 0, request.text.length)
  }

  /** I paragrafi toccati dalla selezione, come intervallo semiaperto: vedi [selectedParagraphRange]. */
  private fun selectedParagraphs(): Pair<Int, Int> {
    val current = selection
    return documentState.selectedParagraphRange(current.min, current.max)
  }

  // --- tastiera ------------------------------------------------------------------------------------

  /**
   * «Cancella» con il cursore all'inizio del primo paragrafo: non c'e' niente da cancellare, quindi la
   * tastiera non manda una modifica, ma una voce di elenco li' deve poter tornare paragrafo. Ritorna
   * vero se ha tolto uno stile.
   */
  internal fun backspaceAtStart(): Boolean {
    val current = selection
    if (!current.collapsed) return false
    val paragraph = documentState.paragraphIndexAt(current.start)
    if (current.start != documentState.paragraphStart(paragraph) || paragraph != 0) return false
    val style = documentState.paragraphStyles[paragraph]
    if (style.depth == 0) return false
    commit(documentState.mapParagraphs(paragraph, paragraph) { it.outdented() }, null, FluidRichTextChangeSource.Formatting)
    return true
  }

  /** La trasformazione che vede ogni modifica della tastiera e la riporta sul documento. */
  internal val inputTransformation: InputTransformation = object : InputTransformation {
    override fun TextFieldBuffer.transformInput() = onUserInput(this)
  }

  @OptIn(ExperimentalFoundationApi::class)
  private fun onUserInput(buffer: TextFieldBuffer) {
    if (buffer.changes.changeCount == 0) return
    normalizeInserted(buffer)
    val changes = buffer.changes
    if (changes.changeCount == 0) return
    var doc = documentState
    val original = buffer.originalText
    // Rete di sicurezza: se il testo e' cambiato per una strada che non e' passata di qui (non ce ne
    // sono di previste), il documento si riallinea prima di applicare la modifica nuova.
    if (!original.contentEquals(doc.text)) doc = doc.reconcile(original.toString())
    val current = buffer.asCharSequence()
    val list = (0 until changes.changeCount).map { index ->
      val before = changes.getOriginalRange(index)
      val after = changes.getRange(index)
      UserChange(before.min, before.max, current.subSequence(after.min, after.max).toString())
    }
    val selectionBefore = buffer.originalSelection
    when (val outcome = applyUserChanges(doc, list, selectionBefore, pending)) {
      is UserEditOutcome.Intercepted -> {
        buffer.revertAllChanges()
        record(UnitKind.Other, selectionBefore)
        documentState = outcome.document
        pending = null
        bump(FluidRichTextChangeSource.Formatting)
      }
      is UserEditOutcome.Applied -> {
        val inserted = list.joinToString("") { it.inserted }
        val kind = if (inserted.isEmpty()) UnitKind.Deleting else UnitKind.Typing
        record(kind, selectionBefore)
        documentState = outcome.document
        pending = outcome.pending
        selectionAfterInput = buffer.selection
        if (inserted.lastOrNull()?.isWhitespace() == true) openUnit = null
        bump(FluidRichTextChangeSource.Typing)
      }
    }
  }

  /** Gli a capo di Windows, i separatori Unicode e i caratteri di controllo incollati diventano testo pulito. */
  @OptIn(ExperimentalFoundationApi::class)
  private fun normalizeInserted(buffer: TextFieldBuffer) {
    val changes = buffer.changes
    for (index in changes.changeCount - 1 downTo 0) {
      val range = changes.getRange(index)
      if (range.collapsed) continue
      val inserted = buffer.asCharSequence().subSequence(range.min, range.max)
      val clean = normalizeEditorText(inserted)
      if (clean != inserted.toString()) buffer.replace(range.min, range.max, clean)
    }
  }

  // --- applicare -----------------------------------------------------------------------------------

  /** Una modifica dal codice o dalla barra: si registra per l'annulla, poi si applica. */
  private fun commit(newDocument: FluidRichTextDocument, newSelection: TextRange?, source: FluidRichTextChangeSource) {
    if (newDocument == documentState && newSelection == null) return
    record(UnitKind.Other, selection)
    apply(newDocument, newSelection, source)
  }

  /**
   * Scrive documento e testo insieme. Il campo di testo cambia solo dove il testo e' diverso (una
   * sostituzione minima, non tutto il testo): la tastiera non perde la sua posizione per uno stile, e
   * per un inserimento rivede solo il pezzo nuovo.
   */
  private fun apply(newDocument: FluidRichTextDocument, newSelection: TextRange?, source: FluidRichTextChangeSource) {
    documentState = newDocument
    pending = null
    val old = textFieldState.text
    val textChanged = !old.contentEquals(newDocument.text)
    if (textChanged || newSelection != null) {
      textFieldState.edit {
        if (textChanged) {
          val (start, oldEnd, newEnd) = minimalDiff(old, newDocument.text)
          replace(start, oldEnd, newDocument.text.substring(start, newEnd))
        }
        if (newSelection != null) selection = newSelection.clampTo(newDocument.text.length)
      }
    }
    bump(source)
  }

  private fun bump(source: FluidRichTextChangeSource) {
    lastChangeSource = source
    revision++
  }

  companion object {
    /** Quanti passi tiene l'annulla. */
    const val MaxHistory: Int = 100

    /**
     * Oltre questa lunghezza lo stato salvato da Android non porta il documento (vedi la nota sul
     * salvataggio in [FluidRichTextState]).
     */
    const val MaxSavedLength: Int = 50_000

    /**
     * Salva documento, selezione, «Aa», lo stile in sospeso e il foglio del link aperto (con le sue bozze) in
     * tipi che un `Bundle` accetta. Se manca spazio, il salvataggio privilegia il documento e poi lo
     * stile in sospeso. La cronologia resta in memoria.
     */
    val Saver: Saver<FluidRichTextState, Any> = Saver(
      save = { state ->
        val doc = state.document
        if (doc.text.length > MaxSavedLength) return@Saver null

        val links = linksOf(doc)
        var pending = savePending(state.pending)
        var linkSheet = saveLinkSheet(state)
        var size = savedSizeEstimate(doc, links, pending, linkSheet)
        if (size > MaxSavedBytes) {
          size -= savedFieldsBytes(linkSheet)
          linkSheet = arrayListOf()
        }
        if (size > MaxSavedBytes) {
          size -= savedFieldsBytes(pending)
          pending = arrayListOf()
        }
        if (size > MaxSavedBytes) return@Saver null

        arrayListOf(
          doc.text,
          encodeRuns(doc),
          ArrayList(links),
          encodeParagraphs(doc),
          state.selection.start,
          state.selection.end,
          state.isFormattingRequested,
          SavedParagraphsVersion,
          pending,
          linkSheet,
        )
      },
      restore = { saved ->
        runCatching {
          val list = saved as List<*>
          val text = list[0] as String
          val links = (list[2] as List<*>).map { it as String }
          val nested = list.size > 7 && list[7] == SavedParagraphsVersion
          val paragraphs = if (nested) decodeParagraphs(list[3] as IntArray) else decodeFlatParagraphs(list[3] as IntArray)
          val document = FluidRichTextDocument(text, decodeRuns(list[1] as IntArray, links), paragraphs)
          FluidRichTextState(document, TextRange(list[4] as Int, list[5] as Int)).also {
            it.isFormattingRequested = list[6] as Boolean
            it.pending = restorePending(list.getOrNull(8), document.text.length)
            restoreLinkSheet(it, list.getOrNull(9))
          }
        }.getOrNull()
      },
    )

    /**
     * Il tetto, in byte, del valore che [Saver] restituisce, scritto in un `Parcel` con `writeValue`:
     * un valore salvato non pesa mai di piu'. Per far spazio al documento si escludono prima il foglio
     * del link e poi lo stile in sospeso. Il tetto sta ben sotto il limite di una transazione Binder
     * (circa 1 MB, condiviso da tutto lo stato della schermata): un documento con molti link lunghi sta
     * in poco testo ma pesa molto, e `MaxSavedLength`
     * da solo non lo vede. Il tetto conta solo quel valore: la chiave e la lista in cui `rememberSaveable`
     * lo avvolge, e lo stato del resto della schermata, stanno fuori.
     */
    internal const val MaxSavedBytes: Int = 256 * 1024

    /**
     * Quanto la stima tiene in piu' della dimensione calcolata: copre un'intestazione che una versione
     * futura di Android aggiungesse attorno al valore, non un errore noto del conto (sull'Android
     * provato, API 37, il conto e' esatto: vedi [savedSizeEstimate]).
     */
    private const val SavedMarginBytes: Long = 64

    /**
     * La parte fissa del valore salvato: quattro intestazioni di lista (12 byte l'una), due
     * intestazioni di `IntArray` (8 l'una), i due capi della selezione, «Aa» e la versione del
     * formato (8 l'uno). Le due liste dello stato opzionale tengono l'intestazione anche da vuote.
     */
    private const val SavedFixedBytes: Long = 4 * 12 + 2 * 8 + 4 * 8

    /**
     * Una stringa di [length] caratteri scritta con `Parcel.writeValue`: il tipo (4 byte), la lunghezza
     * (4), poi i caratteri in UTF-16 (2 byte per `Char`: un'emoji fuori dal BMP sono due `Char`, e
     * `String.length` li conta gia' cosi') con il terminatore, allineati a 4 byte.
     */
    private fun parcelStringBytes(length: Int): Long = 8L + (2L * (length + 1L) + 3L) / 4L * 4L

    /**
     * Un limite superiore, in byte, per la forma che [Saver] scrive in un `Parcel` con `writeValue`.
     * [links] sono gli indirizzi distinti del documento ([linksOf]). [pending] e [linkSheet] sono le
     * liste gia' codificate da [savePending] e [saveLinkSheet], vuote se la relativa voce e' assente.
     *
     * Il conto segue la codifica vera del `Parcel`, voce per voce (ogni `writeValue` comincia con un
     * `Int` che dice il tipo; un `Int` sono 4 byte):
     *
     * | voce del valore salvato | byte |
     * |---|---|
     * | la lista esterna: tipo, lunghezza in byte (da Android 13), numero di voci | 12 |
     * | il testo, una stringa | `8 + pad4(2 * (caratteri + 1))` |
     * | i tratti, un `IntArray` di due `Int` per tratto: tipo, numero di elementi, elementi | `8 + 8 * tratti` |
     * | la lista dei link: tipo, lunghezza in byte (da Android 13), numero di voci | 12 |
     * | ogni indirizzo distinto, una stringa | `8 + pad4(2 * (caratteri + 1))` |
     * | gli stili dei paragrafi, un `IntArray` di un `Int` per paragrafo | `8 + 4 * paragrafi` |
     * | i due capi della selezione e la versione del formato, tre `Int`: tipo e valore | `3 * 8` |
     * | «Aa», un booleano: tipo e un `Int` | 8 |
     * | stile in sospeso: lista, piu' due `Int` e la stringa del link se lo stile c'e' | `12 + (2 * 8 + stringa(link))` |
     * | foglio del link: lista, piu' due `Int`, un booleano e quattro stringhe se aperto | `12 + (3 * 8 + somma delle 4 stringhe)` |
     *
     * `pad4` arrotonda al multiplo di 4 successivo. Si sommano 96 byte fissi, le parti variabili
     * (testo, tratti, paragrafi, indirizzi distinti e contenuto delle due liste opzionali) e
     * [SavedMarginBytes] di margine. Il link assente nello stile in sospeso e' una stringa vuota
     * quando lo stile c'e'. Da Android 13 la differenza fra stima e dimensione vera e' il margine.
     * Prima le quattro liste scrivono 4 byte in meno ciascuna. La prova in galleria e'
     * `FluidRichTextSavedParcelTest`.
     */
    internal fun savedSizeEstimate(
      doc: FluidRichTextDocument,
      links: List<String>,
      pending: List<Any> = emptyList(),
      linkSheet: List<Any> = emptyList(),
    ): Long {
      var size = SavedFixedBytes + SavedMarginBytes + parcelStringBytes(doc.text.length)
      size += 8L * doc.runs.size + 4L * doc.paragraphCount
      for (link in links) size += parcelStringBytes(link.length)
      return size + savedFieldsBytes(pending) + savedFieldsBytes(linkSheet)
    }

    /** Le intestazioni delle liste sono gia' in [SavedFixedBytes]. */
    private fun savedFieldsBytes(fields: List<Any>): Long = fields.sumOf { field ->
      when (field) {
        is Int, is Boolean -> 8L
        is String -> parcelStringBytes(field.length)
        else -> error("Tipo non previsto nello stato dell'editor: ${field.javaClass}")
      }
    }

    // Lo stile scelto col cursore fermo: posizione, i tre interruttori, il link ("" se non c'e').
    private fun savePending(pending: PendingFormat?): ArrayList<Any> {
      if (pending == null) return arrayListOf()
      val format = pending.format
      var flags = 0
      if (format.bold) flags = flags or 1
      if (format.italic) flags = flags or 2
      if (format.underline) flags = flags or 4
      return arrayListOf(pending.offset, flags, format.link ?: "")
    }

    private fun restorePending(saved: Any?, length: Int): PendingFormat? = runCatching {
      val list = saved as? List<*> ?: return null
      if (list.size < 3) return null
      val offset = list[0] as Int
      val flags = list[1] as Int
      val link = (list[2] as String).takeIf { it.isNotEmpty() }?.let { FluidRichTextLinks.sanitize(it) }
      if (offset !in 0..length) return null
      PendingFormat(offset, FluidRichTextInlineFormat(flags and 1 != 0, flags and 2 != 0, flags and 4 != 0, link))
    }.getOrNull()

    // Il foglio del link aperto: l'intervallo, il testo e l'indirizzo di quando si e' aperto, le bozze.
    private fun saveLinkSheet(state: FluidRichTextState): ArrayList<Any> {
      val request = state.linkRequest ?: return arrayListOf()
      return arrayListOf(
        request.range.start,
        request.range.end,
        request.text,
        request.url,
        request.canEditText,
        state.linkDraftText,
        state.linkDraftAddress,
      )
    }

    private fun restoreLinkSheet(state: FluidRichTextState, saved: Any?) {
      runCatching {
        val list = saved as? List<*> ?: return
        if (list.size < 7) return
        val request = FluidRichTextLinkRequest(
          TextRange(list[0] as Int, list[1] as Int),
          list[2] as String,
          list[3] as String,
          list[4] as Boolean,
        )
        if (!state.isLinkRequestCurrent(request)) return
        state.linkDraftText = list[5] as String
        state.linkDraftAddress = list[6] as String
        state.linkRequest = request
      }
    }

    private fun linksOf(doc: FluidRichTextDocument): List<String> = doc.runs.mapNotNull { it.format.link }.distinct()

    private fun encodeRuns(doc: FluidRichTextDocument): IntArray {
      val links = linksOf(doc)
      val out = IntArray(doc.runs.size * 2)
      doc.runs.forEachIndexed { index, run ->
        val format = run.format
        var flags = 0
        if (format.bold) flags = flags or 1
        if (format.italic) flags = flags or 2
        if (format.underline) flags = flags or 4
        format.link?.let { flags = flags or ((links.indexOf(it) + 1) shl 3) }
        out[index * 2] = run.length
        out[index * 2 + 1] = flags
      }
      return out
    }

    private fun decodeRuns(data: IntArray, links: List<String>): List<FluidRichTextRun> {
      val builder = RunBuilder()
      for (index in 0 until data.size / 2) {
        val flags = data[index * 2 + 1]
        val linkIndex = (flags shr 3) - 1
        builder.add(
          data[index * 2],
          FluidRichTextInlineFormat(
            bold = flags and 1 != 0,
            italic = flags and 2 != 0,
            underline = flags and 4 != 0,
            link = links.getOrNull(linkIndex),
          ),
        )
      }
      return builder.build()
    }

    /**
     * Il formato degli stili di paragrafo nello stato salvato: 2 da quando gli elenchi si annidano (la
     * pila dei contenitori in un `Int`: la profondita' nei 4 bit bassi, poi 2 bit per contenitore). Lo
     * stato salvato senza versione e' quello a un livello di prima, e si legge ancora.
     */
    private const val SavedParagraphsVersion: Int = 2

    private fun encodeParagraphs(doc: FluidRichTextDocument): IntArray = IntArray(doc.paragraphCount) { index ->
      val blocks = doc.paragraphStyles[index].blocks
      var code = blocks.size
      blocks.forEachIndexed { level, block ->
        val kind = when (block) {
          FluidRichTextBlock.Quote -> 0
          FluidRichTextBlock.Bullet -> 1
          FluidRichTextBlock.Numbered -> 2
        }
        code = code or (kind shl (4 + 2 * level))
      }
      code
    }

    private fun decodeParagraphs(data: IntArray): List<FluidRichTextParagraphStyle> = data.map { code ->
      val depth = (code and 15).coerceAtMost(FluidRichTextParagraphStyle.MaxDepth)
      FluidRichTextParagraphStyle(
        List(depth) { level ->
          when ((code shr (4 + 2 * level)) and 3) {
            1 -> FluidRichTextBlock.Bullet
            2 -> FluidRichTextBlock.Numbered
            else -> FluidRichTextBlock.Quote
          }
        },
      )
    }

    private fun decodeFlatParagraphs(data: IntArray): List<FluidRichTextParagraphStyle> = data.map { code ->
      FluidRichTextParagraphStyle(
        list = when (code and 3) {
          1 -> FluidRichTextListKind.Bullet
          2 -> FluidRichTextListKind.Numbered
          else -> null
        },
        quote = code and 4 != 0,
      )
    }
  }
}

/** Il link che il foglio della barra sta modificando. */
internal data class FluidRichTextLinkRequest(
  val range: TextRange,
  val text: String,
  val url: String,
  val canEditText: Boolean,
)

/**
 * Crea e ricorda lo stato di un editor, salvato per la rotazione e la morte del processo.
 *
 * [initial] conta solo la prima volta: dopo, lo stato e' quello salvato. Per riaprire una bozza dopo
 * che lo stato esiste gia' si usa [FluidRichTextState.setDocument] (seguito da
 * [FluidRichTextState.clearHistory], se l'apertura non deve essere annullabile).
 */
@Composable
fun rememberFluidRichTextState(initial: FluidRichTextDocument = FluidRichTextDocument.Empty): FluidRichTextState =
  rememberSaveable(saver = FluidRichTextState.Saver) { FluidRichTextState(initial) }

private fun CharSequence.contentEquals(other: String): Boolean {
  if (length != other.length) return false
  for (index in indices) if (this[index] != other[index]) return false
  return true
}
