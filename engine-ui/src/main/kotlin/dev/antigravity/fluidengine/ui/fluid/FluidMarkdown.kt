package dev.antigravity.fluidengine.ui.fluid

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerSealed
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.CheckBox
import dev.antigravity.fluidengine.ui.fluid.icons.CheckBoxOutlineBlank
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import kotlinx.coroutines.delay

/**
 * Le parole del renderer: l'etichetta del blocco di codice e il suo tasto. Come le altre
 * `Fluid*Strings`: un'app tradotta le passa tutte.
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano se e' italiano, altrimenti inglese.
 * `FluidMarkdownStrings()` resta l'italiano, [english] l'inglese, [of] quelle di una lingua.
 */
@Immutable
data class FluidMarkdownStrings(
  /** L'etichetta di un blocco di codice senza linguaggio. */
  val codeLabel: String = "codice",
  val copy: String = "copia",
  val copied: String = "copiato",
  val copyDescription: String = "Copia il codice",
  /** Cosa legge TalkBack per un blocco di codice; `%1$s` e' il linguaggio o [codeLabel]. */
  val codeBlockDescription: String = "Blocco di %1\$s",
  /** Il segno di una voce da fare, fatta e no (3.0.1), per TalkBack. */
  val taskDone: String = "Fatto",
  val taskOpen: String = "Da fare",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidMarkdownStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidMarkdownStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidMarkdownStrings = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese. */
    fun english(): FluidMarkdownStrings = FluidMarkdownStrings(
      codeLabel = "code",
      copy = "copy",
      copied = "copied",
      copyDescription = "Copy code",
      codeBlockDescription = "%1\$s block",
      taskDone = "Done",
      taskOpen = "To do",
    )
  }
}

/**
 * Colori e misure del testo Markdown. Di serie vengono dal tema ([FluidMarkdownDefaults.style]):
 * chi vuole il testo su un altro fondo (sopra il cielo di un onboarding, dentro una bolla colorata)
 * cambia [textColor] e [mutedColor] e il resto segue.
 *
 * Di serie due misure di titolo e non sei: in una risposta un titolo separa i paragrafi, non
 * costruisce una gerarchia. I default del Markdown da pagina (`displayLarge` per `#`) in mezzo a una
 * chat sono un cartello: "## Estate" a 45 sp. Una nota o una pagina di testo vuole invece la
 * gerarchia, e [headings] da' una misura a ogni livello ([FluidMarkdownDefaults.documentHeadings]).
 */
@Immutable
data class FluidMarkdownStyle(
  val body: TextStyle,
  /** `#` e `##`. */
  val heading: TextStyle,
  /** Dal `###` in giu'. */
  val subheading: TextStyle,
  val code: TextStyle,
  val textColor: Color,
  val mutedColor: Color,
  val linkColor: Color,
  /** Il pallino e il numero degli elenchi. */
  val markerColor: Color,
  /** Il fondo del codice e delle tabelle. */
  val codeBackground: Color,
  val quoteBar: Color,
  val blockSpacing: Dp = 8.dp,
  /**
   * Le misure dei titoli livello per livello: la prima e' per `#`, la seconda per `##`, e cosi' via;
   * l'ultima vale anche per i livelli piu' profondi. Vuota (di serie), `#` e `##` sono [heading] e dal
   * `###` in giu' e' [subheading].
   */
  val headings: List<TextStyle> = emptyList(),
  val syntax: FluidMarkdownSyntax? = null,
) {
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(
    body: TextStyle,
    heading: TextStyle,
    subheading: TextStyle,
    code: TextStyle,
    textColor: Color,
    mutedColor: Color,
    linkColor: Color,
    markerColor: Color,
    codeBackground: Color,
    quoteBar: Color,
    blockSpacing: Dp = 8.dp,
    headings: List<TextStyle> = emptyList(),
  ) : this(
    body, heading, subheading, code, textColor, mutedColor, linkColor, markerColor,
    codeBackground, quoteBar, blockSpacing, headings, null,
  )

  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(
    body: TextStyle = this.body,
    heading: TextStyle = this.heading,
    subheading: TextStyle = this.subheading,
    code: TextStyle = this.code,
    textColor: Color = this.textColor,
    mutedColor: Color = this.mutedColor,
    linkColor: Color = this.linkColor,
    markerColor: Color = this.markerColor,
    codeBackground: Color = this.codeBackground,
    quoteBar: Color = this.quoteBar,
    blockSpacing: Dp = this.blockSpacing,
    headings: List<TextStyle> = this.headings,
  ) = FluidMarkdownStyle(
    body, heading, subheading, code, textColor, mutedColor, linkColor, markerColor,
    codeBackground, quoteBar, blockSpacing, headings, syntax,
  )

  /** La misura del titolo di [level] (da 1 a 6). */
  fun headingFor(level: Int): TextStyle = when {
    headings.isNotEmpty() -> headings[(level - 1).coerceIn(0, headings.lastIndex)]
    level <= 2 -> heading
    else -> subheading
  }
}

