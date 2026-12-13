package dev.antigravity.fluidengine.transfer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidengine.foundation.FluidWork
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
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
 * R38 · E-122 (Pampa Archive). Un server che da' **sempre** un file sbagliato: con `maxIntegrityRetries = 1` gli
 * scaricamenti interi sono due in tutto (uno nuovo da zero, poi l'errore); di serie quattro, come prima (3 tentativi).
 */
class R38E122IntegrityRetryTest {
  private lateinit var server: MockWebServer
  private lateinit var folder: File
  private val served = Random(122).nextBytes(64 * 1024)
  private val opened = ArrayList<FluidTransfers>()

  /** Le richieste GET arrivate al server: una per ogni scaricamento intero. */
  private val gets = CopyOnWriteArrayList<RecordedRequest>()

  @Before fun setUp() {
    server = MockWebServer()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        gets += request
        return MockResponse().setResponseCode(200).setBody(Buffer().write(served))
      }
    }
    server.start()
    folder = Files.createTempDirectory("e122").toFile()
  }

  @After fun tearDown() {
    opened.forEach { it.close() }
    server.shutdown()
    folder.deleteRecursively()
  }

  private fun queue(): FluidTransfers = FluidTransfers(
    store = InMemoryFluidTransferStore(),
    conditions = { dev.antigravity.fluidengine.foundation.FluidConditions(online = true, connected = true) },
    config = FluidTransferConfig(progressIntervalMillis = 50L, conditionsCheckMillis = 50L),
    dispatcher = Dispatchers.IO,
    conditionChanges = null,
  ).also(opened::add)

  /** Un'impronta che il server non dara' mai. */
  private val wrongSha = "0".repeat(64)

  private fun request(maxIntegrityRetries: Int?, sha: String? = wrongSha, expected: Long = served.size.toLong()) =
    FluidTransferRequest.download(
      url = server.url("/pandoc.wasm").toString(),
      target = File(folder, "pandoc.wasm"),
      title = "Pandoc",
      id = "pandoc",
      expectedBytes = expected,
      sha256 = sha,
      maxIntegrityRetries = maxIntegrityRetries,
    )

  /** Fa girare la coda finche' il trasferimento non e' fermo per sempre (non riuscito o finito). */
  private suspend fun FluidTransfers.drain(id: String): Int {
    var rounds = 0
    while (rounds < 10) {
      rounds++
      runQueue()
      val state = item(id)!!.state
      if (state == FluidTransferState.Failed || state.finished) return rounds
    }
    error("non si ferma: ${item(id)}")
  }

  @Test fun `con 1 due scaricamenti in tutto, poi l'errore`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request(maxIntegrityRetries = 1))
    transfers.settle()
    transfers.drain("pandoc")
    val item = transfers.item("pandoc")!!
    assertEquals(FluidTransferState.Failed, item.state)
    assertEquals(FluidTransferFailure.Integrity, item.failure?.kind)
    assertEquals(2, gets.size)
    assertEquals(2, item.attempts)
    // Il nuovo tentativo e' da zero: nessun Range, e il file sbagliato non e' mai diventato il file.
    assertTrue(gets.all { it.getHeader("Range") == null })
    assertFalse(File(folder, "pandoc.wasm").exists())
    assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".part") })
  }

  @Test fun `di serie quattro scaricamenti, come prima`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request(maxIntegrityRetries = null))
    transfers.settle()
    transfers.drain("pandoc")
    assertEquals(FluidTransferState.Failed, transfers.item("pandoc")!!.state)
    assertEquals(4, gets.size)
  }

  @Test fun `con 0 un solo scaricamento`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request(maxIntegrityRetries = 0))
    transfers.settle()
    assertEquals(1, transfers.drain("pandoc"))
    assertEquals(1, gets.size)
  }

  @Test fun `anche il peso sbagliato e' un errore d'integrita' col suo tetto`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request(maxIntegrityRetries = 1, sha = null, expected = served.size + 1L))
    transfers.settle()
    transfers.drain("pandoc")
    assertEquals(FluidTransferFailure.Integrity, transfers.item("pandoc")!!.failure?.kind)
    assertEquals(2, gets.size)
  }

  @Test fun `Riprova azzera il conto e rifa' i due tentativi`() = runBlocking {
    val transfers = queue()
    transfers.enqueue(request(maxIntegrityRetries = 1))
    transfers.settle()
    transfers.drain("pandoc")
    transfers.retry("pandoc")
    transfers.settle()
    transfers.drain("pandoc")
    assertEquals(4, gets.size)
  }

  @Test fun `un tetto negativo non si accetta`() {
    val error = runCatching { request(maxIntegrityRetries = -1) }.exceptionOrNull()
    assertTrue(error is IllegalArgumentException)
  }

  // -----------------------------------------------------------------------------------------------------------------
  // Le firme della R37 (compatibilita' binaria, regola 0.3 del piano)
  // -----------------------------------------------------------------------------------------------------------------

  private val r37Params: List<Class<*>> = listOf(
    String::class.java, FluidTransferDirection::class.java, String::class.java, File::class.java, String::class.java,
    String::class.java, Long::class.javaPrimitiveType!!, String::class.java, Boolean::class.javaPrimitiveType!!,
    Boolean::class.javaPrimitiveType!!, FluidWork::class.java, String::class.java, String::class.java, String::class.java,
    Boolean::class.javaPrimitiveType!!,
  )

  private val defaultsTail = listOf(Int::class.javaPrimitiveType!!, Class.forName("kotlin.jvm.internal.DefaultConstructorMarker"))

  @Test fun `il costruttore e il copy della R37 restano nel bytecode`() {
    val type = FluidTransferRequest::class.java
    type.getConstructor(*r37Params.toTypedArray())
    type.getConstructor(*(r37Params + defaultsTail).toTypedArray())
    type.getConstructor(*(r37Params + Integer::class.java).toTypedArray())
    val copy = type.getMethod("copy", *r37Params.toTypedArray())
    assertEquals(type, copy.returnType)
    type.getMethod("copy", *(r37Params + Integer::class.java).toTypedArray())
    // Il `copy$default` statico di prima: (oggetto, 15 campi, maschera, Object).
    val r37Default = type.declaredMethods.filter { it.name == "copy\$default" }
      .map { it.parameterTypes.toList() }
    assertTrue(r37Default.toString(), listOf(type) + r37Params + listOf(Int::class.javaPrimitiveType!!, Any::class.java) in r37Default)
    for (i in 1..15) type.getMethod("component$i")
    assertEquals(Integer::class.java, type.getMethod("component16").returnType)
  }

  @Test fun `il copy della R37 tiene il tetto che c'era`() {
    val original = request(maxIntegrityRetries = 1)
    val oldCopy = FluidTransferRequest::class.java.getMethod("copy", *r37Params.toTypedArray())
    val args = arrayOf<Any?>(
      "altro", original.direction, original.url, original.file, "Altro", null, 10L, null, true, false, original.work, null,
      null, "GET", false,
    )
    val copied = oldCopy.invoke(original, *args) as FluidTransferRequest
    assertEquals("altro", copied.id)
    assertEquals(1, copied.maxIntegrityRetries)
    assertTrue(copied.wifiOnly)
  }

  @Test fun `download della R37 resta, senza il tetto`() {
    val companion = FluidTransferRequest.Companion::class.java
    val params = listOf(
      String::class.java, File::class.java, String::class.java, String::class.java, String::class.java,
      Long::class.javaPrimitiveType!!, String::class.java, Boolean::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!,
      FluidWork::class.java, String::class.java,
    )
    val old = companion.getMethod("download", *params.toTypedArray())
    val made = old.invoke(FluidTransferRequest.Companion, "https://example.org/a", File(folder, "a"), "A", "a", null, -1L, null, false, false, FluidWork.LargeDownload, null) as FluidTransferRequest
    assertNull(made.maxIntegrityRetries)
    companion.getMethod("download", *(params + Integer::class.java).toTypedArray())
    val defaults = companion.declaredMethods.filter { it.name == "download\$default" }.map { it.parameterCount }
    // La R37 (11 parametri) e la R38 (12), ciascuna con il destinatario, la maschera e l'Object finale.
    assertTrue(defaults.toString(), 14 in defaults && 15 in defaults)
  }
}

