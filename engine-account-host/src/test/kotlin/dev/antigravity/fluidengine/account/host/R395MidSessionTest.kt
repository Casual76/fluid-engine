package dev.antigravity.fluidengine.account.host

import dev.antigravity.fluidengine.account.Place
import dev.antigravity.fluidengine.account.host.backup.StoreBackupJob
import dev.antigravity.fluidengine.account.host.custody.DoorSecret
import dev.antigravity.fluidengine.account.host.custody.KeyCustody
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.sync.AppearanceSync
import dev.antigravity.fluidengine.account.host.sync.FakeSharedServer
import dev.antigravity.fluidengine.account.host.sync.StoreSyncResult
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * R39.5 · IA-1 · La sessione che smette di leggersi **mentre lo Store è dentro**: il telefono appena riacceso, la chiave persa, un
 * disco che inciampa. I lavori in sottofondo dello Store lanciavano invece di dire «riprovo dopo», e il lavoro cadeva.
 */
class R395MidSessionTest {
  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  /** Dentro, ma col token dello Store scaduto: per averne uno nuovo si rilegge la sessione. */
  private fun phone() = R2Phone(tmp, servers).apply {
    signIn()
    clock = 24 * 3_600_000L
  }

  private fun R2Phone.appearance() = AppearanceSync(client, session, AppearanceStore(File(dir, "aspetto")))

  @Test
  fun `prima dello sblocco si riprova`() = runBlocking {
    val p = phone().apply { vault.beforeFirstUnlock = true }
    assertEquals(TokenOutcome.Offline, p.session.appToken(AppPolicy.STORE, "sync", setOf("sync.backup")))
    assertEquals(StoreSyncResult.Locked, p.appearance().sync())
    assertTrue("e nessuno esce", p.session.state.value is HostSession.SignedIn)
  }

  @Test
  fun `con la chiave persa si dice che la sessione non si legge`() = runBlocking {
    val p = phone().apply { vault.destroy() }
    assertEquals(TokenOutcome.Unavailable("session_unreadable"), p.session.appToken(AppPolicy.STORE, "sync", setOf("sync.backup")))
    assertEquals(StoreSyncResult.Locked, p.appearance().sync())
    p.session.updateDisplayName("Ada") // non si può salvare: non lancia, e il nome resta quello di prima
    assertEquals("Alessio", (p.session.state.value as HostSession.SignedIn).displayName)
  }

  @Test
  fun `se il contenuto del backup non si legge il lavoro riprova`() = runBlocking {
    val p = R2Phone(tmp, servers).apply { signIn() }
    p.custody.startEncryption(RecoveryCode.generate())
    val job = StoreBackupJob(p.session, p.client, p.keyring, { p.fake.accountId }, { throw IOException("il disco non risponde") }, File(p.dir, "stato"))
    assertEquals(StoreBackupJob.Outcome.Locked, job.run())
  }

  @Test
  fun `se il registro dei luoghi non si legge la sincronizzazione riprova`() = runBlocking {
    val custody = KeyCustody.start("acc_1", listOf(DoorSecret.recovery(RecoveryCode.generate()))).custody
    val server = FakeSharedServer()
    val dir = tmp.newFolder()
    val device = server.Device("a", "acc_1", custody, dir)
    val file = File(dir, "luoghi/luoghi-registro.bin")
    // Il registro c'è, e il disco non sa dirlo: un collegamento che gira su sé stesso.
    file.parentFile!!.mkdirs()
    Files.createSymbolicLink(file.toPath(), file.toPath().fileName)
    assertEquals(StoreSyncResult.Locked, device.placesSync.sync())
    Files.delete(file.toPath())
    device.places.put(null, Place("casa", "Casa", Place.HOME, 43.7696, 11.2558))
    assertEquals(1, (device.placesSync.sync() as StoreSyncResult.Ok).pushed)
    assertTrue(file.isFile)
  }
}
