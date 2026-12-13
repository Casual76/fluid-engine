package dev.antigravity.fluidengine.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Le schede dell'editor, come la barra in basso di Foto. Non un enum (la regola 3.11): domani «Filtri».
 */
class FluidEditorMode private constructor(val id: String) {
  override fun equals(other: Any?): Boolean = other is FluidEditorMode && other.id == id
  override fun hashCode(): Int = id.hashCode()
  override fun toString() = "FluidEditorMode($id)"

  companion object {
    /** «Regola»: la ruota delle regolazioni e il righello. */
    val Adjust = FluidEditorMode("adjust")
    /** «Ritaglia»: la cornice, le proporzioni, la rotazione e il raddrizzamento. */
    val Crop = FluidEditorMode("crop")
    /** «Seleziona»: pennello, selezione automatica dei bordi (se disponibile), inverti e cancella. */
    val Select = FluidEditorMode("select")

    internal fun of(id: String?) = when (id) {
      Crop.id -> Crop
      Select.id -> Select
      else -> Adjust
    }
  }
}

/**
 * Lo stato dell'editor: la ricetta di adesso ([edit]), la cronologia per annulla e ripristina, la scheda, la regolazione
 * scelta, il confronto. Si crea con [rememberFluidImageEditorState]; l'app lo tiene per tutta la modifica (sopravvive
 * alla rotazione dello schermo: la ricetta, la scheda e la regolazione si salvano, la cronologia no).
 *
 * **Durante un gesto** ([edit] cambia a ogni fotogramma: il righello, una maniglia, due dita) la cronologia non si
 * tocca; il passo si scrive quando il dito si alza. Cosi' «Annulla» torna al gesto prima, non al fotogramma prima.
 */
