package dev.antigravity.fluidengine.viewer.pdf

import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R38 · E-127 di Pampa Archive · **`encrypted` stabile sul PDF.** Dopo lo sblocco `FluidPagePassword.locked` torna falso e
 * niente diceva che il file era cifrato; riaperto già con la password giusta (la ricreazione) non era nemmeno passato da
 * chiuso. `FluidPdfDocument.encrypted` è vero se il documento si è aperto chiuso dalla password **o** se le proprietà dicono
 * che ha una password (`passwordProtected`, che dopo lo sblocco c'era già: E-127 era coperta in parte).
 *
 * PDFium gira solo nel processo isolato del telefono: qui la regola pura e il collegamento del documento al membro (che
 * il documento lo ridefinisce, non tiene quello di serie). La trappola di `LiveTextRichPages` è in `engine-viewer-ocr`.
 *
 * Rossa sulla base `cf4862a0` per compilazione (`encrypted`, `fluidPdfEncrypted` non c'erano).
 */
class R38E127EncryptedTest {

  @Test fun `aperto chiuso dalla password - cifrato, anche dopo lo sblocco`() {
    assertTrue(fluidPdfEncrypted(lockedAtOpen = true, properties = null))
    assertTrue(fluidPdfEncrypted(lockedAtOpen = true, properties = FluidPdfProperties(pageCount = 3, passwordProtected = false)))
  }

  @Test fun `riaperto gia' con la password giusta - cifrato dalle proprieta'`() {
    assertTrue(fluidPdfEncrypted(lockedAtOpen = false, properties = FluidPdfProperties(pageCount = 3, passwordProtected = true)))
  }

  @Test fun `un PDF senza password non e' cifrato`() {
    assertFalse(fluidPdfEncrypted(lockedAtOpen = false, properties = FluidPdfProperties(pageCount = 3)))
    assertFalse(fluidPdfEncrypted(lockedAtOpen = false, properties = null))
  }

  @Test fun `il documento ridefinisce encrypted, non tiene quello di serie dell'interfaccia`() {
    val method = FluidPdfDocument::class.java.getMethod("getEncrypted")
    assertEquals(FluidPdfDocument::class.java, method.declaringClass)
    assertTrue("il membro dell'interfaccia è di serie", FluidPagePassword::class.java.getMethod("getEncrypted").isDefault)
  }
}
