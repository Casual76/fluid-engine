<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/toolbar.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# La barra dichiarata (`toolbar`)

Dalla 4.0 (piano «iOS in Android», F4A.2) i tasti della barra in alto di una `FluidScreen` si **dichiarano**: la pagina
dice chi sono (un'icona, una scritta, l'azione principale, la conferma, indietro, Chiudi, uno spazio, un gruppo, ciò che
sta sempre nel menu «Altro»), e la barra decide da sola gruppi, vetri, misure e trabocco. Ogni cambio di stato della
pagina (da «sfoglia» a «seleziona», un tasto che diventa principale, un tasto che non ci sta più) **si trasforma da solo
sul piano flottante**: la pagina non scrive animazioni. È `toolbar { ToolbarItem(…) }` di SwiftUI. **Ogni pagina nuova la
usa, anche con un tasto solo.** Lo slot `actions` resta identico per le pagine già scritte, non per cose nuove: i suoi
tasti non hanno un `id` e fra due pagine non si riconoscono. Se la pagina passa `toolbar`, vince `toolbar`.

Con le altre famiglie: il piano flottante che porta i vetri è in [piano-flottante.md](piano-flottante.md); la schermata,
il titolo grande e il bordo dello scorrimento in [schermata.md](schermata.md); la barra in basso (tab bar, capsula, campo
di ricerca) in [barre.md](barre.md); la barra unica dell'host delle pagine in [pagine-back-e-barra.md](pagine-back-e-barra.md).
Le firme: [../api/barre.md](../api/barre.md).

**Modello mentale.** La pagina scrive **lo stato**, con un `if`, come per il piano flottante. L'`id` di un tasto è la sua
identità fra due stati: **lo stesso `id` è lo stesso tasto**, che resta, si sposta o cambia icona; un `id` nuovo nasce dal
vicino o compare per lente. La barra fa un vetro per gruppo, e un gruppo che guadagna o perde un'icona è **lo stesso
vetro** che si allarga o si stringe.

