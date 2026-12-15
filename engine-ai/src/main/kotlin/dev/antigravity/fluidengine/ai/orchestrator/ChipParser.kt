package dev.antigravity.fluidengine.ai.orchestrator

import java.text.Normalizer

// Ogni rientro generato parte dopo il separatore facoltativo della citazione.
// Se il prefisso finisce col segno, il primo spazio verrebbe consumato dal lettore.
private fun quoteSeparator(text: String, content: Int): String =
  if (content > 0 && text[content - 1] == '>') " " else ""

/**
 * I marcatori `[[tipo:valore]]` nella risposta diventano chip; il testo mostrato non li ha. Quali chip valgono lo decide l'app con
 * [accept]; i chip d'azione ammessi sono al massimo [max] (tre di serie).
 *
 * **Quali sono marcatori** (R38, decisione di Alessio). Un `[[…]]` e' un chip solo se **comincia con un tipo conosciuto seguito
 * da `:`**. I tipi di serie sono [KnownTypes]: quelli che il prompt di PampAI chiede al modello (`apri`, `url`, `conversazione`,
 * `luogo`, `impostazioni`, `promemoria`) piu' `segue` (i suggerimenti di seguito). Un tipo senza valore ([ValuelessTypes]:
 * `promemoria`) vale **anche senza i due punti** (`[[promemoria]]`). Tutto il resto (`[[1, 2]]`, `[[x]]`, `[[nota]]`, `[[radar]]`,
 * `[[apri]]` senza valore, `[[apri:]]` con il valore vuoto) e' testo normale: non e' un chip e non si toglie. **L'app allarga
 * l'elenco** con [types] (`AskInput.chipTypes`): l'elenco che passa e' **tutto** quello che riconosce
 * (`ChipParser.KnownTypes + setOf("radar")`); **vuoto, spegne tutti i chip** d'azione (`segue` resta comunque fra i tipi tolti
 * dal testo anche con `followUps = 0`: lo aggiunge sempre [effectiveTypes], C-6b3). Un tipo che **aggiunge** l'app (non di serie) vale con e senza i due punti (`[[radar]]`, `[[radar:Bologna]]`,
 * anche `[[radar:]]`); un tipo di serie che l'app ripassa nell'elenco resta col suo comportamento (`[[apri]]` resta testo, `[[promemoria]]`
 * vale). Il tipo comincia subito dopo le parentesi e si legge senza badare alle maiuscole. Un marcatore e' di una riga e di al piu' 200 caratteri dopo i due punti, e non ne contiene
 * un altro (un `[[segue:[[apri:X]]]]` toglie il `[[apri:X]]` e poi quello che resta, senza lasciare `]]`).
 *
 * **Solo fuori dal codice** (R38, P-60): un marcatore dentro un recinto (```` ``` ```` o `~~~`, anche non chiuso, anche in una
 * citazione o in una voce d'elenco) o dentro uno spezzone `in linea` e' codice, non un chip: resta com'e', nel testo salvato e in
 * quello mostrato. Il codice non si ritocca nemmeno negli spazi e nelle righe vuote. Il codice si legge come lo legge
 * `FluidMarkdownParser` (`engine-ui`: un recinto, uno spezzone, una citazione, una voce, una cella); la parita' la prova
 * `R38ChipParityTest` in `engine-ai-ui`. Con `outsideCode = false` si torna a cercare ovunque.
 *
 * **I suggerimenti di seguito** (R38, P-46): `[[segue:Fammi un esempio]]`. Con `followUps > 0` si contano **a parte** dai chip
 * d'azione (al piu' [followUps] di questo tipo, e al piu' [max] dell'altro) e si restituiscono in [Parsed.followUps]. Valgono
 * solo **alla fine della risposta**: dopo c'e' solo spazio, a capo o altri marcatori (su una riga loro o in coda all'ultima
 * riga); uno in mezzo al testo non vale, e sparisce dal testo come ogni marcatore. Un suggerimento e' di una riga, al piu'
 * [FOLLOW_UP_MAX_CHARS] caratteri, senza indirizzi ne' caratteri invisibili o di controllo; quelli che non passano si scartano e
 * non occupano un posto. Il filtro [accept] dell'app non li vede: sono di un solo tipo.
 *
 * **Con `followUps = 0`** (di serie, C-6b3) un `[[segue:…]]` fuori dal codice si toglie sempre dal testo e non diventa mai un
 * chip d'azione: non passa da [accept] e non occupa uno dei [max] posti, anche quando `types` non contiene `segue`. Fino alla
 * R38 col filtro di serie `{ true }` diventava un chip d'azione, e con un elenco senza `segue` restava nel testo salvato. Vale
 * anche per [extract].
 */
object ChipParser {
  /** L'id dei suggerimenti di seguito (P-46): `[[segue:…]]`. */
  const val FOLLOW_UP_ID: String = "segue"

  /** Quanto puo' essere lungo un suggerimento di seguito, in caratteri (P-46). */
  const val FOLLOW_UP_MAX_CHARS: Int = 60

  /**
   * I tipi di marcatore di serie (R38): un `[[…]]` e' un chip solo se comincia con uno di questi e i due punti. Sono i chip che il
   * prompt di PampAI chiede al modello (`apri`, `url`, `conversazione`, `luogo`, `impostazioni`, `promemoria`) e `segue`, i
   * suggerimenti di seguito. L'app li allarga con `AskInput.chipTypes`. Lo stesso elenco, copiato, e' in `engine-ui`
   * (`FluidMarkdownOptions.DefaultChipTypes`, che non conosce `engine-ai`): li tiene uguali `R38ChipTypesParityTest`.
   */
  val KnownTypes: Set<String> = setOf("apri", "url", "conversazione", "luogo", "impostazioni", "promemoria", "segue")

  /**
   * I tipi di [KnownTypes] che non hanno un valore e valgono **anche senza i due punti**: `[[promemoria]]`. Gli altri tipi di serie
   * restano `tipo:valore`.
   */
  val ValuelessTypes: Set<String> = setOf("promemoria")

  /**
   * Il risultato: il [text] da mostrare e salvare (senza i marcatori, col codice intatto), i [chips] d'azione e i [followUps]
   * (chip con id [FOLLOW_UP_ID] e il suggerimento come valore). I [followUps] sono vuoti se non li ha chiesti l'app.
   */
  data class Parsed(val text: String, val chips: List<AnswerChip>, val followUps: List<AnswerChip>)

  /** Le espressioni dei marcatori, una per elenco di tipi (poche: quella di serie e quelle delle app). */
  private val markerCache = java.util.concurrent.ConcurrentHashMap<Set<String>, Markers>()

  /**
   * Un carattere che non puo' stare in un marcatore ne' nel testo di una riga: segna dove e' stato tolto un marcatore, per
   * ritrovare il guscio che resta quando uno stava dentro un altro (`[[segue:[[apri:X]]]]`).
   */
  private val Gone: Char = Char(0xFFFF)

  /** Le due espressioni di un elenco di tipi: i marcatori, e il guscio vuoto che lascia uno tolto da dentro un altro. */
  private class Markers(val marker: Regex, val shell: Regex, val names: List<String>) {
    // Solo l'ultima apertura può ancora chiudersi. Usiamo la stessa grammatica della
    // lettura completa, anche con una sola parentesi di chiusura o un valore ancora vuoto.
    fun pendingStart(text: String): Int {
      if (names.isEmpty() || text.endsWith("]]")) return -1
      val start = text.lastIndexOf("[[")
      if (start < 0) return -1
      val tail = text.substring(start)
      val possible = when {
        tail.endsWith(']') -> marker.matches("$tail]")
        ':' !in tail -> names.any { it.startsWith(tail.substring(2), ignoreCase = true) }
        else -> marker.matches("$tail]]") || marker.matches("${tail}x]]")
      }
      return if (possible) start else -1
    }
  }

  /**
   * I marcatori di un elenco di tipi. `[[tipo:valore]]` per ogni tipo, con un valore che non sia vuoto (di una riga, senza
   * parentesi quadre, al piu' 200 caratteri: il limite tiene lineare la ricerca); e `[[tipo]]`, con o senza i due punti (anche
   * vuoti), per quelli che ne fanno a meno: un tipo di [ValuelessTypes], o un tipo dell'app, cioe' non di [KnownTypes]. Gruppi: 1 e 2
   * il tipo e il valore dei primi, 3 e 4 quelli dei secondi.
   */
  private fun markersFor(types: Set<String>): Markers {
    if (markerCache.size > 64) markerCache.clear()
    return markerCache.getOrPut(types.toSet()) {
      val names = types.map { it.trim().lowercase() }.filter { it.isNotEmpty() && ':' !in it && '[' !in it && ']' !in it && '\n' !in it }.distinct()
      val bare = names.filter { it in ValuelessTypes || it !in KnownTypes }
      val valued = names - bare.toSet()
      fun alternation(list: List<String>) = list.joinToString("|") { Regex.escape(it) }
      val valuedAlt = if (valued.isEmpty()) "(?!)()()" else "(${alternation(valued)}):(?![ \\t]*]])([^\\[\\]\\n]{0,200})"
      val bareAlt = if (bare.isEmpty()) "(?!)()()" else "(${alternation(bare)})(?::([^\\[\\]\\n]{0,200}))?"
      val shell = if (names.isEmpty()) "(?!)" else "\\[\\[(?:${alternation(names)})[ \\t]*:[ \\t]*${Regex.escape(Gone.toString())}+[ \\t]*]]"
      Markers(Regex("\\[\\[(?:$valuedAlt|$bareAlt)]]", RegexOption.IGNORE_CASE), Regex(shell, RegexOption.IGNORE_CASE), names)
    }
  }

