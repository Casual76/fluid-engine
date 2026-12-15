package dev.antigravity.fluidengine.sample.novita

import dev.antigravity.fluidengine.diagnostics.FluidDiagnosticsLicenses
import dev.antigravity.fluidengine.health.FluidHealthLicenses
import dev.antigravity.fluidengine.ink.FluidInkLicenses
import dev.antigravity.fluidengine.map.FluidMapLicenses
import dev.antigravity.fluidengine.playback.FluidPlaybackLicenses
import dev.antigravity.fluidengine.qr.FluidQrLicenses
import dev.antigravity.fluidengine.scan.FluidScanLicenses
import dev.antigravity.fluidengine.search.semantic.FluidSemanticSearchLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.viewer.archive.FluidArchiveLicensesEnglish
import dev.antigravity.fluidengine.viewer.archive.FluidArchiveLicensesItalian
import dev.antigravity.fluidengine.viewer.graphics.FluidGraphicsViewerLicensesEnglish
import dev.antigravity.fluidengine.viewer.graphics.FluidGraphicsViewerLicensesItalian
import dev.antigravity.fluidengine.viewer.ocr.FluidOcrLicensesEnglish
import dev.antigravity.fluidengine.viewer.ocr.FluidOcrLicensesItalian
import dev.antigravity.fluidengine.viewer.office.FluidOfficeLicensesEnglish
import dev.antigravity.fluidengine.viewer.office.FluidOfficeLicensesItalian
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicensesEnglish
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfLicensesItalian
import dev.antigravity.fluidengine.viewer.scene.FluidSceneViewerLicensesEnglish
import dev.antigravity.fluidengine.viewer.scene.FluidSceneViewerLicensesItalian
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R39 · E-153 (Pampa Archive, F11.1) · Le coordinate Maven delle librerie nelle liste dell'engine.
 *
 * `FluidLicense.maven` (`gruppo:nome`, più artefatti separati da una virgola) dice a un'app quali voci del suo resoconto di
 * `licensee` sono già nelle liste dell'engine, così «Librerie dell'archivio» non le ripete. Qui si controlla che ogni voce
 * che è una libreria Maven abbia le sue coordinate (quelle dichiarate dal modulo, o la libreria che la voce nomina), che le
 * voci che non lo sono (modelli, dati, codice nativo copiato, caratteri) non ne abbiano, e che l'inglese dica le stesse
 * coordinate dell'italiano.
 *
 * Le liste di `engine-viewer-ar` (ARCore) e di `engine-editor-select` (MediaPipe, Guava, Flogger, Protobuf) non stanno nel
 * sample: le provano `R39E153ArMavenTest` e `R39E153EditorSelectMavenTest` nei loro moduli.
 */
class R39E153MavenListsTest {
  private fun List<FluidLicense>.mavenByName(): Map<String, String?> = associate { it.name to it.maven }

  @Test fun `Jetpack Metrics, Ink, Media3, ZXing, Health Connect, CameraX, LiteRT-LM e MapLibre hanno le loro coordinate`() {
    assertEquals(mapOf("Jetpack Metrics (JankStats)" to "androidx.metrics:metrics-performance"), FluidDiagnosticsLicenses.mavenByName())
    assertEquals(
      mapOf(
        "Jetpack Ink (androidx.ink)" to
          "androidx.ink:ink-authoring, androidx.ink:ink-brush, androidx.ink:ink-geometry, androidx.ink:ink-rendering, androidx.ink:ink-strokes",
        "Jetpack Motion Prediction (androidx.input)" to "androidx.input:input-motionprediction",
      ),
      FluidInkLicenses.mavenByName(),
    )
    assertEquals(
      mapOf("AndroidX Media3 (session, ExoPlayer)" to "androidx.media3:media3-session, androidx.media3:media3-exoplayer"),
      FluidPlaybackLicenses.mavenByName(),
    )
    assertEquals(mapOf("ZXing" to "com.google.zxing:core"), FluidQrLicenses.mavenByName())
    assertEquals(
      mapOf("AndroidX Health Connect" to "androidx.health.connect:connect-client", "Guava" to "com.google.guava:guava"),
      FluidHealthLicenses.mavenByName(),
    )
    assertEquals(
      mapOf(
        "AndroidX CameraX" to
          "androidx.camera:camera-core, androidx.camera:camera-camera2, androidx.camera:camera-lifecycle, androidx.camera:camera-view",
      ),
      FluidScanLicenses.mavenByName(),
    )
    val semantic = FluidSemanticSearchLicenses.mavenByName()
    assertEquals("com.google.ai.edge.litertlm:litertlm-android", semantic["LiteRT-LM"])
    assertNull("un modello non e' una libreria Maven", semantic["EmbeddingGemma 2"])
    val map = FluidMapLicenses.mavenByName()
    assertEquals("org.maplibre.gl:android-sdk-opengl", map["MapLibre Native"])
    assertTrue("i dati e i servizi della mappa non sono Maven", map.filterKeys { it != "MapLibre Native" }.values.all { it == null })
  }

