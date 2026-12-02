/*
 * engine-scan (4.0, F8.17): lo scanner a tutto schermo, come `VNDocumentCameraViewController` di VisionKit: la
 * fotocamera di vetro, la revisione con la fila delle pagine e il ritaglio. Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluidphysics.FluidMorphMenuHost
import dev.antigravity.fluidengine.ui.fluidphysics.LocalFluidMorphMenuState
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidMorphMenuState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler

/**
 * Le parole dello scanner. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese
 * ([of]). `FluidScanStrings()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidScanStrings(
  val cancel: String = "Annulla",
  val save: String = "Salva",
  val saveCount: (Int) -> String = { n -> "Salva ($n)" },
  val shutter: String = "Scatta",
  val auto: String = "Automatico",
  val manual: String = "Manuale",
  val autoDescription: String = "Scatto automatico",
  val torch: String = "Flash",
  val torchOn: String = "Accendi la torcia",
  val torchOff: String = "Spegni la torcia",
  val filter: String = "Filtri",
  val filterNames: (FluidScanFilter) -> String = { f ->
    when (f) {
      FluidScanFilter.Grayscale -> "Scala di grigi"
      FluidScanFilter.BlackAndWhite -> "Bianco e nero"
      FluidScanFilter.Photo -> "Foto"
      else -> "Documento"
    }
  },
  val hintFind: String = "Inquadra un documento",
  val hintCloser: String = "Avvicinati",
  val hintSteady: String = "Tieni fermo",
  val hintCapturing: String = "Scansione…",
  val pages: (Int) -> String = { n -> if (n == 1) "1 pagina" else "$n pagine" },
  val openPages: String = "Rivedi le pagine",
  val pageOf: (Int, Int) -> String = { i, n -> "$i di $n" },
  val page: (Int, Int) -> String = { i, n -> "Pagina $i di $n" },
  val back: String = "Torna alla fotocamera",
  val crop: String = "Ritaglia",
  val rotate: String = "Ruota",
  val retake: String = "Riprendi",
  val delete: String = "Elimina",
  val done: String = "Fine",
  val reset: String = "Rileva i bordi",
  val wholePhoto: String = "Tutta la foto",
  val corners: List<String> = listOf("Angolo in alto a sinistra", "Angolo in alto a destra", "Angolo in basso a destra", "Angolo in basso a sinistra"),
  val moveLeft: String = "Sposta a sinistra",
  val moveRight: String = "Sposta a destra",
  val moveUp: String = "Sposta in alto",
  val moveDown: String = "Sposta in basso",
  val discardTitle: (Int) -> String = { n -> if (n == 1) "Eliminare la scansione?" else "Eliminare le $n scansioni?" },
  val discard: String = "Elimina",
  val keepScanning: String = "Continua a scansionare",
  val permissionTitle: String = "Per scansionare serve la fotocamera",
  val permissionAction: String = "Consenti la fotocamera",
  val unavailable: String = "La fotocamera non è disponibile",
  val saving: String = "Salvataggio…",
  val pageAdded: (Int) -> String = { n -> "Pagina $n scansionata" },
  val documentFound: String = "Documento trovato",
  // R1: gli avvisi che prima mancavano.
  /** Lo scatto non riuscito (la fotocamera che si chiude a metà): scritto sulla fotocamera e detto da TalkBack. */
  val captureFailed: String = "Scatto non riuscito, riprova",
  /** La fila piena ([FluidScanOptions.maxPages]): lo scatto non parte. */
  val pagesFull: (Int) -> String = { n ->
    if (n == 1) "Hai raggiunto il massimo di 1 pagina" else "Hai raggiunto il massimo di $n pagine"
  },
  /** Il titolo dell'avviso quando «Salva» non riesce. */
  val saveFailedTitle: String = "Non è stato possibile salvare",
  /** Il messaggio: le pagine che non si leggono (numeri da 1), o nessuna se il documento non si scrive (il disco pieno). */
  val saveFailed: (List<Int>) -> String = { pages ->
    when (pages.size) {
      0 -> "Il documento non si è scritto: libera un po' di spazio e riprova."
      1 -> "La pagina ${pages[0]} non si legge: rifalla con Riprendi o eliminala."
      else -> "Le pagine ${pages.joinToString(", ")} non si leggono: rifalle con Riprendi o eliminale."
    }
  },
  val ok: String = "OK",
  /** Nella revisione, al posto della pagina che non si è potuta pulire. */
  val pageFailed: String = "Pagina non leggibile",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidScanStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidScanStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidScanStrings = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese: quelle dello scanner di VisionKit in inglese dove ci sono. */
    fun english(): FluidScanStrings = FluidScanStrings(
      cancel = "Cancel",
      save = "Save",
      saveCount = { n -> "Save ($n)" },
      shutter = "Take photo",
      auto = "Auto",
      manual = "Manual",
      autoDescription = "Automatic capture",
      torch = "Flash",
      torchOn = "Turn on flashlight",
      torchOff = "Turn off flashlight",
      filter = "Filters",
      filterNames = { f ->
        when (f) {
          FluidScanFilter.Grayscale -> "Grayscale"
          FluidScanFilter.BlackAndWhite -> "Black & White"
          FluidScanFilter.Photo -> "Photo"
          else -> "Document"
        }
      },
      hintFind = "Position the document in view",
      hintCloser = "Move closer",
      hintSteady = "Hold steady",
      hintCapturing = "Scanning…",
      pages = { n -> if (n == 1) "1 page" else "$n pages" },
      openPages = "Review pages",
      pageOf = { i, n -> "$i of $n" },
      page = { i, n -> "Page $i of $n" },
      back = "Back to camera",
      crop = "Crop",
      rotate = "Rotate",
      retake = "Retake",
      delete = "Delete",
      done = "Done",
      reset = "Detect edges",
      wholePhoto = "Whole photo",
      corners = listOf("Top left corner", "Top right corner", "Bottom right corner", "Bottom left corner"),
      moveLeft = "Move left",
      moveRight = "Move right",
      moveUp = "Move up",
      moveDown = "Move down",
      discardTitle = { n -> if (n == 1) "Discard the scan?" else "Discard $n scans?" },
      discard = "Discard",
      keepScanning = "Keep scanning",
      permissionTitle = "Scanning needs the camera",
      permissionAction = "Allow camera",
      unavailable = "The camera isn't available",
      saving = "Saving…",
      pageAdded = { n -> "Page $n scanned" },
      documentFound = "Document found",
      captureFailed = "Couldn't take the photo, try again",
      pagesFull = { n -> if (n == 1) "You've reached the limit of 1 page" else "You've reached the limit of $n pages" },
      saveFailedTitle = "Couldn't save",
      saveFailed = { pages ->
        when (pages.size) {
          0 -> "The document couldn't be written: free up some space and try again."
          1 -> "Page ${pages[0]} can't be read: redo it with Retake or delete it."
          else -> "Pages ${pages.joinToString(", ")} can't be read: redo them with Retake or delete them."
        }
      },
      ok = "OK",
      pageFailed = "Page can't be read",
    )
  }
}

