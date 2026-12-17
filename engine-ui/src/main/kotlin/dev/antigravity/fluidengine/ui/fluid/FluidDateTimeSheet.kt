package dev.antigravity.fluidengine.ui.fluid

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.toSize
import dev.antigravity.fluidengine.ui.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.min

/** A caller-resolved proposal. The engine never invents domain-specific relative times. */
@Immutable
data class FluidQuickTimeOption(val label: String, val instant: Instant, val detail: String? = null)

/** The absolute result and the zone in which it was chosen; scheduling remains the caller's job. */
@Immutable
data class FluidDateTimeSelection(val instant: Instant, val zone: ZoneId)

/**
 * Generic quick proposals and calendar, presented by the existing glass Sheet portal.
 * Keep this composable mounted while [visible] becomes false, so the host can reverse its opening.
 * The caller closes it in [onDismissRequest] or [onConfirm]; cancellation never confirms.
 *
 * A DST gap is rejected. A repeated wall time requires an explicit UTC offset choice. Bounds are
 * inclusive instants. The custom controls have minute precision; an interval containing no complete
 * minute has no custom selection (exact quick instants remain usable). Confirmation re-reads [clock], so a stale selection cannot escape validation.
 * [locale] controls week start and date formats; the system controls 12/24h unless overridden.
 * No Material picker is used: the existing Fluid rows, press feedback and sheet own the presentation.
 *
 * **R39 · M-151.** «Choose date and time» scrolls the calendar into view inside the sheet. «Confirm» is on for a quick
 * proposal, but with a custom date and time it turns on only after the calendar and the time have been on screen at least
 * once (or touched): never a time the person has not seen. Hours and minutes are wheels, as on iPhone ([FluidTimeWheel]),
 * with AM/PM in 12-hour mode; TalkBack keeps the value and «increase»/«decrease» on each wheel. The default subtitle of a
 * proposal has no seconds. No parameter changed.
 *
 * **R39-AC.** A wheel can keep turning for a few seconds after a flick. «Confirm» does not wait: touching it stops every wheel
 * on the row that is in the middle at that moment, and that is the time it delivers, and the line above the wheels always reads the time in
 * the middle. If that time cannot be chosen (in the past, out of bounds, skipped or repeated by daylight saving) nothing is
 * delivered and the sheet says why. With a hardware keyboard Tab reaches every wheel and the up and down arrows turn it.
 */
@Composable
fun FluidDateTimeSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  onConfirm: (FluidDateTimeSelection) -> Unit,
  quickOptions: List<FluidQuickTimeOption> = emptyList(),
  initialInstant: Instant? = null,
  minimumInstant: Instant? = null,
  maximumInstant: Instant? = null,
  zone: ZoneId = ZoneId.systemDefault(),
  clock: Clock = Clock.systemUTC(),
  locale: Locale = fluidFormatLocale(),
  use24Hour: Boolean = DateFormat.is24HourFormat(LocalContext.current),
  title: String = LocalFluidLabels.current.dateTime.title,
  message: String? = null,
) {
  require(minimumInstant == null || maximumInstant == null || maximumInstant >= minimumInstant)
  val labels = LocalFluidLabels.current.dateTime
  // F8.53 (M-63): la griglia del mese prende le parole dalla stessa lista di quelle del foglio, non dalla Locale.
  val calendarWords = LocalFluidLabels.current.calendar
  val language = fluidLanguage()
  val density = LocalDensity.current
  val policy = LocalFluidMotionPolicy.current
  val seed = remember(visible, zone, initialInstant, minimumInstant, maximumInstant, clock) {
    FluidDateTimeMath.initialMinute(initialInstant ?: clock.instant().plusSeconds(3600), clock.instant(), minimumInstant, maximumInstant)
      ?: clock.instant()
  }
  // Saved at the declaration site, and reset on every new opening below. Before F8.29 this was the only way: the modal
  // host keyed its layers by transient entry identity. Now state saved inside the sheet would come back too.
  val state = rememberSaveable(zone.id, initialInstant, minimumInstant, maximumInstant, saver = DateTimeState.Saver) {
    DateTimeState(seed.atZone(zone).toLocalDateTime().withSecond(0).withNano(0).toString(), quickOptions.isEmpty())
  }
  var wasVisible by rememberSaveable { mutableStateOf(visible) }
  if (visible && !wasVisible) state.reset(seed.atZone(zone).toLocalDateTime().withSecond(0).withNano(0).toString(), quickOptions.isEmpty())
  wasVisible = visible
  val request = DateTimeRequest(quickOptions.toList(), initialInstant, minimumInstant, maximumInstant,
    zone, clock, locale, use24Hour, title, message, labels, calendarWords)
  FluidGlassModalPortal(
    item = request.takeIf { visible }, onDismissRequest = onDismissRequest,
    presentation = FluidGlassModalPresentation.Sheet, paneTitle = title,
  ) { kept ->
    // Portal content runs at the host: preserve feature-local accessibility and motion settings.
    CompositionLocalProvider(
      LocalDensity provides density,
      LocalFluidMotionPolicy provides policy,
      LocalFluidLanguage provides language,
    ) {
      DateTimeBody(kept.options, kept.initial, kept.min, kept.max, kept.zone, kept.clock,
        kept.locale, kept.use24Hour, kept.title, kept.message, kept.words, kept.calendarWords, state, onDismissRequest, onConfirm)
    }
  }
}

