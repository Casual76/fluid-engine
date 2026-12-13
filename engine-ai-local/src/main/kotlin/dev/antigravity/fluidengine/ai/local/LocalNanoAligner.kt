package dev.antigravity.fluidengine.ai.local

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min

/** Una parola coi tempi in secondi dall'inizio della finestra data al modello. */
internal data class LocalNanoWord(val text: String, val startS: Double, val endS: Double)

/** Le parole coi tempi, o il motivo per cui i confini sono quelli della sola CTC (o mancano). */
internal data class LocalNanoAlignment(val words: List<LocalNanoWord>, val error: String?)

/**
 * I tempi per parola del nano: CTC forzato sulla testa dei tempi (80 ms), poi la rifinitura con la testa dei confini
 * (10 ms). Portato dal nucleo di P-38a (`WordAligner.kt`, commit 87b18ea), a sua volta porta di
 * `CohereAsrV2Processor._align_row` / `_time_words` (Transformers 5.27.0) e di `forced_align` di torchaudio (stessi
 * pareggi). La parita' coi riferimenti la ricontrolla l'orchestratore sul PC.
 */
internal class LocalNanoAligner(private val tokenizer: LocalNanoAlignmentTokenizer, private val blank: Int = Blank) {

  /** Le parole del testo con le loro etichette CTC (senza il vuoto). */
  fun labels(text: String): List<Pair<String, IntArray>> = splitWords(text).map { w ->
    val ids = tokenizer.encode(casefold(nfkc(w)))
    w to ids.filter { it != blank }.toIntArray()
  }

  /**
   * @param ctcLogits [frames * classes], righe = fotogrammi da 80 ms
   * @param boundaryLogits [specFrames * 2] o null (solo CTC)
   * @param specFrames fotogrammi validi dello spettrogramma (campioni / 160)
   */
  fun align(text: String, ctcLogits: FloatArray, classes: Int, boundaryLogits: FloatArray?, specFrames: Int): LocalNanoAlignment {
    val words = labels(text)
    val labels = words.flatMap { it.second.asList() }.toIntArray()
    if (labels.isEmpty()) return LocalNanoAlignment(emptyList(), null)
    var repeats = 0
    for (i in 1 until labels.size) if (labels[i] == labels[i - 1]) repeats++
    val numFrames = (specFrames + Subsampling - 1) / Subsampling
    val split = listOf(1, 2).firstOrNull { numFrames * it >= labels.size + repeats }
      ?: return LocalNanoAlignment(emptyList(), "troppo pochi fotogrammi per ${labels.size} etichette")
    var logp = logSoftmax(ctcLogits, numFrames, classes)
    var frames = numFrames
    if (split > 1) {
      val rep = FloatArray(frames * split * classes)
      for (t in 0 until frames) for (k in 0 until split) {
        System.arraycopy(logp, t * classes, rep, (t * split + k) * classes, classes)
      }
      logp = rep
      frames *= split
    }
    val path = forcedAlign(logp, frames, classes, labels, blank)
    val step = Subsampling / split
    val spans = mergeTokens(path, blank).map { (s, e) -> s * step to e * step }
    val spanIter = spans.iterator()
    val wordSpans = ArrayList<Triple<String, Int, Int>>()
    for ((w, wl) in words) {
      if (wl.isEmpty()) continue
      var first = -1
      var last = -1
      repeat(wl.size) {
        val sp = spanIter.next()
        if (first < 0) first = sp.first
        last = sp.second
      }
      wordSpans.add(Triple(w, first, last))
    }
    val ctcTimed = wordSpans.map { (w, s, e) -> LocalNanoWord(w, s * HopS, min(e, specFrames) * HopS) }
    if (boundaryLogits == null) return LocalNanoAlignment(ctcTimed, null)
    val n = specFrames + 1
    val startScores = DoubleArray(n)
    val endScores = DoubleArray(n)
    for (t in 0 until specFrames) {
      startScores[t] = logSigmoid(boundaryLogits[2 * t]).toDouble()
      endScores[t] = logSigmoid(boundaryLogits[2 * t + 1]).toDouble()
    }
    startScores[specFrames] = startScores[specFrames - 1]
    endScores[specFrames] = endScores[specFrames - 1]
    val anchors = wordSpans.map { (_, s, e) -> s.toDouble() to e.toDouble() }
    val placed = placeWordBoundaries(startScores, endScores, anchors, Window, Penalty, MinDuration)
      ?: return LocalNanoAlignment(ctcTimed, "posizionamento dei confini impossibile: tempi della CTC")
    return LocalNanoAlignment(wordSpans.zip(placed).map { (ws, b) -> LocalNanoWord(ws.first, b.first * HopS, b.second * HopS) }, null)
  }

