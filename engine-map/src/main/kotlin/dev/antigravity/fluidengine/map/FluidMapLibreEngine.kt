/*
 * engine-map (4.0, F8.26): la mappa vera, con MapLibre Native (BSD-2-Clause) e le tessere di OpenStreetMap. Codice del
 * Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Trace
import android.graphics.Bitmap
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.fluidengine.diagnostics.FluidLogFailure
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.maps.UiSettings
import org.maplibre.android.snapshotter.MapSnapshotter
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.TransitionOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.android.tile.TileOperation
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Come si disegna la mappa vera.
 *
 * - [Texture]: una `TextureView`, disegnata dentro Compose. Il vetro dei comandi e del foglio la rifrange e la sfoca,
 *   come in Mappe. **Di serie e per tutti i telefoni**, col limite dei fotogrammi ([FluidMapLibreEngine.maximumFps]).
 *   Per i telefoni deboli il modo leggero e' questo con un vetro semplice sopra (la sfocatura con la tinta, dalla scala
 *   del vetro), non [Surface].
 * - [Surface]: una `SurfaceView`, in una finestra sua: il vetro non la vede e sopra la mappa si vede chiaro, senza
 *   sfocatura (resta leggibile: la tinta e il filo ci sono). **Solo a mano: nessuna fascia la sceglie.** Fino alla
 *   F8.26b era nera: [FluidMap] la teneva dentro la registrazione del vetro, e il buco della `SurfaceView` nella finestra
 *   restava chiuso li' dentro. Dalla F8.26c sta fuori, e sul Tab S9 si vede (26/11/2026).
 *
 * Le misure sul Tab S9 col dito che trascina (26/11/2026, `sessioni/f8-26`): [Texture] col limite disegna 112 fotogrammi
 * al secondo (senza limite 252), il filo di MapLibre usa il 52% di un core (senza limite 76%, in [Surface] 51%), 2
 * fotogrammi in ritardo su 636 come senza limite. Il RenderThread dell'app costa di piu' che in [Surface] (49% contro 27%):
 * e' la tessera copiata nella finestra e il vetro che la rifrange.
 */
enum class FluidMapRenderMode { Texture, Surface }

/**
 * La mappa vera, con MapLibre Native e gli stili di [FluidMapStyles] (OpenFreeMap di serie).
 *
 * - **Pigra.** MapLibre parte al primo fotogramma dopo quello in cui la mappa compare, mai all'avvio dell'app: la pagina
 *   si apre col colore dello stile e la mappa arriva subito dopo.
 * - **I gesti sono di MapLibre** (trascinare, lanciare, pizzicare, ruotare, doppio tocco), senza inclinazione: la camera
 *   la dice allo stato a ogni fotogramma. I comandi di MapLibre (bussola, logo, attribuzione) sono spenti: li disegna
 *   [FluidMap], di vetro, con l'attribuzione sempre in vista.
 * - **Il ciclo di vita** della `MapView` segue quello della pagina, e alla memoria che manca la libera.
 * - **La cartolina** e' un `MapSnapshotter`: un'immagine ferma, che poi non costa piu' niente.
 * - **Le scritte nella lingua del telefono** (R4), col nome locale dove manca, come Mappe: lo stile si scarica e si
 *   riscrive prima di darlo a MapLibre, per la mappa viva e per la cartolina (`FluidMapStyleLoader`).
 *
 * Il tempo di disegno di ogni fotogramma di MapLibre e' un contatore di traccia, `FluidMap.drawUs` (Perfetto), per le
 * misure sul telefono.
 *
 * MapLibre non si disegna in Robolectric: le prove sul computer usano [FluidSketchMapEngine].
 *
 * @param maximumFps quanti fotogrammi al secondo MapLibre disegna al piu' (`MapView.setMaximumFps`), solo in
 *   [FluidMapRenderMode.Texture]:
 *   di serie il ritmo piu' alto dello schermo ([screenMaximumFps]); 0 senza limite. In una `TextureView` MapLibre non
 *   aspetta lo schermo: sul Tab S9 (120 Hz), col dito che trascina, disegnava **220 fotogrammi al secondo**, e l'app ne
 *   poteva mostrare al piu' 120. Meta' del lavoro del suo filo (64% di un core) finiva buttato (F8.26c, 26/11/2026).
 *   In [FluidMapRenderMode.Surface] il ritmo lo da' gia' lo schermo.
 */
