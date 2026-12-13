<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/viewer-pdf.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-viewer-pdf

**Il PDF completo nei visori** (F8.31, richiesta E-03 di Pampa Archive): testo vero (ricerca, selezione, copia, il testo per
l'app e per Aria), collegamenti interni ed esterni, indice, password, moduli e annotazioni disegnati (in sola lettura),
proprietà del documento. Il motore è **PDFium** (quello di Chrome e del `PdfRenderer` di Android) e gira **in un processo
isolato** (`android:isolatedProcess`), come Android raccomanda per i PDF non fidati: un PDF ostile non fa cadere l'app e non
legge i suoi dati. Pacchetto `dev.antigravity.fluidengine.viewer.pdf`, dalla 4.0 (F8.31).

È un **modulo opt-in**, una famiglia dei visori ([`viewer-famiglie.md`](viewer-famiglie.md)): si aggiunge con
`implementation project(':engine-viewer-pdf')` (o con `engine-viewer-all`) e **si registra da solo** (`META-INF/services`).
Passa davanti al `FluidPdfPageSource` di serie di [`engine-viewer`](viewer.md) (priorità 10): senza il modulo i PDF si aprono
come prima, col `PdfRenderer` dentro il processo dell'app e solo le pagine.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| i PDF nei visori con testo, link, indice, password, moduli, proprietà | la dipendenza; `rememberFluidViewerFiles` e il registro fanno il resto |
| le righe del pannello info di un PDF | `fluidDataViewerInfo(document, azioni)` (i fatti e le sezioni che la famiglia dà) |
| aprire un PDF fuori dal visore (un indice, Aria) | `FluidPdfDocument.open(context, uri)` → da chiudere (`use`) |
| un PDF da un descrittore proxy (il NAS, la cartella sicura) | il registro con l'`Uri` del fornitore; fuori dal visore `FluidPdfDocument.open(context, descriptor, maxCopyBytes = …)` (sotto, «Un descrittore proxy») |
| niente copie in chiaro di un file (la cartella sicura) | `FluidViewerOptions(sourceMaxCopyBytes = 0)`; fuori dal visore `maxCopyBytes = 0` (il valore di serie col descrittore) |
| tutto il testo di un PDF per l'app o per Aria | `FluidPdfDocument.readText(context, uri)` → `FluidPdfText` (testo, pagine lette, troncato) |
| le proprietà (titolo, autore, date, pagine, versione, cifratura) | `document.properties` → `FluidPdfProperties`; le righe: `document.details()` |
| l'`Application` dell'app che legge file o rete all'avvio | `if (FluidPdfIsolation.isIsolatedProcess()) return` in testa a `onCreate` (sotto, «L'Application») |
| tradurre le parole del pannello e di «Non riesco ad aprirlo» | niente per italiano e inglese: dalla F8.53 `FluidPdfStrings.current` segue la lingua del telefono (anche `documentType`, il nome del tipo, riletto ogni volta che il registro chiede i tipi); parole proprie con `FluidPdfStrings.current = FluidPdfStrings(…)` all'avvio, che vincono; quelle del preset in `FluidPagesPresetStrings`, da `FluidLabels.viewer.pages` |
| spegnere il motore isolato senza una build (tornare al `PdfRenderer`) | `FluidPdfIsolation.enabled = false` |
| le licenze nella pagina «Informazioni» | `FluidPdfLicenses` in `fluidLicensesSection(licences = …)`; in inglese `FluidPdfLicensesEnglish` (F8.52) |

## Cosa si vede nel visore

Le capacità del documento sono **generiche** (`FluidPageCapabilities.kt` in `engine-ui`, scheda
[`../componenti/visori.md`](../componenti/visori.md), «Le capacità del documento»): il preset delle pagine le riconosce sulla
sorgente e le mostra da sé. Il PDF di questo modulo le ha tutte.

