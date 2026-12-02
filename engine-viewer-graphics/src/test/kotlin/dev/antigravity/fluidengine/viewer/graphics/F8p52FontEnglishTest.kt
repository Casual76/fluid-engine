package dev.antigravity.fluidengine.viewer.graphics

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** F8.52 · Il provino di un carattere in inglese: la frase, i segni, le lingue e le righe del pannello. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class F8p52FontEnglishTest {
  @After fun tearDown() {
    // F8.53: torna a «segue la lingua»; rimettere `FluidGraphicsStrings()` la inchioderebbe in italiano per le prove dopo.
    FluidGraphicsStrings::class.java.getDeclaredField("explicit").apply { isAccessible = true }.set(null, null)
  }

  private fun bytes(name: String): ByteArray = checkNotNull(javaClass.getResourceAsStream("/corpus/$name")).use { it.readBytes() }

  @Test fun `il provino in inglese`() {
    FluidGraphicsStrings.current = FluidGraphicsStrings.english()
    val face = FontFile(bytes("studio-variable.ttf")).faces.single()
    assertEquals("The quick brown fox jumps over the lazy dog", face.preview.sentence)
    assertEquals(listOf("English"), face.preview.languages)
    assertEquals(".,:;!?-+()&@#%='/€",
      face.preview.groups.single { it.label == FluidGraphicsStrings.english().fonts.symbols }.characters)
    val rows = face.details().associate { it.label to it.value }
    assertEquals("Fluid Engine test corpus", rows["Designer"])
    assertEquals("Version 1.1", rows["Version"])
    assertEquals("CC0-1.0", rows["License"])
    assertEquals("Yes", face.facts("TTF").single { it.label == "Variable" }.value)
  }
}
