package dev.antigravity.fluidengine.map

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.tile.TileOperation
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * R38 · FW-18 · Rete sorgenti raster (stile RainViewer 100 req/min):
 * - (1) Eventi di tessera per sorgente da `TileOperation` in [FluidMapLibreEngine] senza perdere `Error`;
 * - (2) Limite richieste per host ([FluidMapNetworkPolicy], token bucket thread-safe con orologio deterministico senza
 *   `Thread.sleep`, override `Cache-Control` per tessere immutabili, host fuori policy intatti);
 * - (3) HTTP 429 tipato con `Retry-After` (secondi e data HTTP) e `x-ratelimit-*` + backoff e riservatezza log;
 * - (4) Evento di recupero ([FluidMapLoadRecovery]) dopo errore di strato/mappa/stile e reset pulito del gate al
 *   rimontaggio o alla rimozione dello strato.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R38FW18RasterNetworkTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val duomo = FluidGeoPoint(43.77310, 11.25600)

  @After
  fun tearDown() {
    FluidMapNetwork.reset()
  }

  // --- (1) + (4) Eventi TileOperation di MapLibre, errori esistenti e recupero -----------------------------------

  @Test
  fun mapLibreTileActionEmitsEventsPreservesErrorAndSignalsRecovery() {
    val gate = FluidMapTileFailureGate()
    val layer = FluidMapRasterLayer("radar-0", listOf("https://tilecache.rainviewer.com/v2/radar/1/256/{z}/{x}/{y}/2/1_1.png"))
    val layers = listOf(layer)
    val events = mutableListOf<FluidMapTileEvent>()
    val failures = mutableListOf<FluidMapLoadFailure>()
    val recoveries = mutableListOf<FluidMapLoadRecovery>()

    fun dispatch(op: TileOperation, sourceId: String, z: Int = 6, x: Int = 34, y: Int = 23) {
      handleMapLibreTileAction(
        op = op,
        x = x,
        y = y,
        z = z,
        sourceId = sourceId,
        gate = gate,
        layers = layers,
        onTileEvent = { events += it },
        onLoadFailed = { failures += it },
        onLoadRecovered = { recoveries += it },
      )
    }

    val radarSource = FluidMapRasterPrefix + "radar-0"
    dispatch(TileOperation.RequestedFromNetwork, radarSource)
    dispatch(TileOperation.LoadFromNetwork, radarSource)
    dispatch(TileOperation.StartParse, radarSource)
    dispatch(TileOperation.EndParse, radarSource)
    dispatch(TileOperation.Cancelled, radarSource)
    dispatch(TileOperation.RequestedFromCache, "openmaptiles")
    dispatch(TileOperation.LoadFromCache, "openmaptiles")
    dispatch(TileOperation.NullOp, radarSource) // ignorato

    assertEquals(
      listOf(
        FluidMapTileEventKind.RequestedFromNetwork,
        FluidMapTileEventKind.LoadedFromNetwork,
        FluidMapTileEventKind.ParseStarted,
        FluidMapTileEventKind.ParseFinished,
        FluidMapTileEventKind.Cancelled,
        FluidMapTileEventKind.RequestedFromCache,
        FluidMapTileEventKind.LoadedFromCache,
      ),
      events.map { it.kind },
    )
    assertEquals("radar-0", events[0].rasterLayerId)
    assertEquals(6, events[0].zoom)
    assertEquals(34, events[0].x)
    assertEquals(23, events[0].y)
    assertNull(events[5].rasterLayerId)
    assertTrue("nessun errore ne' recupero spurio", failures.isEmpty() && recoveries.isEmpty())

    // Errore strato raster: emesso una volta sola anche su ritentativi ripetuti.
    dispatch(TileOperation.Error, radarSource)
    dispatch(TileOperation.Error, radarSource)
    assertEquals(1, failures.size)
    assertEquals(FluidMapLoadFailureKind.RasterLayer, failures[0].kind)
    assertEquals("radar-0", failures[0].rasterLayerId)

    // Una tessera riesce -> evento di recupero una volta sola e gate riarmato.
    dispatch(TileOperation.LoadFromNetwork, radarSource)
    dispatch(TileOperation.EndParse, radarSource)
    assertEquals(listOf(FluidMapLoadRecovery(FluidMapLoadFailureKind.RasterLayer, "radar-0")), recoveries)

    // Nuovo errore dopo il recupero -> segnalato di nuovo.
    dispatch(TileOperation.Error, radarSource)
    assertEquals(2, failures.size)

    // Anche per le tessere della mappa base: errore -> recupero.
    dispatch(TileOperation.Error, "openmaptiles")
    assertEquals(3, failures.size)
    assertEquals(FluidMapLoadFailureKind.Tile, failures[2].kind)
    dispatch(TileOperation.EndParse, "openmaptiles")
    assertEquals(FluidMapLoadRecovery(FluidMapLoadFailureKind.Tile, null), recoveries.last())
  }

  // --- (4) Reset pulito al rimontaggio e recupero su FluidSketchMapEngine ----------------------------------------

  @Test
  fun removingAndRemountingRasterLayerAndSurfaceResetsFailureGateAndRecovers() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val layer = FluidMapRasterLayer("radar-0", listOf("https://tilecache.rainviewer.com/v2/radar/1/256/{z}/{x}/{y}/2/1_1.png"))
    var layers by mutableStateOf(listOf(layer))
    var mounted by mutableStateOf(true)
    var dark by mutableStateOf(false)
    val failures = mutableListOf<FluidMapLoadFailure>()
    val recoveries = mutableListOf<FluidMapLoadRecovery>()
    val events = mutableListOf<FluidMapTileEvent>()

    compose.setContent {
      FluidTheme(EngineSettings()) {
        if (mounted) {
          engine.Surface(
            state = state,
            style = FluidMapStyles.Explore,
            dark = dark,
            modifier = Modifier.fillMaxSize(),
            rasterLayers = layers,
            onLoadFailed = { failures += it },
            onMapLongClick = null,
            onTileEvent = { events += it },
            onLoadRecovered = { recoveries += it },
          )
        }
      }
    }
    compose.waitForIdle()

    // 1. Errore -> rimozione e rimontaggio dello stesso strato -> gate azzerato.
    compose.runOnIdle { assertTrue("primo fallimento", engine.failTileLoad("radar-0")) }
    assertEquals(1, failures.size)

    layers = emptyList()
    compose.waitForIdle()
    layers = listOf(layer)
    compose.waitForIdle()
    compose.runOnIdle {
      assertTrue("dopo rimozione e rimontaggio lo strato deve segnalare un nuovo errore", engine.failTileLoad("radar-0"))
    }
    assertEquals(2, failures.size)

    // 2. Recupero dopo errore strato.
    compose.runOnIdle { assertTrue(engine.succeedTileLoad("radar-0")) }
    assertEquals(listOf(FluidMapLoadRecovery(FluidMapLoadFailureKind.RasterLayer, "radar-0")), recoveries)
    compose.runOnIdle { assertTrue(engine.emitTileEvent(FluidMapTileEventKind.Error, "radar-0")) }
    assertEquals(3, failures.size)

    // 3. Smontaggio e rimontaggio della Surface -> gate azzerato pulito.
    mounted = false
    compose.waitForIdle()
    mounted = true
    compose.waitForIdle()
    compose.runOnIdle { assertTrue(engine.failTileLoad("radar-0")) }
    assertEquals(4, failures.size)

    // 4. Errore stile -> cambio tema/stile -> recupero stile.
    compose.runOnIdle { assertTrue(engine.failStyleLoad("HTTP 503")) }
    assertEquals(FluidMapLoadFailureKind.Style, failures.last().kind)
    dark = true
    compose.waitForIdle()
    assertEquals(FluidMapLoadRecovery(FluidMapLoadFailureKind.Style, null), recoveries.last())
    assertTrue("eventi di tessera consegnati: $events", events.isNotEmpty())
  }

  // --- (2) Token bucket deterministico senza Thread.sleep e thread safety ----------------------------------------

  @Test
  fun tokenBucketEnforcesRainViewerRateLimitDeterministicallyWithoutSleeping() {
    val clockNanos = AtomicLong(0L)
    val waitsNanos = mutableListOf<Long>()
    val bucket = FluidMapHostTokenBucket(
      requestsPerMinute = 100,
      burst = 100,
      nowNanos = clockNanos::get,
      sleepNanos = { nanos, canceled ->
        if (canceled()) throw IOException("Canceled")
        waitsNanos += nanos
        clockNanos.addAndGet(nanos)
      },
    )

    // Prime 100 richieste nella raffica iniziale: attesa zero.
    repeat(100) { bucket.acquire() }
    assertTrue("nessuna attesa entro il burst: $waitsNanos", waitsNanos.isEmpty())

    // 101a e 102a richiesta: ciascuna attende esattamente 60_000 ms / 100 = 600 ms.
    bucket.acquire()
    bucket.acquire()
    assertEquals(listOf(600_000_000L, 600_000_000L), waitsNanos)

    // Annullamento durante l'attesa non consuma gettoni.
    val canceled = AtomicBoolean(true)
    var threw = false
    try {
      bucket.acquire { canceled.get() }
    } catch (_: IOException) {
      threw = true
    }
    assertTrue("una richiesta annullata deve interrompersi", threw)
  }

  @Test
  fun tokenBucketIsThreadSafeUnderConcurrentLoad() {
    val clockNanos = AtomicLong(0L)
    val bucket = FluidMapHostTokenBucket(
      requestsPerMinute = 60,
      burst = 5,
      nowNanos = clockNanos::get,
      sleepNanos = { nanos, _ -> clockNanos.addAndGet(nanos) },
    )
    val pool = Executors.newFixedThreadPool(8)
    try {
      val tasks = List(25) { Callable { bucket.acquire(); true } }
      val results = pool.invokeAll(tasks).map { it.get() }
      assertEquals(25, results.count { it })
      // 5 burst + 20 token a 1 s l'uno -> almeno 20 s avanzati sull'orologio finto.
      assertTrue("avanzamento orologio ${clockNanos.get()}", clockNanos.get() >= 20_000_000_000L)
    } finally {
      pool.shutdownNow()
    }
  }

  // --- (2) + (3) OkHttp interceptor, Cache-Control, host fuori policy e 429 con Retry-After ----------------------

  @Test
  fun okHttpInterceptorThrottlesOverridesCacheControlLeavesOtherHostsUntouchedAndHandles429() {
    ShadowLog.clear()
    val policyServer = MockWebServer()
    val otherServer = MockWebServer()
    policyServer.start()
    otherServer.start()
    try {
      // Usa due nomi host distinti che risolvono entrambi in loopback: "localhost" (in policy) e "127.0.0.1" (fuori policy).
      val policyHost = "localhost"
      val otherHost = "127.0.0.1"
      val clockNanos = AtomicLong(0L)
      val nowEpochMillis = AtomicLong(1_765_678_800_000L) // 2025-12-14T02:20:00Z
      val waitsMs = mutableListOf<Long>()
      val rateLimitEvents = mutableListOf<FluidMapRateLimitEvent>()

      val policy = FluidMapNetworkPolicy(
        mapOf(
          policyHost to FluidMapHostPolicy(
            requestsPerMinute = 60,
            burst = 2,
            cacheControl = "public, max-age=86400, immutable",
          ),
        ),
      )
      val interceptor = FluidMapNetworkInterceptor(
        initialPolicy = policy,
        nowNanos = clockNanos::get,
        nowEpochMillis = nowEpochMillis::get,
        sleepNanos = { nanos, _ ->
          waitsMs += nanos / 1_000_000L
          clockNanos.addAndGet(nanos)
        },
        onRateLimited = { rateLimitEvents += it },
      )
      val client = OkHttpClient.Builder().addInterceptor(interceptor).build()

      // 1. Due richieste entro burst sull'host in policy: 0 attese + Cache-Control riscritto (Expires/Pragma tolti).
      policyServer.enqueue(
        MockResponse().setResponseCode(200)
          .addHeader("Cache-Control", "no-cache")
          .addHeader("Expires", "0")
          .addHeader("Pragma", "no-cache")
          .setBody("tile-1"),
      )
      policyServer.enqueue(MockResponse().setResponseCode(200).setBody("tile-2"))
      policyServer.enqueue(MockResponse().setResponseCode(200).setBody("tile-3"))

      val policyUrl = "http://$policyHost:${policyServer.port}/v2/radar/1/256/6/34/23/2/1_1.png?key=secret-token"
      client.newCall(Request.Builder().url(policyUrl).build()).execute().use { r1 ->
        assertEquals(200, r1.code)
        assertEquals("public, max-age=86400, immutable", r1.header("Cache-Control"))
        assertNull("Expires rimosso dopo override", r1.header("Expires"))
        assertNull("Pragma rimosso dopo override", r1.header("Pragma"))
      }
      client.newCall(Request.Builder().url(policyUrl).build()).execute().use { r2 ->
        assertEquals(200, r2.code)
      }
      assertTrue("prime 2 richieste senza attesa: $waitsMs", waitsMs.isEmpty())

      // 2. Terza richiesta supera il burst (2) -> attesa deterministica di 1000 ms (60 req/min).
      client.newCall(Request.Builder().url(policyUrl).build()).execute().use { r3 ->
        assertEquals(200, r3.code)
      }
      assertEquals(listOf(1_000L), waitsMs)

      // 3. Host FUORI policy: 0 attese e intestazioni originali intatte!
      otherServer.enqueue(
        MockResponse().setResponseCode(200)
          .addHeader("Cache-Control", "max-age=60")
          .addHeader("Expires", "Wed, 21 Oct 2026 07:28:00 GMT")
          .setBody("style"),
      )
      val otherUrl = "http://$otherHost:${otherServer.port}/styles/liberty"
      client.newCall(Request.Builder().url(otherUrl).build()).execute().use { rOther ->
        assertEquals(200, rOther.code)
        assertEquals("max-age=60", rOther.header("Cache-Control"))
        assertNotNull("Expires preservato su host fuori policy", rOther.header("Expires"))
      }
      assertEquals("host fuori policy non deve attendere", listOf(1_000L), waitsMs)

      // 4. HTTP 429 con Retry-After (secondi) + x-ratelimit-* -> evento tipato, NESSUN override Cache-Control,
      //    e backoff rispettato alla richiesta successiva!
      policyServer.enqueue(
        MockResponse().setResponseCode(429)
          .addHeader("Retry-After", "45")
          .addHeader("X-RateLimit-Limit", "100")
          .addHeader("X-RateLimit-Remaining", "0")
          .addHeader("X-RateLimit-Reset", "45")
          .addHeader("Cache-Control", "no-store")
          .setBody("Too Many Requests"),
      )
      policyServer.enqueue(MockResponse().setResponseCode(200).setBody("tile-after-backoff"))

      // Avanza 1 s per avere un gettone e ricevere il 429.
      clockNanos.addAndGet(1_000_000_000L)
      client.newCall(Request.Builder().url(policyUrl).build()).execute().use { r429 ->
        assertEquals(429, r429.code)
        assertEquals("429 non deve mai avere Cache-Control riscritto", "no-store", r429.header("Cache-Control"))
      }
      assertEquals(1, rateLimitEvents.size)
      val event = rateLimitEvents.single()
      assertEquals(policyHost, event.host)
      assertEquals(45_000L, event.retryAfterMillis)
      assertEquals(100, event.limit)
      assertEquals(0, event.remaining)
      assertEquals(45L, event.resetSeconds)

      // La richiesta subito dopo il 429 deve attendere esattamente 45_000 ms (Retry-After).
      waitsMs.clear()
      client.newCall(Request.Builder().url(policyUrl).build()).execute().use { rAfter ->
        assertEquals(200, rAfter.code)
      }
      assertEquals("backoff 429 rispettato al millisecondo", listOf(45_000L), waitsMs)

      // Riservatezza R7-C2: i log del 429 non devono mai contenere chiavi, percorso o coordinate tessera 6/34/23.
      val logs = ShadowLog.getLogsForTag(FluidMapLog).joinToString("\n") { it.msg }
      assertFalse("chiave segreta nei log: $logs", logs.contains("secret-token"))
      assertFalse("tessera z/x/y nei log: $logs", logs.contains("6/34/23"))
      assertTrue("host presente nei log: $logs", logs.contains(policyHost))
    } finally {
      policyServer.shutdown()
      otherServer.shutdown()
    }
  }

  @Test
  fun retryAfterSupportsHttpDateAndRateLimitResetFallback() {
    val nowMs = 1_765_678_800_000L
    val futureDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
      Instant.ofEpochMilli(nowMs + 30_000L).atZone(ZoneOffset.UTC),
    )
    assertEquals(30_000L, parseFluidMapRetryAfterMillis(futureDate, nowMs))
    val pastDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(
      Instant.ofEpochMilli(nowMs - 10_000L).atZone(ZoneOffset.UTC),
    )
    assertEquals(0L, parseFluidMapRetryAfterMillis(pastDate, nowMs))
    assertEquals(12_000L, parseFluidMapRetryAfterMillis("12", nowMs))
    assertNull(parseFluidMapRetryAfterMillis("-5", nowMs))
    assertNull(parseFluidMapRetryAfterMillis("presto", nowMs))

    // Fallback da x-ratelimit-reset (Unix epoch seconds) quando Retry-After manca.
    val server = MockWebServer()
    server.start()
    try {
      val resetEpochSec = (nowMs + 25_000L) / 1_000L
      server.enqueue(
        MockResponse().setResponseCode(429)
          .addHeader("x-rate-limit-reset", resetEpochSec.toString())
          .addHeader("x-rate-limit-limit", "100")
          .addHeader("x-rate-limit-remaining", "0"),
      )
      val captured = mutableListOf<FluidMapRateLimitEvent>()
      val interceptor = FluidMapNetworkInterceptor(
        initialPolicy = FluidMapNetworkPolicy.Default,
        nowEpochMillis = { nowMs },
        onRateLimited = { captured += it },
      )
      val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
      client.newCall(Request.Builder().url(server.url("/tile.png")).build()).execute().close()
      val event = captured.single()
      assertEquals(25_000L, event.retryAfterMillis)
      assertEquals(100, event.limit)
      assertEquals(0, event.remaining)
      assertEquals(resetEpochSec, event.resetSeconds)
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun fluidMapNetworkConfigureAndResetWorkCleanly() {
    val policy = FluidMapNetworkPolicy.rateLimits(
      "tilecache.rainviewer.com" to 100,
      cacheControl = "public, max-age=3600, immutable",
    )
    // 1. Prima dell'avvio di MapLibre: configure/reset non devono lanciare MapLibreConfigurationException.
    FluidMapNetwork.configure(policy)
    assertEquals(100, FluidMapNetwork.policy.ruleFor("TILECACHE.RAINVIEWER.COM")?.requestsPerMinute)
    assertNull(FluidMapNetwork.policy.ruleFor("tiles.openfreemap.org"))

    // 2. Al momento dell'avvio (applyIfConfigured) e su reset: installa e rimuove il client OkHttp configurato.
    val installed = mutableListOf<OkHttpClient?>()
    FluidMapNetwork.okHttpInstaller = { installed += it }
    try {
      FluidMapNetwork.applyIfConfigured()
      assertEquals(1, installed.size)
      val firstClient = installed[0]
      assertNotNull(firstClient)
      assertEquals(20, firstClient!!.dispatcher.maxRequestsPerHost)

      // Riconfigurazione a caldo riusa lo stesso OkHttpClient senza ricreare il pool ne' reinstallarlo inutilmente.
      FluidMapNetwork.configure(FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 60))
      assertEquals(1, installed.size)
      assertEquals(60, FluidMapNetwork.policy.ruleFor("tilecache.rainviewer.com")?.requestsPerMinute)

      FluidMapNetwork.reset()
      assertTrue(FluidMapNetwork.policy.isEmpty)
      assertEquals(2, installed.size)
      assertNull(installed[1])

      // Dopo reset, una nuova configure reinstalla lo stesso OkHttpClient.
      FluidMapNetwork.configure(FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 80))
      assertEquals(3, installed.size)
      assertTrue(installed[2] === firstClient)
    } finally {
      FluidMapNetwork.okHttpInstaller = null
    }
  }

  @Test
  fun hugeRetryAfterAndRateLimitResetAreCappedAtDefensiveMaxBackoff() {
    val maxExpectedMs = 15 * 60_000L
    val server = MockWebServer()
    server.start()
    try {
      // Orologio nanoTime negativo (valido su JVM) per verificare assenza di overflow in blockedUntilNanos.
      val clockNanos = AtomicLong(-5_000_000_000L)
      val nowMs = 1_765_678_800_000L
      val waitsMs = mutableListOf<Long>()
      val events = mutableListOf<FluidMapRateLimitEvent>()
      val interceptor = FluidMapNetworkInterceptor(
        initialPolicy = FluidMapNetworkPolicy.rateLimits("localhost" to 60),
        nowNanos = clockNanos::get,
        nowEpochMillis = { nowMs },
        sleepNanos = { nanos, _ ->
          waitsMs += nanos / 1_000_000L
          clockNanos.addAndGet(nanos)
        },
        onRateLimited = { events += it },
      )
      val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
      val url = "http://localhost:${server.port}/tile.png"

      // 1. Retry-After enorme (292 anni) -> tetto difensivo <= 15 min sia sull'evento sia sul backoff del bucket.
      server.enqueue(MockResponse().setResponseCode(429).addHeader("Retry-After", "999999999999999999"))
      server.enqueue(MockResponse().setResponseCode(200).setBody("ok-1"))
      client.newCall(Request.Builder().url(url).build()).execute().close()
      assertEquals(maxExpectedMs, events.last().retryAfterMillis)
      waitsMs.clear()
      client.newCall(Request.Builder().url(url).build()).execute().close()
      assertEquals("backoff 429 limitato al tetto difensivo", listOf(maxExpectedMs), waitsMs)

      // 2. x-ratelimit-reset enorme -> stesso tetto difensivo.
      server.enqueue(MockResponse().setResponseCode(429).addHeader("x-ratelimit-reset", "999999999999999999"))
      server.enqueue(MockResponse().setResponseCode(200).setBody("ok-2"))
      clockNanos.addAndGet(1_000_000_000L)
      client.newCall(Request.Builder().url(url).build()).execute().close()
      assertEquals(maxExpectedMs, events.last().retryAfterMillis)
      waitsMs.clear()
      client.newCall(Request.Builder().url(url).build()).execute().close()
      assertEquals("backoff x-ratelimit-reset limitato al tetto difensivo", listOf(maxExpectedMs), waitsMs)

      // 3. Data HTTP RFC 1123 fra 100 anni -> stesso tetto difensivo.
      val farFuture = DateTimeFormatter.RFC_1123_DATE_TIME.format(
        Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC).plusYears(100),
      )
      assertEquals(maxExpectedMs, parseFluidMapRetryAfterMillis(farFuture, nowMs))
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun invalidCacheControlHeaderValuesAreRejectedInInit() {
    val invalidValues = listOf(
      "public, max-age=60\u0000",
      "public, max-age=60\u007f",
      "public, max-age=60\u001f",
      "public, max-age=60\u00e8",
      "public, max-age=60\r\nX-Injected: 1",
    )
    for (bad in invalidValues) {
      var threw = false
      try {
        FluidMapHostPolicy(cacheControl = bad)
      } catch (_: IllegalArgumentException) {
        threw = true
      }
      assertTrue("Cache-Control non ASCII/controllo deve fallire in init: ${bad.map { it.code }}", threw)
    }
    // Tabulazione e ASCII stampabile 0x20..0x7E sono ammessi da OkHttp.
    val valid = FluidMapHostPolicy(cacheControl = "public,\tmax-age=86400, immutable")
    assertEquals("public,\tmax-age=86400, immutable", valid.cacheControl)
  }

  @Test
  fun cacheControlOverrideAppliesTo200And304ButNot204NoContent() {
    val server = MockWebServer()
    server.start()
    try {
      val overrideValue = "public, max-age=86400, immutable"
      val interceptor = FluidMapNetworkInterceptor(
        initialPolicy = FluidMapNetworkPolicy(
          mapOf("localhost" to FluidMapHostPolicy(cacheControl = overrideValue)),
        ),
      )
      val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
      val url = "http://localhost:${server.port}/tile.png"

      server.enqueue(MockResponse().setResponseCode(200).addHeader("Cache-Control", "no-cache").setBody("tile"))
      server.enqueue(MockResponse().setResponseCode(304).addHeader("Cache-Control", "no-cache"))
      server.enqueue(MockResponse().setResponseCode(204).addHeader("Cache-Control", "no-store").addHeader("Expires", "0"))

      client.newCall(Request.Builder().url(url).build()).execute().use { r200 ->
        assertEquals(200, r200.code)
        assertEquals(overrideValue, r200.header("Cache-Control"))
      }
      client.newCall(Request.Builder().url(url).build()).execute().use { r304 ->
        assertEquals(304, r304.code)
        assertEquals(overrideValue, r304.header("Cache-Control"))
      }
      client.newCall(Request.Builder().url(url).build()).execute().use { r204 ->
        assertEquals(204, r204.code)
        assertEquals("204 No Content non deve mai ricevere Cache-Control riscritto", "no-store", r204.header("Cache-Control"))
        assertEquals("Expires su 204 deve restare intatto", "0", r204.header("Expires"))
      }
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun failTileLoadArmsRecoveryGateWhenOnlyOnLoadRecoveredIsProvided() {
    val engine = FluidSketchMapEngine()
    val state = FluidMapState(FluidMapCamera(duomo, 9.0))
    val layer = FluidMapRasterLayer("radar-0", listOf("https://tilecache.rainviewer.com/v2/radar/1/256/{z}/{x}/{y}/2/1_1.png"))
    val recoveries = mutableListOf<FluidMapLoadRecovery>()

    compose.setContent {
      FluidTheme(EngineSettings()) {
        engine.Surface(
          state = state,
          style = FluidMapStyles.Explore,
          dark = false,
          modifier = Modifier.fillMaxSize(),
          rasterLayers = listOf(layer),
          onLoadFailed = null,
          onMapLongClick = null,
          onTileEvent = null,
          onLoadRecovered = { recoveries += it },
        )
      }
    }
    compose.waitForIdle()

    compose.runOnIdle {
      assertTrue("failTileLoad deve armare il gate quando onLoadRecovered != null", engine.failTileLoad("radar-0"))
      assertTrue("succeedTileLoad deve emettere il recupero", engine.succeedTileLoad("radar-0"))
    }
    assertEquals(listOf(FluidMapLoadRecovery(FluidMapLoadFailureKind.RasterLayer, "radar-0")), recoveries)
  }

  @Test
  fun applyIfConfiguredIsIdempotentAndResetClearsExtraListeners() {
    val installed = mutableListOf<OkHttpClient?>()
    val extraEvents = mutableListOf<FluidMapRateLimitEvent>()
    FluidMapNetwork.okHttpInstaller = { installed += it }
    try {
      FluidMapNetwork.addRateLimitListener { extraEvents += it }
      FluidMapNetwork.configure(FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 100))
      val countAfterConfigure = installed.size
      FluidMapNetwork.applyIfConfigured()
      FluidMapNetwork.applyIfConfigured()
      assertEquals("applyIfConfigured ripetuto sullo stesso client deve essere idempotente", countAfterConfigure, installed.size)

      FluidMapNetwork.dispatchRateLimitForTest(FluidMapRateLimitEvent("tilecache.rainviewer.com", 5_000L))
      assertEquals(1, extraEvents.size)

      FluidMapNetwork.reset()
      assertNull(installed.last())
      FluidMapNetwork.dispatchRateLimitForTest(FluidMapRateLimitEvent("tilecache.rainviewer.com", 5_000L))
      assertEquals("reset deve svuotare anche gli extraListeners", 1, extraEvents.size)
    } finally {
      FluidMapNetwork.okHttpInstaller = null
    }
  }

  @Test
  fun concurrentUpdatePolicyDoesNotLeakOldBucketIntoNewPolicy() {
    val server = MockWebServer()
    server.start()
    val pool = Executors.newFixedThreadPool(4)
    try {
      val clockNanos = AtomicLong(0L)
      val interceptor = FluidMapNetworkInterceptor(
        initialPolicy = FluidMapNetworkPolicy.rateLimits("localhost" to 600),
        nowNanos = clockNanos::get,
        sleepNanos = { nanos, _ -> clockNanos.addAndGet(nanos) },
      )
      val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
      val url = "http://localhost:${server.port}/tile.png"
      repeat(40) { server.enqueue(MockResponse().setResponseCode(200).setBody("ok")) }

      val tasks = List(20) { idx ->
        Callable {
          if (idx % 4 == 0) {
            interceptor.updatePolicy(FluidMapNetworkPolicy.rateLimits("localhost" to 60))
          }
          client.newCall(Request.Builder().url(url).build()).execute().close()
          true
        }
      }
      assertEquals(20, pool.invokeAll(tasks).count { it.get() })

      // Dopo l'ultimo updatePolicy con burst=1 e 60 req/min, la 2a richiesta deve attendere esattamente 1000 ms.
      val waitsMs = mutableListOf<Long>()
      val finalClock = AtomicLong(0L)
      val finalInterceptor = FluidMapNetworkInterceptor(
        initialPolicy = FluidMapNetworkPolicy.rateLimits("localhost" to 600),
        nowNanos = finalClock::get,
        sleepNanos = { nanos, _ ->
          waitsMs += nanos / 1_000_000L
          finalClock.addAndGet(nanos)
        },
      )
      val finalClient = OkHttpClient.Builder().addInterceptor(finalInterceptor).build()
      finalClient.newCall(Request.Builder().url(url).build()).execute().close()
      finalInterceptor.updatePolicy(
        FluidMapNetworkPolicy(mapOf("localhost" to FluidMapHostPolicy(requestsPerMinute = 60, burst = 1))),
      )
      finalClient.newCall(Request.Builder().url(url).build()).execute().close()
      finalClient.newCall(Request.Builder().url(url).build()).execute().close()
      assertEquals("dopo updatePolicy vince il nuovo bucket (burst=1, 60 rpm)", listOf(1_000L), waitsMs)
    } finally {
      pool.shutdownNow()
      server.shutdown()
    }
  }
}