private data class DateTimeRequest(
  val options: List<FluidQuickTimeOption>, val initial: Instant?, val min: Instant?, val max: Instant?,
  val zone: ZoneId, val clock: Clock, val locale: Locale, val use24Hour: Boolean,
  val title: String, val message: String?, val words: FluidDateTimeLabels, val calendarWords: FluidCalendarLabels,
)

@Composable
private fun DateTimeBody(
  options: List<FluidQuickTimeOption>, initial: Instant?, min: Instant?, max: Instant?, zone: ZoneId,
  clock: Clock, locale: Locale, use24Hour: Boolean, title: String, message: String?, words: FluidDateTimeLabels,
  calendarWords: FluidCalendarLabels, state: DateTimeState, dismiss: () -> Unit, confirm: (FluidDateTimeSelection) -> Unit,
) {
  var now by remember(clock) { mutableStateOf(clock.instant()) }
  LaunchedEffect(clock) { while (true) { now = clock.instant(); delay(1000) } }
  var localText by state.local
  val local = LocalDateTime.parse(localText)
  var monthText by state.month
  val month = YearMonth.parse(monthText)
  // Il mese del calendario e quello salvato nel foglio sono lo stesso: il foglio lo riporta a ogni apertura.
  val calendar = remember(state) { FluidCalendarState(month) }
  LaunchedEffect(calendar, monthText) { if (calendar.month != month) calendar.showMonth(month) }
  LaunchedEffect(calendar) { snapshotFlow { calendar.month }.collect { monthText = it.toString() } }
  var custom by state.custom
  var quick by state.quick
  var offsetText by state.offset
  var delivered by state.delivered
  var rejected by remember { mutableStateOf(false) }
  // M-151: con data e ora scelte a mano «Conferma» aspetta che calendario e ora siano stati in vista (o toccati).
  val seenMargin = with(LocalDensity.current) { FluidDateTimeSheetDefaults.SeenMargin.toPx() }
  val timeMargin = with(LocalDensity.current) { (fluidWheelBandHeight(fontScale) / 2).toPx() }
  val calendarRequester = remember { BringIntoViewRequester() }
  // Il calendario si porta in vista appena si sceglie «Scegli data e ora» (e all'apertura, senza proposte). Dopo un
  // fotogramma: prima il calendario non e' ancora posato, e la richiesta non sa dove portarlo. Gia' in vista non sposta niente.
  LaunchedEffect(custom) {
    if (!custom) return@LaunchedEffect
    withFrameNanos { }
    calendarRequester.bringIntoView()
  }
  // R39-AC: che ora c'e' al centro delle ruote mentre girano, e dove sta il motivo se quell'ora non si puo' scegliere.
  val wheel = remember { FluidTimeWheelState() }
  val problem = remember { BringIntoViewRequester() }
  val scope = rememberCoroutineScope()
  val offsets = zone.rules.getValidOffsets(local)
  val instant = if (custom) FluidDateTimeMath.resolve(local, zone, offsetText?.let(ZoneOffset::of))
    else quick?.let(Instant::parse)
  val valid = FluidDateTimeMath.valid(instant, now, min, max)
  val seen = !custom || (state.calendarSeen.value && state.timeSeen.value)
  fun update(value: LocalDateTime) { localText = value.toString(); offsetText = null; rejected = false }
  // Si conferma quello che si vede: gli stati si leggono nell'istante del gesto, non dall'ultima composizione.
  // L'istante scelto, se si puo' consegnare; se no null, e il foglio porta in vista il motivo. Un'ora saltata o ripetuta
  // dall'ora legale ha gia' la sua frase.
  fun deliverable(): Instant? {
    val picked = if (custom) FluidDateTimeMath.resolve(LocalDateTime.parse(localText), zone, offsetText?.let(ZoneOffset::of))
      else quick?.let(Instant::parse)
    if (picked != null && FluidDateTimeMath.valid(picked, clock.instant(), min, max)) return picked
    now = clock.instant()
    if (picked != null) rejected = true
    scope.launch { withFrameNanos { }; withFrameNanos { }; problem.bringIntoView() }
    return null
  }
  // Ferma le ruote sull'ora al centro, che diventa quella scelta. Vero se una girava.
  fun holdShown(): Boolean {
    if (!custom || !wheel.turning) return false
    val chosen = LocalDateTime.parse(localText)
    val shown = chosen.with(wheel.stop(chosen.toLocalTime()))
    if (shown != chosen) update(shown)
    return true
  }
  // Il dito che scende su «Conferma» ferma gia' le ruote: fra il tocco e il rilascio un lancio farebbe un'altra voce, e si
  // consegnerebbe un numero che chi ha premuto non aveva visto. Se lascia il tasto senza premere, l'ora resta quella.
  val pressed by rememberUpdatedState { if (!delivered && seen && holdShown()) deliverable() }
  fun confirmShown() {
    if (delivered || !seen) return
    holdShown()
    val picked = deliverable() ?: return
    delivered = true
    confirm(FluidDateTimeSelection(picked, zone))
  }
  FluidSheetScaffold(
    title = title, message = message,
    actions = {
      // A ruota lanciata il valore non e' ancora quello che si vede: il tasto resta acceso, e decide il tocco.
      val ready = valid || custom && wheel.turning
      val reason = if (!seen && ready && !delivered) disabledReasonString(R.string.fluid_date_time_check_before_confirm) else null
      Box(Modifier.pointerInput(Unit) {
        awaitEachGesture {
          awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          pressed()
        }
      }) {
        FluidButton(words.confirm, { confirmShown() }, modifier = Modifier.fluidDisabledReason(seen, reason),
          enabled = ready && seen && !delivered, fillWidth = true, size = FluidButtonSize.Large)
        if (reason != null) {
          val reasons = rememberFluidDisabledReasonState()
          val haptics = rememberFluidHaptics()
          // Il tasto resta disabilitato. Il tocco spiega il motivo senza attivare la conferma.
          Spacer(Modifier.matchParentSize().pointerInput(reason) {
            detectTapGestures {
              reasons.show(reason, Rect(Offset.Zero, size.toSize()))
              haptics.play(FluidHapticEvent.Reject)
            }
          })
          FluidDisabledReasonBubble(reasons)
        }
      }
      FluidButton(words.cancel, dismiss, style = FluidButtonStyle.Plain, fillWidth = true, size = FluidButtonSize.Large)
    },
  ) {
    if (options.isNotEmpty()) FluidListGroup {
      options.forEachIndexed { index, option ->
        if (index > 0) FluidListDivider()
        DateTimeChoiceRow(option.label, !custom && quick == option.instant.toString(), {
          custom = false; quick = option.instant.toString(); rejected = false
        }, subtitle = option.detail ?: fluidDateTimeProposalSubtitle(option.instant, zone, locale, use24Hour),
          enabled = FluidDateTimeMath.valid(option.instant, now, min, max))
      }
      FluidListDivider()
      DateTimeChoiceRow(words.choose, custom, { custom = true })
    }
    if (custom) {
      // La griglia del mese e' il calendario in pagina (F8.8), con la testata e le frecce sue: un giorno solo, il mese che
      // cambia col dito, le sette colonne vere col testo grande. Le descrizioni restano quelle intere, con l'anno.
      FluidCalendarContent(
        selection = FluidDateSelection.Single(local.toLocalDate()),
        onSelectionChange = { picked ->
          state.calendarSeen.value = true
          (picked as? FluidDateSelection.Single)?.date?.let { update(LocalDateTime.of(it, local.toLocalTime())) }
        },
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(calendarRequester).seenWhenShown(state.calendarSeen, seenMargin),
        state = calendar,
        marks = null,
        minDate = null,
        maxDate = null,
        isDateEnabled = { FluidDateTimeMath.dayAvailable(it, zone, now, min, max) },
        today = now.atZone(zone).toLocalDate(),
        locale = locale,
        labels = calendarWords.copy(previousMonth = words.previousMonth, nextMonth = words.nextMonth),
        fullDayDescriptions = true,
      )
      DateTimeShownText(local, wheel, zone, locale, use24Hour)
      // R39 · M-151: ore e minuti (e AM/PM) sono ruote come su iPhone; prima erano due coppie di tasti «-» e «+» che
      // cambiavano di uno (37 tocchi per +37 minuti). La ruota ha il nome, il valore, «aumenta» e «diminuisci» per TalkBack.
      FluidTimeWheelColumns(
        time = local.toLocalTime(),
        onTimeChange = { picked ->
          state.timeSeen.value = true
          update(LocalDateTime.of(local.toLocalDate(), picked))
        },
        modifier = Modifier.seenWhenShown(state.timeSeen, timeMargin),
        use24Hour = use24Hour,
        locale = locale,
        minuteInterval = 1,
        hourDescription = words.hour,
        minuteDescription = words.minute,
        enabled = true,
        state = wheel,
      )
      if (offsets.isEmpty()) Text(words.gap, Modifier.bringIntoViewRequester(problem), color = MaterialTheme.colorScheme.error)
      if (offsets.size > 1) {
        Text(words.overlap)
        FluidListGroup(Modifier.bringIntoViewRequester(problem)) {
          offsets.forEach { offset ->
            DateTimeChoiceRow("UTC$offset", offsetText == offset.id, { offsetText = offset.id })
          }
        }
      }
    }
    if (rejected || (instant != null && !valid)) {
      Text(words.invalid, Modifier.bringIntoViewRequester(problem), color = MaterialTheme.colorScheme.error)
    }
  }
}

