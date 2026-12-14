/*
 * engine-map (4.0, F8.26): lo stato della mappa (la camera, la posizione, lo stile, i comandi). Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.pow

/**
 * La posizione di chi usa la mappa, come la da' l'app: il punto, l'incertezza in metri, la direzione (se si sa) e
 * l'istante in cui e' stata presa ([timeMillis], millisecondi dal 1970 come `Location.getTime`; null se l'app non lo sa).
 * Con l'istante l'app si accorge di una posizione vecchia (R3: l'ultima posizione conosciuta puo' essere di ieri).
 */
@Immutable
data class FluidMapUserLocation(
  val point: FluidGeoPoint,
  val accuracyMeters: Float? = null,
  val headingDegrees: Float? = null,
  val timeMillis: Long? = null,
)

/**
 * I numeri del movimento della mappa. Apple non pubblica quelli di Mappe: sono **a occhio** (26/11/2026), guardando
 * Mappe di iOS 26 sul tasto della posizione e sul tocco di un grappolo, e vicini a quelli che usa MyCloud Gallery 2 con
 * MapLibre (450 ms).
 */
object FluidMapMotion {
  /** Il volo della camera verso un punto (la posizione, un luogo scelto, un grappolo). A occhio, 26/11/2026. */
  const val FlyMillis: Int = 450

  /** Il ritorno al nord dalla bussola. A occhio, 26/11/2026. */
  const val NorthMillis: Int = 350

  /** Il doppio tocco che avvicina di un passo. A occhio, 26/11/2026. */
  const val DoubleTapMillis: Int = 300

  /** I segnaposto che escono da un grappolo che si divide (e ci rientrano). A occhio, 26/11/2026. */
  const val ClusterMillis: Int = 280

  /** Lo zoom a cui porta il tasto della posizione, se la mappa e' piu' lontana: la scala di un quartiere. */
  const val UserZoom: Double = 15.0
}

/** Se la mappa segue la posizione: [Off] (di serie, e appena il dito la sposta) o [Follow] (il tasto acceso). */
enum class FluidMapTracking { Off, Follow }

/**
 * Lo stato di una [FluidMap]: dove guarda ([camera]), la posizione ([userLocation], data dall'app), se la segue
 * ([tracking]), lo stile scelto ([styleId]) e i comandi della camera ([animateTo], [moveTo], [zoomBy], [resetNorth],
 * [show], [centerOnUser]).
 *
 * **La camera cambia a ogni fotogramma** mentre il dito muove la mappa: si legge nel disegno e nella misura (le
 * posizioni dei segnaposto, la bussola), mai nella composizione, che altrimenti si rifarebbe a ogni fotogramma. Le
 * decisioni che servono alla composizione (il livello dei grappoli, la bussola che compare) passano da un
 * `derivedStateOf` che cambia di rado.
 *
 * Si scrive dal thread principale (la regola degli stati di Compose): il motore dice la camera dai suoi richiami, che lì
 * arrivano.
 */
@Stable
class FluidMapState(camera: FluidMapCamera, styleId: String? = null) {
  /** Dove guarda la mappa, adesso. */
  var camera: FluidMapCamera by mutableStateOf(camera)
    private set

  /** La posizione di chi guarda, se l'app la conosce (e ha il permesso). Null: il tasto della posizione la chiede. */
  var userLocation: FluidMapUserLocation? by mutableStateOf(null)
  internal var lastSystemLocation: FluidMapUserLocation? by mutableStateOf(null)
  internal var centerOnNextLocation: Boolean by mutableStateOf(false)

  /** Se la mappa segue la posizione. Il dito che la sposta la spegne, come in Mappe. */
  var tracking: FluidMapTracking by mutableStateOf(FluidMapTracking.Off)

  /** L'id dello stile scelto nel pannello dei livelli; null il primo. */
  var styleId: String? by mutableStateOf(styleId)

  /** Vero mentre il dito muove la mappa (anche nel lancio che parte dal dito). */
  var isGestureActive: Boolean by mutableStateOf(false)
    private set

