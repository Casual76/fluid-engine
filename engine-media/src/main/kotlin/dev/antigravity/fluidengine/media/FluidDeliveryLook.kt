package dev.antigravity.fluidengine.media

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive

// R4 (review R4, W3 opus difetto 3, R3-M1) · Come appare una foto che si sta consegnando nel pannello degli allegati.
// Prima: il velo grigio del «tetto raggiunto» sopra la foto appena toccata e una rotella grigia senza fondo, che sulle
// foto quasi non si vedeva. Ora, come ha chiesto Alessio il 27/11/2026: «un'immagine che parte con solo del noise
// colorato e pian piano diventa l'immagine caricata, con una barra sul bordo inferiore dell'allegato che si riempie man
// mano che il caricamento procede». Apple non ha un equivalente (Messaggi mostra la barra blu in cima alla
// conversazione): i numeri sono a occhio, dalle tavole del prototipo e dai fotogrammi del 27/11/2026, e Alessio li sceglie
// fra le varianti del rapporto `review/R4/correzioni-allegati/rapporto.md`.

/** I numeri della foto in consegna (R4). Tutti a occhio, 27/11/2026: vedi l'intestazione del file. */
internal object FluidDeliveryLookProfile {
  /**
   * Il tempo prima che si veda qualcosa: 150 ms. Una consegna dal telefono finisce prima, e la foto non lampeggia (la
   * proposta della review, W3 opus 3).
   */
  const val GraceMillis: Long = 150L

  /** La foto che diventa rumore, quando si vede: 240 ms, [FluidMotion.EaseOut]. */
  const val InMillis: Int = 240

  /** Il rumore che si scioglie nella foto all'arrivo: 450 ms, [FluidMotion.EaseOut]. */
  const val OutMillis: Int = 450

  /**
   * Senza un avanzamento noto (oggi tutte le sorgenti consegnano una foto in un colpo) il rumore si scioglie da solo,
   * piano: verso il 60% della foto con una costante di 2,5 s (a 1 s il 20%, a 3 s il 42%). Il resto all'arrivo.
   */
  const val CreepReach: Float = 0.6f
  const val CreepSeconds: Float = 2.5f

  /** Con l'avanzamento noto la foto si scopre con lui, fino al 90%; l'ultimo 10% all'arrivo. */
  const val ProgressReach: Float = 0.9f

  /** L'avanzamento arriva a scatti (un pezzo di file alla volta): si segue con una costante di 120 ms. */
  const val ProgressSmoothingSeconds: Float = 0.12f

  /** Il rumore ancora coperto cambia 12 volte al secondo, come una pellicola; i grani già scoperti restano fermi. */
  const val BoilHz: Float = 12f

  /** Il lato di un grano del rumore: 1,5 dp (circa 4 px sul telefono). */
  val Grain: Dp = 1.5.dp

  /** Il rumore è un po' più colorato della foto: saturazione ×1,35, la luminosità resta quella. */
  const val Vivid: Float = 1.35f

  /** Con «Riduci movimento» il rumore sta fermo, con la foto scoperta a metà (più l'avanzamento, se si sa). */
  const val ReducedReveal: Float = 0.5f

  /** La barra sul bordo inferiore: una capsula alta 3 dp, come la barra indeterminata dell'engine. */
  val BarHeight: Dp = 3.dp

  /**
   * La capsula sta a 8 dp dai lati e 6 dp dal fondo. A filo del bordo gli angoli tondi della cella (12 dp) la tagliavano
   * e sulle foto quasi non si leggeva (la tavola `barra-varianti.png` del rapporto, variante D contro A).
   */
  val BarInset: Dp = 8.dp
  val BarBottom: Dp = 6.dp

  /** La pista: nero al 45% (il riempimento bianco si legge almeno 3:1 anche su una foto chiara). */
  const val TrackAlpha: Float = 0.45f

  /** Il riempimento: bianco al 95%, come i segni sopra le foto ([dev.antigravity.fluidengine.ui.fluid.FluidSelectionMark] `onPhoto`). */
  val Fill: Color = Color.White
  const val FillAlpha: Float = 0.95f

  /** Senza avanzamento noto un tratto lungo il 35% della barra la percorre, come [dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar]. */
  const val SegmentShare: Float = 0.35f

