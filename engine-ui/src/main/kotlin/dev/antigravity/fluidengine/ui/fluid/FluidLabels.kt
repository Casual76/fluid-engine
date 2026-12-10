package dev.antigravity.fluidengine.ui.fluid

import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerWords
import java.util.Locale

/**
 * Le parole che l'engine dice da se', quelle che nessun parametro passava (3.0.1): i nomi per TalkBack di
 * tasti e pannelli che i componenti disegnano senza chiedere niente all'app — la X di una pagina intera,
 * l'occhio di un campo segreto, il tasto indietro della barra, il titolo di un menu di azioni, le azioni di
 * TalkBack di una notifica e dell'indice di sezione.
 *
 * **F8.119 · Di serie seguono le risorse Android dell'app** ([LocalFluidLabels]), con l'inglese di ripiego.
 * Il costruttore `FluidLabels()` resta l'italiano e [english] l'inglese; [of] sceglie fra questi due.
 * [fromResources] legge le parole anche fuori da una composizione.
 *
 * Un'app che vuole parole sue (un'altra lingua, una frase diversa) le passa una volta alla radice e **vincono**, per
 * tutto l'albero, menu e pop-up compresi (gli host le leggono dove sono composti):
 *
 * ```kotlin
 * CompositionLocalProvider(LocalFluidLabels provides LocalFluidLabels.current.copy(
 *   back = stringResource(R.string.back),
 *   …
 * )) { App() }
 * ```
 *
 * Dove un componente ha gia' un parametro per la stessa parola (`FluidPromptAlert(cancelLabel)`,
 * `FluidSlider(contentDescription)`, `FluidSearchLabels`) vince il parametro: queste sono solo le parole
 * che prima erano scritte dentro il componente.
 */