- **Password** (`FluidPagePassword`). Un PDF cifrato si apre **chiuso**: al posto delle pagine «Documento protetto»,
  ««relazione.pdf» è protetto da una password.», il campo, «Apri». Una password sbagliata dice «Password non corretta.
  Riprova.» (anche a TalkBack) e svuota il campo; quella giusta apre le pagine al loro posto e riempie il pannello info. La
  password resta in memoria finché il documento è aperto (serve a riaprirlo dopo che la memoria l'ha chiuso), mai su disco.
- **Testo vero** (`FluidPageText`, `FluidPageTextSearch`). «Trova» cerca in tutte le pagine (senza badare alle maiuscole); una
  **presa lunga** seleziona la parola e il dito che resta giù allarga la selezione, anche da ingranditi e dopo che la
  finestra ha cambiato larghezza (R6). **La selezione è quella di «Leggi testo»** (R6, scelta di Alessio del 30/11: un pezzo
  solo, `FluidTextSelectionMenu` e `drawFluidTextSelectionHandles` in `engine-ui`): le maniglie di iOS (la sbarra col
  pallino, all'inizio in alto e alla fine in basso), che il dito prende e sposta subito, un carattere alla volta; sopra (o
  sotto) il menu di vetro con «Copia», «Seleziona tutto» e «Condividi» (il testo scelto alle altre app), nel livello dello
  schermo del visore, centrato sulla selezione e **almeno 8 dp dentro lo schermo** (si sposta invece di tagliarsi), che
  segue la selezione mentre le pagine scorrono; un tocco altrove la toglie. TalkBack legge il testo della pagina e ha
  «Copia il testo della pagina».
  In «•••» «Copia il testo» mette il testo del documento negli appunti, **fino a 200.000 caratteri**: oltre si taglia lì e
  lo dice («Il testo è troppo lungo: copiato fino a pagina 74 di 120.»); un PDF senza testo (una scansione) dice «Questo
  documento non ha testo da copiare.» e lascia gli appunti com'erano (R6). L'avviso è la notifica dell'engine se l'app la
  monta alla radice (`LocalFluidNotificationHostState`), se no un `Toast`.
- **Collegamenti** (`FluidPageLinks`). Un collegamento interno porta alla sua pagina; uno esterno lo apre il sistema **solo**
  con `http`, `https`, `mailto` e `tel` (`FluidPageLink.isSafeExternal`): `javascript:`, `intent:`, `file:`, `content:` non
  diventano nemmeno un bersaglio. Anche gli indirizzi scritti nel testo («www.esempio.it») sono toccabili. TalkBack: «Vai a
  pagina 3», «Collegamento: esempio.it».
- **Indice** (`FluidPageOutline`). Con un indice, «Indice» in «•••» apre un foglio con le voci rientrate e il numero della
  pagina; un tocco porta lì.
- **Moduli e annotazioni** si vedono come il documento li disegna (le apparenze salvate: campi compilati, caselle, note,
  evidenziazioni, timbri, firme), **in sola lettura**: non si compilano.
- **Proprietà** nel pannello info: in testa «Pagine» e «Versione» («PDF 1.7»); «Documento» (Titolo, Autore, Oggetto,
  Parole chiave, Creato con, Prodotto da, Creato, Modificato); «Sicurezza» (Cifratura: «Sì, con password», «Sì, si apre
  senza password», «No»). Solo quello che il file dichiara: niente si inventa.
- **Un PDF rotto, o che fa cadere il motore**, dà lo sconosciuto con **«Non riesco ad aprirlo.»** e «Apri con…»; l'app resta
  in piedi. Il registro si ferma lì (`FluidViewerException.notice`): il file **non** passa al `PdfRenderer` dentro l'app.
- **Un file che arriva piano o sparisce per un attimo** (F8.31c, il NAS) non è un PDF rotto: la pagina che non arriva dice
  «Il file non risponde. Riprova tra poco.» o «Il file arriva troppo piano. Riprova tra poco.» e la pagina dopo si riprova;
  un file che non si legge più (la cassaforte chiusa) dice «Non riesco a leggere il file.». Le frasi sono in
  `FluidPdfStrings` (`notResponding`, `tooSlow`, `cannotRead`, `needsCopy`, `tooLargeToCopy`).
- Restano quelle di prima: il bilancio dei documenti grandi, la ripresa dallo stesso punto, «Vai a pagina…», le miniature,
  la stampa, «Leggi testo» per le pagine scansite (`engine-viewer-ocr`, che lascia passare le capacità).

## Chi fa cosa, per versione di Android

Il motore è uno per tutte le funzioni e tutte le versioni: PDFium nel processo isolato.

| funzione | Android 8–9 (26–28) | Android 10 (29) | Android 11 (30) | Android 12–14 (31–34) | Android 15+ (35+) |
|---|---|---|---|---|---|
| pagine, moduli e annotazioni | PDFium isolato | PDFium isolato | PDFium isolato | PDFium isolato | PDFium isolato |
| testo, ricerca, selezione, copia | PDFium | PDFium | PDFium | PDFium | PDFium |
| collegamenti (anche nel testo) | PDFium | PDFium | PDFium | PDFium | PDFium |
| indice | PDFium | PDFium | PDFium | PDFium | PDFium |
| password | PDFium | PDFium | PDFium | PDFium | PDFium |
| proprietà | PDFium (metadati) + la testata e il trailer letti dal processo isolato (versione, cifratura) | ← | ← | ← | ← |
| isolamento | un processo isolato **condiviso** | un processo isolato **per documento** | per documento | per documento | per documento |
| senza il modulo | `PdfRenderer` nel processo dell'app, solo le pagine | ← | ← | ← | ← |

**Perché non il `PdfRenderer` della piattaforma dove basta.** Dall'API 35 (e da Android 12 con `PdfRendererPreV`, estensioni
S 13) dà testo, collegamenti e password, ma non l'indice né le proprietà, e Android 11 (il pavimento di Pampa Archive) non ha
niente: un motore serve comunque, su tutte le versioni. Uno solo dà lo stesso testo, le stesse coordinate e la stessa ricerca
ovunque, e si prova una volta. Il `PdfRenderer` disegna senza moduli né annotazioni fino all'API 34 (la misura è nel
registro di `thePlatformRendererIsComparedOnTheSamePixels`) e dall'API 35 solo evidenziazioni e note di testo. Il prezzo è
il peso (sotto).

