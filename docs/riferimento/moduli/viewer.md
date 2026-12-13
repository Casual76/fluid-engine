<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/viewer.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-viewer

**I decodificatori dei visori di file e il registro delle famiglie**: il PDF col `PdfRenderer` della piattaforma, il testo col riconoscimento del charset, un tetto di lettura e i colori di sintassi, le GIF e le WebP animate con `ImageDecoder`, gli adattatori per il `Player` di Media3, il risolutore da MIME o estensione al preset e, dalla seconda ondata, il **registro** dei moduli di famiglia (Office, archivi, dati, grafica e font, 3D, AR: [`viewer-famiglie.md`](viewer-famiglie.md)). Pacchetto `dev.antigravity.fluidengine.viewer`, dalla 4.0 (F6C.4, registro F6C.8).

È un **modulo opt-in**, come `engine-richtext` e `engine-ai-ui`: si installa con `engine-install.ps1 -Modules …,engine-viewer`. Il telaio dei visori ([`FluidFileViewer`](../componenti/visori.md), la scheda dei sei preset) e i suoi preset stanno in `engine-ui` e **non decodificano niente**: ricevono un `FluidViewerContent` già pronto (un composable, una sessione, un sorgente di pagine o di righe). Questo modulo è il modo di serie di prepararlo da un file o da un `Uri`. Un'app che ha già i suoi decodificatori (Coil, un visore a tasselli, il suo player) passa i suoi contenuti e non lo include.

