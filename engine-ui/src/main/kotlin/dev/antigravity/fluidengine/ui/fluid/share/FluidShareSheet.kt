package dev.antigravity.fluidengine.ui.fluid.share

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FileIcon
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentTransition
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidSheetPages
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidTransitionSource
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.fluidFileExtension
import dev.antigravity.fluidengine.ui.fluid.fluidFileGlyph
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.IosShare
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.Print
import dev.antigravity.fluidengine.ui.fluid.icons.QrCode
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.fluid.output.FluidPdfWriter
import dev.antigravity.fluidengine.ui.fluid.output.FluidPrint
import dev.antigravity.fluidengine.ui.fluid.output.fluidPdfDocument
import dev.antigravity.fluidengine.ui.fluid.output.rememberFluidPdfWriter
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

/**
 * Un'azione dell'app nel foglio, sopra quelle dell'engine (come «Aggiungi a Nota rapida» sopra «Copia» in iOS).
 * [dismisses] falso lascia il foglio aperto dopo il tocco.
 */
@Immutable
class FluidShareAction(
  val id: String,
  val title: String,
  val icon: ImageVector,
  val dismisses: Boolean = true,
  val onClick: (FluidShareItem) -> Unit,
)

/** Le azioni dell'engine da mostrare; tutte accese di serie. Ognuna si nasconde da sola dove non ha senso. */
@Immutable
data class FluidShareOptions(
  val copy: Boolean = true,
  val saveToFiles: Boolean = true,
  /** «Mostra come QR»: solo per un testo o un link, e solo con un [FluidQrEncoder] nella composizione (`engine-qr`). */
  val qr: Boolean = true,
  /** «Stampa»: per un'immagine, un PDF, un testo o un oggetto con [FluidShareItem.print]. */
  val print: Boolean = true,
  /** La fila delle app fidate in cima. */
  val apps: Boolean = true,
  /**
   * Le azioni dell'engine in lista, come in iOS 17 e 18. Di serie (falso) sono una fila di tasti tondi sotto le app,
   * come in iOS 26, e in lista restano le azioni dell'app e «Altre app…».
   */
  val actionsAsList: Boolean = false,
  /**
   * Il tetto della copia di un file dell'app fuori dalla cartella dell'engine ([FluidShareItem.localFiles]): oltre, il
   * foglio dice quanto pesa e quanto si puo' al posto delle azioni.
   */
  val copyLimitBytes: Long = FluidShareFiles.DefaultCopyLimitBytes,
)

/** Cosa e' successo nel foglio, per l'app che vuole saperlo (un contatore, un'analisi, un «Annulla»). */
sealed class FluidShareOutcome {
  class SentTo(val target: FluidShareTarget) : FluidShareOutcome()
  object Chooser : FluidShareOutcome()
  object Copied : FluidShareOutcome()
  class Saved(val uris: List<Uri>) : FluidShareOutcome()
  object Printed : FluidShareOutcome()
  object QrShown : FluidShareOutcome()
  class Action(val id: String) : FluidShareOutcome()
}

/**
 * Le parole del foglio. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese;
 * `FluidShareLabels()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidShareLabels(
  val copy: String = "Copia",
  val copied: String = "Copiato",
  val saveToFiles: String = "Salva in File",
  val saved: String = "Salvato",
  val saveFailed: String = "Non si è salvato",
  val showQr: String = "Mostra come QR",
  val print: String = "Stampa",
  val moreApps: String = "Altre app…",
  val more: String = "Altro",
  val close: String = "Chiudi",
  val done: String = "Fine",
  val qrHint: String = "Inquadralo con la fotocamera di un altro telefono.",
  val qrDescription: String = "Codice QR di %s",
  val previewOf: String = "Anteprima di %s",
  val text: String = "Testo",
  val image: String = "Immagine",
  val pdf: String = "Documento PDF",
  val video: String = "Video",
  val audio: String = "Audio",
  val file: String = "File",
  val photos: String = "%d foto",
  val items: String = "%d elementi",
  val chooserTitle: String = "Condividi",
  val options: String = "Opzioni",
  val preparingFile: String = "Preparo il file…",
  val fileMissing: String = "Il file non c'è più: forse è stato spostato o cancellato.",
  val fileUnreadable: String = "Il file non si legge, quindi non si può condividere.",
  /** Il peso e il tetto. */
  val fileTooLarge: String = "Il file è troppo grande da condividere da qui: %1\$s, al massimo %2\$s.",
  /** Il peso da copiare. */
  val fileNoSpace: String = "Non c'è abbastanza spazio libero per preparare il file (%1\$s).",
  /** R4 · «Salva in File» mentre scrive: intanto il foglio non si chiude. */
  val saving: String = "Salvo…",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidShareLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidShareLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidShareLabels = ByLanguage.of(language)

    fun english(): FluidShareLabels = FluidShareLabels(
      copy = "Copy", copied = "Copied", saveToFiles = "Save to Files", saved = "Saved", saveFailed = "Not saved",
      showQr = "Show as QR Code", print = "Print", moreApps = "More Apps…", more = "More", close = "Close", done = "Done",
      qrHint = "Scan it with another phone's camera.", qrDescription = "QR code for %s", previewOf = "Preview of %s",
      text = "Text", image = "Image", pdf = "PDF Document", video = "Video", audio = "Audio", file = "File",
      photos = "%d photos", items = "%d items", chooserTitle = "Share", options = "Options",
      preparingFile = "Preparing the file…", fileMissing = "The file is no longer there: it may have been moved or deleted.",
      fileUnreadable = "The file can't be read, so it can't be shared.",
      fileTooLarge = "The file is too large to share from here: %1\$s, at most %2\$s.",
      fileNoSpace = "There isn't enough free space to prepare the file (%1\$s).",
      saving = "Saving…",
    )
  }
}

/** I tag dei test e delle riprese. */
object FluidShareSheetTags {
  const val Sheet = "fluid-share:foglio"
  const val Header = "fluid-share:testata"
  const val Thumbnail = "fluid-share:miniatura"
  const val Close = "fluid-share:chiudi"
  const val Apps = "fluid-share:app"
  const val Copy = "fluid-share:copia"
  const val Save = "fluid-share:salva"
  const val Qr = "fluid-share:qr"
  const val QrCode = "fluid-share:codice"
  /** «Fine» sotto il QR. */
  const val QrDone = "fluid-share:qr-fine"
  const val Print = "fluid-share:stampa"
  const val MoreApps = "fluid-share:altre-app"
  const val Options = "fluid-share:opzioni"
  /** L'attesa della copia di un file dell'app. */
  const val Preparing = "fluid-share:preparo"
  /** Il messaggio di un file che non parte. */
  const val Problem = "fluid-share:problema"

  fun app(packageName: String): String = "fluid-share:app:$packageName"
  fun action(id: String): String = "fluid-share:azione:$id"
}

/**
 * [FluidShareSheet] con la sorgente di F8.10: **superato**, la sorgente è ignorata. Un foglio dal basso entra ed esce
 * sempre dal basso, qualunque tasto lo apra (M1, scelta di Alessio del 28/11/2026); si toglie in una versione dopo.
 */
@Deprecated(
  "Un foglio sale e scende sempre dal basso: la sorgente è ignorata. Togli `source`.",
  ReplaceWith(
    "FluidShareSheet(item, onDismissRequest, actions, options, trust, chooserActions, labels, copyOptions, onShared, people)",
  ),
)
@Composable
fun FluidShareSheet(
  item: FluidShareItem?,
  onDismissRequest: () -> Unit,
  @Suppress("UNUSED_PARAMETER") source: FluidTransitionSource?,
  actions: List<FluidShareAction> = emptyList(),
  options: FluidShareOptions = FluidShareOptions(),
  trust: FluidShareTrust = FluidShareTrust.SameSigner,
  chooserActions: List<FluidShareChooserAction> = emptyList(),
  labels: FluidShareLabels = LocalFluidLabels.current.viewer.share,
  copyOptions: FluidShareCopyOptions? = null,
  onShared: (FluidShareOutcome) -> Unit = {},
  people: (@Composable (item: FluidShareItem, dismiss: () -> Unit) -> Unit)? = null,
) = FluidShareSheet(item, onDismissRequest, actions, options, trust, chooserActions, labels, copyOptions, onShared, people)

