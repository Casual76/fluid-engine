package dev.antigravity.fluidengine.people.groups

import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleServerException
import dev.antigravity.fluidengine.people.client.QueueRow
import dev.antigravity.fluidengine.people.crypto.Ed25519Key
import dev.antigravity.fluidengine.people.crypto.PeopleDetected
import dev.antigravity.fluidengine.people.crypto.PersonCard
import dev.antigravity.fluidengine.people.crypto.WorkKeys
import dev.antigravity.fluidengine.people.testing.FakeGroupQueues
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Una persona del banco della fila: un account del server finto con la sua scheda pubblicata, e il suo [PeopleApi]. */
internal class QueueUser(val server: FakePeopleServer, name: String, card: Boolean = true) {
  val device = server.newAccount().devices.first()
  val account: String get() = device.account.id
  val api = PeopleApi(device.http, device.auth)
  val mailbox: String = if (!card) id() else {
    val root = Ed25519Key.random()
    val c = PersonCard.sign(root, name, PampaCrypto.random(16), WorkKeys.create(root, 1).public, server.now)
    runBlocking { api.putCard(c) }
    c.mailbox
  }
}

/** I pezzi di un atto finto: il server non li apre, ne conta solo i byte. */
internal fun fakeAct(label: String, pk: Int = 0, out: Int = 0, c: ByteArray = "c-$label".toByteArray()) = buildJsonObject {
  put("c", PampaBase64.encode(c))
  put("tk", PampaBase64.encode("tk-$label".toByteArray()))
  putJsonArray("pk") { repeat(pk) { add(JsonPrimitive(PampaBase64.encode("pk-$label-$it".toByteArray()))) } }
  putJsonArray("out") { repeat(out) { add(JsonPrimitive(PampaBase64.encode("out-$label-$it".toByteArray()))) } }
}

internal fun createBody(op: String, n: ByteArray, creator: String, act: JsonObject) = buildJsonObject {
  put("op", op); put("n", PampaBase64.encode(n))
  putJsonArray("a") { add(JsonPrimitive(creator)) }
  put("pa", creator)
  act.forEach { (k, v) -> put(k, v) }
}

internal fun actBody(f: String, expect: Long, admins: List<String>, pa: String?, act: JsonObject, op: String = id()) = buildJsonObject {
  put("f", f); put("expect", expect); put("op", op)
  putJsonArray("a") { admins.forEach { add(JsonPrimitive(it)) } }
  pa?.let { put("pa", it) }
  act.forEach { (k, v) -> put(k, v) }
}

internal suspend fun refusal(block: suspend () -> Any?): PeopleServerException {
  try {
    block()
  } catch (e: PeopleServerException) {
    return e
  }
  fail("doveva essere rifiutato")
  error("mai")
}

/**
 * F8.132 · La fila del server finto oltre i casi condivisi: i tetti (che i casi di S16 non toccano), le manopole del
 * server ostile, i 500 atti, la lettura che non scrive niente, la sessione prima di tutto, e le righe storte.
 */
class FakeGroupQueuesTest {
  private val server = FakePeopleServer(AT)
  private val alessio = QueueUser(server, "Alessio")
  private val marco = QueueUser(server, "Marco")

  /** Una fila di Alessio, con [admins] dopo il secondo atto (se ce ne sono altri). */
  private suspend fun queue(vararg others: QueueUser): String {
    val created = alessio.api.createQueue(createBody(id(), PampaCrypto.random(16), alessio.mailbox, fakeAct("1", pk = 1)))
    if (others.isNotEmpty()) {
      tick()
      alessio.api.writeAct(actBody(created.f, 1, listOf(alessio.mailbox) + others.map { it.mailbox }, alessio.mailbox, fakeAct("2", pk = 1)))
    }
    return created.f
  }

  private fun tick(ms: Long = 61_000) {
    server.now += ms
  }

  private suspend fun write(by: QueueUser, f: String, admins: List<String>, label: String = id(), op: String = id()): Long {
    val last = alessio.api.readQueue(f, 0xFFFFFFFFL).last
    return by.api.writeAct(actBody(f, last, admins, alessio.mailbox, fakeAct(label), op))
  }

  @Test
  fun `dieci atti al minuto per account, poi rate_limited fino al minuto dopo`() = runBlocking {
    val f = queue()
    repeat(9) { write(alessio, f, listOf(alessio.mailbox)) }
    val e = refusal { write(alessio, f, listOf(alessio.mailbox)) }
    assertEquals(429, e.status)
    assertEquals("rate_limited", e.code)
    assertEquals("account_minute", e.reason)
    assertEquals(60L, e.retryAfterSeconds)
    tick(60_000)
    assertEquals(11L, write(alessio, f, listOf(alessio.mailbox)))
  }

