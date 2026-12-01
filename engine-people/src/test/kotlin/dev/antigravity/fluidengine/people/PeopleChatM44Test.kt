package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.Cdxb
import dev.antigravity.fluidengine.people.crypto.CdxbRecipient
import dev.antigravity.fluidengine.people.crypto.ChatTooLarge
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.GroupSigned
import dev.antigravity.fluidengine.people.crypto.Pmx1
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F10.16 · M-44 · I tipi dentro le buste e la firma dei gruppi, sul banco delle persone (progetto della Chat § 2.2–§ 2.4
 * e «È finita quando» della scheda M-44): l'involucro firmato, le chiavi dei membri verificate dalla radice, chi manda lo
 * stato riconosciuto per casella e radice, la rifirma in coda, gli sconosciuti, `minStore` che non consuma, il filtro
 * per mittente e filo, il peso con la copia, `copia` e `letta-mia` fra i miei dispositivi.
 */
class PeopleChatM44Test {
  private val at = 1_764_000_000_000L
  private fun msg(text: String) = ChatTypes.messaggio(ChatTypes.newMid(), at, text)
  private fun texts(events: List<PeopleEvent>) = events.filterIsInstance<PeopleEvent.Message>().map { it.payload["text"]!!.jsonPrimitive.content }

  /** Il server (o un mittente qualsiasi) mette una busta nella casella di [to], col mittente [from]. */
  private fun inject(server: FakePeopleServer, to: BenchPerson, from: String, data: ByteArray, minStore: String = OutEnvelope.MIN_STORE) {
    val box = server.mailboxes[to.mailbox]!!
    box.envelopes += FakePeopleServer.Envelope(box.next++, "envelope", from, PampaBase64.encode(data), data.size, null, minStore, "normal", server.now)
  }

  private fun befriend(a: BenchPerson, b: BenchPerson) = runBlocking {
    a.client.request(a.client.lookup(b.code), "Ciao ${b.name}!")
    b.client.accept(b.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    a.client.pickup()
    b.client.pickup()
    a.client.pickup()
  }

  /** Un gruppo di [admin] con [members], col primo stato già ritirato da tutti. */
  private fun group(admin: BenchPerson, vararg members: BenchPerson): String = runBlocking {
    val g = admin.client.createGroup("Gita")
    val qr = admin.client.groupInvite(g.id)
    for (m in members) m.client.joinGroup(qr)
    admin.client.approve(g.id, admin.client.pickup().filterIsInstance<PeopleEvent.Join>())
    for (m in members) assertTrue(m.client.pickup().any { it is PeopleEvent.GroupUpdated })
    g.id
  }

  private fun view(p: BenchPerson, groupId: String) = p.client.state.groups.getValue(groupId)
  private fun memberAt(p: BenchPerson, groupId: String, who: BenchPerson) = view(p, groupId).members.values.single { it.mailbox == who.mailbox }

  /** Una PMX1 del gruppo da [from] a [to], con dentro [plain] (firmato o no), chiusa con l'epoca del gruppo [epoch]. */
  private fun groupPmx1(groupId: String, from: BenchPerson, to: BenchPerson, plain: JsonObject, epoch: Int? = null): ByteArray {
    val g = view(to, groupId)
    val e = epoch ?: g.epoch
    return Pmx1.seal(g.keys.getValue(e), e, from.mailbox, to.mailbox, groupId, plain.toString().toByteArray())
  }

  /** Una CDXB di [from] per [to], col contenuto che si vuole: un amministratore ostile, o chi finge di esserlo. */
  private fun cdxb(from: BenchPerson, to: BenchPerson, payload: JsonObject): ByteArray {
    val me = from.client.identity()
    return Cdxb.seal(me.work, me.mailbox, me.card, CdxbRecipient.of(to.client.identity().card), payload)
  }

  // --- L'involucro firmato ----------------------------------------------------------------------------------------------

  @Test
  fun `un messaggio di gruppo e firmato, arriva a tutti con lo stesso mid e porta l'autore verificato, il filo e la busta`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    // Ogni membro dello stato porta la firma della sua radice sulle sue chiavi di lavoro.
    assertTrue(view(anna, g).members.values.all { it.sig != null })
    val content = msg("partenza alle 7")
    val mid = prof.client.groupMessage(g, content)
    assertEquals(ChatTypes.midOf(content), mid)
    // Nella busta c'è l'involucro firmato, non il contenuto nudo.
    val env = server.mailboxes[anna.mailbox]!!.envelopes.last { it.from == prof.mailbox }
    val plain = Pmx1.open(view(anna, g).keys, prof.mailbox, anna.mailbox, g, PampaBase64.decode(env.data))!!
    val wrapper = Json.parseToJsonElement(plain.decodeToString()).jsonObject
    assertEquals(listOf("d", "w", "e", "s"), wrapper.keys.toList())
    assertEquals(prof.mailbox, wrapper["w"]!!.jsonPrimitive.content)
    for (p in listOf(anna, bruno)) {
      val m = p.client.pickup().filterIsInstance<PeopleEvent.Message>().single()
      assertEquals("il mid è dentro il contenuto, uguale per tutti", mid, m.payload["id"]!!.jsonPrimitive.content)
      assertEquals(content, m.payload)
      assertEquals(prof.mailbox, m.from)
      assertEquals(g, m.thread)
      assertEquals(g, m.group)
      assertEquals("${prof.mailbox}|$g|${m.messageId}", m.envelope)
    }
  }