  /** All'arrivo la barra si riempie in 180 ms, poi se ne va insieme al rumore. */
  const val BarFinishMillis: Int = 180

  /** Sotto Android 13 (o se il compilatore rifiuta lo shader): un velo del colore del segnaposto, all'85%, che si dissolve. */
  const val FallbackVeilAlpha: Float = 0.85f
}

/**
 * Una consegna in corso: chi consegna scrive [progress] (da qualunque filo), [delivered] e [finished]
 * (dal principale); la cella la fa avanzare a ogni
 * fotogramma ([step]) e il disegno legge [reveal], [bar], [segment], [barAlpha] e [seed]. Sta nel pannello, non nella
 * cella: una cella che esce dalla vista e ci torna riprende dallo stesso punto.
 */
@Stable
internal class FluidDelivery {
  private val changeVersion = AtomicLong(0L)
  private val wakeup = Channel<Unit>(Channel.CONFLATED)
  private var steppedVersion = -1L

  private fun signalChange() {
    changeVersion.incrementAndGet()
    wakeup.trySend(Unit)
  }

  /** L'ultimo avanzamento detto dalla sorgente, NaN quando il totale non si sa. */
  @Volatile
  private var _progress: Float = Float.NaN
  var progress: Float
    get() = _progress
    set(value) {
      if (_progress.toBits() != value.toBits()) {
        _progress = value
        signalChange()
      }
    }

  /** La consegna è finita (consegnata, rifiutata o caduta). */
  private var _finished: Boolean by mutableStateOf(false)
  var finished: Boolean
    get() = _finished
    set(value) {
      if (_finished != value) {
        _finished = value
        signalChange()
      }
    }

  /** La foto è arrivata fra gli allegati: alla fine la barra si riempie. */
  var delivered: Boolean = false

  /** Quanto si vede la foto: 1 tutta, 0 solo rumore. */
  var reveal: Float by mutableFloatStateOf(1f)
    private set

  /** Il riempimento della barra (0..1), quando l'avanzamento si sa ([segment] è NaN). */
  var bar: Float by mutableFloatStateOf(0f)
    private set

  /** Dove comincia il tratto della barra senza avanzamento (in frazioni della larghezza), o NaN. */
  var segment: Float by mutableFloatStateOf(Float.NaN)
    private set

  /** Quanto si vede la barra. */
  var barAlpha: Float by mutableFloatStateOf(0f)
    private set

  /** Il seme del rumore: cambia [FluidDeliveryLookProfile.BoilHz] volte al secondo (fermo con «Riduci movimento»). */
  var seed: Float by mutableFloatStateOf(0f)
    private set

  private var start = -1L
  private var last = -1L
  private var shown = false
  private var outStart = -1L
  private var revealAtOut = 1f
  private var barAtOut = 0f
  private var segmentAtOut = Float.NaN
  private var barAlphaAtOut = 0f
  private var smoothed = 0f

  /** Vero con «Riduci movimento» quando entrata e avanzamento si sono assestati e non serve girare a vuoto. */
  @Volatile
  internal var settled: Boolean = false
    private set

  /** Vero se è cominciato l'aspetto della consegna (passata l'attesa). */
  val visible: Boolean get() = shown

  /** Sveglia il loop sospeso (es. quando «Riduci movimento» viene spento a consegna in corso). */
  internal fun wake() {
    settled = false
    signalChange()
  }

  /** Sospende finché [progress], [finished] o «Riduci movimento» non cambiano, evitando frame a vuoto a 120 Hz. */
  internal suspend fun awaitChange() {
    while (settled && !finished && changeVersion.get() == steppedVersion) {
      wakeup.receive()
    }
    // Dopo la pausa il primo fotogramma non deve avere un dt pari alla durata della sospensione.
    last = -1L
  }

  /** Attende la conclusione della consegna senza chiedere fotogrammi (usato quando i test disattivano le animazioni infinite). */
  internal suspend fun awaitFinished() {
    while (!finished) {
      wakeup.receive()
    }
  }

  /** Porta lo stato alla fine immediata senza animazione d'uscita. */
  internal fun finishImmediately() {
    settled = false
    reveal = 1f
    barAlpha = 0f
    segment = Float.NaN
    if (delivered) bar = 1f
  }

