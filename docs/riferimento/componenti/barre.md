<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/barre.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Barre di navigazione e di azione

Questa famiglia è tutto ciò che galleggia di vetro in fondo allo schermo, o al fianco di una pagina larga, e porta
altrove o fa qualcosa:

- la **barra in basso dichiarata**: i comandi della pagina con `FluidToolbarPlacement.BottomBar`, sul piano flottante;
- la **capsula di azioni** (`FluidFloatingCapsule`), che la pagina posa da sé;
- la **ricerca**: dichiarata (`FluidSearchSpec`, che va dal tasto al campo) o come componente (`FluidSearchField`);
- la **tab bar** (`FluidFloatingTabBar`), con la piega, la bolla di selezione, il lettore, il tondo della ricerca e la
  scheda prominente;
- la **navigazione adattiva** (`FluidAdaptiveNavigation`): la stessa lista di schede che diventa tab bar, rail
  (`FluidTabRail`) o tab bar in alto che si apre in barra laterale; `fluidBackgroundExtension` continua la pagina sotto
  la colonna; dalla F8.81 anche **la barra laterale che unisce zone e sezioni dell'app** (`FluidNavigationSidebar`, come
  Gmail sul tablet), aperta o ripiegata in icone;
- due barre storiche deprecate, oggi involucri della tab bar (`FluidTabBar`, `FluidFoldingTabBar`).

La barra *superiore* (titolo, indietro, azioni) è di `FluidScreen`, in [schermata.md](schermata.md); i suoi tasti, e quelli
in basso, si **dichiarano** con `toolbar { … }`, in [toolbar.md](toolbar.md); la barra di un host di pagine è in
[pagine.md](pagine.md). Catalogo delle firme: [../api/barre.md](../api/barre.md).

**Il modello.** Chi usa una barra decide dove sta e quanto spazio le lascia la pagina; la barra decide come si muove.
Ogni barra è vetro del ruolo `Floating` con la pellicola `GlassDefaults.floatingTint()`: due capsule nella stessa fila
non sono due grigi. Col materiale Liquid ogni pezzo è un vetro **del piano flottante** (`FluidGlassContainer`, F3): quando
una barra cambia forma il piano interpola la sagoma, tiene la cattura del fondale per tutto il viaggio e non ricattura a
ogni fotogramma. Il contenuto che cambia identità (un glifo che diventa un altro, il segnaposto che entra) passa con la
sfocatura uniforme del piano, la stessa regola dello scambio di icone in alto. La barra non porta mai dentro di sé il
proprio margine.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| i comandi della pagina in basso, che cambiano con la pagina | `toolbar { group("…", placement = FluidToolbarPlacement.BottomBar) { … } }` |
| una capsula di azioni posata a mano (selezione multipla, comandi di una foto) | `FluidFloatingCapsule` con `FluidCapsuleAction` |
| la ricerca della pagina, in basso o in alto, che si apre dal tasto | `toolbar { search(FluidSearchSpec(…)) }` o `FluidScreen(search = …)` |
| un campo di ricerca nella pagina, anche con «3/12» | `FluidSearchField` |
| la navigazione principale a 3–5 destinazioni | `FluidFloatingTabBar(items, selectedRoute, onSelect, scrollConnection, backdrop)` |
| schede composable, un lettore sopra la fila, il tondo della ricerca, una prominente | `FluidFloatingTabBar(selectedTabKey, scrollConnection, …) { tab(…); standaloneTab(…) }` |
| che la tab bar si ripieghi mentre la pagina scorre | `rememberFluidFloatingTabBarScrollConnection()` + `Modifier.nestedScroll(…)` su un antenato delle pagine |
| che non si ripieghi mai | `inlineBehavior = FluidFloatingTabBarInlineBehavior.Never` |
| tenerla ferma (ricerca in corso, una finestra che nasce dalla banda) | `scrollConnection.locked = true` |
| un pallino o un numero su una zona | `FluidTabItem(badge = FluidTabBadge(count))` o `tab(…, badge = …)` |
| un'azione primaria («Scrivi») sempre visibile, o in testa al rail | `standaloneTab(…)` senza ruolo; sul rail `FluidTabRail(header = { … })` |
| che quell'azione resti **ferma** al bordo, stessa taglia a barra aperta e ripiegata (Mail di iOS 26) | `standaloneTab(key, icon, anchor = FluidStandaloneAnchor.PinnedEnd, onClick)` (F8.39) |
| la stessa navigazione su telefono e tablet | `FluidAdaptiveNavigation(items, route, onSelect) { insets -> … }` |
| che lì la pillola **non** si rimpicciolisca scorrendo (di serie sì, F8.45) | `FluidAdaptiveNavigation(…, tabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.Never)` |
| la stessa, col tondo della ricerca sul telefono e il campo in cima alla pagina sul tablet | `FluidTabItem(…, role = FluidTabRole.Search)` e `FluidAdaptiveNavigation(…, searchActivation = FluidTabSearchActivation.SearchTabSelection, searchBarContent = { field -> … }) { insets -> … }` (sezione «La ricerca nella navigazione adattiva») |
| che in selezione la tab bar **diventi** le azioni e poi torni com'era | niente sulla tab bar: la pagina dichiara `selection(…)` nella sua barra; la tab bar sta dentro `ProvideFluidChrome` o è quella di `FluidAdaptiveNavigation` (sezione «La tab bar che diventa le azioni») |
| sul tablet **una barra sola** con le zone e le sezioni dell'app (le cartelle di Mail), aperta accanto alla lista larga e ripiegata in icone con un messaggio aperto | `FluidAdaptiveNavigationOptions(sidebar = FluidNavigationSidebar(groups, selectedKey, onSelect, collapsed = aperto))` + `FluidListDetailScaffold(ambient, showDetail = aperto, …)` (sezione «La barra laterale con le sezioni», F8.81) |
| una barra laterale chiamata a mano (anche su telefono) | `FluidSidebar` |
| «Non così»: la barra dentro `Scaffold(bottomBar = …)` | lo `Scaffold` toglie spazio alla pagina; la barra deve galleggiare **sopra**, perché il contenuto le scorra sotto sfocato |
| «Non così»: `FluidTabBar`, `FluidFoldingTabBar` + `FluidBarFold` | deprecate: sono `FluidFloatingTabBar` sotto un altro nome |
| svuotare la query solo col tocco sulla ✕ del campo di ricerca | `FluidSearchSpec(…, onCloseClick = { … })` (M-144, R36): la tastiera che scende, Indietro e l'invio chiudono col solo `onActiveChange` |
| sapere **perché** la ricerca si è chiusa (la ✕, l'invio, la tastiera che scende, Indietro) | `FluidSearchSpec(…, onClose = { reason -> … })` (P-56, R38): `FluidSearchCloseReason.Cancel`, `.Submit`, `.KeyboardDismissed`, `.Back`, chiamato prima di `onActiveChange(false)` e una volta sola; scrivi un `else`, i motivi non sono un enum (e sono `Serializable`, tornano lo stesso valore). **Non arriva** se è l'app a chiudere il campo (`active = false`), e nella ricerca principale (`FluidSearchPlacement.Principal`) non c'è mai `KeyboardDismissed` |

**R36 · Le scritte di `FluidTabRail` (PN-02c).** Una scritta di una parola che non sta nella sua larghezza nemmeno al pavimento del 100% di `FluidWordFit` («Registrazioni» al 200% in 76 dp) sta su una riga e finisce coi puntini invece di spezzarsi a metà; quelle di più parole vanno a capo come prima.

## Regole comuni

| cosa | regola |
|---|---|
| **icone** | l'app mette l'icona, la taglia arriva dal posto: 28 dp in una scheda (`FluidMetrics.TabBarIconSize`), nella capsula e nella barra in basso, 0,6 del vetro in un tasto di vetro. L'inchiostro è quello del testo; l'accento dice la scelta. `FluidIcons` è il set dell'engine, `FluidIcons.Filled.*` le gemelle piene; un `Icon(…)` con una taglia scritta resta com'è |
| **posa della tab bar** | la barra non porta margine laterale, margine basso né barra di sistema: `Box(Modifier.align(BottomCenter).navigationBarsPadding().padding(horizontal = HorizontalMargin, vertical = BottomMargin))`, 14 e 16 dp in `FluidFloatingTabBarDefaults` |
| **spazio della pagina** | `FluidFloatingTabBarDefaults.ContentInset` = 62 + 16 = **78 dp**, senza barra di sistema; con una banda `contentInsetWithAccessory(h)` = 78 + h + 8. Si dà una volta, alla shell: `ProvideFluidChrome(bottomInset = …)`. La barra in basso dichiarata e la ricerca in basso si posano sopra questo spazio da sole |
| **il fondale** | `backdrop = chromeController.activeBackdrop.value ?: fallback`. Senza `backdrop` la tab bar è una capsula piatta, senza lente |
| **una vibrazione per momento** | un `Tap` al tocco di una scheda o del tondo; un `Tick` per scheda attraversata trascinando la bolla, niente al rilascio; `Open` quando un campo richiudibile si apre |
| **movimento ridotto** | tutte le barre leggono `LocalFluidMotionPolicy`: la piega, la bolla, la conversione in barra laterale e il campo vanno alla posa d'arrivo in un fotogramma; la capsula entra ed esce in sola dissolvenza (160/120 ms) |
| **sopra la tastiera** | `Modifier.fluidCapsuleInsets(placement, avoidKeyboard)` per un vetro posato a mano; la ricerca dichiarata segue da sé l'inset animato dell'IME |
| **l'avviso in basso** (F8.106) | la tab bar (col mini player o la banda), la barra in basso, la barra sopra la tastiera, la ricerca in basso e la capsula dicono da sé all'host degli avvisi dove stanno: un avviso con «Annulla» si posa 8 dp sopra di loro. Un pezzo in basso dell'app (un tasto flottante) lo dice con `Modifier.fluidNotificationAvoidance()`. F8.120: con la tastiera aperta conta anche la barra agganciata sopra di lei in orizzontale, il campo con il fuoco non si copre (`fluidNotificationFocusedField`) e con poco posto l'avviso è compatto su una riga → [notifiche.md](notifiche.md) |

## Le misure della barra superiore

La riga dei controlli misura 46 dp, come il vetro di un tasto. Le icone misurano 28 dp e la freccia Indietro 25 dp.
Una capsula di tre azioni occupa 138 dp prima di eventuali margini, con un passo di 46 dp. Il titolo agganciato
parte a 86 dp per lato e si sposta se le azioni chiedono più spazio. Il tocco dei tasti copre anche il riquadro
attorno al disco.

Il tocco sulla riga, dove non c'è un tasto, riporta la lista in cima («Torna all'inizio», 48 dp di bersaglio). Dalla F8.40
(richiesta M-08 di Pampa Mail) quel bersaglio è un **fratello** dei controlli, posato sotto di loro, e non più il loro
genitore: per TalkBack è un pulsante a sé, «Torna all'inizio», e il titolo, l'indietro e le azioni sono nodi loro. Prima
era un nodo solo che si prendeva il titolo («Torna all'inizio, Posta») e conteneva i tasti. Il dito fa quello di prima.

## La barra in basso dichiarata

Una pagina mette i suoi comandi in basso dichiarandoli con `FluidToolbarPlacement.BottomBar`: è la stessa DSL della barra
in alto, con lo stesso modello, la stessa memoria delle identità e lo stesso scambio dei glifi
([toolbar.md](toolbar.md), «La barra in basso»). La sede è una sola per tutto l'host: in un `FluidPageHost` fra
«Raccolta» e «Foto» il più che c'è in tutte e due resta al suo posto, i comandi che mancano all'arrivo escono stringendo il
gruppo, quelli nuovi entrano per lente. Uno `spacer()` fisso stacca un comando dal gruppo, e il vetro si divide col collo;
toglierlo lo riunisce.

**Il più va col suo vetro** (scelta di Alessio del 19 novembre 2026). Mentre il gruppo si richiude su di lui il vetro è
trascinato verso il bordo che si muove (`FluidMotion.PlaneResizeDrag`, 0,155 dell'altezza al colmo, a ~300 ms) e il più,
ancorato al bordo di fine del suo vetro, si sposta con lui e torna: a destra quando il gruppo si richiude, a sinistra
quando si riapre, al suo posto alla fine. È ciò che fa Apple in Foto (WWDC25 219, a tempo vero: +0,16 H a 300 ms, di
nuovo al posto a ~490, −0,015 H a ~560) ed è la stessa regola del contenuto che resta in un gruppo
(`FluidGlassContentAnchor`: «il rimbalzo del bordo resta nel contenuto»). Vale solo se il più resta nello stesso vetro e
il bordo di fine è lo stesso nei due stati: staccato in un vetro suo (lo `spacer()`) resta fermo. La barra in alto non lo
fa: lì il tasto che resta al suo posto resta fermo, come ha scelto F4A (nessuna clip di Apple della barra in alto mostra un
tasto uguale che resta). La sfocatura «morbida, come Apple» del più che resta non cambia.

```kotlin
FluidScreen(title = if (detail) "Foto" else "Raccolta", onBack = back, toolbar = {
  group("comandi", placement = FluidToolbarPlacement.BottomBar) {
    button("elenco", if (detail) FluidIcons.Search else FluidIcons.FormatListBulleted,
      if (detail) "Torna alla raccolta" else "Mostra foto", onClick = { photo = !detail })
    flexibleSpacer()
    if (!detail) {
      button("cuore", FluidIcons.Favorite, "Preferito", onClick = { favourite = !favourite }, selected = favourite)
      button("condividi", FluidIcons.IosShare, "Condividi", onClick = { shared = !shared }, selected = shared)
      if (separate) spacer()
    }
    button("aggiungi", FluidIcons.Add, "Cambia gruppo", onClick = { separate = !separate })
  }
}) { /* righe */ }
```

Ogni posto misura 48 dp con l'icona da 28 dp (il posto in Apple misura 47,8 pt). **Il fondo del vetro sta a 28 dp dal bordo
basso dello schermo** (F6B.15, `FluidBottomBarPlacement.ScreenEdgeDistance`: in iOS 26 il tasto in basso ha il fondo a 28 pt e
il centro a ~52, la stessa quota del centro della tab bar; scelta di Alessio del 23 novembre 2026, «i tasti nella parte
inferiore dello schermo stanno davvero tanto in alto»). Con la barra dei gesti da 24 dp restano 4 dp sopra di lei; con i tre
tasti il vetro non scende mai sotto la barra di sistema più 4 (`NavigationClearance`). Prima stava 16 dp sopra la barra di
sistema (40 dal bordo coi gesti). È **una misura sola**: la usano la barra in basso dichiarata, il campo nella riga in basso e
lo spazio che la lista le lascia (`fluidBottomBarLift`, `fluidBottomBarExtraInset`); la tab bar resta com'è (16 dp sopra la
barra di sistema). Se l'app ha dato l'inset della tab bar, la barra sta sopra la tab bar; la lista riserva lo spazio per
l'ultima riga. Col ritiro della barra
(`barMinimize`) i comandi in basso scendono fuori dallo schermo con la stessa corsa di quelli in alto.

## La capsula di azioni

`FluidFloatingCapsule` è la capsula che la pagina posa da sé: la barra di una selezione multipla, un mini lettore, i
comandi di una foto, un avviso con un tasto. È **una lastra sola** sul piano: quando cambiano i figli il pannello anima
la larghezza (conservando il centro, se il genitore la centra) e il contenuto segue il layout d'arrivo; le azioni non
sono vetri, sono icone piatte (`FluidCapsuleAction`, 28 dp) che crescono sotto il dito. Il cambio di glifo di
un'azione passa con lo scambio sfocato.

```kotlin
FluidFloatingCapsule {
  FluidCapsuleAction(if (expanded) FluidIcons.Check else FluidIcons.Edit, "Modifica la capsula",
    onClick = { expanded = !expanded })
  if (expanded) FluidCapsuleAction(FluidIcons.Favorite, "Contrassegna", onClick = { favourite = !favourite },
    selected = favourite)
}
```

| parametro | cosa fa |
|---|---|
| `placement` | `Free` (nessun margine, la posi tu), `ReplacingTabBar` (margini e altezza della tab bar), `AboveTabBar` (8 dp sopra la tab bar). `bottomOffset` senza barra di sistema: 0, **16**, **86**; `contentInset(placement, h)`, comprensivo della barra: 0, **78**, **148** con l'altezza di serie |
| `visible` | entra dal basso con la molla della chrome, senza rimbalzo, ed esce più svelta; falso non lascia niente in composizione |
| `fillWidth`, `onPhoto`, `avoidKeyboard` | fino a 560 dp col contenuto a `weight`; pellicola per una foto a tutta pagina; sale sopra la tastiera |
| `label` | il titolo del pannello per TalkBack («3 selezionate») |
| `FluidCapsuleAction(selected = …)` | un interruttore: ruolo `Switch` e disco dell'accento al 16% dietro l'icona; `null` di serie è l'azione semplice |
| `grip` | `FluidPressGrip.YieldsToScroll` sopra una lista o un pager che deve partire anche da lì |

Altezza minima 62 dp (un'azione da 48 più 7 sopra e sotto), 4 dp fra i pezzi, 6 ai lati. Un'azione spenta resta al suo
posto velata a 0,38: una capsula che cambia larghezza quando un'azione si spegne fa saltare la vicina. La capsula
**tiene i tocchi** che non sono di un'azione (toccare fra due icone non apre la foto dietro) e lascia passare i
trascinamenti. Per un'azione che deve staccarsi (il «Fatto» di una selezione) si mette nelle fessure un tasto di vetro
vero, `FluidGlassIconButton`: campiona il materiale della capsula.

**Trappole.** La capsula non si allinea da sola: `Modifier.align(…)` nel `Box` genitore. Va sopra la pagina, nello slot
`overlay` di `FluidScreen`, non nel contenuto (campionerebbe se stessa). `contentInset(AboveTabBar)` comprende già la
tab bar: non va sommato a `ContentInset`.

## La ricerca

**Cercare nei dati dell'app** (un indice con gli errori di battitura, gli accenti, i plurali, i pezzi evidenziati e i
risultati per tipo, anche per significato; «Cerca in Pampa» fra le app) e' il modulo opt-in `engine-search`
([../moduli/search.md](../moduli/search.md)): `rememberFluidSearchState(index).spec(…)` da' questo campo gia' agganciato,
coi gettoni dei tipi, le recenti e le parole che completano. Qui sotto il campo da solo.

### Dichiarata, dal tasto al campo

La pagina dichiara la ricerca una volta, `search(FluidSearchSpec(…))` nella toolbar o `FluidScreen(search = …)`; la
toolbar ha la precedenza. `query` e `onQueryChange` restano dell'app. Il campo è un vetro del piano con un'identità
stabile: la lente da 46 dp si allunga nella capsula del campo, alta 52 dp (F6B.15; 48 in F6B.8b, 40 prima), mentre i vicini
le fanno posto: in basso, e in alto con `expansion = AboveKeyboard`, raccogliendosi in «Altro»; **in alto, col campo che
resta in cima (`StayAtTop`), rientrando nel campo** (F6B.6): le loro icone si sfocano subito, i vetri confluiscono in quello
del campo, e alla chiusura rinascono da lui. Il contenuto sta al layout d'arrivo e il segnaposto, la X e gli ambiti entrano
sfocati e scalati, nitidi verso la fine del moto; scrivendo, il segnaposto lascia subito il posto al testo. Un solo editor
attraversa tutte le pose, anche quando cambia quota.

| `placement` | a riposo | attiva |
|---|---|---|
| `Automatic` | in basso sotto 600 dp di finestra, in alto a destra da 600 dp | segue la sede risolta |
| `BottomBar` | sopra la navigazione e l'eventuale tab bar | sale sopra l'IME seguendone l'inset animato |
| `TopBar` | sul lato finale della testata | resta in alto inglobando i vicini; con `expansion = AboveKeyboard` scende sopra l'IME |
| `Principal` | sotto il titolo | segue il ritiro della testata |

`behavior = Automatic` parte dal campo con al più due vicini e dal tasto con più di due; `CollapseToButton` è la ricerca
**minimizzata** (sempre un tasto a riposo), `AlwaysVisible` il campo fisso (in alto, dalla F8.107 e con la finestra larga almeno
600 dp, più corto quanto serve perché il titolo agganciato si legga intero, non sotto 120 dp: [toolbar.md](toolbar.md)). `scopes` sta sulla riga dell'editor (in
linea, come in iOS 27), `suggestions` accanto alla barra. La X o il ritorno chiudono conservando la query. Con
`purpose = Input` è un campo di inserimento generico: la matita al posto della lente, «Fine» sulla tastiera, `onSearch`
come conferma. `active` e `onActiveChange`, passati insieme, danno all'app l'apertura.

```kotlin
toolbar = {
  search(FluidSearchSpec(query, { query = it }, placement = FluidSearchPlacement.BottomBar, prompt = "Cerca nelle foto",
    scopes = { Text(if (favouritesOnly) "Preferite" else "Tutte", Modifier.clickable { favouritesOnly = !favouritesOnly }) },
    suggestions = { if (query.isNotBlank()) Text("Cerca «$query» nella raccolta") }))
  group("comandi", placement = FluidToolbarPlacement.BottomBar) { /* … */ }
}
```

