package dev.antigravity.fluidengine.net

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * R37 · E-119 (Pampa Archive). `EngineHttp.download` controlla l'annullamento nel ciclo di lettura: un download annullato
 * si ferma al blocco dopo, chiude la connessione e toglie il file temporaneo, senza mettere a posto il file a metà.
 *
 * Prima il ciclo non guardava mai il lavoro (`withContext` annulla solo quando il blocco ha finito): un download annullato
 * leggeva fino alla fine dello stream, **poi spostava il file al posto del vecchio** e solo allora l'annullamento saliva.
 */
class R37DownloadCancelTest {
  private lateinit var folder: File
  private val servers = mutableListOf<AutoCloseable>()

  @Before fun setUp() {
    folder = Files.createTempDirectory("r37cancel").toFile()
  }

  @After fun tearDown() {
    servers.forEach { runCatching { it.close() } }
    folder.deleteRecursively()
  }

  /**
   * Un server a mano che manda il corpo a gocce ([chunk] byte ogni [pauseMs] ms) e si accorge quando il cliente chiude:
   * dopo la chiusura, una scrittura fallisce. Risponde come un server vero, con la connessione che resta aperta (keep-alive).
   */
  private class SlowServer(private val totalBytes: Int, private val chunk: Int = 8 * 1024, private val pauseMs: Long = 100) : AutoCloseable {
    private val listener = ServerSocket(0, 1, InetAddress.getByName("localhost"))
    @Volatile private var client: Socket? = null
    @Volatile var written = 0
      private set
    @Volatile var clientClosed = false
      private set

    /** Come è finita la scrittura, per i messaggi delle prove. */
    @Volatile var ended: String = "in corso"
      private set
    val url: String get() = "http://localhost:${listener.localPort}/grosso.bin"

    private val worker = thread(isDaemon = true, name = "slow-server") {
      try {
        val socket = listener.accept().also { client = it }
        val input = socket.getInputStream()
        var tail = 0
        while (tail != 0x0d0a0d0a) { // fine delle intestazioni della richiesta
          val b = input.read()
          if (b < 0) return@thread
          tail = (tail shl 8) or b
        }
        // Chi legge dal lato del server vede la chiusura del cliente anche quando il server sta aspettando: EOF o reset.
        thread(isDaemon = true, name = "slow-server-watch") {
          try {
            while (input.read() >= 0) { /* il cliente non manda altro */ }
          } catch (_: IOException) {
            // reset: il cliente ha chiuso di colpo
          }
          clientClosed = true
        }
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: $totalBytes\r\n\r\n".toByteArray())
        out.flush()
        val data = ByteArray(chunk) { 7 }
        try {
          while (written < totalBytes) {
            out.write(data)
            out.flush()
            written += chunk
            Thread.sleep(pauseMs)
          }
          ended = "finito: scritti tutti i $written byte"
        } catch (e: IOException) {
          ended = "IOException: ${e.message}"
          clientClosed = true
        }
      } catch (_: IOException) {
        // il server è stato chiuso
      }
    }

    /** Dove sta il filo che scrive, se non è finito: per i messaggi delle prove. */
    fun whereIsTheWriter(): String = worker.let { "${it.state} ${it.stackTrace.take(4).joinToString(" < ") { f -> "${f.className.substringAfterLast('.')}.${f.methodName}" }}" }

    override fun close() {
      runCatching { client?.close() }
      runCatching { listener.close() }
    }
  }

  /**
   * Il corpo dei server lenti: 640 KB, **più di 512 KB** di proposito. Sotto quella soglia `HttpURLConnection` non chiude la
   * connessione keep-alive di un corpo letto a metà: la mette in coda e il JDK ne legge il resto in sottofondo per
   * riusarla. Un download vero (un APK, un archivio) sta sopra, e lì la chiusura è immediata. 80 blocchi da 8 KB, uno
   * ogni 100 ms: ~8 s a fine stream.
   */
  private val total = 640 * 1024

  private fun slowServer(): SlowServer = SlowServer(total).also { servers += it }

