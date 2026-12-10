package dev.antigravity.fluidengine.editor

import java.io.File
import org.junit.Assert.assertEquals

/**
 * R37 · I blocchi di un file WebP (`RIFF....WEBP` e poi blocchi `fourcc, misura a 4 byte, dati, riempimento a pari`).
 * Il dato dei pixel e' `VP8 ` (con perdita) o `VP8L` (senza perdita); davanti puo' esserci `VP8X` (esteso: il profilo
 * colore, l'EXIF), quindi non basta guardare il primo blocco.
 */
internal object WebpChunks {
  fun of(file: File): List<String> {
    val bytes = file.readBytes()
    assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
    assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
    val names = mutableListOf<String>()
    var at = 12
    while (at + 8 <= bytes.size) {
      names += String(bytes, at, 4, Charsets.US_ASCII)
      val size = (bytes[at + 4].toLong() and 0xFF) or ((bytes[at + 5].toLong() and 0xFF) shl 8) or
        ((bytes[at + 6].toLong() and 0xFF) shl 16) or ((bytes[at + 7].toLong() and 0xFF) shl 24)
      at += 8 + (size + (size and 1)).toInt()
    }
    return names
  }

  /** Vero se i pixel sono scritti **con perdita** (`VP8 `) e non senza (`VP8L`). */
  fun isLossy(file: File): Boolean = of(file).let { "VP8 " in it && "VP8L" !in it }

  /** Vero se i pixel sono scritti **senza perdita** (`VP8L`). */
  fun isLossless(file: File): Boolean = of(file).let { "VP8L" in it && "VP8 " !in it }
}
