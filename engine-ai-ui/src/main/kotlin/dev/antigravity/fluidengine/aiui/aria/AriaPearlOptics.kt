package dev.antigravity.fluidengine.aiui.aria

import kotlin.math.max
import kotlin.math.sin

// La Perla: i numeri della materia. Kotlin puro, come la simulazione: il banco del vetro e le prove leggono da qui gli
// stessi uniform che il telefono disegna.

/**
 * I colori di Aria, tre toni che scorrono dentro la goccia. Sono l'identità di Aria, non il tema dell'app: la Perla ha
 * lo stesso colore in ogni app, perché sembri una cosa sua e non un pezzo dell'app in cui si trova.
 *
 * **Aurora** (blu, viola e un filo d'acqua) è la scelta di Alessio del 29 novembre 2026: fra i quattro del prototipo è
 * l'unico che su una pagina chiara stacca dal fondo almeno 3:1 (la soglia per un disegno che non è testo).
 */
internal object AriaPearlPalette {
  /** Aurora: `#3457FF`, `#8B5CFF`, `#3FD9F2`, come terne da 0 a 1. */
  val Aurora: FloatArray = floatArrayOf(
    0x34 / 255f, 0x57 / 255f, 0xFF / 255f,
    0x8B / 255f, 0x5C / 255f, 0xFF / 255f,
    0x3F / 255f, 0xD9 / 255f, 0xF2 / 255f,
  )

  /** I tre toni dell'errore: `#D93A4A`, `#FF6B5E`, `#FF9A7A`. */
  val Error: FloatArray = floatArrayOf(
    0xD9 / 255f, 0x3A / 255f, 0x4A / 255f,
    0xFF / 255f, 0x6B / 255f, 0x5E / 255f,
    0xFF / 255f, 0x9A / 255f, 0x7A / 255f,
  )

  /** I nove numeri dei tre toni con l'errore a [error] (0 = Aurora, 1 = rosso), scritti in [out]. */
  fun mix(error: Float, out: FloatArray) {
    val e = if (error < 0f) 0f else if (error > 1f) 1f else error
    for (i in 0 until 9) out[i] = Aurora[i] + (Error[i] - Aurora[i]) * e
  }
}

/**
 * L'ottica della Perla a una misura: cambia con il lato, in dp. Da piccola meno lente e meno dettagli, più tinta e
 * niente alone; da grande tutti i dettagli e la frangia di colore. Sono i numeri del prototipo (`ottica(lato)`).
 */
internal class AriaPearlOptics {
  /** La fascia del bordo dove il vetro curva, in unità. */
  var bevel: Float = 0.5f; private set

  /** La curva della fascia: più alto, più piatto al centro. */
  var dome: Float = 1.3f; private set

  /** Quanto la lente sposta lo sfondo sul bordo, in unità. */
  var refraction: Float = 0.25f; private set

  /** L'ingrandimento verso il centro di ogni pezzo. */
  var magnify: Float = 0.07f; private set

  /** La frangia di colore della lente: zero sotto il 75% della scala delle misure (circa 85 dp). */
  var dispersion: Float = 0f; private set

  /** La luce propria della goccia sul buio. */
  var emission: Float = 0.35f; private set

  /** Quanto si vede quello che la goccia posa fuori da sé (`FluidAriaShadow`): 0,3 da piccola, 1 da grande. */
  var shadow: Float = 0.6f; private set

  /** Quanto sono ricche le luci: 0,3 da piccola, 1 da grande. */
  var detail: Float = 0.6f; private set

  /** Lo spessore del filo di luce, in pixel a densità 1 (vedi [filoPixels]). */
  var filoWidth: Float = 1.4f; private set

  /** La forza del filo di luce. */
  var filo: Float = 0.9f; private set

  /** Quanto entra nella goccia l'alone dietro il filo, in unità. */
  var alone: Float = 0.12f; private set

  /** Quanto si vede l'alone fuori: zero fino a 26 dp, pieno da 66. */
  var glow: Float = 0.5f; private set

  /** Imposta l'ottica per un segno di lato [sideDp]. */
  fun set(sideDp: Float): AriaPearlOptics {
    val f = smooth((sideDp - 22f) / (120f - 22f))
    bevel = lerp(0.62f, 0.44f, f)
    dome = lerp(1.2f, 1.5f, f)
    refraction = lerp(0.2f, 0.32f, f)
    magnify = lerp(0.05f, 0.1f, f)
    dispersion = if (f > 0.75f) 0.14f else 0f
    emission = lerp(0.4f, 0.32f, f)
    shadow = lerp(0.3f, 1f, f)
    detail = lerp(0.3f, 1f, f)
    filoWidth = lerp(1.15f, 1.7f, f)
    filo = lerp(0.85f, 0.95f, f)
    alone = lerp(0.16f, 0.085f, f)
    glow = smooth((sideDp - 26f) / 40f)
    return this
  }

  companion object {
    /**
     * Lo spessore del filo in pixel alla densità [density]: tre quarti di [width] per unità di densità (circa 1,3 dp da
     * grande), e mai sotto [width] pixel, perché a densità bassa un filo più sottile di un pixel sparisce.
     */
    fun filoPixels(width: Float, density: Float): Float = width * max(1f, density * 0.75f)

    /**
     * La direzione della luce al tempo [time], scritta in [out] (x, y; già di lunghezza 1). La luce viene dall'alto a
     * sinistra e si sposta piano: è per questo che il riflesso non sta mai fermo mentre la Perla si muove.
     */
    fun light(time: Float, out: FloatArray) {
      val x = -0.56f + 0.16f * sin(time * 0.31f)
      val y = -0.83f + 0.06f * sin(time * 0.23f + 1f)
      val len = kotlin.math.sqrt(x * x + y * y)
      out[0] = x / len
      out[1] = y / len
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smooth(t: Float): Float {
      val x = if (t < 0f) 0f else if (t > 1f) 1f else t
      return x * x * (3f - 2f * x)
    }
  }
}