  /**
   * R37 · FW-15 · Se il dito ruota la mappa con due dita. Di serie vero, come prima. Falso: due dita avvicinano e
   * allontanano ma non girano (i settaggi di MapLibre, `isRotateGesturesEnabled`; il disegno dell'engine fa lo stesso); i
   * comandi la girano ancora ([animateTo] con una direzione, [resetNorth]). Spegnerla non riporta il nord: la direzione che
   * la mappa ha resta. Il motore lo legge al collegamento e a ogni cambio. Si salva con lo stato.
   */
  var rotateGesturesEnabled: Boolean by mutableStateOf(true)

  /**
   * R37 · FW-15 · Vero quando un motore ha collegato chi muove la camera della mappa vera ([attach]): con MapLibre dopo
   * `getMapAsync`, un attimo dopo la prima composizione. Un comando dato prima ([moveTo], [animateTo]) arriva lo stesso
   * alla mappa al collegamento; questo serve a chi vuole sapere quando la mappa vera c'e'. Il disegno dell'engine non
   * collega niente: resta falso.
   */
  var isAttached: Boolean by mutableStateOf(false)
    private set

  /** Lo zoom piu' lontano e il piu' vicino che il dito e i comandi raggiungono. */
  var minZoom: Double = 1.0
  var maxZoom: Double = 19.0

  private val topObscuredState = mutableStateOf(0.dp)

  /**
   * R38 · FW-15 · Quanto della parte alta della mappa coprono barre, pillole o legende sopra: i comandi
   * ([show], [centerOnUser], la scelta di un segnaposto) centrano i punti nella fascia visibile fra [topObscured] e
   * [bottomObscured], in modo simmetrico rispetto a [bottomObscured]. Valori non finiti (`Dp.Unspecified`,
   * `Dp.Infinity`) o negativi sono sanitizzati a `0.dp`.
   */
  var topObscured: Dp
    get() = topObscuredState.value
    set(value) {
      topObscuredState.value = sanitizedObscured(value)
    }

  private val bottomObscuredState = mutableStateOf(0.dp)

  /**
   * Quanto del fondo della mappa copre il foglio sopra (il suo detent di riposo): l'attribuzione sta sopra, e i comandi
   * centrano i punti nella parte che si vede. Lo scrive [FluidMapSheet]; un'app con un suo pannello lo scrive lei.
   * Valori non finiti (`Dp.Unspecified`, `Dp.Infinity`) o negativi sono sanitizzati a `0.dp`.
   */
  var bottomObscured: Dp
    get() = bottomObscuredState.value
    set(value) {
      bottomObscuredState.value = sanitizedObscured(value)
    }

  /**
   * R6-C3 · Vero se lo stato viene dalla ricreazione dell'attività ([Saver]): il foglio sopra è già al suo posto, e la
   * mappa mette crediti e comandi sopra di lui dal primo fotogramma, senza la molla che li portava su da zero.
   */
  internal var restoredFromSave: Boolean = false

  /**
   * R38 · FW-15 · La misura della superficie in pixel e la densita' dello schermo, pubbliche in lettura e scritte dalla
   * mappa o da [FluidMapEngine.Surface] anche quando e' usata da sola (senza [FluidMap]).
   */
  var sizePx: IntSize by mutableStateOf(IntSize.Zero)
    internal set
  var density: Float by mutableFloatStateOf(1f)
    internal set

  /**
   * R38 · FW-15 · Contatore osservabile dei fotogrammi ridisegnati dalla mappa (sale a ogni fotogramma finito di
   * MapLibre e a ogni ridisegno di [FluidSketchMapEngine]). Chi usa [FluidMapEngine.Surface] da sola lo osserva
   * (es. `snapshotFlow { state.renderCount }.collect { backdrop.notifyChanged() }`) per far reagire il vetro adattivo
   * sopra la superficie anche quando arrivano nuove tessere a camera ferma.
   */
  var renderCount: Long by mutableLongStateOf(0L)
    private set

  /** Contatore grezzo senza lettura di snapshot, cosi' [reportRendered] chiamato nel disegno non crea cicli di ridisegno. */
  private var renderedFrames: Long = 0L

