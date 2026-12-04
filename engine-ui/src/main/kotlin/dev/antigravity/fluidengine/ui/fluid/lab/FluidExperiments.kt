package dev.antigravity.fluidengine.ui.fluid.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentApplies
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabState
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSwitchControl
import dev.antigravity.fluidengine.ui.fluid.fluidDimmedRow
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.ui.fluid.fluidSwitchHaptic
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow

// F8.92 · Le funzioni sperimentali «native» (FY-01 di Fluidify): la sezione «Funzioni sperimentali» da mettere nelle
// impostazioni dell'app come le altre sezioni dell'engine (`fluidAppearanceSection`, `fluidLicensesSection`), e la riga
// che la pagina «Laboratorio» usa anche lei. Righe di impostazioni senza vetro, come le pagine delle notifiche e del
// Laboratorio: un posto dove si legge e si sceglie. Gli interruttori li muove il dito e restano nitidi; niente si muove da
// solo, quindi niente da fermare con «Riduci movimento» oltre all'interruttore, che lo rispetta già.
//
// Ogni riga: il nome, l'etichetta «Sperimentale», il riassunto, l'avviso, lo stato quando non vale (spenta da remoto, non
// disponibile su questo telefono, «Al prossimo avvio») e l'interruttore. Per TalkBack è **un** interruttore, col nome e
// tutto il resto come descrizione (la regola di `FluidToggleRow`). Una riga che non si può accendere non sfuma per intero
// come una riga disattivata: sfuma l'interruttore, e il testo che dice perché resta leggibile al contrasto pieno.

/**
 * F8.92 · Una funzione sperimentale come riga di impostazioni: il nome nella lingua dell'app, l'etichetta «Sperimentale»
 * ([showBadge]), il riassunto, l'avviso, lo stato e l'interruttore. [onCheckedChange] riceve la scelta: chi la usa da
 * sola decide lui se chiedere conferma ([fluidExperimentNeedsConfirmation]); la sezione e la pagina lo fanno già.
 *
 * L'interruttore mostra la scelta per le funzioni disponibili (anche quelle «al prossimo avvio», con la riga che lo dice)
 * e spento, fermo, per quelle che non valgono: la scelta salvata non cambia e torna quando la funzione torna disponibile.
 */
@Composable
fun FluidExperimentRow(
  experiment: FluidExperiment,
  state: FluidLabState,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  showBadge: Boolean = true,
  labels: FluidLabLabels = FluidLabLabels.of(fluidLanguage()),
  language: FluidLanguage = fluidLanguage(),
) {
  val status = state.status(experiment.key)
  val available = status == FluidExperimentStatus.Available
  val checked = available && state.isChosen(experiment.key)
  val title = experiment.title(language)
  val subtitle = fluidExperimentSubtitle(experiment, state, labels, language)
  val spoken = listOfNotNull(title, labels.experimentalBadge.takeIf { showBadge }, subtitle.takeIf { it.isNotBlank() })
    .joinToString(", ")
  val haptics = rememberFluidHaptics()
  val tag: (@Composable () -> Unit)? = if (showBadge) {
    { FluidExperimentalTag(labels.experimentalBadge) }
  } else {
    null
  }
  FluidListRow(
    title = title,
    subtitle = subtitle,
    modifier = modifier
      // Come `FluidToggleRow`: lo stesso layer (sempre a piena opacità qui: a sfumare è solo l'interruttore).
      .fluidDimmedRow(true)
      .fluidRowPressable(
        onClick = {
          val next = !checked
          haptics.play(fluidSwitchHaptic(next))
          onCheckedChange(next)
        },
        enabled = available,
        haptic = null,
      )
      .clearAndSetSemantics {
        text = AnnotatedString(title)
        if (spoken != title) contentDescription = spoken
        role = Role.Switch
        toggleableState = ToggleableState(checked)
        if (!available) disabled()
      },
    labels = tag,
    badge = {
      FluidSwitchControl(
        checked = checked,
        onCheckedChange = if (available) onCheckedChange else null,
        enabled = available,
        ownsSemantics = false,
      )
    },
  )
}

/**
 * F8.92 · L'etichetta «Sperimentale»: una capsula piccola col nome, accanto al titolo (o sotto, se il titolo è lungo:
 * lo decide `FluidListRow`). Cresce col testo di sistema. Muta per TalkBack: la parola la dice la riga.
 */
@Composable
internal fun FluidExperimentalTag(text: String, modifier: Modifier = Modifier) {
  Box(
    modifier
      .testTag(FluidLabTags.Badge)
      .clearAndSetSemantics { }
      .background(MaterialTheme.colorScheme.secondaryContainer, FluidCapsuleShape)
      .padding(horizontal = 8.dp, vertical = 2.dp),
  ) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
  }
}

/**
 * F8.92 · Le funzioni sperimentali di [lab] in un gruppo di righe, con la conferma prima di accendere quelle che la
 * chiedono. Le funzioni nascoste dal manifest non ci sono; senza funzioni visibili il gruppo non disegna niente. Per una
 * pagina che non è una lista pigra; in una `FluidScreen` c'è [fluidExperimentsSection].
 */
