/*
 * Le ruote pronte (4.0, F8.2): la durata del timer di Orologio (`UIDatePicker.Mode.countDownTimer`) e l'ora di
 * `UIDatePicker` a ruota. Sono [FluidWheelPicker] con le colonne **collegate**: il valore e' uno (una durata, un'ora),
 * le colonne ne sono le parti, e una parte che cambia puo' muoverne un'altra (AM e PM che girano quando l'ora passa da
 * 11 a 12; una durata che non scende sotto il minimo). Codice del Fluid Engine.
 */
package dev.antigravity.fluidengine.ui.fluid

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import java.text.DateFormatSymbols
import java.time.LocalTime
import java.util.Locale
import kotlin.math.min
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Le parole di una durata a ruota: le unita' ferme nella fascia (il timer di Orologio scrive «ore», «min», «s») e i
 * nomi delle colonne per TalkBack. Di serie (F8.53) seguono la lingua del telefono: italiano se e' italiano, altrimenti
 * inglese; `FluidDurationUnits()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidDurationUnits(
  val hours: String = "ore",
  val minutes: String = "min",
  val seconds: String = "s",
  val hoursName: String = "Ore",
  val minutesName: String = "Minuti",
  val secondsName: String = "Secondi",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidDurationUnits() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidDurationUnits()` in italiano, [english] in inglese. Di serie la ruota usa quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidDurationUnits = ByLanguage.of(language)

    /** Le stesse in inglese, come il timer di Orologio in inglese: «hours», «min», «sec». */
    fun english(): FluidDurationUnits = FluidDurationUnits(
      hours = "hours",
      minutes = "min",
      seconds = "sec",
      hoursName = "Hours",
      minutesName = "Minutes",
      secondsName = "Seconds",
    )
  }
}

/**
 * La durata a ruota del timer di Orologio: ore, minuti e (di serie) secondi, ognuno con la sua unita' ferma nella
 * fascia. Il valore e' uno, in secondi ([seconds]); le colonne lo scompongono.
 *
 * **Le colonne sono collegate.** Una durata sotto [minimumSeconds] non si sceglie: se la ruota si ferma su `0 ore 0 min
 * 0 s`, la colonna piu' piccola va al minimo da sola, come `UIDatePicker.Mode.countDownTimer` che non lascia zero
 * minuti.
 *
 * **Di serie nessuna colonna gira all'infinito**, come il timer di Orologio di iOS 26 e 27: sopra «0 ore» e sopra «0 s»
 * non c'e' niente (F8.2c, dalle schermate di `riferimenti/`). Con [cyclic] minuti e secondi girano (dopo 59 torna 0),
 * come la ruota di `countDownTimer` fino a iOS 13; le ore mai (0…[maxHours]).
 *
 * @param seconds la durata scelta, in secondi.
 * @param onSecondsChange la ruota si e' fermata su un'altra durata (gia' portata dentro i limiti).
 * @param showSeconds la colonna dei secondi, come il timer di Orologio; senza, ore e minuti come `countDownTimer`.
 * @param maxHours l'ultima ora (23 in Orologio).
 * @param minuteInterval il passo dei minuti (`minuteInterval` di `UIDatePicker`: 1, 5, 15…), un divisore di 60.
 * @param minimumSeconds la durata piu' corta: di serie un secondo, o un minuto senza secondi.
 * @param units le parole: di serie (F8.53) quelle della lingua del telefono ([FluidDurationUnits.of]).
 * @param cyclic minuti e secondi girano all'infinito; di serie no, come il timer di Orologio di iOS 27.
 * @param state stato pubblico opzionale (R40 · P-119) per sapere se la ruota gira ([FluidDurationWheelState.turning]),
 *   leggere la durata al centro ([FluidDurationWheelState.seconds]) e fermarla subito su un tasto di conferma
 *   ([FluidDurationWheelState.stop]).
 */