**I preset d'uso** (F6B.6) sono costruttori di `FluidSearchSpec`: `search`, `message`, `note`, `assistant` e `findInPage`
(«trova nella pagina», con `rememberFluidFindState(testo)` per le occorrenze in una `String` o in un `AnnotatedString`). Ognuno
sceglie icona, segnaposto, tasto a destra, invio che chiude o resta aperto (`onSubmit`) e righe (`maxLines`). La tabella e le
scene sono in [elementi-dinamici.md](elementi-dinamici.md), «Il campo: i preset d'uso» e «Trova nella pagina». Un preset senza
`prompt` parla la lingua di `FluidLabels.search` (F8.52).

Sopra un fondo carico il campo aperto si vela secondo l'inchiostro che il piano gli dà (nero al 40% sotto un inchiostro
chiaro, bianco al 16% sotto uno scuro), in proporzione all'apertura: sul ritaglio carico di prova del banco il testo
tiene almeno 7,9:1 in chiaro e 5,3:1 in scuro. Sopra la tastiera il campo non la rifrange (è un'altra finestra). Il dettaglio delle
sedi, del ritiro con `Principal` e dell'host è in [toolbar.md](toolbar.md), «La ricerca».

### Il campo che cresce, il vassoio e il tasto a stati (F6B.7)

Un campo con più righe (`message`, `note`, `assistant`) o col composer **cresce di riga in riga** fino a `maxLines`, poi il
testo scorre dentro. È un pannello che cresce: il **bordo basso resta sopra la tastiera** e sale quello alto (in alto, per il
campo che resta in cima, il contrario). Un **campo dei messaggi** (`message`, `assistant`, e il composer di PampAI che ci
sta sopra, `fluidAssistantField`) ha il **vetro a 8 dp** dalla tastiera, come il campo di «Chiedi ad Aria» (scelta di
Alessio del 30 novembre 2026, F9.16c: chi passa da un'app a PampAI vede la stessa misura; prima il vetro stava a 2 dp).
La ricerca, «trova» e la nota restano com'erano: la riga a 4 dp (F4B.2), cioè il vetro da 52 a 2 dp. La regola è
`toolbarSearchImeGap`. La riga della barra non cambia misura: il vetro **sborda** dalla riga, quindi i
vicini, «Altro» e il bersaglio da 48 dp restano dove sono. Mentre cresce il piano lo segue **senza viaggio**
(`FluidGlassAnimation.None`) e l'altezza va con la molla del cromo (`FluidMotion.snappy`, a occhio); aprire e chiudere il
campo restano viaggi sulla curva della ricerca da 334 ms. A riposo un campo su più righe tiene le sue righe.

**La forma e le misure (F8.34, scelta di Alessio del 29/11/2026).** Su una riga il campo è **una capsula vera**, e quando
cresce (righe di testo, una foto, un file) **gli angoli restano quelli della capsula**: 26 dp, metà del campo da 52
(`FluidComposerTray.FieldRadius`), come in Messaggi di iOS. Fino alla F8.34 la sagoma era quella del campo di testo (20 dp,
`FluidTextFieldDefaults.MultilineRadius`): sul campo da 52 un rettangolo con gli angoli arrotondati, accanto ai tasti a
capsula di R5. Dentro, tutto è **concentrico** agli angoli (raggio interno = 26 − distanza dal bordo):
- il «+» e il tasto a destra sono dischi da 44 dp **a 4 dp dal bordo**, col centro a 26 dp, nel centro dell'angolo (prima
  il «+» stava al centro della lente da 46, a 23 dp, e il tasto a destra a 26); il testo comincia a 48 dp;
- **il testo ha il centro della riga sulla linea dei tasti**: il margine sopra e sotto è (52 − 23) / 2 = 14,5 dp col testo
  di serie (`bodyLarge`, riga da 23), così il segnaposto, quello che si scrive e il cursore stanno sulla linea del «+» e del
  microfono, e su più righe l'ultima. Il margine si conta **in pixel interi** (`toolbarSearchTextLine`): i due margini
  insieme non superano mai la riga, altrimenti a 1× e a 3× il mezzo pixel dei 14,5 dp faceva «crescere» il campo a una riga
  di un pixel appena compariva, e il vetro rifaceva il suo viaggio (lo hanno visto i bilanci `campo-composer` ed F8.14). Prima i margini erano 8 dp e «Messaggio» stava 6,5 dp più in alto delle icone (Tab
  S9, 29/11). Una riga in più aggiunge sempre una riga; con un testo grande che non ci sta con 8 dp sopra e sotto la riga
  dei tasti cresce con lui e i centri restano allineati;
- **il segnaposto col testo grande si rimpicciolisce finché sta intero** (F8.109, M-113 di Pampa Mail): al 200%
  «Cerca nella posta» diventava «Cerca nel…», che non dice più dove si cerca. Ora la scritta scende a mezzi punti fino a
  starci, **mai sotto la misura che ha col testo al 100%** (`bodyLarge`, 17 sp nella tipografia Fluid); se nemmeno lì ci
  sta, i puntini come prima. Al 100% non cambia niente. Vale per tutti i segnaposto dei campi della barra (in basso, che cresce, in alto) e per quello che esce
  sfocato alla chiusura. Il campo non cresce in altezza per il segnaposto (la barra resta quella, come le barre di iOS che
  col testo grande non vanno oltre un tetto), una scritta che scorre da sola non si legge, e quello che si scrive resta
  alla misura scelta: è un suggerimento, non il testo. Un segnaposto più corto lo sceglie l'app (`FluidSearchSpec.prompt`);
- il vassoio ha **un margine solo, sopra e ai lati** (sotto, i 4 dp prima della riga): 6 dp, dove un chip da 40 è
  concentrico (20 = 26 − 6), e 16 con gli allegati, che hanno il raggio 26 − 16 = 10 dp (`FluidComposerAttachment`).

Le parti stanno in `FluidComposerSlots`, in coda a `FluidSearchSpec` (`composer`) e ai preset `message` e `assistant`:

```kotlin
FluidSearchSpec.message(text, { text = it }, onSend = invia, composer = FluidComposerSlots(
  leading = { FluidCapsuleAction(FluidIcons.Add, "Aggiungi un allegato", onClick = scegli,
    size = FluidSearchFieldDefaults.ActionSize) },                                // il «+», da 44 dp come i comandi
  attachments = if (allegati.isEmpty()) null else { {                           // il vassoio, sopra il testo
    Row(Modifier.fluidComposerTrayScroll(rememberScrollState())) { Allegati(allegati) } } },  // scorre fino al bordo
  trailing = FluidSearchTrailing.voice(onVoice = detta, sending = invio.state),   // il tasto a destra a stati
  voiceLine = if (ascolta) { { RigaDellaVoce() } } else null,                      // al posto del testo, finché c'è
  halo = null,                                                                     // l'alone (FluidComposerHalo)
))
```

- **Il vassoio** cresce verso l'alto dentro il vetro; quando l'app toglie l'ultimo allegato il contenuto esce sfocato e poi
  il vetro si richiude, sempre col bordo basso fermo. Il suo margine alto è di 6 dp, ma **un elemento che vuole più vetro
  sopra di sé lo chiede** con la riga d'allineamento `FluidComposerTray.RoomAbove` (F8.27c, 28/11/2026): la mette sopra il
  suo bordo alto, dove deve arrivare il vetro (−16 dp = 16 dp di vetro sopra), e il campo alza il margine quanto basta,
  nella stessa misura (il vetro cresce una volta sola). La riga sale da sola dai figli ai genitori (una `Row`, uno
  scorrevole): l'app non fa niente. La chiede `FluidComposerAttachment`: il bersaglio della X di una foto sporge di 16 dp
  sopra la foto, e **oltre il bordo del vetro il campo non lascia passare il tocco** (lo dice anche la semantica: i confini
  di ciò che sporge sono tagliati lì). Scelta di Alessio (B): con gli allegati il campo è 10 dp più alto. **Dalla F8.34 lo
  stesso margine vale ai lati**: un allegato sta a 16 dp dal bordo sinistro come da quello alto.
- **La fila che scorre arriva fino al bordo** (F8.34b, scelta di Alessio del 29/11/2026: «come in Messaggi di iOS»). Una
  fila di allegati che non ci sta si scrive con `Modifier.fluidComposerTrayScroll(rememberScrollState())` al posto di
  `horizontalScroll`: la sua finestra è larga quanto il vetro, quindi **mentre scorre gli allegati arrivano fino al bordo
  curvo del campo e ci spariscono dietro** (li taglia la sagoma del vetro), e **da ferma la fila tiene il margine** (16 dp
  con gli allegati, 6 coi chip), all'inizio e alla fine: il margine sta dentro lo scorrimento. Il vassoio riconosce la fila
  prima di misurarla (un segno nei dati del figlio), e il margine si decide nella stessa misura del contenuto. L'allegato
  appena aggiunto si porta in vista col margine attorno, quindi l'ultimo si ferma a 16 dp dal bordo. Una fila con
  `horizontalScroll`, com'era prima, funziona lo stesso ma si ferma al margine e lì si taglia di netto, e il vassoio
  prende i lati dalla misura di prima (al PC il primo fotogramma in cui la foto c'è la mostra già al posto giusto:
  Compose rimisura prima di disegnare). Prove: `F8p34bTrayEdgeTest` (sample).
- **Le due estremità a 16 dp, anche con una foto per ultima** (F8.34c, 30/11/2026, dopo la prova sul Tab S9). Una foto
  tiene 16 dp vuoti dalla parte della sua X, per il bersaglio: alla fine della fila quel vuoto si sommava al margine, e
  in «Messaggio» fra l'ultima foto e il vetro c'erano 32 dp (in «Aria», col quaderno per ultimo, erano già 16). Ora la
  foto dice dove finisce quello che se ne vede (`FluidComposerTray.SeenRight`; da destra a sinistra `SeenLeft`) e la
  fila di `fluidComposerTrayScroll` fa entrare quel vuoto nel margine: **quello che si vede sta a 16 dp dal vetro alle
  due estremità**, e il bersaglio della X resta nel vetro. Conta solo il vuoto dell'ultimo elemento, e solo se non supera
  il margine: se dopo la foto c'è altro (un file, un tasto), il margine si conta da quello. Un elemento dell'app con un
  vuoto suo può mettere le stesse righe. Prove: `F8p34cTrayEndsTest` (sample: da ferma dopo aver scorso fino in fondo,
  nei nodi e nei pixel) e `F8p34cTrayEndUiTest` (engine-ai-ui, anche da destra a sinistra).
- **Il tasto a destra** è una sagoma sola: `FluidSearchTrailing.voice(onVoice, sending)` è il microfono a campo vuoto e
  «Invia» appena c'è del testo; `send(sending)` è «Invia» (a campo vuoto la X); `stop(onStop, label, icon)` lo stop. Le facce
  si incrociano sfocate (R7); sulla faccia «Invia» c'è il tasto con esito di F6B.3a (l'anello mentre lavora, poi la spunta).
  `FluidSearchTrailing` è una classe con i valori nel companion (`Clear`, `Send` come prima).
- **Niente doppio invio**: a testo vuoto niente, con l'invio che lavora niente, e per 345 ms dopo un invio né lo stesso testo
  né un tocco sul tasto che cambia faccia.
- **Il comando prima del tasto finale (R38, P-70)** si passa in `FluidComposerSlots` o in `fluidAssistantField`
  con `beforeTrailing = { FluidCapsuleAction(FluidIcons.Add, "Opzioni", apriOpzioni, size = FluidSearchFieldDefaults.ActionSize) }`.
  Il comando ha un bersaglio di 48 dp accanto al tasto finale, sul lato logico di fine riga anche in RTL.
  A riposo il campo con il comando mostra una sola riga di anteprima. All'apertura la bozza torna intera,
  inclusi gli a capo. La lente compatta e il campo nascosto escludono il comando. Con `null` restano le
  misure e l'anteprima di prima.
  - La riga con «+», testo, comando e tasto finale richiede 196 dp nel vetro. Il campo può recuperare
    parte del margine iniziale o cedere l'icona decorativa. Nella barra in basso i comandi vicini che
    tolgono spazio al campo si raccolgono in «Altro». In questo caso il centro del tasto finale può spostarsi.
  - Se lo spazio è ancora insufficiente, «Mostra comandi del campo» apre nel vetro una fila temporanea
    con gli slot dell'app e «Nascondi comandi del campo» la richiude. Il tasto finale e il testo rimangono
    nella riga principale. Per due bersagli da 48 dp, una zona di testo da 48 dp e i margini interni
    servono 148 dp di vetro. Senza «+» l'icona decorativa lascia il posto alla bozza e il margine iniziale
    si riduce a 2 dp, come lo spazio libero oltre il bersaglio finale. Le prove a 168, 180 e 232 dp
    verificano un editor largo almeno 48 dp e i due comandi indipendenti di 48 dp.
    Prove `R38P70BeforeTrailingTest` e `R38P70CommandTargetsTest`.
    Con la tastiera alta in una finestra stretta, dove avanza una riga sola, il campo sale di un'altra riga finché la fila è
    aperta (R39-AC, prova `R39AcComposerCommandsTest`): prima la fila si apriva alta 0 dp e il tasto sembrava morto. Resta
    senza posto solo se la finestra sopra la tastiera è più bassa di due righe.
- **La riga della voce** prende il posto del testo mentre si ascolta; l'editor resta composto, col suo fuoco.
- **L'alone** (`FluidComposerHalo`: disegna dietro e sopra il vetro, e sa se il campo è aperto) è del composer
  dell'assistente di engine-ai-ui (`fluidAssistantField`): [../moduli/ai-ui-chat.md](../moduli/ai-ui-chat.md).
- **La lista lascia il posto al campo cresciuto** (F6B.13): `FluidScreen` aggiunge in fondo alla lista quanto il vetro del
  campo supera la riga e la quota della tastiera (quella della barra sopra la tastiera, F6B.9), così a fine scorrimento
  l'ultima riga si legge sopra il campo, con e senza tastiera. Vale per ogni campo che occupa il fondo (in basso, o aperto
  sopra la tastiera); lo spazio si legge mentre la lista si misura, quindi la crescita e la tastiera non ricompongono la
  pagina. Un genitore che ha già tolto la tastiera (`Modifier.imePadding()` attorno a `FluidScreen`) non la fa contare due
  volte, e nemmeno una finestra che Android ha spostato in su per mostrare il cursore (`adjustPan`, il modo di serie di
  un'Activity che non dichiara `windowSoftInputMode`: sul Tab S9 la galleria saliva di ~560 px), che il campo conosce già
  perché si posa con le coordinate dello schermo. Un campo a riposo che si ritira con la barra porta via anche questo spazio. La lista non scorre da sola: a fine
  scorrimento l'ultima riga è libera, ma una lista ferma a metà resta dov'era (come in UIKit).
- **La finestra non si sposta mai sopra la barra** (F6B.15, scelta di Alessio del 23 novembre 2026, pomeriggio: «la pillola
  dell'assistente non esce mai dallo schermo»). Finché la schermata ha un campo nella barra, l'engine porta la finestra da
  `adjustPan` (o da nessun modo dichiarato, che Android risolve in `adjustPan`) ad `adjustNothing` (da Android 11;
  `adjustResize` prima), e la rimette com'era quando il campo se ne va (dalla F9.16c anche in un'app senza modo e dopo
  un ritorno in primo piano: prima il modo del campo poteva restare nella finestra, e il campo dopo lo prendeva per
  quello dell'app). Con `adjustNothing` la tastiera arriva solo come
  inset, che il campo e la lista leggono già, e la barra in alto con la pillola di attività resta in vista. Il modo va
  anche al window manager: l'engine aggiorna la finestra che ospita la vista (`updateViewLayout`) dopo il fotogramma in
  corso, perché sul Tab S9 un `Window.setSoftInputMode` chiamato mentre Compose compone il primo fotogramma restava nella
  `Window` (`dumpsys window` dava ancora `adjust=pan`). **E ci resta** (F9.16c): una finestra nata senza modo Android la
  ricalcola da sé a ogni cambio di visibilità di una sua vista (l'app che lascia il primo piano e ci torna), e
  rimetteva `adjustPan` sopra il modo dell'engine: il campo che sale con la tastiera la contava due volte (sul Tab S9
  «Chiedi ad Aria» stava ~900 px sopra la tastiera). Finché il campo c'è, la vista di Compose si dichiara «contenitore
  che scorre» (`View.isScrollContainer`, il modo di Android per dire «faccio posto alla tastiera da me»): il ricalcolo
  dà `adjustResize`, che in una finestra da bordo a bordo vale come `adjustNothing`; e alla ripresa dell'attività
  l'engine riporta `adjustNothing`. In `dumpsys window`, col campo in scena, vanno bene `adjust=nothing` e
  `adjust=resize`; `adjust=pan` è il difetto. Un'app che dichiara `adjustResize` o `adjustNothing` non cambia;
  due schermate col campo non si rubano il modo, e un modo cambiato da altri nel frattempo (il visore di testo durante
  «trova») non si tocca all'uscita. **Un campo fuori dalla barra** che sale con la tastiera da solo (`imePadding()`, come la
  ricerca in fondo al selettore di foto di `engine-media`) chiama `FluidFieldKeepsWindow()` mentre c'è (pubblica dalla
  F8.14): senza, in `adjustPan` la finestra si sposta **e** il campo aggiunge la tastiera, e il campo sale il doppio.
- **La fila dei gettoni suggeriti ha il suo posto** (F6B.15): sul tablet, col campo in alto, la lista lascia libera la fila
  sotto il campo (prima copriva l'intestazione «Tutta la posta»); in basso le lascia il posto sopra il campo. La fila entra
  ed esce col campo, sfocata (R7), sulla curva del campo che si apre: non compare più in un fotogramma.

**Limiti.** Il tocco sulla parte del vetro che sborda dalla riga arriva perché nessun antenato ritaglia (c'è un gestore
apposta): una barra dentro un contenitore che ritaglia lo perde.

### Gli allegati con l'anteprima (F8.113)

`FluidComposerAttachment`, `FluidComposerAttachmentStyle` e `FluidComposerAttachmentDefaults` si importano da
`dev.antigravity.fluidengine.ui.fluid.composer` in `engine-ui`. Si usano in `FluidComposerSlots.attachments` con
`FluidSearchSpec.message`. Per esempio, nella Chat di Mail si può mostrare la foto appena scelta sopra il testo:

```kotlin
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachment
import dev.antigravity.fluidengine.ui.fluid.composer.FluidComposerAttachmentStyle

val campo = FluidSearchSpec.message(
  text, { text = it }, onSend = invia,
  composer = FluidComposerSlots(attachments = {
    Row(Modifier.fluidComposerTrayScroll(rememberScrollState())) {
      FluidComposerAttachment(
        label = foto.nome,
        onRemove = { togli(foto) },
        style = FluidComposerAttachmentStyle.Photo,
        onOpen = { apri(foto) },
        aspectRatio = foto.proporzioni,
      ) { AnteprimaFoto(foto) }
    }
  }),
)
```

Nel vassoio un allegato è un riquadro alto 64 dp (`FluidComposerAttachmentDefaults.Height`, a occhio:
a 40 dp, l'altezza della pillola, una foto ritagliata non si riconosce): con `FluidComposerAttachmentStyle.Photo` la foto
riempie il riquadro senza scritta (il nome lo legge TalkBack) e con la X in un cerchio scuro nell'angolo. **Una foto si vede
nelle sue proporzioni** (F8.34, 29/11/2026) se l'app le passa in `aspectRatio` (larghezza su altezza): alta 64 dp, larga fra
48 e 128 (`FluidComposerAttachmentDefaults.MinPhotoAspect` 0,75 e `MaxPhotoAspect` 2, a occhio), intera; oltre si ritaglia
a quei limiti. Sul Tab S9 la foto del razzo (3:2) ritagliata nel quadrato «sembrava schiacciata». L'app le sa prima della
miniatura (le misure del file, MediaStore): passarle subito evita che il riquadro nasca quadrato e si allarghi quando
arriva l'anteprima (e che l'ultimo allegato, appena portato in vista, esca di nuovo dal vassoio); la miniatura conviene
chiederla grande quanto il lato lungo. Senza `aspectRatio` la foto resta il quadrato ritagliato di prima. **Il raggio è
concentrico al campo** (F8.34): nel vassoio del campo un allegato sta a 16 dp dal bordo, sopra e di lato, e il riquadro ha
26 − 16 = 10 dp (`FluidComposerAttachmentDefaults.Radius`, prima i 12 dei controlli); l'anteprima di un file, a 6 dp dal
bordo del riquadro, 10 − 6 = 4 dp. Con
`File` la miniatura (un foglio da 44 × 56 dp) sta accanto al nome, su due righe, e la X nell'angolo come su una foto (R6-C1, sotto). L'anteprima la dà l'app
(`preview`): il composer non legge file; con `engine-viewer` è la miniatura vera di `FluidFileThumbnails` con la sua cache
(`rememberFluidFileThumbnail(file, px)` e `FluidFileThumbnailImage`), che per un PDF è la prima pagina. **Il tocco sul
riquadro apre l'allegato** (`onOpen`, di solito il foglio del visore: `FluidFileViewer(…, onDismissRequest)`); senza `onOpen`
non fa niente. **Togliere è solo della X**, che ha sempre il suo bersaglio da 48 dp nell'angolo (F8.27b, 28/11/2026: prima,
senza `onOpen`, il riquadro toglieva l'allegato come la pillola, e sul Tab S9 chi toccava la foto per aprirla la perdeva).
**Su una foto il bersaglio della X sta nell'angolo e sporge verso fuori** (F8.27c, 28/11/2026), come la X degli allegati in
Messaggi e in Mail: il cerchio della X resta dov'era (22 dp, a 5 dp dall'angolo in alto a destra), e il suo bersaglio è
**un cerchio da 48 dp col centro 8 dp dentro l'angolo**, sulla diagonale. Dentro la foto prende solo l'angolo attorno alla
X; il resto sta a destra e sopra il riquadro. Il centro della foto la apre sempre: il bersaglio ne resta a 9,9 dp (la X
disegnata arriva a 11,6; un quadrato da 48 avrebbe preso l'angolo verso il centro, a 5,7 dp). Prima il bersaglio era un
quadrato da 48 dp tutto dentro la miniatura da 64 e ne copriva il 56%, centro compreso: sul Tab S9, in «Messaggio» e
«Aria», toccare la foto nel mezzo la toglieva. **Una foto occupa 16 dp in più a destra** (80 × 64 dp, e il `modifier`
vale per tutti e 80): così il riquadro accanto comincia dopo il bersaglio e non lo taglia, e due X vicine non si
toccano. Alla fine di una fila che scorre fino al bordo (`fluidComposerTrayScroll`) quello spazio entra nel margine:
l'ultima foto si ferma a 16 dp dal vetro come la prima, non a 32 (F8.34c; la foto lo dice con
`FluidComposerTray.SeenRight`). In un vassoio senza posto cede prima quello spazio, poi la foto: un vassoio che può
riempirsi conviene che scorra di lato (`fluidComposerTrayScroll`), come quelli di «Aria» e, da F8.27c, di «Messaggio»
nella galleria. Sopra, il bersaglio esce dal riquadro di 16 dp senza occupare spazio nella riga, e
**il riquadro chiede al campo quei 16 dp di vetro sopra di sé** (`FluidComposerTray.RoomAbove`). Con gli allegati il
vassoio ha 16 dp di
vetro sopra invece di 6 e il campo è 10 dp più alto, così il cerchio della X sta tutto nel vetro e si tocca anche sopra
la foto (oltre il bordo del vetro il campo non lascia passare il tocco). Lo chiede anche un file, perché con gli allegati
il vassoio abbia sempre la stessa altezza. Il vassoio non deve ritagliare in alto (`horizontalScroll` lascia sporgere
30 dp, e va bene). Da destra a sinistra tutto si specchia. **Un documento ha la stessa X di una foto** (R6-C1, scelta di
Alessio del 30/11/2026, come Messaggi di iOS): il cerchio scuro da 22 dp con la X bianca nell'angolo in alto a destra del
riquadro, lo stesso bersaglio da 48 dp che sporge di 16 dp a destra e sopra, e quindi anche lui 16 dp in più a destra; il
nome si ferma prima del cerchio (prima una X nuda in fondo alla riga, col bersaglio dentro il riquadro). Prove:
`F8p27cPhotoRemoveTargetUiTest` (sample, col dito vero, anche nelle scene «Messaggio» e «Aria») e
`R6c1DocumentRemoveTargetUiTest` (il documento: il bersaglio, il nome, la foto accanto, da destra a sinistra, i pixel).
Per TalkBack il riquadro dice il nome (e apre, con `onOpen`); la X è un tasto suo, «Togli …». Il vassoio cresce sopra il testo quanto il riquadro, più il vetro che il riquadro chiede sopra di sé. **L'allegato che compare si porta in
vista** (`BringIntoViewRequester`). In una fila scorrevole l'ultimo aggiunto si vede intero con la sua X.

