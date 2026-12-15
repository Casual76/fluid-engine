<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-local.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-local: la voce riconosciuta sul telefono

**Il nano sul dispositivo** (4.0, R38 · P-38b, dopo il sì della prova P-38a sul Tab S9): il riconoscimento della voce
**senza rete**, col modello **Cohere Transcribe 2 nano** (Apache-2.0) convertito per **ONNX Runtime per Android** 1.32.0, e
**il gestore dei modelli** che lo tiene sul telefono. Pacchetto `dev.antigravity.fluidengine.ai.local`. **Opt-in** e a parte,
come `engine-search-semantic`, perché pesa: la libreria nativa `libonnxruntime.so` è 36,3 MB in arm64-v8a (allineata a 16 kB),
e il modello (626 MB) **non** sta nel modulo: lo scarica l'app, col consenso.

**Chi lo usa: solo PampAI.** Le app non lo includono: chiedono a PampAI col ponte (`where = device` della trascrizione lunga,
P-36b; la dettatura a pezzi della tastiera, P-39) e vedono solo il blocco `device` (pronto o no, il motivo, il collegamento
per installare). Nessuna app vede la cartella o i file del modello.

**Cosa sta dove.** L'engine dà il gestore, il motore dietro un'interfaccia, il taglio, la misura, il cancello e la copia
unica in memoria. **I valori del nano** (gli indirizzi di Hugging Face al commit fissato, lo SHA-256 di ogni file) stanno nel
**manifesto di PampAI**, non nell'engine: arrivano con un aggiornamento di PampAI. Il servizio in primo piano della
trascrizione è di PampAI; l'engine gli dà il tipo e la notifica muta.

Catalogo delle firme: [`../api/ai-local.md`](../api/ai-local.md). Lo scaricamento passa dai pacchetti di risorse di
[transfer](transfer.md) (E-117).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| descrivere il modello (file, impronte, lingue, modalità, finestra) | `LocalModelManifest(id, version, title, license, files = listOf(LocalModelFile(path, sha256, sizeBytes, url, role)), …)` |
| il gestore dell'app (`noBackupFilesDir/models`, cartelle create dall'app) | `LocalModelStore.open(context)` |
| sapere se c'è spazio prima di scaricare (peso più 200 MB) | `store.space(manifest)` |
| scaricarlo, col consenso | `store.download(manifest, FluidResourcePacks.open(context, FluidResourceCatalog(listOf(manifest.toResourcePack()))), FluidResourceConsent.givenByUser(peso, mobileData))` |
| lo scaricamento grande senza il tetto di `dataSync` (Android 14+) | dal tocco: `FluidTransferUserJobs.start(context, estimatedBytes = manifest.sizeBytes)` ([transfer](transfer.md)) |
| installarlo quando è arrivato (o aggiornarlo, accanto) | `store.receiveFrom(packs, manifest)`, poi `store.commit(manifest, inUse = pool::isUsing)` |
| il modello da caricare, verificato adesso | `store.open("nano")` (null se manca o se un file non torna) |
| una copia sola in memoria per dettatura e lavori lunghi | `LocalSpeechPool(loader = { LocalSpeechModel(store.open("nano")!!, engine) }, scope)` e `pool.use(route) { … }` |
| trascrivere una finestra (≤ 35 s) | `model.transcribe(pcm16k, language = "it", mode = LocalSpeechMode.Clean)` → `LocalTranscript` |
| tagliare un audio lungo nelle pause (finestre ≤ 30 s) | `LocalSpeechCutter().cut(pcm16k)` → `LocalSpeechWindow` |
| la velocità di questo telefono e i cancelli (0,2 e 0,5) | `LocalSpeechBenchmark().measure(model, clips)` → `LocalSpeechSpeed` |
| i controlli prima di partire (batteria, calore, memoria, ABI) | `LocalDeviceGate().check(LocalDeviceSnapshot.read(context), route, speed)` |
| il tipo del servizio in primo piano e la notifica muta | `LocalSpeechForeground.serviceType()`, `permission()`, `notification(context)` |
| il motore del nano con ONNX Runtime | `LocalSpeechModel(store.open("nano")!!, LocalNanoEngine())` |
| le sessioni di ONNX Runtime con le opzioni giuste | `LocalOnnxRuntime.open(installed)` |

## Il gestore dei modelli: `LocalModelStore`

