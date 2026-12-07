package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.testing.FakeGroupQueues
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * F8.132 · Gli atti veri del costruttore passano dal server finto attraverso [PeopleApi] e tornano byte per byte: il
 * telefono li rilegge, li controlla, e ne rifà l'impronta anche quando il server ha buttato i pacchetti vecchi.
 */
class GroupQueueServerTest {
  private val server = FakePeopleServer(AT)
  private val world = World("Alessio", "Marco")
  private val alessio = world["Alessio"]
  private val marco = world["Marco"]
  private val apis: Map<Person, PeopleApi> = world.people.associateWith { p ->
    val device = server.newAccount().devices.first()
    PeopleApi(device.http, device.auth).also { api -> runBlocking { api.putCard(PersonCard.sign(p.root, p.name, p.mineral, p.work.public, AT)) } }
  }

  private suspend fun send(by: Person, built: GroupBuilt, op: String = id()): Long {
    server.now += 61_000
    return apis.getValue(by).writeAct(GroupQueueBodies.act(world.f, built.act.r - 1, op, built.admins, built.pa, built.act))
  }

  private suspend fun readAll(by: Person): List<QueuedAct> {
    val out = ArrayList<QueuedAct>()
    var since = 0L
    do {
      val page = apis.getValue(by).readQueue(world.f, since)
      out += page.acts.map { it.toQueuedAct() }
      since = page.acts.lastOrNull()?.r ?: since
    } while (page.more)
    return out
  }

  @Test
  fun `gli atti veri tornano uguali dal server e si controllano, anche coi pacchetti buttati`() = runBlocking {
    val first = world.create()
    val created = apis.getValue(alessio).createQueue(GroupQueueBodies.create(id(), world.n, alessio.mailbox, first.act))
    assertEquals(world.f, created.f)
    assertEquals(1L, created.r)
    val join = world.join(marco)
    assertEquals(2L, send(alessio, join))

    val page = apis.getValue(marco).readQueue(world.f, 0)
    assertFalse(page.admin)
    assertFalse(page.protectedHere)
    val read = page.acts.map { it.toQueuedAct() }
    assertArrayEquals(first.act.print, read[0].print)
    assertArrayEquals(join.act.print, read[1].print)
    val v = GroupChecker.first(read[1], world.group, world.f, marco.reader(), marco.m, alessio.mailbox, alessio.root.publicKey, AT)
    assertTrue("$v", v is GroupVerdict.Valid)

    val built = arrayListOf(first, join)
    repeat(21) { built += world.step(alessio, GroupGesture.Rotate).also { send(alessio, it) } }
    server.now += FakeGroupQueues.PACKET_KEEP + FakeGroupQueues.DAY
    server.queues.alarm()

    val all = readAll(marco)
    assertEquals(built.map { PampaBase64.encode(it.act.print) }, all.map { PampaBase64.encode(it.print) })
    val changes = built.filter { it.act.pk.isNotEmpty() }.map { it.act.r }
    val dropped = changes.dropLast(FakeGroupQueues.KEEP_EPOCHS).toSet()
    assertTrue("$changes", dropped.isNotEmpty())
    for (act in all) {
      val gone = act.r in dropped
      assertTrue("${act.r}", (act.pk + act.out).all { (it.bytes == null) == gone })
    }
    val view = world.views.getValue(marco)
    assertArrayEquals(built.last().act.print, view.print)
  }

  @Test
  fun `una risposta persa - lo stesso op rida lo stesso numero e la fila ha un atto solo`() = runBlocking {
    val first = world.create()
    apis.getValue(alessio).createQueue(GroupQueueBodies.create(id(), world.n, alessio.mailbox, first.act))
    send(alessio, world.join(marco))
    val before = world.views.getValue(marco)
    val rename = world.step(alessio, GroupGesture.Rename("Gita al mare"))
    val op = id()
    server.queues.hostile.loseWrites = 1
    try {
      send(alessio, rename, op)
      fail("la risposta doveva perdersi")
    } catch (_: IOException) {
    }
    assertEquals(3L, send(alessio, rename, op))
    val tail = apis.getValue(marco).readQueue(world.f, 2)
    assertEquals(listOf(3L), tail.acts.map { it.r })
    assertArrayEquals(rename.act.print, tail.acts.single().toQueuedAct().print)
    val v = GroupChecker.check(before, tail.acts.single().toQueuedAct(), marco.reader())
    assertTrue("$v", v is GroupVerdict.Valid)
  }
}
