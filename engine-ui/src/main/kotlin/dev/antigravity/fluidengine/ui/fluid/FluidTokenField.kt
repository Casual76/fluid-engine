package dev.antigravity.fluidengine.ui.fluid

import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Error
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.page.LocalPageFocus
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Gettone di dominio neutro. L'app assegna ID univoci e decide validità e normalizzazione.
 *
 * @property detail (R39 · M-155 di Pampa Mail) cosa TalkBack legge **dopo** [label], per esempio l'indirizzo di un
 *   contatto: «Anna Rossi, anna@esempio.it». Non si disegna: il gettone mostra solo [label]. Null (di serie): TalkBack legge
 *   solo [label], com'era.
 */
class FluidToken(val id: String, val label: String, val isError: Boolean = false, val detail: String? = null) {
  init { require(id.isNotEmpty()) { "FluidToken richiede un ID non vuoto" } }

  /** La firma di prima della R39 (senza [detail]): mantenuta per la compatibilità binaria. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  constructor(id: String, label: String, isError: Boolean = false) : this(id, label, isError, null)

  // R39 · M-155: non più una `data class`, come `FluidSearchSpec` in M-144. Un campo in coda a una data class cambia le
  // firme JVM di `copy` e `copy$default`, e un binario della R38 che le chiama cadrebbe (NoSuchMethodError). Qui ci sono a
  // mano, come le scriveva il compilatore, accanto a quelle di prima ([copy] nascosto); uguaglianza, hash e testo contano
  // anche [detail].
  operator fun component1(): String = id
  operator fun component2(): String = label
  operator fun component3(): Boolean = isError
  operator fun component4(): String? = detail

  /** Una copia con i campi cambiati, come la `copy` di una data class. */
  fun copy(id: String = this.id, label: String = this.label, isError: Boolean = this.isError, detail: String? = this.detail): FluidToken =
    FluidToken(id, label, isError, detail)

  /** La `copy` della R38, senza [detail] (che resta quello di questo gettone): firma JVM mantenuta. */
  @Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
  fun copy(id: String = this.id, label: String = this.label, isError: Boolean = this.isError): FluidToken =
    FluidToken(id, label, isError, this.detail)

  override fun equals(other: Any?): Boolean =
    this === other || (other is FluidToken && id == other.id && label == other.label && isError == other.isError && detail == other.detail)

  override fun hashCode(): Int {
    var result = id.hashCode()
    result = 31 * result + label.hashCode()
    result = 31 * result + isError.hashCode()
    result = 31 * result + (detail?.hashCode() ?: 0)
    return result
  }

  override fun toString(): String = "FluidToken(id=$id, label=$label, isError=$isError, detail=$detail)"
}

/** R39 · M-155 · Cosa TalkBack legge di [token]: l'etichetta e, se c'è, il [FluidToken.detail] («Anna Rossi, anna@…»). */
internal fun fluidTokenSpokenLabel(token: FluidToken): String =
  token.detail?.takeIf { it.isNotBlank() }?.let { "${token.label}, $it" } ?: token.label

