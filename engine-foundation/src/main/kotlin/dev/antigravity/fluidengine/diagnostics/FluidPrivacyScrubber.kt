package dev.antigravity.fluidengine.diagnostics

import dev.antigravity.fluidengine.foundation.FluidCredentialFields

// F8.69 (K-07.11) · Il filtro dei dati personali sta in engine-foundation, nello stesso pacchetto di prima
// (`dev.antigravity.fluidengine.diagnostics`): il nome per intero non cambia, quindi chi lo importava continua a compilare,
// e «Segnala un problema» (engine-feedback) lo ha anche in un'app senza engine-diagnostics, che manda dati in rete.
// Il registro circolare (`FluidLog`) e tutto il resto della diagnostica restano in engine-diagnostics.

/**
 * Il filtro dei dati personali (F8.24): toglie da un testo quello che non deve uscire dal telefono, e lascia il resto
 * leggibile. Mette al posto di ogni dato un segno fra «»: «[email]», «[telefono]», «[chiave]»…
 *
 * Cosa trova: indirizzi mail, numeri di telefono, IBAN, numeri di carta (col controllo di Luhn), codici fiscali,
 * indirizzi IP, chiavi e token (JWT, `Bearer …`, credenziali nei campi di un JSON come `"password"`, lunghe stringhe
 * casuali), codici di recupero Pampa, identificativi (UUID), il percorso e i parametri di un indirizzo web (resta
 * solo il dominio), i file e gli Uri `content://`.
 *
 * Cosa non può trovare: un voto, un nome, il testo di una nota. Quelli non si scrivono nel registro (la regola per chi
 * scrive, in `FluidLog` di engine-diagnostics); e la segnalazione fa vedere tutto prima di mandarlo.
 */
