<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/controlli.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Controlli

I controlli sono le cose che si toccano per dire all'app qualcosa: i **tasti** (`FluidButton`, i tasti di vetro, le
azioni di barra), le **scelte** (`FluidSegmentedControl`, `FluidChip`, `FluidColorDot`), i controlli **a gesto**
(`FluidSwitch`, `FluidSlider`, `FluidScrubber`), lo **stepper** (`FluidStepper`, dalla 4.0) e il **testo** (`FluidTextField`,
`FluidTextEdit`), più due accessori minuti (`FluidHairline`, `FluidRowValue`). Stanno tutti in `engine-ui`, pacchetto
`dev.antigravity.fluidengine.ui.fluid`, e si appoggiano ai tre motori delle altre schede: la pressione e l'aptica
([movimento.md](movimento.md)), il vetro (`glassSurface`, `GlassBackdropState`) e il tema (l'accento è sempre
`MaterialTheme.colorScheme.primary`: nessun controllo ha un colore suo).

Il tasto reagisce al contatto e trattiene il gesto fino al rilascio. Sul vetro Liquid la lastra cresce, cede lungo
il movimento e si schiarisce dal punto toccato. I controlli a gesto hanno invece una maniglia da afferrare. Il
pomello pieno di interruttore e cursore diventa una lente che mostra la pista e torna piena quando lo si lascia.
La maniglia prende subito il dito. Un trascinamento verticale partito dalla pista vuota scorre la pagina.
I tempi, la presa e le differenze fra i controlli sono nella [scheda dei gesti](controlli-gesto.md).

**La scheda è in due file**: questo (tasti, scelte, testo, regole comuni) e [controlli-gesto.md](controlli-gesto.md)
(`FluidSwitch`, `FluidSlider`, `FluidScrubber`, e le licenze dei port di Kyant0 e LibrePods).

Le righe di impostazioni che contengono un interruttore o un cursore (`FluidToggleRow`, `FluidSliderRow`) sono nella
scheda [contenuto.md](contenuto.md); qui si dice solo come interruttore e cursore si comportano *dentro* la riga.
Catalogo delle firme: [../api/controlli.md](../api/controlli.md).

Il selettore di colore (il pozzetto, la riga col pozzetto, la fila corta di campioni, il foglio con griglia, spettro e
cursori, il contagocce) ha la sua scheda, [colore.md](colore.md): usa `FluidColorDot` e `FluidSegmentedControl` di qui.

I campi che sanno cosa contengono (un numero con l'unità, un codice a caselle, una password con le regole, un valore
riservato, la copia che si cancella, il tasto incolla) hanno la loro scheda, [campi-speciali.md](campi-speciali.md): sono
tutti questo campo di testo, senza un aspetto loro.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| L'unica azione di cui parla la schermata (Salva, Continua) | `FluidButton` (`Filled`, di serie). Uno per schermata |
| Un'azione secondaria che merita comunque una superficie | `FluidButton(style = FluidButtonStyle.Tinted)` |
| Un'azione «di testo», senza sfondo (Annulla, Altro) | `FluidButton(style = FluidButtonStyle.Plain)` |
| Elimina, revoca, esci | `FluidButton(style = FluidButtonStyle.Destructive)`. Uno per schermata |
| Un pulsante che avvia un lavoro che può **riuscire o no** (salva, invia, scarica) | il tasto con esito, `FluidActionButton` con `rememberFluidActionRunner`: mostra il lavoro, poi la spunta o l'errore ([elementi-dinamici.md](elementi-dinamici.md)); nella barra `button(…, action = …, state = …)` |
| Un pulsante che avvia un lavoro il cui esito si vede **altrove** (si apre una pagina, arriva una lista) | `FluidButton(loading = true)`: lo spinner prende il posto dell'icona, il pulsante non cambia larghezza |
| Un pulsante **ripetuto su ogni riga** di una lista che scorre, o dentro un pager | `grip = FluidPressGrip.YieldsToScroll` (su `FluidButton`, `FluidGlassButton`, `FluidGlassIconButton`). **Non** lasciare il default: il dito resterebbe del pulsante e la lista non scorrerebbe mai partendo da lì |
| Un'azione con testo sopra una foto, una mappa, un hero, una barra | `FluidGlassButton` |
| Un'azione solo icona sopra qualcosa (chrome, overlay, composer) | `FluidGlassIconButton` (taglie `FluidGlassSize.Compact`/`Regular`/`Large`) |
| Un tasto di vetro sopra una **foto** che non sia sempre scura o sempre chiara (il tasto «Indietro» sopra la copertina) | `FluidGlassIconButton(…, tint = GlassDefaults.controlTintOnPhoto())`; per una fila di tasti `FluidGlassButtonGroup(…, tint = …)` (R39 · FY-67). `tint = null`, il default, è la tinta di sempre |
| Un tasto tondo di una misura che non è 40/46/54 dp (disco di un player, hero) | `FluidGlassIconButton(onClick, size = 76.dp)` (l'overload con `Dp`) |
| L'azione principale sopra una foto, una mappa, una barra (Fatto, Invia) | `FluidGlassButton(…, style = FluidGlassButtonStyle.Prominent)`: l'accento pieno quanto serve all'etichetta. Uno per schermata |
| Un tasto di vetro sopra una foto o un video, con contenuto chiaro e marcato | `style = FluidGlassButtonStyle.Clear` |
| Il tasto **pieno**, senza vetro, fra due tasti tondi di vetro («Play» bianco della pagina dell'album di Apple Music, iOS 26.4) | `style = FluidGlassButtonStyle.Filled(Color.White, ink = colorePagina)`: l'etichetta prende `ink` se ci fa 4,5:1, se no quella che si legge. Uno per schermata |
| Una riga di tasti tutti `Compact` (o `Large`), o tutti limpidi | la taglia o lo stile **d'ambiente**: `CompositionLocalProvider(LocalFluidGlassSize provides FluidGlassSize.Compact) { … }`, `LocalFluidGlassButtonStyle` |
| Due tasti che si dividono una riga (Annulla / Conferma) | `FluidGlassButton(…, Modifier.weight(1f), sizing = FluidButtonSizing.Flexible)` |
| Un'azione nella barra superiore di una schermata | `toolbar = { button(id, icona, nome, onClick = …) }`, e col menu `toolbar = { action(id, icona, nome) { voci } }` ([toolbar.md](toolbar.md)). `FluidBarAction` solo fuori da una barra dichiarata |
| Un'azione a vetro con una pillola di più azioni | non è questa scheda: `FluidFloatingCapsule` / `FluidCapsuleAction` |
| Una scelta esclusiva fra 2–4 voci **corte**, intere a 360 dp anche col testo al 130% | `FluidSegmentedControl` (quante lettere: [regole.md](../regole.md), «Un segmentato tiene poche voci corte») |
| Filtri che non entrano su una riga, o che si accendono insieme | `FluidChip` (in una `LazyRow`) |
| La scelta di un colore d'accento | `FluidColorDot` |
| Acceso / spento | `FluidSwitch`; in una pagina di impostazioni la riga è `FluidToggleRow` ([contenuto.md](contenuto.md)) |
| Un valore in un intervallo, o una scelta fra pochi scatti | `FluidSlider` (`snapValues`); in impostazioni `FluidSliderRow` ([contenuto.md](contenuto.md)) |
| Dove andare in qualcosa che dura (brano, registrazione, cronologia di fotogrammi) | `FluidScrubber`. **Non** `FluidSlider`: la posizione è di un lettore che avanza da solo |
| Una barra che mostra un avanzamento e basta | `FluidProgressBar`: lo scrubber si tocca, quella no |
| Un valore (numero, testo) sul bordo destro di una riga | `FluidRowValue` (colore secondario, mai l'accento) |
| Un numero piccolo da aggiustare a passi (copie, persone, minuti) | `FluidStepper` nel `badge` della riga, accanto a un `FluidRowValue` (sezione «FluidStepper») |
| Un filetto tra due righe | `FluidHairline` (0,5 dp) |
| Testo a una riga, a più righe, una password | `FluidTextField` (`secret = true` per i segreti) |
| Una ricerca | `FluidSearchField`, non `FluidTextField` |
| Un editor con i pulsanti «grassetto», «titolo» | `FluidTextField` a `TextFieldValue` + `FluidTextEdit` |
| Un editor di **testo ricco** (grassetto, elenchi, citazioni, link) con barra sopra la tastiera, salvataggio continuo, HTML/Markdown | modulo opt-in `engine-richtext`: `FluidRichTextEditor` → [`moduli/richtext.md`](../moduli/richtext.md). **Non** `FluidTextEdit`, che è solo il Markdown a segni di un campo semplice |
| Più indirizzi, etichette o destinatari in un campo solo, ciascuno un gettone | `FluidTokenField(value, onValueChange, createToken)` (sezione «FluidTokenField e FluidSuggestionRow») |
| Un elenco di suggerimenti sotto il campo a gettoni | `FluidSuggestionRow` in pagina, mai un menu a comparsa |
| L'avatar o una foto come azione della barra superiore | `toolbar = { item("profilo", label = "Profilo", onClick = …) { FluidAvatar(…) } }`; nello slot `actions` di una pagina già scritta, `FluidBarAction(contentDescription, onClick) { FluidAvatar(…) }` |
| Il vecchio nome dell'interruttore | non `FluidGlassSwitch` (deprecato, delega): `FluidSwitch` |
| Vetro dentro un foglio o un dialog di piattaforma (finestra a sé) | `Modifier.fluidStaticGlassSurface`, non `glassControlSurface`: l'altra finestra non può campionare il fondale |
| Un tasto che si trasforma nel menu che apre | in barra `toolbar = { action(id, icona, nome) { voci } }`; altrove la scheda dei menu |

## Regole comuni

### Pressione, presa e aptica

Vale per `FluidButton`, `FluidGlassButton`, `FluidGlassIconButton`, `FluidBarAction`, `FluidChip` e `FluidColorDot`
(questi ultimi due con una differenza, sotto). È la ricetta dei pulsanti di LibrePods portata come codice (GPL-3.0,
vedi «Licenze» in [controlli-gesto.md](controlli-gesto.md)); tutti i numeri e i perché stanno in [movimento.md](movimento.md), qui solo quello che serve a
scegliere:

- **La pressione parte al contatto.** La capsula con testo cresce fino al 10%, con un tetto di 16 dp sul lato lungo.
  Il tondo Liquid cresce fino al **35%**. Il tondo Classic e il feedback ordinario `FluidPressFeedback.ExpandRound`
  arrivano al 50%. Il tetto per il tondo è di 24 dp sul diametro. Un tondo Liquid da 46 dp arriva a 62,1 dp.
- **La lastra Liquid segue il dito, in due modi** (M2, la scelta di Alessio del 28/11; `FluidPressFollow`, interno).
  Un **tasto da solo** (`FluidGlassIconButton`, `FluidGlassButton`, l'indietro e la principale della barra, un
  `fluidGlass` interattivo, ogni `glassControlSurface`) ha l'aspetto di oggi e **la fisica del movimento dell'engine 3**:
  deriva `m·tanh(0,05·strada/m)` asse per asse (1 dp a 20 dp di strada su un tondo da 44, 5 dp a 100), allungamento verso
  il dito `0,1·|strada|/M` sulla scala (+23% a 100 dp, fino al margine della cattura), niente flessione dalla velocità,
  ritorno della strada con la molla critica, senza rimbalzo. La **capsula di un gruppo** della barra segue il dito con
  l'elastico di F7.23 (`Capsule`): **molle e senza riquadro**, la deriva è l'elastico di iOS sulla distanza dal contatto,
  in ogni direzione uguale, e cresce sempre meno senza fermarsi; l'asse della flessione segue la tirata verso il dito e
  la velocità filtrata, e non salta da un fotogramma all'altro. I numeri in [movimento.md](movimento.md). L'icona del tondo cresce con la lastra e si sfoca fino a una sigma
  di 2,2 dp sullo schermo. Al rilascio la molla riparte dalla posa e dalla velocità raggiunte e la taglia compie
  un solo piccolo sottopasso, anche quando il dito si solleva prima della crescita completa. Con il movimento
  ridotto la crescita si dimezza, la flessione e la deriva si azzerano e la taglia rientra senza sottopasso.
- **Dentro un foglio, un avviso o un popover il tasto premuto resta nella loro forma** (F7.35, F7.35b). Premuto e
  trascinato verso un bordo o un angolo del contenitore, il vetro ci arriva, si posa sul bordo e **si schiaccia** contro
  di lui: si appiattisce lungo la spinta e si allarga lungo il bordo, più il dito spinge e con un limite, e l'icona si
  schiaccia solo per un quarto. Se crescendo uscirebbe anche fermo, cresce verso l'interno. **In una pagina** (M2, la
  scelta di Alessio del 28/11) il bordo dello schermo non tiene il tasto: si muove come nell'engine 3, e la sua deriva
  piccola lo lascia uscire di poco al più. Lontano dai bordi non cambia niente. Vedi «Ai bordi» sotto.
- **Il tasto tiene il dito** (`FluidPressGrip.HoldsFinger`, di serie): finché il dito è giù la pagina sotto —
  `LazyColumn`, `verticalScroll`, pager, back a scorrimento, un foglio — non parte. Per scorrere si parte *fuori* dai
  pulsanti. Un dito che ha trascinato clicca ancora se si solleva sul tasto più 16 dp di margine. Dalla M2 (F7.36) vale
  anche per **i tasti delle barre dichiarate** (`toolbar { }`, la barra in basso, quella sopra la tastiera, quella del
  visore): vedi [toolbar.md](toolbar.md).
- **`FluidChip` e `FluidColorDot` cedono il dito** (`FluidPressGrip.YieldsToScroll`, **fisso**: non è un parametro):
  stanno in file che scorrono di lato, senza un «fuori» da cui partire. Se il dito fa scorrere la fila il chip si
  scioglie (cala, smette di seguire il dito, `PressRelease`) e non clicca.
- **Aptica a tre colpi**: `PressDown` al contatto, `PressRelease` al rilascio, `PressClick` al click. Per un tasto il
  default `haptic = FluidHapticEvent.Tap` *significa* `PressClick`; un altro evento lo sostituisce (e contatto e
  rilascio restano); **`null` spegne tutto** — contatto, rilascio, grana, click — per un tasto la cui azione ha già
  il suo colpo (un microfono, un menu). È l'unica eccezione, voluta, a «una vibrazione per momento».
- Un dito che trascina veloce sul tasto fa sentire la grana (`SegmentFrequentTick` per evento del puntatore); lento
  non suona niente.

### Ai bordi (F7.35, F7.35b)

**M2 (la scelta di Alessio del 28/11): solo dentro un contenitore che ritaglia.** Il tasto si tiene dentro e si schiaccia
contro il bordo **solo dentro fogli, popover e avvisi** (`fluidPressClip`); in una pagina normale il bordo dello schermo
non lo tiene e il tasto si muove come nell'engine 3 (`FluidPressPlacementNode.measure` non dà lo spazio senza un
contenitore che ritaglia). Col passo dell'engine 3 un tasto da solo a 16 dp dal bordo non ci arriva quasi mai (il tondo da
46 dp, tirato fino al bordo, resta a ~4 dp). Dentro quei contenitori lo schiacciamento serve soprattutto alla capsula di un
gruppo, che segue il dito di più; **in una pagina la capsula non è tenuta**, e tirata verso il bordo (un gruppo di tre della
barra) oggi esce dallo schermo fino a ~14 dp (review R6 W3, Opus 1). Quello che segue descrive la tenuta dove vale.

