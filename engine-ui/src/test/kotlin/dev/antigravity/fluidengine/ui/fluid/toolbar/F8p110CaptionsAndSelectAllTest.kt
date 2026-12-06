package dev.antigravity.fluidengine.ui.fluid.toolbar

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingCapsuleDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMode
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Drafts
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailUnread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.110 (M-118, M-119 e M-120 di Pampa Mail) · Le forme **nuove**: le scritte brevi, la scritta sotto l'icona della
 * capsula, «Seleziona tutto» scritto per esteso, il tasto «letti / non letti» che porta all'altro stato. Usa le API nuove,
 * quindi sulla base non compila: la sua controparte che cade sulla base è [F8p110CountAndMarkTest] e le prove del campione
 * (`F8p110SelectionBarTest`). Le larghezze sono finte e dichiarate come nelle altre prove della barra.
 */
class F8p110CaptionsAndSelectAllTest {

  private val noop: () -> Unit = {}
  private val topMetrics = fluidToolbarMetrics()
  private val bottomMetrics = fluidBottomBarMetrics()

  private fun textWidth(scale: Float): (String) -> Float =
    { it.length * 9f * scale + FluidToolbarDefaults.TextPadding.value * 2f }

  /** Una scritta sotto l'icona: 6 dp per carattere, più l'aria ai lati (come la misura vera con lo stile piccolo). */
  private fun captionWidth(scale: Float = 1f): (String) -> Float =
    { it.length * 6f * scale + FluidToolbarDefaults.CaptionSidePadding.value * 2f }

  private fun mail(
    placement: FluidSelectionBarPlacement = FluidSelectionBarPlacement.ReplacingTabBar,
    all: Boolean = false,
    allRead: Boolean = false,
    captions: Boolean = true,
    labels: FluidSelectionLabels = FluidSelectionLabels(),
    actionLabels: FluidSelectionActionLabels = FluidSelectionActionLabels(),
    count: Int? = 12,
  ) = buildFluidScreenToolbar(onBack = noop) {
    val state = FluidSelectionState<Int>().apply { if (all) selectAll() else select(1) }
    selection(state, count = if (all) null else count, onSelectAll = noop, onDone = noop, placement = placement, labels = labels,
      captions = captions,
      actions = FluidSelectionActions.mail(onDelete = noop, onArchive = noop, onMove = noop, onMarkRead = noop,
        labels = actionLabels, selectionAllRead = allRead))
  }

  private fun top(declaration: FluidToolbarDeclaration, width: Float, scale: Float = 1f) =
    resolveFluidToolbarFitting(fluidToolbarModel(declaration, textWidth(scale)), width, metrics = topMetrics, bar = FluidToolbarBar.Top)

  /** Senza le forme ricche: com'era sulla base. */
  private fun topPlain(declaration: FluidToolbarDeclaration, width: Float, scale: Float = 1f) =
    resolveFluidToolbar(fluidToolbarModel(declaration, textWidth(scale)), width, metrics = topMetrics, bar = FluidToolbarBar.Top)

  private fun bottom(declaration: FluidToolbarDeclaration, width: Float, scale: Float = 1f, captions: Boolean = true) =
    resolveFluidToolbarFitting(
      fluidToolbarModel(declaration, textWidth(scale), captionWidthDp = if (captions) captionWidth(scale) else null),
      width, metrics = bottomMetrics, bar = FluidToolbarBar.Bottom,
    )

  private fun FluidToolbarResolved.visible(id: Any) = elements.any { it.item.id == id && !it.inOverflow }
  private fun FluidToolbarResolved.hidden(id: Any) = overflow.any { it.id == id }
  private fun FluidToolbarResolved.item(id: Any) = elements.first { it.item.id == id && !it.inOverflow }.item

  // --- Le parole corte (M-117) -------------------------------------------------------------------------------------------

