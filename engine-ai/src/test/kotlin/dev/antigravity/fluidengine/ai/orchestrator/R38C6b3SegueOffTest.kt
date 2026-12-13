package dev.antigravity.fluidengine.ai.orchestrator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * C-6b3, E-6. Con `followUps = 0` un `[[segue:…]]` si toglie sempre dal testo salvato e non diventa mai un chip
 * d'azione, qualunque siano `chipTypes` e il filtro. Le tre righe della tabella di E-6, piu' i bordi.
 */
class R38C6b3SegueOffTest {
  private val text = "Pioverà alle 18.\n\n[[apri:Radar]] [[conversazione:Bologna]] [[luogo:Milano]] [[segue:Fammi un esempio]]"
  private val clean = "Pioverà alle 18."
  private val actions = listOf(AnswerChip("apri", "Radar"), AnswerChip("conversazione", "Bologna"), AnswerChip("luogo", "Milano"))

  @Test fun defaultTypesAndDefaultFilter() {
    // Era la trappola: col filtro `{ true }` compariva un chip `segue` che occupava uno dei tre posti.
    val parsed = ChipParser.parse(text, followUps = 0)
    assertEquals(clean, parsed.text)
    assertEquals(actions, parsed.chips)
    assertTrue(parsed.followUps.isEmpty())
  }

  @Test fun defaultTypesAndAppFilter() {
    val parsed = ChipParser.parse(text, accept = { it.id in setOf("apri", "conversazione", "luogo") }, followUps = 0)
    assertEquals(clean, parsed.text)
    assertEquals(actions, parsed.chips)
  }

  @Test fun typesWithoutSegue() {
    for (types in listOf(ChipParser.KnownTypes - "segue", setOf("apri", "conversazione", "luogo"), emptySet())) {
      val parsed = ChipParser.parse(text, followUps = 0, types = types)
      assertTrue("tipi $types", "[[segue" !in parsed.text)
      // Con l'elenco vuoto gli altri marcatori restano testo, come prima.
      if (types.isNotEmpty()) assertEquals("tipi $types", clean, parsed.text)
      assertEquals("tipi $types", if (types.isEmpty()) emptyList() else actions, parsed.chips)
      assertTrue(parsed.followUps.isEmpty())
    }
  }

  @Test fun segueInTheMiddleAndInsideCode() {
    val parsed = ChipParser.parse("Prima [[segue:in mezzo]] dopo `[[segue:codice]]`.", followUps = 0, types = setOf("apri"))
    assertTrue(parsed.text, "[[segue:in mezzo]]" !in parsed.text && "`[[segue:codice]]`" in parsed.text)
    assertTrue(parsed.chips.isEmpty())
  }

  @Test fun maxStillCountsOnlyActions() {
    val parsed = ChipParser.parse("Ecco.\n\n[[segue:a]] [[apri:A]] [[segue:b]]", max = 1, followUps = 0)
    assertEquals(listOf(AnswerChip("apri", "A")), parsed.chips)
    assertEquals("Ecco.", parsed.text)
  }

  @Test fun followUpsOnAreUnchanged() {
    val parsed = ChipParser.parse(text, followUps = 2)
    assertEquals(clean, parsed.text)
    assertEquals(actions, parsed.chips)
    assertEquals(listOf(AnswerChip("segue", "Fammi un esempio")), parsed.followUps)
  }

  @Test fun effectiveTypesAlwaysCarrySegue() {
    assertEquals(setOf("radar", "segue"), ChipParser.effectiveTypes(setOf("radar"), 0))
    assertEquals(setOf("segue"), ChipParser.effectiveTypes(emptySet(), 0))
    assertEquals(setOf("radar", "segue"), ChipParser.effectiveTypes(setOf("radar"), 3))
  }

  @Test fun extractAgreesWithParse() {
    val text = "Ecco.\n\n[[apri:A]] [[segue:Uno]]"
    val (shown, chips) = ChipParser.extract(text)
    assertEquals("Ecco.", shown)
    assertEquals(listOf(AnswerChip("apri", "A")), chips)
    assertEquals(ChipParser.parse(text).chips, chips)
  }
}
