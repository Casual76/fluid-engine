package dev.antigravity.fluidengine.account.ui

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.account.AccountProfile
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.ui.fluid.FluidContextLeading
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.79 (M-95, Pampa Mail) · Quando l'avatar dell'account è neutro. Senza Store (`NoStore`, `StoreTooOld`, `SignedOut`) la
 * riga e l'avatar non hanno il colore d'identità (prima un tondo ocra pieno: il colore della chiave «pampa»); è di chi è
 * entrato. I pixel li prova la galleria (`F8p79AccountAvatarTest`); qui la regola, e la voce di menu di F8.71, che era già
 * neutra (il glifo di una persona nell'inchiostro del menu) e non si tocca.
 */
class F8p79NeutralAvatarModelTest {

  private val italiano = PampaAccountLabels()
  private val english = PampaAccountLabels.english()
  private val alessio = AccountState.SignedIn(AccountProfile("acc_1", "Alessio Pampaloni", "AP", recovery = true))
  private val without = listOf(AccountState.NoStore, AccountState.StoreTooOld("state"), AccountState.SignedOut)

  @Test
  fun `il modello dice quando l'avatar e' neutro`() {
    for (labels in listOf(italiano, english)) {
      for (state in without) assertTrue("$state", pampaAccountRowModel(state, labels).neutralAvatar)
      assertFalse(pampaAccountRowModel(alessio, labels).neutralAvatar)
    }
    // Una sessione di recupero e' un account entrato: il suo colore resta.
    val recovery = AccountState.SignedIn(AccountProfile("acc_2", "Alessio", "A", recovery = false, recoverySession = true))
    assertFalse(pampaAccountRowModel(recovery, italiano).neutralAvatar)
  }

  @Test
  fun `le parole e le azioni del modello non cambiano`() {
    val noStore = pampaAccountRowModel(AccountState.NoStore, italiano)
    assertEquals("L'Account Pampa si usa con Pampa Store", noStore.subtitle)
    assertEquals(PampaAccountAction.DOWNLOAD_STORE, noStore.action)
    assertEquals("Accedi con Pampa Store", pampaAccountRowModel(AccountState.SignedOut, italiano).subtitle)
    assertEquals("acc_1", pampaAccountRowModel(alessio, italiano).avatarKey)
  }

  @Test
  fun `la voce di menu senza Store era gia' neutra, e da entrati ha l'avatar dell'account`() {
    for (state in without) {
      val leading = pampaAccountMenuAction(state, {}, italiano).leading
      // Un'icona senza tinta propria: prende l'inchiostro del menu, nessun colore d'identita'.
      assertEquals("$state", FluidContextLeading.Icon(FluidIcons.Person), leading)
      assertEquals(Color.Unspecified, (leading as FluidContextLeading.Icon).tint)
    }
    assertEquals(
      FluidContextLeading.Avatar(name = "Alessio Pampaloni", key = "acc_1"),
      pampaAccountMenuAction(alessio, {}, italiano).leading,
    )
  }
}