class FluidMapLibreEngine(
  context: Context,
  val renderMode: FluidMapRenderMode = FluidMapRenderMode.Texture,
  val maximumFps: Int = screenMaximumFps(context),
) : FluidMapEngine {
  private val appContext = context.applicationContext

  /** Chi scarica lo stile, per il servizio delle tessere (le regole di OpenFreeMap): l'app e la sua versione. */
  private val userAgent: String by lazy {
    @Suppress("DEPRECATION")
    val version = runCatching { appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName }
      .getOrNull() ?: "0"
    "${appContext.packageName}/$version FluidEngine-map Android/${Build.VERSION.SDK_INT}"
  }

  /** Lo stile di [uri] con le scritte in [language] (R4), per la mappa viva e per la cartolina. */
  private suspend fun styleBuilder(uri: String, language: String): Style.Builder =
    FluidMapStyleLoader.builder(uri, language, appContext.cacheDir) { FluidMapStyleLoader.download(it, userAgent) }

  override val glassSamplesMap: Boolean get() = renderMode == FluidMapRenderMode.Texture

  @Composable
  override fun Surface(state: FluidMapState, style: FluidMapStyle, dark: Boolean, modifier: Modifier) {
    Surface(state, style, dark, modifier, emptyList(), null)
  }

  /**
   * FW-02 · La mappa viva con gli strati raster dell'app. Gli strati sono una `RasterSource` con il suo `RasterLayer`
   * ciascuno (gli id `fluid-raster:<id>`): sotto il primo `SymbolLayer` dello stile o in cima ([FluidMapRasterPlacement]).
   * Un cambio di sola opacita' o dissolvenza tocca solo `raster-opacity` (con la sua transizione) e `raster-fade-duration`
   * dello strato montato; uno strato a opacita' 0 resta montato a un'opacita' invisibile ([mapLibreRasterOpacity]), cosi'
   * MapLibre ne scarica le tessere. Lo stile nuovo (tema, lingua, un altro stile, anche lo stesso id con un altro
   * indirizzo) arriva senza gli strati dell'app: si rimettono tutti nel richiamo di `setStyle`. Il motore tocca solo gli
   * strati e le sorgenti che ha creato ([FluidMapOwnedRasterTarget]). `onDidFailLoadingMap` di MapLibre arriva a
   * [onStyleLoadFailed] una volta per tentativo di caricamento.
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onStyleLoadFailed: ((String) -> Unit)?,
  ) {
    MapSurface(state, style, dark, modifier, rasterLayers, onStyleLoadFailed, null, null, null, null)
  }

  /**
   * R37 · FW-15 · La mappa viva con il motivo tipato e la pressione lunga. Lo stile che non arriva e' l'`onDidFailLoadingMap`
   * di MapLibre (che parte solo per lo stile); una tessera che non arriva e' il suo `OnTileActionListener` con
   * `TileOperation.Error`, della mappa o di uno strato dell'app secondo la sorgente ([FluidMapTileFailureGate]). La
   * pressione lunga e' l'`OnMapLongClickListener` di MapLibre: il gesto lo decide lui, e non fa anche un tocco.
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
  ) {
    MapSurface(state, style, dark, modifier, rasterLayers, null, onLoadFailed, onMapLongClick, null, null)
  }

  /**
   * R38 · FW-18 · La mappa viva con eventi di tessera per sorgente ([onTileEvent], da `TileOperation` di MapLibre),
   * recupero dopo errori di stile o di strato ([onLoadRecovered]), motivo tipato ([onLoadFailed]) e pressione lunga
   * ([onMapLongClick]). Popola autonomamente `sizePx`, `density`, `reducedMotion` e `renderCount` su [state].
   */
  @Composable
  override fun Surface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
    onTileEvent: ((FluidMapTileEvent) -> Unit)?,
    onLoadRecovered: ((FluidMapLoadRecovery) -> Unit)?,
  ) {
    MapSurface(state, style, dark, modifier, rasterLayers, null, onLoadFailed, onMapLongClick, onTileEvent, onLoadRecovered)
  }

  /** La mappa viva di tutte le superfici: [onStyleLoadFailed] (R36), [onLoadFailed] (R37), [onTileEvent]/[onLoadRecovered] (R38). */
  @Composable
  internal fun MapSurface(
    state: FluidMapState,
    style: FluidMapStyle,
    dark: Boolean,
    modifier: Modifier,
    rasterLayers: List<FluidMapRasterLayer>,
    onStyleLoadFailed: ((String) -> Unit)?,
    onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
    onMapLongClick: ((FluidGeoPoint) -> Unit)?,
    onTileEvent: ((FluidMapTileEvent) -> Unit)?,
    onLoadRecovered: ((FluidMapLoadRecovery) -> Unit)?,
  ) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val reduced = LocalFluidMotionPolicy.current.reducedMotion
    var lastSize by remember { mutableStateOf(IntSize.Zero) }
    SideEffect {
      state.reducedMotion = reduced
      if (lastSize != IntSize.Zero) state.reportViewport(lastSize, density) else state.density = density
    }
    val sizedModifier = modifier
      .fillMaxSize()
      .onSizeChanged { size ->
        lastSize = size
        state.reportViewport(size, density)
      }
    val styleFailed by rememberUpdatedState(onStyleLoadFailed)
    val loadFailed by rememberUpdatedState(onLoadFailed)
    val tileEvent by rememberUpdatedState(onTileEvent)
    val loadRecovered by rememberUpdatedState(onLoadRecovered)
    var ready by remember { mutableStateOf(MapLibre.hasInstance()) }
    LaunchedEffect(Unit) {
      if (!ready) {
        // Un fotogramma prima: la pagina compare col fondo dello stile, poi parte il motore.
        withFrameNanos { }
        ensureStarted(appContext)
        ready = true
      } else {
        FluidMapNetwork.applyIfConfigured()
      }
    }
    val placeholder = if (dark) style.darkSwatch else style.swatch
    // La lingua delle scritte: quella del telefono (o dell'app, se ne sceglie una), letta qui per seguirne il cambio.
    val language = FluidMapStyleLoader.language(LocalConfiguration.current.locales[0])
    if (!ready) {
      Box(sizedModifier.background(placeholder))
      return
    }
    val view = remember(context) {
      // Anche se MapLibre.getInstance() e' stato chiamato direttamente dall'app dopo FluidMapNetwork.configure(),
      // installa il client OkHttp prima della prima richiesta di MapView (guardia idempotente in FluidMapNetwork).
      FluidMapNetwork.applyIfConfigured()
      val options = MapLibreMapOptions.createFromAttributes(context)
        .textureMode(renderMode == FluidMapRenderMode.Texture)
        .camera(state.camera.toPosition())
        .attributionEnabled(false)
        .logoEnabled(false)
        .compassEnabled(false)
        .foregroundLoadColor(placeholder.toArgbInt())
      MapView(context, options).also {
        if (renderMode == FluidMapRenderMode.Texture && maximumFps > 0) it.setMaximumFps(maximumFps)
      }
    }
    MapViewLifecycle(view)
    val driver = remember(view) { MapLibreDriver(state) }
    // R37 · FW-15: la rotazione col dito, letta qui per seguirne il cambio; i settaggi la prendono al collegamento.
    val gestures = remember(view) { MapLibreUiSettingsBinder() }
    val rotate = state.rotateGesturesEnabled
    SideEffect {
      gestures.rotateGesturesEnabled = rotate
      driver.onLongClick = onMapLongClick
      driver.onStyleRecovered = { loadRecovered?.invoke(FluidMapLoadRecovery(FluidMapLoadFailureKind.Style)) }
    }
    DisposableEffect(view, state) {
      // FW-02 (review R36): un FluidMapState nuovo sulla stessa vista riusa il conducente, la mappa e lo stile caricato;
      // da qui la camera la sente il nuovo stato.
      driver.state = state
      val frames = MapView.OnDidFinishRenderingFrameListener { _, _, renderSeconds ->
        if (Build.VERSION.SDK_INT >= 29) Trace.setCounter("FluidMap.drawUs", (renderSeconds * 1_000_000).toLong())
        state.reportRendered()
      }
      view.addOnDidFinishRenderingFrameListener(frames)
      // FW-02: lo stile che MapLibre non carica (la rete, un indirizzo sbagliato) lo sente l'app, una volta per
      // tentativo: MapLibre ritenta le richieste e lo ripete. Il registro dice il motivo senza indirizzi ne' tessere (R7-C2).
      val failed = MapView.OnDidFailLoadingMapListener { reason ->
        if (driver.styleFailed()) {
          Log.w(FluidMapLog, "stile: MapLibre non lo carica, «${fluidMapLogReason(reason)}»")
          styleFailed?.invoke(reason ?: "")
          loadFailed?.invoke(FluidMapLoadFailure(FluidMapLoadFailureKind.Style, fluidMapLoadFailureMessage(reason)))
        }
      }
      view.addOnDidFailLoadingMapListener(failed)
      view.getMapAsync { map ->
        gestures.bind(map.uiSettings)
        map.setMinZoomPreference(state.minZoom)
        map.setMaxZoomPreference(state.maxZoom)
        // R37 · FW-15: il conducente collega lo stato (attach) prima di dirgli la camera della mappa.
        driver.bind(map)
      }
      onDispose {
        view.removeOnDidFinishRenderingFrameListener(frames)
        view.removeOnDidFailLoadingMapListener(failed)
        gestures.unbind()
        state.detach(driver)
        driver.unbind()
      }
    }
    // R37 · FW-15 + R38 · FW-18: l'ascolto delle tessere (`OnTileActionListener`) si registra solo se qualcuno ascolta
    // errori tipati, eventi di tessera o recupero. Preserva l'handling di `Error` esistente (una volta per sorgente,
    // senza loggare coordinate/URL) ed emette eventi di tessera e recupero.
    val listensToTiles = onLoadFailed != null || onTileEvent != null || onLoadRecovered != null
    DisposableEffect(view, driver, listensToTiles) {
      if (!listensToTiles) return@DisposableEffect onDispose { }
      val tiles = MapView.OnTileActionListener { op, x, y, z, _, _, sourceId ->
        handleMapLibreTileAction(
          op = op,
          x = x,
          y = y,
          z = z,
          sourceId = sourceId,
          gate = driver.tileFailures,
          layers = driver.rasterLayers,
          onTileEvent = tileEvent,
          onLoadFailed = loadFailed,
          onLoadRecovered = loadRecovered,
        )
      }
      view.addOnTileActionListener(tiles)
      onDispose { view.removeOnTileActionListener(tiles) }
    }
    // Lo stile arriva scaricato e riscritto nella lingua delle scritte (R4); se la mappa non e' ancora pronta, lo mette
    // lei appena lo e'.
    // FW-02 (review R36): la chiave e' lo stile intero, non il suo id: uno stile dell'app con lo stesso id e un altro
    // indirizzo e' uno stile nuovo.
    LaunchedEffect(driver, style, dark, language) {
      val builder = styleBuilder(style.uriFor(dark), language)
      driver.applyStyle(builder, minOf(state.maxZoom, style.maxZoom))
    }
    // FW-02: gli strati raster dopo ogni composizione; se lo stile non c'e' ancora li mette lui appena arriva.
    SideEffect { driver.setRasterLayers(rasterLayers) }
    AndroidView(factory = { view }, modifier = sizedModifier)
  }

  override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? = withContext(Dispatchers.Main.immediate) {
    ensureStarted(appContext)
    // R6 C4b (Tab S9, R11): le cartoline di Firenze restavano col solo fondo dello stile, mentre la mappa viva caricava le
    // strade; la R8 le faceva, e in mezzo c'e' il posto del segnaposto di R10-A ([reservePostcardPin]). Se con lui la
    // fotografia fallisce o esce senza tessere, si rifa' subito senza, e per il resto del processo non si mette piu': meglio
    // un nome sotto il segnaposto che una cartolina vuota. Il registro dice cosa e' successo (`adb logcat -s FluidMap`).
    val background = if (request.dark) request.style.darkSwatch else request.style.swatch
    val reserved = if (reserveWorks) take(request, reserve = true) else null
    if (reserved != null && !fluidPostcardLooksEmpty(reserved, background)) {
      Log.i(FluidMapLog, "cartolina: fatta, col posto del segnaposto")
      return@withContext reserved
    }
    val plain = take(request, reserve = false)
    if (reserveWorks && plain != null && !fluidPostcardLooksEmpty(plain, background)) {
      reserveWorks = false
      Log.w(FluidMapLog, "cartolina: col posto del segnaposto ${if (reserved == null) "nessuna fotografia" else "solo il fondo"}, " +
        "senza la mappa c'e': il posto del segnaposto resta spento in questo processo")
    }
    if (plain != null) Log.i(FluidMapLog, "cartolina: fatta, senza il posto del segnaposto")
    plain ?: reserved
  }

  /**
   * Una fotografia di [request], col posto del segnaposto ([reserve]) o senza. Null se MapLibre dice di no o lancia
   * (registrato): la cartolina allora rifà la fotografia senza il posto ([snapshot]) o riprova più tardi.
   *
   * **R6-C4c · Lo stile in linea si carica dentro il costruttore.** Lo stile scaricato e riscritto nella lingua (R4) va a
   * MapLibre come testo (`Style.Builder.fromJson`), e MapLibre lo legge **dentro** il costruttore di `MapSnapshotter`: il
   * suo `onDidFinishLoadingStyle` parte prima che la fotografia esista dal lato nativo. Le sorgenti, gli strati e le
   * immagini aggiunte allo `Style.Builder` ([withPinReserve]) arrivano proprio lì, e MapLibre risponde `IllegalStateException:
   * invalid native peer`, dal costruttore. Sul Tab S9 (R13, dopo `pm clear`) le due cartoline della scena uscivano così:
   * l'eccezione arrivava a [FluidMapSnapshots], che la prendeva per una libreria che manca e non riprovava più, e restavano
   * il fondo, il segnaposto e i crediti. Con lo stile per indirizzo (`fromUri`) la lettura è dopo, e le aggiunte vanno.
   *
   * Quindi con lo stile in linea il posto del segnaposto sta **nel testo dello stile** (sorgente e strato,
   * [FluidMapStyleLoader.withPinReserve]) e lo `Style.Builder` resta senza aggiunte; l'immagine trasparente, che nel testo non
   * può stare, si dà alla fotografia appena costruita (`addImage`), e di nuovo se MapLibre dice che manca
   * (`onStyleImageMissing`). Con lo stile per indirizzo resta com'era (R10-A). Un'eccezione di MapLibre non esce più da qui.
   */
  private suspend fun take(request: FluidMapSnapshotRequest, reserve: Boolean): ImageBitmap? {
    // La lingua della chiave della cache (FluidMapSnapshots): la cartolina e' scritta in quella.
    val style = styleBuilder(request.style.uriFor(request.dark), FluidMapStyleLoader.labelLanguage())
    val pin = if (reserve) pinReserve(request) else null
    val inline = style.json
    val builder = when {
      pin == null -> style
      // Il testo dello stile si rilegge e si riscrive fuori dal thread principale, come la lingua (R4).
      inline != null -> withContext(Dispatchers.Default) {
        FluidMapStyleLoader.withPinReserve(inline, PostcardPinReserveId, pin.longitude, pin.latitude)
      }?.let { Style.Builder().fromJson(it) }
        ?: run {
          Log.w(FluidMapLog, "cartolina: il posto del segnaposto non entra nello stile")
          return null
        }
      else -> style.withPinReserve(pin)
    }
    val label = when {
      pin == null -> ""
      inline != null -> " (col posto del segnaposto, stile in linea)"
      else -> " (col posto del segnaposto, stile per indirizzo)"
    }
    val widthDp = (request.widthPx / request.density).toInt().coerceAtLeast(1)
    val heightDp = (request.heightPx / request.density).toInt().coerceAtLeast(1)
    return suspendCancellableCoroutine { continuation ->
      // Le misure in dp con la densita' dello schermo: lo zoom vuol dire la stessa cosa della mappa viva.
      val options = MapSnapshotter.Options(widthDp, heightDp)
        .withStyleBuilder(builder)
        .withCameraPosition(request.camera.toPosition())
        .withPixelRatio(request.density)
        .withLogo(false)
        .withAttribution(false)
      val snapshotter = try {
        MapSnapshotter(appContext, options).also { snapshotter ->
          if (pin != null && inline != null) {
            // Lo stile in linea e' gia' letto e la fotografia esiste: ora l'immagine si puo' dare.
            snapshotter.addImage(PostcardPinReserveId, pin.image, false)
            snapshotter.setObserver(object : MapSnapshotter.Observer {
              override fun onDidFinishLoadingStyle() = Unit

              override fun onStyleImageMissing(imageName: String) {
                if (imageName == PostcardPinReserveId) snapshotter.addImage(PostcardPinReserveId, pin.image, false)
              }
            })
          }
        }
      } catch (e: RuntimeException) {
        // Una libreria che manca e' un Error, non passa di qui: lo prende FluidMapSnapshots e non riprova.
        Log.w(FluidMapLog, "cartolina$label: MapSnapshotter lancia; ${FluidLogFailure.describe(e)}")
        continuation.resume(null)
        return@suspendCancellableCoroutine
      }
      // R6-C4c: la fotografia lasciata a metà si ferma sul thread principale, l'unico che MapSnapshotter accetta. La
      // cancellazione arriva anche da altri fili: il tempo massimo di FluidMapSnapshots (20 s) scade sul DefaultExecutor,
      // e `cancel()` chiamato da lì faceva cadere l'app (CalledFromWorkerThreadException, emulatore, 1/12).
      continuation.invokeOnCancellation {
        if (Looper.myLooper() == Looper.getMainLooper()) snapshotter.cancel() else mainHandler.post { snapshotter.cancel() }
      }
      snapshotter.start(
        { snapshot -> if (continuation.isActive) continuation.resume(snapshot.bitmap.asImageBitmap()) },
        { error ->
          Log.w(FluidMapLog, "cartolina$label: MapSnapshotter dice «${fluidMapLogReason(error)}»")
          if (continuation.isActive) continuation.resume(null)
        },
      )
    }
  }

  /** R10-A · Il posto del segnaposto di una cartolina: l'immagine trasparente e il punto dove sta. */
  private class PinReserve(val image: Bitmap, val longitude: Double, val latitude: Double)

  /**
   * R10-A · Il posto del segnaposto nella cartolina, dentro la mappa ferma. La cartolina disegna il suo segnaposto sopra
   * l'immagine, al centro ([FluidMapPostcard]); le scritte della mappa non lo sapevano, e il nome che MapLibre metteva sul
   * punto ci finiva sotto: sulla cartolina di Piazza della Signoria si leggeva «Fir◉e» (turno A sul Tab S9, 29/11). Qui
   * la mappa ferma riceve sul punto un simbolo **trasparente** grande quanto il segnaposto, appoggiato sulla punta
   * ([postcardPinReserve]), nello strato piu' in alto: MapLibre lo piazza per primo, e ogni scritta che lo toccherebbe la
   * sposta o la toglie, come le scritte sotto un segnaposto vero di Mappe. Il simbolo non si vede: la cartolina e' uguale
   * a prima, salvo i nomi che non finiscono piu' sotto il segnaposto.
   */
  private fun pinReserve(request: FluidMapSnapshotRequest): PinReserve {
    val reserve = postcardPinReserve()
    val width = (reserve.width.value * request.density).roundToInt().coerceAtLeast(1)
    val height = (reserve.height.value * request.density).roundToInt().coerceAtLeast(1)
    // Trasparente; la densita' dell'immagine dice a MapLibre quanti pixel fanno un punto (quella della cartolina).
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
      density = (request.density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
    }
    return PinReserve(image, request.camera.center.wrappedLongitude, request.camera.center.latitude)
  }

  /**
   * Il posto del segnaposto come aggiunte dello `Style.Builder` (R10-A): **solo per lo stile per indirizzo**, che MapLibre
   * legge dopo il costruttore. Con lo stile in linea le aggiunte arriverebbero prima della fotografia ([take]).
   */
  private fun Style.Builder.withPinReserve(pin: PinReserve): Style.Builder {
    val point = String.format(Locale.ROOT, "{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]}", pin.longitude, pin.latitude)
    return withImage(PostcardPinReserveId, pin.image)
      .withSource(GeoJsonSource(PostcardPinReserveId, point))
      .withLayer(
        SymbolLayer(PostcardPinReserveId, PostcardPinReserveId).withProperties(
          PropertyFactory.iconImage(PostcardPinReserveId),
          PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
          PropertyFactory.iconAllowOverlap(true),
          PropertyFactory.iconIgnorePlacement(false),
        ),
      )
  }

  companion object {
    /** R10-A: l'immagine, la sorgente e lo strato del posto del segnaposto nella cartolina ([pinReserve]). */
    private const val PostcardPinReserveId = "fluid-postcard-pin"

    /** R6-C4c: dove si ferma una fotografia cancellata da un altro filo ([take]). */
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * R6 C4b: falso quando in questo processo il posto del segnaposto ha svuotato una cartolina ([snapshot]). R6-C4c:
     * interno perché la prova sul dispositivo (`R6c4cPostcardDeviceTest`) lo legge: vero dopo una cartolina vuol dire che
     * la fotografia buona è quella col posto, non il ripiego.
     */
    @Volatile internal var reserveWorks = true

    /** Avvia MapLibre una volta per processo (dal thread principale). Niente chiave: OpenFreeMap non ne chiede. */
    fun ensureStarted(context: Context) {
      if (!MapLibre.hasInstance()) MapLibre.getInstance(context.applicationContext)
      FluidMapNetwork.applyIfConfigured()
    }

    /**
     * Il ritmo piu' alto dello schermo, in fotogrammi al secondo (120 sul Tab S9, 60 su un telefono semplice): il
     * limite di serie di MapLibre in [FluidMapRenderMode.Texture]. Il piu' alto e non quello di adesso, perche' uno
     * schermo adattivo sta a 60 da fermo e sale sotto il dito. 60 se lo schermo non lo dice.
     */
    fun screenMaximumFps(context: Context): Int {
      val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
      val best = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate ?: 60f
      return best.roundToInt().coerceAtLeast(30)
    }
  }
}