  @Test
  fun `cinquanta atti al giorno per account e gruppo, anche per il protetto`() = runBlocking {
    val f = queue(marco)
    val admins = listOf(alessio.mailbox, marco.mailbox)
    repeat(50) { tick(); write(marco, f, admins) }
    tick()
    val e = refusal { write(marco, f, admins) }
    assertEquals("account_group_day", e.reason)
    assertTrue(e.retryAfterSeconds!! in 1..86_400)
    assertEquals(53L, write(alessio, f, admins))
    repeat(47) { tick(); write(alessio, f, admins) }
    tick()
    assertEquals("account_group_day", refusal { write(alessio, f, admins) }.reason)
    server.now = (server.now / FakeGroupQueues.DAY + 1) * FakeGroupQueues.DAY
    assertEquals(101L, write(marco, f, admins))
  }

  @Test
  fun `duecento atti al giorno per gruppo, e quelli del protetto fuori dal tetto`() = runBlocking {
    val users = (1..5).map { QueueUser(server, "Persona $it") }
    val f = queue(*users.toTypedArray())
    val admins = listOf(alessio.mailbox) + users.map { it.mailbox }
    for (i in 0 until 200) {
      tick(6_100)
      write(users[i % 4], f, admins)
    }
    tick(6_100)
    val e = refusal { write(users[4], f, admins) }
    assertEquals("group_day", e.reason)
    assertEquals(203L, write(alessio, f, admins))
    server.now = (server.now / FakeGroupQueues.DAY + 1) * FakeGroupQueues.DAY
    assertEquals(204L, write(users[4], f, admins))
  }

  @Test
  fun `un op ripetuto e un atto rifiutato non contano nei tetti`() = runBlocking {
    val f = queue()
    val admins = listOf(alessio.mailbox)
    repeat(5) { assertEquals("conflict", refusal { alessio.api.writeAct(actBody(f, 0, admins, alessio.mailbox, fakeAct("vecchio"))) }.code) }
    val op = id()
    val body = actBody(f, 1, admins, alessio.mailbox, fakeAct("2"), op)
    assertEquals(2L, alessio.api.writeAct(body))
    repeat(8) { write(alessio, f, admins) }
    assertEquals("account_minute", refusal { write(alessio, f, admins) }.reason)
    repeat(3) { assertEquals(2L, alessio.api.writeAct(body)) }
  }

  @Test
  fun `file diverse a persone diverse`() = runBlocking {
    val f = queue(marco)
    val admins = listOf(alessio.mailbox, marco.mailbox)
    val fork = server.queues.fork(f)
    server.queues.hostile.redirect = { account, asked -> if (account == marco.account && asked == f) fork else null }
    tick()
    assertEquals(3L, alessio.api.writeAct(actBody(f, 2, admins, alessio.mailbox, fakeAct("di Alessio"))))
    tick()
    assertEquals(2L, marco.api.readQueue(f, 0).last)
    assertEquals(3L, marco.api.writeAct(actBody(f, 2, admins, alessio.mailbox, fakeAct("di Marco"))))
    val seenByAlessio = alessio.api.readQueue(f, 2).acts.single().toQueuedAct()
    val seenByMarco = marco.api.readQueue(f, 2).acts.single().toQueuedAct()
    assertEquals(3L, seenByAlessio.r)
    assertEquals(3L, seenByMarco.r)
    assertFalse(seenByAlessio.print.contentEquals(seenByMarco.print))
  }

  @Test
  fun `atti nascosti o cambiati alla lettura`() = runBlocking {
    val f = queue(marco)
    tick()
    alessio.api.writeAct(actBody(f, 2, listOf(alessio.mailbox, marco.mailbox), alessio.mailbox, fakeAct("3")))
    val honest = marco.api.readQueue(f, 0).acts.map { it.toQueuedAct().print }
    server.queues.hostile.tamperRead = { _, _, acts -> acts.filter { it.r != 2L } }
    val hidden = marco.api.readQueue(f, 0)
    assertEquals(listOf(1L, 3L), hidden.acts.map { it.r })
    assertEquals(3L, hidden.last)
    server.queues.hostile.tamperRead = { _, _, acts -> acts.map { FakeGroupQueues.Act(it.r, "altro".toByteArray(), it.tk, it.pk, it.out, it.at) } }
    val changed = marco.api.readQueue(f, 0).acts.map { it.toQueuedAct().print }
    for (i in 0..2) assertFalse(honest[i].contentEquals(changed[i]))
  }

