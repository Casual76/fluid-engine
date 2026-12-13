package dev.antigravity.fluidengine.account.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.account.AccountCache
import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.AccountTransport
import dev.antigravity.fluidengine.account.AppKeyResult
import dev.antigravity.fluidengine.account.CallResult
import dev.antigravity.fluidengine.account.KeyPurpose
import dev.antigravity.fluidengine.account.PampaAccountClient
import dev.antigravity.fluidengine.account.RemoteWipeSyncResult
import dev.antigravity.fluidengine.account.TokenResult
import dev.antigravity.fluidengine.account.backup.BackupFile
import dev.antigravity.fluidengine.account.backup.BackupPackage
import dev.antigravity.fluidengine.account.backup.PampaBackupSource
import dev.antigravity.fluidengine.account.testing.FakeAccountStore
import dev.antigravity.fluidengine.account.testing.FakePampaServer
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.InMemorySyncStore
import dev.antigravity.fluidengine.sync.SyncConfig
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPullResult
import dev.antigravity.fluidengine.sync.SyncPushBatch
import dev.antigravity.fluidengine.sync.SyncPushResult
import dev.antigravity.fluidengine.sync.SyncRelay
import dev.antigravity.fluidengine.sync.SyncRelayException
import dev.antigravity.fluidengine.sync.SyncSealContext
import dev.antigravity.fluidengine.sync.SyncSealException
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.SyncStore
import dev.antigravity.fluidengine.sync.SyncStoreTransaction
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.9 · Dopo la revisione indipendente: le prove del revisore (`RevisioneF109AccountTest`), fatte permanenti e girate
 * sul comportamento giusto, e quelle nuove (R-01, R-02, R-06, R-08, R-11, R-14).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAccountRevisioneF109Test {
  private val favorites = SyncSpaceId("preferiti")
  private val servers = SyncSpaceId("server")

  /** Il trasporto verso lo Store finto che puo' fermare la prossima richiesta di token finche' non la si lascia andare. */
  private class GateTransport(val store: FakeAccountStore) : AccountTransport {
    @Volatile var armed = false
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    override fun call(authority: String, method: String, request: JsonObject): CallResult {
      if (armed && method == AccountProtocol.METHOD_TOKEN) {
        armed = false
        entered.countDown()
        release.await(30, TimeUnit.SECONDS)
      }
      return store.call(authority, method, request)
    }
  }

  /**
   * R-01 · L'uscita da remoto arriva mentre il lavoro di sincronizzazione chiede un token allo Store. Il gestore di
   * onWiped gira sotto la serratura della sessione del cliente e fa detach(); la sincronizzazione aspetta quella serratura
   * per finire la richiesta del token. detach() non la aspetta piu': la annulla. Tutto finisce, e i server se ne vanno.
   */
  @Test fun aRemoteExitDuringATokenRequestDoesNotDeadlock() {
    val store = FakeAccountStore(device = "telefono")
    val gate = GateTransport(store)
    val client = PampaAccountClient({ store.host }, gate, elapsed = { store.elapsed })
    val server = FakePampaServer(store)
    val app = PampaAppSync(client, "dev.pampa.archive", server, elapsed = { store.elapsed })
    val sync = FluidSync(InMemorySyncStore(), app.syncRelay(), app.syncSealer(), "telefono", dispatcher = Dispatchers.IO, config = SyncConfig(pushBatchSize = 40))
    app.bind(sync)
    sync.space(favorites)
    sync.space(servers)
    store.onNotice = { what -> runBlocking { client.onChanged(what) } }
    runBlocking {
      store.signIn("acc-A")
      client.refresh()
      PampaSyncAccount.align(sync, client.state.value) { error("nessuna domanda") }
      client.onWiped {
        gate.release.countDown()
        sync.detach(clearing = setOf(servers))
      }
      sync.space(favorites).create { text("nome", "Foto") }
      sync.space(servers).create { text("nome", "NAS") }
      sync.syncAll()
      // Il token scade: la prossima sincronizzazione lo chiede allo Store.
      store.elapsed += 900_000
      sync.space(favorites).create { text("nome", "Musica") }
    }
    gate.armed = true
    val syncing = thread(isDaemon = true) { runBlocking { sync.syncAll() } }
    assertTrue("la sincronizzazione non ha chiesto il token", gate.entered.await(20, TimeUnit.SECONDS))
    val wiping = thread(isDaemon = true) { store.remoteExit() }
    wiping.join(20_000)
    syncing.join(20_000)
    assertFalse("STALLO: l'uscita da remoto non finisce", wiping.isAlive)
    assertFalse("STALLO: la sincronizzazione non finisce", syncing.isAlive)
    assertTrue("i server dovevano sparire (Q-38)", sync.space(servers).state.value.records.isEmpty())
    assertEquals(setOf("Foto", "Musica"), sync.space(favorites).state.value.records.values.mapNotNull { it.text("nome") }.toSet())
    assertTrue(runBlocking { sync.accountLink() }.detached)
  }

  private class MemoryAccountCache : AccountCache {
    val map = ConcurrentHashMap<String, String>()
    override suspend fun read(key: String): String? = map[key]
    override suspend fun write(key: String, value: String?) {
      if (value == null) map.remove(key) else map[key] = value
    }
  }

  /**
   * FIX-1 (residuo R-01 / Q-38) · Avvio a freddo (es. `FluidSyncWork`): `client.host == null`, il processo parte con
   * un'uscita da remoto avvenuta a processo spento e `syncAll()` chiama `client.token()` prima che `refresh()` sia
   * girato. `onWiped` deve girare fuori dalla coroutine `work` della sincronizzazione: `detach(clearing = server)` non
   * deve auto-annullarsi, `server` si svuota, `passwords.clear()` gira e `wipedHandledAt` viene registrato al primo
   * colpo.
   */
  @Test fun coldStartSyncDiscoversRemoteExitViaTokenRefreshClearsServersAndRunsHandler() = runBlocking {
    val store = FakeAccountStore(device = "telefono")
    val server = FakePampaServer(store)
    val syncStore = InMemorySyncStore()
    val cache = MemoryAccountCache()

    // Avvio 1: accesso, dati sincronizzati (preferiti + server).
    val client1 = PampaAccountClient({ store.host }, store, cache = cache, elapsed = { store.elapsed })
    val app1 = PampaAppSync(client1, F109Phone.PACKAGE, server, elapsed = { store.elapsed })
    val sync1 = FluidSync(syncStore, app1.syncRelay(), app1.syncSealer(), "telefono", dispatcher = Dispatchers.IO, config = SyncConfig(pushBatchSize = 40))
    app1.bind(sync1)
    store.signIn("acc-A")
    client1.refresh()
    PampaSyncAccount.align(sync1, client1.state.value) { error("nessuna domanda") }
    sync1.space(favorites).create { text("nome", "Foto") }
    sync1.space(servers).create { text("nome", "NAS") }
    assertNull(sync1.syncAll().failure)

    // Processo spento: arriva un'uscita da remoto senza broadcast consegnato.
    store.onNotice = null
    val exitAt = 1_795_000_123_000L
    store.remoteExit(at = exitAt)

    // Avvio 2 a freddo (`client2.store == null`): FluidSyncWork esegue syncAll() prima di refresh().
    val client2 = PampaAccountClient({ store.host }, store, cache = cache, elapsed = { store.elapsed })
    try {
      assertNull(client2.store)
      val app2 = PampaAppSync(client2, F109Phone.PACKAGE, server, elapsed = { store.elapsed })
      val sync2 = FluidSync(syncStore, app2.syncRelay(), app2.syncSealer(), "telefono", dispatcher = Dispatchers.IO, config = SyncConfig(pushBatchSize = 40))
      app2.bind(sync2)
      val wipeRuns = AtomicInteger(0)
      val wipeExited = CountDownLatch(1)
      val passwordsCleared = AtomicBoolean(false)
      client2.onWiped {
        wipeRuns.incrementAndGet()
        try {
          sync2.detach(clearing = setOf(servers))
          passwordsCleared.set(true)
        } finally {
          wipeExited.countDown()
        }
      }

      val report = sync2.syncAll()
      assertEquals(SyncFailure.Detached, (report.failure as? SyncFailure.Rejected)?.code)
      assertTrue("il gestore di onWiped doveva uscire", wipeExited.await(10, TimeUnit.SECONDS))
      assertTrue("il resto del gestore onWiped (passwords.clear) doveva girare", passwordsCleared.get())
      assertTrue(
        "i server dovevano sparire dopo onWiped (Q-38), ma restano: ${sync2.space(servers).state.value.records}",
        sync2.space(servers).state.value.records.isEmpty(),
      )
      assertEquals(setOf("Foto"), sync2.space(favorites).state.value.records.values.mapNotNull { it.text("nome") }.toSet())
      assertTrue(sync2.accountLink().detached)
      // Conferma durevole: syncRemoteWipe() attende la fine del wipe in corso senza rilanciare il gestore.
      assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), client2.syncRemoteWipe())
      assertEquals(exitAt.toString(), cache.map["wipedHandledAt"])
      assertEquals("onWiped doveva completarsi al primo tentativo senza ripartire", 1, wipeRuns.get())
    } finally {
      client1.close()
      client2.close()
    }
  }

  /**
   * FIX-1 (variante `appKey`) · Stesso avvio a freddo, ma il primo contatto con lo Store dentro la sincronizzazione
   * passa da `client.appKey(APP)` (sigillo di una modifica locale) prima che `host` sia noto.
   */
  @Test fun coldStartSyncDiscoversRemoteExitViaAppKeyRefreshClearsServersAndRunsHandler() = runBlocking {
    val store = FakeAccountStore(device = "telefono")
    val server = FakePampaServer(store)
    val syncStore = InMemorySyncStore()
    val cache = MemoryAccountCache()

    val client1 = PampaAccountClient({ store.host }, store, cache = cache, elapsed = { store.elapsed })
    val app1 = PampaAppSync(client1, F109Phone.PACKAGE, server, elapsed = { store.elapsed })
    val sync1 = FluidSync(syncStore, app1.syncRelay(), app1.syncSealer(), "telefono", dispatcher = Dispatchers.IO, config = SyncConfig(pushBatchSize = 40))
    app1.bind(sync1)
    store.signIn("acc-A")
    client1.refresh()
    PampaSyncAccount.align(sync1, client1.state.value) { error("nessuna domanda") }
    sync1.space(favorites).create { text("nome", "Foto") }
    sync1.space(servers).create { text("nome", "NAS") }
    assertNull(sync1.syncAll().failure)
    // Secondo giro per avanzare il cursore (> 0): al riavvio il pull e' incrementale e non cancella "Foto".
    assertNull(sync1.syncAll().failure)
    // Una modifica locale pronta da sigillare al prossimo push.
    sync1.space(favorites).create { text("nome", "Musica") }

    store.onNotice = null
    val exitAt = 1_795_000_456_000L
    store.remoteExit(at = exitAt)

    val client2 = PampaAccountClient({ store.host }, store, cache = cache, elapsed = { store.elapsed })
    try {
      assertNull(client2.store)
      val app2 = PampaAppSync(client2, F109Phone.PACKAGE, server, elapsed = { store.elapsed })
      val passThroughRelay = object : SyncRelay {
        override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int) = SyncPullResult.Rows(emptyList(), since, false, 0L)
        override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = SyncPushResult(emptyList(), emptyList(), 0L)
      }
      val sync2 = FluidSync(syncStore, passThroughRelay, app2.syncSealer(), "telefono", dispatcher = Dispatchers.IO)
      app2.bind(sync2)
      val wipeRuns = AtomicInteger(0)
      val wipeExited = CountDownLatch(1)
      val passwordsCleared = AtomicBoolean(false)
      client2.onWiped {
        wipeRuns.incrementAndGet()
        try {
          sync2.detach(clearing = setOf(servers))
          passwordsCleared.set(true)
        } finally {
          wipeExited.countDown()
        }
      }

      val report = sync2.syncAll()
      assertEquals(SyncFailure.Detached, (report.failure as? SyncFailure.Rejected)?.code)
      assertTrue("il gestore di onWiped doveva uscire", wipeExited.await(10, TimeUnit.SECONDS))
      assertTrue("il resto del gestore onWiped (passwords.clear) doveva girare", passwordsCleared.get())
      assertTrue(
        "i server dovevano sparire dopo onWiped (Q-38), ma restano: ${sync2.space(servers).state.value.records}",
        sync2.space(servers).state.value.records.isEmpty(),
      )
      assertEquals(setOf("Foto", "Musica"), sync2.space(favorites).state.value.records.values.mapNotNull { it.text("nome") }.toSet())
      assertTrue(sync2.accountLink().detached)
      assertEquals(RemoteWipeSyncResult.Confirmed(AccountState.SignedOut), client2.syncRemoteWipe())
      assertEquals(exitAt.toString(), cache.map["wipedHandledAt"])
      assertEquals("onWiped doveva completarsi al primo tentativo senza ripartire", 1, wipeRuns.get())
    } finally {
      client1.close()
      client2.close()
    }
  }

  /** R-02 · La domanda di Q-39 porta il conto dei dati solo locali; «Non unire» li toglie. */
  @Test fun theMergeQuestionCountsWhatWouldBeLost() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    phone.store.signOut()
    phone.client.refresh()
    PampaSyncAccount.align(phone.sync, phone.client.state.value) { error("niente domande") }
    phone.favorites.create { text("nome", "Da staccato 1") }
    phone.favorites.create { text("nome", "Da staccato 2") }
    phone.store.signIn("acc-B")
    phone.client.refresh()
    var asked: SyncMergeQuestion? = null
    PampaSyncAccount.align(phone.sync, phone.client.state.value) { q -> asked = q; false }
    assertEquals(SyncMergeQuestion("acc-A", "acc-B", mapOf(favorites to 2)), asked)
    assertEquals(2, asked!!.localOnlyTotal)
    assertNull(phone.sync.syncAll().failure)
    assertTrue(phone.names().isEmpty())
  }

  /**
   * R-06 · FW-12 · Lo Store toglie `accountId` quando l'account cambia mentre risponde: col registro legato ad A, un token
   * o delle chiavi senza account non si prendono per buoni. Un buco solo si richiede; se lo Store e' passato a B, niente
   * parte, ne' per A ne' per B.
   */
  @Test fun tokenAndKeysWithoutAccountAreNotTakenForTheRegistrysAccount() = runBlocking {
    // Le classi da sole: senza account, mai accettati per un registro legato.
    val noAccount = PampaAppTokens({ TokenResult.Ok("token-di-chissa", Long.MAX_VALUE, null) }, { "acc-A" }, { 0L })
    try {
      noAccount.token()
      fail("token senza account accettato")
    } catch (e: SyncRelayException) {
      assertEquals(PampaAppTokens.ACCOUNT_UNKNOWN, (e.failure as SyncFailure.Rejected).code)
    }
    val sealer = PampaSyncSealer("dev.pampa.archive", { AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { 7 }), null) }, { "acc-A" })
    try {
      sealer.seal(SyncSealContext(favorites, "r1", 1), "x".toByteArray())
      fail("chiavi senza account accettate")
    } catch (_: SyncSealException) {
    }

    // Un buco solo: si richiede, e si va avanti.
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.store.omitAccountId = 1
    assertNull(phone.sync.syncAll().failure)
    assertEquals(1, cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").size)

    // Lo Store passa a B e risponde senza account: niente parte.
    phone.store.signIn("acc-B")
    phone.store.elapsed += 900_000
    phone.store.omitAccountId = 1
    phone.favorites.create { text("nome", "Dopo il cambio") }
    assertEquals(PampaAppTokens.ACCOUNT_CHANGED, (phone.sync.syncAll().failure as? SyncFailure.Rejected)?.code)
    assertTrue(cloud.server.rows("acc-B", F109Phone.PACKAGE, "preferiti").isEmpty())
    assertEquals(1, cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").size)
  }

  /**
   * R-08 · Lo Store tiene il token in cache come quello vero: dopo un `401` l'app gli dice quale token il server ha
   * rifiutato, e ne ha uno nuovo. Uno Store di prima che ignora il campo ridà lo stesso: un solo tentativo, poi
   * `unauthorized`, nessun ciclo.
   */
  @Test fun afterA401TheStoreGivesANewTokenAndAnOldStoreStopsTheLoop() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    phone.favorites.create { text("nome", "Prima") }
    phone.sync.syncAll()
    val first = phone.store.lastToken!!
    // La cache dello Store finto ridà lo stesso token a una richiesta normale.
    assertEquals(first, (phone.client.token("sync", setOf("sync.data")) as TokenResult.Ok).token)
    phone.store.revoke(first)
    phone.favorites.create { text("nome", "Foto") }
    assertNull(phone.sync.syncAll().failure)
    assertTrue(phone.store.lastToken != first)

    // Uno Store di prima: non conosce il campo.
    val old = FakeAccountStore(device = "vecchio")
    val oldTransport = AccountTransport { authority, method, request ->
      old.call(authority, method, JsonObject(request - AccountProtocol.KEY_REJECTED_TOKEN))
    }
    val client = PampaAccountClient({ old.host }, oldTransport, elapsed = { old.elapsed })
    val server = FakePampaServer(old)
    val app = PampaAppSync(client, F109Phone.PACKAGE, server, elapsed = { old.elapsed })
    val sync = FluidSync(InMemorySyncStore(), app.syncRelay(), app.syncSealer(), "vecchio", dispatcher = Dispatchers.IO)
    app.bind(sync)
    old.signIn("acc-A")
    client.refresh()
    PampaSyncAccount.align(sync, client.state.value) { error("niente domande") }
    sync.space(favorites).create { text("nome", "Prima") }
    sync.syncAll()
    old.revoke(old.lastToken!!)
    val asked = old.tokenRequests
    sync.space(favorites).create { text("nome", "Foto") }
    assertEquals("unauthorized", (sync.syncAll().failure as? SyncFailure.Rejected)?.code)
    assertEquals(asked + 1, old.tokenRequests)
  }

  /** R-14 · L'account del registro si guarda in memoria: niente transazione a ogni riga aperta o sigillata. */
  @Test fun theRegistrysAccountIsNotReadFromTheStorePerRow() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    repeat(60) { phone.favorites.create { text("nome", "Foto $it") } }
    assertNull(phone.sync.syncAll().failure)
    val counted = CountingStore(InMemorySyncStore())
    val app = PampaAppSync(phone.client, F109Phone.PACKAGE, cloud.server, elapsed = { phone.store.elapsed })
    val reader = FluidSync(counted, app.syncRelay(), app.syncSealer(), "lettore", dispatcher = Dispatchers.IO)
    app.bind(reader)
    reader.attach("acc-A", merge = true)
    val before = counted.count.get()
    assertNull(reader.space(favorites).sync().failure)
    assertEquals(60, reader.space(favorites).state.value.records.size)
    assertTrue("transazioni per 60 righe: ${counted.count.get() - before}", counted.count.get() - before < 30)
  }

  private class CountingStore(val inner: SyncStore) : SyncStore {
    val count = AtomicInteger()
    override fun <T> transaction(block: SyncStoreTransaction.() -> T): T {
      count.incrementAndGet()
      return inner.transaction(block)
    }
  }

  /** R-11 · Il backup uguale non chiede un token allo Store; il lavoro di ogni giorno non ribussa prima del server. */
  @Test fun anUnchangedBackupAsksNoTokenAndTheDailyWorkWaitsAsAsked() = runBlocking {
    val store = FakeAccountStore()
    val server = FakePampaServer(store)
    val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
    val dir = File((ApplicationProvider.getApplicationContext<Context>()).cacheDir, "f109-backup").apply { deleteRecursively(); mkdirs() }
    val job = PampaBackupJob(store.appPackage, "1.0", { client.token("sync", setOf("sync.backup")) }, { client.appKey(KeyPurpose.BACKUP) }, server, dir)
    store.signIn("acc-A")
    client.refresh()
    val source = object : PampaBackupSource {
      override val schema = 1
      override suspend fun collect() = listOf(BackupFile("a.json", "uguale".toByteArray()))
      override suspend fun restore(backup: BackupPackage) {}
    }
    assertTrue(job.backUp(source) is PampaBackupOutcome.Uploaded)
    val before = store.tokenRequests
    assertEquals(PampaBackupOutcome.Unchanged, job.backUp(source))
    assertEquals("nessun token per niente", before, store.tokenRequests)

    assertEquals(PampaBackupWorker.Next.After(3_600_000), PampaBackupWorker.nextOf(PampaBackupOutcome.RetryLater(3_600_000)))
    assertEquals(PampaBackupWorker.Next.Done, PampaBackupWorker.nextOf(PampaBackupOutcome.Locked))
    assertEquals(PampaBackupWorker.Next.Retry, PampaBackupWorker.nextOf(PampaBackupOutcome.Offline))
    assertEquals(PampaBackupWorker.Next.Stop, PampaBackupWorker.nextOf(PampaBackupOutcome.Failed("backup_order")))
    assertEquals(PampaBackupWorker.Next.Done, PampaBackupWorker.nextOf(PampaBackupOutcome.Unchanged))
  }

  /** R-06 · Il backup con chiavi senza account non parte (non si sa di chi sarebbe). */
  @Test fun aBackupWithKeysWithoutAccountDoesNotLeave() = runBlocking {
    val store = FakeAccountStore()
    val server = FakePampaServer(store)
    val client = PampaAccountClient({ store.host }, store, elapsed = { store.elapsed })
    val dir = File((ApplicationProvider.getApplicationContext<Context>()).cacheDir, "f109-backup-r06").apply { deleteRecursively(); mkdirs() }
    val job = PampaBackupJob(store.appPackage, "1.0", { client.token("sync", setOf("sync.backup")) }, { client.appKey(KeyPurpose.BACKUP) }, server, dir)
    store.signIn("acc-A")
    client.refresh()
    store.omitAccountId = 1
    val source = object : PampaBackupSource {
      override val schema = 1
      override suspend fun collect() = listOf(BackupFile("a.json", "x".toByteArray()))
      override suspend fun restore(backup: BackupPackage) {}
    }
    assertEquals(PampaBackupOutcome.Failed("account_unknown"), job.backUp(source))
    assertTrue(server.backups("acc-A", store.appPackage).isEmpty())

    // NM-1 · Token senza account (due volte): `account_unknown`; token di un altro account: `account_changed`.
    val unknownJob = PampaBackupJob(
      store.appPackage, "1.0",
      { TokenResult.Ok("tok-senza", Long.MAX_VALUE, null) },
      { AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { 3 }), "acc-A") },
      server, dir,
    )
    assertEquals(PampaBackupOutcome.Failed("account_unknown"), unknownJob.backUp(source))
    val changedJob = PampaBackupJob(
      store.appPackage, "1.0",
      { TokenResult.Ok("tok-di-B", Long.MAX_VALUE, "acc-B") },
      { AppKeyResult.Ok(1, mapOf(1 to ByteArray(32) { 3 }), "acc-A") },
      server, dir,
    )
    assertEquals(PampaBackupOutcome.Failed("account_changed"), changedJob.backUp(source))
  }

  /**
   * FIX-1B (parte 1) · Su avvio a freddo (`host == null`), chiamate concorrenti `token()` e `appKey()` durante
   * `METHOD_NEGOTIATE` devono coalescersi su un'unica negoziazione e nessuna `appKey()` deve vedere `host != null` con
   * `capabilities` ancora vuote (altrimenti tornava falsamente `AppKeyResult.NoStore`).
   */
  @Test fun coldStartConcurrentCallsWaitForNegotiateAndCapabilities() = runBlocking {
    val store = FakeAccountStore(device = "telefono")
    store.signIn("acc-A")
    val negotiateCount = AtomicInteger(0)
    val inNegotiate = CountDownLatch(1)
    val releaseNegotiate = CountDownLatch(1)
    val transport = AccountTransport { authority, method, request ->
      if (method == AccountProtocol.METHOD_NEGOTIATE) {
        negotiateCount.incrementAndGet()
        inNegotiate.countDown()
        releaseNegotiate.await(15, TimeUnit.SECONDS)
      }
      store.call(authority, method, request)
    }
    val client = PampaAccountClient({ store.host }, transport, elapsed = { store.elapsed })
    try {
      val first = async(Dispatchers.IO) { client.token("sync", setOf("sync.data")) }
      assertTrue("METHOD_NEGOTIATE non partito", inNegotiate.await(10, TimeUnit.SECONDS))
      val concurrentStarted = CountDownLatch(4)
      val appKey1 = async(Dispatchers.IO) { concurrentStarted.countDown(); client.appKey(KeyPurpose.APP) }
      val appKey2 = async(Dispatchers.IO) { concurrentStarted.countDown(); client.appKey(KeyPurpose.BACKUP) }
      val tok2 = async(Dispatchers.IO) { concurrentStarted.countDown(); client.token("sync", setOf("sync.data")) }
      val tok3 = async(Dispatchers.IO) { concurrentStarted.countDown(); client.token("sync", setOf("sync.backup")) }
      assertTrue(concurrentStarted.await(5, TimeUnit.SECONDS))
      delay(80)
      releaseNegotiate.countDown()

      assertTrue("first token: ${first.await()}", first.await() is TokenResult.Ok)
      assertTrue("tok2: ${tok2.await()}", tok2.await() is TokenResult.Ok)
      assertTrue("tok3: ${tok3.await()}", tok3.await() is TokenResult.Ok)
      assertTrue("appKey(APP) doveva essere Ok, non NoStore: ${appKey1.await()}", appKey1.await() is AppKeyResult.Ok)
      assertTrue("appKey(BACKUP) doveva essere Ok, non NoStore: ${appKey2.await()}", appKey2.await() is AppKeyResult.Ok)
      assertEquals("una sola negoziazione concorrente", 1, negotiateCount.get())
    } finally {
      releaseNegotiate.countDown()
      client.close()
    }
  }

  /**
   * FIX-1B (parte 2) · Se `client.close()` arriva mentre `ensureHost()` e' in volo, la coroutine chiamante ancora viva
   * non deve ricevere una `CancellationException` estranea dello scope del client (che `SyncSpace.sync()` scambierebbe
   * per `SyncFailure.Detached`), ma un normale esito di Store non disponibile / chiuso.
   */
  @Test fun closeDuringInFlightEnsureHostDoesNotCancelLiveCaller() = runBlocking {
    val store = FakeAccountStore(device = "telefono")
    store.signIn("acc-A")
    val inNegotiate = CountDownLatch(1)
    val releaseNegotiate = CountDownLatch(1)
    val transport = AccountTransport { authority, method, request ->
      if (method == AccountProtocol.METHOD_NEGOTIATE) {
        inNegotiate.countDown()
        releaseNegotiate.await(15, TimeUnit.SECONDS)
      }
      store.call(authority, method, request)
    }
    val client = PampaAccountClient({ store.host }, transport, elapsed = { store.elapsed })
    try {
      val caller = async(Dispatchers.IO) { client.token("sync", setOf("sync.data")) }
      assertTrue("METHOD_NEGOTIATE non partito", inNegotiate.await(10, TimeUnit.SECONDS))
      client.close()
      val result = try {
        withTimeout(3_000) { caller.await() }
      } catch (e: CancellationException) {
        fail("close() non doveva propagare CancellationException al chiamante vivo: $e")
        return@runBlocking
      }
      assertEquals(TokenResult.Unavailable("no_store"), result)
      assertEquals(AppKeyResult.NoStore, client.appKey(KeyPurpose.APP))
    } finally {
      releaseNegotiate.countDown()
      client.close()
    }
  }

  /**
   * FIX-3 (NM-3) · `PampaHttp.Default` deve disconnettere subito `HttpURLConnection` alla cancellazione della coroutine
   * anche mentre e' bloccata in lettura sulla socket (senza aspettare i 20 s di `readTimeout`).
   */
  @Test fun pampaHttpDefaultDisconnectsPromptlyOnCancellation() = runBlocking {
    val accepted = CountDownLatch(1)
    val releaseServer = CountDownLatch(1)
    val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    val acceptor = thread(isDaemon = true) {
      runCatching {
        server.accept().use {
          accepted.countDown()
          releaseServer.await(20, TimeUnit.SECONDS)
        }
      }
    }
    try {
      val job = launch(Dispatchers.IO) {
        PampaHttp.Default.execute("http://127.0.0.1:${server.localPort}", PampaHttpRequest("GET", "/v1/sync/preferiti"))
      }
      assertTrue("il server locale non ha accettato la connessione", accepted.await(5, TimeUnit.SECONDS))
      val startNanos = System.nanoTime()
      job.cancel()
      withTimeout(3_000) { job.join() }
      val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos)
      assertTrue("il job doveva risultare annullato", job.isCancelled)
      assertTrue("disconnessione troppo lenta: ${elapsedMs} ms", elapsedMs < 3_000)
    } finally {
      releaseServer.countDown()
      runCatching { server.close() }
      acceptor.join(2_000)
    }
  }
}