Modello mentale: **il telaio mostra, il modulo apre, l'app possiede.** Il file, il player e i permessi restano dell'app; il modulo li legge e restituisce oggetti da chiudere.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| sapere con che preset si mostra un file, senza leggerlo | `FluidViewerType.of(mimeType, nome)` → `preset`, `kind`, `language` |
| aprire una lista di file nel visore, con i ripieghi | `rememberFluidViewerFiles(files, openWith, share, media)` e `FluidFileViewer(count = files.count, content = files::content)` |
| aprire un file solo, fuori da Compose | `file.open(context)` → `FluidViewerDocument` (da chiudere) |
| un PDF | `FluidPdfPageSource.open(context, uri)` → `FluidViewerContent.Pages(source)`; `close()` quando la pagina esce |
| un PDF con testo, collegamenti, indice, password, moduli e proprietà, aperto in un processo isolato | `engine-viewer-pdf` ([`viewer-pdf.md`](viewer-pdf.md)): si registra da solo e passa davanti a `FluidPdfPageSource` |
| un file di testo o di codice | `fluidReadTextFile(context, uri, nome)` → `FluidTextDocument` (o `null` se è binario) → `FluidViewerContent.Text(doc)` |
| i colori di sintassi di righe che ho già | `FluidSyntax.highlight(righe, lingua)` o, a pezzi, `FluidSyntax.highlighter(lingua)` con gli stati |
| una GIF o una WebP animata | `FluidDecodedImage.decode(context, uri)` → `image.content(nome)` |
| un video o un audio col mio `Player` di Media3 | `rememberFluidMedia3Session(player)` → `fluidMedia3Content(session, video = true)` |
| capire perché un file è finito allo sconosciuto | `FluidViewerDocument.failure` (`FluidViewerException` con un `FluidViewerFailure`) |
| aprire anche DOCX, ZIP, Markdown, SVG, font, modelli 3D | la dipendenza del modulo di famiglia, o `engine-viewer-all` ([`viewer-famiglie.md`](viewer-famiglie.md)): si registra da sola |
| sapere quali famiglie ci sono, toglierne o metterne una configurata | `FluidViewerRegistry.families`, `uninstall(id)`, `install(famiglia)` |
| l'elenco dei tipi che i preset di serie aprono, per i filtri «Apri con…» del manifest | `FluidViewerType.builtinTypes` (estensioni e MIME per preset) e, per la build, `engine-viewer/viewer-types.json` (F8.36) |
| aprire un file che non ha un `Uri` (la voce di un archivio, un allegato, un flusso) | `FluidViewerRegistry.open(context, FluidViewerSource.of(…))` |
| scrivere una famiglia mia | `FluidViewerFamily` in `META-INF/services` (sotto, e [`viewer-famiglie.md`](viewer-famiglie.md#scrivere-un-modulo-di-famiglia)) |
| tasselli da 200 MP, motion photo, un lettore con coda | **non questo modulo**: il composable dell'app come `FluidViewerContent.Image` o `Media` |
| riaprire un documento o un testo dove l'utente era (pagina, zoom, riga) | `FluidViewerResumeProvider(rememberFluidViewerResume(files)) { FluidFileViewer(…) }` (sotto, «Riprendi dallo stesso punto») |
| portare le posizioni su un altro dispositivo | `FluidViewerResumeStore.get(context)`: `observe`, `export`, `import` |
| sfogliare cartelle e aprire i file da lì | [`files.md`](files.md) (`engine-files`) |
| le miniature dal provider o da una mia sorgente, prima che le faccia l'engine | `CompositionLocalProvider(LocalFluidThumbnailSource provides FluidThumbnailSource.Provider) { … }` (F8.89, E-60; [sotto](#le-miniature-già-fatte-e-la-cache-dellapp-f889)) |
| le miniature dei file tenute su disco fra un avvio e l'altro | `FluidFileThumbnails.appCache = object : FluidThumbnailCache { … }`, con la revisione del file in `FluidViewerFile.revision` (F8.89, E-60) |
| opzioni del visore per un file solo (il tetto della copia, «solo lettura») | `rememberFluidViewerFiles(list, optionsFor = { file -> … })` (F8.89, E-61; [sotto](#le-opzioni-di-un-file-e-i-file-lenti-f889)) |
| scaricare prima un file lento (il NAS) col peso, l'avanzamento e «Annulla» | `FluidViewerOptions(copyBeforeOpen = true, sourceMaxCopyBytes = …)` per quel file (F8.89, E-61) |
| dare al visore i file accanto (il `mtllib` di un OBJ, le texture, i `.bin` di un glTF) | `FluidViewerOptions(relative = { file, path -> … })` (F8.102, E-77; [sotto](#i-file-accanto-f8102)) |
| un visore protetto (la cartella sicura): solo alcune famiglie, nessuna scelta dai soli byte, niente «Leggi testo», niente file dentro i file | `FluidViewerOptions(families = setOf(…), familiesFromBytes = false, extensions = false, innerFiles = false)` (R38, E-136, E-138, E-140; [sotto](#il-visore-protetto-r38-e-136-e-138-e-140)), più `FluidViewerPolicy(sealed = true, print = false)` attorno al visore ([`../componenti/visori.md`](../componenti/visori.md)) |
| il testo che «Leggi testo» ha già riconosciuto, per Aria | `FluidViewerText.pdf(context, uri, ocr = files.ocrText(i), …)` (R38, E-125; [sotto](#il-testo-per-aria-fluidviewertext-40-f913)) |
| il testo di un PDF dalla stessa apertura su cui ho controllato il peso | `FluidViewerText.pdf(context, descriptor, …)` (R38, E-128) |
| il pannello «Informazioni» di un file **fuori dal visore** (una pagina di file, i recenti) | `FluidFileInfoSheet(info, onDismissRequest)` di engine-ui (F8.43, E-26); le informazioni di un elemento di `engine-files` con `fluidFileItemInfo(item, where)` |
| le voci Condividi, Apri con… e Copia del menu del file, con l'indirizzo (e il permesso) **solo al tocco** | `files.fileActions(i, FluidViewerFileCommands(outgoing = { file, gesto -> FluidViewerOutgoing(uri) }))` (F8.49, E-35; [`../componenti/visori.md`](../componenti/visori.md), «L'indirizzo solo al tocco») |
| i visori in inglese | niente dalla F8.53: le parole seguono la lingua del telefono, famiglie comprese; `FluidLabels.english()` alla radice, le righe all'avvio delle famiglie e `FluidViewerErrorStrings.current` (F8.49, F8.52) restano valide per parole proprie («Le parole dei visori» nella scheda dei visori) |

## Il risolutore

`FluidViewerType.of(mimeType, fileName, header = null)` decide il preset (`FluidViewerPreset`: `Image`, `Video`, `Audio`, `Pages`, `Text`, `Unknown`) senza aprire il file. Le regole, nell'ordine:

1. **L'eseguibile vince sempre.** `kind` è `FluidFileKind.from(mimeType, fileName)` senza ritocchi, quindi un eseguibile resta tale **da entrambe le fonti**: un `.apk` con MIME `image/png`, un `foto.png` con MIME `application/vnd.android.package-archive`, uno script `.sh` o `.ps1` (che pure è testo) vanno allo sconosciuto con l'avviso. Il visore non li legge e non li declassa; chi vuole leggerli lo chiede all'app.
2. **L'estensione**, l'ultima (`archivio.tar.gz` è `gz`), come in `FluidFileKind`. Un MIME in conflitto perde.
3. **Il MIME**, pulito: minuscolo e senza parametri (`Text/Plain; charset=UTF-8` vale `text/plain`). Un MIME **generico** (`application/octet-stream`, il jolly di tutti i tipi, `multipart/…`) o **malformato** (`png`, `image/`) vale come nessun MIME. Fra **video e audio decide il MIME**: un `.mp4` può essere solo audio.
4. **La firma dei primi byte** (`header`, se c'è e se nome e MIME tacciono): PDF, PNG, JPEG, GIF, WebP, BMP (con la misura dell'intestazione: «BM» da solo comincia troppi testi), HEIF e AVIF, MP4 e MOV, Matroska e WebM, WAV, AVI, MP3, FLAC, Ogg. Il testo non si riconosce dalla firma: lo decide la lettura vera.

**La firma di una compressione è un involucro** (F8.61, E-45 di Pampa Archive). Con le famiglie, di solito la firma dei primi byte batte il nome (sotto, «Il registro e i moduli di famiglia»). Gzip (`1f 8b 08`), bzip2 (`BZh`), xz e Zstandard però dicono solo **come è impacchettato** il file, non cosa c'è dentro: quando una famiglia riconosce il file **dal nome o dal MIME**, il tipo che ha solo la firma dell'involucro passa dopo di lei. Un `.svgz` (e il MIME `image/svg+xml-compressed`) è l'SVG di `engine-viewer-graphics`, anche nelle miniature; un `.gz`, un `.tar.gz` e un gzip senza un nome che una famiglia conosce restano archivi; i preset di serie non contano (un `.txt` compresso resta un archivio). Se la famiglia poi non apre il file, il giro passa all'archivio. Oggi l'unico formato di famiglia compresso così è `svgz`; la regola vale da sola per quelli che verranno (`.emz`, `.tgs`). Prove: `F8p61EnvelopeTest` (le regole con due famiglie finte), `F8p61SvgzTest` della galleria (il file del corpus, il tipo e la miniatura).

Le immagini **senza un decodificatore della piattaforma** (SVG, TIFF, PSD, RAW) vanno allo sconosciuto, anche se `kind` è `Image`: niente librerie pesanti, e «Apri con…» c'è sempre. Così i documenti Office, gli archivi, gli ebook, i font e il 3D, **finché l'app non aggiunge il modulo della loro famiglia**: un tipo di famiglia batte questa tabella dei «noti ma senza decodificatore» (sotto). `FluidViewerPreset` **non è un `enum`** (regola 3.11): un preset nuovo sarà una costante in più, e chi confronta scrive un `else`.

### L'elenco dei tipi di serie (F8.36, E-19 di Pampa Archive)

`FluidViewerType.builtinTypes` dice **cosa aprono da soli i preset di serie**, come `FluidViewerRegistry.families[*].types`
lo dice per le famiglie: un `FluidViewerBuiltinType` per preset (`id` «image», «video», «audio», «pdf», «text»), con le
estensioni e i MIME. Le liste sono **le stesse** che il risolutore usa (una fonte sola), e `F8p36ViewerTypesTest` lo prova
nei due versi: ogni voce si apre col suo preset secondo `of`, e niente di quello che `of` apre per estensione o per MIME
manca. Un MIME che finisce con `/*` («video/*», «audio/*», «text/*») vale per tutto il genere, come nei filtri del
manifest; `excludedMimeTypes` ne dice le eccezioni (`text/rtf`, `text/richtext`); `mimeSuffixes` («+json», «+xml») sono
regole che un filtro non sa scrivere e restano per onestà. Non ci sono i nomi senza estensione letti come testo (README,
Makefile) né la firma dei primi byte, e mai un eseguibile.

**Per la build**: `engine-viewer/viewer-types.json` ha la parte `builtin` e, in `families`, i tipi di ogni modulo di
famiglia di `engine-viewer-all`, nel formato di `FluidViewerType.typesJson(famiglie)` (ordine fisso: due elenchi uguali sono
lo stesso testo). Un'app che genera i filtri del manifest lo legge da `engine/engine-viewer/viewer-types.json`; se installa
solo alcune famiglie, scrive il suo con `typesJson(le sue)` in una prova. Il file non si scrive a mano: lo confronta
`F8p36ViewerTypesJsonTest` della galleria (tutte le famiglie), e con `FLUID_VIEWER_TYPES_WRITE=1` lo riscrive; la parte
`builtin` la controlla anche `F8p36ViewerTypesTest` di `engine-viewer`. Sta in un file suo e non in `families.json`,
che dice chi entra nella build (moduli, librerie, pesi) e che leggono tre controlli e la pagina «Pesi».

```xml
<intent-filter>
  <action android:name="android.intent.action.VIEW" />
  <category android:name="android.intent.category.DEFAULT" />
  <data android:scheme="content" />
  <data android:mimeType="video/*" />           <!-- una riga per MIME di viewer-types.json -->
  <data android:mimeType="application/pdf" />
</intent-filter>
```

## Il registro e i moduli di famiglia

`FluidViewerRegistry` (F6C.8) aggiunge i tipi dei moduli di famiglia al risolutore **senza toccarlo**: un modulo dichiara la sua `FluidViewerFamily` in `META-INF/services/dev.antigravity.fluidengine.viewer.FluidViewerFamily`, e il registro la trova con `ServiceLoader` la prima volta che risolve. Niente App Startup, niente codice nell'`Application`: chi aggiunge la dipendenza ha il tipo, chi non la aggiunge non ha niente. **Senza famiglie il visore fa esattamente quello che faceva in F6C.4**: stessi tentativi, stesse letture.

**Come si decide** (`FluidViewerType.of`, `FluidViewerFile.open`, `FluidViewerRegistry.open`):
1. **Un eseguibile resta sconosciuto**, sempre, prima di chiedere alle famiglie: non se ne legge un byte, nemmeno con un MIME da documento. Una famiglia non può nemmeno *dichiarare* un'estensione, un MIME o un `kind` da eseguibile: il tipo rifiuta di nascere.
2. **I candidati**: i tipi delle famiglie e il preset di serie, con la forza del riconoscimento. Una voce del pacchetto ZIP vale più dei primi byte (4 KiB), che valgono più dell'estensione, che vale più del MIME. Così un `.zip` che contiene `word/document.xml` è un Word, e un `.docx` rotto si scopre ZIP. Un preset di serie confermato dai primi byte vale quanto una firma.
3. **L'ordine**: per forza, poi per `priority`; a parità vince il preset di serie, poi l'ordine di `id`. Un tipo di famiglia batte la tabella «noti ma senza decodificatore». Un preset di serie che apre già il tipo resta davanti: l'HEIC di `graphics` ha priorità −10 e parte solo se `ImageDecoder` fallisce; per sostituire il preset di serie una famiglia dichiara una priorità positiva (i dati, 10: il CSV come tabella).
4. **Si prova in ordine**: un `open` che dà `null` o un'eccezione passa al candidato dopo, e la prima eccezione resta come motivo (un'eccezione qualunque vale «file rotto», un `OutOfMemoryError` «troppo grande»). **F8.31:** una `FluidViewerException` con la frase per la persona (`notice`) **ferma il giro** lì e lo sconosciuto mostra la frase: una famiglia sicura del tipo dice così che nessun altro deve aprire il file (il PDF che ha fatto cadere il motore isolato non passa al `PdfRenderer` dentro l'app).
5. **Il ripiego** è lo sconosciuto col motivo e «Apri con…».

**La sorgente**, `FluidViewerSource`: un `Uri` (`of(context, uri, name, …)`), un file dell'app (`of(file, …)`) o un flusso (`of(name, cacheDir, …) { … }`). `open()` dà un flusso nuovo dall'inizio; `seekable()` un descrittore, e una sorgente che non si può spostare (una pipe) si copia **una volta** in cache (al più 512 MB, `FluidViewerOptions.sourceMaxCopyBytes`). La copia sparisce alla chiusura, anche dopo un annullamento o un errore a metà; il documento aperto possiede la sua sorgente e la chiude con sé. **La data** (F8.33): `modifiedAtMillis()` dice quando il file è stato cambiato, se si sa (un file dal disco, un `content://` dalla colonna `last_modified` del provider; un flusso no): con `sizeBytes` serve a riconoscere lo stesso file a una ripresa (l'impronta degli archivi, [viewer-famiglie](viewer-famiglie.md)).

**I file dentro i file.** Un archivio, una mail o un EPUB aprono le loro voci con `FluidViewerRegistry.open(request.context, FluidViewerSource.of(…), request.options, …)`: un PDF dentro uno ZIP usa il preset PDF, un DOCX allegato usa Office se c'è.

**Le API.**

```kotlin
object FluidViewerRegistry {
  val families: List<FluidViewerFamily>                     // ServiceLoader + installate − tolte
  fun install(vararg family: FluidViewerFamily)             // stessa id: sostituisce quella trovata
  fun uninstall(vararg id: String)                          // il tipo torna allo sconosciuto
  suspend fun open(context, source: FluidViewerSource, options = FluidViewerOptions(),
    openWith = null, share = null, media = null): FluidViewerDocument
  suspend fun thumbnail(context, source, sizePx, options = FluidViewerOptions()): ImageBitmap?   // solo le famiglie
}
interface FluidViewerFamily {
  val id: String; val types: List<FluidViewerFamilyType>
  suspend fun open(request: FluidViewerRequest): FluidViewerOpened?       // null o eccezione: «non questo»
  suspend fun thumbnail(request: FluidViewerRequest, sizePx: Int): ImageBitmap? = null
}
class FluidViewerOpened(content: FluidViewerContent, details: List<FluidViewerDetail> = emptyList(), onClose: () -> Unit = {})
data class FluidViewerDetail(val label: String, val value: String, val section: String? = null)
class FluidViewerLiveDetails(initial: List<FluidViewerDetail> = emptyList()) : List<FluidViewerDetail> {   // F7.20
  val current: List<FluidViewerDetail>                      // le righe di adesso, intere e immutabili
  fun replace(items: List<FluidViewerDetail>); fun add(detail: FluidViewerDetail)
  fun update(transform: (List<FluidViewerDetail>) -> List<FluidViewerDetail>)   // da qualunque filo, in fila
}
```

**Righe che arrivano dopo l'apertura** (il conto di un CSV in sottofondo, le pagine contate da Office): la famiglia dà una `FluidViewerLiveDetails` come `details` e la cambia da qualunque filo con `replace`, `add` o `update`. Ogni cambio mette una lista intera e immutabile al posto della vecchia; la lettura (`current`, e anche `for`, `filter`, `any`) prende un valore solo, sempre intero, e in composizione si iscrive ai cambi. Per una copia da tenere: `current`.

Campi nuovi, in coda e con un valore di serie (regola 3.11): `FluidViewerType(…, family, label, familyType)`, `FluidViewerOptions(…, sourceMaxCopyBytes)`, `FluidViewerDocument.details`; `FluidViewerPreset.Grid` e `Custom` sono costanti in più.

**Il file nella richiesta** (R38, E-131 di Pampa Archive): `FluidViewerRequest.file` è il `FluidViewerFile` del documento che si apre, lo stesso che l'app ha aperto con `FluidViewerFile.open` (o quello che `FluidViewerRegistry.open` fa da una sorgente, col suo indirizzo), anche dopo la copia di `copyBeforeOpen`. Una famiglia lo rimette nelle richieste che fa all'app, così con due finestre in primo piano ogni richiesta va a quella giusta. Per una miniatura è `null`. Il costruttore della richiesta è `internal`: nessuna rottura.

**La lista ammessa**, `engine-viewer/families.json`: per ogni famiglia il modulo, il pacchetto, le librerie che può portare con la licenza e il peso, e (F6C.15) la voce `apk` con il peso misurato per architettura. La leggono `checkViewerFamilies` (una libreria fuori lista ferma la build), `tools/engine-install.ps1` e la pagina «Pesi» della galleria. **R8** tiene le famiglie senza regole a mano (lo prova `:engine-viewer-prova-app`). I dettagli dei moduli, i pesi e le licenze: [`viewer-famiglie.md`](viewer-famiglie.md).

## Le estensioni: `FluidViewerExtension` (F8.17)

Un'estensione non apre un tipo (quello lo fa una famiglia): **aggiunge qualcosa al contenuto** di un file già aperto. Il
testo nelle immagini (`engine-viewer-ocr`) aggiunge «Leggi testo» a foto e PDF. Come una famiglia si dichiara in
`META-INF/services/dev.antigravity.fluidengine.viewer.FluidViewerExtension` e si scopre da sola; `rememberFluidViewerFiles`
chiama `decorate(context, file, content)` una volta per apertura: per le pagine e il testo sulla sorgente in attesa (lo
stesso oggetto resta quando il file arriva), per un'immagine quando è decodificata. Un'estensione che lancia
un'eccezione è saltata: resta il contenuto di serie.

```kotlin
FluidViewerExtensions.extensions                 // quelle attive
FluidViewerExtensions.uninstall("ocr")           // la scena «Senza moduli», le prove
FluidViewerExtensions.restore("ocr")
FluidViewerExtensions.decorate(context, file, content)   // per chi apre i file da sé con FluidViewerFile.open
```

## Aprire i file: `rememberFluidViewerFiles` e `open`

```kotlin
val files = rememberFluidViewerFiles(
  list,                                  // List<FluidViewerFile>(uri, nome, mime, dimensione)
  openWith = { file -> apriCon(file) },  // «Apri con…» dello sconosciuto
  share = { file -> condividi(file) },
  media = { _, type -> fluidMedia3Content(session, video = type.preset == FluidViewerPreset.Video) },
)
FluidFileViewer(count = files.count, content = files::content, info = { i -> Info(files.document(i)) })
```

- **Una finestra attorno alla pagina corrente**: `content(i)` apre il file la prima volta e chiude quelli oltre `window` pagine (di serie 1: la pagina e le due vicine). Un PDF lontano non tiene il suo renderer.
- **Mentre si apre, la pagina ha già il suo preset**: il testo e le pagine aspettano i dati dentro il loro sorgente (lo stesso oggetto resta quando arrivano: il preset non riparte), l'immagine è vuota sul nero finché non è decodificata.
- **I ripieghi**, in `open`: un eseguibile va subito allo sconosciuto (mai letto); un file senza tipo dal nome o dal MIME si riconosce dai primi 64 byte; un file che il suo decodificatore rifiuta prova il tipo della sua firma e poi il testo (un `.png` che in realtà è un registro si legge); se niente lo apre, lo sconosciuto, con il motivo in `FluidViewerDocument.failure`. **Mai un vicolo cieco.**
- **Video e audio** hanno bisogno del player dell'app: senza `media` vanno allo sconosciuto con «Apri con…».
- I tetti stanno in `FluidViewerOptions` (testo 4 MiB, immagini 12 MP, copia di un PDF da un flusso 512 MB, animazioni sì o no).

### Le opzioni di un file e i file lenti (F8.89)

Richiesta E-61 di Pampa Archive. Prima le opzioni valevano per tutto il visore, e l'archivio metteva un tetto solo di 200 MB appena nel visore c'era un file del NAS. Adesso:

- **`optionsFor`** dà le opzioni **di un file**; null per un file vale `options`, quelle di tutto il visore. `files.optionsOf(file)` dice quali valgono. Di serie `optionsFor` non c'è e tutto è come prima.
- **`FluidViewerOptions.copyBeforeOpen`** (di serie falso): il file sta su una sorgente lenta e la sua famiglia lo legge da una copia privata (Office, per esempio). Il visore lo **scarica prima**, nella pagina del file: l'icona del tipo, il nome, «Scarico 84 MB per aprirlo», la barra dei trasferimenti, «12,4 MB di 84 MB · ancora 17 s» (le parole della notifica viva, `TransferNotificationPhrases`) e «Annulla». Poi la famiglia legge il file in locale: nessuna seconda copia.
  - Parte **solo sulla pagina ferma**: le pagine accanto non scaricano niente. La copia resta finché la pagina è nella finestra del visore (anche dopo un trim della memoria, l'app in secondo piano: tornando non si riscarica) e si cancella quando esce.
  - **Un documento Office** si ferma comunque a `FluidOfficeFamily.MaxDocumentBytes` (128.000.000 byte, F8.90): dare quello come tetto del file, se no tra i 128 MB e il tetto dell'app si scarica e poi non si apre.
  - **Il tetto** è `sourceMaxCopyBytes` del file: oltre, non si scarica niente se il peso si sa già (dall'app o dal provider, `OpenableColumns.SIZE`), e la pagina dice «Il file pesa 300 MB: si scarica per aprirlo solo fino a 200 MB.» con «Apri con…»; se il peso si scopre durante la copia, si ferma lì.
  - **«Annulla»** ferma la copia (chiude anche una lettura ferma sulla rete) e cancella il pezzo; la pagina dice «Scaricamento annullato» con «Scarica di nuovo». Anche durante l'apertura: il flusso che il provider dà dopo il tocco si chiude appena arriva (R7-C1; prima restava aperto).
  - **Quando la copia non riesce** (R7-C1) la pagina è lo sconosciuto con il motivo e «Apri con…», mai un errore che chiude l'app, e il pezzo si cancella: il telefono pieno (`FluidViewerFailure.NoSpace`, «Non c'è abbastanza spazio libero per scaricare il file.»), una copia che il telefono non riesce a creare, scrivere o chiudere (`Unreadable`, `FluidViewerCopyStrings.notSaved`), un flusso che finisce prima del peso promesso o dice l'errore solo alla chiusura (`Unreadable`, `incomplete`: «Lo scaricamento si è interrotto: è arrivata solo una parte del file.»). Se il peso promesso era quello dell'app e il provider dice che il file adesso è più corto (cambiato sul NAS, ma intero), la copia vale. Senza un peso noto la copia si apre come prima.
  - TalkBack legge la frase (si annuncia quando cambia) e la barra come avanzamento; con il testo grande le righe vanno a capo e la pagina scorre; con «Riduci movimento» la barra senza peso resta ferma e crescono solo i numeri.
  - Lo stato è di Compose, in `files.copy(i)` (`FluidViewerCopy`: `totalBytes`, `copiedBytes`, `remainingMillis`, `phase`, `start()`, `cancel()`), per un'app che lo vuole mostrare altrove. Le frasi: `FluidViewerCopyStrings` (italiano e inglese, F8.53).
  - Per un video, un audio o un PDF che si leggono a pezzi **non serve**: il player e il PDF leggono dal loro indirizzo. Un file dell'app (`file://`) non si copia mai.
- **`FluidViewerOptions.readOnly`** (di serie falso): il menu del file non ha «Rinomina», «Sposta» ed «Elimina», anche se l'app li dà. Condividi, Apri con…, Copia e Duplica restano.

L'esempio di Pampa Archive (la tabella VIS-05 dice quali famiglie leggono da una copia):

```kotlin
val opened = rememberFluidViewerFiles(list, optionsFor = { file ->
  when {
    !archivio.èDelNas(file.uri) -> null                                   // il telefono: le opzioni di tutto il visore
    archivio.èOffice(file) -> FluidViewerOptions(sourceMaxCopyBytes = FluidOfficeFamily.MaxDocumentBytes, copyBeforeOpen = true)
    archivio.leggeDaUnaCopia(file) -> FluidViewerOptions(sourceMaxCopyBytes = 200_000_000, copyBeforeOpen = true)
    else -> FluidViewerOptions(readOnly = archivio.soloLettura(file.uri))  // PDF, video: a pezzi dal provider
  }
})
```

Con `engine-files` le stesse opzioni le dà la sorgente: `FluidFileSource.viewerOptions(item)` ([`files.md`](files.md)).

### I file accanto (F8.102)

Richiesta E-77 di Pampa Archive, il seguito di E-68. Un file può nominarne altri nella sua cartella: un OBJ il suo materiale (`mtllib cubo.mtl`) e le texture dell'MTL, un glTF i suoi `.bin` e le sue immagini. Da un `content://` il visore non sa dove stanno (l'id del documento è dell'app): senza aiuto un OBJ si apre grigio (F8.96) e un glTF con file esterni non si apre.

- **L'aggancio dell'app**: `FluidViewerOptions.relative: (suspend (file: FluidViewerFile, path: String) -> InputStream?)?`, di serie `null` (tutto come prima). Sta nelle opzioni perché le opzioni sono già **per file** (`optionsFor`, F8.89) e arrivano a ogni strada: l'apertura, la copia privata di un file lento (il percorso si chiede lo stesso all'app, con il file di origine) e le miniature. L'app riceve il `FluidViewerFile` aperto e il percorso; dà un flusso nuovo, che chiude chi legge, o `null` per «non c'è». Un suo errore (un `IOException`, un permesso) vale `null`: il visore non cade.
- **Per tutte le famiglie**: ogni `FluidViewerSource` ha `openRelative(path)` (di serie `null`), e le sorgenti di serie (`FluidViewerSource.of(…, relative = …)`) lo girano all'aggancio. Una famiglia legge i vicini con `request.source.openRelative(path)`; oggi lo fa il 3D (`mtllib`, texture, `.bin` e immagini del glTF), anche per la miniatura. `FluidSceneSource` del 3D resta, ed è ora un caso di questo metodo.
- **La regola dei percorsi** (`FluidViewerRelativePath.clean`): il percorso viene dal file, cioè da chi l'ha scritto, quindi l'engine lo **ripulisce prima** e all'app arriva solo un percorso dentro la cartella del file. Le barre inverse diventano `/`, i pezzi vuoti e `.` si tolgono (`./tex//legno.png` → `tex/legno.png`); **non arrivano** un pezzo `..` (anche `tex/../a.png`: non serve, e così non c'è niente da risolvere), un percorso assoluto, uno con `:` (`content:`, `file:`, `C:`), un carattere di controllo, uno vuoto o più lungo di 1024 caratteri. Scelto di non passarli invece di passarli e avvisare: l'app non deve ripetere un controllo che è facile sbagliare, e nessun formato che il visore apre ne ha bisogno. L'app cerca il vicino nella cartella del file con il percorso così com'è, senza leggerlo come un indirizzo.
- **I tetti** sono quelli della famiglia: il 3D legge i vicini dentro i 96 MiB del modello. Per un OBJ l'MTL e le texture sono facoltativi: uno che manca, non si legge, supera il tetto o esce dalla cartella lascia il grigio di serie o il colore del materiale, e il modello si apre. Per un glTF i `.bin` servono: senza, la pagina lo dice come prima.

```kotlin
// Pampa Archive: i file accanto (il cubo.mtl di un cubo.obj, le texture) dalla stessa cartella del file aperto.
val opened = rememberFluidViewerFiles(list, options = FluidViewerOptions(relative = { file, path ->
  // `path` è già ripulito: relativo alla cartella del file, con «/», mai «..», assoluto o con uno schema.
  // null se non c'è: il modello fa senza. Il flusso lo chiude chi legge.
  archivio.vicino(file.uri, path)?.let { vicino -> context.contentResolver.openInputStream(vicino) }
}))
```

## PDF: `FluidPdfPageSource`

Il `PdfRenderer` della piattaforma; `androidx.pdf` è in alfa e non si usa. Disegna le pagine e basta, dentro il processo
dell'app: niente testo, collegamenti, indice, password, moduli né annotazioni. **Con `engine-viewer-pdf` (F8.31)** i PDF
passano a PDFium in un processo isolato, con tutto questo ([`viewer-pdf.md`](viewer-pdf.md)); questa sorgente resta il
ripiego dove il motore isolato non c'è.

- **Una pagina alla volta, su un thread solo.** `PdfRenderer` non è thread-safe e tiene aperta una pagina per volta (aprirne una seconda è un `IllegalStateException`). Ogni accesso passa da un esecutore a un thread (`FluidPdf`), in ordine; le chiamate del preset arrivano dal thread principale e aspettano il loro turno senza bloccarlo.
- **Le cache**: 4 pagine intere al più, e al più 64 MB; 32 **anteprime** a lato lungo 256 px (`preview(i)`, e ogni `render` con un lato lungo entro 256 px), per lo scorrimento e il foglio delle miniature. Una pagina uscita dalla cache non si ricicla (il preset potrebbe ancora disegnarla).
- `size(i)` è **in punti PDF** (1/72 di pollice), per il rapporto d'aspetto e per scegliere i pixel; `render(i, target)` dà una bitmap su **fondo bianco** (la carta: una pagina è trasparente dove non ha inchiostro), ridotta se supera 12 MP.
- **Il descrittore deve essere ricercabile.** Da un `Uri` che dà una pipe o un flusso, `open(context, uri)` copia il file nella cache dell'app (al più 512 MB, interrompibile) e cancella la copia alla chiusura.
- **Annullare** una chiamata in coda la toglie prima che apra la pagina; una resa già cominciata finisce (una pagina non si interrompe a metà), si chiude e va in cache. **`close()`** chiude il documento sul suo thread dopo la resa in corso, poi il descrittore e la copia; le chiamate dopo la chiusura sono annullate.
- **Gli errori** sono `FluidViewerException`: `Corrupt` (non è un PDF, o è rotto), `Protected` (password: il renderer della piattaforma non le chiede; `engine-viewer-pdf` sì), `Unreadable`, `TooLarge`. (`NoSpace`, R7-C1, lo dà solo la copia di `copyBeforeOpen`.)
- **F8.31, la coda prestata.** Il nucleo di questa sorgente (un thread solo, le cache, le quote del visore, la pagina per lo schermo) lo usa anche il PDF di `engine-viewer-pdf`, con `FluidPageRenderer` (riservato ai moduli dell'engine).
- **F8.18, la pagina per lo schermo.** Quando la chiede il preset delle pagine (`FluidPageDisplay` nel contesto della chiamata), la pagina resa passa nella memoria grafica (`Bitmap.Config.HARDWARE`) sul thread del PDF: il primo disegno non carica la texture dentro il fotogramma del RenderThread, e a 120 Hz non c'è lo scatto all'arrivo di ogni pagina. Ha la sua voce in cache; la stampa, la condivisione e chi chiama `render` senza quel contesto ricevono la bitmap normale, che si legge e si disegna in un `Canvas` software. La prenotazione della resa conta già le due copie (8 byte per pixel), e la copia software si ricicla subito. **F8.18b: solo sui dispositivi più deboli**, secondo la fascia che il vetro calcola già (`FluidGlassResources.viewerHardwarePages`, letta a ogni pagina): accese se la riga di memoria non è Piena, se il vetro è sceso a Protetto o (F7.26) se la GPU non è di punta (il Galaxy S22, le serie A, un SoC sconosciuto che non ha ancora retto il Pieno), spente sui dispositivi alti come il Tab S9 e il Galaxy S25 (la regola e il suo limite sono in [`../componenti/visori.md`](../componenti/visori.md), «Il bilancio dei documenti grandi»). `FluidPdfPageSource.hardwareDisplay` (null di serie) le forza accese o spente, solo per le prove di confronto sul dispositivo. **F7.22, la misura:** spente, sul Tab S9 ogni pagina nitida (975 × 1380) si carica dentro un fotogramma del RenderThread in 2,6–7,0 ms (i tre buffer nascondono il picco); accese, il lavoro va sul thread del PDF (2,1 ms di media). Se accenderle anche sui dispositivi alti lo decide Alessio.
- **F8.18, le misure** tenute sono 256 (prima 64): un documento di migliaia di pagine si percorre avanti e indietro con la maniglia senza riaprire le pagine per misurarle.

## Testo: `FluidTextDecoder` e `FluidTextDocument`

- **Il charset**, come un browser: il **BOM** (UTF-8, UTF-16 e UTF-32 nei due versi) vince su tutto; poi il `charset=` **dichiarato** nel MIME, se Java lo conosce; poi la **stima** sui primi 64 KB: UTF-16 o UTF-32 senza BOM dagli zeri alternati, UTF-8 se i byte lo sono senza errori (anche il solo ASCII), altrimenti **windows-1252**, il charset dei file di Windows scritti in italiano. `FluidTextCharset.certain` dice se il charset l'ha detto qualcuno o è stimato. (Universal Converter leggeva solo UTF-8 e mandava ogni UTF-16 nel dump esadecimale.)
- **Il binario**: un NUL dove il charset non lo prevede, o più di un carattere di controllo su dieci (tab, a capo, salto pagina ed escape ANSI sono testo), e `read` dà `null`: il file va allo sconosciuto.
- **Il tetto**, 4 MiB di serie (`FluidTextDocument.DefaultLimitBytes`), è **esatto**: un file di esattamente il tetto non è troncato; uno più lungo sì (`truncated`), e il taglio cade su un carattere intero, mai a metà di una sequenza UTF-8 o di una coppia surrogata.
- **L'input malformato** non ferma la lettura: un byte che il charset non sa leggere diventa U+FFFD e `malformed` lo dice (un U+FFFD scritto nel file non conta).
- **Le righe**: `\n`, `\r\n` o `\r`; un a capo in fondo non apre una riga vuota; un file vuoto ha zero righe. Una riga oltre 10 000 caratteri si spezza (`splitLines` conta i pezzi), così un JSON minimizzato su una riga sola non ferma il visore; dopo un pezzo i numeri di riga sono quelli dei pezzi.
- `FluidTextDocument` è un `FluidTextSource`: `readLines(start, count)` dà un pezzo, e un pezzo corto segna la fine.

### I colori di sintassi: `FluidSyntax`

Lessici scritti qui, una riga alla volta, senza librerie: Kotlin, Java, Groovy (anche `.gradle`), JavaScript, TypeScript, C, C++, C#, Swift, Go, Rust, Dart, Python, JSON, XML, HTML, Markdown, YAML e INI (anche `.properties`, TOML, `.env`). Riconoscono parole riservate, stringhe, numeri, commenti, tag, attributi, annotazioni e i segni del Markdown, e danno a ogni pezzo un `FluidSyntaxRole`. **Non sono parser**: ciò che non riconoscono resta del colore del testo, mai un errore (un test li prova su righe a caso in ogni lingua).

- **La lingua** viene dal nome (`FluidSyntax.languageFor`), poi dal MIME (anche `+json`, `+xml`), poi dal contenuto (`guessLanguage`: un oggetto JSON, un documento XML o HTML, uno shebang Python). Una lingua sconosciuta dà `null`: il **ripiego** è il testo semplice.
- **Gli stati fra le righe**: un commento a blocco, una stringa su più righe (Kotlin, Swift, Python, i template di JavaScript), un blocco di codice nel Markdown continuano alla riga dopo. `FluidSyntaxHighlighter.line(testo, stato)` dà i pezzi e lo stato con cui comincia la riga successiva; `FluidTextDocument.syntaxSpans(start, count)` tiene gli stati già calcolati, così un pezzo a metà file costa solo le righe nuove.
- **I colori li sceglie il preset, non il modulo.** `FluidTextDocument.readStyledLines(start, count)` dà le righe con un'annotazione per pezzo: tag `fluid.syntax` (`FluidSyntaxAnnotation`), valore il ruolo in minuscolo (`keyword`, `type`, `string`, `number`, `comment`, `tag`, `attribute`, `heading`, `emphasis`, `link`, `code`). È la forma di `FluidStyledTextSource` del preset testo di engine-ui (F6C.2), che colora i ruoli col tema mentre disegna: il passaggio chiaro/scuro non lascia colori vecchi nelle righe già lette. Per righe proprie: `fluidSyntaxAnnotated(riga, pezzi)`.

## GIF e WebP animate: `FluidDecodedImage`

Scelta di Alessio del 21 novembre 2026: le decodifica questo modulo, **da un file o da un `Uri`**, e `engine-ui` resta senza decoder.

- `FluidDecodedImage.decode(context, uri)` (o `decode(file)`) usa `ImageDecoder`: una GIF o una WebP animata (e una HEIF animata dove la piattaforma la anima) diventa un `AnimatedImageDrawable`, una ferma una bitmap. Tetto di 12 MP: le foto da 50 o 200 MP si riducono (per quelle i tasselli sono dell'app). Un file troncato mostra ciò che c'è.
- `image.content(nome)` è un `FluidViewerContent.Image` qualunque, col rapporto d'aspetto: il preset immagine non ha un tipo nuovo da conoscere, e il telaio dà zoom, sfoglio e chiusura come a una foto.
- Un'animata va a `fluidAnimatedImage` del preset immagine: **parte solo sulla pagina ferma** (`currentFluidViewerPageActive()`) e si ferma quando la si lascia, come Gallery-2; col **movimento ridotto** (`LocalFluidMotionPolicy`) resta ferma e TalkBack ha l'azione «Riproduci animazione». Disegnata fuori dal visore con `FluidDecodedImage.Body`, parte quando entra in composizione.
- **Sotto Android 9** (API 28) non c'è `AnimatedImageDrawable`: `BitmapFactory` dà il primo fotogramma.
- **F8.18, i tasselli.** Una foto ferma ridotta (oltre il tetto di 12 MP) e letta da un indirizzo o da un file sa riaprire l'originale: dentro il visore, ingrandita oltre la sua risoluzione e ferma, riceve il tassello della parte in vista alla risoluzione dello schermo (`BitmapRegionDecoder`, la memoria dal registro del visore), sopra la foto ridotta. Non c'è niente da chiamare: lo fa `FluidDecodedImage.content`. Una foto girata dall'EXIF resta senza tasselli.
- **F8.38, da una sorgente del registro senza riaprire per percorso.** `FluidDecodedImage.decode(context, source, maxPixels, animate)` decodifica da una `FluidViewerSource` **senza mai riaprire il suo descrittore da `/proc/self/fd/N`**: un `Uri` va per `decode(context, uri)` (`ImageDecoder` sul `ContentResolver`), un file dell'app per `decode(file)`, un'altra sorgente (scritta a mano) da Android 10 con `ImageDecoder` su un `AssetFileDescriptor` nuovo di `source.seekable()` e su Android 9 con `BitmapFactory` sul flusso di `source.open()`. I **tasselli** riaprono l'originale **dalla sorgente** a ogni zoom (la sorgente resta aperta finché il documento si mostra). È la strada di `engine-viewer-graphics` (HEIF, AVIF, DNG). `decode(file)` vuole un file vero: un `File("/proc/self/fd/N")` è il difetto di prima, perché i tasselli lo riaprivano dopo la chiusura del descrittore (niente tasselli, o quelli di un altro file che aveva preso lo stesso numero).
- **F8.38, l'icona di un APK.** `PackageManager` legge un APK solo da un percorso: un file dell'app dal suo; un'altra sorgente dal percorso del suo descrittore **aperto per tutta la lettura**, e se Android non lo riapre (un descrittore proxy) da una copia privata in `cacheDir/fluid-viewer`, entro `FluidViewerOptions.sourceMaxCopyBytes` e al più 200 MB, cancellata appena letta l'icona. Con `sourceMaxCopyBytes = 0` (la cartella sicura) niente copia e niente icona.
- `FluidImageHeader.read(bytes)` legge dai primi byte di una GIF o di una WebP misura, animazione, fotogrammi e giri senza decodificare i pixel: per un rapporto d'aspetto prima della decodifica, o per decidere di non animare una GIF enorme.

## Media3: `FluidMedia3Session`

**L'app passa il suo `Player`** e resta sua: lo crea, lo prepara, sceglie il file e lo rilascia. La sessione lo legge e gli passa play, pausa e salto.

- **Media3 è `compileOnly`.** Il modulo compila contro la **1.5.1** (la più vecchia dei consumer di riferimento: Fluidify e Gallery v1) e i suoi test JVM girano sulla **1.11.1** (Gallery-2 e Pampa notes): il codice compilato contro la prima gira sulla seconda. A runtime c'è **solo la versione dell'app**, mai una seconda; il compito `checkEngineUiHasNoDecoders` fallisce se Media3 entra nel runtime del modulo. Usa solo l'interfaccia `Player` di `media3-common`, uguale nelle due. Per la corsa al pavimento: `-Pviewer.media3Test=1.5.1`. Un'app **senza** Media3 può includere il modulo: le regole per R8 del modulo (`-dontwarn androidx.media3.**`) evitano l'errore sulle classi mancanti, e gli adattatori non si chiamano.
- `playing` segue **l'intenzione**, come il tasto di Media3: vero se il player deve suonare, anche mentre carica (`buffering`). `positionMillis` si aggiorna **a ogni fotogramma** mentre suona (lo scrubber scorre senza scatti), a riposo non costa niente. `durationMillis` è `null` finché la durata non è nota, e allora `canSeek` è falso; `seekTo` si limita alla durata. `play()` prepara un player fermo e riparte da capo se il file era finito (`ended`). I comandi che il player non offre non si chiamano.
- **`error` è una frase per una persona** (F8.96, richiesta E-65 di Pampa Archive), nella lingua del telefono: `FluidMediaErrorStrings.describe(errorCode, message)` (engine-ui, accanto a `FluidMediaSession`) la sceglie dal codice di `PlaybackException` (file non trovato, permesso, rete, file che non si legge o rovinato, formato non supportato, decodificatore del dispositivo, uscita audio, protezione; per il resto «Il file non si riproduce»). **Il contenitore che non si legge** (codice 3003, F8.111, richiesta E-83 di Pampa Archive): su un file che dice di essere di un tipo che Media3 legge (il MIME del `MediaItem`, se no l'estensione dell'indirizzo: `.mp4`, `.mkv`, `.mp3`…) la frase è «Il file potrebbe essere rovinato, o usa una variante del formato che qui non si legge» (`damagedOrUnsupported`): il tipo dichiarato può essere sbagliato, per questo non dice soltanto «rovinato»; su un tipo sconosciuto o senza tipo resta «Questo formato non si riproduce qui». Il tipo e il nome non vanno nel registro. Con un indirizzo `content://` senza estensione conviene dare il MIME al `MediaItem` (`MediaItem.Builder().setUri(uri).setMimeType(mime)`). Nel registro (tag `FluidMedia3`, una riga per errore) vanno il nome del codice, il numero e i nomi delle classi della catena di cause col punto dove è nata l'ultima (`FluidLogFailure.describe`, engine-foundation): mai il messaggio di Media3 né l'eccezione col suo messaggio e quelli delle cause, che per un file spostato è il percorso (R7-C2). Lo stesso per l'estensione dei visori che cade (`FluidViewerExtensions.decorate`: riceve il file aperto) e per una lettura del PDF che cade. Un codice dell'app (da `CUSTOM_ERROR_CODE_BASE` in su) tiene il suo messaggio. Le stesse frasi le usa `FluidPlaybackController` di engine-playback (E-73): un'app le cambia una volta per tutti e due, con `FluidMediaErrorStrings.current = …` (`notFound`, `noPermission`, `network`, `unreadable`, `damaged`, `unsupported`, `deviceCannot`, `audioOutput`, `protectedFile`, `failed`, `damagedOrUnsupported`; `english()`, `of(language)`).
- **La durata prima di Play da un file** (F8.96, E-67): un audio che `FluidViewerFile.open` o `rememberFluidViewerFiles` apre col player dell'app riceve `FluidViewerContent.Media.fileDuration`, che legge la durata dai metadati del file (`MediaMetadataRetriever`, fuori dal filo principale) solo quando la scheda la chiede. Serve alle sessioni che non sanno la durata prima di partire (una coda di sistema come quella di Pampa Archive); quella della sessione vince appena c'è.
- `FluidMedia3Video(session)` è la superficie, centrata col rapporto d'aspetto del video (anche con i pixel non quadrati). Di serie un `TextureView`, che il vetro dei comandi sopra il video **cattura**; `surfaceView = true` usa un `SurfaceView` (HDR, meno batteria, come Gallery-2) che sta in una finestra sua: il vetro sopra non lo vede.
- Tutto si chiama sul thread del player (di solito il principale, quello di Compose).

## Nella galleria «Visori» (F6C.5, rifatta in F6C.15)

La galleria di Fluid Glass usa il modulo come un'app vera, e si può leggere come esempio (`sample/.../ViewerGallery.kt`, `sample/.../viewer/`):

- i file stanno nella cartella dell'app (copiati una volta dalle risorse e dagli asset) e si aprono da un `file://` con `rememberFluidViewerFiles`; la galleria include `engine-viewer-all` (senza l'AR), quindi passano dal registro;
- **un `ExoPlayer` per file da suonare**, creato e rilasciato dalla galleria; `media` dà `fluidMedia3Content` solo al file di quel player. La superficie del video segue `currentFluidViewerPageActive()`: il video si ferma quando lo si sfoglia via, e al ritorno riparte solo se suonava e se l'interruttore «Riprendi al ritorno» è acceso (la scelta è dell'app, [`../componenti/visori.md`](../componenti/visori.md));
- «Apri con…» e «Condividi» passano al sistema l'`Uri` `android.resource://` della risorsa da cui viene il file, o un `content://` del suo provider in sola lettura per i file degli asset (un `file://` non si può dare a un'altra app senza un `FileProvider`);
- il pannello info legge `FluidViewerDocument`: il tipo deciso, il charset e le righe del testo, le pagine del PDF, il motivo di un ripiego; per un file di famiglia la funzione della famiglia;
- **«Senza moduli»** toglie le famiglie dal registro (`uninstall`) finché la scena è aperta: gli stessi file come li vede un'app con il solo `engine-viewer`.

**La prova con Universal Converter** apre dal telaio i tipi delle prove di quell'app, che il suo `PreviewLoader` legge come immagine, come testo o come dump esadecimale. Così si legge che cosa cambierebbe migrandola a `engine-viewer-all` (la migrazione è di Alessio):

| file | oggi in Universal Converter | con `engine-viewer-all` |
|---|---|---|
| `colors_50x50.png`, `foto.jpg` | immagine | immagine (`ImageDecoder`) |
| `animazione.gif` | il primo fotogramma, fermo | immagine animata, sulla pagina ferma |
| `tracce.svg` | il sorgente XML come testo | immagine speciale (`engine-viewer-graphics`, AndroidSVG), netta allo zoom |
| `markdown.md` | testo, senza colori né «Trova» | Markdown reso, con «Reso \| Sorgente» (`engine-viewer-data`) |
| `pagina.html`, `catalogo.xml`, `config.json` | il sorgente come testo | HTML chiuso e senza rete, XML e JSON ad albero (`engine-viewer-data`) |
| un testo UTF-16 col BOM | dump (vede i byte zero) | testo (il BOM decide il charset) |
| `relazione.docx` | dump esadecimale | documento a pagine (`engine-viewer-office`) |
| un `.pdf` | dump esadecimale | documento a pagine (`FluidPdfPageSource`) |
| un `.mp3`, un `.wav`, un `.mp4` | dump esadecimale | audio e video col `Player` dell'app |
| `progetto.zip` | dump esadecimale | l'elenco con le cartelle, e ogni voce col suo preset (`engine-viewer-archive`) |
| `piramide.obj` | il sorgente come testo | modello 3D con Filament (`engine-viewer-3d`) |
| un binario `.wld` | dump esadecimale | sconosciuto con «Apri con…»; il dump c'è ancora, a richiesta (`firstBytes` di `FluidUnknownPreset`) |
| un file vuoto | «Il file è vuoto.» | il preset testo dice «Il file è vuoto» |
| un file sparito | «Non riesco a leggere il file.» | sconosciuto: `failure` è `Unreadable`, la scheda lo dice |

## Riprendi dallo stesso punto: `FluidViewerResumeStore` (F8.18)

Il negozio di serie delle posizioni dei visori ([`../componenti/visori.md`](../componenti/visori.md), «Riprendi dallo stesso punto»): uno per processo, `FluidViewerResumeStore.get(context)`. Tiene la posizione dei documenti e dei testi; audio e video ripartono dall'inizio (F8.18b).

- **Leggero.** Le posizioni stanno in memoria; il disco (un file di testo di poche decine di KB in `noBackupFilesDir`, fuori dal backup) si scrive una volta sola 1,5 s dopo l'ultima modifica e subito quando l'app va in background. Se il disco non prende la scrittura (pieno un attimo), le posizioni restano da scrivere: si riprova da sé con un'attesa che raddoppia fino a un minuto, e subito al `flush` o all'uscita in background (R2). Al più 300 posizioni; esce la meno usata. Una posizione all'inizio del file non si tiene.
- **Cancellato quando il file non c'è più.** Una volta al giorno, alla prima apertura, `prune` chiede a ogni indirizzo se esiste (`resumeTargetExists`: `file://` sul disco; `content://` al provider, e un provider sparito, un permesso perso o un documento cancellato valgono «non c'è»; uno schema che non si può chiedere resta). Un file che il visore non riesce più a leggere (`Unreadable`) perde la posizione subito; un'app che cancella un file chiama `forget` o `forgetUri`.
- **La revisione.** La chiave di serie è l'indirizzo (`keyOf`); la revisione è peso e data (`revisionOf`), se si sanno. Una posizione di un'altra revisione non si applica: il preset la offre. Un'app con un id stabile dei suoi file (un allegato, un documento del cloud) passa `key` e `revision` a `rememberFluidViewerResume`. Lo stesso nome con un indirizzo diverso è un altro file.
- **Un altro dispositivo.** `observe` avvisa a ogni salvataggio, `export` dà la riga di una posizione e `import` la prende (vince la più recente). Il trasporto è dell'app (l'Account Pampa, `engine-sync`).

```kotlin
val store = FluidViewerResumeStore.get(context)
store.observe { entry -> sync.put("posizioni/${entry.key}", entry.encode()) }   // il trasporto è dell'app
sync.onRemote { riga -> store.import(riga) }
```

## Cosa è dell'app, cosa del modulo

| dell'app | del modulo |
|---|---|
| il file, il permesso di leggerlo, l'`Uri` | aprirlo, riconoscerne il tipo, leggerlo con un tetto |
| il `Player`, la sua versione di Media3, la sorgente, l'autoplay, il rilascio | leggerlo come `FluidMediaSession`, la superficie |
| «Apri con…», «Condividi», l'esame dei primi byte | metterli nello sconosciuto |
| tasselli, motion photo, strumenti di modifica | — (si passano come contenuto `Image` o come strumento del telaio) |
| chiudere ciò che apre fuori da `rememberFluidViewerFiles` | chiudere ciò che apre `rememberFluidViewerFiles` |

## Il controllo di build (F6C-d)

`engine-ui` **non dipende da questo modulo e non arriva a nessuna libreria di decodifica**. Lo controllano due prove che girano a ogni `:engine-viewer:testDebugUnitTest`:

- il compito Gradle `checkEngineUiHasNoDecoders` (in `engine-viewer/build.gradle`) legge il grafo risolto del modulo, **nel suo contesto**, e segue tutto ciò che si raggiunge da `:engine-ui`: si ferma su un gruppo di decodifica (Media3, ExoPlayer, `androidx.pdf`, Coil, Glide, Fresco, PdfBox, i rilevatori di charset, ICU…) o su `engine-viewer` stesso, e se Media3 entra nel runtime di `engine-viewer`;
- il test `EngineUiDecoderFreeTest` legge `engine-ui/build.gradle` (anche le dipendenze `compileOnly`, che il grafo non vede) e i sorgenti di `engine-ui` (nessuna API di decodifica della piattaforma: `PdfRenderer`, `ImageDecoder`, `AnimatedImageDrawable`, `BitmapFactory`, `MediaPlayer`, `MediaCodec`…).

## Trappole

- **Chiudere i PDF.** `FluidPdfPageSource` e `FluidViewerDocument` tengono un descrittore e un thread: aperti a mano vanno chiusi (`use`, `DisposableEffect`). `rememberFluidViewerFiles` lo fa da sé.
- **Un `Uri` senza permesso persistente** smette di aprirsi dopo la ricreazione dell'attività: è un errore `Unreadable`, e il file va allo sconosciuto. Il permesso è dell'app (`takePersistableUriPermission`).
- **Il testo troncato** si dice: `truncated` vero va mostrato in fondo («letti 4 MB di 120»), altrimenti chi legge un registro crede di averlo tutto.
- **Una GIF enorme** si anima a 12 MP per fotogramma: se serve meno, `FluidViewerOptions(imageMaxPixels = …)` o `animateImages = false`.
- **Il `SurfaceView`** non sta sotto il vetro: con `surfaceView = true` i comandi di vetro mostrano il nero.
- **Una lista di Compose cambiata da un altro filo** (F7.20). Una `SnapshotStateList` scritta in sottofondo non si legge sicura da nessuna parte, neanche copiata in un'istantanea (`Snapshot.takeSnapshot`): Compose 1.10 rilegge l'id di un record mentre cerca il valore, e un record riciclato in quel momento fa leggere quello che l'altro filo sta riempiendo. Ne escono `ConcurrentModificationException`, liste vuote a metà e indici fuori misura. Le righe del pannello che cambiano dopo l'apertura stanno in una `FluidViewerLiveDetails`.

## Cosa è verificato dai test

Test JVM del modulo (`engine-viewer/src/test/`), senza Robolectric: un'app ospite li esegue senza scaricare niente.

- `FluidViewerTypeTest`: MIME nullo, generico, malformato, con parametri, in conflitto con l'estensione; video contro audio; l'eseguibile da entrambe le fonti e dalla firma; le immagini senza decodificatore; i nomi senza estensione; la firma dei byte.
- `FluidTextDecoderTest`: ogni BOM, UTF-16 e UTF-32 senza BOM, UTF-8, windows-1252, il charset dichiarato e quello sconosciuto, l'input malformato, il binario, il tetto esatto e il taglio su un carattere intero (anche UTF-16 con le coppie surrogate), un flusso senza fine, le righe, i pezzi, i colori a metà file.
- `FluidSyntaxTest`: ogni lingua sui suoi costrutti, gli stati fra le righe, il ripiego, e righe a caso in ogni lingua senza eccezioni né pezzi fuori posto.
- `FluidPageRenderQueueTest`: un thread solo e una pagina aperta per volta con chiamate concorrenti, le due cache e il tetto in byte, la riduzione oltre 12 MP, l'annullamento in coda e a metà resa, la chiusura dopo la resa in corso, le risorse rilasciate una volta sola anche dopo un'apertura fallita o annullata.
- `FluidMedia3SessionTest`: un `Player` finto di `media3-common` (ogni metodo non previsto fa fallire): preparare e suonare, l'intenzione durante il caricamento, la pausa, il salto limitato, il file finito, la sospensione, i comandi mancanti, l'errore (dalla F8.96 la frase per una persona in italiano e in inglese, per ogni famiglia di codici), il rapporto d'aspetto, la versione di Media3 su cui gira.
- `FluidImageHeaderTest`: GIF e WebP costruite byte per byte, animate e ferme, troncate, con e senza giri.
- `EngineUiDecoderFreeTest`: F6C-d, sopra.
- `FluidViewerResumeStoreTest` (F8.18, Robolectric): la riga della posizione, la stessa revisione che si applica e l'altra che si offre, l'inizio che non si tiene, la scrittura più tardi e la lettura da un processo nuovo, il tetto, la riga di un altro dispositivo (vince la più recente), l'avviso a ogni salvataggio, la pulizia dei file spariti e la domanda all'indirizzo per ogni schema.
- `FluidPageDisplayTest` (F8.18): la pagina per lo schermo convertita sul thread del documento, con la sua voce in cache, e mai data alla stampa; le 256 misure tenute.
- `FluidImageDetailTest` (F8.18): quando serve il tassello di una foto enorme (solo oltre la risoluzione della foto ridotta), quale parte dell'originale (quella in vista, con lo zoom e lo spostamento del telaio), a che campionamento e dove si disegna.

Il registro (F6C.8): `FluidViewerRegistryTest` (il modulo di prova trovato con `META-INF/services`, firma > estensione > MIME > priorità, lo ZIP che è un Word, l'HEIC a −10, il ripiego al candidato dopo, l'eseguibile che non arriva mai a una famiglia, i campi in coda), `FluidViewerSourceTest` (la copia una volta, annullata, oltre il tetto, l'indice ZIP), `FluidViewerFormsTest`, `FluidViewerFamiliesBuildTest` (i sette grafi finti di `checkViewerFamilies`); `checkViewerFamilyApks` sugli APK R8 dell'app di prova.

F8.89 (E-60, E-61), Robolectric: `F8p89ThumbnailSourceTest` (una sorgente finta che dà le miniature e una che non le ha, una che lancia o dà byte rotti; la cache dell'app agganciata, il riavvio simulato con la memoria vuota e il file sparito, la revisione nella chiave, la cache prima della sorgente, il provider con `openTypedAssetFile` e la misura, la chiave stabile) e `F8p89SlowFileTest` (le opzioni per file, la copia lenta con il peso prima, l'avanzamento e la stima, il trim che non riscarica, «Annulla» che cancella il pezzo e «Scarica di nuovo», il tetto, `open` con la copia, le frasi in italiano e in inglese, la pagina con la barra per TalkBack, «solo lettura» nel menu del file).
R7-C1 (review R7, W1 1, 2 e 4): `R7c1ViewerCopyTest` (rossa sulla base `base-r28i`, 6 su 8: la cartella delle copie che non si crea fa lanciare `open` e cadere il lavoro del visore; «Annulla» durante l'apertura lascia aperto il flusso che arriva dopo; una copia di 16 byte su 100 promessi, o con l'errore detto solo alla chiusura, si apre) e `R7c1ViewerCopyWriteTest` (la scrittura e la chiusura che falliscono a metà, il telefono pieno col suo motivo e la sua frase anche dentro le cause, il visore che non cade, la copia corta confermata dal provider, le frasi in italiano e in inglese).

Le righe vive del pannello (F7.20): `FluidViewerLiveDetailsTest` (ogni cambio è una lista intera, la copia data prima non cambia, 2000 aggiunte da quattro fili senza perderne una, l'osservatore di Compose avvisato da un filo in sottofondo); la corsa vera sta in `DataDetailsReplaceTest` di `engine-viewer-data` (due fili che sostituiscono, sei che leggono per tre secondi come il pannello, come la composizione e come un'app).

Nella galleria, `VisoriGalleryTest` (sample, Robolectric) apre col modulo i file veri del testo, del codice, dello sconosciuto e dell'eseguibile, **ogni file di ogni famiglia** col suo modulo, la scena «Senza moduli», la pagina «Pesi» e i tipi di Universal Converter; il PDF e le immagini li passa già pronti, perché sulla JVM `PdfRenderer` e `ImageDecoder` non decodificano, e al posto di libarchive (nativa) mette una famiglia finta con i tipi veri.

Sul dispositivo, `FluidViewerDeviceTest` (`src/androidTest`, `:engine-viewer:connectedDebugAndroidTest`): il `PdfRenderer` vero su un PDF di 300 pagine, rotto, troncato, protetto da password e da un `Uri` che dà una pipe (`PipeProvider`); `ImageDecoder` e `AnimatedImageDrawable` su GIF e WebP scritte da Pillow; il testo UTF-16 da una pipe; i ripieghi di `open` (una GIF chiamata `.txt`, un JSON chiamato `.png`, un PDF senza nome, un `.apk`, un binario, un file sparito); un `ExoPlayer` vero dietro `FluidMedia3Session` e un file video rotto. Compilano anche contro Media3 1.5.1; la superficie video si giudica nella galleria «Visori».

## Dove guardare

| cosa | file |
|---|---|
| il risolutore | `engine-viewer/src/main/kotlin/dev/antigravity/fluidengine/viewer/FluidViewerType.kt` |
| il registro, le famiglie, la sorgente | `FluidViewerRegistry.kt`, `FluidViewerFamily.kt`, `FluidViewerSource.kt`, `FluidZipDirectory.kt` |
| la lista ammessa e il suo controllo | `engine-viewer/families.json`, `engine-viewer/viewer-families.gradle` |
| aprire i file, la finestra, i ripieghi | `FluidViewerFiles.kt` |
| la copia di un file lento, la sua pagina e le frasi (F8.89) | `FluidViewerCopy.kt` |
| le miniature: la cache in memoria, la sorgente e la cache dell'app (F8.89) | `FluidFileThumbnails.kt`, `FluidThumbnailCache.kt` |
| il PDF: il sorgente e la coda a un thread | `FluidPdfPageSource.kt`, `FluidPageRenderQueue.kt` |
| il testo e il charset | `FluidTextDecoder.kt` |
| i colori di sintassi | `FluidSyntax.kt`, `FluidSyntaxAnnotations.kt` |
| GIF e WebP | `FluidDecodedImage.kt`, `FluidImageHeader.kt` |
| Media3 | `FluidMedia3.kt` |
| gli errori | `FluidViewerException.kt` |
| i contratti che il modulo riempie | `engine-ui/…/ui/fluid/viewer/FluidViewerContent.kt` ([`../componenti/visori.md`](../componenti/visori.md)) |
| il modulo usato da un'app | `sample/.../ViewerGallery.kt`, `sample/.../viewer/VisoriViewer.kt`, `VisoriFiles.kt` |
| il controllo di build | `engine-viewer/build.gradle` (`checkEngineUiHasNoDecoders`), `EngineUiDecoderFreeTest.kt` |

## Dipendenze e configurazione minima

Con lo script: `engine-install.ps1 -AppRoot . -Modules engine-ui,engine-viewer` (le dipendenze si chiudono da sole; lo script ricorda anche la riga di Media3, che il modulo non porta). A mano:

```groovy
// settings.gradle dell'app: accanto agli altri moduli dell'engine
include ':engine-viewer'
project(':engine-viewer').projectDir = file('engine/engine-viewer')

// build.gradle dell'app
implementation project(':engine-viewer')
// solo se l'app usa gli adattatori video e audio, alla sua versione:
implementation "androidx.media3:media3-exoplayer:1.11.1"
```

Porta `engine-ui` (e con lui `engine-foundation`). Nessun permesso: i file arrivano dall'app. `minSdk` 26; le animazioni da 28.

## Le miniature già fatte e la cache dell'app (F8.89)

Richiesta E-60 di Pampa Archive. Le tessere tenevano le miniature solo in memoria: dopo un riavvio quelle del NAS si rifacevano leggendo dal NAS, anche se l'archivio le aveva già nella sua cache su disco. Adesso `FluidFileThumbnails.load` (e quindi `rememberFluidFileThumbnail`, `FluidFileTile`, `FluidFileRow`, lo sfoglia-file) cerca, nell'ordine:

1. la **memoria**, come prima;
2. la **cache dell'app** (`FluidFileThumbnails.appCache`, una `FluidThumbnailCache` con `read` e `write`): la chiave (`FluidThumbnailKey`) ha l'indirizzo, la **revisione** del file (`FluidViewerFile.revision`, o dimensione e data), il lato arrotondato a 32 px e i colori; `key.id` è un nome stabile per il disco;
3. la **sorgente della tessera** (`FluidThumbnailSource`, di serie quella di `LocalFluidThumbnailSource`): `FluidThumbnailSource.Provider` chiede al provider con `openTypedAssetFileDescriptor(uri, "image/*", misura)` (la strada di `ContentResolver.loadThumbnail`), o una dell'app;
4. **l'engine**, che legge il file come prima; quello che fa (non le icone di ripiego, non quelle della sorgente) va nella cache dell'app in sottofondo.

Senza cache e senza sorgente (di serie) si passa subito al punto 4: niente cambia. Le miniature già fatte arrivano come byte (`FluidThumbnailData`, al più 4 MB, con `fillsFrame` se si sa) e l'engine le decodifica **fuori dal filo principale**, ridotte al lato della tessera, con gli stessi posti (al più tre) e la stessa quota `THUMBNAILS` di quelle che fa lui. Un'eccezione della cache o della sorgente vale «non c'è».

L'esempio di Pampa Archive, all'avvio:

```kotlin
FluidFileThumbnails.appCache = object : FluidThumbnailCache {
  override suspend fun read(key: FluidThumbnailKey) =
    cacheMiniature.leggi(key.id)?.let { FluidThumbnailData(it.dati, fillsFrame = it.riempie) }
  override suspend fun write(key: FluidThumbnailKey, data: FluidThumbnailData) =
    cacheMiniature.scrivi(key.id, key.uri, key.revision, data.bytes, data.fillsFrame)
}
```

e intorno alle sue pagine di file, perché il suo provider serve la cache con `openTypedAssetFile`:

```kotlin
CompositionLocalProvider(LocalFluidThumbnailSource provides FluidThumbnailSource.Provider) {
  FluidFileBrowser(sources = listOf(nas, telefono))
}
```

`FluidThumbnailSource.Provider` non è di serie: un provider che non sa fare le miniature può rispondere col file intero (è il comportamento di Android per un'immagine), e oltre 4 MB la lettura si ferma e vale «non c'è». La revisione nella chiave fa sì che un file cambiato non riprenda la miniatura vecchia, nemmeno dalla memoria.

## Memoria di miniature e pagine

Il processo condivide le quote `THUMBNAILS` e `VIEWER` con gli altri moduli Fluid. Il lato richiesto è un massimo. Quando una resa non entra, il visore prova a liberare le voci ricostruibili e riduce il lato. La pagina già mostrata conserva il suo credito durante la nuova resa. Il conteggio delle pagine e la posizione nel documento restano disponibili anche quando escono le immagini.

Per una tessera visibile usare `rememberFluidFileThumbnail`. Per scaldare la cache fuori schermo usare `FluidFileThumbnails.prefetch(context, file, sizePx, look)`. Per una pagina vicina usare `FluidPdfPageSource.prefetch(index)`. Le due preparazioni sono sospendibili e seguono il permesso di prefetch del processo. Il PDF ha un solo render simultaneo per processo. Le miniature hanno da uno a tre posti. La vecchia chiamata `load` continua a consegnare la miniatura. Se il processo ha esaurito anche il margine per l'icona, può segnalare `FluidViewerException(TooLarge)`. Il Composable lascia libera la tessera.

Il lettore Compose rilascia la propria quota all'uscita. Per le API che espongono direttamente una bitmap o un drawable senza un metodo di chiusura il credito segue la raggiungibilità dell'oggetto Android. Una collezione che conserva ogni immagine conserva anche quella memoria. Nei processi secondari che aprono esclusivamente file o descrittori e non inizializzano AndroidX Startup, chiamare prima `FluidGlassResources.get(context)`.

### Il visore protetto (R38, E-136, E-138, E-140)

Le opzioni dell'apertura che servono a un visore che deve **far vedere e basta** (la Cartella sicura di Pampa Archive).
Sono campi di `FluidViewerOptions`, quindi valgono per visore o per file (`optionsFor`), e passano alle famiglie nella
richiesta: i file dentro i file (la voce di un archivio, l'allegato di una mail) le riusano col registro.

- **`families`** (E-136, sicurezza; di serie `null`, tutte): l'elenco delle famiglie ammesse per `id` («archive», «data»,
  «office», «pdf», «graphics»…). Una famiglia fuori dall'elenco per quei file non esiste: non apre, non fa miniature,
  non decide il tipo. I preset di serie (foto, video e audio col player dell'app, PDF, testo) restano sempre; vuoto vuol
  dire solo loro.
- **`familiesFromBytes`** (E-136, sicurezza; di serie vero): falso, **nessuna famiglia scelta solo dai byte**. Di serie la
  firma (i primi byte, una voce dello ZIP) vale più dell'estensione: `vacanze.jpg` che è uno ZIP apre gli archivi, un
  `.txt` che è un EPUB la famiglia dei dati. Con falso una famiglia apre solo un file che riconosce dal nome o dal MIME, e
  la firma lo conferma. Vale anche per le miniature: `FluidFileThumbnails.load`, `prefetch` e `rememberFluidFileThumbnail`
  prendono `options` (lo sfoglia-file di `engine-files` passa quelle della sorgente del file). I ripieghi del preset di serie (F6C.4: la foto che non si decodifica
  prova il PDF e il testo) restano: sono dell'engine, non di una famiglia.
- **`extensions`** (E-138; di serie vero): falso, le estensioni ([sopra](#le-estensioni-fluidviewerextension-f817),
  «Leggi testo») non decorano i file di quel visore. `FluidLiveText.enabled` resta l'interruttore di tutta l'app: questo
  è per visore, e un secondo visore in finestre affiancate tiene le sue.
- **`innerFiles`** (E-140; di serie vero): falso, i file dentro i file non escono. Un archivio mostra l'elenco ma le voci
  non si aprono, non hanno l'anteprima della riga e non c'è «Estrai tutto» (né la scelta delle voci), anche se l'app dà
  `onExtract`; una mail mostra il corpo e l'elenco degli allegati, che non si aprono. Nessuna copia finisce in cache.

```kotlin
val cassaforte = FluidViewerOptions(families = setOf("pdf", "data"), familiesFromBytes = false, extensions = true,
  innerFiles = false, sourceMaxCopyBytes = 0)
val files = rememberFluidViewerFiles(list, options = cassaforte)
FluidViewerPolicyProvider(FluidViewerPolicy(sealed = true, print = false)) {
  FluidFileViewer(files.count, content = files::content, fileActions = { files.fileActions(it, comandi) })
}
```

**Il contesto della composizione** (E-136): una famiglia che apre un selettore («Apri con…» di una voce di un archivio, la
condivisione) parte dal contesto in cui la sua pagina è composta (`LocalContext.current`: l'attività, o il contesto che
l'app ha dato al visore), non da `FluidViewerRequest.context`, che è quello dell'applicazione. Archive lo fa dalla R38.

`FluidViewerOptions` **non è più una `data class`** (quattro campi nuovi): costruttore, `copy` e `component1`…`component9`
della R37 restano nel bytecode, `equals`, `hashCode` e `toString` sono gli stessi; prova `R38ViewerCompatTest`.

## Il testo per Aria: `FluidViewerText` (4.0, F9.13)

La forma `text` di un file per Aria (il contratto in [ai-bridge.md](ai-bridge.md), «Il file aperto e una chat»), estratta
dai visori: sempre UTF-8, si ferma a `maxChars` e lo dice (`FluidViewerTextResult.truncated`, `totalChars`), rifiuta la
cartella sicura **prima** di leggere un byte (`sensitive`), e un file rovinato da' un errore senza far cadere l'app
(`FluidViewerTextException` con `FluidViewerTextFailure`: `Sensitive`, `Unsupported`, `Damaged`, `NoText`).

```kotlin
val text = FluidViewerText.extract(stream, mime, ext, maxChars = caps.text.chars, sensitive = inVault,
  extractors = FluidViewerText.builtIn + FluidOfficeText + FluidDataText)     // le famiglie che l'app ha
val pdf = FluidViewerText.pdf(context, uri, pages = 41..80, maxChars = caps.text.chars, ocr = leggiTesto)
```

- **Di serie** (`builtIn`): la famiglia «testo» (testo, codice, Markdown, JSON, CSV, XML…, decodificata con
  `FluidTextDecoder`: il BOM, il charset dichiarato, la stima; UTF-16 e Latin-1 diventano UTF-8) e la mail EML (da, a,
  data, oggetto e il testo, senza gli allegati della mail).
- **Le famiglie** aggiungono il loro estrattore (`FluidViewerTextExtractor`): Word, fogli, presentazioni, OpenDocument e
  RTF in `engine-viewer-office` (`FluidOfficeText`), EPUB in `engine-viewer-data` (`FluidDataText`).
- **Il PDF a pagine**, coi segni «[Pagina 41]» (`pageMark`): prima il **testo vero** da un `FluidPdfTextProvider` (F8.31:
  `FluidPdfAriaText` di `engine-viewer-pdf`, trovato da solo con
  `META-INF/services/dev.antigravity.fluidengine.viewer.FluidPdfTextProvider`; **collegato dalla R6-C2**, all'unione R11
  mancava), e «Leggi testo» (`ocr`, un `FluidPdfTextSource`) **solo per le pagine senza testo** (una scansione incollata in
  un PDF di testo). Senza il modulo PDF, tutto da «Leggi testo». Senza nessuno dei due: `NoText`, e il tasto del visore
  propone «Leggi testo». Passato il tetto non si leggono altre pagine: `pages` sono quelle lette davvero e `totalChars` e'
  `null`.
- **Il testo che «Leggi testo» ha già riconosciuto** (R38, E-125 di Pampa Archive): `FluidViewerFiles.ocrText(index)` dà
  le pagine del file del visore lette con «Leggi testo» (da 1; quelle non ancora lette `null`), pronte per `ocr`.
  `engine-viewer` non dipende dall'OCR: le chiede alle estensioni (`FluidViewerExtension.recognizedText`, un membro di
  serie che dà `null`), e `engine-viewer-ocr` le dà. `null` senza «Leggi testo», con `FluidViewerOptions.extensions`
  falso, o per un file non ancora aperto. Per una foto c'è una pagina sola.
- **Dal descrittore** (R38, E-128): `FluidViewerText.pdf(context, descriptor, …)` legge **la stessa apertura** su cui
  l'app ha controllato il file (il peso di un file di un'altra app), senza riaprire l'indirizzo. Il descrittore resta
  dell'app e aperto: il fornitore (`FluidPdfTextProvider.open(context, descriptor, password)`, membro di serie che dà
  `null`) ne legge un duplicato, senza copie private. Un fornitore di prima della R38 cede il passo a «Leggi testo».

Provato in `F9p13ViewerTextTest` (Robolectric): le codifiche, la mail, il PDF dal testo vero e da «Leggi testo», le pagine
scelte coi segni, il tetto, la cartella sicura, il tipo senza testo, il file rovinato. `R6c2PdfTextPagesTest`: «Leggi
testo» solo per la pagina scansita. Il fornitore vero: `R6c2PdfAriaTextTest` in `engine-viewer-pdf` (la scoperta e la
chiamata di serie) e `FluidPdfDeviceTest.r6c2AriaGetsTheRealTextThroughDiscovery` sul dispositivo.
