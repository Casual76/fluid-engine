<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/viewer-famiglie.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# I moduli di famiglia dei visori: engine-viewer-office, -archive, -data, -graphics, -3d, -ar, -ocr, -pdf, -all

**Il visore universale, a pezzi.** Ogni famiglia di tipi è un modulo facoltativo che si registra da sola presso il registro di [`engine-viewer`](viewer.md): basta la dipendenza Gradle, niente codice nell'`Application`. Un'app che non aggiunge un modulo **non ne paga il peso**, e quel tipo resta sconosciuto con «Apri con…». `engine-viewer-all` li raccoglie tutti, per chi (come Universal Converter) vuole aprire ogni file. Il telaio e i preset che li mostrano sono in [`../componenti/visori.md`](../componenti/visori.md). Dalla 4.0 (seconda ondata di F6C, 22 novembre 2026).

Modello mentale: **il telaio mostra, il registro sceglie, la famiglia apre, l'app possiede.** Una famiglia riceve una `FluidViewerSource` e restituisce un `FluidViewerOpened`: il contenuto (`Pages`, `Grid`, `Image`, `Custom`…), i dettagli per il pannello info e la chiusura.

## Scegliere in fretta

| l'app deve aprire… | modulo | pacchetto Kotlin |
|---|---|---|
| DOCX, ODT, RTF a pagine; XLSX, ODS in griglia; PPTX, ODP a slide | `engine-viewer-office` | `dev.antigravity.fluidengine.viewer.office` |
| ZIP, 7z, RAR 4 e 5, TAR (anche `.tgz`, `.tar.xz`, `.tar.zst`), `.gz`, `.bz2`, `.xz` | `engine-viewer-archive` | `…viewer.archive` |
| Markdown, HTML, CSV, TSV, JSON, NDJSON, XML, plist, EPUB, EML, ICS, VCF | `engine-viewer-data` | `…viewer.data` |
| HEIC e AVIF (anche sotto Android 9 e 12), RAW, TIFF, PSD, SVG; TTF, OTF, TTC, WOFF | `engine-viewer-graphics` | `…viewer.graphics` |
| GLB, glTF, OBJ, STL con la luce e l'ombra, con Filament | `engine-viewer-3d` | `…viewer.scene` |
| il modello 3D posato nella stanza con ARCore | `engine-viewer-ar` (porta `engine-viewer-3d`) | `…viewer.ar` |
| leggere il testo di foto, schermate e PDF scansiti («Leggi testo»: selezione, copia, ricerca) | `engine-viewer-ocr` (un'estensione, non un tipo) | `…viewer.ocr` |
| il PDF completo: testo vero (ricerca, selezione, copia, il testo per Aria), collegamenti, indice, password, moduli e annotazioni, proprietà, con PDFium in un processo isolato (F8.31) | `engine-viewer-pdf` ([`viewer-pdf.md`](viewer-pdf.md)) | `…viewer.pdf` |
| tutto quello che c'è sopra | `engine-viewer-all` | — (niente codice) |

## Come si installa

Con lo script, una famiglia o tutte (le dipendenze si chiudono da sole: ogni famiglia porta `engine-viewer`, `engine-ui` e `engine-foundation`; l'AR porta anche il 3D):

```powershell
powershell -ExecutionPolicy Bypass -File engine\tools\engine-install.ps1 -AppRoot . -Modules engine-ui,engine-viewer-office
powershell -ExecutionPolicy Bypass -File engine\tools\engine-install.ps1 -AppRoot . -Modules engine-ui,engine-viewer-all
```

Lo script legge `engine-viewer/families.json` (la stessa lista che controlla la build) e stampa ogni famiglia con il peso, le licenze e la riga da incollare. A mano:

```groovy
// settings.gradle dell'app, accanto agli altri moduli dell'engine
include ':engine-viewer', ':engine-viewer-office'
project(':engine-viewer').projectDir = file('engine/engine-viewer')
project(':engine-viewer-office').projectDir = file('engine/engine-viewer-office')

// build.gradle dell'app
implementation project(':engine-viewer-office')     // oppure project(':engine-viewer-all')
```

Un `engine-viewer-all` senza una famiglia (la galleria lo usa senza l'AR, che chiede la fotocamera):

```groovy
implementation(project(':engine-viewer-all')) { exclude module: 'engine-viewer-ar' }
```

**Niente da configurare per aprire.** `rememberFluidViewerFiles` e `FluidViewerFile.open` passano dal registro appena c'è una famiglia. Restano dell'app: il pannello info (sotto), le licenze, e le impostazioni delle famiglie che ne hanno (gli archivi per «Estrai tutto», i dati per le risorse di un HTML). Una famiglia con impostazioni si installa a mano, e sostituisce quella trovata:

```kotlin
FluidViewerRegistry.install(FluidArchiveFamily(onExtractAll = { extraction -> salvaInCartella(extraction) }))
FluidViewerRegistry.install(FluidDataFamily(FluidDataSettings(resources = { source, path -> cartellaDelFile(source, path) })))
```

**Il pannello info**: il telaio non sa leggere `FluidViewerDocument.details`, lo traduce l'app con la funzione della famiglia.

```kotlin
FluidViewerInfoProvider(info = { i ->
  val document = files.document(i) ?: return@FluidViewerInfoProvider null
  when (document.type.family) {
    "office" -> document.officeInfo()
    "archive" -> document.fluidArchiveViewerInfo()      // composable; null finché l'elenco non è letto
    null -> InfoDiSerie(document)                         // foto, PDF senza engine-viewer-pdf, testo: i metadati li legge l'app
    else -> fluidDataViewerInfo(document, azioni)         // dati, grafica, 3D, PDF (F8.31): fatti senza sezione, poi le sezioni
  }
}) { FluidFileViewer(count = files.count, content = files::content) }
```

**Le licenze**: ogni modulo con librerie o caratteri di terzi espone la sua lista, che si aggiunge a quella dell'engine nella pagina «Licenze e crediti» dell'app.

```kotlin
fluidLicensesSection(licences = FluidEngineLicenses + FluidOfficeLicenses + FluidArchiveLicenses +
  FluidGraphicsViewerLicenses + FluidSceneViewerLicenses + FluidArViewerLicenses)
```

**In inglese** (F8.52) ogni lista dei moduli ha la gemella con le descrizioni in inglese: `FluidOfficeLicensesEnglish`,
`FluidArchiveLicensesEnglish`, `FluidGraphicsViewerLicensesEnglish`, `FluidSceneViewerLicensesEnglish`,
`FluidArViewerLicensesEnglish`, `FluidOcrLicensesEnglish` e `FluidPdfLicensesEnglish`. Le righe di
`FluidEngineLicenses` restano in italiano; il titolo e la nota di `fluidLicensesSection` li passa l'app.

## I pesi

Misurati da F6C.15 nella bench della galleria (R8 come la release, firmata di debug), il 23 novembre 2026: per ogni modulo il **DEX** del suo pacchetto e delle sue librerie (con `apkanalyzer dex packages` e la mappa di R8), gli **asset** e le **librerie native** di ogni architettura, dalle voci dell'APK. I numeri stanno nella voce `apk` di ogni famiglia in `engine-viewer/families.json`, e la pagina «Pesi» della galleria li legge da lì. La frase `weight` di ogni famiglia resta quella del suo pacchetto, con il suo metodo.

| modulo | arm64-v8a | armeabi-v7a | x86 | x86_64 | di cui | licenze |
|---|---:|---:|---:|---:|---|---|
| `engine-viewer-office` | 837,8 KB | 837,8 KB | 837,8 KB | 837,8 KB | DEX 103,3 KB; i caratteri Carlito, Caladea, Liberation (solo latino) 734,5 KB nell'APK (1,29 MB grezzi); nessuna libreria nativa | caratteri OFL-1.1 |
| `engine-viewer-archive` | 2,4 MB | 1,9 MB | 2,7 MB | 2,7 MB | `libarchive-jni.so` 2.406.200 B (arm64), DEX 118,7 KB con il ripiego dei 7z cifrati, le licenze 20,1 KB | libarchive BSD-2-Clause, il collegamento Android Apache-2.0; dentro zlib, bzip2, xz (0BSD), lz4, zstd, Mbed TLS; Commons Compress, IO, Codec, Lang Apache-2.0, XZ for Java 0BSD |
| `engine-viewer-data` | 101,0 KB | 101,0 KB | 101,0 KB | 101,0 KB | solo DEX: nessuna libreria, uguale per ogni architettura | nessuna libreria di terzi |
| `engine-viewer-graphics` | 186,5 KB | 186,5 KB | 186,5 KB | 186,5 KB | solo DEX, con AndroidSVG ed ExifInterface | Apache-2.0 |
| `engine-viewer-3d` | 6,4 MB | 4,9 MB | 7,1 MB | 6,9 MB | le librerie native di Filament (`libfilament-jni.so`, `libgltfio-jni.so`, `libfilament-utils-jni.so`) 6.645.392 B (arm64), DEX 46,6 KB, l'ambiente IBL e il piano d'ombra 52,4 KB | Filament Apache-2.0; ambiente e ombra originali, licenza dell'engine |
| `engine-viewer-ar` | 317,0 KB | 263,4 KB | 327,2 KB | 317,0 KB | misurato da F6C.16 nel suo APK di prova, senza R8: DEX 143,3 KB (il modulo e ARCore), il materiale della fotocamera 8,9 KB, il JNI di ARCore; Filament è contato nel 3D | ARCore: condizioni aggiuntive di Google, col permesso della GPL-3.0 § 7 (F8.41); materiale originale |
| `engine-viewer-pdf` | 7,2 MB | 4,8 MB | 6,9 MB | 7,5 MB | F8.31b: le librerie native di PDFium 160.0.8179.0 (`libpdfium.so` della build `chromium/8179` e `libpdfiumandroid.so`, non compresse nell'APK; nel download 3,5 / 2,9 / 3,5 / 3,7 MB) più il DEX del modulo ([`viewer-pdf.md`](viewer-pdf.md), «Il peso») | PDFium BSD-3-Clause e Apache-2.0 (con dentro FreeType, OpenJPEG, libjpeg-turbo, Little CMS, zlib, ICU, Abseil, cpu_features, AGG, libc++ e, dalla 8179, Brotli, Highway, libyuv, Dragonbox e fast_float: `LICENSES/PDFium.md`); PdfiumAndroidKt Apache-2.0 |
| `engine-viewer-ocr` | 16,1 MB | 1,6 MB | 1,6 MB | 16,6 MB | misurato da F8.17b nella bench con R8 (bytedeco 1.5.14): le librerie native di Tesseract, Leptonica e JavaCPP 14.468.480 B (arm64; bytedeco non dà le librerie a 32 bit, dove «Leggi testo» non compare), il modello `ita.traineddata` 1,28 MB nella voce compressa (2,7 MB grezzo), DEX 320,9 KB (i collegamenti tenuti per JavaCPP) | Tesseract, JavaCPP Apache-2.0; Leptonica BSD-2-Clause e le sue librerie d'immagine; modello Apache-2.0 |

Per confronto, `engine-viewer` da solo (il registro, PDF, testo, GIF, Media3) porta 65,5 KB di DEX. Il DEX conta le classi del pacchetto del modulo e delle sue librerie: il codice che R8 fonde in classi di altri pacchetti (alcune lambda) resta fuori, quindi è una stima per difetto. Lo script della misura è `artifacts/liquid-glass/sessioni/f6c-15/strumenti/misura-pesi.py` del worktree dei visori; i numeri sono nella voce `apk` di `families.json`.

Le attese della ricerca, per arm64 (`visori-2.md`), contro la misura: archivi 2,35 MB (2,4), 3D circa 7 MB (6,4), Office circa 1,5 MB con i caratteri latini (0,84), gli altri sotto 0,5 MB (dati 0,10, grafica 0,18).

## La build lo controlla (F6C-h)

- **`checkViewerFamilies`**, prima dei test di `engine-viewer` e di `engine-viewer-all`, legge i classpath risolti: `engine-ui` non arriva a nessuna famiglia né a una libreria di decodifica; `engine-viewer` non arriva a nessuna famiglia; ogni famiglia porta solo le librerie della sua **lista ammessa** in `families.json`, con licenza e peso. Una libreria nuova fuori lista ferma la build. Prima di guardare il grafo vero, il controllo si prova da solo su sette grafi finti.
- **R8 tiene le famiglie** senza regole a mano: con le ottimizzazioni riscrive `ServiceLoader.load(…)` in una lista con la famiglia; con `-dontoptimize` tiene `META-INF/services` rinominato; senza il modulo non resta nessuna classe. Lo prova l'app di prova `:engine-viewer-prova-app` (`checkViewerFamilyApks`, tre sapori: il modulo di prova costa 123 byte).
- **`checkArViewerManifests`**: `CAMERA` e `com.google.ar.core=optional` stanno solo nell'APK con `engine-viewer-ar`, mai in quello del 3D da solo né nella galleria.
- PDFium (F8.31 e F8.31b, `engine-viewer-pdf`): `libpdfium.so` dagli archivi della build `chromium/8179` di
  bblanchon/pdfium-binaries nel repository, il collegamento JNI dall'AAR di PdfiumAndroidKt (un byte cambiato a 32 bit),
  con le impronte verificate e i simboli del collegamento controllati (`preparePdfium`); `checkPdfiumElfAlignment`
  controlla i segmenti `LOAD` a 16 KB delle due a 64 bit prima dei test.
- Le `.so` di libarchive, Filament, ARCore e (da F8.17b, con bytedeco 1.5.14) Tesseract, Leptonica e JavaCPP sono
  allineate a 16 KB: segmenti `LOAD` a 16384 e voci allineate nello zip. Si controlla un'APK con
  `python -I tools/allineamento-16kb.py <apk>`; bytedeco 1.5.11 e 1.5.12 erano a 4 KB (Android 16 lo segnala a ogni avvio
  di un'app di debug, Google Play non le accetta per le app per Android 15 e oltre).

## engine-viewer-office

**Cosa apre.** DOCX, ODT e RTF con un modello comune (paragrafi, tabelle, figure, sezioni) e un impaginatore Android: pagine come il documento, con il conteggio che cresce mentre impagina (`Pages` con `countFinal`). XLSX e ODS nella `Grid`, con le schede colorate, le righe e colonne bloccate, le larghezze di SpreadsheetML. PPTX e ODP a slide, una per pagina, nel formato della presentazione. La miniatura per la griglia dell'app (`thumbnail`) è quella salvata nel documento solo se dice qualcosa: se manca, è rotta, minuscola (meno della metà della misura chiesta) o quasi tutta di un colore, come le miniature bianche che Word e PowerPoint salvano spesso, il modulo disegna la prima pagina, la prima slide o l'inizio del primo foglio con il suo impaginatore, entro 2 s, come Quick Look (F6C.15b). La griglia dell'app non mostra mai un riquadro bianco. Un documento cifrato o troncato va allo sconosciuto col motivo.

**I caratteri con le misure di Word** (scelta di Alessio del 22 novembre): Carlito al posto di Calibri, Caladea di Cambria, Liberation Sans, Serif e Mono di Arial, Times New Roman e Courier New, solo latino (1,25 MB). Per i documenti in quei caratteri lo stesso numero di pagine e gli stessi a capo del PDF di Word, sul corpo di prova. Aptos, i caratteri senza gemello e le scritture non latine (greco, cirillico, arabo, CJK) vanno in sostituzione, con l'a capo approssimato, e il pannello lo dice («caratteri sostituiti»).

**API.** `FluidOfficeFamily`; `FluidViewerDocument.officeInfo()` per il pannello (autore, date nella lingua e nel fuso del dispositivo, applicazione, parole, misure della pagina, caratteri e sostituzioni, fogli e formule, slide, note, oggetti omessi); `FluidOfficeLicenses`. **Le parole** (F8.52) stanno in `FluidOfficeStrings` (tipi, pannello, segnaposto, errori in `errors`); in inglese `FluidOfficeStrings.current = FluidOfficeStrings.english()` all'avvio, e le date del pannello seguono il telefono se è in inglese, altrimenti l'inglese americano.

**Limiti.** Le corrispondenze dei caratteri sono misurate solo sul corpo di prova. Intestazioni, piè e note hanno un corpo semplificato; i blocchi ancorati stanno al paragrafo d'ancoraggio; campi complessi, caselle di testo, più colonne e tabelle annidate vanno ancora coperti; i collegamenti nel testo non si attivano. I fogli mostrano i risultati di formula salvati (niente ricalcolo; per ODS il testo di presentazione), con tetti alle parti e alle celle; un formato numero oltre 255 caratteri (il tetto di Excel) non si applica e il numero si mostra com'è, e i formati si preparano una volta per foglio (R2). Grafici, SmartArt e alcuni oggetti diventano un segnaposto col titolo. Prestazioni sul Tab S9: la prima pagina del documento di 300 pagine in 431 ms, il foglio di 100.000 celle in 65 ms, al più +128 MiB di memoria.

**Il tetto del documento (F8.90, E-63 di Pampa Archive):** `FluidOfficeFamily.MaxDocumentBytes`, 128.000.000 byte. Vale per il **file** (la copia privata che il modulo ne fa: oltre, `TooLarge`, anche per la miniatura) e per le **parti scompattate** dello zip, sommate. Un'app che decide prima se aprire o scaricare usa questa costante, senza copiarne il numero. Per un file del NAS che si scarica prima di aprirlo si dà come tetto: `FluidViewerOptions(sourceMaxCopyBytes = FluidOfficeFamily.MaxDocumentBytes, copyBeforeOpen = true)`, così un documento troppo grande non si scarica per niente. **Non è un'opzione**: dal lato del file si può già solo abbassare con `sourceMaxCopyBytes` (vale il minore), e alzarlo non è sicuro, perché è il limite di memoria dei lettori, insieme agli altri (32 MB per parte, XML, celle, pagine). Un campo nuovo in `FluidViewerOptions`, che sta in `engine-viewer` e non conosce le famiglie, non servirebbe. Provato in `F8p90OfficeLimitTest`.

**F9.13 · Il testo per Aria:** `FluidOfficeText` (un `FluidViewerTextExtractor` di `FluidViewerText`) legge Word, fogli
(un foglio dopo l'altro, le righe con le tabulazioni), presentazioni (una diapositiva dopo l'altra, con le note),
OpenDocument e RTF dall'XML del pacchetto, senza disegnare e senza Android. Un pacchetto protetto o rotto: `Damaged`; le
immagini non si leggono (un DOCX grande col testo piccolo passa). Provato in `F9p13OfficeTextTest`.

## engine-viewer-archive

**Cosa apre.** Con libarchive (`me.zhanghai.android.libarchive` 1.1.7, libarchive 3.8.8): ZIP (anche AES), 7z, RAR 4 e 5, TAR e i compressi. La pagina di «D · Mix»: la tinta leggera, le cartelle come tessere di vetro, i file in un gruppo pieno, il percorso delle cartelle annidate, l'ordinamento e i filtri. **Un file dentro si apre col suo preset** attraverso lo stesso registro (un PDF a pagine, un'immagine, un DOCX se c'è Office, altrimenti lo sconosciuto con «Apri con…»), e Indietro torna nella cartella, alla stessa posizione. I 7z cifrati passano da Commons Compress e XZ (il ripiego si toglie con `-PfluidArchiveSevenZipAes=false`); un RAR cifrato dice **«Questo archivio RAR protetto non si apre qui»** con «Apri con…» (F8.33); un archivio danneggiato tiene le voci lette, con l'avviso. «Apri con…» (di una voce aperta o dell'archivio intero) **non mostra l'app stessa** nel selettore, e se nessun'altra app apre il file la pagina dice «Nessun'altra app apre questo file» (`FluidArchiveStrings.noApp`) invece di aprire un selettore vuoto (F8.30, E-04 di Pampa Archive).

**API.** `FluidArchiveFamily(onExtractAll)`: «Estrai tutto» c'è solo se l'app passa la callback, che riceve una `FluidArchiveExtraction` (le voci `FluidArchiveEntry`, `writeFiles` con l'avanzamento `FluidArchiveProgress`; solo i file regolari con percorso relativo). `fluidArchiveViewerInfo()` per il pannello (con la versione di libarchive); `FluidArchiveLicenses`. Un `FileProvider` del modulo, non esportato, concede la sola lettura delle anteprime mandate fuori su richiesta.

### Archivi riapribili e voci scelte (F8.33, E-06 di Pampa Archive)

La richiesta di `onExtractAll` vale solo dentro la callback, mentre la pagina è aperta. Un'app di archivi deve poter
**riprendere un'estrazione dopo che il processo è stato ucciso** (in un Worker o alla pagina ricreata), **estrarre solo
alcune voci** e **accorgersi se intanto il file è cambiato**. Per questo:

| ho bisogno di… | uso |
|---|---|
| scegliere le voci nella pagina («Seleziona», il segno sulle righe, «Estrai 3 voci») | `FluidArchiveFamily(strings, onExtract = { richiesta -> … })`: la stessa callback riceve le scelte (`richiesta.whole` falso) e, senza `onExtractAll`, anche «Estrai tutto» |
| scrivere le voci in una cartella del disco senza file a metà | `richiesta.writeTo(FluidArchiveTarget.directory(cartella, FluidArchiveConflict.Rename))` |
| aprire un archivio fuori dalla pagina (un Worker, una ripresa) | `FluidArchive.open(context, uri, nome, expected = impronta)` (anche `open(file)` e `open(source)`), poi `extract(voci, password, target) { avanzamento -> … }` |
| sapere se è ancora lo stesso file | `archivio.fingerprint.encode()` da salvare col lavoro; alla ripresa `FluidArchiveFingerprint.decode(…)` come `expected`: un altro file è `FluidArchiveException` con `FluidArchiveProblem.Changed` |
| chiedere la password solo se serve | `archivio.needsPassword(voci)`, `checkPassword(…)`; un 7z con l'elenco cifrato: `needsPasswordToList` e `unlock(…)` |
| alzare i limiti per un file grande ma onesto | `FluidArchiveLimits(maxEntryBytes = …, maxTotalBytes = …)` (il rapporto `maxRatio` resta: è lui che ferma le bombe) |
| l'errore nella pagina «Trasferimenti» | `errore.transferFailure()`: il genere (`password`, `unsupported`, `damaged`, `changed`, `limit`, `conflict`) con la frase dell'archivio |

```kotlin
// Nella pagina: le voci scelte, con l'impronta per la ripresa.
FluidViewerRegistry.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { richiesta ->
  val lavoro = coda.nuovaEstrazione(richiesta.files, richiesta.fingerprint?.encode())   // l'app salva cosa resta
  richiesta.writeTo(FluidArchiveTarget.directory(cartella))
}))
// Alla ripresa, in un Worker: lo stesso file o niente, e la password si chiede di nuovo (non si salva mai).
FluidArchive.open(context, uri, nome, expected = FluidArchiveFingerprint.decode(lavoro.impronta)).use { archivio ->
  val restanti = archivio.entries.filter { it.path in lavoro.daFare }
  archivio.extract(restanti, password, FluidArchiveTarget.directory(cartella)) { passo -> lavoro.fatta(passo.current) }
}
```

- **L'impronta** (`FluidArchiveFingerprint`): la revisione dell'app (un ETag, la versione di un documento nel cloud), il
  peso e la data quando si sanno (la data dalla sorgente: `FluidViewerSource.modifiedAtMillis()`, dal disco o dalla
  colonna `last_modified` del provider), e sempre un'impronta SHA-256 dell'elenco e dei primi e ultimi 64 KiB del file:
  negli ZIP e nei 7z lì stanno i CRC delle voci, quindi un contenuto cambiato a parità di peso e di data si vede. Una data
  che il provider non dice più non basta a dire «cambiato»; un'impronta diversa sì.
- **La pagina ricreata** (il processo ucciso, la rotazione) salva la selezione, il fatto di essere in selezione e
  l'impronta nel suo stato (`rememberSaveable`); con lo stesso file li rimette, con un altro li lascia cadere col
  percorso aperto e lo dice in cima: «L'archivio è cambiato da quando l'hai lasciato: la selezione è stata tolta.». La
  password non si salva mai: dopo una ripresa si chiede di nuovo. **La selezione è compatta** (R6-C1): un bit per voce, al
  numero della voce nell'archivio (uguale con ogni codifica dei nomi), mai i percorsi; nello stato salvato al più 1,25 KB
  a 10.000 voci, con tutto o con metà scelto (prima ~2 MB, oltre il limite di Android: `TransactionTooLargeException`
  quando l'app va dietro). «Seleziona tutto» è un passo solo (prima una voce alla volta: 1,6 s a 10.000 voci sul PC) e
  **prende le voci che si vedono** (scelta di Alessio del 30/11, come File di iOS): i file della cartella aperta col filtro
  scelto, o i risultati della ricerca, fra quelli che si estraggono; non più tutto l'archivio. Le voci scelte in un'altra
  cartella restano scelte, e la riga in cima dice quante sono in tutto; «Deseleziona tutto» toglie solo quelle che si
  vedono. Il perimetro sta in una riga (`ArchiveSession.selectAllScope`).
- **Niente a metà.** Tutto ciò che si controlla senza un'uscita si controlla prima della prima (e prima di chiamare la
  callback dell'app, che altrimenti sceglierebbe una destinazione per niente): il RAR protetto, la password che manca
  (`PasswordNeeded`) o è sbagliata (provata su una voce cifrata sola, la più piccola), i limiti sui pesi dichiarati (per
  `writeTo` e `FluidArchive`; dalla R38 non per la richiesta all'app, vedi sotto), le voci che non ci sono più. Una voce che si ferma a metà (un errore, un annullamento) va a `FluidArchiveTarget.abandoned`;
  la cartella di serie scrive ogni voce in un file nascosto accanto (`.nome.….fluid-part`) e la rinomina solo intera,
  rimette la data della voce, e alla ripresa toglie i pezzi lasciati da un processo ucciso. **I file a metà sono di un
  lavoro** (R6-C1): ogni `FluidArchiveTarget.directory(…)` li tiene dall'apertura alla pubblicazione (un registro del
  processo e il lucchetto del file, che vede anche un altro processo), e si toglie solo quello che nessuno tiene più.
  Due estrazioni nella stessa cartella non si cancellano il lavoro: con «Rinomina» il secondo `README.txt` diventa
  «README (2).txt» quando si pubblica. Prima la seconda toglieva il file a metà della prima, che si fermava con un
  errore.
- **I RAR protetti** non si estraggono: libarchive non decifra i RAR e nessun decodificatore qui è verificato per la loro
  cifratura. La pagina e `FluidArchive` lo dicono per intero (`FluidArchiveProblem.RarProtected`) senza aprire un'uscita.
  ZIP cifrati (ZipCrypto e AES, libarchive) e 7z cifrati (Commons Compress) restano quelli provati sul dispositivo.

### L'estrazione dell'app (R38, E-129…E-133 di Pampa Archive)

Un'app di archivi estrae **col suo motore** (durevole, con le sue conferme): la pagina le passa la richiesta e basta.

| ho bisogno di… | uso |
|---|---|
| estrarre oltre i limiti del visore (un video da 2 GB, 50.000 voci, un rapporto alto) | niente: con `onExtract` o `onExtractAll` i limiti di `FluidArchiveLimits` (peso per voce, peso totale, rapporto, numero) **non fermano più la richiesta**; li decide l'app (VIS-30/D-40) |
| la password che la persona ha scritto nella pagina | `richiesta.password()`: una copia nuova a ogni chiamata, da azzerare (`fill('\u0000')`) dopo l'uso; `null` senza password o a richiesta finita |
| sapere di quale file è la richiesta (due finestre) | `richiesta.file`: il `FluidViewerFile` della pagina, lo stesso che l'app ha aperto |
| dire «la prendo io» senza `writeTo`, e chiudere la selezione | `richiesta.accepted()`: idempotente, vero se la richiesta è presa; a richiesta finita (o annullata) falso e senza effetto |
| scrivere con l'engine invece che col proprio motore | `richiesta.writeTo(…)`, come prima: al più una volta, anche dopo `accepted()`, e **coi limiti della famiglia** |
| sapere prima di chiedere la cartella se `writeTo` ce la farà | `richiesta.fitsWriteTo`: vero se pesi dichiarati, rapporto e numero stanno nei `limits` della famiglia (una voce senza peso dichiarato, o che mente, può fermarlo lo stesso a metà) |

```kotlin
FluidViewerRegistry.install(FluidArchiveFamily(FluidArchiveStrings(), onExtract = { richiesta ->
  val finestra = finestre.di(richiesta.file)                                      // E-131: la finestra del file
  if (finestra != null) {
    val password = richiesta.password()                                           // E-130: la copia è dell'app
    finestra.apriFoglioEstrazione(richiesta.files, richiesta.whole, password)     // il foglio la azzera alla fine
    richiesta.accepted()                                                          // E-133: la selezione si chiude
  }
}))
```

- **Cosa resta, sempre.** Percorsi assoluti o con `..` (zip slip), collegamenti, file speciali, nomi doppi (anche solo
  per le maiuscole, con `lowercase`) e il nome di una cartella non arrivano mai all'app (`Unsafe`); un RAR protetto non
  si estrae; una
  voce cifrata vuole la password, che la pagina chiede e prova **prima** di chiamare l'app (sbagliata, l'app non è
  chiamata e la pagina la richiede). **Un elenco letto in parte non si estrae** (revisione R38, bloccante 1), né per
  intero né a voci scelte, come nella R37: i doppioni e i nomi di cartella dopo il punto dove l'elenco si è fermato non
  si vedrebbero. Resta «Apri con…» della pagina, e il ripiego dell'app («Estrai…» dal suo menu, sul file intero).
  Avviso: i nomi doppi si confrontano con `lowercase(Locale.ROOT)`, non col *casefold* dei dischi di Android 11 e
  seguenti: `Straße` e `STRASSE`, o `ﬀ` e `ff`, passano come due nomi diversi. Chi estrae col suo motore su un disco che
  li confonde deve controllarli da sé.
- **Dove stavano i limiti.** L'elenco all'apertura (`ArchiveGuard.sanitize`, il lettore nativo e il ripiego 7z quando
  si sblocca l'elenco, ora tutti e due con `ArchiveListingGuard`), il controllo prima della richiesta
  (`ArchiveGuard.preflight`), la prova della password e la scrittura dell'engine (`ArchiveExtractor.run` con
  `GuardedOutput`). Con l'estrazione dell'app i primi tre non hanno più peso, rapporto e numero (`ArchiveGuard.listing`);
  la scrittura dell'engine (`writeTo`) tiene i limiti della famiglia: Archive non la usa, e un'app che la usa con file
  grandi alza `limits` (o guarda `fitsWriteTo`).
- **Il tetto della memoria.** Senza il numero di `FluidArchiveLimits` l'elenco si ferma comunque a **200.000 voci**
  (o al numero dell'app, se è più alto) **e a 16 milioni di caratteri di nomi**, cartelle implicite comprese (revisione
  R38, bloccante 2: 200.000 nomi da 1.000 caratteri tenevano 222 MiB, e un `.tar.gz` di ~20 MB faceva cadere l'app).
  **Ogni voce paga il suo nome**, anche una voce-cartella che ripete un nome già visto (l'elenco tiene una stringa per
  voce: 200.000 voci-cartella uguali da 1.000 caratteri, in un `.tar.gz` da 1,6 MB, tenevano 207 MiB); il risparmio vale
  solo per le cartelle implicite, contate una volta. Il budget dei caratteri vale anche senza l'estrazione dell'app.
  Oltre, la pagina dice che l'elenco è letto in parte, e non si estrae (sopra). L'elenco e il suo albero **a riposo e
  con nomi ASCII** restano sotto i 96 MiB (`R38E129ListingMemoryTest`: 37 MiB con 200.000 nomi corti, 17 con nomi da
  1.000 caratteri, 16 con le voci-cartella ripetute, 58 con le cartelle profonde). Con nomi non ASCII in maiuscolo
  (stringhe UTF-16 e le copie in minuscolo di `sanitize`) il picco grezzo arriva a circa 114 MiB.
- **L'elenco in flusso** (TAR, `.tar.gz`, `.gz` di un file solo), che per elencare deve decomprimere i dati: con
  l'estrazione dell'app smette di leggerli oltre **1.000:1** sul compresso (almeno 64 MiB). Un TAR si ferma lì, letto in
  parte; un `.gz` di un file solo resta intero, col peso «sconosciuto». Niente più caricamento senza fine su una bomba.
- **La prova della password** prima della richiesta legge al più **32 MiB** decompressi: senza errori fin lì la password
  vale buona. Quindi **la password può risultare buona anche se è sbagliata, quando la voce provata supera 32 MiB** (un
  formato che si accorge dell'errore solo alla fine dei dati); il motore dell'app la verifica comunque. La voce provata è la **meno costosa da raggiungere**:
  in un 7z solid o in un TAR conta anche quello che sta prima (prima era la più piccola, anche dopo 2 GiB di altre voci).
- **L'anteprima resta coi limiti** del visore, **per la voce scelta**: una voce oltre 128 MiB dichiarati non si apre, e
  quella che li supera mentre si legge (o supera il rapporto, o mente sul peso) si ferma al primo byte di troppo, anche
  con un decodificatore che non controlla niente. Le voci saltate per arrivarci non contano più (revisione R38): la nota
  dopo un video da 200 MiB si apre. Le miniature delle righe restano come prima (archivi fino a 64 MiB). `FluidArchive` (fuori dalla pagina) tiene i suoi
  `limits` come prima.
- **La password** non compare mai in `toString` della richiesta (dice solo se c'è) né nei registri. La copia
  dell'engine per la richiesta si azzera quando la callback finisce, anche se lancia; la pagina tiene la sua finché è
  sbloccata (come prima), e la copia dell'app è dell'app. Nota: il campo della password della pagina (`ArchivePage`)
  tiene il testo in una `String` di Compose finché il foglio è aperto, come prima della R38; si svuota all'invio.
- **La selezione** si chiude dopo «Estrai N voci» se l'app ha scritto con `writeTo` **o** ha chiamato `accepted()`;
  se la callback finisce senza nessuno dei due (la scelta della cartella annullata) o è annullata, resta. `accepted()` e
  la fine della richiesta stanno sotto lo stesso lucchetto: un `accepted()` che ha risposto vero chiude sempre la
  selezione, uno arrivato dopo la fine risponde falso.

**Le parole** (R4) stanno in `FluidArchiveStrings`, italiane di serie: la pagina, «•••», gli avvisi e gli errori, la password, le righe dei file e il pannello, e dalla F8.33 la selezione (`select`, `done`, `selectAll`, `deselectAll`, `selected`, `extractSelected`, `duplicatesDetail`) e i motivi nuovi (`rarProtected`, `conflict`, `changedSinceLeft`). Un'app in un'altra lingua installa `FluidArchiveFamily(strings = FluidArchiveStrings(…), onExtractAll = …)`; in inglese c'è `FluidArchiveStrings.english()` (F8.49, anche `find`, il tasto «Trova» in basso, che prima non si poteva cambiare). Le sigle dei formati, delle compressioni e delle codifiche non si traducono. Le misure del testo vengono dalla scala del tema: nella riga di un file 17 sp il nome, 15 sp la riga sotto e 13 sp la dimensione, come le altre liste.

**Sicurezza e limiti.** Niente percorsi assoluti né con `..` (zip slip); i collegamenti simbolici e gli hard link si vedono ma restano inattivi; anteprima al più 128 MiB per voce, lettura complessiva al più 512 MiB e 10.000 voci, rapporto al più 200:1 sopra 1 MiB, controllato durante la copia (zip bomb); la cache usa nomi casuali. **Dalla F8.33 l'estrazione non si fida del decodificatore** (`ArchiveGuard` e `ArchiveExtractor` in `ArchiveExtractor.kt`, uno per la pagina e per `FluidArchive`): l'elenco si ripulisce di nuovo dai percorsi non sicuri; le voci con lo stesso nome (anche solo per le maiuscole, come su un disco che non le distingue) o col nome di una cartella restano fuori tutte e due e si contano (`skippedDuplicates`, la riga in selezione); prima della prima uscita si rifanno i conti sui pesi dichiarati; mentre si copia, un'uscita sorvegliata (`GuardedOutput`) ferma la voce che supera il peso che dichiara (un archivio che mente è «danneggiato») o i limiti (una bomba senza peso dichiarato); la cartella di serie ricontrolla che il percorso resti dentro anche seguendo i collegamenti che ci sono già. I limiti si cambiano con `FluidArchiveLimits` (`FluidArchiveFamily(…, limits = …)`, `FluidArchive.open(…, limits = …)`); dalla R38, con `onExtract`/`onExtractAll`, nella pagina valgono per l'anteprima e per `writeTo`, non per la richiesta all'app (vedi «L'estrazione dell'app»). Uno ZIP senza nomi Unicode parte in CP437, e il selettore offre Shift-JIS e UTF-8. **I nomi Unicode** (F8.61, E-43 di Pampa Archive): il binario Android di libarchive non ha iconv, e senza un charset dichiarato ogni nome UTF-8 (ZIP col bit 11, TAR PAX, RAR 5) o UTF-16 (7z, RAR 4) con un carattere fuori dall'ASCII dava un avviso che il JNI trasforma in eccezione, cioè «Archivio danneggiato» con 0 voci. Ora il lettore dichiara UTF-8 (`Archive.setCharset`): accenti, giapponese, emoji fuori dal piano base e nomi del Mac in NFD escono giusti, **in NFC** (`archiveSafePath` normalizza anche i nomi decodificati sul JVM). Un avviso su un nome non ferma più l'elenco (`readNextHeader2` con una voce nostra): un nome coi byte che non si leggono resta fuori e si conta fra i nascosti, come un percorso non sicuro. **Un errore di lettura del file non è un archivio rotto**: un `errno` di lettura (EIO, EACCES, EBADF, ENOENT…) dà `FluidArchiveProblem.Unreadable` («non si legge»), il formato che non torna `Broken`. Prove: `F8p61ArchiveNamesTest` (JVM) e `F8p61ArchiveNamesDeviceTest` (i due archivi del corpus con la libreria vera; `src/androidTest`). La libreria nativa non cambia. Il ripiego 7z decodifica al più 64 MiB, con AES al più 2^24 iterazioni; un 7z cifrato che non si legge nemmeno senza password (tronco, intestazione rovinata) dice «Archivio danneggiato» invece di richiedere la password, mentre un errore dentro i dati cifrati resta «password sbagliata», come in 7-Zip (R2).

**La dipendenza nativa.** L'AAR Maven dichiara `minCompileSdk=37`, mentre l'engine compila con SDK 36: il modulo verifica l'impronta dell'AAR (`prepareLibarchive`), include i binari JNI intatti e controlla i riferimenti contro `android.jar` 36 (`checkLibarchiveAndroidApi36`). Va tolto quando l'engine compilerà con SDK 37.2.

**La cartella sicura** (R38). Con `FluidViewerOptions(innerFiles = false)` (E-140) l'elenco resta, ma le voci non si
aprono, non hanno l'anteprima della riga e non c'è «Estrai tutto» né la scelta delle voci, anche se l'app dà `onExtract`:
nessuna copia in `cache/fluid-archive-preview`, nemmeno dell'archivio intero: «Apri con…» di un archivio cifrato o
oltre i limiti c'è solo se l'app dà il suo `openWith`. «Apri con…» di una voce e dell'archivio parte dal contesto in cui la
pagina è composta (E-136), non da quello dell'applicazione della richiesta. Nel visore sigillato (E-139) la voce aperta non
ha «Condividi» né «Apri con…» dell'engine. Prove `R38E140InnerFilesTest`.

## engine-viewer-data

**Cosa apre**, tutto con letture proprie, **senza nessuna libreria**:
- **Markdown** con `FluidMarkdown` in una lista pigra, e «Reso | Sorgente»; le immagini restano testo alternativo.
- **HTML** in `FluidWebContent`, con JavaScript spento e **nessuna rete**: le risorse relative vengono dalla cartella che l'app concede (`FluidDataSettings.resources`), le remote sono bloccate e contate («Carica immagini» c'è solo se l'app dà il client). In tema scuro una pagina senza colori suoi prende quelli del tema; una con i suoi colori li tiene.
- **CSV e TSV** nella `Grid`, letti a flusso (100.000 righe): il separatore si riconosce (`,` `;` tab `|`), le virgolette seguono RFC 4180, l'intestazione resta ferma.
- **JSON, JSONC, NDJSON, XML e plist** (anche binario) come albero, con un punto colorato per tipo, «Mostra altri 100», «Albero | Testo»; oltre 150.000 nodi la lettura si ferma; un errore mostra riga e colonna con «Mostra nel testo».
- **EPUB** 2 e 3 a capitoli, con l'indice in un foglio e «Capitolo 3 di 12 · 24%»; con DRM la pagina «Protetto da DRM».
- **EML**: la scheda delle intestazioni, il corpo e gli allegati, che si aprono col registro dentro la pagina («‹ Torna al messaggio»).
- **ICS** e **VCF** come schede: l'evento con la tessera della data, i fusi, la giornata intera e le ripetizioni dette a parole; i contatti con la foto. «Aggiungi al calendario» e «Aggiungi ai contatti» sono l'«Apri con…» dell'app.

**API.** `FluidDataFamily(settings)` con `FluidDataSettings(resources, remoteImages, openLink, openFile, strings, locale)` e `FluidDataStrings`; `fluidDataViewerInfo(document, actions, thumbnail, settings)`, che va bene per ogni famiglia che mette i fatti senza sezione e il resto in sezioni (il peso sotto il nome lo scrive con le parole di `settings`; di serie quelle della famiglia installata).

**In inglese** `FluidDataStrings.english()`: le pagine (F8.49) e, dalla F8.52, tutto il resto, coi gruppi `typeNames` (i nomi dei tipi), `page` (albero, sorgente, capitoli, allegati, miniature), `info` (il pannello), `calendar` (schede, stati, avvisi e la regola di ripetizione: «Every week on Monday and Wednesday, until June 30, 2027»), `contacts` (le etichette) ed `errors` (file non validi, DRM, ZIP). **Date e numeri** seguono `FluidDataSettings.locale`; senza, di serie l'italiano su ogni telefono (come prima), in inglese la Locale del telefono se è inglese, altrimenti en-US (`FluidDataStrings.formatLocale`): «Tuesday, December 1, 2026», «3:05 PM», «100,000», «2.4 MB».

**La regola «nessuna rete».** Il modulo non chiede `INTERNET` e non ha API di rete: tutto passa dal contenitore chiuso di `FluidWebContent`. Sul Tab S9 la prova con un server finto ha contato zero richieste.

**`Custom` dentro `Custom`.** Il telaio ha una barra sola per pagina e vince l'ultimo preset che la registra: un allegato aperto dentro una mail prende la barra, e la mail la riprende quando lo si chiude. Se la barra del telaio diventasse una pila, il giro non servirebbe più.

**Limiti.** La griglia CSV legge a pezzi anche le righe più lunghe. Una cella mostra al più 1.000 caratteri seguiti da «…» e le celle successive restano leggibili. Un CSV in UTF-16 o UTF-32 si trascrive in cache fino a `FluidViewerOptions.sourceMaxCopyBytes`. Annullare l'apertura ferma la trascrizione o il conteggio e cancella la copia.

Per JSON, XML e plist oltre 512 livelli, l'errore indica la riga e l'albero letto fin lì resta. Il testo generato per un plist binario o per copiare un ramo si ferma a 4.194.304 caratteri, chiude gli oggetti, gli elenchi o gli elementi XML aperti e segnala «… (testo tagliato)». La ricerca è disponibile nella vista Testo. Gli EPUB a impaginazione fissa scorrono. Una voce EPUB tronca o col CRC sbagliato dà un errore.

**F9.13 · Il testo per Aria:** `FluidDataText` legge un EPUB capitolo per capitolo, nell'ordine della spina, senza i tag;
con un DRM: `Damaged`. Provato in `F9p13EpubTextTest`.

**Nel visore sigillato** (R38, E-139: `FluidViewerPolicy(sealed = true)`): i dati si mostrano tutti, ma niente esce. Niente
«Aggiungi al calendario» né «Aggiungi ai contatti», niente copie negli appunti (gli eventi, i contatti, un campo con la
presa lunga, un valore dell'albero, il testo del Markdown), i collegamenti non portano fuori (né `openLink` dell'app né il
gestore di sistema), il testo della mail non si seleziona, e la pagina web (HTML, EPUB, corpo della mail) ha un foglio che
toglie la selezione: la vista (`ClosedWebView`) rifiuta il menu della selezione e le scorciatoie di copia, e
`DataWeb.sealed` toglie dai fogli e dagli `style` della pagina le regole `user-select` (anche più specifiche e con
`!important`) prima del foglio sigillato (`DataWeb.SealedCss`, in testa e in coda). Il Markdown sigillato non si
seleziona e il blocco di codice non si copia. La voce aperta di una mail (l'allegato) non ha «Condividi» né «Apri con…».
**La mail senza copie** (E-140: `FluidViewerOptions(innerFiles = false)`): il corpo e l'elenco degli allegati restano, gli
allegati non si aprono e non finiscono in cache. Prove `R38E139DataSealedTest`, `R38E139SealedMarkdownTest`,
`R38E140MailTest`.

## engine-viewer-graphics

**Cosa apre.** HEIC e HEIF col decoder di Android 9, AVIF da Android 12 (sotto, il ripiego della famiglia: il loro tipo ha priorità −10, quindi parte solo se il decoder della piattaforma fallisce). RAW (DNG, CR2, CR3, NEF, ARW) con il JPEG della fotocamera e l'EXIF, e il pannello dice «sviluppo della fotocamera»; per il DNG si prova prima il decoder Android. TIFF di più pagine nel visore a pagine; PSD e PSB dal composito o dalla miniatura JPEG; SVG con AndroidSVG, netto a ogni zoom (anche SVGZ: dalla F8.61 un `.svgz` viene qui anche se comincia con la firma gzip, e non va più agli archivi, nemmeno nelle miniature; [`viewer.md`](viewer.md), «Il risolutore»), con la scacchiera chiara dietro le parti trasparenti. I caratteri TTF, OTF, TTC e WOFF1 nel **provino**: l'esemplare grande, i fatti in capsule di vetro, la frase a 18, 28 e 42 sp, gli assi variabili come cursori, e nel pannello la tabella `name` (autore, versione, licenza), le tabelle e gli alfabeti. WOFF2 e i codec mancanti danno il motivo e «Apri con…».

**F8.38, i descrittori proxy.** La decodifica di Android (HEIF, AVIF, DNG, e l'ultimo tentativo della miniatura DNG) passa da `FluidDecodedImage.decode(context, request.source, …)` di engine-viewer, che **non riapre** il descrittore da `/proc/self/fd/N`: un descrittore proxy del NAS o della cartella sicura di un archivio (AppFuse) non si riapre così. Dall'`Uri` di un fornitore decide `ImageDecoder` sul `ContentResolver`; da una sorgente scritta a mano un `AssetFileDescriptor` nuovo della sorgente. Così il DNG dal NAS si vede con la decodifica di Android («Decodifica DNG di Android»), non solo con l'anteprima della fotocamera, e i tasselli dello zoom riaprono la sorgente: prima riaprivano un `/proc/self/fd/N` già chiuso.

**API.** `FluidGraphicsFamily`, `FluidGraphicsViewerLicenses`; il pannello con `fluidDataViewerInfo`. **Le parole** (F8.52) in `FluidGraphicsStrings` (il pannello, il provino dei caratteri in `fonts`, gli errori in `errors`); in inglese `FluidGraphicsStrings.current = FluidGraphicsStrings.english()` all'avvio (la frase del provino diventa «The quick brown fox…»).

**Limiti.** TIFF al più 512 pagine e 12 MP per pagina (16 MP al massimo; strisce o tasselli, 8 e 16 bit, grezzo, PackBits, LZW, Deflate). PSD composito grezzo o RLE (il CMYK con una conversione semplice). SVG al più 8 MiB anche decompresso; font al più 32 MiB.

## engine-viewer-3d

**Cosa apre.** GLB e glTF 2.0 con Filament 1.71.5 (gltfio), con i materiali PBR; STL (binario e ASCII) e OBJ (col MTL) diventano un GLB in memoria. **Un OBJ si apre anche senza il suo MTL** (F8.96, richiesta E-68 di Pampa Archive): da un `content://` di Sfoglia il modulo non sa leggere il file accanto, e prima un `mtllib` che non si leggeva fermava il modello, così il visore passava alla scheda generica; ora le parti prendono il materiale grigio di serie, come in Quick Look, e una texture che manca lascia il colore del materiale. Il tipo lo decide l'estensione registrata anche quando il MIME di `MimeTypeMap` non è `model/obj` (`application/x-tgif`, nessuno, `text/plain`): l'app non deve passare `model/obj`. Il modello sta in una `TextureView` sul fondo del tema, con l'ambiente IBL e l'ombra a terra; il vetro della chrome lo campiona (sfocato, mai nero). Un dito ruota, due zoomano e spostano, il doppio tocco e «Inquadra» rimettono la vista; le animazioni partono col tasto «Riproduci». Il pannello dice vertici, triangoli, materiali, texture, animazioni e misure. Alla chiusura `Engine` e risorse si liberano. Su un dispositivo dove Filament non si apre, la pagina lo dice con «Apri con…».

**API.** `FluidSceneFamily`, `FluidSceneViewerLicenses`; per un'app che vuole il modello nel suo renderer, `openFluidSceneModel(source)` → `FluidSceneModel` (`stats`: `FluidSceneStats`; `load(engine)` → `FluidLoadedScene`, da chiudere prima dell'engine sullo stesso thread). I file a fianco di un glTF o di un OBJ (MTL e texture) arrivano da `openRelative(path)` della sorgente: nel visore li dà l'app con `FluidViewerOptions.relative` (F8.102, richiesta E-77 di Pampa Archive: il percorso le arriva ripulito, [`viewer.md`](viewer.md#i-file-accanto-f8102)), fuori dal visore una `FluidSceneSource` o `FluidViewerSource.of(…, relative = …)`. Senza, un glTF con file esterni non si apre (la galleria mostra un GLB), un OBJ sì, senza i materiali dell'MTL. Un `mtllib` o una texture dell'MTL che escono dalla cartella (`../`, assoluti, uno schema) dalla F8.102 non fermano più l'OBJ: non si chiedono a nessuno e valgono come assenti; un vicino che chi lo dà non riesce a leggere, o oltre il tetto del modello, lo stesso. Le frasi `errors.missingMaterial` e `errors.missingTexture` dalla F8.96 non si usano più. `FluidSceneViewerExtension` è l'aggancio per l'AR. **Le parole** (F8.52) in `FluidSceneStrings` (pannello, comandi, «Apri con…», errori in `errors`); in inglese `FluidSceneStrings.current = FluidSceneStrings.english()` all'avvio.

**Limiti.** GLB e glTF al più 1.000.000 di triangoli, 3.000.000 di vertici e 96 MiB fra file e risorse; STL e OBJ al più 250.000 triangoli. Le texture si misurano dalle intestazioni prima di Filament (R2): al più 8192 pixel per lato e 64 Mi di pixel al livello base in tutto (256 MiB in RGBA8), in PNG, JPEG, KTX2 o WebP. Il conto include strati e facce, esclude le mipmap e le allocazioni native di Filament. Gli altri formati passano al ripiego. Percorsi esterni, URL remoti e Draco danno un ripiego esplicito. USDZ resta sconosciuto.

## engine-viewer-ar

**Cosa fa.** Il tasto «AR» compare nella barra del 3D solo dove ARCore c'è (se mancano i servizi, offre Google Play); la fotocamera si chiede **dopo il tocco** e una spiegazione. Il modello si posa con un tocco su un piano orizzontale, o con «Posa al centro», a 1,0× con la base sul piano (glTF e GLB in metri, OBJ e STL un metro per unità); il pizzico va da 0,1× a 10×, due dita lo girano attorno alla verticale, il trascinamento segue il piano. Riusa l'ambiente e l'ombra del 3D; il renderer 3D si sospende mentre l'AR è in primo piano, e Back o «Torna al modello» rilasciano tutto. Non registra immagini né audio; Cloud Anchors e Geospatial sono spenti. Serve Android 8.1.

**API.** `FluidArSceneExtension` (si scopre da sola con `ServiceLoader` dal 3D), `FluidArViewerLicenses`.

**Da sapere.** Il modulo dichiara `CAMERA` (con la fotocamera facoltativa) e `com.google.ar.core=optional` nel manifest: un'app che lo include chiede la fotocamera agli utenti che toccano «AR», e la sua scheda nello store lo dice. Per questo la galleria Fluid Glass non lo include.

**La licenza (F8.41).** ARCore (`com.google.ar:core` 1.51.0) viaggia dentro l'APK, con la sua libreria nativa, e non è libero: Google lo distribuisce con le «ARCore Additional Terms of Service» (il nome nel suo POM). Dal 30 novembre 2026 (scelta di Alessio, E-20) l'engine lo copre con il permesso della GPL-3.0 § 7 in [`LICENSES/Permesso-librerie-Google.md`](../../../LICENSES/Permesso-librerie-Google.md), lo stesso di Play services e Firebase, richiamato in testa al `build.gradle` del modulo: un'app può distribuire l'engine insieme ad ARCore. Il permesso vale per il codice di Alessio; per le parti di LibrePods in `engine-ui`, che arriva col 3D, resta il dubbio scritto in quel file. Le condizioni di ARCore chiedono anche che i termini dell'app dicano che l'app contiene ARCore di Google e che il suo uso segue i Termini di servizio e l'Informativa sulla privacy di Google: il foglio prima della fotocamera nomina ARCore e apre l'informativa, i Termini vanno nei termini dell'app. Vale anche per chi prende `engine-viewer-all` senza escludere l'AR.

## engine-viewer-ocr

**Cosa fa.** «Leggi testo» nei visori, come **Testo attivo** di iOS (Live Text, VisionKit `ImageAnalysisInteraction`, in
Foto, Anteprima e Quick Look): le foto e le schermate (`FluidViewerContent.Image`) e i documenti a pagine (i PDF
scansiti) ricevono da soli il riconoscimento del testo, **sul telefono e mai in rete**. Non apre un tipo nuovo: è
un'**estensione dei visori** (`FluidViewerExtension` di [`engine-viewer`](viewer.md)), che si scopre con `ServiceLoader`
come le famiglie. Dei documenti a pagine tocca solo i **PDF**: le pagine di Office hanno già il loro testo e capacità
loro (le note del relatore) che un involucro nasconderebbe. Basta la dipendenza (o `engine-viewer-all`): `rememberFluidViewerFiles` la usa. Dalla 4.0 (F8.17).

**Come si comporta.**
- La pagina **ferma da 450 ms** si legge in sottofondo (una lettura alla volta nel processo, tutta fuori dal filo
  principale; le librerie native di Tesseract si caricano nel suo filo alla prima lettura; i risultati restano in
  memoria, un file riaperto è già letto se il visore ne sa la data di modifica, se no si rilegge a ogni apertura (R2: allo
  stesso indirizzo può esserci un'altra foto); una lettura cominciata si finisce e si ricorda anche se la pagina se ne va
  o la ricerca cambia, perché Tesseract non si ferma a metà pagina). Se c'è testo compare **il tasto di Testo attivo** in basso a destra, sopra la fila
  dei comandi, nello spazio dello schermo (`FluidViewerPageAccessory` di `engine-ui`): compare sfocato e si fa nitido
  (arriva da solo, R7), si ritira con le barre al tocco.
- **Il tasto** accende la modalità: la foto si vela di nero al 45% e **le righe restano chiare** con un contorno bianco
  leggero; accanto compaiono «Testo» (l'elenco delle righe) e «Copia tutto», e il primo numero, mail o link diventa
  un'azione rapida nell'angolo in basso a sinistra (come VisionKit). La riga sta sempre nella larghezza dello schermo
  (F8.17b): il tasto c'è sempre intero; «Copia tutto» resta solo se all'azione rapida rimangono 160 dp, se no si usa
  quello del foglio «Testo»; l'azione rapida lunga finisce coi puntini e sotto 80 dp non compare. I comandi sono vetro
  sulla pagina del visore, che sfocano. **La foto fa posto ai comandi** (R4): con la modalità accesa e la foto alla
  misura dello schermo, se l'ultima riga riconosciuta cadrebbe sotto la fila dei comandi (una schermata alta quanto il
  telefono) la foto si rimpicciolisce dall'alto quanto basta, al più fino all'80%, con una molla e senza sfocatura (l'ha
  chiesto il dito); spegnendo torna com'era, e ingrandita resta com'è. Le maniglie e il menu restano della stessa misura. Per TalkBack ogni riga diventa un elemento
  nel suo posto, nell'ordine della lettura, con l'azione «Copia la riga»; il tasto è un interruttore («attivo»/«spento»).
- **Tieni premuto su una parola** per selezionarla, anche con la modalità spenta (come in Foto); poi il dito allarga la
  selezione. Con la modalità accesa basta un tocco. **Le maniglie** di iOS (la sbarra col pallino) spostano i due capi; la
  selezione segue le righe (un pezzo di riga per riga toccata, storto come la riga in una foto storta). Sopra (o sotto) compare **il menu** di vetro con «Copia»,
  «Seleziona tutto» e «Condividi»: resta almeno 8 dp dentro l'immagine e dentro lo schermo e si sposta invece di tagliarsi,
  come iOS (R1, dal tablet); in un'immagine più stretta del menu sta al centro. Un tocco fuori la toglie. **Le maniglie e
  il menu sono un pezzo comune di `engine-ui`** (R6, scelta di Alessio del 30/11): `FluidTextSelectionMenu` (il menu, il suo
  posto nel livello dello schermo del visore o dentro l'immagine, `FluidTextSelectionMenuTags` per le prove),
  `drawFluidTextSelectionHandles` e `fluidTextSelectionHandleAt` (le maniglie e il dito che le prende,
  `FluidTextSelectionDefaults`: 28 dp di presa, 8 dp dal bordo). Lo usa anche il testo vero dei PDF
  ([viewer-pdf](viewer-pdf.md)): nei due visori la selezione è la stessa.
- **Lo zoom, le pagine e le rotazioni**: il disegno sta **dentro** il riquadro dell'immagine che lo zoom del visore
  ingrandisce, quindi le righe seguono la foto da sole (pizzico, doppio tocco, spostamento, schermo girato); le maniglie
  e il menu restano della stessa misura a ogni zoom (la scala si legge nel disegno), e **nitidi**: niente strati fuori
  schermo, che si disegnerebbero a 1× e poi si ingrandirebbero (il velo si stende fuori dalle righe con un ritaglio, R1).
  Nei PDF il disegno sta sopra ogni
  pagina del preset (`FluidPageOverlays`), che cresce col pizzico. I riquadri sono in coordinate 0..1 dell'immagine
  dritta (EXIF applicato dallo stesso decodificatore del visore); `FluidTextQuad.rotated` li gira di quarti di giro.
- **«Scansiona, poi leggi»** (F8.17d): in una **foto storta di un foglio** (girato di più di 1,5° o in prospettiva, più
  di un quinto della foto, bordi trovati con fiducia almeno 0,8) si legge **la pagina raddrizzata** coi bordi e la
  prospettiva dello scanner (`engine-scan-core`), e ogni riga torna sulla foto con la stessa prospettiva: un
  quadrilatero storto come il foglio. Per chi guarda non cambia niente: il velo, la selezione, le maniglie e i tocchi
  seguono le righe vere (si tocca il quadrilatero della parola, non il rettangolo che la contiene). Sulla foto di prova
  della lettera Tesseract passa dal 41% di caratteri sbagliati (righe spezzate e mescolate) a pochi punti. Le schermate,
  le pagine già dritte e le foto senza foglio si leggono intere come prima. Solo le foto: le pagine dei PDF scansiti
  sono già dritte. `FluidLiveText.straightenSheets = false` lo spegne.
- **«Testo»** apre il foglio «Testo trovato»: il campo per **cercare nelle parole trovate** (con «3/12» e le frecce;
  senza maiuscole né accenti), i risultati in giallo sulla foto, e l'elenco delle righe con **numeri, indirizzi, mail e
  link toccabili** (`FluidDetectedText`); toccare una riga la seleziona sulla foto. Nei PDF scansiti c'è anche «Trova» del
  preset delle pagine (`FluidPageTextSearch`), che legge fino a 40 pagine.
- Il dito resta nitido (F8): niente sfocature su selezione e maniglie. Col movimento ridotto il velo e il tasto
  compaiono subito.

**Il riconoscimento.** `FluidTextRecognizer` è il contratto; di serie `FluidTesseractRecognizer`: **Tesseract 5.5**
(Apache-2.0; 5.5.3 coi collegamenti JavaCPP 1.5.14 di bytedeco, pronti per le pagine da 16 KB), da Maven Central, e il
modello LSTM «fast» dell'italiano
(`ita.traineddata`, Apache-2.0, 2,7 MB negli asset; riconosce anche l'inglese e le lingue con l'alfabeto latino). Prima
della lettura l'immagine passa in grigio con **la luce della carta pareggiata** (la stessa idea del filtro «Documento»
dello scanner) e il testo piccolo si ingrandisce fino a 2400 px sul lato lungo. La copia dei pixel e la preparazione
stanno sul filo di Tesseract, con una copia sola dell'immagine (4 byte per pixel, R2); il testo delle parole e
l'iteratore di Tesseract si liberano a ogni lettura (R1: prima ogni lettura con testo lasciava memoria nativa). Le librerie native ci sono per
**arm64-v8a e x86_64**: su un telefono a 32 bit il tasto non compare. Un'app può dare un altro riconoscitore con
`FluidLiveText.recognizer` (per esempio ML Kit, se lo sceglie: la domanda è nel rapporto di F8.17).

**La memoria nativa (R36 · MG-08).** Il Tesseract è uno per processo, su un filo suo: si carica alla prima lettura
(circa 100 ms) e tiene in memoria nativa il modello e le sue tabelle, decine di MB fuori dallo heap di Java.
`FluidTesseractRecognizer` è `AutoCloseable`: `release()` (e `close()`, che fa lo stesso) lo chiude (`TessBaseAPI.End()`)
e lo libera. Si chiama da qualunque filo, anche dal principale, e non aspetta: la chiusura va in coda sul filo di
Tesseract **dopo la lettura in corso**, mai a metà. Chiamata più volte o da più fili vale una volta. Il Tesseract è
condiviso da tutti i riconoscitori, quindi liberarlo da uno vale per tutti, e **ognuno resta utilizzabile**: la lettura
dopo lo ricarica da sé (altri 100 ms circa). Il posto giusto è l'`onTrimMemory` dell'app, o l'uscita da una pagina che
leggeva molte immagini. La prova, col Tesseract vero: `Mg08TesseractReleaseTest` (liberato una volta sola anche se
chiamato due volte, ricaricato alla lettura dopo con le stesse righe, `close()` e `use`, rilasci da tre fili mentre
quattro letture girano senza romperne nessuna).

```kotlin
override fun onTrimMemory(level: Int) {
  super.onTrimMemory(level)
  if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) FluidTesseractRecognizer(this).release()
}
```

**API.** `FluidLiveTextExtension` (trovata da sola); `FluidLiveText` (`recognizer`, `strings`, in inglese
`FluidLiveTextStrings.english()` dalla F8.49, `enabled`, `straightenSheets`, `lastError` per i log dell'app (in Logcat solo il tipo dell'errore: il messaggio di un file che non si
apre ha il percorso, R1), la memoria dei risultati; `read(context, key, findSheet = true) { foto }` legge
una foto passando dal foglio); per un visore dell'app: `FluidLiveTextState`, `FluidLiveTextOverlay(state)` dentro il riquadro dell'immagine e
`FluidLiveTextControls(state)` in un posto fermo dello schermo; il modello `FluidRecognizedText` (blocchi, righe, parole,
`FluidTextQuad` con `isUpright`, `distanceTo`, `between`; `search`, `text(from, to)`); `FluidOcrLicenses`. Il modulo
porta `engine-scan-core` (i bordi e la prospettiva dello scanner, senza fotocamera né manifest: `requires` in
`families.json`).

```kotlin
// Un visore mio (non FluidFileViewer): il disegno nel riquadro che il mio zoom ingrandisce, i comandi fermi.
val state = remember { FluidLiveTextState(aspect) }
LaunchedEffect(uri) { state.show(FluidLiveText.read(context, uri.toString()) { decodifica(uri) }) }
Box(Modifier.aspectRatio(aspect).graphicsLayer { scaleX = zoom; scaleY = zoom }) {
  Image(foto, null, Modifier.fillMaxSize())
  FluidLiveTextOverlay(state)
}
FluidLiveTextControls(state, Modifier.align(Alignment.BottomEnd))
```

**Da sapere.** Un'app che lo include aggiunge al suo `build.gradle` (le intestazioni C e l'eseguibile dentro i jar di
bytedeco non servono):

```groovy
android { packaging { resources { excludes += ['lib/*/include/**', 'lib/*/tesseract', 'META-INF/native-image/**'] } } }
```

**Limiti.** La scrittura a mano si legge male (Tesseract è fatto per lo stampato); i riquadri di Tesseract sono dritti
(una riga storta in una foto ha il rettangolo che la contiene); la ricerca nei PDF scansiti legge al più 40 pagine; niente
«Traduci» né «Cerca sul web» (fuori dal telefono). I tempi e la qualità misurati sono nel rapporto di F8.17.

**Con `engine-viewer-pdf` (F8.31).** Un PDF col testo vero tiene le sue capacità (password, indice, collegamenti, testo)
dentro l'involucro di «Leggi testo» (`LiveTextRichPages`), e Tesseract legge solo le pagine senza testo (le scansioni); la
ricerca è quella del documento più le parole riconosciute di quelle pagine.

**Per l'app e per visore** (R38). `FluidViewerFiles.ocrText(i)` dà all'app le pagine già lette (E-125), per
`FluidViewerText.pdf(…, ocr = …)`: l'estensione le espone con `FluidViewerExtension.recognizedText` (le pagine in vista o in
memoria; quelle col testo vero del PDF no, le dà il PDF). `FluidViewerOptions(extensions = false)` spegne «Leggi testo» per
un visore o un file (E-138), lasciando `FluidLiveText.enabled` all'app intera; `FluidLiveText.forget(file)` dimentica i
risultati di un file solo (la cartella che si richiude). Nel visore sigillato (`FluidViewerPolicy(sealed = true)`, E-139)
«Leggi testo» resta, senza azione rapida, «Copia tutto», «Copia» e «Condividi» della selezione, dati toccabili nel foglio
«Testo» e «Copia la riga» di TalkBack. Prove `R38E125OcrTextTest`, `R38E127EncryptedTest` (l'involucro inoltra `encrypted`),
`R38E139LiveTextSealedTest`.

## engine-viewer-pdf

Il PDF completo, con PDFium in un processo isolato: testo vero, collegamenti, indice, password, moduli e annotazioni,
proprietà; un PDF ostile fa cadere solo il suo processo e la pagina dice «Non riesco ad aprirlo». Passa davanti al
`PdfRenderer` di serie (priorità 10). Tutto, con la tabella delle versioni di Android, il processo isolato, l'`Application`
da proteggere e il peso, in [`viewer-pdf.md`](viewer-pdf.md). Le licenze: `FluidPdfLicenses`.

## engine-viewer-all

Niente codice: `api` verso `engine-viewer` e una riga per famiglia, che si accende quando il modulo è nel build (nel `settings.gradle` dell'engine o nel blocco che scrive `engine-install.ps1`). `checkViewerFamilies` controlla che ogni famiglia ammessa che è nel build stia qui, e che il modulo di prova no. Il peso è la somma dei pesi.

## Il registro, in breve

L'ordine dei candidati, il ripiego e la sorgente sono nella scheda di [`engine-viewer`](viewer.md#il-registro-e-i-moduli-di-famiglia). In una riga: un eseguibile non arriva mai a una famiglia; la firma vale più dell'estensione, che vale più del MIME, poi la priorità; un `open` che dà `null` o un'eccezione passa al candidato dopo, tranne un'eccezione con la frase per la persona (`FluidViewerException.notice`, F8.31), che ferma il giro; il ripiego è lo sconosciuto col motivo.

## Scrivere un modulo di famiglia

1. Un modulo Android che dipende con `api` da `engine-viewer`.
2. Una classe che implementa `FluidViewerFamily` (`id`, `types`, `open`, se serve `thumbnail`), dichiarata in `src/main/resources/META-INF/services/dev.antigravity.fluidengine.viewer.FluidViewerFamily`.
3. I tipi con `FluidViewerFamilyType(id, label, extensions, mimeTypes, signature, kind, priority, preset)`; la firma con `FluidViewerSignature.bytes`, `ascii`, `zipEntry` («cartella/» vale per tutto sotto) o `anyOf`. Un tipo con un'estensione, un MIME o un `kind` da eseguibile non nasce.
4. Per i file dentro i file: `FluidViewerRegistry.open(request.context, FluidViewerSource.of(…), request.options, …)`.
5. La voce in `families.json`, con le librerie ammesse, la licenza e il peso, e la riga in `engine-viewer-all`.

L'esempio piccolo è `engine-viewer/prova/famiglia` (il tipo `.prova`).

## Nella galleria «Visori»

La galleria di Fluid Glass include `engine-viewer-all` senza l'AR e mostra **un file per tipo di ogni famiglia** (i corpi di prova dei moduli, in `sample/src/main/assets/visori/`), la scena **«Senza moduli»** (gli stessi file con il solo `engine-viewer`), la pagina **«Pesi»** (da `families.json`) e la prova con **Universal Converter** ([`../componenti/visori.md`](../componenti/visori.md#la-galleria-visori-f6c15)).

## Cosa resta da provare in mano

Raccolto dai rapporti dei pacchetti (F6C.11–F6C.16), per la sessione sul tablet (F6C.6):
- **TalkBack ascoltato davvero** su tutte le famiglie: le pagine Office e la griglia (una riga alla volta), l'elenco dell'archivio, l'albero JSON (una riga detta una volta, «aperto» e «chiuso»), le schede ICS e VCF, il cursore «Weight» del provino, i tasti del 3D, l'AR;
- Office: la fedeltà della pagina durante il pizzico, giudicata a occhio;
- archivi: il DOCX dentro lo ZIP con Office presente, e il movimento dalla miniatura nella galleria completa;
- dati: «‹ Torna al messaggio» sopra un PDF allegato, il pannello laterale da 840 dp con un CSV e un JSON, il passaggio di capitolo di un EPUB col dito vero, `:engine-viewer-data:connectedDebugAndroidTest` intero;
- 3D: le texture KTX2 (la prova ha usato KTX1), la sfocatura dei tasti quando il modello li copre;
- AR: la resa della fotocamera (l'anteprima era quasi nera), la posa su un piano vero, l'ombra, i gesti, la scala del testo 2,0, la riprova con l'APK finale.

## Dove guardare

| cosa | file |
|---|---|
| la lista ammessa, i pesi e le licenze | `engine-viewer/families.json` |
| il controllo di build | `engine-viewer/viewer-families.gradle` (`checkViewerFamilies`), `engine-viewer-ar/build.gradle` (`checkArViewerManifests`) |
| Office | `engine-viewer-office/src/main/kotlin/.../office/` (`FluidOfficeFamily.kt`, `OfficeViewerInfo.kt`), i caratteri in `src/main/assets/office` |
| archivi | `engine-viewer-archive/src/main/kotlin/.../archive/` (`FluidArchiveFamily.kt`, `NativeArchive.kt`, `ArchivePage.kt`) |
| dati | `engine-viewer-data/src/main/kotlin/.../data/` (`FluidDataFamily.kt`, `FluidDataInfo.kt`) |
| grafica e font | `engine-viewer-graphics/src/main/kotlin/.../graphics/` (`FluidGraphicsFamily.kt`) |
| 3D | `engine-viewer-3d/src/main/kotlin/.../scene/` (`FluidSceneFamily.kt`, `FluidSceneModel.kt`, `SceneTexture.kt`) |
| AR | `engine-viewer-ar/src/main/kotlin/.../ar/` (`FluidArSceneExtension.kt`) |
| i corpi di prova | `src/test/resources` e `src/androidTest/assets` di ogni modulo |
| la galleria | `sample/.../ViewerGallery.kt`, `sample/.../viewer/VisoriFamilies.kt`, `VisoriPesi.kt`, `VisoriSenzaModuli.kt` |
