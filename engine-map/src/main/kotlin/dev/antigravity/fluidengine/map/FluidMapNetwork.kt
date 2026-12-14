/*
 * engine-map (4.0, R38 · FW-18): policy di rete per host (token bucket, override Cache-Control per tessere immutabili)
 * e intercettazione tipata degli HTTP 429 con Retry-After / x-ratelimit-* sul client OkHttp di MapLibre.
 * Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.Immutable
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import org.maplibre.android.MapLibre
import org.maplibre.android.module.http.HttpRequestUtil
import java.io.IOException
import java.io.InterruptedIOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.ceil
import kotlin.math.min

/**
 * R38 · FW-18 · Regola di rete per un host di tessere (per esempio RainViewer con limite 100 richieste/minuto).
 *
 * @param requestsPerMinute limite sostenuto di richieste al minuto verso questo host (`> 0`), oppure null se per questo
 *   host si vuole solo l'override di [cacheControl] senza limitare la frequenza.
 * @param burst capacita' massima del secchio di gettoni (quante richieste possono partire subito in raffica); di serie
 *   uguale a [requestsPerMinute] (o 1 se null).
 * @param cacheControl valore dell'intestazione `Cache-Control` applicato alle risposte `200`/`304` di questo host per
 *   tessere immutabili (per esempio `"public, max-age=86400, immutable"`); null lascia intatte le intestazioni del
 *   server. Mai applicato a `204 No Content` ne' a risposte d'errore (4xx/5xx, compreso 429). Ammette solo caratteri
 *   validi per un valore d'intestazione HTTP di OkHttp (ASCII stampabile `0x20..0x7E` e `\t`).
 */
@Immutable
data class FluidMapHostPolicy(
  val requestsPerMinute: Int? = null,
  val burst: Int = requestsPerMinute ?: 1,
  val cacheControl: String? = null,
) {
  init {
    requestsPerMinute?.let { require(it > 0) { "requestsPerMinute deve essere positivo: $it" } }
    require(burst > 0) { "burst deve essere positivo: $burst" }
    cacheControl?.let { cc ->
      require(cc.isNotBlank() && cc.all { c -> c == '\t' || c in '\u0020'..'\u007e' }) {
        "Cache-Control non valido"
      }
    }
  }
}

/**
 * R38 · FW-18 · Policy di rete configurabile dall'app per gli host di tessere di MapLibre: associa ogni nome host
 * (confronto ASCII case-insensitive, senza schema ne' percorso) a una [FluidMapHostPolicy].
 *
 * Gli host non presenti nella policy non subiscono alcuna attesa ne' modifica delle intestazioni.
 */
@Immutable
data class FluidMapNetworkPolicy(
  val hosts: Map<String, FluidMapHostPolicy> = emptyMap(),
) {
  private val normalized: Map<String, FluidMapHostPolicy> = buildMap(hosts.size) {
    for ((rawHost, policy) in hosts) {
      val clean = rawHost.trim().lowercase(Locale.ROOT)
      require(
        clean.isNotEmpty() && !clean.contains("://") && !clean.contains('/') &&
          !clean.any { it.isWhitespace() || it.isISOControl() },
      ) { "Host non valido nella policy di rete" }
      put(clean, policy)
    }
  }

  /** Vero se non c'e' alcuna regola di host configurata. */
  val isEmpty: Boolean get() = normalized.isEmpty()

  /** La regola configurata per [host] (case-insensitive), o null se l'host non e' in policy. */
  fun ruleFor(host: String): FluidMapHostPolicy? = normalized[host.trim().lowercase(Locale.ROOT)]

  companion object {
    /** Nessun limite di frequenza e nessun override `Cache-Control`. */
    val Default: FluidMapNetworkPolicy = FluidMapNetworkPolicy()

    /**
     * Scorciatoia `host -> richieste/min` (per esempio `FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 100)`),
     * con eventuale [cacheControl] condiviso per gli host indicati.
     */
    fun rateLimits(
      vararg hostRequestsPerMinute: Pair<String, Int>,
      cacheControl: String? = null,
    ): FluidMapNetworkPolicy = FluidMapNetworkPolicy(
      hostRequestsPerMinute.associate { (host, rpm) ->
        host to FluidMapHostPolicy(requestsPerMinute = rpm, cacheControl = cacheControl)
      },
    )

    /** Costruisce una policy da una mappa `host -> richieste/min`, con eventuale [cacheControl] condiviso. */
    fun fromRequestsPerMinute(
      requestsPerMinuteByHost: Map<String, Int>,
      cacheControl: String? = null,
    ): FluidMapNetworkPolicy = FluidMapNetworkPolicy(
      requestsPerMinuteByHost.mapValues { (_, rpm) ->
        FluidMapHostPolicy(requestsPerMinute = rpm, cacheControl = cacheControl)
      },
    )
  }
}