@Stable
class FluidImageEditorState internal constructor(
  /** La foto da modificare. */
  val source: FluidEditorSource,
  /**
   * La ricetta di **partenza** (di serie la foto com'e'): `hasChanges`, «Ripristina originale» e «Annulla» si misurano su
   * questa. Con `resume` ([rememberFluidImageEditorState]) l'editor si apre su un'altra ricetta e questa resta la partenza.
   */
  val initial: FluidImageEdit,
  restored: FluidImageEdit,
  private val appContext: Context,
  /** Vero per gli stati creati da [rememberFluidImageCropperState]. */
  val cropOnly: Boolean,
) {
  internal constructor(source: FluidEditorSource, initial: FluidImageEdit, restored: FluidImageEdit, appContext: Context) :
    this(source, initial, restored, appContext, cropOnly = false)

  private val history = FluidEditHistory(restored)
  private var historyVersion by mutableIntStateOf(0)
  private var gestureBase: FluidImageEdit? = null

  /** La ricetta di adesso, anche a meta' di un gesto. Letta nel disegno, non ricompone l'editor a ogni fotogramma. */
  var edit: FluidImageEdit by mutableStateOf(restored)
    private set

  private var currentMode by mutableStateOf(if (cropOnly) FluidEditorMode.Crop else FluidEditorMode.Adjust)

  /** La scheda di adesso. In uno stato di solo ritaglio resta [FluidEditorMode.Crop]. */
  var mode: FluidEditorMode
    get() = currentMode
    set(value) {
      if (!cropOnly) currentMode = value
    }

  /** La regolazione sotto il righello (quella al centro della ruota); null se al centro c'e' «Auto». */
  var selected: FluidAdjustment? by mutableStateOf<FluidAdjustment?>(FluidAdjustment.Exposure)

  /** Vero mentre il dito tiene premuta la foto: si vede l'originale. */
  var showingOriginal: Boolean by mutableStateOf(false)
    internal set

  /** Il confronto a tendina: a sinistra senza regolazioni, a destra con. */
  var splitCompare: Boolean by mutableStateOf(false)

  /** Vero mentre e' aperta la fila delle proporzioni (in «Ritaglia»). */
  var aspectPanel: Boolean by mutableStateOf(false)

  /** Vero mentre un dito muove qualcosa (il righello, la ruota, la cornice): l'anteprima e' quella veloce. */
  var interacting: Boolean by mutableStateOf(false)
    internal set

  internal var image: EditorImage? by mutableStateOf<EditorImage?>(null)

  /** Perche' la foto non si e' aperta, o null. L'editor mostra «Riprova» ([FluidImageEditorStrings.retry]). */
  var loadError: Throwable? by mutableStateOf<Throwable?>(null)
    internal set

  /** Quante volte si e' chiesta l'apertura: «Riprova» la richiede ([retryLoad]). */
  internal var loadAttempt: Int by mutableIntStateOf(0)
    private set

  /** Vero quando la foto e' pronta (l'anteprima e' caricata). */
  val isReady: Boolean get() = image != null

  /** Le misure vere della foto (dritta), o null finche' non e' pronta. */
  val sourceSize: Pair<Int, Int>? get() = image?.let { it.sourceWidth to it.sourceHeight }

  val canUndo: Boolean get() { historyVersion; return history.canUndo }
  val canRedo: Boolean get() { historyVersion; return history.canRedo }

  /** Vero se la ricetta e' diversa da quella di partenza: «Annulla» chiede conferma. */
  val hasChanges: Boolean get() = edit != initial

  /** Quante volte si e' girata a sinistra o specchiata la foto (per l'animazione). */
  internal var turnEvents by mutableIntStateOf(0)
  internal var lastTurnFlip = false

  // --- Le regolazioni --------------------------------------------------------------------------------------------

  /** Cambia [adjustment] durante un gesto (il righello): niente cronologia finche' non arriva [commit]. */
  fun setAdjustment(adjustment: FluidAdjustment, value: Float) {
    edit = edit.with(adjustment, value)
  }

  /** «Auto»: acceso aggiunge la proposta per questa foto, spento la toglie lasciando le modifiche a mano. */
  fun toggleAuto() {
    val img = image ?: return
    edit = edit.withAuto(if (edit.isAuto) null else img.auto)
    commit()
  }

  /** Scrive il passo nella cronologia (a gesto finito, o dopo un tasto). */
  fun commit() {
    gestureBase = null
    if (history.commit(edit)) historyVersion++
    invalidateSelectionIfGeometryChanged()
  }

  fun undo() {
    history.undo()?.let {
      edit = it
      historyVersion++
      invalidateSelectionIfGeometryChanged()
    }
  }

  fun redo() {
    history.redo()?.let {
      edit = it
      historyVersion++
      invalidateSelectionIfGeometryChanged()
    }
  }

  /** «Ripristina originale»: la foto com'era, come passo che si puo' annullare. */
  fun revertToOriginal() {
    edit = FluidImageEdit.Original
    commit()
  }

  // --- La geometria ------------------------------------------------------------------------------------------------

  private fun size(): Pair<Int, Int>? = image?.let { it.sourceWidth to it.sourceHeight }

  /** Gira a sinistra di 90°, come il tasto di Foto. */
  fun rotateLeft() {
    edit = edit.copy(geometry = edit.geometry.rotatedLeft())
    lastTurnFlip = false
    turnEvents++
    commit()
  }

  /** Lo specchio orizzontale. */
  fun flip() {
    edit = edit.copy(geometry = edit.geometry.flippedHorizontally())
    lastTurnFlip = true
    turnEvents++
    commit()
  }

  /** Blocca le proporzioni [aspect]: il ritaglio diventa il piu' grande con quelle proporzioni. */
  fun setAspect(aspect: FluidCropAspect) {
    val (sw, sh) = size() ?: return
    var g = edit.geometry.copy(aspect = aspect)
    val (ow, oh) = g.orientedSize(sw, sh)
    aspect.ratio(ow.toFloat() / oh)?.let { g = g.largestWithRatio(it, sw, sh) }
    edit = edit.copy(geometry = g)
    commit()
  }

  /** Gira le proporzioni scelte fra verticale e orizzontale (il tasto accanto alla fila di Foto). */
  fun setAspectPortrait(portrait: Boolean) {
    val (sw, sh) = size() ?: return
    val g = edit.geometry
    val (ow, oh) = g.orientedSize(sw, sh)
    val ratio = ow.toFloat() / oh
    if (g.aspect.isFreeform || g.aspect.width == g.aspect.height) return
    if (g.aspect.isPortrait(ratio) != portrait) {
      val turned = if (g.aspect.width < 0) FluidCropAspect.custom(oh, ow) else g.aspect.rotated()
      setAspect(turned)
    }
  }

  /** «Reimposta»: il ritaglio intero, dritto, senza rotazioni e senza specchio. */
  fun resetGeometry() {
    edit = edit.copy(geometry = FluidCropGeometry())
    commit()
  }

  /** Il raddrizzamento durante un gesto: il ritaglio si stringe dalla cornice di quando il gesto e' cominciato. */
  fun setStraighten(degrees: Float) {
    val (sw, sh) = size() ?: return
    val base = (gestureBase ?: edit.also { gestureBase = it }).geometry
    edit = edit.copy(geometry = base.copy(angle = degrees.coerceIn(-45f, 45f)).fitted(sw, sh))
  }

  internal fun setGeometryLive(geometry: FluidCropGeometry) {
    edit = edit.copy(geometry = geometry)
  }

  internal fun beginGesture() {
    interacting = true
  }

  internal fun endGesture() {
    interacting = false
    commit()
  }

  // --- Il risultato --------------------------------------------------------------------------------------------------

  /**
   * La foto modificata in memoria, col lato lungo al piu' [maxSide], per un'anteprima veloce (il passaggio al disegno di
   * `engine-ink` usa invece un file PNG nella cache: [export]). Fuori dal thread principale; la bitmap e' di chi chiama.
   */
  suspend fun render(maxSide: Int = 2048): Bitmap = FluidImageExport.render(appContext, source, edit, maxSide)

  /**
   * Salva la foto modificata a piena risoluzione in [target] (un file nuovo: l'originale non si tocca). La posizione GPS
   * dello scatto di serie resta, come Foto di iOS, e `keepLocation = false` la toglie (R3); un salvataggio che non riesce
   * lancia `IOException`.
   */
  suspend fun export(target: File, format: FluidImageExport.Format = FluidImageExport.Format.jpeg(),
    keepLocation: Boolean = FluidImageExport.KeepLocationByDefault): FluidImageExport.Result =
    FluidImageExport.export(appContext, source, edit, target, format, keepLocation = keepLocation)

  /** Lo stesso in un indirizzo aperto in scrittura (MediaStore, «Salva come»). */
  suspend fun export(target: Uri, format: FluidImageExport.Format = FluidImageExport.Format.jpeg(),
    keepLocation: Boolean = FluidImageExport.KeepLocationByDefault): FluidImageExport.Result =
    FluidImageExport.export(appContext, source, edit, target, format, keepLocation = keepLocation)

  // --- Selezione / maschera (R38 · P-34) -----------------------------------------------------------------------------

  internal val selectionLayer = EditorSelectionLayer()
  internal var selectionVersion by mutableIntStateOf(0)
    private set
  private var selectionGeometry: FluidCropGeometry = restored.geometry
  private val selectionMutex = Mutex()
  private var preparedSelectorKey: Triple<Int, FluidEditorSource, FluidCropGeometry>? = null

  /** Lo strumento attivo dentro «Seleziona» (pennello aggiungi/togli o tocca/escludi oggetto). */
  var selectionTool: FluidSelectionTool by mutableStateOf(FluidSelectionTool.BrushAdd)

  /** Raggio del pennello come frazione del lato corto della foto (`0.015..0.20`, di serie `0.06`). */
  var brushSize: Float by mutableFloatStateOf(EditorSelectionLayer.DefaultBrushFraction)

  /** Vero mentre `prepare` o `select` di [FluidSubjectSelector] sono in esecuzione. */
  var isSelectingSubject: Boolean by mutableStateOf(false)
    private set

  /** Vero mentre `prepare` di [FluidSubjectSelector] sta preparando la foto. */
  internal var isPreparingSubject: Boolean by mutableStateOf(false)
    private set

  /** Vero se è stato raggiunto il tetto massimo di tocchi (`20`) per la selezione automatica. */
  var subjectLimitReached: Boolean by mutableStateOf(false)
    private set

  /** Motivo dell'indisponibilità del selettore automatico (null se disponibile o non ancora provato). */
  var selectorUnavailableReason: FluidSubjectSelectorException.Reason? by mutableStateOf(null)
    private set

  /** Maschera di selezione corrente nelle coordinate della foto mostrata, o `null` se vuota. */
  val selectionMask: FluidSelectionMask?
    get() {
      selectionVersion
      return selectionLayer.currentMaskOrNull()
    }

  /** Vero se almeno un pixel è selezionato. */
  val hasSelection: Boolean
    get() {
      selectionVersion
      return selectionLayer.hasSelection
    }

  /** Origine della maschera corrente (`brush`, `auto` o `mixed` — convenzione P-32 § 3). */
  val selectionOrigin: String
    get() {
      selectionVersion
      return selectionLayer.origin
    }

  /** Tocchi positivi e negativi inviati al selettore automatico nella sessione corrente. */
  val subjectPoints: List<FluidSubjectPoint>
    get() {
      selectionVersion
      return selectionLayer.subjectPoints
    }

  /** Vero se esiste almeno un passo di selezione da annullare. */
  val canUndoSelection: Boolean
    get() {
      selectionVersion
      return selectionLayer.canUndo
    }

  /** Vero se esiste almeno un passo di selezione da ripristinare. */
  val canRedoSelection: Boolean
    get() {
      selectionVersion
      return selectionLayer.canRedo
    }

  private fun displaySizeForSelection(): Pair<Int, Int>? {
    val img = image ?: return null
    return edit.geometry.outputSize(img.sourceWidth, img.sourceHeight)
  }

  private fun invalidateSelectionIfGeometryChanged() {
    if (edit.geometry != selectionGeometry) {
      selectionGeometry = edit.geometry
      preparedSelectorKey = null
      selectionLayer.resetForGeometryChange()
      subjectLimitReached = false
      selectionVersion = selectionLayer.version
    }
  }

  internal fun beginSelectionStroke(nx: Float, ny: Float, add: Boolean, radiusFraction: Float = brushSize) {
    val (w, h) = displaySizeForSelection() ?: return
    selectionGeometry = edit.geometry
    selectionLayer.beginStroke(w, h, nx, ny, add, radiusFraction)
    selectionVersion = selectionLayer.version
  }

  internal fun continueSelectionStroke(nx: Float, ny: Float, add: Boolean, radiusFraction: Float = brushSize) {
    selectionLayer.continueStroke(nx, ny, add, radiusFraction)
    selectionVersion = selectionLayer.version
  }

  internal fun endSelectionStroke() {
    selectionLayer.endStroke()
    selectionVersion = selectionLayer.version
  }

  /** Applica un tratto manuale col pennello (punti normalizzati `0..1` sulla foto mostrata) come singolo passo annullabile. */
  fun paintSelectionStroke(
    points: List<Pair<Float, Float>>,
    add: Boolean = selectionTool != FluidSelectionTool.BrushSubtract,
    radiusFraction: Float = brushSize,
  ) {
    val (w, h) = displaySizeForSelection() ?: return
    selectionGeometry = edit.geometry
    selectionLayer.paintPolyline(w, h, points, add, radiusFraction)
    selectionVersion = selectionLayer.version
  }

  /** Inverte la maschera di selezione (passo annullabile). */
  fun invertSelection() {
    val (w, h) = displaySizeForSelection() ?: return
    selectionGeometry = edit.geometry
    selectionLayer.invert(w, h)
    selectionVersion = selectionLayer.version
  }

  /** Svuota la selezione e i tocchi automatici (passo annullabile). */
  fun clearSelection() {
    selectionLayer.clear()
    subjectLimitReached = false
    selectionVersion = selectionLayer.version
  }

  /** Annulla l'ultimo passo dello strumento «Seleziona». */
  fun undoSelection() {
    selectionLayer.undo()
    subjectLimitReached = selectionLayer.subjectPoints.size >= FluidSubjectSelector.MaxPoints
    selectionVersion = selectionLayer.version
  }

  /** Ripristina l'ultimo passo annullato dello strumento «Seleziona». */
  fun redoSelection() {
    selectionLayer.redo()
    subjectLimitReached = selectionLayer.subjectPoints.size >= FluidSubjectSelector.MaxPoints
    selectionVersion = selectionLayer.version
  }

  /**
   * Aggiunge un tocco positivo o negativo ([point], coordinate normalizzate `0..1` sulla foto mostrata)
   * usando [selector]. Prepara l'immagine una volta sola per geometria, rispetta il limite massimo di tocchi
   * (`selector.maxPoints`) e, se [selector] non è disponibile (modello mancante/rovinato/poca memoria),
   * ripiega sul pennello registrando [selectorUnavailableReason].
   */
  suspend fun tapSubject(point: FluidSubjectPoint, selector: FluidSubjectSelector) {
    val img = image ?: return
    val geometry = edit.geometry
    val (outW, outH) = geometry.outputSize(img.sourceWidth, img.sourceHeight)
    selectionMutex.withLock {
      val currentPoints = selectionLayer.subjectPoints
      if (!point.positive && currentPoints.isEmpty()) return
      if (currentPoints.size >= selector.maxPoints) {
        subjectLimitReached = true
        return
      }
      val key = Triple(System.identityHashCode(selector), source, geometry)
      isSelectingSubject = true
      try {
        if (preparedSelectorKey != key) {
          isPreparingSubject = true
          val displayed = displayedPreviewForSelection(img, geometry)
          try {
            withContext(Dispatchers.Default) { selector.prepare(displayed) }
          } finally {
            isPreparingSubject = false
            if (displayed !== img.preview) displayed.recycle()
          }
          preparedSelectorKey = key
        }
        val nextPoints = currentPoints + point.clamped()
        val mask = withContext(Dispatchers.Default) { selector.select(nextPoints) }
        selectionGeometry = geometry
        selectionLayer.applyAutoSelection(outW, outH, mask, nextPoints)
        selectorUnavailableReason = null
        subjectLimitReached = nextPoints.size >= selector.maxPoints
        selectionVersion = selectionLayer.version
      } catch (e: CancellationException) {
        throw e
      } catch (e: FluidSubjectSelectorException) {
        preparedSelectorKey = null
        selectorUnavailableReason = e.reason
        if (selectionTool.isTap) selectionTool = FluidSelectionTool.BrushAdd
      } catch (_: OutOfMemoryError) {
        preparedSelectorKey = null
        selectorUnavailableReason = FluidSubjectSelectorException.Reason.LowMemory
        if (selectionTool.isTap) selectionTool = FluidSelectionTool.BrushAdd
      } finally {
        isPreparingSubject = false
        isSelectingSubject = false
      }
    }
  }

  private fun displayedPreviewForSelection(img: EditorImage, geometry: FluidCropGeometry): Bitmap {
    if (geometry.isIdentity) return img.preview
    val (ow, oh) = geometry.outputSize(img.width, img.height)
    val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
    val m = geometry.sourceToOutput(img.width, img.height)
    Canvas(out).drawBitmap(
      img.preview,
      Matrix().apply { setValues(m.toMatrixValues()) },
      Paint(Paint.FILTER_BITMAP_FLAG),
    )
    return out
  }

  /**
   * Esporta la maschera di selezione corrente come PNG a 8 bit in scala di grigi (bianco ≥ 128 = selezionato)
   * nelle coordinate e nell'orientamento della foto mostrata (EXIF e geometria applicati).
   */
  suspend fun exportMask(
    target: File,
    maxPixels: Long = FluidImageExport.defaultMaxPixels(appContext),
  ): FluidImageExport.Result {
    val (w, h) = displaySizeForSelection() ?: (1 to 1)
    val mask = selectionLayer.currentMaskForExport(w, h)
    return FluidImageExport.exportMask(appContext, source, edit, mask, target, maxPixels)
  }

  /** Lo stesso in un indirizzo aperto in scrittura ([target]). */
  suspend fun exportMask(
    target: Uri,
    maxPixels: Long = FluidImageExport.defaultMaxPixels(appContext),
  ): FluidImageExport.Result {
    val (w, h) = displaySizeForSelection() ?: (1 to 1)
    val mask = selectionLayer.currentMaskForExport(w, h)
    return FluidImageExport.exportMask(appContext, source, edit, mask, target, maxPixels)
  }

  internal suspend fun load(maxSide: Int) {
    if (image != null) return
    try {
      image = withContext(Dispatchers.IO) {
        EditorImage.load(appContext, source, maxSide).also { img ->
          // Le cose che servono al primo fotogramma si preparano qui, non nel disegno.
          img.definition
          img.definitionBitmap
        }
      }
    } catch (e: CancellationException) {
      // R1: l'editor che esce mentre la foto si legge non e' un errore di apertura.
      throw e
    } catch (e: Exception) {
      loadError = e
    }
  }

  /** «Riprova» dopo un errore di apertura (il permesso tornato, il file arrivato): l'apertura riparte. */
  internal fun retryLoad() {
    if (loadError == null) return
    loadError = null
    loadAttempt++
  }

  internal fun restoreUi(mode: String?, selected: String?) {
    this.mode = FluidEditorMode.of(mode)
    this.selected = if (selected == AutoId) null else selected?.let { FluidAdjustment.byId(it) } ?: FluidAdjustment.Exposure
  }

  internal companion object {
    const val AutoId = "auto"
  }
}