/** Bozza completa e selezione a due tempi; composizione IME transiente, mai ripristinata dopo morte processo. */
data class FluidTokenFieldValue(
  val tokens: List<FluidToken> = emptyList(),
  val draft: TextFieldValue = TextFieldValue(),
  val selectedTokenId: String? = null,
) {
  companion object {
    /**
     * Per rememberSaveable(stateSaver = Saver): salva anche cursore, errori, selezione del gettone e (R39 · M-155) il
     * [FluidToken.detail] di ogni gettone (vuoto per nessuno).
     */
    val Saver = Saver<FluidTokenFieldValue, Any>(
      save = { value ->
        arrayListOf<Any>(value.draft.text, value.draft.selection.start, value.draft.selection.end,
          value.selectedTokenId.orEmpty()).apply {
          for (token in value.tokens) {
            add(token.id)
            add(token.label)
            add(token.isError)
            add(token.detail.orEmpty())
          }
        }
      },
      restore = { restoreField(it) ?: FluidTokenFieldValue() },
    )

    private fun restoreField(raw: Any): FluidTokenFieldValue? {
      val saved = raw as? List<*> ?: return null
      if (saved.size < 4) return null
      val text = saved[0] as? String ?: return null
      val start = saved[1] as? Int ?: return null
      val end = saved[2] as? Int ?: return null
      val selected = saved[3] as? String ?: return null
      if (start !in 0..text.length || end !in 0..text.length) return null

      // Dodici valori possono essere tre gettoni R39 oppure quattro R38. Decide la posizione
      // dei booleani, insieme ai tipi di tutti gli altri campi. Non recuperare liste parziali.
      fun tokens(width: Int): List<FluidToken>? {
        if ((saved.size - 4) % width != 0) return null
        val result = mutableListOf<FluidToken>()
        for (i in 4 until saved.size step width) {
          val id = saved[i] as? String ?: return null
          if (id.isEmpty()) return null
          val label = saved[i + 1] as? String ?: return null
          val error = saved[i + 2] as? Boolean ?: return null
          val detail = if (width == 4) (saved[i + 3] as? String ?: return null).ifEmpty { null } else null
          result += FluidToken(id, label, error, detail)
        }
        return result
      }
      return FluidTokenFieldValue(
        tokens = tokens(4) ?: tokens(3) ?: return null,
        draft = TextFieldValue(text, TextRange(start, end)),
        selectedTokenId = selected.ifEmpty { null },
      )
    }
  }
}

/** Operazioni pure: nessuna regex di dominio. Un risultato null del creatore conserva il testo rifiutato. */
object FluidTokenFieldDefaults {
  /** Separazione predefinita; aggiungere lo spazio soltanto per domini che non hanno nomi composti. */
  val Separators: Set<Char> = setOf(',', ';', '\n')

  /**
   * Conferma soltanto porzioni terminate da separatore, mai durante composizione.
   * commitRemainder serve per Invio, perdita focus o incolla esplicito di una lista completa.
   * createToken vede anche i gettoni appena aggiunti: la deduplica è interamente dell'app.
   * null conserva la porzione originale (separatore incluso), senza perdere dati non riconosciuti.
   */
  fun update(
    value: FluidTokenFieldValue,
    draft: TextFieldValue,
    separators: Set<Char> = Separators,
    commitRemainder: Boolean = false,
    createToken: (String, List<FluidToken>) -> FluidToken?,
  ): FluidTokenFieldValue {
    if (draft.composition != null) return value.copy(draft = draft, selectedTokenId = null)
    val tokens = value.tokens.toMutableList()
    val retained = StringBuilder()
    var start = 0
    var consumed = false
    fun accept(end: Int, next: Int) {
      val raw = draft.text.substring(start, end)
      if (raw.isNotBlank()) {
        val token = createToken(raw.trim(), tokens.toList())
        if (token != null && tokens.none { it.id == token.id }) {
          tokens += token
          consumed = true
        } else retained.append(draft.text.substring(start, next))
      } else consumed = true
      start = next
    }
    draft.text.forEachIndexed { index, char -> if (char in separators) accept(index, index + 1) }
    if (commitRemainder) accept(draft.text.length, draft.text.length)
    retained.append(draft.text.substring(start))
    return value.copy(tokens = tokens, draft = if (consumed) TextFieldValue(retained.toString(),
      TextRange(retained.length)) else draft, selectedTokenId = null)
  }

  /** Prima pressione seleziona, seconda rimuove. Testo o composizione presenti lasciano agire l'editor. */
  fun backspace(value: FluidTokenFieldValue): FluidTokenFieldValue {
    if (value.draft.text.isNotEmpty() || value.draft.composition != null) return value
    val last = value.tokens.lastOrNull() ?: return value.copy(selectedTokenId = null)
    return if (value.selectedTokenId == last.id) value.copy(tokens = value.tokens.dropLast(1), selectedTokenId = null)
      else value.copy(selectedTokenId = last.id)
  }
}

