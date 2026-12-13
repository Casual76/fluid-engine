package dev.antigravity.fluidengine.ai.local

import java.io.Closeable
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Da dove vengono i tempi di un risultato. Non e' un `enum` (regola 3.11).
 *
 * - [Word]: inizio e fine di ogni parola, dalle teste dei tempi e dal tokenizer dei tempi;
 * - [Segment]: solo il testo della finestra; **mai tempi per parola inventati** (il tokenizer dei tempi manca, o non sono
 *   stati chiesti, o l'allineamento non e' riuscito: il perche' e' in [LocalTranscript.timingReason]).
 */
class LocalTiming private constructor(val name: String) {
  override fun equals(other: Any?): Boolean = other is LocalTiming && other.name == name
  override fun hashCode(): Int = name.hashCode()
  override fun toString(): String = "LocalTiming($name)"

  companion object {
    val Word: LocalTiming = LocalTiming("word")
    val Segment: LocalTiming = LocalTiming("segment")

    /** Il tokenizer dei tempi non c'e' (o non si carica): niente parole, mai tempi spostati di secondi. */
    const val AlignmentTokenizerMissing: String = "alignment_tokenizer_missing"

    /** I tempi non sono stati chiesti. */
    const val NotRequested: String = "not_requested"

    /** Il motore non ha dato le uscite delle teste dei tempi. */
    const val NoTimingHeads: String = "no_timing_heads"

    /** L'allineamento non ha trovato un cammino (testo e audio non tornano). */
    const val AlignmentFailed: String = "alignment_failed"
  }
}

/** Una parola col suo inizio e la sua fine, in millisecondi dall'inizio dell'audio dato a [LocalSpeechModel.transcribe]. */
class LocalWord(val text: String, val startMillis: Long, val endMillis: Long) {
  override fun equals(other: Any?): Boolean =
    other is LocalWord && other.text == text && other.startMillis == startMillis && other.endMillis == endMillis
  override fun hashCode(): Int = (text.hashCode() * 31 + startMillis.hashCode()) * 31 + endMillis.hashCode()
  override fun toString(): String = "$text@$startMillis-$endMillis"
}

/**
 * Il risultato di una finestra.
 *
 * @property words le parole coi tempi, vuote con [LocalTiming.Segment].
 * @property durationMillis la durata dell'audio ricevuto.
 * @property trimmedMillis il silenzio in testa tagliato prima del modello (i tempi delle parole lo contano gia').
 * @property tokens i gettoni scritti dal decoder; [truncated] vero se il tetto li ha fermati (un giro come n046).
 */
class LocalTranscript(
  val text: String,
  val words: List<LocalWord>,
  val durationMillis: Long,
  val timing: LocalTiming,
  val timingReason: String? = null,
  val tokens: Int = 0,
  val truncated: Boolean = false,
  val trimmedMillis: Long = 0L,
) {
  override fun toString(): String = "LocalTranscript(«$text», ${timing.name}, ${words.size} parole, trimmed=$trimmedMillis)"
}

/**
 * Quello che il motore restituisce per una finestra (gia' senza il silenzio in testa). I tempi arrivano in uno dei due
 * modi: [words] gia' fatte dal motore (il nano: CTC e confini, [LocalNanoEngine]) o le uscite grezze di una testa CTC
 * ([timing]) che [LocalSpeechModel] allinea col tokenizer dei tempi. Con [words] nullo e [timingReason] detto, niente tempi.
 */
class LocalEngineOutput(
  val text: String,
  val tokens: Int,
  val truncated: Boolean = false,
  /** Le uscite della testa dei tempi, o null se il motore non le da'. */
  val timing: LocalCtcFrames? = null,
  /** Le parole coi tempi (dall'inizio della finestra ricevuta), se il motore le fa da se'. */
  val words: List<LocalWord>? = null,
  /** Perche' non ci sono i tempi per parola, se il motore lo sa ([LocalTiming.AlignmentTokenizerMissing]…). */
  val timingReason: String? = null,
)

/**
 * **Il motore dietro l'interfaccia** (P-38 § 3: «in tutti e due i casi il modulo nasconde il motore dietro la stessa
 * interfaccia»): il nano con ONNX Runtime ([LocalNanoEngine]), un altro motore domani, un motore finto nelle prove. Il
 * motore non taglia il silenzio e non controlla la finestra: lo fa [LocalSpeechModel] attorno. I tempi per parola puo'
 * darli gia' fatti ([handlesWordTiming] vero, come [LocalNanoEngine]) oppure lasciare a [LocalSpeechModel] le uscite CTC.
 */
