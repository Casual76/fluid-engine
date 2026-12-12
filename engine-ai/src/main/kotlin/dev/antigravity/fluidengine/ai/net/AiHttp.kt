package dev.antigravity.fluidengine.ai.net

import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Ricontrollo del consenso economico sul dispatcher di invio, dopo ogni sospensione dell'ammissione. */
internal class HttpStart(val prepare: suspend () -> Unit) : AbstractCoroutineContextElement(Key) {
  companion object Key : CoroutineContext.Key<HttpStart>
}

/** Una risposta 2xx gia' letta: il JSON, gli header (minuscoli) e cio' che dicono sui limiti. */
class AiResponse(
  val code: Int,
  val body: JsonElement?,
  val headers: Map<String, String>,
  val rateLimit: RateLimitInfo,
)

/**
 * Il client HTTP dei provider IA: POST con corpo JSON, POST in streaming (SSE), POST multipart per
 * l'audio, GET per i cataloghi. Su `HttpURLConnection` come `EngineHttp`, perche' l'app non ha e
 * non vuole una libreria HTTP: quello che serve in piu' rispetto all'engine (un corpo, un flusso
 * di eventi) sta tutto qui, in un file.
 *
 * Tutte le richieste chiamano `disconnect()` all'annullamento, anche se il thread di I/O è
 * bloccato. Nello streaming `awaitClose` annulla il lettore quando il collector lascia il flusso.
 *
 * I timeout di lettura del costruttore sono i default; dalla 2.8.0 una richiesta puo' portare il
 * suo (`readTimeoutMillis` / `chunkTimeoutMillis`), perche' la pazienza giusta dipende da cosa si
 * chiede: un modello che pensa tace anche per un minuto prima del primo pezzo, e con un solo numero
 * per tutti o si aspettava troppo un server morto o si uccideva un pensiero a meta'.
 */
