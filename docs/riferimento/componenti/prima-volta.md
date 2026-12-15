<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/prima-volta.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Prima volta, permessi e avvio

Quattro cose che servono a ogni app nei suoi primi secondi (F8.11, dalla 4.0): **il foglio di benvenuto e delle novità**
(`FluidWelcomeSheet`, «Benvenuto in…» e «Novità di…» delle app di Apple), **il permesso chiesto dal tasto che ne ha
bisogno** (`rememberFluidPermission`), **gli sfondi vivi** per le pagine speciali (`FluidLiveBackgroundCanvas`,
`FluidAmbient(live = …)`) e **il primo fotogramma pronto** (`Theme.Fluid` e `fluidFirstFrame()`). La parte visibile sta in
`engine-ui` (`dev.antigravity.fluidengine.ui.fluid`); le decisioni pure in `engine-foundation` (`FluidFirstUse.kt`), la
memoria in `engine-storage` (`EngineFirstUseStore`), le novità dal manifest in `engine-config`
(`EngineRemoteConfig.releaseNotes`). Catalogo delle firme: [../api/prima-volta.md](../api/prima-volta.md); le parti pure
in [../api/foundation.md](../api/foundation.md).

**Il modello mentale.** L'engine ricorda e decide, l'app scrive le frasi. Il benvenuto si mostra **una volta per versione**
e solo quando può (mai da un link, mai sopra un'azione in corso); un permesso si chiede **nel punto in cui serve**, con una
spiegazione **una volta sola**; uno sfondo vivo **si ferma da solo**; la prima pagina **è pronta subito**, e la schermata
d'avvio di Android non si tocca.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| ricordare la prima volta (benvenuto visto, permessi chiesti) su disco | alla radice: `CompositionLocalProvider(LocalFluidFirstUseMemory provides remember { EngineFirstUseStore(context) })` |
| il benvenuto al primo avvio e le novità dopo un aggiornamento | `val welcome = rememberFluidWelcomeState(BuildConfig.VERSION_NAME, hasNews = …, suppressed = …)` e `FluidWelcomeSheet(welcome.isShowing, welcome::dismiss, pagine)` |
| le novità scritte nel manifest dello store | `remoteConfig.releaseNotes(versionName)` (`engine-config`), poi `notes.map { it.toWelcomeFeature() }` |
| non mostrarlo a chi arriva da un link o da una notifica | `suppressed = initialAddress != null || FluidLaunchOrigin.isDirect(intent)`; sulle notifiche dell'app `putExtra(FluidLaunchOrigin.ExtraFromNotification, true)` |
| più passi coi pallini | `FluidWelcomeSheet(…, pages = listOf(FluidWelcomePage(…), …))` (o `FluidWelcomeContent` in una pagina intera) |
| un passo del benvenuto che chiede un permesso | `FluidWelcomePage(…, content = { … un tasto con rememberFluidPermission … })` |
| un passo che va fatto prima di andare avanti (attivare la tastiera, un permesso senza cui l'app non va) | `FluidWelcomePage(…, canContinue = { setup.enabled }, blockedReason = "Attiva … per continuare.")` e `rememberFluidWelcomeState(…, markSeen = FluidWelcomeSeen.OnFinish)` (F8.72) |
| un tasto che ha bisogno di un permesso | `val mic = rememberFluidPermission(FluidPermission.Microphone, reason = "…", onGranted = { … })`, `FluidButton(…, onClick = { mic.request() }, modifier = Modifier.fluidPermissionSource(mic))` |
| le foto «solo alcune» di Android 14 | `FluidPermission.Photos`: lo stato `Partial` fa partire l'azione; `requestMore()` riapre la scelta |
| uno sfondo animato dietro un onboarding, un traguardo, l'assistente vuoto | `FluidScreen(ambient = FluidAmbient(tono, live = FluidLiveBackground.Aurora))`, o `FluidLiveBackgroundCanvas` in un `Box` |
| la finestra del colore giusto prima del primo disegno | `android:theme="@style/Theme.Fluid"` (o un tema figlio) e `fluidFirstFrame()` in `onCreate`, prima di `setContent` |
| lo stesso, lasciando la schermata d'avvio di Android com'è di sistema | `android:theme="@style/Theme.Fluid.SystemSplash"` e `fluidFirstFrame()` |
| la struttura della pagina subito e il contenuto quando arriva | `FluidScreen` + `FluidContentState(stato, loading = { FluidSkeletonList() })` ([contenuto-righe-liste.md](contenuto-righe-liste.md)) |
| **non così**: una schermata d'avvio dell'engine che trattiene l'icona, un'uscita animata dall'avvio | la schermata d'avvio resta di Android (nota di Alessio, 24 novembre 2026) |
| **non così**: uno sfondo vivo in una pagina di tutti i giorni | solo pagine speciali: distrae e consuma |
| il sottotitolo sopra lo sfondo vivo | ci pensano `FluidScreen` e `FluidAmbientSurface` (R4, R5): con `live`, sia della pagina sia del fondale di tutta la finestra (le pagine a più colonne), il sottotitolo prende l'inchiostro pieno all'85% invece del grigio del tema, che sui colori dell'aurora scendeva a 1,8–2:1; lo stesso il titolo grande di una lista dell'app (`FluidCollapsingTitle`) |
| le voci di un segmentato sopra lo sfondo vivo | non serve niente (F8.28, R5): le voci non scelte hanno sempre l'inchiostro pieno, come in iOS 26, anche sotto uno sfondo vivo dipinto a mano (sull'aurora da 1,6–2,3:1 a 3,2–4,7:1 in scuro, da 2,8–3,3:1 a 9,4–11,3:1 in chiaro) ([controlli.md](controlli.md)) |

## Il benvenuto e le novità: `FluidWelcomeSheet`, `rememberFluidWelcomeState`

- **Il foglio.** Un `FluidGlassSheet` al detent `Large` (opaco e attaccato ai bordi, come il foglio di pagina di iOS),
  senza maniglia: il segno del passo sopra il titolo (`FluidWelcomePage.icon`, nell'accento), il titolo grande centrato,
  le righe (`FluidWelcomeFeature`: icona nell'accento, titolo, frase) o una frase sola (`message`, per un passo come «Turn
  On Notifications»), la nota sulla privacy col segno delle persone (e il collegamento, se l'app ne dà uno) e «Continua»
  fermo in basso. Le misure (`FluidWelcomeDefaults`) vengono dallo schermo di benvenuto di **Password di iOS 18**, misurato
  in punti: icona da 56 dp e 33 sopra il titolo, 40 fra titolo e righe, 25 fra le righe, la colonna delle icone centrata a
  60 dp dal bordo e il testo da 98; quello che lo schermo non mostra viene da WhatsNewKit (65 dp in cima).
- **Dentro il foglio niente tela di vetro** (R39 · M-164, Fluid Keyboard). Il foglio è opaco, quindi il contenuto di un
  passo vede `LocalFluidCanvasBackdrop` a `null` e `LocalFluidCanvasIsGlass` a `false`, come dentro ogni contenitore
  opaco (regola FY-58). Un `FluidListGroup(glass = true)` dentro un passo disegna il gruppo opaco di sempre, senza la
  cucitura che lasciava campionando il vetro coperto dell'host o la schermata sotto il foglio. Prova
  `R39M164WelcomeGroupTest` (sample).
- **Le righe entrano una dopo l'altra**: salgono di 14 dp e si mettono a fuoco (σ 6 dp), dalla prima a 250 ms con un passo
  di 90 ms. Le muove l'app, quindi si sfocano; col movimento ridotto sono già ferme. Solo nel primo passo e alla prima
  composizione.
- **Col testo grande** il corpo scorre e il tasto resta fermo in basso; da 1,3× la nota sulla privacy passa nel corpo.
  Una sfumatura del colore del fondo dice che il corpo continua sotto il tasto.
- **I passi** scorrono col dito (nitidi: è il dito che li muove), i pallini (`FluidPagerDots`, «Passo 2 di 3» per
  TalkBack) stanno sopra il tasto, il tasto porta al passo dopo e l'ultimo chiama `onFinish`.
- **I passi da fare** (4.0, F8.72, K-09.1 della Fluid Keyboard). `FluidWelcomePage(canContinue = { … })` dice se dal
  passo si può andare avanti; la lambda si legge nella composizione, quindi uno stato letto lì dentro (la tastiera attiva,
  riletta al ritorno dalle impostazioni) riaccende il tasto da solo, anche con le pagine in un `remember`. Finché il passo
  non è fatto, come un passo obbligatorio di iOS: il tasto è **spento**, sopra c'è **il perché** (`blockedReason`, nelle
  parole dell'app; senza, «Completa questo passo per continuare.» / «Complete this step to continue.», nella lingua del
  telefono), il dito **sfoglia fino a quel passo e non oltre** (indietro sempre), e il foglio è **tenuto**: il dito non lo
  tira giù e il back non lo chiude (come `interactiveDismissDisabled` di SwiftUI, o un dialogo di Android che non si
  annulla). I pallini contano sempre tutti i passi. Se un passo già fatto torna da fare mentre si è oltre (la tastiera
  spenta di nuovo), il foglio torna a quel passo. Senza `canContinue` tutto è come prima.
- **Indietro torna al passo di prima** (4.0, R37 · PN-04, Pampa Notes): con più passi, dal secondo in poi Indietro (il tasto,
  il gesto di sistema) sfoglia al passo precedente; dal primo passa a chi sta sotto (il foglio tenuto lo lascia cadere, una
  pagina intera lo passa alla pagina o all'attività). Due Indietro di fila tornano di due passi. Vale per
  `FluidWelcomeContent`, quindi anche per il foglio; solo davanti (`LocalFluidRouteFront`), come ogni gestore dell'engine.
  Prova `R37PN04WelcomeBackTest` (sample).
- **Il passo resta dopo una ricreazione** (4.0, F8.29): una rotazione, il tema scuro o la finestra divisa a foglio aperto
  lo lasciano al passo a cui era, come su iOS. Il passo sta nel pager dentro il foglio (`rememberPagerState`), e l'host
  dei modali tiene lo stato salvato del contenuto (vedi [menu-modali.md](menu-modali.md), «Lo stato dentro un modale
  sopravvive alla ricreazione»). Serve che il foglio torni in scena: chi passa a `FluidWelcomeSheet` un suo `visible` lo
  tiene in un `rememberSaveable`.
- **Quando si mostra.** `rememberFluidWelcomeState` decide con `fluidWelcomeKind` (in `engine-foundation`): il benvenuto
  a un'installazione nuova (prima installazione e ultimo aggiornamento alla stessa ora, dal `PackageManager`, se l'app
  non dice `freshInstall`), le novità a un aggiornamento che ne ha (`hasNews`; null = non si sa ancora, la decisione
  aspetta), niente alla stessa versione. Un aggiornamento senza novità si segna come visto in silenzio. Il foglio compare
  qualche fotogramma dopo la pagina (la memoria si legge dopo il primo disegno: il primo fotogramma resta la pagina),
  **mai** con `suppressed` (link, notifica, condivisione), **mai** con `busy` o con un altro modale aperto nell'host, e la
  versione si segna come vista **appena prima che compaia** (il foglio aspetta la scrittura: chi chiude l'app nei primi
  istanti non lo rivede). `forget()` lo fa rivedere (per le prove, o per una voce «Novità»).
- **Segnato alla fine** (F8.72). Con `markSeen = FluidWelcomeSeen.OnFinish` la versione si segna quando il foglio si
  chiude (`dismiss`: l'ultimo tasto, o il foglio tirato giù quando non c'è un passo da fare), non quando compare: chi lascia
  l'app a metà, o la cui app muore a metà (Android la chiude mentre l'utente è nelle impostazioni), ritrova il benvenuto
  all'avvio dopo. È per un benvenuto con dei passi da fare; di serie (`OnShow`) resta com'era. La scrittura alla
  chiusura arriva anche se chi tiene lo stato esce di scena subito dopo.
- **La ricreazione a foglio aperto** (una rotazione, il tema scuro, la finestra divisa) non lo fa sparire (R4): lo stato
  ricorda nel `Bundle` che il foglio era in scena, e lo rimette in scena. Prima la decisione nuova trovava la versione
  già vista e il foglio non tornava più. Chiuso, resta chiuso anche dopo una ricreazione. Con più passi resta anche al
  passo a cui era (F8.29).
- **Se la memoria non risponde** (il file del DataStore corrotto, un errore di IO): una memoria che non si legge decide
  «niente» (`isDecided` vero, nessun foglio: meglio niente che lo stesso foglio a ogni avvio), una che non si scrive non
  ferma il foglio. L'app non cade (R2).
- **Le novità dal manifest.** `AppRelease.highlights` (`"highlights": [{"title", "text", "symbol"}]`, campo nuovo e
  facoltativo) o, senza, il `changelog` diviso in righe («Titolo: frase» con un titolo corto diventa titolo e frase).
  `EngineRemoteConfig.releaseNotes(versionName)` legge la copia in cache e non va in rete. `fluidReleaseNoteIcon` traduce
  il simbolo (`star`, `bolt`, `lock`, `photo`, `bell`, `search`, `sync`…) in un'icona di `FluidIcons`.

## Il permesso nel punto giusto: `rememberFluidPermission`

- **Dal tasto.** Il primo tocco fa nascere dal tasto una spiegazione breve (l'avviso con la sorgente, `FluidAlert(source =
  …)`: prende il posto del tasto e ci rientra) col titolo di serie («Consentire l'accesso al microfono?») e il **perché**
  dell'app (`reason`, una frase che dice cosa fa con il permesso). «Continua» apre il dialogo di Android, «Non ora» chiude.
  La spiegazione si mostra **una volta**: poi il tocco apre direttamente il dialogo, anche dopo un rifiuto. `explain =
  false` la salta del tutto. Un secondo tocco mentre la spiegazione o il dialogo sono aperti non fa niente (conta il
  primo, con la sua azione); la spiegazione aperta resiste alla rotazione e al processo ucciso.
- **L'azione: `onGranted`** (R2, scelta B di Alessio). `rememberFluidPermission(…, onGranted = { … })` e il tasto con
  `request()`: l'azione parte al tocco se il permesso c'è già e dopo il sì, **anche se nel frattempo l'Activity si è
  ricreata** (una rotazione, il processo ucciso con la spiegazione o il dialogo di Android sopra), perché è sempre
  quella dell'albero di adesso; l'engine ricorda solo che un tocco aspettava il sì. Un'azione data a `request { … }`
  vince nello stesso albero, ma dopo una ricreazione non parte (era dell'albero di prima). `onResult` riceve ogni
  risposta, anche dopo una ricreazione.
- **La macchina a stati** (`FluidPermissionStatus`): `NeverAsked`, `Granted`, `Partial` (le foto «solo alcune»),
  `Denied` (si chiede ancora), `DeniedForever` (Android non chiede più: il tocco mostra la spiegazione con «Apri
  Impostazioni» e porta alla pagina dell'app, o a quella delle notifiche). Al ritorno l'engine **rilegge da solo** lo
  stato (alla ripresa dell'Activity); l'azione non riparte da sola, si tocca di nuovo.
- **Perché serve la memoria.** Android non distingue «mai chiesto» da «negato per sempre» (in tutti e due i casi niente
  permesso e niente spiegazione): l'engine scrive «chiesto» in `LocalFluidFirstUseMemory` dopo il primo dialogo vero. Un
  primo dialogo chiuso senza scegliere (indietro, un tocco fuori) non conta come un no; **la seconda risposta di fila
  così è un no** (R2): Android risponde allo stesso modo, senza mostrare niente, a un permesso già negato per sempre
  prima dell'engine o assente dal manifest. Lo stato diventa `DeniedForever` e la spiegazione con «Apri Impostazioni»
  compare subito. Il conto delle risposte mute sta nella stessa memoria (`FluidFirstUseKeys.permissionUnanswered`):
  vale anche se fra le due volte la pagina o l'app si sono chiuse, e una risposta vera lo cancella (R4). Un'app che fa
  dimenticare «chiesto» e «spiegato» cancella anche questa chiave. Una richiesta interrotta (le liste vuote di Android)
  non conta. Senza `EngineFirstUseStore` alla
  radice la memoria dura quanto il processo; una memoria che non risponde vale «mai chiesto», e l'app non cade.
- **I preset** (`FluidPermission`): `Microphone`, `Camera`, `Notifications` (da Android 13; prima porta alle impostazioni
  delle notifiche se sono spente), `Photos` e `PhotosAndVideos` (`READ_MEDIA_*`, `READ_MEDIA_VISUAL_USER_SELECTED` da
  Android 14, `READ_EXTERNAL_STORAGE` prima), `ApproximateLocation`; `FluidPermission.of(id, nome, permessi…)` per il resto.
  **L'app dichiara i permessi nel manifest**: senza, Android risponde «no» senza mostrare niente.
- **Le parole** stanno in `FluidFirstUseLabels` (`LocalFluidFirstUseLabels`, italiano di serie, `english()`).

## Gli sfondi vivi: `FluidLiveBackgroundCanvas`, `FluidAmbient(live = …)`

- **Tre sfondi** (`FluidLiveBackground`): `Aurora` (tre aloni larghi coi colori del tono che vagano piano in alto; sotto,
  la pagina pulita dove sta il testo), `Waves` (tre onde morbide in basso), `Stars` (puntini radi che respirano; sul chiaro granelli
  dell'accento). Lentissimi: il velo o l'onda più svelti fanno un giro in 40–45 s.
- **Dove.** Solo pagine speciali: un benvenuto, un traguardo, la pagina vuota dell'assistente (la nota di Alessio). In una
  `FluidScreen` con `ambient = FluidAmbient(…, live = …)`: il fondale resta opaco, la barra e i gruppi di vetro della
  pagina lo rifrangono. Altrove `FluidLiveBackgroundCanvas` in un `Box` (sotto un `glassBackdropSource`, se sopra c'è
  vetro).
- **Si ferma da solo** su una posa ferma e leggibile: col movimento ridotto, col risparmio energetico, con la batteria
  scarica (il segnale di Android) e quando la pagina non è in primo piano (ciclo di vita sotto RESUMED: una pagina coperta
  di `FluidNavHost`, l'app in sottofondo). Riparte da dov'era. Il tempo ricomincia ogni 200π s
  (`FluidLiveBackgroundDefaults.WrapSeconds`, 10 min e 28 s): tutte le frequenze del disegno sono multipli di 0,01 rad/s,
  quindi ogni onda fa giri interi e il ritorno a zero non si vede (R2; con 30 minuti gli aloni saltavano).
- **Il costo.** Il Canvas della piattaforma (gradienti e tracciati costruiti una volta per misura; niente AGSL, quindi
  niente compilatore né verdetti della sonda), nessuna allocazione e nessuna ricomposizione per fotogramma (il tempo si
  legge nel disegno). Lo sfondo visibile avanza a **30 Hz** (`FluidLiveBackgroundDefaults.FrameRateHz`).
  Nei fondali con `live` il vetro usa un ritmo proprio, descritto al punto seguente. Le misure sono nei rapporti di
  F8.11 e F7.38.
- **Il vetro sopra, un passo su tre (F7.38).** Ogni volta che la sorgente cambia si rifà **tutto** il vetro della pagina:
  le catture dei gruppi e del segmentato con le loro sfocature, il corpo della lista che le contiene, la barra. Sul Tab S9
  erano circa 10 ms di RenderThread a passo, con la CPU fredda fra un passo e l'altro, e la pagina perdeva 245 fotogrammi
  su 390 in 10 s. Così `FluidScreen` e `FluidAmbientSurface` con `live` tengono lo sfondo in due strati: quello che si
  vede avanza a 30 Hz. A pagina ferma, su uno schermo a 60 o 120 Hz, quello che il vetro campiona (registrato e non
  mostrato) avanza **un passo su tre**, circa 10 Hz, in un fotogramma fra due passi visibili. Mentre la lista scorre
  il vetro lo rilegge al più una volta al secondo. Sotto la smerigliatura un passo di 3–7 pixel ogni 100 ms non si vede.
  Lo strato visibile disegna direttamente sullo schermo, senza usare memoria in più. **Messo a mano** (`FluidLiveBackgroundCanvas` in un `Box` sotto un `glassBackdropSource`, come la scena
  «traguardo») il vetro lo rilegge a ogni passo: sotto il vetro si usa il fondale. Le maschere degli angoli continui nei
  gruppi (16 a passo sul tablet, 1,5–1,8 ms) le toglie F7.37.
- **Su uno schermo a 30 Hz** (il Tab S9 fermo) fra due passi non c'è un fotogramma libero: quello del vetro fa anche il
  passo che si vede, e **conta nei tre** (R5): il vetro resta a 10 Hz. Prima non contava, e il vetro rileggeva ogni 133 ms
  (`F7p38bLiveClockCadenceTest`, con un vsync a griglia a 30, 60, 90 e 120 Hz).
- **Le onde (F7.38b, R5).** Le creste sono **curve**: gli stessi 33 punti uniti da archi fra i punti medi dei tratti
  (prima 32 tratti dritti, con spigoli fino a 35° sul telefono). E si disegnano come una **fascia** col tracciato sopra un
  rettangolo: Android disegna con la CPU una maschera per ogni tracciato che cambia, e sul Tab S9 erano tre maschere grandi
  quanto le onde intere a ogni passo (1080 × 563–1046, 2,2 ms di caricamento; il passo visibile delle onde costava 5,2 ms
  contro i 2,5 dell'aurora). La fascia è alta un decimo dello schermo; il confine sta su un pixel intero e al pixel è lo
  stesso disegno.
- **Il vetro non scende per lo sfondo vivo (C8b).** I fotogrammi che lo sfondo chiede da solo non sono moto per la
  politica del vetro ([vetro.md](vetro.md), «Uno sfondo vivo da solo non è moto»): prima, a pagina ferma, i passi del vetro
  in ritardo la facevano scendere da Pieno a Protetto in un minuto.

### Colori dati (F8.99, FY-11 di Fluidify)

`FluidLiveBackgroundCanvas(background, ground = …, accent = …)`: lo stesso sfondo vivo coi colori **dati** invece del tono
del tema, un fondo e un accento. Per le storie (che hanno colori loro e diversi a ogni storia: i colori di Spotify nel Wrapped
di Fluidify, [storie.md](storie.md)), per una copertina, per un traguardo col suo colore. Prima un'app metteva un
`MaterialTheme` finto attorno all'aurora con `background` e `primary` della storia.

- **Il cambio di colori è morbido**: quando `ground` o `accent` cambiano lo sfondo passa ai nuovi in 240 ms
  (`FluidLiveBackgroundDefaults.ColorChangeMillis`, la curva dei colori di `FluidMotion.color`): il fondo, i tre aloni e il
  peso dello scuro insieme, senza salti; un cambio a metà riparte da dov'è. Il passaggio si legge nel disegno e non ricompone.
- Le tinte nascono dall'accento come nel tono del tema (l'accento e due sue rotazioni); il fondo è `ground` reso opaco; il
  lato chiaro o scuro lo dice la luminosità di `ground`. Il tono del tema ora fa lo stesso conto passando di qui: per chi
  usa l'altra forma non cambia niente (`F8p99ManifestoAndLiveColorsTest` lo confronta).
- Tutto il resto è come sopra: si ferma da solo, costa poco, è decorativo. Con le animazioni di sistema a zero Compose fa il
  passaggio in un fotogramma, come ogni cambio di colore.

```kotlin
FluidLiveBackgroundCanvas(FluidLiveBackground.Aurora, ground = story.ground, accent = story.accent, Modifier.fillMaxSize(), intensity = 0.55f)
```

Provato da `F8p99TextAuroraLabUiTest.lAuroraCambiaColoreSenzaSalti` (dai pixel della finestra: subito dopo il cambio è
ancora il vecchio, a metà né il vecchio né il nuovo, alla fine il nuovo).

## Il primo fotogramma pronto: `Theme.Fluid`, `fluidFirstFrame()`

- **Non si tocca l'avvio.** Niente schermata d'avvio dell'engine, niente uscita animata: quella di Android resta com'è (e
  prende il fondo dalla finestra, come per ogni app).
- **`Theme.Fluid`** (risorsa di `engine-ui`, chiaro in `values`, scuro in `values-night`): la finestra ha già il colore
  della pagina Fluid (#F2F2F7 e #0D0D0F) e le icone delle barre dalla parte giusta. Un'app lo mette nel manifest
  dell'Activity o ne fa un tema figlio.
- **Lasciare la schermata d'avvio com'era: `Theme.Fluid.SystemSplash`.** È lo stesso tema senza il fondo della finestra:
  Android disegna la sua schermata d'avvio col tema Material di piattaforma, come se l'engine non ci fosse, e il primo
  fotogramma dell'app ha comunque il colore della pagina (lo mette `fluidFirstFrame()` in `onCreate`, dopo l'avvio). Si
  passa dall'uno all'altro cambiando il parent del tema dell'Activity, una riga.
- **`fluidFirstFrame()`**, in `onCreate` prima di `setContent`: rilegge da un file piccolo e sincrono il fondo e il lato che
  `FluidTheme` ha usato l'ultima volta col sistema dalla stessa parte (un'app scura su un telefono chiaro, AMOLED, un
  accento) e la finestra li prende subito; al primo avvio in assoluto prende il fondo di serie della pagina dal lato del
  sistema. Da lì `FluidTheme` tiene il fondo della finestra uguale alla pagina (anche
  quando l'utente cambia tema) e aggiorna il file. Un'Activity che non la chiama non cambia niente.
- **La struttura subito.** `FluidScreen` disegna barra e titolo al primo fotogramma; i dati che arrivano dopo passano da
  `FluidContentState` (scheletro, poi il contenuto che entra a fuoco). La misura dell'avvio (tempo al primo fotogramma,
  `reportFullyDrawn`) sta in F7.

## Trappole

- `FluidWelcomeSheet` e la spiegazione del permesso vivono nell'host dei modali (`FluidGlassModalHost` alla radice): senza
  host il foglio non si apre e la spiegazione è il `Dialog` di piattaforma.
- Le pagine del benvenuto devono restare le stesse mentre il foglio esce (la regola delle lambda dei modali,
  [menu-modali.md](menu-modali.md)).
- Con gli indirizzi delle pagine (F8.12) l'intent di lancio è già consumato da `takeInitialFluidAddress()`: si passa
  `suppressed = initialAddress != null`.
- `Modifier.fluidPermissionSource` va **in testa** ai modificatori del tasto (prima di fondo e contenuto): mentre la
  spiegazione è in scena il tasto non si disegna.
- Un passo da fare (`canContinue`) tiene il foglio: se può essere **impossibile** (un telefono aziendale che non lascia
  attivare tastiere di altri), la pagina deve dare lei un'uscita, o il passo non va messo come obbligatorio. Il back non
  chiude il foglio, e l'utente esce solo lasciando l'app.
- Le prove con uno sfondo vivo usano `mainClock.autoAdvance = false`: il tempo non finisce mai.

## Dove guardare

`engine-ui/.../ui/fluid/FluidWelcome.kt`, `FluidPermission.kt`, `FluidLiveBackground.kt`, `FluidFirstFrame.kt`,
`FluidFirstUseLabels.kt`, `engine-ui/src/main/res/values*/fluid_first_frame.xml`; `engine-foundation/.../FluidFirstUse.kt`;
`engine-storage/.../EngineFirstUseStore.kt`; `engine-config/.../EngineRemoteConfig.kt` (`releaseNotes`). Le scene nella
galleria: «Elementi nuovi › F8.11» (`novita/F8p11Scenes.kt`).