private val QuoteIndent = 12.dp
private val ListGap = 6.dp
private fun listLabel(list: FluidMdBlock.ListBlock, index: Int, depth: Int): String =
  if (list.ordered) "${list.start + index}." else if (depth == 0) "•" else "–"

/** Una sola misura per la domanda compatta e per il disegno. La colonna del numero
 * cresce col carattere. Ai figli si concede un rientro solo finché rimane spazio
 * per leggere il codice e azionare la copia, anche con una lista molto profonda. */
private class ListWidths(val marker: Int, val body: Int, val indent: Int, val children: Int)

private fun listWidths(
  list: FluidMdBlock.ListBlock,
  depth: Int,
  width: Int,
  style: TextStyle,
  measurer: TextMeasurer,
  density: Density,
): ListWidths = with(density) {
  val minMarker = (if (list.ordered) 26.dp else 18.dp).roundToPx()
  val labels = if (list.ordered) list.items.indices else 0..0
  val natural = labels.maxOfOrNull { index ->
    measurer.measure(listLabel(list, index, depth), style, softWrap = false).size.width
  } ?: 0
  val marker = maxOf(minMarker, natural).coerceAtMost(width / 2)
  val lead = marker + ListGap.roundToPx()
  val reserve = maxOf(208.dp, 136.dp * fontScale).roundToPx()
  val indent = minOf(lead, (width - reserve).coerceAtLeast(0))
  ListWidths(marker, (width - lead).coerceAtLeast(1), indent, width - indent)
}

object FluidMarkdownDefaults {
  /**
   * Conta le righe del testo nei vincoli dei blocchi, fermandosi oltre [limit]. [widthPx]
   * esclude i margini della superficie. I recinti scorrono di lato, quindi contano le
   * righe del codice senza riavvolgerle. I comandi e gli spazi tra blocchi non sono righe.
   */
  fun exceedsLines(
    markdown: String,
    style: FluidMarkdownStyle,
    options: FluidMarkdownOptions,
    measurer: TextMeasurer,
    density: Density,
    widthPx: Int,
    limit: Int,
  ): Boolean {
    val code = style.code.toSpanStyle().copy(background = style.codeBackground)
    var remaining = limit
    fun count(items: List<FluidMdInline>, width: Int, font: TextStyle = style.body, markerLines: Int = 0) {
      val annotated = FluidMarkdownText.annotate(items, style.linkColor, code)
      val bodyLines = measurer.measure(
        annotated, font, maxLines = remaining + 1, constraints = Constraints(maxWidth = width.coerceAtLeast(1)),
      ).lineCount
      remaining -= maxOf(bodyLines, markerLines)
    }
    fun visit(blocks: List<FluidMdBlock>, width: Int, depth: Int = 0) {
      for (block in blocks) {
        if (remaining < 0) return
        when (block) {
          is FluidMdBlock.Paragraph -> count(block.inlines, width)
          is FluidMdBlock.Heading -> count(block.inlines, width, style.headingFor(block.level))
          is FluidMdBlock.Quote -> visit(block.blocks, width - with(density) { QuoteIndent.roundToPx() })
          is FluidMdBlock.ListBlock -> {
            val widths = listWidths(block, depth, width.coerceAtLeast(1), style.body, measurer, density)
            for ((index, item) in block.items.withIndex()) {
              if (remaining < 0) return
              val markerLines = if (item.checked != null) 1 else measurer.measure(
                listLabel(block, index, depth), style.body,
                constraints = Constraints(maxWidth = widths.marker.coerceAtLeast(1)),
              ).lineCount
              count(item.inlines, widths.body, markerLines = markerLines)
              visit(item.children, widths.children, depth + 1)
            }
          }
          is FluidMdBlock.CodeBlock -> remaining -= block.code.lineSequence().take(remaining + 1).count()
          is FluidMdBlock.Table -> remaining -= block.rows.size + 1
          FluidMdBlock.Rule -> Unit
        }
      }
    }
    visit(FluidMarkdownParser.parse(markdown, options), widthPx)
    return remaining < 0
  }