/**
 * R38 · FW-18 · Evento tipato per una risposta HTTP 429 (Too Many Requests) ricevuta dal client HTTP della mappa.
 *
 * Non porta mai percorsi, query o coordinate di tessera (riservatezza R7-C2): solo il nome [host] e i metadati di
 * limitazione estratti dalle intestazioni `Retry-After` e `x-ratelimit-*` / `x-rate-limit-*`.
 *
 * @param host solo il nome dell'host che ha risposto 429.
 * @param retryAfterMillis attesa in millisecondi ricavata da `Retry-After` (secondi o data HTTP RFC 1123) oppure, se
 *   assente, da `x-ratelimit-reset` / `x-rate-limit-reset`; null se assente o illeggibile.
 * @param limit valore di `x-ratelimit-limit` / `x-rate-limit-limit` / `ratelimit-limit`, se presente.
 * @param remaining valore di `x-ratelimit-remaining` / `x-rate-limit-remaining` / `ratelimit-remaining`, se presente.
 * @param resetSeconds valore intero grezzo di `x-ratelimit-reset` / `x-rate-limit-reset` / `ratelimit-reset`, se presente.
 */
@Immutable
data class FluidMapRateLimitEvent(
  val host: String,
  val retryAfterMillis: Long? = null,
  val limit: Int? = null,
  val remaining: Int? = null,
  val resetSeconds: Long? = null,
)

/**
 * R38 · FW-18 · Configurazione di rete globale per MapLibre (`HttpRequestUtil.setOkHttpClient`).
 *
 * Installa un `OkHttpClient` con lo stesso limite di concorrenza per host di MapLibre (`maxRequestsPerHost = 20`) e un
 * interceptor che applica [FluidMapNetworkPolicy] (token bucket per host + override `Cache-Control` per tessere
 * immutabili) e segnala gli HTTP 429 tipati ([FluidMapRateLimitEvent]). Gli host fuori policy passano intatti.
 */
object FluidMapNetwork {
  /** R38 · FW-18 · Tetto difensivo massimo al backoff da HTTP 429 (`Retry-After` / `x-ratelimit-reset`): 15 minuti. */
  const val MaxRateLimitBackoffMillis: Long = 15 * 60_000L

  private val lock = Any()
  @Volatile private var currentPolicy: FluidMapNetworkPolicy = FluidMapNetworkPolicy.Default
  @Volatile private var configureListener: ((FluidMapRateLimitEvent) -> Unit)? = null
  private val extraListeners = CopyOnWriteArrayList<(FluidMapRateLimitEvent) -> Unit>()

  private var interceptor: FluidMapNetworkInterceptor? = null
  private var client: OkHttpClient? = null
  private var appliedClient: OkHttpClient? = null
  private var configured: Boolean = false

  /** Gancio di prova: sostituisce `HttpRequestUtil.setOkHttpClient` nelle prove JVM senza MapLibre nativo. */
  internal var okHttpInstaller: ((OkHttpClient?) -> Unit)? = null

