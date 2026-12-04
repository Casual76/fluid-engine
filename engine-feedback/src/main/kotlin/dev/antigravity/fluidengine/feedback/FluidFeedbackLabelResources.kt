package dev.antigravity.fluidengine.feedback

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * F8.98 · Le parole di «Segnala un problema» nelle risorse dell'app, un id per ogni voce di [FluidFeedbackLabels] (due per
 * [FluidFeedbackLabels.issueCredit] e per [FluidFeedbackLabels.appearanceValue]). Si dà quello che si vuole: 0 lascia la
 * parola di serie dell'engine (italiano su un telefono italiano, inglese in tutti gli altri). Una voce data vale invece in
 * tutte le lingue: Android la sceglie fra `values/` (l'inglese dell'app, il ripiego) e le `values-…`.
 *
 * Si legge con [fluidFeedbackLabels] in composizione, o con [FluidFeedbackLabels.fromResources] fuori.
 */
data class FluidFeedbackLabelResources(
  @param:StringRes val title: Int = 0,
  @param:StringRes val rowSubtitle: Int = 0,
  @param:StringRes val close: Int = 0,
  @param:StringRes val whatsWrong: Int = 0,
  @param:StringRes val whatsWrongPlaceholder: Int = 0,
  @param:StringRes val noDescription: Int = 0,
  @param:StringRes val untitled: Int = 0,
  @param:StringRes val screenshot: Int = 0,
  @param:StringRes val capturePage: Int = 0,
  @param:StringRes val pickPhoto: Int = 0,
  @param:StringRes val markAgain: Int = 0,
  @param:StringRes val removeScreenshot: Int = 0,
  @param:StringRes val screenshotDescription: Int = 0,
  @param:StringRes val screenshotWarning: Int = 0,
  @param:StringRes val captureHint: Int = 0,
  @param:StringRes val captureAction: Int = 0,
  @param:StringRes val captureCancel: Int = 0,
  @param:StringRes val markTitle: Int = 0,
  @param:StringRes val sends: Int = 0,
  @param:StringRes val sendsScreenshot: Int = 0,
  @param:StringRes val sendsDevice: Int = 0,
  /** Plurals, `%1$d` quante. */
  @param:PluralsRes val sendsExperiments: Int = 0,
  /** Plurals, `%1$d` quanti. */
  @param:PluralsRes val sendsCrashes: Int = 0,
  /** Plurals, `%1$d` quanti. */
  @param:PluralsRes val sendsLog: Int = 0,
  @param:StringRes val showWhatSends: Int = 0,
  @param:StringRes val hideWhatSends: Int = 0,
  @param:StringRes val credit: Int = 0,
  @param:StringRes val creditPlaceholder: Int = 0,
  @param:StringRes val sendFile: Int = 0,
  @param:StringRes val sendFileDetail: Int = 0,
  @param:StringRes val openIssue: Int = 0,
  @param:StringRes val openIssueDetail: Int = 0,
  @param:StringRes val issueFootnote: Int = 0,
  /** `%1$s` il nome del file. */
  @param:StringRes val issueScreenshotSaved: Int = 0,
  @param:StringRes val preparing: Int = 0,
  @param:StringRes val failed: Int = 0,
  @param:StringRes val thanks: Int = 0,
  @param:StringRes val where: Int = 0,
  @param:StringRes val experiments: Int = 0,
  @param:StringRes val crashes: Int = 0,
  @param:StringRes val log: Int = 0,
  /** Plurals, `%1$d` quanti. */
  @param:PluralsRes val logSummary: Int = 0,
  /** `%1$s` il nome del file. */
  @param:StringRes val issueScreenshotHint: Int = 0,
  /** Col nome di chi segnala: `%1$s` il nome, `%2$s` l'app. */
  @param:StringRes val issueCredit: Int = 0,
  /** Senza nome: `%1$s` l'app. */
  @param:StringRes val issueCreditAnonymous: Int = 0,
  @param:StringRes val fileTitle: Int = 0,
  /** `%1$s` il nome di chi segnala. */
  @param:StringRes val fileCredit: Int = 0,
  @param:StringRes val rowApp: Int = 0,
  @param:StringRes val rowEngine: Int = 0,
  @param:StringRes val rowDevice: Int = 0,
  @param:StringRes val rowAndroid: Int = 0,
  @param:StringRes val rowLanguage: Int = 0,
  @param:StringRes val rowScreen: Int = 0,
  @param:StringRes val rowAppearance: Int = 0,
  @param:StringRes val whatsapp: Int = 0,
  @param:StringRes val readmeContents: Int = 0,
  /** `%1$s` il nome del file. */
  @param:StringRes val readmeJson: Int = 0,
  /** `%1$s` il nome del file. */
  @param:StringRes val readmeScreenshot: Int = 0,
  /** Plurals sul numero di righe: `%1$s` il file, `%2$d` le righe. */
  @param:PluralsRes val readmeLog: Int = 0,
  @param:StringRes val readmePrivacy: Int = 0,
  @param:StringRes val appSectionDetail: Int = 0,
  /** `%1$d` i caratteri al massimo. */
  @param:StringRes val appSectionPending: Int = 0,
  @param:StringRes val appSectionEmpty: Int = 0,
  /** `%1$d` i secondi. */
  @param:StringRes val appSectionTimedOut: Int = 0,
  /** `%1$s` il tipo di errore. */
  @param:StringRes val appSectionFailed: Int = 0,
  /** `%1$d` i caratteri dati, `%2$d` quelli tenuti. */
  @param:StringRes val appSectionCut: Int = 0,
  @param:StringRes val appSectionEndOnly: Int = 0,
  @param:StringRes val appSectionNotInIssue: Int = 0,
  /** `%1$s` il file, `%2$s` il nome della sezione. */
  @param:StringRes val readmeAppSection: Int = 0,
  /** Tema chiaro: `%1$d` la misura del testo in percento (il segno `%` si scrive `%%`). */
  @param:StringRes val appearanceLight: Int = 0,
  /** Tema scuro: come [appearanceLight]. */
  @param:StringRes val appearanceDark: Int = 0,
)
