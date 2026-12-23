<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/menu-modali.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Menu, pop-up, fogli, avvisi, notifiche

Tutto quello che l'app mette **sopra** la pagina per un momento: un menu di voci, un pannello che nasce da un tasto, un
foglio che sale dal basso, una pagina intera per un compito, un avviso con due pulsanti, una conferma, un messaggio
che compare in alto. La famiglia sta in `engine-ui` (`ui/fluid/`) e ha un'idea sola: **il vetro sta dentro la
composizione dell'app**. Una finestra di piattaforma (`Dialog`, `ModalBottomSheet`) non può leggere il `GraphicsLayer`
della pagina, quindi non può rifrangerla: dipinge un gradiente. Per questo i pannelli non sono finestre: si
*dichiarano* dove vivono i dati (un portale) e si *disegnano* alla radice (un host), sopra la tab bar.

Modello mentale, in due frasi: **un portale dichiara, un host disegna** (per i pannelli, i fogli, gli avvisi e i
menu), e **un tasto che apre qualcosa diventa quella cosa** (la sagoma viaggia dal tasto al pannello e torna: non
c'è mai una seconda finestra che compare accanto). La famiglia è legata a Fluid-physics (la sagoma che viaggia: vedi
[fluid-physics.md](fluid-physics.md), che qui non si spiega), al vetro (`panelOptics`, `panelTint`) e all'aptica
(`FluidHapticEvent`: «una vibrazione per momento», in [regole.md](../regole.md) e [aptica.md](aptica.md)).

## I file della famiglia

| file | contiene |
|---|---|
| questo (`menu-modali.md`) | l'host e il portale; le presentazioni che nascono da una sorgente (popover, avviso, conferma) con la modalità e il velo; il foglio di vetro coi detent (`FluidGlassSheet`), che sale e scende sempre dal basso; `FluidSheetScaffold`, `FluidConfirmSheet`, `FluidAlert`, `FluidConfirmationDialog`, `FluidPromptAlert`, il foglio deprecato; il pannello laterale (`FluidDrawer`) e il foglio data e ora (`FluidDateTimeSheet`). La pagina che nasce da una card è in [pagine.md](pagine.md) |
| [menu-liquidi.md](menu-liquidi.md) | i menu: quello che nasce da un tasto o da un gruppo della barra (il viaggio in tre tempi, le voci nella lente), la struttura (fila di simboli, sottomenu, ordine, voci che lasciano aperto), il contestuale (sollevamento, sfondo, anteprima), la scelta col dito |
| [notifiche.md](notifiche.md) | `FluidNotificationHost`, la card che si tocca, si apre e si lancia via |

