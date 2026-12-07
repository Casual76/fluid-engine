package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaSeals
import dev.antigravity.fluidengine.account.crypto.PampaSeals.SealKdf
import dev.antigravity.fluidengine.account.crypto.SealDerivations
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleChatSeals
import dev.antigravity.fluidengine.people.store.PeopleChatSeals.SendCheck
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.115 · M-41 · **Il rito della parola nello Store**, con due persone vere sul server finto e Argon2id vero (profilo
 * leggero per la velocità; il forte in una prova): proposta, parola sbagliata e giusta, `sigillo-ok`, gli stati su tutti
 * i dispositivi, `needs_word`, il telefono nuovo col descrittore, i rimandi, la scadenza, due proposte insieme, il
 * sigillo tolto, e le porte di `chat.seal.*` (§ 3.9, § 1.5, § 1.6 del progetto del canale della Chat).
 */
class PeopleChatSealsTest {
  private val word = "Nuvola arancione, sempre"
  private val at = 1_764_900_000_000L
  private val on = PeopleConfig(chatSeals = true)

  /** Un dispositivo con il suo Store dei sigilli; [pickup] passa al rito ogni busta ritirata, come farà M-20. */
  private class Side(val dev: BenchDevice, derivations: SealDerivations = SealDerivations(), profile: SealKdf = SealKdf.LIGHT) {
    val notices = ArrayList<PeopleChatSeals.SealNotice>()
    val seals = PeopleChatSeals(dev.client, File(dev.dir, PeopleChatSeals.FILE_NAME), dev.vault, derivations, { profile }, { dev.person.server.now }) { notices += it }
    val ids = PeopleChatIds(dev.client)
    val client get() = dev.client

    suspend fun pickup(): List<PeopleEvent> = dev.client.pickup().also { for (e in it) seals.receive(e) }
    fun cidOf(other: BenchPerson) = ids.directCid(dev.client.contact(other.code)!!.card.root)
    fun pidOf(other: BenchPerson) = ids.pid(dev.client.contact(other.code)!!.card.root)
    fun events() = notices.map { it.event }
  }

  private fun befriend(a: BenchPerson, b: BenchPerson) = runBlocking {
    a.client.request(a.client.lookup(b.code), "Ciao ${b.name}!")
    b.client.accept(b.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    a.client.pickup()
    b.client.pickup()
    a.client.pickup()
  }

  private suspend fun PeopleChatSeals.call(method: String, build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) = handle(method, buildJsonObject(build))
  private fun JsonObject.s(k: String) = this[k]!!.jsonPrimitive.content
  private fun JsonObject.ok() = this["ok"]!!.jsonPrimitive.booleanOrNull == true
  private fun JsonObject.reason() = this["reason"]?.jsonPrimitive?.content
  private fun FakePeopleServer.from(box: String, to: String) = mailboxes[to]!!.envelopes.count { it.from == box }

  /** Alessio (telefono e tablet) e Marco, amici, coi loro Store dei sigilli. */
  private inner class Two(alessioDevices: Int = 2) {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = alessioDevices, config = on)
    val marco = BenchPerson(server, "Marco", deviceCount = 1, config = on)

    init {
      befriend(alessio, marco)
      runBlocking { for (d in alessio.devices.drop(1)) d.client.pickup() }
    }

    val a = Side(alessio.first)
    val tablet = if (alessioDevices > 1) Side(alessio.device(1)) else null
    val m = Side(marco.first)
    val cidA = a.cidOf(marco)
    val cidM = m.cidOf(alessio)

    /** Tutto il rito: Alessio propone, Marco scrive la stessa parola, Alessio riceve il sì. Rende il nome e la gemma. */
    fun rite(): Pair<String, String> = runBlocking {
      val start = a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", cidA); put("word", word) }
      m.pickup()
      server.now += 3_000
      val enter = m.seals.call(ChatWire.SEAL_ENTER) { put("cid", cidM); put("s", start.s("s")); put("word", word) }
      assertTrue(enter.toString(), enter["match"]!!.jsonPrimitive.booleanOrNull == true)
      a.pickup()
      start.s("s") to start.s("gem")
    }
  }