object FluidPrivacyScrubber {
  private val rules: List<Pair<Regex, (MatchResult) -> String>> = listOf(
    Regex("""(?i)\b(?:content|file)://\S+""") to { _ -> "«[file]»" },
    // R3 · Anche con un IPv6 fra parentesi quadre al posto del dominio (`http://[2001:db8::1]:8080/…`): prima la
    // regola non lo riconosceva, e restavano l'indirizzo, il percorso e i parametri.
    Regex("""(?i)\b(https?)://(\[[0-9A-Za-z:.%_-]+\]|[A-Za-z0-9.-]+)(?::\d+)?([/?#]\S*)?""") to { m ->
      val tail = m.groupValues[3]
      val host = m.groupValues[2].let { if (it.startsWith("[")) "«[ip]»" else it }
      "${m.groupValues[1].lowercase()}://$host" + if (tail.length > 1) "/«…»" else ""
    },
    Regex("""(?i)(?:/storage/|/sdcard/|/data/user/|/data/data/)\S+""") to { _ -> "«[file]»" },
    Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""") to { _ -> "«[email]»" },
    Regex("""\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""") to { _ -> "«[chiave]»" },
    Regex("""(?i)\bbearer\s+[A-Za-z0-9._~+/=-]+""") to { _ -> "Bearer «[chiave]»" },
    Regex(
      """(?i)(["']?\b(?:password|passwd|pwd|pass|token|secret|segreto|pin|otp|codice)["']?\s*[:=]\s*)""" +
        """(?:(["'])(?:\\.|(?!\2)[^\\])*+(\2?)|\S+)""",
    ) to { m ->
      val (prefix, openingQuote, closingQuote) = m.destructured
      "$prefix$openingQuote«[nascosto]»$closingQuote"
    },
    // Account Pampa: la stessa forma a gruppi di RECOVERY_CODE_SHAPE, compreso l'ultimo trattino facoltativo.
    Regex("""\b[A-Za-z2-7]{5}(?:-[A-Za-z2-7]{5}){4}-?[A-Za-z2-7]\b""") to { _ -> "«[codice di recupero]»" },
    Regex("""(?i)\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b""") to { _ -> "«[id]»" },
    // Prima la forma compatta, così la parola che segue un IBAN senza spazi resta leggibile.
    Regex("""(?i)\b[A-Z]{2}\d{2}(?:[A-Z0-9]{8,32}|(?:\s?[A-Z0-9]{4}){2,7}(?:\s?[A-Z0-9]{1,4})?)\b""") to { _ -> "«[iban]»" },
    Regex("""(?i)\b[A-Z]{6}\d{2}[ABCDEHLMPRST]\d{2}[A-Z]\d{3}[A-Z]\b""") to { _ -> "«[codice fiscale]»" },
    Regex("""(?<![\d.])(?:\d[ -]?){12,18}\d(?![\d.])""") to { m ->
      if (luhn(m.value.filter(Char::isDigit))) "«[carta]»" else m.value
    },
    // R3 · L'IPv6 in forma compressa (`2001:db8::1`, `::1`, `fe80::1%wlan0`, `::ffff:192.0.2.10`): un `::` con almeno un
    // gruppo, la zona e un IPv4 in coda facoltativi. Prima dell'IPv4, che altrimenti ne toglierebbe solo la coda. Mai
    // dentro una parola (`Note::class`) e mai un `::` da solo.
    Regex(
      """(?i)(?<![0-9a-z_:])(?:(?:[0-9a-f]{1,4}:){1,7}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})?|::[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,6})""" +
        """(?::(?:\d{1,3}\.){3}\d{1,3})?(?:%[0-9a-z._-]+)?(?![0-9a-z_]|\.\d)""",
    ) to { _ -> "«[ip]»" },
    Regex("""\b(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)\b""") to { _ -> "«[ip]»" },
    Regex("""(?i)\b(?:[0-9a-f]{1,4}:){4,7}[0-9a-f]{1,4}\b""") to { _ -> "«[ip]»" },
    Regex("""(?<![\w.])(?:\+|00)?\d(?:[\s./-]?\d){8,14}(?![\w.])""") to { _ -> "«[telefono]»" },
    Regex("""\b(?=[A-Za-z0-9_-]*\d)(?=[A-Za-z0-9_-]*[A-Za-z])[A-Za-z0-9_-]{32,}\b""") to { _ -> "«[chiave]»" },
    Regex("""(?i)\b[0-9a-f]{24,}\b""") to { _ -> "«[chiave]»" },
  )

  // F8.94 · Una data (con l'ora) non è un numero di telefono: «2026-12-03 12:00:01», in cima a ogni riga di un registro,
  // usciva «[telefono]:00:01». Le date (2026-12-03, 3/12/2026, con o senza ora) si mettono da parte prima delle regole e si
  // rimettono dopo. Una regola che inghiotte il pezzo dove sta una data (un indirizzo web, il valore di una credenziale) la
  // toglie con lui; una data attaccata a una parola, o che potrebbe essere l'inizio di una mail, resta alle regole.
  private val dates = Regex(
    """(?<![\w.-])(?:(?:19|20)\d\d-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\d|3[01])""" +
      """|(?:0?[1-9]|[12]\d|3[01])([/.-])(?:0?[1-9]|1[0-2])\1(?:19|20)\d\d)""" +
      """(?:(?:,? |T)(?:[01]?\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:[.,]\d{1,9})?)?(?:Z|[+-](?:[01]\d|2[0-3]):?[0-5]\d)?)?""" +
      """(?![\w@%+-])""",
  )

  // Il segnaposto di una data: due caratteri dell'area privata attorno a un terzo che dice quale.
  private const val DateMark = '\uE000'
  private const val FirstDate = 0xE100
  private const val MaxDates = 0xF8FF - FirstDate
  private val datePlace = Regex("$DateMark(.)$DateMark")

  /** [text] coi dati personali tolti. */
  fun scrub(text: String): String {
    var out = FluidCredentialFields.scrub(text, "«[nascosto]»", keepLabels = true, authReplacement = "«[chiave]»")
    val kept = ArrayList<String>()
    if (DateMark !in out) {
      out = dates.replace(out) { m ->
        if (kept.size >= MaxDates) return@replace m.value
        kept += m.value
        "$DateMark${(FirstDate + kept.size - 1).toChar()}$DateMark"
      }
    }
    for ((regex, replace) in rules) out = regex.replace(out, replace)
    if (kept.isNotEmpty()) out = datePlace.replace(out) { m -> kept.getOrNull(m.groupValues[1][0].code - FirstDate) ?: m.value }
    return out
  }

  /** Vero se [digits] passa il controllo di Luhn (i numeri delle carte). */
  internal fun luhn(digits: String): Boolean {
    if (digits.length !in 13..19) return false
    var sum = 0
    var double = false
    for (i in digits.indices.reversed()) {
      var d = digits[i] - '0'
      if (double) {
        d *= 2
        if (d > 9) d -= 9
      }
      sum += d
      double = !double
    }
    return sum % 10 == 0
  }
}
