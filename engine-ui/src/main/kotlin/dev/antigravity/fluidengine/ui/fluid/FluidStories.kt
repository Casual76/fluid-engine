package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronLeft
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Pause
import dev.antigravity.fluidengine.ui.fluid.icons.PlayArrow
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.LocalFluidStatusBarSide
import dev.antigravity.fluidengine.ui.theme.fluidOpaqueThemeBackground
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.tanh
import kotlinx.coroutines.launch

// F8.99 (FY-10 di Fluidify) · Il visore di storie: una pagina a tutto schermo sopra tutto (tab bar e mini player
// compresi), senza barra in alto, con le barre di avanzamento, il tasto pausa e il tasto chiudi; tocco a destra avanti e a
// sinistra indietro (rovesciato da destra a sinistra), il dito tenuto fermo che ferma la storia e nasconde le barre, il
// dito che trascina giù e chiude. Generico: il Wrapped di Fluidify è il primo caso, ma le storie servono anche alle novità
// di un'app, al riepilogo del mese, all'anno in Pampa. L'app dà il contenuto di ogni storia, il suo fondo e i suoi colori;
// il visore pensa al resto (barre, gesti, tempi, Indietro, inset del sistema, l'aptica se l'app la chiede).
//
// **Come entra e come esce.** Una voce dell'host dei modali (`FluidGlassModalHost`), come la pagina intera e il visore di
// immagini: sta sopra la tab bar e il mini player perché l'host sta sopra di loro, e dall'host prende Indietro (anche
// predittivo), il fuoco, la pagina sotto nascosta a TalkBack, lo stato salvato a una rotazione. **Sale dal basso e scende
// in basso**, come ogni cosa che si chiude trascinando giù (la regola dei fogli, M1): la strada d'uscita è quella del dito.
// Non nasce da un tasto (non c'è una sorgente che diventa la storia: le storie si aprono da una riga, da un tasto, da una
// notifica), e non sfuma: è opaca come una pagina. Col movimento ridotto c'è o non c'è, come ogni modale dell'host.
//
// **Fra una storia e l'altra** le due storie scorrono accanto, opache, senza mai sovrapporsi (una pagina in arrivo non
// sfuma: le regole delle pagine), sulla molla `FluidMotion.storyTravel`; lo sfondo vivo resta fermo e cambia colore piano
// (FY-11). Col movimento ridotto la nuova prende il posto della vecchia con una dissolvenza breve
// (`FluidMotion.StoryFadeMillis`): niente scorre.

/**
 * F8.99 · Una storia di [FluidStories].
 *
 * @param key chi è la storia, stabile (un id): tiene lo stato di [content] con la sua storia.
 * @param description quello che TalkBack legge della storia, intero e in ordine («Hai ascoltato 12.345 minuti, più del 92%
 *   di chi ascolta»). Il contenuto disegnato è muto per TalkBack: il testo grande, i numeri che contano, le copertine si
 *   leggono una volta sola, da qui.
 * @param durationMillis quanto resta la storia prima della successiva, di serie [FluidStoriesDefaults.DurationMillis]. Il
 *   «Tempo per agire» di Android la allunga (mai la accorcia); con TalkBack la storia non va avanti da sola.
 * @param ground il fondo della storia; nullo: il fondo del tema.
 * @param accent l'accento della storia (lo sfondo vivo, i numeri); nullo: il primario del tema.
 * @param ink il colore del testo e delle barre sopra la storia; nullo: il bianco o il nero, quello che si legge su [ground].
 * @param background un fondo disegnato dall'app al posto dello sfondo vivo coi colori della storia (una foto, un video, una
 *   tinta piatta). Scorre con la storia.
 * @param footer quello che sta in fondo alla storia e si tocca (il tasto «Ascolta la canzone»): resta raggiungibile da
 *   TalkBack, con le sue parole. Scorre con la storia.
 * @param content le parole e le immagini della storia, sotto le barre e sopra [footer], nello spazio sicuro dello schermo.
 */
@Immutable
class FluidStory(
  val key: Any,
  val description: String,
  val durationMillis: Long = FluidStoriesDefaults.DurationMillis,
  val ground: Color? = null,
  val accent: Color? = null,
  val ink: Color? = null,
  val background: (@Composable FluidStoryScope.() -> Unit)? = null,
  val footer: (@Composable FluidStoryScope.() -> Unit)? = null,
  val content: @Composable FluidStoryScope.() -> Unit,
)

/** F8.99 · Quello che una storia sa di sé mentre si disegna: dove sta, i suoi colori, se è quella che si legge. */
@Stable
interface FluidStoryScope {
  /** La posizione della storia, da 0. */
  val index: Int

  /** Il fondo della storia (dato, o quello del tema). */
  val ground: Color

  /** L'accento della storia (dato, o il primario del tema). */
  val accent: Color

  /** Il colore del testo sulla storia (dato, o quello che si legge sul fondo). È anche `LocalContentColor`. */
  val ink: Color

  /** Vero per la storia che si legge; falso per quella che entra o esce mentre scorrono. */
  val isCurrent: Boolean

  /** Il movimento ridotto: un'animazione dell'app nella storia (un numero che conta) qui va al valore finale. */
  val reducedMotion: Boolean
}

@Immutable
private data class StoryScope(
  override val index: Int,
  override val ground: Color,
  override val accent: Color,
  override val ink: Color,
  override val isCurrent: Boolean,
  override val reducedMotion: Boolean,
) : FluidStoryScope

/**
 * F8.99 · Lo stato di [FluidStories]: la storia che si legge ([index]), quanto ne è passato ([progress]), la pausa del
 * tasto ([paused]) e il dito tenuto fermo ([held]). L'app lo legge per quello che fa accanto alle storie (la musica di una
 * storia, che si ferma con la pausa e continua sotto il dito), e lo muove con [next], [previous], [goTo], [pause],
 * [resume]. La storia e la pausa si salvano a una rotazione; a ogni apertura si riparte da [initialIndex].
 */
