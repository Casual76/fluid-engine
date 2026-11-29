package dev.antigravity.fluidengine.viewer

import android.content.ContextWrapper
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * F8.31 · Una famiglia che ha riconosciuto il file con certezza e lo trova rotto (o ostile: il PDF che fa cadere il motore
 * nel processo isolato) lo dice con [FluidViewerException.notice]: il registro si ferma lì, senza passare il file al
 * preset di serie (il `PdfRenderer` dentro il processo dell'app), e lo sconosciuto mostra la frase.
 */
class FluidViewerNoticeTest {

  private val context = object : ContextWrapper(null) {}
  private val pdfBytes = "%PDF-1.7\n%rotto".toByteArray()

  private class MemorySource(override val name: String, private val bytes: ByteArray) : FluidViewerSource {
    override val mimeType: String? = "application/pdf"
    override suspend fun open(): InputStream = ByteArrayInputStream(bytes)
    override suspend fun seekable(): android.os.ParcelFileDescriptor = throw UnsupportedOperationException()
  }

  /** Il PDF del motore isolato: davanti al preset di serie (priorità 10), e il file l'ha fatto cadere. */
  private class CrashedPdf(private val notice: String?) : FluidViewerFamily {
    var calls = 0
    override val id = "pdf"
    override val types = listOf(FluidViewerFamilyType("pdf", "Documento PDF", setOf("pdf"), setOf("application/pdf"),
      FluidViewerSignature.ascii("%PDF-"), FluidFileKind.Document, priority = 10, preset = FluidViewerPreset.Pages))

    override suspend fun open(request: FluidViewerRequest): FluidViewerOpened? {
      calls++
      throw FluidViewerException(FluidViewerFailure.Corrupt, "il motore isolato è caduto", notice = notice)
    }
  }

  @Test
  fun `a family exception with a notice stops the round, and the built-in preset never sees the file`() = runBlocking {
    val family = CrashedPdf("Non riesco ad aprirlo.")
    val candidates = FluidViewerResolver.candidates(listOf(family), "application/pdf", "ostile.pdf", pdfBytes, null)
    assertEquals("il PDF della famiglia viene prima del preset di serie", "pdf", candidates.first().family?.id)
    var builtinCalls = 0
    val failures = FluidViewerFailures()
    val outcome = fluidOpenCandidates(candidates, candidates.first().type, "ostile.pdf", failures,
      builtin = { builtinCalls++; null },
      family = { c -> requireNotNull(c.family).open(FluidViewerRequest(context, MemorySource("ostile.pdf", pdfBytes),
        requireNotNull(c.familyType), FluidViewerOptions(), null, null, null)) })
    assertEquals(1, family.calls)
    assertEquals("il PdfRenderer dentro l'app non deve aprire un PDF che ha fatto cadere il motore isolato", 0, builtinCalls)
    assertNull(outcome.attempt)
    assertEquals("Non riesco ad aprirlo.", outcome.failure?.notice)
    assertEquals(FluidViewerFailure.Corrupt, outcome.failure?.failure)
  }

  @Test
  fun `without a notice the old rule holds, and the next candidate is tried`() = runBlocking {
    val family = CrashedPdf(null)
    val candidates = FluidViewerResolver.candidates(listOf(family), "application/pdf", "rotto.pdf", pdfBytes, null)
    var builtinCalls = 0
    val outcome = fluidOpenCandidates(candidates, candidates.first().type, "rotto.pdf", FluidViewerFailures(),
      builtin = { builtinCalls++; null },
      family = { c -> requireNotNull(c.family).open(FluidViewerRequest(context, MemorySource("rotto.pdf", pdfBytes),
        requireNotNull(c.familyType), FluidViewerOptions(), null, null, null)) })
    assertEquals(1, builtinCalls)
    assertNull(outcome.failure?.notice)
  }

  @Test
  fun `the unknown page of a stopped round says the notice`() = runBlocking {
    val opening = fluidOpenWithRegistry(context, MemorySource("ostile.pdf", pdfBytes), listOf(CrashedPdf("Non riesco ad aprirlo.")),
      FluidViewerOptions(), openWith = {}, share = null, media = null)
    val content = opening.content
    assertTrue("uno sconosciuto con «Apri con…»: mai un vicolo cieco", content is FluidViewerContent.Unknown)
    assertEquals("Non riesco ad aprirlo.", (content as FluidViewerContent.Unknown).notice)
    assertEquals("Non riesco ad aprirlo.", opening.failure?.notice)
  }
}