@Immutable
data class FluidLabels(
  /** La X che chiude una pagina intera (`FluidGlassModalPresentation.FullScreen`). */
  val close: String = "Chiudi",
  /** L'occhio di `FluidTextField(secret = true)` col testo nascosto: dice cosa fara' toccandolo. */
  val showSecret: String = "Mostra il testo",
  /** L'occhio di `FluidTextField(secret = true)` col testo in chiaro. */
  val hideSecret: String = "Nascondi il testo",
  /** Il titolo per TalkBack di un menu di azioni (contestuale, del tasto, della barra) che non ne ha uno. */
  val actions: String = "Azioni",
  /** Il tasto indietro della barra (`FluidScreen`, `FluidPageChrome`, la barra dell'host, `FluidTopBar`). */
  val back: String = "Indietro",
  /** Il tocco sul titolo della barra che riporta la lista in cima. */
  val scrollToTop: String = "Torna all'inizio",
  /** Il pannello di una notifica in-app, per TalkBack. */
  val notification: String = "Notifica in-app",
  /** L'azione di TalkBack che apre una notifica (come tirarla giu'). */
  val notificationExpand: String = "Espandi",
  /** L'azione di TalkBack che congeda una notifica. */
  val notificationDismiss: String = "Chiudi",
  /** La X di una notifica aperta. */
  val notificationClose: String = "Chiudi notifica",
  /** L'indice di sezione (`FluidSectionIndex`), per TalkBack. */
  val sectionIndex: String = "Indice sezioni",
  val previousSection: String = "Sezione precedente",
  val nextSection: String = "Sezione successiva",
  /** Dove si e' nell'indice: la sezione, la sua posizione da 1 e quante sono («Marzo, 3 di 12»). */
  val sectionPosition: (label: String, position: Int, total: Int) -> String = { label, position, total ->
    "$label, $position di $total"
  },
  /** La X che nasconde un messaggio (`FluidInlineMessage(onDismiss)`). */
  val hide: String = "Nascondi",
  /** Il tasto che svuota un campo di testo (`FluidTextField`, su una riga): per TalkBack. */
  val clear: String = "Cancella",
  /**
   * La parola «Messaggio»: il segnaposto di un campo di messaggio della barra che non ne dichiara uno. Dalla R4 non è
   * più il titolo di ripiego di un `FluidInlineMessage`: senza titolo si vede solo la frase.
   */
  val message: String = "Messaggio",
  /** Le frasi dell'indicatore di sincronizzazione, dell'avviso e del suo dettaglio (3.0.4). */
  val sync: FluidSyncStrings = FluidSyncStrings(),
  // --- pm-f1/gb ---
  /** Lo stato di un avatar o di un segno di selezione che e' scelto, per TalkBack (`FluidAvatar(selected = true)`). */
  val selected: String = "Selezionato",
  /** Lo stato di un avatar che puo' essere scelto e non lo e'. */
  val notSelected: String = "Non selezionato",
  /**
   * Il resto di un mosaico di avatar oltre le celle che si vedono, con `%1$d` per quante persone mancano:
   * «e altri 3» (`fluidAvatarStackDescription`). Una stringa con un segnaposto e non una funzione, cosi'
   * un'app la traduce come tutte le altre risorse.
   */
  val moreAvatars: String = "e altri %1\$d",
  // --- fine pm-f1/gb ---
  // --- pm-f1/ge ---
  /** Il titolo per TalkBack di un pannello laterale (`FluidDrawer`) che non ne riceve uno: l'annuncio all'apertura. */
  val drawer: String = "Pannello laterale",
  /** L'azione di TalkBack che chiude il pannello laterale (lo stesso del tocco fuori e del back). */
  val closeDrawer: String = "Chiudi il pannello",
  /** Lo stato di una zona della barra col pallino (`FluidTabBadge.Dot`): «Chat, novita'». */
  val tabBadgeNew: String = "Novità",
  /**
   * Lo stato di una zona della barra con un numero, con `%1$d` per la quantita' vera: «Posta, 3 novita'».
   * «Novita'» e' invariabile, quindi la stessa frase va bene per uno e per cento.
   */
  val tabBadgeCount: String = "%1\$d novità",
  // --- fine pm-f1/ge ---
  // --- pm-f1/gf1 ---
  /** Stato accessibile di un gettone rifiutato dal validatore dell'app. */
  val tokenInvalid: String = "non valido",
  /** Azione accessibile sul nodo del gettone. */
  val tokenRemove: String = "Rimuovi",
  /** Modifica opzionale del gettone, implementata dal chiamante. */
  val tokenEdit: String = "Modifica",
  /** Conteggio sul nodo di input, anche quando il testo e' vuoto. */
  val tokenCount: String = "Gettoni",
  // --- fine pm-f1/gf1 ---
  // --- pm-f1/gf2 ---
  /** Calendar strings are flat so existing translation audits cover every added word. */
  val dateTimeTitle: String = FluidDateTimeLabels().title,
  val dateTimeChoose: String = FluidDateTimeLabels().choose,
  val dateTimeConfirm: String = FluidDateTimeLabels().confirm,
  val dateTimeCancel: String = FluidDateTimeLabels().cancel,
  val dateTimePreviousMonth: String = FluidDateTimeLabels().previousMonth,
  val dateTimeNextMonth: String = FluidDateTimeLabels().nextMonth,
  val dateTimeHour: String = FluidDateTimeLabels().hour,
  val dateTimeMinute: String = FluidDateTimeLabels().minute,
  val dateTimeIncrease: String = FluidDateTimeLabels().increase,
  val dateTimeDecrease: String = FluidDateTimeLabels().decrease,
  val dateTimeGap: String = FluidDateTimeLabels().gap,
  val dateTimeOverlap: String = FluidDateTimeLabels().overlap,
  val dateTimeInvalid: String = FluidDateTimeLabels().invalid,
  // --- fine pm-f1/gf2 ---
  // --- pm-f1/gg1 ---
  // I grafici (`FluidDonutChart`, `FluidBarChart`, `FluidLineChart`). Stringhe con segnaposto posizionali e non
  // funzioni, come `moreAvatars`: un'app le traduce come tutte le altre risorse, e i numeri e le percentuali che
  // ci finiscono dentro sono gia' scritti nella lingua del telefono.
  /** Lo stato vuoto di un grafico: nessuna voce, o tutte a zero. */
  val chartNoData: String = "Nessun dato nel periodo",
  /** Lo stato di un grafico i cui dati non si possono disegnare senza mentire (valore negativo, non numerico, oltre la scala). */
  val chartInvalidData: String = "Dati non validi: il grafico non viene disegnato",
  /** Lo stato di una ripartizione che non somma al totale dichiarato: `%1$s` e' la somma, `%2$s` il totale atteso. */
  val chartInvalidSum: String = "I valori sommano a %1\$s invece di %2\$s: il grafico non viene disegnato",
  /** La fetta in cui confluiscono le fette minuscole di una ciambella. */
  val chartOther: String = "Altro",
  /** Cio' che TalkBack dice di un grafico che sta arrivando (lo scheletro). */
  val chartLoading: String = "Caricamento del grafico",
  /** La descrizione di una ciambella: `%1$d` e' il numero di parti. Segue [chartLargest]. */
  val chartDonutSummary: String = "Ripartizione in %1\$d parti.",
  /** La stessa con una parte sola (F8.35c: prima «1 parti»): `%1$d` e' 1. */
  val chartDonutSummaryOne: String = "Ripartizione in %1\$d parte.",
  /** La parte piu' grande di una ripartizione: `%1$s` etichetta, `%2$s` percentuale. */
  val chartLargest: String = "La più grande: %1\$s, %2\$s.",
  /** La descrizione di un grafico a barre: `%1$d` e' il numero di voci. */
  val chartBarsSummary: String = "Grafico a barre, %1\$d voci.",
  /** La stessa con una voce sola (F8.35c: prima «1 voci»): `%1$d` e' 1. */
  val chartBarsSummaryOne: String = "Grafico a barre, %1\$d voce.",
  /** La descrizione di un grafico a barre impilate: `%1$d` e' il numero di voci. */
  val chartStackedSummary: String = "Grafico a barre impilate, %1\$d voci.",
  /** La stessa con una voce sola: `%1$d` e' 1. */
  val chartStackedSummaryOne: String = "Grafico a barre impilate, %1\$d voce.",
  /** Il numero di serie, aggiunto quando sono piu' d'una: `%1$d`. */
  val chartSeriesCount: String = "%1\$d serie.",
  /** La voce con il valore piu' alto: `%1$s` etichetta, `%2$s` valore. */
  val chartHighest: String = "Il valore più alto: %1\$s, %2\$s.",
  /** La descrizione di un andamento: `%1$d` punti, `%2$s` la prima etichetta, `%3$s` l'ultima. */
  val chartLineSummary: String = "Andamento, %1\$d punti, da %2\$s a %3\$s.",
  /** Un andamento con un punto solo (F8.35c: prima «1 punti, da 1 mar a 1 mar»): `%1$d` e' 1, `%2$s` l'etichetta. */
  val chartLineSummaryOne: String = "Andamento, %1\$d punto, %2\$s.",
  /** Il minimo e il massimo di un andamento: `%1$s` e `%2$s`. */
  val chartRange: String = "Minimo %1\$s, massimo %2\$s.",
  /** Il denominatore o la scala dichiarati da chi chiama: `%1$s`. */
  val chartScale: String = "Scala: %1\$s.",
  /** Una fetta, letta da TalkBack: `%1$s` etichetta, `%2$s` valore, `%3$s` percentuale. */
  val chartSliceItem: String = "%1\$s: %2\$s, %3\$s",
  /** Una barra o un punto, letto da TalkBack: `%1$s` etichetta, `%2$s` i valori delle serie. */
  val chartGroupItem: String = "%1\$s: %2\$s",
  /** Un punto senza dato (un buco nella serie), letto da TalkBack. */
  val chartNoValue: String = "nessun dato",
  // --- fine pm-f1/gg1 ---
  // --- pm-f1/gg2 ---
  /** Parole dei file: campi semplici per consentire traduzioni e controlli automatici. */
  val fileRemote: String = "Da scaricare",
  val fileTransferring: String = "In corso",
  val fileReady: String = "Scaricato",
  val fileFailed: String = "Errore",
  val fileCancel: String = "Annulla trasferimento",
  val fileRetry: String = "Riprova",
  val fileRemove: String = "Rimuovi file",
  val fileImage: String = "Immagine",
  val fileDocument: String = "Documento",
  val fileSpreadsheet: String = "Foglio di calcolo",
  val filePresentation: String = "Presentazione",
  val fileArchive: String = "Archivio",
  val fileAudio: String = "File audio",
  val fileVideo: String = "File video",
  val fileText: String = "Testo o codice",
  val fileExecutable: String = "Eseguibile o pacchetto, attenzione",
  val fileOther: String = "File",
  // --- fine pm-f1/gg2 ---
  /** Il menu delle azioni nascoste della barra, distinto dall'etichetta generica «Azioni». */
  val more: String = "Altro",
  /** La conferma di un'azione della pagina, indipendente da quella del calendario. */
  val confirm: String = "Conferma",
  // --- F8.1 ---
  /** Le parole del testo che si muove (F8.1), piatte come quelle del calendario: le vede la verifica delle traduzioni. */
  val liveTextMore: String = FluidLiveTextStrings().more,
  val liveTextExpand: String = FluidLiveTextStrings().expand,
  val liveTextCollapse: String = FluidLiveTextStrings().collapse,
  val liveTextCollapsed: String = FluidLiveTextStrings().collapsed,
  val liveTextExpanded: String = FluidLiveTextStrings().expanded,
  val liveTextRemaining: String = FluidLiveTextStrings().remaining,
  val liveTextExpired: String = FluidLiveTextStrings().expired,
  val liveTextImageLoading: String = FluidLiveTextStrings().imageLoading,
  val liveTextImageFailed: String = FluidLiveTextStrings().imageFailed,
  val liveTextRetry: String = FluidLiveTextStrings().retry,
  /** Le parole degli stati pronti di una pagina senza contenuto (F8.1, `FluidEmptyState(preset)`). */
  val contentStatesNoResultsFor: String = FluidContentStateStrings().noResultsFor,
  val contentStatesNoResults: String = FluidContentStateStrings().noResults,
  val contentStatesNoResultsDetail: String = FluidContentStateStrings().noResultsDetail,
  val contentStatesOffline: String = FluidContentStateStrings().offline,
  val contentStatesOfflineDetail: String = FluidContentStateStrings().offlineDetail,
  val contentStatesError: String = FluidContentStateStrings().error,
  val contentStatesErrorDetail: String = FluidContentStateStrings().errorDetail,
  val contentStatesRetry: String = FluidContentStateStrings().retry,
  val contentStatesRetrying: String = FluidContentStateStrings().retrying,
  val contentStatesRetried: String = FluidContentStateStrings().retried,
  val contentStatesRetryFailed: String = FluidContentStateStrings().retryFailed,
  val contentStatesPermission: String = FluidContentStateStrings().permission,
  val contentStatesPermissionDetail: String = FluidContentStateStrings().permissionDetail,
  val contentStatesOpenSettings: String = FluidContentStateStrings().openSettings,
  val contentStatesEmpty: String = FluidContentStateStrings().empty,
  val contentStatesEmptyDetail: String = FluidContentStateStrings().emptyDetail,
  val contentStatesLoading: String = FluidContentStateStrings().loading,
  // --- fine F8.1 ---
  // --- F8.49 ---
  /**
   * Le parole dei visori (F8.49, E-34 di Pampa Archive): il telaio, i preset, il visualizzatore di immagini e il foglio di
   * condivisione del visore. I visori le leggono da qui quando l'app non dà le loro `strings`.
   */
  val viewer: FluidViewerWords = FluidViewerWords(),
  // --- fine F8.49 ---
  // --- F8.52 ---
  /**
   * Le parole della ricerca (F8.52): il campo, la ricerca della barra, «Trova nella pagina», il contatore e i gettoni.
   * I campi le leggono da qui quando l'app non dà le loro `labels`.
   */
  val search: FluidSearchLabels = FluidSearchLabels(),
  /**
   * Le parole delle file di pillole e dei suggerimenti della ricerca (F8.52). Un [LocalFluidFilterLabels] dell'app
   * vince.
   */
  val filters: FluidFilterLabels = FluidFilterLabels(),
  // --- fine F8.52 ---
  // --- F8.53 ---
  /**
   * Le parole del calendario (`FluidCalendar`, `FluidDateCapsule`, la griglia del foglio data e ora e la data di fine del
   * pannello «Ripeti»): i componenti le leggono da qui quando l'app non dà le loro `labels` (prima le sceglievano dalla
   * Locale, M-63 di Pampa Mail).
   */
  val calendar: FluidCalendarLabels = FluidCalendarLabels(),
  /**
   * «Annulla»: il tasto che chiude senza fare niente, dove un componente lo scriveva da sé (`FluidConfirmSheet`,
   * `FluidConfirmationDialog`, `FluidPromptAlert`, il «Vai a» dei visori). Un parametro passato dall'app vince.
   */
  val cancel: String = "Annulla",
  /** «Salva»: la conferma di serie di `FluidPromptAlert`. */
  val save: String = "Salva",
  /** L'«Annulla» di un'azione appena fatta (il tasto di una notifica in-app con il conto alla rovescia): «Undo». */
  val undo: String = "Annulla",
  /** «Vai»: la conferma di un salto (alla pagina, alla riga) dei visori. */
  val go: String = "Vai",
  /** Il nome per TalkBack della maniglia di scorrimento rapido (`FluidFastScroller`). */
  val fastScroll: String = "Scorrimento rapido",
  /** Il titolo della sezione delle licenze (`fluidLicensesSection`). */
  val licensesTitle: String = "Licenze e crediti",
  /** La nota sotto le licenze dell'engine: `%1$s` è la versione dell'engine. */
  val licensesFootnote: String = "Il Fluid Engine %1\$s include queste opere di terze parti, " +
    "fra cui codice GPL-3.0 (LibrePods): quest'app si distribuisce con la stessa licenza, " +
    "e i sorgenti sono a disposizione di chi la riceve. " +
    "Le licenze complete sono nel repository dell'engine, in LICENSES/.",
  /** Il nome per TalkBack dell'onda audio e della linea del tempo (`FluidAudioWaveform`, `FluidAudioTimeline`). */
  val audioPosition: String = "Posizione nell'audio",
  /** Le azioni di TalkBack dell'onda audio: un salto di 15 secondi indietro e avanti. */
  val audioStepBack: String = "Indietro di 15 secondi",
  val audioStepForward: String = "Avanti di 15 secondi",
  /** Il valore a voce dell'onda audio: `%1$s` la posizione, `%2$s` la durata («1:05 di 3:20»). */
  val audioPositionOf: String = "%1\$s di %2\$s",
  /** Le azioni di TalkBack della linea del tempo che si ingrandisce col pizzico. */
  val waveformZoomIn: String = "Ingrandisci l'onda",
  val waveformZoomOut: String = "Riduci l'onda",
  /** Il nome per TalkBack della barra di avanzamento da scorrere (`FluidScrubber`) e i suoi salti. */
  val scrubberPosition: String = "Posizione",
  val scrubberStepBack: String = "Indietro",
  val scrubberStepForward: String = "Avanti",
  /** I due cursori di `FluidRangeSlider`, per TalkBack. */
  val rangeStart: String = "Minimo",
  val rangeEnd: String = "Massimo",
  /** Un segno di selezione col numero d'ordine (il selettore di foto), per TalkBack: `%1$d` è il numero. */
  val selectedNumber: String = "Selezionato, numero %1\$d",
  /** La barra sopra la tastiera (`fieldNavigation`, `quickActions`, `undoRedo`): i tasti e i loro nomi per TalkBack. */
  val previousField: String = "Campo precedente",
  val nextField: String = "Campo successivo",
  val keyboardDone: String = "Fatto",
  val attach: String = "Allega",
  val photo: String = "Foto",
  val dictation: String = "Dettatura",
  val writingTools: String = "Strumenti di scrittura",
  /** «Ripeti»: il contrario di [undo] nella barra sopra la tastiera. */
  val redo: String = "Ripeti",
  // --- fine F8.53 ---
  // --- F8.73 ---
  /**
   * Lo stato della scheda ripiegata quando il segno che si vede è di un'altra scheda (M-86: `FluidTabBadge(showsWhenFolded
   * = true)` sulla Chat, pillola ripiegata sulla Posta): «Posta, novità in un'altra scheda». Vale se il segno non ha una
   * sua frase ([FluidTabBadge.contentDescription]).
   */
  val tabBadgeElsewhere: String = "Novità in un'altra scheda",
  // --- fine F8.73 ---
  // --- F8.81 ---
  /**
   * La barra laterale della navigazione adattiva con le sezioni (F8.81, `FluidNavigationSidebar`): il nome del suo tasto ☰
   * per TalkBack, e il titolo della barra aperta a mano sopra la pagina se l'app non ne dà uno.
   */
  val sidebar: String = "Barra laterale",
  /** Lo stato della barra laterale aperta, coi nomi accanto alle icone: «Barra laterale, aperta». */
  val sidebarExpanded: String = "Aperta",
  /** Lo stato della barra laterale ripiegata in icone: «Barra laterale, ripiegata». */
  val sidebarCollapsed: String = "Ripiegata",
  /** L'azione di TalkBack che richiude la barra laterale aperta a mano sopra la pagina (come il tocco fuori e Indietro). */
  val closeSidebar: String = "Chiudi la barra laterale",
  // --- fine F8.81 ---
  // --- R37 · E-114 ---
  /** Il link ai sorgenti di un'opera nell'elenco delle licenze (`FluidLicense.sourceUrl`): «Sorgenti». */
  val licensesSources: String = "Sorgenti",
  // --- fine R37 · E-114 ---
) {
  // --- F8.1 ---
  /** Le parole del testo che si muove, raggruppate: `FluidExpandableText`, `FluidTimerText`, `FluidAsyncImage`. */
  val liveText: FluidLiveTextStrings get() = FluidLiveTextStrings(
    more = liveTextMore,
    expand = liveTextExpand,
    collapse = liveTextCollapse,
    collapsed = liveTextCollapsed,
    expanded = liveTextExpanded,
    remaining = liveTextRemaining,
    expired = liveTextExpired,
    imageLoading = liveTextImageLoading,
    imageFailed = liveTextImageFailed,
    retry = liveTextRetry,
  )

  /** Le parole degli stati pronti, raggruppate (`FluidEmptyState(preset)`, `FluidContentState`). */
  val contentStates: FluidContentStateStrings get() = FluidContentStateStrings(
    noResultsFor = contentStatesNoResultsFor,
    noResults = contentStatesNoResults,
    noResultsDetail = contentStatesNoResultsDetail,
    offline = contentStatesOffline,
    offlineDetail = contentStatesOfflineDetail,
    error = contentStatesError,
    errorDetail = contentStatesErrorDetail,
    retry = contentStatesRetry,
    retrying = contentStatesRetrying,
    retried = contentStatesRetried,
    retryFailed = contentStatesRetryFailed,
    permission = contentStatesPermission,
    permissionDetail = contentStatesPermissionDetail,
    openSettings = contentStatesOpenSettings,
    empty = contentStatesEmpty,
    emptyDetail = contentStatesEmptyDetail,
    loading = contentStatesLoading,
  )
  // --- fine F8.1 ---
  // --- pm-f1/gf2 ---
  /** A grouped view of the calendar vocabulary, without another stored translation object. */
  val dateTime: FluidDateTimeLabels get() = FluidDateTimeLabels(
    title = dateTimeTitle,
    choose = dateTimeChoose,
    confirm = dateTimeConfirm,
    cancel = dateTimeCancel,
    previousMonth = dateTimePreviousMonth,
    nextMonth = dateTimeNextMonth,
    hour = dateTimeHour,
    minute = dateTimeMinute,
    increase = dateTimeIncrease,
    decrease = dateTimeDecrease,
    gap = dateTimeGap,
    overlap = dateTimeOverlap,
    invalid = dateTimeInvalid,
  )
  // --- fine pm-f1/gf2 ---
  companion object {
    private val Words = FluidLanguageWords({ FluidLabels() }, { english() })

    /**
     * F8.53 · Le parole senza risorse Android: `FluidLabels()` per l'italiano, [english] per l'inglese.
     */
    @JvmStatic
    fun of(language: FluidLanguage): FluidLabels = Words.of(language)

    /**
     * Le stesse parole in inglese (3.0.4).
     */
    fun english(): FluidLabels = FluidLabels(
      close = "Close",
      showSecret = "Show text",
      hideSecret = "Hide text",
      actions = "Actions",
      more = "More",
      confirm = "Confirm",
      back = "Back",
      scrollToTop = "Back to top",
      notification = "In-app notification",
      notificationExpand = "Expand",
      notificationDismiss = "Dismiss",
      notificationClose = "Close notification",
      sectionIndex = "Section index",
      previousSection = "Previous section",
      nextSection = "Next section",
      sectionPosition = { label, position, total -> "$label, $position of $total" },
      hide = "Hide",
      clear = "Clear",
      message = "Message",
      sync = FluidSyncStrings.english(),
      // --- pm-f1/gb ---
      selected = "Selected",
      notSelected = "Not selected",
      moreAvatars = "and %1\$d more",
      // --- fine pm-f1/gb ---
      // --- pm-f1/ge ---
      drawer = "Side panel",
      closeDrawer = "Close panel",
      tabBadgeNew = "New",
      tabBadgeCount = "%1\$d new",
      // --- fine pm-f1/ge ---
      // --- pm-f1/gf1 ---
      tokenInvalid = "invalid",
      tokenRemove = "Remove",
      tokenEdit = "Edit",
      tokenCount = "Tokens",
      // --- fine pm-f1/gf1 ---
      // --- pm-f1/gf2 ---
      dateTimeTitle = FluidDateTimeLabels.english().title,
      dateTimeChoose = FluidDateTimeLabels.english().choose,
      dateTimeConfirm = FluidDateTimeLabels.english().confirm,
      dateTimeCancel = FluidDateTimeLabels.english().cancel,
      dateTimePreviousMonth = FluidDateTimeLabels.english().previousMonth,
      dateTimeNextMonth = FluidDateTimeLabels.english().nextMonth,
      dateTimeHour = FluidDateTimeLabels.english().hour,
      dateTimeMinute = FluidDateTimeLabels.english().minute,
      dateTimeIncrease = FluidDateTimeLabels.english().increase,
      dateTimeDecrease = FluidDateTimeLabels.english().decrease,
      dateTimeGap = FluidDateTimeLabels.english().gap,
      dateTimeOverlap = FluidDateTimeLabels.english().overlap,
      dateTimeInvalid = FluidDateTimeLabels.english().invalid,
      // --- fine pm-f1/gf2 ---
      // --- pm-f1/gg1 ---
      chartNoData = "No data for this period",
      chartInvalidData = "Invalid data: the chart is not drawn",
      chartInvalidSum = "The values add up to %1\$s instead of %2\$s: the chart is not drawn",
      chartOther = "Other",
      chartLoading = "Loading chart",
      chartDonutSummary = "Breakdown in %1\$d parts.",
      chartDonutSummaryOne = "Breakdown in %1\$d part.",
      chartLargest = "The largest: %1\$s, %2\$s.",
      chartBarsSummary = "Bar chart, %1\$d items.",
      chartBarsSummaryOne = "Bar chart, %1\$d item.",
      chartStackedSummary = "Stacked bar chart, %1\$d items.",
      chartStackedSummaryOne = "Stacked bar chart, %1\$d item.",
      chartSeriesCount = "%1\$d series.",
      chartHighest = "Highest value: %1\$s, %2\$s.",
      chartLineSummary = "Trend, %1\$d points, from %2\$s to %3\$s.",
      chartLineSummaryOne = "Trend, %1\$d point, %2\$s.",
      chartRange = "Minimum %1\$s, maximum %2\$s.",
      chartScale = "Scale: %1\$s.",
      chartSliceItem = "%1\$s: %2\$s (%3\$s)",
      chartGroupItem = "%1\$s – %2\$s",
      chartNoValue = "no data",
      // --- fine pm-f1/gg1 ---
      // --- pm-f1/gg2 ---
      fileRemote = "Not downloaded",
      fileTransferring = "Transferring",
      fileReady = "Downloaded",
      fileFailed = "Error",
      fileCancel = "Cancel transfer",
      fileRetry = "Retry",
      fileRemove = "Remove file",
      fileImage = "Image",
      fileDocument = "Document",
      fileSpreadsheet = "Spreadsheet",
      filePresentation = "Presentation",
      fileArchive = "Archive",
      fileAudio = "Audio file",
      fileVideo = "Video file",
      fileText = "Text or code",
      fileExecutable = "Executable or package, warning",
      fileOther = "Unknown file",
      // --- fine pm-f1/gg2 ---
      // --- F8.1 ---
      liveTextMore = FluidLiveTextStrings.english().more,
      liveTextExpand = FluidLiveTextStrings.english().expand,
      liveTextCollapse = FluidLiveTextStrings.english().collapse,
      liveTextCollapsed = FluidLiveTextStrings.english().collapsed,
      liveTextExpanded = FluidLiveTextStrings.english().expanded,
      liveTextRemaining = FluidLiveTextStrings.english().remaining,
      liveTextExpired = FluidLiveTextStrings.english().expired,
      liveTextImageLoading = FluidLiveTextStrings.english().imageLoading,
      liveTextImageFailed = FluidLiveTextStrings.english().imageFailed,
      liveTextRetry = FluidLiveTextStrings.english().retry,
      contentStatesNoResultsFor = FluidContentStateStrings.english().noResultsFor,
      contentStatesNoResults = FluidContentStateStrings.english().noResults,
      contentStatesNoResultsDetail = FluidContentStateStrings.english().noResultsDetail,
      contentStatesOffline = FluidContentStateStrings.english().offline,
      contentStatesOfflineDetail = FluidContentStateStrings.english().offlineDetail,
      contentStatesError = FluidContentStateStrings.english().error,
      contentStatesErrorDetail = FluidContentStateStrings.english().errorDetail,
      contentStatesRetry = FluidContentStateStrings.english().retry,
      contentStatesRetrying = FluidContentStateStrings.english().retrying,
      contentStatesRetried = FluidContentStateStrings.english().retried,
      contentStatesRetryFailed = FluidContentStateStrings.english().retryFailed,
      contentStatesPermission = FluidContentStateStrings.english().permission,
      contentStatesPermissionDetail = FluidContentStateStrings.english().permissionDetail,
      contentStatesOpenSettings = FluidContentStateStrings.english().openSettings,
      contentStatesEmpty = FluidContentStateStrings.english().empty,
      contentStatesEmptyDetail = FluidContentStateStrings.english().emptyDetail,
      contentStatesLoading = FluidContentStateStrings.english().loading,
      // --- fine F8.1 ---
      // --- F8.49 ---
      viewer = FluidViewerWords.english(),
      // --- fine F8.49 ---
      // --- F8.52 ---
      search = FluidSearchLabels.english(),
      filters = FluidFilterLabels.english(),
      // --- fine F8.52 ---
      // --- F8.53 ---
      calendar = FluidCalendarLabels.english(),
      cancel = "Cancel",
      save = "Save",
      undo = "Undo",
      go = "Go",
      fastScroll = "Fast scroll",
      licensesTitle = "Licenses and credits",
      licensesFootnote = "Fluid Engine %1\$s includes these third-party works, " +
        "including GPL-3.0 code (LibrePods): this app is distributed under the same license, " +
        "and the source code is available to anyone who receives it. " +
        "The full licenses are in the engine repository, under LICENSES/.",
      audioPosition = "Audio position",
      audioStepBack = "Back 15 seconds",
      audioStepForward = "Forward 15 seconds",
      audioPositionOf = "%1\$s of %2\$s",
      waveformZoomIn = "Zoom in on waveform",
      waveformZoomOut = "Zoom out of waveform",
      scrubberPosition = "Position",
      scrubberStepBack = "Back",
      scrubberStepForward = "Forward",
      rangeStart = "Minimum",
      rangeEnd = "Maximum",
      selectedNumber = "Selected, number %1\$d",
      previousField = "Previous field",
      nextField = "Next field",
      keyboardDone = "Done",
      attach = "Attach",
      photo = "Photo",
      dictation = "Dictation",
      writingTools = "Writing Tools",
      redo = "Redo",
      // --- fine F8.53 ---
      tabBadgeElsewhere = "New in another tab",
      // --- F8.81 ---
      sidebar = "Sidebar",
      sidebarExpanded = "Expanded",
      sidebarCollapsed = "Collapsed",
      closeSidebar = "Close sidebar",
      // --- fine F8.81 ---
      // --- R37 · E-114 ---
      licensesSources = "Source code",
      // --- fine R37 · E-114 ---
    )

    /** F8.119 · Le risorse Android dell'app, con l'inglese di ripiego per le traduzioni mancanti. */
    fun fromResources(resources: Resources): FluidLabels = resources.readFluidLabels()
  }
}