/**
 * Il foglio di condivisione (4.0, F8.10, `foglio-condividi`): il foglio di vetro di iOS 26 (`ShareLink`,
 * `UIActivityViewController`) con la consegna di Android.
 *
 * - **In cima l'anteprima**: la miniatura (pronta in [FluidShareItem.preview] o preparata dal foglio dal primo Uri di
 *   un'immagine, che entra sfocata quando arriva: la cambia l'app, non il dito), il nome, il tipo e il peso, e la «x».
 * - **La fila delle app Pampa** installate e fidate ([FluidShareTargets], [trust]): le app che ricevono questo tipo e
 *   hanno la firma attesa, le ultime scelte in cima; in fondo «Altro» apre il foglio di Android.
 * - **Le azioni in lista**: quelle dell'app ([actions]), poi Copia, Salva in File, Mostra come QR, Stampa ([options]).
 * - **In fondo «Altre app…»**: il foglio di Android (`Intent.createChooser`, con [chooserActions] da Android 14).
 *
 * Il foglio e' un [FluidGlassSheet] a meta' e in cima, che sale e scende dal basso come ogni foglio, qualunque tasto lo
 * apra (M1, 28/11: il tasto Condividi resta al suo posto). La fila delle app scorre col dito ed e' sempre nitida. Ogni file parte col permesso di lettura
 * (`FLAG_GRANT_READ_URI_PERMISSION`); la propria app non compare mai fra le destinazioni.
 *
 * Un file dell'app fuori dalla cartella dell'engine ([FluidShareItem.localFiles], da [FluidShareItem.file] con un `File`)
 * si copia li' quando il foglio si apre ([FluidShareFiles.stage]), fuori dal thread principale: la miniatura e il corpo
 * mostrano l'attesa, e un file che non c'e', non si legge o pesa oltre [FluidShareOptions.copyLimitBytes] lo dice al posto
 * delle azioni, con «Chiudi». Nessun tocco lancia un'eccezione.
 *
 * Con [copyOptions] sotto il nome c'e' «Opzioni ›», che apre la pagina delle opzioni **dentro il foglio**
 * ([FluidSheetPages]): arriva da destra, si torna con indietro in alto, e confermata la copia nuova prende il posto
 * dell'oggetto (anteprima, riga sotto il nome, azioni). Il foglio non si chiude e non si riapre.
 *
 * @param item l'oggetto da condividere; null chiude il foglio. Perche' il foglio aperto resti aperto dopo una
 *   ricreazione dell'attivita', l'app lo tiene in uno stato salvato ([FluidShareItem.Saver], F8.29b): con un `remember`
 *   torna null e il foglio si chiude.
 * @param copyOptions le opzioni della copia ([FluidShareCopyOptions]); null per nessuna «Opzioni ›».
 * @param onShared cosa e' successo, dopo che e' successo.
 * @param people F10.6 · la fila delle persone in cima, sopra le app («I tuoi dispositivi» per primi, scelta Q1): la
 *   disegna `FluidPeopleRow` di `engine-account-ui` coi dati di Pampa Store. Riceve l'oggetto e il modo di chiudere il
 *   foglio dopo l'invio. Null: niente fila, come prima e come senza account (P1).
 * @param onBeforeExternalLaunch CV-03b · invocato esattamente prima di ogni lancio di Activity, selettore di sistema,
 *   picker documenti o anteprima di stampa esterna (mai all'apertura del foglio, copia, QR o opzioni in-app), così un'app
 *   con `FluidAppLock` può chiamare `allowLeaving()` solo al momento del vero passaggio verso l'esterno. R36 · **Senza
 *   valore di serie, di proposito** (come `largeTitleMaxLines` di `FluidScreen`): nessuna chiamata R35, per nome, per
 *   posizione o con la lambda in coda, arriva qui, e questa firma si sceglie solo scrivendolo. Sta prima di [people], così
 *   la lambda in coda resta [people] in tutte e due le firme; senza hook c'è l'altra firma, quella della R35.
 */
@Composable
fun FluidShareSheet(
  item: FluidShareItem?,
  onDismissRequest: () -> Unit,
  actions: List<FluidShareAction> = emptyList(),
  options: FluidShareOptions = FluidShareOptions(),
  trust: FluidShareTrust = FluidShareTrust.SameSigner,
  chooserActions: List<FluidShareChooserAction> = emptyList(),
  labels: FluidShareLabels = LocalFluidLabels.current.viewer.share,
  copyOptions: FluidShareCopyOptions? = null,
  onShared: (FluidShareOutcome) -> Unit = {},
  onBeforeExternalLaunch: () -> Unit,
  people: (@Composable (item: FluidShareItem, dismiss: () -> Unit) -> Unit)? = null,
) {
  // Letto qui, dove il foglio e' dichiarato: il corpo lo disegna l'host dei modali, alla radice, che non vede i
  // CompositionLocal della pagina (un ProvideFluidQr intorno alla sola pagina deve bastare).
  val encoder = LocalFluidQrEncoder.current
  // R2 · La copia confermata nelle opzioni si salva qui, dove il foglio e' dichiarato, e non nel contenuto: quello lo
  // compone l'host dei modali alla radice, e fino a F8.29 alla rotazione (o col processo ripristinato) ripartiva da zero,
  // cioe' dall'originale col GPS che la persona aveva appena tolto. Resta qui anche dopo F8.29: si azzera da se' a
  // un'apertura nuova, o con un altro oggetto.
  val memory = rememberSaveable(saver = FluidShareMemory.Saver) { FluidShareMemory() }
  val origin = remember(item) { item?.let(::fluidShareOrigin) }
  // F8.29b · Dopo una ricreazione il foglio torna intero o non torna. Se un file che mandava non c'e' piu' (la cache
  // svuotata da Android mentre l'app era dietro: l'uscita dell'engine, la copia confermata nelle opzioni, o il file
  // dell'app insieme alla sua copia), il foglio non si riapre a dire che manca, ne' con un Uri morto: resta chiuso e lo
  // dice all'app. Riaperto dal tasto, riparte da capo e rifa' cio' che serve. Una volta, alla prima composizione dopo
  // il ripristino: qualche `stat`, come [FluidShareItem.file] quando l'app costruisce l'oggetto.
  val declared = LocalContext.current
  val lost = remember(item) {
    item != null && memory.restored && memory.origin == origin &&
      (fluidShareLost(declared, item, memory.staged) || memory.copy?.let { fluidShareLost(declared, it.item, null) } == true)
  }
  SideEffect {
    memory.restored = false
    memory.follow(if (lost) null else origin)
  }
  if (lost) LaunchedEffect(item) { onDismissRequest() }
  // R4 · Mentre «Salva in File» scrive, niente chiude il foglio: ne' la «x», ne' il back, ne' il velo, ne' il dito (il
  // foglio torna su con la molla). Chiuso a meta', il file si finiva di scrivere lo stesso, ma nessuno diceva com'era
  // andata. Il foglio si chiude da se' dopo la spunta di «Salvato»; con un errore resta aperto e lo dice.
  // R6-C1 (`review/R6/w1/sol.md` 3): la scrittura e il suo esito stanno in una sessione dell'attivita' ([FluidShareSave]),
  // non piu' nella composizione: una ricreazione durante «Salvo…» non li perde.
  val save = rememberFluidShareSave()
  val dismiss: () -> Unit = { if (!save.saving) onDismissRequest() }
  FluidGlassSheet(
    item = item.takeUnless { lost },
    onDismissRequest = dismiss,
    detents = remember { setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large) },
    paneTitle = labels.chooserTitle,
  ) { shown ->
    val shownOrigin = remember(shown) { fluidShareOrigin(shown) }
    val mine = memory.origin == shownOrigin
    // La scelta da rispettare: quella confermata nelle opzioni o, se la scelta di partenza lascia a casa qualcosa, la
    // partenza stessa. Con una scelta da rispettare parte solo la sua copia verificata, mai l'oggetto dell'app.
    val required = memory.choice?.takeIf { mine } ?: copyOptions?.strictStart
    val kept = memory.copy?.takeIf { mine && required != null && memory.copyChoice == required }
    val current: FluidShareItem? = if (required == null) shown else kept?.item
    // R4 · La pagina «Opzioni» aperta e la scelta non ancora confermata si salvano qui come la copia confermata: dopo una
    // rotazione la pagina resta aperta e gli interruttori restano come li ha lasciati il dito.
    val pages = if (copyOptions != null && mine && memory.optionsOpen) listOf(SharePage.Share, SharePage.Options) else listOf(SharePage.Share)
    fun closeOptions() {
      memory.optionsOpen = false
      memory.draft = null
    }
    // Una scelta senza la sua copia (la partenza, o una copia troppo grande per lo stato salvato): si prepara adesso.
    val check = if (required != null && kept == null && copyOptions != null) {
      rememberFluidShareCheck(copyOptions, shownOrigin, required) { copy ->
        memory.origin = shownOrigin
        memory.copyChoice = required
        memory.copy = copy
      }
    } else {
      null
    }
    // Un file dell'app fuori dalla cartella dell'engine si copia li' adesso, fuori dal thread principale e col tetto
    // delle opzioni; l'esito vale solo per l'oggetto da cui e' partito.
    val context = LocalContext.current
    // F8.53 · I pesi nella Locale della lingua delle parole.
    val locale = fluidFormatLocale()
    // R4 · La copia fatta si ricorda col foglio: dopo una rotazione si riusa se i file sono ancora li', invece di ricopiare
    // da capo (un video, centinaia di MB) e lasciare la copia di prima orfana nella cache.
    val staging by produceState<Pair<FluidShareItem, FluidShareStaged>?>(null, current, options.copyLimitBytes) {
      val now = current
      if (now != null && now.needsCopy) {
        val outcome = FluidShareFiles.fluidStage(context, now, options.copyLimitBytes, keep = memory.staged)
        outcome.files?.let { memory.staged = it }
        value = now to outcome.staged
      }
    }
    val result = staging?.takeIf { it.first === current }?.second
    val ready = current?.let { now -> if (!now.needsCopy) now else (result as? FluidShareStaged.Ready)?.item }
    val copyLabels = copyOptions?.labels ?: FluidPrepareCopyLabels.of(fluidLanguage())
    val problem = when {
      // Una scelta da rispettare senza la copia e senza chi la prepara (l'app ha tolto le opzioni): non parte niente.
      current == null && check == null -> copyLabels.failed
      current == null -> check?.let { fluidShareCheckProblem(it, copyLabels) }
      result is FluidShareStaged.Failed -> fluidShareProblemText(result, labels, locale)
      else -> null
    }
    FluidSheetPages(
      pages = pages,
      onBack = ::closeOptions,
      modifier = Modifier.fillMaxWidth().weight(1f),
    ) { page ->
      when (page) {
        SharePage.Share -> Column(Modifier.fillMaxSize()) {
          ShareSheetBody(
            ready ?: current ?: shown, dismiss, actions, options, trust, chooserActions, labels, onShared, encoder,
            header = current ?: shown,
            onOptions = if (copyOptions != null) ({ if (!save.saving) memory.optionsOpen = true }) else null,
            copying = ready == null && problem == null,
            problem = problem,
            people = people,
            save = save,
            onBeforeExternalLaunch = onBeforeExternalLaunch,
          )
        }
        SharePage.Options -> if (copyOptions != null) {
          // La pagina riparte dalla scelta in corso, se c'e'; la copia gia' fatta vale solo per la scelta confermata.
          val start = memory.draft?.takeIf { mine } ?: required
          FluidShareOptionsPage(
            copyOptions = copyOptions,
            start = start,
            startCopy = kept?.takeIf { start == required },
            onBack = ::closeOptions,
            onConfirm = { confirmed, copy ->
              memory.origin = shownOrigin
              memory.choice = confirmed
              memory.copyChoice = confirmed
              memory.copy = copy
              closeOptions()
            },
            onChoice = { memory.draft = it },
          )
        }
      }
    }
  }
}

