package dev.antigravity.fluidengine.ai.bridge.assist

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// R38 · P-32 · Le immagini della modifica: le intestazioni (formato dai primi byte, misura, orientamento EXIF), la maschera
// (soglia, proporzioni, vuota o piena), il ritaglio da mandare al servizio e la **ricomposizione** con il bordo sfumato.
//
// **Quale parte sta nell'engine** (proposta P-32 § 6: «la ricomposizione sta nell'engine … e' uguale per ogni ospite e si
// prova una volta sola»): tutto quello che non dipende dal servizio. L'engine legge e controlla foto e maschera, applica
// l'orientamento, controlla e ridimensiona la maschera, sceglie il ritaglio (la zona piu' il 25% per lato, almeno 256 px,
// alle proporzioni che il modello accetta), lo riduce al lato che il modello vuole, controlla l'allineamento della risposta
// (2%), la riporta alla misura del ritaglio, ricompone con il bordo sfumato e ricodifica senza EXIF (PNG, o JPEG 95 se il PNG
// supera il tetto). PampAI ([AiAssistImageEditor]) sceglie il modello, dice se usa la maschera da se' (`native`), formatta
// la chiamata del servizio e ne converte gli errori. Decodifica e codifica passano da [AiAssistImageCodec]: in PampAI
// [AiAssistBitmapImageCodec] (Android), nelle prove un codec del PC.

/** R38 · P-32 · Un'immagine decodificata: i pixel ARGB, riga per riga. */
class AiAssistRaster(val width: Int, val height: Int, val pixels: IntArray) {
  init {
    require(width > 0 && height > 0 && pixels.size == width * height) { "misura e pixel non tornano" }
  }

  override fun toString(): String = "AiAssistRaster(${width}x$height)"
}

/**
 * R38 · P-32 · Chi decodifica e codifica le immagini della modifica. [decode] da' i pixel **come sono nel file** (senza
 * applicare l'orientamento: lo fa l'engine) e **deve ridurre gia' in lettura** (di potenze di due, come `inSampleSize`)
 * finche' i pixel stanno in [maxPixels]: e' il tetto della memoria, non un suggerimento. Un codec che decodifica di piu'
 * funziona (l'engine riduce dopo), ma rinuncia alla protezione della memoria. [encode] scrive PNG o JPEG ([quality] per il
 * JPEG), **senza metadati**. Un `OutOfMemoryError` diventa un esito pulito (`file_too_large`, motivo `memory`).
 */
interface AiAssistImageCodec {
  fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster
  fun encode(raster: AiAssistRaster, mime: String, quality: Int = 95): ByteArray
}

/**
 * R38 · P-32 · Il codec di Android: `BitmapFactory` (JPEG, PNG, WebP; HEIC e HEIF da Android 9) con `inSampleSize` per non
 * decodificare 50 MP interi, e `Bitmap.compress` (nessun EXIF scritto).
 */
object AiAssistBitmapImageCodec : AiAssistImageCodec {
  override fun decode(bytes: ByteArray, maxPixels: Long): AiAssistRaster {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("immagine illeggibile")
    val sample = AiAssistImageOps.sampleFor(bounds.outWidth, bounds.outHeight, maxPixels)
    val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: throw IOException("immagine illeggibile")
    try {
      val px = IntArray(bmp.width * bmp.height)
      bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
      return AiAssistRaster(bmp.width, bmp.height, px)
    } finally {
      bmp.recycle()
    }
  }

