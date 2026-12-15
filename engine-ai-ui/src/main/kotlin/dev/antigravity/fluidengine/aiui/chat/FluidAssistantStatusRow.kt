package dev.antigravity.fluidengine.aiui.chat

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.FluidArrivingText
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.FluidRevealingText
import dev.antigravity.fluidengine.ui.fluid.FluidSymbol
import dev.antigravity.fluidengine.ui.fluid.FluidSymbolEffect
import dev.antigravity.fluidengine.ui.fluid.FluidTextArrival
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.AccountBalance
import dev.antigravity.fluidengine.ui.fluid.icons.Apps
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Backpack
import dev.antigravity.fluidengine.ui.fluid.icons.Bedtime
import dev.antigravity.fluidengine.ui.fluid.icons.Bolt
import dev.antigravity.fluidengine.ui.fluid.icons.Calculate
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Code
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.DocumentScanner
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.Draft
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandMore
import dev.antigravity.fluidengine.ui.fluid.icons.Favorite
import dev.antigravity.fluidengine.ui.fluid.icons.FlashlightOn
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.FormatListBulleted
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Image
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Insights
import dev.antigravity.fluidengine.ui.fluid.icons.Key
import dev.antigravity.fluidengine.ui.fluid.icons.Language
import dev.antigravity.fluidengine.ui.fluid.icons.Leaderboard
import dev.antigravity.fluidengine.ui.fluid.icons.Map
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.Mic
import dev.antigravity.fluidengine.ui.fluid.icons.MusicNote
import dev.antigravity.fluidengine.ui.fluid.icons.MyLocation
import dev.antigravity.fluidengine.ui.fluid.icons.Notifications
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.icons.PhoneAndroid
import dev.antigravity.fluidengine.ui.fluid.icons.PhotoLibrary
import dev.antigravity.fluidengine.ui.fluid.icons.Psychology
import dev.antigravity.fluidengine.ui.fluid.icons.Public
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Screenshot
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.SwapHoriz
import dev.antigravity.fluidengine.ui.fluid.icons.SystemUpdateAlt
import dev.antigravity.fluidengine.ui.fluid.icons.Tune
import dev.antigravity.fluidengine.ui.fluid.icons.VolumeUp
import dev.antigravity.fluidengine.ui.fluid.icons.WbSunny
import dev.antigravity.fluidengine.ui.fluid.icons.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// R4 · Le righe di stato di PampAI nelle app che le chiedono, con le scelte di Alessio del 27/11/2026: frasi fisse
// (una sola per ragionamento), il riassunto del ragionamento al loro posto ma troncato su una riga, e al tocco il
// ragionamento intero, sul modello di ChatGPT web: a lavoro finito «Ci ho lavorato 22 min 10 s ⌄» (Aria in prima
// persona, scelta del 28/11), poi la sequenza dei riassunti (paragrafi), dei passi brevi (righe secondarie) e degli
// strumenti (righe con l'icona).

/**
 * La riga chiusa di cosa fa PampAI, per un passo [step] (`AiAssistProgress.steps.last()` di `engine-ai-bridge`): l'icona
 * dell'app dello strumento (Fluid Weather accanto a «Leggo il meteo») o il glifo dell'ambito, e **una riga sola**,
 * troncata coi puntini: la frase fissa, o l'inizio del riassunto del ragionamento quando c'e' (il titolo, se il modello
 * ne mette uno). Il riassunto dello stesso passo si aggiorna sul posto. Tra frasi distinte
 * si incrociano al massimo due testi. Se arriva un altro passo prima della fine della dissolvenza,
 * rimane solo la frase corrente fino a una pausa. Con movimento ridotto il cambio è immediato. Mentre PampAI pensa il glifo pulsa (la Pulse di SF Symbols: solo opacita').
 *
 * - **L'icona**: quella dell'app, letta dal `PackageManager` fuori dal filo principale e tenuta; il modulo dichiara i
 *   `<queries>` delle app Pampa. Finche' non c'e', o se l'app non si vede, il glifo di [AiStatusStep.icon].
 * - **TalkBack** legge la frase fissa ([AiStatusStep.line]): il riassunto che cresce non fa parlare una regione viva.
 *
 * Il ragionamento intero, che si apre al tocco, e' [FluidAssistantReasoning].
 */