**Il motore.** PDFium (BSD-3-Clause e Apache-2.0, mantenuto da Google e Foxit) **160.0.8179.0**, la build
`chromium/8179` di bblanchon/pdfium-binaries del 23/11/2026 (F8.31b; prima, con F8.31, era la `chromium/6322` del
febbraio 2024 che PdfiumAndroidKt porta nel suo AAR). Due librerie native per arm64-v8a, armeabi-v7a, x86 e x86_64, con i
segmenti a 16 KB sulle due a 64 bit (lo controlla `checkPdfiumElfAlignment`), che `pdfium.gradle` mette nell'APK con
l'impronta SHA-256 verificata:

- `libpdfium.so` dagli archivi Android della release, salvati nel repository in `engine-viewer-pdf/pdfium/chromium-8179`
  (ogni archivio con la SHA-256 che la release pubblica, la stessa della sua attestazione di provenienza);
- il collegamento JNI `libpdfiumandroid.so` dall'AAR di **PdfiumAndroidKt 2.0.3** (`io.legere:pdfiumandroid-core`,
  Apache-2.0, luglio 2026, l'ultima stabile). Sulle due architetture a 32 bit `pdfium.gradle` accorcia di un byte un nome
  che importa (`operator delete(void*, size_t)` diventa `operator delete(void*)`), perché le build di bblanchon dalla
  primavera 2025 non esportano più il primo e il linker di Android non caricherebbe la libreria: perché va bene, e le
  impronte prima e dopo, in `LICENSES/PDFium.md`. Prima di scrivere le librerie controlla anche che ogni simbolo che il
  collegamento prendeva dalla `libpdfium.so` di PdfiumAndroidKt ci sia nella nuova. Le 68 funzioni `FPDF*` che il
  collegamento usa ci sono tutte, con le stesse firme.

Le classi Kotlin dell'AAR no (Kotlin 2.4 contro la 2.2 dell'engine, compileSdk 37 contro 36, Guava): le dichiarazioni
native che la libreria registra in `JNI_OnLoad` stanno copiate, uguali, in `src/main/kotlin/io/legere` (Apache-2.0,
`LICENSES/PDFium.md`). Niente GPL, niente AGPL (MuPDF è AGPL e resta fuori).

