// P-78 · Il livello della voce da un flusso PCM, porta di audio.ts e voiceDriver.ts (web) e di VoiceMeter.swift (iOS) di
// Voice Glow, Libraries.dev, commit 9194b0e215390773abbc753da506b35a081ad501. Copyright (c) 2026 Jakub Antalik, licenza
// MIT: testo completo e note in LICENSES/LibrariesDev-VoiceGlow.md. Restano la finestra di 1024 campioni, il guadagno
// di base 5, `sensitivity` 3,1, la soglia con la saturazione morbida e l'inviluppo a una costante di tempo.
package dev.antigravity.fluidengine.aiui.voice

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * P-78 · Il livello della voce (0–1) da fotogrammi PCM a 16 bit, mono, alla frequenza [sampleRate]. L'engine non apre il
 * microfono: lo apre l'app (un `AudioRecord` alla volta, deciso dall'app) e passa qui ciò che legge con [write].
 *
 * Come l'analizzatore dell'originale, a ogni passo di un sessantesimo di secondo dell'audio misura l'RMS degli ultimi
 * 1024 campioni (zeri prima che l'audio arrivi, come un `AnalyserNode` appena collegato) e lo moltiplica per 5 e per
 * [sensitivity]: è [drive], il livello grezzo. Poi la soglia [threshold] con
 * la saturazione morbida e l'inviluppo con [attackMillis] e [releaseMillis], costanti di tempo: è [level]. Il tempo è
 * quello dell'audio, non dell'orologio: due flussi uguali danno gli stessi numeri.
 *
 * - Al fascio ([FluidDictationGlow], [rememberFluidDictationGlowHalo]) si passa `{ meter.drive }` con lo stile di serie:
 *   soglia e inviluppo li fa il fascio, con gli stessi numeri, come nell'originale con un microfono.
 * - Altrove (la Perla in ascolto, un indicatore) basta `{ meter.level }`.
 *
 * [write] va chiamata da un filo solo (di solito quello che legge il microfono); [rms], [drive] e [level] si leggono da
 * qualunque filo, anche nel disegno. Nessuna allocazione dopo la costruzione.
 */
class FluidVoiceMeter(
  val sampleRate: Int,
  val sensitivity: Float = 3.1f,
  val threshold: Float = .015f,
  val attackMillis: Int = 325,
  val releaseMillis: Int = 860,
) {
  init {
    require(sampleRate > 0) { "sampleRate deve essere positiva: $sampleRate" }
  }

  private val window = FloatArray(Window)
  private var next = 0
  private var pending = 0
  private val step = max(1, sampleRate / StepsPerSecond)
  private val gain = sensitivity.finiteOr(3.1f).coerceAtLeast(0f) * BaseGain
  private val gate = threshold.finiteOr(.015f).coerceIn(0f, .95f)
  private val attack = attackMillis.coerceAtLeast(0) / 1000.0
  private val release = releaseMillis.coerceAtLeast(0) / 1000.0
  private var envelope = 0.0

  /** L'RMS degli ultimi 1024 campioni, fra 0 e 1, prima di ogni guadagno. Prima dell'audio la finestra è di zeri. */
  @Volatile var rms: Float = 0f
    private set

  /** `rms × 5 × sensitivity`, limitato a 1: il livello grezzo che il fascio aspetta. */
  @Volatile var drive: Float = 0f
    private set

  /** Il livello dopo soglia, saturazione e inviluppo, fra 0 e 1. */
  @Volatile var level: Float = 0f
    private set

  /** Aggiunge [length] campioni di [pcm] da [offset]. Un blocco lungo si misura a passi di un sessantesimo di secondo. */
  fun write(pcm: ShortArray, offset: Int = 0, length: Int = pcm.size - offset) {
    require(offset >= 0 && length >= 0 && offset + length <= pcm.size) { "blocco fuori dall'array: $offset+$length/${pcm.size}" }
    for (i in offset until offset + length) {
      window[next] = pcm[i] / 32768f
      next = (next + 1) % Window
      if (++pending == step) {
        measure(pending)
        pending = 0
      }
    }
  }

  /** Torna al silenzio: finestra vuota, livello zero. */
  fun reset() {
    window.fill(0f)
    next = 0
    pending = 0
    envelope = 0.0
    rms = 0f
    drive = 0f
    level = 0f
  }

  private fun measure(samples: Int) {
    // `readAnalyser` dell'originale: la somma dei quadrati diviso la lunghezza della finestra, sempre 1024.
    var sum = 0.0
    for (v in window) sum += v.toDouble() * v
    val now = sqrt(sum / Window)
    val raw = now * gain
    envelope = voiceFollow(envelope, voiceShape(raw, gate.toDouble()), samples.toDouble() / sampleRate, attack, release)
    rms = now.toFloat()
    drive = min(1.0, raw).toFloat()
    level = envelope.toFloat()
  }

  internal companion object {
    /** La finestra dell'analizzatore dell'originale (`fftSize`). */
    const val Window = 1024

    /** Il guadagno di base prima di `sensitivity`: un microfono a distanza di voce dà un RMS fra 0,03 e 0,2. */
    const val BaseGain = 5f

    /** I passi di misura al secondo d'audio: quelli del disegno dell'originale. */
    const val StepsPerSecond = 60
  }
}

private fun Float.finiteOr(default: Float) = if (isFinite()) this else default

/** La soglia, poi la saturazione morbida: un grido si arrotonda invece di tagliarsi. `shape` dell'originale. Pura. */
internal fun voiceShape(raw: Double, threshold: Double): Double {
  if (!(raw > threshold)) return 0.0
  val t = (raw - threshold) / max(.001, 1 - threshold)
  return ((1 - exp(-3 * t)) / (1 - exp(-3.0))).coerceIn(0.0, 1.0)
}

/** Il filtro a un polo: sale con [attack], scende con [release], secondi. `follow` dell'originale. Pura. */
internal fun voiceFollow(previous: Double, target: Double, dt: Double, attack: Double, release: Double): Double {
  val tau = if (target > previous) attack else release
  val a = 1 - exp(-dt / max(.001, tau))
  return previous + (target - previous) * a
}
