package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.client.PeopleHttp
import dev.antigravity.fluidengine.people.client.PeopleResponse
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeopleOutboxAuthR4Test {
  @Test
  fun directMessageSurvivesExpiredAccess() = checkDelivery(group = false, 401, "unauthorized", retry = true)

  @Test
  fun groupMessageSurvivesExpiredAccess() = checkDelivery(group = true, 401, "unauthorized", retry = true)

  @Test
  fun groupMessageWaitsForReauthentication() = checkDelivery(group = true, 403, "reauth_required", retry = true)

  @Test
  fun directMessageReportsDisconnectedApp() = checkDelivery(group = false, 403, "app_disconnected", retry = false)

  @Test
  fun groupMessageReportsSuspension() = checkDelivery(group = true, 403, "suspended", retry = false)

  private fun checkDelivery(group: Boolean, status: Int, error: String, retry: Boolean) = runBlocking {
    val server = FakePeopleServer()
    val sender = BenchPerson(server, "Ada", deviceCount = 1)
    val recipients = List(if (group) 2 else 1) { BenchPerson(server, "Persona ${it + 1}", deviceCount = 1) }
    val groupId = if (group) {
      val thread = sender.client.createGroup("Gita")
      val invite = sender.client.groupInvite(thread.id)
      recipients.forEach { it.client.joinGroup(invite) }
      sender.client.approve(thread.id, sender.client.pickup().filterIsInstance<PeopleEvent.Join>())
      recipients.forEach { it.client.pickup() }
      thread.id
    } else {
      val recipient = recipients.single()
      sender.client.request(sender.client.lookup(recipient.code), "Ciao")
      recipient.client.accept(recipient.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
      sender.client.pickup()
      null
    }
    val message = "Ci vediamo domani"
    val payload = dev.antigravity.fluidengine.people.crypto.ChatTypes.messaggio(dev.antigravity.fluidengine.people.crypto.ChatTypes.newMid(), 1_764_000_000_000, message)
    server.offline = true
    if (groupId != null) sender.client.groupMessage(groupId, payload)
    else sender.client.sendMessage(recipients.single().code, payload)
    server.offline = false

    val device = sender.first
    val queued = device.stateStore.reload().outbox.toList()
    assertEquals(recipients.size, queued.size)
    val delays = mutableListOf<Long>()
    var blocked = true
    var attempts = 0
    val route = if (group) "/v1/casella/consegne" else "/v1/casella/${recipients.single().mailbox}/buste"
    val http = PeopleHttp { request ->
      if (request.method == "POST" && request.path == route) {
        attempts++
        if (blocked) PeopleResponse(status, buildJsonObject { put("error", error); put("retryAfter", 3) })
        else server.http.execute(request)
      } else {
        server.http.execute(request)
      }
    }
    fun client() = PeopleClient(
      device.persona, device.stateStore, PeopleApi(http, device.device.auth),
      clock = { server.now }, scheduler = OutboxScheduler { delays += it },
    )

    val first = client().flush()
    assertEquals(1, attempts)
    assertEquals(0, first.sent)
    assertFalse(first.offline)
    if (!retry) {
      assertEquals(queued.map { it.label }, first.undeliverable)
      assertEquals(0, first.kept)
      assertTrue(device.stateStore.reload().outbox.isEmpty())
      assertTrue(delays.isEmpty())
      return@runBlocking
    }

    assertEquals("Le buste devono restare in coda dopo $error", queued.size, first.kept)
    assertTrue(first.undeliverable.isEmpty())
    val persisted = device.stateStore.reload().outbox
    assertEquals(queued.map { it.id }, persisted.map { it.id })
    assertEquals(queued.map { it.envelope.toJson(withTo = true) }, persisted.map { it.envelope.toJson(withTo = true) })
    assertEquals(listOf(3_000L), delays)

    blocked = false
    server.now += delays.single()
    val second = client().flush()
    assertEquals(2, attempts)
    assertEquals(queued.size, second.sent)
    assertEquals(0, second.kept)
    assertTrue(second.undeliverable.isEmpty())
    assertTrue(device.stateStore.reload().outbox.isEmpty())
    for (recipient in recipients) {
      val received = recipient.client.pickup().filterIsInstance<PeopleEvent.Message>().single()
      assertEquals(message, received.payload.getValue("text").jsonPrimitive.content)
      assertTrue(recipient.client.pickup().none { it is PeopleEvent.Message })
    }
  }
}