**Le librerie dentro PDFium.** La build `chromium/8179` (senza V8, XFA e Skia) porta compilate dentro di sé FreeType
2.15.0 (FTL), OpenJPEG 2.5.4 (BSD-2-Clause), libjpeg-turbo 3.1.0 (IJG, BSD-3-Clause e Zlib), Little CMS 2.19.1 (MIT),
zlib 1.3.2.1 di Chromium, le proprietà dei caratteri di ICU 78.2 (Unicode-3.0), Abseil e cpu_features (Apache-2.0;
cpu_features solo nelle due ARM), AGG 2.3 e la libreria C++ di LLVM (con llvm-libc); e, nuove rispetto alla 6322, il
decodificatore di **Brotli** (MIT; il filtro dei PDF 2.0 resta spento di serie), **Highway** (Apache-2.0 o
BSD-3-Clause), **libyuv** (BSD-3-Clause), **Dragonbox** e **fast_float** (solo intestazioni, con la BSL-1.0 fra le loro
licenze). `FluidPdfLicenses` le nomina tutte (R6 W1 e F8.31b, `GalleryLicensesTest`); FreeType e libjpeg-turbo chiedono
una frase precisa nei crediti, che sta nell'autore della loro riga. libpng, HarfBuzz, simdutf e catapult stanno nelle
note della release ma non nel binario; Brotli e libyuv, al contrario, ci sono ma le note non li nominano. Le versioni (dal
`DEPS` di PDFium), le prove (dai `BUILD.gn` e dalle stringhe del binario) e gli avvisi: `LICENSES/PDFium.md`. Quando si
cambia la build in `pdfium.gradle`, l'elenco si rifà sulla build nuova, dagli stessi file.

## Il processo isolato

- **Il servizio** `FluidPdfService` sta nel manifesto del modulo: `isolatedProcess="true"`, `exported="false"`,
  `process=":fluid_pdf"`. Nessun permesso, nessun file dell'app, nessuna rete: riceve **il descrittore** del file (una copia
  passata dal binder) e risponde con le pagine (in memoria condivisa), il testo, i collegamenti, l'indice, le proprietà.
