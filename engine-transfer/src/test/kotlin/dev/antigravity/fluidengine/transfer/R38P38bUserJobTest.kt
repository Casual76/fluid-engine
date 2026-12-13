package dev.antigravity.fluidengine.transfer

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · P-38b (rilievo R-21) · Il lavoro di trasferimento avviato dall'utente al posto di `dataSync`, da Android 14: il
 * lavoro nel `JobScheduler` e' «avviato dall'utente», con la rete e il peso; WorkManager si fa da parte mentre c'e', e
 * sotto Android 14 non cambia niente.
 */
@RunWith(RobolectricTestRunner::class)
class R38P38bUserJobTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Before fun setUp() {
    WorkManagerTestInitHelper.initializeTestWorkManager(
      context,
      Configuration.Builder().setExecutor(SynchronousExecutor()).setMinimumLoggingLevel(android.util.Log.ERROR).build(),
    )
  }

  @After fun tearDown() {
    context.getSystemService(JobScheduler::class.java).cancelAll()
  }

  private fun pending(): List<JobInfo> = context.getSystemService(JobScheduler::class.java).allPendingJobs

  @Test @Config(sdk = [34])
  fun `da Android 14 il lavoro e' avviato dall'utente, con la rete e il peso`() {
    // Il giro di WorkManager di prima (in attesa) si toglie: la coda la fa girare il lavoro nuovo.
    FluidTransferWork.schedule(context, FluidTransferPlan(idle = false, runNow = false, unmetered = false, charging = false, delayMillis = 60_000L, replace = true))
    assertTrue(FluidTransferUserJobs.start(context, estimatedBytes = 626_012_124L, unmetered = true))
    val job = pending().single { it.id == FluidTransferUserJobs.JobId }
    assertTrue(job.isUserInitiated)
    assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, job.networkType)
    assertEquals(626_012_124L, job.estimatedNetworkDownloadBytes)
    assertEquals(ComponentName(context, FluidTransferJobService::class.java), job.service)
    assertTrue(FluidTransferUserJobs.holding(context))
    val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(FluidTransferWork.UniqueName).get()
    assertTrue(infos.all { it.state == WorkInfo.State.CANCELLED })
  }

  @Test @Config(sdk = [35])
  fun `mentre il lavoro c'e' la coda non chiede giri a WorkManager, poi si'`() {
    assertTrue(FluidTransferUserJobs.start(context, unmetered = false))
    assertEquals(JobInfo.NETWORK_TYPE_ANY, pending().single().networkType)
    val now = FluidTransferPlan(idle = false, runNow = true, unmetered = false, charging = false, delayMillis = 0L, replace = true)
    FluidTransferWork.scheduler(context).schedule(now)
    assertTrue(WorkManager.getInstance(context).getWorkInfosForUniqueWork(FluidTransferWork.UniqueName).get().isEmpty())
    // Il sistema toglie il lavoro prima che giri: la coda torna a WorkManager, non resta ferma.
    context.getSystemService(JobScheduler::class.java).cancel(FluidTransferUserJobs.JobId)
    FluidTransferWork.scheduler(context).schedule(now)
    assertFalse(FluidTransferUserJobs.holding(context))
    assertEquals(1, WorkManager.getInstance(context).getWorkInfosForUniqueWork(FluidTransferWork.UniqueName).get().size)
  }

  @Test @Config(sdk = [33])
  fun `sotto Android 14 non c'e' e resta WorkManager`() {
    assertFalse(FluidTransferUserJobs.supported())
    assertFalse(FluidTransferUserJobs.start(context, estimatedBytes = 1L))
    assertFalse(FluidTransferUserJobs.holding(context))
    assertTrue(pending().isEmpty())
  }

  @Test @Config(sdk = [35])
  fun `il manifesto dichiara il servizio non esportato e il permesso`() {
    val pm = context.packageManager
    val info = pm.getServiceInfo(ComponentName(context, FluidTransferJobService::class.java), PackageManager.GET_META_DATA)
    assertFalse(info.exported)
    assertEquals("android.permission.BIND_JOB_SERVICE", info.permission)
    val requested = pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toList()
    assertTrue(requested.toString(), "android.permission.RUN_USER_INITIATED_JOBS" in requested)
    assertTrue("dataSync resta per WorkManager", "android.permission.FOREGROUND_SERVICE_DATA_SYNC" in requested)
  }
}
