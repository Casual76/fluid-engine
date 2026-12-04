package dev.antigravity.fluidengine.feedback

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.fluidLanguage
import java.util.Locale

/**
 * Le parole di «Segnala un problema» (F8.24). Di serie (F8.53) seguono la lingua del telefono: italiano se è italiano,
 * altrimenti inglese ([of]). `FluidFeedbackLabels()` resta l'italiano, [english] l'inglese e il punto di partenza per
 * un'app tradotta. Le frasi con un pezzo variabile sono funzioni.
 *
 * Un'app in più lingue le dà dalle sue risorse (F8.98): [FluidFeedbackLabelResources] e [fluidFeedbackLabels].
 */
@Immutable
data class FluidFeedbackLabels(
  val title: String = "Segnala un problema",
  val rowSubtitle: String = "Uno screenshot e due righe: arrivano allo sviluppatore",
  val close: String = "Chiudi",
  val whatsWrong: String = "Cosa non va?",
  val whatsWrongPlaceholder: String = "Cosa stavi facendo, cosa ti aspettavi, cosa è successo",
  val noDescription: String = "(nessuna descrizione)",
  val untitled: String = "Segnalazione",
  val screenshot: String = "Screenshot",
  /** R4 (scelta B di Alessio): etichette corte, perché i due tasti affiancati stiano su una riga anche a 360 dp. */
  val capturePage: String = "Cattura",
  val pickPhoto: String = "Dalle foto",
  val markAgain: String = "Segna",
  val removeScreenshot: String = "Togli",
  val screenshotDescription: String = "Lo screenshot della segnalazione",
  val screenshotWarning: String = "Lo screenshot può mostrare dati tuoi: coprili col pennarello prima di mandarlo.",
  val captureHint: String = "Vai alla pagina col problema, poi tocca qui",
  val captureAction: String = "Cattura",
  val captureCancel: String = "Annulla",
  val markTitle: String = "Segna il problema",
  val sends: String = "Cosa parte",
  val sendsScreenshot: String = "Lo screenshot",
  val sendsDevice: String = "L'app e il telefono",
  val sendsExperiments: (Int) -> String = { n -> if (n == 1) "1 funzione in prova accesa" else "$n funzioni in prova accese" },
  val sendsCrashes: (Int) -> String = { n -> if (n == 1) "L'ultimo arresto dell'app" else "Gli ultimi $n arresti dell'app" },
  val sendsLog: (Int) -> String = { n ->
    if (n == 1) "L'ultimo evento, senza dati personali" else "Gli ultimi $n eventi, senza dati personali"
  },
  val showWhatSends: String = "Mostra tutto quello che parte",
  val hideWhatSends: String = "Nascondi",
  val credit: String = "Il tuo nome per i ringraziamenti",
  val creditPlaceholder: String = "Facoltativo: un nome o @utente di GitHub",
  val sendFile: String = "Manda un file",
  val sendFileDetail: String = "Un file ZIP con tutto, da mandare su WhatsApp o dove vuoi",
  val openIssue: String = "Apri una issue su GitHub",
  val openIssueDetail: String = "Pubblica, col tuo nome utente: ti dà i crediti della segnalazione",
  val issueFootnote: String = "Su GitHub la segnalazione è pubblica. Si apre la pagina già scritta: la mandi tu, dal tuo account.",
  val issueScreenshotSaved: (String) -> String = { name -> "Lo screenshot è in Download ($name): allegalo nella pagina della issue." },
  val preparing: String = "Preparo il file…",
  val failed: String = "Non sono riuscito a preparare il file",
  val thanks: String = "Grazie della segnalazione!",
  val where: String = "Dove",
  val experiments: String = "Funzioni in prova accese",
  val crashes: String = "Ultimi arresti",
  val log: String = "Ultimi eventi",
  val logSummary: (Int) -> String = { n -> "Ultimi eventi ($n)" },
  val issueScreenshotHint: (String) -> String = { name ->
    "Allegalo qui sotto: è nella cartella Download del telefono (`$name`)."
  },
  val issueCredit: (credit: String, appName: String) -> String = { credit, appName ->
    if (credit.isBlank()) "Segnalato con «Segnala un problema» di $appName. Grazie!"
    else "Segnalato da $credit con «Segnala un problema» di $appName. Grazie!"
  },
  val fileTitle: String = "Segnalazione",
  val fileCredit: (String) -> String = { credit -> "Segnalato da $credit" },
  val rowApp: String = "App",
  val rowEngine: String = "Fluid Engine",
  val rowDevice: String = "Telefono",
  val rowAndroid: String = "Android",
  val rowLanguage: String = "Lingua",
  val rowScreen: String = "Schermo",
  val rowAppearance: String = "Aspetto",
  val whatsapp: String = "WhatsApp",
  /** F8.24b: le righe di `LEGGIMI.txt` che dicono cosa c'è negli altri file dello ZIP. */
  val readmeContents: String = "In questo file",
  val readmeJson: (String) -> String = { name -> "- $name: gli stessi dati, per i programmi" },
  val readmeScreenshot: (String) -> String = { name -> "- $name: lo screenshot segnato" },
  val readmeLog: (name: String, lines: Int) -> String = { name, lines ->
    if (lines == 1) "- $name: l'ultimo evento dell'app" else "- $name: gli ultimi $lines eventi dell'app"
  },
  val readmePrivacy: String = "I dati personali (mail, telefoni, chiavi, indirizzi, codici) sono stati tolti sul telefono, " +
    "prima che il file partisse.",
  /** F8.94: le sezioni di testo dell'app. Il nome della sezione lo dà l'app. */
  val appSectionDetail: String = "Il testo si prende quando mandi, senza dati personali",
  val appSectionPending: (Int) -> String = { max ->
    "(Il testo si prende quando mandi: al massimo $max caratteri, senza dati personali.)"
  },
  val appSectionEmpty: String = "(L'app non ha dato testo.)",
  val appSectionTimedOut: (Int) -> String = { seconds -> "(Non raccolta: l'app non ha risposto in $seconds s.)" },
  val appSectionFailed: (String) -> String = { type -> "(Non raccolta: l'app ha dato un errore, $type.)" },
  val appSectionCut: (length: Int, max: Int) -> String = { length, max ->
    "«… tagliato: l'app ha dato $length caratteri, qui al massimo $max (l'inizio e la fine) …»"
  },
  val appSectionEndOnly: String = "(Qui c'è solo la fine: il testo intero non sta nell'indirizzo di GitHub.)",
  val appSectionNotInIssue: String = "(Il testo non sta nell'indirizzo di GitHub.)",
  val readmeAppSection: (name: String, title: String) -> String = { name, title -> "- $name: $title" },
  /** F8.98 · Il valore della riga «Aspetto»: il tema e la misura del testo, in percento. */
  val appearanceValue: (dark: Boolean, textPercent: Int) -> String = { dark, percent ->
    (if (dark) "scuro" else "chiaro") + " · testo $percent%"
  },
  /**
   * F8.98 · La lingua di queste parole quando sono dell'app: serve alla data di `LEGGIMI.txt` e alle maiuscole (in turco
   * la «i» vuole il punto). La mette [Companion.fromResources]; nulla per le parole di serie dell'engine.
   */
  val locale: Locale? = null,
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidFeedbackLabels() }, { english() })

    /** F8.53 · Le parole di una lingua: `FluidFeedbackLabels()` in italiano, [english] in inglese. Di serie i componenti usano quelle della lingua del telefono. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidFeedbackLabels = ByLanguage.of(language)

    /**
     * F8.98 · Le parole dalle risorse dell'app: quelle di [ids], nella lingua che Android sceglie per [context]; le altre
     * da [base]. Fuori da una composizione; dentro c'è [fluidFeedbackLabels].
     */
    fun fromResources(
      context: Context,
      ids: FluidFeedbackLabelResources,
      base: FluidFeedbackLabels = of(FluidLanguage.of(context)),
    ): FluidFeedbackLabels {
      val resources = context.resources
      val locales = resources.configuration.locales
      fun word(@StringRes id: Int, other: String): String = if (id != 0) resources.getString(id) else other
      return FluidFeedbackLabels(
        title = word(ids.title, base.title),
        rowSubtitle = word(ids.rowSubtitle, base.rowSubtitle),
        close = word(ids.close, base.close),
        whatsWrong = word(ids.whatsWrong, base.whatsWrong),
        whatsWrongPlaceholder = word(ids.whatsWrongPlaceholder, base.whatsWrongPlaceholder),
        noDescription = word(ids.noDescription, base.noDescription),
        untitled = word(ids.untitled, base.untitled),
        screenshot = word(ids.screenshot, base.screenshot),
        capturePage = word(ids.capturePage, base.capturePage),
        pickPhoto = word(ids.pickPhoto, base.pickPhoto),
        markAgain = word(ids.markAgain, base.markAgain),
        removeScreenshot = word(ids.removeScreenshot, base.removeScreenshot),
        screenshotDescription = word(ids.screenshotDescription, base.screenshotDescription),
        screenshotWarning = word(ids.screenshotWarning, base.screenshotWarning),
        captureHint = word(ids.captureHint, base.captureHint),
        captureAction = word(ids.captureAction, base.captureAction),
        captureCancel = word(ids.captureCancel, base.captureCancel),
        markTitle = word(ids.markTitle, base.markTitle),
        sends = word(ids.sends, base.sends),
        sendsScreenshot = word(ids.sendsScreenshot, base.sendsScreenshot),
        sendsDevice = word(ids.sendsDevice, base.sendsDevice),
        sendsExperiments = if (ids.sendsExperiments != 0) {
          { n -> resources.getQuantityString(ids.sendsExperiments, n, n) }
        } else {
          base.sendsExperiments
        },
        sendsCrashes = if (ids.sendsCrashes != 0) {
          { n -> resources.getQuantityString(ids.sendsCrashes, n, n) }
        } else {
          base.sendsCrashes
        },
        sendsLog = if (ids.sendsLog != 0) {
          { n -> resources.getQuantityString(ids.sendsLog, n, n) }
        } else {
          base.sendsLog
        },
        showWhatSends = word(ids.showWhatSends, base.showWhatSends),
        hideWhatSends = word(ids.hideWhatSends, base.hideWhatSends),
        credit = word(ids.credit, base.credit),
        creditPlaceholder = word(ids.creditPlaceholder, base.creditPlaceholder),
        sendFile = word(ids.sendFile, base.sendFile),
        sendFileDetail = word(ids.sendFileDetail, base.sendFileDetail),
        openIssue = word(ids.openIssue, base.openIssue),
        openIssueDetail = word(ids.openIssueDetail, base.openIssueDetail),
        issueFootnote = word(ids.issueFootnote, base.issueFootnote),
        issueScreenshotSaved = if (ids.issueScreenshotSaved != 0) {
          { a -> resources.getString(ids.issueScreenshotSaved, a) }
        } else {
          base.issueScreenshotSaved
        },
        preparing = word(ids.preparing, base.preparing),
        failed = word(ids.failed, base.failed),
        thanks = word(ids.thanks, base.thanks),
        where = word(ids.where, base.where),
        experiments = word(ids.experiments, base.experiments),
        crashes = word(ids.crashes, base.crashes),
        log = word(ids.log, base.log),
        logSummary = if (ids.logSummary != 0) {
          { n -> resources.getQuantityString(ids.logSummary, n, n) }
        } else {
          base.logSummary
        },
        issueScreenshotHint = if (ids.issueScreenshotHint != 0) {
          { a -> resources.getString(ids.issueScreenshotHint, a) }
        } else {
          base.issueScreenshotHint
        },
        issueCredit = { credit, appName ->
          val id = if (credit.isBlank()) ids.issueCreditAnonymous else ids.issueCredit
          when {
            id == 0 -> base.issueCredit(credit, appName)
            credit.isBlank() -> resources.getString(id, appName)
            else -> resources.getString(id, credit, appName)
          }
        },
        fileTitle = word(ids.fileTitle, base.fileTitle),
        fileCredit = if (ids.fileCredit != 0) {
          { a -> resources.getString(ids.fileCredit, a) }
        } else {
          base.fileCredit
        },
        rowApp = word(ids.rowApp, base.rowApp),
        rowEngine = word(ids.rowEngine, base.rowEngine),
        rowDevice = word(ids.rowDevice, base.rowDevice),
        rowAndroid = word(ids.rowAndroid, base.rowAndroid),
        rowLanguage = word(ids.rowLanguage, base.rowLanguage),
        rowScreen = word(ids.rowScreen, base.rowScreen),
        rowAppearance = word(ids.rowAppearance, base.rowAppearance),
        whatsapp = word(ids.whatsapp, base.whatsapp),
        readmeContents = word(ids.readmeContents, base.readmeContents),
        readmeJson = if (ids.readmeJson != 0) {
          { a -> resources.getString(ids.readmeJson, a) }
        } else {
          base.readmeJson
        },
        readmeScreenshot = if (ids.readmeScreenshot != 0) {
          { a -> resources.getString(ids.readmeScreenshot, a) }
        } else {
          base.readmeScreenshot
        },
        readmeLog = if (ids.readmeLog != 0) {
          { file, count -> resources.getQuantityString(ids.readmeLog, count, file, count) }
        } else {
          base.readmeLog
        },
        readmePrivacy = word(ids.readmePrivacy, base.readmePrivacy),
        appSectionDetail = word(ids.appSectionDetail, base.appSectionDetail),
        appSectionPending = if (ids.appSectionPending != 0) {
          { a -> resources.getString(ids.appSectionPending, a) }
        } else {
          base.appSectionPending
        },
        appSectionEmpty = word(ids.appSectionEmpty, base.appSectionEmpty),
        appSectionTimedOut = if (ids.appSectionTimedOut != 0) {
          { a -> resources.getString(ids.appSectionTimedOut, a) }
        } else {
          base.appSectionTimedOut
        },
        appSectionFailed = if (ids.appSectionFailed != 0) {
          { a -> resources.getString(ids.appSectionFailed, a) }
        } else {
          base.appSectionFailed
        },
        appSectionCut = if (ids.appSectionCut != 0) {
          { a, b -> resources.getString(ids.appSectionCut, a, b) }
        } else {
          base.appSectionCut
        },
        appSectionEndOnly = word(ids.appSectionEndOnly, base.appSectionEndOnly),
        appSectionNotInIssue = word(ids.appSectionNotInIssue, base.appSectionNotInIssue),
        readmeAppSection = if (ids.readmeAppSection != 0) {
          { a, b -> resources.getString(ids.readmeAppSection, a, b) }
        } else {
          base.readmeAppSection
        },
        appearanceValue = { dark, percent ->
          val id = if (dark) ids.appearanceDark else ids.appearanceLight
          if (id != 0) resources.getString(id, percent) else base.appearanceValue(dark, percent)
        },
        locale = if (ids == FluidFeedbackLabelResources() || locales.isEmpty) base.locale else locales.get(0),
      )
    }

    /** Le stesse parole in inglese. */
    fun english(): FluidFeedbackLabels = FluidFeedbackLabels(
      title = "Report a problem",
      rowSubtitle = "A screenshot and a couple of lines, straight to the developer",
      close = "Close",
      whatsWrong = "What's wrong?",
      whatsWrongPlaceholder = "What you were doing, what you expected, what happened",
      noDescription = "(no description)",
      untitled = "Report",
      screenshot = "Screenshot",
      capturePage = "Capture",
      // R4: «From photos» andava a capo a 360 dp; l'icona della libreria dice già da dove.
      pickPhoto = "Photos",
      markAgain = "Mark up",
      removeScreenshot = "Remove",
      screenshotDescription = "The report's screenshot",
      screenshotWarning = "The screenshot may show your data: cover it with the marker before sending.",
      captureHint = "Go to the page with the problem, then tap here",
      captureAction = "Capture",
      captureCancel = "Cancel",
      markTitle = "Mark the problem",
      sends = "What is sent",
      sendsScreenshot = "The screenshot",
      sendsDevice = "The app and the phone",
      sendsExperiments = { n -> if (n == 1) "1 feature being tested" else "$n features being tested" },
      sendsCrashes = { n -> if (n == 1) "The last crash" else "The last $n crashes" },
      sendsLog = { n -> if (n == 1) "The last event, without personal data" else "The last $n events, without personal data" },
      showWhatSends = "Show everything that is sent",
      hideWhatSends = "Hide",
      credit = "Your name for the credits",
      creditPlaceholder = "Optional: a name or GitHub @username",
      sendFile = "Send a file",
      sendFileDetail = "A ZIP file with everything, for WhatsApp or anywhere",
      openIssue = "Open a GitHub issue",
      openIssueDetail = "Public, with your username: you get the credit",
      issueFootnote = "On GitHub the report is public. The page opens already written: you send it, from your account.",
      issueScreenshotSaved = { name -> "The screenshot is in Downloads ($name): attach it on the issue page." },
      preparing = "Preparing the file…",
      failed = "Couldn't prepare the file",
      thanks = "Thanks for the report!",
      where = "Where",
      experiments = "Features being tested",
      crashes = "Recent crashes",
      log = "Recent events",
      logSummary = { n -> "Recent events ($n)" },
      issueScreenshotHint = { name -> "Attach it below: it's in the phone's Downloads folder (`$name`)." },
      issueCredit = { credit, appName ->
        if (credit.isBlank()) "Reported with $appName's “Report a problem”. Thanks!"
        else "Reported by $credit with $appName's “Report a problem”. Thanks!"
      },
      fileTitle = "Problem report",
      fileCredit = { credit -> "Reported by $credit" },
      rowApp = "App",
      rowEngine = "Fluid Engine",
      rowDevice = "Phone",
      rowAndroid = "Android",
      rowLanguage = "Language",
      rowScreen = "Screen",
      rowAppearance = "Appearance",
      whatsapp = "WhatsApp",
      readmeContents = "In this file",
      readmeJson = { name -> "- $name: the same data, for programs" },
      readmeScreenshot = { name -> "- $name: the marked-up screenshot" },
      readmeLog = { name, lines -> if (lines == 1) "- $name: the app's last event" else "- $name: the app's last $lines events" },
      readmePrivacy = "Personal data (emails, phone numbers, keys, addresses, codes) was removed on the phone, before the file left.",
      appSectionDetail = "The text is taken when you send, without personal data",
      appSectionPending = { max -> "(The text is taken when you send: at most $max characters, without personal data.)" },
      appSectionEmpty = "(The app gave no text.)",
      appSectionTimedOut = { seconds -> "(Not collected: the app didn't answer in $seconds s.)" },
      appSectionFailed = { type -> "(Not collected: the app raised an error, $type.)" },
      appSectionCut = { length, max ->
        "«… cut: the app gave $length characters, at most $max are here (the beginning and the end) …»"
      },
      appSectionEndOnly = "(Only the end is here: the whole text doesn't fit in the GitHub address.)",
      appSectionNotInIssue = "(The text doesn't fit in the GitHub address.)",
      readmeAppSection = { name, title -> "- $name: $title" },
      appearanceValue = { dark, percent -> (if (dark) "dark" else "light") + " · text $percent%" },
    )
  }
}

/**
 * F8.98 · Le parole di «Segnala un problema» dalle risorse dell'app, per `labels` di [FluidFeedbackHost] e di
 * [FluidFeedbackRow]: seguono la lingua del telefono e quella scelta per l'app, anche se cambia a pagina aperta. Le voci
 * senza id restano quelle di serie nella [language] dell'engine.
 *
 * ```kotlin
 * val words = fluidFeedbackLabels(FluidFeedbackLabelResources(title = R.string.feedback_title, sends = R.string.feedback_sends))
 * FluidFeedbackHost(state, labels = words) { App() }
 * ```
 */
@Composable
fun fluidFeedbackLabels(ids: FluidFeedbackLabelResources, language: FluidLanguage = fluidLanguage()): FluidFeedbackLabels {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  return remember(context, configuration, ids, language) {
    FluidFeedbackLabels.fromResources(context, ids, FluidFeedbackLabels.of(language))
  }
}
