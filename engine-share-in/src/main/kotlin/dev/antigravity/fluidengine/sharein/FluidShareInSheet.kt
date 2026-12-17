package dev.antigravity.fluidengine.sharein

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidBackHandler
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChoiceRow
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContentTransition
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidFileGlyph
import dev.antigravity.fluidengine.ui.fluid.fluidFormatFileSize
import dev.antigravity.fluidengine.ui.fluid.fluidFormatLocale
import dev.antigravity.fluidengine.ui.fluid.fluidGlassPanel
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.function.Consumer

/**
 * Dove l'app puo' mettere cio' che arriva: un quaderno, un album, una cartella del NAS.
 *
 * @param id l'identità della destinazione, **unica** nell'elenco: la scelta, la spunta e «Salva» seguono lei, non il titolo.
 */
@Immutable
class FluidShareInDestination(val id: String, val title: String, val subtitle: String = "", val icon: ImageVector? = null)

/**
 * R38 · E-112 · Un'azione in più nel foglio degli arrivi (per esempio «Converti…»), mostrata sotto le destinazioni.
 * Al tocco riceve [FluidShareInContent] (le stesse copie al sicuro, col nome finale di `editableName`, che riceve
 * `onSave`) dentro la sessione dell'arrivo, con la fase [FluidShareInPhase.Saving] che blocca la chiusura finché
 * l'azione non finisce.
 */
@Immutable
class FluidShareInAction(
  val id: String,
  val title: String,
  val icon: ImageVector? = null,
  val subtitle: String = "",
  val onClick: suspend (FluidShareInContent) -> Unit,
)

/**
 * Cio' che l'app salva: il testo o il link, e le copie locali dei file che sono arrivati bene.
 *
 * F8.97 (E-71) · [names] è il **nome finale** di ogni copia, quello che il file deve avere nella cartella scelta: di
 * serie il nome della copia; con `editableName` del foglio, per il file solo, il nome scritto (con l'estensione di prima).
 * L'engine non rinomina più la copia: il file in [files] resta col suo nome nella cartella dell'arrivo, e l'app usa
 * [nameOf] quando lo mette al suo posto (e rinomina, se vuole, dopo aver scritto la sua scheda).
 */
@Immutable
class FluidShareInContent(
  val text: String?,
  val link: String?,
  val subject: String?,
  val files: List<File>,
  /** Vero per il testo selezionato in un'altra app (`PROCESS_TEXT`). */
  val selection: Boolean,
  val names: Map<File, String> = files.associateWith { it.name },
) {
  /** F8.97 (E-71) · Il nome finale di [file]: quello di [names], o il nome della copia. */
  fun nameOf(file: File): String = names[file] ?: file.name
}

/** A che punto e' l'arrivo. */
enum class FluidShareInPhase { Reading, Copying, Ready, Saving, Saved, Nothing }

/**
 * Lo stato di un arrivo (4.0, F8.10): legge l'intent e **copia subito** i file, su `Dispatchers.IO`, appena si compone
 * ([rememberFluidShareInState]). Il foglio lo mostra; l'app lo legge per salvare.
 */
@Stable
class FluidShareInState internal constructor(val policy: FluidShareInPolicy) {
  /** Cosa e' arrivato; null finche' non e' letto. */
  var incoming: FluidIncoming? by mutableStateOf(null)
    internal set

  /** I file dopo la copia (quelli arrivati e quelli scartati, col motivo). */
  var copies: List<FluidCopiedFile> by mutableStateOf(emptyList())
    internal set

  /** L'avanzamento della copia; null fuori dalla copia. */
  var progress: FluidShareInProgress? by mutableStateOf(null)
    internal set

  var phase: FluidShareInPhase by mutableStateOf(FluidShareInPhase.Reading)
    internal set

  /** R5 · Vero se l'ultimo salvataggio non è riuscito: il foglio dice «Non si è salvato». */
  internal var failed: Boolean by mutableStateOf(false)

  /** R5 · Quante volte il salvataggio non è riuscito: il foglio suona l'errore una volta per ognuna. */
  internal var failures: Int by mutableIntStateOf(0)

  /**
   * R5 (Sol W4 3) · Dove lavorano la copia e il salvataggio: lo scope della sessione dell'arrivo ([FluidShareInSession]),
   * che una ricreazione dell'attività non cancella. Null fuori da un'attività (nessun `ViewModelStoreOwner`): allora il
   * lavoro sta nella composizione, come prima.
   */
  internal var work: CoroutineScope? = null

  /** R5 · La lettura e la copia sono partite: una composizione nuova (dopo una ricreazione) non le rifà. */
  internal var started: Boolean = false

  /** Il contenuto da salvare, quando c'e' qualcosa da salvare. */
  val content: FluidShareInContent?
    get() = when (val now = incoming) {
      is FluidIncoming.Text -> if (policy.acceptText) FluidShareInContent(now.text, null, now.subject, emptyList(), now.selection) else null
      is FluidIncoming.Link -> if (policy.acceptText) FluidShareInContent(null, now.url, now.title, emptyList(), false) else null
      is FluidIncoming.Files -> copies.mapNotNull { it.file?.takeIf { _ -> it.ok } }.takeIf { it.isNotEmpty() }
        ?.let { FluidShareInContent(now.text, null, null, it, false) }
      else -> null
    }

  /** I file scartati, col motivo. */
  val rejected: List<FluidCopiedFile> get() = copies.filter { !it.ok }

  /**
   * F8.88 (E-55) · La cartella di questo arrivo, dove stanno le copie private: dentro `cacheDir/fluid-share-in` di serie,
   * dentro il `copiesIn` dell'app se lo ha dato. Null finché non arrivano dei file.
   */
  var folder: File? by mutableStateOf(null)
    internal set

  /** F8.88 (E-56) · Gli Uri il cui permesso non c'è più (visto da «Riprova»): non si riprovano, e il foglio lo dice. */
  internal var gone: Set<android.net.Uri> by mutableStateOf(emptySet())

  /**
   * F8.88 (E-56) · I file che «Riprova» può ancora ricopiare: quelli scartati con «non si legge» il cui permesso non è
   * risultato scaduto.
   */
  val retryable: List<FluidCopiedFile>
    get() = copies.filter { it.problem == FluidShareInProblem.Unreadable && it.source.uri !in gone }

  /** F8.88 (E-54) · La destinazione data dall'app con «Scegli…», se non è fra quelle della lista. */
  internal var picked: FluidShareInDestination? by mutableStateOf(null)

  /** F8.88 (E-54) · Il nome scritto nel campo (senza l'estensione); null finché non lo si tocca. */
  internal var nameStem: String? by mutableStateOf(null)

  /** F8.88 (E-54) · La copia del file solo arrivato, se ne è arrivato uno solo e bene: il suo nome si può cambiare. */
  internal val single: FluidCopiedFile?
    get() = (incoming as? FluidIncoming.Files)?.files?.takeIf { it.size == 1 }?.let { copies.singleOrNull()?.takeIf { it.ok } }

  /** F8.88 (E-54) · Il nome che avrà il file solo: quello scritto (ripulito) con l'estensione di prima; null se è vuoto. */
  internal fun singleName(): String? {
    val copy = single ?: return null
    val (stem, extension) = fluidSplitName(copy.file!!.name)
    val written = nameStem?.let(::fluidCleanStem) ?: stem
    // E-58 · Nei 255 byte di Android, con l'estensione intera.
    return if (written.isEmpty()) null else fluidFitName(written + extension)
  }

  /**
   * Legge e copia. Chiamato una volta da [rememberFluidShareInState]. F8.88 (E-57): chi ha condiviso si cerca in
   * [context], se è l'attività che riceve ([fluidLaunchedFromUid]).
   */
  suspend fun receive(context: Context, intent: Intent?) = receive(context, intent, into = null, callerUid = fluidLaunchedFromUid(context))

