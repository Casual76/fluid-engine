package dev.antigravity.fluidengine.ui.fluid

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import dev.antigravity.fluidengine.ui.glass.quality.android.FluidGlassResources
import dev.antigravity.fluidengine.ui.glass.quality.android.glassWindowFor
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin
import kotlinx.coroutines.delay

// F8.11 · `sfondi-vivi`, rivista da Alessio: «più che per pagine da vedere tutti i giorni, ci può stare per gli onboarding,
// o pagine più giocose». Tre sfondi lentissimi e sobri, coi colori del tema, da mettere dietro il benvenuto, la pagina vuota
// dell'assistente, un traguardo. Si fermano da soli con «Riduci movimento», col risparmio energetico o la batteria scarica,
// e quando la pagina non si vede. Riferimento: gli sfondi animati della schermata di blocco di iOS (Astronomia, Meteo).

/**
 * Uno sfondo vivo: [Aurora] (aloni di colore che vagano piano in alto), [Waves] (onde morbide in basso) o [Stars] (puntini che
 * respirano). Una classe con le sue costanti e non un enum, così uno sfondo nuovo si aggiunge senza rompere chi li usa.
 */
@Immutable
class FluidLiveBackground private constructor(internal val kind: Int, private val label: String) {
  override fun toString(): String = label

  companion object {
    /** L'aurora: tre aloni larghi coi colori del tema che vagano piano nella metà alta, e sotto la pagina pulita. */
    val Aurora: FluidLiveBackground = FluidLiveBackground(0, "Aurora")

    /** Le onde: tre onde morbide nella metà bassa, che scorrono di lato in decine di secondi. */
    val Waves: FluidLiveBackground = FluidLiveBackground(1, "Waves")

    /** Le stelle: puntini radi che respirano, ognuno col suo ritmo; sul tema chiaro diventano granelli di colore. */
    val Stars: FluidLiveBackground = FluidLiveBackground(2, "Stars")
  }
}

/** I numeri degli sfondi vivi. */
object FluidLiveBackgroundDefaults {
  /**
   * Il ritmo dello sfondo: **30 Hz**. Lo sfondo è lentissimo (le onde più svelte fanno un giro in una quarantina di
   * secondi), e a 30 Hz il passo di un fotogramma è sotto il pixel. Nei fondali con `live` di [FluidScreen] e
   * [FluidAmbientSurface], il vetro ha un ritmo proprio: a pagina ferma legge lo sfondo un passo su tre a 60 e
   * 120 Hz di schermo (F7.38). Con [FluidLiveBackgroundCanvas] usato come sorgente del vetro, lo legge a ogni passo.
   */
  const val FrameRateHz: Int = 30

  /**
   * L'istante disegnato quando lo sfondo è fermo (movimento ridotto, risparmio energetico, batteria scarica): **12 s**,
   * una posa in cui gli aloni e le onde sono ben distribuiti. Fermo vuol dire un fotogramma solo, leggibile.
   */
  const val RestSeconds: Float = 12f

  /**
   * Ogni quanto il tempo ricomincia: **200π s** (10 min e 28 s). Tiene i seni precisi in `float`, e il ritorno a zero non
   * si vede: tutte le frequenze del disegno sono multipli di 0,01 rad/s, quindi in 200π secondi ogni onda fa un numero
   * intero di giri (R2: con 30 minuti gli aloni saltavano fino a un decimo della pagina). Una frequenza nuova sta in
   * `FluidLiveRates` e deve restare un multiplo di 0,01 rad/s (`F8p11LiveBackgroundWrapTest`).
   */
  const val WrapSeconds: Float = 628.31854f

  /**
   * F8.99 (FY-11) · Quanto dura il passaggio fra due insiemi di colori dati (lo sfondo di una storia che cambia): **240 ms**,
   * la durata dei colori di `FluidMotion.color`. Abbastanza da non essere un salto, abbastanza poco da arrivare mentre la
   * storia nuova entra.
   */
  const val ColorChangeMillis: Int = 240
}

/**
 * Le frequenze del disegno, in radianti al secondo. Il disegno le prende da qui, e anche la prova del ritorno a zero
 * (R4: prima le ricopiava, e un numero cambiato nel disegno non la faceva cadere).
 */
internal object FluidLiveRates {
  /** Quanti aloni ha l'aurora e quante creste le onde. */
  const val Layers: Int = 3

  /** I ritmi diversi delle stelle. */
  const val StarRhythms: Int = 7

  /** L'increspatura delle creste. */
  const val Ripple: Float = 0.11f