  /** Anteprima misurabile su più righe. Riusa le annotazioni degli inline senza inserire
   * comandi, intestazioni o testi di servizio nel contenuto di una domanda compatta. */
  fun preview(
    markdown: String,
    style: FluidMarkdownStyle,
    options: FluidMarkdownOptions,
    onLinkClick: ((String) -> Unit)? = null,
  ): AnnotatedString = buildAnnotatedString {
    val code = style.code.toSpanStyle().copy(background = style.codeBackground)
    fun nextLine() { if (length > 0) append('\n') }
    fun inline(items: List<FluidMdInline>) {
      append(FluidMarkdownText.annotate(items, style.linkColor, code, onLinkClick))
    }
    fun blocks(items: List<FluidMdBlock>) {
      for (item in items) when (item) {
        is FluidMdBlock.Paragraph -> { nextLine(); inline(item.inlines) }
        is FluidMdBlock.Heading -> { nextLine(); inline(item.inlines) }
        is FluidMdBlock.CodeBlock -> { nextLine(); withStyle(code) { append(item.code) } }
        is FluidMdBlock.Quote -> blocks(item.blocks)
        is FluidMdBlock.ListBlock -> item.items.forEachIndexed { index, row ->
          nextLine()
          append(if (item.ordered) "${item.start + index}. " else "• ")
          inline(row.inlines)
          blocks(row.children)
        }
        is FluidMdBlock.Table -> {
          nextLine()
          inline(item.header.flatten())
          item.rows.forEach { nextLine(); inline(it.flatten()) }
        }
        FluidMdBlock.Rule -> Unit
      }
    }
    blocks(FluidMarkdownParser.parse(markdown, options))
  }

  /**
   * Lo stile del tema corrente.
   *
   * @param body la misura del corpo: di serie `bodyLarge`, una scheda piccola vuole `bodyMedium`.
   * @param headings le misure dei titoli livello per livello (vedi [FluidMarkdownStyle.headings]);
   *   vuota, i titoli sono due sole misure.
   */
  @Composable
  fun style(
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    blockSpacing: Dp = 8.dp,
    body: TextStyle = MaterialTheme.typography.bodyLarge,
    headings: List<TextStyle> = emptyList(),
  ): FluidMarkdownStyle {
    val typography = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val background = scheme.surfaceVariant.copy(alpha = 0.6f).compositeOver(scheme.surface)
    val syntax = remember(scheme, background) { markdownSyntax(scheme, background) }
    return FluidMarkdownStyle(
      body = body,
      heading = typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
      subheading = typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
      code = typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
      textColor = textColor,
      mutedColor = mutedColor,
      linkColor = scheme.primary,
      markerColor = scheme.primary,
      codeBackground = background,
      syntax = syntax,
      quoteBar = scheme.outlineVariant,
      blockSpacing = blockSpacing,
      headings = headings,
    )
  }

  /**
   * I titoli di una pagina di testo, una nota o un changelog: quattro misure in semigrassetto, da
   * `titleLarge` per `#` a `bodyLarge` dal `####`. Si passa a [style] come `headings`.
   */
  @Composable
  fun documentHeadings(): List<TextStyle> {
    val typography = MaterialTheme.typography
    return listOf(
      typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
      typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
      typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
      typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
    )
  }
}

