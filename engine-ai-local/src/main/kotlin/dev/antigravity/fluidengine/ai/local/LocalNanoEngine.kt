package dev.antigravity.fluidengine.ai.local

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OnnxValue
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.Closeable
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.roundToLong

/**
 * L'encoder del nano su una finestra: le uscite delle due teste dei tempi e il decoder pronto a partire.
 *
 * @property ctcLogits la testa CTC, `[ctcFrames * ctcClasses]`, fotogrammi da 80 ms.
 * @property boundaryLogits la testa dei confini, `[specFrames * 2]` (10 ms), o null.
 * @property specFrames i fotogrammi validi dello spettrogramma (campioni / 160).
 */
internal class LocalNanoEncoded(
  val ctcLogits: FloatArray,
  val ctcFrames: Int,
  val ctcClasses: Int,
  val boundaryLogits: FloatArray?,
  val specFrames: Int,
  val decoder: LocalNanoDecoder,
) : Closeable {
  override fun close() = decoder.close()
}

/** Il decoder del nano un passo alla volta, con la sua cache: [step] riceve gli id nuovi e da' i logit del gettone dopo. */
internal interface LocalNanoDecoder : Closeable {
  fun step(ids: LongArray): FloatArray
}

/** Le sessioni del nano dietro un'interfaccia: ONNX Runtime sul telefono ([LocalOnnxNanoRunner]), sessioni finte nelle prove. */
internal interface LocalNanoRunner : Closeable {
  /** Lo spettrogramma e l'encoder di [audio] (16 kHz, mono). */
  fun encode(audio: FloatArray): LocalNanoEncoded
}

/**
 * **Il motore del nano** (Cohere Transcribe 2 nano, la conversione ONNX di P-38a) dietro [LocalSpeechEngine]: il nucleo
 * Kotlin della prova sul Tab S9 (app di prova, commit 87b18ea: `NanoModel`, `Transcriber`, `Tokenizers`, `WordAligner`),
 * portato qui.
 *
 * - **Le sessioni** con [LocalOnnxRuntime] (4 fili, arena spenta, lo spettrogramma con un filo, encoder e decoder caricati
 *   insieme): spettrogramma → encoder con le due teste dei tempi → decoder un passo alla volta con la cache, greedy come
 *   `generate` di Transformers con `num_beams = 1`.
 * - **Il tetto ai gettoni** per finestra: il decoder si ferma a `maxTokens` (lo calcola [LocalSpeechModel] dalla durata) e
 *   lo dice (`truncated`); n046 non va avanti per 448 gettoni.
 * - **Il tokenizer del testo** dal formato veloce del gestore ([LocalInstalledModel.tokenizer]), verificato.
 * - **I tempi per parola** con la CTC (80 ms) e la testa dei confini (10 ms), solo col tokenizer dei tempi: se manca, se le
 *   classi della testa non sono quelle del tokenizer o se una parola di prova del manifesto non torna
 *   ([LocalModelManifest.alignmentProbes]), niente tempi ([LocalTiming.Segment]) e il motivo, mai un ripiego silenzioso.
 * - **La lingua** va data: il nano la vuole nel prompt (`<|it|>`); senza, [LocalSpeechException.LanguageRequired]. La lingua
 *   rilevata il nano non la restituisce (P-36 § 2, `languageSource`).
 *
 * Il silenzio in testa, la finestra di 35 s e lo spostamento dei tempi li fa [LocalSpeechModel] attorno.
 */
