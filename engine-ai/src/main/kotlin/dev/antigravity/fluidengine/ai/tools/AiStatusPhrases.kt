package dev.antigravity.fluidengine.ai.tools

import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.text.Normalizer
import java.util.Locale

/**
 * Le **frasi fisse** di cosa fa l'assistente, per le righe di stato che PampAI manda alle altre app (R4, scelta di
 * Alessio del 27/11/2026): «Tante frasi fisse, con i riassunti del thinking generati dai modelli visibili almeno nelle
 * prime parole, come nelle chat ChatGPT o Claude. E per i tool una piccola frase come "Leggo il meteo" con l'icona di
 * Fluid Weather accanto».
 *
 * Le righe **non contengono mai testo libero**: ne' quello del modello, ne' gli argomenti di un tool (un nome, una
 * mail, una nota), ne' il nome del modello o del fornitore. Si sceglie da qui:
 * - **il ragionamento**: [thinking], una frase da un insieme di [ThinkingCount]. **Una sola per ragionamento** (scelta
 *   di Alessio): si sceglie all'inizio e resta; il ragionamento dopo prende la seguente ([nextThinking]), cosi' una
 *   domanda non ripete la stessa. Il riassunto del ragionamento, se il modello lo da', va a parte ([thought] e
 *   [thoughtPreview]);
 * - **gli strumenti**: [tool] legge il **nome** del tool (un identificatore dello sviluppatore, non testo della
 *   persona), ne ricava l'ambito (il meteo, i voti, il calendario…) e l'azione (leggere, scrivere, togliere, mandare,
 *   riprodurre, aprire) e restituisce la frase fissa con la chiave dell'icona ([AiStatusPhrase.icon]). Uno strumento
 *   fuori catalogo dice «Uso Fluid Weather»: «Uso» col nome dell'app che lo fornisce (scelta di Alessio).
 *
 * Le frasi sono in italiano e in inglese: **l'italiano solo per l'italiano, l'inglese per ogni altra lingua** (F8.86, la
 * regola dell'engine di F8.53, come `AiAssistTexts`; prima ogni lingua che non cominciava per `en` cadeva sull'italiano), e
 * di serie nella lingua del processo ([FluidLanguage.current]). Le parole sono «a occhio» (27/11/2026): prima persona al
 * presente, come «Leggo il meteo»; quelle del ragionamento sono **giocose** alla maniera di Claude Code (scelta di
 * Alessio: vivaci ma brevi, mai battute che sembrino un errore o una presa in giro), coi puntini; quelle degli strumenti
 * sono sobrie e senza.
 */
object AiStatusPhrases {

  /** La riga dice che l'assistente pensa ([thinking]). */
  const val KindThinking = "thinking"

  /** La riga dice che l'assistente usa uno strumento ([tool]). */
  const val KindTool = "tool"

  /** Le chiavi delle icone di [AiStatusPhrase.icon]: l'app le disegna quando non ha l'icona dell'app. */
  const val IconThinking = "thinking"
  const val IconTool = "tool"

  // ── I passi dell'engine (non sono strumenti di un'app): si passano a [tool] col loro nome. ──────────────────────

  /** Legge la pagina che l'app ha mandato. */
  const val StepPage = "step.page"

  /** Riassume il testo. */
  const val StepSummarize = "step.summarize"

  /** Riscrive il testo (gli stili di Writing Tools). */
  const val StepRewrite = "step.rewrite"

  /** Scrive la risposta. */
  const val StepWrite = "step.write"

  /** Cerca lo strumento giusto (`cerca_strumenti`, `altri_tool`, `apri_categoria`). */
  const val StepSearchTools = "step.search_tools"

  /** Passa al ragionamento piu' profondo (`modello_avanzato`). */
  const val StepDeep = "step.deep"

  /** F9.13: legge il file arrivato da un'app (un documento cosi' com'e'). */
  const val StepFile = "step.file"

  /** F9.13: guarda la foto arrivata da un'app. */
  const val StepFilePhoto = "step.file_photo"

  /** F9.13: legge il testo di un documento arrivato da un'app. */
  const val StepFileText = "step.file_text"

  /** F9.13: aspetta che finisca la domanda di prima nella stessa chat. */
  const val StepQueued = "step.queued"

  internal const val StepListen = "step.listen"
  internal const val StepTranscribe = "step.transcribe"
  internal const val StepWait = "step.wait"
  internal const val StepSwitchProvider = "step.switch_provider"
  internal const val StepConfirm = "step.confirm"

  // ── Il ragionamento ─────────────────────────────────────────────────────────────────────────────────────────

  private val ThinkingIt = listOf(
    "Rimugino…", "Ci rimugino su…", "Frullo le idee…", "Macino pensieri…", "Sbroglio la matassa…", "Annodo i fili…",
    "Collego i puntini…", "Metto in fila i pezzi…", "Assemblo i tasselli…", "Accendo la lampadina…", "Spremo le meningi…",
    "Sgranchisco i neuroni…", "Scaldo i neuroni…", "Faccio girare gli ingranaggi…", "Lucido le idee…", "Distillo le idee…",
    "Impasto le idee…", "Lascio lievitare l'idea…", "Do forma ai pensieri…", "Tesso il filo…", "Seguo il filo…",
    "Sciolgo i nodi…", "Peso le parole…", "Cesello la risposta…", "Rifinisco i dettagli…", "Faccio due più due…",
    "Metto a fuoco…", "Esploro le possibilità…", "Rovisto tra le idee…", "Scarto le ipotesi deboli…", "Allineo i pianeti…",
    "Ci penso su…", "Faccio ordine nelle idee…", "Trovo la quadra…", "Lavoro di fino…", "Scompongo il problema…",
    "Ricompongo il puzzle…", "Riordino i pensieri…", "Do una lucidata…", "Accordo le idee…",
  )
  private val ThinkingEn = listOf(
    "Pondering…", "Mulling it over…", "Noodling…", "Percolating…", "Untangling…", "Tying threads…",
    "Connecting the dots…", "Lining up the pieces…", "Fitting tiles together…", "Lighting the bulb…", "Brainstorming…",
    "Stretching neurons…", "Warming up neurons…", "Turning the gears…", "Polishing ideas…", "Distilling…",
    "Kneading ideas…", "Letting it rise…", "Shaping thoughts…", "Weaving…", "Following the thread…",
    "Untying knots…", "Weighing words…", "Chiseling the answer…", "Fine-tuning…", "Putting two and two together…",
    "Focusing…", "Exploring options…", "Rummaging through ideas…", "Pruning weak ideas…", "Aligning the stars…",
    "Thinking it over…", "Tidying up thoughts…", "Squaring it away…", "Crafting…", "Breaking it down…",
    "Solving the puzzle…", "Sorting thoughts…", "Buffing it up…", "Tuning ideas…",
  )

  /** Quante frasi del ragionamento ci sono (le stesse in ogni lingua). */
  val ThinkingCount: Int = ThinkingIt.size

  /** Il passo fra due frasi del ragionamento: primo con [ThinkingCount] (40), quindi il giro le tocca tutte. */
  private const val ThinkingStride = 7

