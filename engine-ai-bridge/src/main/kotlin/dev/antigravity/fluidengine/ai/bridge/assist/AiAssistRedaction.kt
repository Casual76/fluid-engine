package dev.antigravity.fluidengine.ai.bridge.assist

import dev.antigravity.fluidengine.ai.keys.AiCredentialText
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusThought

/**
 * La pulizia del testo che esce da PampAI verso l'app che chiama: cio' che somiglia a una chiave diventa
 * [Hidden]. E' difesa in profondita': il formato non ha campi per chiavi o modelli e gli errori passano come codici, ma
 * un modello o un tool potrebbero scrivere una chiave nel testo (un errore copiato, un file di configurazione letto).
 *
 * Le forme e il buffer per il testo a pezzi sono condivisi con la memoria in [AiCredentialText].
 */
object AiAssistRedaction {
  const val Hidden = "[chiave nascosta]"

  /**
   * I nomi dei fornitori e delle famiglie di modelli di PampAI, come **parole isolate** (R4: «Gemma» si', «gemmazione»
   * no; «qwen3» e «llama-3.1» si'). Non riscrivono niente: dicono solo se un testo li nomina, e chi lo manda **lo toglie
   * intero** ([thought], [reason]). Fino alla R4 qui c'era un filtro che sostituiva «[modello]» nelle righe di stato:
   * toccava anche i nomi delle persone («Scrivo a [modello] Rossi», review R4 W2 opus, difetto 4). Dalla R4 le righe
   * di stato sono frasi fisse (`AiStatusPhrases`) e il testo libero non c'e' piu'.
   */
  private val ModelNames = Regex(
    "(?i)(?<![\\p{L}\\p{N}])(?:[a-z0-9][a-z0-9_.-]*/)?" +
      "(?:llama|qwen|gemma|gemini|gpt|mistral|mixtral|magistral|deepseek|claude|kimi|whisper|nemotron|grok|glm|groq|" +
      "openrouter|openai|anthropic)(?![\\p{L}])",
  )

  /** R38 · P-35 (prova 15): chiave Brave Search (`BSA...`), nascosta ovunque esca un testo dal ponte. */
  private const val BraveMinLen = 3 + 16
  private val BraveKey = Regex("(?<![A-Za-z0-9_-])BSA[A-Za-z0-9_-]{16,}")
  private val BravePrefix = Regex("(?<![A-Za-z0-9_-])BSA[A-Za-z0-9_-]*")

  /** [text] senza niente che somigli a una chiave (incluse le chiavi Brave Search di P-35). */
  fun scrub(text: String): String = BraveKey.replace(AiCredentialText.scrub(text, Hidden), Hidden)

  /** Vero se [text] nomina un fornitore o un modello di PampAI, come parola isolata. */
  internal fun mentionsModel(text: String): Boolean = ModelNames.containsMatchIn(text)

  /**
   * Il riassunto del ragionamento come puo' uscire verso l'app (R4): il titolo e i paragrafi ([AiStatusPhrases.thought]),
   * oppure **null** se vi compare qualcosa che somiglia a una chiave (in tutto il riassunto, anche solo l'inizio di una)
   * o il nome di un modello o di un fornitore. Si toglie tutto, non si riscrive: la riga resta la frase fissa del
   * ragionamento.
   */
  internal fun thought(summary: String?): AiStatusThought? {
    if (summary.isNullOrBlank()) return null
    // Una chiave in tutto il riassunto, anche oltre il tetto: il riassunto non esce.
    if (scrub(summary) != summary) return null
    val thought = AiStatusPhrases.thought(summary) ?: return null
    val all = listOfNotNull(thought.title, thought.text).joinToString("\n")
    if (scrub(all) != all || firstMarker(all) >= 0 || mentionsModel(all)) return null
    return thought
  }

  private val AppNameChars = Regex("[\\p{L}\\p{N} .'&+-]{1,32}")

  /**
   * Il nome di un'app per «Uso Fluid Weather» (R4): l'etichetta dell'app che fornisce lo strumento, come la passa
   * l'esecutore. Esce solo se e' un nome corto (al piu' 32 caratteri, lettere, cifre, spazi e pochi segni), senza niente
   * che somigli a una chiave e senza il nome di un modello o di un fornitore; altrimenti null.
   */
  internal fun appName(name: String?): String? {
    val clean = name?.replace(Regex("[\\p{Cc}\\p{Cf}]"), " ")?.trim()?.replace(Regex("\\s+"), " ") ?: return null
    if (!AppNameChars.matches(clean)) return null
    if (scrub(clean) != clean || firstMarker(clean) >= 0 || mentionsModel(clean)) return null
    return clean
  }

