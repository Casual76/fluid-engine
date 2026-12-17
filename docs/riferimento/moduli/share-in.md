<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/share-in.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-share-in

**Gli arrivi da altre app** (4.0, F8.10, `arrivi-da-altre-app`): il verso opposto del foglio di condivisione. Quando in
un'altra app si tocca «Condividi» e si sceglie un'app Pampa, compare un piccolo foglio sopra l'app di partenza:
l'anteprima di ciò che arriva, dove metterlo, «Salva». Come la Share Extension di iOS. Pacchetto
`dev.antigravity.fluidengine.sharein`.

È un **modulo opt-in** su `engine-ui`, senza librerie nuove (le scorciatoie di condivisione vengono da `androidx.core`,
che `engine-ui` porta già). **L'engine** legge in un modo solo tutte le forme in cui Android consegna, copia subito i
file prima che il permesso scada (con l'avanzamento e un tetto), mette i limiti di peso e di tipo e disegna il foglio.
**L'app** dichiara cosa accetta (i filtri nel manifest e la `FluidShareInPolicy`) e fa il salvataggio vero.

Catalogo delle firme: [`../api/share-in.md`](../api/share-in.md) (generato). Il foglio per mandare fuori è in
[`../componenti/condivisione.md`](../componenti/condivisione.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un'attività che riceve | tema `@style/Theme.FluidShareIn`, `FluidShareInWindow.install(this)` in `onCreate`, poi `FluidShareInSheet` |
| leggere cosa è arrivato | `FluidShareIn.read(context, intent, policy)`: `Text`, `Link`, `Files` o `Unsupported` col motivo |
| copiare i file subito, con l'avanzamento | `FluidShareIn.copy(context, files, policy) { progress -> … }` |
| tutto insieme, dentro Compose | `val state = rememberFluidShareInState(intent, policy)` |
| il foglio con l'anteprima, le destinazioni e «Salva» | `FluidShareInSheet(state, destinazioni, onSave = { dove, contenuto -> … }, onClose = { finish() }, title = "Notes")` |
| solo foto e PDF, fino a 50 MB | `FluidShareInPolicy(acceptedTypes = listOf("image/*", "application/pdf"), maxFileBytes = 50 * MB)` |
| le ultime destinazioni in alto nel foglio di Android | `FluidShareInShortcuts.publish(context, destinazione, MiaAttività::class.java, categoria)` dopo il salvataggio, e lo `<share-target>` nel manifest |
| sapere da quale scorciatoia si è arrivati | `FluidShareInShortcuts.destinationOf(intent)` → `initialDestination` |
| entrare nel menu del testo selezionato («Aggiungi a Notes») | un filtro `PROCESS_TEXT` sull'attività: arriva come `FluidIncoming.Text(selection = true)` |
| le copie private fuori dalla cache (F8.88, E-55) | `rememberFluidShareInState(intent, policy, copiesIn = File(filesDir, "arrivi"))`, e la pulizia con `FluidShareInFiles.clean(cartella, giorni)` quando vuole l'app |
| il nome modificabile di un file solo (F8.88, E-54) | `FluidShareInSheet(…, editableName = true)`: l'estensione resta, l'app riceve la copia col nome nuovo |
| la scelta della cartella dell'app prima di «Salva» (F8.88, E-54) | `FluidShareInSheet(…, onChooseDestination = { laMiaScelta() })`: una funzione sospesa che dà una `FluidShareInDestination` o null |
| lasciare libero più spazio sul telefono (F8.97, E-69) | `FluidShareInPolicy(minFreeBytes = 512L * 1024 * 1024)` (di serie 64 MiB) |
| sapere quando la sessione finisce davvero, a copia ferma (F8.97, E-70) | `rememberFluidShareInState(…, onSessionClosed = { cartella, salvato -> … })`; `state.folder` c'è da subito |
| il nome finale di un file (F8.97, E-71) | `contenuto.nameOf(file)` (o `contenuto.names`): la copia resta col suo nome |
| «Riprova» per i file che non si leggevano (F8.88, E-56) | `FluidShareInSheet(…, showRetry = true)`, o `state.retry(context)` dall'app, o `FluidShareIn.retry(context, copie, policy, cartella)` |
| non perdere mai una copia completa, anche dopo una morte del processo (F8.100, E-74; F8.108, E-80: anche quella verificata e non ancora pubblicata) | niente: è di serie. Le copie complete di una cartella d'arrivo: `FluidShareInFiles.completeCopies(cartella)` |
| dire all'engine che delle copie passano all'app, prima di spostarle (F8.108, E-79) | `FluidShareInFiles.release(cartella, copie)` (sospesa): l'engine non le riprende più come sue |
| trovare le copie da verificare dopo una chiusura o una scadenza (F8.118, E-87) | `FluidShareInFiles.copiesToReview(cartella)`. `dropNow(cartella)` pulisce l'arrivo e `discardCopyToReview(cartella, file)` scarta il singolo pezzo scelto |
| azioni extra sotto le destinazioni nel foglio (R38 · E-112, es. «Converti…») | `FluidShareInSheet(…, actions = listOf(FluidShareInAction(id, title, icon) { content -> … }))`: riceve le copie già al sicuro come `onSave`, col blocco `Saving` alla chiusura |
| controllare a mano se un Uri è insicuro prima di copiarlo da sé (R38 · M-149) | `FluidIncomingFile.refused` / `notGranted` e `FluidShareIn.isUnsafeUri(context, uri, trustedAuthorities)` (o `fluidUnsafeUri`) |

## Le forme di Android

| azione | cosa arriva | `FluidIncoming` |
|---|---|---|
| `SEND` con `EXTRA_STREAM` (o solo nel `ClipData`) | un file | `Files` (uno), col testo che lo accompagna |
| `SEND` con `EXTRA_TEXT` | un testo, o un link («Titolo https://…» come lo manda Chrome) | `Text` o `Link` (il titolo dall'oggetto) |
| `SEND_MULTIPLE` | tanti file (dall'extra e dal `ClipData`, senza doppioni) | `Files` |
| `PROCESS_TEXT` | il testo selezionato in un'altra app, sola lettura o no | `Text(selection = true)` |
| `VIEW` (`content://`) | «apri con» | `Files(viewed = true)` |
| `VIEW` (`https://`) | un link | `Link` |
| altro, vuoto | niente | `Unsupported(NotAShare / Empty)` |

**Mai letti** (`Unsupported(UnsafeUri)`): un `file://` e un Uri servito dall'app stessa. Il secondo è il modo in cui
un'app cattiva fa copiare a un'altra app i suoi file privati; se l'app ha un'autorità sua che può ricevere davvero, la
dichiara in `trustedAuthorities`. «Servito dall'app stessa» lo dice il `PackageManager` (`resolveContentProvider`),
quindi vale anche per un provider dell'app con un'autorità che non comincia col nome del pacchetto; il prefisso del
pacchetto resta come ripiego (R2).

**I nomi di ciò che non è arrivato (R39 · E-157).** Quando **nessun** Uri passa (un `SEND` o un `SEND_MULTIPLE` tutto rifiutato,
un «apri con» rifiutato), `Unsupported(UnsafeUri)` porta in coda **`names: List<String>`** (vuoto di serie): i nomi ripuliti di
quello che non è arrivato, nell'ordine, al massimo venti, così la riga può dire «Non arrivati: prova-arrivo.bin (non
sicuro)» (F3.4b M12 di Archive) invece di un «non sicuro» senza nome. Vuoto per ogni altro motivo, e per un indirizzo di cui
non si legge un nome. **Perché è sicuro:** il nome viene **solo** da `uri.lastPathSegment`, il testo dell'indirizzo che l'altra
app ha scritto; **mai una `query` al `ContentResolver`**, quindi nessun provider (suo o nostro) viene aperto, nessun file
letto, nessun codice altrui eseguito (la prova ha un provider che conta ogni chiamata: zero). Lo stesso testo, se l'altra app
lo ha scritto, lo vede già la persona nel foglio di condivisione di Android. È ripulito come `fluidDisplayName` (controlli e
cambi di direzione del testo diventano `_`: «fattura‮fdp.exe» non si legge «fatturaexe.pdf»), senza percorsi (solo l'ultimo
pezzo: `a%2Fb%2F..%2Fpassw.txt` è `passw.txt`), senza punti e spazi ai bordi, nei 255 byte di Android con l'estensione intera.
`..` e i nomi di soli spazi non sono nomi. Il foglio (`FluidShareInSheet`) elenca i nomi in ordine
insieme al motivo del rifiuto. Se mancano tutti i nomi mostra soltanto il motivo.
Compatibilità: `Unsupported(problem)` e `Unsupported(problem, detail)` restano (costruttore `@Deprecated(HIDDEN)`
a due parametri, compreso quello con la maschera dei valori di serie); la firma nuova ha `names` per ultimo.

## Chi ha condiviso: il deputato confuso (F8.88, E-57)

Un'app che **non può** leggere un file non deve poterlo far leggere a un'app Pampa che invece può (Pampa Archive ha
«Accesso a tutti i file»), passandole solo l'Uri: per esempio un `content://media/…` di MediaStore o un documento di
un'altra app. Prima di chiedere il nome e il peso di un Uri (`query`) e prima di aprirlo, `FluidShareIn.read` verifica
che **chi ha condiviso** lo possa leggere:

- **Se si sa chi è** (`callerUid`, di serie `Activity.getLaunchedFromUid()` dell'attività che riceve), si controlla
  `checkUriPermission(uri, -1, callerUid, FLAG_GRANT_READ_URI_PERMISSION)` sul **suo** UID. La risposta positiva basta.
- **Anche con UID noto**, vale una **concessione esplicita**: l'Uri sta nel `ClipData` (o è il dato di un «apri con»
  `VIEW`) e l'intent porta `FLAG_GRANT_READ_URI_PERMISSION`. Su questi Uri Android ha già controllato, quando l'altra app
  ha chiamato `startActivity`, che lei potesse dare il permesso: se no la sua `startActivity` lancia una
  `SecurityException` e noi non riceviamo niente. È la forma di ogni condivisione vera: per `SEND` e `SEND_MULTIPLE`
  `startActivity` copia da solo `EXTRA_STREAM` nel `ClipData` e aggiunge il flag; il foglio di Android e le scorciatoie
  li portano fino a noi. **Non basta** il flag con l'Uri solo in `EXTRA_STREAM` (un `ClipData` messo a mano che non lo
  contiene: nessuno ha controllato quell'Uri), e non basta l'Uri nel `ClipData` senza il flag.

| Android | `getLaunchedFromUid` | cosa succede |
|---|---|---|
| 8.0–13 (API 26–33, il minimo dell'engine è 26) | non c'è | solo concessioni esplicite |
| 14 e oltre (API 34+) | c'è, ma dà l'UID solo se l'altra app ha condiviso la sua identità (`ActivityOptions.setShareIdentityEnabled(true)`) o è la stessa app | con l'UID vale `checkUriPermission` sul chiamante oppure una concessione esplicita; senza valgono solo le concessioni esplicite, come prima di Android 14 |

Un Uri che non passa **non si interroga e non si apre mai**: resta nella lista con `FluidIncomingFile.notGranted` e la
copia lo scarta come `UnsafeUri` («non sicuro»), così la persona legge quale non è arrivato; se non passa nessuno,
`Unsupported(UnsafeUri)`. Un'app che conosce l'UID in un altro modo lo passa: `FluidShareIn.read(context, intent,
policy, callerUid = …)`; fuori da un'attività (un `Context` dell'applicazione) l'UID non si sa.

**Il provider nostro** si riconosce col **proprietario vero** (`PackageManager.resolveContentProvider`) e con l'autorità
**normalizzata come Android**: senza l'utente davanti (`content://10@…` è l'autorità `…` dell'utente 10) e in minuscolo.
Un provider di un'altra app con un nome che comincia come il nostro pacchetto è suo; uno nostro con un nome qualsiasi, o
chiesto con `0@`/`10@` davanti, è nostro e non si legge. Solo quando il `PackageManager` non sa di chi è (un provider che
non vede) resta il prefisso del pacchetto, che rifiuta di più, mai di meno.

**Limite noto**: `checkUriPermission` guarda i permessi del provider dichiarati nel manifest e le concessioni; un
provider esportato che controlla i permessi solo nel suo codice (MediaStore lo fa) può dire «concesso» a chiunque. Per
questo, senza un UID verificato, contano solo le concessioni esplicite, che Android controlla davvero al lancio.

**Nelle prove** un intent costruito a mano non passa da `startActivity`: per leggerlo come una condivisione vera mettete
gli Uri nel `ClipData` e il flag (`intent.clipData = ClipData.newRawUri("", uri)`,
`addFlags(FLAG_GRANT_READ_URI_PERMISSION)`), come fa `granted()` in `F8p10ShareInTest`.

**Fra tanti (R38 · M-149).** In un `SEND_MULTIPLE` con file buoni e Uri insicuri (`file://`, provider dell'app stessa), i buoni arrivano e gli insicuri restano nella lista **marcati esplicitamente** con `FluidIncomingFile.refused = true` e `notGranted = true`, mai aperti né chiesti al loro provider: la copia li rifiuta con `UnsafeUri` e la riga di stato li nomina («Non arrivati: segreto.jpg (non sicuro)»), invece di farli sparire. Chi copia da sé senza passare da `FluidShareIn.copy` deve scartare ogni voce con `file.refused || file.notGranted` oppure verificare l'Uri con `FluidShareIn.isUnsafeUri(context, uri, policy.trustedAuthorities)` (`fluidUnsafeUri`). Tutti insicuri: `Unsupported(UnsafeUri)` come prima.

**Extra malformati e testi giganti (R38 · M-149).** La lettura di `EXTRA_STREAM`, `EXTRA_TEXT`, `EXTRA_SUBJECT`, `EXTRA_PROCESS_TEXT` ed `EXTRA_PROCESS_TEXT_READONLY` è protetta da extra di tipo sbagliato o `BadParcelableException` (nessun crash su `Bundle` corrotti o tipi estranei): si legge in modo sicuro tramite `CharSequence` con tetto di lunghezza applicato **prima** di materializzare la stringa (`FluidShareIn.MaxTextChars` = 256 Ki caratteri, `FluidShareIn.MaxSubjectChars` = 4 Ki caratteri, senza spezzare coppie surrogate UTF-16). Anche gli URL ricevuti con `ACTION_VIEW` oltre `FluidShareIn.MaxUrlChars` (8 Ki caratteri) vengono rifiutati come `Unsupported(TooLarge)`.

## La copia

`FluidShareIn.copy` lavora su `Dispatchers.IO` (mai sul thread principale), un file alla volta, nella cartella
`cacheDir/fluid-share-in/<arrivo>/` (o in quella dell'app, F8.88: «La cartella delle copie» qui sotto):
- **prima** scarta ciò che la politica non accetta: il tipo, il numero (`TooMany`), il peso dichiarato oltre il tetto
  (`TooLarge`, senza nemmeno aprire il file);
- **durante** conta i byte: un file che dice di pesare poco, o non lo dice, e supera il tetto si ferma lì e la copia a
  metà si cancella; lo stesso per il totale;
- un file che non si legge (il permesso scaduto, l'app che non risponde, un provider guasto che lancia
  un'eccezione qualsiasi: `IllegalStateException`, `NullPointerException`, …) diventa `Unreadable`, e gli altri
  continuano (R2: prima un'eccezione «strana» faceva cadere tutta la ricezione);
- un Uri insicuro non si apre mai, anche se arriva da `copy` chiamata a mano: `UnsafeUri`;
- F8.88 (E-57) · un Uri che chi ha condiviso non poteva farci leggere (`notGranted`) non si apre: `UnsafeUri`;
- F8.88 (E-58) · un flusso che finisce **prima del peso dichiarato** (la colonna `SIZE` dell'altra app, o la lunghezza
  del descrittore), senza eccezioni (3 MB su 20), è `Unreadable`: un file a metà non si tiene. Il file si apre col
  descrittore (`openAssetFileDescriptor`, quello che `openInputStream` fa dentro) e alla fine si chiama
  `ParcelFileDescriptor.checkError()`: l'errore che l'altra app segnala chiudendo il descrittore (una pipe chiusa con
  `closeWithError`, il suo processo morto) diventa `Unreadable` invece di un file corto preso per buono;
- F8.88 (E-58) · i nomi delle copie stanno nei **255 byte** UTF-8 di Android (non 120 caratteri, che in giapponese o con
  le emoji erano fino a 480 byte): si accorcia la parte prima dell'estensione, senza spezzare un carattere, e si tengono
  8 byte per « (2)»…; anche un nome col suffisso resta nei 255;
- F8.97 (E-72) · nei nomi delle copie, e nei nomi **mostrati** (la riga «Non arrivati: …», la tessera dell'anteprima,
  TalkBack), i caratteri di controllo (C0, DEL, C1) e quelli che cambiano la direzione del testo (U+061C, U+200E,
  U+200F, U+202A…U+202E, U+2066…U+2069) o vanno a capo (U+2028, U+2029) diventano `_`: «fattura‮fdp.exe», che si
  leggeva «fatturaexe.pdf», si legge «fattura_fdp.exe». Restano gli invisibili che servono alle emoji (U+200D);
- F8.88 (E-59), F8.97 (E-69) · **lo spazio libero** si guarda prima di ogni file (il peso dichiarato più il margine
  `FluidShareInPolicy.minFreeBytes`, di serie 64 MiB) e durante, ogni 8 MB scritti. Lo spazio è quello **vero**: il
  minimo fra `StorageManager.getAllocatableBytes` e lo spazio usabile della cartella della sessione. Prima contava solo
  `getAllocatableBytes`, che comprende la cache delle altre app: Android la libera solo quando qualcuno la chiede, e con
  molta cache la copia scriveva fino al disco pieno. (Perché non `StorageManager.allocateBytes(fd, n)` a blocchi: libera
  sì la cache, ma allunga il file a `n` byte, e una copia che si ferma o un flusso corto lascerebbero in fondo byte vuoti da
  tagliare; su una SD in FAT o su FUSE lancia. Il minimo non tocca il file: al più rifiuta una copia che ci starebbe dopo
  aver svuotato le cache, e lo dice.) Quando lo spazio finisce, o un errore dice `ENOSPC`/`EDQUOT` **dovunque** (alla
  creazione del file, all'apertura dell'uscita, scrivendo, chiudendo), il pezzo a metà si toglie e il motivo è `NoSpace`
  («spazio finito»): un `content://` con un flusso senza fine non riempie più il telefono;
- F8.100 (E-75) · **zero** da `getAllocatableBytes` è una misura vera (il disco pieno, sotto la soglia di Android) e
  conta: prima valeva come «nessuna risposta» e si passava allo spazio usabile. Solo un errore dello `StorageManager` (o un
  numero negativo) lascia lo spazio usabile. E il margine si **ricontrolla a fine copia**, prima di pubblicarla: anche un
  file di peso ignoto sotto gli 8 MiB (che il controllo a blocchi non raggiunge mai) e lo spazio sceso dopo l'ultimo
  controllo (un'altra app che scrive intanto) danno `NoSpace`, e la copia non si tiene;
- F8.100 (E-74) · ogni copia nasce in un **pezzo nascosto** della cartella e prende il suo nome solo dopo la verifica
  (qui sotto, «La ripresa dopo una morte del processo»): un file a metà non ha mai il nome di una copia. F8.108 (E-80): il
  pezzo è nell'indice prima del primo byte, e la verifica (il peso e l'impronta SHA-256, calcolata mentre si copia) prima
  della rinomina;
- l'avanzamento arriva al più ogni 256 KB e alla fine di ogni file.

Il permesso di lettura vale finché l'attività che ha ricevuto vive: per questo la copia parte appena lo stato si compone
(`rememberFluidShareInState`), non al «Salva». La cartella dell'arrivo si salva con lo stato: dopo una rotazione l'arrivo
torna **nella stessa cartella**, con gli stessi nomi, e non restano copie orfane (R2). F8.100 (E-74): quello che lì è già
completo si riprende com'è, non si ricopia.

**La pulizia.** Nella cache, una sessione che **non è stata salvata** si pulisce quando l'attività si chiude davvero
(F8.88, E-59): `rememberFluidShareInState` la toglie quando Android chiude la sessione dell'arrivo (il `ViewModel`
dell'attività, cancellato solo con `isFinishing`, mai per una rotazione o un cambio di tema), fuori dal thread principale
e dopo che la copia cancellata si è fermata. I pezzi da verificare restano nella sessione (E-87). Una sessione salvata
resta a disposizione dell'app. Per il resto `FluidShareInFiles.clean(context)` (fuori dal thread principale, di serie quelli più vecchi di
un giorno) va chiamata dall'app, per esempio all'avvio con `FluidShareFiles.clean`: senza, le copie restano nella cache
finché Android non la svuota. Senza un `ViewModelStoreOwner` (una prova) e con `receive` chiamata a mano non si toglie
niente da sé.

### La ripresa dopo una morte del processo (F8.100, E-74)

**Il problema.** La cartella dell'arrivo si salva con lo stato dell'attività. Dopo una morte del processo Android rifà
l'attività con quella cartella, e l'engine ricopiava ogni file **nella stessa cartella, sullo stesso nome**: aprendo
l'uscita la copia di prima si troncava, e se ora il flusso si interrompeva, l'altra app rifiutava l'apertura (il
permesso scade spesso con la morte) o la persona chiudeva il foglio, la copia si cancellava. Una copia **già completa**,
che l'app magari aspettava, andava persa.

**Cosa garantisce l'engine adesso.**
- **Una copia completa non si tocca.** Nessun tentativo dopo (lo stato rifatto, «Riprova», `FluidShareIn.copy` nella
  stessa cartella), né un flusso troncato, né un'apertura rifiutata, né «Annulla», né la chiusura definitiva durante una
  ricopia la troncano o la cancellano. La tolgono solo le pulizie di sempre: la sessione della cache non salvata alla
  chiusura vera (E-59) e `FluidShareInFiles.clean`.
- **Si riprende, non si rifà.** Un file che nella cartella ha già una copia completa (lo stesso Uri allo stesso posto
  della lista) torna nello stato com'è: l'altra app non viene interrogata di nuovo per lui, anche col permesso scaduto. Si
  copiano solo i file che mancano. I tetti della politica contano anche le copie riprese (una che ora li supera è
  `TooLarge`, e resta sul disco).
- **Ogni copia nasce in un pezzo nascosto** (`.fluid-share-in-part-…`) e prende il suo nome solo dopo la **verifica**: il
  flusso finito senza errori (`checkError`), il peso dichiarato raggiunto, i byte scritti tutti sul disco (`fsync`), lo
  spazio ancora sopra il margine (E-75). Un tentativo che non va a buon fine (troncato, rifiutato, annullato, spazio
  finito) toglie **solo il suo pezzo**.
- **La copia, in quattro passi durevoli** (F8.108, E-80): (0) prima di scrivere il pezzo l'indice registra la sua
  **identità**, la voce «si scrive» (il posto nella lista, l'Uri, il nome del pezzo, il peso atteso se l'altra app lo dice);
  poi il pezzo si scrive e si verifica; (1) l'indice scrive la voce **«verificata»** col peso e l'**impronta** (SHA-256)
  del pezzo; (2) il pezzo prende il nome finale con una rinomina atomica; (3) l'indice scrive la voce completa. Un tentativo
  che non va a buon fine toglie il suo pezzo e **poi** la sua voce. **L'indice** (`.fluid-share-in-index`, un file di testo
  nella cartella dell'arrivo, formato 2 dalla F8.108; quello della R28 si legge ancora) si riscrive ogni volta per intero
  in un temporaneo, con `fsync`, e prende il posto di quello di prima con una rinomina atomica: dopo una morte c'è quello di
  prima o quello nuovo, mai uno a metà. Quando non ha più voci si toglie: una cartella dove non è arrivato niente (un
  tentativo andato male, con il processo vivo) resta vuota come prima della F8.108.
- **Dopo una morte in qualunque punto**, il tentativo che riparte nella cartella sistema prima di tutto (qui sotto, «Il
  pezzo dopo una morte»), e il temporaneo dell'indice si toglie. Poi le copie complete si riprendono.
- **Una copia nuova non prende mai il nome di un file che c'è già** nella cartella: un file che l'engine non riconosce
  come suo (scritto dall'app, rilasciato all'app con `release`, o da una versione dell'engine di prima di F8.100, senza
  indice) resta com'è, e la copia nuova prende «nome (2)». Un indice che non si legge non si cancella: va da parte
  (`.fluid-share-in-index.bad`), nessun pezzo si toglie, e le copie nuove prendono nomi liberi.
- **Due tentativi dello stesso file.** In fila, il secondo riprende la copia del primo. Insieme (due stati sulla stessa
  cartella), il primo che pubblica vince: l'altro, se finisce bene, tiene quella copia e toglie il suo pezzo; se finisce
  male, toglie il suo pezzo e basta. Un lucchetto per cartella, nel processo, mette in fila l'indice e le pubblicazioni.
- **`onSessionClosed`** (E-70) arriva a copia ferma: nella cartella non resta nessun pezzo della copia in corso, le copie
  complete ci sono, e c'è l'indice. F8.108 (E-80): può restarci, nascosto, un pezzo dall'esito incerto lasciato da una
  morte di prima (qui sotto).

**Il pezzo dopo una morte (F8.108, E-80).** Il difetto: un pezzo scritto per intero e controllato, con la morte **dopo i
controlli e prima della voce «in pubblicazione»**, al riavvio non aveva una voce, e si cancellava come un pezzo a metà; se
intanto l'altra app aveva tolto il permesso, il file non tornava più. Ora ogni pezzo ha la sua voce prima del primo byte,
e al riavvio è di uno di tre tipi:

| il pezzo | come si riconosce | cosa fa l'engine |
|---|---|---|
| **verificato** | la voce «verificata», e il pezzo ha ancora il peso e l'impronta scritti lì (si rilegge il pezzo) | prende il nome (o, se la rinomina era fatta, la voce diventa completa) e **si riprende senza riaprire l'altra app** |
| **a metà** | più corto del peso atteso (voce «si scrive») o di quello verificato | si toglie, con la sua voce: non è mai stato una copia |
| **dall'esito incerto** | scritto, ma la verifica non è nell'indice (la morte fra la fine della scrittura e la voce «verificata», o un peso atteso che non si sapeva); un pezzo verificato che non combacia più; un pezzo che l'indice non nomina (di una versione di prima, che lo registrava solo dopo la verifica) | **resta** nascosto come «da verificare». Può essere l'unica copia del file. Il foglio continua a dire «non arrivato» se l'altra app non lo dà più. |

Una voce «si scrive» senza il suo pezzo (la morte prima che nascesse) si toglie. La finestra dell'esito incerto è
piccola: dalla chiusura del pezzo alla voce «verificata» ci sono i controlli e una scrittura dell'indice (qualche
millisecondo).

**Le copie complete, per l'app.** `FluidShareInFiles.completeCopies(cartella)` dà le copie complete di una cartella
d'arrivo nell'ordine della lista arrivata, secondo l'indice: quelle che ci sono ancora, col peso di quando sono state
verificate. Non scrive niente; fuori dal thread principale. Nella cartella **i file che cominciano col punto sono
dell'engine** (l'indice, i pezzi in corso o dall'esito incerto): un file visibile scritto dall'engine è sempre una copia
completa. Un pezzo incerto non è mai fra le copie complete.

### Le copie da verificare (F8.118, E-87)

La chiusura del foglio, `FluidShareInFiles.dropNow(cartella)` e la scadenza di `clean` lasciano i pezzi incerti nella
sessione, con il nome nascosto e, quando disponibile, la loro voce nell'indice. I normali file dell'arrivo e i pezzi
sicuramente a metà seguono la pulizia di sempre. Un pezzo identificato si toglie quando l'engine pubblica una copia
verificata nella stessa sessione, per lo stesso Uri allo stesso posto nella lista. Se manca l'identità, serve una scelta
della persona, anche dopo aver salvato e verificato quei byte altrove.

F8.154 (E-99) · La pulizia conserva anche il pezzo già verificato per cui manca ancora il file finale.
Rimane nell'indice come verificato e la copia lo pubblica alla riapertura della sessione.

1. **Alla chiusura.** Pampa Archive conserva i suoi controlli sulle schede e sulle cartelle. In `ShareInSaves.dropNow`
   usa `FluidShareInFiles.dropNow(cartella)` per la cartella validata, al posto della cancellazione ricorsiva. `clean`
   conserva i pezzi anche nella pulizia dei 30 giorni. Se `dropNow` risponde `false`, la sessione è occupata o la
   pulizia ha incontrato un errore. Si può riprovare al prossimo giro.
2. **Alla riapertura di Archive.** Scorre le cartelle d'arrivo sotto le sue radici di copie, comprese quelle con soli
   file nascosti. Per ogni sessione legge `FluidShareInFiles.copiesToReview(cartella)`. Ogni pezzo espone `file`,
   `bytes`, `expectedBytes`, `position` (da zero, oppure null se ignota), `displayName` e `mimeType`. Gli ultimi due sono
   ripuliti e sono null se assenti, anche per gli indici precedenti a F8.154. L'app somma `bytes` allo spazio occupato
   dagli arrivi se ancora non conta tutti i file della cartella. Per la riga usa `displayName` quando disponibile,
   altrimenti il nome sicuro dalla scheda o «Copia da verificare». Il nome interno del pezzo resta nascosto.
3. **Alla scelta.** «Controlla e salva» verifica il contenuto col controllo dell'app. Il peso atteso, se presente,
   aiuta il controllo. L'app salva con un nome ripulito e chiama `discardCopyToReview(cartella, file)` solo dopo aver
   verificato il salvataggio. «Scarta» richiama la stessa funzione dopo la scelta esplicita. Un esito `false` richiede
   di rileggere la lista. «Salva quelli arrivati» continua a usare le sole copie complete.

Per conservare i pezzi anche quando Android libera spazio, l'app usa `copiesIn` nei suoi file privati. La cache di
sistema resta soggetta alla pulizia di Android.

### La copia passata all'app (F8.108, E-79)

Un'app che sposta le copie dell'arrivo nella sua cartella, una alla volta, poteva lasciare una copia con **due padroni**:
se il processo moriva a metà degli spostamenti e il foglio ricreato riceveva di nuovo l'intent, l'engine riprendeva come
sue le copie ancora nella cartella, che l'app stava già salvando. Ora l'app lo dice prima:

```kotlin
FluidShareInFiles.release(cartella, copie)   // sospesa, su Dispatchers.IO; anche release(cartella, file)
```

- **Cosa fa.** Toglie le voci di quelle copie dall'indice, in una scrittura atomica sola, e **non tocca i file**. Da lì
  l'engine non le riprende più, non le riscrive e non le toglie: per lui sono file dell'app. Un foglio ricreato che riceve
  di nuovo l'arrivo ne fa una copia sua (con «nome (2)» se il file dell'app è ancora nella cartella, col nome di sempre se
  l'app l'ha già spostato) oppure dice «non arrivato» se l'altra app non lo dà più. `completeCopies` non le elenca più.
- **Quando.** **Prima di spostare, e tutte insieme**: rilasciare una copia e spostarla, e poi la seguente, lascerebbe le
  altre all'engine durante lo spostamento della prima. Dopo lo spostamento il rilascio non serve più: una copia spostata
  per l'engine non c'è già.
- **Se l'app muore fra il rilascio e lo spostamento**, il file resta nella cartella com'è e non è più dell'engine:
  l'app lo ritrova (dalla sua scheda) e finisce lo spostamento. Rilasciare di nuovo non fa niente, come rilasciare un
  file che l'engine non conosce o di un'altra cartella.
- **Se l'app muore prima del rilascio**, è come prima della F8.108: le copie sono ancora dell'engine, che le riprende se
  il foglio riceve di nuovo l'intent.
- **L'esito.** Vero quando l'engine non tiene più nessuna di quelle copie come sua; falso se l'indice non si è potuto
  scrivere (un errore del disco): l'app può riprovare, o andare avanti come prima della F8.108. Una voce «verificata» il
  cui pezzo non ha ancora preso il nome non si tocca (l'app non può avere quel file).
- **Nella cache** (senza `copiesIn`) la chiusura senza salvare pulisce la sessione e conserva i pezzi da verificare
  (E-87). L'app che rilascia una copia la sposta.

**Cosa resta all'app.**
- **Il nome finale e lo spostamento** (E-71). Quando l'app sposta o rinomina una copia, per l'engine quella copia non c'è
  più (e la sua copia spostata non la tocca mai). Se dopo una morte l'intent torna all'engine, quel file si copia di nuovo
  nella cartella dell'arrivo, col suo nome, se l'altra app lo dà ancora. Se l'app non vuole un secondo arrivo di un file
  che ha già preso, non ridà l'intent: lo sa la sua scheda. F8.108 (E-79): le copie che sta per spostare le rilascia
  prima, tutte insieme (`FluidShareInFiles.release`).
- **La scelta della persona.** Dopo una morte durante «Salvo…», lo stato rifatto è di nuovo «pronto», con le copie riprese:
  che «Salva» era stato toccato lo sa solo il diario dell'app.
- **La pulizia della cartella dell'app** (`copiesIn`) conserva i pezzi da verificare se usa `dropNow` o `clean`.
- **Le sessioni di prima** (senza indice): i file non si riprendono e non si riscrivono; quelli che mancano arrivano con
  «nome (2)» accanto.

### La fine della sessione (F8.97, E-70)

`state.folder` è il percorso della cartella dell'arrivo **da subito**, alla prima composizione, prima della lettura e
della copia (la cartella la crea la copia): l'app lo può scrivere nel suo diario prima che arrivi il primo byte.

Quando l'attività si chiude **davvero** (Android cancella la sessione dell'arrivo solo con `isFinishing`, mai per una
rotazione o un cambio di tema) l'engine ferma la copia, «Riprova» o un salvataggio a metà, **aspetta che siano fermi**
(la copia cancellata toglie il suo pezzo a metà) e poi, fuori dal thread principale, chiama
`rememberFluidShareInState(…, onSessionClosed = { cartella, salvato -> … })`. Vale anche con `copiesIn`: lì l'app decide
se chiamare `FluidShareInFiles.dropNow` a copia ferma. Nella cache una sessione non salvata è già pulita quando arriva,
e restano i pezzi da verificare (E-87). La funzione lavora col `Context` dell'applicazione (l'attività non c'è più);
senza un `ViewModelStoreOwner` (una prova) non arriva.

### La cartella delle copie (F8.88, E-55)

Di serie le copie private stanno in `cacheDir/fluid-share-in/<arrivo>/`, come prima: Android può svuotare la cache
quando la memoria è quasi piena, **anche prima di «Salva»**. Un'app che le vuole al sicuro passa una cartella sua:

```kotlin
val copie = File(applicationContext.filesDir, "arrivi")          // nei file privati: Android non la svuota
val state = rememberFluidShareInState(intent, policy, copiesIn = copie)
```

Ogni arrivo ha la sua cartella dentro `copie` (`state.folder`), con le stesse regole della cache (dopo una rotazione la
stessa cartella). **Chi pulisce quella cartella lo decide l'app**: l'engine non la svuota mai da sé, nemmeno quando
l'attività si chiude senza salvare (E-59 vale solo per la cache). La pulizia con la cartella:
`FluidShareInFiles.clean(copie, olderThanMillis = 30 * GIORNO)`, fuori dal thread principale, quando l'app vuole
(all'avvio, in un lavoro periodico). `FluidShareInFiles.newSession(copie)` crea una cartella d'arrivo a mano, per chi usa
`FluidShareIn.copy` senza lo stato.

## Il foglio: `FluidShareInSheet`

In cima «Annulla», il titolo (il nome dell'app) e «Salva», come la Share Extension; sotto l'anteprima (il testo, il link
col dominio, i file con il loro stato), la riga di stato («Copio 2 di 3…», «Non arrivati: video.mp4 (troppo grande)»),
la barra dell'avanzamento, e le destinazioni (la prima, o quella della scorciatoia). «Salva» chiama `onSave` (il
salvataggio dell'app, sospeso): «Salvo…», la spunta, poi `onClose`. Un errore lascia il foglio aperto con «Non si è
salvato». **Mentre salva, niente chiude il foglio**: «Annulla» è spento, il velo e il dito non lo chiudono (il foglio
torna su), perché l'attività che si chiude cancellerebbe il salvataggio a metà senza dirlo (R2). Anche **Indietro**:
mentre salva lo prende il foglio e non fa niente (R4); prima e fuori dal salvataggio (in lettura, in copia, «pronto»,
«niente») lo prende il foglio e si chiude come con «Annulla», **passando da `onClose`** (F8.97, E-70: prima lo prendeva
Android e l'attività si chiudeva senza che l'app lo sapesse). A salvataggio finito, o mentre il foglio si sta già
chiudendo, Indietro torna ad Android come sempre. La destinazione scelta si salva per chiave e resta dopo una rotazione.

**La destinazione (R39 · E-165).** Usa un ID stabile e unico per ogni cartella: con due ID uguali vale la prima. Finché nessuno ha scelto, il foglio segue
`initialDestination` o la prima proposta disponibile. Una scelta a mano o restituita da «Scegli…» vale per ID anche
se cambiano l'ordine, le altre cartelle o la proposta iniziale. «Salva» aspetta la risposta. Annullare conserva
la spunta precedente. Una cartella esterna appare una volta sola. Se una cartella scelta sparisce, il foglio spiega
il motivo e disattiva «Salva» fino a una nuova scelta; lo stesso se sparisce la `initialDestination` già mostrata con la
spunta (una proposta mai comparsa nell'elenco non conta: vale la prima). Un elenco **vuoto** può essere solo in arrivo,
per esempio quando l'app lo ricarica o dopo una rotazione: la scelta aspetta, «Salva» resta spento, e il foglio dice che
la cartella non c'è solo se l'elenco resta vuoto per un secondo. `onSave` riceve la destinazione con la spunta.

**Durante la copia (R39 · E-164, E-172).** La riga «Copio…» con la barra e il campo «Nome» del file singolo
si dividono lo stesso spazio. Anche con più file lo spazio della barra resta a copia finita. Con le stesse
destinazioni il dito ritrova la stessa riga. Un errore che aggiunge un messaggio o «Riprova» richiede spazio
proprio. Quando ci sono altre righe, il bordo inferiore sfuma: è il contenuto che svanisce nel materiale del foglio, non
un colore dipinto sopra, quindi non c'è una fascia in nessun tema. In fondo la sfumatura sparisce e resta spazio
sotto «Scegli…», sopra la barra dei gesti.

**Più file (R39 · E-163).** Le anteprime si dividono la larghezza se ciascuna ha almeno 180 dp a testo normale.
Con i caratteri ingranditi la misura cresce. Quando serve scorrere in orizzontale, il bordo verso gli altri file
sfuma. Ogni anteprima mostra il nome anche su più righe, la misura se nota e lo stato. TalkBack li legge insieme.

**Una ricreazione non interrompe il lavoro** (R5, Sol W4 3). Dentro un'attività `rememberFluidShareInState` tiene lo
stato, la copia e il salvataggio in una sessione dell'arrivo che sopravvive alla ricreazione (un `ViewModel` con la
chiave della cartella dell'arrivo). Una rotazione, il tema o la lingua che cambiano in un'app che lascia ad Android la
ricreazione (senza `configChanges`) non cancellano più «Salvo…» a metà: l'`onSave` dell'app arriva in fondo **una volta
sola**, il foglio rifatto dice «Salvo…», poi la spunta (l'aptica non si ripete), poi `onClose`. Anche la copia non
riparte: il foglio nuovo trova i file già copiati. Prima il salvataggio viveva nello scope della composizione: la
ricreazione lo cancellava, il foglio ripartiva da «Leggo…» e lasciava salvare di nuovo una cosa salvata in parte.
- **`onSave` lavora col `Context` dell'applicazione**: può finire dopo che l'attività che l'ha chiamato è stata rifatta
  (la galleria: `ArrivalsStore.save(applicationContext, …)`). La spunta e `onClose` li fa il foglio nuovo.
- **Chiudere davvero l'attività** (dalle recenti) cancella la sessione e un salvataggio a metà, come prima; il processo
  ucciso anche. Nella galleria l'attività che riceve dichiara `configChanges` e non si ricrea girando lo schermo.
- Senza un `ViewModelStoreOwner` (una prova, un'anteprima) il lavoro resta nella composizione, come prima.

- **Vetro fermo.** Il foglio vive nella finestra trasparente di un'attività sopra un'altra app: lì il vetro non può
  piegare ciò che sta sotto, perché l'altra app non si cattura. Il foglio è il materiale del modale dell'engine sopra il
  velo dei fogli (23%, 31% sullo scuro), e dietro la finestra Android sfoca l'altra app (`FLAG_BLUR_BEHIND`, 24 dp) dove
  può (Android 12 e oltre, sfocatura fra finestre accesa). Dalla R39 (E-161) il riempimento copre il 95% anche
  quando Android dichiara la sfocatura attiva, perché questa indicazione da sola non garantisce che le lettere
  dietro siano sfocate. A sfocatura spenta copre il 97%. Il foglio segue il cambio anche a finestra aperta.
- **Sotto il bordo.** Il foglio continua 48 dp sotto il bordo dello schermo, come i fogli dell'engine: il bordo in basso
  del vetro, che campiona oltre se stesso, resta fuori vista, e la barra di navigazione sta dentro il materiale. Il
  contenuto resta sopra la barra coi suoi margini.
- **La barra di navigazione trasparente.** Come nella finestra principale delle app dell'engine: niente velo di contrasto
  (su una barra chiara Android stende un bianco al 90% sotto la maniglia dei gesti, sul tablet il 25 novembre una fascia
  sopra il foglio). Lo spengono il tema `Theme.FluidShareIn` (`enforceNavigationBarContrast`) e
  `FluidShareInWindow.install`, che costruisce la decorazione della finestra prima di spegnerlo: costruita dopo, da
  `setContent`, la rileggerebbe dal tema. Con un tema dell'app, chiama `install` prima di `setContent` e basta.
- **Il movimento.** Sale dal basso con la molla dei fogli (`FluidMotion.PopoverOpenY`) e scende con una molla critica; il
  dito lo porta giù e lo chiude oltre 110 dp o con un colpo oltre 900 dp/s, come `FluidGlassSheet`. Con «Riduci
  movimento» è fermo al suo posto dal primo fotogramma.
- **Accessibilità.** Il foglio ha il nome del pannello (il titolo); la riga di stato è una regione viva per TalkBack; i
  file hanno il loro nome.
- Lo stato e le anteprime li cambia l'app (la copia che avanza, il salvataggio): entrano sfocati. Le destinazioni le
  sceglie il dito.

### Il nome, «Scegli…» e «Riprova» (F8.88, E-54, E-56)

Tre aggiunte di Pampa Archive, **spente di serie**: senza i parametri nuovi il foglio è quello di prima, nodo per nodo.

- **`editableName = true`** · quando arriva **un file solo** (e la sua copia c'è), sotto l'anteprima compare il campo
  «Nome» (`FluidTextField`, tag `FluidShareInTags.Name`). L'**estensione è protetta**: si scrive solo il nome,
  l'estensione si vede dopo, in grigio, e il cursore non ci entra (una `VisualTransformation`; l'estensione è quella vera,
  la regola del titolo dei visori: niente punto in testa, al più dieci caratteri, niente spazi). Il nome scritto si
  ripulisce come quello delle copie (`/ \ : * ? " < > |` diventano `_`, niente punti o spazi ai bordi) e sta nei 255 byte.
  Vuoto, «Salva» è spento. **F8.97 (E-71): la copia privata non si rinomina più.** L'app riceve il nome scritto come
  **nome finale**, `content.nameOf(file)` (la mappa `content.names`), e mette il file al suo posto con quel nome; una
  rinomina, se le serve, la fa lei dopo aver scritto la sua scheda. Prima l'engine rinominava la copia prima di `onSave`:
  un processo morto in mezzo lasciava una copia col nome nuovo che l'app non conosceva. **Cambia per chi usa già
  `editableName`**: `content.files[0].name` è ora il nome della copia, non quello scritto; si usa `nameOf`. Il testo scritto sta nello stato
  dell'arrivo (resta dopo una ricreazione). Con la tastiera aperta il foglio sale sopra di lei (`WindowInsets.ime`).
- **`onChooseDestination = { … }`** · in fondo alle destinazioni la riga «Scegli…» (icona cartella, tag
  `FluidShareInTags.Choose`). Al tocco il foglio chiama la funzione **sospesa** dell'app, che apre la sua scelta della
  cartella (il foglio delle cartelle di Archive) e **restituisce** la cartella scelta come `FluidShareInDestination`, o
  `null` per «annullato». La cartella scelta compare fra le destinazioni, scelta (se l'app non l'ha già nella lista); il
  dito può ancora tornare su un'altra. **«Salva» parte solo dopo**: con `destinations` vuota resta spento finché non si
  sceglie. Una scelta alla volta; mentre salva, niente. Un errore della scelta vale «annullato». La scelta sta nello stato
  dell'arrivo (resta dopo una ricreazione); se l'attività si ricrea mentre la scelta dell'app è aperta, la funzione si
  cancella e si tocca di nuovo «Scegli…».
- **`showRetry = true`** · sotto la riga di stato il tasto «Riprova» quando ci sono file scartati con «non si legge»
  (`state.retryable`). Ricopia nella cartella dell'arrivo, con l'avanzamento («Copio 1 di 1…»), finché il permesso
  dell'altra app vale (di solito: finché l'attività che ha ricevuto è aperta), e lavora nella sessione dell'arrivo come la
  copia e il salvataggio. Un file che arriva entra in `content`; uno che ancora non risponde resta da riprovare; uno il
  cui **permesso non c'è più** non si riprova più e la riga di stato lo dice: «Non arrivati: foto.jpg (permesso scaduto,
  condividilo di nuovo)».

- **`actions = listOf(FluidShareInAction(…))`** (R38 · E-112) · azioni aggiuntive mostrate sotto il gruppo delle destinazioni (tag `FluidShareInTags.action(id)`), per esempio «Converti…» in Pampa Archive. Ogni azione riceve il `FluidShareInContent` completo (con le copie già al sicuro e `nameOf(file)`), gira nello scope della sessione impostando `FluidShareInPhase.Saving` — bloccando chiusura, Back, velo e trascinamento esattamente come «Salva» — e chiude con la spunta a lavoro concluso oppure torna `Ready` con l'avviso di errore se lancia. La firma precedente di `FluidShareInSheet` resta nel bytecode come `@Deprecated(level = HIDDEN)`.

**«Riprova» senza il foglio** (E-56). `state.retry(context)` (sospesa) dà un `FluidShareInRetry`: `copies` la lista
intera dopo il tentativo, `retried` i file riprovati, ciascuno con un `FluidShareInRetryOutcome`: `Copied`,
`PermissionGone` (una `SecurityException`: l'altra app ha tolto il permesso o l'attività che lo aveva si è chiusa; solo
una condivisione nuova lo riporta), `StillUnreadable` (l'altra app non risponde: si può riprovare), `NotAccepted` (letto,
ma la politica lo ferma: il peso vero oltre il tetto, o lo spazio). **Non lancia** per un file che non si legge. Fuori
dalle fasi `Ready` e `Nothing` (mentre legge, copia o salva) non fa niente e dà un esito vuoto (`nothingToRetry`). Senza
lo stato: `FluidShareIn.retry(context, copie, policy, cartella)` con le copie di `FluidShareIn.copy`. Gli altri motivi
(tipo, numero, peso dichiarato, Uri insicuro o senza permesso) non cambiano riprovando e restano.

## Nel manifest dell'app

```xml
<activity android:name=".RiceviActivity" android:exported="true" android:theme="@style/Theme.FluidShareIn"
    android:excludeFromRecents="true" android:taskAffinity="">
  <intent-filter>
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="text/plain" />
    <data android:mimeType="image/*" />
  </intent-filter>
  <intent-filter>
    <action android:name="android.intent.action.SEND_MULTIPLE" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="image/*" />
  </intent-filter>
</activity>
```

e, per le scorciatoie, `res/xml/shortcuts.xml` con `<share-target android:targetClass="…RiceviActivity">` (gli stessi
tipi, la `category` passata a `FluidShareInShortcuts.publish`) e il meta-data `android.app.shortcuts` sull'attività di
lancio. L'ordine dei suggerimenti lo decide Android, non l'app.

## Per Pampa Archive (F8.88, F8.97, F8.100, F8.108)

```kotlin
class SalvaNellArchivio : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    FluidShareInWindow.install(this)
    setContent {
      ArchiveTheme {
        // E-55 · Le copie private nei file privati, tenute 30 giorni se non si salvano (D-60): la pulizia è dell'app.
        val copie = remember { File(applicationContext.filesDir, "arrivi") }
        LaunchedEffect(copie) { withContext(Dispatchers.IO) { FluidShareInFiles.clean(copie, olderThanMillis = 30L * 24 * 60 * 60 * 1000) } }
        // E-69 · 512 MB sempre liberi. E-70 · La fine vera della sessione, a copia ferma: il diario decide se tenerla.
        val app = applicationContext
        // E-74 · Le copie complete della sessione le dice l'engine (niente pezzi a metà, l'indice coi pesi verificati).
        val state = rememberFluidShareInState(intent, archivePolicy.copy(minFreeBytes = 512L * 1024 * 1024), copiesIn = copie,
          onSessionClosed = { cartella, salvato -> diario.sessioneChiusa(app, cartella, salvato, FluidShareInFiles.completeCopies(cartella)) })
        // E-70 · Il percorso c'è già alla prima composizione: il diario lo annota prima della copia.
        LaunchedEffect(state) { state.folder?.let { diario.annota(app, it) } }

        // E-54 · «Scegli…»: il foglio delle cartelle dell'archivio, prima di «Salva».
        var scelta by remember { mutableStateOf<CompletableDeferred<FluidShareInDestination?>?>(null) }
        scelta?.let { attesa ->
          ArchiveFolderPicker(
            onPick = { cartella -> attesa.complete(FluidShareInDestination(cartella.id, cartella.name, cartella.path)); scelta = null },
            onDismiss = { attesa.complete(null); scelta = null },
          )
        }

        FluidShareInSheet(
          state = state,
          destinations = ultimeEPreferite,                 // l'ultima usata in cima, i preferiti, i server di casa
          // E-71 · Il nome finale è contenuto.nameOf(file): la copia resta col suo nome finché l'archivio non ha la scheda.
          // E-79 · Dentro `salva`: la scheda, poi FluidShareInFiles.release(state.folder!!, contenuto.files), poi gli spostamenti.
          onSave = { dove, contenuto -> archivio.salva(applicationContext, dove, contenuto) },   // D-59: chiede se il nome c'è già
          onClose = { finish() },
          title = "Pampa Archive",
          editableName = true,                             // E-54 · il nome per un file solo, l'estensione resta
          onChooseDestination = { CompletableDeferred<FluidShareInDestination?>().also { scelta = it }.await() },
          showRetry = true,                                // E-56 · «Riprova» per i file non arrivati
        )
      }
    }
  }
}
```

Chi non cambia niente ha il foglio di prima: le copie nella cache, niente campo del nome, niente «Scegli…», niente
«Riprova». Cambiano per tutti solo le regole di sicurezza e di copia (E-57, E-58, E-59, qui sopra) e la sessione nella
cache tolta quando l'attività si chiude senza salvare.

**Cosa può togliere Archive con E-74** (le protezioni di F3.4b; la scelta e la revisione sono di Archive). Le quattro
nascono da una causa sola: l'engine che, dopo una morte, ricopiava nella stessa cartella troncando o cancellando le copie
che l'arrivo aspettava. Questa causa non c'è più.
- **Y1 (a), il rinomina della sessione in `.pa-<tentativo>`**: serviva a mettere le copie fuori dalla portata della
  ricopia. Ora la ricopia non le tocca: possono restare nella cartella dell'arrivo fino allo spostamento con la scheda.
- **X3, `riparato=1`**: serviva perché, dopo il rinomina, il vecchio percorso poteva ripopolarsi con una ricopia che uno
  scarto ripreso cancellava. Senza rinomina non c'è un vecchio percorso, e una ricopia non riscrive mai una copia completa.
  (Uno scarto che toglie la cartella dell'arrivo mentre lì gira una ricopia dell'engine resta un caso di Archive: la
  ricopia gira solo se l'intent torna all'engine.)
- **X6, l'identità del foglio nella prima scheda**: chiudeva la finestra fra la scheda e il rinomina, in cui un foglio
  rifatto da uno stato salvato prima di «Salva» ricopiava nella stessa cartella. Ora quel foglio riprende le copie
  complete dall'indice, senza interrogare l'altra app; senza rinomina, la finestra non c'è.
- **W1, il «non so» di una scheda illeggibile**: tratteneva l'intent per non dare all'engine una cartella con delle copie
  attese. Ridarlo non le tocca più.
- **Y1 (b), l'intent trattenuto**: non serve più a non perdere file. Resta una scelta di come si vede l'arrivo: ridato
  l'intent, il foglio rifatto è di nuovo «pronto» con le copie riprese, e ricopia (se l'altra app li dà ancora) i file che
  Archive ha già spostato con la scheda. Se Archive preferisce mostrare «Salvataggio non finito», lo tiene.
- **Il record prima di «Salva»** (il controllo di Sol sull'adozione della R25): per le copie dell'engine non serve più,
  perché una morte prima della scheda le lascia intere e l'attività rifatta le riprende. Per la scelta della persona (aveva
  toccato «Salva») resta del diario.
- Per sapere, senza leggere le impronte, quali copie dell'engine sono complete: `FluidShareInFiles.completeCopies(cartella)`.

**La ricetta di E-79** (F8.108), dentro il salvataggio di Archive:
1. **la scheda**, che nomina le copie da spostare (lo stato «sposto»);
2. **`FluidShareInFiles.release(cartella, copie)`**, tutte le copie del salvataggio insieme, prima di spostarne una;
3. **gli spostamenti**, uno alla volta, e la scheda finita.

Dopo una morte:
- fra 1 e 2: la scheda c'è, le copie sono ancora dell'engine. Con la scheda leggibile Archive rilascia (di nuovo non fa
  niente) e finisce gli spostamenti; con la scheda illeggibile, se ridà l'intent, il foglio riprende le copie come prima
  della F8.108 (la sola finestra rimasta: una scrittura della scheda e una dell'indice);
- fra 2 e 3 (o a metà degli spostamenti): le copie ancora nella cartella sono di Archive, che finisce gli spostamenti. Se
  ridà l'intent, il foglio non le riprende: copia i file per conto suo («nome (2)» accanto a quelli di Archive) o dice «non
  arrivato».

L'ordine contrario (prima il rilascio, poi la scheda) lascerebbe, a una morte nel mezzo, delle copie che nessuno tiene:
non più dell'engine, non ancora nominate da una scheda.

**Cosa cambia per Archive con E-79 ed E-80** (la scelta e la revisione restano di Archive):
- **E-80 ed E-87**: il pezzo verificato si riprende da solo. Per quello incerto, Archive usa `FluidShareInFiles.dropNow`
  alla chiusura e mostra le azioni «Controlla e salva» e «Scarta» come descritto in «Le copie da verificare».
- **E-79** toglie il caso «scritto e accettato» dell'adozione della R28: una copia non ancora spostata che il foglio
  vivo **riprendeva** (la stessa copia per l'arrivo interrotto e per il foglio) non c'è più, se la copia è rilasciata
  prima. Una copia nuova del foglio vivo ha un nome suo («nome (2)») finché il file di Archive è nella cartella; dopo lo
  spostamento può riavere il nome di prima, quindi la regola dello scarto che non nomina la copia dei file già spostati
  (`ShareInbox.heldIn`) serve ancora. L'identità del foglio e l'intent trattenuto restano per ricordare «Salva».

## Verifica

`sample/src/testDebug/…/novita/F8p10ShareInTest.kt`, Robolectric con un `ContentProvider` finto «altra app»: un file
col nome e il peso, copiato fuori dal thread principale con l'avanzamento; tanti file con uno negato
(`SecurityException`) che non ferma gli altri; testo selezionato, link col titolo, testo, «apri con»; i motivi del rifiuto
(azione sconosciuta, vuoto, `file://`, Uri dell'app stessa salvo fidato); il file dichiarato enorme mai aperto e quello
bugiardo fermato al tetto senza resti; tipi e numero dalla politica; il foglio col dito vero (la destinazione e «Salva»,
i file arrivati al salvataggio, lo stato per TalkBack, il trascinamento che lo chiude) e «Riduci movimento». Dopo la
review R2: un provider che lancia `IllegalStateException` perde solo il suo file; un `file://` fra tre arrivi resta nella
lista come `UnsafeUri` e non si apre; un oggetto che non è un Uri in `EXTRA_STREAM` non fa cadere niente; un provider
dell'app con un'autorità senza il nome del pacchetto è dell'app; durante il salvataggio né «Annulla» né il dito chiudono
il foglio; dopo una rotazione (`StateRestorationTester`) la destinazione resta e la copia non apre una cartella nuova.
Dopo la review R4: `sample/…/r4/R4MuseP3UiTest` preme Indietro durante il salvataggio (non arriva all'attività, il
salvataggio finisce e il foglio si chiude da sé), poi a salvataggio finito (arriva all'attività). Dopo la review R5:
`sample/…/r5/R5c2RecreateTest` ricrea l'attività durante «Salvo…» (il salvataggio non si cancella, il foglio nuovo dice
«Salvo…», finisce una volta sola e si chiude).
Le regole pure (tipi, link, nomi) sulla JVM in `engine-share-in/src/test`.
F8.88 (Pampa Archive E-54…E-59): `engine-share-in/src/test/…/F8p88ShareInModelTest` (Robolectric, un provider finto
che non risponde o ha perso il permesso: la cartella delle copie di serie e dell'app, la pulizia che decide l'app,
«Riprova» che riporta un file, il permesso scaduto come esito senza eccezioni, i tetti che contano i file già arrivati,
«Riprova» fermo mentre salva; il nome diviso prima dell'estensione, ripulito, la copia rinominata anche nelle sole
maiuscole, l'estensione mostrata fuori dal testo) e `F8p88ShareInSafetyTest` (l'Uri senza concessione mai interrogato né
aperto, la concessione nel `ClipData` e nel «apri con», fra tanti solo i concessi, l'UID noto controllato su di lui,
l'autorità con `10@` e il proprietario vero; il flusso più corto del dichiarato, l'errore del descrittore, i nomi nei
255 byte; lo spazio che manca prima e durante, `ENOSPC`, la sessione nella cache tolta alla chiusura senza salvare e non
quella salvata né quella dell'app). Nella galleria `sample/…/novita/F8p88ShareInSheetTest` col dito vero: di serie
niente di nuovo, il nome cambiato con l'estensione e «Salva» spento a nome vuoto, «Scegli…» prima di «Salva» (annullato
e scelto) e la cartella che entra nella lista, `copiesIn` nei file privati, «Riprova» che riporta un file e il permesso
scaduto detto dalla riga di stato. `F8p10ShareInTest` ora costruisce le condivisioni con la concessione esplicita, come
`startActivity`.
F8.97 (Pampa Archive E-69…E-72), in `engine-share-in/src/test`, Robolectric col foglio vero: `F8p97ShareInDefectsTest`
(cade sulla base `base-r24i`: Indietro in «pronto» passa da `onClose` e un secondo Indietro torna ad Android; il percorso
della sessione c'è alla prima composizione; con `editableName` la copia arriva a `onSave` col suo nome; la riga «Non
arrivati» e il nome della copia senza caratteri di controllo o di direzione) e `F8p97ShareInTest` (lo spazio vero come
minimo, il margine della politica, `ENOSPC` alla creazione e `EDQUOT` alla chiusura senza resti; `onSessionClosed` dopo
la copia ferma, con la cartella dell'app e nella cache, e quando l'attività si chiude davvero; il nome finale in `names`).
F8.100 (Pampa Archive E-74, E-75), in `engine-share-in/src/test`, Robolectric con un'«altra app» finta che dopo il primo
tentativo dà flussi troncati, rifiuta l'apertura o non risponde: `F8p100ShareInDefectsTest` (cade sulla base
`base-r26j`: partendo da una cartella con le copie complete, un flusso troncato, un'apertura rifiutata, una morte in ogni
punto della pubblicazione con il disco rimesso com'era e lo stato rifatto, due tentativi in fila con «Annulla» nel
mezzo, un tentativo insieme a un altro che finisce troncato, i pezzi a metà lasciati da una morte, l'indice «in
pubblicazione» col pezzo o con la rinomina fatta, un pezzo non intero, un file che l'engine non ha scritto, un indice che
non si legge, la chiusura definitiva durante una ricopia, la copia spostata dall'app, lo stato ripristinato con
`StateRestorationTester` in un processo nuovo; zero da `getAllocatableBytes`, il margine a fine copia per un file piccolo
di peso ignoto e dopo l'ultimo controllo) e `F8p100ShareInTest` (`completeCopies`, due tentativi che finiscono tutti e due
con una copia sola, il formato dell'indice). F8.108 rende la prova delle morti capace di vedere i pezzi nascosti: un
contenuto intero alla morte non deve sparire, nemmeno da un pezzo.
F8.108 (Pampa Archive E-79, E-80), in `engine-share-in/src/test`: `F8p108ShareInDefectsTest` (cade sulla base
`base-r29i`: la morte in ogni punto dalla fine della scrittura del primo file in poi, col permesso scaduto, guardando
anche i pezzi nascosti: nessun contenuto intero si perde, dalla voce verificata la copia si riprende senza riaprire
l'altra app, prima il pezzo incerto resta anche dopo un secondo tentativo, e al permesso tornato tutto arriva senza pezzi;
un pezzo intero che l'indice non nomina non si cancella; le copie rilasciate all'app, per riflessione, non si riprendono)
e `F8p108ShareInTest` (la voce «si scrive» prima del primo byte; il pezzo verificato ripreso senza l'altra app; quello
con l'impronta che non combacia tenuto e mai pubblicato; il pezzo a metà tolto e quello incerto tenuto; il formato 2 e la
lettura dell'indice della R28; un tentativo andato male, col pezzo che non si chiude o la voce che non si scrive, che
lascia la cartella vuota come prima; `release` che non tocca i file, ripetuto, estraneo, con l'indice che non si legge, la copia
rilasciata e spostata che torna col suo nome, la voce verificata non ancora rinominata lasciata stare).
R39 (E-157), in `engine-share-in/src/test`: `R39E157RefusedNamesTest` (un `file://`, più Uri tutti rifiutati, un provider esterno senza concessione che **non viene mai interrogato** — un provider finto che conta ogni chiamata —, un «apri con» rifiutato; nomi ripuliti da controlli, cambi di direzione e percorsi, tetto dei 255 byte e dei 20 nomi, nome mancante, firme di prima del costruttore). R38 (E-112, M-149), in `engine-share-in/src/test`: `R38E112ShareInActionsTest` (azioni sotto le destinazioni che ricevono `FluidShareInContent` con `nameOf`, blocco `Saving` su Annulla/Back/scrim, ripristino su errore, firma JVM della R37 preservata come `@Deprecated(HIDDEN)`) e `R38M149ShareInSafetyTest` (`file://` e provider stesso pacchetto in lista mista marcati `refused = true` e `notGranted = true`, `FluidShareIn.isUnsafeUri`/`fluidUnsafeUri`, `EXTRA_TEXT`/`EXTRA_SUBJECT`/`EXTRA_PROCESS_TEXT` sicuri con `BadParcelableException` e tipi errati, tetti `MaxTextChars`/`MaxSubjectChars`/`MaxUrlChars` senza spezzare surrogate UTF-16).
