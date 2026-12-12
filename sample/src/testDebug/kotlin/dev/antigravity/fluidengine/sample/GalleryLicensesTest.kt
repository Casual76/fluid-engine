package dev.antigravity.fluidengine.sample

import dev.antigravity.fluidengine.ink.FluidInkLicenses
import dev.antigravity.fluidengine.playback.FluidPlaybackLicenses
import dev.antigravity.fluidengine.qr.FluidQrLicenses
import dev.antigravity.fluidengine.scan.FluidScanLicenses
import dev.antigravity.fluidengine.search.semantic.FluidSemanticSearchLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.viewer.ocr.FluidOcrLicenses
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicenses
import dev.antigravity.fluidengine.sample.viewer.VisoriLicenses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import java.util.Locale

/**
 * R1 (Sol, minore): la pagina «Licenze e crediti» della galleria porta le librerie di ogni modulo che la galleria
 * distribuisce (`sample/build.gradle`, uguale in debug e in bench). Prima c'erano solo l'engine e i visori: mancavano
 * Jetpack Ink, CameraX, Tesseract (da `engine-viewer-all`), Media3, ZXing e LiteRT-LM.
 */
class GalleryLicensesTest {
  /**
   * R36 · I crediti di serie seguono la lingua della JVM (`FluidLanguage.current`, F8.53): la prova li vuole italiani,
   * come sul PC dove è nata. Su una macchina in `C.UTF-8` leggeva i nomi inglesi («and», «or») e falliva.
   */
  @get:Rule
  val italianLocale = object : ExternalResource() {
    private var previous: Locale? = null
    override fun before() {
      previous = Locale.getDefault()
      Locale.setDefault(Locale.ITALY)
    }
    override fun after() {
      previous?.let(Locale::setDefault)
    }
  }

  @Test
  fun `Voice Glow e Distortion Waves condividono il credito prima del filtro della galleria`() {
    val credit = FluidEngineLicenses.single { it.name == "Libraries.dev" }
    assertEquals("Jakub Antalik", credit.author)
    assertEquals("MIT", credit.licence)
    assertTrue("Voice Glow" in credit.role && "Distortion Waves" in credit.role)
    assertEquals(credit, GalleryLicenses.single { it.name == credit.name })
  }

  @Test
  fun `R1 - i crediti della galleria hanno le librerie di ogni modulo incluso`() {
    val modules = mapOf(
      "engine-ui" to FluidEngineLicenses,
      "visori" to VisoriLicenses,
      "engine-viewer-ocr" to FluidOcrLicenses,
      // R11-fix · F8.31: il PDF completo (PDFium) arriva con engine-viewer-all.
      "engine-viewer-pdf" to FluidPdfLicenses,
      "engine-ink" to FluidInkLicenses,
      "engine-scan" to FluidScanLicenses,
      "engine-playback" to FluidPlaybackLicenses,
      "engine-qr" to FluidQrLicenses,
      "engine-search-semantic" to FluidSemanticSearchLicenses,
    )
    val missing = modules.flatMap { (module, list) -> list.filter { it !in GalleryLicenses }.map { "$module: ${it.name}" } }
    assertTrue("mancano nei crediti: $missing", missing.isEmpty())
    assertEquals("una riga per opera", GalleryLicenses.size, GalleryLicenses.distinctBy { it.name to it.licence }.size)
  }

  /**
   * R6 W1 (Opus, difetto 4): `libpdfium.so` di engine-viewer-pdf (la build `chromium/6322` di
   * bblanchon/pdfium-binaries) porta compilate dentro di sé altre librerie, e i crediti nominavano solo PDFium e il
   * collegamento JNI. L'elenco viene dalle stringhe del binario, per tutte e quattro le architetture
   * (LICENSES/PDFium.md). FreeType (la FTL) e libjpeg-turbo (la licenza IJG) chiedono anche una frase precisa nei
   * crediti, e la riga della pagina mostra l'autore.
   */
  @Test
  fun `R6 - i crediti del PDF nominano le librerie dentro libpdfium`() {
    val inside = listOf("FreeType", "OpenJPEG", "libjpeg-turbo", "Little CMS", "zlib", "ICU", "Abseil", "cpu_features",
      "Anti-Grain Geometry", "LLVM libc++, libc++abi e libunwind")
    val names = FluidPdfLicenses.map { it.name }
    val missing = (listOf("PDFium", "PdfiumAndroidKt") + inside).filter { it !in names }
    assertTrue("mancano nei crediti del PDF: $missing", missing.isEmpty())
    fun author(name: String) = FluidPdfLicenses.single { it.name == name }.author
    // F8.31b: l'anno è quello della versione di FreeType dentro la build (la 2.15.0 della chromium/8179 è del 2026).
    assertTrue("FreeType: la riga dei crediti della FTL",
      "Portions of this software are copyright © 2026 The FreeType Project (www.freetype.org). All rights reserved." in
        author("FreeType"))
    assertTrue("libjpeg-turbo: la frase della licenza IJG",
      "This software is based in part on the work of the Independent JPEG Group." in author("libjpeg-turbo"))
    // Arrivano anche nella pagina della galleria: zlib è la stessa riga di engine-viewer-archive, e resta una.
    val notShown = FluidPdfLicenses.filter { it !in GalleryLicenses }.map { it.name }
    assertTrue("mancano nei crediti della galleria: $notShown", notShown.isEmpty())
    assertEquals("zlib una volta sola", 1, GalleryLicenses.count { it.name == "zlib" })
  }

  /**
   * F8.31b: `libpdfium.so` passa alla build `chromium/8179` di bblanchon/pdfium-binaries (PDFium 160.0.8179.0,
   * 23/11/2026). Rispetto alla 6322 dentro ci sono cinque librerie in più, prese dai `BUILD.gn` di PDFium al ramo 8179 e
   * cercate nel binario (LICENSES/PDFium.md): il decodificatore di Brotli, Highway, libyuv, Dragonbox e fast_float. ICU
   * 78 ha la licenza Unicode v3. Tutte arrivano anche nella pagina della galleria.
   */
  @Test
  fun `F8p31b - i crediti del PDF seguono la build chromium 8179`() {
    val added = mapOf(
      "Brotli" to "MIT",
      "Highway" to "Apache-2.0 o BSD-3-Clause",
      "libyuv" to "BSD-3-Clause",
      "Dragonbox" to "Apache-2.0 WITH LLVM-exception o BSL-1.0",
      "fast_float" to "Apache-2.0, BSL-1.0 o MIT",
    )
    val licences = FluidPdfLicenses.associate { it.name to it.licence }
    assertEquals("le librerie nuove della 8179, con la loro licenza", added, added.keys.associateWith { licences[it] })
    assertEquals("ICU 78: la licenza Unicode v3", "Unicode-3.0 e ICU", licences["ICU"])
    assertEquals("una riga per libreria", FluidPdfLicenses.size, FluidPdfLicenses.distinctBy { it.name }.size)
    val notShown = FluidPdfLicenses.filter { it !in GalleryLicenses }.map { it.name }
    assertTrue("mancano nei crediti della galleria: $notShown", notShown.isEmpty())
  }
}
