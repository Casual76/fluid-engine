package dev.antigravity.fluidengine.viewer.ar

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R39 · E-153 (Pampa Archive, F11.1) · ARCore dice le sue coordinate Maven (`com.google.ar:core`, la libreria che
 * `engine-viewer-ar` dichiara), in italiano e in inglese: un'app che costruisce la sua lista di librerie dal resoconto di
 * `licensee` toglie quella riga e non mostra ARCore due volte.
 */
class R39E153ArMavenTest {
  @Test fun `ARCore ha le sue coordinate Maven in tutte e due le lingue`() {
    assertEquals(listOf("com.google.ar:core"), FluidArViewerLicensesItalian.map { it.maven })
    assertEquals(listOf("com.google.ar:core"), FluidArViewerLicensesEnglish.map { it.maven })
    assertEquals(listOf("com.google.ar:core"), FluidArViewerLicensesItalian.single().mavenCoordinates)
  }
}
