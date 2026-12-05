/*
 * engine-map (4.0, F8.26): la cartolina, una mappa piccola e ferma (`MKMapSnapshotter`), e il luogo per il pannello info
 * dei visori. Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.fluidengine.diagnostics.FluidLogFailure
import dev.antigravity.fluidengine.diagnostics.FluidPrivacyScrubber
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAsyncImage
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidImagePhase
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerLocation
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs

/** I numeri della cartolina. */
object FluidMapPostcardDefaults {
  /**
   * R6 C4b · Le attese prima dei nuovi tentativi quando la cartolina non arriva (il motore non la dà, la dà senza tessere o
   * non risponde entro [SnapshotTimeoutMillis]): 1,5, 4, 10, 20 e 30 s, poi la cartolina resta col colore dello stile fino
   * alla prossima volta che compare. Fino alla R6 il tentativo era uno solo: sul Tab S9 le cartoline di Firenze restavano
   * vuote anche dopo che la mappa viva aveva caricato le strade.
   */
  val RetryMillis: List<Long> = listOf(1_500L, 4_000L, 10_000L, 20_000L, 30_000L)

  /** R6 C4b · Quanto si aspetta una fotografia della mappa prima di darla per persa: 20 s. */
  const val SnapshotTimeoutMillis: Long = 20_000L

  /** Lo zoom di serie: un quartiere, come la mappa del pannello info di Foto. A occhio, 26/11/2026. */
  const val Zoom: Double = 14.0

  /** L'altezza nel pannello info dei visori: 160 dp, la mappa di «Informazioni» di Foto in iOS 26. A occhio, 26/11/2026. */
  val ViewerHeight: Dp = 160.dp

  /**
   * La cartolina piu' stretta che tiene i crediti in vista: 80 dp. Li' «© OpenStreetMap» sta su una riga, sopra
   * [CreditsMinFontSize]; piu' stretta non e' garantito (F8.26d). Vale a ogni grandezza del carattere di sistema (R3): le
   * prove la tengono ferma a carattere 1, 1,3 e 2.
   */
  val MinWidth: Dp = 80.dp

  /** Il corpo dei crediti sulla cartolina: 9 sp, e giu' fino a [CreditsMinFontSize] se la cartolina e' piccola. */
  val CreditsFontSize = 9.sp

  /**
   * Il corpo piu' piccolo dei crediti sulla cartolina: 7 sp a carattere normale. Col carattere grande di sistema il
   * minimo resta quello di 1× (7 dp veri): la scritta cresce col carattere dove c'e' posto, e nella cartolina stretta
   * scende fin li' invece di tagliarsi (R3: a 1,3× i 7 sp erano 9 dp e «© OpenStreetMap» non stava piu' negli 80 dp).
   */
  val CreditsMinFontSize = 7.sp
}

/**
 * La cartolina: una mappa **piccola e ferma** di [point] (`MKMapSnapshotter`, la mappa del pannello info di Foto), col
 * segnaposto al centro e l'attribuzione nell'angolo. Si mette in una riga o nel pannello info di un visore
 * ([fluidViewerLocation]); toccata chiama [onClick] (di solito apre la mappa intera: con `fluidZoomSource` sulla
 * cartolina la mappa nasce da lei).
 *
 * **Ferma vuol dire che non costa.** L'immagine si fa una volta, fuori dal thread principale, e si tiene in memoria e su
 * disco ([FluidMapSnapshots]): scorrendo un elenco di foto la cartolina non rifà niente, e non c'e' nessuna mappa viva. Al
 * primo arrivo entra sfocata e si mette a fuoco ([FluidAsyncImage]: e' contenuto che arriva da solo); dalla cache c'e' gia'.
 * Senza rete, il colore dello stile e il segnaposto (il luogo resta leggibile).
 *
 * **I crediti** stanno nell'angolo su un fondo chiaro o scuro (si leggono anche sopra i nomi della mappa), **su una riga
 * che non va a capo**. Se la scritta corta non ci sta resta la forma compatta ([FluidMapAttribution.compact]: «©
 * OpenStreetMap», il credito che l'ODbL chiede in vista), che si rimpicciolisce fino a
 * [FluidMapPostcardDefaults.CreditsMinFontSize]; il resto e' dietro un tocco sui crediti, che apre il popover coi
 * collegamenti, come «Legale» nelle mappe di Apple. La cartolina piu' stretta che li tiene e'
 * [FluidMapPostcardDefaults.MinWidth]. Fino alla F8.26c la scritta andava a capo in tre pezzi e la cartolina piccola ne
 * mostrava due, senza «© OpenStreetMap».
 *
 * TalkBack la legge come «Mappa di [title]» (o delle coordinate), con l'azione [FluidMapLabels.openMap]; i crediti sono
 * un tasto a parte, «Crediti della mappa».
 */