/**
 * [FluidShareSheet] senza l'hook dei lanci esterni: la firma della R35, intera e visibile (anche nel bytecode), per le
 * chiamate per nome, per posizione e con la lambda in coda, che resta [people]. Per sapere quando il foglio sta per
 * lasciare l'app (`FluidAppLock`), l'altra firma con `onBeforeExternalLaunch`.
 */
@Composable
fun FluidShareSheet(
  item: FluidShareItem?,
  onDismissRequest: () -> Unit,
  actions: List<FluidShareAction> = emptyList(),
  options: FluidShareOptions = FluidShareOptions(),
  trust: FluidShareTrust = FluidShareTrust.SameSigner,
  chooserActions: List<FluidShareChooserAction> = emptyList(),
  labels: FluidShareLabels = LocalFluidLabels.current.viewer.share,
  copyOptions: FluidShareCopyOptions? = null,
  onShared: (FluidShareOutcome) -> Unit = {},
  people: (@Composable (item: FluidShareItem, dismiss: () -> Unit) -> Unit)? = null,
) = FluidShareSheet(
  item = item,
  onDismissRequest = onDismissRequest,
  actions = actions,
  options = options,
  trust = trust,
  chooserActions = chooserActions,
  labels = labels,
  copyOptions = copyOptions,
  onShared = onShared,
  onBeforeExternalLaunch = {},
  people = people,
)

/**
 * Cio' che il foglio ricorda dell'oggetto aperto, salvato col foglio (R2): la scelta confermata nelle opzioni e la copia
 * verificata, per l'oggetto dell'app di [origin]. Sopravvive alla rotazione e al processo ucciso; un'apertura nuova o un
 * altro oggetto la dimenticano. La copia si salva senza l'anteprima e senza il documento da stampare (non stanno in un
 * `Bundle`): la miniatura si rilegge dal file. Una copia col testo troppo lungo per lo stato salvato non si salva, e al
 * ritorno il foglio la rifa' dalla scelta, con l'attesa e la verifica: l'originale non torna mai. Lo stesso per una copia
 * col documento da stampare: salvata senza, dopo la rotazione «Stampa» sparirebbe (R4).
 *
 * R4 · In piu': i file gia' copiati nella cartella dell'engine ([staged]), la pagina «Opzioni» aperta ([optionsOpen]) e la
 * scelta non ancora confermata ([draft]).
 */
@Stable
internal class FluidShareMemory {
  var open by mutableStateOf(false)
  var origin by mutableStateOf<String?>(null)
  var choice by mutableStateOf<FluidCopyChoice?>(null)
  var copyChoice by mutableStateOf<FluidCopyChoice?>(null)
  var copy by mutableStateOf<FluidPreparedCopy?>(null)
  var staged by mutableStateOf<FluidShareStagedFiles?>(null)
  var optionsOpen by mutableStateOf(false)
  var draft by mutableStateOf<FluidCopyChoice?>(null)

  /**
   * F8.29b · Vero da quando lo stato di un foglio aperto torna dal `Bundle` fino alla prima composizione dopo: li' il
   * foglio guarda se i suoi file ci sono ancora. Non e' uno stato di Compose e non si salva.
   */
  var restored: Boolean = false

  /** L'oggetto dell'app di adesso ([origin] null: il foglio si chiude, e la copia resta per l'uscita). */
  fun follow(origin: String?) {
    if (origin == null) {
      open = false
      return
    }
    if (!open || origin != this.origin) {
      open = true
      this.origin = origin
      choice = null
      copyChoice = null
      copy = null
      staged = null
      optionsOpen = false
      draft = null
    }
  }

  companion object {
    val Saver: Saver<FluidShareMemory, Any> = Saver(
      save = { memory ->
        if (!memory.open) {
          arrayListOf<Any?>(false)
        } else {
          val copy = memory.copy?.let(::fluidSaveCopy)
          arrayListOf(
            true,
            memory.origin,
            memory.choice?.let(::fluidSaveChoice),
            memory.copyChoice?.takeIf { copy != null }?.let(::fluidSaveChoice),
            copy,
            memory.staged?.save(),
            memory.optionsOpen,
            memory.draft?.let(::fluidSaveChoice),
          )
        }
      },
      restore = { saved ->
        val list = saved as List<*>
        FluidShareMemory().apply {
          open = list[0] as Boolean
          if (open) {
            origin = list[1] as String?
            choice = fluidRestoreChoice(list[2])
            copyChoice = fluidRestoreChoice(list[3])
            copy = fluidRestoreCopy(list[4])
            staged = FluidShareStagedFiles.restore(list.getOrNull(5))
            optionsOpen = list.getOrNull(6) as? Boolean ?: false
            draft = fluidRestoreChoice(list.getOrNull(7))
            restored = true
          }
        }
      },
    )
  }
}

