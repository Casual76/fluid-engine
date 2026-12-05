package dev.antigravity.fluidengine.viewer.pdf

import android.util.Log
import io.legere.pdfiumandroid.api.PdfiumSource
import io.legere.pdfiumandroid.core.util.PdfiumNativeSourceBridge
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * R7-C2 (i punti dello stesso tipo del difetto 3 di W1) · Il ponte che PDFium chiama per leggere il file scriveva nel
 * registro di Android l'eccezione intera di una lettura che cade: una `FileNotFoundException` il cui testo è il percorso
 * («/storage/…/Mario Rossi - estratto conto.pdf»), o un `SecurityException` con l'`Uri` del file. La lettura che cade resta
 * 0 (PDFium lo vuole), il registro dice che è cascata e di che tipo, mai il nome. Usa solo le API di prima: sulla base cade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R7c2PdfBridgeLogTest {
  private val secrets = listOf("Mario", "Rossi", "estratto conto", "/storage", "Download")

  @Before fun clean() = ShadowLog.clear()

  @Test
  fun `una lettura che cade non lascia il nome del file nel registro`() {
    val source = object : PdfiumSource {
      override val length: Long = 4_096L
      override fun read(position: Long, buffer: ByteArray, size: Int): Int =
        throw FileNotFoundException("/storage/emulated/0/Download/Mario Rossi - estratto conto.pdf: open failed: ENOENT")
      override fun close() = Unit
    }
    // PDFium vuole 0 per un errore: com'era.
    assertEquals(0, PdfiumNativeSourceBridge(source).read(0L, 512L))
    val entries = ShadowLog.getLogsForTag("PdfiumNativeSourceBridge")
    assertTrue("il registro dice che la lettura è caduta", entries.isNotEmpty())
    val text = entries.joinToString("\n") { item -> item.msg + (item.throwable?.let { "\n" + Log.getStackTraceString(it) } ?: "") }
    assertTrue("il tipo dell'errore resta, è codice:\n$text", text.contains("FileNotFoundException"))
    for (secret in secrets) assertFalse("«$secret» è nel registro:\n$text", text.contains(secret))
  }
}