/**
 * R38 · E-122: la colonna nuova del deposito su SQLite e la migrazione di una coda **della R37** (versione 1 dello schema,
 * scritta qui con la sua `CREATE TABLE` di allora): si rilegge tutta, col tetto nullo, e poi si scrive col tetto nuovo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class R38E122StoreMigrationTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Lo schema della R37 (`FluidTransferStore.kt`, versione 1), copiato com'era. */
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

  private fun writeR37Queue(name: String): File {
    val file = File(context.noBackupFilesDir, name)
    file.parentFile?.mkdirs()
    SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
      db.execSQL(r37Schema)
      db.execSQL(
        """
        INSERT INTO transfers VALUES ('r37', 'download', 'https://example.org/notes.apk', '${File(context.filesDir, "notes.apk").absolutePath}',
          'Pampa Notes 2.4', NULL, 1000, 'abc', 1, 0, 'large-download|1|1|0|0|0|0', 'apk', NULL, 'GET', 0,
          'failed', 500, 1000, '"v1"', 1, 'integrity', 1, NULL, 'impronta diversa', NULL, 4, 0, 10, 20, 30, 0)
        """.trimIndent(),
      )
      db.version = 1
    }
    return file
  }

  @Test fun `una coda della R37 si migra e si rilegge tutta`() {
    writeR37Queue("r37-trasferimenti.db")
    val store = SqliteFluidTransferStore(context, "r37-trasferimenti.db")
    val loaded = store.load().single()
    assertEquals("r37", loaded.id)
    assertEquals(FluidTransferState.Failed, loaded.state)
    assertEquals(FluidTransferFailure.Integrity, loaded.failure?.kind)
    assertEquals(4, loaded.attempts)
    assertEquals("\"v1\"", loaded.validator)
    assertTrue(loaded.request.wifiOnly)
    assertNull("la colonna nuova arriva vuota: la regola di serie", loaded.request.maxIntegrityRetries)
    // Dopo la migrazione il campo nuovo si scrive e si rilegge.
    store.save(loaded.copy(request = loaded.request.copy(maxIntegrityRetries = 1)))
    store.close()
    val again = SqliteFluidTransferStore(context, "r37-trasferimenti.db")
    assertEquals(1, again.load().single().request.maxIntegrityRetries)
    again.close()
    SQLiteDatabase.openDatabase(File(context.noBackupFilesDir, "r37-trasferimenti.db").path, null, SQLiteDatabase.OPEN_READONLY).use {
      assertEquals("lo schema resta alla versione 1 (R1 della revisione)", 1, it.version)
    }
  }

  @Test fun `una coda nuova ha gia' la colonna`() {
    val store = SqliteFluidTransferStore(context, "r38-trasferimenti.db")
    val request = FluidTransferRequest.download(
      "https://example.org/a", File(context.filesDir, "a"), "A", id = "a", sha256 = "f".repeat(64), maxIntegrityRetries = 0,
    )
    store.save(FluidTransferRecord(request, createdAtMillis = 1L))
    assertEquals(0, store.load().single().request.maxIntegrityRetries)
    store.close()
  }
}