Il primo e l'ultimo tasto delle barre in alto e in basso, la X di un foglio, i comandi del visore e le capsule stanno a
16 dp dal bordo (8–16 dp dentro un foglio). Premuto, il tondo Liquid cresce del 35% (8 dp per lato su 46 dp), la capsula
dei gruppi del 10%, il tondo Classic del 50%, e il gel segue il dito con l'elastico fino a 0,75 lati: fino a F7.35 il dito
portato al bordo faceva uscire il vetro dallo schermo: 10,4 dp il tondo Liquid (4,4 nell'angolo), 3,9 la capsula, 1,2 il
tondo Classic (misure di `F7p35EdgeGlassTest` su `d9a1c42`).

- **Dove**: la pressione comune (`FluidPress.kt`), per tutte le strade del vetro premuto: il tondo e la capsula Liquid
  da soli, i pezzi di un `FluidGlassContainer` (anche fusi in una barra), il vetro Classic e di ripiego
  (`fluidGlassPressLayer`), i pulsanti che disegnano la propria pressione (`fluidPressable` con `expands`) e l'origine
  del menu che nasce dal tasto premuto.
- **Come**: il nodo del vetro fermo (`fluidPressPlacement`, a sinistra del layer della pressione) dice alla pressione
  dove sta; **al contatto** (e alla pressione da tastiera) la pressione legge lo spazio fino ai bordi della vista che lo
  ritaglia (lo schermo, per una pagina a tutto schermo) e i raggi degli angoli dello schermo (`displayCornerRadii`,
  Android 12+). Nessun lavoro a ogni fotogramma, nessun richiamo di layout.
- **La posa, lontano dai bordi**: quella di F7.23 al bit, la stessa istanza. Finché il vetro non tocca un bordo si muove
  come sempre (non frena prima: la F7.35 lo faceva, ed era la scelta A; Alessio ha scelto B il 28/11).
- **Si schiaccia contro il bordo** (F7.35b, `FluidGelPose.keptIn`): quando il dito spinge il vetro oltre il bordo, la
  spinta in più (`FluidPressRoom.push`, solo quella del dito: la crescita da ferma non schiaccia) diventa un elastico
  `p·d/(d + p)` con `d` = 0,3 del mezzo lato lungo la spinta (`FluidGel.SquashReach`, `fluidPressSquash`): pendenza 1 al
  contatto, nessuno scalino, mai oltre il 30%. Il vetro si appiattisce lungo la spinta di quel tanto e si allarga lungo
  il bordo con l'area di prima (uno schiacciamento simmetrico di determinante 1 composto con la flessione di F7.23; lo
  shader riceve la stessa matrice di sempre, la parte simmetrica della composizione, esatta per il tondo), e il lato
  verso il bordo resta posato sul bordo. Col dito al bordo il tondo da 46 dp a 16 dp dal lato si appiattisce al 87% e si
  allarga al 115%; nell'angolo la spinta è diagonale e si posa su tutti e due i lati (11% più stretto lungo la
  diagonale). Al rilascio la spinta torna con la molla della deriva, e il vetro torna tondo con lei.
- **L'icona** si schiaccia solo per un quarto del vetro (`FluidGel.SquashContentShare`, `contentScaleX/Y` letti da
  `gelContent`): resta leggibile.
- **Il Classic e i pulsanti che disegnano la loro pressione** (`FluidPressTransform.keptIn`) hanno solo le due scale del
  layer: si schiacciano asse per asse (area costante), contro due lati insieme restano tenuti senza deformarsi, e il
  contenuto, che sta nello stesso layer, si schiaccia col vetro.
- **Ciò che cresce fuori da fermo**: se il vetro cresciuto uscirebbe già senza il dito si sposta dentro di quanto esce
  (F7.35), senza schiacciarsi.
- **Gli angoli arrotondati**: dove il tondo dell'angolo del vetro entra nell'arco dell'angolo dello schermo, il centro
  scorre lungo l'arco (proiezione: continua nella posizione), e la spinta lungo l'arco schiaccia come quella di un lato.
- **I contenitori che ritagliano**: un componente dell'engine che ritaglia il contenuto alla sua forma lo dichiara con
  `Modifier.fluidPressClip(shape)` subito prima del suo `.clip(shape)`: oggi il foglio (`FluidGlassModalSheet`, le due
  forme), l'avviso di `FluidSheet` e il popover. Un contenitore nuovo che ritaglia deve farlo anche lui, altrimenti il
  tasto premuto resta dentro lo schermo ma il ritaglio lo taglia.
- **Ciò che esce già da fermo** (posato così da chi lo usa) può uscire quanto da fermo, non di più.
- **Il costo**: nessun lavoro per fotogramma in più. Un vetro a filo di un bordo che cresce verso l'interno però si sposta
  mentre la molla della crescita sale, e un vetro che si sposta ricattura: una cattura in più per fotogramma per quella
  durata (`GlassNodeCountTest`, `menu-gruppo/apre`: la barra in alto senza barra di stato).
- **Le prove**: `F7p35EdgeGlassTest` (sample, il tasto vero ai quattro angoli, quattro strade, rosso su `d9a1c42`; e il
  tondo spinto che si schiaccia, rosso sulla F7.35), `F7p35SheetClipTest` (sample, la X di un foglio staccato),
  `F7p35EdgeRoomTest` e `F7p35bSquashTest` (engine-ui, la geometria pura) e `F7p35bFramesTest` (sample: le pose di ogni
  fotogramma per i fogli del banco, `sessioni/f7-35/strumenti/fogli_f735b.py`).
- **Apple**: iOS 26 non pubblica il comportamento. La sessione WWDC25 356 (5:44–5:57) chiede margine in più vicino ai
  bordi del telefono; nella 284 (12:32) il tasto indietro in alto a sinistra è solo toccato, mai tenuto e trascinato.
  Lo schiacciamento e i suoi numeri sono a occhio sui fotogrammi del banco (fiducia bassa).

### Stato disattivato

Un controllo spento resta del suo colore e perde opacità; per TalkBack la semantica dice «disattivato». Il grigio
Material cancellerebbe il rapporto di colore su cui è costruita la schermata.

| componente | opacità da spento |
|---|---|
| `FluidButton`, `FluidChip` | 0,4 |
| `FluidGlassButton`, `FluidGlassIconButton` | 0,38 (e `interactive = false`: tiene il materiale, perde ogni gesto) |
| `FluidStepper` (i due tasti), `FluidCapsuleAction`, i tasti di `FluidToolbar` e del disco di vetro di Wear (`FluidGlassDisc`), le azioni di una risposta di chat (`FluidChatActions`), le voci spente di un menu liquido (`FluidGlassMenuPanel`), le frecce dell'ordine dei provider (`FluidProviderOrderList`) | 0,38 |
| `FluidSwitch`, `FluidSlider`, `FluidRangeSlider`, `FluidScrubber`, `FluidRulerDial`, `FluidSegmentedControl`, `FluidWheelPicker` intera, le righe d'impostazione (`FluidToggleRow` e le altre) e il contenuto di una `FluidCard` | 0,5 |
| i tasti di un avviso (`FluidAlert`), le azioni di un foglio (`FluidSheet`), una voce di `FluidWheelPicker` che non si può scegliere (il suo inchiostro) | 0,35 |
| la barra di un trasferimento fermo (`FluidTransfersPage`), le voci dell'archivio che non si scelgono (`ArchivePage`) | 0,45 |
| la Perla di Aria al suo posto quando Aria non si può chiamare (`FluidAskAriaHomeMark`): spenta, non nascosta | 0,42 |
| il segno di un `FluidStepper` che è a fondo corsa (la metà che non può andare oltre) | 0,3 |

Sono sette valori, non tre: quelli in più sono scelte vecchie di un solo posto (la Perla, la barra di un trasferimento)
o di una famiglia che si legge in un altro modo (i tasti di un avviso e le voci di una ruota, dove lo spento sta sopra un
inchiostro che ha già la sua opacità). **Un valore da spento nuovo, o uno cambiato, entra in questa tabella:**
`R7c5DisabledOpacityTableTest` (`engine-ui`) legge i sorgenti di tutti i moduli `engine-*` e cade se ne trova uno che qui
non c'è (R7-C5).

**Si spegne e si accende in una dissolvenza breve (R40, scelta di Alessio del 21/12/2026).** Quando `enabled` cambia
l'aspetto passa da uno stato all'altro in 150 ms, in tutte le app e senza scrivere niente: i controlli della tabella, i tasti
di `FluidToolbar`, i vetri dentro un `FluidGlassContainer`. Cambia **solo** l'aspetto: il controllo risponde (o smette) e lo dice
a TalkBack subito (uno stepper tenuto premuto si ferma). Al primo disegno non c'è dissolvenza, nemmeno per una riga nuova
di una lista pigra, e col movimento ridotto il cambio è di colpo, anche se si accende a dissolvenza già partita. Non animare
`enabled` dall'app. Le voci di un menu aperto, quelle di una lista di scelta e lo scatto dello scanner cambiano ancora di colpo.

**Si spegne senza un fotogramma vuoto (F8.85).** Questi controlli, e con loro `FluidRangeSlider`, `FluidRulerDial`,
`FluidWheelPicker`, `FluidStepper`, `FluidSegmentedControl`, `FluidCapsuleAction`, il contenuto di una `FluidCard` spenta, la barra di un
trasferimento fermo, `FluidSmallAction`, `FluidPillAction`, `FluidAskAriaHomeMark` e le voci dell'archivio che non si
scelgono, **non** sbiadiscono con `Modifier.alpha`: da spenti il loro disegno sta fra un `saveLayer` con l'opacità e il
suo `restore` (`fluidDimmed`, interna), senza un livello di disegno suo, anche durante la dissolvenza; da accesi non c'è
niente. Un controllo di vetro sbiadisce **nella sua sagoma** (`fluidDimmedInShape`: tasti, chip, gruppo di tasti,
stepper): un rettangolo tagliava la sua ombra in un alone dritto (ST-05). Con `Modifier.alpha`,
dentro una `FluidScreen`, il controllo che si spegneva spariva per un fotogramma, e diversi controlli già spenti
sparivano o perdevano un pezzo al cambio di tema. Da spenti si vedono come prima.

- Per un controllo dell'app dentro una `FluidScreen` vale lo stesso: non spegnerlo con `Modifier.alpha`; disegnalo fra
  `saveLayer` e `restore` in un `drawWithContent`.
- Prove: `F8p85DisabledControlsTest` (`sample`), `F8p85ArchiveRowTest` (`engine-viewer-archive`).

### Ripieghi del materiale

| situazione | cosa disegna il controllo |
|---|---|
| API < 31 (nessun `RenderEffect`) | `FluidSwitch`, `FluidSlider`, `FluidScrubber`: pillola bianca con ombra (2 dp) su pista piena, che cresce del 15% sotto il dito. `FluidSegmentedControl`: pista a pozzetto e goccia piena. `FluidChip`: pastiglia opaca. I tasti di vetro: vedi il vetro (`glassSurface`) |
| pagina senza canvas né chrome in scope | `FluidChip` e `FluidSegmentedControl`: pastiglia / pozzetto opachi. Interruttore, slider, scrubber: la pista da piegare c'è comunque, ed è la parte che conta |
| dentro un foglio/dialog di piattaforma | niente campionamento possibile: `fluidStaticGlassSurface` |

### Fondale campionato

I parametri `backdrop` hanno default diversi, ed è una trappola:

| componente | default |
|---|---|
| `FluidSwitch`, `FluidSlider`, `FluidScrubber`, `FluidGlassButton` | `currentCanvasBackdrop() ?: currentGlassBackdrop()`: il canvas della pagina se c'è, altrimenti la chrome |
| `FluidGlassIconButton` | `currentGlassBackdrop()`: **solo la chrome** (è il tasto della barra) |
| `FluidChip`, `FluidSegmentedControl` | non hanno il parametro: il canvas o, dove non c'è, il vetro della barra/capsula che li contiene; sotto API 31 niente |

Dentro una barra il canvas non c'è (la barra lo toglie) e resta il vetro della barra. Un vetro dentro un altro vetro
(un tasto su un pop-up, il pomello su una card di vetro) campiona il *materiale* del pannello e ci aggiunge la
propria ottica: da solo, senza chiederlo.

### Bersagli da 48 dp

