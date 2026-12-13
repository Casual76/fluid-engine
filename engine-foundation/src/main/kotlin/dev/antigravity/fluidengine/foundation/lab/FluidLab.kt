package dev.antigravity.fluidengine.foundation.lab

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.annotation.StringRes
import dev.antigravity.fluidengine.foundation.EngineConfig
import dev.antigravity.fluidengine.foundation.EngineFlag
import dev.antigravity.fluidengine.foundation.FluidLanguage
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// F8.24 · Il Laboratorio (`flag-graduali`, rivista da Alessio): le funzioni sperimentali che l'utente accende da sé, da una
// pagina «Laboratorio» nelle impostazioni, come la pagina «Feature Flags» di Safari (Impostazioni › App › Safari ›
// Avanzate › Feature Flags). Niente rete e niente flag remoti nuovi: «il flag remoto non mi interessa» (Alessio, nota
// sulla scheda). Il kill switch e i flag che PampAI usa per gli incidenti restano in `engine-config`, dove sono.
//
// Qui la parte senza interfaccia: l'elenco delle funzioni, la scelta dell'utente e la sua memoria. La pagina e la riga
// delle impostazioni stanno in `engine-ui` (`ui.fluid.lab`). Sta in `engine-foundation` perché la legge anche il codice
// che non disegna (un repository che sceglie il motore nuovo, un lavoro in sottofondo).
//
// F8.92 · Le funzioni sperimentali «native» dell'engine 4.0 (FY-01 di Fluidify, il primo uso è Soloist): lo stesso
// Laboratorio, con quello che mancava per una funzione che esce davvero. I testi nelle due lingue (inglese di serie,
// italiano per l'italiano, come F8.53), un avviso, i requisiti del telefono, la conferma prima di accendere, e il legame
// coi flag remoti di `engine-config`: ogni funzione si può spegnere da remoto o nascondere **senza toccare la scelta
// dell'utente**, che torna com'era quando il flag si rispegne. Il legame è facoltativo (`followRemoteConfig` in
// `engine-config`): un'app che non lo chiama, o che non raggiunge la rete, si comporta come il giorno in cui è uscita.

/**
 * Una funzione sperimentale: una cosa nuova dell'app che l'utente può provare prima che sia finita (F8.24).
 * Le parole si danno scritte (`title`, `summary`) o, per un'app in più lingue, come risorse:
 * `FluidExperiment(key, titleRes = R.string.…, summaryRes = R.string.…)` (F8.98).
 *
 * @param key il nome stabile della funzione, quello che resta nella memoria: lettere minuscole, cifre, `-`, `_` e `.`, da
 *   1 a 48 caratteri. Cambiarlo spegne la funzione a chi l'aveva accesa.
 * @param title il nome nella pagina («Nuovo editor delle note»).
 * @param summary una o due frasi su cosa cambia, nelle parole dell'utente.
 * @param group il gruppo della pagina («Interfaccia», «Prestazioni»); nulla per il gruppo senza titolo, in cima.
 * @param defaultEnabled com'è senza una scelta dell'utente. Di serie spenta: una funzione in prova si accende per scelta.
 * @param applies quando la scelta vale: subito, o al prossimo avvio per ciò che si decide una volta sola (il motore di un
 *   database, il materiale del vetro prima del primo fotogramma).
 * @param expires l'ultimo giorno della prova. Dopo, la funzione sparisce dalla pagina e torna com'è di serie: o è finita
 *   nell'app, o è stata tolta. Come le voci di Safari, che spariscono quando la funzione esce.
 *
 * F8.92 · I campi delle funzioni sperimentali «native» (tutti facoltativi: una dichiarazione di prima resta com'era).
 * [title], [summary] e [warning] sono le parole **di serie**, cioè l'inglese per una funzione nuova; le versioni
 * `…Italian` valgono su un telefono (o un'app) in italiano. Una funzione dichiarata prima, con [title] in italiano e senza
 * versioni italiane, si legge com'era in ogni lingua.
 *
 * @param titleItalian il nome in italiano, se [title] è in inglese.
 * @param summaryItalian il riassunto in italiano, se [summary] è in inglese.
 * @param warning un avviso da leggere prima di accendere («può non funzionare», «usa i dati del tuo account»): sta nella
 *   riga sotto il riassunto e nella conferma. Nulla: nessun avviso.
 * @param warningItalian l'avviso in italiano.
 * @param requirements quello che serve al telefono o all'app perché la funzione possa girare («solo arm64», «solo con un
 *   account»). Se uno manca la riga resta, spenta e non toccabile, e dice cosa manca; la scelta dell'utente resta salvata.
 * @param confirmBeforeEnabling vero: accenderla chiede prima una conferma (con [warning], se c'è). Spegnerla non chiede mai.
 * @param hiddenUntilRemote vero: la funzione esce nascosta, e la mostra il manifest (`"experiment.<key>.hidden": false`).
 *   Senza rete resta nascosta, come il giorno in cui è uscita.
 *
 * F8.98 · **Un'app in più lingue** (FY-05) dà le parole come risorse Android, col costruttore che prende [titleRes] e
 * [summaryRes]: le sceglie Android nella lingua dell'app, coi ripieghi di sempre (una lingua senza traduzione legge
 * `values/`). Si risolvono quando si mostrano, con [title], [summary], [warning] e [group] che prendono un `Context`,
 * perciò seguono un cambio di lingua anche se il Laboratorio vive quanto il processo. Una risorsa vince sulla stringa.
 * Per riconoscere una funzione (memoria, flag remoti, rapporti) conta sempre e solo [key].
 *
 * @param titleRes la risorsa del nome; 0: [title].
 * @param summaryRes la risorsa del riassunto; 0: [summary].
 * @param warningRes la risorsa dell'avviso; 0: [warning].
 * @param groupRes la risorsa del titolo del gruppo; 0: [group].
 *
 * F8.99 · **Una funzione con una pagina sua** (FY-30 di Fluidify: Soloist ha account, build, registro, qualità). La
 * funzione dice di avere impostazioni ([hasSettings]); quando è accesa, la sua riga nella sezione «Funzioni sperimentali»
 * mostra sotto il riassunto un collegamento («Impostazioni di Soloist ›»), dentro la stessa riga, e per TalkBack è
 * un'azione della riga. **Dove porta lo dice la sezione**, non la funzione: `fluidExperimentsSection(lab, onOpenSettings =
 * { experiment -> … })`. La funzione vive quanto il processo e non conosce le pagine dell'app; la sezione sta dove l'app
 * naviga. Una funzione dichiarata prima non ha impostazioni e la sua riga resta com'era.
 *
 * @param settingsLabel il nome del collegamento, se non va bene quello di serie del Laboratorio («Impostazioni di
 *   Soloist», «Soloist settings»). Darlo vale [hasSettings].
 * @param settingsLabelItalian il nome del collegamento in italiano.
 * @param settingsLabelRes la risorsa del nome del collegamento, per un'app in più lingue (vince sulle stringhe).
 * @param hasSettings la funzione ha una pagina di impostazioni sua: di serie vero se c'è un nome ([settingsLabel] o
 *   [settingsLabelRes]); `hasSettings = true` da solo usa il nome di serie.
 */
