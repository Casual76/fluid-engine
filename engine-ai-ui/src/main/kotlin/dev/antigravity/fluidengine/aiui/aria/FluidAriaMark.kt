package dev.antigravity.fluidengine.aiui.aria

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.antigravity.fluidengine.aiui.R
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPearl
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentFluidReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassAmbient
import dev.antigravity.fluidengine.ui.fluid.rememberGlassSampling
import dev.antigravity.fluidengine.ui.glass.backdrop.drawPlainBackdrop
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Che cosa la Perla posa fuori da sé: quattro numeri, da zero in su, che lo shader legge senza cambiare.
 * - [contact] un'ombra scura, stretta al bordo;
 * - [veil] un velo scuro, largo e leggero;
 * - [light] **la luce che passa**: il colore della goccia che si posa dalla parte opposta alla luce, come sotto un
 *   vetro colorato;
 * - [glow] l'alone tutto attorno (si vede sul buio).
 *
 * Ombre e luce cadono dalla parte opposta alla luce e si spostano con lei. Da piccola sono quasi spente da sole: a
 * 20–24 dp restano tre decimi di questi numeri, e l'alone non c'è.
 *
 * Di serie è [OfLight], la scelta di Alessio del 29 novembre 2026 fra le quattro del secondo giro del prototipo: niente
 * ombra scura, solo la luce che passa. Sono numeri apposta, perché un ritocco non tocchi lo shader.
 */
@Immutable
data class FluidAriaShadow(val contact: Float, val veil: Float, val light: Float, val glow: Float) {
  companion object {
    /** «Di luce»: niente ombra scura, il colore che passa attraverso la goccia. Il valore di serie. */
    val OfLight: FluidAriaShadow = FluidAriaShadow(contact = 0.06f, veil = 0f, light = 0.62f, glow = 0.5f)

    /** «Leggera»: un'ombra sottile al bordo e un velo quasi invisibile, senza luce che passa. */
    val Soft: FluidAriaShadow = FluidAriaShadow(contact = 0.2f, veil = 0.085f, light = 0f, glow = 0.45f)

    /** «Nessuna»: la goccia si stacca dal fondo solo col filo di luce e col suo colore; resta un filo d'alone sul buio. */
    val None: FluidAriaShadow = FluidAriaShadow(contact = 0f, veil = 0f, light = 0f, glow = 0.3f)
  }
}

/**
 * Le parole che TalkBack dice per la Perla: una frase per stato, detta quando lo stato cambia. A riposo dice solo il
 * nome. Come le altre `Fluid*Strings`: un'app tradotta le passa tutte.
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano su un telefono (o un'app) in italiano, inglese in tutti
 * gli altri casi ([of]). `FluidAriaStrings()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidAriaStrings(
  val idle: String = "Aria",
  val listening: String = "Aria ti ascolta",
  val thinking: String = "Aria sta pensando",
  val usingTools: String = "Aria sta usando uno strumento",
  val answering: String = "Aria sta scrivendo la risposta",
  val done: String = "Aria: risposta pronta",
  val error: String = "Aria: qualcosa non è andato",
) {
  /** La frase di [state]. */
  fun describe(state: FluidAriaState): String = when (state) {
    FluidAriaState.Idle -> idle
    FluidAriaState.Listening -> listening
    FluidAriaState.Thinking -> thinking
    FluidAriaState.UsingTools -> usingTools
    FluidAriaState.Answering -> answering
    FluidAriaState.Done -> done
    FluidAriaState.Error -> error
  }

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidAriaStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidAriaStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidAriaStrings = ByLanguage.of(language)

    /** Le stesse parole in inglese: dalla F8.53 sono già quelle di serie su un telefono che non è in italiano. */
    fun english(): FluidAriaStrings = FluidAriaStrings(
      idle = "Aria",
      listening = "Aria is listening",
      thinking = "Aria is thinking",
      usingTools = "Aria is using a tool",
      answering = "Aria is writing the answer",
      done = "Aria: answer ready",
      error = "Aria: something went wrong",
    )
  }
}

