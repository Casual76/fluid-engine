package dev.antigravity.fluidengine.account.chat

import dev.antigravity.fluidengine.account.chat.SealRite.Act
import dev.antigravity.fluidengine.account.chat.SealRite.State
import dev.antigravity.fluidengine.account.chat.SealRite.Who
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115e · La macchina del rito dopo la verifica `sol-5` e `neon-5`: la conferma non parte per una mia proposta già
 * tolta (3a), e un mio «sì» arrivato prima della mia proposta con un'altra prova se ne va (N1 con N3).
 */
class F8p115eSealRiteTest {
  private val now = 1_796_040_000_000L

  private fun mine() = SealRite.proposal(emptyMap(), S, Who.ME, now, now).seals

  @Test
  fun `3a la conferma non parte per una mia proposta gia' tolta - col si controllato`() {
    val removed = SealRite.via(mine(), S, now).seals
    assertTrue(removed.getValue(S).removed)
    val step = SealRite.ok(removed, S, Who.PEER, now + 1, now + 1, checked = true)
    assertTrue(step.acts.toString(), step.acts.none { it is Act.SendOk })
  }

  @Test
  fun `3a la conferma non parte per una mia proposta gia' tolta - con la chiave arrivata dopo`() {
    val held = SealRite.ok(SealRite.via(mine(), S, now).seals, S, Who.PEER, now + 1, now + 1).seals
    val step = SealRite.vouch(held, S, true, now + 2)
    assertTrue(step.acts.toString(), step.acts.none { it is Act.SendOk })
  }

  @Test
  fun `3a su una mia proposta viva la conferma parte ancora`() {
    val step = SealRite.ok(mine(), S, Who.PEER, now + 1, now + 1, checked = true)
    assertEquals(State.Active(S), SealRite.state(step.seals, now + 1))
    assertEquals(listOf(Act.SendOk(S)), step.acts.filterIsInstance<Act.SendOk>())
  }

  @Test
  fun `N1 e N3 un mio si arrivato prima della mia proposta con un'altra prova se ne va`() {
    val before = SealRite.ok(emptyMap(), S, Who.ME, now, now).seals
    val step = SealRite.proposal(before, S, Who.ME, now, now + 1, stray = true)
    val f = step.seals.getValue(S)
    assertEquals(Who.ME, f.author)
    assertTrue(f.toString(), Who.ME !in f.said && !f.hasOk && f.saidAt == null)
    assertTrue(!SealRite.consent(f))
    assertEquals(State.Proposed(S), SealRite.state(step.seals, now + 1))
  }

  @Test
  fun `N1 e N3 un mio si arrivato prima della mia proposta con la mia prova resta`() {
    val before = SealRite.ok(emptyMap(), S, Who.ME, now, now).seals
    val f = SealRite.proposal(before, S, Who.ME, now, now + 1).seals.getValue(S)
    assertTrue(f.toString(), Who.ME in f.said && f.hasOk)
    assertTrue(SealRite.consent(f))
  }

  private companion object {
    const val S = "c2lnaWxsby1lLTEyMzQ1Ng"
  }
}
