package dev.antigravity.fluidengine.feedback

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Immutable
import dev.antigravity.fluidengine.diagnostics.FluidPrivacyScrubber
import dev.antigravity.fluidengine.diagnostics.FluidReportSectionResult
import dev.antigravity.fluidengine.diagnostics.FluidReportSectionStatus
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.lab.FluidLab
import java.io.File
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date
import java.util.Locale

// F8.24 · «Segnala un problema»: la parte senza interfaccia. Cosa si raccoglie (l'app, il telefono, le funzioni in prova,
// gli ultimi crash, gli ultimi eventi del registro coi dati personali tolti), il testo che parte e l'indirizzo della issue
// precompilata. Tutto qui è puro o quasi, e si prova sul computer: la regola della scheda è che parte solo quello che
// l'utente ha visto.

/**
 * Dove si apre una issue su GitHub: `https://github.com/[owner]/[repo]/issues/new`. [template] è il nome di un modello
 * della repo (`.github/ISSUE_TEMPLATE/segnalazione.md`): un modello mette da sé le etichette anche a chi non può
 * metterle, mentre [labels] nell'indirizzo valgono solo per chi può già etichettare la repo (documentazione di GitHub,
 * «Creating an issue from a URL query»).
 */
@Immutable
class FluidFeedbackGitHub(
  val owner: String,
  val repo: String,
  val template: String? = null,
  val labels: List<String> = emptyList(),
) {
  init {
    require(NamePattern.matches(owner) && NamePattern.matches(repo)) { "Repo GitHub non valida: $owner/$repo" }
  }

  /** La pagina della repo. */
  val repoUrl: String get() = "https://github.com/$owner/$repo"

  private companion object {
    val NamePattern = Regex("^[A-Za-z0-9_.-]{1,100}$")
  }
}

/**
 * Come si comporta «Segnala un problema» in un'app.
 *
 * @param appName il nome dell'app nel foglio e nel file.
 * @param github la repo dove aprire la issue; nulla per non offrire GitHub (resta il file).
 * @param logLines quanti eventi del registro si allegano al massimo (gli ultimi).
 * @param crashes quanti crash e chiusure recenti si allegano al massimo, presi dalla coda della diagnostica.
 */
@Immutable
class FluidFeedbackConfig(
  val appName: String,
  val github: FluidFeedbackGitHub? = null,
  val logLines: Int = 40,
  val crashes: Int = 3,
)

/**
 * Cosa sta scrivendo l'utente: la frase, lo screenshot segnato (un file dell'app) e cosa allegare. Un valore intero:
 * il foglio lo sostituisce a ogni cambio, sul thread principale.
 *
 * @param credit come vuole essere ringraziato (un nome o `@utente` di GitHub); vuoto per nessuno.
 * @param excludedSections F8.94 · le chiavi delle sezioni dell'app che l'utente ha spento in «Cosa parte»: la loro funzione
 *   non si chiama e il testo non parte.
 */
@Immutable
data class FluidFeedbackDraft(
  val description: String = "",
  val screenshot: File? = null,
  val includeScreenshot: Boolean = true,
  val includeDevice: Boolean = true,
  val includeExperiments: Boolean = true,
  val includeCrashes: Boolean = true,
  val includeLog: Boolean = true,
  val credit: String = "",
  val excludedSections: Set<String> = emptySet(),
) {
  /** F8.94 · Vero se la sezione [key] dell'app parte (di serie tutte). */
  fun includesSection(key: String): Boolean = key !in excludedSections

  /** Vero se c'è qualcosa da mandare: una frase o uno screenshot. */
  val canSend: Boolean get() = description.isNotBlank() || (screenshot != null && includeScreenshot)

  /** Lo screenshot che parte davvero (nullo se tolto o spento). */
  val attachedScreenshot: File? get() = screenshot?.takeIf { includeScreenshot && it.exists() }
}

/**
 * Le informazioni che una segnalazione può allegare, raccolte quando il foglio si apre ([collect]). Niente di nascosto:
 * il foglio le mostra tutte, e parte solo ciò che l'utente lascia acceso.
 *
 * F8.94 · Le sezioni dell'app ([appSections]) sono l'eccezione: all'apertura c'è solo il nome, e il testo si chiede quando
 * l'utente manda ([collectAppSections]), già filtrato e tagliato.
 */
