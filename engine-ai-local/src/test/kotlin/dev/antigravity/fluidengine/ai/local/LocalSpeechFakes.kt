package dev.antigravity.fluidengine.ai.local

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Il corredo delle prove di P-38b: un audio sintetico dove ogni «parola» e' un tono a una frequenza sua, un tokenizer dei
 * tempi sintetico e un motore finto che «riconosce» i toni. Solo dati sintetici: nessun modello vero, nessuna voce.
 */
internal object Synth {
  const val Rate = LocalSpeechModel.SampleRate

  /** Le parole che il motore finto conosce, per frequenza: la parola i e' un tono a 300 + 150·i Hz. */
  val Words = listOf("ciao", "mondo", "sono", "qui", "ehm", "no", "domani", "casa")

  /** La parola che fa girare a vuoto il motore finto (il caso n046: «no» ripetuto). */
  const val Loop = "no"

  fun freq(word: String): Double = 300.0 + 150.0 * Words.indexOf(word).also { require(it >= 0) { word } }

  /** Una parola nella clip: il testo, l'inizio e la fine veri in millisecondi. */
  data class Placed(val word: String, val startMillis: Long, val endMillis: Long)

  /**
   * Una clip di [totalMillis] ms con le parole [words] ai loro tempi, su un fondo di rumore di ampiezza [noise] (0: zeri
   * digitali).
   */
  fun clip(totalMillis: Long, words: List<Placed>, noise: Float = 0f, seed: Int = 7): FloatArray {
    val pcm = FloatArray((totalMillis * Rate / 1000).toInt())
    if (noise > 0f) {
      val random = Random(seed)
      for (i in pcm.indices) pcm[i] = (random.nextFloat() * 2f - 1f) * noise
    }
    for (placed in words) {
      val from = (placed.startMillis * Rate / 1000).toInt()
      val to = minOf(pcm.size, (placed.endMillis * Rate / 1000).toInt())
      val f = freq(placed.word)
      for (i in from until to) pcm[i] += (0.3 * sin(2 * PI * f * (i - from) / Rate)).toFloat()
    }
    return pcm
  }

  /** Parole una dopo l'altra da [startMillis]: [wordMillis] ciascuna, [gapMillis] di silenzio fra due. */
  fun sentence(words: List<String>, startMillis: Long, wordMillis: Long = 400L, gapMillis: Long = 200L): List<Placed> =
    words.mapIndexed { i, word ->
      val start = startMillis + i * (wordMillis + gapMillis)
      Placed(word, start, start + wordMillis)
    }

  /** Il tokenizer dei tempi sintetico, nel formato di Hugging Face: BPE con `Metaspace`, il vuoto CTC all'id 0. */
  val alignmentJson: String by lazy {
    val letters = Words.joinToString("").toSet().sorted()
    val vocab = LinkedHashMap<String, Int>()
    vocab["<blank>"] = 0
    vocab["<unk>"] = 1
    vocab["▁"] = 2
    letters.forEach { vocab[it.toString()] = vocab.size }
    vocab["▁c"] = vocab.size
    vocab["qu"] = vocab.size
    vocab["▁qu"] = vocab.size
    val vocabJson = vocab.entries.joinToString(",") { "\"${it.key}\":${it.value}" }
    """
    {"version":"1.0","added_tokens":[{"id":0,"content":"<blank>","special":true},{"id":1,"content":"<unk>","special":true}],
     "pre_tokenizer":{"type":"Metaspace","replacement":"▁","prepend_scheme":"always"},
     "model":{"type":"BPE","unk_token":"<unk>","vocab":{$vocabJson},"merges":["▁ c","q u","▁ qu"]}}
    """.trimIndent()
  }

  val alignment: LocalTokenizer by lazy { LocalTokenizer.fromJson(alignmentJson) }
}

/**
 * Il motore finto: trova i toni nell'audio (livello e passaggi per lo zero), li scrive come parole e da' le uscite di una
 * testa CTC da 40 ms con i gettoni del tokenizer dei tempi sopra ogni tono. Imita due difetti veri del nano:
 * - **il silenzio in testa** (avvertenza di Notes): con piu' di un secondo di silenzio prima della prima parola, la testa
 *   mette la prima parola all'inizio della finestra, dentro il silenzio;
 * - **il giro a vuoto** (n046): la parola [Synth.Loop] da sola fa ripetere «no» fino al tetto dei gettoni.
 */
