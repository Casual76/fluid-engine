package dev.antigravity.fluidglass.world

import kotlin.math.max
import kotlin.math.sqrt

/**
 * Scende di risoluzione se la scheda grafica non tiene il ritmo dello schermo. Decide **una volta sola**, sul primo secondo di movimento vero, e poi
 * non cambia piu'. [SandWorld] applica la scelta al passaggio dopo, sotto il fronte: a meta' di un passo la sabbia non cambia mai aspetto.
 *
 * Guarda ogni quanto escono i fotogrammi, non `GPU_DURATION`: quello conta anche le attese, e sullo stesso dispositivo la stessa scena va da 6 a 15 ms.
 *
 * @param refreshHz la frequenza dello schermo in questo momento. Letta quando si decide, cosi' un telefono passato a 60 non sembra lento.
 * @param known la scelta di un avvio precedente: se c'e', non si misura niente. @param onDecision la scelta appena presa, per ricordarla.
 */
class SandPace(private val refreshHz: () -> Float, known: Float? = null, private val onDecision: (Float) -> Unit = {}) {
  /** La risoluzione scelta; nulla finche' non si e' deciso. */
  @Volatile var scale: Float? = known
    private set

  private val steps = FloatArray(MaxFrames)
  private var count = 0
  private var moving = 0f
  private var last = 0L

  /** Un fotogramma disegnato all'istante [nanos], alla risoluzione [now]. Vero se proprio adesso si e' scelto di scendere. */
  fun frame(nanos: Long, now: Float): Boolean {
    if (scale != null) return false
    val step = (nanos - last) / 1e6f
    val first = last == 0L
    last = nanos
    if (first || step <= 0f || step > PauseMs) return false
    moving += step
    // L'inizio non conta: si compilano i programmi e la scheda sta ancora accelerando.
    if (moving < WarmMs) return false
    steps[count++] = step
    if (moving < WarmMs + JudgeMs && count < MaxFrames) return false
    val picked = pick(steps.copyOf(count), 1000f / refreshHz().let { if (it >= 24f) it else 60f }, now)
    if (picked == null) { restart(); return false }
    scale = picked
    onDecision(picked)
    return picked < now
  }

  /** Un fotogramma che non dice niente (si stava compilando): il prossimo riparte da qui. */
  fun skip() { last = 0L }

  private fun restart() { count = 0; moving = 0f; last = 0L }

  companion object {
    private const val PauseMs = 250f
    private const val WarmMs = 400f
    private const val JudgeMs = 1000f
    private const val MaxFrames = 400
    /** Fin qui e' il solito fotogramma perso ogni tanto: sul Tab S9 e sull'S25 non si arriva a 1,01. */
    private const val Late = 1.15f
    /** Dopo la discesa la sabbia deve lasciare un quinto del tempo al vetro e al resto. */
    private const val Room = .8f

    /**
     * La risoluzione giusta per questi intervalli in millisecondi, con lo schermo che ne chiede uno ogni [period]; nulla se il movimento vero e'
     * troppo poco per dirlo. Il dito che si ferma lascia un buco: gli intervalli molto piu' lunghi di quello tipico non contano.
     *
     * Se la scheda e' il freno, l'intervallo medio e' il suo lavoro, e il lavoro va con i pixel: il quadrato della risoluzione.
     */
    internal fun pick(steps: FloatArray, period: Float, now: Float): Float? {
      if (steps.isEmpty()) return null
      val typical = steps.sorted()[steps.size / 2]
      val real = steps.filter { it <= 3f * max(typical, period) }
      if (real.sum() < JudgeMs / 2f) return null
      val ratio = real.average().toFloat() / period
      if (ratio <= Late) return now
      val wanted = now * sqrt(Room / ratio)
      return if (now > .75f && wanted >= .70f) .75f else minOf(now, .5f)
    }
  }
}
