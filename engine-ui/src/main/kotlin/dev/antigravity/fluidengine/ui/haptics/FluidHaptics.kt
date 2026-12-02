package dev.antigravity.fluidengine.ui.haptics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import kotlin.math.roundToInt

/**
 * Il vocabolario aptico del design system (1.19.0): ogni evento e' una cosa che l'utente sente
 * sotto il dito e che vuol dire sempre la stessa cosa in ogni app Pampa. I componenti dell'engine
 * lo usano da soli (un tasto che cresce fa [PressDown], [PressRelease] e [PressClick] dalla 3.0, una
 * superficie che cede [Tap], uno switch [ToggleOn]/[ToggleOff], un menu che si apre [Open]); le app
 * aggiungono i loro momenti (una soglia raggiunta, un errore, un'allerta).
 *
 * [continuous] marca i tick dei gesti che si ripetono (scorrere un indice, trascinare una griglia):
 * sono quelli che spariscono in risparmio energetico e che si diradano se arrivano troppo fitti.
 */
enum class FluidHapticEvent(val continuous: Boolean = false) {
  /**
   * Il rilascio su un controllo che cede: card, riga, tessera. Leggero, mai invadente. Un tasto che
   * cresce ([dev.antigravity.fluidengine.ui.fluid.FluidPressFeedback.Expand]) non lo suona piu':
   * fa [PressDown], [PressRelease] e [PressClick].
   */
  Tap,
  Confirm,
  Reject,
  ToggleOn,
  ToggleOff,

  /** Un gesto ha superato la soglia che lo fa contare (lo swipe di una pillola, un pull-to-refresh). */
  Threshold,

  /** Un aggancio in un gesto continuo: una riga dell'indice, una cella della griglia, un fotogramma. */
  Tick(continuous = true),

  /** Come [Tick], ma per quando gli agganci arrivano fitti (trascinamento veloce). */
  FrequentTick(continuous = true),
  GestureStart,
  GestureEnd,

  /** Qualcosa si apre: un menu, un pannello, un foglio. */
  Open,
  Close,
  Success,
  Warning,
  Error,

  /** L'assistente: inizio ascolto (sale), parlato rilevato, fine ascolto (scende), risposta pronta. */
  ListenStart,
  SpeechDetected,
  ListenEnd,
  ReplyReady,

  /** Un secondo di attesa in piu' (un limite del servizio): un tick lento e basso. */
  WaitTick(continuous = true),
  Stop,
  ActionConfirmed,
  ProviderSwitched,

  /** Il barometro cambia livello: sorveglianza, allerta, rientro. */
  AlertWatch,
  AlertAlarm,
  AlertClear,

  /**
   * Il dito che scorre su un controllo premuto, o la maniglia di uno slider che passa un passo
   * (2.11.0). Il piu' leggero e il piu' corto dei tick, perche' arriva a raffica: [Tick] e' tarato
   * per un aggancio che si sente da solo (una riga dell'indice), e ripetuto a ogni passo di un
   * trascinamento diventava un ronzio. In coda all'elenco, non accanto a [Tick], cosi' gli ordinali
   * di chi c'era gia' non si spostano.
   */
  DragTick(continuous = true),

  // I tre colpi di un tasto che cresce (3.0). Il momento e la costante sono quelli di LibrePods
  // (GPL-3.0, branch `android/rewrite`, commit 3d4d270: `StyledButton.kt:361` e `:336`,
  // `StyledIconButton.kt:219` e `:198`, `StyledButton.kt:321`, `StyledIconButton.kt:154`), che la 3.0
  // porta cosi' com'e': vedi LICENSES/LibrePods.md. Sono **solo di piattaforma**: non hanno una
  // composizione, perche' il loro carattere e' proprio la costante che il produttore del telefono ha
  // tarato (su Samsung `Reject` e `ContextClick` non sono un tick generico), e non si ricostruisce
  // con le primitive. Non sono fra i [FluidHapticPatterns.coalescible]: rilascio e click cadono
  // nello stesso istante, e il doppio colpo e' voluto. Appesi in coda, come sempre, perche' gli
  // ordinali di chi c'era gia' non si spostino.

