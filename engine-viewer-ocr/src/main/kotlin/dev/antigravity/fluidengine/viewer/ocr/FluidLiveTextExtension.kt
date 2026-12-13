/*
 * engine-viewer-ocr (4.0, F8.17): l'estensione dei visori che aggiunge «Leggi testo» a foto, schermate e PDF. Si scopre
 * da sola (META-INF/services): basta la dipendenza. Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.viewer.ocr

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLink
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageLinks
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageNotes
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutline
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOutlineItem
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextLayout
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageOverlays
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSheet
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageTextSearch
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageAccessory
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPageMatch
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerPageActive
import dev.antigravity.fluidengine.ui.fluid.viewer.currentFluidViewerZoom
import dev.antigravity.fluidengine.viewer.FluidPdfTextSource
import dev.antigravity.fluidengine.viewer.FluidViewerExtension
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * «Leggi testo» per i visori: le foto e le schermate (`FluidViewerContent.Image`) e i documenti a pagine
 * (`FluidViewerContent.Pages`, i PDF scansiti) ricevono il disegno e il tasto di Testo attivo. La lettura parte quando la
 * pagina è ferma da [FluidLiveText.SettleMillis] e si ricorda (un file riaperto è già letto).
 */
class FluidLiveTextExtension : FluidViewerExtension {
  override val id: String = "ocr"

  override fun decorate(context: Context, file: FluidViewerFile, content: FluidViewerContent): FluidViewerContent {
    if (!FluidLiveText.enabled) return content
    val key = readingKey(file)
    return when (content) {
      is FluidViewerContent.Image -> FluidViewerContent.Image(content.aspectRatio, content.transparent) {
        LiveTextImage(key, content.aspectRatio ?: 1f, content.draw) { ctx -> decodeForReading(ctx, file.uri, ReadMaxPixels) }
      }.also { synchronized(images) { images[it] = key } }
      // Solo i PDF (i documenti scansiti): un documento Office ha già il suo testo, e la sua sorgente ha capacità sue
      // (le note del relatore, FluidPageNotes) che un involucro nasconderebbe. F8.31: un PDF col testo vero
      // (engine-viewer-pdf, FluidPageText) tiene le sue capacità e «Leggi testo» resta per le sue pagine scansite.
      is FluidViewerContent.Pages -> when {
        content.source is LiveTextPages || content.source is FluidPageNotes || !file.isPdf -> content
        content.source is FluidPageText -> FluidViewerContent.Pages(LiveTextRichPages(content.source, key))
        else -> FluidViewerContent.Pages(LiveTextPages(content.source, key))
      }
      else -> content
    }
  }

  /**
   * R38 · E-125 · Le pagine lette con «Leggi testo» di un contenuto decorato qui: per un documento quelle già lette
   * (le altre `null`), per una foto la sua sola pagina se è letta.
   */
  override fun recognizedText(file: FluidViewerFile, content: FluidViewerContent): FluidPdfTextSource? = when (content) {
    is FluidViewerContent.Pages -> (content.source as? LiveTextPages)?.recognized()
    is FluidViewerContent.Image -> synchronized(images) { images[content] }?.let(::LiveTextImageText)
    else -> null
  }

  private val FluidViewerFile.isPdf: Boolean

    get() = mimeType?.lowercase()?.startsWith("application/pdf") == true || name.lowercase().endsWith(".pdf")

  internal companion object {
    /**
     * R38 · E-125 · Le foto decorate e la loro chiave di lettura, per tutte le istanze dell'estensione (quella trovata da
     * `ServiceLoader` e quelle installate a mano): deboli, una foto che esce dal visore se ne va da sola.
     */
    private val images = java.util.WeakHashMap<FluidViewerContent, String>()

    /** La foto da leggere: al più 8 MP. Di più non serve al riconoscimento e costa memoria. */
    const val ReadMaxPixels: Long = 8_000_000L

    private val opens = java.util.concurrent.atomic.AtomicLong()

    /**
     * La chiave della memoria dei risultati per [file]. R2 (n. 11): senza la data di modifica l'indirizzo da solo non
     * dice se il file è cambiato (un'app che riscrive la foto allo stesso indirizzo, e passa solo l'`Uri`), e la
     * memoria mostrava il testo della foto di prima: allora il risultato vale solo per questa apertura.
     */
    fun readingKey(file: FluidViewerFile): String =
      if (file.modifiedAtMillis == null) "${file.uri}|${file.sizeBytes}|aperto-${opens.incrementAndGet()}"
      else "${file.uri}|${file.sizeBytes}|${file.modifiedAtMillis}"
  }
}

