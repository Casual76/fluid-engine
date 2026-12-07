package dev.antigravity.fluidengine.account.testing

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * F8.115c · Il banco esaustivo ([RiteBench]) sul **finto della Chat** ([FintoRite]): gli stessi casi della macchina
 * sola e dello Store vero. Ogni stato controlla anche che la risposta del finto a `chat.send` sia quella della macchina
 * e che le voci `seal` tornino con lo stato: Mail costruisce le sue pagine sul finto, deve essere quello giusto.
 *
 * Il finto è più lento della macchina: di serie i casi girano con limiti più piccoli (il secondo copione), e ogni caso
 * rifà lo stesso giro sulla macchina, che deve visitare **gli stessi stati**, tanti quanti. Col banco lungo
 * (`-PriteLungo`) i casi girano coi limiti che la macchina usa di serie (il primo copione).
 *
 * F8.115d · La conferma, la prova attesa e i rinvii nuovi fanno i casi più grandi. `M1-B5` e `R1` passano il milione
 * di stati anche senza perdite: sul finto girano solo col banco lungo (di serie li fa la macchina, [RiteMacchinaTest]).
 */
class RiteFintoTest {
  private fun clean(full: RiteScenario, quick: RiteScenario = full) {
    val r = RiteBench.clean(FintoRite(), full, quick, LIMIT)
    val m = RiteBench.explore(MachineRite(), if (RiteBench.LONG) full else quick, if (RiteBench.LONG) RiteBench.LONG_LIMIT else LIMIT)
    assertEquals("gli stati della macchina", m.states to m.quiet, r.states to r.quiet)
  }

  @Test fun `rito`() = clean(RiteScenarios.RITO.with(dups = 0, skips = 0))

  @Test fun `B1 proposta vecchia`() = clean(RiteScenarios.B1.with(skips = 0), RiteScenarios.B1.with(losses = 0, skips = 0))

  @Test fun `B2 B4 copie perse`() =
    clean(RiteScenarios.B2_B4.with(ticks = 0, skips = 0), RiteScenarios.B2_B4.with(ticks = 0, losses = 0, skips = 0))

  @Test fun `B3 M3 scadenza`() =
    clean(RiteScenarios.B3_M3.with(ticks = 2, losses = 0, skips = 0), RiteScenarios.B3_M3.with(ticks = 1, losses = 0, skips = 0))

  @Test fun `M7 messaggio prima`() = clean(RiteScenarios.M7.with(losses = 0, skips = 0))

  @Test fun `due proposte`() = clean(RiteScenarios.DUE.with(skips = 0))

  /** F8.115d · Più di un milione di stati anche senza perdite: solo col banco lungo. */
  @Test fun `M1 B5 descrittore vecchio`() {
    assumeTrue(RiteBench.LONG)
    clean(RiteScenarios.M1_B5.with(losses = 0, skips = 0))
  }

  @Test fun `B5 descrittore sopra`() = clean(RiteScenarios.B5.with(skips = 0), RiteScenarios.B5.with(losses = 0, skips = 0))

  @Test fun `R2 descrittore proposto`() = clean(RiteScenarios.R2.with(skips = 1), RiteScenarios.R2.with(skips = 0))

  @Test fun `sostituzione`() =
    clean(RiteScenarios.SOSTITUZIONE.with(skips = 0), RiteScenarios.SOSTITUZIONE.with(losses = 0, skips = 0))

  @Test fun `M4 M8 richiudi`() = clean(RiteScenarios.M4_M8.with(skips = 1), RiteScenarios.M4_M8.with(skips = 0))

  /** F8.115d · Più di un milione di stati anche senza perdite: solo col banco lungo. */
  @Test fun `R1 nuovo dispositivo`() {
    assumeTrue(RiteBench.LONG)
    clean(RiteScenarios.R1.with(losses = 0, skips = 0))
  }

  @Test fun `R3 membro che mente`() = clean(RiteScenarios.R3.with(skips = 0), RiteScenarios.R3.with(losses = 0, skips = 0))

  @Test fun `R4 via perso`() = clean(RiteScenarios.R4.with(skips = 1), RiteScenarios.R4.with(skips = 0))

  @Test fun `via ripetuto`() = clean(RiteScenarios.VIA_RIPETUTO.with(skips = 1))

  /** F8.115d · G5 nell'altro ruolo (N1): chi deve accettare manda un «sì» falso. */
  @Test fun `R3b chi accetta mente`() = clean(RiteScenarios.R3B.with(skips = 0), RiteScenarios.R3B.with(losses = 0, skips = 0))

  /** F8.115d · N1: la conferma del telefono fa accettata la proposta sul tablet senza chiave. */
  @Test fun `N1 parola sul tablet`() =
    clean(RiteScenarios.N1_PAROLA.with(skips = 0), RiteScenarios.N1_PAROLA.with(losses = 0, skips = 0))

  /** F8.115d · N2: due `enter` paralleli. */
  @Test fun `due enter`() = clean(RiteScenarios.DUE_ENTER.with(losses = 0, skips = 0))

  /**
   * Fuori dal banco il finto fa il giro del rito anche all'inizio di ogni chiamata: più momenti per i rinvii, più stati
   * della macchina, le stesse garanzie. F8.115d · Senza perdite: con la conferma il giro a ogni chiamata ne fa troppi.
   */
  @Test
  fun `rito col giro a ogni chiamata`() {
    val sc = RiteScenarios.RITO.with(dups = 0, losses = 0, skips = 0)
    RiteBench.clean(FintoRite(giro = true), sc, sc, LIMIT)
  }

  private companion object {
    const val LIMIT = 1_000_000
  }
}
