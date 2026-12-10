package dev.antigravity.fluidengine.ai.orchestrator

import java.text.Normalizer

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
 * (`ChipParser.KnownTypes + setOf("radar")`); **vuoto, spegne tutti i chip** (con i suggerimenti accesi, `segue` resta: lo aggiunge
 * il parser da se'). Un tipo che **aggiunge** l'app (non di serie) vale con e senza i due punti (`[[radar]]`, `[[radar:Bologna]]`,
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
 * non occupano un posto. Il filtro [accept] dell'app non li vede: sono di un solo tipo. Con `followUps = 0` (di serie) `segue` e'
 * un marcatore come gli altri e tutto va come prima.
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
  private class Markers(val marker: Regex, val shell: Regex)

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
      Markers(Regex("\\[\\[(?:$valuedAlt|$bareAlt)]]", RegexOption.IGNORE_CASE), Regex(shell, RegexOption.IGNORE_CASE))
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
    // Con i suggerimenti accesi `segue` e' sempre fra i tipi: lo dice l'app con `followUps`, non serve scriverlo due volte.
    val markers = markersFor(if (followUps > 0) types + FOLLOW_UP_ID else types)
    val pieces = pieces(text, if (outsideCode) CodeSpans.of(text) else emptyList())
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
      if (followUps > 0 && m.type == FOLLOW_UP_ID) {
        if (m.start >= tailFrom && validFollowUp(m.value) && chip !in ups && ups.size < followUps) ups += chip
      } else if (accept(chip) && chip !in chips && chips.size < max) {
        chips += chip
      }
    }
    val parts = ArrayList<String>(pieces.size)
    for (piece in pieces) {
      val part = text.substring(piece.start, piece.end)
      // Una riga se ne va intera (`- [[segue:a]]`) solo se il pezzo la copre davvero: da un a capo (o dall'inizio) a un a capo (o alla fine).
      val startsLine = piece.start == 0 || text[piece.start - 1] == '\n'
      val endsLine = piece.end == text.length || text[piece.end] == '\n' || (text[piece.end] == '\r' && piece.end + 1 < text.length && text[piece.end + 1] == '\n')
      parts += if (piece.code) part else clean(part, markers, startsLine, endsLine)
    }
    // Si pulisce in testa e in coda solo se li' c'e' testo: il codice resta com'e', anche negli spazi e negli a capo finali.
    if (pieces.isNotEmpty()) {
      if (!pieces.first().code) parts[0] = parts[0].trimStart()
      if (!pieces.last().code) parts[parts.lastIndex] = parts[parts.lastIndex].trimEnd()
    }
    return Parsed(parts.joinToString(""), chips, ups)
  }

  /**
   * Il testo senza i marcatori e i chip d'azione, come prima di R38 (senza i suggerimenti): solo fuori dal codice, salvo
   * `outsideCode = false`.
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
   * Un pezzo di testo fuori dal codice: via i marcatori, via gli spazi in fondo alle righe, mai piu' di una riga vuota di seguito.
   * Una riga che era solo un marcatore dietro il segno di una citazione o di una voce (`> [[segue:a]]`) se ne va intera, ma solo se
   * il pezzo la copre tutta ([startsLine], [endsLine]): `- [[apri:X]] \`ls\`` tiene il suo segno, perche' la riga continua col codice.
   */
  private fun clean(part: String, markers: Markers, startsLine: Boolean, endsLine: Boolean): String {
    val out = StringBuilder(part.length)
    var at = 0
    while (at < part.length) {
      val newline = part.indexOf('\n', at)
      val end = if (newline < 0) part.length else newline + 1
      val line = part.substring(at, end)
      val removed = removeMarkers(line, markers)
      val wholeLine = (at > 0 || startsLine) && (newline >= 0 || endsLine)
      val sign = wholeLine && removed.length != line.length && removed.isNotBlank() && onlySign(removed)
      if (!sign) out.append(removed)
      at = end
    }
    return collapseBlankRuns(out.toString().replace(trailingBlanks, ""))
  }

  /**
   * Una riga fatta solo del segno di una citazione (`>`, anche piu' di uno) e di una voce (`-`, `*`, `+`, `•`, `1.`, `1)`), con spazi.
   * A mano e non con un'espressione regolare con un gruppo ripetuto: con migliaia di `>` quella fa traboccare la pila.
   */
  private fun onlySign(s: String): Boolean {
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
        if (digits > 4 || i >= s.length || (s[i] != '.' && s[i] != ')')) return false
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
   * Una fila di tre o piu' a capo diventa due (una riga vuota sola). A mano e non con un'espressione regolare con un gruppo
   * ripetuto (`(?:\r?\n){3,}`): quella va in ricorsione per ogni a capo e su una fila lunga fa traboccare la pila.
   */
  private fun collapseBlankRuns(s: String): String {
    if (!s.contains("\n\n\n") && !s.contains("\n\r\n\n") && !s.contains("\n\n\r\n") && !s.contains("\r\n\r\n\r\n")) return s
    val out = StringBuilder(s.length)
    var i = 0
    while (i < s.length) {
      if (s[i] == '\n' || (s[i] == '\r' && i + 1 < s.length && s[i + 1] == '\n')) {
        var j = i
        var count = 0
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
        }
        if (count >= 3) out.append("\n\n") else out.append(s, i, j)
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
   */
  private fun removeMarkers(line: String, markers: Markers): String {
    if (!line.contains("[[")) return line
    val gone = Gone.toString()
    var s = markers.marker.replace(line, gone)
    if (s == line) return line
    repeat(3) {
      val next = markers.shell.replace(s, gone)
      if (next == s) return s.replace(gone, "")
      s = next
    }
    return s.replace(gone, "")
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

    /** Una riga: `[start, end)` senza gli a capo; [content] dove comincia dopo i `>`; [depth] quanti `>`. */
    private class Line(val start: Int, val end: Int, val depth: Int, val content: Int)

    private class Fence(val mark: Char, val length: Int, val depth: Int, val listIndent: Int, val start: Int, var lastEnd: Int)

    private class Item(val indent: Int, val textStart: Int, val number: Int?)

    private val bullet = Regex("[-*+•]\\s+(.*)")
    private val numbered = Regex("(\\d{1,4})[.)]\\s+(.*)")
    private val headingLine = Regex("(#{1,6})\\s+(.*)")
    private val tableDelimiter = Regex(":?-{1,}:?")

    /** `\` + uno di questi segni non apre niente (i segni che il lettore Markdown dell'engine toglie con la barra rovescia). */
    private const val Escapable = "\\`*_{}[]()#+-.!|~>"

    fun of(text: String): List<Span> {
      val lines = lines(text)
      val spans = ArrayList<Span>()
      var fence: Fence? = null
      var unitStart = -1
      var unitEnd = -1
      var unitDepth = 0
      var unitIndent = -1

      fun flush() {
        if (unitStart >= 0) scan(text, unitStart, unitEnd, spans)
        unitStart = -1
        unitIndent = -1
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
            spans += Span(open.start, open.lastEnd)
            fence = null
            continue
          }
          val trimmed = text.substring(from, line.end).trim()
          if (trimmed.length >= open.length && trimmed.all { it == open.mark }) {
            spans += Span(open.start, trimEnd(text, line.start, line.end))
            fence = null
          } else if (!blank) {
            open.lastEnd = trimEnd(text, line.start, line.end)
          }
          i++
          continue
        }

        if (isBlank(text, line.content, line.end)) {
          flush()
          i++
          continue
        }
        val trimmed = text.substring(line.content, line.end).trim()
        val item = item(text, line.content, line.end)
        // Una voce apre un elenco (e un recinto sulla sua riga e' suo) solo se interrompe il paragrafo: `2)` o `3.` dopo un
        // paragrafo ne e' la continuazione, e solo `1` (o un trattino) comincia un elenco.
        val paragraphOpen = unitStart >= 0 && unitIndent < 0 && unitDepth == line.depth
        val opensList = item != null && (!paragraphOpen || item.number == null || item.number == 1)
        val onLine = fenceOpen(trimmed)
        val onItem = if (onLine == null && opensList) fenceOpen(text.substring(item!!.textStart, line.end).trim()) else null
        val opening = onLine ?: onItem
        if (opening != null) {
          flush()
          fence = Fence(opening.first, opening.second, line.depth, if (onLine == null) item!!.indent else -1, line.start, trimEnd(text, line.start, line.end))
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
        } else if (unitStart >= 0 && unitDepth == line.depth && (unitIndent < 0 || indentOf(text, line.content, line.end) > unitIndent)) {
          unitEnd = line.end
        } else {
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

    /** Una voce d'elenco: `-`, `*`, `+` o `•`, oppure `1.` o `1)`, e uno spazio. */
    private fun item(text: String, from: Int, to: Int): Item? {
      val indent = indentOf(text, from, to)
      // Come `FluidMarkdownParser.listMarker`: toglie `indent` caratteri, e la tabulazione conta quattro ma e' uno solo. Una riga
      // rientrata con una tabulazione non ha una voce (la prova di parita' `R38ChipParityTest` la tiene allineata).
      val restStart = from + minOf(indent, to - from)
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