  @Test
  fun `una risposta persa dopo la scrittura - lo stesso op rida lo stesso numero`() = runBlocking {
    val n = PampaCrypto.random(16)
    val create = createBody(id(), n, alessio.mailbox, fakeAct("1", pk = 1))
    server.queues.hostile.loseWrites = 1
    try {
      alessio.api.createQueue(create)
      fail("la risposta doveva perdersi")
    } catch (_: IOException) {
    }
    val created = alessio.api.createQueue(create)
    assertEquals(GroupQueueIds.created(n), created.f)
    val body = actBody(created.f, 1, listOf(alessio.mailbox), alessio.mailbox, fakeAct("2"))
    server.queues.hostile.loseWrites = 1
    tick()
    try {
      alessio.api.writeAct(body)
      fail("la risposta doveva perdersi")
    } catch (_: IOException) {
    }
    assertEquals(2L, alessio.api.writeAct(body))
    assertEquals(listOf(1L, 2L), alessio.api.readQueue(created.f, 0).acts.map { it.r })
  }

  @Test
  fun `cancellazione anticipata col segno e senza`() = runBlocking {
    val n = PampaCrypto.random(16)
    val f = alessio.api.createQueue(createBody(id(), n, alessio.mailbox, fakeAct("1", pk = 1))).f
    server.queues.erase(f)
    assertEquals("deleted", refusal { alessio.api.readQueue(f, 0) }.code)
    assertEquals("gone", refusal { alessio.api.writeAct(actBody(f, 1, listOf(alessio.mailbox), alessio.mailbox, fakeAct("2"))) }.code)
    assertEquals("gone", refusal { alessio.api.createQueue(createBody(id(), n, alessio.mailbox, fakeAct("1", pk = 1))) }.code)

    val n2 = PampaCrypto.random(16)
    val f2 = alessio.api.createQueue(createBody(id(), n2, alessio.mailbox, fakeAct("1", pk = 1))).f
    tick()
    alessio.api.writeAct(actBody(f2, 1, listOf(alessio.mailbox), alessio.mailbox, fakeAct("2")))
    server.queues.erase(f2, mark = false)
    assertEquals("not_found", refusal { alessio.api.readQueue(f2, 0) }.code)
    tick()
    val again = alessio.api.createQueue(createBody(id(), n2, alessio.mailbox, fakeAct("di nuovo", pk = 1)))
    assertEquals(f2 to 1L, again.f to again.r)
  }

  @Test
  fun `la fila tiene gli ultimi 500 atti`() = runBlocking {
    val f = queue()
    val admins = listOf(alessio.mailbox)
    for (r in 2L..505L) {
      tick(30 * 60_000L)
      assertEquals(r, alessio.api.writeAct(actBody(f, r - 1, admins, alessio.mailbox, fakeAct("$r"))))
    }
    val rs = ArrayList<Long>()
    var since = 0L
    var pages = 0
    do {
      val page = marco.api.readQueue(f, since)
      assertEquals(505L, page.last)
      assertTrue(page.acts.size <= 50)
      rs += page.acts.map { it.r }
      since = page.acts.last().r
      pages++
    } while (page.more)
    assertEquals((6L..505L).toList(), rs)
    assertEquals(10, pages)
  }

  @Test
  fun `i pacchetti oltre i 20 cambi d'epoca si buttano solo 30 giorni dopo il cambio che li supera`() = runBlocking {
    val f = queue()
    val admins = listOf(alessio.mailbox)
    for (r in 2L..22L) {
      tick()
      alessio.api.writeAct(actBody(f, r - 1, admins, alessio.mailbox, fakeAct("$r", pk = 1)))
    }
    val before = alessio.api.readQueue(f, 0).acts.map { it.toQueuedAct().print }
    val secondChange = AT + 61_000
    server.now = secondChange + FakeGroupQueues.PACKET_KEEP - 1
    server.queues.alarm()
    assertTrue(alessio.api.readQueue(f, 0).acts.all { it.pk != null })
    server.now = secondChange + FakeGroupQueues.PACKET_KEEP
    server.queues.alarm()
    val after = alessio.api.readQueue(f, 0).acts
    assertEquals(listOf(1L), after.filter { it.pkHashes != null }.map { it.r })
    assertEquals(before.map(PampaBase64::encode), after.map { PampaBase64.encode(it.toQueuedAct().print) })
  }

