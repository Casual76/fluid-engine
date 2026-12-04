package dev.antigravity.fluidengine.ui.fluid.lab

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.lab.FluidExperiment
import dev.antigravity.fluidengine.foundation.lab.FluidExperimentStatus
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import dev.antigravity.fluidengine.foundation.lab.FluidLabState
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationDialog
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Science
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone

// F8.24 · La pagina «Laboratorio»: le funzioni sperimentali dell'app, da accendere e spegnere, come «Feature Flags» di
// Safari su iPhone (Impostazioni › App › Safari › Avanzate › Feature Flags): un elenco di interruttori raggruppati e
// «Ripristina tutto» in fondo. Righe di impostazioni senza vetro, come le pagine delle notifiche: la pagina è un posto
// dove si legge e si sceglie. Gli interruttori li muove il dito, quindi restano nitidi; l'unica cosa che cambia da sola
// è la riga sotto il nome («Al prossimo avvio»), che è testo semplice. Nessun numero di movimento qui.

/**
 * Le parole del Laboratorio. Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano, altrimenti inglese;
 * `FluidLabLabels()` resta l'italiano, [english] l'inglese (e il punto di partenza per un'app tradotta in un'altra lingua).
 *
 * @param footnote la nota sotto l'elenco: cosa vuol dire «sperimentale», in parole dell'utente.
 */
@Immutable
data class FluidLabLabels(
  val title: String = "Laboratorio",
  val intro: String = "Funzioni nuove ancora in prova. Accendile per provarle prima degli altri: possono cambiare, " +
    "funzionare a metà o sparire. Le spegni quando vuoi.",
  val emptyTitle: String = "Niente in prova",
  val emptyDetail: String = "Per ora non ci sono funzioni da provare. Torna dopo un aggiornamento.",
  val nextLaunch: String = "Al prossimo avvio",
  val resetAll: String = "Ripristina tutto",
  val resetAllDetail: String = "Rimette ogni funzione com'è di serie",
  val resetConfirmTitle: String = "Ripristinare tutte le funzioni in prova?",
  val resetConfirm: String = "Ripristina",
  val cancel: String = "Annulla",
  val report: String = "Segnala un problema",
  val reportDetail: String = "Qualcosa non va con una funzione in prova? Dillo allo sviluppatore",
  val footnote: String = "Le funzioni in prova restano sul telefono: la tua scelta non va da nessuna parte.",
  val rowTitle: String = "Laboratorio",
  val rowNone: String = "Prova le funzioni nuove",
  val rowSome: (Int) -> String = { n -> if (n == 1) "1 funzione accesa" else "$n funzioni accese" },
  // F8.92 · Le funzioni sperimentali «native»: la sezione delle impostazioni, l'etichetta, gli stati e la conferma.
  val sectionTitle: String = "Funzioni sperimentali",
  val sectionFootnote: String = "Funzioni non ancora finite: possono cambiare, funzionare a metà o sparire. Le spegni " +
    "quando vuoi. Se segnali un problema, la segnalazione dice quali sono accese.",
  val experimentalBadge: String = "Sperimentale",
  val turnedOffRemotely: String = "Spenta per ora dallo sviluppatore",
  val unavailable: String = "Non disponibile su questo telefono",
  val confirmTitle: (String) -> String = { name -> "Accendere «$name»?" },
  val confirmDefault: String = "È una funzione sperimentale: può cambiare o non funzionare bene. La spegni quando vuoi.",
  val confirmTurnOn: String = "Accendi",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidLabLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidLabLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidLabLabels = ByLanguage.of(language)

    /** Le stesse parole in inglese. */
    fun english(): FluidLabLabels = FluidLabLabels(
      title = "Lab",
      intro = "New features still being tested. Turn them on to try them early: they may change, half-work or go away. " +
        "Turn them off whenever you like.",
      emptyTitle = "Nothing to try",
      emptyDetail = "There are no features to try right now. Check back after an update.",
      nextLaunch = "On next launch",
      resetAll = "Reset all",
      resetAllDetail = "Puts every feature back to its default",
      resetConfirmTitle = "Reset all features being tested?",
      resetConfirm = "Reset",
      cancel = "Cancel",
      report = "Report a problem",
      reportDetail = "Something wrong with a feature being tested? Tell the developer",
      footnote = "Features being tested stay on your phone: your choice goes nowhere.",
      rowTitle = "Lab",
      rowNone = "Try new features",
      rowSome = { n -> if (n == 1) "1 feature on" else "$n features on" },
      sectionTitle = "Experimental features",
      sectionFootnote = "Features that aren't finished yet: they may change, half-work or go away. Turn them off whenever " +
        "you like. If you report a problem, the report says which ones are on.",
      experimentalBadge = "Experimental",
      turnedOffRemotely = "Turned off by the developer for now",
      unavailable = "Not available on this phone",
      confirmTitle = { name -> "Turn on “$name”?" },
      confirmDefault = "This is an experimental feature: it may change or not work well. Turn it off whenever you like.",
      confirmTurnOn = "Turn on",
    )
  }
}

