<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/feedback.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-feedback

**Segnala un problema** (4.0, F8.24, idea `segnala-problema` rivista da Alessio): il feedback di TestFlight
(screenshot → «Condividi feedback beta») fatto **senza disturbare**: si apre solo quando l'utente lo chiede, dalla
pagina «Informazioni» o dal Laboratorio, **mai dopo uno screenshot**. Lo screenshot di una pagina dell'app da segnare col
dito (il Markup di [`engine-ink`](ink.md)), il campo «Cosa non va?», **tutto quello che parte in vista**, e due strade:

- **un file da mandare su WhatsApp**: uno ZIP con tutto (`LEGGIMI.txt` da leggere per primo, il JSON, lo screenshot
  segnato, il registro pulito), col foglio Condividi dell'engine e WhatsApp in cima;
- **una issue pubblica su GitHub**, già scritta nel browser, che l'utente manda dal suo account: GitHub gli dà i crediti
  della segnalazione, e il corpo lo ringrazia per nome se vuole.

Pacchetto `dev.antigravity.fluidengine.feedback`. **Opt-in**; porta `engine-ui` e `engine-foundation` (il filtro dei dati
personali, `FluidPrivacyScrubber`, sta lì). [`engine-diagnostics`](diagnostics.md) (il registro circolare `FluidLog` e gli
ultimi arresti) ed [`engine-ink`](ink.md) (segnare lo screenshot; circa 1,3 MB di libreria nativa per ABI) sono
**facoltativi** (F8.69, K-07.11): non si portano più dietro, e se non ci sono la segnalazione funziona lo stesso (sotto,
«Senza diagnostica e senza disegno»). Nessun permesso, nessuna libreria nuova, nessun servizio.

