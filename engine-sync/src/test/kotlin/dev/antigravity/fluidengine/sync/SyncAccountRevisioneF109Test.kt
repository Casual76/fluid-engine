package dev.antigravity.fluidengine.sync

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * F10.9 · Dopo la revisione indipendente (R-01, R-02, R-03, R-04, R-05, R-13): le prove del revisore
 * (`RevisioneF109SyncTest`), fatte permanenti, e quelle nuove.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SyncAccountRevisioneF109Test {
  private val favorites = SyncSpaceId("preferiti")
  private val servers = SyncSpaceId("server")
  private val key = ByteArray(32) { (it * 5 + 1).toByte() }

  private fun engine(relay: SyncRelay, node: String) =
    FluidSync(InMemorySyncStore(), relay, AesTestSealer(key), node, dispatcher = Dispatchers.IO)

  private fun names(space: SyncSpace): List<String> = space.state.value.records.values.mapNotNull { it.text("nome") }.sorted()

  /** R-03 (ritirato dal revisore, tenuto come prova) · Una cancellazione fatta da staccato non torna indietro. */
  @Test fun aDeletionMadeWhileDetachedStays() = runBlocking {
    val relay = MemorySyncRelay(now = { 1_795_000_000_000L })
    val phone = engine(relay, "telefono")
    phone.attach("acc-A", merge = true)
    val fav = phone.space(favorites)
    val id = fav.create { text("nome", "Foto") }
    fav.create { text("nome", "Musica") }
    phone.syncAll()
    phone.detach()
    fav.delete(id)
    phone.attach("acc-A", merge = true)
    assertNull(phone.syncAll().failure)
    assertEquals(listOf("Musica"), names(fav))
    assertTrue(relay.rows(favorites).single { it.recordId == id }.deleted)
  }

  /** R-04 · Una cancellazione in coda quando arriva detach() resta, e parte al rientro con lo stesso account. */
  @Test fun aDeletionQueuedAtDetachStaysAndReachesTheRelay() = runBlocking {
    val relay = MemorySyncRelay(now = { 1_795_000_000_000L })
    val phone = engine(relay, "telefono")
    phone.attach("acc-A", merge = true)
    val fav = phone.space(favorites)
    val id = fav.create { text("nome", "Foto") }
    phone.syncAll()
    fav.delete(id)
    phone.detach()
    assertEquals("in coda anche da staccato", 1, fav.state.value.pending)
    phone.attach("acc-A", merge = true)
    assertNull(phone.syncAll().failure)
    assertEquals(emptyList<String>(), names(fav))
    assertTrue(relay.rows(favorites).single { it.recordId == id }.deleted)
  }

  /** R-05 · Q-37 su un telefono nuovo: il ripristino prima della prima sincronizzazione non fa doppioni. */
  @Test fun restoreBeforeTheFirstSyncMakesNoDuplicates() = runBlocking {
    val relay = MemorySyncRelay(now = { 1_795_000_000_000L })
    val old = engine(relay, "vecchio")
    old.attach("acc-A", merge = true)
    val id = old.space(favorites).create { text("nome", "Foto") }
    old.syncAll()

    val fresh = engine(relay, "nuovo")
    fresh.attach("acc-A", merge = true)
    val first = fresh.space(favorites).restore(id) { text("nome", "Foto") }
    assertTrue(first.needsSync)
    assertFalse(first.changed)
    fresh.syncAll()
    // Dopo la lettura l'elemento c'e' vivo: il ripristino non lo tocca.
    assertEquals(SyncRestored(id, reborn = false, changed = false), fresh.space(favorites).restore(id) { text("nome", "Foto") })
    fresh.syncAll()
    assertEquals("doppione dopo il ripristino", listOf("Foto"), names(fresh.space(favorites)))
  }

  /** R-02 · Il conto dei dati solo locali: da staccato, mai partiti, cambiati qui; quelli gia' sul relay non contano. */
  @Test fun localOnlyCountsWhatNoAccountHas() = runBlocking {
    val relay = MemorySyncRelay(now = { 1_795_000_000_000L })
    val phone = engine(relay, "telefono")
    phone.attach("acc-A", merge = true)
    val fav = phone.space(favorites)
    val onServer = fav.create { text("nome", "Sul server") }
    val changed = fav.create { text("nome", "Da cambiare") }
    phone.space(servers).create { text("nome", "NAS") }
    phone.syncAll()
    assertEquals(emptyMap<SyncSpaceId, Int>(), phone.localOnlyCounts())
    fav.create { text("nome", "Mai partito") }
    phone.detach()
    fav.create { text("nome", "Da staccato") }
    fav.edit(changed) { text("nome", "Cambiato da staccato") }
    val before = phone.localOnlyCounts()
    assertEquals(mapOf(favorites to 3), before)
    // Leggerlo non cambia niente.
    assertEquals(before, phone.localOnlyCounts())
    assertTrue(fav.state.value.records.containsKey(onServer))
  }

  /** R-02 · Q-39 · «Non unire» toglie anche i dati solo locali (con l'avviso); «Unisci» li tiene e li porta. */
  @Test fun dontMergeRemovesThemMergeKeepsThem() = runBlocking {
    for (merge in listOf(false, true)) {
      val relayA = MemorySyncRelay(now = { 1_795_000_000_000L })
      val relayB = MemorySyncRelay(now = { 1_795_000_000_000L })
      var target = relayA
      val relay = object : SyncSnapshotRelay {
        override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int) = target.pull(space, since, limit)
        override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int) = target.pullSnapshot(space, since, limit)
        override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = target.push(space, batch)
      }
      val phone = engine(relay, "telefono")
      phone.attach("acc-A", merge = true)
      val fav = phone.space(favorites)
      fav.create { text("nome", "Di A") }
      phone.syncAll()
      phone.detach()
      fav.create { text("nome", "Solo qui") }
      assertEquals(mapOf(favorites to 1), phone.localOnlyCounts())
      target = relayB
      phone.attach("acc-B", merge = merge)
      assertNull(phone.syncAll().failure)
      if (merge) {
        assertEquals(listOf("Di A", "Solo qui"), names(fav))
        assertEquals(2, relayB.rows(favorites).size)
      } else {
        assertEquals(emptyList<String>(), names(fav))
        assertTrue(relayB.rows(favorites).isEmpty())
        assertEquals(emptyMap<SyncSpaceId, Int>(), phone.localOnlyCounts())
      }
    }
  }

  /**
   * R-01 · detach() non aspetta una sincronizzazione ferma (qui: il relay che aspetta, come una richiesta di token allo
   * Store che aspetta chi chiama detach). La sincronizzazione finisce con «staccato», lo spazio da svuotare si svuota.
   */
  @Test fun detachDoesNotWaitForASyncStuckInTheRelay() = runBlocking {
    val relay = MemorySyncRelay(now = { 1_795_000_000_000L })
    val entered = CountDownLatch(1)
    val never = CompletableDeferred<Unit>()
    var stuck = false
    val blocking = object : SyncSnapshotRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        if (stuck) {
          entered.countDown()
          never.await()
        }
        return relay.pull(space, since, limit)
      }
      override suspend fun pullSnapshot(space: SyncSpaceId, since: Long, limit: Int) = relay.pullSnapshot(space, since, limit)
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = relay.push(space, batch)
    }
    val phone = engine(blocking, "telefono")
    phone.attach("acc-A", merge = true)
    phone.space(servers).create { text("nome", "NAS") }
    phone.syncAll()
    stuck = true
    val syncing = async(Dispatchers.IO) { phone.space(servers).sync() }
    assertTrue(entered.await(10, TimeUnit.SECONDS))
    withTimeout(10_000) { phone.detach(clearing = setOf(servers)) }
    val report = withTimeout(10_000) { syncing.await() }
    assertEquals(SyncFailure.Detached, (report.failure as? SyncFailure.Rejected)?.code)
    assertTrue(phone.space(servers).state.value.records.isEmpty())
    assertTrue(phone.accountLink().detached)
  }

  /**
   * FIX-1 (guardia in `FluidSync.detach`) · Se un relay chiamasse per errore `detach()` direttamente dentro la
   * coroutine `work` della sincronizzazione, fallisce subito con `IllegalStateException` invece di scrivere
   * `detached = true` e auto-annullarsi lasciando `server` pieno.
   */
  @Test fun detachCalledFromInsideSyncWorkFailsLoudlyWithoutHalfDetaching() = runBlocking {
    lateinit var phone: FluidSync
    val relay = object : SyncRelay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        phone.detach(clearing = setOf(servers))
        return SyncPullResult.Rows(emptyList(), since, false, 0L)
      }
      override suspend fun push(space: SyncSpaceId, batch: SyncPushBatch) = SyncPushResult(emptyList(), emptyList(), 0L)
    }
    phone = engine(relay, "telefono")
    phone.attach("acc-A", merge = true)
    phone.space(servers).create { text("nome", "NAS") }
    var caught: IllegalStateException? = null
    try {
      phone.space(servers).sync()
    } catch (e: IllegalStateException) {
      caught = e
    }
    assertTrue("attesa IllegalStateException su detach() dentro sync()", caught != null)
    assertFalse("non doveva restare staccato a meta'", phone.accountLink().detached)
    assertEquals(listOf("NAS"), names(phone.space(servers)))
  }
}