/** I tag dei test dello scanner. */
object FluidScanTags {
  const val Scanner = "fluidscan"
  const val Camera = "fluidscan:fotocamera"
  const val Shutter = "fluidscan:scatta"
  const val Save = "fluidscan:salva"
  const val Cancel = "fluidscan:annulla"
  const val Auto = "fluidscan:auto"
  const val Hint = "fluidscan:scritta"
  const val Thumbnail = "fluidscan:miniatura"
  const val Quad = "fluidscan:foglio"
  const val Review = "fluidscan:revisione"
  const val Strip = "fluidscan:fila"
  const val Crop = "fluidscan:ritaglia"
  const val Rotate = "fluidscan:ruota"
  const val Filter = "fluidscan:filtro"
  const val Delete = "fluidscan:elimina"
  const val Retake = "fluidscan:riprendi"
  const val CropEditor = "fluidscan:ritaglio"
  const val CropDone = "fluidscan:ritaglio:fine"

  fun stripPage(index: Int): String = "fluidscan:fila:$index"
  fun corner(index: Int): String = "fluidscan:angolo:$index"
  fun filter(filter: FluidScanFilter): String = "fluidscan:filtro:${filter.id}"
}

/** Dove sta lo scanner: la fotocamera, la revisione delle pagine, il ritaglio di una pagina. */
internal sealed interface ScanScreen {
  data object Camera : ScanScreen
  data class Review(val page: Int) : ScanScreen
  data class CropPage(val id: String, val returnTo: Int) : ScanScreen
  data class Retake(val id: String, val returnTo: Int) : ScanScreen
}

