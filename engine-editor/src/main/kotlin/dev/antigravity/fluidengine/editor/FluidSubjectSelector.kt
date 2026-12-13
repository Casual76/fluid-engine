package dev.antigravity.fluidengine.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.min

/**
 * Strumento attivo dentro la scheda «Seleziona» dell'editor (R38 · P-34).
 * Non è un `enum` (regola 3.11).
 */
class FluidSelectionTool private constructor(val id: String) {
  /** Vero se lo strumento attivo è un pennello manuale ([BrushAdd] o [BrushSubtract]). */
  val isBrush: Boolean get() = this == BrushAdd || this == BrushSubtract

  /** Vero se lo strumento attivo è la selezione automatica a tocchi ([TapAdd] o [TapSubtract]). */
  val isTap: Boolean get() = this == TapAdd || this == TapSubtract

  override fun equals(other: Any?): Boolean = other is FluidSelectionTool && other.id == id
  override fun hashCode(): Int = id.hashCode()
  override fun toString(): String = "FluidSelectionTool($id)"

  companion object {
    /** Pennello che aggiunge alla selezione. */
    val BrushAdd: FluidSelectionTool = FluidSelectionTool("brush_add")

    /** Pennello che toglie dalla selezione. */
    val BrushSubtract: FluidSelectionTool = FluidSelectionTool("brush_subtract")

    /** «Tocca un oggetto»: aggiunge un tocco positivo per [FluidSubjectSelector]. */
    val TapAdd: FluidSelectionTool = FluidSelectionTool("tap_add")

    /** «Escludi zona»: aggiunge un tocco negativo per [FluidSubjectSelector]. */
    val TapSubtract: FluidSelectionTool = FluidSelectionTool("tap_subtract")
  }
}

/** Origine della maschera esportata (convenzione P-32 § 3: `brush`, `auto`, `mixed`). */
object FluidSelectionOrigin {
  const val Brush: String = "brush"
  const val Auto: String = "auto"
  const val Mixed: String = "mixed"
}

/**
 * Un tocco normalizzato sulla foto mostrata (coordinate `0..1` su entrambi gli assi):
 * [positive] = `true` aggiunge l'oggetto toccato, `false` toglie la zona dalla selezione.
 */
@Immutable
data class FluidSubjectPoint(
  val x: Float,
  val y: Float,
  val positive: Boolean = true,
) {
  init {
    require(x.isFinite() && y.isFinite()) { "Coordinate non finite: ($x, $y)" }
  }

  /** Coordinate riportate dentro `0..1`. */
  fun clamped(): FluidSubjectPoint = copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))
}

/**
 * Maschera di selezione a 8 bit per pixel (0 = escluso, 255 = selezionato; soglia P-32 ≥ 128).
 * Le coordinate sono sempre quelle della foto mostrata (orientamento EXIF già applicato).
 */