  /** Col movimento ridotto i voli diventano salti. Lo scrive la mappa o la [FluidMapEngine.Surface] dalla politica del movimento. */
  internal var reducedMotion: Boolean = false

  private var driver: FluidMapCameraDriver? = null
  private var tween: Animatable<Float, *>? = null

  /**
   * R37 · FW-15 · L'ultimo bersaglio chiesto senza un conducente ([moveTo], [animateTo] prima del collegamento): [attach]
   * lo porta alla mappa vera. Null se non c'e' niente da portare.
   */
  private var pendingTarget: FluidMapCamera? = null

  /**
   * R37 · FW-15 · Il numero dell'ultima richiesta della camera (un comando, il dito): il volo dello stato scrive solo
   * finche' e' il suo, cosi' il comando nuovo o il dito lo fermano anche quando guida la mappa vera.
   */
  private var request = 0

  /** R37 · FW-15 · Il bersaglio del volo dello stato in corsa ([fly]), null fuori dal volo. */
  private var flightTarget: FluidMapCamera? = null
  private var flightRequest = -1

  /**
   * Il motore collega chi muove la camera (quando la superficie e' pronta). Il motore lo chiama **prima** di dire allo
   * stato la camera della mappa ([report]).
   *
   * R37 · FW-15 · Una camera chiesta prima ([moveTo], [animateTo] fra il montaggio e il collegamento) va alla mappa qui:
   * il bersaglio di colpo se il volo e' finito (o era un salto), il punto dove il volo e' arrivato se e' ancora in corsa,
   * e da li' il volo continua guidando la mappa ([FluidMapCameraDriver.jump] a ogni fotogramma). Cosi' la camera dello
   * stato e quella che si vede coincidono sempre. Senza richieste la mappa non si muove.
   */
  fun attach(driver: FluidMapCameraDriver) {
    this.driver = driver
    isAttached = true
    val target = pendingTarget ?: return
    pendingTarget = null
    driver.jump(if (tween != null) camera else target)
  }

  /** Il motore stacca [driver] (quando la superficie se ne va). */
  fun detach(driver: FluidMapCameraDriver) {
    if (this.driver === driver) {
      this.driver = null
      isAttached = false
      // Un volo che guidava la mappa continua nello stato: la mappa che si ricollega lo riprende ([attach]). Un volo gia'
      // fermato da un'altra richiesta o dal dito no.
      if (flightRequest == request) flightTarget?.let { pendingTarget = it }
    }
  }

  /**
   * Il motore dice dove guarda la mappa. [byGesture] vero se l'ha mossa il dito: allora la mappa smette di seguire la
   * posizione.
   */
  fun report(camera: FluidMapCamera, byGesture: Boolean) {
    this.camera = camera
    if (byGesture) fingerTookOver()
    if (byGesture && tracking == FluidMapTracking.Follow) tracking = FluidMapTracking.Off
  }

  /** Il motore dice quando il dito comincia e finisce di muovere la mappa. */
  fun reportGesture(active: Boolean) {
    isGestureActive = active
    if (active) fingerTookOver()
    if (active && tracking == FluidMapTracking.Follow) tracking = FluidMapTracking.Off
  }

  /** R37 · FW-15 · Il dito vince sulle richieste: niente bersaglio da portare alla mappa, e il volo dello stato si ferma. */
  private fun fingerTookOver() {
    pendingTarget = null
    request++
  }

  /** Chi ascolta la mappa vera che ridisegna (la mappa, perche' il vetro adattivo rilegga lo sfondo). */
  internal var onRendered: (() -> Unit)? = null

  /**
   * R38 · FW-15 · Il motore aggiorna la misura e la densita' della superficie ([sizePx], [density]), cosi' [projector]
   * e i gesti funzionano anche quando [FluidMapEngine.Surface] e' usata da sola.
   */
  fun reportViewport(sizePx: IntSize, density: Float) {
    if (density.isFinite() && density > 0f) this.density = density
    this.sizePx = sizePx
  }