/** Le misure e i valori di serie di [FluidAriaMark]. */
object FluidAriaMarkDefaults {
  /** In una barra o nella pillola di stato sopra il campo. Fino a 26 dp la Perla è «piccola»: meno pezzi, niente lente. */
  val Small: Dp = 24.dp

  /** Rimpicciolita, nel posto che la pagina sceglie per lei. Fino a 56 dp la Perla è «media». */
  val Medium: Dp = 36.dp

  /** In un foglio o in una pagina: tutti i dettagli, il respiro continuo a riposo. */
  val Large: Dp = 96.dp

  /** Nessuna voce: il `level` di serie. */
  val Silent: () -> Float = { 0f }

  /** L'ombra di serie: «Di luce». */
  val Shadow: FluidAriaShadow = FluidAriaShadow.OfLight

  /**
   * Le parole di serie di TalkBack della Perla (F8.53, K-07.8 della Fluid Keyboard): quelle della lingua del processo
   * ([FluidLanguage.current]), italiane su un telefono italiano e inglesi su tutti gli altri. Prima erano sempre italiane.
   * Dentro una composizione [FluidAriaMark] usa quelle della composizione (`FluidAriaStrings.of(fluidLanguage())`);
   * per l'italiano fisso c'è `FluidAriaStrings()`.
   */
  val Strings: FluidAriaStrings get() = FluidAriaStrings.of(FluidLanguage.current)
}