interface LocalSpeechEngine : Closeable {
  /** Carica il modello [model] con [options] (fili, arena). Si chiama una volta, prima di [decode]. */
  fun load(model: LocalInstalledModel, options: LocalSpeechOptions)

  /**
   * Vero se il motore gestisce da se' i tempi per parola ([LocalEngineOutput.words] e [LocalEngineOutput.timingReason]),
   * cosi' [LocalSpeechModel] non carica una seconda copia del tokenizer dei tempi. Di serie falso.
   */
  val handlesWordTiming: Boolean get() = false

  /**
   * Se [handlesWordTiming] e' vero, dice se i tempi per parola sono disponibili adesso (dopo [load], o dopo una finestra
   * che ha scoperto uno scarto sulle teste). Di serie falso.
   */
  val wordTimingReady: Boolean get() = false

  /**
   * Trascrive [pcm] (16 kHz, mono, fra -1 e 1), al piu' [maxTokens] gettoni (oltre si ferma e lo dice in
   * [LocalEngineOutput.truncated]), nella lingua [language] (null: la sceglie il modello) e nella modalita' [mode].
   */
  fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int): LocalEngineOutput

  /**
   * Come [decode], dicendo se servono i tempi per parola ([timestamps]): un motore che allinea da se' ([LocalNanoEngine])
   * salta CTC e confini quando [timestamps] e' falso (dettatura, riscaldamento). Di serie chiama [decode] a 4 parametri.
   */
  fun decode(pcm: FloatArray, language: String?, mode: LocalSpeechMode, maxTokens: Int, timestamps: Boolean): LocalEngineOutput =
    decode(pcm, language, mode, maxTokens)
}

/**
 * Le opzioni del motore. I valori di serie sono quelli della prova del nano sul Tab S9 (P-38a § 2.4):
 *
 * @param threads 4 fili (con 2 il 30–40% piu' lento, con 6 niente di meglio).
 * @param cpuArena l'arena di memoria di ONNX Runtime: **spenta** (accesa la memoria sale a 1,3–1,5 GB e non scende piu';
 *   spenta costa il 5–8% di velocita').
 * @param minTokens i gettoni concessi comunque a una finestra corta, oltre a [LocalModelManifest.maxTokensPerSecond].
 * @param silenceFloor per il taglio nelle pause ([LocalSpeechCutter]): il livello (RMS, da 0 a 1) sotto il quale un
 *   fotogramma e' sempre silenzio (circa -46 dBFS).
 * @param silenceRatio per il taglio nelle pause: un fotogramma e' silenzio anche sotto questa frazione del picco della voce
 *   (-20 dB). Il silenzio in testa a una finestra segue invece la regola di P-38a ([LocalSpeechModel]).
 * @param trimAfterMillis il silenzio in testa si taglia se dura piu' di questo (300 ms) …
 * @param keepMillis … e se ne lasciano questi (200 ms) davanti alla voce.
 */
class LocalSpeechOptions(
  val threads: Int = 4,
  val cpuArena: Boolean = false,
  val minTokens: Int = 16,
  val silenceFloor: Float = 0.005f,
  val silenceRatio: Float = 0.1f,
  val trimAfterMillis: Long = 300L,
  val keepMillis: Long = 200L,
) {
  init {
    require(threads in 1..16) { "Fili: $threads" }
    require(minTokens >= 1) { "minTokens: $minTokens" }
    require(keepMillis in 0..trimAfterMillis) { "Si lasciano al piu' i millisecondi oltre i quali si taglia" }
  }
}

/** Un errore di [LocalSpeechModel] con un motivo leggibile da un'app ([reason]). */
class LocalSpeechException(val reason: String, message: String) : IllegalArgumentException(message) {
  companion object {
    /** Una finestra piu' lunga di quella del modello (35 s per il nano). */
    const val WindowTooLong: String = "window_too_long"

    /** Una lingua che il modello non ha (fuori dalle 14 del nano). */
    const val LanguageUnsupported: String = "language_unsupported"

    /** Una modalita' che il modello non ha. */
    const val ModeUnsupported: String = "mode_unsupported"

    /** Il modello non e' caricato. */
    const val NotLoaded: String = "not_loaded"

    /** Il motore vuole la lingua (il nano: il suo gettone nel prompt), e non e' stata data. */
    const val LanguageRequired: String = "language_required"
  }
}