/**
 * R6-C1 (`review/R6/w1/sol.md` 3) · «Salva in File» del foglio: la scrittura e il suo esito, fuori dalla composizione.
 * Dentro un'attivita' vive nel suo `ViewModelStore` ([FluidShareSaveSession], con la chiave del foglio), come gli arrivi di
 * R5-C2: una ricreazione durante «Salvo…» (una rotazione in un'app senza `configChanges`, il tema, la lingua) non la
 * interrompe, il foglio rifatto dice ancora «Salvo…» e non lascia salvare di nuovo, e quando la scrittura finisce riceve la
 * spunta o l'errore una volta sola. Prima la scrittura stava nello scope della composizione e «Salvo…» in un `remember`:
 * la copia gia' partita finiva di scrivere, ma il foglio rifatto non riceveva ne' la spunta ne' l'errore. Senza un
 * `ViewModelStoreOwner` (una prova, un'anteprima) il lavoro sta nello scope della composizione, come prima.
 *
 * Si scrive e si legge dal thread principale.
 */
@Stable
internal class FluidShareSave(private val scope: CoroutineScope) {
  /** L'apertura del foglio che ha chiesto la scrittura: l'esito vale solo per lei (un'apertura nuova riparte da capo). */
  var opening by mutableStateOf<String?>(null)
    private set

  /** Una scrittura in corso: niente chiude il foglio e le altre azioni non rispondono (R4). */
  var saving by mutableStateOf(false)
    private set

  /** L'esito dell'ultima scrittura; null finche' non c'e'. */
  var outcome by mutableStateOf<FluidShareSaveOutcome?>(null)
    private set

  /** L'esito e' gia' arrivato all'app (`onShared`) e al dito: una composizione rifatta non lo ripete. */
  var heard: Boolean = false

  /** Scrive con [write] su `Dispatchers.IO`, per l'apertura [opening]. Una scrittura alla volta. */
  fun start(opening: String, write: suspend () -> FluidShareSaveOutcome) {
    if (saving) return
    this.opening = opening
    outcome = null
    heard = false
    saving = true
    scope.launch {
      try {
        outcome = try {
          withContext(Dispatchers.IO) { write() }
        } catch (c: CancellationException) {
          throw c
        } catch (_: Exception) {
          FluidShareSaveOutcome(emptyList(), ok = false)
        }
      } finally {
        saving = false
      }
    }
  }
}

/** R6-C1 · Com'e' andato «Salva in File»: i documenti scritti, e se sono tutti quelli chiesti. */
@Immutable
internal data class FluidShareSaveOutcome(val uris: List<Uri>, val ok: Boolean)

/** R6-C1 · La sessione di «Salva in File» di un foglio, nel `ViewModelStore` dell'attivita': una ricreazione la tiene. */
internal class FluidShareSaveSession : ViewModel() {
  val save = FluidShareSave(viewModelScope)
}

/** La sessione di «Salva in File» del foglio dichiarato qui (R6-C1). */
@Composable
internal fun rememberFluidShareSave(): FluidShareSave {
  val key = rememberSaveable { UUID.randomUUID().toString() }
  val owner = LocalViewModelStoreOwner.current
  if (owner != null) {
    return viewModel(viewModelStoreOwner = owner, key = "fluid-share-save:$key") { FluidShareSaveSession() }.save
  }
  val scope = rememberCoroutineScope()
  return remember(scope) { FluidShareSave(scope) }
}

/** Il testo piu' lungo che una copia porta nello stato salvato: 20 000 caratteri (40 KB nel `Bundle`). A occhio. */
internal const val FluidShareSavedTextChars: Int = 20_000

/**
 * L'impronta dell'oggetto dell'app, per riconoscerlo dopo una rotazione: il titolo, il tipo, il testo, gli Uri e i file
 * (non l'anteprima ne' il peso, che l'app puo' ricalcolare). SHA-256, cosi' un testo lungo non pesa nello stato salvato.
 */
internal fun fluidShareOrigin(item: FluidShareItem): String {
  val digest = java.security.MessageDigest.getInstance("SHA-256")
  fun add(text: String?) {
    digest.update((text ?: "\u0000").toByteArray(Charsets.UTF_8))
    digest.update(0x1f)
  }
  add(item.title)
  add(item.mimeType)
  add(item.text)
  item.uris.forEach { add(it.toString()) }
  add("|")
  item.localFiles.forEach { add(it.path) }
  return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Una copia nel `Bundle`: solo stringhe, numeri e liste. Null se il testo e' troppo lungo per lo stato salvato (R4: tutto
 * il testo della copia, non solo `text`), o se la copia ha il documento da stampare, che in un `Bundle` non sta.
 */
internal fun fluidSaveCopy(copy: FluidPreparedCopy): ArrayList<Any?>? {
  val item = copy.item
  if (item.print != null) return null
  val chars = listOfNotNull(item.title, item.mimeType, item.text, item.subject, item.fileName, item.detail).sumOf { it.length } +
    item.uris.sumOf { it.toString().length } + item.localFiles.sumOf { it.path.length } +
    copy.checks.sumOf { it.label.length + it.value.length + (it.option?.length ?: 0) }
  if (chars > FluidShareSavedTextChars) return null
  return arrayListOf(
    item.title, item.mimeType, ArrayList(item.uris.map { it.toString() }), item.text, item.subject, item.sizeBytes,
    item.fileName, item.detail, ArrayList(item.localFiles.map { it.path }),
    ArrayList(copy.checks.map { arrayListOf(it.label, it.value, it.passed, it.option) }),
    // Una copia delicata resta delicata dopo la rotazione: «Copia» segna ancora il clip.
    item.sensitive,
  )
}

/** Il contrario di [fluidSaveCopy]. */
internal fun fluidRestoreCopy(saved: Any?): FluidPreparedCopy? {
  val list = saved as? List<*> ?: return null
  val item = FluidShareItem(
    title = list[0] as String,
    mimeType = list[1] as String,
    uris = (list[2] as List<*>).map { Uri.parse(it as String) },
    text = list[3] as String?,
    subject = list[4] as String?,
    sizeBytes = list[5] as Long?,
    fileName = list[6] as String?,
    detail = list[7] as String?,
    localFiles = (list[8] as List<*>).map { java.io.File(it as String) },
    sensitive = list.getOrNull(10) as? Boolean ?: false,
  )
  val checks = (list[9] as List<*>).map { entry ->
    val c = entry as List<*>
    FluidCopyCheck(c[0] as String, c[1] as String, c[2] as Boolean, c[3] as String?)
  }
  return FluidPreparedCopy(item, checks)
}

/**
 * La copia di [choice] preparata e verificata adesso, per l'oggetto aperto: l'attesa, poi pronta o il perche' no. Pronta,
 * la consegna a [onReady].
 */
@Composable
private fun rememberFluidShareCheck(
  copyOptions: FluidShareCopyOptions,
  origin: String,
  choice: FluidCopyChoice,
  onReady: (FluidPreparedCopy) -> Unit,
): FluidCopyState {
  val options by rememberUpdatedState(copyOptions)
  val ready by rememberUpdatedState(onReady)
  var state by remember(origin, choice) { mutableStateOf<FluidCopyState>(FluidCopyState.Preparing) }
  LaunchedEffect(origin, choice) {
    val now = options
    val checked = fluidPrepareChecked(now.prepare, now.options, choice, now.labels)
    state = checked
    if (checked is FluidCopyState.Ready) ready(checked.copy)
  }
  return state
}

/** Il perche' una copia di partenza non parte, con le parole delle opzioni; null mentre si prepara o se e' pronta. */
internal fun fluidShareCheckProblem(state: FluidCopyState, labels: FluidPrepareCopyLabels): String? = when (state) {
  is FluidCopyState.Blocked -> (listOf(labels.blocked) + state.problems.map { "• $it" }).joinToString("\n")
  is FluidCopyState.Failed -> listOfNotNull(labels.failed, state.message).joinToString("\n")
  else -> null
}

/** Le pagine del foglio: la condivisione e, sopra, le opzioni della copia. */
private enum class SharePage { Share, Options }

/** Cosa mostra il corpo: le azioni, il QR al loro posto, l'attesa della copia o il perche' non parte. */
private enum class SharePane { Actions, Qr, Preparing, Problem }