/**
 * Chi muove la camera di MapLibre per lo stato, e gli dice dove guarda. Tutto sul thread principale.
 *
 * FW-02 (review R36) · Il conducente vive quanto la vista: un [FluidMapState] nuovo sulla stessa vista cambia solo
 * [state] (la camera la sente lui da subito), gli ascoltatori della mappa si mettono una volta sola, e lo stile gia'
 * caricato resta con i suoi strati raster, che si riallineano invece di perdersi.
 */
private class MapLibreDriver(state: FluidMapState) : FluidMapCameraDriver {
  /** Lo stato che sente la camera: quello della composizione di adesso. */
  var state: FluidMapState = state

  var map: MapLibreMap? = null
    private set
  private var byGesture = false

  /** La mappa a cui sono gia' attaccati gli ascoltatori, e lo stato che l'ha avuta l'ultima volta. */
  private var listening: MapLibreMap? = null
  private var boundState: FluidMapState? = null

  /** Lo stile arrivato prima della mappa: lo mette [bind]. */
  private var pendingStyle: Style.Builder? = null

  /** R37 · FW-15 · Chi ascolta la pressione lunga sulla mappa; null nessuno (MapLibre fa come prima). */
  var onLongClick: ((FluidGeoPoint) -> Unit)? = null

  /** R38 · FW-18 · Chi ascolta il recupero dello stile dopo un fallimento. */
  var onStyleRecovered: (() -> Unit)? = null