/**
 * Lo stato di un editor per la foto [source], aperto con la ricetta [initial] (di serie la foto com'e'; una ricetta
 * salvata riapre la modifica). L'anteprima si carica fuori dal thread principale, col lato lungo grande quanto lo
 * schermo (al piu' [previewMaxSide]).
 *
 * Per **riaprire una modifica dov'era** (la ricetta salvata di una sessione di prima) usa la forma con `resume`: la firma
 * di prima non dice la differenza fra «da dove si parte» e «cosa si mostra».
 */
@Composable
fun rememberFluidImageEditorState(
  source: FluidEditorSource,
  initial: FluidImageEdit = FluidImageEdit.Original,
  previewMaxSide: Int = 0,
): FluidImageEditorState = rememberEditorState(source, initial, null, previewMaxSide, cropOnly = false)

/**
 * Lo stato di un editor per la foto [source] che **riparte da una ricetta** (R37, E-109): [initial] resta quello che
 * vuol dire per [FluidImageEditorState.hasChanges], «Ripristina originale» e «Annulla» (di serie la foto com'e'), mentre
 * [resume] e' la ricetta della sessione di prima, quella che l'editor mostra all'apertura.
 *
 * - `initial = FluidImageEdit.Original` e `resume = ricetta`: l'editor mostra la ricetta e `hasChanges` e' vero (la
 *   ricetta e' diversa dalla foto com'e'); «Ripristina originale» e poi «Annulla» chiude senza domanda; annullare il
 *   ripristino torna alla ricetta ripresa. La ripresa non e' un passo della cronologia.
 * - [resume] vale **solo alla prima composizione con quella [source]**: dopo una ricreazione (rotazione, cambio di tema,
 *   processo ucciso) vale lo stato salvato, cioe' il lavoro fatto nel frattempo. Una [source] nuova nello stesso posto
 *   riparte da [resume].
 * - [resume] nullo (di serie) e' la forma di prima: [initial] e' insieme la partenza e la ricetta mostrata.
 *
 * Chi chiama senza `resume` sceglie la firma di prima (`source, initial, previewMaxSide`), che resta com'era.
 */