  /**
   * Un passo dell'orologio, al fotogramma [now] (nanosecondi). Falso quando non c'è più niente da disegnare: la consegna
   * è finita e il rumore se n'è andato (o non è mai cominciato, per una consegna svelta).
   */
  fun step(now: Long, reduced: Boolean): Boolean {
    steppedVersion = changeVersion.get()
    if (start < 0) start = now
    val dt = if (last < 0) 0f else (now - last) / 1e9f
    last = now
    val p = FluidDeliveryLookProfile
    if (finished && outStart < 0) {
      settled = false
      if (!shown) return false
      outStart = now
      revealAtOut = reveal
      barAtOut = if (segment.isNaN()) bar else 0f
      segmentAtOut = segment
      barAlphaAtOut = barAlpha
    }
    if (outStart >= 0) {
      settled = false
      val v = (now - outStart) / 1e6f
      val k = (v / p.OutMillis).coerceIn(0f, 1f)
      reveal = lerp(revealAtOut, 1f, FluidMotion.EaseOut.transform(k))
      if (delivered) {
        // Arrivata: la barra si riempie tutta, poi se ne va col rumore.
        segment = Float.NaN
        bar = lerp(barAtOut, 1f, FluidMotion.EaseOut.transform((v / p.BarFinishMillis).coerceIn(0f, 1f)))
        val fade = ((v - p.BarFinishMillis) / (p.OutMillis - p.BarFinishMillis)).coerceIn(0f, 1f)
        barAlpha = barAlphaAtOut * (1f - FluidMotion.EaseOut.transform(fade))
      } else {
        // Non è arrivata: la barra se ne va com'è.
        if (!segmentAtOut.isNaN()) segment = if (reduced) segmentAtOut else travel((now - start) / 1e6f - p.GraceMillis)
        barAlpha = barAlphaAtOut * (1f - FluidMotion.EaseOut.transform(k))
      }
      if (!reduced) seed = floor((now - start) / 1e9f * p.BoilHz)
      return k < 1f
    }
    val t = (now - start) / 1e6f
    if (t < p.GraceMillis) {
      settled = false
      return true
    }
    shown = true
    val u = t - p.GraceMillis
    val enter = FluidMotion.EaseOut.transform((u / p.InMillis).coerceIn(0f, 1f))
    val fraction = progress
    val known = fraction.isFinite()
    if (known) {
      smoothed += (fraction - smoothed) * (1f - exp(-dt / p.ProgressSmoothingSeconds))
    }
    val settledNow = reduced && !finished && enter >= 1f && (!known || abs(fraction - smoothed) < 0.001f)
    if (settledNow && known) {
      smoothed = fraction
    }
    val target = when {
      reduced -> p.ReducedReveal + (1f - p.ReducedReveal) * (if (known) p.ProgressReach * smoothed else 0f)
      known -> p.ProgressReach * smoothed
      else -> p.CreepReach * (1f - exp(-(u / 1000f) / p.CreepSeconds))
    }
    reveal = lerp(1f, target, enter)
    barAlpha = enter
    if (known) {
      segment = Float.NaN
      bar = smoothed
    } else {
      segment = if (reduced) (1f - p.SegmentShare) / 2f else travel(u)
      bar = 0f
    }
    seed = if (reduced) 0f else floor(u / 1000f * p.BoilHz)
    settled = settledNow
    return true
  }

  /** Il tratto senza avanzamento: entra da sinistra ed esce a destra in [FluidMotion.IndeterminateMillis]. */
  private fun travel(millis: Float): Float {
    val period = FluidMotion.IndeterminateMillis.toFloat()
    val phase = ((millis % period) + period) % period / period
    val share = FluidDeliveryLookProfile.SegmentShare
    return (1f + share) * FluidMotion.EaseInOut.transform(phase) - share
  }

  private fun lerp(a: Float, b: Float, k: Float) = if (k >= 1f) b else a + (b - a) * k
}

/**
 * Fa avanzare [delivery] a ogni fotogramma finché ha qualcosa da disegnare, poi chiama [onDone]. Scrive solo stati che il
 * disegno legge: la cella non si ricompone a ogni fotogramma.
 */