  private fun MatchResult.type(): String = (groups[1]?.value ?: groups[3]?.value.orEmpty()).lowercase()

  private fun MatchResult.value(): String? = (groups[2]?.value ?: groups[4]?.value)?.trim()?.takeIf { it.isNotEmpty() }

  /** Gli spazi in fondo a una riga (un solo giro per fila: niente ricerche quadratiche dentro una fila di spazi). */
  private val trailingBlanks = Regex("(?<![ \\t])[ \\t]+(?=\\r?\\n)")

  /**
   * Un indirizzo, dopo la normalizzazione NFKC (le lettere e i punti a tutta larghezza diventano quelli di tutti, il punto
   * ideografico lo porta al punto). Niente `\\b`, che sul telefono (ICU) conta le parole in un altro modo: i confini sono
   * scritti con le classi di Unicode. Sono indirizzi: un `://`; uno schema di un elenco fisso coi due punti attaccati
   * (`javascript:`, `intent:`, `tel:`, `mailto:`, `data:`, `file:`, `sms:`; `std::vector`, `li:hover` e `Nota:bene` no); `www.`;
   * `localhost`; un IPv4; un'e-mail; e un dominio, cioe' etichette separate da punti che finiscono con due o piu' lettere di Unicode
   * o con `xn--` (`esempio.com`, `esempio.shop`, `пример.рф`, `xn--p1ai`) (escluse le estensioni di file e di software piu'
   * comuni: `Node.js`, `README.md`), anche con la porta o un percorso.
   */
  private val address = Regex(
    "(?:" +
      "://" +
      "|(?<![\\p{L}\\p{N}_])(?:javascript|vbscript|intent|tel|mailto|data|file|sms|blob):\\S" +
      "|(?<![\\p{L}\\p{N}_])www\\." +
      "|(?<![\\p{L}\\p{N}_])localhost(?![\\p{L}\\p{N}_])" +
      "|[^\\s@]+@[^\\s@]+\\.[^\\s@]+" +
      ")",
    setOf(RegexOption.IGNORE_CASE),
  )

  private val ipv4 = Regex(
    "(?<![\\p{L}\\p{N}_.])(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(?![\\p{L}\\p{N}_])",
  )

  private val domain = Regex(
    "(?<![\\p{L}\\p{N}_-])(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?\\.)+(?:xn--[\\p{L}\\p{N}-]{1,59}|\\p{L}{2,63})(?![\\p{L}\\p{N}_-])",
    setOf(RegexOption.IGNORE_CASE),
  )

  /** Le estensioni di file e di software che finiscono come un dominio (`Node.js`, `README.md`) e in una frase non sono indirizzi. */
  private val fileExtensions = setOf(
    "js", "ts", "tsx", "jsx", "mjs", "md", "py", "kt", "java", "txt", "json", "xml", "yml", "yaml", "csv", "pdf", "png", "jpg", "jpeg",
    "gif", "svg", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "gz", "sh", "bat", "cpp", "rb", "go", "rs", "php", "css", "html", "htm",
    "log", "ini", "cfg", "toml", "apk", "exe", "dll", "jar", "sql", "ipynb",
  )

  /** Tipi usati dal salvataggio e dalla presentazione: quelli dell'app più `segue`, che si toglie sempre dal testo (C-6b3),
   * anche con i seguiti spenti ([followUps] = 0) e con tutti i chip d'azione disattivati. */
  @Suppress("UNUSED_PARAMETER")
  fun effectiveTypes(types: Set<String>, followUps: Int): Set<String> = types + FOLLOW_UP_ID

  /**
   * Per chi consuma il testo progressivamente, ad esempio la voce. Lo stesso testo ripulito
   * del salvataggio, esclusi il possibile marcatore di [types] e il prefisso di una
   * voce o citazione ancora senza corpo in fondo allo stream. Con [final] il testo
   * si interpreta per intero. Usare [effectiveTypes] per i seguiti.
   */
  fun stableText(text: String, types: Set<String> = KnownTypes, final: Boolean = false): String {
    val markers = markersFor(types)
    val prefix = if (final) text else stablePrefix(text, markers)
    val layout = Layout()
    return cleanText(prefix, layout.piecesOf(prefix), markers, layout)
  }

  /**
   * Prima di rifilare la riga, trattieni anche il segno che può sparire con il chip.
   * In «1. [[radar:Tor» il punto non è ancora una fine frase. Anche il taglio prima
   * dello spazio o fra le due parentesi deve dare lo stesso cursore. Una riga già
   * terminata non ha questa ambiguità e a fine risposta il letterale viene rilasciato.
   */
  private fun stablePrefix(text: String, markers: Markers): String {
    val pending = markers.pendingStart(text)
    val end = when {
      pending >= 0 -> pending
      markers.names.isNotEmpty() && text.endsWith('[') -> text.lastIndex
      else -> text.length
    }
    val start = text.lastIndexOf('\n', end - 1) + 1
    val cut = if (start < end && onlySign(text.substring(start, end), partial = true)) start else end
    return text.substring(0, cut)
  }

  /**
   * Cerca i marcatori in [text] e li toglie. I chip d'azione e i suggerimenti ([followUps], spenti di serie) escono a parte.
   *
   * @param accept quali chip d'azione l'app riconosce: gli altri spariscono dal testo e basta.
   * @param max quanti chip d'azione al massimo.
   * @param followUps quanti suggerimenti `[[segue:…]]` al massimo; 0 li spegne.
   * @param outsideCode vero (di serie): i marcatori dentro il codice non contano e il codice resta intero.
   * @param types i tipi di marcatore che l'app riconosce: **tutti**, quelli di serie compresi (`KnownTypes + setOf("radar")`).
   *   Quelli che non ci sono restano testo.
   */
  fun parse(
    text: String,
    accept: (AnswerChip) -> Boolean = { true },
    max: Int = 3,
    followUps: Int = 0,
    outsideCode: Boolean = true,
    types: Set<String> = KnownTypes,
  ): Parsed {
    // `segue` e' sempre fra i tipi: coi seguiti spenti si toglie dal testo e basta.
    val markers = markersFor(effectiveTypes(types, followUps))
    val layout = Layout()
    val pieces = layout.piecesOf(text, outsideCode)
    val found = ArrayList<Found>()
    for (piece in pieces) {
      if (piece.code) continue
      for (match in markers.marker.findAll(text.substring(piece.start, piece.end))) {
        found += Found(piece.start + match.range.first, piece.start + match.range.last + 1, match.type(), match.value())
      }
    }
    val tailFrom = if (followUps > 0) tailStart(text, pieces, found) else Int.MAX_VALUE
    val chips = ArrayList<AnswerChip>()
    val ups = ArrayList<AnswerChip>()
    for (m in found) {
      val chip = AnswerChip(m.type, m.value)
      if (m.type == FOLLOW_UP_ID) {
        if (followUps > 0 && m.start >= tailFrom && validFollowUp(m.value) && chip !in ups && ups.size < followUps) ups += chip
      } else if (accept(chip) && chip !in chips && chips.size < max) {
        chips += chip
      }
    }
    return Parsed(cleanText(text, pieces, markers, layout), chips, ups)
  }

  /** Blocco prima di una possibile rimozione. Il paragrafo ha rientro -1. */
  internal class PreviousBlock(val depth: Int, val indent: Int, val fence: Boolean = false)

  private class Layout {
    // Misure sulla sorgente. Un recinto implicito continua anche davanti a un segno rientrato.
    val margins = HashMap<Int, Int>()
    val previous = HashMap<Int, PreviousBlock>()
    val source = CodeSpans.Source()

    // Sul risultato un segno prima coperto dai chip può aver aperto una voce.
    var exposed: PreviousBlock? = null
    var firstInItem = false
    var blankAfterRemoval = false
  }

  private class ListLevel(val first: CodeSpans.Line, val parent: ListLevel?) {
    val root: ListLevel = if (parent == null || parent.first.depth != first.depth) this else parent.root
  }