/**
 * La Perla, il logo vivo di Aria: una goccia di vetro liquido che cambia forma con quello che Aria sta facendo.
 *
 * Gli si dice **lo stato** ([state]) e **la misura** ([size]); il resto lo fa da sola.
 * - **I passaggi.** Da qualunque stato a qualunque altro, anche a metà di un altro passaggio: i pezzi sono tenuti da
 *   molle e ogni stato dice solo dove vogliono stare, quindi non c'è mai un taglio. Lo stesso quando cambia [size]: fra
 *   piccola, media e grande i pezzi in più si fondono nella goccia.
 * - **La materia.** Su Android 13 e oltre è vetro liquido: le gocce si fondono come i menu liquidi dell'engine, piegano
 *   quello che hanno dietro ([backdrop]), hanno un filo di luce sul bordo e un colore loro che scorre dentro. Sotto
 *   Android 13, o se il compilatore del dispositivo rifiuta gli shader: le stesse sagome, colorate e pulite, senza vetro.
 * - **Il costo.** Da piccola (fino a 26 dp) non legge lo sfondo. A riposo respira piano, a trenta fotogrammi al
 *   secondo: da grande sempre, da media e da piccola solo sul gradino più alto della scala automatica del vetro e
 *   senza risparmio energetico (F9.15c); sugli altri gradini non chiede fotogrammi, sta ferma e si sveglia per un
 *   gesto ogni sei o sette secondi; chi la vuole viva anche lì lo chiede con [breathe] (R39, K-11). I passi del
 *   respiro si segnano come vita d'ambiente: per il vetro la pagina resta
 *   ferma. In [FluidAriaState.Done] e [FluidAriaState.Error], finito l'arrivo, sta ferma e si sveglia
 *   per il suo segnale (un cerchio o un battito ogni due secondi e mezzo, un piccolo no ogni tre): tre volte, poi
 *   resta ferma. Quando non si vede (fuori dallo schermo, pagina in secondo piano) il ciclo si ferma.
 * - **«Riduci movimento».** Una posa ferma per stato; i cambi di stato restano, senza animazione.
 * - **Chiaro e scuro.** La tinta della goccia segue il lato del vetro su cui sta (o del tema): quando quel lato gira ci
 *   arriva sfumando, in tre decimi di secondo come una lastra, e mai di colpo. Una Perla ferma ci arriva subito.
 * - **Il primo fotogramma.** Il verdetto del compilatore sul programma della goccia si chiede in composizione, mai nel
 *   disegno, e la Perla chiede da sola il riscaldamento del vetro; chi sa che Aria arriverà più tardi può chiederlo
 *   prima, con [FluidAriaWarmUp].
 * - **TalkBack.** Un nodo solo, con lo stato a parole ([strings]): lo dice quando lo stato cambia, non a ogni
 *   fotogramma. A riposo dice solo «Aria».
 *
 * **Una sola Perla animata per pagina** (regola di Alessio, 29 novembre 2026). Se nella stessa finestra ce n'è più
 * d'una con [animated] vero, si muove l'ultima arrivata: le altre vanno alla posa ferma del loro stato, e riprendono
 * quando lei esce. Per un elenco o una tavola si passa [animated] falso.
 *
 * **Niente scritte.** La Perla è solo il logo; la frase di stato («Guardo nel registro…») la scrive chi la impagina, e
 * solo in chat. Da rimpicciolita c'è lei sola.
 *
 * Occupa un quadrato [size] × [size]; luce e alone escono dal quadrato per un quarto del lato al massimo, da ogni
 * parte, senza allargare il layout (un genitore che ritaglia li taglia). Il tocco non è suo: chi la vuole toccabile le
 * mette attorno il suo tasto.
 *
 * @param state che cosa sta facendo Aria. Da uno stato dell'assistente: `AssistantState.ariaState()`.
 * @param size il lato. Le tre misure di riferimento sono in [FluidAriaMarkDefaults]; va bene qualunque misura.
 * @param level la voce in ingresso, da 0 a 1: conta solo in [FluidAriaState.Listening]. È una lambda letta **solo nel
 *   ciclo dei fotogrammi**: chi le passa il flusso del microfono a cinquanta hertz non fa ricomporre nessuno.
 * @param backdrop la sorgente del vetro che la goccia piega. Di serie è quella giusta per il posto in cui si trova, come
 *   per gli altri controlli dell'engine: dentro il corpo di una pagina il fondo della pagina (il solo sfondo, senza il
 *   contenuto), sopra la pagina (una barra, un foglio, un tasto che galleggia) il corpo che ha sotto. Dentro una barra o
 *   una pillola di vetro la Perla campiona da sola il materiale del pannello. Chi ne passa una sua **non passi una
 *   sorgente che contiene la Perla stessa**: una goccia che piega la propria immagine è un riflesso che non si ferma.
 *   Con `null`, da piccola, con «Riduci trasparenza» o col contrasto alto non piega niente e usa la sua tinta.
 * @param animated falso per la posa ferma dello stato (tavole, elenchi, anteprime): non chiede mai fotogrammi.
 * @param announce vero perché TalkBack dica lo stato; falso dove un testo accanto lo dice già, se no lo si sente due
 *   volte (la pillola di stato in chat).
 * @param shadow che cosa la goccia posa fuori da sé: di serie la luce che passa, senza ombra scura.
 * @param poke R39 (K-11) · **il tuffo a richiesta**: a ogni cambio di questo valore (confrontato con `equals`) la
 *   Perla fa una volta il tuffo del riposo, la piccola che si tuffa nella grande e riesce, in mezzo secondo. Va bene
 *   qualunque valore che cambia quando serve: un contatore che sale a ogni tocco, l'id di un evento. Il valore con cui
 *   la Perla nasce non conta (niente tuffo vecchio quando arriva); col movimento ridotto, fuori dallo schermo, con la
 *   pagina in secondo piano, con [animated] falso o se non è la Perla che si muove nella pagina il cambio passa senza
 *   tuffo, e non si recupera dopo. Si vede a riposo ([FluidAriaState.Idle]), che è la posa del tuffo. È lo stesso
 *   tuffo che «Chiedi ad Aria» fa per il logo toccato: se i due arrivano nello stesso fotogramma il tuffo è uno.
 *   Di serie `null`, e la Perla non tuffa mai a richiesta.
 * @param breathe R39 (K-11) · **il respiro esplicito**: vero perché la Perla respiri a riposo anche da piccola e da
 *   media **senza il gradino più alto del vetro** (sui dispositivi senza sfocatura il gradino non arriva mai). È lo
 *   stesso respiro della Perla grande, allo stesso ritmo e allo stesso costo: trenta passi al secondo segnati come vita
 *   d'ambiente, nessun fotogramma in più fra un passo e l'altro (lo misura `R39K11BreathCostTest`). Restano le regole
 *   di ogni movimento della Perla: niente col movimento ridotto, fuori dallo schermo, in secondo piano o con [animated]
 *   falso, e solo a riposo (in «finito», da piccola e da media, tre segnali e poi ferma). Non guarda il risparmio
 *   energetico: è una scelta dell'app. Di serie falso: il respiro segue il gradino del vetro, com'era (F9.15c); da
 *   grande respira sempre.
 */