/**
 * Il Markdown, disegnato: la risposta di un assistente come una nota, le novita' di una versione, il
 * testo di una guida. Titoli, elenchi (anche annidati), corsivo, grassetto, barrato, codice in linea e
 * a blocco (con la lingua in testa e il tasto "copia", il testo che scorre invece di essere
 * tagliato), link, citazioni, tabelle che scorrono, righe. Niente libreria esterna, niente
 * dipendenza dall'assistente: il parser e' [FluidMarkdownParser], puro Kotlin.
 *
 * **Un solo disegno per il testo che arriva e per quello arrivato.** Con [streaming] le parole nuove
 * sfumano dentro ([FluidRevealingText]); a risposta finita [streaming] torna falso e il nodo e' lo
 * stesso: non c'e' un secondo resa che prenda il posto del primo, quindi non c'e' un salto di misure
 * (PampAI ne aveva due, e un passaggio fra l'uno e l'altro da far sembrare uguali). Gli stili sono
 * quelli del testo in linea gia' a meta': `**` aperto resta `**` finche' il modello non lo chiude.
 * Un testo che non arriva mai a pezzi (una nota) lascia [streaming] falso e non ha nessuna sfumatura.
 *
 * @param streaming il testo sta ancora arrivando: i caratteri nuovi arrivano sfocati, uno dopo l'altro.
 * @param animateFirst anche il primo testo si rivela (la risposta e' appena nata); falso per una
 *   risposta vecchia riaperta, che e' gia' letta e non si anima.
 * @param onLinkClick cosa fa un tocco su un link; null apre l'indirizzo col gestore di sistema, **in sicurezza** (R39 · E-152):
 *   se nessuna app lo apre l'app non si chiude e l'engine lo dice («Nessuna app apre questo collegamento», [FluidSafeUri]).
 * @param selectable il testo si puo' selezionare e copiare (una nota, un changelog). Di serie no: in una
 *   card o in una bolla la selezione si prenderebbe il tocco lungo che e' del contenitore.
 *   R39 · P-87: con la tastiera fisica (`InputMode.Keyboard`) il testo selezionabile **non e' una fermata del Tab** e non
 *   prende Invio: dentro una scheda toccabile (un `clickable` esterno) il Tab passa oltre e Invio arriva alla scheda. Tocco,
 *   mouse e Ctrl+C restano quelli di sempre (appena si usa il dito o il mouse il testo torna a prendere il fuoco).
 * @param arrival come arriva il testo (M7): di serie carattere per carattere, qualche millisecondo dietro a quello
 *   arrivato. Un'app che vuole i blocchi gia' calcolati quando il testo appare (PampAI) chiede un ritardo piu' lungo
 *   (`FluidTextArrival.Streaming.copy(lagMillis = 300)`); `exit` dice cosa fa il testo vecchio di un blocco che cambia.
 */
@Composable
fun FluidMarkdown(
  markdown: String,
  modifier: Modifier = Modifier,
  streaming: Boolean = false,
  animateFirst: Boolean = streaming,
  style: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  strings: FluidMarkdownStrings = FluidMarkdownStrings.of(fluidLanguage()),
  options: FluidMarkdownOptions = FluidMarkdownOptions(),
  onLinkClick: ((String) -> Unit)? = null,
  selectable: Boolean = false,
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
) {
  FluidMarkdown(markdown, modifier, streaming, animateFirst, style, strings, options, onLinkClick, selectable, detection = null, arrival = arrival)
}

/**
 * Il renderer Markdown con [detection] nei paragrafi. Il riconoscimento parte quando il testo
 * ha finito di arrivare. I link scritti dall'autore conservano [onLinkClick].
 */
@Composable
fun FluidMarkdown(
  markdown: String,
  modifier: Modifier = Modifier,
  streaming: Boolean = false,
  animateFirst: Boolean = streaming,
  style: FluidMarkdownStyle = FluidMarkdownDefaults.style(),
  strings: FluidMarkdownStrings = FluidMarkdownStrings.of(fluidLanguage()),
  options: FluidMarkdownOptions = FluidMarkdownOptions(),
  onLinkClick: ((String) -> Unit)? = null,
  selectable: Boolean = false,
  detection: FluidTextDetection?,
  arrival: FluidTextArrival = FluidTextArrival.Streaming,
) {
  val blocks = remember(markdown, options) { FluidMarkdownParser.parse(markdown, options) }
  // R39 · E-152 · Senza `onLinkClick` il link lo apre l'engine, in sicurezza: l'indirizzo che nessuna app apre non chiude l'app.
  val safeOpen = rememberFluidSafeUriOpener()
  val openLink: (String) -> Unit = onLinkClick ?: safeOpen
  // Il passaggio in cui `streaming` torna falso porta spesso l'ultimo pezzo: anche i blocchi nati lì arrivano (M7).
  val was = remember { MarkdownStreamMemory() }
  SideEffect { was.streaming = streaming }
  val reveal = RevealMode(
    streaming = streaming,
    animateFirst = animateFirst,
    detection = detection.takeIf { options.links },
    // Attivare SelectionContainer ricompone il testo: non far rientrare da zero la risposta finita.
    wasStreaming = was.streaming && !selectable,
    // Solo l'ultimo blocco può avere una parola a metà: gli altri sono finiti, e la loro ultima parola non aspetta.
    tail = streaming && markdown.isNotEmpty() && !markdown.last().isWhitespace(),
    arrival = arrival,
  )
  val firstCount = remember { blocks.size }
  // R38 · E-139 (revisione B2) · Dentro un visore sigillato (`FluidViewerPolicy.sealed`) il Markdown non si seleziona,
  // qualunque cosa chieda chi lo compone: la selezione della piattaforma porta Copia e Condividi.
  if (selectable && !streaming && !currentFluidViewerSealed()) {
    // R39 · P-87 · Con la tastiera fisica il contenitore della selezione non e' un punto del fuoco: ne' una fermata del Tab ne'
    // un posto dove va Invio, che resta del `clickable` esterno. Col dito o il mouse (`InputMode.Touch`) e' quello di sempre.
    // Se ha gia' il fuoco (si e' selezionato col mouse e si preme Ctrl+C) lo tiene: Ctrl+C si legge su di lui.
    val inputModes = LocalInputModeManager.current
    var holdsFocus by remember { mutableStateOf(false) }
    SelectionContainer(
      modifier
        .focusProperties { canFocus = holdsFocus || inputModes.inputMode != InputMode.Keyboard }
        .onFocusChanged { holdsFocus = it.hasFocus },
    ) {
      MarkdownBlocks(blocks, firstCount, reveal, style, strings, openLink, Modifier.fillMaxWidth())
    }
  } else {
    MarkdownBlocks(blocks, firstCount, reveal, style, strings, openLink, if (options.lightweight) modifier else modifier.fillMaxWidth())
  }
}