  /** L'alone [i] che va di lato. */
  fun glowX(i: Int): Float = 0.14f + 0.03f * i

  /** L'alone [i] che va su e giu'. */
  fun glowY(i: Int): Float = 0.09f + 0.02f * i

  /** La cresta [i]. */
  fun crest(i: Int): Float = 0.16f + 0.04f * i

  /** Il respiro della stella [i]. */
  fun star(i: Int): Float = 0.6f + (i % StarRhythms) * 0.2f

  /** Tutte le frequenze del disegno. */
  fun all(): List<Float> =
    (0 until Layers).flatMap { listOf(glowX(it), glowY(it), crest(it)) } + Ripple + (0 until StarRhythms).map { star(it) }
}

/**
 * Lo stato di uno sfondo vivo: se sta andando ([isRunning]) e quanti fotogrammi nuovi ha disegnato ([framesDrawn]), per le
 * prove e per le misure. Non serve tenerlo: [FluidLiveBackgroundCanvas] ne crea uno suo.
 */
@Stable
class FluidLiveBackgroundState internal constructor() {
  /** Lo sfondo si muove: falso col movimento ridotto, col risparmio energetico, con la batteria scarica o a pagina nascosta. */
  var isRunning: Boolean by mutableStateOf(false)
    internal set

  /** Quanti istanti nuovi lo sfondo ha chiesto da quando c'è (non è uno stato osservato: leggerlo non ricompone). */
  var framesDrawn: Long = 0L
    internal set

  internal var seconds by mutableFloatStateOf(FluidLiveBackgroundDefaults.RestSeconds)

  /**
   * F7.38 · L'istante che vede il vetro sopra lo sfondo, quando l'engine lo tiene separato da quello che si vede
   * ([FluidLiveAmbientLayers]): avanza un passo su [FluidLiveGlass.Every]. Altrove non lo legge nessuno.
   */
  internal var glassSeconds by mutableFloatStateOf(FluidLiveBackgroundDefaults.RestSeconds)

  /** F7.38 · Quanti istanti nuovi ha visto il vetro (per le prove, come [framesDrawn]). */
  internal var glassFramesDrawn: Long = 0L
}

/**
 * F7.38 · Il ritmo dello sfondo vivo **sotto il vetro** della pagina, separato da quello che si vede.
 *
 * Sul Tab S9 (tablet-r8, 28/11/2026) la pagina «sfondi vivi» perdeva circa 245 fotogrammi su 390 in 10 s. A ogni passo
 * dello sfondo (30 al secondo) cambiava la sorgente che il vetro campiona, e con lei si rifaceva **tutto** il vetro della
 * pagina: le cinque catture dei gruppi e del segmentato con le loro sfocature (una trentina di passate), il corpo della lista
 * che le contiene (uno strato a schermo intero) e la barra. Circa 10 ms di RenderThread a fotogramma, con la CPU che fra un
 * passo e l'altro torna lenta (1,45 GHz; gli stessi fotogrammi in fila, a 2,4 GHz, costavano 6,8 ms).
 *
 * Lo sfondo è lentissimo: l'alone più svelto fa 30 pixel al secondo sul telefono, 72 sul tablet in orizzontale, su gradienti
 * larghi mille pixel; l'onda più svelta 20. Sotto la smerigliatura del vetro un passo di 3–7 pixel ogni 100 ms non si vede
 * (meno di un livello di colore). Così il vetro legge lo sfondo **un passo su tre** (10 Hz), in un fotogramma suo a metà fra
 * due passi visibili, e lo sfondo che si vede resta a 30 Hz e in tempo: il fotogramma pesante, se arriva tardi, non porta
 * niente che si muova.
 */
internal object FluidLiveGlass {
  /** Un passo del vetro ogni [Every] passi dello sfondo: a 30 Hz, 10 al secondo. */
  const val Every: Int = 3

  /**
   * Mentre la pagina scorre (chi la possiede lo dice con `held`) il vetro non rilegge lo sfondo: lo scorrimento rifà già il
   * corpo e la barra a ogni fotogramma, e un passo del vetro in più è il fotogramma che cade. Al più ogni 1000 ms lo rilegge
   * lo stesso: in un secondo l'alone si sposta di 30–72 pixel, ancora sotto il livello di colore sotto la smerigliatura, e il
   * ritorno alla fine non fa un salto.
   */
  const val HeldRefreshMillis: Long = 1_000L
}

private val NeverHeld: () -> Boolean = { false }