  /**
   * [receive] nella cartella [into] (quella dell'arrivo prima della rotazione), o in una nuova.
   * Il contesto dell'attività serve per identificare chi ha condiviso durante la lettura.
   */
  internal suspend fun receive(context: Context, intent: Intent?, into: File?, callerUid: Int = FluidShareIn.UnknownCaller) {
    phase = FluidShareInPhase.Reading
    receiveRead(context, FluidShareIn.read(context, intent, policy, callerUid), into)
  }

  internal suspend fun receiveRead(context: Context, read: FluidIncoming, into: File?) {
    incoming = read
    if (read is FluidIncoming.Files) {
      phase = FluidShareInPhase.Copying
      // R2 · Una copia che lancia lo stesso (un errore che la copia non conosce) non lascia il foglio fermo su «Copio…»:
      // gli arrivi diventano «non si legge» e il foglio lo dice.
      copies = try {
        val session = into ?: FluidShareInFiles.newSession(context)
        folder = session
        FluidShareIn.copy(context, read.files, policy, into = session) { progress = it }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
        read.files.map { FluidCopiedFile(it, null, FluidShareInProblem.Unreadable) }
      }
      progress = null
    }
    phase = if (content != null) FluidShareInPhase.Ready else FluidShareInPhase.Nothing
  }

  /**
   * F8.88 (E-56) · «Riprova»: ricopia nella cartella dell'arrivo i file scartati con «non si legge» ([retryable]), finché
   * il permesso dell'altra app vale (di solito: finché l'attività che ha ricevuto è aperta). Durante il tentativo la fase
   * è [FluidShareInPhase.Copying], con l'avanzamento; dopo, i file arrivati sono in [copies] e in [content].
   *
   * Non lancia per un file che non si legge: l'esito lo dice per ciascuno ([FluidShareInRetryOutcome]). Un permesso che
   * non c'è più ([FluidShareInRetryOutcome.PermissionGone]) toglie il file da [retryable] e il foglio scrive «permesso
   * scaduto». Fuori dalle fasi `Ready` e `Nothing` (mentre legge, copia o salva) non fa niente e dà un esito vuoto.
   */
  suspend fun retry(context: Context): FluidShareInRetry {
    val idle = FluidShareInRetry(copies, emptyList())
    if (phase != FluidShareInPhase.Ready && phase != FluidShareInPhase.Nothing) return idle
    val into = folder ?: return idle
    if (retryable.isEmpty()) return idle
    val before = copies
    failed = false
    phase = FluidShareInPhase.Copying
    val skip = gone
    val result = try {
      // Il permesso già scaduto non si richiede: quei file restano come erano, fuori dai riprovati.
      withContext(Dispatchers.IO) {
        fluidRetryIncoming(FluidCopyIo.of(context, into), before, policy, into, { progress = it }, fluidUnsafeUri(context, policy),
          skip = { it.uri in skip })
      }
    } catch (c: CancellationException) {
      progress = null
      phase = if (content != null) FluidShareInPhase.Ready else FluidShareInPhase.Nothing
      throw c
    } catch (_: Exception) {
      FluidShareInRetry(before, before.filter { it.problem == FluidShareInProblem.Unreadable && it.source.uri !in gone }
        .map { FluidShareInRetried(it, FluidShareInRetryOutcome.StillUnreadable) })
    }
    copies = result.copies
    gone = gone + result.permissionGone.map { it.uri }
    progress = null
    phase = if (content != null) FluidShareInPhase.Ready else FluidShareInPhase.Nothing
    return result
  }
}

/**
 * Lo stato dell'arrivo di [intent], che comincia subito a leggere e a copiare. La cartella delle copie si salva: dopo una
 * rotazione l'arrivo si ricopia **nella stessa cartella** (gli stessi nomi), senza lasciare copie orfane (R2).
 *
 * F8.100 (E-74) · **Dopo una morte del processo** Android rifà l'attività con la stessa cartella, e lo stato nuovo
 * **riprende** le copie complete dall'indice della cartella (scritto a ogni copia finita, in modo atomico): non le ricopia
 * e non riapre l'altra app per loro. Copia solo quelle che mancano (non arrivate, o tolte dall'app), ognuna in un pezzo
 * nascosto che prende il nome solo dopo la verifica. Così un flusso che ora si interrompe, un'apertura rifiutata (il
 * permesso scaduto), «Annulla» o la chiusura durante la ricopia non toccano mai una copia completa di prima. Lo stesso
 * vale per una ricomposizione senza `ViewModelStoreOwner` e per [FluidShareInState.retry].
 *
 * R5 (Sol W4 3) · Dentro un'attività lo stato e il lavoro stanno in una sessione che sopravvive alla ricreazione (un
 * `ViewModel` con la chiave della cartella dell'arrivo): una rotazione, un cambio di tema o di lingua durante la copia o
 * durante «Salvo…» non li interrompono più. La copia non riparte, e il salvataggio dell'app (`onSave` del foglio) arriva
 * in fondo una volta sola; il foglio rifatto mostra «Salvo…», poi la spunta, e si chiude. Senza un `ViewModelStoreOwner`
 * (una prova, un'anteprima) il lavoro sta nella composizione, come prima.
 *
 * F8.88 (E-55) · [copiesIn] è la cartella dove nascono le cartelle d'arrivo con le copie private. Di serie (null) è
 * `cacheDir/fluid-share-in`, come prima: Android la può svuotare quando la memoria è quasi piena, anche prima di
 * «Salva». Un'app che vuole tenerle al sicuro (o tenerle per un tempo suo, come i 30 giorni dei file non salvati di
 * Pampa Archive) passa una cartella sua, per esempio `File(filesDir, "arrivi")`. **Chi pulisce quella cartella lo decide
 * l'app**: l'engine non la svuota mai da solo ([FluidShareInFiles.clean] con la cartella, quando l'app vuole).
 *
 * F8.97 (E-70) · [FluidShareInState.folder] è noto **subito**, prima che parta la lettura (la cartella la crea la copia).
 * [onSessionClosed] arriva quando l'attività si chiude davvero (non per una rotazione): la copia si ferma, l'engine
 * aspetta che sia ferma e poi lo chiama, fuori dal thread principale, con la cartella e se l'arrivo è stato salvato.
 * Anche con [copiesIn]: lì la pulizia è dell'app, che può chiamare [FluidShareInFiles.dropNow] a copia ferma.
 * Nella cache, una sessione non salvata è già pulita quando arriva. Lavora col `Context` dell'applicazione: l'attività
 * non c'è più. Senza un `ViewModelStoreOwner` (una prova, un'anteprima) non arriva. F8.100 (E-74): quando arriva, nella
 * cartella non resta nessun pezzo a metà; c'è l'indice dell'engine (`.fluid-share-in-index`), che non è una copia.
 * F8.108 (E-80): può restarci, nascosto, un pezzo dall'esito incerto lasciato da una morte del processo di prima (scritto
 * per intero, ma la verifica non era nell'indice): l'engine non lo toglie, perché può essere l'unica copia di quel file.
 *
 * F8.108 (E-79) · Un'app che sposta le copie nella sua cartella le rilascia prima, tutte insieme
 * ([FluidShareInFiles.release]): uno stato rifatto dopo una morte non le riprende più come sue.
 */