@Stable
class FluidStoriesState internal constructor(val initialIndex: Int, index: Int, paused: Boolean) {
  /** La storia che si legge, da 0. */
  var index: Int by mutableIntStateOf(index.coerceAtLeast(0))
    private set

  /** In pausa col tasto (o da [pause]): una scelta, che vale anche per la musica di una storia. */
  var paused: Boolean by mutableStateOf(paused)
    private set

  /** Un dito tenuto fermo sulla storia: uno sguardo, la storia aspetta. */
  var held: Boolean by mutableStateOf(false)
    internal set

  /** Le barre in alto nascoste, perché il dito tiene ferma la storia da più di una pressione lunga. */
  var barsHidden: Boolean by mutableStateOf(false)
    internal set

  internal val progressState = mutableFloatStateOf(0f)

  /** Quanto è passato della storia che si legge, da 0 a 1. Cambia a ogni fotogramma: leggerlo nel disegno. */
  val progress: Float get() = progressState.floatValue

  /** Le storie: lo scrive il visore. */
  internal var count: Int = 0

  /** Dopo l'ultima: lo scrive il visore (chiude). */
  internal var onEnd: () -> Unit = {}

  /** Le storie sono in scena: lo scrive il visore. */
  internal var shown: Boolean by mutableStateOf(false)

  /**
   * R36 · MG-06 · `onFinished` è già scattato per questo arrivo in fondo: altri «Successiva» sull'ultima storia ferma a 1f
   * (il tocco, l'azione di TalkBack, l'orologio) non lo richiamano. Si azzera solo lasciando la fine ([previous], [goTo],
   * [next] verso un'altra storia) o a una nuova apertura ([restart]); si salva con la storia a una rotazione.
   */
  internal var finishedFired: Boolean = false

  /** La storia dopo; dopo l'ultima le storie si chiudono. */
  fun next() {
    if (count <= 0) return
    if (index >= count - 1) {
      onEnd()
    } else {
      progressState.floatValue = 0f
      finishedFired = false
      index += 1
    }
  }

  /** La storia prima; sulla prima, la stessa da capo. */
  fun previous() {
    progressState.floatValue = 0f
    finishedFired = false
    if (index > 0) index -= 1
  }

  /** La storia [target] (da 0), da capo. */
  fun goTo(target: Int) {
    progressState.floatValue = 0f
    finishedFired = false
    index = target.coerceIn(0, (count - 1).coerceAtLeast(0))
  }

  /** Ferma la storia (come il tasto pausa). */
  fun pause() {
    paused = true
  }

  /** Riprende la storia. */
  fun resume() {
    paused = false
  }

  internal fun togglePause() {
    paused = !paused
  }

  /** Una nuova apertura: da [initialIndex], da capo, senza pausa. */
  internal fun restart() {
    progressState.floatValue = 0f
    index = initialIndex.coerceAtLeast(0)
    paused = false
    held = false
    barsHidden = false
    finishedFired = false
  }

  companion object {
    /**
     * Salva la storia e la pausa (una rotazione, il tema, la lingua). R36 · MG-06: anche se `onFinished` è già scattato
     * in fondo, così dopo una rotazione non scatta una seconda volta (un salvataggio di prima, senza, vale «no»).
     */
    val Saver: Saver<FluidStoriesState, Any> = listSaver(
      save = { listOf(it.initialIndex, it.index, if (it.paused) 1 else 0, if (it.finishedFired) 1 else 0) },
      restore = { saved ->
        FluidStoriesState(saved[0], saved[1], saved[2] == 1).also { it.finishedFired = saved.getOrNull(3) == 1 }
      },
    )
  }
}

/** F8.99 · Lo stato di [FluidStories], salvato a una rotazione; a ogni apertura si riparte da [initialIndex]. */
@Composable
fun rememberFluidStoriesState(initialIndex: Int = 0): FluidStoriesState =
  rememberSaveable(saver = FluidStoriesState.Saver) { FluidStoriesState(initialIndex, initialIndex, paused = false) }

/**
 * F8.99 · Le parole che il visore dice da sé: le azioni di TalkBack e i nomi dei tasti. Di serie (F8.53) quelle della
 * lingua del telefono, italiano se è italiano e inglese negli altri casi; `FluidStoriesLabels()` è l'italiano, [english]
 * l'inglese. Un'app in più lingue le dà dalle sue risorse.
 */
@Immutable
data class FluidStoriesLabels(
  val next: String = "Successiva",
  val previous: String = "Precedente",
  val pause: String = "Pausa",
  val resume: String = "Riprendi",
  val close: String = "Chiudi",
  val paused: String = "In pausa",
  val position: (index: Int, count: Int) -> String = { n, total -> "Storia $n di $total" },
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidStoriesLabels() }, { english() })

    /** Le parole di una lingua: `FluidStoriesLabels()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidStoriesLabels = ByLanguage.of(language)

    /** Le stesse parole in inglese. */
    fun english(): FluidStoriesLabels = FluidStoriesLabels(
      next = "Next",
      previous = "Previous",
      pause = "Pause",
      resume = "Resume",
      close = "Close",
      paused = "Paused",
      position = { n, total -> "Story $n of $total" },
    )
  }
}

/** F8.99 · I numeri di [FluidStories]. */
object FluidStoriesDefaults {
  /** Quanto resta una storia di serie: 7 s, come le storie del Wrapped di Fluidify. */
  const val DurationMillis: Long = 7_000L

  /** La parte dello schermo, dal lato d'inizio, dove un tocco torna indietro: un terzo. Il resto va avanti. */
  const val BackTapFraction: Float = 1f / 3f

  /**
   * Il trascinamento giù che chiude: 110 dp, o una spinta da 900 dp/s, come il foglio. Meno, e la storia torna su con la
   * molla del foglio, dalla velocità del dito.
   */
  val DismissDistance: Dp = 110.dp

  /** La spinta verso il basso che chiude anche prima di [DismissDistance]. */
  val DismissVelocity: Dp = 900.dp