  /**
   * Il motivo di un errore come puo' uscire (`not_ready`, un errore dell'esecutore): su una riga, senza chiavi, al piu'
   * `MaxReasonChars`; **null** se nomina un modello o un fornitore (si toglie intero, R4) o se non resta niente. L'app
   * mostra allora le parole dell'engine per quel codice.
   */
  internal fun reason(text: String): String? {
    val clean = scrub(text.replace('\n', ' ').trim()).take(AiAssistProtocol.MaxReasonChars)
    return clean.takeIf { it.isNotEmpty() && !mentionsModel(it) }
  }

  /** Indice del primo possibile inizio di una credenziale, anche in un'anteprima tagliata. */
  internal fun firstMarker(text: CharSequence): Int {
    val base = AiCredentialText.firstMarker(text)
    val brave = BravePrefix.find(text)?.range?.first ?: -1
    return when {
      base < 0 -> brave
      brave < 0 -> base
      else -> minOf(base, brave)
    }
  }

  /**
   * Il filtro delle credenziali per una risposta in arrivo a pezzi. Mantiene una coda dedicata per i prefissi Brave
   * (`B` / `BS` / `BSA…`) fino al primo delimitatore (o fino a [maxKeyHold]), cosi' una chiave Brave non esce mai
   * spezzata neanche su sequenze senza spazi piu' lunghe di [maxHold].
   */
  internal class Stream(maxHold: Int = 256, private val maxKeyHold: Int = 4_096) {
    private val stream = AiCredentialText.Stream(Hidden, maxHold, maxKeyHold)
    private val braveBuf = StringBuilder()
    private var swallowingBrave = false

    fun push(delta: String): String {
      appendNormalized(stream.push(delta))
      return emitBrave(complete = false, cut = false)
    }

    fun drain(complete: Boolean = true): String {
      appendNormalized(stream.drain(complete))
      return emitBrave(complete = true, cut = !complete)
    }

    val pending: Int get() = stream.pending + braveBuf.length

    private fun appendNormalized(chunk: String) {
      if (chunk.isEmpty()) return
      var i = 0
      if (swallowingBrave) {
        while (i < chunk.length && isKeyChar(chunk[i])) i++
        if (i < chunk.length) swallowingBrave = false
      }
      if (i < chunk.length) braveBuf.append(chunk, i, chunk.length)
    }

    private fun emitBrave(complete: Boolean, cut: Boolean): String {
      if (braveBuf.isEmpty()) return ""
      val s = braveBuf.toString()
      val out = StringBuilder()
      var pos = 0
      val n = s.length
      while (pos < n) {
        val m = BravePrefix.find(s, pos)
        if (m == null) {
          val tailHold = if (!complete) partialBraveTail(s, pos) else 0
          val emitEnd = n - tailHold
          if (emitEnd > pos) out.append(s, pos, emitEnd)
          braveBuf.setLength(0)
          if (tailHold > 0) braveBuf.append(s, emitEnd, n)
          return out.toString()
        }
        val start = m.range.first
        val end = m.range.last + 1
        if (start > pos) out.append(s, pos, start)
        if (end < n) {
          if (end - start >= BraveMinLen) out.append(Hidden) else out.append(s, start, end)
          pos = end
        } else {
          if (!complete) {
            if (end - start > maxKeyHold) {
              out.append(Hidden)
              swallowingBrave = true
              braveBuf.setLength(0)
            } else {
              braveBuf.setLength(0)
              braveBuf.append(s, start, end)
            }
          } else {
            if (cut || end - start >= BraveMinLen) out.append(Hidden) else out.append(s, start, end)
            braveBuf.setLength(0)
          }
          return out.toString()
        }
      }
      braveBuf.setLength(0)
      return out.toString()
    }

    private fun partialBraveTail(s: String, from: Int): Int {
      val n = s.length
      if (n - from >= 2 && s[n - 2] == 'B' && s[n - 1] == 'S' && (n - 2 == 0 || !isKeyChar(s[n - 3]))) return 2
      if (n - from >= 1 && s[n - 1] == 'B' && (n - 1 == 0 || !isKeyChar(s[n - 2]))) return 1
      return 0
    }

    private fun isKeyChar(c: Char): Boolean =
      (c in 'A'..'Z') || (c in 'a'..'z') || (c in '0'..'9') || c == '_' || c == '-'
  }
}
