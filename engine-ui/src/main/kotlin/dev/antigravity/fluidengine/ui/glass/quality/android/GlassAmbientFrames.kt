package dev.antigravity.fluidengine.ui.glass.quality.android

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLongArray
import kotlin.math.abs

/**
 * F7.38b (C8b) · **I fotogrammi che uno sfondo vivo chiede da solo.** Lo sfondo vivo di una pagina ferma avanza 30 volte al
 * secondo e il vetro lo rilegge 10 volte (F7.38): il rilevatore del moto della finestra ([WindowFrames]) li vedeva come un
 * moto, e la politica votava quei fotogrammi come se la pagina si muovesse. I passi del vetro sono pesanti apposta (un
 * fotogramma suo, che non sposta niente di visibile) e arrivano spesso tardi: sul Tab S9, a pagina ferma su «Aurora», il
 * vetro scendeva da Pieno a Ridotto in 35 s e a Protetto in 56 s (R10, tablet-B).
 *
 * L'orologio dello sfondo segna qui l'ora di ogni fotogramma che chiede (l'ora del `Choreographer`, cioè il
 * `VSYNC_TIMESTAMP` delle metriche di quel fotogramma); l'ascolto dei fotogrammi la confronta. Gli ultimi [Size] passi
 * bastano: le metriche arrivano decine di millisecondi dopo il fotogramma.
 *
 * Scrive il filo principale, legge il filo delle metriche: un anello di `long` atomici, senza lock né allocazioni.
 */
internal class GlassAmbientFrames {
  private val times = AtomicLongArray(Size)
  private val next = AtomicInteger()

  /** Quanti passi sono stati segnati (per le prove). */
  val marks: Int get() = next.get()

  /** Il fotogramma dell'ora [frameTimeNanos] l'ha chiesto uno sfondo vivo. */
  fun mark(frameTimeNanos: Long) {
    times.set(next.getAndIncrement() and (Size - 1), frameTimeNanos)
  }

  /** Il fotogramma del vsync [vsync] l'ha chiesto uno sfondo vivo (entro [SlackNs]). */
  fun contains(vsync: Long): Boolean {
    if (vsync <= 0L) return false
    for (i in 0 until Size) {
      val at = times.get(i)
      if (at != 0L && abs(at - vsync) <= SlackNs) return true
    }
    return false
  }

  companion object {
    /** Quanti passi si ricordano (una potenza di due). */
    const val Size: Int = 16

    /** La tolleranza del confronto: meno di un periodo a 120 Hz, così il fotogramma accanto non si confonde. */
    const val SlackNs: Long = 1_000_000L
  }
}