  /** Trascinata in su, la storia cede al più di tanto (un elastico), e torna: in su non si chiude niente. */
  val RubberBand: Dp = 48.dp

  /** La larghezza massima di barre e contenuto su uno schermo largo: il fondo resta a tutto schermo. */
  val ContentMaxWidth: Dp = 560.dp

  /** Le barre di avanzamento: alte 3 dp, 3 dp fra l'una e l'altra, 12 dp dai lati e 8 dall'alto. */
  val BarHeight: Dp = 3.dp
  val BarGap: Dp = 3.dp
  val BarEdge: Dp = 12.dp
  val BarTop: Dp = 8.dp

  /** I tasti tondi: 48 dp da toccare (la misura minima di Android), il tondo da 38, il simbolo da 20. */
  val ButtonSize: Dp = 48.dp
  val ButtonFace: Dp = 38.dp
  val ButtonGlyph: Dp = 20.dp

  /** Quanto è alto in tutto quello che sta sopra il contenuto: barre e riga dei tasti. */
  val ChromeHeight: Dp = BarTop + BarHeight + 6.dp + ButtonSize + 6.dp

  /** La tinta del tondo dei tasti e il fondo delle barre, sopra l'inchiostro della storia. */
  const val ButtonFaceAlpha: Float = 0.14f
  const val BarTrackAlpha: Float = 0.28f
}

/** F8.99 · I tag dei test di [FluidStories]. */
object FluidStoriesTags {
  const val Root = "fluid-stories"
  const val Story = "fluid-stories:storia"
  const val Progress = "fluid-stories:avanzamento"
  const val Chrome = "fluid-stories:barre"
  const val Pause = "fluid-stories:pausa"
  const val Close = "fluid-stories:chiudi"
  const val Previous = "fluid-stories:precedente"
  const val Next = "fluid-stories:successiva"

  /** La pagina della storia [index] (quella che scorre). */
  fun page(index: Int): String = "fluid-stories:pagina:$index"
}

/**
 * F8.99 (FY-10) · Il visore di storie: [stories] una dopo l'altra, a tutto schermo **sopra tutto** (la tab bar e il mini
 * player compresi), senza barra in alto. Sta nell'host dei modali (`FluidGlassModalHost`): senza host non si apre, come
 * ogni portale. Va tenuto in composizione e aperto e chiuso con [visible] (con un `if` attorno l'uscita sarebbe un taglio).
 *
 * - **In cima** una barra di avanzamento per storia, il titolo ([title]), i tasti dell'app ([actions], per esempio «Muto»),
 *   la pausa e la chiusura.
 * - **I gesti**: un tocco nei due terzi dal lato della fine va avanti, nel terzo d'inizio torna indietro (rovesciato nelle
 *   lingue da destra a sinistra); il dito tenuto fermo ferma la storia, e dopo una pressione lunga nasconde le barre;
 *   trascinare giù chiude (oltre 110 dp o con una spinta), meno di così la storia torna su dalla velocità del dito; in su
 *   cede solo un poco. Indietro chiude.
 * - **I tempi**: ogni storia dura [FluidStory.durationMillis], allungata dal «Tempo per agire» di Android
 *   (`getRecommendedTimeoutMillis`). Si ferma in pausa, sotto il dito, coperta (l'app non in primo piano) e mentre la si
 *   trascina; **con TalkBack non va avanti da sola**, il tasto e l'azione di pausa non compaiono e in fondo compaiono
 *   «Precedente» e «Successiva». Dopo l'ultima, se c'è [onFinished] lo chiama **una volta** lasciando aperto il visore
 *   (sulla storia finale a 100%: altri «Successiva» in fondo non lo richiamano, MG-06); altrimenti le storie si chiudono
 *   ([onDismissRequest]).
 * - **TalkBack** legge la storia dalla sua [FluidStory.description] (e la rilegge quando la storia cambia), e ha le azioni
 *   «Successiva», «Precedente», «Chiudi» (più «Pausa»/«Riprendi» quando l'avanzamento automatico è attivo).
 * - **Il movimento ridotto**: niente scorre, le storie si danno il cambio con una dissolvenza breve.
 * - **Le barre di sistema** prendono il colore che si legge sul fondo della storia, e tornano com'erano alla chiusura.
 * - [hapticOnChange]: un colpo leggero (`Tick`) a ogni cambio di storia. Di serie niente.
 *
 * ```kotlin
 * val stories = remember(feed) { feed.map { s -> FluidStory(key = s.id, description = s.spoken, ground = s.ground,
 *   accent = s.accent) { StoryWords(s) } } }
 * FluidStories(visible = open, stories = stories, onDismissRequest = { open = false }, title = "Wrapped 2026")
 * FluidStories(visible = open, stories = stories, onDismissRequest = { open = false }, onFinished = { fine = true })
 * ```
 *
 * @param onFinished R36 (MG-06) · cosa fare quando l'ultima storia arriva in fondo, al posto della chiusura: il visore resta
 *   aperto sulla storia finale piena, l'app mostra il suo seguito (e lo chiude lei con [visible]). Scatta una volta per
 *   arrivo: torna a valere solo lasciando la fine (indietro, un'altra storia) o a una nuova apertura. Null: dopo l'ultima
 *   le storie si chiudono, come nell'altra firma. **Senza valore di serie, di proposito** (come `largeTitleMaxLines` di
 *   `FluidScreen`): nessuna chiamata R35, per nome, per posizione (anche con [actions] fra le parentesi, una lambda senza
 *   parametri o `null`) o con la lambda in coda, arriva qui; questa firma si sceglie solo scrivendolo. Sta prima di
 *   [labels], dove una chiamata R35 per posizione passa un [FluidStoriesLabels] e mai una lambda, così le due firme non
 *   si contendono mai la stessa chiamata; la lambda in coda resta [actions] in tutte e due.
 */