  @Test fun `i visori, Filament, Commons, XZ, AndroidSVG, ExifInterface, Tesseract, Leptonica e JavaCPP`() {
    val scene = FluidSceneViewerLicensesItalian.mavenByName()
    assertEquals(
      "com.google.android.filament:filament-android, com.google.android.filament:gltfio-android, com.google.android.filament:filament-utils-android",
      scene.getValue("Filament, gltfio e Filament Utils"),
    )
    val archive = FluidArchiveLicensesItalian.mavenByName()
    // Le due voci dei 7z cifrati ci sono solo nella variante con `SevenZipAes`: se ci sono, hanno le loro coordinate.
    if ("Apache Commons Compress, IO, Codec e Lang" in archive) {
      assertEquals(
        "org.apache.commons:commons-compress, commons-io:commons-io, commons-codec:commons-codec, org.apache.commons:commons-lang3",
        archive["Apache Commons Compress, IO, Codec e Lang"],
      )
    }
    if ("XZ for Java" in archive) assertEquals("org.tukaani:xz", archive["XZ for Java"])
    assertNull("libarchive e' copiata nel modulo, non Maven", archive["libarchive"])
    val graphics = FluidGraphicsViewerLicensesItalian.mavenByName()
    assertEquals("com.caverock:androidsvg-aar", graphics["AndroidSVG"])
    assertEquals("androidx.exifinterface:exifinterface", graphics["AndroidX ExifInterface"])
    val ocr = FluidOcrLicensesItalian.mavenByName()
    assertEquals("org.bytedeco:tesseract", ocr["Tesseract OCR"])
    assertEquals("org.bytedeco:leptonica", ocr["Leptonica"])
    assertEquals("org.bytedeco:javacpp", ocr["JavaCPP e JavaCPP Presets"])
    assertNull("il modello della lingua e' un dato", ocr["tessdata_fast (ita)"])
  }

  @Test fun `quello che non e' Maven non ha coordinate, le liste dell'engine, i caratteri, PDFium`() {
    assertTrue("le voci di engine-ui sono sorgenti copiati, caratteri e altro", FluidEngineLicenses.all { it.maven == null })
    assertTrue(FluidOfficeLicensesItalian.all { it.maven == null })
    assertTrue(FluidPdfLicensesItalian.all { it.maven == null })
  }

  @Test fun `l'inglese dice le stesse coordinate dell'italiano, voce per voce`() {
    val pairs = listOf(
      FluidSceneViewerLicensesItalian to FluidSceneViewerLicensesEnglish,
      FluidArchiveLicensesItalian to FluidArchiveLicensesEnglish,
      FluidGraphicsViewerLicensesItalian to FluidGraphicsViewerLicensesEnglish,
      FluidOcrLicensesItalian to FluidOcrLicensesEnglish,
      FluidOfficeLicensesItalian to FluidOfficeLicensesEnglish,
      FluidPdfLicensesItalian to FluidPdfLicensesEnglish,
    )
    for ((italian, english) in pairs) {
      assertEquals(italian.map { it.maven }, english.map { it.maven })
      assertEquals(italian.map { it.sourceUrl }, english.map { it.sourceUrl })
    }
  }

  @Test fun `ogni coordinata ha la forma gruppo nome, e nessuna e' scritta due volte nelle liste del sample`() {
    val lists = listOf(
      FluidDiagnosticsLicenses, FluidHealthLicenses, FluidInkLicenses, FluidMapLicenses, FluidPlaybackLicenses, FluidQrLicenses, FluidScanLicenses,
      FluidSemanticSearchLicenses, FluidSceneViewerLicensesItalian, FluidArchiveLicensesItalian,
      FluidGraphicsViewerLicensesItalian, FluidOcrLicensesItalian, FluidOfficeLicensesItalian, FluidPdfLicensesItalian,
    )
    val all = lists.flatten().flatMap { it.mavenCoordinates }
    for (coordinate in all) {
      assertTrue("«$coordinate» non e' gruppo:nome", Regex("""[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+""").matches(coordinate))
    }
    assertEquals("coordinate doppie: ${all.groupBy { it }.filterValues { it.size > 1 }.keys}", all.size, all.toSet().size)
  }
}