@Composable
private fun MarkdownBlocks(
  blocks: List<FluidMdBlock>,
  firstCount: Int,
  reveal: RevealMode,
  style: FluidMarkdownStyle,
  strings: FluidMarkdownStrings,
  onLinkClick: ((String) -> Unit)?,
  modifier: Modifier,
) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(style.blockSpacing)) {
    blocks.forEachIndexed { index, block ->
      key(index) {
        // I blocchi che c'erano al primo passaggio sono gia' letti; quelli che si aprono dopo,
        // mentre il testo arriva, si rivelano carattere per carattere.
        FluidMarkdownBlock(block, style, strings, reveal.forBlock(fresh = index >= firstCount, last = index == blocks.lastIndex), onLinkClick)
      }
    }
  }
}

/** Il `streaming` del passaggio prima. */
private class MarkdownStreamMemory {
  var streaming = false
}

/** Come si rivela un blocco: se il testo sta arrivando, e se *questo* blocco e' nato adesso. */
private data class RevealMode(
  val streaming: Boolean,
  val animateFirst: Boolean,
  val fresh: Boolean = false,
  val detection: FluidTextDetection? = null,
  val wasStreaming: Boolean = false,
  /** Questo pezzo contiene la fine del testo arrivato, che può finire a metà parola. */
  val tail: Boolean = false,
  val arrival: FluidTextArrival = FluidTextArrival.Streaming,
) {
  fun forBlock(fresh: Boolean, last: Boolean) = copy(fresh = fresh, tail = tail && last)

  /**
   * Vero se i caratteri di questo blocco arrivano: sta arrivando (o ha appena finito, col pezzo arrivato insieme al
   * «fatto»), ed e' nuovo o il testo e' tutto nato adesso.
   */
  val animateThis: Boolean get() = (streaming || wasStreaming) && (animateFirst || fresh)
}

@Composable
private fun FluidMarkdownBlock(
  block: FluidMdBlock,
  style: FluidMarkdownStyle,
  strings: FluidMarkdownStrings,
  reveal: RevealMode,
  onLinkClick: ((String) -> Unit)?,
) {
  when (block) {
    is FluidMdBlock.Paragraph -> MarkdownText(block.inlines, style.body, style, reveal, onLinkClick, detection = reveal.detection)
    is FluidMdBlock.Heading -> MarkdownText(
      block.inlines,
      style.headingFor(block.level),
      style,
      reveal,
      onLinkClick,
    )
    is FluidMdBlock.ListBlock -> BoxWithConstraints {
      MarkdownList(block, 0, style, strings, reveal, onLinkClick, constraints.maxWidth, rememberTextMeasurer())
    }
    is FluidMdBlock.CodeBlock -> MarkdownCode(block, style, strings, reveal)
    is FluidMdBlock.Quote -> {
      val bar = style.quoteBar
      Column(
        Modifier
          .padding(start = QuoteIndent)
          .drawBehind {
            drawRoundRect(bar, Offset(-QuoteIndent.toPx(), 0f), Size(3.dp.toPx(), size.height), CornerRadius(1.5.dp.toPx()))
          },
        verticalArrangement = Arrangement.spacedBy(style.blockSpacing),
      ) {
        val muted = style.copy(textColor = style.mutedColor)
        block.blocks.forEachIndexed { index, inner ->
          key(index) { FluidMarkdownBlock(inner, muted, strings, reveal.copy(tail = reveal.tail && index == block.blocks.lastIndex), onLinkClick) }
        }
      }
    }
    is FluidMdBlock.Table -> MarkdownTable(block, style, onLinkClick)
    FluidMdBlock.Rule -> FluidHairline(Modifier.padding(vertical = 4.dp))
  }
}