  /** R37 · FW-15 + R38 · FW-18 · Le tessere che non arrivano e il loro recupero, una volta per sorgente e per stile. */
  val tileFailures = FluidMapTileFailureGate()

  private var styleHadFailure = false

  /** FW-02 · Lo stile caricato con gli strati raster dell'app, e la deduplica dei fallimenti per tentativo. */
  private val session = FluidMapStyleSession<Style>(
    targetFor = { FluidMapOwnedRasterTarget(MapLibreRasterStyleOps(it)) },
    isLoaded = { it.isFullyLoaded },
    onError = { rasterFailed(it) },
  )

  val rasterLayers: List<FluidMapRasterLayer> get() = session.layers

  /**
   * Mette lo stile: subito, col limite dello zoom dello stile, se la mappa c'e'; se no quando arriva (con lo zoom di
   * [FluidMapState.maxZoom], come prima di R4).
   */
  fun applyStyle(builder: Style.Builder, maxZoom: Double) {
    val m = map
    if (m == null) {
      pendingStyle = builder
      return
    }
    m.setMaxZoomPreference(maxZoom)
    setStyle(m, builder)
  }

  /**
   * FW-02 · Lo stile nuovo: il vecchio se ne va con gli strati raster dell'app (MapLibre lo svuota), e appena il nuovo e'
   * caricato si rimettono tutti, nel suo richiamo.
   */
  private fun setStyle(map: MapLibreMap, builder: Style.Builder) {
    session.styleRequested()
    tileFailures.styleRequested()
    map.setStyle(builder) { style ->
      session.styleLoaded(style)
      if (style.isFullyLoaded && styleHadFailure) {
        styleHadFailure = false
        onStyleRecovered?.invoke()
      }
    }
  }

