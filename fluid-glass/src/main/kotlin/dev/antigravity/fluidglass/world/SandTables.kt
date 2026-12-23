package dev.antigravity.fluidglass.world

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.PathParser
import java.nio.ByteBuffer
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Le immagini di numeri che gli shader leggono: rumore, grana, distanze di cifre e titolo, rilievo dei luoghi.
 * Si calcolano una volta, fuori dal filo principale (`SandWorld.prepare`). I conti sono quelli di `sabbia.js`, `campi.js` e
 * `mondi.js`; il gemello in Python e' `strumenti/banco.py`.
 *
 * Una distanza sta in due canali (16 bit). Mescolare due punti vicini da' lo stesso risultato prima o dopo averla ricomposta,
 * quindi la scheda grafica la puo' leggere sfumata come un'immagine qualsiasi.
 */
internal object SandTables {

  // --- rumore

  private fun fract(x: Double) = x - floor(x)
  private fun hash(x: Int, y: Int): Float {
    val a = fract(x * .1031); val b = fract(y * .1031)
    val d = a * (b + 33.33) + b * (a + 33.33) + a * (a + 33.33)
    return fract((a + d + b + d) * (a + d)).toFloat()
  }
  private fun fade(f: Float) = f * f * f * (f * (f * 6f - 15f) + 10f)

  /** Rumore a celle che si ripete ogni [cells]. */
  private class Lattice(private val cells: Int) {
    private val v = FloatArray(cells * cells) { hash(it % cells, it / cells) }
    fun at(x: Float, y: Float): Float {
      val i = floor(x).toInt(); val j = floor(y).toInt(); val u = fade(x - i); val w = fade(y - j)
      val i0 = Math.floorMod(i, cells); val i1 = Math.floorMod(i + 1, cells)
      val j0 = Math.floorMod(j, cells) * cells; val j1 = Math.floorMod(j + 1, cells) * cells
      return mix(mix(v[j0 + i0], v[j0 + i1], u), mix(v[j1 + i0], v[j1 + i1], u), w)
    }
  }