@Composable
private fun ColumnScope.ShareSheetBody(
  item: FluidShareItem,
  onDismissRequest: () -> Unit,
  actions: List<FluidShareAction>,
  options: FluidShareOptions,
  trust: FluidShareTrust,
  chooserActions: List<FluidShareChooserAction>,
  labels: FluidShareLabels,
  onShared: (FluidShareOutcome) -> Unit,
  encoder: FluidQrEncoder?,
  onOptions: (() -> Unit)?,
  copying: Boolean = false,
  problem: String? = null,
  header: FluidShareItem = item,
  people: (@Composable (item: FluidShareItem, dismiss: () -> Unit) -> Unit)? = null,
  save: FluidShareSave = rememberFluidShareSave(),
  onBeforeExternalLaunch: () -> Unit = {},
) {
  val context = LocalContext.current
  val haptics = rememberFluidHaptics()
  val scope = rememberCoroutineScope()
  val dismiss by rememberUpdatedState(onDismissRequest)
  val report by rememberUpdatedState(onShared)
  val beforeExternalLaunch by rememberUpdatedState(onBeforeExternalLaunch)
  // R5 (`review/R5/w2/sol.md` W2-S4): il testo del QR mostrato si salva, e dopo la ricreazione dell'attività il foglio
  // torna sul QR (la matrice si rifà in sottofondo, sotto). Prima la pagina e la matrice vivevano in un `remember`: si
  // tornava alle azioni e bisognava toccare di nuovo «Mostra come QR».
  var qrShown by rememberSaveable(item) { mutableStateOf<String?>(null) }
  var pane by remember(item) { mutableStateOf(if (qrShown != null) SharePane.Qr else SharePane.Actions) }
  var copied by remember(item) { mutableStateOf(false) }
  // R6-C1 · Questa apertura del foglio: resta la stessa dopo una ricreazione (lo stato salvato del corpo) e cambia a ogni
  // apertura nuova. L'esito di «Salva in File» ([FluidShareSave]) vale solo per l'apertura che l'ha chiesto.
  val opening = rememberSaveable { UUID.randomUUID().toString() }
  val saveOutcome = save.outcome?.takeIf { save.opening == opening }
  val saved: Boolean? = saveOutcome?.ok
  // R2 · Dopo il primo esito (la spunta di «Copiato» resta 450 ms) le altre azioni non rispondono: un esito solo, una
  // chiusura sola. Letto e scritto solo nei tocchi, quindi non e' uno stato di Compose.
  val done = remember(item) { booleanArrayOf(false) }
  val targets by rememberFluidShareTargets(if (options.apps && !copying && problem == null) item else null, trust)
  LaunchedEffect(problem) { if (problem != null) haptics.play(FluidHapticEvent.Warning) }
  // R2 · Le viste Compose di `item.print` si stampano col PDF della pagina: lo scrittore nasce qui, dove il foglio e'
  // composto, e prende tema e parole del foglio.
  val pdfWriter = rememberFluidPdfWriter()

  fun finish(outcome: FluidShareOutcome, after: Long = 0L) {
    if (done[0]) return
    done[0] = true
    report(outcome)
    if (after <= 0L) dismiss() else scope.launch { delay(after); dismiss() }
  }

  /** Un tocco su un'azione: niente, se il foglio ha gia' un esito o se sta salvando (R4). */
  fun act(block: () -> Unit): () -> Unit = { if (!done[0] && !save.saving) block() }

  // R4 · «Salva in File» mostra «Salvo…» finche' il file non e' scritto: intanto le altre azioni non rispondono e il
  // foglio non si chiude (vedi FluidShareSheet). R6-C1: la scrittura gira nella sessione dell'attivita' ([FluidShareSave])
  // col `Context` dell'applicazione, e l'esito lo raccoglie la composizione che c'e' quando arriva (qui sotto).
  val application = context.applicationContext ?: context
  val saveOne = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(fluidSaveMime(item))) { uri ->
    if (uri != null) {
      val what = item
      save.start(opening) {
        fluidSaveInto(application.contentResolver, what, uri)
        FluidShareSaveOutcome(listOf(uri), ok = true)
      }
    }
  }
  val saveMany = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
    if (tree != null) {
      val what = item
      save.start(opening) {
        val written = fluidSaveAllInto(application, what, tree)
        FluidShareSaveOutcome(written, ok = written.size == what.uris.size)
      }
    }
  }
  // L'esito, una volta sola: la spunta (o l'errore) e `onShared` dalla prima composizione che lo vede; la chiusura dopo
  // la spunta anche da una composizione rifatta durante quei 450 ms.
  LaunchedEffect(saveOutcome) {
    val now = saveOutcome ?: return@LaunchedEffect
    if (!save.heard) {
      save.heard = true
      haptics.play(if (now.ok) FluidHapticEvent.Success else FluidHapticEvent.Error)
      if (now.ok && !done[0]) report(FluidShareOutcome.Saved(now.uris))
    }
    if (now.ok) {
      done[0] = true
      delay(FluidShareDoneMillis)
      dismiss()
    }
  }

  // R2 · Il QR si calcola alla pressione, su `Dispatchers.Default`: aprire il foglio su un testo lungo non codifica niente
  // sul thread principale. L'azione c'e' se il testo entra in un codice (al massimo i byte di un QR versione 40, M).
  val qrText = item.text?.takeIf { !item.hasFiles && it.length <= FluidShareQrMaxChars && fluidQrFits(it) }
  val qrEncoder = encoder.takeIf { options.qr && qrText != null }
  var qr by remember(item) { mutableStateOf<FluidQrMatrix?>(null) }
  val encoding = remember(item) { booleanArrayOf(false) }
  // R5 · W2-S4: il QR salvato si rifà su `Dispatchers.Default`, come alla pressione. Un testo che non è più quello (un altro
  // oggetto) o che non entra più in un codice riporta alle azioni.
  LaunchedEffect(item, qrEncoder, qrText) {
    val shown = qrShown ?: return@LaunchedEffect
    if (qr != null) return@LaunchedEffect
    val matrix = if (qrEncoder != null && shown == qrText) {
      withContext(Dispatchers.Default) { runCatching { qrEncoder.encode(shown) }.getOrNull() }
    } else null
    if (matrix != null) {
      qr = matrix
    } else {
      qrShown = null
      pane = SharePane.Actions
    }
  }

  Column(Modifier.testTag(FluidShareSheetTags.Sheet).fillMaxWidth().weight(1f, fill = false)) {
    // La testata legge l'oggetto com'era prima della copia: la miniatura viene dal file al suo posto e non si rilegge
    // dall'Uri della copia quando la copia e' pronta (e' la stessa immagine).
    ShareHeader(header, labels, onClose = onDismissRequest, onOptions = onOptions, busy = copying, closeEnabled = !save.saving)
    Spacer(Modifier.height(14.dp))
    // Il corpo cambia identita' (azioni o QR) per un tocco che chiede un'altra cosa: entra sfocato, come le ruote del
    // calendario (F8.8); la fila delle app dentro scorre col dito ed e' nitida.
    // L'attesa della copia e il perche' non parte sono cambi dell'app: entrano sfocati anche loro.
    val shownPane = when {
      problem != null -> SharePane.Problem
      copying -> SharePane.Preparing
      else -> pane
    }
    FluidGlassContentTransition(
      targetState = shownPane,
      modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
      blurReference = 40.dp,
      contentAlignment = Alignment.TopCenter,
    ) { current ->
      when (current) {
        SharePane.Preparing -> SharePreparing(labels)
        SharePane.Problem -> if (problem != null) ShareProblem(problem, labels, onClose = onDismissRequest)
        SharePane.Qr -> qr?.let { matrix -> ShareQrPanel(matrix, qrText.orEmpty(), labels) { finish(FluidShareOutcome.QrShown) } }
        SharePane.Actions -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
          if (people != null) {
            people(item) { dismiss() }
            Spacer(Modifier.height(12.dp))
          }
          val apps = targets
          if (options.apps && !apps.isNullOrEmpty()) {
            ShareAppsRow(
              targets = apps,
              labels = labels,
              onPick = { target ->
                act {
                  val sent = launchShareTarget(context, item, target, onBeforeExternalLaunch = beforeExternalLaunch)
                  if (sent) {
                    FluidShareTargets.remember(context, target)
                    finish(FluidShareOutcome.SentTo(target))
                  } else {
                    // R2 · Un'app che non parte (disinstallata nel frattempo, un permesso): il dito lo sente, il foglio resta.
                    haptics.play(FluidHapticEvent.Error)
                  }
                }()
              },
              onMore = act {
                openChooser(
                  context = context,
                  item = item,
                  labels = labels,
                  chooserActions = chooserActions,
                  onFail = { haptics.play(FluidHapticEvent.Error) },
                  onBeforeExternalLaunch = beforeExternalLaunch,
                ) { finish(FluidShareOutcome.Chooser) }
              },
            )
            Spacer(Modifier.height(16.dp))
          }
          // Le azioni dell'engine: in iOS 26 sono una fila di tasti tondi sotto le app (Copia, Aggiungi all'album…), e
          // solo le altre stanno in lista; con `actionsAsList` tornano tutte in lista, come in iOS 17 e 18.
          val commands = buildList {
            if (options.copy && (item.hasFiles || item.text != null)) add(
              ShareCommand(FluidShareSheetTags.Copy, if (copied) labels.copied else labels.copy,
                if (copied) FluidIcons.Check else FluidIcons.ContentCopy, changed = copied, onClick = act {
                  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  clipboard.setPrimaryClip(FluidShareIntents.clip(context, item))
                  copied = true
                  haptics.play(FluidHapticEvent.Success)
                  finish(FluidShareOutcome.Copied, FluidShareDoneMillis)
                }),
            )
            if (options.saveToFiles && (item.hasFiles || item.text != null)) add(
              ShareCommand(
                FluidShareSheetTags.Save,
                if (save.saving) labels.saving else when (saved) { true -> labels.saved; false -> labels.saveFailed; null -> labels.saveToFiles },
                when (saved) { true -> FluidIcons.Check; false -> FluidIcons.Warning; null -> FluidIcons.Save },
                changed = saved != null,
                onClick = act {
                  launchShareSave(
                    item = item,
                    onBeforeExternalLaunch = beforeExternalLaunch,
                    launchMany = { saveMany.launch(null) },
                    launchOne = { name -> saveOne.launch(name) },
                  )
                },
              ),
            )
            if (qrEncoder != null && qrText != null) add(ShareCommand(FluidShareSheetTags.Qr, labels.showQr, FluidIcons.QrCode, onClick = act {
              if (!encoding[0]) {
                encoding[0] = true
                scope.launch {
                  val matrix = withContext(Dispatchers.Default) { runCatching { qrEncoder.encode(qrText) }.getOrNull() }
                  encoding[0] = false
                  if (matrix != null) {
                    qr = matrix
                    haptics.play(FluidHapticEvent.Open)
                    pane = SharePane.Qr
                    qrShown = qrText
                  } else {
                    haptics.play(FluidHapticEvent.Error)
                  }
                }
              }
            }))
            if (options.print && fluidCanPrint(item)) add(ShareCommand(FluidShareSheetTags.Print, labels.print, FluidIcons.Print, onClick = act {
              if (launchSharePrint(context, item, pdfWriter, onBeforeExternalLaunch = beforeExternalLaunch)) {
                finish(FluidShareOutcome.Printed)
              } else {
                haptics.play(FluidHapticEvent.Error)
              }
            }))
          }
          val appCommands = actions.map { action ->
            ShareCommand(FluidShareSheetTags.action(action.id), action.title, action.icon, onClick = act {
              withFluidShareExternalLaunchHook(beforeExternalLaunch) {
                action.onClick(item)
              }
              if (action.dismisses) finish(FluidShareOutcome.Action(action.id)) else report(FluidShareOutcome.Action(action.id))
            })
          }
          val more = ShareCommand(FluidShareSheetTags.MoreApps, labels.moreApps, FluidIcons.MoreHoriz, onClick = act {
            openChooser(
              context = context,
              item = item,
              labels = labels,
              chooserActions = chooserActions,
              onFail = { haptics.play(FluidHapticEvent.Error) },
              onBeforeExternalLaunch = beforeExternalLaunch,
            ) { finish(FluidShareOutcome.Chooser) }
          })
          if (options.actionsAsList) {
            ShareCommandList(appCommands + commands)
            Spacer(Modifier.height(12.dp))
            ShareCommandList(listOf(more))
          } else {
            if (commands.isNotEmpty()) {
              FluidListDivider(Modifier.padding(horizontal = 16.dp))
              Spacer(Modifier.height(12.dp))
              Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
              ) { commands.forEach { ShareRoundAction(it) } }
              Spacer(Modifier.height(14.dp))
            }
            ShareCommandList(appCommands + more)
          }
          Spacer(Modifier.height(24.dp))
        }
      }
    }
  }
}