  /** FW-02 + R38 · FW-18 · La lista degli strati raster dell'app: sullo stile caricato subito, e allinea la porta errori. */
  fun setRasterLayers(layers: List<FluidMapRasterLayer>) {
    session.setLayers(layers)
    tileFailures.syncLayers(layers)
  }

  /** FW-02 · MapLibre dice che lo stile non arriva: vero se e' la prima volta per questo tentativo. */
  fun styleFailed(): Boolean = session.styleFailed().also { fresh -> if (fresh) styleHadFailure = true }

  private fun rasterFailed(e: RuntimeException) {
    Log.w(FluidMapLog, "strati raster: MapLibre lancia, li rimetto da capo; ${FluidLogFailure.describe(e)}")
  }

  fun bind(map: MapLibreMap) {
    this.map = map
    val pending = pendingStyle
    pendingStyle = null
    if (pending != null) {
      setStyle(map, pending)
    } else {
      // Lo stesso stile, gia' caricato (un FluidMapState nuovo sulla stessa vista): gli strati raster si riallineano.
      session.bound(map.style)
    }
    val previous = boundState
    boundState = state
    if (listening === map) {
      // Gli ascoltatori ci sono gia' e leggono [state]: uno stato nuovo porta la mappa alla sua camera.
      if (previous != null && previous !== state) jump(state.camera)
      // R37 · FW-15: prima il collegamento (che porta alla mappa la camera chiesta nel frattempo), poi la camera.
      state.attach(this)
      state.report(map.cameraPosition.toFluid(state.camera), byGesture = false)
      return
    }
    listening = map
    map.addOnCameraMoveStartedListener { reason ->
      byGesture = reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE
      if (byGesture) state.reportGesture(true)
    }
    map.addOnCameraMoveListener { state.report(map.cameraPosition.toFluid(state.camera), byGesture) }
    map.addOnCameraIdleListener {
      state.report(map.cameraPosition.toFluid(state.camera), byGesture)
      if (byGesture) state.reportGesture(false)
      byGesture = false
    }
    map.addOnMapClickListener { latLng ->
      state.reportTap(FluidGeoPoint(latLng.latitude.coerceIn(-90.0, 90.0), latLng.longitude))
      false
    }
    // R37 · FW-15: la pressione lunga di MapLibre (il suo gesto, che non fa anche un tocco). Senza chi ascolta, MapLibre
    // la passa avanti come prima.
    map.addOnMapLongClickListener { latLng ->
      val listener = onLongClick ?: return@addOnMapLongClickListener false
      listener(FluidGeoPoint(latLng.latitude.coerceIn(-90.0, 90.0), latLng.longitude))
      true
    }
    // R37 · FW-15: prima il collegamento (che porta alla mappa la camera chiesta nel frattempo), poi la camera.
    state.attach(this)
    state.report(map.cameraPosition.toFluid(state.camera), byGesture = false)
  }