@Composable
fun FluidStories(
  visible: Boolean,
  stories: List<FluidStory>,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  state: FluidStoriesState = rememberFluidStoriesState(),
  title: String? = null,
  paneTitle: String? = title,
  hapticOnChange: Boolean = false,
  onFinished: (() -> Unit)?,
  labels: FluidStoriesLabels = FluidStoriesLabels.of(fluidLanguage()),
  actions: (@Composable RowScope.(story: FluidStoryScope) -> Unit)? = null,
) {
  if (stories.isEmpty()) return
  // A ogni apertura vera si riparte dalla prima; dopo una ricreazione (era già aperto) no: il segno si salva.
  var opened by rememberSaveable { mutableStateOf(false) }
  if (visible && !opened) {
    state.restart()
    opened = true
  } else if (!visible && opened) {
    opened = false
  }
  SideEffect {
    state.count = stories.size
    state.shown = visible
  }
  FluidGlassModalPortalEntry(
    visible = visible,
    onDismissRequest = onDismissRequest,
    origin = { null },
    presentation = FluidGlassModalPresentation.FullScreen,
    paneTitle = paneTitle,
    paneTint = null,
    footer = null,
    pageColor = null,
    source = null,
    mode = FluidPresentationMode.Modal,
    immersive = true,
  ) {
    FluidStoriesBody(stories, state, onDismissRequest, onFinished, modifier, title, labels, hapticOnChange, actions)
  }
}

/**
 * [FluidStories] che dopo l'ultima storia si chiude ([onDismissRequest]): la firma della R35, intera e visibile (anche nel
 * bytecode), per le chiamate per nome, per posizione (anche con [actions] fra le parentesi) e con la lambda in coda, che
 * resta [actions]. Per restare aperti in fondo, l'altra firma con `onFinished`.
 */
@Composable
fun FluidStories(
  visible: Boolean,
  stories: List<FluidStory>,
  onDismissRequest: () -> Unit,
  modifier: Modifier = Modifier,
  state: FluidStoriesState = rememberFluidStoriesState(),
  title: String? = null,
  paneTitle: String? = title,
  hapticOnChange: Boolean = false,
  labels: FluidStoriesLabels = FluidStoriesLabels.of(fluidLanguage()),
  actions: (@Composable RowScope.(story: FluidStoryScope) -> Unit)? = null,
) = FluidStories(
  visible = visible,
  stories = stories,
  onDismissRequest = onDismissRequest,
  modifier = modifier,
  state = state,
  title = title,
  paneTitle = paneTitle,
  hapticOnChange = hapticOnChange,
  onFinished = null,
  labels = labels,
  actions = actions,
)

