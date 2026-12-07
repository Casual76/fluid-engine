package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115b · **Il seguito della review di F8.115** (`review/sol.md`): gli stati del rito con le buste in ritardo, in
 * disordine e perse, su telefono e tablet insieme; il ripristino; il contatto tolto; la scadenza; il limite sulla
 * parola; Argon2id e «Richiudi» insieme; la forma delle risposte. Ogni prova usa solo l'API di F8.115, così gira anche
 * sull'albero di prima (dove cade).
 */
class PeopleChatSealsSeguitoTest {
  private val word = SEAL_WORD

  // ── B1 · Un sigillo attivo finisce solo col suo via ───────────────────────────────────────────────────────────────

  @Test
  fun `B1 una proposta vecchia arrivata dopo l'attivazione non spegne il sigillo, ne da Marco ne sul tablet`() = runBlocking {
    val t = SealPair()
    val first = t.a.begin(t.cidA, "la prima parola che ci siamo detti")
    t.server.now += 3_000
    val second = t.a.begin(t.cidA, word)
    assertNotEquals(first, second)
    // Marco riceve le due proposte, ma la prima per ultima: scrive la parola della seconda.
    val got = t.m.pickupRaw()
    t.m.feed(got.filter { it.sealName() == second })
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, second, word).match())
    t.m.feed(got.filter { it.sealName() == first })
    assertEquals(PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    assertEquals(second, t.m.seals.sealOf(t.cidM))
    assertEquals("gli invii di Marco restano chiusi col secondo", SendCheck.Sealed(second), t.m.seals.sendCheck(t.cidM))
    assertTrue(t.m.notices.toString(), t.m.notices.none { it.s == second && it.event == PeopleChatSeals.REMOVED })
    // Alessio riceve il sì: attivo il secondo.
    t.a.pickup()
    assertEquals(SendCheck.Sealed(second), t.a.seals.sendCheck(t.cidA))
    // Il tablet di Alessio: le copie e il sì, la copia della prima proposta per ultima.
    val tablet = t.tablet!!
    val onTablet = tablet.pickupRaw()
    tablet.feed(onTablet.filterNot { it.sealName() == first })
    tablet.feed(onTablet.filter { it.sealName() == first })
    assertEquals(PeopleChatSeals.ACTIVE, tablet.seals.stateOf(t.cidA))
    assertEquals(second, tablet.seals.sealOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `B1 una proposta nuova mentre il sigillo e' attivo aspetta il suo via, poi si vede`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val (s, _) = t.rite()
    assertTrue(t.a.remove(t.cidA).ok())
    t.server.now += 3_000
    val next = t.a.begin(t.cidA, "un'altra parola ancora")
    // A Marco il via arriva dopo la proposta nuova.
    val got = t.m.pickupRaw()
    val via = got.single { it.rite() == ChatTypes.SIGILLO_VIA }
    t.m.feed(got - via)
    assertEquals("senza il via il sigillo resta attivo", PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    assertEquals(SendCheck.Sealed(s), t.m.seals.sendCheck(t.cidM))
    assertTrue("finché aspetta, Mail non la vede", t.m.notices.none { it.s == next })
    t.m.feed(via)
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    assertEquals(next, t.m.seals.sealOf(t.cidM))
    assertEquals("proposto: niente in chiaro (D-99)", SendCheck.Waiting, t.m.seals.sendCheck(t.cidM))
    assertEquals(listOf(PeopleChatSeals.REMOVED, PeopleChatSeals.PROPOSED), t.m.events().takeLast(2))
    assertTrue(t.m.notices.last().notify)
  }

  @Test
  fun `B1 al si per una proposta gia' sostituita si risponde col via, e le due parti tornano d'accordo`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val first = t.a.begin(t.cidA, "la prima parola che ci siamo detti")
    // Marco vede solo la prima e dice sì; intanto Alessio ha già cambiato parola.
    t.m.pickup()
    t.server.now += 3_000
    val second = t.a.begin(t.cidA, word)
    assertEquals(true, t.m.enter(t.cidM, first, "la prima parola che ci siamo detti").match())
    t.a.pickup()
    assertEquals(second, t.a.seals.sealOf(t.cidA))
    assertEquals(PeopleChatSeals.PROPOSED, t.a.seals.stateOf(t.cidA))
    // Marco riceve la seconda proposta e il via della prima: la seconda è quella di adesso, per tutti e due.
    t.m.pickup()
    assertEquals(second, t.m.seals.sealOf(t.cidM))
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    assertEquals("proposto: niente in chiaro (D-99)", SendCheck.Waiting, t.m.seals.sendCheck(t.cidM))
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, second, word).match())
    t.a.pickup()
    assertEquals(SendCheck.Sealed(second), t.a.seals.sendCheck(t.cidA))
    assertEquals(SendCheck.Sealed(second), t.m.seals.sendCheck(t.cidM))
  }

  // ── B2 · Gli altri miei dispositivi non restano indietro ──────────────────────────────────────────────────────────

  @Test
  fun `B2 la copia della proposta persa sul tablet - il si aspetta nel file, l'invio aspetta, poi la copia torna`() = runBlocking {
    val t = SealPair()
    val s = t.a.begin(t.cidA, word)
    val tablet = t.tablet!!
    assertEquals(ChatTypes.SIGILLO_PROPOSTA, tablet.pickupRaw().single().rite())
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il sì arriva al tablet prima della proposta (persa): niente in chiaro, neanche dopo un riavvio dello Store.
    tablet.pickup()
    val waiting = tablet.seals.sendCheck(t.cidA)
    assertNotEquals("il tablet sa che è sigillata", SendCheck.Open, waiting)
    assertFalse(waiting is SendCheck.Sealed)
    val restarted = SealSide(t.alessio.device(1))
    assertNotEquals(SendCheck.Open, restarted.seals.sendCheck(t.cidA))
    // Il telefono riceve il sì; al giro del giorno dopo rimanda la proposta uguale (l'eco, F8.115c), con la copia ai miei.
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    t.server.now += DAY_MS
    t.a.seals.pump()
    restarted.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, restarted.seals.stateOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, restarted.seals.sendCheck(t.cidA))
    assertEquals(PeopleChatSeals.ACTIVE, restarted.events().last())
    assertTrue(restarted.events().toString(), restarted.events().none { it == PeopleChatSeals.CANCELLED || it == PeopleChatSeals.REMOVED })
  }

  @Test
  fun `B2 il si prima della proposta sul tablet - lo stato si ricompone`() = runBlocking {
    val t = SealPair()
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    val tablet = t.tablet!!
    val got = tablet.pickupRaw()
    assertEquals(listOf(ChatTypes.SIGILLO_PROPOSTA, ChatTypes.SIGILLO_OK), got.mapNotNull { it.rite() })
    tablet.feed(got.reversed())
    // F8.115d (N1): il tablet non ha la chiave e non può controllare il «sì» di Marco: lo tiene da parte e aspetta.
    assertEquals(PeopleChatSeals.PROPOSED, tablet.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Waiting, tablet.seals.sendCheck(t.cidA))
    // Il telefono controlla il «sì» e manda la conferma: il tablet diventa sigillato.
    t.a.pickup()
    tablet.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, tablet.seals.stateOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `B2 la sola conferma col primo messaggio sigillato vale su telefono e tablet`() = runBlocking {
    val t = SealPair()
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    // Il sì di Marco si perde per tutti i dispositivi di Alessio; poi Marco scrive, sigillato.
    t.lose(t.marco.mailbox, t.alessio.mailbox)
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(ChatTypes.newMid(), SEAL_AT, "ciao, sigillato"))
    t.marco.client.sendMessage(t.alessio.code, sealed)
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), t.a.seals.sendCheck(t.cidA))
    t.tablet!!.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.tablet.seals.stateOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, t.tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `B2 i rinvii portano la copia ai miei dispositivi - la proposta al tablet di Alessio, il si al tablet di Marco`() = runBlocking {
    val t = SealPair(marcoDevices = 2)
    val s = t.a.begin(t.cidA, word)
    // La proposta si perde per Marco, e la sua copia per il tablet di Alessio.
    t.lose(t.alessio.mailbox, t.marco.mailbox)
    t.tablet!!.pickupRaw()
    t.server.now += DAY_MS
    t.a.seals.pump()
    t.tablet.pickup()
    assertEquals(PeopleChatSeals.PROPOSED, t.tablet.seals.stateOf(t.cidA))
    // Marco dice sì dal telefono; il suo tablet perde la copia del sì, Alessio perde il sì.
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    val mTablet = t.mTablet!!
    mTablet.feed(mTablet.pickupRaw().filter { it is PeopleEvent.Message })
    assertEquals(PeopleChatSeals.PROPOSED, mTablet.seals.stateOf(t.cidM))
    t.lose(t.marco.mailbox, t.alessio.mailbox)
    // Il giorno dopo la proposta torna; Marco rimanda lo stesso sì, anche al suo tablet.
    t.server.now += DAY_MS
    t.a.seals.pump()
    t.m.pickup()
    mTablet.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, mTablet.seals.stateOf(t.cidM))
    assertEquals(SendCheck.NeedsWord, mTablet.seals.sendCheck(t.cidM))
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
  }

  // ── M1 · Il descrittore dà la chiave, non lo stato di adesso ──────────────────────────────────────────────────────

  @Test
  fun `M1 un sigillo tolto, ripristinato col descrittore, da' la chiave per i messaggi ma non torna attivo`() = runBlocking {
    val t = SealPair(alessioDevices = 3)
    val (s, _) = t.rite()
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, SEAL_AT, "prima del via"))
    assertTrue(t.a.remove(t.cidA).ok())
    val sd = t.a.seals.descriptorOf(t.cidA)!!
    t.alessio.device(2).client.pickup()
    val fresh = SealSide(t.alessio.device(2))
    t.server.now += 3_000
    assertEquals(true, fresh.enter(t.cidA, s, word, sd).match())
    assertNotEquals(PeopleChatSeals.ACTIVE, fresh.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Open, fresh.seals.sendCheck(t.cidA))
    val opened = fresh.open(t.cidA, s, sealItem(sealRef(t.cidA, fresh.pidOf(t.marco), mid), sealed.text("c")))
    assertEquals("prima del via", opened["items"]!!.jsonArray.single().jsonObject["body"]!!.jsonObject.text("text"))
  }

  @Test
  fun `M1 un sigillo attivato dal primo messaggio, ripristinato, riparte attivo`() = runBlocking {
    val t = SealPair(alessioDevices = 3)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    t.lose(t.marco.mailbox, t.alessio.mailbox)
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, SEAL_AT, "il primo"))
    t.marco.client.sendMessage(t.alessio.code, sealed)
    t.a.pickup()
    t.a.open(t.cidA, s, sealItem(sealRef(t.cidA, t.a.pidOf(t.marco), mid), sealed.text("c")))
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    val sd = t.a.seals.descriptorOf(t.cidA)!!
    t.alessio.device(2).client.pickup()
    val fresh = SealSide(t.alessio.device(2))
    t.server.now += 3_000
    assertEquals(true, fresh.enter(t.cidA, s, word, sd).match())
    assertEquals(PeopleChatSeals.ACTIVE, fresh.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), fresh.seals.sendCheck(t.cidA))
  }

  // ── M2 · L'autore dal sigillo, non dalla rubrica ──────────────────────────────────────────────────────────────────

  @Test
  fun `M2 senza il contatto in rubrica i messaggi sigillati dell'altro si aprono ancora, anche su un telefono nuovo`() = runBlocking {
    val t = SealPair(alessioDevices = 3)
    val (s, _) = t.rite()
    val pid = t.a.pidOf(t.marco)
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, SEAL_AT, "anche dopo"))
    val sd = t.a.seals.descriptorOf(t.cidA)!!
    t.alessio.client.remove(t.marco.code)
    assertNull(t.alessio.client.contact(t.marco.code)?.takeIf { it.accepted })
    val item = sealItem(sealRef(t.cidA, pid, mid), sealed.text("c"))
    assertEquals(1, t.a.open(t.cidA, s, item)["items"]!!.jsonArray.size)
    t.alessio.device(2).client.pickup()
    val fresh = SealSide(t.alessio.device(2))
    t.server.now += 3_000
    assertEquals(true, fresh.enter(t.cidA, s, word, sd).match())
    assertEquals(1, fresh.open(t.cidA, s, item)["items"]!!.jsonArray.size)
  }

  // ── M3 · La scadenza dalla nascita della proposta ─────────────────────────────────────────────────────────────────

  @Test
  fun `M3 la scadenza parte dalla nascita della proposta, anche se arriva solo il rinvio del sesto giorno`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    t.a.begin(t.cidA, word)
    t.lose(t.alessio.mailbox, t.marco.mailbox)
    repeat(6) {
      t.server.now += DAY_MS
      t.a.seals.pump()
      if (it < 5) t.lose(t.alessio.mailbox, t.marco.mailbox)
    }
    t.m.pickup()
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    t.server.now += DAY_MS + 60_000
    t.m.seals.pump()
    assertEquals(PeopleChatSeals.CANCELLED, t.m.seals.stateOf(t.cidM))
  }

  @Test
  fun `M3 una proposta scaduta non si completa e non si ridà, anche senza il giro di pump`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 8 * DAY_MS
    val before = t.from(t.marco.mailbox, t.alessio.mailbox)
    t.m.enter(t.cidM, s, word)
    assertEquals("nessun sì per una proposta scaduta", before, t.from(t.marco.mailbox, t.alessio.mailbox))
    assertNotEquals(PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    assertEquals(SendCheck.Open, t.m.seals.sendCheck(t.cidM))
    assertNotEquals("la stessa parola fa una proposta nuova", s, t.a.begin(t.cidA, word))
  }

  @Test
  fun `M3 dopo Richiudi la proposta si rimanda lo stesso`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    t.a.begin(t.cidA, word)
    assertTrue(t.a.forget(t.cidA).ok())
    t.lose(t.alessio.mailbox, t.marco.mailbox)
    t.server.now += DAY_MS
    t.a.seals.pump()
    assertEquals(1, t.from(t.alessio.mailbox, t.marco.mailbox))
  }

  // ── M4 · Il limite sulla parola resta ─────────────────────────────────────────────────────────────────────────────

  @Test
  fun `M4 il limite sulla parola resta dopo Richiudi e dopo un riavvio dello Store`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    repeat(10) {
      t.server.now += 3_000
      assertEquals(false, t.m.enter(t.cidM, s, "parola sbagliata numero $it").match())
    }
    t.server.now += 3_000
    assertEquals("rate_limited", t.m.enter(t.cidM, s, word).reason())
    assertTrue(t.m.forget(t.cidM).ok())
    t.server.now += 3_000
    assertEquals("anche dopo Richiudi", "rate_limited", t.m.enter(t.cidM, s, word).reason())
    val restarted = SealSide(t.marco.first)
    t.server.now += 3_000
    assertEquals("anche dopo un riavvio", "rate_limited", restarted.enter(t.cidM, s, word).reason())
    t.server.now += 3_600_000L
    assertEquals(true, restarted.enter(t.cidM, s, word).match())
  }

  @Test
  fun `M4 i tentativi per un sigillo senza dati qui non contano e non scrivono il file`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val file = java.io.File(t.marco.first.dir, PeopleChatSeals.FILE_NAME)
    val before = if (file.exists()) file.readBytes() else null
    val unknown = PampaBase64.encode(ByteArray(PampaSeals.ID_BYTES) { 7 })
    repeat(12) {
      t.server.now += 3_000
      assertEquals("not_ready", t.m.enter(t.cidM, unknown, "parola qualunque numero $it").reason())
    }
    val after = if (file.exists()) file.readBytes() else null
    assertTrue("il file dei sigilli non cambia", before.contentEquals(after))
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals("dodici tentativi senza dati non contano per il limite", true, t.m.enter(t.cidM, s, word).match())
  }

  // ── M5 · Argon2id, il blocco e «Richiudi» ─────────────────────────────────────────────────────────────────────────

  @Test
  fun `M5 Richiudi mentre Argon2id lavora vince - la chiave non torna`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val s = t.a.begin(t.cidA, word)
    t.m.pickup()
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val slow = SealSide(t.marco.first, SealDerivations(stretch = { w, salt, kdf -> started.countDown(); release.await(); PampaSeals.stretch(w, salt, kdf) }))
    t.server.now += 3_000
    val entering = async(Dispatchers.IO) { slow.enter(t.cidM, s, word) }
    assertTrue(started.await(30, TimeUnit.SECONDS))
    assertTrue(slow.forget(t.cidM).ok())
    release.countDown()
    val r = entering.await()
    assertFalse(r.toString(), slow.seals.isOpenHere(t.cidM, s))
    assertNotEquals(true, r.match())
  }

  @Test
  fun `M5 un si arrivato mentre Argon2id lavora a un begin nuovo non viene sovrascritto`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val armed = AtomicBoolean(false)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val slow = SealSide(
      t.alessio.first,
      SealDerivations(stretch = { w, salt, kdf ->
        if (armed.get()) {
          started.countDown()
          release.await()
        }
        PampaSeals.stretch(w, salt, kdf)
      }),
    )
    val s = slow.begin(t.cidA, word)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s, word).match())
    armed.set(true)
    val beginning = async(Dispatchers.IO) { slow.call(dev.antigravity.fluidengine.account.chat.ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", "un'altra parola per noi") } }
    assertTrue(started.await(30, TimeUnit.SECONDS))
    slow.pickup()
    release.countDown()
    val r = beginning.await()
    assertEquals(r.toString(), "bad_request", r.reason())
    assertEquals(PeopleChatSeals.ACTIVE, slow.seals.stateOf(t.cidA))
    assertEquals(s, slow.seals.sealOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), slow.seals.sendCheck(t.cidA))
  }

  // ── M6 · Gli stessi casi del finto, sul percorso vero ─────────────────────────────────────────────────────────────

  @Test
  fun `M6 contenuto manomesso, sigillo vecchio riaperto con uno nuovo attivo, un mio messaggio da un altro dispositivo`() = runBlocking {
    val t = SealPair()
    val (s1, _) = t.rite()
    val sd1 = t.a.seals.descriptorOf(t.cidA)!!
    val pid = t.a.pidOf(t.marco)
    val mid1 = ChatTypes.newMid()
    val old = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid1, SEAL_AT, "col primo sigillo"))
    // Un byte cambiato nel mezzo della forma chiusa: non si apre.
    val tampered = PampaBase64.encode(PampaBase64.decode(old.text("c")).also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() })
    assertEquals(0, t.a.open(t.cidA, s1, sealItem(sealRef(t.cidA, pid, mid1), tampered))["items"]!!.jsonArray.size)
    // Tolto il primo, un secondo sigillo attivo.
    assertTrue(t.a.remove(t.cidA).ok())
    t.m.pickup()
    t.server.now += 3_000
    val second = "la seconda parola per noi due"
    val s2 = t.a.begin(t.cidA, second)
    t.m.pickup()
    t.server.now += 3_000
    assertEquals(true, t.m.enter(t.cidM, s2, second).match())
    t.a.pickup()
    // Un mio messaggio sigillato dal tablet si apre sul telefono, come «me».
    val tablet = t.tablet!!
    tablet.pickup()
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
    t.server.now += 3_000
    assertEquals(true, tablet.enter(t.cidA, s2, second).match())
    val mid2 = ChatTypes.newMid()
    val mine = tablet.seals.sealOutgoing(t.cidA, ChatTypes.messaggio(mid2, SEAL_AT, "dal tablet"))
    t.alessio.device(1).client.sendMessage(t.marco.code, mine, copyToMyDevices = true)
    t.a.pickup()
    val fromTablet = t.a.open(t.cidA, s2, sealItem(sealRef(t.cidA, "me", mid2), mine.text("c")))
    assertEquals("dal tablet", fromTablet["items"]!!.jsonArray.single().jsonObject["body"]!!.jsonObject.text("text"))
    // «Richiudi», poi il primo sigillo riaperto per leggere la storia: quello di adesso resta il secondo.
    assertTrue(t.a.forget(t.cidA).ok())
    t.server.now += 3_000
    assertEquals(true, t.a.enter(t.cidA, s1, word, sd1).match())
    assertEquals(s2, t.a.seals.sealOf(t.cidA))
    assertEquals(SendCheck.NeedsWord, t.a.seals.sendCheck(t.cidA))
    assertEquals(1, t.a.open(t.cidA, s1, sealItem(sealRef(t.cidA, pid, mid1), old.text("c")))["items"]!!.jsonArray.size)
    // «Togli» vale per il sigillo di adesso.
    assertTrue(t.a.remove(t.cidA).ok())
    t.m.pickup()
    assertEquals(PeopleChatSeals.REMOVED, t.m.seals.stateOf(t.cidM))
    assertEquals(s2, t.m.seals.sealOf(t.cidM))
  }

  // ── m1 · A interruttore spento le copie come prima ────────────────────────────────────────────────────────────────

  @Test
  fun `m1 a interruttore spento una copia con un nome riservato del rito arriva come prima`() = runBlocking {
    val server = FakePeopleServer()
    val bruno = BenchPerson(server, "Bruno", deviceCount = 2)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    befriendForSeals(bruno, carla)
    bruno.device(1).client.pickup()
    val odd = buildJsonObject {
      put("t", ChatTypes.SIGILLO_OK)
      put("v", 1)
      put("id", ChatTypes.newMid())
      put("at", SEAL_AT)
      put("novita", "un campo che oggi nessuno conosce")
    }
    bruno.client.sendMessage(carla.code, odd, copyToMyDevices = true)
    val got = bruno.device(1).client.pickup()
    assertTrue(got.toString(), got.any { it is PeopleEvent.MyCopy && ChatTypes.typeOf(it.payload) == ChatTypes.SIGILLO_OK })
    assertTrue(got.toString(), got.none { it is PeopleEvent.Detected })
  }

  // ── m2 · La risposta di open a schema chiuso ──────────────────────────────────────────────────────────────────────

  @Test
  fun `m2 la risposta di open e' a schema chiuso - ref ricostruito, e un file col testo storto non torna`() = runBlocking {
    val t = SealPair(alessioDevices = 1)
    val (s, _) = t.rite()
    val pid = t.a.pidOf(t.marco)
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, SEAL_AT, "a schema chiuso"))
    val ref = JsonObject(sealRef(t.cidA, pid, mid) + ("extra" to JsonPrimitive("da Mail")))
    val one = t.a.open(t.cidA, s, sealItem(ref, sealed.text("c")))["items"]!!.jsonArray.single().jsonObject
    assertEquals(sealRef(t.cidA, pid, mid), one["ref"])
    // Un file sigillato con un `text` che è un oggetto: si chiude con la chiave del sigillo ricavata qui dalla parola.
    val data = PampaSeals.openDescriptor(t.a.ids.serviceKey(PampaChatIds.SEAL_DESCRIPTOR), t.cidA, s, t.a.seals.descriptorOf(t.cidA)!!)
    val k = PampaSeals.stretch(word, data.salt, data.kdf)
    val key = PampaSeals.sealKey(k, s, t.alessio.mailbox, t.marco.mailbox)
    val fileMid = ChatTypes.newMid()
    val inner = buildJsonObject {
      put("t", ChatTypes.FILE)
      put("v", 1)
      put("id", fileMid)
      put("at", SEAL_AT)
      put("k", "foto")
      put("name", "foto.jpg")
      put("mime", "image/jpeg")
      put("size", 10)
      put("f", "file-sul-server")
      put("key", PampaBase64.encode(PampaCrypto.random(32)))
      put("sha", PampaBase64.encode(PampaCrypto.random(32)))
      put("exp", SEAL_AT + DAY_MS)
      putJsonObject("text") { put("dentro", "un oggetto") }
    }
    val c = PampaSeals.closeContent(key, s, t.marco.mailbox, fileMid, inner.toString().toByteArray())
    val opened = t.a.open(t.cidA, s, sealItem(sealRef(t.cidA, pid, fileMid), c))
    assertEquals(opened.toString(), JsonArray(emptyList()), opened["items"])
  }
}