  private fun byte(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)
  private fun rgb(r: Int, g: Int, b: Int) = Color.rgb(r, g, b)
  private inline fun table(w: Int, h: Int, pixel: (Int, Int) -> Int): Bitmap {
    val px = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) px[y * w + x] = pixel(x, y)
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
  }

  /** 64 celle per 64, otto punti per cella. Rosso, verde e blu sono lo stesso rumore spostato di 0, 9 e 4 celle. */
  fun noise(): Bitmap {
    val n = Lattice(64)
    return table(512, 512) { x, y ->
      val u = x / 8f; val v = y / 8f
      rgb(byte(n.at(u, v)), byte(n.at(u + 9f, v + 9f)), byte(n.at(u + 4f, v + 4f)))
    }
  }

  /**
   * La grana fine a [pxPerDp] pixel per dp, un punto per pixel: pendenza in rosso e verde (mezzo = piatto), chiaroscuro nel blu; il
   * blu pieno e' un granello che luccica.
   */
  fun grain(pxPerDp: Float): Bitmap {
    val size = 512; val dp = size / pxPerDp; val cells = max(1, (1.3f * dp).roundToInt()); val f = cells / dp; val e = .42f
    val n = Lattice(cells); val random = Random(7)
    val pitch = max(1f, pxPerDp * .42f); val m = (size / pitch).toInt() + 2
    val a = FloatArray(m * m) { random.nextFloat() }; val b = FloatArray(m * m) { random.nextFloat() }
    val c = IntArray(m * m) { if (random.nextFloat() > .9978f) 255 else random.nextInt(255) }
    val force = (pxPerDp * .6f).coerceIn(.4f, 1f)
    return table(size, size) { x, y ->
      val u = x / pxPerDp; val v = y / pxPerDp; val h = n.at(u * f, v * f); val k = (y / pitch).toInt() * m + (x / pitch).toInt()
      val gx = (n.at((u + e) * f, v * f) - h) * .20f / e / .42f + (a[k] - .5f) * force
      val gy = (n.at(u * f, (v + e) * f) - h) * .20f / e / .42f + (b[k] - .5f) * force
      rgb(byte(.5f + gx / 2f), byte(.5f + gy / 2f), c[k])
    }
  }

  private fun pack(v: Float, low: Float, span: Float, blue: Int = 0): Int {
    val q = ((v - low) / span * 65535f).roundToInt().coerceIn(0, 65535)
    return rgb(q shr 8, q and 255, blue)
  }

  // --- distanze dal bordo delle lettere

  /** Distanza al quadrato dal punto piu' vicino, una riga alla volta (parabole di Felzenszwalb). */
  private class Edt(n: Int) {
    val f = FloatArray(n); private val d = FloatArray(n); private val v = IntArray(n); private val z = FloatArray(n + 1)
    fun row(n: Int): FloatArray {
      var k = 0; v[0] = 0; z[0] = -1e20f; z[1] = 1e20f
      for (q in 1 until n) {
        var s: Float
        while (true) {
          val r = v[k]; s = ((f[q] - f[r]) / (q - r) + q + r) / 2f
          if (s <= z[k] && k > 0) k-- else break
        }
        k++; v[k] = q; z[k] = s; z[k + 1] = 1e20f
      }
      k = 0
      for (q in 0 until n) { while (z[k + 1] < q) k++; val r = v[k]; d[q] = (q - r).toFloat() * (q - r) + f[r] }
      return d
    }
  }

  internal fun squaredDistance(g: FloatArray, w: Int, h: Int) {
    val e = Edt(max(w, h))
    for (x in 0 until w) { for (y in 0 until h) e.f[y] = g[y * w + x]; val d = e.row(h); for (y in 0 until h) g[y * w + x] = d[y] }
    for (y in 0 until h) { System.arraycopy(g, y * w, e.f, 0, w); System.arraycopy(e.row(w), 0, g, y * w, w) }
  }

  /** Sfocatura che oltre il bordo continua a salire, come farebbe una distanza. */
  private fun soften(f: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
    val r = ceil(sigma * 2.6f).toInt(); val k = FloatArray(2 * r + 1) { kotlin.math.exp(-((it - r) * (it - r)) / (2f * sigma * sigma)) }
    val sum = k.sum(); for (i in k.indices) k[i] /= sum
    val a = FloatArray(w * h); val b = FloatArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      var v = 0f
      for (i in -r..r) { val q = x + i; val c = q.coerceIn(0, w - 1); v += k[i + r] * (f[y * w + c] + abs(q - c) * 1.1f) }
      a[y * w + x] = v
    }
    for (y in 0 until h) for (i in -r..r) {
      val q = y + i; val c = q.coerceIn(0, h - 1); val extra = abs(q - c) * 1.1f; val kk = k[i + r]
      for (x in 0 until w) b[y * w + x] += kk * (a[c * w + x] + extra)
    }
    return b
  }

  /**
   * Le distanze in dp (negative dentro) di quello che [draw] disegna in un riquadro di [w] x [h] punti da [dpPerTexel] dp.
   * Lontano dal bordo si ammorbidiscono, cosi' i solchi non fanno spigoli.
   */
  private fun distances(w: Int, h: Int, dpPerTexel: Float, softness: Float, draw: (Canvas) -> Unit): FloatArray {
    val s = 4; val mask = Bitmap.createBitmap(w * s, h * s, Bitmap.Config.ALPHA_8)
    Canvas(mask).apply { scale(s / dpPerTexel, s / dpPerTexel); draw(this) }
    val bytes = ByteBuffer.allocate(mask.rowBytes * mask.height); mask.copyPixelsToBuffer(bytes)
    val raw = bytes.array(); val stride = mask.rowBytes; mask.recycle()
    val out = FloatArray(w * h); val inside = FloatArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      var sum = 0
      for (j in 0 until s) { val row = (y * s + j) * stride + x * s; for (i in 0 until s) sum += raw[row + i].toInt() and 255 }
      val c = sum / (s * s * 255f); val o = max(0f, .5f - c); val n = max(0f, c - .5f)
      out[y * w + x] = if (c >= .999f) 0f else if (c <= .001f) 1e10f else o * o
      inside[y * w + x] = if (c <= .001f) 0f else if (c >= .999f) 1e10f else n * n
    }
    squaredDistance(out, w, h); squaredDistance(inside, w, h)
    for (i in out.indices) out[i] = (sqrt(out[i]) - sqrt(inside[i])) * dpPerTexel
    for ((sigma, from, to) in listOf(Triple(3f, 8f, 26f), Triple(7f, 26f, 70f))) {
      val soft = soften(out, w, h, sigma / dpPerTexel * softness)
      for (i in out.indices) out[i] = mix(out[i], soft[i], ss(from, to, out[i]))
    }
    return out
  }

  private fun field(w: Int, h: Int, dpPerTexel: Float, softness: Float, draw: (Canvas) -> Unit): Bitmap {
    val f = distances(w, h, dpPerTexel, softness, draw)
    return table(w, h) { x, y -> pack(f[y * w + x], -64f, 256f) }
  }

  private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

  /** Una cifra in una cella di 260 x 320 dp, alta 210: 286 x 352 punti. */
  fun digit(d: Int): Bitmap = field(286, 352, 260f / 286f, 1.3f) { it.drawPath(digitPath(d, 130f, 160f, 1f), ink) }

  private val outlines = ConcurrentHashMap<String, Path>()

  /**
   * Un contorno del carattere coi pezzi uniti. Nel carattere una lettera e' fatta di pezzi uno sopra l'altro (il gambo della «d» sulla pancia): a
   * riempirla non si vede, ma prima di Android 13 la sabbia ne disegna il bordo ([SandImages]), e lo farebbe anche dentro. Si fa una volta sola.
   */
  private fun outline(data: String): Path = outlines.getOrPut(data) {
    val font = PathParser.createPathFromPathData(data); Path().takeIf { it.op(font, Path.Op.UNION) } ?: font
  }

  /** Il contorno di una cifra centrata in ([cx], [cy]), alta 210 x [scale]. Serve anche a chi disegna senza shader. */
  fun digitPath(d: Int, cx: Float, cy: Float, scale: Float): Path {
    val g = SandDigits[d]; val eight = SandDigits[8]; val k = 210f / (eight.bottom - eight.top) * scale
    return Path(outline(g.path)).apply {
      transform(android.graphics.Matrix().apply {
        setTranslate(-(g.left + g.right) / 2f, -(eight.top + eight.bottom) / 2f); postScale(k, -k); postTranslate(cx, cy)
      })
    }
  }

  const val TitleDpPerTexel = .8f

  fun title(layout: SandLayout): Bitmap {
    val r = layout.titleBox
    val path = titlePath(layout)
    return field((r.width / TitleDpPerTexel).roundToInt(), (r.height / TitleDpPerTexel).roundToInt(), TitleDpPerTexel, 1f) { it.drawPath(path, ink) }
  }

  fun titlePath(layout: SandLayout): Path = Path().apply {
    layout.titleLines.forEach { line ->
      val k = line.size / 1000f; val o = outline(line.path)
      fillType = o.fillType; addPath(o, android.graphics.Matrix().apply { setScale(k, k); postTranslate(line.x, line.baseline) })
    }
  }

  // --- i luoghi: tre forme che si riconoscono anche in bianco e nero

  private fun sineHash(x: Int, y: Int): Float = fract(kotlin.math.sin(x * 127.1 + y * 311.7) * 43758.5453).toFloat()
  private fun octaves(x0: Float, y0: Float, count: Int = 4): Float {
    var x = x0; var y = y0; var s = 0f; var a = .5f; var t = 0f
    repeat(count) {
      val i = floor(x).toInt(); val j = floor(y).toInt(); val f = x - i; val g = y - j; val u = f * f * (3 - 2 * f); val w = g * g * (3 - 2 * g)
      s += a * mix(mix(sineHash(i, j), sineHash(i + 1, j), u), mix(sineHash(i, j + 1), sineHash(i + 1, j + 1), u), w)
      t += a; x = x * 2.03f + 7.1f; y = y * 2.03f + 3.7f; a *= .5f
    }
    return s / t
  }
  private fun sin(x: Float) = kotlin.math.sin(x)
  private fun pow(x: Float, p: Float) = Math.pow(x.toDouble(), p.toDouble()).toFloat()

  /** Altezza 0..1 del luogo nel punto ([x], [y]), in dp dal punto dove cade lo sguardo. */
  internal fun shape(place: SandPlace, x: Float, y: Float): Float = when (place) {
    SandPlace.Dune -> {
      val yy = y + .30f * x; val v = (yy + 34f * sin(x * .0165f + .4f) + 13f * sin(x * .037f + yy * .006f + 1.7f)) / 168f + 40.32f
      val i = floor(v); val f = v - i
      val s = if (f < .70f) pow(f / .70f, 1.7f) else pow(1f - (f - .70f) / .30f, 1.15f)
      .06f + .9f * s * (.70f + .30f * sin(i * 2.4f + x * .011f + .8f))
    }
    SandPlace.Crater -> {
      val a = kotlin.math.atan2(y, x); val big = 112f
      val r = hypot(x, y) * (1f + .05f * sin(a * 3f + .6f) + .035f * sin(a * 5f + 2f) + .05f * (octaves(x * .03f + 9f, y * .03f) - .5f))
      when {
        r < big * .70f -> {
          val c = hypot(x - 20f, y + 16f); val l = .2f - .18f * ss(big * .70f, big * .2f, r)
          max(l, .2f + .34f * pow(max(0f, 1f - c / 25f), 1.3f) - .02f)
        }
        r < big -> .2f + .8f * pow(ss(big * .68f, big * 1.02f, r), .8f)
        else -> {
          val u = (r - big) / big; val g = octaves(kotlin.math.cos(a) * 5.2f + 7f, sin(a) * 5.2f + 3f, 3) - .5f
          .30f + .70f * kotlin.math.exp(-u * 2.3f) * (1f + g * .85f * ss(0f, .35f, u)) + .10f * (octaves(x * .012f + 3f, y * .012f, 3) - .5f)
        }
      }
    }
    SandPlace.Coast -> {
      val k = x * .8f - y * .6f
      val shore = x * .60f + y * .80f + 40f * sin(k * .0165f + .5f) + 17f * sin(k * .041f + 1.9f) + 20f * (octaves(x * .02f + 4f, y * .02f + 1f) - .5f)
      val d = max(shore, (62f - hypot(x + 58f, (y + 92f) * 1.25f) * 1.35f) * .9f)
      if (d < 0f) .3f + max(-.29f, d / 420f) else .32f + .62f * ss(0f, 250f, d) + .16f * ss(0f, 60f, d) * (octaves(x * .018f, y * .018f) - .25f)
    }
  }

  /** Il rilievo di un luogo, calcolato in un riquadro di base che poi si allarga per coprire la finestra. */
  class Relief(val bitmap: Bitmap, val landscape: Boolean) {
    val width: Float get() = baseWidth(landscape) + 2 * Margin
    val height: Float get() = baseHeight(landscape) + 2 * Margin
  }
  private const val Margin = 14f
  fun baseWidth(landscape: Boolean) = if (landscape) 1205f else 360f
  fun baseHeight(landscape: Boolean) = if (landscape) 753f else 780f
  fun focusY(landscape: Boolean) = if (landscape) .45f else .42f

  /** Quanto vale il blu pieno come pendenza, in altezza per dp di base. */
  const val SlopeSpan = .08f

  fun relief(place: SandPlace, landscape: Boolean): Relief {
    val bw = baseWidth(landscape); val bh = baseHeight(landscape); val step = if (landscape) 2.6f else 1.7f; val k = if (landscape) 1.55f else 1f
    val w = ((bw + 2 * Margin) / step).roundToInt(); val h = ((bh + 2 * Margin) / step).roundToInt()
    val z = FloatArray(w * h) { i ->
      shape(place, ((i % w + .5f) * step - Margin - bw / 2f) / k, ((i / w + .5f) * step - Margin - bh * focusY(landscape)) / k).coerceIn(0f, 1f)
    }
    val smooth = upsample(z, w, h); val w2 = w * 2; val h2 = h * 2; val dx = (bw + 2 * Margin) / w2; val dy = (bh + 2 * Margin) / h2
    val bitmap = table(w2, h2) { x, y ->
      val xa = max(0, x - 1); val xb = min(w2 - 1, x + 1); val ya = max(0, y - 1); val yb = min(h2 - 1, y + 1)
      val gx = (smooth[y * w2 + xb] - smooth[y * w2 + xa]) / ((xb - xa) * dx); val gy = (smooth[yb * w2 + x] - smooth[ya * w2 + x]) / ((yb - ya) * dy)
      val help = if (place == SandPlace.Dune) (if (gy + .2f * gx + .0006f >= 0f) 1f else 0f) else sqrt(min(1f, hypot(gx, gy) / SlopeSpan))
      pack(smooth[y * w2 + x], 0f, 1f, byte(help))
    }
    return Relief(bitmap, landscape)
  }

  /** Raddoppia la griglia con le stesse curve cubiche che la pagina calcolava a ogni pixel. */
  private fun upsample(z: FloatArray, w: Int, h: Int): FloatArray {
    // I punti nuovi cadono a -1/4 e +1/4 da quelli vecchi: due sole quaterne di pesi.
    fun weights(f: Float) = floatArrayOf((1 - f) * (1 - f) * (1 - f) / 6f, (3 * f * f * f - 6 * f * f + 4) / 6f, (-3 * f * f * f + 3 * f * f + 3 * f + 1) / 6f, f * f * f / 6f)
    val low = weights(.75f); val high = weights(.25f)
    val a = FloatArray(w * 2 * h); val b = FloatArray(w * 2 * h * 2)
    for (y in 0 until h) for (x in 0 until w * 2) {
      val c = x / 2; val first = if (x % 2 == 0) c - 2 else c - 1; val k = if (x % 2 == 0) low else high
      var v = 0f; for (i in 0..3) v += k[i] * z[y * w + (first + i).coerceIn(0, w - 1)]
      a[y * w * 2 + x] = v
    }
    for (y in 0 until h * 2) {
      val c = y / 2; val first = if (y % 2 == 0) c - 2 else c - 1; val k = if (y % 2 == 0) low else high
      for (i in 0..3) { val row = (first + i).coerceIn(0, h - 1) * w * 2; for (x in 0 until w * 2) b[y * w * 2 + x] += k[i] * a[row + x] }
    }
    return b
  }

  /** Un punto nero: tiene il posto di un'immagine che manca. */
  val empty: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) } }
}
