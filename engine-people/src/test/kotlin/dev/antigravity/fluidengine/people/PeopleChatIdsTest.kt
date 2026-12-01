package dev.antigravity.fluidengine.people

import dev.antigravity.fluidengine.account.crypto.PampaChatIds
import dev.antigravity.fluidengine.account.crypto.PampaCrypto
import dev.antigravity.fluidengine.account.crypto.PampaEnvelope
import dev.antigravity.fluidengine.account.crypto.PampaLabels
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.PersonCode
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class PeopleChatIdsTest {
  @Test
  fun `due dispositivi e un ripristino di persona e rubrica ritrovano gli stessi id`() = runBlocking {
    val server = FakePeopleServer()
    val ada = BenchPerson(server, "Ada")
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val root = befriend(ada, bruno).card.root
    val ids = PeopleChatIds(ada.client)
    val group = ada.client.createGroup("Amici")
    val first = snapshot(ids, root, group.id)
    val account = ada.account.id
    val copy = ada.first.persona.exportSealed(account, 1, ada.kPersona, 2)
    val copyPlain = PampaEnvelope.parseField(copy).open(
      ada.kPersona, PampaLabels.recordAad(account, PersonaStore.STORE_PACKAGE, "persona", "chiavi", 2),
    )
    val copyState = Json.parseToJsonElement(copyPlain.decodeToString()).jsonObject.getValue("state").jsonObject
    assertFalse(copyState.containsKey("chatIdSecret"))

    val kRubrica = PampaCrypto.random(32)
    val rubrica = ada.client.exportRubrica(account, 1, kRubrica, 1)
    val tablet = ada.device(1)
    val fresh = BenchDevice(ada, ada.account.addDevice())
    fresh.persona.importSealed(account, copy, 2) { ada.kPersona }
    for (device in listOf(tablet, fresh)) {
      device.client.importRubrica(account, rubrica, 1) { kRubrica }
      val otherIds = PeopleChatIds(device.client)
      val restored = requireNotNull(device.client.contact(bruno.code))
      assertEquals(first, snapshot(otherIds, restored.card.root, group.id))
      assertEquals(restored, otherIds.personForPid(first.pid))
    }

    val salt = ada.client.state.appSalt
    ada.first.stateStore.wipe()
    assertNotEquals(salt, ada.client.state.appSalt)
    assertEquals(first, snapshot(ids, root, group.id))
    assertNull(ids.personForPid(first.pid))
    ada.client.importRubrica(account, rubrica, 1) { kRubrica }
    assertEquals(bruno.mailbox, ids.personForPid(first.pid)?.card?.mailbox)
    assertEquals(first, snapshot(ids, requireNotNull(ada.client.contact(bruno.code)).card.root, group.id))
  }

  @Test
  fun `rinnovo nome nuovo e riaggiunta conservano gli id ma la riaggiunta cambia filo`() = runBlocking {
    val server = FakePeopleServer()
    val ada = BenchPerson(server, "Ada", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val contact = befriend(ada, bruno)
    val root = contact.card.root
    val ids = PeopleChatIds(ada.client)
    val before = snapshot(ids, root, GROUP)
    assertEquals(before.directCid, ids.directCidForChatId(contact.chatId))

    ada.first.persona.rename("Ada L.")
    ada.first.persona.rotateWork()
    bruno.first.persona.rotateWork()
    bruno.client.publish()
    server.now += 1_000
    ada.client.remove(bruno.code)
    assertNull(ids.directCidForChatId(contact.chatId))
    server.now += 1_000
    val readded = befriend(ada, bruno)
    assertNotEquals(contact.chatId, readded.chatId)
    assertNotEquals(contact.card.work, readded.card.work)
    val reloaded = PeopleChatIds(reopen(ada.first))
    assertEquals(before, snapshot(reloaded, readded.card.root, GROUP))
    assertEquals(before.directCid, reloaded.directCidForChatId(readded.chatId))
    assertEquals(bruno.mailbox, reloaded.personForPid(before.pid)?.card?.mailbox)
  }

  @Test
  fun `la nuova radice di Ricomincia e un altro account separano tutti gli id`() {
    val server = FakePeopleServer()
    val ada = BenchPerson(server, "Ada", deviceCount = 1)
    val bruno = BenchPerson(server, "Bruno", deviceCount = 1)
    val root = BenchPerson(server, "Carla", deviceCount = 1).client.identity().card.root
    val ids = PeopleChatIds(ada.client)
    val old = snapshot(ids, root, GROUP)
    val other = snapshot(PeopleChatIds(bruno.client), root, GROUP)
    assertDifferent(old, other)

    val interrupted = File(ada.first.dir, "persona-lavoro.bin123.nuovo")
    File(ada.first.dir, "persona-lavoro.bin").copyTo(interrupted)
    ada.first.persona.wipe()
    assertFalse(interrupted.exists())
    ada.first.stateStore.wipe()
    ada.first.persona.create("Ada")
    assertDifferent(old, snapshot(ids, root, GROUP))
  }

  @Test
  fun `in classe consegna gli id si leggono senza aprire la radice dopo il primo sblocco`() {
    val ada = BenchPerson(FakePeopleServer(), "Ada", deviceCount = 1)
    val first = ada.first
    val before = PeopleChatIds(ada.client).persona()
    val reads = first.vault.rootOpens
    val afterBoot = PeopleChatIds(reopen(first))
    first.vault.allLocked = true
    assertThrows(PersonLockedException::class.java) { afterBoot.persona() }
    first.vault.allLocked = false
    first.vault.motherLocked = true
    assertEquals(before, afterBoot.persona())
    assertEquals(reads, first.vault.rootOpens)
  }

  @Test
  fun `una collisione del codice breve lascia distinti pid e cid`() {
    // Solo ingressi pubblici sintetici della formula del codice: non sono schede o credenziali.
    val a = hex("2387c126853dcde69db394827a6296abd1cae8db3888b408ff3eecd4689033fb")
    val b = hex("6e79dc735c18c0e34aab4346a25e994cfce343e473f40b0de9d48c4c65cef574")
    val ids = PeopleChatIds(BenchPerson(FakePeopleServer(), "Ada", deviceCount = 1).client)
    assertEquals(PersonCode.of(a), PersonCode.of(b))
    assertNotEquals(ids.pid(a), ids.pid(b))
    assertNotEquals(ids.directCid(a), ids.directCid(b))
  }

  private data class Snapshot(
    val persona: String, val pid: String, val directCid: String, val groupCid: String, val descriptorKey: String,
  )

  private fun snapshot(ids: PeopleChatIds, root: ByteArray, group: String): Snapshot = Snapshot(
    ids.persona(), ids.pid(root), ids.directCid(root), ids.groupCid(group),
    ids.serviceKey(PampaChatIds.SEAL_DESCRIPTOR).toHex(),
  )

  private fun assertDifferent(a: Snapshot, b: Snapshot) {
    assertNotEquals(a.persona, b.persona)
    assertNotEquals(a.pid, b.pid)
    assertNotEquals(a.directCid, b.directCid)
    assertNotEquals(a.groupCid, b.groupCid)
    assertNotEquals(a.descriptorKey, b.descriptorKey)
  }

  private suspend fun befriend(a: BenchPerson, b: BenchPerson): Contact {
    a.client.request(a.client.lookup(b.code), "Ciao")
    b.client.accept(b.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
    a.client.pickup()
    return requireNotNull(a.client.contact(b.code))
  }

  private fun reopen(device: BenchDevice): PeopleClient = PeopleClient(
    PersonaStore(device.dir, device.vault),
    PeopleStateStore(File(device.dir, "persone.bin"), device.vault),
    PeopleApi(device.device.http, device.device.auth),
  )

  private companion object {
    const val GROUP = "QEFCQ0RFRkdISUpLTE1OTw"
  }
}