- **Uno per documento** da Android 10 (`bindIsolatedService` con un nome d'istanza): un PDF che riuscisse a prendere PDFium
  non vede la memoria degli altri documenti, e se lo fa cadere cade solo lui. Sotto Android 10 il processo è uno, condiviso.
  Le **miniature** hanno il loro processo, uno, legato finché servono (15 s dopo l'ultima si scioglie).
- **La caduta.** Se il processo cade mentre lavora a una domanda, la colpa è del file: il documento passa a «rotto» e non si
  riapre più (un PDF ostile non fa ripartire il motore all'infinito); le pagine dicono «Impossibile mostrare la pagina». Se è
  sparito mentre non lavorava (il sistema l'ha chiuso), si lega un processo nuovo e si riapre, con la password di prima.
- **La guardia** (F8.31c, `PdfGuard`) conta il tempo in cui PDFium lavora **senza leggere il file**: oltre 30 s
  (`PdfGuard.Limits.idleMillis`; un PDF fatto per non finire mai) il processo esce e il documento passa a «rotto», come in
  F8.31. Un motore che **aspetta il file** non è fermo: esce solo se una lettura non torna da 90 s
  (`stalledReadMillis`) o se una domanda dura oltre 5 minuti pur leggendo (`callMillis`). Prima di uscire dice perché
  all'app (un ascoltatore che il collegamento gli dà, `PdfProtocol.Listen`): per un file lento la domanda fallisce con
  «Il file arriva troppo piano.» e il documento **si riapre** alla domanda dopo, in un processo nuovo, al più 3 volte
  (`PdfSession.MaxSlowExits`; poi «rotto»). Fino a F8.31b contava il tempo totale (30 s), e un PDF lento dal NAS passava a
  «rotto» per sempre.
- **Le letture** (F8.31c, `PdfFileReader`). PDFium legge il file **da Kotlin** (`FPDF_LoadCustomDocument`, il
  `nativeOpenCustomDocument` del collegamento), non più col suo `pread`: ogni lettura passa dai tentativi e segna
  l'avanzamento per la guardia. Un errore **passeggero** (`EIO`, `EAGAIN`, `EINTR`, `ETIMEDOUT`, la rete) si ritenta due
  volte (dopo 250 ms e 1 s, `PdfRead`); se resta, la domanda risponde «riprova» (`Status.Retry`), il documento **resta
  aperto** e si riapre nel motore, dallo stesso descrittore, prima della domanda dopo. Un errore **definitivo** (`EACCES`,
  `EPERM`, `EBADF`: la revoca) non si ritenta. Le letture piccole si servono da blocchi di 64 KiB tenuti in memoria (32
  per documento, 2 MiB): con un proxy ogni `pread` è un giro fino al fornitore. Le letture grandi (una foto di qualche MB)
  si fanno a pezzi da 256 KiB (`PdfRead.MaxPread`), e ognuno segna l'avanzamento: in un colpo solo, da un NAS lento, la
  guardia le prendeva per una lettura appesa anche mentre i byte arrivavano (visto sull'emulatore).
- **I descrittori ricevuti si chiudono sempre** (contratto con la cassaforte, F8.32): quando il visore chiude il documento,
  quando l'apertura fallisce (password, file rotto, motore che non c'è), quando la memoria chiude il documento, quando il file
  smette di leggersi (un descrittore della cassaforte con la sezione chiusa dà `EACCES`: il processo se ne accorge alla
  domanda dopo, con un byte letto dal file e non dai blocchi, e chiude il suo duplicato) e quando il processo muore. Un
  errore passeggero **non** chiude il duplicato (F8.31c). Un descrittore della cassaforte resta leggibile da qui solo
  finché il documento è aperto.
- **I tetti.** Le risposte si leggono con tetti (200.000 caratteri per pagina, 2.000 collegamenti, 5.000 voci e 32 livelli
  d'indice, 2.000 risultati) e un valore fuori misura vale «documento rotto»; un indice in cerchio si visita una volta.
- **La memoria.** Le pagine passano dalla coda di engine-viewer (`FluidPageRenderer`): un thread solo, le cache, le quote del
  visore, le pagine nella memoria grafica sui telefoni deboli. Quando il processo va in background il documento si chiude
  nel motore e si riapre al ritorno, con la password di prima: `rememberFluidViewerFiles` lo tiene come il PDF di serie
  (non lo chiude del tutto), così non si chiede di nuovo la password.

## Un descrittore proxy (il NAS e la cartella sicura)

F8.31c, per Pampa Archive: i file del NAS e della cartella sicura arrivano come **descrittori proxy**
(`StorageManager.openProxyFileDescriptor`, AppFuse), dall'`Uri` di un fornitore dell'app o direttamente.

- **Dall'`Uri` del fornitore, nel registro** (la strada dell'archivio): la famiglia chiede `source.seekable()`, il descrittore
  del fornitore, che è ricercabile e quindi **non si copia**; il processo isolato ne riceve un duplicato e lo legge a pezzi.
  Le opzioni decidono la copia di ripiego: `minOf(sourceMaxCopyBytes, pdfMaxCopyBytes)`.
- **Fuori dal visore**: `FluidPdfDocument.open(context, descriptor, password, maxCopyBytes)`. **`maxCopyBytes` è 0 di
  serie**: un descrittore della cassaforte non finisce mai in chiaro nella cache. Per un file del NAS l'app può permettere
  la copia (per esempio `FluidViewerSource.DefaultMaxCopyBytes`). `open(context, uri, …, maxCopyBytes)` ha di serie i
  512 MB di prima (che valgono anche per una pipe).
- **Il ripiego, se il telefono non lascia leggere il descrittore al processo isolato** (`fstat` o il primo byte falliscono
  laggiù, o il binder non passa il descrittore): l'app prova a leggerlo lei.
  - se non lo legge neanche l'app, il file non si legge: «Non riesco a leggere il file.»;
  - se lo legge e la copia è permessa, il PDF si apre da una **copia privata** in `cacheDir/fluid-viewer` (letta coi
    tentativi, entro il tetto, cancellata alla chiusura del documento; il proxy del NAS si chiude appena la copia è fatta);
    oltre il tetto «Il PDF è troppo grande per aprirlo da una copia.»;
  - con le copie spente (la cartella sicura): «Su questo telefono il PDF si apre solo da una copia, e per questo file le
    copie sono spente.». **Mai** il `PdfRenderer` dentro il processo dell'app.
  - Le miniature fanno lo stesso con un tetto di 32 MB; oltre, l'icona del documento.
- **Cosa è provato.** Sugli emulatori il processo isolato legge il descrittore proxy (le prove lo **pretendono**: sotto,
  «Cosa è verificato dai test»); sul telefono vero la prova è da fare (`F8p31cProxyDeviceTest` e
  `FluidPdfDeviceTest#theIsolatedProcessAlwaysClosesTheDescriptorItReceived`). Il ripiego si prova fingendo il rifiuto
  (`PdfSession.refuseInEngineForTest`, solo nelle prove): un rifiuto vero non si può provocare.
- **Il ritmo.** Prima di ogni domanda il processo legge un byte all'inizio del file (la prova della revoca): con un proxy è
  una lettura in più, che di solito il kernel serve dalla sua cache.

## L'Application

Il processo isolato fa girare **anche l'`Application` dell'app** (Android crea l'`Application` in ogni processo). Lì non ci
sono file, rete né permessi: un'`Application` che all'avvio apre un DataStore, un database o la rete cade nel processo
isolato, e il motore non parte (i PDF tornano al `PdfRenderer` di serie, con un ritardo fino a 15 s alla prima apertura).
Va protetta così:

```kotlin
class ArchiveApp : Application() {
  override fun onCreate() {
    super.onCreate()
    if (FluidPdfIsolation.isIsolatedProcess()) return   // il processo del motore PDF: niente avvio
    // … l'avvio di sempre
  }
}
```

Le librerie che si avviano da sole con un `ContentProvider` (AndroidX Startup, WorkManager) non partono nel processo isolato:
i provider girano solo nel processo principale.

## Il testo per l'app e per Aria

```kotlin
val testo: FluidPdfText = FluidPdfDocument.readText(context, uri)          // apre, legge, chiude
// oppure, con un documento già aperto (anche quello del visore):
val doc = files.document(i)?.content as? FluidViewerContent.Pages
val pdf = doc?.source as? FluidPdfDocument
val testo = pdf?.text(maxChars = 50_000)                                   // FluidPdfText(text, pagesRead, pageCount, truncated)
```

Le pagine in ordine, separate da una riga vuota. Un PDF chiuso dalla password dà un testo vuoto; le pagine scansite non hanno
testo (per quelle «Leggi testo» di `engine-viewer-ocr`).

**Per Aria a pagine** (R6-C2): il modulo dichiara `FluidPdfAriaText` in
`META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`, e `FluidViewerText.pdf(context, uri, pages,
maxChars)` di `engine-viewer` lo trova da solo: il testo vero pagina per pagina coi segni («[Pagina 41]»), «Leggi testo»
solo per le pagine senza testo. L'app non scrive niente. Un PDF chiuso dalla password senza la password giusta non dà testo;
una pagina che fa cadere il motore diventa `Damaged`, senza far cadere l'app. Con `engine-viewer-ocr` la sorgente del visore è avvolta: le
capacità passano, ma il cast a `FluidPdfDocument` no; il testo si legge con `FluidPageText` (`pageText(i)`), che vale per
tutte e due.

**Dal descrittore** (R38, E-128 di Pampa Archive): `FluidViewerText.pdf(context, descriptor, …)` e
`FluidPdfAriaText.open(context, descriptor, password)` leggono **la stessa apertura** su cui l'app ha controllato il file:
il documento si apre da un duplicato del descrittore (`dup()`), che si chiude col documento, e mai da una copia privata
(`maxCopyBytes` 0). Il descrittore resta dell'app, aperto. Prova `R38E128DescriptorTest`.

**Cifrato, stabile** (R38, E-127): `FluidPdfDocument.encrypted` (`FluidPagePassword.encrypted`) è vero se il PDF si è
aperto chiuso dalla password, anche dopo lo sblocco, o se le proprietà dicono che ha una password per aprirlo
(`passwordProtected`, anche riaperto già con quella giusta). Un PDF con la sola password del proprietario (i permessi) non
è `encrypted` per questa regola: lo dice `FluidPdfProperties.encrypted`. Con «Leggi testo» l'involucro lo inoltra. Prova
`R38E127EncryptedTest` (qui e in `engine-viewer-ocr`).

## Il peso

Le librerie native (non compresse nell'APK, come le vuole Android, e compresse nel download):

| architettura | nell'APK | nel download |
|---|---|---|
| arm64-v8a | 7.217.072 B (7,2 MB) | 3.535.228 B (3,5 MB) |
| armeabi-v7a | 4.761.508 B (4,8 MB) | 2.934.896 B (2,9 MB) |
| x86 | 6.880.876 B (6,9 MB) | 3.489.637 B (3,5 MB) |
| x86_64 | 7.537.208 B (7,5 MB) | 3.731.400 B (3,7 MB) |

La `libpdfium.so` della 8179 pesa da 1,4 MB (armeabi-v7a) a 2,7 MB (x86_64) più di quella della 6322 (arm64-v8a da
4.738.808 a 6.775.976 B, +2,0 MB): quasi tre anni di PDFium, le librerie nuove e le versioni nuove di quelle di prima. Il
collegamento JNI pesa come prima.

Più il DEX del modulo: 199.880 B (0,20 MB) con `d8`, prima di R8, che lo riduce (le classi del collegamento JNI restano
intere: la libreria nativa le cerca per nome). In tutto, per arm64-v8a, circa **7,4 MB nell'APK e 3,6 MB nel download**
(`engine-viewer/families.json`). Un APK diviso per architettura (o un AAB) paga una riga sola; l'APK universale le paga
tutte e quattro (circa 26,4 MB non compressi).

**I tempi misurati** (F8.31, con la build 6322) sugli emulatori del portatile (non un telefono): l'apertura a freddo di un PDF, col processo nuovo e
le librerie da caricare, 0,9–1,8 s (fino a 4 s con l'emulatore appena acceso); il testo di una pagina 4–8 ms; «Trova» in
5 pagine 5–7 ms; la miniatura dal processo delle miniature 0,8–2,2 s la prima volta. Su un telefono vero l'avvio del
processo è più breve: va misurato sul Tab S9.

## Trappole

- **L'`Application` che cade nel processo isolato** (sopra): i PDF si aprono lo stesso, ma col `PdfRenderer` nel processo
  dell'app e dopo l'attesa del collegamento. Il registro lo dice con `FluidViewerFailure.Unsupported`.
- **Il cast alla sorgente.** Con `engine-viewer-ocr` la sorgente delle pagine è un involucro (`LiveTextRichPages`): si
  usano le capacità (`FluidPageText`, `FluidPageOutline`…), non `FluidPdfDocument`.
- **PDFium va aggiornato.** Le correzioni di sicurezza di PDFium arrivano con una build nuova: gli archivi della release
  in `engine-viewer-pdf/pdfium/<build>` (con la SHA-256 pubblicata), le impronte in `pdfium.gradle`, l'elenco delle
  librerie dentro e i pesi. Se la build nuova toglie un simbolo che il collegamento JNI usa, `preparePdfium` si ferma e
  dice quale. Il processo isolato limita il danno di un difetto, non lo toglie. F8.31b ha portato la `chromium/8179` del
  23/11/2026.
- **Sulla JVM delle prove il motore non c'è** (`Build.FINGERPRINT == "robolectric"`): la famiglia si fa da parte e i PDF
  vanno al preset di serie. Il motore si prova sul dispositivo.
- **Un nome di classe in `io.legere.pdfiumandroid`**: un'app che porta anche PdfiumAndroidKt ha le stesse classi due volte e
  il build si ferma. Si usa una delle due.
- **Le restrizioni del proprietario** (niente copia, niente stampa) non si applicano: il visore le ignora come Anteprima.

## Cosa è verificato dai test

- `PdfFactsTest` (JVM): le date dei PDF col fuso, la versione dalla testata, la cifratura dall'ultimo trailer (non da una
  parola nel testo), le righe del pannello, la parola sotto il dito, le righe della selezione, gli schemi che si aprono,
  l'indice appiattito che torna albero.
- `PdfProtocolTest` (Robolectric): ogni risposta del processo isolato torna uguale; le risposte fuori misura si rifiutano.
- `PdfPagesPresetUiTest` (Robolectric, con una sorgente finta): la password (errore, nuovo tentativo, pagine), «Indice» in
  «•••» che porta alla pagina, i collegamenti (interno, esterno, `javascript:` assente), il testo per TalkBack, la presa
  lunga e «Copia», lo sconosciuto con «Non riesco ad aprirlo».
- `FluidPdfFamilyTest` (Robolectric): la famiglia si trova da sola e passa davanti al preset di serie; dove il motore non c'è
  si fa da parte.
- `FluidViewerNoticeTest` (engine-viewer): una famiglia con la frase ferma il giro; senza, la regola di prima.
- `FluidPdfDeviceTest` (sul dispositivo; verde il 29/11/2026 sugli emulatori Android 11, 13 e 15): testo coi riquadri,
  collegamenti, indirizzi nel testo, indice, proprietà, «Trova», la pagina girata, il testo per Aria; moduli e annotazioni
  disegnati, e il confronto col `PdfRenderer` (che non li disegna né su Android 11, né 13, né 15); la password (chiuso,
  sbagliata, giusta); il cifrato senza password; il file rotto e troncato; il motore che cade (l'app resta, l'altro
  documento no); il processo isolato (`Process.isIsolated()`, un altro uid, il file dell'app che non si legge, un processo
  per documento); l'indice in cerchio e la pagina di cinque metri; il registro e la miniatura. Il descrittore proxy (come
  quello della cassaforte): fino a F8.31b la prova accettava **anche il rifiuto** (bastava «Non riesco ad aprirlo.» e
  `onRelease`), quindi non diceva che il processo isolato lo leggesse; da F8.31c la prova **pretende** l'apertura, il testo
  e «Trova» dal proxy, e la chiusura dappertutto (`onRelease`).
- `F8p31cPdfReadTest` (Robolectric): la guardia (un motore che gira a vuoto si ferma; un file lento che legge no; una
  lettura appesa e una domanda infinita sono colpa del file), i tentativi (un `EIO` si ritenta, `EACCES` no), i blocchi
  (due letture piccole, un giro solo fino al file), la prova della revoca che va al file e non ai blocchi.
- `F8p31cProxyDeviceTest` (sul dispositivo, con un proxy che fa da NAS): il NAS lento (60 pagine, 60 ms per lettura):
  apertura, testo, «Trova», pagine, `onRelease`; una pagina più lunga della soglia senza letture che si apre lo stesso, nello
  stesso processo; il motore che gira a vuoto ancora fermato e «rotto»; la lettura appesa che ferma il motore ma non il
  documento; un `EIO` ritentato dentro la lettura; un `EIO` che dura 2,5 s che fa fallire la pagina e poi la lascia aprire,
  nello stesso processo; il rifiuto finto con la copia privata (cancellata alla chiusura) e con le copie spente (la frase,
  nessuna copia, dal registro come la cartella sicura); oltre il tetto della copia. Verde il 30/11/2026 sugli emulatori
  Android 11 (3 GB) e 15 (4 GB) x86_64, insieme alle 15 prove di prima: 23 su 23 su tutti e due. Due cadute viste e
  capite: con la soglia «senza letture» a 1,5 s un emulatore carico è rimasto fermo più a lungo durante un'apertura (le
  prove ora usano 3 s, il valore vero è 30); `formsAndAnnotationsAreDrawnReadOnly` una volta su Android 15, nella suite
  intera, ha ricevuto una pagina più piccola del chiesto dalla memoria dei visori (da sola passa).
- `FluidPdfViewerDeviceUiTest` (sul dispositivo, il visore vero con PDFium): la richiesta della password, l'errore, le
  pagine dopo quella giusta; la prima pagina coi collegamenti, la presa lunga su «gatto» con «Copia», il collegamento che
  porta a pagina 3. Con `-e mostra 1` si ferma a ogni passo per guardarlo. Verde su Android 11 (3 GB) e 15 (4 GB); con la
  grafica via software dell'emulatore del portatile l'emulatore stesso è caduto su Android 13 (3 GB) e su Android 15 con 2
  GB: si prova sul telefono.

## Dove guardare

| cosa | file |
|---|---|
| la famiglia, le licenze, le miniature | `engine-viewer-pdf/src/main/kotlin/dev/antigravity/fluidengine/viewer/pdf/FluidPdfFamily.kt` |
| il documento pubblico | `FluidPdfDocument.kt`, `FluidPdfProperties.kt`, `FluidPdfStrings.kt` |
| il collegamento, la sessione, il protocollo | `FluidPdfConnection.kt`, `PdfSession.kt`, `PdfProtocol.kt` |
| il processo isolato e PDFium | `FluidPdfService.kt`, `PdfiumEngine.kt`, `src/main/kotlin/io/legere` |
| le librerie native, l'impronta, i 16 KB | `engine-viewer-pdf/pdfium.gradle`, gli archivi in `engine-viewer-pdf/pdfium` |
| le capacità e il preset | `engine-ui/.../ui/fluid/viewer/FluidPageCapabilities.kt`, `FluidPagesFeatures.kt`, `FluidPagesPreset.kt` |
| i PDF di prova | `engine-viewer-pdf/prove/genera_pdf.py` → `src/androidTest/assets/` |