  override fun encode(raster: AiAssistRaster, mime: String, quality: Int): ByteArray {
    val bmp = Bitmap.createBitmap(raster.pixels, raster.width, raster.height, Bitmap.Config.ARGB_8888)
    try {
      val out = ByteArrayOutputStream()
      val format = if (mime == AiAssistFileTypes.Png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
      if (!bmp.compress(format, quality.coerceIn(1, 100), out)) throw IOException("codifica non riuscita")
      return out.toByteArray()
    } finally {
      bmp.recycle()
    }
  }
}

/**
 * R38 · P-32 · L'intestazione di un'immagine, letta dai byte (Kotlin puro): il tipo vero, la misura nel file, l'orientamento
 * EXIF (JPEG e WebP; 1 se manca) e, per un PNG, il tipo di colore (4 e 6 hanno l'alfa, vedi [AiAssistMask.of]).
 * **Limite:** per HEIC e HEIF la rotazione (`irot`) non si legge: vale la prima cintura, la galleria che manda la foto gia'
 * dritta (Allegato A § 6.4).
 */
internal class AiAssistImageInfo(
  val type: AiAssistFileTypes.Sniffed,
  val width: Int,
  val height: Int,
  val orientation: Int = 1,
  val pngColorType: Int? = null,
) {
  /** Ruotata di 90° (orientamenti 5–8): la foto mostrata ha i lati scambiati. */
  val swapped: Boolean get() = orientation in 5..8
  val shownWidth: Int get() = if (swapped) height else width
  val shownHeight: Int get() = if (swapped) width else height
  val pixels: Long get() = width.toLong() * height
  val pngAlpha: Boolean get() = pngColorType == 4 || pngColorType == 6
}

internal object AiAssistImageHeader {
  /** Quanti byte dall'inizio servono al piu' per leggere un'intestazione (l'APP1 Exif sta nei suoi 64 KiB). */
  const val HeadBytes = 512 * 1024

  fun read(head: ByteArray, n: Int = head.size): AiAssistImageInfo? {
    val len = min(n, head.size)
    return when (val t = AiAssistFileTypes.sniff(head, len)) {
      AiAssistFileTypes.Sniffed.Png -> png(head, len)
      AiAssistFileTypes.Sniffed.Jpeg -> jpeg(head, len)
      AiAssistFileTypes.Sniffed.Webp -> webp(head, len)
      AiAssistFileTypes.Sniffed.Heif -> heif(head, len, t)
      else -> null
    }
  }

  private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
  private fun u16be(b: ByteArray, i: Int) = (u8(b, i) shl 8) or u8(b, i + 1)
  private fun u16le(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)
  private fun u24le(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8) or (u8(b, i + 2) shl 16)
  private fun u32be(b: ByteArray, i: Int): Long = (u16be(b, i).toLong() shl 16) or u16be(b, i + 2).toLong()

  private fun png(b: ByteArray, n: Int): AiAssistImageInfo? {
    if (n < 26 || String(b, 12, 4, Charsets.ISO_8859_1) != "IHDR") return null
    val w = u32be(b, 16)
    val h = u32be(b, 20)
    if (w <= 0 || h <= 0 || w > Int.MAX_VALUE || h > Int.MAX_VALUE) return null
    return AiAssistImageInfo(AiAssistFileTypes.Sniffed.Png, w.toInt(), h.toInt(), pngColorType = u8(b, 25))
  }

  private fun jpeg(b: ByteArray, n: Int): AiAssistImageInfo? {
    var i = 2
    var orientation = 1
    while (i + 4 <= n) {
      if (u8(b, i) != 0xFF) return null
      var marker = u8(b, i + 1)
      while (marker == 0xFF && i + 2 < n) { i++; marker = u8(b, i + 1) }
      if (marker == 0xD8 || marker in 0xD0..0xD7 || marker == 0x01) { i += 2; continue }
      if (marker == 0xD9 || marker == 0xDA) return null
      val size = u16be(b, i + 2)
      if (size < 2) return null
      val body = i + 4
      if (marker == 0xE1 && body + 6 <= n && String(b, body, 4, Charsets.ISO_8859_1) == "Exif") {
        orientation = exifOrientation(b, body + 6, min(n, i + 2 + size)) ?: orientation
      }
      if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
        if (body + 5 > n) return null
        val h = u16be(b, body + 1)
        val w = u16be(b, body + 3)
        if (w <= 0 || h <= 0) return null
        return AiAssistImageInfo(AiAssistFileTypes.Sniffed.Jpeg, w, h, orientation)
      }
      i += 2 + size
    }
    return null
  }