@Composable
private fun MarkdownText(
  inlines: List<FluidMdInline>,
  textStyle: TextStyle,
  style: FluidMarkdownStyle,
  reveal: RevealMode,
  onLinkClick: ((String) -> Unit)?,
  modifier: Modifier = Modifier,
  detection: FluidTextDetection? = null,
) {
  val code = style.code.toSpanStyle().copy(background = style.codeBackground)
  val annotated = remember(inlines, style.linkColor, code, onLinkClick) {
    FluidMarkdownText.annotate(inlines, linkColor = style.linkColor, code = code, onLinkClick = onLinkClick)
  }
  if (detection != null) {
    DetectedTextContent(
      annotated,
      textStyle,
      style.textColor,
      detection,
      modifier,
      reveal.animateThis,
      reveal.streaming || reveal.wasStreaming,
      arrival = reveal.arrival,
      holdTail = reveal.tail,
    )
    return
  }
  FluidRevealingTextCore(
    text = annotated,
    style = textStyle,
    color = style.textColor,
    modifier = modifier,
    maxLines = Int.MAX_VALUE,
    overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
    onTextLayout = null,
    revealMillis = FluidRevealMillis,
    rewriteMillis = FluidRewriteMillis,
    softWrap = true,
    animateFirst = reveal.animateThis,
    reveal = reveal.streaming || reveal.wasStreaming,
    arrival = reveal.arrival,
    rewriteArrives = false,
    holdTail = reveal.tail,
  )
}

/** Un elenco: il segno (pallino o numero) a sinistra, il testo a destra, i figli rientrati sotto la voce. */
@Composable
private fun MarkdownList(
  list: FluidMdBlock.ListBlock,
  depth: Int,
  style: FluidMarkdownStyle,
  strings: FluidMarkdownStrings,
  reveal: RevealMode,
  onLinkClick: ((String) -> Unit)?,
  widthPx: Int,
  measurer: TextMeasurer,
) {
  val density = LocalDensity.current
  val widths = remember(list.ordered, list.start, list.items.size, depth, widthPx, style.body, measurer, density) {
    listWidths(list, depth, widthPx, style.body, measurer, density)
  }
  val firstItems = remember { list.items.size }
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    list.items.forEachIndexed { index, item ->
      key(index) {
        val lastItem = index == list.items.lastIndex
        val itemReveal = reveal.copy(fresh = reveal.fresh || index >= firstItems, tail = reveal.tail && lastItem && item.children.isEmpty())
        // Il pallino, il numero o la casella arrivano col primo carattere della voce, non prima (M7): fino ad allora
        // comparivano nitidi accanto a parole ancora in arrivo.
        val lead = remember { FluidRevealLead() }
        val leadModifier = Modifier.fluidRevealLead(lead, style.body, reveal.arrival).width(with(density) { widths.marker.toDp() })
        Row(verticalAlignment = Alignment.Top) {
          val checked = item.checked
          if (checked != null) {
            // Una voce da fare (3.0.1): la casella al posto del pallino, piena se fatta. Disegnata, non un
            // carattere: una casella che non c'e' nel font diventa un quadratino vuoto che non dice niente.
            Box(modifier = leadModifier, contentAlignment = Alignment.TopEnd) {
              FluidIcon(
                imageVector = if (checked) FluidIcons.CheckBox else FluidIcons.CheckBoxOutlineBlank,
                contentDescription = if (checked) strings.taskDone else strings.taskOpen,
                tint = style.markerColor,
                modifier = Modifier.padding(top = 2.dp).size(18.dp),
              )
            }
          } else {
            Text(
              text = listLabel(list, index, depth),
              style = style.body,
              color = style.markerColor,
              textAlign = TextAlign.End,
              modifier = leadModifier,
            )
          }
          CompositionLocalProvider(LocalFluidRevealLead provides lead) {
            MarkdownText(item.inlines, style.body, style, itemReveal, onLinkClick, modifier = Modifier.padding(start = ListGap))
          }
        }
        // La voce usa tutta la colonna del numero. I figli sono fuori dalla Row:
        // una volta esaurito il margine, non perdono ancora quella larghezza.
        if (item.children.isNotEmpty()) {
          Column(Modifier.padding(start = with(density) { widths.indent.toDp() }), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item.children.forEachIndexed { childIndex, child ->
              key(childIndex) {
                val childReveal = itemReveal.copy(tail = reveal.tail && lastItem && childIndex == item.children.lastIndex)
                if (child is FluidMdBlock.ListBlock) {
                  MarkdownList(child, depth + 1, style, strings, childReveal, onLinkClick, widths.children, measurer)
                } else {
                  FluidMarkdownBlock(child, style, strings, childReveal, onLinkClick)
                }
              }
            }
          }
        }
      }
    }
  }
}