  @Test fun `le forme corte delle parole`() {
    val italian = FluidSelectionLabels()
    assertEquals("12", fluidSelectionShortTitle(FluidSelectionMode.Explicit(setOf(1)), 12, italian))
    assertEquals("0", fluidSelectionShortTitle(FluidSelectionMode.Explicit<Int>(emptySet()), 0, italian))
    assertEquals("Tutti", fluidSelectionShortTitle(FluidSelectionMode.AllExcept<Int>(emptySet()), null, italian))
    assertEquals("Tutti −3", fluidSelectionShortTitle(FluidSelectionMode.AllExcept(setOf(1, 2, 3)), null, italian))
    val english = FluidSelectionLabels.english()
    assertEquals("All", fluidSelectionShortTitle(FluidSelectionMode.AllExcept<Int>(emptySet()), null, english))
    assertEquals("All −3", fluidSelectionShortTitle(FluidSelectionMode.AllExcept(setOf(1, 2, 3)), null, english))
  }

  @Test fun `l'app puo' dare la sua forma corta`() {
    val notes = FluidSelectionLabels(count = { "$it elementi selezionati" }, countShort = { "$it n." })
    val bar = top(mail(labels = notes), 412f, scale = 2f)
    assertEquals("12 n.", bar.item(FluidSelectionToolbarIds.Count).label)
    assertTrue("la parte intera resta per l'accessibilita'", mail(labels = notes).selection?.title == "12 elementi selezionati")
  }

  @Test fun `un conteggio che ci sta intero non si accorcia e non lo dice`() {
    val bar = top(mail(), 900f, scale = 1f)
    assertEquals("12 selezionati", bar.item(FluidSelectionToolbarIds.Count).label)
    assertTrue("niente di accorciato", bar.shortened.isEmpty())
    val narrow = top(mail(), 412f, scale = 2f)
    assertTrue("accorciato: lo dice", FluidSelectionToolbarIds.Count in narrow.shortened)
  }

  // --- L'icona di «letti / non letti» (M-118) ----------------------------------------------------------------------------

  @Test fun `con tutto gia' letto il tasto porta a non letti con la busta chiusa col pallino`() {
    val mark = mail(allRead = true).buttons["mark"]
    assertNotNull(mark)
    assertSame(FluidIcons.MarkEmailUnread, mark!!.icon)
    assertEquals("Segna come non letti", mark.label)
    assertEquals("Non letti", mark.caption)
  }

  @Test fun `con una selezione mista vince letti`() {
    // «allRead» è vero solo se **tutte** le scelte sono già lette: una selezione mista lo lascia falso.
    val mark = mail(allRead = false).buttons["mark"]
    assertSame(FluidIcons.Drafts, mark!!.icon)
    assertEquals("Segna come letti", mark.label)
    assertEquals("Letti", mark.caption)
  }

  @Test fun `i due stati sono lo stesso tasto`() {
    // Lo stesso id: la barra lo tratta come lo stesso vetro (cambia l'icona dentro, non nasce un tasto).
    val read = mail(allRead = false).buttons.keys
    val unread = mail(allRead = true).buttons.keys
    assertEquals(read, unread)
  }

  @Test fun `l'inglese di letti e non letti`() {
    val english = FluidSelectionActionLabels.english()
    assertEquals("Mark as read", mail(actionLabels = english).buttons["mark"]!!.label)
    assertEquals("Mark as unread", mail(actionLabels = english, allRead = true).buttons["mark"]!!.label)
    assertEquals("Read", mail(actionLabels = english).buttons["mark"]!!.caption)
    assertEquals("Unread", mail(actionLabels = english, allRead = true).buttons["mark"]!!.caption)
  }

  // --- «Seleziona tutto» (M-120) -----------------------------------------------------------------------------------------

  @Test fun `su un tablet Seleziona tutto e' una scritta`() {
    val bar = top(mail(), 900f)
    val item = bar.item(FluidSelectionToolbarIds.SelectAll)
    assertNull("niente icona: la scritta", item.symbol)
    assertEquals(FluidToolbarRole.Text, item.role)
    assertEquals("Seleziona tutto", item.label)
    assertTrue("nessun tasto in «Altro»", bar.overflow.isEmpty())
    assertEquals("12 selezionati", bar.item(FluidSelectionToolbarIds.Count).label)
  }

