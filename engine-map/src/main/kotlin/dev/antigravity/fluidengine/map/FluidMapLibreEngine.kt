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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import org.maplibre.android.snapshotter.MapSnapshotter
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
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
    val context = LocalContext.current
    var ready by remember { mutableStateOf(MapLibre.hasInstance()) }
    LaunchedEffect(Unit) {
      if (!ready) {
        // Un fotogramma prima: la pagina compare col fondo dello stile, poi parte il motore.
        withFrameNanos { }
        ensureStarted(appContext)
        ready = true
      }
    }
    val placeholder = if (dark) style.darkSwatch else style.swatch
    // La lingua delle scritte: quella del telefono (o dell'app, se ne sceglie una), letta qui per seguirne il cambio.
    val language = FluidMapStyleLoader.language(LocalConfiguration.current.locales[0])
    if (!ready) {
      Box(modifier.fillMaxSize().background(placeholder))
      return
    }
    val view = remember(context) {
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
    DisposableEffect(view, state) {
      val frames = MapView.OnDidFinishRenderingFrameListener { _, _, renderSeconds ->
        if (Build.VERSION.SDK_INT >= 29) Trace.setCounter("FluidMap.drawUs", (renderSeconds * 1_000_000).toLong())
        state.onRendered?.invoke()
      }
      view.addOnDidFinishRenderingFrameListener(frames)
      view.getMapAsync { map ->
        map.uiSettings.apply {
          isTiltGesturesEnabled = false
          isCompassEnabled = false
          isLogoEnabled = false
          isAttributionEnabled = false
        }
        map.setMinZoomPreference(state.minZoom)
        map.setMaxZoomPreference(state.maxZoom)
        driver.bind(map)
        state.attach(driver)
      }
      onDispose {
        view.removeOnDidFinishRenderingFrameListener(frames)
        state.detach(driver)
        driver.unbind()
      }
    }
    // Lo stile arriva scaricato e riscritto nella lingua delle scritte (R4); se la mappa non e' ancora pronta, lo mette
    // lei appena lo e'.
    LaunchedEffect(driver, style.id, dark, language) {
      val builder = styleBuilder(style.uriFor(dark), language)
      driver.applyStyle(builder, minOf(state.maxZoom, style.maxZoom))
    }
    AndroidView(factory = { view }, modifier = modifier.fillMaxSize())
  }

  override suspend fun snapshot(request: FluidMapSnapshotRequest): ImageBitmap? = withContext(Dispatchers.Main.immediate) {
    ensureStarted(appContext)
    // R6 C4b (Tab S9, R11): le cartoline di Firenze restavano col solo fondo dello stile, mentre la mappa viva caricava le
    // strade; la R8 le faceva, e in mezzo c'e' il posto del segnaposto di R10-A ([reservePostcardPin]). Se con lui la
    // fotografia fallisce o esce senza tessere, si rifa' subito senza, e per il resto del processo non si mette piu': meglio
    // un nome sotto il segnaposto che una cartolina vuota. Il registro dice cosa e' successo (`adb logcat -s FluidMap`).
    val background = if (request.dark) request.style.darkSwatch else request.style.swatch
    val reserved = if (reserveWorks) take(request, reserve = true) else null
    if (reserved != null && !fluidPostcardLooksEmpty(reserved, background)) return@withContext reserved
    val plain = take(request, reserve = false)
    if (reserveWorks && plain != null && !fluidPostcardLooksEmpty(plain, background)) {
      reserveWorks = false
      Log.w(FluidMapLog, "cartolina: col posto del segnaposto ${if (reserved == null) "nessuna fotografia" else "solo il fondo"}, " +
        "senza la mappa c'e': il posto del segnaposto resta spento in questo processo")
    }
    plain ?: reserved
  }

  /** Una fotografia di [request], col posto del segnaposto ([reserve]) o senza. Null se MapLibre dice di no (registrato). */
  private suspend fun take(request: FluidMapSnapshotRequest, reserve: Boolean): ImageBitmap? {
    // La lingua della chiave della cache (FluidMapSnapshots): la cartolina e' scritta in quella.
    val builder = styleBuilder(request.style.uriFor(request.dark), FluidMapStyleLoader.labelLanguage())
    if (reserve) reservePostcardPin(builder, request)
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
      val snapshotter = MapSnapshotter(appContext, options)
      continuation.invokeOnCancellation { snapshotter.cancel() }
      snapshotter.start(
        { snapshot -> if (continuation.isActive) continuation.resume(snapshot.bitmap.asImageBitmap()) },
        { error ->
          Log.w(FluidMapLog, "cartolina${if (reserve) " (col posto del segnaposto)" else ""}: MapSnapshotter dice «$error»")
          if (continuation.isActive) continuation.resume(null)
        },
      )
    }
  }

  /**
   * R10-A · Il posto del segnaposto nella cartolina, dentro la mappa ferma. La cartolina disegna il suo segnaposto sopra
   * l'immagine, al centro ([FluidMapPostcard]); le scritte della mappa non lo sapevano, e il nome che MapLibre metteva sul
   * punto ci finiva sotto: sulla cartolina di Piazza della Signoria si leggeva «Fir◉e» (turno A sul Tab S9, 29/11). Qui
   * la mappa ferma riceve sul punto un simbolo **trasparente** grande quanto il segnaposto, appoggiato sulla punta
   * ([postcardPinReserve]), nello strato piu' in alto: MapLibre lo piazza per primo, e ogni scritta che lo toccherebbe la
   * sposta o la toglie, come le scritte sotto un segnaposto vero di Mappe. Il simbolo non si vede: la cartolina e' uguale
   * a prima, salvo i nomi che non finiscono piu' sotto il segnaposto.
   */
  private fun reservePostcardPin(builder: Style.Builder, request: FluidMapSnapshotRequest) {
    val reserve = postcardPinReserve()
    val width = (reserve.width.value * request.density).roundToInt().coerceAtLeast(1)
    val height = (reserve.height.value * request.density).roundToInt().coerceAtLeast(1)
    // Trasparente; la densita' dell'immagine dice a MapLibre quanti pixel fanno un punto (quella della cartolina).
    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
      density = (request.density * DisplayMetrics.DENSITY_DEFAULT).roundToInt()
    }
    val point = String.format(
      Locale.ROOT, "{\"type\":\"Point\",\"coordinates\":[%.6f,%.6f]}",
      request.camera.center.wrappedLongitude, request.camera.center.latitude,
    )
    builder
      .withImage(PostcardPinReserveId, image)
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
    /** R10-A: l'immagine, la sorgente e lo strato del posto del segnaposto nella cartolina ([reservePostcardPin]). */
    private const val PostcardPinReserveId = "fluid-postcard-pin"

    /** R6 C4b: falso quando in questo processo il posto del segnaposto ha svuotato una cartolina ([snapshot]). */
    @Volatile private var reserveWorks = true

    /** Avvia MapLibre una volta per processo (dal thread principale). Niente chiave: OpenFreeMap non ne chiede. */
    fun ensureStarted(context: Context) {
      if (!MapLibre.hasInstance()) MapLibre.getInstance(context.applicationContext)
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

/** Chi muove la camera di MapLibre per lo stato, e gli dice dove guarda. Tutto sul thread principale. */
private class MapLibreDriver(private val state: FluidMapState) : FluidMapCameraDriver {
  var map: MapLibreMap? = null
    private set
  private var byGesture = false

  /** Lo stile arrivato prima della mappa: lo mette [bind]. */
  private var pendingStyle: Style.Builder? = null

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
    m.setStyle(builder)
  }

  fun bind(map: MapLibreMap) {
    this.map = map
    pendingStyle?.let { map.setStyle(it) }
    pendingStyle = null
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
    state.report(map.cameraPosition.toFluid(state.camera), byGesture = false)
  }

  fun unbind() {
    map = null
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