@Composable
fun FluidAssistantStatusRow(
  step: AiStatusStep,
  modifier: Modifier = Modifier,
  style: TextStyle = MaterialTheme.typography.bodyMedium,
  color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  iconTint: Color = MaterialTheme.colorScheme.primary,
  iconSize: Dp = 20.dp,
) {
  Row(
    modifier.heightIn(min = iconSize + 4.dp).semantics { contentDescription = step.line },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    StatusContent(step, style, color, iconTint, iconSize, fill = true)
  }
}

/**
 * L'icona e la riga troncata: il corpo di [FluidAssistantStatusRow] e dell'intestazione di [FluidAssistantReasoning].
 * Con [fill] la riga prende tutto il posto; senza (l'intestazione, R5 C3) abbraccia il testo, cosi' la freccia che viene
 * dopo sta accanto alla frase, come a lavoro finito: non corre da destra quando Aria finisce.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.StatusContent(step: AiStatusStep, style: TextStyle, color: Color, iconTint: Color, iconSize: Dp, fill: Boolean) {
  StatusIcon(step.app, step.icon ?: if (step.thinking) AiStatusPhrases.IconThinking else AiStatusPhrases.IconTool, step.thinking, iconTint, iconSize)
  Spacer(Modifier.width(8.dp))
  val shown = rowText(step)
  val line = Modifier.weight(1f, fill = fill).clearAndSetSemantics { this[FluidAssistantStatusShown] = shown }
  val policy = LocalFluidMotionPolicy.current
  if (policy.reducedMotion) {
    Text(shown, modifier = line, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    return
  }
  val history = remember { StatusHistory() }
  // title e text crescono per prefissi. È la frase fissa a identificare il passo.
  val fade = remember(step.line, step.kind, step.app, step.icon) {
    when {
      history.fade?.done == false -> StatusFade(null)
      history.text == null || history.text == shown -> null
      else -> StatusFade(history.text)
    }
  }
  SideEffect {
    history.text = shown
    history.fade = fade
  }
  LaunchedEffect(fade) {
    if (fade == null) return@LaunchedEffect
    if (fade.from == null) {
      // Un altro passo ha interrotto il cambio. Durante la raffica il testo resta pieno,
      // senza un livello in uscita e senza richiedere fotogrammi per un'animazione invisibile.
      delay((StatusChangeMillis * policy.durationScale).toLong())
    } else {
      fade.progress.animateTo(1f, FluidMotion.crossFade((StatusChangeMillis * policy.specScale).toInt()))
    }
    fade.done = true
  }
  Box(line) {
    val transition = fade?.takeUnless { it.done || it.from == null }
    if (transition != null) {
      Text(transition.from!!, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.graphicsLayer { alpha = 1f - transition.progress.value })
    }
    Text(shown, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
      modifier = if (transition == null) Modifier else Modifier.graphicsLayer { alpha = transition.progress.value })
  }
}

private const val StatusChangeMillis = 200

private class StatusHistory {
  var text: String? = null
  var fade: StatusFade? = null
}

private class StatusFade(val from: String?) {
  val progress = Animatable(0f)
  var done by mutableStateOf(false)
}

/** Cosa dice la riga chiusa: il titolo del riassunto, o il suo inizio, o la frase fissa. */
internal fun rowText(step: AiStatusStep): String =
  step.title ?: step.text?.let { AiStatusPhrases.thoughtPreview(it) } ?: step.line

/**
 * Una riga che arriva: quando [text] cambia, la nuova entra sfocata e si mette a fuoco (`FluidRevealingText`), troncata
 * coi puntini oltre [maxLines]. Con [animate] falso compare ferma (un passo gia' visto quando si apre la sequenza).
 */
@Composable
private fun ArrivingLine(text: String, style: TextStyle, color: Color, maxLines: Int, animate: Boolean, modifier: Modifier = Modifier) {
  key(text) {
    FluidRevealingText(
      text = AnnotatedString(text),
      style = style,
      color = color,
      maxLines = maxLines,
      overflow = TextOverflow.Ellipsis,
      animateFirst = animate,
      reveal = animate,
      arrival = FluidTextArrival.Lines,
      modifier = modifier,
    )
  }
}

