package dev.antigravity.fluidengine.ai.local

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable

/**
 * Le sessioni di ONNX Runtime di un modello aperte da [LocalOnnxRuntime.open]: lo spettrogramma, l'encoder e il decoder
 * (null quelle che il manifesto non ha). Il motore del nano ([LocalSpeechEngine]) le usa; si chiudono insieme.
 */
class LocalOnnxSessions internal constructor(
  val environment: OrtEnvironment,
  val preprocessor: OrtSession?,
  val encoder: OrtSession,
  val decoder: OrtSession,
) : Closeable {
  override fun close() {
    runCatching { preprocessor?.close() }
    runCatching { encoder.close() }
    runCatching { decoder.close() }
  }
}

/**
 * **ONNX Runtime per Android, come l'ha provato P-38a sul Tab S9** (rapporto § 2.4 e § 3): solo CPU (XNNPACK e' piu'
 * lento), **4 fili**, **l'arena di memoria spenta** (accesa la memoria sale a 1,3–1,5 GB e non scende piu'), il
 * «prepacking» lasciato acceso (spento il decoder e' 5 volte piu' lento), le ottimizzazioni del grafo tutte.
 *
 * Lo spettrogramma gira con un filo; il decoder si carica su un altro filo mentre si carica l'encoder (il caricamento a
 * freddo della prova: 1,6–1,9 s). Il formato `.ort` non serve (non accorcia il caricamento, e su x86 da' numeri leggermente diversi): si caricano gli
 * `.onnx` coi loro pesi esterni (`*.onnx.data`) dalla stessa cartella, che e' quella creata dal gestore.
 */
object LocalOnnxRuntime {
  /**
   * L'ambiente di ONNX Runtime, con la **telemetria spenta**: il riconoscimento sul telefono non parla con nessuno (il
   * manifesto del modulo toglie anche il `TelemetryInitializer` dell'AAR, che partirebbe a ogni avvio dell'app).
   */
  fun environment(): OrtEnvironment = OrtEnvironment.getEnvironment().also { env ->
    runCatching { env.setTelemetry(false) }
  }

  /** Le opzioni di una sessione per [options]: fili, arena, ottimizzazioni. */
  fun sessionOptions(options: LocalSpeechOptions = LocalSpeechOptions()): OrtSession.SessionOptions =
    OrtSession.SessionOptions().apply {
      setIntraOpNumThreads(options.threads)
      setInterOpNumThreads(1)
      setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
      setCPUArenaAllocator(options.cpuArena)
      setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }

  /**
   * Apre le sessioni di [model] (gia' verificato da [LocalModelStore.open]) con [options]. Lancia se l'encoder o il
   * decoder mancano nel manifesto.
   */
  fun open(model: LocalInstalledModel, options: LocalSpeechOptions = LocalSpeechOptions()): LocalOnnxSessions {
    val environment = environment()
    val encoderFile = requireNotNull(model.fileFor(LocalModelFile.Encoder)) { "Il manifesto non ha l'encoder" }
    val decoderFile = requireNotNull(model.fileFor(LocalModelFile.Decoder)) { "Il manifesto non ha il decoder" }
    val opened = java.util.Collections.synchronizedList(ArrayList<OrtSession>())
    try {
      fun session(file: java.io.File, threads: Int): OrtSession =
        sessionOptions(LocalSpeechOptions(threads = threads, cpuArena = options.cpuArena)).use { opts ->
          environment.createSession(file.absolutePath, opts).also(opened::add)
        }
      // Come la prova P-38a: lo spettrogramma con un filo; il decoder si carica su un altro filo mentre si carica l'encoder.
      val preprocessor = model.fileFor(LocalModelFile.Preprocessor)?.let { session(it, 1) }
      var decoder: OrtSession? = null
      var failure: Throwable? = null
      val loader = Thread {
        try {
          decoder = session(decoderFile, options.threads)
        } catch (error: Throwable) {
          failure = error
        }
      }
      loader.start()
      val encoder = try {
        session(encoderFile, options.threads)
      } finally {
        loader.join()
      }
      failure?.let { throw it }
      return LocalOnnxSessions(environment, preprocessor, encoder, decoder!!)
    } catch (error: Throwable) {
      opened.forEach { runCatching { it.close() } }
      throw error
    }
  }
}