/**
 * **Il riconoscimento della voce sul telefono** (P-38 § 4): [load], [transcribe], [close], attorno a un
 * [LocalSpeechEngine].
 *
 * - **Una finestra al piu' di [LocalModelManifest.windowMillis]** (35 s per il nano): oltre, [LocalSpeechException]
 *   ([LocalSpeechException.WindowTooLong]). Un audio lungo si taglia prima con [LocalSpeechCutter] (finestre ≤ 30 s).
 * - **Il silenzio in testa si taglia** prima del modello (piu' di 300 ms sotto il livello del silenzio; se ne lasciano
 *   200 ms), anche per una finestra in mezzo a un file: col silenzio in testa il nano mette le prime parole dentro il
 *   silenzio (avvertenza di Notes). I tempi delle parole contano la parte tagliata.
 * - **Il tetto ai gettoni**: al piu' [LocalModelManifest.maxTokensPerSecond] per secondo di audio (6), almeno
 *   [LocalSpeechOptions.minTokens]: un giro come n046 («no» ripetuto per 448 gettoni) si ferma, e lo dice.
 * - **I tempi per parola solo col tokenizer dei tempi**: senza `alignment_tokenizer/`, [LocalTiming.Segment] e nessuna
 *   parola, mai tempi spostati di secondi.
 * - **Una finestra alla volta**: due chiamate insieme si mettono in fila (il modello e' uno, [LocalSpeechPool]).
 */
class LocalSpeechModel(
  val model: LocalInstalledModel,
  private val engine: LocalSpeechEngine,
  val options: LocalSpeechOptions = LocalSpeechOptions(),
) : Closeable {
  private val lock = Any()
  @Volatile private var loaded = false
  private var alignment: LocalTokenizer? = null
  private var alignmentProblem: String? = null

  /** Vero se i tempi per parola sono disponibili adesso (tokenizer dei tempi caricato e verificato). */
  val wordTiming: Boolean get() = if (engine.handlesWordTiming) loaded && engine.wordTimingReady else alignment != null

  /** Carica il motore e, se serve, il tokenizer dei tempi. Una volta sola; le chiamate dopo non fanno niente. */
  fun load() {
    synchronized(lock) { loadLocked() }
  }

  private fun loadLocked() {
    if (loaded) return
    engine.load(model, options)
    if (!engine.handlesWordTiming) {
      alignment = runCatching { model.tokenizer(LocalModelFile.AlignmentTokenizer) }.getOrNull()
      alignmentProblem = if (alignment == null) LocalTiming.AlignmentTokenizerMissing else null
    }
    loaded = true
  }

  /** Trascrive una finestra di [pcm] (16 kHz, mono, fra -1 e 1). Vedi la classe per le regole. */
  fun transcribe(
    pcm: FloatArray,
    language: String? = null,
    mode: LocalSpeechMode = LocalSpeechMode.Verbatim,
    timestamps: Boolean = true,
  ): LocalTranscript = synchronized(lock) {
    if (!loaded) throw LocalSpeechException(LocalSpeechException.NotLoaded, "Il modello non e' caricato")
    val manifest = model.manifest
    val duration = pcm.size * 1000L / SampleRate
    if (duration > manifest.windowMillis) {
      throw LocalSpeechException(LocalSpeechException.WindowTooLong, "Una finestra di $duration ms: al piu' ${manifest.windowMillis}")
    }
    if (language != null && language != "auto" && manifest.languages.isNotEmpty() && language !in manifest.languages) {
      throw LocalSpeechException(LocalSpeechException.LanguageUnsupported, "Lingua non sostenuta: $language")
    }
    if (mode !in manifest.modes) throw LocalSpeechException(LocalSpeechException.ModeUnsupported, "Modalita' non sostenuta: ${mode.name}")
    val cut = LocalAudio.leadingSilenceToTrim(pcm, options)
    val window = if (cut > 0) pcm.copyOfRange(cut, pcm.size) else pcm
    val trimmedMillis = cut * 1000L / SampleRate
    val maxTokens = maxOf(options.minTokens, ceil(window.size.toDouble() / SampleRate * manifest.maxTokensPerSecond).toInt())
    val output = engine.decode(window, language?.takeIf { it != "auto" }, mode, maxTokens, timestamps)
    val text = output.text.trim()
    val tokens = minOf(output.tokens, maxTokens)
    // Troncata solo se lo dice il motore (o se ha passato il tetto): una finestra che finisce proprio al tetto non lo e'.
    val truncated = output.truncated || output.tokens > maxTokens
    val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val tokenizer = alignment
    val (timed, reason) = when {
      !timestamps -> null to LocalTiming.NotRequested
      output.words != null -> output.words to null
      output.timingReason != null -> null to output.timingReason
      tokenizer == null -> null to (alignmentProblem ?: LocalTiming.AlignmentTokenizerMissing)
      output.timing == null -> null to LocalTiming.NoTimingHeads
      words.isEmpty() -> emptyList<LocalWord>() to null
      else -> LocalCtcAligner.words(output.timing, words, tokenizer)?.let { it to null } ?: (null to LocalTiming.AlignmentFailed)
    }
    LocalTranscript(
      text = text,
      words = timed?.map { LocalWord(it.text, it.startMillis + trimmedMillis, it.endMillis + trimmedMillis) }.orEmpty(),
      durationMillis = duration,
      timing = if (timed != null) LocalTiming.Word else LocalTiming.Segment,
      timingReason = reason,
      tokens = tokens,
      truncated = truncated,
      trimmedMillis = trimmedMillis,
    )
  }

  /** Lo stesso, da PCM a 16 bit. */
  fun transcribe(
    pcm: ShortArray,
    language: String? = null,
    mode: LocalSpeechMode = LocalSpeechMode.Verbatim,
    timestamps: Boolean = true,
  ): LocalTranscript = transcribe(LocalAudio.toFloat(pcm), language, mode, timestamps)

  override fun close() {
    synchronized(lock) {
      engine.close()
      loaded = false
      alignment = null
    }
  }

  companion object {
    /** La frequenza dell'audio del modello. */
    const val SampleRate: Int = 16_000
  }
}

