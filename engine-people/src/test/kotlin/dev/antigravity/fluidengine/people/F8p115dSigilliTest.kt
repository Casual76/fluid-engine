package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.chat.SealRite
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115d · Le correzioni finali delle review `sol-4` e `neon-4` sullo **Store vero** (buste vere, prove vere, file
 * vero): N1 (i fatti dell'altra persona su una mia proposta, dove la chiave non c'è), N3 (la mia proposta con lo stesso
 * nome di una dell'altra persona), N4 (le buste del rito senza proposta), il punto 5 (il descriptor su un sigillo noto),
 * M8 e il ramo della stessa parola di `begin` (punto 7), i tentativi (punto 8), il ritorno di `receive` (domanda 33) e la
 * voce `waiting` (domanda 34). Le prove usano solo ciò che lo Store aveva già: girano anche sulla v3, dove sono rosse.
 */
class F8p115dSigilliTest {
  private val word = SEAL_WORD

  /** La proposta fra le buste ritirate (dell'altra persona, o la copia della mia). */
  private fun proposalIn(events: List<PeopleEvent>): JsonObject = events.firstNotNullOf { e ->
    when (e) {
      is PeopleEvent.Message -> e.payload
      is PeopleEvent.MyCopy -> e.payload
      else -> null
    }?.takeIf { ChatTypes.typeOf(it) == ChatTypes.SIGILLO_PROPOSTA }
  }

  private fun name(fill: Int) = PampaBase64.encode(ByteArray(PampaSeals.ID_BYTES) { fill.toByte() })

  // ── N1 · Il tablet senza la chiave e i fatti dell'altra persona sulla mia proposta ──────────────────────────────────

  @Test
  fun `N1 il tablet senza chiave non si attiva col si di Marco - aspetta la conferma del telefono`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il tablet riceve la copia della mia proposta e il «sì» di Marco, che qui non si può controllare.
    tablet.pickup()
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    assertEquals(SealRite.PROPOSED, tablet.seals.stateOf(t.cidA))
    assertFalse(tablet.events().contains(SealRite.ACTIVE))
    assertFalse("nessun fatto di consenso tenuto qui", SealRite.consent(tablet.seals.factsOf(t.cidA).first.getValue(s)))
    // Il telefono, con la chiave, controlla la prova di Marco e manda la conferma: il tablet la riceve e si attiva.
    t.a.pickup()
    assertEquals(SendCheck.Sealed(s), t.a.seals.sendCheck(t.cidA))
    tablet.pickup()
    assertEquals(SealRite.ACTIVE, tablet.seals.stateOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `N1 un si falso di Marco - il telefono lo butta, il tablet non si attiva e la parola di Marco non apre`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    // Marco non scrive la parola: prende sale e profilo dalla proposta e manda una prova fatta con una parola sua.
    val p = proposalIn(t.m.pickupRaw())
    val salt = PampaBase64.decode((p["salt"] as JsonPrimitive).content)
    val kdf = checkNotNull(SealKdf.parse(p["kdf"]))
    val other = "una parola di Marco"
    val k2 = PampaSeals.sealKey(PampaSeals.stretch(other, salt, kdf), s, t.alessio.mailbox, t.marco.mailbox)
    val fake = PampaSeals.proof(k2, s, t.marco.mailbox)
    t.marco.client.sendMessage(t.alessio.code, ChatTypes.sigilloOk(ChatTypes.newMid(), t.server.now, s, fake), copyToMyDevices = true)
    t.a.pickup()
    assertEquals("il telefono ha la chiave: la prova falsa si butta", SendCheck.Waiting, t.a.seals.sendCheck(t.cidA))
    tablet.pickup()
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    assertFalse(tablet.events().contains(SealRite.ACTIVE))
    // G5 dal lato di chi propone: sul tablet la parola di Marco non apre il sigillo.
    t.server.now += 3_000
    assertEquals(false, tablet.enter(t.cidA, s, other).match())
    assertFalse(tablet.seals.isOpenHere(t.cidA, s))
    // La parola vera: la chiave controlla la prova tenuta, che non torna. Resta proposto, niente conferma a Marco.
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, s, word).match())
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    assertTrue(t.m.pickupRaw().none { it.rite() == ChatTypes.SIGILLO_OK })
  }

  @Test
  fun `N1 la parola scritta sul tablet controlla il si tenuto - vero, il sigillo si attiva e parte la conferma`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il telefono è spento: il «sì» di Marco lo riceve solo il tablet, che non ha la chiave.
    tablet.pickup()
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, s, word).match())
    assertEquals(SendCheck.Sealed(s), tablet.seals.sendCheck(t.cidA))
    assertTrue("la conferma parte dal tablet", t.m.pickupRaw().any { it.rite() == ChatTypes.SIGILLO_OK && it.sealName() == s })
  }

  @Test
  fun `N1 dopo Richiudi e un riavvio la prova attesa controlla ancora il si - il falso si butta, il vero manda la conferma`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    // «Richiudi» sul telefono prima di ogni risposta, poi un riavvio: la chiave se ne va, la prova attesa resta nel file.
    t.a.forget(t.cidA)
    val phone = SealSide(t.alessio.first)
    assertFalse(phone.seals.isOpenHere(t.cidA, s))
    // Un «sì» falso di Marco (una prova fatta con una parola sua): la prova attesa non torna, il telefono lo butta.
    val events = t.m.pickupRaw()
    val p = proposalIn(events)
    val salt = PampaBase64.decode((p["salt"] as JsonPrimitive).content)
    val kdf = checkNotNull(SealKdf.parse(p["kdf"]))
    val k2 = PampaSeals.sealKey(PampaSeals.stretch("una parola di Marco", salt, kdf), s, t.alessio.mailbox, t.marco.mailbox)
    val fake = PampaSeals.proof(k2, s, t.marco.mailbox)
    t.marco.client.sendMessage(t.alessio.code, ChatTypes.sigilloOk(ChatTypes.newMid(), t.server.now, s, fake), copyToMyDevices = true)
    phone.pickup()
    assertEquals(SealRite.PROPOSED, phone.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Waiting, phone.seals.sendCheck(t.cidA))
    // Il «sì» vero: la prova attesa lo controlla. Attivo, ma per scrivere qui serve di nuovo la parola; la conferma parte.
    t.m.feed(events)
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    phone.pickup()
    assertEquals(SealRite.ACTIVE, phone.seals.stateOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, phone.seals.sendCheck(t.cidA))
    assertFalse(phone.seals.isOpenHere(t.cidA, s))
    tablet.pickup()
    assertEquals("il tablet si fida della conferma", SealRite.ACTIVE, tablet.seals.stateOf(t.cidA))
  }

  @Test
  fun `N1 il si arrivato solo al tablet - il tablet rimanda la proposta scaduta e il telefono conferma`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il «sì» di Marco al telefono si perde: lo riceve solo il tablet, che non lo può controllare.
    t.a.feed(t.a.pickupRaw().filter { it.rite() != ChatTypes.SIGILLO_OK })
    tablet.pickup()
    assertEquals(SealRite.PROPOSED, t.a.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    // Otto giorni dopo la proposta è scaduta: il telefono non la rimanda più, il tablet sì (è detta accettata).
    t.server.now += 8 * DAY_MS
    t.a.seals.pump()
    tablet.seals.pump()
    val back = t.m.pickupRaw()
    assertTrue("il tablet rimanda la proposta", back.any { it.rite() == ChatTypes.SIGILLO_PROPOSTA && it.sealName() == s })
    // Marco rimanda il suo «sì» a ogni proposta uguale: arriva al telefono, che lo controlla e conferma.
    t.m.feed(back)
    t.a.pickup()
    assertEquals(SealRite.ACTIVE, t.a.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), t.a.seals.sendCheck(t.cidA))
    tablet.pickup()
    assertEquals(SealRite.ACTIVE, tablet.seals.stateOf(t.cidA))
  }

  // ── N3 · La mia proposta con lo stesso nome di una di Marco ──────────────────────────────────────────────────────

  @Test
  fun `N3 la copia vera della mia proposta prende il posto di quella di Marco con lo stesso nome`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val same = name(5)
    t.m.seals.newSealName = { same }
    t.a.seals.newSealName = { same }
    t.m.begin(t.cidM, "la parola di Marco")
    tablet.pickup()
    assertEquals(SealRite.Who.PEER, tablet.seals.factsOf(t.cidA).first.getValue(same).author)
    // Il telefono non ha visto la proposta di Marco: propone con lo stesso nome.
    assertEquals(same, t.a.begin(t.cidA, word))
    tablet.pickup()
    val f = tablet.seals.factsOf(t.cidA).first.getValue(same)
    assertEquals(SealRite.Who.ME, f.author)
    assertTrue(f.hasProposal)
    t.server.now += 3_000
    assertEquals("la prova di Marco se n'è andata", false, tablet.enter(t.cidA, same, "la parola di Marco").match())
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, same, word).match())
  }

  @Test
  fun `N3 il descrittore della mia proposta prende il posto di quella di Marco con lo stesso nome`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val same = name(6)
    t.m.seals.newSealName = { same }
    t.a.seals.newSealName = { same }
    t.m.begin(t.cidM, "la parola di Marco")
    tablet.pickup()
    val start = t.a.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) }
    assertEquals(same, start.text("s"))
    // La copia della mia proposta non arriva al tablet: Mail gli dà il descrittore della risposta a `begin`.
    tablet.pickupRaw()
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, same, word, start.text("sd")).match())
    assertEquals(SealRite.Who.ME, tablet.seals.factsOf(t.cidA).first.getValue(same).author)
    assertEquals(SealRite.PROPOSED, tablet.seals.stateOf(t.cidA))
  }

  // ── N4 · Le buste del rito senza proposta ────────────────────────────────────────────────────────────────────────

  @Test
  fun `N4 otto si con l'ora nel futuro non tolgono il si vero arrivato dopo`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    // Marco manda prima otto «sì» per sigilli che non esistono, con un'ora fra dieci anni.
    val names = (0 until 8).map { name(40 + it) }
    for ((i, n) in names.withIndex()) {
      val chk = ByteArray(32) { (i + 1).toByte() }
      t.marco.client.sendMessage(t.alessio.code, ChatTypes.sigilloOk(ChatTypes.newMid(), t.server.now + 3_650 * DAY_MS, n, chk))
    }
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il tablet riceve gli otto, uno al secondo, poi il «sì» vero (nove senza proposta), e solo alla fine la copia della
    // mia proposta.
    val events = tablet.pickupRaw()
    val proposal = events.filter { it.rite() == ChatTypes.SIGILLO_PROPOSTA }
    for (e in events - proposal.toSet()) {
      tablet.feed(e)
      t.server.now += 1_000
    }
    // Il «sì» vero, il nono senza proposta, resta (tenuto da parte: il tablet non ha la chiave). Esce il falso più vecchio
    // ad arrivare, ma mai quello della voce `waiting` (il nome più piccolo, che qui è il primo falso).
    assertTrue(s in tablet.seals.claimsOf(t.cidA))
    val shown = tablet.seals.sealOf(t.cidA)
    val first = names.first { it != shown }
    assertEquals(listOf(first), names.filter { it !in tablet.seals.factsOf(t.cidA).first })
    tablet.feed(proposal)
    // La proposta vera vale ancora: non è fra i finiti.
    assertEquals(SealRite.Who.ME, tablet.seals.factsOf(t.cidA).first.getValue(s).author)
    // Gli otto falsi, più nuovi per l'ora di Marco, tengono la chat in attesa: un membro che mente può farlo («Togli»
    // la chiude, stati.md § 5); non può far uscire il sigillo vero.
    assertEquals(SealRite.WAITING, tablet.seals.stateOf(t.cidA))
    t.a.pickup()
    tablet.pickup()
    // Il telefono controlla il «sì» vero e manda la conferma: sul tablet `s` è accettato.
    assertTrue(SealRite.consent(tablet.seals.factsOf(t.cidA).first.getValue(s)))
    val bare = tablet.seals.factsOf(t.cidA).first.filterValues { it.author == null }
    assertTrue(bare.toString(), bare.size <= 8)
    // Il falso uscito non è fra i finiti: se torna, si tiene.
    assertFalse(first in bare)
    tablet.feed(events.first { it.sealName() == first })
    assertTrue(first in tablet.seals.factsOf(t.cidA).first)
  }

  // ── Punto 5 · Il descrittore su un sigillo già noto qui ──────────────────────────────────────────────────────────

  @Test
  fun `punto 5 il descrittore tolto di un sigillo attivo qui porta il via`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val (s, _) = t.rite()
    tablet.pickup()
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
    assertTrue(t.a.remove(t.cidA).ok())
    val removed = checkNotNull(t.a.notices.last { it.event == SealRite.REMOVED }.sd)
    // Il via non arriva al tablet: Mail gli dà il descrittore dell'ultima voce.
    tablet.pickupRaw()
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, s, word, removed).match())
    assertEquals(SealRite.REMOVED, tablet.events().last())
    assertEquals(SendCheck.Open, tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `punto 5 il descrittore attivo di un sigillo proposto qui lo attiva`() = runBlocking {
    val t = SealPair()
    val tablet = t.tablet!!
    val s = t.a.begin(t.cidA, word)
    tablet.pickup()
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    t.a.pickup()
    val active = checkNotNull(t.a.notices.last { it.event == SealRite.ACTIVE }.sd)
    // Il «sì» di Marco e la conferma non arrivano al tablet: Mail gli dà il descrittore attivo.
    tablet.pickupRaw()
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, s, word, active).match())
    assertEquals(SealRite.ACTIVE, tablet.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), tablet.seals.sendCheck(t.cidA))
  }

  // ── M8 e punto 7 · «Richiudi», l'uscita e la stessa parola mentre Argon2id lavora ───────────────────────────────────

  /** Alessio con un Argon2id che si ferma (quando [armed]) finché la prova lo lascia andare; conta le derivazioni ferme. */
  private class Slow(t: SealPair, armedAtStart: Boolean) {
    val armed = AtomicBoolean(armedAtStart)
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
  fun `M8 Richiudi mentre begin aspetta Argon2id - not_ready, niente chiave e niente proposta`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t, armedAtStart = true)
    val beginning = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    assertTrue(slow.side.forget(t.cidA).ok())
    slow.release.countDown()
    val r = beginning.await()
    assertEquals(r.toString(), "not_ready", r.reason())
    assertNull(slow.side.seals.stateOf(t.cidA))
    assertTrue(t.m.pickupRaw().none { it.rite() != null })
  }

  @Test
  fun `M8 l'uscita mentre begin aspetta Argon2id - not_ready, niente chiave e niente proposta`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t, armedAtStart = true)
    val beginning = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    slow.side.seals.wipe()
    slow.release.countDown()
    val r = beginning.await()
    assertEquals(r.toString(), "not_ready", r.reason())
    assertNull(slow.side.seals.stateOf(t.cidA))
    assertTrue(t.m.pickupRaw().none { it.rite() != null })
  }

  @Test
  fun `punto 7 la stessa parola mentre arriva il si - bad_request con un solo Argon2id e nessuna proposta nuova`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t, armedAtStart = false)
    val s = slow.side.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    slow.armed.set(true)
    val again = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    slow.side.pickup()
    slow.release.countDown()
    val r = again.await()
    assertEquals(r.toString(), "bad_request", r.reason())
    assertEquals("un solo Argon2id", 1, slow.calls.get())
    assertEquals(SendCheck.Sealed(s), slow.side.seals.sendCheck(t.cidA))
    assertTrue(t.m.pickupRaw().none { it.rite() == ChatTypes.SIGILLO_PROPOSTA && it.sealName() != s })
  }

  @Test
  fun `punto 7 la stessa parola e intanto Richiudi - not_ready con un solo Argon2id`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val slow = Slow(t, armedAtStart = false)
    val s = slow.side.begin(t.cidA, word)
    t.m.pickup()
    slow.armed.set(true)
    val again = async(Dispatchers.IO) { slow.side.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) } }
    assertTrue(slow.started.await(30, TimeUnit.SECONDS))
    assertTrue(slow.side.forget(t.cidA).ok())
    slow.release.countDown()
    val r = again.await()
    assertEquals(r.toString(), "not_ready", r.reason())
    assertEquals("un solo Argon2id", 1, slow.calls.get())
    assertTrue(t.m.pickupRaw().none { it.rite() == ChatTypes.SIGILLO_PROPOSTA && it.sealName() != s })
  }

  // ── Punto 8 · I tentativi sulla parola ───────────────────────────────────────────────────────────────────────────

  @Test
  fun `punto 8 una parola troppo corta e' bad_request e non consuma tentativi`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    repeat(12) { assertEquals("bad_request", t.m.enter(t.cidM, s, "ab").reason()) }
    assertEquals("subito dopo, e oltre i dieci dell'ora", true, t.m.enter(t.cidM, s, word).match())
  }

  @Test
  fun `punto 8 senza memoria per Argon2id il tentativo non si conta`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    val low = AtomicBoolean(true)
    val tight = SealSide(t.marco.first, SealDerivations(freeBytes = { if (low.get()) 0L else Long.MAX_VALUE }))
    t.server.now += 3_000
    assertEquals("unavailable", tight.enter(t.cidM, s, word).reason())
    low.set(false)
    assertEquals(true, tight.enter(t.cidM, s, word).match())
  }

  @Test
  fun `punto 8 una parola mentre un'altra derivazione lavora non consuma un tentativo`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    val armed = AtomicBoolean(true)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val slow = SealSide(t.marco.first, SealDerivations(stretch = { w, salt, kdf ->
      if (armed.getAndSet(false)) {
        started.countDown()
        release.await()
      }
      PampaSeals.stretch(w, salt, kdf)
    }))
    t.server.now += 3_000
    val first = async(Dispatchers.IO) { slow.enter(t.cidM, s, "una parola sbagliata") }
    assertTrue(started.await(30, TimeUnit.SECONDS))
    t.server.now += 2_000
    assertEquals("Busy", "rate_limited", slow.enter(t.cidM, s, word).reason())
    release.countDown()
    assertEquals(false, first.await().match())
    // 3 secondi dopo il primo tentativo, 1 dopo quello rifiutato: si prova.
    t.server.now += 1_000
    assertEquals(true, slow.enter(t.cidM, s, word).match())
  }

  // ── Domande 33 e 34 ──────────────────────────────────────────────────────────────────────────────────────────────

  /** Marco scrive in chiaro ad Alessio: la busta ritirata dal telefono, senza passarla allo Store dei sigilli. */
  private suspend fun plainFromMarco(t: SealPair): PeopleEvent {
    t.marco.client.sendMessage(t.alessio.code, ChatTypes.messaggio(ChatTypes.newMid(), t.server.now, "in chiaro"))
    return t.a.pickupRaw().single { it is PeopleEvent.Message && ChatTypes.typeOf(it.payload) == ChatTypes.MESSAGGIO }
  }

  @Test
  fun `domanda 33 receive rende true per un messaggio in chiaro dove la chat e' sigillata`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    assertFalse(t.a.seals.receive(plainFromMarco(t)))
    t.rite()
    assertTrue(t.a.seals.receive(plainFromMarco(t)))
  }

  @Test
  fun `domanda 34 un messaggio sigillato senza la proposta - voce waiting senza sd, e Togli la chiude`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = name(9)
    val mid = ChatTypes.newMid()
    val c = PampaSeals.closeContent(PampaCrypto.random(32), s, t.marco.mailbox, mid, "dentro".toByteArray())
    t.marco.client.sendMessage(t.alessio.code, ChatTypes.sigillato(mid, t.server.now, s, "testo", c))
    t.a.pickup()
    val waiting = t.a.notices.single()
    assertEquals("waiting", waiting.event)
    assertEquals(s, waiting.s)
    assertNull(waiting.sd)
    assertEquals(SendCheck.Waiting, t.a.seals.sendCheck(t.cidA))
    assertTrue("accettato a metà: il chiaro è «arrivato senza sigillo»", t.a.seals.receive(plainFromMarco(t)))
    assertTrue(t.a.remove(t.cidA).ok())
    val end = t.a.notices.last()
    assertEquals(s, end.s)
    assertTrue(end.event, end.event == SealRite.REMOVED || end.event == SealRite.CANCELLED)
    assertEquals(SendCheck.Open, t.a.seals.sendCheck(t.cidA))
  }
}
