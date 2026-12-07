package dev.antigravity.fluidengine.people.chat

import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.antigravity.fluidengine.account.chat.ChatWire
import dev.antigravity.fluidengine.people.BenchPerson
import dev.antigravity.fluidengine.people.PeopleClient
import dev.antigravity.fluidengine.people.PeopleEvent
import dev.antigravity.fluidengine.people.PeopleOutboxWorker
import dev.antigravity.fluidengine.people.PeopleStateStore
import dev.antigravity.fluidengine.people.PeopleWorkTestApp
import dev.antigravity.fluidengine.people.client.PeopleApi
import dev.antigravity.fluidengine.people.crypto.ChatTypes
import dev.antigravity.fluidengine.people.store.AppNotifier
import dev.antigravity.fluidengine.people.store.PeopleChatIds
import dev.antigravity.fluidengine.people.store.PeopleDispatcher
import dev.antigravity.fluidengine.people.store.StoreNotice
import dev.antigravity.fluidengine.people.testing.FakePeopleServer
import dev.antigravity.fluidengine.people.testing.MemoryPersonVault
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F8.126c · **Il lavoro di WorkManager con un cliente senza guardiano** (richiesta-c.md, punto 4): uno Store che dà al
 * lavoro un cliente delle persone non collegato al gestore della Chat non manda niente della Chat, né il messaggio né le
 * spunte (`letta` all'altro, `letta-mia` ai miei dispositivi). Rossa su `f74ece2982` (partivano le spunte).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = PeopleWorkTestApp::class)
class PeopleChatF8126cWorkTest {
  private val server = FakePeopleServer()
  private val dir: File = Files.createTempDirectory("chat-f8126c-lavoro").toFile()
  private val ada = BenchPerson(server, "Ada", deviceCount = 1)
  private val marco = BenchPerson(server, "Marco", deviceCount = 1)

  private val host = object : PeopleChatHost {
    var people: PeopleClient? = null
    override fun signedIn() = ChatSignIn("acc-ada", "ingresso-1")
    override fun people() = people
    override fun installedAt(packageName: String) = 1_000L.takeIf { packageName == MAIL }
    override fun now() = server.now
  }

  private val notifier = object : AppNotifier {
    override fun notifyApp(packageName: String, what: String) = true
    override fun show(notice: StoreNotice) {}
  }

  @Test
  fun `il lavoro con un cliente senza guardiano non manda il messaggio né le spunte`() {
    val context = ApplicationProvider.getApplicationContext<PeopleWorkTestApp>()
    WorkManagerTestInitHelper.initializeTestWorkManager(context)
    runBlocking {
      ada.client.request(ada.client.lookup(marco.code), "Ciao Marco!")
      marco.client.accept(marco.client.pickup().filterIsInstance<PeopleEvent.Request>().single().request)
      ada.client.pickup()
      marco.client.pickup()
      ada.client.pickup()
    }
    val me = ada.client
    host.people = me
    val chat = PeopleChatMethods(host, PeopleChatGrants(File(dir, "chat-permessi.json")), PeopleChatArchive(File(dir, "chat"), MemoryPersonVault()))
    chat.attach(me)
    assertTrue(chat.grant(MAIL))
    fun call(method: String, request: JsonObject) = runBlocking { chat.handle(MAIL, method, request) }
    val g = ((call(ChatWire.HELLO, buildJsonObject { putJsonObject("contract") { put("min", 1); put("max", 1) } })["grant"] as JsonObject)["g"] as JsonPrimitive).content
    val ids = PeopleChatIds(me)
    val root = me.contact(marco.code)!!.card.root
    val cid = ids.directCid(root)
    val pid = ids.pid(root)
    runBlocking { me.flush() }

    // Un messaggio di Marco letto, e uno mio: tre buste della Chat in coda, nessuna ancora partita.
    val mm = ChatTypes.newMid()
    runBlocking { marco.client.sendMessage(ada.code, ChatTypes.messaggio(mm, server.now, "letto")) }
    runBlocking { PeopleDispatcher(me, notifier, { server.now }, chat.sink(me)).dispatch(me.pickup()) }
    val read = call(ChatWire.READ, buildJsonObject {
      put("g", g)
      put("cid", cid)
      putJsonArray("refs") { addJsonObject { put("cid", cid); put("from", pid); put("mid", mm) } }
    })
    assertNull(read["reason"])
    val sent = call(ChatWire.SEND, buildJsonObject {
      put("g", g)
      put("cid", cid)
      put("mid", ChatTypes.newMid())
      putJsonObject("body") { put("text", "fermo") }
    })
    assertEquals(JsonPrimitive("queued"), sent["state"])
    val before = server.mailboxes.values.sumOf { it.envelopes.size }

    // Lo Store sbagliato: il lavoro riceve un cliente nuovo, sullo stesso disco, senza `attach`.
    val bare = PeopleClient(ada.first.persona, PeopleStateStore(File(ada.first.dir, "persone.bin"), ada.first.vault), PeopleApi(ada.first.device.http, ada.first.device.auth), clock = { server.now })
    val queued = bare.state.outbox.size
    assertTrue("in coda il messaggio, la letta e la letta-mia: $queued", queued >= 3)
    context.client = bare
    assertEquals(ListenableWorker.Result.success(), runBlocking { TestListenableWorkerBuilder<PeopleOutboxWorker>(context).build().doWork() })
    assertEquals("niente della Chat parte senza guardiano", before, server.mailboxes.values.sumOf { it.envelopes.size })
    assertEquals(queued, bare.state.outbox.size)
  }

  private companion object {
    const val MAIL = "dev.pampa.mail"
  }
}
