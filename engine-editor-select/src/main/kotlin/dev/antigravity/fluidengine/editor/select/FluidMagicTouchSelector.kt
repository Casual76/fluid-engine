package dev.antigravity.fluidengine.editor.select

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.google.mediapipe.framework.MediaPipeException
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenterOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.Stroke
import dev.antigravity.fluidengine.editor.FluidSelectionMask
import dev.antigravity.fluidengine.editor.FluidSubjectPoint
import dev.antigravity.fluidengine.editor.FluidSubjectSelector
import dev.antigravity.fluidengine.editor.FluidSubjectSelectorException
import dev.antigravity.fluidengine.editor.FluidSubjectSelectorException.Reason
import java.io.File
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Risultato grezzo del decoder del motore: confidenza float per pixel (tipicamente 768×768). */
internal class FloatMask(val width: Int, val height: Int, val scores: FloatArray) {
  init {
    require(width > 0 && height > 0 && scores.size == width * height) {
      "Misure maschera float non coerenti: ${width}x$height, size=${scores.size}"
    }
  }
}

/** Astrazione interna del motore nativo MagicTouch (MediaPipe in produzione, motore deterministico nelle prove). */
internal interface MagicTouchBackend : AutoCloseable {
  fun setImage(bitmap: Bitmap)
  fun segment(points: List<FluidSubjectPoint>): FloatMask
}

internal fun interface MagicTouchBackendFactory {
  fun open(modelFile: File): MagicTouchBackend
}

/**
 * R38 · P-34 · Selettore automatico dei bordi sul dispositivo sopra **MagicTouch**
 * (`com.google.mediapipe:tasks-vision`, `InteractiveSegmenter` v2, Apache-2.0).
 *
 * - **Zero codice di rete:** riceve in [modelFile] il percorso del file `.task` già scaricato e verificato
 *   dall'app/galleria (vedi [FluidSubjectSelectModels.MagicTouch]).
 * - **Turno unico accodabile e annullabile:** [prepare] e [select] acquisiscono [inferenceMutex] (che l'app può
 *   condividere con le altre inferenze pesanti sui telefoni da 3–4 GB) e controllano la cancellazione della coroutine
 *   prima e durante la verifica e l'esecuzione.
 * - **Rifinitura dei bordi:** la maschera del modello (768×768) viene riportata alle misure della foto preparata con
 *   interpolazione bilineare e soglia sfumata centrata su 0,5 (`>= 128` selezionato).
 * - **Risorse native:** chiamare [release] quando si chiude l'editor o la schermata di modifica.
 */