  /** La policy di rete attualmente configurata. */
  val policy: FluidMapNetworkPolicy get() = currentPolicy

  /**
   * Applica [policy] al client OkHttp di MapLibre tramite `HttpRequestUtil.setOkHttpClient`, e registra un eventuale
   * ascoltatore [onRateLimited] per gli HTTP 429 tipati. Chiamabile prima o dopo l'avvio di MapLibre (se MapLibre non
   * e' ancora partito, il client viene applicato automaticamente da [FluidMapLibreEngine.ensureStarted] o alla prima
   * composizione di [FluidMapLibreEngine.Surface]), e di nuovo per aggiornare la policy a caldo senza ricreare il pool
   * di connessioni.
   */
  fun configure(
    policy: FluidMapNetworkPolicy,
    onRateLimited: ((FluidMapRateLimitEvent) -> Unit)? = null,
  ) {
    synchronized(lock) {
      configured = true
      currentPolicy = policy
      configureListener = onRateLimited
      val activeInterceptor = interceptor?.also { it.updatePolicy(policy) }
        ?: FluidMapNetworkInterceptor(
          initialPolicy = policy,
          onRateLimited = ::dispatchRateLimit,
        ).also { interceptor = it }
      val activeClient = client ?: buildMapLibreOkHttpClient(activeInterceptor).also { client = it }
      if (appliedClient !== activeClient) installClient(activeClient)
    }
  }

  /**
   * Applica in modo idempotente il client OkHttp gia' configurato appena MapLibre e' avviato (chiamato da
   * [FluidMapLibreEngine.ensureStarted] e da [FluidMapLibreEngine.MapSurface] anche se `MapLibre.getInstance` e' stato
   * chiamato direttamente dall'app).
   */
  internal fun applyIfConfigured() {
    synchronized(lock) {
      val target = client
      if (configured && target != null && appliedClient !== target) {
        installClient(target)
      }
    }
  }

  /** Aggiunge un ascoltatore aggiuntivo per gli eventi HTTP 429 tipati (es. per schermata/stato). */
  fun addRateLimitListener(listener: (FluidMapRateLimitEvent) -> Unit) {
    extraListeners.addIfAbsent(listener)
  }

  /** Rimuove un ascoltatore aggiunto con [addRateLimitListener]. */
  fun removeRateLimitListener(listener: (FluidMapRateLimitEvent) -> Unit) {
    extraListeners.remove(listener)
  }

  /** Ripristina il client HTTP di serie di MapLibre (`HttpRequestUtil.setOkHttpClient(null)`), azzera la policy e gli ascoltatori. */
  fun reset() {
    synchronized(lock) {
      configured = false
      currentPolicy = FluidMapNetworkPolicy.Default
      configureListener = null
      extraListeners.clear()
      interceptor?.updatePolicy(FluidMapNetworkPolicy.Default)
      client?.connectionPool?.evictAll()
      appliedClient = null
      installClient(null)
    }
  }

  internal fun dispatchRateLimitForTest(event: FluidMapRateLimitEvent) = dispatchRateLimit(event)

  private fun installClient(target: OkHttpClient?) {
    val custom = okHttpInstaller
    if (custom != null) {
      custom(target)
      appliedClient = target
    } else if (MapLibre.hasInstance()) {
      HttpRequestUtil.setOkHttpClient(target)
      appliedClient = target
    }
  }

  private fun dispatchRateLimit(event: FluidMapRateLimitEvent) {
    val primary = configureListener
    val extras = extraListeners.toList()
    if (primary == null && extras.isEmpty()) return
    val deliver = {
      primary?.invoke(event)
      for (listener in extras) listener(event)
    }
    val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
    if (mainLooper != null && Looper.myLooper() != mainLooper) {
      Handler(mainLooper).post(deliver)
    } else {
      deliver()
    }
  }

