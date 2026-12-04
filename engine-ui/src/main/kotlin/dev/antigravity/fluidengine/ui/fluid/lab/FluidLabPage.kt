package dev.antigravity.fluidengine.ui.fluid.lab

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
 * F8.98 · Un'app in più lingue le dà dalle sue risorse: [FluidLabLabelResources] e [fluidLabLabels].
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
  // F8.99 · Il collegamento alla pagina di una funzione con impostazioni sue (FY-30), sotto il riassunto della sua riga.
  val openSettings: (String) -> String = { name -> "Impostazioni di $name" },
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidLabLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidLabLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidLabLabels = ByLanguage.of(language)

    /**
     * F8.98 · Le parole dalle risorse dell'app, nella lingua di [context]. Una voce che [ids] non dà (0) resta quella di
     * [base], di serie quella dell'engine in italiano o in inglese. In una composizione c'è [fluidLabLabels]; qui è per chi
     * non ne ha una. Le parole si leggono adesso: dopo un cambio di lingua vanno chieste di nuovo.
     */
    fun fromResources(
      context: Context,
      ids: FluidLabLabelResources,
      base: FluidLabLabels = of(FluidLanguage.of(context)),
    ): FluidLabLabels {
      val resources = context.resources
      fun word(@StringRes id: Int, other: String): String = if (id != 0) resources.getString(id) else other
      return FluidLabLabels(
        title = word(ids.title, base.title),
        intro = word(ids.intro, base.intro),
        emptyTitle = word(ids.emptyTitle, base.emptyTitle),
        emptyDetail = word(ids.emptyDetail, base.emptyDetail),
        nextLaunch = word(ids.nextLaunch, base.nextLaunch),
        resetAll = word(ids.resetAll, base.resetAll),
        resetAllDetail = word(ids.resetAllDetail, base.resetAllDetail),
        resetConfirmTitle = word(ids.resetConfirmTitle, base.resetConfirmTitle),
        resetConfirm = word(ids.resetConfirm, base.resetConfirm),
        cancel = word(ids.cancel, base.cancel),
        report = word(ids.report, base.report),
        reportDetail = word(ids.reportDetail, base.reportDetail),
        footnote = word(ids.footnote, base.footnote),
        rowTitle = word(ids.rowTitle, base.rowTitle),
        rowNone = word(ids.rowNone, base.rowNone),
        rowSome = if (ids.rowSome != 0) {
          { n -> resources.getQuantityString(ids.rowSome, n, n) }
        } else {
          base.rowSome
        },
        sectionTitle = word(ids.sectionTitle, base.sectionTitle),
        sectionFootnote = word(ids.sectionFootnote, base.sectionFootnote),
        experimentalBadge = word(ids.experimentalBadge, base.experimentalBadge),
        turnedOffRemotely = word(ids.turnedOffRemotely, base.turnedOffRemotely),
        unavailable = word(ids.unavailable, base.unavailable),
        confirmTitle = if (ids.confirmTitle != 0) {
          { name -> resources.getString(ids.confirmTitle, name) }
        } else {
          base.confirmTitle
        },
        confirmDefault = word(ids.confirmDefault, base.confirmDefault),
        confirmTurnOn = word(ids.confirmTurnOn, base.confirmTurnOn),
        openSettings = if (ids.openSettings != 0) {
          { name -> resources.getString(ids.openSettings, name) }
        } else {
          base.openSettings
        },
      )
    }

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
      openSettings = { name -> "$name settings" },
    )
  }
}

/**
 * F8.98 · Le parole del Laboratorio nelle **risorse dell'app** (FY-05): per ogni voce di [FluidLabLabels] l'id della sua
 * stringa, e Android sceglie la lingua. Si dà solo quello che serve: una voce a 0 resta quella dell'engine, in italiano o
 * in inglese.
 *
 * Una voce data vale in **tutte** le lingue: va scritta in `values/` e tradotta in ogni `values-…` dell'app, italiano
 * compreso (altrimenti un telefono italiano legge l'inglese dell'app). [confirmTitle] ha il nome della funzione al posto
 * di `%1$s`; [rowSome] è un `plurals` col numero al posto di `%d`. F8.99: [openSettings] ha il nome della funzione al posto
 * di `%1$s` («Impostazioni di %1$s»).
 *
 * ```kotlin
 * private val LabWords = FluidLabLabelResources(
 *   sectionTitle = R.string.lab_section_title,
 *   experimentalBadge = R.string.lab_experimental,
 *   confirmTitle = R.string.lab_confirm_title,
 * )
 *
 * val words = fluidLabLabels(LabWords)           // nella composizione, sopra la FluidScreen
 * FluidScreen(title = …, onBack = …) {
 *   fluidExperimentsSection(lab, labels = words)
 * }
 * ```
 */