/** I tag dei test del Laboratorio. */
object FluidLabTags {
  const val Page = "fluid-lab:pagina"
  const val Row = "fluid-lab:riga"
  const val Reset = "fluid-lab:ripristina"
  const val Report = "fluid-lab:segnala"
  const val Empty = "fluid-lab:vuoto"

  /** F8.92 · Il gruppo delle funzioni sperimentali ([FluidExperimentsGroup], la sezione delle impostazioni). */
  const val Section = "fluid-lab:sezione"

  /** F8.92 · L'etichetta «Sperimentale» di una riga. */
  const val Badge = "fluid-lab:etichetta"

  /** F8.92 · La conferma prima di accendere una funzione. */
  const val Confirm = "fluid-lab:conferma"

  /** La riga della funzione [key]. */
  fun experiment(key: String): String = "fluid-lab:funzione:$key"
}

/**
 * La pagina «Laboratorio» (F8.24): le funzioni di [lab] raggruppate per [FluidExperiment.group], ognuna con il suo
 * interruttore, la nota «Al prossimo avvio» dove serve, «Ripristina tutto» con la conferma, e [onReportProblem] come
 * ultima riga (di solito il flusso «Segnala un problema» di `engine-feedback`).
 *
 * Una pagina intera ([FluidScreen]), da mettere dove l'app tiene le sue pagine delle impostazioni; per aprirla c'è
 * [FluidLabRow]. Senza funzioni dice che non c'è niente in prova.
 */
@Composable
fun FluidLabPage(
  lab: FluidLab,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  onReportProblem: (() -> Unit)? = null,
  labels: FluidLabLabels = FluidLabLabels.of(fluidLanguage()),
) {
  val state by lab.state.collectAsStateWithLifecycle()
  // R5 (C2, trovato da C3): la conferma di «Ripristina tutto» si salva, come gli altri avvisi dell'engine: con un `remember`
  // una ricreazione (rotazione, tema, processo ripreso) la chiudeva.
  var confirmReset by rememberSaveable { mutableStateOf(false) }
  // F8.92 · La conferma prima di accendere una funzione che la chiede, salvata allo stesso modo.
  var confirming by rememberSaveable(lab) { mutableStateOf<String?>(null) }
  // F8.92 · Le funzioni nascoste dal manifest non ci sono; i gruppi si rifanno quando il manifest cambia cosa si vede.
  val hidden = lab.experiments.filter { state.status(it.key) == FluidExperimentStatus.Hidden }.map { it.key }.toSet()
  val groups = remember(lab, hidden) { fluidLabGroups(lab.experiments.filter { it.key !in hidden }) }
  FluidScreen(title = labels.title, onBack = onBack, modifier = modifier.testTag(FluidLabTags.Page)) {
    item(key = "intro") { FluidSectionFootnote(labels.intro) }
    if (groups.isEmpty()) {
      item(key = "empty") {
        FluidEmptyState(labels.emptyTitle, labels.emptyDetail, Modifier.testTag(FluidLabTags.Empty)) {
          FluidIcon(FluidIcons.Science, contentDescription = null)
        }
      }
    }
    groups.forEach { group ->
      item(key = "group:${group.title.orEmpty()}") {
        Column {
          group.title?.let { FluidSectionHeader(it) }
          FluidListGroup {
            group.experiments.forEachIndexed { index, experiment ->
              if (index > 0) FluidListDivider()
              // F8.92 · La riga delle funzioni sperimentali, senza l'etichetta (qui è tutto in prova): per una funzione
              // dichiarata come prima è la `FluidToggleRow` di prima, con in più la conferma, l'avviso e gli stati.
              FluidExperimentRow(
                experiment = experiment,
                state = state,
                onCheckedChange = { on ->
                  if (fluidExperimentNeedsConfirmation(experiment, on)) confirming = experiment.key else lab.setEnabled(experiment, on)
                },
                modifier = Modifier.testTag(FluidLabTags.experiment(experiment.key)),
                showBadge = false,
                labels = labels,
              )
            }
          }
        }
      }
    }
    item(key = "actions") {
      Column {
        FluidListGroup {
          FluidListRow(
            title = labels.resetAll,
            subtitle = labels.resetAllDetail,
            modifier = Modifier.testTag(FluidLabTags.Reset),
            leading = { FluidIcon(FluidIcons.Refresh, contentDescription = null) },
            tone = FluidTone.Neutral,
            disclosure = false,
            onClick = { confirmReset = true },
          )
          if (onReportProblem != null) {
            FluidListDivider()
            FluidListRow(
              title = labels.report,
              subtitle = labels.reportDetail,
              modifier = Modifier.testTag(FluidLabTags.Report),
              leading = { FluidIcon(FluidIcons.Forum, contentDescription = null) },
              tone = FluidTone.Primary,
              onClick = onReportProblem,
            )
          }
        }
        FluidSectionFootnote(labels.footnote)
      }
    }
  }
  FluidConfirmationDialog(
    visible = confirmReset,
    onDismissRequest = { confirmReset = false },
    title = labels.resetConfirmTitle,
    actions = listOf(FluidAlertAction(labels.resetConfirm, { lab.resetAll() }, FluidAlertAction.Emphasis.Destructive)),
    cancelLabel = labels.cancel,
  )
  FluidExperimentConfirmation(lab, confirming, { confirming = null }, labels)
}