class AiHttp internal constructor(
  private val userAgent: String,
  private val connectTimeoutMillis: Int,
  private val readTimeoutMillis: Int,
  private val streamChunkTimeoutMillis: Int,
  private val io: CoroutineDispatcher,
  private val openConnection: (URL) -> HttpURLConnection,
) {
  constructor(
    userAgent: String,
    connectTimeoutMillis: Int = 10_000,
    readTimeoutMillis: Int = 60_000,
    /**
     * Per lettura, in streaming, quando la richiesta non dice altro. 45 secondi (erano 30): il
     * thinking di Gemini tace anche piu' di mezzo minuto, e chi sa che si pensera' a lungo passa il
     * suo numero con la richiesta.
     */
    streamChunkTimeoutMillis: Int = 45_000,
    io: CoroutineDispatcher = Dispatchers.IO,
  ) : this(userAgent, connectTimeoutMillis, readTimeoutMillis, streamChunkTimeoutMillis, io,
    { it.openConnection() as HttpURLConnection })

  /** [readTimeoutMillis]: l'attesa massima della risposta per questa richiesta; null = il default del client. */
  suspend fun postJson(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    readTimeoutMillis: Int? = null,
    /** Observes status/headers before error mapping or JSON decoding, including non-2xx. */
    onResponse: (Int, Map<String, String>) -> Unit = { _, _ -> },
  ): AiResponse = withContext(io) {
    postJson(url, headers, body.toString().toByteArray(Charsets.UTF_8), readTimeoutMillis, onResponse)
  }

  internal suspend fun postJson(
    url: String,
    headers: Map<String, String>,
    body: ByteArray,
    readTimeoutMillis: Int? = null,
    onResponse: (Int, Map<String, String>) -> Unit,
  ): AiResponse = postJson(url, headers, body, readTimeoutMillis, onResponse, onErrorBody = {})

  internal suspend fun postJson(
    url: String,
    headers: Map<String, String>,
    body: ByteArray,
    readTimeoutMillis: Int? = null,
    onResponse: (Int, Map<String, String>) -> Unit,
    onErrorBody: (JsonElement?) -> Unit,
  ): AiResponse = withContext(io) {
    val connection = open(url, "POST", headers, streaming = false, readTimeoutOverride = readTimeoutMillis)
    connection.useUntilCancelled {
      writeJson(this, body)
      readResponse(this, onResponse, onErrorBody)
    }
  }

  suspend fun getJson(url: String, headers: Map<String, String>): AiResponse = getJson(url, headers) { _, _ -> }

  internal suspend fun getJson(
    url: String,
    headers: Map<String, String>,
    onResponse: (Int, Map<String, String>) -> Unit,
  ): AiResponse = getJson(url, headers, {}, onResponse)

  internal suspend fun getJson(
    url: String,
    headers: Map<String, String>,
    beforeOpen: () -> Unit,
    onResponse: (Int, Map<String, String>) -> Unit,
  ): AiResponse = withContext(io) {
    val connection = open(url, "GET", headers, streaming = false, beforeGet = beforeOpen)
    connection.useUntilCancelled { readResponse(this, onResponse) }
  }

  suspend fun postMultipart(
    url: String,
    headers: Map<String, String>,
    fields: Map<String, String>,
    file: File,
    fileMime: String,
    fileName: String,
    fileFieldName: String = "file",
  ): AiResponse = withContext(io) {
    val parts = MultipartBody.build(fields, fileFieldName, fileName, fileMime)
    postMultipart(url, headers, parts, file, file.length())
  }

  internal suspend fun postMultipart(
    url: String,
    headers: Map<String, String>,
    parts: MultipartBody.Parts,
    file: File,
    fileBytes: Long,
    onResponse: (Int, Map<String, String>) -> Unit = { _, _ -> },
  ): AiResponse = postMultipart(url, headers, parts, file, fileBytes, onErrorBody = {}, onResponse = onResponse)

  internal suspend fun postMultipart(
    url: String,
    headers: Map<String, String>,
    parts: MultipartBody.Parts,
    file: File,
    fileBytes: Long,
    onErrorBody: (JsonElement?) -> Unit,
    onResponse: (Int, Map<String, String>) -> Unit,
  ): AiResponse = withContext(io) {
    val connection = open(url, "POST", headers, streaming = false)
    connection.useUntilCancelled {
      doOutput = true
      setRequestProperty("Content-Type", parts.contentType)
      setFixedLengthStreamingMode(parts.contentLength(fileBytes))
      outputStream.use { out ->
        out.write(parts.prelude)
        file.inputStream().use { it.copyTo(out) }
        out.write(parts.epilogue)
      }
      readResponse(this, onResponse, onErrorBody)
    }
  }

  /**
   * Gli eventi `data:` di uno stream SSE, uno per emissione, gia' scorporati dal parser; termina a
   * `[DONE]` o alla chiusura del server. Gli errori HTTP arrivano come [AiError] prima del primo
   * evento; quelli di rete a meta' come chiusura del flusso con causa.
   */
  /** Overload storico: conserva anche la lambda finale per gli header 2xx. */
  fun postJsonStream(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    chunkTimeoutMillis: Int? = null,
    onHeaders: (Map<String, String>) -> Unit = {},
  ): Flow<String> = postJsonStream(url, headers, body, chunkTimeoutMillis, onHeaders, { _, _ -> })

  fun postJsonStream(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    /** Il silenzio massimo fra due righe dello stream, per questa richiesta; null = il default del client. */
    chunkTimeoutMillis: Int? = null,
    /** Gli header della risposta 2xx (minuscoli), appena arrivano: i limiti stanno li'. */
    onHeaders: (Map<String, String>) -> Unit = {},
    /** All statuses, including rejections; onHeaders retains its existing 2xx-only contract. */
    onResponse: (Int, Map<String, String>) -> Unit,
  ): Flow<String> = postJsonStream(url, headers, body, chunkTimeoutMillis, onHeaders, onResponse, onDone = {})

  /** [onDone] segnala il terminatore SSE dal lettore, prima di chiudere il flusso. */
  internal fun postJsonStream(
    url: String,
    headers: Map<String, String>,
    body: JsonObject,
    chunkTimeoutMillis: Int?,
    onHeaders: (Map<String, String>) -> Unit = {},
    onResponse: (Int, Map<String, String>) -> Unit,
    onDone: () -> Unit,
  ): Flow<String> = callbackFlow {
    val reader = launch(io) {
      try {
        val connection = open(url, "POST", headers, streaming = true, readTimeoutOverride = chunkTimeoutMillis)
        connection.useUntilCancelled {
          writeJson(this, body.toString().toByteArray(Charsets.UTF_8))
          val code = responseCode
          val headers = AiErrorMapper.normalize(headerFields)
          onResponse(code, headers)
          if (code !in 200..299) {
            val text = errorStream?.use { it.readUtf8() }.orEmpty()
            throw AiErrorMapper.map(code, headerFields, text)
          }
          onHeaders(headers)
          val parser = SseParser()
          inputStream.bufferedReader(Charsets.UTF_8).use { input ->
            while (isActive) {
              val line = input.readLine()
              val payload = if (line == null) parser.flush() else parser.feed(line)
              if (payload == DONE) {
                onDone()
                break
              }
              if (payload != null) send(payload)
              if (line == null) break
            }
          }
        }
        close()
      } catch (e: CancellationException) {
        close(e)
        throw e
      } catch (t: Throwable) {
        close(AiErrorMapper.wrap(t))
      }
    }
    awaitClose { reader.cancel() }
  }

  @OptIn(InternalCoroutinesApi::class)
  private suspend inline fun <T> HttpURLConnection.useUntilCancelled(block: HttpURLConnection.() -> T): T {
    val context = currentCoroutineContext()
    // Il callback di fine job normale aspetterebbe proprio il rientro dell'I/O che deve sbloccare.
    val handle = context.job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
      if (cause is CancellationException) runCatching { disconnect() }
    }
    try {
      context.ensureActive()
      return block().also { context.ensureActive() }
    } catch (t: Throwable) {
      if (t is CancellationException) throw t
      context.ensureActive()
      throw AiErrorMapper.wrap(t)
    } finally {
      handle.dispose()
      runCatching { disconnect() }
    }
  }

  private suspend fun open(
    url: String,
    method: String,
    headers: Map<String, String>,
    streaming: Boolean,
    readTimeoutOverride: Int? = null,
    beforeGet: (() -> Unit)? = null,
  ): HttpURLConnection {
    val endpoint = URL(url)
    if (method == "POST") currentCoroutineContext()[HttpStart]?.prepare?.invoke()
    if (beforeGet != null) {
      currentCoroutineContext().ensureActive()
      beforeGet()
    }
    return openConnection(endpoint).apply {
      requestMethod = method
      connectTimeout = connectTimeoutMillis
      readTimeout = readTimeoutOverride?.takeIf { it > 0 } ?: if (streaming) streamChunkTimeoutMillis else readTimeoutMillis
      // Mai ri-inviare un corpo con Authorization dietro a un redirect.
      instanceFollowRedirects = false
      useCaches = false
      setRequestProperty("User-Agent", userAgent)
      setRequestProperty("Accept", if (streaming) "text/event-stream" else "application/json")
      // Android aggiunge gzip da solo, e il gzip bufferizza i delta: in streaming si chiede identita'.
      if (streaming) setRequestProperty("Accept-Encoding", "identity")
      headers.forEach { (key, value) -> setRequestProperty(key, value) }
    }
  }

  private fun writeJson(connection: HttpURLConnection, bytes: ByteArray) {
    connection.doOutput = true
    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    connection.setFixedLengthStreamingMode(bytes.size)
    connection.outputStream.use { it.write(bytes) }
  }

  private fun readResponse(
    connection: HttpURLConnection,
    onResponse: (Int, Map<String, String>) -> Unit = { _, _ -> },
    onErrorBody: (JsonElement?) -> Unit = {},
  ): AiResponse {
    val code = connection.responseCode
    val headers = AiErrorMapper.normalize(connection.headerFields)
    onResponse(code, headers)
    if (code !in 200..299) {
      val text = connection.errorStream?.use { it.readUtf8() }.orEmpty()
      onErrorBody(runCatching { Json.parseToJsonElement(text) }.getOrNull())
      throw AiErrorMapper.map(code, connection.headerFields, text)
    }
    val text = connection.inputStream.use { it.readUtf8() }
    val json = if (text.isBlank()) {
      null
    } else {
      runCatching { Json.parseToJsonElement(text) }.getOrElse { throw AiError.Parse("risposta non JSON", it) }
    }
    // Un documento HTML (un proxy, un captive portal) passa il parser come letterale: non e' JSON.
    if (json != null && json !is JsonObject && json !is JsonArray) throw AiError.Parse("risposta non JSON")
    return AiResponse(code, json, headers, AiErrorMapper.parseRateLimit(headers))
  }

  private fun InputStream.readUtf8(): String = readBytes().toString(Charsets.UTF_8)

  private companion object {
    const val DONE = "[DONE]"
  }
}