@Composable
fun FluidMapPostcard(
  point: FluidGeoPoint,
  modifier: Modifier = Modifier,
  title: String? = null,
  zoom: Double = FluidMapPostcardDefaults.Zoom,
  style: FluidMapStyle = FluidMapStyles.Explore,
  engine: FluidMapEngine = rememberFluidMapEngine(),
  shape: Shape = ContinuousCornerShape(FluidRadius.Card),
  markerTint: Color = Color.Unspecified,
  labels: FluidMapLabels = FluidMapLabels.of(fluidLanguage()),
  onClick: (() -> Unit)? = null,
) {
  val context = LocalContext.current
  val density = LocalDensity.current.density
  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  // F8.53: le coordinate nella Locale delle parole («O» per ovest solo in italiano).
  val description = labels.postcard(title ?: FluidGeoFormat.display(point, fluidFormatLocale()))
  BoxWithConstraints(
    modifier
      .clip(shape)
      .background(if (dark) style.darkSwatch else style.swatch)
      .testTag(FluidMapTags.Postcard)
      .semantics(mergeDescendants = true) {
        contentDescription = description
        if (onClick != null) {
          role = Role.Button
          onClick(label = labels.openMap) { onClick(); true }
        }
      }
      .then(if (onClick != null) Modifier.clickable(onClickLabel = labels.openMap, onClick = onClick) else Modifier),
  ) {
    val widthPx = (constraints.maxWidth.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: 0)
    val heightPx = (constraints.maxHeight.takeIf { it != androidx.compose.ui.unit.Constraints.Infinity } ?: 0)
    if (widthPx > 0 && heightPx > 0) {
      val request = remember(point, zoom, style, dark, widthPx, heightPx, density) {
        FluidMapSnapshotRequest(FluidMapCamera(point, zoom), widthPx, heightPx, density, style, dark)
      }
      // R5 C9: l'immagine e' legata alla richiesta ([remember] con la chiave). Con `produceState` il contenitore restava
      // quello di prima al cambio della richiesta, e il lavoro usciva senza scrivere quando la cartolina nuova era gia' in
      // memoria: in chiaro, poi in scuro, poi di nuovo in chiaro restava la mappa scura. Ora una richiesta nuova parte
      // dalla sua cartolina in memoria (o dal caricamento) gia' nel primo fotogramma, e si carica solo se non c'e'.
      val phaseState = remember(request) {
        mutableStateOf<FluidImagePhase>(FluidMapSnapshots.cached(request)?.let { FluidImagePhase.Success(it) } ?: FluidImagePhase.Loading)
      }
      LaunchedEffect(phaseState, engine) {
        if (phaseState.value is FluidImagePhase.Success) return@LaunchedEffect
        // R6 C4b: se la cartolina non arriva si riprova, con attese che crescono ([FluidMapPostcardDefaults.RetryMillis]);
        // intanto resta il colore dello stile. Prima si provava una volta sola, e una cartolina mancata restava vuota.
        // Un motore che lancia (la libreria nativa che manca, come al PC) non torna: lì non si riprova.
        for (wait in listOf(0L) + FluidMapPostcardDefaults.RetryMillis) {
          if (wait > 0) delay(wait)
          when (val fetched = FluidMapSnapshots.fetch(engine, request, context)) {
            is FluidMapSnapshotFetch.Made -> {
              phaseState.value = FluidImagePhase.Success(fetched.image)
              return@LaunchedEffect
            }
            FluidMapSnapshotFetch.Broken -> break
            FluidMapSnapshotFetch.Missing -> Unit
          }
        }
        phaseState.value = FluidImagePhase.Failure()
      }
      val phase = phaseState.value
      if (phase !is FluidImagePhase.Failure) {
        FluidAsyncImage(phase = phase, contentDescription = null, modifier = Modifier.fillMaxSize())
      }
    }
    // Il segnaposto al centro: la punta sul punto.
    Box(Modifier.align(Alignment.Center).offset(y = -(FluidMapPinDefaults.Balloon + FluidMapPinDefaults.Tail) / 2)) {
      PostcardPin(markerTint)
    }
    FluidMapPostcardCredits(
      attribution = style.attribution,
      labels = labels,
      dark = dark,
      postcardWidthPx = widthPx,
      modifier = Modifier.align(Alignment.BottomStart),
    )
  }
}

