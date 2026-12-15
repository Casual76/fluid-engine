package dev.antigravity.fluidengine.ui.fluid

/**
 * Il Markdown ridotto a un albero: titoli, paragrafi, elenchi (anche annidati), citazioni, blocchi
 * di codice, tabelle, righe, e in linea grassetto, corsivo, barrato, codice, link. **Nessuna riga
 * di Compose qui dentro**: e' il pezzo che le app avevano scritto ognuna per conto suo (tre
 * `MarkdownLite` da un centinaio di righe, una libreria esterna per le note, un secondo resa a
 * blocchi per lo streaming di una chat) e che si puo' provare sul computer. Lo disegna
 * [FluidMarkdown]; chi vuole solo il testo senza segni usa [FluidMarkdownParser.plainText].
 *
 * Nasce anche per il **testo che sta arrivando** (la risposta di un modello, una trascrizione). Uno
 * stream si ferma ovunque, quindi ogni costrutto aperto e mai chiuso ha una lettura sola e innocua:
 *  - un `**` o un `` ` `` senza chiusura resta testo (come fa un renderer vero: non si porta dietro
 *    tutto il paragrafo);
 *  - un blocco di codice senza la chiusura e' un [FluidMdBlock.CodeBlock] con `closed = false`, che
 *    la resa mostra gia' come blocco e non come tre apici nudi;
 *  - un'intestazione di tabella senza la riga dei trattini e' un paragrafo, e diventa tabella quando
 *    la riga arriva.
 *
 * Non si parlano gli HTML, le note a pie' di pagina, le definizioni di link: un testo da leggere
 * in una card o in una nota non le usa. I marcatori `[[chip]]` che un assistente scrive per i chip
 * sotto la risposta si possono togliere dal testo ([FluidMarkdownOptions.hideChipMarkers], spento
 * di serie: in una nota `[[cosi']]` e' un collegamento fra pagine, non un rumore).
 */
sealed interface FluidMdInline {
  data class Text(val text: String) : FluidMdInline
  data class Bold(val children: List<FluidMdInline>) : FluidMdInline
  data class Italic(val children: List<FluidMdInline>) : FluidMdInline
  data class Strike(val children: List<FluidMdInline>) : FluidMdInline
  data class Code(val text: String) : FluidMdInline
  data class Link(val children: List<FluidMdInline>, val url: String) : FluidMdInline
}

/** Come si allinea una colonna di una tabella. */
enum class FluidMdAlign { Start, Center, End }

/** Una voce di elenco: il suo testo, e i blocchi che le stanno sotto (un sotto-elenco, un paragrafo rientrato). */
data class FluidMdListItem(
  val inlines: List<FluidMdInline>,
  val children: List<FluidMdBlock> = emptyList(),
  /**
   * Una voce di un elenco di cose da fare (`- [ ] …`, `- [x] …`, 3.0.1): fatta o no. Null per una voce
   * qualunque.
   */
  val checked: Boolean? = null,
)

sealed interface FluidMdBlock {
  data class Paragraph(val inlines: List<FluidMdInline>) : FluidMdBlock

  /** [level] da 1 a 6; di serie chi lo disegna ne fa due misure sole (vedi `FluidMarkdownStyle.headings`). */
  data class Heading(val level: Int, val inlines: List<FluidMdInline>) : FluidMdBlock

  /** [start] e' il numero della prima voce di un elenco numerato (un elenco che comincia da 3 resta da 3). */
  data class ListBlock(val ordered: Boolean, val start: Int, val items: List<FluidMdListItem>) : FluidMdBlock

  /** [closed] falso: il testo e' ancora in arrivo e i tre apici di chiusura non ci sono. */
  data class CodeBlock(val language: String?, val code: String, val closed: Boolean) : FluidMdBlock

  data class Quote(val blocks: List<FluidMdBlock>) : FluidMdBlock

  data class Table(
    val header: List<List<FluidMdInline>>,
    val aligns: List<FluidMdAlign>,
    val rows: List<List<List<FluidMdInline>>>,
  ) : FluidMdBlock {
    val columns: Int get() = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)
  }

  data object Rule : FluidMdBlock
}

/**
 * @param hideChipMarkers toglie `[[tipo:valore]]` dal testo, **solo se il tipo e' conosciuto** ([chipTypes]: di serie `apri`,
 *   `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`, `segue`; R38: `[[1, 2]]`, `[[Idee]]`, `[[radar]]` restano
 *   testo; `[[promemoria]]`, senza valore, anche senza i due punti). Sono i marcatori che un assistente
 *   scrive per i chip sotto la risposta (a fine risposta diventano chip, e mostrarli mentre arrivano
 *   non dice niente): li accende l'interfaccia dell'assistente, e di serie restano testo perche'
 *   un testo qualunque (una nota, un changelog) puo' usare le parentesi doppie per se'. Toglie anche
 *   `[[segue:…]]` (i suggerimenti di seguito, R38 P-46). **Solo fuori dal codice** (R38, P-60): nei recinti
 *   e negli spezzoni `in linea` le parentesi doppie sono codice (`np.array([[1, 2]])`) e restano.
 * @param softBreak cosa diventa un a capo singolo dentro un paragrafo: uno spazio, come in Markdown.
 *   Chi vuole le righe cosi' come sono state scritte passa `"\n"`.
 * @param chipTypes (R38) i tipi di marcatore che [hideChipMarkers] toglie: **tutti**, quelli di serie compresi. Di serie
 *   [DefaultChipTypes], gli stessi di `ChipParser.KnownTypes` in `engine-ai` (che questo modulo non conosce: li tiene uguali la
 *   prova `R38ChipTypesParityTest`). Un'app con altri tipi (`[[radar]]`, `[[page:voti]]`) li passa anche a `AskInput.chipTypes`, con
 *   la stessa lista: `FluidMarkdownOptions.DefaultChipTypes + setOf("radar")`. Un tipo che **aggiunge** l'app (non di serie) vale con
 *   e senza i due punti (`[[radar]]`, `[[radar:Bologna]]`); un tipo di serie che l'app ripassa nell'elenco resta col suo comportamento
 *   (solo con i due punti e un valore, salvo [DefaultValuelessChipTypes], `promemoria`). **Un elenco vuoto spegne tutti i chip.**
 */