  /** La frase del ragionamento numero [index] (qualunque intero: si prende il resto). */
  fun thinking(index: Int, language: String = FluidLanguage.current.tag): String =
    (if (en(language)) ThinkingEn else ThinkingIt)[Math.floorMod(index, ThinkingCount)]

  /** La prima frase per una domanda: [seed] e' qualcosa della domanda (il suo id), cosi' ogni domanda parte altrove. */
  fun firstThinking(seed: Int): Int = Math.floorMod(seed, ThinkingCount)

  /** La frase dopo [previous]: mai la stessa, e il giro le tocca tutte prima di ripeterne una. */
  fun nextThinking(previous: Int): Int = Math.floorMod(previous + ThinkingStride, ThinkingCount)

  /** L'indice di [line] fra le frasi del ragionamento, in una lingua qualunque; null se non e' una di loro. */
  fun thinkingIndexOf(line: String): Int? {
    val i = ThinkingIt.indexOf(line).takeIf { it >= 0 } ?: ThinkingEn.indexOf(line).takeIf { it >= 0 }
    return i
  }

  // ── Gli strumenti ───────────────────────────────────────────────────────────────────────────────────────────

  /**
   * La frase fissa per lo strumento [name] (il nome del tool: `meteo_previsioni`, `evento_crea`, `getForecast`, il nome
   * con il dominio davanti dei tool delle altre app, un passo `Step*`). Fuori catalogo: «Uso [appName]» («Uso Fluid
   * Weather»), «Uso un'app» se c'e' l'app ([hasApp]) ma non il suo nome, «Uso uno strumento» senza app. [appName] e' il
   * nome dell'app (la sua etichetta), mai testo della persona: chi la passa la controlla.
   */
  fun tool(name: String, language: String = FluidLanguage.current.tag, hasApp: Boolean = false, appName: String? = null): AiStatusPhrase {
    val english = en(language)
    Steps[name.trim().lowercase()]?.let { return it.phrase(Action.Read, english) }
    val tokens = tokens(name)
    val action = action(tokens)
    val domain = Domains.firstOrNull { it.matches(tokens) }
    return domain?.phrase(action, english) ?: generic(english, hasApp || appName != null, appName)
  }

  /**
   * La frase fissa per una riga scritta a mano dall'esecutore («Controllo il meteo», «Scrivo a Gemma Rossi»): la riga
   * stessa se e' una frase di questo catalogo, altrimenti l'ambito e l'azione letti dalle sue parole, come per un nome
   * di tool. **La riga non esce mai**: esce solo una frase fissa. Senza un ambito riconosciuto: con un'app «Uso
   * [appName]», senza una frase del ragionamento (chi scrive «Chiedo a un modello» sta pensando).
   */
  fun fromLine(line: String, language: String = FluidLanguage.current.tag, hasApp: Boolean = false, seed: Int = 0, appName: String? = null): AiStatusPhrase {
    val clean = line.trim()
    val english = en(language)
    thinkingIndexOf(clean)?.let { return AiStatusPhrase(thinking(it, language), IconThinking, KindThinking, known = true) }
    Known[clean]?.let { return it.domain.phrase(it.action, english) }
    val tokens = tokens(clean)
    val action = action(tokens)
    Domains.firstOrNull { it.matches(tokens) }?.let { return it.phrase(action, english) }
    if (hasApp || appName != null) return generic(english, true, appName)
    return AiStatusPhrase(thinking(firstThinking(seed), language), IconThinking, KindThinking, known = false)
  }

  /** Vero se [line] e' una frase di questo catalogo (in una lingua qualunque); «Uso <app>» no, perche' porta un nome. */
  fun isPhrase(line: String): Boolean = thinkingIndexOf(line) != null || line in Known || line in GenericLines

  /** Tutte le frasi degli strumenti nella lingua [language], senza doppioni: per le prove e per chi le vuole mostrare. */
  fun toolLines(language: String = FluidLanguage.current.tag): List<String> {
    val english = en(language)
    val out = LinkedHashSet<String>()
    (Steps.values + Domains).forEach { d -> Action.entries.forEach { a -> out += d.phrase(a, english).line } }
    out += generic(english, true, null).line
    out += generic(english, false, null).line
    return out.toList()
  }

  // ── Il riassunto del ragionamento ───────────────────────────────────────────────────────────────────────────

  /** Il tetto di [thoughtPreview]: l'inizio, per la riga chiusa (che lo tronca ancora alla sua larghezza). */
  const val ThoughtMaxChars = 120

  /**
   * Il tetto di [thought]: qualche paragrafo, quanto si legge nella sequenza aperta. «A occhio» (27/11/2026): un
   * riassunto di Gemini o di OpenAI e' di solito un titolo e un paragrafo di 300–600 caratteri.
   */
  const val ThoughtTextMaxChars = 1_500

  private val LeadingTitle = Regex("^\\s*\\*\\*([^*\\n]{2,160}?)\\*\\*")
  private val ParagraphBreak = Regex("\\n\\s*\\n")

  /**
   * Il riassunto del ragionamento [summary] come lo mostra la sequenza aperta: [AiStatusThought.title] il titolo in
   * grassetto con cui comincia (Gemini e OpenAI ne mettono uno: «**Analizzo il peso del voto**»), [AiStatusThought.text]
   * il resto a paragrafi (separati da una riga vuota), ognuno su una riga, senza i segni del markdown, al piu' [maxChars]
   * caratteri tagliati fra due parole («…» in fondo). Null se non resta niente.
   *
   * E' solo la forma: le chiavi e i nomi dei modelli li guarda chi manda il riassunto (in `engine-ai-bridge`, che lo
   * toglie intero piuttosto che riscriverlo).
   */
  fun thought(summary: String, maxChars: Int = ThoughtTextMaxChars): AiStatusThought? {
    val normalized = summary.replace("\r\n", "\n").replace('\r', '\n')
    val match = LeadingTitle.find(normalized)
    val title = match?.groupValues?.get(1)?.let { oneLine(it) }?.takeIf { it.isNotEmpty() }
    val rest = if (match != null) normalized.substring(match.range.last + 1) else normalized
    var text = rest.split(ParagraphBreak).map { oneLine(it) }.filter { it.isNotEmpty() }.joinToString("\n\n")
    if (text.length > maxChars) {
      val cut = text.lastIndexOf(' ', maxChars - 1).takeIf { it > maxChars / 2 } ?: (maxChars - 1)
      text = text.substring(0, cut).trimEnd(' ', ',', ';', ':', '.', '-', '\n') + "…"
    }
    return if (title == null && text.isEmpty()) null else AiStatusThought(title, text.ifEmpty { null })
  }

