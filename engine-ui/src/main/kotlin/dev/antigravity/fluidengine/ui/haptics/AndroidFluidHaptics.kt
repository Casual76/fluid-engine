package dev.antigravity.fluidengine.ui.haptics

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import dev.antigravity.fluidengine.foundation.FluidDeviceConditions
import dev.antigravity.fluidengine.foundation.FluidWork
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Il dito del device, astratto: cosi' i cancelli (impostazione, sistema, risparmio energetico,
 * anti-raffica) si provano sul computer con un vibratore finto.
 */
interface HapticPort {
  val hasVibrator: Boolean

  /** Quali delle primitive chieste il device sa fare; vuoto sotto API 30. */
  fun supportedPrimitives(ids: IntArray): Set<Int>

  /** Vero se la vibrazione e' partita davvero: falso lascia la parola alla costante di piattaforma. */
  fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean

  fun platform(type: androidx.compose.ui.hapticfeedback.HapticFeedbackType)

  val systemHapticsEnabled: Boolean
  val powerSave: Boolean

  /**
   * Il vibratore regola l'ampiezza di un colpo a durata fissa (`Vibrator.hasAmplitudeControl()`, API 26+): la strada
   * della forza regolabile per un telefono che non ha le primitive (F8.66). Falso di serie: una porta scritta prima
   * compila com'e', e per il motore e' un telefono a forza fissa.
   */
  val hasAmplitudeControl: Boolean get() = false

  /**
   * Un colpo solo di [durationMillis] a [amplitude] (1-255): `VibrationEffect.createOneShot`. Vero se e' partito; falso
   * (di serie) lascia la parola alla costante di piattaforma. Con l'uso «tocco», o «notifica» se [attention].
   */
  fun vibrateOneShot(durationMillis: Int, amplitude: Int, attention: Boolean): Boolean = false
}

/**
 * L'aptica di un tema: composizioni di primitive dove il device le ha (l'S25 si'), le costanti di
 * piattaforma altrove; sempre dietro all'interruttore dell'app, all'impostazione tattile di
 * sistema e, per i tick continui, al risparmio energetico. Un tick continuo non si ripete piu'
 * spesso di ogni 40 ms: sotto, il motore lo perde comunque e la batteria no.
 *
 * **La forza (F8.66, K-04).** [strength] e' un moltiplicatore della forza di ogni colpo composto (da
 * [EngineHapticsStrength.Min] a [EngineHapticsStrength.Max], 1 = come disegnato), letto a **ogni** evento come
 * [enabled]. Tre strade, dalla piu' fine: le **primitive** (ogni colpo composto, scalato e tenuto in 0-1); l'**ampiezza**
 * (solo i due eventi della digitazione, `KeyTap` e `KeyRepeat`, su un telefono senza primitive ma con il controllo
 * dell'ampiezza: un colpo breve d'ampiezza regolata); e la **forza fissa** (la costante di piattaforma, che non si
 * regola). A forza 1 i telefoni senza primitive suonano la costante di sempre: chi non tocca il cursore non sente niente
 * di diverso. Le allerte non si attenuano, e i tre colpi del tasto che cresce sono costanti del produttore: la forza non
 * li tocca. [strengthControl] (e [info]) dice quale strada ha questo telefono.
 *
 * **Il filo (F8.74, K-10).** Costruito cosi', il motore chiama il vibratore sul filo di chi chiama, come sempre: e' la
 * forma delle prove e di chi lo costruisce a mano con una porta sua. I motori dell'engine ([fluidHapticsFor] e quello di
 * `FluidTheme`) decidono il colpo qui, sul filo e nel momento dell'evento, e consegnano solo la chiamata al vibratore a
 * una coda del processo (`FluidHapticQueue`): `play` non aspetta il sistema.
 */