  private fun waitUntil(timeoutMs: Long, condition: () -> Boolean): Boolean {
    val end = System.nanoTime() + timeoutMs * 1_000_000
    while (System.nanoTime() < end) {
      if (condition()) return true
      Thread.sleep(20)
    }
    return condition()
  }

  /** Il risultato di un download lento annullato a metà. */
  private class Outcome(val stoppedAfterMs: Long, val downloadedAtStop: Long, val failure: Throwable?, val cancelled: Boolean)

  private fun cancelMidway(server: SlowServer, target: File): Outcome = runBlocking {
    val half = CompletableDeferred<Unit>()
    val last = AtomicLong(0L)
    val job = async(Dispatchers.Default) {
      EngineHttp().download(server.url, target) { _, downloaded, _ ->
        last.set(downloaded)
        if (downloaded >= 20_000) half.complete(Unit)
      }
    }
    withTimeout(10_000) { half.await() }
    val start = System.nanoTime()
    job.cancel()
    val failure = runCatching { job.await() }.exceptionOrNull()
    val stoppedAfterMs = (System.nanoTime() - start) / 1_000_000
    Outcome(stoppedAfterMs, last.get(), failure, job.isCancelled)
  }

  @Test fun `E-119 un download lento annullato a meta si ferma subito`() {
    val outcome = cancelMidway(slowServer(), File(folder, "grosso.bin"))
    assertTrue("annullato: ${outcome.failure}", outcome.cancelled)
    assertTrue("si è fermato dopo ${outcome.stoppedAfterMs} ms: doveva essere subito, non a fine stream (~8 s)", outcome.stoppedAfterMs < 2_000)
    assertTrue("ha letto ${outcome.downloadedAtStop} byte su $total: doveva fermarsi a metà", outcome.downloadedAtStop < total / 2)
  }

  @Test fun `E-119 la connessione si chiude quando il download viene annullato`() {
    val server = slowServer()
    cancelMidway(server, File(folder, "grosso.bin"))
    val closed = waitUntil(3_000) { server.clientClosed }
    assertTrue("il cliente doveva chiudere la connessione: il server ha scritto ${server.written} byte, scrittura: ${server.ended}, filo: ${server.whereIsTheWriter()}", closed)
    assertTrue("e il server non è arrivato in fondo: ${server.written} byte", server.written < total)
  }

  @Test fun `E-119 un download annullato non lascia il file temporaneo e non tocca il vecchio`() {
    val target = File(folder, "grosso.bin").apply { writeText("versione precedente") }
    cancelMidway(slowServer(), target)
    assertEquals("nessun .part rimasto", listOf(target.name), folder.list()!!.toList())
    assertEquals("il file vecchio resta com'era", "versione precedente", target.readText())
  }

  @Test fun `E-119 annullato dentro onProgress, il ciclo si ferma al blocco dopo`() = runBlocking {
    // Senza tempi: l'annullamento arriva dentro la prima chiamata di onProgress, e il ciclo lo deve vedere prima di
    // leggere ancora. Prima leggeva tutto il corpo e poi metteva il file al posto del vecchio.
    val server = MockWebServer().apply { start(InetAddress.getByName("localhost"), 0) }
    servers += AutoCloseable { server.shutdown() }
    server.enqueue(MockResponse().setBody(Buffer().write(Random(9).nextBytes(400_000))))
    val target = File(folder, "grosso.bin").apply { writeText("versione precedente") }
    var calls = 0
    lateinit var job: Job
    job = async(Dispatchers.Default, start = CoroutineStart.LAZY) {
      EngineHttp().download(server.url("/grosso.bin").toString(), target) { _, _, _ ->
        calls++
        job.cancel()
      }
    }
    job.start()
    val failure = runCatching { job.await() }.exceptionOrNull()
    assertTrue("annullato: $failure", job.isCancelled)
    assertEquals("onProgress dopo il primo blocco non si chiama più", 1, calls)
    assertEquals(listOf(target.name), folder.list()!!.toList())
    assertEquals("versione precedente", target.readText())
  }