I modelli stanno in `noBackupFilesDir/models/`, fuori dal backup, in cartelle **create dall'app** (avvertenza P-38a: le
cartelle fatte con `adb push` non si leggono finché non se ne cambiano i permessi):

```
models/<id>/<versione>/            i file del modello, fluid-model.json (il manifesto), *.fluidtok (il tokenizer veloce)
models/<id>/<versione>.staging/    una versione mentre arriva
models/<id>/current                la versione in uso, scritta per ultima e in un colpo solo
```

- **Non scarica.** Riceve i file già scaricati: `receive(manifest, path, file)` li sposta nella cartella `.staging`;
  `receiveFrom(packs, manifest)` li prende dal deposito dei pacchetti di risorse (stesso disco: si spostano, niente copie da
  600 MB; due percorsi con la stessa impronta si copiano una volta). `download(manifest, packs, consent)` è solo il passo
  che guarda lo spazio e chiede ai pacchetti di scaricare: **col consenso come parametro** (D-76), e coi dati mobili solo se
  il consenso li ha (B4: prima un avviso col peso vero).
- **L'aggiornamento accanto e lo scambio a verifica fatta.** `commit(manifest, inUse)` controlla peso e **impronta di ogni
  file** della versione in arrivo; se tutto torna, la cartella prende il nome della versione e poi cambia il puntatore
  `current`. Se manca un file: `Incomplete`; se un'impronta non torna: `Damaged`, e quel file si toglie. In tutti e due i casi
  **la versione di prima resta quella in uso, intatta**: un aggiornamento interrotto (il processo che muore a metà) la lascia
  funzionante. Le versioni vecchie si tolgono subito se nessuno le usa (`inUse`, di solito `LocalSpeechPool.isUsing`), se no
  con `pruneOld` dopo. La stessa versione reinstallata (dopo un file rovinato) prende il posto della vecchia passando da
  `<versione>.old`; `pruneOld` lascia la `.staging` della versione in uso (è la sua reinstallazione in arrivo) e toglie solo
  quelle delle versioni più vecchie.
- **La verifica all'uso.** `open(id)` rilegge l'impronta di ogni file prima di dare il modello da caricare: un file rovinato
  **non si carica mai**, si toglie, e il modello risulta da riscaricare. Con `open(id, fullCheck = false)` basta il segno
  dell'ultima verifica intera (peso e data di modifica di ogni file, `fluid-verified.tsv`, scritto al commit e a ogni verifica
  intera): un file riscritto dopo non passa. La verifica intera conviene al primo caricamento del processo e dopo un
  aggiornamento dell'app; le dettature dopo una pausa possono usare quella veloce. `installed(id)` dà la versione senza
  rileggere (per la pagina).
- **Gli id** dei modelli sono minuscole, cifre, `-`, `_` e punti solo fra due pezzi (`LocalModelManifest.isValidId`): mai
  `.`, `..` o un separatore. Ogni metodo del gestore che compone un percorso con un id lo rifiuta (`IllegalArgumentException`)
  e controlla che la cartella resti dentro quella dei modelli: `remove("..")` non può togliere `noBackupFilesDir`.
- **Lo spazio**: `space(manifest)` è il peso che manca più `marginBytes` (200 MB) contro lo spazio libero, prima di
  cominciare.
- **Disinstallare**: `remove(id, inUse)`; no mentre lavora.
- **Il tokenizer veloce.** Al `commit` il gestore scrive accanto a ogni `tokenizer.json` la sua forma binaria
  (`tokenizer.json.fluidtok`, con l'impronta del JSON d'origine): il JSON da 1,8 MB costava 0,6–0,7 s a ogni caricamento
  (P-38a § 2.4). **Anche il file veloce ha la sua impronta**, scritta al commit in `fluid-derived.tsv`: `open` toglie un file
  veloce che non ha più quell'impronta (o se `fluid-derived.tsv` manca), e `LocalInstalledModel.tokenizer(ruolo)` lo usa solo
  se l'impronta è presente e torna (fail-closed), se no carica il JSON (già verificato) e lo riscrive uguale (la scrittura è
  deterministica). Un file veloce falso con l'intestazione giusta non si carica mai.

## Il motore: `LocalSpeechModel` e `LocalSpeechEngine`