class FluidMagicTouchSelector internal constructor(
  private val modelFile: File,
  private val expectedModel: FluidSubjectSelectModel?,
  private val backendFactory: MagicTouchBackendFactory,
  private val minAvailableMemoryBytes: Long,
  private val availableMemoryProvider: () -> Long,
  private val inferenceMutex: Mutex,
) : FluidSubjectSelector {

  /**
   * Crea un selettore MagicTouch che legge [modelFile] da disco (nessuna rete).
   *
   * @param context contesto Android (viene trattenuto solo `applicationContext`).
   * @param modelFile percorso su disco del file `interactive_segmentation.task` già scaricato dall'app.
   * @param verifyModel se non nullo (di serie [FluidSubjectSelectModels.MagicTouch]), prima di preparare il modello
   *   verifica esistenza, dimensione esatta e SHA-256. Passare `null` solo se l'app ha già verificato l'impronta nel
   *   proprio catalogo.
   * @param minAvailableMemoryBytes memoria RAM disponibile minima richiesta prima di preparare il modello.
   * @param inferenceMutex mutex opzionale condiviso con la coda unica delle inferenze pesanti dell'app.
   */
  constructor(
    context: Context,
    modelFile: File,
    verifyModel: FluidSubjectSelectModel? = FluidSubjectSelectModels.MagicTouch,
    minAvailableMemoryBytes: Long = DefaultMinAvailableMemoryBytes,
    inferenceMutex: Mutex = Mutex(),
  ) : this(
    modelFile = modelFile,
    expectedModel = verifyModel,
    backendFactory = MediaPipeMagicTouchBackendFactory(
      context.applicationContext,
      verifyModel?.inputSize ?: FluidSubjectSelectModels.MagicTouch.inputSize,
    ),
    minAvailableMemoryBytes = minAvailableMemoryBytes,
    availableMemoryProvider = { queryAvailableMemoryBytes(context.applicationContext) },
    inferenceMutex = inferenceMutex,
  )

  private var executor: ExecutorService? = null
  private var dispatcher: ExecutorCoroutineDispatcher? = null

  private var backend: MagicTouchBackend? = null
  private var preparedSize: Pair<Int, Int>? = null

  /** Durata in ms dell'ultima [prepare] completata (`-1` se mai eseguita). */
  @Volatile
  var lastPrepareMillis: Long = -1L
    private set

  /** Durata in ms dell'ultima [select] completata (`-1` se mai eseguita). */
  @Volatile
  var lastSelectMillis: Long = -1L
    private set

  private fun ensureDispatcherLocked(): ExecutorCoroutineDispatcher {
    dispatcher?.let { return it }
    val exec = Executors.newSingleThreadExecutor { r ->
      Thread(r, "fluid-editor-select").apply { isDaemon = true }
    }
    val disp = exec.asCoroutineDispatcher()
    executor = exec
    dispatcher = disp
    return disp
  }

  private fun invalidatePreparedStateOnDispatcher() {
    val activeBackend = backend
    backend = null
    preparedSize = null
    runCatching { activeBackend?.close() }
  }

  private suspend fun closeDispatcherLocked() {
    val disp = dispatcher
    val exec = executor
    dispatcher = null
    executor = null
    runCatching { disp?.close() }
    runCatching { exec?.shutdown() }
    if (exec != null) {
      withContext(Dispatchers.IO) {
        runCatching {
          if (!exec.awaitTermination(250, TimeUnit.MILLISECONDS)) {
            exec.shutdownNow()
          }
        }
      }
    }
  }

  private suspend fun closeBackendAndDispatcherLocked() {
    val activeDisp = dispatcher
    val activeBackend = backend
    backend = null
    preparedSize = null
    if (activeBackend != null) {
      if (activeDisp != null) {
        withContext(activeDisp) {
          runCatching { activeBackend.close() }
        }
      } else {
        runCatching { activeBackend.close() }
      }
    }
    closeDispatcherLocked()
  }

  override suspend fun prepare(image: Bitmap) {
    coroutineContext.ensureActive()
    inferenceMutex.withLock {
      coroutineContext.ensureActive()
      if (image.isRecycled || image.width <= 0 || image.height <= 0) {
        withContext(NonCancellable) { closeBackendAndDispatcherLocked() }
        val detail = if (image.isRecycled) "riciclata" else "misure non valide (${image.width}x${image.height})"
        throw FluidSubjectSelectorException(Reason.InferenceFailed, "Immagine non valida per prepare: $detail")
      }
      val callContext = coroutineContext
      val activeDisp = ensureDispatcherLocked()
      var failed = false
      try {
        withContext(activeDisp) {
          callContext.ensureActive()
          val start = elapsedMillis()
          try {
            ensureMemory()
            ensureModelVerified { callContext.ensureActive() }
            callContext.ensureActive()
            val active = ensureBackend()
            callContext.ensureActive()
            active.setImage(image)
          } catch (e: CancellationException) {
            throw e
          } catch (e: FluidSubjectSelectorException) {
            failed = true
            invalidatePreparedStateOnDispatcher()
            throw e
          } catch (e: OutOfMemoryError) {
            failed = true
            invalidatePreparedStateOnDispatcher()
            throw FluidSubjectSelectorException(Reason.LowMemory, "Memoria insufficiente durante prepare", e)
          } catch (e: UnsatisfiedLinkError) {
            failed = true
            invalidatePreparedStateOnDispatcher()
            throw FluidSubjectSelectorException(Reason.UnsupportedDevice, "Libreria nativa MediaPipe non supportata", e)
          } catch (e: MediaPipeException) {
            failed = true
            invalidatePreparedStateOnDispatcher()
            throw FluidSubjectSelectorException(Reason.InferenceFailed, "Errore MediaPipe in prepare: ${e.message}", e)
          } catch (e: RuntimeException) {
            failed = true
            invalidatePreparedStateOnDispatcher()
            throw FluidSubjectSelectorException(Reason.InferenceFailed, "Errore durante prepare: ${e.message}", e)
          }
          preparedSize = image.width to image.height
          lastPrepareMillis = elapsedMillis() - start
        }
      } finally {
        if (failed || backend == null) {
          withContext(NonCancellable) { closeDispatcherLocked() }
        }
      }
    }
  }

  override suspend fun select(points: List<FluidSubjectPoint>): FluidSelectionMask {
    require(points.isNotEmpty()) { "Serve almeno un tocco per select()" }
    if (points.size > maxPoints) {
      throw FluidSubjectSelectorException(
        Reason.TooManyPoints,
        "Superato il limite massimo di $maxPoints tocchi (${points.size})",
      )
    }
    coroutineContext.ensureActive()
    return inferenceMutex.withLock {
      coroutineContext.ensureActive()
      val active = backend
        ?: throw FluidSubjectSelectorException(Reason.NotPrepared, "Chiamare prepare() prima di select()")
      val (targetW, targetH) = preparedSize
        ?: throw FluidSubjectSelectorException(Reason.NotPrepared, "Nessuna immagine preparata: chiamare prepare()")
      val activeDisp = dispatcher
        ?: throw FluidSubjectSelectorException(Reason.NotPrepared, "Chiamare prepare() prima di select()")
      val callContext = coroutineContext
      withContext(activeDisp) {
        callContext.ensureActive()
        val start = elapsedMillis()
        val raw = try {
          active.segment(points)
        } catch (e: CancellationException) {
          throw e
        } catch (e: OutOfMemoryError) {
          throw FluidSubjectSelectorException(Reason.LowMemory, "Memoria insufficiente durante select", e)
        } catch (e: MediaPipeException) {
          throw FluidSubjectSelectorException(Reason.InferenceFailed, "Errore MediaPipe in select: ${e.message}", e)
        } catch (e: RuntimeException) {
          throw FluidSubjectSelectorException(Reason.InferenceFailed, "Errore durante select: ${e.message}", e)
        }
        callContext.ensureActive()
        val refined = MagicTouchMaskRefiner.refineToMask(raw, targetW, targetH)
        lastSelectMillis = elapsedMillis() - start
        refined
      }
    }
  }

  override suspend fun release() {
    withContext(NonCancellable) {
      inferenceMutex.withLock {
        closeBackendAndDispatcherLocked()
      }
    }
  }

  private fun ensureMemory() {
    if (minAvailableMemoryBytes <= 0L) return
    val available = availableMemoryProvider()
    if (available < 0L) return
    if (available < minAvailableMemoryBytes) {
      throw FluidSubjectSelectorException(
        Reason.LowMemory,
        "Memoria disponibile insufficiente ($available B < $minAvailableMemoryBytes B)",
      )
    }
  }

  private fun ensureModelVerified(checkActive: () -> Unit) {
    if (!modelFile.isFile) {
      throw FluidSubjectSelectorException(Reason.ModelMissing, "File del modello mancante: ${modelFile.name}")
    }
    val len = modelFile.length()
    if (len <= 0L) {
      throw FluidSubjectSelectorException(Reason.ModelCorrupted, "File del modello vuoto: ${modelFile.name}")
    }
    val spec = expectedModel ?: return
    if (len != spec.sizeBytes) {
      throw FluidSubjectSelectorException(
        Reason.ModelCorrupted,
        "Dimensione modello non valida: attesi ${spec.sizeBytes} B, trovati $len B",
      )
    }
    val actualSha = try {
      FluidSubjectSelectModels.computeSha256(modelFile, checkActive)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      throw FluidSubjectSelectorException(Reason.ModelCorrupted, "Impossibile leggere il modello: ${e.message}", e)
    }
    if (actualSha != spec.sha256) {
      throw FluidSubjectSelectorException(
        Reason.ModelCorrupted,
        "Impronta SHA-256 non valida per ${modelFile.name}",
      )
    }
  }

  private fun ensureBackend(): MagicTouchBackend {
    backend?.let { return it }
    val opened = try {
      backendFactory.open(modelFile)
    } catch (e: FluidSubjectSelectorException) {
      throw e
    } catch (e: OutOfMemoryError) {
      throw FluidSubjectSelectorException(Reason.LowMemory, "Memoria insufficiente per aprire il modello", e)
    } catch (e: UnsatisfiedLinkError) {
      throw FluidSubjectSelectorException(Reason.UnsupportedDevice, "ABI o libreria nativa non supportata", e)
    } catch (e: MediaPipeException) {
      throw FluidSubjectSelectorException(Reason.ModelCorrupted, "Modello MagicTouch non apribile: ${e.message}", e)
    } catch (e: Exception) {
      throw FluidSubjectSelectorException(Reason.ModelCorrupted, "Errore apertura modello: ${e.message}", e)
    }
    backend = opened
    return opened
  }

  companion object {
    /** Memoria disponibile minima di serie (256 MiB) per avviare MagicTouch senza rischi OOM. */
    const val DefaultMinAvailableMemoryBytes: Long = 256L * 1024 * 1024

    private const val MemoryUnavailable: Long = -1L

    private fun elapsedMillis(): Long = runCatching { SystemClock.elapsedRealtime() }
      .getOrElse { System.nanoTime() / 1_000_000L }

    private fun queryAvailableMemoryBytes(context: Context): Long {
      val am = context.getSystemService(ActivityManager::class.java) ?: return MemoryUnavailable
      val info = ActivityManager.MemoryInfo()
      am.getMemoryInfo(info)
      if (info.lowMemory) return 0L
      if (info.totalMem <= 0L && info.availMem <= 0L) return MemoryUnavailable
      return info.availMem.coerceAtLeast(0L)
    }
  }
}