/** Suggerimento controllato dall'app: ID stabile per evitare che un aggiornamento scelga un'altra riga. */
data class FluidTokenSuggestion(
  val id: String,
  val title: String,
  val subtitle: String? = null,
  val leading: (@Composable () -> Unit)? = null,
)

/**
 * Campo a gettoni che cresce nella pagina: inserirlo nello scroll del chiamante, senza limite verticale interno.
 * createToken valida, normalizza e deduplica (null conserva il testo); un gettone non valido usa isError.
 * onEditToken è opzionale: l'app decide se rimuovere il gettone e mettere la sua etichetta nella bozza.
 * I suggerimenti sono dati della query corrente: l'app scarta risposte obsolete e gestisce caricamento/errore.
 * Le frecce su/giù scelgono un suggerimento, Invio lo accetta senza spostare il focus dall'input.
 * Una sentinella invisibile consente di osservare deleteSurroundingText della tastiera a input vuoto.
 * Separatori sintattici dentro nomi composti richiedono una policy/parsing dell'app prima dell'inserimento.
 */
@Composable
fun FluidTokenField(
  value: FluidTokenFieldValue,
  onValueChange: (FluidTokenFieldValue) -> Unit,
  createToken: (String, List<FluidToken>) -> FluidToken?,
  modifier: Modifier = Modifier,
  label: String? = null,
  placeholder: String? = null,
  separators: Set<Char> = FluidTokenFieldDefaults.Separators,
  enabled: Boolean = true,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  onEditToken: ((FluidToken) -> Unit)? = null,
  suggestions: List<FluidTokenSuggestion> = emptyList(),
  onSuggestionClick: (FluidTokenSuggestion) -> Unit = {},
) = FluidTokenField(
  value, onValueChange, createToken, modifier, label, placeholder, separators, enabled, keyboardOptions, onEditToken,
  suggestions, onSuggestionClick, inputFocusRequester = null,
)

