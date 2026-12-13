package dev.antigravity.fluidengine.ai.local

/**
 * Le uscite di una testa CTC del modello per una finestra: [frames] fotogrammi da [frameMillis] ms, ognuno con i
 * logaritmi delle probabilita' degli [vocab] gettoni del tokenizer dei tempi ([logProbs], fotogramma per fotogramma), e
 * l'id del gettone «vuoto» ([blank]).
 */
class LocalCtcFrames(
  val frames: Int,
  val vocab: Int,
  val logProbs: FloatArray,
  val frameMillis: Int,
  val blank: Int,
) {
  init {
    require(frames >= 0 && vocab > 0 && logProbs.size == frames * vocab) { "Uscite CTC di misura sbagliata" }
    require(blank in 0 until vocab) { "Gettone vuoto fuori dal vocabolario: $blank" }
    require(frameMillis > 0) { "Fotogrammi di durata nulla" }
  }

  fun at(frame: Int, token: Int): Float = logProbs[frame * vocab + token]
}

/**
 * **L'allineamento CTC forzato** (come `torchaudio.functional.forced_align`): data la sequenza di gettoni del testo
 * gia' scritto, trova il cammino piu' probabile nelle uscite della testa CTC e quindi in quali fotogrammi sta ogni
 * gettone. Da li' l'inizio e la fine di ogni parola, sulla griglia dei fotogrammi.
 */
object LocalCtcAligner {
  /**
   * Il fotogramma di ogni gettone di [tokens] (inizio e fine, compresi), o null se il cammino non esiste (piu' gettoni
   * che fotogrammi, o un gettone fuori dal vocabolario).
   */
  fun align(frames: LocalCtcFrames, tokens: IntArray): List<IntRange>? {
    if (tokens.isEmpty()) return emptyList()
    if (tokens.any { it !in 0 until frames.vocab || it == frames.blank }) return null
    val t = frames.frames
    // La sequenza estesa: vuoto, g1, vuoto, g2, …, vuoto.
    val s = tokens.size * 2 + 1
    val label = IntArray(s) { if (it % 2 == 0) frames.blank else tokens[it / 2] }
    // Servono almeno tanti fotogrammi quanti gettoni, piu' uno per ogni ripetizione (un vuoto in mezzo).
    var needed = tokens.size
    for (i in 1 until tokens.size) if (tokens[i] == tokens[i - 1]) needed++
    if (t < needed) return null
    val negInf = Float.NEGATIVE_INFINITY
    var previous = FloatArray(s) { negInf }
    val back = Array(t) { ByteArray(s) }
    previous[0] = frames.at(0, label[0])
    if (s > 1) previous[1] = frames.at(0, label[1])
    for (f in 1 until t) {
      val current = FloatArray(s) { negInf }
      for (j in 0 until s) {
        var best = previous[j]
        var step: Byte = 0
        if (j >= 1 && previous[j - 1] > best) {
          best = previous[j - 1]
          step = 1
        }
        if (j >= 2 && label[j] != frames.blank && label[j] != label[j - 2] && previous[j - 2] > best) {
          best = previous[j - 2]
          step = 2
        }
        if (best == negInf) continue
        current[j] = best + frames.at(f, label[j])
        back[f][j] = step
      }
      previous = current
    }
    var j = if (s > 1 && previous[s - 2] > previous[s - 1]) s - 2 else s - 1
    if (previous[j] == negInf) return null
    val state = IntArray(t)
    for (f in t - 1 downTo 0) {
      state[f] = j
      if (f > 0) j -= back[f][j]
    }
    val spans = arrayOfNulls<IntRange>(tokens.size)
    for (f in 0 until t) {
      val st = state[f]
      if (st % 2 == 1) {
        val token = st / 2
        val span = spans[token]
        spans[token] = if (span == null) f..f else span.first..f
      }
    }
    return spans.map { it ?: return null }
  }

  /**
   * Le parole [words] con i loro tempi in millisecondi (dall'inizio della finestra): ogni parola va dal primo fotogramma
   * del suo primo gettone alla fine dell'ultimo. [tokenizer] da' i gettoni di ogni parola nel tokenizer dei tempi. Null se
   * l'allineamento non riesce: allora niente tempi per parola, mai tempi inventati.
   */
  fun words(frames: LocalCtcFrames, words: List<String>, tokenizer: LocalTokenizer): List<LocalWord>? {
    val perWord = words.map { tokenizer.encodeWord(normalize(it)) }
    val all = perWord.flatMap { it.asList() }.toIntArray()
    val spans = align(frames, all) ?: return null
    val out = ArrayList<LocalWord>(words.size)
    var next = 0
    var lastEnd = 0L
    for ((index, ids) in perWord.withIndex()) {
      if (ids.isEmpty()) {
        // Una parola senza gettoni (solo punteggiatura): prende il posto dove sta, senza durata.
        out += LocalWord(words[index], lastEnd, lastEnd)
        continue
      }
      val first = spans[next]
      val last = spans[next + ids.size - 1]
      next += ids.size
      val start = first.first.toLong() * frames.frameMillis
      val end = (last.last + 1).toLong() * frames.frameMillis
      out += LocalWord(words[index], start, end)
      lastEnd = end
    }
    return out
  }

  /** La parola come la scrive il tokenizer dei tempi: minuscola, senza la punteggiatura attaccata. */
  internal fun normalize(word: String): String = word.lowercase().filter { it.isLetterOrDigit() || it == '\'' }
}
