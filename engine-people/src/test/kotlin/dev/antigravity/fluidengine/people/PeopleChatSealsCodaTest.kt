package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115b · Ciò che ha bisogno dell'API nuova: la coda delle buste del rito nel file (un arresto fra lo stato e la busta,
 * simulato con [PeopleChatSeals.beforeSend]) e l'esito [SendCheck.Waiting]. Su F8.115 queste prove non compilano: lì
 * la coda non c'era, e lo stato a metà dava `Open`.
 */
class PeopleChatSealsCodaTest {
  private class Crash : RuntimeException("arresto simulato")

  @Test
  fun `M5 un arresto fra lo stato e la busta non perde il via - lo manda il giro dopo, o la chiamata ripetuta`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    t.rite()
    t.a.seals.beforeSend = { throw Crash() }
    assertTrue(runCatching { t.a.remove(t.cidA) }.exceptionOrNull() is Crash)
    t.m.pickup()
    assertEquals("il via non è ancora partito", PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    // Lo Store riparte: lo stato è già «tolto» e la coda nel file manda il via al primo giro.
    val restarted = SealSide(t.alessio.first)
    assertEquals(PeopleChatSeals.REMOVED, restarted.seals.stateOf(t.cidA))
    restarted.seals.pump()
    t.m.pickup()
    assertEquals(PeopleChatSeals.REMOVED, t.m.seals.stateOf(t.cidM))
    assertEquals(SendCheck.Open, t.m.seals.sendCheck(t.cidM))
  }

  @Test
  fun `M5 anche il si dopo la parola giusta resta in coda se lo Store si ferma - e la seconda chiamata lo manda`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, SEAL_WORD)
    t.m.pickup()
    t.server.now += 3_000
    t.m.seals.beforeSend = { throw Crash() }
    assertTrue(runCatching { t.m.enter(t.cidM, s, SEAL_WORD) }.exceptionOrNull() is Crash)
    assertEquals(PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    t.a.pickup()
    assertEquals(PeopleChatSeals.PROPOSED, t.a.seals.stateOf(t.cidA))
    t.m.seals.beforeSend = {}
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, SEAL_WORD).match())
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
  }

  @Test
  fun `B2 con lo stato a meta' l'invio aspetta - Waiting, e sealOutgoing risponde not_ready`() = runBlocking {
    val t = SealPair()
    val s = t.a.begin(t.cidA, SEAL_WORD)
    val tablet = t.tablet!!
    tablet.pickupRaw()
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, SEAL_WORD).match())
    tablet.pickup()
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    val refused = runCatching { tablet.seals.sealOutgoing(t.cidA, ChatTypes.messaggio(ChatTypes.newMid(), SEAL_AT, "in chiaro?")) }.exceptionOrNull()
    assertEquals("not_ready", (refused as PeopleChatSeals.Refused).reason)
  }
}