  /**
   * R38 · FW-15 · Il motore segnala un fotogramma disegnato: incrementa [renderCount] (senza leggere stato Compose nel
   * disegno) e avvisa eventuali ascoltatori del vetro adattivo.
   */
  fun reportRendered() {
    val next = ++renderedFrames
    renderCount = next
    onRendered?.invoke()
  }

  /** Chi ascolta il tocco sulla mappa (la mappa, per togliere la scelta). */
  internal var onTap: ((FluidGeoPoint) -> Unit)? = null

  /** Il motore dice che il dito ha toccato la mappa in [point], senza muoverla. */
  fun reportTap(point: FluidGeoPoint) {
    onTap?.invoke(point)
  }

  /** La proiezione della camera di adesso sulla superficie; null prima della prima misura. */
  fun projector(): FluidMapProjector? {
    val size = sizePx
    if (size.width <= 0 || size.height <= 0) return null
    return FluidMapProjector(camera, size.width.toFloat(), size.height.toFloat(), density)
  }

  /** Porta la camera a [target] subito. */
  fun moveTo(target: FluidMapCamera) {
    val clamped = clamp(target)
    request++
    val d = driver
    if (d != null) {
      d.jump(clamped)
    } else {
      camera = clamped
      pendingTarget = clamped
    }
  }

  /**
   * Porta la camera a [target] con un volo di [durationMillis] (col movimento ridotto, un salto). Si ferma se il dito
   * riprende la mappa.
   *
   * R37 · revisione · Senza mappa collegata il volo parte lo stesso nello stato, e il bersaglio resta in sospeso per la
   * mappa che si collega ([attach]). Se il volo viene **annullato** (l'`animateTo` lancia `CancellationException`), il
   * bersaglio in sospeso si toglie: la mappa che si collega dopo va dove il volo si era fermato, non all'arrivo.
   */
  suspend fun animateTo(target: FluidMapCamera, durationMillis: Int = FluidMapMotion.FlyMillis) {
    val clamped = clamp(target)
    val d = driver
    if (reducedMotion || durationMillis <= 0) {
      moveTo(clamped)
      return
    }
    if (d != null) {
      request++
      d.fly(clamped, durationMillis)
      return
    }
    pendingTarget = clamped
    try {
      fly(clamped, durationMillis)
    } catch (e: CancellationException) {
      // R37 · revisione · Un volo annullato (l'app lascia la pagina, un altro lavoro lo ferma) non vuole piu' arrivare al
      // suo bersaglio: senza questo, al collegamento la mappa saltava all'arrivo intero di un volo che nessuno finiva.
      // Il bersaglio in sospeso si toglie solo se e' ancora il suo (`===`: `clamp` fa un oggetto nuovo a ogni chiamata);
      // se un altro volo o un `moveTo` ha gia' messo il suo, resta quello. La mappa, al collegamento, va dove il volo
      // si era fermato (la camera dello stato), cosi' lo stato e la mappa coincidono come per ogni altro caso.
      if (pendingTarget === clamped) pendingTarget = camera
      throw e
    }
  }

  /** Avvicina (o allontana, con [steps] negativo) di [steps] passi attorno al centro. */
  suspend fun zoomBy(steps: Double) {
    animateTo(camera.copy(zoom = camera.zoom + steps), FluidMapMotion.DoubleTapMillis)
  }

  /** Riporta il nord in alto (il tocco sulla bussola). */
  suspend fun resetNorth() {
    val target = camera.copy(bearing = nearestNorth(camera.bearing))
    animateTo(target, FluidMapMotion.NorthMillis)
  }

  /** Mostra tutti i [points] (con [paddingDp] attorno, nella fascia fra [topObscured] e [bottomObscured]), nord in alto. Niente se l'elenco e' vuoto. */
  suspend fun show(points: Collection<FluidGeoPoint>, paddingDp: Double = 56.0, maxZoom: Double = 16.0) {
    val bounds = FluidGeoBounds.of(points) ?: return
    val size = sizePx
    if (size.width <= 0 || size.height <= 0) return
    val safeDensity = density.toDouble().let { if (it.isFinite() && it > 0.0) it else 1.0 }
    val w = size.width / safeDensity
    val top = sanitizedObscuredDp(topObscured)
    val bottom = sanitizedObscuredDp(bottomObscured)
    val visibleH = (size.height / safeDensity - top - bottom).coerceAtLeast(1.0)
    val fit = FluidMapProjection.fit(bounds, w, visibleH, paddingDp, maxZoom)
    animateTo(shiftedForSheet(fit))
  }

