package dev.antigravity.fluidengine.account.ui

import dev.antigravity.fluidengine.account.PeopleRowEntry
import dev.antigravity.fluidengine.account.PeopleRowKind
import dev.antigravity.fluidengine.account.ShareKind
import dev.antigravity.fluidengine.account.SharedItem
import dev.antigravity.fluidengine.foundation.FluidLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** I modelli dei componenti delle persone, senza Compose: la fila, «Da X · ieri», le quattro voci, le parole cambiate. */
class PeopleComponentsModelTest {
  private fun person(i: Int) = PeopleRowEntry("id$i", PeopleRowKind.PERSON, "Persona $i", "P$i", null, false)
  private val devices = PeopleRowEntry("dev", PeopleRowKind.DEVICES, "I tuoi dispositivi", "", null, true)

  /** F8.53 · Di serie le parole seguono la lingua della JVM: le prove dell'italiano lo passano. */
  private val italiano = PeopleLabels()

  @Test
  fun `la fila - i tuoi dispositivi in cima, otto persone, poi Altri`() {
    val m = peopleRowModel(listOf(person(1)) + devices + (2..10).map(::person))
    assertEquals(PeopleRowKind.DEVICES, m.entries.first().kind)
    assertEquals(9, m.entries.size)
    assertTrue(m.hasMore)
    assertFalse(peopleRowModel(listOf(devices, person(1))).hasMore)
    assertTrue("senza nessuno la fila non c'è (P1)", peopleRowModel(emptyList()).entries.isEmpty())
  }

  @Test
  fun `«Da Alessio · ieri», e le quattro voci del tocco`() {
    val day = 86_400_000L
    val item = SharedItem("x", person(1).copy(name = "Alessio"), ShareKind.LIVE, "La spesa", "{}", receivedAt = 10 * day)
    assertEquals("Da Alessio · oggi", sharedSubtitle(item, 10 * day + 1000, italiano))
    assertEquals("Da Alessio · ieri", sharedSubtitle(item, 11 * day + 5, italiano))
    assertEquals("Da Alessio · 3 giorni fa", sharedSubtitle(item, 13 * day + 5, italiano))
    val actions = attributionLabels("Alessio", italiano)
    assertEquals(listOf(AttributionAction.REPLY, AttributionAction.OPEN_CONVERSATION, AttributionAction.REMOVE, AttributionAction.MUTE_SENDER), actions.keys.toList())
    assertEquals("Non mostrare più da Alessio in questa app", actions[AttributionAction.MUTE_SENDER])
  }

  @Test
  fun `le parole cambiate dicono chi ha rinnovato e che la verifica è da rifare`() {
    assertEquals(
      "Le parole con Marco sono cambiate perché Marco ha rinnovato le chiavi. Confrontatele di nuovo per tenere il segno «verificato».",
      wordsChangedText("Marco", byThem = true, labels = italiano),
    )
    assertTrue(wordsChangedText("Marco", byThem = false, labels = italiano).startsWith("Le parole con Marco sono cambiate perché hai rinnovato le tue chiavi"))
  }

  @Test
  fun `F8_53 - in inglese, From Alessio · yesterday e le quattro voci`() {
    assertEquals(PeopleLabels(), PeopleLabels.of(FluidLanguage.Italian))
    val en = PeopleLabels.of(FluidLanguage.English)
    assertEquals(PeopleLabels.english(), en)
    val day = 86_400_000L
    val item = SharedItem("x", person(1).copy(name = "Alessio"), ShareKind.LIVE, "Groceries", "{}", receivedAt = 10 * day)
    assertEquals("From Alessio · today", sharedSubtitle(item, 10 * day + 1000, en))
    assertEquals("From Alessio · yesterday", sharedSubtitle(item, 11 * day + 5, en))
    assertEquals("From Alessio · 2 days ago", sharedSubtitle(item, 12 * day + 5, en))
    assertEquals("Stop showing items from Alessio in this app", attributionLabels("Alessio", en)[AttributionAction.MUTE_SENDER])
    assertTrue(wordsChangedText("Marco", byThem = true, labels = en).startsWith("Your words with Marco changed because Marco renewed their keys"))
  }
}