/** CV-03b · Lancia una destinazione fidata invocando [onBeforeExternalLaunch] esattamente prima di `startActivity`. */
internal fun launchShareTarget(
  context: Context,
  item: FluidShareItem,
  target: FluidShareTarget,
  onBeforeExternalLaunch: () -> Unit = {},
): Boolean = runCatching {
  val intent = FluidShareIntents.sendTo(item, target)
  onBeforeExternalLaunch()
  context.startActivity(intent)
}.isSuccess

/** CV-03b · Lancia il picker documenti (`CreateDocument`/`OpenDocumentTree`) invocando [onBeforeExternalLaunch] subito prima. */
internal fun launchShareSave(
  item: FluidShareItem,
  onBeforeExternalLaunch: () -> Unit = {},
  launchMany: () -> Unit,
  launchOne: (String) -> Unit,
) {
  runCatching {
    if (item.uris.size > 1) {
      onBeforeExternalLaunch()
      launchMany()
    } else {
      val name = fluidSaveName(item)
      onBeforeExternalLaunch()
      launchOne(name)
    }
  }
}

/** CV-03b · Avvia la stampa di sistema invocando [onBeforeExternalLaunch] subito prima, solo se l'elemento è stampabile. */
internal fun launchSharePrint(
  context: Context,
  item: FluidShareItem,
  writer: FluidPdfWriter? = null,
  onBeforeExternalLaunch: () -> Unit = {},
  hasPrintService: (Context) -> Boolean = { it.getSystemService(Context.PRINT_SERVICE) != null },
  print: (Context, FluidShareItem, FluidPdfWriter?) -> Boolean = ::fluidPrintItem,
): Boolean {
  if (!fluidCanPrint(item)) return false
  if (item.print?.needsCompose == true && writer == null) return false
  if (!hasPrintService(context)) return false
  onBeforeExternalLaunch()
  return print(context, item, writer)
}

internal fun openChooser(
  context: Context,
  item: FluidShareItem,
  labels: FluidShareLabels,
  chooserActions: List<FluidShareChooserAction>,
  onFail: () -> Unit = {},
  onBeforeExternalLaunch: () -> Unit = {},
  then: () -> Unit,
) {
  try {
    val intent = FluidShareIntents.chooser(context, item, labels.chooserTitle, chooserActions)
    onBeforeExternalLaunch()
    context.startActivity(intent)
    then()
  } catch (_: ActivityNotFoundException) {
    // Nessun foglio di sistema (un dispositivo senza): il foglio resta aperto.
    onFail()
  } catch (_: RuntimeException) {
    // R2 · Nessun tocco lancia un'eccezione: un `SecurityException`, o il `FileUriExposedException` di un `file://` che
    // un'app ha messo nell'oggetto senza passare dal foglio (il foglio li copia prima, `FluidShareItem.needsCopy`).
    onFail()
  }
}

/** Quanto resta visibile la spunta di «Copiato» o «Salvato» prima che il foglio se ne vada. A occhio, 24 novembre 2026. */
internal const val FluidShareDoneMillis: Long = 450L

/** Un QR oltre questa lunghezza e' troppo fitto per una fotocamera a un braccio di distanza. */
internal const val FluidShareQrMaxChars: Int = 1200

/** I byte che un QR versione 40 con correzione M tiene in modo byte: 2331 (ISO/IEC 18004, tabella 7). */
internal const val FluidShareQrMaxBytes: Int = 2331

/** Vero se [text] in UTF-8 entra in un QR con la correzione del foglio: 1200 lettere accentate sono 2400 byte e non ci stanno. */
internal fun fluidQrFits(text: String): Boolean = text.toByteArray(Charsets.UTF_8).size <= FluidShareQrMaxBytes

