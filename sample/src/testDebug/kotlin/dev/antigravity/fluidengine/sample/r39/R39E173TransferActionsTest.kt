package dev.antigravity.fluidengine.sample.r39

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xhdpi")
class R39E173TransferActionsTest : R39TransferScene() {
  @Test fun pausaERiprendiRaggiungibiliUnaVoltaNellaRigaGiusta() {
    val running = FluidTransferItem("a", "Foto", FluidTransferDirection.Copy, FluidTransferState.Running, 25, 100)
    val paused = running.copy(id = "b", title = "Video", state = FluidTransferState.Paused)
    show { FluidTransfersPage(listOf(running, paused), controls) }
    for ((id, name) in listOf("a" to "Pausa", "b" to "Riprendi")) {
      val description = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions) and
        hasAnyAncestor(hasTestTag(FluidTransferTags.row(id)))).fetchSemanticsNode()
      val actions = description.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
      assertEquals(listOf(name, "Annulla"), actions.map { it.label })
      compose.onNode(hasText(name) and hasClickAction()).assertDoesNotExist()
      compose.runOnIdle { assertTrue(actions.single { it.label == name }.action()) }
    }
    assertEquals(listOf("pause:a", "resume:b"), calls)
  }
}