  @Test
  fun `senza involucro, con la firma sbagliata o con w diverso dalla casella non nasce un messaggio, e al terzo scarto arriva integrity`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    val brunoWork = bruno.client.identity().work
    // 1. Il contenuto nudo, come prima: non c'è un modo vecchio senza firma.
    inject(server, anna, prof.mailbox, groupPmx1(g, prof, anna, msg("senza firma")))
    // 2. Firmato da Prof, ma con l'ultimo byte della firma cambiato.
    val good = GroupSigned.seal(g, prof.mailbox, prof.client.identity().work, msg("firma rotta").toString(), carryKeys = false)
    val broken = PampaBase64.decode(good["s"]!!.jsonPrimitive.content).also { it[63] = (it[63].toInt() xor 1).toByte() }
    inject(server, anna, prof.mailbox, groupPmx1(g, prof, anna, JsonObject(good + ("s" to JsonPrimitive(PampaBase64.encode(broken))))))
    // 3. Bruno ha la chiave del gruppo: chiude una busta «da Prof» col suo involucro firmato da lui (w = Bruno).
    inject(server, anna, prof.mailbox, groupPmx1(g, prof, anna, GroupSigned.seal(g, bruno.mailbox, brunoWork, msg("sono Prof").toString(), carryKeys = false)))
    // 4. E una con w = Prof, firmata con la chiave di Bruno.
    inject(server, anna, prof.mailbox, groupPmx1(g, prof, anna, GroupSigned.seal(g, prof.mailbox, brunoWork, msg("sono ancora Prof").toString(), carryKeys = false)))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.Message })
    assertEquals(4, events.count { it is PeopleEvent.Detected })
    assertEquals("una voce integrity, una sola al giorno", listOf(g), events.filterIsInstance<PeopleEvent.GroupIntegrity>().map { it.group })
    // Il messaggio vero di Prof passa ancora: le buste false non l'hanno fatto sparire.
    prof.client.groupMessage(g, msg("questo è mio"))
    assertEquals(listOf("questo è mio"), texts(anna.client.pickup()))
  }

  @Test
  fun `una busta firmata con un'epoca di lavoro piu nuova e k valido passa e aggiorna le chiavi del membro`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    val oldSign = memberAt(anna, g, bruno).sign
    bruno.client.rotateWork()
    assertEquals(2, bruno.client.identity().work.epoch)
    bruno.client.groupMessage(g, msg("chiavi nuove"))
    assertEquals(listOf("chiavi nuove"), texts(anna.client.pickup()))
    val b = memberAt(anna, g, bruno)
    assertEquals(2, b.workEpoch)
    assertEquals(PampaBase64.encode(bruno.client.identity().work.sign.publicKey), b.sign)
    assertEquals("la chiave di prima resta per i messaggi arrivati tardi", oldSign, b.older[1])
  }

  @Test
  fun `con un'epoca di lavoro piu nuova e senza k la busta aspetta, e passa quando arrivano le chiavi`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    bruno.client.rotateWork()
    val noKeys = GroupSigned.seal(g, bruno.mailbox, bruno.client.identity().work, msg("senza k").toString(), carryKeys = false)
    inject(server, anna, bruno.mailbox, groupPmx1(g, bruno, anna, noKeys))
    assertTrue(anna.client.pickup().none { it is PeopleEvent.Message || it is PeopleEvent.Detected })
    assertEquals(1, anna.client.state.waitingMessages.size)
    bruno.client.groupMessage(g, msg("con k"))
    assertEquals(setOf("senza k", "con k"), texts(anna.client.pickup()).toSet())
    assertTrue(anna.client.state.waitingMessages.isEmpty())
  }

  @Test
  fun `una firma con l'epoca di lavoro vecchia passa se chiusa con un'epoca del gruppo precedente, e si scarta con quella di adesso`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = group(prof, anna, bruno, carla)
    // Il gruppo passa all'epoca 2; poi Bruno rinnova le chiavi e Anna le impara nell'epoca 2.
    prof.client.removeFromGroup(g, listOf(carla.code))
    anna.client.pickup()
    bruno.client.pickup()
    assertEquals(2, view(anna, g).epoch)
    val oldWork: WorkKeys = bruno.client.identity().work
    bruno.client.rotateWork()
    bruno.client.groupMessage(g, msg("rinnovato"))
    assertEquals(listOf("rinnovato"), texts(anna.client.pickup()))
    assertEquals(2, memberAt(anna, g, bruno).keysAt)
    // Partito prima del rinnovo, chiuso con l'epoca 1 del gruppo, arrivato tardi: passa.
    val late = GroupSigned.seal(g, bruno.mailbox, oldWork, msg("partito prima").toString(), carryKeys = false)
    inject(server, anna, bruno.mailbox, groupPmx1(g, bruno, anna, late, epoch = 1))
    assertEquals(listOf("partito prima"), texts(anna.client.pickup()))
    // La stessa firma vecchia chiusa con l'epoca di adesso: si scarta (il telefono rubato non scrive più).
    val now = GroupSigned.seal(g, bruno.mailbox, oldWork, msg("dal telefono rubato").toString(), carryKeys = false)
    inject(server, anna, bruno.mailbox, groupPmx1(g, bruno, anna, now, epoch = 2))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.Message })
    assertTrue(events.any { it is PeopleEvent.Detected })
  }

  @Test
  fun `un messaggio ancora in coda quando la mia epoca di lavoro cambia parte rifirmato, con lo stesso mid, e passa`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    server.offline = true
    val mid = bruno.client.groupMessage(g, msg("in coda"))
    server.offline = false
    assertEquals(2, bruno.client.state.outbox.count { it.group })
    bruno.client.rotateWork()
    assertTrue(bruno.client.state.outbox.isEmpty())
    val env = server.mailboxes[anna.mailbox]!!.envelopes.last { it.from == bruno.mailbox }
    val wrapper = Json.parseToJsonElement(Pmx1.open(view(anna, g).keys, bruno.mailbox, anna.mailbox, g, PampaBase64.decode(env.data))!!.decodeToString()).jsonObject
    assertEquals(2, wrapper["e"]!!.jsonPrimitive.content.toInt())
    assertNotNull("rifirmato con k", wrapper["k"])
    val m = anna.client.pickup().filterIsInstance<PeopleEvent.Message>().single()
    assertEquals("stesso d, stesso mid", mid, m.payload["id"]!!.jsonPrimitive.content)
    assertEquals(2, memberAt(anna, g, bruno).workEpoch)
  }

  // --- Le chiavi dei membri nello stato del gruppo ----------------------------------------------------------------------

  @Test
  fun `uno stato con la chiave di un membro sostituita si scarta, e nessun messaggio di Anna falso passa`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    // Prof, d'accordo col server, scrive che la chiave per firmare di Anna è la sua.
    val profSign = PampaBase64.encode(prof.client.identity().work.sign.publicKey)
    val forged = view(prof, g).let { v -> v.copy(members = v.members.mapValues { (_, m) -> if (m.mailbox == anna.mailbox) m.copy(sign = profSign) else m }) }
    inject(server, bruno, prof.mailbox, cdxb(prof, bruno, PeopleState.groupStateJson(forged)))
    val events = bruno.client.pickup()
    assertTrue(events.none { it is PeopleEvent.GroupUpdated })
    assertTrue(events.any { it is PeopleEvent.Detected && it.what.startsWith("stato del gruppo scartato") })
    assertEquals(memberAt(anna, g, anna).sign, memberAt(bruno, g, anna).sign)
    // E un messaggio «di Anna» firmato da Prof non passa.
    val fake = GroupSigned.seal(g, anna.mailbox, prof.client.identity().work, msg("sono Anna").toString(), carryKeys = false)
    inject(server, bruno, anna.mailbox, groupPmx1(g, anna, bruno, fake))
    assertTrue(bruno.client.pickup().none { it is PeopleEvent.Message })
  }

  @Test
  fun `uno stato gruppo senza sig si scarta intero, senza cadere`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    val noSig = view(prof, g).let { v -> v.copy(name = "Gita senza firme", members = v.members.mapValues { (_, m) -> m.copy(sig = null) }) }
    inject(server, anna, prof.mailbox, cdxb(prof, anna, PeopleState.groupStateJson(noSig)))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.GroupUpdated })
    assertTrue(events.any { it is PeopleEvent.Detected && it.what.contains("senza la firma della radice") })
    assertEquals("Gita", view(anna, g).name)
    // Un gruppo nuovo, mai visto, con un membro senza sig: niente gruppo, nessuna eccezione.
    val other = noSig.copy(id = PampaBase64.encode(ByteArray(16) { 7 }))
    inject(server, anna, prof.mailbox, cdxb(prof, anna, PeopleState.groupStateJson(other)))
    assertTrue(anna.client.pickup().any { it is PeopleEvent.Detected })
    assertNull(anna.client.state.groups[other.id])
  }

  @Test
  fun `un membro con la casella di un altro si scarta, e con lui lo stato intero`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    val v = view(prof, g)
    val forged = v.copy(members = v.members.mapValues { (_, m) -> if (m.mailbox == bruno.mailbox) m.copy(mailbox = anna.mailbox) else m })
    inject(server, anna, prof.mailbox, cdxb(prof, anna, PeopleState.groupStateJson(forged)))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.GroupUpdated })
    assertTrue(events.any { it is PeopleEvent.Detected })
  }

  @Test
  fun `uno stato con la mia chiave vecchia, firmata dalla mia radice, si applica`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    bruno.client.rotateWork()
    // Prof non sa ancora del rinnovo: lo stato porta per Bruno l'epoca 1.
    prof.client.approve(g, emptyList())
    val events = bruno.client.pickup()
    assertTrue(events.none { it is PeopleEvent.Detected })
    assertEquals(1, events.filterIsInstance<PeopleEvent.GroupUpdated>().size)
  }

  @Test
  fun `chiavi piu vecchie di un membro, firmate dalla sua radice - restano le piu nuove e il resto dello stato si applica`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    // Lo stato di Prof prima del rinnovo di Bruno: per lui porta l'epoca 1, firmata dalla sua radice.
    val stale = view(prof, g)
    bruno.client.rotateWork()
    bruno.client.groupMessage(g, msg("chiavi nuove"))
    anna.client.pickup()
    assertEquals(2, memberAt(anna, g, bruno).workEpoch)
    inject(server, anna, prof.mailbox, cdxb(prof, anna, PeopleState.groupStateJson(stale.copy(name = "Gita a Siena"))))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.Detected })
    assertTrue(events.any { it is PeopleEvent.GroupUpdated })
    assertEquals("il resto dello stato si applica", "Gita a Siena", view(anna, g).name)
    assertEquals("restano le chiavi più nuove", 2, memberAt(anna, g, bruno).workEpoch)
  }

  @Test
  fun `uno stato o un fuori da una casella o una radice diverse da quelle dell'amministratore si scarta, anche a codice uguale`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = group(prof, anna, bruno)
    // Il telefono di Anna crede che l'amministratore abbia il codice di Bruno, ma la casella e la radice di Prof: è il
    // caso di un codice uguale (40 bit si possono cercare) con un'altra radice. Prima bastava il codice.
    val st = anna.client.state
    val v = st.groups.getValue(g)
    val profEntry = v.members.values.single { it.mailbox == prof.mailbox }
    st.groups[g] = v.copy(admin = bruno.code, members = v.members - profEntry.code + (bruno.code to profEntry.copy(code = bruno.code)))
    anna.first.stateStore.save(st)
    val bv = view(bruno, g)
    inject(server, anna, bruno.mailbox, cdxb(bruno, anna, PeopleState.groupStateJson(bv.copy(name = "Gita di Bruno", epoch = bv.epoch + 1))))
    inject(server, anna, bruno.mailbox, cdxb(bruno, anna, buildJsonObject { put("t", "fuori"); put("group", g) }))
    val events = anna.client.pickup()
    assertTrue(events.none { it is PeopleEvent.GroupUpdated || it is PeopleEvent.RemovedFromGroup })
    assertEquals(2, events.count { it is PeopleEvent.Detected })
    assertEquals("Gita", view(anna, g).name)
  }

  // --- Gli sconosciuti, minStore e il filtro delle buste ------------------------------------------------------------

  @Test
  fun `un tipo sconosciuto con q sparisce in silenzio, senza q diventa unknown, e un tipo riservato e sconosciuto`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 1)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    befriend(alessio, marco)
    fun novelty(t: String, quiet: Boolean) = buildJsonObject {
      put("t", t); put("v", 2); put("id", ChatTypes.newMid()); put("at", at)
      if (quiet) put("q", 1)
    }
    alessio.client.sendMessage(marco.code, novelty("novita", quiet = true))
    assertTrue("niente di niente", marco.client.pickup().none { it is PeopleEvent.Message || it is PeopleEvent.Unknown || it is PeopleEvent.Detected })
    alessio.client.sendMessage(marco.code, novelty("novita", quiet = false))
    alessio.client.sendMessage(marco.code, buildJsonObject { put("t", "sigillato"); put("v", 1); put("id", ChatTypes.newMid()); put("at", at); put("s", "x"); put("k", "testo"); put("c", "…") })
    val events = marco.client.pickup()
    val unknown = events.filterIsInstance<PeopleEvent.Unknown>()
    assertEquals(listOf("novita", "sigillato"), unknown.map { it.type })
    assertTrue(unknown.all { it.from == alessio.mailbox && it.thread == marco.client.contact(alessio.code)!!.chatId })
    assertTrue(events.none { it is PeopleEvent.Message })
    // Mai una notifica dello Store per ogni busta.
    val notices = ArrayList<StoreNotice>()
    val notifier = object : AppNotifier {
      override fun notifyApp(packageName: String, what: String) = true
      override fun show(notice: StoreNotice) { notices += notice }
    }
    PeopleDispatcher(marco.client, notifier, clock = { server.now }).dispatch(events)
    assertTrue(notices.isEmpty())
    // Lo stesso in un gruppo: dentro l'involucro firmato.
    val g = group(alessio, marco)
    alessio.client.groupMessage(g, novelty("novita", quiet = false))
    alessio.client.groupMessage(g, novelty("novita", quiet = true))
    val inGroup = marco.client.pickup()
    assertEquals(listOf(g), inGroup.filterIsInstance<PeopleEvent.Unknown>().map { it.group })
  }

  @Test
  fun `una busta con minStore piu alta non si consuma - resta in attesa e si apre dopo l'aggiornamento`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 1)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    befriend(alessio, marco)
    val c = alessio.client.contact(marco.code)!!
    val data = Pmx1.seal(c.chatKeys.getValue(c.chatEpoch), c.chatEpoch, alessio.mailbox, marco.mailbox, c.chatId, msg("per lo Store nuovo").toString().toByteArray())
    alessio.client.peopleApi.send(marco.mailbox, listOf(OutEnvelope(marco.mailbox, PampaBase64.encode(data), token = c.theirToken, minStore = "9.0.0")))
    val first = marco.client.pickup()
    assertEquals("9.0.0", first.filterIsInstance<PeopleEvent.TooNew>().single().minStore)
    assertTrue(first.none { it is PeopleEvent.Message })
    assertEquals(1, marco.client.state.waitingMessages.size)
    assertTrue("con lo Store di prima resta chiusa", marco.client.pickup().none { it is PeopleEvent.Message })
    // Lo Store si aggiorna: lo stesso stato, la versione nuova.
    val d = marco.first
    val updated = PeopleClient(d.persona, d.stateStore, PeopleApi(d.device.http, d.device.auth), PeopleConfig(storeVersion = "9.0.0"), clock = { server.now })
    assertEquals(listOf("per lo Store nuovo"), texts(updated.pickup()))
    assertTrue(updated.state.waitingMessages.isEmpty())
  }

  @Test
  fun `due mittenti con lo stesso id di busta passano tutti e due, e la stessa busta rimandata si scarta`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 1)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    befriend(marco, alessio)
    befriend(carla, alessio)
    val id = ByteArray(16) { 0x2a }
    fun from(p: BenchPerson, text: String): ByteArray {
      val c = p.client.contact(alessio.code)!!
      return Pmx1.sealWith(c.chatKeys.getValue(c.chatEpoch), c.chatEpoch, p.mailbox, alessio.mailbox, c.chatId, msg(text).toString().toByteArray(), id, ByteArray(12) { 1 })
    }
    val fromMarco = from(marco, "da Marco")
    inject(server, alessio, marco.mailbox, fromMarco)
    inject(server, alessio, carla.mailbox, from(carla, "da Carla"))
    assertEquals(setOf("da Marco", "da Carla"), texts(alessio.client.pickup()).toSet())
    inject(server, alessio, marco.mailbox, fromMarco)
    assertTrue(alessio.client.pickup().none { it is PeopleEvent.Message })
  }

  // --- Il peso, la copia e letta-mia ---------------------------------------------------------------------------------

  @Test
  fun `oltre 60 KB in una busta dello stesso invio, copia compresa, non parte niente`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 2)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    befriend(alessio, marco)
    val before = alessio.client.state.outbox.size
    val lastActivity = alessio.client.contact(marco.code)!!.lastActivity
    // La PMX1 sta sotto il tetto di poco; la copia, che porta anche la mia scheda, lo passa.
    val base = msg("grande")
    val room = ChatTypes.ENVELOPE_MAX_BYTES - (Pmx1.HEAD + 16) - base.toString().length - 20
    val big = JsonObject(base + ("pad" to JsonPrimitive("x".repeat(room))))
    assertTrue(Pmx1.HEAD + 16 + big.toString().length <= ChatTypes.ENVELOPE_MAX_BYTES)
    try {
      alessio.client.sendMessage(marco.code, big, copyToMyDevices = true)
      fail("la copia è oltre il tetto")
    } catch (e: ChatTooLarge) {
      assertTrue(e.bytes > ChatTypes.ENVELOPE_MAX_BYTES)
    }
    assertEquals(before, alessio.client.state.outbox.size)
    assertEquals(lastActivity, alessio.client.contact(marco.code)!!.lastActivity)
    // Senza la copia passa; un contenuto oltre il tetto da solo no.
    alessio.client.sendMessage(marco.code, big)
    assertEquals(1, marco.client.pickup().filterIsInstance<PeopleEvent.Message>().size)
    try {
      alessio.client.sendMessage(marco.code, JsonObject(base + ("pad" to JsonPrimitive("x".repeat(ChatTypes.ENVELOPE_MAX_BYTES)))))
      fail("oltre il tetto")
    } catch (_: ChatTooLarge) {
    }
  }

  @Test
  fun `la copia e letta-mia arrivano agli altri miei dispositivi con to, e chi le ha mandate le salta`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 2)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    befriend(alessio, marco)
    val tablet = alessio.device(1).client
    tablet.pickup()
    val content = msg("dal telefono")
    alessio.client.sendMessage(marco.code, content, copyToMyDevices = true)
    val copy = tablet.pickup().filterIsInstance<PeopleEvent.MyCopy>().single()
    assertEquals("la casella dell'altro, mai il filo", marco.mailbox, copy.to)
    assertEquals(content, copy.payload)
    assertNull(copy.group)
    assertTrue(alessio.client.pickup().none { it is PeopleEvent.MyCopy })
    assertEquals(listOf("dal telefono"), texts(marco.client.pickup()))
    // Nei gruppi la copia porta l'involucro firmato, e il tablet ci trova il contenuto vero.
    val g = group(alessio, marco)
    tablet.pickup()
    val inGroup = msg("al gruppo")
    alessio.client.groupMessage(g, inGroup, copyToMyDevices = true)
    val gc = tablet.pickup().filterIsInstance<PeopleEvent.MyCopy>().single()
    assertEquals(g, gc.to)
    assertEquals(g, gc.group)
    assertEquals(inGroup, gc.payload)
    // letta-mia, da un altro mio dispositivo.
    val me = alessio.client.identity()
    val read = ChatTypes.lettaMia(ChatTypes.newMid(), at, marco.mailbox, listOf(ChatTypes.ReadRef(marco.mailbox, ChatTypes.newMid()), ChatTypes.ReadRef(ChatTypes.ME, ChatTypes.midOf(content)!!)))
    val sealed = Cdxb.seal(me.work, me.mailbox, me.card, CdxbRecipient(me.mailbox, me.card.work.enc, me.card.work.epoch), JsonObject(read + ("origin" to JsonPrimitive("un-altro"))))
    inject(server, alessio, me.mailbox, sealed)
    val mine = tablet.pickup().filterIsInstance<PeopleEvent.MyRead>().single()
    assertEquals(marco.mailbox, mine.to)
    assertEquals(listOf(marco.mailbox, ChatTypes.ME), mine.refs.map { it.a })
  }

  @Test
  fun `nelle buste di questo invio non c'e mai un pid, un cid o il filo`() = runBlocking {
    val server = FakePeopleServer()
    val alessio = BenchPerson(server, "Alessio", deviceCount = 2)
    val marco = BenchPerson(server, "Marco", deviceCount = 1)
    befriend(alessio, marco)
    val chatId = alessio.client.contact(marco.code)!!.chatId
    val content = ChatTypes.messaggio(ChatTypes.newMid(), at, "ciao", re = ChatTypes.Ref(ChatTypes.newMid(), marco.mailbox))
    alessio.client.sendMessage(marco.code, content, copyToMyDevices = true)
    val copy = alessio.device(1).client.pickup().filterIsInstance<PeopleEvent.MyCopy>().single()
    val keys = HashSet<String>()
    fun walk(o: JsonObject) { o.forEach { (k, v) -> keys += k; if (v is JsonObject) walk(v) } }
    walk(copy.payload)
    assertFalse(keys.any { it in setOf("pid", "cid", "persona", "chatId", "thread") })
    assertFalse(copy.payload.toString().contains(chatId))
  }
}