Catalogo delle firme: [api/menu-modali.md](../api/menu-modali.md) (e [api/fluid-physics.md](../api/fluid-physics.md) per
`FluidMorphMenuButton`).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| far scegliere fra due versioni di un elemento cambiate su dispositivi diversi («Risolvi conflitto»: tieni questa, l'altra, tutte e due) | `FluidVersionChoiceSheet` del modulo opt-in `engine-revisions` → [../moduli/revisions.md](../moduli/revisions.md) |
| un menu di voci da un tasto il cui **unico** mestiere è il menu («Ordina», «Altro») | nella barra in alto `toolbar { action(id, icon, label) { voci } }`; in pagina `FluidMorphMenuButton(opensOnTap = true)` → [menu-liquidi.md](menu-liquidi.md). `FluidBarAction(actions, opensOn = FluidMenuOpensOn.Tap)` solo fuori da una barra dichiarata |
| un tasto con un'azione sua *e* un menu nascosto | `toolbar { action(id, icon, label, onClick = …) { voci } }`, o `FluidMorphMenuButton` di serie: il tocco è l'azione, il **tenuto premuto** apre il menu |
| un menu che usa il vetro di **tutto il gruppo** di una barra dichiarata | `toolbar { group(…) { action(id, icon, label) { voci } } }` → [menu-liquidi.md](menu-liquidi.md) |
| un menu con la fila di simboli in cima, un sottomenu, voci che lo lasciano aperto, o le prime voci vicino al dito | `FluidMenuActions(order, elementSize) { … }` e i campi `children`, `subtitle`, `keepsMenuOpen` di `FluidContextAction` → [menu-liquidi.md](menu-liquidi.md) |
| un menu su una riga di lista | `FluidListRow(contextActions = { … })` |
| un menu su una card o una vista qualunque, che non ha un click suo | `Modifier.fluidContextMenu(actions = { … })` |
| un menu su un elemento che gestisce già i suoi click | `rememberFluidContextMenu` + `Modifier.fluidContextMenuAnchor` + `open()` dal suo click lungo |
| un menu contestuale che solleva un'**anteprima diversa** dall'elemento, o con una **forma** sua | `preview = { … }` e `previewShape = …` di `Modifier.fluidContextMenu` o di `rememberFluidContextMenu` (4.0) → [menu-liquidi.md](menu-liquidi.md) |
| un pannello di **contenuto** che nasce da una riga o da un tasto | `FluidGlassModalPortal(origin = …)` + `Modifier.fluidExpandOrigin` |
| un popover che **prende il posto del suo tasto** e ci rientra | `FluidGlassModalPortal(source = …)` (sotto 600 dp diventa un foglio, salvo `compactAdaptation = FluidCompactAdaptation.Popover`) |
| un pop-up di contenuto senza origine | `FluidGlassModalPortal` con `origin` nullo (si apre al centro) |
| un foglio dal basso con testata, corpo che scorre e tasti fermi | `FluidGlassModalPortal(presentation = Sheet)` con dentro `FluidSheetScaffold` |
| un foglio con **altezze di riposo** (a metà, in cima), che il dito porta su e giù e che in cima diventa una pagina | `FluidGlassSheet(visible, onDismissRequest, detents = setOf(Medium, Large))` |
| un foglio che lascia la pagina **attiva** finché sta basso (una mappa, un lettore) | `FluidGlassSheet(…, undimmedUpTo = FluidSheetDetent.Medium)` |
| un pannello che **nasce dal tasto** che lo apre e ci rientra | un popover, `FluidGlassModalPortal(source = …)`: un foglio sale e scende sempre dal basso (M1; il `source` dei fogli è superato e ignorato) |
| una pagina che **nasce dalla card** toccata e ci torna, anche col dito | `composable(…, transition = FluidPageTransition.Expand, zoomSource = { … })` → [pagine.md](pagine.md) |
| una conferma con un corpo («Eliminare 12 elementi?» e l'elenco degli effetti) | `FluidConfirmSheet` |
| una conferma compatta **sopra il comando** che l'ha aperta («Elimina») | `FluidConfirmationDialog(source = …)` (senza sorgente: al centro, con Annulla) |
| un pannello laterale modale con le sezioni, le cartelle o gli account su una finestra stretta | `FluidDrawer` + `rememberFluidDrawerState` (aperto **solo da un tuo tasto**; sezione «Il pannello laterale») |
| far scegliere una data e un'ora, con proposte rapide («Domani alle 9») | `FluidDateTimeSheet(visible, onDismissRequest, onConfirm, quickOptions)` (sezione «Il foglio data e ora»); solo un giorno, un intervallo o un calendario nella pagina: [date.md](date.md) |
| far scegliere una voce da elenchi lunghi raggruppati con ricerca e badge (es. 380 formati con «Consigliati», lingue, cartelle; R38 · E-116) | `FluidSearchPickerSheet(visible, onDismissRequest, sections, query, onQueryChange, onPick, badges)` (usa `FluidGlassSheet`, `FluidSearchField` e i tipi di `FluidExpandableSearch`, rispettando la regola del fuoco di E-108 bis) |
| un avviso breve con due o tre pulsanti (UIKit) | `FluidAlert` con `FluidAlertAction`; con `source = …` esce dall'elemento che lo apre |
| chiedere una riga di testo (rinomina, valore) | `FluidPromptAlert` |
| una pagina intera per un compito con più di tre campi | `FluidGlassModalPortal(presentation = FullScreen)` |
| delle **storie** a tutto schermo sopra la tab bar (un riepilogo, le novità, il Wrapped), senza barra, che vanno avanti da sole | `FluidStories` (F8.99) → [storie.md](storie.md): una pagina intera senza la sua pagina, nell'host |
| un messaggio transitorio, in alto, che scade (in basso, vicino al pollice, se ha un «Annulla»: F8.106) | `FluidNotificationHost` → [notifiche.md](notifiche.md) |
| un messaggio che resta nella pagina | **non è di questa famiglia**: `FluidInlineMessage` |
| un avviso che deve stare sopra *altre finestre di piattaforma* (una tastiera, un foglio di sistema) | `FluidAlert(inHost = false)` (il `Dialog`) |
| **non così**: `FluidSheet` | deprecato: con un host delega al foglio di vetro, senza è un `ModalBottomSheet` che dipinge |
| **non così**: `FluidGlassMenuButton` | deprecato → `FluidMorphMenuButton` + `FluidMorphMenuHost` |
| **non così**: un `FluidAlert` con un modulo dentro | un avviso è stretto (280 dp) e centrato: per i campi un foglio o una pagina intera |
| **non così**: `Modifier.fluidContextMenu` su un elemento con `clickable` | il click consuma il gesto e il menu non parte mai: serve il controller |

**R36 · Un host dentro un foglio (M-145a).** Un `FluidGlassModalHost` che non parte dall'origine della finestra (dentro un `FluidGlassPageSheet` o il foglio di un visore) è supportato: la scelta delle voci di un menu e dei pulsanti di un avviso lavora in pixel della radice, come il pannello di vetro e il dito, e il tocco sceglie la voce che si vede.

## Sorgenti delle transizioni

Dichiara il riquadro di partenza nel punto in cui viene misurato. Costruisci il riferimento con la stessa coppia
`id` e `namespace` quando serve a un menu, a un popover o a uno zoom.

```kotlin
val namespace = rememberFluidGlassNamespace()
val source = remember(noteId, namespace) { FluidTransitionSource(noteId, namespace) }
val cardShape = ContinuousCornerShape(FluidRadius.Card)

Box(Modifier.fluidTransitionSource(noteId, namespace, shape = cardShape)) {
  // Contenuto della nota.
}
```

`source.resolve()` legge sul thread UI un riquadro in pixel nella radice Compose della sorgente e una forma per
quella taglia. Per animare tra un portale e una vista usa la stessa radice. La forma di serie è un rettangolo.
Se due nodi posati condividono la stessa identità, il primo disponibile vince. Quando esce, il successivo già
posato prende il suo posto. Un cambio pagina può rendere la sorgente indisponibile anche se la composizione
resta viva sotto la nuova pagina.

Per l'andata leggi la geometria prima di cambiare lo stato che toglie la sorgente. Al ritorno usa una nuova lettura
per tenere conto dello scorrimento, della misura e della pagina corrente. Per lo zoom di ritorno,
`resolve(includeCoveredPage = true)` può trovare una vista ancora posata nella pagina sotto. Il risultato `null`
permette al componente che presenta di usare il proprio ripiego.
Per i comandi dichiarati vedi [la toolbar](toolbar.md#le-sorgenti-delle-transizioni-f5a1).

**La sorgente consumata.** Una presentazione che nasce da una sorgente la **prende in prestito**: finché è in scena la
sorgente non si disegna, e torna a disegnarsi nel fotogramma in cui la sagoma ci rientra. Le due cose non si vedono mai
insieme. Vale per il popover, l'avviso e la conferma (la faccia del tasto si spegne mentre la goccia si raccoglie) e per
la pagina dello zoom; non per i fogli, che salgono dal basso e lasciano il tasto dov'è (M1, 28/11). Un tasto singolo della barra cede anche il vetro del piano; un tasto dentro un
gruppo cede solo la sua faccia, e la capsula del gruppo resta (come in Mail). Il modificatore nasconde ciò che gli sta
**dopo** nella catena, quindi va messo in testa (prima di `clip`, fondo e contenuto). A riposo non disegna e non misura
niente di suo.

## Regola trasversale: un portale dichiara, un host disegna

### Montare l'host (una volta, alla radice)

L'app crea lo stato e lo fornisce con un `CompositionLocal`; l'host sta **sopra** il contenuto (e sopra la tab bar) e lo
stesso vale per gli altri due host. Sul modello del `GalleryActivity` del sample:

```kotlin
val modalHost = rememberFluidGlassModalHostState()
val morphMenu = rememberFluidMorphMenuState()
val notificationHost = rememberFluidNotificationHostState()

CompositionLocalProvider(
  LocalFluidGlassModalHostState provides modalHost,
  LocalFluidMorphMenuState provides morphMenu,
  LocalFluidNotificationHostState provides notificationHost,
) {
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().fluidGlassModalObscured()) { /* la pagina e la tab bar */ }
    FluidGlassModalHost(state = modalHost, backdrop = backdrop)
    FluidMorphMenuHost(state = morphMenu, backdrop = backdrop)
    FluidNotificationHost(state = notificationHost, backdrop = backdrop, modifier = Modifier.align(Alignment.TopCenter))
  }
}
```

`backdrop` è quello che l'host rifrange: **il fondale della chrome, che contiene la pagina intera** (nel sample
`chrome.activeBackdrop`). `FluidGlassModalHost(backdrop = null)` è ammesso — senza fondale lo scrim diventa un velo
quasi opaco (nero con alpha 0,92) e i pannelli il loro ripiego pieno — ma è lo stato dei test, non quello di un'app.

L'ordine in `Box` conta: l'ultimo disegnato sta sopra. Il sample mette l'host dei modali, poi quello del menu che si
trasforma, poi le notifiche. **Un host che non c'è non è un errore**: è la causa di quasi tutti i «non si apre».

### Cosa succede senza host

| componente | senza `FluidGlassModalHost` in scope |
|---|---|
| `FluidGlassModalPortal` | ritorna subito: **non disegna niente, non fallisce, non avvisa** |
| `FluidConfirmSheet` | come il portale: non si apre |
| `FluidAlert` / `FluidPromptAlert` | ripiego sul `Dialog` di piattaforma (vetro dipinto) |
| `FluidSheet` (deprecato) | ripiego sul `ModalBottomSheet` |
| `FluidGlassSheet` | come il portale: non si apre |
| `FluidConfirmationDialog` | ripiego sul `Dialog` di piattaforma, con le azioni e Annulla |
| `FluidBarAction(actions)`, `Modifier.fluidContextMenu`, `FluidListRow(contextActions)` | il menu non si apre (e `open()` ritorna `false`: nessun colpo `Open`) |
| `FluidMorphMenuButton` senza `FluidMorphMenuHost` composto | il menu non si apre e non vibra; con `opensOnTap` il tocco non fa **niente** (non chiama nemmeno `onClick`) |

`FluidGlassModalHost` non compone niente finché non ha voci registrate: una voce si registra anche da chiusa (in un
`DisposableEffect` del portale), e una voce chiusa e finita di uscire non disegna nulla e costa una animazione di un
float. Un **menu** dell'host (contestuale o `Expand`) dalla 4.0 (F7.30) resta invece composto fra un'apertura e l'altra,
parcheggiato e senza vetro: vedi «Il menu tenuto pronto» in [menu-liquidi.md](menu-liquidi.md). **Una voce mai aperta non anima niente** (R4): fino a R4 il pannello animava la dissolvenza da 0 a 0 appena la
voce arrivava, e per tutta la sua durata si componeva intero e nascosto (velo, vetro, contenuto), un centinaio di
millisecondi a ogni portale nuovo: a ogni `FluidPickerRow` che entra in una lista che scorre, a ogni pagina che ne
dichiara uno. Le prove: `PampaiPagesR4Test` (`sample`), e `PampaiPagesCostR4Test` per il costo nel moto.

### Il fuoco, il back, la semantica

- **Back.** Ogni layer aperto ha un `PredictiveBackHandler` (il pannello e il menu) o un `BackHandler` (l'avviso): vince il
  più recente, perché l'host compone le voci ordinate per `openedAt`. Il back predittivo arretra lo scrim (fino al
  60%) e rimpicciolisce il pannello (10%, 6% per il foglio); a gesto completato chiama `onDismissRequest`; annullato,
  torna com'era. `FluidGlassModalHostState.dismissTop()` fa la stessa cosa da codice.
  Con il modale aperto, i gestori di Indietro delle pagine sottostanti di `FluidNavHost` aspettano.
  Il contenuto del modale mantiene i propri gestori, compreso il ritorno da un sottomenu.
- **La chiusura chiamata è l'ultima passata** (F8.116, FY-52 di Fluidify). Back, velo e `dismissTop()` chiamano
  l'`onDismissRequest` dell'ultima composizione del portale, anche quando è un riferimento a una funzione locale
  (`onDismissRequest = ::close`): la voce tiene `onDismissRequest`, `origin`, `content` e `footer` per identità
  (`referentialEqualityPolicy`). Fino alla R31 li teneva per uguaglianza, e per Kotlin due riferimenti alla stessa
  funzione locale sono uguali anche se catturano valori diversi: restava la chiusura della prima composizione. Si vedeva
  solo con una chiusura che controlla qualcosa catturato (il Wrapped di Fluidify: «è ancora l'apertura di adesso?»).
- **Voci in pila.** «Più recente» = aperta per ultima, non dichiarata per ultima. Un menu aperto da dentro un modale
  sta **sopra** il modale, non lo sostituisce.
- **Un foglio sopra l'altro (R39 · E-176).** Con lo stesso `FluidGlassModalHost`, il secondo foglio lascia il primo
  visibile e scurito. Il vetro legge anche i colori e il contenuto del primo, fino alla fine della chiusura.
  Vale sia per `FluidGlassSheet` sia per `FluidGlassModalPortal(presentation = FluidGlassModalPresentation.Sheet)`.
  Il portale mantiene l'altezza del contenuto. Non serve impostare `mode` o montare un secondo host.
  Sul secondo foglio senza `paneTint` il velo del vetro è più fitto per proteggere il testo secondario
  (bianco almeno al 92% in chiaro, nero almeno al 76% in scuro). Il velo dietro il foglio resta al 23% o al 31%.
  Vale anche per un foglio sopra una pagina `FullScreen`, come le informazioni sopra un visore: è quasi pieno, non più
  trasparente come un foglio da solo. Con un `paneTint` dell'app la pellicola fitta non c'è: il contrasto lo garantisce
  chi sceglie la tinta.
  Il foglio sceglie la pellicola quando entra e la tiene finché non è uscito, quindi l'ordine di chiusura non conta: se
  quello sotto si chiude per primo, quello sopra resta com'è. Un foglio aperto al posto di uno che esce nasce già da
  foglio singolo. Per scambiarne due chiudi il primo e apri il secondo **nello stesso aggiornamento di stato**: se il
  secondo si apre anche un fotogramma prima, nasce sopra l'altro e resta quasi pieno finché è aperto. Prova
  `R39AA1StackedSheetOrderTest`.
  Un `FluidAlert` nell'host sopra una pagina `FullScreen` vede la pagina aperta, comprese le modifiche di un editor.
  Il dialogo in una finestra di sistema (`inHost = false`) segue le regole della piattaforma.
- **Il colore del testo (R39 · E-179).** Dentro un foglio, un menu o un avviso leggi `MaterialTheme.colorScheme` e
  `LocalContentColor`: seguono quello che il testo ha davvero sotto, e non c'è niente da accendere. Sotto la cima di un
  `FluidGlassSheet` è il vetro, che sopra il nero si fa scuro anche sul tema chiaro; in cima è la pagina piena del tema; nel
  menu dal tasto, nel menu contestuale e nell'avviso è la loro pellicola, chiara sul tema chiaro anche sopra il nero. Lì
  il messaggio dell'avviso, i sottotitoli e il rosso di «Elimina» puntano a 4,5:1. Il vetro usa la cella più scura
  che ha letto e tiene un margine per le fasce sottili che la miniatura può perdere. Per questo anche su una pagina
  uniforme quei colori possono scurirsi. Nei menu Liquid in tema chiaro aperti dal tasto, dal gruppo o con il gesto
  contestuale, la sonda del pannello inclina leggermente la griglia per cogliere anche le righe orizzontali. I punti
  restano 4.096. Con una trama dello stesso passo e inclinazione, le fasce possono ancora sfuggire alla sonda.
  Sulle trame la tinta del pannello può variare un poco. Per i sottotitoli e il rosso di una voce, una fascia
  scura isolata aumenta il margine di contrasto in base alla lettura corrente. Questo margine aggiuntivo si annulla
  sul fondo uniforme. Per il rosso di un’azione distruttiva, in una riga o in una tessera, resta un limite prudente.
  Con la sonda del menu attiva il calcolo considera al massimo il primo gradino sopra il nero dietro
  la pellicola. La scritta e l’icona che segue il suo colore appaiono quindi di un rosso più scuro anche
  sul fondo uniforme. Le icone con un colore proprio e i sottotitoli conservano regole distinte. Sulle trame
  allineate la misura di un sottotitolo può ancora scendere sotto 4,5:1 anche da fermo.
  Se lo sfondo cambia di colpo, il testo può scendere sotto 4,5:1 fino
  alla lettura successiva e al disegno con il nuovo colore. La stima usata dal menu non misura ogni pixel.
  Salendo e scendendo fra i detent il colore passa una volta, in dissolvenza. Un colore scritto a mano resta quello.
- **Fuoco e TalkBack.** Ogni layer è un `isTraversalGroup` + `focusGroup` con un bersaglio da 1 dp che prende il fuoco
  all'apertura di un compito **modale**: senza, il primo movimento da tastiera o D-pad finiva nella pagina sotto. Un compito
  in parallelo (il popover dalla sorgente, la conferma sopra il comando, un foglio sotto `undimmedUpTo`) non lo prende: la
  pagina resta raggiungibile, perché è davvero usabile. `paneTitle` (o `LocalFluidLabels.current.actions`, «Azioni», per i
  menu) è l'annuncio del pannello. Il bersaglio da 1 dp dell'host e quello del cassetto **non sono nodi di TalkBack**
  (R39, A11-E27: `hideFromAccessibility()`; prima TalkBack ci si fermava, «senza etichetta»); il fuoco della tastiera ci
  arriva come prima. Quello dei menu è in `FluidMenuLayer` (R39-J). Nelle prove di un'app: a modale o cassetto aperto i
  nodi con `HideFromAccessibility` sono uno in più (la pagina **e** l'ancora); per trovare la pagina si cerca il nodo
  nascosto che la contiene (`hidden and hasAnyDescendant(…)`), non «l'unico nodo nascosto».
- **Il pannello modale come su iOS** (R39, P-74; richiesta di PampAI col menu «+» della barra di scrittura). Un pannello
  dell'host che blocca la pagina (popover **modale**, foglio, pagina intera, avviso) con la tastiera:
  - all'apertura il fuoco entra nel contenuto, sul primo elemento (in modalità tocco resta sul bersaglio da 1 dp: un campo
    di testo aprirebbe la tastiera a schermo);
  - il Tab gira dentro il contenuto e non arriva mai alla pagina sotto (Maiusc+Tab all'indietro); le frecce non escono.
    Vale anche dopo che un campo ha lasciato il cursore («Fine», «Cerca», `clearFocus()`): il campo lo perde, e il fuoco
    aspetta sul bersaglio da 1 dp del pannello;
  - si ferma la navigazione, non l'app: un `requestFocus()` su un campo della pagina passa anche a modale aperto, con
    tutte e due le firme di `fluidGlassModalObscured`. È il caso di «Rispondi», che chiude il foglio e porta il cursore
    nella pagina nello stesso tocco;
  - al rilascio **Esc** segue **Indietro**. Il foglio torna indietro di una pagina alla volta e rispetta
    i gestori interni, per esempio la conferma prima di scartare una bozza. Un Esc che il contenuto ha già usato alla
    pressione (un campo che chiude i suggerimenti) non chiude anche il pannello. Vale anche come **primo tasto dopo il
    dito**: con un modale aperto toccando, il cursore può essere rimasto nel foglio o nella pagina sotto, o non essere da
    nessuna parte, ed Esc chiude comunque il modale in cima. Anche un **menu**: Esc chiude lui, o torna dal sottomenu al
    menu di prima, e il foglio da cui è nato resta;
  - **dentro un foglio a pagine** il fuoco segue la pagina in cima: vedi
    [`FluidSheetPages`](#le-pagine-dentro-un-foglio-fluidsheetpages-40-f810);
  - alla chiusura il fuoco torna al tasto che ha aperto il modale, **se la pagina porta
    `fluidGlassModalObscured(descendants = true)`** (vedi sotto): è quel contenitore a ricordarlo. Torna al figlio diretto
    del contenitore che aveva il fuoco: se il tasto sta dentro un altro gruppo di fuoco (una lista che scorre), il fuoco
    torna al gruppo, cioè al suo primo elemento, a meno che quel gruppo porti `Modifier.focusRestorer()`. Un pannello
    aperto sopra un altro (un avviso sopra un foglio) ridà il fuoco al pannello sotto, mai alla pagina.
  Il popover **parallelo** (quello con la sorgente, di serie) resta com'era: non prende il fuoco e lascia la pagina. Per
  TalkBack il popover modale con la pagina nascosta coi figli è l'unica cosa che si legge, nell'ordine: il primo passo è nel
  contenuto, e il tasto che l'ha aperto (sotto) non si raggiunge finché è aperto. Come funziona: due sentinelle da 1 dp ai
  capi del contenuto (l'ancora prima, una seconda dopo), su cui il fuoco passa con `moveFocus`; solo API pubbliche di
  Compose. Prove: `R39ModalFocusTest`, `R39EscapeBackTest`, `R39P74PopoverKeyboardTest`, `R39P74PopoverReturnFocusTest`
  (tutte con le due firme di `fluidGlassModalObscured`) e `R39P74PopoverTalkBackTest` (`sample`).
- **La pagina sotto** va nascosta all'accessibilità con `Modifier.fluidGlassModalObscured()` (da mettere su quello che
  sta sotto l'host): un pop-up traslucido che lascia camminare il fuoco nella pagina è peggio di uno opaco, perché la
  pagina si vede e niente avvisa che non è raggiungibile. La nasconde solo mentre è aperto un compito **modale**, e smette
  **nell'istante in cui si chiede la chiusura**: va bene per l'accessibilità, è sbagliato per quello che il pannello ha
  preso in prestito dalla pagina (per quello c'è `isOnScreen`).
- **Quale delle due firme** (R39, A11-E6). `Modifier.fluidGlassModalObscured()`, quella di sempre, nasconde solo il
  contenitore (vedi «Cosa vuol dire nascosta»): resta identica, per le app che hanno prove o strumenti che leggono i nodi
  della pagina a modale aperto. `Modifier.fluidGlassModalObscured(descendants = true)` è quella da usare nelle app nuove e
  dove conta TalkBack: a modale aperto la pagina esce dall'albero **coi figli**, come la chrome dell'engine, e torna alla
  chiusura; in più il contenitore è un gruppo di fuoco in cui Tab e frecce non entrano finché un modale blocca la pagina, e che
  ridà il fuoco al tasto che ha aperto il modale (P-74, sopra). Con `descendants = false` è la firma di sempre. Un popover
  parallelo non nasconde niente con nessuna delle due. Prova: `R39A11E6ObscuredDescendantsTest` (`sample`); le firme in
  `R39ModalObscuredCompatTest` (`engine-ui`).
- **La barra delle schede si nasconde da sé** (4.0, F8.48, richiesta M-56 di Pampa Mail). `FluidFloatingTabBar` (e quindi
  `FluidTabBar`) e `FluidTabRail` stanno di solito **accanto** alla scatola delle pagine, non dentro: con un menu o un
  modale aperto le schede e il tondo («Scrivi») restavano nell'albero di TalkBack, dietro il menu. Ora, con un
  `FluidGlassModalHost` in scope, escono dall'albero dell'accessibilità **coi loro figli** mentre è aperto un compito
  **modale**, e tornano alla chiusura. Lo stato dell'host si osserva dal nodo della semantica, non in composizione: aprire
  il menu non ricompone la barra.
  Le altre cose dell'app che stanno fuori da `fluidGlassModalObscured()` restano da coprire a mano.
- **Cosa vuol dire «nascosta»** (F8.48). In Compose 1.10 `hideFromAccessibility()` rende invisibile il nodo che lo porta,
  **non i suoi figli** (`SemanticsNode.isHidden` non guarda i genitori). `fluidGlassModalObscured()` lo mette sul
  contenitore della pagina: chi legge l'albero saltando i rami invisibili (`agent-device`, UiAutomator) non vede la
  pagina, ma le righe restano nell'albero, e nelle prove di Compose si trovano anche col modale aperto. Resta così di
  proposito: toglierle cambierebbe le prove di tutte le app. La pillola e il rail, invece, a modale aperto escono
  dall'albero coi loro figli. Che TalkBack non arrivi alle righe della pagina dietro un menu va provato sul telefono.
- **Colore del testo.** L'host sta alla radice, fuori da una `Surface`, dove `LocalContentColor` vale nero: ogni host
  fornisce `onSurface` (dalla 3.0.1), quindi un `Text` nudo nel pannello è leggibile anche sul tema scuro
  (`FluidHostContentColorTest`).
- **Parole.** Le etichette che l'engine dice da sé (`close`, `actions`, `notification…`) vengono da `LocalFluidLabels`,
  italiano di serie.

### Le sezioni `Trace` dei modali in Perfetto (R39, FY-73)

Ogni voce dell'host (pannello, foglio, popover, menu, avviso) apre tre sezioni **asincrone** (`Trace.beginAsyncSection`,
da API 29; prima niente), con lo stesso identificativo (il `cookie`, sempre nuovo, uno per ogni apertura):

| Sezione | Da | A |
|---|---|---|
| `fluid.modal.open` | la richiesta di apertura (la voce diventa visibile) | la richiesta di chiusura |
| `fluid.modal.firstFrame` | la richiesta di apertura | subito dopo il primo fotogramma disegnato col modale |
| `fluid.modal.close` | la richiesta di chiusura | la fine dell'uscita (niente più pixel sullo schermo) |

A tracciamento spento (`Trace.isEnabled()` falso) non parte nessuna chiamata: la sola spesa è quella lettura, una volta
all'apertura e una alla chiusura, mai per fotogramma. Si chiude solo quello che si è aperto.

**Come leggerle.** Le sezioni sono dell'app (`TRACE_TAG_APP`): nella configurazione di Perfetto (o di
`record_android_trace`) serve la categoria dell'app, cioè `atrace_apps: "<pacchetto>"` (o `"*"`) nel blocco
`linux.ftrace`. Le sezioni asincrone compaiono come tracce **del processo**, non del filo: in ui.perfetto.dev sotto il
processo dell'app, una riga per nome (Perfetto mette su righe diverse le sezioni con lo stesso nome che si accavallano,
per esempio un menu aperto sopra un foglio). Il `cookie` non si vede nel nome: per legare le tre sezioni dello stesso
modale si guarda la sovrapposizione nel tempo, o si interroga la tabella `slice` (le sezioni asincrone stanno in
`process_track`, una traccia per nome e cookie). Per esempio, quanto costa il primo fotogramma di ogni modale:

```sql
select s.ts, s.dur / 1e6 as ms
from slice s join process_track t on s.track_id = t.id
where s.name = 'fluid.modal.firstFrame' order by s.ts;
```

`firstFrame` contiene la composizione, la misura e il disegno del contenuto del modale (il costo dell'app) e del vetro
(il costo dell'engine): dentro, le sezioni sincrone del filo principale (`Choreographer#doFrame`, `Compose:recompose`, e
quelle del vetro, `FluidGlass.start`, `FluidGlass.step`) aiutano a separare le due parti. `close` dice quanto dura
l'uscita animata.

**I nomi dei composable.** Perché Perfetto mostri anche i nomi delle funzioni `@Composable` (la «composition tracing»
di Android), è l'**app**, non l'engine, che:
- aggiunge `implementation("androidx.compose.runtime:runtime-tracing")` (la versione viene dal BOM di Compose; serve un
  dispositivo con API 30 o più);
- prima di registrare, accende il tracciamento nel suo processo con
  `adb shell am broadcast -a androidx.tracing.perfetto.action.ENABLE_TRACING <pacchetto>/androidx.tracing.perfetto.TracingReceiver`
  (Android Studio lo fa da sé nel profilatore);
- registra con la sorgente `track_event` nella configurazione di Perfetto, oltre alle categorie di `atrace`.
Non servono flag di compilazione nuovi: il compilatore Compose di Kotlin 2.x scrive i marcatori di traccia di serie
(`includeTraceMarkers` è vero di serie nel plugin `org.jetbrains.kotlin.plugin.compose`); un'app che li avesse spenti li
riaccende con `composeCompiler { includeTraceMarkers = true }` nel suo `build.gradle.kts`. L'engine non tocca queste
impostazioni. Prove: `R39FY73ModalTraceUnitTest` (`engine-ui`, tracciatore finto) e `R39FY73ModalTraceTest` (`sample`,
`ShadowTrace` acceso e spento).

### Aptica, movimento ridotto

I portali **non suonano niente**: un momento, un colpo, e il momento è il tocco su quello che ha aperto (che ha già
il suo). Fanno eccezione i menu (`Open`, `Tick`, `Tap`: vedi [menu-liquidi.md](menu-liquidi.md)) e i pulsanti di un
`FluidAlert` nell'host (`Tick` per pulsante attraversato, `Tap` alla scelta).

Con le animazioni di sistema a zero (`LocalFluidMotionPolicy.current.reducedMotion`) ogni layer arriva e se ne va senza
viaggiare: le molle diventano `snapTo`, il foglio non scorre (resta solo il trascinamento col dito), il menu e
l'avviso sono presenti o assenti.

### Un cambio di tema non chiude niente (4.0, F8.82)

Un menu, un pop-up, un foglio o un avviso aperto mentre cambia il tema (chiaro e scuro, accento, vetro, grandezza del
testo, contrasto: l'utente, il sistema o Pampa Store) **resta aperto, allo stesso posto**, e cambia colori sul posto, come
i menu di iOS quando cambia l'aspetto. Niente da fare nell'app: l'host dei modali può stare anche dentro `FluidTheme`. Fino
alla F8.82 un cambio del vetro o del testo fra «di serie» e «scelto» ricomponeva l'app da capo, e il modale aperto
spariva (o, se lo teneva aperto lo stato dell'app, ripartiva dalla sua sorgente). Prova: `F8p82ThemeChangeModalsTest`
(il menu dell'avatar fatto con `item(…, menu)`, il menu «Altro», `FluidGlassMenuButton`, `FluidAlert`, `FluidGlassSheet`).

### Lo stato dentro un modale sopravvive alla ricreazione (4.0, F8.29)

Un `rememberSaveable` scritto **dentro** il contenuto di un modale dell'host (un foglio, un pop-up, un avviso, una pagina
intera, le pagine di un `FluidSheetPages`) torna com'era quando l'attività si ricrea: una rotazione in un'app senza
`configChanges`, il tema scuro, la lingua, la finestra divisa. Come su iOS, dove una rotazione non rifà niente: il campo
scritto in un foglio resta scritto, il benvenuto resta al passo a cui era, la pagina interna del foglio resta aperta.

- **Il modale deve tornare in scena.** Lo decide l'app: il `visible` (o l'`item`) del portale sta in un
  `rememberSaveable` o in un ViewModel. Con un `remember` il foglio dopo la ricreazione è chiuso, e lo stato che aveva si
  butta. Per un `item` che non sta da solo in un `Bundle` serve il suo `Saver`: per il foglio di condivisione
  `rememberSaveable(stateSaver = FluidShareItem.Saver) { mutableStateOf<FluidShareItem?>(null) }` (F8.29b, vedi
  [condivisione.md](condivisione.md)). Sul tablet il 28/11 la scena della galleria lo teneva in un `remember`: con
  «Non conservare attività» il foglio aperto su «Opzioni» spariva al ritorno da Home.
- **Come.** L'host dà a ogni voce un nome che dopo una ricreazione è lo stesso: il punto in cui il modale è dichiarato
  (`currentCompositeKeyHashCode` nel portale) e un numero per due modali nati nello stesso punto. Il contenuto sta in un
  `SaveableStateHolder` dell'host con quel nome. Fino a F8.29 la chiave del layer era l'oggetto della voce, nuovo a ogni
  ricreazione, e lo stato si perdeva senza errori: il benvenuto ripartiva dal primo passo, un campo scritto si svuotava,
  `FluidSheetPages` tornava alla prima pagina.
- **Al suo posto, senza rifare l'entrata** (M1b, R5 W2 Opus 2; scelta del 29/11). Un modale che era in scena quando
  l'attività si è salvata e lo è di nuovo al primo fotogramma dopo la ricreazione parte **al suo posto**: il foglio in
  cima (o al detent dove l'aveva lasciato il dito), il velo già scuro, l'avviso posato. Prima le molle dell'host
  nascevano a zero e ogni modale rifaceva la sua entrata (il visore risaliva dal fondo a ogni rotazione di PampAI e di
  Pampa Mail). Il segno «era in scena» si salva col nome della voce (`rememberFluidModalRestored` nell'host), il detent
  di riposo del foglio col suo stato (`FluidSheetRestMemory`); una voce che dopo la ricreazione nasce chiusa parte come
  sempre. I menu (contestuale, `Expand`) no: si chiudono come prima.
- **Il detent si salva per quello che è** (R6-C3, review R6 W3, Sol 3 e Sol 1): il tipo e il suo valore, non la sua
  posizione fra i detent. Ruotando, `Medium` (52% della finestra) e un `Height(200.dp)` si sorpassano, e la posizione
  salvata da M1b era un altro detent (il foglio piccolo di «Presentazioni» tornava a 200 dp). Se il detent di prima non
  c'è più fra quelli dichiarati, il foglio va alla scelta di serie: quella dell'app, o il più basso. Si salva anche quando
  il foglio sta al detent scelto dall'app, e se dopo la ricreazione l'app ne chiede un altro (una scelta tenuta in un
  `remember`, che riparte dal suo valore iniziale) il foglio resta dov'era e **glielo dice** con
  `onSelectedDetentChange`, una volta. Un'app che tiene da sé il detent lo salva con
  `rememberSaveable(stateSaver = FluidSheetDetent.Saver)`.
- **Chiuso, si butta.** A uscita finita il contenuto esce dalla composizione e non lascia niente: alla prossima apertura
  parte da zero, come prima. Lo stesso per un portale tolto dalla composizione, e per una voce che dopo la ricreazione
  nasce chiusa (lo stato trovato col suo nome era di un modale che l'app non ha riaperto).
- **Due modali nello stesso punto** (una lista senza `key`) si distinguono per posizione, come i `rememberSaveable` di
  una lista senza `key`. In una lista che cambia, la `key` di Compose attorno al portale tiene ogni stato col suo
  elemento.
- **Cosa resta all'app.** Un `remember` dentro il modale riparte, come ovunque: quello che deve tornare va in
  `rememberSaveable`. Quello che deve restare anche **fra una chiusura e l'altra** (una bozza) si salva dove il modale è
  dichiarato. `FluidDateTimeSheet` e il foglio di condivisione salvano ancora lì la loro scelta: per la rotazione non
  serve più, e resta perché funziona e si azzera da sé a una nuova apertura.
- **I modali che dichiara l'engine lo fanno da sé** (R5, C2). Dove è l'engine a dire «aperto» e a tenere il campo, il
  foglio torna aperto col testo scritto: «Rispondi» (`FluidQuickReply`: il testo, per destinatario), «Cosa ricordo di
  te» (`FluidMemoryPage`: la correzione o il ricordo nuovo col suo testo, e le due conferme di «Dimentica»), il catalogo
  dei modelli (`fluidAiSettingsSection`: il foglio aperto, la ricerca e i filtri), «Segnala un problema»
  (`rememberFluidFeedbackState`: il foglio o la capsula della cattura, la bozza intera, il foglio Condividi; la
  segnatura aperta no, la sua immagine sta solo in memoria), la domanda scritta nel dock di Aria
  (`FluidAssistantDock`), la conferma di «Ripristina tutto» del Laboratorio (`FluidLabPage`, trovata da C3). Il foglio
  degli arrivi tiene anche il **lavoro**: il salvataggio in corso non si interrompe
  (vedi [../moduli/share-in.md](../moduli/share-in.md)). Prima tenevano tutto in un `remember`, come «Rinomina» prima
  di F8.29b: una rotazione in PampAI o in Mail chiudeva il foglio e buttava il testo.
- **I segreti non si salvano.** Una password o una chiave scritta in un campo (la password di uno ZIP, la chiave di un
  servizio di Aria) resta in un `remember`, apposta: il `Bundle` dello stato salvato Android lo può scrivere sul disco
  quando chiude il processo. Dopo una ricreazione quel campo è vuoto, ed è giusto.
- **Costo.** Niente a fotogramma. Ogni voce registrata ha nell'host un `SaveableStateProvider`, composto una volta; nel
  `Bundle` va solo lo stato dei modali aperti.

### La trappola: le lambda composable sono contenitori mutabili

È la prima cosa da sapere sui modali. Una lambda `@Composable` passata a una funzione è **un contenitore
per call-site** il cui corpo il compilatore sostituisce *sul posto* a ogni ricomposizione. Quindi:

- `FluidGlassModalPortal(visible = scelto != null) { Dettaglio(scelto!!) }` **non sopravvive alla propria chiusura**:
  nel fotogramma in cui `scelto` torna `null` il contenuto compone *niente*, e il pannello esce come un taglio
  secco, col testo già sparito mentre lo scrim sta ancora sfumando. Il sintomo è «il pop-up si chiude a scatto».
- La forma giusta è l'overload a `item`: il portale **tiene lui l'ultimo valore non nullo** e continua a passarlo
  alla lambda per tutta l'uscita. I valori sopravvivono a una chiusura (liste di azioni, rettangoli, titoli); la
  lambda no.
- `FluidConfirmSheet` congela da sola titolo, frase ed etichette (un `"Eliminare ${scelto?.nome}?"` non diventa
  «Eliminare ?» mentre esce) ma **non** `icon` e `content`, che sono lambda composable e si rileggono vive: se
  dipendono dall'oggetto da confermare, apri il portale a `item` e usa `FluidSheetScaffold` direttamente.
- Lo stesso vale, per costruzione, per il `content` di un `FluidAlert`: titolo, messaggio e azioni sono valori e
  restano per l'uscita, il `content` si rilegge vivo e se legge uno stato che il chiamante azzera nell'istante in cui
  toglie l'avviso, l'uscita lo mostra vuoto.

## Presentare dalla sorgente

Il popover, l'avviso, la conferma e la pagina dello zoom fanno la stessa cosa: **la sorgente diventa la presentazione, e
la presentazione torna sorgente**. I fogli no: un foglio dal basso entra ed esce sempre dal basso (M1). Non c'è un fotogramma in cui si vedono tutte e due. Si chiede
passando una sorgente (`source = …`, una `FluidTransitionSource`: sopra, «Sorgenti delle transizioni»); senza, ognuno fa la
strada di prima («Il ripiego», sotto).

### Il viaggio del popover, dell'avviso e della conferma

È il viaggio del menu dal tasto ([menu-liquidi.md](menu-liquidi.md), «Il viaggio in tre tempi»), sulla stessa finestra di
Fluid-physics:

1. **Raccolta.** La sorgente si raccoglie sul posto in una goccia e la sua faccia (il glifo, l'etichetta) si spegne mentre
   la goccia si stringe. La faccia della sorgente e il testo del pannello non sono mai leggibili insieme: le loro finestre
   di visibilità sono disgiunte in tutti e due i versi.
2. **Viaggio.** La goccia va verso il centro d'arrivo e il pannello si apre attorno a lei. Il contenuto è dentro dal primo
   fotogramma in cui c'è un corpo, **sfocato e piegato dalla lente del contenuto** (`GlassContentLensEffect`, come le voci
   del menu), e si mette a fuoco mentre il vetro si posa.
3. **Posa.** Il vetro si ferma senza un secondo rimbalzo e il testo diventa nitido.

Al congedo la forma rientra nel contorno della sorgente, l'inchiostro del pannello se ne va prima che la faccia torni, e la
sorgente riprende a disegnarsi nel fotogramma in cui il viaggio finisce. Un congedo chiesto a metà apertura riparte dalla
sagoma che si vede, con lo slancio che ha. Il dato di un sovraccarico `item` resta mostrato per tutto il ritorno; la
sorgente si legge all'apertura e vale per il ritorno, anche se il chiamante smette di passarla quando chiude.

| | popover | conferma | avviso |
|---|---|---|---|
| dove si posa | accanto alla sorgente | **sopra** il comando, centrata su di lui (12 dp sopra, 24 dp dai bordi), larga 280 dp | al centro della finestra |
| la goccia | parte subito | resta ferma sul comando fino a 133 ms, poi il corpo cresce | parte subito e va al centro: il vetro è posato a ≈200 ms, il testo si mette a fuoco dopo |
| testo leggibile, nitido | 167–183 ms, 267 ms | ≈383 ms, 400 ms | ≈383 ms, 400 ms |
| rientro nella sorgente | 250 ms | 250 ms | 250 ms |
| la pagina | attiva, nessun velo | attiva, nessun velo | velata, bloccata |
| si chiude | toccando fuori (di serie il tocco chiude e basta, F8.101), back | toccando fuori (il tocco chiude e basta), back; niente Annulla | coi pulsanti, toccando il velo, back |

Contro Apple (WWDC25 284: il popover di formattazione sull'iPad e la conferma UIKit «Discard Changes»; WWDC25 323: la
conferma SwiftUI «Delete»): il popover di Apple si posa a ≈267 ms, la conferma UIKit a ≈267 e quella SwiftUI a ≈400; tutti
rientrano in 200–267 ms. La lettura fase per fase è nelle prove di F5B (`tools/glassbench/traces/f5b-4/`).

**Il popover dalla sorgente coi tempi del menu (M6, 28/11).** Col vetro liquido il popover nato da un tasto segue i bordi di
«Altro» fino alla sua posa a vista (`FluidMotion.PopoverTravelOpen`, la scelta di Alessio del 23/11), e da M6 al passo del menu
dal tasto: posato a ~296 ms (era 467), a metà insieme al menu del gruppo; il testo si mette a fuoco e la sua dissolvenza entra in
270 ms, come le voci di tutti i menu (`FluidMotion.ContextMenuFocusMillis`, erano 334 con una curva sua). La tabella qui sopra
è la lettura di F5B, prima di F6B.10c e di M6.

### Modalità e velo

Un compito che **interrompe** (rispondere a un avviso, scegliere in un foglio a tutta altezza) scurisce la pagina e la
blocca; un compito che **accompagna** la pagina (cambiare un ordine, una mappa sotto un foglio basso) la lascia attiva e
chiara. Sono `FluidPresentationMode.Modal` e `Parallel`. Di serie:

- il **popover** con una sorgente è parallelo: nessun velo, la pagina resta chiara, viva e raggiungibile da TalkBack e
  dalla tastiera; un tocco fuori lo chiude (F8.101: di serie **e basta**, vedi sotto). Su una finestra sotto 600 dp di
  larghezza diventa un foglio dal basso, modale, come in iOS; `compactAdaptation = FluidCompactAdaptation.Popover` lo tiene
  popover. `mode = …` dichiara il compito a mano;
- **il primo gesto fuori chiude il compito parallelo e basta** (F8.101, E-76 di Pampa Archive; `outsideTouch`,
  [`FluidOutsideTouch`](../api/menu-modali.md)). Di serie (`FluidOutsideTouch.Dismiss`) un gesto che comincia fuori dal
  pannello lo chiude quando il dito si solleva, e **niente** del gesto arriva alla pagina: né il clic, né la pressione, né
  lo scorrimento (una lista sotto non scorre: il gesto dopo sì). È il popover di iOS, che finché è aperto tiene per sé i
  tocchi fuori: le altre viste rispondono solo se dichiarate in `UIPopoverPresentationController.passthroughViews`, vuoto di
  serie; e il popover «nonmodal» delle linee guida si chiude toccando fuori. Il perché, oltre ad Apple: il tocco che chiude
  è un tocco per chiudere, e sotto può esserci un tasto distruttivo (in Archive, con una selezione attiva, «Elimina» nella
  barra sotto la card della pillola mandava la selezione nel cestino). Il resto del compito parallelo non cambia: niente
  velo, la pagina si legge e si aggiorna, TalkBack e la tastiera ci arrivano (le loro azioni non passano dal dito),
  Indietro chiude. `outsideTouch = FluidOutsideTouch.PassThrough` rimette il comportamento prima di F8.101 (il gesto chiude
  **e** arriva anche alla pagina; uno scorrimento la scorre e il compito resta aperto): come `passthroughViews`, ma per tutta
  la pagina. Per la card della pillola è `FluidActivityHost(cardOutsideTouch = …)`; la conferma sopra il comando segue la
  serie;
- **un tocco sul pannello di un compito parallelo è solo del pannello** (F8.95, E-64 di Pampa Archive): non arriva alla riga
  sotto, anche dove il pannello non ha tasti. Il tocco fuori lo osserva un nodo dell'host grande quanto la finestra che sta
  **sotto** il pannello: accanto alla pagina, o nell'host subito sotto il pannello quando sotto c'è un altro modale aperto
  (un popover nato da un foglio: il tocco sul foglio chiude il popover; con `PassThrough` arriva anche al foglio, mai alla
  pagina). Con `PassThrough` divide il tocco coi fratelli (`sharePointerInputWithSiblings`), di serie lo tiene. Fino alla
  R24 il nodo stava sulla radice dell'host e divideva anche i tocchi sul pannello: la riga sotto un tasto della card della
  pillola prendeva il dito prima del tasto, che non agiva;
- la **conferma** sopra il comando è parallela; quella al centro è modale e ha Annulla;
- l'**avviso** è modale;
- il **foglio di vetro** (`FluidGlassSheet`) è modale. Con `undimmedUpTo = FluidSheetDetent.Medium` resta parallelo fino a
  quella quota compresa e diventa modale appena il foglio la supera, anche sotto il dito: la quota si legge dalla posizione
  dal vivo, con mezzo pixel di tolleranza. **Il tocco e il fuoco passano di colpo, il velo no**: cresce con la strada fra la
  soglia e il detent sopra (una S, morbida ai due capi: `fluidSheetDim`) ed è intero al detent sopra. È ciò che fa UIKit
  con `largestUndimmedDetentIdentifier` (WWDC21 10063, 7:44: il velo parte quando il foglio lascia il detent medio e cresce
  col dito). Se la soglia è al detent più alto la pagina resta attiva e chiara a ogni altezza, anche col foglio tirato
  oltre la cima.

**Il velo.** I fogli di vetro e le presentazioni modali dalla sorgente scuriscono la pagina con un velo nero, **senza
sfocarla**: Apple la scurisce e basta (WWDC25 284 e 323). Sotto un foglio (`FluidGlassSheet`, e il popover che sul telefono si
adatta a foglio) il nero è al **23% sul chiaro e al 31% sullo scuro**
(`FluidSheetDimLight`, `FluidSheetDimDark`); sotto l'avviso, la conferma al centro e un popover dichiarato modale è al 12%
e al 20% (i livelli di `GlassPaintedScrim`). Il 23% è Apple misurato: la pagina di Mail sopra il foglio a tutta altezza
(284 f25440, 22,7%) e il modulo sotto il foglio a metà (323 f12203, 22,5–24%). Il 31% è una scelta: Apple non mostra un
foglio sullo scuro nel materiale, e sullo scuro un nero si vede meno (lo stesso passo dei modali fra chiaro e scuro). I
portali chiamati come prima (il pop-up con `origin` o al centro, il foglio del portale, `FluidConfirmSheet`, l'avviso senza
sorgente, la pagina intera) tengono lo scrim di vetro di sempre, sfocato di 3,75 dp (sotto, «`FluidGlassModalPortal` e
`FluidGlassModalHost`»). Un compito parallelo non ha velo.

**Il vetro del popover** (F8.8b). La finestra del popover è una superficie di Fluid-physics grande quanto l'host, come
quella dei menu, e con una sorgente, come i menu, **cattura il fondale solo nella regione del viaggio** (la sorgente, il pannello e il loro
margine ottico) e, a pannello posato, su quella: mai lo schermo intero (i pop-up con `origin` o al centro restano come
prima). Prima la cattura era a tutto schermo; in viaggio
l'uscita di una cattura grande non si riduce, e la memoria del vetro (F7.12) può negarla (la causa più probabile del
difetto, da confermare coi log sul tablet): sul Tab S9 il popover della
capsula della data non disegnava il corpo per tutto il viaggio, poi compariva con la sagoma ondulata della goccia, ferma,
e la pagina sotto si leggeva nitida dietro il velo. Senza velo (un compito parallelo, il caso di serie) il pannello ha
l'ottica dei pannelli sopra una pagina nitida (`GlassDefaults.panelOptics(overSharpPage = true)`): sfoca di più, perché
sotto niente ha già sfocato la pagina; il popover dichiarato modale tiene `panelOptics()`. Per una prova sul dispositivo,
`adb shell setprop log.tag.FluidGlassFrame VERBOSE` prima di avviare l'app: `glassBudgetDenied` dice una cattura negata,
`dropAwake` e `dropQuiet` quando la goccia di una superficie si sveglia e si posa. **F7.18** ha confermato e corretto la
causa: sul Tab S9 il tetto del vetro era sceso a 12 MiB perché seguiva l'ottica (un rifiuto lo dimezzava ancora), e
l'uscita in viaggio non scendeva. Ora il tetto è della fascia del dispositivo (48 MiB sul tablet), il popover ha la
precedenza sulla pagina sotto, l'uscita scende quando serve e una cattura negata dà un pannello pieno, mai trasparente
(«Il costo», F7.18, nella scheda del vetro).

### Il ripiego

Senza sorgente, o con una sorgente che all'apertura non si trova (uscita dallo scorrimento, pagina cambiata), ognuno fa
la strada di prima: il popover si apre dall'`origin` o al centro, l'avviso si posa al centro con la sua molla, la conferma
sta al centro con Annulla, il foglio sale dal basso, la pagina fa l'`Expand` di sempre. Con le animazioni ridotte il
viaggio dalla sorgente non anima: il pannello è al suo posto o non c'è (il foglio e la pagina fanno la strada di prima,
senza zoom). Una sorgente che sparisce mentre la presentazione è aperta: il congedo rientra dove l'aveva trovata l'ultima
volta, mai un salto. Fuori dall'host l'avviso e la conferma usano il `Dialog` di piattaforma.

### Lo zoom: la pagina dalla card

La pagina (`FluidPageTransition.Expand` con `zoomSource`) non fa la goccia: **cresce dal riquadro della sorgente**, i lati
verso i bordi e la cima verso l'alto, col contenuto dentro dal principio e sfocato; in [pagine.md](pagine.md), «Lo zoom
dalla sorgente» (la molla di Apple da 0,355 s a tempo vero nei due versi, il dito che la riporta nella card, la
dissolvenza fra pagina e card nei due versi, di serie). **Un foglio non fa lo zoom** (M1, sotto: «Sempre dal basso»).

### Cosa non c'è

- **Il velo dei fogli sullo scuro non è misurato**: il 31% è una scelta (sopra, «Il velo»). E di iOS 26 Apple non mostra
  la soglia di `undimmedUpTo`: la curva del velo segue la demo di UIKit di WWDC21 (iOS 15), a occhio.
- **Un foglio non nasce dal tasto**, nemmeno il popover adattato a foglio sul telefono: sale dal basso (M1, la regola di
  Alessio). Chi vuole il pannello dal tasto anche sul telefono chiede il popover (`compactAdaptation = Popover`).
- **Al congedo il testo resta nitido nei primi ≈67 ms** mentre la forma rientra, e se ne va sbiadendo: Apple lo sfoca dal
  primo fotogramma del ritorno. Il ritorno del popover e dell'avviso rimette la faccia della sorgente a ≈167–200 ms, quello
  della conferma a ≈233 ms (Apple 200–267).

## `FluidGlassModalPortal` e `FluidGlassModalHost`

**Cos'è.** `FluidGlassModalPortal` non emette niente nel punto in cui lo chiami (nessuna taglia, nessun pixel): scrive
il proprio `content` nell'host in un `DisposableEffect` e lo toglie in `onDispose`, così una feature che esce dalla
composizione non lascia un modale orfano sopra l'app. Il `content` gira *nella composizione dell'host* e legge lo
stesso snapshot state della feature: resta vivo senza che nulla gli venga spinto dentro.

**Firma essenziale.**

```kotlin
@Composable
fun FluidGlassModalPortal(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  origin: () -> Rect? = { null },          // da dove nasce, in coordinate della radice
  presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Popover,
  paneTitle: String? = null,               // l'annuncio di TalkBack e, in FullScreen, il titolo
  paneTint: Color? = null,                 // il colore della cosa da cui nasce (vetro tinto)
  footer: (@Composable ColumnScope.() -> Unit)? = null,
  pageColor: Color? = null,                // solo FullScreen
  content: @Composable ColumnScope.() -> Unit,
)

// Dalla sorgente: gli stessi, più tre
@Composable
fun FluidGlassModalPortal(
  /* …gli stessi… */
  source: FluidTransitionSource? = null,   // la vista da cui nasce e in cui rientra
  compactAdaptation: FluidCompactAdaptation = FluidCompactAdaptation.Sheet,   // sotto 600 dp: Sheet o Popover
  mode: FluidPresentationMode? = null,     // Modal o Parallel; di serie dal tipo (popover parallelo, foglio modale)
  outsideTouch: FluidOutsideTouch = FluidOutsideTouch.Dismiss,   // F8.101: il gesto fuori da un compito parallelo
  popoverRadius: Dp? = null,               // P-71: il raggio del Popover; null, quello di sempre (22 dp)
  content: @Composable ColumnScope.() -> Unit,
)

@Composable
fun <T : Any> FluidGlassModalPortal(item: T?, onDismissRequest: () -> Unit, /* …stessi, con (T) nelle lambda */)
// e la forma a `item` con source, compactAdaptation, mode e outsideTouch
```

Il secondo sovraccarico si sceglie nominando uno dei suoi quattro parametri: chi chiama il portale come prima ha il portale di
prima. Tutti i parametri: [api/menu-modali.md](../api/menu-modali.md).

**Il raggio del popover (P-71, richiesta di PampAI).** Tutti e quattro i sovraccarichi hanno `popoverRadius: Dp? = null`, prima
del contenuto; nominarlo da solo non cambia sovraccarico. Di serie (null, o `Dp.Unspecified`) il pannello ha l'angolo di
sempre, `FluidRadius.Group` (22 dp): stessi pixel, stessi nodi e layer del vetro. Un raggio dato vale **insieme** per la
forma a riposo, per il viaggio MORPH (dalla sorgente gli angoli della sorgente sfumano verso il raggio dato; dall'origine
geometrica si parte dal raggio dato limitato a metà del lato corto dell'ancora; senza ancora il seme a 0,42 lo porta in
scala), per l'ombra, per il ritaglio del contenuto e per la luce del bordo: viaggiano tutti sulla stessa sagoma. Oltre
metà del lato più corto del pannello il raggio si ferma lì, e il pannello è una capsula: anche `Dp.Infinity`, che passa
da un tetto finito di 1024 dp così che nessun pezzo riceva un infinito (prima faceva cadere il ritaglio). `Dp.Unspecified`
e ogni NaN valgono il raggio di serie; un raggio negativo, anche `-Dp.Infinity`, vale zero.
Vale solo per `Popover`: `Sheet`, `FullScreen`, `Expand`, `ContextMenu` e il popover che sotto 600 dp diventa foglio lo
ignorano. Prove: `P71PopoverRadiusTest` e `P71RadiusEdgesTest` (engine-ui), `P71PopoverRadiusUiTest` (sample).

```kotlin
FluidGlassModalPortal(visible = open, onDismissRequest = { open = false }, origin = { piu }, popoverRadius = 32.dp) {
  /* il menu «+» */
}
```

**Uso**, dalla sorgente (da `presentations/PresentationsChapter.kt` del sample, il popover dal tasto ··· della barra):

```kotlin
// Nel contesto della pagina che dichiara la barra.
val popoverSource = rememberFluidToolbarTransitionSource(PresentationsPopoverButton)
FluidScreen(
  title = "Righe e fogli",
  toolbar = {
    button(PresentationsPopoverButton, FluidIcons.MoreHoriz, "Opzioni della galleria", onClick = { aperto = true })
  },
) { /* la pagina */ }

FluidGlassModalPortal(
  visible = aperto,
  onDismissRequest = { aperto = false },
  source = popoverSource,
  paneTitle = "Opzioni della galleria",
) {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Ordina per", style = MaterialTheme.typography.titleMedium)
    // le scelte: FluidChoiceRow(…)
  }
}
```

e da una riga, con l'origine (da `MaterialTab` del sample):

```kotlin
var expandOrigin by remember { mutableStateOf<Rect?>(null) }
var expandOpen by remember { mutableStateOf(false) }

FluidGlassModalPortal(
  visible = expandOpen,
  onDismissRequest = { expandOpen = false },
  origin = { expandOrigin },
  paneTitle = "Card con tasti",
) {
  Dettaglio()
}

FluidButton(
  text = "Card",
  onClick = { expandOpen = true },
  modifier = Modifier.fluidExpandOrigin { expandOrigin = it },
)
```

e la forma a `item` per «un dettaglio di quello che ho scelto»:

```kotlin
FluidGlassModalPortal(item = scelto, onDismissRequest = { scelto = null }, paneTitle = "Dettaglio") { elemento ->
  Dettaglio(elemento)
}
```

**Comportamento.**

- **Chiusura = una richiesta.** Scrim, back, trascinamento del foglio, un tocco fuori da un popover parallelo chiamano
  `onDismissRequest`: il portale non si chiude da solo, lo chiude chi lo possiede con `visible = false`. Lo scrim smette di
  mangiare i tocchi non appena la chiusura è richiesta (la pagina è già sua mentre l'uscita finisce di sfumare).
- **Dalla sorgente**: il viaggio, la modalità e il velo di «Presentare dalla sorgente».
- **Lo scrim dei portali di sempre è quasi niente, di proposito.** Sfocatura ×1,5 della base (3,75 dp), nessuno
  spostamento (una lente grande quanto lo schermo piega gli angoli e sembra un fish-eye), velo nero 12% sul chiaro / 20%
  sullo scuro (gli stessi livelli dello scrim dei pannelli dipinti: stanno in `GlassPaintedScrim`, e
  `FluidGlassModalScrim` li legge da lì), `sizeResponse = 0` (altrimenti la regola della taglia lo sfocherebbe fino alla
  media della pagina). Se togliesse la pagina il vetro non servirebbe: un rettangolo dipinto costa meno. Arriva con un
  alpha sul pannello finito, **mai** con l'`intensity` del materiale (che cambia il raggio di sfocatura e ricatturerebbe
  tutto lo schermo a ogni fotogramma). I fogli di vetro e le presentazioni dalla sorgente non lo usano: il loro velo non
  sfoca.
- **Il menu contestuale ha uno scrim suo**, più scuro: lì la pagina deve andare *dietro* l'elemento sollevato (scelta di
  Alessio: «scurito con una sfocatura leggera»). Tre livelli (`FluidContextScrimLevel`, il nero e il moltiplicatore della
  sfocatura in un `FluidScrimLook`), di serie **C**: 32% / 48% di nero e 6,5 dp di sfocatura, mai oltre 7 dp
  (`FluidScrimBlurCeilingDp`). La pellicola della finestra del menu porta lo stesso nero. Nelle build di debug il livello si
  cambia con la manopola `ctxscrim=a|b|c` (`FluidContextScrimTuning`), per le catture del tablet. Gli altri modali, il menu
  dal tasto compreso, tengono lo scrim di sempre ([menu-liquidi.md](menu-liquidi.md), «Il menu contestuale»). Arriva in
  110 ms e se ne va in 280: tempi e curva di Apple per lo sfondo di un contestuale non sono nel materiale (la sessione
  contestuale li ha cercati), e restano quelli di sempre.
- **Il menu del contestuale nasce come il menu sulla foto di Apple** (WWDC25 219 a 7:15), col campo Liquid: un orologio
  suo (`FluidContextBirth`) e i profili dei bordi letti fotogramma per fotogramma; la card sollevata tiene la sua molla.
  I dettagli in [menu-liquidi.md](menu-liquidi.md), «Il menu contestuale».
- **Ordine delle voci.** `FluidMenuOrder.Automatic` tiene la prima voce vicino al tasto d'apertura. Se il pannello si
  apre verso l'alto, l'ordine si capovolge. Il menu contestuale mantiene l'ordine dichiarato. `Fixed` e `Priority`
  permettono di scegliere esplicitamente per entrambi.
- **Il pannello rifrange la pagina «come l'ha lasciata lo scrim»** (un fondale combinato), non la pagina cruda: altrimenti
  fa un buco nitido nello scrim. Il vetro che sta *dentro* il pannello (una `FluidCard`, un tasto, un campo) rifrange
  il pannello, non la pagina dietro (`LocalFluidCanvasBackdrop` + `glassContainer`: vetro su vetro, dalla 2.13).
- **Tutto passa dalla finestra di Fluid-physics** (dalla 3.0, fase 7): anche il pop-up senza ancora (cresce da un seme
  al centro) e quello accanto a una riga. Niente layer scalato sul vetro. Senza fondale resta il ripiego opaco
  (`surfaceContainerHigh`).
- **Il contenuto viaggia con la sagoma.** In un `Popover` il percorso MORPH (F8.140) segue il centro del
  pannello, ridimensiona il contenuto uniformemente e lo ritaglia sulla sagoma in movimento. Il contenuto
  si mette a fuoco mentre arriva e in chiusura scompare per primo. La finestra dal 45% al 90% del viaggio
  riguarda il percorso senza MORPH, per esempio `Expand` con contenuto e fondale, senza sorgente.
- **Il contenuto non scorre da solo** (a parte `FullScreen`): in un pop-up o in un foglio un corpo più alto del
  pannello viene tagliato. È il mestiere di `FluidSheetScaffold`.

### Le presentazioni

| `FluidGlassModalPresentation` | com'è | misure vere |
|---|---|---|
| `Popover` (di serie) | **con** `source`: il tasto diventa il pannello e ci rientra (sopra); **con** `origin`: la sagoma parte dal rettangolo esatto dell'ancora, il pannello si posa *sopra* di lei (il bordo da cui si allontana resta fermo); **senza**: al centro, da un seme a 0,42 | largo quanto serve fino a 360 dp con origine (620 dp senza), mai oltre lo schermo meno 16 dp per lato; alto al più il 78% dell'host meno i margini; raggio `FluidRadius.Group` (22 dp) |
| `Sheet` | dal basso, a tutta larghezza, con grabber, trascinabile **da qualunque punto** (negoziato col contenuto scorrevole via nested scroll). Con un `FluidGlassSheet` ha i detent, è una lastra di vetro **staccata dai bordi** con gli angoli bassi concentrici allo schermo e a tutta altezza diventa opaca; dal portale resta il foglio di sempre | larghezza ≤ 620 dp (poi sta in mezzo), altezza ≤ 640 dp, angoli alti `FluidRadius.Sheet` (38 dp); si chiude oltre 110 dp di trascinamento o 900 dp/s di spinta |
| `FullScreen` | una pagina intera: barra in alto (titolo al centro, chiusura di vetro a destra), corpo che **scorre da solo**, `footer` fermo sotto, congedo trascinando | **opaca** (`surface`, o `pageColor`, o `surface` col 8% della tinta): una pagina non galleggia, copre. Da 600 dp di larghezza si stacca: margine 24 dp, larghezza di lettura (760 dp), angoli tutti tondi. Dentro non va una `LazyColumn` |
| `Expand` | come `Popover` con origine, ma a capsula (il raggio d'inizio è metà dell'altezza dell'ancora) e con la larghezza di un menu (210–300 dp). Senza azioni (e dal portale non ce ne sono) presenta il `content` | per i tasti che «diventano» un pannello |
| `ContextMenu` | cresce **accanto** all'ancora (mai sopra: la riga sollevata sta lì), senza tinta | come `Expand`. Dal portale è raro: i menu veri passano da `rememberFluidContextMenu` |

**Il popover che parte dall'origine geometrica.** Con `Popover`, un fondale, un rettangolo restituito da
`origin` all'apertura e nessuna sorgente risolta, testo e immagini condividono una dissolvenza di 180 ms che
parte insieme al pannello. Decide il percorso effettivo e non l'overload: vale per il portale corto, per
quello lungo senza `source` (modalità `Parallel` di serie) e per una `source` dichiarata che non si risolve,
che fanno tutti lo stesso viaggio dall'origine. La visibilità resta limitata dalla curva della sagoma. Il
testo inizia quindi a vedersi alla stessa posa, poi continua ad apparire anche quando la molla ha già
superato il tratto più rapido. L'apertura della sagoma dura circa 250 ms, la chiusura circa 200 ms.
L'inversione riparte dall'opacità raggiunta. Una riapertura durante la chiusura riparte dal valore disegnato,
cioè il minimo con la rampa della sagoma, nel tempo che le manca (180 ms × (1 − opacità)), con la seconda metà
della stessa smoothstep: sale già al primo fotogramma alla pendenza del picco d'apertura e rallenta fino a
fermarsi. Il suo tempo avanza solo quando la sagoma lascia vedere il contenuto, quindi il disegno non risale
mai di colpo in nessun istante della chiusura, finché il popover non risulta chiuso: al più 36/255 per
fotogramma a 60 Hz e 20/255 a 120 Hz, sotto il picco dell'apertura normale (48 e 33). Dopo, la riapertura è
un'apertura normale e sale come lei, fino al suo picco. Se il disegno è già vuoto, dopo una chiusura lunga, la riapertura
rifà la rampa d'apertura intera. Lo spostamento dell'ancora durante la corsa lascia proseguire il moto.

Il movimento ridotto conserva la sola dissolvenza della presenza. Un pannello ripristinato si ritrova già
aperto. Senza rettangolo, senza fondale o con una sorgente risolta, che guida il contenuto dalla lente,
resta la curva precedente. Prove in `PopoverOriginInkTest` e `PopoverOriginTimingTest`.

Nel percorso senza MORPH (valori da `FluidMotion`), `Expand` con origine geometrica e fondale fa una
**rincorsa** di 130 ms in ease-in fino al 92% del viaggio, poi due molle sottosmorzate di assestamento (X 0,55/300, Y
0,62/300: «due molle diverse danno lo squash, due uguali un pallone»); senza origine solo le molle (X 0,62/260, Y
0,74/260). La dissolvenza d'entrata è 110 ms (arriva ben prima della geometria, così il contenuto è già leggibile). In
chiusura con origine la sagoma rientra nella riga con una molla critica rigida (620) mentre la dissolvenza dura 280 ms:
**deve atterrare prima che finisca**, altrimenti il pannello svanisce per aria e la riga ricompare di colpo. Senza
origine: critica a 420 e dissolvenza 240 ms. Il foglio è la sua molla: nessuna dissolvenza d'entrata, l'alpha vale solo
per gli ultimi pixel dell'uscita, ed è l'unico a cui il layer aspetta la coda delle molle prima di smontarsi. Dalla
sorgente i tempi sono quelli di «Presentare dalla sorgente».

**Tastiera e inset.** Il pop-up, il foglio e l'avviso hanno `imePadding()` (solo in basso, così l'origine resta quella
dell'host): un campo di ricerca nel pannello non finisce sotto la tastiera. Il pop-up rispetta anche la barra di
navigazione di sistema nel limite basso; il foglio a pagina intera lascia sotto la barra di sistema l'ultima cosa (i
tasti del `footer`, o la coda del contenuto).

**Trappole.**

- *Il pop-up non si apre e nessuno lo dice*: manca `LocalFluidGlassModalHostState` (o l'host non è composto).
- *Il pop-up si chiude a scatto, col testo già andato*: è la trappola delle lambda sopra → overload a `item`.
- *`source = null` non è «come prima»*: nominare `source`, `compactAdaptation`, `mode` o `outsideTouch` sceglie il sovraccarico nuovo,
  con il popover parallelo e, sotto 600 dp, il foglio. Per il portale di sempre non si nominano.
- *La sorgente di un tasto della barra* si crea con `rememberFluidToolbarTransitionSource(id)` **nel contesto della pagina
  che dichiara la barra**, con lo stesso `id` del tasto: altrove non trova niente e il popover si apre dal ripiego.
- *`origin` è una lambda*, letta mentre il portale è aperto: passa `{ rect }` (uno stato che `fluidExpandOrigin` aggiorna), non un valore
  catturato prima che la riga sia misurata.
- *`FullScreen` non è vetro* (la tinta, se c'è, resta un velo dell'8%) e scorre da solo: una `LazyColumn` dentro lancia (altezza illimitata
  nello `verticalScroll`).
- *`pageColor` solo per `FullScreen`*: le altre presentazioni sono vetro e lo ignorano. Il titolo e la chiusura prendono
  il colore che ci si legge sopra (`fluidContentColorOn`).
- *Una riga d'origine che sparisce*: il layer la ritrova per coincidenza di rettangoli (entro 4 px su centro, larghezza
  e altezza) fra le ancore registrate da `fluidExpandOrigin`; se non la trova il pannello si apre lo stesso, senza
  immagine in uscita.

**Non usarlo quando.** Per un menu di voci (→ [menu-liquidi.md](menu-liquidi.md): la sequenza, la goccia e la scelta col
dito non sono nel portale); per un avviso con pulsanti (`FluidAlert`); per una conferma (`FluidConfirmationDialog`,
`FluidConfirmSheet`); per un messaggio che scade.

**Versione.** Portale e host dalla 1.5.0; overload a `item` e morph dal rettangolo dell'ancora dalla 1.8; `FullScreen` e
`footer` dalla 1.32; `pageColor`, colore del testo dell'host e `imePadding` del pop-up dalla 3.0.1; limite alla barra di
navigazione 3.0.3. Dalla 3.0 ogni pannello passa dalla finestra di Fluid-physics. Dalla 4.0 la sorgente (`source`,
`compactAdaptation`, `mode`) e il raggio del popover (`popoverRadius`, P-71).

### `Modifier.fluidExpandOrigin`

**Cos'è.** Riporta i limiti dell'elemento in coordinate della radice, perché un modale cresca *da lì*. Fa anche altro che il
nome non dice: **registra la riga presso l'host** e, quando la finestra nata da lei è in scena, **smette di
disegnarsi** (è un `draw`, non un layout: lo spazio resta riservato, nulla sotto si muove). La sua immagine
registrata in un `GraphicsLayer` è quella che parte col viaggio. Senza questo la riga si vedeva attraverso il pannello
di vetro: due bordi uno dentro l'altro e il titolo leggibile due volte.

```kotlin
@Composable
fun Modifier.fluidExpandOrigin(open: () -> Boolean = { false }, onMeasured: (Rect) -> Unit): Modifier
```

`open` è la dissolvenza legacy (120 ms) per chi la passava: oggi la finestra nasconde la riga da sola, senza cablare
niente. Costa poco: riporta solo quando la riga si muove.

### `FluidGlassModalHostState`

`isPresenting` (c'è una voce aperta: per la pagina sotto), `isOnScreen` (c'è ancora qualcosa disegnato, uscita compresa:
per ciò che il modale ha preso in prestito), `dismissTop()` (chiude la più recente). Il resto è interno. Lo si crea con
`rememberFluidGlassModalHostState()`.

## Fogli

### Il foglio di vetro con i detent (`FluidGlassSheet`)

**Cos'è.** Il foglio di iOS 26/27 (`sheet` + `presentationDetents` + `presentationDragIndicator` +
`presentationBackgroundInteraction`): sale dal basso, si ferma a delle altezze di riposo (i **detent**), si trascina da
ogni punto, e cambia materiale con l'altezza: vetro staccato dai bordi a metà, pagina opaca in cima. Sotto c'è il portale
con `presentation = Sheet`: serve l'host, e senza host non si apre (non va in crash).

```kotlin
fun FluidGlassSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large),   // Medium, Large, Fraction(f), Height(dp)
  selectedDetent: FluidSheetDetent? = null,          // la scelta dell'app, se la vuole: cambiarla porta il foglio lì
  onSelectedDetentChange: (FluidSheetDetent) -> Unit = {},
  dragIndicator: Boolean = true,                     // la maniglia
  transition: FluidSheetTransition = FluidSheetTransition.Slide,   // o CrossFade (iOS 27)
  paneTitle: String? = null,
  paneTint: Color? = null,
  content: @Composable ColumnScope.() -> Unit,
)
// la stessa con `undimmedUpTo: FluidSheetDetent?` prima del contenuto: la pagina attiva fino a quel detent
// e la forma a dato, con e senza la soglia: FluidGlassSheet(item: T?, onDismissRequest, …) { item -> … }
```

**Uso** (da `presentations/PresentationsChapter.kt` del sample, il foglio con la soglia):

```kotlin
FluidGlassSheet(
  visible = open == Presentation.GlassSheet,
  onDismissRequest = sheetClosed,
  detents = remember { setOf(FluidSheetDetent.Medium, FluidSheetDetent.Large) },
  undimmedUpTo = FluidSheetDetent.Medium,
  onSelectedDetentChange = sheetRested,
  paneTitle = "Luoghi",
) {
  Text("Scegli i luoghi", style = MaterialTheme.typography.titleMedium)
  Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { /* la lista */ }
}
```

**Le regole che contano.**
- **Vetro a metà, pagina in cima.** A un detent parziale il foglio è vetro (ruolo `Modal`, ottica dei pannelli) staccato
  di 5 dp dai lati e dal fondo, con gli angoli bassi **concentrici** a quelli del display (raggio del display meno il
  rientro, mai sotto 18 dp; su un tablet, dove il foglio sta in mezzo, gli angoli bassi sono quelli alti). Salendo
  verso `Large` il rientro si chiude nella metà alta del tratto fra il detent parziale più alto e la cima, e un velo del
  colore della pagina (`surface`: bianco, #1B1B1E sullo scuro) cresce fino a opaco **in continuo** nell'ultimo decimo
  del tratto, inseguendo l'altezza con 60 ms di ritardo: è ciò che fa il foglio di Apple (WWDC25 323, 6:47), dove i lati
  si aprono dalla metà del tratto e il bianco arriva subito dopo il foglio. I gruppi di vetro dentro il foglio leggono lo
  stesso materiale, velo incluso: a tutta altezza la pagina sottostante non si vede più, nemmeno dietro le righe dei
  gruppi.
- **Le altezze.** `Large` arriva fin sotto la barra di stato (6 dp sotto); `Medium` è il 52% della finestra (misurato su
  Apple); `Fraction(f)` è una frazione di `Large`; `Height(dp)` un'altezza fissa del foglio. Tutte fra 64 dp e `Large`.
  Il foglio si apre al detent più basso, o a `selectedDetent`.
- **L'apertura.** Sale con la molla dell'host (`PopoverOpenY`, 0,74 / 260): 85% a 167 ms, in cima a ≈220 ms. Il foglio
  di Apple (R4 B8, WWDC25 219 4:05,6) è al 95% a 200 ms e supera appena verso 267–300. Il foglio non supera la cima (la
  corsa si taglia a 1, come nell'engine 3), e da M1b la molla **si ferma la prima volta che la tocca**
  (`Animatable.updateBounds`, solo per ciò che sale dal basso): prima tornava sotto la cima dello 0,1% e il foglio ci
  risaliva di colpo quando la molla si dichiarava ferma, lo «scattino» di 2 px (1 nei fogli a metà) ~300 ms dopo l'arrivo
  visto sul Tab S9. L'arrivo in cima resta quello di adesso, che si ferma di colpo (la domanda 1 di M1, da provare in mano).
- **Il dito.** Il foglio segue il dito al pixel anche fra un detent e l'altro; sopra il detent più alto tira con
  l'elastico di UIKit; sotto il più basso scende intero e si chiude oltre 110 dp o con un colpo giù oltre 900 dp/s
  partito dalla metà bassa del primo tratto (dalla cima un colpo lo porta al detent più basso, non fuori). Al rilascio
  va al detent più vicino a dove lo slancio lo porterebbe in 0,15 s: salendo con una molla che supera appena (0,8 / 290:
  95% a 200 ms, punta di 1,5% a 310 ms, sulla curva del foglio di Apple), scendendo con la stessa rigidezza e lo
  smorzamento critico (il foglio di Apple che si richiude non rimbalza). Un dito che lo riprende mentre si muove ferma la
  molla dov'è, anche senza trascinare.
  Un foglio che **l'app tiene aperto** (un `onDismissRequest` che non lo chiude, come il foglio sopra la mappa di
  `engine-map`) e che il dito porta sotto il detent più basso **torna su** al detent più basso con la stessa molla, due
  fotogrammi dopo la richiesta (4.0, F8.26): prima restava dove l'aveva lasciato il dito.
- **Lo scorrimento.** Il contenuto è una colonna alta quanto il foglio (sopra la barra di navigazione): una lista con
  `Modifier.weight(1f)` ci scorre dentro. Finché il foglio non è al detent più alto, scorrere verso l'alto **alza il
  foglio** invece della lista; a lista in cima, scorrere verso il basso lo abbassa.
- **La maniglia.** 36 × 5 dp in cima; toccata passa al detent successivo (dall'ultimo al primo). `dragIndicator = false`
  la nasconde (lo spazio in cima resta).
- **Il dito si vede.** Il foglio premuto si schiarisce attorno al dito (velo bianco al 9%, 6% sullo scuro) e la lente
  si approfondisce (la pressione del materiale), come il foglio di Apple prima di muoversi.
- **La pagina sotto non si muove e non si sfoca.** iOS 26 non fa più rientrare la pagina che presenta il foglio (323
  f12225, 284 f25440: a tutta altezza la pagina resta dov'era, scurita): qui la scurisce il velo dei fogli, nero al 23% (31%
  sullo scuro), senza sfocatura, quanto Apple. Con `undimmedUpTo` il velo c'è solo sopra la soglia e cresce col foglio fino
  al detent sopra («Modalità e velo», sopra). Il velo **arriva col foglio** (M1b, come Apple: WWDC25 284, il velo cresce
  mentre il foglio sale): la sua dissolvenza (110 ms) è moltiplicata per la corsa del foglio. Da sola andava sull'orologio
  dei fotogrammi, e dopo il primo fotogramma caro del foglio (comporre il contenuto) il primo fotogramma visibile la
  trovava già al 60–80% col foglio ancora in fondo; la molla parte piano (≈15% a 40 ms), e il velo con lei. All'uscita se
  ne va col foglio. **Segue il dito** (R6-C3b, review R6 W3, Opus 3; scelta di Alessio del 30/11): tirato giù oltre il
  detent più basso, il foglio scende sotto il dito e il velo si schiarisce con lui (resta la parte del foglio ancora in
  scena: a metà altezza, metà velo); se il dito lo riporta su il velo torna, e all'uscita parte da dove l'ha lasciato il
  dito e si spegne con la molla, senza salti. Vale anche per lo scrim di vetro dei fogli alti quanto il contenuto. Fino
  alla R6-C3b la pagina restava scura al 23% finché il dito non lasciava (lo faceva già il foglio del visore, F8.27).
- **In dissolvenza** (`FluidSheetTransition.CrossFade`, iOS 27 `.crossFade`): il foglio compare al suo posto con la
  molla d'entrata letta come opacità. Apple non lo mostra in nessun video: tempi a occhio.

**Il foglio di oggi resta com'era.** Un portale `Sheet` (e `FluidConfirmSheet`, `FluidSheet` con l'host, il foglio data e
ora) è ancora alto quanto il contenuto e a filo dei bordi, con lo scrim di vetro di sempre: il rientro stringerebbe il
contenuto delle app di 10 dp, e un contenuto che non scorre e sta vicino al tetto di 640 dp andrebbe a capo e perderebbe
il fondo. Il foglio staccato è quello di `FluidGlassSheet`.

**Il foglio pagina del visore (F8.27).** Il visore di file aperto «nel foglio» ([visori.md](visori.md), «Il foglio») usa
questo foglio al solo detent `Large` in una variante interna (`FluidGlassPageSheet`, `FluidSheetSpec.page`): niente vetro
né scena a tutto schermo (il contenuto è opaco), niente maniglia, a tutta larghezza anche sul tablet, il contenuto fino in
fondo; il velo della pagina segue la corsa del foglio (`FluidSheetBackground.travel`) invece della sola dissolvenza;
lasciato andare verso il basso continua alla velocità del dito; l'ultimo quinto della salita rallenta fino a zero
(`fluidPageSheetTravel`) invece di tagliare la molla a 1. Gli altri fogli non cambiano. Da F8.27b l'host sa che è un
foglio pagina prima di comporlo (`FluidGlassModalEntry.pageSheet`, dal portale `FluidGlassModalPortalEntry(pageSheet =
true)`): gli altri fogli coi detent prendono la loro forma dal layout del primo fotogramma, e per il foglio pagina questo
voleva dire comporre il contenuto dentro il vetro e ricomporlo fuori nel primo fotogramma della salita. **Sale opaco**
(M1b, R5 W2 Opus 8, come il foglio di Apple) e sfuma solo nell'ultimo quarto dell'uscita, con
`CompositingStrategy.ModulateAlpha`: grande quanto lo schermo, con l'opacità sotto 1 Android lo disegnava in uno strato
suo intero (17–22 ms di RenderThread sul Tab S9). Fino a M1b sfumava anche nel primo quarto della salita, e con
l'opacità a ogni disegno il fondo del foglio e quello del visore si sommavano: la striscia in cima più scura, la X e il
nome più tenui per 1–2 fotogrammi. Aperto mentre si scrive **chiude la tastiera** e non si accorcia fino a lei (M1b, R5 W2
Opus 1, come Quick Look): il suo `Layout` non ha l'`imePadding` degli altri fogli, e «Trova» del visore tiene la tastiera
da sé.

#### Sempre dal basso (M1, 28/11/2026)

**La regola di Alessio: un foglio che sale dal basso entra ed esce sempre dal basso, qualunque tasto lo apra.** Il tasto
resta al suo posto, con la sua icona, per tutto il tempo; la nascita dal tasto (il vetro che cresce dalla sua capsula e
ci rientra) è di menu, pop-up e popover. È il foglio di serie di iOS 26 e quello dell'engine 3 (`FluidGlassModal.kt` della
3.1.3: traslazione dal fondo sulla molla `PopoverOpenY`, uscita su `PopoverExit`).

Dalla 4.0 F5B.3 aveva dato ai fogli lo zoom dalla sorgente (`FluidGlassSheet(source = …)`, `navigationTransition(.zoom)`
di SwiftUI, il «Sposta» di Mail): il vetro cresceva dalla capsula del gruppo in alto e alla chiusura ci rientrava, e ci
restava parcheggiato, vuoto e con la sua ombra, per la coda della molla d'uscita (≈230 ms: il tasto restituito solo quando
il layer usciva, le tre icone di colpo, l'ombra che saltava). M1 l'ha tolto:

- **`source` dei fogli è superato e ignorato** (`@Deprecated` col perché): `FluidGlassSheet`, `FluidShareSheet`,
  `FluidPrepareCopySheet`, `FluidColorPickerSheet` e `FluidRecurrenceSheet` lo accettano ancora, in un sovraccarico
  superato, perché le app compilino; si toglie in una versione dopo. Il foglio non consuma mai la sorgente.
- **I chiamanti dell'engine** non passano più il tasto: il foglio Condividi del visore, il pozzetto e la riga del colore,
  il pannello del titolo sul telefono (vedi la [toolbar](toolbar.md): di serie un foglio dal basso; l'app può chiedere il
  popover dal titolo con `title(…, panelCompactAdaptation = FluidCompactAdaptation.Popover)`).
- **Chi vuole un pannello che nasce dal tasto** usa un popover (`FluidGlassModalPortal(source = …)`; sul telefono con
  `compactAdaptation = FluidCompactAdaptation.Popover`).
- **La trappola dell'1.8.3** (un layer che aspetta la coda della molla mentre la sagoma è già posata sulla sorgente) resta
  possibile solo dove una presentazione sale dal basso, e lì non c'è più una sorgente: l'host aspetta le molle solo per i
  fogli (`waitsForSprings`), che finiscono sotto lo schermo e sfumano nell'ultimo quarto. Il popover dal tasto torna su un
  orologio di 250 ms e se ne va all'atterraggio (`FluidSourceJourney.returned`), con la faccia della sorgente che riappare
  dentro la sagoma.

La prova è `M1SheetFromBottomTest` (sample): fotogramma per fotogramma il foglio è largo e alto quanto a riposo, mai sopra
il suo posto, la cima scende salendo e sale scendendo, spunta dal fondo, e la sorgente non è mai nascosta; nella scena
«Zoom» e col pannello del titolo a 400 dp. `M1ZoomSheetFramesTest` fa le tavole della scena «Zoom» (chiaro e scuro, 32 ms).

#### I ritocchi dopo il tablet (M1b, 29/11/2026)

Quello che il Tab S9 ha visto su M1 e i rilievi 1, 2, 7 e 8 della review R5 (`w2/opus.md`), con le scelte del 29/11:

- **Niente scattino dopo l'arrivo**: la molla dei fogli si ferma alla prima volta che tocca la cima («L'apertura», sopra).
- **Il velo arriva col foglio** («La pagina sotto», sopra), invece del 60–80% in un fotogramma.
- **Dopo la ricreazione ogni modale è già al suo posto** (fogli, foglio di condivisione, pop-up, avvisi: «Lo stato dentro
  un modale sopravvive alla ricreazione», sopra).
- **Il foglio del visore** sale opaco e, aperto con la tastiera su, la chiude e sale a tutta altezza (il foglio pagina,
  sopra; [visori.md](visori.md), «Il foglio»).
- **Il foglio di condivisione sopra il visore nero** non passa più da chiaro a scuro in un fotogramma: **sale già scuro**
  (M1c2, scelta di Alessio): il foglio posa una sonda ferma al suo posto d'arrivo dal primo fotogramma, e tutti i suoi vetri
  usano la sua misura; la sonda ferma legge anche prima che il velo si disegni, e sul telefono la sua prima lettura non
  aspetta il RenderThread oltre 33 ms. **Il foglio non si vede finché non ha il suo lato** (M1c3: al più 150 ms dalla
  nascita, poi compare in 48 ms), così il primo fotogramma visibile ha già il titolo bianco. Lo scurimento coi tempi dei
  grandi (≈1,5 s, M1b) resta per quando quella lettura non c'è. Vale per ogni foglio di vetro che sale dal basso
  ([vetro.md](vetro.md), «Il vetro di un foglio che sale»).

Le prove: `M1bSheetsTest` (sample, Robolectric, 16 ms), `M1bLargeFirstReadingTest` (engine-ui, JVM) e, per il vetro che
sale già del suo lato, `M1c2ViewerShareGlassTest`, `M1c2SheetBirthReadTest`, `M1c3SheetTitleInkTest` e
`M1cSheetGlassTest` (sample).

#### Il foglio largo sul tablet sta in mezzo (R39, FY-83: non riprodotto)

La segnalazione (collaudo di Fluidify sul Tab S9): il foglio «Aggiungi a playlist», coi detent e aperto dalla voce di un
menu, compariva in basso a sinistra invece che in mezzo, anche passando dalla finestra Media alla Grande. Rifatta in
Robolectric (`R39FY83SheetCenterTest`, sample) nella stessa forma: `FluidGlassSheet(detents = setOf(Medium, Large))`
aperto dalla voce di un `FluidGlassMenuButton`, schermo a 1205 × 753 dp (orizzontale) e a 753 × 1205 dp (verticale), e un
riquadro dell'app (con dentro l'host) che passa da 753 a 1205 dp e torna a foglio aperto. Il foglio è largo **620 dp** e
il suo bordo sinistro sta a `(larghezza − 620) / 2` in tutti i casi: **292,5 dp** a 1205 dp (detent Medio e Grande),
**66,5 dp** a 753 dp, anche dopo il cambio di larghezza nelle due direzioni e, in orizzontale, in ogni fotogramma della
salita dal menu (60 fotogrammi da 16 ms). Il difetto quindi qui non si vede: la posa non è cambiata e la prova resta come
guardia. Se si rivede sul dispositivo servono com'è montato l'host (alla radice o dentro un pannello, con o senza rail
accanto) e la larghezza vera della finestra in quel momento.

### `FluidSheetScaffold`

**Cos'è.** Il *contenuto* di un foglio o di un pop-up di vetro: una testata (con la piastrella dell'icona, se c'è), un
corpo che scorre e dei tasti che **non** scorrono. Tre app se n'erano scritto uno ciascuna, e a ciascuna mancava un
pezzo che l'altra aveva (chi la larghezza massima, chi lo scorrimento, chi i tasti fermi).

```kotlin
@Composable
fun FluidSheetScaffold(
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  icon: (@Composable () -> Unit)? = null,
  tone: FluidTone = FluidTone.Primary,
  maxWidth: Dp = FluidSheetScaffoldDefaults.MaxWidth,   // 560 dp
  contentPadding: PaddingValues = FluidSheetScaffoldDefaults.ContentPadding,
  scrollable: Boolean = true,
  insetBottom: Boolean = true,
  actions: (@Composable ColumnScope.() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit = {},
)
```

**Uso** (`FluidConfirmSheet` ne è il caso più comune; direttamente quando serve un corpo vero):

```kotlin
FluidGlassModalPortal(visible = aperto, onDismissRequest = { aperto = false }, presentation = FluidGlassModalPresentation.Sheet) {
  FluidSheetScaffold(
    title = "Impostazioni",
    message = "Una frase sotto il titolo, dentro il corpo.",
    actions = {
      FluidButton(text = "Fatto", onClick = { aperto = false }, size = FluidButtonSize.Large, fillWidth = true)
    },
  ) {
    FluidListGroup { /* righe */ }
  }
}
```

**Comportamento.**

- **I tasti non scorrono, il corpo sì.** Testata e tasti si misurano *per primi* e il corpo prende quello che avanza
  (`fluidSheetBodyBudget`): non un `weight`, che in una colonna senza altezza massima dà al corpo altezza zero e il foglio
  sembra vuoto. Senza tetto (il foglio sta in uno scorrimento, in un test) il corpo ha un tetto finito (32 768 px),
  perché un `verticalScroll` misurato all'infinito lancia.
- **Un vuoto sta solo fra due cose che ci sono**: un corpo vuoto non lascia un buco sotto la testata, dei tasti assenti non
  lasciano un buco in fondo.
- **Il testo è `onSurface`**, anche come `LocalContentColor` (fuori da una `Surface` varrebbe nero): un `Text` nudo nel
  corpo è leggibile senza che l'app lo sappia. Il tono sta sulla piastrella dell'icona (`FluidToneTile`), mai sul foglio.
- Titolo con semantica `heading()`.
- `insetBottom`: **vero in un foglio** (sta attaccato al bordo, lascia la barra di navigazione), **falso in un pop-up** (sta
  a mezz'aria, sarebbe aria a vuoto). `FluidConfirmSheet` lo decide da solo dalla presentazione.

**Trappole.** `scrollable = false` se il corpo è una `LazyColumn` (o scorre da sé): due scorrimenti annidati lanciano.
Il corpo è una `ColumnScope`: `FluidListGroup`, `FluidCard`, `FluidTextField` ci stanno come in una schermata, e sul vetro
sono vetro su vetro da soli.

**Versione.** 3.0.0.

### `FluidConfirmSheet`

**Cos'è.** Portale + `FluidSheetScaffold` e basta: le quattro conferme che le app si erano scritte (eliminare,
condividere, usare i dati mobili, approvare) erano tutte questo, più un corpo. Un titolo, una frase, due tasti.

```kotlin
@Composable
fun FluidConfirmSheet(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  title: String,
  onConfirm: () -> Unit,
  message: String? = null,
  icon: (@Composable () -> Unit)? = null,
  tone: FluidTone? = null,                  // di serie Danger se destructive, altrimenti Primary
  confirmLabel: String = "Conferma",
  cancelLabel: String = "Annulla",
  destructive: Boolean = false,
  confirmEnabled: Boolean = true,
  presentation: FluidGlassModalPresentation = FluidGlassModalPresentation.Sheet,
  origin: () -> Rect? = { null },
  content: @Composable ColumnScope.() -> Unit = {},
)
```

**Uso** (da `catalog/RowsAndSheetsDemo.kt`):

```kotlin
FluidConfirmSheet(
  visible = overlay == DemoOverlay.Destroy,
  onDismissRequest = { overlay = null },
  title = "Eliminare 12 elementi?",
  message = "Non si può annullare.",
  icon = { FluidIcon(FluidIcons.Delete, contentDescription = null) },
  destructive = true,
  confirmLabel = "Elimina dal telefono",
  onConfirm = { overlay = null },
) {
  FluidListGroup { /* l'elenco degli effetti: va sul foglio, non in una frase più lunga */ }
}
```

**Comportamento.**

- **La conferma non chiude il foglio: lo chiude chi lo possiede.** `onDismissRequest` vale «annulla», `onConfirm` vale
  «fatto»; far chiudere da qui avrebbe voluto dire che `onDismissRequest` vale due cose.
- **Un tasto di conferma solo, e dice cosa fa** («Elimina dal telefono», non «OK»). Con `destructive` è
  `FluidButtonStyle.Destructive` e la piastrella prende `FluidTone.Danger`: l'engine non ha un secondo registro per le azioni che
  non si disfano, ha il rosso, e vale al più una volta per schermata. L'annulla è `Tinted`, sotto, in fondo.
- **Le parole restano mentre esce** (titolo, frase, etichette, `destructive`, tono, `confirmEnabled`); `icon` e `content` no
  (vedi la trappola delle lambda).
- Senza host non si apre e non va in crash.

**Non usarlo quando.** La decisione ha più di due esiti (→ `FluidAlert` con tre azioni), o serve un modulo (→ foglio con
`FluidSheetScaffold`), o una riga di testo (→ `FluidPromptAlert`).

**Versione.** 3.0.0.

### `FluidSheet` (deprecato) e `FluidGrabber`

`FluidSheet` è un `ModalBottomSheet`: una finestra di piattaforma, quindi vetro **dipinto** (`fluidStaticGlassSurface`).
Dalla 3.0 (fase 9) con un host alla radice **non apre una finestra**: chiede all'host il foglio di vetro
(`Sheet`), e `sheetState`, `modifier` e `showGrabber` vengono ignorati (il foglio di vetro ha il suo trascinamento, il suo
grabber, i suoi inset). Alla richiesta di chiusura il foglio esce con l'animazione dell'host e **solo dopo (300 ms)**
chiama `onDismissRequest`: chi lo toglie prima dalla composizione perde l'uscita. Senza host è il foglio di piattaforma di
sempre. Sostituto: `FluidGlassModalPortal(presentation = Sheet)` + `FluidSheetScaffold`.

Il foglio di piattaforma (e l'avviso nella `Dialog`, sotto) dalla 4.0 è il vetro dipinto **dalla ricetta** del materiale
nuovo: il corpo è il colore pieno che il vetro vero avrebbe sopra la pagina del tema sotto lo scrim (non si legge più,
nitida, la pagina dietro: prima il contenitore era la superficie al 92%), filo e riflesso sul bordo cominciano alla cima
del foglio, sopra la maniglia, e lo scrim è quello dei modali di vetro, nero al 12% sul chiaro e al 20% sullo scuro
(nella 3.x era un nero al 42%). Un vetro dipinto dentro il foglio si posa come vetro annidato. Il foglio di piattaforma
c'è solo **senza host**: il caso normale di un'app, con un `FluidGlassModalHost` alla radice, apre il foglio di vetro
dell'host, il cui scrim era e resta il 12/20%. Nella galleria, che ha l'host, il foglio e l'avviso di piattaforma si
vedono nella pagina «Vetro dipinto» (`--es gallery.page painted`). Sceglie il materiale come ogni
altro vetro: con `Classic`, sotto Android 13 o con le sorgenti rifiutate il foglio di piattaforma è per intero quello
della 3.x, contenitore al 92%, scrim e dipinto di prima, nessuna ombra ([vetro.md](vetro.md), «Il vetro dipinto»).

`FluidGrabber` è la maniglia: capsula 36×5 dp al 18% di `onSurface` (quella di Material è quasi il doppio, ed è la prima
cosa che tradisce un foglio). Il foglio di vetro la mette da solo.

## Avvisi e conferme

### `FluidAlert` e `FluidAlertAction`

**Cos'è.** Un avviso alla UIKit: centrato, stretto, **fatto di righe sottili e non di spazio** — i pulsanti sono celle di
una griglia che arriva ai bordi della card, non pillole in un angolo (Material mette i pulsanti in basso a destra, e quella
sola differenza basta a collocare un dialogo sulla piattaforma sbagliata). Due azioni affiancate, tre o più (e una sola)
in pila, perché a tre le etichette non stanno più su una riga. Con una sorgente esce dall'elemento che lo apre e vi
rientra («Presentare dalla sorgente»).

```kotlin
@Composable
fun FluidAlert(
  onDismissRequest: () -> Unit,
  title: String,
  modifier: Modifier = Modifier,
  message: String? = null,
  actions: List<FluidAlertAction>,
  inHost: Boolean = true,
  content: (@Composable ColumnScope.() -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
)
// lo stesso con `source: FluidTransitionSource?` prima del contenuto, e la forma a dato:
fun <T : Any> FluidAlert(
  item: T?, onDismissRequest: () -> Unit, title: (T) -> String, modifier: Modifier = Modifier,
  message: ((T) -> String?)? = null, actions: (T) -> List<FluidAlertAction>, inHost: Boolean = true,
  source: FluidTransitionSource? = null, content: (@Composable ColumnScope.(T) -> Unit)? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.Card,
  dismissOnClickOutside: Boolean = true,
)

data class FluidAlertAction(
  val label: String, val onClick: () -> Unit,
  val emphasis: FluidAlertAction.Emphasis = FluidAlertAction.Emphasis.Normal,   // Normal, Preferred, Destructive
  val enabled: Boolean = true,
)
```

**Uso**, dalla riga che lo apre (da `presentations/PresentationsChapter.kt`: «Avviso dal tasto» e «Avviso al centro» sono
lo stesso avviso, con e senza sorgente):

```kotlin
// La riga è la sorgente: `Modifier.fluidTransitionSource("alert", namespace, shape)` sulla riga,
// `FluidTransitionSource("alert", namespace)` qui.
FluidAlert(
  item = open?.takeIf { it == Presentation.AnchoredAlert || it == Presentation.CenteredAlert },
  onDismissRequest = state::close,
  title = { "Modifiche non salvate" },
  message = { "Vuoi continuare a modificare questa voce?" },
  source = state.alertSource.takeIf { open == Presentation.AnchoredAlert },
  actions = { listOf(FluidAlertAction("Continua", state::close, FluidAlertAction.Emphasis.Preferred)) },
)
```

e la forma di sempre, che esiste finché è composta (da `MenusDemo`):

```kotlin
if (mostra) {
  FluidAlert(
    onDismissRequest = { mostra = false },
    title = "Eliminare la nota?",
    message = "Non si può annullare.",
    actions = listOf(
      FluidAlertAction(label = "Annulla", onClick = { mostra = false }),
      FluidAlertAction(
        label = "Elimina",
        emphasis = FluidAlertAction.Emphasis.Destructive,
        onClick = { elimina(); mostra = false },
      ),
    ),
  )
}
```

**Comportamento.**

- **Composto = aperto** (la forma di sempre): non c'è un `visible`, chi lo toglie dalla composizione lo chiude, **e
  nell'host l'uscita si vede lo stesso, fino in fondo**: la voce si ritira (`retire`) invece di sparire e la toglie il layer
  a uscita finita (`finishExit`). La forma a `item` è aperta quando il dato c'è e lo tiene per l'uscita.
- **Nessun pulsante chiude da solo**: ogni `onClick` deve togliere l'avviso. Scrim e back chiamano `onDismissRequest`
  (come il `Dialog`). Con `dismissOnClickOutside = false` (R39.2 · P-141, su tutte le varianti pubbliche) il tocco
  fuori non chiama `onDismissRequest` né nella `Dialog` né nell'host (lo scrim resta modale e blocca la pagina sotto),
  mentre Indietro continua sempre a chiamare `onDismissRequest`.
- **Nell'host**: vetro vero (`panelOptics`, la pagina rifratta). **Dalla sorgente** il viaggio in tre tempi e il velo
  senza sfocatura di «Presentare dalla sorgente»; **senza** l'arrivo alla iOS di sempre (la sagoma parte dal pannello
  gonfiato dell'8% e si posa con `FluidMotion.snappy()`, il materiale entra in 140 ms, il contenuto la segue in scala
  uniforme 0,9–1,1), uscita in 160 ms (la sagoma scende al 96% mentre tutto si spegne), con lo scrim di vetro dei portali.
  **I pulsanti hanno la goccia**: la goccia segue il dito di pulsante in pulsante (in orizzontale fra due affiancati, in
  verticale nella pila), un `Tick` per pulsante attraversato, un `Tap` alla scelta, poi l'azione. Si sceglie col dito che
  ha toccato: tocca, trascina, rilascia su un pulsante (stessa regola dei menu).
- **Misure**: larghezza 280 dp (meno 24 dp di margine per lato su schermi stretti), altezza al più l'86%; il messaggio
  scorre nello spazio che i pulsanti lasciano (**i pulsanti sono l'unica uscita**, e non devono mai finire fuori
  dallo schermo: un changelog lungo spingeva i pulsanti fuori e l'avviso diventava una trappola). Altezza minima di un
  pulsante 44 dp; l'etichetta va su due righe. `Preferred` è semibold (non cambia colore), `Destructive` prende il colore
  d'errore, `enabled = false` al 35%.
- **Sopra la tastiera** (`imePadding`), quindi con un campo nel `content` non gli finisce sotto.
- **A11y**: i pulsanti sono `clickable(role = Button)` per TalkBack e tastiera (dal dito sceglie la selezione: il pannello consuma il
  down prima, un click solo). Il titolo è il `paneTitle`.
- **Fuoco iniziale (R39 · E-168).** Se passi un contenuto, di serie il fuoco resta sulla card
  (`FluidAlertInitialFocus.Card`). Il campo aspetta il tocco o il Tab. Se serve scrivere subito, metti il campo
  come primo controllo e passa `initialFocus = FluidAlertInitialFocus.FirstControl`. Vale anche con icona,
  sorgente, dato, finestra separata e alla ricreazione. Le chiamate con il contenuto fra graffe in fondo
  restano valide. Gli avvisi con soli comandi si comportano come prima. La card chiede il fuoco solo se dentro non
  l'ha nessuno: un campo che l'app attiva da sé (`LaunchedEffect(Unit) { requester.requestFocus() }`) resta attivo, nell'host
  e nella finestra separata. Un avviso che nasce sotto un altro aspetta il suo turno, e uno che ne aveva un altro sopra
  riprende il fuoco come all'apertura quando quello si chiude: un `FluidPromptAlert` torna pronto a scrivere.
- **Tab, frecce, Esc e ritorno del fuoco** sono quelli degli altri modali (P-74, § «Il fuoco, il back, la semantica»).
- **Senza host, o `inHost = false`**: il `Dialog` di piattaforma — vetro dipinto, arriva da 1,12 (scende a 1), card ≤ 280 dp.

**Trappole.** Una `FluidAlert` con zero azioni ha come unica uscita lo scrim e il back. Con una azione sola sta in pila,
non affiancata. `content` è una lambda composable (vedi sopra). Un avviso nell'host sta **sotto** un menu aperto dopo di lui e
sopra una voce aperta prima.

**Non usarlo quando.** C'è un modulo (→ foglio), una decisione da accompagnare con un elenco (→ `FluidConfirmSheet` con
`content`), o una sola scelta che conferma un comando appena toccato (→ `FluidConfirmationDialog`).

**Versione.** `inHost`, il vetro vero, la goccia dei pulsanti e l'uscita che si vede anche dopo la rimozione: 3.0.0. La
sorgente e la forma a `item`: 4.0.

### `FluidConfirmationDialog`

**Cos'è.** Il `confirmationDialog` di SwiftUI (e l'*action sheet* di UIKit con la sorgente): una conferma compatta che
nasce dal comando appena toccato («Elimina», la X di un modulo) e **gli sta sopra**. Le varianti «legate a un elemento» di
iOS 27 sono legate a un dato e non cambiano né aspetto né posto: qui sono la forma a `item`.

```kotlin
@Composable
fun FluidConfirmationDialog(
  visible: Boolean,
  onDismissRequest: () -> Unit,
  source: FluidTransitionSource? = null,
  title: String? = null,
  actions: List<FluidAlertAction>,
  cancelLabel: String = "Annulla",
)

@Composable
fun <T : Any> FluidConfirmationDialog(
  item: T?, onDismissRequest: () -> Unit, source: FluidTransitionSource? = null,
  title: ((T) -> String?)? = null, cancelLabel: String = "Annulla", actions: (T) -> List<FluidAlertAction>,
)
```

**Uso** (da `presentations/PresentationsChapter.kt`: la riga «Elimina» porta `Modifier.fluidTransitionSource("delete",
namespace, shape)`):

```kotlin
FluidConfirmationDialog(
  item = itemName.takeIf { open == Presentation.InlineConfirmation },
  onDismissRequest = state::close,
  source = state.deleteSource,
  title = { "Eliminare «$it»?" },
  actions = { shown ->
    listOf(FluidAlertAction("Elimina", { onResult("Eliminata «$shown»") }, FluidAlertAction.Emphasis.Destructive))
  },
)
```

**Comportamento.**

- **Con una sorgente posata** la conferma si posa **sopra** il comando, centrata su di lui (12 dp sopra, 24 dp dai bordi,
  280 dp di larghezza), ed è un compito parallelo: nessun velo, la pagina resta attiva, **nessun Annulla** (si annulla
  toccando fuori; F8.101: quel tocco chiude e basta, la pagina risponde dal tocco dopo). La goccia resta ferma sul comando
  per 133 ms prima di crescere.
- **Senza sorgente** (o con una che all'apertura non si trova) è al centro, modale, con Annulla (`cancelLabel`) in fondo.
- **La scelta chiude e poi agisce**: ogni azione abilitata chiama `onDismissRequest` e poi il suo `onClick`. Le azioni
  distruttive vanno in cima.
- La forma a `item` tiene il dato per tutto il ritorno nella sorgente.
- Fuori dall'host è il `Dialog` di piattaforma, con le azioni e Annulla.

**Non usarlo quando.** La decisione ha bisogno di un corpo o di un elenco degli effetti (→ `FluidConfirmSheet`), o di
una riga di testo (→ `FluidPromptAlert`).

**Versione.** 4.0.

### `FluidPromptAlert`

**Cos'è.** Un `FluidAlert` con un `FluidTextField` nel suo slot, e tutto quello che ogni app si riscriveva intorno: il tasto
«Salva» che si accende solo quando ha senso, il testo che si ritaglia, la tastiera che conferma.

```kotlin
@Composable
fun FluidPromptAlert(
  title: String,
  onDismissRequest: () -> Unit,
  onConfirm: (String) -> Unit,
  message: String? = null,
  initialValue: String = "",
  placeholder: String? = null,
  confirmLabel: String = "Salva",
  cancelLabel: String = "Annulla",
  validate: (String) -> FluidPromptValidation = ::fluidPromptNotBlank,
  keyboardOptions: KeyboardOptions = /* Sentences + Done */,
  trim: Boolean = true,
  selectAll: Boolean = true,
  singleLine: Boolean = true,
  initialSelection: TextRange? = null,
  initialFocus: FluidAlertInitialFocus = FluidAlertInitialFocus.FirstControl,
)
```

**Uso** (da `RowsAndSheetsDemo`):

```kotlin
if (overlay == DemoOverlay.Calibrate) {
  FluidPromptAlert(
    title = "Calibra",
    placeholder = "Es. 54,3",
    confirmLabel = "Calibra",
    validate = ::validateReading,   // Incomplete se vuoto, Invalid("…") se fuori misura, Valid altrimenti
    onDismissRequest = { overlay = null },
    onConfirm = { valore -> overlay = null; applica(valore) },
  )
}
```

**Comportamento.**

- **Il tasto è la validazione.** `validate` vede il testo (ritagliato se `trim`) a ogni modifica: finché non risponde
  `FluidPromptValidation.Valid` il tasto di conferma è spento. **Tre stati e non un booleano**: `Incomplete` (campo vuoto: non
  ha sbagliato, non ha ancora scritto — tasto spento e campo muto: dirgli «non può essere vuoto» mentre l'avviso si apre
  è rimproverare chi non ha cominciato), `Invalid(message)` (la frase sotto il campo, in errore). Di serie
  `fluidPromptNotBlank`.
- **Validazione e conferma vedono lo stesso testo** (`fluidPromptText`): se la validazione guardasse il campo grezzo e la
  conferma quello ritagliato, «  » sarebbe valido e confermerebbe una stringa vuota.
- **L'invio conferma**, solo se la validazione lo permette (`ImeAction.Done`; `Go` o `Send` se lo dai a `keyboardOptions`).
- **Si apre pronto a scrivere.** Di serie il campo prende il fuoco da solo. Con `selectAll` il testo iniziale è
  tutto selezionato. Per attendere un tocco o il Tab passa `initialFocus = FluidAlertInitialFocus.Card`.
  La scelta vale anche alla ricreazione. Chiudere la tastiera e aggiornare il testo lascia la tastiera chiusa.
- **Rinomina senza l’estensione** (F8.46): per `"Vacanze.zip"` passa `initialSelection = TextRange(0, 7)` e
  scrivere «Mare» dà `"Mare.zip"`. La selezione esplicita prevale su `selectAll`. Un intervallo vuoto posiziona il
  cursore e quello già salvato si ripristina insieme al testo.
- `onConfirm` riceve il testo già ritagliato e **non chiude** l'avviso.
- Sta nell'host come ogni `FluidAlert`, e sale sopra la tastiera.

**Trappole.** Il campo è ricordato con `rememberSaveable(initialValue)`: **cambiare `initialValue` mentre l'avviso è aperto
azzera quello che l'utente ha scritto**. Un `FluidPromptAlert` è composto = aperto, come ogni avviso: perché resti aperto
dopo una ricreazione dell'attività, la condizione che lo compone va in un `rememberSaveable` (o in un ViewModel). Allora
torna **col testo scritto** (F8.29b: prima il campo stava in un `remember` e tornava a `initialValue`; nella galleria
«Rinomina» e «Calibra» di «Righe e fogli» tenevano anche l'«aperto» in un `remember`, e sparivano).

**Versione.** 3.0.0 (KDoc ripulito in 3.0.1).

## Il pannello laterale: `FluidDrawer` (Fase 1 di Pampa Mail, 3.1.0)

**Cos'è.** Una lastra di vetro che entra dal bordo d'inizio (da sinistra; da destra in RTL) **sopra** la pagina, per le cartelle, le sezioni e gli account di un'app su una finestra stretta. Da 1000 dp
(`FluidDrawerDefaults.WideWindowWidth`, un riferimento per chi decide il layout: il pannello non lo legge) le stesse righe stanno in una `FluidSidebar` fissa accanto alla pagina; sotto non c'è posto. Ogni app se lo
scriveva con il `ModalNavigationDrawer` di Material (un foglio opaco, la sua molla, il back che chiudeva la pagina sotto) o a mano, senza back predittivo, fuoco o TalkBack. Il contenuto è quello della barra laterale
(`FluidSidebarSection`, `FluidSidebarRow`, anche annidate con `level`). File: `FluidDrawer.kt`.

**Firma essenziale.**
```kotlin
val drawer = rememberFluidDrawerState()                 // solo «aperto o chiuso» sopravvive alla rotazione
FluidDrawer(state = drawer, backdrop = backdrop /* null: lastra opaca */, paneTitle = "Cartelle", header = { … }, footer = { … }) {   // content: LazyListScope
  item { FluidSidebarSection("Posta in arrivo") }
  item { FluidSidebarRow(label = "Ricevute", selected = …, onClick = { …; drawer.close() }, badge = …, level = 0, minHeight = FluidSidebarDefaults.ComfortableRowHeight) }
}
// il tasto che lo apre: FluidBarAction(icon = Menu, contentDescription = "Cartelle", onClick = { drawer.open() })
// il contenitore di pagina e barra: Modifier.fluidDrawerObscured(drawer)
```
Altri parametri: `modifier`, `width` (di serie `FluidDrawerDefaults.Width`, 320 dp), `listState`, `returnFocusTo`, `startInset` (F8.79, qui sotto). `backdrop` non ha un default: o il fondale della chrome, o `null`.

**Accanto al rail** (F8.79, M-93 di Pampa Mail). Su un tablet la navigazione adattiva ha il rail alla sinistra (da 600 dp), e il pannello, composto in radice per coprire anche la pillola del telefono, lo copriva: il rail
restava sotto il velo e si intravedeva nel vetro. `startInset` è lo spazio che il pannello lascia libero dal bordo d'inizio della finestra (da destra in RTL), lo spazio del rail: il pannello e il velo
cominciano **dopo**. I tasti di sistema sul fianco d'inizio (tre tasti col telefono in orizzontale) li conta il pannello da sé, la parte che un antenato non ha già consumato, perché dalla R7-C3 il rail sta
dopo di loro: `startInset` è il solo rail. Fino alla R7 rail e pannello partivano tutti e due dal bordo della finestra, sotto i tasti. Il pannello esce dal bordo del rail e lo stesso bordo lo ritaglia (un pannello da 320 dp che scorre fuori non si disegna sopra il rail); il rail resta scoperto, nitido, e **si tocca** (cambiando zona dal
rail l'app chiude il pannello; `fluidDrawerObscured` lo nasconde a TalkBack solo se l'app lo mette sul contenitore che lo contiene: è una scelta dell'app, il pannello non ne sa niente). Il tetto dell'85% vale sulla finestra che resta dopo il rail.
Il numero lo dà `FluidAdaptiveNavigationOptions.railInset(windowWidth)`, con le stesse soglie della navigazione: 112 dp dove la navigazione è un rail, e 112 dp anche con la barra laterale con le sezioni (F8.81, `options.sidebar`): lo spazio della barra **ripiegata**, anche quando è aperta accanto alla pagina (304 dp), perché le cartelle stanno già nella barra e il pannello non serve più; 0 altrove: la pillola
del telefono, la tab bar in alto e la barra laterale di prima, quella in cui la capsula si trasforma da 1000 dp. Fino alla R7 questa scheda metteva anche la barra laterale con le sezioni fra i casi a 0 dp (R7-C3).
```kotlin
BoxWithConstraints(Modifier.fillMaxSize()) {
  val options = FluidAdaptiveNavigationOptions(primaryAction = compose)
  FluidAdaptiveNavigation(items, route, onSelect, options) { insets -> … }
  FluidDrawer(state = drawer, backdrop = backdrop, startInset = options.railInset(maxWidth)) { … }   // dopo la navigazione, in radice
}
```
Perché un numero e non «il pannello lo legge dalla navigazione»: il pannello sta in radice, **fuori** dalla navigazione (deve coprire la pillola), quindi nessun valore di composizione passa dall'una all'altro; l'app ha già
larghezza e opzioni. Di serie `startInset` è 0: tutta la finestra, come prima.

**Si apre solo dall'app.** Un tasto (☰) chiama `FluidDrawerState.open()`. **Nessun gesto dal bordo**: con la navigazione a gesti il bordo è il back di Android (che in radice esce dall'app) e dentro l'app è il back
dell'engine (`FluidBackSwipe.EdgeOnly`); un pannello che lo contendesse renderebbe imprevedibili tutti e due. **Si chiude** col back (di sistema, a tasti, predittivo), toccando la pagina oscurata, trascinandolo verso il bordo
da cui è venuto e con l'azione «chiudi» di TalkBack (`FluidLabels.closeDrawer`). Rientra sempre da dove è entrato.

**Il dito.** Un trascinamento verso il bordo d'inizio, partito sul pannello o sulla pagina oscurata, prende il pannello e lo tiene **sotto il dito, 1:1**; al rilascio decide la regola del back delle pagine
(`FluidPageMotion.backRelease`: 35% della corsa col tetto di 180 dp, o una spinta di 400 dp/s; una spinta contraria vince) e la molla parte dalla velocità del dito. Un trascinamento verso l'esterno non lo prende (è già
tutto fuori); uno verticale è della lista; uno che parte su un tasto è del tasto. Decide **dopo** i figli: una riga che scorre, un menu, un tasto arrivano prima.

**Il back: menu → pannello → selezione → pagina.** Il gestore entra in composizione **all'apertura**, non prima (la regola della 3.0.6 per i menu): sul dispatcher risponde il gestore abilitato registrato **per ultimo**, quindi
un pannello aperto sopra una pagina annidata o sopra una selezione attiva si chiude **prima** di loro, e un menu aperto dentro il pannello (il contestuale di una riga) si chiude prima del pannello. Il back predittivo lo fa
rientrare in proporzione al gesto; annullato, torna aperto. Perché questo ordine regga, la selezione (`FluidSelectionBackHandler`) va composta **prima** del pannello: [`contenuto-testo-e-media.md`](contenuto-testo-e-media.md).

**Composto sempre, in radice.** Va **dopo** la pagina e la barra di navigazione (deve coprirle) e **prima** degli host dei modali, del menu che si trasforma e delle notifiche (un menu aperto da una riga del pannello sta
sopra il pannello). **Chiuso non disegna niente e non prende tocchi**: un `if (open) FluidDrawer(…)` non ha un'uscita. Un'app che lo toglie dalla composizione col pannello aperto (la finestra diventa larga e passa alla barra
laterale) lo trova chiuso, senza animazione e senza scrim o gestori rimasti in giro. `FluidDrawerState.snapTo(open)` arriva senza movimento (stato iniziale, finestra che diventa larga).

**Il materiale.** Una lastra flottante (`panelOptics(overSharpPage = true)`, `panelTint()`, come la notifica): rifrange la pagina **cruda** e non il composito dello scrim (gli export di uno scrim sono registrati a forza
piena, e una lastra che li campionasse resterebbe scura mentre lo scrim vero sfuma col pannello). La pagina dietro si **vela** con lo scrim dei modali in proporzione a quanto il pannello è in scena: nessuna pagina sfuma. Il
pannello entra per spostamento di layout, mai scalato. Senza `backdrop` è una lastra opaca (`surfaceContainerHigh`) su un velo quasi pieno. Larghezza: quella chiesta, **mai oltre l'85%** della finestra
(`FluidDrawerDefaults.MaxWidthFraction`): su 360 dp restano almeno ~50 dp di pagina oscurata, il posto dove toccare per chiudere e la prova che la pagina è ancora lì.

**Il fondo e le distanze** (R38, P-55 di PampAI). Sopra una pagina nitida il vetro sottile del pannello lasciava leggere le righe della pagina sotto il
testo, e la testa teneva 20 dp ai lati (16 sopra e sotto) contro gli 8 della lista e del piede: un campo o un tasto in testa era più stretto del velo
delle righe sotto. Ora il pannello stende sul suo vetro un **fondo** del lato del vetro (`#F2F2F7` o `#1C1C1E`, il lato lo decide la misura del vetro o,
prima che ci sia, il tema) al **55%**, dentro la sagoma, sopra il corpo del vetro e sotto le righe: lo stesso della barra laterale aperta a mano
(ENG-NEW-04), e come lei **non è un nodo di vetro** e non scala niente (la regola «mai scalare un nodo di vetro da un antenato»). Sta dentro il pannello e non
in `panelOptics`, che usano anche notifica, scorrimento veloce, tendina, spiegazione e altri. La testa sta ora a 8 dp dal bordo, come la lista e il piede
(`FluidDrawerContentInset`, interna), con 16 dp sopra e sotto come prima. **Cambia a vista:** il vetro del pannello è più denso, e il contenuto della testa si
allarga di 12 dp per lato (un'app che l'aveva centrato a mano per i 20 dp lo ritocca). Senza `backdrop` il pannello è la lastra opaca di sempre, senza fondo in più.
Prove: `R38P55DrawerGlassTest`; il vetro vero e il lato chiaro e scuro vanno guardati sul Tab S9.

**Col testo grande la smerigliatura non scende mai sotto il necessario** (4.0, F8.128, M-125 di Pampa Mail; R39, FY-82). La smerigliatura è una misura in dp, tarata sul testo di serie; il testo della pagina dietro no:
al 200% le lettere sono larghe il doppio e la stessa sfocatura le lascia leggibili (sul Samsung S25, in chiaro, il titolo grande della Posta e i nomi delle righe dietro le voci
del pannello Cartelle). Per questo il pannello chiede una smerigliatura che segue la scala del testo (quella di sistema per quella dell'aspetto dell'app, `textScale`), da uno fino
al doppio (`glassPanelOpticsForText`, interna). **Dalla R39 un pannello largo ha la stessa smerigliatura a ogni taglia**: i `Modal` da 96 dp di lato corto in su partono già da 2,6 volte
quella del profilo (FY-82, D-1 = A), e fra la serie e la richiesta vale la più larga, non il prodotto. Sono 17,55 dp da 320 dp di lato corto in su, contro i 6,75 della R38 al 100% e
i 13,5 al 200%. Il velo resta quello di sempre. Prove: `F8p128PanelTextFrostTest` (la smerigliatura che il corpo del vetro del pannello riceve davvero, al 100, 85, 130, 200 e 240%,
mai sotto la R38; e la crescita di prima con la serie dei `Modal` spenta) e `F8p128PanelOpticsTest` (i numeri della ricetta).

**Movimento.** La molla è `FluidMotion.DrawerTravel` (quella delle pagine, criticamente smorzata: non rimbalza). Col movimento ridotto il pannello c'è o non c'è, in un fotogramma; il dito lo segue lo stesso. **Nessuna
vibrazione**: il momento è il tocco sul ☰, che ha il suo colpo.

**Accessibilità.** All'apertura il fuoco entra nel pannello (un bersaglio invisibile da 1 dp, come nei modali; dalla R39, A11-E27, non è un nodo di TalkBack) e TalkBack annuncia `paneTitle` (di serie `FluidLabels.drawer`); il pannello è un gruppo di attraversamento e di fuoco,
ha l'azione «chiudi» e chiude con Esc. **`Modifier.fluidDrawerObscured(state)`** sul contenitore della pagina e della barra nasconde a TalkBack ciò che sta sotto mentre il pannello è aperto: senza, TalkBack cammina nella
pagina che si intravede, ed è peggio di un pannello opaco perché niente avvisa che quello su cui si è arrivati non si può toccare. Le righe da toccare col dito vanno a 48 dp
(`FluidSidebarRow(minHeight = FluidSidebarDefaults.ComfortableRowHeight)`; la barra laterale resta a 44). Il contenuto scorre: il testo al 200% allunga la lista e non taglia niente. `returnFocusTo` riporta il fuoco al ☰
quando si chiude, per chi usa la tastiera.

**Trappole.** Il gesto **non** si apre dal bordo: l'app deve avere un tasto, e quel tasto deve avere un nome. Un campo di testo nel contenuto chiude la tastiera all'apertura. Il pannello non conosce la selezione né le
pagine: l'ordine del back è una conseguenza dell'ordine di composizione, e metterlo prima della pagina o dopo gli host dei modali lo rompe. Un'app con barra laterale fissa da 1000 dp **non** deve lasciare il pannello aperto
quando la finestra si allarga: `snapTo(false)` o toglierlo.

**Non usarlo quando.** Le sezioni sono tre o quattro e stanno nella barra delle schede (`FluidFloatingTabBar`), o la finestra è larga (`FluidSidebar`, in [`schermata.md`](schermata.md)).

## Il foglio data e ora: `FluidDateTimeSheet` (Fase 1 di Pampa Mail, 3.1.0)

**Cos'è.** Il foglio di vetro per scegliere **un istante**: proposte rapide dell'app («Stasera», «Domani alle 9»), una griglia del mese e l'ora, minuti compresi (due **ruote**, come su iPhone, dalla R39). Serve a posticipare un messaggio, programmare un invio,
fissare una scadenza. Non è un selettore di Material: righe, pressione e foglio sono quelli dell'engine (`FluidGlassModalPortal(presentation = Sheet)`), quindi il vetro, il back e il fuoco sono già giusti. File:
`FluidDateTimeSheet.kt`, `FluidDateTimeMath.kt` (calcolo, interno).

**Firma essenziale.**
```kotlin
FluidDateTimeSheet(
  visible: Boolean, onDismissRequest: () -> Unit, onConfirm: (FluidDateTimeSelection) -> Unit,
  quickOptions: List<FluidQuickTimeOption> = emptyList(),          // FluidQuickTimeOption(label, instant, detail = null)
  initialInstant: Instant? = null, minimumInstant: Instant? = null, maximumInstant: Instant? = null,
  zone: ZoneId = ZoneId.systemDefault(), clock: Clock = Clock.systemUTC(),
  locale: Locale = …, use24Hour: Boolean = …, title: String = …, message: String? = null,
)
FluidDateTimeSelection(instant: Instant, zone: ZoneId)           // il risultato: assoluto, con la zona in cui è stato scelto
```

**Comportamento, e perché.**
- **Serve un `FluidGlassModalHost` alla radice**, come ogni foglio dell'engine: il foglio è una presentazione `Sheet` di `FluidGlassModalPortal`, e senza host non si vede.
- **Mai un istante passato.** Il minimo è il più alto fra `clock.instant()` e `minimumInstant`, e la conferma **rilegge `clock`**: una selezione fatta alle 9:59 e confermata alle 10:01 per «le 10:00» non esce. Un'opzione rapida
  fuori dai limiti non si può scegliere. **I limiti sono inclusivi**: l'istante esatto di `minimumInstant`, di `clock.instant()` e di `maximumInstant` è valido. `clock` è **iniettabile** proprio per questo: i test fissano l'ora, e l'app può passare un orologio di prova.
- **Ora legale, i due casi.** Un'ora che **non esiste** (il salto in avanti di primavera, 02:30 in una notte che passa da 02:00 a 03:00) è **rifiutata**: non si sceglie un'ora che non c'è, e non si sposta in silenzio. Un'ora che
  **si ripete** (l'ora di autunno) richiede una **scelta esplicita** dell'offset UTC (le due ore sono istanti diversi): finché non si sceglie, la conferma è rifiutata e il foglio mostra la frase d'errore (`FluidDateTimeLabels.invalid`, in colore d'errore). Il risultato è sempre un `Instant` **assoluto** con la
  `zone` in cui è stato scelto; programmare l'invio resta dell'app.
- **Le proposte sono dell'app.** L'engine non inventa tempi relativi specifici di un dominio («Dopo pranzo»): l'app li calcola come `Instant` (con la sua zona e il suo orologio) e li passa con etichetta e dettaglio. Senza
  proposte il foglio si apre direttamente sulla scelta personalizzata.
- **Calendario e ora si portano in vista, e «Conferma» aspetta di averli visti** (R39 · M-151, Pampa Mail). Toccando «Scegli data e ora» (o aprendo il foglio senza proposte) il calendario si porta in vista nel corpo che scorre, senza
  restare sotto i tasti. Con data e ora scelte a mano «Conferma» **resta spento finché il calendario e l'ora non sono comparsi sullo schermo almeno una volta**, o finché il dito non li ha toccati (un giorno scelto, un'ora girata, anche
  da TalkBack): mai un'ora che chi la conferma non ha visto. «Comparso» vuol dire che la parte che se ne vede, ritagliata dal corpo che scorre, copre il **mezzo** del blocco con 32 dp di margine: per la ruota è la fascia del valore
  scelto. Se l’orario è valido ma manca il controllo, il tocco su «Conferma» mostra «Scorri per controllare la data e l’ora.»
  TalkBack legge la stessa spiegazione. Una proposta rapida accende «Conferma» subito, come prima; tornare dalla proposta a «Scegli data e ora» non fa perdere quello che si è visto. Il visto si azzera a ogni apertura del foglio e sopravvive al ripristino dello stato.
  Su un telefono calendario e ora non stanno insieme nel foglio (640 dp al massimo, meno testata e tasti): si vede il calendario, e l'ora quando si scorre di poco.
- **Ore e minuti sono ruote** (R39 · M-151): `FluidTimeWheel` ([controlli-gesto.md](controlli-gesto.md)) al posto dei tasti «−» e «+», che cambiavano di uno (37 tocchi per +37 minuti). A 24 ore due ruote (ore, minuti), a 12 ore tre
  (ore, minuti e AM/PM, nell'ordine della lingua). Ogni ruota è un nodo regolabile per TalkBack: il nome (`FluidLabels.dateTime.hour` e `.minute`; AM/PM prende il suo dalla lingua), il valore, l'intervallo, «Aumenta» e «Diminuisci»
  (`increase`, `decrease`), come prima. Un'ora che non esiste (il salto dell'ora legale) o che si ripete si tratta come prima. Nessuna firma pubblica cambia.
- **«Conferma» consegna l'ora che si vede, anche mentre la ruota gira** (R39-AC). Un lancio dura fino a tre secondi e la ruota avvisa solo da ferma: prima, toccando «Conferma» in corsa, si consegnava l'ora di prima del gesto. Ora il dito (o il
  tasto del mouse) che **scende** su «Conferma» ferma tutte le ruote sulla voce al centro, e quella è l'ora consegnata, una volta sola. La riga sopra le ruote scrive l'ora al centro anche mentre girano. Se il dito lascia il tasto senza
  premere, l'ora resta quella su cui la ruota si è fermata. Mentre una ruota gira il tasto resta acceso, anche partendo da un'ora che non si può scegliere: se l'ora al centro è passata, fuori dai limiti, saltata o ripetuta, non si
  consegna niente e il foglio porta in vista il motivo. A 12 ore mattina e pomeriggio sono quelli che si leggono in quell'istante: AM e PM girano insieme alle ore mentre passano le 12 (prima solo alla posa, e confermare un attimo prima dava 01:30 per
  13:30). Ora e minuti che si fermano nello stesso fotogramma restano tutt'e due, e un giorno toccato in quell'istante non riporta indietro l'ora.
- **Con la sola tastiera fisica** (R39-AC): il Tab arriva al calendario, a ogni ruota e a «Conferma»; freccia giù e su cambiano l'ora ([controlli-gesto.md](controlli-gesto.md)). Il fuoco porta in vista la fascia del valore, quindi l'ora
  conta come vista e «Conferma» si accende; senza essere passati dall'ora resta spento (M-151). Per l'ora il margine di «comparso» è mezza fascia, alla grandezza del testo di chi guarda.
  **Limite**: col testo al 200% in un foglio bassissimo (telefono in orizzontale, schermo diviso) scorrere col dito il minimo indispensabile può lasciare mezza fascia coperta, e allora il tasto aspetta un altro po' di scorrimento.
- **Il sottotitolo di serie non porta i secondi** (R39 · M-151). Una proposta senza `detail` mostra la data media e l'ora senza secondi, nel formato dell'ora scelto (24 o 12 ore): «9 nov 2026, 12:00», «Nov 9, 2026, 12:00 PM». Prima
  l'ora era `FormatStyle.MEDIUM` e scriveva «08:00:00». Un `detail` dato dall'app si mostra com'è.
- **Il giorno scelto si vede anche al buio** (R39 · M-151): sul tema scuro e in AMOLED il giorno scelto del calendario è un cerchio pieno nell'accento, col numero `onPrimary` ([date.md](date.md)).
- **Precisione al minuto.** I controlli personalizzati scelgono minuti interi (le proposte rapide valgono invece **all'istante esatto** che l'app ha passato, secondi compresi); un intervallo che non contiene nessun minuto intero non ha selezione personalizzata (le proposte rapide, esatte, restano usabili).
- **La griglia del mese è il calendario in pagina** (4.0, F8.8): `FluidCalendar` con un giorno solo, la testata col mese e le frecce, il mese che cambia anche col dito, oggi nell'accento ([date.md](date.md)). TalkBack legge il giorno intero, con l'anno.
- **Testo grande.** La griglia del mese ha sette colonne vere: a testo grande le celle crescono e la griglia **scorre di lato** invece di stringere i bersagli sotto i 48 dp o di tagliare i numeri; il mese allora cambia con le frecce.
- **Lingua e formato.** `locale` decide il primo giorno della settimana e i formati delle date (di serie `fluidFormatLocale()`, F8.53). Il sistema decide 12/24 ore, salvo `use24Hour`. Le parole sono `FluidLabels.dateTime` e, per la griglia del mese, `FluidLabels.calendar`. Di serie leggono le [risorse Android dell'app](parole.md) (F8.119).
- **Dichiarazione e chiusura.** Resta **composto** mentre `visible` diventa falso, così l'host può invertire l'apertura. L'app lo chiude in `onDismissRequest` o `onConfirm`; **annullare non conferma mai** (il back annulla).
  La scelta in corso sopravvive al ripristino dello stato (`rememberSaveable`: l'ora locale, il mese, l'offset, tutto come stringhe), salvata dove il foglio è dichiarato: da F8.29 anche lo stato dentro il foglio tornerebbe da solo.

**Trappole.** Un `minimumInstant` dopo `maximumInstant` fallisce subito (`require`). Passare `clock = Clock.systemUTC()` e uno `zone` diverso da quello dell'utente sposta i giorni: la zona è quella in cui si legge il
calendario. Le proposte con istanti **già passati** sono scartate dalla conferma, non nascoste: calcolale al momento di mostrare il foglio, non alla creazione della schermata. Il foglio non sa nulla di ricorrenze, promemoria
o fusi dell'altro utente.

## Le pagine dentro un foglio: `FluidSheetPages` (4.0, F8.10)

**Cos'e'.** La navigazione dentro un foglio di iOS (un `NavigationStack` dentro `.sheet`), come le «Opzioni ›» del
foglio di condivisione di Foto: il foglio resta dov'e' e al suo detent, cambia solo cosa c'e' dentro. La usa
`FluidShareSheet` per le opzioni della copia ([condivisione.md](condivisione.md)).

```kotlin
var pages by remember { mutableStateOf(listOf(Pagina.Elenco)) }
FluidGlassSheet(visible = aperto, onDismissRequest = { aperto = false }) {
  FluidSheetPages(pages, onBack = { pages = pages.dropLast(1) }, Modifier.fillMaxWidth().weight(1f)) { pagina ->
    when (pagina) {
      Pagina.Elenco -> Elenco(onApri = { pages = pages + Pagina.Dettaglio })
      Pagina.Dettaglio -> Column(Modifier.fillMaxSize()) {
        FluidSheetPageBar("Dettaglio", onBack = { pages = pages.dropLast(1) }) { /* la spunta, se serve */ }
        Dettaglio()
      }
    }
  }
}
```

- **La pila la tiene l'app**: una pagina in piu' in cima e' un push, una in meno un ritorno (piu' pagine in meno: esce
  solo quella in cima). `onBack` chiede di togliere la cima; il foglio non si chiude mai da qui. Sulla prima pagina il
  back di sistema torna al foglio, che si chiude come sempre.
- **Il movimento e' quello delle pagine** (`FluidPageMotion`, un orologio solo): la pagina nuova arriva da destra con
  la molla `page()`, quella sotto arretra di un terzo (`belowParallax`) e **sfuma** (il quadrato della frazione d'uscita:
  sul vetro del foglio le pagine sono trasparenti e i due testi non devono sovrapporsi; a occhio, 24 novembre 2026).
- **Indietro** in tre modi, sulla stessa corsa: il tasto di `FluidSheetPageBar`, il back di sistema (predittivo: la
  pagina segue il gesto, e un gesto annullato rientra con `pageReturn()`) e il dito dal bordo sinistro (20 dp,
  `FluidPageMotion.EdgeZoneDp`, reclamato solo oltre lo slop orizzontale: un tocco sul bordo arriva ancora a chi sta
  sotto). Il rilascio lo decide `FluidPageMotion.backRelease`.
- **Nitide**: le pagine le muove il dito o un tocco, niente sfocatura. Col movimento ridotto il cambio e' immediato.
- Le pagine sotto restano composte (lo stato `rememberSaveable` di ognuna sopravvive al viaggio); quelle ferme sotto la
  cima non si misurano, non si disegnano, non ricevono tocchi e non sono nell'albero di TalkBack.
- **Il fuoco segue la pagina in cima** (R39, P-74). Se era nella pagina che si copre passa a quella nuova, senza
  accendere nessun controllo: Invio non preme più il tasto nascosto, il primo Tab (o la prima freccia giù, destra o
  sinistra) va al primo elemento, e il cursore lascia il campo che non si vede più. Tornando con la tastiera fisica torna
  all'elemento da cui si era partiti, per esempio «Avanti»; col dito nessun campo si riaccende da solo. Se la pagina nuova
  attiva da sé un suo campo, il fuoco resta lì; se era fuori dalle pagine (una testata del foglio) non si muove. Un
  elemento dentro una lista che scorre si ritrova solo se la lista porta `Modifier.focusRestorer()`. L'app non deve fare
  niente. Un `requestFocus()` dell'app su una pagina coperta passa; il Tab e le frecce no, nemmeno a pagina in movimento.
- `FluidSheetPageBar`: il chevron di vetro a sinistra (lo stesso delle pagine dell'engine), il titolo al centro
  (intestazione e nome del riquadro, che TalkBack legge quando la pagina arriva) e `trailing` a destra; tasti da 44 dp,
  come nella barra di un foglio di iOS 26.

## Token, costanti, Defaults

Le misure dei pannelli (`FluidPopoverMargin` 16 dp, `FluidPopoverGap` 10 dp, 620/360 dp, 78% di altezza, 38 dp del foglio,
110 dp e 900 dp/s del congedo, i 600 dp della finestra compatta, i 12 e 24 dp della conferma) sono `private` o `internal`
nei loro file: **non sono API**. Quello che un'app può leggere:

| cosa | valore |
|---|---|
| `FluidSheetScaffoldDefaults.MaxWidth` | 560 dp |
| `FluidSheetScaffoldDefaults.ContentPadding` | 20 / 16 / 20 / 16 dp (in alto 16: sotto il grabber ce n'è già un po', ma un pop-up non ha niente sopra e il suo angolo è da 22 dp) |
| `FluidSheetScaffoldDefaults.IconTileSize` | 44 dp (più della riga, 32: qui è l'unico segno) |
| `FluidSheetScaffoldDefaults.HeaderGap` / `BodyGap` / `HeaderToBody` / `BodyToActions` / `ActionGap` | 14 / 12 / 12 / 16 / 8 dp |
| `FluidMotion.PopoverFadeInMillis` / `PopoverFadeOutMillis` / `PopoverWindowFadeOutMillis` | 110 / 240 / 280 ms |
| `FluidMotion.PopoverWindowRunUp`, `PopoverWindowRunUpEnd` | 130 ms ease-in, fino al 92% del viaggio |
| `FluidMotion.PopoverWindowSettleX` / `PopoverWindowSettleY` | molle (0,55, 300) / (0,62, 300) |
| `FluidMotion.PopoverOpenX` / `PopoverOpenY` | molle (0,62, 260) / (0,74, 260), per il percorso senza MORPH né origine e per il foglio che sale |
| `FluidMotion.PopoverWindowExit` / `PopoverExit` | critiche, 620 / 420 |
| `FluidMotion.SheetSettle` | il foglio trascinato che torna: (0,9, 500) |
| `FluidMotion.MenuButtonGatherEnd`, `MenuButtonFirstRise` | dove finisce la raccolta della sorgente e comincia la risalita, sulla strada del viaggio: i tre tempi del menu, che popover, avviso e conferma riusano ([menu-liquidi.md](menu-liquidi.md)) |

I numeri del foglio di vetro (`FluidSheetDetentSpring` 0,8 / 290, `FluidSheetDetentSpringDown`, `FluidSheetVeilLagMillis`
60, il velo della pagina `FluidSheetDimLight` 23% e `FluidSheetDimDark`
31%) e i tempi del viaggio dalla sorgente (`fluidModalGeometrySpec`,
`fluidModalFocusSpec`) sono interni, con la loro fonte nel KDoc.

## Cosa è verificato dai test

- `FluidGlassModalStateTest` (engine-ui): una voce si registra una sola volta; lo smontaggio la porta via; il back chiude
  la più **recente**; una voce chiusa non è «presente»; `retire` chiude e mantiene la voce fino a `finishExit`.
- `FluidGlassModalContentTest`: `Expand` con contenuto e senza azioni disegna il contenuto (non un pannello vuoto); un
  pop-up e un foglio disegnano sempre il contenuto; foglio e pagina intera arrivano dal basso, il resto nasce da un'ancora.
- `FluidPopoverWindowCaptureTest` (engine-ui): la finestra del popover cattura la regione del viaggio e non lo schermo
  intero (e senza capi resta sul pannello); senza velo ha l'ottica dei pannelli sopra una pagina nitida; la goccia del
  viaggio dalla capsula, guidata come `FluidSourceJourney.drive`, si posa in meno di 1,5 s nel rettangolo arrotondato del
  pannello, col suo raggio.
- `F8p8bPopoverPixelsTest` (sample, Robolectric, pixel veri col vetro di ripiego: `GlassBody8` non compila sotto
  Robolectric): il popover della capsula nella scena della galleria lascia sotto di sé un'escursione di luminanza sotto
  40 su 255 dove la pagina nuda ne ha più di 150, le cifre del calendario restano a 4,5:1 e i lati del pannello a riposo
  sono diritti al pixel; lo stesso per un popover qualunque nato da una sorgente.
- `FluidPopoverKeyboardTest` (sample, Robolectric): il pop-up si posa sopra la tastiera; la conferma con la sorgente sta
  sopra il comando, il primo tocco fuori la chiude e basta (F8.101), il tocco dopo arriva alla pagina; senza sorgente è al
  centro con Annulla.
- `F8p101OutsideTouchTest` e `F8p101OutsideTouchOptionTest` (sample, Robolectric, tablet e telefono): di serie il tocco
  fuori dalla card della pillola o da un popover parallelo li chiude e il tasto sotto («Elimina») non riceve il clic, uno
  scorrimento che parte fuori chiude la card e non scorre la lista, sopra un altro modale il tocco fuori chiude il popover e
  basta; con `PassThrough` il comportamento di prima; i tasti della card agiscono, Indietro chiude, TalkBack raggiunge la
  card e la pagina.
- `F5b1ModalTraceTest` (engine-ui): il popover si adatta a foglio solo se richiesto; la conferma sta sopra la sorgente e al
  centro senza; il velo segue la posizione del foglio nei due versi del trascinamento; faccia e inchiostro non sono mai
  visibili insieme e la forma torna allo stesso contorno; la goccia della conferma resta ferma fino a 133 ms e la lente
  mette a fuoco dopo quella del popover. Scrive le sei tracce di `tools/glassbench/traces/f5b-1`.
- `FluidSheetScaffoldLayoutTest` e `FluidRowsAndSheetsTest` (sample, Robolectric): corpo = quello che resta dopo testata e
  tasti; tasti in vista sotto un corpo più lungo del foglio; larghezza massima; conferma e annulla sono due cose;
  il tasto invio conferma solo se valido; un valore fuori misura mostra la frase e tiene spento il tasto.
- `FluidPromptAlertTest`: vuoto = `Incomplete`; trim uguale per validare e confermare; selezione d'apertura.
- `F8p29ModalStateUiTest` (`sample`, Robolectric, F8.29): dopo una ricreazione (`StateRestorationTester`, e una volta
  `ActivityScenario.recreate()`) tornano il campo scritto e il contatore in un foglio, lo stato di un pop-up, di una
  pagina intera e del contenuto di un avviso, ognuno il suo per due pop-up dichiarati nello stesso punto, il passo del
  benvenuto e la pagina aperta di `FluidSheetPages`; un contatore nella pagina, fuori dal modale, dice che la ricreazione
  salva davvero. Chiuso e riaperto il foglio riparte da zero, anche dopo una ricreazione; un foglio che l'app non riapre
  dopo la ricreazione, o tolto dalla composizione, non riporta lo stato vecchio.
- `F8p29bPromptRecreateTest` (`sample`, F8.29b, `ActivityScenario.recreate()`): un `FluidPromptAlert` che l'app riapre
  tiene il testo scritto; nella galleria «Rinomina» di «Righe e fogli» resta aperto col testo. Il foglio di condivisione
  e il benvenuto della galleria con la ricreazione vera: `F8p29bShareRecreateTest`, vedi
  [condivisione.md](condivisione.md).
- `R5c2RecreateTest` (`sample`, R5, `ActivityScenario.recreate()`): «Rispondi» tiene la risposta; la correzione di un
  ricordo resta aperta col testo e la conferma di «Dimentica tutto» resta aperta; «Segnala un problema» torna col foglio,
  la frase, gli interruttori e i crediti, e a foglio chiuso la bozza resta per la prossima volta; lo screenshot della
  bozza ripristinata non si cancella come un orfano; il catalogo dei modelli torna aperto con la ricerca; il foglio
  degli arrivi finisce il salvataggio cominciato prima della ricreazione, una volta sola, e si chiude; il dock di Aria
  tiene la domanda scritta; la conferma di «Ripristina tutto» del Laboratorio resta aperta.
- `FluidContextLiftTest` (engine-ui): lo scrim dei modali è quello dei pannelli dipinti; i tre livelli del contestuale
  sono più scuri, in ordine e sotto il tetto della sfocatura; la manopola `ctxscrim`; la geometria del sollevamento (vedi
  [menu-liquidi.md](menu-liquidi.md)).
- `FluidContextBirthTest` (engine-ui): la nascita del menu contestuale contro i contorni di Apple, l'orologio, la card con
  la sua molla, il congedo; `ContestualeTraceTest` scrive le tracce `tools/glassbench/traces/contestuale/` e confronta la
  sagoma vera (con la goccia) con Apple fotogramma per fotogramma, e il costo (al più tre superfici e una cattura a tutto
  schermo per fotogramma).
- `FluidHostContentColorTest`: il testo negli host ha il colore della superficie sul tema scuro.
- `FluidMenuHandOffTest` (sample): l'avviso sta nell'host senza finestre di piattaforma, esce anche dopo la rimozione,
  un suo pulsante sceglie con un `Tap` e poi l'azione.
- `AllGlassTest`: la chiusura della pagina intera è un tasto di vetro e chiude; con un host `FluidSheet` è il foglio di
  vetro e dice «chiuso» una volta sola, dopo l'uscita.
- `FluidGlassSheetTest` (`engine-ui`): altezze dei detent, elastico e discesa intera, rilascio e chiusura, «grandezza»
  continua, il velo che insegue, rientro, angoli concentrici, dissolvenza, le due molle (salita e discesa) sulle curve di
  Apple; il velo della pagina oltre la soglia (zero fino alla quota, intero al detent sopra, al più due livelli ogni 6 dp,
  sempre intero senza soglia, mai senza un detent sopra) e i suoi livelli (23% come Apple, più dei modali).
  `FluidGlassSheetUiTest` (`sample`): la dichiarazione arriva al foglio dell'host, la maniglia e l'app lo spostano, il dito
  lo porta in cima e lo chiude, un dito fermo ferma la molla, con `undimmedUpTo` il tocco va alla pagina fino alla soglia e
  allo scrim sopra, il foglio di oggi resta com'era. Le tracce del banco: `F5b2SheetTraceTest`, col velo dei fogli di oggi.
- Lo zoom dalla sorgente: `FluidZoomTest` (`engine-ui`: sagome, dito, contenuto, raggi delle sorgenti), `FluidPageZoomTest` (`engine-ui`: la macchina delle pagine con la sorgente: avvio dalla sorgente, nascosta e
  rinata, ripiego, gesto interrotto e ripreso, pop che inverte il push, il ritorno sulla molla di Apple, `Slide` e
  `ShrinkSlide` invariate), `FluidZoomUiTest` (`sample`: la pagina nasce dentro la card, il foglio «Sposta» sale dal basso),
  le tracce `F5b3ZoomTraceTest` (`tools/glassbench/traces/f5b-3`; il foglio dal tasto è storico, con la copia dei suoi
  numeri in `F5b3SheetZoomHistory.kt`). I fogli sempre dal basso: `M1SheetFromBottomTest`, `M1TitlePanelPopoverTest`,
  `M1ZoomSheetFramesTest` (`sample`). I ritocchi di M1b: `M1bSheetsTest` (`sample`: dopo l'arrivo la cima non scende sotto
  il suo posto, a tutta altezza e a metà; il velo non va mai avanti alla corsa del foglio, chiaro e scuro; dopo
  `ActivityScenario.recreate()` il foglio è al suo posto dal primo fotogramma, col velo, e al detent scelto col dito;
  l'avviso pure (con `StateRestorationTester` il difetto non si vedeva: le molle finivano dentro il suo `waitForIdle`); un allegato aperto col campo a fuoco e la tastiera su chiude la tastiera e il
  foglio del visore arriva al fondo della finestra; la cima del foglio del visore sale con la luce che ha a riposo).
- **Le prove contro Apple** (`F5b4PresentationTraceTest`, `tools/glassbench/traces/f5b-4`): popover, conferma e avviso
  all'andata e al ritorno accanto ai fotogrammi di WWDC25 284 e 323; il foglio che sale (R4 B8), a tutta altezza (323), con
  la soglia di oscuramento, trascinato e interrotto, e dal tasto (284), col velo dei fogli di allora (12%, la soglia a
  scatto); si rendono con `glassmotion.py` (`pair`, `first`, `last`, `curve`). Lo zoom fra pagine si rende dalle tracce di
  F5B.3.
- **Il velo di oggi** (`F5bCorrSheetTraceTest`, `tools/glassbench/traces/f5b-corr`): la soglia graduata sul dito di Apple
  (nessun fotogramma oltre otto livelli di luce, il primo sotto uno) e il foglio fermo a metà e in cima, sul chiaro e sullo
  scuro, col velo di prima e con quello nuovo.
- `F8p79DrawerBesideRailTest` (`sample`, 6) e `F8p79WideScreensRulesTest` (`engine-ui`, 8; F8.79): il numero del rail (112 dp da 600 a 999 dp, zero altrove, anche con `keepRailOnWideScreens`); il pannello che comincia dopo il rail (124 dp con il
  margine, in RTL a destra), col rail rosso intatto sotto il velo, il rail che si tocca da aperto, la pagina velata che chiude, il pannello in uscita che non passa sul rail; senza `startInset` com'era.
- `FluidDrawerRulesTest` (`engine-ui`, 12) e `FluidDrawerTest` (`sample`, 17; 3.1.0): la larghezza (85% al massimo, mai negativa), il rilascio con la regola del back delle pagine (lento = distanza, spinta = chiude, contraria = tiene
  aperto), lo stato che salva solo «aperto o chiuso»; poi il comportamento: si apre col tasto e si chiude toccando la pagina oscurata, il back chiude il pannello e non la pagina, **menu → pannello → selezione → pagina**, riaperto torna
  davanti alla selezione, il dito lo segue 1:1 (anche dalla pagina oscurata) e verso destra non si muove, **nessun gesto dal bordo lo apre**, movimento ridotto, TalkBack (pagina nascosta, annuncio, «chiudi»), ricreazione, tolto da aperto.
- `R39M151DateTimeSheetTest` (`sample`, R39 · M-151, Robolectric): il calendario portato in vista, «Conferma» spento finché l'ora non è stata in vista e acceso dopo, acceso da una proposta e da un tocco sull'ora, il giorno scelto nei
  pixel veri sul tema scuro e in AMOLED, il sottotitolo senza secondi in italiano, in inglese e a 24 ore, le ruote al posto di «+» e «−», ore e minuti a 24 ore, AM/PM a 12 ore, «Aumenta» e «Diminuisci» per TalkBack;
  `R39M151SelectedDayContrastTest` (`engine-ui`: segno ≥ 3:1 e numero ≥ 4,5:1 su ogni accento e su ogni fondo, scuro e AMOLED), `R39M151BlockSeenTest` (quando un blocco conta come visto) e `R39M151SignatureTest` (le firme
  JVM della R38 restano).
- `R39AcDateTimeSheetTest.kt` (`sample`, R39-AC, Robolectric: `R39AcConfirmWhileTurningTest`, `R39AcKeyboardTest`, `R39AcSeenTest`) e `R39AcWheelDriverTest` (`engine-ui`): «Conferma» durante il lancio di ogni ruota, col dito ancora
  giù, col mouse, da TalkBack, a 12 ore e con le animazioni spente; l'ora che non si può scegliere col suo motivo; il primo dito su un'ora mai vista e il gesto annullato; tutto il foglio con la sola tastiera, l'anello nei pixel, M-151
  tenuto; telefono dritto e in orizzontale, tablet, schermo diviso, testo al 200%.
- `R39AcTwoWheelsTest` (`sample`, R39-AC): due ruote che si fermano insieme, per l'ora, la durata, il mese e l'anno, «Ripeti»; l'app che rifiuta; il giorno toccato alla posa. `R39AcNoonTest`: a 12 ore tutte le ore nei due versi, in italiano,
  inglese e coreano, mezzogiorno e mezzanotte a passi di 2 dp, due giri interi, i lanci. `R39AcPeriodWheelTest`: la ruota di AM e PM a ogni fotogramma, `R39AcNoonPureTest` (`engine-ui`) i conti.
- `FluidDateTimeMathTest` (`engine-ui`, 6) e `FluidDateTimeSheetTest` (`sample`, 10): salti e ripetizioni dell'ora legale, anni bisestili e confini di mese, primo giorno della settimana per lingua, limiti e riverifica del passato alla
  conferma, giorni locali a cavallo dell'ora legale e della mezzanotte, minuto iniziale dentro i limiti; la conferma una volta sola con la zona, l'annullo che non conferma, l'orologio riletto alla conferma, il foglio a testo grande, scuro,
  movimento ridotto e inglese, il back che annulla, lo stato che sopravvive al ripristino.
- `R38E116SearchPickerTest` (`sample`, R38 · E-116) e `R38ArchiveUiComponentsTest` (`engine-ui`): 380 voci con «Consigliati» (`featured = true`) in cima, badge ad alto contrasto, filtro chip categoria, ricerca senza accenti, voci disabilitate, semantica TalkBack (`Heading`, `Role.Button`, `Disabled`, `LiveRegion`) e regola del fuoco di E-108 bis (nessun furto di fuoco all'apertura di serie e nessuna riapertura tastiera su ricomposizione con `autoFocus = true`).
- `R39AlertFocusHandoffTest` (`sample`, R39 · E-168), con le due firme di `fluidGlassModalObscured`: il campo attivato
  dall'app resta attivo, nell'host e nella finestra; un `FluidPromptAlert` nato sotto un altro avviso, o interrotto da un
  altro avviso, torna pronto a scrivere, col dito e con la tastiera fisica.
- `R39P74PopoverKeyboardTest`, `R39P74PopoverReturnFocusTest`, `R39P74PopoverTalkBackTest` (`sample`, R39 · P-74): col
  popover modale (portale di base e menu «+» della barra di scrittura) il fuoco della tastiera entra nella prima riga, il Tab
  e Maiusc+Tab girano dentro le righe senza toccare la pagina, Esc e Indietro chiudono e, con
  `fluidGlassModalObscured(descendants = true)`, il fuoco torna al tasto «Aggiungi» (anche a chiusura chiesta dall'app);
  il popover parallelo resta com'era; per TalkBack, a popover aperto, solo le righe, nell'ordine, e nessun nodo da 1 dp.
- `R39ModalFocusTest` (`sample`, R39 · P-74), con le due firme di `fluidGlassModalObscured`: «Rispondi» porta il cursore nel
  campo della pagina da foglio, pagina intera e popover; dopo «Fine» Tab, frecce ed Esc restano del pannello; un Esc usato
  dal campo non chiude anche il foglio; con un avviso sopra un foglio o sopra la pagina il Tab gira nell'avviso, e alla
  chiusura il fuoco torna al tasto del foglio, mai alla pagina sotto il foglio; Esc come primo tasto dopo il dito chiude
  l'avviso, consegnato alla finestra come fa il sistema; il Tab di un menu non entra nel foglio che copre, ed
  Esc chiude il menu (o il suo sottomenu) e lascia il foglio.
- `R39SheetPagesFocusTest` (`sample`, R39 · P-74), con le due firme e con le animazioni accese e spente: il fuoco nelle
  pagine di un foglio, andando avanti, tornando, con una pagina senza niente da toccare e durante il movimento.
- `R39A11E6ObscuredDescendantsTest` (`sample`) e `R39ModalObscuredCompatTest` (`engine-ui`), R39 · A11-E6: la variante coi
  discendenti toglie a TalkBack i tasti della pagina sotto un modale e li ridà alla chiusura; la firma di sempre (e
  `descendants = false`) nasconde solo il contenitore; un popover parallelo non nasconde niente; le due firme JVM ci sono.
- `R39A11E27FocusAnchorTest` (`sample`, R39 · A11-E27): l'ancora da 1 dp dell'host e del cassetto prende il fuoco come
  prima (modalità tocco e tastiera) e non è un nodo che TalkBack raggiunge.
- `R39FY73ModalTraceUnitTest` (`engine-ui`) e `R39FY73ModalTraceTest` (`sample`), R39 · FY-73: le tre sezioni asincrone
  per modale si aprono e si chiudono in coppia con lo stesso identificativo (anche chiudendo prima del primo fotogramma,
  riaprendo durante l'uscita, togliendo la voce), identificativi diversi per modali diversi; a tracciamento spento
  nessuna chiamata.
- `R39FY83SheetCenterTest` (`sample`, R39 · FY-83): sul tablet (1205 × 753 e 753 × 1205 dp) il foglio coi detent aperto
  dalla voce di un menu è largo 620 dp e sta a `(larghezza − 620) / 2` a ogni detent, dopo il passaggio della finestra da
  Media a Grande e ritorno, e in ogni fotogramma della salita.
**Non è provato da nessun test**: il vetro (gli host dei test hanno fondale nullo), i fotogrammi dell'arrivo e
dell'uscita sul dispositivo (il banco li rende dalle funzioni, non dal disegno vero), la goccia dei pulsanti dell'avviso
sul vetro, il trascinamento fra i pulsanti, la tastiera sopra un `FluidPromptAlert` nell'host, il back predittivo durante
un viaggio dalla sorgente. Si guardano in mano.

## Dove guardare

Sorgenti in `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`:

| file | cosa c'è dentro |
|---|---|
| `FluidGlassModalPortal.kt` | il lato di chi dichiara: `FluidGlassModalPresentation`, `FluidCompactAdaptation`, `FluidPresentationMode`, `FluidContextAction`, il portale (con e senza sorgente, a `visible` e a `item`), `fluidExpandOrigin` |
| `FluidGlassModalHost.kt` | il lato della radice: lo stato dell'host, la voce che ogni modale vi registra (`FluidGlassModalEntry`: sorgente, modo, conferma in linea, soglia del foglio), `FluidGlassModalHost`, `fluidGlassModalObscured`, lo stato salvato dentro i modali (`FluidModalSavedKey`, F8.29), i layer per famiglia (`FluidGlassModalLayer`, `FluidGlassModalPaneLayer`), il velo dei fogli e delle presentazioni dalla sorgente (`FluidPresentationScrim`), il tocco fuori da un compito parallelo |
| `FluidGlassModalScrim.kt` | lo scrim di vetro (`FluidGlassModalScrim`) e i suoi livelli: `FluidScrimLook` (`Modal`), i tre del contestuale (`FluidContextScrimLevel`, di serie `FluidContextScrimLook`, in vigore `FluidContextScrimTuning`), il tetto della sfocatura |
| `FluidGlassModalPopover.kt` | la finestra ancorata (`FluidAnchoredPopover`), il suo posto e il ritaglio del contenuto in viaggio; il viaggio dalla sorgente lo legge da `FluidSourceJourney` (raccolta, faccia e inchiostro, lente, tempi), estratto in `FluidSourceJourney.kt` da F6B.4 perché lo usa anche l'avviso che nasce dal tasto; qui restano i numeri privati del moto |
| `FluidGlassSheet.kt` | `FluidGlassSheet`, `FluidSheetDetent`, `FluidSheetTransition`; la logica pura dei detent (altezze, elastico, rilascio, «grandezza», rientro, angoli concentrici, soglia e velo della pagina: `fluidSheetDim`, `FluidSheetDimLight`) e i suoi numeri; i sovraccarichi superati con `source` (M1) |
| `FluidSearchPickerSheet.kt` | R38 · E-116 · `FluidSearchPickerSheet`, `FluidSearchPickerSection`, `FluidSearchPickerBadge`, `FluidSearchPickerTags`: foglio di scelta con ricerca, gruppi (`featured` in cima), badge e regola del fuoco di E-108 bis |
| `FluidGlassModalSheet.kt` | il foglio (`FluidSheetPane`: detent, maniglia, velo, chiarore del dito, soglia; sempre dal basso) e la pagina intera (`FluidFullScreenPane`), la barra in cima della pagina intera |
| `FluidTransitionSource.kt` | le sorgenti delle transizioni e la sorgente consumata |
| `FluidConfirmationDialog.kt` | `FluidConfirmationDialog` (con e senza dato) e la sua posa sopra il comando (`fluidConfirmationFrame`) |
| `FluidLiftedPreview.kt` | la card sollevata del menu contestuale (`FluidLiftedPreview`): partenza dalla riga sotto il dito, l'immagine sulla sagoma (`fluidLiftContentMap`), l'anteprima personalizzata e lo scambio attraverso la sfocatura |
| `FluidContextMenu.kt` | il menu contestuale dal lato di chi lo apre: `FluidContextMenuController`, `rememberFluidContextMenu`, `fluidContextMenuAnchor`, `fluidContextMenu`; il sollevamento per l'host (`FluidContextLift`) e la sua geometria pura (`fluidLiftedFrame`, `fluidContextPreviewFrame`, `fluidLiftStartFraction`, `fluidContextPreviewRadii`); la nascita del menu (`FluidContextBirth`, `FluidContextBirthProfile`, `fluidContextBirthSlab`) |
| `FluidMenuLayer.kt` | i layer dell'host per i menu (`Expand`, contestuale) e per l'avviso e la conferma (`FluidAlertLayer`, la card, i pulsanti con la goccia, il viaggio dalla sorgente) |
| `FluidSheet.kt` | `FluidSheet` (deprecato), `FluidGrabber`, `FluidAlert` (con e senza sorgente, a dato), `FluidAlertAction`, il `Dialog` di ripiego |
| `FluidSheetScaffold.kt` | `FluidSheetScaffold`, `FluidSheetScaffoldDefaults`, `FluidConfirmSheet`, l'aritmetica pura del budget |
| `FluidSheetPages.kt` | le pagine dentro un foglio (`FluidSheetPages`, `FluidSheetPageBar`, `FluidSheetPagesTags`; 4.0, F8.10) |
| `FluidPromptAlert.kt` | `FluidPromptAlert`, `FluidPromptValidation`, `fluidPromptNotBlank` |
| `FluidMotion.kt` | i token (`Popover*`, `SheetSettle`, e i menu: vedi [menu-liquidi.md](menu-liquidi.md)) |

Il sample che li usa: `catalog/RowsAndSheetsDemo.kt` («Righe e fogli», in tre capitoli: le righe, le presentazioni, i
fogli e gli avvisi di sempre) con `presentations/PresentationsChapter.kt` (le presentazioni nell'ordine: il popover dal tasto
della barra, la conferma sopra «Elimina», l'avviso con e senza sorgente, i fogli di vetro coi detent, la soglia e la
dissolvenza, l'ingresso dello zoom), `ZoomDemo.kt` (le card che diventano pagine e il foglio «Sposta», che sale dal basso),
`MaterialTab.kt` (portali con e senza origine, foglio), `catalog/MenusDemo.kt` (i menu in quattro capitoli: dal tasto e dal gruppo, la struttura, il contestuale con l'anteprima e la forma, la riga di debug dello sfondo; in fondo l'avviso a due e a tre pulsanti), `catalog/AllGlassDemo.kt` (la pagina intera),
`GalleryActivity.kt` (la radice con i tre host).