/**
 * Motore reale MediaPipe Tasks Vision (`InteractiveSegmenter` v2, CPU delegate, `ParcelFileDescriptor`
 * senza passaggi da AssetManager e senza rete).
 */
private class MediaPipeMagicTouchBackendFactory(
  private val appContext: Context,
  private val maxInputSide: Int,
) : MagicTouchBackendFactory {
  override fun open(modelFile: File): MagicTouchBackend {
    val pfd = ParcelFileDescriptor.open(modelFile, ParcelFileDescriptor.MODE_READ_ONLY)
    val segmenter = try {
      val base = BaseOptions.builder()
        .setModelAssetFileDescriptor(pfd.fd)
        .setDelegate(Delegate.CPU)
        .build()
      val options = InteractiveSegmenterOptions.builder()
        .setBaseOptions(base)
        .build()
      InteractiveSegmenter.createFromOptions(appContext, options)
    } catch (t: Throwable) {
      runCatching { pfd.close() }
      throw t
    }
    return MediaPipeMagicTouchBackend(segmenter, pfd, maxInputSide)
  }
}

private class MediaPipeMagicTouchBackend(
  private val segmenter: InteractiveSegmenter,
  private val pfd: ParcelFileDescriptor,
  private val maxInputSide: Int,
) : MagicTouchBackend {

  override fun setImage(bitmap: Bitmap) {
    val prepared = normalizeForEncoder(bitmap, maxInputSide)
    val mpImage = BitmapImageBuilder(prepared).build()
    try {
      segmenter.setImage(mpImage)
    } finally {
      runCatching { mpImage.close() }
      if (prepared !== bitmap) prepared.recycle()
    }
  }

  override fun segment(points: List<FluidSubjectPoint>): FloatMask {
    val strokes = points.map { pt ->
      val c = pt.clamped()
      Stroke.builder()
        .setBrushMode(if (c.positive) Stroke.BrushMode.POSITIVE else Stroke.BrushMode.NEGATIVE)
        .setPoints(listOf(NormalizedKeypoint.create(c.x, c.y)))
        .setCompleted(true)
        .build()
    }
    val mpMask = segmenter.segment(strokes)
    try {
      val w = mpMask.width
      val h = mpMask.height
      val raw = ByteBufferExtractor.extract(mpMask).duplicate().order(ByteOrder.nativeOrder())
      raw.rewind()
      val count = w * h
      val format = mpMask.containedImageProperties.firstOrNull()?.imageFormat ?: MPImage.IMAGE_FORMAT_VEC32F1
      val scores = FloatArray(count)
      if (format == MPImage.IMAGE_FORMAT_ALPHA || raw.remaining() == count) {
        for (i in 0 until count) scores[i] = (raw.get().toInt() and 0xFF) / 255f
      } else {
        val fb = raw.asFloatBuffer()
        fb.get(scores, 0, min(count, fb.remaining()))
      }
      return FloatMask(w, h, scores)
    } finally {
      runCatching { mpMask.close() }
    }
  }

  override fun close() {
    runCatching { segmenter.close() }
    runCatching { pfd.close() }
  }
}