  @Test
  fun `leggere non scrive niente`() = runBlocking {
    val open = queue(marco)
    val closed = queue(marco)
    tick()
    alessio.api.writeAct(actBody(closed, 2, emptyList(), null, fakeAct("chiude")))
    val gone = queue()
    server.queues.erase(gone)
    val stranger = QueueUser(server, "Senza scheda", card = false)
    tick()
    val before = server.queues.dump()
    for (who in listOf(alessio, marco, stranger)) {
      for (since in listOf(0L, 1L, 2L, 99L)) {
        who.api.readQueue(open, since)
        who.api.readQueue(closed, since)
        assertEquals("deleted", refusal { who.api.readQueue(gone, since) }.code)
        assertEquals("not_found", refusal { who.api.readQueue(GroupQueueIds.created(PampaCrypto.random(16)), since) }.code)
      }
    }
    assertEquals(before, server.queues.dump())
  }

  @Test
  fun `un account senza scheda non crea, non scrive e legge come estraneo`() = runBlocking {
    val f = queue()
    val stranger = QueueUser(server, "Senza scheda", card = false)
    assertEquals("bad_request", refusal { stranger.api.createQueue(createBody(id(), PampaCrypto.random(16), stranger.mailbox, fakeAct("1", pk = 1))) }.code)
    assertEquals("not_admin", refusal { stranger.api.writeAct(actBody(f, 1, listOf(alessio.mailbox), alessio.mailbox, fakeAct("2"))) }.code)
    val page = stranger.api.readQueue(f, 0)
    assertEquals(1, page.acts.size)
    assertFalse(page.admin)
    assertFalse(page.protectedHere)
  }

  @Test
  fun `la sessione viene prima di tutto, anche dello stesso op`() = runBlocking {
    val f = queue()
    val body = actBody(f, 1, listOf(alessio.mailbox), alessio.mailbox, fakeAct("2"))
    assertEquals(2L, alessio.api.writeAct(body))
    server.revoke(alessio.device)
    val e = refusal { alessio.api.writeAct(body) }
    assertEquals(401, e.status)
    assertEquals("session_revoked", e.code)
  }

  @Test
  fun `f e f primo del server finto sono quelli del telefono`() = runBlocking {
    repeat(5) {
      val n = PampaCrypto.random(16)
      tick()
      assertEquals(GroupQueueIds.created(n), alessio.api.createQueue(createBody(id(), n, alessio.mailbox, fakeAct("1", pk = 1))).f)
    }
    for (pa in listOf(alessio.mailbox, null)) {
      val x = PampaCrypto.random(32)
      val admins = listOf(marco.mailbox, alessio.mailbox, id())
      val body = buildJsonObject {
        put("op", id()); put("x", PampaBase64.encode(x))
        putJsonArray("a") { admins.forEach { add(JsonPrimitive(it)) } }
        pa?.let { put("pa", it) }
        put("r", 41)
        fakeAct("41", pk = 3).forEach { (k, v) -> put(k, v) }
      }
      tick()
      val moved = alessio.api.createQueue(body)
      assertEquals(GroupQueueIds.moved(x, admins, pa), moved.f)
      assertEquals(41L, moved.r)
    }
  }

  @Test
  fun `il server finto non tiene a pa e chi scrive accanto agli atti`() = runBlocking {
    queue(marco)
    val dump = server.queues.dump().lines().filter { it.startsWith(" ") }
    assertEquals(2, dump.size)
    for (line in dump) {
      assertFalse(line, line.contains(alessio.mailbox))
      assertFalse(line, line.contains(marco.mailbox))
      assertFalse(line, line.contains(alessio.account))
    }
  }

  @Test
  fun `le righe storte della lettura sono PeopleDetected`() {
    val ok = PampaBase64.encode(ByteArray(32) { 1 })
    val rows = listOf(
      QueueRow(0, "YQ", "YQ", emptyList(), emptyList(), null, null),
      QueueRow(1, "", "YQ", emptyList(), emptyList(), null, null),
      QueueRow(1, "YQ", "Y!Q", emptyList(), emptyList(), null, null),
      QueueRow(1, "YQ", "YQ", listOf("YQ"), null, null, listOf(ok)),
      QueueRow(1, "YQ", "YQ", null, null, listOf("YQ"), emptyList()),
      QueueRow(1, "YQ", "YQ", null, null, null, null),
    )
    for (row in rows) {
      try {
        row.toQueuedAct()
        fail("riga ${row.r} ${row.c} ${row.tk} accettata")
      } catch (_: PeopleDetected) {
      }
    }
    val good = QueueRow(1, "YQ", "YQ", null, null, listOf(ok), emptyList()).toQueuedAct()
    assertArrayEquals(ByteArray(32) { 1 }, good.pk.single().hash)
    assertEquals(null, good.pk.single().bytes)
  }
}