class FluidExperiment(
  val key: String,
  val title: String,
  val summary: String,
  val group: String? = null,
  val defaultEnabled: Boolean = false,
  val applies: FluidExperimentApplies = FluidExperimentApplies.Immediately,
  val expires: LocalDate? = null,
  val titleItalian: String? = null,
  val summaryItalian: String? = null,
  val warning: String? = null,
  val warningItalian: String? = null,
  val requirements: List<FluidExperimentRequirement> = emptyList(),
  val confirmBeforeEnabling: Boolean = false,
  val hiddenUntilRemote: Boolean = false,
  @param:StringRes val titleRes: Int = 0,
  @param:StringRes val summaryRes: Int = 0,
  @param:StringRes val warningRes: Int = 0,
  @param:StringRes val groupRes: Int = 0,
  val settingsLabel: String? = null,
  val settingsLabelItalian: String? = null,
  @param:StringRes val settingsLabelRes: Int = 0,
  val hasSettings: Boolean = settingsLabel != null || settingsLabelRes != 0,
) {
  /**
   * F8.98 · Una funzione con le parole **solo nelle risorse dell'app**, senza ripeterle nel codice. L'inglese (o la lingua
   * di serie dell'app) sta in `values/`, le altre lingue in `values-it`, `values-de`, …
   *
   * Le parole si leggono con un `Context` ([title], [summary], [warning]): lo fanno la sezione, la pagina del Laboratorio e
   * «Segnala un problema». Le proprietà di testo di una funzione così non hanno parole da dare: [title] è la chiave,
   * [summary] è vuoto e [warning] è nullo. Un'app che mostra l'avviso per conto suo lo legge con `warning(context)`.
   *
   * ```kotlin
   * val Soloist = FluidExperiment(
   *   key = "soloist",
   *   titleRes = R.string.soloist_title,
   *   summaryRes = R.string.soloist_summary,
   *   warningRes = R.string.soloist_warning,
   *   requirements = listOf(FluidExperimentRequirement.arm64(R.string.soloist_needs_arm64)),
   *   confirmBeforeEnabling = true,
   * )
   * ```
   */
  constructor(
    key: String,
    @StringRes titleRes: Int,
    @StringRes summaryRes: Int,
    @StringRes warningRes: Int = 0,
    @StringRes groupRes: Int = 0,
    defaultEnabled: Boolean = false,
    applies: FluidExperimentApplies = FluidExperimentApplies.Immediately,
    expires: LocalDate? = null,
    requirements: List<FluidExperimentRequirement> = emptyList(),
    confirmBeforeEnabling: Boolean = false,
    hiddenUntilRemote: Boolean = false,
    @StringRes settingsLabelRes: Int = 0,
    hasSettings: Boolean = settingsLabelRes != 0,
  ) : this(
    key = key,
    title = key,
    summary = "",
    defaultEnabled = defaultEnabled,
    applies = applies,
    expires = expires,
    requirements = requirements,
    confirmBeforeEnabling = confirmBeforeEnabling,
    hiddenUntilRemote = hiddenUntilRemote,
    titleRes = titleRes,
    summaryRes = summaryRes,
    warningRes = warningRes,
    groupRes = groupRes,
    settingsLabelRes = settingsLabelRes,
    hasSettings = hasSettings,
  ) {
    require(titleRes != 0 && summaryRes != 0) { "La funzione «$key» ha bisogno delle risorse di titolo e riassunto" }
  }

  init {
    require(FluidLab.isValidKey(key)) { "Nome di funzione non valido: «$key» (a-z, 0-9, -, _, ., da 1 a 48)" }
  }

  /** Vero se la prova è finita il giorno [today] (il giorno di [expires] vale ancora). */
  fun isExpired(today: LocalDate): Boolean = expires != null && today.isAfter(expires)

  /** F8.92 · Il nome nella lingua [language]: [titleItalian] per l'italiano se c'è, altrimenti [title]. */
  fun title(language: FluidLanguage): String = if (language == FluidLanguage.Italian) titleItalian ?: title else title

  /** F8.92 · Il riassunto nella lingua [language]. */
  fun summary(language: FluidLanguage): String = if (language == FluidLanguage.Italian) summaryItalian ?: summary else summary

  /** F8.92 · L'avviso nella lingua [language], o nulla senza avviso. */
  fun warning(language: FluidLanguage): String? = if (language == FluidLanguage.Italian) warningItalian ?: warning else warning

  /**
   * F8.98 · Il nome da mostrare: la risorsa [titleRes] nella lingua di [context] se c'è, altrimenti le stringhe nella
   * lingua [language] (di serie quella delle risorse di [context]). Lo stesso per [summary] e [warning].
   */
  fun title(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String =
    if (titleRes != 0) context.getString(titleRes) else title(language)

  /** F8.98 · Il riassunto da mostrare ([summaryRes], altrimenti le stringhe). */
  fun summary(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String =
    if (summaryRes != 0) context.getString(summaryRes) else summary(language)

  /** F8.98 · L'avviso da mostrare ([warningRes], altrimenti le stringhe), o nulla senza avviso. */
  fun warning(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String? =
    if (warningRes != 0) context.getString(warningRes) else warning(language)

  /** F8.98 · Il titolo del gruppo da mostrare ([groupRes], altrimenti [group]), o nulla senza gruppo. */
  fun group(context: Context): String? = if (groupRes != 0) context.getString(groupRes) else group

  /**
   * F8.99 (FY-30) · Il nome del collegamento alla pagina delle impostazioni della funzione nella lingua [language]:
   * [settingsLabelItalian] per l'italiano se c'è, altrimenti [settingsLabel]. Nullo anche quando la funzione ha le
   * impostazioni ([hasSettings]) ma non dà un nome suo: allora la riga usa quello di serie del Laboratorio
   * («Impostazioni di Soloist», «Soloist settings»).
   */
  fun settingsLabel(language: FluidLanguage): String? = when {
    !hasSettings -> null
    language == FluidLanguage.Italian -> settingsLabelItalian ?: settingsLabel
    else -> settingsLabel
  }

  /** F8.99 (FY-30) · Il nome del collegamento da mostrare: [settingsLabelRes] se c'è, altrimenti le stringhe; vedi sopra. */
  fun settingsLabel(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String? = when {
    !hasSettings -> null
    settingsLabelRes != 0 -> context.getString(settingsLabelRes)
    else -> settingsLabel(language)
  }

  /**
   * F8.92 · Il flag remoto che **spegne** la funzione (kill switch per funzione): `experiment.<key>.off` nei `flags` del
   * manifest di `engine-config`. Di serie falso. Acceso, la funzione non vale più e la riga lo dice; la scelta dell'utente
   * resta salvata e torna quando il flag si rispegne.
   */
  val offFlag: EngineFlag get() = EngineFlag("${FluidLab.RemoteFlagPrefix}$key.off", default = false)

  /**
   * F8.92 · Il flag remoto che **nasconde** la funzione: `experiment.<key>.hidden`. Di serie [hiddenUntilRemote].
   * Nascosta, non c'è nella pagina e non vale; la scelta resta salvata.
   */
  val hiddenFlag: EngineFlag get() = EngineFlag("${FluidLab.RemoteFlagPrefix}$key.hidden", default = hiddenUntilRemote)

  /** F8.92 · Il primo requisito che manca adesso, o nulla se ci sono tutti. */
  fun unmetRequirement(): FluidExperimentRequirement? = requirements.firstOrNull { !it.isMet() }

  override fun equals(other: Any?): Boolean = other is FluidExperiment && other.key == key
  override fun hashCode(): Int = key.hashCode()
  override fun toString(): String = "FluidExperiment($key)"
}

/** Quando vale la scelta di una [FluidExperiment]. */
enum class FluidExperimentApplies {
  /** Subito: chi legge [FluidLab.isEnabled] dopo la scelta vede il valore nuovo. */
  Immediately,

  /**
   * Al prossimo avvio: [FluidLab.isEnabled] resta quello di quando il processo è partito, e la pagina dice «Al prossimo
   * avvio». Per ciò che l'app decide una volta sola: cambiarlo a metà lascerebbe l'app in uno stato misto.
   */
  NextLaunch,
}

/**
 * F8.92 · Un requisito di una [FluidExperiment]: una cosa che il telefono o l'app deve avere perché la funzione possa
 * girare. Il controllo si fa quando il Laboratorio nasce, a ogni cambio e a [FluidLab.refreshRequirements]: dev'essere
 * veloce e senza disco (una proprietà del telefono, un valore già in memoria). Un controllo che lancia vale «manca».
 * Si crea col motivo scritto, `FluidExperimentRequirement(key, "Needs an account") { … }`, o col motivo nelle risorse,
 * `FluidExperimentRequirement(key, R.string.needs_account) { … }` (F8.98).
 *
 * @param key un nome breve per i rapporti («arm64», «account»).
 * @param reason cosa manca, nelle parole dell'utente e **di serie in inglese** («Only on 64-bit ARM phones»): la riga lo dice
 *   sotto il riassunto quando manca.
 * @param reasonItalian la stessa frase in italiano.
 *
 * F8.98 · Un'app in più lingue dà il motivo come risorsa ([reasonRes], il costruttore con un numero al posto della
 * frase): si legge con [reason] che prende un `Context`, e allora [reason] e [reasonItalian] sono vuoti.
 *
 * @param reasonRes la risorsa del motivo; 0: le stringhe.
 */
class FluidExperimentRequirement private constructor(
  val key: String,
  val reason: String,
  val reasonItalian: String?,
  @param:StringRes val reasonRes: Int,
  private val check: () -> Boolean,
) {
  /** Il motivo scritto nel codice, in inglese e, se si vuole, in italiano. */
  constructor(key: String, reason: String, reasonItalian: String? = null, check: () -> Boolean) :
    this(key, reason, reasonItalian, 0, check)

  /** F8.98 · Il motivo nelle risorse dell'app: Android sceglie la lingua. */
  constructor(key: String, @StringRes reasonRes: Int, check: () -> Boolean) : this(key, "", null, reasonRes, check)

  /** Vero se il requisito c'è adesso. */
  fun isMet(): Boolean = runCatching(check).getOrDefault(false)

  /** [reason] nella lingua [language]. */
  fun reason(language: FluidLanguage): String = if (language == FluidLanguage.Italian) reasonItalian ?: reason else reason

  /**
   * F8.98 · Il motivo da mostrare: la risorsa [reasonRes] nella lingua di [context] se c'è, altrimenti le stringhe nella
   * lingua [language].
   */
  fun reason(context: Context, language: FluidLanguage = FluidLanguage.of(context)): String =
    if (reasonRes != 0) context.getString(reasonRes) else reason(language)

  override fun toString(): String = "FluidExperimentRequirement($key)"

  companion object {
    /** Solo sui telefoni ARM a 64 bit (`arm64-v8a` fra le ABI del telefono): una libreria nativa che c'è solo così. */
    val Arm64: FluidExperimentRequirement = arm64()

    /** [Arm64] con le ABI lette da [supportedAbis] (le prove ne passano una lista finta). */
    fun arm64(supportedAbis: () -> List<String> = ::phoneAbis): FluidExperimentRequirement = FluidExperimentRequirement(
      key = "arm64",
      reason = "Only on 64-bit ARM phones",
      reasonItalian = "Solo sui telefoni ARM a 64 bit",
    ) { "arm64-v8a" in supportedAbis() }

    /**
     * F8.98 · [Arm64] col motivo nelle risorse dell'app, per un'app in più lingue (di serie la frase c'è solo in inglese e
     * italiano): `FluidExperimentRequirement.arm64(R.string.soloist_needs_arm64)`.
     */
    fun arm64(@StringRes reasonRes: Int, supportedAbis: () -> List<String> = ::phoneAbis): FluidExperimentRequirement =
      FluidExperimentRequirement("arm64", reasonRes) { "arm64-v8a" in supportedAbis() }

    private fun phoneAbis(): List<String> = Build.SUPPORTED_ABIS?.toList().orEmpty()
  }
}

/**
 * F8.92 · Perché una funzione vale o non vale, a parte la scelta dell'utente. In ordine di forza: una funzione nascosta
 * non si vede, una senza requisiti non si può accendere su questo telefono, una spenta da remoto aspetta il manifest.
 * In nessuno di questi casi la scelta salvata cambia.
 */
enum class FluidExperimentStatus {
  /** Si può accendere e spegnere. */
  Available,

  /** Spenta dal manifest (`experiment.<key>.off`): la riga c'è, spenta, e lo dice. */
  TurnedOffRemotely,

  /** Manca un requisito su questo telefono: la riga c'è, spenta, e dice cosa manca. */
  Unavailable,

  /** Nascosta dal manifest (`experiment.<key>.hidden`) o perché esce nascosta: non c'è nella pagina e non vale. */
  Hidden,
}

/**
 * Lo stato del Laboratorio in un colpo solo, immutabile: la scelta di ogni funzione e quelle che aspettano il prossimo
 * avvio. Si sostituisce intero a ogni cambio (la regola di F7.21: uno stato letto da più fili è un valore intero).
 *
 * @param chosen il valore scelto di ogni funzione della pagina (anche quelle che valgono al prossimo avvio).
 * @param pendingRestart le funzioni la cui scelta è diversa dal valore con cui il processo è partito.
 * @param statuses F8.92 · perché ogni funzione vale o no a parte la scelta ([FluidExperimentStatus]).
 * @param unmet F8.92 · il requisito che manca, per le funzioni [FluidExperimentStatus.Unavailable].
 * @param active F8.92 · le funzioni che valgono adesso: scelte (o di serie accese), disponibili, e per quelle «al prossimo
 *   avvio» col valore di quando il processo è partito. È quello che dice [FluidLab.isEnabled].
 */
class FluidLabState internal constructor(
  val chosen: Map<String, Boolean>,
  val pendingRestart: Set<String>,
  val statuses: Map<String, FluidExperimentStatus> = emptyMap(),
  val unmet: Map<String, FluidExperimentRequirement> = emptyMap(),
  val active: Set<String> = emptySet(),
) {
  /** Il valore scelto della funzione [key] (falso per una chiave che non c'è). */
  fun isChosen(key: String): Boolean = chosen[key] == true

  /** F8.92 · Lo stato della funzione [key]: [FluidExperimentStatus.Available] per una chiave che non c'è. */
  fun status(key: String): FluidExperimentStatus = statuses[key] ?: FluidExperimentStatus.Available

  /** F8.92 · Vero se la funzione [key] vale adesso (vedi [active]). */
  fun isActive(key: String): Boolean = key in active

  /**
   * Quante funzioni sono accese, contando la scelta e non il valore in uso. F8.92: solo quelle disponibili (una funzione
   * spenta da remoto, nascosta o senza requisiti non si conta, anche se la scelta resta).
   */
  val enabledCount: Int get() = chosen.count { (key, on) -> on && status(key) == FluidExperimentStatus.Available }
}

/**
 * Dove si ricorda la scelta dell'utente. Di serie le `SharedPreferences` dell'app in un file suo ([FluidLab.create]);
 * [inMemory] per le prove. La lettura è sincrona di proposito: una funzione può decidere il primo fotogramma.
 */
interface FluidLabStore {
  /** Le scelte salvate: chiave → acceso. Una chiave assente vuol dire «nessuna scelta». */
  fun readAll(): Map<String, Boolean>

  /** Salva la scelta di [key]; nulla la cancella (torna al valore di serie). */
  fun write(key: String, enabled: Boolean?)

  /** Cancella tutte le scelte. */
  fun clear()

  companion object {
    /** Una memoria che dura quanto l'oggetto: per le prove. */
    fun inMemory(initial: Map<String, Boolean> = emptyMap()): FluidLabStore = InMemoryLabStore(initial)

    /**
     * Le `SharedPreferences` [preferences], anche quelle dell'app: si scrive con `apply()`, quindi senza aspettare il
     * disco. Le scelte stanno sotto le chiavi `fluid-lab.<nome>` e il Laboratorio non legge, non toglie e
     * non svuota le altre (R3: prima, nelle preferenze dell'app, la nascita del Laboratorio toglieva ogni booleano che non
     * conosceva e «Ripristina tutto» svuotava il file intero). Il file tutto suo di [FluidLab.create] resta senza prefisso.
     */
    fun preferences(preferences: SharedPreferences): FluidLabStore = PreferencesLabStore(preferences, LabKeyPrefix)
  }
}

/** Il prefisso delle chiavi del Laboratorio in preferenze che non sono solo sue ([FluidLabStore.preferences]). */
private const val LabKeyPrefix: String = "fluid-lab."

/**
 * Il Laboratorio di un'app: le [experiments] che l'utente può accendere, con la sua scelta ricordata (F8.24).
 *
 * Se ne fa **uno per processo** (nell'`Application`, o pigro in un oggetto dell'app) e lo si passa alla pagina
 * `FluidLabPage` di `engine-ui` e a chi legge. Le funzioni scadute ([FluidExperiment.expires]) non ci sono più: né nella
 * pagina né in [isEnabled], che per loro dà il valore di serie. La scadenza si guarda a ogni lettura col giorno di
 * [today] (di serie quello del telefono): una prova che finisce mentre l'app resta aperta torna di serie subito, non al
 * prossimo avvio (R3). La pagina la toglie quando si riapre.
 *
 * Il codice dell'app chiede `lab.isEnabled(NuovoEditor)`; la lettura è un accesso a una mappa, senza disco (il giorno si
 * chiede solo per le funzioni che hanno una scadenza).
 *
 * @param today il giorno di adesso, chiesto a ogni lettura: per le prove un giorno che si sposta.
 */
class FluidLab(
  experiments: List<FluidExperiment>,
  private val store: FluidLabStore,
  private val today: () -> LocalDate = LocalDate::now,
) {
  /** Il Laboratorio di un giorno fisso [today]: la scadenza si guarda sempre su quel giorno (le prove di prima). */
  constructor(experiments: List<FluidExperiment>, store: FluidLabStore, today: LocalDate) : this(experiments, store, { today })

  // Le funzioni vive alla nascita: quelle gia' scadute non ci sono proprio, come prima.
  private val started: List<FluidExperiment> = today().let { day -> experiments.filterNot { it.isExpired(day) }.distinctBy { it.key } }

  private val anyExpiry: Boolean = started.any { it.expires != null }

  /** Le funzioni della pagina, nell'ordine dato, senza quelle scadute oggi. */
  val experiments: List<FluidExperiment> get() = if (anyExpiry) started.filter(::isAlive) else started

  private val all: Map<String, FluidExperiment> = started.associateBy { it.key }

  /** Vero se la prova [experiment] non e' finita oggi. */
  private fun isAlive(experiment: FluidExperiment): Boolean = experiment.expires == null || !experiment.isExpired(today())

  /** La funzione di nome [key], se c'e' e non e' scaduta oggi. */
  private fun live(key: String): FluidExperiment? = all[key]?.takeIf(::isAlive)

  // F8.92 · I cambi (scelta, manifest, requisiti) arrivano da fili diversi: uno alla volta, e lo stato si sostituisce intero.
  private val lock = Any()

  // F8.92 · L'ultimo manifest passato ad [applyRemote]; prima, quello vuoto: ogni flag vale il suo default (le funzioni
  // valgono, quelle che escono nascoste restano nascoste).
  @Volatile
  private var remote: EngineConfig = EngineConfig.Fallback

  // Il valore con cui il processo è partito: quello che leggono le funzioni «al prossimo avvio».
  private val atLaunch: Map<String, Boolean>

  private val mutableState: MutableStateFlow<FluidLabState>

  init {
    val saved = store.readAll()
    // Le scelte di funzioni che non ci sono più si dimenticano: un nome tolto e poi riusato non deve trovarsi acceso.
    saved.keys.filter { it !in all }.forEach { store.write(it, null) }
    val chosen = started.associate { it.key to (saved[it.key] ?: it.defaultEnabled) }
    atLaunch = chosen
    mutableState = MutableStateFlow(stateOf(chosen, emptySet()))
  }

  /** Lo stato da osservare (la pagina, la riga delle impostazioni). */
  val state: StateFlow<FluidLabState> = mutableState.asStateFlow()

  /** La funzione [key], o nulla se non c'è (o è scaduta). */
  fun experiment(key: String): FluidExperiment? = live(key)

  /**
   * Vero se la funzione è accesa **ora**. Per una funzione [FluidExperimentApplies.NextLaunch] è il valore di quando il
   * processo è partito. Una funzione che il Laboratorio non conosce (o scaduta) dà il suo valore di serie.
   *
   * F8.92 · Una funzione spenta da remoto, nascosta o senza un requisito ([FluidExperimentStatus]) è spenta, anche «al
   * prossimo avvio»: il kill switch vale subito. La scelta salvata non cambia.
   */
  fun isEnabled(experiment: FluidExperiment): Boolean {
    val known = live(experiment.key) ?: return experiment.defaultEnabled
    return mutableState.value.isActive(known.key)
  }

  /** [isEnabled] per nome: falso per un nome che non c'è. */
  fun isEnabled(key: String): Boolean = live(key)?.let(::isEnabled) ?: false

  /**
   * F8.92 · [isEnabled] come flusso: il valore subito (è uno `StateFlow` sotto) e poi solo quando cambia, per la scelta
   * dell'utente, per il manifest o per un requisito. Per un ViewModel o una schermata che reagisce; per il primo
   * fotogramma basta [isEnabled], che non aspetta niente.
   */
  fun enabled(experiment: FluidExperiment): Flow<Boolean> =
    state.map { isEnabled(experiment) }.distinctUntilChanged()

  /** F8.92 · Lo stato di [experiment] adesso ([FluidExperimentStatus.Available] per una funzione che non c'è). */
  fun status(experiment: FluidExperiment): FluidExperimentStatus = mutableState.value.status(experiment.key)

  /** F8.92 · Le funzioni della pagina che si vedono adesso: [experiments] senza quelle nascoste dal manifest. */
  fun visibleExperiments(): List<FluidExperiment> {
    val current = mutableState.value
    return experiments.filter { current.status(it.key) != FluidExperimentStatus.Hidden }
  }

  /**
   * Accende o spegne la funzione [experiment]. Una scelta uguale al valore di serie non resta scritta.
   *
   * F8.92 · Una funzione che non è [FluidExperimentStatus.Available] (spenta da remoto, nascosta, senza requisiti) non si
   * accende: la richiesta non fa niente. Spegnerla si può sempre.
   */
  fun setEnabled(experiment: FluidExperiment, enabled: Boolean) {
    synchronized(lock) {
      val known = live(experiment.key) ?: return
      val current = mutableState.value
      if (enabled && current.status(known.key) != FluidExperimentStatus.Available) return
      if (current.chosen[known.key] == enabled) return
      store.write(known.key, if (enabled == known.defaultEnabled) null else enabled)
      publish(current.chosen + (known.key to enabled))
    }
  }

  /** Riporta tutte le funzioni al valore di serie, come «Ripristina tutto» di Safari. */
  fun resetAll() {
    synchronized(lock) {
      store.clear()
      publish(started.associate { it.key to it.defaultEnabled })
    }
  }

  /**
   * F8.92 · Il manifest di `engine-config` per questa app: i flag `experiment.<key>.off` e `experiment.<key>.hidden`
   * spengono o nascondono le funzioni, gli altri non contano. **Non tocca le scelte salvate**: quando il flag torna come
   * prima, la funzione torna com'era. Di solito non si chiama a mano: `lab.followRemoteConfig(remoteConfig, scope)` di
   * `engine-config` lo chiama a ogni manifest, a partire da quello in cache.
   */
  fun applyRemote(config: EngineConfig) {
    synchronized(lock) {
      remote = config
      publish(mutableState.value.chosen)
    }
  }

  /**
   * F8.92 · Rilegge i requisiti ([FluidExperiment.requirements]) e aggiorna lo stato: per un requisito che cambia mentre
   * l'app è aperta («solo con un account»: l'utente entra o esce). Quelli fissi del telefono (arm64) non lo chiedono.
   */
  fun refreshRequirements() {
    synchronized(lock) { publish(mutableState.value.chosen) }
  }

  /** Le funzioni accese ora (per una segnalazione: «Funzioni in prova accese: …»). */
  fun enabledExperiments(): List<FluidExperiment> = experiments.filter(::isEnabled)

  /**
   * F8.92 · Le chiavi delle funzioni accese ora, per un rapporto della diagnostica o una segnalazione: sono stabili e non
   * cambiano con la lingua. Vuoto se non c'è niente acceso.
   */
  fun enabledKeys(): List<String> = enabledExperiments().map { it.key }

  private fun publish(chosen: Map<String, Boolean>) {
    val pending = experiments
      .filter { it.applies == FluidExperimentApplies.NextLaunch && chosen[it.key] != atLaunch[it.key] }
      .map { it.key }
      .toSet()
    mutableState.value = stateOf(chosen, pending)
  }

  /** F8.92 · Lo stato intero: le scelte, e per ogni funzione il suo stato rispetto al manifest e ai requisiti. */
  private fun stateOf(chosen: Map<String, Boolean>, pending: Set<String>): FluidLabState {
    val config = remote
    val statuses = HashMap<String, FluidExperimentStatus>(started.size)
    val unmet = HashMap<String, FluidExperimentRequirement>()
    val active = HashSet<String>()
    for (experiment in started) {
      val missing = experiment.unmetRequirement()
      if (missing != null) unmet[experiment.key] = missing
      val status = when {
        config.isEnabled(experiment.hiddenFlag) -> FluidExperimentStatus.Hidden
        missing != null -> FluidExperimentStatus.Unavailable
        config.isEnabled(experiment.offFlag) -> FluidExperimentStatus.TurnedOffRemotely
        else -> FluidExperimentStatus.Available
      }
      if (status != FluidExperimentStatus.Available) statuses[experiment.key] = status
      val wanted = if (experiment.applies == FluidExperimentApplies.NextLaunch) atLaunch[experiment.key] else chosen[experiment.key]
      if (status == FluidExperimentStatus.Available && (wanted ?: experiment.defaultEnabled)) active += experiment.key
    }
    return FluidLabState(chosen, pending, statuses, unmet, active)
  }

  companion object {
    /** Il file delle `SharedPreferences` di [create], a parte da quelli dell'app. */
    const val DefaultFileName: String = "fluid-lab"

    /**
     * F8.92 · Il prefisso dei flag remoti delle funzioni: `experiment.<key>.off` e `experiment.<key>.hidden` nei `flags` del
     * manifest (anche negli `overrides` di un'app).
     */
    const val RemoteFlagPrefix: String = "experiment."

    private val KeyPattern = Regex("^[a-z0-9][a-z0-9._-]{0,47}$")

    /** Vero se [key] è un nome di funzione valido. */
    fun isValidKey(key: String): Boolean = KeyPattern.matches(key)

    /**
     * Il Laboratorio con la memoria nelle `SharedPreferences` dell'app (il file [fileName], escluso dal backup solo se
     * l'app lo esclude). La lettura del file avviene qui, una volta: crealo nell'`Application` o al primo uso.
     *
     * @param deviceProtected R38 · K-08 E3: vero per tenere le scelte nella **memoria protetta dal dispositivo**
     *   (`createDeviceProtectedStorageContext()` dell'app), che c'è anche prima del primo sblocco dopo l'accensione: per
     *   un componente in Direct Boot (una tastiera). Falso (di serie, come prima) le preferenze normali dell'app, che
     *   prima del primo sblocco **non ci sono**: `create` lancia `IllegalStateException`. Il contesto passato può essere
     *   qualunque: si guarda sempre quello dell'app, e da lì la sua memoria protetta. Le scelte già salvate nell'altra
     *   memoria non si spostano da sole (`Context.moveSharedPreferencesFrom`, dopo lo sblocco, se servono).
     */
    fun create(
      context: Context,
      experiments: List<FluidExperiment>,
      fileName: String = DefaultFileName,
      deviceProtected: Boolean = false,
    ): FluidLab {
      val app = context.applicationContext ?: context
      val storage = if (deviceProtected) app.createDeviceProtectedStorageContext() else app
      return FluidLab(experiments, PreferencesLabStore(storage.getSharedPreferences(fileName, Context.MODE_PRIVATE), prefix = ""))
    }

    /** La firma di prima della R38, per i binari già compilati: è [create] nella memoria normale dell'app. */
    @Deprecated("La firma di prima della R38 (K-08), per i binari già compilati: usa create con deviceProtected", level = DeprecationLevel.HIDDEN)
    fun create(context: Context, experiments: List<FluidExperiment>, fileName: String = DefaultFileName): FluidLab =
      create(context, experiments, fileName, deviceProtected = false)
  }
}

private class InMemoryLabStore(initial: Map<String, Boolean>) : FluidLabStore {
  private val values = java.util.concurrent.ConcurrentHashMap(initial)
  override fun readAll(): Map<String, Boolean> = HashMap(values)
  override fun write(key: String, enabled: Boolean?) {
    if (enabled == null) values.remove(key) else values[key] = enabled
  }
  override fun clear() = values.clear()
}

/**
 * Le scelte in `SharedPreferences`, sotto le chiavi che cominciano con [prefix]: vuoto solo per il file tutto del
 * Laboratorio ([FluidLab.create]), dove ogni booleano e' una scelta.
 */
private class PreferencesLabStore(private val preferences: SharedPreferences, private val prefix: String) : FluidLabStore {
  override fun readAll(): Map<String, Boolean> =
    preferences.all.mapNotNull { (key, value) ->
      if (!key.startsWith(prefix)) null else (value as? Boolean)?.let { key.substring(prefix.length) to it }
    }.toMap()

  override fun write(key: String, enabled: Boolean?) {
    preferences.edit().apply { if (enabled == null) remove(prefix + key) else putBoolean(prefix + key, enabled) }.apply()
  }

  override fun clear() {
    if (prefix.isEmpty()) {
      preferences.edit().clear().apply()
    } else {
      val ours = preferences.all.keys.filter { it.startsWith(prefix) }
      preferences.edit().apply { ours.forEach { remove(it) } }.apply()
    }
  }
}