/**
 * Un blocco di codice come lo si vuole in una chat: lingua in testa, tasto copia, e il testo che
 * **scorre** invece di essere tagliato. Una riga di codice tagliata a meta' non e' codice, e'
 * un'immagine di codice: qui la riga resta intera (`softWrap = false`) dentro uno scorrimento
 * orizzontale suo.
 */
@Composable
private fun MarkdownCode(block: FluidMdBlock.CodeBlock, style: FluidMarkdownStyle, strings: FluidMarkdownStrings, reveal: RevealMode) {
  val body = block.code
  val lang = CodeLanguage.of(block.language)
  val label = lang?.title ?: block.language ?: strings.codeLabel
  val ready = block.closed || !reveal.streaming
  val syntax = style.syntax
  // Finché cresce la stessa riga non rileggiamo le precedenti, anche con una stringa aperta.
  val colored = if (lang == null || syntax == null) AnnotatedString(body) else {
    val end = if (ready) body.length else body.lastIndexOf('\n') + 1
    val prefix = body.take(end)
    val done = remember(prefix, lang, syntax) { colorCode(prefix, lang, syntax) }
    if (end == body.length) done else buildAnnotatedString { append(done); append(body, end, body.length) }
  }
  val count = if (body.isEmpty()) 0 else body.count { it == '\n' } + 1
  val language = if (block.language == null) strings.codeLabel else stringResource(R.string.fluid_code_language, strings.codeLabel, label)
  val description = strings.codeBlockDescription.format(language) + ", " +
    pluralStringResource(R.plurals.fluid_code_lines, count, count)
  var reading by remember { mutableStateOf(false) }
  val toggle = stringResource(if (reading) R.string.fluid_code_close else R.string.fluid_code_read)
  val context = LocalContext.current
  var copied by remember(body) { mutableStateOf(false) }
  // R38 · E-139 (revisione B2) · Nel visore sigillato il blocco di codice non ha «Copia» né l'azione di TalkBack «Copia il
  // codice»: il codice si legge, non esce.
  val copyable = ready && !currentFluidViewerSealed()
  fun copyCode(): Boolean {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText(label, body))
    copied = true
    return true
  }
  val actions = buildList {
    if (copyable) add(CustomAccessibilityAction(strings.copyDescription, ::copyCode))
    add(CustomAccessibilityAction(toggle) { reading = !reading; true })
  }
  // Di serie il blocco è un solo nodo. La lettura dettagliata restituisce al testo
  // la navigazione nativa per riga, parola o carattere. I comandi restano fuori dalla selezione.
  val semantics = if (reading) Modifier.semantics {
    contentDescription = description
    customActions = actions
  } else Modifier.clearAndSetSemantics {
    contentDescription = description
    customActions = actions
  }
  LaunchedEffect(copied) {
    if (copied) {
      delay(1_600)
      copied = false
    }
  }
  Column(
    semantics
      .fillMaxWidth()
      .padding(vertical = 2.dp)
      .background(style.codeBackground, ContinuousCornerShape(FluidRadius.Control)),
  ) {
    DisableSelection {
      Row(
        modifier = Modifier.clearAndSetSemantics { }
          .fillMaxWidth()
          .padding(start = 14.dp, end = 6.dp, top = 6.dp)
          .heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = style.mutedColor, modifier = Modifier.weight(1f),
          maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        // La copia di un codice che sta ancora arrivando copierebbe mezza funzione: compare alla chiusura.
        if (copyable) {
          Row(
            modifier = Modifier
              .fluidPressable(
                onClick = { copyCode() },
                role = Role.Button,
                haptic = null,
              )
              .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FluidIcon(
              imageVector = if (copied) FluidIcons.Check else FluidIcons.ContentCopy,
              contentDescription = strings.copyDescription,
              tint = style.mutedColor,
              modifier = Modifier.size(14.dp),
            )
            Text(if (copied) strings.copied else strings.copy, style = MaterialTheme.typography.labelSmall, color = style.mutedColor)
          }
        }
      }
    }
    FluidRevealingTextCore(
      text = colored,
      style = style.code,
      color = if (style.code.color != Color.Unspecified) style.code.color else style.textColor,
      modifier = Modifier
        .horizontalScroll(rememberScrollState())
        .padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 12.dp),
      maxLines = Int.MAX_VALUE,
      overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
      onTextLayout = null,
      revealMillis = FluidRevealMillis,
      rewriteMillis = FluidRewriteMillis,
      softWrap = false,
      animateFirst = reveal.animateThis,
      reveal = reveal.streaming || reveal.wasStreaming,
      arrival = reveal.arrival,
      rewriteArrives = false,
      holdTail = reveal.tail,
    )
  }
}