class LocalNanoEngine internal constructor(
  private val runnerFactory: (LocalInstalledModel, LocalSpeechOptions) -> LocalNanoRunner,
) : LocalSpeechEngine {
  /** Il motore con ONNX Runtime per Android. */
  constructor() : this({ model, options -> LocalOnnxNanoRunner(LocalOnnxRuntime.open(model, options)) })

  private var runner: LocalNanoRunner? = null
  private var text: LocalNanoTextTokenizer? = null
  private var aligner: LocalNanoAligner? = null
  private var alignmentTokenizer: LocalNanoAlignmentTokenizer? = null

  /** Perche' non ci sono i tempi per parola, se non ci sono (dal caricamento o dalla prima finestra). */
  @Volatile
  var timingProblem: String? = null
    private set

  override val handlesWordTiming: Boolean get() = true

  override val wordTimingReady: Boolean get() = aligner != null && timingProblem == null

  override fun load(model: LocalInstalledModel, options: LocalSpeechOptions) {
    aligner = null
    alignmentTokenizer = null
    timingProblem = null
    val textSource = requireNotNull(model.tokenizer(LocalModelFile.Tokenizer)) { "Il manifesto non ha il tokenizer del testo" }
    text = LocalNanoTextTokenizer(textSource)
    val alignmentSource = runCatching { model.tokenizer(LocalModelFile.AlignmentTokenizer) }.getOrNull()
    val tokenizer = alignmentSource?.let(::LocalNanoAlignmentTokenizer)
    timingProblem = when {
      tokenizer == null -> LocalTiming.AlignmentTokenizerMissing
      model.manifest.alignmentProbes.any { (word, ids) -> tokenizer.encode(casefold(nfkc(word))) != ids } -> AlignmentTokenizerMismatch
      else -> null
    }
    if (timingProblem == null && tokenizer != null) {
      alignmentTokenizer = tokenizer
      aligner = LocalNanoAligner(tokenizer, blank = tokenizer.vocab[WordStart] ?: LocalNanoAligner.Blank)
    }
    runner = runnerFactory(model, options)
  }

  override fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int): LocalEngineOutput =
    decode(pcm, language, mode, maxTokens, timestamps = true)

  override fun decode(
    pcm: FloatArray,
    language: String?,
    mode: LocalSpeechMode,
    maxTokens: Int,
    timestamps: Boolean,
  ): LocalEngineOutput {
    val runner = runner ?: throw LocalSpeechException(LocalSpeechException.NotLoaded, "Il motore non e' caricato")
    val text = text ?: throw LocalSpeechException(LocalSpeechException.NotLoaded, "Il motore non e' caricato")
    val lang = language ?: throw LocalSpeechException(LocalSpeechException.LanguageRequired, "Il nano vuole la lingua")
    val prompt = text.prompt(lang, mode.name)
      ?: throw LocalSpeechException(LocalSpeechException.LanguageUnsupported, "Il vocabolario non ha <|$lang|> o <|${mode.name}|>")
    runner.encode(pcm).use { encoded ->
      val tokens = ArrayList<Int>()
      var ids = prompt
      var ended = false
      while (tokens.size < maxTokens) {
        val logits = encoded.decoder.step(ids)
        var best = 0
        var bestValue = Float.NEGATIVE_INFINITY
        for (j in logits.indices) {
          if (logits[j] > bestValue) {
            bestValue = logits[j]
            best = j
          }
        }
        if (best == LocalNanoTextTokenizer.Eos) {
          ended = true
          break
        }
        tokens.add(best)
        ids = longArrayOf(best.toLong())
      }
      val decoded = text.decode(tokens)
      val (words, reason) = if (timestamps) timedWords(decoded, encoded) else (null to LocalTiming.NotRequested)
      return LocalEngineOutput(
        text = decoded,
        tokens = tokens.size,
        truncated = !ended,
        words = words,
        timingReason = reason,
      )
    }
  }

  private fun timedWords(decoded: String, encoded: LocalNanoEncoded): Pair<List<LocalWord>?, String?> {
    timingProblem?.let { return null to it }
    val tokenizer = alignmentTokenizer ?: return null to LocalTiming.AlignmentTokenizerMissing
    val aligner = aligner ?: return null to LocalTiming.AlignmentTokenizerMissing
    // Le classi della testa CTC sono le posizioni del tokenizer dei tempi: se non tornano, il tokenizer non e' quello.
    if (encoded.ctcClasses != tokenizer.maxId + 1) {
      timingProblem = AlignmentTokenizerMismatch
      return null to AlignmentTokenizerMismatch
    }
    val result = aligner.align(decoded, encoded.ctcLogits, encoded.ctcClasses, encoded.boundaryLogits, encoded.specFrames)
    if (result.words.isEmpty() && result.error != null) return null to LocalTiming.AlignmentFailed
    return result.words.map { LocalWord(it.text, (it.startS * 1000).roundToLong(), (it.endS * 1000).roundToLong()) } to null
  }

  override fun close() {
    runner?.close()
    runner = null
    text = null
    aligner = null
    alignmentTokenizer = null
    timingProblem = null
  }

  companion object {
    /** Il tokenizer dei tempi non e' quello del modello (le classi della testa CTC, o una parola di prova, non tornano). */
    const val AlignmentTokenizerMismatch: String = "alignment_tokenizer_mismatch"
  }
}

