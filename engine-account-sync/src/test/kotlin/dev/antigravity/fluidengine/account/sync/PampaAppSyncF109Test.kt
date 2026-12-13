package dev.antigravity.fluidengine.account.sync

import dev.antigravity.fluidengine.account.AccountProtocol
import dev.antigravity.fluidengine.account.crypto.PampaBase64
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.sync.SyncAccountLink
import dev.antigravity.fluidengine.sync.SyncFailure
import dev.antigravity.fluidengine.sync.SyncPhrases
import dev.antigravity.fluidengine.sync.SyncSpaceId
import dev.antigravity.fluidengine.sync.toSyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.9 · E-145 · Il relay e il sigillo di `sync.data` per le app, col legame del registro all'account (Q-36, Q-38,
 * Q-39). Tutto coi finti: lo Store di `engine-account-testing` e il server di `testing`. Nessuna rete.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PampaAppSyncF109Test {
  private fun rejected(failure: SyncFailure?) = (failure as? SyncFailure.Rejected)?.code

  @Test fun loginStartsSyncWithoutConsentAndTheServerSeesOnlyCiphertext() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    val tablet = cloud.phone("tablet")
    assertEquals(SyncAlignment.Attached("acc-A", merged = true), phone.signIn())
    assertEquals(SyncAlignment.Attached("acc-A", merged = true), tablet.signIn())
    phone.favorites.create { text("nome", "Foto delle vacanze") }
    assertNull(phone.sync.syncAll().failure)

    val rows = cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti")
    assertEquals(1, rows.size)
    val onServer = PampaBase64.decode(rows.single().ciphertext!!).decodeToString()
    assertFalse("il server non legge i dati", onServer.contains("vacanze"))
    assertTrue("busta del contratto", onServer.contains("\"alg\":\"A256GCM\""))
    assertEquals(setOf("sync.data"), phone.store.claims(phone.store.lastToken!!)!!.scopes)

    assertNull(tablet.sync.syncAll().failure)
    assertEquals(setOf("Foto delle vacanze"), tablet.names())
  }

  @Test fun theTokenIsReusedUntilItExpiresThenRenewedAlone() = runBlocking {
    val phone = F109Cloud().phone("telefono")
    phone.signIn()
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    val first = phone.store.tokenRequests
    assertTrue(first >= 1)
    phone.sync.syncAll()
    phone.sync.syncAll()
    assertEquals("lo stesso token finche' vale", first, phone.store.tokenRequests)
    phone.store.elapsed += 900_000
    assertNull(phone.sync.syncAll().failure)
    assertEquals("scaduto: se ne chiede uno nuovo, da solo", first + 1, phone.store.tokenRequests)
  }

  @Test fun anUnauthorizedTokenIsRenewedOnceAndTheSyncGoesOn() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    phone.favorites.create { text("nome", "Prima") }
    phone.sync.syncAll()
    phone.store.revoke(phone.store.lastToken!!)
    val before = phone.store.tokenRequests
    phone.favorites.create { text("nome", "Foto") }
    assertNull(phone.sync.syncAll().failure)
    assertEquals(before + 1, phone.store.tokenRequests)
    assertEquals(2, cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").size)
  }

  @Test fun aFullQuotaSaysQuotaFullNotOffline() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    cloud.server.perAppBytes = 10
    phone.favorites.create { text("nome", "Foto") }
    val report = phone.sync.syncAll()
    assertEquals(SyncFailure.QuotaExceeded, rejected(report.failure))
    assertFalse(report.shouldRetry)
    val status = phone.sync.overview.value.toSyncStatus(SyncPhrases())
    // Solo i preferiti sono fermi (lo spazio dei server e' vuoto): PARTIAL, mai OFFLINE.
    assertEquals(SyncState.PARTIAL, status.state)
    assertEquals(SyncPhrases().quotaFull, status.message)
  }

  @Test fun aFullServerWaitsAndRetries() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    phone.favorites.create { text("nome", "Foto") }
    cloud.server.failNext("storage_full")
    val report = phone.sync.syncAll()
    assertTrue(report.failure is SyncFailure.RetryLater)
    assertTrue(report.shouldRetry)
  }

  @Test fun aTokenOfAnotherAccountWritesNothingInThisRegistry() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    // FW-12 · Nello Store entra un altro account, e l'app non ha ancora allineato il registro. Il token dell'account di
    // prima scade: quello nuovo e' dell'altro account.
    phone.store.signIn("acc-B")
    phone.store.elapsed += 900_000
    phone.favorites.create { text("nome", "Dopo il cambio") }
    assertEquals("account_changed", rejected(phone.sync.syncAll().failure))
    assertTrue(cloud.server.rows("acc-B", F109Phone.PACKAGE, "preferiti").isEmpty())
    assertEquals(1, cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").size)
  }

  @Test fun aRowMovedToAnotherCollectionDoesNotOpen() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    val tablet = cloud.phone("tablet")
    phone.signIn()
    tablet.signIn()
    val id = phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    cloud.server.moveRow(Triple("acc-A", F109Phone.PACKAGE, "preferiti"), Triple("acc-A", F109Phone.PACKAGE, "etichette"), id)
    val labels = tablet.sync.space(SyncSpaceId("etichette"))
    assertEquals("unreadable", rejected(labels.sync().failure))
    assertTrue(labels.state.value.records.isEmpty())
  }

  @Test fun aCollectionTheServerRefusesStopsBeforeTheNetwork() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    val requests = cloud.server.requests.size
    for (name in listOf("Preferiti", "places")) {
      val space = phone.sync.space(SyncSpaceId(name))
      space.create { text("nome", "Foto") }
      assertEquals(name, "bad_collection", rejected(space.sync().failure))
    }
    assertEquals(requests, cloud.server.requests.size)
  }

  @Test fun withoutEncryptionChangesWaitForTheKey() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn()
    phone.store.e2e = false
    phone.favorites.create { text("nome", "Foto") }
    assertEquals("seal", rejected(phone.sync.syncAll().failure))
    assertEquals(SyncPhrases().waitingForKey, phone.sync.overview.value.toSyncStatus(SyncPhrases()).message)
    assertTrue(cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").isEmpty())
  }

  @Test fun switchingAccountAsksAndNotMergingStartsFromTheNewServer() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    phone.store.signIn("acc-B")
    phone.client.refresh()
    var asked: Pair<String, String>? = null
    val done = PampaSyncAccount.align(phone.sync, phone.client.state.value) { q -> asked = q.previous to q.next; false }
    assertEquals(SyncAlignment.Attached("acc-B", merged = false), done)
    assertEquals("acc-A" to "acc-B", asked)
    assertNull(phone.sync.syncAll().failure)
    assertTrue(phone.names().isEmpty())
    assertTrue(cloud.server.rows("acc-B", F109Phone.PACKAGE, "preferiti").isEmpty())
  }

  @Test fun switchingAccountAndMergingBringsThisPhonesData() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    phone.store.signIn("acc-B")
    phone.client.refresh()
    assertEquals(SyncAlignment.Attached("acc-B", merged = true), PampaSyncAccount.align(phone.sync, phone.client.state.value) { true })
    assertNull(phone.sync.syncAll().failure)
    assertEquals(1, cloud.server.rows("acc-B", F109Phone.PACKAGE, "preferiti").size)
    assertEquals(setOf("Foto"), phone.names())
  }

  @Test fun signingOutDetachesAndTheSameAccountComesBackWithoutAsking() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.favorites.create { text("nome", "Foto") }
    phone.sync.syncAll()
    phone.store.signOut()
    phone.client.refresh()
    assertEquals(SyncAlignment.Detached, PampaSyncAccount.align(phone.sync, phone.client.state.value) { error("niente domande") })
    assertEquals(setOf("Foto"), phone.names())
    phone.favorites.create { text("nome", "Fuori dall'account") }
    assertEquals(SyncAlignment.Attached("acc-A", merged = true), phone.signIn("acc-A"))
    assertNull(phone.sync.syncAll().failure)
    assertEquals(setOf("Foto", "Fuori dall'account"), phone.names())
    assertEquals(2, cloud.server.rows("acc-A", F109Phone.PACKAGE, "preferiti").size)
    assertEquals(SyncAlignment.Unchanged, PampaSyncAccount.align(phone.sync, phone.client.state.value) { error("niente domande") })
  }

  @Test fun theRemoteExitOfQ38ClearsTheServersAndDetachesTheRegistry() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    phone.signIn("acc-A")
    phone.client.onWiped { phone.sync.detach(clearing = setOf(F109Phone.SERVERS)) }
    phone.favorites.create { text("nome", "Foto") }
    phone.servers.create { text("nome", "NAS di casa") }
    phone.sync.syncAll()

    phone.store.remoteExit()

    assertTrue(phone.servers.state.value.records.isEmpty())
    assertEquals(setOf("Foto"), phone.names())
    assertEquals(SyncAccountLink(null, "acc-A", detached = true), phone.sync.accountLink())
    // Il relay non perde niente: rientrando, i server tornano.
    assertEquals(SyncAlignment.Attached("acc-A", merged = true), phone.signIn("acc-A"))
    assertNull(phone.sync.syncAll().failure)
    assertEquals(setOf("NAS di casa"), phone.names(phone.servers))
  }

  @Test fun theSyncDataNoticeBringsTheOtherPhonesChanges() = runBlocking {
    val cloud = F109Cloud()
    val phone = cloud.phone("telefono")
    val tablet = cloud.phone("tablet")
    phone.signIn()
    tablet.signIn()
    phone.favorites.load()
    phone.client.addChangeListener { what -> if (AccountProtocol.What.SYNC_DATA in what) phone.sync.syncAll() }
    tablet.favorites.create { text("nome", "Dal tablet") }
    tablet.sync.syncAll()
    phone.store.notifySyncData()
    assertEquals(setOf("Dal tablet"), phone.names())
  }
}
