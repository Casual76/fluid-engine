package dev.antigravity.fluidengine.ui.fluid.toolbar

import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.icons.Drafts
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.110 (M-117 e M-118 di Pampa Mail) · Solo le API che c'erano già: la prova gira anche sulla base (`base-r30i`), dove
 * cade (il conteggio finisce in «Altro» col testo grande, l'icona di «letti» è sempre la busta con la spunta).
 *
 * **M-117.** Al 200% il conteggio «N selezionati» era il primo pezzo a finire in «···», perché la frase intera non ci stava
 * e l'unica mossa era farlo uscire. Ora la barra lo **accorcia da sé al solo numero** prima di mandarlo in «Altro»: il
 * conteggio esce soltanto se nemmeno il numero ci sta. Le larghezze sono finte e dichiarate (9 dp per carattere per la
 * scala, più i margini del tasto), come nelle altre prove della barra.
 *
 * **M-118.** L'icona del tasto «letti / non letti» di Mail è quella dello stato verso cui porta.
 */
class F8p110CountAndMarkTest {

  private val metrics = fluidToolbarMetrics()
  private val noop: () -> Unit = {}

  private fun textWidth(scale: Float): (String) -> Float =
    { it.length * 9f * scale + FluidToolbarDefaults.TextPadding.value * 2f }

  /** La selezione di Mail: in basso al posto della tab bar, con le sue azioni; la barra in alto ha solo i tre posti della selezione. */
  private fun mail(
    count: Int? = 12,
    all: Boolean = false,
    labels: FluidSelectionLabels = FluidSelectionLabels(),
  ) = buildFluidScreenToolbar(onBack = noop) {
    val state = FluidSelectionState<Int>().apply { if (all) selectAll() else select(1) }
    selection(state, count = count, onSelectAll = noop, onDone = noop, labels = labels,
      actions = FluidSelectionActions.mail(onDelete = noop, onArchive = noop, onMove = noop, onMarkRead = noop,
        labels = FluidSelectionActionLabels()))
  }

  private fun top(declaration: FluidToolbarDeclaration, width: Float, scale: Float = 1f) =
    resolveFluidToolbarFitting(fluidToolbarModel(declaration, textWidth(scale)), width, metrics = metrics, bar = FluidToolbarBar.Top)

  private fun FluidToolbarResolved.visible(id: Any) = elements.any { it.item.id == id && !it.inOverflow }
  private fun FluidToolbarResolved.hidden(id: Any) = overflow.any { it.id == id }
  private fun FluidToolbarResolved.countLabel() = elements.firstOrNull { it.item.id == FluidSelectionToolbarIds.Count && !it.inOverflow }?.item?.label

  // --- M-117 · il conteggio ----------------------------------------------------------------------------------------------

  @Test fun `su un telefono al 200 per cento il conteggio resta in barra come numero`() {
    val bar = top(mail(), 412f, scale = 2f)
    assertTrue("al 200% su 412 dp il conteggio è finito in «Altro»: ${bar.overflow.map { it.id }}", bar.visible(FluidSelectionToolbarIds.Count))
    assertEquals("il conteggio in barra è il solo numero", "12", bar.countLabel())
    assertTrue("«Seleziona tutto» resta", bar.visible(FluidSelectionToolbarIds.SelectAll))
    assertTrue("«Fine» resta", bar.visible(FluidSelectionToolbarIds.Toggle))
    assertTrue("la riga ci sta", bar.fits)
  }

  @Test fun `a testo normale il conteggio resta la frase intera`() {
    for (width in listOf(412f, 600f, 900f)) {
      val bar = top(mail(), width)
      assertEquals("$width dp: la frase intera", "12 selezionati", bar.countLabel())
    }
  }

  @Test fun `il conteggio esce solo quando nemmeno il numero ci sta`() {
    // La stessa barra con il numero già come frase intera: dove questa lo tiene fuori, il conteggio vero può uscire; dove
    // questa lo tiene dentro, il vero deve restare in barra (intero o corto).
    val numberOnly = FluidSelectionLabels(none = "0", count = { it.toString() }, all = "Tutti")
    for (width in listOf(200f, 260f, 320f, 360f, 412f, 500f, 600f, 900f)) for (scale in listOf(1f, 1.3f, 1.5f, 2f, 3f)) {
      val real = top(mail(), width, scale)
      val short = top(mail(labels = numberOnly), width, scale)
      if (short.visible(FluidSelectionToolbarIds.Count)) {
        assertTrue("$width dp al ${(scale * 100).toInt()}%: il numero ci sta ma il conteggio è in «Altro»",
          real.visible(FluidSelectionToolbarIds.Count))
      }
      if (real.hidden(FluidSelectionToolbarIds.Count)) {
        assertTrue("$width dp al ${(scale * 100).toInt()}%: il conteggio è uscito ma il numero ci stava",
          !short.visible(FluidSelectionToolbarIds.Count))
      }
    }
  }

  @Test fun `con le parole inglesi il conteggio corto e' il numero`() {
    val bar = top(mail(labels = FluidSelectionLabels.english()), 412f, scale = 2f)
    assertEquals("12", bar.countLabel())
    val full = top(mail(labels = FluidSelectionLabels.english()), 412f)
    assertEquals("12 selected", full.countLabel())
  }

  @Test fun `senza il totale la forma corta e' Tutti`() {
    // «Tutti selezionati» al 200% non ci sta su 412 dp; «Tutti» sì.
    val bar = top(mail(count = null, all = true), 412f, scale = 2f)
    assertEquals("Tutti", bar.countLabel())
    val full = top(mail(count = null, all = true), 412f)
    assertEquals("Tutti selezionati", full.countLabel())
  }

  @Test fun `la frase intera resta il testo letto dall'accessibilita`() {
    // Il modello corto cambia la scritta disegnata, non il titolo che l'area viva annuncia.
    val declaration = mail()
    assertEquals("12 selezionati", declaration.selection?.title)
    assertEquals("12 selezionati", declaration.buttons[FluidSelectionToolbarIds.Count]?.text)
  }

  // --- M-118 · letti / non letti -----------------------------------------------------------------------------------------

  @Test fun `il tasto di Mail ha la busta aperta e il nome di segna come letti`() {
    val mark = mail().buttons["mark"]
    assertNotNull("il tasto «letti» c'è", mark)
    assertSame("l'icona di «Segna come letti» è la busta aperta", FluidIcons.Drafts, mark!!.icon)
    assertNotSame("non più la busta con la spunta", FluidIcons.MarkEmailRead, mark.icon)
    assertEquals("Segna come letti", mark.label)
  }
}