data class FluidMarkdownOptions(
  val hideChipMarkers: Boolean = false,
  val softBreak: String = " ",
  val chipTypes: Set<String> = DefaultChipTypes,
  /** Falso lascia solo l'etichetta dei link e gli indirizzi in chiaro, senza bersagli attivi. */
  val links: Boolean = true,
  /** Il sottoinsieme per le domande: niente titoli, righe o tabelle e niente enfasi dentro le parole. */
  val lightweight: Boolean = false,
) {
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(hideChipMarkers: Boolean = false, softBreak: String = " ", chipTypes: Set<String> = DefaultChipTypes) :
    this(hideChipMarkers, softBreak, chipTypes, true, false)

  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(hideChipMarkers: Boolean = this.hideChipMarkers, softBreak: String = this.softBreak, chipTypes: Set<String> = this.chipTypes) =
    FluidMarkdownOptions(hideChipMarkers, softBreak, chipTypes, links, lightweight)

  /** La firma di R37, senza [chipTypes] (R38): resta per chi e' compilato su R37. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  constructor(hideChipMarkers: Boolean = false, softBreak: String = " ") : this(hideChipMarkers, softBreak, DefaultChipTypes)

  /** La `copy` di R37, senza [chipTypes] (R38): i tipi delle opzioni di partenza restano com'erano. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun copy(hideChipMarkers: Boolean = this.hideChipMarkers, softBreak: String = this.softBreak): FluidMarkdownOptions =
    FluidMarkdownOptions(hideChipMarkers, softBreak, chipTypes, links, lightweight)

  companion object {
    /**
     * I tipi di marcatore di serie (R38): quelli che il prompt di PampAI chiede al modello e `segue`. Gli stessi di
     * `ChipParser.KnownTypes`.
     */
    val DefaultChipTypes: Set<String> = setOf("apri", "url", "conversazione", "luogo", "impostazioni", "promemoria", "segue")

    /** I tipi di serie senza valore, che valgono anche senza i due punti (`[[promemoria]]`). Come `ChipParser.ValuelessTypes`. */
    val DefaultValuelessChipTypes: Set<String> = setOf("promemoria")
  }
}

object FluidMarkdownParser {

  fun parse(markdown: String, options: FluidMarkdownOptions = FluidMarkdownOptions()): List<FluidMdBlock> =
    blocks(markdown.replace("\r\n", "\n").replace('\r', '\n').lines(), options)

  // ---- i blocchi ---------------------------------------------------------------------------------

  private const val MaxNesting = 12

  private class QuoteParent(
    val lines: List<String>,
    val resume: Int,
    val blocks: ArrayList<FluidMdBlock>,
    val levels: Int,
    val lists: ArrayDeque<ListLevel>,
  )

  // La pila segue i rientri, senza chiamare di nuovo blocks su ogni suffisso.
  // Le liste restano mutabili soltanto durante la costruzione del documento.
  private class ListLevel(val indent: Int, val ordered: Boolean) {
    val items = ArrayList<FluidMdListItem>()
    var children = ArrayList<FluidMdBlock>()
  }