/**
 * L'ora scelta, in cifre, sopra le ruote. R39-AC: mentre una ruota gira e' quella al centro, la stessa che «Conferma»
 * consegna; prima restava ferma sull'ora vecchia per tutto il lancio. Si ricompone questa riga sola, quando la voce cambia.
 */
@Composable
private fun DateTimeShownText(local: LocalDateTime, wheel: FluidTimeWheelState, zone: ZoneId, locale: Locale, use24Hour: Boolean) {
  val shown by remember(local, wheel) { derivedStateOf { local.with(wheel.showing(local.toLocalTime())) } }
  val pattern = DateFormat.getBestDateTimePattern(locale, if (use24Hour) "Hm" else "hm")
  Text(shown.format(DateTimeFormatter.ofPattern(pattern, locale)) + " / " + zone.id, style = MaterialTheme.typography.titleMedium)
}

/** Preserve the engine row family while removing its decorative choice fade at motion scale zero. */
@Composable
private fun DateTimeChoiceRow(title: String, selected: Boolean, onSelect: () -> Unit,
  subtitle: String = "", enabled: Boolean = true) {
  if (!LocalFluidMotionPolicy.current.reducedMotion) {
    FluidChoiceRow(title, selected, onSelect, subtitle = subtitle, enabled = enabled)
  } else {
    val haptics = rememberFluidHaptics()
    FluidListRow(title, subtitle, selected = selected, disclosure = false,
      modifier = Modifier.heightIn(min = 48.dp).fluidRowPressable(
        onClick = { if (!selected) haptics.play(FluidHapticEvent.Tick); onSelect() },
        enabled = enabled, haptic = null,
      ).semantics { this.selected = selected; role = Role.RadioButton; if (!enabled) disabled() },
      badge = { if (selected) FluidIcon(FluidIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) })
  }
}