/**
 * [FluidTokenField] con [inputFocusRequester] (R39 · M-155 di Pampa Mail): **il fuoco sul campo di testo, a richiesta
 * dell'app**. Passato, il campo di testo lo usa al posto del suo: `requester.requestFocus()` porta il fuoco (e il cursore)
 * nel campo, per esempio dopo un indirizzo non valido scritto con la tastiera fisica, quando il fuoco era passato al primo
 * gettone. Null (di serie): il campo usa un suo `FocusRequester`, com'era.
 *
 * La firma di prima (senza [inputFocusRequester]) resta **visibile, non nascosta**, di proposito: il suo ultimo parametro
 * è la lambda [onSuggestionClick], e con la firma di prima nascosta una chiamata con la lambda finale andrebbe al parametro
 * nuovo e non compilerebbe più. Con le due firme visibili Kotlin sceglie quella di prima per ogni chiamata che non scrive
 * [inputFocusRequester] (usa meno valori di serie).
 *
 * In più, dalla R39, per ogni [FluidTokenField]:
 * - **il gettone non valido ha un segno**, non solo il colore (M-154): un piccolo ⓘ d'errore prima dell'etichetta, per chi
 *   non distingue i colori; TalkBack dice già «non valido»;
 * - **TalkBack legge l'etichetta e il [FluidToken.detail]** del gettone, se c'è (M-155);
 * - **il campo di testo va sulla riga sotto quando il segnaposto non sta accanto ai gettoni** (M-155, col testo grande):
 *   è largo almeno quanto il segnaposto su una riga (al più tutta la riga), mai meno di 80 dp come prima;
 * - **i suggerimenti non sono «spuntabili»** (M-155): [FluidSuggestionRow] non ha più uno stato di selezione nella
 *   semantica, e TalkBack non dice «non selezionato».
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FluidTokenField(
  value: FluidTokenFieldValue,
  onValueChange: (FluidTokenFieldValue) -> Unit,
  createToken: (String, List<FluidToken>) -> FluidToken?,
  modifier: Modifier = Modifier,
  label: String? = null,
  placeholder: String? = null,
  separators: Set<Char> = FluidTokenFieldDefaults.Separators,
  enabled: Boolean = true,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  onEditToken: ((FluidToken) -> Unit)? = null,
  suggestions: List<FluidTokenSuggestion> = emptyList(),
  onSuggestionClick: (FluidTokenSuggestion) -> Unit = {},
  inputFocusRequester: FocusRequester? = null,
) {
  val colors = MaterialTheme.colorScheme
  val labels = LocalFluidLabels.current
  val ownFocus = remember { FocusRequester() }
  val inputFocus = inputFocusRequester ?: ownFocus
  val inputMinWidth = tokenFieldInputMinWidth(placeholder)
  val pageFocus = LocalPageFocus.current
  var focused by remember { mutableStateOf(false) }
  var activeSuggestion by remember { mutableStateOf<String?>(null) }
  fun commit() = onValueChange(FluidTokenFieldDefaults.update(value,
    value.draft, separators, true, createToken))
  val well = if (LocalFluidCanvasIsGlass.current) lerp(GlassDefaults.glassFilm(), colors.onSurface, .18f)
    else colors.onSurface.copy(alpha = .06f)
  Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    label?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    FlowRow(Modifier.fillMaxWidth().clip(ContinuousCornerShape(FluidRadius.Control)).background(well).padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      value.tokens.forEach { token ->
        key(token.id) {
          val selected = value.selectedTokenId == token.id
          val background = when { token.isError -> colors.errorContainer; selected -> colors.primaryContainer; else -> colors.surfaceContainerHighest }
          val foreground = when { token.isError -> colors.onErrorContainer; selected -> colors.onPrimaryContainer; else -> colors.onSurface }
          Row(Modifier.widthIn(max = 280.dp).heightIn(min = 48.dp)
            .clip(ContinuousCornerShape(FluidRadius.Control)).background(background)
            .then(if (selected) Modifier.border(1.5.dp, foreground, ContinuousCornerShape(FluidRadius.Control)) else Modifier)
            .semantics(mergeDescendants = true) {
              contentDescription = fluidTokenSpokenLabel(token)
              this.selected = selected
              if (token.isError) { error(labels.tokenInvalid); stateDescription = labels.tokenInvalid }
              if (!enabled) disabled()
              if (enabled) customActions = (if (onEditToken != null) listOf(CustomAccessibilityAction(labels.tokenEdit) { onEditToken(token); inputFocus.requestFocus(); true }) else emptyList()) + listOf(CustomAccessibilityAction(labels.tokenRemove) {
                onValueChange(value.copy(tokens = value.tokens.filterNot { it.id == token.id }, selectedTokenId = null)); true
              })
            }, verticalAlignment = Alignment.CenterVertically) {
            val edit = if (onEditToken != null) Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).fluidPressable(enabled = enabled,
              onClick = { onEditToken(token); inputFocus.requestFocus() }, grip = FluidPressGrip.YieldsToScroll).clearAndSetSemantics {} else Modifier
            // R39 · M-154: il gettone non valido ha anche un segno, non solo il colore (TalkBack dice già «non valido»).
            if (token.isError) {
              FluidIcon(FluidIcons.Error, null, tint = foreground,
                modifier = Modifier.padding(start = 12.dp).size(TokenErrorMarkSize).testTag(FluidTokenFieldTags.ErrorMark))
            }
            Text(token.label, Modifier.weight(1f, fill = false).then(edit)
              .padding(start = if (token.isError) TokenErrorMarkGap else 12.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
              color = foreground, style = MaterialTheme.typography.bodyMedium,
              maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Box(Modifier.size(48.dp).fluidPressable(enabled = enabled, onClick = {
              onValueChange(value.copy(tokens = value.tokens.filterNot { it.id == token.id }, selectedTokenId = null))
            }, grip = FluidPressGrip.YieldsToScroll).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
              FluidIcon(FluidIcons.Close, null, tint = foreground, modifier = Modifier.size(18.dp))
            }
          }
        }
      }
      BasicTextField(
        value = tokenEditorValue(value.draft),
        onValueChange = { editor ->
          if (!editor.text.startsWith(TokenSentinel)) {
            if (value.draft.text.isEmpty() && editor.text.isEmpty()) onValueChange(FluidTokenFieldDefaults.backspace(value))
            else onValueChange(FluidTokenFieldDefaults.update(value, editor, separators,
              commitRemainder = !focused || (editor.text.length - value.draft.text.length > 1 && editor.text.any { it in separators }),
              createToken = createToken))
          } else {
            val draft = tokenDraftValue(editor)
            val paste = draft.text.length - value.draft.text.length > 1 && draft.text.any { it in separators }
            onValueChange(FluidTokenFieldDefaults.update(value, draft, separators, paste || !focused, createToken))
          }
          activeSuggestion = null
        },
        // R39 · M-155: largo almeno quanto il segnaposto, così col testo grande va sulla riga sotto invece di spezzarlo.
        modifier = Modifier.widthIn(min = inputMinWidth).heightIn(min = 48.dp).weight(1f)
          .semantics { contentDescription = label ?: placeholder.orEmpty(); stateDescription = "${labels.tokenCount}: ${value.tokens.size}" }
          .focusRequester(inputFocus)
          .onFocusChanged { state ->
            // M-215: se è la pagina ad andarsene, coperta o smontata, chi scriveva non ha finito e la bozza resta a metà.
            if (focused && !state.isFocused && pageFocus?.leaving != true) commit()
            focused = state.isFocused
          }.onPreviewKeyEvent { event ->
            if (!enabled || event.type != KeyEventType.KeyDown) false
            else when {
              event.key == Key.Backspace && value.draft.text.isEmpty() && value.draft.composition == null -> {
                onValueChange(FluidTokenFieldDefaults.backspace(value)); true
              }
              (event.key == Key.DirectionDown || event.key == Key.DirectionUp) && suggestions.isNotEmpty() -> {
                val index = suggestions.indexOfFirst { it.id == activeSuggestion }
                val next = if (event.key == Key.DirectionDown) (index + 1).mod(suggestions.size)
                  else if (index < 0) suggestions.lastIndex else (index - 1).mod(suggestions.size)
                activeSuggestion = suggestions[next].id; true
              }
              event.key == Key.Enter && value.draft.composition == null -> {
                val chosen = suggestions.firstOrNull { it.id == activeSuggestion }
                if (chosen != null) onSuggestionClick(chosen) else if ('\n' in separators) commit()
                chosen != null || '\n' in separators
              }
              else -> false
            }
          },
        enabled = enabled,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        visualTransformation = TokenSentinelTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = KeyboardActions(onDone = {
          val chosen = suggestions.firstOrNull { it.id == activeSuggestion }
          if (chosen != null) onSuggestionClick(chosen) else commit()
        }),
        decorationBox = { inner -> Box(Modifier.padding(vertical = 12.dp)) {
          if (value.draft.text.isEmpty()) placeholder?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant) }
          inner()
        } },
      )
    }
    if (focused && suggestions.isNotEmpty()) {
      FluidListGroup {
        suggestions.forEach { suggestion ->
          key(suggestion.id) { FluidSuggestionRow(suggestion.title, suggestion.subtitle, suggestion.leading,
            onClick = { onSuggestionClick(suggestion); activeSuggestion = null }, enabled = enabled,
            selected = suggestion.id == activeSuggestion) }
        }
      }
    }
  }
}

/** Riga in pagina, un nodo accessibile; non prende focus alla tastiera mentre si sceglie un suggerimento. */
@Composable
@Suppress("ModifierParameter") // firma pubblicata: la posizione di `modifier` e' compatibilita' sorgente (le protegge Compat*), spostarla rompe le chiamate posizionali
fun FluidSuggestionRow(
  title: String,
  subtitle: String? = null,
  leading: (@Composable () -> Unit)? = null,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  selected: Boolean = false,
) {
  val colors = MaterialTheme.colorScheme
  // R39 · M-155: un suggerimento si tocca, non si spunta: niente stato di selezione per TalkBack («non selezionato»).
  // [selected] resta l'aspetto della riga scelta con le frecce della tastiera.
  Row(modifier.fillMaxWidth().heightIn(min = 48.dp).focusProperties { canFocus = false }
    .semantics(mergeDescendants = true) { }
    .background(if (selected) colors.secondaryContainer else colors.surfaceContainerLow)
    .fluidPressable(onClick = onClick, enabled = enabled, role = Role.Button, grip = FluidPressGrip.YieldsToScroll)
    .padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    leading?.invoke()
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
      subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    }
  }
}