@Composable
fun FluidExperimentsGroup(
  lab: FluidLab,
  modifier: Modifier = Modifier,
  showBadge: Boolean = true,
  labels: FluidLabLabels = FluidLabLabels.of(fluidLanguage()),
) {
  val state by lab.state.collectAsStateWithLifecycle()
  val visible = lab.experiments.filter { state.status(it.key) != FluidExperimentStatus.Hidden }
  // La conferma si salva come gli altri avvisi dell'engine (R5): una rotazione non la chiude.
  var confirming by rememberSaveable(lab) { mutableStateOf<String?>(null) }
  if (visible.isNotEmpty()) {
    FluidListGroup(modifier.testTag(FluidLabTags.Section)) {
      visible.forEachIndexed { index, experiment ->
        if (index > 0) FluidListDivider()
        FluidExperimentRow(
          experiment = experiment,
          state = state,
          onCheckedChange = { on ->
            if (fluidExperimentNeedsConfirmation(experiment, on)) confirming = experiment.key else lab.setEnabled(experiment, on)
          },
          modifier = Modifier.testTag(FluidLabTags.experiment(experiment.key)),
          showBadge = showBadge,
          labels = labels,
        )
      }
    }
  }
  FluidExperimentConfirmation(lab, confirming, { confirming = null }, labels)
}

/**
 * F8.92 · La sezione «Funzioni sperimentali» delle impostazioni dell'app, in una `FluidScreen` (o un'altra lista pigra):
 * il titolo, il gruppo delle funzioni ([FluidExperimentsGroup]) e la nota sotto. Senza funzioni visibili la sezione non
 * c'è (nemmeno il titolo).
 *
 * ```kotlin
 * FluidScreen(title = "Impostazioni", onBack = onBack) {
 *   fluidAppearanceSection(…)
 *   fluidExperimentsSection(lab)
 * }
 * ```
 *
 * @param title il titolo; nullo: [FluidLabLabels.sectionTitle] nella lingua dell'app.
 * @param footnote la nota sotto; nulla: [FluidLabLabels.sectionFootnote]. Vuota: nessuna nota.
 */
fun LazyListScope.fluidExperimentsSection(
  lab: FluidLab,
  keyPrefix: String = "fluid-experiments",
  title: String? = null,
  footnote: String? = null,
  labels: FluidLabLabels? = null,
) {
  if (lab.experiments.isEmpty()) return
  item(key = "$keyPrefix-body") {
    val words = labels ?: FluidLabLabels.of(fluidLanguage())
    val state by lab.state.collectAsStateWithLifecycle()
    if (lab.experiments.any { state.status(it.key) != FluidExperimentStatus.Hidden }) {
      Column {
        FluidSectionHeader(title ?: words.sectionTitle)
        FluidExperimentsGroup(lab, labels = words)
        val note = footnote ?: words.sectionFootnote
        if (note.isNotBlank()) FluidSectionFootnote(note)
      }
    }
  }
}

/**
 * F8.92 · L'avviso prima di accendere la funzione [key] di [lab] (quando la chiede: [FluidExperiment.confirmBeforeEnabling]):
 * «Accendere «Soloist»?», l'avviso della funzione (o una frase di serie), «Annulla» e «Accendi». Nullo [key]: niente.
 */
@Composable
internal fun FluidExperimentConfirmation(lab: FluidLab, key: String?, onDone: () -> Unit, labels: FluidLabLabels) {
  val experiment = key?.let(lab::experiment) ?: return
  val language = fluidLanguage()
  FluidAlert(
    onDismissRequest = onDone,
    title = labels.confirmTitle(experiment.title(language)),
    message = experiment.warning(language) ?: labels.confirmDefault,
    modifier = Modifier.testTag(FluidLabTags.Confirm),
    actions = listOf(
      FluidAlertAction(labels.cancel, onDone),
      FluidAlertAction(labels.confirmTurnOn, { lab.setEnabled(experiment, true); onDone() }, FluidAlertAction.Emphasis.Preferred),
    ),
  )
}

/** F8.92 · Vero se accendere ([enabling]) [experiment] chiede prima la conferma. Spegnere non la chiede mai. */
fun fluidExperimentNeedsConfirmation(experiment: FluidExperiment, enabling: Boolean): Boolean =
  enabling && experiment.confirmBeforeEnabling

/**
 * F8.92 · La riga sotto il nome di una funzione: il riassunto, poi una riga per l'avviso (solo se la funzione si può
 * accendere), lo stato quando non vale («Spenta per ora dallo sviluppatore», «Non disponibile su questo telefono» col
 * requisito che manca) e «Al prossimo avvio» quando la scelta aspetta un riavvio.
 */
internal fun fluidExperimentSubtitle(
  experiment: FluidExperiment,
  state: FluidLabState,
  labels: FluidLabLabels,
  language: FluidLanguage,
): String {
  val lines = ArrayList<String>(3)
  lines += experiment.summary(language)
  when (state.status(experiment.key)) {
    FluidExperimentStatus.Available -> experiment.warning(language)?.let { lines += it }
    FluidExperimentStatus.TurnedOffRemotely -> lines += labels.turnedOffRemotely
    FluidExperimentStatus.Unavailable -> lines += listOfNotNull(
      labels.unavailable, state.unmet[experiment.key]?.reason(language),
    ).joinToString(" · ")
    FluidExperimentStatus.Hidden -> Unit
  }
  if (experiment.applies == FluidExperimentApplies.NextLaunch && experiment.key in state.pendingRestart &&
    state.status(experiment.key) == FluidExperimentStatus.Available
  ) {
    lines += labels.nextLaunch
  }
  return lines.filter { it.isNotBlank() }.joinToString("\n")
}