/** Il visore dentro la voce dell'host: fondo, storie, barre, gesti, tempi. */
@Composable
private fun FluidStoriesBody(
  stories: List<FluidStory>,
  state: FluidStoriesState,
  onDismissRequest: () -> Unit,
  onFinished: (() -> Unit)?,
  modifier: Modifier,
  title: String?,
  labels: FluidStoriesLabels,
  hapticOnChange: Boolean,
  actions: (@Composable RowScope.(story: FluidStoryScope) -> Unit)?,
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val haptics = LocalFluidHaptics.current
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val count = stories.size
  val index = state.index.coerceIn(0, count - 1)
  val story = stories[index]

  val themeGround = fluidOpaqueThemeBackground()
  val themeAccent = MaterialTheme.colorScheme.primary
  val themeInk = MaterialTheme.colorScheme.onBackground
  fun scopeOf(i: Int, current: Boolean): StoryScope {
    val s = stories[i]
    val ground = s.ground ?: themeGround
    return StoryScope(
      index = i,
      ground = ground,
      accent = s.accent ?: themeAccent,
      ink = s.ink ?: if (s.ground == null) themeInk else fluidStoryInkOn(ground),
      isCurrent = current,
      reducedMotion = reduced,
    )
  }
  val currentScope = scopeOf(index, current = true)

  // Chiudere è una richiesta all'app, una volta sola: dopo, il tempo si ferma e i gesti non fanno più niente.
  var closing by remember { mutableStateOf(false) }
  val close: () -> Unit = {
    if (!closing) {
      closing = true
      onDismissRequest()
    }
  }
  val currentOnFinished by rememberUpdatedState(onFinished)
  val hasOnFinished = onFinished != null
  SideEffect {
    state.onEnd = fluidStoriesEndHandler(
      state = state,
      onFinished = if (hasOnFinished) ({ currentOnFinished?.invoke() }) else null,
      close = close,
    )
  }

  // TalkBack e il «Tempo per agire».
  val accessibility = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
  val talkBack = rememberTouchExploration(accessibility)
  val duration = remember(story.durationMillis, accessibility) {
    fluidStoryMillis(story.durationMillis, accessibility?.let { manager -> { ms: Int -> recommendedTimeout(manager, ms) } })
  }
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val resumed = lifecycle.isAtLeast(Lifecycle.State.RESUMED)

  // Il trascinamento giù: la distanza vera del dito (`pull`), che l'elastico piega solo in su.
  val pull = remember { Animatable(0f) }
  var dragging by remember { mutableStateOf(false) }
  val dismissPx = with(density) { FluidStoriesDefaults.DismissDistance.toPx() }
  val dismissVelocityPx = with(density) { FluidStoriesDefaults.DismissVelocity.toPx() }
  val rubberPx = with(density) { FluidStoriesDefaults.RubberBand.toPx() }

  // MG-06 · Quando `onFinished` tiene aperto il visore sull'ultima storia gia' arrivata a 1f, l'orologio si ferma
  // senza ricomporre a ogni fotogramma durante la riproduzione normale (`derivedStateOf`).
  val atLastEnd by remember(state, index, count) {
    derivedStateOf { index >= count - 1 && state.progressState.floatValue >= 1f }
  }
  val running = fluidStoriesTimerRunning(
    shown = state.shown,
    paused = state.paused,
    held = state.held,
    talkBack = talkBack,
    resumed = resumed,
    closing = closing,
    dragging = dragging,
    atLastEnd = atLastEnd,
  )
  // L'orologio della storia: dai fotogrammi, così una pausa la ferma dov'è e la scala delle animazioni non cambia quanto
  // si legge una storia.
  LaunchedEffect(index, running, duration) {
    if (!running) return@LaunchedEffect
    var last = withFrameMillis { it }
    while (true) {
      val now = withFrameMillis { it }
      val p = (state.progressState.floatValue + (now - last).toFloat() / duration).coerceAtMost(1f)
      state.progressState.floatValue = p
      last = now
      if (p >= 1f) {
        state.next()
        break
      }
    }
  }

  // Un colpo leggero a ogni cambio di storia, se l'app lo chiede (non all'apertura).
  val announced = remember { intArrayOf(index) }
  LaunchedEffect(index) {
    if (announced[0] != index) {
      announced[0] = index
      if (hapticOnChange) haptics.play(FluidHapticEvent.Tick)
    }
  }

  // R7-C4 (W4 6, FY-51 di Fluidify): le icone di sistema seguono l'inchiostro della storia (anche quello dato dall'app),
  // non una soglia sul fondo: con l'inchiostro scuro sul verde, prima l'ora restava bianca.
  StoriesSystemBars(darkGround = fluidStoryInkIsLight(currentScope.ink), active = state.shown && !closing)

  val pauseLabel = if (state.paused) labels.resume else labels.pause
  val storyActions = fluidStoriesCustomActions(
    labels = labels,
    paused = state.paused,
    talkBack = talkBack,
    onNext = { state.next() },
    onPrevious = { state.previous() },
    onTogglePause = { state.togglePause() },
    onClose = close,
  )

  Box(
    modifier = modifier
      .fillMaxSize()
      .graphicsLayer {
        val y = fluidStoriesPullOffset(pull.value, rubberPx)
        translationY = y
        // Spostata dal dito, la storia è una carta con gli angoli del foglio; ferma, tocca i bordi dello schermo.
        clip = y != 0f
        shape = StoryCardShape
      }
      // Dopo lo spostamento: il nodo sta dove si vede (anche per TalkBack, che disegna il riquadro lì).
      .testTag(FluidStoriesTags.Root),
  ) {
    // Il fondo comune: lo sfondo vivo coi colori della storia che si legge, che cambiano piano (FY-11). Una storia col suo
    // fondo ([FluidStory.background]) lo copre.
    FluidLiveBackgroundCanvas(
      background = FluidLiveBackground.Aurora,
      ground = currentScope.ground,
      accent = currentScope.accent,
      modifier = Modifier.fillMaxSize(),
      intensity = FluidStoriesAuroraIntensity,
    )

    // Le storie, coi gesti. Il nodo che TalkBack legge è questo, stabile: la descrizione cambia con la storia e si rilegge.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .semantics {
          contentDescription = story.description
          stateDescription = fluidStoriesStateDescription(
            paused = state.paused,
            talkBack = talkBack,
            index = index,
            count = count,
            labels = labels,
          )
          liveRegion = LiveRegionMode.Polite
          customActions = storyActions
        }
        .testTag(FluidStoriesTags.Story)
        .pointerInput(rtl, count) {
          storyGestures(
            rtl = rtl,
            onPress = { if (!closing) state.held = true },
            onLongPress = { if (state.held) state.barsHidden = true },
            onRelease = {
              state.held = false
              state.barsHidden = false
            },
            onTap = { back ->
              if (!closing) {
                if (back) state.previous() else state.next()
              }
            },
            onDragStart = { dragging = true },
            onDrag = { dy -> if (!closing) scope.launch { pull.snapTo(pull.value + dy) } },
            onDragEnd = { velocity ->
              dragging = false
              if (closing) return@storyGestures
              if (fluidStoriesPullCloses(pull.value, velocity, dismissPx, dismissVelocityPx)) {
                close()
                // La storia continua la strada del dito, con la sua velocità, mentre l'host la porta giù.
                scope.launch { pull.animateTo(pull.value + size.height, FluidMotion.SheetSettle, initialVelocity = velocity) }
              } else {
                scope.launch { pull.animateTo(0f, FluidMotion.SheetSettle, initialVelocity = velocity) }
              }
            },
          )
        },
    ) {
      StoryPages(
        stories = stories,
        index = index,
        reduced = reduced,
        rtl = rtl,
        talkBack = talkBack,
        scopeOf = ::scopeOf,
      )
    }

    // In cima: le barre e i tasti. Nascoste sotto il dito tenuto fermo.
    val chromeAlpha by animateFloatAsState(
      targetValue = if (state.barsHidden) 0f else 1f,
      animationSpec = FluidMotion.crossFade(FluidMotion.StoryFadeMillis),
      label = "fluidStoriesChrome",
    )
    CompositionLocalProvider(LocalContentColor provides currentScope.ink) {
      Column(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
          .widthIn(max = FluidStoriesDefaults.ContentMaxWidth)
          .fillMaxWidth()
          .testTag(FluidStoriesTags.Chrome)
          .graphicsLayer { alpha = chromeAlpha },
      ) {
        StoryProgressBars(count = count, index = index, progress = { state.progress }, ink = currentScope.ink, labels = labels)
        Row(
          modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(Modifier.weight(1f)) {
            if (title != null) {
              Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = currentScope.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
              )
            }
          }
          actions?.invoke(this, currentScope)
          if (fluidStoriesShowsPauseControl(talkBack)) {
            StoryRoundButton(
              icon = if (state.paused) FluidIcons.PlayArrow else FluidIcons.Pause,
              label = pauseLabel,
              ink = currentScope.ink,
              tag = FluidStoriesTags.Pause,
              onClick = { state.togglePause() },
            )
          }
          StoryRoundButton(
            icon = FluidIcons.Close,
            label = labels.close,
            ink = currentScope.ink,
            tag = FluidStoriesTags.Close,
            onClick = close,
          )
        }
      }

      // Con TalkBack i tocchi sui lati non si trovano: due tasti sì.
      if (talkBack) {
        Row(
          modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .widthIn(max = FluidStoriesDefaults.ContentMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          StoryRoundButton(
            icon = if (rtl) FluidIcons.ChevronRight else FluidIcons.ChevronLeft,
            label = labels.previous,
            ink = currentScope.ink,
            tag = FluidStoriesTags.Previous,
            onClick = { state.previous() },
          )
          StoryRoundButton(
            icon = if (rtl) FluidIcons.ChevronLeft else FluidIcons.ChevronRight,
            label = labels.next,
            ink = currentScope.ink,
            tag = FluidStoriesTags.Next,
            onClick = { state.next() },
          )
        }
      }
    }
  }
}