/** Lo stato di uno sfondo vivo, da passare a [FluidLiveBackgroundCanvas] quando lo si vuole leggere. */
@Composable
fun rememberFluidLiveBackgroundState(): FluidLiveBackgroundState = remember { FluidLiveBackgroundState() }

/**
 * Uno sfondo vivo a tutta la misura del suo contenitore, opaco, coi colori del tema ([tone], di serie il primario; vedi
 * [FluidHeroTone]). Va sotto il contenuto di una pagina speciale, **non** sotto le pagine di tutti i giorni: un benvenuto,
 * la pagina vuota dell'assistente, un traguardo. In una [FluidScreen] si passa con `ambient = FluidAmbient(…, live = …)`,
 * così la barra e il vetro della pagina lo rifrangono.
 *
 * - **Si ferma da solo** su un fotogramma fermo e leggibile: col movimento ridotto ([LocalFluidMotionPolicy]), col
 *   risparmio energetico, con la batteria scarica (il segnale di Android, circa 15%) e quando la pagina non è in primo
 *   piano (ciclo di vita sotto RESUMED: una pagina coperta di `FluidNavHost`, l'app in sottofondo).
 * - **Costa poco**: il Canvas della piattaforma (gradienti e tracciati costruiti una volta per misura, niente AGSL),
 *   nessuna allocazione per fotogramma, nessuna ricomposizione (il tempo si legge nel disegno), e il tempo avanza a
 *   [frameRateHz] (30 di serie), non a ogni fotogramma dello schermo. Sotto il vetro è una sorgente che cambia: il costo
 *   misurato è nel rapporto di F8.11.
 * - **Sotto il vetro, meglio dal fondale.** Messo a mano in un `Box` sotto un `glassBackdropSource`, il vetro lo rilegge a
 *   ogni passo, e ogni passo rifà tutto il vetro che c'è sopra. Con `FluidScreen(ambient = FluidAmbient(…, live = …))` o
 *   [FluidAmbientSurface] l'engine tiene separato quello che vede il vetro, che avanza un passo su tre (F7.38).
 * - È decorativo: TalkBack non lo vede.
 *
 * @param intensity quanto colore: 1 pieno, 0 il fondo piatto (il fotogramma resta opaco).
 */
@Composable
fun FluidLiveBackgroundCanvas(
  background: FluidLiveBackground,
  modifier: Modifier = Modifier,
  tone: FluidHeroTone = FluidHeroTone.Primary,
  intensity: Float = 1f,
  state: FluidLiveBackgroundState = rememberFluidLiveBackgroundState(),
  frameRateHz: Int = FluidLiveBackgroundDefaults.FrameRateHz,
) {
  val scheme = MaterialTheme.colorScheme
  val ground = fluidOpaqueThemeBackground()
  val colors = remember(scheme, tone, intensity, ground) { liveColors(scheme, tone, intensity, ground) }
  LiveClock(state, frameRateHz, glassEvery = 0, glassHeld = NeverHeld)
  LiveCanvas(background, modifier, { colors }, state, glass = false)
}

/**
 * F8.99 (FY-11 di Fluidify) · Lo stesso sfondo vivo con **colori dati** invece del tono del tema: un fondo ([ground]) e un
 * accento ([accent]). Per le storie, che hanno i colori loro e diversi a ogni storia (il Wrapped di Fluidify: i colori di
 * Spotify), per una copertina, per un traguardo col suo colore. Il tema non c'entra: niente `MaterialTheme` finto attorno.
 *
 * - **Un cambio di colori è morbido**: quando [ground] o [accent] cambiano, lo sfondo passa dai colori di prima ai nuovi in
 *   [FluidLiveBackgroundDefaults.ColorChangeMillis] (240 ms, la curva dei colori di `FluidMotion.color`), aloni, fondo e
 *   peso dello scuro insieme, senza salti; un cambio a metà riparte da dov'è. Con le animazioni di sistema a zero Compose
 *   lo fa in un fotogramma, come ogni cambio di colore.
 * - Le tinte degli aloni nascono dall'accento come nel tono del tema (l'accento e due sue rotazioni), il fondo è [ground]
 *   reso opaco, e il lato chiaro o scuro lo dice la luminosità di [ground].
 * - Tutto il resto è quello dell'altra forma: si ferma da solo (movimento ridotto, risparmio, batteria scarica, pagina
 *   nascosta), costa poco, è decorativo.
 *
 * ```kotlin
 * FluidLiveBackgroundCanvas(FluidLiveBackground.Aurora, ground = story.ground, accent = story.accent, Modifier.fillMaxSize())
 * ```
 *
 * @param intensity quanto colore: 1 pieno, 0 il fondo piatto.
 */