/**
 * Le frasi della sincronizzazione che prima erano scritte dentro `FluidSyncIndicator`, `FluidSyncNotice`,
 * `FluidSyncAction` e `lastSyncLabel` (3.0.4). Come il resto di [FluidLabels], che le porta in `FluidLabels.sync`, di
 * serie seguono le risorse dell'app (F8.119): `FluidSyncStrings()` è l'italiano, [english] l'inglese. Le due frasi che
 * nominano «la scuola» sono quelle del dominio di ClasseViva: un'app con un'altra fonte le riscrive.
 */
@Immutable
data class FluidSyncStrings(
  /** Il nome per TalkBack dell'indicatore: mai completata, completata, in corso, parziale, fallita. */
  val neverCompleted: String = "Sincronizzazione mai completata",
  val completed: String = "Sincronizzazione completata",
  val inProgress: String = "Aggiornamento in corso",
  val partial: String = "Sincronizzazione parziale",
  val failed: String = "Sincronizzazione non riuscita",
  /** Il titolo dell'avviso e del dettaglio quando non c'e' rete. */
  val offline: String = "Nessuna connessione",
  /** Il titolo dell'avviso per un aggiornamento fallito o parziale. */
  val updateFailed: String = "Aggiornamento non riuscito",
  /** Il titolo dell'avviso quando la fonte non pubblica ancora i dati. */
  val dataUnavailable: String = "Dati non disponibili",
  /** Cosa si puo' fare quando la fonte non ha ancora aperto l'anno (segue la frase della fonte). */
  val noticeGuidance: String = "Finché la scuola non lo apre, le sezioni legate all'anno restano vuote. " +
    "Puoi consultare l'anno precedente dal selettore in Impostazioni.",
  /** Il tasto dell'avviso. */
  val retry: String = "Riprova",
  /** Il tasto del dettaglio. */
  val retryNow: String = "Riprova adesso",
  /** Il titolo del foglio col dettaglio. */
  val detailsTitle: String = "Sincronizzazione",
  /** Il titolo del messaggio d'errore nel dettaglio (per i guasti diversi dall'assenza di rete). */
  val detail: String = "Dettaglio",
  /** Le sezioni che non sono arrivate, gia' unite da una virgola. */
  val notUpdated: (sections: String) -> String = { "Non aggiornate: $it" },
  /** La frase del dettaglio quando l'anno scelto non e' ancora aperto dalla fonte. */
  val yearNotOpen: String = "L'anno selezionato non è ancora stato aperto dalla scuola: i dati mostrati sono quelli dell'anno precedente.",
  val allUpToDate: String = "Tutti i dati risultano aggiornati.",
  // `lastSyncLabel`.
  val never: String = "Mai aggiornato",
  val justNow: String = "Aggiornato adesso",
  val minutesAgo: (Int) -> String = { "Aggiornato $it min fa" },
  val hoursAgo: (Int) -> String = { "Aggiornato $it h fa" },
  /** Dopo il primo giorno: la data e l'ora, gia' formattate. */
  val updatedOn: (date: String) -> String = { "Aggiornato il $it" },
  /**
   * F8.20: senza rete con modifiche in attesa, nell'indicatore e nell'avviso: «Offline · 3 modifiche in attesa», con `%1$d`
   * per quante. Una stringa col segnaposto e non una funzione, come le altre parole tradotte come risorse.
   */
  val offlinePending: String = "Offline · %1\$d modifiche in attesa",
  /** Lo stesso con una modifica sola. */
  val offlinePendingOne: String = "Offline · una modifica in attesa",
) {
  /**
   * La frase di [offlinePending] per [count] modifiche. Il numero in cifre latine, senza la lingua del telefono (R2): in
   * un'app italiana su un telefono in arabo prima usciva in cifre arabe dentro la frase italiana.
   */
  fun offlinePending(count: Int): String =
    if (count == 1) offlinePendingOne else String.format(java.util.Locale.ROOT, offlinePending, count)

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidSyncStrings() }, { english() })

    /** F8.53 · Le frasi di una lingua: `FluidSyncStrings()` in italiano, [english] in inglese. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidSyncStrings = ByLanguage.of(language)

    /** Le stesse frasi in inglese (3.0.4). */
    fun english(): FluidSyncStrings = FluidSyncStrings(
      neverCompleted = "Sync never completed",
      completed = "Sync completed",
      inProgress = "Updating",
      partial = "Sync partially done",
      failed = "Sync failed",
      offline = "No connection",
      updateFailed = "Update failed",
      dataUnavailable = "Data not available",
      noticeGuidance = "Until the school opens it, the sections tied to the year stay empty. " +
        "You can look at the previous year from the picker in Settings.",
      retry = "Retry",
      retryNow = "Retry now",
      detailsTitle = "Sync",
      detail = "Detail",
      notUpdated = { "Not updated: $it" },
      yearNotOpen = "The selected year has not been opened by the school yet: the data shown is from the previous year.",
      allUpToDate = "All data is up to date.",
      never = "Never updated",
      justNow = "Updated just now",
      minutesAgo = { "Updated $it min ago" },
      hoursAgo = { "Updated $it h ago" },
      updatedOn = { "Updated on $it" },
      offlinePending = "Offline · %1\$d changes waiting",
      offlinePendingOne = "Offline · 1 change waiting",
    )

    /** F8.119 · Le frasi di sincronizzazione nelle risorse Android dell'app. */
    fun fromResources(resources: Resources): FluidSyncStrings = resources.readFluidSyncStrings()
  }
}