/**
 * I crediti della cartolina: su un fondo, su una riga, la scritta corta se ci sta e se no quella compatta (che si
 * rimpicciolisce se serve); un tocco apre i crediti interi.
 */
@Composable
private fun FluidMapPostcardCredits(
  attribution: FluidMapAttribution,
  labels: FluidMapLabels,
  dark: Boolean,
  postcardWidthPx: Int,
  modifier: Modifier,
) {
  val density = LocalDensity.current
  val measurer = rememberTextMeasurer()
  // R4 (W4 opus 3): in Inter, dal più piccolo del tema; la riga alta quanto il carattere, come prima. Senza il tracking
  // di labelSmall: è in sp e l'autosize non lo rimpicciolisce col corpo, e «© OpenStreetMap» a 7 sp non stava più nella
  // cartolina più stretta (FluidMapR3Test, FluidMapCreditsRevealTest).
  val textStyle = MaterialTheme.typography.labelSmall.copy(
    color = if (dark) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.74f),
    fontSize = FluidMapPostcardDefaults.CreditsFontSize,
    fontWeight = FontWeight.Medium,
    lineHeight = TextUnit.Unspecified,
    letterSpacing = 0.sp,
  )
  val text = remember(attribution, postcardWidthPx, textStyle, density) {
    val room = postcardWidthPx - with(density) { ((PostcardCreditsOuter + PostcardCreditsInner) * 2).roundToPx() }
    val full = measurer.measure(attribution.short, textStyle, maxLines = 1, softWrap = false, density = density).size.width
    if (postcardWidthPx <= 0 || full <= room) attribution.short else attribution.compact
  }
  var open by remember { mutableStateOf(false) }
  var origin by remember { mutableStateOf<Rect?>(null) }
  Box(
    modifier
      .padding(PostcardCreditsOuter)
      .onGloballyPositioned { origin = it.boundsInRoot() }
      .testTag(FluidMapTags.PostcardCredits)
      .clip(FluidCapsuleShape)
      .background(if (dark) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.8f))
      // «Crediti della mappa» e poi la scritta che si vede; il tocco apre quelli interi.
      .semantics { contentDescription = labels.credits }
      .clickable(onClickLabel = labels.credits, role = Role.Button) { open = true }
      .padding(horizontal = PostcardCreditsInner, vertical = 1.5.dp),
  ) {
    // Il minimo in dp veri (quello di 1×): col carattere grande di sistema i 7 sp diventerebbero 9 o 14 dp, e la scritta
    // compatta non starebbe piu' nella cartolina piu' stretta (R3).
    val minFontSize = remember(density) {
      val min = FluidMapPostcardDefaults.CreditsMinFontSize
      val oneX = with(density) { min.value.dp.toSp() }
      if (oneX.value < min.value) oneX else min
    }
    BasicText(
      text,
      style = textStyle,
      maxLines = 1,
      softWrap = false,
      autoSize = TextAutoSize.StepBased(
        minFontSize = minFontSize,
        maxFontSize = FluidMapPostcardDefaults.CreditsFontSize,
        stepSize = 0.25.sp,
      ),
    )
  }
  FluidMapCreditsPopover(open, onDismiss = { open = false }, origin = { origin }, attribution = attribution, labels = labels)
}

