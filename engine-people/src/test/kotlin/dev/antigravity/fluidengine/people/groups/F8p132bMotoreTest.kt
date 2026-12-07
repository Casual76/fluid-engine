package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132b · Le correzioni dopo le due review (Sol `sol-1.md`, Neon `neon-1.md`) sul motore dei gruppi, coi telefoni veri
 * del banco e il server finto con la fila: la rilettura prima di ogni busta di gruppo (B1), il rinnovo delle chiavi di
 * lavoro (`chiavi-membro`, Sol B4 e Neon B8), la persona aggiornata prima di scartare un atto (Neon B6), i gettoni
 * (Neon B5), `not_admin` (Neon B7), l'atto in volo dopo `forked` (Sol B6) e gli inviti scaduti (Neon M1).
 */
class F8p132bMotoreTest {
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

  private fun lastSeq(p: BenchPerson, g: String) = p.groups.facts(g).lastOrNull()?.seq ?: 0L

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

  // --- B1 · La rilettura prima di ogni busta di gruppo ---------------------------------------------------------------

  @Test
  fun `busta di gruppo in coda - il flush del cliente la tiene, quello dei gruppi rilegge e la tolta non la riceve`() = runBlocking {
    val x = team()
    val g = x.g
    // Anna toglie Carla; Prof non ha ancora letto (nessun avviso ritirato).
    x.server.now += minute
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.anna.groups.outcome(g, x.anna.groups.remove(g, x.carla.mailbox)))
    val mid = ChatTypes.newMid()
    x.prof.client.groupMessage(g, ChatTypes.messaggio(mid, at, "per chi c'è"), flush = false)
    // Il cliente da solo (il ritiro, le azioni a due, il lavoro in sottofondo senza motore) non la manda.
    x.prof.client.flush()
    assertTrue("la busta resta in coda", x.prof.client.state.outbox.any { it.group })
    assertFalse("Bruno non l'ha ancora", x.bruno.client.pickup().filterIsInstance<PeopleEvent.Message>().any { ChatTypes.midOf(it.payload) == mid })
    // Il motore rilegge la fila, vede la rimozione e la richiude per chi c'è.
    x.prof.groups.flush()
    assertTrue("Bruno la apre", opened(x.bruno).any { ChatTypes.midOf(it.payload) == mid })
    assertFalse("Carla, tolta, no", opened(x.carla).any { ChatTypes.midOf(it.payload) == mid })
    assertTrue(x.prof.client.state.outbox.none { it.group })
  }

  @Test
  fun `groupMessage con flush passa dal motore - la tolta non la riceve nemmeno senza avviso`() = runBlocking {
    val x = team()
    val g = x.g
    x.server.now += minute
    x.anna.groups.remove(g, x.carla.mailbox)
    val mid = ChatTypes.newMid()
    x.prof.client.groupMessage(g, ChatTypes.messaggio(mid, at, "subito"))
    assertTrue(opened(x.bruno).any { ChatTypes.midOf(it.payload) == mid })
    assertFalse(opened(x.carla).any { ChatTypes.midOf(it.payload) == mid })
  }

  // --- Sol B4, Neon B8 · `chiavi-membro` ------------------------------------------------------------------------------

  @Test
  fun `chiavi di lavoro rinnovate - il cambio d'epoca dopo va alla chiave nuova e il telefono vecchio non lo apre`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 2)
    val g = benchGroup(prof, bruno)
    GroupMara.noWait(prof.groups)
    val old = bruno.device(1)
    repeat(3) {
      old.client.pickup()
      old.groups.sync()
    }
    val e0 = prof.groups.view(g)!!.epoch
    assertTrue("il secondo telefono di Bruno è nel gruppo", g in old.groups.groups())
    assertNotNull(old.groups.keyAt(g, e0))

    // Il secondo telefono è quello rubato: Bruno rinnova le chiavi di lavoro dal primo.
    server.now += minute
    bruno.client.rotateWork()
    rounds(listOf(prof, bruno))
    server.now += minute
    prof.groups.rotate(g)
    rounds(listOf(prof, bruno))
    val e1 = prof.groups.view(g)!!.epoch
    assertTrue(e1 > e0)
    assertArrayEquals("Bruno apre l'epoca nuova", prof.groups.keyAt(g, e1), bruno.groups.keyAt(g, e1))
    repeat(3) {
      old.client.pickup()
      old.groups.sync()
    }
    assertNull("il telefono con le chiavi vecchie non apre il pacchetto nuovo", old.groups.keyAt(g, e1))
  }

  @Test
  fun `chiavi di lavoro rinnovate da amministratore - l'atto per me parte da solo`() = runBlocking {
    val x = team()
    val g = x.g
    val r0 = x.anna.groups.view(g)!!.r
    x.server.now += minute
    x.anna.client.rotateWork()
    rounds(x.all)
    assertTrue("Anna ha scritto l'atto per le sue chiavi", x.anna.groups.view(g)!!.r > r0)
    for (p in x.all) assertEquals(emptyList<GroupFact>(), integrity(p, g))
  }

  // --- Neon B6 · La persona prima di scartare un atto ---------------------------------------------------------------

  @Test
  fun `atto che non si apre - offline resta in attesa, poi la persona aggiornata lo apre`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 2)
    val g = benchGroup(prof, bruno)
    GroupMara.noWait(prof.groups)
    val tablet = bruno.device(1)
    repeat(3) {
      tablet.client.pickup()
      tablet.groups.sync()
    }
    val seq = tablet.groups.facts(g).lastOrNull()?.seq ?: 0L
    server.now += minute
    bruno.client.rotateWork()
    rounds(listOf(prof, bruno))
    server.now += minute
    prof.groups.rotate(g)
    rounds(listOf(prof, bruno))
    val e1 = prof.groups.view(g)!!.epoch

    // Il tablet non riesce a tirare giù la persona (senza rete per l'account): l'atto aspetta, non si scarta. Il
    // tablet non riceve gli avvisi della fila: la rilegge (la lettura di ogni giorno).
    tablet.personaFresh = { false }
    repeat(3) {
      server.now += minute
      tablet.groups.read(g)
      tablet.groups.sync()
    }
    assertNull(tablet.groups.keyAt(g, e1))
    assertEquals("waiting" to "sync", tablet.groups.view(g)!!.let { it.managing to it.why })
    assertEquals(emptyList<GroupFact>(), tablet.groups.facts(g, seq).filter { it.event == ChatWire.GroupEvent.INTEGRITY })

    // La persona arriva (la copia sotto K_com con le chiavi nuove): l'atto si apre.
    tablet.personaFresh = {
      tablet.persona.importSealed(bruno.account.id, bruno.first.persona.exportSealed(bruno.account.id, 1, bruno.kPersona, 2), 2) { bruno.kPersona }
      true
    }
    repeat(3) {
      server.now += minute
      tablet.groups.read(g)
      tablet.groups.sync()
    }
    assertArrayEquals(prof.groups.keyAt(g, e1), tablet.groups.keyAt(g, e1))
    assertEquals("ok", tablet.groups.view(g)!!.managing)
    assertEquals(emptyList<GroupFact>(), tablet.groups.facts(g, seq).filter { it.event == ChatWire.GroupEvent.INTEGRITY })
  }

  // --- Neon B5 · I gettoni ------------------------------------------------------------------------------------------

  @Test
  fun `riga guasta col numero più grande - il rinnovo funziona e lo chiede a tutti gli amministratori`() = runBlocking {
    val x = team()
    val g = x.g
    // Prof (uno Store modificato) rifà la riga di Bruno con un gettone a caso e il numero più grande che il filo ammette.
    // Nel cambio di chiavi i gettoni cambiano: la riga di Bruno sarebbe la sua riserva per Prof, e diventa un gettone.
    x.prof.groups.tamperRows = { gg, rows ->
      if (gg != g) rows else rows.map { if (it.a == x.bruno.mailbox) TokenRow.token(x.bruno.mailbox, PampaCrypto.random(32), it.w, Long.MAX_VALUE) else it }
    }
    x.server.now += minute
    try {
      x.prof.groups.rotate(g)
    } finally {
      x.prof.groups.tamperRows = null
    }
    // L'atto con la riga guasta.
    val bad = x.prof.groups.view(g)!!.r
    // Prof, il protetto (il `pr`), si spegne subito: il rinnovo lo può fare solo Anna.
    val awake = listOf(x.anna, x.bruno, x.carla)
    rounds(awake)
    // Bruno vede che la sua riga non è sua: `integrity` con `token`, e chiede il rinnovo (a tutti gli amministratori).
    assertTrue(integrity(x.bruno, x.g).any { it.what == ChatWire.GroupIntegrity.TOKEN })
    x.server.now += minute
    GroupMara.askRenew(x.bruno.groups, g)
    rounds(awake)
    x.server.now += minute
    rounds(awake)
    assertTrue("Anna ha risposto al rinnovo", x.anna.groups.view(g)!!.r > bad)
    val mid = ChatTypes.newMid()
    x.anna.client.groupMessage(g, ChatTypes.messaggio(mid, at, "ti arriva?"))
    assertTrue("Bruno riceve di nuovo", opened(x.bruno).any { ChatTypes.midOf(it.payload) == mid })
  }

  // --- Neon B7 · `not_admin` ----------------------------------------------------------------------------------------

  @Test
  fun `not_admin dal server - rileggo, non sono più amministratrice e il gesto è refused senza integrity`() = runBlocking {
    val x = team()
    val g = x.g
    // Anna ha letto da amministratrice; mentre scrive, l'atto di Prof che le toglie il ruolo arriva prima del suo.
    var demoted: String? = null
    x.server.queues.hostile.beforeWrite = { who, _ ->
      if (who == x.anna.account.id && demoted == null) {
        demoted = ""
        demoted = runBlocking { x.prof.groups.demote(g, x.anna.mailbox) }
      }
    }
    val seq = lastSeq(x.anna, g)
    x.server.now += minute
    val id = x.anna.groups.rename(g, "Mia")
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.DONE), x.prof.groups.outcome(g, demoted!!))
    assertEquals(GestureOutcome(GestureOutcome.REFUSED, "not_admin"), x.anna.groups.outcome(g, id))
    assertEquals(emptyList<GroupFact>(), integrity(x.anna, g, seq))
    assertFalse(x.anna.mailbox in x.anna.groups.view(g)!!.admins)
  }

  // --- Sol B6 · L'atto in volo dopo `forked` -------------------------------------------------------------------------

  @Test
  fun `atto in volo salvato - dopo forked non parte`() = runBlocking {
    val x = team()
    val g = x.g
    val v = x.prof.groups.view(g)!!
    val f = v.f!!
    // La rete cade prima che l'atto arrivi: resta in volo, salvato.
    x.server.queues.hostile.beforeWrite = { _, _ -> throw IOException("rete giù") }
    x.server.now += minute
    val id = x.prof.groups.rename(g, "In volo")
    x.server.queues.hostile.beforeWrite = null
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.prof.groups.outcome(g, id))
    // Il server dà a Prof una copia della fila con l'ultimo atto cambiato, e Anna scrive con uno `st` che lo prova.
    val q = x.server.queues
    val fork = q.fork(f)
    q.replace(fork, v.r, PampaCrypto.random(64))
    q.hostile.redirect = { who, ff -> if (who == x.prof.account.id && ff == f) fork else null }
    x.prof.groups.noteSt(g, x.anna.mailbox, GroupContent.st(v.r, PampaCrypto.random(32)))
    x.server.now += minute
    x.prof.groups.sync()
    assertTrue(integrity(x.prof, g).any { it.what == ChatWire.GroupIntegrity.FORKED })
    val lastF = q.queues.getValue(f).last
    val lastFork = q.queues.getValue(fork).last
    repeat(3) {
      x.server.now += day
      x.prof.groups.sync()
      GroupMara.driveNow(x.prof.groups, g)
    }
    assertEquals("niente sulla fila", lastF, q.queues.getValue(f).last)
    assertEquals("niente sulla copia", lastFork, q.queues.getValue(fork).last)
    assertEquals(GestureOutcome(GestureOutcome.PENDING), x.prof.groups.outcome(g, id))
  }

  // --- Neon M1 · Gli inviti -----------------------------------------------------------------------------------------

  @Test
  fun `QR scaduto da un contatto - nessuna richiesta`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val dario = BenchPerson(server, "Dario", deviceCount = 1)
    // Dario è già un contatto di Prof: la richiesta viaggerebbe col gettone di consegna, non con quello del QR.
    prof.client.request(prof.client.lookup(dario.code), "Ciao Dario")
    dario.client.accept(dario.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    prof.client.pickup()
    dario.client.pickup()
    val g = benchGroup(prof)
    val qr = prof.groups.qr(g)
    server.now += 2 * day
    dario.groups.join(qr)
    repeat(2) { sync(prof, dario) }
    assertEquals(emptyList<GroupRequestView>(), prof.groups.requests(g))
    assertFalse(g in dario.groups.groups())
  }

  // --- Sol, minore 2 · Le uscite da completare ----------------------------------------------------------------------

  @Test
  fun `leaveAll senza rete - conta i gruppi distinti con l'uscita in coda`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    benchGroup(prof, bruno, name = "Gita")
    benchGroup(prof, bruno, name = "Cena")
    assertEquals(2, bruno.groups.groups().size)
    // Senza rete i due `esco` restano in coda: Mail deve dire «i tuoi 2 gruppi», non 1.
    server.offline = true
    assertEquals(2, bruno.groups.leaveAll(timeoutMs = 0))
    // Con la rete le due uscite partono, e non resta niente.
    server.offline = false
    bruno.groups.flush()
    assertEquals(0, bruno.groups.leaveAll(timeoutMs = 0))
  }
}
