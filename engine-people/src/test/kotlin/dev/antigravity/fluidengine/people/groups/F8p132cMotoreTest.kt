package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatDeliveryListener
import dev.antigravity.fluidengine.people.ChatDeliveryOutcome
import dev.antigravity.fluidengine.people.ChatOutboxGuard
import dev.antigravity.fluidengine.people.GroupNote
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.client.OutEnvelope
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.crypto.Pmx1
import dev.antigravity.fluidengine.people.testing.FakeGroupQueues
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132c · I bloccanti della seconda verifica (Sol `sol-2.md`, Neon `neon-2.md`) sul motore dei gruppi e sulla coda del
 * cliente, coi telefoni del banco e il server finto con la fila: le PMX1 dei gruppi trattenute anche prima del motore
 * (C1), lo `st` di un compagno che ferma subito gli invii sulla base da confermare (C2), le buste richiuse quando la base
 * della via (B) si butta (C3), i tratti apribili controllati tutti (C4), lo `sposta` su una candidata col numero basso
 * (C6) e quello in volo ritrovato senza aspettare un giorno (C7); più tre prove brevi sulle appartenenze nuove (N1).
 */
class F8p132cMotoreTest {
  private val minute = 61_000L
  private val day = 86_400_000L
  private val at = 1_764_000_000_000L

  private suspend fun sync(vararg people: BenchPerson) {
    for (p in people) {
      p.first.client.pickup()
      p.groups.sync()
    }
  }

  private suspend fun rounds(people: List<BenchPerson>) = repeat(3) { sync(*people.toTypedArray()) }

  /** Rileggono la fila adesso (la lettura di ogni giorno), poi il giro. */
  private suspend fun look(g: String, vararg people: BenchPerson) {
    for (p in people) p.groups.read(g)
    sync(*people)
  }

  /** I messaggi che [p] apre ritirando e facendo girare i gruppi. */
  private suspend fun opened(p: BenchPerson): List<PeopleEvent.Message> {
    val out = ArrayList<PeopleEvent.Message>()
    repeat(3) {
      out += p.client.pickup().filterIsInstance<PeopleEvent.Message>()
      p.groups.sync()
    }
    return out
  }

  private fun integrity(p: BenchPerson, g: String, after: Long = 0) = p.groups.facts(g, after).filter { it.event == ChatWire.GroupEvent.INTEGRITY }

  /** Lo stesso stato per tutti quelli dentro (l'oracolo del § 8). */
  private fun same(g: String, inside: List<BenchPerson>): GroupView {
    val ref = inside.first().groups.view(g)!!
    val key = inside.first().groups.keyAt(g, ref.epoch)
    assertNotNull(key)
    for (p in inside) {
      val v = p.groups.view(g)!!
      assertEquals("stessa fila per ${p.name}", ref.f, v.f)
      assertEquals("stesso elenco per ${p.name}", ref.members.map { it.mailbox }, v.members.map { it.mailbox })
      assertEquals("stesso atto per ${p.name}", ref.r, v.r)
      assertEquals("stessa epoca per ${p.name}", ref.epoch, v.epoch)
      assertArrayEquals("la stessa chiave per ${p.name}", key, p.groups.keyAt(g, ref.epoch))
    }
    return ref
  }

  private class Team(val server: FakePeopleServer, val prof: BenchPerson, val anna: BenchPerson, val bruno: BenchPerson, val carla: BenchPerson, val g: String) {
    val all get() = listOf(prof, anna, bruno, carla)
    val f: String get() = prof.groups.view(g)!!.f!!
  }

