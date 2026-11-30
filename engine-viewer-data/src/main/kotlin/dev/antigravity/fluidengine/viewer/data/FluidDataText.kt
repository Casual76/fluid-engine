package dev.antigravity.fluidengine.viewer.data

import dev.antigravity.fluidengine.viewer.FluidViewerException
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextExtractor
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import dev.antigravity.fluidengine.viewer.FluidViewerTextHtml
import dev.antigravity.fluidengine.viewer.FluidViewerTextResult
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/**
 * F9.13 · Il testo per Aria di un EPUB (§ 5.2 della bozza di F9.13): i capitoli nell'ordine della spina, senza i tag,
 * ognuno col suo titolo se l'indice lo dice. Un libro con un DRM non si legge (Damaged). Si ferma al tetto e lo dice.
 */
object FluidDataText : FluidViewerTextExtractor {

  override fun accepts(mime: String, extension: String): Boolean = mime == "application/epub+zip" || extension == "epub"

  override fun extract(bytes: ByteArray, mime: String, extension: String, maxChars: Int): FluidViewerTextResult {
    val temp = File.createTempFile("fluid-epub-text-", ".epub")
    try {
      temp.writeBytes(bytes)
      FileChannel.open(temp.toPath(), StandardOpenOption.READ).use { channel ->
        DataZip(channel).use { zip ->
          val book = try {
            DataEpub.read(zip)
          } catch (e: FluidViewerException) {
            throw FluidViewerTextException(FluidViewerTextFailure.Damaged, "EPUB non leggibile", e)
          }
          val out = FluidViewerText.Capped(maxChars)
          var first = true
          book.chapters.forEachIndexed { index, chapter ->
            if (!chapter.linear) return@forEachIndexed
            val data = zip.read(chapter.path) ?: return@forEachIndexed
            val decoded = DataText.decode(DataBytes(data, data.size, false), DataText.xmlCharset(data, data.size) ?: DataText.htmlCharset(data, data.size)).text
            val text = FluidViewerText.normalize(FluidViewerTextHtml.text(decoded))
            if (text.isBlank()) return@forEachIndexed
            if (!first) out.append("\n\n")
            first = false
            book.toc.firstOrNull { it.chapter == index && it.depth == 0 }?.title?.takeIf { it.isNotBlank() && !text.startsWith(it) }?.let { out.append("# $it\n") }
            out.append(text)
          }
          return out.result()
        }
      }
    } finally {
      temp.delete()
    }
  }
}