internal class FakeSpeechEngine(
  /** Il costo finto di una finestra: millisecondi di calcolo per millisecondo d'audio, sommati a [clock]. */
  private val rtf: Double = 0.1,
  private val clock: LongArray = LongArray(1),
) : LocalSpeechEngine {
  var loads = 0
  var closes = 0
  var lastOptions: LocalSpeechOptions? = null
  var lastMode: LocalSpeechMode? = null
  var lastLanguage: String? = null
  var lastMaxTokens = 0
  var lastSamples = 0

  override fun load(model: LocalInstalledModel, options: LocalSpeechOptions) {
    check(model.fileFor(LocalModelFile.Encoder)!!.isFile) { "l'encoder non c'e'" }
    loads++
    lastOptions = options
  }

  override fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int): LocalEngineOutput {
    lastMode = mode
    lastLanguage = language
    lastMaxTokens = maxTokens
    lastSamples = pcm.size
    clock[0] += (pcm.size * 1000L / Synth.Rate * rtf).roundToInt()
    val bursts = bursts(pcm)
    val words = bursts.map { it.second }
    if (words == listOf(Synth.Loop)) {
      return LocalEngineOutput(List(maxTokens) { "no" }.joinToString(" "), maxTokens, truncated = true, timing = null)
    }
    val kept = bursts.filter { mode != LocalSpeechMode.Clean || it.second != "ehm" }
    val frameSamples = Synth.Rate * FrameMillis / 1000
    val frames = (pcm.size + frameSamples - 1) / frameSamples
    val vocab = Synth.alignment.size
    val logProbs = FloatArray(frames * vocab) { -12f }
    for (f in 0 until frames) logProbs[f * vocab] = 0f
    for ((index, burst) in kept.withIndex()) {
      var range = burst.first
      // Il difetto del silenzio in testa: la prima parola finisce all'inizio della finestra.
      if (index == 0 && range.first * 10L > 1_000L) range = 0 until (range.last - range.first + 1)
      val ids = Synth.alignment.encodeWord(burst.second)
      val first = range.first * 10 / FrameMillis
      val last = minOf(frames - 1, (range.last * 10 + 9) / FrameMillis)
      val span = last - first + 1
      for (k in 0 until span) {
        val f = first + k
        val token = ids[k * ids.size / span]
        logProbs[f * vocab] = -12f
        logProbs[f * vocab + token] = 0f
      }
    }
    val text = kept.joinToString(" ") { it.second }
    return LocalEngineOutput(text, kept.size + 1, timing = LocalCtcFrames(frames, vocab, logProbs, FrameMillis, blank = 0))
  }

  override fun close() {
    closes++
  }

  /** I toni: i fotogrammi da 10 ms sopra il livello della voce, e la parola dalla frequenza. */
  private fun bursts(pcm: FloatArray): List<Pair<IntRange, String>> {
    val levels = LocalAudio.levels(pcm)
    val out = ArrayList<Pair<IntRange, String>>()
    var f = 0
    while (f < levels.size) {
      if (levels[f] < 0.1f) {
        f++
        continue
      }
      val start = f
      while (f < levels.size && levels[f] >= 0.1f) f++
      if (f - start < 5) continue
      val from = start * LocalAudio.FrameSamples
      val to = minOf(pcm.size, f * LocalAudio.FrameSamples)
      var crossings = 0
      for (i in from + 1 until to) if ((pcm[i - 1] < 0f) != (pcm[i] < 0f)) crossings++
      val hz = crossings / 2.0 / ((to - from).toDouble() / Synth.Rate)
      val index = ((hz - 300.0) / 150.0).roundToInt().coerceIn(0, Synth.Words.lastIndex)
      if (abs(Synth.freq(Synth.Words[index]) - hz) < 60.0) out += (start until f) to Synth.Words[index]
    }
    return out
  }

  companion object {
    const val FrameMillis = 40
  }
}
