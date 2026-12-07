package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.people.BenchDevice
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · Passo 4 · [PeopleGroups] su più telefoni e sul server finto con la fila di S16 (casi C del § 8.2, gruppi).
 *
 * **L'oracolo** del § 8 ([oracle]): alla fine tutti quelli dentro hanno lo stesso elenco, lo stesso atto e la stessa
 * chiave; chi è fuori non ha la chiave dell'epoca di adesso ([keys] dice chi ha ricevuto ogni chiave); un messaggio dopo
 * il cambio lo aprono tutti quelli dentro e nessuno di quelli fuori ([opensAfter]).
 */
class PeopleGroupsTest {
  private val at = 1_764_000_000_000L
  private fun msg(text: String) = ChatTypes.messaggio(ChatTypes.newMid(), at, text)
  private fun texts(events: List<PeopleEvent>) = events.filterIsInstance<PeopleEvent.Message>().map { it.payload["text"]!!.jsonPrimitive.content }

  private suspend fun sync(vararg devices: BenchDevice) {
    for (d in devices) {
      d.client.pickup()
      d.groups.sync()
    }
  }

  private suspend fun sync(vararg people: BenchPerson) = sync(*people.map { it.first }.toTypedArray())

  /** Le epoche di cui [d] ha la chiave, da 1 a [upTo]. */
  private fun keys(d: BenchDevice, g: String, upTo: Int): Set<Int> = (1..upTo).filter { d.groups.keyAt(g, it) != null }.toSet()

  private fun names(d: BenchDevice, g: String) = d.groups.view(g)!!.members.map { it.mailbox }

  /** L'oracolo del § 8: lo stesso stato per tutti quelli dentro, e la chiave di adesso a nessuno di quelli fuori. */
  private fun oracle(g: String, inside: List<BenchDevice>, outside: List<BenchDevice> = emptyList()): GroupView {
    val ref = inside.first().groups.view(g)!!
    val key = inside.first().groups.keyAt(g, ref.epoch)
    assertNotNull(key)
    for (d in inside) {
      val v = d.groups.view(g)!!
      assertEquals("stesso elenco", ref.members.map { it.mailbox to it.n }, v.members.map { it.mailbox to it.n })
      assertEquals("stesso atto", ref.r, v.r)
      assertEquals(ref.epoch, v.epoch)
      assertEquals(ref.name, v.name)
      assertEquals(ref.admins, v.admins)
      assertEquals(ref.pr, v.pr)
      assertFalse(v.removed)
      assertArrayEquals("la stessa chiave", key, d.groups.keyAt(g, ref.epoch))
      assertEquals("il gruppo per i messaggi", ref.members.map { it.mailbox }.toSet(), d.client.state.groups.getValue(g).members.values.map { it.mailbox }.toSet())
    }
    for (d in outside) assertNull("chi è fuori non ha la chiave di adesso", d.groups.keyAt(g, ref.epoch))
    return ref
  }

  /** Un messaggio di [from] dopo il cambio: lo apre ognuno di [inside], nessuno di [outside]. */
  private suspend fun opensAfter(g: String, from: BenchPerson, inside: List<BenchPerson>, outside: List<BenchPerson>) {
    val text = "dopo il cambio ${ChatTypes.newMid()}"
    from.client.groupMessage(g, msg(text))
    for (p in inside) assertEquals("${p.name} apre", listOf(text), texts(p.client.pickup()))
    for (p in outside) assertTrue("${p.name} non apre", texts(p.client.pickup()).isEmpty())
  }

  /** Alla prossima scrittura di un atto passa prima [first]: lo stesso istante, ma il server dà il numero a lui. */
  private fun FakePeopleServer.firstWrite(first: suspend () -> Unit) {
    var fired = false
    queues.hostile.beforeWrite = { _, _ ->
      if (!fired) {
        fired = true
        runBlocking { first() }
      }
    }
  }

  private class Gita(val server: FakePeopleServer, val prof: BenchPerson, val anna: BenchPerson, val bruno: BenchPerson, val carla: BenchPerson, val g: String) {
    val all get() = listOf(prof, anna, bruno, carla)
    val f: String get() = prof.groups.view(g)!!.f!!
  }