@Composable
fun rememberFluidImageEditorState(
  source: FluidEditorSource,
  initial: FluidImageEdit = FluidImageEdit.Original,
  resume: FluidImageEdit? = null,
  previewMaxSide: Int = 0,
): FluidImageEditorState = rememberEditorState(source, initial, resume, previewMaxSide, cropOnly = false)

/**
 * Stato da passare a [FluidImageEditor] per mostrare solo il ritaglio. La ricetta iniziale e
 * quella restituita seguono lo stesso contratto dell'editor completo, compresa l'esportazione
 * in un file separato con [FluidImageEditorState.export].
 */
@Composable
fun rememberFluidImageCropperState(
  source: FluidEditorSource,
  initial: FluidImageEdit = FluidImageEdit.Original,
  previewMaxSide: Int = 0,
): FluidImageEditorState = rememberEditorState(source, initial, null, previewMaxSide, cropOnly = true)

/**
 * Il ritaglio che **riparte da una ricetta** (R37, E-109): lo stesso contratto di [rememberFluidImageEditorState] con
 * `resume`. [initial] e' la partenza per `hasChanges`, [resume] la ricetta della sessione di prima, che vale solo alla
 * prima composizione con quella [source] (dopo una ricreazione vale lo stato salvato).
 */
@Composable
fun rememberFluidImageCropperState(
  source: FluidEditorSource,
  initial: FluidImageEdit = FluidImageEdit.Original,
  resume: FluidImageEdit? = null,
  previewMaxSide: Int = 0,
): FluidImageEditorState = rememberEditorState(source, initial, resume, previewMaxSide, cropOnly = true)