@Composable
fun FluidDurationWheel(
  seconds: Long,
  onSecondsChange: (Long) -> Unit,
  modifier: Modifier = Modifier,
  showSeconds: Boolean = true,
  maxHours: Int = 23,
  minuteInterval: Int = 1,
  minimumSeconds: Long = if (showSeconds) 1L else 60L,
  units: FluidDurationUnits = FluidDurationUnits.of(fluidLanguage()),
  enabled: Boolean = true,
  cyclic: Boolean = false,
  state: FluidDurationWheelState = rememberFluidDurationWheelState(),
) {
  FluidDurationWheelColumns(
    seconds = seconds,
    onSecondsChange = onSecondsChange,
    modifier = modifier,
    showSeconds = showSeconds,
    maxHours = maxHours,
    minuteInterval = minuteInterval,
    minimumSeconds = minimumSeconds,
    units = units,
    enabled = enabled,
    cyclic = cyclic,
    hold = state.hold,
    state = state,
  )
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidDurationWheel(
  seconds: Long,
  onSecondsChange: (Long) -> Unit,
  modifier: Modifier = Modifier,
  showSeconds: Boolean = true,
  maxHours: Int = 23,
  minuteInterval: Int = 1,
  minimumSeconds: Long = if (showSeconds) 1L else 60L,
  units: FluidDurationUnits = FluidDurationUnits.of(fluidLanguage()),
  enabled: Boolean = true,
  cyclic: Boolean = false,
) = FluidDurationWheel(
  seconds = seconds,
  onSecondsChange = onSecondsChange,
  modifier = modifier,
  showSeconds = showSeconds,
  maxHours = maxHours,
  minuteInterval = minuteInterval,
  minimumSeconds = minimumSeconds,
  units = units,
  enabled = enabled,
  cyclic = cyclic,
  state = rememberFluidDurationWheelState(),
)

/**
 * R40 · P-119 · Stato pubblico di [FluidDurationWheel]: dice se la ruota gira ([turning]), quale durata e' al centro
 * adesso ([seconds], [showing]) e permette di fermarla subito alla conferma ([stop]), senza aspettare la fine del lancio.
 */
@Stable
class FluidDurationWheelState {
  private data class Config(val maxHours: Int, val showSeconds: Boolean, val minuteInterval: Int, val minimumSeconds: Long)

  internal val hold = FluidWheelHold()
  private var bindOwner: Any? = null
  private var attached: Boolean = false
  private var config: Config? = null
  private var composedSeconds: Long? = null
  private var snapshotSeconds: Long? by mutableStateOf(null)
  private var pendingSeconds: Long? by mutableStateOf(null)
  private var pendingFrom: Long? = null
  private var attachedVersion: Int by mutableIntStateOf(0)
  private var readBeforeAttach: Boolean = false
  private var boundLatest: (() -> Long)? = null
  private var onStopCommit: ((Long) -> Unit)? = null
  private var scope: CoroutineScope? = null
  private var pendingJob: Job? = null

  /** Vero mentre almeno una colonna gira per il dito e il suo valore non e' ancora arrivato al chiamante. */
  val turning: Boolean get() = hold.turning

  /** La durata (in secondi) al centro della ruota adesso, portata dentro i suoi limiti; nulla se scollegata. */
  val seconds: Long?
    get() {
      @Suppress("UNUSED_VARIABLE")
      val version = attachedVersion
      @Suppress("UNUSED_VARIABLE")
      val snap = snapshotSeconds
      val pending = pendingSeconds
      if (!attached) {
        readBeforeAttach = true
        return null
      }
      val base = if (hold.turning) {
        composedSeconds
      } else {
        pending?.takeIf { pendingFrom == composedSeconds } ?: composedSeconds
      } ?: return null
      return showing(base)
    }

  /** La durata al centro della ruota: per le colonne che girano la voce nella fascia adesso, per le altre quella di [chosen]. */
  fun showing(chosen: Long): Long {
    if (!hold.turning) return chosen
    val cfg = config ?: return chosen
    return fluidDurationShown(hold, chosen, cfg.maxHours, cfg.showSeconds, cfg.minuteInterval, cfg.minimumSeconds)
  }

  /** Ferma ogni colonna sulla voce al centro e restituisce la durata corrispondente (senza chiamare `onSecondsChange`). */
  fun stop(chosen: Long): Long = showing(chosen).also { hold.stop() }

  /**
   * Ferma ogni colonna sulla voce al centro, la consegna a `onSecondsChange` se diversa e la restituisce.
   * A ruota ferma restituisce la durata corrente senza chiamare `onSecondsChange`; due conferme di fila danno lo stesso
   * valore. Se il chiamante rifiuta/ignora la durata proposta, al rientro della ruota `seconds` e i `stop()` successivi
   * tornano al valore reale. Nullo solo se lo stato non e' collegato a nessuna [FluidDurationWheel].
   */
  fun stop(): Long? {
    if (!attached) return null
    val base = boundLatest?.invoke() ?: composedSeconds ?: return null
    val result = showing(base)
    if (hold.turning) {
      val changed = result != base
      hold.stop(recheckRejection = true)
      if (changed) setPending(result, composedSeconds)
      onStopCommit?.invoke(result)
    }
    return result
  }

  private fun setPending(next: Long, from: Long?) {
    pendingJob?.cancel()
    pendingFrom = from
    pendingSeconds = next
    pendingJob = scope?.launch {
      withFrameNanos { }
      withFrameNanos { }
      pendingJob = null
      pendingFrom = null
      if (pendingSeconds != null) pendingSeconds = null
    }
  }

  private fun clearPending() {
    pendingJob?.cancel()
    pendingJob = null
    pendingFrom = null
    if (pendingSeconds != null) pendingSeconds = null
  }

  @Composable
  internal fun Bind(
    maxHours: Int,
    showSeconds: Boolean,
    minuteInterval: Int,
    minimumSeconds: Long,
    shown: Long,
    latest: () -> Long,
    commit: (Long) -> Unit,
  ) {
    val next = Config(maxHours, showSeconds, minuteInterval, minimumSeconds)
    val bindScope = rememberCoroutineScope()
    val token = remember { Any() }
    val changed = attached && composedSeconds != shown
    bindOwner = token
    attached = true
    config = next
    composedSeconds = shown
    boundLatest = latest
    onStopCommit = commit
    scope = bindScope
    SideEffect {
      if (changed) {
        clearPending()
        if (snapshotSeconds != shown) snapshotSeconds = shown
      } else if (readBeforeAttach) {
        readBeforeAttach = false
        if (snapshotSeconds != shown) snapshotSeconds = shown
        attachedVersion++
      }
    }
    DisposableEffect(this, token) {
      onDispose {
        if (bindOwner === token) {
          bindOwner = null
          attached = false
          config = null
          composedSeconds = null
          boundLatest = null
          onStopCommit = null
          scope = null
          readBeforeAttach = false
          clearPending()
          if (snapshotSeconds != null) snapshotSeconds = null
          attachedVersion++
        }
      }
    }
  }
}

/** R40 · P-119 · Crea e ricorda un [FluidDurationWheelState] per leggere o fermare [FluidDurationWheel] alla conferma. */
@Composable
fun rememberFluidDurationWheelState(): FluidDurationWheelState = remember { FluidDurationWheelState() }

/**
 * R39-AC · La durata al centro di [hold] (ore, minuti, secondi): per una colonna che gira la voce nella fascia adesso, per le
 * altre quella di [chosen]. Portata dentro gli stessi limiti della ruota da ferma.
 */
internal fun fluidDurationShown(
  hold: FluidWheelHold, chosen: Long, maxHours: Int, showSeconds: Boolean, minuteInterval: Int, minimumSeconds: Long,
): Long {
  val interval = fluidWheelMinuteInterval(minuteInterval)
  val from = fluidDurationClamp(chosen, maxHours, showSeconds, interval, minimumSeconds)
  val hours = hold.shown(0, (from / 3600L).toInt())
  val minutes = hold.shown(1, (from % 3600L / 60L).toInt() / interval) * interval
  val secs = if (showSeconds) hold.shown(2, (from % 60L).toInt()) else 0
  return fluidDurationClamp(hours * 3600L + minutes * 60L + secs, maxHours, showSeconds, interval, minimumSeconds)
}

/** [FluidDurationWheel], con [hold] che dice le voci al centro mentre gira. */
@Composable
internal fun FluidDurationWheelColumns(
  seconds: Long,
  onSecondsChange: (Long) -> Unit,
  modifier: Modifier,
  showSeconds: Boolean,
  maxHours: Int,
  minuteInterval: Int,
  minimumSeconds: Long,
  units: FluidDurationUnits,
  enabled: Boolean,
  cyclic: Boolean,
  hold: FluidWheelHold?,
  state: FluidDurationWheelState? = null,
) {
  val interval = fluidWheelMinuteInterval(minuteInterval)
  val clamped = fluidDurationClamp(seconds, maxHours, showSeconds, interval, minimumSeconds)
  val hours = (clamped / 3600L).toInt()
  val minutes = ((clamped % 3600L) / 60L).toInt()
  val secs = (clamped % 60L).toInt()
  // Le parti come le mostrano le ruote, anche sotto il minimo: zero minuti da soli non valgono, accanto a due ore si'.
  val latest = rememberFluidWheelLatest(clamped)
  val change by rememberUpdatedState(onSecondsChange)
  fun propose(h: Int, m: Int, s: Int) {
    val before = fluidDurationClamp(latest.value, maxHours, showSeconds, interval, minimumSeconds)
    val parts = h * 3600L + m * 60L + s
    val next = fluidDurationClamp(parts, maxHours, showSeconds, interval, minimumSeconds)
    latest.propose(parts)
    if (next != before) change(next)
  }
  fun proposeSeconds(nextSeconds: Long) {
    val before = fluidDurationClamp(latest.value, maxHours, showSeconds, interval, minimumSeconds)
    val next = fluidDurationClamp(nextSeconds, maxHours, showSeconds, interval, minimumSeconds)
    latest.propose(next)
    if (next != before) change(next)
  }
  state?.Bind(
    maxHours = maxHours,
    showSeconds = showSeconds,
    minuteInterval = interval,
    minimumSeconds = minimumSeconds,
    shown = clamped,
    latest = { fluidDurationClamp(latest.value, maxHours, showSeconds, interval, minimumSeconds) },
    commit = ::proposeSeconds,
  )
  val minuteCount = 60 / interval
  val columns = buildList {
    add(
      FluidWheelColumn(
        count = maxHours.coerceAtLeast(0) + 1,
        selected = hours,
        onSelectedChange = { propose(it, (latest.value % 3600L / 60L).toInt(), (latest.value % 60L).toInt()) },
        label = remember { { i: Int -> i.toString() } },
        unit = units.hours,
        contentDescription = units.hoursName,
      ),
    )
    add(
      FluidWheelColumn(
        count = minuteCount,
        selected = minutes / interval,
        onSelectedChange = { propose((latest.value / 3600L).toInt(), it * interval, (latest.value % 60L).toInt()) },
        label = remember(interval) { { i: Int -> (i * interval).toString() } },
        cyclic = cyclic,
        unit = units.minutes,
        contentDescription = units.minutesName,
      ),
    )
    if (showSeconds) {
      add(
        FluidWheelColumn(
          count = 60,
          selected = secs,
          onSelectedChange = { propose((latest.value / 3600L).toInt(), (latest.value % 3600L / 60L).toInt(), it) },
          label = remember { { i: Int -> i.toString() } },
          cyclic = cyclic,
          unit = units.seconds,
          contentDescription = units.secondsName,
        ),
      )
    }
  }
  FluidWheelColumns(columns, hold, modifier, enabled)
}

/**
 * L'ora a ruota di `UIDatePicker` (`.time`, stile `.wheels`): ore e minuti, e in 12 ore anche AM e PM, nell'ordine della
 * lingua (in coreano e in giapponese AM e PM vengono prima). Fatta per stare in un foglio o in una riga che si apre, e
 * per prendere il posto dei tasti «−» e «+» di `FluidDateTimeSheet` (F8.8, e dalla R39 · M-151 e' quello che il foglio usa).
 *
 * **Le colonne sono collegate**, come in iOS: in 12 ore la ruota delle ore che passa da 11 a 12 (o torna da 12 a 11)
 * gira anche AM e PM. Il verso e' quello del moto vero della colonna, contato in voci (F8.2d): 8 AM portate avanti di
 * 6 voci fanno le 2 PM, indietro di 6 le 2 AM, e un lancio lungo gira AM e PM a ogni passaggio fra 11 e 12, **mentre**
 * le ore passano e non quando si fermano (R39-AC): mattina e pomeriggio sono giusti in ogni istante. Le ore e i
 * minuti girano all'infinito; i minuti non portano le ore (59 → 00 resta nella stessa ora, come in iOS).
 *
 * @param time l'ora scelta; i secondi si ignorano.
 * @param onTimeChange la ruota si e' fermata su un'altra ora.
 * @param use24Hour di serie quello del sistema.
 * @param locale le parole di AM e PM e l'ordine delle colonne. Di serie (F8.53) [fluidFormatLocale]: quella del telefono
 *   se e' della lingua delle parole dell'engine (it-IT, en-GB restano tali), altrimenti l'inglese, cosi' AM e PM non
 *   sono di un'altra lingua rispetto ai nomi delle colonne.
 * @param minuteInterval il passo dei minuti (1, 5, 15…), un divisore di 60: l'ora data si arrotonda per difetto.
 * @param hourDescription il nome della colonna delle ore per TalkBack; di serie quello di `FluidLabels`.
 * @param minuteDescription quello dei minuti.
 * @param state stato pubblico opzionale (R40 · P-119) per leggere l'ora al centro mentre la ruota gira
 *   ([FluidTimeWheelState.time], [FluidTimeWheelState.turning]) e fermarla subito su un tasto di conferma
 *   ([FluidTimeWheelState.stop]), anche fuori da [FluidDateTimeSheet].
 */
@Composable
fun FluidTimeWheel(
  time: LocalTime,
  onTimeChange: (LocalTime) -> Unit,
  modifier: Modifier = Modifier,
  use24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
  locale: Locale = fluidFormatLocale(),
  minuteInterval: Int = 1,
  hourDescription: String = LocalFluidLabels.current.dateTime.hour,
  minuteDescription: String = LocalFluidLabels.current.dateTime.minute,
  enabled: Boolean = true,
  state: FluidTimeWheelState = rememberFluidTimeWheelState(),
) {
  FluidTimeWheelColumns(time, onTimeChange, modifier, use24Hour, locale, minuteInterval, hourDescription, minuteDescription,
    enabled, state = state)
}

@Deprecated("Firma mantenuta per la compatibilita' binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidTimeWheel(
  time: LocalTime,
  onTimeChange: (LocalTime) -> Unit,
  modifier: Modifier = Modifier,
  use24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
  locale: Locale = fluidFormatLocale(),
  minuteInterval: Int = 1,
  hourDescription: String = LocalFluidLabels.current.dateTime.hour,
  minuteDescription: String = LocalFluidLabels.current.dateTime.minute,
  enabled: Boolean = true,
) = FluidTimeWheel(
  time = time,
  onTimeChange = onTimeChange,
  modifier = modifier,
  use24Hour = use24Hour,
  locale = locale,
  minuteInterval = minuteInterval,
  hourDescription = hourDescription,
  minuteDescription = minuteDescription,
  enabled = enabled,
  state = rememberFluidTimeWheelState(),
)

/**
 * R39-AC / R40 · P-119 · Stato pubblico di [FluidTimeWheel]: dice se la ruota sta girando ([turning]), quale ora si legge
 * al centro adesso ([time], [showing]) e permette di fermarla subito su un tasto di conferma ([stop]), sia dentro
 * [FluidDateTimeSheet] sia fuori dal foglio.
 */
@Stable
class FluidTimeWheelState {
  /** Quale colonna e' quale: l'ordine lo decide la lingua. [period] e' −1 a 24 ore. */
  private data class Columns(val hour: Int, val minute: Int, val period: Int, val interval: Int)

  internal val hold = FluidWheelHold()
  private var bindOwner: Any? = null
  private var attached: Boolean = false
  private var columns: Columns? = null
  private var composedTime: LocalTime? = null
  private var snapshotTime: LocalTime? by mutableStateOf(null)
  private var pendingTime: LocalTime? by mutableStateOf(null)
  private var pendingFrom: LocalTime? = null
  private var attachedVersion: Int by mutableIntStateOf(0)
  private var readBeforeAttach: Boolean = false
  private var boundLatest: (() -> LocalTime)? = null
  private var onStopCommit: ((LocalTime) -> Unit)? = null
  private var scope: CoroutineScope? = null
  private var pendingJob: Job? = null

  /** Vero mentre almeno una colonna gira per il dito e il suo valore non e' ancora arrivato al chiamante. */
  val turning: Boolean get() = hold.turning

  /**
   * L'ora al centro della ruota adesso: pronta gia' al primo fotogramma di composizione, si aggiorna mentre la ruota
   * gira e non scrive niente a riposo. Nullo solo se lo stato non e' collegato a nessuna [FluidTimeWheel].
   */
  val time: LocalTime?
    get() {
      @Suppress("UNUSED_VARIABLE")
      val version = attachedVersion
      @Suppress("UNUSED_VARIABLE")
      val snap = snapshotTime
      val pending = pendingTime
      if (!attached) {
        readBeforeAttach = true
        return null
      }
      val base = if (hold.turning) {
        composedTime
      } else {
        pending?.takeIf { pendingFrom == composedTime } ?: composedTime
      } ?: return null
      return showing(base)
    }

  /**
   * L'ora al centro della ruota: per una colonna che gira la voce nella fascia adesso, per le altre quella di [chosen], l'ora
   * gia' scelta. A 12 ore mattina e pomeriggio sono quelli che si leggono: le ore che passano le 12 girano AM e PM mentre si
   * muovono, e se il dito gira anche quella ruota vale la voce che ci sta al centro.
   */
  fun showing(chosen: LocalTime): LocalTime {
    if (!hold.turning) return chosen
    val at = columns ?: return chosen
    val minute = hold.shown(at.minute, -1).let {
      if (it < 0) chosen.minute / at.interval * at.interval else (it * at.interval).coerceIn(0, 59)
    }
    val hour = if (at.period < 0) hold.shown(at.hour, chosen.hour).coerceIn(0, 23) else {
      val now = turningHour(chosen.hour).let { if (it < 0) chosen.hour else it }
      now % 12 + if (hold.shown(at.period, now / 12) == 1) 12 else 0
    }
    return chosen.withHour(hour).withMinute(minute)
  }

  private val hours: FluidWheelDriver? get() = columns?.let { if (it.period < 0) null else hold.drivers.getOrNull(it.hour) }

  /** A 12 ore, l'ora di 24 al centro della ruota delle ore che gira, contata da [chosen] come fara' la posa; −1 se e' ferma. */
  private fun turningHour(chosen: Int): Int {
    val driver = hours?.takeIf { it.turning } ?: return -1
    return fluidTimeWheelHour12(chosen, driver.centred, driver.turnedRows)
  }

  /** La parte del giorno (0 o 1) delle ore che girano, contate da [chosen]; −1 se sono ferme. */
  internal fun turningPeriod(chosen: Int): Int = turningHour(chosen).let { if (it < 0) -1 else it / 12 }

  /** La ruota delle ore che gira porta con se' quella di AM e PM; [chosen] e' l'ora scelta, da cui si contano le voci. */
  internal fun gear(chosen: () -> Int): FluidWheelGear = object : FluidWheelGear {
    private val period: FluidWheelDriver? get() = columns?.let { hold.drivers.getOrNull(it.period) }

    override fun turned() {
      val hour = turningHour(chosen())
      val position = hours?.position ?: return
      if (hour >= 0) period?.gearTo(fluidTimeWheelPeriodRow(hour, position - fluidDetentRound(position)))
    }

    override fun rested() { period?.gearRest() }
  }

  /** Ferma ogni colonna sulla voce che sta al centro e dice che ora fanno. Chi lo chiama ne fa la nuova ora scelta. */
  fun stop(chosen: LocalTime): LocalTime = showing(chosen).also { hold.stop() }

  /**
   * R40 · P-119 · Ferma ogni colonna sulla voce al centro, la consegna a `onTimeChange` se diversa e la restituisce.
   * A ruota ferma restituisce l'ora corrente senza richiamare `onTimeChange`; due conferme di fila danno la stessa ora.
   * Se il chiamante rifiuta/ignora l'ora proposta, al rientro della ruota `time` e i `stop()` successivi tornano
   * fedelmente all'ora reale. Nullo solo se lo stato non e' collegato a nessuna [FluidTimeWheel].
   */
  fun stop(): LocalTime? {
    if (!attached) return null
    val base = boundLatest?.invoke() ?: composedTime ?: return null
    val result = showing(base)
    if (hold.turning) {
      val changed = result != base
      hold.stop(recheckRejection = changed)
      if (changed) setPending(result, composedTime)
      onStopCommit?.invoke(result)
    }
    return result
  }

  private fun setPending(next: LocalTime, from: LocalTime?) {
    pendingJob?.cancel()
    pendingFrom = from
    pendingTime = next
    pendingJob = scope?.launch {
      withFrameNanos { }
      withFrameNanos { }
      pendingJob = null
      pendingFrom = null
      if (pendingTime != null) pendingTime = null
    }
  }

  private fun clearPending() {
    pendingJob?.cancel()
    pendingJob = null
    pendingFrom = null
    if (pendingTime != null) pendingTime = null
  }

  /** La ruota composta adesso; finche' resta. */
  @Composable
  internal fun Bind(
    hour: Int,
    minute: Int,
    period: Int,
    interval: Int,
    shown: LocalTime,
    latest: () -> LocalTime,
    commit: (LocalTime) -> Unit,
  ) {
    val next = Columns(hour, minute, period, interval)
    val bindScope = rememberCoroutineScope()
    val token = remember { Any() }
    val changed = attached && composedTime != shown
    bindOwner = token
    attached = true
    columns = next
    composedTime = shown
    boundLatest = latest
    onStopCommit = commit
    scope = bindScope
    SideEffect {
      if (changed) {
        clearPending()
        if (snapshotTime != shown) snapshotTime = shown
      } else if (readBeforeAttach) {
        readBeforeAttach = false
        if (snapshotTime != shown) snapshotTime = shown
        attachedVersion++
      }
    }
    DisposableEffect(this, token) {
      onDispose {
        if (bindOwner === token) {
          bindOwner = null
          attached = false
          columns = null
          composedTime = null
          boundLatest = null
          onStopCommit = null
          scope = null
          readBeforeAttach = false
          clearPending()
          if (snapshotTime != null) snapshotTime = null
          attachedVersion++
        }
      }
    }
  }
}

/** R40 · P-119 · Crea e ricorda un [FluidTimeWheelState] per leggere o fermare [FluidTimeWheel] alla conferma. */
@Composable
fun rememberFluidTimeWheelState(): FluidTimeWheelState = remember { FluidTimeWheelState() }

/** [FluidTimeWheel], con [state] che dice l'ora al centro mentre gira. */
@Composable
internal fun FluidTimeWheelColumns(
  time: LocalTime,
  onTimeChange: (LocalTime) -> Unit,
  modifier: Modifier,
  use24Hour: Boolean,
  locale: Locale,
  minuteInterval: Int,
  hourDescription: String,
  minuteDescription: String,
  enabled: Boolean,
  state: FluidTimeWheelState?,
) {
  val interval = fluidWheelMinuteInterval(minuteInterval)
  val shown = time.withSecond(0).withNano(0).withMinute(time.minute / interval * interval)
  val latest = rememberFluidWheelLatest(shown)
  val change by rememberUpdatedState(onTimeChange)
  fun propose(next: LocalTime) {
    if (next == latest.value) return
    latest.propose(next)
    change(next)
  }
  val wheel = state ?: remember { FluidTimeWheelState() }
  val gear = remember(wheel, latest) { wheel.gear { latest.value.hour } }
  val minuteColumn = FluidWheelColumn(
    count = 60 / interval,
    selected = shown.minute / interval,
    onSelectedChange = { propose(latest.value.withMinute(it * interval)) },
    label = remember(interval) { { i: Int -> (i * interval).toString().padStart(2, '0') } },
    cyclic = true,
    contentDescription = minuteDescription,
    textAlign = TextAlign.Start,
    stateDescription = remember(interval) { { i: Int -> (i * interval).toString().padStart(2, '0') } },
  )
  val periodFirst = if (use24Hour) false else remember(locale) { fluidTimeWheelPeriodFirst(locale) }
  val columns = if (use24Hour) {
    listOf(
      FluidWheelColumn(
        count = 24,
        selected = shown.hour,
        onSelectedChange = { propose(latest.value.withHour(it)) },
        label = remember { { i: Int -> i.toString().padStart(2, '0') } },
        cyclic = true,
        contentDescription = hourDescription,
        textAlign = TextAlign.End,
      ),
      minuteColumn,
    )
  } else {
    val symbols = remember(locale) { DateFormatSymbols.getInstance(locale).amPmStrings }
    val hourColumn = FluidWheelColumn(
      count = 12,
      // 12, 1, 2, … 11: la voce 0 e' «12», come in iOS.
      selected = shown.hour % 12,
      onSelectedChange = { index -> propose(fluidTimeWheelHour12(latest.value, index)) },
      label = remember { { i: Int -> if (i == 0) "12" else i.toString() } },
      cyclic = true,
      contentDescription = hourDescription,
      textAlign = TextAlign.End,
    ).withTravel { index, rows -> propose(fluidTimeWheelHour12(latest.value, index, rows)) }.withGear(gear)
    val periodColumn = FluidWheelColumn(
      count = 2,
      selected = if (shown.hour < 12) 0 else 1,
      // Se intanto girano anche le ore si cambia la parte del giorno che si legge, non quella dell'ora di partenza.
      onSelectedChange = { p ->
        val from = latest.value
        val now = wheel.turningPeriod(from.hour).let { if (it < 0) from.hour / 12 else it }
        if (p != now) propose(from.withHour((from.hour + 12) % 24))
        gear.turned()
      },
      label = remember(symbols) { { i: Int -> symbols[i] } },
      // R39 (M-151): la ruota di AM e PM ha un nome per TalkBack, preso dalla lingua («AM/PM»): senza, leggeva solo il valore.
      contentDescription = symbols[0] + "/" + symbols[1],
      textAlign = TextAlign.Start,
    ).withLive { wheel.turningPeriod(latest.value.hour) }
    // Un'ora nuova dall'app mentre la ruota gira cambia da dove si contano le voci.
    SideEffect { gear.turned() }
    if (periodFirst) listOf(periodColumn, hourColumn, minuteColumn) else listOf(hourColumn, minuteColumn, periodColumn)
  }
  val first = if (periodFirst) 1 else 0
  wheel.Bind(
    hour = first,
    minute = first + 1,
    period = if (use24Hour) -1 else if (periodFirst) 0 else 2,
    interval = interval,
    shown = shown,
    latest = { latest.value },
    commit = ::propose,
  )
  FluidWheelColumns(columns, wheel.hold, modifier, enabled)
}

/**
 * R39-AC · Il valore di piu' ruote affiancate che ne compongono uno solo (un'ora, una durata), da cui ogni ruota parte per
 * cambiare la parte sua. E' l'**ultimo proposto**, non quello dell'ultima composizione: due ruote che si fermano nello stesso
 * fotogramma parlano tutt'e due prima che la pagina si ricomponga, e la seconda riportava la prima al valore di prima.
 *
 * Il valore vero resta del chiamante. Quando ne compone un altro vale quello; se non accetta (lo rifiuta, o ne tiene uno
 * uguale a prima) due fotogrammi dopo si torna al suo, lo stesso tempo che aspetta la ruota per tornare indietro.
 */
internal class FluidWheelLatest<T>(private var shown: T, private val scope: CoroutineScope) {
  /** Da qui parte la prossima proposta. Si legge nei gesti, mai nella composizione. */
  var value: T = shown
    private set

  private var answer: Job? = null

  /** Una ruota propone [next]. L'attesa e' una sola: quella di prima non deve cancellare una proposta appena fatta. */
  fun propose(next: T) {
    value = next
    answer?.cancel()
    answer = scope.launch {
      withFrameNanos { }
      withFrameNanos { }
      value = shown
    }
  }

  /** Il chiamante mostra [now]. */
  fun composed(now: T) {
    if (now == shown) return
    shown = now
    value = now
    answer?.cancel()
    answer = null
  }
}

@Composable
internal fun <T> rememberFluidWheelLatest(shown: T): FluidWheelLatest<T> {
  val scope = rememberCoroutineScope()
  val latest = remember(scope) { FluidWheelLatest(shown, scope) }
  SideEffect { latest.composed(shown) }
  return latest
}

// ---------------------------------------------------------------------------------------------
// I conti (puri, provati)
// ---------------------------------------------------------------------------------------------

/** Il passo dei minuti valido: un divisore di 60 fra 1 e 30 (come `minuteInterval` di `UIDatePicker`), se no 1. */
internal fun fluidWheelMinuteInterval(interval: Int): Int = if (interval in 1..30 && 60 % interval == 0) interval else 1

/**
 * Una durata portata dentro i suoi limiti: niente sotto [minimumSeconds] ne' oltre `maxHours:59:59`, i minuti al loro
 * passo, e senza secondi tolti i secondi. Sotto il minimo vale il minimo: la parte piu' piccola sale (il
 * `countDownTimer` di iOS che non lascia zero minuti).
 */
internal fun fluidDurationClamp(
  seconds: Long,
  maxHours: Int,
  showSeconds: Boolean,
  minuteInterval: Int,
  minimumSeconds: Long,
): Long {
  val max = maxHours.coerceAtLeast(0) * 3600L + 59L * 60L + if (showSeconds) 59L else 0L
  var value = seconds.coerceIn(0L, max)
  val h = value / 3600L
  val m = (value % 3600L) / 60L / minuteInterval * minuteInterval
  val s = if (showSeconds) value % 60L else 0L
  value = h * 3600L + m * 60L + s
  val floor = minimumSeconds.coerceIn(0L, max)
  if (value < floor) {
    // Il minimo, arrotondato per eccesso al passo che la ruota sa mostrare.
    val step = if (showSeconds) 1L else minuteInterval * 60L
    value = (floor + step - 1) / step * step
  }
  return value.coerceAtMost(max)
}

/**
 * L'ora di 24 che viene dalla ruota delle ore in 12 ore che si ferma su [index] (0 = «12»), partendo da [from], dopo
 * [rows] voci di moto col segno: ogni passaggio fra 11 e 12 gira AM e PM, come in iOS, quindi l'ora e' semplicemente
 * `from + rows` sulle 24 ore. 8 AM avanti di 6 fanno le 2 PM, indietro di 6 le 2 AM; avanti di 18 le 2 AM del giorno
 * dopo; un giro intero (12) gira solo AM e PM.
 *
 * Di serie [rows] e' la strada corta fra le due voci (un'azione senza moto, come «imposta» di TalkBack): era l'unica
 * regola fino a F8.2c, e su 6 voci esatte sceglie l'indietro. Se [rows] non porta a [index] vale la strada corta.
 */
internal fun fluidTimeWheelHour12(
  from: LocalTime,
  index: Int,
  rows: Int = fluidWheelShortestRows(from.hour % 12, index, 12, cyclic = true),
): LocalTime = from.withHour(fluidTimeWheelHour12(from.hour, index, rows))

/** La stessa, sulla sola ora: la legge la ruota di AM e PM a ogni fotogramma, e cosi' non alloca. */
internal fun fluidTimeWheelHour12(from: Int, index: Int, rows: Int): Int {
  val hour = Math.floorMod(from + rows, 24)
  return if (hour % 12 == index) hour else Math.floorMod(from + fluidWheelShortestRows(from % 12, index, 12, cyclic = true), 24)
}

/**
 * R39-AC · Dove sta la ruota di AM e PM (0 AM, 1 PM) mentre al centro di quella delle ore c'e' [hour], di 24, spostata di
 * [offset] voci (da −0,5 a 0,5). Ferma sulla parte del giorno dell'ora, tranne fra 11 e 12: li' fa il suo passo insieme alle
 * ore, e a meta' strada cambiano tutt'e due. La voce al centro e' **sempre** quella di [hour].
 */
internal fun fluidTimeWheelPeriodRow(hour: Int, offset: Float): Float = when {
  hour == 11 && offset > 0f -> min(offset, PeriodHalf)
  hour == 0 && offset < 0f -> min(-offset, PeriodHalf)
  hour == 23 && offset > 0f -> 1f - min(offset, PeriodHalf)
  hour == 12 && offset < 0f -> 1f - min(-offset, PeriodHalf)
  else -> if (hour < 12) 0f else 1f
}

/** Quasi mezza voce: a mezza esatta l'arrotondamento direbbe gia' l'altra. */
private const val PeriodHalf = 0.499f

/** Vero se nella lingua [locale] AM e PM vengono prima dell'ora («오전 9:41»). */
internal fun fluidTimeWheelPeriodFirst(locale: Locale): Boolean {
  val pattern = DateFormat.getBestDateTimePattern(locale, "hm")
  val a = pattern.indexOf('a')
  val h = pattern.indexOfFirst { it == 'h' || it == 'K' }
  return a in 0 until h
}