/**
 * F8.53 · La lingua delle parole dell'engine in scope. Di serie quella che Android ha scelto per le risorse del `Context`
 * ([FluidLanguage.of]): italiano su un telefono (o un'app) in italiano, inglese in tutti gli altri casi; segue la lingua
 * scelta per l'app e la ricreazione dopo un cambio di lingua.
 *
 * La seguono le liste dei componenti scritte in Kotlin (`labels`, `strings`) e la Locale delle date ([fluidFormatLocale]).
 * Un'app con una regola sua (una lingua scelta dentro l'app) la dà una volta alla radice:
 * `CompositionLocalProvider(LocalFluidLanguage provides FluidLanguage.English) { App() }`.
 */
val LocalFluidLanguage: ProvidableCompositionLocal<FluidLanguage> = compositionLocalWithComputedDefaultOf {
  // Letta solo perché chi legge la lingua si ricomponga quando la configurazione cambia senza ricreare l'attività.
  LocalConfiguration.currentValue
  FluidLanguage.of(LocalContext.currentValue)
}

/** F8.53 · La lingua delle parole dell'engine in scope ([LocalFluidLanguage]). */
@Composable
@ReadOnlyComposable
fun fluidLanguage(): FluidLanguage = LocalFluidLanguage.current

/**
 * F8.53 · La Locale delle date e dei numeri dentro le frasi dell'engine: quella del telefono se è della lingua delle parole
 * (it-IT, it-CH, en-US, en-GB), altrimenti la lingua da sola. Su un telefono in francese le parole sono inglesi e anche i
 * mesi: «Nov 24», mai «24 nov.» in una pagina inglese ([FluidLanguage.formatLocale]).
 */
