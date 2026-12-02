package dev.antigravity.fluidengine.account.ui

import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountSections
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.71 (M-82, Pampa Mail): la riga «Account Pampa» come voce di menu, nei quattro stati, con le stesse parole e le
 * stesse azioni di [PampaAccountRow] ([pampaAccountRowModel]); l'avatar (M-81) quando si è entrati, il glifo di una
 * persona negli altri stati; il tocco chiama `onAction` con l'azione dello stato.
 */
class F8p71AccountMenuActionTest {

  private val italiano = PampaAccountLabels()
  private val english = PampaAccountLabels.english()
  private val alessio = AccountState.SignedIn(AccountProfile("acc_1", "Alessio Pampaloni", "AP", recovery = true))

  private val states = listOf(AccountState.NoStore, AccountState.StoreTooOld("state"), AccountState.SignedOut, alessio)

  @Test
  fun `i quattro stati hanno le parole e l'azione della riga`() {
    for (state in states) {
      for (labels in listOf(italiano, english)) {
        val model = pampaAccountRowModel(state, labels)
        var picked: PampaAccountAction? = null
        val item = pampaAccountMenuAction(state, onAction = { picked = it }, labels = labels)
        assertEquals("$state", model.title, item.label)
        assertEquals("$state", model.subtitle, item.subtitle)
        assertTrue("$state: la voce si tocca", item.enabled)
        assertFalse("$state: non è distruttiva", item.destructive)
        assertNull("$state: nessuna icona a destra, per non togliere spazio al testo", item.icon)
        item.onClick()
        assertEquals("$state", model.action, picked)
      }
    }
  }

  @Test
  fun `le frasi italiane e inglesi stato per stato`() {
    fun words(state: AccountState, labels: PampaAccountLabels) = pampaAccountMenuAction(state, {}, labels).let { it.label to it.subtitle }
    assertEquals("Account Pampa" to "L'Account Pampa si usa con Pampa Store", words(AccountState.NoStore, italiano))
    assertEquals("Account Pampa" to "Aggiorna Pampa Store per usare l'account", words(AccountState.StoreTooOld("state"), italiano))
    assertEquals("Account Pampa" to "Accedi con Pampa Store", words(AccountState.SignedOut, italiano))
    assertEquals("Alessio Pampaloni" to "Account Pampa", words(alessio, italiano))
    assertEquals("Pampa Account" to "Pampa Account works with Pampa Store", words(AccountState.NoStore, english))
    assertEquals("Pampa Account" to "Sign in with Pampa Store", words(AccountState.SignedOut, english))
    // Le parole dell'app vincono.
    val mail = PampaAccountLabels(noStore = "Theme, glass, icon via Pampa Store")
    assertEquals("Theme, glass, icon via Pampa Store", pampaAccountMenuAction(AccountState.NoStore, {}, mail).subtitle)
  }

  @Test
  fun `entrati l'avatar dell'account, negli altri stati il glifo nell'inchiostro del menu`() {
    val inside = pampaAccountMenuAction(alessio, {}, italiano).leading
    assertEquals(FluidContextLeading.Avatar(name = "Alessio Pampaloni", key = "acc_1"), inside)
    for (state in states - alessio) {
      val sign = pampaAccountMenuAction(state, {}, italiano).leading
      assertEquals("$state", FluidContextLeading.Icon(FluidIcons.Person), sign)
    }
    // Un nome vuoto: il glifo dentro l'avatar, e il colore resta quello dell'id.
    val noName = AccountState.SignedIn(AccountProfile("acc_9", " ", "", recovery = false))
    assertEquals(FluidContextLeading.Avatar(name = " ", key = "acc_9"), pampaAccountMenuAction(noName, {}, italiano).leading)
  }

  @Test
  fun `la sezione dello Store di ogni azione, e la voce che apre una sezione solo se chiesto`() {
    assertNull(PampaAccountAction.DOWNLOAD_STORE.storeSection)
    assertEquals(AccountSections.ACCOUNT, PampaAccountAction.UPDATE_STORE.storeSection)
    assertEquals(AccountSections.SIGN_IN, PampaAccountAction.SIGN_IN.storeSection)
    assertEquals(AccountSections.ACCOUNT, PampaAccountAction.OPEN_ACCOUNT.storeSection)
    assertFalse(pampaAccountMenuAction(AccountState.SignedOut, {}, italiano).startsSection)
    assertTrue(pampaAccountMenuAction(AccountState.SignedOut, {}, italiano, startsSection = true).startsSection)
  }
}