  /** La mappa se ne va dalla composizione (o cambia lo stato): lo stile caricato resta alla vista, la porta errori riparte pulita al rimontaggio. */
  fun unbind() {
    map = null
    tileFailures.reset()
    styleHadFailure = false
  }

  override fun jump(camera: FluidMapCamera) {
    val m = map ?: return
    m.cancelTransitions()
    m.moveCamera(CameraUpdateFactory.newCameraPosition(camera.toPosition()))
  }

  override suspend fun fly(camera: FluidMapCamera, durationMillis: Int) {
    val m = map ?: return
    suspendCancellableCoroutine { continuation ->
      continuation.invokeOnCancellation { m.cancelTransitions() }
      m.easeCamera(
        CameraUpdateFactory.newCameraPosition(camera.toPosition()), durationMillis, true,
        object : MapLibreMap.CancelableCallback {
          override fun onCancel() { if (continuation.isActive) continuation.resume(Unit) }
          override fun onFinish() { if (continuation.isActive) continuation.resume(Unit) }
        },
      )
    }
  }
}

/** R38 · FW-18 · Traduce [TileOperation] di MapLibre in [FluidMapTileEventKind] (null per `NullOp`). Pura. */
internal fun TileOperation.toFluidTileEventKind(): FluidMapTileEventKind? = when (this) {
  TileOperation.RequestedFromCache -> FluidMapTileEventKind.RequestedFromCache
  TileOperation.RequestedFromNetwork -> FluidMapTileEventKind.RequestedFromNetwork
  TileOperation.LoadFromNetwork -> FluidMapTileEventKind.LoadedFromNetwork
  TileOperation.LoadFromCache -> FluidMapTileEventKind.LoadedFromCache
  TileOperation.StartParse -> FluidMapTileEventKind.ParseStarted
  TileOperation.EndParse -> FluidMapTileEventKind.ParseFinished
  TileOperation.Cancelled -> FluidMapTileEventKind.Cancelled
  TileOperation.Error -> FluidMapTileEventKind.Error
  TileOperation.NullOp -> null
}

