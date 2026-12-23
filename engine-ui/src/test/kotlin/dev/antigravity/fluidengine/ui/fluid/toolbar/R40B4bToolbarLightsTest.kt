package dev.antigravity.fluidengine.ui.fluid.toolbar

import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R40-B4b · Le luci dei tasti che la barra ricorda (N. 5): una per tasto in barra o che ne sta uscendo, e basta. Una barra
 * i cui tasti cambiano id a ogni documento non deve crescere per sempre; un tasto che torna a meta' uscita ritrova la sua.
 */
class R40B4bToolbarLightsTest {
  private val textWidth: (String) -> Float = { it.length * 10f + FluidToolbarDefaults.TextPadding.value * 2f }

  private fun bar(vararg ids: String): FluidToolbarResolved = resolveFluidToolbar(
    fluidToolbarModel(buildFluidToolbar(null) {
      for (id in ids) button(id, if (id == "fermo") FluidIcons.Edit else FluidIcons.Favorite, id, onClick = {})
    }, textWidth), 400f, metrics = fluidToolbarMetrics())

  private fun FluidToolbarMemory.lights(): Set<Any> {
    val field = FluidToolbarMemory::class.java.getDeclaredField("dims").apply { isAccessible = true }
    return (field.get(this) as Map<*, *>).keys.mapTo(HashSet()) { it!! }
  }

  /** Mostra [ids] come fa la barra: lo stato nuovo, poi la luce di ogni tasto. */
  private fun FluidToolbarMemory.show(vararg ids: String, motion: FluidToolbarMotion = FluidToolbarMotion.Full) {
    update(bar(*ids), motion)
    for (id in ids) dimOf(id, true)
  }

  @Test fun `un id nuovo a ogni documento non fa crescere la barra`() {
    for (motion in listOf(FluidToolbarMotion.Full, FluidToolbarMotion.Reduced)) {
      val memory = FluidToolbarMemory()
      repeat(50) { n ->
        memory.show("fermo", "documento$n", motion = motion)
        for (ghost in memory.ghosts) memory.forget(ghost)
      }
      assertEquals("$motion", setOf<Any>("fermo", "documento49"), memory.lights())
    }
  }

  @Test fun `la luce di chi sta uscendo resta fino alla fine dell'uscita`() {
    val memory = FluidToolbarMemory()
    memory.show("fermo", "salva")
    memory.show("fermo")
    assertTrue("sta uscendo", memory.ghosts.any { it.element.item.id == "salva" })
    assertTrue("la luce c'e' ancora", "salva" in memory.lights())
    for (ghost in memory.ghosts) memory.forget(ghost)
    assertEquals(setOf<Any>("fermo"), memory.lights())
  }

  @Test fun `chi torna a meta' uscita ritrova la sua luce, chi torna dopo ne ha una nuova`() {
    val memory = FluidToolbarMemory()
    memory.show("fermo", "salva")
    val light = memory.dimOf("salva", true)
    memory.show("fermo")
    memory.update(bar("fermo", "salva"), FluidToolbarMotion.Full)
    assertSame("a meta' uscita", light, memory.dimOf("salva", true))
    memory.show("fermo")
    for (ghost in memory.ghosts) memory.forget(ghost)
    memory.update(bar("fermo", "salva"), FluidToolbarMotion.Full)
    val back = memory.dimOf("salva", false)
    assertNotSame("dopo l'uscita", light, back)
    assertEquals("nasce gia' al suo posto", 0f, back.on, 0f)
  }
}
