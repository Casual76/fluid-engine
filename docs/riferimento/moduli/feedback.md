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
| gli ultimi arresti nella segnalazione | la diagnostica installata nel processo (di serie `FluidDiagnostics.get()`); serve `engine-diagnostics` nel build |
| una segnalazione **senza** diagnostica e senza disegno (una tastiera) | non includere `engine-diagnostics` ed `engine-ink` nel `settings.gradle`: funziona, lo screenshot entra com'è; `FluidFeedbackModules` dice cosa c'è |
| il testo o l'indirizzo della issue lontano dal foglio | `FluidFeedbackText.issueBody(draft, info)`, `FluidFeedbackText.issueUrl(draft, info, github)` |
| lo ZIP lontano dal foglio | `FluidFeedbackFile.writeToFile(context, draft, info)`; i file senza scrivere niente: `FluidFeedbackFile.entries(draft, info, screenshot)` |
| le parole in inglese | `FluidFeedbackLabels.english()` |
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
   arresti e gli ultimi eventi del registro **coi dati personali tolti**; «Mostra tutto quello che parte» mostra il
   testo esatto. Spento vuol dire che non c'è, né nel file né nella issue. Con «L'app e il telefono» spento resta solo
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
- Sul tablet (F8.24): la segnalazione con lo screenshot segnato e il foglio Condividi verso WhatsApp senza inviare.

## Senza diagnostica e senza disegno (F8.69, K-07.11)

`engine-diagnostics` può mandare dati in rete (se l'app gli dà un indirizzo) ed `engine-ink` porta una libreria nativa: un'app
che non li vuole (una tastiera) non deve trascinarli. **Entrano se il progetto c'è nel `settings.gradle` dell'app** (quello che
scrive `engine-install.ps1`), come prima; **se non c'è**, `engine-feedback` si compila e funziona senza:

| modulo assente | cosa cambia nella segnalazione | cosa resta uguale |
|---|---|---|
| `engine-diagnostics` | niente ultimi arresti e niente registro nello ZIP e nella issue (senza il modulo nessuno li scrive); `FluidFeedbackInfo.collect` li lascia vuoti | il testo, lo ZIP (`LEGGIMI.txt`, il JSON, lo screenshot), la issue, il **filtro dei dati personali** (sta in `engine-foundation`) |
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

**Trappole.** *Sintomo:* «Segna di nuovo» e la segnatura sono spariti dopo l'aggiornamento. *Causa:* l'app rilanciata
l'installazione chiedendo il solo `engine-feedback`, e `engine-ink` non è più nel `settings.gradle`: aggiungilo a `-Modules`.
*Sintomo:* `FluidFeedbackDiagnostics` è `Nothing` nell'IDE. *Causa:* `engine-diagnostics` non è nel build; è voluto.

## Dove guardare

`engine-feedback/src/main/kotlin/dev/antigravity/fluidengine/feedback/`: `FluidFeedback.kt` (la configurazione, la bozza,
cosa si raccoglie, il testo e l'indirizzo della issue), `FluidFeedbackFile.kt` (lo ZIP, Download, la cattura con
`PixelCopy`), `FluidFeedbackUi.kt` (lo stato, l'ospite, la capsula, il foglio, la riga), `FluidFeedbackLabels.kt`,
`FluidFeedbackModules.kt` (cosa c'è in questo build). Le due cartelle scelte da `build.gradle` secondo i moduli presenti:
`src/diagnostics` o `src/noDiagnostics` (`FeedbackDiagnostics.kt`: la coda degli arresti, il registro) e `src/ink` o `src/noInk`
(`FeedbackMarkup.kt`: la segnatura dello screenshot).

Installazione: `engine-install.ps1 -AppRoot . -Modules engine-feedback` (opt-in; porta `engine-ui` e `engine-foundation`; con
`,engine-diagnostics,engine-ink` in più, i due facoltativi: dalla F8.69 non si portano più dietro). Nel `build.gradle` dell'app:
`implementation project(':engine-feedback')`.