  /**
   * Il dito e' sceso su un tasto che cresce: un tick secco al contatto, prima di qualunque
   * movimento (`SegmentFrequentTick` di sistema). E' cio' che dice "ti ho sentito" al momento in cui
   * il tasto comincia a crescere.
   */
  PressDown,

  /**
   * Il dito si e' sollevato da un tasto che cresce, **anche per un tap che poi clicca** (`Reject` di
   * sistema). Il nome e' sbagliato per il caso — significa "rifiutato" — ma suona a ogni
   * rilascio, ed e' la coda che il tocco ha sul telefono.
   */
  PressRelease,

  /**
   * Il click di un tasto che cresce (`ContextClick` di sistema), dopo [PressRelease]: un tap fa
   * quindi tre colpi in poco piu' di un centinaio di millisecondi, contatto, rilascio, click.
   * Un tasto che apre qualcosa di suo (un menu) passa il proprio evento a `fluidPressable(haptic = ...)`
   * al posto di questo.
   */
  PressClick,

  // I due eventi della digitazione (F8.66, K-04 della Fluid Keyboard). In coda, come sempre, dopo i tre colpi del
  // tasto che cresce: gli ordinali di chi c'era gia' non si spostano.

  /**
   * Un tasto di una tastiera premuto: **un colpo per tasto**, breve e leggero come quello delle tastiere vere (un
   * `TICK`, il piu' corto che il motore sappia fare). A differenza di [Tap] non e' fra i
   * [FluidHapticPatterns.coalescible]: a scrittura veloce (un tasto ogni 40 ms, due pollici) ogni tasto suona il suo
   * colpo, e non si fonde ne' con un tocco vicino ne' con un altro tasto, e non arma la rete dei 70 ms. E' una
   * vibrazione che la persona ha chiesto toccando: resta anche in risparmio energetico. La forza la regola
   * [EngineHapticsStrength].
   */
  KeyTap,

  /**
   * Il passo della ripetizione del Cancella tenuto premuto: piu' leggero di [KeyTap] e **al piu' uno ogni 50 ms**
   * ([FluidHapticsImpl.KEY_REPEAT_MIN_GAP_MILLIS]), con un passo suo che il tasto normale non sposta. Un continuo,
   * come i tick dei gesti che si ripetono: sparisce in risparmio energetico (il primo tasto, [KeyTap], no).
   */
  KeyRepeat(continuous = true),
}

/** Con cosa si vibra: le composizioni di primitive (ricche), le costanti di piattaforma, o niente. */
enum class FluidHapticEngine { Composition, Platform, Off }

interface FluidHaptics {
  val engine: FluidHapticEngine

  fun play(event: FluidHapticEvent)

  /**
   * Un granello della grana di un trascinamento veloce (3.0). Non e' un evento del vocabolario
   * perche' non ha un pattern fisso: dipende dallo [style] e, per [FluidHapticGrainStyle.Fluid], da
   * quanto corre il dito ([intensity], 0..1, che per [FluidHapticGrainStyle.LibrePods] non conta: il
   * tick e' sempre la costante di sistema). Lo suona [FluidHapticGrain] attraverso i tasti che si
   * trascinano; di serie non fa niente, cosi' un'implementazione scritta prima della 3.0 compila com'e'.
   */
  fun grain(intensity: Float, style: FluidHapticGrainStyle = FluidHapticGrainStyle.Fluid) = Unit

  /**
   * Come si regola la forza dei tasti della digitazione ([FluidHapticEvent.KeyTap]) su questo telefono (F8.66, K-04): una
   * pagina di impostazioni mostra il cursore solo se non e' [FluidHapticStrengthControl.Fixed]. Di serie `Fixed`, cosi'
   * un'implementazione scritta prima compila com'e'.
   */
  val strengthControl: FluidHapticStrengthControl get() = FluidHapticStrengthControl.Fixed
}