/** I conti sull'audio comuni al motore e al taglio: i livelli per fotogrammi da 10 ms e il silenzio. */
internal object LocalAudio {
  const val FrameSamples: Int = LocalSpeechModel.SampleRate / 100

  fun toFloat(pcm: ShortArray): FloatArray = FloatArray(pcm.size) { pcm[it] / 32768f }

  /** Il livello (RMS) di ogni fotogramma da 10 ms. */
  fun levels(pcm: FloatArray): FloatArray {
    val frames = (pcm.size + FrameSamples - 1) / FrameSamples
    return FloatArray(frames) { f ->
      val from = f * FrameSamples
      val to = minOf(pcm.size, from + FrameSamples)
      var sum = 0.0
      for (i in from until to) sum += pcm[i] * pcm[i]
      sqrt(sum / (to - from)).toFloat()
    }
  }

  /** Il livello sotto il quale un fotogramma e' silenzio: il pavimento, o una frazione del picco della voce (95° percentile). */
  fun silenceThreshold(levels: FloatArray, floor: Float, ratio: Float): Float {
    if (levels.isEmpty()) return floor
    val sorted = levels.sortedArray()
    val peak = sorted[((sorted.size - 1) * 0.95).toInt()]
    return maxOf(floor, peak * ratio)
  }

  /**
   * Quanti campioni di silenzio in testa togliere (0 se non si taglia). La regola e' quella del nucleo di P-38a, provata
   * sul Tab S9 (19 clip su 20, e le 3 finestre vere di Notes esatte): fotogrammi da 10 ms in dB; la soglia e' 12 dB sopra
   * il fondo (il 10° percentile) ma non meno di 40 dB sotto il picco; la voce comincia al primo tratto di 30 ms sopra la
   * soglia. Si taglia se la voce comincia dopo piu' di [LocalSpeechOptions.trimAfterMillis], lasciandone
   * [LocalSpeechOptions.keepMillis].
   */
  fun leadingSilenceToTrim(pcm: FloatArray, options: LocalSpeechOptions): Int {
    val frames = pcm.size / FrameSamples
    if (frames < 10) return 0
    val db = DoubleArray(frames) { f ->
      var sum = 0.0
      for (i in f * FrameSamples until (f + 1) * FrameSamples) sum += pcm[i].toDouble() * pcm[i]
      val rms = sqrt(sum / FrameSamples)
      if (rms <= 1e-6) -120.0 else 20 * kotlin.math.log10(rms)
    }
    val sorted = db.sorted()
    val floor = sorted[(frames * 0.1).toInt()]
    val peak = sorted.last()
    val threshold = maxOf(floor + 12.0, peak - 40.0)
    var first = -1
    for (f in 0 until frames - 2) {
      if (db[f] >= threshold && db[f + 1] >= threshold && db[f + 2] >= threshold) {
        first = f
        break
      }
    }
    if (first < 0) return 0
    val leadMillis = first * 10L
    if (leadMillis <= options.trimAfterMillis) return 0
    return ((leadMillis - options.keepMillis) * LocalSpeechModel.SampleRate / 1000L).toInt()
  }
}