class FluidHapticsImpl(
  private val port: HapticPort,
  private val enabled: () -> Boolean,
  private val clock: () -> Long = System::currentTimeMillis,
  private val strength: () -> Float = { EngineHapticsStrength.Default },
) : FluidHaptics {

  /** Dove va il colpo deciso: nullo, sul filo di chi chiama; altrimenti nella coda (F8.74). Fissato alla costruzione. */
  private var delivery: FluidHapticDelivery? = null

  /** I motori dell'engine (F8.74): le reti qui, la chiamata al vibratore nella coda di [delivery]. */
  internal constructor(
    port: HapticPort,
    enabled: () -> Boolean,
    clock: () -> Long,
    strength: () -> Float,
    delivery: FluidHapticDelivery?,
  ) : this(port, enabled, clock, strength) {
    this.delivery = delivery
  }

  private val supported: Set<Int> by lazy { port.supportedPrimitives(FluidHapticPatterns.primitivesUsed) }

  // Per evento: le sue primitive ci sono tutte (e non e' solo di piattaforma). Calcolato una volta, cosi' la domanda che
  // `play` si fa a ogni evento non costruisce una lista ogni volta.
  private val composable: BooleanArray by lazy {
    BooleanArray(FluidHapticEvent.entries.size) { index ->
      val event = FluidHapticEvent.entries[index]
      // `all` su una lista vuota e' vero: gli eventi solo di piattaforma non hanno composizione e non
      // sono "a composizione" per nessun device.
      event !in FluidHapticPatterns.platformOnly && FluidHapticPatterns.composition(event).all { it.id in supported }
    }
  }

  // L'epoca dell'interruttore (F8.74): sale ogni volta che un evento trova l'aptica spenta. Un colpo in coda deciso
  // prima, con un'epoca vecchia, non suona piu'.
  @Volatile
  private var epoch = 0
  // Meta' del minimo, non zero: un orologio di prova che parte da 0 deve far passare il primo tick.
  private var lastContinuousAt = Long.MIN_VALUE / 2
  private var lastDiscreteAt = Long.MIN_VALUE / 2
  private var lastGrainAt = Long.MIN_VALUE / 2
  // Il passo della ripetizione del Cancella e' suo: un tick di un gesto non lo sposta, ne' lui sposta quello dei tick.
  private var lastKeyRepeatAt = Long.MIN_VALUE / 2

  override val engine: FluidHapticEngine
    get() = when {
      !port.hasVibrator -> FluidHapticEngine.Off
      supported.containsAll(FluidHapticPatterns.primitivesUsed.toList()) -> FluidHapticEngine.Composition
      else -> FluidHapticEngine.Platform
    }

  /** Vero se questo evento andra' a composizione (le sue primitive ci sono tutte). */
  fun usesComposition(event: FluidHapticEvent): Boolean = port.hasVibrator && composable[event.ordinal]

  override fun play(event: FluidHapticEvent) {
    if (!enabled()) {
      cancelQueued()
      return
    }
    if (!port.hasVibrator) return
    if (event in FluidHapticPatterns.platformOnly) {
      // I tre colpi di un tasto che cresce (3.0): la costante di sistema e basta, senza rete e
      // senza orologio. Vedi [FluidHapticPatterns.platformOnly].
      dispatch(event, EngineHapticsStrength.Default, FlagPlatformOnly)
      return
    }
    // Niente cancello sull'impostazione tattile di sistema: il valore di
    // `Settings.System.HAPTIC_FEEDBACK_ENABLED` non e' affidabile (su One UI resta a zero mentre
    // il telefono vibra benissimo, perche' Samsung tiene la sua impostazione altrove), e a
    // filtrare le vibrazioni di tocco ci pensa gia' il sistema attraverso `VibrationAttributes`.
    // Leggerlo per zittire tutto significava zittire tutto, e basta: successo davvero.
    if (event.continuous) {
      if (port.powerSave) return
      val now = clock()
      if (event == FluidHapticEvent.KeyRepeat) {
        // Al piu' uno ogni 50 ms (F8.66): il Cancella tenuto accelera, e oltre quel passo il vibratore non separa i
        // colpi e la batteria li paga lo stesso. Il passo e' suo, non quello dei 40 ms degli altri tick.
        if (now - lastKeyRepeatAt < KEY_REPEAT_MIN_GAP_MILLIS) return
        lastKeyRepeatAt = now
      } else {
        if (now - lastContinuousAt < CONTINUOUS_MIN_GAP_MILLIS) return
        lastContinuousAt = now
      }
    } else if (event in FluidHapticPatterns.coalescible) {
      // Una vibrazione per momento (3.0): il secondo evento di controllo nello stesso istante e'
      // lo stesso momento detto da un altro componente, e suonarlo troncherebbe il primo.
      val now = clock()
      if (fluidHapticCoalesces(lastDiscreteAt, now)) return
      lastDiscreteAt = now
    }
    val attention = event == FluidHapticEvent.AlertAlarm || event == FluidHapticEvent.AlertWatch || event == FluidHapticEvent.AlertClear
    // Le allerte devono farsi sentire: la forza regolata dall'utente non le attenua (e non le rinforza).
    val factor = if (attention) EngineHapticsStrength.Default else EngineHapticsStrength.coerce(strength())
    var flag = if (attention) FlagAttention else 0
    if (usesComposition(event)) flag = flag or FlagComposition
    // La forza regolabile dove non ci sono primitive (F8.66): i tasti della digitazione, se la forza non e' quella di
    // serie (e il telefono regola l'ampiezza, chiesto alla consegna). A forza 1 la costante di sistema per il tasto e'
    // gia' quella giusta.
    if (event in FluidHapticPatterns.keyEvents && factor != EngineHapticsStrength.Default) flag = flag or FlagKeyCandidate
    dispatch(event, factor, flag)
  }

  /**
   * Il colpo deciso da [play] o [grain], consegnato: sul filo di chi chiama senza coda, altrimenti nella coda (F8.74).
   * Col tema la costante di piattaforma vuole il filo principale: resta qui se la coda e' vuota (niente da superare),
   * altrimenti si accoda e il filo della coda la rimanda al filo principale, in ordine.
   */
  private fun dispatch(event: FluidHapticEvent?, value: Float, flag: Int) {
    val target = delivery
    if (target == null) {
      deliver(event, value, flag, onQueue = false)
      return
    }
    if (target.mainThread != null && startsOnPlatform(flag) && target.queue.isIdle()) {
      deliver(event, value, flag, onQueue = false)
      return
    }
    target.queue.offer(this, event, value, flag, epoch)
  }

  /** Vero se il primo tentativo del colpo e' la costante di piattaforma (niente composizione, niente colpo d'ampiezza). */
  private fun startsOnPlatform(flag: Int): Boolean =
    flag and FlagPlatformOnly != 0 ||
      (flag and FlagComposition == 0 && (flag and FlagKeyCandidate == 0 || !port.hasAmplitudeControl))

  /** L'aptica e' spenta: i colpi ancora in coda di questo motore non suonano piu' (F8.74). */
  private fun cancelQueued() {
    if (delivery != null) epoch++
  }

  /** Dal filo della coda: il colpo, se l'interruttore non e' stato spento dopo (vedi [epoch]). */
  internal fun deliverQueued(event: FluidHapticEvent?, value: Float, flag: Int, queuedEpoch: Int) {
    if (queuedEpoch != epoch) return
    deliver(event, value, flag, onQueue = true)
  }

  /**
   * La catena di sempre, dalla strada piu' fine: la composizione, il colpo d'ampiezza dei tasti, la costante di
   * piattaforma. Un evento ([event]) con la sua forza ([value]), o un granello della grana ([event] nullo, [value] la sua
   * forza gia' regolata).
   */
  private fun deliver(event: FluidHapticEvent?, value: Float, flag: Int, onQueue: Boolean) {
    if (event == null) {
      if (flag and FlagComposition != 0 &&
        port.vibrate(listOf(HapticPrimitiveStep(HapticPrimitive.TICK, value)), attention = false)
      ) {
        return
      }
      // Il tick di sistema che usa LibrePods per la stessa cosa: senza primitive non si dosa la forza,
      // ma il treno resta un treno.
      platform(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentFrequentTick, onQueue)
      return
    }
    if (flag and FlagPlatformOnly != 0) {
      platform(FluidHapticPatterns.fallback(event), onQueue)
      return
    }
    val attention = flag and FlagAttention != 0
    // Se la composizione non parte (permesso mancante, device che la rifiuta) resta la costante
    // di piattaforma: meglio un feedback diverso da quello disegnato che nessun feedback.
    if (flag and FlagComposition != 0 && port.vibrate(scaled(FluidHapticPatterns.composition(event), value), attention)) return
    if (flag and FlagKeyCandidate != 0 && port.hasAmplitudeControl &&
      port.vibrateOneShot(KEY_ONE_SHOT_MILLIS, FluidHapticPatterns.keyAmplitude(event, value), attention)
    ) {
      return
    }
    platform(FluidHapticPatterns.fallback(event), onQueue)
  }

  private fun platform(type: androidx.compose.ui.hapticfeedback.HapticFeedbackType, onQueue: Boolean) {
    val main = delivery?.mainThread
    if (onQueue && main != null) main.platform(port, type) else port.platform(type)
  }

  /** I tasti della digitazione: la forza si regola come dice [strengthControlFor] per `KeyTap`. */
  override val strengthControl: FluidHapticStrengthControl get() = strengthControlFor(FluidHapticEvent.KeyTap)

  /** Come si regola la forza di [event] su questo telefono (vedi [FluidHapticStrengthControl]). */
  fun strengthControlFor(event: FluidHapticEvent): FluidHapticStrengthControl = when {
    !port.hasVibrator -> FluidHapticStrengthControl.Fixed
    usesComposition(event) -> FluidHapticStrengthControl.Composition
    event in FluidHapticPatterns.keyEvents && port.hasAmplitudeControl -> FluidHapticStrengthControl.Amplitude
    else -> FluidHapticStrengthControl.Fixed
  }

  override fun grain(intensity: Float, style: FluidHapticGrainStyle) {
    if (!enabled()) {
      cancelQueued()
      return
    }
    if (!port.hasVibrator || port.powerSave) return
    if (style == FluidHapticGrainStyle.LibrePods) {
      // Un tick di sistema per ogni evento che ha deciso [FluidHapticGrain], **senza tetto**: e'
      // quello che fa LibrePods (`StyledButton.kt:382`), e il pavimento qui sotto trasformerebbe il
      // suo "ronzio a ogni evento" in una cosa piu' educata che non e' la sua. Il risparmio
      // energetico lo zittisce comunque, come ogni vibrazione che si ripete.
      dispatch(null, 0f, FlagPlatformOnly)
      return
    }
    // Il pavimento della grana, non quello dei tick continui: a 40 ms la grana sarebbe di nuovo un
    // ticchettio. Il ritmo lo decide gia' FluidHapticGrain; questo e' solo il tetto del motore.
    val now = clock()
    if (now - lastGrainAt < GRAIN_MIN_GAP_MILLIS) return
    lastGrainAt = now
    // La forza regolata vale anche per la grana dell'engine (quella di LibrePods e' la costante di sistema, sopra).
    val level = (intensity * EngineHapticsStrength.coerce(strength())).coerceIn(0f, 1f)
    dispatch(null, level, if (HapticPrimitive.TICK in supported) FlagComposition else 0)
  }

  /** Cosa sa fare questo device, per una pagina di prova: motore, primitive, cancelli di sistema. */
  fun info(): FluidHapticsInfo = FluidHapticsInfo(
    engine = engine,
    hasVibrator = port.hasVibrator,
    supportedPrimitives = supported,
    systemHapticsEnabled = port.systemHapticsEnabled,
    powerSave = port.powerSave,
    hasAmplitudeControl = port.hasAmplitudeControl,
    strengthControl = strengthControl,
  )

  companion object {
    const val CONTINUOUS_MIN_GAP_MILLIS = 40L

    /** Il passo della ripetizione del Cancella (F8.66, K-04): al piu' un colpo di `KeyRepeat` ogni 50 ms. */
    const val KEY_REPEAT_MIN_GAP_MILLIS = 50L

    /**
     * La durata del colpo breve d'ampiezza regolata dei tasti, dove non ci sono primitive (F8.66): un tic di un
     * `TICK` e mezzo, abbastanza perche' anche un motore a massa eccentrica parta. Da tarare in mano.
     */
    const val KEY_ONE_SHOT_MILLIS = 12

    /** Il tetto della grana: un granello ogni 8 ms al massimo (sotto, il motore non li separa). */
    const val GRAIN_MIN_GAP_MILLIS = 8L

    // Le bandiere di un colpo deciso (F8.74): cosa provare, in che ordine, con che uso.
    private const val FlagAttention = 1
    private const val FlagComposition = 2
    private const val FlagKeyCandidate = 4
    private const val FlagPlatformOnly = 8
  }
}

