package dev.antigravity.fluidengine.ai.live

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Un canale WebSocket aperto, visto dalla sessione: messaggi di testo in entrata e in uscita, e la chiusura col codice.
 * I messaggi binari del servizio (Gemini li manda anche cosi') arrivano come testo UTF-8.
 */
interface LiveSocket {
  /** Il prossimo messaggio, o null quando il canale si e' chiuso: allora ci sono [closeCode] e [closeReason]. */
  suspend fun receive(): String?

  /** Manda un messaggio di testo. Un canale gia' chiuso lancia `IOException`. */
  suspend fun send(text: String)

  /** Chiude il canale (di serie 1000, chiusura normale). Si puo' chiamare piu' volte e non aspetta mai una scrittura. */
  fun close(code: Int = 1000, reason: String = "")

  /** Il codice di chiusura: 1006 se la rete e' caduta senza un frame di chiusura; null finche' e' aperto. */
  val closeCode: Int?
  val closeReason: String?
}

/**
 * Apre un [LiveSocket]. Di serie ([LiveTransport.Default]) e' il client WebSocket dell'engine; le prove ne danno uno finto
 * (`FakeLiveTransport` nei testFixtures). L'indirizzo **non porta mai la chiave**: le credenziali stanno in [headers].
 */
fun interface LiveTransport {
  /**
   * @throws LiveHandshakeException se il server risponde all'apertura con un codice HTTP invece di aprire il canale.
   * @throws IllegalArgumentException per un indirizzo che non e' `wss://`: `ws://` in chiaro si accetta solo verso il
   *   telefono stesso (loopback) e senza intestazioni, cioe' senza credenziali.
   */
  suspend fun connect(url: String, headers: Map<String, String>): LiveSocket

  companion object {
    /**
     * Il client RFC 6455 dell'engine, senza librerie: testo, binario come testo, frammenti, ping/pong col tetto del pong,
     * tetti di tempo su apertura, stretta di mano e scrittura, chiusura che non aspetta.
     */
    val Default: LiveTransport = LiveTransport { url, headers -> LiveWebSocket.connect(url, headers) }
  }
}

/** L'apertura del canale rifiutata con un codice HTTP ([httpCode]); [body] e' corto e senza chiavi. */
class LiveHandshakeException(val httpCode: Int, val body: String) : IOException("apertura del canale rifiutata: HTTP $httpCode")

/**
 * I tempi e i tetti del client. Di serie: 15 s per aprire la connessione e per la stretta di mano (TLS e HTTP), un ping
 * ogni 15 s senza niente dal servizio e 10 s per una risposta, 10 s per una scrittura ferma, 8 MB per messaggio, 2 s di
 * grazia per la chiusura. Le prove li stringono.
 */
internal data class LiveSocketLimits(
  val connectTimeoutMillis: Int = 15_000,
  val handshakeTimeoutMillis: Int = 15_000,
  val pingIntervalMillis: Long = 15_000,
  val pongTimeoutMillis: Long = 10_000,
  val writeTimeoutMillis: Long = 10_000,
  val maxMessageBytes: Long = 8L shl 20,
  val closeGraceMillis: Long = 2_000,
  val watchdogTickMillis: Long = 250,
)

/** Il TLS del client: la fabbrica dei socket e il controllo del nome. Di serie quelli di sistema; le prove ne danno altri. */
internal class LiveTls(
  val socketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
  val hostnameVerifier: HostnameVerifier = HttpsURLConnection.getDefaultHostnameVerifier(),
)

/**
 * P-65a · **Il client WebSocket della voce dal vivo** (RFC 6455), sul modello di `PeopleSocket` di engine-people: engine-net
 * non ha un WebSocket e l'engine non porta una libreria HTTP. Fa quello che serve a Gemini Live e niente di piu':
 *
 * - **l'apertura**: con `wss://` la connessione con un tetto di tempo, la stretta di mano TLS con l'indicazione del nome
 *   (SNI) e il controllo dell'host come HTTPS; poi la richiesta di passaggio con le intestazioni dell'app (la chiave in
 *   `x-goog-api-key`, mai nell'indirizzo) e il controllo di `Sec-WebSocket-Accept`. Si puo' annullare: il socket a meta'
 *   si chiude;
 * - **i messaggi** di testo e binari (questi letti come UTF-8), anche a frammenti, fino a [LiveSocketLimits.maxMessageBytes];
 *   la coda in arrivo e' limitata: se la sessione non legge, il client smette di leggere dalla rete;
 * - **la RFC**: un frame con bit RSV, un frame del server mascherato, un controllo oltre 125 byte o a frammenti, una
 *   continuazione senza inizio o un messaggio nuovo a meta' di un altro chiudono con 1002; un testo che non e' UTF-8
 *   chiude con 1007; un messaggio troppo grande con 1009;
 * - **la vita del canale**: se il servizio tace per [LiveSocketLimits.pingIntervalMillis] parte un ping, e se poi non
 *   arriva niente entro [LiveSocketLimits.pongTimeoutMillis] il canale si chiude con 1006 (la rete morta in silenzio, senza
 *   chiusura TCP). Una scrittura ferma oltre [LiveSocketLimits.writeTimeoutMillis] chiude allo stesso modo. Il ping non
 *   tiene viva la sessione di Gemini (i 120 s), serve solo a scoprire la rete morta;
 * - **la chiusura** prova a mandare il suo frame solo se il canale e' libero entro mezzo secondo, e chiude comunque il
 *   socket dopo [LiveSocketLimits.closeGraceMillis]: una scrittura bloccata non la trattiene, e chiudere il socket sblocca
 *   anche quella.
 */
internal class LiveWebSocket private constructor(
  private val socket: Socket,
  private val input: InputStream,
  private val output: OutputStream,
  private val limits: LiveSocketLimits,
) : LiveSocket {
  private val inbox = Channel<String>(INBOX_CAPACITY)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> })
  private val writeLock = ReentrantLock()

  /** Da quando e' in corso una scrittura (0: nessuna). Il guardiano la ferma se dura troppo. */
  @Volatile private var writingSince = 0L

  /** L'ultimo frame arrivato, di qualunque tipo: e' la prova che la rete e' viva. */
  @Volatile private var lastFrameAt = now()

  @Volatile override var closeCode: Int? = null
    private set

  @Volatile override var closeReason: String? = null
    private set

  @Volatile private var closing = false

  init {
    scope.launch {
      val (code, reason) = try {
        readLoop()
      } catch (e: CancellationException) {
        throw e
      } catch (e: ClosedSendChannelException) {
        (closeCode ?: 1006) to (closeReason ?: "chiuso")
      } catch (e: IOException) {
        1006 to (if (closing) "chiuso dal client" else "rete")
      }
      finish(code, reason)
    }
    scope.launch { watchdog() }
  }

  private fun finish(code: Int, reason: String) {
    if (closeCode == null) {
      closeCode = code
      closeReason = reason
    }
    scope.cancel()
    inbox.close()
    runCatching { socket.close() }
  }

  override suspend fun receive(): String? = inbox.receiveCatching().getOrNull()

  override suspend fun send(text: String) {
    if (closeCode != null || closing) throw IOException("canale chiuso")
    val payload = text.toByteArray(Charsets.UTF_8)
    withContext(Dispatchers.IO) { write(OP_TEXT, payload) }
  }

  override fun close(code: Int, reason: String) {
    if (closing || closeCode != null) return
    closing = true
    closeCode = code
    closeReason = reason
    val reasonBytes = reason.toByteArray(Charsets.UTF_8).let { if (it.size > 120) it.copyOf(120) else it }
    val payload = byteArrayOf((code ushr 8).toByte(), code.toByte()) + reasonBytes
    // Il frame di chiusura solo se il canale e' libero: una scrittura ferma non deve trattenere la chiusura.
    scope.launch { tryWrite(OP_CLOSE, payload, CLOSE_LOCK_WAIT_MILLIS) }
    // Comunque, dopo la grazia il socket si chiude (e sblocca una scrittura ferma). La risposta del server arriva prima.
    scope.launch {
      delay(limits.closeGraceMillis)
      finish(code, reason)
    }
  }

  // ── scrittura ────────────────────────────────────────────────────────────────────────────────────────────────

  /** Una scrittura, una alla volta. Il guardiano la ferma (chiudendo il socket) se resta bloccata troppo. */
  private fun write(op: Int, payload: ByteArray) {
    writeLock.lock()
    try {
      writingSince = now()
      writeFrame(output, op, payload)
    } finally {
      writingSince = 0L
      writeLock.unlock()
    }
  }

  /** Una scrittura di controllo che non aspetta piu' di [waitMillis] il canale libero; un errore non conta. */
  private fun tryWrite(op: Int, payload: ByteArray, waitMillis: Long): Boolean {
    if (!writeLock.tryLock(waitMillis, TimeUnit.MILLISECONDS)) return false
    return try {
      writingSince = now()
      writeFrame(output, op, payload)
      true
    } catch (e: IOException) {
      false
    } finally {
      writingSince = 0L
      writeLock.unlock()
    }
  }

  // ── il guardiano: rete morta e scritture ferme ──────────────────────────────────────────────────────────────

  private suspend fun watchdog() {
    var pingSentAt = 0L
    var lastPingAt = now()
    while (scope.isActive) {
      delay(limits.watchdogTickMillis)
      val now = now()
      val writing = writingSince
      if (writing != 0L && now - writing > limits.writeTimeoutMillis) {
        finish(1006, "scrittura ferma")
        return
      }
      if (pingSentAt != 0L) {
        if (lastFrameAt >= pingSentAt) {
          pingSentAt = 0L
        } else if (now - pingSentAt > limits.pongTimeoutMillis) {
          finish(1006, "nessuna risposta al ping")
          return
        }
      }
      if (pingSentAt == 0L && !closing && now - maxOf(lastFrameAt, lastPingAt) >= limits.pingIntervalMillis) {
        pingSentAt = now
        lastPingAt = now
        scope.launch { tryWrite(OP_PING, PING_PAYLOAD, limits.writeTimeoutMillis) }
      }
    }
  }

  // ── lettura ─────────────────────────────────────────────────────────────────────────────────────────────────

  /** Sul thread di I/O; la chiusura del socket ([finish]) la sblocca. Torna il codice e il motivo della chiusura. */
  private suspend fun readLoop(): Pair<Int, String> {
    val message = ByteArrayOutputStream()
    var messageOp = NONE
    while (scope.isActive) {
      val b0 = input.read()
      if (b0 < 0) return 1006 to "fine del flusso"
      val b1 = readByte()
      lastFrameAt = now()
      val fin = b0 and 0x80 != 0
      val op = b0 and 0x0F
      if (b0 and 0x70 != 0) return protocolError(1002, "bit RSV senza estensione")
      if (b1 and 0x80 != 0) return protocolError(1002, "frame del server mascherato")
      var len = (b1 and 0x7F).toLong()
      if (len == 126L) {
        len = ((readByte() shl 8) or readByte()).toLong()
      } else if (len == 127L) {
        len = 0
        repeat(8) { len = (len shl 8) or readByte().toLong() }
      }
      val control = op and 0x8 != 0
      if (control && (!fin || len > 125)) return protocolError(1002, "frame di controllo non valido")
      if (len < 0 || len > limits.maxMessageBytes) return protocolError(1009, "frame troppo grande")
      val payload = ByteArray(len.toInt()).also { readFully(it) }
      when (op) {
        OP_PING -> tryWrite(OP_PONG, payload, limits.writeTimeoutMillis)
        OP_PONG -> Unit
        OP_CLOSE -> {
          if (payload.size == 1) return protocolError(1002, "chiusura non valida")
          val code = if (payload.size >= 2) ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF) else 1005
          val reason = if (payload.size > 2) strictUtf8(payload.copyOfRange(2, payload.size)) ?: return protocolError(1007, "motivo non UTF-8") else ""
          if (!closing) tryWrite(OP_CLOSE, payload.copyOf(minOf(2, payload.size)), CLOSE_LOCK_WAIT_MILLIS)
          return code to reason
        }
        OP_TEXT, OP_BINARY, OP_CONTINUATION -> {
          if (op == OP_CONTINUATION && messageOp == NONE) return protocolError(1002, "continuazione senza inizio")
          if (op != OP_CONTINUATION && messageOp != NONE) return protocolError(1002, "messaggio nuovo a meta' di un altro")
          if (op != OP_CONTINUATION) messageOp = op
          if (message.size() + payload.size > limits.maxMessageBytes) return protocolError(1009, "messaggio troppo grande")
          message.write(payload)
          if (fin) {
            val text = strictUtf8(message.toByteArray()) ?: return protocolError(1007, "testo non UTF-8")
            message.reset()
            messageOp = NONE
            try {
              inbox.send(text) // coda limitata: se la sessione non legge, qui si aspetta e la rete si ferma
            } catch (e: ClosedSendChannelException) {
              return (closeCode ?: 1006) to (closeReason ?: "chiuso")
            }
          }
        }
        else -> return protocolError(1002, "codice operativo sconosciuto")
      }
    }
    return (closeCode ?: 1006) to (closeReason ?: "chiuso")
  }

  /** Una violazione della RFC: il frame di chiusura col codice (se il canale e' libero), poi la fine. */
  private fun protocolError(code: Int, reason: String): Pair<Int, String> {
    tryWrite(OP_CLOSE, byteArrayOf((code ushr 8).toByte(), code.toByte()), CLOSE_LOCK_WAIT_MILLIS)
    return code to reason
  }

  private fun readByte(): Int = input.read().also { if (it < 0) throw IOException("frame interrotto") }

  private fun readFully(into: ByteArray) {
    var done = 0
    while (done < into.size) {
      val n = input.read(into, done, into.size - done)
      if (n < 0) throw IOException("frame interrotto")
      done += n
    }
  }

  override fun toString(): String = "LiveWebSocket(closeCode=$closeCode)"

  companion object {
    private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private const val NONE = -1
    private const val OP_CONTINUATION = 0x0
    private const val OP_TEXT = 0x1
    private const val OP_BINARY = 0x2
    private const val OP_CLOSE = 0x8
    private const val OP_PING = 0x9
    private const val OP_PONG = 0xA
    private const val INBOX_CAPACITY = 256
    private const val CLOSE_LOCK_WAIT_MILLIS = 500L
    private const val MAX_ERROR_BODY = 2048
    private val PING_PAYLOAD = "live".toByteArray()
    private val random = SecureRandom()

    private fun now(): Long = System.nanoTime() / 1_000_000

    /** UTF-8 severo: una sequenza non valida e' null, non un carattere di sostituzione. */
    fun strictUtf8(bytes: ByteArray): String? = try {
      Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
    } catch (e: CharacterCodingException) {
      null
    }

    /** Il telefono stesso: solo qui `ws://` in chiaro (le prove locali), e senza credenziali. */
    private fun isLoopback(host: String): Boolean {
      if (host.equals("localhost", ignoreCase = true) || host == "::1" || host == "[::1]") return true
      val parts = host.split('.')
      return parts.size == 4 && parts[0] == "127" && parts.all { p -> p.isNotEmpty() && p.all { it in '0'..'9' } && (p.toIntOrNull() ?: -1) in 0..255 }
    }

    /**
     * Apre il canale. L'annullamento della coroutine chiude il socket a meta' (connessione, TLS o stretta di mano), e un
     * canale gia' aperto quando arriva l'annullamento si chiude invece di perdersi.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun connect(
      url: String,
      headers: Map<String, String>,
      limits: LiveSocketLimits = LiveSocketLimits(),
      tls: LiveTls? = null,
      allowCleartext: Boolean = false,
    ): LiveWebSocket {
      val uri = URI(url)
      val host = requireNotNull(uri.host) { "indirizzo senza host" }
      when (uri.scheme) {
        "wss" -> Unit
        "ws" -> require(allowCleartext || (headers.isEmpty() && isLoopback(host))) {
          "ws:// in chiaro solo verso il telefono stesso e senza intestazioni: le credenziali viaggiano solo su wss://"
        }
        else -> throw IllegalArgumentException("indirizzo non WebSocket")
      }
      val raw = AtomicReference<Socket?>(null)
      return coroutineScope {
        val opening = async(Dispatchers.IO) { open(uri, host, headers, limits, tls ?: LiveTls(), raw) }
        // Se la coroutine si annulla mentre la connessione e' bloccata, chiudere il socket la sblocca.
        val guard = launch {
          try {
            awaitCancellation()
          } finally {
            if (!opening.isCompleted) raw.get()?.let { runCatching { it.close() } }
          }
        }
        try {
          opening.await().also { guard.cancel() }
        } catch (e: CancellationException) {
          guard.cancel()
          if (opening.isCompleted && !opening.isCancelled) runCatching { opening.getCompleted().close(1001, "annullato") }
          raw.get()?.let { runCatching { it.close() } }
          throw e
        }
      }
    }

    private fun open(uri: URI, host: String, headers: Map<String, String>, limits: LiveSocketLimits, tls: LiveTls, raw: AtomicReference<Socket?>): LiveWebSocket {
      val secure = uri.scheme == "wss"
      val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
      val plain = Socket()
      raw.set(plain)
      try {
        plain.connect(InetSocketAddress(host, port), limits.connectTimeoutMillis)
        plain.tcpNoDelay = true
        plain.soTimeout = limits.handshakeTimeoutMillis
        val socket: Socket = if (secure) {
          (tls.socketFactory.createSocket(plain, host, port, true) as SSLSocket).also { ssl ->
            raw.set(ssl)
            ssl.soTimeout = limits.handshakeTimeoutMillis
            ssl.sslParameters = ssl.sslParameters.apply {
              endpointIdentificationAlgorithm = "HTTPS"
              if (host.any { it.isLetter() } && ':' !in host) serverNames = listOf(SNIHostName(host))
            }
            ssl.startHandshake()
            if (!tls.hostnameVerifier.verify(host, ssl.session)) throw SSLPeerUnverifiedException("Il certificato TLS non identifica $host")
          }
        } else {
          plain
        }
        val input = BufferedInputStream(socket.getInputStream())
        val output = socket.getOutputStream()
        handshake(uri, host, headers, input, output)
        // Dopo l'apertura la lettura non scade: chi ascolta puo' tacere a lungo; la rete morta la scopre il guardiano.
        socket.soTimeout = 0
        return LiveWebSocket(socket, input, output, limits)
      } catch (e: Exception) {
        raw.get()?.let { runCatching { it.close() } }
        runCatching { plain.close() }
        throw e
      }
    }

    private fun handshake(uri: URI, host: String, headers: Map<String, String>, input: InputStream, output: OutputStream) {
      val key = Base64.getEncoder().encodeToString(ByteArray(16).also { random.nextBytes(it) })
      val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
      val request = buildString {
        append("GET $path HTTP/1.1\r\n")
        append("Host: $host${if (uri.port > 0) ":${uri.port}" else ""}\r\n")
        append("Upgrade: websocket\r\nConnection: Upgrade\r\n")
        append("Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n")
        for ((name, value) in headers) {
          require('\r' !in name && '\n' !in name && '\r' !in value && '\n' !in value) { "intestazione non valida" }
          append(name).append(": ").append(value).append("\r\n")
        }
        append("\r\n")
      }
      output.write(request.toByteArray(Charsets.UTF_8))
      output.flush()
      val status = readLine(input)
      val responseHeaders = HashMap<String, String>()
      while (true) {
        val line = readLine(input)
        if (line.isEmpty()) break
        val i = line.indexOf(':')
        if (i > 0) responseHeaders[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
      }
      val code = status.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("risposta del canale illeggibile")
      if (code != 101) throw LiveHandshakeException(code, readErrorBody(input, responseHeaders))
      val expected = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + GUID).toByteArray()))
      if (responseHeaders["sec-websocket-accept"] != expected) throw IOException("risposta del canale non valida")
      if (!responseHeaders["sec-websocket-extensions"].isNullOrBlank()) throw IOException("estensione non chiesta")
    }

    /** Il corpo di una risposta d'errore, corto: serve solo a capire il perche' (la chiave non ci arriva mai intera). */
    private fun readErrorBody(input: InputStream, headers: Map<String, String>): String {
      val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_ERROR_BODY) ?: 0
      if (length == 0) return ""
      val bytes = ByteArray(length)
      var done = 0
      while (done < length) {
        val n = runCatching { input.read(bytes, done, length - done) }.getOrDefault(-1)
        if (n < 0) break
        done += n
      }
      return bytes.copyOf(done).decodeToString()
    }

    /** Un frame del client, sempre mascherato (RFC 6455 § 5.3). */
    private fun writeFrame(output: OutputStream, op: Int, payload: ByteArray) {
      val header = ByteArrayOutputStream()
      header.write(0x80 or op)
      when {
        payload.size < 126 -> header.write(0x80 or payload.size)
        payload.size < 65536 -> {
          header.write(0x80 or 126)
          header.write(payload.size ushr 8)
          header.write(payload.size and 0xFF)
        }
        else -> {
          header.write(0x80 or 127)
          for (s in 56 downTo 0 step 8) header.write(((payload.size.toLong() ushr s) and 0xFF).toInt())
        }
      }
      val mask = ByteArray(4).also { random.nextBytes(it) }
      header.write(mask)
      val masked = ByteArray(payload.size) { (payload[it].toInt() xor mask[it % 4].toInt()).toByte() }
      output.write(header.toByteArray() + masked)
      output.flush()
    }

    private fun readLine(input: InputStream): String {
      val out = ByteArrayOutputStream()
      while (true) {
        val c = input.read()
        if (c < 0) throw IOException("risposta del canale interrotta")
        if (c == '\n'.code) break
        if (c != '\r'.code) out.write(c)
        if (out.size() > 8192) throw IOException("intestazione troppo lunga")
      }
      return out.toString(Charsets.UTF_8.name())
    }
  }
}