  /**
   * R39 · P-94 · Il ragionamento [text] **diviso in passi**, nell'ordine: un passo per ogni titolo in grassetto con cui
   * comincia un blocco («**Controllo i voti**», il titolo prende il paragrafo che lo segue) e uno per ogni altro paragrafo
   * (separati da una riga vuota). Ogni passo e' come quello di [thought]: il titolo su una riga, il testo su una riga senza i
   * segni del markdown, al piu' [maxChars] caratteri tagliati fra due parole («…» in fondo). Vuota se non resta niente.
   *
   * Si chiama sul testo che cresce: un titolo non ancora chiuso in fondo («**Contr») non si mostra finche' non si chiude,
   * poi diventa il suo titolo (niente passo che compare e sparisce). La divisione fra un giro e l'altro (uno strumento in
   * mezzo) la fa chi accumula: qui c'e' un giro solo. E' solo la forma, come [thought]: le chiavi e i nomi dei modelli li guarda chi manda i passi fuori dall'app.
   */
  fun thoughtSteps(text: String, maxChars: Int = ThoughtTextMaxChars): List<AiStatusThought> {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val out = ArrayList<AiStatusThought>()
    var pendingTitle: String? = null
    val blocks = normalized.split(StepBreak)
    blocks.forEachIndexed { index, block ->
      if (block.isBlank()) return@forEachIndexed
      if (index == blocks.lastIndex && OpenTitle.matches(block)) return@forEachIndexed
      val match = LeadingTitle.find(block)
      val title = match?.groupValues?.get(1)?.let { oneLine(it) }?.takeIf { it.isNotEmpty() }
      val body = clip(oneLine(if (match != null) block.substring(match.range.last + 1) else block), maxChars)
      if (title != null) {
        pendingTitle?.let { out += AiStatusThought(it, null) }
        if (body.isEmpty()) pendingTitle = title else { out += AiStatusThought(title, body); pendingTitle = null }
      } else if (body.isNotEmpty()) {
        out += AiStatusThought(pendingTitle, body)
        pendingTitle = null
      }
    }
    pendingTitle?.let { out += AiStatusThought(it, null) }
    return out
  }

  /** Un titolo in grassetto ancora aperto in fondo al testo che cresce: «**Contr», «**Controllo i voti*». */
  private val OpenTitle = Regex("\\s*\\*\\*[^*\\n]{0,160}\\*?\\s*")

  /** Un paragrafo, o una riga che e' tutta un titolo in grassetto anche senza la riga vuota prima. */
  private val StepBreak = Regex("\\n\\s*\\n|\\n(?=[ \\t]*\\*\\*[^*\\n]{2,160}?\\*\\*[ \\t]*(?:\\n|$))")

  private fun clip(text: String, maxChars: Int): String {
    if (text.length <= maxChars) return text
    val cut = text.lastIndexOf(' ', maxChars - 1).takeIf { it > maxChars / 2 } ?: (maxChars - 1)
    return text.substring(0, cut).trimEnd(' ', ',', ';', ':', '.', '-', '\n') + "…"
  }

  /** Su una riga, senza i segni del markdown (tolti, non sostituiti: «*peso*:» resta «peso:»). */
  private fun oneLine(text: String): String = text.replace(Control, " ").replace(Markup, "").replace(Space, " ").trim()

  private val BoldTitle = Regex("\\*\\*([^*\\n]{2,160}?)\\*\\*")
  /**
   * I segni del markdown: asterischi, apici inversi, cancelletti, citazioni, tabelle, barrati, i link; il trattino basso
   * solo ai bordi di una parola (`_corsivo_`), mai dentro (`meteo_previsioni`, e una chiave `gsk_…` resta riconoscibile).
   */
  private val Markup = Regex("[*`#>|~]+|(?<![\\p{L}\\p{N}])_+|_+(?![\\p{L}\\p{N}])|\\[(?=[^\\]]*\\]\\()|\\]\\([^)]*\\)")
  private val Space = Regex("[\\s\\p{Z}]+")
  private val Control = Regex("[\\p{Cc}\\p{Cf}]")

  /**
   * Le prime parole del riassunto del ragionamento [summary], su una riga: il titolo in grassetto se il modello ne mette
   * uno (Gemini e i riassunti di OpenAI cominciano con «**Titolo**»), altrimenti l'inizio del testo; senza i segni del
   * markdown, senza a capo, al piu' [maxChars] caratteri tagliati fra due parole («…» in fondo). Null se non resta niente.
   *
   * E' solo la forma: le chiavi e i nomi dei modelli li guarda chi manda la riga (in `engine-ai-bridge`, che la toglie
   * intera piuttosto che riscriverla).
   */
  fun thoughtPreview(summary: String, maxChars: Int = ThoughtMaxChars): String? {
    val source = BoldTitle.find(summary)?.groupValues?.get(1) ?: summary
    val flat = oneLine(source)
    if (flat.isEmpty()) return null
    if (flat.length <= maxChars) return flat
    val cut = flat.lastIndexOf(' ', maxChars - 1).takeIf { it > maxChars / 2 } ?: (maxChars - 1)
    return flat.substring(0, cut).trimEnd(' ', ',', ';', ':', '.', '-') + "…"
  }

  // ── dentro ──────────────────────────────────────────────────────────────────────────────────────────────────

  /** F8.86: `it` (anche `it-CH`) è l'italiano, ogni altra lingua l'inglese (F8.53). */
  private fun en(language: String) =
    FluidLanguage.of(language.trim().replace('_', '-').takeIf { it.isNotEmpty() }?.let { Locale.forLanguageTag(it) }) == FluidLanguage.English

  internal enum class Action { Read, Write, Edit, Delete, Send, Play, Stop, Open }