  /**
   * Porta la mappa sulla posizione e la fa seguire ([FluidMapTracking.Follow]); vero se la posizione c'e'. Se la mappa e'
   * piu' lontana di [FluidMapMotion.UserZoom] si avvicina fin li', se e' piu' vicina resta allo zoom che ha.
   */
  suspend fun centerOnUser(): Boolean {
    val here = userLocation ?: return false
    tracking = FluidMapTracking.Follow
    val zoom = max(camera.zoom, FluidMapMotion.UserZoom)
    animateTo(shiftedForSheet(camera.copy(center = here.point, zoom = zoom)))
    return true
  }

  /**
   * R38 · FW-15 · La camera che mette il centro di [target] al centro della fascia visibile fra [topObscured] e
   * [bottomObscured]: lo spostamento verticale sullo schermo e' `(topObscured - bottomObscured) / 2` (compatibile al
   * pixel con il solo [bottomObscured] quando [topObscured] e' 0). Se i margini coprono l'intera altezza della
   * superficie (`top + bottom >= heightDp`), lascia il centro di [target] al centro dello schermo invece di spingerlo
   * fuori dal riquadro.
   */
  internal fun shiftedForSheet(target: FluidMapCamera): FluidMapCamera {
    val size = sizePx
    if (size.width <= 0 || size.height <= 0) return target
    val top = sanitizedObscuredDp(topObscured)
    val bottom = sanitizedObscuredDp(bottomObscured)
    if (top <= 0.0 && bottom <= 0.0) return target
    val safeDensity = density.toDouble().let { if (it.isFinite() && it > 0.0) it else 1.0 }
    val heightDp = size.height / safeDensity
    if (top + bottom >= heightDp) return target
    val netShiftDp = (top - bottom) / 2.0
    if (netShiftDp == 0.0) return target
    val projector = FluidMapProjector(target, size.width.toFloat(), size.height.toFloat(), safeDensity.toFloat())
    val deltaYPx = (netShiftDp * safeDensity).toFloat()
    return projector.panned(androidx.compose.ui.geometry.Offset(0f, deltaYPx))
  }

  private fun clamp(target: FluidMapCamera): FluidMapCamera {
    val zoom = target.zoom.coerceIn(minZoom, maxZoom)
    val lat = target.center.latitude.coerceIn(-FluidMapProjection.MaxLatitude, FluidMapProjection.MaxLatitude)
    return FluidMapCamera(FluidGeoPoint(lat, target.center.wrappedLongitude), zoom, target.bearing)
  }

  /**
   * Il volo dello stato stesso, per un motore che non vola da se' (il disegno): il centro va per la strada piu' breve sul
   * mondo, lo zoom in scala logaritmica (lo stesso tempo per ogni raddoppio), la direzione per l'angolo piu' breve.
   *
   * R37 · FW-15 · Parte anche quando la mappa vera non e' ancora collegata: se si collega a meta' strada, da li' il volo
   * guida la mappa ([FluidMapCameraDriver.jump] a ogni fotogramma, e la mappa dice la camera allo stato). Un'altra
   * richiesta o il dito lo fermano.
   */
  private suspend fun fly(target: FluidMapCamera, durationMillis: Int) {
    val mine = ++request
    val from = camera
    val fx = FluidMapProjection.x(from.center.longitude)
    val fy = FluidMapProjection.y(from.center.latitude)
    var tx = FluidMapProjection.x(target.center.longitude)
    val ty = FluidMapProjection.y(target.center.latitude)
    if (tx - fx > 0.5) tx -= 1.0 else if (tx - fx < -0.5) tx += 1.0
    var turn = (target.bearing - from.bearing) % 360.0
    if (turn > 180) turn -= 360 else if (turn < -180) turn += 360
    tween?.stop()
    val progress = Animatable(0f)
    tween = progress
    flightTarget = target
    flightRequest = mine
    try {
      progress.animateTo(1f, tween(durationMillis, easing = FastOutSlowInEasing)) {
        if (request != mine) return@animateTo
        val t = value.toDouble()
        // Lo zoom e' lineare, quindi la scala e' esponenziale: il centro segue la scala, cosi' il punto d'arrivo non
        // scivola via mentre ci si avvicina.
        val zoom = from.zoom + (target.zoom - from.zoom) * t
        val k = scaleProgress(from.zoom, target.zoom, t)
        val x = fx + (tx - fx) * k
        val y = fy + (ty - fy) * k
        val next = FluidMapCamera(
          FluidGeoPoint(FluidMapProjection.latitude(y), FluidMapProjection.longitude(x)), zoom, from.bearing + turn * t,
        )
        val d = driver
        if (d != null) d.jump(next) else camera = next
      }
    } finally {
      if (tween === progress) {
        tween = null
        flightTarget = null
      }
    }
  }