  /** L'orientamento (0x0112) nella prima IFD del TIFF che parte da [t]. */
  private fun exifOrientation(b: ByteArray, t: Int, end: Int): Int? {
    if (t + 8 > end) return null
    val le = b[t] == 'I'.code.toByte()
    fun s(i: Int) = if (le) u16le(b, i) else u16be(b, i)
    fun l(i: Int): Long = if (le) (u16le(b, i).toLong() or (u16le(b, i + 2).toLong() shl 16)) else u32be(b, i)
    val ifd = t + l(t + 4).toInt()
    if (ifd < t || ifd + 2 > end) return null
    val count = s(ifd)
    for (k in 0 until count) {
      val e = ifd + 2 + k * 12
      if (e + 12 > end) return null
      if (s(e) == 0x0112) return s(e + 8).takeIf { it in 1..8 }
    }
    return null
  }

  private fun webp(b: ByteArray, n: Int): AiAssistImageInfo? {
    if (n < 30) return null
    val (w, h) = when (String(b, 12, 4, Charsets.ISO_8859_1)) {
      "VP8 " -> (u16le(b, 26) and 0x3FFF) to (u16le(b, 28) and 0x3FFF)
      "VP8L" -> {
        val b0 = u8(b, 21); val b1 = u8(b, 22); val b2 = u8(b, 23); val b3 = u8(b, 24)
        (1 + (((b1 and 0x3F) shl 8) or b0)) to (1 + (((b3 and 0x0F) shl 10) or (b2 shl 2) or ((b1 and 0xC0) shr 6)))
      }
      "VP8X" -> (1 + u24le(b, 24)) to (1 + u24le(b, 27))
      else -> return null
    }
    if (w <= 0 || h <= 0) return null
    return AiAssistImageInfo(AiAssistFileTypes.Sniffed.Webp, w, h, webpOrientation(b, n) ?: 1)
  }

  /** L'orientamento dal blocco `EXIF` di una WebP estesa (con o senza il prefisso `Exif\0\0`). */
  private fun webpOrientation(b: ByteArray, n: Int): Int? {
    var i = 12
    while (i + 8 <= n) {
      val fourcc = String(b, i, 4, Charsets.ISO_8859_1)
      val size = u16le(b, i + 4).toLong() or (u16le(b, i + 6).toLong() shl 16)
      val body = i + 8
      if (fourcc == "EXIF") {
        val end = min(n.toLong(), body + size).toInt()
        val t = if (body + 6 <= end && String(b, body, 4, Charsets.ISO_8859_1) == "Exif") body + 6 else body
        return exifOrientation(b, t, end)
      }
      if (size < 0 || size > Int.MAX_VALUE) return null
      i = (body + size + (size and 1)).toInt()
    }
    return null
  }

  /** HEIC e HEIF: la misura piu' grande fra le scatole `ispe` (l'immagine principale; le miniature sono piu' piccole). */
  private fun heif(b: ByteArray, n: Int, t: AiAssistFileTypes.Sniffed): AiAssistImageInfo? {
    var best: Pair<Int, Int>? = null
    var i = 4
    while (i + 16 <= n) {
      if (b[i] == 'i'.code.toByte() && b[i + 1] == 's'.code.toByte() && b[i + 2] == 'p'.code.toByte() && b[i + 3] == 'e'.code.toByte()) {
        val w = u32be(b, i + 8)
        val h = u32be(b, i + 12)
        if (w in 1..Int.MAX_VALUE.toLong() && h in 1..Int.MAX_VALUE.toLong() && (best == null || w * h > best.first.toLong() * best.second)) best = w.toInt() to h.toInt()
      }
      i++
    }
    return best?.let { AiAssistImageInfo(t, it.first, it.second) }
  }
}

/** R38 · P-32 · Le operazioni sui pixel (Kotlin puro, provate una volta sola). */
internal object AiAssistImageOps {

