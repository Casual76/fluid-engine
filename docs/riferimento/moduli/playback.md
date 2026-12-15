<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/playback.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-playback

**La riproduzione di sistema** (F8.13, idea `riproduzione-di-sistema`): tutto quello che serve perché un audio continui bene
fuori dall'app, scritto una volta. Un servizio di riproduzione (il `MediaSessionService` di Media3 con un ExoPlayer) con la
**sessione** che Android, l'orologio e l'auto capiscono; i **comandi nella notifica e sulla schermata di blocco**, con meno e
più 15 secondi; la **pausa quando la cuffia si stacca** o arriva una chiamata; la **velocità**; il **salto dei silenzi**; il
**timer di spegnimento**; la **coda ricordata** dopo un riavvio (e la ripresa dai tasti delle cuffie); e lo **stato per
Compose**, che è anche la `FluidMediaSession` del visore audio e dell'onda di engine-ui. Pacchetto
`dev.antigravity.fluidengine.playback`. **Opt-in**.

**Apple.** «In riproduzione» (`MPNowPlayingInfoCenter`, `MPRemoteCommandCenter`) e `AVAudioSession`; i salti di 15 secondi
e «Salta silenzi» di Memo Vocali (guida dell'iPhone, «Play it back», iOS 26).

**Chi lo usa.** Pampa Notes (le lezioni, i memo), Fluidify (la musica), Pampa Sounds, MyCloud Gallery (l'audio di un video a
schermo spento), PampAI (le risposte lette). L'app dà **cosa suonare** (`FluidPlaybackItem`: l'indirizzo, il titolo, il
sottotitolo, la copertina) e la versione di Media3.

Catalogo delle firme: [`../api/playback.md`](../api/playback.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il controllo in una pagina | `val player = rememberFluidPlaybackController()` (null per un attimo, mentre si collega) |
| suonare una lezione, o una coda | `player.setItems(listOf(FluidPlaybackItem(id, uri, title, subtitle)), play = true)` |
| aprirla al punto giusto senza suonare | `player.setItems(items, startPositionMillis = …, play = false)` |
| play, pausa, salto, meno e più 15 s | `player.play()`, `pause()`, `seekTo(ms)`, `skipBy(-15_000L)` |
| chiudere l'ascolto (via la notifica, l'app si può chiudere) | `player.stop()` (F8.60); la coda e il punto restano, `play()` riprende |
| sapere se un elemento è quello che suona, in composizione | `player.isCurrent(id)` o `player.currentId` (stati di Compose dalla F8.60) |
| il controllo vero nelle prove dell'app, sopra un `Player` suo | `FluidPlaybackController.forTesting(player)` (F8.60, `@VisibleForTesting`; già attaccato, da chiudere con `close()`) |
| la velocità | `player.changePlaybackSpeed(1.5f)`; si legge da `player.playbackSpeed` |
| salta i silenzi | `player.changeSkipSilence(true)`; si legge da `player.skipSilence` |
| il timer | `player.setSleepTimer(15)`, `player.sleepAtEndOfItem()`, `player.cancelSleepTimer()`; `player.sleepAtMillis` |
| l'onda o il visore audio sullo stesso stato | passare `player` dove si chiede una `FluidMediaSession` (`FluidAudioWaveform`, `FluidAudioTimeline`, `FluidViewerContent.Media`) |
| altri salti, la musica invece del parlato | `FluidPlayback.configure(FluidPlaybackConfig(speech = false, skipForwardMillis = 30_000L))` in `Application.onCreate` |
| cosa apre il tocco sulla notifica | `FluidPlaybackConfig(sessionActivity = { context -> … })` (di serie l'attività di avvio dell'app) |
| le licenze | `fluidLicensesSection(licences = FluidEngineLicenses + FluidPlaybackLicenses)` |

## Come funziona

**Il servizio** (`FluidPlaybackService`) è nel manifesto del modulo, esportato, col tipo `mediaPlayback` e i suoi permessi; il
ricevitore dei tasti delle cuffie (`MediaButtonReceiver` di Media3) anche. L'app non dichiara niente. Lo avvia il controllo
collegandosi (`FluidPlaybackController.connect`), e da lì Media3 lo porta in primo piano mentre suona, con la notifica
(canale «In riproduzione»).

**Quando esce dal primo piano** (F8.60, la richiesta E-41 di Pampa Archive). Un servizio in primo piano tiene vivo il
processo: finché c'è, il sistema non chiude l'app (nemmeno `am kill`) e la notifica non si toglie col dito.