/** Ogni colpo di [steps] con la forza moltiplicata per [factor] e tenuta in 0-1; ritardi e primitive restano. A 1, la stessa lista. */
private fun scaled(steps: List<HapticPrimitiveStep>, factor: Float): List<HapticPrimitiveStep> =
  if (factor == EngineHapticsStrength.Default) steps else steps.map { it.copy(scale = (it.scale * factor).coerceIn(0f, 1f)) }

/** La fotografia del vibratore per una pagina "Prova i feedback". */
data class FluidHapticsInfo(
  val engine: FluidHapticEngine,
  val hasVibrator: Boolean,
  val supportedPrimitives: Set<Int>,
  val systemHapticsEnabled: Boolean,
  val powerSave: Boolean,
  /** Il vibratore regola l'ampiezza (`hasAmplitudeControl`). Di serie falso, per chi la costruisce da se'. */
  val hasAmplitudeControl: Boolean = false,
  /** Come si regola la forza dei tasti della digitazione su questo telefono (vedi [FluidHapticStrengthControl]). */
  val strengthControl: FluidHapticStrengthControl = FluidHapticStrengthControl.Fixed,
)

/** Gli [ids] che Android [sdk] conosce: `LOW_TICK` (8) arriva con Android 12, prima l'ultima primitiva e' `TICK` (7). MG-43. */
internal fun hapticPrimitivesKnownTo(sdk: Int, ids: IntArray): IntArray =
  if (sdk >= Build.VERSION_CODES.S) ids else ids.filter { it <= HapticPrimitive.TICK }.toIntArray()

