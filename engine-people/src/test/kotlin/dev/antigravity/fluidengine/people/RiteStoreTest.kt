package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.testing.MachineRite
import dev.antigravity.fluidengine.account.testing.RiteBench
import dev.antigravity.fluidengine.account.testing.RiteScenario
import dev.antigravity.fluidengine.account.testing.RiteScenarios
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.115c · Il banco esaustivo ([RiteBench]) sullo **Store vero** ([StoreRite]): gli stessi casi della macchina sola,
 * con le buste vere, le prove vere, il file cifrato e un riavvio a ogni ramo. Ogni stato controlla anche che la
 * risposta vera di `chat.send` sia quella della macchina, e che le voci per Mail tornino con lo stato; ogni caso rifà lo
 * stesso giro sulla macchina, che deve visitare **gli stessi stati**, tanti quanti.
 *
 * Lo Store scrive il suo file a ogni passo (su Windows una decina di stati al secondo): girano i casi che toccano le
 * sue parti proprie (il rito, il descrittore, «Richiudi» e il riavvio, il via), con le buste di ogni dispositivo
 * nell'ordine di partenza, in tutti gli ordini fra dispositivi diversi. Anche col banco lungo.
 *
 * F8.115d · Con la conferma, la prova attesa e i rinvii nuovi i copioni interni fanno decine di migliaia di stati anche
 * senza perdite: qui girano i copioni brevi ([RiteScenarios.RITO_BREVE] e gli altri), che si fermano dopo i gesti nuovi
 * di N1 (la conferma, la prova attesa dopo «Richiudi», G5 nei due ruoli, la parola sul tablet); i casi interni li fanno la
 * macchina e il finto. Dove sta nel tempo, una perdita per sempre.
 */
class RiteStoreTest {
  private fun clean(sc: RiteScenario) {
    val r = RiteBench.clean(StoreRite(), sc, sc, LIMIT)
    val m = RiteBench.explore(MachineRite(), sc, LIMIT)
    assertEquals("gli stati della macchina", m.states to m.quiet, r.states to r.quiet)
  }

  /** F8.115d · Il rito fino al «sì» di Bruno: la conferma del telefono al tablet, che si può perdere. */
  @Test fun `rito breve`() = clean(RiteScenarios.RITO_BREVE.with(dups = 0, skips = 0))

  /** F8.115d · N1 con M4: «Richiudi» sul telefono, poi il «sì»; la prova attesa resta nel file, anche dopo il riavvio. */
  @Test fun `richiudi breve`() = clean(RiteScenarios.RICHIUDI_BREVE.with(dups = 0, skips = 0))

  /** F8.115d · G5 nel ruolo di chi propone: Ada manda messaggi «sigillati» senza il rito. */
  @Test fun `R3 breve`() = clean(RiteScenarios.R3_BREVE.with(dups = 0, losses = 0, skips = 0))

  /** F8.115d · G5 nel ruolo di chi accetta: un «sì» falso di Bruno, che il tablet di Ada non può controllare. */
  @Test fun `R3b breve`() = clean(RiteScenarios.R3B_BREVE.with(dups = 0, losses = 0, skips = 0))

  /** F8.115d · N1: il tablet tiene da parte il «sì» di Bruno; lo fa accettato la conferma o la parola scritta lì. */
  @Test fun `N1 breve`() = clean(RiteScenarios.N1_BREVE.with(dups = 0, losses = 0, skips = 0))

  /** Il descrittore ripristinato sopra una proposta in corso. */
  @Test fun `B5 breve`() = clean(RiteScenarios.B5_BREVE.with(dups = 0, losses = 0, skips = 0))

  @Test fun `R4 via perso`() = clean(RiteScenarios.R4.with(dups = 0, losses = 0, skips = 0))

  @Test fun `via ripetuto`() = clean(RiteScenarios.VIA_RIPETUTO.with(dups = 0, losses = 0, skips = 0))

  private companion object {
    const val LIMIT = 20_000
  }
}