@Composable
fun FluidAriaMark(
  state: FluidAriaState,
  modifier: Modifier = Modifier,
  size: Dp = FluidAriaMarkDefaults.Medium,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  backdrop: GlassBackdropState? = currentCanvasBackdrop() ?: LocalGlassBackdrop.current,
  animated: Boolean = true,
  announce: Boolean = true,
  strings: FluidAriaStrings = FluidAriaStrings.of(fluidLanguage()),
  shadow: FluidAriaShadow = FluidAriaMarkDefaults.Shadow,
  poke: Any? = null,
  breathe: Boolean = false,
) {
  val density = LocalDensity.current.density
  val motion = LocalFluidMotionPolicy.current
  val reduced = motion.reducedMotion
  val backdropLum = if (GlassDefaults.isDarkSurface()) AriaPearl.DarkBackdrop else AriaPearl.LightBackdrop
  val dense = currentFluidReduceTransparency() || LocalFluidSystemContrast.current >= FluidSystemContrast.High
  val sizeClass = AriaPearlSize.of(size.value)
  val queued = LocalAriaQueued.current
  val pearl = remember { AriaPearl(state, sizeClass) }
  // Il respiro a riposo (F9.15c, scelta di Alessio del 30 novembre): da grande sempre; da media e da piccola solo dove
  // il vetro concede la vita d'ambiente, cioè sul gradino più alto della sua scala automatica e senza risparmio
  // energetico. Sugli altri gradini la Perla sta ferma fra un gesto e l'altro, com'era. In «finito», da media e da
  // piccola, non respira su nessun gradino: il segnale torna tre volte e poi è ferma (lo decide la simulazione).
  // R39 (K-11): con `breathe` l'app lo chiede lei, senza il gradino; il permesso del vetro allora non si legge nemmeno.
  val ambient = rememberFluidGlassAmbient()
  val breathing = sizeClass == AriaPearlSize.Large || breathe || ambient.allowed
  pearl.ambient = ambient
  // Il verdetto del compilatore sul corpo della goccia, qui e non nel disegno: la prima volta può compilare (una volta
  // per processo), poi è una lettura. Falso sotto Android 13 o su un rifiuto: il disegno a sagome.
  val shaded = FluidGlassPearl.bodyUsable()

  var visible by remember { mutableStateOf(false) }
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val canMove = animated && !reduced && motion.durationScale > 0f && visible && lifecycle.isAtLeast(Lifecycle.State.STARTED)
  val stage = LocalAriaStage.current
  DisposableEffect(stage, pearl, canMove) {
    if (canMove) stage.enter(pearl)
    onDispose { stage.leave(pearl) }
  }
  val leads = canMove && stage.leader === pearl

  // La configurazione arriva alla simulazione dopo la composizione, mai durante: il disegno la legge dal fotogramma dopo.
  SideEffect {
    pearl.apply(
      state = state, size = sizeClass, sideDp = size.value, density = density, backdropLum = backdropLum,
      shadow = shadow, dense = dense, still = !leads, moving = canMove, shaded = shaded, breathing = breathing, queued = queued,
    )
  }
  val currentLevel by rememberUpdatedState(level)
  // F8.48 (M-55): la Perla segue la scala delle animazioni del sistema.
  val timeScale by rememberUpdatedState(motion.durationScale)
  LaunchedEffect(pearl, canMove) {
    if (canMove) pearl.run(timeScale = { timeScale }) { currentLevel() }
  }
  val probe = LocalAriaPearlProbe.current
  if (probe != null) SideEffect { probe(pearl) }
  // F9.16d · Il tuffo a richiesta: chi impagina la Perla alza il contatore (`LocalAriaPearlCue`), e lei lo fa una volta.
  // R39 (K-11): lo stesso con `poke`, pubblico. I valori che c'erano quando è nata non contano: una Perla che arriva non
  // ripete un tuffo vecchio. Un effetto solo per i due, così due cambi nello stesso fotogramma fanno un tuffo solo; un
  // cambio mentre la Perla non può muoversi si consuma senza tuffo. `pearl` è la stessa per tutta la vita del nodo.
  val cue = LocalAriaPearlCue.current
  val asked = remember(pearl) { AriaPearlRequests(cue, poke) }
  LaunchedEffect(cue, poke, canMove) {
    val askedNow = asked.take(cue, poke)
    if (!canMove) {
      pearl.clearCue()
    } else if (askedNow) {
      pearl.cue()
    }
  }

  // La lente: solo dove si vede (da media in su), dove c'è qualcosa da piegare e dove il dispositivo la sa disegnare.
  // Il suo verdetto si chiede per ultimo, e solo qui: una Perla piccola non fa compilare un programma che non userà.
  val lensSource = backdrop?.takeIf {
    sizeClass != AriaPearlSize.Small && !dense && it.refractionSupported && shaded && FluidGlassPearl.lensUsable()
  }
  pearl.lens = lensSource != null
  if (shaded) {
    // Il riscaldamento del vetro: serve alla Perla che arriva dopo (questa, se è già nel primo fotogramma, compila lì).
    val view = LocalView.current
    val lens = lensSource != null
    LaunchedEffect(view, lens) { FluidGlassPearl.requestWarmUp(view, lens) }
  }
  val description = strings.describeTurn(state, queued)
  Box(
    modifier = modifier
      .size(size)
      // Basta un angolo in vista perché si muova; del tutto fuori dallo schermo (o coperta da una pagina) si ferma.
      .onVisibilityChanged(minFractionVisible = AriaPearl.VisibleFraction) { visible = it }
      .then(
        if (announce) {
          Modifier.semantics {
            contentDescription = description
            // A riposo il nome non si annuncia da solo: si annuncia quello che Aria fa.
            if (state != FluidAriaState.Idle) liveRegion = LiveRegionMode.Polite
          }
        } else {
          Modifier.clearAndSetSemantics { }
        },
      ),
    contentAlignment = Alignment.Center,
  ) {
    if (lensSource != null) {
      val sampled = rememberGlassSampling(lensSource)
      val boxPx = size.value * density * AriaPearl.LensBox
      // La cattura della lente resta sotto la soglia delle catture grandi del vetro (262.144 pixel), che non passano dal
      // tetto della memoria: da molto grande la lente lavora a scala ridotta, e il bordo netto lo disegna la goccia sopra.
      val scale = min(1f, sqrt(AriaPearl.LensPixels / (boxPx * boxPx)))
      Spacer(
        Modifier
          .requiredSize(size * AriaPearl.LensBox)
          .drawPlainBackdrop(backdrop = sampled, shape = LensShape, effects = pearl.lensEffects, backdropScale = scale),
      )
    }
    Spacer(
      Modifier
        // Il nodo è largo quanto tutto ciò che la goccia può dipingere (una volta e mezza il lato) e ha uno strato suo:
        // a ogni passo si registra di nuovo solo questo strato, piccolo, e non quello della pagina o della barra in cui
        // la Perla sta, con tutto il loro contenuto. Lo strato non ritaglia e non ha un suo buffer.
        .requiredSize(size * AriaPearl.DrawBox)
        .graphicsLayer()
        .drawBehind {
          pearl.frame.intValue // letto qui: ogni passo della simulazione ridisegna questo nodo, e solo questo
          with(pearl.painter) { drawPearl(pearl.uniforms, this@drawBehind.size.minDimension / AriaPearl.DrawBox) }
        },
    )
  }
}