/** Le sessioni vere del nano con ONNX Runtime (i nomi degli ingressi e delle uscite della conversione di P-38a). */
internal class LocalOnnxNanoRunner(private val sessions: LocalOnnxSessions) : LocalNanoRunner {
  private val env = sessions.environment
  private val layers: Int = sessions.decoder.inputNames.count { it.startsWith("past.") } / 2
  private val kvHeads: Long
  private val headDim: Long

  init {
    val past = sessions.decoder.inputInfo.getValue("past.0.key").info as TensorInfo
    kvHeads = past.shape[1]
    headDim = past.shape[3]
  }

  override fun encode(audio: FloatArray): LocalNanoEncoded {
    val pre = requireNotNull(sessions.preprocessor) { "Il manifesto non ha lo spettrogramma" }
    val features: OnnxTensor
    val specFrames: Int
    OnnxTensor.createTensor(env, FloatBuffer.wrap(audio), longArrayOf(1, audio.size.toLong())).use { a ->
      pre.run(mapOf("audio" to a)).use { r ->
        val f = r.get(0) as OnnxTensor
        val shape = f.info.shape
        specFrames = shape[1].toInt()
        features = OnnxTensor.createTensor(env, f.floatBuffer, shape)
      }
    }
    val result = features.use { sessions.encoder.run(mapOf("input_features" to it)) }
    try {
      val ctc = result.get("ctc_logits").get() as OnnxTensor
      val boundary = result.get("boundary_logits").orElse(null) as OnnxTensor?
      val ctcShape = ctc.info.shape
      val ctcLogits = ctc.floatBuffer.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
      val boundaryLogits = boundary?.floatBuffer?.let { b -> FloatArray(b.remaining()).also { b.get(it) } }
      val cross = HashMap<String, OnnxTensor>()
      for (i in 0 until layers) for (k in arrayOf("key", "value")) {
        cross["cross.$i.$k"] = result.get("cross.$i.$k").get() as OnnxTensor
      }
      return LocalNanoEncoded(
        ctcLogits = ctcLogits,
        ctcFrames = ctcShape[1].toInt(),
        ctcClasses = ctcShape[2].toInt(),
        boundaryLogits = boundaryLogits,
        specFrames = specFrames,
        decoder = Decoder(result, cross),
      )
    } catch (error: Throwable) {
      result.close()
      throw error
    }
  }

  /** Il decoder con la cache: i tensori `present` del passo prima diventano i `past` del passo dopo. */
  private inner class Decoder(private val encoded: OrtSession.Result, private val cross: Map<String, OnnxTensor>) : LocalNanoDecoder {
    private val empty = ArrayList<OnnxTensor>()
    private var past = HashMap<String, OnnxTensor>()
    private var previous: OrtSession.Result? = null

    init {
      for (i in 0 until layers) for (k in arrayOf("key", "value")) {
        val e = OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, kvHeads, 0, headDim))
        empty.add(e)
        past["past.$i.$k"] = e
      }
    }

    override fun step(ids: LongArray): FloatArray {
      val result = OnnxTensor.createTensor(env, LongBuffer.wrap(ids), longArrayOf(1, ids.size.toLong())).use { input ->
        val feed = HashMap<String, OnnxTensor>(past.size + cross.size + 1)
        feed["input_ids"] = input
        feed.putAll(past)
        feed.putAll(cross)
        sessions.decoder.run(feed)
      }
      // Il passo prima si chiude solo adesso: i suoi `present` erano i `past` di questo.
      previous?.close()
      previous = result
      val logits = result.get(0) as OnnxTensor
      val vocab = logits.info.shape.last().toInt()
      val buffer = logits.floatBuffer
      // I logit dell'ultima posizione (la conversione da' gia' solo quella: [1, 1, V]).
      val all = FloatArray(buffer.remaining()).also { buffer.get(it) }
      val next = HashMap<String, OnnxTensor>()
      for (i in 0 until layers) for (k in arrayOf("key", "value")) {
        next["past.$i.$k"] = result.get("present.$i.$k").get() as OnnxTensor
      }
      past = next
      return if (vocab > 0 && all.size > vocab) all.copyOfRange(all.size - vocab, all.size) else all
    }

    override fun close() {
      previous?.close()
      previous = null
      empty.forEach(OnnxValue::close)
      encoded.close()
    }
  }

  override fun close() = sessions.close()
}