/** La forma della storia spostata dal dito: gli angoli del foglio. */
private val StoryCardShape = ContinuousCornerShape(FluidRadius.Sheet).fluidClipShape

/** Quanto colore ha lo sfondo vivo sotto le storie: abbastanza da vedersi, non tanto da coprire le parole. */
private const val FluidStoriesAuroraIntensity = 0.55f

/**
 * Le pagine delle storie: quella che si legge e, mentre scorrono, quella accanto. Col movimento ridotto una sola, che
 * prende il posto della vecchia con una dissolvenza breve.
 */
@Composable
private fun StoryPages(
  stories: List<FluidStory>,
  index: Int,
  reduced: Boolean,
  rtl: Boolean,
  talkBack: Boolean,
  scopeOf: (Int, Boolean) -> StoryScope,
) {
  if (reduced) {
    Crossfade(
      targetState = index,
      animationSpec = FluidMotion.crossFade(FluidMotion.StoryFadeMillis),
      label = "fluidStoriesFade",
    ) { shown ->
      StoryPage(stories[shown], scopeOf(shown, shown == index), talkBack, Modifier.testTag(FluidStoriesTags.page(shown)))
    }
    return
  }
  // La posizione che si vede, in storie: scorre verso [index] con la molla delle storie, e un tocco a metà riparte da lì.
  val position = remember { Animatable(index.toFloat()) }
  LaunchedEffect(index) {
    position.animateTo(index.toFloat(), FluidMotion.storyTravel())
  }
  // Le pagine da comporre cambiano solo quando la posizione passa un intero: lo scorrimento si legge nel disegno.
  val range by remember {
    derivedStateOf {
      val p = position.value
      val first = floor(p).toInt()
      val last = if (p == first.toFloat()) first else first + 1
      first..last
    }
  }
  val direction = if (rtl) -1f else 1f
  // M-211: solo gli indici buoni, senza `continue` davanti a `key`: la pagina che resta a schermo non si rifà.
  for (i in maxOf(range.first, 0)..minOf(range.last, stories.lastIndex)) {
    key(stories[i].key) {
      StoryPage(
        story = stories[i],
        scope = scopeOf(i, i == index),
        talkBack = talkBack,
        modifier = Modifier
          .graphicsLayer { translationX = (i - position.value) * size.width * direction }
          .testTag(FluidStoriesTags.page(i)),
      )
    }
  }
}

/** Una storia: il suo fondo, le sue parole (mute per TalkBack: le dice la descrizione) e quello che si tocca in fondo. */
@Composable
private fun StoryPage(story: FluidStory, scope: StoryScope, talkBack: Boolean, modifier: Modifier) {
  Box(modifier.fillMaxSize()) {
    story.background?.let { background ->
      Box(Modifier.fillMaxSize().clearAndSetSemantics { }) { background(scope) }
    }
    CompositionLocalProvider(LocalContentColor provides scope.ink) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .padding(top = FluidStoriesDefaults.ChromeHeight)
          .padding(bottom = if (talkBack) FluidStoriesDefaults.ButtonSize + 16.dp else 0.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        StoryArea(Modifier.weight(1f)) { story.content(scope) }
        story.footer?.let { footer ->
          Box(
            modifier = Modifier
              .widthIn(max = FluidStoriesDefaults.ContentMaxWidth)
              .fillMaxWidth()
              // Quella che entra o esce mentre scorrono non si raggiunge: si tocca solo la storia che si legge.
              .then(if (scope.isCurrent) Modifier else Modifier.clearAndSetSemantics { }),
          ) { footer(scope) }
        }
      }
    }
  }
}

/** Lo spazio delle parole di una storia: largo al più [FluidStoriesDefaults.ContentMaxWidth], muto per TalkBack. */
@Composable
private fun ColumnScope.StoryArea(modifier: Modifier, content: @Composable () -> Unit) {
  Box(
    modifier = modifier
      .widthIn(max = FluidStoriesDefaults.ContentMaxWidth)
      .fillMaxWidth()
      .clearAndSetSemantics { },
  ) { content() }
}

/**
 * Le barre di avanzamento: una per storia, piene quelle lette, a metà quella che si legge (il valore si legge nel disegno:
 * l'orologio non ricompone), vuote le altre. Si riempiono dal lato d'inizio, anche da destra a sinistra. Per TalkBack un
 * nodo solo: «Storia 2 di 5».
 */
@Composable
private fun StoryProgressBars(count: Int, index: Int, progress: () -> Float, ink: Color, labels: FluidStoriesLabels) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(start = FluidStoriesDefaults.BarEdge, end = FluidStoriesDefaults.BarEdge, top = FluidStoriesDefaults.BarTop)
      .testTag(FluidStoriesTags.Progress)
      .clearAndSetSemantics { contentDescription = labels.position(index + 1, count) },
    horizontalArrangement = Arrangement.spacedBy(FluidStoriesDefaults.BarGap),
  ) {
    val track = ink.copy(alpha = FluidStoriesDefaults.BarTrackAlpha)
    repeat(count) { n ->
      Box(
        modifier = Modifier
          .weight(1f)
          .height(FluidStoriesDefaults.BarHeight)
          .fluidClip(FluidCapsuleShape)
          .background(track)
          .drawBehind {
            val fill = when {
              n < index -> 1f
              n == index -> progress().coerceIn(0f, 1f)
              else -> 0f
            }
            if (fill > 0f) {
              val width = size.width * fill
              val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
              drawRect(ink, topLeft = Offset(left, 0f), size = Size(width, size.height))
            }
          },
      )
    }
  }
}