/** Lo spazio fra i crediti e il bordo della cartolina, e fra la scritta e il bordo del suo fondo. */
private val PostcardCreditsOuter = 3.dp
private val PostcardCreditsInner = 4.dp

@Composable
private fun PostcardPin(tint: Color) {
  // Lo stesso pallino della mappa, senza nome e senza tocco: la cartolina intera e' il tasto.
  val marker = remember(tint) { FluidMapMarker("cartolina", FluidGeoPoint(0.0, 0.0), "", tint = tint) }
  FluidMapBalloon(marker)
}

/**
 * Il luogo di un file per il pannello info dei visori ([FluidViewerLocation]): le coordinate come le scrive Mappe, la
 * [FluidMapPostcard] alta [FluidMapPostcardDefaults.ViewerHeight] al posto della mappa che prima disegnava l'app, e
 * «Apri la mappa» ([onOpen]) nelle azioni del pannello e sul tocco della cartolina.
 *
 * ```kotlin
 * FluidViewerInfo(file = info, location = fluidViewerLocation(FluidGeoPoint(43.7731, 11.2556), "Firenze") { apriMappa() })
 * ```
 */
fun fluidViewerLocation(
  point: FluidGeoPoint,
  title: String? = null,
  zoom: Double = FluidMapPostcardDefaults.Zoom,
  style: FluidMapStyle = FluidMapStyles.Explore,
  labels: FluidMapLabels = FluidMapLabels.of(FluidLanguage.current),
  onOpen: (() -> Unit)? = null,
): FluidViewerLocation = FluidViewerLocation(
  coordinates = FluidGeoFormat.display(point),
  map = {
    FluidMapPostcard(
      point = point,
      modifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 10.dp)
        .fillMaxWidth()
        .height(FluidMapPostcardDefaults.ViewerHeight),
      title = title,
      zoom = zoom,
      style = style,
      labels = labels,
      onClick = onOpen,
    )
  },
  openMap = onOpen,
)

/**
 * R10-A · Il posto che la mappa ferma della cartolina lascia libero per il segnaposto disegnato sopra di lei
 * ([FluidMapLibreEngine]): largo quanto il pallino piu' 4 dp per parte, alto quanto pallino e punta piu' 4 dp, appoggiato
 * sul punto con la punta. Le scritte della mappa che lo toccherebbero si spostano o non si scrivono. Puro.
 */
internal fun postcardPinReserve(): DpSize =
  DpSize(FluidMapPinDefaults.Balloon + 8.dp, FluidMapPinDefaults.Balloon + FluidMapPinDefaults.Tail + 4.dp)

/**
 * Il tag del registro della mappa: `adb logcat -s FluidMap`. **Niente posto nel registro** (R7-C2): le frasi della cartolina
 * dicono l'esito e il motivo, mai il centro della camera (`FluidGeoPoint` stampa latitudine e longitudine in chiaro) né il
 * messaggio di un'eccezione (`FluidLogFailure.describe` al suo posto). Un log esce con un bug report.
 */
internal const val FluidMapLog = "FluidMap"

/**
 * R7-C2 · Il motivo che MapLibre dà per una fotografia fallita, pronto per il registro. È un testo della libreria, e
 * dentro può esserci un indirizzo (di una tessera: lo zoom e la riga e la colonna dicono dove) o un numero con i decimali
 * (una coordinata): il filtro dei dati personali toglie il percorso e i parametri degli indirizzi, il resto toglie le
 * coordinate e le tessere scritte come `14/8700/5800`. Al più 160 caratteri, su una riga.
 */
internal fun fluidMapLogReason(reason: String?): String {
  if (reason.isNullOrBlank()) return "senza motivo"
  return FluidPrivacyScrubber.scrub(reason)
    .replace(Regex("""-?\d{1,3}\.\d{3,}"""), "«[n]»")
    .replace(Regex("""\b\d{1,2}/\d{1,7}/\d{1,7}\b"""), "«[tessera]»")
    .replace(Regex("""\s+"""), " ")
    .trim()
    .take(160)
}