@Composable
fun rememberFluidShareInState(
  intent: Intent?,
  policy: FluidShareInPolicy = FluidShareInPolicy(),
  copiesIn: File? = null,
  onSessionClosed: ((folder: File, saved: Boolean) -> Unit)? = null,
): FluidShareInState {
  val context = LocalContext.current
  val session = rememberSaveable(intent, copiesIn?.path) {
    if (copiesIn != null) FluidShareInFiles.sessionPath(copiesIn) else FluidShareInFiles.sessionPath(context.applicationContext)
  }
  val owner = LocalViewModelStoreOwner.current
  val holder = if (owner != null) {
    viewModel(viewModelStoreOwner = owner, key = "fluid-share-in:$session") { FluidShareInSession() }
  } else {
    null
  }
  // E-59 · La cartella dell'arrivo nella cache si toglie quando l'attività si chiude davvero senza salvare; quella
  // scelta dall'app (E-55) no: la pulizia è sua.
  holder?.folder = File(session)
  holder?.cleanOnClose = copiesIn == null
  // E-70 · La chiusura definitiva la dice all'app la funzione dell'ultima composizione.
  holder?.onSessionClosed = onSessionClosed
  val state = remember(holder, intent, policy) {
    holder?.state?.takeIf { it.policy == policy } ?: FluidShareInState(policy).also { fresh ->
      // E-70 · Il percorso della sessione è noto subito, prima della lettura e della copia (la cartella la crea la copia).
      fresh.folder = File(session)
      if (holder != null) {
        fresh.work = holder.viewModelScope
        holder.state = fresh
      }
    }
  }
  LaunchedEffect(state) {
    if (state.started) return@LaunchedEffect
    state.started = true
    val work = state.work
    val into = File(session)
    val appContext = context.applicationContext
    if (work == null) {
      state.receiveRead(appContext, FluidShareIn.read(context, intent, state.policy), into)
    } else {
      // Solo il lavoro della lettura usa l'attività. La copia sopravvive alla ricreazione col contesto applicativo.
      val read = work.async { FluidShareIn.read(context, intent, state.policy) }
      work.launch { state.receiveRead(appContext, read.await(), into) }
    }
  }
  return state
}

/**
 * R5 (Sol W4 3) · La sessione di un arrivo, nel `ViewModelStore` dell'attività che riceve: lo stato ([FluidShareInState])
 * e lo scope della copia e del salvataggio. Una ricreazione la tiene; l'attività che si chiude davvero la cancella, e con
 * lei un salvataggio a metà, come prima (ma il foglio non si chiude mentre salva: Annulla, il velo, il dito e Indietro
 * aspettano).
 */
internal class FluidShareInSession : ViewModel() {
  var state: FluidShareInState? = null

  /** F8.88 (E-59) · La cartella dell'arrivo, e se toglierla quando la sessione finisce senza salvare (solo nella cache). */
  var folder: File? = null
  var cleanOnClose: Boolean = false

  /** F8.97 (E-70) · Chi aspetta la chiusura definitiva: il `onSessionClosed` di [rememberFluidShareInState]. */
  var onSessionClosed: ((File, Boolean) -> Unit)? = null

  /** F8.97 (E-70) · Il lavoro della chiusura definitiva, partito da [onCleared] (le prove lo aspettano). */
  @Volatile var closing: kotlinx.coroutines.Job? = null

  /**
   * F8.88 (E-59), F8.97 (E-70) · Android cancella la sessione solo quando l'attività si chiude davvero (`isFinishing`), mai
   * per una rotazione o un cambio di tema. Allora la copia (e «Riprova», e un salvataggio a metà) si ferma, si **aspetta**
   * che sia ferma, fuori dal thread principale, poi pulisce la sessione non salvata nella cache e lascia i pezzi incerti.
   * in ogni caso, anche con la cartella dell'app (`copiesIn`), si chiama `onSessionClosed(cartella, salvato)`. Quando
   * arriva, nessun pezzo della copia si scrive più: l'app può usare [FluidShareInFiles.dropNow] sapendo che è ferma.
   */
  override fun onCleared() {
    val folder = folder ?: return
    val saved = state?.phase == FluidShareInPhase.Saved
    val clean = cleanOnClose && !saved
    val tell = onSessionClosed
    onSessionClosed = null
    if (!clean && tell == null) return
    val work = state?.work?.coroutineContext?.get(kotlinx.coroutines.Job)
    closing = fluidCloseSession(folder, work, clean) { tell?.invoke(folder, saved) }
  }
}

/**
 * F8.97 (E-70) · La chiusura definitiva di una sessione, fuori dal thread principale: ferma [work] (la copia, «Riprova», il
 * salvataggio), **aspetta** che sia fermo, pulisce [folder] se [clean], poi chiama [then]. Un errore di [then] non esce.
 */
internal fun fluidCloseSession(folder: File, work: kotlinx.coroutines.Job?, clean: Boolean, then: () -> Unit): kotlinx.coroutines.Job =
  CoroutineScope(Dispatchers.IO + kotlinx.coroutines.NonCancellable).launch {
    work?.cancel()
    work?.join()
    if (clean) fluidDropClosedSession(folder)
    runCatching { then() }
  }

/**
 * Le parole del foglio. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese
 * ([of]). `FluidShareInLabels()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidShareInLabels(
  val cancel: String = "Annulla",
  val save: String = "Salva",
  val destination: String = "Dove",
  val reading: String = "Leggo cosa è arrivato…",
  val copying: String = "Copio %1\$d di %2\$d…",
  val saving: String = "Salvo…",
  val saved: String = "Salvato",
  val nothing: String = "Niente da salvare qui.",
  val textSelection: String = "Testo selezionato",
  val rejected: String = "Non arrivati: %s",
  val tooLarge: String = "troppo grande",
  val tooMany: String = "troppi file",
  val typeNotAccepted: String = "tipo non accettato",
  val unreadable: String = "non si legge",
  val unsafe: String = "non sicuro",
  val notAShare: String = "non è una condivisione",
  val empty: String = "vuoto",
  val failed: String = "Non si è salvato",
  /** F8.88 (E-54) · Il titolo del campo del nome, per un file solo. */
  val name: String = "Nome",
  /** F8.88 (E-54) · La riga che apre la scelta della cartella dell'app. */
  val choose: String = "Scegli…",
  /** F8.88 (E-56) · Il tasto che ricopia i file che non si leggevano. */
  val retry: String = "Riprova",
  /** F8.88 (E-56) · Il motivo di un file il cui permesso non c'è più (visto da «Riprova»). */
  val permissionGone: String = "permesso scaduto, condividilo di nuovo",
  /** F8.88 (E-59) · Il motivo di un file fermato perché lo spazio del telefono era finito. */
  val noSpace: String = "spazio finito",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidShareInLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidShareInLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidShareInLabels = ByLanguage.of(language)

    /** F8.53 · Le stesse parole in inglese. */
    fun english(): FluidShareInLabels = FluidShareInLabels(
      cancel = "Cancel",
      save = "Save",
      destination = "Where",
      reading = "Reading what was shared…",
      copying = "Copying %1\$d of %2\$d…",
      saving = "Saving…",
      saved = "Saved",
      nothing = "Nothing to save here.",
      textSelection = "Selected text",
      rejected = "Not received: %s",
      tooLarge = "too large",
      tooMany = "too many files",
      typeNotAccepted = "type not accepted",
      unreadable = "can't be read",
      unsafe = "not safe",
      notAShare = "not a share",
      empty = "empty",
      failed = "Couldn't save",
      name = "Name",
      choose = "Choose…",
      retry = "Try again",
      permissionGone = "permission expired, share it again",
      noSpace = "out of space",
    )
  }
}

// Le parole aggiunte dopo la R38 vivono fuori dal costruttore e da copy di FluidShareInLabels.
private object ShareInDestinationStrings {
  @Composable
  fun of(language: FluidLanguage): String =
    if (language == FluidLanguage.of(LocalContext.current)) {
      stringResource(R.string.fluid_share_in_destination_unavailable)
    } else {
      // La lingua scelta dentro l'app può anche essere assente dalle risorse installate.
      language.pick(
        "La destinazione non è più disponibile. Scegline un’altra.",
        "This destination is no longer available. Choose another one.",
      )
    }
}

/** I tag dei test e delle riprese. */
object FluidShareInTags {
  const val Sheet = "fluid-share-in:foglio"
  const val Scrim = "fluid-share-in:velo"
  const val Save = "fluid-share-in:salva"
  const val Cancel = "fluid-share-in:annulla"
  const val Preview = "fluid-share-in:anteprima"
  const val Status = "fluid-share-in:stato"

