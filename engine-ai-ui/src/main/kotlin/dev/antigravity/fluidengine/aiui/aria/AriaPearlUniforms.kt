package dev.antigravity.fluidengine.aiui.aria

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * I numeri che i due shader della Perla leggono, calcolati in un posto solo dalla simulazione e dall'ottica: li usa il
 * pittore sul telefono, li usano le prove, e li scrive il banco per ridisegnare le stesse pose sul PC. Kotlin puro.
 *
 * Gli array sono quelli degli uniform, nello stesso ordine: [pieces] è `uPc` (centro e mezzo lato), [shapes] è `uPr`
 * (raggio, fusione, foro, luce), [turns] è `uRot` (coseno e seno). Non alloca: [fill] gira a ogni fotogramma.
 */
internal class AriaPearlUniforms {
  val pieces: FloatArray = FloatArray(AriaPieces * 4)
  val shapes: FloatArray = FloatArray(AriaPieces * 4)
  val turns: FloatArray = FloatArray(AriaPieces * 2)

  /** Le tre onde del bordo: `uW2`, `uW3`, `uW4`, due numeri l'una. */
  val waves: FloatArray = FloatArray(6)

  /** I tre toni: `uCA`, `uCB`, `uCC`. */
  val tones: FloatArray = FloatArray(9)

  /** La direzione della luce, `uLight`. */
  val light: FloatArray = FloatArray(2)

  /** Il riquadro dei pezzi in unità (sinistra, alto, destra, basso): `uBox` della lente, e il rettangolo da disegnare. */
  val box: FloatArray = FloatArray(4)

  /** Falso se non c'è nessun pezzo da disegnare. */
  var visible: Boolean = false; private set

  var flow: Float = 0f; private set
  var lum: Float = 0f; private set
  var bevel: Float = 0f; private set
  var dome: Float = 0f; private set
  var tint: Float = 0f; private set
  var emission: Float = 0f; private set
  var glow: Float = 0f; private set

  /** L'ombra stretta al bordo, il velo largo e la luce che passa: `uContact`, `uVeil`, `uCast`. */
  var contact: Float = 0f; private set
  var veil: Float = 0f; private set
  var cast: Float = 0f; private set
  var detail: Float = 0f; private set
  var filoWidth: Float = 0f; private set
  var filo: Float = 0f; private set
  var alone: Float = 0f; private set

  /** Quanto sono bianchi e pieni i pezzi accesi: `uSolid` (uno in «finito» da piccola, zero altrove). */
  var solid: Float = 0f; private set
  var refraction: Float = 0f; private set
  var magnify: Float = 0f; private set
  var dispersion: Float = 0f; private set

  /** Lo scossone orizzontale, in unità: sposta il centro del disegno. */
  var shake: Float = 0f; private set

  /** Quanto esce dal riquadro dei pezzi ciò che si disegna fuori dalla sagoma (ombra e alone), in unità. */
  var reach: Float = 0f; private set

  /**
   * Calcola tutto per questo fotogramma.
   *
   * @param density la densità dello schermo, per lo spessore del filo in pixel.
   * @param backdropLum quanto è chiaro ciò che sta dietro, da 0 a 1 (il lato del tema).
   * @param contactScale, veilScale, castScale, glowScale i quattro numeri di `FluidAriaShadow`: l'ombra stretta al
   *   bordo, il velo largo, la luce che passa attraverso la goccia, l'alone.
   * @param dense vero con «Riduci trasparenza» o col contrasto alto: la tinta copre quasi tutto.
   */
  fun fill(
    sim: AriaPearlSim,
    optics: AriaPearlOptics,
    density: Float,
    backdropLum: Float,
    contactScale: Float,
    veilScale: Float,
    castScale: Float,
    glowScale: Float,
    dense: Boolean,
  ) {
    val p = sim.p
    for (i in 0 until AriaPieces) {
      val b = i * AriaChannels
      val o = i * 4
      pieces[o] = p[b + AriaX]
      pieces[o + 1] = p[b + AriaY]
      pieces[o + 2] = p[b + AriaHalfW]
      pieces[o + 3] = p[b + AriaHalfH]
      shapes[o] = p[b + AriaRadius]
      shapes[o + 1] = p[b + AriaBlend]
      shapes[o + 2] = p[b + AriaHole]
      shapes[o + 3] = p[b + AriaLight]
      val rotation = p[b + AriaRotation]
      if (rotation == 0f) {
        turns[i * 2] = 1f
        turns[i * 2 + 1] = 0f
      } else {
        turns[i * 2] = cos(rotation)
        turns[i * 2 + 1] = sin(rotation)
      }
    }
    waves[0] = sim.wave2 * cos(sim.phase2)
    waves[1] = -sim.wave2 * sin(sim.phase2)
    waves[2] = sim.wave3 * cos(sim.phase3)
    waves[3] = -sim.wave3 * sin(sim.phase3)
    waves[4] = sim.wave4 * cos(sim.phase4)
    waves[5] = -sim.wave4 * sin(sim.phase4)
    AriaPearlPalette.mix(sim.error, tones)
    AriaPearlOptics.light(sim.time, light)
    flow = sim.flow
    lum = min(1f, max(0f, backdropLum))
    bevel = optics.bevel
    dome = optics.dome
    tint = if (dense) max(sim.tint, DenseTint) else sim.tint
    emission = optics.emission * (1f - 0.6f * sim.error)
    glow = sim.glow * optics.glow * 0.55f * max(0f, glowScale)
    contact = optics.shadow * max(0f, contactScale)
    veil = optics.shadow * max(0f, veilScale)
    cast = optics.shadow * max(0f, castScale)
    detail = optics.detail
    filoWidth = AriaPearlOptics.filoPixels(optics.filoWidth, density)
    filo = optics.filo
    alone = optics.alone
    solid = min(1f, max(0f, sim.white))
    refraction = optics.refraction
    magnify = optics.magnify
    dispersion = optics.dispersion
    shake = sim.shake
    // Un pezzo acceso ha il suo alone anche dove l'alone di tutta la goccia è spento (da piccola).
    var lamp = 0f
    for (i in 0 until AriaPieces) lamp = max(lamp, shapes[i * 4 + 3])
    reach = if (glow > 0.002f || cast > 0.002f || veil > 0.002f) WideReach
    else if (lamp > 0.02f) LampReach
    else if (contact > 0.002f) ContactReach
    else EdgeReach
    visible = sim.bounds(box)
  }

  companion object {
    /** La tinta al centro con «Riduci trasparenza» o col contrasto alto. */
    const val DenseTint: Float = 0.92f

    /** Fin dove arrivano l'alone, il velo e la luce che passa, in unità: oltre sono sotto il 5% (lo shader taglia a 0,75). */
    const val WideReach: Float = 0.62f

    /** Fin dove arriva l'alone di un pezzo acceso. */
    const val LampReach: Float = 0.36f

    /** Fin dove arriva l'ombra stretta al bordo. */
    const val ContactReach: Float = 0.14f

    /** Senza ombra né alone resta solo il bordo sfumato di un pixel. */
    const val EdgeReach: Float = 0.04f
  }
}