/**
 * R6 C4b · Se una fotografia della mappa è **senza tessere**: tutta di un colore, ed è il colore di fondo dello stile
 * ([background], `FluidMapStyle.swatch` o `darkSwatch`), quello che MapLibre disegna quando lo stile c'è e le tessere non
 * arrivano. Si guarda una riga su due, punto per punto (una strada sottile basta: una griglia rada di punti le saltava):
 * tutti entro 10 livelli su 255 dal primo, e il primo entro 28 dal fondo dello stile. Una cartolina di mare aperto è di un
 * colore solo ma non del fondo: vale. Pura.
 */
internal fun fluidPostcardLooksEmpty(image: ImageBitmap, background: Color): Boolean {
  val source = image.asAndroidBitmap()
  val bitmap = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE) {
    source.copy(Bitmap.Config.ARGB_8888, false) ?: return false
  } else {
    source
  }
  if (bitmap.width <= 0 || bitmap.height <= 0) return true
  val first = bitmap.getPixel(0, 0)
  fun near(a: Int, b: Int, tolerance: Int): Boolean =
    abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) <= tolerance &&
      abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) <= tolerance &&
      abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) <= tolerance
  if (!near(first, background.toArgb(), 28)) return false
  val row = IntArray(bitmap.width)
  var y = 0
  while (y < bitmap.height) {
    bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
    for (colour in row) if (!near(colour, first, 10)) return false
    y += 2
  }
  return true
}

/** R6 C4b · Com'è andata la ricerca di una cartolina ([FluidMapSnapshots.fetch]). */
internal sealed interface FluidMapSnapshotFetch {
  /** C'è: dalla memoria, dal disco o dal motore. */
  class Made(val image: ImageBitmap) : FluidMapSnapshotFetch

  /** Il motore non l'ha data, l'ha data senza tessere o non ha risposto in tempo: si può riprovare. */
  data object Missing : FluidMapSnapshotFetch

  /** Il motore ha lanciato (una libreria che manca): non si riprova. */
  data object Broken : FluidMapSnapshotFetch
}

/**
 * La cache delle cartoline: in memoria (un sedicesimo della memoria dell'app, al piu' 16 MiB: una decina di cartoline grandi) e su
 * disco, nella cache dell'app (al piu' [DiskEntries] file, i piu' vecchi vanno via). La chiave e' lo stile, il tema, il
 * punto a cinque decimali, lo zoom, la misura e la lingua delle scritte: la stessa cartolina in un altro elenco non si
 * rifa', e con il telefono in un'altra lingua si' (R4: prima una cartolina fatta in inglese restava anche dopo). Il nome
 * del file su disco porta anche [DiskVersion]: una cartolina fatta da una versione di prima dell'engine si rifa'.
 */
object FluidMapSnapshots {
  /** Quante cartoline restano su disco. */
  const val DiskEntries: Int = 240