  /** Sfumature visibili finché resta altro da scorrere. */
  const val MoreRows = "fluid-share-in:altre-righe"
  const val MoreFiles = "fluid-share-in:altri-file"

  /** F8.88 · Il campo del nome di un file solo. */
  const val Name = "fluid-share-in:nome"

  /** F8.88 · La riga «Scegli…». */
  const val Choose = "fluid-share-in:scegli"

  /** F8.88 · Il tasto «Riprova». */
  const val Retry = "fluid-share-in:riprova"
  fun destination(id: String): String = "fluid-share-in:dove:$id"

  /** R38 · E-112 · Una riga d'azione sotto le destinazioni. */
  fun action(id: String): String = "fluid-share-in:azione:$id"
}

/**
 * Il foglio degli arrivi (4.0, F8.10, `arrivi-da-altre-app`): la Share Extension di iOS, sopra l'app di partenza.
 * «Annulla», il titolo e «Salva» in cima; l'anteprima di cio' che arriva (il testo, il link, i file con il loro stato);
 * l'avanzamento della copia; le destinazioni ([destinations], la scelta di partenza da una scorciatoia di condivisione).
 *
 * **Vetro fermo.** Il foglio vive nella finestra trasparente di un'attivita' sopra un'altra app ([FluidShareInWindow]):
 * li' il vetro non puo' piegare cio' che sta sotto, perche' l'altra app non si cattura. Il foglio e' il materiale del
 * modale dell'engine sopra il velo, e dietro la finestra Android sfoca l'altra app (`FLAG_BLUR_BEHIND`) dove puo'. Dove
 * non puo' (prima di Android 12, sfocatura fra finestre spenta) il film e' pieno.
 *
 * [onSave] e' il salvataggio vero dell'app, sospeso: il foglio mostra «Salvo…», poi la spunta, poi chiama [onClose].
 * Un errore lo lascia aperto con «Non si è salvato». R5 · Con lo stato di [rememberFluidShareInState] il salvataggio
 * sopravvive a una ricreazione dell'attività: puo' finire dopo che l'attività che l'ha chiamato è stata rifatta, quindi
 * [onSave] lavora coi dati e col `Context` dell'applicazione, non con le viste dell'attività; la spunta e [onClose] li fa
 * il foglio nuovo.
 *
 * F8.88 (Pampa Archive E-54, E-56). Tre aggiunte, spente di serie (il foglio di prima, nodo per nodo):
 * - [editableName] · quando arriva **un file solo**, sotto l'anteprima c'è il campo «Nome» con l'estensione protetta
 *   (si vede in grigio dopo il nome e il cursore non ci entra). Un nome vuoto spegne «Salva». F8.97 (E-71): la copia
 *   privata **non si rinomina più**; l'app riceve il nome scritto come nome finale, `content.nameOf(file)`
 *   ([FluidShareInContent.names]), e mette il file al suo posto con quel nome.
 * - [onChooseDestination] · in fondo alle destinazioni la riga «Scegli…»: il foglio chiama la scelta della cartella
 *   dell'app **prima** di «Salva», e la cartella che l'app restituisce compare fra le destinazioni, scelta. Null vuol
 *   dire «annullato» e non cambia niente. Con [destinations] vuota «Salva» resta spento finché non si sceglie.
 * - [showRetry] · sotto la riga di stato il tasto «Riprova» quando ci sono file scartati con «non si legge»
 *   ([FluidShareInState.retry]); un permesso scaduto lo dice la riga di stato.
 * - [actions] (R38, E-112) · azioni in più sotto le destinazioni (per esempio «Converti…»), ciascuna una
 *   [FluidShareInAction] che riceve [FluidShareInContent] (le stesse copie al sicuro di [onSave], con `nameOf`) nella
 *   sessione dell'arrivo e col blocco [FluidShareInPhase.Saving] alla chiusura. Vuoto di serie: nessun nodo in più.
 */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidShareInSheet(
  state: FluidShareInState,
  destinations: List<FluidShareInDestination>,
  onSave: suspend (FluidShareInDestination, FluidShareInContent) -> Unit,
  onClose: () -> Unit,
  title: String,
  initialDestination: String? = null,
  labels: FluidShareInLabels = FluidShareInLabels.of(fluidLanguage()),
  editableName: Boolean = false,
  onChooseDestination: (suspend () -> FluidShareInDestination?)? = null,
  showRetry: Boolean = false,
) = FluidShareInSheet(
  state = state,
  destinations = destinations,
  onSave = onSave,
  onClose = onClose,
  title = title,
  initialDestination = initialDestination,
  labels = labels,
  editableName = editableName,
  onChooseDestination = onChooseDestination,
  showRetry = showRetry,
  actions = emptyList(),
)