/** Strings in the saver survive process recreation; java.time instances need no Android parceling. */
private class DateTimeState(localText: String, customOnly: Boolean) {
  val local = mutableStateOf(localText)
  val month = mutableStateOf(YearMonth.from(LocalDateTime.parse(localText)).toString())
  val custom = mutableStateOf(customOnly)
  val quick = mutableStateOf<String?>(null)
  val offset = mutableStateOf<String?>(null)
  val delivered = mutableStateOf(false)
  /** M-151: il calendario e l'ora sono stati in vista (o toccati) in questa apertura; si azzera a ogni apertura. */
  val calendarSeen = mutableStateOf(false)
  val timeSeen = mutableStateOf(false)
  fun reset(text: String, customOnly: Boolean) {
    local.value = text; month.value = YearMonth.from(LocalDateTime.parse(text)).toString()
    custom.value = customOnly; quick.value = null; offset.value = null; delivered.value = false
    calendarSeen.value = false; timeSeen.value = false
  }
  companion object {
    val Saver = Saver<DateTimeState, Any>(
      save = {
        arrayListOf(it.local.value, it.month.value, it.custom.value.toString(), it.quick.value.orEmpty(), it.offset.value.orEmpty(),
          it.delivered.value.toString(), it.calendarSeen.value.toString(), it.timeSeen.value.toString())
      },
      // Restituire null lascia a rememberSaveable la creazione di uno stato valido per il foglio.
      restore = { restoreDate(it) },
    )

    private fun restoreDate(raw: Any): DateTimeState? {
      val values = raw as? List<*> ?: return null
      if (values.size != 6 && values.size != 8) return null
      val saved = values.map { it as? String ?: return null }
      val custom = saved[2].toBooleanStrictOrNull() ?: return null
      return try {
        DateTimeState(saved[0], custom).apply {
          month.value = YearMonth.parse(saved[1]).toString()
          quick.value = saved[3].ifEmpty { null }?.also { Instant.parse(it) }
          offset.value = saved[4].ifEmpty { null }?.also { ZoneOffset.of(it) }
          delivered.value = saved[5].toBooleanStrictOrNull() ?: return null
          // R38 salvava solo sei campi. I due blocchi partono da «non ancora visti».
          if (saved.size == 8) {
            calendarSeen.value = saved[6].toBooleanStrictOrNull() ?: return null
            timeSeen.value = saved[7].toBooleanStrictOrNull() ?: return null
          }
        }
      } catch (_: DateTimeException) {
        null
      }
    }
  }
}