/** Un tasto tondo sopra la storia: 48 dp da toccare, un tondo velato dell'inchiostro, il simbolo. Non è vetro. */
@Composable
private fun StoryRoundButton(icon: ImageVector, label: String, ink: Color, tag: String, onClick: () -> Unit) {
  Box(
    modifier = Modifier
      .testTag(tag)
      .size(FluidStoriesDefaults.ButtonSize)
      .fluidPressable(onClick = onClick, role = Role.Button, feedback = FluidPressFeedback.ExpandRound)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    Box(
      Modifier
        .size(FluidStoriesDefaults.ButtonFace)
        .fluidClip(FluidCapsuleShape)
        .background(ink.copy(alpha = FluidStoriesDefaults.ButtonFaceAlpha)),
    )
    FluidIcon(icon, contentDescription = null, tint = ink, size = FluidStoriesDefaults.ButtonGlyph)
  }
}

/**
 * Le icone della barra di stato e la maniglia dei gesti del colore che si legge sul fondo della storia, finché le storie
 * sono in scena; poi tornano quelle di prima (la copertura del tema, come il visore di file).
 *
 * R7-C4 · Le scrive **solo il tema** che governa la finestra ([LocalFluidStatusBarSide]): le storie chiedono una copertura
 * e la tolgono, niente di più. Fino alla R7 la copertura della maniglia non arrivava alla finestra (il tema la leggeva solo
 * a un cambio di configurazione): la maniglia restava quella di prima sopra le storie e, dopo una rotazione a storie aperte,
 * restava quella delle storie anche dopo averle chiuse. Un'app non deve scriverle da sé sopra le storie.
 */
@Composable
private fun StoriesSystemBars(darkGround: Boolean, active: Boolean) {
  val side = LocalFluidStatusBarSide.current ?: return
  val owner = remember { Any() }
  LaunchedEffect(side, active, darkGround) {
    if (active) {
      side.cover(owner, darkUnder = darkGround)
      side.coverNavigation(owner, light = !darkGround)
    } else {
      side.uncover(owner)
      side.uncoverNavigation(owner)
    }
  }
  DisposableEffect(side) {
    onDispose {
      side.uncover(owner)
      side.uncoverNavigation(owner)
    }
  }
}

/** TalkBack (l'esplorazione al tocco) acceso, seguito mentre cambia. */
@Composable
private fun rememberTouchExploration(manager: AccessibilityManager?): Boolean {
  var on by remember(manager) { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
  DisposableEffect(manager) {
    val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
    manager?.addTouchExplorationStateChangeListener(listener)
    on = manager?.isTouchExplorationEnabled == true
    onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
  }
  return on
}

/** Il «Tempo per agire» di Android per una cosa da leggere che dura [millis], da Android 10. */
private fun recommendedTimeout(manager: AccessibilityManager, millis: Int): Int =
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
    manager.getRecommendedTimeoutMillis(millis, AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_ICONS)
  } else {
    millis
  }

/**
 * F8.99 · Il colore del testo su un fondo dato: il bianco, o il nero all'87%.
 *
 * R7-C4 (W4 6, FY-51 di Fluidify) · Si sceglie quello col **contrasto più alto** sul fondo (il nero all'87% come si vede
 * davvero, fuso col fondo), come `highestContrastContent` del tema. Fino alla R7 decideva una soglia di luminanza a 0,5:
 * sui fondi intermedi vinceva il bianco anche dove si legge male, per esempio 3,54:1 su `#888888` (il nero 5,92:1), 1,92:1
 * sul verde `#1ED760` (il nero 10,94:1), 2,62:1 su `#A0A0A0`. Sui fondi chiari e su quelli scuri non cambia niente.
 */
internal fun fluidStoryInkOn(ground: Color): Color {
  val opaque = ground.copy(alpha = 1f)
  val dark = Color.Black.copy(alpha = 0.87f)
  return if (fluidContrastRatio(dark.compositeOver(opaque), opaque) >= fluidContrastRatio(Color.White, opaque)) dark else Color.White
}

/**
 * R7-C4 · Vero se l'inchiostro [ink] è chiaro, cioè se sotto c'è un fondo scuro e le icone di sistema vanno chiare: il lato
 * da cui sta più lontano, il bianco o il nero (per il contrasto WCAG il punto di mezzo è la luminanza 0,18, non 0,5).
 */
internal fun fluidStoryInkIsLight(ink: Color): Boolean {
  val opaque = ink.copy(alpha = 1f)
  return fluidContrastRatio(opaque, Color.Black) > fluidContrastRatio(opaque, Color.White)
}

/**
 * F8.99 · Quanto dura una storia di [base] ms: il «Tempo per agire» di Android ([recommended], nullo senza il servizio)
 * la allunga, mai la accorcia.
 */
internal fun fluidStoryMillis(base: Long, recommended: ((Int) -> Int)?): Long {
  val asked = base.coerceIn(1L, Int.MAX_VALUE.toLong())
  val system = recommended?.invoke(asked.toInt())?.toLong() ?: asked
  return max(asked, system)
}

/**
 * F8.99 · Vero se un tocco in [x] (su una larghezza [width]) torna alla storia prima: il terzo dal lato d'inizio, cioè a
 * sinistra, o a destra nelle lingue da destra a sinistra ([rtl]).
 */
internal fun fluidStoryTapGoesBack(x: Float, width: Float, rtl: Boolean): Boolean {
  val edge = width * FluidStoriesDefaults.BackTapFraction
  return if (rtl) x > width - edge else x < edge
}

/**
 * F8.99 · Dove sta la storia trascinata di [raw] pixel: giù segue il dito pari pari; su cede come un elastico, al più
 * [rubberPx].
 */
internal fun fluidStoriesPullOffset(raw: Float, rubberPx: Float): Float =
  if (raw >= 0f || rubberPx <= 0f) raw else -rubberPx * tanh(-raw / rubberPx)