/**
 * La riga che apre il Laboratorio, da mettere in un `FluidListGroup` delle impostazioni: «Laboratorio», e sotto quante
 * funzioni sono accese. Con [hideWhenEmpty] (di serie) non c'è se l'app non ha niente in prova.
 */
@Composable
fun FluidLabRow(
  lab: FluidLab,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  hideWhenEmpty: Boolean = true,
  labels: FluidLabLabels = FluidLabLabels.of(fluidLanguage()),
) {
  if (hideWhenEmpty && lab.experiments.isEmpty()) return
  val state by lab.state.collectAsStateWithLifecycle()
  // F8.92 · Anche quando il manifest le nasconde tutte.
  if (hideWhenEmpty && lab.experiments.all { state.status(it.key) == FluidExperimentStatus.Hidden }) return
  val count = state.enabledCount
  FluidListRow(
    title = labels.rowTitle,
    subtitle = if (count == 0) labels.rowNone else labels.rowSome(count),
    modifier = modifier.testTag(FluidLabTags.Row),
    leading = { FluidIcon(FluidIcons.Science, contentDescription = null) },
    tone = FluidTone.Info,
    onClick = onClick,
  )
}

/** Un gruppo della pagina: il titolo (nullo per il primo, senza testata) e le sue funzioni, nell'ordine dato. */
internal class FluidLabGroup(val title: String?, val experiments: List<FluidExperiment>)

/** Le funzioni in gruppi, nell'ordine in cui il primo di ogni gruppo compare; il gruppo senza nome sta in cima. */
internal fun fluidLabGroups(experiments: List<FluidExperiment>): List<FluidLabGroup> {
  val byGroup = LinkedHashMap<String?, MutableList<FluidExperiment>>()
  experiments.filter { it.group == null }.takeIf { it.isNotEmpty() }?.let { byGroup[null] = it.toMutableList() }
  experiments.filter { it.group != null }.forEach { byGroup.getOrPut(it.group) { mutableListOf() } += it }
  return byGroup.map { (title, list) -> FluidLabGroup(title, list) }
}

/**
 * La riga sotto il nome: il riassunto, e «Al prossimo avvio» quando la scelta aspetta un riavvio. F8.92: è
 * [fluidExperimentSubtitle] nella lingua del processo (con l'avviso e gli stati delle funzioni sperimentali).
 */
internal fun fluidLabSubtitle(experiment: FluidExperiment, state: FluidLabState, labels: FluidLabLabels): String =
  fluidExperimentSubtitle(experiment, state, labels, FluidLanguage.current)