class FluidSelectionMask private constructor(
  val width: Int,
  val height: Int,
  private val data: ByteArray,
) {
  init {
    require(width > 0 && height > 0) { "Misure maschera non valide: ${width}x$height" }
    require(data.size == width * height) { "Lunghezza buffer (${data.size}) != ${width * height}" }
  }

  /** Valore della maschera (`0..255`) nel pixel `(x, y)`. */
  fun alphaAt(x: Int, y: Int): Int {
    require(x in 0 until width && y in 0 until height) { "Pixel fuori misura: ($x, $y) su ${width}x$height" }
    return data[y * width + x].toInt() and 0xFF
  }

  /** Vero se il pixel `(x, y)` è nella selezione (`alphaAt(x, y) >= Threshold`). */
  fun isSelected(x: Int, y: Int): Boolean = alphaAt(x, y) >= Threshold

  /** Numero di pixel selezionati (`>= Threshold`). */
  val selectedPixelCount: Int by lazy {
    var count = 0
    for (b in data) if ((b.toInt() and 0xFF) >= Threshold) count++
    count
  }

  /** Vero se nessun pixel è selezionato. */
  val isEmpty: Boolean get() = selectedPixelCount == 0

  /** Vero se tutti i pixel sono selezionati. */
  val isFull: Boolean get() = selectedPixelCount == data.size

  /** Copia difensiva dei byte `0..255` riga per riga. */
  fun copyValues(): ByteArray = data.copyOf()

  /** Maschera invertita (`255 - v` per ogni pixel). */
  fun inverted(): FluidSelectionMask {
    val out = ByteArray(data.size) { i -> (255 - (data[i].toInt() and 0xFF)).toByte() }
    return FluidSelectionMask(width, height, out)
  }

  /**
   * Ridimensiona la maschera a [targetWidth] × [targetHeight] con interpolazione bilineare
   * (preserva i valori pieni 0/255 e ammorbidisce i bordi in ingrandimento).
   */
  fun resized(targetWidth: Int, targetHeight: Int): FluidSelectionMask {
    require(targetWidth > 0 && targetHeight > 0) { "Misure destinazione non valide: ${targetWidth}x$targetHeight" }
    if (targetWidth == width && targetHeight == height) return this
    val out = ByteArray(targetWidth * targetHeight)
    val sx = width.toDouble() / targetWidth
    val sy = height.toDouble() / targetHeight
    val maxX = width - 1
    val maxY = height - 1
    val x0Arr = IntArray(targetWidth)
    val txArr = FloatArray(targetWidth)
    for (x in 0 until targetWidth) {
      val fx = ((x + 0.5) * sx - 0.5).coerceIn(0.0, maxX.toDouble())
      val x0 = fx.toInt()
      x0Arr[x] = x0
      txArr[x] = (fx - x0).toFloat()
    }
    val interpRow = FloatArray(width + 1)
    val slopeRow = FloatArray(width)
    for (y in 0 until targetHeight) {
      val fy = ((y + 0.5) * sy - 0.5).coerceIn(0.0, maxY.toDouble())
      val y0 = fy.toInt()
      val y1 = min(y0 + 1, maxY)
      val ty = (fy - y0).toFloat()
      val row0 = y0 * width
      val row1 = y1 * width
      val dstRow = y * targetWidth
      var rowMin = 255f
      var rowMax = 0f
      for (u in 0 until width) {
        val a = (data[row0 + u].toInt() and 0xFF).toFloat()
        val b = (data[row1 + u].toInt() and 0xFF).toFloat()
        val v = a + (b - a) * ty
        interpRow[u] = v
        if (v < rowMin) rowMin = v
        if (v > rowMax) rowMax = v
      }
      if (rowMax < 0.5f) continue
      if (rowMin >= 254.5f) {
        out.fill((-1).toByte(), dstRow, dstRow + targetWidth)
        continue
      }
      interpRow[width] = interpRow[maxX]
      for (u in 0 until width) slopeRow[u] = interpRow[u + 1] - interpRow[u]
      for (x in 0 until targetWidth) {
        val u = x0Arr[x]
        val v = (interpRow[u] + slopeRow[u] * txArr[x] + 0.5f).toInt().coerceIn(0, 255)
        out[dstRow + x] = v.toByte()
      }
    }
    return FluidSelectionMask(targetWidth, targetHeight, out)
  }

  /**
   * Codifica la maschera come **PNG a 8 bit in scala di grigi** (tipo di colore 0, nessun canale alfa):
   * bianco (`>= 128`) = zona selezionata/da cambiare, nero (`< 128`) = invariato (convenzione P-32 § 3 e Gemini).
   */
  fun encodePng(): ByteArray {
    val out = ByteArrayOutputStream(maxOf(1024, data.size / 16))
    val dos = DataOutputStream(out)
    dos.write(PngSignature)

    // IHDR: 13 byte (width, height, bitDepth=8, colorType=0 grayscale, compression=0, filter=0, interlace=0).
    val ihdr = ByteArrayOutputStream(13).apply {
      DataOutputStream(this).apply {
        writeInt(width)
        writeInt(height)
        writeByte(8)
        writeByte(0)
        writeByte(0)
        writeByte(0)
        writeByte(0)
      }
    }.toByteArray()
    writeChunk(dos, "IHDR", ihdr)

    // IDAT: zlib deflate sulle righe con filtro 0 (None) in testa a ogni riga.
    val idat = ByteArrayOutputStream(maxOf(256, data.size / 16))
    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
    try {
      DeflaterOutputStream(idat, deflater).use { z ->
        val row = ByteArray(width + 1)
        row[0] = 0
        for (y in 0 until height) {
          System.arraycopy(data, y * width, row, 1, width)
          z.write(row)
        }
      }
    } finally {
      deflater.end()
    }
    writeChunk(dos, "IDAT", idat.toByteArray())
    writeChunk(dos, "IEND", ByteArray(0))
    dos.flush()
    return out.toByteArray()
  }

  /** Converte la maschera in una bitmap `ARGB_8888` opaca in scala di grigi (bianco = selezionato, nero = escluso). */
  fun toBitmap(): Bitmap {
    val argb = IntArray(data.size) { i ->
      val v = data[i].toInt() and 0xFF
      (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    }
    return Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888)
  }

  override fun equals(other: Any?): Boolean =
    other is FluidSelectionMask && other.width == width && other.height == height && other.data.contentEquals(data)

  override fun hashCode(): Int = (width * 31 + height) * 31 + data.contentHashCode()
  override fun toString(): String = "FluidSelectionMask(${width}x$height, selected=$selectedPixelCount)"

  companion object {
    /** Soglia P-32 § 3: un pixel ≥ 128 è selezionato (da cambiare), sotto 128 resta invariato. */
    const val Threshold: Int = 128

    private val PngSignature = byteArrayOf(
      0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )

    private fun writeChunk(dos: DataOutputStream, type: String, payload: ByteArray) {
      val typeBytes = type.toByteArray(Charsets.US_ASCII)
      val crc = CRC32().apply {
        update(typeBytes)
        update(payload)
      }.value
      dos.writeInt(payload.size)
      dos.write(typeBytes)
      dos.write(payload)
      dos.writeInt(crc.toInt())
    }

    /** Maschera vuota (tutti 0) di dimensione [width] × [height]. */
    fun empty(width: Int, height: Int): FluidSelectionMask {
      require(width > 0 && height > 0) { "Misure maschera non valide: ${width}x$height" }
      return FluidSelectionMask(width, height, ByteArray(width * height))
    }

    /** Costruisce una maschera dai byte `0..255` riga per riga (copia difensiva). */
    fun fromAlpha(width: Int, height: Int, values: ByteArray): FluidSelectionMask {
      require(width > 0 && height > 0) { "Misure maschera non valide: ${width}x$height" }
      require(values.size == width * height) { "Lunghezza buffer (${values.size}) != ${width * height}" }
      return FluidSelectionMask(width, height, values.copyOf())
    }

    /**
     * Costruisce una maschera riempiendo riga per riga tramite un piccolo buffer temporaneo di riga
     * (`width` byte), evitando di allocare un secondo buffer completo da `width * height` byte su foto
     * ad alta risoluzione. Il buffer `row` passato a [fillRow] viene riutilizzato fra una riga e l'altra
     * (non viene azzerato prima di ogni chiamata): se [fillRow] restituisce `true` deve scrivere tutti
     * i `width` byte della riga (copiata nella maschera); se restituisce `false` la riga resta a zero
     * e viene saltata senza copia.
     */
    fun buildByRow(width: Int, height: Int, fillRow: (y: Int, row: ByteArray) -> Boolean): FluidSelectionMask {
      require(width > 0 && height > 0) { "Misure maschera non valide: ${width}x$height" }
      val out = ByteArray(width * height)
      val row = ByteArray(width)
      for (y in 0 until height) {
        if (fillRow(y, row)) {
          System.arraycopy(row, 0, out, y * width, width)
        }
      }
      return FluidSelectionMask(width, height, out)
    }

    /** Decodifica una maschera PNG (scala di grigi o con canale alfa: per tipi PNG 4 e 6 conta l'alfa). */
    fun decodePng(bytes: ByteArray): FluidSelectionMask {
      if (bytes.size < 26 || !PngSignature.indices.all { bytes[it] == PngSignature[it] }) {
        throw IOException("File PNG maschera non valido")
      }
      val colorType = bytes[25].toInt() and 0xFF
      val useAlpha = colorType == 4 || colorType == 6
      val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
      val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        ?: throw IOException("Impossibile decodificare la maschera PNG")
      try {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h) { i ->
          val p = px[i]
          val v = if (useAlpha) {
            p ushr 24
          } else {
            (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
          }
          v.coerceIn(0, 255).toByte()
        }
        return FluidSelectionMask(w, h, out)
      } finally {
        bmp.recycle()
      }
    }
  }
}