In `engine-ai-ui`, gli import precedenti restano disponibili con un avviso di deprecazione e il suggerimento
per passare a `engine-ui`. L'anteprima, il testo di TalkBack personalizzato (`removeDescription`) e le azioni
restano a chi usa il componente.

### I comandi del campo e i bersagli (F6B.8b)

**Scelta di Alessio del 23 novembre 2026, «tasti più grandi»**: i comandi dentro il campo (le frecce e la X di «trova», la X
che chiude, il «+», la dettatura, «Invia», lo stop) sono da **44 dp** a vista (`FluidSearchFieldDefaults.ActionSize`; le
icone da 26), «Cancella» da **36** col cerchio da 22, le pillole e i chip del vassoio dell'assistente alti **40**. **Il disco di
«Invia» è da 44 come gli altri comandi**, con la freccia da 24, e il **campo aperto è alto 52 dp** perché il disco abbia 4 dp di
vetro tutto intorno (F6B.15, scelta di Alessio del 23 novembre 2026, pomeriggio; in F6B.8b il disco era da 40 nel campo da 48,
prima 40); il vassoio ha 4 dp prima della riga del testo. Ogni comando ha il **bersaglio da 48 × 48 dp**, tutto dentro il vetro: i bersagli in fila si spostano il meno
possibile dal loro disegno e non si toccano (`fluidDisjointTargets`, la regola del tasto diviso di F6B.11: dove due si
toccherebbero lo spazio si divide), il primo prende fino a 24 dp dal testo o dal contatore, l'ultimo esce dal vetro fino a
metà dello spazio col vicino o al bordo. Il ritaglio del vetro del campo sta sul disegno e non su un livello, così il tocco
arriva anche dove il bersaglio esce dal vetro. Restano com'erano a vista: la lente a riposo e i tasti della barra (46 dp di
vetro, il bersaglio da 48), il titolo grande selettore (≈41 dp, il bersaglio arriva a 48) e la fascia del titolo agganciato
(46, il bersaglio 48). Il composer di prima (`FluidComposer`) tiene le pillole da 30 a vista, col bersaglio da 48.

**«Invia» è un tasto pubblico** (F9.16c, scelta di Alessio del 30 novembre 2026: **un tasto solo in tutto il sistema**).
`FluidSendKey(label, onClick, modifier, sending, stateful)` è il disco di vetro tinto da 44 dp del campo, con la freccia
da 24 (`FluidSendKeyDefaults`): lo usa la barra, e lo usa chi scrive un campo che vive fuori dalla barra, come la
superficie «Chiedi ad Aria» di `engine-ai-ui`. Non si rifà con un disco pieno d'accento: così la tinta, l'inchiostro che
segue il lato del vetro, la pressione e il bersaglio sono gli stessi ovunque. Va **dentro il vetro di un campo** (è vetro
dipinto annidato: niente catture, nessun nodo del vetro in più); senza `onClick` è solo la faccia.

### I gettoni (F6B.8b)

`tokens`, `onTokensChange` e `filters` in coda a `FluidSearchSpec` (e a `FluidSearchSpec.search`) mettono i gettoni nel
campo della barra e la fila dei gettoni suggeriti accanto al campo aperto: la pillola scelta vola nel campo e diventa
gettone. **Dalla F6B.15 anche negli altri campi**: il campo sotto il titolo (`placement = FluidSearchPlacement.Principal`, gli
stessi tre campi dello spec) e `FluidSearchField` nella pagina (gli stessi tre parametri, in coda): lo stesso modello e lo
stesso viaggio, con la fila sotto il campo. La scheda è in [elementi-dinamici.md](elementi-dinamici.md), «I gettoni nel campo
della ricerca».

```kotlin
FluidScreen(title = "Posta", search = FluidSearchSpec.search(query, { query = it }, prompt = "Cerca nella posta",
  tokens = gettoni, onTokensChange = { gettoni = it },
  filters = FluidFilterPresets.tokens(persone.map { FluidFilterValue(it.id, it.nome) }))) { … }
```

### `FluidSearchField`, il campo nella pagina

Un campo di ricerca di vetro: la capsula con la lente, il testo, la X che svuota e, se serve, «3/12» con le frecce. Il
campo **è** la lastra (`fluidFloatingGlass`), non un pozzetto dentro un vetro.

```kotlin
FluidSearchField(query = query, onQueryChange = { query = it }, backdrop = stage, placeholder = "Cerca nelle foto",
  expanded = expanded, onExpandedChange = { expanded = it }, autoFocus = false)

FluidSearchField(query = q, onQueryChange = { q = it; current = 0 }, backdrop = stage, autoFocus = false,
  navigation = FluidSearchNavigation(current = current, total = total,
    onPrevious = { if (total > 0) current = (current - 1 + total) % total },
    onNext = { if (total > 0) current = (current + 1) % total }))
```

- Con `onExpandedChange` è richiudibile: la lente da 46 dp si apre in un campo alto 48 (F6B.8b; prima 40), sul piano, con la cattura tenuta;
  segnaposto e chiusura entrano sfocati. Il campo sempre aperto è alto 52 dp. Il modificatore del chiamante decide il
  lato da cui cresce.
- `autoFocus` prende il fuoco all'apertura; il fuoco si toglie solo quando il campo si chiude. «Cerca» sulla tastiera
  chiama `onSearch`; senza, nasconde la tastiera e lascia il testo.
- Il contatore: niente a query vuota, «3/12» entro i limiti, «Nessun risultato» con le frecce spente; TalkBack «3 di
  12». Comandi interni da 44 dp (F6B.8b; prima 40), «Cancella» da 36. Lo stesso contatore sta nel preset `findInPage` della barra e nel preset `findInText`
  della barra sopra la tastiera.
- Di serie il fondale è il canvas della pagina, se c'è; altrimenti la chrome.
- Nello slot `searchBarContent` della tab bar prende misura, identità e materiale del tondo:
  `searchBarContent = { field -> FluidSearchField(query, { query = it }, field) }`.

**Trappole.** `onExpandedChange` non svuota la ricerca. Un campo sempre in pagina vuole `autoFocus = false`, o la
tastiera copre i risultati. Al posto della tab bar si posa con `fluidCapsuleInsets(placement, avoidKeyboard = true)`.

## La tab bar

`FluidFloatingTabBar` è la barra di navigazione dell'app Fluidify portata nell'engine (da *FloatingTabBar* di Elyes
Mansour, con la pillola liquida di Kyant0), a quattro spazi come l'originale e con le modifiche locali segnate
(`LOCAL CHANGE`). Ha due forme.

```kotlin
// A elenco: le destinazioni come dati.
FluidFloatingTabBar(items = tabs, selectedRoute = route, onSelect = { route = it.route },
  scrollConnection = rememberFluidFloatingTabBarScrollConnection(), backdrop = backdrop,
  onReselect = { scrollToTop.request() })

// A DSL: tre schede, il tondo della ricerca, la prominente e il lettore.
FluidFloatingTabBar(
  selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop,
  modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 432.dp).padding(horizontal = 14.dp, vertical = 16.dp),
  inlineAccessory = { band, _ -> Box(band, contentAlignment = Alignment.Center) { Text("In ascolto") } },
  expandedAccessory = { band, _ -> Box(band.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) { Text("In ascolto") } },
  searchActivation = FluidTabSearchActivation.SearchTabSelection,
  searchBarContent = { field -> BasicTextField(value = query, onValueChange = { query = it }, modifier = field.padding(12.dp)) },
) {
  tab("Oggi", { Text("Oggi") }, { FluidIcon(FluidIcons.CalendarMonth, null) }, { selected = "Oggi" })
  tab("Raccolta", { Text("Raccolta") }, { FluidIcon(FluidIcons.Filled.PhotoLibrary, null) }, { selected = "Raccolta" })
  standaloneTab("Cerca", { FluidIcon(FluidIcons.Search, "Cerca") }, FluidTabRole.Search,
    onClick = { selected = "Cerca" }, title = { Text("Cerca") })
  standaloneTab("Preferiti", { FluidIcon(FluidIcons.Filled.Star, "Preferiti") }, FluidTabRole.Prominent,
    onClick = { selected = "Preferiti" })
}
```

### Tre pose e il movimento della 3.x

La barra ha tre pose: aperta, ripiegata e ricerca attiva. **Dalla F8.58 si passa dall'una all'altra come nella 3.x**
(Alessio sul Tab S9 il 1/12: «la vecchia pillola, quella dell'engine 3.x, andava sempre»; restano le icone e il vetro
nuovi): le due barre si incrociano in dissolvenza (`FluidMotion.FoldCrossFade`), la scheda scelta, il tondo e la banda
viaggiano come elementi condivisi, l'impulso gommoso (`GooeyPulse`, 12 dp di picco) le fonde e le stacca, e la bolla
entra con la barra che si apre (`PuckEnter`, da 0,82, lunga quanto la piega, `GooeyMillis` 300 ms). **I tasti entrano
senza la sfocatura lunga del piano**, con la loro entrata di sempre (`TabEnter*`: invisibili fino a 75 ms, la sfocatura
finisce a 120 ms quando sono piene). I pannelli sono il vetro nuovo, **uno per pannello** (la riga, il tondo, la banda, e
nella dissolvenza le due righe), che seguono il lato misurato da una sonda sola sulla barra (F2.3b, la barra che gira); la
bolla è quella nuova (`LiquidPuck`). Fino alla F8.58 il ramo senza piano metteva un vetro solo su tutti i pannelli: col
materiale nuovo la sua luce si registrava una volta per pannello in ogni fotogramma di moto, con la misura dell'ultimo.
L'ombra di un pannello è quella della barra, fuori dal ritaglio; la superficie non ne fa una sua: cadrebbe dentro il
ritaglio, invisibile, e nella piega cambierebbe forma insieme a quella della barra, con una maschera d'ombra nuova a ogni
fotogramma. Vale per `FluidFloatingTabBar`, e quindi per `FluidTabBar`,
`FluidFoldingTabBar` e la pillola di `FluidAdaptiveNavigation`.

**Il piano della F4B.3, fino alla R16.** Col materiale Liquid e il pannello di serie gruppo, tondo e lettore erano tre vetri
dello stesso piano, e le pose erano viaggi del piano; sul Tab S9 Alessio vedeva l'apertura «un po' robotica» e i tasti
entrare sfocati. Il piano resta solo per la pillola guidata da un pager (`FluidSegmentedPager`, che non si ripiega mai: lì
niente cambia). Questo era il suo movimento:

- **La piega** (234 ms, `FluidMotion.FloatingTabFold`, dalla piega di Musica): il gruppo si stringe nel tondo a sinistra;
  l'inchiostro in volo (glifi e titoli) resta composto anche a riposo, invisibile, così la partenza e l'arrivo non lo
  compongono né lo smontano (M5: al PC il fotogramma dell'arrivo era il più caro della piega, e allo scorrimento cadeva
  sull'ultimo pezzo del movimento). Il viaggio del piano parte **un fotogramma dopo** il cambio di posa (il piano misura i
  pezzi della posa nuova al suo passo): in quel fotogramma la barra è già come al primo fotogramma del viaggio,
  l'inchiostro in volo nella posa di partenza e il pannello nuovo nascosto (M5b, `TabBarField.pendingFrom`). Fino a M5b lì
  si vedeva la posa nuova dentro il vetro vecchio: all'inizio di ogni piega, per un fotogramma, la capsula larga con la
  sola casetta (Tab S9, 10 pieghe su 10), poi la barra intera, poi la piega;
  l'etichetta della scheda scelta resta leggibile nei primi 67 ms e si spegne fra 67 e 100, sempre sotto il glifo; il
  glifo scelto va dalla sua cella al centro del tondo e resta nitido, mentre le altre icone e i titoli si sfocano fino a
  6 dp. Il lettore scende fra i due tondi (`FluidMotion.TabBarPlayer`) e il suo contorno passa davanti ai due vetri.
- **La ricerca** (133 ms, `FluidMotion.TabBarSearch`, dalla ricerca di Foto): il gruppo si raccoglie nel tondo della
  scheda corrente mentre il tondo della ricerca si allunga nel campo. La pagina e la tastiera sono dell'app; per la
  pagina che sbianca c'è `FluidMotion.FloatingTabSearchPage`.
- Dalla F8.58 la piega della 3.x vale sempre, anche col pannello di serie e il materiale Liquid. Il tag diagnostico
  `log.tag.FluidTabBarGooey=DEBUG` toglie il piano anche alla pillola del pager.

### Quando si ripiega

La decisione è di `FluidFloatingTabBarScrollConnection`, che l'app attacca a un **antenato delle pagine** con
`Modifier.nestedScroll(connection)` e passa alla barra per argomento (la barra è sorella delle pagine, non genitrice:
attaccata alla barra non sente scorrere niente).

| | |
|---|---|
| `inlineBehavior` | `OnScrollDown` (di serie): si ripiega scorrendo in giù, si riapre risalendo; `OnScrollUp`; `Never` |
| soglie | ripiega dopo **50 dp** di scorrimento netto in un verso (`scrollThreshold`), si riapre dopo **8 dp** in su (`expandThreshold`): asimmetriche di proposito, perché la barra che torna è quella che si cerca |
| cosa conta | ciò che il contenuto ha davvero scorso (`consumed` in `onPostScroll`): una pagina che non scorre non ripiega la barra; tirata giù in cima la riapre |
| cambio di pagina o di scheda | l'host delle pagine (`FluidNavHost`, `FluidPageHost`) e la barra stessa chiamano `routeChanged()`: fine dello scorrimento e barra aperta. `settle()` + `expand()` a mano non servono più |
| `locked` | lo scorrimento non tocca la barra: per la ricerca in corso (ripiegare toglierebbe il campo) e per chi misura la barra |
| `isInline`, `expand()`, `inline()` | lo stato, e i due comandi per la piega comandata |
| `scrolling` | vero mentre la pagina sotto si muove: il vetro tiene l'ultima cattura invece di rifare sfocatura e lente a ogni fotogramma |
| `morphing` | vero nei fotogrammi in cui la barra cambia forma, per il pannello che l'app costruisce da sé |

`rememberFluidFloatingTabBarScrollConnection(initialIsInline, scrollThreshold, expandThreshold, inlineBehavior)` ha chiave
su questi valori: cambiare `initialIsInline` ricrea la connessione e ne azzera lo stato.

