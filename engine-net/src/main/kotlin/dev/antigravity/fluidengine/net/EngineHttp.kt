package dev.antigravity.fluidengine.net

import dev.antigravity.fluidengine.foundation.FluidUntrusted
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * The two HTTP calls the engine itself makes: read a small document, and download a large file.
 *
 * Built on `HttpURLConnection` rather than a client library on purpose. These calls run before the
 * app's own network stack is necessarily up — the update check happens on a cold start, and the
 * config fetch has to work in an app that talks to nothing else — and an engine that forces a
 * particular HTTP client on its host is an engine that loses an argument with the host's own.
 *
 * `open` for one reason: everything above the network — deciding whether a release is newer, reading
 * a manifest, resolving a download URL — is ordinary logic that deserves ordinary tests, and a final
 * class here would force every host app to reach the network to test any of it.
 */
open class EngineHttp(
  private val userAgent: String = DefaultUserAgent,
  private val connectTimeoutMillis: Int = 15_000,
  private val readTimeoutMillis: Int = 30_000,
) {

  /**
   * Reads a small document (a manifest, a config) as UTF-8 text. At most 8 MiB: a bigger body is not a
   * manifest, and reading it whole could run the app out of memory. An error's body is not read at all.
   * Defaults to `Accept: application/json` only when [headers] has no `Accept` header, ignoring case.
   */
  open suspend fun readText(url: String, headers: Map<String, String> = emptyMap()): String =
    withContext(Dispatchers.IO) {
      // F8.123b: niente rete per una domanda non fidata di Aria (FluidUntrusted), prima di aprire qualunque cosa.
      FluidUntrusted.deny(FluidUntrusted.Use.Network, "rete")
      requireHttpScheme(url)
      val sent = if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) {
        headers + ("Accept" to "application/json")
      } else headers
      val connection = open(url, sent)
      try {
        val code = connection.responseCode
        if (code !in 200..299) {
          error("Richiesta non riuscita ($code).")
        }
        readSmallBody(connection)
      } finally {
        connection.disconnect()
      }
    }

  /**
   * FW-10 · Legge un documento piccolo come [readText], ma con la risposta intera ([EngineHttpResponse]): il codice, le
   * intestazioni, l'`ETag` e il `Last-Modified`, e il **304** senza eccezione. Per una config o un manifest che si
   * rilegge solo se e' cambiato: si salva [EngineHttpResponse.etag] (o [EngineHttpResponse.lastModified]) con la copia, e
   * alla volta dopo si passa in [ifNoneMatch] (o [ifModifiedSince]); se il server risponde `304 Not Modified`,
   * [EngineHttpResponse.notModified] e' vero, [EngineHttpResponse.body] e' null e la copia salvata vale ancora.
   *
   * Le stesse regole di [readText] e [download]:
   * - niente rete in una domanda non fidata (`FluidUntrusted`, `SecurityException` prima di aprire qualunque cosa);
   * - il corpo al piu' 8 MiB, in UTF-8; oltre lancia `IllegalStateException("Risposta troppo grande.")`;
   * - un codice fuori da 200–299 (e diverso da 304) lancia `IllegalStateException("Richiesta non riuscita (<codice>).")`
   *   senza leggere il corpo dell'errore;
   * - i timeout del costruttore (`connectTimeoutMillis`, `readTimeoutMillis`);
   * - i rinvii seguiti a mano come in [download], fino a 5, anche fra http e https: la `Location` si risolve contro
   *   l'indirizzo di adesso, le credenziali (`Authorization`, `Proxy-Authorization`, `Cookie`) non vanno a un'altra
   *   origine, un rinvio da https a http (o verso un protocollo che non e' http) si rifiuta. `If-None-Match` e
   *   `If-Modified-Since` seguono il rinvio.
   *
   * `Accept: application/json` di serie, come [readText], ma un `Accept` in [headers] vince. [ifNoneMatch] e
   * [ifModifiedSince], se non sono null, prendono il posto di un'intestazione con lo stesso nome in [headers] (maiuscole o
   * minuscole che sia).
   *
   * @param ifNoneMatch l'`ETag` della copia che si ha (cosi' come l'ha dato il server, virgolette comprese).
   * @param ifModifiedSince il `Last-Modified` della copia che si ha, cosi' come l'ha dato il server (una data HTTP).
   */
  open suspend fun get(
    url: String,
    headers: Map<String, String> = emptyMap(),
    ifNoneMatch: String? = null,
    ifModifiedSince: String? = null,
  ): EngineHttpResponse = withContext(Dispatchers.IO) {
    FluidUntrusted.deny(FluidUntrusted.Use.Network, "rete")
    requireHttpScheme(url)
    val sent = LinkedHashMap<String, String>()
    if (headers.keys.none { it.equals("Accept", ignoreCase = true) }) sent["Accept"] = "application/json"
    fun setHeader(name: String, value: String) {
      sent.keys.removeAll { it.equals(name, ignoreCase = true) }
      sent[name] = value
    }
    headers.forEach { (name, value) -> setHeader(name, value) }
    ifNoneMatch?.let { setHeader("If-None-Match", it) }
    ifModifiedSince?.let { setHeader("If-Modified-Since", it) }
    val connection = openFollowingRedirects(url, sent, readTimeoutMillis, "Richiesta non riuscita", acceptNotModified = true)
    try {
      val code = connection.responseCode
      // Per indice e non con `headerFields`, che nel JDK da' i valori ripetuti all'incontrario: cosi' l'ordine e' quello del
      // server dappertutto. L'indice senza nome e' la riga di stato («HTTP/1.1 200 OK»), non un'intestazione.
      val received = java.util.TreeMap<String, MutableList<String>>(String.CASE_INSENSITIVE_ORDER)
      var index = 0
      while (true) {
        val name = connection.getHeaderFieldKey(index)
        val value = connection.getHeaderField(index)
        if (name == null && value == null) break
        if (!name.isNullOrEmpty() && value != null) received.getOrPut(name) { ArrayList() }.add(value)
        index++
      }
      val notModified = code == HttpURLConnection.HTTP_NOT_MODIFIED
      val body = if (notModified) null else readSmallBody(connection)
      EngineHttpResponse(
        statusCode = code,
        headers = java.util.Collections.unmodifiableMap(
          java.util.TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER).apply {
            for ((name, values) in received) this[name] = java.util.Collections.unmodifiableList(values)
          },
        ),
        body = body,
        etag = connection.getHeaderField("ETag"),
        lastModified = connection.getHeaderField("Last-Modified"),
        notModified = notModified,
      )
    } finally {
      connection.disconnect()
    }
  }

  /** Il corpo di una risposta riuscita come testo UTF-8, al piu' [MaxTextBytes]. */
  private fun readSmallBody(connection: HttpURLConnection): String {
    if (connection.contentLengthLong > MaxTextBytes) error("Risposta troppo grande.")
    val bytes = connection.inputStream.use { input ->
      val out = java.io.ByteArrayOutputStream()
      val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > MaxTextBytes) error("Risposta troppo grande.")
      }
      out.toByteArray()
    }
    return String(bytes, Charsets.UTF_8)
  }

  /**
   * Each download uses its own temporary file beside the target and replaces it atomically on success.
   *
   * A half-written file under the final name is indistinguishable from a complete one, and the next
   * run would happily try to install it.
   *
   * R37 · E-119 · **Cancellation is seen at every block**: a cancelled download stops reading at the next block (a server that
   * sends nothing at all is only left when the 60 s read timeout fires), closes the connection, removes its temporary
   * file and never replaces [target]. The check sits before each read, so the last block is covered too. **And once
   * more right before the move** (R37 review): a cancellation that arrives between the last read (the end of the body)
   * and the move would otherwise still replace [target], and only then surface.
   */
  open suspend fun download(
    url: String,
    target: File,
    expectedBytes: Long = 0L,
    headers: Map<String, String> = emptyMap(),
    onProgress: (progress: Float, downloaded: Long, total: Long) -> Unit = { _, _, _ -> },
  ): File = withContext(Dispatchers.IO) {
    FluidUntrusted.deny(FluidUntrusted.Use.Network, "rete")
    requireHttpScheme(url)
    val destination = target.toPath().toAbsolutePath()
    val parent = requireNotNull(destination.parent) { "La destinazione deve essere un file." }
    Files.createDirectories(parent)
    val temporary = Files.createTempFile(parent, ".download-", ".part").toFile()

    var connection: HttpURLConnection? = null
    try {
      connection = openFollowingRedirects(url, headers + ("Accept" to "application/octet-stream"))
      val total = connection.contentLengthLong.takeIf { it > 0 } ?: expectedBytes
      var downloaded = 0L
      connection.inputStream.use { input ->
        temporary.outputStream().use { output ->
          val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
          while (true) {
            // R37 · E-119 · Il lavoro annullato esce di qui: il `finally` chiude la connessione e toglie il file temporaneo.
            ensureActive()
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            downloaded += read
            val progress = if (total > 0) downloaded.toFloat() / total.toFloat() else 0f
            onProgress(progress.coerceIn(0f, 1f), downloaded, total)
          }
        }
      }
      // Un download troncato non solleva niente: la connessione si chiude e il file resta a meta'.
      // Quando chi chiama sa quanto deve pesare — il manifest lo dice — non verificarlo significa
      // consegnare mezzo APK all'installer, che lo rifiuta con un errore che non spiega niente.
      if (expectedBytes > 0 && downloaded != expectedBytes) {
        error("File incompleto: $downloaded byte invece di $expectedBytes.")
      }
      // R37 · E-119 (revisione) · L'ultimo controllo: l'annullamento arrivato dopo l'ultima lettura (la fine del corpo) e prima
      // dello spostamento non deve mettere il file al posto del vecchio. Il `finally` toglie il `.part`.
      ensureActive()
      try {
        Files.move(temporary.toPath(), destination, ATOMIC_MOVE, REPLACE_EXISTING)
      } catch (e: IOException) {
        throw IllegalStateException("Impossibile finalizzare il file scaricato.", e)
      }
      target
    } finally {
      connection?.disconnect()
      if (temporary.exists()) temporary.delete()
    }
  }

  /**
   * R37 · Lo schema del primo indirizzo si guarda **all'inizio**, prima di aprire la rete e prima che [download] crei la
   * cartella e il file temporaneo: solo `http` e `https`. Prima lo guardavano solo i rinvii, e un `file:` o `ftp:` finiva
   * in una `ClassCastException` senza spiegazione. Un indirizzo senza schema resta una `MalformedURLException`. Il
   * messaggio dice lo schema e non l'indirizzo (che puo' portare un token).
   */
  private fun requireHttpScheme(url: String) {
    val scheme = URL(url).protocol.lowercase()
    require(scheme == "http" || scheme == "https") { "Indirizzo non valido: lo schema «$scheme» non è http o https." }
  }

  private fun open(url: String, headers: Map<String, String>): HttpURLConnection =
    (URL(url).openConnection() as HttpURLConnection).apply {
      connectTimeout = connectTimeoutMillis
      readTimeout = readTimeoutMillis
      instanceFollowRedirects = true
      setRequestProperty("User-Agent", userAgent)
      headers.forEach { (name, value) -> setRequestProperty(name, value) }
    }

  /**
   * `HttpURLConnection` refuses to follow a redirect that changes protocol, which is exactly what a
   * release host does when it hands over to its CDN. Following them by hand is not optional.
   *
   * A `Location` is resolved against the current URL (a relative one too). The credentials
   * (`Authorization`, `Proxy-Authorization`, `Cookie`) stay behind on a hop to another origin (scheme,
   * host or port) and never come back: a release host's token must not reach its CDN. A redirect from
   * https to http, or to anything that is not http, is refused.
   *
   * FW-10: [readTimeout] and the [failure] message are the caller's ([download] keeps 60 s and «Download non
   * riuscito»); with [acceptNotModified] a `304 Not Modified` is returned like a success, neither followed nor refused.
   */
  private fun openFollowingRedirects(
    url: String,
    headers: Map<String, String>,
    readTimeout: Int = 60_000,
    failure: String = "Download non riuscito",
    acceptNotModified: Boolean = false,
  ): HttpURLConnection {
    var current = URL(url)
    var sent = headers
    var redirects = 0
    while (true) {
      val connection = (current.openConnection() as HttpURLConnection).apply {
        connectTimeout = connectTimeoutMillis
        this.readTimeout = readTimeout
        instanceFollowRedirects = false
        setRequestProperty("User-Agent", userAgent)
        sent.forEach { (name, value) -> setRequestProperty(name, value) }
      }
      val code = connection.responseCode
      if (acceptNotModified && code == HttpURLConnection.HTTP_NOT_MODIFIED) return connection
      if (code in 300..399 && redirects < MaxRedirects) {
        val location = connection.getHeaderField("Location")
        if (!location.isNullOrBlank()) {
          connection.disconnect()
          val next = URL(current, location)
          val scheme = next.protocol.lowercase()
          val downgrade = current.protocol.equals("https", ignoreCase = true) && scheme != "https"
          if (downgrade || (scheme != "http" && scheme != "https")) error("$failure ($code).")
          if (!sameOrigin(current, next)) sent = sent.filterKeys { it.lowercase() !in CredentialHeaders }
          current = next
          redirects++
          continue
        }
      }
      if (code !in 200..299) {
        connection.disconnect()
        error("$failure ($code).")
      }
      return connection
    }
  }

  companion object {
    const val DefaultUserAgent: String = "FluidEngine/1.0"
    private const val MaxRedirects = 5

    /** The most [readText] (and [get], FW-10) reads: 8 MiB, far above any manifest. */
    private const val MaxTextBytes = 8L * 1024L * 1024L

    /** What does not follow a redirect to another origin. */
    private val CredentialHeaders = setOf("authorization", "proxy-authorization", "cookie")

    private fun sameOrigin(a: URL, b: URL): Boolean =
      a.protocol.equals(b.protocol, ignoreCase = true) &&
        a.host.equals(b.host, ignoreCase = true) &&
        (if (a.port == -1) a.defaultPort else a.port) == (if (b.port == -1) b.defaultPort else b.port)
  }
}

