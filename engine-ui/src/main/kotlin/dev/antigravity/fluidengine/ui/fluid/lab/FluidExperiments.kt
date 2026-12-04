package dev.antigravity.fluidengine.ui.fluid.lab

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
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
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSwitchControl
import dev.antigravity.fluidengine.ui.fluid.fluidDimmedRow
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.ui.fluid.fluidSwitchHaptic
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRowLayout
import dev.antigravity.fluidengine.ui.theme.FluidListRowSupportingGap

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
//
// F8.98 · I testi di una funzione si leggono col `Context` della composizione: una funzione con le sue risorse esce nella
// lingua dell'app, e TalkBack riceve le stesse parole che si vedono (la riga le compone una volta sola).
//
// F8.99 · Una funzione con una pagina sua (FY-30 di Fluidify): accesa, la riga mostra sotto il riassunto il collegamento
// «Impostazioni di Soloist ›», dentro la riga. Il tocco sul collegamento apre la pagina e non tocca l'interruttore; per
// TalkBack la riga resta un interruttore solo, e il collegamento è un'azione sua. Dove porta lo dice chi mette la sezione
// (`onOpenSettings`): la funzione vive quanto il processo e non conosce le pagine dell'app.
// F8.99b · Il bersaglio del collegamento è alto almeno 48 dp, come ogni tocco dell'engine, e la riga cresce solo di quello
// che manca: il bersaglio si prende lo spazio vuoto sopra e parte del margine basso della riga.

/**
 * F8.92 · Una funzione sperimentale come riga di impostazioni: il nome nella lingua dell'app, l'etichetta «Sperimentale»
 * ([showBadge]), il riassunto, l'avviso, lo stato e l'interruttore. [onCheckedChange] riceve la scelta: chi la usa da
 * sola decide lui se chiedere conferma ([fluidExperimentNeedsConfirmation]); la sezione e la pagina lo fanno già.
 *
 * L'interruttore mostra la scelta per le funzioni disponibili (anche quelle «al prossimo avvio», con la riga che lo dice)
 * e spento, fermo, per quelle che non valgono: la scelta salvata non cambia e torna quando la funzione torna disponibile.
 *
 * F8.99 (FY-30) · [onOpenSettings]: la pagina delle impostazioni della funzione. Se c'è, e la funzione ne ha
 * ([FluidExperiment.hasSettings]) ed è accesa, sotto il riassunto c'è il collegamento («Impostazioni di Soloist ›», o il
 * nome che la funzione dà), e per TalkBack un'azione della riga con lo stesso nome. Spenta, o non disponibile: niente.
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
  onOpenSettings: (() -> Unit)? = null,
) {
  val status = state.status(experiment.key)
  val available = status == FluidExperimentStatus.Available
  val checked = available && state.isChosen(experiment.key)
  val context = fluidLabContext()
  val title = experiment.title(context, language)
  val subtitle = fluidExperimentSubtitle(experiment, state, labels, language, context)
  val spoken = listOfNotNull(title, labels.experimentalBadge.takeIf { showBadge }, subtitle.takeIf { it.isNotBlank() })
    .joinToString(", ")
  // F8.99 · Il collegamento alla pagina della funzione: solo accesa, e solo se qualcuno sa dove porta.
  val settings = if (onOpenSettings != null && checked) fluidExperimentSettingsLabel(experiment, labels, language, context) else null
  val haptics = rememberFluidHaptics()
  val tag: (@Composable () -> Unit)? = if (showBadge) {
    { FluidExperimentalTag(labels.experimentalBadge) }
  } else {
    null
  }
  FluidListRowLayout(
    title = AnnotatedString(title),
    subtitle = AnnotatedString(subtitle),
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
        // F8.99 · Il collegamento è un'azione della riga: dentro un nodo solo un controllo figlio non si raggiunge.
        if (settings != null && onOpenSettings != null) {
          customActions = listOf(CustomAccessibilityAction(settings) { onOpenSettings(); true })
        }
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
    below = if (settings != null && onOpenSettings != null) {
      { FluidExperimentSettingsLink(settings, onOpenSettings) }
    } else {
      null
    },
  )
}

/**
 * F8.99 (FY-30) · Il nome del collegamento alla pagina di [experiment], se ne ha una: quello che dà la funzione (risorsa o
 * stringhe nella lingua [language]) o quello di serie del Laboratorio col nome della funzione. Nullo senza impostazioni.
 */
internal fun fluidExperimentSettingsLabel(
  experiment: FluidExperiment,
  labels: FluidLabLabels,
  language: FluidLanguage,
  context: Context? = null,
): String? {
  if (!experiment.hasSettings) return null
  val own = if (context != null) experiment.settingsLabel(context, language) else experiment.settingsLabel(language)
  val title = if (context != null) experiment.title(context, language) else experiment.title(language)
  return own ?: labels.openSettings(title)
}

