package dev.antigravity.fluidengine.foundation

/**
 * Campi sensibili nei testi: il registro, il ponte e la memoria riconoscono le stesse
 * grafie, comprese camelCase, snake_case e i nomi con trattino.
 */
object FluidCredentialFields {
  private val fields = listOf(
    "api_key", "x_goog_api_key", "access_token", "refresh_token", "api_token", "client_secret",
    "session_id", "session_token", "session",
  )
  private val boundary = """(?<![\p{L}\p{N}_-])"""
  private val names = fields.joinToString("|", "(?:", ")") { it.replace("_", "[-_]?") }
  private val lineFields = """(?:(?:set[-_]?)?cookie|passphrase|private[-_]?key)"""
  private val fieldOrHeader = """(?:$names|authorization|$lineFields)"""
  private const val Separator = """["']?\s*[:=]\s*"""
  private const val Scheme = """(?:bearer|basic|token)"""
  private const val TokenChars = """[A-Za-z0-9._~+/=-]"""
  private const val Word = """[^\s"';,}\]]"""

  private fun quotedPattern(minLength: Int) =
    """(["'])(?:\\.|(?!\2)[^\\]){$minLength,}+(\2?)"""

  private fun authorizationPattern(bearerLength: Int) =
    Regex("""(?iu)($boundary(?:authorization$Separator$Scheme\s+|bearer\s+(?=$TokenChars{$bearerLength})|basic\s+(?=$TokenChars{8})))$TokenChars+""")

  private fun namedPattern(wordLength: Int) =
    Regex("""(?iu)($boundary["']?$names$Separator)(?:${quotedPattern(wordLength)}|$Word{$wordLength,})""")

  private val namedInLog = namedPattern(1)
  private val namedInProse = namedPattern(8)
  private val authorizationInLog = authorizationPattern(1)
  private val authorizationInProse = authorizationPattern(12)
  private val header = Regex(
    """(?iu)($boundary["']?(?:authorization$Separator(?!\s*$Scheme\s)|$lineFields$Separator))(?:${quotedPattern(0)}|[^\r\n}\]]+)""",
  )
  private val waiting = Regex(
    """(?iu)$boundary(?:$fieldOrHeader["']?(?:\s*[:=]\s*(?:"(?:\\.|[^"\\])*|'(?:\\.|[^'\\])*)?|\s*)|""" +
      """(?:authorization$Separator)?$Scheme\s+|$lineFields$Separator[^\r\n}\]]*|""" +
      """authorization$Separator(?!\s*$Scheme\s)[^\r\n}\]]*)\z""",
  )
  private val marker = Regex("""(?iu)$boundary(?:$fieldOrHeader(?![\p{L}\p{N}_-])|(?:bearer|basic)\s+)""")

  /** Vero se compare un campo o una intestazione con un valore sensibile. */
  fun contains(text: String): Boolean =
    authorizationInProse.containsMatchIn(text) || namedInProse.containsMatchIn(text) || header.containsMatchIn(text)

  /** Oscura i valori. Il registro pu? mantenere le etichette per indicare che tipo di valore è stato tolto. */
  fun scrub(text: String, replacement: String, keepLabels: Boolean = false, authReplacement: String = replacement): String {
    // Prima le intestazioni: separare il cookie ?session=?? lascerebbe gli altri cookie leggibili.
    val headersHidden = header.replace(text) { m ->
      if (keepLabels) m.groupValues[1] + m.groupValues[2] + replacement + m.groupValues[3] else replacement
    }
    val named = if (keepLabels) namedInLog else namedInProse
    val authorization = if (keepLabels) authorizationInLog else authorizationInProse
    val fieldsHidden = named.replace(headersHidden) { m ->
      if (keepLabels) m.groupValues[1] + m.groupValues[2] + replacement + m.groupValues[3] else replacement
    }
    return authorization.replace(fieldsHidden) { m -> if (keepLabels) m.groupValues[1] + authReplacement else replacement }
  }

  /** Inizio di un campo che può continuare nel prossimo pezzo di testo. */
  fun waitingStart(text: CharSequence): Int = waiting.find(text)?.range?.first ?: -1

  /** Inizio di un possibile campo, anche quando il valore è stato tagliato. */
  fun firstMarker(text: CharSequence): Int = marker.find(text)?.range?.first ?: -1
}