@Composable
fun FluidLiveBackgroundCanvas(
  background: FluidLiveBackground,
  ground: Color,
  accent: Color,
  modifier: Modifier = Modifier,
  intensity: Float = 1f,
  state: FluidLiveBackgroundState = rememberFluidLiveBackgroundState(),
  frameRateHz: Int = FluidLiveBackgroundDefaults.FrameRateHz,
) {
  val target = remember(ground, accent, intensity) { liveColors(ground, accent, intensity) }
  val colors = rememberLiveColorsTransition(target)
  LiveClock(state, frameRateHz, glassEvery = 0, glassHeld = NeverHeld)
  LiveCanvas(background, modifier, colors, state, glass = false)
}

/**
 * F8.99 (FY-11) · I colori dello sfondo che passano da quelli di prima a [target] in
 * [FluidLiveBackgroundDefaults.ColorChangeMillis]. Il valore si legge nel disegno (la lambda): il passaggio non ricompone.
 */
@Composable
private fun rememberLiveColorsTransition(target: LiveColors): () -> LiveColors {
  val transition = remember { LiveColorsTransition(target) }
  LaunchedEffect(target) { transition.goTo(target) }
  return transition::current
}

/** F8.99 (FY-11) · Il passaggio fra due insiemi di colori dello sfondo: da [from] a [to], a [progress]. */
@Stable
internal class LiveColorsTransition(initial: LiveColors) {
  private var from by mutableStateOf(initial)
  private var to by mutableStateOf(initial)
  private val progress = Animatable(1f)

  /** I colori di adesso. */
  fun current(): LiveColors = lerpLiveColors(from, to, progress.value)

  /** Parte verso [target] da dov'è (anche a metà di un altro passaggio). */
  suspend fun goTo(target: LiveColors) {
    if (target == to) return
    from = current()
    to = target
    progress.snapTo(0f)
    progress.animateTo(1f, FluidMotion.color(FluidLiveBackgroundDefaults.ColorChangeMillis))
  }
}

/** F8.99 (FY-11) · I colori a metà strada fra [a] e [b] ([t] da 0 a 1): i quattro colori e il peso dello scuro. */
internal fun lerpLiveColors(a: LiveColors, b: LiveColors, t: Float): LiveColors {
  if (t <= 0f) return a
  if (t >= 1f) return b
  return LiveColors(
    base = lerp(a.base, b.base, t),
    a = lerp(a.a, b.a, t),
    b = lerp(a.b, b.b, t),
    c = lerp(a.c, b.c, t),
    dark = a.dark + (b.dark - a.dark) * t,
  )
}

/**
 * F7.38 · Lo sfondo vivo di un fondale ([FluidAmbient.live]) con la sua registrazione per il vetro, in due strati: quello
 * che il vetro campiona ([source]: registrato e non mostrato) avanza un passo su [FluidLiveGlass.Every], quello che si
 * vede a 30 Hz, in uno strato suo fuori dalla sorgente. Perché e numeri in [FluidLiveGlass].
 *
 * Lo strato che si vede deve essere suo: senza, un passo ridisegnerebbe il contenitore, e con lui la registrazione della
 * sorgente, cioè tutto il vetro. Non è fuori schermo: il suo disegno costa poche operazioni (cinque gradienti, tre
 * tracciati, novanta puntini) e una texture a schermo intero in più non vale la memoria.
 *
 * @param held vero mentre la pagina scorre: il vetro intanto non rilegge lo sfondo (al più ogni
 *   [FluidLiveGlass.HeldRefreshMillis]).
 */
@Composable
internal fun FluidLiveAmbientLayers(
  background: FluidLiveBackground,
  source: GlassBackdropState,
  tone: FluidHeroTone,
  intensity: Float,
  held: () -> Boolean = NeverHeld,
  state: FluidLiveBackgroundState = rememberFluidLiveBackgroundState(),
) {
  val scheme = MaterialTheme.colorScheme
  val ground = fluidOpaqueThemeBackground()
  val colors = remember(scheme, tone, intensity, ground) { liveColors(scheme, tone, intensity, ground) }
  LiveClock(state, FluidLiveBackgroundDefaults.FrameRateHz, glassEvery = FluidLiveGlass.Every, glassHeld = held)
  // Quello che il vetro campiona: lo stesso disegno all'istante del vetro. Alfa zero: la finestra non lo compone (Android
  // salta un nodo trasparente), la registrazione della sorgente lo tiene lo stesso, e la tiene opaca.
  Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0f }.glassBackdropSource(source)) {
    LiveCanvas(background, Modifier.fillMaxSize(), { colors }, state, glass = true)
  }
  LiveCanvas(background, Modifier.fillMaxSize().graphicsLayer(), { colors }, state, glass = false)
}

