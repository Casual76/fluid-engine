package dev.antigravity.fluidengine.account.testing

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * F8.115c · Il banco esaustivo sulla macchina sola ([MachineRite]): i casi di Sol e di Opus senza violazioni, e le prove
 * al contrario (dieci da F8.115d: quattro nuove, e quella dell'eco tolta, `stati.md` § 9), che rimettono un difetto e lo devono trovare. Lo stesso banco gira sul finto ([RiteFintoTest]) e
 * sullo Store vero (`RiteStoreTest` di engine-people).
 *
 * Di serie ogni caso gira con i limiti scritti accanto: una perdita per sempre e ogni ordine di consegna fra dispositivi
 * diversi, con al più uno scavalcamento (o nessuno) fra le buste dirette allo stesso dispositivo. F8.115d · La conferma,
 * la prova attesa e i rinvii nuovi fanno più buste in viaggio, e i casi sono più grandi: di serie nessuno gira più con
 * tutti gli ordini, e i limiti sono quelli scritti accanto (ognuno sotto il milione di stati). Col banco lungo
 * (`-PriteLungo`) ogni caso gira con i limiti interi, tutti gli ordini, fino a 12 milioni di stati.
 */
class RiteMacchinaTest {
  private fun clean(sc: RiteScenario, quick: RiteScenario = sc) {
    RiteBench.clean(MachineRite(), sc, quick, LIMIT)
  }

  /** Il rito; col banco lungo, tutti gli ordini con un doppione e una perdita, come il modello Python. */
  @Test fun `rito`() = clean(RiteScenarios.RITO, RiteScenarios.RITO.with(dups = 0, skips = 0))

  @Test fun `B1 proposta vecchia`() = clean(RiteScenarios.B1, RiteScenarios.B1.with(skips = 0))

  @Test fun `B2 B4 copie perse`() = clean(RiteScenarios.B2_B4, RiteScenarios.B2_B4.with(ticks = 0, skips = 0))

  @Test fun `B3 M3 scadenza`() = clean(RiteScenarios.B3_M3, RiteScenarios.B3_M3.with(ticks = 2, losses = 0, skips = 0))

  @Test fun `M7 messaggio prima`() = clean(RiteScenarios.M7, M7_QUICK)

  @Test fun `due proposte`() = clean(RiteScenarios.DUE, RiteScenarios.DUE.with(skips = 0))

  @Test fun `M1 B5 descrittore vecchio`() = clean(RiteScenarios.M1_B5, M1_B5_QUICK)

  @Test fun `B5 descrittore sopra`() = clean(RiteScenarios.B5, RiteScenarios.B5.with(skips = 0))

  @Test fun `R2 descrittore proposto`() = clean(RiteScenarios.R2, RiteScenarios.R2.with(skips = 1))

  @Test fun `sostituzione`() = clean(RiteScenarios.SOSTITUZIONE, RiteScenarios.SOSTITUZIONE.with(skips = 0))

  @Test fun `M4 M8 richiudi`() = clean(RiteScenarios.M4_M8, RiteScenarios.M4_M8.with(skips = 1))

  @Test fun `R1 nuovo dispositivo`() = clean(RiteScenarios.R1, R1_QUICK)

  @Test fun `R3 membro che mente`() = clean(RiteScenarios.R3, RiteScenarios.R3.with(skips = 0))

  @Test fun `R4 via perso`() = clean(RiteScenarios.R4, RiteScenarios.R4.with(skips = 1))

  @Test fun `via ripetuto`() = clean(RiteScenarios.VIA_RIPETUTO, RiteScenarios.VIA_RIPETUTO.with(skips = 1))

  /** F8.115d · G5 nell'altro ruolo: chi deve accettare manda un «sì» falso; il tablet di Ada non ha la chiave (N1). */
  @Test fun `R3b chi accetta mente`() = clean(RiteScenarios.R3B, RiteScenarios.R3B.with(skips = 0))

  /** F8.115d · N1 nel verso buono: il tablet senza chiave diventa attivo con la conferma del telefono. */
  @Test fun `N1 parola sul tablet`() = clean(RiteScenarios.N1_PAROLA, RiteScenarios.N1_PAROLA.with(skips = 0))

  /** F8.115d · N2: due proposte di Ada accettate in parallelo da due dispositivi di Bruno. */
  @Test fun `due enter`() = clean(RiteScenarios.DUE_ENTER, DUE_ENTER_QUICK)

  /** F8.115d · N2 con la sola perdita che serve alla sua prova al contrario: senza difetti, niente. */
  @Test fun `due enter stretto`() = clean(RiteScenarios.DUE_ENTER_STRETTO, RiteScenarios.DUE_ENTER_STRETTO.with(skips = 0))

  @Test
  fun `le prove al contrario trovano tutte il loro difetto`() {
    val missed = ArrayList<String>()
    for ((fault, sc, want) in RiteScenarios.REVERSE) {
      val r = RiteBench.explore(MachineRite(setOf(fault)), sc, limit = LIMIT, stopOn = want)
      println("$fault, ${r.scenario}, ${r.states} stati: ${r.examples[want]?.let { "trovato $want: ${it.first}\n     " + it.second.joinToString("\n     ") } ?: "NON trovato $want"}")
      if (want !in r.violations) missed += "$fault ($want)"
    }
    assertEquals(emptyList<String>(), missed)
  }

  private companion object {
    /** Il caso più grande di serie (M1-B5 senza perdite) fa 1,8 milioni di stati, e sta nel giga della prova. */
    const val LIMIT = 2_000_000

    val M7_QUICK = RiteScenarios.M7.with(losses = 0, skips = 0)
    val M1_B5_QUICK = RiteScenarios.M1_B5.with(losses = 0, skips = 0)
    val R1_QUICK = RiteScenarios.R1.with(losses = 0, skips = 0)
    val DUE_ENTER_QUICK = RiteScenarios.DUE_ENTER.with(losses = 0, skips = 0)
  }
}