/** R38 · FW-18 · Costruisce [FluidMapTileEvent] da un richiamo di `OnTileActionListener` (null per `NullOp`). Pura. */
internal fun fluidMapTileEvent(
  op: TileOperation,
  x: Int,
  y: Int,
  z: Int,
  sourceId: String?,
): FluidMapTileEvent? {
  val kind = op.toFluidTileEventKind() ?: return null
  val source = sourceId.orEmpty()
  return FluidMapTileEvent(
    kind = kind,
    sourceId = source,
    rasterLayerId = fluidMapRasterIdFromSource(source),
    zoom = z,
    x = x,
    y = y,
  )
}

/**
 * R38 · FW-18 · Smistamento unico di `OnTileActionListener` di MapLibre:
 * - consegna ogni evento significativo a [onTileEvent];
 * - su `TileOperation.Error`, mantiene l'handling esistente su [gate] e [onLoadFailed] (con log privo di coordinate);
 * - su `LoadFromNetwork`, `LoadFromCache` o `EndParse`, se la sorgente era fallita emette [FluidMapLoadRecovery] e
 *   riarma [gate].
 */
internal fun handleMapLibreTileAction(
  op: TileOperation,
  x: Int,
  y: Int,
  z: Int,
  sourceId: String?,
  gate: FluidMapTileFailureGate,
  layers: List<FluidMapRasterLayer>,
  onTileEvent: ((FluidMapTileEvent) -> Unit)?,
  onLoadFailed: ((FluidMapLoadFailure) -> Unit)?,
  onLoadRecovered: ((FluidMapLoadRecovery) -> Unit)?,
) {
  val event = fluidMapTileEvent(op, x, y, z, sourceId) ?: return
  onTileEvent?.invoke(event)
  when (op) {
    TileOperation.Error -> {
      if (onLoadFailed == null && onLoadRecovered == null) return
      val failure = gate.failed(event.sourceId, layers) ?: return
      if (onLoadFailed != null) {
        val what = if (failure.kind == FluidMapLoadFailureKind.RasterLayer) "uno strato dell'app" else "la mappa"
        runCatching { Log.w(FluidMapLog, "tessere: $what ne perde una") }
        onLoadFailed(failure)
      }
    }
    TileOperation.LoadFromNetwork, TileOperation.LoadFromCache, TileOperation.EndParse -> {
      val recovery = gate.succeeded(event.sourceId, layers) ?: return
      onLoadRecovered?.invoke(recovery)
    }
    else -> Unit
  }
}

/**
 * R37 · FW-15 · I settaggi della mappa di MapLibre che l'engine vuole: inclinazione, bussola, logo e attribuzione spenti
 * (li disegna [FluidMap]) e la rotazione col dito come dice [FluidMapState.rotateGesturesEnabled]. Messi tutti al
 * collegamento ([bind]); il cambio della rotazione arriva subito alla mappa collegata. Sul thread principale.
 */
internal class MapLibreUiSettingsBinder {
  private var ui: UiSettings? = null

  /** Se il dito ruota la mappa con due dita: al collegamento e, se la mappa c'e', subito. */
  var rotateGesturesEnabled: Boolean = true
    set(value) {
      field = value
      ui?.isRotateGesturesEnabled = value
    }

  fun bind(settings: UiSettings) {
    ui = settings
    settings.isTiltGesturesEnabled = false
    settings.isCompassEnabled = false
    settings.isLogoEnabled = false
    settings.isAttributionEnabled = false
    settings.isRotateGesturesEnabled = rotateGesturesEnabled
  }

  fun unbind() {
    ui = null
  }
}

/**
 * FW-02 · L'opacita' di uno strato raster per MapLibre. A 0 esatto MapLibre non disegna lo strato (`RenderPass::None`) e
 * non ne chiede le tessere: un fotogramma del radar nascosto non si preparerebbe. Allora uno strato a 0 va a
 * [MapLibreHiddenRasterOpacity], che in un colore a 8 bit non si vede, e le sue tessere arrivano. Pura.
 */
internal fun mapLibreRasterOpacity(layer: FluidMapRasterLayer): Float {
  val opacity = layer.appliedOpacity
  return if (opacity <= 0f) MapLibreHiddenRasterOpacity else opacity
}