@Composable
fun FluidShareInSheet(
  state: FluidShareInState,
  destinations: List<FluidShareInDestination>,
  onSave: suspend (FluidShareInDestination, FluidShareInContent) -> Unit,
  onClose: () -> Unit,
  title: String,
  initialDestination: String? = null,
  labels: FluidShareInLabels = FluidShareInLabels.of(fluidLanguage()),
  editableName: Boolean = false,
  onChooseDestination: (suspend () -> FluidShareInDestination?)? = null,
  showRetry: Boolean = false,
  actions: List<FluidShareInAction> = emptyList(),
) {
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val haptics = rememberFluidHaptics()
  val scope = rememberCoroutineScope()
  val close by rememberUpdatedState(onClose)
  val density = LocalDensity.current
  val context = LocalContext.current
  val appear = remember { Animatable(if (reduced) 1f else 0f) }
  val drag = remember { Animatable(0f) }
  var sheetHeight by remember { mutableStateOf(0) }
  // E-165 · Un solo stato per arrivo, anche mentre «Scegli…» aspetta. Finché nessuno ha scelto
  // seguiamo la scorciatoia. Dopo una scelta, null significa che occorre sceglierne un'altra.
  var manual by rememberSaveable(state) { mutableStateOf(false) }
  var chosenId by rememberSaveable(state) { mutableStateOf<String?>(null) }
  fun select(id: String) {
    manual = true
    chosenId = id
  }
  val proposals by rememberUpdatedState(destinations)
  val external = state.picked
  val shown = when {
    external == null -> destinations
    destinations.any { it.id == external.id } -> {
      // Da qui in poi l'app ne dichiara la disponibilità. Non far riemergere una copia
      // obsoleta della cartella se in seguito scompare dalle proposte.
      SideEffect { state.picked = null }
      destinations
    }
    onChooseDestination != null -> destinations + external
    else -> destinations
  }
  // La cartella proposta (di solito da una scorciatoia) è già stata mostrata come scelta: se poi sparisce, non si passa
  // alla prima dell'elenco senza dirlo.
  var proposed by rememberSaveable(state) { mutableStateOf<String?>(null) }
  val suggestion = shown.firstOrNull { it.id == initialDestination }
  if (suggestion != null) SideEffect { proposed = suggestion.id }
  val suggestionGone = !manual && suggestion == null && proposed != null && proposed == initialDestination && shown.isNotEmpty()
  val chosen = when {
    manual -> shown.firstOrNull { it.id == chosenId }
    suggestionGone -> null
    else -> suggestion ?: shown.firstOrNull()
  }
  // Conta l'elenco dell'app, non [shown]: una cartella di «Scegli…» rimasta da prima non vuol dire che l'elenco è arrivato.
  // Un elenco vuoto può essere solo in arrivo (l'app lo ricarica, o il foglio è appena rinato): la scelta aspetta, «Salva»
  // resta spento, e per un istante non si dice che la cartella non c'è più.
  val awaiting = manual && chosenId != null && chosen == null && destinations.isEmpty()
  var waitedEnough by remember(state) { mutableStateOf(false) }
  LaunchedEffect(awaiting) {
    waitedEnough = false
    if (awaiting) {
      kotlinx.coroutines.delay(FluidShareInEmptyListMillis)
      waitedEnough = true
    }
  }
  val unavailable = if (manual && chosen == null) {
    // Se il volume ricompare non riattivare «Salva» senza una conferma.
    if (chosenId != null && !awaiting) SideEffect { chosenId = null }
    if (awaiting && !waitedEnough) null else ShareInDestinationStrings.of(fluidLanguage())
  } else if (suggestionGone) {
    ShareInDestinationStrings.of(fluidLanguage())
  } else null
  val renaming = editableName && state.single != null
  val nameOk = !renaming || state.singleName() != null
  var choosing by remember(state) { mutableStateOf(false) }
  val blur = rememberShareInBlur(context)

  LaunchedEffect(Unit) { if (!reduced) appear.animateTo(1f, FluidMotion.PopoverOpenY) }

  // F8.97 (E-70) · Il foglio si sta chiudendo (Annulla, il velo, il dito, Indietro): un secondo Indietro va ad Android.
  var closing by remember { mutableStateOf(false) }

  fun dismiss() {
    // R2 · Mentre l'app salva, niente chiude il foglio (Annulla, il velo, il dito, Indietro): l'attivita' che si chiude
    // cancellerebbe il salvataggio a meta', in silenzio. Il foglio si chiude da se' quando ha salvato.
    if (state.phase == FluidShareInPhase.Saving) {
      scope.launch { drag.animateTo(0f, FluidMotion.SheetSettle) }
      return
    }
    closing = true
    scope.launch {
      if (!reduced) appear.animateTo(0f, spring(1f, FluidShareInExitStiffness))
      close()
    }
  }

  // R4 · Anche il tasto Indietro (Muse W3 2): mentre l'app salva lo prende il foglio, e non fa niente. F8.97 (E-70): prima
  // e dopo il salvataggio (in lettura, in copia, «pronto», «niente») lo prende il foglio e si chiude come con «Annulla»,
  // passando da [onClose]: prima lo prendeva Android e l'attività si chiudeva senza che l'app lo sapesse. Salvato, o mentre
  // il foglio si chiude già, Indietro torna ad Android come sempre.
  FluidBackHandler(enabled = state.phase != FluidShareInPhase.Saved && !closing) { dismiss() }

  fun preparedContent(): FluidShareInContent? {
    val content = state.content ?: return null
    // F8.88 (E-54), F8.97 (E-71) · Il nome nuovo del file solo arriva all'app come nome finale: la copia resta com'è.
    return if (renaming) {
      val file = state.single?.file
      val name = state.singleName()
      if (file != null && name != null) {
        FluidShareInContent(content.text, content.link, content.subject, content.files, content.selection, content.names + (file to name))
      } else {
        content
      }
    } else {
      content
    }
  }

  fun launchSaveWork(work: suspend (FluidShareInContent) -> Unit) {
    val saving = preparedContent() ?: return
    if (state.phase != FluidShareInPhase.Ready || !nameOk) return
    state.phase = FluidShareInPhase.Saving
    state.failed = false
    // R5 (Sol W4 3): il salvataggio dell'app sta nella sessione dell'arrivo, non nello scope della composizione: una
    // ricreazione durante «Salvo…» lo cancellava a metà, e il foglio rifatto ripartiva da «Leggo…» e lasciava salvare una
    // seconda volta. La spunta, l'aptica e la chiusura le fa la composizione che c'è quando finisce (qui sotto).
    (state.work ?: scope).launch {
      try {
        work(saving)
        state.phase = FluidShareInPhase.Saved
      } catch (c: CancellationException) {
        // R38 (E-112): se l'azione o `onSave` termina per cancellazione/timeout (`TimeoutCancellationException`)
        // mentre la sessione resta viva, ripristina `Ready` così il foglio non resta mai bloccato in `Saving`.
        if (state.phase == FluidShareInPhase.Saving) state.phase = FluidShareInPhase.Ready
        throw c
      } catch (_: Throwable) {
        state.failed = true
        state.phase = FluidShareInPhase.Ready
        state.failures++
      }
    }
  }

  fun save() {
    if (choosing) return
    val target = chosen ?: return
    launchSaveWork { saving -> onSave(target, saving) }
  }

  fun runAction(action: FluidShareInAction) {
    launchSaveWork { saving -> action.onClick(saving) }
  }

  // F8.88 (E-54) · «Scegli…»: la scelta della cartella dell'app, prima di «Salva». Una sola alla volta; mentre l'app
  // salva, o dopo, niente. Un errore della scelta dell'app vale «annullato».
  fun choose() {
    val pick = onChooseDestination ?: return
    if (choosing || state.phase == FluidShareInPhase.Saving || state.phase == FluidShareInPhase.Saved) return
    choosing = true
    scope.launch {
      try {
        pick()?.let { destination ->
          // Un ID proposto non deve rinascere come cartella esterna se il volume viene tolto.
          state.picked = destination.takeIf {
            destinations.none { it.id == destination.id } && proposals.none { it.id == destination.id }
          }
          select(destination.id)
        }
      } catch (c: CancellationException) {
        throw c
      } catch (_: Exception) {
      } finally {
        choosing = false
      }
    }
  }

  // F8.88 (E-56) · «Riprova» lavora dove lavorano la copia e il salvataggio: una ricreazione non lo interrompe.
  fun retry() {
    val app = context.applicationContext
    (state.work ?: scope).launch { state.retry(app) }
  }

  val saved = state.phase == FluidShareInPhase.Saved
  // Già salvato quando questa composizione è nata (finito durante una ricreazione): la spunta resta, l'aptica non si ripete.
  val savedAtBirth = remember(state) { saved }
  LaunchedEffect(state, saved) {
    if (!saved) return@LaunchedEffect
    if (!savedAtBirth) haptics.play(FluidHapticEvent.Success)
    kotlinx.coroutines.delay(FluidShareInSavedMillis)
    dismiss()
  }
  var failuresHeard by remember(state) { mutableIntStateOf(state.failures) }
  LaunchedEffect(state, state.failures) {
    if (state.failures > failuresHeard) {
      failuresHeard = state.failures
      haptics.play(FluidHapticEvent.Error)
    }
  }

  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val backdrop = rememberGlassBackdrop()
  Box(Modifier.fillMaxSize()) {
    // Il velo: lo stesso dei fogli dell'engine (23%, 31% sullo scuro), e la sola cosa che il vetro del foglio campiona.
    Box(
      Modifier
        .fillMaxSize()
        .testTag(FluidShareInTags.Scrim)
        .graphicsLayer { alpha = appear.value.coerceIn(0f, 1f) }
        .glassBackdropSource(backdrop)
        .background(Color.Black.copy(alpha = if (dark) 0.31f else 0.23f))
        .clickable(remember { MutableInteractionSource() }, indication = null, onClickLabel = labels.cancel) { dismiss() },
    )
    val shape = ContinuousCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
    Column(
      Modifier
        .align(Alignment.BottomCenter)
        .widthIn(max = 640.dp)
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.statusBars)
        .padding(top = 24.dp)
        .onSizeChanged { sheetHeight = it.height }
        // Il foglio continua sotto il bordo dello schermo di [FluidShareInOverhang], come i fogli dell'engine: il bordo
        // in basso del vetro (che campiona oltre se stesso) resta fuori vista, e la barra di navigazione sta dentro il
        // materiale, non sotto una fascia del riempimento (il tablet il 25 novembre: una fascia bianca).
        .graphicsLayer {
          translationY = (1f - appear.value) * sheetHeight + drag.value + FluidShareInOverhang.toPx()
        }
        .testTag(FluidShareInTags.Sheet)
        .semantics { paneTitle = title }
        .background(MaterialTheme.colorScheme.surface.copy(alpha = if (blur) FluidShareInFrostedFill else FluidShareInSolidFill), shape)
        .fluidGlassPanel(backdrop, GlassDefaults.modalTint(), shape, GlassRole.Modal)
        .draggable(
          rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } },
          Orientation.Vertical,
          onDragStopped = { velocity ->
            val far = drag.value > with(density) { FluidShareInDismissDistance.toPx() }
            val fling = velocity > with(density) { FluidShareInDismissVelocity.toPx() }
            if (far || fling) dismiss() else drag.animateTo(0f, FluidMotion.SheetSettle)
          },
        )
        // F8.88 · Con la tastiera aperta (il campo del nome) il contenuto sale sopra di lei; senza, i margini di prima.
        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        .padding(bottom = FluidShareInOverhang),
    ) {
      // La maniglia: 36 × 5 dp, come i fogli dell'engine.
      Box(
        Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp).size(36.dp, 5.dp)
          .clip(ContinuousCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)),
      )
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        FluidButton(labels.cancel, { dismiss() }, style = FluidButtonStyle.Plain, size = FluidButtonSize.Small,
          enabled = state.phase != FluidShareInPhase.Saving, modifier = Modifier.testTag(FluidShareInTags.Cancel))
        Text(
          title,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f).semantics { heading() },
        )
        FluidButton(
          labels.save,
          { save() },
          style = FluidButtonStyle.Filled,
          size = FluidButtonSize.Small,
          enabled = state.phase == FluidShareInPhase.Ready && !choosing && chosen != null && nameOk,
          loading = state.phase == FluidShareInPhase.Saving,
          modifier = Modifier.testTag(FluidShareInTags.Save)
            .semantics { if (unavailable != null) stateDescription = unavailable },
        )
      }
      val scroll = rememberScrollState()
      Box(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
        Column(
          Modifier.fillMaxWidth().fadeMore(scroll, horizontal = false).verticalScroll(scroll).padding(horizontal = 16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Spacer(Modifier.height(4.dp))
          IncomingPreview(state, labels)
          CopyAndName(state, labels, editableName)
          val idle = state.phase == FluidShareInPhase.Ready || state.phase == FluidShareInPhase.Nothing
          if (showRetry && idle && state.retryable.isNotEmpty()) {
            FluidButton(labels.retry, { retry() }, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Small,
              leading = { FluidIcon(FluidIcons.Refresh, contentDescription = null) }, modifier = Modifier.testTag(FluidShareInTags.Retry))
          }
          if (unavailable != null) {
            Text(unavailable, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
              modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
          }
          if ((shown.isNotEmpty() || onChooseDestination != null) && state.phase != FluidShareInPhase.Nothing) {
            Text(labels.destination, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FluidListGroup {
              shown.forEachIndexed { index, destination ->
                if (index > 0) FluidListDivider()
                FluidChoiceRow(
                  title = destination.title,
                  subtitle = destination.subtitle,
                  selected = chosen?.id == destination.id,
                  onSelect = { select(destination.id) },
                  modifier = Modifier.testTag(FluidShareInTags.destination(destination.id)),
                  leading = destination.icon?.let { icon -> @Composable { FluidIcon(icon, contentDescription = null) } },
                )
              }
              if (onChooseDestination != null) {
                if (shown.isNotEmpty()) FluidListDivider()
                FluidListRow(
                  title = labels.choose,
                  subtitle = "",
                  leading = { FluidIcon(FluidIcons.Folder, contentDescription = null) },
                  onClick = { choose() },
                  modifier = Modifier.testTag(FluidShareInTags.Choose),
                )
              }
            }
          }
          if (actions.isNotEmpty() && state.phase != FluidShareInPhase.Nothing) {
            val actionEnabled = state.phase == FluidShareInPhase.Ready && nameOk && state.content != null
            FluidListGroup {
              actions.forEachIndexed { index, action ->
                if (index > 0) FluidListDivider()
                FluidListRow(
                  title = action.title,
                  subtitle = action.subtitle,
                  leading = action.icon?.let { icon -> @Composable { FluidIcon(icon, contentDescription = null) } },
                  onClick = if (actionEnabled) ({ runAction(action) }) else null,
                  modifier = Modifier
                    .testTag(FluidShareInTags.action(action.id))
                    .then(if (!actionEnabled) Modifier.semantics { disabled() } else Modifier)
                    .graphicsLayer { alpha = if (actionEnabled) 1f else 0.45f },
                )
              }
            }
          }
          // Oltre agli inset di navigazione e tastiera del foglio, resta spazio per il dito.
          Spacer(Modifier.height(12.dp))
        }
        if (scroll.canScrollForward) MoreContent(horizontal = false)
      }
    }
  }
}