  /** Applica l'orientamento EXIF [o] (1–8): i pixel diventano quelli della foto mostrata. */
  fun orient(r: AiAssistRaster, o: Int): AiAssistRaster {
    if (o !in 2..8) return r
    val sw = r.width
    val sh = r.height
    val (w, h) = if (o >= 5) sh to sw else sw to sh
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
      val (sx, sy) = when (o) {
        2 -> (sw - 1 - x) to y
        3 -> (sw - 1 - x) to (sh - 1 - y)
        4 -> x to (sh - 1 - y)
        5 -> y to x
        6 -> y to (sh - 1 - x)
        7 -> (sw - 1 - y) to (sh - 1 - x)
        else -> (sw - 1 - y) to x
      }
      out[y * w + x] = r.pixels[sy * sw + sx]
    }
    return AiAssistRaster(w, h, out)
  }

  /** Ridimensiona a [w]×[h], bilineare (un colore pieno resta identico). */
  fun resize(r: AiAssistRaster, w: Int, h: Int): AiAssistRaster {
    if (w == r.width && h == r.height) return r
    val out = IntArray(w * h)
    val sx = r.width.toDouble() / w
    val sy = r.height.toDouble() / h
    for (y in 0 until h) {
      val fy = ((y + 0.5) * sy - 0.5).coerceIn(0.0, (r.height - 1).toDouble())
      val y0 = fy.toInt()
      val y1 = min(y0 + 1, r.height - 1)
      val ty = fy - y0
      for (x in 0 until w) {
        val fx = ((x + 0.5) * sx - 0.5).coerceIn(0.0, (r.width - 1).toDouble())
        val x0 = fx.toInt()
        val x1 = min(x0 + 1, r.width - 1)
        val tx = fx - x0
        val p00 = r.pixels[y0 * r.width + x0]
        val p10 = r.pixels[y0 * r.width + x1]
        val p01 = r.pixels[y1 * r.width + x0]
        val p11 = r.pixels[y1 * r.width + x1]
        var c = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
          val a = (p00 ushr shift) and 0xFF
          val b = (p10 ushr shift) and 0xFF
          val d = (p01 ushr shift) and 0xFF
          val e = (p11 ushr shift) and 0xFF
          val v = (a * (1 - tx) + b * tx) * (1 - ty) + (d * (1 - tx) + e * tx) * ty
          c = c or (v.roundToInt().coerceIn(0, 255) shl shift)
        }
        out[y * w + x] = c
      }
    }
    return AiAssistRaster(w, h, out)
  }

  fun crop(r: AiAssistRaster, rect: Rect): AiAssistRaster {
    // Tutta la foto: nessuna copia (una foto da 16 MP sono 64 MB).
    if (rect.left == 0 && rect.top == 0 && rect.width == r.width && rect.height == r.height) return r
    val out = IntArray(rect.width * rect.height)
    for (y in 0 until rect.height) System.arraycopy(r.pixels, (rect.top + y) * r.width + rect.left, out, y * rect.width, rect.width)
    return AiAssistRaster(rect.width, rect.height, out)
  }

  /** La misura che sta in [longSide] sul lato lungo (mai piu' grande dell'originale). */
  fun fit(w: Int, h: Int, longSide: Int): Pair<Int, Int> {
    val long = max(w, h)
    if (long <= longSide || longSide <= 0) return w to h
    val k = longSide.toDouble() / long
    return max(1, (w * k).roundToInt()) to max(1, (h * k).roundToInt())
  }

  /** La riduzione in lettura: la potenza di due piu' piccola per cui [w]×[h] ridotti stanno in [maxPixels]. */
  fun sampleFor(w: Int, h: Int, maxPixels: Long): Int {
    var s = 1
    while (s < 1 shl 16 && (w.toLong() / s) * (h.toLong() / s) > maxPixels.coerceAtLeast(1)) s *= 2
    return s
  }

  /** La misura dopo la riduzione in lettura ([sampleFor]): quella su cui si lavora con la maschera. */
  fun sampled(w: Int, h: Int, maxPixels: Long): Pair<Int, Int> {
    val s = sampleFor(w, h, maxPixels)
    return max(1, w / s) to max(1, h / s)
  }

  /** La misura che sta in [maxPixels] (mai piu' grande dell'originale). */
  fun fitPixels(w: Int, h: Int, maxPixels: Long): Pair<Int, Int> {
    if (w.toLong() * h <= maxPixels) return w to h
    val k = kotlin.math.sqrt(maxPixels.toDouble() / (w.toLong() * h))
    return max(1, (w * k).toInt()) to max(1, (h * k).toInt())
  }

  /** Un rettangolo [left, right) × [top, bottom). */
  data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
  }
}