| componente | misura disegnata | bersaglio |
|---|---|---|
| `FluidGlassIconButton` (e `FluidBarAction`, l'indietro di `FluidScreen`) | vetro 40 / 46 / 54 dp, o `size: Dp` | `max(vetro, 48 dp)` in layout; il dito lo colpisce tutto |
| `FluidGlassButton` | altezza 40 / 48 / 54 dp | sotto i 48 dp il layout occupa comunque 48 dp d'altezza (`fluidTouchTarget`); il dito lo colpisce tutto |
| voce di `FluidGlassButtonGroup` | 44 × 40 dp (`Compact`), 48 × 44 (`Regular`), 52 × 52 (`Large`), nel corpo che aggiunge 4 dp per lato | il dito arriva a 48 dp con l'estensione di Compose (`minimumTouchTargetSize`); il nodo che TalkBack e gli strumenti di accessibilità misurano resta la voce (R39 · M-174, seguito) |
| `FluidChip` | alto almeno 48 dp (`defaultMinSize`) | 48 dp |
| `FluidColorDot` | cerchio 30 dp | `max(48 dp, size + 10 dp)` |
| `FluidSlider`, `FluidScrubber` | pista 6 dp | riga alta 48 dp |
| `FluidSwitch` | 64 × 28 dp | l'alone che Compose aggiunge attorno a un controllo < 48 dp (il tocco nel margine commuta) |
| tasto «cancella» di `FluidTextField` | disegno 17 dp in 28 dp | 48 dp, senza occupare spazio |
| `FluidSegmentedControl` | alto 32 dp | 32 dp (è una pista, non un tasto) |
| `FluidButton` | altezza minima 54 / 48 / 40 dp, quella del vetro della stessa taglia | l'altezza è un **minimo**, non toccato oltre |

Nei tasti di vetro il gesto e l'azione di TalkBack occupano il **riquadro misurato**. Il dito nel margine attorno
alla lente clicca anche quando l'app riduce `ViewConfiguration.minimumTouchTargetSize`. Il bagliore legge il punto
di contatto nelle coordinate del vetro. Vale per ogni taglia, per le misure libere, per i tasti con testo e per
Indietro. `FluidGlassButtonStylesUiTest` prova anche il tocco S5 a 2 dp fuori dal disco `Compact`.

**La taglia `Compact` (R39 · M-174, Pampa Mail).** Il tasto tondo e il tasto con testo `Compact` hanno il vetro da 40 dp
e il nodo da 48 dp: il dito a 23 dp dal centro, sopra, sotto e ai lati, li clicca. Nelle voci di un
`FluidGlassButtonGroup` il dito arriva a 48 dp solo con l'estensione automatica di Compose, e il nodo resta la voce
(44 × 40 dp in `Compact`): allargarlo senza cambiare la misura a vista vuol dire toccare la spaziatura fra le voci
(2 dp), ed è un seguito. Prova: `R39M174CompactTouchTargetTest` (misure in `sample/build/reports/r39-m174/`).

### TalkBack

| componente | nodo |
|---|---|
| `FluidButton`, tasti di vetro | `Role.Button`; il nome è il testo (o il `contentDescription` dell'icona nel contenuto). `FluidButton(loading = true)`: nome, `Role.Button` e lo stato «In corso» (R39 · FY-79), non «disattivato» |
| `FluidChip` | `Role.Button` + `selected`; il chip d'azione (`selectable = false`, R39 · A11-E18) solo `Role.Button`, senza «non selezionato» |
| `FluidColorDot` | `Role.RadioButton` + `selected`, nome = `label` |
| `FluidSegmentedControl` | ogni segmento `Role.Tab` + `selected` dentro un `selectableGroup`; con `content` il nome è `label(option)` |
| `FluidSwitch` | `Role.Switch` (`toggleable`) **senza nome**; vedi le trappole |
| `FluidSlider` | `progressBarRangeInfo` + `setProgress`; nome e stato solo se li passi |
| `FluidScrubber` | un nodo solo: nome, valore a voce, intervallo, `setProgress` e due azioni (indietro/avanti di `keyStep`) |
| `FluidTextField` | il campo di testo; segreto = password; tasto «cancella» e occhio sono pulsanti con nome da `FluidLabels` |

Le parole che l'engine dice da sé (`clear`, `showSecret`, `hideSecret`) sono in `FluidLabels` (italiano di serie,
`FluidLabels.english()` per l'inglese): un'app tradotta le passa una volta alla radice. «In corso» del tasto che lavora
(R39 · FY-79) sta nelle parole del componente, `FluidControlStrings` (`LocalFluidControlStrings`, `of(lingua)`,
`fromResources`, `english()`; risorsa `fluid_controls_in_progress` in `values/` e `values-it/`), non in `FluidLabels`.

---

## FluidButton

**Cos'è.** Il pulsante dell'engine: quattro stili che portano il peso con *quanto accento usano* (l'interfaccia ha un
solo accento), tre taglie, pressione che cresce. Differisce da quello Material in tre cose che si sentono senza
saperle dire: risponde al dito con tutto il corpo invece di una ripple, ha gli angoli continui
(`ContinuousCornerShape`), e da disattivato sfuma invece di diventare grigio.

**Firma essenziale.**

```kotlin
FluidButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  style: FluidButtonStyle = FluidButtonStyle.Filled,   // Filled | Tinted | Plain | Destructive
  size: FluidButtonSize = FluidButtonDefaults.sizeFor(LocalFluidGlassSize.current), // Large | Medium | Small (R10-A2)
  enabled: Boolean = true,
  loading: Boolean = false,
  fillWidth: Boolean = false,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,    // null = silenzio totale
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  labelPlacement: FluidButtonLabelPlacement = FluidButtonLabelPlacement.Beside, // Beside | Below (F8.26c) | Stacked (R10-A)
  leading: (@Composable () -> Unit)? = null,           // icona 18 dp davanti al testo (22 dp sopra, con Below)
)
```

Tutti i parametri: [../api/controlli.md](../api/controlli.md).

**Uso.**

```kotlin
Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
  FluidButton(text = "Continua", onClick = onNext, size = FluidButtonSize.Large, fillWidth = true)
  FluidButton(text = "Annulla", onClick = onCancel, style = FluidButtonStyle.Tinted, size = FluidButtonSize.Large, fillWidth = true)
  FluidButton(text = "Elimina", onClick = onDelete, style = FluidButtonStyle.Destructive)
}
```

**Comportamento.**

| stile | contenitore | testo |
|---|---|---|
| `Filled` | `primary` | `onPrimary` |
| `Tinted` | `primaryContainer` | `onPrimaryContainer` |
| `Plain` | trasparente | `primary` |
| `Destructive` | `errorContainer` | `onErrorContainer` |

Il `Destructive` è quindi un contenitore *tinto* di errore, non un rosso pieno.

| taglia (`FluidButtonDefaults`) | altezza minima | padding orizzontale | angoli | etichetta | taglia d'ambiente |
|---|---|---|---|---|---|
| `Large` | 54 dp | 22 dp | capsula | `bodyLarge` SemiBold | `FluidGlassSize.Large` |
| `Medium` | 48 dp | 18 dp | capsula | `bodyLarge` SemiBold | `FluidGlassSize.Regular` (di serie) |
| `Small` | 40 dp | 14 dp | capsula | `bodyMedium` SemiBold | `FluidGlassSize.Compact` |

- **La stessa altezza del vetro** (dalla 4.0, R6 C4b, scelta di Alessio del 30/11, la «A» della domanda 1 di
  `review/R6/w4/opus.md`): il pieno e il tasto di vetro della stessa taglia sono alti uguali, 40, 48 e 54 dp
  (`FluidButtonDefaults.height(size)` è `FluidGlassSize.buttonHeight` della taglia corrispondente), come in SwiftUI un
  `.borderedProminent` e un `.glassProminent` dello stesso `controlSize`. Fino alla R6 il pieno aveva una scala sua, 50,
  42 e 32 dp: in una riga Compact «Principale» stava 8 dp più basso di «Prominente», nella stessa capsula verde. **Cambia
  a vista**: ogni tasto pieno dell'engine e delle app cresce di 4–8 dp (il medio di 6, e arriva al bersaglio di 48 dp).
  L'altezza resta un minimo e i contenitori dell'engine la misurano, non la scrivono: niente si taglia (`R6c4bButtonRowsTest`
  guarda quattordici pagine della galleria, al 100% e al 200%). I margini laterali e i corpi restano quelli della tabella;
  l'etichetta sotto l'icona (`Below`) resta a 56 dp.

- **Una scala sola** (dalla 4.0, R10-A2, scelta di Alessio del 29/11): un `FluidButton` senza `size` prende la taglia
  d'ambiente dei tasti (`LocalFluidGlassSize`), come `controlSize` di SwiftUI vale per tutti i tasti, pieni compresi.
  `FluidButtonDefaults.sizeFor(taglia)` dà la corrispondenza della tabella. Senza un fornitore la taglia è `Regular`,
  quindi il tasto è il medio (48 dp dalla R6 C4b); fogli, popover, avvisi e menu dell'host la riportano a `Regular`. Una `size`
  scritta vince sempre. Fino alla R10-A in una riga `Compact` o `Large` i tasti pieni restavano medi accanto a quelli di
  vetro della taglia giusta (la galleria, «Stili e taglie»). Nell'engine nessun componente fornisce una taglia diversa
  da `Regular` attorno a un tasto pieno: cambia solo dove l'app la fornisce.

- **Capsula in ogni taglia** (dalla 4.0, R5 C9, scelta di Alessio del 29/11): `FluidButtonDefaults.shape(size)` è
  `FluidCapsuleShape` per tutte e tre, come i tasti di iOS 26 e di Material 3 Expressive e come i tasti di vetro
  (`FluidGlassButton`). Fino alla R5 il grande e il medio erano rettangoli con gli angoli continui da 14 e 12 dp, e nella
  stessa card «Principale», «Tinta» ed «Elimina» non avevano la forma di «Vetro» e «Prominente». Vale anche per il tasto
  a tutta riga di un foglio (un 54 dp a tutta larghezza è una pillola) e per quello con l'etichetta sotto l'icona
  (`labelPlacement = Below`, alto 56 dp). Chi disegna una sagoma che deve combaciare col tasto (la spiegazione di un
  permesso che ne nasce, `fluidPermissionSource`) la prende da `FluidButtonDefaults.shape`, mai da un numero suo.

- **L'altezza è un minimo**: a scala del font 200% il pulsante cresce per tenere intera l'etichetta invece di tagliarla.
  A 100% non cambia niente.
- **Il margine si conta dalla curva** (dalla 4.0, R10-A, `fluidCapsuleLabelPadding`): il tasto è una capsula, e il
  margine laterale della tabella vale quando c'è posto. Se l'etichetta non ci sta, il margine **cede** fino a quello che
  tiene la riga del testo a 2 dp dalla curva vera, all'altezza vera del tasto, e solo dopo l'etichetta va a capo (o si
  rimpicciolisce, con `Below`). Con `Below` la riga sta in basso, dove la curva entra di più: lì vince la curva (circa
  11 dp al 100%, 17 al 200%), non i 6 dp di prima. Lo stesso per `FluidGlassButton`: col margine della taglia quando
  c'è posto, poi cede prima dei puntini (il Large «Evidenza» di «Stili dei tasti» era «Eviden…» per 8 dp).
  **Un'etichetta che va a capo non cede il margine** (R6, w4 opus 1): cedere serve a tenerla su una riga, e a capo il testo
  prende tutta la larghezza che gli si dà. Col margine di una riga (circa 5 dp in un tasto da 48) la prima lettera di ogni
  riga stava sulla curva, che a quell'altezza entra di 8–10 dp. Su più righe il margine è quello della tabella (18 dp il
  pieno medio, 20 il tasto di vetro), com'era prima di R10-A, o quello che tiene fuori dalla curva la cima della prima
  riga e la base dell'ultima, se è di più (con righe molto alte). Al 200% il vetro resta a 20 dp contro una curva di
  15,7 dp alla cima delle lettere, il pieno a 25,5. Lo dicono le misure intrinseche prima della misura: un'etichetta
  dell'app che non le sa dare (una `SubcomposeLayout`) resta col margine di una riga. `R6c4CapsuleWrapTest` lo prova al
  100% e al 200%.
  **A capo la capsula tiene anche il margine verticale della sua taglia** (dalla 4.0, R39 · P-84 di PampAI): sopra e
  sotto le righe resta lo spazio che la capsula lascia attorno a una riga col testo di serie, `(altezza − riga a scala 1)
  / 2`: 12,5 dp nel medio e nel vetro `Regular` (48 − 23), 9,5 nello `Small`/`Compact`, 15,5 nel `Large`, e il testo sta
  al centro. Fino alla R38 a capo la capsula era alta quanto il testo (al 200% su 320 dp le righe toccavano il bordo).
  **Su una riga non cambia niente**, al 100% e al 200%. Vale per `FluidButton` e per `FluidGlassButton` (lo stesso
  `fluidCapsuleLabelPadding`); nel tasto di vetro le righe si allineano ancora a sinistra dentro il blocco centrato.
  `R39P84CapsuleWrapMarginTest`.
- **`loading`**: il pulsante smette di rispondere (`enabled && !loading`) ma **non sfuma** (l'opacità dipende solo da
  `enabled`); lo spinner (16 dp in un riquadro da 18) prende il posto di `leading` e *non* sostituisce il testo, così
  la larghezza non cambia e la riga non si ridispone nel momento in cui parte il lavoro. **Per TalkBack è «in corso»**
  (dalla 4.0, R39 · FY-79 di Fluidify): il nodo ha il nome, `Role.Button` e lo stato «In corso» («In progress» in
  inglese, `FluidControlStrings.inProgress`), e non ha l'azione del tocco; fino alla R38 TalkBack diceva «disattivato».
  Spento davvero (`enabled = false`, anche con `loading`) resta «disattivato». `R39FY79LoadingButtonTest`.
- **La pressione sta fuori da clip e sfondo** (dalla 2.11.0): è il contenitore che cresce. Prima restava dentro e
  cedeva solo l'etichetta, il contenitore non si muoveva mai.
- **`labelPlacement`** (dalla 4.0, F8.26c): `Beside` di serie. `Below` mette l'icona sopra e l'etichetta sotto, **su una
  riga sola** (13 sp, che scende fino a 11 sp), in un tasto alto almeno 56 dp: i tasti della scheda di un luogo in Mappe
  quando sono stretti. Per una **riga** di tasti la scelta la fa
  `FluidButtonDefaults.labelPlacement(etichette, larghezzaDiOgniTasto)`, e la regola per quando il testo non ci sta è
  questa (R10-A): **la parola non si tronca e non si spezza mai**. Prima tutti accanto (`Beside`) se ci stanno; poi
  tutti sotto l'icona (`Below`) se ci stanno anche al corpo più piccolo, coi margini dalla curva; se no
  **`Stacked`**: i tasti uno sotto l'altro, a tutta larghezza, con l'etichetta accanto all'icona e del suo corpo, come iOS
  con le misure grandi del testo dinamico. `Stacked` il tasto lo disegna come `Beside`: la colonna la fa chi chiama
  (`FluidMapPlaceCard` lo fa da sé). Non si stringe sotto gli 11 sp (chi ha chiesto il testo grande lo vuole grande) e
  non va a capo a metà parola («Indicaz|ioni»). Fino alla R10 il terzo passo mancava: al 200% su un telefono
  «Indicazioni» diventava «Indicazi…» e la scritta toccava la curva.
- Colore, `Role.Button`, ordine dei modificatori: `modifier` → `fillMaxWidth` (se `fillWidth`) → opacità →
  `fluidPressable` → clip → sfondo → margine dalla curva e altezza minima (`fluidCapsuleLabelPadding`).

**Trappole.**

- Un contenitore che ritaglia a filo il pulsante (`clip` sul genitore, una `Row` con `clipToBounds`) ne taglia la
  crescita: il disegno esce dai limiti del tasto. Lascia margine attorno, o non ritagliare.
- Un pulsante dentro una riga di una lista lunga col default `HoldsFinger` fa sì che il dito partito su di lui non
  scorra la lista. Passa `FluidPressGrip.YieldsToScroll` (così fa già il «Riserva» di `FluidModelPickerPortal`).
- `haptic = null` toglie *anche* contatto e rilascio, non solo il click: usalo solo se l'azione ha già un suo colpo.
- Non c'è una variante solo-icona: per quella, `FluidGlassIconButton`.
- Tre tasti con l'icona in una riga stretta (un telefono): con `Beside` le parole lunghe si spezzano a metà. Passa
  `labelPlacement = FluidButtonDefaults.labelPlacement(…)` a tutti e tre, e con `Stacked` mettili in una `Column` a tutta
  larghezza invece che nella `Row` (vedi il KDoc di `labelPlacement`).
- Una riga `Compact` o `Large` fornita attorno a una schermata intera cambia anche i suoi tasti pieni senza `size`
  (R10-A2): fornisci la taglia attorno alla riga che la vuole, non alla pagina, o scrivi `size` sul tasto che deve
  restare medio.

**Non usarlo quando.** L'azione sta sopra una foto/mappa/hero (opaco sopra un'immagine è sbagliato: `FluidGlassButton`);
è ripetuta in una riga che deve restare «una riga» (la riga cede e non cresce: `FluidListRow` con `onClick`); è in una
barra (`FluidBarAction`).

**Versione.** Cresce dalla 2.11.0; dalla 3.0 è il pulsante di LibrePods (10%, tre colpi, tiene il dito) e ha `haptic` e
`grip`; l'altezza come minimo dalla 3.0.4. `FluidButtonSize.Large` (50 dp) esisteva già: la 3.0 lo ha solo fissato con
un test. Dalla 4.0 (R6 C4b) le tre altezze sono quelle del vetro: 54, 48 e 40 dp.

---

## FluidGlassIconButton, FluidGlassButton e FluidGlassSize

**Cos'è.** I tasti per tutto ciò che *galleggia sul contenuto*: la lente di vetro (`glassControlSurface`) più la stessa
pressione di `FluidButton`. `FluidGlassIconButton` è il tondo solo icona (chrome, overlay, composer);
`FluidGlassButton` è il pulsante con testo, con le stesse proporzioni e la stessa tipografia di `FluidButton`, ma la
superficie *trasmette* invece di coprire. Esistono come componenti perché le app se li riscrivevano a mano per avere
un'altra misura, e con la misura riscrivevano pressione, vetro e aptica: le tre cose che il tasto esiste per non far
riscrivere. Una taglia è un numero, non un componente nuovo.