/**
 * Le parole del ragionamento. [worked] ha la durata in `%1$s` («Ci ho lavorato 8 s»: Aria che parla in prima persona,
 * scelta del 28/11); [seconds], [minutes] e [hours] il numero in `%1$d`.
 *
 * **F8.53 · Di serie seguono la lingua del telefono**: italiano su un telefono (o un'app) in italiano, inglese in tutti
 * gli altri casi ([of]). `FluidAssistantReasoningStrings()` resta l'italiano, [english] l'inglese.
 */
@Immutable
data class FluidAssistantReasoningStrings(
  val worked: String = "Ci ho lavorato %1\$s",
  val show: String = "Mostra il ragionamento",
  val hide: String = "Nascondi il ragionamento",
  val expanded: String = "Aperto",
  val collapsed: String = "Chiuso",
  val lessThanSecond: String = "meno di un secondo",
  val seconds: String = "%1\$d s",
  val minutes: String = "%1\$d min",
  val hours: String = "%1\$d h",
) {
  /** «Ci ho lavorato 22 min 10 s»: ore e minuti, minuti e secondi, o secondi (arrotondati per eccesso). */
  fun workedFor(millis: Long): String = worked.replace("%1\$s", duration(millis))

  /** La durata: «meno di un secondo», «8 s», «1 min 5 s», «22 min», «1 h 3 min». */
  fun duration(millis: Long): String {
    if (millis < 1_000L) return lessThanSecond
    val total = (millis + 999L) / 1_000L
    val h = total / 3_600L
    val m = (total % 3_600L) / 60L
    val s = total % 60L
    fun n(pattern: String, v: Long) = pattern.replace("%1\$d", v.toString())
    return when {
      h > 0 -> listOfNotNull(n(hours, h), m.takeIf { it > 0 }?.let { n(minutes, it) }).joinToString(" ")
      m > 0 -> listOfNotNull(n(minutes, m), s.takeIf { it > 0 }?.let { n(seconds, it) }).joinToString(" ")
      else -> n(seconds, s)
    }
  }

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidAssistantReasoningStrings() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidAssistantReasoningStrings()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidAssistantReasoningStrings = ByLanguage.of(language)

    fun english(): FluidAssistantReasoningStrings = FluidAssistantReasoningStrings(
      worked = "Worked for %1\$s",
      show = "Show the reasoning",
      hide = "Hide the reasoning",
      expanded = "Expanded",
      collapsed = "Collapsed",
      lessThanSecond = "less than a second",
      seconds = "%1\$ds",
      minutes = "%1\$dm",
      hours = "%1\$dh",
    )
  }
}

/**
 * Il ragionamento di PampAI in un'app che le ha chiesto (R4, sul modello di ChatGPT web): un'intestazione che si apre e
 * si chiude al tocco, e sotto la **sequenza** di [steps] (`AiAssistProgress.steps` di `engine-ai-bridge`), in ordine:
 * - i **riassunti** del ragionamento come paragrafi in testo pieno, col titolo (se c'e') come passo breve sopra;
 * - i **passi brevi** come righe in testo secondario (un ragionamento senza riassunto: la sua frase fissa);
 * - gli **strumenti** come righe con l'icona a sinistra (quella dell'app, o il glifo), troncate coi puntini.
 *
 * **L'intestazione**: mentre PampAI lavora ([working]) e' la riga chiusa del passo in corso ([FluidAssistantStatusRow]),
 * e aperta mostra la sequenza che cresce; a lavoro finito e' «Ci ho lavorato 8 s» ([workMillis], la durata), e la
 * sequenza si richiude da sola (come ChatGPT), riapribile al tocco. Una freccia dice se e' aperta: sta subito dopo il testo
 * in tutti e due gli stati (R5 C3), come ChatGPT web. Il bersaglio e' alto 40 dp; [headerModifier] va sull'intestazione
 * (chi chiama ci mette la regione viva e il tag delle prove).
 *
 * **Il movimento**: aprire e chiudere e' il dito che lo chiede, e resta nitido (si apre in altezza, con le molle
 * dell'engine); i passi che arrivano mentre e' aperta li porta l'app, ed entrano sfocati; l'altezza segue la sequenza
 * senza salti ([animateContentSize]), quindi la risposta sotto scende insieme e non si sovrappone mai. «Riduci
 * movimento»: tutto compare e scompare fermo. Niente vetro per riga: testo, icone di `FluidIcons` o delle app.
 *
 * Con [steps] vuota non disegna niente.
 */