/** R38 · P-32 · Una maschera a due valori: vero = da cambiare. */
internal class AiAssistMask(val width: Int, val height: Int, val bits: BooleanArray) {
  val count: Int by lazy { bits.count { it } }
  val empty: Boolean get() = count == 0
  val full: Boolean get() = count == bits.size

  /** Il rettangolo che contiene la zona. */
  fun bounds(): AiAssistImageOps.Rect {
    var l = width; var t = height; var r = -1; var b = -1
    for (y in 0 until height) for (x in 0 until width) if (bits[y * width + x]) {
      if (x < l) l = x
      if (x > r) r = x
      if (y < t) t = y
      if (y > b) b = y
    }
    return AiAssistImageOps.Rect(l, t, r + 1, b + 1)
  }

  /**
   * La stessa maschera a [w]×[h]: un pixel di destinazione e' da cambiare se **un pixel qualunque della sua area** lo e'
   * (riducendo: un tratto sottile non sparisce; ingrandendo: il piu' vicino).
   */
  fun resize(w: Int, h: Int): AiAssistMask {
    if (w == width && h == height) return this
    val out = BooleanArray(w * h)
    for (y in 0 until h) {
      val y0 = min(height - 1, (y * height.toLong() / h).toInt())
      val y1 = max(y0 + 1, min(height, ((y + 1) * height.toLong() / h).toInt()))
      for (x in 0 until w) {
        val x0 = min(width - 1, (x * width.toLong() / w).toInt())
        val x1 = max(x0 + 1, min(width, ((x + 1) * width.toLong() / w).toInt()))
        var any = false
        var yy = y0
        while (!any && yy < y1) {
          var xx = x0
          while (xx < x1) { if (bits[yy * width + xx]) { any = true; break }; xx++ }
          yy++
        }
        out[y * w + x] = any
      }
    }
    return AiAssistMask(w, h, out)
  }

  fun crop(rect: AiAssistImageOps.Rect): AiAssistMask {
    val out = BooleanArray(rect.width * rect.height)
    for (y in 0 until rect.height) for (x in 0 until rect.width) out[y * rect.width + x] = bits[(rect.top + y) * width + rect.left + x]
    return AiAssistMask(rect.width, rect.height, out)
  }

  /** La maschera come immagine (bianco = da cambiare), per un modello `native`. */
  fun raster(): AiAssistRaster = AiAssistRaster(width, height, IntArray(bits.size) { if (bits[it]) -1 else 0xFF000000.toInt() })

  companion object {
    /** Soglia inclusiva 128. Si usa l'alfa del PNG se presente, salvo le maschere tutte opache
     * (alfa 255 ovunque) a luminosità variabile. In quel caso, come senza alfa, conta la luminosità. */
    fun of(r: AiAssistRaster, alpha: Boolean): AiAssistMask {
      val pixels = r.pixels
      val first = brightness(pixels[0])
      val useAlpha = alpha && (pixels.any { (it ushr 24) != 255 } || pixels.all { brightness(it) == first })
      return AiAssistMask(r.width, r.height, BooleanArray(pixels.size) {
        (if (useAlpha) pixels[it] ushr 24 else brightness(pixels[it])) >= 128
      })
    }

    private fun brightness(p: Int) =
      (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
  }
}

/**
 * R38 · P-32 · Il ritaglio e la ricomposizione (proposta P-32 § 3): Kotlin puro.
 */
internal object AiAssistCompositor {
  /** Le proporzioni della maschera e della foto devono coincidere entro lo 0,5%. */
  const val MaskTolerance = 0.005

