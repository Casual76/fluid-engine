package dev.antigravity.fluidengine.ui.fluid.activity

import dev.antigravity.fluidengine.ui.fluid.viewer.FluidMediaErrorStrings
import dev.antigravity.fluidengine.ui.fluid.viewer.fluidMediaKnownContainer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.111 · Le parti pure di E-81 ed E-83 di Pampa Archive: TalkBack dice cosa aspetta un lavoro fermo sulla persona
 * ([FluidActivity.attention]) al posto di «In pausa», e la frase del codice 3003 di Media3 dipende dal tipo che il file
 * dichiara ([FluidMediaErrorStrings.describe] con `expected`). Usa le API nuove: le prove rosse sulla base sono quelle di
 * `F8p111TransferPillTest` (sample) e `F8p111MediaContainerTest` (engine-viewer).
 */
class F8p111AttentionSpeechTest {
  private val labels = FluidActivityLabels()

  private fun transfer(paused: Boolean = false, attention: Boolean = false) = FluidActivity(
    id = "transfers", kind = FluidActivityKind.Transfer, progress = { 0f }, title = "Contratti",
    detail = "Serve una scelta", paused = paused, attention = attention,
  )

  @Test fun `TalkBack dice cosa aspetta un lavoro fermo sulla persona`() {
    assertEquals("Serve una scelta, 0%", fluidActivitySpeech(FluidActivityDisplay(transfer(attention = true)), labels, "0%").state)
    // In pausa vince la pausa; senza nessuno dei due la riga resta fuori, com'era.
    assertEquals("In pausa, 0%", fluidActivitySpeech(FluidActivityDisplay(transfer(paused = true)), labels, "0%").state)
    assertEquals("0%", fluidActivitySpeech(FluidActivityDisplay(transfer()), labels, "0%").state)
    // L'esito vince su tutto.
    assertEquals("Fatto", fluidActivitySpeech(FluidActivityDisplay(transfer(attention = true), FluidActivityOutcome.succeeded()),
      labels, null).state)
  }

  @Test fun `il 3003 dipende dal tipo che il file dichiara`() {
    val words = FluidMediaErrorStrings()
    assertEquals(words.damagedOrUnsupported, words.describe(3003, "Source error", "video/mp4"))
    assertEquals(words.damagedOrUnsupported, words.describe(3003, null, "Gita.MOV"))
    assertEquals(words.unsupported, words.describe(3003, null, "video/x-ms-wmv"))
    assertEquals(words.unsupported, words.describe(3003))
    // Gli altri codici non guardano il tipo.
    assertEquals(words.damaged, words.describe(3001, null, "video/mp4"))
    assertEquals(words.unsupported, words.describe(3004, null, "video/mp4"))
    assertEquals(words.unsupported, words.describe(4005, null, "video/mp4"))
    assertEquals("The file may be damaged, or it uses a variant of the format that can’t be read here",
      FluidMediaErrorStrings.english().describe(3003, null, "audio/flac"))
  }

  @Test fun `i tipi conosciuti`() {
    for (known in listOf("video/mp4", "VIDEO/MP4; codecs=avc1", "audio/mpeg", "video/webm", "mkv", "Intervista.m4a",
      "primary:DCIM/Gita.mp4", "video/quicktime")) {
      assertTrue(known, fluidMediaKnownContainer(known))
    }
    for (unknown in listOf(null, "", "  ", "video/x-ms-wmv", "application/octet-stream", "Gita.wmv", "42", "image/jpeg")) {
      assertFalse("$unknown", fluidMediaKnownContainer(unknown))
    }
  }
}