/** Le misure del foglio data e ora (R39 · M-151). */
internal object FluidDateTimeSheetDefaults {
  /**
   * Quanto del mezzo di un blocco deve stare in vista perche' il blocco conti come visto: 32 dp sopra e sotto il centro.
   * Nel calendario sono le righe di mezzo. Per la ruota il margine e' mezza fascia ([fluidWheelBandHeight]), cioe' il valore
   * scelto tutto in vista: coi 32 dp di prima, sul telefono in orizzontale (138 dp di ruota su 216) il valore si leggeva e
   * «Conferma» restava spento (R39-AC).
   */
  val SeenMargin: Dp = 32.dp
}

/**
 * Un blocco che va da [top] a [bottom] (pixel della radice, anche fuori dalla parte visibile) e' stato in vista quando la
 * parte che se ne vede, da [visibleTop] a [visibleBottom], copre il suo mezzo con [margin] da ogni lato (un blocco piu'
 * basso di due margini deve vedersi tutto). Per l'ora vuol dire la fascia della ruota, cioe' il valore scelto; non basta
 * una punta che sbuca sotto il calendario.
 */
internal fun fluidDateTimeBlockSeen(top: Float, bottom: Float, visibleTop: Float, visibleBottom: Float, margin: Float): Boolean {
  if (bottom <= top || visibleBottom <= visibleTop) return false
  val middle = (top + bottom) / 2f
  val reach = min(margin, (bottom - top) / 2f)
  return visibleTop <= middle - reach && visibleBottom >= middle + reach
}

/**
 * Segna [seen] quando il blocco e' stato in vista nel foglio che scorre ([fluidDateTimeBlockSeen], sul rettangolo
 * ritagliato dai suoi genitori) o quando lo si tocca: un dito sul blocco lo ha visto, anche se i tasti ne coprono un pezzo.
 * Visto una volta, resta visto per questa apertura: il modificatore non fa piu' niente, ma **resta al suo posto** (R39-AC).
 * Prima si toglieva nel mezzo del primo tocco: Compose annullava il gesto ai figli, e quel dito muoveva il foglio invece
 * della ruota.
 */
private fun Modifier.seenWhenShown(seen: MutableState<Boolean>, margin: Float): Modifier =
  this
    .onGloballyPositioned { coordinates ->
      if (!seen.value && coordinates.isAttached) {
        val top = coordinates.positionInRoot().y
        val shown = coordinates.boundsInRoot()
        if (fluidDateTimeBlockSeen(top, top + coordinates.size.height, shown.top, shown.bottom, margin)) seen.value = true
      }
    }
    .pointerInput(seen) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        seen.value = true
      }
    }

/**
 * Il sottotitolo di serie di una proposta senza `detail`: data media e ora **senza secondi**, nel formato dell'ora della
 * riga del calendario (24 o 12 ore). Prima era `FormatStyle.MEDIUM` anche per l'ora, che i secondi li scrive («08:00:00»).
 */
internal fun fluidDateTimeProposalSubtitle(instant: Instant, zone: ZoneId, locale: Locale, use24Hour: Boolean): String {
  val dateTime = instant.atZone(zone)
  return runCatching {
    val pattern = DateFormat.getBestDateTimePattern(locale, if (use24Hour) "yMMMdHm" else "yMMMdhm")
    dateTime.format(DateTimeFormatter.ofPattern(pattern, locale))
  }.getOrElse {
    dateTime.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale))
  }
}