/**
 * La foto da leggere, in memoria normale (Tesseract legge i pixel: una bitmap «hardware» del visore non si legge) e al più
 * di [maxPixels]. Con `ImageDecoder` (Android 9 e oltre) il verso EXIF è lo stesso del visore, che decodifica allo stesso
 * modo; sotto, `BitmapFactory`.
 */
internal suspend fun decodeForReading(context: Context, uri: android.net.Uri, maxPixels: Long): Bitmap? =
  kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val local: File? = uri.takeIf { it.scheme == "file" }?.path?.let { File(it) }
    val decoded = if (android.os.Build.VERSION.SDK_INT >= 28) runCatching {
      // Un file dell'app si apre direttamente; il resto dal ContentResolver.
      val source = if (local != null) android.graphics.ImageDecoder.createSource(local)
        else android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
      android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        val pixels = info.size.width.toLong() * info.size.height
        if (pixels > maxPixels) {
          val f = kotlin.math.sqrt(maxPixels.toDouble() / pixels)
          decoder.setTargetSize(max(1, (info.size.width * f).toInt()), max(1, (info.size.height * f).toInt()))
        }
      }
    }.getOrNull() else null
    // Sotto Android 9, o se ImageDecoder non ce la fa (un formato che solo BitmapFactory legge): BitmapFactory.
    decoded ?: run {
      val open = { local?.inputStream() ?: context.contentResolver.openInputStream(uri) }
      val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
      open()?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
      var sample = 1
      while (bounds.outWidth.toLong() * bounds.outHeight / (sample * sample) > maxPixels) sample *= 2
      open()?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
      }
    }
  }

/**
 * L'immagine del visore ([draw]) col disegno e il tasto di «Leggi testo», e la lettura quando la pagina è ferma.
 *
 * R4 (W4 sol 7): con Testo attivo, e la foto alla misura dello schermo, le righe in basso di una schermata alta quanto il
 * telefono finivano dietro l'azione rapida e «Testo». Allora la foto **fa posto ai comandi**: si rimpicciolisce dall'alto
 * quanto basta perché l'ultima riga riconosciuta stia sopra la loro fila ([LiveTextRoom]), e torna com'era spegnendo Testo
 * attivo. Lo muove il tocco sul tasto (dito nitido: nessuna sfocatura), con una molla; col movimento ridotto subito. Una
 * foto ingrandita resta com'è: lì le righe si portano dove si vuole col dito.
 */
