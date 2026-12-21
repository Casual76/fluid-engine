package dev.antigravity.fluidengine.account.host

import android.content.Context
import android.security.keystore.UserNotAuthenticatedException
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.Place
import dev.antigravity.fluidengine.account.backup.BackupFile
import dev.antigravity.fluidengine.account.backup.BackupPackage
import dev.antigravity.fluidengine.account.host.backup.AccountHostOwner
import dev.antigravity.fluidengine.account.host.backup.ServerBackupDirectory
import dev.antigravity.fluidengine.account.host.backup.StoreBackupJob
import dev.antigravity.fluidengine.account.host.backup.StoreBackupWorker
import dev.antigravity.fluidengine.account.host.custody.CustodyKeyring
import dev.antigravity.fluidengine.account.host.custody.RecoveryCode
import dev.antigravity.fluidengine.account.host.server.AccountServerClient
import dev.antigravity.fluidengine.account.host.server.DeviceKey
import dev.antigravity.fluidengine.account.host.server.SessionStore
import dev.antigravity.fluidengine.account.host.server.TokenCache
import dev.antigravity.fluidengine.account.host.sync.AppearanceSync
import dev.antigravity.fluidengine.account.host.sync.PlacesSync
import dev.antigravity.fluidengine.account.host.sync.StoreSyncResult
import dev.antigravity.fluidengine.account.host.testing.MemoryCustodyVault
import dev.antigravity.fluidengine.account.host.testing.SoftwareDeviceKey
import dev.antigravity.fluidengine.sync.SyncFailure
import java.io.File
import java.security.KeyStoreException
import java.security.ProviderException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R40 · E-215 (revisione giro 1): quando `DeviceKey.sign()` propaga un errore transitorio del Keystore
 * (`KeyStoreException`, `ProviderException`, `UserNotAuthenticatedException`) durante il rinnovo di un token scaduto,
 * nessun chiamante di background o provider nell'engine (`appToken`, `StoreBackupJob`, `ServerBackupDirectory`,
 * `PlacesSync`, `AppearanceSync`, `AccountProtocolHandler`) deve propagare eccezioni non gestite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeviceKeyCallersE215R40Test {

  @get:Rule val tmp = TemporaryFolder()
  private val servers = mutableListOf<MockWebServer>()

  @After fun stop() = servers.forEach { it.shutdown() }

  private class FailingDeviceKey : DeviceKey {
    private val delegate = SoftwareDeviceKey()
    @Volatile var signError: (() -> Throwable)? = null
    override val publicJwk: JsonObject get() = delegate.publicJwk
    override fun sign(data: ByteArray): ByteArray {
      signError?.invoke()?.let { throw it }
      return delegate.sign(data)
    }
    override fun destroy() = delegate.destroy()
  }

  private inner class Fixture {
    val fake = FakeAccountHttp()
    val web = MockWebServer().apply { dispatcher = fake; start(); servers += this }
    val base = web.url("/").toString().trimEnd('/')
    val client = AccountServerClient(base, "1.10.0")
    val vault = MemoryCustodyVault()
    var nowMs = 0L
    val tokens = TokenCache({ nowMs })
    val dir: File = tmp.newFolder()
    val keyring = CustodyKeyring(vault, File(dir, "chiavi"))
    val deviceKey = FailingDeviceKey()
    val policy = AppPolicy()
    val session = AccountSession(client, base, SessionStore(vault, File(dir, "sessione")), deviceKey, tokens, keyring, policy)
    val custody = CustodyService(client, session, keyring, policy, { fake.accountId })
    val places = PlacesStore(vault, File(dir, "luoghi"), policy)
    val appearance = AppearanceStore(File(dir, "aspetto"))
    val placesSync = PlacesSync(places, client, session, keyring, AppPolicy.STORE)
    val appearanceSync = AppearanceSync(client, session, appearance)
    val backupJob = StoreBackupJob(
      session,
      client,
      keyring,
      { fake.accountId },
      { BackupPackage(AppPolicy.STORE, "1.10.0", 1, 1000L, listOf(BackupFile("apps.json", "[]".toByteArray()))) },
      File(dir, "backup"),
    )
    val backupDirectory = ServerBackupDirectory(session, client)
    val handler = AccountProtocolHandler(session, custody, policy, places, appearance, backupDirectory, "1.10.0")

    fun signInAndStartE2e() = runBlocking {
      session.adopt(fake.login(deviceKey.publicJwk), "Alessio", AppPolicy.STORE)
      custody.startEncryption(RecoveryCode.generate())
    }

    /** Fa scadere i token in cache così la chiamata successiva deve rinnovare tramite `DeviceProof.create`. */
    fun expireTokens() {
      nowMs += 3_600_000L
    }
  }

  @Test
  fun `appToken su errore transitorio del Keystore - TokenOutcome Unavailable keystore senza crash`() = runBlocking {
    val f = Fixture()
    f.signInAndStartE2e()
    for (err in listOf<() -> Throwable>(
      { KeyStoreException("keystore occupato") },
      { ProviderException("binder non pronto") },
      { UserNotAuthenticatedException("telefono bloccato") },
    )) {
      f.expireTokens()
      f.deviceKey.signError = err
      val outcome = f.session.appToken("dev.pampa.pampai", "sync", setOf("sync.data"))
      assertEquals(TokenOutcome.Unavailable("keystore"), outcome)
    }
  }

  @Test
  fun `StoreBackupJob e ServerBackupDirectory su errore transitorio del Keystore - esito pulito senza crash`() = runBlocking {
    val f = Fixture()
    f.signInAndStartE2e()
    f.expireTokens()
    f.deviceKey.signError = { KeyStoreException("keystore occupato") }

    val outcome = f.backupJob.run()
    assertTrue("atteso Failed, era $outcome", outcome is StoreBackupJob.Outcome.Failed)
    assertNull("ServerBackupDirectory deve restituire null senza crash", f.backupDirectory.available("dev.pampa.pampai"))

    // Anche con ProviderException e UserNotAuthenticatedException.
    f.deviceKey.signError = { ProviderException("binder temporaneamente indisponibile") }
    assertTrue(f.backupJob.run() is StoreBackupJob.Outcome.Failed)
    f.deviceKey.signError = { UserNotAuthenticatedException("telefono bloccato") }
    assertTrue(f.backupJob.run() is StoreBackupJob.Outcome.Failed)

    // StoreBackupWorker ritenta su Outcome.Failed senza mai crashare.
    val baseContext = ApplicationProvider.getApplicationContext<Context>()
    val ownerContext = object : android.content.ContextWrapper(baseContext), AccountHostOwner {
      override fun getApplicationContext(): Context = this
      override fun storeBackupJob(): StoreBackupJob = f.backupJob
    }
    val worker = TestListenableWorkerBuilder<StoreBackupWorker>(ownerContext).build()
    assertEquals(ListenableWorker.Result.retry(), worker.doWork())
  }

  @Test
  fun `PlacesSync su errore transitorio del Keystore - StoreSyncResult Failed senza crash`() = runBlocking {
    val f = Fixture()
    f.signInAndStartE2e()
    f.places.put(null, Place("casa", "Casa", Place.HOME, 43.77, 11.25))
    f.expireTokens()
    f.deviceKey.signError = { KeyStoreException("keystore occupato") }

    val result = f.placesSync.sync()
    assertTrue("atteso Failed, era $result", result is StoreSyncResult.Failed)
    val failure = (result as StoreSyncResult.Failed).failure
    assertTrue("atteso SyncFailure.Rejected, era $failure", failure is SyncFailure.Rejected)

    f.deviceKey.signError = { ProviderException("binder non disponibile") }
    assertTrue(f.placesSync.sync() is StoreSyncResult.Failed)
  }

  @Test
  fun `AppearanceSync su errore transitorio del Keystore o dispositivo bloccato - Locked o Failed senza crash`() = runBlocking {
    val f = Fixture()
    f.signInAndStartE2e()

    f.expireTokens()
    f.deviceKey.signError = { UserNotAuthenticatedException("telefono bloccato") }
    assertEquals(StoreSyncResult.Locked, f.appearanceSync.sync())

    f.expireTokens()
    f.deviceKey.signError = { KeyStoreException("keystore occupato") }
    val ksResult = f.appearanceSync.sync()
    assertTrue("atteso Failed, era $ksResult", ksResult is StoreSyncResult.Failed)
    val ksFailure = (ksResult as StoreSyncResult.Failed).failure as SyncFailure.Rejected
    assertEquals("keystore", ksFailure.code)

    f.expireTokens()
    f.deviceKey.signError = { ProviderException("binder non disponibile") }
    val provResult = f.appearanceSync.sync()
    assertTrue("atteso Failed, era $provResult", provResult is StoreSyncResult.Failed)
    val provFailure = (provResult as StoreSyncResult.Failed).failure as SyncFailure.Rejected
    assertEquals("keystore", provFailure.code)
  }

  @Test
  fun `AccountProtocolHandler handle su token con errore transitorio del Keystore - risponde unavailable senza lanciare`() = runBlocking {
    val f = Fixture()
    f.signInAndStartE2e()
    f.expireTokens()
    f.deviceKey.signError = { KeyStoreException("keystore occupato") }

    val req = buildJsonObject {
      put("audience", "sync")
      putJsonArray("scopes") { add(JsonPrimitive("sync.data")) }
    }
    val reply = f.handler.handle("dev.pampa.pampai", AccountProtocol.METHOD_TOKEN, req)
    assertEquals(false, (reply["ok"] as? JsonPrimitive)?.booleanOrNull)
    assertEquals("unavailable", (reply["reason"] as? JsonPrimitive)?.content)
  }
}
