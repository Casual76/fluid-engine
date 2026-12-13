package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R38 · E-123 (Pampa Archive). `enqueue` con l'id di un trasferimento non riuscito, in conflitto o da controllare: di
 * serie resta com'e' (come la R37), con `replaceFailed = true` si sostituisce e riparte da capo.
 */
class R38E123ReplaceFailedTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val body = Random(123).nextBytes(32 * 1024)
  private val requests = CopyOnWriteArrayList<RecordedRequest>()
  private val opened = ArrayList<FluidTransfers>()

  @Before fun setUp() {
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        requests += request
        return if (request.path == "/manca") MockResponse().setResponseCode(404) else MockResponse().setBody(Buffer().write(body))
      }
    }
    server.start()
    folder = Files.createTempDirectory("e123").toFile()
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun queue(store: FluidTransferStore = InMemoryFluidTransferStore()): FluidTransfers = FluidTransfers(
    store = store,
    conditions = { FluidConditions(online = true, connected = true) },
    config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
    dispatcher = Dispatchers.IO,
    conditionChanges = null,
  ).also(opened::add)

  private fun request(path: String, wifiOnly: Boolean = false) = FluidTransferRequest.download(
    url = server.url(path).toString(), target = File(folder, "convertitore.bin"), title = "Convertitore", id = "conv",
    wifiOnly = wifiOnly,
  )

  @Test fun `di serie un non riuscito resta com'e'`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request("/manca"))
    transfers.settle()
    transfers.runQueue()
    assertEquals(FluidTransferState.Failed, transfers.item("conv")!!.state)
    transfers.enqueue(request("/giusto"))
    transfers.settle()
    transfers.runQueue()
    val item = transfers.item("conv")!!
    assertEquals(FluidTransferState.Failed, item.state)
    assertEquals(FluidTransferFailure.NotFound, item.failure?.kind)
    assertEquals("nessun giro nuovo: il server ha visto solo il primo", 1, requests.size)
  }

  @Test fun `con replaceFailed un non riuscito si sostituisce e riparte da capo`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request("/manca"))
    transfers.settle()
    transfers.runQueue()
    assertEquals(FluidTransferState.Failed, transfers.item("conv")!!.state)
    // Un file a meta' del tentativo di prima: si toglie.
    val part = FluidTransfers.partFile(request("/manca"))
    part.writeBytes(ByteArray(100))
    transfers.enqueue(request("/giusto", wifiOnly = false), replaceFailed = true)
    transfers.settle()
    val queued = transfers.item("conv")!!
    assertEquals(FluidTransferState.Queued, queued.state)
    assertNull(queued.failure)
    assertEquals(0, queued.attempts)
    assertFalse(part.exists())
    transfers.runQueue()
    assertEquals(FluidTransferState.Completed, transfers.item("conv")!!.state)
    assertEquals("/giusto", requests.last().path)
    assertTrue(File(folder, "convertitore.bin").readBytes().contentEquals(body))
  }

  @Test fun `con replaceFailed anche Conflict e Review si sostituiscono, di serie no`() = runBlocking {
    for (state in listOf(FluidTransferState.Conflict, FluidTransferState.Review)) {
      val store = InMemoryFluidTransferStore()
      store.save(FluidTransferRecord(request("/manca"), state = state, failure = FluidTransferFailure.conflict("c'e' gia'"), createdAtMillis = 1L))
      val transfers = queue(store)
      transfers.enqueue(request("/giusto"))
      transfers.settle()
      assertEquals(state, transfers.item("conv")!!.state)
      transfers.enqueue(request("/giusto"), replaceFailed = true)
      transfers.settle()
      assertEquals(FluidTransferState.Queued, transfers.item("conv")!!.state)
      assertNull(transfers.item("conv")!!.failure)
      transfers.close()
    }
  }

  @Test fun `con replaceFailed chi e' in coda o in pausa non si tocca`() = runBlocking {
    for (state in listOf(FluidTransferState.Queued, FluidTransferState.Paused, FluidTransferState.Waiting)) {
      val store = InMemoryFluidTransferStore()
      store.save(FluidTransferRecord(request("/manca"), state = state, createdAtMillis = 1L))
      val transfers = queue(store)
      transfers.enqueue(request("/giusto", wifiOnly = true), replaceFailed = true)
      transfers.settle()
      val item = transfers.item("conv")!!
      assertEquals(state, item.state)
      assertFalse("la richiesta di prima resta", item.wifiOnly)
      transfers.close()
    }
  }

  @Test fun `un finito si sostituisce come sempre`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request("/giusto"))
    transfers.settle()
    transfers.runQueue()
    assertEquals(FluidTransferState.Completed, transfers.item("conv")!!.state)
    transfers.enqueue(request("/giusto", wifiOnly = true))
    transfers.settle()
    assertEquals(FluidTransferState.Queued, transfers.item("conv")!!.state)
    assertTrue(transfers.item("conv")!!.wifiOnly)
  }

  @Test fun `la firma della R37 di enqueue resta, e quella nuova ha replaceFailed in coda`() {
    val type = FluidTransfers::class.java
    val old = type.getMethod("enqueue", FluidTransferRequest::class.java)
    assertEquals(String::class.java, old.returnType)
    type.getMethod("enqueue", FluidTransferRequest::class.java, Boolean::class.javaPrimitiveType)
    val defaults = type.declaredMethods.filter { it.name == "enqueue\$default" }.map { it.parameterTypes.toList() }
    assertTrue(defaults.toString(), defaults.any { it.size == 5 && it[2] == Boolean::class.javaPrimitiveType })
  }
}
