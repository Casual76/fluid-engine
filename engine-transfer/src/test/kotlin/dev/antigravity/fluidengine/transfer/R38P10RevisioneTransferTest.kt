package dev.antigravity.fluidengine.transfer

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.FluidConditions
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceCatalog
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceConsent
import dev.antigravity.fluidengine.foundation.transfer.FluidResourceFile
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePack
import dev.antigravity.fluidengine.foundation.transfer.FluidResourcePackState
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferFailure
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * R38 · pacchetto 10, dopo la revisione (prove del revisore capovolte e completate): E-122 dopo un errore di rete (M1),
 * «togli» coi file in comune di un pacchetto chiesto (R6), gli indirizzi con le credenziali (M2), gli id dei pacchetti
 * (R5).
 */
class R38P10RevisioneTransferTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val gets = CopyOnWriteArrayList<RecordedRequest>()
  private val served = Random(5).nextBytes(64 * 1024)
  private val opened = ArrayList<FluidTransfers>()
  private var conditions = FluidConditions(online = true, connected = true)

  @Before fun setUp() {
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        gets += request
        val response = MockResponse().setResponseCode(200).setBody(Buffer().write(served))
        // Il primo scaricamento si interrompe a meta' (un errore di rete), poi il server da' sempre un file sbagliato.
        if (request.path == "/rete-poi-sbagliato" && gets.size == 1) response.socketPolicy = SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY
        return response
      }
    }
    server.start()
    folder = Files.createTempDirectory("r38-p10-rev").toFile()
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun queue(): FluidTransfers = FluidTransfers(
    store = InMemoryFluidTransferStore(),
    conditions = { conditions },
    config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
    dispatcher = Dispatchers.IO,
    conditionChanges = null,
  ).also(opened::add)

  private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  /** M1 · Un errore di rete prima non consuma il tentativo nuovo da zero dopo un file sbagliato. */
  @Test fun `E122 dopo un errore di rete un file sbagliato ha ancora il suo scaricamento da zero`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(
      FluidTransferRequest.download(
        url = server.url("/rete-poi-sbagliato").toString(), target = File(folder, "x.bin"), title = "X", id = "x",
        expectedBytes = served.size.toLong(), sha256 = "0".repeat(64), maxIntegrityRetries = 1,
      ),
    )
    repeat(8) {
      transfers.settle()
      transfers.runQueue()
    }
    val item = transfers.item("x")!!
    assertEquals(FluidTransferState.Failed, item.state)
    assertEquals(FluidTransferFailure.Integrity, item.failure?.kind)
    // Il primo si taglia, il secondo riprende col Range e arriva sbagliato, il terzo e' l'unico nuovo da zero.
    assertEquals(gets.map { it.getHeader("Range") }.toString(), 3, gets.size)
    assertTrue(gets[1].getHeader("Range") != null)
    assertNull("lo scaricamento dopo il file sbagliato e' da zero", gets[2].getHeader("Range"))
  }

  /** R6 · Togli A non tocca lo scaricamento del file in comune di C, che la persona ha chiesto. */
  @Test fun `E117 togli A lascia lo scaricamento di C, anche con un deposito riaperto`() = runBlocking {
    conditions = FluidConditions(online = true, connected = true, metered = true) // tutto resta in attesa del Wi-Fi
    val shared = Random(9).nextBytes(4096)
    val own = Random(10).nextBytes(4096)
    fun file(path: String, body: ByteArray) = FluidResourceFile(path, sha(body), body.size.toLong(), server.url("/$path").toString())
    val a = FluidResourcePack("pack-a", "A", "1", "MIT", listOf(file("a.bin", own), file("shared.bin", shared)))
    val c = FluidResourcePack("pack-c", "C", "1", "MIT", listOf(file("shared.bin", shared)))
    val catalog = FluidResourceCatalog(listOf(a, c))
    val transfers = queue()
    val root = File(folder, "res")
    FluidResourcePacks(catalog, root, transfers, freeSpace = { Long.MAX_VALUE / 4 }).apply {
      install("pack-a", FluidResourceConsent.givenByUser(1_000_000L))
      install("pack-c", FluidResourceConsent.givenByUser(1_000_000L))
    }
    transfers.settle()
    // Un'altra schermata apre il deposito di nuovo: i pacchetti chiesti sono scritti sul disco.
    val packs = FluidResourcePacks(catalog, root, transfers, freeSpace = { Long.MAX_VALUE / 4 })
    assertEquals(FluidResourcePackState.Downloading, packs.status("pack-c").state)
    packs.remove("pack-a")
    transfers.settle()
    assertEquals(FluidResourcePackState.Downloading, packs.status("pack-c").state)
    assertEquals(listOf("fluid-resource:${sha(shared)}"), transfers.items.value.map { it.id })
    // Togliendo anche C, il file in comune se ne va.
    packs.remove("pack-c")
    transfers.settle()
    assertTrue(transfers.items.value.isEmpty())
  }

  /** N2 · Un pacchetto gia' pronto perche' i blob erano gia' sul disco viene ricordato in requested(). */
  @Test fun `E117 install su pacchetto gia' pronto lo ricorda fra i chiesti`() = runBlocking {
    val shared = Random(19).nextBytes(4096)
    val own = Random(20).nextBytes(4096)
    val root = File(folder, "res-ready")
    fun file(path: String, body: ByteArray) = FluidResourceFile(path, sha(body), body.size.toLong(), server.url("/$path").toString())
    val a = FluidResourcePack("pack-a", "A", "1", "MIT", listOf(file("a.bin", own), file("shared.bin", shared)))
    val c = FluidResourcePack("pack-c", "C", "1", "MIT", listOf(file("shared.bin", shared)))
    val catalog = FluidResourceCatalog(listOf(a, c))
    // I blob di A (compreso quello condiviso con C) sono gia' sul disco.
    root.mkdirs()
    File(root, sha(own)).writeBytes(own)
    File(root, sha(shared)).writeBytes(shared)
    val transfers = queue()
    val packs = FluidResourcePacks(catalog, root, transfers, freeSpace = { Long.MAX_VALUE / 4 })
    val res = packs.install("pack-c", FluidResourceConsent.givenByUser(1_000_000L))
    assertTrue(res.alreadyReady)
    assertTrue("pack-c deve risultare chiesto: ${packs.requested()}", "pack-c" in packs.requested())
    val reopened = FluidResourcePacks(catalog, root, transfers, freeSpace = { Long.MAX_VALUE / 4 })
    assertTrue("pack-c resta chiesto sul deposito riaperto", "pack-c" in reopened.requested())
  }

  /** M2 · Un indirizzo con le credenziali (userinfo) non passa, in chiaro e in https. */
  @Test fun `E117 un indirizzo con userinfo si rifiuta`() {
    for (url in listOf("http://localhost:80@example.com/x.bin", "https://user:pw@example.org/x.bin", "http://127.0.0.1@example.com/x")) {
      val error = runCatching { FluidResourceFile("x.bin", "a".repeat(64), 1L, url) }.exceptionOrNull()
      assertTrue(url, error is IllegalArgumentException)
    }
    FluidResourceFile("x.bin", "a".repeat(64), 1L, "http://127.0.0.1:8080/x.bin")
    FluidResourceFile("x.bin", "a".repeat(64), 1L, "https://huggingface.co/a/b/resolve/c/x.bin")
  }

  /** R5 · Gli id dei pacchetti non hanno `..`, separatori o punti in testa e in coda. */
  @Test fun `E117 gli id dei pacchetti non escono dal loro nome`() {
    val file = FluidResourceFile("x.bin", "a".repeat(64), 1L, "https://example.org/x.bin")
    for (id in listOf("..", ".", ".a", "a.", "a..b", "a/b", "a\\b", "..a")) {
      val error = runCatching { FluidResourcePack(id, "X", "1", "MIT", listOf(file)) }.exceptionOrNull()
      assertTrue("«$id»", error is IllegalArgumentException)
    }
    FluidResourcePack("nano-v1", "X", "1", "MIT", listOf(file))
    FluidResourcePack("dev.pampa.motori_2", "X", "1", "MIT", listOf(file))
  }
}