  /**
   * Un server a mano che manda tutto il corpo a pezzi (`Transfer-Encoding: chunked`) e **trattiene l'ultima riga** (il
   * pezzo vuoto che dice «finito») finche' la prova non gli dice di mandarla: il cliente ha letto tutti i byte e resta
   * dentro `read()` ad aspettare la fine. E' l'unico punto dove l'annullamento puo' arrivare **dopo l'ultimo controllo
   * del ciclo e prima dello spostamento**, e qui arriva per forza li': il cliente non puo' vedere la fine del corpo
   * finche' la prova non ha annullato.
   */
  private class HeldEndServer(private val body: ByteArray) : AutoCloseable {
    private val listener = ServerSocket(0, 1, InetAddress.getByName("localhost"))
    val sendEnd = CountDownLatch(1)
    val url: String get() = "http://localhost:${listener.localPort}/grosso.bin"

    private val worker = thread(isDaemon = true, name = "held-end-server") {
      try {
        listener.accept().use { socket ->
          val input = socket.getInputStream()
          var tail = 0
          while (tail != 0x0d0a0d0a) {
            val b = input.read()
            if (b < 0) return@thread
            tail = (tail shl 8) or b
          }
          val out = socket.getOutputStream()
          out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nTransfer-Encoding: chunked\r\n\r\n".toByteArray())
          out.write("${body.size.toString(16)}\r\n".toByteArray())
          out.write(body)
          out.write("\r\n".toByteArray())
          out.flush()
          sendEnd.await(20, TimeUnit.SECONDS)
          out.write("0\r\n\r\n".toByteArray())
          out.flush()
        }
      } catch (_: IOException) {
        // chiuso dalla prova
      }
    }

    override fun close() {
      sendEnd.countDown()
      runCatching { listener.close() }
    }
  }

  @Test fun `E-119 annullato dopo l'ultima lettura e prima dello spostamento, il file vecchio non si tocca`() = runBlocking {
    val body = Random(11).nextBytes(32 * 1024)
    val server = HeldEndServer(body).also { servers += it }
    val target = File(folder, "grosso.bin").apply { writeText("versione precedente") }
    val everythingRead = CompletableDeferred<Thread>()
    val job = async(Dispatchers.Default) {
      EngineHttp().download(server.url, target) { _, downloaded, _ ->
        if (downloaded >= body.size) everythingRead.complete(Thread.currentThread())
      }
    }
    val reader = withTimeout(10_000) { everythingRead.await() }
    // Il filo del download ha dato l'ultimo `onProgress`, ha passato il controllo in cima al ciclo e sta dentro `read()`
    // a aspettare la fine: lo si vede dallo stack (una chiamata di socket sotto `download`), non da un'attesa a tempo.
    val waiting = waitUntil(10_000) { reader.stackTrace.any { it.className.contains("Socket") } }
    assertTrue("il filo del download doveva aspettare sul socket: ${reader.stackTrace.take(6).joinToString(" < ")}", waiting)

    job.cancel()
    server.sendEnd.countDown() // solo ora il cliente puo' vedere la fine del corpo
    val failure = runCatching { job.await() }.exceptionOrNull()

    assertTrue("annullato: $failure", job.isCancelled)
    assertEquals("il file vecchio resta com'era", "versione precedente", target.readText())
    assertEquals("nessun .part rimasto", listOf(target.name), folder.list()!!.toList())
  }

  @Test fun `E-119 un download non annullato finisce come prima`() = runBlocking {
    val body = Random(5).nextBytes(20 * 1024)
    val server = MockWebServer().apply { start(InetAddress.getByName("localhost"), 0) }
    servers += AutoCloseable { server.shutdown() }
    server.enqueue(MockResponse().setBody(Buffer().write(body)))
    val target = File(folder, "grosso.bin")
    var calls = 0
    val saved = EngineHttp().download(server.url("/grosso.bin").toString(), target) { _, _, _ -> calls++ }
    assertEquals(target, saved)
    assertTrue(body.contentEquals(target.readBytes()))
    assertTrue("onProgress chiamata a ogni blocco: $calls", calls >= 1)
    assertEquals(listOf(target.name), folder.list()!!.toList())
  }
}
