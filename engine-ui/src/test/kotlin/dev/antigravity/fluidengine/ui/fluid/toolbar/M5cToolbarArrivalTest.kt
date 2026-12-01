package dev.antigravity.fluidengine.ui.fluid.toolbar

import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.GlassContentDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5c · Un tasto nuovo in un vetro che c'era e che si allarga **arriva col vetro**, come quello che prende il posto di un
 * tasto che esce (`FluidToolbarMemory.arrivals`, che segue il centro del vetro in viaggio e ne è ritagliato): nasce dal
 * vetro degli altri, come in iOS 26 quando cambiano le azioni della barra (il gruppo si allarga e il tasto esce dalla
 * capsula).
 *
 * Alessio sul Tab S9 (R13), nella prova «Barre fra pagine», da «Allegato» (Modifica e Preferito, due vetri) a «Gruppo»
 * (Modifica, Condividi e Preferito in una capsula): «il terzo compare dal niente invece di nascere dagli altri due col
 * morph del vetro». Il piano fa già il morph (il vetro di Modifica cresce, quello di Preferito confluisce in lui: lo dice
 * `M5cToolbarGrowTest`), ma fino a M5c Condividi entrava per conto suo (`entersBlurred`), sfocato al suo posto d'arrivo
 * su un orologio suo, da scala 0,75 («dal nulla», la grammatica di R7 per un'icona che ne sostituisce un'altra).
 * Un tasto in un vetro **nuovo**, invece, continua a nascere col suo vetro dal fianco del vicino (Note → Nota).
 */
class M5cToolbarArrivalTest {
  private val textWidth: (String) -> Float = { it.length * 10f + FluidToolbarDefaults.TextPadding.value * 2f }

  private fun model(onBack: (() -> Unit)? = null, block: FluidToolbarScope.() -> Unit): FluidToolbarModel =
    fluidToolbarModel(buildFluidToolbar(onBack, block), textWidth)

  private fun resolve(model: FluidToolbarModel) = resolveFluidToolbar(model, 400f, metrics = fluidToolbarMetrics())

  /** «Allegato» della prova «Barre fra pagine»: due vetri. */
  private val attachment: FluidToolbarScope.() -> Unit = {
    button("lead", FluidIcons.Edit, "Modifica", onClick = {})
    spacer()
    button("trail", FluidIcons.Favorite, "Preferito", onClick = {})
  }

  /** «Gruppo»: i tre tasti in una capsula. */
  private val group: FluidToolbarScope.() -> Unit = {
    button("lead", FluidIcons.Edit, "Modifica", onClick = {})
    button("mid", FluidIcons.IosShare, "Condividi", onClick = {})
    button("trail", FluidIcons.Favorite, "Preferito", onClick = {})
  }

  @Test fun `da due tasti a tre, il terzo arriva col vetro che si allarga`() {
    val memory = FluidToolbarMemory()
    val before = resolve(model(onBack = {}, block = attachment))
    memory.update(before, FluidToolbarMotion.Full)
    val leadGlass = memory.glassIds.getValue(before.element("lead")!!.groupId!!)
    val after = resolve(model(onBack = {}, block = group))
    memory.update(after, FluidToolbarMotion.Full)
    // La capsula è il vetro di Modifica che si allarga (il morph del piano parte da lì).
    assertEquals(leadGlass, memory.glassIds.getValue(after.element("mid")!!.groupId!!))
    assertTrue("Condividi deve arrivare col vetro, non entrare per conto suo: arrivi ${memory.arrivals.keys}",
      "mid" in memory.arrivals)
    // Chi c'era non arriva: viaggia al suo posto nuovo (Modifica) o resta (Preferito).
    assertTrue(memory.arrivals.keys.none { it == "lead" || it == "trail" })
    // E nasce dalla cucitura fra i due vetri di prima, a metà dello spazio fra Modifica e Preferito.
    val lead = before.element("lead")!!
    val trail = before.element("trail")!!
    assertEquals((lead.leftDp + lead.widthDp + trail.leftDp) / 2f, memory.arrivalSeams.getValue("mid"), 0.01f)
  }

  @Test fun `un gruppo che guadagna un tasto lo fa uscire dalla capsula`() {
    val memory = FluidToolbarMemory()
    val two = resolve(model {
      button("a", FluidIcons.Edit, "A", onClick = {})
      button("b", FluidIcons.Favorite, "B", onClick = {})
    })
    memory.update(two, FluidToolbarMotion.Full)
    memory.update(resolve(model {
      button("a", FluidIcons.Edit, "A", onClick = {})
      button("b", FluidIcons.Favorite, "B", onClick = {})
      button("c", FluidIcons.IosShare, "C", onClick = {})
    }), FluidToolbarMotion.Full)
    assertTrue("il tasto nuovo esce dalla capsula che si allarga: arrivi ${memory.arrivals.keys}", "c" in memory.arrivals)
    // Dal bordo della capsula di prima, dalla parte di B.
    val b = two.element("b")!!
    assertEquals(b.leftDp + b.widthDp, memory.arrivalSeams.getValue("c"), 0.01f)
    // Finito l'arrivo, la cucitura se ne va con lui.
    memory.finishArrival(memory.arrivals.getValue("c"))
    assertTrue(memory.arrivalSeams.isEmpty())
  }

  @Test fun `la cucitura e la corsa dalla cucitura`() {
    assertEquals(105f, fluidToolbarSeam(100f, 110f)!!, 0f)
    assertEquals(100f, fluidToolbarSeam(100f, null)!!, 0f)
    assertEquals(110f, fluidToolbarSeam(null, 110f)!!, 0f)
    assertNull(fluidToolbarSeam(null, null))
    val end = GlassContentDefaults.EnterEnd
    assertEquals("parte dalla cucitura", 330f, fluidToolbarSeamCenter(330f, 315f, 0f), 0f)
    assertEquals("arriva al suo posto", 315f, fluidToolbarSeamCenter(330f, 315f, end), 0.001f)
    assertTrue("veloce all'inizio", fluidToolbarSeamCenter(330f, 315f, end / 4f) < 322.5f)
    assertEquals("si vede dal primo fotogramma", GlassContentDefaults.EnterAt, fluidToolbarSeamPhase(0f), 0f)
    assertEquals(end, fluidToolbarSeamPhase(end), 0.0001f)
  }

  @Test fun `un tasto in un vetro nuovo nasce col suo vetro, e la prima posa non anima niente (controllo)`() {
    val memory = FluidToolbarMemory()
    val first = resolve(model { button("trail", FluidIcons.MoreHoriz, "Opzioni", onClick = {}) })
    memory.update(first, FluidToolbarMotion.Full)
    assertTrue("la prima posa non ha arrivi", memory.arrivals.isEmpty())
    memory.update(resolve(model(onBack = {}) {
      button("lead", FluidIcons.IosShare, "Condividi", onClick = {})
      spacer()
      button("trail", FluidIcons.MoreHoriz, "Opzioni", onClick = {})
    }), FluidToolbarMotion.Full)
    assertTrue("il vetro nuovo lo porta il piano: ${memory.arrivals.keys}", "lead" !in memory.arrivals)
  }

  @Test fun `col movimento ridotto nessun arrivo nuovo (controllo)`() {
    val memory = FluidToolbarMemory()
    memory.update(resolve(model(onBack = {}, block = attachment)), FluidToolbarMotion.Reduced)
    memory.update(resolve(model(onBack = {}, block = group)), FluidToolbarMotion.Reduced)
    assertTrue(memory.arrivals.isEmpty())
  }
}