Catalogo completo delle firme: [`../api/feedback.md`](../api/feedback.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il flusso nell'app | `val feedback = rememberFluidFeedbackState(FluidFeedbackConfig("Pampa Notes", github = FluidFeedbackGitHub("Casual76", "pampa-notes")), lab = lab)` e `FluidFeedbackHost(feedback) { App() }` **una volta**, attorno al `FluidNavHost` |
| la riga in «Informazioni» | `FluidFeedbackRow()` in un `FluidListGroup` (legge `LocalFluidFeedback`) |
| aprirlo dal Laboratorio | `FluidLabPage(lab, onBack, onReportProblem = { feedback.open() })` |
| dire quali funzioni sperimentali sono accese (F8.92) | `FluidFeedbackInfo.collect(…, lab = lab)` le elenca col nome nella lingua dell'app; quelle spente da remoto o senza requisito non ci sono |
| aprirlo da un tasto mio | `LocalFluidFeedback.current?.open()` |
| solo il file per WhatsApp | non offrire `github` (`FluidFeedbackConfig(appName)`) |
| le funzioni in prova nella segnalazione | passare `lab` a `rememberFluidFeedbackState` |
| un testo diagnostico dell'app nella segnalazione (il registro di Soloist, F8.94) | `FluidReportSections.add("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") { soloist.dump() }`, o `FluidDiagnostics.addSection` che è lo stesso (sotto, «Le sezioni dell'app») |
| gli ultimi arresti nella segnalazione | la diagnostica installata nel processo (di serie `FluidDiagnostics.get()`); serve `engine-diagnostics` nel build |
| una segnalazione **senza** diagnostica e senza disegno (una tastiera) | non includere `engine-diagnostics` ed `engine-ink` nel `settings.gradle`: funziona, lo screenshot entra com'è; `FluidFeedbackModules` dice cosa c'è |
| il testo o l'indirizzo della issue lontano dal foglio | `FluidFeedbackText.issueBody(draft, info)`, `FluidFeedbackText.issueUrl(draft, info, github)` |
| lo ZIP lontano dal foglio | `FluidFeedbackFile.writeToFile(context, draft, info)`; i file senza scrivere niente: `FluidFeedbackFile.entries(draft, info, screenshot)` |
| un'app col blocco (`FluidAppLock`) che deve lasciar uscire la segnalazione verso un'altra app (R36) | `FluidFeedbackHost(feedback, onBeforeExternalLaunch = { lock.allowLeaving() }) { App() }` (sotto, «Uscire dall'app e wipe») |
| un wipe remoto: via la bozza, lo screenshot e gli invii in corso (R36) | `feedback.resetOnWipe()`; per aspettare la pulizia prima di svuotare la cache, `feedback.resetAndAwaitExports()` |
| le parole in inglese | `FluidFeedbackLabels.english()` |
| le parole del foglio in tutte le lingue dell'app (F8.98) | `fluidFeedbackLabels(FluidFeedbackLabelResources(title = R.string.…, …))`, da passare a `FluidFeedbackHost(labels = …)` **e** a `FluidFeedbackRow(labels = …)` (sotto, «In più lingue») |
| il nome di una sezione dell'app in tutte le lingue (F8.98) | `FluidReportSections.add("soloist", titleRes = R.string.soloist_log) { … }`, o `FluidDiagnostics.addSection` con gli stessi parametri |
| **non così**: un `registerScreenCaptureCallback` che chiede «qualcosa non va?» | è la cosa che Alessio non vuole: un'app che si rompe a ogni screenshot |

## Il giro

1. **Il foglio** (di vetro): «Cosa non va?», lo screenshot, «Cosa parte», il nome per i ringraziamenti (facoltativo),
   e i due tasti. Senza una frase o uno screenshot i tasti sono spenti.
2. **«Cattura»** (accanto a **«Dalle foto»**; R4: etichette corte, una riga anche a 360 dp): il foglio esce e in basso resta una capsula di vetro («Vai alla pagina col problema, poi
   tocca qui», «Cattura» e la «x»). L'utente va dove vuole; al tocco su «Cattura» la capsula non si disegna in quel
   fotogramma e la finestra si copia con `PixelCopy` (`FluidFeedbackCapture`): niente permessi, niente altre app.
   Oppure **«Dalle foto»** col selettore di Android. La sorgente del vetro della capsula si registra solo mentre
   la capsula c'è (F7: niente sorgenti a schermo intero sempre accese).
3. **La segnatura**: lo screenshot si apre nel `FluidInkEditor` (penna, evidenziatore, gomma, forme). Al ✓ il PNG segnato
   prende il posto della bozza e la miniatura **entra sfocata** (l'ha cambiata l'app). Sotto c'è l'avviso: lo
   screenshot può mostrare dati tuoi, coprili col pennarello. «Togli» stacca l'allegato dalla bozza. Entrambe le
   azioni conservano il PNG fornito dall'app e cancellano la copia precedente solo nella cartella di lavoro
   effettiva (`cacheDir/fluid-feedback`, R4). La miniatura legge il PNG con un flusso
   suo, chiuso appena letto (R7): il file non resta aperto, e la copia sostituita si cancella subito anche su Windows.
4. **«Cosa parte»**: un interruttore per lo screenshot, l'app e il telefono, le funzioni in prova accese, gli ultimi
   arresti, gli ultimi eventi del registro **coi dati personali tolti** e uno per ogni sezione dell'app (F8.94);
   «Mostra tutto quello che parte» mostra il testo esatto (di una sezione dell'app solo il nome: il testo non c'è ancora). Spento vuol dire che non c'è, né nel file né nella issue. Con «L'app e il telefono» spento resta solo
   il nome dell'app, che dice di che app è la segnalazione (è anche nel nome dello ZIP): via la versione, il pacchetto,
   il codice, il tipo di build e la versione dell'engine, in `LEGGIMI.txt`, in `segnalazione.json` (`app` ha solo
   `name`) e nel titolo della issue (R3).