  /** Una risposta con proporzioni diverse dal ritaglio di oltre il 2% non si ricompone. */
  const val AlignTolerance = 0.02

  fun sameProportions(w1: Int, h1: Int, w2: Int, h2: Int, tolerance: Double): Boolean {
    val a = w1.toDouble() / h1
    val b = w2.toDouble() / h2
    return abs(a - b) / b <= tolerance
  }

  /** Il bordo sfumato: lo 0,5% del lato corto, fra 4 e 24 px. */
  fun feather(w: Int, h: Int): Int = (min(w, h) * 0.005).roundToInt().coerceIn(4, 24)

  /**
   * Il ritaglio: la zona di [mask], piu' un margine del 25% per lato (almeno 256 px), dentro la foto; poi, se il modello
   * accetta solo certe proporzioni ([ratios], «4:3»), allargato verso la piu' vicina, finche' la foto lo permette.
   */
  fun cropRect(mask: AiAssistMask, ratios: List<String> = emptyList()): AiAssistImageOps.Rect {
    require(!mask.empty) { "maschera vuota: niente da ritagliare" }
    val b = mask.bounds()
    val mx = max(ceil(b.width * 0.25).toInt(), 256)
    val my = max(ceil(b.height * 0.25).toInt(), 256)
    var r = AiAssistImageOps.Rect(max(0, b.left - mx), max(0, b.top - my), min(mask.width, b.right + mx), min(mask.height, b.bottom + my))
    val targets = ratiosOf(ratios)
    if (targets.isEmpty()) return r
    val now = r.width.toDouble() / r.height
    val t = targets.minByOrNull { abs(ln(it / now)) }!!
    if (t > now) {
      val want = min(mask.width, (r.height * t).roundToInt())
      r = grow(r.left, r.right, want, mask.width).let { (l, rr) -> r.copy(left = l, right = rr) }
      // La foto non e' abbastanza larga: si accorcia l'altezza (mai sotto la zona), centrata sulla zona.
      if (r.width.toDouble() / r.height < t * (1 - AlignTolerance)) {
        val h = max(b.height, (r.width / t).roundToInt())
        r = shrink(r.top, r.bottom, h, b.top, b.bottom).let { (tt, bb) -> r.copy(top = tt, bottom = bb) }
      }
    } else if (t < now) {
      val want = min(mask.height, (r.width / t).roundToInt())
      r = grow(r.top, r.bottom, want, mask.height).let { (tt, bb) -> r.copy(top = tt, bottom = bb) }
      if (r.width.toDouble() / r.height > t * (1 + AlignTolerance)) {
        val w = max(b.width, (r.height * t).roundToInt())
        r = shrink(r.left, r.right, w, b.left, b.right).let { (l, rr) -> r.copy(left = l, right = rr) }
      }
    }
    return r
  }

  private fun ratiosOf(ratios: List<String>): List<Double> = ratios.mapNotNull { s ->
    val p = s.split(':', 'x', '/')
    val a = p.getOrNull(0)?.trim()?.toDoubleOrNull()
    val c = p.getOrNull(1)?.trim()?.toDoubleOrNull()
    if (p.size == 2 && a != null && c != null && a > 0 && c > 0) a / c else null
  }

  /** Il ritaglio sta (entro il 2%) in una delle proporzioni che il modello accetta? Vero se non ne dichiara. */
  fun fitsRatios(rect: AiAssistImageOps.Rect, ratios: List<String>): Boolean {
    val targets = ratiosOf(ratios)
    if (targets.isEmpty()) return true
    val now = rect.width.toDouble() / rect.height
    return targets.any { abs(now - it) / it <= AlignTolerance }
  }