/** R39 · M-154 · Il segno del gettone non valido: 16 dp, e 6 dp fino all'etichetta. */
private val TokenErrorMarkSize: Dp = 16.dp
private val TokenErrorMarkGap: Dp = 6.dp

/** R39 · M-155 · La larghezza minima del campo di testo fra i gettoni, prima della R39 e senza segnaposto. */
internal val TokenFieldInputMinWidth: Dp = 80.dp

/** Lo spazio per il cursore accanto al segnaposto misurato. */
private val TokenFieldCursorRoom: Dp = 2.dp

/**
 * R39 · M-155 · La larghezza minima del campo di testo: quella del [placeholder] su una riga, col corpo e la scala di
 * adesso, più il posto del cursore; mai meno di [TokenFieldInputMinWidth]. Nella `FlowRow` un campo più largo dello spazio
 * che resta accanto ai gettoni va sulla riga sotto (e se è più largo della riga intera, la riga lo stringe).
 */
@Composable
private fun tokenFieldInputMinWidth(placeholder: String?): Dp {
  if (placeholder.isNullOrEmpty()) return TokenFieldInputMinWidth
  val measurer = rememberTextMeasurer()
  val style = MaterialTheme.typography.bodyLarge
  val density = LocalDensity.current
  return remember(placeholder, style, density) {
    val width = measurer.measure(placeholder, style, maxLines = 1, softWrap = false, density = density).size.width
    with(density) { width.toDp() } + TokenFieldCursorRoom
  }.coerceAtLeast(TokenFieldInputMinWidth)
}

