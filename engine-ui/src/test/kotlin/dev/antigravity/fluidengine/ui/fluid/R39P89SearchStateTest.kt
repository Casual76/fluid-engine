package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.runtime.mutableStateOf
import dev.antigravity.fluidengine.ui.fluid.toolbar.ToolbarSearchKeyFace
import dev.antigravity.fluidengine.ui.fluid.toolbar.toolbarSearchKeyFace
import org.junit.Assert.*
import org.junit.Test

class R39P89SearchStateTest {
  @Test fun copiaEIdentitaDellaBozza() {
    val text = mutableStateOf("una")
    val spec = FluidSearchSpec("", { text.value = it }).withQuery(text)
    val open = spec.copy(active = true)
    val fixed = spec.copy(query = "fissa")
    val hash = spec.hashCode()
    spec.onQueryChange("due")
    assertEquals("due", spec.query)
    assertEquals("due", open.component1())
    assertEquals("fissa", fixed.query)
    assertEquals(hash, spec.hashCode())
    assertEquals(spec, open.copy(active = false))
    assertNotEquals(spec, spec.withQuery(mutableStateOf("due")))
  }

  @Test fun invioDisponibileAncheConIlCampoChiuso() {
    val text = mutableStateOf("")
    val spec = FluidSearchSpec.assistant("", { text.value = it }, {}, composer = FluidComposerSlots())
      .withQuery(text)
    assertNull(toolbarSearchKeyFace(spec))
    assertEquals(ToolbarSearchKeyFace.Close, toolbarSearchKeyFace(spec.copy(active = true)))
    text.value = "Ciao"
    assertEquals(ToolbarSearchKeyFace.Send, toolbarSearchKeyFace(spec))
    assertEquals(ToolbarSearchKeyFace.Send, toolbarSearchKeyFace(spec.copy(active = true)))
    text.value = ""
    assertNull(toolbarSearchKeyFace(spec))
  }
}