@Composable
@ReadOnlyComposable
fun fluidFormatLocale(): Locale {
  val locales = LocalConfiguration.current.locales
  return LocalFluidLanguage.current.formatLocale(if (locales.isEmpty) null else locales.get(0))
}

/**
 * Le parole dell'engine in scope. Di serie (F8.119) vengono dalle risorse Android del [LocalContext].
 * Quelle date dall'app vincono. Vedi [FluidLabels].
 */
val LocalFluidLabels: ProvidableCompositionLocal<FluidLabels> = compositionLocalWithComputedDefaultOf {
  LocalConfiguration.currentValue
  val context = LocalContext.currentValue
  val language = LocalFluidLanguage.currentValue
  if (language != FluidLanguage.of(context)) FluidLabels.of(language)
  else FluidLabelsCache.get(context.resources)
}

// Il valore calcolato del CompositionLocal può essere letto da molti componenti nello stesso albero.
private object FluidLabelsCache {
  private data class Entry(val resources: Resources, val configuration: Configuration, val labels: FluidLabels)

  @Volatile private var entry: Entry? = null

  fun get(resources: Resources): FluidLabels {
    val configuration = resources.configuration
    entry?.let { if (it.resources === resources && it.configuration == configuration) return it.labels }
    val snapshot = Configuration(configuration)
    val labels = FluidLabels.fromResources(resources)
    entry = Entry(resources, snapshot, labels)
    return labels
  }
}

