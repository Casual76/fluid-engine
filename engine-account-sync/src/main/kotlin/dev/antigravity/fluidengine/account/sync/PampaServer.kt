package dev.antigravity.fluidengine.account.sync

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * F10.9 · Un errore del server dell'account, col codice del contratto (`errors.json`): [status] HTTP, [code]
 * (`quota_exceeded`, `backup_order`, `rate_limited`…), il dettaglio [reason] quando c'e', e l'attesa chiesta da un `429`.
 * Lo e' [PampaServerException]; l'adattatore dello Store traduce il suo `AccountServerException` in questa.
 */
interface PampaServerError {
  val status: Int
  val code: String
  val reason: String?
  val retryAfterSeconds: Long?
}

/** F10.9 · L'errore del server visto da un'app ([PampaServerError]). Il messaggio e' la frase del contratto. */
class PampaServerException(
  override val status: Int,
  override val code: String,
  message: String,
  override val reason: String? = null,
  override val retryAfterSeconds: Long? = null,
) : Exception(message), PampaServerError

/**
 * F10.9 · Le chiamate al server dell'account che servono al relay e al backup di un'app. Un errore di rete e'
 * [IOException]; una risposta d'errore e' un'eccezione che e' anche [PampaServerError]. Le implementazioni: il cliente
 * di serie ([PampaServerClient]), l'adattatore del cliente dello Store (`engine-account-host`) e il server finto delle
 * prove (`FakePampaServer` di `engine-account-testing`).
 */
interface PampaServerCalls {
  /** Una richiesta JSON. [token] e' il token dell'app; [headers] quelle del contratto (idempotenza, epoca). */
  suspend fun call(method: String, path: String, json: JsonObject?, token: String?, headers: Map<String, String>): JsonObject

  /** Un corpo binario (un backup, una riga grande). */
  suspend fun upload(method: String, path: String, bytes: ByteArray, token: String, headers: Map<String, String>): JsonObject

  /** Un corpo binario dal server. */
  suspend fun download(path: String, token: String): ByteArray

  /** L'ora del server stimata, in millisecondi (0 se non si sa). */
  fun serverNow(): Long
}

/** F10.9 · Una richiesta HTTP gia' pronta: niente segreti nell'indirizzo (critica S14). */
class PampaHttpRequest(
  val method: String,
  val path: String,
  val headers: Map<String, String> = emptyMap(),
  val body: ByteArray? = null,
  val contentType: String? = null,
)

/** F10.9 · La risposta: lo stato, il corpo grezzo e l'ora del server se l'ha detta (`Date`). */
class PampaHttpResponse(val status: Int, val body: ByteArray, val serverTimeMillis: Long? = null)

/** F10.9 · Il trasporto HTTP, sostituibile nelle prove. Un errore di rete e' [IOException]. */
fun interface PampaHttp {
  suspend fun execute(baseUrl: String, request: PampaHttpRequest): PampaHttpResponse

  companion object {
    /** Di serie `HttpURLConnection`: niente cache, niente redirect seguiti, tempi brevi. */
    val Default: PampaHttp = PampaHttp { baseUrl, request ->
      withContext(Dispatchers.IO) {
        val connection = (URL(baseUrl.trimEnd('/') + request.path).openConnection() as HttpURLConnection).apply {
          requestMethod = request.method
          instanceFollowRedirects = false
          useCaches = false
          connectTimeout = 10_000
          readTimeout = 20_000
          // R39.1 · E-209 · Senza, Android manda il suo: versione del sistema e modello del telefono.
          setRequestProperty("User-Agent", "FluidEngine-Account/1")
          for ((k, v) in request.headers) setRequestProperty(k, v)
          if (request.body != null) {
            doOutput = true
            setRequestProperty("content-type", request.contentType ?: "application/json")
          }
        }
        val done = AtomicBoolean(false)
        coroutineScope {
          val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
              awaitCancellation()
            } finally {
              if (!done.get()) runCatching { connection.disconnect() }
            }
          }
          try {
            coroutineContext.ensureActive()
            request.body?.let { b -> connection.outputStream.use { it.write(b) } }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            val date = connection.getHeaderField("date")?.let {
              runCatching { SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(it)?.time }.getOrNull()
            }
            PampaHttpResponse(status, bytes, date)
          } catch (e: Exception) {
            coroutineContext.ensureActive()
            throw e
          } finally {
            done.set(true)
            canceller.cancel()
            connection.disconnect()
          }
        }
      }
    }
  }
}

/**
 * F10.9 · Il cliente del server dell'account per un'app (`account.pampa-apps.com`): compone le richieste col token
 * dell'app, aggiunge le intestazioni e traduce le risposte d'errore in [PampaServerException]. Non tiene token: li da' chi
 * chiama (lo Store, attraverso `engine-account`).
 */
class PampaServerClient(
  private val baseUrl: String = DEFAULT_BASE_URL,
  private val http: PampaHttp = PampaHttp.Default,
  private val wall: () -> Long = System::currentTimeMillis,
) : PampaServerCalls {
  @Volatile private var offset = 0L

  override suspend fun call(method: String, path: String, json: JsonObject?, token: String?, headers: Map<String, String>): JsonObject =
    raw(PampaHttpRequest(method, path, headers(token, headers), json?.toString()?.toByteArray())).json() ?: JsonObject(emptyMap())

  override suspend fun upload(method: String, path: String, bytes: ByteArray, token: String, headers: Map<String, String>): JsonObject =
    raw(PampaHttpRequest(method, path, headers(token, headers), bytes, "application/octet-stream")).json() ?: JsonObject(emptyMap())

  override suspend fun download(path: String, token: String): ByteArray = raw(PampaHttpRequest("GET", path, headers(token, emptyMap()))).body

  override fun serverNow(): Long = wall() + offset

  private fun headers(token: String?, extra: Map<String, String>): Map<String, String> = buildMap {
    put("accept", "application/json")
    if (token != null) put("authorization", "Bearer $token")
    putAll(extra)
  }

  private suspend fun raw(request: PampaHttpRequest): PampaHttpResponse {
    val response = http.execute(baseUrl, request)
    response.serverTimeMillis?.let { offset = it - wall() }
    if (response.status in 200..299 && response.status != 202) return response
    val json = response.json()
    throw PampaServerException(
      status = response.status,
      code = (json?.get("error") as? JsonPrimitive)?.content ?: "unavailable",
      message = (json?.get("message") as? JsonPrimitive)?.content ?: "Il servizio non è raggiungibile. Riprova più tardi.",
      reason = (json?.get("reason") as? JsonPrimitive)?.content,
      retryAfterSeconds = (json?.get("retryAfter") as? JsonPrimitive)?.longOrNull,
    )
  }

  private fun PampaHttpResponse.json(): JsonObject? =
    runCatching { Json.parseToJsonElement(body.decodeToString()) as JsonObject }.getOrNull()

  companion object {
    /** Il server dell'Account Pampa. */
    const val DEFAULT_BASE_URL = "https://account.pampa-apps.com"
  }
}

/** F10.9 · Le intestazioni del contratto che servono alle app (`routes.json`, `headers`). */
object PampaHeaders {
  const val IDEMPOTENCY_KEY = "idempotency-key"
  const val BACKUP_EPOCH = "pampa-backup-epoch"
}