@Composable
private fun ShareHeader(
  item: FluidShareItem,
  labels: FluidShareLabels,
  onClose: () -> Unit,
  onOptions: (() -> Unit)?,
  busy: Boolean = false,
  closeEnabled: Boolean = true,
) {
  // F8.53 · Il peso nella Locale della lingua delle parole («245 KB», «4,2 MB» / «4.2 MB»).
  val locale = fluidFormatLocale()
  Row(
    Modifier.testTag(FluidShareSheetTags.Header).fillMaxWidth().padding(start = 16.dp, end = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    ShareThumbnail(item, labels, busy)
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
      Text(
        item.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() },
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      // La riga cambia quando torna la copia nuova dalle opzioni: la cambia l'app, entra sfocata.
      FluidGlassContentTransition(
        targetState = fluidShareSubtitle(item, labels, locale),
        blurReference = 16.dp,
        contentAlignment = Alignment.CenterStart,
      ) { subtitle ->
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      // «Opzioni ›» sotto il nome, come nel foglio di Foto di iOS 26: apre le opzioni della copia dentro il foglio.
      if (onOptions != null) {
        Text(
          "${labels.options} ›",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.testTag(FluidShareSheetTags.Options)
            .fluidPressable(onClick = onOptions, role = Role.Button).heightIn(min = 44.dp).wrapContentHeight(Alignment.CenterVertically),
        )
      }
    }
    Spacer(Modifier.width(8.dp))
    FluidGlassIconButton(
      onClick = onClose,
      size = 36.dp,
      enabled = closeEnabled,
      modifier = Modifier.testTag(FluidShareSheetTags.Close).semantics { contentDescription = labels.close },
      haptic = FluidHapticEvent.Close,
    ) {
      FluidIcon(FluidIcons.Close, contentDescription = null, size = 18.dp)
    }
  }
}

@Composable
private fun ShareThumbnail(item: FluidShareItem, labels: FluidShareLabels, busy: Boolean = false) {
  val context = LocalContext.current
  val px = with(LocalDensity.current) { (FluidShareThumbnailSize * 2).roundToPx() }
  // Un file dell'app ancora da copiare si legge dal suo posto: la miniatura c'e' gia' mentre la copia lavora.
  val first = item.uris.firstOrNull() ?: item.localFiles.firstOrNull()?.let { Uri.fromFile(it) }
  // L'immagine di prima resta finche' non arriva la nuova: la copia confermata nelle opzioni e' la stessa foto, e la
  // miniatura non deve passare dall'icona del tipo.
  var image by remember { mutableStateOf(item.preview) }
  LaunchedEffect(item.preview, first, item.mimeType) {
    image = item.preview ?: if (first != null && item.mimeType.startsWith("image/")) {
      withContext(Dispatchers.IO) { runCatching { fluidLoadThumbnail(context.contentResolver, first, px) }.getOrNull() }
    } else {
      null
    }
  }
  val shape = ContinuousCornerShape(FluidRadius.Control)
  Box(
    Modifier
      .testTag(FluidShareSheetTags.Thumbnail)
      .size(FluidShareThumbnailSize)
      .clip(shape)
      .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
      .clearAndSetSemantics { contentDescription = labels.previewOf.format(item.title) },
    contentAlignment = Alignment.Center,
  ) {
    // La miniatura che arriva e' un cambio dell'app: entra sfocata al posto dell'icona del tipo.
    FluidGlassContentTransition(
      targetState = image,
      key = { if (it == null) "tipo" else "anteprima" },
      blurReference = FluidShareThumbnailSize,
    ) { bitmap ->
      if (bitmap != null) {
        Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(FluidShareThumbnailSize))
      } else when {
        item.isLink -> FluidIcon(FluidIcons.Link, contentDescription = null, size = 26.dp, tint = MaterialTheme.colorScheme.primary)
        !item.hasFiles -> FluidIcon(FluidIcons.IosShare, contentDescription = null, size = 26.dp, tint = MaterialTheme.colorScheme.primary)
        else -> {
          val kind = FluidFileKind.from(item.mimeType, item.saveName)
          FileIcon(kind, 28, fluidFileGlyph(kind, item.saveName, item.mimeType))
        }
      }
    }
    // L'attesa della copia sopra la miniatura, dopo un attimo: un file piccolo si copia prima e non lampeggia niente.
    if (busy) {
      val visible = rememberFluidShareGrace()
      Box(
        Modifier.matchParentSize().alpha(if (visible) 1f else 0f).background(Color.Black.copy(alpha = 0.28f)),
        contentAlignment = Alignment.Center,
      ) { FluidSpinner(size = 22.dp, color = Color.White) }
    }
  }
}

/** La miniatura del foglio: 56 dp, la misura dell'anteprima del foglio di iOS 26 (a occhio dalle schermate, 24 novembre 2026). */
internal val FluidShareThumbnailSize = 56.dp

/** L'icona di un'app nella fila: 60 dp, quanto le icone del foglio di iOS. */
internal val FluidShareAppIconSize = 60.dp

@Composable
private fun ShareAppsRow(
  targets: List<FluidShareTarget>,
  labels: FluidShareLabels,
  onPick: (FluidShareTarget) -> Unit,
  onMore: () -> Unit,
) {
  Row(
    Modifier.testTag(FluidShareSheetTags.Apps).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    targets.forEach { target ->
      ShareAppBubble(target.label, Modifier.testTag(FluidShareSheetTags.app(target.packageName)), onClick = { onPick(target) }) {
        val icon = target.icon
        if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.size(FluidShareAppIconSize))
        else FluidIcon(FluidIcons.IosShare, contentDescription = null, size = 28.dp)
      }
    }
    ShareAppBubble(labels.more, Modifier, onClick = onMore) {
      Box(
        Modifier.size(FluidShareAppIconSize).clip(FluidCapsuleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
      ) { FluidIcon(FluidIcons.MoreHoriz, contentDescription = null, size = 28.dp) }
    }
  }
}

@Composable
private fun ShareAppBubble(label: String, modifier: Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
  Column(
    modifier
      .width(80.dp)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .semantics(mergeDescendants = true) { contentDescription = label }
      .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(Modifier.size(FluidShareAppIconSize), contentAlignment = Alignment.Center) { icon() }
    Spacer(Modifier.height(6.dp))
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.widthIn(max = 76.dp),
    )
  }
}

/** Un'azione del foglio, che si disegna come tasto tondo o come riga. */
private class ShareCommand(
  val tag: String,
  val title: String,
  val icon: ImageVector,
  val changed: Boolean = false,
  val onClick: () -> Unit,
)

/** Le azioni in un gruppo di righe. */
@Composable
private fun ShareCommandList(commands: List<ShareCommand>) {
  if (commands.isEmpty()) return
  FluidListGroup(Modifier.padding(horizontal = 16.dp)) {
    commands.forEachIndexed { index, command ->
      if (index > 0) FluidListDivider()
      ShareActionRow(command.title, command.icon, Modifier.testTag(command.tag), command.changed, command.onClick)
    }
  }
}

/**
 * Un'azione come tasto tondo, come la fila di iOS 26 (Copia, Aggiungi all'album): il disco da 60 dp col simbolo e il
 * nome sotto, su due righe al piu'. Il cambio dopo il tocco («Copiato», la spunta) lo fa l'app: entra sfocato.
 */
@Composable
private fun ShareRoundAction(command: ShareCommand) {
  Column(
    Modifier
      .testTag(command.tag)
      .width(84.dp)
      .fluidPressable(onClick = command.onClick, role = Role.Button)
      .semantics(mergeDescendants = true) { role = Role.Button }
      .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      Modifier.size(FluidShareActionDiscSize).clip(FluidCapsuleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
      contentAlignment = Alignment.Center,
    ) {
      FluidGlassContentTransition(targetState = command.icon, key = { if (command.changed) "fatto" else it }, blurReference = 26.dp) { glyph ->
        FluidIcon(glyph, contentDescription = null, size = 26.dp)
      }
    }
    Spacer(Modifier.height(6.dp))
    FluidGlassContentTransition(targetState = command.title, blurReference = 16.dp) { text ->
      Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 80.dp),
      )
    }
  }
}

/** Il disco di un'azione nella fila: 60 dp, quanto le icone delle app sopra (a occhio dalla guida di iOS 26). */
internal val FluidShareActionDiscSize = 60.dp

/** Una riga d'azione come nel foglio di iOS: il nome a sinistra, il simbolo a destra. 52 dp, sopra i 44 delle regole. */
@Composable
private fun ShareActionRow(
  title: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  changed: Boolean = false,
  onClick: () -> Unit,
) {
  Row(
    modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .semantics(mergeDescendants = true) { role = Role.Button }
      .padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Il cambio dopo il tocco («Copiato», la spunta) lo fa l'app: entra sfocato.
    FluidGlassContentTransition(
      targetState = title,
      modifier = Modifier.weight(1f),
      blurReference = 22.dp,
      contentAlignment = Alignment.CenterStart,
    ) { text -> Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth()) }
    FluidGlassContentTransition(targetState = icon, key = { if (changed) "fatto" else it }, blurReference = 22.dp) { glyph ->
      FluidIcon(glyph, contentDescription = null, size = 22.dp)
    }
  }
}