  /** Ricostruisce i legami fra le voci già classificate dal lettore di codice.
   * Ogni elenco ha un solo nodo condiviso dalle sorelle, con un riferimento al
   * livello superiore. La visita dei pezzi è in ordine e salta il codice. */
  private fun Layout.listBoundaries(pieces: List<Piece>, markers: Markers) {
    val lines = source.lines
    val text = source.text
    if (lines.isEmpty() || "[[" !in text || lines.none { it.isItem }) return
    var top: ListLevel? = null
    var left: ListLevel? = null
    var closed: ListLevel? = null
    var quote: CodeSpans.Line? = null
    var gap = 0
    var dropped = false
    var hadBlank = false
    var blanks = 0
    var paragraph = false
    var depth = 0
    var piece = 0

    for ((i, row) in lines.withIndex()) {
      if (row.fenceBody) {
        gap = i + 1
        continue
      }
      var level = top
      while (level != null && level.first.depth > row.depth) level = level.parent
      if (row.depth != depth) {
        // Solo il margine del primo > del gruppo determina quali antenati restano.
        if (row.depth > depth && level != null && level.first.depth == depth) {
          var from = row.start
          repeat(depth) { from = afterQuote(text, from) }
          val indent = columns(text, from, row.end)
          if (blanks > 0 || paragraph) level = level.root.parent
          while (level != null && level.first.depth == depth && level.first.itemIndent >= indent) {
            closed = level
            quote = row
            level = level.parent
          }
        }
        blanks = 0
        paragraph = false
        depth = row.depth
      }
      if (row.blank) {
        if (++blanks > 1 && level?.first?.depth == depth) level = level.root.parent
        top = level
        hadBlank = true
        continue
      }

      if (row.isItem) {
        if (paragraph && level != null && level.first.depth == depth && row.itemIndent <= level.first.itemIndent) {
          level = level.root.parent
        }
        while (level != null && level.first.depth == depth && level.first.itemIndent > row.itemIndent) level = level.parent
        if (level != null && level.first.depth == depth && level.first.itemIndent == row.itemIndent &&
          level.first.ordered != row.ordered) level = level.parent
        if (level == null || level.first.depth != depth || level.first.itemIndent < row.itemIndent) {
          level = ListLevel(row, level)
        }
        paragraph = false
      } else if (row.role != CodeSpans.Role.ItemContinuation && level?.first?.depth == depth) {
        // Come nestedAfterParagraphs, il paragrafo dopo uno stacco può
        // rimanere nella madre solo fino alla conferma di una vera figlia.
        paragraph = (blanks == 1 || paragraph) &&
          (row.role == CodeSpans.Role.Paragraph || row.role == CodeSpans.Role.ParagraphContinuation) &&
          columns(text, row.content, row.end) > level.first.itemIndent
        if (!paragraph) level = level.root.parent
      }
      top = level
      blanks = 0
      val previous = left
      if (row.mayHaveCommand) {
        while (piece < pieces.size && pieces[piece].end <= row.start) piece++
        val part = pieces.getOrNull(piece)
        if (part != null && !part.code && part.end >= row.end) {
          val end = lines.getOrNull(i + 1)?.start ?: text.length
          val raw = text.substring(row.start, end)
          val clean = removeMarkers(raw, markers)
          row.cleaned = clean
          if (clean.length != raw.length && (clean.isBlank() || onlySign(clean))) {
            if (previous != null && (!row.isItem || depth > previous.first.depth)) dropped = true
            continue
          }
        }
      }
      if (previous != null && dropped && row.isItem && row.depth == previous.first.depth) {
        val next = checkNotNull(level)
        // Solo una singola azione nuda che terminava un recinto conserva
        // il margine storico della voce puntata isolata. Una citazione
        // successiva può avere chiuso anche il livello della madre.
        val first = lines[gap]
        val bareExit = first.closeFence != null && !first.isItem && first.depth == row.depth && quote == null
        if (!bareExit || row.ordered || row.hasNextItem) {
          // Un elenco più a sinistra si distingue già dal margine della radice.
          val split = previous.root !== next.root && row.itemIndent >= previous.root.first.itemIndent
          row.blankLinesBefore = if (split) 2 else if (hadBlank) 1 else 0
          for (j in gap until i) if (lines[j].closeFence == null) lines[j].omit = true
          // Una citazione che divide due sottoelenchi della stessa madre
          // è un confine reale: mantieni l'apertura originale se, togliendola,
          // i due blocchi si fonderebbero. Due righe vuote chiuderebbero anche
          // la madre. Non spostare i segni né i margini del codice.
          val branch = closed
          if (next.first === row && next !== next.root && branch != null && branch.parent === next.parent &&
            (row.itemIndent > branch.first.itemIndent ||
              row.itemIndent == branch.first.itemIndent && row.ordered == branch.first.ordered)
          ) {
            quote?.keepQuote = true
          }
        }
      }
      left = if (row.isItem || row.role == CodeSpans.Role.ItemContinuation || paragraph) level else null
      gap = i + 1
      hadBlank = false
      dropped = false
      closed = null
      quote = null
    }
  }

  private fun columns(text: String, from: Int, end: Int): Int {
    var count = 0
    var i = from
    while (i < end && (text[i] == ' ' || text[i] == '\t')) count += if (text[i++] == '\t') 4 else 1
    return count
  }

  private fun Layout.piecesOf(text: String, outsideCode: Boolean = true): List<Piece> {
    val spans = if (outsideCode) CodeSpans.scanBlocks(text, margins, previous, source) else emptyList()
    return pieces(text, spans)
  }

  private fun cleanText(text: String, pieces: List<Piece>, markers: Markers, layout: Layout): String {
    layout.listBoundaries(pieces, markers)
    val parts = ArrayList<String>(pieces.size)
    for (piece in pieces) {
      val part = text.substring(piece.start, piece.end)
      // Una riga se ne va intera (`- [[segue:a]]`) solo se il pezzo la copre davvero: da un a capo (o dall'inizio) a un a capo (o alla fine).
      val startsLine = piece.start == 0 || text[piece.start - 1] == '\n'
      val endsLine = piece.end == text.length || text[piece.end] == '\n' || (text[piece.end] == '\r' && piece.end + 1 < text.length && text[piece.end + 1] == '\n')
      parts += if (piece.code) {
        if (startsLine) layout.exposed = null
        val before = if (startsLine) layout.source.breakBefore(piece.start) else null
        val code = codePart(part, layout, parts)
        if (before == null) code else before + code
      } else {
        clean(part, markers, startsLine, endsLine, layout, piece.start)
      }
    }
    // Si pulisce in testa e in coda solo se li' c'e' testo: il codice resta com'e', anche negli spazi e negli a capo finali.
    if (pieces.isEmpty()) return ""
    if (!pieces.last().code) parts[parts.lastIndex] = parts.last().trimEnd()
    // La prima voce può contenere codice. Per vedere il primo rientro successivo
    // servono anche i pezzi dopo il primo, ma si può rifilare solo la prosa iniziale.
    val cleaned = parts.joinToString("")
    return if (pieces.first().code) cleaned else trimMessageStart(cleaned, parts.first().length)
  }

  private fun codePart(part: String, layout: Layout, parts: MutableList<String>): String {
    val first = layout.firstInItem
    layout.firstInItem = false
    val item = layout.exposed
    if ((!first && item == null) || '\n' !in part) return part
    val code = if (first) avoidFence(part) else part
    if (code != null) return if (item == null) code else continueInline(code, item.depth)
    // Rendere letterale un segno autentico trasforma la voce in paragrafo.
    // Conserva i confini che dipendevano dal segno, anche dentro una citazione.
    val prefix = literalMarker(parts.last())
    parts[parts.lastIndex] = layout.source.keepItemBoundaries(prefix)
    layout.exposed = null
    return part
  }

  /**
   * Il rientro di una citazione o voce ammette solo spazi ordinari e tab. Sulla
   * stessa riga conserva l'ultimo spazio escluso dal rientro e ciò che lo segue.
   * Così il segno rimane letterale anche dopo aver tolto le righe vuote in testa.
   */
  private fun trimMessageStart(text: String, proseEnd: Int): String {
    var first = 0
    while (first < proseEnd && text[first].isWhitespace()) first++
    if (first == 0 || first == proseEnd) return text.substring(first)
    var i = first - 1
    while (i >= 0 && (text[i] == ' ' || text[i] == '\t')) i--
    if (i >= 0 && text[i] != '\n' && text[i] != '\r') {
      if (text[first] == '>' || CodeSpans.startsItem(text, first)) return text.substring(i)
    } else if (i + 1 < first && CodeSpans.startsItem(text, first)) {
      // Anche oltre lo stacco, conta il margine originale del segno (tab
      // compresi) per distinguere una continuazione o figlia da una sorella.
      var next = text.indexOf('\n', first) + 1
      while (next in 1 until text.length && (text[next] == '\r' || text[next] == '\n')) next++
      if (next in 1 until text.length && (text[next] == ' ' || text[next] == '\t' || CodeSpans.startsItem(text, next))) {
        return text.substring(i + 1)
      }
    }
    return text.substring(first)
  }