/** La firma della R38, senza `poke` e `breathe` (R39, K-11): mantenuta per la compatibilità binaria. */
@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidAriaMark(
  state: FluidAriaState,
  modifier: Modifier = Modifier,
  size: Dp = FluidAriaMarkDefaults.Medium,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  backdrop: GlassBackdropState? = currentCanvasBackdrop() ?: LocalGlassBackdrop.current,
  animated: Boolean = true,
  announce: Boolean = true,
  strings: FluidAriaStrings = FluidAriaStrings.of(fluidLanguage()),
  shadow: FluidAriaShadow = FluidAriaMarkDefaults.Shadow,
) = FluidAriaMark(
  state = state, modifier = modifier, size = size, level = level, backdrop = backdrop, animated = animated,
  announce = announce, strings = strings, shadow = shadow, poke = null, breathe = false,
)

/**
 * R39 (K-11) · Le due richieste di tuffo che la Perla ha già visto: il contatore di «Chiedi ad Aria»
 * (`LocalAriaPearlCue`) e il `poke` dell'app. Nasce coi valori della nascita, che quindi non contano.
 */
private class AriaPearlRequests(private var cue: Int, private var poke: Any?) {
  /** Vero se almeno uno dei due è cambiato da quello visto l'ultima volta; da qui in poi conta come visto. */
  fun take(cue: Int, poke: Any?): Boolean {
    val changed = cue != this.cue || poke != this.poke
    this.cue = cue
    this.poke = poke
    return changed
  }
}