/**
 * L'orologio dello sfondo: avanza [FluidLiveBackgroundState.seconds] a [frameRateHz] e, con [glassEvery] sopra zero,
 * [FluidLiveBackgroundState.glassSeconds] un passo su [glassEvery], in un fotogramma a metà fra due passi visibili (su uno
 * schermo a 30 Hz, dove in mezzo non c'è posto, nel fotogramma del passo visibile dopo).
 */
@Composable
private fun LiveClock(state: FluidLiveBackgroundState, frameRateHz: Int, glassEvery: Int, glassHeld: () -> Boolean) {
  val motion = LocalFluidMotionPolicy.current
  val reduced = motion.reducedMotion
  // F8.48 (M-55): lo sfondo segue la scala delle animazioni del sistema (a 0,5 va al doppio).
  val timeScale = motion.durationScale.takeIf { it > 0f } ?: 1f
  val power = rememberPowerConditions()
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val running = !reduced && !power.saving && !power.batteryLow && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
  val held by rememberUpdatedState(glassHeld)
  // F7.38b (C8b): i fotogrammi che lo sfondo chiede si segnano per la finestra, perché il rilevatore del moto non li conti.
  val view = LocalView.current
  val marker = remember(view) { LiveFrameMarker(view) }
  LaunchedEffect(running, frameRateHz, state, glassEvery, timeScale) {
    state.isRunning = running
    if (!running) {
      // Fermo: col movimento ridotto la posa di riposo; negli altri casi resta dov'era, e ripartirà da lì.
      if (reduced) state.seconds = FluidLiveBackgroundDefaults.RestSeconds
      // Il vetro raggiunge la posa che si vede: da fermi sono lo stesso istante.
      if (glassEvery > 0) state.glassSeconds = state.seconds
      return@LaunchedEffect
    }
    runLiveClock(state, frameRateHz, glassEvery, held = { held() }, mark = marker::mark, timeScale = timeScale)
  }
}

/**
 * F7.38b (C8b) · Segna l'ora dei fotogrammi chiesti dallo sfondo vivo nello stato del vetro della sua finestra
 * ([GlassAmbientFrames]): il rilevatore del moto della finestra non li conta come moto. Dal filo principale, a ogni passo:
 * nessuna allocazione (la finestra si cerca una volta, lo stato a ogni passo perché nasce col primo vetro).
 */
private class LiveFrameMarker(private val view: android.view.View) {
  private val window by lazy(LazyThreadSafetyMode.NONE) { glassWindowFor(view, true) }

  fun mark(frameTimeNanos: Long) {
    FluidGlassResources.get(view.context).renderState(window).ambient.mark(frameTimeNanos)
  }
}

/**
 * Il ciclo dell'orologio, fuori dalla composizione (R5): lo fa girare [LiveClock], e la prova
 * `F7p38bLiveClockCadenceTest` con un vsync finto a 30, 60, 90 e 120 Hz. I fotogrammi li chiede all'orologio dei
 * fotogrammi di chi lo chiama ([withFrameNanos]), e fra un passo e l'altro dorme.
 */
