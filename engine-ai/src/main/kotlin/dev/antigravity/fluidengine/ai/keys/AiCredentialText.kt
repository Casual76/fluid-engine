package dev.antigravity.fluidengine.ai.keys

/**
 * Forme di credenziali riconosciute nei testi. La memoria e il ponte usano le stesse forme per
 * rifiutare o oscurare una credenziale, anche quando il testo arriva a pezzi.
 */
object AiCredentialText {
  private val fields = listOf(
    "api_key", "api-key", "apikey", "x-goog-api-key", "authorization", "access_token", "refresh_token", "client_secret",
  )
  private const val Bearer = "bearer"
  private const val Token = "token"
  private const val Schemes = "(?:$Bearer|basic|$Token)"
  private const val LabelSeparator = """\s*[:=]\s*"""
  private const val SpokenSeparator = """\s+(?:è|is)\s+"""
  private const val TokenSeparator = "(?:$LabelSeparator|$SpokenSeparator)"
  private const val TokenChars = """[A-Za-z0-9._~+/-]"""
  private const val PrefixChars = """[A-Za-z0-9_-]"""
  private const val PrefixBoundary = "(?<!$PrefixChars)"
  private const val HasDigit = "(?=$TokenChars*[0-9])"

  private val prefixes = linkedMapOf(
    "gsk_" to "[A-Za-z0-9]{8,}",
    "AIza" to "$PrefixChars{10,}",
    "sk-or-" to "$PrefixChars{8,}",
    "sk-" to "(?:(?:proj-|ant-)$PrefixChars{16,}|[A-Za-z0-9]{16,}(?!$PrefixChars))",
    "eyJ" to """$PrefixChars{8,}\.$PrefixChars+\.$PrefixChars{8,}""",
    "ya29." to "$PrefixChars{8,}",
    "ghp_" to "$PrefixChars{8,}",
    "gho_" to "$PrefixChars{8,}",
    "sk_live_" to "[A-Za-z0-9_]{8,}",
    "rk_live_" to "[A-Za-z0-9_]{8,}",
  )

  private val fieldPattern = fields.joinToString("|", "(?:", ")", transform = Regex::escape)
  private const val TokenLead = """\b$Token["']?"""
  private const val LabelledToken = """$TokenLead$LabelSeparator["']?"""
  private const val SpokenToken = """$TokenLead$SpokenSeparator["']?"""
  private val patterns = listOf(
    Regex("""(?iu)$fieldPattern["']?\s*[:=]\s*["']?(?:$Schemes\s+)?[^\s"']{8,}"""),
    Regex("""(?iu)$Bearer\s+$TokenChars{12,}=*"""),
    Regex("""(?iu)(?:$LabelledToken|$SpokenToken$HasDigit)$TokenChars{16,}=*"""),
  ) + prefixes.map { (prefix, body) -> Regex(PrefixBoundary + Regex.escape(prefix) + body) }

  /** Vero se almeno una forma di credenziale compare in [text]. */
  fun contains(text: String): Boolean = patterns.any { it.containsMatchIn(text) }

  /** Sostituisce con [replacement] le forme di credenziali presenti in [text]. */
  fun scrub(text: String, replacement: String): String =
    patterns.fold(text) { out, pattern -> pattern.replace(out) { replacement } }

  /** Un prefisso separato dal valore resta nel buffer finché arriva la parola seguente. */
  private val context = Regex(
    """(?iu)(?:$fieldPattern["']?\s*(?:[:=]\s*["']?)?(?:$Schemes\s+)?|$Bearer\s+|$TokenLead(?:$TokenSeparator["']?|\s+))\z""",
  )
  private val namedMarkers = fields + Bearer
  private val longestMarker = (prefixes.keys + namedMarkers + Token).maxOf { it.length }
  private val prefixedMarker = prefixes.keys.joinToString("|", "$PrefixBoundary(?:", ")", transform = Regex::escape)
  private val namedMarker = namedMarkers.joinToString("|", transform = Regex::escape)
  private val marker = Regex("$prefixedMarker|(?iu:$namedMarker|$LabelledToken|$SpokenToken$HasDigit)")
  private val waitingSpokenToken = Regex("(?iu)$SpokenToken")
  private val prefixChar = Regex(PrefixChars)

  /** Indice del primo inizio possibile di credenziale, anche incompleta, o -1 se non ce n'è uno. */
  fun firstMarker(text: CharSequence): Int = marker.find(text)?.range?.first ?: -1

  /** Oscura intere credenziali anche quando attraversano il confine tra due pezzi. */
  class Stream(
    private val replacement: String,
    private val maxHold: Int = 256,
    private val maxKeyHold: Int = 4_096,
  ) {
    private val held = StringBuilder()
    private var swallowing = false
    // Se abbiamo emesso l'inizio di una parola lunga, il buffer non comincia da un confine.
    private var leftContext = ""

    /** Restituisce il testo che si può emettere, tenendo indietro eventuali credenziali incomplete. */
    fun push(delta: String): String {
      if (delta.isEmpty()) return ""
      var piece = delta
      if (swallowing) {
        val end = piece.indexOfFirst { it.isWhitespace() }
        if (end < 0) return ""
        swallowing = false
        piece = piece.substring(end)
      }
      held.append(piece)
      val cut = safeCut()
      if (cut > 0) return emit(cut)
      if (held.length <= maxHold) return ""
      // Una parola lunga può uscire solo fino a dove può cominciare una credenziale.
      val text = leftContext + held
      // Una cifra di «token è …» può arrivare in uno dei prossimi pezzi.
      val start = sequenceOf(AiCredentialText.firstMarker(text), waitingSpokenToken.find(text)?.range?.first ?: -1)
        .filter { it >= 0 }.minOrNull()
      val marker = if (start == null) -1 else start - leftContext.length
      return when {
        marker < 0 -> emit((held.length - (longestMarker - 1)).coerceAtLeast(0))
        marker > 0 -> emit(marker)
        held.length <= maxKeyHold -> ""
        else -> {
          held.setLength(0)
          swallowing = true
          replacement
        }
      }
    }

    /** Svuota il buffer. Se il testo è stato interrotto, copre anche la credenziale incompleta in fondo. */
    fun drain(complete: Boolean = true): String {
      swallowing = false
      val text = held.toString()
      held.setLength(0)
      val contextualText = leftContext + text
      val marker = if (complete) -1 else AiCredentialText.firstMarker(contextualText)
      val out = if (marker < 0) scrub(contextualText, replacement)
        else scrub(contextualText.substring(0, marker), replacement) + replacement
      return out.drop(leftContext.length).also { leftContext = "" }
    }

    /** Caratteri ancora nel buffer. */
    val pending: Int get() = held.length

    private fun emit(cut: Int): String {
      if (cut == 0) return ""
      val ready = held.substring(0, cut)
      val out = scrub(leftContext + ready, replacement).drop(leftContext.length)
      val last = ready.last()
      leftContext = when {
        last == '-' -> "-"
        prefixChar.matches(last.toString()) -> "_"
        else -> ""
      }
      held.delete(0, cut)
      return out
    }

    private fun safeCut(): Int {
      var cut = held.indexOfLast { it.isWhitespace() } + 1
      while (cut > 0) {
        val match = context.find(held.subSequence(0, cut)) ?: break
        var start = match.range.first
        while (start > 0 && !held[start - 1].isWhitespace()) start--
        if (start >= cut) break
        cut = start
      }
      return cut
    }
  }
}