@Composable
private fun ShareQrPanel(matrix: FluidQrMatrix, text: String, labels: FluidShareLabels, onDone: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Il codice prende lo spazio che resta (al massimo 280 dp) e resta quadrato: a meta' altezza si stringe, e il
    // testo e «Fine» sotto restano sempre dentro il foglio, a ogni detent.
    FluidQrCode(
      matrix = matrix,
      contentDescription = labels.qrDescription.format(text.take(80)),
      modifier = Modifier.testTag(FluidShareSheetTags.QrCode)
        .weight(1f, fill = false)
        .widthIn(max = 280.dp)
        .aspectRatio(1f, matchHeightConstraintsFirst = true)
        .clip(ContinuousCornerShape(FluidRadius.Card)),
    )
    Spacer(Modifier.height(14.dp))
    Text(
      text,
      style = MaterialTheme.typography.bodyMedium,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center,
    )
    Text(
      labels.qrHint,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 4.dp),
    )
    Spacer(Modifier.height(18.dp))
    FluidButton(labels.done, onDone, fillWidth = true, size = FluidButtonSize.Large, modifier = Modifier.testTag(FluidShareSheetTags.QrDone))
    Spacer(Modifier.height(16.dp))
  }
}

/** Quanto aspetta l'attesa della copia prima di farsi vedere: 150 ms. A occhio (24 novembre 2026): una foto si copia prima. */
internal const val FluidShareStageGraceMillis: Long = 150L

/** Vero dopo [FluidShareStageGraceMillis] dalla prima composizione. */
@Composable
private fun rememberFluidShareGrace(): Boolean {
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) {
    delay(FluidShareStageGraceMillis)
    visible = true
  }
  return visible
}

/** L'attesa della copia di un file dell'app, al posto delle azioni. */
@Composable
private fun SharePreparing(labels: FluidShareLabels) {
  val visible = rememberFluidShareGrace()
  Row(
    Modifier
      .testTag(FluidShareSheetTags.Preparing)
      .fillMaxWidth()
      .heightIn(min = 96.dp)
      .padding(horizontal = 24.dp)
      .alpha(if (visible) 1f else 0f)
      .semantics { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FluidSpinner()
    Spacer(Modifier.width(10.dp))
    Text(labels.preparingFile, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Perche' il file (o la copia) non parte, con parole sue, al posto delle azioni; «Chiudi» chiude il foglio. */
@Composable
private fun ShareProblem(text: String, labels: FluidShareLabels, onClose: () -> Unit) {
  Column(
    Modifier
      .testTag(FluidShareSheetTags.Problem)
      .fillMaxWidth()
      .padding(horizontal = 24.dp)
      .semantics { liveRegion = LiveRegionMode.Polite },
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    FluidIcon(FluidIcons.Warning, contentDescription = null, size = 30.dp, tint = MaterialTheme.colorScheme.error)
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    Spacer(Modifier.height(18.dp))
    FluidButton(labels.close, onClose, fillWidth = true, size = FluidButtonSize.Large)
    Spacer(Modifier.height(16.dp))
  }
}

/** Il messaggio di un file che non parte: il motivo, e il peso e il tetto quando contano. */
internal fun fluidShareProblemText(failure: FluidShareStaged.Failed, labels: FluidShareLabels, locale: Locale): String =
  when (failure.problem) {
    FluidShareFileProblem.Missing -> labels.fileMissing
    FluidShareFileProblem.Unreadable -> labels.fileUnreadable
    FluidShareFileProblem.TooLarge -> labels.fileTooLarge.format(
      fluidFormatFileSize(failure.sizeBytes ?: 0L, locale),
      fluidFormatFileSize(failure.limitBytes, locale),
    )
    FluidShareFileProblem.NoSpace -> labels.fileNoSpace.format(fluidFormatFileSize(failure.sizeBytes ?: 0L, locale))
  }

/** La riga sotto il nome: «Immagine PNG · 245 KB», «Testo», «example.org», «3 foto · 4,2 MB». */
internal fun fluidShareSubtitle(item: FluidShareItem, labels: FluidShareLabels, locale: Locale): String {
  val size = item.sizeBytes?.let { fluidFormatFileSize(it, locale) }
  val kind = when {
    item.isLink -> fluidLinkHost(item.text.orEmpty()) ?: item.text.orEmpty()
    !item.hasFiles -> labels.text
    item.fileCount > 1 -> (if (item.mimeType.startsWith("image/")) labels.photos else labels.items).format(item.fileCount)
    else -> {
      val ext = fluidFileExtension(item.saveName).removePrefix(".").uppercase(Locale.ROOT)
      when (FluidFileKind.from(item.mimeType, item.saveName)) {
        FluidFileKind.Image -> if (ext.isNotEmpty()) "${labels.image} $ext" else labels.image
        FluidFileKind.Pdf -> labels.pdf
        FluidFileKind.Video -> labels.video
        FluidFileKind.Audio -> labels.audio
        else -> if (ext.isNotEmpty()) "${labels.file} $ext" else labels.file
      }
    }
  }
  val base = if (size != null && item.hasFiles) "$kind · $size" else kind
  return item.detail?.let { "$base · $it" } ?: base
}

/** Il tipo di «Salva in File» per un oggetto solo. */
internal fun fluidSaveMime(item: FluidShareItem): String = if (item.hasFiles) item.mimeType.replace("*", "octet-stream").let {
  if (it.endsWith("/octet-stream") && !it.startsWith("application")) "application/octet-stream" else it
} else "text/plain"

/** Vero se «Stampa» sa stampare [item]. */
internal fun fluidCanPrint(item: FluidShareItem): Boolean = when {
  item.print != null -> true
  item.uris.size == 1 && item.mimeType.startsWith("image/") -> true
  item.uris.size == 1 && item.mimeType == "application/pdf" -> true
  !item.hasFiles && item.text != null -> true
  else -> false
}

/**
 * Apre l'anteprima di stampa di Android per [item]; falso se non c'e' niente da stampare. Un documento con viste Compose
 * si stampa con [writer] (R2: prima il tasto «Stampa» c'era, ma non faceva niente).
 */
internal fun fluidPrintItem(context: Context, item: FluidShareItem, writer: FluidPdfWriter? = null): Boolean {
  val document = item.print
  return when {
    document != null && !document.needsCompose -> FluidPrint.print(context, document, item.title) != null
    document != null && writer != null -> writer.print(document, item.title) != null
    item.uris.size == 1 && item.mimeType.startsWith("image/") -> FluidPrint.printImage(context, item.uris.first(), item.title) != null
    item.uris.size == 1 && item.mimeType == "application/pdf" -> FluidPrint.printPdf(context, item.uris.first(), item.title) != null
    !item.hasFiles && item.text != null -> {
      val text = item.text
      FluidPrint.print(context, fluidPdfDocument(item.title) { paragraph(text) }, item.title) != null
    }
    else -> false
  }
}

/** Una miniatura di lato almeno [px] da un'immagine, letta a campioni (mai l'immagine intera in memoria): [FluidImageSample]. */
internal fun fluidLoadThumbnail(resolver: ContentResolver, uri: Uri, px: Int): ImageBitmap? =
  FluidImageSample.atLeast(resolver, uri, px)?.asImageBitmap()

/** «Salva in File» di un oggetto solo: copia i byte (o il testo) nel documento scelto. */
internal fun fluidSaveInto(resolver: ContentResolver, item: FluidShareItem, target: Uri) {
  resolver.openOutputStream(target, "wt").use { out ->
    requireNotNull(out) { "Il documento scelto non si apre in scrittura" }
    val source = item.uris.firstOrNull()
    if (source != null) {
      requireNotNull(resolver.openInputStream(source)) { "Il file da salvare non si legge" }.use { it.copyTo(out) }
    } else {
      out.write(item.text.orEmpty().toByteArray(Charsets.UTF_8))
    }
  }
}

/** «Salva in File» di piu' file: un documento per file nella cartella scelta. Ritorna quelli scritti. */
internal fun fluidSaveAllInto(context: Context, item: FluidShareItem, tree: Uri): List<Uri> {
  val resolver = context.contentResolver
  val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
  return item.uris.mapIndexedNotNull { index, uri ->
    val name = fluidDisplayName(resolver, uri) ?: "${fluidSafeFileName(item.title)} ${index + 1}"
    val mime = resolver.getType(uri) ?: item.mimeType
    runCatching {
      val created = DocumentsContract.createDocument(resolver, parent, mime, name) ?: return@runCatching null
      resolver.openOutputStream(created, "wt")!!.use { out -> resolver.openInputStream(uri)!!.use { it.copyTo(out) } }
      created
    }.getOrNull()
  }
}

/** Il nome che il provider da' a un Uri (`OpenableColumns.DISPLAY_NAME`). */
internal fun fluidDisplayName(resolver: ContentResolver, uri: Uri): String? = runCatching {
  resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
    if (c.moveToFirst()) c.getString(0) else null
  }
}.getOrNull()