/** R38 · pacchetto 10 dopo la revisione · R1: la coda resta allo schema 1, e un engine R37 la apre e la scrive ancora. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38P10RevisioneStoreTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  private val r37Schema = """
    CREATE TABLE transfers (
      id TEXT PRIMARY KEY NOT NULL, direction TEXT NOT NULL, url TEXT NOT NULL, path TEXT NOT NULL, title TEXT NOT NULL,
      subtitle TEXT, expected INTEGER NOT NULL, sha256 TEXT, wifi_only INTEGER NOT NULL, charging_only INTEGER NOT NULL,
      work TEXT NOT NULL, tag TEXT, mime TEXT, method TEXT NOT NULL, resumable_upload INTEGER NOT NULL,
      state TEXT NOT NULL, done INTEGER NOT NULL, total INTEGER NOT NULL, validator TEXT, resumable INTEGER NOT NULL,
      failure_kind TEXT, failure_retryable INTEGER, failure_code INTEGER, failure_message TEXT, waiting TEXT,
      attempts INTEGER NOT NULL, forced INTEGER NOT NULL, created INTEGER NOT NULL, updated INTEGER NOT NULL,
      finished INTEGER, upload_acked INTEGER NOT NULL
    )
  """.trimIndent()

  private val states = listOf("failed", "conflict", "review", "running", "queued", "paused", "waiting", "completed", "cancelled")

  private fun writeFullR37Queue(name: String) {
    val file = File(context.noBackupFilesDir, name)
    file.parentFile?.mkdirs()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL(r37Schema)
      states.forEachIndexed { i, state ->
        val dir = if (state == "review") "upload" else "download"
        val kind = when (state) { "failed" -> "'integrity'"; "conflict" -> "'conflict'"; else -> "NULL" }
        val finished = if (state == "completed" || state == "cancelled") "${100 + i}" else "NULL"
        db.execSQL(
          """
          INSERT INTO transfers VALUES ('t-$state', '$dir', 'https://example.org/$state', '${File(context.filesDir, "$state.bin").absolutePath}',
            'T $state', NULL, 1000, NULL, 0, 0, 'large-download|1|1|0|0|0|0', 'tag', NULL, '${if (dir == "upload") "PUT" else "GET"}', 0,
            '$state', 500, 1000, NULL, 1, $kind, 1, NULL, NULL, NULL, 2, 0, ${10 + i}, 20, $finished, 0)
          """.trimIndent(),
        )
      }
      db.version = 1
    }
  }

  /** La prova del revisore: una coda R37 piena si rilegge tutta, e E-123 vale dopo. */
  @Test fun `una coda R37 piena si migra e E-123 si applica dopo`() = runBlocking {
    writeFullR37Queue("r37-piena.db")
    val store = SqliteFluidTransferStore(context, "r37-piena.db")
    val loaded = store.load()
    assertEquals(states.size, loaded.size)
    val transfers = FluidTransfers(
      store = store,
      conditions = { FluidConditions(online = false, connected = false) },
      config = FluidTransferConfig(),
      dispatcher = Dispatchers.IO,
      conditionChanges = null,
    )
    try {
      transfers.settle()
      assertEquals(FluidTransferState.Queued, transfers.item("t-running")!!.state)
      for (state in states) {
        val old = loaded.single { it.id == "t-$state" }.request
        transfers.enqueue(old.copy(title = "nuovo", maxIntegrityRetries = 1), replaceFailed = true)
      }
      transfers.settle()
      val after = states.associateWith { transfers.item("t-$it")!! }
      for (s in listOf("failed", "conflict", "review", "completed", "cancelled")) assertEquals("nuovo", after.getValue(s).title)
      for (s in listOf("running", "queued", "paused", "waiting")) assertEquals("T $s", after.getValue(s).title)
    } finally {
      transfers.close()
    }
    val again = SqliteFluidTransferStore(context, "r37-piena.db")
    assertEquals(1, again.load().single { it.id == "t-failed" }.request.maxIntegrityRetries)
    again.close()
  }

  /** Il ritorno alla R37: il suo helper e' alla versione 1, senza onDowngrade, e scrive senza la colonna nuova. */
  private class R37Helper(context: Context, path: String) : SQLiteOpenHelper(context, path, null, 1) {
    override fun onCreate(db: SQLiteDatabase) = Unit
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
  }

  @Test fun `dopo la R38 un engine R37 apre e scrive ancora la coda, e la R38 la rilegge`() {
    writeFullR37Queue("r37-ritorno.db")
    SqliteFluidTransferStore(context, "r37-ritorno.db").apply {
      val record = load().single { it.id == "t-failed" }
      save(record.copy(request = record.request.copy(maxIntegrityRetries = 1)))
      close()
    }
    val path = File(context.noBackupFilesDir, "r37-ritorno.db").absolutePath
    SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY).use { assertEquals("lo schema resta alla versione 1", 1, it.version) }
    val r37 = R37Helper(context, path)
    assertEquals(states.size, r37.readableDatabase.rawQuery("SELECT id FROM transfers", null).use { it.count })
    // La R37 riscrive una riga con le sue colonne (CONFLICT_REPLACE, senza max_integrity_retries).
    val values = ContentValues().apply {
      put("id", "t-failed"); put("direction", "download"); put("url", "https://example.org/r37"); put("path", "/x")
      put("title", "dalla R37"); put("expected", 1000); put("wifi_only", 0); put("charging_only", 0)
      put("work", "large-download|1|1|0|0|0|0"); put("method", "GET"); put("resumable_upload", 0); put("state", "queued")
      put("done", 0); put("total", 1000); put("resumable", 1); put("attempts", 0); put("forced", 0); put("created", 1)
      put("updated", 2); put("upload_acked", 0)
    }
    assertTrue(r37.writableDatabase.insertWithOnConflict("transfers", null, values, SQLiteDatabase.CONFLICT_REPLACE) >= 0)
    r37.close()
    val back = SqliteFluidTransferStore(context, "r37-ritorno.db")
    val row = back.load().single { it.id == "t-failed" }
    assertEquals("dalla R37", row.request.title)
    assertNull("la R37 non conosce il tetto: torna quello di serie", row.request.maxIntegrityRetries)
    back.close()
  }

  @Test fun `una coda nuova nasce alla versione 1 con la colonna`() {
    val store = SqliteFluidTransferStore(context, "r38-nuova.db")
    store.load()
    store.close()
    SQLiteDatabase.openDatabase(File(context.noBackupFilesDir, "r38-nuova.db").path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
      assertEquals(1, db.version)
      val columns = db.rawQuery("PRAGMA table_info(transfers)", null).use { c -> generateSequence { if (c.moveToNext()) c.getString(1) else null }.toList() }
      assertTrue(columns.toString(), "max_integrity_retries" in columns)
      assertFalse(columns.isEmpty())
    }
  }
}