/** Errore tipato del selettore automatico dei soggetti ([FluidSubjectSelector]). */
class FluidSubjectSelectorException(
  val reason: Reason,
  message: String,
  cause: Throwable? = null,
) : Exception(message, cause) {
  /** Motivo dell'indisponibilità o del fallimento. Non è un `enum` (regola 3.11). */
  class Reason private constructor(val id: String) {
    override fun equals(other: Any?): Boolean = other is Reason && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = "Reason($id)"

    companion object {
      val ModelMissing: Reason = Reason("model_missing")
      val ModelCorrupted: Reason = Reason("model_corrupted")
      val LowMemory: Reason = Reason("low_memory")
      val UnsupportedDevice: Reason = Reason("unsupported_device")
      val NotPrepared: Reason = Reason("not_prepared")
      val TooManyPoints: Reason = Reason("too_many_points")
      val InferenceFailed: Reason = Reason("inference_failed")
    }
  }
}

/**
 * Contratto per la selezione automatica dei bordi sul dispositivo (R38 · P-34).
 *
 * L'implementazione con MagicTouch (MediaPipe Tasks Vision) sta nel modulo opt-in `engine-editor-select`:
 * senza di essa, «Seleziona» in `engine-editor` funziona comunque col solo pennello.
 */
interface FluidSubjectSelector {
  /** Numero massimo di tocchi per una selezione (P-34: 20). */
  val maxPoints: Int get() = MaxPoints

  /**
   * Prepara il selettore sull'immagine dritta [image] (orientamento EXIF già applicato).
   * Accodabile nel turno unico delle inferenze pesanti e **annullabile**: se la coroutine viene annullata,
   * rilancia `CancellationException`.
   */
  suspend fun prepare(image: Bitmap)

  /**
   * Calcola la maschera per i tocchi [points] (positivi e negativi, coordinate normalizzate `0..1`).
   * La maschera restituita ha le misure e l'orientamento dell'immagine passata a [prepare].
   */
  suspend fun select(points: List<FluidSubjectPoint>): FluidSelectionMask

  /** Libera le risorse native o la cache della sessione corrente. */
  suspend fun release() {}

  companion object {
    /** Limite P-34: al più 20 tocchi per selezione. */
    const val MaxPoints: Int = 20
  }
}