/**
 * Lo scanner di documenti a tutto schermo, come la scansione di Note e File di iOS (VisionKit):
 * - **la fotocamera di vetro**: il foglio trovato dal vivo, colorato; la scritta che guida («Inquadra un documento»,
 *   «Avvicinati», «Tieni fermo»); lo scatto da solo quando il foglio è fermo («Auto») o col tasto («Manuale»); la
 *   torcia e il filtro; la pagina raddrizzata che vola nella miniatura;
 * - **la revisione**: le pagine una per volta, la fila delle miniature da riordinare tenendo premuto, e Ritaglia,
 *   Ruota, Filtro, Riprendi, Elimina;
 * - **il ritaglio**: i quattro angoli da trascinare con la lente sotto il dito.
 *
 * «Salva» scrive la consegna ([FluidScanOptions.output]: il PDF, le immagini o tutte e due) e la passa a [onDone];
 * [onCancel] chiude senza (con le pagine già fatte chiede prima di buttarle). Le pagine restano in [state] finché l'app
 * non chiama [FluidScanState.clear].
 *
 * La fotocamera è [camera]: quella vera ([rememberFluidCameraXScanCamera]) o foto già scattate ([FluidStillScanCamera]).
 * Il movimento ridotto toglie il volo della pagina e il lampo dello scatto; TalkBack ha lo scatto, le pagine e gli
 * angoli come azioni.
 */