  private fun blocks(source: List<String>, options: FluidMarkdownOptions): List<FluidMdBlock> {
    var lists = ArrayDeque<ListLevel>()
    var lines = source
    var out = ArrayList<FluidMdBlock>()
    var quoteDepth = 0
    val parents = ArrayDeque<QuoteParent>()
    var i = 0
    val paragraph = ArrayList<String>()

    // Anche un titolo o un separatore rientrato appartiene all'ultima voce.
    // Scriverlo alla radice lo sposterebbe dopo tutte le voci successive.
    fun currentBlocks(): ArrayList<FluidMdBlock> = lists.lastOrNull()?.children ?: out

    fun flushParagraph() {
      if (paragraph.isEmpty()) return
      val text = paragraph.joinToString("\n") { it.trim() }
      paragraph.clear()
      out += FluidMdBlock.Paragraph(flowInlines(text, options))
    }

    while (true) {
      if (i == lines.size) {
        flushParagraph()
        val parent = parents.removeLastOrNull() ?: return out
        var inner: List<FluidMdBlock> = out
        repeat(parent.levels) { inner = listOf(FluidMdBlock.Quote(inner)) }
        out = parent.blocks
        lists = parent.lists
        currentBlocks().addAll(inner)
        lines = parent.lines
        i = parent.resume
        quoteDepth -= parent.levels
        continue
      }
      val line = lines[i]
      val trimmed = line.trim()
      val rule = !options.lightweight && isRule(trimmed)
      val marker = if (rule) null else listMarker(line)
      val indent = marker?.indent ?: indentOf(line)
      if (trimmed.isNotEmpty()) {
        while (lists.isNotEmpty() && (lists.last().indent > indent || (marker == null && lists.last().indent == indent))) {
          lists.removeLast()
        }
      }
      when {
        trimmed.isEmpty() -> {
          flushParagraph()
          if (lines.getOrNull(i + 1)?.let(::listMarker) == null) {
            if (options.hideChipMarkers && !options.lightweight && lists.isNotEmpty()) {
              val child = nestedAfterParagraphs(lines, i + 1, lists.last(), options)
              if (child != null) {
                i = child
                continue
              }
            }
            lists.clear()
          }
          i++
        }

        isFence(trimmed) -> {
          flushParagraph()
          val (code, next) = fenced(lines, i, trimmed, null)
          currentBlocks().add(code)
          i = next
        }

        rule -> {
          flushParagraph()
          currentBlocks().add(FluidMdBlock.Rule)
          i++
        }

        !options.lightweight && headingLevel(trimmed) > 0 -> {
          flushParagraph()
          val level = headingLevel(trimmed)
          val body = trimmed.substring(level).trimStart()
          val end = body.indexOfLast { it != '#' } + 1
          // Solo i cancelletti staccati chiudono il titolo. «Imparare C#» resta intero.
          val content = if (end in 1 until body.length && body[end - 1].isWhitespace()) body.take(end).trimEnd() else body
          currentBlocks().add(FluidMdBlock.Heading(level, inlines(content, options)))
          i++
        }

        startsQuote(line) -> {
          flushParagraph()
          val start = i
          while (i < lines.size && startsQuote(lines[i])) i++
          // Consuma in un passaggio i livelli comuni, anche migliaia di «>». Il limite riguarda
          // le cornici disegnate (e quindi anche equals, plainText e Compose), mai il testo.
          val group = lines.subList(start, i)
          val levels = group.minOf { quotePrefix(it, Int.MAX_VALUE).first }
          val nest = minOf(levels, MaxNesting - quoteDepth)
          // Senza altre cornici, non ricreare una profondità arbitraria alternando
          // una citazione a una lista. Continua a leggere le righe nel loro ordine.
          if (nest == 0) lists.clear()
          parents.addLast(QuoteParent(lines, i, out, nest, lists))
          lists = ArrayDeque()
          quoteDepth += nest
          // Rimuovere solo il prefisso comune. Dentro un recinto anche «>» può essere codice.
          lines = group.map { row -> row.substring(quotePrefix(row, levels).second) }
          i = 0
          out = ArrayList()
        }

        !options.lightweight && isTableStart(lines, i) -> {
          flushParagraph()
          val header = splitRow(lines[i])
          val aligns = splitRow(lines[i + 1]).map { alignOf(it) }
          i += 2
          val rows = ArrayList<List<List<FluidMdInline>>>()
          while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
            rows += splitRow(lines[i]).map { inlines(it, options) }
            i++
          }
          currentBlocks().add(FluidMdBlock.Table(header.map { inlines(it, options) }, aligns, rows))
        }

        marker != null && (paragraph.isEmpty() || marker.number == null || marker.number == 1) -> {
          flushParagraph()
          val ordered = marker.number != null
          if (lists.lastOrNull()?.indent == indent && lists.last().ordered != ordered) lists.removeLast()
          // Oltre il limite visivo le voci sono sorelle. Il loro rientro reale continua
          // a delimitare il codice e le continuazioni, anche a migliaia di livelli.
          if (lists.isEmpty() || (indent > lists.last().indent && lists.size < MaxNesting)) {
            val level = ListLevel(indent, ordered)
            currentBlocks().add(FluidMdBlock.ListBlock(ordered, marker.number ?: 1, level.items))
            lists.addLast(level)
          }
          val level = lists.last()
          level.children = ArrayList()
          val opening = marker.text.trim()
          if (isFence(opening)) {
            val (code, next) = fenced(lines, i, opening, marker)
            level.children.add(code)
            level.items += FluidMdListItem(emptyList(), level.children)
            i = next
          } else {
            val text = StringBuilder(marker.text)
            i++
            while (i < lines.size) {
              val next = lines[i]
              val body = next.trim()
              if (!continuesItem(lines, i, indent, options, body)) break
              text.append('\n').append(body)
              i++
            }
            val task = TaskItem.matchEntire(text)
            val checked = task?.groupValues?.get(1)?.let { it != " " }
            val body = task?.groupValues?.get(2) ?: text.toString()
            level.items += FluidMdListItem(flowInlines(body, options), level.children, checked)
          }
        }

        else -> {
          lists.clear()
          paragraph += line
          i++
        }
      }
    }
  }

  private fun continuesItem(
    lines: List<String>, index: Int, indent: Int, options: FluidMarkdownOptions, body: String,
  ): Boolean {
    val line = lines[index]
    return body.isNotEmpty() && indentOf(line) > indent && listMarker(line) == null &&
      !startsQuote(line) && !isFence(body) &&
      (options.lightweight || (headingLevel(body) == 0 && !isRule(body) && !isTableStart(lines, index)))
  }

  /**
   * Dopo la rimozione dei chip la sottovoce può essere separata dalla madre
   * da paragrafi rientrati. Solo una sottovoce effettiva conferma il legame.
   * In sua assenza la pila si chiude come prima. La visita termina al primo
   * altro blocco e non riparte da ciascuna riga vuota.
   */
  private fun nestedAfterParagraphs(
    lines: List<String>, start: Int, parent: ListLevel, options: FluidMarkdownOptions,
  ): Int? {
    if (start >= lines.size || indentOf(lines[start]) <= parent.indent) return null
    val paragraphs = ArrayList<IntRange>()
    var i = start
    while (i < lines.size) {
      val first = i
      while (i < lines.size && continuesItem(lines, i, parent.indent, options, lines[i].trim())) i++
      if (i > first) paragraphs += first until i
      if (i == lines.size || paragraphs.isEmpty()) return null
      if (lines[i].isBlank()) {
        if (i == first) return null
        i++
        continue
      }
      val child = listMarker(lines[i]) ?: return null
      if (child.indent <= parent.indent || isRule(lines[i].trim())) return null
      // Un numero diverso da 1 non interrompe un paragrafo ancora aperto.
      if (i > first && child.number != null && child.number != 1) return null
      for (range in paragraphs) {
        val text = range.joinToString("\n") { lines[it].trim() }
        parent.children += FluidMdBlock.Paragraph(flowInlines(text, options))
      }
      return i
    }
    return null
  }

  /** Un recinto sulla riga della voce termina alla prima riga non rientrata, come in
   * ChipParser. Il prefisso e il corpo sono entrambi misurati in colonne, non in caratteri. */
  private fun fenced(lines: List<String>, start: Int, opening: String, marker: Marker?): Pair<FluidMdBlock.CodeBlock, Int> {
    val mark = opening.first()
    val size = opening.takeWhile { it == mark }.length
    val language = opening.substring(size).trim().substringBefore(' ').takeIf { it.isNotBlank() }
    var i = start + 1
    var closed = false
    val margin = if (marker == null) 0 else {
      val prefix = lines[start].length - marker.text.length
      var columns = prefix
      for (j in 0 until prefix) if (lines[start][j] == '\t') columns += 3
      columns
    }
    // Per ogni riga misura il prefisso fino al margine, completando l'eventuale tab.
    // Se il tab è comune anche alla chiusura, l'intero tab appartiene all'elenco.
    // Con rientri misti solo le colonne comuni vanno invece tolte dal codice.
    var common = Int.MAX_VALUE
    while (i < lines.size) {
      val line = lines[i]
      val trimmed = line.trim()
      if (marker != null && trimmed.isNotEmpty()) {
        val indent = indentOf(line, margin)
        if (indent <= marker.indent) break
        common = minOf(common, indent)
      }
      if (trimmed.length >= size && trimmed.all { it == mark }) {
        closed = true
        break
      }
      i++
    }
    if (common == Int.MAX_VALUE) common = margin
    val code = lines.subList(start + 1, i).joinToString("\n") { dropIndent(it, common) }
    return FluidMdBlock.CodeBlock(language, code, closed) to if (closed) i + 1 else i
  }

  /** Il solo tab tagliato dal margine lascia spazi. I successivi restano tab. */
  private fun dropIndent(line: String, columns: Int): String {
    var n = 0
    var i = 0
    while (i < line.length && n < columns) {
      when (line[i]) {
        ' ' -> n++
        '\t' -> n += 4
        else -> break
      }
      i++
    }
    return if (n > columns) " ".repeat(n - columns) + line.substring(i) else line.substring(i)
  }

  private class Marker(val indent: Int, val number: Int?, val text: String)

  private fun listMarker(line: String): Marker? {
    val indent = indentOf(line)
    val rest = line.trimStart(' ', '\t')
    Bullet.matchEntire(rest)?.let { return Marker(indent, null, it.groupValues[1]) }
    Numbered.matchEntire(rest)?.let { return Marker(indent, it.groupValues[1].toIntOrNull(), it.groupValues[2]) }
    return null
  }

  private fun indentOf(line: String, stopAt: Int = Int.MAX_VALUE): Int {
    var n = 0
    for (c in line) {
      if (n >= stopAt) break
      when (c) {
        ' ' -> n++
        '\t' -> n += 4
        else -> return n
      }
    }
    return n
  }

  private fun isFence(trimmed: String): Boolean = fenceOpen(trimmed) != null

  /**
   * Una riga che apre un recinto: i segni e quanti sono. Un recinto di apici non ha altri apici nella riga di apertura
   * (R38: `` ```print(1)``` stampa `` e' uno spezzone in linea, non un recinto non chiuso che si mangia il resto); con la
   * tilde la riga puo' averne. Lo stesso criterio di `ChipParser`, in `engine-ai`.
   */
  private fun fenceOpen(trimmed: String): Pair<Char, Int>? {
    if (!(trimmed.startsWith("```") || trimmed.startsWith("~~~"))) return null
    val mark = trimmed[0]
    val run = trimmed.takeWhile { it == mark }.length
    if (mark == '`' && trimmed.indexOf('`', run) >= 0) return null
    return mark to run
  }

  // Come CodeSpans di ChipParser, il prefisso originale ammette solo spazio e tab.
  // trimStart() consumerebbe anche U+00A0 e spezzerebbe un codice in linea.
  private fun startsQuote(line: String): Boolean = quotePrefix(line, 1).first > 0

  private fun quotePrefix(line: String, limit: Int): Pair<Int, Int> {
    var count = 0
    var from = 0
    while (count < limit) {
      var i = from
      while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
      if (line.getOrNull(i) != '>') break
      count++
      from = i + if (line.getOrNull(i + 1) == ' ') 2 else 1
    }
    return count to from
  }

  private fun headingLevel(line: String): Int {
    var n = 0
    while (n < 7 && line.getOrNull(n) == '#') n++
    return if (n in 1..6 && n < line.length && line[n] in " \t\u000B\u000C") n else 0
  }

  private fun isRule(trimmed: String): Boolean {
    if (trimmed.length < 3 || trimmed.first() !in "-*_") return false
    var marks = 0
    for (c in trimmed) {
      if (c == trimmed.first()) marks++ else if (!c.isWhitespace()) return false
    }
    return marks >= 3
  }

  private fun isTableStart(lines: List<String>, i: Int): Boolean {
    val head = lines[i]
    val delimiter = lines.getOrNull(i + 1) ?: return false
    if (!head.contains('|') || !delimiter.contains('-')) return false
    val cells = splitRow(delimiter)
    return cells.isNotEmpty() && cells.size == splitRow(head).size && cells.all { TableDelimiter.matches(it.trim()) }
  }

  private fun splitRow(row: String): List<String> {
    var trimmed = row.trim()
    if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
    if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) trimmed = trimmed.dropLast(1)
    val cells = ArrayList<String>()
    val current = StringBuilder()
    var i = 0
    while (i < trimmed.length) {
      val c = trimmed[i]
      if (c == '\\' && i + 1 < trimmed.length && trimmed[i + 1] == '|') {
        current.append('|')
        i += 2
        continue
      }
      if (c == '|') {
        cells += current.toString().trim()
        current.setLength(0)
      } else {
        current.append(c)
      }
      i++
    }
    cells += current.toString().trim()
    return cells
  }

  private fun alignOf(cell: String): FluidMdAlign {
    val c = cell.trim()
    return when {
      c.startsWith(":") && c.endsWith(":") -> FluidMdAlign.Center
      c.endsWith(":") -> FluidMdAlign.End
      else -> FluidMdAlign.Start
    }
  }

  // ---- il testo in linea ---------------------------------------------------------------------------

  /** Grassetto, corsivo, barrato, codice e link in una riga; un segno aperto e mai chiuso resta testo. */
  fun inlines(text: String, options: FluidMarkdownOptions = FluidMarkdownOptions()): List<FluidMdInline> {
    val source = if (options.hideChipMarkers) withoutChipMarkers(text, options.chipTypes) else text
    return InlineParser(source, options).parse(0, source.length)
  }

  /** I marcatori non attraversano un a capo. Gli apici invece possono farlo.
   * Applica softBreak solo dopo avere escluso il codice e filtrato i marcatori. */
  private fun flowInlines(text: String, options: FluidMarkdownOptions): List<FluidMdInline> {
    val filtered = if (options.hideChipMarkers) withoutChipMarkers(text, options.chipTypes) else text
    val source = filtered.replace("\n", options.softBreak)
    return InlineParser(source, options).parse(0, source.length)
  }

  /**
   * Toglie `[[id]]`, `[[id:valore]]` e `[[segue:…]]` dal testo, ma **solo fuori dal codice in linea** (R38, P-60): quello che sta
   * in uno spezzone `` `come questo` `` e' codice, e `` `np.array([[1, 2]])` `` resta com'e'. I recinti non passano da qui (sono
   * blocchi, anche non chiusi) e non si toccano. Uno spezzone si legge come lo legge [InlineParser]: una serie di apici si
   * chiude su una serie uguale, `\`` non apre niente. Un marcatore che contiene un pezzo di codice non e' un marcatore.
   */
  private fun withoutChipMarkers(text: String, types: Set<String>): String {
    if (!text.contains("[[")) return text
    val markers = chipMarkers(types)
    val out = StringBuilder(text.length)
    var from = 0
    for (span in inlineCodeSpans(text)) {
      out.append(withoutMarkers(text.substring(from, span.first), markers, startsLine = from == 0))
      out.append(text, span.first, span.last + 1)
      from = span.last + 1
    }
    out.append(withoutMarkers(text.substring(from), markers, startsLine = from == 0))
    return out.toString()
  }

  /**
   * Toglie i marcatori da un pezzo di testo fuori dal codice. Uno tolto lascia un segno e, se stava dentro un altro
   * (`[[segue:[[apri:X]]]]`), il guscio che resta se ne va con lui (al piu' tre livelli); un `[[segue:]]` scritto da solo non e' un
   * guscio e resta. Come in `ChipParser`, in `engine-ai`.
   *
   * R39 · P-86 (N-E2): a meta' frase il marcatore si porta dietro uno dei due spazi che aveva intorno, e quello davanti alla
   * punteggiatura (vedi [dropGone]); la stessa regola di `ChipParser`, perche' il testo mostrato e quello salvato restino uguali.
   *
   * @param startsLine vero se il pezzo comincia dove comincia il testo; falso se prima c'e' uno spezzone di codice in linea
   *   sulla stessa riga, che conta come testo.
   */
  private fun withoutMarkers(segment: String, markers: ChipMarkerSet, startsLine: Boolean = true): String {
    if (!segment.contains("[[")) return segment
    val gone = ChipGone.toString()
    var s = markers.marker.replace(segment, gone)
    if (s == segment) return segment
    repeat(3) {
      val next = markers.shell.replace(s, gone)
      if (next == s) return dropGone(s, startsLine)
      s = next
    }
    return dropGone(s, startsLine)
  }

  /** La punteggiatura che si attacca alla parola di prima: davanti non resta lo spazio che c'era per il marcatore. */
  private const val ChipClosingPunctuation = ".,;:!?)]}\u2026\u00bb\u201d\u2019%"

  /**
   * Toglie i segni lasciati dai marcatori e, **solo accanto a ciascuno**, sistema gli spazi (e i tab): fra due parole ne resta
   * uno (si toglie quello dopo), davanti alla punteggiatura nessuno. Se prima del marcatore non c'e' testo (e' a inizio riga,
   * magari dopo il segno di una voce o di una citazione) non si tocca niente. Come `ChipParser.dropGone`, in `engine-ai`.
   */
  private fun dropGone(s: String, startsLine: Boolean): String {
    if (s.indexOf(ChipGone) < 0) return s
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      val c = s[i]
      if (c != ChipGone) {
        out.append(c)
        i++
        continue
      }
      i++
      var right = i
      while (right < s.length && (s[right] == ' ' || s[right] == '\t')) right++
      var left = out.length
      while (left > 0 && (out[left - 1] == ' ' || out[left - 1] == '\t')) left--
      val hasLeft = left < out.length
      val hasRight = right > i
      if (!hasLeft || !textBeforeMarker(out, left, startsLine)) continue
      val punctuation = right < s.length && s[right] in ChipClosingPunctuation
      if (punctuation) out.setLength(left)
      if (hasRight) i = right
    }
    return out.toString()
  }

  /** C'e' testo sulla riga prima di [end] (gli spazi finali gia' esclusi)? Il solo segno di una voce o di una citazione non lo e'. */
  private fun textBeforeMarker(out: CharSequence, end: Int, startsLine: Boolean): Boolean {
    var start = end
    while (start > 0 && out[start - 1] != '\n') start--
    var from = start
    while (from < end && (out[from] == ' ' || out[from] == '\t')) from++
    if (from == end) return start == 0 && !startsLine
    return !onlyListOrQuoteSign(out.subSequence(from, end).toString())
  }

  /**
   * Una riga fatta solo del segno di una citazione (`>`, anche piu' di uno) e di una voce (`-`, `*`, `+`, `•`, `1.`, `1)`), con
   * spazi. Come `ChipParser.onlySign`, in `engine-ai`: a mano, perche' un'espressione con un gruppo ripetuto fa traboccare la pila.
   */
  private fun onlyListOrQuoteSign(s: String): Boolean {
    var i = 0
    fun blanks() {
      while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
    }
    blanks()
    while (i < s.length && s[i] == '>') {
      i++
      blanks()
    }
    if (i < s.length) {
      val c = s[i]
      if (c == '-' || c == '*' || c == '+' || c == '\u2022') {
        i++
      } else if (c in '0'..'9') {
        var digits = 0
        while (i < s.length && s[i] in '0'..'9' && digits < 5) {
          i++
          digits++
        }
        if (digits > 4 || i == s.length || (s[i] != '.' && s[i] != ')')) return false
        i++
      } else {
        return false
      }
      blanks()
    }
    return i == s.length
  }

  /** Dove stanno gli spezzoni di codice in linea di [text], come intervalli di indici (estremi compresi). */
  private fun inlineCodeSpans(text: String): List<IntRange> {
    val out = ArrayList<IntRange>()
    var i = 0
    while (i < text.length) {
      val c = text[i]
      if (c == '\\' && i + 1 < text.length && text[i + 1] in Escapable) {
        i += 2
      } else if (c == '`') {
        val run = backtickRun(text, i)
        val close = findBacktickRun(text, i + run, run)
        if (close < 0) {
          i += run
        } else {
          out += i until close + run
          i = close + run
        }
      } else {
        i++
      }
    }
    return out
  }

  private fun backtickRun(text: String, at: Int): Int {
    var n = 0
    while (at + n < text.length && text[at + n] == '`') n++
    return n
  }

  /** Dove comincia, da [from], una serie di esattamente [length] apici; -1 se non c'e'. */
  private fun findBacktickRun(text: String, from: Int, length: Int): Int {
    var i = from
    while (i < text.length) {
      if (text[i] == '`') {
        val run = backtickRun(text, i)
        if (run == length) return i
        i += run
      } else {
        i++
      }
    }
    return -1
  }

  private class InlineParser(private val s: String, private val options: FluidMarkdownOptions) {

    fun parse(from: Int, to: Int, depth: Int = 0): List<FluidMdInline> {
      if (depth >= MaxNesting) return listOf(FluidMdInline.Text(s.substring(from, to)))
      val out = ArrayList<FluidMdInline>()
      val plain = StringBuilder()
      fun flush() {
        if (plain.isNotEmpty()) {
          out += FluidMdInline.Text(plain.toString())
          plain.setLength(0)
        }
      }
      // Una ricerca senza esito vale soltanto per le posizioni che ha visitato:
      // gli apici di due link possono farle saltare un tratto che parse leggerà
      // invece come testo. Un bit per tipo, solo se incontriamo un'apertura.
      // Se ha successo, parse avanza oltre la parte marcata. I figli hanno
      // intervalli e memoria propri.
      var visited: ByteArray? = null
      fun emphasis(start: Int, mark: Char, count: Int): Int {
        val body = start + count
        if (body >= to || s[body].isWhitespace()) return -1
        if ((mark == '_' || options.lightweight) && !boundaryBefore(start)) return -1
        val bit = when (mark) {
          '*' -> count
          '_' -> count shl 2
          else -> 16
        }
        val seen = visited ?: ByteArray(to - from).also { visited = it }
        return closer(body, mark, count, to, seen, from, bit)
      }
      var i = from
      while (i < to) {
        val c = s[i]
        when {
          c == '\\' && i + 1 < to && s[i + 1] in Escapable -> {
            plain.append(s[i + 1])
            i += 2
          }

          c == '`' -> {
            val run = runLength(i, '`', to)
            val close = findRun(i + run, '`', run, to)
            if (close < 0) {
              plain.append(s, i, i + run)
              i += run
            } else {
              flush()
              var code = s.substring(i + run, close)
              if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.isNotBlank()) code = code.substring(1, code.length - 1)
              out += FluidMdInline.Code(code)
              i = close + run
            }
          }

          (c == '*' || c == '_') && i + 1 < to && s[i + 1] == c -> {
            val end = emphasis(i, c, 2)
            if (end > i + 2) {
              flush()
              out += FluidMdInline.Bold(parse(i + 2, end, depth + 1))
              i = end + 2
            } else {
              plain.append(c).append(c)
              i += 2
            }
          }

          (c == '*' || c == '_') -> {
            val end = emphasis(i, c, 1)
            if (end > i + 1) {
              flush()
              out += FluidMdInline.Italic(parse(i + 1, end, depth + 1))
              i = end + 1
            } else {
              plain.append(c)
              i++
            }
          }

          !options.lightweight && c == '~' && i + 1 < to && s[i + 1] == '~' -> {
            val end = emphasis(i, c, 2)
            if (end > i + 2) {
              flush()
              out += FluidMdInline.Strike(parse(i + 2, end, depth + 1))
              i = end + 2
            } else {
              plain.append("~~")
              i += 2
            }
          }

          c == '[' || (c == '!' && s.getOrNull(i + 1) == '[') -> {
            val link = linkAt(if (c == '!') i + 1 else i, to)
            if (link == null) {
              plain.append(c)
              i++
            } else {
              flush()
              val label = parse(link.textFrom, link.textTo, depth + 1).ifEmpty { listOf(FluidMdInline.Text(link.url)) }
              if (options.links) out += FluidMdInline.Link(label, link.url) else out.addAll(label)
              i = link.end
            }
          }

          options.links && c == 'h' && (s.startsWith("http://", i) || s.startsWith("https://", i)) && (i == from || !s[i - 1].isLetterOrDigit()) -> {
            var end = i
            while (end < to && !s[end].isWhitespace() && s[end] !in UrlStop) end++
            // La punteggiatura che chiude la frase non e' dell'indirizzo.
            while (end > i && s[end - 1] in UrlTrail) end--
            val url = s.substring(i, end)
            flush()
            out += FluidMdInline.Link(listOf(FluidMdInline.Text(url)), url)
            i = end
          }

          else -> {
            plain.append(c)
            i++
          }
        }
      }
      flush()
      return out
    }

    private fun runLength(at: Int, ch: Char, to: Int): Int {
      var n = 0
      while (at + n < to && s[at + n] == ch) n++
      return n
    }

    /** Dove comincia, da [from], una serie di esattamente [length] [ch]; -1 se non c'e'. */
    private fun findRun(from: Int, ch: Char, length: Int, to: Int): Int {
      var i = from
      while (i < to) {
        if (s[i] == ch) {
          val run = runLength(i, ch, to)
          if (run == length) return i
          i += run
        } else {
          i++
        }
      }
      return -1
    }

    /**
     * Dove chiude il segno [ch] ripetuto [count] volte che si e' aperto prima di [from]: la prima serie
     * non preceduta da uno spazio (un segno attaccato a uno spazio e' un segno aperto, non uno chiuso).
     * Il corsivo a un segno salta le serie piu' lunghe (un `**` li' dentro e' un grassetto, aperto o
     * chiuso), il grassetto accetta una serie piu' lunga e chiude con le sue ultime due (`**a *b***`).
     * Non si guarda dentro il codice, e `_` dentro una parola ("snake_case") non chiude niente.
     * -1 se non chiude.
     */
    private fun closer(from: Int, ch: Char, count: Int, to: Int, seen: ByteArray, base: Int, bit: Int): Int {
      var i = from
      while (i < to) {
        val flags = seen[i - base].toInt()
        if (flags and bit != 0) return -1
        seen[i - base] = (flags or bit).toByte()
        val c = s[i]
        if (c == '`') {
          val run = runLength(i, '`', to)
          val close = findRun(i + run, '`', run, to)
          i = if (close < 0) i + run else close + run
          continue
        }
        if (c == '\\') {
          i += 2
          continue
        }
        if (c == ch) {
          val run = runLength(i, ch, to)
          val candidate = if (count == 1) (if (run == 1) i else -1) else (if (run >= count) i + (run - count) else -1)
          if (candidate > from && !s[candidate - 1].isWhitespace()) {
            val after = candidate + count
            val inWord = (ch == '_' || options.lightweight) && after < to && s[after].isLetterOrDigit()
            if (!inWord) return candidate
          }
          // Tutta la serie è stata esaminata. Un'apertura successiva può
          // ripartire nel mezzo di migliaia di asterischi o trattini bassi.
          for (j in i + 1 until i + run) {
            seen[j - base] = (seen[j - base].toInt() or bit).toByte()
          }
          i += run
          continue
        }
        i++
      }
      return -1
    }

    /** `_` apre un corsivo solo all'inizio di una parola: "snake_case_name" e' un nome. */
    private fun boundaryBefore(i: Int): Boolean = i == 0 || !s[i - 1].isLetterOrDigit()

    private class LinkSpan(val textFrom: Int, val textTo: Int, val url: String, val end: Int)

    // Per ogni apertura conserva l'indice della chiusura. Durante la scansione le stesse
    // celle formano la pila delle aperture pendenti (indici negativi). Nessun suffisso riletto.
    private val pairs by lazy(LazyThreadSafetyMode.NONE) {
      if (!s.contains("](")) return@lazy null
      val result = IntArray(s.length)
      var bracket = -1
      var paren = -1
      var escaped = false
      for (i in s.indices) {
        val c = s[i]
        when (c) {
          '[' -> if (!escaped) { result[i] = -bracket - 2; bracket = i }
          ']' -> if (!escaped && bracket >= 0) {
            val open = bracket
            bracket = -result[open] - 2
            result[open] = i
          }
          '(' -> { result[i] = -paren - 2; paren = i }
          ')' -> if (paren >= 0) {
            val open = paren
            paren = -result[open] - 2
            result[open] = i
          }
          '\n' -> paren = -1
        }
        escaped = !escaped && c == '\\'
      }
      result
    }

    /** `[testo](indirizzo)` che comincia in [open]; null se non e' un link intero. */
    private fun linkAt(open: Int, to: Int): LinkSpan? {
      val match = pairs ?: return null
      val close = match[open]
      if (close <= open || close + 1 >= to || s[close + 1] != '(') return null
      val end = match[close + 1]
      if (end <= close || end >= to) return null
      val url = s.substring(close + 2, end).trim().substringBefore(' ').trim('<', '>')
      if (url.isEmpty()) return null
      return LinkSpan(open + 1, close, url, end + 1)
    }
  }

  // ---- il testo senza segni ------------------------------------------------------------------------

  /**
   * Lo stesso testo senza i segni: per la voce di sistema (che leggerebbe gli asterischi), per
   * un'anteprima in cronologia, per la condivisione in chiaro. Il codice e' rumore detto ad alta
   * voce e di default si salta; le voci di un elenco restano una per riga.
   *
   * @param bullets se mettere il segno davanti alle voci (per condividere) o no (per leggere).
   * @param options come si legge il testo (i marcatori dei chip, gli a capo): sono quelle di [parse].
   */
  fun plainText(
    markdown: String,
    includeCode: Boolean = false,
    bullets: Boolean = false,
    options: FluidMarkdownOptions = FluidMarkdownOptions(),
  ): String {
    val out = ArrayList<String>()
    fun walk(blocks: List<FluidMdBlock>) {
      for (block in blocks) when (block) {
        is FluidMdBlock.Paragraph -> out += plain(block.inlines)
        is FluidMdBlock.Heading -> out += plain(block.inlines)
        is FluidMdBlock.ListBlock -> block.items.forEachIndexed { index, item ->
          val mark = when {
            !bullets -> ""
            block.ordered -> "${block.start + index}. "
            else -> "- "
          }
          out += mark + plain(item.inlines)
          walk(item.children)
        }
        is FluidMdBlock.CodeBlock -> if (includeCode && block.code.isNotBlank()) out += block.code
        is FluidMdBlock.Quote -> walk(block.blocks)
        is FluidMdBlock.Table -> {
          out += block.header.joinToString(", ") { plain(it) }
          block.rows.forEach { row -> out += row.joinToString(", ") { plain(it) } }
        }
        FluidMdBlock.Rule -> Unit
      }
    }
    walk(parse(markdown, options))
    return out.filter { it.isNotBlank() }.joinToString("\n")
  }

  fun plain(inlines: List<FluidMdInline>): String = buildString {
    fun add(items: List<FluidMdInline>) {
      for (item in items) when (item) {
        is FluidMdInline.Text -> append(item.text)
        is FluidMdInline.Code -> append(item.text)
        is FluidMdInline.Bold -> add(item.children)
        is FluidMdInline.Italic -> add(item.children)
        is FluidMdInline.Strike -> add(item.children)
        is FluidMdInline.Link -> add(item.children)
      }
    }
    add(inlines)
  }

  private val Bullet = Regex("[-*+•]\\s+(.*)")
  private val Numbered = Regex("(\\d{1,4})[.)]\\s+(.*)")
  private val TaskItem = Regex("\\[([ xX])]\\s+(.*)", RegexOption.DOT_MATCHES_ALL)
  private val TableDelimiter = Regex(":?-{1,}:?")

  /** Le espressioni dei marcatori, una per elenco di tipi (poche: quella di serie e quelle delle app). */
  private val ChipMarkerSets = java.util.concurrent.ConcurrentHashMap<Set<String>, ChipMarkerSet>()

  /** Il segno che resta dove e' stato tolto un marcatore: non puo' stare in un testo, e tiene il posto del guscio. */
  private val ChipGone: Char = Char(0xFFFF)

  private class ChipMarkerSet(val marker: Regex, val shell: Regex)

  /**
   * `[[tipo:valore]]` per un tipo di [types], con un valore che non sia vuoto (di una riga, senza parentesi quadre dentro, al piu'
   * 200 caratteri: R38, decisione di Alessio); e `[[tipo]]`, con o senza i due punti (anche vuoti), per quelli senza valore
   * ([FluidMarkdownOptions.DefaultValuelessChipTypes]) o dell'app (non di [FluidMarkdownOptions.DefaultChipTypes]). Lo stesso
   * criterio di `ChipParser`, in `engine-ai`.
   */
  private fun chipMarkers(types: Set<String>): ChipMarkerSet {
    if (ChipMarkerSets.size > 64) ChipMarkerSets.clear()
    return ChipMarkerSets.getOrPut(types.toSet()) {
      val names = types.map { it.trim().lowercase() }.filter { it.isNotEmpty() && ':' !in it && '[' !in it && ']' !in it && '\n' !in it }.distinct()
      val bare = names.filter { it in FluidMarkdownOptions.DefaultValuelessChipTypes || it !in FluidMarkdownOptions.DefaultChipTypes }
      val valued = names - bare.toSet()
      fun alternation(list: List<String>) = list.joinToString("|") { Regex.escape(it) }
      val valuedAlt = if (valued.isEmpty()) "(?!)" else "(?:${alternation(valued)}):(?![ \\t]*]])[^\\[\\]\\n]{0,200}"
      val bareAlt = if (bare.isEmpty()) "(?!)" else "(?:${alternation(bare)})(?::[^\\[\\]\\n]{0,200})?"
      val shell = if (names.isEmpty()) "(?!)" else "\\[\\[(?:${alternation(names)})[ \\t]*:[ \\t]*${Regex.escape(ChipGone.toString())}+[ \\t]*]]"
      ChipMarkerSet(Regex("\\[\\[(?:$valuedAlt|$bareAlt)]]", RegexOption.IGNORE_CASE), Regex(shell, RegexOption.IGNORE_CASE))
    }
  }
  private const val Escapable = "\\`*_{}[]()#+-.!|~>"
  private const val UrlStop = "<>\"'`"
  private const val UrlTrail = ".,;:!?)]}"
}