**Ripiegata** si vede solo la scheda scelta (52 dp), più la banda e il tondo se ci sono; da sola sale a 64 dp. Se la
scelta è il tondo, la barra mostra l'ultima scheda normale davvero scelta. **Un tocco sulla scheda ripiegata riapre la
barra e basta** (4.0, F8.75b), come la barra ridotta di iOS 26: non chiama il suo `onClick`, quindi nella forma a elenco e
in `FluidAdaptiveNavigation` niente `onReselect`. Fino alla F8.75 lo chiamava, e un'app che al secondo tocco torna alla
radice della scheda perdeva la pagina (Pampa Archive: in Sfoglia, dentro una cartella, riaprire la barra dopo aver scorso
riportava all'inizio). A barra aperta il secondo tocco resta `onReselect` (sotto). Nella ricerca la scheda raccolta nel
tondo invece sceglie ancora: è l'uscita dalla ricerca. `FluidFoldingTabBar` (deprecata) tiene il tocco di prima, da cui
arriva il suo `onExpandRequest`. Tenendo premuto il glifo e trascinando si scorre fra
le destinazioni e si sceglie al rilascio. `foldAlignment` (di serie `Start`) dice da che parte si raccoglie: ripiegata è
l'unico bersaglio, e dove si posa decide se il pollice ci arriva; aperta il gruppo è sempre centrato. Con il tasto azione
fermo (`FluidStandaloneAnchor.PinnedEnd`, sotto) la scheda ripiegata va verso `foldAlignment` nello spazio prima del tasto.

### La fila aperta e la bolla

- Le schede sono larghe uguali; `TabWidth` 88 dp è un **tetto**: su un telefono stretto `fittedTabWidth` divide lo spazio
  che resta dopo il tondo. L'etichetta è una riga (11 sp, `labelMedium`) che si scala fino a 0,75 prima di tagliarsi.
- **La bolla** è trascinabile (3.x): il dito la prende **sulla bolla** e lei lo segue 1:1, con un tick per ogni scheda
  attraversata; tira la barra fino a 4 dp nel verso del dito e rientra con una molla sottosmorzata (0,5), la gelatina di
  slider e interruttore. **Al rilascio** si assesta sulla scheda più vicina, l'app riceve la scelta subito e la pagina
  cambia in un fotogramma; senza un vero trascinamento non naviga. Dalla F4B.3 alla R16 (col piano) la si prendeva anche
  tenendo premuta un'altra scheda, e la molla era critica.
- **Il secondo tocco sulla scheda scelta** (4.0, F8.75, richiesta E-51 di Pampa Archive): un tocco breve sulla bolla
  ferma, cioè sulla scheda già scelta, chiama l'`onClick` di quella scheda, nella forma a elenco e in
  `FluidAdaptiveNavigation` **`onReselect`**, una volta, col colpo del tocco di una scheda (`Tap`): l'app ci fa ciò che fa
  iPhone, la scheda torna alla radice della sua pila (o la pagina in cima). Breve vuol dire che il dito non si sposta
  oltre la soglia del tocco e si alza prima della pressione lunga; la bolla si gonfia e si posa come prima. La presa che
  si muove resta un trascinamento (sopra), e la presa lunga lasciata lì non fa niente, come prima. Fino alla R19 la bolla,
  che sta sopra la scheda scelta, prendeva il tocco e il `clickable` della scheda sotto non lo vedeva: `onReselect`
  arrivava solo con TalkBack (l'azione della scheda, che resta com'era), o per caso se il dito tremava di un pixel. La
  pillola guidata da un pager (`FluidSegmentedPager`) non cambia. Dalla R7-C3 vale anche per una scheda che la bolla,
  appena partita verso un'altra, copre ancora: con un tocco in attesa (sotto), un tocco breve sulla bolla vale per la
  scheda sotto il dito. Quella aperta annulla l'attesa e riporta la bolla, senza consegnare niente; un'altra prende il
  posto della scelta in attesa.
- **Al tocco di una scheda** (3.x): la bolla fa il viaggio premuto (`animateToValue`: si preme, attraversa, si posa, come
  se un dito l'avesse trascinata) e **la pagina la aspetta**: l'app riceve la scelta `FluidMotion.TabPuckLeadMillis` (160 ms)
  dopo il tocco, mentre la bolla si posa. Il viaggio va su fotogrammi leggeri e la pagina si costruisce mentre arriva.
  **La scelta in attesa è una** (R7-C3): un tocco nuovo, un trascinamento della bolla o il movimento ridotto la
  sostituiscono; tornare alla scheda aperta non consegna niente; una scelta che l'app fa da sé nel frattempo (un
  collegamento, Indietro) vince, e un secondo tocco sulla scheda già in attesa non la consegna due volte. Fino alla R7
  ogni tocco consegnava la sua: toccata la seconda e subito la terza, l'app riceveva la seconda e poi la terza.
  Le pagine delle schede vanno tenute vive (`FluidTabPages`, [pagine.md](pagine.md); [../regole.md](../regole.md)).
  **Dalla M5 alla R16** l'app riceveva la scelta nel fotogramma del tocco e la bolla partiva dopo `TabPuckPageFrames`
  fotogrammi; dalla M5c (Apple Music su iOS 26) la lente restava piena fino a 180 ms (`TabSwitchHoldMillis`) e la pagina
  si dissolveva in 90 ms (`TabSwitchDissolveMillis`). Sul Tab S9 il 1/12 Alessio sentiva «il lag finale» e gli mancavano
  «interi frame» al rilascio, e col cambio veloce il bench cadeva (sotto). Quei tempi restano solo alla pillola del pager.
- **Il vetro della barra al cambio di scheda** rifrange la pagina nuova insieme alla pagina: con `FluidTabPages` la pagina
  di prima resta a vista per il fotogramma della consegna, quello in cui la shell porta il fondale nuovo alla barra (M5b,
  vedi [pagine.md](pagine.md)). Fino a M5b, a ogni cambio, due fotogrammi col vetro della pagina vecchia sotto la pagina
  già nuova (Tab S9, 48 cambi su 48). **Il crash della R16**: dalla M5c alla R16, per tutta la dissolvenza, il fondale
  della chrome era la registrazione del contenitore delle pagine (`setTransitionBackdrop`); un vetro **dentro** una
  pagina che rifrange il fondale della chrome (i tasti flottanti di «Materiale» nella galleria) disegnava così la
  registrazione che conteneva lui stesso, un giro chiuso di RenderNode, e il RenderThread finiva lo stack (SIGSEGV, sei
  volte in dieci minuti). Dalla F8.58 `FluidTabPages` non si registra più, e un vetro dentro un fondale che lo contiene
  non lo disegna (`LayerBackdrop.sourceFor`).
- **La barra in alto al cambio di scheda** (F8.50, richiesta M-58 di Pampa Mail): con le schede in `FluidTabPages` dentro
  la radice di un `FluidNavHost` la barra in alto la disegna l'host, ed è quella della scheda scelta: titolo grande,
  titolo agganciato e tasti, anche con tutte le schede vive, dal fotogramma in cui la pagina della scheda compare;
  nel fotogramma della consegna, con ancora sopra la pagina di prima, resta la sua (F8.82: fino ad allora la barra
  cambiava un fotogramma prima della pagina); le schede nascoste non la toccano. Dalla F8.84 anche **il vetro della
  barra** (la striscia sfumata in cima, i tasti) è quello della pagina nuova già nel fotogramma in cui compare: durante la
  consegna l'host guarda già il fondale della scheda che arriva (`FluidTabPagesBar.ReadAhead`), e la pagina, posata e
  trasparente, lo registra. Fino alla F8.84 il fondale (che si registra solo se qualcuno lo guarda) nasceva vuoto proprio
  in quel fotogramma, e tornando alla Posta scorsa la striscia mancava per un fotogramma: le righe nitide fino al bordo,
  poi la striscia. Dalla F8.103 la consegna finisce **dentro** il fotogramma (come il valore di un'animazione) e la barra
  dell'host si compone nello stesso fotogramma in cui la pagina nuova compare, anche dentro la navigazione adattiva: fino
  ad allora la fine della consegna si scriveva dopo la composizione del fotogramma, e sul Tab S9 (Pampa Mail, 4/12)
  tornando dalla Chat alla Posta scorsa il titolo grande «Chat» restava un fotogramma sopra la Posta e, in verticale, la
  Posta compariva con le righe nitide fino in cima, senza la fascia, il campo e l'avatar. Dalla F8.103b anche **il campo
  della barra in alto** (coi suoi vicini, l'avatar di Mail) arriva con la pagina: il campo ha un contenitore del vetro suo,
  che posa vetro e contenuto al suo primo passo d'orologio, cioè dal fotogramma dopo quello in cui nasce; tornando da una
  scheda senza campo (la Chat di Mail, in verticale) nasceva proprio nel fotogramma in cui la pagina compare, e campo e
  avatar arrivavano un fotogramma dopo la pagina e la sua fascia (sull'emulatore di Mail, 2 ritorni su 3 nelle catture).
  Comporlo in anticipo, durante la consegna, non si può: la consegna si decide nella misura, a barra già composta. Così,
  mentre si vede una scheda senza campo, la barra dell'host tiene composto e nascosto il campo dell'ultima scheda viva
  che ne ha uno (`FluidPageBarSource.kept`), se la sua ricerca non è aperta (aperta terrebbe il fuoco e la tastiera, e
  torna a nascere come prima): misurato e non posato, come le schede nascoste, quindi non si disegna, non prende tocchi,
  TalkBack non lo legge e non tiene la finestra; nello stesso posto della composizione, così tornando
  alla scheda il suo contenitore ha già vetro e contenuto e arrivano con la pagina. Una pagina di dettaglio sopra le schede ha la sua finché è in cima. Fino alla F8.50 vinceva
  l'ultima scheda registrata: tornando a una scheda già vista restavano il titolo e i tasti di un'altra (Pampa Mail
  teneva viva solo la Posta per questo, e anche così vedeva un fotogramma col titolo della zona lasciata). Vedi
  [pagine.md](pagine.md), «Le pagine delle schede tenute vive».
  Dalla F8.128 (M-122 di Pampa Mail, sul Samsung S25) lo stesso vale **aprendo e chiudendo una pagina sopra le zone**:
  sul telefono Mail apre la mail come pagina, nello stesso host, e nel fotogramma del push la barra diventa quella della
  mail. Fino ad allora in quel fotogramma il campo, l'avatar e il segno del sync della lista sparivano con la lista ancora
  tutta davanti; il titolo piccolo della lista, che prendeva la misura dei pezzi della mail (tutti i titoli leggevano la
  stessa), trovava posto e affiorava nella barra con la lista scorsa; tornando, il campo della lista nasceva nel
  fotogramma del pop e la barra restava vuota per un fotogramma. Ora ogni pagina in scena ha la sua misura dei pezzi
  della barra, e il campo in alto di ogni pagina resta composto finché la pagina è in scena: quello della pagina che se
  ne va resta posato e sfuma col suo titolo (`FluidBarTitleSwap`, via a due terzi del passaggio), senza prendere tocchi,
  senza farsi leggere da TalkBack e senza tenere la finestra; quello della pagina coperta resta composto e nascosto come
  il campo tenuto delle schede, e tornando ha già vetro e contenuto. Vale per un campo in alto e non aperto (come
  `kept`); un campo in basso o con la ricerca aperta fa come prima. Mail non deve cambiare niente.
  **Resta uno scambio in un fotogramma, tornando**: la barra del modello passa alla lista nel fotogramma del pop, e la
  «‹» della pagina che esce se ne va lì (la lista non ha tasti fuori dal campo, e il piano non ha con chi trasformarla);
  il campo della lista arriva intero nello stesso fotogramma, con il ☰ al posto della «‹», sopra la pagina che esce.
  Non c'è più il fotogramma vuoto; far entrare il campo col suo titolo senza far uscire anche la «‹» col suo lascerebbe
  la barra vuota per ~110 ms, quindi va fatto insieme, nella barra del modello.
- **Premuta, la bolla Liquid diventa lente**: cresce a ×78/56 della cella (circa +39% della larghezza) con le molle della
  goccia (`DropScaleX`, `DropScaleY`, come nella 3.x; dalla F4B.3 alla R16 seguiva la curva della lente, `tabLensScale`,
  che resta alla pillola del pager), e si schiaccia col segno della velocità. Dalla 4.0 (M5) premuta è la **lente
  limpida dell'engine 3**, sopra il vetro di riposo che resta quello nuovo: **senza una sfocatura sua** guarda la barra
  (la riga nascosta dell'engine 3: la pagina col materiale della barra e le icone tinte) e, oltre il bordo della barra,
  la pagina; la piega ai bordi (10 e 12 dp alla pressione piena, `lens` di Kyant), con le frange della dispersione, il
  riflesso del bordo (`Highlight.Default` fino a pieno) e l'ombra interna (8 dp) che salgono con la pressione. La lente
  copre il vetro di riposo a metà pressione (`tabLensClarity`); i glifi riletti a riposo (tinti prima della lente, così
  anche loro si frangiano) le lasciano il posto. Fino a M5 la bolla premuta restava il materiale della barra rifatto da
  sé (smerigliato e velato): la lente piegava una pagina già sfocata sotto un velo, senza frange (l'ottica `Floating`
  non ha la dispersione) e col bordo di riposo. A riposo la bolla campiona la pagina con la ricetta della barra più la
  selezione, com'era.
  Rientro di 0,076 H, altezza circa 0,85 H; sul telefono di R5 M4 la pillola è 219 livelli su una pagina a 238. Il
  colore della scelta usa per l'icona il contrasto del testo (4,5:1 sulla pellicola). Senza fondale resta il disco
  piatto; la bolla Classic tiene la riga nascosta tinta.
- Icone ed etichette prendono il colore dell'app; se nessuno l'ha deciso (`LocalContentColor` di serie), `onSurface`.
  Un'app che fornisce davvero il nero puro è letta come «non deciso».

### La banda, il tondo e la prominente

- **La banda** (`inlineAccessory`, `expandedAccessory`) riceve un `Modifier` da mettere sulla sua radice: porta il vetro,
  l'ombra e il ritaglio. In linea sta fra la scheda e il tondo, aperta sopra la fila, larga quanto lei. Col materiale
  Liquid è il terzo vetro del piano; altrimenti, con tutte e due le bande, viaggia come elemento condiviso (e le due copie
  restano composte per tutta la piega).
- **`standaloneTab` senza ruolo** è un tasto accanto alla bolla, non una zona («Scrivi»): TalkBack lo dice pulsante, la sua
  `key` non va passata come `selectedTabKey`, il nome sta nella `contentDescription` dell'icona. Di serie
  (`FluidStandaloneAnchor.FollowsBar`) segue la barra: aperta sta nel gruppo centrato, ripiegata si stringe accanto alla
  scheda verso `foldAlignment` e passa da 62 a 52 dp.
- **La scheda ripiegata per TalkBack** (4.0, F8.48, richiesta M-61 di Pampa Mail): ripiegata la barra mostra solo l'icona
  della scheda scelta, e l'icona di una scheda è muta (il nome è il `title`). Il titolo resta composto sopra la scheda
  senza disegnarsi: la scheda si legge col suo nome e come scelta, come nella pillola aperta, e il tocco riapre la
  pillola (e chiama `onClick` della scheda, come sempre). Fino alla F8.48 era un nodo che si tocca senza nome, e
  `agent-device` mostrava solo «Scrivi». Con la pillola aperta niente cambia.
- **Sotto un menu o un modale** la barra si toglie dall'albero dell'accessibilità da sola (F8.48, M-56): vedi
  «Il fuoco, il back, la semantica» in [menu-modali.md](menu-modali.md).
- **Il tasto azione fermo** (4.0, F8.39, richiesta M-04 di Pampa Mail): `standaloneTab(key = …, icon = …, anchor =
  FluidStandaloneAnchor.PinnedEnd, onClick = …)`. Il tasto sta al **bordo finale** della barra (a sinistra da destra a
  sinistra), **62 dp** (l'altezza della barra aperta), e **non si muove** quando la barra si ripiega: stesso rettangolo,
  come «Scrivi» nella Mail di iOS 26. Aperta la pillola resta centrata nello spazio che il tasto le lascia (sul telefono
  dove stava); ripiegata la scheda va verso `foldAlignment`, centrata in altezza sul tasto, e la barra resta alta 62 dp:
  il bordo dello scorrimento delle schermate (`FluidTabBarFold`) la tratta da aperta. Con un accessorio il tasto è già
  in fondo alla fila e prende la stessa taglia fissa. Vale solo senza ruolo: `Search` e `Prominent` hanno il loro posto.
  `anchor` sta al terzo posto, come il `badge` di `tab`: si chiama per nome. In galleria: «Barre in basso», capitolo
  «Tasto azione fermo» (`PinnedActionStage`), con il tasto di sempre accanto per il confronto. **Fermo anche senza il
  piano** (F8.73, M-84 di Pampa Mail): con la R17 corta, nel vetro che la barra si fa senza il piano e senza shader
  (Robolectric senza grafica nativa, telefoni senza il vetro nuovo) il tasto saliva di 9 dp ripiegando (837 → 828 px a
  412 × 915 dp). Dalla F8.58 il ramo senza piano è quello di tutte le tab bar, con un vetro per pannello, e il tasto non
  si muove più: `F8p39PinnedActionTest` lo prova col vetro nuovo, con quello di prima, dentro la chrome, nella shell di
  Mail in piccolo e senza shader sull'SDK 34 (le due prove senza shader cadono sulla R17 corta coi numeri di Mail).
- **`FluidTabRole.Prominent`** è una destinazione nel tondo a destra: diametro della barra aperta, solo il glifo, varco di
  0,115 H (circa 7 dp), le proporzioni del telefono in R5 T6; resta a barra ripiegata. Scelta, prende l'accento e TalkBack
  la dice scheda selezionata. Su una tela larga il gruppo di tre schede arriva a 5,23 H e resta centrato.
- **`FluidTabRole.Search`** è la ricerca: con una prominente prende posto fra le destinazioni col suo `title`, senza
  prende il tondo. Con `searchActivation = FluidTabSearchActivation.SearchTabSelection` sceglierla apre `searchBarContent`
  (il modificatore ricevuto va sul campo o su un antenato, perché possa prendere il fuoco) e Indietro torna all'ultima
  destinazione visitata, anche alla prominente. Con `Automatic` il campo lo guida l'app con `searchMode`.
- **Nella forma a elenco i ruoli stanno nelle voci** (F8.37): `FluidTabItem(…, role = FluidTabRole.Search)` (o
  `Prominent`) va nel tondo, e l'overload con `searchActivation` (senza valore di serie) e `searchBarContent` fa il resto,
  come la DSL. Una voce per ruolo: la seconda `Search` o `Prominent` fa cadere la barra. Nel tondo la voce non porta il
  segno e il suo nome per TalkBack è il `label`; il tondo si annuncia come scheda (`Role.Tab`), scelta o no.

### Il materiale

| caso | cosa succede |
|---|---|
| `backdrop` e nessun `tabBarContentModifier` | la barra si fa il vetro da sola (`Floating`, `floatingTint`) e il riempimento diventa trasparente |
| `tabBarContentModifier` | il pannello è dell'app; `FluidFloatingTabBarGlass.blurRadius` è il suo raggio **finale** |
| nessun `backdrop` | capsula piena di `colors.backgroundColor`, ombra di piattaforma, pillola piatta |

`FluidFloatingTabBarGlass(blurRadius, puckColor, puckOpacity = 0,26)`: con il pannello della barra `blurRadius` è il
raggio di **base** (2,5 dp, ×1,8 del ruolo: 4,5 come il pannello); col pannello dell'app è quello finale. Col materiale
nuovo `puckColor` non specificato non lava la bolla; scritto dall'app diventa una pellicola di quel colore.

### Segni, ripiego e movimento ridotto

- **`FluidTabBadge`**: `count = null` è il pallino (`FluidTabBadge.Dot`), un numero diventa «99+» oltre 99, zero o meno
  niente. Lo disegna la barra in tutte le copie (riga nascosta, icona sopra la bolla), all'angolo dell'icona senza
  cambiarne la misura; di serie **solo a barra aperta**, e TalkBack lo dice una volta sul nodo della scheda («Chat,
  novità»). Nella DSL è l'overload `tab(key, title, icon, badge, onClick)`: la firma della 3.0 resta identica.
- **Il pallino è intero** (F8.73, M-85 di Pampa Mail): sporge di 2 dp dall'angolo dell'icona, e sulle schede non scelte lo
  strato con cui la scheda entra (alfa e sfocatura, presente anche a riposo) lo tagliava ai bordi dell'icona: se ne
  vedeva un quarto, coi lati in alto e a destra dritti. Ora lo stesso strato sta sull'icona e sul segno, ognuno nei suoi
  limiti: il pallino resta tondo a riposo, sulla scheda scelta e sulle altre, sotto la bolla che passa, in chiaro e in
  scuro, col vetro nuovo e con quello di prima. Durante la piega (circa 300 ms) entra ed esce con la sua scheda, come
  prima.
- **Anche a pillola ripiegata, se l'app lo chiede** (F8.73, M-86): `FluidTabBadge(…, showsWhenFolded = true)` (di serie
  `false`, come prima). Ripiegata la pillola porta **un pallino sull'icona della scheda ripiegata**, nello stesso angolo
  del segno a barra aperta, qualunque sia la scheda del segno (prima quello della scheda stessa); col colore del segno,
  sempre pallino anche per un numero (il numero si legge riaprendo). TalkBack lo dice sulla scheda ripiegata: la frase del
  segno se è suo («Chat, 3 novità»), altrimenti la frase dell'app (`contentDescription`) o «Novità in un'altra scheda»
  (`FluidLabels.tabBadgeElsewhere`, «New in another tab»). Per Pampa Mail: il segno della Chat quando scrive una persona
  (D-66), gli altri restano di serie. **Perché lì**: in iOS 26 la tab bar ridotta (`tabBarMinimizeBehavior`) mostra solo
  l'icona della scheda scelta; Apple non documenta i segni delle altre schede in quella forma, e un iPhone su cui
  guardarlo non l'abbiamo avuto. L'angolo dell'unica icona rimasta è il posto che il segno ha già a barra aperta, non
  sposta niente e non chiede spazio: la pillola ripiegata è tonda, 48 dp, e il pallino (8 dp, centro 2 dp dentro l'angolo
  dell'icona da 28) ci sta dentro. In galleria: «Pannello laterale e schede» › «Pillola a tre zone», tasti «Ripiega» e
  «Solo aperta».
- **Movimento ridotto**: la piega è un cambio in un fotogramma, la bolla arriva al suo posto senza viaggiare e la pagina
  non la aspetta (l'app riceve la scelta nel fotogramma del tocco); resta il dito che trascina la bolla.

**Trappole.** La connessione va sull'antenato delle pagine. Una pagina che cambia senza passare dall'host e senza cambiare
`selectedTabKey` può lasciare `scrolling` alzato: `settle()`. `FluidTabBarDefaults.ContentInset` (80) non è quello della
tab bar flottante (78). `standaloneTab` senza ruolo chiamato due volte sovrascrive il primo. Ogni scheda vuole una `key`
unica e stabile. Dalla F8.39 (richiesta M-07 di Pampa Mail) le zone della barra aperta, nella DSL e nella forma a elenco,
dicono a TalkBack `Role.Tab` e `selected` sul nodo della zona, come il rail; il tasto accanto resta un pulsante. Il tag
`top_level_<rotta>` ce l'ha solo il rail: un test le cerca dall'etichetta.

**Non usarla quando** c'è un solo livello di navigazione (lista → dettaglio): bastano `onBack` e `FluidScreen`.

### La tab bar che diventa le azioni (F6B.2)

Quando la pagina davanti entra in selezione con le azioni al posto della tab bar (`selection(…)` con
`FluidSelectionBarPlacement.ReplacingTabBar`, la posizione di serie: [toolbar.md](toolbar.md), «La selezione»), **la
pillola delle schede diventa la capsula delle azioni nello stesso vetro**: le schede escono sfocate, le
azioni entrano sfocate e la larghezza cambia in continuo. Il tondo della ricerca o della scheda prominente diventa il
vetro di «Altro» se il preset ha un trabocco (Gallery), oppure confluisce nella capsula (un preset senza trabocco, come
«Solo Elimina»: resta un vetro solo, al centro). «Fine» e il back confermato rifanno il viaggio inverso e la tab bar
torna com'era: la scheda scelta, i segni, la posizione della lista. È la scelta di Alessio del 21 novembre, «un vetro
solo»; dopo i video gli va bene l'attimo di vetro vuoto fra le due facce.

**Le scritte sotto le icone (F8.110, M-119 di Pampa Mail).** Quando c'è posto la capsula delle azioni è alta come la tab
bar (62 dp) e ogni azione dei preset ha la sua scritta sotto l'icona; è lo stesso vetro, alla stessa altezza della pillola
che sostituisce, quindi non sposta niente. Col testo di sistema grande, o se le scritte non ci stanno senza mandare un
tasto in «Altro», restano le sole icone (48 dp), col nome per TalkBack: le scritte cedono prima
delle icone. (Un fumetto col nome alla pressione lunga l'engine non ce l'ha, né prima né ora: la pressione lunga di un
tasto apre il suo menu, se lo ha.) Dettagli in [toolbar.md](toolbar.md), «La selezione».

Dalla F8.58 il piano resta solo alla pillola guidata da un pager: di serie la capsula è **il vetro della riga delle
schede**, che cambia misura e posto, con le schede che escono dentro di lui. Fino alla F8.76 quel vetro spariva ad azioni
arrivate (M-88 di Pampa Mail: le azioni strette al centro, icone nude sopra la lista); ora resta, in chiaro e in scuro,
nella `FluidFloatingTabBar` diretta, in quella di `FluidAdaptiveNavigation` e a barra ripiegata.

```kotlin
val chrome = rememberFluidChromeController()
ProvideFluidChrome(chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = bus) {
  Box(Modifier.fillMaxSize()) {
    FluidScreen(title = "Fotografie", toolbar = {
      if (selecting) selection(state, count, onSelectAll = null, onDone = { selecting = false },
        actions = FluidSelectionActions.gallery(onShare = condividi, onDelete = elimina))
      else selectButton(onClick = { selecting = true })
    }) { … }
    FluidFloatingTabBar(selectedTabKey = route, scrollConnection = scroll,
      backdrop = chrome.activeBackdrop.value ?: fallback, modifier = Modifier.align(Alignment.BottomCenter)) { … }
  }
}
```

**Come funziona.** La pagina pubblica la sua barra in basso al `FluidChromeController` col segno «sostituisce la tab bar»
(il canale di F6B.1, eletto come il fondale: vale la pagina davanti); la tab bar dice che la disegna lei e la pagina
smette di disegnarla (un vetro solo). La tab bar risolve le azioni con il modello della barra in basso (priorità e
larghezza, «Altro» se non ci stanno), usa le parole, le callback, le sorgenti e l'aptica della pagina, e misura le schede
alla loro grandezza naturale anche mentre la capsula cambia misura: la lista continua a riservare lo spazio della tab bar
e non salta. Il cambio dura `FluidMotion.PlaneResizeMillis` (535 ms, il gruppo che cambia larghezza di R4 B2, per
analogia: Apple non ha una clip della selezione) sulla curva `FluidMotion.EaseInOut`; il contenuto usa le curve di
sfocatura e scala di F3.4. Il viaggio inverso percorre le stesse funzioni a ritroso. Durante un gesto indietro non
confermato niente cambia (D1): in un host la sostituzione resta quella della pagina in cima finché il gesto non è
confermato. Col movimento ridotto si salta alla destinazione. Una pagina che chiede il posto senza tasti in basso (il
visore di una foto, F8.105) non ha capsula: la tab bar si ritira e torna (sotto, «Il visore sul telefono copre sempre la
pillola»).

**Rail e barra laterale non si trasformano.** Con `FluidAdaptiveNavigation` sopra i 600 dp nessuno prende la
sostituzione: la barra delle azioni sta nel pannello della lista, larga quanto il pannello (la scelta di Alessio, come in
Notes). Con `FluidListDetailScaffold` il dettaglio non ha una sua barra.

**Trappole.**
- *La tab bar resta e le azioni le stanno sopra*: la tab bar non vede il `FluidChromeController` della pagina. Va
  composta dentro `ProvideFluidChrome`, con la pagina (o è quella di `FluidAdaptiveNavigation`, che ha il suo). Senza, la
  pagina disegna le azioni nella sua barra in basso, sopra la tab bar, come con `AboveTabBar`.
- *Due vetri*: la barra in basso della pagina e la tab bar insieme vogliono dire la stessa cosa (la tab bar non ha preso la
  sostituzione).

La scena della galleria è «Elementi dinamici» → «Posta in arrivo» (`--es gallery.page DynamicElements --es dynamic.scene
selezione-posta`), con la tab bar di `FluidAdaptiveNavigation` su telefono e il rail o la barra laterale su tablet. Le
prove: `FluidFloatingTabBarSelectionTest` (engine: modello, geometria, annullo e conferma, preset, tracce a 120 Hz) e
`FluidTabSelectionHostTest` (sample: la barra al ritorno uguale al pixel all'entrata, badge, scheda e lista conservati,
le azioni nel pannello a 800 e 1400 dp), `F8p76SelectionGlassTest` (sample: il vetro sotto le azioni arrivate, in chiaro
e in scuro, nella tab bar diretta e in quella adattiva, ripiegata, col vetro di prima e sul tablet col rail); le tracce
`selezione-entra`, `selezione-esce`, `selezione-back-confermato` e `selezione-back-annullato` in
`tools/glassbench/traces/f6b/`.

## Telefono e tablet: la navigazione adattiva

`FluidAdaptiveNavigation` dispone le stesse `FluidTabItem` secondo la larghezza che riceve (le soglie di
`FluidPaneDefaults`): **sotto 600 dp** la tab bar flottante, **da 600 a 999 dp** il rail, **da 1000 dp** la tab bar
**in alto**, flottante e centrata, col tasto che la **apre in una barra laterale**. Con `FluidAdaptiveNavigationOptions(sidebar = …)` (F8.81) da 600 dp c'è
invece **la barra laterale con le sezioni dell'app**, aperta o ripiegata in icone (sezione «La barra laterale con le
sezioni»). La rotta e le azioni sono dell'app;
la scelta del pannello si salva con l'Activity e ritorna quando la finestra si riallarga.

**Sotto i 600 dp la pillola si rimpicciolisce scorrendo** (F8.45, richiesta E-27 di Pampa Archive), come la barra a DSL
con `rememberFluidFloatingTabBarScrollConnection()` e come la tab bar di iOS 26 col «minimize on scroll». Lo scorrimento
della pagina attiva arriva da sé alla pillola: le pagine di `FluidScreen` (e ogni lista dentro `content`) non collegano
niente. Stesse regole e stessi tempi della barra a DSL (sezione «Quando si ripiega»): si rimpicciolisce dopo **50 dp**
scorsi in giù, torna grande dopo **8 dp** in su o tirando in cima (e, dalla F8.77, quando la lista davanti torna in cima
anche con un salto), un cambio di scheda la riapre, e col campo della
ricerca aperto nel tondo resta aperta. `tabBarInlineBehavior` (in tutte le firme) lo sceglie: di serie
`FluidFloatingTabBarInlineBehavior.OnScrollDown`, `Never` la tiene sempre grande, com'era prima della F8.45. Sopra i
600 dp (rail, tab bar in alto, barra laterale) lo scorrimento non tocca la navigazione; tornando sotto i 600 dp la
pillola riparte grande. Prima la connessione c'era ma nessuna pagina la portava, e la pillola restava sempre grande.

```kotlin
// La pillola che resta grande, come prima della F8.45.
FluidAdaptiveNavigation(destinations, route, { route = it.route },
  tabBarInlineBehavior = FluidFloatingTabBarInlineBehavior.Never) { insets -> Pages(route, insets) }
```

```kotlin
Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
  FluidAdaptiveNavigation(destinations, route, { route = it.route }) { insets ->
    Box(Modifier.fillMaxSize()) {
      Canvas(Modifier.fillMaxSize().fluidBackgroundExtension()) { drawRect(Brush.linearGradient(colors)) }
      Column(Modifier.align(Alignment.BottomStart).padding(insets).padding(36.dp)) { Text(title) }
    }
  }
}
```

### Azione primaria e rail sugli schermi larghi (F8.51)

`FluidAdaptiveNavigationOptions` permette di dare un posto a «Scrivi» in ogni forma. La pillola usa il
tondo di `standaloneTab` con `FluidStandaloneAnchor.PinnedEnd`: il tasto resta al bordo finale, alla stessa
altezza e con la stessa misura mentre le schede si ripiegano. Nel rail è l'intestazione sopra le schede.
Se si usa la forma larga di serie, il tasto sta in testa alla barra in alto e alla barra laterale.

```kotlin
FluidAdaptiveNavigation(
  items = destinations,
  selectedRoute = route,
  onSelect = { route = it.route },
  options = FluidAdaptiveNavigationOptions(
    keepRailOnWideScreens = true,
    primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit, onClick = openComposer),
  ),
) { insets -> Pages(route, insets) }
```

Con `keepRailOnWideScreens = true` il rail compare a 600 dp e resta anche oltre i 1000 dp, con lo
stesso sfondo e gli stessi spazi della navigazione adattiva. Le firme senza opzioni continuano a usare
le forme di serie. Se si passa un'azione primaria insieme a una voce di ricerca o prominente, sul
telefono quelle destinazioni stanno fra le schede e il tondo spetta all'azione. Con
`SearchTabSelection` il campo compare in cima alla pagina anche lì.

In galleria, «Elementi nuovi» → «Navigazione della posta» → «Posta con Scrivi». Scorri l'elenco sul
telefono e prova «Cartelle archiviate» col testo di sistema al 200% su uno schermo largo.

### La barra laterale con le sezioni: «Posta su tablet» (F8.81)

La richiesta M-97 di Pampa Mail, con la scelta D-84 di Alessio sulle riprese di Mail F3.5 (le cartelle come pannello ☰
accanto al rail, o come colonna fissa: scartate tutte e due, «così sono troppe sidebar»). Sul tablet **una barra sola**,
come Gmail: dentro, in alto, l'azione primaria («Scrivi») e le zone dell'app (Posta · Raccolte · Chat, coi pallini);
sotto, le sezioni che l'app dichiara (le cartelle, «Tutte le caselle», le caselle coi loro colori), in gruppi con
l'intestazione. Prende il posto del rail **e** del pannello ☰ (`FluidDrawer`) o della colonna (`FluidSidebar`).

**Due stati, e decide l'app.** Senza niente di aperto la barra è **aperta**, con icone e nomi, accanto alla lista larga.
Quando si apre una mail la barra **si ripiega in icone**, come un rail, e la lista e la mail stanno affiancate. Il
passaggio è un movimento solo: il vetro, il bordo della lista e quello della mail si muovono insieme, con la stessa molla.
Ripiegata, il ☰ in cima la **apre a mano sopra la pagina** (velata, la pagina non si sposta): si richiude da sola dopo
una scelta (una cartella, una zona, «Scrivi»), toccando fuori, con Indietro, con Esc o con l'azione «chiudi» di TalkBack.
Aperta accanto alla pagina, il ☰ la ripiega a mano; torna come la vuole l'app al prossimo cambio.

```kotlin
// La ricetta «Posta su tablet» (la scena della galleria, F8p81Scenes.kt; per Pampa Mail, F3.5b).
var zona by rememberSaveable { mutableStateOf("posta") }
var cartella by rememberSaveable { mutableStateOf("tutte") }
var aperta by rememberSaveable { mutableStateOf<String?>(null) }  // la mail aperta accanto alla lista

FluidAdaptiveNavigation(
  items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum, badge = FluidTabBadge.Dot),
  ),
  selectedRoute = zona,
  onSelect = { zona = it.route; aperta = null },
  options = FluidAdaptiveNavigationOptions(
    primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) { scrivi() },
    sidebar = FluidNavigationSidebar(
      groups = listOf(
        FluidSidebarGroup("Tutte le caselle", listOf(FluidSidebarItem("tutte", "Posta in arrivo", FluidIcons.Inbox, detail = "12"))),
        FluidSidebarGroup("Lavoro", color = arancio, items = listOf(
          FluidSidebarItem("lavoro", "Posta in arrivo", FluidIcons.Inbox, tint = arancio, detail = "8"),
          FluidSidebarItem("lavoro-inviata", "Inviata", FluidIcons.Send, tint = arancio),
        )),
      ),
      selectedKey = cartella,
      onSelect = { cartella = it.key; aperta = null },
      collapsed = aperta != null,          // la scelta di Alessio: una mail aperta ripiega la barra
      title = "Cartelle",                  // il nome per TalkBack della barra aperta a mano
      ambient = FluidAmbient(FluidHeroTone.Primary),  // facoltativo: un fondale solo, sotto la barra e le pagine
    ),
  ),
) { _ ->
  FluidListDetailScaffold(
    ambient = null,                        // il fondale è già quello della finestra
    showDetail = aperta != null,           // lista larga senza mail, lista + mail con la mail
    sizes = FluidListDetailSizes(listMin = 320.dp)
      .withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = FluidPaneSizes().rail),
    list = { dueColonne -> Posta(cartella, toccata = { aperta = it }, apreComePagina = !dueColonne) },
    detail = { Mail(ultimaAperta, chiudi = { aperta = null }) },  // resta composta mentre esce
  )
}
```

- **Le soglie** (`FluidNavigationSidebarDefaults`). Sotto i **600 dp** non cambia niente: la pillola della 3.x, col suo
  tocco, il trascinamento e la piega. Da **600 dp** la barra prende il posto del rail e della tab bar in alto, a ogni
  larghezza (vince su `keepRailOnWideScreens`). Da **840 dp** (la classe «expanded» di Material e la soglia dei due
  pannelli di Pampa Mail) può stare aperta accanto alla pagina; sotto è sempre ripiegata, e si apre a mano sopra la
  pagina: una barra aperta da 304 dp lascerebbe alla lista meno di un telefono. Sul Tab S9 in orizzontale (1205 dp) è
  aperta di serie; in verticale (753 dp) è ripiegata di serie.
- **Le misure.** Ripiegata è il rail: 84 dp di vetro e 112 di colonna, così un'app che passa dal rail alla barra non vede
  muoversi niente. Aperta è la barra laterale: 280 dp di vetro, 304 di colonna. Le righe sono bersagli da 48 dp.
- **Il movimento.** La molla è quella del pannello e delle pagine (`FluidMotion.DrawerTravel`: criticamente smorzata,
  risposta 0,34 s, nessun rimbalzo). La larghezza del vetro si legge in layout a ogni fotogramma (niente ricomposizioni):
  **il vetro segue la forma in ogni fotogramma** per costruzione. Il contenuto è misurato sempre alla larghezza della barra
  aperta, così i nomi non vanno a capo di nuovo durante la corsa: le icone stanno ferme al centro del vetro ripiegato e i
  nomi entrano scoperti dal vetro, dal 40% della corsa (nessun nome si legge tagliato a metà), come il rail largo di
  Material 3 Expressive. Il velo della zona scelta va dalla pastiglia attorno all'icona a tutta la riga.
- **La lista non salta.** `FluidListDetailScaffold(ambient, showDetail, …)` (F8.81) va dalla lista larga alla lista
  accanto al messaggio con la stessa molla, partita nello stesso fotogramma (l'app cambia `collapsed` e `showDetail`
  insieme): il bordo della lista è sempre quello della colonna, il messaggio comincia dove la lista finisce in ogni
  fotogramma ed entra della sua misura d'arrivo (non va a capo a ogni passo), e uno o due pannelli si decidono sulla
  larghezza d'arrivo, quindi a metà corsa la lista non passa mai dalla pagina del telefono. La lista è sempre la stessa
  (si sposta, non si rifà): lo scorrimento resta.
- **Un fondale solo** (M-96 cade). Col fondale della finestra (`FluidNavigationSidebar.ambient`) la barra sta dentro lo
  stesso fondale della pagina: il vetro rifrange il fondale che continua sotto di lui, e dentro `FluidAmbientSurface` e
  `FluidListDetailScaffold` non ne dipingono un secondo (le `FluidScreen` lo lasciano vedere). Senza (`null`), sotto la
  barra c'è lo sfondo del tema, come sotto il rail.
- **Il vetro.** Un vetro solo, `Floating` con la pellicola `GlassDefaults.floatingTint()`, come il rail e la barra
  laterale; grande (scurisce in continuo, `rememberGlassInk(large = true)`). **Niente vetro sopra vetro**: «Scrivi» è una
  capsula tinta (`primaryContainer`), la scelta un velo dell'inchiostro (zone) o dell'accento (sezioni). Il nome della
  sezione scelta è **l'inchiostro delle altre righe** (F8.104, M-108 di Pampa Mail), in SemiBold, letto sulla riga
  peggiore che il vetro permette (`sidebarRowSelectedInk`): il velo dell'accento al 14% sopra il grigio su cui
  l'inchiostro del tema fa esattamente i 4,5:1 promessi dal soffitto e dal pavimento del vetro (`#6F6F6F` sullo scuro,
  `#7C7C7C` sul chiaro). Sullo scuro va quindi un poco oltre l'inchiostro del tema, fino al bianco pieno col Verde e
  l'Arancio. L'accento resta sulla piastrella dell'icona e sul velo. Dalla R7-C3 alla F8.104 era l'accento portato a
  4,5:1 sul grigio di una pagina scura (Iris in scuro `#A7A9EB`): sopra una pagina bianca faceva 2,4:1; prima della R7
  l'accento tal quale (il Verde e l'Arancio in chiaro a 1,8:1). La luce del contenuto che la barra raccoglie (il 12% del
  colore medio dello sfondo) sul lato scuro non supera la luma del soffitto (`sidebarContentLightColor`): sopra il
  bianco portava il corpo da `#66666A` a `#78787C`, e il testo chiaro del tema a 3,9:1. La sorgente del
  fondale è quella che la navigazione ha già: nessuna sorgente in più. Aperta a mano rifrange la pagina cruda, non il
  velo, come il pannello ☰.
- **Testo grande.** Dal 130% i nomi vanno **a capo a parola intera**, fino a tre righe (le intestazioni senza limite),
  come le voci di `FluidSidebarRow` (F8.79); se la parola più lunga non sta, il testo si rimpicciolisce quanto basta, mai
  sotto il 100%. Le righe crescono e la barra scorre (il ☰ e «Scrivi» restano fermi in cima).
- **Quando la barra scorre** (F8.109, M-114 di Pampa Mail): sul telefono in orizzontale, o col testo grande, zone e
  sezioni non ci stanno. Prima niente diceva che sotto c'era altro, e la cartella scelta poteva restare sotto il bordo.
  Ora, come le liste di iOS, **una barretta sottile sul bordo di fine** (3 dp, l'inchiostro del vetro a un terzo, lunga
  quanto la parte che si vede) **compare quando la persona apre la barra col ☰ e mentre si scorre**, e se ne va da sola
  un secondo dopo l'ultimo movimento (il `flashScrollIndicators` di UIKit). Se tutto ci sta non compare; col movimento
  ridotto compare e se ne va senza dissolvenza. E **la sezione scelta si porta in vista** quando la barra si apre e quando
  la scelta cambia (una sezione già in vista non sposta niente). L'inchiostro della riga scelta resta quello della F8.104.
  **Il bordo della lista.** Se sotto ci sono altre voci, la parte della riga che esce dal basso sfuma nel vetro.
  In alto accade lo stesso solo quando si può risalire. La fascia segue il bordo visibile della lista, fino a
  16 dp e al massimo un quarto della sua altezza per lato. Si accorcia con i pixel che restano da scorrere e scompare al
  rispettivo estremo, anche col movimento ridotto. Il ☰, «Scrivi» e la barretta restano fuori dalla sfumatura.
  La prova sui pixel di «Cestino» è `SidebarEdgesTest` (sample), anche mentre la barra si riapre.
  **Solo con uno scorrimento vero** (M-148 di Pampa Mail, R37): la barra che si riapre da sola (l'app rimette
  `collapsed = false` chiudendo una mail accanto alla lista, o la finestra la vuole aperta) non fa il lampo d'apertura, e
  lo scorrimento che l'engine fa da sé per portare in vista la sezione scelta non accende la barretta. Fino alla R37, sul
  Tab S9, dopo ogni chiusura di una mail la barretta restava ~1,3 s sul bordo destro della barra senza che nessuno
  scorresse (il lampo: un secondo, più la dissolvenza). Il lampo resta quando l'apre la persona (il ☰, anche sopra la
  pagina); uno scorrimento col dito, la rotella o TalkBack la mostra come prima. L'app non scrive niente. Il ☰ toccato
  mentre la barra si sta ancora ripiegando la riapre **senza** lampo, e non lascia la richiesta in sospeso: fino alla
  revisione della R37 restava accesa e il lampo scattava alla prossima apertura fatta dall'app (una mail chiusa).
- **TalkBack.** Le zone sono **schede** (ruolo `Tab`, scelta, il segno detto come nel rail), anche ripiegate (il nome c'è,
  e il riquadro non esce dal vetro). Le sezioni sono **elementi di un elenco** (quante sono e la posizione di ognuna,
  scelta o no), le intestazioni sono **titoli**. Il ☰ si chiama «Barra laterale» e dice lo stato, **«Aperta»** o
  **«Ripiegata»**, con le azioni «espandi» e «comprimi». Aperta a mano, la barra annuncia il suo titolo, ha l'azione
  «chiudi», e tutto il resto sparisce per TalkBack, discendenti compresi (F8.87b: prima spariva solo il riquadro della
  pagina, e le sue righe restavano raggiungibili).
- **Tastiera e mouse.** Il modello che l'engine ha già: le righe si raggiungono col Tab e hanno l'anello del fuoco, col
  mouse si accendono a metà (`fluidRowPressable`, il velo delle zone), Esc richiude la barra aperta a mano. L'engine non
  ha un modello delle scorciatoie (⌃⌘S di iPadOS): non c'è.
- **Riduci movimento**: i due stati cambiano in un fotogramma, la lista e il messaggio con loro.
- **Il rail resta** per le app che non dichiarano `sidebar`: nessuna rottura. `options.railInset(maxWidth)` con la barra
  dà la colonna ripiegata (112 dp); con la barra le cartelle non hanno più bisogno del pannello.
- **Dentro un host delle pagine** (F8.87, M-100 di Pampa Mail). Se la navigazione sta nella pagina di un `FluidNavHost`
  (il guscio di Mail: un host solo, con la pagina delle zone e sopra di lei la mail aperta come pagina in verticale), la
  barra in alto di una pagina a **una colonna** (una zona, la lista senza dettaglio accanto) la disegna l'host, sopra la
  pagina intera. Dalla F8.87 **la barra dell'host comincia dopo la colonna** (ripiegata, aperta accanto alla pagina, e
  durante il movimento fotogramma per fotogramma): il vetro della fascia, «Torna all'inizio», i tasti, la barra in basso
  e il campo della ricerca stanno sopra la pagina, il titolo agganciato si centra sulla pagina, il titolo grande resta
  dov'è. Con la barra **aperta a mano** sopra la pagina, la barra dell'host è **tagliata dove la barra laterale copre**,
  nel disegno e nei tocchi: dalla F8.93 (M-104) con **la forma del suo vetro**, quindi sopra il vetro (barra di stato e
  margine) e nei 12 dp alla sua destra la barra c'è, con la sua fascia; prima il taglio era una striscia alta quanto la
  barra fino a 304 dp, e lì una riga della lista scorsa si vedeva nitida. Prima della F8.87 la fascia «Torna all'inizio» passava sopra la metà alta del ☰ e ne prendeva il
  tocco. Una pagina che copre la navigazione (la mail come pagina) ha la barra a finestra intera; mentre arriva, il bordo
  della barra passa dall'una all'altra col peso dello sfondo della barra. L'app non scrive niente. Sotto i 600 dp (la
  pillola) niente cambia.
- **Indietro con la barra aperta a mano** (F8.87, M-101). Il gestore della barra aperta a mano **c'è solo mentre è
  aperta** (la regola dei gestori della 3.0.6, come `FluidDrawer` e i modali): si apre dopo i gestori che l'app ha già
  composti (il «chiudi la mail accanto» di Mail) e Indietro richiude **prima la sola barra**, poi la mail. Un gestore che
  l'app compone dopo l'apertura (una ricerca che si apre) è l'ultimo, e vince lui, come sempre.
- **I controlli della barra della lista restano nella lista** (F8.87, M-102). Mentre la lista si stringe, i controlli
  della sua barra (il campo della ricerca, l'avatar, i tasti) stanno nel pannello della lista in ogni fotogramma, e la
  freccia della mail non ci passa sopra. Col vetro nuovo il piano li porta col riquadro senza viaggio (D R5); col vetro di
  prima (un driver che rifiuta gli shader, il ripiego) il campo della ricerca faceva il viaggio da sé, e il viaggio da
  334 ms ripartiva a ogni fotogramma: restava indietro di centinaia di dp, usciva dalla lista («Cer‹ la posta») e arrivava
  dopo il passaggio. Ora segue subito la barra che cambia larghezza e viaggia solo quando cambia la barra (un tasto che
  arriva, il campo che si apre), anche a metà passaggio.
- **La barra in alto nel passaggio lista ↔ mail** (M-147 di Pampa Mail, R37, riprese sul Tab S9). Ogni pezzo delle due
  barre (il campo, l'avatar e il segno del sync della lista; la «‹» e i tasti della mail) sta col suo vetro e col suo
  contenuto in ogni fotogramma, una «‹» sola, mai un vetro vuoto né un pezzo sopra un altro; col movimento ridotto la
  barra finale c'è dal primo fotogramma. Fino alla R37, per 1–3 fotogrammi: (1) **l'avatar rifatto**: quando la lista
  cambia larghezza di molto in un passo (col movimento ridotto, o con un fotogramma lungo dell'apertura) l'avatar fissato
  in fondo si spostava di centinaia di dp, e il modello della barra lo trattava come un tasto che se ne va e uno che
  nasce; per un fotogramma il nuovo non c'era e il vetro del vecchio restava al posto di prima, accanto alla «‹» della
  mail (la «‹» doppia, il cerchio vuoto), o dentro la fine del campo chiudendo. Ora la distanza si misura dal bordo a cui
  l'elemento è ancorato, nella barra di ogni stato ([toolbar.md](toolbar.md), «Che cosa fa da sola»). (2) **La barra che
  nasce**: una barra nuova in vista (la mail che passa da «caricamento» a «caricata», o la mail che entra in un colpo col
  movimento ridotto) non aveva né vetro né contenuto nel suo primo fotogramma: ora, dentro i pannelli di
  `FluidListDetailScaffold`, ogni pezzo nasce col suo vetro ([piano-flottante.md](piano-flottante.md), «La nascita col
  vetro»). (3) **Il disco del sync**: il vetro tinto di
  `FluidSyncIndicator` dentro il segno del sync era un secondo pezzo del piano accanto a quello del segno, con un viaggio
  suo (chiudendo, un disco vuoto fra campo e avatar): ora è annidato nel vetro del suo elemento. Quello che resta all'app,
  la mail che cambia `FluidScreen` quando ha caricato, è in [schermata.md](schermata.md) («Elenco + dettaglio»).
- **Il titolo grande c'è in ogni fotogramma** (F8.93). Mentre la lista cambia larghezza il titolo («Posta in arrivo») si
  muove con lei, fermo sul suo margine, col vetro nuovo e con quello di prima. Prima, finché la lista era più larga della
  misura di lettura (oltre 800 dp il margine cresce con lei), il titolo **spariva** per qualche fotogramma e alla fine
  lampeggiava: a riposo il titolo grande lo disegna la copia della barra ([schermata.md](schermata.md), «Il titolo»), e lo
  stato delle sue ancore si rifaceva a ogni cambio del margine, cioè a ogni fotogramma; la copia della barra (stato nuovo,
  non misurato) e quella della lista (stato vecchio) restavano spente tutte e due. Ora il margine si aggiorna senza rifare
  lo stato. È in `FluidScreen`, quindi vale per ogni schermata che cambia larghezza; l'app non scrive niente e il
  movimento è quello di F8.81.
- **Aperta a mano, tutto il resto è sotto il velo** (F8.87b, come su iPadOS). Mentre la barra è aperta a mano sopra la
  pagina, quello che non è la barra laterale è un modale sotto il velo, **compresa la barra dell'host** (il campo della
  ricerca e l'avatar di Mail, che stavano sopra il velo) e il campo della ricerca in cima alla pagina (F8.37):
  - **si vede velato**: lo stesso velo della pagina (`GlassPaintedScrim`, 12% chiaro, 20% scuro), nella stessa proporzione
    della corsa, quindi in un passo con «Riduci movimento». Sulla barra dell'host il velo sta **solo sui pixel che lei
    disegna**: dove è trasparente si vede la pagina, già velata, e il velo non si somma. Si disegna nel layer della barra,
    dopo di lei: nessuna sorgente di vetro cambia, e niente vetro sopra vetro;
  - **un tocco ovunque fuori dalla barra laterale la richiude** e non arriva al controllo sotto (il campo non si apre,
    l'avatar non risponde);
  - **TalkBack legge solo la barra laterale**, come sotto un modale dell'engine: la pagina, la barra dell'host e il campo
    spariscono coi discendenti finché è aperta, e tornano quando si richiude.
  **Un tocco dentro la barra laterale non la chiude mai**: il vetro trattiene i suoi tocchi. Prima un tocco sul vetro vuoto
  (accanto al ☰, fra «Scrivi» e le zone, sul bordo in basso) non trovava nessuno e arrivava al velo, che la richiudeva;
  sotto le righe no (lo prendeva già lo scorrimento). L'app non scrive niente. Sotto i 600 dp niente cambia.

In galleria, «Elementi nuovi» → «Posta su tablet» (`--es novita.scene posta-su-tablet`): sul tablet in orizzontale apri
un messaggio, chiudilo con Indietro, prova il ☰ da ripiegata; sul telefono resta la pillola.

### La barra di sistema, la pillola in cima e il registro della radice (F8.77)

Tre richieste di Pampa Mail (M-89, M-90, M-91, dal suo F3.2), per una navigazione adattiva che fa da guscio dell'app.

- **La barra di navigazione del sistema** (M-89). La pillola e il rail stanno **sopra** la barra dei gesti o dei tre
  tasti, come `FluidBottomBar` (`navigationBarsPadding()`); la pagina resta **a finestra intera** e ci scorre sotto. La
  pagina conta la barra da sé, come conta la barra di stato: `FluidScreen` lo fa già, e l'ultima riga resta sopra la
  pillola. Lo spazio in fondo che `content` riceve (`insets.calculateBottomPadding()`) è quello della pillola **sopra** la
  barra di sistema, la barra esclusa: lo stesso numero di prima, quello che va in `ProvideFluidChrome(bottomInset = …)`.
  Un contenuto che non è una `FluidScreen` aggiunge la barra da sé (`navigationBarsPadding()`). Un'app che toglie ancora
  la barra al contenitore (`Modifier.navigationBarsPadding()`, la regola di prima) ha la pillola **allo stesso posto**: la
  parte già consumata da un antenato non si conta due volte; solo il contenuto, lì, si ferma sopra la barra. **La barra
  di sistema ai lati** (tre tasti col telefono in orizzontale): la pillola la conta ai due fianchi; dalla R7-C3 il rail e
  la barra laterale con le sezioni stanno **dopo** quella sul fianco d'inizio (a destra in una lingua da destra a
  sinistra), la pagina comincia dopo di loro e dei tasti, la barra dell'host si ritaglia dallo stesso bordo, e
  `FluidDrawer` con uno `startInset` parte dopo il rail spostato. Anche qui la parte già consumata da un antenato non si
  conta due volte. Fino alla R7 il rail e il ☰ finivano sotto i tasti (36 dp del vetro e 18 dp del ☰ con 48 dp di
  tasti). I tasti sul fianco opposto e i ritagli dello schermo restano dell'app, sul contenitore. La tab bar in alto e
  la barra laterale degli schermi da 1000 dp non sono cambiate.
- **In cima la pillola è aperta** (M-90). Quando la lista della `FluidScreen` davanti torna in cima, **comunque ci
  arrivi**, la pillola ripiegata si riapre, come la tab bar di iOS col «minimize on scroll». Prima la riapriva solo lo
  scorrimento annidato (il dito che risale o tira giù in cima): un salto programmato (`scrollToItem(0)`, il secondo tocco
  sulla scheda, «3 nuove in alto») o lo scatto del titolo grande che riporta la lista in cima la lasciavano ripiegata. Non
  serve niente: lo dice la `FluidScreen` al registro della navigazione (`FluidChromeController.revealBottomBar()`, lo
  stesso segnale che riporta su la barra in basso). Con `OnScrollUp` e `Never`, e con la ricerca aperta nel tondo
  (`locked`), non cambia niente. Una lista che non è di una `FluidScreen` non lo dice: lì vale ancora lo scorrimento.
- **Il registro della chrome si vede da fuori** (M-91). Le pagine dentro la navigazione continuano a registrarsi nel
  registro suo, dove la pillola trova la capsula della selezione. In più la navigazione **si registra in quello di fuori**
  (`LocalFluidChromeController`, di solito quello della radice dell'app con `ProvideFluidChrome`) come una pagina, col
  fondale di tutto il suo contenuto. Così un modale o un avviso montato alla radice con
  `FluidGlassModalHost(state, backdrop = rootController.activeBackdrop.value ?: riserva)` **sopra una destinazione
  rifrange lei**, non il fondale di riserva; una pagina di dettaglio sopra (un `FluidScreen` registrato dopo, davanti) vince
  l'elezione come prima, e chiusa torna la destinazione. È davanti quando la sua pagina è davanti (`LocalFluidRouteFront`,
  per esempio la rotta di un `FluidNavHost`). Dentro una `FluidScreen` che serve già lo stesso registro non si registra.
- **La barra laterale dietro un foglio (R39 · E-177).** Il fondale che la navigazione offre al registro esterno
  include il rail o la barra laterale, anche con le sezioni. Il vetro della barra continua a leggere la pagina.
  Un foglio che sfoca lo sfondo sfoca anche la barra. Un `FluidGlassSheet` che scurisce soltanto applica lo stesso
  velo a entrambi. La pillola del telefono e la barra in alto conservano il fondale di prima.

Le prova `F8p77MailNavigationTest` (sample): la pillola sale di quanto è alta la barra (24 e 48 dp) e la pagina resta a
finestra intera; con la barra già tolta al contenitore sale di 24, non di 48; un `scrollToItem(0)` riapre la pillola e il
dito la ripiega ancora; il registro della radice vede la navigazione, poi la pagina sopra, poi di nuovo la navigazione.

### Il visore a tutto schermo sul tablet (F8.57)

Da 600 dp in su **un visore dei file davanti copre tutta la navigazione** (la richiesta E-33 di Pampa Archive): il rail,
la tab bar in alto, la barra laterale (con l'azione primaria di F8.51 e il campo della ricerca in cima alla pagina) restano
dove sono, ferme e della loro misura, e `FluidFileViewer` (anche quello che apre `FluidFileBrowser`) ci passa sopra. È
Quick Look su iPad: il file aperto da File cresce dalla miniatura fino a riempire lo schermo e copre la barra laterale,
che non scivola via; chiudendolo il file torna nella miniatura e la barra si scopre, ferma dov'era. **Sotto i 600 dp** il
visore non si allarga oltre la pagina: copre la pillola, sempre (F8.105, sotto). Con i tasti in basso la capsula del
visore prende il posto della pillola, come prima; senza (la foto, il file sconosciuto) la pillola si ritira.

### Il visore sul telefono copre sempre la pillola (F8.105)

Sotto i 600 dp un `FluidFileViewer` davanti **toglie la pillola**, qualunque file mostri (la richiesta E-78 di Pampa
Archive): come in Foto di iOS, aprire una foto toglie la barra delle schede. Fino alla F8.105 la toglieva solo un visore
con dei tasti in basso (PDF, testo, griglia, media, archivi…), perché il suo posto lo chiedeva solo la capsula (F6B.2): la
foto e il file sconosciuto non hanno tasti in basso, e la pillola restava sopra la parte bassa dell'immagine, visibile,
toccabile e letta da TalkBack. Ora la regola è una sola, per tutti i visori:

- **Con i tasti in basso** la pillola diventa la capsula del visore (F6B.2), come prima.
- **Senza tasti in basso** al posto della pillola non c'è niente: si ritira come le barre del visore al tocco (in 200 ms,
  scivolando in giù sfocata) e torna allo stesso modo in 350 ms quando il visore se ne va. Ritirata non si posa: TalkBack
  non la trova e il dito arriva al file. Già mentre va via non si legge e non si tocca.
- **Sfogliando** da un file coi tasti a uno senza (un PDF e una foto nello stesso visore) la capsula si ritira com'è, senza
  tornare pillola; al contrario la capsula esce dal ritiro già fatta.
- Il tocco che nasconde e rimostra i comandi del visore non riporta la pillola. Durante un gesto indietro non confermato
  la pillola resta via (D1); confermato, o chiuso il visore col tasto, col dito in giù o col pizzico, torna al suo posto,
  con la stessa scheda. Col movimento ridotto salta.
- Vale per ogni tab bar che prende la capsula del visore (F6B.2): la pillola di `FluidAdaptiveNavigation` e una
  `FluidFloatingTabBar` composta dentro `ProvideFluidChrome`. Le forme larghe restano come con F8.57. Lo spazio che la
  pillola riserva alla pagina (`insets.bottom`) non cambia, così sotto niente salta.

Come è fatto: il visore chiede sempre il posto della tab bar (`FluidBottomReplacement.replacesTabBar`); la tab bar, se la
dichiarazione eletta non ha tasti in basso, invece della capsula mette un velo che la ritira (`fluidToolbarMinimizeLayer`,
lo stesso delle barre del visore). Prova: `F8p105PhoneViewerPillTest` (sample).

Fase per fase, in una rotta di `FluidNavHost` (`fluidFileViewerRoute`):

1. **Entrata.** Il file cresce dalla miniatura, con lo zoom di sempre, **fino al bordo vero dello schermo**: la sua pagina è
   grande quanto la navigazione, oltre il bordo dell'host, e si disegna in uno strato sopra la navigazione. La sagoma
   copre la barra laterale (o il rail, o la capsula in alto) man mano che si allarga. Niente sotto cambia posto né misura:
   la griglia e la miniatura restano ferme.
2. **A visore fermo** la navigazione è coperta del tutto e non si compone: TalkBack non la trova e il dito arriva al
   visore, anche sopra la colonna (il tasto Indietro del visore sta lì). Le barre del visore stanno nel visore, dalla cima
   della finestra.
3. **Uscita** (la X, Indietro, il dito in giù, l'indietro predittivo). Il file rientra nella sua miniatura, che non si è
   mai mossa, e la navigazione c'è di nuovo sotto di lui, intera, e si scopre man mano: nessun salto di larghezza, né al
   primo fotogramma né all'ultimo. Un gesto annullato la ricopre.

```kotlin
// Di serie non serve niente. Per lasciare la navigazione accanto ai visori, come prima della F8.57:
FluidAdaptiveNavigation(items, route, { route = it.route },
  options = FluidAdaptiveNavigationOptions(fullScreenFileViewers = false)) { insets -> Pages(route, insets) }

// Una pagina dell'app che vuole tutto lo schermo (un lettore, una mappa), anche con i visori spenti:
composable("lettore") {
  FluidAdaptiveNavigationFullScreen { Reader() }
}
```

- **Rotazione e ricreazione**: la pagina ritrova subito la navigazione intera; passando sotto i 600 dp vale la forma del
  telefono, tornando larghi il visore copre di nuovo.
- **Indietro**: l'ordine non cambia. Con un visore aperto dalla pagina della ricerca, Indietro chiude prima il visore e
  poi la ricerca (prima della F8.57 il campo passava davanti al visore).
- **Dove non vale**: nel foglio del visore (F8.27, sta già davanti a tutto), nei due pannelli di `FluidListDetailScaffold`
  (un pannello non è lo schermo), in una scheda nascosta di `FluidTabPages`, in un host di pagine dentro la pagina di un
  altro host. Con `FluidNavHost(pageColor = …)` diverso dallo sfondo del tema, durante lo zoom la colonna sotto la barra
  resta del colore del tema (la pagina che copre ha il suo fondo).
- **Come è fatto**: la pagina che copre ha il riquadro della navigazione (`FluidPageHostState.pageRect`), lo zoom
  dell'host arriva a quel riquadro, e la pagina (con l'immagine che viaggia dalla miniatura) si registra in uno strato che
  `FluidAdaptiveNavigation` disegna dopo le sue barre. I tocchi e TalkBack la trovano al suo posto nel contenuto: mentre
  copre, l'host non ritaglia ai suoi bordi.

### La ricerca nella navigazione adattiva (F8.37)

Una voce con `role = FluidTabRole.Search` e l'overload con `searchActivation` e `searchBarContent` danno la ricerca in
ogni forma, con **un campo solo scritto una volta** (la domanda 1 di Pampa Archive: prima l'app doveva montare a mano la
barra a DSL sotto i 600 dp).

```kotlin
val destinations = listOf(
  FluidTabItem("recenti", "Recenti", FluidIcons.History),
  FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
  FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
)
FluidAdaptiveNavigation(
  destinations, route, { route = it.route },
  searchActivation = FluidTabSearchActivation.SearchTabSelection,
  searchBarContent = { field -> FluidSearchField(query, { query = it }, field, autoFocus = false) },
) { insets -> ArchivePages(route, query) }
```

| forma | la voce della ricerca | scelta, con `SearchTabSelection` |
|---|---|---|
| tab bar in basso (sotto 600 dp) | il **tondo** a destra della pillola, come in iOS 26 (con una `Prominent` rientra fra le schede) | il tondo si allunga nel campo, il gruppo si raccoglie, il campo prende il fuoco |
| rail (600–999 dp) | una riga come le altre, al suo posto | il campo **in cima alla pagina**, accanto al rail |
| tab bar in alto (da 1000 dp) | **la lente in fondo** alla capsula, senza scritta (la ricerca «fissata» di iPadOS) | il campo sotto la fascia della capsula |
| barra laterale | una riga con la scritta, **al suo posto nell'elenco** (nel viaggio va dal fondo della capsula alla sua riga) | il campo in cima alla pagina, accanto alla colonna |

**Indietro** torna all'ultima destinazione visitata che non è la ricerca, in tutte le forme (la memoria sopravvive alla
ricreazione e al cambio di forma). Il campo in pagina è il `searchBarContent` dell'app in un vetro a capsula (il
modificatore porta il vetro e il fuoco, come nel tondo: `FluidSearchField` non se ne fa un altro), centrato sulla pagina,
largo al più 560 dp, alto almeno 52; compare con la pagina della ricerca, senza viaggio, perché su iPad il campo è della
pagina e non della tab bar. **La pagina lo conta come la fascia della tab bar in alto**: `insets.top` comincia sotto il
campo, e le barre di `FluidScreen` stanno sotto, non dietro (la regola delle sovrapposizioni). Col testo grande il campo
si allunga e la pagina segue. Con `Automatic`, o senza `searchBarContent`, la voce è il tondo e una destinazione, e il
campo è della pagina. La firma di prima resta identica: le app di oggi non cambiano.

**Il fuoco è della scelta, non del campo che rientra** (R37 · E-108 bis, Pampa Archive). In tutte le forme (il tondo sul
telefono, il campo in cima alla pagina sul tablet, e la barra a DSL con `SearchTabSelection`) il campo prende il fuoco e
apre la tastiera **quando si sceglie la ricerca**, e da sé non lo riprende più. Un'app che con un risultato aperto sopra
la ricerca toglie il campo (`searchBarContent = null`) lo ritrova, chiusa la pagina, col suo testo e **senza tastiera**:
fino alla R36 il campo rientrava, riprendeva il fuoco e riapriva la tastiera a ogni ritorno da un risultato. Scegliere di
nuovo la ricerca (dopo un'altra scheda) o toccare il campo la riapre. Se nel passo della scelta il campo non c'è (la
ricerca scelta con una pagina aperta sopra), la scelta scade dopo due fotogrammi. Dentro la chrome il fuoco lo dà lei:
`FluidSearchField` non lo prende da sé nemmeno con `autoFocus = true`, e `autoFocus = false` (la ricetta qui sopra) non
toglie il fuoco alla scelta: la ricetta lo usa da sempre perché il campo non se ne desse un secondo, e cambiarne il senso
avrebbe tolto la tastiera alla scelta in tutte le app che la seguono. Prova `R37E108bisSearchFocusTest` (sample).

**Con `searchMode` (attivazione `Automatic`) la scelta è l'entrata in ricerca** (revisione della R37). Con la firma di
sempre di `FluidFloatingTabBar` e con `FluidFoldingTabBar` il campo lo apre l'app con `searchMode = true`: il campo che
compare, a barra aperta, prende il fuoco e la tastiera se lo vuole (`FluidSearchField` con `autoFocus`, di serie vero),
come nella R36; con `autoFocus = false` resta senza, come nella R36. La prima R37 gli toglieva il fuoco suo senza che la
chrome gliene desse uno, e il campo compariva senza tastiera. La regola sopra vale anche qui, **con la barra composta e
aperta**: il campo che rientra dopo una pagina chiusa (con `searchMode` sempre vero) non riprende il fuoco. Sono invece
un'entrata in ricerca, e ridanno il fuoco come nella R36: uscire dalla ricerca e rientrare, la barra ripiegata in linea
che si riapre in ricerca, e una chrome composta da zero con `searchMode` già vero (la barra tolta e rimessa, una
schermata nuova). Un campo dell'app (non `FluidSearchField`) con `searchMode` resta suo, come
prima: la chrome non gli dà il fuoco. **Il modificatore ricevuto**: `FluidSearchField` prende il fuoco della scelta anche
se l'app non gli passa il modificatore che la chrome le dà (dalla revisione della R37); un campo dell'app lo prende solo
se il modificatore sta su di lui o su un antenato, quindi **passate il modificatore che ricevete** (porta anche il vetro
del campo in cima alla pagina del tablet). Prova `R37SearchModeFocusTest` (sample).

**Perché la ricerca sul tablet è una destinazione e non il campo della barra laterale.** Su iPadOS la scheda della ricerca
sta in fondo alla tab bar e fra le schede nella barra laterale, e il campo è quello della sua pagina; un campo dentro la
colonna non avrebbe posto nel rail (84 dp) né nella capsula in alto, e cambierebbe posto a ogni forma. La scena è in
«Elementi nuovi» → «Ricerca nella navigazione adattiva» (`--es gallery.page NewElements --es novita.scene
ricerca-adattiva`); le prove `F8p37AdaptiveSearchTest` e `F8p37ScenesTest` (sample) e `F8p37TabRoleCompatTest`
(engine-ui). Dalla F8.45 «Recenti» ha abbastanza documenti da scorrere anche su un telefono alto: scorrendo si vede la
pillola rimpicciolirsi e tornare grande (prova `F8p45AdaptiveMinimizeTest`, sample).

**La barra di stato** (F6B.12, scelta di Alessio del 22 novembre 2026). Il rail, la tab bar in alto e la barra laterale
stanno sotto la barra di stato, come la barra in alto di `FluidScreen`; la pagina resta a finestra intera e la conta da sé,
e chi usa la forma in alto riceve in `insets` anche la barra di stato. Se un antenato l'ha già consumata (il
`safeDrawingPadding` dell'esempio sopra, la regola di prima) non si conta due volte: la misura è quella che resta dopo gli
antenati, presa in fase di misura, giusta dal primo fotogramma. Gli altri inset (la barra di navigazione, i ritagli ai
lati) restano dell'app. Prima il rail saliva sotto l'ora (la posta sul Tab S9, riprese di F6B.12). Lo prova
`FluidAdaptiveStatusBarTest` (sample).

**La riga dei tasti con la ricerca nella barra** (F8.62, richiesta E-47 di Pampa Archive). Quando una `FluidScreen` ha la
ricerca nella barra in alto (`toolbar { title(); action(…); search(…) }` su tablet, o `FluidSearchPlacement.TopBar`), la
riga in alto (la freccia, «•••», il campo) la disegna il piano della ricerca, non la barra. Quel piano contava solo la
barra di stato non ancora consumata: dentro la navigazione adattiva, che la consuma per la sua colonna e poi rimette la
pagina a finestra intera, valeva zero, e sul Tab S9 col rail la freccia copriva l'ora (nella tab bar in alto la riga
sarebbe finita sopra la capsula). Ora il piano comincia dove comincia la riga della barra: barra di stato, fascia della
tab bar in alto e, nel visore, il minimo della sua tavola. Vale in tutte le forme, con o senza azioni, nella schermata da
sola e nell'host delle pagine (`FluidNavHost`, `FluidPageHost`); le app non toccano gli inset. Lo prova
`F8p62StatusBarToolbarTest` (sample): rail, tab bar in alto e telefono, con e senza host e azioni, la riga con la
ricerca sta dove sta quella senza ricerca (6 casi su 7 rossi sulla base; il telefono con la ricerca in basso, di serie,
era già giusto e resta come controllo).

**Lo sfondo dietro la colonna** (F6B.12, scelta di Alessio del 22 novembre 2026: «di serie nell'engine»). Dove la
navigazione toglie spazio alla pagina, cioè la colonna del rail e della barra laterale, per tutta l'altezza e quindi anche
sotto l'ora, `FluidAdaptiveNavigation` mette da sé lo sfondo del tema (`MaterialTheme.colorScheme.background`, lo stesso
di `FluidScreen`), in chiaro e in scuro: nessuna app vede più la finestra scoperta. Prima lì si vedeva la finestra, scura,
e l'ora ci spariva sopra (la posta sul Tab S9). Lo sfondo sta sotto la pagina e dentro ciò che il vetro registra: il rail
e la barra laterale ci posano sopra come sulla pagina. Un fondale che vuole continuare sotto il vetro, come su iPad, usa
ancora `fluidBackgroundExtension()`: la sua estensione si disegna sopra lo sfondo di serie, e vince. Senza colonna (la tab
bar in basso, quella in alto) non cambia niente. Lo prova `FluidAdaptiveColumnGroundTest` (sample).

**L'inchiostro delle voci** (F6B.12, stessa sera). Le voci della tab bar in alto e della barra laterale prendono da sole il
colore del contenuto dal tema (`onSurface`, lo stesso del rail), in chiaro e in scuro, senza bisogno di una `Surface` sopra
la navigazione: prima, in scuro e senza `Surface`, uscivano nere sul vetro scuro. Se l'app dà un colore del contenuto (una
`Surface`, o `LocalContentColor`) vale il suo, come prima; il valore di serie di `LocalContentColor` (`Color.Black`, quello
che c'è quando nessuno lo dà) si legge come «nessun colore dato». Il rail resta com'era: l'inchiostro del tema, sempre. Lo
prova `FluidAdaptiveNavigationInkTest` (sample).

**La conversione è un viaggio del piano, in due tratte.** La capsula e la colonna sono lo stesso pannello: all'apertura
la capsula va prima al margine iniziale mentre la pagina le fa posto (400 ms), poi la lastra scende fino in fondo (500
ms) e le voci passano da riga a colonna, sfocate nel cambio; alla chiusura la colonna si raccoglie (430 ms) e la capsula
torna al centro (400 ms). Le curve sono misurate su Musica per iPad (WWDC25 208). Un secondo tocco a metà inverte dal
punto raggiunto, anche dentro la prima tratta. Le voci, il tasto, il velo della selezione e lo spazio della pagina
seguono il rettangolo corrente del vetro; il tasto resta azionabile durante la sfocatura. Il contenuto riceve in
`insets` lo spazio sopra la capsula o sotto la tab bar; lo spazio laterale lo riserva il contenitore.

**Le barre delle pagine sotto la tab bar in alto** (F6B.12, scelta di Alessio del 22 novembre 2026: «le sovrapposizioni di
elementi UI sono da evitare quanto più possibile»). Nella forma «tab bar in alto» la capsula sta al centro, sotto la barra
di stato; prima le barre delle pagine (il «‹» e «Seleziona» della lista, il titolo del dettaglio) ci finivano sotto. Ora le
barre in alto dell'engine, `FluidScreen` e la barra dell'host delle pagine, contano la fascia della capsula (la capsula
più i suoi margini, 80 dp: 56 di capsula e 12 sopra e sotto) come la barra di stato: la riga dei tasti e il titolo grande stanno **sotto** la capsula, e il
contenuto ci scorre sotto, col bordo dello scorrimento. Quando la capsula va di lato e diventa la barra laterale la fascia
si stringe con lei fino a zero, e le pagine risalgono; nelle altre forme (tab bar in basso, rail) non c'è. Le pagine non
fanno niente: lo sa l'engine. Un contenuto che non è una `FluidScreen` usa `insets.top`, come prima; **non** si dà
`insets.top` a una `FluidScreen`, che conterebbe la fascia due volte. I fogli stanno davanti alla capsula e non la contano.
Perché sotto e non nella stessa riga (com'è su iPadOS): nella stessa riga ogni barra di pagina dovrebbe sapere dove sta la
capsula nella finestra e togliere i suoi tasti e il suo titolo da quel tratto, e con due pannelli la capsula sta a cavallo
fra la barra della lista e quella del dettaglio; sotto, nessuna sovrapposizione è possibile, qualunque cosa ci sia nelle
barre. Il telefono, il target principale, non ha mai la tab bar in alto (sotto i 1000 dp). Lo prova
`FluidAdaptiveFormsTest` (sample): la Posta in nove forme (telefono a 360 e 412 dp in verticale e in orizzontale,
pieghevole, tablet in verticale e in orizzontale anche con la barra laterale, finestra divisa stretta), a riposo e in
selezione; i riquadri delle schede, dei tasti delle barre e dei titoli non si intersecano.

La barra laterale resta **flottante e monocroma**, con 12 dp di margine: divergenza scelta da iPadOS 27, dove arriva ai
bordi con le icone d'accento. Il pannello prende la luce della pagina: col materiale Liquid la sonda del fondale tinge
l'ombra e un velo del colore medio che arriva al 12% sulla colonna. `FluidSidebar` è la stessa barra laterale chiamata a
mano (anche su telefono, se l'app la sceglie).

**`fluidBackgroundExtension(start = null, end = 0.dp)`** va sull'immagine o sulla decorazione a tutta larghezza, prima
del suo disegno: registra il disegno una volta, mostra l'originale al centro e ne ripete il bordo ribaltato e sfocato
(12 dp) sotto la colonna. Sul bordo della pagina il riflesso parte nitido e si sfoca solo nell'estensione, così i colori
si raccordano durante il viaggio. Copre lo sfondo di serie della colonna. Il margine viene dal contenitore; `start` ed `end` espliciti servono a un ispettore
posato dall'app. Rispetta il verso di lettura. Sotto Android 12 resta il riflesso senza sfocatura. Il testo va su un altro
nodo, e resta nitido.

**`FluidTabRail`** è la forma delle larghezze di mezzo: 84 dp di larghezza, schede di almeno 64 dp con l'icona da 28 a
inchiostro pieno, una goccia di vetro come indicatore che preme, corre e rilascia; senza una scheda corrispondente alla
rotta la goccia non si mostra. Ogni scheda ha `Role.Tab`, `selected` e il tag `top_level_<rotta>`. Non si ripiega. Con
`header = { … }` un'azione sta in testa, fuori dal vetro, 8 dp sopra la capsula. Fuori da `FluidAdaptiveNavigation` si usa
dentro `FluidPaneScaffold` (`rail = { FluidTabRail(…) }`, larghezza di layout 112 dp, [schermata.md](schermata.md)).

Le etichette vanno a capo quando serve, **fra le parole** (F8.79, M-94 di Pampa Mail): col testo grande una parola più larga della scheda («Raccolte» al 200% in 76 dp) non si spezza più a metà
(«Racco / lte»): il testo del rail si rimpicciolisce quanto basta perché la parola più lunga di tutte le schede stia su una riga, uguale per tutte, e mai sotto la taglia del 100% (11 sp); al 100% non cambia niente.
La scheda più alta determina l'altezza comune, così la goccia
segue la selezione senza coprire le icone o le scritte. Se le schede superano l'altezza disponibile,
si può scorrerle sotto l'intestazione.

## Le barre deprecate

- **`FluidTabBar(items, selectedRoute, onSelect, backdrop, onReselect)`**, deprecata dalla 2.12.0 con `ReplaceWith`: è la
  tab bar a elenco con la connessione `Never`. Rispetto alla barra storica è una capsula grande quanto le schede,
  alta 62 dp, senza margini propri, che non si ripiega e senza `Role.Tab`.
- **`FluidFoldingTabBar` e `FluidBarFold`**, deprecate dalla 2.0.0: la tab bar a DSL con una connessione **chiusa a
  chiave**, la cui piega viene da `fold: () -> Float` (da 0,5 in su `inline()`, sotto `expand()`). `FluidBarFold`
  (`rememberFluidBarFold()`) è la piega con la sua connessione: 36 dp per nascondere, 10 per rivelare, solo il dito.
  `tint`, `trailing` e `accessoryHeight` sono ignorati.

Codice nuovo usa `FluidFloatingTabBar` con la sua connessione.

## Misure e costanti

| oggetto | valori (dp se non detto) |
|---|---|
| `FluidFloatingTabBarDefaults` | `TabWidth` 88 (tetto), `OpenHeight` 62 (pavimento: col testo al 130% cresce), `FoldedHeight` 52, `FoldedSoloHeight` 64, `Spacing` 8, `BottomMargin` 16, `HorizontalMargin` 14, `ContentInset` 78, `contentInsetWithAccessory(h)` = 78 + h + 8 |
| `FluidFloatingTabBarGlass` | `blurRadius` 2,5 (base o finale, vedi sopra), `puckOpacity` 0,26 |
| connessione | `scrollThreshold` 50, `expandThreshold` 8, `inlineBehavior` `OnScrollDown` |
| tempi (`FluidMotion`) | la tab bar (3.x, dalla F8.58): `TabPuckLeadMillis` 160 (la pagina aspetta la bolla), `FoldCrossFade`, `GooeyMillis` 300, `GooeyPulse` 12, `PuckEnter`, `TabTugReturn`; la pillola del pager: `FloatingTabFold` 234 ms, `TabBarSearch` 133 ms, `TabBarPlayer`, `TabPuckPageFrames` 2, `TabSwitchHoldMillis` 180; `TabSwitchDissolveMillis` 90 e `TabSwitchDissolve` `@Deprecated` (nessuno li usa); `FloatingTabSearchPage` per la pagina della ricerca |
| bolla | premuta ×78/56 della cella, icona ×1,12; lente limpida 10/12 dp, piena a metà pressione; inchiostro ≥ 3:1; rientro 4 dp (0,076 H col piano, solo nel pager) |
| scheda prominente | tondo 1,00 H, varco 0,115 H; gruppo di tre 5,23 H su una tela larga |
| `FluidFloatingCapsuleDefaults` | `Height` 62, `ActionSize` 48, `Spacing` 4, `ContentPadding` 6 e 7, `MaxWidth` 560 |
| ricerca dichiarata | lente 46, campo 40 (riga del tocco 48), velo 40% nero o 16% bianco secondo l'inchiostro |
| `FluidSearchFieldDefaults` | `Height` 52, `IconSize` 22, `ActionSize` 44 (F6B.8b; prima 40), `ExpandedFallbackWidth` 320 |
| navigazione adattiva | soglie 600 e 1000; tratte 400 + 500 ms all'apertura, 430 + 400 al ritorno; margine della colonna 12; riflesso 12; velo della colonna 12% |
| `FluidNavigationSidebarDefaults` (F8.81) | `From` 600 (al posto della pillola), `DockedFrom` 840 (aperta accanto alla pagina), `ExpandedWidth` 280 e `ExpandedColumn` 304, `CollapsedWidth` 84 e `CollapsedColumn` 112 (quelle del rail), `Margin` 12, `RowHeight` 48; la molla `FluidMotion.DrawerTravel` (risposta 0,34 s, senza rimbalzo); i nomi dal 40% della corsa; il velo della barra aperta a mano 12% (chiaro) e 20% (scuro) |
| `FluidTabBarDefaults` (rail e barra storica) | `Height` 64, `RailWidth` 84, `RailIconSize` 28, `RailHeaderSpacing` 8, `ContentInset` 80 |

## Quanto siamo vicini ad Apple

Le tracce `tools/glassbench/traces/f4b-5/` portano la geometria dell'engine accanto ai video di Apple, con `pair`,
`first`, `last` e `curve` (`glassmotion.py`, vedi `tools/glassbench/TRACE.md`):

| traccia | Apple | lettura |
|---|---|---|
| `tabbar-piega` | Musica, WWDC25 284 f5414 | (il piano, fino alla R16) stesse fasi alle stesse ore: gruppo nel tondo a 67–100 ms, lettore in linea a 200–234. Dalla F8.58 la piega è quella della 3.x, a dissolvenza |
| `tabbar-ricerca` | Foto, 284 f30302 | il gruppo si raccoglie e il campo si allunga in 133 ms come in Apple; la salita con la tastiera è dell'app |
| `ricerca-apre` | Salute, WWDC25 256 f7320 | la lente arriva a sinistra ~33 ms prima, il testo è leggibile a ~233 ms come in Apple; i vicini vanno in «Altro» e non nel tondo della scheda |
| `bolla-pressione`, `bolla-cambio` | Musica iOS 26, registrazione a 60 Hz (R1 T2) | (fino alla R16, e nella pillola del pager) lente formata a 133–167 ms e rientro in ~80 ms come in Apple; nel cambio la bolla arriva un fotogramma prima. Dalla F8.58 la tab bar ha il viaggio premuto della 3.x |
| `tabbar-in-barra-laterale`, `barra-laterale-in-tabbar` | Musica per iPad, WWDC25 208 | le due tratte nei due versi entro un fotogramma |
| `capsula-cambia` | Foto, WWDC25 219 f8551 | il gruppo si stringe e il più va col suo vetro: +0,154 H a 300 ms contro +0,162 di Apple, di nuovo al posto a ~480 ms (Apple ~490), fase per fase entro 0,015 H |

## Cosa è verificato dai test

- `FluidFloatingTabBarScrollTest` (engine-ui): piega sul solo scorrimento consumato, riapertura in cima, `locked`, cambio
  di pagina. `FluidTabBarRouteTest` (sample): l'host e il cambio di scheda riaprono la barra, e solo loro.
- `FluidFloatingTabBarLayoutTest`: larghezze delle schede, etichette che si riducono, `ContentInset` che copre l'altezza
  vera. `FluidFloatingTabBarBlurTest`: i due significati di `blurRadius`. `FluidPuckInkTest`, `FluidFloatingTabBarInkTest`:
  inchiostro leggibile su ogni accento e sul vetro.
- `FluidFloatingTabBarFieldTest`: la piega e la ricerca come viaggi del piano (larghezze a sei istanti, inchiostro che
  si spegne, il titolo scelto fino a 67 ms e sotto il glifo), la bolla premuta e lo scambio; esporta le tracce.
- `FluidFloatingCapsuleTest`: margini e inset delle tre sedi, azioni in gruppi annidati, ingombro. `FluidBottomBarTest`
  (sample): una sede in alto e una in basso, la capsula centrata che cambia larghezza, il più al suo posto fra
  «Raccolta» e «Foto» a riposo, push e pop identici con e senza barra in basso.
- `FluidToolbarEdgeRideTest` (engine-ui): il più che resta va col bordo del suo vetro col conducente del piano di
  produzione, fase per fase entro 0,03 H dalla clip di Apple (fermo fino a 100 ms, colmo a 250–350 ms, al posto alla
  fine), dall'altra parte quando il gruppo si riapre, in RTL, con lo stesso spostamento del contenuto ancorato al bordo;
  fermo in alto, staccato in un vetro suo e con le animazioni ridotte. `F4aToolbarExportTest` lo riprova sulla traccia
  `capsula-cambia`.
- `FluidSearchFieldTest`, `FluidToolbarSearchTest`: contatore e larghezze del campo; sede automatica, vicini, stato
  attivo, ritorno interrotto, finestra traslata dalla tastiera. `FluidToolbarSearchHostTest` (sample): schermata senza
  DSL, host dichiarato, tondo della tab bar, digitazione e sostituzione.
- `FluidAdaptiveNavigationTest`: quale forma a quale larghezza, le pose e la traiettoria delle due tratte; esporta le
  tracce. `F8p37AdaptiveSearchTest` (sample): la voce della ricerca in ogni forma (il tondo, la riga del rail, la lente in
  fondo alla capsula, la riga al suo posto nella barra laterale), il campo che prende il fuoco, Indietro, la pagina sotto
  il campo anche col testo al 200%, TalkBack sul tondo; le voci senza ruolo come prima. `FluidTabBarExtensionsTest` (sample): segni, pulsante, movimento ridotto, rail con l'azione in testa, riga e
  colonna alle ordinate giuste, la rotta ripristinata attraverso il rail e la ricreazione, i pixel dell'estensione nei due versi di lettura e
  il raccordo nitido-sfocato.
- `F8p77MailNavigationTest` (sample, F8.77): la pillola sopra la barra di sistema (gesti e tre tasti) con la pagina a
  finestra intera, la barra già tolta al contenitore che non si conta due volte, la pillola riaperta da un salto in cima
  e ripiegata ancora dal dito, la navigazione nel registro della radice sotto una pagina di dettaglio.
- `F8p57FullScreenViewerTest` (sample, F8.57): un visore in rotta dentro la navigazione adattiva a 1280 dp con la barra
  laterale, a 1280 dp con la tab bar in alto e a 800 dp col rail e il campo della ricerca: a visore fermo la barra non c'è
  nell'albero di TalkBack (né unito né no) e il file parte dal bordo dello schermo largo quanto lui; chiuso, la barra torna
  e la miniatura è al suo posto al pixel. Fotogramma per fotogramma, all'apertura e alla chiusura, la miniatura e la barra
  laterale non si muovono e non cambiano misura; sopra la colonna c'è il file nel fotogramma prima della chiusura e nel
  primo della chiusura; il tasto Indietro del visore, sopra la colonna, risponde al dito. L'indietro predittivo riporta la
  barra col dito giù (la miniatura ferma), l'annullo la ricopre; Indietro chiude prima il visore e poi la ricerca; la
  larghezza che cambia (1280 → 800 → 400 → 1280) tiene il visore a tutto schermo; `fullScreenFileViewers = false` lascia
  la barra; una pagina con `FluidAdaptiveNavigationFullScreen { }` copre anche con i visori spenti. Con `F8P57_TAVOLE`
  salva la tavola dei fotogrammi dell'entrata e dell'uscita.
- `F8p105PhoneViewerPillTest` (sample, F8.105, E-78 di Pampa Archive, 411 dp): una foto e un file sconosciuto aperti nel
  visore dentro la navigazione adattiva tolgono la pillola: TalkBack non trova le schede, dove stava «Recenti» il dito
  arriva alla foto e il pixel è della foto; fotogramma per fotogramma, una volta andata la pillola non ricompare
  all'apertura e una volta tornata non sparisce alla chiusura, e torna al suo posto; il tocco sulle barre del visore, il
  gesto indietro non confermato e annullato non la riportano; la chiusura col dito sì. Le guardie: il visore del testo
  tiene la capsula con «Trova» (F6B.2); `F8p105WideViewerTest` a 1280 e 800 dp copre la navigazione come con F8.57.
- F8.81 (M-97, D-84 di Pampa Mail): `F8p81SidebarRulesTest` (engine-ui): le soglie (pillola sotto i 600 dp, la barra da
  600 a ogni larghezza anche con `keepRailOnWideScreens`, aperta accanto alla pagina da 840), le misure del vetro e della
  colonna, i nomi che arrivano dal 40% della corsa, `railInset`, la molla. `F8p81NavigationSidebarTest` (sample, 1280 ×
  800 dp): i due stati (vetro, lista larga, lista + messaggio, le cartelle solo aperta), il passaggio **fotogramma per
  fotogramma** nei due versi (la lista sempre dopo il vetro, il bordo del messaggio su quello della lista, la prima riga
  ferma, nessun passo oltre il 20% della corsa, il vetro che non torna indietro, il messaggio della sua misura d'arrivo),
  l'apertura a mano sopra la pagina e i modi di richiuderla (una cartella, fuori, Indietro, «chiudi» di TalkBack, Esc, il
  ☰, Scrivi), la ripiega a mano, le soglie con la finestra che cambia (senza corsa), il testo al 200% (a capo a parola
  intera, le righe da 48 dp, la barra che scorre), TalkBack (zone come schede, cartelle come elementi di lista con le
  intestazioni come titoli, il ☰ con lo stato e «espandi»/«comprimi», le zone ripiegate dentro il vetro), il movimento
  ridotto, e il telefono con e senza la barra dichiarata, uguale. `F8p81TabletMailCapturesTest`: le catture della scena
  della galleria (chiaro, scuro, 200%, telefono) in `build/reports/f8-81/catture/`. Il bilancio: `f8p81.bilancio` (il
  formato telefono, dove la scena è la pillola) e `F8p81TabletBalanceTest` (la stessa scena sul Tab S9 col copione dei
  bilanci: solo misura, con le invarianti; la barra aperta costa un vetro e nessuna cattura mentre la lista scorre).
- F8.87 (M-100, M-101, M-102 di Pampa Mail): `F8p87HostBarInsetTest` (engine-ui: quanto la barra dell'host lascia alla
  navigazione, a riposo e fra due pagine che si muovono). `F8p87SidebarDefectsTest` (sample; sulla base cadono 9 casi su
  11, tutti tranne i due col vetro sano, dove il difetto non c'era): `F8p87MenuButtonUnderHostBarTest` (un host delle
  pagine con la navigazione nella sua pagina: un tocco vero nella metà alta del ☰ apre la barra ripiegata a 800 dp e
  ripiega quella aperta a 1000 dp, e la lista resta dov'era; «Torna all'inizio» comincia a 112 dp ripiegata e a 304 aperta,
  e fa ancora il suo lavoro sopra la lista; aperta a mano, la barra dell'host non prende i tocchi sopra il suo vetro; da
  destra a sinistra; il telefono a tutta larghezza), `F8p87BackOverMailTest` (Indietro con
  la barra aperta a mano sopra una mail chiude la sola barra, poi la mail; un gestore dell'app nato dopo l'apertura vince
  lui) e `F8p87SplitBarControlsTest` (il passaggio aperta → ripiegata col fondale unico di Mail, fotogramma per fotogramma,
  col vetro di prima e con quello sano, anche con un tasto che compare a metà: il campo e l'avatar sempre nella lista, la
  freccia della mail mai sopra il campo, a riposo il campo prima dell'avatar; i fotogrammi in `build/f8-87/`).
- F8.87b (barra laterale aperta a mano come un modale): `F8p87bSidebarModalTest` (sample, Robolectric col dito vero,
  l'albero di TalkBack letto dal fornitore di Compose e i pixel della finestra; sulla base cadono 7 casi su 7):
  `F8p87bHostBarUnderVeilTest` (un host delle pagine con la barra della lista di Mail, a 800 dp: un tocco sul campo della
  ricerca e sull'avatar velati richiude la barra laterale e non arriva al controllo; TalkBack non trova niente fuori
  dalla barra laterale e ritrova tutto a barra chiusa; quattro tocchi sul vetro vuoto non la chiudono; l'avatar velato
  come la pagina e la pagina trasparente senza velo doppio, anche con «Riduci movimento»; le copie in `build/f8-87b/`) e
  `F8p87bPageSearchFieldUnderVeilTest` (il campo della ricerca della pagina, F8.37, sotto il velo).
- `FluidBottomGalleryTest` (sample): le sedi della ricerca della galleria e i suoi quattro capitoli.
- F8.58 (sample): `F8p58PillTest`, col vetro vero, fotogramma per fotogramma nella shell di un'app: al tocco l'app riceve
  la scelta 160 ms dopo e la pagina cambia in un fotogramma col vetro che la segue; trascinata, la pagina cambia solo al
  rilascio, in un fotogramma; la piega e la riapertura in più fotogrammi senza viaggi del piano; nessun vetro di una
  pagina rifrange mai una registrazione che lo contiene, anche coi tocchi veloci (rossa sulla base `1fc4ca7`); i tempi
  dei fotogrammi nella galleria vera. `F8p58SelfReadGuardTest`: un vetro dentro un fondale che lo registra non lo
  disegna, uno fuori sì, e la scena del foglio si legge anche da dentro.
- F8.73 (sample, richieste M-84…M-87 di Pampa Mail): `F8p73TabBadgeTest`, di pixel: la stessa barra col segno e senza,
  la differenza è il pallino, largo e alto 8 dp (sulla base 6 per 6, il quarto) sulla scheda non scelta e su quella
  scelta, in chiaro, in scuro e col vetro di prima, e nella galleria aperta; ripiegata, il pallino sull'icona della
  scheda ripiegata solo con `showsWhenFolded` e le sue frasi per TalkBack. `F8p73SelectionTitleTest`: l'inchiostro del
  titolo grande prima, in selezione e dopo «Fine», la lista ferma, sul telefono (col vetro di prima e con quello nuovo)
  e sul tablet (sulla base, in selezione, 0 pixel). `F8p39PinnedActionTest` col vetro senza piano (sopra).
- F8.75 (sample, richiesta E-51 di Pampa Archive): `F8p75ReselectTest`, col tocco vero (gli eventi del dito mandati alla
  vista) al telefono di Archive: il secondo tocco sulla scheda scelta chiama `onReselect` una volta, col colpo `Tap` e
  senza scegliere niente, nella barra a elenco diretta, nella navigazione adattiva e nel guscio di Archive (pagine in
  `FluidTabPages`, la ricerca nel tondo), anche dopo un cambio di scheda; il dito che trema di un pixel resta un tocco
  (uno, non due); il trascinamento sceglie al rilascio e non riseleziona; la presa lunga lasciata lì non fa niente. Sulla
  base `base-r19i` cadono le quattro del secondo tocco (nessun `onReselect`; col dito che trema arriva, ma senza il colpo).
  F8.75b, nella stessa prova: la scheda ripiegata riapre la barra e basta, senza `onReselect` né `onClick`, nella barra a
  elenco, in quella a DSL e nella navigazione adattiva ripiegata scorrendo col dito (sulla F8.75 chiamava `onReselect`),
  e riaperta il secondo tocco è di nuovo `onReselect`; nella ricerca la scheda raccolta nel tondo sceglie ancora.
- M5 (sample): `M5PillFramesTest`, col vetro vero, fotogramma per fotogramma: al tocco la pagina aspetta la bolla
  (160 ms, dalla F8.58; dalla M5 alla R16 cambiava nel fotogramma del tocco), la bolla premuta e trascinata col vetro
  nuovo e con quello di prima (le frange della dispersione contate nei pixel), la piega col vetro di prima.
  `M5FoldTraceTest`: la piega senza disegno: viaggi, ripartenze, arrivi e tasti fotogramma per fotogramma (dalla F8.58
  nessun viaggio). `M5bTabSwitchGlassTest`: il vetro della barra mostra la pagina nuova insieme alla pagina, di serie,
  col movimento ridotto e nel passo laterale. `M5TabPagesTest`, `M5GalleryTabsTest`: le pagine delle schede vive,
  nascoste e fuori dall'albero, il passo laterale.
- `F8p50TabPagesBarTest` (sample, F8.50): le schede in `FluidTabPages` nella radice di un `FluidNavHost`, fotogramma per
  fotogramma: con tutte le schede vive, avanti e indietro fra tre, il titolo e i tasti della barra in alto sono sempre
  quelli della scheda in vista, dal fotogramma in cui compare (F8.82); lo stesso con una scheda sola viva (il ripiego di Pampa Mail);
  un dettaglio sopra una scheda ha la sua barra finché è in cima, e indietro torna quella della scheda; una scheda che si
  registra nella misura non lascia mai la barra vuota alla prima visita.
- `F8p82ZoneSwitchTitleTest` (sample, F8.82): lo stesso guscio coi pixel della finestra, la Posta scorsa e la Chat in
  cima, il ritorno alla Posta fotogramma per fotogramma: in ogni fotogramma la pagina, il titolo grande, il titolo
  agganciato e la barra sono della stessa zona (sulla base la pagina della Chat restava sotto il titolo «Posta»).
- `F8p84ZoneSwitchBarGlassTest` (sample, F8.84): lo stesso guscio, nei due versi (Chat → Posta e Posta → Chat), con le
  zone vive e col ripiego di Mail: in ogni fotogramma la fascia in cima è quella a riposo della zona che si vede (sulla
  R22 il primo fotogramma della Posta non aveva la striscia).
- `F8p103MailShellTest.kt` (sample, F8.103, le riprese di Pampa Mail del 4/12): il guscio di Mail coi soli pezzi
  dell'engine (un `FluidNavHost`, la navigazione adattiva con la barra laterale, `FluidTabPages` con Posta e Chat,
  `FluidListDetailScaffold` con le misure di Mail e la barra della lista di Mail). `F8p103BarGlassFollowsTest`: col vetro
  sano, aprendo e chiudendo una mail, il vetro del campo e dell'avatar sta col suo contenuto in ogni fotogramma (sulla
  base un fotogramma indietro, fino a 84 px). `F8p103DockedTitleDiscTest`: con la lista scorsa il disco del titolo
  agganciato mai senza una lettera. `F8p103ZoneSwitchTopTest`: in verticale e in orizzontale, tornando alla Posta, la
  fascia e niente titolo «Chat» in ogni fotogramma (e nell'altro verso dal fotogramma in cui la Chat compare).
  `F8p103SidebarOverPageTest`: in verticale con la barra di stato, sopra il vetro della barra laterale aperta a mano
  c'è la fascia (M-104). La diagnosi a strisce `F8p103MailShellDiagTest` gira solo con `F8P103_DIAGNOSI`.
- `F8p103bMailJourneyTest.kt` (sample, F8.103b, le catture di Pampa Mail sull'emulatore con la R28): lo stesso guscio coi
  vetri della barra che **viaggiano** (il segno del sync dell'engine che compare o se ne va mentre la colonna si muove, la
  mail che passa da «caricamento» a «caricata»), misurato sui posti (il vetro a riposo, il fotogramma del viaggio, il
  contenuto in volo o trattenuto). `F8p103bJourneyFollowsTest`: in ogni fotogramma il contenuto di ogni pezzo sta nel suo
  vetro e il vetro di chi non viaggia sta sul suo pezzo, aprendo e chiudendo, sull'emulatore e sul Tab S9, e con la lista
  scorsa nessun vetro sopra il titolo agganciato. `F8p103bZoneSwitchTest`: in verticale, tornando dalla Chat, dal
  fotogramma in cui si vede la Posta il campo e l'avatar hanno vetro e contenuto, e con la ricerca aperta la Chat non
  tiene il campo della Posta. Le diagnosi `F8p103bJourneyDiagTest` e
  `F8p103bBlurDiagTest` girano solo con `F8P103B_DIAGNOSI`.
- `F8p128PhoneMailBarTest` (sample, F8.128, M-122 di Pampa Mail sul Samsung S25): il guscio di F8.103b su un telefono in
  verticale (412 × 915 dp) con la mail **come pagina** (`MailJourneyHarness(mailAsPage = true)`). Aprendo, finché la mail
  copre meno di un quinto della finestra l'avatar della Posta si vede (i pixel del suo disco col vetro di riserva) e
  TalkBack non legge più il campo; con la lista scorsa il titolo agganciato della Posta non mostra mai una lettera;
  tornando, col vetro sano, campo e avatar hanno vetro e contenuto dal primo fotogramma, e fermi il tocco sul campo apre
  la ricerca (la riga che ferma i tocchi è solo del campo della pagina che esce). In più una guardia sul tablet a
  due colonne coi fotogrammi lenti dell'emulatore di Mail (un fotogramma ogni ~250 ms, i passi del video
  `v-m103-cambio-zona-tablet-scuro.mp4`): vetro, contenuto e posto dei pezzi stanno insieme in ogni fotogramma. Il residuo
  che l'emulatore mostra lì (un fotogramma coi vetri staccati) al PC non si riproduce, nemmeno sulla base.
- `M147BarSwapTest` (sample, M-147 di Pampa Mail, R37): il guscio di Mail sul tablet in orizzontale con la barra della
  lista di Mail (campo, segno del sync dell'engine, avatar) e la mail come la compone Mail (`FluidDetailContent`, una
  `FluidScreen` di «caricamento» col titolo e la «‹», dopo 200 ms quella caricata con la «‹» e quattro tasti). Col vetro
  sano, in ogni fotogramma e per **ogni** contenitore del vetro in scena (l'engine li espone alle prove con
  `FluidGlassContainerDiagnostics.trackForTesting`): ogni pezzo in vista ha vetro e contenuto e il contenuto sta nel suo
  vetro, nessun vetro rimasto vuoto senza il suo pezzo, nessun pezzo di una barra sopra uno dell'altra, una «‹» sola; col
  movimento ridotto il primo fotogramma è quello di riposo. A 60 Hz sul Tab S9 e sull'AVD di Mail, coi fotogrammi lenti
  di F8.128, col movimento ridotto con la mail già caricata e con quella che carica. `M148SidebarCueTest` (sample, sui
  pixel, in un file suo): chiudendo una mail la barra laterale si riapre senza la barretta di scorrimento, uno scorrimento
  vero la mostra, aperta col ☰ fa il lampo, e un ☰ toccato a metà ripiegamento non lo lascia alla riapertura dell'app.
- R7-C3 (review R7). `R7c3PillTapTest` (sample): due tocchi ravvicinati su due schede consegnano solo l'ultima, 160 ms
  dopo di lei; tornare alla scheda aperta prima della consegna non consegna niente, e nemmeno una scelta dell'app nel
  frattempo; due tocchi sulla stessa scheda la consegnano una volta. `R7c3PillLabelInkTest` (sample, sui pixel): la
  scritta della scheda scelta fa 4,5:1 sulla bolla coi quattro accenti di serie, in chiaro, in scuro e premuta, e
  l'icona resta l'accento. `R7c3SidebarSelectedInkTest` (sample, sui pixel): il nome della sezione scelta fa 4,5:1 coi
  quattro accenti in chiaro e in scuro, e dalla F8.104 è l'inchiostro delle righe (grigio), non l'accento.
  `R7c3SideSystemBarTest` (sample): 48 dp di tasti
  di sistema sul fianco d'inizio spostano di 48 dp il rail, la barra laterale con le sezioni, la pagina e il pannello
  accanto al rail, anche da destra a sinistra; i tasti sul fianco opposto non spostano niente, e quelli già tolti
  dall'app non si contano due volte. `R7c3InkAndDocsTest` (engine-ui): l'inchiostro della scritta a 4,5:1 sulla bolla, e
  le schede del ripiego dell'accento e di `railInset` che dicono quello che fa il codice.
- F8.104 (M-108 di Pampa Mail). `F8p104SelectedRowInkTest` (sample, sui pixel): il nome della voce scelta del pannello
  delle cartelle del telefono (`FluidDrawer` con `FluidSidebarRow`) e della barra laterale del tablet fa 4,5:1 coi
  quattro accenti di serie, in chiaro e in scuro, sulla riga misurata (il vetro di riserva) e sulla riga peggiore del
  vetro vero, calcolata (il corpo al soffitto sopra il bianco sullo scuro, al pavimento sopra il nero sul chiaro, col velo
  dell'accento). `F8p104SidebarLightTest` (engine-ui): sul lato scuro la luce del contenuto della barra non porta il
  corpo sopra il soffitto, e sul chiaro o sopra uno sfondo scuro non cambia.
- F8.109 (M-113 e M-114 di Pampa Mail). `F8p109SearchPromptTest` (sample): al 200% il segnaposto dei campi in basso e in
  alto sta intero (nessuna riga coi puntini) e non scende sotto la misura del 100%; al 100% resta di 17 sp.
  `F8p109SidebarLandscapeTest` (sample, 800 × 360 dp): aperta la barra, la sezione scelta (l'ultima) sta tutta dentro il
  vetro; la barretta sul bordo c'è mezzo secondo dopo l'apertura e non c'è più tre secondi dopo; con tutto che ci sta
  non compare.
- Da guardare in mano (S4): la ricerca con la tastiera vera, la bolla trascinata, la piega durante uno scorrimento, la
  conversione in barra laterale con le inversioni.

## Dove guardare

Sotto `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`:

- `FluidFloatingTabBar.kt`: le due forme, `FluidTabRole`, `FluidTabSearchActivation`, la connessione, la bolla, i tre
  vetri del piano (solo per la pillola del pager), i `Defaults` (vendored, a quattro spazi). `FluidGooey.kt`: l'impulso
  gommoso della piega della 3.x.
- `FluidFloatingCapsule.kt`: capsula, azione, `fluidCapsuleInsets`. `toolbar/FluidBottomBar.kt`: la sede in basso.
- `FluidSearch.kt`: `FluidSearchSpec` e le sue enumerazioni. `toolbar/FluidToolbarSearch.kt`: le sedi, il viaggio, la
  tastiera. `FluidSearchField.kt`: il campo.
- `FluidAdaptiveNavigation.kt`, `FluidSidebar.kt`, `FluidTabBar.kt` (`FluidTabItem`, rail, barra storica),
  `FluidBackgroundExtension.kt`, `FluidFoldingTabBar.kt`. `FluidNavigationSidebar.kt` (F8.81): la barra con le sezioni,
  le sue misure e il suo movimento; `FluidListDetail.kt`: `FluidListDetailScaffold(showDetail = …)`.

La galleria: **Chrome → «Barra in basso»** (`--es gallery.page BottomBar`, `sample/…/bottom/`) in quattro capitoli, la
barra in basso e la capsula, la ricerca nelle sue sedi, la tab bar sul palco, il passaggio alla **navigazione adattiva**
(`--es gallery.page TabletNavigation`, «Atlante cromatico»). Le stesse schede della tab bar stanno anche nella sezione
«Scheda prominente» di «Pannello laterale e schede», e la ricerca fissata sotto il titolo nella pagina «Ricerca» di
«Barre fra pagine». «Elementi nuovi» → «Posta su tablet» (`--es novita.scene posta-su-tablet`) è la barra laterale con le sezioni
(F8.81).