internal suspend fun runLiveClock(
  state: FluidLiveBackgroundState,
  frameRateHz: Int,
  glassEvery: Int,
  held: () -> Boolean,
  mark: (Long) -> Unit = {},
  /** F8.48 (M-55): la scala delle animazioni; il tempo dello sfondo è quello dell'orologio diviso lei. */
  timeScale: Float = 1f,
) {
  val periodNanos = 1_000_000_000L / frameRateHz.coerceIn(1, 120)
  var origin = Long.MIN_VALUE
  val resumeAt = state.seconds
  val scale = timeScale.toDouble().takeIf { it > 0.0 } ?: 1.0
  fun secondsAt(now: Long): Float = (((now - origin) / 1e9 / scale) % FluidLiveBackgroundDefaults.WrapSeconds).toFloat()
  var steps = 0
  var glassAt = Long.MIN_VALUE
  while (true) {
    val stepAt = withFrameNanos { now ->
      // A scala 1 il conto di sempre, in Float: la ripresa cade sullo stesso nanosecondo di prima.
      if (origin == Long.MIN_VALUE) origin = now - if (scale == 1.0) (resumeAt * 1e9f).toLong() else (resumeAt * 1e9 * scale).toLong()
      state.seconds = secondsAt(now)
      state.framesDrawn++
      mark(now)
      now
    }
    var spent = 0L
    if (glassEvery > 0 && ++steps % glassEvery == 0 &&
      (glassAt == Long.MIN_VALUE || !held() || stepAt - glassAt >= FluidLiveGlass.HeldRefreshMillis * 1_000_000L)
    ) {
      // Il passo del vetro in un fotogramma suo, circa a metà del periodo: il passo che si vede non lo aspetta mai.
      delay(periodNanos * 3 / 10 / 1_000_000)
      val glassStep = withFrameNanos { now ->
        state.glassSeconds = secondsAt(now)
        state.glassFramesDrawn++
        mark(now)
        // Su uno schermo lento (il Tab S9 fermo va a 30 Hz) fra due passi non c'è un fotogramma libero: quello del vetro
        // è già l'ora del passo visibile, e lo fa lui, invece di spingerlo al fotogramma dopo.
        if (now - stepAt >= periodNanos * 8 / 10) {
          state.seconds = state.glassSeconds
          state.framesDrawn++
        }
        now
      }
      glassAt = glassStep
      val shared = glassStep - stepAt >= periodNanos * 8 / 10
      // R5 (W1 Sol 5): il passo visibile fatto dal fotogramma del vetro è un passo come gli altri, e conta nei tre. Prima
      // non contava: a 30 Hz il vetro rileggeva un passo su quattro, ogni 133 ms invece di 100.
      if (shared) steps++
      // Se il passo visibile l'ha fatto il fotogramma del vetro, il periodo riparte da lì.
      spent = if (shared) 0L else glassStep - stepAt
    }
    // Non si chiede un fotogramma a ogni vsync: si dorme quasi tutto il periodo e si prende il vsync dopo. A 120 Hz il
    // passo cade fra 27 e 35 ms, a 60 e a 30 Hz su 33,3; il passo del vetro, quando c'è, sta dentro lo stesso periodo.
    delay(((periodNanos * 8 / 10 - spent) / 1_000_000).coerceAtLeast(0L))
  }
}

// L'aurora può ricevere dal tema un'opacità adatta alla sua palette.
internal val LocalFluidAuroraGlowOpacity = staticCompositionLocalOf<Float?> { null }

/** Il disegno dello sfondo, all'istante che si vede o a quello del vetro ([glass]). */
@Composable
private fun LiveCanvas(
  background: FluidLiveBackground,
  modifier: Modifier,
  // F8.99 · Una lambda letta nella cache del disegno: i colori che passano (FY-11) rifanno i pennelli senza ricomporre.
  colors: () -> LiveColors,
  state: FluidLiveBackgroundState,
  glass: Boolean,
) {
  val auroraGlowOpacity = LocalFluidAuroraGlowOpacity.current
  val draw = Modifier.drawWithCache {
    val painter = CanvasLive(background, size.width, size.height, colors(), auroraGlowOpacity)
    onDrawBehind { painter.draw(this, if (glass) state.glassSeconds else state.seconds) }
  }
  Box(modifier.then(draw).semantics { hideFromAccessibility() })
}

/** I colori dello sfondo, già pesati da [intensity] e dal lato del tema. */
@Immutable
internal data class LiveColors(val base: Color, val a: Color, val b: Color, val c: Color, val dark: Float)

internal fun liveColors(
  scheme: androidx.compose.material3.ColorScheme,
  tone: FluidHeroTone,
  intensity: Float,
  ground: Color = scheme.background,
): LiveColors {
  val hero = fluidHeroColors(scheme, tone, urgent = false)
  return liveColors(ground, hero.accent, intensity)
}

/**
 * F8.99 (FY-11) · I colori dello sfondo da un fondo ([ground], reso opaco) e un accento dati: lo stesso conto del tono del
 * tema, che ora passa di qui con il fondo del tema e l'accento del tono.
 */
internal fun liveColors(ground: Color, accent: Color, intensity: Float): LiveColors {
  val amount = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 1f
  val base = if (ground.alpha < 1f) ground.copy(alpha = 1f) else ground
  val dark = if (base.luminance() < 0.5f) 1f else 0f
  // Tre tinte vicine e non uguali: l'accento del tono e due rotazioni della sua tinta (+40° e −50°, a occhio il 24
  // novembre 2026). I ruoli del tema (secondario, terziario) nascono dall'accento e restano quasi dello stesso colore: tre
  // veli tutti verdi si fondevano in una macchia sola.
  return LiveColors(
    base = base,
    a = lerp(base, accent, amount),
    b = lerp(base, accent.rotateHue(40f), amount),
    c = lerp(base, accent.rotateHue(-50f), amount),
    dark = dark,
  )
}

