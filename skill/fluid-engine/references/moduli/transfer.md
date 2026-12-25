# engine-transfer

**Il centro trasferimenti** (F8.20, idea `centro-trasferimenti`): una coda sola e **persistita** per gli scaricamenti e i
caricamenti lunghi. Va avanti con l'app chiusa (WorkManager col servizio in primo piano di tipo `dataSync`) e riprende dopo
un riavvio; si mette **in pausa e riprende davvero** (`Range` e `If-Range` per gli scaricamenti, pezzi con `Content-Range`
per i caricamenti); rispetta le **condizioni** (solo Wi-Fi, solo in carica, e la regola di `FluidConditions`: chi non può
partire aspetta, dice il perché e offre «Fallo comunque»); mostra la **velocità e il tempo che manca**; un errore ha il suo
**motivo** e si riprova. Pacchetto `dev.antigravity.fluidengine.transfer`. **Opt-in**, senza interfaccia: la pagina
«Trasferimenti» e la pillola stanno in `engine-ui` ([elementi-dinamici](../componenti/elementi-dinamici.md)) e leggono il
modello di [foundation](foundation.md) (`FluidTransferItem`).

**Apple.** Le sessioni in sottofondo di `URLSession` e gli elenchi di download di Safari e dell'App Store.

**Le operazioni sui file** (Copia, Sposta, Comprimi, Estrai: F8.33) non passano da questa coda: le fa l'app con una coda
sua e le mostra nella stessa pagina col verso giusto (`FluidTransferDirection.Copy`…, [foundation](foundation.md)). Questa
coda resta della rete. Lo stesso le altre di F8.36 (Elimina nel cestino, Ripristina, Svuota, Proteggi, Pubblica, Taglia) e
quelle dell'app (`FluidTransferDirection.custom`).