@Composable
internal fun FluidDeliveryClock(delivery: FluidDelivery, reduced: Boolean, onDone: () -> Unit) {
  val reducedNow by rememberUpdatedState(reduced)
  val done by rememberUpdatedState(onDone)
  LaunchedEffect(delivery, reduced) {
    if (!reduced) delivery.wake()
  }
  LaunchedEffect(delivery) {
    val ranToEnd = try {
      runDeliveryClockLoop(delivery) { reducedNow }
      true
    } catch (e: CancellationException) {
      // MG-07 · Nei test UI con autoAdvance=true, InfiniteAnimationPolicy cancella withInfiniteAnimationFrameNanos
      // senza cancellare il Job della composizione: restiamo idle fino a finished e chiamiamo comunque onDone.
      if (!coroutineContext.isActive) throw e
      false
    }
    if (!ranToEnd) {
      delivery.awaitFinished()
      delivery.finishImmediately()
    }
    done()
  }
}

internal suspend fun runDeliveryClockLoop(delivery: FluidDelivery, reduced: () -> Boolean) {
  while (true) {
    val more = withInfiniteAnimationFrameNanos { now -> delivery.step(now, reduced()) }
    if (!more) break
    if (reduced() && delivery.settled) {
      delivery.awaitChange()
    }
  }
}

/**
 * Il disegno della consegna sopra la foto di una cella: il rumore coi colori di [photo] che si scioglie nella foto
 * (Android 13 e poi, lo shader [FluidDeliveryNoise]), o un velo di [placeholder] che si dissolve; sotto, la barra. Nessun
 * layer suo: si registra nel layer della cella, una manciata di operazioni a fotogramma. Lo shader è uno per processo,
 * la foto entra come shader figlio creato una volta per cella.
 */
internal fun Modifier.fluidDeliveryLook(delivery: FluidDelivery, photo: ImageBitmap?, placeholder: Color): Modifier =
  drawWithCache {
    val p = FluidDeliveryLookProfile
    val noise = if (photo != null) FluidDeliveryNoise.shader() else null
    val image = if (noise != null && photo != null) FluidDeliveryNoise.photoShader(photo, size.width, size.height) else null
    // R37 · M-146 · Il controllo di versione sta scritto accanto a `ShaderBrush(noise)`: `RuntimeShader` esiste da Android 13
    // e il lint lo vuole in chiaro (`NewApi`). Era gia' vero per costruzione (`shader()` e' null sotto il 33), ora si legge.
    val brush = if (Build.VERSION.SDK_INT >= 33 && noise != null && image != null) ShaderBrush(noise) else null
    val grain = p.Grain.toPx()
    val barHeight = p.BarHeight.toPx()
    val barLeft = p.BarInset.toPx()
    val barWidth = (size.width - 2f * barLeft).coerceAtLeast(0f)
    val barTop = size.height - p.BarBottom.toPx() - barHeight
    val round = CornerRadius(barHeight / 2f)
    onDrawBehind {
      val reveal = delivery.reveal
      if (reveal < 1f) {
        if (noise != null && image != null && brush != null && Build.VERSION.SDK_INT >= 33) {
          noise.setInputShader("photo", image)
          noise.setFloatUniform("size", size.width, size.height)
          noise.setFloatUniform("reveal", reveal)
          noise.setFloatUniform("grain", grain)
          noise.setFloatUniform("seed", delivery.seed)
          noise.setFloatUniform("vivid", p.Vivid)
          drawRect(brush)
        } else {
          drawRect(placeholder, alpha = (1f - reveal) * p.FallbackVeilAlpha)
        }
      }
      val alpha = delivery.barAlpha
      if (alpha > 0f && barWidth > 0f) {
        drawRoundRect(
          Color.Black, topLeft = Offset(barLeft, barTop), size = Size(barWidth, barHeight), cornerRadius = round,
          alpha = p.TrackAlpha * alpha,
        )
        val segment = delivery.segment
        val from = if (segment.isNaN()) 0f else segment
        val to = if (segment.isNaN()) delivery.bar else segment + p.SegmentShare
        val left = barLeft + from.coerceIn(0f, 1f) * barWidth
        val right = barLeft + to.coerceIn(0f, 1f) * barWidth
        if (right > left) {
          drawRoundRect(
            p.Fill, topLeft = Offset(left, barTop), size = Size(right - left, barHeight), cornerRadius = round,
            alpha = p.FillAlpha * alpha,
          )
        }
      }
    }
  }