  /** Prof crea (amministratore e protetto), Anna, Bruno e Carla entrano col QR; Anna diventa amministratrice. */
  private fun team(): Team = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, bruno, carla)
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.appoint(g, anna.mailbox)))
    sync(anna, bruno, carla, prof)
    for (p in listOf(prof, anna, bruno, carla)) GroupMara.noWait(p.groups)
    Team(server, prof, anna, bruno, carla, g)
  }

  /** `f'_i` dalla base [v] (punto 17), come lo calcolano i telefoni e il server. */
  private fun candidate(p: BenchPerson, g: String, v: GroupView, i: Int): String =
    GroupQueueIds.moved(GroupQueueIds.moveSecret(p.groups.keyAt(g, v.epoch)!!, g, v.f!!, v.r, i), v.admins, v.pr)

  /** [a] e [b] si conoscono anche a due (la richiesta e il sì). */
  private suspend fun befriend(a: BenchPerson, b: BenchPerson) {
    a.client.request(a.client.lookup(b.code), "Ciao")
    b.client.accept(b.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    a.client.pickup()
  }

  /** Le buste di [from] arrivate nella casella di [to] e non ancora prese. */
  private fun envelopes(x: Team, from: BenchPerson, to: BenchPerson): Int =
    x.server.mailboxes[to.mailbox]?.envelopes?.count { it.from == from.mailbox } ?: 0

  /**
   * Il telefono [away] è spento; Prof cambia la chiave (A1) e poi scrive la base, un'altra rotazione buona. Gli altri
   * (tranne [away]) leggono tutto. Il server butta i pacchetti di A1. Ridà A1.
   */
  private suspend fun absence(x: Team, away: List<BenchPerson>): Long {
    val g = x.g
    val awake = x.all - away.toSet()
    x.server.now += minute
    x.prof.groups.rotate(g)
    rounds(awake)
    val a1 = x.prof.groups.view(g)!!.r
    x.server.now += minute
    x.prof.groups.rotate(g)
    rounds(awake)
    x.server.queues.dropPackets(x.f, a1)
    return a1
  }

  // --- C1 · Sol B1 · Le PMX1 dei gruppi trattenute anche prima del motore ---------------------------------------------

  @Test
  fun `coda riaperta prima del motore - il flush del cliente tiene le PMX1 del gruppo e manda il resto`() = runBlocking {
    val x = team()
    val g = x.g
    befriend(x.bruno, x.prof)
    // Anna toglie Carla (scritto nella fila); Bruno non l'ha ancora letto.
    x.server.now += minute
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, x.anna.groups.remove(g, x.carla.mailbox)))
    // Senza rete Bruno scrive al gruppo e a Prof: tutto resta nella coda, sul disco.
    x.server.offline = true
    val mid = ChatTypes.newMid()
    x.bruno.client.groupMessage(g, ChatTypes.messaggio(mid, at, "per chi c'è"), flush = false)
    // Lo svuotamento subito cade senza rete: la busta resta in coda, salvata.
    runCatching { x.bruno.client.sendMessage(x.prof.code, ChatTypes.messaggio(ChatTypes.newMid(), at, "a due")) }
    x.server.offline = false
    assertEquals(4, x.bruno.client.state.outbox.size)
    val toCarla = envelopes(x, x.bruno, x.carla)
    val toAnna = envelopes(x, x.bruno, x.anna)

    // Il processo riparte: un cliente nuovo sulla stessa coda, e il motore dei gruppi non c'è ancora (il lavoro in
    // sottofondo senza `PeopleGroups`, che svuota col cliente).
    val d = x.bruno.first
    val fresh = PeopleClient(d.persona, PeopleStateStore(File(d.dir, "persone.bin"), d.vault), PeopleApi(d.device.http, d.device.auth), clock = { x.server.now })
    fresh.flush()
    val left = fresh.state.outbox
    assertEquals("le tre PMX1 del gruppo restano in coda", 3, left.count { it.group && it.label == "gruppo $g" })
    assertTrue("la busta a due è partita", left.none { !it.group })
    assertEquals("a Carla non è arrivato niente", toCarla, envelopes(x, x.bruno, x.carla))
    assertEquals("e nemmeno ad Anna", toAnna, envelopes(x, x.bruno, x.anna))

    // Arriva il motore: rilegge la fila, vede Carla tolta e manda solo a chi c'è.
    val groups = PeopleGroups(fresh, GroupArchive(File(d.dir, "gruppi.bin"), d.vault), clock = { x.server.now })
    groups.flushForWork()
    assertTrue("Anna la apre", opened(x.anna).any { ChatTypes.midOf(it.payload) == mid })
    assertFalse("Carla, tolta, no", opened(x.carla).any { ChatTypes.midOf(it.payload) == mid })
    assertTrue(fresh.state.outbox.none { it.group && it.label == "gruppo $g" })
  }

  // --- C2 · Sol B2 · Lo `st` di un compagno ferma subito gli invii sulla base da confermare -----------------------------

  @Test
  fun `via B - lo st di un compagno con una busta gia in coda - lo svuotamento prima del giro non la manda`() = runBlocking {
    val x = team()
    val g = x.g
    absence(x, listOf(x.bruno))
    look(g, x.bruno)
    x.server.now += day + minute
    look(g, x.bruno)
    val v = x.bruno.groups.view(g)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertFalse(v.writingPaused)
    val mid = ChatTypes.newMid()
    x.bruno.client.groupMessage(g, ChatTypes.messaggio(mid, at, "sulla base da confermare"), flush = false)
    val toAnna = envelopes(x, x.bruno, x.anna)
    // Un messaggio di Anna (compagna dell'ultimo stato controllato) porta uno `st` con un atto che Bruno non conta; prima
    // del giro del motore parte il lavoro in sottofondo.
    x.bruno.groups.noteSt(g, x.anna.mailbox, GroupContent.st(v.r + 1, PampaCrypto.random(32)))
    x.bruno.groups.flushForWork()
    assertTrue("la busta resta in coda", x.bruno.client.state.outbox.any { it.group && it.label == "gruppo $g" })
    assertEquals("ad Anna non è arrivato niente", toAnna, envelopes(x, x.bruno, x.anna))
    assertTrue("la scrittura è ferma da subito", x.bruno.groups.view(g)!!.writingPaused)
  }

  // --- C3 · Sol B3, Neon R3 · Le buste in coda richiuse quando la base della via (B) si butta ---------------------------

  @Test
  fun `base della via B buttata con un'epoca sua - le PMX1 in coda si richiudono con la chiave vera`() = resealed(sameEpoch = false)

  @Test
  fun `base della via B buttata con la stessa epoca e un'altra chiave - le PMX1 in coda si richiudono con quella vera`() = resealed(sameEpoch = true)

  /** C3: una busta chiusa sulla base falsa (con un'epoca sua, o con lo stesso numero e un'altra chiave) e la base buttata. */
  private fun resealed(sameEpoch: Boolean) = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = benchGroup(prof, bruno)
    val c = bruno.client
    val truth = c.state.groups.getValue(g)
    val e = truth.epoch
    val real = truth.keys.getValue(e)
    val fake = PampaCrypto.random(32)
    val fe = if (sameEpoch) e else e + 1
    // La base falsa della via (B), adottata: i messaggi in coda si chiudono con la sua chiave.
    c.putGroupView(truth.copy(epoch = fe, keys = truth.keys + (fe to fake)))
    val mid = ChatTypes.newMid()
    c.groupMessage(g, ChatTypes.messaggio(mid, at, "sulla base falsa"), flush = false)
    // La conferma completa la butta: la proiezione torna alla catena controllata.
    c.putGroupView(truth, replaceKeys = true)
    val item = c.state.outbox.single { it.group && it.label == "gruppo $g" }
    val bytes = PampaBase64.decode(item.envelope.data)
    assertEquals(e, Pmx1.epochOf(bytes))
    assertNotNull("si apre con la chiave vera", Pmx1.open(mapOf(e to real), bruno.mailbox, prof.mailbox, g, bytes))
    assertNull("non con quella della base buttata", Pmx1.open(mapOf(e to fake), bruno.mailbox, prof.mailbox, g, bytes))
    // E parte: Prof la apre.
    bruno.groups.flushForWork()
    assertTrue(opened(prof).any { ChatTypes.midOf(it.payload) == mid })
  }

  @Test
  fun `base della via B buttata - una busta che non si riapre esce dalla coda e la Chat sa failed con lost`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val g = benchGroup(prof, bruno)
    val c = bruno.client
    val outcomes = ArrayList<ChatDeliveryOutcome>()
    c.chatDeliveries = ChatDeliveryListener { outcomes.addAll(it) }
    c.chatGuard = ChatOutboxGuard { true }
    val truth = c.state.groups.getValue(g)
    val e = truth.epoch
    c.putGroupView(truth.copy(epoch = e + 1, keys = truth.keys + (e + 1 to PampaCrypto.random(32))))
    val mid = ChatTypes.newMid()
    c.commitStaged(c.stageGroupChat(g, ChatTypes.messaggio(mid, at, "rovinata"), mid))
    // La busta in coda non si riapre con nessuna chiave (chiusa con una che il telefono non ha).
    c.holding { st ->
      val i = st.outbox.indexOfFirst { it.mid == mid }
      val item = st.outbox[i]
      val env = item.envelope
      val junk = Pmx1.seal(PampaCrypto.random(32), e + 1, bruno.mailbox, env.to, g, "{}".toByteArray())
      st.outbox[i] = item.copy(envelope = OutEnvelope(env.to, PampaBase64.encode(junk), token = env.token, invite = env.invite, minStore = env.minStore, priority = env.priority))
    }
    c.putGroupView(truth, replaceKeys = true)
    assertTrue("fuori dalla coda", c.state.outbox.none { it.mid == mid })
    c.flush()
    assertEquals(listOf(ChatDeliveryOutcome(mid, prof.mailbox, ChatDeliveryOutcome.State.FAILED, "lost")), outcomes.filter { it.mid == mid })
    assertTrue(opened(prof).none { ChatTypes.midOf(it.payload) == mid })
  }

  // --- C4 · Sol B4, Neon R4 · Tutti i tratti apribili prima della base -------------------------------------------------

  @Test
  fun `via B - un atto falsato in mezzo al tratto apribile e una rotazione sopra di lui - la base non passa`() = runBlocking {
    val x = team()
    val g = x.g
    val awake = x.all - x.bruno
    val before = x.bruno.groups.view(g)!!
    // Bruno è spento. A1: un cambio di chiave di cui il server poi butta i pacchetti (il buco).
    x.server.now += minute
    x.prof.groups.rotate(g)
    rounds(awake)
    val a1 = x.prof.groups.view(g)!!.r
    // 22: un cambio di chiave buono.
    x.server.now += minute
    x.prof.groups.rotate(g)
    rounds(awake)
    val r22 = x.prof.groups.view(g)!!.r
    // 23: un cambio di chiave con lo stato falsato (da solo passa il controllo della base); 24: un cambio di chiave normale
    // agganciato al 23. Tutti e tre si aprono col pacchetto di Bruno.
    x.server.now += minute
    GroupMara.forgeChain(x.prof.groups, g, "Falso")
    assertEquals(listOf(r22 + 1, r22 + 2), x.server.queues.queues.getValue(x.f).acts.map { it.r }.filter { it > r22 })
    x.server.queues.dropPackets(x.f, a1)

    look(g, x.bruno)
    assertEquals("waiting" to "sync", x.bruno.groups.view(g)!!.let { it.managing to it.why })
    // Nessuno risponde per un giorno: la via (B) prende il 24 come base, e il tratto 22, 23, 24 la smentisce.
    x.server.now += day + minute
    look(g, x.bruno)
    val v = x.bruno.groups.view(g)!!
    assertTrue("la base non passa: il gruppo si legge soltanto", v.readOnly)
    assertEquals("Bruno resta al suo ultimo stato controllato", before.r, v.r)
    assertNotEquals("Falso", v.name)
  }

  // --- C6 · Neon R1 · Lo `sposta` su una candidata già aperta con r = 1 ------------------------------------------------

  @Test
  fun `candidata gia aperta con r 1 - l'amministratore protetto scrive lo sposta a r 2 e tutti lo seguono`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    assertTrue(before.r > 1)
    val f1 = candidate(x.prof, g, before, 1)
    // Un'amministratrice ostile apre f'_1 per prima con un atto spazzatura a r = 1 (S16 lo ammette: r da 1 in su).
    val q = FakeGroupQueues.Queue(f1, before.admins, before.pr)
    q.acts += FakeGroupQueues.Act(1, PampaCrypto.random(64), PampaCrypto.random(64), emptyList(), emptyList(), x.server.now)
    q.last = 1
    q.lastActAt = x.server.now
    x.server.queues.queues[f1] = q
    x.server.queues.erase(before.f!!)
    x.server.now += minute

    look(g, x.prof)
    look(g, *x.all.toTypedArray())
    rounds(x.all)

    val after = same(g, x.all)
    assertEquals(f1, after.f)
    assertEquals(listOf(1L, 2L), x.server.queues.queues.getValue(f1).acts.map { it.r })
    for (p in x.all) assertEquals("ok", p.groups.view(g)!!.managing)
  }

  // --- C7 · Sol B6, Neon R2 · Lo `sposta` in volo ritrovato al giro dopo ------------------------------------------------

  @Test
  fun `sposta scritto con la risposta persa e la rete caduta alla rilettura - al riavvio si ritrova subito`() = runBlocking {
    val x = team()
    val g = x.g
    val before = same(g, x.all)
    val f1 = candidate(x.prof, g, before, 1)
    x.server.queues.erase(before.f!!)
    x.server.now += minute
    val t0 = x.server.now
    // La fila nuova nasce su S16, la risposta si perde e la rete cade subito: la rilettura di controllo non passa.
    x.server.queues.hostile.loseWrites = 1
    x.server.queues.hostile.afterLost = { x.server.offline = true }
    runCatching { x.prof.groups.read(g) }
    runCatching { x.prof.groups.run() }
    assertEquals(0, x.server.queues.hostile.loseWrites)
    assertTrue("la fila nuova c'è", f1 in x.server.queues.queues)
    assertNotEquals("ma Prof non l'ha ancora vista", f1, x.prof.groups.view(g)!!.f)

    // Il processo riparte dieci secondi dopo, con la rete tornata: lo `sposta` in volo si ritrova al primo giro.
    x.server.queues.hostile.afterLost = null
    x.server.offline = false
    x.server.now += 10_000
    val d = x.prof.first
    val again = PeopleGroups(d.client, GroupArchive(File(d.dir, "gruppi.bin"), d.vault), clock = { x.server.now })
    GroupMara.noWait(again)
    again.run()
    assertEquals(f1, again.view(g)!!.f)
    // Gli avvisi `fila` arrivano anche a chi non rilegge la fila.
    val others = listOf(x.anna, x.bruno, x.carla)
    rounds(others)
    for (p in others) assertEquals(p.name, f1, p.groups.view(g)!!.f)
    assertEquals(listOf(before.r + 1), x.server.queues.queues.getValue(f1).acts.map { it.r })
    assertTrue("senza aspettare un giorno", x.server.now - t0 < day)
  }

  // --- N1 · Le appartenenze nuove (resetMembership, Sol M3, Sol M1) -------------------------------------------------------

  @Test
  fun `appartenenza nuova dopo forked - il rientro riparte pulito`() = runBlocking {
    val x = team()
    val g = x.g
    // Il server dà a Bruno un altro atto a un numero che ha già contato: due file.
    val v = x.bruno.groups.view(g)!!
    x.server.queues.replace(x.f, v.r, PampaCrypto.random(64))
    x.server.now += minute
    x.bruno.groups.noteSt(g, x.anna.mailbox, GroupContent.st(v.r, PampaCrypto.random(32)))
    x.bruno.groups.sync()
    assertEquals(listOf(ChatWire.GroupIntegrity.FORKED), integrity(x.bruno, g).map { it.what })
    assertEquals("stopped" to "integrity", x.bruno.groups.view(g)!!.let { it.managing to it.why })

    // Prof lo toglie, poi lo fa rientrare col QR: un'appartenenza nuova, senza niente della vecchia.
    x.server.now += minute
    x.prof.groups.remove(g, x.bruno.mailbox)
    look(g, x.bruno)
    assertTrue(x.bruno.groups.view(g)!!.removed)
    val qr = x.prof.groups.qr(g)
    x.bruno.groups.join(qr)
    sync(x.prof)
    x.prof.groups.approve(g, x.prof.groups.requests(g).map { it.m })
    rounds(x.all)
    val w = x.bruno.groups.view(g)!!
    assertFalse(w.removed)
    assertEquals("ok", w.managing)
    assertFalse(w.readOnly)
    assertFalse(w.writingPaused)
    assertEquals(x.prof.groups.view(g)!!.r, same(g, x.all).r)
  }

  @Test
  fun `ingresso-mio tardivo dell'appartenenza da cui sono uscito - non riapre niente`() = runBlocking {
    val x = team()
    val g = x.g
    val m = x.prof.groups.target(g, PeopleGroups.TOGLI, x.bruno.mailbox).getValue("m").jsonPrimitive.content
    x.server.now += minute
    x.bruno.groups.leave(g)
    rounds(x.all)
    assertTrue(x.bruno.groups.view(g)!!.removed)
    assertFalse(g in x.bruno.groups.groups())
    // Il vecchio `ingresso-mio` di quell'appartenenza arriva adesso (ridato sotto un altro numero).
    val root = x.prof.first.persona.identity()!!.card.rootB64
    val p = GroupMessages.ingressoMio(ChatTypes.newMid(), x.server.now, g, m, x.prof.mailbox, root)
    x.bruno.client.holding { st -> st.groupNotes += GroupNote("ingresso-mio-tardivo", 0, x.bruno.mailbox, null, p, x.server.now) }
    x.bruno.groups.sync()
    val v = x.bruno.groups.view(g)!!
    assertFalse("nessun ingresso riaperto", v.joining)
    assertTrue(v.removed)
    assertFalse(g in x.bruno.groups.groups())
  }

  @Test
  fun `ripresa - un pacchetto sbagliato prima di quello buono non la blocca`() = runBlocking {
    val x = team()
    val g = x.g
    val m = x.prof.groups.target(g, PeopleGroups.TOGLI, x.bruno.mailbox).getValue("m").jsonPrimitive.content
    val a1 = absence(x, listOf(x.bruno))
    look(g, x.bruno)
    assertTrue(x.bruno.groups.view(g)!!.syncing)
    // Prima dei pacchetti buoni arriva una risposta con pacchetti sbagliati per ogni posizione dell'atto buttato.
    val wrong = (0..x.all.size).map { GroupMessages.Redo(a1, it, PampaCrypto.random(80)) }
    val p = GroupMessages.pacchettiRipresa(ChatTypes.newMid(), x.server.now, g, x.f, m, wrong, emptyList())
    x.bruno.client.holding { st -> st.groupNotes += GroupNote("pacchetti-sbagliati", 0, x.anna.mailbox, null, p, x.server.now) }
    x.bruno.groups.sync()
    assertTrue("ancora in pausa", x.bruno.groups.view(g)!!.syncing)

    // Poi rispondono gli altri, coi pacchetti buoni: l'impronta del server sceglie quello giusto.
    rounds(listOf(x.prof, x.anna, x.carla))
    sync(x.bruno)
    rounds(x.all)
    val v = x.bruno.groups.view(g)!!
    assertFalse(v.syncing)
    assertEquals("ok", v.managing)
    same(g, x.all)
    assertEquals(emptyList<GroupFact>(), integrity(x.bruno, g))
  }
}