private fun Color.rotateHue(degrees: Float): Color {
  val hsv = FloatArray(3)
  android.graphics.Color.colorToHSV(toArgb(), hsv)
  hsv[0] = ((hsv[0] + degrees) % 360f + 360f) % 360f
  return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Risparmio energetico e batteria scarica, letti all'inizio e seguiti coi segnali di Android. */
@Stable
private class PowerConditions {
  var saving by mutableStateOf(false)
  var batteryLow by mutableStateOf(false)
}

@Composable
private fun rememberPowerConditions(): PowerConditions {
  val context = LocalContext.current
  val conditions = remember { PowerConditions() }
  DisposableEffect(context) {
    val app = context.applicationContext
    val power = app.getSystemService(PowerManager::class.java)
    fun read(sticky: Intent?) {
      conditions.saving = power?.isPowerSaveMode == true
      if (sticky != null) conditions.batteryLow = sticky.batteryLow()
    }
    val receiver = object : BroadcastReceiver() {
      override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
          Intent.ACTION_BATTERY_LOW -> conditions.batteryLow = true
          Intent.ACTION_BATTERY_OKAY -> conditions.batteryLow = false
          else -> read(null)
        }
      }
    }
    val filter = IntentFilter().apply {
      addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
      addAction(Intent.ACTION_BATTERY_LOW)
      addAction(Intent.ACTION_BATTERY_OKAY)
    }
    ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    read(ContextCompat.registerReceiver(app, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
    onDispose { runCatching { app.unregisterReceiver(receiver) } }
  }
  return conditions
}

/** La batteria scarica dal segnale fisso di Android: il segnale suo da Android 9, prima il 15% senza carica. */
private fun Intent.batteryLow(): Boolean {
  if (Build.VERSION.SDK_INT >= 28 && hasExtra(BatteryManager.EXTRA_BATTERY_LOW)) {
    return getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)
  }
  val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
  val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
  val plugged = getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
  return level >= 0 && scale > 0 && !plugged && level * 100 / scale <= 15
}

/**
 * Il disegno, col Canvas della piattaforma: gradienti e tracciati costruiti una volta per misura e spostati nel disegno,
 * nessuna allocazione per fotogramma. Niente AGSL apposta: uno sfondo non deve passare dal compilatore degli shader (e dai
 * suoi verdetti) per disegnarsi, e non c'è un dispositivo su cui non si veda.
 *
 * - **Aurora**: tre aloni larghi e schiacciati coi colori del tono, che vagano piano nella metà alta (il più svelto fa un
 *   giro in circa 45 s), e sotto un velo del fondo che riporta la pagina pulita dove sta il testo.
 * - **Onde**: tre creste piene nella metà bassa, che scorrono di lato (la più svelta in circa 40 s).
 * - **Stelle**: 90 puntini in posti fissi (un generatore con un seme fisso) che respirano ognuno col suo ritmo (3–10 s),
 *   sotto un alone del colore del tono in alto.
 */
