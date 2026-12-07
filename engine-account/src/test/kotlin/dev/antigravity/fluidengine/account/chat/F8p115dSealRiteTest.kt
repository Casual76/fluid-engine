package dev.antigravity.fluidengine.account.chat

import dev.antigravity.fluidengine.account.chat.SealRite.Act
import dev.antigravity.fluidengine.account.chat.SealRite.State
import dev.antigravity.fluidengine.account.chat.SealRite.Who
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115d · Le parti nuove della macchina del rito: il fatto controllato (`checked`, N1), la conferma di chi propone, la
 * chiave che arriva dopo ([SealRite.vouch]), il sigillo della voce `waiting` e il fatto controllato nel file.
 */
class F8p115dSealRiteTest {
  private val now = 1_796_040_000_000L

  private fun mine() = SealRite.proposal(emptyMap(), S, Who.ME, now, now).seals

  @Test
  fun `il si controllato qui con la chiave da' il consenso e fa partire la conferma una volta sola`() {
    val step = SealRite.ok(mine(), S, Who.PEER, now, now, checked = true)
    assertEquals(State.Active(S), SealRite.state(step.seals, now))
    assertEquals(listOf(Act.SendOk(S)), step.acts.filterIsInstance<Act.SendOk>())
    assertTrue(step.seals.getValue(S).hasOk)
    val again = SealRite.ok(step.seals, S, Who.PEER, now + 1, now + 1, checked = true)
    assertTrue("la conferma c'è già", again.acts.none { it is Act.SendOk })
  }

  @Test
  fun `un messaggio sigillato aperto qui vale come il si controllato`() {
    val step = SealRite.sealed(mine(), S, Who.PEER, now, now, checked = true)
    assertEquals(State.Active(S), SealRite.state(step.seals, now))
    assertTrue(step.acts.contains(Act.SendOk(S)))
  }

  @Test
  fun `la copia della conferma da' il consenso anche dove la chiave non c'e'`() {
    var seals = SealRite.ok(mine(), S, Who.PEER, now, now).seals
    assertEquals(State.Proposed(S), SealRite.state(seals, now))
    seals = SealRite.ok(seals, S, Who.ME, now + 1, now + 1).seals
    assertEquals(State.Active(S), SealRite.state(seals, now + 1))
  }

  @Test
  fun `la chiave arrivata dopo controlla il si tenuto - vero attiva e conferma, falso no`() {
    val heard = SealRite.ok(mine(), S, Who.PEER, now, now).seals
    val good = SealRite.vouch(heard, S, ok = true, now = now + 1)
    assertEquals(State.Active(S), SealRite.state(good.seals, now + 1))
    assertTrue(good.acts.contains(Act.SendOk(S)))
    val bad = SealRite.vouch(heard, S, ok = false, now = now + 1)
    assertEquals(State.Proposed(S), SealRite.state(bad.seals, now + 1))
    assertTrue(bad.acts.isEmpty())
    assertTrue("un sigillo che qui non c'è resta fuori", SealRite.vouch(emptyMap(), S, ok = true, now = now).seals.isEmpty())
  }

  @Test
  fun `su una proposta dell'altra persona il suo si controllato non basta`() {
    val theirs = SealRite.proposal(emptyMap(), S, Who.PEER, now, now).seals
    val f = SealRite.ok(theirs, S, Who.PEER, now, now, checked = true).seals.getValue(S)
    assertTrue(f.checked)
    assertEquals("conta solo il mio «sì»", State.Proposed(S), SealRite.state(mapOf(S to f), now))
  }

  @Test
  fun `il sigillo della voce waiting - prima quello senza proposta`() {
    var seals = SealRite.proposal(emptyMap(), "s1", Who.PEER, now, now).seals
    seals = SealRite.enter(seals, "s1", now).seals
    seals = SealRite.ok(seals, "s3", Who.PEER, now + 1, now + 1).seals
    assertEquals(State.Incomplete, SealRite.state(seals, now + 1))
    assertEquals("s3", SealRite.waitedSeal(seals, now + 1))
    assertTrue(SealRite.Shown("s3", SealRite.WAITING).live)
  }

  @Test
  fun `il fatto controllato resta nel file - chk solo quando c'e'`() {
    val f = SealRite.ok(mine(), S, Who.PEER, now, now, checked = true).seals.getValue(S)
    val o = SealRite.encode(f)
    assertEquals(JsonPrimitive(true), o["chk"])
    assertEquals(f, SealRite.decode(o))
    val plain = SealRite.encode(mine().getValue(S))
    assertNull(plain["chk"])
    assertFalse(SealRite.decode(plain).checked)
  }

  private companion object {
    const val S = "s1"
  }
}