**Firma essenziale.**

```kotlin
FluidGlassIconButton(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentGlassBackdrop(),
  enabled: Boolean = true,
  selected: Boolean = false,
  shape: Shape = FluidCapsuleShape,
  onLongClick: (() -> Unit)? = null,
  size: FluidGlassSize = LocalFluidGlassSize.current,   // oppure l'overload con size: Dp; di serie Regular
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  longClickHaptic: FluidHapticEvent? = FluidHapticEvent.GestureStart,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  style: FluidGlassButtonStyle = LocalFluidGlassButtonStyle.current,   // Glass | Clear | Prominent | Glass(glass) | Filled(fill, ink)
  content: @Composable BoxScope.() -> Unit,
)

FluidGlassButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  backdrop: GlassBackdropState = currentCanvasBackdrop() ?: currentGlassBackdrop(),
  enabled: Boolean = true,
  selected: Boolean = false,
  shape: Shape = FluidCapsuleShape,
  size: FluidGlassSize = LocalFluidGlassSize.current,
  haptic: FluidHapticEvent? = FluidHapticEvent.Tap,
  grip: FluidPressGrip = FluidPressGrip.HoldsFinger,
  leading: (@Composable () -> Unit)? = null,
  maxLines: Int = Int.MAX_VALUE,
  style: FluidGlassButtonStyle = LocalFluidGlassButtonStyle.current,
  sizing: FluidButtonSizing = LocalFluidButtonSizing.current,       // Fitted | Flexible
)
```

In SwiftUI: `style` è `buttonStyle(.glass / .glass(.clear) / .glassProminent / .glass(_:))`, la taglia d'ambiente è
`controlSize`, `sizing` è `buttonSizing`, la forma di serie (`FluidCapsuleShape`) è `buttonBorderShape(.capsule)`.

**Uso in una barra compatta.** Il contenitore raccoglie i tasti nello stesso campo. Passa la taglia, lo stile
e la larghezza che valgono per il gruppo. Il tasto principale sceglie `Prominent` per sé.

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Share

@Composable
fun BarraConferma(onShare: () -> Unit, onCancel: () -> Unit, onConfirm: () -> Unit) {
  CompositionLocalProvider(
    LocalFluidGlassSize provides FluidGlassSize.Compact,
    LocalFluidGlassButtonStyle provides FluidGlassButtonStyle.Glass,
    LocalFluidButtonSizing provides FluidButtonSizing.Flexible,
  ) {
    FluidGlassContainer {
      Row(horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing)) {
        FluidGlassIconButton(onClick = onShare) {
          FluidIcon(FluidIcons.Share, contentDescription = "Condividi")
        }
        FluidGlassButton("Annulla", onCancel, Modifier.weight(1f))
        FluidGlassButton("Conferma", onConfirm, Modifier.weight(1f), style = FluidGlassButtonStyle.Prominent)
      }
    }
  }
}
```

**Comportamento.**

- **Taglie** (`FluidGlassSize`, `lens` / `buttonHeight`): `Compact` 40/40 dp, `Regular` 46/48 dp, `Large` 54/54 dp.
  `touchTarget = lens.coerceAtLeast(48 dp)`; `iconSize = FluidMetrics.iconSizeIn(lens)` = 0,6 del lato al dp intero (24, 28, 32 dp).
  La ricetta della pressione vale **in proporzione** (crescita = frazione, deriva sul lato corto
  del vetro, bagliore Classic sul lato lungo): nessun numero in dp da riscalare, tranne il tetto di crescita dei tondi (24 dp
  in tutto).
- **Misura libera** (`size: Dp`): `size` è il lato del *vetro*; il riquadro è `max(size, 48 dp)`. Tra le due strade si
  sceglie dal tipo: `size = FluidGlassSize.Large` o `size = 76.dp`. Senza `size` vale l'overload con la taglia, `Regular`.
- **`FluidGlassButton`**: altezza `buttonHeight`, padding laterale 16 / 20 / 24 dp, icona `leading` 18 / 20 / 22 dp,
  etichetta `bodyMedium` (Compact) o `bodyLarge`, SemiBold, spazio fra icona e testo 8 dp. Colore del contenuto
  `onSurface`, e `onPrimaryContainer` se `selected`. `maxLines = 1` tronca con i puntini; senza tetto un'etichetta a
  capo **fa crescere** il tasto oltre l'altezza (minimo, non misura), con le righe **al centro** (R39 · P-84, come
  `FluidButton`; vale anche per `FluidGlassButtonGroupItem` con `maxLines` oltre 1). Con una riga sola il tasto non
  cambia misura: la casella del testo è la riga arrotondata al pixel, e la riga si sposta di meno di un pixel
  (`R39P84GlassButtonTwoLinesTest`).
- **`selected`**: l'accento *si unisce al materiale* (overlay accento al 36%, bordo al 45%), non lo sostituisce con un
  riempimento: sopra una foto il vetro continua a far vedere la foto. Il contrasto segue il contrasto di sistema.
- **`onLongClick`** (solo icona): il click lungo suona `longClickHaptic` (default `GestureStart`; `null` se il click
  lungo ha il suo colpo, come un menu che suona `Open` solo se si apre); dopo un click lungo non c'è `PressRelease`.
- **Bagliore Liquid.** Parte al contatto e si estende dal dito fino a riempire la capsula in circa 330 ms. Il
  contributo superficiale bianco ha un massimo di 0,76 sul chiaro e 0,88 sullo scuro, con attenuazione al filo.
  Al rilascio conserva l'estensione raggiunta e si spegne entro 500 ms. Nel `FluidGlassContainer` la stessa
  sorgente raggiunge i ponti e le lastre vicine fino a 108 dp, con salita e discesa da 300 ms. Sulle lastre
  ferme questa variazione riguarda la passata di luce. Lo spostamento e la deformazione del tasto premuto
  possono aggiornare anche il corpo. In movimento ridotto la luce resta ancorata al contatto, con raggio
  pieno e intensità attenuata.
- Lo stato disabilitato sfuma a 0,38 e smette di rispondere tenendo il materiale.
- **Stili** (`FluidGlassButtonStyle`, F6.4). `Glass` è il vetro di sempre (stessi ingressi, stessi nodi). `Clear` è il
  vetro limpido (`FluidGlass.Clear`: niente smerigliatura, scurimento del 35% sotto): sopra foto e video, con contenuto
  chiaro e marcato. `Glass(glass)` prende un `FluidGlass` qualunque: `FluidGlass.Regular.tint(c)` è la tinta di Apple (la
  tonalità resta, la luminosità segue lo sfondo, l'etichetta segue il lato del vetro), `FluidGlass.Identity` è il tasto
  senza vetro (la pressione la disegna il gesto, che cede). `Prominent` (o `Prominent(tint)`) è l'azione principale:
  la tinta resta quella scelta (l'accento di serie), e **copre quanto serve** perché l'etichetta stia ad almeno 4,5:1
  sul fondo peggiore, nero o bianco, con un margine del 5% (`fluidProminentCoverage`: 0,92 per l'accento chiaro di
  serie, 0,67 per lo scuro; l'alfa della tinta non conta). L'etichetta prende l'inchiostro che sulla tinta si legge
  meglio (il quasi nero o il quasi bianco del tema; il nero o il bianco pieni sulle tinte di mezzo tono) e **non gira**
  col fondo: il tasto pieno è lui il fondo. Sopra una foto la tinta a metà opacità scritta a mano stava a 3,90:1 e
  3,20:1 (chiusura di F2); `Prominent` sta sopra 4,5 su ogni accento della palette (`FluidGlassButtonStyleTest`).
  `Filled(fill, ink)` (4.0, F8.7b) è il tasto **pieno**: una capsula di `fill`, senza vetro (la pressione la disegna il
  gesto, che cede, come per `FluidGlass.Identity`), come il «Play» bianco col testo del colore della pagina nell'album di
  Apple Music di iOS 26.4. L'etichetta e l'icona prendono `ink` se ci fa almeno 4,5:1 (`FluidProminentLabelContrast`),
  altrimenti l'inchiostro che sul pieno si legge meglio, come `Prominent` (`fluidFilledInk`, `F8p7bFilledButtonTest`).
- **Taglia, stile e larghezza d'ambiente.** Senza `size`, `style` e `sizing` il tasto prende `LocalFluidGlassSize`,
  `LocalFluidGlassButtonStyle` e `LocalFluidButtonSizing` (di serie `Regular`, `Glass`, `Fitted`: senza un fornitore
  niente cambia). La taglia vale anche per il `FluidButton` pieno, con la sua corrispondente (R10-A2, una scala sola:
  vedi «FluidButton»). L'icona discende dalla taglia: il tasto dà a una `FluidIcon` senza `size` 0,6 del suo vetro.
  **Fogli, popover, avvisi e menu dell'host** (`FluidGlassModalHost`, `FluidGlassSheet`) riportano i tre valori a quelli
  di serie: come in iOS 27, un foglio aperto da una barra `Compact` ha i tasti `Regular`.
- **`sizing`** (solo `FluidGlassButton`): `Fitted` è largo quanto l'etichetta; `Flexible` riempie la larghezza data
  (`fillMaxWidth`), con l'etichetta al centro. In una `Row` si dà a ciascuno `Modifier.weight(1f)`: il peso lo dà la riga.

**Trappole.**

- Un `FluidGlassIconButton` **senza `contentDescription` sull'`Icon`** è muto per TalkBack: il nodo è `Role.Button` ma il
  nome viene dal contenuto.
- Il default `backdrop` dell'icona è la chrome (`currentGlassBackdrop()`), non il canvas come per `FluidGlassButton`: su
  una pagina ambientale, un tasto *icona* fuori da una barra deve ricevere `backdrop = currentCanvasBackdrop() ?: currentGlassBackdrop()` se vuoi
  la lavata e non il corpo della pagina. Il `FluidGlassButton` lo fa da sé dalla 3.0.1 (prima rifrangeva il corpo della
  pagina, con dentro se stesso).
- Il tasto non è clippato: la crescita esce dal riquadro. Un genitore con `clip` la taglia.
- Una riga di tasti tondi vicini: con 16 dp fra due dischi la crescita capata a 24 dp non li fa toccare, con meno sì.
- Tasto in una lista che scorre: `grip = FluidPressGrip.YieldsToScroll` (stessa regola di `FluidButton`).
- `Prominent` non ha uno stato `selected`: la sua pellicola è la tinta, e la selezione (accento al 36%) la coprirebbe.
- `FluidBarAction` senza menu e l'indietro di `FluidScreen` seguono la taglia d'ambiente, quelli con menu no (sono
  `Regular` scritti): non fornire `LocalFluidGlassSize` attorno a una `FluidScreen`, ma attorno alla riga che la vuole.
- Un `Icon` di Material con la taglia scritta resta della sua taglia anche in un tasto `Compact`: per seguire, `FluidIcon`.

**Non usarli quando.** Serve il pulsante pieno di una form su fondo piatto (`FluidButton`); il tasto sta in una barra di
schermata (`FluidBarAction`, che li usa); serve una pillola con più azioni (`FluidFloatingCapsule`).

### Riflesso in movimento e accessibilità

Da Android 13 il riflesso delle lastre Liquid che disegnano la luce in una passata separata può seguire
l'inclinazione. `LocalFluidGlassMotionLight` è **false di serie**. Forniscila sopra `FluidTheme` perché la finestra
condivida un ambiente. L'accelerometro si attiva alla presenza della prima lastra compatibile. Il filtro smette
di pubblicare variazioni a posa stabile. L'ascoltatore si stacca all'uscita dell'ultima lastra, in secondo piano,
in risparmio energetico, con movimento ridotto o quando l'utente spegne l'opzione.

Conserva la scelta nello stato dell'app. `fluidAppearanceSection` mostra la riga quando riceve valore e callback.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.glass.field.LocalFluidGlassMotionLight
import dev.antigravity.fluidengine.ui.theme.FluidTheme

@Composable
fun Aspetto(
  settings: EngineSettings,
  onSettingsChange: (EngineSettings) -> Unit,
  motionLight: Boolean,
  onMotionLightChange: (Boolean) -> Unit,
) {
  CompositionLocalProvider(LocalFluidGlassMotionLight provides motionLight) {
    FluidTheme(settings = settings) {
      FluidScreen(title = "Impostazioni") {
        fluidAppearanceSection(
          settings = settings,
          onSettingsChange = onSettingsChange,
          glassMotionLight = motionLight,
          onGlassMotionLightChange = onMotionLightChange,
        )
      }
    }
  }
}
```

`FluidTheme` fornisce il contrasto e il movimento di sistema. Per le anteprime si possono usare
`LocalFluidSystemContrast`, `LocalFluidReduceTransparency` e `LocalFluidMotionPolicy`. La trasparenza ridotta
aumenta l'opacità della pellicola Liquid. Il contrasto aumentato rinforza anche il contorno. Una Activity in
multi-finestra che perde il fuoco attenua i riflessi e rende il velo più pieno, con inchiostro ancora leggibile.
La tab Controlli della galleria permette di mettere alla prova le prime tre impostazioni sullo stesso tasto.

---

## FluidBarAction