**Lo stesso `id` non basta.** Perché un tasto comune a due stati (o a due pagine) resti lui, e non esca e rinasca, deve anche
stare **dallo stesso lato**, **non incrociare** un altro tasto comune e non allontanarsi dal suo bordo di più di una volta
e mezza la sua larghezza (69 dp; il bordo è la fine per i tasti di fine, l'inizio per quelli d'inizio). Quindi **i tasti
comuni si dichiarano per ultimi** (per primi, dal lato dell'indietro). Con «Aggiorna» comune alle due pagine:

| da | a | che cosa fa «Aggiorna» |
|---|---|---|
| aggiorna | cerca, filtra, **aggiorna** | resta fermo al pixel: i tasti nuovi gli nascono accanto |
| aggiorna | **aggiorna**, cerca | scivola di un posto |
| aggiorna | **aggiorna**, «+» tinto (`primary`) | scivola e fa posto al «+», che nasce dal suo fianco |
| aggiorna | **aggiorna**, cerca, filtra | dovrebbe spostarsi di 92 dp: **esce e rinasce** |
| cerca, aggiorna | **aggiorna**, cerca | si incrociano: **escono e rinascono** |
| aggiorna, in fondo | **aggiorna**, all'inizio della barra | cambia lato: **esce e rinasce** |

La prova è `R39AfCommonButtonPlaceTest` (`engine-ui`).

## Il caso tipo

```kotlin
var selecting by remember { mutableStateOf(false) }
FluidScreen(title = "Note", onBack = back, toolbar = {
  if (selecting) {
    button("share", FluidIcons.IosShare, "Condividi", onClick = share)
    button("delete", FluidIcons.Delete, "Elimina", onClick = delete, role = FluidButtonRole.Destructive)
    confirm(onClick = { selecting = false })          // la spunta tinta, sola a destra
  } else {
    text("select", "Seleziona", onClick = { selecting = true })
    button("more", FluidIcons.MoreHoriz, "Opzioni", onClick = more)
  }
}) {
  items(notes) { … }
}
```

Nessuna animazione: l'indietro resta fermo (lo stesso vetro), «Seleziona» e i tre puntini se ne vanno, condividi ed
elimina nascono **in un vetro solo** (sono icone vicine), la conferma nasce tinta e sola a destra. È la scena
`sfoglia-seleziona` della pagina «Barre (prova)» della galleria.

## La DSL

| chiamata | che cosa è | gruppo |
|---|---|---|
| `back(onClick, label?, id = FluidToolbarIds.Back)` | il chevron in un tondo di vetro, a sinistra. Con `FluidScreen(onBack = …)` e senza un `back` o un `close` dichiarati lo mette la barra | a sé |
| `close(onClick, label?, id = FluidToolbarIds.Close, placement = Navigation)` | la X in un tondo di vetro, di serie dove sta l'indietro | a sé |
| `confirm(onClick, label?, id = FluidToolbarIds.Confirm, enabled, tint, action, state, disabledReason)` | la **spunta tinta** (di serie l'accento, icona chiara), a destra: l'azione principale | a sé |
| `primary(id, icon, label, onClick, enabled, tint, action, state, undo, disabledReason)` | l'azione principale con un'icona sua, vetro tinto | a sé |
| `button(id, icon, label, onClick, placement, priority, role, tint, selected, enabled, badge, badgeDot, sharedBackground, action, state, undo, caption, disabledReason)` | un tasto con un'icona (28 dp) | con le icone vicine dello stesso lato |
| `text(id, text, onClick, placement, priority, role, tint, enabled, disabledReason)` | un tasto con una scritta («Seleziona»), largo quanto la scritta misurata più 16 dp per lato | a sé (testo e icone mai insieme) |
| `item(id, label?, width = 46.dp, placement, priority, onClick?, menu?, opensOn) { … }` | un elemento **libero col suo vetro** per ciò che la DSL non copre (un avatar, un indicatore); con `menu` apre il suo menu **dal suo vetro**; senza nome, tocco e menu è un controllo suo (vedi «L'elemento libero: il menu, i controlli suoi, la sincronizzazione», F8.67) | a sé |
| `sync(status, onRetry?, id = FluidToolbarIds.Sync, placement, priority = High)` | **l'indicatore della sincronizzazione**: il glifo di `FluidSyncIndicator` col suo vetro, che al tocco apre il dettaglio di `FluidSyncAction` (F8.67) | a sé |
| `spacer(width?)` | uno spazio fisso: spezza un gruppo in due vetri (di serie 12 dp, la distanza fra due gruppi) | — |
| `flexibleSpacer()` | uno spazio flessibile: spinge ciò che segue all'altro estremo | — |
| `group(id, placement, priority, sharedBackground) { … }` | un gruppo esplicito: i suoi tasti stanno insieme e non si uniscono ai vicini di fuori | il suo |
| `overflow(label?) { … }` | ciò che sta **sempre** nel menu «Altro» (il tasto coi tre puntini) | — |
| `title(mode, subtitle?, menu?, panel?, selectorHint?, panelCompactAdaptation?, inlineSubtitle = false, icon = null)`, `subtitle(text)` | il modo del titolo (`Large`, `Inline`, `None`) e il sottotitolo; con `menu` o `panel` il titolo è un **selettore** (vedi «Il titolo che diventa selettore», F6B.11); il pannello sul telefono è di serie un foglio dal basso (M1). Con `mode = Inline` e `inlineSubtitle = true` (spento di serie, R38 · P-82) il sottotitolo resta visibile sotto il titolo su una riga (anche in `FluidPageHost`, `FluidPageChrome` e a testo 200% / RTL) con semantica `heading()` unita per TalkBack; `icon` aggiunge un piccolo slot opzionale (max 18 dp) accanto al titolo. La firma a 6 parametri resta `@Deprecated(HIDDEN)` | — |
| `search(spec)` | la ricerca della pagina (vedi «La ricerca») | — |
| `selection(state, count, onSelectAll, onDone, placement, labels, doneId, captions) { … }`, `selectButton(onClick)` | la barra in selezione e il tasto «Seleziona» (vedi «La selezione», F6B.1; `captions` le scritte sotto le icone della capsula, F8.110) | il conteggio al centro, «Fine» e «Seleziona tutto» a sé; le azioni nei loro gruppi |
| `undoCountdown(id, countdown, placement, priority)` | un «Annulla» temporaneo col suo vetro, che si riempie e poi esce (vedi «Il contatore Annulla», F6B.4) | a sé |
| `split(id, text, onClick, label, menuLabel, placement, priority, enabled, disabledReason, menu)`, `split(id, icon, label, onClick, …)` | il **tasto diviso**: l'azione e la freccia in un vetro solo, divise da un filo (vedi «Il tasto diviso», F6B.11) | a sé |
| `action(id, icon, label, onClick, placement, priority, enabled, disabledReason, menu)` | un'icona col menu nascosto: tocco = azione, pressione lunga = menu (R1 N5, F6B.11). La forma senza `onClick`, col solo menu, è quella di F5A | con le icone vicine |
| `keyboard(context, alwaysVisible, fieldFocused) { … }` | la **barra sopra la tastiera**, una per campo: `context` è la chiave di contesto (vedi «La barra sopra la tastiera», F6B.9) | la sua barra |
| `activity(hidden = false, placement = FluidActivityPlacement.Title)` | dove questa pagina mostra la **pillola di attività**: di serie al posto del titolo; `hidden` la toglie, `Trailing` la tiene fra i tasti (vedi «La pillola di attività», F6B.10) | al posto del titolo |

`role`: `FluidButtonRole.Destructive` colora l'icona (e la voce del menu) col colore d'errore; `Confirm` e `Close` fanno
del tasto una conferma o un Chiudi; `Cancel` lo mette a sinistra. `placement` (`FluidToolbarPlacement`) e `priority`
(`FluidToolbarPriority`: `Low`, `Automatic`, `High`) sono quelli di SwiftUI; `Principal` mette un elemento **al centro, al
posto del titolo**. `id` diversi per tasti diversi: due tasti con lo stesso `id`, o due azioni principali (una conferma
**e** una principale), sono un errore del modello.

**Dichiara la barra intera dal primo fotogramma.** Un tasto dentro `if (dati != null)` nasce quando arriva il dato, a pagina
ferma: spunta da solo e il passaggio fra le pagine è già finito. Meglio dichiararlo subito, spento, col motivo.

**Spiegare un tasto spento (R39, E-144).** Su `button`, `text`, `primary`, `confirm`, `action` con azione
principale e `split`, passa `enabled = false, disabledReason = motivo`. Il tasto resta attenuato. TalkBack
annuncia che è disattivato e legge il motivo. Il tocco mostra lo stesso fumetto delle voci di menu, senza
eseguire il comando. Vale anche in `selection { … }` e per il tasto finito in «Altro». Di serie il motivo
è `null`. Un testo vuoto o un tasto acceso non mostrano il fumetto.

## Che cosa fa da sola

- **I gruppi** (R1 B1–B10): le icone vicine sullo stesso lato condividono un vetro; una scritta, l'azione principale, la
  conferma, indietro e Chiudi hanno il loro; uno `spacer` spezza un gruppo, un `flexibleSpacer` separa e spinge. Un gruppo
  si **divide** quando un suo tasto diventa principale, e torna unito quando smette.
- **Le misure** (`FluidMetrics`): icone da 28 dp, freccia Indietro da 25 dp, vetro alto 46 dp e passo da 46 dp
  dentro un gruppo. Tra due gruppi ci sono 12 dp, dai bordi 16 dp.
- **Il trabocco** (R5 B11): al più tre gruppi, «Altro» **compreso**, oltre ai vetri d'uscita (indietro e Chiudi) e, in
  selezione, a «Seleziona tutto», che prende il posto dell'indietro (F6B.12): su iPhone si vedono indietro più tre vetri. Le uscite occupano comunque larghezza; quando il posto non basta escono prima
  i tasti `Low`, poi `Automatic`, poi `High`, a parità i più interni.
  Il tetto vale anche su tablet largo. Un gruppo esplicito tiene insieme i tasti visibili, ma la priorità decide
  per ogni tasto chi resta in barra. Indietro, Chiudi e la principale hanno precedenza. In una finestra stretta
  la conferma testuale si accorcia e il suo nome accessibile rimane intero. Se lo spazio fisico è insufficiente
  anche per le lenti, «Altro» resta visibile e raccoglie i comandi. Le azioni disabilitate rimangono spente
  nel menu e TalkBack propone solo le azioni eseguibili.
  Con `FluidToolbarPlacement.BottomBar` lo spazio e il menu «Altro» si calcolano nella barra inferiore.
  Una testata autonoma (`FluidCollapsingTopBar` o `FluidPageChrome` senza host) conserva quei comandi nel proprio «Altro».
  `PinnedTrailing` occupa il bordo destro. Con la ricerca attiva si sposta nel menu «Altro» e alla chiusura ritrova il suo posto.
- **Il piano**: la barra è un `FluidGlassContainer` alto quanto la riga; ogni gruppo è un pezzo con l'identità del suo
  vetro (`FluidToolbarGlassId`: il gruppo **alla nascita** del vetro, che il registro del piano espone), così un gruppo
  che cresce è lo stesso vetro, una divisione lascia il vetro alla parte più grande e le altre nascono dal vicino, una
  fusione lo prende dalla parte più grande e le altre confluiscono. Un tasto che il modello fa ripartire per lente
  (troppo lontano, incrociato) non trascina il suo vetro. **«Troppo lontano» si misura dal bordo a cui il tasto è
  ancorato, nella barra di ogni stato** (M-147 di Pampa Mail, R37): dall'inizio per i tasti d'inizio, dalla fine per
  quelli di fine (anche `PinnedTrailing`), dal centro per il centro. Una barra che cambia larghezza di molto in un passo
  (la lista accanto alla mail col movimento ridotto, o con un fotogramma lungo) non fa ripartire un tasto che resta al
  suo bordo: fino alla R37 l'avatar di Mail, fissato in fondo, usciva e rinasceva per lente, e per un fotogramma mancava
  mentre il vetro di prima restava al posto vecchio. A larghezza uguale la regola è quella di prima.
- **Il contenuto**: ogni tasto ha la sua chiave di contenuto (simbolo, tinta, selezione) in una
  `FluidGlassContentTransition` sua: un tasto che cambia icona la incrocia sfocandosi e il vetro non si muove; quello che
  resta mantiene la propria identità. Quando esce, il simbolo si sfoca alle coordinate che occupava nella barra.
  Il vetro che si stringe può coprirlo. Quando si sostituisce il contenuto, entrata e uscita condividono la finestra R7.
  Se l'identità ritorna durante l'uscita, la barra cancella la copia precedente.
  Il pezzo del gruppo passa `fluidGlassContentAnchor(Start/End)` secondo il lato (`Center` al centro): mentre la
  capsula cambia larghezza, il contenuto segue il bordo ancorato e ogni icona resta alla sua posizione d'arrivo,
  senza la deriva di metà variazione che produceva il centro. I bordi sono logici (anche RTL); un eventuale rimbalzo
  del bordo porta ancora il contenuto con sé. Fuori dalla barra l'ancora di serie è `Center`, identica al piano F3.12a.
- **I tempi di un gruppo che cambia larghezza** (F4A.5b, misurati sulle due clip di Apple a tempo vero, il telefono a
  4:44 e il render a 4:48, che coincidono): è un **cambio di larghezza** del piano (`FluidMotion.PlaneResizeMillis`,
  535 ms a vista). Il bordo che si chiude o si apre parte dopo 24 ms e fa metà strada a ~175 ms (fino a F4A.5 a ~90);
  il vetro intero è **trascinato** nel suo verso di 0,155 H, al colmo a ~300 ms, e torna (il «+» di Apple va a destra
  di 0,16 H e torna; il «rientro» del bordo fermo del gruppo che si allarga è lo stesso trascinamento), e l'icona che
  resta va col suo vetro, senza scivolarci dentro; il vetro si gonfia del 13,5% a ~200 ms. Il tondo che nello stesso
  cambio **cambia solo simbolo** respira (+16,5% a ~200 ms): il gruppo dichiara al piano cosa porta
  (`fluidGlassContentKey`, interno). Un cambio fatto **solo** di icone non muove i vetri.
- **Il contenuto che resta** (F4A.5b): l'icona che resta in un gruppo che cambia larghezza **si ammorbidisce come in
  Apple** (0,8 della sfocatura dello scambio, nitida a ~300 ms) e torna: è la scelta di Alessio del 17 novembre 2026
  («morbido, come Apple»), sulle clip del telefono a tempo vero. Con `gallery.tune barkeep=sharp` resta nitida (com'era
  fino a F4A.5). Un’icona che conserva ID e simbolo ha una sola copia visibile lungo tutto lo scambio.
- **Un tasto che si sposta si sfoca mentre corre** (R39, richiesta di Alessio del 17 dicembre 2026): nitido da fermo, morbido
  nel verso del moto quando va veloce, nitido all'arrivo. Vale per le icone e per le facce libere (`item`, `sync`), fra due
  stati e fra due pagine; un tasto che non cambia posto resta nitido al pixel. Nessun parametro. Le regole sono in
  [piano-flottante.md](piano-flottante.md), «Il contenuto che si sposta si sfoca con la velocità»; per confrontare,
  `gallery.tune barmotion=off|soft|strong`.
- **La strada di un'icona che resta.**
  Quando cambia gruppo, l’icona segue la lastra tra il posto iniziale e quello finale. Le icone mantenute nello stesso
  gruppo seguono la larghezza effettiva del vetro tra i propri centri nella barra. Se il posto coincide nei due stati, il
  glifo resta sul pixel di layout anche quando il vetro rincula.
  Il criterio è «chi resta non salta». In `principale` l'apertura del varco richiede 12 dp fra i due riposi
  con l'ancora a destra. Il glifo e il suo bersaglio percorrono la stessa traiettoria e tornano allo slot al termine.
- **Selezione e tinta per tasto.** `selected` colora lo sfondo del singolo posto e la sua icona. Il vetro di un’azione
  principale ha la sua pellicola anche accanto a un gruppo neutro. La tinta sfuma attraverso il collo e si spegne
  mentre la lastra entra nel vicino. Il simbolo assume il colore della nuova azione in proporzione alla pellicola visibile.
  Il fondo della selezione e l'accento del glifo leggono lo stesso progresso. Una ripartenza del vetro conserva la pellicola già mostrata.
- **Il titolo**: `Large` (di serie) è il titolo grande che scorre e si aggancia, com'era; `Inline` è solo quello
  agganciato (nessun titolo nella lista); `None` nessuno. Il **sottotitolo** sta sotto il titolo grande e, agganciato,
  sotto quello della barra, più piccolo (il titolo sale di 16 dp per fargli posto). Con `mode = Inline` e l'opzione
  esplicita `inlineSubtitle = true` (spenta di serie, R38 · P-82), il sottotitolo resta sempre visibile sotto il titolo
  su una riga (scalando proporzionalmente al 200% per restare nei 46 dp della riga) e titolo e sottotitolo sono fusi in
  un solo nodo `heading()` per TalkBack; lo slot opzionale `icon` posa un'icona piccola (fino a 18 dp, es. segno del
  ramo) accanto al titolo. Gli **inset** del titolo agganciato
  li dà la misura d'**arrivo** dei gruppi, non il vetro in volo: mentre un gruppo cambia larghezza il titolo non balla.
- **Semantica e bersagli**: ogni tasto ha il suo nome (`label`; indietro, Chiudi, conferma e «Altro» con le parole
  dell'engine) e il ruolo di pulsante, la selezione e il numero del badge come stato; il bersaglio è almeno 48 × 48 dp,
  centrato sul tasto, senza cambiare il vetro. Un tasto spento ha il contenuto al 38%.
  Per un avatar o un contenuto libero si danno nome e comando al posto, per esempio
  `item("profilo", label = "Profilo", onClick = apriProfilo) { Avatar() }`. TalkBack legge quel nome e invoca
  la stessa azione dal trabocco. Un `item` **senza** `label`, `onClick` e `menu` è invece un controllo suo (F8.67): il
  contenuto tiene la sua semantica e il suo tocco, e la barra non gli mette sopra un bersaglio. Per `back()` e `close()` il callback è obbligatorio e manca un parametro
  `enabled`. Per rimuovere l'uscita durante un salvataggio occorre anche togliere l'eventuale `onBack` automatico.
  Le parole di serie vengono da `LocalFluidLabels`: `back`, `close`, **`confirm`** («Conferma» / «Confirm») e
  **`more`** («Altro» / «More»), personalizzabili alla radice e indipendenti da `dateTimeConfirm` e `actions`.
- **I tasti tengono il dito** (M2, F7.36, la scelta di Alessio del 28/11). Il bersaglio di ogni tasto (anche le due zone
  del tasto diviso, «Altro», il tasto in viaggio fra due barre) usa il gesto dei pulsanti dell'engine
  (`FluidPressGrip.HoldsFinger`): il dito che scende su un tasto è suo fino al sollevamento, e **il foglio, la pagina o
  il ritorno col dito sotto non se lo prendono** (fino alla R8 il dito in giù da un tasto in alto portava giù il foglio
  del visore). La pressione parte al contatto; il click scatta anche dopo un trascinamento se il dito si alza sul tasto
  più 16 dp, oltre no; il click lungo dei menu dichiarati scatta solo se il dito è rimasto entro lo slop. La pressione
  la crea la barra, una per gruppo, e la guidano i bersagli; il vetro la disegna e basta (`fluidGlassDriven`, senza il
  `fluidPressTracking` che guardava il dito da parte). Le vibrazioni sono quelle di prima (il colpo del click, `Open` per
  i menu): il gesto non ne aggiunge.
- **Cosa si muove sotto il dito.** Tenuto premuto un tasto di un **gruppo**, si muove **tutta la capsula** del gruppo:
  cresce, si illumina dal dito e lo segue con l'elastico di F7.23 (`FluidPressFollow.Capsule`), come il «+» nella capsula
  di WWDC25 219. Un tasto **da solo** (l'indietro, la principale, un tondo) ha l'aspetto di oggi e segue il dito con la
  fisica dell'engine 3 (`FluidPressFollow.Button`, vedi [controlli.md](controlli.md)).

## La barra in basso

Una `FluidScreen` posa automaticamente i comandi sopra la navigazione di sistema. Se l’app fornisce
un inset per la tab bar, i comandi stanno sopra di essa. La lista riserva lo spazio per l’ultima riga.
Per lasciare il filtro a sinistra e le altre azioni a destra si mette lo spazio flessibile nel gruppo in basso.

```kotlin
toolbar = {
  group("foto", placement = FluidToolbarPlacement.BottomBar) {
    button("filtro", FluidIcons.FilterList, "Filtra", apriFiltri)
    flexibleSpacer()
    button("preferito", FluidIcons.Favorite, "Preferito", cambiaPreferito)
    if (separato) spacer()
    button("aggiungi", FluidIcons.Add, "Aggiungi", aggiungi)
  }
}
```

Ogni posto misura 48 dp e porta l’icona della barra da 28 dp. Con lo spaziatore fisso il più si stacca
dal gruppo col collo del piano e il suo bersaglio lo segue; togliendolo i vetri si riuniscono. Un gruppo annidato
eredita la posizione del genitore, un tasto con posizione esplicita usa la propria. Se esiste solo la barra in alto,
i comandi `BottomBar` che non trovano posto finiscono in «Altro». In un `FluidPageHost` la barra inferiore appartiene
all’host: al push e al pop legge la dichiarazione della destinazione, il comando che c’è in tutte e due le pagine resta
al suo posto (mentre il gruppo cambia larghezza va col bordo del suo vetro e torna, come il più di Apple: vedi
[barre.md](barre.md)) e gli altri entrano ed escono stringendo il gruppo. Durante il gesto annullabile conserva i comandi della pagina
in primo piano. La politica `barMinimize` della pagina guida anche il ritiro verso il basso. La capsula che la pagina
posa da sé (`FluidFloatingCapsule`) è in [barre.md](barre.md).
La galleria: Chrome → «Barra in basso» (`--es gallery.page BottomBar`), primo capitolo.

## Le sorgenti delle transizioni (F5A.1)

Ogni elemento posato della toolbar dichiarata ha una sorgente con il proprio `id`. Nel contesto della pagina che
dichiara la barra, `rememberFluidToolbarTransitionSource("ordina")` restituisce il riferimento all'elemento.
Tutti i tasti di un gruppo restituiscono la stessa capsula. Il riquadro viene dal pezzo del piano a riposo e dal suo
ritaglio in viaggio, compresi i raggi correnti. Se il piano non ha il pezzo, si usa il riquadro del tasto.

Un comando trasferito nel trabocco perde la propria sorgente finché resta una voce del menu. «Altro» ha un'identità
interna che la barra può usare per aprire il trabocco dalla sua capsula.
L'host usa il contesto della pagina che dichiara la barra, così due pagine possono dichiarare lo stesso `id`.
Il riferimento della pagina di partenza torna disponibile quando la pagina riprende il suo posto. Vedi
[Sorgenti delle transizioni](menu-modali.md#sorgenti-delle-transizioni).

**Di che cosa è sorgente un tasto della barra**: di un popover (`FluidGlassModalPortal(source = …)`), di una notifica e di
una pagina (`zoom = FluidZoomStyle.fromToolbar("scrivi")`, [pagine.md](pagine.md)). Può esserlo anche di un avviso
(`FluidAlert(source = …)`) o di una conferma (`FluidConfirmationDialog(source = …)`), ma non è la regola: di serie stanno
**al centro**, per scelta di Alessio del 17 dicembre 2026. **Mai di un foglio**: sale sempre dal basso (M1, scelta di Alessio
del 28 novembre 2026), e il suo `source` è superato e ignorato. Vedi [menu-modali.md](menu-modali.md).

```kotlin
val filtri = rememberFluidToolbarTransitionSource("filtri")         // nel contesto della pagina che dichiara la barra
FluidGlassModalPortal(…, source = filtri) { … }                     // il popover nasce dal tasto e ci rientra
```

## La ricerca

**Testo e misure (R39).** Con `spec.withQuery(stato)` il campo legge uno `State<String>` e la pagina può
restare ferma a ogni carattere (P-89). Aggiorna lo stesso stato in `onQueryChange`. Se la pagina legge a sua
volta `stato.value` si aggiorna anch'essa. La forma con una stringa resta disponibile. Il campo in basso si
centra entro `FluidScreen.contentMaxWidth` insieme ai comandi vicini (P-90). La crescita si ferma nello spazio
che resta fra il velo in alto e la tastiera, anche con una riga sola (P-92).
**Se lì non ci sta nemmeno una riga, vince la riga** (R39-AC): su un telefono in orizzontale o a schermo diviso,
con la tastiera aperta, il campo sale sopra il velo quanto basta per una riga intera, anche col testo al 200%
(40 dp; il velo è sfumato e il testo resta leggibile). Prima si stringeva fino a 0 dp e non si vedeva che cosa si
scriveva. Non esce mai dalla finestra, né il vetro né i suoi limiti: se la finestra è più bassa di una riga il campo
è alto quanto la finestra. In quel caso il vassoio degli allegati non ha posto e torna appena c'è spazio. Aperta con
«Mostra comandi del campo», anche la fila dei comandi ripiegati è una riga da tenere intera. Il microfono accetta
`FluidSearchTrailing.voice(onVoice, label = nome)`. Senza nome usa ancora `FluidSearchLabels.dictate` (P-91).

La pagina passa `FluidScreen(search = FluidSearchSpec(…))` oppure `search(spec)` nella dichiarazione della toolbar, che ha precedenza. `query` e `onQueryChange` restano dell’app. Per controllare l’apertura dall’esterno si passano insieme `active` e `onActiveChange`. Altrimenti la schermata conserva lo stato anche alla ricreazione dell’Activity.

| Posizione | A riposo | Attiva |
|---|---|---|
| `Automatic` | In basso sotto 600 dp di larghezza disponibile, in alto a destra da 600 dp | Segue la sede risolta |
| `BottomBar` | Sopra la navigazione e l’eventuale tab bar | Sopra l’IME |
| `TopBar` | Sul lato finale della testata | Resta in alto. Con `expansion = AboveKeyboard` lo stesso editor scende sopra l’IME |
| `Principal` | Sotto il titolo | Segue il ritiro della testata |

Con `behavior = Automatic` più di due comandi nella stessa barra riducono il campo a una lente. `AlwaysVisible` e `CollapseToButton` scelgono esplicitamente la posa iniziale: `CollapseToButton` è la ricerca **minimizzata**, sempre un tasto a riposo. Il campo è un vetro del piano: la lente da 46 dp si allunga nella capsula alta 40 dp (la riga del tocco è alta 48 dp) mentre i vicini le fanno posto, senza ricatture durante il viaggio; il contenuto sta al layout d’arrivo. L’attivazione dà fuoco al campo. In basso, e in alto con `expansion = AboveKeyboard`, i comandi dichiarati della riga si raccolgono in «Altro»; **in alto, il campo che resta in cima (`StayAtTop`, e `Automatic` in alto) li inghiotte** (F6B.6): le icone si sfocano subito, i loro vetri confluiscono nel vetro del campo, e alla chiusura rinascono da lui col viaggio inverso. Testo e chiusura entrano con la sfocatura del contenuto. La X o il ritorno richiudono la ricerca conservando la query. `scopes` occupa la riga dell’editor, `suggestions` lo spazio accanto alla barra. Con `purpose = Input` il tasto mostra la matita e l’IME propone Fine. Entrambi i modi chiamano `onSearch` alla conferma. Il segnaposto si personalizza con `prompt`. Sopra un fondo carico il campo aperto si vela secondo l’inchiostro del piano (nero al 40% o bianco al 16%), in proporzione all’apertura.

**Il titolo agganciato ha la precedenza sul campo a riposo della barra in alto** (F8.107, M-110 di Pampa Mail, scelta D-91
di Alessio). **Solo con la finestra larga almeno 600 dp** (il tablet, anche nella colonna stretta della lista accanto a
una mail, e il telefono in orizzontale, dove il titolo parte agganciato; scelta di Alessio del 5/12, la soglia che l'engine
usa già per le forme compatte, come il pannello del titolo-selettore che diventa un foglio dal basso): sotto, il telefono in
verticale, il campo resta lungo come prima e il titolo agganciato non gli sta accanto. Si misura la finestra, non la
barra. Con una barra dichiarata che nomina il titolo (`Large` o `Inline`) il campo a riposo in alto prende lo spazio
che il titolo agganciato **intero** lascia (la sua scritta alla scala di testo di adesso, il disco del titolo-selettore e
8 dp per lato), fino a 320 dp come prima. Non si stringe sotto **120 dp** (la lente e «Cerca…»): lì si ferma, e allora è il
titolo a troncarsi, nello spazio fra i controlli e il campo; il campo sempre visibile non sparisce e non diventa la lente.
La misura vale anche col titolo grande in vista, così la riga non cambia mentre si scorre e il titolo grande arriva su un
posto fermo. Aperto il campo prende la riga come prima; la barra non dichiarata (`actions`) e il campo in basso non
cambiano. Sul Tab S9, nella lista di Pampa Mail accanto a una mail aperta, «Posta in arrivo» si legge intero e il campo
passa da 320 a circa 147 dp; sul telefono in verticale resta 320 dp.

**Il campo a riposo prende il posto del titolo fino a 200 dp, col titolo grande in vista** (R38, CV-04 di ClasseViva; la coda R38 la chiamava «CV-02», numero già usato in R36 per le notifiche; scelta
di Alessio, D1 a, resa continua). In un pannello da ~360 dp (la lista accanto a un dettaglio, in una finestra larga) il posto del titolo agganciato, tenuto anche col titolo grande in vista, lasciava un buco
che sembrava un tasto mancante: il campo era fermo al pavimento di 120 dp. La regola è una formula sola, **continua nella riga libera `free`**:

> campo = `max(free − posto del titolo, min(pavimento, free))`, col **pavimento di 120 dp agganciato** (F8.107) e di **200 dp col titolo grande ancora in vista**

Il posto del titolo è la sua scritta intera col suo respiro (come in F8.107). **Sopra i 200 dp D-91 resta com'è** (il campo è quello che il titolo lascia, agganciato o no). Sotto, col titolo grande in vista il campo
prende il posto del titolo fino a 200 dp; quando il titolo si aggancia si accorcia fino a lasciargli il posto, mai sotto 120 dp. Niente soglia sulla larghezza della barra: la misura del campo non salta mai, quindi
neanche quando un segno del sync nasce o se ne va (la riga libera cambia di 58 dp e il campo si accorcia di quanto serve, mai di più, mai al contrario). Il campo non diventa mai la lente (D-82 di Mail). Senza il
segnale del titolo (il visore) il pavimento è sempre 120, come prima. **Il titolo si aggancia a 0,5 e si stacca a 0,4** della corsa del titolo grande (isteresi): col dito fermo a metà il campo non va avanti e indietro.
Misure a 360 dp con un titolo da 100 dp: in cima 200 dp (prima 154), agganciato 154; con un titolo da 180: in cima 200, agganciato 120. Mail sul Tab S9 (~426 dp): in cima 200 dp (prima 147), agganciato 140.
**200 dp è una prima misura, da ritoccare sul Tab S9.** **Cambia a vista:** nelle liste strette e in Mail sul Tab S9 il campo cambia misura una volta, quando il titolo si aggancia (prima era fermo). Prove:
`R38CV04NarrowTitleRoomTest` (la formula, la continuità, il sync, i titoli corto, medio e lungo a 320, 360, 399, 400 e 426 dp, l'isteresi), `R38CV04NarrowPaneSearchTest` (360 e 600 dp in una finestra da 1205 dp)
e `M147BarSwapTest` (il vetro del campo che segue l'aggancio in una barra da 360 dp, senza contenuto staccato).

**La parola nel campo chiuso** (R38, P-56). Un campo di **ricerca** (`FluidSearchPurpose.Search`) chiuso, con una parola dentro, **resta un campo** quando è il motore a farne la lente
(`behavior = Automatic` con più di due comandi accanto): la parola è la ricerca in corso, e nella lente non si vedeva. Se la riga libera non arriva a 120 dp resta la lente, come prima.
`AlwaysVisible` mostrava già la parola; **`CollapseToButton` resta la lente anche con una parola dentro** (è «la ricerca minimizzata, sempre un tasto a riposo», una scelta dell'app;
`FluidToolbarSearchHostTest`): se Mail o Archive la vogliono anche lì, è una condizione sola da cambiare. **Cambia a vista:** una ricerca `Automatic` con una parola dentro non è più la lente, e i
comandi accanto passano in «Altro» se non ci stanno. Prova: `R38P56ClosedFieldWordTest`.

**I preset d'uso** (F6B.6): `FluidSearchSpec.search`, `.message`, `.note`, `.assistant` e `.findInPage` scelgono icona,
segnaposto, tasto a destra, invio che chiude o resta aperto e righe; la tabella è in
[elementi-dinamici.md](elementi-dinamici.md), «Il campo: i preset d'uso». **«Trova nella pagina» non tocca la barra in
alto**: il campo nasce in fondo sopra la tastiera, e i fissati della barra (l'avatar) restano dove sono invece di passare in
«Altro». Il campo con più righe che cresce, il vassoio e il tasto a stati (F6B.7) sono in [barre.md](barre.md), «Il campo che
cresce».

La galleria prova tutte le sedi su una pagina sola: Chrome → «Barra in basso», capitolo «Ricerca» (in basso con gli ambiti, automatica, minimizzata, in alto, in alto fino alla tastiera, il campo di inserimento); il campo fissato `Principal` è nella pagina «Ricerca» di «Barre fra pagine». Il confronto con Apple (Salute, WWDC25 256) è la traccia `tools/glassbench/traces/f4b-5/ricerca-apre`.

Con `FluidSearchPlacement.Principal`, `FluidScreen` ritira la barra andando verso il fondo della lista. Titolo e tasti
si sfocano e svaniscono seguendo il dito. Il campo conserva il fuoco, risale sul suo riempimento piatto e passa al
vetro vicino alla barra di stato. Il rilascio a metà chiude la corsa con una molla e lo scorrimento inverso rivela la barra.
Per le altre posizioni e le opzioni sugli inset, vedi [FluidScreen](schermata.md#fluidscreen).

Nell'host il campo fissato si disegna sopra la striscia che campiona la lista. I comandi già ritirati lasciano la
barra al pop. Nel passaggio tra uno slot `actions` e un gruppo dichiarato, il vetro dello slot sostiene il gruppo
durante l'ingresso delle icone.

Con movimento ridotto il ritiro usa solo l'opacità per titolo e azioni. I cambi della barra dichiarata si incrociano in
dissolvenza nei rispettivi posti di riposo e i bersagli del nuovo stato sono disponibili nella geometria finale.

## Dove si usa

- `FluidScreen(toolbar = { … })`: la barra in alto della schermata.
- `FluidCollapsingTopBar(toolbar = { … })`: la barra di chi ha la sua lista; il titolo segue la piega di `collapse`
  (`Large` e `Inline` lì sono lo stesso), `None` lo toglie.
- `FluidPageChrome(toolbar = { … })` (4.0, F4A.3): la barra di una pagina che non è una `FluidScreen`.
- **Dentro un `FluidPageHost`** (o `FluidNavHost`) la barra la disegna l'host, **una sola, dal modello** (F4A.3): sotto,
  «Fra pagine».

## Fra pagine (F4A.3)

Dentro un host la barra dichiarata non entra ed esce con la sua pagina: l'host disegna **una barra sola dal modello
della cima della pila richiesta**, e quando la cima cambia i tasti **restano al loro posto e si trasformano** in quelli
della pagina d'arrivo. Le regole sono quelle di un cambio di stato nella stessa pagina, perché **è** un cambio di stato
del contenitore:

| fra la pagina di partenza e quella d'arrivo | che cosa si vede |
|---|---|
| lo stesso `id` (l'indietro comune, i tre puntini) | lo stesso vetro, fermo al pixel; l'icona uguale non si tocca |
| lo stesso `id` con un'icona diversa | il vetro non si muove, le icone si incrociano sfocandosi (nessun viaggio del piano); se nello stesso cambio un altro vetro cambia forma, respira con lui (F4A.5b) |
| un `id` nuovo accanto a un vetro | nasce dal fianco del vicino col collo (D3) |
| un `id` nuovo senza vicini | **cresce dal suo centro** (M3, da 0,6 della misura, senza rimbalzo, ~300 ms): vetro, lente e ombra salgono insieme e le icone arrivano sfocate **alla loro misura** quando il vetro è a metà, mai ingrandite |
| indietro o Chiudi che arrivano o se ne vanno **davvero** (nessuno al loro posto) | dal centro e verso il centro sul posto, anche con altri tasti a sinistra; se l'`id` resta, lo stesso vetro fermo (`MaterializeWhenAlone`, R7 21) |
| un vetro che se ne va **da solo** (nessun vicino che lo accolga) | si stringe verso il suo centro fino a 0,7 (l'entrata al contrario, M3c2) e svanisce: vetro, luce e ombra insieme, ~300 ms; la sagoma si stringe **col** vetro, che si spegne dal primo fotogramma ed è quasi spento a ~145 ms (M3c); le icone escono sfocate **insieme al vetro**, via a ~150 ms (M3c2) |
| un vetro che se ne va **dopo essere stato toccato** (l'indietro premuto, un «play») | esce come il «play» di Apple (la lente di R4 B3: il simbolo via, la lente a zero, il contorno che si allarga e resta per ultimo) |
| un tasto che ne prende **lo stesso posto** (l'indietro che diventa «Seleziona tutto», Chiudi al posto dell'indietro) | **lo stesso vetro**, anche con un `id` diverso: cambia misura con la molla e il contenuto si scambia sfocato (F6B.11, «La regola dello stesso posto») |
| un `id` che se ne va | confluisce nel vicino, o se ne va da solo (sopra) |
| icone separate che diventano un gruppo, o il contrario | lo stesso vetro che si fonde o si divide; le icone che restano nitide |
| un `id` nuovo dentro un vetro che c'era e si allarga (un gruppo che guadagna un tasto; due vetri che diventano una capsula di tre) | **nasce dagli altri col vetro** (M5c): parte dalla cucitura fra i suoi vicini com'erano prima (fra due vetri che si fondono, a metà dello spazio fra loro; in fondo a un gruppo che cresce, dal bordo della capsula), si vede dal primo fotogramma, piccolo e sfocato, e scivola al suo posto mentre il vetro si allarga, ritagliato da lui; non entra più per conto suo a 0,36 T al suo posto, quando il vetro era già largo e vuoto («compariva dal niente», Tab S9, R13). Non nella ricerca, nella tastiera, nella barra in basso e col movimento ridotto |
| il titolo in linea | si scambia sfocandosi, con un passo di 8 dp nel verso della navigazione (nessuno fra schede) |
| il titolo grande | è contenuto: viaggia nitido con la sua pagina |

Il **sottotitolo agganciato** dichiarato con `title(…, subtitle = …)` o `subtitle(…)` arriva anche alla barra
dell'host (`FluidPageBarSpec.subtitle`): il titolo sale di 16 dp, il sottotitolo usa gli stessi inset simmetrici,
compare con la piega e segue passo, opacità e sfocatura del titolo fra pagine. `None` e `Principal` li tolgono entrambi.

**Quando.** Al push e al pop col tasto, subito, sul tempo del piano (non sul progresso della pagina). Col **gesto
indietro** solo al rilascio che conferma: durante il trascinamento la barra resta quella della pagina in cima, e
all'annullo non succede niente (D1). Un cambio di scheda è come un cambio di stato, senza verso (D4). Un cambio che
arriva a metà riparte da dove si trova.

**Dove mettere un tasto nuovo**: prima il morph. Accanto a uno che resta, e la barra lo fa nascere da lui
([../regole.md](../regole.md), «Un tasto nasce da quello accanto, mai dal niente»).

**Perché funzioni, gli `id`.** Lo stesso tasto ha lo stesso `id` in tutte le pagine: `FluidToolbarIds.Back` lo dà la
DSL all'indietro di ogni pagina, gli altri li sceglie l'app. Chiudi al posto dell'indietro è già lo stesso vetro per la
regola dello stesso posto (F6B.11): `close(onClick, id = FluidToolbarIds.Back)` non serve più, e resta valido.

**Le pagine con lo slot `actions` di sempre** (M3b): le loro azioni, e l'indietro in un host che non disegna dal modello,
stanno sul piano flottante in una riga sola, con la stessa comparsa e la stessa uscita di questa tabella (dal centro, il
«play» per il tasto toccato); l'identità di un vetro è il suo posto nella riga. Da quando l'host mostra una barra
dichiarata, l'indietro di ogni pagina è del modello (fermo al pixel) e le azioni delle pagine di sempre restano nella loro
riga sul piano. Dettagli, la variante del gesto che segue il dito (solo prove) e le trappole:
[pagine-back-e-barra.md](pagine-back-e-barra.md), «La barra disegnata dal modello». La prova in galleria è «Barre fra
pagine» (`--es gallery.page toolbarpages`, con `pages.auto`, `pages.follow`, `pages.start`).

## La selezione (F6B.1, F6B.2)

Una pagina entra in selezione scrivendo `selection { }` **al posto** della barra di «sfoglia», con un `if`, come ogni
altro cambio di stato:

```kotlin
FluidScreen(title = "Note", toolbar = {
  if (selecting) {
    selection(state, count = state.countIn(total), onSelectAll = { state.selectAll(snapshot = query) },
      onDone = { selecting = false }, placement = FluidSelectionBarPlacement.Top) {
      button("sposta", FluidIcons.DriveFileMove, "Sposta", onClick = sposta, enabled = selectionHasItems)
      button("elimina", FluidIcons.Delete, "Elimina", onClick = elimina, role = FluidButtonRole.Destructive,
        enabled = selectionHasItems)
    }
  } else {
    selectButton(onClick = { selecting = true })
  }
}) { … }
```

Che cosa dichiara, e che cosa si vede:
- **«Seleziona» e «Fine» sono lo stesso tasto**: hanno di serie lo stesso `id` (`FluidSelectionToolbarIds.Toggle`), quindi
  è lo stesso vetro che si stringe e cambia scritta sfocandola.
- **Il conteggio** («3 selezionati», da `FluidSelectionLabels`, con `english()` per l’inglese) sta al centro, senza vetro, al posto del titolo agganciato:
  quando cambia, la scritta si scambia sfocandosi; il titolo agganciato esce sfocato e torna alla fine. Per TalkBack è
  un'area viva della schermata, annunciata una volta per cambio. **Se la frase intera non ci sta** (testo grande,
  telefono stretto) la barra la **accorcia da sé al solo numero** («12») prima di mandarla in «Altro»
  (`FluidSelectionLabels.countShort`, F8.110, M-117 di Pampa Mail): il conteggio esce solo se nemmeno il numero ci sta.
  L'app non deve più dare una forma corta secondo la scala del testo. TalkBack continua a leggere la frase intera.
  *Scelta, e perché.* Le strade erano due: farlo uscire per ultimo (ma davanti a lui escono «Seleziona tutto» e «Fine»,
  cioè le uscite dalla selezione, e il conteggio finito in «Altro» è una voce che non fa niente) oppure accorciarlo.
  Si accorcia: il numero dice ancora quante righe sono scelte, il resto sta nel nome per TalkBack. Con le azioni in
  basso (Mail) la barra in alto ha solo «Seleziona tutto», il conteggio e «Fine»: a 412 dp al 200% la frase di 14
  caratteri non ci sta, il numero sì. **Non verificato su iOS:** nei fermi di `ricerca-f6b.md` Mail e Foto a testo
  grande sono «Non trovato», e non c'è un'altra fonte in questo repo; la mossa è quella che UIKit fa con un titolo
  troppo largo (lo accorcia prima di toglierlo), ma non è una misura.
- **Il titolo grande resta** (F8.73, M-87 di Pampa Mail): il conteggio prende il posto del solo titolo agganciato, come un
  elemento al centro della barra (`principal`, `titleView`) in iOS; il titolo grande sta sotto la barra, scorre con la
  lista e svanisce passando sotto la barra senza trasformarsi in quello agganciato. Fino alla F8.73, sul telefono, il
  titolo grande (che a riposo è la copia della barra trasformata sulla sua ancora) usciva col titolo agganciato e lasciava
  vuota la sua fascia sopra la lista; ora lo disegna la sua copia nella lista dal fotogramma in cui il centro si occupa,
  e al ritorno la copia della barra si rimette nello stesso fotogramma: le due stanno sullo stesso punto, niente si
  muove. Agganciato, il titolo esce e torna sfocandosi come prima. Vale per ogni `Principal`, non solo per la
  selezione. Sul tablet restava già, e con la ricerca nella barra in alto anche sul telefono.
- **«Seleziona tutto»** a sinistra, al posto dell'indietro, se c'è `onSelectAll` (F8.110, M-120 di Pampa Mail): **la
  scritta «Seleziona tutto» quando c'è posto, il tondo quando non ce n'è**. La scritta si prende solo se non costa niente
  (`FluidToolbarItem.richer`): nessun tasto in più in «Altro», nessun conteggio accorciato, la riga che ci stava ci sta
  ancora; su un telefono stretto o col testo grande resta il tondo, perché la barra ha tre gruppi e centra il conteggio
  (R5 B11). Il tondo non è più l'elenco spuntato (nessuno lo riconosceva) ma **il cerchio spuntato delle righe**
  (`FluidIcons.CheckCircle`), lo stesso segno che la riga prende quando è scelta. Con tutto scelto lo stesso tasto si
  accende e dice **«Deseleziona tutto»** (prima, in italiano, «Deseleziona»; l'inglese era già «Deselect all»). Il nome
  per TalkBack e la voce di «Altro» sono le stesse parole in tutte e due le forme.
- **Le azioni** sono la DSL di sempre dentro il blocco, oppure un preset: `FluidSelectionActions.mail(…)`, `.gallery(…)`,
  `.files(…)`, `.deleteOnly(…)`. In basso si dividono ai due estremi, in tre gruppi al più, «Altro» compreso; quando il
  posto non basta escono prima le azioni, poi il conteggio (prima accorciato al numero), «Fine» per ultimo; «Seleziona
  tutto», sul lato corto, esce solo se nemmeno lui ci sta (prima del 22 novembre 2026 usciva prima del conteggio).
- **La scritta sotto l'icona** (F8.110, M-119 di Pampa Mail): le azioni dei preset in una barra in basso hanno **una
  scritta sotto l'icona quando c'è posto** («Letti», «Sposta», «Archivia», «Elimina»…), tutte della stessa larghezza
  come le schede di una tab bar. La capsula si fa alta come la tab bar (62 dp, contro i 48 del tondo): la sua altezza
  la dà `FluidToolbarMetrics.heightDp`, la lista lascia il posto di tutta la capsula (`bottomBarHeight`) e l'avviso
  in basso (F8.106) le sta sopra a 8 dp perché segue i bordi della barra. Le scritte cedono **prima delle icone**:
  con il testo di sistema oltre ~1,5 (una riga di scritta non ci sta più in 20 dp) o se la capsula non le tiene
  senza mandare un tasto in «Altro», restano le sole icone e la capsula torna a 48 dp, col nome per TalkBack (un fumetto
  col nome alla pressione lunga l'engine non ce l'ha, né prima né ora: la pressione lunga di un tasto apre il suo menu). La scritta non si legge una seconda volta (il nome è già sul tasto) e non aggiunge vetri alla capsula
  (stessi nodi e stessi layer nella scena «selezione» del banco). **Costa però una fascia di scorrimento in basso più alta**
  (la capsula è più alta, 62 dp contro 48): nel banco la cattura più grande passa da 800×143 a 800×177 px e i byte del
  vetro al picco da 1,05 a 2,1 MB a densità 1, per i fotogrammi dell'entrata. Con `captions = false` la misura è quella
  di prima. Si spegne con `selection(captions = false)`; un'azione su misura la chiede con
  `button(…, caption = "Sposta")`. Fuori dalla capsula (`Top`) e nelle barre in alto non ci sono scritte.
- **Dove stanno** (`FluidSelectionBarPlacement`, non un enum: si confronta con `==`): `ReplacingTabBar` di serie, cioè
  **al posto della tab bar** (la tab bar della shell trasforma la sua pillola nella capsula delle azioni: vedi
  [barre.md](barre.md), «La tab bar che diventa le azioni»; senza tab bar la disegna la barra in basso della pagina);
  `AboveTabBar`; `Top`, nella barra in alto (i posti sono tre, «Altro» compreso, col conteggio al centro: le azioni stanno nel posto che resta, o in «Altro»;
  «Seleziona tutto» sta al posto dell'indietro, non conta nei tre e resta in barra finché c'è posto, scelta di Alessio del
  22 novembre 2026); `Floating`, una capsula che
  galleggia sul contenuto e a cui la lista non lascia spazio.
- **Il back della selezione**: con una selezione dichiarata il back esce dalla selezione e non dalla pagina, e l'indietro
  della pagina non c'è. Niente cambia finché il gesto indietro non è confermato (D1); un gesto annullato lascia tutto
  com'era. Dentro un host di pagine l'host tiene ferma la sostituzione della tab bar finché il gesto non è confermato.
  **Solo la pagina davanti** (E-106, R36): una `FluidScreen` o una `FluidPageChrome` coperta in `FluidNavHost`, o su una
  scheda non attiva di `FluidTabPages`, tiene la sua selezione ma non il back, che va alla pagina davanti
  (`LocalFluidRouteFront`); tornata davanti, il back esce di nuovo dalla selezione.

Le regole: una selezione sola per barra; nessuna `primary` o `confirm` fra le azioni in basso; un'azione distruttiva in una
selezione in basso passa `placement = FluidToolbarPlacement.BottomBar` (il ruolo da solo la metterebbe in alto); un'azione
su misura si spegne a zero con `enabled = selectionHasItems`. Le righe prendono il segno con `FluidSelectionLeading` nello
spazio `leading`, nella stessa misura: la lista non salta. La famiglia e le scene sono in
[elementi-dinamici.md](elementi-dinamici.md).

**Limiti.** `FluidCollapsingTopBar(toolbar = …)` mostra i tasti di `selection { }` ma non compone il back e non toglie
l'indietro (usa `FluidScreen` o `FluidPageChrome`).

## Il punto unico dei tipi (F6B.3a)

Gli elementi nuovi della barra (il tasto con esito, il contatore di «Trova» della barra sopra la tastiera, e quelli di
F6B.10–11) **non sono ruoli nuovi** del modello: sono un `FluidToolbarButtonEntry` ordinario, con un ruolo che c'è già
(`Action` per un'icona che può stare in un gruppo, `Text` per un elemento col suo vetro), e in più un **tipo**. Così si
aggiunge un elemento senza riscrivere la risoluzione delle larghezze, il trabocco o la differenza fra due stati.
Tutto è interno all'engine: è la regola per chi scrive l'engine, non un'API delle app.

- **Il lato puro**, `FluidToolbarKind` in `FluidToolbarModel.kt`, salvato in `FluidToolbarItem.kind`: `type` (il nome,
  una costante in `FluidToolbarKinds`, una riga per tipo), `identity` (che cosa è fra due stati: per il tasto con esito il
  preset), `state` (che cosa mostra adesso, senza valori continui: la faccia) e `widthDp` (la larghezza fissa, la più
  larga fra gli stati). Il modello ne ricava due chiavi: `FluidToolbarItem.content` **comprende lo stato** (un cambio è
  uno scambio sfocato nel posto, mai un viaggio con due facce), `FluidToolbarItem.glassContent` **no** (il vetro non
  respira quando cambia solo lo stato). Per un tasto senza tipo le due chiavi coincidono con quella di prima.
- **Il lato della resa**, `FluidToolbarElementType` in `FluidToolbar.kt`: `kind`, `acceptsTap` (se il posto risponde
  adesso) e `rememberSlot(live)`, che dà la faccia da disegnare dentro lo scambio sfocato del posto e la descrizione per
  TalkBack. La barra lo chiama in un punto solo per cosa: il posto, il bersaglio (che prende il tocco solo se
  `acceptsTap`), il glifo che viaggia fra due vetri (`live = false`: disegna, ma non suona e non trema) e il menu «Altro»
  (che spegne la voce che non risponde).
- **La DSL**: una funzione dello scope che aggiunge la voce col suo tipo.

Il primo tipo è il tasto con esito (`FluidToolbarActionType`, in `action/FluidActionButton.kt`). La prova che un tipo
inventato entra senza riscrivere niente è `FluidActionToolbarTest`.

## `action` e `state`: il tasto con esito nella barra (F6B.3a)

`button`, `primary` e `confirm` hanno in coda `action: FluidActionPreset? = null` e `state: FluidActionState = Idle`.
Con `action` il posto disegna le facce del preset (l'anello del lavoro, la spunta, la X, la percentuale) al posto
dell'icona; `icon` resta l'identità del tasto e la sua icona nel menu «Altro».

```kotlin
val send = rememberFluidActionRunner(FluidActionPreset.Send)
FluidScreen(title = "Nuova mail", toolbar = {
  primary("invia", FluidIcons.Send, "Invia", onClick = { send.run { api.invia(bozza) } },
    action = FluidActionPreset.Send, state = send.state)
}) { … }
```

Che cosa fa la barra: **un cambio di stato è uno scambio sfocato nello stesso vetro**, senza viaggi né fantasmi; il vetro
non respira (scelta di Alessio: il vetro resta fermo e i vicini non saltano) e la larghezza è fissa; sotto la soglia dei
300 ms la barra non cambia affatto; mentre lavora il tasto non risponde e TalkBack lo dice spento; la voce in «Altro» è
spenta finché lavora. Sul vetro tinto della principale e della conferma l'esito negativo usa l'inchiostro della tinta (il
rosso sull'accento non si legge): lo dicono il glifo e la scossa. Lo stesso tasto da solo è `FluidActionButton`, nella
capsula `FluidCapsuleAction(…, action, state)`: vedi [elementi-dinamici.md](elementi-dinamici.md), «I tasti con esito».

## Il contatore «Annulla»: `undo` (F6B.4)

`button`, `primary`, `FluidCapsuleAction` e `FluidActionButton` hanno in coda `undo: FluidUndoCountdown? = null`. Finché
la finestra è aperta il tasto **diventa «Annulla»** nello stesso vetro e con lo stesso `id`, e una tinta lo riempie da un
capo all'altro col tempo che passa; a tempo scaduto torna la faccia di riposo. È la scelta di Alessio per «Annulla invio»
al posto dell'avviso: la pagina del compositore si chiude, e un tasto della pagina sotto («Nuova mail») fa da contatore.

```kotlin
val timing = remember(startedAt) { if (startedAt < 0) null else FluidNotificationCountdown(8_000, startedAt) }
val countdown = timing?.let { rememberFluidUndoCountdownState(it) }
primary("nuova", FluidIcons.Add, "Nuova mail", onClick = scrivi,
  undo = countdown?.let { FluidUndoCountdown(it, onUndo = riapriBozza, accessibilityLabel = "Annulla invio") })
```

- La finestra (`FluidNotificationCountdown`: durata e istante di partenza sull'orologio monotono) e l'operazione sono
  **dell'app**; `FluidUndoCountdownState` accetta un solo tocco entro la finestra, anche dopo una ricreazione
  (`rememberFluidUndoCountdownState` salva il consumo).
- Il piano riceve una larghezza misurata per faccia; il riempimento si legge nel disegno (a secondi interi col movimento
  ridotto); TalkBack sente «Annulla invio, 6 secondi» da un'area viva gentile, a passi via via più fitti.
- `rememberFluidToolbarTransitionSource(id)` risolve il posto anche mentre dice «Annulla»: l'app può farne la sorgente di
  una pagina che si riapre con lo zoom.
- `undoCountdown(id, countdown)` è la variante **temporanea**: un tasto col suo vetro che non c'era, nasce per lente e alla
  fine esce con la lente del piano (un «Annulla» per un'archiviazione in blocco).

La galleria: «Elementi dinamici», scena `invia` e scena `selezione-posta`; e la voce «Avvisi con azione».

## La regola dello stesso posto (F6B.11)

> **Provvisoria**: F6B.11 è integrata in modo provvisorio, Alessio la deve ancora confermare.

**Un tasto che cambia nello stesso posto resta un vetro solo.** Parole di Alessio (22 novembre), sulle riprese della
selezione: «i tasti della barra quando cambiano non cambiano solo icona, ma è come se ci fossero due tasti durante lo
scambio». Come in iOS, quando nello stesso posto un tasto ne diventa un altro il vetro resta uno: cambia misura con la
molla, se serve (respira appena, come il tondo di Apple che cambia simbolo), e il contenuto si scambia sfocato (R7). La lente
resta per un tasto che nasce o se ne va **davvero**.

- **Che cos'è «lo stesso posto»**: due vetri senza un tasto in comune, uno che se ne va e uno che arriva, sullo stesso lato
  della barra e sovrapposti per almeno metà del più stretto (`FluidToolbarInPlaceOverlap`, 0,5, a occhio). L'indietro e
  «Seleziona tutto» si coprono per intero; due tasti vicini (12 dp fra loro) per niente.
- **Quando scatta**: quando uno dei due è un vetro che compare per lente (l'indietro, Chiudi, la pillola di attività). Fra
  due vetri ordinari il piano faceva già un vetro solo (la staffetta di F3.11).
- **Chi tiene la lente**: un tasto che c'è nei due stati, il contatore temporaneo `undoCountdown` (scelta di F6B.4) e un
  tasto senza vetro.
- **Fra le pagine dell'host** vale lo stesso (la barra dell'host usa la stessa differenza): una figlia con l'indietro al posto
  di «Modifica» della radice è lo stesso vetro.

Il modello lega i due gruppi orfani con un arco «sul posto» (`FluidToolbarGroupDiff.inPlace`); il gruppo d'arrivo eredita
l'identità del vetro (`fluidToolbarGlassIds`), quindi il piano fa un viaggio `Matched`. Tutto interno: per l'app non cambia
niente. La traccia del banco è `tasto-cambia-un-vetro`.

## Il tasto diviso e `action(…, onClick)` (F6B.11)

> **Provvisorio**, come il resto di F6B.11.

`split(id, text, onClick, menuLabel = …, menu = { … })` (o con un'icona) è un elemento **a sé**: un vetro solo con
l'azione e la freccia, divise da un filo sottile (`FluidSplitButtonDefaults`: il filo alto 20 dp all'inchiostro del tasto al
28%, la freccia da 20 dp in una zona di 38). La regola «simboli e testo mai nello stesso gruppo» non si applica: è un comando
solo. Due bersagli **disgiunti**, ognuno di almeno 48 × 48 dp: dove la zona disegnata è più stretta, il bersaglio esce dal
vetro verso il bordo che non tocca l'altro. Toccare la freccia apre il menu **dallo stesso vetro** (il viaggio del tasto
singolo di F5A.2: il vetro intero diventa il menu e ci rientra); la pressione lunga sull'azione fa lo stesso. TalkBack legge
due pulsanti, l'azione e il suo «Altro» (`menuLabel`).

`action(id, icon, label, onClick, menu = { … })` è il comando di R1 N5 senza freccia visibile: il tocco fa l'azione, la
pressione lunga apre il menu dallo stesso vetro. È un sovraccarico: la forma col solo menu resta quella di sempre.

Da solo: `FluidSplitButton(label, onClick, menu, icon?, menuLabel?, enabled, style)`. Quando il menu rientra, la faccia del
tasto torna e resta (F6B.11b: la barra tiene il vetro del tasto sul piano mentre il menu ce l'ha in prestito).

## L'elemento libero: il menu, i controlli suoi, la sincronizzazione (F8.67)

Le richieste M-71, M-72 e M-76 di Pampa Mail, per la barra della sua Posta: il ☰ a sinistra, l'indicatore della
sincronizzazione e l'avatar fissato a destra che apre gli account.

```kotlin
toolbar = {
  button("cartelle", Icons.Rounded.Menu, "Cartelle", onClick = apriCartelle, placement = FluidToolbarPlacement.Navigation)
  if (mostraSync) sync(stato, onRetry = aggiorna)
  item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, menu = { vociAccount() }) {
    Avatar()
  }
}
```

- **`item(…, menu, opensOn)`**: il menu si apre **dal vetro dell'elemento**, come quello di `action` (il vetro diventa il
  pannello e il pannello torna vetro; la pressione lunga lo apre col dito che sceglie una voce senza staccarsi). Senza
  `onClick` anche il tocco apre il menu. Con `onClick` il tocco fa l'azione e la pressione lunga apre il menu, che TalkBack
  trova fra le azioni del tasto («Altro (Account)»); con `opensOn = FluidMenuOpensOn.Tap` il tocco apre il menu e
  `onClick` non viene chiamato, come in `FluidBarAction`. La faccia del menu in viaggio è il contenuto dell'elemento. Nel
  menu «Altro» l'azione viene prima, poi le voci. Non serve più il menu contestuale con l'avatar come anteprima.
- **Il disco del sync sta nel vetro dell'elemento** (M-147, R37). Il disco tinto di `FluidSyncIndicator` dentro `sync(…)`
  è **annidato** nel vetro dell'elemento (`FluidGlassNested`): si disegna e viaggia col contenuto. Fino alla R37 era un
  pezzo del piano accanto a quello dell'elemento, con un viaggio suo: chiudendo una mail il disco usciva per conto suo e
  restava vuoto fra il campo e l'avatar. Un vetro che l'app mette nel contenuto di un `item` resta invece un pezzo del
  piano accanto all'elemento, come prima: se deve stare dentro il vetro dell'elemento, va in `FluidGlassNested`.
- **Chi parla e chi si tocca.** Con `label`, `onClick` o `menu` il bersaglio è della barra (48 dp, il nome, il tocco) e il
  contenuto è un disegno muto. **Senza nessuno dei tre** il contenuto è un controllo suo: tiene la sua semantica e il suo
  tocco (prima la barra lo zittiva, e un `FluidSyncAction` dentro un `item` non c'era per TalkBack). Nel menu «Altro» un
  elemento così non ha un'azione: se può finirci, gli si danno `label` e `onClick`.
- **`sync(status, onRetry)`**: l'indicatore della sincronizzazione come elemento della barra. Il bersaglio è della barra,
  di 48 dp, «pulsante», col nome dello stato dalle parole di `LocalFluidLabels.sync` («Aggiornamento in corso»,
  «Offline · 3 modifiche in attesa»: lo stesso di `FluidSyncIndicator`); il tocco apre il dettaglio di `FluidSyncAction`
  (stesse parole, stessi toni, «Riprova adesso» con `onRetry`). Il dettaglio sta nella memoria della barra, non nel posto
  del tasto: lo apre anche la voce del menu «Altro», con lo stesso nome, e se la pagina toglie l'indicatore mentre il
  dettaglio è aperto il dettaglio si chiude scorrendo via. Di serie `priority = High` e `id = FluidToolbarIds.Sync`.
  Perché un elemento della DSL invece di rendere pubblico solo il dettaglio: così l'app non scrive niente (né il nome
  per TalkBack, né lo stato del foglio, né il foglio), e parole e toni restano in un posto solo. Per chi disegna
  l'indicatore da sé c'è anche il foglio intero, `FluidSyncDetailsSheet(status, onDismiss, onRetry)` (vedi
  [tema.md](tema.md)).
- **L'anteprima del menu contestuale dentro la barra** (M-76): un'ancora `fluidContextMenuAnchor` dentro un elemento della
  barra, col menu aperto dal tocco sul bersaglio della barra, registrava solo sotto il dito sull'ancora; il bersaglio sta
  sopra, e la card sollevata era vuota (un cerchio bianco). Ora un menu aperto senza un dito sull'ancora (un altro
  bersaglio, TalkBack) registra la faccia una volta al sollevamento (vedi [menu-liquidi.md](menu-liquidi.md)).

## Il titolo che diventa selettore (F6B.11)

> **Provvisorio**, come il resto di F6B.11.

`title(mode, subtitle?, menu = { … })` o `title(mode, subtitle?, panel = { … })` fanno del titolo la **sorgente** di un menu
o di un pannello; `selectorHint` è l'azione detta da TalkBack («Cambia casella»), e il nome del tasto finché il titolo è vuoto (senza, «Mostra opzioni»). Il titolo, in linea e grande, porta accanto
un piccolo disco con la freccia (misure in frazioni del carattere: il disco del titolo grande è grande, e si trasforma con
lui quando si aggancia). Si tocca il titolo grande quando si vede, quello agganciato quando è agganciato; il bersaglio
comprende il disco. Per TalkBack è un «elenco a discesa» (`Role.DropdownList`). Il titolo grande è alto quanto la sua riga
(≈41 dp), quello agganciato ha un bersaglio di almeno 48 dp.

- **Il menu** nasce dal disco (un quadrato di almeno 44 dp attorno a lui, `fluidTitleSelectorAnchor`) e ci rientra; il disco
  non si disegna finché è il menu.
- **Il titolo e il disco vanno insieme** (F8.103, M-105 di Pampa Mail): quello agganciato, quando il suo posto si stringe,
  finisce coi puntini («Po…⌄», «P…⌄»); quando non mostra più nemmeno una lettera (dei puntini resta solo «…», o niente)
  non si vedono né la scritta né il disco, e il tocco non apre. Fino alla F8.103 il disco restava, da solo, dopo la fine
  di una riga vuota: con la lista scorsa, aprendo una mail accanto (la colonna che si stringe) o chiudendola, il «⌄»
  girava per qualche fotogramma nella barra, anche sopra l'avatar. Un titolo senza selettore non cambia.
- **Il pannello** (`FluidTitlePanelScope`: una colonna, con `dismiss()`) è un popover dal titolo; **sotto i 600 dp** lo
  decide l'app con `panelCompactAdaptation` (M1, scelta di Alessio del 28/11: «dipenderà dall'app, un foglio dal basso di
  default»): di serie (`FluidCompactAdaptation.Sheet`) un foglio che **sale dal basso**, a mezza altezza e a tutta
  altezza, come ogni foglio; con `FluidCompactAdaptation.Popover` il popover dal titolo anche sul telefono. Prima il
  foglio nasceva dal titolo (lo zoom dei fogli di F5B.3, tolto).
- **Con la pillola di attività**: un titolo che è un selettore è un comando, e la pillola non gli prende il posto: sta
  minima accanto, fra i tasti. Se la pagina dichiara `activity(placement = Title)` vince la pagina.

## La barra sopra la tastiera: `keyboard { }` (F6B.9)

`keyboard(context, alwaysVisible = false, fieldFocused = null) { … }` dichiara, dentro la barra della pagina, i comandi
**sopra la tastiera**. È una sede interna del modello (nessun valore nuovo in `FluidToolbarPlacement`, 3.11): ha i suoi
gruppi, priorità e trabocco, e la stessa differenza fra due stati. `context` è la **chiave di contesto**: quando cambia (un
altro campo prende il fuoco) la barra si trasforma come una barra in alto che cambia stato, e i vetri dei gruppi
corrispondenti restano gli stessi. Si vede quando l'IME è su e un campo della pagina ha il fuoco (`fieldFocused` lo dice
l'app, se vuole), o sempre con `alwaysVisible`; con la tastiera fisica resta in fondo alla finestra.

```kotlin
FluidScreen(title = "Nuova mail", toolbar = {
  split("invia", "Invia", onClick = invia, menu = { opzioni })
  keyboard(context = campo, fieldFocused = campo != null) {
    if (campo == Destinatari) suggestions(proposte) { aggiungi(it) } else quickActions(onAttach = allega)
    fieldNavigation(focusManager, keyboardController, hasPrevious = campo != Destinatari, hasNext = campo != Testo)
  }
}) { … }
```

I preset: `fieldNavigation`, `quickActions`, `suggestions`, `history`, `findInText` (in `FluidKeyboardBar.kt`). La sede segue
la quota dell'IME in misura, fotogramma per fotogramma, e la insegue con la molla di F4B.2 quando Android dà solo l'altezza
finale. Con «trova» aperto (`AboveKeyboard`) il campo sta sopra la barra. La lista della pagina lascia in fondo il posto alla
barra. Fuori da `FluidScreen`: `FluidKeyboardBar(toolbar = { … })` in un `Box` che riempie la finestra. La famiglia e le
scene: [elementi-dinamici.md](elementi-dinamici.md), «La barra sopra la tastiera».

## La pillola di attività: `activity` (F6B.10)

> **Provvisoria**: F6B.10 è integrata in modo provvisorio. Le due domande aperte (i tempi della card, il posto dell'anellino
> sul tablet) sono in [elementi-dinamici.md](elementi-dinamici.md), «La pillola di attività».

Con un `FluidActivityHost` alla radice e un'attività pubblicata, **ogni barra dichiarata** (`FluidScreen(toolbar = …)`,
`FluidPageChrome`, `FluidCollapsingTopBar` e la barra dell'host delle pagine) mostra la pillola **al posto del titolo**: è un
elemento `Principal` del modello, che entra nella risoluzione delle larghezze e non conta nel tetto dei tre gruppi. Al centro
se ci sta, altrimenti nello spazio libero fra i due lati, come il titolo di UIKit. Quando la barra è piena (o il centro è
occupato, o la pagina usa lo slot `actions`) diventa **minima**, il solo anello, prima di far uscire un tasto. A barra
ritirata ne resta l'anellino, fuori dal livello che ritira la barra. Fra due pagine dell'host la pillola è lo stesso vetro,
fermo.

Nello scope: `activity(hidden = true)` la toglie dalla pagina; `activity(placement = FluidActivityPlacement.Trailing)` la
tiene fra i tasti e lascia il titolo. La coda, i preset e le forme: [elementi-dinamici.md](elementi-dinamici.md).

## Limiti noti

- **Una pagina con la ricerca nella barra in alto non si trasforma** (da correggere nella R40). Quando la pagina dichiara
  una ricerca in alto (`TopBar`, o `Automatic` da 600 dp in su), la riga intera, cioè il campo e i tasti vicini, non la
  disegna la barra dell'host: sta in un contenitore del vetro suo, **uno per pagina** (`FluidToolbarSearchOverlay`, sotto
  `key(overlay.page)` in `FluidPageAnchoredBar.kt`). Passando da una pagina senza ricerca a una con la ricerca, o fra due
  che ce l'hanno, una riga compare al posto dell'altra: i tasti non scivolano, non nascono dal vicino e non si sfocano
  muovendosi, anche con lo stesso `id`. Con la ricerca in basso il limite non c'è: la barra in alto è quella di sempre.
  Dentro la stessa pagina, aprire e chiudere il campo si trasforma come descritto in «La ricerca».
- **Il menu «Altro»** è il menu contestuale dell'engine (senza un host dei modali non si apre: le azioni restano
  raggiungibili da TalkBack); il menu che nasce dal gruppo è di F5A.
- **I confronti sul PC** (`tools/glassbench/traces/f4a/`, F4A.5) eseguono risolutore, memoria e conducente Kotlin,
  ricetta e viaggi del contenuto; non eseguono il disegno Compose né la GPU. Tempi e sagome contro Apple non sono
  una qualifica sul dispositivo. Le tavole del ritiro F4A.4 illustrano la geometria costruita nell'esportatore. I limiti misurati e le tavole a tempo vero sono nel rapporto F4A.5.
- **Taratura del contesto** (F4A.5, poi F4A.5b): i tempi dei gruppi che cambiano larghezza sono quelli di Apple a
  tempo vero (sopra). Restano diversi: il riferimento ingrandito di 16:02 è ~1,35 volte più lento (non è a tempo vero)
  e lì la larghezza del gruppo che si allarga cresce più piano del suo bordo; da noi il bordo che si allarga supera il
  suo posto di qualche punto in più. La nascita fra pagine (F3.12) ha il collo e la rottura nell'ordine giusto, ma il
  gruppo nuovo cresce più grosso e prima del riferimento 256. Dettagli e tavole nel rapporto F4A.5b.

## Cosa è verificato dai test

- `FluidToolbarDslTest` (engine): la DSL nel modello di F4A.1 (chiavi pure, larghezze misurate, l'indietro aggiunto da
  `onBack`, principale e conferma tinte e sole), il trabocco per priorità, l'identità dei vetri fra due stati (il gruppo
  che cresce, la divisione, «sfoglia ↔ seleziona» con l'indietro fermo), gli inset del titolo d'arrivo, la ricerca.
- `FluidGlassTintSplitTest` (engine): la corrispondenza fra lastra e pellicola nel grappolo.
- `GlassPlaneLensIdentityTest`, `FluidToolbarExitTransitionTest` e `FluidToolbarAnchorsTest` (F4A.5): lente con un
  vicino, identità conservata fra figlie, ripartenza durante la lente, sottotitolo nell'host e modi `None`/`Principal`.
- `F4aToolbarExportTest`: otto tracce a 120 Hz (tre stati nei due temi e nella variante «morbida», contesto, push/pop,
  cambio interrotto, principale tinta che nasce e confluisce nei due temi), dai componenti puri della barra;
  esportazione solo con `GLASS_F4A5_DIR`. Lo smoothing è quello della forma sul dispositivo.
- `FluidGlassTintJourneyTest`: tinta nella sfocatura del singolo contenuto, lastre coincidenti senza strisce, staffetta
  con un colore solo e interruzione dal colore corrente.
- `FluidToolbarKeptContentTest` (F4A.5b): la manopola `barkeep`, la forma che i posti ricevono (cambia solo se il gruppo
  cambia tasti, solo con la variante «morbida») e ciò che ogni vetro dichiara di portare.
- `FluidToolbarContentAnchorTest` (engine, F4A.2b): gruppo 1→3→1 guidato dal conducente reale a 120 Hz, bordi iniziale
  e finale, LTR/RTL, densità 1/1,5/2/3/3,5; icona che resta col bordo del suo vetro (non scivola; da F4A.5b la sposta
  solo il trascinamento, entro 0,155 H, ed è al suo posto alla fine), nitida, senza cambiare il ritaglio;
  centro di serie identico a F3.12a, ordine degli attributi, lente, parole italiane/inglesi e tracce del banco.
- `FluidToolbarBarTest` (galleria, Robolectric): la barra vera da «sfoglia» a «seleziona» e ritorno (vetri, `id` nel
  registro del piano, semantica e bersagli da 48 dp, un viaggio senza animazioni della pagina), il tasto che diventa
  principale, il trabocco, la selezione per tasto, la tinta per pezzo in un blocco unito, e una pagina con `actions`
  che non crea contenitori e ha i tasti dove li aveva (il suo indietro dove sta quello della barra dichiarata).
  Da F4A.2b il trabocco prova indietro più tre vetri, e le parole della barra seguono `more` e `confirm` personalizzati.
- `FluidPageBarModelTest` (engine, F4A.3) e `FluidToolbarPagesTest` (galleria, Robolectric, F4A.3): la barra dell'host fra
  pagine (chi dà i tasti in ogni fotogramma di push, pop, gesto tenuto/annullato/confermato, cambio di scheda; gli stessi
  pezzi del piano fra due pagine; il viaggio che parte al push; il titolo che si scambia sul tempo suo). Elenco in
  [pagine-back-e-barra.md](pagine-back-e-barra.md).
- `F7p36ToolbarDragTest` (galleria, Robolectric, M2): il foglio del visore che non scende col dito partito da
  «Condividi», il click dopo un trascinamento entro 16 dp e non oltre, il click lungo solo dentro lo slop, la capsula del
  gruppo che segue il dito col suo elastico e l'indietro come l'engine 3, il gruppo della scena «Zoom» che risponde anche
  subito dopo il ritorno da una card. `F7p36DragFramesTest` salva le tavole fotogramma per fotogramma (`build/reports/m2/`, solo con `GLASS_M2_FRAMES`).
- `FluidToolbarModelTest` (engine-ui, M-147): il fissato in fondo di una barra che si stringe o si allarga di colpo resta
  lo stesso elemento (nessuna uscita e rinascita), e un salto lungo nella stessa barra resta una rinascita per lente.
  `M147BarSwapTest` (sample): le due barre del passaggio lista ↔ mail di Pampa Mail fotogramma per fotogramma (vedi
  [barre.md](barre.md)).
- `F8p67ToolbarMenuSyncTest` (galleria, Robolectric, F8.67): l'avatar fissato con `menu` apre il menu della barra
  (presentazione `Expand`, con l'ancora del tasto e l'origine nel posto dell'elemento) e la voce arriva all'app; con
  `onClick` il tocco fa l'azione e la pressione lunga il menu («Altro (Account)» per TalkBack); con `opensOn = Tap` il
  tocco apre il menu. `sync` è un pulsante di 48 dp col nome dello stato, che segue lo stato; il doppio tocco apre il
  dettaglio e «Riprova adesso» chiama `onRetry`, anche dal menu «Altro»; tolto a dettaglio aperto, il dettaglio si
  chiude. `F8p67ItemControlsTest`: un controllo e `FluidSyncAction` dentro un `item` senza nome si leggono e si toccano
  (TalkBack e dito), un `item` col nome resta un bersaglio solo con la faccia muta, e il menu contestuale aperto dal
  bersaglio della barra mostra l'elemento nella card (i pixel).
- **Non verificato dai test**: come si vede. I viaggi si guardano sul tablet (`--es gallery.page toolbar --es
  toolbar.scene sfoglia-seleziona --es toolbar.auto true`, `adb logcat -s FluidBarre`).

## Dove guardare

- `engine-ui/…/ui/fluid/toolbar/FluidToolbar.kt`: la DSL, la traduzione nel modello, l'identità dei vetri, la resa.
- `…/ui/fluid/toolbar/FluidToolbarModel.kt`: il modello puro di F4A.1 (gruppi, priorità, trabocco, differenze).
- `…/ui/fluid/toolbar/FluidToolbarSearch.kt`: il punto unico della ricerca.
- `…/ui/fluid/FluidScreen.kt`: `toolbar`, `search`, il modo del titolo, il sottotitolo agganciato.
- La galleria: `sample/…/toolbar/` («Barre (prova)», anche `toolbar.scene ritiro` e `telefono-apple` per il riferimento f8551; «Barre fra pagine», F4A.3).
- `…/ui/fluid/toolbar/FluidSelectionToolbar.kt`: la selezione (F6B.1); `…/ui/fluid/action/`: il tasto con esito e il suo tipo
  (F6B.3a); `…/ui/fluid/FluidUndoCountdown.kt`: il contatore (F6B.4). Le scene: `sample/…/dynamic/` («Elementi dinamici»).
- `…/ui/page/FluidPageAnchoredBar.kt` e `FluidPageBar.kt`: la barra dell'host disegnata dal modello (F4A.3).
- `…/ui/fluid/toolbar/FluidKeyboardBar.kt`: la barra sopra la tastiera e i suoi preset (F6B.9);
  `…/ui/fluid/activity/FluidActivity.kt`: la pillola di attività (F6B.10); `…/ui/fluid/FluidSplitButton.kt` e
  `…/ui/fluid/toolbar/FluidToolbarTitleSelector.kt`: il tasto diviso e il titolo selettore (F6B.11). La regola dello stesso
  posto sta in `FluidToolbarModel.kt` (`fluidToolbarInPlace`) e in `FluidToolbar.kt` (`fluidToolbarGlassIds`).