/**
 * F8.99 (FY-30) · Il collegamento sotto il riassunto: il nome nell'accento e la freccia piccola, come un collegamento di una
 * riga di iOS. Prende il tocco per sé (l'interruttore della riga non si muove) e cede un poco sotto il dito. Muto per
 * TalkBack: lo dice la riga, come azione.
 *
 * F8.99b · Il bersaglio è alto almeno 48 dp ([FluidMetrics.TouchTarget]) e largo almeno altrettanto, e il testo sta dove
 * stava ([fluidLabSettingsTarget]).
 */
@Composable
private fun FluidExperimentSettingsLink(label: String, onClick: () -> Unit) {
  val accent = MaterialTheme.colorScheme.primary
  val probe = LocalFluidLabSettingsLinkProbe.current
  Box(
    modifier = Modifier
      .fluidLabSettingsTarget()
      .then(if (probe != null) Modifier.onGloballyPositioned { probe.target = it.rootRect() } else Modifier)
      .testTag(FluidLabTags.Settings)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .widthIn(min = FluidMetrics.TouchTarget)
      // Il testo sta dove stava prima del bersaglio grande: lo spazio preso sopra più l'aria di prima.
      .padding(top = FluidListRowSupportingGap + FluidLabSettingsLinkPadding),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(FluidLabSettingsLinkGap),
    ) {
      Text(
        label,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        color = accent,
        modifier = if (probe != null) Modifier.onGloballyPositioned { probe.text = it.rootRect() } else Modifier,
      )
      FluidIcon(FluidIcons.ChevronRight, contentDescription = null, tint = accent, size = FluidLabSettingsChevron)
    }
  }
}

/**
 * F8.99b · Il bersaglio del collegamento: alto almeno [FluidMetrics.TouchTarget] (48 dp, la misura minima dei tocchi), senza
 * far crescere la riga più del necessario. Si prende due spazi che dentro la riga non sono di nessuno: in alto lo spazio
 * vuoto fra il riassunto e il collegamento ([FluidListRowSupportingGap], 4 dp), in basso una parte del margine basso della
 * riga ([FluidLabSettingsBorrowDown], 8 dp, il minimo del margine del `ListItem` di Material: 8 dp, 12 nelle righe di tre
 * righe). Alla riga resta da crescere solo quello che manca: 3 dp col testo di serie (il collegamento occupava 33 dp, il suo
 * posto ora ne occupa 36). Il bersaglio non arriva alla riga sotto e non va verso l'interruttore, che sta nella sua colonna in
 * fondo alla riga (lo prova `F8p99TextAuroraLabUiTest.ilCollegamentoHaUnBersaglioDa48dp`).
 */
private fun Modifier.fluidLabSettingsTarget(): Modifier = layout { measurable, constraints ->
  val up = FluidListRowSupportingGap.roundToPx()
  val down = FluidLabSettingsBorrowDown.roundToPx()
  val minimum = FluidMetrics.TouchTarget.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
  val placeable = measurable.measure(constraints.copy(minHeight = minimum))
  val height = (placeable.height - up - down).coerceAtLeast(constraints.minHeight)
  layout(placeable.width, height) { placeable.place(0, -up) }
}

/** F8.99b · Quanto del margine basso della riga il bersaglio del collegamento si prende: il minimo del `ListItem`, 8 dp. */
private val FluidLabSettingsBorrowDown = 8.dp

/**
 * F8.99b · Per le prove: dove stanno il bersaglio del collegamento e il suo testo, in pixel della radice. Il collegamento sta
 * dentro una riga che per TalkBack è un nodo solo, quindi una prova non lo trova fra i nodi: lo dice questa sonda, se c'è.
 */
internal class FluidLabSettingsLinkProbe {
  var target: Rect = Rect.Zero
  var text: Rect = Rect.Zero
}

/** F8.99b · La sonda del collegamento ([FluidLabSettingsLinkProbe]); di serie nessuna. */
internal val LocalFluidLabSettingsLinkProbe = staticCompositionLocalOf<FluidLabSettingsLinkProbe?> { null }

/** Il riquadro intero nella radice: `boundsInRoot` lo taglierebbe sui genitori, e il bersaglio esce apposta dal suo posto. */
private fun LayoutCoordinates.rootRect(): Rect = Rect(positionInRoot(), size.toSize())

/** F8.99 · L'aria sopra e sotto il collegamento: il dito ha una striscia più alta della riga di testo. */
private val FluidLabSettingsLinkPadding = 6.dp

/** F8.99 · Fra il nome e la freccia. */
private val FluidLabSettingsLinkGap = 2.dp