@Composable
fun FluidDocumentScanner(
  state: FluidScanState,
  camera: FluidScanCamera,
  onDone: (FluidScanResult) -> Unit,
  onCancel: () -> Unit,
  modifier: Modifier = Modifier,
  strings: FluidScanStrings = FluidScanStrings.of(fluidLanguage()),
  /** Vero per aprire sulla revisione della prima pagina se [state] ne ha già (una scansione ripresa). */
  openReview: Boolean = false,
) {
  var screen by rememberSaveable(stateSaver = ScanScreenSaver) {
    mutableStateOf<ScanScreen>(if (openReview && state.pages.isNotEmpty()) ScanScreen.Review(0) else ScanScreen.Camera)
  }
  var auto by rememberSaveable { mutableStateOf(state.options.autoCapture) }
  var filter by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<FluidScanFilter, String>({ it.id }, { FluidScanFilter.of(it) })) {
    mutableStateOf(state.options.filter)
  }
  var confirmDiscard by remember { mutableStateOf(false) }
  var saving by remember { mutableStateOf(false) }
  // R1: «Salva» che non riesce lo dice (le pagine che non si leggono, o nessuna se il documento non si scrive).
  var saveFailure by remember { mutableStateOf<List<Int>?>(null) }
  // R1: l'annuncio per TalkBack sta qui, non nella fotocamera: dopo «Riprendi» la fotocamera esce subito.
  var announce by remember { mutableStateOf("") }
  val scope = rememberCoroutineScope()
  val backdrop = rememberGlassBackdrop()
  val outerModal = LocalFluidGlassModalHostState.current
  val modal = outerModal ?: rememberFluidGlassModalHostState()
  val outerMenu = LocalFluidMorphMenuState.current
  val menu = outerMenu ?: rememberFluidMorphMenuState()
  val save: () -> Unit = {
    if (!saving && state.pages.isNotEmpty()) {
      saving = true
      scope.launch {
        val result = try {
          state.export()
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (e: Exception) {
          // R1: prima l'eccezione usciva dal lavoro e chiudeva l'app; ora lo scanner resta aperto e lo dice.
          saveFailure = (e as? ScanUnreadablePages)?.pages.orEmpty()
          null
        } finally {
          saving = false
        }
        if (result != null) onDone(result)
      }
    }
  }
  val cancel: () -> Unit = { if (state.pages.isEmpty()) onCancel() else confirmDiscard = true }
  CompositionLocalProvider(LocalFluidGlassModalHostState provides modal, LocalFluidMorphMenuState provides menu) {
    Box(modifier.fillMaxSize().background(Color.Black).testTag(FluidScanTags.Scanner)) {
      when (val s = screen) {
        ScanScreen.Camera, is ScanScreen.Retake -> {
          val retake = s as? ScanScreen.Retake
          FluidBackHandler { if (retake != null) screen = ScanScreen.Review(retake.returnTo) else cancel() }
          ScanCameraScreen(
            state = state, camera = camera, backdrop = backdrop, strings = strings,
            auto = auto, onAutoChange = { auto = it }, filter = filter,
            onFilterChange = { filter = it; state.setFilterForAll(it) },
            retaking = retake != null, saving = saving,
            onCaptured = { photo, quad ->
              // R1: l'esito vero: «Pagina 2 scansionata» per la pagina rifatta, non il totale; niente pagina annunciata
              // se la fila è piena.
              if (retake != null) {
                state.retake(retake.id, photo, quad)
                val at = state.pages.indexOfFirst { it.id == retake.id }
                screen = ScanScreen.Review(retake.returnTo)
                ScanCaptured(announce = if (at >= 0) strings.pageAdded(at + 1) else null)
              } else {
                val page = state.add(photo, quad)
                if (page == null) {
                  ScanCaptured(notice = if (state.pages.size >= state.options.maxPages) strings.pagesFull(state.options.maxPages) else null)
                } else {
                  if (page.filter != filter) state.setFilter(page.id, filter)
                  ScanCaptured(announce = strings.pageAdded(state.pages.indexOfFirst { it.id == page.id } + 1))
                }
              }
            },
            onAnnounce = { announce = it },
            onOpenPages = { if (state.pages.isNotEmpty()) screen = ScanScreen.Review(state.pages.lastIndex) },
            onSave = save, onCancel = { if (retake != null) screen = ScanScreen.Review(retake.returnTo) else cancel() },
          )
        }
        is ScanScreen.Review -> {
          FluidBackHandler { screen = ScanScreen.Camera }
          ScanReviewScreen(
            state = state, initial = s.page, backdrop = backdrop, strings = strings, saving = saving,
            onBack = { screen = ScanScreen.Camera },
            onSave = save,
            onCrop = { id, at -> screen = ScanScreen.CropPage(id, at) },
            onRetake = { id, at -> screen = ScanScreen.Retake(id, at) },
            onEmpty = { screen = ScanScreen.Camera },
            onPageChange = { screen = ScanScreen.Review(it) },
          )
        }
        is ScanScreen.CropPage -> {
          FluidBackHandler { screen = ScanScreen.Review(s.returnTo) }
          ScanCropScreen(
            state = state, id = s.id, backdrop = backdrop, strings = strings,
            onDone = { quad -> if (quad != null) state.setQuad(s.id, quad); screen = ScanScreen.Review(s.returnTo) },
          )
        }
      }
      FluidConfirmationDialog(
        visible = confirmDiscard,
        onDismissRequest = { confirmDiscard = false },
        title = strings.discardTitle(state.pages.size),
        actions = listOf(FluidAlertAction(strings.discard, {
          confirmDiscard = false
          state.clear()
          onCancel()
        }, FluidAlertAction.Emphasis.Destructive)),
        cancelLabel = strings.keepScanning,
      )
      FluidAlert(
        item = saveFailure,
        onDismissRequest = { saveFailure = null },
        title = { strings.saveFailedTitle },
        message = { pages -> strings.saveFailed(pages) },
        actions = { listOf(FluidAlertAction(strings.ok, { saveFailure = null }, FluidAlertAction.Emphasis.Preferred)) },
      )
      // Per TalkBack: «Pagina 3 scansionata», detto una volta.
      if (announce.isNotEmpty()) Text(announce, Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.Transparent)
      if (outerModal == null) FluidGlassModalHost(modal, backdrop)
      if (outerMenu == null) FluidMorphMenuHost(state = menu, backdrop = backdrop)
    }
  }
}

private val ScanScreenSaver = androidx.compose.runtime.saveable.Saver<ScanScreen, String>(
  save = { s ->
    when (s) {
      ScanScreen.Camera -> "c"
      is ScanScreen.Review -> "r:${s.page}"
      is ScanScreen.CropPage -> "k:${s.returnTo}:${s.id}"
      is ScanScreen.Retake -> "t:${s.returnTo}:${s.id}"
    }
  },
  restore = { text ->
    val f = text.split(':')
    when (f[0]) {
      "r" -> ScanScreen.Review(f[1].toInt())
      "k" -> ScanScreen.CropPage(f[2], f[1].toInt())
      "t" -> ScanScreen.Retake(f[2], f[1].toInt())
      else -> ScanScreen.Camera
    }
  },
)