  private val memory = object : LruCache<String, ImageBitmap>(
    minOf(16 * 1024 * 1024L, Runtime.getRuntime().maxMemory() / 16).toInt().coerceAtLeast(1),
  ) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.asAndroidBitmap().byteCount
  }

  /** La cartolina di [request] se e' gia' in memoria. */
  fun cached(request: FluidMapSnapshotRequest): ImageBitmap? = memory.get(keyOf(request))

  /**
   * La cartolina di [request]: dalla memoria, dal disco o dal [engine] (che la fa), e poi tenuta. Null se il motore non
   * la puo' fare (niente rete). Lavora fuori dal thread principale, tranne il motore, che sceglie lui.
   */
  suspend fun get(engine: FluidMapEngine, request: FluidMapSnapshotRequest, context: Context? = null): ImageBitmap? =
    (fetch(engine, request, context) as? FluidMapSnapshotFetch.Made)?.image

  /**
   * R6 C4b · Come [get], ma dice anche perché non c'è: il motore non l'ha data o l'ha data vuota o in ritardo
   * ([FluidMapSnapshotFetch.Missing]: si può riprovare), o il motore ha lanciato ([FluidMapSnapshotFetch.Broken]: una
   * libreria che manca non torna, e la cartolina non riprova).
   */
  internal suspend fun fetch(engine: FluidMapEngine, request: FluidMapSnapshotRequest, context: Context? = null): FluidMapSnapshotFetch {
    val key = keyOf(request)
    memory.get(key)?.let { return FluidMapSnapshotFetch.Made(it) }
    val dir = context?.let { File(it.cacheDir, "fluid-map") }
    val file = dir?.let { File(it, "${digest("$DiskVersion|$key")}.img") }
    if (file != null) {
      val fromDisk = withContext(Dispatchers.IO) {
        if (file.exists()) runCatching { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }.getOrNull() else null
      }
      if (fromDisk != null) {
        memory.put(key, fromDisk)
        return FluidMapSnapshotFetch.Made(fromDisk)
      }
    }
    // R6 C4b: un tempo massimo, e una fotografia senza tessere (il solo fondo dello stile) non vale: non si tiene né in
    // memoria né su disco, e la cartolina riprova. Prima finiva nella cache, e la cartolina restava vuota a ogni apertura.
    val attempt = runCatching { withTimeoutOrNull(FluidMapPostcardDefaults.SnapshotTimeoutMillis) { engine.snapshot(request) } }
    attempt.exceptionOrNull()?.let { error ->
      if (error is kotlinx.coroutines.CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
      Log.w(FluidMapLog, "cartolina: il motore non fa fotografie; ${FluidLogFailure.describe(error)}")
      return FluidMapSnapshotFetch.Broken
    }
    val made = attempt.getOrNull()
    if (made == null) {
      Log.w(FluidMapLog, "cartolina: nessuna fotografia (stile, rete o tempo scaduto)")
      return FluidMapSnapshotFetch.Missing
    }
    if (fluidPostcardLooksEmpty(made, if (request.dark) request.style.darkSwatch else request.style.swatch)) {
      Log.w(FluidMapLog, "cartolina: fotografia senza tessere, solo il fondo dello stile; non si tiene")
      return FluidMapSnapshotFetch.Missing
    }
    memory.put(key, made)
    if (file != null) {
      withContext(Dispatchers.IO) {
        runCatching {
          val folder = file.parentFile ?: return@runCatching
          folder.mkdirs()
          val tmp = File(folder, "${file.name}.tmp")
          tmp.outputStream().use { out ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            made.asAndroidBitmap().compress(format, 90, out)
          }
          tmp.renameTo(file)
          trim(folder)
        }
      }
    }
    return FluidMapSnapshotFetch.Made(made)
  }

  /** Svuota la memoria (il disco resta: lo pulisce il sistema con la cache dell'app). */
  fun clearMemory() {
    memory.evictAll()
  }

  private fun trim(dir: File) {
    val files = dir.listFiles { f -> f.name.endsWith(".img") } ?: return
    if (files.size <= DiskEntries) return
    files.sortedBy { it.lastModified() }.take(files.size - DiskEntries).forEach { it.delete() }
  }

  /**
   * R10-A · La versione delle cartoline su disco: 2 da quando la mappa ferma lascia libero il posto del segnaposto
   * ([postcardPinReserve]). Quelle di prima avevano il nome del luogo sotto il segnaposto («Fir◉e»), e restavano nella
   * cache dell'app anche dopo l'aggiornamento.
   */
  private const val DiskVersion = 2

  internal fun keyOf(r: FluidMapSnapshotRequest): String = String.format(
    Locale.ROOT, "%s|%s|%.5f|%.5f|%.2f|%.1f|%dx%d|%.2f|%s",
    r.style.id, if (r.dark) "scuro" else "chiaro", r.camera.center.latitude, r.camera.center.wrappedLongitude,
    r.camera.zoom, r.camera.normalizedBearing, r.widthPx, r.heightPx, r.density, FluidMapStyleLoader.labelLanguage(),
  )

  private fun digest(key: String): String =
    MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
}