`LocalSpeechModel(installed, engine, options)` fa `load()`, `transcribe(pcm, language, mode, timestamps)` e `close()`
attorno a un `LocalSpeechEngine`, l'interfaccia dietro cui sta il motore (ONNX Runtime per il nano; un motore finto nelle
prove; un altro domani, senza cambiare chi chiama). Le regole stanno nel modello, non nel motore:

- **Una finestra al più di `windowMillis`** (35 s per il nano): oltre, `LocalSpeechException` con `window_too_long`. Una
  lingua fuori dal manifesto: `language_unsupported`; `language = "auto"` la lascia al motore (il nano la vuole nel prompt:
  `language_required`, vedi sotto).
- **`Verbatim` e `Clean`** (`LocalSpeechMode`, non un enum): `Clean` è lo stesso modello che non scrive «ehm» e
  ripetizioni.
- **Il silenzio in testa si taglia** prima del modello, **anche per una finestra in mezzo a un file**, con la regola del nucleo
  di P-38a provata sul Tab S9: fotogrammi da 10 ms in dB, soglia 12 dB sopra il fondo (il 10° percentile) ma non meno di 40 dB
  sotto il picco, la voce dal primo tratto di 30 ms sopra la soglia; se comincia dopo più di 300 ms se ne lasciano 200 ms. Col silenzio in testa il nano mette le prime parole dentro il silenzio (avvertenza di Notes); i tempi
  delle parole contano la parte tagliata (`LocalTranscript.trimmedMillis`).
- **Il tetto ai gettoni**: al più `maxTokensPerSecond` (6) per secondo d'audio, almeno `minTokens` (16). Un giro come
  quello di n046 («no» ripetuto per 448 gettoni su un rumore) si ferma e lo dice (`truncated`).
- **I tempi per parola solo col tokenizer dei tempi** (`alignment_tokenizer/`): le parole del testo diventano gettoni del
  tokenizer dei tempi e l'**allineamento CTC forzato** (`LocalCtcAligner`, come `torchaudio.functional.forced_align`) le
  cerca nelle uscite delle teste dei tempi. Senza il tokenizer, o se l'allineamento non trova un cammino:
  `LocalTiming.Segment`, nessuna parola e il motivo in `timingReason` (`alignment_tokenizer_missing`, `no_timing_heads`,
  `alignment_failed`, `not_requested`). **Mai tempi spostati di secondi.**
- **Una finestra alla volta**: due chiamate insieme si mettono in fila.

**ONNX Runtime** (`LocalOnnxRuntime`): solo CPU, **4 fili**, **arena di memoria spenta** (accesa la memoria sale a
1,3–1,5 GB e non scende più), il «prepacking» acceso, le ottimizzazioni del grafo tutte; gli `.onnx` coi loro pesi esterni
dalla cartella del gestore. `open(installed)` apre lo spettrogramma (con un filo), l'encoder e il decoder (caricati insieme,
su due fili) in `LocalOnnxSessions`.

**Il motore del nano** (`LocalNanoEngine`, il nucleo Kotlin della prova P-38a portato qui, commit `87b18ea` dell'app di
prova): spettrogramma → encoder con le due teste dei tempi → decoder un passo alla volta con la cache, greedy (come
`generate` di Transformers con `num_beams = 1`). Il prompt è `▁`, inizio del contesto, della trascrizione, punteggiatura,
modalità (`<|verbatim|>` o `<|clean|>`) e lingua (`<|it|>`…). **Il decoder si ferma al tetto dei gettoni** della finestra
(`truncated`). Il testo viene dal tokenizer del testo nella forma veloce verificata (gli speciali sotto 255 saltati, i
pezzi `<0xNN>` ricomposti in UTF-8). **I tempi per parola** vengono dalla CTC (80 ms) e dalla testa dei confini (10 ms),
come `CohereAsrV2Processor` di Transformers 5.27.0 e `forced_align` di torchaudio, col tokenizer dei tempi (normalizzatore,
unioni per rango, ripiego sui byte): se manca, se le classi della testa CTC non sono le sue posizioni, o se una parola di
prova del manifesto (`alignmentProbes`, il `tokenizer_tempi.prova` del nano) non torna, niente tempi e il motivo
(`alignment_tokenizer_missing`, `alignment_tokenizer_mismatch`). Quando il motore gestisce i tempi da sé
(`LocalSpeechEngine.handlesWordTiming`), `LocalSpeechModel` non carica una seconda copia del tokenizer dei tempi,
`wordTiming` segue lo stato del motore (`wordTimingReady`) e `timestamps = false` salta del tutto CTC e confini. **La lingua va data**: senza, `language_required` (il nano
la vuole nel prompt, e non restituisce quella rilevata). Le sessioni stanno dietro un'interfaccia interna, così le prove sulla
VM usano sessioni finte; la parità coi riferimenti (le 2.201 parole del tokenizer dei tempi, gli stessi gettoni del Python)
si rifà sul PC coi file veri.