  internal fun buildMapLibreOkHttpClient(networkInterceptor: FluidMapNetworkInterceptor): OkHttpClient {
    val dispatcher = Dispatcher().apply {
      maxRequestsPerHost = 20
    }
    return OkHttpClient.Builder()
      .dispatcher(dispatcher)
      .addInterceptor(networkInterceptor)
      .build()
  }
}

/**
 * R38 · FW-18 · Secchio di gettoni (token bucket) thread-safe per un singolo host, con orologio e attesa iniettabili
 * per prove deterministiche senza `Thread.sleep`. Non trattiene mai il monitor durante l'attesa e non consuma gettoni
 * se la chiamata viene annullata prima di partire.
 */
internal class FluidMapHostTokenBucket(
  val requestsPerMinute: Int,
  val burst: Int = requestsPerMinute,
  private val nowNanos: () -> Long = System::nanoTime,
  private val sleepNanos: (Long, () -> Boolean) -> Unit = ::sleepCancelableNanos,
) {
  init {
    require(requestsPerMinute > 0) { "requestsPerMinute deve essere positivo: $requestsPerMinute" }
    require(burst > 0) { "burst deve essere positivo: $burst" }
  }

  private var tokens: Double = burst.toDouble()
  private var lastRefillNanos: Long = nowNanos()
  private var hasBackoff: Boolean = false
  private var blockedUntilNanos: Long = 0L

  /** Attende fino a ottenere un gettone, oppure lancia [IOException] se [isCanceled] diventa vero. */
  @Throws(IOException::class)
  fun acquire(isCanceled: () -> Boolean = { false }) {
    while (true) {
      if (isCanceled()) throw IOException("Canceled")
      val waitNanos = tryTakeOrWaitNanos()
      if (waitNanos <= 0L) return
      sleepNanos(waitNanos, isCanceled)
    }
  }

  /**
   * Applica una pausa esplicita ricevuta dal server (HTTP 429 `Retry-After`), limitata al tetto difensivo
   * [MAX_BACKOFF_NANOS]: nessuna richiesta parte prima di `now + bounded`, e alla ripresa parte con 1 solo gettone di
   * sonda (evitando nuove raffiche immediate). Confronto modulare sicuro anche con `nanoTime` negativo o wrap-around.
   */
  fun backoff(retryAfterNanos: Long) {
    val bounded = retryAfterNanos.coerceAtMost(MAX_BACKOFF_NANOS)
    if (bounded <= 0L) return
    synchronized(this) {
      val now = nowNanos()
      val until = now + bounded
      if (!hasBackoff || (until - blockedUntilNanos) > 0L) {
        blockedUntilNanos = until
        hasBackoff = true
      }
      tokens = 1.0
      lastRefillNanos = blockedUntilNanos
    }
  }

  private fun tryTakeOrWaitNanos(): Long = synchronized(this) {
    val now = nowNanos()
    if (hasBackoff) {
      val remaining = blockedUntilNanos - now
      if (remaining > 0L) return@synchronized remaining
      hasBackoff = false
    }
    val elapsed = (now - lastRefillNanos).coerceAtLeast(0L)
    if (elapsed > 0L) {
      val added = elapsed.toDouble() * requestsPerMinute / NANOS_PER_MINUTE
      tokens = min(burst.toDouble(), tokens + added)
      lastRefillNanos = now
    }
    if (tokens >= 1.0) {
      tokens -= 1.0
      return@synchronized 0L
    }
    val missing = 1.0 - tokens
    ceil(missing * NANOS_PER_MINUTE / requestsPerMinute).toLong().coerceAtLeast(1L)
  }

  companion object {
    internal const val NANOS_PER_MINUTE: Double = 60_000_000_000.0
    internal const val MAX_BACKOFF_NANOS: Long = FluidMapNetwork.MaxRateLimitBackoffMillis * 1_000_000L
    private const val CANCEL_CHECK_SLICE_NANOS: Long = 50_000_000L

    @Throws(IOException::class)
    internal fun sleepCancelableNanos(totalNanos: Long, isCanceled: () -> Boolean) {
      var remaining = totalNanos
      while (remaining > 0L) {
        if (isCanceled()) throw IOException("Canceled")
        val slice = min(remaining, CANCEL_CHECK_SLICE_NANOS)
        val start = System.nanoTime()
        try {
          Thread.sleep(slice / 1_000_000L, (slice % 1_000_000L).toInt())
        } catch (e: InterruptedException) {
          Thread.currentThread().interrupt()
          throw InterruptedIOException("Interrupted while waiting for rate limit").apply { initCause(e) }
        }
        val elapsed = (System.nanoTime() - start).coerceAtLeast(0L)
        remaining -= if (elapsed > 0L) elapsed else slice
      }
    }
  }
}

