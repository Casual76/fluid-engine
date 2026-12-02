package dev.antigravity.fluidengine.account.ui

import dev.antigravity.fluidengine.account.AccountState
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * F8.53 · M-64 di Pampa Mail: le parole della riga «Account Pampa» e delle persone hanno l'inglese, e di serie seguono la
 * lingua (qui quella del processo, `Locale.getDefault()`: le funzioni sono pure, senza `Context`). Una prova JVM pura: la
 * lingua la fissa la prova, non la JVM.
 *
 * L'inglese si prende per riflessione, così la prova gira anche sulla base (c4a27e6 + F8.49), dove `english()` non c'era e
 * le parole di serie erano italiane per ogni lingua: lì cade.
 */
class F8p53AccountWordsTest {
  private val before: Locale = Locale.getDefault()

  @After fun restore() = Locale.setDefault(before)

  private fun englishOf(type: Class<*>): Any {
    val companion = type.getField("Companion").get(null)
    return companion.javaClass.getMethod("english").invoke(companion)
  }

  @Test fun `telefono in francese - la riga dell'account e' in inglese senza passare parole`() {
    Locale.setDefault(Locale.FRANCE)
    val english = englishOf(PampaAccountLabels::class.java) as PampaAccountLabels
    val model = pampaAccountRowModel(AccountState.NoStore)
    assertEquals(english.title, model.title)
    assertEquals(english.noStore, model.subtitle)
    assertNotEquals(PampaAccountLabels().noStore, model.subtitle)
    assertEquals(english.signedOut, pampaAccountRowModel(AccountState.SignedOut).subtitle)
  }

  @Test fun `telefono in italiano - la riga dell'account resta italiana`() {
    Locale.setDefault(Locale.ITALY)
    assertEquals(PampaAccountLabels().noStore, pampaAccountRowModel(AccountState.NoStore).subtitle)
  }

  @Test fun `le parole passate dall'app vincono`() {
    Locale.setDefault(Locale.FRANCE)
    val own = PampaAccountLabels(noStore = "Serve lo Store")
    assertEquals("Serve lo Store", pampaAccountRowModel(AccountState.NoStore, own).subtitle)
  }

  @Test fun `telefono in francese - le frasi delle persone sono in inglese`() {
    Locale.setDefault(Locale.FRANCE)
    val english = englishOf(PeopleLabels::class.java) as PeopleLabels
    assertEquals(wordsChangedText("Anna", byThem = true, labels = english), wordsChangedText("Anna", byThem = true))
    assertEquals(attributionLabels("Anna", english), attributionLabels("Anna"))
    assertNotEquals(wordsChangedText("Anna", byThem = true, labels = PeopleLabels()), wordsChangedText("Anna", byThem = true))
    Locale.setDefault(Locale.ITALY)
    assertEquals(wordsChangedText("Anna", byThem = true, labels = PeopleLabels()), wordsChangedText("Anna", byThem = true))
  }
}