  /** Prof crea, Anna, Bruno e Carla entrano col QR; Anna diventa amministratrice. Tutti hanno letto tutto. */
  private fun gita(profDevices: Int = 1): Gita = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = profDevices)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, bruno, carla)
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.appoint(g, anna.mailbox)))
    sync(anna, bruno, carla, prof)
    assertEquals(listOf(prof.mailbox, anna.mailbox), anna.groups.view(g)!!.admins)
    Gita(server, prof, anna, bruno, carla, g)
  }

  // --- L'oracolo su più telefoni ---------------------------------------------------------------------------------------

  @Test
  fun `piu telefoni - un'uscita e un ingresso, stesso elenco per tutti, chi ha ogni chiave e chi apre dopo il cambio`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 2)
    val anna = BenchPerson(server, "Anna", deviceCount = 2)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, bruno)
    // Il tablet di Prof legge la fila dall'atto 1; quello di Anna dal suo ingresso, grazie a `ingresso-mio`.
    sync(prof.device(1), anna.device(1))
    val e1 = oracle(g, listOf(prof.first, prof.device(1), anna.first, anna.device(1), bruno.first)).epoch
    opensAfter(g, prof, listOf(anna, bruno), listOf(carla))

    // Bruno esce (tolto da Prof): epoca nuova, che Bruno non riceve.
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.remove(g, bruno.mailbox)))
    sync(prof.device(1), anna.first, anna.device(1), bruno.first)
    val e2 = oracle(g, listOf(prof.first, prof.device(1), anna.first, anna.device(1)), outside = listOf(bruno.first)).epoch
    assertEquals(e1 + 1, e2)
    assertTrue(bruno.groups.view(g)!!.removed)
    // F8.132 · Passo 6 · Per Bruno l'uscita è da confermare per 7 giorni (§ 3.8 punto 9): il gruppo per i messaggi resta.
    assertNotNull(bruno.groups.view(g)!!.removedUntil)
    opensAfter(g, anna, listOf(prof), listOf(bruno, carla))

    // Carla entra col QR: epoca nuova; le chiavi di prima non le servono e non le ha.
    val qr = prof.groups.qr(g)
    carla.groups.join(qr)
    sync(prof)
    prof.groups.approve(g, prof.groups.requests(g).map { it.m })
    sync(carla.first, anna.first, anna.device(1), prof.device(1), bruno.first)
    val e3 = oracle(g, listOf(prof.first, prof.device(1), anna.first, anna.device(1), carla.first), outside = listOf(bruno.first)).epoch
    assertEquals(e2 + 1, e3)
    assertEquals(listOf(prof.mailbox, anna.mailbox, carla.mailbox), names(carla.first, g))

    // Chi ha ricevuto ogni chiave.
    for (d in listOf(prof.first, prof.device(1))) assertEquals((1..e3).toSet(), keys(d, g, e3))
    for (d in listOf(anna.first, anna.device(1))) assertTrue(keys(d, g, e3).containsAll(setOf(e1, e2, e3)))
    assertEquals("Bruno ha le chiavi fino alla sua uscita", setOf(e1), keys(bruno.first, g, e3) - keys(bruno.first, g, e1 - 1))
    assertEquals("Carla ha solo quella del suo ingresso", setOf(e3), keys(carla.first, g, e3))
    opensAfter(g, carla, listOf(prof, anna), listOf(bruno))
  }

  // --- Due gesti insieme (S-V2-B1) -------------------------------------------------------------------------------------

  @Test
  fun `rimozione e rinomina insieme da due amministratori - uno passa, l'altro riceve conflict e si rifa sopra`() = runBlocking {
    val x = gita()
    val g = x.g
    val before = x.prof.groups.view(g)!!
    var renamed: String? = null
    x.server.firstWrite { renamed = x.anna.groups.rename(g, "Gita a Siena") }
    val removed = x.prof.groups.remove(g, x.carla.mailbox)
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, renamed!!))
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, removed))
    assertEquals("due atti, nessuno in più", before.r + 2, x.server.queues.queues.getValue(x.f).last)
    sync(x.anna, x.bruno, x.carla, x.prof)
    val after = oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first), outside = listOf(x.carla.first))
    assertEquals("Gita a Siena", after.name)
    assertEquals("un solo cambio d'epoca", before.epoch + 1, after.epoch)
    assertEquals(setOf(x.prof.mailbox, x.anna.mailbox, x.bruno.mailbox), after.members.map { it.mailbox }.toSet())
    opensAfter(g, x.bruno, listOf(x.prof, x.anna), listOf(x.carla))
  }

  @Test
  fun `due ingressi insieme - due atti, due n diversi`() = runBlocking {
    val x = gita()
    val g = x.g
    val dario = BenchPerson(x.server, "Dario", deviceCount = 1)
    val elena = BenchPerson(x.server, "Elena", deviceCount = 1)
    dario.groups.join(x.prof.groups.qr(g))
    elena.groups.join(x.anna.groups.qr(g))
    sync(x.prof, x.anna)
    val forDario = x.prof.groups.requests(g).single { it.mailbox == dario.mailbox }.m
    val forElena = x.anna.groups.requests(g).single { it.mailbox == elena.mailbox }.m
    val before = x.prof.groups.view(g)!!
    var annaIds: List<String> = emptyList()
    x.server.firstWrite { annaIds = x.anna.groups.approve(g, listOf(forElena)) }
    val profIds = x.prof.groups.approve(g, listOf(forDario))
    x.server.queues.hostile.beforeWrite = null
    for (id in annaIds) assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, id))
    for (id in profIds) assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, id))
    assertEquals(before.r + 2, x.server.queues.queues.getValue(x.f).last)
    sync(dario, elena, x.anna, x.bruno, x.carla, x.prof)
    val after = oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first, dario.first, elena.first))
    val n = after.members.associate { it.mailbox to it.n }
    assertTrue(n.getValue(dario.mailbox) != n.getValue(elena.mailbox))
    assertEquals("ogni n una volta", after.members.size, after.members.map { it.n }.toSet().size)
    assertEquals(before.epoch + 2, after.epoch)
    // Le richieste soddisfatte spariscono da tutti e due gli amministratori.
    assertTrue(x.prof.groups.requests(g).isEmpty())
    assertTrue(x.anna.groups.requests(g).isEmpty())
    assertFalse(dario.groups.view(g)!!.toConfirm)
    assertFalse(elena.groups.view(g)!!.toConfirm)
    opensAfter(g, elena, listOf(x.prof, x.anna, x.bruno, x.carla, dario), emptyList())
  }

  @Test
  fun `rimozione e ingresso insieme - chi e tolto non riceve nessuna chiave nuova`() = runBlocking {
    val x = gita()
    val g = x.g
    val dario = BenchPerson(x.server, "Dario", deviceCount = 1)
    dario.groups.join(x.anna.groups.qr(g))
    sync(x.anna)
    val forDario = x.anna.groups.requests(g).single().m
    val before = x.prof.groups.view(g)!!
    var joined: List<String> = emptyList()
    x.server.firstWrite { joined = x.anna.groups.approve(g, listOf(forDario)) }
    val removed = x.prof.groups.remove(g, x.carla.mailbox)
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, removed))
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, joined.single()))
    sync(dario, x.anna, x.bruno, x.carla, x.prof)
    val after = oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, dario.first), outside = listOf(x.carla.first))
    // L'ingresso è passato prima, con Carla ancora dentro; l'epoca della rimozione Carla non la riceve.
    assertEquals(before.epoch + 2, after.epoch)
    assertEquals(setOf(before.epoch + 1), keys(x.carla.first, g, after.epoch) - keys(x.carla.first, g, before.epoch))
    assertTrue(x.carla.groups.view(g)!!.removed)
    opensAfter(g, dario, listOf(x.prof, x.anna, x.bruno), listOf(x.carla))
  }

  @Test
  fun `due dispositivi dello stesso amministratore - come due amministratori, nessuno stato doppio`() = runBlocking {
    val x = gita(profDevices = 2)
    val g = x.g
    val phone = x.prof.device(0)
    val tablet = x.prof.device(1)
    sync(tablet)
    assertTrue(g in tablet.groups.groups())
    val before = phone.groups.view(g)!!
    var fromTablet: String? = null
    x.server.firstWrite { fromTablet = tablet.groups.rename(g, "Gita dal tablet") }
    val fromPhone = phone.groups.rename(g, "Gita dal telefono")
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.DONE), tablet.groups.outcome(g, fromTablet!!))
    assertEquals(GestureOutcome(GestureOutcome.DONE), phone.groups.outcome(g, fromPhone))
    assertEquals(before.r + 2, x.server.queues.queues.getValue(x.f).last)
    sync(tablet, x.anna.first, x.bruno.first, x.carla.first, phone)
    val after = oracle(g, listOf(phone, tablet, x.anna.first, x.bruno.first, x.carla.first))
    assertEquals("il telefono si è rifatto sopra il tablet", "Gita dal telefono", after.name)
    assertEquals(before.r + 2, after.r)
    for (d in listOf(phone, tablet)) assertTrue(d.groups.rejected(g).isEmpty())
  }

  // --- Il secondo dispositivo (Opus M3) --------------------------------------------------------------------------------

  @Test
  fun `il secondo dispositivo di un membro rifa la riserva dal seme e la trova giusta`() = runBlocking {
    val server = FakePeopleServer()
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val bea = BenchPerson(server, "Bea", deviceCount = 2)
    val carlo = BenchPerson(server, "Carlo", deviceCount = 1)
    val g = benchGroup(bruno, bea, carlo)
    val tablet = bea.device(1)
    sync(tablet)
    // Il telefono di Bea ha dato a Bruno la sua riserva; Bruno toglie Carlo e la usa nella riga di Bea.
    bruno.groups.remove(g, carlo.mailbox)
    val row = bruno.first.groupArchive.peek { a -> a.get(g)!!.valid!!.row(bea.mailbox)!! }
    assertTrue("la riga di Bea è una riserva", row.isReserve)
    assertEquals(bruno.mailbox, row.adm)
    sync(tablet, bea.first)
    for (d in bea.devices) {
      assertTrue("nessuna riga integrity", d.groups.rejected(g).isEmpty())
      assertEquals("ok", d.groups.view(g)!!.managing)
      assertEquals("nessun rinnova", 0L, d.groupArchive.peek { a -> a.get(g)!!.renewN })
    }
    bruno.client.pickup()
    assertTrue("a Bruno non arriva un rinnova", bruno.client.groupNotes().none { (it.payload["t"] as? JsonPrimitive)?.content == GroupRequests.RINNOVA })
    bruno.groups.sync()
    oracle(g, listOf(bruno.first, bea.first, tablet), outside = listOf(carlo.first))
    // Il gettone nuovo di Bea è nella sua casella: il messaggio arriva a tutti e due i dispositivi.
    val text = "con la riserva"
    bruno.client.groupMessage(g, msg(text))
    for (d in bea.devices) assertEquals(listOf(text), texts(d.client.pickup()))
  }

  @Test
  fun `il secondo dispositivo di chi entra accetta il primo stato grazie a ingresso-mio`() = runBlocking {
    val x = gita()
    val g = x.g
    val giulia = BenchPerson(x.server, "Giulia", deviceCount = 2)
    giulia.groups.join(x.prof.groups.qr(g))
    // Il tablet sa dell'ingresso prima ancora che l'amministratore risponda.
    sync(giulia.device(1))
    assertTrue(giulia.device(1).groups.view(g)!!.joining)
    sync(x.prof)
    x.prof.groups.approve(g, x.prof.groups.requests(g).map { it.m })
    sync(giulia.device(1), giulia.first)
    for (d in giulia.devices) {
      assertTrue(g in d.groups.groups())
      assertFalse(d.groups.view(g)!!.toConfirm)
      assertTrue(d.groups.rejected(g).isEmpty())
    }
    sync(x.anna, x.bruno, x.carla)
    oracle(g, listOf(x.prof.first, x.anna.first, giulia.first, giulia.device(1)))
    Unit
  }

  // --- L'ingresso inoltrato (punto 8) ----------------------------------------------------------------------------------

  @Test
  fun `un ingresso dal QR di Anna approvato da Prof resta da confermare finche arriva l'esito di Anna`() = runBlocking {
    val x = gita()
    val g = x.g
    val giulia = BenchPerson(x.server, "Giulia", deviceCount = 1)
    giulia.groups.join(x.anna.groups.qr(g))
    // Anna non approva: inoltra la richiesta agli altri amministratori, con il suo `inoltro`.
    sync(x.anna)
    assertEquals(listOf(giulia.mailbox), x.anna.groups.requests(g).map { it.mailbox })
    sync(x.prof)
    val ask = x.prof.groups.requests(g).single()
    assertEquals(giulia.mailbox, ask.mailbox)
    assertFalse(ask.auto)
    x.prof.groups.approve(g, listOf(ask.m))
    sync(giulia)
    assertTrue("scritto da chi non ha fatto il QR: da confermare", giulia.groups.view(g)!!.toConfirm)
    // Anna legge l'atto con il suo inoltro e manda l'esito «sì».
    sync(x.anna, giulia)
    assertFalse(giulia.groups.view(g)!!.toConfirm)
    sync(x.bruno, x.carla)
    oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first, giulia.first))
    Unit
  }

  @Test
  fun `un contatto invitato entra da solo, una volta`() = runBlocking {
    val x = gita()
    val g = x.g
    val marco = BenchPerson(x.server, "Marco", deviceCount = 1)
    x.prof.client.request(x.prof.client.lookup(marco.code), "Ciao Marco!")
    marco.client.accept(marco.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    x.prof.client.pickup()
    marco.client.pickup()
    x.prof.client.pickup()
    x.prof.groups.inviteContact(g, marco.code)
    marco.client.pickup()
    marco.groups.receive()
    assertEquals(listOf(g), marco.groups.invitations().map { it.group })
    marco.groups.acceptInvite(g)
    // Prof approva da solo: è il suo invito a un contatto.
    sync(x.prof)
    sync(marco, x.anna, x.bruno, x.carla)
    oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first, marco.first))
    assertFalse(marco.groups.view(g)!!.toConfirm)
    assertTrue(x.prof.groups.requests(g).isEmpty())
  }

  // --- Il server non mi vede amministratore (punto 3 bis) --------------------------------------------------------------

  @Test
  fun `il server non mi vede amministratore - managing con why server, riallinea, e il primo atto onesto rimette a posto`() = runBlocking {
    val x = gita()
    val g = x.g
    val q = x.server.queues.queues.getValue(x.f)
    // Uno Store modificato ha scritto un atto con lo stato giusto e un `a` in chiaro senza Anna.
    q.admins = q.admins - x.anna.mailbox
    x.anna.groups.read(g)
    val stopped = x.anna.groups.view(g)!!
    assertEquals("stopped", stopped.managing)
    assertEquals("server", stopped.why)
    assertEquals("per i telefoni Anna amministra ancora", listOf(x.prof.mailbox, x.anna.mailbox), stopped.admins)
    // Il suo gesto aspetta: il server lo rifiuta (not_admin), e riparte dopo un'ora.
    val id = x.anna.groups.rename(g, "Gita di Anna")
    assertEquals(GestureOutcome.PENDING, x.anna.groups.outcome(g, id)!!.state)
    x.anna.groups.flush()
    // Prof riceve `riallinea` e scrive l'atto che rimette `a` a posto.
    sync(x.prof)
    assertTrue(x.anna.mailbox in q.admins)
    x.server.now += 3_600_000L + 1
    sync(x.anna)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, id))
    assertEquals("ok", x.anna.groups.view(g)!!.managing)
    assertNull(x.anna.groups.view(g)!!.why)
    sync(x.prof, x.bruno, x.carla)
    assertEquals("Gita di Anna", oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first)).name)
  }

  // --- Togliere chi è uscito e rientrato -------------------------------------------------------------------------------

  @Test
  fun `togliere chi e uscito e rientrato - il gesto sulla vecchia m salta`() = runBlocking {
    val x = gita()
    val g = x.g
    val old = x.prof.groups.target(g, PeopleGroups.TOGLI, x.carla.mailbox)
    x.anna.groups.remove(g, x.carla.mailbox)
    sync(x.carla, x.prof)
    assertTrue(x.carla.groups.view(g)!!.removed)
    x.carla.groups.join(x.prof.groups.qr(g))
    sync(x.prof)
    x.prof.groups.approve(g, x.prof.groups.requests(g).map { it.m })
    sync(x.carla)
    assertTrue(g in x.carla.groups.groups())
    val id = x.prof.groups.enqueueGesture(g, old)
    x.prof.groups.run()
    assertEquals(GestureOutcome(GestureOutcome.STALE), x.prof.groups.outcome(g, id))
    sync(x.anna, x.bruno)
    val after = oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first))
    assertTrue("Carla resta, con la sua m nuova", x.carla.mailbox in after.members.map { it.mailbox })
  }

  // --- conflict, expired, la risposta persa (punto 19) -----------------------------------------------------------------

  @Test
  fun `cinque conflict di fila - il gesto e rifiutato con conflict, e quello dopo passa`() = runBlocking {
    val x = gita()
    val g = x.g
    val f = x.f
    var ahead = 0
    x.server.queues.hostile.beforeWrite = { _, ff ->
      if (ff == f) {
        x.server.queues.append(f, ByteArray(64) { 1 }, ByteArray(64) { 2 })
        ahead++
      }
    }
    val id = x.prof.groups.rename(g, "Gita bloccata")
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.REFUSED, "conflict"), x.prof.groups.outcome(g, id))
    assertEquals(5, ahead)
    val next = x.prof.groups.rename(g, "Gita libera")
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, next))
    sync(x.anna, x.bruno, x.carla)
    sync(x.anna, x.bruno, x.carla)
    assertEquals("Gita libera", oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first)).name)
  }

  @Test
  fun `un gesto che non parte per 7 giorni scade con expired`() = runBlocking {
    val x = gita()
    val g = x.g
    x.server.offline = true
    val id = x.prof.groups.rename(g, "Mai")
    assertEquals(GestureOutcome.PENDING, x.prof.groups.outcome(g, id)!!.state)
    x.server.now += 8 * 86_400_000L
    x.server.offline = false
    x.prof.groups.run()
    assertEquals(GestureOutcome(GestureOutcome.REFUSED, "expired"), x.prof.groups.outcome(g, id))
    assertEquals("Gita", x.prof.groups.view(g)!!.name)
    assertEquals(0, x.prof.groups.view(g)!!.pending)
  }

  @Test
  fun `la risposta persa - lo stesso atto non si scrive due volte`() = runBlocking {
    val x = gita()
    val g = x.g
    val q = x.server.queues.queues.getValue(x.f)
    val last = q.last
    x.server.queues.hostile.loseWrites = 1
    val id = x.prof.groups.rename(g, "Gita senza risposta")
    assertEquals(GestureOutcome.PENDING, x.prof.groups.outcome(g, id)!!.state)
    assertEquals("il server l'ha preso", last + 1, q.last)
    x.prof.groups.run()
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, id))
    assertEquals("nessun atto in più", last + 1, q.last)
    sync(x.anna, x.bruno, x.carla)
    assertEquals("Gita senza risposta", oracle(g, listOf(x.prof.first, x.anna.first, x.bruno.first, x.carla.first)).name)
  }

  // --- Il messaggio subito dopo un cambio d'epoca (O-M1) ---------------------------------------------------------------

  @Test
  fun `un messaggio subito dopo un cambio d'epoca arriva a tutti una volta, anche a chi legge la fila dopo`() = runBlocking {
    val x = gita()
    val g = x.g
    x.prof.groups.remove(g, x.carla.mailbox)
    val text = "subito dopo"
    x.prof.client.groupMessage(g, msg(text))
    x.server.now += 10 * 60_000L
    for (p in listOf(x.anna, x.bruno)) {
      // Il messaggio è chiuso con l'epoca che il telefono non ha ancora letto: aspetta.
      assertTrue(texts(p.client.pickup()).isEmpty())
      p.groups.sync()
      assertEquals(listOf(text), texts(p.client.pickup()))
      assertTrue(texts(p.client.pickup()).isEmpty())
    }
    assertTrue(texts(x.carla.client.pickup()).isEmpty())
  }

  // --- Gettoni, l'archivio -------------------------------------------------------------------------------------------

  @Test
  fun `il gesto gettone cambia la mia riga, il gettone vecchio vale 7 giorni e poi l'impronta se ne va`() = runBlocking {
    val x = gita()
    val g = x.g
    val rowOf = { x.prof.first.groupArchive.peek { a -> a.get(g)!!.valid!!.row(x.prof.mailbox)!!.token.copyOf() } }
    val before = rowOf()
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, x.prof.groups.renewToken(g)))
    assertFalse(before.contentEquals(rowOf()))
    assertEquals(1, x.prof.first.groupArchive.peek { a -> a.get(g)!!.expiring.size })
    sync(x.anna, x.bruno, x.carla)
    val text = "al gettone nuovo"
    x.anna.client.groupMessage(g, msg(text))
    assertEquals(listOf(text), texts(x.prof.client.pickup()))
    x.server.now += 8 * 86_400_000L
    x.prof.groups.run()
    assertTrue(x.prof.first.groupArchive.peek { a -> a.get(g)!!.expiring.isEmpty() })
  }

  @Test
  fun `l'archivio dei gruppi si riapre uguale ed e cifrato`() = runBlocking {
    val x = gita()
    val g = x.g
    val d = x.prof.first
    val again = PeopleGroups(d.client, GroupArchive(File(d.dir, "gruppi.bin"), d.vault), clock = { x.server.now })
    assertEquals(x.prof.groups.view(g), again.view(g))
    assertArrayEquals(x.prof.groups.keyAt(g, x.prof.groups.view(g)!!.epoch), again.keyAt(g, again.view(g)!!.epoch))
    val raw = String(File(d.dir, "gruppi.bin").readBytes(), Charsets.ISO_8859_1)
    assertFalse("niente nome in chiaro", raw.contains("Gita"))
    assertFalse("niente caselle in chiaro", raw.contains(x.anna.mailbox))
    assertEquals(GestureOutcome(GestureOutcome.DONE), again.outcome(g, again.rename(g, "Gita riaperta")))
  }
}