/**
 * R38 · FW-18 · Interceptor OkHttp di `engine-map`:
 * - per gli host in [FluidMapNetworkPolicy]: applica il token bucket per host e, sulle risposte `200`/`304`,
 *   l'eventuale override `Cache-Control` per tessere immutabili (rimuovendo `Expires` e `Pragma`, mai su `204` o errori);
 * - per gli host fuori policy: non aggiunge attese ne' modifica le intestazioni;
 * - su qualunque HTTP 429: estrae [FluidMapRateLimitEvent] (`Retry-After`, `x-ratelimit-*`, con tetto difensivo
 *   [FluidMapNetwork.MaxRateLimitBackoffMillis]), applica il backoff al secchio dell'host se in policy, e avvisa
 *   [onRateLimited] senza loggare URL o tessere.
 */
internal class FluidMapNetworkInterceptor(
  initialPolicy: FluidMapNetworkPolicy,
  private val nowNanos: () -> Long = System::nanoTime,
  private val nowEpochMillis: () -> Long = System::currentTimeMillis,
  private val sleepNanos: (Long, () -> Boolean) -> Unit = FluidMapHostTokenBucket::sleepCancelableNanos,
  private val onRateLimited: ((FluidMapRateLimitEvent) -> Unit)? = null,
) : Interceptor {
  private class PolicyState(
    val policy: FluidMapNetworkPolicy,
    val buckets: ConcurrentHashMap<String, FluidMapHostTokenBucket> = ConcurrentHashMap(),
  )

  @Volatile private var state: PolicyState = PolicyState(initialPolicy)

  fun updatePolicy(next: FluidMapNetworkPolicy) {
    state = PolicyState(next)
  }

  @Throws(IOException::class)
  override fun intercept(chain: Interceptor.Chain): Response {
    val request = chain.request()
    val host = request.url.host.lowercase(Locale.ROOT)
    val snapshot = state
    val rule = snapshot.policy.ruleFor(host)
    val bucket = rule?.requestsPerMinute?.let { rpm ->
      snapshot.buckets.computeIfAbsent(host) {
        FluidMapHostTokenBucket(rpm, rule.burst, nowNanos, sleepNanos)
      }
    }
    bucket?.acquire { chain.call().isCanceled() }

    val response = chain.proceed(request)
    if (response.code == HTTP_TOO_MANY_REQUESTS) {
      val event = parseFluidMapRateLimitEvent(host, response, nowEpochMillis())
      event.retryAfterMillis?.takeIf { it > 0L }?.let { retryMs ->
        val cappedMs = retryMs.coerceAtMost(FluidMapNetwork.MaxRateLimitBackoffMillis)
        bucket?.backoff(cappedMs * 1_000_000L)
      }
      runCatching {
        val suffix = event.retryAfterMillis?.let { " (attesa ${it}ms)" }.orEmpty()
        Log.w(FluidMapLog, "rete: HTTP 429 da $host$suffix")
      }
      onRateLimited?.invoke(event)
      return response
    }

    val cacheControl = rule?.cacheControl
    if (cacheControl != null && (response.code == 200 || response.code == 304)) {
      return response.newBuilder()
        .removeHeader("Pragma")
        .removeHeader("Expires")
        .header("Cache-Control", cacheControl)
        .build()
    }
    return response
  }

  companion object {
    internal const val HTTP_TOO_MANY_REQUESTS: Int = 429
  }
}