  /** Accorcia [from, to) a [size], tenendo dentro [keepFrom, keepTo) e restando dentro [from, to). */
  private fun shrink(from: Int, to: Int, size: Int, keepFrom: Int, keepTo: Int): Pair<Int, Int> {
    if (size >= to - from) return from to to
    val center = (keepFrom + keepTo) / 2
    var a = (center - size / 2).coerceIn(from, to - size)
    if (a > keepFrom) a = keepFrom
    if (a + size < keepTo) a = keepTo - size
    return a to a + size
  }

  /** Allarga [from, to) fino a [size] dentro [0, limit), da tutti e due i lati, spostandosi se un lato tocca il bordo. */
  private fun grow(from: Int, to: Int, size: Int, limit: Int): Pair<Int, Int> {
    if (size <= to - from) return from to to
    val extra = size - (to - from)
    var a = from - extra / 2
    var b = to + (extra - extra / 2)
    if (a < 0) { b -= a; a = 0 }
    if (b > limit) { a -= b - limit; b = limit }
    return max(0, a) to b
  }

  /**
   * La ricomposizione: dentro la maschera la risposta (gia' alla misura di [rect]), fuori l'originale, con un bordo sfumato
   * di [feather] px **fuori** dalla zona (la distanza di chamfer 3-4). Fuori dalla zona e dal bordo i pixel restano
   * **esattamente** quelli dell'originale. Scrive **sull'originale** (niente terza immagine viva in memoria) e lo restituisce.
   */
  fun composite(original: AiAssistRaster, mask: AiAssistMask, rect: AiAssistImageOps.Rect, response: AiAssistRaster, feather: Int): AiAssistRaster {
    require(response.width == rect.width && response.height == rect.height) { "risposta non alla misura del ritaglio" }
    val out = original.pixels
    val w = rect.width
    val h = rect.height
    val far = 3 * (feather + 1)
    // La distanza (in terzi di pixel) dal pixel da cambiare piu' vicino, dentro il ritaglio. Vale al piu' 75 (bordo di
    // 24 px): sta in un byte, un quarto della memoria di un IntArray.
    val d = ByteArray(w * h) { i -> if (mask.bits[(rect.top + i / w) * mask.width + rect.left + i % w]) 0 else far.toByte() }
    fun at(i: Int) = d[i].toInt()
    for (y in 0 until h) for (x in 0 until w) {
      var v = at(y * w + x)
      if (x > 0) v = min(v, at(y * w + x - 1) + 3)
      if (y > 0) {
        v = min(v, at((y - 1) * w + x) + 3)
        if (x > 0) v = min(v, at((y - 1) * w + x - 1) + 4)
        if (x < w - 1) v = min(v, at((y - 1) * w + x + 1) + 4)
      }
      d[y * w + x] = min(v, far).toByte()
    }
    for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
      var v = at(y * w + x)
      if (x < w - 1) v = min(v, at(y * w + x + 1) + 3)
      if (y < h - 1) {
        v = min(v, at((y + 1) * w + x) + 3)
        if (x < w - 1) v = min(v, at((y + 1) * w + x + 1) + 4)
        if (x > 0) v = min(v, at((y + 1) * w + x - 1) + 4)
      }
      d[y * w + x] = min(v, far).toByte()
    }
    for (y in 0 until h) for (x in 0 until w) {
      val dist = at(y * w + x) / 3.0
      if (dist >= feather) continue
      val k = if (dist <= 0.0) 1.0 else 1.0 - dist / feather
      val idx = (rect.top + y) * original.width + rect.left + x
      val o = original.pixels[idx]
      val n = response.pixels[y * w + x]
      if (k >= 1.0) { out[idx] = n; continue }
      var c = 0
      for (shift in intArrayOf(24, 16, 8, 0)) {
        val a = (o ushr shift) and 0xFF
        val b = (n ushr shift) and 0xFF
        c = c or ((a + (b - a) * k).roundToInt().coerceIn(0, 255) shl shift)
      }
      out[idx] = c
    }
    return original
  }
}
