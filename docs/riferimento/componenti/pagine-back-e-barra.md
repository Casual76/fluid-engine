<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/pagine-back-e-barra.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Pagine: il back sul dito, `FluidPageInput`, la barra ancorata, i token

Seconda meta' della famiglia «Pagine e navigazione» (la prima, con host, `FluidNavHost`, migrazione e stili, e' [pagine.md](pagine.md)).
Qui sta tutto quello che riguarda **il dito e il tasto indietro**: il riconoscitore del back dentro l'app (`FluidBackSwipe.EdgeOnly`/`Anywhere`/`Off`), il back di sistema (e predittivo)
che l'host segue sulla posizione vera del dito, la regola del rilascio, i `BackHandler`; poi la **barra unica per host** (la pagina la descrive, l'host la disegna), `FluidPageChrome`,
i numeri di `FluidPageMotion` e cio' che e' verificato dai test. Firme: [../api/pagine.md](../api/pagine.md). Il perche': [../regole.md](../regole.md) («Le pagine non sfumano e seguono il dito», «Le pagine: una barra per host»)
e [docs/riferimenti-3.0.md](../../riferimenti-3.0.md) sezione 2.

**Modello mentale.** Un dito, un pilota: o il riconoscitore dell'app (`FluidPageInput.kt`, sull'host) o il back di sistema (un gestore sul dispatcher di navigationevent), mai due insieme. Entrambi dicono all'host la **corsa** in pixel
(`dragTo`), e l'host disegna tutto da li'. Il rilascio non toglie la pagina da se': **chiede** il back al dispatcher, come farebbe il sistema.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il back col dito come quello di sistema (dal bordo) | niente: `FluidBackSwipe.EdgeOnly` e' di serie in `composable(...)`, `FluidPageHost`, `FluidNavHost` |
| che il back esca dalla selezione (e non dalla pagina), e che chiuda prima il pannello e i menu | `FluidSelectionBackHandler` composto **dopo** la pagina, **prima** di pannello e menu: «L'ordine del back dell'engine» sotto |
| una pagina che si tira da qualunque punto | `backSwipe = FluidBackSwipe.Anywhere` (opzione esplicita; era di serie dalla 3.0.0 alla 3.0.2) |
| una pagina senza back col dito | `backSwipe = FluidBackSwipe.Off` |
| «uscire senza salvare?» su un editor | un `BackHandler`/`PredictiveBackHandler` nella pagina, abilitato solo con modifiche da perdere; **non** spegnere il gesto |
| una pagina piena di gesti propri (mappe, pager, griglie in selezione) | niente: col bordo di serie non c'entrano; se si era messo `EdgeOnly` a mano si toglie |
| sapere dov'e' il dito / quanto e' avanzata la pagina | `FluidPageHostState.progress`, `isInteractive`, `velocity` (letti in disegno) |
| la barra di una pagina con titolo grande e tasti | `FluidScreen(toolbar = { … })` (registra da sola); `FluidCollapsingTopBar(toolbar = { … })` |
| la barra di una pagina che non e' una `FluidScreen` | `FluidPageChrome(title, onBack, backdrop, barTint, toolbar = { … })` |
| una barra mia dentro una pagina | non farlo: due barre; la pagina descrive, l'host disegna |
| NON cosi': guardare il `progress` del back di sistema per muovere una pagina | la pagina sta sul `touchX` (l'host lo fa gia'); il `progress` serve solo a dedurre un annullo |
| NON cosi': una `tween` di durata fissa all'uscita | la molla parte dalla velocita' del dito (`FluidPageMotion.page()`) |
| NON cosi': un `PredictiveBackHandler` per animare la pagina | l'host e' gia' sul dispatcher; il tuo gestore serve solo a decidere se il back vale |

## Il back sul dito: la regola

La pagina sta sulla posizione vera del dito (`touchX`) **pixel per pixel, finche' il dito non la lascia**. Ne seguono le altre scelte (dal KDoc e da `regole.md`):

- **la molla parte dalla velocita' del dito**, mai una `tween` di durata fissa: al rilascio la velocita' non si butta, e la pagina continua il suo gesto invece di cominciarne un altro. Criticamente smorzata (`FluidMotion.DampingChrome` = 1): **una pagina non rimbalza mai**;
- **il rilascio** (`FluidPageMotion.backRelease`): conferma oltre il 35% della larghezza (`CommitFraction`) con un tetto di 180 dp (`CommitCapDp`: su un tablet da 800 dp il 35% sono 280 dp, un braccio intero), oppure con una spinta di 400 dp/s (`FlingDpPerSecond`: in dp, quindi uguale su ogni densita'; LibrePods usa 1000 px/s, circa 380 dp/s sul suo telefono).
  Una spinta **contraria** della stessa forza annulla anche oltre la distanza: il dito ha cambiato idea e la molla gli da' ragione. Larghezza zero: conferma;
- **un gesto confermato chiama `onBack()` prima della molla**, che continua mentre la pila si accorcia: l'app non deve sapere che c'e' una molla. Se l'app non toglie la pagina, torna a posto (due fotogrammi dopo);
- **nessuna vibrazione nel gesto**: una pagina che scorre non e' un momento da sentire;
- **un back annullato torna** con la molla piu' corta `pageReturn()` (`FluidMotion.ResponseSnappy` = 0,30 s, mentre `page()` ha risposta 0,34 s: fra `standard` 0,38 e `snappy` 0,30, perche' un push non deve sembrare una tenda);
- **un dito su una pagina che sta tornando a posto la riprende al volo**, dal punto in cui e' (`canGrab`): corsa, verso e pagine restano quelli di prima.

## FluidBackSwipe: EdgeOnly, Anywhere, Off

**Cos'e'.** Da dove si puo' tirare indietro una pagina col dito, dentro l'app. Il back di sistema non c'entra (con la navigazione a gesti i tocchi sul bordo non arrivano nemmeno all'app, e il gesto di sistema segue comunque il dito).

| valore | cosa fa |
|---|---|
| `EdgeOnly` | **di serie (3.0.3)**, come il gesto di sistema: solo dai primi 20 dp del bordo d'ingresso (`FluidPageMotion.EdgeZoneDp`; a destra in RTL). Decide nel passaggio `Initial`, prima dei figli: righe, card, tasti e scorrimenti in mezzo alla pagina non c'entrano e non serve piu' sapere chi consuma il dito |
| `Anywhere` | da qualunque punto, **purche' nessun figlio si sia preso il dito per primo**. Decide nel passaggio `Main`, dopo i figli. Uno scorrimento orizzontale arrivato al suo inizio passa la mano alla pagina |
| `Off` | mai col dito dentro l'app; restano il back di sistema (con gesto: la pagina lo segue comunque) e il tasto. Per chi non vuole che la pagina si muova col dito |

**Uso.**

```kotlin
composable("dettaglio") { /* bordo: di serie */ }
composable("galleria", backSwipe = FluidBackSwipe.Anywhere) { /* da qualunque punto libero */ }
composable("editor", backSwipe = FluidBackSwipe.Off) { /* niente dito: solo tasto e back di sistema */ }
```

**Con `Anywhere`: chi consuma vince.** Non parte il back da:
- un tasto (`FluidPressGrip.HoldsFinger`: i tasti consumano gli spostamenti, `clickable` il contatto): un trascinamento orizzontale che parte su un tasto e' del tasto;
- il segmentato, anche dal segmento gia' scelto (la goccia), dalla 3.0.1;
- una riga, una card o un messaggio **cliccabili**: `clickable` consuma il contatto, e il riconoscitore lo legge come «un figlio se l'e' preso»;
- uno slider (non passa mai la mano), un interruttore;
- una lista che scorre di lato **finche' non e' al suo inizio**: da li' offre il resto del dito alla pagina (`FluidPageNestedScroll`, solo con `Anywhere`).
Il back «ovunque» parte quindi dove nessuno prende il dito (il fondo, il testo, i titoli) e **sempre dal bordo**. Un primo movimento contro l'uscita o in verticale (oltre la soglia di movimento) abbandona; con `Anywhere`, se un pager o una riga potrebbero tornare al loro inizio, il riconoscitore resta a guardare.
Un gesto che parte nella **riga dei controlli della barra** (sopra `statusBars + FluidScreenDefaults.ControlRowHeight`, 46 dp) e' dei suoi tasti: mai il back (serve anche al menu delle azioni, che si sceglie trascinando).

