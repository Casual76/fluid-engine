package dev.antigravity.fluidengine.ai.orchestrator

import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep

/**
 * R39 · P-94 · La sequenza del ragionamento di una domanda, mentre cresce: i pensieri del modello (`ChatDelta.Thinking`)
 * divisi in passi e gli strumenti, nell'ordine.
 *
 * - I pensieri di un **giro** (una chiamata al modello) si accumulano in un testo solo e si dividono da capo a ogni lettura
 *   ([AiStatusPhrases.thoughtSteps]: per titolo in grassetto e per paragrafo), cosi' un titolo spezzato fra due pezzi dello
 *   stream diventa il suo titolo appena si chiude. Un giro nuovo ([breakRound]: uno strumento in mezzo, una riprova, un
 *   altro servizio) chiude i passi di prima e non li tocca piu'.
 * - Ogni strumento e' un passo ([tools]), con l'app di [toolApp] se l'app la sa.
 * - I pensieri di un giro si tengono al piu' per [MaxRoundChars] caratteri (oltre non si mostrano), e la sequenza al piu'
 *   [AiStatusStep.MaxSteps] passi (i piu' vecchi lasciano il posto, come in `AiStatusStep.append`).
 *
 * Solo in memoria e solo per la domanda: non scrive niente, non registra niente (SEC-35). Non e' thread-safe: la usa il
 * filo della domanda.
 */
internal class ReasoningTrail(
  private val language: String,
  seed: Int,
  private val toolApp: (String) -> AiStatusToolApp? = { null },
) {
  private val closed = ArrayList<AiStatusStep>()
  private val round = StringBuilder()
  private var roundSteps: List<AiStatusStep> = emptyList()
  private var stale = false

  /** La frase fissa del prossimo passo di pensiero: ogni passo la sua, nel giro di [AiStatusPhrases.nextThinking]. */
  private var phrase = AiStatusPhrases.firstThinking(seed)

  /** Un pezzo di pensiero del giro di adesso. */
  fun think(fragment: String) {
    if (fragment.isEmpty() || round.length >= MaxRoundChars) return
    stale = true
    round.append(fragment, 0, minOf(fragment.length, MaxRoundChars - round.length))
  }

  /** Chiude il giro di adesso: i suoi passi restano com'erano, e i pensieri dopo cominciano un passo nuovo. */
  fun breakRound() {
    if (round.isEmpty()) return
    // Il giro e' finito: anche un titolo rimasto aperto in fondo si mostra (come testo), non aspetta piu' di chiudersi.
    round.append("\n\n")
    val steps = parse()
    closed += steps
    repeat(steps.size) { phrase = AiStatusPhrases.nextThinking(phrase) }
    round.setLength(0)
    roundSteps = emptyList()
    stale = false
    trim()
  }

  /** Gli strumenti di un giro, uno per passo, dopo i pensieri che li hanno decisi. */
  fun tools(names: List<String>) {
    breakRound()
    names.forEach { closed += toolStatusStep(it, language, toolApp) }
    trim()
  }

  /** La sequenza intera a domanda finita: chiude il giro di adesso. */
  fun close(): List<AiStatusStep> {
    breakRound()
    return steps()
  }

  /** La sequenza fin qui. */
  fun steps(): List<AiStatusStep> {
    if (stale) {
      roundSteps = parse()
      stale = false
    }
    return if (roundSteps.isEmpty()) closed.toList() else (closed + roundSteps).takeLast(AiStatusStep.MaxSteps)
  }

  private fun parse(): List<AiStatusStep> {
    var index = phrase
    return AiStatusPhrases.thoughtSteps(round.toString()).map { thought ->
      AiStatusStep(
        AiStatusPhrases.KindThinking, AiStatusPhrases.thinking(index, language),
        icon = AiStatusPhrases.IconThinking, title = thought.title, text = thought.text,
      ).also { index = AiStatusPhrases.nextThinking(index) }
    }
  }

  private fun trim() {
    val extra = closed.size - AiStatusStep.MaxSteps
    if (extra > 0) closed.subList(0, extra).clear()
  }

  companion object {
    /** Quanto pensiero di un giro si tiene: piu' di quanto si legge, e un tetto alla memoria di una domanda. */
    const val MaxRoundChars = 60_000
  }
}