  /**
   * Il testo senza i marcatori e i chip d'azione, come prima di R38 (senza i suggerimenti): solo fuori dal codice, salvo
   * `outsideCode = false`. Come [parse] coi seguiti spenti: `segue` si toglie e non e' un chip d'azione (C-6b3).
   */
  fun extract(
    text: String,
    accept: (AnswerChip) -> Boolean = { true },
    max: Int = 3,
    outsideCode: Boolean = true,
    types: Set<String> = KnownTypes,
  ): Pair<String, List<AnswerChip>> =
    parse(text, accept, max, followUps = 0, outsideCode = outsideCode, types = types).let { it.text to it.chips }

  /** La firma di R37: da R38 cerca solo fuori dal codice, e solo i tipi conosciuti. */
  @Deprecated("Retained for binary compatibility", level = DeprecationLevel.HIDDEN)
  fun extract(text: String, accept: (AnswerChip) -> Boolean = { true }, max: Int = 3): Pair<String, List<AnswerChip>> =
    extract(text, accept, max, outsideCode = true)

  // --- Il testo senza i marcatori ---------------------------------------------------------------------------------------------

  /**
   * Fuori dal codice si tolgono marcatori e spazi a fine riga. Due righe vuote possono separare elenchi distinti.
   * Il segno di una voce o di una citazione si toglie solo su una riga intera di azioni
   * ([startsLine], [endsLine]). Resta quando il codice prosegue sulla stessa riga
   * o quando l'apertura della citazione delimita due sottoelenchi della stessa madre.
   */
  private fun clean(
    part: String,
    markers: Markers,
    startsLine: Boolean,
    endsLine: Boolean,
    layout: Layout,
    offset: Int,
  ): String {
    val out = StringBuilder(part.length)
    var gap: PreviousBlock? = null
    var skipping = false
    var literalTick = false
    var at = 0
    while (at < part.length) {
      val newline = part.indexOf('\n', at)
      val end = if (newline < 0) part.length else newline + 1
      val line = part.substring(at, end)
      val wholeLine = (at > 0 || startsLine) && (newline >= 0 || endsLine)
      val row = if (at > 0 || startsLine) layout.source.at(offset + at) else null
      if (row?.keepQuote == true) {
        val nl = if (line.endsWith("\r\n")) "\r\n" else "\n"
        row.closeFence?.let { out.append(it).append(nl) }
        out.append(line, 0, row.content - row.start).append(nl)
        at = end
        continue
      }
      if (row?.omit == true) {
        at = end
        continue
      }
      val removed = row?.cleaned ?: removeMarkers(line, markers, startsLine = at > 0 || startsLine)
      val changed = removed.length != line.length
      val sign = wholeLine && changed && removed.isNotBlank() && onlySign(removed)
      val close = row?.closeFence
      if (close != null && changed && wholeLine && (sign || removed.isBlank())) {
        // La riga era l'uscita dal recinto. Anche una riga vuota ne farebbe
        // riprendere il corpo. Chiudilo qui senza scalare i margini successivi.
        out.append(close)
        if (newline >= 0) out.append(if (line.endsWith("\r\n")) "\r\n" else "\n")
        layout.exposed = null
        layout.blankAfterRemoval = false
        literalTick = false
        skipping = false
        gap = null
      } else if (sign || (wholeLine && changed && removed.isBlank() && row?.role == CodeSpans.Role.ItemContinuation)) {
        // Una continuazione di soli comandi si decide insieme alla prima riga
        // superstite, con o senza un segno o un prefisso di citazione.
        if (!skipping) {
          // Il vicino sinistro sopravvive anche se un comando successivo esce
          // dalla voce, apre una sottovoce o cambia il livello di citazione.
          gap = layout.exposed ?: if (row?.role == CodeSpans.Role.ItemContinuation) {
            PreviousBlock(row.depth, row.itemIndent)
          } else layout.previous[offset + at]
          // Due paragrafi senza rientro si unirebbero comunque. Conserva lo stacco
          // se nella prosa è rimasto un apice che potrebbe riaprire lo spezzone.
          if (gap != null && gap.indent < 0 && !endsLine && literalTick) {
            repeat(gap.depth) { out.append('>') }
            out.append(if (line.endsWith("\r\n")) "\r\n" else "\n")
          }
        }
        literalTick = false
        skipping = true
      } else {
        val margin = if (changed) layout.margins[offset + at] else null
        var kept = if (margin == null) removed else keepIndent(removed, margin)
        if (at > 0 || startsLine) {
          // Un numero può continuare il paragrafo ma aprire una vera sottovoce
          // dopo una lista. La decisione appartiene al blocco originale.
          if (skipping && row?.role == CodeSpans.Role.ItemContinuation) {
            val hasParent = gap != null && gap.indent >= 0 && gap.depth == row.depth
            layout.source.resumeItem(row, if (hasParent) out else null)
          } else {
            val boundary = layout.source.breakBefore(offset + at)
            if (boundary != null) {
              out.append(boundary)
              // La prosa autonoma non deve diventare un altro paragrafo
              // rientrato della madre. Non spostare invece la sottovoce.
              val next = layout.source.at(offset + at)
              if (next?.role == CodeSpans.Role.Paragraph) kept = keepIndent(kept, next.content - next.start)
            }
            val before = if (skipping) gap else layout.exposed?.takeIf {
              row?.role == CodeSpans.Role.Paragraph && row.depth == it.depth
            }
            if (before != null && before.indent >= 0) kept = separateFromItem(kept, before)
          }
          if (skipping || (row != null && !row.continues)) layout.exposed = null
          val exposed = layout.exposed
          if (changed) kept = exposedItem(line, kept, layout, gap, row)
          // Se non è iniziata una nuova voce, continua a seguire la precedente.
          if (exposed != null && exposed === layout.exposed) {
            val continued = continuation(kept, exposed.depth, wholeLine)
            if (continued == null) layout.exposed = null else kept = continued
          }
          layout.blankAfterRemoval = changed && wholeLine && kept.isBlank()
        }
        skipping = false
        gap = null
        if (!endsLine && '`' in kept) literalTick = true
        out.append(kept)
      }
      at = end
    }
    return collapseBlankRuns(out.toString().replace(trailingBlanks, ""), layout.source.text, offset + part.length)
  }

  /**
   * Se il segno emerge togliendo un chip sulla stessa riga, gli spazi rimasti davanti
   * non sono il margine di una voce originale. Una voce già presente conserva il suo.
   */
  private fun exposedItem(
    line: String, kept: String, layout: Layout, gap: PreviousBlock?, row: CodeSpans.Line?,
  ): String {
    var start = 0
    var depth = 0
    while (true) {
      val next = afterQuote(kept, start)
      if (next < 0) break
      start = next
      depth++
    }
    var marker = start
    while (marker < kept.length && (kept[marker] == ' ' || kept[marker] == '\t')) marker++
    // Solo un numero diverso da uno dipende dal paragrafo precedente.
    val paragraph = !layout.blankAfterRemoval && (row?.role == CodeSpans.Role.ParagraphContinuation ||
      (gap != null && gap.depth == depth && gap.indent < 0))
    if (!CodeSpans.opensItem(kept, marker, paragraph)) return kept
    val original = row?.isItem ?: CodeSpans.startsItem(line, start)
    layout.firstInItem = onlySign(kept)
    if (original) {
      layout.exposed = null
      return kept
    }
    layout.exposed = PreviousBlock(depth, 0)
    return if (marker == start) kept else kept.removeRange(start, marker)
  }

  private fun afterQuote(text: String, from: Int): Int {
    var i = from
    while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
    if (text.getOrNull(i) != '>') return -1
    return i + if (text.getOrNull(i + 1) == ' ') 2 else 1
  }

  /** Come nel lettore, ogni riga rientrata senza un nuovo segno prosegue la voce.
   * Il prefisso prima di uno spezzone di codice può essere di soli spazi. */
  private fun continuation(line: String, depth: Int, wholeLine: Boolean): String? {
    var start = 0
    repeat(depth) { start = afterQuote(line, start).takeIf { it >= 0 } ?: return null }
    var i = start
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    if (line.getOrNull(i) == '>' || (wholeLine && line.isBlank())) return null
    if (CodeSpans.startsItem(line, i)) {
      if (CodeSpans.opensItem(line, i, paragraph = true)) return null
      // Nel paragrafo sorgente i numeri diversi da uno non aprivano voci.
      val indent = if (i == start) quoteSeparator(line, start) + " " else ""
      return line.replaceRange(i, i, indent + '\u00a0')
    }
    return line.takeIf { i > start }
  }