/**
 * Normalizza la bitmap per l'encoder MagicTouch (al più [maxSide] sul lato lungo, formato `ARGB_8888`).
 * Le bitmap `Bitmap.Config.HARDWARE` vengono convertite in software `ARGB_8888` **prima** di qualsiasi
 * ridimensionamento per evitare `IllegalStateException` su Android 9+.
 */
internal fun normalizeForEncoder(
  src: Bitmap,
  maxSide: Int,
  copyToArgb: (Bitmap) -> Bitmap? = { it.copy(Bitmap.Config.ARGB_8888, false) },
  scaleBitmap: (Bitmap, Int, Int) -> Bitmap = { b, w, h -> Bitmap.createScaledBitmap(b, w, h, true) },
  isHardwareBitmap: (Bitmap) -> Boolean = { it.config == Bitmap.Config.HARDWARE },
): Bitmap {
  require(!src.isRecycled && src.width > 0 && src.height > 0) { "Bitmap non valida per l'encoder" }
  val longSide = max(src.width, src.height)
  val needsScale = maxSide > 0 && longSide > maxSide
  val isHardware = isHardwareBitmap(src)
  val needsConfig = isHardware || src.config != Bitmap.Config.ARGB_8888
  if (!needsScale && !needsConfig) return src

  val software = if (isHardware) {
    copyToArgb(src)
      ?: throw FluidSubjectSelectorException(Reason.InferenceFailed, "Impossibile convertire la bitmap HARDWARE in ARGB_8888")
  } else {
    src
  }
  var scaled: Bitmap? = null
  try {
    scaled = if (needsScale) {
      val targetW = max(1, (software.width.toLong() * maxSide / longSide).toInt())
      val targetH = max(1, (software.height.toLong() * maxSide / longSide).toInt())
      scaleBitmap(software, targetW, targetH)
    } else {
      software
    }
    if (scaled !== software && software !== src) software.recycle()
    if (scaled.config == Bitmap.Config.ARGB_8888) return scaled
    val argb = copyToArgb(scaled)
      ?: throw FluidSubjectSelectorException(Reason.InferenceFailed, "Impossibile convertire la bitmap in ARGB_8888")
    if (scaled !== src) scaled.recycle()
    return argb
  } catch (t: Throwable) {
    if (scaled != null && scaled !== src && scaled !== software && !scaled.isRecycled) scaled.recycle()
    if (software !== src && !software.isRecycled) software.recycle()
    throw t
  }
}

