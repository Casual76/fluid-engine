package dev.antigravity.fluidengine.sample.r39

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferFailureAction
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferLabels
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransferTags
import dev.antigravity.fluidengine.ui.fluid.transfer.FluidTransfersPage
import dev.antigravity.fluidengine.ui.fluid.transfer.LocalFluidTransferLabels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h880dp-xhdpi")
class R39E169FailedButtonsTest : R39TransferScene() {
  private val grant = "Dai l’accesso alla cartella di origine"

  private fun page(count: Int, scale: Float) {
    val items = List(count) { FluidTransferItem("$it", "Foto $it", FluidTransferDirection.Copy, FluidTransferState.Failed) }
    show(scale) {
      FluidTransfersPage(
        items, controls, openFailed = true,
        failureAction = { item -> FluidTransferFailureAction(grant) { calls += "grant:${item.id}" } },
        onOpen = { calls += "open:${it.id}" },
      )
    }
  }

  // Un solo bersaglio per nome nella riga giusta, nell'albero unito.
  private fun button(id: String, label: String) = compose.onNode(
    hasText(label) and hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button) and
      hasAnyAncestor(hasTestTag(FluidTransferTags.row(id))),
  ).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)

  @Test fun testoGrandeDueTastiEUnaRigaApribile() {
    page(1, 2f)
    val retry = button("0", "Riprova")
    val extra = button("0", grant)
    assertTrue(retry.fetchSemanticsNode().boundsInRoot.bottom <= extra.fetchSemanticsNode().boundsInRoot.top)
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(grant, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val text = layouts.single()
    assertTrue(text.lineCount > 1 && !text.didOverflowHeight)
    for (line in 0 until text.lineCount) {
      assertTrue(!text.isLineEllipsized(line) && text.getLineRight(line) <= text.size.width + 1f)
    }
    assertEquals(grant.length, text.getLineEnd(text.lineCount - 1))
    retry.performTouchInput { click() }
    advance(400)
    extra.performTouchInput { click() }
    advance(400)
    compose.onNodeWithText("Foto 0", useUnmergedTree = true).performTouchInput { click() }
    advance(400)
    assertEquals(listOf("retry:0", "grant:0", "open:0"), calls)
  }

  @Test fun etichetteDellaLinguaSceltaAncheSenzaDettaglio() {
    val item = FluidTransferItem("c", "Photo", FluidTransferDirection.Copy, FluidTransferState.Failed)
    val english = FluidTransferLabels.english()
    show {
      CompositionLocalProvider(LocalFluidTransferLabels provides english) {
        FluidTransfersPage(listOf(item), controls, openFailed = true,
          failureAction = { FluidTransferFailureAction("Grant access") { calls += "grant:c" } })
      }
    }
    button("c", english.retry).performSemanticsAction(SemanticsActions.OnClick)
    button("c", "Grant access").performSemanticsAction(SemanticsActions.OnClick)
    assertEquals(listOf("retry:c", "grant:c"), calls)
  }

  @Test fun dueRigheStesseEtichetteOgniComandoUnaVolta() = checkRows(1f)
  @Test fun dueRigheConTestoGrande() = checkRows(2f)

  private fun checkRows(scale: Float) {
    page(2, scale)
    for (id in listOf("1", "0")) {
      val row = compose.onNodeWithTag(FluidTransferTags.row(id)).fetchSemanticsNode()
      val menu = row.config[SemanticsActions.CustomActions]
      assertEquals(listOf("Riprova", grant, "Apri"), menu.map { it.label })
      assertTrue(SemanticsProperties.Text !in row.config)
      button(id, grant).performSemanticsAction(SemanticsActions.OnClick)
      button(id, "Riprova").performSemanticsAction(SemanticsActions.OnClick)
      compose.runOnIdle { menu.forEach { assertTrue(it.action()) } }
      assertEquals(listOf("grant:$id", "retry:$id", "retry:$id", "grant:$id", "open:$id"), calls)
      calls.clear()
    }
  }
}
