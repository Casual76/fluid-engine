package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115e · Le due correzioni della verifica `sol-5` sullo **Store vero**: la copia di un mio «sì» a una proposta di Marco
 * con lo stesso nome di una mia (N1 con N3), arrivata dove la chiave non c'è, e «Annulla» mentre `begin` con una parola
 * nuova aspetta Argon2id (punto 7). Le prove usano solo ciò che lo Store aveva già: girano anche sulla d, dove sono rosse.
 */
class F8p115eSigilliTest {
  private val word = SEAL_WORD
  private val marcoWord = "la parola di Marco"

  private fun name(fill: Int) = PampaBase64.encode(ByteArray(PampaSeals.ID_BYTES) { fill.toByte() })

  /**
   * Marco propone col nome della proposta di Alessio; il telefono non l'ha ancora vista e propone [same] con la sua
   * parola. Il tablet vede prima la proposta di Marco e scrive la parola di Marco: il suo «sì» parte, con la copia ai
   * dispositivi di Alessio (la copia della mia proposta non gli è ancora arrivata).
   */
  private suspend fun twoWithOneName(t: SealPair, same: String) {
    t.m.seals.newSealName = { same }
    t.a.seals.newSealName = { same }
    t.m.begin(t.cidM, marcoWord)
    assertEquals(same, t.a.begin(t.cidA, word))
    val tablet = t.tablet!!
    tablet.feed(tablet.pickupRaw().filterIsInstance<PeopleEvent.Message>())
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, same, marcoWord).match())
  }

  /** Su [side] la mia proposta [same] resta proposta: nessun consenso, nessun `active` nel descrittore, niente in chiaro. */
  private fun assertStillProposed(side: SealSide, t: SealPair, same: String) {
    val (facts, _) = side.seals.factsOf(t.cidA)
    val f = facts.getValue(same)
    assertEquals(SealRite.Who.ME, f.author)
    assertFalse("il «sì» era per la proposta di Marco", SealRite.consent(f))
    assertEquals(SealRite.PROPOSED, side.seals.stateOf(t.cidA))
    assertEquals(SealRite.PROPOSED, SealRite.descriptorState(facts, same, t.server.now))
    assertEquals(SendCheck.Waiting, side.seals.sendCheck(t.cidA))
    assertFalse(side.events().contains(SealRite.ACTIVE))
  }

  // ── N1 con N3 · La copia di un mio «sì» a un'altra proposta con lo stesso nome ───────────────────────────────────────

  @Test
  fun `N1 e N3 dopo Richiudi la copia del mio si alla proposta di Marco con lo stesso nome non attiva la mia`() = runBlocking {
    val t = SealPair()
    val same = name(7)
    twoWithOneName(t, same)
    // «Richiudi» sul telefono: la chiave se ne va. Poi arrivano la proposta di Marco e la copia del «sì» del tablet.
    assertTrue(t.a.forget(t.cidA).ok())
    val atPhone = t.a.pickupRaw()
    assertTrue("la copia del «sì» del tablet", atPhone.any { it is PeopleEvent.MyCopy && it.rite() == ChatTypes.SIGILLO_OK })
    t.a.feed(atPhone)
    assertStillProposed(t.a, t, same)
  }

  @Test
  fun `N1 e N3 la copia del mio si arrivata prima della mia proposta con lo stesso nome non la fa accettata`() = runBlocking {
    val t = SealPair(alessioDevices = 3)
    val same = name(8)
    twoWithOneName(t, same)
    // Un terzo dispositivo di Alessio, senza chiave: prima la copia del «sì» del tablet, poi la copia della mia proposta.
    val third = SealSide(t.alessio.device(2))
    val events = third.pickupRaw()
    val ok = events.single { it is PeopleEvent.MyCopy && it.rite() == ChatTypes.SIGILLO_OK }
    val mine = events.single { it is PeopleEvent.MyCopy && it.rite() == ChatTypes.SIGILLO_PROPOSTA }
    third.feed(ok, mine)
    assertStillProposed(third, t, same)
  }

  // ── Punto 7 · «Annulla» mentre `begin` con una parola nuova aspetta Argon2id ─────────────────────────────────────────

  /** Alessio con un Argon2id che si ferma (quando [armed]) finché la prova lo lascia andare; conta le derivazioni ferme. */
  private class Slow(t: SealPair) {
    val armed = AtomicBoolean(false)
    val calls = AtomicInteger(0)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val side = SealSide(
      t.alessio.first,
      SealDerivations(stretch = { w, salt, kdf ->
        if (armed.get()) {
          calls.incrementAndGet()
          started.countDown()
          release.await()
        }
        PampaSeals.stretch(w, salt, kdf)
      }),
    )
  }

  @Test
  fun `punto 7 una parola nuova e intanto Annulla - not_ready con un solo Argon2id e nessuna proposta nuova`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t)
    val s = slow.side.begin(t.cidA, word)
    t.m.pickup()
    slow.armed.set(true)
    val again = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", "un'altra parola, nuova") } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    // «Annulla la proposta» mentre Argon2id lavora sulla parola nuova.
    assertTrue(slow.side.remove(t.cidA).ok())
    slow.release.countDown()
    val r = again.await()
    assertEquals(r.toString(), "not_ready", r.reason())
    assertEquals("un solo Argon2id", 1, slow.calls.get())
    assertEquals("nessuna proposta nuova", setOf(s), slow.side.seals.factsOf(t.cidA).first.keys)
    assertTrue(t.m.pickupRaw().none { it.rite() == ChatTypes.SIGILLO_PROPOSTA && it.sealName() != s })
  }

  @Test
  fun `punto 7 una parola nuova senza Annulla - la proposta nuova prende il posto della vecchia`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t)
    val s = slow.side.begin(t.cidA, word)
    t.m.pickup()
    slow.armed.set(true)
    slow.release.countDown()
    val r = slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", "un'altra parola, nuova") }
    assertTrue(r.toString(), r.ok())
    assertEquals("due Argon2id: la parola nuova non è quella della proposta", 2, slow.calls.get())
    val s2 = r.text("s")
    assertTrue(s2 != s)
    assertEquals(SealRite.Who.ME, slow.side.seals.factsOf(t.cidA).first.getValue(s2).author)
    assertTrue(t.m.pickupRaw().any { it.rite() == ChatTypes.SIGILLO_PROPOSTA && it.sealName() == s2 })
  }
}
