package dev.antigravity.fluidengine.transfer

import android.app.Application
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** L'app delle prove del servizio: tiene la coda (in memoria, con WorkManager e la rete sempre presente). */
class UserJobTestApp : Application(), FluidTransferHost {
  override val fluidTransfers: FluidTransfers by lazy {
    FluidTransfers(
      store = InMemoryFluidTransferStore(),
      scheduler = FluidTransferWork.scheduler(this),
      conditions = { FluidConditions(online = true, connected = true) },
      config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
      dispatcher = Dispatchers.IO,
      conditionChanges = null,
    )
  }
}

/**
 * R38 · pacchetto 10 dopo la revisione · R7: il servizio del lavoro avviato dall'utente. Fermato dalla persona (Gestione
 * attivita', `STOP_REASON_USER`) lo scaricamento resta in pausa e non torna a WorkManager; fermato dal sistema (la rete)
 * il resto torna a WorkManager.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = UserJobTestApp::class)
class R38P10UserJobServiceTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private lateinit var server: MockWebServer
  private val body = Random(7).nextBytes(2 * 1024 * 1024)

  @Before fun setUp() {
    WorkManagerTestInitHelper.initializeTestWorkManager(
      context,
      Configuration.Builder().setExecutor(SynchronousExecutor()).setMinimumLoggingLevel(android.util.Log.ERROR).build(),
    )
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      // Lento: 16 KiB ogni 50 ms, cosi' il lavoro e' ancora in corso quando si ferma.
      override fun dispatch(request: RecordedRequest): MockResponse =
        MockResponse().setBody(Buffer().write(body)).throttleBody(16 * 1024, 50, TimeUnit.MILLISECONDS)
    }
    server.start()
  }

  @After fun tearDown() {
    (context as UserJobTestApp).fluidTransfers.close()
    server.shutdown()
  }

  /** Un `JobParameters` come lo darebbe il sistema (costruttore nascosto, riempito per tipo). */
  private fun params(): JobParameters {
    val constructor = JobParameters::class.java.declaredConstructors.maxByOrNull { it.parameterCount }!!
    constructor.isAccessible = true
    val args = Array<Any?>(constructor.parameterCount) { i ->
      when (constructor.parameterTypes[i]) {
        Int::class.javaPrimitiveType -> FluidTransferUserJobs.JobId
        Boolean::class.javaPrimitiveType -> true
        Long::class.javaPrimitiveType -> 0L
        else -> null
      }
    }
    return constructor.newInstance(*args) as JobParameters
  }

  private fun JobParameters.withStopReason(reason: Int): JobParameters = also {
    val field = JobParameters::class.java.getDeclaredField("mStopReason")
    field.isAccessible = true
    field.setInt(this, reason)
  }

  private fun waitFor(what: String, timeoutMillis: Long = 10_000, check: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (System.currentTimeMillis() < deadline) {
      if (check()) return
      Thread.sleep(20)
    }
    error("non arrivato: $what")
  }

  private fun startRunning(vararg ids: String = arrayOf("nano")): Pair<FluidTransferJobService, JobParameters> {
    val transfers = (context as UserJobTestApp).fluidTransfers
    for (id in ids) {
      val request = FluidTransferRequest.download(server.url("/$id.bin").toString(), File(context.filesDir, "$id.bin"), "File $id", id = id)
      transfers.enqueue(request)
    }
    kotlinx.coroutines.runBlocking { transfers.settle() }
    // Dal tocco: il lavoro va nel JobScheduler e il giro di WorkManager si toglie.
    assertTrue(FluidTransferUserJobs.start(context, estimatedBytes = body.size.toLong() * ids.size))
    val service = Robolectric.setupService(FluidTransferJobService::class.java)
    val params = params()
    assertTrue(service.onStartJob(params))
    val first = ids.first()
    waitFor("in corso") { transfers.item(first)?.state == FluidTransferState.Running && (transfers.item(first)?.bytesDone ?: 0L) > 0L }
    return service to params
  }

  /** Il sistema toglie dal JobScheduler il lavoro fermato (Robolectric non lo fa da se'). */
  private fun dropJob() = context.getSystemService(JobScheduler::class.java).cancel(FluidTransferUserJobs.JobId)

  private fun allWorkIds(): Set<java.util.UUID> =
    WorkManager.getInstance(context).getWorkInfosForUniqueWork(FluidTransferWork.UniqueName).get().map { it.id }.toSet()

  private fun pendingWork(): List<WorkInfo> =
    WorkManager.getInstance(context).getWorkInfosForUniqueWork(FluidTransferWork.UniqueName).get()
      .filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }

  @Test fun `fermato dalla persona resta in pausa e non torna a WorkManager`() {
    val transfers = (context as UserJobTestApp).fluidTransfers
    val (service, params) = startRunning()
    dropJob()
    assertEquals(false, service.onStopJob(params.withStopReason(JobParameters.STOP_REASON_USER)))
    waitFor("in pausa") { transfers.item("nano")?.state == FluidTransferState.Paused }
    Thread.sleep(300)
    assertEquals(FluidTransferState.Paused, transfers.item("nano")!!.state)
    assertTrue("nessun giro di WorkManager: ${pendingWork()}", pendingWork().isEmpty())
    // L'app lo riavvia: riprende (e la coda torna a chiedere i giri).
    transfers.resume("nano")
    waitFor("di nuovo in coda") { transfers.item("nano")?.state == FluidTransferState.Queued }
    waitFor("un giro chiesto") { pendingWork().isNotEmpty() }
  }

  @Test fun `fermato dal sistema il resto torna a WorkManager`() {
    val transfers = (context as UserJobTestApp).fluidTransfers
    val (service, params) = startRunning()
    // Su Android reale il JobScheduler toglie il lavoro solo dopo che onStopJob ha restituito false (IPC asincrono):
    // il passaggio a WorkManager deve scattare anche prima di dropJob(), finche' non e' stato chiamato un nuovo start().
    assertEquals(false, service.onStopJob(params.withStopReason(JobParameters.STOP_REASON_CONSTRAINT_CONNECTIVITY)))
    waitFor("di nuovo in coda") { transfers.item("nano")?.state == FluidTransferState.Queued }
    waitFor("un giro di WorkManager", timeoutMillis = 3_000) { pendingWork().isNotEmpty() }
    dropJob()
  }

  /** F1 · R7: su una coda multi-file STOP_REASON_USER pausa tutti i file in blocco senza mai accodare WorkManager. */
  @Test fun `fermato dalla persona con piu' file in coda li pausa tutti senza mai schedulare WorkManager`() {
    val transfers = (context as UserJobTestApp).fluidTransfers
    val ids = arrayOf("f1", "f2", "f3")
    val (service, params) = startRunning(*ids)
    val beforeIds = allWorkIds()
    dropJob()
    assertEquals(false, service.onStopJob(params.withStopReason(JobParameters.STOP_REASON_USER)))
    waitFor("tutti in pausa") { ids.all { transfers.item(it)?.state == FluidTransferState.Paused } }
    Thread.sleep(300)
    for (id in ids) assertEquals(id, FluidTransferState.Paused, transfers.item(id)!!.state)
    assertTrue("nessun giro pendente di WorkManager: ${pendingWork()}", pendingWork().isEmpty())
    assertEquals("nessuna richiesta WorkManager creata durante la pausa", beforeIds, allWorkIds())
  }

  /** F1 · R7: un nuovo start dell'app (STOP_REASON_CANCELLED_BY_APP) e handBack mentre holding e' vero non accodano WorkManager. */
  @Test fun `fermato da un nuovo start dell'app non fa handBack sopra il lavoro attivo`() {
    val transfers = (context as UserJobTestApp).fluidTransfers
    val (service, params) = startRunning("f1", "f2")
    assertTrue(FluidTransferUserJobs.start(context, estimatedBytes = body.size.toLong() * 2))
    val beforeIds = allWorkIds()
    assertEquals(false, service.onStopJob(params.withStopReason(JobParameters.STOP_REASON_CANCELLED_BY_APP)))
    waitFor("f1 torna in coda") { transfers.item("f1")?.state == FluidTransferState.Queued }
    Thread.sleep(300)
    assertTrue(FluidTransferUserJobs.holding(context))
    assertTrue("nessun giro di WorkManager: ${pendingWork()}", pendingWork().isEmpty())
    assertEquals("nessuna richiesta nuova su STOP_REASON_CANCELLED_BY_APP", beforeIds, allWorkIds())
    // Anche handBack chiamato direttamente rispetta holding().
    FluidTransferUserJobs.handBack(context, transfers)
    assertTrue("handBack non schedula mentre holding e' vero: ${pendingWork()}", pendingWork().isEmpty())
    assertEquals(beforeIds, allWorkIds())
  }

  /** Alla fine normale del giro un trasferimento in attesa torna comunque a WorkManager. */
  @Test fun `a giro finito normalmente chi aspetta torna a WorkManager`() {
    val transfers = (context as UserJobTestApp).fluidTransfers
    transfers.enqueue(
      FluidTransferRequest.download(
        server.url("/wait.bin").toString(), File(context.filesDir, "wait.bin"), "In carica", id = "wait", chargingOnly = true,
      ),
    )
    kotlinx.coroutines.runBlocking { transfers.settle() }
    assertTrue(FluidTransferUserJobs.start(context, estimatedBytes = 1024L))
    assertTrue(pendingWork().isEmpty())
    val service = Robolectric.setupService(FluidTransferJobService::class.java)
    assertTrue(service.onStartJob(params()))
    waitFor("in attesa") { transfers.item("wait")?.state == FluidTransferState.Waiting }
    waitFor("riaffidato a WorkManager") { pendingWork().isNotEmpty() }
  }
}