  @Test fun `con tutto scelto la scritta diventa Deseleziona tutto`() {
    val bar = top(mail(all = true), 900f)
    val item = bar.item(FluidSelectionToolbarIds.SelectAll)
    assertEquals("Deseleziona tutto", item.label)
    assertTrue("acceso", item.selected)
    assertNull(item.symbol)
  }

  @Test fun `su un telefono stretto Seleziona tutto resta il tondo col cerchio spuntato`() {
    val bar = top(mail(), 412f)
    val item = bar.item(FluidSelectionToolbarIds.SelectAll)
    assertSame("l'icona non è più l'elenco spuntato", FluidIcons.CheckCircle, item.symbol)
    assertEquals("Seleziona tutto", item.label)
    // Il tondo resta anche tutto scelto: lo stesso tasto, acceso.
    val all = top(mail(all = true), 412f).item(FluidSelectionToolbarIds.SelectAll)
    assertSame(FluidIcons.CheckCircle, all.symbol)
    assertEquals("Deseleziona tutto", all.label)
    assertTrue(all.selected)
  }

  @Test fun `le parole inglesi di Seleziona tutto`() {
    val english = FluidSelectionLabels.english()
    assertEquals("Select all", top(mail(labels = english), 900f).item(FluidSelectionToolbarIds.SelectAll).label)
    assertEquals("Deselect all", top(mail(all = true, labels = english), 900f).item(FluidSelectionToolbarIds.SelectAll).label)
  }

  @Test fun `la scritta si prende solo se non costa niente`() {
    // Per ogni larghezza e scala: la barra con la scritta ha gli stessi tasti in «Altro» e gli stessi conteggi accorciati di
    // quella con il tondo, e la riga ci sta se ci stava.
    for (width in listOf(200f, 320f, 412f, 500f, 600f, 669f, 753f, 900f, 1200f)) for (scale in listOf(1f, 1.3f, 2f, 3f)) {
      for (all in listOf(false, true)) {
        val declaration = mail(all = all)
        val rich = top(declaration, width, scale)
        val plain = topPlain(declaration, width, scale)
        val tag = "$width dp al ${(scale * 100).toInt()}% tutto=$all"
        assertEquals("$tag: «Altro»", plain.overflow.map { it.id }.toSet(), rich.overflow.map { it.id }.toSet())
        assertEquals("$tag: accorciati", plain.shortened, rich.shortened)
        assertTrue("$tag: la riga ci sta se ci stava", rich.fits || !plain.fits)
      }
    }
  }

  @Test fun `con le azioni in alto Seleziona tutto resta in barra quando c'e' posto`() {
    val declaration = mail(placement = FluidSelectionBarPlacement.Top)
    for (width in listOf(600f, 900f)) {
      val bar = top(declaration, width)
      assertTrue("$width dp", bar.visible(FluidSelectionToolbarIds.SelectAll))
      assertTrue(bar.visible(FluidSelectionToolbarIds.Count))
    }
  }

  // --- Le scritte sotto le icone (M-119) ---------------------------------------------------------------------------------

  @Test fun `su un telefono ogni azione ha la sua scritta e la capsula e' alta come la tab bar`() {
    val bar = bottom(mail(), 400f)
    val ids = listOf("mark", "move", "archive", "delete")
    for (id in ids) {
      val item = bar.item(id)
      assertNotNull("$id ha la scritta", item.caption)
      assertNotNull("$id ha ancora l'icona", item.symbol)
    }
    assertEquals(listOf("Letti", "Sposta", "Archivia", "Elimina"), ids.map { bar.item(it).caption })
    assertEquals("la capsula è alta come la tab bar", FluidFloatingCapsuleDefaults.Height.value, bar.metrics.heightDp, 0.01f)
    assertTrue("la riga ci sta", bar.fits)
    assertTrue("nessuna azione in «Altro»", bar.overflow.isEmpty())
  }

  @Test fun `le scritte hanno tutte la stessa larghezza`() {
    val bar = bottom(mail(), 400f)
    val widths = listOf("mark", "move", "archive", "delete").map { id -> bar.elements.first { it.item.id == id }.widthDp }.toSet()
    assertEquals("una sola larghezza per tutte: $widths", 1, widths.size)
  }