@Composable
private fun rememberEditorState(
  source: FluidEditorSource,
  initial: FluidImageEdit,
  resume: FluidImageEdit?,
  previewMaxSide: Int,
  cropOnly: Boolean,
): FluidImageEditorState {
  val context = LocalContext.current.applicationContext
  val config = LocalConfiguration.current
  val density = LocalDensity.current.density
  val screen = max(config.screenWidthDp, config.screenHeightDp) * density
  val maxSide = if (previewMaxSide > 0) previewMaxSide else screen.roundToInt().coerceIn(1024, 2560)
  // R37 (E-109): da dove si riapre. `resume` e' la ricetta della sessione di prima; senza, e' `initial`. Vale solo quando
  // lo stato salvato non c'e' ancora (la prima composizione con questa sorgente): alla ricreazione il valore salvato torna
  // e vince, perche' dentro c'e' il lavoro fatto dopo.
  val seed = resume ?: initial
  // R1: la chiave e' la sorgente intera (l'indirizzo, o la bitmap stessa): prima era il solo indirizzo, null per ogni
  // bitmap, e una seconda bitmap nello stesso posto si apriva con la ricetta della prima. Alla ricreazione il valore
  // salvato torna comunque (le chiavi non si salvano).
  var saved by rememberSaveable(source) { mutableStateOf(seed.encode()) }
  var savedMode by rememberSaveable(source) { mutableStateOf(FluidEditorMode.Adjust.id) }
  var savedSelected by rememberSaveable(source) { mutableStateOf(FluidAdjustment.Exposure.id) }
  val state = remember(source) {
    // Il testo scrive 5 decimali: se non e' cambiato niente dall'apertura si usa la ricetta data, non quella riletta, cosi'
    // `edit` e `hasChanges` dicono la verita' anche per una ricetta con numeri lunghi.
    val restored = if (saved == seed.encode()) seed else FluidImageEdit.decode(saved) ?: seed
    FluidImageEditorState(source, initial, restored, context, cropOnly).also {
      it.restoreUi(savedMode, savedSelected)
    }
  }
  LaunchedEffect(state, state.loadAttempt) { state.load(maxSide) }
  // Quello che sopravvive alla ricreazione si scrive a ogni passo, non a ogni fotogramma.
  LaunchedEffect(state) {
    androidx.compose.runtime.snapshotFlow { Triple(if (state.interacting) null else state.edit, state.mode.id, state.selected?.id) }
      .collect { (e, m, s) ->
        if (e != null) saved = e.encode()
        savedMode = m
        savedSelected = s ?: FluidImageEditorState.AutoId
      }
  }
  return state
}