  @Test
  fun `il rito completo - proposta, parola sbagliata, parola giusta, si, e la stessa gemma sui due telefoni`() = runBlocking {
    val t = Two()
    val start = t.a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) }
    assertTrue(start.toString(), start.ok())
    val s = start.s("s")
    assertTrue(PampaSeals.isId(s))
    assertEquals(PeopleChatSeals.PROPOSED, t.a.seals.stateOf(t.cidA))
    assertEquals("finché è proposto non parte niente in chiaro (D-99)", SendCheck.Waiting, t.a.seals.sendCheck(t.cidA))
    // La proposta arriva a Marco come voce `seal` da notificare, col descrittore chiuso, e mai con la parola.
    val proposal = t.m.pickup().filterIsInstance<PeopleEvent.Message>().single().payload
    assertEquals(ChatTypes.SIGILLO_PROPOSTA, ChatTypes.typeOf(proposal))
    assertEquals(setOf("t", "v", "id", "at", "s", "salt", "kdf", "chk"), proposal.keys)
    assertFalse(proposal.toString().lowercase().contains("nuvola"))
    assertEquals(listOf(PeopleChatSeals.PROPOSED), t.m.events())
    assertTrue(t.m.notices.single().notify)
    assertEquals(s, t.m.notices.single().s)
    // Parola sbagliata: niente si apre e niente parte.
    val before = t.server.from(t.marco.mailbox, t.alessio.mailbox)
    t.server.now += 3_000
    val wrong = t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", s); put("word", "nuvola azzurra") }
    assertEquals(false, wrong["match"]!!.jsonPrimitive.booleanOrNull)
    assertNull(wrong["gem"])
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    assertEquals(before, t.server.from(t.marco.mailbox, t.alessio.mailbox))
    // Parola giusta, scritta in un altro modo: stessa gemma, Marco attivo, parte il sì.
    t.server.now += 3_000
    val right = t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", s); put("word", "  NUVOLA arancione... sempre!") }
    assertEquals(true, right["match"]!!.jsonPrimitive.booleanOrNull)
    assertEquals(start.s("gem"), right.s("gem"))
    assertEquals(PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
    assertEquals(SendCheck.Sealed(s), t.m.seals.sendCheck(t.cidM))
    // Alessio controlla la prova di Marco: attivo.
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    assertEquals(listOf(PeopleChatSeals.ACTIVE), t.a.events())
    assertEquals(SendCheck.Sealed(s), t.a.seals.sendCheck(t.cidA))
    // Il tablet di Alessio sa lo stato (dalla copia della proposta e dal sì), ma la chiave non ce l'ha.
    val tablet = t.tablet!!
    tablet.pickup()
    assertEquals(listOf(PeopleChatSeals.PROPOSED, PeopleChatSeals.ACTIVE), tablet.events())
    assertEquals(SendCheck.NeedsWord, tablet.seals.sendCheck(t.cidA))
    val refused = runCatching { tablet.seals.sealOutgoing(t.cidA, ChatTypes.messaggio(ChatTypes.newMid(), at, "in chiaro?")) }.exceptionOrNull()
    assertEquals("needs_word", (refused as PeopleChatSeals.Refused).reason)
    // Sul tablet basta la parola: il sigillo è suo, coi dati arrivati dalle buste.
    val onTablet = tablet.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", word) }
    assertEquals(start.s("gem"), onTablet.s("gem"))
    assertEquals(SendCheck.Sealed(s), tablet.seals.sendCheck(t.cidA))
  }

  @Test
  fun `un messaggio sigillato si apre solo col suo riferimento e torna a Mail nella sua forma`() = runBlocking {
    val t = Two()
    val (s, _) = t.rite()
    val mid = ChatTypes.newMid()
    val quoted = ChatTypes.newMid()
    val inner = ChatTypes.messaggio(mid, at, "Solo per noi due.", re = ChatTypes.Ref(quoted, t.alessio.mailbox), seal = "sorpresa")
    val sealed = t.m.seals.sealOutgoing(t.cidM, inner)
    assertEquals(ChatTypes.SIGILLATO, ChatTypes.typeOf(sealed))
    assertEquals(mid, ChatTypes.midOf(sealed))
    assertFalse(sealed.toString().contains("noi due"))
    t.marco.client.sendMessage(t.alessio.code, sealed)
    val arrived = t.a.pickup().filterIsInstance<PeopleEvent.Message>().single().payload
    assertEquals(sealed, arrived)
    val ref = buildJsonObject { put("cid", t.cidA); put("from", t.a.pidOf(t.marco)); put("mid", mid) }
    fun item(r: JsonObject, blob: String = arrived.s("c")) = buildJsonObject { put("ref", r); put("blob", blob) }
    suspend fun open(seal: String, vararg items: JsonObject) = t.a.seals.call(ChatWire.SEAL_OPEN) {
      put("cid", t.cidA); put("s", seal); put("items", JsonArray(items.toList()))
    }
    val opened = open(s, item(ref))
    assertTrue(opened.toString(), opened.ok())
    val one = opened["items"]!!.jsonArray.single().jsonObject
    assertEquals(ref, one["ref"])
    val body = one["body"]!!.jsonObject
    assertEquals(
      buildJsonObject {
        put("t", ChatTypes.MESSAGGIO)
        put("text", "Solo per noi due.")
        putJsonObject("re") { put("mid", quoted); put("from", "me") }
        putJsonObject("seal") { put("k", "sorpresa") }
      },
      body,
    )
    assertEquals(false, opened["more"]!!.jsonPrimitive.booleanOrNull)
    // Spostata su un altro mid, su un altro autore o con un byte cambiato non torna.
    val moved = listOf(
      item(JsonObject(ref + ("mid" to kotlinx.serialization.json.JsonPrimitive(ChatTypes.newMid())))),
      item(JsonObject(ref + ("from" to kotlinx.serialization.json.JsonPrimitive("me")))),
      item(ref, PampaBase64.encode(PampaBase64.decode(arrived.s("c")).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })),
    )
    for (x in moved) assertEquals(x.toString(), 0, open(s, x)["items"]!!.jsonArray.size)
    // Un altro sigillo, o un telefono che ha richiuso: `needs_word`.
    assertEquals("needs_word", open(PampaBase64.encode(PampaCrypto.random(16)), item(ref)).reason())
    t.a.seals.call(ChatWire.SEAL_FORGET) { put("cid", t.cidA) }
    assertEquals("needs_word", open(s, item(ref)).reason())
    assertEquals(SendCheck.NeedsWord, t.a.seals.sendCheck(t.cidA))
  }

  @Test
  fun `un telefono nuovo apre il sigillo col descrittore e la parola`() = runBlocking {
    val t = Two(alessioDevices = 3)
    val (s, gem) = t.rite()
    val sd = t.a.notices.last().sd
    // Il terzo dispositivo ha la rubrica ma nessuna busta del rito: come un telefono dopo il ripristino.
    t.alessio.device(2).client.pickup()
    val fresh = Side(t.alessio.device(2))
    assertNull(fresh.seals.stateOf(t.cidA))
    assertEquals("not_ready", fresh.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", word) }.reason())
    t.server.now += 3_000
    // Il descrittore di Marco è chiuso col suo segreto: qui non si apre. Uno inventato neanche: come senza descrittore.
    val marcoSd = t.m.seals.descriptorOf(t.cidM)!!
    assertEquals("not_ready", fresh.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", word); put("sd", marcoSd) }.reason())
    t.server.now += 3_000
    assertEquals("not_ready", fresh.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", word); put("sd", PampaBase64.encode(PampaCrypto.random(120))) }.reason())
    t.server.now += 3_000
    val wrong = fresh.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", "parola diversa"); put("sd", sd) }
    assertEquals(false, wrong["match"]!!.jsonPrimitive.booleanOrNull)
    t.server.now += 3_000
    val right = fresh.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidA); put("s", s); put("word", word); put("sd", sd) }
    assertEquals(gem, right.s("gem"))
    assertEquals(PeopleChatSeals.ACTIVE, fresh.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Sealed(s), fresh.seals.sendCheck(t.cidA))
    // E apre i messaggi sigillati di Marco.
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, at, "anche qui"))
    val ref = buildJsonObject { put("cid", t.cidA); put("from", fresh.pidOf(t.marco)); put("mid", mid) }
    val opened = fresh.seals.call(ChatWire.SEAL_OPEN) {
      put("cid", t.cidA); put("s", s); putJsonArray("items") { addJsonObject { put("ref", ref); put("blob", sealed.s("c")) } }
    }
    assertEquals("anche qui", opened["items"]!!.jsonArray.single().jsonObject["body"]!!.jsonObject.s("text"))
  }

  @Test
  fun `la proposta persa si rimanda uguale una volta al giorno, il si perso pure, e dopo 7 giorni scade`() = runBlocking {
    val t = Two(alessioDevices = 1)
    val start = t.a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) }
    val s = start.s("s")
    t.server.mailboxes[t.marco.mailbox]!!.envelopes.clear()
    t.a.seals.pump()
    assertEquals("lo stesso giorno non si rimanda", 0, t.server.from(t.alessio.mailbox, t.marco.mailbox))
    t.server.now += 24 * 3_600_000L
    t.a.seals.pump()
    t.a.seals.pump()
    assertEquals("una volta al giorno", 1, t.server.from(t.alessio.mailbox, t.marco.mailbox))
    t.m.pickup()
    assertEquals(s, t.m.notices.single().s)
    t.server.now += 3_000
    t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", s); put("word", word) }
    // Il sì si perde; il giorno dopo la proposta torna, uguale, e Marco rimanda lo stesso sì.
    val ok = t.server.mailboxes[t.alessio.mailbox]!!.envelopes.filter { it.from == t.marco.mailbox }
    t.server.mailboxes[t.alessio.mailbox]!!.envelopes.removeAll(ok)
    t.server.now += 24 * 3_600_000L
    t.a.seals.pump()
    t.m.pickup()
    assertEquals("la proposta ripetuta non è una voce nuova", 1, t.m.notices.count { it.event == PeopleChatSeals.PROPOSED })
    t.a.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    // Una proposta che nessuno completa scade dopo 7 giorni, qui e dall'altra parte.
    t.a.seals.call(ChatWire.SEAL_REMOVE) { put("cid", t.cidA) }
    t.m.pickup()
    t.server.now += 3_000
    val again = t.a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", "un'altra parola ancora") }
    assertNotEquals(s, again.s("s"))
    t.m.pickup()
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    t.server.now += 7 * 24 * 3_600_000L
    t.a.seals.pump()
    t.m.seals.pump()
    assertEquals(PeopleChatSeals.CANCELLED, t.a.seals.stateOf(t.cidA))
    assertEquals(PeopleChatSeals.CANCELLED, t.m.seals.stateOf(t.cidM))
    assertEquals(PeopleChatSeals.CANCELLED, t.m.notices.last().event)
  }

  @Test
  fun `due proposte insieme - vale il nome piu piccolo, e chi perde scrive la parola per l'altra`() = runBlocking {
    val t = Two(alessioDevices = 1)
    val mine = t.a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidA); put("word", word) }.s("s")
    val his = t.m.seals.call(ChatWire.SEAL_BEGIN) { put("cid", t.cidM); put("word", "la sua parola segreta") }.s("s")
    t.a.pickup()
    t.m.pickup()
    val winner = minOf(mine, his)
    assertEquals(winner, t.a.seals.sealOf(t.cidA))
    assertEquals(winner, t.m.seals.sealOf(t.cidM))
    assertEquals(PeopleChatSeals.PROPOSED, t.a.seals.stateOf(t.cidA))
    assertEquals(PeopleChatSeals.PROPOSED, t.m.seals.stateOf(t.cidM))
    val (loser, loserCid, loserWord) = if (winner == mine) Triple(t.m, t.cidM, word) else Triple(t.a, t.cidA, "la sua parola segreta")
    val winnerSide = if (winner == mine) t.a else t.m
    assertEquals(listOf(PeopleChatSeals.CANCELLED, PeopleChatSeals.PROPOSED), loser.events())
    t.server.now += 3_000
    val enter = loser.seals.call(ChatWire.SEAL_ENTER) { put("cid", loserCid); put("s", winner); put("word", loserWord) }
    assertEquals(true, enter["match"]!!.jsonPrimitive.booleanOrNull)
    winnerSide.pickup()
    assertEquals(PeopleChatSeals.ACTIVE, t.a.seals.stateOf(t.cidA))
    assertEquals(PeopleChatSeals.ACTIVE, t.m.seals.stateOf(t.cidM))
  }

  @Test
  fun `togliere il sigillo vale per tutti e due, e i messaggi vecchi restano chiusi ma si aprono`() = runBlocking {
    val t = Two()
    val (s, _) = t.rite()
    val mid = ChatTypes.newMid()
    val sealed = t.m.seals.sealOutgoing(t.cidM, ChatTypes.messaggio(mid, at, "prima del via"))
    assertTrue(t.a.seals.call(ChatWire.SEAL_REMOVE) { put("cid", t.cidA) }.ok())
    assertEquals(PeopleChatSeals.REMOVED, t.a.seals.stateOf(t.cidA))
    assertEquals(SendCheck.Open, t.a.seals.sendCheck(t.cidA))
    t.m.pickup()
    assertEquals(PeopleChatSeals.REMOVED, t.m.notices.last().event)
    assertEquals(SendCheck.Open, t.m.seals.sendCheck(t.cidM))
    t.tablet!!.pickup()
    assertEquals(PeopleChatSeals.REMOVED, t.tablet.seals.stateOf(t.cidA))
    val ref = buildJsonObject { put("cid", t.cidA); put("from", t.a.pidOf(t.marco)); put("mid", mid) }
    val opened = t.a.seals.call(ChatWire.SEAL_OPEN) {
      put("cid", t.cidA); put("s", s); putJsonArray("items") { addJsonObject { put("ref", ref); put("blob", sealed.s("c")) } }
    }
    assertEquals(1, opened["items"]!!.jsonArray.size)
  }

  @Test
  fun `le porte di chat seal - parola corta, conversazione sconosciuta, sigillo gia attivo, memoria, custodia chiusa, fretta`() = runBlocking {
    val t = Two(alessioDevices = 1)
    suspend fun begin(side: Side, cid: String, w: String) = side.seals.call(ChatWire.SEAL_BEGIN) { put("cid", cid); put("word", w) }
    assertEquals("bad_request", begin(t.a, t.cidA, "ab").reason())
    assertEquals("unknown_conversation", begin(t.a, PampaBase64.encode(PampaCrypto.random(16)), word).reason())
    assertEquals("bad_request", t.a.seals.handle(ChatWire.SEAL_BEGIN, null).reason())
    assertEquals("unknown_method", t.a.seals.handle("chat.seal.altro", buildJsonObject { }).reason())
    // Poca memoria: Argon2id non parte.
    val poor = Side(t.alessio.first, SealDerivations(freeBytes = { 40L shl 20 }), SealKdf.STRONG)
    assertEquals("unavailable", begin(poor, t.cidA, word).reason())
    // Custodia chiusa (prima del primo sblocco).
    t.alessio.first.vault.allLocked = true
    val locked = Side(t.alessio.first)
    assertEquals("locked", begin(locked, t.cidA, word).reason())
    t.alessio.first.vault.allLocked = false
    // Il rito col profilo forte, poi un secondo begin a sigillo attivo.
    val strong = Side(t.alessio.first, profile = SealKdf.STRONG)
    val start = begin(strong, t.cidA, word)
    assertTrue(start.toString(), start.ok())
    val proposal = t.m.pickup().filterIsInstance<PeopleEvent.Message>().single().payload
    assertEquals(SealKdf.STRONG.json(), proposal["kdf"])
    t.server.now += 3_000
    assertEquals(true, t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", start.s("s")); put("word", word) }["match"]!!.jsonPrimitive.booleanOrNull)
    strong.pickup()
    assertEquals("bad_request", begin(strong, t.cidA, word).reason())
    // Fretta: due prove a meno di 2 secondi (F8.115d: la prima con una parola sbagliata ma accettabile, perché una troppo
    // corta è `bad_request` e non conta). E un nome storto.
    t.server.now += 3_000
    assertEquals(false, t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", start.s("s")); put("word", "un'altra parola") }["match"]!!.jsonPrimitive.booleanOrNull)
    assertEquals("rate_limited", t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", start.s("s")); put("word", word) }.reason())
    t.server.now += 3_000
    assertEquals("bad_request", t.m.seals.call(ChatWire.SEAL_ENTER) { put("cid", t.cidM); put("s", "x"); put("word", word) }.reason())
  }

  @Test
  fun `nel file dei sigilli e nelle buste non c'e mai la parola, e senza l'interruttore le buste restano sconosciute`() = runBlocking {
    val t = Two(alessioDevices = 1)
    t.rite()
    val raw = File(t.alessio.first.dir, PeopleChatSeals.FILE_NAME).readBytes()
    val plain = t.alessio.first.vault.open(PersonKeyRole.WORK, raw, "pampa/v1/persona|sigilli".toByteArray()).decodeToString()
    assertFalse(plain.lowercase().contains("nuvola"))
    assertFalse(raw.decodeToString(throwOnInvalidSequence = false).contains(t.cidA))
    for (box in listOf(t.alessio.mailbox, t.marco.mailbox)) {
      for (e in t.server.mailboxes[box]!!.envelopes) assertFalse(e.data.lowercase().contains("nuvola"))
    }
    // Uno Store senza il rito (l'interruttore spento): la proposta resta una voce sconosciuta, come prima.
    val bruno = BenchPerson(t.server, "Bruno", deviceCount = 1)
    befriend(t.alessio, bruno)
    val cidB = t.a.cidOf(bruno)
    t.a.seals.call(ChatWire.SEAL_BEGIN) { put("cid", cidB); put("word", word) }
    val got = bruno.client.pickup()
    assertTrue(got.toString(), got.single() is PeopleEvent.Unknown)
    assertEquals(ChatTypes.SIGILLO_PROPOSTA, (got.single() as PeopleEvent.Unknown).type)
  }
}
