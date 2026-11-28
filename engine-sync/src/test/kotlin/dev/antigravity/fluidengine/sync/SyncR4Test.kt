package dev.antigravity.fluidengine.sync

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import dev.antigravity.fluidengine.sync.testing.FakeSyncRelay
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class SyncR4TestApp : Application(), FluidSyncHost {
  override lateinit var fluidSync: FluidSync
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = SyncR4TestApp::class)
class SyncR4Test {
  private val context: SyncR4TestApp = ApplicationProvider.getApplicationContext()
  private val spaceId = SyncSpaceId("spesa")
  private val relay = MemorySyncRelay(now = { 1_795_000_000_000L })

  private class RotatingSealer : SyncSealer {
    private val epochs = (1..2).associateWith { epoch -> AesTestSealer(ByteArray(32) { epoch.toByte() }) }
    var epoch = 1
    var readable = setOf(1, 2)

    override suspend fun seal(context: SyncSealContext, plaintext: ByteArray): SyncSealedPayload =
      SyncSealedPayload(epochs.getValue(epoch).seal(context, plaintext).bytes, epoch)

    override suspend fun open(context: SyncSealContext, payload: SyncSealedPayload): ByteArray {
      if (payload.keyVersion !in readable) throw SyncSealException("epoca non disponibile")
      return epochs.getValue(payload.keyVersion).open(context, payload)
    }
  }

  private fun engine(
    node: String,
    sealer: SyncSealer = RotatingSealer(),
    store: SyncStore = InMemorySyncStore(),
    net: SyncRelay = relay,
    config: SyncConfig = SyncConfig(),
  ) = FluidSync(store, net, sealer, node, dispatcher = Dispatchers.IO, config = config)

  private suspend fun work(sync: FluidSync): ListenableWorker.Result {
    context.fluidSync = sync
    return TestListenableWorkerBuilder<FluidSyncWorker>(context).build().doWork()
  }

  private fun encodedText(value: String): Regex {
    val size = ByteBuffer.allocate(Int.SIZE_BYTES).putInt(value.toByteArray(Charsets.UTF_8).size)
    val prefix = Regex.escape(size.array().toString(Charsets.ISO_8859_1))
    return Regex("(?<=$prefix)${Regex.escape(value)}(?=\\x00{4})")
  }