private class CanvasLive(
  private val background: FluidLiveBackground,
  private val width: Float,
  private val height: Float,
  private val colors: LiveColors,
  auroraGlowOpacity: Float?,
) {
  private val glowRadius = maxOf(width, height) * 0.42f
  private val glows = listOf(colors.a, colors.b, colors.c).map { color ->
    val alpha = auroraGlowOpacity ?: (0.40f + 0.22f * colors.dark)
    Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), Offset.Zero, glowRadius)
  }
  private val keep = Brush.verticalGradient(
    0.38f to colors.base.copy(alpha = 0f),
    0.86f to colors.base,
    startY = 0f,
    endY = height,
  )
  private val sky = Brush.radialGradient(
    listOf(colors.a.copy(alpha = 0.10f + 0.08f * colors.dark), colors.a.copy(alpha = 0f)),
    Offset(width * 0.5f, 0f),
    maxOf(width, height) * 0.7f,
  )
  private val path = Path()
  private val stars: FloatArray = FloatArray(StarCount * 4).also { array ->
    var seed = 0x2F6E2B1
    fun next(): Float {
      seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
      return (seed ushr 8) / 16_777_216f
    }
    for (i in 0 until StarCount) {
      array[i * 4] = next() * width
      array[i * 4 + 1] = next() * height
      array[i * 4 + 2] = 0.8f + next() * 1.6f
      array[i * 4 + 3] = next() * 2f * PI.toFloat()
    }
  }

  fun draw(scope: DrawScope, seconds: Float) = with(scope) {
    drawRect(colors.base)
    when (background.kind) {
      0 -> {
        for (i in glows.indices) {
          val x = width * (0.15f + 0.37f * i + 0.14f * sin(seconds * FluidLiveRates.glowX(i) + i * 1.7f))
          val y = height * (0.06f + 0.08f * (i % 2) + 0.035f * sin(seconds * FluidLiveRates.glowY(i) + i))
          // Gli aloni sono schiacciati: larghi il doppio di quanto sono alti, come veli e non come lune.
          translate(x, y) { scale(1.6f, 0.62f, Offset.Zero) { drawCircle(glows[i], radius = glowRadius, center = Offset.Zero) } }
        }
        drawRect(keep)
      }
      1 -> for (i in 0 until 3) {
        val color = when (i) { 0 -> colors.c; 1 -> colors.b; else -> colors.a }
          .copy(alpha = (0.20f + 0.09f * i) * (0.80f + 0.25f * colors.dark))
        // F7.38b · Sotto il punto più basso che la cresta può toccare (le due ampiezze insieme, sul bordo di un pixel) c'è
        // solo un rettangolo; il tracciato è la fascia sopra. Sul Tab S9 ogni passo delle onde disegnava con la CPU tre
        // maschere grandi quanto le onde intere (1080 × 1046, 810 e 563: 2,2 ms di caricamento a passo, il passo visibile
        // a 5,2 ms contro i 2,5 dell'aurora); la fascia è alta un decimo dello schermo, e la sua maschera è circa un quarto
        // di quelle. Il confine è su un pixel intero: il rettangolo e la fascia si toccano senza cucitura.
        val floor = if (FluidLiveWaves.band) ceil((0.647f + 0.10f * i) * height + 0.01f).coerceAtMost(height) else height
        path.rewind()
        path.moveTo(0f, floor)
        // R5 (W1 Opus 1) · Le creste sono curve: gli stessi 33 punti, uniti da archi (ogni punto è il controllo di un arco
        // fra i punti medi dei due tratti accanto). Prima erano 32 tratti dritti, con spigoli fino a 35° sul telefono.
        var x0 = 0f
        var y0 = waveHeight(i, 0f, seconds) * height
        path.lineTo(x0, y0)
        for (s in 1..WaveSteps) {
          val u = s / WaveSteps.toFloat()
          val x1 = u * width
          val y1 = waveHeight(i, u, seconds) * height
          if (s == 1) path.lineTo((x0 + x1) / 2f, (y0 + y1) / 2f) else path.quadraticTo(x0, y0, (x0 + x1) / 2f, (y0 + y1) / 2f)
          x0 = x1
          y0 = y1
        }
        path.lineTo(x0, y0)
        path.lineTo(width, floor)
        path.close()
        drawPath(path, color)
        if (floor < height) drawRect(color, topLeft = Offset(0f, floor), size = Size(width, height - floor))
      }
      else -> {
        drawRect(sky)
        val star = lerp(colors.b, Color.White, colors.dark * 0.65f)
        for (i in 0 until StarCount) {
          val twinkle = 0.55f + 0.45f * sin(seconds * FluidLiveRates.star(i) + stars[i * 4 + 3])
          drawCircle(
            star.copy(alpha = twinkle * (0.45f + 0.45f * colors.dark)),
            radius = stars[i * 4 + 2] * density,
            center = Offset(stars[i * 4], stars[i * 4 + 1]),
          )
        }
      }
    }
  }

  /** L'altezza della cresta [i] nel punto [u] (0–1 della larghezza), in frazioni dello schermo: al più 0,047 dalla base. */
  private fun waveHeight(i: Int, u: Float, seconds: Float): Float =
    0.60f + 0.10f * i +
      0.035f * sin(u * (3f + i) * PI.toFloat() + seconds * FluidLiveRates.crest(i) + i * 2.1f) +
      0.012f * sin(u * 9f - seconds * FluidLiveRates.Ripple + i)

  private companion object {
    const val StarCount = 90

    /** I tratti di ogni cresta: 32, cioè 33 punti. */
    const val WaveSteps = 32
  }
}

/**
 * F7.38b · Le onde disegnate come una fascia col tracciato sopra un rettangolo ([band], di serie) o come un tracciato solo
 * fino al fondo. Lo stesso disegno al pixel (la prova `R5c8GlassAndLiveTest` li confronta); solo la prova lo spegne.
 */
internal object FluidLiveWaves {
  @Volatile var band: Boolean = true
}
