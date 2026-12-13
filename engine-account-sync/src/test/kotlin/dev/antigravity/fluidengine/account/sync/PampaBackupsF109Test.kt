package dev.antigravity.fluidengine.account.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.backup.BackupFile
import dev.antigravity.fluidengine.account.backup.BackupPackage
import dev.antigravity.fluidengine.account.backup.PampaBackupSource
import dev.antigravity.fluidengine.account.testing.FakePampaServer
import dev.antigravity.fluidengine.account.testing.FakeAccountStore
import dev.antigravity.fluidengine.account.PampaAccountClient
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.9 · E-146 · Il backup per le app: impronta per account ed epoca, numero successivo, `409 backup_order`, `429`, gli
 * esiti come lo Store; il ripristino; il lavoro di ogni giorno; e Q-37, il ripristino con la sincronizzazione accesa.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaBackupsF109Test {
  @get:Rule val tmp = TemporaryFolder()

  private class Source(var text: String = "preferiti: Foto") : PampaBackupSource {
    override val schema = 3
    var restored: BackupPackage? = null
    override suspend fun collect() = listOf(BackupFile("preferiti.json", text.toByteArray()))
    override suspend fun restore(backup: BackupPackage) { restored = backup }
  }

  private inner class Rig(val store: FakeAccountStore = FakeAccountStore()) {
    val server = FakePampaServer(store)
    val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
    val dir: File = tmp.newFolder()
    var clock = 1_795_000_000_000L
    val job = PampaBackupJob(
      store.appPackage, "1.0", { client.token("sync", setOf("sync.backup")) }, { client.appKey(KeyPurpose.BACKUP) }, server, dir, { clock },
    )

    suspend fun signIn(account: String = "acc-A") {
      store.signIn(account)
      client.refresh()
    }
  }

  @Test fun theFirstBackupIsSealedTheSameOneDoesNotLeaveAChangedOneTakesTheNextNumber() = runBlocking {
    val r = Rig()
    r.signIn()
    val source = Source()
    val first = r.job.backUp(source)
    assertTrue("$first", first is PampaBackupOutcome.Uploaded && first.n == 1L)
    val blob = r.server.backups("acc-A", r.store.appPackage).single().bytes
    assertFalse("il server non legge il backup", String(blob, Charsets.ISO_8859_1).contains("Foto"))
    r.clock += 86_400_000
    assertEquals(PampaBackupOutcome.Unchanged, r.job.backUp(source))
    source.text = "preferiti: Foto, Musica"
    val second = r.job.backUp(source)
    assertEquals(2L, (second as PampaBackupOutcome.Uploaded).n)
    assertEquals(listOf(1L, 2L), r.server.backups("acc-A", r.store.appPackage).map { it.n })
  }

  @Test fun theFingerprintIsPerAccountAndEpoch() = runBlocking {
    val r = Rig()
    r.signIn("acc-A")
    val source = Source()
    assertTrue(r.job.backUp(source) is PampaBackupOutcome.Uploaded)
    r.signIn("acc-B")
    assertEquals(1L, (r.job.backUp(source) as PampaBackupOutcome.Uploaded).n)
    r.store.rotate("acc-B")
    val again = r.job.backUp(source)
    assertEquals(2L, (again as PampaBackupOutcome.Uploaded).n)
    assertEquals(2, r.server.backups("acc-B", r.store.appPackage).last().epoch)
  }

  @Test fun backupOrderRereadsTheListAndTriesOnceMore() = runBlocking {
    val r = Rig()
    r.signIn()
    var sneaked = false
    r.server.onBackupUpload = { n ->
      if (!sneaked) {
        sneaked = true
        r.server.putBackup("acc-A", r.store.appPackage, n, 1, ByteArray(40))
      }
    }
    assertEquals(2L, (r.job.backUp(Source()) as PampaBackupOutcome.Uploaded).n)
    r.server.onBackupUpload = { n -> r.server.putBackup("acc-A", r.store.appPackage, n, 1, ByteArray(40)) }
    assertEquals(PampaBackupOutcome.Failed("backup_order"), r.job.backUp(Source("altro")))
  }

  @Test fun tooManyBackupsWaitAsTheServerSays() = runBlocking {
    val r = Rig()
    r.signIn()
    r.server.backupsPerDay = 1
    assertTrue(r.job.backUp(Source()) is PampaBackupOutcome.Uploaded)
    assertEquals(PampaBackupOutcome.RetryLater(3_600_000), r.job.backUp(Source("cambiato")))
  }

  @Test fun theOutcomesFollowTheStore() = runBlocking {
    val r = Rig()
    assertEquals(PampaBackupOutcome.SignedOut, r.job.backUp(Source()))
    r.signIn()
    r.store.e2e = false
    assertEquals(PampaBackupOutcome.NoE2e, r.job.backUp(Source()))
    r.store.e2e = true
    r.store.locked = true
    assertEquals(PampaBackupOutcome.Locked, r.job.backUp(Source()))
    r.store.locked = false
    r.server.offline = true
    assertEquals(PampaBackupOutcome.Offline, r.job.backUp(Source()))
    r.server.offline = false
    r.server.failNext("unavailable")
    assertEquals(PampaBackupOutcome.Offline, r.job.backUp(Source()))
    r.store.installed = false
    r.client.refresh()
    assertEquals(PampaBackupOutcome.NoStore, r.job.backUp(Source()))
  }

  @Test fun restoreGivesTheAppItsFilesAndRefusesWhatIsNotItsOwn() = runBlocking {
    val r = Rig()
    r.signIn("acc-A")
    val source = Source("preferiti: Foto")
    val up = r.job.backUp(source) as PampaBackupOutcome.Uploaded
    val restored = r.job.restore(up.n, source)
    assertEquals(PampaRestoreOutcome.Restored(up.n, 3, r.clock), restored)
    assertArrayEquals("preferiti: Foto".toByteArray(), source.restored!!.file("preferiti.json")!!.bytes)
    assertEquals(PampaRestoreOutcome.NotFound, r.job.restore(9, source))
    // Il backup di A messo fra quelli di B (un server che imbroglia) non si apre con le chiavi di B.
    val blob = r.server.backups("acc-A", r.store.appPackage).single().bytes
    r.signIn("acc-B")
    r.server.putBackup("acc-B", r.store.appPackage, 1, 1, blob)
    source.restored = null
    assertEquals(PampaRestoreOutcome.Failed("unreadable"), r.job.restore(1, source))
    assertNull(source.restored)
  }

  @Test fun restoreWithSyncOnRebornsWhatWasDeletedOnTheOtherPhone() = runBlocking {
    // Q-37 · Il backup ha «Foto»; il tablet la toglie; «Ripristina» la rimette su tutti e due.
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    val tablet = cloud.phone("tablet")
    phone.signIn()
    tablet.signIn()
    val id = phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    tablet.sync.syncAll()
    val source = object : PampaBackupSource {
      override val schema = 1
      override suspend fun collect() = phone.favorites.state.value.records.map { (rid, doc) -> BackupFile(rid, doc.text("nome")!!.toByteArray()) }
      override suspend fun restore(backup: BackupPackage) {
        for (f in backup.files) phone.favorites.restore(f.name) { text("nome", f.bytes.decodeToString()) }
      }
    }
    val job = PampaBackupJob(
      F109Phone.PACKAGE, "1.0", { phone.client.token("sync", setOf("sync.backup")) }, { phone.client.appKey(KeyPurpose.BACKUP) },
      cloud.server, tmp.newFolder(),
    )
    val up = job.backUp(source) as PampaBackupOutcome.Uploaded
    tablet.favorites.delete(id)
    tablet.sync.syncAll()
    phone.sync.syncAll()
    assertTrue(phone.names().isEmpty())

    assertTrue(job.restore(up.n, source) is PampaRestoreOutcome.Restored)
    assertNull(phone.sync.syncAll().failure)
    tablet.sync.syncAll()
    assertEquals(setOf("Foto"), phone.names())
    assertEquals(setOf("Foto"), tablet.names())
  }

  @Test fun theDailyWorkIsOneAndCanBeCancelled() {
    val context: Context = ApplicationProvider.getApplicationContext()
    WorkManagerTestInitHelper.initializeTestWorkManager(context)
    PampaBackups.schedule(context)
    PampaBackups.schedule(context)
    val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(PampaBackups.WORK_NAME).get()
    assertEquals(1, infos.size)
    assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
    PampaBackups.cancel(context)
    assertEquals(WorkInfo.State.CANCELLED, WorkManager.getInstance(context).getWorkInfosForUniqueWork(PampaBackups.WORK_NAME).get().single().state)
  }
}