  @Test fun aPageWithMoreRowsMustAdvanceTheCursor() = runBlocking {
    var pulls = 0
    val stalled = object : SyncRelay by relay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult =
        SyncPullResult.Rows(emptyList(), since, hasMore = ++pulls == 1)
    }
    val space = engine("local", net = stalled).space(spaceId)
    assertEquals("relay_senza_progressi", (space.sync().failure as? SyncFailure.Rejected)?.code)
    assertEquals(1, pulls)
  }

  @Test fun workerRetriesAnUnreadableRowBeforeParkingIt() = runBlocking {
    val remote = engine("remote", RotatingSealer().apply { epoch = 2 }).space(spaceId)
    val blocked = remote.create { text("voce", "Pane") }
    assertNull(remote.sync().failure)
    val local = engine("local", RotatingSealer().apply { readable = setOf(1) })
    val space = local.space(spaceId)
    val healthy = space.create { text("voce", "Latte") }

    repeat(local.config.unreadableRetries - 1) {
      assertEquals(ListenableWorker.Result.retry(), work(local))
      assertTrue(space.state.value.unreadable.isEmpty())
      assertEquals(1, space.state.value.pending)
    }
    assertEquals(ListenableWorker.Result.success(), work(local))
    assertEquals(listOf(blocked), space.state.value.unreadable)
    assertEquals(0, space.state.value.pending)
    assertTrue(relay.rows(spaceId).any { it.recordId == healthy })
  }

  @Test fun unreadableRowDoesNotSkipTheRestOfItsCursorGroup() = runBlocking {
    val remoteKey = RotatingSealer()
    val remote = engine("remote", remoteKey).space(spaceId)
    remote.edit("initial") { text("voce", "Uova") }
    assertNull(remote.sync().failure)
    val grouped = object : SyncRelay by relay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        val rows = relay.rows(space).map { row ->
          SyncRemoteRow(row.recordId, row.version, row.deleted, row.payload, row.seq.coerceAtMost(2))
        }.filter { it.seq > since }
        return SyncPullResult.Rows(rows, rows.lastOrNull()?.seq ?: since, false)
      }
    }
    val local = engine("local", RotatingSealer().apply { readable = setOf(1) }, net = grouped).space(spaceId)
    assertNull(local.sync().failure)
    remote.edit("before") { text("voce", "Latte") }
    assertNull(remote.sync().failure)
    remoteKey.epoch = 2
    remote.edit("blocked") { text("voce", "Pane") }
    assertNull(remote.sync().failure)
    remoteKey.epoch = 1
    remote.edit("after") { text("voce", "Mele") }
    assertNull(remote.sync().failure)

    repeat(2) { assertEquals("unreadable", (local.sync().failure as? SyncFailure.Rejected)?.code) }
    assertNull(local.sync().failure)
    assertEquals(listOf("blocked"), local.state.value.unreadable)
    assertEquals("Mele", local.state.value.records["after"]?.text("voce"))
  }

  @Test fun parkedDirtyRowDoesNotFailAnOtherwiseSuccessfulSync() = runBlocking {
    val remoteKey = RotatingSealer()
    val remote = engine("remote", remoteKey).space(spaceId)
    val blocked = remote.create { text("voce", "Pane") }
    assertNull(remote.sync().failure)

    val localKey = RotatingSealer().apply { readable = setOf(1) }
    val net = FakeSyncRelay(relay)
    val local = engine("local", localKey, net = net, config = SyncConfig(pushBatchSize = 1, maxPushRounds = 1))
    val space = local.space(spaceId)
    assertNull(space.sync().failure)
    space.edit(blocked) { text("qui", "Jolly") }
    remoteKey.epoch = 2
    remote.edit(blocked) { text("voce", "Pane integrale") }
    assertNull(remote.sync().failure)
    val healthy = space.create { text("voce", "Latte") }

    repeat(local.config.unreadableRetries - 1) { space.sync() }
    val report = space.sync()
    assertNull(report.failure)
    assertEquals(listOf(blocked), report.unreadable)
    assertEquals("Jolly", space.state.value.records[blocked]?.text("qui"))
    assertEquals(1, space.state.value.pending)
    assertEquals(listOf(healthy), net.pushes.flatMap { it.changes }.map { it.recordId })
    assertEquals(ListenableWorker.Result.success(), work(local))
    assertEquals(1, net.pushes.size)

    remoteKey.epoch = 1
    remote.edit(blocked) { text("voce", "Pane con semi") }
    assertNull(remote.sync().failure)
    assertEquals(ListenableWorker.Result.success(), work(local))
    assertEquals(0, space.state.value.pending)
    assertTrue(space.state.value.unreadable.isEmpty())
    assertEquals("Jolly", space.state.value.records[blocked]?.text("qui"))
    assertEquals("Pane con semi", space.state.value.records[blocked]?.text("voce"))
    assertEquals(4L, relay.rows(spaceId).single { it.recordId == blocked }.version)
  }

  @Test fun workerDoesNotSucceedWithAnUnsentTail() = runBlocking {
    val sync = engine("local", config = SyncConfig(pushBatchSize = 2, maxPushRounds = 1))
    val space = sync.space(spaceId)
    repeat(7) { n -> space.create { integer("voce", n.toLong()) } }

    assertEquals(ListenableWorker.Result.retry(), work(sync))
    assertEquals(6, relay.rows(spaceId).size)
    assertEquals(1, space.state.value.pending)
    assertEquals(ListenableWorker.Result.success(), work(sync))
    assertEquals(7, relay.rows(spaceId).size)
    assertEquals(0, space.state.value.pending)
  }

  @Test fun cancelledSyncClearsBusyWhileALocalEditHoldsTheMutex() = runBlocking {
    val pulling = CompletableDeferred<Unit>()
    val net = object : SyncRelay by relay {
      override suspend fun pull(space: SyncSpaceId, since: Long, limit: Int): SyncPullResult {
        pulling.complete(Unit)
        awaitCancellation()
      }
    }
    val disk = InMemorySyncStore()
    val editing = CompletableDeferred<Unit>()
    val releaseEdit = CountDownLatch(1)
    val store = object : SyncStore {
      override fun <T> transaction(block: SyncStoreTransaction.() -> T): T = disk.transaction {
        val tx = this
        val held = object : SyncStoreTransaction by tx {
          override fun putRecord(space: String, record: SyncStoredRecord) {
            editing.complete(Unit)
            check(releaseEdit.await(10, TimeUnit.SECONDS))
            tx.putRecord(space, record)
          }
        }
        held.block()
      }
    }
    val sync = engine("local", store = store, net = net)
    val space = sync.space(spaceId)
    val syncing = launch { space.sync() }
    withTimeout(5_000) { pulling.await() }
    val edit = launch { space.create { text("voce", "Latte") } }
    try {
      withTimeout(5_000) { editing.await() }
      assertTrue(space.state.value.syncing)
      syncing.cancel()
      // Lascia al giro cancellato il tempo di arrivare alla pulizia mentre la scrittura ha ancora il mutex.
      withTimeoutOrNull(500) { syncing.join() }
    } finally {
      releaseEdit.countDown()
    }
    withTimeout(5_000) {
      syncing.join()
      edit.join()
    }
    assertFalse(space.state.value.syncing)
    assertFalse(sync.overview.value.syncing)
    assertEquals(1, space.state.value.pending)
  }

  @Test fun legacyInflightIsRewrittenBeforeRetryingTheSameBatch() = runBlocking {
    val sealer = RotatingSealer()
    val disk = InMemorySyncStore()
    val net = FakeSyncRelay(relay)
    val space = engine("local", sealer, disk, net).space(spaceId)
    val id = space.create { text("voce", "Dato riservato precedente 248913") }
    val document = space.document(id)!!
    val payload = sealer.seal(SyncSealContext(spaceId, id, 1), SyncDocumentCodec.encode(document))
    val through = disk.transaction { lastJournalSeq(spaceId.value, id) }
    // Formato 1, scritto dal codec della base R5 in questo ordine.
    val legacy = SyncDocumentCodec.write { out ->
      out.writeByte(1)
      SyncDocumentCodec.writeString(out, "invio-dalla-base-r5")
      out.writeInt(1)
      SyncDocumentCodec.writeString(out, id)
      out.writeLong(0)
      out.writeBoolean(false)
      out.writeBoolean(true)
      out.writeInt(payload.keyVersion)
      SyncDocumentCodec.writeBytes(out, payload.bytes)
      SyncDocumentCodec.writeDocument(out, document)
      out.writeLong(through)
    }
    disk.transaction { putMeta(spaceId.value, SyncSpace.MetaInflight, legacy) }

    net.dropPushResponses = 1
    assertEquals(SyncFailure.Offline, space.sync().failure)
    val rewritten = disk.transaction { meta(spaceId.value, SyncSpace.MetaInflight)!! }
    assertEquals(2, rewritten.first().toInt())
    val secret = encodedText("Dato riservato precedente 248913")
    assertTrue(secret.containsMatchIn(legacy.toString(Charsets.ISO_8859_1)))
    assertFalse(secret.containsMatchIn(rewritten.toString(Charsets.ISO_8859_1)))

    val restored = engine("local", sealer, disk, net).space(spaceId)
    assertNull(restored.sync().failure)
    assertEquals(0, restored.state.value.pending)
    assertEquals(listOf("invio-dalla-base-r5", "invio-dalla-base-r5"), net.pushes.map { it.idempotencyKey })
    assertEquals(listOf(payload, payload), net.pushes.map { it.changes.single().payload })
    assertEquals(1L, relay.rows(spaceId).single().version)
  }

  @Test fun inflightContainsNoCleartextAndReplaysAfterRestartAndKeyRotation() = runBlocking {
    val sent = "Canarino riservato della coda 934628"
    val later = "Modifica successiva 726481"
    val secret = encodedText(sent)
    val sealer = RotatingSealer()
    val net = FakeSyncRelay(relay)
    val name = "r4-inflight.db"
    val id = SqliteSyncStore(context, name).use { store ->
      val space = engine("local", sealer, store, net).space(spaceId)
      val id = space.create { text("voce", sent) }
      net.dropPushResponses = 1
      assertEquals(SyncFailure.Offline, space.sync().failure)
      assertTrue("il dato vero è leggibile nel registro locale", secret.containsMatchIn(
        SyncDocumentCodec.encode(space.document(id)!!).toString(Charsets.ISO_8859_1),
      ))
      val saved = store.transaction { meta(spaceId.value, SyncSpace.MetaInflight)!! }
      assertFalse("il metadato dell'invio contiene il dato vero", secret.containsMatchIn(saved.toString(Charsets.ISO_8859_1)))
      space.edit(id) { text("voce", later) }
      id
    }

    sealer.epoch = 2
    sealer.readable = setOf(2)
    SqliteSyncStore(context, name).use { store ->
      val space = engine("local", sealer, store, net).space(spaceId)
      val waiting = space.sync()
      assertEquals("seal", (waiting.failure as? SyncFailure.Rejected)?.code)
      assertEquals(1, space.state.value.pending)
      assertEquals(later, space.state.value.records[id]?.text("voce"))

      sealer.readable = setOf(1, 2)
      val result = space.sync()
      assertNull(result.failure)
      assertEquals(0, space.state.value.pending)
      assertEquals(later, space.state.value.records[id]?.text("voce"))
      val replays = net.pushes.take(3)
      assertEquals(1, replays.map { it.idempotencyKey }.distinct().size)
      assertEquals(1, replays.map { it.changes.single().payload }.distinct().size)
      assertEquals(listOf(1, 1, 1, 2), net.pushes.map { it.changes.single().payload!!.keyVersion })
      assertEquals(2L, relay.rows(spaceId).single().version)
    }
  }
}