/**
 * FW-10 · La risposta di [EngineHttp.get]: una lettura riuscita (200–299) o `304 Not Modified`. Gli errori non arrivano
 * qui: [EngineHttp.get] lancia.
 *
 * Il costruttore e' pubblico per i finti delle prove (una sottoclasse di [EngineHttp] che ridefinisce `get`).
 * [toString] non dice ne' il corpo ne' le intestazioni (un `Set-Cookie`, un token): una risposta finita in un log non li
 * porta con se'.
 *
 * @property statusCode il codice HTTP: 200–299, o 304.
 * @property headers le intestazioni della risposta, ognuna con tutti i suoi valori nell'ordine del server; da
 *   [EngineHttp.get] si cercano per nome **senza badare alle maiuscole** (`headers["etag"]` e `headers["ETag"]` sono
 *   la stessa). Senza la riga di stato.
 * @property body il corpo in UTF-8 (vuoto per un 204), o null con [notModified].
 * @property etag l'`ETag` della risposta, cosi' come l'ha dato il server (virgolette e `W/` compresi), o null: da
 *   rimandare in `ifNoneMatch`.
 * @property lastModified il `Last-Modified` della risposta, cosi' come l'ha dato il server, o null: da rimandare in
 *   `ifModifiedSince`.
 * @property notModified vero con `304 Not Modified`: la copia che si ha e' ancora quella giusta, e [body] e' null.
 */
class EngineHttpResponse(
  val statusCode: Int,
  val headers: Map<String, List<String>>,
  val body: String?,
  val etag: String?,
  val lastModified: String?,
  val notModified: Boolean,
) {
  override fun toString(): String =
    "EngineHttpResponse(statusCode=$statusCode, notModified=$notModified, etag=${etag != null}, " +
      "lastModified=${lastModified != null}, body=${body?.length?.let { "$it caratteri" }}, headers=${headers.size})"
}