@Immutable
class FluidFeedbackInfo(
  val appName: String,
  val appId: String,
  val appVersion: String,
  val versionCode: Long,
  val buildType: String,
  val engineVersion: String,
  val device: String,
  val android: String,
  val language: String,
  val screen: String,
  val appearance: String,
  val experiments: List<String>,
  val crashes: List<String>,
  val log: List<String>,
  val createdAtMillis: Long,
  val appSections: List<FluidReportSectionResult> = emptyList(),
  /**
   * F8.98 · Le chiavi delle funzioni di [experiments], nello stesso ordine. [experiments] sono i nomi nella lingua
   * dell'utente (che il foglio mostra); nel file e nella issue ogni nome porta la sua chiave, che non cambia con la lingua.
   */
  val experimentKeys: List<String> = emptyList(),
  /**
   * F8.98 · Il tema e la misura del testo di chi segnala, per scrivere la riga «Aspetto» con le parole di chi la legge
   * ([FluidFeedbackLabels.appearanceValue]). Nullo: vale [appearance] com'è. Nel JSON resta sempre [appearance].
   */
  val appearanceDark: Boolean? = null,
  val appearanceTextPercent: Int = 100,
) {
  /** F8.98 · Le righe delle funzioni accese per chi legge il rapporto: il nome e, se c'è, la chiave ([mark] la incornicia). */
  internal fun experimentLines(mark: String = ""): List<String> =
    if (experimentKeys.size != experiments.size) experiments
    else experiments.mapIndexed { index, title -> "$title ($mark${experimentKeys[index]}$mark)" }

  /**
   * F8.94 · Le stesse informazioni col testo delle sezioni dell'app che [draft] manda: le funzioni registrate si chiamano
   * **adesso**, quindi si chiama solo quando l'utente manda. [FluidFeedbackFile.writeToFile] lo fa da sé; per la issue lo
   * si chiama prima di [FluidFeedbackText.issueUrl]. Senza sezioni da chiedere torna questa stessa, senza aspettare.
   * Una sezione tolta dal registro nel frattempo non c'è più; una già chiesta non si richiede.
   */
  suspend fun collectAppSections(
    draft: FluidFeedbackDraft,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
  ): FluidFeedbackInfo {
    val wanted = appSections.filter { it.status == FluidReportSectionStatus.Pending && draft.includesSection(it.key) }
    if (wanted.isEmpty()) return this
    val collected = FluidReportSections.collect(wanted.map { it.key }, cutNote = labels.appSectionCut).associateBy { it.key }
    return copyWith(
      appSections.mapNotNull { section ->
        if (section !in wanted) return@mapNotNull section
        // Il nome resta quello che il foglio ha mostrato.
        collected[section.key]?.let { FluidReportSectionResult(it.key, section.title, it.status, it.text, it.originalLength, it.error) }
      },
    )
  }

  private fun copyWith(sections: List<FluidReportSectionResult>) = FluidFeedbackInfo(
    appName, appId, appVersion, versionCode, buildType, engineVersion, device, android, language, screen, appearance,
    experiments, crashes, log, createdAtMillis, sections, experimentKeys, appearanceDark, appearanceTextPercent,
  )

  /** Le righe «etichetta — valore» dell'app e del telefono, nell'ordine in cui si leggono. */
  fun deviceRows(labels: FluidFeedbackLabels): List<Pair<String, String>> = listOf(
    labels.rowApp to "$appName $appVersion ($versionCode)" + if (buildType != "release") " · $buildType" else "",
    labels.rowEngine to engineVersion,
    labels.rowDevice to device,
    labels.rowAndroid to android,
    labels.rowLanguage to language,
    labels.rowScreen to screen,
    labels.rowAppearance to (appearanceDark?.let { labels.appearanceValue(it, appearanceTextPercent) } ?: appearance),
  )

  companion object {
    /**
     * Raccoglie le informazioni adesso. Legge la coda della diagnostica (se c'è): da un filo in sottofondo. Il registro
     * esce già coi dati personali tolti (`FluidLog.export`); i crash portano solo il tipo e il primo passaggio del
     * codice dell'app.
     *
     * F8.69 · Senza `engine-diagnostics` nel build dell'app ([FluidFeedbackModules.hasDiagnostics] falso) non ci sono né la
     * coda né il registro: `crashes` e `log` restano vuoti, e [diagnostics] può essere solo `null`.
     */
    fun collect(
      context: Context,
      config: FluidFeedbackConfig,
      lab: FluidLab? = null,
      diagnostics: FluidFeedbackDiagnostics? = feedbackDefaultDiagnostics(),
      now: Long = System.currentTimeMillis(),
      locale: Locale = Locale.getDefault(),
    ): FluidFeedbackInfo {
      val app = context.applicationContext
      val info = runCatching { app.packageManager.getPackageInfo(app.packageName, 0) }.getOrNull()
      val code = if (info == null) 0L else if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
      val debuggable = (app.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
      val configuration = app.resources.configuration
      val metrics = app.resources.displayMetrics
      val dark = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
      val textPercent = Math.round(configuration.fontScale * 100)
      // F8.53: il valore della riga «Aspetto» nella lingua delle parole di serie (quella delle risorse dell'app).
      val words = FluidLanguage.of(app)
      val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
      val crashes = feedbackCrashLines(diagnostics, config.crashes.coerceAtLeast(0), format)
      val enabled = lab?.enabledExperiments().orEmpty()
      return FluidFeedbackInfo(
        appName = config.appName,
        appId = app.packageName,
        appVersion = info?.versionName.orEmpty(),
        versionCode = code,
        buildType = if (debuggable) "debug" else "release",
        engineVersion = dev.antigravity.fluidengine.foundation.EngineBuild.VERSION,
        device = listOf(Build.MANUFACTURER.orEmpty().replaceFirstChar { it.titlecase(locale) }, Build.MODEL.orEmpty())
          .filter { it.isNotBlank() }.joinToString(" "),
        android = "${Build.VERSION.RELEASE.orEmpty()} (API ${Build.VERSION.SDK_INT})",
        language = locale.toLanguageTag(),
        screen = "${metrics.widthPixels} × ${metrics.heightPixels} px · ${metrics.densityDpi} dpi",
        appearance = (if (dark) words.pick("scuro", "dark") else words.pick("chiaro", "light")) +
          words.pick(" · testo ", " · text ") + "$textPercent%",
        // F8.92: il nome nella lingua delle parole (l'inglese di serie, l'italiano su un telefono italiano). F8.98: quello
        // delle risorse dell'app, se la funzione le ha, nella lingua di chi segnala; la chiave va a parte.
        experiments = enabled.map { it.title(context, words) },
        experimentKeys = enabled.map { it.key },
        crashes = crashes.map(FluidPrivacyScrubber::scrub),
        log = feedbackLogLines(config.logLines),
        createdAtMillis = now,
        // F8.94: solo i nomi. Le funzioni si chiamano all'invio, non qui.
        // F8.98: il nome nelle risorse dell'app (`titleRes`), se la sezione lo ha.
        appSections = FluidReportSections.sections().map {
          FluidReportSectionResult(it.key, it.title(context, words), FluidReportSectionStatus.Pending)
        },
        appearanceDark = dark,
        appearanceTextPercent = textPercent,
      )
    }
  }
}

/**
 * Il testo di una segnalazione (F8.24): lo stesso per il file e per la issue, così quello che si vede nel foglio è
 * quello che parte. Le sezioni spente non ci sono.
 */
object FluidFeedbackText {
  /** La lunghezza massima dell'indirizzo della issue: GitHub rifiuta gli indirizzi troppo lunghi (a occhio, 8 kB). */
  const val MaxIssueUrlLength: Int = 7_500

  /**
   * Il titolo della issue: la prima riga della frase, al massimo 80 caratteri, dopo l'app e la versione (R3: la
   * versione solo con «L'app e il telefono» acceso).
   */
  fun title(
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
  ): String {
    val first = FluidPrivacyScrubber.scrub(draft.description.trim().lineSequence().firstOrNull().orEmpty())
    val summary = if (first.length > 80) first.take(79).trimEnd() + "…" else first
    val app = if (draft.includeDevice) "${info.appName} ${info.appVersion}" else info.appName
    return "[$app] " + summary.ifBlank { labels.untitled }
  }

  /**
   * Il corpo della issue in Markdown: «Cosa non va», l'app e il telefono in una tabella, le funzioni in prova, gli
   * ultimi crash, gli ultimi [logLimit] eventi in un blocco richiudibile, dove allegare lo screenshot ([screenshotName])
   * e i ringraziamenti. La frase dell'utente passa dal filtro dei dati personali: la issue è pubblica.
   *
   * F8.94 · Dopo gli eventi, un blocco richiudibile per ogni sezione dell'app che la bozza manda: il testo (al massimo
   * gli ultimi [sectionLimit] caratteri di ognuna), o la frase che dice perché non c'è. Una sezione non ancora chiesta
   * (l'anteprima del foglio) dice che il testo si prende all'invio.
   */
  fun issueBody(
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
    screenshotName: String? = null,
    logLimit: Int = info.log.size,
    crashLimit: Int = info.crashes.size,
    sectionLimit: Int = Int.MAX_VALUE,
  ): String = buildString {
    appendLine("### ${labels.whatsWrong}")
    appendLine(FluidPrivacyScrubber.scrub(draft.description.trim()).ifBlank { labels.noDescription })
    if (draft.includeDevice) {
      appendLine()
      appendLine("### ${labels.where}")
      appendLine("| | |")
      appendLine("|---|---|")
      info.deviceRows(labels).forEach { (label, value) -> appendLine("| $label | ${value.replace("|", "/")} |") }
    }
    if (draft.includeExperiments && info.experiments.isNotEmpty()) {
      appendLine()
      appendLine("### ${labels.experiments}")
      info.experimentLines(mark = "`").forEach { appendLine("- $it") }
    }
    if (draft.includeCrashes && info.crashes.isNotEmpty() && crashLimit > 0) {
      appendLine()
      appendLine("### ${labels.crashes}")
      info.crashes.takeLast(crashLimit).forEach { appendLine("- `$it`") }
    }
    if (draft.attachedScreenshot != null && screenshotName != null) {
      appendLine()
      appendLine("### ${labels.screenshot}")
      appendLine(labels.issueScreenshotHint(screenshotName))
    }
    if (draft.includeLog && info.log.isNotEmpty() && logLimit > 0) {
      val lines = info.log.takeLast(logLimit)
      appendLine()
      appendLine("<details><summary>${labels.logSummary(lines.size)}</summary>")
      appendLine()
      appendLine("```")
      lines.forEach { appendLine(it.replace("```", "'''")) }
      appendLine("```")
      appendLine("</details>")
    }
    for (section in info.appSections) {
      if (!draft.includesSection(section.key)) continue
      appendLine()
      appendLine("<details><summary>${section.title.replace('<', '‹').replace('>', '›')}</summary>")
      appendLine()
      if (section.hasText) {
        val text = ending(section.text, sectionLimit)
        if (text.isNotEmpty()) {
          appendLine("```")
          appendLine(text.replace("```", "'''"))
          appendLine("```")
        }
        if (text.length < section.text.length) appendLine(if (text.isEmpty()) labels.appSectionNotInIssue else labels.appSectionEndOnly)
      } else {
        appendLine(section.note(labels))
      }
      appendLine("</details>")
    }
    appendLine()
    appendLine("---")
    append(labels.issueCredit(FluidPrivacyScrubber.scrub(draft.credit.trim()), info.appName))
  }

  /** Gli ultimi [max] caratteri di [text], da inizio riga. */
  private fun ending(text: String, max: Int): String {
    if (text.length <= max) return text
    if (max <= 0) return ""
    val start = text.length - max
    val newline = text.indexOf('\n', start - 1)
    if (newline >= 0 && newline < text.lastIndex) return text.substring(newline + 1)
    return text.substring(if (text[start].isLowSurrogate()) start + 1 else start)
  }

  /**
   * L'indirizzo della pagina «nuova issue» di [github] con titolo e corpo già scritti. Se è troppo lungo per GitHub si
   * accorcia togliendo prima gli eventi più vecchi, poi (F8.94) l'inizio delle sezioni dell'app, poi i crash, poi la coda
   * della frase: non si taglia mai a metà di un carattere codificato. Le sezioni vanno prima chieste con
   * [FluidFeedbackInfo.collectAppSections].
   */
  fun issueUrl(
    draft: FluidFeedbackDraft,
    info: FluidFeedbackInfo,
    github: FluidFeedbackGitHub,
    labels: FluidFeedbackLabels = FluidFeedbackLabels.of(FluidLanguage.current),
    screenshotName: String? = null,
    maxLength: Int = MaxIssueUrlLength,
  ): String {
    val title = title(draft, info, labels)
    var logs = info.log.size
    var crashes = info.crashes.size
    var sections = info.appSections.maxOfOrNull { it.text.length } ?: 0
    var description = draft.description
    while (true) {
      val body = issueBody(draft.copy(description = description), info, labels, screenshotName, logs, crashes, sections)
      val url = buildIssueUrl(github, title, body)
      if (url.length <= maxLength) return url
      when {
        logs > 0 -> logs = (logs - maxOf(1, logs / 4)).coerceAtLeast(0)
        sections > 0 -> sections = if (sections > 400) sections * 3 / 4 else 0
        crashes > 0 -> crashes--
        description.length > 200 -> description = description.take(description.length * 3 / 4).trimEnd() + "…"
        else -> return buildIssueUrl(github, title, issueBody(draft.copy(description = description.take(200)), info, labels, null, 0, 0, 0))
      }
    }
  }

  private fun buildIssueUrl(github: FluidFeedbackGitHub, title: String, body: String): String = buildString {
    append(github.repoUrl).append("/issues/new?")
    append("title=").append(encode(title))
    append("&body=").append(encode(body))
    github.template?.let { append("&template=").append(encode(it)) }
    if (github.labels.isNotEmpty()) append("&labels=").append(encode(github.labels.joinToString(",")))
  }

  /** La codifica dei parametri: UTF-8, lo spazio come `%20` (il `+` di URLEncoder in una issue diventa un più). */
  internal fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

  /** Il nome di un file della segnalazione: `Segnalazione-pampa-notes-20261126-1403.zip`. */
  fun fileName(info: FluidFeedbackInfo, extension: String): String {
    val slug = info.appName.lowercase(Locale.ROOT).map { c -> if (c.isLetterOrDigit() && c.code < 128) c else '-' }
      .joinToString("").replace(Regex("-+"), "-").trim('-').ifBlank { "app" }
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date(info.createdAtMillis))
    return "Segnalazione-$slug-$stamp.$extension"
  }
}