/**
 * Come si regola la forza dell'aptica su questo telefono (F8.66, K-04): dice a una pagina di impostazioni se ha senso
 * mostrare il cursore ([FluidHaptics.strengthControl]).
 */
enum class FluidHapticStrengthControl {
  /** Il telefono compone le primitive: ogni colpo si scala con precisione. */
  Composition,

  /** Niente primitive, ma l'ampiezza si regola: i tasti della digitazione suonano un colpo breve d'ampiezza regolata. */
  Amplitude,

  /** Ne' primitive ne' ampiezza (o niente vibratore): il colpo e' la costante del telefono, a forza fissa. */
  Fixed,
}

/** Fuori da un [dev.antigravity.fluidengine.ui.theme.FluidTheme] (anteprime, test) non si vibra. */
object NoOpFluidHaptics : FluidHaptics {
  override val engine: FluidHapticEngine = FluidHapticEngine.Off
  override fun play(event: FluidHapticEvent) = Unit
}

val LocalFluidHaptics: ProvidableCompositionLocal<FluidHaptics> = staticCompositionLocalOf { NoOpFluidHaptics }

/** L'aptica del tema corrente. Statico: cambia solo con le impostazioni, non ricompone i figli. */
@Composable
fun rememberFluidHaptics(): FluidHaptics = LocalFluidHaptics.current

/**
 * Le primitive di `VibrationEffect.Composition`, con gli stessi valori numerici di Android
 * (API 30+): tenute qui come costanti proprie perche' i pattern devono essere puri e provati sul
 * computer, dove `android.os.VibrationEffect` non esiste.
 */
object HapticPrimitive {
  const val CLICK = 1
  const val THUD = 2
  const val SPIN = 3
  const val QUICK_RISE = 4
  const val SLOW_RISE = 5
  const val QUICK_FALL = 6
  const val TICK = 7
  const val LOW_TICK = 8

  /** Tutte le primitive, nell'ordine di Android: per elencarle in una pagina di prova. */
  val all: List<Int> = listOf(CLICK, THUD, SPIN, QUICK_RISE, SLOW_RISE, QUICK_FALL, TICK, LOW_TICK)

  /** Il nome della primitiva come lo scrive Android (`PRIMITIVE_CLICK`...), senza il prefisso. */
  fun label(id: Int): String = when (id) {
    CLICK -> "CLICK"
    THUD -> "THUD"
    SPIN -> "SPIN"
    QUICK_RISE -> "QUICK_RISE"
    SLOW_RISE -> "SLOW_RISE"
    QUICK_FALL -> "QUICK_FALL"
    TICK -> "TICK"
    LOW_TICK -> "LOW_TICK"
    else -> "#$id"
  }

  /** Durate nominali in millisecondi, per il budget dei pattern (Google le documenta cosi'). */
  fun nominalMillis(id: Int): Int = when (id) {
    CLICK -> 20
    THUD -> 40
    SPIN -> 90
    QUICK_RISE -> 50
    SLOW_RISE -> 100
    QUICK_FALL -> 50
    TICK -> 10
    LOW_TICK -> 20
    else -> 0
  }
}

/** Una primitiva in una composizione: quale, quanto forte (0..1), dopo quanto dalla precedente. */
data class HapticPrimitiveStep(val id: Int, val scale: Float, val delayMillis: Int = 0)

/**
 * I pattern, evento per evento: la composizione (secca e breve, stile iOS — tick e click per i
 * controlli, rampe solo per l'assistente e i gesti, il tonfo solo per errori e allerta; nessun
 * pattern oltre i 400 ms, nessun controllo oltre i 120) e il ripiego di piattaforma per i device
 * senza primitive. Da tarare sul telefono con la pagina "Prova i feedback" delle app.
 */
object FluidHapticPatterns {