/**
 * Il vibratore vero, e le costanti di Compose per il ripiego.
 *
 * @param platformHaptics il `HapticFeedback` di Compose, da cui il ripiego chiede la costante di
 *   tocco del sistema. Null (dalla 3.0): non c'e' composizione, e il ripiego e' l'effetto di fabbrica
 *   piu' vicino suonato direttamente dal vibratore ([predefinedHapticFor]). E' la strada di
 *   [fluidHapticsFor], per il codice a `View` che non ha `LocalHapticFeedback`.
 */
class AndroidHapticPort(
  private val context: Context,
  private val platformHaptics: HapticFeedback? = null,
) : HapticPort {

  private val vibrator: Vibrator? by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
      @Suppress("DEPRECATION")
      context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
  }

  override val hasVibrator: Boolean get() = vibrator?.hasVibrator() == true

  // I numeri sono quelli di VibrationEffect.Composition.PRIMITIVE_*, copiati in HapticPrimitive
  // perche' i pattern si provano sul computer: lint non puo' sapere che coincidono.
  @SuppressLint("WrongConstant")
  override fun supportedPrimitives(ids: IntArray): Set<Int> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptySet()
    val v = vibrator ?: return emptySet()
    // MG-43: la risposta del vibratore da sola non basta. Su Android 11 LOW_TICK non esiste ancora, qualche telefono la da'
    // per buona e `addPrimitive` lancia: gli id che questa versione di Android non conosce non si chiedono nemmeno.
    val known = hapticPrimitivesKnownTo(Build.VERSION.SDK_INT, ids)
    if (known.isEmpty()) return emptySet()
    val flags = runCatching { v.arePrimitivesSupported(*known) }.getOrNull() ?: return emptySet()
    return known.filterIndexed { index, _ -> flags.getOrNull(index) == true }.toSet()
  }

  override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    // MG-43: anche costruire la composizione puo' lanciare (una primitiva che Android non conosce, nessun colpo). Falso, e
    // suona la costante di piattaforma: una vibrazione non chiude mai l'app.
    val effect = runCatching {
      val composition = VibrationEffect.startComposition()
      steps.forEach { composition.addPrimitive(it.id, it.scale.coerceIn(0f, 1f), it.delayMillis.coerceAtLeast(0)) }
      composition.compose()
    }.getOrNull() ?: return false
    return play(effect, attention)
  }

  /**
   * Suona un effetto con l'uso giusto: "tocco" (che il sistema filtra con la sua impostazione) o, per
   * le allerte, "notifica". Condivisa dalle composizioni e dagli effetti di fabbrica del ripiego
   * senza `View`.
   */
  private fun play(effect: VibrationEffect, attention: Boolean): Boolean {
    val v = vibrator ?: return false
    return runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val usage = if (attention) VibrationAttributes.USAGE_NOTIFICATION else VibrationAttributes.USAGE_TOUCH
        v.vibrate(effect, VibrationAttributes.createForUsage(usage))
      } else {
        // Fra Android 11 e 12 le VibrationAttributes non si possono passare, ma il sistema ricava lo
        // stesso uso da un AudioAttributes: ASSISTANCE_SONIFICATION e' il "tocco", e una vibrazione di
        // tocco e' quella che l'impostazione "Feedback tattile" spegne. Senza attributi la vibrazione
        // era di uso sconosciuto e partiva anche a feedback spento (fino alla 2.10.x): il cancello
        // resta del sistema, come sopra, invece di leggere un'impostazione che su One UI mente.
        val usage = if (attention) AudioAttributes.USAGE_NOTIFICATION_EVENT else AudioAttributes.USAGE_ASSISTANCE_SONIFICATION
        val audio = AudioAttributes.Builder()
          .setUsage(usage)
          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
          .build()
        @Suppress("DEPRECATION") // sostituita dalla variante con VibrationAttributes, che qui non c'e'
        v.vibrate(effect, audio)
      }
    }.isSuccess
  }

  // Dall'API 26 (il minSdk dell'engine): `hasAmplitudeControl` e `createOneShot` ci sono sempre.
  override val hasAmplitudeControl: Boolean get() = runCatching { vibrator?.hasAmplitudeControl() == true }.getOrDefault(false)

  override fun vibrateOneShot(durationMillis: Int, amplitude: Int, attention: Boolean): Boolean =
    runCatching {
      play(VibrationEffect.createOneShot(durationMillis.coerceAtLeast(1).toLong(), amplitude.coerceIn(1, 255)), attention)
    }.getOrDefault(false)

  override fun platform(type: androidx.compose.ui.hapticfeedback.HapticFeedbackType) {
    val compose = platformHaptics
    if (compose != null) {
      runCatching { compose.performHapticFeedback(type) }
      return
    }
    // Senza Compose non c'e' una costante di tocco da chiedere a un View: si suona l'effetto di
    // fabbrica piu' vicino. Con la stessa rete di sempre sotto: un vibratore che rifiuta non deve
    // far cadere chi sta scrivendo su una tastiera.
    runCatching {
      val predefined = predefinedHapticFor(type)
      val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        VibrationEffect.createPredefined(predefined.effectId)
      } else {
        VibrationEffect.createWaveform(legacyWaveformFor(predefined), NO_REPEAT)
      }
      play(effect, attention = false)
    }
  }

  override val systemHapticsEnabled: Boolean
    get() = runCatching { Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }.getOrDefault(true)

  /**
   * Il risparmio energetico, e da F8.20 anche il posto solo delle condizioni del telefono
   * ([FluidDeviceConditions], `FluidWork.ContinuousHaptics`): la stessa regola, che vale anche per la simulazione della
   * galleria e delle prove. Senza nessuno che legge le condizioni resta com'era.
   */
  override val powerSave: Boolean
    get() = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true ||
      !FluidDeviceConditions.allows(FluidWork.ContinuousHaptics).allowed
}