  /**
   * Uno spezzone in testa può diventare un recinto solo se sulla prima riga
   * non ci sono altri apici. In quel caso usa la coppia breve libera nel corpo.
   * L'interruzione resta a disposizione di softBreak, senza toccare il contenuto.
   */
  private fun avoidFence(code: String): String? {
    if (!code.startsWith("```")) return code
    var run = 3
    while (run < code.length && code[run] == '`') run++
    var i = code.indexOf('`', run)
    if (i < code.indexOf('\n')) return code
    var single = false
    var double = false
    val end = code.length - run
    while (i in run until end) {
      val start = i
      while (i < end && code[i] == '`') i++
      if (i - start == 1) single = true
      if (i - start == 2) double = true
      if (single && double) return null
      i = code.indexOf('`', i)
    }
    val delimiter = if (single) "``" else "`"
    return buildString(code.length) { append(delimiter).append(code, run, end).append(delimiter) }
  }

  private fun literalMarker(prefix: String): String {
    val i = prefix.indexOfLast { it != ' ' && it != '\t' }
    if (i < 0) return prefix
    // Il pallino non è fra i segni con escape. Lo spazio non separabile
    // è escluso dal rientro e viene tolto dal lettore insieme al margine.
    val escape = if (prefix[i] == '•') "\u00a0" else "\\"
    return prefix.replaceRange(i, i, escape)
  }

  /** Correggi solo il margine delle righe dello spezzone che uscirebbero dalla voce. */
  private fun continueInline(code: String, depth: Int): String {
    var out: StringBuilder? = null
    var from = 0
    var newline = code.indexOf('\n')
    while (newline >= 0) {
      var i = newline + 1
      repeat(depth) { i = afterQuote(code, i).takeIf { it >= 0 } ?: return code }
      val start = i
      while (i < code.length && (code[i] == ' ' || code[i] == '\t')) i++
      // Una riga numerata può continuare il paragrafo sorgente ma aprire una
      // sottovoce dopo l'estrazione. Usa il margine letterale già riconosciuto
      // dalla grammatica. Il trim della riga lo esclude dal codice e dalla copia.
      val marker = CodeSpans.startsItem(code, i)
      if (start == i || marker) {
        if (out == null) out = StringBuilder(code.length + 1)
        out.append(code, from, i)
        if (start == i) out.append(quoteSeparator(code, start)).append(' ')
        if (marker) out.append('\u00a0')
        from = i
      }
      newline = code.indexOf('\n', i)
    }
    return out?.append(code, from, code.length)?.toString() ?: code
  }

  /** Mantiene autonoma la riga esterna se la pulizia la porterebbe dentro la voce precedente. */
  private fun separateFromItem(line: String, previous: PreviousBlock): String {
    var start = 0
    repeat(previous.depth) { start = afterQuote(line, start).takeIf { it >= 0 } ?: return line }
    var end = start
    var columns = 0
    while (end < line.length && (line[end] == ' ' || line[end] == '\t')) {
      columns += if (line[end++] == '\t') 4 else 1
    }
    if (columns <= previous.indent) return line
    if (!previous.fence && (line.getOrNull(end) == '>' || CodeSpans.startsItem(line, end))) return line
    return line.removeRange(start, end)
  }

  /**
   * Sulla riga esterna alla voce, anche in una citazione, conserva il margine originale.
   * Se la riga inizia con uno o più chip, gli spazi che li separavano dal testo successivo
   * non devono farlo finire dentro la voce precedente.
   */
  private fun keepIndent(removed: String, start: Int): String {
    var end = start
    while (end < removed.length && (removed[end] == ' ' || removed[end] == '\t')) end++
    return if (end == start) removed else removed.removeRange(start, end)
  }

  /**
   * Una riga fatta solo del segno di una citazione (`>`, anche piu' di uno) e di una voce (`-`, `*`, `+`, `•`, `1.`, `1)`), con spazi.
   * A mano e non con un'espressione regolare con un gruppo ripetuto: con migliaia di `>` quella fa traboccare la pila.
   */
  private fun onlySign(s: String, partial: Boolean = false): Boolean {
    var i = 0
    fun blanks() {
      while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
    }
    blanks()
    while (i < s.length && s[i] == '>') {
      i++
      blanks()
    }
    if (i < s.length && s[i] != '\r' && s[i] != '\n') {
      val c = s[i]
      if (c == '-' || c == '*' || c == '+' || c == '\u2022') {
        i++
      } else if (c in '0'..'9') {
        var digits = 0
        while (i < s.length && s[i] in '0'..'9' && digits < 5) {
          i++
          digits++
        }
        if (digits > 4) return false
        if (i == s.length) return partial
        if (s[i] != '.' && s[i] != ')') return false
        i++
      } else {
        return false
      }
      blanks()
    }
    if (i < s.length && s[i] == '\r') i++
    if (i < s.length && s[i] == '\n') i++
    return i == s.length
  }