5. **Le due strade**:
   - **«Manda un file»**: lo ZIP `Segnalazione-pampa-notes-20261126-1403.zip` (scelta di Alessio, F8.24b) e il foglio
     Condividi con l'azione «WhatsApp» in cima quando WhatsApp c'è; WhatsApp lo manda come documento. Dentro, nell'ordine:
     `LEGGIMI.txt` (il primo: la frase, l'app e il telefono, le funzioni in prova, gli arresti, i ringraziamenti, cosa c'è
     negli altri file, coi fine riga di Windows), `segnalazione.json` (gli stessi dati per i programmi, `schema` 1),
     `screenshot.png` (lo screenshot segnato) e `registro.txt` (gli ultimi eventi). Le parti spente non ci sono in nessun
     file. Lo stesso ZIP scritto due volte ha gli stessi byte (le voci hanno l'ora della segnalazione).
   - **«Apri una issue su GitHub»**: la pagina «nuova issue» con titolo e corpo già scritti (la frase, la tabella del
     telefono, le funzioni in prova, gli arresti, gli eventi in un blocco richiudibile, i ringraziamenti). Lo screenshot
     va nella cartella Download (MediaStore, Android 10+, senza permessi) e il corpo dice di allegarlo. Il browser lo
     apre Android; la issue la manda l'utente.
6. Partita, la bozza si dimentica. Chiuso il foglio senza mandare, la bozza resta per la prossima volta.
   **Ogni apertura raccoglie le informazioni di adesso** (R7-C4): le funzioni in prova accese, le sezioni dell'app
   registrate, gli arresti. Restano la bozza, lo screenshot e le scelte degli interruttori. Fino alla R7 restava la
   copia della prima apertura: accesa o spenta una funzione fra due aperture, la segnalazione la diceva com'era prima.
   **Un invio lasciato a metà non tocca un'apertura nuova** (R7-C4): toccato «Apri una issue su GitHub» o «Manda un
   file» con una sezione lenta, chiuso e riaperto il foglio prima che la sezione risponda, il vecchio invio si scarta:
   niente browser con la bozza di prima, niente ZIP di prima, niente Download, e la bozza nuova resta.
   Dimenticare la bozza (`discard`) cancella anche lo screenshot di lavoro (in `cacheDir/fluid-feedback`; un file dell'app
   messo nella bozza da lei resta), e alla riapertura del foglio si cancellano quelli rimasti da un processo ucciso
   prima che la bozza partisse (R3). Lo ZIP e la copia in Download sono già fatti, altrove.
7. **La ricreazione non butta niente** (R5): `rememberFluidFeedbackState` salva lo stato nel `Bundle`. Una rotazione in
   un'app senza `configChanges`, il tema, la lingua o il processo ripreso riportano il foglio aperto (o la capsula della
   cattura), la bozza intera (la frase, gli interruttori, i crediti, lo screenshot: il PNG sta sul disco e il percorso
   nel `Bundle`; se non c'è più, la bozza torna senza), l'avviso e il foglio Condividi aperto (se lo ZIP non c'è più non
   torna, F8.29b). La bozza chiusa resta per la prossima volta anche dopo. **La segnatura aperta no**: l'immagine che si
   segna sta solo in memoria, e torna il foglio con la bozza di prima. Le informazioni del telefono si raccolgono di
   nuovo all'apertura. Lo screenshot della bozza ripristinata non è un orfano: la pulizia di R3 lo lascia.

## In più lingue (F8.98)

(FY-06 di Fluidify: otto lingue.) La stessa strada delle funzioni sperimentali: l'app dà gli **id** delle sue stringhe e
Android sceglie la lingua; chi usa una lingua che l'app non ha legge `values/`, l'inglese dell'app. Senza id, le parole
restano quelle dell'engine (italiano su un telefono italiano, inglese in tutti gli altri), come prima.

```kotlin
// Le parole del foglio: si dà quello che serve
val FeedbackWords = FluidFeedbackLabelResources(
  title = R.string.feedback_title,                 // «Segnala un problema»
  rowSubtitle = R.string.feedback_local_subtitle,
  whatsWrong = R.string.feedback_whats_wrong,      // «Cosa non va?»
  screenshot = R.string.feedback_screenshot,
  screenshotWarning = R.string.feedback_screenshot_warning,
  sends = R.string.feedback_sends,                 // «Cosa parte»
  sendsExperiments = R.plurals.feedback_sends_experiments,
  sendFile = R.string.feedback_prepare_zip,
  // … le altre dell'elenco qui sotto
)

@Composable
fun ProblemReportHost(lab: FluidLab, content: @Composable () -> Unit) {
  val words = fluidFeedbackLabels(FeedbackWords)
  // Il foglio Condividi che si apre dopo «Manda un file» ha parole sue
  val share = FluidShareLabels.of(fluidLanguage()).copy(
    close = stringResource(R.string.close),
    copy = stringResource(R.string.share_copy),
    copied = stringResource(R.string.share_copied),
    saveToFiles = stringResource(R.string.share_save_to_files),
    saved = stringResource(R.string.share_saved),
    saveFailed = stringResource(R.string.share_save_failed),
    saving = stringResource(R.string.share_saving),
    moreApps = stringResource(R.string.share_more_apps),
    file = stringResource(R.string.share_file),        // «File ZIP» sotto il nome
    preparingFile = stringResource(R.string.share_preparing),
    // e, se succede qualcosa: fileMissing, fileUnreadable, fileTooLarge, fileNoSpace
  )
  FluidFeedbackHost(rememberFluidFeedbackState(config, lab = lab), labels = words, shareLabels = share, content = content)
}

// La riga delle impostazioni vuole le stesse parole
FluidFeedbackRow(labels = fluidFeedbackLabels(FeedbackWords))

// La sezione dell'app, nell'Application
FluidDiagnostics.addSection("soloist", titleRes = R.string.soloist_log) { soloistDiagnostics.dump() }
```

Fuori da una composizione: `FluidFeedbackLabels.fromResources(context, FeedbackWords)`, per esempio per
`FluidFeedbackFile.writeToFile(context, draft, info, labels = …)`.

**Le voci che si vedono sullo schermo** (da tradurre per prime): `title`, `rowSubtitle`, `whatsWrong`,
`whatsWrongPlaceholder`, `screenshot`, `capturePage`, `pickPhoto`, `markAgain`, `removeScreenshot`,
`screenshotDescription` (la dice TalkBack), `screenshotWarning`, `captureHint`, `captureAction`, `captureCancel`,
`markTitle`, `sends`, `sendsScreenshot`, `sendsDevice`, `sendsExperiments`, `sendsCrashes`, `sendsLog`,
`appSectionDetail`, `showWhatSends`, `hideWhatSends`, `credit`, `creditPlaceholder`, `sendFile`, `failed`, `whatsapp`, e
con GitHub `openIssue` e `issueFootnote`.

**Le voci del rapporto** (`LEGGIMI.txt` e la issue; le seconde si vedono anche in «Mostra tutto quello che parte»):
`noDescription`, `untitled`, `fileTitle`, `where`, le righe `row…`, `appearanceLight`, `appearanceDark`, `experiments`,
`crashes`, `log`, `logSummary`, `issueScreenshotHint`, `issueCredit`, `issueCreditAnonymous`, `fileCredit`,
`readme…`, `appSection…`. Un'app può **non darle** se preferisce leggere i rapporti in inglese; allora anche l'anteprima
nel foglio è in inglese.

`close`, `sendFileDetail`, `openIssueDetail`, `preparing`, `thanks` e `issueScreenshotSaved` oggi il foglio non le mostra.

**I pezzi variabili** (numerati, così ogni lingua li mette dove vuole):

| voce | com'è la risorsa |
|---|---|
| `sendsExperiments`, `sendsCrashes`, `sendsLog`, `logSummary` | `<plurals>`, `%1$d` il numero |
| `readmeLog` | `<plurals>` sulle righe, `%1$s` il file e `%2$d` le righe |
| `issueScreenshotSaved`, `issueScreenshotHint`, `readmeJson`, `readmeScreenshot` | `%1$s` il nome del file |
| `issueCredit` / `issueCreditAnonymous` | `%1$s` il nome e `%2$s` l'app / `%1$s` l'app |
| `fileCredit` | `%1$s` il nome |
| `appSectionPending`, `appSectionTimedOut` | `%1$d` i caratteri / i secondi |
| `appSectionFailed` | `%1$s` il tipo di errore |
| `appSectionCut` | `%1$d` i caratteri dati, `%2$d` quelli tenuti |
| `readmeAppSection` | `%1$s` il file, `%2$s` il nome della sezione |
| `appearanceLight`, `appearanceDark` | `%1$d` la misura del testo; il segno di percento si scrive `%%` («hell · Text %1$d %%», in turco «%%%1$d») |

Cose da sapere:

- **Una voce data vale in tutte le lingue**: va in `values/` e in ogni `values-…`, italiano compreso.
- **`.copy(…)` funziona ancora** (`FluidFeedbackLabels.of(fluidLanguage()).copy(title = stringResource(…))`), ma solo con le
  risorse la data di `LEGGIMI.txt` e le maiuscole del file seguono la lingua delle parole (`FluidFeedbackLabels.locale`).
- **Le maiuscole in turco** («Gönderilecekler» → «GÖNDERİLECEKLER»): le testate scritte dall'app salgono con la lingua del
  telefono (o scelta per l'app) nel foglio e, con le risorse, anche nel file; quelle di serie dell'engine come prima.
- **La lingua cambiata a foglio aperto** rifà la raccolta: i nomi delle funzioni e delle sezioni passano alla lingua nuova,
  la bozza resta.
- **Nel file per i programmi** (`segnalazione.json`) la riga `appearance` resta nelle parole dell'engine; i nomi dei file
  nello ZIP (`LEGGIMI.txt`, `registro.txt`, `Segnalazione-<app>-….zip`) non si traducono.
- Il nome di una sezione data con `titleRes` si legge con un `Context`: «Segnala un problema» lo fa da sé;
  `FluidReportSections.collect` chiamato dall'app, che non ne ha, mette la chiave al posto del nome.
- **Il disegno sullo screenshot** (`engine-ink`) ha parole sue, oggi solo italiane e inglesi: di qui l'app può dargli solo il
  titolo (`markTitle`).
- Le parole comuni dell'engine (per esempio il tasto che svuota un campo) si danno come sempre con `LocalFluidLabels`.
- **Le lunghezze.** Il foglio si adatta: se una parola non sta in «Cattura»/«Dalle foto» l'etichetta va sotto l'icona (o i
  tasti si impilano), «Togli» va sotto «Segna», e nella capsula, quando `captureAction` scritto non ci sta, resta la sua
  icona (TalkBack legge la parola) col `captureHint` per intero. Conviene comunque un `captureHint` corto. Col testo al
  doppio una parola composta lunga nel nome di una riga (una sezione «Soloist-Protokoll») va a capo dentro la parola: le
  righe non sillabano.

## Le sezioni dell'app (F8.94)

Un'app può aggiungere a «Segnala un problema» un testo suo: il registro di un motore (il primo uso è Soloist in
Fluidify), lo stato di una sincronizzazione, le ultime risposte di un servizio. Si registra **una volta, nell'`Application`**:

```kotlin
// Fluidify: il registro di Soloist. La funzione si chiama solo quando l'utente manda la segnalazione.
FluidReportSections.add("soloist", title = "Soloist log", titleItalian = "Registro di Soloist") {
  soloistDiagnostics.dump() // una riga per evento, già senza chiavi e senza il nome dell'account
}
// Quando Soloist si spegne e il suo registro non serve più:
FluidReportSections.remove("soloist")
```

`FluidDiagnostics.addSection` e `removeSection` sono la stessa cosa, per chi ha `engine-diagnostics`. Il registro delle
sezioni (`FluidReportSections`, pacchetto `dev.antigravity.fluidengine.diagnostics`) sta in `engine-foundation`, quindi c'è
anche senza la diagnostica. Un'app che non aggiunge niente non vede nessun cambiamento.

- **Quando si chiede il testo.** Solo quando l'utente tocca «Manda un file» o «Apri una issue su GitHub» (e quando
  l'app chiama `FluidFeedbackFile.writeToFile`). Aprire il foglio, o «Mostra tutto quello che parte», non chiama niente.
  La funzione gira in sottofondo (`Dispatchers.IO`), mai sul filo principale.
- **Nel foglio** c'è un interruttore per sezione, acceso, col nome scelto dall'app e la frase che dice che il testo si
  prende quando si manda. Spento, la funzione non si chiama e la sezione non entra da nessuna parte. La scelta resta
  dopo una rotazione.
- **I limiti.** `MaxSectionChars` 24 000 caratteri per sezione, `MaxTotalChars` 64 000 per tutte insieme (le corte
  restano intere, le lunghe si dividono il resto), `TimeoutMillis` 2 secondi per la funzione (le sezioni si chiedono
  insieme). Il taglio tiene un quarto dall'inizio e il resto dalla fine, **ed è scritto nel testo** e nel foglio del file.
- **Se qualcosa va storto** la segnalazione parte lo stesso: la sezione dice che non ha risposto in tempo, che era
  vuota o che ha dato un errore (solo il tipo dell'errore, mai il messaggio). Una funzione bloccata non si rilancia
  finché la prima chiamata gira ancora.
- **Dove va il testo.** Nello ZIP un file per sezione, `sezione-<chiave>.txt`, nominato in `LEGGIMI.txt`, e in
  `segnalazione.json` il campo `appSections` (`key`, `title`, `status`, `text`, `error`). Nella issue un blocco
  richiudibile per sezione; se l'indirizzo è troppo lungo si toglie prima il registro, poi si accorciano le sezioni
  **tenendo la fine**, poi vengono gli arresti e la frase.
- **Non va nei rapporti automatici** della diagnostica, né sul server: quelli sono senza contenuti, e un testo libero
  può portare cose che nessun filtro riconosce.

### Cosa deve fare chi scrive il testo

Il testo passa da `FluidPrivacyScrubber` (mail, telefoni, IBAN, carte, codici fiscali, IP, chiavi, token, id, percorsi,
file), **prima** del taglio. Il filtro riconosce le forme, non il senso:

- **Un nome, un nome utente, il titolo di un brano non li riconosce**: li toglie l'app. Una riga come «logged in as
  marta» va riscritta («logged in») prima di darla.
- **Un hash o un id lungo diventa «[...]»** (da 24 caratteri esadecimali in su, un SHA-256 intero per esempio): se serve
  riconoscerlo, scriverne un pezzo (i primi 12).
- **Un numero lungo sembra un telefono**: un orario in millisecondi dall'epoca sparisce. Le date e le ore scritte
  (`2026-12-03 12:00:01.123`, `3/12/2026, 18:05`) restano.
- **Una riga per evento.** Un pezzo senza spazi di più di 1 000 caratteri (un blocco in base64, un JSON compatto) si
  toglie per intero; un testo enorme si riduce a righe intere prima del filtro.
- La funzione deve essere svelta e non toccare l'interfaccia: legge quello che ha già in memoria o in un file suo.

## I dati personali

- Il registro (`FluidLog`) esce solo filtrato (`FluidPrivacyScrubber`: mail, telefoni, IBAN, carte, codici fiscali, IP,
  chiavi e token, id, percorsi e parametri degli indirizzi, file). La frase dell'utente e il nome passano dallo stesso
  filtro: **la issue è pubblica**.
- Gli arresti portano solo l'ora, il tipo e il primo passaggio del codice dell'app.
- Lo screenshot non si può filtrare: lo segna l'utente, e il foglio glielo dice.

## La issue su GitHub

`FluidFeedbackText.issueUrl` scrive `https://github.com/<owner>/<repo>/issues/new?title=…&body=…` (lo spazio come `%20`,
mai `+`). GitHub rifiuta gli indirizzi troppo lunghi: oltre `MaxIssueUrlLength` (7 500 caratteri) si tolgono prima gli
eventi più vecchi, poi gli arresti, poi la coda della frase. Le etichette nell'indirizzo (`labels`) valgono solo per chi
può già etichettare la repo; un modello della repo (`template = "segnalazione.md"`, in `.github/ISSUE_TEMPLATE/`) le mette
a tutti. **La repo dev'essere pubblica**, o chi segnala vede un 404.

## Trappole

- **Una sezione dell'app e il testo fuori dal foglio** (F8.94): `FluidFeedbackInfo.collect` elenca le sezioni senza
  chiederne il testo, e `FluidFeedbackText.issueBody`/`issueUrl` e `FluidFeedbackFile.entries` lo lasciano fuori finché
  non c'è. Chi scrive la propria interfaccia chiama prima `info.collectAppSections(draft)` (sospesa), e usa quello che
  torna; `writeToFile` lo fa da sé.
- **Una sezione registrata in una pagina**, invece che nell'`Application`, manca se l'utente segnala prima di averla
  aperta, e resta dopo che la pagina è chiusa (col suo ViewModel dentro la funzione).
- **`FluidFeedbackHost` una volta sola, alla radice** (dentro `FluidTheme`, attorno al `FluidNavHost`): la capsula deve
  restare sopra mentre l'utente cambia pagina. Il foglio e il foglio Condividi sono portali: serve il
  `FluidGlassModalHost`.
- **WhatsApp in cima** solo se è installato: il manifesto del modulo dichiara `com.whatsapp` e `com.whatsapp.w4b` in
  `<queries>` (da Android 11 un'app vede solo i pacchetti che dichiara). Senza, WhatsApp resta in «Altre app…».
- **Lo ZIP sta nella cartella del foglio Condividi** (`FluidShareFiles`, nella cache): Android la svuota quando serve, e
  `FluidShareFiles.clean` toglie le uscite di più di un giorno. Il tipo è `application/zip` (`FluidFeedbackFile.MimeType`).

## Prove

- `engine-feedback/src/test` (Robolectric): `FluidFeedbackTest` (cosa si raccoglie, col registro filtrato e le funzioni
  in prova; la issue precompilata coi ringraziamenti; quello che è spento non parte; il tetto dell'indirizzo che toglie
  prima gli eventi più vecchi; lo ZIP con `LEGGIMI.txt` per primo, il JSON, lo screenshot al byte e il registro pulito; le
  parti spente che non sono in nessun file; **i dati personali tolti anche dentro lo ZIP**; i nomi dei file).
  R3 (review `sol-ai`): `FluidFeedbackR3Test` (gli IPv6 compressi che non entrano nello ZIP, dal registro, dalla frase e
  negli indirizzi web; lo screenshot di lavoro che se ne va con la bozza, e il file dell'app che resta; «L'app e il
  telefono» spento senza i dati dell'app, acceso con tutti).
- `sample/src/testDebug/.../novita/F8p24OriginalScreenshotsR4Test.kt` (R4): «Togli» e la conferma di «Segna»
  conservano il PNG dell'app al byte e tolgono la copia di lavoro che esce dalla bozza.
- `engine-feedback/src/test/.../FluidFeedbackR7Test.kt` (R7): la miniatura non tiene aperto il PNG (in Robolectric
  `BitmapFactory.decodeFile` lo lascia aperto fino al garbage collector, e su Windows un file aperto non si cancella).
- `sample/src/testDebug/.../novita/F8p24FeedbackR3Test.kt` (R3): lo screenshot di un processo morto si cancella alla
  riapertura del foglio, quello di questo processo resta.
- `sample/src/testDebug/.../novita/F8p24DiagnosticsUiTest.kt`: il foglio chiuso finché non lo si chiede, i tasti spenti
  senza frase, l'anteprima di quello che parte coi dati tolti, l'interruttore che toglie gli eventi, la issue aperta nel
  browser già scritta, lo ZIP che arriva al foglio Condividi coi dati tolti (R7: la prova aspetta il foglio pronto, non solo il
  file, che c'è già mentre si scrive), la capsula della cattura e «Annulla».
- F8.94, le sezioni dell'app: `engine-foundation/src/test/.../F8p94ReportSectionsTest.kt` (JVM: la funzione si chiama
  solo alla raccolta, i limiti di misura e di tempo, l'errore, più sezioni insieme, i dati personali e le date),
  `engine-diagnostics/src/test/.../F8p94AddSectionTest.kt` (i rapporti automatici non la chiamano),
  `engine-feedback/src/test/.../F8p94FeedbackSectionsTest.kt` (lo ZIP, il JSON, la issue e il suo tetto, le parole),
  `sample/src/testDebug/.../novita/F8p94AppSectionUiTest.kt` (il foglio: l'interruttore, la chiamata solo all'invio,
  l'attesa, il foglio chiuso a metà; catture in `sample/build/f8-94-catture/`) e `LeggeraTest` (senza diagnostica).
- R7-C4: `sample/src/testDebug/.../novita/R7c4FeedbackUiTest.kt` (il foglio riaperto: la funzione accesa o spenta e la
  sezione registrata fra due aperture si vedono alla seconda; la issue e lo ZIP di un invio lasciato a metà non saltano
  fuori sull'apertura nuova e la sua bozza resta).
- F8.98, le lingue dell'app: `engine-feedback/src/test/.../F8p98FeedbackWordsTest.kt` (le parole dalle risorse, il nome
  di una sezione con `titleRes`, la riga «Aspetto», le maiuscole), `engine-diagnostics/src/test/.../F8p98AddSectionResTest.kt`
  e `sample/src/testDebug/.../novita/F8p98FeedbackLanguagesUiTest.kt` (il foglio intero in tedesco e turco, quello che sente
  TalkBack, il file, la lingua che l'app non ha, il cambio di lingua a foglio aperto, il testo al doppio; catture
  `segnala-*.png` in `sample/build/f8-98-catture/`).
- R36: `engine-feedback/src/test/.../R36FeedbackWipeAndLaunchTest.kt` (il wipe che azzera lo stato e aspetta la pulizia,
  anche chiamato da un altro filo; lo ZIP e la copia in Download annullati senza resti; `onBeforeExternalLaunch` prima di
  ogni lancio esterno, anche dentro il foglio Condividi; la segnatura senza `engine-ink` interrotta da un wipe, con
  `-PfluidFeedbackInk=false`).
- Sul tablet (F8.24): la segnalazione con lo screenshot segnato e il foglio Condividi verso WhatsApp senza inviare.

## Uscire dall'app e wipe (R36)

- **`onBeforeExternalLaunch`** di `FluidFeedbackHost` si chiama **subito prima** di ogni passaggio a un'altra app: il
  selettore di «Dalle foto», il browser della issue, l'azione «WhatsApp» e (CV-03b) le strade del foglio Condividi dello
  ZIP: «Altre app…», la fila delle app Pampa e «Salva in File». Mai all'apertura del foglio o del foglio Condividi,
  né per Copia o il QR. Un'app con `FluidAppLock` ci mette `lock.allowLeaving()`; di serie non fa niente.
- **`resetOnWipe()`** chiude tutto, cambia l'apertura (un invio dell'apertura di prima non tocca più niente), dimentica
  bozza, screenshot di lavoro, informazioni e foglio Condividi, e annulla gli invii in corso. **`resetAndAwaitExports()`**
  fa lo stesso e torna solo quando gli invii annullati hanno finito di pulire (lo ZIP a metà, il PNG della segnatura): è
  quella da chiamare prima di svuotare la cache. Si chiama da qualunque filo: il reset e l'annullamento passano sempre dal
  thread principale (`Dispatchers.Main.immediate`), l'attesa no.
- Il salvataggio dello screenshot (con la segnatura o, senza `engine-ink`, così com'è) è uno di questi invii: un wipe a
  scrittura in corso lo annulla, il PNG si cancella e il foglio non si riapre.

## Senza diagnostica e senza disegno (F8.69, K-07.11)

`engine-diagnostics` può mandare dati in rete (se l'app gli dà un indirizzo) ed `engine-ink` porta una libreria nativa: un'app
che non li vuole (una tastiera) non deve trascinarli. **Entrano se il progetto c'è nel `settings.gradle` dell'app** (quello che
scrive `engine-install.ps1`), come prima; **se non c'è**, `engine-feedback` si compila e funziona senza:

| modulo assente | cosa cambia nella segnalazione | cosa resta uguale |
|---|---|---|
| `engine-diagnostics` | niente ultimi arresti e niente registro nello ZIP e nella issue (senza il modulo nessuno li scrive); `FluidFeedbackInfo.collect` li lascia vuoti | il testo, lo ZIP (`LEGGIMI.txt`, il JSON, lo screenshot), la issue, le sezioni dell'app (`FluidReportSections`), il **filtro dei dati personali** (sta in `engine-foundation`) |
| `engine-ink` | lo screenshot entra **com'è**, senza la segnatura col dito; il tasto «Segna di nuovo» non c'è | la cattura, «Dalle foto», la miniatura, l'anteprima |

- **Le firme sono quelle di prima.** Il tipo `FluidFeedbackDiagnostics` (nelle firme di `rememberFluidFeedbackState` e di
  `FluidFeedbackInfo.collect`) **è** `FluidDiagnostics` quando il modulo c'è; quando non c'è, il parametro `diagnostics` resta e può
  valere solo `null`. Una chiamata che non lo nomina compila in tutti e due i casi.
- **Il «modulo presente».** `FluidFeedbackModules.hasDiagnostics` e `FluidFeedbackModules.hasInk` dicono cosa c'è in questa app
  (per una pagina di impostazioni che descrive cosa parte). Si decide quando l'app si compila, non a runtime: nessuna strada
  tocca una classe che manca.
- **Per averli:** `engine-install.ps1 -AppRoot . -Modules engine-feedback,engine-diagnostics,engine-ink`. Un'app che li ha già
  (nel suo `settings.gradle` e in `engine.modules`) li ha ancora: non cambia niente finché non rilancia l'installazione senza
  chiederli. Chiedendo **solo** `engine-feedback` lo script lo dice (in giallo) e non li include.
- **La prova:** `tools/qa/app-leggera` è un'app finta che usa `engine-feedback` **senza** i due moduli e senza le dichiarazioni
  di condivisione di `engine-ui`; `verifica.ps1` ne controlla il manifest unito e le dipendenze, e `LeggeraTest` gira la
  segnalazione per davvero (le classi dei due moduli non ci sono, lo ZIP si scrive).
- **Le prove del modulo senza disegno (R36):** `gradlew -PfluidFeedbackInk=false :engine-feedback:testDebugUnitTest` sceglie
  `src/noInk` anche nel build dell'engine; le prove della segnatura senza `engine-ink` (`fw03_noInkMarkup…` in
  `R36FeedbackWipeAndLaunchTest`) girano solo così, nel build normale si saltano.

**Trappole.** *Sintomo:* «Segna di nuovo» e la segnatura sono spariti dopo l'aggiornamento. *Causa:* l'app rilanciata
l'installazione chiedendo il solo `engine-feedback`, e `engine-ink` non è più nel `settings.gradle`: aggiungilo a `-Modules`.
*Sintomo:* `FluidFeedbackDiagnostics` è `Nothing` nell'IDE. *Causa:* `engine-diagnostics` non è nel build; è voluto.

## Dove guardare

`engine-feedback/src/main/kotlin/dev/antigravity/fluidengine/feedback/`: `FluidFeedback.kt` (la configurazione, la bozza,
cosa si raccoglie, il testo e l'indirizzo della issue), `FluidFeedbackFile.kt` (lo ZIP, Download, la cattura con
`PixelCopy`), `FluidFeedbackUi.kt` (lo stato, l'ospite, la capsula, il foglio, la riga), `FluidFeedbackLabels.kt` (le
parole) e `FluidFeedbackLabelResources.kt` (gli id delle parole dell'app), `FluidFeedbackModules.kt` (cosa c'è in questo
build). Le due cartelle scelte da `build.gradle` secondo i moduli presenti:
`src/diagnostics` o `src/noDiagnostics` (`FeedbackDiagnostics.kt`: la coda degli arresti, il registro) e `src/ink` o `src/noInk`
(`FeedbackMarkup.kt`: la segnatura dello screenshot).

Installazione: `engine-install.ps1 -AppRoot . -Modules engine-feedback` (opt-in; porta `engine-ui` e `engine-foundation`; con
`,engine-diagnostics,engine-ink` in più, i due facoltativi: dalla F8.69 non si portano più dietro). Nel `build.gradle` dell'app:
`implementation project(':engine-feedback')`.