/**
 * MG-06 · Cosa fa `state.onEnd` dopo l'ultima storia: con [onFinished] ferma la barra a 1f e notifica l'app senza
 * chiudere il visore; senza, chiude come sempre con [close].
 *
 * R36 · MG-06 · La notifica è una per arrivo in fondo ([FluidStoriesState.finishedFired]): tocchi ripetuti, l'azione
 * «Successiva» di TalkBack o l'orologio sull'ultima storia già a 1f tengono la barra piena e basta.
 */
internal fun fluidStoriesEndHandler(
  state: FluidStoriesState,
  onFinished: (() -> Unit)?,
  close: () -> Unit,
): () -> Unit = if (onFinished != null) {
  {
    state.progressState.floatValue = 1f
    if (!state.finishedFired) {
      state.finishedFired = true
      onFinished()
    }
  }
} else {
  close
}

/** MG-06 · Vero solo quando l'orologio della storia deve avanzare (mai con TalkBack o a fine corsa dell'ultima storia). */
internal fun fluidStoriesTimerRunning(
  shown: Boolean,
  paused: Boolean,
  held: Boolean,
  talkBack: Boolean,
  resumed: Boolean,
  closing: Boolean,
  dragging: Boolean,
  atLastEnd: Boolean,
): Boolean = shown && !paused && !held && !talkBack && resumed && !closing && !dragging && !atLastEnd

/** MG-06 · Con TalkBack l'avanzamento automatico è già spento: il controllo di pausa è ridondante e si omette. */
internal fun fluidStoriesShowsPauseControl(talkBack: Boolean): Boolean = !talkBack

/** MG-06 · Stato vocale coerente: con TalkBack attivo non annuncia «In pausa» (il timer non gira mai). */
internal fun fluidStoriesStateDescription(
  paused: Boolean,
  talkBack: Boolean,
  index: Int,
  count: Int,
  labels: FluidStoriesLabels,
): String = if (paused && !talkBack) labels.paused else labels.position(index + 1, count)

/** MG-06 · Azioni accessibili sulla storia: con TalkBack attivo omette «Pausa»/«Riprendi». */
internal fun fluidStoriesCustomActions(
  labels: FluidStoriesLabels,
  paused: Boolean,
  talkBack: Boolean,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onTogglePause: () -> Unit,
  onClose: () -> Unit,
): List<CustomAccessibilityAction> = buildList {
  add(CustomAccessibilityAction(labels.next) { onNext(); true })
  add(CustomAccessibilityAction(labels.previous) { onPrevious(); true })
  if (fluidStoriesShowsPauseControl(talkBack)) {
    add(CustomAccessibilityAction(if (paused) labels.resume else labels.pause) { onTogglePause(); true })
  }
  add(CustomAccessibilityAction(labels.close) { onClose(); true })
}

/**
 * F8.99 · Vero se il trascinamento lasciato a [raw] pixel con la velocità [velocity] (pixel al secondo, giù positiva)
 * chiude: oltre [distancePx], o con una spinta giù oltre [velocityPx]. In su mai.
 */
internal fun fluidStoriesPullCloses(raw: Float, velocity: Float, distancePx: Float, velocityPx: Float): Boolean =
  raw > 0f && (raw > distancePx || velocity > velocityPx)

/**
 * I gesti sulle storie, in una sola lettura del dito: il contatto ferma la storia ([onPress]); dopo una pressione lunga le
 * barre si nascondono ([onLongPress]); un trascinamento verticale oltre la soglia è il trascinamento ([onDrag], in pixel,
 * e [onDragEnd] con la velocità); un dito che si alza senza essersi mosso e prima della pressione lunga è un tocco
 * ([onTap], vero per tornare indietro). Un tocco preso da un figlio (il tasto in fondo) non è un tocco delle storie.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.storyGestures(
  rtl: Boolean,
  onPress: () -> Unit,
  onLongPress: () -> Unit,
  onRelease: () -> Unit,
  onTap: (back: Boolean) -> Unit,
  onDragStart: () -> Unit,
  onDrag: (Float) -> Unit,
  onDragEnd: (Float) -> Unit,
) {
  val slop = viewConfiguration.touchSlop
  val longPress = viewConfiguration.longPressTimeoutMillis
  awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    onPress()
    val tracker = VelocityTracker()
    tracker.addPointerInputChange(down)
    var longPressed = false
    var dragging = false
    var moved = false
    var last: PointerInputChange = down
    try {
      while (true) {
        val waiting = !longPressed && !dragging && !moved
        val remaining = longPress - (last.uptimeMillis - down.uptimeMillis)
        val event = if (waiting && remaining > 0) {
          withTimeoutOrNull(remaining) { awaitPointerEvent() }
        } else {
          awaitPointerEvent()
        }
        if (event == null) {
          longPressed = true
          onLongPress()
          continue
        }
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        last = change
        tracker.addPointerInputChange(change)
        if (change.changedToUp()) {
          when {
            dragging -> onDragEnd(tracker.calculateVelocity().y)
            !longPressed && !moved && !change.isConsumed -> onTap(fluidStoryTapGoesBack(change.position.x, size.width.toFloat(), rtl))
          }
          return@awaitEachGesture
        }
        val travel = change.position - down.position
        if (dragging) {
          onDrag(change.positionChange().y)
          change.consume()
        } else if (!moved && (abs(travel.x) > slop || abs(travel.y) > slop)) {
          moved = true
          if (abs(travel.y) > abs(travel.x) && !change.isConsumed) {
            // Il trascinamento comincia oltre la soglia: la storia parte da lì sotto il dito, senza saltare la soglia.
            dragging = true
            onDragStart()
            onDrag(travel.y - (if (travel.y > 0) slop else -slop))
            change.consume()
          }
        }
      }
      // Il dito è sparito senza alzarsi (un annullo): niente tocco; il trascinamento torna.
      if (dragging) onDragEnd(0f)
    } finally {
      onRelease()
    }
  }
}