/**
 * R38 · P-34 · Ingrandimento e rifinitura sui bordi della maschera float del modello (768×768 -> misura della foto):
 * interpolazione bilineare separabile + soglia sfumata (`smoothstep` su `0,42..0,58`, centrata su `0,50 -> 128`).
 */
internal object MagicTouchMaskRefiner {
  private const val EdgeLow = 0.42f
  private const val EdgeHigh = 0.58f
  private const val InvEdgeSpan = 1f / (EdgeHigh - EdgeLow)

  fun refineToMask(raw: FloatMask, targetWidth: Int, targetHeight: Int): FluidSelectionMask {
    require(targetWidth > 0 && targetHeight > 0) { "Misure destinazione non valide: ${targetWidth}x$targetHeight" }
    val probs = toProbabilities(raw.scores)
    val mw = raw.width
    val mh = raw.height
    val maxX = mw - 1
    val maxY = mh - 1
    val sx = mw.toDouble() / targetWidth
    val sy = mh.toDouble() / targetHeight

    val x0Arr = IntArray(targetWidth)
    val txArr = FloatArray(targetWidth)
    for (x in 0 until targetWidth) {
      val fx = ((x + 0.5) * sx - 0.5).coerceIn(0.0, maxX.toDouble())
      val x0 = fx.toInt()
      x0Arr[x] = x0
      txArr[x] = (fx - x0).toFloat()
    }

    val interpRow = FloatArray(mw + 1)
    val slopeRow = FloatArray(mw)

    return FluidSelectionMask.buildByRow(targetWidth, targetHeight) { y, row ->
      val fy = ((y + 0.5) * sy - 0.5).coerceIn(0.0, maxY.toDouble())
      val y0 = fy.toInt()
      val y1 = min(y0 + 1, maxY)
      val ty = (fy - y0).toFloat()
      val row0 = y0 * mw
      val row1 = y1 * mw
      var rowMin = 1f
      var rowMax = 0f
      for (u in 0 until mw) {
        val a = probs[row0 + u]
        val b = probs[row1 + u]
        val p = a + (b - a) * ty
        interpRow[u] = p
        if (p < rowMin) rowMin = p
        if (p > rowMax) rowMax = p
      }
      if (rowMax <= EdgeLow) return@buildByRow false
      if (rowMin >= EdgeHigh) {
        row.fill((-1).toByte())
        return@buildByRow true
      }
      interpRow[mw] = interpRow[maxX]
      for (u in 0 until mw) slopeRow[u] = interpRow[u + 1] - interpRow[u]
      for (x in 0 until targetWidth) {
        val u = x0Arr[x]
        val p = interpRow[u] + slopeRow[u] * txArr[x]
        row[x] = when {
          p <= EdgeLow -> 0
          p >= EdgeHigh -> (-1).toByte()
          else -> {
            val t = (p - EdgeLow) * InvEdgeSpan
            val refined = t * t * (3f - 2f * t)
            (refined * 255f + 0.5f).toInt().toByte()
          }
        }
      }
      true
    }
  }

  private fun toProbabilities(scores: FloatArray): FloatArray {
    var minVal = Float.POSITIVE_INFINITY
    var maxVal = Float.NEGATIVE_INFINITY
    for (v in scores) {
      if (v.isFinite()) {
        if (v < minVal) minVal = v
        if (v > maxVal) maxVal = v
      }
    }
    val looksLikeLogits = minVal < -0.05f || maxVal > 1.05f
    if (!looksLikeLogits) {
      return FloatArray(scores.size) { i ->
        val v = scores[i]
        if (v.isFinite()) v.coerceIn(0f, 1f) else 0f
      }
    }
    return FloatArray(scores.size) { i ->
      val v = scores[i]
      if (!v.isFinite()) 0f else (1.0 / (1.0 + exp(-v.coerceIn(-40f, 40f).toDouble()))).toFloat()
    }
  }
}
