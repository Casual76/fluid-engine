package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchDevice
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132 · Passo 6 · Le uscite e la successione sul motore ([PeopleGroups]), su più telefoni e sul server finto con la
 * fila di S16: i casi del § 8.2 del passo (tre amministratori e lo stesso `esco`, l'ultimo amministratore, due cambi
 * d'epoca a telefono spento, sono tolto e il telefono si riavvia), più «Nomina e passa», l'ultimo che chiude la fila, i
 * segni nella copia della rubrica, la regola di `gone` e le uscite prima dell'eliminazione dell'account.
 */
class PeopleGroupsExitTest {
  private val at = 1_764_000_000_000L
  private val day = 86_400_000L
  private fun msg(text: String) = ChatTypes.messaggio(ChatTypes.newMid(), at, text)
  private fun texts(events: List<PeopleEvent>) = events.filterIsInstance<PeopleEvent.Message>().map { it.payload["text"]!!.jsonPrimitive.content }

  private suspend fun sync(vararg devices: BenchDevice) {
    for (d in devices) {
      d.client.pickup()
      d.groups.sync()
    }
  }

  private suspend fun sync(vararg people: BenchPerson) = sync(*people.map { it.first }.toTypedArray())

  /** Lo stesso stato per tutti quelli dentro, e la chiave di adesso a nessuno di quelli fuori (l'oracolo del § 8). */
  private fun same(g: String, inside: List<BenchPerson>, outside: List<BenchPerson> = emptyList()): GroupView {
    val ref = inside.first().groups.view(g)!!
    val key = inside.first().groups.keyAt(g, ref.epoch)
    assertNotNull(key)
    for (p in inside) {
      val v = p.groups.view(g)!!
      assertEquals("stesso elenco per ${p.name}", ref.members.map { it.mailbox }, v.members.map { it.mailbox })
      assertEquals("stesso atto per ${p.name}", ref.r, v.r)
      assertEquals(ref.epoch, v.epoch)
      assertEquals(ref.admins, v.admins)
      assertEquals(ref.pr, v.pr)
      assertFalse(v.removed)
      assertArrayEquals("la stessa chiave per ${p.name}", key, p.groups.keyAt(g, ref.epoch))
    }
    for (p in outside) assertNull("${p.name} non ha la chiave di adesso", p.groups.keyAt(g, ref.epoch))
    return ref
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

  private class Team(val server: FakePeopleServer, val prof: BenchPerson, val anna: BenchPerson, val bruno: BenchPerson, val carla: BenchPerson, val g: String) {
    val all get() = listOf(prof, anna, bruno, carla)
    val f: String get() = prof.groups.view(g)!!.f!!
  }

  /**
   * Prof crea (amministratore e protetto), Anna, Bruno e Carla entrano col QR; i primi [admins] fra Anna e Bruno
   * diventano amministratori. Tutti hanno letto tutto, e nessuno aspetta a caso prima della rotazione.
   */
  private fun team(admins: Int): Team = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, anna, bruno, carla)
    for (p in listOf(anna, bruno).take(admins)) {
      assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.appoint(g, p.mailbox)))
      sync(anna, bruno, carla, prof)
    }
    for (p in listOf(prof, anna, bruno, carla)) GroupMara.noWait(p.groups)
    Team(server, prof, anna, bruno, carla, g)
  }

  /** Lo Store di [d] riparte: un motore nuovo sullo stesso `gruppi.bin`, con l'avvio vero ([PeopleGroups.start]). */
  private suspend fun restart(d: BenchDevice): Pair<PeopleGroups, GroupArchive> {
    val archive = GroupArchive(File(d.dir, "gruppi.bin"), d.vault)
    val groups = PeopleGroups(d.client, archive, clock = { d.person.server.now })
    groups.start()
    return groups to archive
  }

  private class Phone(val client: PeopleClient, val groups: PeopleGroups)

  /**
   * Il ripristino della rubrica su [d]: lo stato delle persone si perde e torna dalla copia (versione [version]),
   * l'archivio dei gruppi resta; poi l'avvio vero.
   */
  private suspend fun restoreRubrica(d: BenchDevice, version: Long): Phone {
    val kRubrica = PampaCrypto.random(32)
    val copy = d.client.exportRubrica(d.person.account.id, 1, kRubrica, version)
    val client = PeopleClient(d.persona, PeopleStateStore(File(d.dir, "persone-$version.bin"), d.vault), PeopleApi(d.device.http, d.device.auth), clock = { d.person.server.now })
    client.importRubrica(d.person.account.id, copy, version) { kRubrica }
    val groups = PeopleGroups(client, GroupArchive(File(d.dir, "gruppi.bin"), d.vault), clock = { d.person.server.now })
    groups.start()
    return Phone(client, groups)
  }

  // --- Tre amministratori e lo stesso `esco` (O-M2) --------------------------------------------------------------------

  @Test
  fun `tre amministratori ricevono lo stesso esco - un atto solo, gli altri trovano il gesto fatto, un solo cambio d'epoca`() = runBlocking {
    val x = team(admins = 2)
    val g = x.g
    val q = x.server.queues.queues.getValue(x.f)
    val last = q.last
    val e0 = x.prof.groups.view(g)!!.epoch
    x.carla.groups.leave(g)

    // Per Carla il gruppo è chiuso subito: il fatto `left`, il segno definitivo e la pulizia già fatta.
    val mine = x.carla.groups.view(g)!!
    assertTrue(mine.removed)
    assertNull(mine.removedUntil)
    assertFalse(g in x.carla.groups.listed())
    assertTrue(x.carla.groups.facts(g).any { it.event == ChatWire.GroupEvent.LEFT && it.target == x.carla.mailbox })
    x.carla.first.groupArchive.peek { a ->
      val rec = a.get(g)!!
      assertEquals(GroupExit.DEFINITIVE, rec.exit!!.kind)
      assertFalse("pulizia fatta", rec.exit!!.cleanup)
      assertTrue(rec.expiring.isEmpty())
      assertTrue(rec.reserveSent.isEmpty())
    }
    assertNull("il gruppo per i messaggi se ne va", x.carla.client.state.groups[g])

    // Prof e Anna lo ricevono nello stesso istante: Anna scrive per prima, Prof trova il numero preso e il gesto fatto.
    x.server.firstWrite { sync(x.anna) }
    sync(x.prof)
    x.server.queues.hostile.beforeWrite = null
    sync(x.bruno)
    sync(x.prof, x.anna, x.bruno)

    assertEquals("un atto solo", last + 1, q.last)
    val after = same(g, listOf(x.prof, x.anna, x.bruno), outside = listOf(x.carla))
    assertEquals("un solo cambio d'epoca", e0 + 1, after.epoch)
    assertFalse(x.carla.mailbox in after.members.map { it.mailbox })
    assertEquals("esce:${x.carla.mailbox}", x.anna.groups.myActs(g).last())
    for (p in listOf(x.prof, x.bruno)) assertTrue("${p.name} non ha scritto", p.groups.myActs(g).none { it.startsWith("esce") })
    for (p in listOf(x.prof, x.anna, x.bruno)) assertEquals(0, p.groups.view(g)!!.pending)
  }

  // --- L'ultimo amministratore (punto 10) ------------------------------------------------------------------------------

  @Test
  fun `l'ultimo amministratore esce - un atto solo con la nomina del membro piu vecchio, il successore fa l'epoca nuova`() = runBlocking {
    val x = team(admins = 0)
    val g = x.g
    val q = x.server.queues.queues.getValue(x.f)
    val last = q.last
    val before = x.prof.groups.view(g)!!
    assertEquals(x.prof.mailbox, before.pr)
    val heir = before.members.filter { !it.admin }.minByOrNull { it.n }!!.mailbox

    x.prof.groups.leave(g)
    assertEquals("un atto solo: nomina ed esce", last + 1, q.last)
    assertEquals("nomina:$heir,esce:${x.prof.mailbox}", x.prof.groups.myActs(g).last())
    assertTrue(x.prof.groups.view(g)!!.removed)
    assertFalse(g in x.prof.groups.groups())
    assertFalse(g in x.prof.groups.listed())

    sync(x.anna, x.bruno, x.carla)
    sync(x.anna, x.bruno, x.carla)
    val after = same(g, listOf(x.anna, x.bruno, x.carla), outside = listOf(x.prof))
    assertEquals(listOf(heir), after.admins)
    assertNull("la protezione si spegne con l'uscita del protetto", after.pr)
    assertEquals("l'atto dopo è solo la rotazione", last + 2, q.last)
    assertEquals("il successore fa l'epoca nuova", before.epoch + 1, after.epoch)
    val heirPerson = x.all.single { it.mailbox == heir }
    assertEquals("chiavi", heirPerson.groups.myActs(g).last())
    assertFalse(x.prof.mailbox in after.members.map { it.mailbox })
    assertNull("chi è uscito non ha la chiave nuova", x.prof.groups.keyAt(g, after.epoch))
  }

  @Test
  fun `nomina e passa - il protetto esce col successore scelto, nomina passaggio e uscita in un atto solo`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    val q = x.server.queues.queues.getValue(x.f)
    val last = q.last
    val e0 = x.prof.groups.view(g)!!.epoch

    x.prof.groups.leave(g, successor = x.bruno.mailbox)
    assertEquals(last + 1, q.last)
    assertEquals("nomina:${x.bruno.mailbox},protezione:${x.bruno.mailbox},esce:${x.prof.mailbox}", x.prof.groups.myActs(g).last())

    sync(x.anna, x.bruno, x.carla)
    sync(x.anna, x.bruno, x.carla)
    val after = same(g, listOf(x.anna, x.bruno, x.carla), outside = listOf(x.prof))
    assertEquals(x.bruno.mailbox, after.pr)
    assertEquals(setOf(x.anna.mailbox, x.bruno.mailbox), after.admins.toSet())
    assertEquals("una rotazione sola", last + 2, q.last)
    assertEquals(e0 + 1, after.epoch)
  }

  // --- L'uscita da amministratore e la rotazione (punto 5), le richieste che aspettano (punto 11) -------------------------

  @Test
  fun `un'amministratrice esce - l'atto dopo e solo la rotazione, e se non parte per un giorno managing aspetta con rotation`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    val e0 = x.prof.groups.view(g)!!.epoch
    x.anna.groups.leave(g)
    assertEquals("l'uscita da amministratrice non cambia l'epoca", e0, x.anna.first.groupArchive.peek { a -> a.get(g)!!.valid!!.body.epoch })

    // Il server non prende le scritture: la rotazione di Prof resta da fare, e un altro gesto aspetta dietro di lei.
    x.server.queues.hostile.beforeWrite = { _, _ -> throw java.io.IOException("senza rete") }
    sync(x.prof)
    assertEquals("ok", x.prof.groups.view(g)!!.managing)
    val renamed = x.prof.groups.rename(g, "Gita nuova")
    assertEquals(GestureOutcome.PENDING, x.prof.groups.outcome(g, renamed)!!.state)
    val since = x.server.now
    x.server.now += day + 60_000L
    x.prof.groups.run()
    val waiting = x.prof.groups.view(g)!!
    assertEquals("waiting", waiting.managing)
    assertEquals("rotation", waiting.why)
    assertEquals(since, waiting.managingSince)

    // Il server torna: prima la rotazione, poi il nome; la gestione torna ok.
    x.server.queues.hostile.beforeWrite = null
    x.prof.groups.run()
    x.prof.groups.run()
    val after = x.prof.groups.view(g)!!
    assertEquals("ok", after.managing)
    assertEquals(e0 + 1, after.epoch)
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, renamed))
    assertEquals(listOf("chiavi", "nome"), x.prof.groups.myActs(g).takeLast(2))
    sync(x.bruno, x.carla)
    same(g, listOf(x.prof, x.bruno, x.carla), outside = listOf(x.anna))
    assertEquals("Gita nuova", x.bruno.groups.view(g)!!.name)
  }

  @Test
  fun `la mia richiesta aspetta un amministratore da un giorno - paused, poi resumed quando la riga arriva`() = runBlocking {
    val x = team(admins = 0)
    val g = x.g
    GroupMara.askRenew(x.bruno.groups, g)
    x.server.now += day + 60_000L
    x.bruno.groups.run()
    val paused = x.bruno.groups.view(g)!!
    assertTrue(paused.paused)
    assertEquals("waiting", paused.managing)
    assertEquals("admins", paused.why)
    assertTrue(x.bruno.groups.facts(g).any { it.event == ChatWire.GroupEvent.PAUSED })

    // Prof si riaccende e risponde: la riga nuova di Bruno è nell'atto, e la gestione riparte.
    sync(x.prof)
    sync(x.bruno)
    val back = x.bruno.groups.view(g)!!
    assertFalse(back.paused)
    assertEquals("ok", back.managing)
    assertEquals(ChatWire.GroupEvent.RESUMED, x.bruno.groups.facts(g).last { it.event == ChatWire.GroupEvent.PAUSED || it.event == ChatWire.GroupEvent.RESUMED }.event)
  }

  // --- Due cambi d'epoca a telefono spento ------------------------------------------------------------------------------

  @Test
  fun `due cambi d'epoca di fila a telefono spento - Pia legge i due atti con i loro pacchetti, nessun salto`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val pia = BenchPerson(server, "Pia", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val g = benchGroup(prof, pia, bruno, carla)
    val e0 = pia.groups.view(g)!!.epoch

    // Pia è spenta: niente ritiro né letture. Prof toglie Bruno, scrive, toglie Carla, scrive.
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.remove(g, bruno.mailbox)))
    prof.client.groupMessage(g, msg("fra i due"))
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(g, prof.groups.remove(g, carla.mailbox)))
    prof.client.groupMessage(g, msg("dopo i due"))
    sync(bruno, carla)
    server.now += 10 * 60_000L

    // Pia si riaccende: le buste aspettano le loro epoche, poi la lettura della fila le apre tutte e due.
    assertTrue(texts(pia.client.pickup()).isEmpty())
    pia.groups.sync()
    assertEquals(setOf("fra i due", "dopo i due"), texts(pia.client.pickup()).toSet())
    assertTrue(pia.groups.rejected(g).isEmpty())
    assertNotNull(pia.groups.keyAt(g, e0 + 1))
    assertNotNull(pia.groups.keyAt(g, e0 + 2))
    val after = same(g, listOf(prof, pia), outside = listOf(bruno, carla))
    assertEquals(e0 + 2, after.epoch)
    assertEquals(listOf(prof.mailbox, pia.mailbox), after.members.map { it.mailbox })
    assertNull("Carla non ha la chiave di mezzo", carla.groups.keyAt(g, e0 + 2))
    assertNull("Bruno non ha quella fra i due", bruno.groups.keyAt(g, e0 + 1))
  }

  // --- Sono tolto e il telefono si riavvia (l'uscita provvisoria) --------------------------------------------------------

  @Test
  fun `sono tolto e il telefono si riavvia - il segno resta provvisorio dopo un riavvio e un ripristino, poi restored`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    val t0 = x.server.now
    GroupMara.removeBadly(x.anna.groups, g, x.carla.mailbox)
    sync(x.carla)
    val removed = x.carla.groups.view(g)!!
    assertTrue(removed.removed)
    assertEquals(t0 + 7 * day, removed.removedUntil)
    assertTrue(g in x.carla.groups.listed())
    assertFalse(g in x.carla.groups.groups())
    assertEquals(t0 + 7 * day, x.carla.groups.facts(g).last { it.event == ChatWire.GroupEvent.REMOVED }.until)
    // Gli altri scartano l'atto: per loro Carla è ancora dentro.
    sync(x.prof, x.bruno)
    assertTrue(x.carla.mailbox in x.prof.groups.view(g)!!.members.map { it.mailbox })
    assertTrue(x.prof.groups.rejected(g).isNotEmpty())

    // Giorno 2: lo Store di Carla riparte. Il segno resta provvisorio e la pulizia non parte: il gettone vale ancora.
    x.server.now = t0 + 2 * day
    val (restarted, archive) = restart(x.carla.first)
    assertEquals(t0 + 7 * day, restarted.view(g)!!.removedUntil)
    archive.peek { a ->
      val rec = a.get(g)!!
      assertTrue(rec.exit!!.provisional)
      assertFalse(rec.exit!!.cleanup)
    }
    x.bruno.client.groupMessage(g, msg("giorno 2"))
    assertEquals(listOf("giorno 2"), texts(x.carla.client.pickup()))

    // Giorno 3: il ripristino della rubrica. Il segno viaggia nella copia e resta provvisorio.
    x.server.now = t0 + 3 * day
    val phone = restoreRubrica(x.carla.first, version = 2)
    assertEquals(t0 + 7 * day, phone.groups.view(g)!!.removedUntil)
    assertTrue(g in phone.groups.listed())
    assertFalse(g in phone.groups.groups())
    assertTrue(GroupMarks.exit(phone.client.groupMarks()[g])!!.provisional)

    // Giorno 4: la continuazione (Anna riscrive sopra l'atto valido di prima): restored, e Carla è di nuovo dentro.
    x.server.now = t0 + 4 * day
    GroupMara.restore(x.anna.groups, g)
    phone.client.pickup()
    phone.groups.sync()
    sync(x.prof, x.bruno)
    val back = phone.groups.view(g)!!
    assertFalse(back.removed)
    assertNull(back.removedUntil)
    assertTrue(g in phone.groups.groups())
    val last = phone.groups.facts(g).last { it.event == ChatWire.GroupEvent.REMOVED || it.event == ChatWire.GroupEvent.RESTORED }
    assertEquals(ChatWire.GroupEvent.RESTORED, last.event)
    val ref = x.prof.groups.view(g)!!
    assertEquals(ref.r, back.r)
    assertEquals(ref.members.map { it.mailbox }, back.members.map { it.mailbox })
    assertNull("nessun segno d'uscita", GroupMarks.exit(phone.client.groupMarks()[g]))
    x.bruno.client.groupMessage(g, msg("giorno 4"))
    assertEquals(listOf("giorno 4"), texts(phone.client.pickup()))
  }

  @Test
  fun `sono tolto e nessuno continua - al giorno 7 il segno diventa definitivo, la pulizia parte all'avvio, removed senza until`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    val t0 = x.server.now
    GroupMara.removeBadly(x.anna.groups, g, x.carla.mailbox)
    sync(x.carla)
    sync(x.prof, x.bruno)
    assertEquals(t0 + 7 * day, x.carla.groups.view(g)!!.removedUntil)

    x.server.now = t0 + 7 * day + 60_000L
    val (restarted, archive) = restart(x.carla.first)
    val v = restarted.view(g)!!
    assertTrue(v.removed)
    assertNull(v.removedUntil)
    assertFalse(g in restarted.listed())
    val removals = restarted.facts(g).filter { it.event == ChatWire.GroupEvent.REMOVED }
    assertEquals("prima con until, poi senza", listOf(t0 + 7 * day, null), removals.map { it.until })
    archive.peek { a ->
      val rec = a.get(g)!!
      assertEquals(GroupExit.DEFINITIVE, rec.exit!!.kind)
      assertFalse("pulizia fatta all'avvio", rec.exit!!.cleanup)
      assertTrue(rec.expiring.isEmpty())
      assertTrue(rec.reserveSent.isEmpty())
    }
    assertTrue(GroupMarks.definitive(x.carla.client.groupMarks()[g]))
    assertNull("il gruppo esce dalla Chat", x.carla.client.state.groups[g])
    // Il gettone non c'è più: le buste di Bruno, per cui Carla è ancora dentro, non entrano nella casella.
    x.bruno.client.groupMessage(g, msg("dopo la scadenza"))
    assertTrue(texts(x.carla.client.pickup()).isEmpty())
  }

  // --- L'ultimo che esce chiude la fila --------------------------------------------------------------------------------

  @Test
  fun `l'ultimo a uscire chiude la fila - un atto senza membri, e il gruppo e chiuso anche sull'altro dispositivo`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 2)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val g = benchGroup(prof, anna)
    sync(prof.device(1))
    assertTrue(g in prof.device(1).groups.groups())

    anna.groups.leave(g)
    sync(prof)
    assertEquals(listOf(prof.mailbox), prof.groups.view(g)!!.members.map { it.mailbox })
    val q = server.queues.queues.getValue(prof.groups.view(g)!!.f!!)
    val last = q.last

    prof.groups.leave(g)
    assertEquals(last + 1, q.last)
    assertEquals("esce:${prof.mailbox}", prof.groups.myActs(g).last())
    assertTrue(prof.groups.view(g)!!.removed)
    assertTrue(prof.groups.groups().isEmpty())
    sync(prof.device(1))
    assertTrue(prof.device(1).groups.view(g)!!.removed)
    assertTrue(prof.device(1).groups.groups().isEmpty())
  }

  // --- I segni nella copia della rubrica -------------------------------------------------------------------------------

  @Test
  fun `il segno d'uscita viaggia nella copia della rubrica - il gruppo lasciato non torna, gli ex membri si`() = runBlocking {
    val x = team(admins = 0)
    val g = x.g
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, x.prof.groups.remove(g, x.bruno.mailbox)))
    sync(x.carla)
    assertTrue(x.bruno.mailbox in x.carla.groups.former(g))
    x.carla.groups.leave(g)

    val kRubrica = PampaCrypto.random(32)
    val copy = x.carla.client.exportRubrica(x.carla.account.id, 1, kRubrica, 1)
    val persona = x.carla.first.persona.exportSealed(x.carla.account.id, 1, x.carla.kPersona, 2)
    val fresh = BenchDevice(x.carla, x.carla.account.addDevice())
    fresh.persona.importSealed(x.carla.account.id, persona, 2) { x.carla.kPersona }
    fresh.client.importRubrica(x.carla.account.id, copy, 1) { kRubrica }
    fresh.groups.start()

    assertNull("il gruppo per i messaggi non torna", fresh.client.state.groups[g])
    assertTrue(fresh.groups.groups().isEmpty())
    assertTrue(fresh.groups.listed().isEmpty())
    assertTrue(fresh.groups.view(g)!!.removed)
    assertTrue("gli ex membri si possono ancora citare", x.bruno.mailbox in fresh.groups.former(g))
    assertTrue(GroupMarks.definitive(fresh.client.groupMarks()[g]))
  }

  // --- `gone` in due giorni diversi, e il successore quando l'altro amministratore è `gone` ------------------------------

  @Test
  fun `gone solo in due giorni diversi - e chi esce con l'altro amministratore gone nomina il membro piu vecchio`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    x.server.closeMailbox(x.anna.mailbox)
    x.prof.client.groupMessage(g, msg("primo"))
    x.prof.groups.run()
    assertFalse("un esito solo", x.prof.groups.isGone(x.anna.mailbox))
    x.prof.client.groupMessage(g, msg("lo stesso giorno"))
    x.prof.groups.run()
    assertFalse("due esiti lo stesso giorno", x.prof.groups.isGone(x.anna.mailbox))
    x.server.now += day
    x.prof.client.groupMessage(g, msg("il giorno dopo"))
    x.prof.groups.run()
    assertTrue(x.prof.groups.isGone(x.anna.mailbox))
    assertFalse(x.prof.groups.isGone(x.bruno.mailbox))

    // Anna amministra ma è `gone`: chi esce nomina lo stesso il membro più vecchio che non è `gone` (punto 10).
    val heir = x.prof.groups.view(g)!!.members.filter { !it.admin }.minByOrNull { it.n }!!.mailbox
    x.prof.groups.leave(g)
    assertEquals("nomina:$heir,esce:${x.prof.mailbox}", x.prof.groups.myActs(g).last())
  }

  @Test
  fun `l'uscita da amministratore che non si puo piu scrivere si chiude lo stesso sul telefono`() = runBlocking {
    val x = team(admins = 1)
    val g = x.g
    // La fila non c'è più: l'atto d'uscita non si scrive, ma per Mail sono già fuori.
    x.server.queues.queues.remove(x.f)
    assertEquals(0, x.prof.groups.leaveAll(timeoutMs = 2_000))
    assertTrue(x.prof.groups.view(g)!!.removed)
    x.prof.first.groupArchive.peek { a ->
      val rec = a.get(g)!!
      assertFalse(rec.leaving)
      assertEquals(GroupExit.DEFINITIVE, rec.exit!!.kind)
      assertFalse("pulizia fatta", rec.exit!!.cleanup)
    }
    assertTrue(GroupMarks.definitive(x.prof.client.groupMarks()[g]))
  }

  // --- Le uscite prima dell'eliminazione dell'account e di «Ricomincia» ---------------------------------------------------

  @Test
  fun `prima di eliminare l'account esco da tutti i gruppi - l'atto dove amministro, esco dove sono membro`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val mine = benchGroup(prof, anna, bruno, name = "Mio")
    val theirs = benchGroup(anna, prof, bruno, name = "Loro")
    for (p in listOf(prof, anna, bruno)) GroupMara.noWait(p.groups)

    assertEquals("nessun gruppo resta aperto", 0, prof.groups.leaveAll(timeoutMs = 5_000))
    assertTrue(prof.groups.groups().isEmpty())
    assertTrue(prof.groups.view(mine)!!.removed)
    assertTrue(prof.groups.view(theirs)!!.removed)

    sync(anna, bruno)
    sync(anna, bruno)
    for (g in listOf(mine, theirs)) {
      val after = same(g, listOf(anna, bruno), outside = listOf(prof))
      assertEquals(setOf(anna.mailbox, bruno.mailbox), after.members.map { it.mailbox }.toSet())
      assertTrue(after.admins.isNotEmpty())
      assertFalse(prof.mailbox in after.admins)
    }
  }
}