// E-172, E-163 · La sfumatura segue il bordo verso cui si può scorrere. Sfuma il contenuto nel materiale vero del foglio:
// un colore dipinto sopra non è mai quello del vetro e farebbe una fascia. Non cambia la misura del contenuto, e a fine
// corsa non c'è più. Va prima dello scorrimento: la maschera resta ferma.
// La copia a parte si fa nel disegno e non con un livello: un `graphicsLayer` qui dentro restava alla quota di partenza del
// foglio che sale, e il contenuto spariva sotto lo schermo.
private fun Modifier.fadeMore(scroll: ScrollState, horizontal: Boolean): Modifier = drawWithContent {
  if (!scroll.canScrollForward) return@drawWithContent drawContent()
  // In una finestra bassa (telefono di lato con la tastiera aperta) la fascia non copre il campo in cui si scrive.
  val band = minOf(MoreContentFade.toPx(), (if (horizontal) size.width else size.height) / 4f)
  val colors = listOf(Color.Black, Color.Transparent)
  drawIntoCanvas { canvas ->
    canvas.saveLayer(size.toRect(), Paint())
    drawContent()
    if (!horizontal) {
      val top = size.height - band
      drawRect(Brush.verticalGradient(colors, top, size.height), Offset(0f, top), Size(size.width, band), blendMode = BlendMode.DstIn)
    } else if (layoutDirection == LayoutDirection.Rtl) {
      drawRect(Brush.horizontalGradient(colors.reversed(), 0f, band), Offset.Zero, Size(band, size.height), blendMode = BlendMode.DstIn)
    } else {
      val left = size.width - band
      drawRect(Brush.horizontalGradient(colors, left, size.width), Offset(left, 0f), Size(band, size.height), blendMode = BlendMode.DstIn)
    }
    canvas.restore()
  }
}

private val MoreContentFade = 32.dp

// Dove sta la sfumatura di [fadeMore], per le prove: non disegna e non prende il tocco.
@Composable
private fun BoxScope.MoreContent(horizontal: Boolean) {
  Box(Modifier.matchParentSize()) {
    if (horizontal) {
      Spacer(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(MoreContentFade).testTag(FluidShareInTags.MoreFiles))
    } else {
      Spacer(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(MoreContentFade).testTag(FluidShareInTags.MoreRows))
    }
  }
}

// Misura le alternative con i vincoli e i caratteri reali, ma colloca solo quella visibile.
// Nessuna correzione al fotogramma dopo e nessun secondo bersaglio per il dito o TalkBack.
@Composable
private fun SharedSpace(
  showFirst: Boolean,
  first: @Composable () -> Unit,
  second: @Composable () -> Unit,
) {
  val hidden = Modifier.clearAndSetSemantics {}
  Layout(content = {
    Box(if (showFirst) Modifier else hidden) { first() }
    Box(if (showFirst) hidden else Modifier) { second() }
  }) { items, constraints ->
    val a = items[0].measure(constraints)
    val b = items[1].measure(constraints)
    val active = if (showFirst) a else b
    val h = maxOf(a.height, b.height)
    layout(maxOf(a.width, b.width), h) {
      active.placeRelative(0, (h - active.height) / 2)
    }
  }
}