/**
 * R38 · FW-18 · Interpreta `Retry-After` (RFC 9110): intero non negativo in secondi oppure data HTTP IMF-fixdate
 * (RFC 1123). Restituisce millisecondi in `0..MaxRateLimitBackoffMillis`, oppure null se assente o non valido. Puro.
 */
internal fun parseFluidMapRetryAfterMillis(headerValue: String?, nowEpochMillis: Long): Long? {
  val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val maxMs = FluidMapNetwork.MaxRateLimitBackoffMillis
  if (trimmed.all { it in '0'..'9' }) {
    val seconds = trimmed.toLongOrNull() ?: return null
    val cappedSeconds = seconds.coerceAtMost(maxMs / 1_000L)
    return cappedSeconds * 1_000L
  }
  return runCatching {
    val targetMillis = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
    (targetMillis - nowEpochMillis).coerceIn(0L, maxMs)
  }.getOrNull()
}

/**
 * R38 · FW-18 · Estrae [FluidMapRateLimitEvent] da una risposta HTTP 429 leggendo `Retry-After` e le intestazioni
 * `x-ratelimit-*` / `x-rate-limit-*` / `ratelimit-*`, con tetto difensivo [FluidMapNetwork.MaxRateLimitBackoffMillis]
 * su [FluidMapRateLimitEvent.retryAfterMillis]. Puro.
 */
internal fun parseFluidMapRateLimitEvent(
  host: String,
  response: Response,
  nowEpochMillis: Long,
): FluidMapRateLimitEvent {
  val maxMs = FluidMapNetwork.MaxRateLimitBackoffMillis
  val limit = firstNonNegativeInt(
    response.header("x-ratelimit-limit"),
    response.header("x-rate-limit-limit"),
    response.header("ratelimit-limit"),
  )
  val remaining = firstNonNegativeInt(
    response.header("x-ratelimit-remaining"),
    response.header("x-rate-limit-remaining"),
    response.header("ratelimit-remaining"),
  )
  val resetSeconds = firstNonNegativeLong(
    response.header("x-ratelimit-reset"),
    response.header("x-rate-limit-reset"),
    response.header("ratelimit-reset"),
  )
  val retryAfterHeader = parseFluidMapRetryAfterMillis(response.header("Retry-After"), nowEpochMillis)
  val retryAfterMillis = retryAfterHeader ?: resetSeconds?.let { reset ->
    val rawMs = if (reset >= UNIX_EPOCH_SECONDS_THRESHOLD) {
      val nowSec = nowEpochMillis / 1_000L
      val deltaSec = (reset - nowSec).coerceAtLeast(0L)
      deltaSec.coerceAtMost(maxMs / 1_000L) * 1_000L
    } else {
      reset.coerceAtMost(maxMs / 1_000L) * 1_000L
    }
    rawMs.coerceIn(0L, maxMs)
  }
  return FluidMapRateLimitEvent(
    host = host.lowercase(Locale.ROOT),
    retryAfterMillis = retryAfterMillis,
    limit = limit,
    remaining = remaining,
    resetSeconds = resetSeconds,
  )
}

private const val UNIX_EPOCH_SECONDS_THRESHOLD: Long = 1_000_000_000L

private fun firstNonNegativeInt(vararg values: String?): Int? {
  for (raw in values) {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: continue
    if (trimmed.all { it in '0'..'9' }) {
      trimmed.toIntOrNull()?.let { return it }
    }
  }
  return null
}

private fun firstNonNegativeLong(vararg values: String?): Long? {
  for (raw in values) {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: continue
    if (trimmed.all { it in '0'..'9' }) {
      trimmed.toLongOrNull()?.let { return it }
    }
  }
  return null
}