## Il taglio, la misura, il cancello, la copia unica

- **`LocalSpeechCutter`** taglia un audio lungo in finestre **≤ 30 s** (sotto i 35 s del nano) a metà di una pausa di
  almeno 200 ms: fra le pause che cadono fra 10 e 30 s dall'inizio della finestra sceglie la più lunga (a parità, la più
  tarda); senza pause taglia netto a 30 s (`hardCut`). Le finestre si seguono senza buchi; i tempi di una finestra si
  spostano di `startMillis`.
- **`LocalSpeechBenchmark`** misura il **fattore di tempo reale** su questo telefono (la mediana delle finestre, dopo una a
  vuoto): `LocalSpeechSpeed.dictationReady` (≤ 0,2, P-39), `longJobsReady` (≤ 0,5, P-36b) e `targetChunkMillis` (`1,5 s ÷
  rtf` fra 6 e 30 s, la lunghezza dei pezzi della dettatura).
- **`LocalDeviceGate`** dà i motivi del contratto di PampAI, in ordine d'importanza: `device_unsupported` (niente arm64,
  meno di 5,4 miliardi di byte di memoria, cioè meno di un telefono da 6 GB, o una velocità oltre il cancello della strada),
  `thermal` (stato `SEVERE` o peggio; con `MODERATE` si va avanti piano, `slow`), `battery` (sotto il 20% e non in carica, o
  il risparmio energetico; chi era fermo per la batteria riparte in carica o sopra il 30%). `LocalDeviceSnapshot.read`
  legge il telefono.