  @Test fun `senza le scritte la capsula e' bassa come prima`() {
    for (bar in listOf(bottom(mail(captions = false), 400f), bottom(mail(), 400f, captions = false))) {
      assertEquals(bottomMetrics.buttonWidthDp, bar.metrics.heightDp, 0.01f)
      assertEquals(FluidFloatingCapsuleDefaults.ActionSize.value, bar.metrics.heightDp, 0.01f)
      for (id in listOf("mark", "move", "archive", "delete")) assertNull("$id", bar.item(id).caption)
    }
  }

  @Test fun `con le azioni in alto niente scritte sotto le icone`() {
    val declaration = mail(placement = FluidSelectionBarPlacement.Top)
    for (id in listOf("mark", "move", "archive", "delete")) assertNull(id, declaration.buttons[id]?.caption)
  }

  @Test fun `quando le scritte non ci stanno restano le icone e non esce nessun tasto in piu'`() {
    // Per ogni larghezza: la capsula con le scritte non manda in «Altro» più tasti di quella di sole icone.
    for (width in listOf(160f, 200f, 240f, 280f, 320f, 360f, 412f, 600f)) for (scale in listOf(1f, 1.3f, 2f)) {
      val declaration = mail()
      val captioned = bottom(declaration, width, scale)
      val plain = bottom(declaration, width, scale, captions = false)
      val tag = "$width dp al ${(scale * 100).toInt()}%"
      assertTrue("$tag: più tasti in «Altro» con le scritte",
        captioned.overflow.count { !it.overflow } <= plain.overflow.count { !it.overflow })
      if (captioned.metrics.heightDp > bottomMetrics.heightDp + 0.01f) {
        assertTrue("$tag: le scritte ci sono e la riga ci sta (se ci stava)", captioned.fits || !plain.fits)
        assertTrue("$tag: tutti i tasti con la scritta sono interi in barra",
          captioned.elements.filter { it.item.caption != null }.all { !it.inOverflow })
      } else {
        assertEquals("$tag: icone sole: gli stessi in «Altro»", plain.overflow.map { it.id }, captioned.overflow.map { it.id })
      }
    }
  }

  @Test fun `la scritta sotto l'icona non c'e' se il testo e' troppo grande`() {
    // Una riga di testo piccolo è 13,2 dp: ci sta fino a ~1,5 di scala; a 2,0 no.
    assertTrue(fluidToolbarCaptionFits(13.2f))
    assertTrue(fluidToolbarCaptionFits(13.2f * 1.3f))
    assertFalse(fluidToolbarCaptionFits(13.2f * 2f))
    assertFalse(fluidToolbarCaptionFits(FluidToolbarDefaults.CaptionMaxHeight.value + 1f))
  }

  @Test fun `l'altezza della barra segue le scritte e non resta indietro`() {
    assertEquals(bottomMetrics.buttonWidthDp, bottomMetrics.heightDp, 0f)
    val tall = bottomMetrics.copy(tallDp = 62f)
    assertEquals(62f, tall.heightDp, 0f)
    // Una copia che cambia solo la larghezza del tasto non lascia un'altezza vecchia.
    assertEquals(50f, bottomMetrics.copy(buttonWidthDp = 50f).heightDp, 0f)
    assertEquals(48.dp, mail(captions = false).bottomBarHeight)
    assertEquals(FluidFloatingCapsuleDefaults.Height, mail().bottomBarHeight)
    assertEquals(
      FluidBottomBarPlacement.ScreenEdgeDistance + FluidFloatingCapsuleDefaults.Height,
      fluidBottomBarExtraInset(0.dp, 0.dp, FluidFloatingCapsuleDefaults.Height),
    )
    // Con i soli tondi la misura è quella di prima, al bit.
    assertEquals(FluidBottomBarPlacement.ScreenEdgeDistance + 48.dp, fluidBottomBarExtraInset(0.dp, 0.dp))
  }

  @Test fun `Elimina conserva icona e nome con la scritta`() {
    val delete = bottom(mail(), 400f).item("delete")
    assertSame(FluidIcons.Delete, delete.symbol)
    assertEquals("Elimina", delete.label)
    assertEquals("Elimina", delete.caption)
  }
}