@Composable
fun FluidAssistantReasoning(
  steps: List<AiStatusStep>,
  working: Boolean,
  modifier: Modifier = Modifier,
  workMillis: Long? = null,
  headerModifier: Modifier = Modifier,
  initiallyExpanded: Boolean = false,
  strings: FluidAssistantReasoningStrings = FluidAssistantReasoningStrings.of(fluidLanguage()),
  style: TextStyle = MaterialTheme.typography.bodyMedium,
) {
  if (steps.isEmpty()) return
  var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
  // I passi che c'erano quando si e' aperta: compaiono fermi; quelli dopo arrivano sfocati.
  var seen by rememberSaveable { mutableIntStateOf(if (initiallyExpanded) 0 else steps.size) }
  // A lavoro finito si richiude da solo, come ChatGPT: sopra la risposta resta «Ci ho lavorato …», che si riapre.
  var wasWorking by rememberSaveable { mutableStateOf(working) }
  LaunchedEffect(working) {
    if (wasWorking && !working) expanded = false
    wasWorking = working
  }
  val reduced = LocalFluidMotionPolicy.current.reducedMotion
  val secondary = MaterialTheme.colorScheme.onSurfaceVariant
  val primary = MaterialTheme.colorScheme.onSurface
  val iconTint = MaterialTheme.colorScheme.primary
  val current = steps.last()
  val label = if (working) current.line else workMillis?.let { strings.workedFor(it) } ?: strings.show
  val toggle = {
    if (!expanded) seen = steps.size
    expanded = !expanded
  }
  val action = if (expanded) strings.hide else strings.show
  Column(modifier.fillMaxWidth()) {
    Row(
      headerModifier
        .fillMaxWidth()
        .heightIn(min = 40.dp)
        // R39 · P-95: niente onda Material (il rettangolo grigio di `clickable`). La pressione Fluid: la riga cede appena
        // sotto il dito e un colpo leggero; dentro una chat che scorre il dito resta alla pagina. L'etichetta del tocco
        // («Mostra», «Nascondi») la dice la semantica, come in `FluidQuestion`.
        .semantics { onClick(label = action) { toggle(); true } }
        .fluidPressable(onClick = toggle, role = Role.Button, pressedScale = ReasoningPressScale, grip = FluidPressGrip.YieldsToScroll)
        .semantics(mergeDescendants = true) {
          contentDescription = label
          stateDescription = if (expanded) strings.expanded else strings.collapsed
        },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (working) {
        StatusContent(current, style, secondary, iconTint, 20.dp, fill = false)
      } else {
        ArrivingLine(label, style, secondary, maxLines = 1, animate = false, modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics { this[FluidAssistantStatusShown] = label })
      }
      Spacer(Modifier.width(4.dp))
      ReasoningChevron(expanded, reduced, secondary)
    }
    AnimatedVisibility(
      visible = expanded,
      // Il contenitore non rimbalza: la molla della chrome (smorzamento 1), coi tempi della standard.
      enter = if (reduced) EnterTransition.None else fadeIn(FluidMotion.fadeIn(180)) + expandVertically(spring(FluidMotion.DampingChrome, FluidMotion.ResponseStandard)),
      exit = if (reduced) ExitTransition.None else fadeOut(FluidMotion.fadeOut(140)) + shrinkVertically(spring(FluidMotion.DampingChrome, FluidMotion.ResponseStandard)),
    ) {
      Column(
        Modifier
          .fillMaxWidth()
          .animateContentSize(if (reduced) snap() else spring(FluidMotion.DampingChrome, FluidMotion.ResponseStandard))
          .padding(top = 2.dp, bottom = 10.dp)
          .semantics { this[FluidAssistantReasoningOpen] = true },
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        steps.forEachIndexed { i, step ->
          key(i) { StepItem(step, animate = working && i >= seen && !reduced, style, primary, secondary, iconTint, working) }
        }
      }
    }
  }
}

/**
 * R39 · P-95 · La freccia dell'intestazione: una sola, che gira di mezzo giro con la molla della chrome mentre la sequenza
 * si apre (prima saltava fra due icone). Con «Riduci movimento» si gira ferma. Ha la sua funzione perche' ogni fotogramma
 * della rotazione ricomponga solo lei, non la sequenza.
 */
