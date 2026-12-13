package dev.antigravity.fluidengine.ai.local

/**
 * Una finestra di un audio lungo: i campioni da [startSample] (compreso) a [endSample] (escluso). [hardCut] vero se non
 * c'era una pausa e la finestra e' stata tagliata alla lunghezza massima.
 */
class LocalSpeechWindow(val startSample: Int, val endSample: Int, val hardCut: Boolean = false) {
  val startMillis: Long get() = startSample * 1000L / LocalSpeechModel.SampleRate
  val endMillis: Long get() = endSample * 1000L / LocalSpeechModel.SampleRate
  val durationMillis: Long get() = endMillis - startMillis

  override fun equals(other: Any?): Boolean =
    other is LocalSpeechWindow && other.startSample == startSample && other.endSample == endSample && other.hardCut == hardCut
  override fun hashCode(): Int = (startSample * 31 + endSample) * 31 + hardCut.hashCode()
  override fun toString(): String = "LocalSpeechWindow($startMillis–$endMillis ms${if (hardCut) ", taglio netto" else ""})"
}

/**
 * **Il taglio di un audio lungo nelle pause** (P-36 § 3, P-38 § 4): finestre **al piu' di [maxWindowMillis]** (30 s, sotto
 * i 35 s del nano), tagliate a meta' di una pausa. Fra le pause che cadono fra [minWindowMillis] e [maxWindowMillis] dalla
 * fine della finestra di prima sceglie la piu' lunga (a parita', la piu' tarda); senza pause taglia netto alla lunghezza
 * massima ([LocalSpeechWindow.hardCut]).
 *
 * Il silenzio in testa a ogni finestra lo toglie poi [LocalSpeechModel]; i tempi di una finestra si spostano di
 * [LocalSpeechWindow.startMillis].
 *
 * @param minPauseMillis una pausa e' almeno questo silenzio (200 ms).
 */
class LocalSpeechCutter(
  val maxWindowMillis: Long = 30_000L,
  val minWindowMillis: Long = 10_000L,
  val minPauseMillis: Long = 200L,
  private val options: LocalSpeechOptions = LocalSpeechOptions(),
) {
  init {
    require(maxWindowMillis in 1_000L..35_000L) { "Finestra massima fuori misura: $maxWindowMillis" }
    require(minWindowMillis in 0L until maxWindowMillis) { "Finestra minima fuori misura: $minWindowMillis" }
  }

  /** Le finestre di [pcm] (16 kHz, mono), in ordine, una dopo l'altra, senza buchi e senza sovrapposizioni. */
  fun cut(pcm: FloatArray): List<LocalSpeechWindow> {
    if (pcm.isEmpty()) return emptyList()
    val levels = LocalAudio.levels(pcm)
    val threshold = LocalAudio.silenceThreshold(levels, options.silenceFloor, options.silenceRatio)
    // Le pause: tratti di fotogrammi sotto la soglia, almeno minPause.
    val pauses = ArrayList<IntRange>()
    var f = 0
    while (f < levels.size) {
      if (levels[f] < threshold) {
        val start = f
        while (f < levels.size && levels[f] < threshold) f++
        if ((f - start) * 10L >= minPauseMillis) pauses += start until f
      } else {
        f++
      }
    }
    val maxFrames = (maxWindowMillis / 10L).toInt()
    val minFrames = (minWindowMillis / 10L).toInt()
    val out = ArrayList<LocalSpeechWindow>()
    var startFrame = 0
    while (startFrame < levels.size) {
      if (levels.size - startFrame <= maxFrames) {
        out += LocalSpeechWindow(startFrame * LocalAudio.FrameSamples, pcm.size)
        break
      }
      val from = startFrame + minFrames
      val to = startFrame + maxFrames
      val candidate = pauses
        .filter { pause -> (pause.first + pause.last + 1) / 2 in from..to }
        .maxWithOrNull(compareBy<IntRange>({ it.last - it.first }, { it.first }))
      val (endFrame, hard) = if (candidate != null) (candidate.first + candidate.last + 1) / 2 to false else to to true
      out += LocalSpeechWindow(startFrame * LocalAudio.FrameSamples, minOf(pcm.size, endFrame * LocalAudio.FrameSamples), hard)
      startFrame = endFrame
    }
    return out
  }
}