@Composable
internal fun LiveTextImage(key: String, aspect: Float, draw: @Composable () -> Unit, load: suspend (Context) -> Bitmap?) {
  val context = LocalContext.current
  val state = remember(key) { FluidLiveTextState(aspect).also { s -> FluidLiveText.cached(key)?.let(s::show) } }
  val active = currentFluidViewerPageActive()
  LaunchedEffect(key, active) {
    if (!active || state.status == FluidLiveTextStatus.Ready) return@LaunchedEffect
    delay(FluidLiveText.SettleMillis)
    // Una foto: se ci si vede un foglio storto, si legge raddrizzato (F8.17d, «scansiona, poi leggi»).
    state.read { FluidLiveText.read(context, key, findSheet = true) { load(context) } }
  }
  val density = LocalDensity.current
  val room = remember(state) { LiveTextRoom() }
  val zoom = currentFluidViewerZoom()
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val target by remember(state, room, zoom, density) {
    derivedStateOf { room.scaleFor(state, zoom?.scale ?: 1f, with(density) { RoomMargin.toPx() }) }
  }
  val scale = remember(state) { Animatable(1f) }
  LaunchedEffect(scale, target, reduced) {
    // La scala la legge anche il disegno di sopra (maniglie e menu della stessa misura): si scrive qui, non nel disegno.
    if (reduced) scale.snapTo(target)
    else scale.animateTo(target, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { state.room = value }
    state.room = scale.value
  }
  // Il riquadro della pagina si misura fuori dalla scala (nella scatola di fuori): la scala non torna nella sua misura.
  Box(Modifier.fillMaxSize().onGloballyPositioned { c -> c.boundsInWindow().let { if (room.page != it) room.page = it } }) {
    Box(Modifier.fillMaxSize().graphicsLayer {
      val s = scale.value
      scaleX = s
      scaleY = s
      transformOrigin = TransformOrigin(0.5f, 0f)
    }) {
      draw()
      FluidLiveTextOverlay(state)
    }
  }
  FluidViewerPageAccessory {
    FluidLiveTextControls(state, Modifier.onGloballyPositioned { c ->
      val top = c.boundsInWindow().top
      if (room.controlsTop != top) room.controlsTop = top
    })
  }
}

/** Lo spazio fra l'ultima riga e la fila dei comandi quando la foto fa posto: 8 dp. A occhio, 27/11/2026. */
private val RoomMargin = 8.dp

/** Quanto la foto può rimpicciolirsi per far posto ai comandi: fino all'80%. Più in là si ingrandisce col dito. */
private const val RoomMinScale = 0.8f

/** Dove stanno sullo schermo la pagina (senza la scala) e la fila dei comandi: le scrivono le loro misure. */
@Stable
internal class LiveTextRoom {
  var page: Rect? by mutableStateOf(null)
  var controlsTop: Float by mutableFloatStateOf(Float.NaN)

  /**
   * La scala della foto: 1 se Testo attivo è spento, se la foto è ingrandita o se l'ultima riga sta già sopra i comandi;
   * se no quella che porta il fondo dell'ultima riga [margin] sopra la fila (dall'alto della pagina), al più fino a
   * [RoomMinScale].
   */
  fun scaleFor(state: FluidLiveTextState, zoom: Float, margin: Float): Float {
    if (!state.active || zoom > 1.01f) return 1f
    val lowest = state.text?.lines?.maxOfOrNull { it.quad.bounds.bottom } ?: return 1f
    val p = page ?: return 1f
    val top = controlsTop
    if (top.isNaN() || p.height <= 0f || lowest <= 0f) return 1f
    val limit = top - margin
    if (p.top + lowest * p.height <= limit) return 1f
    return ((limit - p.top) / (lowest * p.height)).coerceIn(RoomMinScale, 1f)
  }
}

/**
 * Le pagine di un documento con «Leggi testo»: la stessa sorgente (conteggio, misure, resa) più il disegno sopra ogni
 * pagina e la ricerca nelle parole trovate. Una pagina si legge quando è in vista e ferma; la ricerca legge anche le
 * pagine non ancora lette, fino a [SearchPages].
 */
internal open class LiveTextPages(private val pages: FluidPageSource, private val key: String) : FluidPageSource,
  FluidPageOverlays, FluidPageTextSearch {
  /** F8.31 · Se la pagina [index] si legge con Tesseract: di serie tutte; un PDF col testo vero solo quelle scansite. */
  protected open suspend fun readsPage(index: Int): Boolean = true

  // Una mappa semplice: ogni stato è già osservabile, e la si riempie durante la composizione (niente scritture di stato).
  private val states = HashMap<Int, FluidLiveTextState>()
  /** La pagina che porta il tasto: la prima pagina in vista. */
  private val composed = mutableStateMapOf<Int, Boolean>()
  @Volatile private var context: Context? = null
  /** La modalità attiva vale per tutto il documento. */
  private val document = FluidLiveTextState(1f)

  override val count: Int get() = pages.count
  override val countFinal: Boolean get() = pages.countFinal
  override suspend fun size(index: Int): IntSize = pages.size(index)
  override suspend fun render(index: Int, target: IntSize) = pages.render(index, target)
  override suspend fun sheet(index: Int): FluidPageSheet = pages.sheet(index)

  private fun state(index: Int): FluidLiveTextState =
    states.getOrPut(index) { FluidLiveTextState().also { s -> s.parent = document; FluidLiveText.cached(pageKey(index))?.let(s::show) } }

  private fun pageKey(index: Int) = "$key#$index"

  private suspend fun read(context: Context, index: Int): FluidRecognizedText? = FluidLiveText.read(context, pageKey(index)) {
    val natural = pages.size(index)
    // La pagina a 2000 px sul lato lungo: circa 240 dpi su un A4, quanto basta a Tesseract.
    val scale = ReadLongSide.toFloat() / max(natural.width, natural.height).coerceAtLeast(1)
    val target = IntSize(max(1, (natural.width * scale).roundToInt()), max(1, (natural.height * scale).roundToInt()))
    pages.render(index, target).asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
  }

  @Composable
  override fun PageOverlay(index: Int, active: Boolean) {
    val ctx = LocalContext.current
    context = ctx.applicationContext
    val state = state(index)
    androidx.compose.runtime.DisposableEffect(index) {
      composed[index] = true
      onDispose { composed.remove(index) }
    }
    LaunchedEffect(index, active) {
      if (!active || state.status == FluidLiveTextStatus.Ready) return@LaunchedEffect
      delay(FluidLiveText.SettleMillis)
      state.read { read(ctx, index) }
    }
    FluidLiveTextOverlay(state)
    // Il tasto vale per tutto il documento (la modalità e la ricerca sono sue); il testo dei comandi è quello della
    // prima pagina in vista, che porta il tasto.
    val anchor = composed.keys.minOrNull()
    if (anchor == index) {
      val pageText = state.text
      LaunchedEffect(pageText) { if (pageText != null && !pageText.isEmpty) document.show(pageText) }
      FluidViewerPageAccessory { FluidLiveTextControls(document) }
    }
  }

  /**
   * R38 · E-125 · Le pagine già lette, da 1, per `FluidViewerFiles.ocrText`: il testo di quelle in vista o in memoria
   * ([FluidLiveText.cached]); `null` per le altre e per quelle col testo vero ([readsPage] falso), che dà il PDF.
   */
  internal fun recognized(): FluidPdfTextSource = object : FluidPdfTextSource {
    override val pageCount: Int get() = count
    override suspend fun pageText(page: Int): String? {
      val index = page - 1
      if (index !in 0 until count || !readsPage(index)) return null
      return (states[index]?.text ?: FluidLiveText.cached(pageKey(index)))?.text?.takeIf { it.isNotBlank() }
    }
  }

  override suspend fun searchPages(query: String): List<FluidViewerPageMatch> {
    val ctx = context ?: return emptyList()
    val out = ArrayList<FluidViewerPageMatch>()
    for (index in 0 until minOf(count, SearchPages)) {
      if (!readsPage(index)) continue
      val text = FluidLiveText.cached(pageKey(index)) ?: read(ctx, index)?.also { t -> states[index]?.show(t) } ?: continue
      for (m in text.search(query)) {
        val rects = spanRects(text, m.first, m.last, androidx.compose.ui.geometry.Size(1f, 1f))
        out += FluidViewerPageMatch(index, rects)
      }
    }
    return out
  }

  companion object {
    const val ReadLongSide = 2000
    /** Quante pagine legge al più la ricerca: 40. Un PDF scansito di 300 pagine si cerca nelle prime 40 (limite scritto nella scheda). */
    const val SearchPages = 40
  }
}

/**
 * F8.31 · Un PDF col testo vero (`engine-viewer-pdf`) con «Leggi testo» per le sole pagine scansite: le capacità del
 * documento passano attraverso l'involucro (la password, l'indice, i collegamenti, il testo), la ricerca è quella del
 * documento più quella delle parole riconosciute nelle pagine senza testo, e il disegno e il tasto di Testo attivo
 * compaiono solo su quelle pagine. Senza, l'involucro nascondeva le capacità (la trappola di `FluidPageNotes`).
 */
internal class LiveTextRichPages(private val document: FluidPageSource, key: String) : LiveTextPages(document, key),
  FluidPagePassword, FluidPageOutline, FluidPageLinks, FluidPageText {
  private val text = document as FluidPageText
  private val blank = java.util.concurrent.ConcurrentHashMap<Int, Boolean>()

  override val locked: Boolean get() = (document as? FluidPagePassword)?.locked ?: false
  /** R38 · E-127 · La trappola del piano: l'involucro inoltra anche `encrypted`, o l'app lo perderebbe con l'OCR. */
  override val encrypted: Boolean get() = (document as? FluidPagePassword)?.encrypted ?: false

  override suspend fun unlock(password: String): Boolean = (document as? FluidPagePassword)?.unlock(password) ?: true
  override suspend fun outline(): List<FluidPageOutlineItem> = (document as? FluidPageOutline)?.outline().orEmpty()
  override suspend fun links(index: Int): List<FluidPageLink> = (document as? FluidPageLinks)?.links(index).orEmpty()
  override suspend fun pageText(index: Int): FluidPageTextLayout = text.pageText(index)

  override suspend fun readsPage(index: Int): Boolean =
    blank[index] ?: (try { text.pageText(index).isBlank } catch (e: kotlinx.coroutines.CancellationException) { throw e }
      catch (_: Exception) { true }).also { blank[index] = it }

  @Composable
  override fun PageOverlay(index: Int, active: Boolean) {
    val scanned by androidx.compose.runtime.produceState<Boolean?>(blank[index], index) { value = readsPage(index) }
    if (scanned == true) super.PageOverlay(index, active)
  }

  override suspend fun searchPages(query: String): List<FluidViewerPageMatch> {
    val real = (document as? FluidPageTextSearch)?.searchPages(query).orEmpty()
    return (real + super.searchPages(query)).sortedBy { it.page }
  }
}

/** R38 · E-125 · La sola pagina di una foto letta con «Leggi testo», se è letta. */
internal class LiveTextImageText(private val key: String) : FluidPdfTextSource {
  override val pageCount: Int get() = 1
  override suspend fun pageText(page: Int): String? =
    if (page == 1) FluidLiveText.cached(key)?.text?.takeIf { it.isNotBlank() } else null
}