@Composable
private fun ReasoningChevron(expanded: Boolean, reduced: Boolean, tint: Color) {
  val turn by animateFloatAsState(
    targetValue = if (expanded) ReasoningChevronOpenDegrees else 0f,
    animationSpec = if (reduced) snap() else spring(FluidMotion.DampingChrome, FluidMotion.ResponseStandard),
    label = "reasoning chevron",
  )
  // Letta qui, non solo nel disegno: anche la semantica delle prove segue la rotazione. Ricompone questa funzione e basta.
  val angle = turn
  FluidIcon(
    FluidIcons.ExpandMore, contentDescription = null, tint = tint, size = 18.dp,
    modifier = Modifier.graphicsLayer { rotationZ = angle }.semantics { this[FluidAssistantReasoningChevron] = angle },
  )
}

/** Quanto cede l'intestazione sotto il dito: meno di una superficie (0,974), perche' e' una riga di testo larga. */
private const val ReasoningPressScale = 0.985f

/** Di quanto gira la freccia a sequenza aperta: mezzo giro, la punta in su. */
private const val ReasoningChevronOpenDegrees = 180f

/** Un passo della sequenza aperta. */
@Composable
private fun StepItem(step: AiStatusStep, animate: Boolean, style: TextStyle, primary: Color, secondary: Color, iconTint: Color, working: Boolean) {
  when {
    !step.thinking || !step.hasThought -> Row(verticalAlignment = Alignment.CenterVertically) {
      val label = if (working) step.line else AiStatusPhrases.finished(step.line, fluidLanguage().tag)
      val key = step.icon ?: if (step.thinking) AiStatusPhrases.IconThinking else AiStatusPhrases.IconTool
      StatusIcon(step.app, key, thinking = false, tint = secondary, size = 16.dp)
      Spacer(Modifier.width(8.dp))
      ArrivingLine(label, style, secondary, maxLines = 1, animate = animate, modifier = Modifier.weight(1f))
    }
    else -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      step.title?.let { ArrivingLine(it, style, secondary, maxLines = 2, animate = animate) }
      step.text?.let {
        FluidArrivingText(
          text = it,
          style = style.copy(fontWeight = FontWeight.Medium),
          color = primary,
          animateFirst = animate,
        )
      }
    }
  }
}

/** La frase che la riga mostra in questo momento (la frase fissa o l'inizio del riassunto): per le prove, TalkBack non la legge. */
val FluidAssistantStatusShown = SemanticsPropertyKey<String>("FluidAssistantStatusShown")

/** Il pacchetto dell'app di cui la riga mostra l'icona, quando l'icona c'e' (non il glifo): per le prove, TalkBack non la legge. */
val FluidAssistantStatusAppIcon = SemanticsPropertyKey<String>("FluidAssistantStatusAppIcon")

/** Vero sulla sequenza aperta di [FluidAssistantReasoning]: per le prove. */
val FluidAssistantReasoningOpen = SemanticsPropertyKey<Boolean>("FluidAssistantReasoningOpen")

/**
 * R39 · P-95 · Di quanti gradi e' girata adesso la freccia di [FluidAssistantReasoning] (0 chiusa, 180 aperta, in mezzo
 * mentre gira): per le prove, TalkBack non la legge.
 */
val FluidAssistantReasoningChevron = SemanticsPropertyKey<Float>("FluidAssistantReasoningChevron")

/**
 * L'icona di un passo: quella dell'app, se c'e' e si vede, altrimenti il glifo di [icon] (che pulsa mentre pensa).
 *
 * R5 C3 (W3 Opus 1): il valore e' legato all'app e alla taglia ([remember] con le chiavi). Con `produceState` il
 * contenitore restava quello del primo passo: tornando a pensare (app nulla) o passando a un'altra app l'icona di prima
 * restava, perche' il lavoro caricava solo se il valore era vuoto. Ora un passo nuovo parte dalla cache della sua app (o
 * dal glifo) gia' nel primo fotogramma, e il caricamento riparte solo quando cambia l'app.
 */
