package dev.antigravity.fluidengine.sharein

import org.junit.Assert.assertEquals
import org.junit.Test

class R39E157SheetNamesTest {
  private fun status(labels: FluidShareInLabels, vararg names: String): String {
    val state = FluidShareInState(FluidShareInPolicy()).apply {
      incoming = FluidIncoming.Unsupported(FluidShareInProblem.UnsafeUri, names = names.toList())
      phase = FluidShareInPhase.Nothing
    }
    return statusText(state, labels, failed = false)
  }

  @Test fun ilFoglioElencaINomiRipulitiNellaLinguaScelta() {
    for (labels in listOf(FluidShareInLabels(), FluidShareInLabels.english())) {
      assertEquals(
        labels.rejected.format("fo_to.jpg (${labels.unsafe}), note.pdf (${labels.unsafe})"),
        status(labels, "fo\u202Eto.jpg", "note.pdf"),
      )
    }
  }

  @Test fun senzaNomiRestaIlSoloMotivo() {
    val labels = FluidShareInLabels()
    assertEquals(labels.rejected.format(labels.unsafe), status(labels))
  }
}