  companion object {
    const val Blank = 14964
    const val CtcClasses = 14965
    const val Subsampling = 8
    const val HopS = 0.01
    const val Window = 48.0
    const val Penalty = 0.05
    const val MinDuration = 6

    fun logSoftmax(x: FloatArray, frames: Int, classes: Int): FloatArray {
      val out = FloatArray(frames * classes)
      for (t in 0 until frames) {
        val o = t * classes
        var m = Float.NEGATIVE_INFINITY
        for (c in 0 until classes) if (x[o + c] > m) m = x[o + c]
        var sum = 0.0
        for (c in 0 until classes) sum += exp((x[o + c] - m).toDouble())
        val logSum = ln(sum).toFloat()
        for (c in 0 until classes) out[o + c] = (x[o + c] - m) - logSum
      }
      return out
    }

    fun logSigmoid(x: Float): Float =
      if (x >= 0) (-ln1p(exp(-x.toDouble()))).toFloat() else (x - ln1p(exp(x.toDouble()))).toFloat()

    /** Porta fedele di `forced_align_impl` (torchaudio, CPU): stesse finestre e stessi pareggi. */
    fun forcedAlign(logp: FloatArray, frames: Int, classes: Int, targets: IntArray, blank: Int): IntArray {
      val t0 = frames
      val l = targets.size
      val s = 2 * l + 1
      val neg = Float.NEGATIVE_INFINITY
      val alphas = FloatArray(2 * s) { neg }
      val back = ByteArray(t0 * s) { -1 }
      var r = 0
      for (i in 1 until l) if (targets[i] == targets[i - 1]) r++
      require(t0 >= l + r) { "troppe etichette per i fotogrammi" }
      var start = if (t0 - (l + r) > 0) 0 else 1
      var end = if (s == 1) 1 else 2
      for (i in start until end) {
        val lab = if (i % 2 == 0) blank else targets[i / 2]
        alphas[i] = logp[lab]
      }
      for (t in 1 until t0) {
        if (t0 - t <= l + r) {
          if (start % 2 == 1 && targets[start / 2] != targets[start / 2 + 1]) start += 1
          start += 1
        }
        if (t <= l + r) {
          if (end % 2 == 0 && end < 2 * l && targets[end / 2 - 1] != targets[end / 2]) end += 1
          end += 1
        }
        var startLoop = start
        val cur = (t % 2) * s
        val prev = ((t - 1) % 2) * s
        for (j in 0 until s) alphas[cur + j] = neg
        val row = t * classes
        if (start == 0) {
          alphas[cur] = alphas[prev] + logp[row + blank]
          back[s * t] = 0
          startLoop += 1
        }
        for (i in startLoop until end) {
          val x0 = alphas[prev + i]
          val x1 = alphas[prev + i - 1]
          var x2 = neg
          val lab = if (i % 2 == 0) blank else targets[i / 2]
          if (i % 2 != 0 && i != 1 && targets[i / 2] != targets[i / 2 - 1]) x2 = alphas[prev + i - 2]
          val res: Float
          if (x2 > x1 && x2 > x0) {
            res = x2; back[t * s + i] = 2
          } else if (x1 > x0 && x1 >= x2) {
            res = x1; back[t * s + i] = 1
          } else {
            res = x0; back[t * s + i] = 0
          }
          alphas[cur + i] = res + logp[row + lab]
        }
      }
      val idx1 = ((t0 - 1) % 2) * s
      var ltr = if (alphas[idx1 + s - 1] > alphas[idx1 + s - 2]) s - 1 else s - 2
      val path = IntArray(t0)
      for (t in t0 - 1 downTo 0) {
        path[t] = if (ltr % 2 == 0) blank else targets[ltr / 2]
        ltr -= back[t * s + ltr]
      }
      return path
    }

    fun mergeTokens(path: IntArray, blank: Int): List<Pair<Int, Int>> {
      val spans = ArrayList<Pair<Int, Int>>()
      var i = 0
      while (i < path.size) {
        var j = i
        while (j + 1 < path.size && path[j + 1] == path[i]) j++
        if (path[i] != blank) spans.add(i to j + 1)
        i = j + 1
      }
      return spans
    }

    /** Porta di `_place_word_boundaries` (programmazione dinamica del processore). */
    fun placeWordBoundaries(
      startScores: DoubleArray,
      endScores: DoubleArray,
      anchors: List<Pair<Double, Double>>,
      window: Double,
      penalty: Double,
      minDuration: Int,
    ): List<Pair<Int, Int>>? {
      if (anchors.isEmpty()) return emptyList()
      val numPositions = startScores.size
      val unreachable = -1e18
      var previousStart = 0
      var previousValues: DoubleArray? = null
      var previousBest = DoubleArray(0)
      var previousBestIndex = IntArray(0)
      val backStarts = IntArray(2 * anchors.size)
      val backIndex = arrayOfNulls<IntArray>(2 * anchors.size)
      for (boundary in 0 until 2 * anchors.size) {
        val anchor = if (boundary % 2 == 0) anchors[boundary / 2].first else anchors[boundary / 2].second
        val low = max(0.0, floor(anchor - window)).toInt()
        val high = min((numPositions - 1).toDouble(), ceil(anchor + window)).toInt()
        if (low > high) return null
        val count = high - low + 1
        val src = if (boundary % 2 == 0) startScores else endScores
        val scores = DoubleArray(count) { k -> src[low + k] - penalty * abs((low + k) - anchor) }
        val values: DoubleArray
        val pv = previousValues
        if (pv == null) {
          values = scores
        } else {
          val gap = if (boundary % 2 == 1) minDuration else 0
          values = DoubleArray(count)
          val idx = IntArray(count)
          for (k in 0 until count) {
            val pos = low + k
            val latestRaw = min(pos - gap, previousStart + pv.size - 1) - previousStart
            val reachable = latestRaw >= 0
            val latest = max(latestRaw, 0)
            val best = if (reachable) previousBest[latest] else unreachable
            values[k] = if (best > unreachable / 2) scores[k] + best else unreachable
            idx[k] = if (reachable) previousBestIndex[latest] else 0
          }
          backStarts[boundary] = previousStart
          backIndex[boundary] = idx
        }
        var mx = Double.NEGATIVE_INFINITY
        for (v in values) if (v > mx) mx = v
        if (mx < unreachable / 2) return null
        previousStart = low
        previousValues = values
        previousBest = DoubleArray(count)
        previousBestIndex = IntArray(count)
        var runMax = Double.NEGATIVE_INFINITY
        var runIdx = 0
        for (k in 0 until count) {
          if (values[k] > runMax) runMax = values[k]
          previousBest[k] = runMax
          // tra massimi uguali, l'ultima posizione (np.maximum.accumulate su values >= best)
          val cand = if (values[k] >= runMax) k else 0
          if (cand > runIdx) runIdx = cand
          previousBestIndex[k] = runIdx
        }
      }
      val pv = previousValues!!
      var arg = 0
      for (k in pv.indices) if (pv[k] > pv[arg]) arg = k
      var position = previousStart + arg
      val path = ArrayList<Int>()
      path.add(position)
      var windowStart = previousStart
      for (boundary in 2 * anchors.size - 1 downTo 1) {
        val st = backStarts[boundary]
        val index = backIndex[boundary]!!
        position = st + index[position - windowStart]
        windowStart = st
        path.add(position)
      }
      path.reverse()
      return List(anchors.size) { w -> path[2 * w] to path[2 * w + 1] }
    }
  }
}