/**
 * F8.98 · Il titolo di una parte, in maiuscolo. Le parole di serie dell'engine salgono come sempre; quelle dell'app con la
 * loro [locale], perché in turco «i» diventa «İ».
 */
internal fun feedbackCaps(text: String, locale: Locale): String =
  text.uppercase(if (text in EngineHeadings) Locale.ROOT else locale)

/** Le parole di serie (italiane e inglesi) che si scrivono in maiuscolo. */
private val EngineHeadings: Set<String> by lazy {
  FluidLanguage.entries.flatMap { language ->
    val words = FluidFeedbackLabels.of(language)
    listOf(words.screenshot, words.sends, words.whatsWrong, words.where, words.experiments, words.crashes, words.readmeContents)
  }.toSet()
}

/** F8.94 · Vero se la sezione ha un testo da mandare. */
internal val FluidReportSectionResult.hasText: Boolean
  get() = status == FluidReportSectionStatus.Collected || status == FluidReportSectionStatus.Cut

/** F8.94 · Il testo della sezione, o la frase che dice perché non c'è (o che arriva all'invio). */
internal fun FluidReportSectionResult.note(labels: FluidFeedbackLabels): String = when (status) {
  FluidReportSectionStatus.Pending -> labels.appSectionPending(FluidReportSections.MaxSectionChars)
  FluidReportSectionStatus.Collected, FluidReportSectionStatus.Cut -> text
  FluidReportSectionStatus.Empty -> labels.appSectionEmpty
  FluidReportSectionStatus.TimedOut -> labels.appSectionTimedOut((FluidReportSections.TimeoutMillis / 1_000).toInt())
  FluidReportSectionStatus.Failed -> labels.appSectionFailed(error.orEmpty())
}