@Composable
private fun StatusIcon(app: String?, icon: String, thinking: Boolean, tint: Color, size: Dp) {
  val context = LocalContext.current
  val px = with(LocalDensity.current) { size.roundToPx() }
  val loaded = remember(app, px) { mutableStateOf(app?.let { AppIcons.cached(it, px) }) }
  LaunchedEffect(loaded) {
    if (app != null && loaded.value == null) loaded.value = withContext(Dispatchers.IO) { AppIcons.load(context, app, px) }
  }
  val image = loaded.value?.image
  if (image != null) {
    Image(image, contentDescription = null, modifier = Modifier.size(size).semantics { this[FluidAssistantStatusAppIcon] = app.orEmpty() })
  } else {
    FluidSymbol(
      glyph(icon),
      contentDescription = null,
      tint = tint,
      size = size,
      effect = FluidSymbolEffect.Pulse,
      active = thinking,
    )
  }
}

/** Il glifo di una chiave d'icona di [AiStatusPhrases]; una chiave sconosciuta (di un PampAI piu' nuovo) e' quello generico. */
internal fun glyph(key: String): ImageVector = when (key) {
  AiStatusPhrases.IconThinking -> FluidIcons.AutoAwesome
  "page", "docs" -> FluidIcons.Description
  "summary" -> FluidIcons.FormatListBulleted
  "rewrite", "write" -> FluidIcons.Edit
  "search" -> FluidIcons.Search
  "chat" -> FluidIcons.Forum
  "usage" -> FluidIcons.Insights
  "help" -> FluidIcons.Info
  "translate" -> FluidIcons.Language
  "screen" -> FluidIcons.Screenshot
  "flashlight" -> FluidIcons.FlashlightOn
  "battery" -> FluidIcons.Bolt
  "device", "call" -> FluidIcons.PhoneAndroid
  "volume" -> FluidIcons.VolumeUp
  "dnd" -> FluidIcons.Bedtime
  "memory" -> FluidIcons.Psychology
  "weather" -> FluidIcons.WbSunny
  "grades", "school" -> FluidIcons.School
  "homework" -> FluidIcons.Backpack
  "alarm", "timer", "time", "transit" -> FluidIcons.Schedule
  "calendar" -> FluidIcons.CalendarMonth
  "tasks", "reminders", "shopping" -> FluidIcons.Checklist
  "mail" -> FluidIcons.Inbox
  "person" -> FluidIcons.Person
  "notes" -> FluidIcons.Draft
  "image" -> FluidIcons.Image
  "photos" -> FluidIcons.PhotoLibrary
  "music" -> FluidIcons.MusicNote
  "route", "map" -> FluidIcons.Map
  "location" -> FluidIcons.MyLocation
  "health" -> FluidIcons.Favorite
  "scan" -> FluidIcons.DocumentScanner
  "mic" -> FluidIcons.Mic
  "convert" -> FluidIcons.SwapHoriz
  "money" -> FluidIcons.AccountBalance
  "calculate" -> FluidIcons.Calculate
  "download" -> FluidIcons.Download
  "folder" -> FluidIcons.Folder
  "code" -> FluidIcons.Code
  "web" -> FluidIcons.Public
  "book", "food" -> FluidIcons.MenuBook
  "news" -> FluidIcons.Campaign
  "sport" -> FluidIcons.Leaderboard
  "notifications" -> FluidIcons.Notifications
  "widget" -> FluidIcons.Widgets
  "update" -> FluidIcons.SystemUpdateAlt
  "account" -> FluidIcons.Key
  "settings" -> FluidIcons.Settings
  "share" -> FluidIcons.Share
  "apps" -> FluidIcons.Apps
  "history" -> FluidIcons.History
  else -> FluidIcons.Tune
}

/**
 * Le icone delle app, lette una volta e tenute (24, al lato in pixel): una riga che cambia strumento ogni secondo non
 * rilegge il `PackageManager`. Anche «non c'e'» si ricorda, per non riprovare a ogni riga.
 */
private object AppIcons {
  class Loaded(val image: ImageBitmap?)

  private val cache = LruCache<String, Loaded>(24)

  fun cached(packageName: String, px: Int): Loaded? = cache.get("$packageName@$px")

  /** Fuori dal filo principale. */
  fun load(context: Context, packageName: String, px: Int): Loaded {
    val image = try {
      context.packageManager.getApplicationIcon(packageName).toBitmap(px, px).asImageBitmap()
    } catch (e: PackageManager.NameNotFoundException) {
      null
    } catch (e: SecurityException) {
      null
    } catch (e: RuntimeException) {
      null
    }
    return Loaded(image).also { cache.put("$packageName@$px", it) }
  }
}
