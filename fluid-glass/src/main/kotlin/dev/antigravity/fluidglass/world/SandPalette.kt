package dev.antigravity.fluidglass.world

import dev.antigravity.fluidglass.contract.Step
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * Che cosa c'e' sotto il vetro in ogni passo: `mondi.js`, numero per numero. I colori sono lineari (potenza 2,2).
 * Ordine dei sette colori: sabbia, ombra, strato 1, strato 2, fondo, luce, extra (l'acqua bassa nei luoghi).
 */

internal fun ss(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
internal fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Una sabbia pronta per lo shader: venti numeri e sette colori. */
internal class SandLook(
  val kind: SandKind,
  val pitch: Float = 18f, val angle: Float = -.3f, val wave: Float = 1f,
  val base: Float = 1f, val ring: Float = 1f, val depth: Float = 10f, val step: Float = 8f,
  val elevation: Float = .72f, val titleRing: Float = 50f,
  val lightX: Float = LightX, val lightY: Float = LightY, val lightFromDrop: Float = 0f, val calm: Float = .3f,
  val relief: Float = 0f, val terraces: Float = 0f, val sea: Float = 0f, val gold: Float = 0f,
  /** La sabbia in cui si disegna col dito. Le altre sabbie piane non leggono il disegno, nemmeno mentre il colore nuovo gli passa sopra. */
  val drawable: Boolean = false,
  val colors: FloatArray,
) {
  fun s0() = floatArrayOf(kind.code.toFloat(), pitch, angle, wave)
  fun s1() = floatArrayOf(base, ring, 1.5f, depth)
  fun s2() = floatArrayOf(step, if (drawable) 1f else 0f, elevation, titleRing)
  fun s3() = floatArrayOf(lightX, lightY, lightFromDrop, calm)
  fun s4() = floatArrayOf(relief, terraces, sea, gold)
  fun color(i: Int) = colors.copyOfRange(i * 3, i * 3 + 3)

  companion object { val LightX = -.67f / hypot(.67f, .74f); val LightY = -.74f / hypot(.67f, .74f) }
}

internal object SandPalette {
  private fun lin(vararg hex: Int) = FloatArray(hex.size * 3) { i -> (((hex[i / 3] shr (16 - 8 * (i % 3))) and 255) / 255f).pow(2.2f) }

  private val Opening = SandLook(SandKind.Title, pitch = 17f, angle = -.32f, titleRing = 40f, depth = 9f, step = 7f, elevation = .70f, gold = .55f,
    colors = lin(0xFFEDC6, 0xD9A65A, 0xFFC445, 0xF5822A, 0xB3201C, 0xFFF6DC, 0xFFFFFF))
  private val Shade = SandLook(SandKind.Dune, pitch = 15f, elevation = .66f, base = .78f,
    colors = lin(0xF4AF2B, 0x35205F, 0xF4AF2B, 0xDC8A18, 0xF4AF2B, 0xFFEFB0, 0xFFFFFF))
  private val Teal = SandLook(SandKind.Plain, pitch = 19f, angle = -1.02f, elevation = .68f, gold = .95f,
    colors = lin(0x096C6F, 0x043840, 0xFFC85A, 0xF6E6BE, 0xEE7B34, 0xBFFBEC, 0xFFFFFF))
  private val Pearl = SandLook(SandKind.Plain, pitch = 30f, angle = -.18f, wave = .6f, base = .38f, ring = .9f, depth = 9f, step = 12f, elevation = .66f, drawable = true,
    colors = lin(0xF4EFE8, 0xBDAEA2, 0xFFC445, 0xF06A2B, 0xC42B22, 0xFFFFFF, 0xFFFFFF))
  private val Coral = SandLook(SandKind.Plain, pitch = 25f, angle = -.12f, wave = .4f, base = .75f, ring = .9f, elevation = .58f, gold = .95f,
    colors = lin(0xC0321B, 0x6E1019, 0xFFC35C, 0xFFE7BE, 0x7C1433, 0xFFC39A, 0xFFFFFF))
  private val Night = SandLook(SandKind.Plain, pitch = 14f, angle = -.32f, elevation = .42f,
    colors = lin(0x28262E, 0x0A0A0F, 0x1B1A1F, 0x1B1A1F, 0x1B1A1F, 0xFFE2BE, 0xFFFFFF))
  private val Cream = SandLook(SandKind.Plain, pitch = 20f, angle = -.24f, wave = .9f, base = .42f, ring = .75f,
    colors = lin(0xFFF0CF, 0xE2AC5C, 0xFFC445, 0xF5822A, 0xB3201C, 0xFFFFFF, 0xFFFFFF))

  fun kindOf(step: Step): SandKind = when (step) {
    Step.Drop -> SandKind.Title
    Step.Sun -> SandKind.Clock
    Step.Shade -> SandKind.Dune
    else -> SandKind.Plain
  }

  /** I vetri di quel passo: fin dove girano i solchi, in dp (sul tablet sdraiato si allargano di 1,2). */
  fun ringOf(step: Step): Float = when (step) {
    Step.Drop -> 44f; Step.Sun -> 0f; Step.Shade -> 24f; Step.Split -> 52f; Step.Draw -> 34f
    Step.Throw -> 48f; Step.Place -> 40f; Step.Collect -> 46f; Step.Engine -> 0f
  }

  fun look(step: Step, hour: Float): SandLook = when (step) {
    Step.Drop -> Opening
    Step.Sun -> SandLook(SandKind.Clock, pitch = 16f, depth = 12f, step = 13f, elevation = .66f, lightFromDrop = 1f, calm = .12f, colors = hourColors(hour))
    Step.Shade -> Shade
    Step.Split -> Teal
    Step.Draw -> Pearl
    Step.Throw -> Coral
    Step.Place -> Night
    Step.Collect -> groundLight(hour).let { (x, y, much) ->
      SandLook(SandKind.Plain, pitch = 20f, angle = -.24f, wave = .9f, base = .7f * much, ring = much, elevation = .62f, lightX = x, lightY = y, colors = hourColors(hour))
    }
    Step.Engine -> Cream
  }

  // --- le ore

  private val hours = floatArrayOf(0f, 4.2f, 5.5f, 6.4f, 7.4f, 8.7f, 10.2f, 12f, 14.6f, 16.4f, 17.8f, 19f, 20.2f, 21.4f, 24f)
  private val hourTable = arrayOf(
    lin(0x143240, 0x081A24, 0x1D4A58, 0x2F6A70, 0xF6E3B4, 0x9FC4D8), lin(0x17384A, 0x0A1E2C, 0x28566A, 0x6B5C80, 0xFFDFA6, 0xA9C0E0),
    lin(0xB4535B, 0x5E1F42, 0xD97059, 0xF39A6B, 0xFFE7B4, 0xFFC2A0), lin(0xEE845E, 0xA83C3E, 0xDE5539, 0xB32C38, 0xFFEDC4, 0xFFD0A4),
    lin(0xF6A266, 0xBF5632, 0xE8652F, 0xC23228, 0xFFF3D2, 0xFFE0B0), lin(0xFFBE55, 0xCC7A1E, 0xFF9A2C, 0xEC5F22, 0xB4231B, 0xFFF0C8),
    lin(0xFFE2A0, 0xDE9A40, 0xFFC445, 0xFB8A2E, 0xDF3B1C, 0xFFF6DC), lin(0xFFF6E4, 0xD8BC98, 0xFFD98C, 0xF9A13A, 0xDD3A1C, 0xFFFFFF),
    lin(0xFFEBB8, 0xDFA24A, 0xFFC445, 0xF08A22, 0x0D6C7A, 0xFFFBEA), lin(0xFFD067, 0xCF7F22, 0xFBA92E, 0xE06A1E, 0x0D6C7A, 0xFFF0C8),
    lin(0xEF7436, 0x9E3030, 0xD2422C, 0x8E2140, 0xFFE6AE, 0xFFC890), lin(0xC2413A, 0x651A38, 0x8E2442, 0x5B1840, 0xFFD79A, 0xFFAE86),
    lin(0x4C2350, 0x200F30, 0x6B2C5C, 0xA5475E, 0xFFD79A, 0xD8A0C8), lin(0x17344A, 0x091B28, 0x244E62, 0x3E6F78, 0xF6E3B4, 0xA8C4DC),
    lin(0x143240, 0x081A24, 0x1D4A58, 0x2F6A70, 0xF6E3B4, 0x9FC4D8),
  )

  fun wrap(hour: Float): Float = ((hour % 24f) + 24f) % 24f

  /** I colori di quell'ora. La sabbia attraversa in fretta la fascia dove nessuna scritta arriva a 4,5:1 (design 5.3). */
  fun hourColors(hour: Float): FloatArray {
    val h = wrap(hour)
    var i = 0
    while (i < hours.size - 2 && hours[i + 1] <= h) i++
    val t = ss(0f, 1f, (h - hours[i]) / (hours[i + 1] - hours[i]))
    val a = hourTable[i]; val b = hourTable[i + 1]
    val c = FloatArray(21) { k -> if (k < 18) mix(a[k], b[k], t) else 1f }
    val y = .2126f * c[0] + .7152f * c[1] + .0722f * c[2]
    if (y > .10f && y < .36f) {
      val n = when {
        y < .195f -> mix(.10f, .148f, (y - .10f) / .095f)
        y < .215f -> mix(.148f, .285f, (y - .195f) / .02f)
        else -> mix(.285f, .36f, (y - .215f) / .145f)
      }
      for (k in 0..2) c[k] *= n / y
      for (k in 3..5) c[k] *= min(1f, n / y)
    }
    return c
  }

  /** Alba e tramonto, e mezze larghezze in ore: dove le ombre cominciano a sbiadire, e dove la luce cambia lato. */
  private const val Dawn = 5.4f
  private const val Sunset = 19.8f
  private const val Twilight = .9f
  private const val Turning = .25f
  /** Quanto resta dei solchi nel mezzo del crepuscolo. */
  private const val Dim = .18f

  fun isDay(hour: Float): Boolean = wrap(hour).let { it > Dawn && it < Sunset }

  /** Da dove viene la luce: gira da sinistra a destra passando in alto. Il vettore e' di lunghezza uno. */
  fun hourLight(hour: Float): Pair<Float, Float> {
    val h = wrap(hour)
    val t = if (isDay(h)) (h - 5.4f) / 14.4f else ((if (h < 5.4f) h + 24f else h) - 19.8f) / 9.6f
    val a = PI.toFloat() * (1f - t)
    val x = cos(a); val y = -sin(a) * .8f - .25f; val l = hypot(x, y)
    return x / l to y / l
  }

  /**
   * La luce sulla sabbia attorno al luogo raccolto: da dove viene, e quanto sono fondi i solchi. Al tramonto il sole e' a destra e la luna a sinistra, e
   * passando dall'uno all'altra le ombre dei solchi giravano di netto. Come fa il crepuscolo: avvicinandosi al confine le ombre sbiadiscono, e
   * dall'altra parte tornano dal lato nuovo. In mezzo la luce passa in alto, quando quasi non si vede.
   */
  fun groundLight(hour: Float): Triple<Float, Float, Float> {
    val h = wrap(hour); val from = if (h < 12.6f) h - Dawn else h - Sunset
    val much = mix(Dim, 1f, ss(Turning, Twilight, abs(from)))
    if (abs(from) >= Turning) return hourLight(h).let { (x, y) -> Triple(x, y, much) }
    // Dal lato che lascia a quello che prende, passando in alto: ai due capi e' la luce di sempre.
    val edge = if (h < 12.6f) Dawn else Sunset
    val (ax, ay) = hourLight(edge - Turning); val (bx, by) = hourLight(edge + Turning); val t = ss(-Turning, Turning, from)
    val x = mix(ax, bx, t); val y = mix(ay, by, t) - .8f * sin(PI.toFloat() * t); val l = hypot(x, y)
    return Triple(x / l, y / l, much)
  }

  private fun hourElevation(hour: Float): Float =
    if (isDay(hour)) .27f + .52f * sin(PI.toFloat() * (wrap(hour) - 5.4f) / 14.4f) else .46f

  // --- i luoghi

  /** @param landscape sul tablet sdraiato il rilievo e' piu' alto e i gradini piu' fitti. */
  fun placeLook(place: SandPlace, hour: Float, landscape: Boolean): SandLook {
    val h = wrap(hour); val day = isDay(h)
    val warm = if (day) abs((h - 5.4f) / 14.4f * 2f - 1f).pow(3) else 0f
    val m = if (day) floatArrayOf(1f, mix(1.03f, .70f, warm), mix(1.05f, .42f, warm)) else floatArrayOf(.13f, .21f, .40f)
    val n = if (day) floatArrayOf(1f, mix(1f, .66f, warm), mix(1f, .92f, warm)) else floatArrayOf(.12f, .18f, .36f)
    val src = placeColors.getValue(place)
    val (x, y) = hourLight(h)
    return SandLook(SandKind.Place, pitch = 15f, elevation = hourElevation(h), lightX = x, lightY = y,
      relief = place.relief * (if (landscape) 1.4f else 1f), terraces = place.terraces * (if (landscape) 1.2f else 1f), sea = place.sea,
      colors = FloatArray(21) { k -> src[k] * (if (k / 3 == 1) n else m)[k % 3] })
  }

  /** Il colore del velo sotto le scritte di un luogo: quello della sua ombra, in sRGB. */
  fun veil(place: SandPlace, hour: Float): FloatArray {
    val k = if (isDay(hour)) .16f else .04f
    return FloatArray(3) { (placeColors.getValue(place)[3 + it] * k).pow(1f / 2.2f) }
  }

  private val placeColors = mapOf(
    SandPlace.Dune to lin(0xF7A63C, 0x7C3350, 0xFFC04A, 0xFFE09A, 0x0E7FA8, 0xFFF3D0, 0x12B5B0),
    SandPlace.Crater to lin(0x9C2F33, 0x3A1030, 0xE2603A, 0xFFC792, 0x0E9AA2, 0xFFE0C0, 0x27CDBB),
    SandPlace.Coast to lin(0xFFE9BE, 0xB0684A, 0xF6B56E, 0xD9542F, 0x0B6C96, 0xFFF6DC, 0x18B2B6),
  )
}

/** I tre luoghi. [key] e' quello della Regia e della ripresa. */
internal enum class SandPlace(val key: String, val relief: Float, val terraces: Float, val sea: Float) {
  Dune("duna", 78f, 0f, 0f), Crater("cratere", 104f, 11f, .2f), Coast("costa", 96f, 10f, .3f);

  companion object { fun of(key: String): SandPlace = entries.firstOrNull { it.key == key } ?: Crater }
}

/** Quale ora si legge, con quali cifre e quanto sono larghe (`Campi.tempi`). */
internal class ClockFace(hour: Float) {
  private val h = SandPalette.wrap(hour)
  private val now = floor(h).toInt()
  private val next = (now + 1) % 24
  val blend: Float = ss(.66f, 1f, h - now)
  val tensNow = now / 10; val tensNext = next / 10; val unitsNow = now % 10; val unitsNext = next % 10
  val tensWidth = mix(width(tensNow), width(tensNext), blend)
  val unitsWidth = mix(width(unitsNow), width(unitsNext), blend)

  private fun width(d: Int): Float = (SandDigits[d].right - SandDigits[d].left) * 210f / max(1f, SandDigits[8].bottom - SandDigits[8].top)
}