/** R39 · I segni del campo a gettoni, per le prove. */
internal object FluidTokenFieldTags {
  const val ErrorMark = "fluid_token_error_mark"
}

// Il buffer IME contiene un carattere di guardia, il modello pubblico e il testo disegnato no. EditableText espone la guardia al servizio di accessibilit?; collaudare TalkBack.
internal const val TokenSentinel = "\u200B"
internal fun tokenEditorValue(draft: TextFieldValue) = TextFieldValue(TokenSentinel + draft.text,
  TextRange(draft.selection.start + 1, draft.selection.end + 1),
  draft.composition?.let { TextRange(it.start + 1, it.end + 1) })
internal fun tokenDraftValue(editor: TextFieldValue) = TextFieldValue(editor.text.drop(1),
  TextRange((editor.selection.start - 1).coerceAtLeast(0), (editor.selection.end - 1).coerceAtLeast(0)),
  editor.composition?.let { TextRange((it.start - 1).coerceAtLeast(0), (it.end - 1).coerceAtLeast(0)) })
private val TokenSentinelTransformation = VisualTransformation { text ->
  TransformedText(AnnotatedString(text.text.drop(1)), object : OffsetMapping {
    override fun originalToTransformed(offset: Int) = (offset - 1).coerceAtLeast(0)
    override fun transformedToOriginal(offset: Int) = offset + 1
  })
}
