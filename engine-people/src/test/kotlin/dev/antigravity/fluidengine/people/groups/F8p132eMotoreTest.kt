package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.ChatOutboxGuard
import dev.antigravity.fluidengine.people.benchGroup
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.GroupMara
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8.132e · Sol D1, Neon § 5 · **Il permesso dei gruppi di un lotto si guarda tutto insieme**: in un lotto con le PMX1 di
 * due gruppi, lo `st` di un compagno registrato prima della consegna ferma solo il gruppo che tocca; l'altro parte nello
 * stesso giro.
 */
class F8p132eMotoreTest {
  private val minute = 61_000L
  private val day = 86_400_000L
  private val at = 1_764_000_000_000L

  private suspend fun sync(vararg people: BenchPerson) {
    for (p in people) {
      p.first.client.pickup()
      p.groups.sync()
    }
  }

  private suspend fun look(g: String, vararg people: BenchPerson) {
    for (p in people) p.groups.read(g)
    sync(*people)
  }

  @Test
  fun `due gruppi nello stesso lotto, lo st di un compagno ferma A - la busta di A resta, quella di B parte`() = runBlocking {
    val server = FakePeopleServer()
    val prof = BenchPerson(server, "Prof", deviceCount = 1)
    val anna = BenchPerson(server, "Anna", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val carla = BenchPerson(server, "Carla", deviceCount = 1)
    val a = benchGroup(prof, anna, bruno, carla)
    assertEquals(GestureOutcome(GestureOutcome.DONE), prof.groups.outcome(a, prof.groups.appoint(a, anna.mailbox)))
    sync(anna, bruno, carla, prof)
    val b = benchGroup(anna, bruno, name = "Coppia")
    for (p in listOf(prof, anna, bruno, carla)) GroupMara.noWait(p.groups)
    val awake = listOf(prof, anna, carla)

    // A: Bruno spento mentre Prof cambia due volte la chiave; i pacchetti del primo cambio il server li butta. Bruno
    // rilegge oggi e dopo un giorno: la base (B) da confermare, con la scrittura aperta.
    suspend fun rotate(): Long {
      server.now += minute
      prof.groups.rotate(a)
      repeat(3) { sync(*awake.toTypedArray()) }
      return prof.groups.view(a)!!.r
    }
    val a1 = rotate()
    rotate()
    server.queues.dropPackets(prof.groups.view(a)!!.f!!, a1)
    look(a, bruno)
    server.now += day + minute
    look(a, bruno)
    val v = bruno.groups.view(a)!!
    assertEquals("waiting" to "confirm", v.managing to v.why)
    assertFalse("adesso si scrive in A", v.writingPaused)
    assertFalse("adesso si scrive in B", bruno.groups.view(b)!!.writingPaused)

    bruno.client.groupMessage(a, ChatTypes.messaggio(ChatTypes.newMid(), at, "in A"), flush = false)
    bruno.client.groupMessage(b, ChatTypes.messaggio(ChatTypes.newMid(), at, "in B"), flush = false)
    val toAnna = server.mailboxes[anna.mailbox]?.envelopes?.count { it.from == bruno.mailbox } ?: 0
    // Dentro lo svuotamento, prima della consegna del lotto, la ricezione registra lo `st` di Anna in A.
    bruno.client.chatGuard = ChatOutboxGuard {
      bruno.groups.noteSt(a, anna.mailbox, GroupContent.st(v.r + 1, PampaCrypto.random(32)))
      true
    }
    bruno.groups.flushForWork()
    val outbox = bruno.client.state.outbox
    assertTrue("la busta di A resta in coda", outbox.any { it.group && it.label == "gruppo $a" })
    assertTrue("la busta di B è partita", outbox.none { it.group && it.label == "gruppo $b" })
    assertEquals("ad Anna arriva solo la busta di B", toAnna + 1, server.mailboxes[anna.mailbox]?.envelopes?.count { it.from == bruno.mailbox } ?: 0)
    assertTrue("la scrittura in A è ferma", bruno.groups.view(a)!!.writingPaused)
    assertFalse("in B si scrive", bruno.groups.view(b)!!.writingPaused)
  }
}