**Comportamento del riconoscitore** (sull'host, **mai sulla pagina che si muove**: dentro un layer traslato le posizioni sono relative al layer e una pagina che insegue il dito vedrebbe il dito fermo):
- la corsa e' `dito − punto di contatto`, verso l'uscita, a partire dal fotogramma che supera la soglia di movimento (`touchSlop`; quella di Robolectric e' 32 px): dito e bordo della pagina restano alla distanza che avevano al contatto. LibrePods accumulava i delta dopo la soglia e la pagina restava indietro di una soglia;
- preso il dito, consuma tutto nel passaggio `Initial`: i figli vedono il gesto consumato e lasciano. Mentre la pagina e' del dito il resto orizzontale si beve (niente stiramento di overscroll sotto una pagina che si sposta, niente lancio della riga quando la pagina la lascia);
- la velocita' si misura come `draggable` (anche i campioni storici di un evento), nelle coordinate dell'host che non si muove, ed e' quella che passa alla molla;
- se il gesto si interrompe (l'host esce dalla composizione, il puntatore sparisce) decide la distanza.

**Trappole.**
- Un'app che aveva messo `EdgeOnly` per i propri gesti (mappe, pager, griglie in selezione) puo' toglierlo; una che voleva il gesto ovunque nella 3.0.0-3.0.2 deve ora passare `Anywhere` (3.0.3, **cambia al tatto**).
- Con `Anywhere` una lista fatta di tasti o di righe cliccabili non si tira indietro dal mezzo: voluto. Per il back si parte dal bordo.
- Una pagina con `Off` si muove comunque col **gesto di sistema** (e' il sistema che lo da'): `Off` spegne solo il dito dentro l'app.
- Il test del «da qualunque punto» deve chiedere `Anywhere` (di serie e' il bordo).

**Versione.** 3.0.0: `Anywhere` di serie, 3.0.1: segmentato che tiene il dito, 3.0.3: `EdgeOnly` di serie.

## Il back passa dal dispatcher: BackHandler e conferme

Il rilascio col dito, oltre la soglia, manda al dispatcher di navigationevent lo stesso «indietro completato» che il sistema manda a fine gesto. Risponde il **gestore abilitato registrato per ultimo**:

- **l'host si registra prima delle pagine**, quindi sta sotto i loro `BackHandler`. Un `BackHandler` (o un `PredictiveBackHandler`) abilitato dopo l'host risponde per primo: la pagina torna sotto il dito con la molla dell'annullo, il gestore gira (una volta) e decide.
  Un editor che chiede conferma la chiede quindi anche al dito. Vale anche per i gestori dell'engine (ricerca aperta, menu, modali), che si registrano dopo.
  **Conta quando il gestore entra in composizione, non quando si abilita**: `enabled` non lo sposta nella pila. Per questo i modali e il menu che si
  trasforma compongono il loro gestore solo mentre sono aperti: un gestore sempre composto alla radice resta sotto a un host annidato o a una pagina aperti dopo l'avvio;
- senza gestori risponde l'host: la pagina esce, `onBack()` e la molla;
- **sotto la soglia nessun gestore gira**: e' un gesto annullato;
- un gestore che toglie la pagina da se' (un «salva e chiude») la fa uscire con la pila accorciata una volta sola: la molla riprende da dove era arrivata;
- un gestore **registrato prima dell'host** (piu' in alto nell'albero, composto prima) sta sotto di lui e il dito toglie la pagina lo stesso;
- **l'host risponde solo davanti** (4.0, R37 · E-108, richiesta di Pampa Archive): il suo gestore è acceso solo con l'host
  davanti (`LocalFluidRouteFront` di chi lo contiene) **e** una pagina da togliere. Dentro `FluidTabPages` (e
  `FluidAdaptiveNavigation` con un `FluidNavHost` per scheda) ogni scheda nascosta resta composta con la sua pila: fino alla R36
  il suo host restava acceso e, se registrato dopo quello della scheda davanti, si prendeva il suo Indietro (in Sfoglia
  `/Download`, in Cerca un risultato: Indietro su Sfoglia chiudeva il risultato invisibile). Il gestore segue il «davanti»
  anche quando la pila non cambia (un cambio di scheda). Vale anche per un host dentro una pagina coperta;
- **l'ordine al ritorno davanti** (R37 · E-108): una scheda che torna davanti con una pagina aperta passa prima della chrome. Il
  «torna alla scheda di prima» della ricerca (il tondo della tab bar, il campo in cima alla pagina di
  `FluidAdaptiveNavigation`) nasce quando si sceglie la ricerca, quindi **dopo** l'host e le pagine della scheda, e vinceva:
  il primo Indietro cambiava scheda invece di chiudere la pagina. Ora la chrome si fa da parte finché un host davanti ha una
  pagina da togliere (l'host lo dice alla chrome della finestra, `LocalFluidChromeController`): l'ordine è i gestori della
  pagina, poi il suo host, poi la chrome. **Contano solo gli host sotto la chrome** (dentro le pagine delle schede), non quelli
  che la contengono (revisione della R37): un `FluidNavHost` di radice con la pagina delle schede in cima e una pagina sotto
  (`[benvenuto, principale]`, o la pila sintetica di un deep link) ha una pagina da togliere **sotto** la chrome, e la prima
  R37 lo contava: il «torna alla scheda di prima» restava spento e Indietro su Cerca chiudeva la pagina di radice. Ora Cerca
  torna alla scheda di prima, come nella R36, e da una scheda alla sua radice Indietro è dell'host di radice (prova
  `R37E108RootHostSearchBackTest`, sample: la tab bar a DSL, la navigazione adattiva sul telefono e sul tablet). L'ordine
  dentro la scheda non cambia: `BackHandler`/`FluidBackHandler` di
  androidx 1.13 tengono il loro posto nella fila anche quando il ciclo di vita si ferma e riparte (si spengono e si
  riaccendono, non rientrano in cima), e l'host, registrato prima delle sue pagine, resta sotto di loro;
- **dal primo fotogramma del ritorno** (4.0, R37.1 · E-135, Pampa Archive): quando una scheda torna davanti, il suo host, il
  ciclo di vita della scheda (a STARTED) e i gestori delle sue pagine si accendono nello stesso fotogramma del «davanti»
  (misurato: l'host non si spegne fino a STARTED, che riaprirebbe il buco in cui Indietro va all'attività). Due cose
  cadevano e sono corrette: la chrome si fa da parte **nell'istante** in cui l'host dice di avere una pagina, anche nel
  fotogramma in cui il suo «torna alla scheda di prima» nasce (prima, con `searchBarContent` anche sopra una pagina aperta,
  per quel fotogramma era accesa sopra l'host e Indietro cambiava scheda); e l'Indietro della selezione, del visore
  (strumento, pannello info) e di «Trova» **entra nella fila quando è composto e si accende col ciclo di vita**, come i
  `BackHandler` di androidx 1.13 (prima entrava a `START` e rientrava in cima a ogni avvio: dopo una pagina sopra e via,
  l'app in sottofondo o un visore aperto con la scheda nascosta, passava davanti al `BackHandler` dell'editor in testa
  allo strumento). Prove `R371E135TabBackFirstFramesTest` e `R371HiddenTabViewerReviewTest` (sample);
- **i gestori dentro una scheda nascosta non rispondono**: i `BackHandler`/`FluidBackHandler` sono accesi solo col ciclo di vita
  a STARTED (anche la selezione: entra nella fila quando è composta, e si accende e si spegne col ciclo di vita al suo
  posto), e in una scheda nascosta (e in una pagina coperta a riposo) è fermo a CREATED; quelli che dipendono anche dal
  «davanti» (la selezione dalla R36, gli editor delle foto e del disegno e i passi dell'accoglienza dalla R37) si spengono anche
  dove il ciclo di vita resta acceso ma la rotta non è davanti (un pannello affiancato non scelto, una pagina in movimento);
- **smontare un `FluidNavHost` non fa cadere l'app** (4.0, F8.67, richiesta M-75 di Pampa Mail). I gestori delle pagine stanno in un
  ramo del dispatcher dell'host; `NavigationEventDispatcher.dispose` di androidx.navigationevent 1.0.0 cade
  (`ConcurrentModificationException`) se il ramo si chiude con due o più gestori ancora dentro, e i gestori composti in
  sotto-composizioni (dentro una `FluidScreen`, un `BoxWithConstraints`, una lista) se ne vanno **dopo** il ramo. Ora il ramo,
  quando esce di composizione (l'host smontato, il dispatcher di sopra cambiato), si spegne subito e si chiude al giro dopo del
  filo principale, quando quei gestori se ne sono andati; se uno resta lo stesso, il ramo resta spento e lo scrive nel log
  (`FluidPages`), senza cadere. L'app non deve più comporre i suoi gestori solo quando servono per evitarlo (resta la regola
  sull'ordine, sopra);
- **senza un proprietario del back non cade niente** (4.0, F8.67, K-07.1 della Fluid Keyboard). In un servizio (una tastiera, un
  overlay) non c'è un'Activity, e `BackHandler` di androidx lancia `IllegalStateException` se non trova né un
  `NavigationEventDispatcherOwner` né un `OnBackPressedDispatcherOwner`. L'engine usa ovunque **`FluidBackHandler`** e
  **`FluidPredictiveBackHandler`**: con un proprietario sono quelli di androidx, identici; senza non fanno niente e lo dicono una
  volta nel log di debug (`FluidBack`). Le app li usano nei loro componenti che possono finire in un servizio. Come dare il back a
  un servizio: [ricette.md](../ricette.md), «Ospitare l'engine in un servizio»;
- dopo un gestore che ha consumato il dito, un gesto senza gestore toglie la pagina di nuovo normalmente;
- una spinta corta e veloce passa dal gestore come una lenta.

**L'ordine del back dell'engine: menu → pannello → selezione → pagina** (3.1.0). Quattro cose possono rispondere al back, e rispondono nell'ordine in cui **entrano in composizione**, l'ultima per prima:
1. **un menu** (il menu che si trasforma, il contestuale di una riga, un foglio, un avviso): compone il gestore solo mentre è aperto;
2. **il pannello laterale** (`FluidDrawer`): compone il suo **all'apertura**, non prima, quindi si chiude prima di una selezione o di una pagina annidata, e un menu aperto dentro il pannello (il contestuale di una riga) si chiude prima del pannello;
3. **la selezione** (`FluidSelectionBackHandler`): attivo solo con una selezione in corso (`FluidSelectionState.isActive`); va composto **dopo** la pagina e l'host di navigazione e **prima** di chi deve avere la meglio (menu, fogli, pannello);
4. **la pagina**: l'host che la toglie, o il `BackHandler` della pagina (la conferma d'uscita).

Il risultato è quello che l'utente si aspetta: con una selezione in corso, il pannello aperto e il menu di una sua riga aperto, il primo back chiude il menu, il secondo il pannello, il terzo esce dalla selezione, il quarto toglie la pagina. Un
`FluidSelectionBackHandler` composto **prima** della pagina fa il contrario: il back chiude la pagina con la selezione ancora accesa (è il bug più facile di questa famiglia). Il back dal bordo passa dal dispatcher come quello di sistema (sezione sopra), quindi con il pannello aperto risponde per primo il
pannello; e **il pannello non si apre dal bordo** (il bordo è del back). Schede: [`menu-modali.md`](menu-modali.md) (`FluidDrawer`), [`contenuto-testo-e-media.md`](contenuto-testo-e-media.md) (`FluidSelectionState`).

**Uso** (la pagina «Bozza» del sample, `PagesDemo.kt`):

```kotlin
composable("bozza") {
  var dirty by remember { mutableStateOf(true) }
  var asking by remember { mutableStateOf(false) }
  BackHandler(enabled = dirty) { asking = true }          // abilitato solo con modifiche da perdere
  FluidScreen(title = "Bozza", onBack = { if (dirty) asking = true else navController.popBackStack() }) { /* … */ }
  if (asking) FluidAlert(/* "Resta" / "Esci" -> navController.popBackStack() */)
}
```

**Trappole.** Un `BackHandler` sempre abilitato su una pagina impedisce al dito (e al sistema) di toglierla: abilitarlo solo quando serve. Una pagina senza dispatcher (host fuori da un'`Activity` con `NavigationEventDispatcherOwner`): niente back di sistema e il dito toglie direttamente.
`FluidBackSwipe.Off` non serve piu' per le conferme di uscita (3.0.1/3.0.3: era la toppa di prima).

## Il back di sistema e il back predittivo

**Cosa fa il sistema.** Con la navigazione a gesti (il KDoc dice Android 14+) arrivano all'app inizio, avanzamenti (con `touchX` e `progress`) e fine; coi 3 tasti, o fino ad Android 13, arriva solo la fine: e' un *tap-back* (l'app toglie la pagina e la molla l'accompagna fuori, `requestBack`).
Il `progress` lo smussa il sistema con una molla sua e lo scala su una sua distanza: **non e' la posizione del dito**. L'host lo ignora per muovere la pagina.

**Cosa fa l'host** (`FluidPageBackHandler`, sullo stesso dispatcher dei `BackHandler` dell'app):
- **la pagina segue `touchX`**. Il verso lo da' il bordo da cui e' partito il gesto (`FluidSwipeEdge`: dal bordo destro la pagina esce a sinistra). L'**ancora** da cui si misura il dito e' il bordo dell'host se tocca il bordo da cui e' partito il gesto (la pagina salta sotto il dito al primo evento: il dito era gia' a qualche pixel dal bordo
  quando il sistema ha riconosciuto il gesto), altrimenti il primo evento (un pannello di dettaglio in mezzo allo schermo: la pagina parte da zero) (`systemAnchor`). La corsa e' `(touchX − ancora) · verso`, mai oltre l'uscita (`systemTravel`);
- **la decisione e' del sistema**: a fine gesto conferma o annulla da se' (`release(decided = ...)`); la velocita' per la molla l'host la misura sui `touchX` con un `VelocityTracker1D`;
- **un dito, un pilota (3.0.4).** Con la navigazione a gesti l'app vede il dito che parte dal bordo finche' il sistema non se lo prende (riceve un annullo del puntatore), e il riconoscitore del bordo puo' aver gia' cominciato a tirare la pagina. Il sistema allora la prende **da dov'e'**:
  l'ancora si sposta perche' il primo evento dia la corsa che la pagina ha gia', invece di farla saltare sotto il dito (fino a 20 dp). Vale anche per una pagina che sta tornando a posto;
- **l'abilitazione** segue la pila: il gestore e' attivo solo con piu' di una pagina.

### Come l'host deduce l'annullo (CHANGELOG 3.0.4)

Il sistema annulla un back con ~200 ms di ritardo: prima riporta il suo `progress` a zero con un'animazione sua, a dito gia' alzato, poi chiama l'annullo. Per non lasciare la pagina ferma un decimo di secondo l'host **deduce l'annullo in anticipo** (`FluidPageMotion.inferSystemCancel`):

```kotlin
// il progresso e' sceso `falls` eventi di fila (almeno SystemCancelFalls = 2) col dito fermo (SystemStillPx = 0,5 px)
// NEL PUNTO PIU' LONTANO del gesto (reach >= farthest - SystemStillPx)
falls >= SystemCancelFalls && reach >= farthest - SystemStillPx
```

**Perche' il punto piu' lontano.** Misurato sull'emulatore (API 37): quando il dito torna verso il bordo il sistema decide che il back non partira' e riporta il suo `progress` a zero con la sua molla **a dito fermo e ancora giu'** (da 0,53 a 0 in sei fotogrammi, `touchX` immobile).
E' lo stesso disegno di un annullo; lo fa anche la molla che smussa il `progress` dopo un passo indietro o il tremolio di un pollice. Fino alla 3.0.3 un evento in calo col dito fermo bastava: la pagina partiva verso casa sotto un dito fermo e il movimento dopo la rimetteva sotto il dito, lo scatto «come indecisa su dove sia il dito».
Nel punto piu' lontano invece il progresso puo' solo salire finche' il dito e' giu': se scende, il dito si e' alzato. Altrove la pagina resta sotto il dito e aspetta la decisione del sistema (l'annullo vero arriva quando la sua molla ha finito).

Dopo un annullo dedotto: se i `touchX` riprendono a muoversi, il dito c'era ancora e la pagina si **riprende da dove la molla l'ha portata**, e da li' la si muove quanto il dito (l'ancora diventa `touchX − corsa · verso`; rimetterla sotto il punto di prima era un salto in avanti). Se invece arriva la conferma del sistema, `systemCommit` porta fuori la pagina da dov'e'.
Il «dito fermo» si misura dal punto in cui si e' fermato, non dall'evento prima: un dito che va piano (meno di mezzo pixel per evento) si sta muovendo.

**Se un'app vede ancora lo scatto.** La pagina che «parte» verso casa a dito fermo dopo un piccolo ritorno e' il difetto della 3.0.3: dalla 3.0.4 e' risolto nell'engine, non c'e' niente da compensare nell'app (e va aggiornata l'engine, non aggiunta una toppa).

## FluidPageHostState: cosa legge l'app durante il back

`isInteractive` e' vero mentre un dito (in-app o di sistema) tiene la pagina; `kind` e' `Back` finche' la molla non arriva a riposo (conferma o annullo compresi); `velocity` e' la velocita' del dito al rilascio e poi quella della molla.
Un back annullato porta `progress` indietro verso 0. Il resto dello stato: [pagine.md](pagine.md), sezione `FluidPageHostState`.

## FluidPageInput (il file)

`ui/page/FluidPageInput.kt` non ha API pubblica: contiene `fluidPageBackSwipe` (il riconoscitore sull'host), `FluidPageNestedScroll` (il passaggio di mano degli scorrimenti), `FluidPageBackHandler` (il back di sistema) e `displayCornerRadii` (gli angoli del display, API 31+).
La nota in testa al file dice cosa e' stato cambiato rispetto a LibrePods (da cui e' portato, GPL-3.0; `LICENSES/LibrePods.md`):

- il riconoscitore sta sull'host, non sulla pagina che si muove;
- corsa = dito − contatto dal fotogramma oltre la soglia;
- i primi 20 dp del bordo reclamano il dito *prima* dei figli; un primo movimento contro l'uscita abbandona; uno scorrimento orizzontale al suo inizio passa la mano;
- il back di sistema arriva dal dispatcher con `touchX` (non `PredictiveBackHandler` col `progress`), cosi' i gestori interni dell'app restano prima di noi;
- il dito dentro l'app, quando conferma, non toglie la pagina: manda al dispatcher lo stesso «indietro» e, se un `BackHandler` risponde per primo, la pagina torna sotto il dito e il gestore decide;
- la velocita' e' misurata e passa alla molla; nessuna vibrazione durante il gesto.

**Chi consuma vince** e' la regola di questo file per `Anywhere` (vedi sopra). La nota che diceva «i tasti non consumano» (3.0.0) era la regola della beta 1, cambiata dopo la beta 2; e' stata corretta nel KDoc e in `docs/03` con la 3.0.1.

## La barra: una per host

**Cos'e'.** Dentro un `FluidPageHost`/`FluidNavHost` la barra non viaggia con la pagina: **una per host, ferma**, sopra le pagine e sotto la chrome dell'app. La pagina la *descrive* (`FluidPageBarSpec`: titolo, tasto indietro, azioni, i numeri del titolo agganciato, il vetro da rifrangere) e l'host la disegna e la fa passare da una pagina all'altra
leggendo tutto in disegno, **senza ricomposizioni per fotogramma**.

**Chi registra.** `FluidScreen` e `FluidCollapsingTopBar` registrano la barra quando c'e' un host (fuori da un host disegnano quella di sempre: nessuna firma e' cambiata). Per una pagina che non e' una `FluidScreen` c'e' `FluidPageChrome`.
Il posto e' `LocalFluidPageBar` (interno): l'host lo da' a ogni pagina; `FluidScreen` fornisce `LocalFluidPageBar provides null` al **suo** contenuto e agli overlay, cosi' una `FluidScreen` dentro un pannello o un foglio disegna la sua barra come sempre.
`FluidListDetailScaffold` a due pannelli fa lo stesso: ogni pannello disegna la sua barra. Piu' registrazioni nella stessa pagina: vince l'ultima. La registrazione avviene **in composizione**, non in un effetto: la barra dell'host si compone dopo le pagine nello stesso passaggio e la vede al primo fotogramma.

### Cosa fa l'host con la barra (`FluidAnchoredBar`, interno)

- **Il vetro vede le due pagine insieme.** Mentre si muovono la barra rifrange la registrazione di tutte e due (`rememberCombinedGlassBackdrop`), ognuna al suo offset vivo, e l'intensita' passa dall'una all'altra: peso `1 − e` alla pagina sopra, `e` a quella sotto, con `e` = frazione d'uscita. Lo stesso impilamento va alla chrome dell'app
  (`FluidChromeController.setTransitionBackdrop`): una barra che rifrangesse una pagina sola mostrerebbe, sotto il vetro, una pagina che sta per essere coperta, e la tab bar non cambia fondale di colpo a meta'. La lettura in disegno fa rifare la cattura a ogni fotogramma del movimento (le pagine si spostano sotto un vetro fermo).
- **Il tono dei tasti fra due schede** (R39-AG5). Durante un passaggio fra pari (`Peer`) i tasti possono restare visibili anche invertendo subito la direzione.
  Quando la barra comincia a leggere i due fondali impilati, il vetro Liquid parte dal tono già mostrato, se misurato. La sonda nuova decide alla sua prima lettura.
  Se cambia lato, corpo e inchiostro seguono [il giro dei piccoli](vetro.md), con un breve calo di contrasto al centro. Con movimento ridotto passano insieme al lato nuovo, senza sfumare.
  La lettura del viaggio resta fuori dalla memoria delle pagine e dalla decisione per le icone di sistema. A riposo ogni pagina ritrova la propria misura (R6-C3c/d).
- **Al primo arrivo fra pari** (R39-AG6/7/8), se la scheda non ha ancora una misura propria, la barra Liquid considera la fase in cui è stata presa l'ultima miniatura del viaggio.
  Conta quale scheda era davanti secondo l'host alla presa, anche quando il dato arriva in ritardo. Il filtro del viaggio può trattenere per un secondo il primo lato scelto.
  Alla posa la barra valuta il dato più recente preso con la nuova scheda davanti, con le soglie della prima lettura e la regola delle tre zone della striscia.
  Se il dato indica il lato opposto a quello trattenuto, la barra completa il cambio di lato. Il passaggio può essere netto.
  Striscia, titolo e comandi restano d'accordo anche quando la lista è già scorsa. La sonda della pagina decide appena è pronta.
  Se il viaggio non ha letto, ha letto soltanto la partenza o il dato ricade fra le due soglie, vale il tema.
  Con movimento ridotto una misura presa a dissolvenza già iniziata, prima che la nuova scheda sia davanti, vale al massimo per la composizione d'ingresso.
  Su due sfondi scuri con tema chiaro il vetro può ancora schiarirsi se manca una misura valida. Nessun timer o sonda aggiuntiva mantiene l'aspetto provvisorio.
  La memoria della scheda e le icone di sistema aspettano la decisione propria. Un cambio di fondale o di tema interrompe l'attesa. Il cambio di tema azzera la memoria (MG-16).
  Lo zoom, il visore e i viaggi avanti e indietro nella pila conservano le proprie regole.
  `R39AG5PeerShadeTest` confronta il corpo e l'inchiostro del comando, il colore del titolo e i parametri della striscia. Copre letture tardive e assenti, ritorno rapido, fondi opposti e lavoro a riposo.
- **Il titolo grande e' contenuto, quello agganciato e' chrome.** Il titolo grande viaggia con la sua pagina, allo stesso pixel (la barra legge `pageOffsetX`/`pageScale` dello stato, la stessa geometria del layer); dove la pagina sopra copre quella sotto la barra lo ritaglia (`upperCoverage`). Il titolo agganciato resta fermo:
  quello che esce sparisce nella prima meta' e scivola di `BarTitleShiftDp` = 16 dp verso l'uscita; quello che arriva compare dal 40% e arriva dallo stesso lato (`barTitleFrame`). Si ferma prima del tasto indietro e delle azioni (misura di `FluidTopBarControls`, 3.0.1).
- **La riga dei tasti resta a qualità piena mentre le pagine si muovono.** Durante una transizione la qualità del vetro scende a `FluidGlassQuality.ScrollingFloor` (0,25) per il vetro della barra sotto e per le pagine, ma non per la riga dei tasti (la superficie che viaggia, il tasto indietro e le azioni: `LocalFluidGlassQuality provides null`): a un quarto della risoluzione il filo dei tasti diventava un filo grigio senza la riga chiara per tutto il viaggio, e un tasto nato durante la transizione compariva col bordo a scatto a pagina posata.
- **Si tocca solo a riposo.** Durante il movimento la riga dei controlli beve tutto prima dei controlli, e il tocco sul titolo (scorrere in cima) non fa niente. Un gesto partito sulla barra e' della barra: mai il back.
- **Misure.** Altezza dell'area = `statusBars` + `FluidScreenDefaults.ControlRowHeight` (46 dp) + `FluidScreenDefaults.GlassFadeTail` (34 dp); la riga dei controlli e' `statusBars + 46 dp`. Il contenuto di una pagina che non e' una `FluidScreen` deve lasciare lo spazio da se'.
- **Colore.** Sotto il contesto di ogni pagina c'e' un `LocalContentColor` di base (`onBackground`): una registrazione che non lo dice ha comunque il testo del fondo, non il nero (3.0.1). Chi lo dice vince.

**Trappole.**
- Disegnare una barra propria sopra il contenuto di una pagina: due barre, e la tua viaggia col dito.
- Un `FluidPageChrome` in una pagina dentro un host **non disegna niente da se'**: si descrive e basta. Fuori da un host si disegna in cima a chi lo chiama (da mettere in un `Box` sopra il contenuto).
- Nessun test dice com'e' il passaggio dal vetro del tasto alla superficie fisica (un lampo di un fotogramma?), il titolo grande in `ShrinkSlide`, la fluidita' della ricattura e il back di sistema su One UI: **si guardano in mano**.

**Versione.** Fase 8 della 3.0. 3.0.1: titolo agganciato che si ferma prima dei controlli, colore di base. `ui.page.FluidCornerRadii` si chiama `FluidPageCorners` (il nome era gia' di Fluid-physics).
Questa sezione vale per il vetro, il titolo e le misure. **I tasti** sono della sezione qui sotto: quelli dichiarati (4.0,
F4A.3) e quelli dello slot `actions` di sempre (M3b). Come viaggiavano nella 3.0 è in fondo alla scheda, «Com'era». Il vetro **nello zoom** è quello di
[pagine.md](pagine.md), «La barra durante lo zoom».

### La barra disegnata dal modello (4.0, F4A.3)

> **Nello zoom dalla sorgente** (F5B.3) la barra fa quello che fa in un push: resta ferma e trasforma i tasti sul tempo
> del piano. Il titolo grande della pagina che arriva viaggia con la sagoma (scala, spostamento orizzontale e verticale) e
> si vede solo dentro; quello della pagina sotto si taglia dove la sagoma lo copre. Vedi [pagine.md](pagine.md), «Lo zoom
> dalla sorgente».

**Cos'e'.** Quando una delle pagine che la barra mostra ha dichiarato la sua barra (`FluidScreen(toolbar = { … })`,
`FluidCollapsingTopBar(toolbar = …)`, `FluidPageChrome(toolbar = …)`; la DSL è in [toolbar.md](toolbar.md)), la
`FluidPageBarSpec` porta il **modello** (`toolbar`) invece della riga delle azioni, e l'host disegna **una barra sola dal
modello**: un elemento per `id`, sul piano flottante (la stessa resa di `FluidScreen`, un contenitore che vive quanto
l'host). È la risposta alle indicazioni di Alessio del 2026-11-11: i tasti **dipendono dalla pagina ma restano al loro
posto e si trasformano** in quelli della pagina d'arrivo, invece di entrare e uscire con lei.

- **Chi dà i tasti alla barra.** La **cima della pila richiesta** (`fluidPageBarPage`, cioè `interactionPage`), non la
  pagina che il dito o la molla mostrano davanti. Un push cambia la pila al tocco: i tasti partono subito verso quelli della
  pagina nuova. Un pop col tasto, lo stesso verso la pagina sotto. **Il gesto indietro** non cambia la pila finché il
  rilascio non conferma (D1, R7 B.7): durante il trascinamento la barra resta quella della pagina in cima (la pagina sotto si
  vede, i tasti no), al rilascio che conferma parte la trasformazione intera, **all'annullo non succede niente**. Un push
  interrotto dal gesto finisce verso la pagina in cima e riparte da dove si trova alla conferma. Un cambio di scheda (D4) è
  un cambio di cima come un altro, sul posto e senza verso.
- **Che cosa si trasforma.** La differenza fra i due modelli (F4A.1) è un **cambio di stato del contenitore**: lo stesso
  `id` è lo stesso vetro (`FluidToolbarGlassId`, ereditato col grafo delle differenze), che resta dov'è; l'indietro comune
  (`FluidToolbarIds.Back`) è **fermo al pixel**; un'icona diversa si incrocia sfocandosi nel vetro fermo, un'icona uguale non
  si tocca (niente lampi: non ci sono più due righe sovrapposte); due tasti che cambiano solo icona **non aprono nemmeno un
  viaggio**; un tasto nuovo **nasce dal fianco del vicino col collo** (D3) o compare per lente se non ha un vicino (l'indietro
  fra radice e figlia, R7 21); uno che se ne va confluisce nel vicino o scompare per lente; un gruppo che cresce o si divide
  è lo stesso vetro che cambia larghezza. **Un tasto nuovo in un vetro che c'era e che si allarga nasce dagli altri** (M5c):
  parte dalla cucitura fra i suoi vicini com'erano prima, si vede dal primo fotogramma e scivola al suo posto mentre il vetro
  si allarga, ritagliato da lui, come in iOS 26 quando cambiano le azioni della barra (il gruppo si allarga e il tasto esce
  dalla capsula). Due vetri che diventano una capsula di tre («Allegato» → «Gruppo» della prova «Barre fra pagine»): il vetro
  di Modifica si allarga, quello di Preferito confluisce in lui, e Condividi esce dal punto in cui si toccano; fino a M5c
  entrava per conto suo a 0,36 T, al suo posto, quando la capsula era già larga e vuota, e sul Tab S9 Alessio lo vedeva
  «comparire dal niente». Compare dal niente solo un tasto che non aveva vetri vicini. Cade il limite
  «solo capsule, al più sei coppie» della barra di prima.
- **Il tempo è quello del piano**, non il progresso della pagina (R7 punto 2): il viaggio parte al push (o al rilascio che
  conferma) e dura quanto dice il piano flottante (300 ms un cambio di contesto, 540 una nascita, 430 una comparsa); un cambio
  che arriva a metà riparte da dove i vetri si trovano.
- **Il titolo agganciato** si scambia **sfocandosi** come le icone (sfocatura uniforme, R7 26 e A9), con un **passo di 8 dp**
  (`FluidPageMotion.BarTitleStepDp`) nel verso della navigazione: quello che arriva viene dal lato da cui arriva la sua
  pagina, quello che esce va dall'altra parte; in un cambio di scheda nessun passo. È sul tempo suo (300 ms, quello del
  contenuto) e riparte da dove si trova (`FluidBarTitleSwap`, interno). La sfocatura vale quanto il titolo è agganciato: il
  **titolo grande è contenuto** e viaggia nitido con la sua pagina, tagliato dove la pagina sopra lo copre. Una barra
  dichiarata senza titolo (`FluidToolbarTitleMode.None`, o un elemento al centro) non ne disegna. Sotto Android 12 lo scambio
  è una dissolvenza senza sovrapposizione; col movimento ridotto il titolo cambia subito.
- **Fotogrammi lunghi fra schede (R39 · AG10).** Fra due barre dichiarate con il titolo grande semplice, il titolo
  già agganciato può finire di comparire dopo che la scheda si è posata. Se un fotogramma salta l'ingresso, lo scambio
  può raggiungere il massimo della sfocatura sulla curva esistente. Per il resto avanza al massimo del passo costante
  dell'engine, applicando la scala delle durate una volta. Così evita sia di saltare direttamente alla fine sia di
  prolungare l'attesa a testo invisibile. La pagina e i tasti mantengono i propri tempi. Restano sul tempo di prima
  le barre miste, le ricerche, i selettori del titolo, i sottotitoli e i centri occupati. Il movimento ridotto conserva
  la dissolvenza senza spostamento. Con le animazioni di sistema disabilitate il cambio è immediato.
- **Gli inset del titolo seguono il bersaglio**, non il fotogramma: la misura d'arrivo dei gruppi del modello
  (`FluidToolbarExtent`), così il titolo non balla mentre un gruppo cambia larghezza.
- **I comandi** sono quelli della pagina della barra (la cima richiesta): la barra è una, nel contesto di quella pagina
  (`context`: tema, `ViewModel` della voce, host dei modali), e non serve bere i tocchi della pagina che esce.
- **Le pagine con lo slot `actions` di sempre** (M3b, scelta di Alessio del 28/11: la comparsa delle barre «in tutte le
  barre»). Le loro azioni, e l'indietro in un host che non disegna dal modello, stanno **sul piano flottante**: una riga sola,
  quella della pagina della barra, in un contenitore suo (`FluidGlassBarRow`, interno), nel contesto di quella pagina. Cambiare
  pagina è cambiare i pezzi del contenitore, sul tempo del piano e non sul progresso della pagina: chi compare **cresce dal
  suo centro** (da 0,6, ~300 ms, le icone sfocate alla loro misura quando il vetro è a metà), chi se ne va da solo va
  leggermente verso il centro e svanisce, il tasto toccato che se ne va (l'indietro premuto) esce **come il «play»**. Le
  azioni di sempre non hanno un `id`: l'identità di un vetro è il suo **posto** nella riga, contato da ognuno dei due capi
  (`fluidGlassBarRowIds`). L'indietro comune a due pagine resta fermo, il vetro all'estremo destro di una pagina è lo stesso
  all'estremo destro dell'altra (l'icona si incrocia sfocandosi nel vetro fermo: la vecchia esce con R7 mentre la nuova
  entra sfocata alla sua misura; fino a M3c la nuova ereditava l'aspetto nitido della vecchia e cambiava nel fotogramma del
  tocco), e solo i posti in più o in meno compaiono e
  spariscono. La distanza di fusione è zero: a riposo ogni tasto è la lastra di sempre. Il gesto indietro non tocca i tasti
  finché non è confermato (D1), come nella barra del modello. Fino a M3 la riga per pagina si incrociava in dissolvenza col
  progresso del dito e il vetro lo portava una superficie sola di Fluid-physics (`FluidBarJourney`, sopra), coi semi di un
  pixel dell'engine 3: sul tablet i tasti nascevano e morivano da un puntino, anche l'indietro toccato. Quella strada resta
  per i confronti (`FluidPageBarLegacyRow.onPlane = false`, interno). **Dalla prima barra dichiarata che mostra, l'host
  disegna dal modello per sempre** (`FluidPageBarTargetMemory.hostModel`): una pagina di sempre porta nel modello solo il suo
  indietro (lo stesso `id` delle pagine dichiarate) e le sue azioni restano nella riga sul piano; accanto a una pagina
  dichiarata i due vetri compaiono e se ne vanno dal centro, ognuno nel suo contenitore. Così la barra del modello si monta
  una volta per host, non a ogni passaggio (ogni montaggio è un fotogramma senza indietro): quell'unico passaggio è da
  guardare in mano (backlog).
- **La variante che segue il dito** (solo per le prove, `FluidPageBarDiagnostics.gestureFollowsFinger`, spenta di serie): mentre
  il dito tiene la pagina una superficie di Fluid-physics porta i vetri della pagina in cima su quelli della pagina sotto col
  progresso del gesto (accoppiati per identità, al più otto) e le icone si incrociano in dissolvenza, come la barra di prima;
  è la strada B di R7, da mostrare ad Alessio accanto a quella di serie. La galleria la accende dalla prova «Barre fra pagine»
  (`--es gallery.page toolbarpages --es pages.follow true`).

**Trappole.**
- Un `id` diverso per lo stesso tasto in due pagine (un `"more"` qui e un `"menu"` là): sono due tasti, uno muore e uno nasce.
  Lo stesso tasto ha lo stesso `id` in tutte le pagine.
- Un'icona che cambia senza un `id` stabile (un `id` calcolato dall'icona) non si incrocia: rinasce.

**Versione.** 4.0 (F4A.3).

## FluidPageChrome

**Cos'e'.** La barra di una pagina che non e' una `FluidScreen`: titolo agganciato, tasto indietro, azioni, e il vetro se c'e' una registrazione da rifrangere.

**Firma essenziale.**

```kotlin
@Composable fun FluidPageChrome(
  title: String,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,                 // null: niente tasto indietro
  backdrop: GlassBackdropState? = null,         // senza: barra trasparente, titolo e controlli sul contenuto
  barTint: GlassTint? = null,                   // di serie GlassDefaults.barTint()
  toolbar: (FluidToolbarScope.() -> Unit)? = null, // 4.0: la barra dichiarata, vince su actions
  actions: @Composable RowScope.() -> Unit = {},
)
```

**Uso.**

```kotlin
composable("impostazioni") {
  Box(Modifier.fillMaxSize()) {
    FluidPageChrome(title = "Impostazioni", onBack = { navController.popBackStack() }, toolbar = {
      button("cerca", FluidIcons.Search, "Cerca", onClick = cerca)
    })
    // contenuto: padding in alto = statusBars + FluidScreenDefaults.ControlRowHeight
  }
}
```

**Comportamento.** Dentro un host registra la sua specifica (`morphState = null`: non c'e' titolo grande, solo quello agganciato, sempre «docked»; senza `onTapTitle`) con `context = currentCompositionLocalContext`: le azioni si compongono nella barra dell'host ma vedono quello che vedevano nella pagina (tema, `ViewModel` della voce, host dei modali).
Fuori da un host disegna la barra da se' (vetro con intensita' 1 se c'e' `backdrop`). Il colore del titolo e dei tasti e' `onBackground` **prima** di registrarsi, come fa `FluidScreen`: una pagina senza `FluidScreen` non ha mai detto il colore del testo, e fuori da una `Surface` valeva nero (titolo nero sul tema scuro, 3.0.1).

**Non usarlo quando.** La pagina e' una `FluidScreen` (registra da sola).

Con `toolbar` (4.0, F4A.3) la barra è **dichiarata** come in `FluidScreen`: dentro un host i tasti restano al loro posto e
si trasformano in quelli della pagina d'arrivo (sopra, «La barra disegnata dal modello»); fuori i gruppi stanno sul piano
flottante, e `onBack` aggiunge l'indietro se la barra non dichiara un `back` o un `close`.

**Versione.** Dalla 3.0 (fase 8); colore del testo dalla 3.0.1; `toolbar` dalla 4.0 (F4A.3).

## I token di FluidPageMotion

Costanti e funzioni pure; **un orologio solo**: ogni cosa che si vede e' funzione di `travel`. Le molle vivono qui e non in `FluidMotion` (sono di un componente solo; diventeranno token quando le useranno altri). Tutti i valori sono dal sorgente:

| costante | valore | cosa governa |
|---|---|---|
| `BelowParallaxFraction` | 1/3 | quanto arretra la pagina sotto, in frazione della larghezza |
| `EdgeZoneDp` | 20 dp | la zona del bordo che reclama il dito prima dei figli |
| `CommitFraction` / `CommitCapDp` | 0,35 / 180 dp | oltre questa frazione (col tetto) un rilascio lento conferma |
| `FlingDpPerSecond` | 400 dp/s | la spinta che decide da sola, nei due versi |
| `ShrinkTravelFraction` / `ShrinkAmount` | 0,30 / 0,10 | `ShrinkSlide`: il primo 30% della corsa rimpicciolisce (fino al 90%) |
| `ShrinkExitFraction` | 1,25 | dove finisce la corsa di `ShrinkSlide` ed `Expand`, in larghezze |
| `ExpandInitialScale` | 0,91 | da dove parte `Expand` |
| `CardElevationDp` | 36 dp | l'ombra della carta |
| `CardThresholdPx` | 0,5 px | sotto questa corsa niente angoli ne' ombra |
| `SystemStillPx` / `SystemCancelFalls` | 0,5 px / 2 | il dito di sistema fermo; eventi di fila per dedurre un annullo (3.0.4) |
| `FrontHandoff` | 0,5 | la pagina sopra resta «davanti» fino a meta' uscita |
| `ResponsePageSeconds` | 0,34 s | risposta della molla delle pagine (`ResponsePage` = `FluidMotion.stiffnessForResponse(0,34)`) |
| `VisibilityThresholdPx` | 0,5 px | le molle lavorano in pixel |
| `BarTitleShiftDp` | 16 dp | lo spostamento di lato del titolo agganciato |

Funzioni pure utili a chi scrive un test o una shell: `page()` e `pageReturn()` (le due molle, `DampingChrome`), `exitTravel`, `exitFraction`, `inAppTravel`, `systemTravel`, `systemAnchor`, `systemDirection`, `inferSystemCancel`, `backRelease`, `pageFrame`, `belowParallax`, `belowOffset`, `pageIsFront`, `peerFrame`, `pageCardRadii`, `classifyStackChange`,
`barMorph`, `barIconAlpha`, `barTitleFrame`, `barPieceJourney`. Tipi: `FluidPageFrame(translation, scale)`, `FluidPageCorners`, `FluidSwipeEdge` (`Left`, `Right`, `None`), `FluidStackChangeKind` (`None`, `Push`, `Pop`, `Replace`, `Peer`), `FluidStackChange`.

## Cosa e' verificato dai test

- `FluidPageMotionTest` (`engine-ui`, puri, 31 casi): la corsa del dito e di sistema (ancora sul bordo o sul primo evento, bordo destro), l'annullo dedotto, la regola del rilascio con tetto in dp e spinta nei due versi, larghezza zero, gli stili (`Slide`, la continuita' di `ShrinkSlide` a 0,30 W e a 1,25 W, `Expand`),
  nessun buco fra la pagina sotto e quella sopra (anche con la sopra rimpicciolita), il davanti che passa di mano a meta', gli angoli solo dove l'host tocca un angolo, la classificazione della pila (anche i pari che vincono sul push), il passo fra schede (13%, 150 ms), il morph dei tasti, le icone che non si leggono insieme, il titolo agganciato, l'accoppiamento dei pezzi, le molle criticamente smorzate.
- `FluidPageHostTest` (`sample`, Robolectric, 26 casi, schermo 360 dp a densita' 2): dal bordo e da un punto qualunque (con `Anywhere`) la pagina sta sotto il dito a ogni fotogramma; il default e' il bordo; il back di sistema con un `progress` volutamente storto segue `touchX`; conferma e annullo di sistema; i rilasci lenti sotto e sopra il 35%;
  spinta corta, spinta indietro oltre meta'; la velocita' del dito nella molla; il tasto indietro con corsa monotona; il salto di piu' pagine; il tasto indietro della barra uno e fermo al pixel; il titolo grande che viaggia con la sua pagina; riga che scorre di lato che passa la mano o scorre prima; cursore e segmentato che non portano mai indietro; un gesto che parte sulla barra e' della barra; RTL; animazioni ridotte; la bozza con modifiche che chiede al dito.
- `FluidPageBackHandlerTest` (12): `BackHandler` e `PredictiveBackHandler` attivi rispondono al dito oltre la soglia, la pagina torna con la molla, sotto soglia non gira, un gestore che toglie la pagina da se', uno spento non cambia niente, uno registrato prima dell'host sta sotto, il back di sistema con e senza gestori.
- `FluidPageSystemBackTest` (4): col dito fermo dopo un passo indietro la pagina resta sotto il dito; il dito che torna verso il bordo la porta con se' anche quando il sistema azzera il progresso; un annullo vero si riconosce ancora in anticipo; il back di sistema che prende un gesto gia' partito nell'app continua da dove e' la pagina.
- `F8p67NavHostDisposeTest` (`sample`, Robolectric, F8.67): smontare l'host con due gestori dell'app in sotto-composizioni e la ricerca dichiarata, cambiare il dispatcher di sopra (il back arriva ancora alla pagina) e ricreare l'attività, senza cadere; il difetto di androidx sul dispatcher nudo. `FluidPagesDispatcherTest` (`engine-ui`, puri): il ramo si spegne subito, si chiude dopo i suoi gestori, una volta sola, e non cade con un gestore rimasto o col padre già chiuso. `F8p67NoBackOwnerTest` (`sample`, K-07.1): «Chiedi ad Aria» e il menu che si trasforma si aprono e si chiudono in una finestra senza proprietario del back; `F8p67FluidBackHandlerTest`: con un proprietario `FluidBackHandler` e `FluidPredictiveBackHandler` sono quelli di androidx, senza scrivono una riga di debug e non cadono.
- `FluidPageStateRestorationTest` (3): lo stato della pagina in cima e di quella coperta sopravvive alla ricreazione dell'Activity (`FluidNavHost` anche a due ricreazioni di fila, `FluidPageHost`).
- `FluidPeerNavigationTest` (3): le schede non si accumulano nemmeno quando la partenza non c'e' piu'; una figlia si chiude passando a un'altra scheda; la scheda sotto una figlia si ritrova con la sua voce e quella in cima non cambia.
- `FluidPageFractionTest` (2): `fractionToward` a riposo, in movimento (mai fuori da 0..1) e fermo fra pagine dello stesso lato. `FluidNavHostPageColorTest` (4): `pageColor` di serie, colorato, trasparente, `Unspecified`.
- Collegati ma di altre schede: `ExternalGroupDriveTest` e `FluidChromeTransitionTest` (la superficie Fluid-physics guidata da fuori e il fondale di transizione della chrome).
- **La barra disegnata dal modello (F4A.3).** `FluidPageBarModelTest` (`engine-ui`, puri, sullo stato vero dell'host con la sua molla): la pagina della barra è la cima richiesta a ogni fotogramma di un push (mentre la corsa passa per molti punti), di un pop col tasto, di un push interrotto dal gesto, di un cambio di scheda; il gesto tenuto al 25/50/75/95% non cambia i tasti, l'annullo nemmeno, la conferma una volta sola; la pagina di sempre accanto a una dichiarata porta solo l'indietro; una pagina non ancora composta non cambia i tasti; lo scambio del titolo (sfocato, col passo, che riparte da dove si trova, subito col movimento ridotto); gli inset. `FluidPageMotionTest`: il passo del titolo e le coppie per identità della variante che segue il dito. `FluidToolbarPagesTest` (`sample`, Robolectric, la prova «Barre fra pagine»): due tasti che cambiano solo icona sono gli stessi pezzi del piano, fermi al pixel, senza viaggio; un tasto che diventa due fa partire il viaggio col push, mentre la pagina corre, i tre puntini restano lo stesso vetro col contenuto nitido, il tasto nuovo nasce dal loro fianco e l'indietro compare per lente; il gesto col dito vero non cambia i tasti finché tiene la pagina, l'annullo non fa niente e la conferma li trasforma; due pagine con le `actions` di sempre non hanno vetri del modello.
- **Non provati**: gli scorrimenti annidati oltre quelli in `FluidPageHostTest`, due host affiancati, `Expand` a livello di host (la sua geometria e' coperta dai test puri), e tutto cio' che e' fotogramma (si guarda in mano, sul dispositivo).

## Dove guardare

| file (`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/page/`) | cosa c'e' dentro |
|---|---|
| `FluidPageInput.kt` | `fluidPageBackSwipe` (riconoscitore dell'host), `FluidPageNestedScroll`, `FluidPageBackHandler` (back di sistema, annullo dedotto, ripresa), `displayCornerRadii` |
| `FluidPageBar.kt` | `FluidPageBarSpec`, `FluidPageBarSlot`/`FluidPageBarRegistration` (il registro), `FluidBarPieceSink`/`FluidBarPiece` (i pezzi di vetro) |
| `FluidPageAnchoredBar.kt` | `FluidAnchoredBar` (vetro, titoli, tasto indietro, azioni, viaggio dei pezzi con `FluidBarJourney`) e `FluidPageChrome` |
| `FluidPageMotion.kt` | i token e le funzioni pure |
| `FluidPageHostState.kt` | `beginDrag`, `dragTo`, `release`, `confirmThroughDispatcher`, `systemCommit`, `commit`, `requestBack` |

Il resto della famiglia (host, `FluidNavHost`, migrazione, vecchio): [pagine.md](pagine.md).

## Correzione 3.0.7: comandi durante il movimento

I controlli della barra rispondono alla cima della pila richiesta anche durante push, pop e passi
fra schede. Le azioni della pagina uscente continuano a disegnarsi, ma non ricevono input e sono
escluse dalla semantica. Anche titolo e back risolvono il callback della pagina corrente al momento
del tocco. Non cambia il blocco degli input del corpo della pagina uscente.

## Com'era: i tasti fra due pagine nella 3.0

Non vale più per le app: dalla 4.0 i tasti stanno sul piano flottante (sopra, «La barra disegnata dal modello»). Questa
strada resta nel codice solo per i confronti (`FluidPageBarLegacyRow.onPlane = false`, interno), e in parte per la variante
che segue il dito delle prove.

- **Il tasto indietro e' uno, mai ricreato.** Se ce l'hanno tutte e due le pagine sta fermo al pixel, sempre intero; fra radice e figlia nasce (o si spegne) da un **seme** di un pixel; il suo alpha segue `barIconAlpha`.
- **I tasti di vetro diventano quelli della pagina accanto.** Durante il moto il vetro del singolo tasto si spegne e una superficie sola di Fluid-physics, guidata da fuori (`FluidPhysicsState.driveExternally(from, to, progress)` fra gruppi di lastre), porta i pezzi della pagina che esce su quelli della pagina che arriva.
  L'accoppiamento (`barPieceJourney`) va dall'esterno verso l'interno: la prima azione da destra con la prima da destra, il tasto indietro col tasto indietro; chi resta senza compagno lo riceve come seme. **Oltre sei pezzi**, o con un controllo che non e' una capsula di vetro, le icone si incrociano e basta.
  Il raccordo fra le lenti e' piccolo (4 dp) di proposito: ai due capi i pezzi devono essere i tasti, separati come a riposo.
- **Le icone non si leggono mai insieme.** `barMorph(e)`: fermo nel primo e nell'ultimo 10% (un dito appena posato non deve gia' deformare i tasti), poi una smoothstep; le icone della pagina sopra se ne vanno presto (`1 − m/0,35`), quelle della sotto arrivano tardi (`(m − 0,25)/0,5`).
  La staffetta del vetro toglie solo il materiale del singolo tasto, lasciando disegnare l'icona: azzerare l'intensita' di `glassSurface` nasconde anche il contenuto e lascia cerchi vuoti per tutto il viaggio.
- **Il passaggio di consegne fra i tasti e la superficie che viaggia è una decisione sola** (4.0, `journey.active`), letta da tutte e due le parti nella stessa composizione: la superficie la legge nella composizione della barra e disegna col valore di quella composizione, i tasti la leggono nella stessa passata e montano o tolgono il proprio vetro. In ogni fotogramma il vetro lo disegna o la superficie o il tasto, mai nessuno dei due e mai tutti e due, e il vetro torna ai tasti **quando la loro forma è ferma**, non quando la pagina dietro finisce di posarsi. Col materiale nuovo i tasti fermi e la superficie che viaggia sono lo stesso vetro, quindi il passaggio non si vede. Prima i segnali erano due, cambiati in fotogrammi diversi: all'arrivo restava un fotogramma di sole icone, alla partenza uno con due vetri. Il nodo della superficie che viaggia è allargato di quanto arriva la sua ombra (`glassTravelShadowReachDp`), perché col materiale nuovo l'ombra si vede solo dentro il nodo. Regola e verifica: [../regole.md](../regole.md), «Il passaggio di consegne fra il vetro che viaggia e il vetro fermo». Sul Tab S9, dopo il giro di correzione, il vetro c'è in tutti i push e i ritorni sul lato destro della barra. Fra due pagine che hanno entrambe il tasto indietro il suo disco non sparisce più (mancava per 84–108 ms sul tema scuro, 41–42 sul chiaro); sul lato sinistro il rivelatore contava 3 fotogrammi vuoti prima di quella correzione, e la conferma sul tablet è della sessione finale.
- Pagine con un numero diverso di azioni: i tasti si trasformano (era la demo: una, due, tre azioni); oltre sei pezzi nessun viaggio. Non e' un difetto.