/**
 * Il rumore della consegna (R4): ogni grano ([FluidDeliveryLookProfile.Grain]) prende il colore di un punto vicino della
 * foto stessa, scelto a caso e più vicino al suo posto man mano che la foto si scopre, un po' più saturo; e ha una soglia
 * sua (fissa: un grano scoperto resta scoperto) oltre la quale mostra la foto vera, con un bordo morbido. A `reveal` 0 è
 * solo rumore, a 1 solo la foto.
 */
internal object FluidDeliveryNoise {
  private const val Tag = "FluidMedia"

  /** La sorgente AGSL. */
  const val Source: String = """
uniform shader photo;
uniform float2 size;
uniform float reveal;
uniform float grain;
uniform float seed;
uniform float vivid;

float hash12(float2 q) {
  float3 p3 = fract(float3(q.x, q.y, q.x) * 0.1031);
  p3 += dot(p3, p3.yzx + 33.33);
  return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 xy) {
  half4 truth = photo.eval(xy);
  float2 cell = floor(xy / grain);
  float h = hash12(cell);
  float soft = 0.22;
  float k = clamp((reveal * (1.0 + soft) - h) / soft, 0.0, 1.0);
  if (k >= 1.0) {
    return truth;
  }
  float2 key = cell + float2(seed * 7.13, seed * 3.71);
  float2 jitter = float2(hash12(key + 19.19), hash12(key + 47.47)) - 0.5;
  float reach = max(size.x, size.y) * 0.9 * (1.0 - reveal) * (1.0 - reveal);
  float2 near = (cell + 0.5) * grain;
  half4 c = photo.eval(clamp(near + jitter * reach, float2(0.0), size));
  half luma = dot(c.rgb, half3(0.2126, 0.7152, 0.0722));
  half3 rgb = mix(half3(luma), c.rgb, half(vivid)) + half(h - 0.5) * 0.10;
  half4 grainColor = half4(clamp(rgb, half3(0.0), half3(c.a)), c.a);
  half s = half(k * k * (3.0 - 2.0 * k));
  return mix(grainColor, truth, s);
}
"""

  private var made = false
  private var compiled: RuntimeShader? = null

  /**
   * Lo shader, uno per processo (Skia lega il programma all'istanza: uno per cella vorrebbe dire una compilazione per
   * cella), o null sotto Android 13 o se il compilatore lo rifiuta (una riga d'errore, una volta). Dal filo principale.
   */
  fun shader(): RuntimeShader? {
    if (Build.VERSION.SDK_INT < 33) return null
    if (!made) {
      made = true
      compiled = try {
        RuntimeShader(Source)
      } catch (e: Throwable) {
        Log.e(Tag, "Lo shader del rumore della consegna è stato rifiutato: resta la dissolvenza", e)
        null
      }
    }
    return compiled
  }

  /**
   * La foto come shader figlio, messa nella cella come la disegna [dev.antigravity.fluidengine.ui.fluid.FluidAsyncImage]
   * (ritaglio al centro, con gli stessi arrotondamenti di `Modifier.paint`).
   */
  fun photoShader(photo: ImageBitmap, width: Float, height: Float): Shader {
    val bitmap = photo.asAndroidBitmap()
    val scale = maxOf(width / bitmap.width, height / bitmap.height)
    val drawnW = (bitmap.width * scale).roundToInt()
    val drawnH = (bitmap.height * scale).roundToInt()
    val dx = ((width.roundToInt() - drawnW) / 2f).roundToInt()
    val dy = ((height.roundToInt() - drawnH) / 2f).roundToInt()
    return BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
      setLocalMatrix(
        Matrix().apply {
          setScale(drawnW.toFloat() / bitmap.width, drawnH.toFloat() / bitmap.height)
          postTranslate(dx.toFloat(), dy.toFloat())
        },
      )
      if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
  }

  /** Solo per le prove: si ricompila al prossimo uso. */
  internal fun resetForTesting() {
    made = false
    compiled = null
  }
}