- **`LocalSpeechPool`**: **una sola copia del modello caricata** per il processo (rilievo R-14): la dettatura e un lavoro di
  Notes la condividono. Si carica al primo `acquire` e si libera 60 s dopo l'ultimo uso; un uso preso nel frattempo tiene la
  copia, e la presa e il rilascio per inattività non si incrociano mai (un uso non riceve mai un modello chiuso). `dictating`
  dice se una dettatura la usa (il lavoro lungo va in `device_busy`: la dettatura ha la precedenza); `isUsing(version)` serve
  al `commit` e vale anche **mentre una copia si sta caricando** (qualunque versione: ONNX Runtime sta aprendo i file);
  `reloadWhenIdle()` dopo un aggiornamento fa caricare la versione nuova al prossimo uso (anche se chiamato mentre il primo
  caricamento è ancora in corso: la copia vecchia si scarica subito appena termina quell'uso).

## Il servizio in primo piano: `LocalSpeechForeground`

La trascrizione gira in un **servizio in primo piano di PampAI** (dietro un'attività Android congela il processo:
P-38a § 2.4). L'engine dà:

- **il tipo**: `mediaProcessing` da Android 15 (con `FOREGROUND_SERVICE_MEDIA_PROCESSING` e `Service.onTimeout` per il tetto
  di sei ore), `dataSync` da Android 10 a 14 (con `FOREGROUND_SERVICE_DATA_SYNC`), nessuno prima: `serviceType()`,
  `permission()`;
- **la notifica muta**: il canale «Trascrizione sul dispositivo» a importanza bassa, senza suono e senza vibrazione, la
  notifica sempre lì finché il servizio gira, la barra con o senza misura (`notification(context, progress)`). Le parole
  sono del modulo, in italiano e in inglese.

**Come entrare in primo piano (R39 · E-158): la funzione della piattaforma, non `ServiceCompat`.** Nel servizio:

```kotlin
val notification = LocalSpeechForeground.notification(this)
if (Build.VERSION.SDK_INT >= 29) {
  startForeground(LocalSpeechForeground.NotificationId, notification, LocalSpeechForeground.serviceType())
} else {
  startForeground(LocalSpeechForeground.NotificationId, notification)   // minSdk 26: prima di Android 10 non c'è il tipo
}
```

`ServiceCompat.startForeground(…, type)` di `androidx.core` 1.18 (`ServiceCompat$Api34Impl`) applica al tipo la maschera
`type & 0x40000FFF`, cioè solo i tipi di Android 14: **azzera `mediaProcessing` (`0x2000`, Android 15)** e su Android 15 e
dopo `startForeground` lancia `InvalidForegroundServiceTypeException`. `Service.startForeground(id, notification, type)` della
piattaforma passa il tipo com'è. (Nell'engine non c'è nessun'altra chiamata a `ServiceCompat.startForeground`: l'esempio del
KDoc di `LocalSpeechForeground` era l'unico.)

## La telemetria di ONNX Runtime

L'AAR di ONNX Runtime 1.32.0 dichiara un `ContentProvider` (`ai.onnxruntime.TelemetryInitializer`) che parte **a ogni
avvio dell'app**, prima di `Application.onCreate`: carica la libreria nativa da 36 MB anche se il modello non si usa e apre
un client HTTP di telemetria con un identificativo del dispositivo. **Il manifesto del modulo lo toglie**
(`tools:node="remove"`) e `LocalOnnxRuntime` spegne la telemetria anche sull'ambiente (`setTelemetry(false)`). I permessi
di rete dell'AAR (`INTERNET`, `ACCESS_NETWORK_STATE`) restano: PampAI li ha già.

## Trappole

- **Il modello non sta nel modulo**: senza `LocalModelStore` e un manifesto non c'è niente da caricare. Il manifesto del
  nano è di PampAI.
- **`LocalModelStore.open` legge 626 MB** per le impronte (quanto costa sul telefono si misura nella prova 7 sul Tab S9):
  fuori dal thread principale, e una volta per caricamento, non a ogni finestra.
- **`acquire` carica il modello** (centinaia di MB): si chiama fuori dal thread principale.
- **Il tokenizer dei tempi** sintetico delle prove non dice niente sulla parità col tokenizer vero (2.201 parole con gli
  stessi id in P-38a): si ricontrolla col file vero, sul PC o sul tablet.
- **ABI**: l'AAR porta le librerie per arm64-v8a, armeabi-v7a, x86 e x86_64 (in tutto circa 150 MB non compressi). L'app che
  vuole solo arm64 lo dice nel suo `build.gradle` (`ndk { abiFilters 'arm64-v8a' }`) o con gli App Bundle.
- **Il tetto dei 6 gettoni al secondo non è una misura**: è l'esempio del rapporto P-38a (§ 2.4) per i giri come n046. Una
  finestra di 30 s di parlato veloce con la punteggiatura può avvicinarsi a 180 gettoni: il valore si fissa misurando le
  finestre buone di P-38a (il massimo con un margine) e si cambia nel manifesto (`maxTokensPerSecond`). Una finestra è
  `truncated` solo se lo dice il motore.
- **`LocalSpeechCutter.cut` vuole l'audio in memoria**: un'ora sono circa 230 MB di `float`, 24 ore 5,5 GB. Un audio lungo si
  taglia a blocchi (i pezzi da 10 minuti di P-36 § 3), un blocco alla volta, spostando i tempi del blocco.

## Cosa resta (fuori dalle prove JVM)

- **La parità del motore** coi riferimenti, sul PC coi file veri: `NucleoTest` (le 2.201 parole del tokenizer dei tempi, le
  parole divise e i tempi uguali al processore) e `PipelinePcTest` (gli stessi gettoni del Python su 24 clip su 24) contro
  `LocalNanoEngine`, `LocalNanoAligner` e i tokenizer portati.
- **La prova 7 di P-38 § 7 sul Tab S9**: lo scaricamento vero dal repo pubblico (626 MB, col Wi-Fi) col lavoro avviato
  dall'utente, il caricamento con ONNX Runtime, il banco (≤ 0,2 per la dettatura, ≤ 0,5 per i lavori lunghi), una sola copia
  in memoria con due utenti.

## Prove

- `R38P38bLocalStoreTest` (17, JVM, motore finto e server finto): le prove 1–6 e 8–10 di P-38 § 7. **1** un'impronta
  sbagliata dal server non arriva al gestore, un file ricevuto sbagliato non si scambia e si toglie, un file rovinato dopo
  l'installazione non si carica (il motore non lo vede mai); **2** un aggiornamento interrotto o rovinato lascia la versione
  vecchia, lo scambio con la vecchia in uso che resta finché serve; le cartelle create dal gestore col manifesto e il
  tokenizer veloce; **3** lo spazio e il consenso prima di scaricare (nessuna richiesta al server); **4** le finestre oltre i
  35 s rifiutate, `Clean` e `Verbatim`, la lingua, il tetto ai gettoni (n046); **5** nessuna finestra oltre i 30 s e i tagli
  nei silenzi noti, i tagli netti senza pause; **6** batteria, calore, memoria, ABI e velocità; la misura breve; **8** lo
  scarto dei tempi (mediana sotto 100 ms, nessuna parola oltre 500) col tokenizer dei tempi, `segment` senza, il tokenizer
  veloce uguale al JSON; **9** cinque secondi di silenzio in testa (zeri e fondo) e una finestra in mezzo a un file lungo,
  col difetto del modello che si vede senza il taglio; **10** dettatura e lavoro di Notes con una copia sola, il rilascio
  dopo 60 s, l'aggiornamento.
- `R38P38bAndroidTest` (5, Robolectric): il tipo del servizio per versione, la notifica muta in italiano e in inglese, il
  provider di telemetria che non entra nell'app, il cancello che legge il telefono.
- `R38P38bNanoEngineTest` (11, sessioni finte): il prompt e i byte del tokenizer del testo, il tokenizer dei tempi
  (normalizzatore, unioni, byte, `<unk>` unito), le parole divise come il processore, l'allineamento della CTC e poi dei
  confini (compreso il pareggio `x1 == x2 > x0` in `forcedAlign`), il ciclo del decoder coi tempi spostati del silenzio
  tagliato, il tetto ai gettoni, i rifiuti per la lingua, i tempi tolti senza il tokenizer dei tempi o con quello sbagliato
  (prova, classi), nessuna duplicazione del tokenizer dei tempi con `wordTiming` allineato e CTC saltata con
  `timestamps = false`, il taglio del silenzio della prova P-38a.
- `R38P10RevisioneLocalTest` (8, dopo la revisione): un tokenizer veloce falso che non si carica (anche se manca
  `fluid-derived.tsv`), `open(fullCheck = false)` col segno e rilevazione di un file cambiato, gli id che non escono dalla
  cartella dei modelli (manifesto e ogni metodo del gestore), la `.staging` della versione in uso e la sua reinstallazione,
  **la corsa fra la presa e il rilascio per inattività** (50 000 usi senza un modello chiuso), il caricamento in corso che
  conta come uso e `reloadWhenIdle()` durante il caricamento.

## Dove guardare

- `engine-ai-local/src/main/kotlin/dev/antigravity/fluidengine/ai/local/LocalModelStore.kt` — il gestore.
- `…/LocalModelManifest.kt` — il manifesto, i file, le modalità. `…/LocalTokenizer.kt` — il tokenizer e la forma veloce.
- `…/LocalSpeechModel.kt` — il modello, il motore, il silenzio, il tetto. `…/LocalCtcAligner.kt` — l'allineamento
  generico (per un motore che dà solo la CTC).
- `…/LocalNanoEngine.kt` — il motore del nano e le sessioni di ONNX Runtime; `…/LocalNanoTokenizers.kt`,
  `…/LocalNanoAligner.kt` — i tokenizer e i tempi del nano.
- `…/LocalSpeechCutter.kt`, `…/LocalSpeechBenchmark.kt`, `…/LocalDeviceGate.kt`, `…/LocalSpeechPool.kt`,
  `…/LocalSpeechForeground.kt`, `…/LocalOnnxRuntime.kt`.
- `engine-ai-local/src/main/AndroidManifest.xml` — il provider di telemetria tolto.

## Dipendenze e configurazione minima

`api project(':engine-transfer')` (e da lì `engine-net` ed `engine-foundation`), ONNX Runtime per Android
`com.microsoft.onnxruntime:onnxruntime-android:1.32.0` (MIT, `engine.onnxruntime`), `androidx.core`. Licenze:
`LICENSES/OnnxRuntime.md`.

```groovy
implementation project(':engine-ai-local')
```

`tools/engine-install.ps1 -AppRoot . -Modules …,engine-ai-local` (opt-in; porta `engine-transfer`).