**Cos'è.** L'azione della barra superiore: un `FluidGlassIconButton` Regular con l'icona nell'inchiostro del testo (28 dp, `FluidMetrics.BarIconSize`; fino alla 3.x
in tinta d'accento a 22) sul vetro condiviso della barra, quindi con un bordo fisico senza pagare un altro passaggio di sfocatura. In una barra
non si usa `FluidGlassIconButton` a mano. L'icona la mette l'app e **la taglia arriva dal posto**: `icon = FluidIcons.Share` (il set dell'engine, al tratto)
o un'icona Material, che continua a funzionare; l'accento resta a chi passa `tint` (l'azione principale, `error` per quella distruttiva). Il vetro
sta a 16 dp dal bordo (`FluidMetrics.ScreenEdgeMargin`) e a 8 dal vetro vicino (`GlassSpacing`); la freccia Indietro misura 25 dp
(`BackIconSize`) e il titolo agganciato parte a 86 dp dai bordi.

**Firma essenziale.**

```kotlin
FluidBarAction(
  icon: ImageVector,
  contentDescription: String?,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  actions: (() -> List<FluidContextAction>)? = null,   // le azioni in più: il tasto diventa il menu
  opensOn: FluidMenuOpensOn = FluidMenuOpensOn.LongPress,
  tint: Color = Color.Unspecified,                      // 4.0: Unspecified = inchiostro del testo; l'accento si chiede qui
)
```

**Uso** (da `sample`, `MenusDemo`).

```kotlin
FluidBarAction(
  icon = FluidIcons.Filled.Star, contentDescription = "Preferiti",
  onClick = { /* tocco: l'azione di sempre */ },
  actions = { demoActions },                 // tenuto premuto: il tasto diventa il menu
)
FluidBarAction(
  icon = FluidIcons.MoreVert, contentDescription = "Altro", onClick = {},
  actions = { demoActions }, opensOn = FluidMenuOpensOn.Tap,   // il tocco apre il menu; onClick non è chiamato
)
```

**Comportamento.**

- Senza `actions` è un tasto di vetro e basta.
- Con `actions` il tasto **diventa** il menu: tenuto premuto (`LongPress`, di serie) il suo rettangolo si apre nel pannello
  e il dito passa al menu (si sceglie trascinando e rilasciando); un tocco resta `onClick`, così chi non scopre il menu non
  perde niente. Con `FluidMenuOpensOn.Tap` il tocco apre il menu, `onClick` non viene chiamato (per l'azione il cui unico
  mestiere è il menu: i tre puntini, «Ordina»), e il tenuto premuto apre comunque portando il dito sul menu.
- L'apertura è **sincrona nel gesto**: il tasto si nasconde nello stesso fotogramma in cui la finestra compare sulla sua
  sagoma. Un solo `Open` (dal click lungo, e solo se il menu si apre davvero; con `Tap` è l'`haptic` del tasto).
- Dentro la barra ancorata di una pagina il tasto dichiara la posizione della sua lente e, mentre le pagine cambiano,
  spegne il proprio vetro: lo porta una superficie sola di Fluid-physics che fa diventare i tasti della pagina che esce
  quelli della pagina che arriva.

**Trappole.** Il menu ha bisogno di un host di modali in scope (`LocalFluidGlassModalHostState`): senza, `actions` non apre
niente e il tasto tiene solo `onClick`. Una lista di `actions` vuota non apre. `contentDescription = null` rende il tasto
muto; passa sempre un nome (è anche il titolo del menu per TalkBack).

**`FluidBarAction` con un contenuto tuo** (3.1.0). `FluidBarAction(contentDescription, onClick, modifier, enabled, actions, opensOn) { content }` è un overload che al posto dell'icona disegna **il tuo
contenuto**: l'avatar dell'utente, un mosaico di account, una foto. È la stessa lente, la stessa pressione e lo stesso menu, e per il menu la stessa regola: con `actions` il tasto **diventa** il menu e il menu si richiude nel tasto.
Il caso per cui esiste: l'avatar in alto a destra che apre il menu degli account.
- **Il `content` è disegnato due volte**: nel tasto, e come faccia del tasto mentre il menu si apre e si chiude (l'host lo porta lungo il primo tratto del viaggio). Quindi dev'essere **solo disegno**: un `FluidAvatar`, un
  mosaico, un'immagine già decodificata; nessun effetto collaterale (niente `LaunchedEffect` che carica, niente stato catturato che cambi mentre il menu è aperto).
- **Misure.** La lente è quella di un tasto della barra, 46 dp. Un avatar da `FluidBarActionDefaults.ContentSize` (32 dp) lascia 7 dp di vetro per lato. Il bersaglio misura 48 dp.
- **TalkBack: il nome è `contentDescription`.** Il contenuto va **muto** (un `FluidAvatar` senza `contentDescription`): un avatar che dicesse il suo nome accanto produrrebbe «Alessio Pampaloni, Account, pulsante». Senza
  `contentDescription` il tasto non ha nome, e va bene solo se è il contenuto a darlo. Nel menu la faccia non porta nomi: il tasto non c'è più e due nodi con lo stesso nome sono rumore.
- Questo overload e quello con `icon` condividono il corpo (interno): stesso comportamento, stesso albero per chi non cambia chiamata.

**Versione.** Lenti di vetro con bersaglio da 48 dp: 1.3.0; `opensOn` e il passaggio al pannello unico dei menu liquidi: 3.0
(il CHANGELOG non data l'arrivo di `actions`).

---

## glassControlSurface e fluidStaticGlassSurface

**Cos'è.** `Modifier.glassControlSurface` è «un vetro che si comporta da controllo»: ciò che sta sotto ai tasti di vetro,
e che serve per costruirne uno a mano senza riscrivere la pressione. La versione dipinta, per cui un controllo sembrava
vetro in uno screenshot e tasto in mano, non c'è più.

**Firma essenziale.**

```kotlin
@Composable
fun Modifier.glassControlSurface(
  backdrop: GlassBackdropState,
  shape: Shape = FluidCapsuleShape,
  tint: GlassTint = GlassDefaults.controlTint(),
  optics: GlassOptics = GlassDefaults.buttonOptics(),
  selected: Boolean = false,
  interactive: Boolean = true,
  depth: () -> Float = { 1f },
  frozen: () -> Boolean = { false },
  heldWhileMoving: () -> Boolean = { false },
  pressState: FluidPressState? = null,
): Modifier
```

**Comportamento.** Al contatto il vetro Liquid cresce nella geometria del campo. Il tondo da 46 dp
raggiunge 62,1 dp (×1,35). Il tasto con testo conserva il tetto di 16 dp sul lato lungo. Trascinando, la lastra
si allunga lungo la velocità e si comprime di traverso. Sul lato del dito si forma un piccolo
rigonfiamento. Il margine di cattura ospita la sporgenza e il filo segue la distanza dal nuovo contorno.
Crescita, deriva e rigonfiamento stanno nelle unità della cattura: con l'uscita del vetro ridotta (sotto Pieno, al gradino
più basso) il rigonfiamento di una superficie di Fluid-physics premuta è quello dell'uscita piena (F7.26h2; prima la
punta arrivava in pixel di layout ed era 2, 4 o 8 volte più grande, `PhysicsGelCaptureScaleTest`).
Nel `layerBlock` resta la traslazione che permette di campionare il fondale mentre il tasto si sposta.

Il contenuto ha un layer proprio. L’icona del tasto tondo cresce con il vetro e su API 31+ raggiunge una sigma visibile di 2,2 dp,
misurata sulla freccia di WWDC25 219. Il blur parte al contatto insieme alla crescita. Al distacco
si attenua subito, a circa 1,1 dp dopo 100 ms e 0,4 dp dopo 200 ms. A 333 ms l’icona è nitida. Il rilascio conserva la velocità della pressione anche se il dito si alza a metà crescita.
La taglia e la posizione passano una volta oltre il riposo. Con movimento ridotto la crescita è dimezzata,
il contorno mantiene le proporzioni e il ritorno si posa direttamente.


- `pressState`: la pressione del controllo, guidata dal suo `fluidPressable(pressState = la stessa)`. Il vetro risponde allora
  dal contatto e segue il dito anche fuori. Se è `null` il vetro segue il dito da solo e non consuma niente. Non passare lo
  stesso `FluidPressState` a due inseguitori.
- `interactive = false`: tiene il materiale, perde ogni gesto (decorativo o disabilitato), senza bisogno di un secondo
  componente più quieto.
- `depth`: peso ottico indipendente, per un controllo quasi invisibile a riposo che si ispessisce a richiesta.
- `selected`: l'accento si unisce al materiale (vedi sopra).
- `optics` di serie `GlassDefaults.buttonOptics()`: la lente di sempre a riposo, quella di LibrePods sotto il dito.

**Costruire un tasto a mano:**

```kotlin
val press = rememberFluidPressState(FluidPressFeedback.Expand)
Box(
  Modifier
    .glassControlSurface(backdrop = currentGlassBackdrop(), pressState = press)
    .fluidPressable(onClick = onClick, pressState = press, role = Role.Button),
)
```

**`fluidStaticGlassSurface`.** Per l'unico posto dove il vetro vivo non può andare: un foglio o un dialog, che la piattaforma
mette in una finestra a sé e che quindi non legge il `GraphicsLayer` di un'altra. I gradienti dipinti sono lì un ripiego
onesto, e una pessima idea ovunque esista un fondale vero. Chiaro o scuro lo decide `GlassDefaults.isDarkSurface()`;
`pressure: () -> Float` (0..1) dà la pressione.

**Trappole.** In una barra ancorata, il modificatore registra un pezzo (`FluidBarPiece`) per l'animazione fra pagine: non
metterlo in un `LazyColumn` dentro la barra.

**Versione.** `backdrop` obbligatorio e `fluidStaticGlassSurface` per la versione dipinta: 1.4.0 (BREAKING); `pressState` 2.11.0;
`frozen`/`heldWhileMoving` 2.10.0; `buttonOptics` come default e bagliore di LibrePods 3.0.

---

## FluidSegmentedControl

**Cos'è.** Il segmentato: una pista da 32 dp, le voci stampate sopra e una **goccia** di vetro che indica la scelta. Mentre
la si tiene, la goccia è una lente: la voce che le sta sotto si vede *attraverso il vetro*, in accento.

**Firma essenziale.**

```kotlin
FluidSegmentedControl<T>(
  options: List<T>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  content: (@Composable (option: T, selected: Boolean) -> Unit)? = null,   // un'icona al posto della parola
  label: (T) -> String,                                                   // obbligatoria, anche con content
)
```

**Uso** (dal `sample`, `ControlsTab`).

```kotlin
FluidSegmentedControl(
  options = listOf("Giorno", "Settimana", "Mese"),
  selected = segment,
  onSelect = { segment = it },
  label = { it },
)
```

**Comportamento.**

- **Le voci e la lente** (4.0, F8.59: il comportamento della R14, con la voce sola di F8.42). La goccia è piena a riposo
  (bianca sul chiaro, grigia sullo scuro) e porta la voce scelta. Sotto il dito diventa lente e rifrange due copie
  invisibili: il pozzetto e le voci tinte d'accento. Ogni voce che la goccia attraversa si vede quindi nella lente, in
  accento e piegata al bordo, e torna com'era quando la lente se ne va: la voce accesa è sempre quella sotto il vetro, non
  quella che il dito ha toccato. Le voci che si vedono sono **una fila sola**, sopra la goccia, con il tocco, il fuoco della
  tastiera e la lettura di TalkBack: dentro la sagoma della goccia sfumano quanto la faccia e lasciano il posto alla copia
  che la lente vede, nello stesso punto e della stessa misura, quindi una voce non si vede mai doppia
  (`F8p59SegmentedLensFramesTest`, `F8p42SegmentedPressFramesTest`). Col tasto Tab ci si ferma una volta per voce
  (`R6c4SegmentedFocusTest`).
  - F8.42 (R15) aveva tolto le voci dalla lente: la lente leggeva solo il pozzetto, e la tinta d'accento andava alla voce
    scelta, cioè a quella toccata dal dito. Sulla R16 Alessio: «i tasti sotto non reagiscono più al vetro, e il cambio non
    è più in base a dove si trova il vetro ma soltanto al dito».
  - Fino alla R14 la voce scelta era ridisegnata sopra la faccia, cresceva con la goccia e sfumava mentre la lente mostrava
    l'altra: appena toccata, la voce si sdoppiava per qualche fotogramma (R13). Ora la voce sopra la goccia non cresce, e
    dentro la goccia è la stessa fila delle altre voci.
  - L'accento nella lente è quello visto attraverso il vetro della goccia, che lo scurisce appena: in Robolectric, a
    pressione piena, 8–9 livelli RGB dal colore del tema in chiaro e 26 in scuro.
- **La pista**: una lastra statica (`GlassRole.Content`, il materiale di un gruppo di lista) dove c'è qualcosa da
  attraversare, altrimenti un pozzetto piatto; il velo `onSurface` al 7% sta sempre, perché la goccia bianca su una lastra
  chiara ha bisogno di una pista più scura per staccarsi. Altezza 32 dp, margine interno 2 dp.
- **Capsule concentriche** (dalla 4.0, R5 C9b, scelta di Alessio del 29/11: «come iOS 26»): la pista (`SegmentTrackShape`)
  e la goccia (`SegmentDropShape`) sono capsule. La pista alta 32 dp ha il raggio 16, la goccia alta 28 dp il raggio
  14 = 16 − 2: le due curve hanno lo stesso centro e il margine di 2 dp resta uguale anche alle estremità (la regola delle
  forme concentriche di Apple, raggio interno = raggio esterno − margine). Sotto il dito la goccia cresce (×78/56) e resta
  una capsula. Fino alla R5 erano rettangoli con gli angoli continui da 9 e 7 dp (le misure di iOS 13–18), accanto ai tasti
  di C9 tutti a capsula. Vale per ogni segmentato dell'engine (nei fogli, nelle card, nel selettore dei colori, nel
  «Ripeti», nella tavolozza del disegno, nello sfoglia-file); `FluidSegmentedPager` è già la pillola della barra.
- **Gesti**: un tocco su un segmento lo sceglie (`focusShape` capsula). Un dito sulla goccia la trascina; un
  dito che scende su un segmento **non scelto** e scivola di lato (superato lo slop orizzontale) si prende la goccia, che gli
  viene sotto, lo segue e **al rilascio sceglie dove si trova** («come iOS»); fermo è il tocco; in verticale è della pagina.
  Dal momento in cui la goccia prende il dito il segmento sotto non si preme più e non clicca. Al rilascio vince sempre il
  segmento su cui sta la goccia, quello che in quell'istante si vede acceso nella lente, come la pillola della tab bar e
  il segmentato di vetro di iOS 26.
- **Un dito che scende sul segmentato è del segmentato** (3.0.1): il contatto è sempre consumato, anche sulla goccia, e sulla
  goccia i cambi appena va di lato (mezzo slop). Serviva perché il back «ovunque» della pagina decide dopo i figli,
  guardando se uno ha consumato, e un trascinamento orizzontale partito sul segmento scelto portava via la pagina.
- **Aptica**: un `Tick` per ogni segmento attraversato, letto sul valore arrotondato (il dito sente nell'istante in cui la goccia
  si poserebbe lì). Crescita della goccia sotto il dito `78/56` ≈ 1,39 (non l'1,5 dei pomelli: in una pista alta quanto lei a
  1,5 coprirebbe due segmenti); con le animazioni ridotte 1 e la goccia si posa senza viaggiare.
- **Da destra a sinistra**: il layout specchia da solo i segmenti, ma la goccia si muove con una traslazione di layer e
  col dito, che non specchia nessuno: i due versi li dice `segmentedDirection` (internal, puro). Vedi il test.
- La selezione che arriva da fuori (stato ripristinato, reset di un filtro) fa viaggiare la goccia **senza** chiamare `onSelect`.
- Se `selected` non è in `options` la goccia sta sul primo segmento. Con `options` vuota non disegna niente.
- **Le voci non scelte hanno l'inchiostro pieno, ovunque** (4.0: F8.28 sopra gli sfondi vivi, R5 · F8.28b dappertutto;
  scelta di Alessio, «Pieno, come iOS»). Prendono `onSurface`, lo stesso inchiostro della scelta, come le voci non scelte
  di iOS 26: le distinguono la goccia e il peso (semigrassetto la scelta, medio le altre), non il colore. Vale sulla
  pagina, sulla lavata, sopra uno sfondo vivo, sopra un palco colorato o una foto, nei fogli e nei pop-up.
  - Prima, fuori dagli sfondi vivi, restava il grigio del tema (`onSurfaceVariant`), fatto per il testo secondario della
    pagina piatta: 4,2:1 sul pozzetto chiaro (ruota-timer, capsula-data), 3,5:1 sulla lavata verde in scuro (Liste e campi), 4,0–4,3:1 in «Testo ricco» nella sua pagina in scuro, 2,3–2,6:1 in chiaro e 1,3–1,6:1 in scuro sul palco colorato di «Tutto in vetro». Ora 14,3:1 in chiaro e 14,9:1 in scuro sulle pagine normali, 7,2:1 sulla lavata in scuro, 8,2–8,8:1 in «Testo ricco» in scuro, 6,0:1 sulla pagina tinta dalla copertina (`R5C6SegmentedTest`).
  - Sull'aurora (F8.28) il grigio scendeva a 2,8–3,3:1 in chiaro e a 1,6–2,3:1 in scuro; pieno misura 9,4–11,3:1 in
    chiaro e 3,2–4,7:1 in scuro. In scuro sotto la pista c'è un verde acqua di luminanza media, dove nemmeno il bianco
    arriva a 4,5:1; all'85%, l'inchiostro del testo secondario sul vetro, una pagina alta scendeva a 2,8:1.
  - **Sopra un palco acceso, in scuro, il solo inchiostro non basta**: sul gradiente di «Tutto in vetro» il bianco sulla
    lastra arancio fa 2,6–3,3:1 (in chiaro 7,5–8,7:1). Per salire servirebbe una pista più scura sopra i
    fondi accesi: è una domanda aperta (rapporto di R5 · C6).
  - La posizione della voce resta ferma anche mentre la goccia cresce. Il peso segue il segmento più vicino alla goccia,
    nella fila che si vede e nella copia che legge la lente.
- **Le voci lunghe** (4.0, R5; w4 opus 1). La voce sta su una riga e non va mai a capo: prima si rimpicciolisce un poco,
  a mezzi punti fino a 11 sp (`SegmentLabelMinFontSize`, come l'etichetta sotto l'icona di `FluidButton`), poi finisce coi
  puntini. Fino alla 4.0 andava a capo dentro una pista alta 32 dp e la riga in più spariva con la parola, senza puntini:
  «Wi-Fi senza internet» si leggeva «Wi-Fi senza», «Senza NAS» «Senza», «Caricamento» «Caricament».

**Trappole.**

- **`content` è composto due volte** (la fila che si vede e la copia d'accento che la lente legge): deve essere
  un'immagine di un segmento e non il posto dove far partire un lavoro. Con `content` la `label` diventa il
  `contentDescription`: serve ancora.
- **Poche voci corte** (la regola in [regole.md](../regole.md), «Un segmentato tiene poche voci corte»). I segmenti sono
  pesi uguali (`weight(1f)`), l'etichetta è una riga `bodySmall` (13 sp) con 6 dp di padding. A 360 dp, sulla pagina, la
  parola ha 146 dp con due voci, 93 con tre, 67 con quattro, 51 con cinque (in una card 16 dp in meno per lato): con
  quattro voci circa otto lettere, perché devono stare intere anche col testo al 130%. Al più quattro voci, cinque solo
  per sigle o numeri. Una voce che non entra scende fino a 11 sp e poi prende i puntini: è una rete, non un modo di
  scrivere le voci.
- Costa: per un controllo di 32 dp due registrazioni (`rememberGlassBackdrop(blurRadius = 0.dp)` × 2, il pozzetto e le
  voci d'accento) più la lastra, e una fila di voci composta in più. Mentre la goccia è premuta la fila delle voci si
  ridisegna a ogni fotogramma (due passate, quella dentro la goccia in un layer); a riposo niente. È il prezzo scelto per
  la lente; vale per un segmentato per schermata, non per uno per riga di lista.
- `options.indexOf(selected)`: due opzioni uguali per `equals` sono lo stesso segmento.
- Fu un difetto (corretto in 3.0): da destra a sinistra la goccia si traslava nel verso sbagliato
  e il trascinamento andava al contrario. Oggi lo dicono `segmentedDropTranslation` e `segmentedDragDelta`.
- Fu un difetto (corretto in 4.0, R5 · w4 opus S1): col vetro senza shader (sotto Android 13, o un driver che li rifiuta)
  un segmentato in una `FluidCard` opaca più in basso nella pagina, come i due del Touch Lab, mostrava solo la goccia con
  la voce scelta: pista e voci non scelte non si disegnavano (1,00:1, anche sulla strada di Android 12). La goccia leggeva
  la pista vera, che così diventava un layer a parte disegnato in due posti (sulla pagina e nella cattura della goccia).
  Ora la goccia legge copie invisibili (il pozzetto e le voci d'accento), e la pista è un nodo qualunque.

**Non usarlo quando.** Le voci non stanno intere a 360 dp col testo al 130%, o sono più di quattro: una scelta che
cambia la vista della pagina va nel menu di un tasto della barra (`FluidBarAction` con `actions`), una preferenza in
righe con la spunta (`FluidChoiceRow`), contenuti da sfogliare in `FluidSegmentedPager`. Le voci si accendono insieme
(`FluidChip`); sono schede di navigazione (`FluidTabBar`, `FluidFloatingTabBar`).

**Versione.** Goccia e pista di vetro: 3.0 (fase 9); dito scivolato da un altro segmento: 3.0; contatto sempre consumato: 3.0.1;
da destra a sinistra corretto: 3.0; voci non scelte leggibili sopra uno sfondo vivo: 4.0 (F8.28); voci non scelte
nell'inchiostro pieno ovunque, voci lunghe rimpicciolite e coi puntini invece che tagliate: 4.0 (R5 · C6); una voce sola
mentre la goccia si apre: 4.0 (F8.42); la lente che torna a leggere le voci, e al rilascio la voce sotto la lente: 4.0
(F8.59).

---

## FluidChip

**Cos'è.** La pillola di filtro. Dove un segmentato non può stare: le opzioni non entrano su una riga, o più d'una può
essere accesa. Dalla 3.0 (fase 9) è un **tasto di vetro** dove c'è qualcosa da attraversare (canvas di pagina, foglio,
barra), la stessa lastra di `FluidGlassButton`; dove no, la pastiglia opaca di sempre.

**Firma essenziale.**

```kotlin
FluidChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  leading: (@Composable () -> Unit)? = null,   // icona 15 dp
  selectable: Boolean = true,                  // false = chip d'azione, senza stato di selezione (R39 · A11-E18)
)
```

La firma senza `selectable` resta pubblica e visibile accanto a questa: le chiamate di prima, anche con l'icona come
lambda finale (`FluidChip("Filtri", acceso, onClick) { FluidIcon(…) }`), compilano e si comportano come prima. Chi
scrive `selectable` passa l'icona per nome (`leading = { … }`).

**Uso** (da `ControlsTab`).

```kotlin
LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
  items(listOf("Tutti", "Letti", "Da leggere")) { option ->
    FluidChip(label = option, selected = chip == option, onClick = { chip = option })
  }
}
```

**Comportamento.**

- Alto almeno 48 dp (`defaultMinSize(minHeight = 48.dp)`), padding 14 × 6 dp, etichetta `bodyMedium` Medium su **una riga**.
- **Su vetro**: il chip scelto ha l'accento *dentro il materiale* (non un riempimento opaco), etichetta `onPrimaryContainer`;
  non scelto `onSurface`. Pressione e aptica sono quelle dei tasti: cresce, segue il dito, tre colpi.
- **L'etichetta segue il lato del vetro** (dalla 4.0, R10-A), come nei tasti di vetro: il vetro del chip non scelto gira
  sopra un fondo acceso al buio (o scuro in chiaro), e l'etichetta prende l'inchiostro dell'altro lato (il quasi nero sul
  vetro chiaro, il quasi bianco sul vetro scuro). Fino alla R10 il volto del chip rimetteva sopra il colore del tema: al
  buio «Recenti» sul palco arancio di «Tutto in vetro» restava bianca sul vetro diventato pesca, quasi illeggibile
  (`R10aRitocchiTest`). Con F8.91b il chip scelto riceve l'inchiostro insieme alla tinta. Sul nero e sul bianco vale 4,5:1.
- **Opaco** (senza fondale o sotto API 31): scelto = `primary` con testo `onPrimary`; non scelto = velo `onSurface` al 6%,
  testo `onSurface`; i colori passano con `FluidMotion.color(200)`.
- **Cede il dito alla fila** (`YieldsToScroll`): in una `LazyRow` che scorre il chip si scioglie e non clicca; un tocco
  clicca una volta, con i tre colpi.
- Semantica: `Role.Button` e `selected`. Non è un `Checkbox` né un `RadioButton` per TalkBack.
- **Il chip d'azione** (dalla 4.0, R39 · A11-E18 di Archive e N-E1 di PampAI): un chip che **fa una cosa** («Apri Meteo»,
  «Sposta in…») non ha uno stato da dire. Con `selectable = false` il nodo è un tasto (`Role.Button`, si tocca) **senza
  `selected`**: TalkBack non dice «non selezionato» e il dump di accessibilità non mostra più `[unchecked]`. `selected`
  resta l'aspetto (il chip acceso si disegna acceso). Sul vetro e sulla pastiglia opaca. Di serie (`selectable = true`)
  il chip è il filtro di sempre. I chip che aprono un menu (`FluidFilterChips`) restano filtri: «Filtri · 2» acceso dice
  «selezionato» quando un filtro è attivo. `R39A11E18ActionChipTest`.
- **In una riga che scorre** (`Row` + `horizontalScroll`, R39 · M-152 di Pampa Mail): nelle prove il chip è
  nell'albero di TalkBack, visibile e con l'etichetta disegnata già dal primo fotogramma, sulla pagina, sul canvas di
  vetro e nella capsula flottante, col vetro vero e col ripiego (`R39M152ChipScrollRowTest`). L'etichetta vuota vista
  nella barra di Mail («Sposta in…») **non si riproduce in Robolectric**: va guardata sul dispositivo.

**Trappole.** Non c'è un parametro `haptic` né `grip`. Il chip cede il dito **ovunque** stia, anche fuori da una riga:
un dito che parte su di lui può far scorrere la pagina (a differenza di un pulsante, che la tiene ferma).

**Non usarlo quando.** Una scelta esclusiva di 2-4 voci corte (`FluidSegmentedControl`); un'azione isolata
(`FluidGlassButton`). Un'azione che sta in una fila di filtri o di pillole va bene come chip, ma con `selectable = false`.
`FluidQuickAction` è deprecato e delega a `FluidChip(selected = false, selectable = false)`.

**Versione.** Tasto di vetro: 3.0 (fase 9); cede il dito: 3.0; cresce col contenitore: 2.11.0; chip d'azione
(`selectable`): 4.0 (R39).

---

## FluidColorDot, FluidHairline, FluidRowValue

**`FluidColorDot(color, selected, onClick, label, modifier, size = 30.dp)`** — un cerchio per scegliere un colore d'accento.
Il bersaglio è `max(48 dp, size + 10 dp)`; il selezionato ha un anello a 4 dp dal bordo (1,5 dp di tratto, opacità `0,55` di
`onSurface`, scelta perché il contrasto finale sia almeno 3:1 sulle superfici chiara e scura) che sfuma in 180 ms. Semantica
`Role.RadioButton` + `selected`, nome = `label`. Cede il dito alla fila (`YieldsToScroll`). Un selettore è una riga di questi
in una `Row`/`LazyRow`.

**`FluidHairline(modifier, startInset = 0.dp, color = onSurface al 10%)`** — il filetto da 0,5 dp: una larghezza vera su ogni
schermo dell'app, ed è quello che disegna iOS. A tutta larghezza (`fillMaxWidth`); `startInset` lo fa partire dopo l'icona
di una riga.

**`FluidRowValue(text, modifier)`** — il valore (numero o testo) sul bordo destro di una riga di impostazioni: `bodyLarge`,
colore `onSurfaceVariant`, una riga. Mai nell'accento: il valore è informazione e la cosa che si tocca è la riga.

**Non usarli quando.** Un valore che si cambia sul posto (`FluidSlider`, `FluidSegmentedControl`); una divisione fra righe di
un gruppo (la lista ci pensa da sola: `FluidListGroup`).

---

## FluidTextField e FluidTextEdit

**Cos'è.** Il campo di testo. Il campo con contorno di Material ha un'etichetta che sale nel bordo, una linea indicatrice e un cambio di colore
al fuoco: tre parti in movimento per dire «qui si scrive». iOS gli dà un rettangolo pieno e quieto e lascia che sia il cursore a parlare.
L'unica interazione che il campo aggiunge è il tasto che svuota, che compare solo se c'è qualcosa da svuotare.

**Due forme.** `FluidTextField(value: String, …)`: comoda per un campo che vuole solo il testo (la selezione vive dentro, il chiamante
vede una stringa; muovere il cursore non è un valore nuovo). `FluidTextField(value: TextFieldValue, …)`: per chi ha bisogno del cursore (un
editor con i pulsanti di formattazione, che devono scrivere *dove* si sta scrivendo) — la prima è un guscio della seconda.

**Firma essenziale.**

```kotlin
FluidTextField(
  value: String,                               // oppure TextFieldValue
  onValueChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  label: String? = null,                       // sopra il campo, non dentro
  enabled: Boolean = true,
  readOnly: Boolean = false,
  singleLine: Boolean = true,
  minLines: Int = 1,
  maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
  isError: Boolean = false,
  supportingText: String? = null,
  minHeight: Dp = FluidTextFieldDefaults.MinHeight,   // 40 dp (dalla 4.0; prima 44)
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  showClearButton: Boolean = singleLine,
  secret: Boolean = false,
  leading: (@Composable () -> Unit)? = null,   // icona 18 dp
  trailing: (@Composable () -> Unit)? = null,  // slot 24 dp
)
```

**Uso** (dal `sample`, `ControlsTab` e `GapsDemo`).

```kotlin
FluidTextField(value = query, onValueChange = { query = it }, placeholder = "Cerca")

FluidTextField(
  value = key, onValueChange = { key = it },
  label = "Chiave di accesso", placeholder = "Incolla la chiave",
  secret = true,                               // puntini + occhio; niente tasto «cancella»
)

FluidTextField(
  value = notes, onValueChange = { notes = it },
  label = "Note", minLines = 4,                // minLines > 1 = campo a più righe, anche col singleLine di serie
)
```

**Comportamento.**

- **Aspetto**: un pozzo (riempimento) con angoli continui di `FluidRadius.Control` (12 dp), altezza minima `minHeight` (44 dp), padding 12 × 10
  dp, testo `bodyLarge` in `onSurface`, **cursore dell'accento**. L'etichetta, se c'è, è `bodyMedium` `onSurfaceVariant` sopra il campo; il
  `supportingText` (se non vuoto) è `bodySmall` sotto, in `error` se `isError`.
- **Il pozzo sul vetro è opaco, per scelta.** Su una pagina opaca una velatura al 6% di `onSurface` si legge come un incavo. Dentro un pannello
  di vetro (`LocalFluidCanvasIsGlass`) sotto non c'è una superficie piatta ma la pagina dell'app trasmessa a metà: la stessa velatura si modula
  con lei e il campo vuoto diventa una finestra sulla lista dietro (misurato: la luminanza in una casella costante andava da 175 a 215). Quindi
  sopra il vetro il pozzo è un fondo *opaco*, del colore del pannello (`GlassDefaults.glassFilm()`) scurito del 18% verso `onSurface` (misurato:
  un decimo lo lasciava sei punti sotto il pannello, meno stacco di prima; 18 centesimi danno circa 210 contro i 230 del pannello). Con
  `isError` sul vetro il pozzo tende al `error` per 22%, su pagina piatta è `error` al 10%.
  **In scuro il pozzo sul vetro è un incavo, non una piastra** (R39 · M-175, `fluidTextFieldWellColor`): la pellicola va verso il **nero** del 40% (`FluidTextFieldDarkRecess`), non verso `onSurface`; prima si **schiariva**
  (`#5C5C61` sulla pellicola di un gruppo), cioè un riquadro più chiaro del pannello che non sembrava un campo e col segnaposto a 2,88:1. In chiaro resta com'era (pellicola verso `onSurface` del 18%). Vale uguale dentro un
  `FluidListGroup` (che mette il canvas a vetro) e fuori; il campo a codice e quello della password usano la stessa funzione, quindi seguono.
- **Segnaposto**: appare solo con testo vuoto, `bodyLarge` `onSurfaceVariant`; a una riga si tronca con i puntini (3.0.4), non va a capo né
  allarga il campo.
  **Si legge a 4,5:1** contro il suo pozzo, in chiaro e in scuro, dentro e fuori da un gruppo (R39 · M-175, `fluidTextFieldPlaceholderColor`): se `onSurfaceVariant` ci arriva già resta com'è; altrimenti si porta **del minimo che serve**
  verso `onSurface` (o verso nero e bianco se nemmeno quello basta), quindi resta lo stesso grigio, solo più netto. Sul vetro vero (`useRealGlass`, il pozzo non è un colore piatto) non cambia.
- **Tasto che svuota**: un cerchio disegnato (17 dp, nella casella da 28 dp) con una croce, `onSurface` al 28%; area di tocco da 48 dp che non
  occupa spazio. Compare (dissolvenza + scala da 0,6) solo con testo non vuoto e campo abilitato; per TalkBack è un pulsante col nome
  `FluidLabels.clear` («Cancella»). Appare solo se `showClearButton && oneLine && !secret`: `showClearButton` di serie segue `singleLine`, ma
  un campo con `minLines > 1` non è «a una riga» e non lo ha.
- **Righe**: `singleLine` di serie è vero, e con `singleLine` il campo di testo ignora `minLines`; per questo chi chiede `minLines > 1` ottiene un
  campo a più righe anche senza togliere `singleLine` (i campi «descrizione», «dettagli» uscivano alti una riga). `maxLines` ≤ 1 o < `minLines`
  è trattato come nessun tetto.
- **`secret`** (3.0): il testo è puntini e a destra un occhio lo mostra e lo nasconde. Parte nascosto a **ogni** composizione (non ricorda di
  essere stato mostrato: una rotazione o il ritorno da un'altra app non rimette in chiaro una password); non ha il tasto che svuota (due tasti
  piccoli accanto sono il modo più rapido per scoprire quale dei due si è colpito: un segreto si riscrive); tastiera di serie quella delle
  password senza correzione (`keyboardOptions` la sostituisce, se la passi). L'occhio (24 dp, cresce sotto il dito) dice a TalkBack cosa farà,
  non cosa è (`FluidLabels.showSecret` / `hideSecret`). Per chi legge lo schermo il campo resta una password anche dopo l'occhio: la fissa la
  libreria di testo quando nasce nascosto, e un segreto mostrato resta un segreto. Se c'è `trailing`, sta prima dell'occhio. Mascherato usa
  `PasswordVisualTransformation` e ignora la tua `visualTransformation`.
- **Slot `trailing` da 24 dp** (non 18): è l'altezza che il contenuto di un campo da 44 ha comunque (44 meno i 10 dp di margine sopra e sotto),
  quindi il campo non cresce, e un'icona di 24 dp ci sta intera. MyCloud si era scritto un suo «Mostra»/«Nascondi» perché a 18 dp il bersaglio
  era troppo piccolo.
- **String ↔ `TextFieldValue`**: la forma a `String` tiene la selezione e la composizione IME in uno stato locale e il testo è sempre quello del
  chiamante; se il chiamante cambia il testo da fuori la selezione locale si tiene e il campo la riporta nei limiti da solo.

**`FluidTextEdit`** — le operazioni di un editor semplice, **sul valore** (pure: `TextFieldValue` dentro, `TextFieldValue` fuori, si provano in
JVM). Esistono perché un pulsante «grassetto» che appende `**` in fondo al testo è peggio di nessun pulsante: chi scrive ha il cursore in un punto
preciso.

| funzione | cosa fa |
|---|---|
| `FluidTextEdit.insert(value, snippet)` | mette lo snippet al posto della selezione, o al cursore, e lascia il cursore dopo |
| `FluidTextEdit.wrap(value, prefix, suffix = prefix)` | avvolge la selezione e la **tiene selezionata** (un secondo tocco può avvolgerla ancora); senza selezione mette la coppia e il cursore in mezzo |
| `FluidTextEdit.toggleLinePrefix(value, prefix)` | mette `prefix` (`# `, `- `, `> `) all'inizio della **riga del cursore**, in qualunque punto stia, o lo toglie se c'è; la selezione si sposta di quanto aggiunto/tolto e non va mai prima dell'inizio riga |

```kotlin
var text by remember { mutableStateOf(TextFieldValue("")) }
FluidTextField(value = text, onValueChange = { text = it }, singleLine = false, minLines = 6)
Row {
  FluidGlassIconButton(onClick = { text = FluidTextEdit.wrap(text, "**") }) { Icon(Icons.Rounded.FormatBold, contentDescription = "Grassetto") }
  FluidGlassIconButton(onClick = { text = FluidTextEdit.toggleLinePrefix(text, "# ") }) { Icon(Icons.Rounded.Title, contentDescription = "Titolo") }
  FluidGlassIconButton(onClick = { text = FluidTextEdit.insert(text, "---\n") }) { Icon(Icons.Rounded.HorizontalRule, contentDescription = "Linea") }
}
```

**Trappole.**

- **Il tasto «cancella» compare anche con `readOnly = true`** (la condizione è `value.text.isNotEmpty() && enabled`, non guarda `readOnly`) e
  chiama `onValueChange("")`: un campo in sola lettura con testo mostra un tasto che, toccato, chiede di svuotarlo. Passa `showClearButton = false`
  per un campo `readOnly`.
- `isError` colora il pozzo e il testo di supporto ma il codice non imposta nessuna semantica d'errore per TalkBack: lo dice il testo di supporto,
  se lo scrivi.
- L'etichetta e il segnaposto sono due `Text` accanto al campo, non il suo nome accessibile: il codice non li collega al nodo di testo. Per un campo
  senza altre indicazioni, verifica con TalkBack.
- `FluidTextField` è a tutta larghezza (`fillMaxWidth`); `modifier` è sulla `Column` che contiene etichetta, campo e testo di supporto, non sul solo
  campo.
- `FluidTextEdit.insert`/`wrap` ricostruiscono un `TextFieldValue` nuovo: la composizione IME in corso si perde (come ogni inserimento da fuori).

**Le misure di Apple (4.0, F6.6).** Il campo pieno di iOS 27 nel contenuto (la ricerca sotto il titolo grande di Podcast, sessione 278 di WWDC26,
11:15, misurata al pixel in 4K a 3,67 px/pt) è una **capsula alta 40 pt**, 18 livelli sotto la pagina bianca (il `tertiarySystemFill` di UIKit), col
testo da 17 pt, l'icona a 13 pt dal bordo e il testo a 37. Il campo a una riga ora è quello: **capsula da 40 dp** (`FluidTextFieldDefaults.MinHeight`),
margini di 8 dp sopra e sotto e 12 ai lati (icona a 12, testo a 38), riempimento `onSurface` all'**8% sul chiaro e al 12% sullo scuro** (prima un
rettangolo di 44 dp, raggio 12, velo del 6%). Su più righe (`singleLine = false` o `minLines > 1`) è un rettangolo arrotondato col raggio della
capsula a una riga (`FluidTextFieldDefaults.MultilineRadius`, 20 dp). Sopra un vetro il pozzo opaco resta quello di prima in chiaro; in scuro è un incavo (R39 · M-175, vedi «Il pozzo sul vetro»). Lo slot a destra resta di
24 dp: è il contenuto di un campo da 40 meno gli 8 dp sopra e sotto. Un'app che voleva i 44 dp li chiede con `minHeight = 44.dp`.

**Non usarlo quando.** Una ricerca (`FluidSearchField`: lente, crocetta, contatore dei risultati e frecce); un valore fra pochi scelti
(`FluidSegmentedControl`, `FluidSlider`).

**Versione.** `FluidTextField` a `TextFieldValue` e `FluidTextEdit`: 1.32.0; `minLines > 1` = più righe: 2.5.2; `secret` e slot a 24 dp: 3.0; parole
dell'occhio da `FluidLabels`: 3.0.1; nome per TalkBack del tasto che svuota (`FluidLabels.clear`, «Cancella») e segnaposto a una riga troncato: 3.0.4;
capsula da 40 dp e riempimento di Apple (`FluidTextFieldDefaults`): 4.0.0 (F6.6).

---

## FluidStepper

Usa `FluidStepper` per modificare un numero intero a piccoli passi. L'app mantiene il valore e lo mostra accanto
alla capsula. `range` chiude i due estremi, `step` regola l'incremento e `repeatOnHold` consente la ripetizione.

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidRowValue
import dev.antigravity.fluidengine.ui.fluid.FluidStepper
import dev.antigravity.fluidengine.ui.theme.FluidListRow

@Composable
fun RigaCopie() {
  var copies by remember { mutableIntStateOf(1) }
  FluidListRow(
    title = "Copie",
    subtitle = "Da 1 a 10",
    disclosure = false,
    badge = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidRowValue(copies.toString())
        FluidStepper(value = copies, onValueChange = { copies = it }, range = 1..10, label = "Copie")
      }
    },
  )
}
```

**Comportamento.**
- **Forma e taglia di Apple**: capsula di 94 × 32 dp, le misure di `UIStepper` (documentate da UIKit fino a iOS 18; iOS 26 lo mette fra i controlli
  da rivedere senza dire come, R1 K6: fiducia media). Due metà uguali, un filo verticale fra le due (1 × 18 dp), i segni disegnati (13 dp, tratto 2 dp).
- **È un controllo di vetro** dove c'è qualcosa da attraversare (il canvas di una pagina ambientale, un foglio, una barra: la regola di `FluidChip`):
  la stessa lastra di `FluidGlassButton`, con **la pressione e la luce del dito del vetro** (cresce, si piega verso il dito, si accende dal punto di
  contatto: una `FluidPressState` sola per il vetro e per il tocco). Il punto acceso è quello del dito, quindi sta sulla metà toccata. Su una pagina
  piatta (o sotto API 31) è la pastiglia opaca nel grigio di riempimento dei campi, che cresce sotto il dito allo stesso modo.
- **Tenuto premuto ripete** (`UIStepper.autorepeat`, di serie in Apple): dal click lungo un passo ogni 150 ms, poi 100 e, dopo venti passi, 50 (a
  occhio: Apple non dà i tempi). Ogni passo ripetuto è un `Tick`. Se la lista prende il dito per scorrere, la ripetizione smette. Tenuto fermo
  su «+» il valore sale finché il dito è giù. `FluidStepperHoldTest` verifica la ripetizione nel vetro e nella pastiglia
  opaca con eventi Compose e orologio virtuale.
- **Ai capi** la metà che non può andare oltre si spegne (il segno al 30%) e non fa niente. Il conto è in `Long`: un passo da `Int.MAX_VALUE` non gira;
  un valore fuori da `range` ci torna al primo passo.
- **Per TalkBack** è un nodo solo: il nome (`label`), il valore come stato (`valueText`) e le azioni «aumenta» e «diminuisci» (le parole di
  `FluidLabels.dateTimeIncrease`/`dateTimeDecrease`), solo quando c'è un passo da fare.
- Il **valore non lo mostra**: in Apple sta a sinistra dello stepper, nella riga. Mettilo con `FluidRowValue`.

**Trappole.** La capsula è alta 32 dp e il tocco è quello (sotto i 48 dp di Android, come il segmentato): lo stepper sta nel `badge` di una riga, che
ha già la sua altezza. Il valore è dell'app: se non lo aggiorna, lo stepper chiede ogni volta lo stesso passo. `step` deve essere positivo.

**Non usarlo quando.** Il valore va da un capo all'altro di un intervallo grande (`FluidSlider`); si scrive (`FluidTextField` con
`KeyboardType.Number`).

---

## FluidTokenField e FluidSuggestionRow (Fase 1 di Pampa Mail, 3.1.0)

**Cos'è.** Il campo che trasforma ciò che si scrive in **gettoni**: i destinatari di un messaggio, le etichette di una nota, i partecipanti di un evento. Cresce **nella pagina** (a più righe, senza limite verticale interno:
va dentro lo scroll del chiamante), ogni gettone è un bersaglio da 48 dp, e **non sa che cosa sia un gettone valido**: la validazione, la normalizzazione e la deduplica sono dell'app. File: `FluidTokenField.kt`.

**Firma essenziale.**
```kotlin
FluidTokenField(
  value: FluidTokenFieldValue,                         // tokens, draft (TextFieldValue), selectedTokenId
  onValueChange: (FluidTokenFieldValue) -> Unit,
  createToken: (text: String, existing: List<FluidToken>) -> FluidToken?,   // valida, normalizza, deduplica; null = rifiuta
  modifier, label = null, placeholder = null,
  separators: Set<Char> = FluidTokenFieldDefaults.Separators,               // virgola, punto e virgola, a capo
  enabled = true, keyboardOptions = KeyboardOptions.Default,
  onEditToken: ((FluidToken) -> Unit)? = null,
  suggestions: List<FluidTokenSuggestion> = emptyList(), onSuggestionClick: (FluidTokenSuggestion) -> Unit = {},
  inputFocusRequester: FocusRequester? = null,         // R39 · M-155: il fuoco nel campo di testo, a richiesta dell'app
)
FluidToken(id, label, isError = false, detail = null)  // id unico, deciso dall'app; detail = cosa TalkBack legge dopo label
FluidSuggestionRow(title, subtitle = null, leading = null, onClick, modifier, enabled = true, selected = false)
```

**Comportamento.**
- **Si conferma solo una porzione terminata da un separatore**, mai durante la composizione della tastiera (IME): `FluidTokenFieldDefaults.update` non conferma mentre c'è una composizione. Invio, la perdita di fuoco o
  un incolla esplicito di una lista completa chiedono anche il resto (`commitRemainder`). Il separatore di serie è virgola, punto e virgola e a capo; **non lo spazio**, che aggiungi tu solo per domini senza nomi composti («Anna Rossi»).
- **`createToken` vede anche i gettoni appena aggiunti** nella stessa passata, quindi la deduplica è interamente dell'app (incollare «a@x.it, a@x.it» si deduplica se la tua funzione lo decide). `null` **conserva il testo
  rifiutato**, separatore compreso: nessun dato non riconosciuto va perso in silenzio.
- **Un gettone non valido** (`isError = true`) resta, col colore d'errore (`errorContainer`). Lo decide l'app: `createToken` può restituirlo non valido invece di `null`. Per TalkBack il gettone dice «non valido» (`FluidLabels.tokenInvalid`, errore semantico),
  quindi il segnale non è solo il colore. **A vista ha anche un segno** (dalla 4.0, R39 · M-154 di Pampa Mail): l'icona ⓘ
  d'errore da 16 dp prima dell'etichetta, nel colore del testo del gettone, per chi non distingue il rosso; TalkBack non
  la legge (dice già «non valido»). Il gettone non valido è largo 22 dp in più. Ogni gettone ha anche la sua «x» da 48 dp per rimuoverlo.
- **TalkBack legge il nome e il `detail`** del gettone (dalla 4.0, R39 · M-155): con `FluidToken(id, "Anna", detail =
  indirizzo)` legge «Anna, indirizzo», così due «Anna» si distinguono. A vista il gettone mostra solo `label`. Senza
  `detail` (di serie) legge solo `label`, come prima. `FluidToken` non è più una `data class` (come `FluidSearchSpec`):
  `copy`, `componentN`, uguaglianza e testo ci sono a mano, e la `copy` di prima tiene il `detail`.
- **Il fuoco nel campo, a richiesta dell'app** (dalla 4.0, R39 · M-155): passa un `FocusRequester` in
  `inputFocusRequester` e `requester.requestFocus()` porta il fuoco e il cursore nel campo di testo, per esempio dopo un
  indirizzo non valido scritto con la tastiera fisica. Null (di serie): il campo usa un suo `FocusRequester`, com'era.
- **Col testo grande il campo va sotto i gettoni** (dalla 4.0, R39 · M-155): il campo di testo è largo almeno quanto il
  segnaposto su una riga (mai meno di 80 dp, al più la riga intera), quindi quando il segnaposto non sta accanto
  all'ultimo gettone il campo va sulla riga sotto, invece di spezzare il segnaposto su più righe. Quando ci sta, resta
  accanto come prima.
- **Cancellazione in due tempi**: la prima pressione di cancella, a bozza vuota, **seleziona** l'ultimo gettone (bordo da 1,5 dp, non solo colore); la seconda lo rimuove. Con testo o una composizione in corso, cancella agisce
  sul testo. Per osservare `deleteSurroundingText` della tastiera a input vuoto il campo mette una **sentinella invisibile** (zero-width space) in testa all'editor, nascosta dalla trasformazione visiva: `FluidTokenFieldValue.draft`
  è la bozza **senza** sentinella, e il cursore dell'app non la vede.
- **Suggerimenti in pagina, non a comparsa.** `suggestions` sono dati della query corrente, pilotati dall'app: l'app scarta le risposte obsolete e gestisce caricamento ed errore. Compaiono sotto il campo come
  `FluidSuggestionRow` (`FluidTokenSuggestion(id, title, subtitle, leading)`); le frecce su/giù ne scelgono uno, Invio lo accetta **senza spostare il fuoco dall'input**, e le righe non prendono fuoco (`canFocus = false`):
  la tastiera non si chiude mentre si sceglie. L'`id` stabile evita che un aggiornamento della lista faccia scegliere un'altra riga.
  Un suggerimento **si tocca, non si spunta** (dalla 4.0, R39 · M-155): `FluidSuggestionRow` è un tasto senza stato di
  selezione, e TalkBack non dice più «non selezionato»; `selected` resta l'aspetto della riga scelta con le frecce.
- **`onEditToken`** (opzionale): se c'è, toccare un gettone lo rimette in modifica; l'app decide se rimuoverlo e mettere la sua etichetta nella bozza. Per TalkBack ogni gettone ha le azioni «modifica» (se c'è
  `onEditToken`) e «rimuovi» (`FluidLabels.tokenEdit`, `FluidLabels.tokenRemove`).
- Il pozzo del campo, su un canvas di vetro, è la pellicola del vetro scurita in scuro (verso il nero, R39 · M-175) e schiarita in chiaro (`glassFilm` verso `onSurface`); su pagina piatta un velo di `onSurface`.

**Stato e salvataggio.** `FluidTokenFieldValue(tokens, draft, selectedTokenId)` è un **valore**: lo stato lo tiene l'app (un ViewModel o `rememberSaveable(stateSaver = FluidTokenFieldValue.Saver)`). Il `Saver` salva anche il
cursore, gli errori e la selezione del gettone. Legge anche le bozze della R38, che non avevano `detail`.
Se il salvataggio è illeggibile il campo riparte vuoto. La composizione IME è transitoria e non si ripristina dopo la morte del processo.

**Trappole.** Gli id dei gettoni devono essere **unici e stabili** (sono le chiavi della `FlowRow`). Separatori sintattici dentro nomi composti («Rossi, Anna» da una rubrica) richiedono una policy dell'app **prima**
dell'inserimento: il campo spezza dove trova un separatore. La validità la stabilisce l'app e può cambiare dopo (un indirizzo che il server rifiuta): aggiorna `isError`, non cancellare il gettone. Non c'è limite verticale: dentro
una `LazyColumn` va in un `item`, non come figlio con altezza fissa.

**Non usarlo quando.** Il valore è uno solo (`FluidTextField`) o la scelta è chiusa e piccola (`FluidChip`, `FluidSegmentedControl`).

## Token, costanti, Defaults

**`FluidButtonDefaults`**

| funzione | `Large` | `Medium` | `Small` |
|---|---|---|---|
| `height(size)` | 50 dp | 42 dp | 32 dp |
| `horizontalPadding(size)` | 22 dp | 18 dp | 14 dp |
| `shape(size)` | `ContinuousCornerShape(14.dp)` | `ContinuousCornerShape(12.dp)` | `FluidCapsuleShape` |

**`FluidGlassSize`** (`lens`, `buttonHeight`, `touchTarget`, `iconSize`)

| | `lens` | `buttonHeight` | `touchTarget` | `iconSize` |
|---|---|---|---|---|
| `Compact` | 40 dp | 40 dp | 48 dp | 24 dp |
| `Regular` | 46 dp | 48 dp | 48 dp | 28 dp |
| `Large` | 54 dp | 54 dp | 54 dp | 32 dp |

**Dal tema**: `FluidRadius.Control` = 12 dp (il pozzo del campo), `FluidCapsuleShape`. **Parole**: `FluidLabels.clear`, `showSecret`, `hideSecret`.

Costanti non pubbliche che conviene sapere (per dimensionare attorno):

| costante | valore | dove |
|---|---|---|
| segmentato: altezza / margine / forma della pista e della goccia | 32 dp / 2 dp / capsule concentriche (raggio 16 e 14; fino alla R5 9 e 7 dp) | `FluidControls.kt` (`SegmentTrackShape`, `SegmentDropShape`) |
| crescita della goccia del segmentato | 78/56 (`SegmentDropPressedScale`) | idem |
| anello del `FluidColorDot` | opacità 0,55 (`FluidSelectedRingAlpha`) | idem |
| clic dopo un trascinamento | fino a 16 dp oltre il bordo (`FluidPressClickSlack`) | `FluidButtonGesture.kt` |
| tetti di crescita dei tasti | 16 dp (con testo), 24 dp (tondi) | `FluidPress.kt` |
| slot a destra di un campo | 24 dp (`FluidFieldTrailingSize`) | `FluidTextField.kt` |

I numeri di slider, interruttore e scrubber sono in [controlli-gesto.md](controlli-gesto.md).

## Cosa è verificato dai test

- **`FluidPressTest`, `FluidPressTransformTest`** (`engine-ui`): feedback ordinario e Classic, crescita 0,10 / ×1,5, tetto a 16 dp e a 24 dp, molle di LibrePods, deriva `tanh`, rilascio immediato; vedi [movimento.md](movimento.md).
- **`FluidGlassSizeTest`, `FluidGlassControlsTest`** (`engine-ui`): lente 40/46/54, bersaglio mai sotto 48 dp, padding e icona crescono con la taglia, l'icona a 0,6 del lato (24/28/32), il tondo Classic conserva la scala di LibrePods fino al bersaglio. In Liquid `F61GelTest` verifica ×1,35 e la curva dell’icona; il tasto tondo da 46 dp ha un bersaglio da 48.
- **`FluidSegmentedRtlTest`** (`engine-ui`): i due versi della goccia sono specchi esatti in ogni punto della corsa. **`FluidTextEditTest`**: `insert`, `wrap`, `toggleLinePrefix` (cursore, selezione, riga).
- **`F7p23GlassDragTest`** (`sample`, Robolectric, col dito vero e il vetro Liquid) e **`F7p23GelDragTest`** (`engine-ui`): il tondo da 62 dp trascinato fino a sei lati va sempre avanti e sempre meno, in diagonale come in orizzontale, nel verso del dito; sotto un dito rumoroso (±1,5 px, un evento ogni 4 ms) che gira attorno al contatto l'asse dell'ellisse non salta più di 10° per fotogramma (col codice di F6.1: 90°); la curva è l'elastico di iOS coi numeri della scheda; un pezzo fuso resta nel margine del suo grappolo; a dito fermo la velocità torna a zero e non chiede fotogrammi; la manopola del bianco `pressglow`.
- **`FluidButtonDragTest`, `FluidButtonGripTest`** (`sample`, Robolectric): un pulsante in `LazyColumn`/`verticalScroll`/pager non li fa scorrere e segue il dito; un tap fa tre colpi in ordine; il click vale fino a 16 dp oltre il bordo; `haptic = null` clicca in silenzio; `HoldsFinger`/`YieldsToScroll` sui quattro pulsanti (`FluidButton`, `FluidGlassButton`, `FluidGlassIconButton`, `FluidCapsuleAction`); un chip in `LazyRow` si scioglie e non clicca, un tocco clicca una volta sola.
- **`AllGlassTest`, `FluidMatrixTest`** (`sample`): un chip su canvas è un tasto di vetro che clicca ed è scelto, su pagina piatta è la pastiglia opaca, spento non clicca; segmentato: il tocco sceglie una volta (su vetro e su pagina piatta), il trascinamento suona un tick per segmento e si posa sul più vicino, un dito che atterra su un altro segmento e scivola prende la goccia, in verticale non sceglie nulla, da destra a sinistra.
- **`F8p28SegmentedLiveTest`** (`sample`, Robolectric, vetro vero, formato telefono): sopra lo sfondo vivo ogni voce del
  segmentato, scelta e non scelta, fa almeno 4,5:1 in chiaro e 3:1 in scuro. Le scene sono «sfondi-vivi» (l'aurora in
  quattro istanti, poi onde e stelle) e una `FluidScreen` dentro `FluidAmbientSurface`; nel «traguardo» basta il 3:1.
  Il contrasto si misura nei pixel come le prove di F7.33. **`F8p28SegmentedLiveTabletTest`**: l'aurora nel formato del
  Tab S9, in verticale e in orizzontale.
  **`F8p28SegmentedSweepTest`** (solo con `F8P28_GIRO`): il giro di tutte le pagine della galleria col segmentato, con
  l'impronta dei pixel di ogni controllo per confrontare due giri. Dalla R5 una pagina cade se una voce non si vede (sotto
  1,5:1) o se una parola è tagliata senza puntini; «Tutto in vetro» e «Testo ricco» si montano nella loro pagina, col
  fondale, come nella galleria.
- **`R5C6SegmentedTest`** (`sample`, Robolectric, formato telefono): le voci lunghe di prima («Wi-Fi senza internet»,
  «Senza NAS», «Caricamento») a 411 e a 360 dp entrano intere o finiscono coi puntini, mai tagliate (la prova legge
  l'impaginazione del testo: il taglio è `multiParagraph.didExceedMaxLines`); le voci della galleria stanno intere; le
  voci non scelte fanno 4,5:1 su pagina, lavata, copertina e nelle due demo (sul palco acceso, in scuro, 2,5:1); «Testo
  ricco» nella sua pagina e da sola. **`R5C6SegmentedFallbackTest`**: col vetro di ripiego forzato, col vetro vero e su
  Android 12 (API 32) il segmentato si vede sulla pagina, in una card opaca o di vetro, con un tasto di vetro o una riga
  accanto, e nel Touch Lab vero (lì, prima della R5, 1,00:1; ora 15,3:1 in chiaro e 11,0:1 in scuro).
- **`FluidGapsTest`, `FluidGlassFreeSizeTest`** (`sample`): un tasto tondo da 40 dp occupa 48 dp e il margine clicca; il tasto con testo non è mai più basso di 48; il campo segreto è una password finché non si tocca l'occhio, e con una tastiera scelta dal chiamante resta nascosto; un campo normale non ha l'occhio; la misura libera: vetro di `size` dp, riquadro ≥ 48, una taglia dell'enum e la stessa misura in dp sono lo stesso tasto.
- **`FluidTokenFieldTest`** (`engine-ui`, 9): `update` conferma solo porzioni terminate da separatore e mai durante la composizione, `commitRemainder`, deduplica vista da `createToken`, `null` che conserva il testo con il separatore,
  cancellazione a due tempi (seleziona, poi rimuove; non agisce con testo o composizione). **`FluidTokenFieldInteractionTest`** (`sample`, 7): suggerimenti in pagina, frecce e Invio senza perdere il fuoco, azioni di TalkBack del gettone.
- **R39-F** (4.0): `R39A11E18ActionChipTest` (il chip d'azione senza `selected`, sul vetro e opaco; di serie come prima),
  `R39FY79LoadingButtonTest` («In corso» / «In progress», non «disattivato», e non si attiva), `R39P84CapsuleWrapMarginTest`
  (a capo il margine della taglia sopra e sotto, al centro; su una riga le misure di prima), `R39M154TokenErrorMarkTest`
  (il segno del gettone non valido), `R39M155TokenFieldTest` (nome e indirizzo, fuoco a richiesta, campo sotto i gettoni
  al 200%, suggerimenti non spuntabili), `R39M167SmallButtonTargetTest` (il tasto `Small` a vista 40 dp, bersaglio 48),
  `R39M152ChipScrollRowTest` (il chip in una riga che scorre, dal primo fotogramma, in cinque ambienti: una guardia,
  perché l'etichetta vuota di M-152 qui non si riproduce); in `engine-ui`
  `R39ControlsSignatureTest` (le firme JVM della R38 di `FluidChip`, `FluidTokenField` e `FluidToken`).
- **Non provato dai test**: il vetro dei controlli guardato in mano (D1 in `docs/10-coerenza.md`), `FluidBarAction(opensOn = FluidMenuOpensOn.Tap)` (solo la demo), il passaggio dal vetro del tasto alla superficie fisica in una barra, la luce additiva di un tasto di vetro a luce chiara, il tasto «cancella» di un campo `readOnly`, il chip nella barra di selezione di Pampa Mail sul dispositivo (M-152).

## Dove guardare

Radice: `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`.

| file | cosa c'è dentro |
|---|---|
| `FluidControls.kt` | `FluidButton`, `FluidButtonStyle`/`Size`/`Defaults`, `FluidSegmentedControl` (+ funzioni pure `segmentedDirection`, `segmentedDropTranslation`, `segmentedDragDelta`, `segmentedFingerValue`, `segmentedTouchOnDrop`), `fluidControlGlassBackdrop`, `FluidChip`, `FluidRowValue`, `FluidHairline`, `FluidColorDot` |
| `FluidGlassControls.kt` | `FluidGlassSize` (+ padding e icona interni), `fluidTouchTarget`, `glassControlSurface`, `fluidStaticGlassSurface`, `FluidGlassIconButton` (due overload) e `FluidGlassIconButtonCore` (con i ganci di un'ancora di menu), `FluidGlassButton` |
| `FluidScreen.kt` (riga ~1672) | `FluidBarAction`, `FluidBackButton` (interno) |
| `FluidTextField.kt` | `FluidTextField` (due overload), il pozzo e perché sul vetro è opaco, `FluidRevealButton`, `FluidClearButton` |
| `FluidTextEdit.kt` | `FluidTextEdit` |
| `FluidTokenField.kt` | `FluidTokenField`, `FluidToken`, `FluidTokenFieldValue` (+ `Saver`), `FluidTokenFieldDefaults` (`update`, `backspace`), `FluidTokenSuggestion`, `FluidSuggestionRow` |
| `FluidButtonGesture.kt`, `FluidPress.kt` | `FluidPressGrip`, il gesto del pulsante, `FluidPressFeedback`, `fluidPressable`, `rememberFluidPressState` — vedi [movimento.md](movimento.md) |
| `FluidLabels.kt` | `FluidLabels` (`clear`, `showSecret`, `hideSecret`, …) e `FluidLabels.english()` |
| `docs/10-coerenza.md` | la matrice dei comportamenti (D1–D9) per ogni controllo |

Interruttore, slider, scrubber: [controlli-gesto.md](controlli-gesto.md). Catalogo delle firme: [../api/controlli.md](../api/controlli.md).