/** F8.99 · La freccia del collegamento, piccola come il testo. */
private val FluidLabSettingsChevron = 14.dp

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
  /** F8.99 (FY-30) · La pagina delle impostazioni di una funzione che ne ha (vedi [FluidExperimentRow]). */
  onOpenSettings: ((FluidExperiment) -> Unit)? = null,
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
          onOpenSettings = onOpenSettings?.let { open -> { open(experiment) } },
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
 * @param labels le parole della sezione; un'app in più lingue le dà dalle sue risorse con `fluidLabLabels(ids)`.
 * @param footnote la nota sotto; nulla: [FluidLabLabels.sectionFootnote]. Vuota: nessuna nota.
 * @param onOpenSettings F8.99 (FY-30) · apre la pagina delle impostazioni di una funzione che ne ha
 *   ([FluidExperiment.hasSettings]); finché la funzione è accesa la sua riga mostra il collegamento. Nullo: nessun
 *   collegamento, come prima.
 *
 * ```kotlin
 * fluidExperimentsSection(lab, onOpenSettings = { experiment ->
 *   if (experiment.key == "soloist") openPage(SettingsPage.Soloist)
 * })
 * ```
 */
fun LazyListScope.fluidExperimentsSection(
  lab: FluidLab,
  keyPrefix: String = "fluid-experiments",
  title: String? = null,
  footnote: String? = null,
  labels: FluidLabLabels? = null,
  onOpenSettings: ((FluidExperiment) -> Unit)? = null,
) {
  if (lab.experiments.isEmpty()) return
  item(key = "$keyPrefix-body") {
    val words = labels ?: FluidLabLabels.of(fluidLanguage())
    val state by lab.state.collectAsStateWithLifecycle()
    if (lab.experiments.any { state.status(it.key) != FluidExperimentStatus.Hidden }) {
      Column {
        FluidSectionHeader(fluidLabHeader(title ?: words.sectionTitle))
        FluidExperimentsGroup(lab, labels = words, onOpenSettings = onOpenSettings)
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
  val context = fluidLabContext()
  FluidAlert(
    onDismissRequest = onDone,
    title = labels.confirmTitle(experiment.title(context, language)),
    message = experiment.warning(context, language) ?: labels.confirmDefault,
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
 *
 * F8.98 · Con [context] le parole della funzione vengono anche dalle sue risorse; senza, solo dalle stringhe.
 */
internal fun fluidExperimentSubtitle(
  experiment: FluidExperiment,
  state: FluidLabState,
  labels: FluidLabLabels,
  language: FluidLanguage,
  context: Context? = null,
): String {
  val lines = ArrayList<String>(3)
  lines += if (context != null) experiment.summary(context, language) else experiment.summary(language)
  when (state.status(experiment.key)) {
    FluidExperimentStatus.Available ->
      (if (context != null) experiment.warning(context, language) else experiment.warning(language))?.let { lines += it }
    FluidExperimentStatus.TurnedOffRemotely -> lines += labels.turnedOffRemotely
    FluidExperimentStatus.Unavailable -> {
      val unmet = state.unmet[experiment.key]
      val reason = if (context != null) unmet?.reason(context, language) else unmet?.reason(language)
      lines += listOfNotNull(labels.unavailable, reason?.takeIf { it.isNotBlank() }).joinToString(" · ")
    }
    FluidExperimentStatus.Hidden -> Unit
  }
  if (experiment.applies == FluidExperimentApplies.NextLaunch && experiment.key in state.pendingRestart &&
    state.status(experiment.key) == FluidExperimentStatus.Available
  ) {
    lines += labels.nextLaunch
  }
  return lines.filter { it.isNotBlank() }.joinToString("\n")
}

/**
 * F8.98 · Il `Context` da cui leggere le risorse delle funzioni: quello della composizione. Legge anche la configurazione,
 * così chi lo usa si ricompone quando la lingua cambia senza ricreare l'attività.
 */
@Composable
@ReadOnlyComposable
internal fun fluidLabContext(): Context {
  LocalConfiguration.current
  return LocalContext.current
}

/**
 * F8.98 · Il titolo di una sezione o di un gruppo, pronto per `FluidSectionHeader`, che lo mette in maiuscolo senza
 * guardare la lingua: giusto in italiano e in inglese, sbagliato in turco («özellikler» deve dare «ÖZELLİKLER», con la i
 * puntata). Le parole date dall'app si mettono in maiuscolo qui con la lingua in uso (quello che fa Android con
 * `textAllCaps`); quelle di serie dell'engine, in italiano o in inglese anche su un telefono turco, restano com'erano.
 */
@Composable
@ReadOnlyComposable
internal fun fluidLabHeader(text: String): String {
  val locales = LocalConfiguration.current.locales
  val engineWords = FluidLanguage.entries.any { FluidLabLabels.of(it).sectionTitle == text }
  return if (engineWords || locales.isEmpty) text else text.uppercase(locales.get(0))
}