/**
 * Una tabella che scorre invece di essere tagliata: le colonne di una tabella a quattro o cinque
 * voci, divise la larghezza dello schermo, restano larghe un pollice e il contenuto sparisce nei
 * puntini. Qui la tabella prende quello che le serve ([ColumnWidth] a colonna, mai meno dello
 * schermo) e lo schermo ci scorre sopra. L'intestazione e' in grassetto, le righe separate da un filo.
 */
@Composable
private fun MarkdownTable(table: FluidMdBlock.Table, style: FluidMarkdownStyle, onLinkClick: ((String) -> Unit)?) {
  val columns = table.columns.coerceAtLeast(1)
  val code = style.code.toSpanStyle().copy(background = style.codeBackground)
  BoxWithConstraints(Modifier.fillMaxWidth()) {
    val wanted = maxOf(maxWidth, ColumnWidth * columns)
    Box(
      Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .background(style.codeBackground, ContinuousCornerShape(FluidRadius.Control)),
    ) {
      Column(Modifier.width(wanted).padding(vertical = 4.dp)) {
        TableRow(table.header, table.aligns, columns, header = true, style, code, onLinkClick)
        table.rows.forEachIndexed { index, cells ->
          FluidHairline(Modifier.padding(horizontal = 10.dp), color = style.mutedColor.copy(alpha = 0.25f))
          key(index) { TableRow(cells, table.aligns, columns, header = false, style, code, onLinkClick) }
        }
      }
    }
  }
}

@Composable
private fun TableRow(
  cells: List<List<FluidMdInline>>,
  aligns: List<FluidMdAlign>,
  columns: Int,
  header: Boolean,
  style: FluidMarkdownStyle,
  code: SpanStyle,
  onLinkClick: ((String) -> Unit)?,
) {
  Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
    for (column in 0 until columns) {
      val cell = cells.getOrNull(column).orEmpty()
      val annotated = remember(cell, header, style.linkColor, code, onLinkClick) {
        val base = FluidMarkdownText.annotate(cell, linkColor = style.linkColor, code = code, onLinkClick = onLinkClick)
        if (header) AnnotatedString.Builder().apply { pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold)); append(base) }.toAnnotatedString() else base
      }
      Text(
        text = annotated,
        style = style.body.copy(fontSize = style.code.fontSize),
        color = style.textColor,
        textAlign = when (aligns.getOrNull(column)) {
          FluidMdAlign.Center -> TextAlign.Center
          FluidMdAlign.End -> TextAlign.End
          else -> TextAlign.Start
        },
        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
      )
    }
  }
}

/** Quanto e' larga, al minimo, una colonna di una tabella. */
private val ColumnWidth = 128.dp

/**
 * Dal testo in linea a un `AnnotatedString`: separato dalla resa perche' non vuole il tema e si
 * prova sul computer (la lunghezza, gli intervalli degli stili, i link).
 */
internal object FluidMarkdownText {

  fun annotate(
    inlines: List<FluidMdInline>,
    linkColor: Color,
    code: SpanStyle,
    onLinkClick: ((String) -> Unit)? = null,
  ): AnnotatedString = buildAnnotatedString {
    fun add(items: List<FluidMdInline>) {
      for (item in items) when (item) {
        is FluidMdInline.Text -> append(item.text)
        is FluidMdInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { add(item.children) }
        is FluidMdInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { add(item.children) }
        is FluidMdInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { add(item.children) }
        is FluidMdInline.Code -> withStyle(code) {
          pushStringAnnotation(DetectedTextCodeAnnotation, "")
          append(item.text)
          pop()
        }
        is FluidMdInline.Link -> {
          val styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
          val link = LinkAnnotation.Url(
            url = item.url,
            styles = styles,
            linkInteractionListener = onLinkClick?.let { callback -> LinkInteractionListener { callback(item.url) } },
          )
          withLink(link) { add(item.children) }
        }
      }
    }
    add(inlines)
  }
}