/**
 * Prepara la Perla prima che compaia: chiede al riscaldamento del vetro di compilare il programma della goccia (e
 * della lente, con [lens]: serve solo a una Perla da 27 dp in su con uno sfondo da piegare), fuori schermo e a finestra
 * ferma. Non disegna niente e non occupa spazio.
 *
 * Si mette dove Aria **può** arrivare ma non c'è ancora: la schermata d'ingresso di un'app che la mostra più avanti,
 * l'host di un assistente che apre la sua superficie a richiesta. Dove una Perla è già sullo schermo non serve: lo
 * chiede lei da sola, e il suo programma si compila comunque nel suo primo fotogramma, perché il riscaldamento parte
 * dopo. Sotto Android 13, o se il compilatore rifiuta la sorgente, non fa niente.
 */
@Composable
fun FluidAriaWarmUp(lens: Boolean = false) {
  if (!FluidGlassPearl.bodyUsable()) return
  val view = LocalView.current
  LaunchedEffect(view, lens) { FluidGlassPearl.requestWarmUp(view, lens) }
}

/** L'attesa appartiene al turno, senza estendere l'enum pubblico della Perla. */
internal val LocalAriaQueued = staticCompositionLocalOf { false }

@Composable
internal fun FluidAriaStrings.describeTurn(state: FluidAriaState, queued: Boolean): String =
  if (queued) stringResource(R.string.fluid_aria_queued_description) else describe(state)

/** Solo per le prove: riceve la Perla montata, per leggerne i passi, la posa e il pittore. Nulla in produzione. */
internal val LocalAriaPearlProbe = staticCompositionLocalOf<((AriaPearl) -> Unit)?> { null }

/**
 * F9.16d · Il tuffo a richiesta: un contatore che chi impagina la Perla alza quando vuole la posa breve del riposo (la
 * piccola che si tuffa nella grande e riesce). Lo usa «Chiedi ad Aria» per il logo toccato: una chat nuova. Per le
 * app la stessa cosa è pubblica come parametro, `FluidAriaMark(poke = …)` (R39, K-11): questo resta interno.
 */
internal val LocalAriaPearlCue = androidx.compose.runtime.compositionLocalOf { 0 }

/** La sagoma del nodo della lente: il suo rettangolo. La silhouette vera la scolpisce l'alfa dello shader. */
private val LensShape: () -> Shape = { RectangleShape }