@Immutable
data class FluidLabLabelResources(
  @param:StringRes val title: Int = 0,
  @param:StringRes val intro: Int = 0,
  @param:StringRes val emptyTitle: Int = 0,
  @param:StringRes val emptyDetail: Int = 0,
  @param:StringRes val nextLaunch: Int = 0,
  @param:StringRes val resetAll: Int = 0,
  @param:StringRes val resetAllDetail: Int = 0,
  @param:StringRes val resetConfirmTitle: Int = 0,
  @param:StringRes val resetConfirm: Int = 0,
  @param:StringRes val cancel: Int = 0,
  @param:StringRes val report: Int = 0,
  @param:StringRes val reportDetail: Int = 0,
  @param:StringRes val footnote: Int = 0,
  @param:StringRes val rowTitle: Int = 0,
  @param:StringRes val rowNone: Int = 0,
  @param:PluralsRes val rowSome: Int = 0,
  @param:StringRes val sectionTitle: Int = 0,
  @param:StringRes val sectionFootnote: Int = 0,
  @param:StringRes val experimentalBadge: Int = 0,
  @param:StringRes val turnedOffRemotely: Int = 0,
  @param:StringRes val unavailable: Int = 0,
  @param:StringRes val confirmTitle: Int = 0,
  @param:StringRes val confirmDefault: Int = 0,
  @param:StringRes val confirmTurnOn: Int = 0,
  @param:StringRes val openSettings: Int = 0,
)

/**
 * F8.98 · Le parole del Laboratorio dalle risorse dell'app ([FluidLabLabelResources]), nella lingua della composizione: si
 * rifanno quando la lingua cambia. Le voci non date sono quelle dell'engine nella lingua [language]. Da passare come
 * `labels` a [fluidExperimentsSection], [FluidExperimentsGroup], [FluidExperimentRow], [FluidLabPage] e [FluidLabRow].
 */
@Composable
fun fluidLabLabels(ids: FluidLabLabelResources, language: FluidLanguage = fluidLanguage()): FluidLabLabels {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  return remember(context, configuration, ids, language) {
    FluidLabLabels.fromResources(context, ids, FluidLabLabels.of(language))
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

  /** F8.99 · Il collegamento «Impostazioni di …» nella riga di una funzione accesa che ne ha (FY-30). */
  const val Settings = "fluid-lab:impostazioni"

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
 *
 * F8.99 (FY-30) · [onOpenSettings]: la pagina delle impostazioni di una funzione che ne ha, come nella sezione
 * ([fluidExperimentsSection]).
 */
@Composable
fun FluidLabPage(
  lab: FluidLab,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  onReportProblem: (() -> Unit)? = null,
  labels: FluidLabLabels = FluidLabLabels.of(fluidLanguage()),
  onOpenSettings: ((FluidExperiment) -> Unit)? = null,
) {
  val state by lab.state.collectAsStateWithLifecycle()
  // R5 (C2, trovato da C3): la conferma di «Ripristina tutto» si salva, come gli altri avvisi dell'engine: con un `remember`
  // una ricreazione (rotazione, tema, processo ripreso) la chiudeva.
  var confirmReset by rememberSaveable { mutableStateOf(false) }
  // F8.92 · La conferma prima di accendere una funzione che la chiede, salvata allo stesso modo.
  var confirming by rememberSaveable(lab) { mutableStateOf<String?>(null) }
  // F8.92 · Le funzioni nascoste dal manifest non ci sono; i gruppi si rifanno quando il manifest cambia cosa si vede.
  val hidden = lab.experiments.filter { state.status(it.key) == FluidExperimentStatus.Hidden }.map { it.key }.toSet()
  // F8.98 · Il nome di un gruppo può venire dalle risorse: si rifà anche quando la lingua cambia.
  val context = fluidLabContext()
  val configuration = LocalConfiguration.current
  val groups = remember(lab, hidden, context, configuration) {
    fluidLabGroups(lab.experiments.filter { it.key !in hidden }) { it.group(context) }
  }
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
          // F8.98 · Il maiuscolo con la lingua in uso solo per un nome preso dalle risorse: un gruppo scritto nel codice
          // (in inglese o italiano) resta com'era anche su un telefono turco.
          group.title?.let { title ->
            FluidSectionHeader(if (group.experiments.any { it.groupRes != 0 }) fluidLabHeader(title) else title)
          }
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
                onOpenSettings = onOpenSettings?.let { open -> { open(experiment) } },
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

/**
 * Le funzioni in gruppi, nell'ordine in cui il primo di ogni gruppo compare; il gruppo senza nome sta in cima. [name] è il
 * nome del gruppo di una funzione (F8.98: letto dalle risorse dove serve).
 */
internal fun fluidLabGroups(
  experiments: List<FluidExperiment>,
  name: (FluidExperiment) -> String? = { it.group },
): List<FluidLabGroup> {
  val byGroup = LinkedHashMap<String?, MutableList<FluidExperiment>>()
  experiments.filter { name(it) == null }.takeIf { it.isNotEmpty() }?.let { byGroup[null] = it.toMutableList() }
  experiments.forEach { experiment -> name(experiment)?.let { byGroup.getOrPut(it) { mutableListOf() } += experiment } }
  return byGroup.map { (title, list) -> FluidLabGroup(title, list) }
}

/**
 * La riga sotto il nome: il riassunto, e «Al prossimo avvio» quando la scelta aspetta un riavvio. F8.92: è
 * [fluidExperimentSubtitle] nella lingua del processo (con l'avviso e gli stati delle funzioni sperimentali).
 */
internal fun fluidLabSubtitle(experiment: FluidExperiment, state: FluidLabState, labels: FluidLabLabels): String =
  fluidExperimentSubtitle(experiment, state, labels, FluidLanguage.current)