/** `VibrationEffect.createWaveform(timings, repeat)`: -1 e' "suona una volta e basta". */
private const val NO_REPEAT = -1

/**
 * L'aptica dell'engine per il codice che non e' Compose: una tastiera (`InputMethodService`), un
 * `View`, un servizio, un'attivita' a viste.
 *
 * E' lo stesso motore di quello che `FluidTheme` da' ai componenti — composizioni di primitive dove il
 * telefono le ha, una vibrazione sola per momento, i tick continui che si diradano e spariscono in
 * risparmio energetico, l'interruttore dell'app davanti a tutto — con una differenza: il ripiego dove le
 * primitive mancano non e' la costante di tocco del sistema (serve un `View`, o il `HapticFeedback` di
 * Compose, e qui non ci sono) ma l'effetto di fabbrica del vibratore piu' vicino ([predefinedHapticFor]).
 * Una tastiera che chiamava `View.performHapticFeedback` a mano sceglieva da sola le costanti e non
 * aveva nessuna di queste reti; adesso dice un evento del vocabolario, e il resto e' dell'engine.
 *
 * **Creala una volta** (un campo del servizio o della vista), non a ogni evento: tiene lo stato delle
 * reti — i 70 ms che fanno dei due eventi di un controllo uno solo, i 40 ms dei tick, il tetto della
 * grana — e chiede al telefono le primitive una volta sola. Un'istanza diversa da quella del tema non
 * condivide le reti con lui: un'app che mescola Compose e viste suona due volte lo stesso istante
 * se lo dice da due parti.
 *
 * Il permesso `VIBRATE` lo dichiara `engine-ui`.
 *
 * @param enabled letto a **ogni** evento: e' l'interruttore dell'app (`EngineSettings.hapticsEnabled`),
 *   e cambiarlo dalle impostazioni vale subito, senza ricreare niente.
 * @param strength la forza (`EngineSettings.hapticsStrength`, da [EngineHapticsStrength.Min] a
 *   [EngineHapticsStrength.Max], 1 di serie), letta a **ogni** evento come [enabled]. Dove il telefono non sa regolarla
 *   il colpo resta a forza fissa: `FluidHaptics.strengthControl` lo dice.
 */
