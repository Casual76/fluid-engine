package dev.antigravity.fluidengine.ai.local

import kotlin.math.roundToLong

/**
 * La velocita' misurata su questo telefono: il **fattore di tempo reale** ([rtf]: secondi di calcolo per secondo di audio;
 * 0,12 vuol dire otto volte piu' svelto del parlato) e i cancelli che ne vengono (P-38 § 4, P-39, V2-14):
 *
 * - [dictationReady]: ≤ 0,2, la dettatura a pezzi (l'ultimo pezzo entro 1–2 s dallo stop);
 * - [longJobsReady]: ≤ 0,5, i lavori lunghi di Notes;
 * - [targetChunkMillis]: la lunghezza dei pezzi della dettatura, `1,5 s ÷ rtf` fra 6 e 30 s (P-39).
 *
 * @property rtf la mediana delle finestre misurate; [worstRtf] la peggiore.
 */
class LocalSpeechSpeed(val rtf: Double, val worstRtf: Double, val audioMillis: Long, val computeMillis: Long) {
  val dictationReady: Boolean get() = rtf <= DictationMaxRtf
  val longJobsReady: Boolean get() = rtf <= LongJobMaxRtf

  val targetChunkMillis: Long
    get() = if (rtf <= 0.0) MaxChunkMillis else (1_500.0 / rtf).roundToLong().coerceIn(MinChunkMillis, MaxChunkMillis)

  /** Vero se la strada [route] passa il cancello della velocita'. */
  fun allows(route: LocalSpeechRoute): Boolean = if (route == LocalSpeechRoute.Dictation) dictationReady else longJobsReady

  override fun toString(): String = "LocalSpeechSpeed(rtf=$rtf, worst=$worstRtf, audio=$audioMillis ms)"

  companion object {
    /** Il cancello della dettatura (P-39). */
    const val DictationMaxRtf: Double = 0.2

    /** Il cancello dei lavori lunghi (P-36b). */
    const val LongJobMaxRtf: Double = 0.5

    const val MinChunkMillis: Long = 6_000L
    const val MaxChunkMillis: Long = 30_000L
  }
}

/**
 * **La misura breve dopo l'installazione** (P-38 § 4): trascrive qualche finestra vera (PampAI porta una clip italiana di
 * circa 30 s) e misura il fattore di tempo reale su questo telefono. Prima una finestra a vuoto ([warmUp]), che non conta:
 * il primo giro paga il caricamento delle pagine del modello.
 *
 * @param clock un orologio monotono in millisecondi (le prove ne mettono uno finto).
 */
class LocalSpeechBenchmark(
  private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
  private val warmUp: Int = 1,
) {
  /** Misura [model] (gia' caricato) sulle finestre [clips] (16 kHz, mono, ciascuna ≤ della finestra del modello). */
  fun measure(model: LocalSpeechModel, clips: List<FloatArray>, language: String? = null): LocalSpeechSpeed {
    require(clips.isNotEmpty()) { "Servono finestre da misurare" }
    repeat(warmUp) { model.transcribe(clips.first(), language, timestamps = false) }
    var audio = 0L
    var compute = 0L
    val factors = clips.map { clip ->
      val start = clock()
      model.transcribe(clip, language)
      val spent = clock() - start
      val millis = clip.size * 1000L / LocalSpeechModel.SampleRate
      audio += millis
      compute += spent
      spent.toDouble() / millis.coerceAtLeast(1L)
    }.sorted()
    val median = if (factors.size % 2 == 1) factors[factors.size / 2] else (factors[factors.size / 2 - 1] + factors[factors.size / 2]) / 2
    return LocalSpeechSpeed(median, factors.last(), audio, compute)
  }
}