| quando | cosa fa il servizio |
|---|---|
| suona, o carica | in primo piano con la notifica (decide Media3) |
| **in pausa** | come decide Media3: dalla 1.6 resta in primo piano fino a 10 minuti (`DEFAULT_FOREGROUND_SERVICE_TIMEOUT_MS`), perché Play nella notifica o sulle cuffie riprenda anche con l'app in secondo piano (da Android 12 un servizio fuori dal primo piano non ci torna da solo); con la 1.5.1 esce subito e la notifica resta, da togliere col dito |
| **coda finita** (l'ultimo elemento in fondo) | esce **subito** dal primo piano, toglie la notifica e si ferma (`stopSelf`) |
| **Stop** (`player.stop()`, il tasto Stop delle cuffie o dell'auto) | lo stesso: subito fuori, senza notifica, fermo |
| un errore del lettore | come decide Media3: la notifica col messaggio |

Prima, a coda finita e dopo Stop, restava in primo piano per i 10 minuti di serie di Media3. La coda e il punto restano
ricordati in tutti i casi: Play nell'app (o dalle cuffie, con la ripresa di sistema) riparte da lì, e Media3 rimette il
servizio in primo piano.

**Un avvio tardivo di Media3 dopo Stop (R39 · E-159, confermata sul Tab S9 da Pampa Archive).** Con la 1.11.1 il gestore delle
notifiche di Media3 può richiamare `startForegroundService` con il proprio intento **dopo** lo `stopSelf()` di sopra. Nel
`PlaybackSystemDeviceTest` di Archive, dopo Stop e dopo il cestino, la musica si fermava e le notifiche sparivano, ma il
servizio restava avviato senza clienti (`startRequested=true`, `primo piano=false`, `collegamenti=0`, `notifiche: []`) fino al
`stopService` della prova; e su Android 12+ una `startForegroundService` che non vede un `startForeground` in pochi secondi
chiude l'app con `ForegroundServiceDidNotStartInTimeException`. Ora `FluidPlaybackService.onStartCommand`, **con l'ascolto
già chiuso** e **solo** per l'intento che il gestore delle notifiche manda a sé (esplicito verso la classe del servizio, anche
quella di un'app che lo estende; **senza azione e senza dato**), ferma il servizio come fa `MediaSessionService.stopSelfSafely()`
della 1.11.1 (privato, quindi rifatto qui): entra in primo piano con una notifica muta di tipo `mediaPlayback` (numero 20938,
quello di Media3; sul canale `default_channel_id`, creato se manca), ne esce togliendola, e chiama `stopSelf(startId)`, che
non ferma se nel frattempo è arrivato un altro avvio. **Mai** per `ACTION_MEDIA_BUTTON`, per i tasti della notifica o per le
azioni personalizzate (hanno un'azione), né se il lettore è ripartito (anche un attimo prima che il servizio se ne accorga):
quelli li gestisce Media3. La coda e il punto restano ricordati: Play riparte da lì. Con la 1.5.1 l'intento è lo stesso,
senza l'uid dell'istanza che la 1.11.1 aggiunge, e vale lo stesso. Prova: `R39E159LateStartStopTest` (con l'intento vero del
gestore di Media3).

Come lo fa: con l'ascolto chiuso, al **controllo della notifica** di Media3 (quello con cui Media3 legge il lettore per la
notifica e per il primo piano, `MediaSession.mediaNotificationControllerInfo`) il servizio toglie `COMMAND_GET_TIMELINE` e
`COMMAND_GET_CURRENT_MEDIA_ITEM` (`setAvailableCommands`). Media3 vede la coda vuota, toglie la notifica ed esce dal primo
piano da sé: è la strada della sua guida («per togliere subito la notifica, svuotare la coda»), senza svuotarla davvero.
L'interfaccia, il sistema e la coda ricordata vedono tutto come prima. Quando il lettore torna a caricare o a suonare la
coda torna visibile. Le API sono le stesse dalla 1.5.1 alla 1.11.1. Due strade che non bastano: sovrascrivere
`onUpdateNotification` (dalla 1.6 Media3 ricorda per sempre che il metodo di serie è stato chiamato, e pubblica comunque) e
`setForegroundServiceTimeoutMs` (non ferma un'attesa già partita con una pausa, e varrebbe anche per la pausa).

**La sessione.** L'ExoPlayer ha gli attributi audio del parlato (o della musica) e **gestisce il fuoco audio**: una chiamata
o un'altra app che suona lo mettono in pausa; il parlato si ferma invece di abbassarsi. Con `setHandleAudioBecomingNoisy` la
cuffia che si stacca mette in pausa. I salti del lettore sono di 15 s (`FluidPlaybackConfig`), e la sessione mette ai lati di
Play i due tasti di Media3 (meno e più 15, coi posti `SLOT_BACK` e `SLOT_FORWARD`): li mostrano la notifica e la schermata di
blocco. Due comandi dell'engine passano dalla sessione: il **timer** (fra tot minuti, o a fine elemento con
`pauseAtEndOfMediaItems`) e il **salto dei silenzi** (lo `skipSilenceEnabled` di ExoPlayer: il file non si tocca). Il loro
stato sta negli **extra della sessione**, quindi lo vede ogni controllo collegato.

**Play in fondo all'elemento** (R36, PN-01a). Un elemento fermo alla fine (il timer a fine elemento, la coda ricordata) a
`play()` passa al **successivo che dice il lettore**: `seekToNextMediaItem` se il lettore lo offre, se no il salto con
`nextMediaItemIndex`. Così l'ordine casuale e «ripeti tutto» (dopo l'ultimo torna il primo) valgono anche col lettore che
ha solo il salto con l'indice; «ripeti uno» conta come spento, come per Media3 quando si passa al successivo. Senza un
successivo (o con un indice che il lettore non sa) l'elemento riparte da capo.

**L'indirizzo attraversa la sessione.** Media3 non porta l'indirizzo locale di un `MediaItem` da un controllo alla sessione:
`toMediaItem()` lo mette anche nei metadati della richiesta, e il servizio lo rimette al suo posto. Così la coda ricordata e
la ripresa non hanno bisogno di chiedere all'app «che cos'è questo id».

**La coda ricordata.** Gli elementi, quale si ascoltava e il punto si salvano (in un file di preferenze del modulo) a ogni
cambio della coda (anche da fermi: elementi aggiunti, tolti, spostati), a ogni cambio di elemento, a ogni salto e ogni 5
secondi mentre suona. Una coda **svuotata** dall'app si dimentica: al riavvio non torna quella di prima. Un elemento senza
indirizzo (messo da fuori con la sola `mediaId`) non si può riaprire e non si salva, e il punto di ripresa resta
sull'elemento che si ascoltava (R1, 26 novembre 2026). All'avvio del servizio la coda torna **ferma** al punto giusto
(`restoreOnStart`): riaprendo l'app la lezione c'è e non suona da sola. La ripresa di sistema (Play sulle cuffie con l'app
chiusa, `onPlaybackResumption`) riparte da lì.

**Quanto costa salvarla** (R4). L'elenco si scrive **solo quando cambia**, e **fuori dal filo principale**: la copia della
coda si prende sul principale (i `MediaItem` sono immutabili), il JSON e la scrittura vanno su un filo delle scritture
del modulo, in fila. Ogni 5 secondi, a ogni salto e a ogni cambio di elemento si scrivono solo l'elemento e il punto, due
valori in un file piccolo (`fluid-playback`); la coda ha un file suo (`fluid-playback-coda`). Prima ogni salvataggio
rifaceva il JSON di tutta la coda sul principale (con 3 000 elementi 4–7 ms al PC, qualche fotogramma su un telefono, ogni
5 secondi), e ogni `apply()` riscriveva su disco anche la coda. Una coda salvata prima di R4 si legge ancora e passa al
file suo. Resta sul principale la lettura all'avvio del servizio (`restoreOnStart`) e alla ripresa: una volta, non a
ogni fotogramma.

**Chi si collega** (R1, 26 novembre 2026). Il servizio è esportato perché lo trovino il sistema, l'orologio e l'auto, ma
non risponde a tutti allo stesso modo:

| chi | cosa può fare |
|---|---|
| l'app stessa (il suo uid: il controllo, la notifica di Media3) | tutto: la coda, i comandi dell'engine (timer, salto dei silenzi) |
| il sistema e chi può comandare i media: la tendina e la schermata di blocco, il Bluetooth, chi ascolta le notifiche (l'app dell'orologio), Android Auto | vede il titolo e comanda l'ascolto (Play, i salti, la velocità); non cambia la coda e non manda i comandi dell'engine |
| un'altra app | non si collega: niente titoli dei memo, niente comandi |

Media3 1.5.1 crede al nome del pacchetto che un controllo dice di avere, e da quel nome decide «fidato» (gli ascoltatori
delle notifiche): il servizio controlla che il nome sia dell'uid che chiama. Resta aperto a tutti, come in ogni app
multimediale, il ricevitore dei tasti delle cuffie: un'altra app può «premere» Play o Pausa come una cuffia, ma non legge
niente.

**Lo stato per Compose.** `FluidPlaybackController` legge il `MediaController` in stati di Compose: `playing` (l'intenzione,
come il tasto di Media3), `buffering`, `positionMillis` (a ogni fotogramma mentre suona, fermo non costa), `durationMillis`,
`item`, `currentId`, `index`, `queueSize`, e gli extra. È una `FluidMediaSession` con `FluidAudioSpeed`. **`isCurrent(id)`
legge `currentId`** (F8.60, E-42 di Pampa Archive): chiamato in composizione, ridisegna quando la coda passa a un altro
elemento. Prima leggeva il lettore di Media3, che Compose non osserva: una scheda che mostrava la posizione solo per
l'elemento corrente restava ferma a 0:00 mentre il brano suonava.

**`error` è una frase per una persona** (F8.96, richiesta E-73 di Pampa Archive, il seguito di E-65 del visore): la sceglie
`FluidMediaErrorStrings.describe(errorCode, message)` di engine-ui dal codice di `PlaybackException` («Il file non si
trova: …», «Non c'è il permesso…», «Il file non arriva: controlla la connessione…», …), nella lingua del telefono. Per il
contenitore che non si legge (3003) guarda anche il tipo del brano (F8.111, E-83: il MIME, o l'estensione dell'indirizzo
locale o, attraverso una sessione che lo toglie, di quello della richiesta): «Il file potrebbe essere rovinato, o usa una
variante del formato che qui non si legge» su un tipo che Media3 legge, la frase di prima sugli altri. Sono
le stesse frasi di `FluidMedia3Session` (engine-viewer): stanno in engine-ui perché i due moduli vedono lui e non si
vedono fra loro. Nel registro (tag `FluidPlayback`, una riga per errore) vanno il nome del codice, il numero e i **nomi delle
classi** della catena di cause col punto dove è nata l'ultima (`FluidLogFailure.describe`): mai il messaggio di Media3 né
l'eccezione col suo messaggio e quelli delle cause, che per un file spostato è il percorso (R7-C2). Prima `error` era il messaggio di Media3, o il nome del codice. La notifica di sistema resta come la fa
Media3.

**Prima che il lettore sia preparato** (la coda ricordata, riaperta ferma) Media3 non offre il salto nell'elemento: il
controllo salta con l'indice (`seekTo(index, ms)`), così il tocco sull'ora di un paragrafo funziona anche lì, **anche
quando la durata non si sa** (R3: gli elementi della coda senza `durationMillis`): il salto non si tiene dentro una durata
che non c'è, e il lettore non si prepara da solo; `canSeek` resta falso finché la durata non arriva (una barra senza
durata non si disegna), ma `seekTo` funziona. Un elemento
finito si ricorda dall'inizio, e Play da in fondo riparte da capo (trovati sul Tab S9 il 25 novembre 2026).

## Trappole

- **Media3 è dell'app**, come in `engine-viewer`: il modulo compila contro la 1.5.1 (`compileOnly`) e i test girano sulla
  1.11.1. L'app aggiunge `media3-session` e `media3-exoplayer` alla sua versione, almeno la 1.5.1; senza, il servizio non
  parte. `engine-install.ps1` lo ricorda.
- **Android Auto** mostra solo le app passate dalla sua revisione (o col modo sviluppatore): la sessione è quella giusta, ma
  l'app nell'auto va chiesta a Google quando servirà.
- **Il controllo si chiude da solo** con la composizione (`rememberFluidPlaybackController`); la riproduzione no, continua
  nel servizio. Fuori da Compose, `connect` e `close` a mano.
- **Un altro `MediaSessionService` nell'app** (Fluidify ne ha uno suo) convive male con questo: si sceglie uno dei due.
- In Robolectric il controllo non si collega al servizio: le prove dell'interfaccia usano una `FluidMediaSession` finta, o
  il controllo vero sopra un lettore loro con `FluidPlaybackController.forTesting(player)` (F8.60, E-50 di Pampa Archive:
  un `SimpleBasePlayer` finto o un `ExoPlayer`). I comandi dell'engine (timer, salto dei silenzi) lì non passano: vogliono
  un `MediaController`.
- **Il servizio non si ferma più da solo dopo uno Stop?** Controlla che un'app che estende `FluidPlaybackService` non
  sovrascriva `onStartCommand` senza chiamare `super`: Media3 tiene lì il conto dell'avvio, e l'intento interno di
  `startForegroundService` si riconosce da lì (R39 · E-159). Un'app che manda un proprio `startForegroundService(Intent(contesto,
  ServizioDellApp::class.java))` senza azione e senza dato, con l'ascolto chiuso, lo vede fermarsi subito (con la notifica muta
  di chiusura): se serve un avvio vero, l'intento porta un'azione.
- **Un controllo di un'altra app dell'ecosistema** (un widget di Pampa Notes in un'altra app, per esempio) non si collega:
  il servizio è dell'app che lo porta. Per comandarlo da fuori passa dall'app (un `PendingIntent`, un ponte).

## Cosa è verificato dai test

`engine-playback/src/test/.../FluidPlaybackServiceTest.kt` (Robolectric, Media3 1.11.1, l'ExoPlayer vero senza
decodificatori): i salti di 15 s e i due tasti ai lati di Play; i comandi dell'engine offerti all'app stessa; un'app
estranea che non si collega, anche col nome di un'app fidata preso in prestito, e il sistema che vede il titolo e comanda
l'ascolto ma non cambia la coda (R1); il salto dei silenzi di ExoPlayer, pubblicato negli extra; il timer che mette in pausa
dopo il suo minuto, e quello a fine elemento; gli elementi che arrivano da un controllo ritrovano l'indirizzo; un elemento
che fa il giro in `MediaItem` resta uguale; la coda ricordata torna ferma e la ripresa la propone; la coda cambiata da ferma
si ricorda, quella svuotata si dimentica, e un elemento senza indirizzo non sposta il punto di ripresa (R1); la
configurazione dell'app (niente ripresa, salti da 30 s); lo stato del controllo sul lettore; la coda ricordata senza
durate che si salta lo stesso, senza suonare né prepararsi (R3). `F8p60PlaybackTest` (F8.60, con la notifica vera di
Media3): dopo Stop e a coda finita il servizio esce subito dal primo piano, toglie la notifica e si ferma; in pausa resta in
primo piano; `isCurrent` si legge come stato di Compose e avvisa chi lo legge quando la coda cambia; `stop()`, `currentId` e il tempo
che scorre fotogramma per fotogramma. `F8p60PlaybackForTestingTest` (sample, fuori dal modulo): `forTesting` sopra un
lettore finto, e la composizione che si ridisegna quando la coda passa a un altro elemento. `R39E159LateStartStopTest` (R39 · E-159, 6): l'intento vero di Media3 (letto dal gestore stesso) dopo Stop, a coda finita e con il servizio di un'app che estende quello dell'engine → notifica muta di tipo `mediaPlayback`, fuori dal primo piano, `stopSelf(startId)`; un tasto delle cuffie, un intento con un'azione e l'ascolto in corso → nessun cambiamento. `F8p96PlaybackErrorTest` (F8.96, E-73): l'errore del lettore è la frase per una persona per ogni famiglia di codici, in
italiano e in inglese, e un codice dell'app tiene il suo messaggio. `FluidPlaybackQueueR4Test` (3, R4): la coda passa nel
JSON una volta sola e fuori dal filo principale anche con salti e cambi di elemento, una coda nuova prende il posto della
vecchia nell'ordine giusto, una coda salvata prima di R4 si riprende. `R36PlaybackDefectsTest` (R36): Play dopo il timer a
fine elemento passa al successivo; a coda finita si ricorda il punto da capo; il controllo rilasciato se l'attesa si annulla;
Play in fondo all'elemento con il solo salto con l'indice segue l'ordine casuale, «ripeti tutto» e «ripeti uno» come
`seekToNextMediaItem`, e con l'indice successivo sconosciuto riparte da capo. Sul tablet: la notifica, la schermata di blocco, i salti, il timer.

## Dove guardare

- `engine-playback/src/main/kotlin/dev/antigravity/fluidengine/playback/FluidPlaybackService.kt` — il servizio, la sessione,
  il timer, la coda ricordata.
- `FluidPlaybackController.kt` — il controllo e lo stato per Compose.
- `FluidPlayback.kt` — gli elementi, la configurazione, i comandi, le licenze.
- `engine-playback/src/main/AndroidManifest.xml` — il servizio e il ricevitore.

## Dipendenze e configurazione minima

```groovy
implementation project(':engine-playback')                       // porta engine-ui
implementation "androidx.media3:media3-session:1.11.1"          // la versione dell'app, almeno la 1.5.1
implementation "androidx.media3:media3-exoplayer:1.11.1"
```

Licenze: Media3, Apache-2.0 (`FluidPlaybackLicenses`).