fun fluidHapticsFor(
  context: Context,
  enabled: () -> Boolean,
  strength: () -> Float,
): FluidHaptics = fluidHapticsForPort(AndroidHapticPort(context.applicationContext ?: context), enabled, strength)

/**
 * Il motore di [fluidHapticsFor] su una porta qualunque (F8.74): le reti sul filo di chi chiama, la chiamata al vibratore
 * nella coda del processo, la costante di piattaforma dal filo della coda (la porta senza `View` la suona con gli effetti
 * di fabbrica). Le prove ci mettono una porta finta.
 */
internal fun fluidHapticsForPort(
  port: HapticPort,
  enabled: () -> Boolean,
  strength: () -> Float,
  delivery: FluidHapticDelivery = FluidHapticDelivery.Viewless,
): FluidHapticsImpl = FluidHapticsImpl(port, enabled, System::currentTimeMillis, strength, delivery)

/**
 * [fluidHapticsFor] con la forza di serie (1): la forma di sempre, `fluidHapticsFor(context) { prefs.hapticsEnabled }`.
 *
 * R19 · Due firme e non una con `strength` in coda: F8.66 aveva aggiunto la forza come **ultimo** parametro con un valore
 * di serie, e la lambda fuori dalle parentesi finiva su `strength` (un `Boolean` dove serve un `Float`): le app che la
 * scrivevano così non compilavano più (l'ha trovato la Fluid Keyboard). Con una sola firma a tre e `enabled` di serie
 * Kotlin non sa scegliere fra le due; per questo nella firma a tre `enabled` e `strength` si passano tutti e due.
 */
fun fluidHapticsFor(
  context: Context,
  enabled: () -> Boolean = { true },
): FluidHaptics = fluidHapticsFor(context, enabled = enabled, strength = { EngineHapticsStrength.Default })

/**
 * L'istanza per un tema: una per composizione del tema, che legge l'interruttore a ogni evento.
 *
 * Dalla F8.74 la composizione e il colpo d'ampiezza vanno al vibratore dalla coda del processo, come per [fluidHapticsFor];
 * la costante di piattaforma passa dal `HapticFeedback` di Compose, cioe' da un `View`, e resta sul filo principale.
 */
@Composable
fun rememberAndroidFluidHaptics(enabled: Boolean, strength: Float = EngineHapticsStrength.Default): FluidHaptics {
  val context = LocalContext.current
  val platform = LocalHapticFeedback.current
  val enabledState = rememberUpdatedState(enabled)
  val strengthState = rememberUpdatedState(strength)
  return remember(context, platform) {
    FluidHapticsImpl(
      AndroidHapticPort(context.applicationContext, platform),
      enabled = { enabledState.value },
      clock = System::currentTimeMillis,
      strength = { strengthState.value },
      delivery = FluidHapticDelivery.Theme,
    )
  }
}