  /** Le parole di un nome o di una riga: minuscole, senza accenti, spezzate su tutto cio' che non e' lettera o cifra e fra `camelCase`. */
  internal fun tokens(text: String): List<String> {
    val camel = text.replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ")
    val plain = Normalizer.normalize(camel, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    return plain.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
  }

  /**
   * Una regola di parola: `radice` vale per ogni parola che comincia cosi', `=parola` solo per quella parola, `a+b`
   * quando ci sono tutte e due.
   */
  private fun matchesRule(rule: String, tokens: List<String>): Boolean = when {
    '+' in rule -> rule.split('+').all { part -> matchesRule(part, tokens) }
    rule.startsWith("=") -> rule.substring(1) in tokens
    else -> tokens.any { it.startsWith(rule) }
  }

  private val Verbs: List<Pair<Action, List<String>>> = listOf(
    Action.Delete to listOf("elimin", "delete", "rimuov", "remove", "cancell", "=togli", "dimentic", "forget", "=annulla",
      "=cancel", "disattiv", "disable", "chiud", "dismiss", "=clear", "svuot"),
    Action.Send to listOf("=invia", "=invio", "=send", "=manda", "=mando", "condivid", "=share", "inoltr", "forward", "rispond", "reply", "=chiama",
      "=call", "pubblic", "=post"),
    Action.Write to listOf("=crea", "create", "aggiung", "=add", "nuov", "=new", "=salva", "=save", "scriv", "=write",
      "=imposta", "=set", "prepar", "compose", "=segna", "=mark", "programm", "=registra", "=ricorda", "remember", "genera",
      "=attiva", "=enable", "=insert", "=put"),
    Action.Edit to listOf("modific", "=edit", "=update", "=aggiorna", "=cambia", "=change", "spost", "=move", "rinomin",
      "rename", "posticip", "snooze"),
    Action.Stop to listOf("=ferma", "=stop", "=pausa", "=pause", "=termina", "=end"),
    Action.Play to listOf("riprodu", "=play", "=avvia", "=start", "=riprendi", "=resume", "shuffle", "ripet", "=skip",
      "=next", "=controllo"),
    Action.Open to listOf("=apri", "=apro", "=open", "=mostra", "=show", "naviga"),
  )

  private fun action(tokens: List<String>): Action =
    Verbs.firstOrNull { (_, rules) -> rules.any { matchesRule(it, tokens) } }?.first ?: Action.Read

  /** Le frasi di un ambito in una lingua: [read] sempre, le altre azioni quando hanno una frase loro. */
  private class Lines(
    val read: String,
    val write: String? = null,
    val edit: String? = null,
    val delete: String? = null,
    val send: String? = null,
    val play: String? = null,
    val open: String? = null,
    val stop: String? = null,
  ) {
    fun of(action: Action): String = when (action) {
      Action.Read -> read
      Action.Write -> write ?: read
      Action.Edit -> edit ?: write ?: read
      Action.Delete -> delete ?: write ?: read
      Action.Send -> send ?: write ?: read
      Action.Play -> play ?: read
      Action.Stop -> stop ?: play ?: read
      Action.Open -> open ?: read
    }
  }

  private class Domain(val id: String, val icon: String, val rules: List<String>, val italian: Lines, val english: Lines) {
    fun matches(tokens: List<String>) = rules.any { rule -> matchesRule(rule, tokens) }
    fun phrase(action: Action, inEnglish: Boolean) =
      AiStatusPhrase((if (inEnglish) english else italian).of(action), icon, KindTool, known = true)
  }

  /**
   * R38 P-68. La frase di un passo già concluso, anche se la cronologia è stata scritta
   * nell'altra lingua. Si coniugano solo frasi del catalogo, mai un riassunto dell'utente.
   */
  fun finished(line: String, language: String = FluidLanguage.current.tag): String {
    val clean = line.trim().removeSuffix("…").removeSuffix("...").trimEnd()
    val english = en(language)
    thinkingIndexOf("$clean…")?.let { return if (english) ThoughtEn[it] else ThoughtIt[it] }
    val known = Known[clean]
    val localized = when {
      known != null -> known.domain.phrase(known.action, english).line
      clean in GenericLines -> generic(english, clean == "Uso un'app" || clean == "Using an app", null).line
      clean.startsWith("Uso ") || clean.startsWith("Using ") ->
        generic(english, true, clean.substringAfter(' ')).line
      else -> return line
    }
    when (localized) {
      "Ci penso più a fondo" -> return "Ci ho pensato più a fondo"
      "Mi segno un ricordo" -> return "Ho annotato un ricordo"
      "Passo a un altro servizio" -> return "Ho cambiato servizio"
    }
    val verb = localized.substringBefore(' ')
    val past = Past[verb] ?: return localized
    return past + localized.removePrefix(verb)
  }

  // Stesso indice del passo vivo, anche quando si riapre la cronologia in un'altra lingua.
  private val ThoughtIt = listOf(
    "Ho rimuginato", "Ci ho rimuginato su", "Ho frullato le idee", "Ho macinato pensieri", "Ho sbrogliato la matassa",
    "Ho annodato i fili", "Ho collegato i puntini", "Ho messo in fila i pezzi", "Ho assemblato i tasselli", "Ho acceso la lampadina",
    "Ho spremuto le meningi", "Ho sgranchito i neuroni", "Ho scaldato i neuroni", "Ho fatto girare gli ingranaggi", "Ho lucidato le idee",
    "Ho distillato le idee", "Ho impastato le idee", "Ho lasciato lievitare l'idea", "Ho dato forma ai pensieri", "Ho tessuto il filo",
    "Ho seguito il filo", "Ho sciolto i nodi", "Ho pesato le parole", "Ho cesellato la risposta", "Ho rifinito i dettagli",
    "Ho fatto due più due", "Ho messo a fuoco", "Ho esplorato le possibilità", "Ho rovistato tra le idee", "Ho scartato le ipotesi deboli",
    "Ho allineato i pianeti", "Ci ho pensato su", "Ho fatto ordine nelle idee", "Ho trovato la quadra", "Ho lavorato di fino",
    "Ho scomposto il problema", "Ho ricomposto il puzzle", "Ho riordinato i pensieri", "Ho dato una lucidata", "Ho accordato le idee",
  )
  private val ThoughtEn = listOf(
    "Pondered", "Mulled it over", "Noodled", "Let the ideas percolate", "Untangled the problem",
    "Tied threads together", "Connected the dots", "Lined up the pieces", "Fitted the tiles together", "Lit the bulb",
    "Brainstormed", "Stretched my neurons", "Warmed up my neurons", "Turned the gears", "Polished my ideas",
    "Distilled my ideas", "Kneaded my ideas", "Let it rise", "Shaped my thoughts", "Wove the threads together",
    "Followed the thread", "Untied the knots", "Weighed the words", "Chiseled the answer", "Fine-tuned the details",
    "Put two and two together", "Focused", "Explored the options", "Rummaged through ideas", "Pruned weak ideas",
    "Aligned the stars", "Thought it over", "Tidied up my thoughts", "Squared it away", "Crafted the answer",
    "Broke it down", "Solved the puzzle", "Sorted my thoughts", "Buffed it up", "Tuned my ideas",
  )

  // Solo i verbi iniziali delle frasi fisse. Il test enumera l'intero catalogo nelle due lingue.
  private val Past = mapOf(
    "Aggiorno" to "Ho aggiornato", "Aggiungo" to "Ho aggiunto", "Apro" to "Ho aperto",
    "Ascolto" to "Ho ascoltato", "Aspetto" to "Ho aspettato", "Avvio" to "Ho avviato",
    "Calcolo" to "Ho calcolato", "Cambio" to "Ho cambiato", "Cancello" to "Ho cancellato",
    "Cerco" to "Ho cercato", "Chiudo" to "Ho chiuso", "Condivido" to "Ho condiviso",
    "Consulto" to "Ho consultato", "Controllo" to "Ho controllato", "Correggo" to "Ho corretto",
    "Creo" to "Ho creato", "Dimentico" to "Ho dimenticato", "Faccio" to "Ho fatto",
    "Fermo" to "Ho fermato", "Giustifico" to "Ho giustificato", "Guardo" to "Ho guardato",
    "Imposto" to "Ho impostato", "Invio" to "Ho inviato", "Leggo" to "Ho letto", "Metto" to "Ho messo",
    "Modifico" to "Ho modificato", "Preparo" to "Ho preparato",
    "Registro" to "Ho registrato", "Regolo" to "Ho regolato", "Riassumo" to "Ho riassunto",
    "Riscrivo" to "Ho riscritto", "Salvo" to "Ho salvato", "Scarico" to "Ho scaricato",
    "Scrivo" to "Ho scritto", "Sistemo" to "Ho sistemato", "Spengo" to "Ho spento",
    "Sposto" to "Ho spostato", "Tolgo" to "Ho tolto", "Traduco" to "Ho tradotto",
    "Trascrivo" to "Ho trascritto", "Uso" to "Ho usato",
    "Adding" to "Added", "Adjusting" to "Adjusted", "Changing" to "Changed", "Checking" to "Checked",
    "Closing" to "Closed", "Converting" to "Converted", "Creating" to "Created", "Deleting" to "Deleted",
    "Dismissing" to "Dismissed", "Doing" to "Did", "Downloading" to "Downloaded", "Drafting" to "Drafted",
    "Editing" to "Edited", "Finding" to "Looked for", "Fixing" to "Fixed", "Forgetting" to "Forgot",
    "Getting" to "Got", "Justifying" to "Justified", "Listening" to "Listened", "Logging" to "Logged",
    "Looking" to "Looked", "Moving" to "Moved", "Opening" to "Opened", "Organizing" to "Organized",
    "Pausing" to "Paused", "Playing" to "Played", "Reading" to "Read", "Recording" to "Recorded",
    "Removing" to "Removed", "Rewriting" to "Rewrote", "Saving" to "Saved", "Searching" to "Searched",
    "Sending" to "Sent", "Setting" to "Set", "Sharing" to "Shared", "Starting" to "Started",
    "Stopping" to "Stopped", "Summarizing" to "Summarized", "Switching" to "Switched", "Taking" to "Took",
    "Thinking" to "Thought", "Tidying" to "Tidied", "Transcribing" to "Transcribed",
    "Translating" to "Translated", "Turning" to "Turned", "Updating" to "Updated", "Using" to "Used",
    "Waiting" to "Waited", "Working" to "Worked", "Writing" to "Wrote",
  )

  /** Fuori catalogo: «Uso Fluid Weather» col nome dell'app, «Uso un'app» senza il nome, «Uso uno strumento» senza app. */
  private fun generic(english: Boolean, hasApp: Boolean, appName: String?): AiStatusPhrase {
    val line = when {
      appName != null -> if (english) "Using $appName" else "Uso $appName"
      hasApp -> if (english) "Using an app" else "Uso un'app"
      else -> if (english) "Using a tool" else "Uso uno strumento"
    }
    return AiStatusPhrase(line, IconTool, KindTool, known = false)
  }

  private val GenericLines: Set<String> = buildSet {
    for (english in listOf(false, true)) {
      add(generic(english, true, null).line)
      add(generic(english, false, null).line)
    }
  }

  private val Steps: Map<String, Domain> = listOf(
    Domain(StepPage, "page", emptyList(), Lines("Leggo la pagina"), Lines("Reading the page")),
    Domain(StepSummarize, "summary", emptyList(), Lines("Riassumo il testo"), Lines("Summarizing the text")),
    Domain(StepRewrite, "rewrite", emptyList(), Lines("Riscrivo il testo"), Lines("Rewriting the text")),
    Domain(StepWrite, "write", emptyList(), Lines("Scrivo la risposta"), Lines("Writing the answer")),
    Domain(StepSearchTools, "search", emptyList(), Lines("Cerco lo strumento giusto"), Lines("Finding the right tool")),
    Domain(StepDeep, "thinking", emptyList(), Lines("Ci penso più a fondo"), Lines("Thinking it through more deeply")),
    Domain(StepFile, "page", emptyList(), Lines("Leggo il file"), Lines("Reading the file")),
    Domain(StepFilePhoto, "image", emptyList(), Lines("Guardo la foto"), Lines("Looking at the photo")),
    Domain(StepFileText, "page", emptyList(), Lines("Leggo il testo del documento"), Lines("Reading the document's text")),
    Domain(StepQueued, "time", emptyList(), Lines("Aspetto la domanda di prima"), Lines("Waiting for the previous question")),
    Domain(StepListen, "mic", emptyList(), Lines("Ascolto"), Lines("Listening")),
    Domain(StepTranscribe, "write", emptyList(), Lines("Trascrivo la domanda"), Lines("Transcribing the question")),
    Domain(StepWait, "time", emptyList(), Lines("Aspetto di poter riprovare"), Lines("Waiting to retry")),
    Domain(StepSwitchProvider, "convert", emptyList(), Lines("Passo a un altro servizio"), Lines("Switching services")),
    Domain(StepConfirm, "tasks", emptyList(), Lines("Aspetto la conferma"), Lines("Waiting for confirmation")),
  ).associateBy { it.id }

  /**
   * Gli ambiti, **dal piu' specifico**: vince il primo che riconosce una parola del nome. Coprono gli strumenti
   * dell'engine (i passi, la ricerca dei tool, la memoria), di PampAI (telefono, musica, sveglie, contatti…), delle app
   * Pampa (ClasseViva, Fluid Weather, Fluid Transit, Pampa Notes, Pampa Mail, MyCloud Gallery, Universal Converter) e
   * dei connettori piu' comuni (GitHub, Notion, Slack, Linear, Jira, Google).
   */
  private val Domains: List<Domain> = listOf(
    Domain("search_tools", "search", listOf("strument", "=tool", "=tools", "categori", "sottocategori"),
      Lines("Cerco lo strumento giusto"), Lines("Finding the right tool")),
    Domain("deep", "thinking", listOf("modello+avanzat", "=deep", "=reasoning"),
      Lines("Ci penso più a fondo"), Lines("Thinking it through more deeply")),
    Domain("conversations", "chat", listOf("conversazion", "conversation", "=chats"),
      Lines("Cerco nelle conversazioni"), Lines("Searching past chats")),
    Domain("usage", "usage", listOf("consum", "=usage", "=quota"),
      Lines("Controllo i consumi"), Lines("Checking usage")),
    Domain("help", "help", listOf("aiut", "=help", "=guida", "=guide", "manual", "faq"),
      Lines("Leggo la guida"), Lines("Reading the guide")),
    Domain("translate", "translate", listOf("tradu", "translat"),
      Lines("Traduco"), Lines("Translating")),
    Domain("screenshot", "screen", listOf("screenshot", "=cattura"),
      Lines("Faccio uno screenshot"), Lines("Taking a screenshot")),
    Domain("screen", "screen", listOf("schermo", "=screen"),
      Lines("Guardo lo schermo"), Lines("Looking at the screen")),
    Domain("flashlight", "flashlight", listOf("torcia", "flashlight", "=torch"),
      Lines("Uso la torcia"), Lines("Using the flashlight")),
    Domain("battery", "battery", listOf("batteri", "battery", "=ricarica", "charging"),
      Lines("Controllo la batteria"), Lines("Checking the battery")),
    Domain("brightness", "device", listOf("luminos", "brightness"),
      Lines("Controllo la luminosità", "Regolo la luminosità"), Lines("Checking the brightness", "Adjusting the brightness")),
    Domain("volume", "volume", listOf("=volume", "=audio_level"),
      Lines("Controllo il volume", "Regolo il volume"), Lines("Checking the volume", "Adjusting the volume")),
    Domain("ringer", "volume", listOf("suoner", "ringer", "silenzios", "vibraz", "=vibrate"),
      Lines("Controllo la suoneria", "Cambio la suoneria"), Lines("Checking the ringer", "Changing the ringer")),
    Domain("dnd", "dnd", listOf("disturb", "=dnd", "=focus"),
      Lines("Controllo Non disturbare", "Imposto Non disturbare"), Lines("Checking Do Not Disturb", "Setting Do Not Disturb")),
    Domain("device", "device", listOf("dispositiv", "device", "=telefono", "=phone", "rotazion", "rotation", "=wifi", "bluetooth",
      "connession", "connectivity", "=rete", "=network", "memoria+dispositiv", "=storage", "spazio"),
      Lines("Controllo il telefono", "Regolo il telefono"), Lines("Checking the phone", "Adjusting the phone")),
    Domain("memory", "memory", listOf("ricord", "memori", "memory", "memories", "remember", "dimentic", "forget"),
      Lines("Consulto i ricordi", "Mi segno un ricordo", "Correggo un ricordo", "Dimentico un ricordo"),
      Lines("Checking memories", "Saving a memory", "Fixing a memory", "Forgetting a memory")),
    Domain("call", "call", listOf("chiamat", "=chiama", "=call", "=calls", "telefonat", "registro+chiamat"),
      Lines("Guardo le chiamate", "Preparo la chiamata", send = "Preparo la chiamata"),
      Lines("Checking calls", "Getting the call ready", send = "Getting the call ready")),
    Domain("weather", "weather", listOf("meteo", "weather", "forecast", "previsio", "pioggi", "=rain", "temperatur",
      "=vento", "=wind", "umidit", "humidity", "=uv", "allert", "neve", "=snow"),
      Lines("Leggo il meteo", "Salvo la località del meteo", delete = "Tolgo una località del meteo"),
      Lines("Reading the weather", "Saving a weather place", delete = "Removing a weather place")),
    Domain("grades", "grades", listOf("=voti", "=voto", "grade", "pagell", "valutazion", "=media+voti", "scrutin"),
      Lines("Controllo i voti"), Lines("Checking grades")),
    Domain("homework", "homework", listOf("compit", "homework", "assignment", "=test", "interrogaz"),
      Lines("Guardo i compiti"), Lines("Checking homework")),
    Domain("absences", "school", listOf("assenz", "absence", "giustific", "presenz", "attendance"),
      Lines("Controllo le assenze", "Giustifico un'assenza"), Lines("Checking absences", "Justifying an absence")),
    Domain("lessons", "school", listOf("lezion", "lesson", "materi", "subject", "=orario+scuol", "timetable", "argoment"),
      Lines("Guardo le lezioni"), Lines("Checking lessons")),
    Domain("school", "school", listOf("scuol", "school", "registro", "classevi", "docent", "teacher", "bachec", "circolar",
      "=note+disciplinar", "studen", "=classe"),
      Lines("Guardo il registro"), Lines("Checking the school register")),
    Domain("alarm", "alarm", listOf("svegli", "alarm"),
      Lines("Guardo le sveglie", "Imposto una sveglia", "Sposto la sveglia", "Spengo una sveglia"),
      Lines("Checking alarms", "Setting an alarm", "Moving the alarm", "Turning off an alarm")),
    Domain("timer", "timer", listOf("timer", "cronometr", "stopwatch", "countdown", "=conto+rovescia"),
      Lines("Guardo i timer", "Avvio un timer", "Cambio un timer", "Tolgo un timer", play = "Avvio un timer", stop = "Fermo un timer"),
      Lines("Checking timers", "Starting a timer", "Changing a timer", "Removing a timer", play = "Starting a timer", stop = "Stopping a timer")),
    Domain("calendar", "calendar", listOf("calendar", "=evento", "=eventi", "=event", "=events", "agenda", "appuntament",
      "appointment", "riunion", "meeting", "impegn"),
      Lines("Guardo il calendario", "Aggiungo un evento", "Modifico un evento", "Tolgo un evento", "Invio un invito"),
      Lines("Checking the calendar", "Adding an event", "Changing an event", "Removing an event", "Sending an invite")),
    Domain("shopping", "shopping", listOf("=spesa", "shopping", "carrell", "=cart", "acquist", "=ordine", "=ordini", "=order", "=orders"),
      Lines("Guardo la lista della spesa", "Aggiungo alla spesa", delete = "Tolgo dalla spesa"),
      Lines("Checking the shopping list", "Adding to the shopping list", delete = "Removing from the shopping list")),
    Domain("tasks", "tasks", listOf("=ticket", "=tickets", "=jira", "=linear", "=issue", "=issues", "=todoist", "=asana", "=trello"),
      Lines("Guardo le attività", "Creo un'attività", "Aggiorno un'attività", "Chiudo un'attività"),
      Lines("Checking tasks", "Creating a task", "Updating a task", "Closing a task")),
    Domain("reminders", "reminders", listOf("promemori", "reminder", "=todo", "=todos", "attivit", "checklist", "=lista", "=list+todo"),
      Lines("Guardo i promemoria", "Aggiungo un promemoria", "Modifico un promemoria", "Tolgo un promemoria"),
      Lines("Checking reminders", "Adding a reminder", "Changing a reminder", "Removing a reminder")),
    Domain("dates", "calendar", listOf("=data+calcol", "=date", "=dates", "=giorni", "=days", "festivit", "holiday"),
      Lines("Calcolo le date"), Lines("Working out dates")),
    Domain("time", "time", listOf("fuso", "timezone", "=ora", "=ore", "orolog", "=clock", "=time", "=now"),
      Lines("Guardo l'ora"), Lines("Checking the time")),
    Domain("mail", "mail", listOf("mail", "email", "=posta", "inbox", "gmail", "outlook", "=pec"),
      Lines("Leggo la posta", "Preparo una mail", "Sistemo la posta", "Cancello una mail", "Invio la mail"),
      Lines("Reading mail", "Drafting an email", "Tidying the inbox", "Deleting an email", "Sending the email")),
    Domain("messages", "chat", listOf("messagg", "message", "=sms", "=chat", "whatsapp", "telegram", "slack", "discord", "=teams"),
      Lines("Leggo i messaggi", "Preparo un messaggio", delete = "Cancello un messaggio", send = "Invio un messaggio"),
      Lines("Reading messages", "Drafting a message", delete = "Deleting a message", send = "Sending a message")),
    Domain("contacts", "person", listOf("contatt", "contact", "rubric", "=persona", "=persone", "people", "=person", "compleann", "birthday"),
      Lines("Cerco nei contatti", "Salvo un contatto", "Aggiorno un contatto", "Tolgo un contatto"),
      Lines("Searching contacts", "Saving a contact", "Updating a contact", "Removing a contact")),
    Domain("notes", "notes", listOf("=note", "=nota", "notes", "notebook", "appunt", "quadern", "=memo", "taccuin", "=keep"),
      Lines("Cerco nelle note", "Scrivo una nota", "Modifico una nota", "Tolgo una nota", "Condivido una nota"),
      Lines("Searching notes", "Writing a note", "Editing a note", "Removing a note", "Sharing a note")),
    Domain("imagegen", "image", listOf("genera+immagin", "generat+image", "disegn", "=draw", "illustraz", "=dalle", "=imagen"),
      Lines("Creo un'immagine"), Lines("Creating an image")),
    Domain("photos", "photos", listOf("=foto", "photo", "immagin", "=image", "=images", "galler", "=album", "=albums", "=video",
      "=videos", "scatt", "picture", "=selfie"),
      Lines("Cerco nelle foto", "Sistemo le foto", "Sistemo le foto", "Tolgo delle foto", "Condivido una foto"),
      Lines("Searching photos", "Organizing photos", "Organizing photos", "Removing photos", "Sharing a photo")),
    Domain("music", "music", listOf("musica", "music", "=brano", "=brani", "=song", "=songs", "playlist", "canzon", "=radio",
      "artist", "podcast", "spotify", "=media", "=traccia", "=track", "riproduzion"),
      Lines("Cerco la musica", "Salvo il brano", play = "Metto la musica", open = "Apro la musica", stop = "Metto in pausa la musica"),
      Lines("Looking for music", "Saving the track", play = "Playing music", open = "Opening music", stop = "Pausing the music")),
    Domain("route", "route", listOf("itinerar", "percors", "viaggi", "journey", "=route", "=routes", "direction", "naviga", "tragitt", "=trip"),
      Lines("Cerco il percorso", "Salvo il percorso", play = "Avvio la navigazione", open = "Avvio la navigazione", stop = "Fermo la navigazione"),
      Lines("Finding the route", "Saving the route", play = "Starting navigation", open = "Starting navigation", stop = "Stopping navigation")),
    Domain("transit", "transit", listOf("trasport", "transit", "=bus", "autobus", "=tram", "=metro", "=treno", "=treni", "=train",
      "fermat", "=linea", "=linee", "=line", "passagg", "partenz", "departure", "=corsa", "=corse", "ritard", "=mezzi",
      "=orari", "=live", "routine"),
      Lines("Guardo gli orari dei mezzi", "Salvo una fermata", delete = "Tolgo una fermata"),
      Lines("Checking transit times", "Saving a stop", delete = "Removing a stop")),
    Domain("position", "location", listOf("posizion", "location", "=gps", "=dove", "=where", "my+location"),
      Lines("Guardo la posizione"), Lines("Checking the location")),
    Domain("places", "map", listOf("luog", "=place", "=places", "indirizz", "address", "mappa", "=map", "=maps", "=posti", "=posto",
      "vicin", "nearby", "geocod", "ristorant", "negoz"),
      Lines("Cerco il luogo", "Salvo il posto", delete = "Tolgo un posto", open = "Apro la mappa"),
      Lines("Finding the place", "Saving the place", delete = "Removing a place", open = "Opening the map")),
    Domain("health", "health", listOf("salut", "health", "=passi", "=steps", "sonno", "=sleep", "battit", "heart", "allenament",
      "workout", "calori", "fitness", "=peso", "=weight"),
      Lines("Controllo i dati di salute", "Registro un dato di salute"), Lines("Checking health data", "Logging health data")),
    Domain("scan", "scan", listOf("scansion", "=scan", "=scanner", "=ocr", "=qr", "barcod", "codice+barre"),
      Lines("Leggo la scansione"), Lines("Reading the scan")),
    Domain("transcribe", "mic", listOf("trascri", "transcri", "dettat", "dictat"),
      Lines("Trascrivo l'audio"), Lines("Transcribing the audio")),
    Domain("recording", "mic", listOf("registrazion", "recording", "=audio", "=voce", "=voice", "vocal", "microfon"),
      Lines("Ascolto la registrazione", "Registro l'audio"), Lines("Listening to the recording", "Recording audio")),
    Domain("convert", "convert", listOf("conver", "convert", "formato", "=format", "=unita", "=units", "=unit",
      "misur", "measure"),
      Lines("Faccio la conversione", delete = "Fermo la conversione", open = "Apro il convertitore", stop = "Fermo la conversione"),
      Lines("Converting", delete = "Stopping the conversion", open = "Opening the converter", stop = "Stopping the conversion")),
    Domain("currency", "money", listOf("valut", "currency", "=cambio", "exchange", "=euro", "=dollari"),
      Lines("Controllo il cambio"), Lines("Checking exchange rates")),
    Domain("calc", "calculate", listOf("calcol", "calculat", "=math", "=conti", "percentual", "percent", "=somma", "=sum"),
      Lines("Faccio due conti"), Lines("Doing the math")),
    Domain("finance", "money", listOf("=spese", "expense", "budget", "=conto", "=bank", "banca", "bancari",
      "pagament", "payment", "=saldo", "balance", "fattur", "invoice", "abbonament", "subscription"),
      Lines("Controllo le spese", "Registro una spesa"), Lines("Checking expenses", "Logging an expense")),
    Domain("download", "download", listOf("scaric", "download", "=pacchetto", "=package"),
      Lines("Scarico un file"), Lines("Downloading a file")),
    Domain("docs", "docs", listOf("notion", "confluence", "=docs", "=doc", "document", "=wiki", "=gdoc", "=sheet", "=sheets",
      "foglio", "spreadsheet", "presentazion", "=slides"),
      Lines("Cerco nei documenti", "Scrivo un documento", "Modifico un documento", "Tolgo un documento", "Condivido un documento"),
      Lines("Searching documents", "Writing a document", "Editing a document", "Removing a document", "Sharing a document")),
    Domain("files", "folder", listOf("=file", "=files", "cartell", "folder", "archivi", "=drive", "dropbox", "onedrive", "=pdf",
      "allegat", "attachment", "=zip"),
      Lines("Cerco nei file", "Salvo il file", "Sposto il file", "Tolgo un file", "Condivido un file", open = "Apro il file"),
      Lines("Searching files", "Saving the file", "Moving the file", "Removing a file", "Sharing a file", open = "Opening the file")),
    Domain("code", "code", listOf("github", "gitlab", "bitbucket", "=repo", "=repos", "repositor", "=pull", "=commit", "=commits",
      "=branch", "codic", "=code", "=codebase"),
      Lines("Guardo il codice", "Apro una proposta di modifica", "Aggiorno il codice"),
      Lines("Looking at the code", "Opening a change", "Updating the code")),
    Domain("wiki", "web", listOf("wikipedi", "enciclopedi", "encyclopedia"),
      Lines("Leggo Wikipedia"), Lines("Reading Wikipedia")),
    Domain("definition", "book", listOf("definizion", "definition", "dizionari", "dictionary", "significat", "meaning",
      "sinonim", "synonym", "vocabolari"),
      Lines("Cerco la definizione"), Lines("Looking up the definition")),
    Domain("news", "news", listOf("notizi", "=news", "giornal", "headline", "titoli"),
      Lines("Leggo le notizie"), Lines("Reading the news")),
    Domain("sport", "sport", listOf("=sport", "sports", "partit", "=match", "classific", "standing", "calcio", "football",
      "campionat", "risultati+partit"),
      Lines("Controllo i risultati"), Lines("Checking the scores")),
    Domain("recipes", "food", listOf("ricett", "recipe", "cucin", "=cook", "cooking", "ingredient"),
      Lines("Cerco una ricetta"), Lines("Looking for a recipe")),
    Domain("books", "book", listOf("=libro", "=libri", "=book", "=books", "lettur", "=ebook", "=kindle"),
      Lines("Cerco nei libri"), Lines("Searching books")),
    Domain("web", "web", listOf("=web", "internet", "=sito", "=siti", "=site", "website", "=url", "=browse", "browser", "=link",
      "=google", "=bing", "=search+web", "=fetch"),
      Lines("Cerco sul web", open = "Apro la pagina web"), Lines("Searching the web", open = "Opening the web page")),
    Domain("page", "page", listOf("pagin", "=page"),
      Lines("Leggo la pagina"), Lines("Reading the page")),
    Domain("notifications", "notifications", listOf("notific", "notification", "=avvisi", "=alerts"),
      Lines("Guardo le notifiche", delete = "Chiudo una notifica"), Lines("Checking notifications", delete = "Dismissing a notification")),
    Domain("widget", "widget", listOf("widget"),
      Lines("Guardo il widget", "Aggiorno il widget"), Lines("Checking the widget", "Updating the widget")),
    Domain("updates", "update", listOf("aggiornament", "=updates", "=store", "=versione", "=version", "=release"),
      Lines("Controllo gli aggiornamenti"), Lines("Checking for updates")),
    Domain("account", "account", listOf("=account", "profil", "=login", "accesso", "passkey", "=password", "abbonat"),
      Lines("Controllo l'account"), Lines("Checking the account")),
    Domain("settings", "settings", listOf("impostazion", "setting", "preferenz", "preference", "=config", "configuraz", "=opzioni"),
      Lines("Controllo le impostazioni", "Cambio un'impostazione", open = "Apro le impostazioni"),
      Lines("Checking settings", "Changing a setting", open = "Opening settings")),
    Domain("share", "share", listOf("condivi", "=share", "=sharing"),
      Lines("Preparo la condivisione"), Lines("Getting it ready to share")),
    Domain("summary", "summary", listOf("riassu", "summar", "sintesi", "=tldr"),
      Lines("Riassumo il testo"), Lines("Summarizing the text")),
    Domain("rewrite", "rewrite", listOf("riscriv", "rewrit", "corregg", "proofread", "riformul", "rephrase"),
      Lines("Riscrivo il testo"), Lines("Rewriting the text")),
    Domain("answer", "write", listOf("=risposta", "=answer"),
      Lines("Scrivo la risposta"), Lines("Writing the answer")),
    Domain("apps", "apps", listOf("=app", "=apps", "applicazion", "install", "primo+piano", "=launcher"),
      Lines("Guardo le app", open = "Apro l'app"), Lines("Checking apps", open = "Opening the app")),
  )

  /** Ogni frase del catalogo, con l'ambito e l'azione: per riconoscere una riga gia' fissa ([fromLine], [isPhrase]). */
  private class KnownLine(val domain: Domain, val action: Action)

  private val Known: Map<String, KnownLine> = buildMap {
    for (d in Steps.values + Domains) for (a in Action.entries) for (english in listOf(true, false)) {
      val line = d.phrase(a, english).line
      if (line !in this) put(line, KnownLine(d, a))
    }
  }
}

/**
 * Una riga di stato fissa: [line], le parole; [icon], la chiave dell'icona da disegnare quando non c'e' quella
 * dell'app (`weather`, `grades`, `calendar`, `mail`…, `tool` per uno strumento fuori catalogo, `thinking`); [kind],
 * [AiStatusPhrases.KindThinking] o [AiStatusPhrases.KindTool]; [known], falso per la frase generica («Uso …»).
 */
data class AiStatusPhrase(val line: String, val icon: String, val kind: String, val known: Boolean = true)

/** Il riassunto del ragionamento a pezzi ([AiStatusPhrases.thought]): il titolo, se c'e', e i paragrafi. */
data class AiStatusThought(val title: String?, val text: String?)

/**
 * Un passo del lavoro dell'assistente, nella **sequenza** che le app mostrano quando si apre il ragionamento (R4,
 * scelta di Alessio del 27/11/2026, sul modello di ChatGPT web): i riassunti del ragionamento come paragrafi, i passi
 * brevi come righe, gli strumenti come righe con l'icona.
 *
 * - [kind]: [AiStatusPhrases.KindThinking] (un ragionamento) o [AiStatusPhrases.KindTool] (uno strumento);
 * - [line]: la frase fissa («Rimugino…», «Leggo il meteo», «Uso Fluid Weather»);
 * - [app]: il pacchetto dell'app dello strumento, per l'icona; [icon]: la chiave del glifo quando l'icona non c'e';
 * - [title] e [text]: il riassunto del ragionamento, quando il modello lo da' (il titolo diventa un passo breve, il
 *   testo un paragrafo).
 *
 * Kotlin puro: lo scrive `engine-ai-bridge` (`AiAssistProgress.steps`) e lo disegna `engine-ai-ui`
 * (`FluidAssistantReasoning`).
 */
data class AiStatusStep(
  val kind: String,
  val line: String,
  val app: String? = null,
  val icon: String? = null,
  val title: String? = null,
  val text: String? = null,
) {
  /** Un ragionamento (non uno strumento). */
  val thinking: Boolean get() = kind == AiStatusPhrases.KindThinking

  /** Vero se c'e' un riassunto del ragionamento da mostrare. */
  val hasThought: Boolean get() = title != null || text != null

  /**
   * R39 · P-94 · Senza il riassunto: [title] e [text] sono pensieri del modello (testo della persona e del modello), e un
   * passo stampato in un registro non li porta con se' (SEC-35). Restano la frase fissa, l'app e l'icona.
   */
  override fun toString(): String =
    "AiStatusStep(kind=$kind, line=$line, app=$app, icon=$icon, title=${title?.let { "<${it.length} caratteri>" }}, " +
      "text=${text?.let { "<${it.length} caratteri>" }})"

  companion object {
    /** Quanti passi tiene una sequenza: oltre, i piu' vecchi lasciano il posto. Una domanda dura al piu' 120 s. */
    const val MaxSteps = 300

    /**
     * Vero se [next] continua [last] invece di aggiungersi: lo stesso ragionamento (la stessa frase) senza un
     * riassunto nuovo, o col riassunto di prima che cresce (comincia come il precedente, con lo stesso titolo).
     */
    fun continues(last: AiStatusStep, next: AiStatusStep): Boolean {
      if (!last.thinking || !next.thinking || last.line != next.line) return false
      if (!next.hasThought || !last.hasThought) return true
      if (next.title != last.title) return false
      val before = last.text ?: return true
      return next.text?.startsWith(before.removeSuffix("…")) == true
    }

    /**
     * [steps] con [next] in coda: un ragionamento che continua prende il posto dell'ultimo passo (tenendo il riassunto se
     * il nuovo non ne ha), e oltre [MaxSteps] i piu' vecchi lasciano il posto.
     *
     * **Uno strumento e' sempre un passo in piu'**, anche uguale all'ultimo (R5 C3, W3 Sol 5): due letture del meteo di
     * fila sono due azioni, e la sequenza aperta le mostra tutte e due. I reinvii dello stesso evento li scarta chi ne
     * conosce il numero (l'assemblatore di `engine-ai-bridge`, sul `seq`), prima di chiamare questa funzione.
     */
    fun append(steps: List<AiStatusStep>, next: AiStatusStep): List<AiStatusStep> {
      val last = steps.lastOrNull() ?: return listOf(next)
      if (continues(last, next)) {
        val merged = if (next.hasThought) next else next.copy(title = last.title, text = last.text)
        return steps.dropLast(1) + merged
      }
      return (steps + next).takeLast(MaxSteps)
    }
  }
}
