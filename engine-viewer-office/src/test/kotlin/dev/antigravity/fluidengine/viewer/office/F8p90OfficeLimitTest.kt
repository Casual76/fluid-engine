// La richiesta di apertura ha il costruttore interno di engine-viewer: la prova la fa come il registro.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.viewer.office

import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerFailure
import dev.antigravity.fluidengine.viewer.FluidViewerOptions
import dev.antigravity.fluidengine.viewer.FluidViewerRequest
import dev.antigravity.fluidengine.viewer.FluidViewerSource
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * F8.90 (E-63 di Pampa Archive) · [FluidOfficeFamily.MaxDocumentBytes] è il tetto vero dei due punti che lo usano: la
 * copia del file e la somma delle parti scompattate. Fino al numero esatto si passa, un byte in più no.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT")
class F8p90OfficeLimitTest {
  private val context get() = RuntimeEnvironment.getApplication()
  private val limit = FluidOfficeFamily.MaxDocumentBytes

  @Test
  fun `il tetto e le frasi che lo nominano dicono lo stesso numero`() {
    assertEquals(128_000_000L, limit)
    val megabytes = "${limit / 1_000_000} MB"
    assertTrue(megabytes in FluidOfficeErrorStrings().expandedTooLarge)
    assertTrue(megabytes in FluidOfficeErrorStrings.english().expandedTooLarge)
  }

  /** Un RTF di [size] byte che nasce mentre si legge: non sta né in memoria né su disco. */
  private fun rtf(size: Long) = FluidViewerSource.of("lungo.rtf", File(context.cacheDir, "f8-90"), "application/rtf") {
    object : InputStream() {
      private val head = "{\\rtf1\\ansi ".toByteArray(Charsets.US_ASCII)
      private var at = 0L

      override fun read(): Int {
        if (at >= size) return -1
        val value = if (at < head.size) head[at.toInt()].toInt() else 'a'.code
        at++
        return value
      }

      override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (at >= size) return -1
        val count = minOf(length.toLong(), size - at).toInt()
        buffer.fill('a'.code.toByte(), offset, offset + count)
        var i = 0
        while (i < count && at + i < head.size) {
          buffer[offset + i] = head[(at + i).toInt()]
          i++
        }
        at += count
        return count
      }
    }
  }

  /** Il motivo per cui il visore di Office rifiuta un RTF di [size] byte. */
  private fun failureOf(size: Long, options: FluidViewerOptions = FluidViewerOptions()): FluidViewerException {
    val family = FluidOfficeFamily()
    val type = family.types.first { it.id == "rtf" }
    return rtf(size).use { source ->
      assertThrows(FluidViewerException::class.java) {
        runBlocking { family.open(FluidViewerRequest(context, source, type, options, null, null, null)).close() }
      }
    }
  }

  @Test
  fun `la copia del file si ferma oltre il tetto e non prima`() {
    val errors = FluidOfficeStrings.current.errors
    val over = failureOf(limit + 1)
    assertEquals(FluidViewerFailure.TooLarge, over.failure)
    assertEquals(errors.fileTooLarge(limit), over.message)
    // Grande quanto il tetto: la copia lo prende tutto, e a fermarlo è il limite proprio degli RTF (8 MB), che viene dopo.
    assertEquals(errors.rtfTooLarge, failureOf(limit).message)
  }

  @Test
  fun `le opzioni del visore possono abbassare il tetto del file, non alzarlo`() {
    val errors = FluidOfficeStrings.current.errors
    assertEquals(errors.fileTooLarge(1_000), failureOf(2_000, FluidViewerOptions(sourceMaxCopyBytes = 1_000)).message)
    assertEquals(errors.fileTooLarge(limit),
      failureOf(limit + 1, FluidViewerOptions(sourceMaxCopyBytes = limit * 4)).message)
  }

  @Test
  fun `le parti scompattate si sommano fino al tetto e non oltre`() {
    // Parti da 32 MB, il massimo per una, che insieme fanno esattamente il tetto; poi ancora un byte.
    val part = 32_000_000L
    val sizes = List((limit / part).toInt()) { part } + listOf(limit % part).filter { it > 0 } + 1L
    val file = File.createTempFile("f8-90-", ".zip", context.cacheDir)
    try {
      val zeros = ByteArray(1 shl 16)
      ZipOutputStream(file.outputStream().buffered()).use { zip ->
        sizes.forEachIndexed { index, size ->
          zip.putNextEntry(ZipEntry("parte$index"))
          var left = size
          while (left > 0) {
            val count = minOf(left, zeros.size.toLong()).toInt()
            zip.write(zeros, 0, count)
            left -= count
          }
          zip.closeEntry()
        }
      }
      ZipFile(file).use { zip ->
        val pkg = OfficePackage(zip)
        for (index in 0 until sizes.size - 1) pkg.stream("parte$index")!!.close()
        val over = assertThrows(FluidViewerException::class.java) { pkg.stream("parte${sizes.size - 1}") }
        assertEquals(FluidViewerFailure.TooLarge, over.failure)
        assertEquals(FluidOfficeStrings.current.errors.expandedTooLarge, over.message)
      }
    } finally {
      file.delete()
    }
  }
}
