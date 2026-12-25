package dev.antigravity.fluidengine.transfer

import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R39.5 · T9: «Annulla» e `remove` non devono mai perdersi se il trasferimento entra in `active` tra il
 * controllo iniziale e il comando in coda, se la coroutine viene annullata dopo `cancel`, o sul ramo `416`
 * prima della rinomina. `remove` non deve bloccare il canale dei comandi ne' togliere un file gia' completo;
 * dopo la rinomina definitiva il file resta completo e lo stato dice `Completed`.
 */
class R395T9CancelTransferTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val content = ByteArray(128 * 1024) { (it * 31).toByte() }
  private val opened = ArrayList<FluidTransfers>()

  @Before fun setUp() {
    server = MockWebServer()
    server.start()
    folder = Files.createTempDirectory("t9-cancel").toFile()
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun download(id: String = "apk", chargingOnly: Boolean = false, sha: String? = null) =
    FluidTransferRequest.download(
      url = server.url("/$id.apk").toString(),
      target = File(folder, "$id.apk"),
      title = "App $id",
      id = id,
      chargingOnly = chargingOnly,
      sha256 = sha,
    )

  /** Store in memoria che sospende una sola volta il consumatore dei comandi quando salva `blocker`. */
  private class BlockingStore(
    private val delegate: InMemoryFluidTransferStore = InMemoryFluidTransferStore(),
  ) : FluidTransferStore {
    val blockerEntered = CountDownLatch(1)
    val releaseBlocker = CountDownLatch(1)
    private val blockedOnce = AtomicBoolean(false)

    override fun load(): List<FluidTransferRecord> = delegate.load()
    override fun delete(id: String) = delegate.delete(id)
    override fun save(record: FluidTransferRecord) {
      if (record.id == "blocker" && blockedOnce.compareAndSet(false, true)) {
        blockerEntered.countDown()
        assertTrue("releaseBlocker non arrivato", releaseBlocker.await(10, TimeUnit.SECONDS))
      }
      delegate.save(record)
    }
  }

  private fun queue(
    store: FluidTransferStore = InMemoryFluidTransferStore(),
    authorizer: FluidTransferAuthorizer = FluidTransferAuthorizer.None,
    wall: () -> Long = AtomicLong(1_000L).let { clock -> { clock.incrementAndGet() } },
  ): FluidTransfers =
    FluidTransfers(
      store = store,
      conditions = { FluidConditions(online = true, connected = true, charging = false) },
      authorizer = authorizer,
      config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
      wall = wall,
      dispatcher = Dispatchers.IO,
      conditionChanges = null,
    ).also(opened::add)

  @Test fun `cancel arrivato mentre il lavoro entra in active ferma davvero il trasferimento`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val store = BlockingStore()
    lateinit var transfers: FluidTransfers
    transfers = queue(
      store = store,
      authorizer = FluidTransferAuthorizer { req ->
        if (req.id == "apk") {
          // Ora "apk" e' sicuramente in active: sblocca il comando cancel accodato prima che partisse.
          store.releaseBlocker.countDown()
          transfers.settle()
        }
        emptyMap()
      },
    )
    val req = download("apk")
    transfers.enqueue(req)
    transfers.settle()

    // Ferma il consumatore dei comandi su "blocker", poi chiama cancel("apk") mentre active["apk"] e' ancora null.
    transfers.enqueue(download("blocker", chargingOnly = true))
    assertTrue(store.blockerEntered.await(10, TimeUnit.SECONDS))
    transfers.cancel("apk")

    val run = async(Dispatchers.IO) { transfers.runQueue() }
    withTimeout(10_000) { run.await() }
    transfers.settle()

    assertEquals(FluidTransferState.Cancelled, transfers.item("apk")?.state)
    assertFalse("un download annullato non deve produrre il file definitivo", req.file.exists())
    assertFalse("il parziale va rimosso", FluidTransfers.partFile(req).exists())
  }

  @Test fun `remove arrivato mentre il lavoro entra in active lo ferma e non blocca il canale dei comandi`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val store = BlockingStore()
    val channelFree = AtomicBoolean(false)
    lateinit var transfers: FluidTransfers
    transfers = queue(
      store = store,
      authorizer = FluidTransferAuthorizer { req ->
        if (req.id == "apk") {
          // Sblocca remove("apk") e cancel("altro") mentre "apk" e' attivo dentro execute.
          store.releaseBlocker.countDown()
          val settled = withTimeoutOrNull(2_000) {
            transfers.settle()
            true
          } ?: false
          channelFree.set(settled)
        }
        emptyMap()
      },
    )
    val req = download("apk")
    transfers.enqueue(req)
    transfers.enqueue(download("altro", chargingOnly = true))
    transfers.settle()

    transfers.enqueue(download("blocker", chargingOnly = true))
    assertTrue(store.blockerEntered.await(10, TimeUnit.SECONDS))
    transfers.remove("apk")
    transfers.cancel("altro")

    val run = async(Dispatchers.IO) { transfers.runQueue() }
    withTimeout(10_000) { run.await() }
    transfers.settle()

    assertTrue("remove non deve lasciare il canale dei comandi bloccato ad aspettare", channelFree.get())
    assertNull("apk deve risultare rimosso dalla coda", transfers.item("apk"))
    assertEquals(FluidTransferState.Cancelled, transfers.item("altro")?.state)
    assertFalse("il file definitivo di un download rimosso non deve essere creato", req.file.exists())
    assertFalse("il parziale va rimosso", FluidTransfers.partFile(req).exists())
  }

  @Test fun `CancellationException dopo cancel conserva Cancelled e non fa ripartire il lavoro`() = runBlocking {
    val requests = AtomicInteger()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        requests.incrementAndGet()
        return MockResponse().setResponseCode(200).setBody(Buffer().write(content))
      }
    }
    val store = InMemoryFluidTransferStore()
    val transfers = queue(store = store)
    val req = download("apk")
    transfers.enqueue(req)
    transfers.settle()

    val thrown = runCatching {
      transfers.runQueue {
        transfers.cancel("apk")
        transfers.settle()
        throw CancellationException("worker fermato dal sistema")
      }
    }.exceptionOrNull()
    assertTrue("attesa CancellationException, avuto $thrown", thrown is CancellationException)
    transfers.settle()

    assertEquals(FluidTransferState.Cancelled, transfers.item("apk")?.state)
    assertEquals(FluidTransferState.Cancelled, store.load().single { it.id == "apk" }.state)
    assertFalse("il parziale va tolto anche su CancellationException dopo cancel", FluidTransfers.partFile(req).exists())
    assertFalse("il file definitivo non deve esistere", req.file.exists())

    // Alla riapertura su stesso store il lavoro annullato non deve ripartire.
    val reopened = queue(store = store)
    reopened.settle()
    reopened.runQueue()
    assertEquals(FluidTransferState.Cancelled, reopened.item("apk")?.state)
    assertEquals("nessuna seconda richiesta dopo riapertura", 1, requests.get())
    assertFalse(req.file.exists())
  }

  @Test fun `cancel arrivato sul ramo 416 impedisce la pubblicazione del file definitivo`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(416)
    }
    val req = download("apk")
    val part = FluidTransfers.partFile(req)
    part.writeBytes(content)
    val store = InMemoryFluidTransferStore().apply {
      save(
        FluidTransferRecord(
          request = req,
          state = FluidTransferState.Queued,
          bytesDone = content.size.toLong(),
          bytesTotal = content.size.toLong(),
          createdAtMillis = 1L,
          updatedAtMillis = 1L,
        ),
      )
    }
    lateinit var transfers: FluidTransfers
    transfers = queue(
      store = store,
      authorizer = FluidTransferAuthorizer {
        transfers.cancel("apk")
        transfers.settle()
        emptyMap()
      },
    )
    transfers.settle()
    withTimeout(10_000) { transfers.runQueue() }
    transfers.settle()

    assertEquals(FluidTransferState.Cancelled, transfers.item("apk")?.state)
    assertFalse("il ramo 416 non deve pubblicare il file dopo cancel", req.file.exists())
    assertFalse("il parziale va rimosso", part.exists())
  }

  @Test fun `cancel e remove dopo la rinomina definitiva conservano il file completo`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val req = download("apk")
    val clock = AtomicLong(1_000L)
    val cancelledAfterRename = AtomicBoolean(false)
    lateinit var transfers: FluidTransfers
    transfers = queue(
      wall = {
        val now = clock.incrementAndGet()
        if (req.file.exists() && cancelledAfterRename.compareAndSet(false, true)) {
          transfers.cancel("apk")
        }
        now
      },
    )
    transfers.enqueue(req)
    transfers.settle()
    withTimeout(10_000) { transfers.runQueue() }
    transfers.settle()

    assertTrue("cancel dopo la rinomina doveva essere scattato", cancelledAfterRename.get())
    assertEquals(FluidTransferState.Completed, transfers.item("apk")?.state)
    assertTrue("il file gia' completo non va mai tolto", req.file.exists())
    assertArrayEquals(content, req.file.readBytes())

    transfers.remove("apk")
    transfers.settle()
    assertNull(transfers.item("apk"))
    assertTrue("remove su un file gia' completo non deve cancellare il file", req.file.exists())
    assertArrayEquals(content, req.file.readBytes())
  }

  @Test fun `cancel arrivato durante la verifica sha256 su 200 e su 416 impedisce la rinomina definitiva`() = runBlocking {
    val sha = FluidTransfers.sha256Of(File(folder, "ref.bin").apply { writeBytes(content) })

    // Caso 200: tutti i byte arrivati, cancel scatta mentre gira sha256Of(part).
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val req200 = download("apk-200", sha = sha)
    val transfers200 = queue()
    transfers200.hashFile = { file ->
      transfers200.cancel("apk-200")
      runBlocking { transfers200.settle() }
      FluidTransfers.sha256Of(file)
    }
    transfers200.enqueue(req200)
    transfers200.settle()
    withTimeout(10_000) { transfers200.runQueue() }
    transfers200.settle()
    assertEquals(FluidTransferState.Cancelled, transfers200.item("apk-200")?.state)
    assertFalse("cancel durante sha256 su 200 non deve pubblicare il file", req200.file.exists())
    assertFalse(FluidTransfers.partFile(req200).exists())

    // Caso 416: il server risponde davvero 416, cancel scatta durante sha256Of(part) dentro finishDownload.
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(416)
    }
    val req416 = download("apk-416", sha = sha)
    val part416 = FluidTransfers.partFile(req416)
    part416.writeBytes(content)
    val store416 = InMemoryFluidTransferStore().apply {
      save(
        FluidTransferRecord(
          request = req416,
          state = FluidTransferState.Queued,
          bytesDone = content.size.toLong(),
          bytesTotal = content.size.toLong(),
          createdAtMillis = 1L,
          updatedAtMillis = 1L,
        ),
      )
    }
    val transfers416 = queue(store = store416)
    transfers416.hashFile = { file ->
      transfers416.cancel("apk-416")
      runBlocking { transfers416.settle() }
      FluidTransfers.sha256Of(file)
    }
    transfers416.settle()
    withTimeout(10_000) { transfers416.runQueue() }
    transfers416.settle()
    assertEquals(FluidTransferState.Cancelled, transfers416.item("apk-416")?.state)
    assertFalse("cancel durante sha256 su 416 non deve pubblicare il file", req416.file.exists())
    assertFalse(part416.exists())
  }

  @Test fun `cancel arrivato dopo pause sullo stesso lavoro in chiusura vince e cancella il parziale`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val req = download("apk")
    val transfers = queue()
    transfers.enqueue(req)
    transfers.settle()
    val fired = AtomicBoolean(false)
    withTimeout(10_000) {
      transfers.runQueue {
        if (fired.compareAndSet(false, true)) {
          transfers.pause("apk")
          transfers.cancel("apk")
          transfers.settle()
        }
      }
    }
    transfers.settle()

    assertEquals(FluidTransferState.Cancelled, transfers.item("apk")?.state)
    assertFalse(req.file.exists())
    assertFalse(FluidTransfers.partFile(req).exists())
  }

  @Test fun `remove subito dopo la rinomina definitiva non cancella il file completo`() = runBlocking {
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setResponseCode(200).setBody(Buffer().write(content))
    }
    val req = download("apk")
    val clock = AtomicLong(1_000L)
    val removedAfterRename = AtomicBoolean(false)
    lateinit var transfers: FluidTransfers
    transfers = queue(
      wall = {
        val now = clock.incrementAndGet()
        if (req.file.exists() && removedAfterRename.compareAndSet(false, true)) {
          transfers.remove("apk")
        }
        now
      },
    )
    transfers.enqueue(req)
    transfers.settle()
    withTimeout(10_000) { transfers.runQueue() }
    transfers.settle()

    assertTrue(removedAfterRename.get())
    assertNull(transfers.item("apk"))
    assertTrue("il file gia' rinominato non deve mai essere eliminato da remove", req.file.exists())
    assertArrayEquals(content, req.file.readBytes())
  }
}