@Composable
private fun CopyAndName(state: FluidShareInState, labels: FluidShareInLabels, editableName: Boolean) {
  val status = statusText(state, labels, state.failed)
  val files = (state.incoming as? FluidIncoming.Files)?.files
  val copying = state.phase == FluidShareInPhase.Copying
  if (files == null || state.phase == FluidShareInPhase.Nothing) {
    ShareStatus(status)
    return
  }
  // E-164 · «Copio…» e «Nome» occupano lo stesso posto. Anche senza campo conserviamo
  // la riga e la barra. La fine della copia non può spostare «Dove» sotto un dito già posato.
  SharedSpace(showFirst = copying, first = {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      if (copying) {
        ShareStatus(status)
        FluidProgressBar(progress = { state.progress?.fraction ?: 0f })
      } else {
        Text(labels.copying.format(files.size, files.size), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(4.dp))
      }
    }
  }, second = {
    if (editableName && files.size == 1) {
      Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleNameField(state, state.single?.file?.name.orEmpty(), labels)
      }
    }
  })
  if (!copying && status.isNotEmpty()) ShareStatus(status)
}

@Composable
private fun ShareStatus(status: String) {
  FluidGlassContentTransition(
    targetState = status,
    modifier = Modifier.fillMaxWidth().testTag(FluidShareInTags.Status).semantics { liveRegion = LiveRegionMode.Polite },
    blurReference = 20.dp,
    contentAlignment = Alignment.CenterStart,
  ) { text ->
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** La riga di stato sotto l'anteprima. */
internal fun statusText(state: FluidShareInState, labels: FluidShareInLabels, failed: Boolean): String {
  if (failed) return labels.failed
  val rejected = state.rejected.takeIf { it.isNotEmpty() }?.joinToString(", ") { copy ->
    // F8.97 (E-72) · Il nome dell'altra app ripulito come quello delle copie: niente controlli, niente cambi di direzione.
    "${fluidDisplayName(copy.source.name)} (${copyProblemText(state, copy, labels)})"
  }
  val base = when (state.phase) {
    FluidShareInPhase.Reading -> labels.reading
    FluidShareInPhase.Copying -> labels.copying.format(((state.progress?.fileIndex ?: 0) + 1), (state.progress?.fileCount ?: 1))
    FluidShareInPhase.Saving -> labels.saving
    FluidShareInPhase.Saved -> labels.saved
    FluidShareInPhase.Nothing -> when (val problem = (state.incoming as? FluidIncoming.Unsupported)?.problem) {
      FluidShareInProblem.UnsafeUri -> {
        val names = (state.incoming as? FluidIncoming.Unsupported)?.names.orEmpty()
        labels.rejected.format(
          if (names.isEmpty()) labels.unsafe
          else names.joinToString(", ") { "${fluidDisplayName(it)} (${labels.unsafe})" },
        )
      }
      null -> labels.nothing
      else -> "${labels.nothing} (${problemText(problem, labels)})"
    }
    FluidShareInPhase.Ready -> ""
  }
  return listOfNotNull(base.takeIf { it.isNotEmpty() }, rejected?.let { labels.rejected.format(it) }).joinToString("\n")
}

/** F8.88 (E-56) · Il motivo di una copia: «permesso scaduto» se «Riprova» ha visto che il permesso non c'è più. */
internal fun copyProblemText(state: FluidShareInState, copy: FluidCopiedFile, labels: FluidShareInLabels): String =
  if (copy.source.uri in state.gone) labels.permissionGone else problemText(copy.problem, labels)

internal fun problemText(problem: FluidShareInProblem?, labels: FluidShareInLabels): String = when (problem) {
  FluidShareInProblem.TooLarge -> labels.tooLarge
  FluidShareInProblem.TooMany -> labels.tooMany
  FluidShareInProblem.TypeNotAccepted -> labels.typeNotAccepted
  FluidShareInProblem.Unreadable -> labels.unreadable
  FluidShareInProblem.UnsafeUri -> labels.unsafe
  FluidShareInProblem.NotAShare -> labels.notAShare
  FluidShareInProblem.Empty -> labels.empty
  FluidShareInProblem.NoSpace -> labels.noSpace
  null -> ""
}

@Composable
private fun IncomingPreview(state: FluidShareInState, labels: FluidShareInLabels) {
  // F8.53: le dimensioni dei file nella Locale delle parole, come la tessera di serie.
  val locale = fluidFormatLocale()
  val shape = ContinuousCornerShape(FluidRadius.Card)
  when (val now = state.incoming) {
    is FluidIncoming.Text -> Column(
      Modifier.testTag(FluidShareInTags.Preview).fillMaxWidth().clip(shape)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(14.dp),
    ) {
      if (now.selection) Text(labels.textSelection, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
      now.subject?.let { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold) }
      Text(now.text, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
    }
    is FluidIncoming.Link -> Row(
      Modifier.testTag(FluidShareInTags.Preview).fillMaxWidth().clip(shape)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidIcon(FluidIcons.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(now.title ?: hostOf(now.url), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(now.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    is FluidIncoming.Files -> BoxWithConstraints(Modifier.fillMaxWidth()) {
      val scroll = rememberScrollState()
      val gap = 8.dp
      val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
      val many = now.files.size > 1
      // E-163 · I pesi ripartiscono anche i pixel dispari. Su uno schermo stretto una
      // scheda non supera mai la larghezza della finestra che la mostra.
      val fits = !many || (180.dp * scale + gap) * now.files.size <= maxWidth + gap
      val cardWidth = minOf(maxWidth, 220.dp * scale)
      Row(
        Modifier.testTag(FluidShareInTags.Preview).fillMaxWidth()
          .then(if (fits) Modifier else Modifier.fadeMore(scroll, horizontal = true).horizontalScroll(scroll)),
        horizontalArrangement = Arrangement.spacedBy(gap),
      ) {
        now.files.forEach { file ->
          val copy = state.copies.firstOrNull { it.source.uri == file.uri }
          val name = fluidDisplayName(file.name)
          val status = when {
            copy?.ok == true -> FluidFileStatus.Ready
            copy != null || file.refused || file.notGranted -> FluidFileStatus.Failed
            else -> FluidFileStatus.Remote
          }
          val width = if (fits) Modifier.weight(1f) else Modifier.width(cardWidth)
          Column(width.semantics(mergeDescendants = true) {}) {
            if (many) {
              MultipleFilePreview(name, file.mimeType, file.sizeBytes?.let { fluidFormatFileSize(it, locale) }, status)
            } else {
              FluidFileTile(name, onClick = {}, mimeType = file.mimeType, sizeBytes = file.sizeBytes, status = status, locale = locale)
            }
            if (copy?.ok == false) {
              Text(
                copyProblemText(state, copy, labels),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
              )
            }
          }
        }
      }
      if (!fits && scroll.canScrollForward) MoreContent(horizontal = true)
    }
    else -> Unit
  }
}

// Una sola lettura per scheda, senza un falso pulsante «Apri». Il nome può occupare
// tutte le righe necessarie, compresa l'estensione. Anche la misura e lo stato vanno a capo.
@Composable
private fun MultipleFilePreview(name: String, mime: String?, size: String?, status: FluidFileStatus) {
  val labels = LocalFluidLabels.current
  val kind = remember(name, mime) { FluidFileKind.from(mime, name) }
  val warning = kind == FluidFileKind.Executable
  Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    FluidToneTile(if (warning) FluidTone.Warning else FluidTone.Primary) {
      FluidIcon(fluidFileGlyph(kind, name, mime), contentDescription = null)
    }
    Column(Modifier.weight(1f)) {
      Text(name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
      if (warning) Text(labels.fileExecutable, style = MaterialTheme.typography.bodySmall)
      val style = MaterialTheme.typography.bodySmall
      val color = MaterialTheme.colorScheme.onSurfaceVariant
      val waiting = if (status == FluidFileStatus.Failed) labels.fileFailed else labels.fileRemote
      SharedSpace(showFirst = status == FluidFileStatus.Ready, first = {
        Text(listOfNotNull(size, labels.fileReady).joinToString(" · "), style = style, color = color)
      }, second = {
        Text(listOfNotNull(size, waiting).joinToString(" · "), style = style, color = color)
      })
    }
  }
}

/**
 * F8.88 (E-54) · Il nome del file solo, con l'estensione protetta: si scrive il nome, l'estensione si vede dopo in grigio
 * e il cursore non ci entra. Il testo sta nello stato dell'arrivo (resta dopo una ricreazione, come la copia).
 */
@Composable
private fun SingleNameField(state: FluidShareInState, fileName: String, labels: FluidShareInLabels) {
  val (stem, extension) = remember(fileName) { fluidSplitName(fileName) }
  val tint = MaterialTheme.colorScheme.onSurfaceVariant
  val suffix = remember(extension, tint) { FluidShareInExtensionSuffix(extension, tint) }
  Text(labels.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
  FluidTextField(
    value = state.nameStem ?: stem,
    onValueChange = { state.nameStem = it },
    modifier = Modifier.testTag(FluidShareInTags.Name),
    enabled = state.phase == FluidShareInPhase.Ready,
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
    visualTransformation = suffix,
  )
}

/**
 * F8.88 (E-54) · L'estensione dopo il nome, in grigio, fuori dal testo che si scrive: le posizioni del nome restano
 * quelle, e una posizione nell'estensione torna in fondo al nome.
 */
internal class FluidShareInExtensionSuffix(private val extension: String, private val color: Color) : VisualTransformation {
  override fun filter(text: AnnotatedString): TransformedText {
    if (extension.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
    val length = text.length
    val out = buildAnnotatedString {
      append(text)
      withStyle(SpanStyle(color = color)) { append(extension) }
    }
    return TransformedText(out, object : OffsetMapping {
      override fun originalToTransformed(offset: Int): Int = offset
      override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, length)
    })
  }

  override fun equals(other: Any?): Boolean = other is FluidShareInExtensionSuffix && other.extension == extension && other.color == color
  override fun hashCode(): Int = extension.hashCode() * 31 + color.hashCode()
}

private fun hostOf(url: String): String = runCatching { android.net.Uri.parse(url).host }.getOrNull()?.removePrefix("www.") ?: url

/** La pausa sulla spunta di «Salvato» prima di chiudere. A occhio, 24 novembre 2026. */
internal const val FluidShareInSavedMillis: Long = 500L

/** Quanto un elenco di destinazioni può restare vuoto prima che il foglio dica che la scelta non c'è. A occhio. */
internal const val FluidShareInEmptyListMillis: Long = 1_000L

/** La molla dell'uscita: smorzamento critico, rigidezza 400 (a occhio, 24 novembre 2026). */
internal const val FluidShareInExitStiffness: Float = 400f

/** Il foglio trascinato giu' oltre 110 dp, o lanciato oltre 900 dp/s, si chiude: gli stessi numeri di FluidGlassSheet. */
internal val FluidShareInDismissDistance = 110.dp

/**
 * Quanto il foglio degli arrivi continua sotto il bordo dello schermo: 48 dp. Abbastanza perche' il bordo del vetro, e il
 * suo riflesso, stiano fuori vista anche con un dito che lo tira un poco in su. A occhio, 25 novembre 2026.
 */
internal val FluidShareInOverhang = 48.dp
internal val FluidShareInDismissVelocity = 900.dp

// E-161 · Android dichiara la disponibilità, non la resa sulle lettere dell'altra finestra.
// Anche senza sfocatura, col velo chiaro al 23% restano al massimo 10 livelli su 255 fra nero e bianco.
internal const val FluidShareInFrostedFill: Float = 0.95f
internal const val FluidShareInSolidFill: Float = 0.97f

@Composable
private fun rememberShareInBlur(context: Context): Boolean {
  if (Build.VERSION.SDK_INT < 31) return false
  var enabled by remember(context) { mutableStateOf(FluidShareInWindow.blurAvailable(context)) }
  DisposableEffect(context) {
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    val listener = Consumer<Boolean> { enabled = it }
    val registered = wm != null && runCatching { wm.addCrossWindowBlurEnabledListener(listener) }.isSuccess
    if (!registered) enabled = false
    onDispose {
      if (registered) runCatching { wm?.removeCrossWindowBlurEnabledListener(listener) }
    }
  }
  return enabled
}

/**
 * La finestra dell'attivita' che riceve (4.0, F8.10): trasparente sopra l'app di partenza, da bordo a bordo, con la
 * sfocatura di sistema dietro (Android 12 e oltre, `FLAG_BLUR_BEHIND`) quando il dispositivo la permette. Da chiamare
 * in `onCreate`, prima di `setContent`, in un'attivita' col tema `Theme.FluidShareIn`.
 *
 * La barra di navigazione resta trasparente, come nella finestra principale delle app dell'engine: il foglio ci passa
 * sotto col suo materiale e tiene i tasti sopra coi margini della barra. Niente velo di contrasto: il velo bianco al 90%
 * che Android stende sotto la maniglia dei gesti su una barra chiara era una fascia sopra il foglio.
 */
object FluidShareInWindow {
  /** Il raggio della sfocatura dietro, a occhio (24 novembre 2026): quanto basta perche' il testo dietro non si legga. */
  const val BlurDp: Float = 24f

  fun install(activity: Activity) {
    val window = activity.window
    // La decorazione si costruisce adesso. Costruita dopo, da `setContent`, rileggerebbe dal tema il velo di contrasto
    // (`enforceNavigationBarContrast`, vero di serie) e rimetterebbe la fascia spenta qui sotto: il tablet il 25 novembre
    // 2026, una fascia a 251 (il velo al 90% sopra il foglio a 215) su tutta la larghezza.
    window.decorView
    WindowCompat.setDecorFitsSystemWindows(window, false)
    if (Build.VERSION.SDK_INT >= 29) {
      window.isNavigationBarContrastEnforced = false
      window.isStatusBarContrastEnforced = false
    }
    // Lascia la richiesta alla finestra anche se Android parte col risparmio energetico:
    // quando riattiva la sfocatura può applicarla subito, senza ricreare la decorazione.
    if (Build.VERSION.SDK_INT >= 31) {
      window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
      window.attributes = window.attributes.also {
        it.blurBehindRadius = (BlurDp * activity.resources.displayMetrics.density).toInt()
      }
    }
  }

  /** Vero se Android dichiara attiva la sfocatura fra finestre (Android 12 e oltre). */
  fun blurAvailable(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false
    return runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
  }
}

/**
 * Le scorciatoie di condivisione (4.0, F8.10): le ultime destinazioni scelte compaiono in alto nel foglio di Android,
 * come i suggerimenti di iOS. L'ordine lo decide Android, non l'app. L'app dichiara in `res/xml/shortcuts.xml` un
 * `<share-target>` con la sua attivita' e la stessa [category], e mette il meta-data `android.app.shortcuts` su
 * un'attivita' di lancio.
 */
object FluidShareInShortcuts {
  /** Pubblica (o rinfresca) [destination] come destinazione di condivisione verso [activity]. */
  fun publish(context: Context, destination: FluidShareInDestination, activity: Class<out Activity>, category: String) {
    val icon = IconCompat.createWithResource(context, context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_share)
    val shortcut = ShortcutInfoCompat.Builder(context, shortcutId(destination.id))
      .setShortLabel(destination.title)
      .setLongLived(true)
      .setIcon(icon)
      .setCategories(setOf(category))
      .setIntent(Intent(Intent.ACTION_DEFAULT).setClass(context, activity))
      .build()
    runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
  }

  /** La destinazione chiesta dalla scorciatoia che ha aperto l'attivita', se e' una delle nostre. */
  fun destinationOf(intent: Intent?): String? = runCatching {
    intent?.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID)?.takeIf { it.startsWith(Prefix) }?.removePrefix(Prefix)
  }.getOrNull()

  internal const val Prefix = "fluid-share-in:"
  internal fun shortcutId(id: String): String = Prefix + id
}
