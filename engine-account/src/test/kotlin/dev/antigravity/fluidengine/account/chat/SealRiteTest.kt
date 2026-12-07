package dev.antigravity.fluidengine.account.chat

import dev.antigravity.fluidengine.account.chat.SealRite.State
import dev.antigravity.fluidengine.account.chat.SealRite.Who
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115c · La macchina del rito da sola, sui tempi: la scadenza da `min(nascita, prima volta vista qui)` (un orologio
 * avanti di chi propone non allunga i 7 giorni, una busta arrivata tardi non li fa ripartire) e «una volta al giorno»
 * come almeno 23 ore. Il resto della macchina lo prova il banco (`RiteMacchinaTest` in engine-account-testing).
 * F8.115d · N1, N2, N3 e la voce `waiting`, con le sole funzioni che la macchina aveva già (le nuove: `F8p115dSealRiteTest`).
 */
class SealRiteTest {
  private val now = 1_796_040_000_000L

  private fun proposedAt(born: Long, seenAt: Long) = SealRite.proposal(emptyMap(), S, Who.PEER, born, seenAt).seals

  @Test
  fun `una proposta nata nel futuro scade sette giorni dopo la prima volta vista qui`() {
    // L'orologio di chi propone è avanti di dieci giorni: la nascita scritta nella busta è nel futuro.
    val seals = proposedAt(born = now + 10 * DAY, seenAt = now)
    assertEquals(State.Proposed(S), SealRite.state(seals, now))
    assertEquals("un attimo prima dei 7 giorni", State.Proposed(S), SealRite.state(seals, now + WEEK - 1))
    assertEquals("7 giorni dopo la prima volta vista, non dopo la nascita", State.None, SealRite.state(seals, now + WEEK))
  }

  @Test
  fun `una proposta arrivata tardi scade dalla sua nascita`() {
    // Arriva solo il rinvio del sesto giorno: i 7 giorni contano dalla nascita, non dall'arrivo.
    val seals = proposedAt(born = now - 6 * DAY, seenAt = now)
    assertEquals(State.Proposed(S), SealRite.state(seals, now))
    assertEquals(State.None, SealRite.state(seals, now + DAY))
  }

  @Test
  fun `una volta al giorno vuol dire almeno 23 ore`() {
    val t = SealRite.Timing.REAL
    assertTrue("mai fatto", t.daily(null, now))
    assertFalse(t.daily(now, now + 23 * HOUR - 1))
    assertTrue(t.daily(now, now + 23 * HOUR))
    assertFalse(t.hourly(now, now + HOUR - 1))
    assertTrue(t.hourly(now, now + HOUR))
  }

  // ── F8.115d ──────────────────────────────────────────────────────────────────────────────────────────────────────

  @Test
  fun `N1 il si dell'altra persona non controllato non da' il consenso alla mia proposta`() {
    val mine = SealRite.proposal(emptyMap(), S, Who.ME, now, now).seals
    val heard = SealRite.ok(mine, S, Who.PEER, now, now).seals
    assertEquals(State.Proposed(S), SealRite.state(heard, now))
    assertTrue("detta accettata: non scade", SealRite.claimed(heard.getValue(S)))
    assertEquals(State.Proposed(S), SealRite.state(heard, now + 30 * DAY))
    val read = SealRite.sealed(mine, S, Who.PEER, now, now).seals
    assertEquals("un messaggio sigillato non aperto qui, uguale", State.Proposed(S), SealRite.state(read, now))
  }

  @Test
  fun `N2 un sigillo accettato superato da uno piu' nuovo accettato riceve il via`() {
    var seals = SealRite.proposal(emptyMap(), "s1", Who.PEER, now, now).seals
    seals = SealRite.enter(seals, "s1", now).seals
    assertEquals(State.Active("s1"), SealRite.state(seals, now))
    seals = SealRite.proposal(seals, "s2", Who.PEER, now + 1_000, now + 1_000).seals
    // La copia del mio «sì» al più nuovo, scritto su un altro mio dispositivo.
    val step = SealRite.ok(seals, "s2", Who.ME, now + 2_000, now + 2_000)
    assertTrue(step.acts.toString(), SealRite.Act.SendVia("s1") in step.acts)
    assertTrue(step.seals.getValue("s1").removed)
    assertEquals(State.Active("s2"), SealRite.state(step.seals, now + 2_000))
  }

  @Test
  fun `N3 la copia della mia proposta prende il posto di una dell'altra persona con lo stesso nome`() {
    var seals = SealRite.proposal(emptyMap(), S, Who.PEER, now, now).seals
    seals = SealRite.ok(seals, S, Who.PEER, now, now).seals
    val f = SealRite.proposal(seals, S, Who.ME, now + 1_000, now + 1_000).seals.getValue(S)
    assertEquals(Who.ME, f.author)
    assertEquals(now + 1_000, f.born)
    assertTrue(f.hasProposal)
    assertTrue("i fatti dell'altra proposta se ne vanno", f.said.isEmpty())
    // Il contrario no: la proposta dell'altra persona non prende il posto della mia.
    val mine = SealRite.proposal(emptyMap(), S, Who.ME, now, now).seals
    assertEquals(Who.ME, SealRite.proposal(mine, S, Who.PEER, now + 1_000, now + 1_000).seals.getValue(S).author)
  }

  @Test
  fun `domanda 34 accettato senza la proposta - voce waiting, e Togli la chiude`() {
    val seals = SealRite.sealed(emptyMap(), S, Who.PEER, now, now).seals
    assertEquals(State.Incomplete, SealRite.state(seals, now))
    val (shown, out) = SealRite.notices(null, seals, now)
    assertEquals(SealRite.Shown(S, "waiting"), shown)
    assertEquals(listOf(SealRite.Shown(S, "waiting")), out)
    val removed = SealRite.remove(seals, now).seals
    assertEquals(listOf(SealRite.Shown(S, SealRite.REMOVED)), SealRite.notices(shown, removed, now).second)
  }

  @Test
  fun `domanda 34 proposte tutte sostituite - voce waiting sulla piu' vecchia`() {
    var seals = SealRite.proposal(emptyMap(), "s1", Who.PEER, now, now).seals
    seals = SealRite.proposal(seals, "s2", Who.PEER, now + 1_000, now + 1_000).seals
    seals = SealRite.via(seals, "s2", now + 1_000).seals
    assertEquals(State.Held, SealRite.state(seals, now + 1_000))
    assertEquals(SealRite.Shown("s1", "waiting"), SealRite.notices(null, seals, now + 1_000).first)
  }

  private companion object {
    const val S = "s1"
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR
    const val WEEK = 7 * DAY
  }
}