  fun composition(event: FluidHapticEvent): List<HapticPrimitiveStep> = when (event) {
    FluidHapticEvent.Tap -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.5f))
    FluidHapticEvent.Confirm -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.7f))
    FluidHapticEvent.Reject -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 1f), HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 1f, 60))
    FluidHapticEvent.ToggleOn -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.6f), HapticPrimitiveStep(HapticPrimitive.CLICK, 0.5f, 30))
    FluidHapticEvent.ToggleOff -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.4f))
    FluidHapticEvent.Threshold -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.8f))
    FluidHapticEvent.Tick -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.35f))
    FluidHapticEvent.FrequentTick -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.2f))
    FluidHapticEvent.GestureStart -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_RISE, 0.4f))
    FluidHapticEvent.GestureEnd -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_FALL, 0.4f))
    // Un colpo solo (3.0). Era rampa + tick: due cose in 60 ms, e quando un altro evento cadeva nello
    // stesso momento (il tocco sul tasto, il layer del modale) ne uscivano tre, troncate dal
    // vibratore — un "toc-toc" che si leggeva come Reject. Il click a 0,6 e' il "si apre" di iOS.
    FluidHapticEvent.Open -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.6f))
    FluidHapticEvent.Close -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_FALL, 0.3f))
    FluidHapticEvent.Success -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.5f), HapticPrimitiveStep(HapticPrimitive.CLICK, 0.8f, 80))
    FluidHapticEvent.Warning -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.8f), HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.8f, 70))
    FluidHapticEvent.Error -> listOf(HapticPrimitiveStep(HapticPrimitive.THUD, 0.6f), HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.5f))
    FluidHapticEvent.ListenStart -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_RISE, 0.6f))
    FluidHapticEvent.SpeechDetected -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.3f))
    FluidHapticEvent.ListenEnd -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_FALL, 0.6f))
    FluidHapticEvent.ReplyReady -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.4f), HapticPrimitiveStep(HapticPrimitive.TICK, 0.6f, 70))
    FluidHapticEvent.WaitTick -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.3f))
    FluidHapticEvent.Stop -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.5f))
    FluidHapticEvent.ActionConfirmed -> listOf(HapticPrimitiveStep(HapticPrimitive.CLICK, 0.6f), HapticPrimitiveStep(HapticPrimitive.TICK, 0.4f))
    FluidHapticEvent.ProviderSwitched -> listOf(HapticPrimitiveStep(HapticPrimitive.LOW_TICK, 0.4f), HapticPrimitiveStep(HapticPrimitive.TICK, 0.4f, 50))
    FluidHapticEvent.AlertWatch -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.45f), HapticPrimitiveStep(HapticPrimitive.TICK, 0.45f, 90))
    FluidHapticEvent.AlertAlarm -> listOf(HapticPrimitiveStep(HapticPrimitive.THUD, 1f), HapticPrimitiveStep(HapticPrimitive.TICK, 0.8f, 90))
    FluidHapticEvent.AlertClear -> listOf(HapticPrimitiveStep(HapticPrimitive.QUICK_FALL, 0.5f))
    // TICK e non LOW_TICK: il basso e' il tonfo di un aggancio, e a raffica si somma in una vibrazione
    // continua; il TICK e' il piu' secco che il motore sappia fare, e a un terzo resta una grana sotto
    // il dito invece che un rumore.
    FluidHapticEvent.DragTick -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.3f))
    // Niente composizione, di proposito: vedi [platformOnly]. Una lista vuota e non un finto tick,
    // che farebbe credere a un lettore (e a `primitivesUsed`) che questi tre abbiano un pattern.
    FluidHapticEvent.PressDown, FluidHapticEvent.PressRelease, FluidHapticEvent.PressClick -> emptyList()
    // La digitazione (F8.66): un TICK, il colpo piu' corto (10 ms), e non un click. Il tasto a 0,4: sotto il Tap (0,5),
    // che e' un rilascio su una superficie, e sopra l'ultimo dei tick (0,3), che a meno di 0,3 su molti motori non
    // parte nemmeno. La ripetizione del Cancella a 0,3, come l'ultimo dei tick: arriva a 20 al secondo, e a 0,4 sarebbe
    // un ronzio. Numeri da tarare in mano con la prova della galleria («Aptica senza Compose»).
    FluidHapticEvent.KeyTap -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.4f))
    FluidHapticEvent.KeyRepeat -> listOf(HapticPrimitiveStep(HapticPrimitive.TICK, 0.3f))
  }

  /** Le costanti di Compose per i device senza primitive; sotto API 30 Compose degrada da solo. */
  fun fallback(event: FluidHapticEvent): HapticFeedbackType = when (event) {
    FluidHapticEvent.Tap -> HapticFeedbackType.VirtualKey
    FluidHapticEvent.Confirm, FluidHapticEvent.Success, FluidHapticEvent.ActionConfirmed, FluidHapticEvent.ReplyReady -> HapticFeedbackType.Confirm
    FluidHapticEvent.Reject, FluidHapticEvent.Error -> HapticFeedbackType.Reject
    FluidHapticEvent.ToggleOn -> HapticFeedbackType.ToggleOn
    FluidHapticEvent.ToggleOff -> HapticFeedbackType.ToggleOff
    FluidHapticEvent.Threshold -> HapticFeedbackType.GestureThresholdActivate
    FluidHapticEvent.Tick, FluidHapticEvent.WaitTick, FluidHapticEvent.SpeechDetected -> HapticFeedbackType.SegmentTick
    FluidHapticEvent.FrequentTick, FluidHapticEvent.DragTick -> HapticFeedbackType.SegmentFrequentTick
    FluidHapticEvent.GestureStart, FluidHapticEvent.Open, FluidHapticEvent.ListenStart -> HapticFeedbackType.ContextClick
    FluidHapticEvent.GestureEnd, FluidHapticEvent.Close, FluidHapticEvent.AlertClear, FluidHapticEvent.ListenEnd, FluidHapticEvent.Stop -> HapticFeedbackType.GestureEnd
    FluidHapticEvent.Warning, FluidHapticEvent.AlertWatch, FluidHapticEvent.AlertAlarm, FluidHapticEvent.ProviderSwitched -> HapticFeedbackType.LongPress
    // Per questi tre il "ripiego" e' la regola: le costanti di LibrePods, le stesse (vedi sopra).
    FluidHapticEvent.PressDown -> HapticFeedbackType.SegmentFrequentTick
    FluidHapticEvent.PressRelease -> HapticFeedbackType.Reject
    FluidHapticEvent.PressClick -> HapticFeedbackType.ContextClick
    // La costante che il sistema da' al tasto di una tastiera (il «tic» di Gboard), e per la ripetizione l'ultimo dei tick.
    FluidHapticEvent.KeyTap -> HapticFeedbackType.KeyboardTap
    FluidHapticEvent.KeyRepeat -> HapticFeedbackType.SegmentFrequentTick
  }

  /**
   * Gli eventi che suonano **solo** la costante di piattaforma di [fallback], mai una composizione
   * (3.0): i tre colpi di un tasto che cresce. Il motore li manda dritti a `performHapticFeedback`,
   * dopo l'interruttore dell'app e il controllo del vibratore ma prima di qualunque rete: non
   * contano per [coalescible] e non la armano, perche' rilascio e click cadono nello stesso istante
   * e suonare entrambi e' il carattere di LibrePods.
   */
  val platformOnly: Set<FluidHapticEvent> = setOf(
    FluidHapticEvent.PressDown, FluidHapticEvent.PressRelease, FluidHapticEvent.PressClick,
  )

  /** Quanto dura un pattern, secondo le durate nominali: il test tiene i controlli sotto i 120 ms. */
  fun durationMillis(event: FluidHapticEvent): Int =
    composition(event).sumOf { it.delayMillis + HapticPrimitive.nominalMillis(it.id) }

  /** Gli eventi dei controlli: quelli che devono restare secchi. */
  val controlEvents: Set<FluidHapticEvent> = setOf(
    FluidHapticEvent.Tap, FluidHapticEvent.Confirm, FluidHapticEvent.Reject, FluidHapticEvent.ToggleOn, FluidHapticEvent.ToggleOff,
    FluidHapticEvent.Threshold, FluidHapticEvent.Tick, FluidHapticEvent.FrequentTick, FluidHapticEvent.Open, FluidHapticEvent.Close,
    FluidHapticEvent.DragTick, FluidHapticEvent.KeyTap, FluidHapticEvent.KeyRepeat,
  )

  /**
   * Gli eventi della digitazione (F8.66, K-04): [FluidHapticEvent.KeyTap] e [FluidHapticEvent.KeyRepeat]. Sono i soli che,
   * su un telefono senza primitive ma con il controllo dell'ampiezza, il motore suona come un colpo breve d'ampiezza
   * regolata ([keyAmplitude]) invece che con la costante di piattaforma, quando la forza non e' quella di serie.
   */
  val keyEvents: Set<FluidHapticEvent> = setOf(FluidHapticEvent.KeyTap, FluidHapticEvent.KeyRepeat)

  /**
   * L'ampiezza (1-255) del colpo breve che il motore suona per un evento di [keyEvents] dove il telefono regola
   * l'ampiezza ma non ha le primitive: la forza del colpo disegnato ([composition]) per la [strength] data, riportata
   * nei limiti di [EngineHapticsStrength]. Mai zero (un'ampiezza zero non vibra): il minimo e' 1.
   */
  fun keyAmplitude(event: FluidHapticEvent, strength: Float): Int {
    val designed = composition(event).maxOfOrNull { it.scale } ?: 0f
    val level = (designed * EngineHapticsStrength.coerce(strength)).coerceIn(0f, 1f)
    return (level * MaxAmplitude).roundToInt().coerceIn(1, MaxAmplitude)
  }

  /** L'ampiezza piena di `VibrationEffect.createOneShot`: 255. */
  private const val MaxAmplitude = 255

  /**
   * Gli eventi di un gesto su un controllo che non devono mai sovrapporsi (3.0): se ne arriva uno
   * entro [CoalesceWindowMillis] dal precedente, il secondo non suona. Due eventi a pochi
   * millisecondi l'uno dall'altro non sono due momenti, sono lo stesso momento detto da due
   * componenti (il tasto e il pannello che apre), e il vibratore tronca il primo per suonare il
   * secondo. Fuori: gli esiti e le allerte, che devono arrivare sempre, e i tick continui, che hanno
   * il loro cancello e non contano qui.
   */
  val coalescible: Set<FluidHapticEvent> = setOf(
    FluidHapticEvent.Tap, FluidHapticEvent.Confirm, FluidHapticEvent.Reject, FluidHapticEvent.ToggleOn, FluidHapticEvent.ToggleOff,
    FluidHapticEvent.Threshold, FluidHapticEvent.Open, FluidHapticEvent.Close, FluidHapticEvent.GestureStart, FluidHapticEvent.GestureEnd,
  )

  /** La finestra entro cui due eventi di [coalescible] sono lo stesso momento. */
  const val CoalesceWindowMillis = 70L

  /** Tutte le primitive che i pattern usano: il motore le chiede al device una volta sola. */
  val primitivesUsed: IntArray = FluidHapticEvent.entries.flatMap { composition(it).map { step -> step.id } }.distinct().toIntArray()
}

/**
 * Vero se un evento di [FluidHapticPatterns.coalescible] che arriva a [now] cade nello stesso momento
 * di quello suonato a [previousAt] (vedi [FluidHapticPatterns.CoalesceWindowMillis]).
 */
internal fun fluidHapticCoalesces(
  previousAt: Long,
  now: Long,
  windowMillis: Long = FluidHapticPatterns.CoalesceWindowMillis,
): Boolean = now - previousAt in 0 until windowMillis