  /** Ferma il volo dello stato (il dito riprende la mappa). */
  internal suspend fun stopFlight() {
    tween?.stop()
  }

  companion object {
    /**
     * Salva camera e stile (la posizione no: la ridice l'app). R37 · FW-15: anche [rotateGesturesEnabled], in coda; un
     * salvataggio di prima torna con la rotazione accesa.
     */
    val Saver: Saver<FluidMapState, Any> = Saver(
      save = { s ->
        listOf(
          s.camera.center.latitude, s.camera.center.longitude, s.camera.zoom, s.camera.bearing, s.styleId ?: "",
          s.rotateGesturesEnabled,
        )
      },
      restore = { v ->
        @Suppress("UNCHECKED_CAST") val l = v as List<Any>
        FluidMapState(
          FluidMapCamera(FluidGeoPoint(l[0] as Double, l[1] as Double), l[2] as Double, l[3] as Double),
          (l[4] as String).ifEmpty { null },
        ).also {
          it.restoredFromSave = true
          it.rotateGesturesEnabled = l.getOrNull(5) as? Boolean ?: true
        }
      },
    )
  }
}

/** Lo stato di una mappa, ricordato anche dopo la ricreazione dell'attivita'. */
@Composable
fun rememberFluidMapState(initial: FluidMapCamera, styleId: String? = null): FluidMapState =
  rememberSaveable(saver = FluidMapState.Saver) { FluidMapState(initial, styleId) }

/** La direzione «nord» piu' vicina a [bearing] (0, 360, -360…): la bussola gira per la strada breve. */
internal fun nearestNorth(bearing: Double): Double = Math.round(bearing / 360.0) * 360.0

/** R38 · FW-15 · Sanitizza un margine [Dp] (`Dp.Unspecified`/`NaN`, `Dp.Infinity`, negativi -> `0.dp`). */
internal fun sanitizedObscured(value: Dp): Dp =
  if (value.value.isFinite() && value.value > 0f) value else 0.dp

internal fun sanitizedObscuredDp(value: Dp): Double =
  value.value.toDouble().let { if (it.isFinite() && it > 0.0) it else 0.0 }

internal fun sanitizedObscuredDpFloat(value: Dp): Float =
  value.value.let { if (it.isFinite() && it > 0f) it else 0f }

/**
 * Quanto del tragitto del centro e' fatto al tempo [t], se lo zoom va da [from] a [to] in modo lineare: la frazione della
 * scala fatta, cosi' che il punto d'arrivo resti fermo sullo schermo mentre ci si avvicina (il volo «di van Wijk», nella
 * forma breve).
 */
internal fun scaleProgress(from: Double, to: Double, t: Double): Double {
  val dz = to - from
  if (kotlin.math.abs(dz) < 1e-6) return t
  // La scala al tempo t, rispetto a quella di partenza: 2^(dz·t). Il centro avanza come (1 - 2^(-dz·t)) / (1 - 2^(-dz)).
  val num = 1.0 - 2.0.pow(-dz * t)
  val den = 1.0 - 2.0.pow(-dz)
  return if (kotlin.math.abs(den) < 1e-9) t else num / den
}