  /**
   * In prosa basta una riga vuota. Davanti a una voce ne servono due per terminare
   * la lista precedente. Il segno può anche aprire il pezzo di codice successivo.
   * Visita iterativa anche con migliaia di righe vuote.
   */
  private fun collapseBlankRuns(s: String, source: String, nextPiece: Int): String {
    if (!s.contains("\n\n\n") && !s.contains("\n\r\n\n") && !s.contains("\n\n\r\n") && !s.contains("\r\n\r\n\r\n")) return s
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      if (s[i] == '\n' || (s[i] == '\r' && i + 1 < s.length && s[i + 1] == '\n')) {
        var j = i
        var count = 0
        var third = i
        while (j < s.length) {
          if (s[j] == '\n') {
            count++
            j++
          } else if (s[j] == '\r' && j + 1 < s.length && s[j + 1] == '\n') {
            count++
            j += 2
          } else {
            break
          }
          if (count == 3) third = j
        }
        if (count < 3) {
          out.append(s, i, j)
        } else {
          val item = if (j < s.length) CodeSpans.startsItem(s, j) else CodeSpans.startsItem(source, nextPiece)
          if (item) out.append(s, i, third) else out.append("\n\n")
        }
        i = j
      } else {
        out.append(s[i])
        i++
      }
    }
    return out.toString()
  }

  /**
   * Toglie i marcatori da una riga. Uno tolto lascia un segno (`Gone`) e, se stava dentro un altro (`[[segue:[[apri:X]]]]`), il
   * guscio che resta (`[[segue:Gone]]`) se ne va con lui (al piu' tre livelli); un `[[segue:]]` scritto da solo, senza niente
   * tolto dentro, non e' un guscio e resta.
   *
   * R39 · P-86 (N-E2): a meta' frase il marcatore si porta dietro uno dei due spazi che aveva intorno, e quello davanti alla
   * punteggiatura (vedi [dropGone]).
   *
   * @param startsLine vero se la riga comincia dove comincia la riga del testo; falso se prima c'e' altro sulla stessa riga
   *   (uno spezzone di codice in linea), che conta come testo.
   */
  private fun removeMarkers(line: String, markers: Markers, startsLine: Boolean = true): String {
    if (!line.contains("[[")) return line
    val gone = Gone.toString()
    var s = markers.marker.replace(line, gone)
    if (s == line) return line
    repeat(3) {
      val next = markers.shell.replace(s, gone)
      if (next == s) return dropGone(s, startsLine)
      s = next
    }
    return dropGone(s, startsLine)
  }

  /** La punteggiatura che si attacca alla parola di prima: davanti non resta lo spazio che c'era per il marcatore. */
  private const val ClosingPunctuation = ".,;:!?)]}\u2026\u00bb\u201d\u2019%"

  /**
   * Toglie i segni `Gone` lasciati dai marcatori e, **solo accanto a ciascuno**, sistema gli spazi (e i tab): fra due parole
   * ne resta uno (si toglie quello dopo), davanti alla punteggiatura nessuno. Se prima del marcatore non c'e' testo (e' a
   * inizio riga, magari dopo il segno di una voce o di una citazione) non si tocca niente: li' gli spazi sono un rientro e
   * decidono cosa e' una voce. Gli spazi a fine riga li toglie [trailingBlanks]; gli altri spazi del testo restano.
   */
  private fun dropGone(s: String, startsLine: Boolean): String {
    if (s.indexOf(Gone) < 0) return s
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      val c = s[i]
      if (c != Gone) {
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
      if (!hasLeft || !textBefore(out, left, startsLine)) continue
      val punctuation = right < s.length && s[right] in ClosingPunctuation
      if (punctuation) out.setLength(left)
      if (hasRight) i = right
    }
    return out.toString()
  }

  /** C'e' testo sulla riga prima di [end] (gli spazi finali gia' esclusi)? Il solo segno di una voce o di una citazione non lo e'. */
  private fun textBefore(out: CharSequence, end: Int, startsLine: Boolean): Boolean {
    var start = end
    while (start > 0 && out[start - 1] != '\n') start--
    var from = start
    while (from < end && (out[from] == ' ' || out[from] == '\t')) from++
    if (from == end) return start == 0 && !startsLine
    return !onlySign(out.subSequence(from, end).toString())
  }

  // --- I suggerimenti ---------------------------------------------------------------------------------------------------------

  /** Un suggerimento valido: una riga, non vuoto, al piu' [FOLLOW_UP_MAX_CHARS] caratteri, senza invisibili ne' indirizzi. */
  private fun validFollowUp(value: String?): Boolean {
    if (value == null || value.isBlank()) return false
    val length = value.codePointCount(0, value.length)
    if (length > FOLLOW_UP_MAX_CHARS) return false
    val cps = IntArray(length)
    var i = 0
    var n = 0
    while (i < value.length) {
      cps[n] = value.codePointAt(i)
      i += Character.charCount(cps[n])
      n++
    }
    return visible(cps) && !isAddress(value)
  }

  /** Quanti segni combinanti di seguito, al piu', su un carattere. */
  private const val MAX_MARKS = 4

  /** I caratteri che riempiono senza mostrarsi, anche se Unicode li conta fra le lettere, i segni o i simboli. */
  private val fillers = setOf(0x034F, 0x115F, 0x1160, 0x17B4, 0x17B5, 0x2800, 0x3164, 0xFFA0)

  /**
   * Un testo che si vede: niente caratteri di controllo, di formato (spazi a larghezza zero, segno d'ordine dei byte, tag di
   * Unicode, quelli che girano la direzione del testo), separatori di riga o di paragrafo, uso privato, non assegnati, surrogati
   * isolati; niente riempitivi (U+3164, U+FFA0, U+2800, U+034F, U+17B4, U+17B5...) ne' selettori di variante che non siano quelli
   * delle emoji (U+FE0E, U+FE0F). L'unione di parole U+200D solo fra due emoji (la famiglia, la bandiera arcobaleno), e al piu'
   * [MAX_MARKS] segni combinanti di seguito.
   */
  private fun visible(cps: IntArray): Boolean {
    var marks = 0
    for (i in cps.indices) {
      val cp = cps[i]
      if (cp == 0x200D) {
        var before = i - 1
        while (before >= 0 && (cps[before] == 0xFE0F || cps[before] == 0xFE0E)) before--
        if (before < 0 || i + 1 >= cps.size || !emojiLike(cps[before]) || !emojiLike(cps[i + 1])) return false
        marks = 0
        continue
      }
      if (!allowed(cp)) return false
      if (isMark(cp)) {
        marks++
        if (marks > MAX_MARKS) return false
      } else {
        marks = 0
      }
    }
    return true
  }

  private fun emojiLike(cp: Int): Boolean =
    cp in 0x1F000..0x1FAFF || Character.getType(cp) == Character.OTHER_SYMBOL.toInt()

  private fun isMark(cp: Int): Boolean = when (Character.getType(cp)) {
    Character.NON_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt() -> true
    else -> false
  }

  /** Un carattere che un suggerimento puo' avere (vedi [visible]); l'unione U+200D e i segni li guarda [visible]. */
  private fun allowed(codePoint: Int): Boolean {
    if (codePoint in fillers) return false
    if (codePoint in 0x180B..0x180D || codePoint in 0xFE00..0xFE0D || codePoint in 0xE0100..0xE01EF) return false
    return when (Character.getType(codePoint)) {
      Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt(),
      Character.PRIVATE_USE.toInt(), Character.UNASSIGNED.toInt(), Character.SURROGATE.toInt() -> false
      else -> true
    }
  }

  /** Un indirizzo? Si guarda il testo normalizzato (NFKC, e il punto ideografico come un punto): `esempio` + U+FF0E + `com` lo e'. */
  private fun isAddress(value: String): Boolean {
    val text = Normalizer.normalize(value, Normalizer.Form.NFKC).replace(Char(0x3002), '.')
    if (address.containsMatchIn(text) || ipv4.containsMatchIn(text)) return true
    for (match in domain.findAll(text)) {
      val last = match.value.substringAfterLast('.').lowercase()
      val next = text.getOrNull(match.range.last + 1)
      val path = next == '/' || (next == ':' && (text.getOrNull(match.range.last + 2)?.isDigit() == true))
      if (path || last.startsWith("xn--") || last !in fileExtensions) return true
    }
    return false
  }

  private class Found(val start: Int, val end: Int, val type: String, val value: String?)

  /** Un pezzo di testo: [code] o no. I pezzi si susseguono senza buchi dall'inizio alla fine. */
  private class Piece(val start: Int, val end: Int, val code: Boolean)

  private fun pieces(text: String, spans: List<CodeSpans.Span>): List<Piece> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<Piece>(spans.size * 2 + 1)
    var at = 0
    for (span in spans) {
      if (span.start > at) out += Piece(at, span.start, code = false)
      if (span.end > span.start) out += Piece(span.start, span.end, code = true)
      at = maxOf(at, span.end)
    }
    if (at < text.length) out += Piece(at, text.length, code = false)
    return out
  }

  /**
   * Da dove comincia la fine della risposta: quello che resta dopo l'ultimo contenuto (testo o codice) quando si tolgono spazi,
   * a capo e marcatori. Un marcatore che comincia da li' in poi e' in fondo; uno prima ha del contenuto dopo.
   */
  private fun tailStart(text: String, pieces: List<Piece>, found: List<Found>): Int {
    var j = found.lastIndex
    for (index in pieces.indices.reversed()) {
      val piece = pieces[index]
      if (piece.code) return piece.end
      var i = piece.end
      while (i > piece.start) {
        if (j >= 0 && found[j].end == i) {
          i = found[j].start
          j--
        } else if (text[i - 1].isWhitespace()) {
          i--
        } else {
          // Il segno di una citazione o di una voce davanti a un marcatore (`> [[segue:a]]`, `- [[segue:a]]`) non e' contenuto.
          val lineStart = maxOf(text.lastIndexOf('\n', i - 1) + 1, piece.start)
          if (lineStart < i && onlySign(text.substring(lineStart, i))) i = lineStart else return i
        }
      }
    }
    return 0
  }

  // --- Dove sta il codice -----------------------------------------------------------------------------------------------------

  /**
   * Dove il testo e' codice: i recinti e gli spezzoni in linea, letti come li legge `FluidMarkdownParser`.
   *
   * Si legge una riga alla volta, togliendo i `>` di una citazione. **Un recinto** comincia con almeno tre apici o tre tilde (su
   * una riga sua o dopo il segno di una voce d'elenco: `1. ` o `- `); un recinto di apici non ha altri apici nella riga di
   * apertura (`` ```print(1)``` stampa `` e' uno spezzone in linea), con la tilde si'. Si chiude con una riga di soli quei segni,
   * almeno altrettanti, oppure dove finisce quello che lo contiene: la citazione (la prima riga con meno `>`), la voce (la prima
   * riga non vuota e non rientrata), o il testo. **Uno spezzone in linea** si cerca dentro un blocco di testo solo: un
   * paragrafo, una voce con le sue righe rientrate, un titolo, una riga di citazione, una cella di tabella. Una riga vuota, un
   * titolo, un recinto, una voce nuova, una citazione diversa, la fine di una tabella chiudono il blocco.
   */
  internal object CodeSpans {
    /** Un intervallo `[start, end)` di codice. */
    class Span(val start: Int, val end: Int)

    internal enum class Role { Other, Paragraph, ParagraphContinuation, Item, NumberedItem, ItemContinuation }

    /** Le stesse righe usate per riconoscere il codice, prima dell'estrazione. */
    internal class Line(val start: Int, val end: Int, val depth: Int, val content: Int) {
      var role = Role.Other
      var itemIndent = -1
      var cleaned: String? = null
      var keepQuote = false
      var fenceBody = false
      var mayHaveCommand = false
      var omit = false
      var blankLinesBefore = 0
      var ordered = false
      var hasNextItem = false
      var blank = false
      var separateLeft = false
      var closeFence: String? = null
      val isItem get() = role == Role.Item || role == Role.NumberedItem
      val continues get() = role == Role.ParagraphContinuation || role == Role.ItemContinuation
    }

    /** La pulizia visita le righe in ordine. Il cursore salta i pezzi già classificati come codice. */
    internal class Source {
      var lines: List<Line> = emptyList()
      private var index = 0
      var text: String = ""
      private var paragraphDepth = -1
      private var separatedAt = -1

      /** La continuazione resta rientrata, ma la riga soppressa ha separato
       * due paragrafi. Il nuovo paragrafo non deve inghiottire il blocco dopo. */
      fun resumeItem(row: Line, out: StringBuilder?) {
        paragraphDepth = row.depth
        if (out != null) {
          separatedAt = row.start
          out.append(blankLine(row))
        }
      }

      fun at(offset: Int): Line? {
        while (index < lines.size && lines[index].start < offset) index++
        return lines.getOrNull(index)?.takeIf { it.start == offset }
      }

      fun keepItemBoundaries(prefix: String): String {
        val row = lines.getOrNull(index) ?: return prefix
        // Anche un segno emerso nella continuazione di una lista può
        // diventare testo. Il numero della sottovoce seguente resta strutturale.
        if (!row.isItem && row.role != Role.ItemContinuation) return prefix
        paragraphDepth = row.depth
        if (!row.separateLeft && row.role != Role.ItemContinuation) return prefix
        val start = prefix.lastIndexOf('\n') + 1
        if (row.role == Role.ItemContinuation) {
          // Il segno torna letterale. È ancora testo della madre, con il
          // rientro sorgente e un confine prima del codice già riconosciuto.
          var end = row.content
          while (end < row.end && (text[end] == ' ' || text[end] == '\t')) end++
          val split = start + row.content - row.start
          return buildString {
            append(prefix, 0, start)
            if (separatedAt != row.start) append(blankLine(row))
            append(text, row.start, end)
            append(prefix, split, prefix.length)
          }
        }
        return prefix.replaceRange(start, start, blankLine(row))
      }

      // Conta il primo blocco che rimane. Anche la riga adiacente potrebbe
      // sparire oppure perdere il proprio segno durante la pulizia.
      fun breakBefore(offset: Int): String? {
        val row = at(offset) ?: return null
        if (row.blankLinesBefore > 0) {
          paragraphDepth = -1
          return blankLine(row).repeat(row.blankLinesBefore)
        }
        if (paragraphDepth < 0) return null
        // Segui la voce durante la visita ordinata, senza riesaminarne il
        // suffisso a ogni segno reso letterale sulla stessa continuazione.
        if (row.role == Role.ItemContinuation && row.depth == paragraphDepth) return null
        val depth = paragraphDepth
        paragraphDepth = -1
        if (row.depth != depth) return null
        if (row.role == Role.Item) row.separateLeft = true
        if (row.role != Role.NumberedItem && row.role != Role.Paragraph) return null
        row.separateLeft = false
        return blankLine(row)
      }

      private fun blankLine(row: Line): String {
        val crlf = index > 0 && row.start - lines[index - 1].end == 2
        return ">".repeat(row.depth) + if (crlf) "\r\n" else "\n"
      }
    }

    private class Fence(
      val mark: Char, val size: Int, val line: Line, val listIndent: Int, val body: Int,
    ) {
      val start get() = line.start
      val depth get() = line.depth

      var firstBody = -1

      // Una chiusura più a sinistra ridurrebbe il margine comune del corpo.
      // Riprendi il rientro della prima riga utile fino al margine dell'apertura,
      // compreso l'eventuale tab che lo attraversa. Conserva la citazione.
      fun closing(text: String): String = buildString {
        append(text, start, line.content)
        var margin = 0
        for (i in line.content until body) margin += if (text[i] == '\t') 4 else 1
        if (margin > 0) append(quoteSeparator(text, line.content))
        if (firstBody < 0) {
          repeat(margin) { append(' ') }
        } else {
          var i = firstBody
          while (margin > 0 && (text[i] == ' ' || text[i] == '\t')) {
            margin -= if (text[i] == '\t') 4 else 1
            append(text[i++])
          }
        }
        repeat(size) { append(mark) }
      }
    }

    private class Item(val indent: Int, val textStart: Int, val number: Int?)

    private val bullet = Regex("[-*+•]\\s+(.*)")
    private val numbered = Regex("(\\d{1,4})[.)]\\s+(.*)")
    private val headingLine = Regex("(#{1,6})\\s+(.*)")
    private val tableDelimiter = Regex(":?-{1,}:?")

    /** `\` + uno di questi segni non apre niente (i segni che il lettore Markdown dell'engine toglie con la barra rovescia). */
    private const val Escapable = "\\`*_{}[]()#+-.!|~>"

    fun of(text: String): List<Span> = scanBlocks(text, null)

    // Per ogni riga che esce da una voce e inizia con un possibile chip, conserva
    // il numero di caratteri del margine originale, compresi gli eventuali «>».
    @JvmSynthetic
    internal fun scanBlocks(text: String, boundaries: MutableMap<Int, Int>?): List<Span> =
      scanBlocks(text, boundaries, null)

    @JvmSynthetic
    internal fun scanBlocks(
      text: String,
      boundaries: MutableMap<Int, Int>?,
      previous: MutableMap<Int, PreviousBlock>?,
    ): List<Span> = scanBlocks(text, boundaries, previous, null)

    @JvmSynthetic
    internal fun scanBlocks(
      text: String,
      boundaries: MutableMap<Int, Int>?,
      previous: MutableMap<Int, PreviousBlock>?,
      source: Source?,
    ): List<Span> {
      val lines = lines(text)
      source?.lines = lines
      source?.text = text
      val spans = ArrayList<Span>()
      var fence: Fence? = null
      var unitStart = -1
      var unitEnd = -1
      var unitDepth = 0
      var unitIndent = -1
      var unitItem: Line? = null

      fun markExit(line: Line, depth: Int, indent: Int) {
        if (indent < 0 || boundaries == null) return
        var start = line.content
        while (start < line.end && (text[start] == ' ' || text[start] == '\t')) start++
        if (line.depth == depth && text.startsWith("[[", start)) {
          boundaries[line.start] = start - line.start
        }
      }

      fun flush(keepItem: Boolean = false) {
        if (unitStart >= 0) scan(text, unitStart, unitEnd, spans)
        unitStart = -1
        unitIndent = -1
        if (!keepItem) unitItem = null
      }

      var i = 0
      while (i < lines.size) {
        val line = lines[i]
        val open = fence
        if (open != null) {
          val from = if (open.depth == 0) line.start else stripTo(text, line, open.depth)
          val blank = isBlank(text, from, line.end)
          val belongs = (open.depth == 0 || line.depth >= open.depth) &&
            (open.listIndent < 0 || blank || indentOf(text, from, line.end) > open.listIndent)
          if (!belongs) {
            // Il recinto ha già chiuso l'unità di prosa. Vale il margine della voce
            // che lo ha aperto anche quando manca la riga di chiusura esplicita.
            markExit(line, open.depth, open.listIndent)
            if (source != null && contains(text, line.content, line.end, '[')) {
              line.closeFence = open.closing(text)
            }
            // Anche gli spazi e le righe vuote prima dell'uscita fanno parte del corpo.
            spans += Span(open.start, lines[i - 1].end)
            fence = null
            continue
          }
          line.fenceBody = true
          val trimmed = text.substring(from, line.end).trim()
          if (trimmed.length >= open.size && trimmed.all { it == open.mark }) {
            spans += Span(open.start, trimEnd(text, line.start, line.end))
            fence = null
          } else if (!blank && open.firstBody < 0) {
            open.firstBody = from
          }
          i++
          continue
        }

        if (isBlank(text, line.content, line.end)) {
          line.blank = true
          flush(keepItem = true)
          i++
          continue
        }
        val trimmed = text.substring(line.content, line.end).trim()
        line.mayHaveCommand = trimmed.contains("[[")
        val item = item(text, line.content, line.end)
        // Una voce apre un elenco (e un recinto sulla sua riga e' suo) solo se interrompe il paragrafo: `2)` o `3.` dopo un
        // paragrafo ne e' la continuazione, e solo `1` (o un trattino) comincia un elenco.
        val paragraphOpen = unitStart >= 0 && unitIndent < 0 && unitDepth == line.depth
        val opensList = item != null && (!paragraphOpen || item.number == null || item.number == 1)
        // Uno stacco o un recinto chiude la ricerca del codice in linea, ma
        // non necessariamente la lista. Conserva il margine dell'ultima voce.
        val left = unitItem
        if (unitStart < 0 && left != null && line.mayHaveCommand) {
          previous?.put(line.start, PreviousBlock(left.depth, left.itemIndent))
        }
        if (unitStart >= 0 && (opensList || line.depth != unitDepth) && line.mayHaveCommand &&
          (unitIndent >= 0 || contains(text, unitStart, unitEnd, '`'))
        ) previous?.put(line.start, PreviousBlock(unitDepth, unitIndent))
        if (opensList) {
          line.role = if (item!!.number == null || item.number == 1) Role.Item else Role.NumberedItem
          line.itemIndent = item.indent
          line.separateLeft = unitStart >= 0 && unitDepth == line.depth && item.indent > unitIndent
          line.ordered = item.number != null
          if (left != null && left.depth == line.depth) left.hasNextItem = true
        }
        val onLine = fenceOpen(trimmed)
        val onItem = if (onLine == null && opensList) fenceOpen(text.substring(item!!.textStart, line.end).trim()) else null
        val opening = onLine ?: onItem
        if (opening != null) {
          flush()
          val owner = if (onLine == null) item else null
          if (owner != null) unitItem = line
          fence = Fence(opening.first, opening.second, line, owner?.indent ?: -1, owner?.textStart ?: line.content)
          i++
          continue
        }
        if (isRule(trimmed)) {
          flush()
          i++
          continue
        }
        if (headingLine.matches(trimmed)) {
          flush()
          scan(text, line.content, line.end, spans)
          i++
          continue
        }
        if (i + 1 < lines.size && isTableStart(text, line, lines[i + 1])) {
          flush()
          scanCells(text, line, spans)
          var j = i + 2
          while (j < lines.size && lines[j].depth == line.depth && contains(text, lines[j].content, lines[j].end, '|') &&
            !isBlank(text, lines[j].content, lines[j].end)
          ) {
            scanCells(text, lines[j], spans)
            j++
          }
          i = j
          continue
        }
        if (opensList) {
          flush()
          unitStart = item!!.textStart
          unitEnd = line.end
          unitDepth = line.depth
          unitIndent = item.indent
          unitItem = line
        } else if (unitStart >= 0 && unitDepth == line.depth && (unitIndent < 0 || indentOf(text, line.content, line.end) > unitIndent)) {
          line.itemIndent = unitIndent
          line.role = if (unitIndent < 0) Role.ParagraphContinuation else Role.ItemContinuation
          unitEnd = line.end
        } else {
          line.role = Role.Paragraph
          // A parità di citazione siamo qui solo quando il rientro, in colonne,
          // non supera quello della voce. La pulizia non deve farlo aumentare.
          markExit(line, unitDepth, unitIndent)
          flush()
          unitStart = line.content
          unitEnd = line.end
          unitDepth = line.depth
          unitIndent = -1
        }
        i++
      }
      flush()
      fence?.let { spans += Span(it.start, text.length) }
      return spans
    }

    /** Le righe, senza gli a capo (`\n` e `\r\n`), coi `>` di citazione tolti dal contenuto. */
    private fun lines(text: String): List<Line> {
      val out = ArrayList<Line>()
      var at = 0
      while (true) {
        val newline = text.indexOf('\n', at)
        var end = if (newline < 0) text.length else newline
        if (end > at && text[end - 1] == '\r') end--
        var p = at
        var depth = 0
        while (true) {
          var q = p
          while (q < end && (text[q] == ' ' || text[q] == '\t')) q++
          if (q < end && text[q] == '>') {
            depth++
            q++
            if (q < end && text[q] == ' ') q++
            p = q
          } else {
            break
          }
        }
        out += Line(at, end, depth, p)
        if (newline < 0) break
        at = newline + 1
      }
      return out
    }

    /** Dove comincia il contenuto di [line] se se ne tolgono solo [levels] livelli di citazione. */
    private fun stripTo(text: String, line: Line, levels: Int): Int {
      var p = line.start
      repeat(levels) {
        var q = p
        while (q < line.end && (text[q] == ' ' || text[q] == '\t')) q++
        if (q < line.end && text[q] == '>') {
          q++
          if (q < line.end && text[q] == ' ') q++
          p = q
        }
      }
      return p
    }

    /** Una riga che apre un recinto: i segni e quanti sono. Negli apici, niente altri apici dopo; con la tilde si'. */
    private fun fenceOpen(trimmed: String): Pair<Char, Int>? {
      if (!(trimmed.startsWith("```") || trimmed.startsWith("~~~"))) return null
      val mark = trimmed[0]
      val run = trimmed.takeWhile { it == mark }.length
      if (mark == '`' && trimmed.indexOf('`', run) >= 0) return null
      return mark to run
    }

    /** Una linea: tre o piu' `-`, `*` o `_` dello stesso segno, e al piu' spazi. A mano: l'espressione regolare con un gruppo ripetuto va in ricorsione. */
    private fun isRule(trimmed: String): Boolean {
      if (trimmed.length < 3) return false
      val mark = trimmed[0]
      if (mark != '-' && mark != '*' && mark != '_') return false
      var count = 0
      for (c in trimmed) {
        if (c == mark) count++ else if (!c.isWhitespace()) return false
      }
      return count >= 3
    }

    /** La stessa grammatica usata per decidere se il codice continua sulla riga dopo. */
    fun startsItem(text: String, from: Int): Boolean = opensItem(text, from, false)

    @JvmSynthetic
    internal fun opensItem(text: String, from: Int, paragraph: Boolean): Boolean {
      val c = text.getOrNull(from) ?: return false
      if (c !in "-*+•" && c !in '0'..'9' && c != ' ' && c != '\t') return false
      val end = text.indexOfAny(charArrayOf('\r', '\n'), from).let { if (it < 0) text.length else it }
      val marker = item(text, from, end) ?: return false
      return !paragraph || marker.number == null || marker.number == 1
    }

    /** Una voce d'elenco: `-`, `*`, `+` o `•`, oppure `1.` o `1)`, e uno spazio. */
    private fun item(text: String, from: Int, to: Int): Item? {
      val indent = indentOf(text, from, to)
      // Le tabulazioni valgono quattro colonne ma occupano un solo carattere.
      var restStart = from
      while (restStart < to && (text[restStart] == ' ' || text[restStart] == '\t')) restStart++
      val rest = text.substring(restStart, to)
      bullet.matchEntire(rest)?.let { return Item(indent, restStart + it.groups[1]!!.range.first, null) }
      numbered.matchEntire(rest)?.let { return Item(indent, restStart + it.groups[2]!!.range.first, it.groupValues[1].toIntOrNull()) }
      return null
    }

    /** Il rientro, con la tabulazione che vale quattro, come lo conta il lettore Markdown. */
    private fun indentOf(text: String, from: Int, to: Int): Int {
      var n = 0
      var i = from
      while (i < to) {
        when (text[i]) {
          ' ' -> n++
          '\t' -> n += 4
          else -> return n
        }
        i++
      }
      return n
    }

    private fun isBlank(text: String, from: Int, to: Int): Boolean {
      for (i in from until to) if (!text[i].isWhitespace()) return false
      return true
    }

    private fun contains(text: String, from: Int, to: Int, c: Char): Boolean {
      for (i in from until to) if (text[i] == c) return true
      return false
    }

    private fun trimEnd(text: String, from: Int, to: Int): Int {
      var e = to
      while (e > from && text[e - 1].isWhitespace()) e--
      return e
    }

    // --- Le tabelle ---------------------------------------------------------------------------------------------------------

    /** Le celle di una riga di tabella, come intervalli: via la barra in testa e in coda, `\|` non divide. */
    private fun cells(text: String, from: Int, to: Int): List<Pair<Int, Int>> {
      var a = from
      var b = to
      while (a < b && text[a].isWhitespace()) a++
      while (b > a && text[b - 1].isWhitespace()) b--
      if (a < b && text[a] == '|') a++
      if (b > a && text[b - 1] == '|' && !(b - 2 >= a && text[b - 2] == '\\')) b--
      val out = ArrayList<Pair<Int, Int>>()
      var start = a
      var i = a
      while (i < b) {
        val c = text[i]
        if (c == '\\' && i + 1 < b && text[i + 1] == '|') {
          i += 2
          continue
        }
        if (c == '|') {
          out += start to i
          start = i + 1
        }
        i++
      }
      out += start to b
      return out
    }

    private fun isTableStart(text: String, head: Line, delimiter: Line): Boolean {
      if (delimiter.depth != head.depth) return false
      if (!contains(text, head.content, head.end, '|') || !contains(text, delimiter.content, delimiter.end, '-')) return false
      val cellsOfDelimiter = cells(text, delimiter.content, delimiter.end)
      return cellsOfDelimiter.isNotEmpty() &&
        cellsOfDelimiter.size == cells(text, head.content, head.end).size &&
        cellsOfDelimiter.all { tableDelimiter.matches(text.substring(it.first, it.second).trim()) }
    }

    private fun scanCells(text: String, line: Line, spans: MutableList<Span>) {
      for ((from, to) in cells(text, line.content, line.end)) scan(text, from, to, spans)
    }

    // --- Gli spezzoni in linea --------------------------------------------------------------------------------------------

    /** Come legge il testo in linea l'engine: `\` + segno non apre niente; una serie di apici si chiude su una uguale. */
    private fun scan(text: String, from: Int, to: Int, out: MutableList<Span>) {
      var i = from
      while (i < to) {
        val c = text[i]
        when {
          c == '\\' && i + 1 < to && text[i + 1] in Escapable -> i += 2
          c == '`' -> {
            val run = runLength(text, i, to)
            val close = findRun(text, i + run, run, to)
            if (close < 0) {
              i += run
            } else {
              out += Span(i, close + run)
              i = close + run
            }
          }
          else -> i++
        }
      }
    }

    private fun runLength(text: String, at: Int, to: Int): Int {
      var n = 0
      while (at + n < to && text[at + n] == '`') n++
      return n
    }

    private fun findRun(text: String, from: Int, length: Int, to: Int): Int {
      var i = from
      while (i < to) {
        if (text[i] == '`') {
          val run = runLength(text, i, to)
          if (run == length) return i
          i += run
        } else {
          i++
        }
      }
      return -1
    }
  }
}