/** FW-02 · L'opacita' di uno strato raster a 0 per MapLibre: un millesimo, sotto mezzo livello su 255. */
internal const val MapLibreHiddenRasterOpacity: Float = 0.001f

/** FW-02 · Lo schema delle tessere come lo scrive il `TileSet` di MapLibre (TileJSON `scheme`). Pura. */
internal fun mapLibreTileScheme(scheme: FluidMapRasterScheme): String = when (scheme) {
  FluidMapRasterScheme.Xyz -> "xyz"
  FluidMapRasterScheme.Tms -> "tms"
}

/**
 * FW-02 · Le operazioni di uno stile di MapLibre caricato per gli strati raster dell'app: una `RasterSource` col `TileSet`
 * delle tessere (livelli, schema, crediti) e un `RasterLayer` per strato. Chi decide nomi, posti e proprieta' e' il
 * [FluidMapOwnedRasterTarget] sopra di lui. Tutto sul thread principale.
 */
private class MapLibreRasterStyleOps(private val style: Style) : FluidMapRasterStyleOps {
  override fun layers(): List<FluidMapStyleLayerInfo> = style.layers.map { FluidMapStyleLayerInfo(it.id, it is SymbolLayer) }

  override fun addSource(sourceId: String, layer: FluidMapRasterLayer) {
    val tiles = TileSet("2.2.0", *layer.tiles.toTypedArray())
    tiles.setMinZoom(layer.minZoom.toFloat())
    tiles.setMaxZoom(layer.maxZoom.toFloat())
    tiles.scheme = mapLibreTileScheme(layer.scheme)
    layer.attribution?.let { tiles.attribution = it }
    style.addSource(RasterSource(sourceId, tiles, layer.tileSize))
  }

  override fun removeSource(sourceId: String) {
    style.removeSource(sourceId)
  }

  override fun addLayer(layerId: String, sourceId: String, layer: FluidMapRasterLayer, belowId: String?) {
    val raster = RasterLayer(layerId, sourceId)
    paint(raster, layer)
    if (belowId == null) style.addLayer(raster) else style.addLayerBelow(raster, belowId)
  }

  override fun removeLayer(layerId: String) {
    style.removeLayer(layerId)
  }

  override fun paint(layerId: String, layer: FluidMapRasterLayer) {
    val raster = style.getLayerAs<RasterLayer>(layerId) ?: error("Lo strato «$layerId» non c'e'")
    paint(raster, layer)
  }

  /** L'opacita' viaggia per la dissolvenza (la transizione va messa prima del valore) e le tessere nuove entrano con lei. */
  private fun paint(raster: RasterLayer, layer: FluidMapRasterLayer) {
    raster.rasterOpacityTransition = TransitionOptions(layer.fadeDurationMillis, 0L)
    raster.setProperties(
      PropertyFactory.rasterFadeDuration(layer.fadeDurationMillis.toFloat()),
      PropertyFactory.rasterOpacity(mapLibreRasterOpacity(layer)),
    )
  }
}

private fun FluidMapCamera.toPosition(): CameraPosition = CameraPosition.Builder()
  .target(LatLng(center.latitude, center.wrappedLongitude))
  .zoom(zoom)
  .bearing(normalizedBearing)
  .tilt(0.0)
  .build()

private fun CameraPosition.toFluid(fallback: FluidMapCamera): FluidMapCamera {
  val t = target ?: return fallback
  return FluidMapCamera(FluidGeoPoint(t.latitude.coerceIn(-90.0, 90.0), t.longitude), zoom, bearing)
}

private fun androidx.compose.ui.graphics.Color.toArgbInt(): Int {
  val a = (alpha * 255).toInt()
  val r = (red * 255).toInt()
  val g = (green * 255).toInt()
  val b = (blue * 255).toInt()
  return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/**
 * Il ciclo di vita della `MapView` segue quello della pagina (MapLibre lo vuole): creata, avviata, ripresa e al
 * contrario; con l'app nascosta o la memoria che manca, la libera. Come MyCloud Gallery 2 (`MapViewLifecycle`).
 */
@Composable
@NonRestartableComposable
private fun MapViewLifecycle(view: MapView) {
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val context = LocalContext.current
  DisposableEffect(lifecycle, view) {
    var created = false
    var started = false
    var resumed = false
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_CREATE -> if (!created) { view.onCreate(null); created = true }
        Lifecycle.Event.ON_START -> if (created && !started) { view.onStart(); started = true }
        Lifecycle.Event.ON_RESUME -> if (started && !resumed) { view.onResume(); resumed = true }
        Lifecycle.Event.ON_PAUSE -> if (resumed) { view.onPause(); resumed = false }
        Lifecycle.Event.ON_STOP -> if (started) { view.onStop(); started = false }
        Lifecycle.Event.ON_DESTROY -> if (created) { view.onDestroy(); created = false }
        else -> Unit
      }
    }
    lifecycle.addObserver(observer)
    onDispose {
      lifecycle.removeObserver(observer)
      if (resumed) view.onPause()
      if (started) view.onStop()
      if (created) view.onDestroy()
    }
  }
  DisposableEffect(context, view) {
    val callbacks = object : ComponentCallbacks2 {
      override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) view.onLowMemory()
      }

      override fun onConfigurationChanged(newConfig: Configuration) = Unit

      @Suppress("OVERRIDE_DEPRECATION")
      override fun onLowMemory() = view.onLowMemory()
    }
    context.registerComponentCallbacks(callbacks)
    onDispose { context.unregisterComponentCallbacks(callbacks) }
  }
}