// --- pm-f1/gf2 ---
/** Translatable calendar controls, kept together so callers can supply other languages. */
@Immutable
data class FluidDateTimeLabels(
  val title: String = "Data e ora",
  val choose: String = "Scegli data e ora",
  val confirm: String = "Conferma",
  val cancel: String = "Annulla",
  val previousMonth: String = "Mese precedente",
  val nextMonth: String = "Mese successivo",
  val hour: String = "Ora",
  val minute: String = "Minuti",
  val increase: String = "Aumenta",
  val decrease: String = "Diminuisci",
  val gap: String = "Questo orario non esiste nel fuso scelto. Scegli un altro orario.",
  val overlap: String = "Questo orario ricorre due volte. Scegli l'offset UTC.",
  val invalid: String = "Scegli un orario futuro entro i limiti consentiti.",
) {
  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidDateTimeLabels() }, { english() })

    /** F8.53 · The words of one language: `FluidDateTimeLabels()` in Italian, [english] in English. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidDateTimeLabels = ByLanguage.of(language)

    /** Complete English vocabulary; dates themselves use the supplied locale. */
    fun english() = FluidDateTimeLabels(
      title = "Date and time", choose = "Choose date and time", confirm = "Confirm", cancel = "Cancel",
      previousMonth = "Previous month", nextMonth = "Next month", hour = "Hour", minute = "Minutes",
      increase = "Increase", decrease = "Decrease",
      gap = "This time does not exist in the chosen time zone. Choose another time.",
      overlap = "This time occurs twice. Choose the UTC offset.",
      invalid = "Choose a future time within the allowed limits.",
    )

    /** F8.119 · Le parole del foglio data e ora nelle risorse Android dell'app. */
    fun fromResources(resources: Resources): FluidDateTimeLabels = resources.readFluidDateTimeLabels()
  }
}
// --- fine pm-f1/gf2 ---
// --- pm-f1/gg2 ---
// PDF e un acronimo invariabile; le parole traducibili restano tutte nei campi di FluidLabels.
internal fun FluidLabels.fileKind(kind: FluidFileKind): String = when (kind) {
  FluidFileKind.Image -> fileImage
  FluidFileKind.Pdf -> "PDF"
  FluidFileKind.Document -> fileDocument
  FluidFileKind.Spreadsheet -> fileSpreadsheet
  FluidFileKind.Presentation -> filePresentation
  FluidFileKind.Archive -> fileArchive
  FluidFileKind.Audio -> fileAudio
  FluidFileKind.Video -> fileVideo
  FluidFileKind.Text -> fileText
  FluidFileKind.Executable -> fileExecutable
  FluidFileKind.Other -> fileOther
}
// --- fine pm-f1/gg2 ---
