package dev.antigravity.fluidengine.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.SyncState
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.9 · E-147 (adattata a Q-37, Q-38 e Q-39) · Il registro e l'account: svuotare uno spazio, staccare il registro
 * lasciando i dati, ricollegarlo con l'unione o senza; e Q-37, le rinascite di un ripristino. Tutto in una transazione,
 * ripetibile, con gli spazi aperti. Ogni account ha il suo relay in memoria: il «server» di quell'account.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncAccountF109Test {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val favorites = SyncSpaceId("preferiti")
  private val servers = SyncSpaceId("server")
  private val key = ByteArray(32) { (it * 5 + 1).toByte() }

  /** I relay degli account, e quante chiamate arrivano: col registro staccato non deve partire niente. */
  private class Cloud {
    val relays = HashMap<String, MemorySyncRelay>()
    var current = "acc-A"
    val calls = AtomicInteger()
    fun of(account: String) = relays.getOrPut(account) { MemorySyncRelay(now = { 1_795_000_000_000L }) }

    val relay = object : SyncSnapshotRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        calls.incrementAndGet()
        return of(current).pull(space, since, limit)
      }

      override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        calls.incrementAndGet()
        return of(current).pullSnapshot(space, since, limit)
      }

      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch): SyncPushResult {
        calls.incrementAndGet()
        return of(current).push(space, batch)
      }
    }
  }

  private class Recorder : SyncScheduler {
    var requested = 0
    var cancelled = 0
    override fun requestSync() { requested++ }
    override fun cancelSync() { cancelled++ }
  }

  private fun engine(cloud: Cloud, node: String, store: SyncStore = InMemorySyncStore(), scheduler: SyncScheduler = SyncScheduler.None) =
    FluidSync(store, cloud.relay, AesTestSealer(key), node, dispatcher = Dispatchers.IO, scheduler = scheduler)

  private fun names(space: SyncSpace): Set<String> = space.state.value.records.values.mapNotNull { it.text("nome") }.toSet()

  private fun liveRows(relay: MemorySyncRelay, space: SyncSpaceId) = relay.rows(space).filter { !it.deleted }

  @Test fun clearSpaceEmptiesOnlyThatSpaceWithItsQueueAndCursorAndIsRepeatable() = runBlocking {
    val cloud = Cloud()
    val sync = engine(cloud, "telefono")
    sync.attach("acc-A", merge = true)
    val fav = sync.space(favorites)
    val srv = sync.space(servers)
    fav.create { text("nome", "Foto") }
    srv.create { text("nome", "NAS") }
    sync.syncAll()
    srv.create { text("nome", "Mai partito") }
    assertEquals(1, srv.state.value.pending)

    sync.clearSpace(servers)
    sync.clearSpace(servers)

    assertTrue("lo spazio aperto si vede vuoto", srv.state.value.records.isEmpty())
    assertEquals(0, srv.state.value.pending)
    assertEquals(setOf("Foto"), names(fav))
    // La coda e' andata: niente «Mai partito» sul relay. Il cursore e' tornato a zero: le righe del relay tornano.
    srv.sync()
    assertEquals(1, liveRows(cloud.of("acc-A"), servers).size)
    assertEquals(setOf("NAS"), names(srv))
  }

  @Test fun detachKeepsLocalDataDropsQueuesAndStopsTheNetwork() = runBlocking {
    val cloud = Cloud()
    val recorder = Recorder()
    val sync = engine(cloud, "telefono", scheduler = recorder)
    sync.attach("acc-A", merge = true)
    val fav = sync.space(favorites)
    fav.create { text("nome", "Foto") }
    sync.syncAll()
    fav.create { text("nome", "In coda") }

    sync.detach()
    sync.detach()

    assertEquals(SyncAccountLink(attached = null, last = "acc-A", detached = true), sync.accountLink())
    assertTrue("annulla l'invio in attesa", recorder.cancelled >= 1)
    assertEquals(setOf("Foto", "In coda"), names(fav))
    // R-04 · La modifica in coda resta in coda: parte quando si ricollega lo stesso account.
    assertEquals(1, fav.state.value.pending)
    val before = cloud.calls.get()
    val report = sync.syncAll()
    assertEquals(before, cloud.calls.get())
    assertEquals(SyncFailure.Detached, (report.failure as? SyncFailure.Rejected)?.code)
    assertEquals(SyncState.ERROR, sync.status.value.state)
    // Si scrive ancora, in locale.
    assertTrue(fav.create { text("nome", "Da staccato") }.isNotEmpty())
    assertEquals(setOf("Foto", "In coda", "Da staccato"), names(fav))
  }

  @Test fun remoteExitForQ38ClearsTheServersAndDetachesInOneCall() = runBlocking {
    val cloud = Cloud()
    val sync = engine(cloud, "telefono")
    sync.attach("acc-A", merge = true)
    val fav = sync.space(favorites)
    val srv = sync.space(servers)
    fav.create { text("nome", "Foto") }
    srv.create { text("nome", "NAS") }
    sync.syncAll()

    sync.detach(clearing = setOf(servers))

    assertTrue(srv.state.value.records.isEmpty())
    assertEquals(setOf("Foto"), names(fav))
    assertTrue(sync.accountLink().detached)
    // Il relay non perde niente: l'uscita da remoto toglie solo dal telefono.
    assertEquals(1, liveRows(cloud.of("acc-A"), servers).size)
  }

  @Test fun reattachingTheSameAccountMergesWithoutDuplicates() = runBlocking {
    val cloud = Cloud()
    val recorder = Recorder()
    val sync = engine(cloud, "telefono", scheduler = recorder)
    sync.attach("acc-A", merge = true)
    val fav = sync.space(favorites)
    fav.create { text("nome", "Foto") }
    sync.syncAll()
    sync.detach()
    fav.create { text("nome", "Da staccato") }
    // Intanto un altro dispositivo dello stesso account aggiunge qualcosa.
    val other = engine(cloud, "tablet")
    other.attach("acc-A", merge = true)
    other.space(favorites).create { text("nome", "Dal tablet") }
    other.syncAll()

    val asked = recorder.requested
    sync.attach("acc-A", merge = true)
    assertTrue(recorder.requested > asked)
    assertEquals(SyncAccountLink("acc-A", "acc-A", false), sync.accountLink())
    assertNull(sync.syncAll().failure)

    assertEquals(setOf("Foto", "Da staccato", "Dal tablet"), names(fav))
    assertEquals(3, liveRows(cloud.of("acc-A"), favorites).size)
    assertEquals(0, fav.state.value.pending)
  }

  @Test fun anotherAccountWithoutMergeStartsFromItsServer() = runBlocking {
    for (store in listOf<SyncStore>(InMemorySyncStore(), SqliteSyncStore(context, "f109-nonunire.db"))) {
      val cloud = Cloud()
      val sync = engine(cloud, "telefono", store)
      sync.attach("acc-A", merge = true)
      val fav = sync.space(favorites)
      // Tante scritture in A: il cursore di A va avanti ben oltre le righe di B.
      repeat(6) { fav.create { text("nome", "A$it") } }
      sync.syncAll()
      sync.syncAll()
      val b = cloud.of("acc-B")
      val seeding = engine(cloud, "altro").also { cloud.current = "acc-B" }
      seeding.attach("acc-B", merge = true)
      seeding.space(favorites).create { text("nome", "B1") }
      seeding.syncAll()

      sync.detach()
      sync.attach("acc-B", merge = false)
      assertNull(sync.syncAll().failure)

      assertEquals("$store", setOf("B1"), names(fav))
      assertEquals(1, liveRows(b, favorites).size)
      assertEquals(SyncAccountLink("acc-B", "acc-B", false), sync.accountLink())
    }
  }

  @Test fun anotherAccountWithMergeBringsThisPhonesData() = runBlocking {
    val cloud = Cloud()
    val sync = engine(cloud, "telefono")
    sync.attach("acc-A", merge = true)
    val fav = sync.space(favorites)
    fav.create { text("nome", "Foto") }
    sync.syncAll()
    // Il cambio d'account senza un'uscita prima: attach stacca da solo.
    cloud.current = "acc-B"
    sync.attach("acc-B", merge = true)
    assertNull(sync.syncAll().failure)
    assertEquals(setOf("Foto"), liveRows(cloud.of("acc-B"), favorites).map { it.recordId }.toSet().let { ids -> ids.map { fav.state.value.records.getValue(it).text("nome")!! }.toSet() })
    assertEquals(1, liveRows(cloud.of("acc-A"), favorites).size)
  }

  @Test fun theFirstAttachOfARegistryAlreadyInUseChangesNothing() = runBlocking {
    val cloud = Cloud()
    val sync = engine(cloud, "telefono")
    val fav = sync.space(favorites)
    fav.create { text("nome", "Foto") }
    sync.syncAll()
    val pushes = cloud.of("acc-A").counts(favorites).first
    assertEquals(SyncAccountLink(null, null, false), sync.accountLink())
    sync.attach("acc-A", merge = true)
    sync.syncAll()
    assertEquals(pushes, cloud.of("acc-A").counts(favorites).first)
    assertEquals(SyncAccountLink("acc-A", "acc-A", false), sync.accountLink())
  }

  @Test fun theLinkSurvivesARestart() = runBlocking {
    val cloud = Cloud()
    val store = InMemorySyncStore()
    engine(cloud, "telefono", store).apply {
      attach("acc-A", merge = true)
      space(favorites).create { text("nome", "Foto") }
      syncAll()
      detach()
    }
    val again = engine(cloud, "telefono", store)
    assertEquals(SyncAccountLink(null, "acc-A", true), again.accountLink())
    val before = cloud.calls.get()
    assertEquals(SyncFailure.Detached, (again.syncAll().failure as? SyncFailure.Rejected)?.code)
    assertEquals(before, cloud.calls.get())
  }

  @Test fun restoreRebornsATombstoneThatReachesTheOtherDevices() = runBlocking {
    val cloud = Cloud()
    val phone = engine(cloud, "telefono").apply { attach("acc-A", merge = true) }
    val tablet = engine(cloud, "tablet").apply { attach("acc-A", merge = true) }
    val onPhone = phone.space(favorites)
    val onTablet = tablet.space(favorites)
    val id = onPhone.create { text("nome", "Foto") }
    phone.syncAll()
    tablet.syncAll()
    assertTrue(onTablet.delete(id))
    tablet.syncAll()
    phone.syncAll()
    assertTrue(onPhone.state.value.records.isEmpty())
    assertFalse("edit su una lapide non scrive", onPhone.edit(id) { text("nome", "Foto") })

    val restored = onPhone.restore(id) { text("nome", "Foto") }
    assertTrue(restored.reborn)
    assertTrue(restored.changed)
    assertNotEquals(id, restored.recordId)
    assertNull(phone.syncAll().failure)
    tablet.syncAll()
    assertEquals(setOf("Foto"), names(onTablet))
    assertEquals(setOf(restored.recordId), onTablet.state.value.records.keys)
  }

  @Test fun restoreOfALiveElementWritesInPlaceAsANewChange() = runBlocking {
    val cloud = Cloud()
    val phone = engine(cloud, "telefono").apply { attach("acc-A", merge = true) }
    val tablet = engine(cloud, "tablet").apply { attach("acc-A", merge = true) }
    val id = phone.space(favorites).create { text("nome", "Foto"); text("colore", "rosso") }
    phone.syncAll()
    tablet.syncAll()
    tablet.space(favorites).edit(id) { text("colore", "blu") }
    tablet.syncAll()
    phone.syncAll()
    // R-13 · Di serie un elemento vivo non si tocca: le modifiche fatte dopo il backup restano.
    assertEquals(SyncRestored(id, reborn = false, changed = false), phone.space(favorites).restore(id) { text("colore", "rosso") })
    assertEquals("blu", phone.space(favorites).state.value.records.getValue(id).text("colore"))
    val restored = phone.space(favorites).restore(id, onlyIfMissing = false) { text("nome", "Foto"); text("colore", "rosso") }
    assertEquals(SyncRestored(id, reborn = false, changed = true), restored)
    phone.syncAll()
    tablet.syncAll()
    assertEquals("rosso", tablet.space(favorites).state.value.records.getValue(id).text("colore"))
  }

  @Test fun restoreOfAnUnknownIdIsBornWithANewIdOnceTheSpaceHasBeenRead() = runBlocking {
    val cloud = Cloud()
    val phone = engine(cloud, "telefono")
    // R-05 · Mai letto dal relay: niente rinascita (sarebbe un doppione), si sincronizza prima.
    assertEquals(SyncRestored("dal-backup", reborn = false, changed = false, needsSync = true), phone.space(favorites).restore("dal-backup") { text("nome", "Foto") })
    assertTrue(phone.space(favorites).state.value.records.isEmpty())
    assertNull(phone.space(favorites).sync().failure)
    val restored = phone.space(favorites).restore("dal-backup") { text("nome", "Foto") }
    assertTrue(restored.reborn)
    assertEquals(setOf(restored.recordId), phone.space(favorites).state.value.records.keys)
  }

  @Test fun aFullQuotaIsNotOffline() {
    val status = SyncOverview(failure = SyncFailure.Rejected(SyncFailure.QuotaExceeded), failedSpaces = listOf(favorites), spaces = 1)
      .toSyncStatus(SyncPhrases())
    assertEquals(SyncState.ERROR, status.state)
    assertEquals(SyncPhrases().quotaFull, status.message)
    assertFalse(SyncReport(listOf(SyncSpaceReport(favorites, 0, 0, 0, 0, 0, 0, false, SyncFailure.Rejected(SyncFailure.QuotaExceeded)))).shouldRetry)
  }
}