**Il primo cliente** è Pampa Store (gli APK delle app, con pausa e ripresa veri); poi MyCloud Gallery (foto e video in
sottofondo), Fluidify (brani per l'ascolto offline), Universal Converter e Pampa Mail (file e allegati grandi). L'app dice
**cosa** scaricare, **dove** metterlo e **le credenziali** per farlo; il resto è dell'engine.

Catalogo delle firme: [`../api/transfer.md`](../api/transfer.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la coda in un'app (su disco, WorkManager, condizioni del telefono) | `FluidTransfers.open(context, authorizer = …)` una volta (di solito nell'`Application`) |
| scaricare un file grande, anche solo col Wi-Fi | `transfers.enqueue(FluidTransferRequest.download(url, File(…), title, expectedBytes = …, sha256 = …, wifiOnly = true))` |
| caricare un file grande che riprende a pezzi | `FluidTransferRequest.upload(url, file, title, resumable = true)` (il server parla il protocollo delle sessioni riprendibili di Cloud Storage/Drive) |
| le credenziali (non si salvano) | `FluidTransferAuthorizer { request -> mapOf("Authorization" to token()) }` |
| la pagina «Trasferimenti» | `FluidTransfersPage(transfers.items.collectAsState().value, controls = transfers)` (engine-ui) |
| i trasferimenti nella pillola | `FluidTransferActivity(attivita, transfers.overview…, transfers)` (engine-ui) |
| pausa, riprendi, riprova, «Fallo comunque», annulla | `transfers.pause(id)`, `resume`, `retry`, `force`, `cancel`, `remove`, `clearFinished` (tornano subito) |
| fuori dall'app la notifica viva di `engine-notify` (un Live Update su Android 16) | `val live = FluidNotify.get(this).liveUpdates` e `FluidTransfers.open(this, notifications = LiveTransferNotifications(live, live::foreground))` |
| una notifica mia | `FluidTransfers.open(context, notifications = …)` o `transfers.notifications = …` (`FluidTransferNotifications`) |
| la coda nella mia `Application`, per il lavoro che riparte a app chiusa | `class App : Application(), FluidTransferHost { override val fluidTransfers by lazy { FluidTransfers.open(this, …) } }` |
| provarla senza telefono | `FluidTransfers(InMemoryFluidTransferStore(), conditions = { … }, conditionChanges = null)` e `runQueue()` contro un server di prova |
| dopo un file sbagliato (impronta o peso) un solo nuovo scaricamento, poi l'errore (R38 · E-122) | `FluidTransferRequest.download(…, sha256 = …, maxIntegrityRetries = 1)` |
| rimettere in coda con condizioni nuove un trasferimento non riuscito, in conflitto o da controllare (R38 · E-123) | `transfers.enqueue(request, replaceFailed = true)` (di serie `false`: resta com'è, come prima) |
| file da scaricare col consenso, tenuti per impronta, con «togli» e la pulizia (R38 · E-117) | `FluidResourcePacks.open(context, FluidResourceCatalog(…))`, `install(id, FluidResourceConsent.givenByUser(peso))`, `files(id)` |
| cambiare le condizioni di un trasferimento non finito senza perdere il file a metà (i dati mobili appena concessi) | `transfers.updateConditions(id) { it.copy(wifiOnly = false) }` (poi `resume(id)` se era in pausa) |
| uno scaricamento grande chiesto con un tocco, da Android 14 senza il tetto di `dataSync` (R38) | `transfers.enqueue(…)` e poi, dal tocco, `FluidTransferUserJobs.start(context, estimatedBytes = …)` |

## Come funziona

**La coda.** Ogni trasferimento è un `FluidTransferRecord` (la richiesta e dove è arrivato) salvato in SQLite della
piattaforma (`SqliteFluidTransferStore`, in `noBackupFilesDir`; niente Room). Si legge al primo uso, fuori dal thread
principale; un trasferimento trovato «in corso» in una coda appena letta era stato interrotto (il processo è morto) e riparte.
Lo stato si scrive subito; l'avanzamento ogni 2 s (`persistIntervalMillis`), mai a ogni pezzo.

**Il giro.** `runQueue()` prende, uno alla volta e nell'ordine d'arrivo, i trasferimenti in coda o in attesa; per ognuno chiede
il permesso alle condizioni (`conditions().allows(request.work, needs, force)`); chi non può partire diventa `Waiting` col suo
perché. Durante un trasferimento il permesso si richiede ogni secondo: il Wi-Fi che se ne va lo ferma in `Waiting` (e
riprende da dov'era quando torna). Lo fa girare `FluidTransferWorker` (WorkManager), che alla fine mette il giro dopo coi
vincoli di chi aspetta (`FluidTransferPlan`: una rete che non costa per `Metered`, `NotWifi`, `Roaming`, `DataSaver`; la carica
per `NotCharging`; un'attesa di 15 minuti per ciò che WorkManager non sa esprimere: risparmio energetico, calore, «Usa pochi
dati»). Con l'app viva un cambio delle condizioni rimette in coda subito chi può partire. Quando la coda resta senza niente
da fare (chi aspettava è stato annullato o tolto) il piano vuoto (`idle`) toglie anche il giro rimandato da WorkManager:
nessun lavoro resta in coda a girare a vuoto.

**Lo scaricamento.** Scrive in un file a metà suo, accanto al file (`FluidTransfers.partFile(request)`:
`notes.apk.3f2a9c41d07b.part`, col nome del file e un'impronta dell'id; due richieste verso lo stesso file non si cuciono), e
rinomina alla fine (un file mezzo scritto col nome giusto è indistinguibile da uno completo). Alla ripresa chiede
`Range: bytes=N-` con `If-Range` (l'`ETag` forte o il `Last-Modified` del primo scaricamento): `206` col `Content-Range` giusto,
lo stesso validatore e lo stesso totale → continua; `206` con un altro validatore o un altro totale (un server che ignora
`If-Range`) → ricomincia da capo; `200` → il server non riprende (o il file è cambiato): ricomincia da capo, e la riga lo dice
(«Ricomincia da capo dopo una pausa»); `416` con il file già intero → finito. `Accept-Encoding: identity` sempre (con gzip la
lunghezza e i `Range` sarebbero del contenuto compresso). Alla fine: il peso atteso e l'impronta SHA-256, se l'app li dà. Una
pausa o un annullamento arrivati prima che il file prenda il nome definitivo (anche all'ultima lettura, sul ramo `416`, durante
la verifica SHA-256 o mentre il lavoro sta entrando in esecuzione) valgono sempre: il parziale non diventa il file e viene tolto
su annullamento; dopo la rinomina definitiva il file resta completo, lo stato dice `Completed`, e `remove` non cancella mai il
file già completo né blocca il canale dei comandi (R39.5 · T9, `R395T9CancelTransferTest`).

**I rinvii** si seguono a mano, fino a cinque, anche quelli che cambiano protocollo (un host di release che passa al suo CDN),
relativi compresi; il `308` è un rinvio come gli altri, tranne per i pezzi dei caricamenti (`Content-Range`), dove è la conferma.
**Le credenziali dell'authorizer (tutte le sue intestazioni) vanno solo allo stesso server**: un rinvio verso un'altra origine
(schema, host o porta: «release → CDN con l'indirizzo firmato») le lascia indietro e non tornano nei salti dopo, come fanno i
browser e OkHttp. Un rinvio da https a http, o verso un protocollo che non è http, non si segue: è un errore del server, senza
nuovi tentativi.

**Le ricevute (R4).** Al `303 See Other` di un caricamento segue una lettura `GET` senza il corpo e le sue
intestazioni. Se la ricevuta manca o fallisce, la coda mostra un errore e aspetta una decisione prima di ritentare.
Un rinvio che conserva il corpo si segue solo nella stessa origine.

**Il caricamento.** Di serie un invio solo (`PUT` o `POST`): dopo una pausa ricomincia. Con `resumable = true` a pezzi da 2 MiB
(multipli di 256 KiB) con `Content-Range: bytes a-b/N`; ogni pezzo riceve `308` con il `Range` confermato; dopo una pausa o un
riavvio si chiede al server a che punto è (un `PUT` vuoto con `Content-Range: bytes *` e il totale). Un server che non tiene i
pezzi (tre `308` senza progresso) è un errore.

**La pausa vera.** `pause(id)` chiude la connessione dal thread di chi chiama: una lettura bloccata su un server lento si
ferma subito, il file a metà resta, e `resume(id)` riparte con `Range`. Lo stesso quando il sistema ferma il lavoro
(l'annullamento chiude la connessione): il trasferimento torna in coda da dov'era, a meno che prima non fosse già arrivato un
`cancel` o una `pause` (o la rinomina definitiva non fosse già compiuta), che mantengono il loro stato (R39.5 · T9).

**La velocità e il tempo che manca.** Una media che dimentica piano (costante di tempo 3 s, a occhio), misurata ogni 200 ms;
il tempo che manca compare dopo 2 s di misure. All'interfaccia arrivano quattro volte al secondo (`progressIntervalMillis`);
la pagina li mostra una volta al secondo.

**Gli errori.** `FluidTransferFailure`: la rete (`network`, si riprova), il server (`server(code)`: 5xx, 429 e 408 si riprovano),
il file che non c'è (`notFound`), l'accesso negato (`unauthorized`), il disco (`storage`: anche **il disco pieno a metà**, che non
è la rete e non si riprova da solo; il file a metà resta e «Riprova» riprende da lì), il file diverso da quello atteso
(`integrity`). Un trasferimento non riuscito ha l'ora di fine (`finishedAtMillis`), come uno completato o annullato: l'esito del
giro lo conta. Chi si riprova da solo lo fa fino a `maxAutoRetries` (3) con le pause crescenti di WorkManager (30 s
esponenziali), restando «In coda · Nuovo tentativo fra poco (2 di 3)»; poi `Failed` con «Riprova». Una caduta di rete
mentre le condizioni dicono «senza rete» non è un errore: è un'attesa.

**Il servizio in primo piano.** `FluidTransferWorker` chiama `setForeground` con la notifica di
`FluidTransfers.notifications` e il tipo `FOREGROUND_SERVICE_TYPE_DATA_SYNC`; il manifesto del modulo dichiara
`SystemForegroundService` con `foregroundServiceType="dataSync"` e i permessi `FOREGROUND_SERVICE` e
`FOREGROUND_SERVICE_DATA_SYNC` (normali: non si chiedono all'utente). Da Android 12, se il lavoro parte con l'app in
sottofondo, il sistema può rifiutare il primo piano: il lavoro continua lo stesso coi limiti di un lavoro normale. Da
Android 15 `dataSync` ha al più sei ore al giorno: un trasferimento fermato dal sistema riprende da dov'era.

**La notifica: il punto d'aggancio con `engine-notify` (F8.19).** `FluidTransferNotifications.foregroundInfo(context,
overview)` (la notifica del servizio) e `finished(context, overview)` (il giro è finito: chi ha una notifica viva lascia
l'esito; di serie niente): di serie `SimpleTransferNotifications` (androidx.core, canale silenzioso «Trasferimenti», il titolo, «12,4 MB di
48 MB · ancora 17 s», la barra, il tocco che apre l'app; niente stile personalizzato).

**La notifica viva (F8.20b): `LiveTransferNotifications`.** Il punto d'aggancio riempito con l'attività viva di
`engine-notify`, senza dipendere da `engine-notify`: prende il pubblicatore dal modello puro di `engine-foundation`
(`FluidLiveUpdateSink`) e la notifica del servizio da chi la costruisce (`FluidLiveUpdates.foreground`).

```kotlin
class App : Application(), FluidTransferHost {
  override val fluidTransfers by lazy {
    val live = FluidNotify.get(this).liveUpdates                          // engine-notify
    FluidTransfers.open(this, notifications = LiveTransferNotifications(live, live::foreground))
  }
}
```

- L'attività è `FluidLiveKind.Transfer` con l'id `"transfers"` (lo stesso della pillola): chiesta dall'utente, quindi su
  Android 16 diventa un **Live Update** (il gettone nella barra di stato, la barra, la schermata di blocco); prima una
  notifica con l'avanzamento. La traduzione è pura: `FluidTransferOverview.toLiveUpdate(controls)` (il trasferimento in corso
  o «Pampa Notes 2.4 e altri 2», «12,4 MB di 48 MB · ancora 17 s» o il perché dell'attesa, l'avanzamento di tutto, «Pausa» e
  «Annulla» come tasti della notifica, **ma solo se il lavoro li ammette** (F8.80, E-52 di Pampa Archive: `FluidTransferItem.canPause` e
  `canCancel`, come la pagina e la pillola; uno spostamento che non si ferma a metà ha solo «Annulla», uno che va finito non ha tasti).
  Le chiavi dei due tasti (`FluidLiveAction.key`) sono le costanti `FluidTransferPauseKey` (`"pause"`) e `FluidTransferCancelKey`
  (`"cancel"`), pubbliche: chi vuole togliere un tasto o riconoscerlo le confronta, senza scrivere la stringa. Il ripiego deprecato `toLiveUpdate` di `engine-transfer` passa di lì e ha lo stesso comportamento. Prove: `F8p80TransferLiveActionsTest` (`engine-foundation`) e `F8p80LiveActionsAliasTest` (`engine-transfer`)).
- Alla fine del giro l'esito resta (`fluidTransferOutcome`): «Pampa Notes 2.4 scaricato», «3 trasferimenti completati», o
  «… non riuscito»; in silenzio se non è finito niente (chi aspetta o è in pausa lo dice la pagina). Conta solo chi è finito
  in quel giro.
- **Anche per la coda di un’app**. Da F8.46, `toLiveUpdate`, `fluidTransferOutcome` e `TransferNotificationPhrases`
  si importano da `dev.antigravity.fluidengine.foundation.transfer.live`. Lì ci sono già il modello dei trasferimenti e quello
  delle attività vive. Le funzioni preparano i dati e l’app decide quando pubblicarli. I nomi di `engine-transfer` restano
  disponibili come alias deprecati. Dalla F8.36, le funzioni
  parlano anche delle operazioni sui file. Il nome dell'operazione va davanti ai numeri («Estrazione · 3 di 12 file · 50,4
  MB di 120 MB · ancora 17 s»), l'esito la nomina («Estrazione completata: Vacanze.zip», non più «Vacanze.zip
  scaricato»), un'attesa dice la frase dell'app (`waitingPhrase`, «Non sei a casa»), un conflitto si mostra anche da solo
  («Copia · Serve una scelta», senza tasti e, dalla F8.111, senza «In pausa» davanti) e un esito da controllare finito nel giro non passa per riuscito («Da
  controllare: Foto»). Le parole vengono da `TransferNotificationPhrases`: `operation` (di serie quelle di foundation;
  un'app ci aggiunge le sue: `operation = { mie[it] ?: FluidTransferOperationLabels.italian(it) }`), `files`,
  `operationOutcome`, `conflict`, `review`; `text(item)`, `done(item)`, `failed(item)` sono le frasi pronte. Gli
  scaricamenti e i caricamenti dicono quello che dicevano. Prova: `F8p36LiveTransferTest`.
- **La pillola dei trasferimenti non si specchia fuori** (`mirrorOutside`): fuori la mostra già il lavoro, e le notifiche
  sarebbero due. La sincronizzazione di `engine-sync` non passa di qui (se si mostra fuori è `FluidLiveKind.Sync`, che non
  diventa Live Update).

Il permesso delle notifiche (Android 13+) non lo dichiara questo modulo: lo chiede l'app (o `engine-notify`); senza, il
servizio gira lo stesso e il sistema lo mostra fra le app attive.

**Dopo un file sbagliato (R38 · E-122, Pampa Archive).** Un file arrivato con l'impronta o il peso diversi da quelli attesi
è un errore `integrity`, che di serie si riprova da solo come gli altri errori che passano (`maxAutoRetries`, 3: quattro
scaricamenti interi contro un server che dà sempre il file sbagliato). `FluidTransferRequest.maxIntegrityRetries` lo cambia
**per richiesta**: con 1 un solo scaricamento nuovo, da zero (il file a metà è già tolto), poi l'errore; con 0 l'errore
subito; null (di serie) come prima. I file sbagliati si contano **a parte** dagli altri errori: dopo una rete caduta e una
ripresa col `Range` che arriva sbagliata c'è ancora lo scaricamento nuovo da zero. Il conto sta in memoria: dopo la morte
del processo riparte (al più un giro in più per ogni ripartenza). «Riprova» azzera il conto. Il campo sta in una colonna
della coda su SQLite (`max_integrity_retries`) che si aggiunge **all'apertura, solo se manca, senza cambiare la versione
dello schema** (resta 1): una coda della R37 si rilegge tutta col campo vuoto, e un engine della R37 che la riapre (un
ritorno indietro dell'app) la legge e la scrive ancora; una riga riscritta da lui torna alla regola di serie.

**`enqueue` di un id che c'è già (R38 · E-123, Pampa Archive).** Un trasferimento **finito** (completato o annullato) si
sostituisce; uno **in coda, in corso, in attesa o in pausa** resta com'è. Uno **non riuscito, in conflitto o da controllare**
(`Failed`, `Conflict`, `Review`) **di serie resta com'è**, come prima della R38: per riprovarlo con la stessa richiesta c'è
`retry(id)`. Con `enqueue(request, replaceFailed = true)` si sostituisce con la richiesta nuova, da capo (tentativi a zero,
il file a metà di prima tolto): serve a riprovare **con condizioni nuove** (i dati mobili appena concessi, un altro indirizzo)
senza `remove` seguito da `enqueue`.

**I pacchetti di risorse (R38 · E-117, Pampa Archive; sotto i modelli di PampAI, P-38b).** `FluidResourcePacks` tiene i file
di un catalogo (`FluidResourceCatalog` di [foundation](foundation.md): pacchetti con id, versione, licenza e file con
SHA-256, peso e indirizzo **a revisione fissata**, `FluidResourceFile.huggingFace(repo, commit, …)`) in un **deposito per
impronta**: `noBackupFilesDir/fluid-resources/<sha256>`, fuori dal backup; un file in due pacchetti sta una volta sola. Lo
scaricamento passa da questa coda (id `fluid-resource:<sha256>`, peso e impronta attesi, `maxIntegrityRetries = 1`): un file
sbagliato non arriva mai al suo nome.

- **Nessuno scaricamento senza consenso (D-76).** `install(id, consent)` e `installAll(consent)` («scarica tutto») vogliono
  un `FluidResourceConsent.givenByUser(acceptedBytes, mobileData)`: il peso che la persona ha visto e accettato. Se il peso da
  scaricare è di più, `FluidResourceInstall.Consent` e niente in coda; si richiede col peso vero (`bytesToDownload`). Senza
  `mobileData` si aspetta il Wi-Fi; con `mobileData` la rete a consumo va bene. Un consenso nuovo coi dati mobili sblocca anche
  uno scaricamento che aspettava il Wi-Fi o era in pausa: **riprende da dove era**, col file a metà (`updateConditions`).
  `status` e `files` non scaricano mai niente. Il consenso guarda **il peso da scaricare, non il traffico**: una ripresa o il
  nuovo tentativo dopo un file sbagliato possono far passare più byte.
- **Lo spazio** si guarda prima: il peso che manca più 200 MB (`marginBytes`), se no `FluidResourceInstall.Space`.
- **La verifica all'uso.** `files(id)` rilegge l'impronta di ogni file prima di darli; un file che non torna si toglie e il
  pacchetto diventa `Damaged` (va riscaricato, col consenso). Con `fullCheck = false` basta il segno lasciato dall'ultima
  verifica intera (peso e data di modifica): un file riscritto dopo non passa.
- **Togli e la pulizia.** `remove(id)` toglie i file del pacchetto e i suoi scaricamenti, tranne i file che servono a un altro
  pacchetto **chiesto** (`install`/`installAll` e non tolto: i pacchetti chiesti sono scritti in `.requested` nel deposito,
  anche per un deposito riaperto) o già pronto. `prune()` toglie dal deposito quello che il
  catalogo di questa versione dell'app non usa più (file di pacchetti tolti, pezzi a metà, segni delle verifiche) e i loro
  trasferimenti; un file che non ha il nome di un'impronta non si tocca.

**Il lavoro avviato dall'utente (R38 · P-38b, rilievo R-21).** Da Android 14 uno scaricamento grande chiesto con un tocco
(un modello da 300–700 MB) può girare come *user-initiated data transfer job* invece che nel servizio `dataSync`, che da
Android 15 ha il tetto di sei ore al giorno. `FluidTransferUserJobs.start(context, estimatedBytes, unmetered)` va chiamato
**dal tocco**, con l'app davanti; mette nel `JobScheduler` il lavoro (`FluidTransferJobService`, la rete richiesta e il peso
stimato), ferma il giro di WorkManager in corso (il trasferimento riprende con `Range`) e, finché il lavoro c'è, la coda non
chiede giri a WorkManager. La notifica è quella dei trasferimenti, attaccata al lavoro; alla fine (o se il sistema lo ferma)
quello che resta torna a WorkManager. **Se lo ferma la persona** (Gestione attività, `STOP_REASON_USER`), tutti i
trasferimenti attivi del giro vanno **in pausa in blocco** senza mai accodare WorkManager finché l'app non li riavvia
(`resume`, o un `start` nuovo dal tocco). Un nuovo `start` mentre il servizio gira (`STOP_REASON_CANCELLED_BY_APP`) non fa
`handBack` sopra il lavoro attivo. Che
il lavoro ci sia lo dice il `JobScheduler` stesso, anche dopo la morte del processo. Sotto Android 14, o se il sistema dice di
no, restituisce `false` e tutto resta com'era. Il manifesto del modulo dichiara il servizio (non esportato,
`BIND_JOB_SERVICE`) e il permesso normale `RUN_USER_INITIATED_JOBS`. Un'app che non scarica file grandi li può togliere dal
suo manifesto (`tools:node="remove"` sul `uses-permission` e sul `service` `dev.antigravity.fluidengine.transfer.FluidTransferJobService`):
allora `start` restituisce `false`.

## Trappole

- **`FluidTransfers.open` è una per processo**: la prima chiamata decide credenziali, configurazione e notifiche. Un'app con
  credenziali o una notifica sua implementa `FluidTransferHost` nell'`Application`, così il lavoro che riparte a app chiusa
  trova la coda giusta.
- **WorkManager deve potersi avviare** anche in un processo nuovo: con l'avvio automatico di WorkManager tolto dal
  manifesto (la galleria lo fa), l'`Application` implementa `Configuration.Provider`.
- **Un server che non accetta `Range` ricomincia da capo** a ogni ripresa: è corretto (mai cucire due versioni), ma un APK
  da 100 MB su una rete che cade spesso non finisce mai. Pampa Store usa GitHub Releases, che li accetta.
- **Il testo in chiaro** (`http://`) vale solo dove la configurazione di rete dell'app lo permette (la galleria: solo il
  loopback). Un rinvio da https a http non si segue mai.
- **Una credenziale per un CDN** non passa per i rinvii: se anche il CDN la vuole, l'indirizzo dev'essere suo (firmato) o la
  richiesta va fatta direttamente al CDN.
- **Una coda salvata che non scrive** (SQLite pieno o rotto) non ferma la coda: il trasferimento si vede e va avanti, e
  l'errore va nel registro di Android (`FluidTransfers`); si perderebbe solo se il processo muore.
- **Le condizioni** vengono di serie da `FluidDeviceConditions`: `open` chiama `EngineConditions.install`. Una simulazione
  attiva (la galleria) ferma anche la coda: è voluto.
- **`enqueue` con l'id di un non riuscito non fa niente di serie** (E-123): per le condizioni nuove serve `replaceFailed = true`.
- **Un catalogo è dell'app, non della rete** (E-117): `prune()` toglie tutto quello che il catalogo di *questa* versione non
  nomina. Un catalogo scaricato a metà o vuoto toglierebbe tutto: si passa sempre quello che l'app porta con sé.
- **`FluidTransferUserJobs.start` fuori dal tocco** non serve: Android rifiuta il lavoro avviato dall'utente se l'app non è
  davanti, e la coda resta a WorkManager.
- **`files(id)` dà dei `File`, non una presa** (E-117): un `remove` o un `prune` nello stesso momento (un'altra schermata, un
  catalogo nuovo) li toglie anche mentre l'app li sta per aprire. Si toglie e si pulisce quando nessuno li usa.

## Cosa è verificato dai test

- `FluidTransfersTest` (31, JVM contro MockWebServer): lo scaricamento intero con velocità, tempo che manca, impronta e
  `identity`; **pausa e ripresa** con `Range` e `If-Range` giusti e il file a metà della misura giusta; un server **senza
  `Range`** che ricomincia, giusto; **un file cambiato** sul server che non si cuce a metà; **il processo che muore a metà** e
  una coda nuova che riprende con `Range`; un errore che passa riprovato da solo e poi «Riprova»; un 404 che non si riprova;
  un file diverso da quello atteso; la rete a consumo che fa aspettare, il piano coi vincoli, **«Fallo comunque»**; solo
  Wi-Fi e senza rete (che non si forza); **il Wi-Fi che se ne va a metà** (attesa e ripresa da lì); annulla che toglie il
  file a metà; l'avanzamento che non si scrive a ogni pezzo; **il caricamento a pezzi** con pausa, domanda al server e
  ripresa; la media della velocità; le intestazioni; la coda vuota che toglie il giro rimandato. R2, contro server scorretti:
  **le credenziali che non seguono un rinvio verso un altro host** (un CDN su `127.0.0.1` dietro un server su `localhost`) e
  restano su un rinvio allo stesso server; **un rinvio da https a http rifiutato** (un server https finto col certificato
  fatto al volo da `keytool`, `LocalTls`) senza toccare il server in chiaro; il `308` seguito; **il disco pieno a metà**
  (`storage`, nessun nuovo tentativo, «Riprova» riprende dal parziale); un server che ignora `If-Range`, uno senza validatori
  che cambia misura; due trasferimenti sullo stesso file; l'ora di fine e l'esito di un non riuscito; una coda salvata che non
  scrive; «Annulla» con l'ultima lettura; il caricamento a pezzi che, prima che il server abbia il primo pezzo, ha già
  l'avanzamento su disco (dopo un riavvio chiede a che punto è); dove porta un rinvio, a chi vanno le credenziali, il file a
  metà per id.
- `FluidTransferAndroidTest` (5, Robolectric): la coda su SQLite che si rilegge uguale (anche un lavoro su misura), il piano
  che diventa i vincoli di WorkManager, il piano vuoto che cancella il lavoro unico, la notifica del servizio di tipo
  `dataSync` col testo e l'avanzamento, **la notifica viva** (genere `Transfer`, Live Update, i tasti che arrivano alla coda,
  l'esito del solo giro).
- `R38E122IntegrityRetryTest` (9, JVM contro MockWebServer) e `R38E122StoreMigrationTest` (2, Robolectric): un server che dà
  sempre il file sbagliato, **due scaricamenti in tutto con 1, quattro di serie**, uno con 0, il peso sbagliato col suo tetto,
  «Riprova» che azzera il conto, il nuovo tentativo senza `Range`; le firme della R37 di costruttore, `copy`, `copy$default`,
  `componentN` e `download`; **una coda della R37** riletta tutta, poi scritta col campo nuovo, allo schema 1.
- Dopo la revisione: `R38P10RevisioneTransferTest` (5: E-122 dopo un errore di rete, «togli» con un pacchetto chiesto anche
  da un deposito riaperto, `install` su pacchetto già pronto che lo ricorda in `requested()`, gli indirizzi con credenziali,
  gli id dei pacchetti), `R38P10RevisioneStoreTest` (3, Robolectric:
  una coda R37 piena con tutti gli stati, **un engine R37 che riapre e scrive la coda** dopo la R38, la coda nuova allo schema
  1), `R38P10RevisioneMobileDataTest` (il consenso coi dati mobili che riprende col file a metà, da `Waiting` e da `Paused`),
  `R38P10UserJobServiceTest` (5, Robolectric: il servizio del lavoro fermato dalla persona con uno o più file in pausa atomica
  senza mai creare richieste WorkManager, fermato da un nuovo `start` dell'app senza `handBack` sopra il lavoro attivo,
  fermato dal sistema o finito normalmente con trasferimenti in attesa che tornano a WorkManager).
- `R38E123ReplaceFailedTest` (6): di serie un non riuscito resta com'è; con `replaceFailed` si sostituisce, da capo e senza il
  file a metà di prima; `Conflict` e `Review` lo stesso; chi è in coda, in pausa o in attesa non si tocca; un finito come
  sempre; la firma di `enqueue` della R37.
- `R38E117ResourcePacksTest` (10, JVM contro un server finto): **nessuno scaricamento senza consenso** (stato e file che non
  scaricano, consenso troppo piccolo per un pacchetto e per «scarica tutto»), lo scaricamento col consenso e il file in comune
  una volta sola, il Wi-Fi e i dati mobili, **un'impronta sbagliata che non arriva mai nel deposito** (e il consenso nuovo che
  riparte da capo), **la verifica all'uso** che toglie un file rovinato, la verifica veloce col segno, lo spazio prima,
  «togli» col file in comune, **la pulizia** di quello che il catalogo non usa più.
- `R38P38bUserJobTest` (4, Robolectric, SDK 33–35): il lavoro avviato dall'utente con la rete e il peso, il giro di WorkManager
  fermato, la coda che non chiede giri a WorkManager finché il lavoro c'è, niente sotto Android 14, il manifesto.
- `FluidTransferLifecycleTest` (3, Robolectric, R2): il lavoro di WorkManager che lascia l'esito anche quando un altro
  trasferimento riproverà; `open` dopo `close` che dà una coda nuova e viva; la notifica del servizio privata sulla schermata di
  blocco (`VISIBILITY_PRIVATE`: con «nascondi i contenuti sensibili» il nome del file non si vede).

## Dove guardare

- `engine-transfer/src/main/kotlin/dev/antigravity/fluidengine/transfer/FluidTransfers.kt` — la coda, i comandi, il giro,
  scaricare (`download`), caricare (`uploadWhole`, `uploadInChunks`), lo stato (`Session`), il piano.
- `…/FluidTransferRequest.kt` — la richiesta e il record. `…/FluidTransferStore.kt` — la coda in memoria e su SQLite.
- `…/FluidTransferWork.kt` — il lavoro, la pianificazione, il punto d'aggancio della notifica e la notifica semplice.
- `…/LiveTransferNotifications.kt` — la notifica viva di `engine-notify`, la traduzione in `FluidLiveUpdate` e l'esito.
- `…/TransferIo.kt` — la velocità (`TransferRate`), l'HTTP coi rinvii a mano, le intestazioni dei pezzi.
- `…/FluidResourcePacks.kt` — i pacchetti di risorse (E-117): il deposito per impronta, il consenso, togli, la pulizia, la
  verifica all'uso. I tipi puri in `engine-foundation/…/foundation/transfer/FluidResourcePack.kt`.
- `…/FluidTransferUserJob.kt` — il lavoro avviato dall'utente (Android 14+) e il suo servizio.
- `engine-transfer/src/main/AndroidManifest.xml` — il servizio `dataSync`, il servizio del lavoro avviato dall'utente e i
  loro permessi.

## Dipendenze e configurazione minima

**Dipendenze del modulo.** `api project(':engine-net')` (e da lì foundation), `kotlinx-coroutines-android`, `api
work-runtime-ktx` (chi implementa `FluidTransferNotifications` vede `ForegroundInfo`), `androidx.core` per la notifica.
L'HTTP è quello della piattaforma.

**Aggancio.** `tools/engine-install.ps1 -AppRoot . -Modules …,engine-transfer` (opt-in; porta `engine-net` e
`engine-foundation`). Nel `build.gradle`:

```groovy
implementation project(':engine-transfer')
```

**Configurazione minima.**

```kotlin
class App : Application(), FluidTransferHost {
  override val fluidTransfers: FluidTransfers by lazy {
    FluidTransfers.open(this, authorizer = { mapOf("Authorization" to "Bearer ${account.token()}") })
  }
}
```
