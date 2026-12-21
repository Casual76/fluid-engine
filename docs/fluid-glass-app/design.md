# Fluid Glass 4.0 · Design

L'app di presentazione del Fluid Engine 4.0, disegnata da zero. Il piano per costruirla in parallelo sta in
[piano-costruzione.md](piano-costruzione.md).

- **Stato:** proposta, in attesa dell'ok di Alessio. Nessun codice scritto.
- **Base controllata:** `0738b4a2b` (R40 con A1–A4a, B2, B3 e B4a dentro). Ogni nome di API citato qui è stato cercato
  nei sorgenti di quella base.
- **Segno ⏳:** la cosa dipende da un lavoro della R40 non ancora unito. L'elenco completo è nella sezione 9.

## 1. L'idea

**Un solo vetro, una giornata intera.**

Chi apre l'app non trova un elenco di componenti. Trova un manifesto grafico pieno di colore, con sopra pochi pezzi di
vetro. Tocca, trascina, scorre, e il vetro risponde. Le quattro schede sono quattro modi di vedere lo stesso materiale:

| scheda | domanda a cui risponde | che cosa resta in mente |
|---|---|---|
| **Luce** | com'è fatto questo vetro? | il giorno che passa sotto l'orologio, e l'inchiostro che cambia da solo |
| **Materia** | che cosa sa fare? | gocce che si fondono, e il vetro che prende la forma che disegni |
| **Ritmo** | ci si costruisce un'app? | un cruscotto dove ogni gesto muove tutto il resto |
| **Mondo** | com'è un'app finita? | una cartolina che si apre in un luogo, e l'ora che la ricolora |

Tre regole tengono insieme tutto:

1. **Si capisce senza leggere.** Una parola per scheda, un invito alla volta, mai un paragrafo.
2. **Ogni gesto ha un effetto visibile.** Niente interruttori finti: ciò che si tocca cambia qualcosa sullo schermo.
3. **Quello che si vede è l'engine vero.** Nessun effetto dipinto a mano per sembrare vetro. Sono nostri solo gli sfondi.

**Per chi sviluppa** c'è un secondo livello, spento di serie: un interruttore in Aspetto fa comparire il tasto «Codice» e
il contatore dei fotogrammi. Chi non lo cerca non lo vede mai (sezione 5.6).

## 2. Direzione artistica

### 2.1 Manifesti, non aurore

Lo sfondo di un'app di vetro di solito è una macchia sfumata viola e blu. È il fondo peggiore per il vetro: una
sfumatura piegata da una lente resta una sfumatura, e la rifrazione non si vede.

Qui gli sfondi sono **manifesti grafici**: campiture piatte, cerchi concentrici, righe larghe, numeri enormi. Hanno
bordi netti, e un bordo netto che si piega si riconosce subito, anche in un video compresso. Sono anche riconoscibili:
un fotogramma basta per dire «è Fluid Glass».

Quattro famiglie, tutte disegnate da noi con Canvas:

| famiglia | dove | che cosa mostra del vetro |
|---|---|---|
| **Meridiana** | Luce | adattività, trasparenza, lente su cerchi e cifre |
| **Telaio** | Materia | rifrazione: le righe dritte rendono evidente ogni piega |
| **Calma** | Ritmo | leggibilità: vetro sopra un fondo tranquillo, dati in primo piano |
| **Luoghi** | Mondo | il vetro sopra un'immagine ricca, che cambia ora |

### 2.2 Che cosa ho misurato

Ho provato gli sfondi al banco ottico del repo (`tools/glassbench`), che rende sul PC gli **stessi shader** dell'engine
con la ricetta di serie del materiale nuovo. Ne sono uscite quattro regole, e due hanno corretto la mia prima idea.

**Regola 1 · Le righe devono essere larghe.** Contrasto che resta al centro di una capsula 156×56 dp, con righe larghe
mezzo periodo:

| periodo delle righe | tema chiaro | tema scuro |
|---|---|---|
| 6 dp | 2% | non provato |
| 10 dp | 13% | 15% |
| 14 dp | 33% | 32% |
| **20 dp** | **49%** | **50%** |
| **28 dp** | **53%** | **58%** |
| 40 dp | 55% | 58% |

Sotto i 20 dp la smerigliatura (4,5 dp sulla capsula) cancella la trama e il vetro sembra una lastra grigia. Quindi:
**periodo fra 20 e 40 dp, riga larga metà del periodo**. I dettagli più fini si usano solo dove il vetro non passa.

**Regola 2 · Ogni tavola sta tutta da una parte.** L'engine passa al vetro scuro sotto 0,45 di luminanza media e torna
al chiaro sopra 0,62. Una tavola a metà lascia il vetro indeciso. Quindi ogni tavola ha una media **sotto 0,43 o sopra
0,70**, e il passaggio fra una e l'altra è corto (al massimo 240 dp).

**Regola 3 · Niente giallo sotto il vetro scuro.** Il giallo, scurito dal vetro, diventa verde oliva e sembra sporco. Le
tavole scure usano corallo, pesca, rosa, indaco. Il giallo vive solo nelle tavole chiare.

**Regola 4 · Aria attorno ai comandi.** Una trama fitta sotto un menu si legge male. Le trame forti stanno al centro del
palco; la fascia dei comandi e della tab bar resta calma.

**Limiti della prova.** Il banco rende il vetro fermo, su PC. Non dice niente su movimento, 120 Hz, schermo OLED vero e
compressione video: quello si giudica sul Galaxy S25 e sul Galaxy Tab S9 (sezione 10).

### 2.3 Le tavole

I colori sono quelli provati al banco. «Media» è la luminanza media misurata sulla tavola 360×500 dp.

**Meridiana** (Luce). Disco del sole di raggio 70 dp, nove anelli a passo 28 dp larghi 12 dp, orizzonte al 70%
dell'altezza con righe orizzontali da 14 dp a passo 28 dp che si allargano verso il basso, cifra gigante dell'ora.

| ora | cielo, dall'alto in basso | sole | anelli | righe | cifra | media | lato del vetro |
|---|---|---|---|---|---|---|---|
| 00 | `#04050D` → `#10164A` | `#E8EBFF` | `#3546E8` | `#0A0D2B` | `#5B6BFF` | 0,21 | scuro |
| 06 | `#24105A` → `#C42A5C` → `#F0703A` | `#FFD9B0` | `#F0563F` | `#5A0F45` | `#FFC9A3` | 0,40 | scuro |
| 12 | `#FFFDF4` → `#FFF0C2` | `#FFC400` | `#FFDE66` | `#12A5C9` | `#FF4B2E` | 0,82 | chiaro |
| 18 | `#E2502B` → `#B81E63` → `#3C1478` | `#FFC7AE` | `#FF6E5C` | `#210A4A` | `#FFDCCB` | 0,39 | scuro |
| 24 | come 00 | | | | | | scuro |

Il vetro quindi **gira due volte al giorno**: diventa chiaro a metà mattina e torna scuro nel pomeriggio. Nel tema AMOLED
la cima della tavola 00 parte da `#000000`.

**Telaio** (Materia). Fasci di tre righe verticali da 14 dp a passo 28 dp, separati da un vuoto di 28 dp in più; tre
fasce orizzontali da 14 dp al 14%, 42% e 66% dell'altezza, con 10 dp d'aria sopra e sotto. Le righe finiscono all'80%
dell'altezza: sotto c'è il posto dei comandi.

| tema | fondo | fasci | fasce | media |
|---|---|---|---|---|
| chiaro | `#F6F1E7` | `#E8452C` `#F2B705` `#0E8FB3` `#3B2F8F` | `#17151C` | 0,77 |
| scuro | `#0A0A0F` (AMOLED `#000000`) | `#FF4B2E` `#E0418F` `#12A5C9` `#6B4DFF` | `#F6F1E7` | 0,21 |

**Calma** (Ritmo). Il fondo del tema, con in alto un quarto della Meridiana dell'ora scelta: il sole e quattro anelli,
al 35% di forza, che si spengono entro 320 dp. Sotto, fondo pieno: le card dei dati si leggono come in un'app vera.
*Questa famiglia non è stata provata al banco.*

**Luoghi** (Mondo). Dodici luoghi inventati, da quattro pittori: **Dune** (sette creste ondulate, ognuna con tre curve di
livello da 9 dp a passo 22 dp), **Fiordo** (triangoli e righe d'acqua), **Atollo** (contorni concentrici), **Città**
(palazzi e finestre). Ogni luogo ha un seme, che cambia le forme, e **un'ora**, che cambia i colori con le stesse
quattro tavolozze della Meridiana. *Provato al banco solo Dune, alle ore 00, 06, 12 e 18.*

### 2.4 Come si disegnano gli sfondi

- **Canvas e basta, niente AGSL.** Il codice dell'engine lo dice per i suoi sfondi vivi (`FluidLiveBackground.kt`): uno
  sfondo non deve passare dal compilatore degli shader. Vale anche per noi, e così gli sfondi sono uguali da Android 8.
- **Nessun orologio.** Un manifesto si muove solo per lo scorrimento o per il dito. Da fermo: zero fotogrammi.
- **Stesso seme, stesso disegno.** Serve alle prove a pixel e alle riprese da rifare identiche.
- **Forme preparate prima.** I tracciati si costruiscono una volta per misura; a ogni fotogramma cambiano solo posizione
  e colore. Le miniature della griglia diventano immagini pronte, grandi quanto la card.
- **Fra un'ora e l'altra** i colori si mescolano con `lerp` di Compose.
- **Le cifre giganti sono disegno, non testo:** usano il carattere del tema (`FluidTextStyles.manifestoNumeric`)
  ingrandito nel Canvas, e TalkBack non le legge.

**Come arrivano al vetro.** Stessa ricetta di `FluidAmbientSurface`: uno stato di `rememberGlassBackdrop()`, il disegno
registrato con `Modifier.glassBackdropSource(…)`, e `LocalFluidCanvasBackdrop` che lo passa alla pagina. Una
`FluidScreen` che trova quel valore smette di dipingere il suo fondo e dà alla barra manifesto e contenuto insieme.

### 2.5 Come si comporta nei temi

| | chiaro | scuro | AMOLED |
|---|---|---|---|
| Luce si apre alle | 09:00 | 21:00 | 00:00, nero pieno in alto |
| Materia | Telaio chiaro | Telaio scuro | Telaio scuro su nero |
| Ritmo | fondo chiaro, card piene | fondo scuro | fondo nero |
| Mondo | luoghi alle 12 | luoghi alle 18 | luoghi alle 00 |

La Meridiana e i Luoghi hanno la **loro** ora, che chi usa l'app può cambiare: il tema decide solo da dove si parte.

### 2.6 Tipografia, misure, colore dell'app

- Testo solo da `MaterialTheme.typography` e `FluidTextStyles`. L'orologio di Luce usa `manifestoNumeric` (72 sp), con
  `FluidManifestoText` che lo rimpicciolisce se il testo di sistema è grande.
- Angoli solo da `FluidRadius`, forme da `ContinuousCornerShape` e `FluidCapsuleShape`.
- Icone solo `FluidIcons`; le voci della barra hanno anche la forma piena.
- **Accento di serie: Iris** (`FluidDefaultBrand`, `#504CC7` e `#8A89E2`), quello dell'engine. Gli altri tre sono
  `fluidAccentPresets`: blu, arancio, verde.
- **Massimo 8 superfici di vetro in vista per schermata.** Il conto è scritto in ogni storyboard.

### 2.7 L'icona

L'icona di oggi è una bolla su righe viola e blu. Proposta: la tavola 06 della Meridiana (anelli corallo su indaco) con
una capsula di vetro che ne piega le righe. Da disegnare nel pacchetto SO3 e far scegliere ad Alessio su due o tre varianti.

## 3. Mappa dell'app

```
FluidTheme
└─ FluidSweepHost                      l'onda, per tutta l'app (a riposo non costa niente)
   ├─ FluidAdaptiveNavigation          Luce · Materia · Ritmo · Mondo
   │  └─ FluidNavHost
   │     ├─ «home»  → FluidTabPages    le quattro schede, vive
   │     └─ «place/{id}»               il luogo, a tutto schermo sul telefono
   ├─ FluidGlassModalHost              fogli e avvisi
   ├─ FluidMorphMenuHost               il tasto che diventa menu
   └─ FluidNotificationHost            «Rimosso · Annulla»
```

**Perché un host solo.** Con le schede dentro la radice di un `FluidNavHost` la barra in alto è una, e il tasto Aspetto,
che ha lo stesso `id` in tutte le schede, resta fermo mentre il resto cambia.

### 3.1 Le schede

| rotta | IT | EN | icona (piena quando scelta) |
|---|---|---|---|
| `luce` | Luce | Light | `FluidIcons.WbSunny` |
| `materia` | Materia | Matter | `FluidIcons.Animation` |
| `ritmo` | Ritmo | Rhythm | `FluidIcons.Speed` |
| `mondo` | Mondo | World | `FluidIcons.Map` |

### 3.2 Telefono e tablet

| finestra | navigazione | disposizione |
|---|---|---|
| **Galaxy S25** (circa 360×780 dp, da verificare) | pillola flottante in basso; si rimpicciolisce scorrendo in giù | una colonna |
| **Tab S9 in piedi** (753×1205 dp) | rail a sinistra | una colonna larga al massimo 640 dp; Ritmo a due colonne |
| **Tab S9 sdraiato** (1205×753 dp) | barra in alto, che si apre in barra laterale | Ritmo a due colonne; Mondo con griglia a sinistra e luogo a destra |

Lo decide `FluidAdaptiveNavigation` dalla larghezza (600 e 1000 dp). Non scriviamo soglie nostre, tranne le colonne.

## 4. Regole di movimento e di tatto

- Le molle sono quelle di `FluidMotion`; le trasformazioni quelle dell'engine. Nessuna curva inventata.
- **Una vibrazione per momento.** Se un componente vibra già da sé, l'app tace.
- Le pagine non si dissolvono mai.
- **Movimento ridotto:** niente viaggi, niente luce che segue l'inclinazione, niente festa finale. Tutto arriva subito e
  resta usabile. L'engine lo fa già per i suoi pezzi; noi lo rispettiamo negli inviti e nella Regia.

**Gli inviti.** Ogni schermata ha al massimo un invito in vista: una riga sola con `FluidArrivingText`, vicino alla cosa
da toccare. Sparisce al primo uso e non torna più (memoria in `EngineFirstUseStore`).

## 5. Storyboard

Ogni momento ha una sigla, usata anche dal piano, dalle prove e dalla scaletta video.

### 5.1 Luce

**Sfondo:** Meridiana lunga cinque schermi, dalle 00 alle 24. Lo scorrimento è il tempo.

```
┌──────────────────────────┐
│                     (◐)  │  Aspetto
│  12        ◯◯◯           │  cifra e anelli del manifesto
│   ╭──────────────╮       │
│   │    12:35     │       │  L1  orologio di vetro
│   ╰──────────────╯       │
│       (☀)  (☾)           │  L2  salti a mezzogiorno e mezzanotte
│               ◎          │  L3  la lente
│  ══════════════════════  │
│ [ Regolare|Limpido|Tinto]│  L4
│   ╭ ☀  ◈  ◔  ▦ ╮         │  tab bar
└──────────────────────────┘
```

Vetri in vista: Aspetto, orologio, sole, luna, lente, segmentato, tab bar = **7**.

| | gesto | che cosa succede | con che cosa | tatto |
|---|---|---|---|---|
| **L1 · Il giorno** | scorri | il cielo passa da notte ad alba, giorno, tramonto; l'orologio segna l'ora; il vetro e il suo inchiostro girano da soli a metà mattina e nel pomeriggio | `FluidScreen` con lista vuota alta cinque schermi, `overlay`, `FluidGlassContainer` | un `Tick` a ogni ora, solo se si scorre piano |
| **L2 · Il salto** | tocca sole o luna | la giornata corre fino a mezzogiorno o mezzanotte in circa un secondo | `FluidGlassIconButton`, `FluidMotion.smooth()` | quello del tasto |
| **L3 · La lente** | trascina | una lente limpida da 132 dp piega anelli e cifre; al rilascio torna al suo posto | `Modifier.fluidPhysicsSurface`, `FluidForm.circle`, `snapTo` e `morphTo` | `GestureStart`, `GestureEnd` |
| **L4 · I tre vetri** | scegli una voce | orologio e tasti cambiano materiale | `FluidGlass.Regular`, `.Clear`, `.tint(…)`, `FluidSegmentedControl` | quello del segmentato |
| **L5 · La luce** | inclina | il filo di luce gira attorno ai bordi | `LocalFluidGlassMotionLight` (Android 13+) | nessuno |

**Note.**
- La lente sta **fuori** dal `FluidGlassContainer`: dentro, un pezzo trascinato insegue il dito e si sfoca. Ascolta il
  dito un nodo fermo; si sposta solo la forma.
- La lente non passa sopra l'orologio: si ferma sotto di lui.
- L'orologio cambia testo ogni 5 minuti di giornata, non a ogni pixel.
- L5 è **acceso di serie in questa app** (nell'engine è spento) e si spegne da Aspetto.
- **Tablet sdraiato:** orologio nel terzo sinistro, lente a destra, segmentato in basso al centro (massimo 420 dp).

| testo | IT | EN |
|---|---|---|
| invito 1 | Scorri la giornata | Scroll through the day |
| invito 2 | Trascina la lente | Drag the lens |
| invito 3, telefono | Inclina il telefono | Tilt your phone |
| invito 3, tablet | Inclina il tablet | Tilt your tablet |
| voci L4 | Regolare · Limpido · Tinto | Regular · Clear · Tinted |
| TalkBack, orologio | Ore 12:35 | 12:35 |
| TalkBack, sole | Vai a mezzogiorno | Go to midday |
| TalkBack, luna | Vai a mezzanotte | Go to midnight |

### 5.2 Materia

**Sfondo:** Telaio, fermo. È la schermata più importante per far capire Fluid-physics.

In basso `FluidGlassTabs` con quattro stanze. Il palco sopra cambia, il fondo resta.

| IT | EN | invito IT | invito EN |
|---|---|---|---|
| Forma | Shape | Tocca il vetro | Tap the glass |
| Gocce | Drops | Avvicina le gocce | Bring the drops together |
| Disegno | Draw | Disegna il tuo vetro | Draw your own glass |
| Tasti | Buttons | Un tasto diventa tutto | One button becomes anything |

Vetri in vista: Aspetto, stanze, tab bar, più il palco (1 superficie in Forma, Gocce e Disegno; al massimo 5 in Tasti) =
**4–8**.

**M1 · Forma.** Una goccia da 180 dp al centro.
- **Tocco:** diventa capsula, stella, macchia, trapezio, quadrato, cerchio. Si può toccare anche a metà viaggio: riparte
  da dove si trova.
- **Trascina:** segue il dito; al rilascio torna al centro con la velocità del lancio.
- Con: `rememberFluidPhysicsState`, `morphTo(…, initialVelocity)`, `FluidFormPresets.capsule/star/blob/trapezoid/square`,
  `fluidPressable`. Tatto: quello della pressione.

**M2 · Gocce.** Tre gocce sul palco. **È il momento-firma.**
- **Trascina una goccia verso un'altra:** fra le due nasce un ponte di vetro. Se la lasci sopra, diventano una sola goccia
  più grande, con la stessa area.
- **Doppio tocco su una goccia:** si divide in due. Da una fino a otto.
- Due tasti fanno le stesse cose senza gesti: **Dividi / Split** e **Riunisci / Merge**.
- Con: `FluidForm.Group` (massimo 8 pezzi, tutti `FluidForm.Slab`), `snapTo` sotto il dito, `morphTo` al rilascio.
- Tatto: `Threshold` quando nasce il ponte, `Confirm` quando si fondono.
- Il raggio del ponte si sceglie sul telefono, partendo da 48 px come nell'engine e portandolo in dp.

**M3 · Disegno.** Il palco è vuoto.
- **Disegna una forma chiusa col dito o con la S Pen:** una riga d'accento segue la punta; al rilascio una goccia nata al
  centro del disegno prende quella forma, piega le righe del Telaio e si può trascinare.
- Tasto **Ancora / Again** per ricominciare.
- Con: `FluidFormPresets.fromFreehand(points)`, `morphTo`. Tatto: `FrequentTick` mentre disegni, `Success` alla nascita.
- Un tratto troppo corto (sotto 24 dp di lato) diventa una goccia: nessun errore da mostrare.

**M4 · Tasti.** Le trasformazioni che un'app usa davvero, in quattro righe.

| | parte da | diventa | con che cosa |
|---|---|---|---|
| **M4a** | un tasto Play | nascono Indietro e Avanti ai lati, e tornano dentro | `FluidGlassContainer`, `fluidGlassId`, `FluidGlassIconButton` |
| **M4b** | «Azioni / Actions» | un menu: Condividi, Copia, Preferito, Elimina | `FluidMorphMenuButton`, `FluidMorphMenuHost`, `FluidContextAction` |
| **M4c** | una lente | un campo con risultati veri: i dodici luoghi | `FluidExpandableSearch`, `FluidSearchResultItem` |
| **M4d** | «Invia / Send» | una goccia che lavora, poi la spunta | `FluidDropletActionButton`, `rememberFluidActionRunner` |

- La riga M4a sta in un contenitore largo quanto il palco, con i tasti centrati dalla riga interna. Così non scatta quando
  i tasti entrano ed escono (difetto CV-20). ⏳ Il filo grigio che va e viene mentre i vetri si uniscono (CV-21) si
  sistema con R40-B4b.
- **M5 · Onda.** Il tasto **Onda / Wave** manda un'onda che piega tutto lo schermo partendo dal tasto. Con:
  `Modifier.fluidSweepOrigin()` e `FluidSweepController.triggerFromButton`.
- Voci del menu: Condividi / Share · Copia / Copy · Preferito / Favorite · Elimina / Delete. «Elimina» svuota il palco e
  mostra «Annulla».

**Tablet:** palco a tutto schermo, comandi in basso al centro (massimo 480 dp). In Tasti due colonne da due.

**Accessibilità.** Il palco è un nodo con nome e azioni: Cambia forma, Dividi, Riunisci. Tutto ciò che si fa trascinando
si può fare anche da un tasto o da un'azione di TalkBack.

### 5.3 Ritmo

**Sfondo:** Calma. Una giornata d'esempio, coerente e tutta collegata.

`FluidScreen` con titolo grande **Ritmo / Rhythm** e sottotitolo **Dati d'esempio / Sample data**. Il sottotitolo c'è
perché i numeri sono inventati, e va detto.

Vetri in vista: Aspetto, pillola del timer, segmentato, tab bar, più al massimo 2 comandi = **6**. Le card dei dati sono
piene, non di vetro.

| | gesto | che cosa succede | con che cosa |
|---|---|---|---|
| **R1 · Il periodo** | Giorno · Settimana · Mese | il grafico si ridisegna e i tre numeri scorrono fino ai nuovi valori | `FluidSegmentedControl`, `FluidLineChart`, `FluidMetricTile` |
| **R2 · Il dito sul grafico** | trascina sul grafico | un cursore legge i valori; le tre tessere seguono | `scrubbing`, `onScrub` di `FluidLineChart` |
| **R3 · Gli anelli** | tocca un anello | si apre un foglio con la ruota dell'obiettivo; girandola l'anello si muove dietro | `FluidGauge` (`Ring`), `FluidGlassSheet` a `Medium` con `undimmedUpTo`, `FluidWheelPicker` |
| **R4 · Il secondo foglio** | Promemoria | un foglio sopra il primo, con l'ora | `FluidGlassSheet`, `FluidTimeWheel` |
| **R5 · Il timer** | Inizia | il tasto lavora, poi il tempo passa nella pillola in alto e resta visibile nelle altre schede; toccandola diventa una card | `FluidDurationWheel`, `FluidActivityHost`, `FluidActivityKind.Timer`, `FluidActivityTime.until`, `activity()` |
| **R6 · Fatto** | il timer finisce | l'anello Calma si chiude, coriandoli, segno sulla scheda | `FluidCelebration`, `FluidTabItem.badge` |
| **R7 · Atmosfera** | tre chip, un cursore, un interruttore | la card cambia luce: Alba, Giorno, Sera | `FluidVividCard`, `FluidChip`, `FluidSlider`, `FluidSwitch` |
| **R8 · La settimana** | scorri in fondo | barre e ciambella crescono quando entrano in vista | `FluidBarChart`, `FluidDonutChart` |

**Il collegamento.** C'è un solo stato, `DayModel`: l'obiettivo cambiato in R3 sposta anello, tessera e grafico; il timer
di R5 aggiunge minuti alla Calma; l'atmosfera di R7 cambia l'ora del sole in cima alla pagina.

⏳ Quando i **dati** di un grafico cambiano, oggi il passaggio è secco: la trasformazione delle linee è la n. 12 della
R40, ondata 3. Finché non c'è, R1 fa rinascere il grafico (che cresce da zero, già unito con R40-B4a).

| testo | IT | EN |
|---|---|---|
| R1 | Giorno · Settimana · Mese | Day · Week · Month |
| tessere | Passi · Sonno · Calma | Steps · Sleep · Calm |
| R3 | Obiettivo / Salva | Goal / Save |
| R4 | Promemoria | Reminder |
| R5 | Concentrati / Inizia | Focus / Start |
| R5, card | Pausa · Fine | Pause · End |
| R6 | Fatto. | Done. |
| R7 | Atmosfera / Alba · Giorno · Sera | Mood / Dawn · Day · Evening |
| R7, interruttore | Segui il sole | Follow the sun |
| R8 | La tua settimana | Your week |

**Tablet:** due colonne con `fluidColumns`. A sinistra grafico, tessere e settimana; a destra anelli, timer e atmosfera.
Il foglio di R3 resta un foglio.

**Il timer vive solo nell'app:** nessuna notifica di sistema, nessun permesso.

### 5.4 Mondo

**Sfondo:** le cartoline sono il colore; il fondo è quello del tema.

`FluidScreen` con titolo **Mondo / World**, tasti **Seleziona / Select** e Aspetto, e la ricerca. Griglia di dodici
cartoline 3:4: due colonne sul telefono, tre in piedi sul tablet, due nella colonna sinistra a due pannelli.

I luoghi hanno nomi inventati, uguali in tutte le lingue: Aurea, Kessar, Cinabra (Dune) · Nivora, Borea, Altena (Fiordo) ·
Corallis, Ondara, Maristella (Atollo) · Luminara, Vetria, Verdalia (Città).

Vetri in vista: nella griglia Aspetto, Seleziona, ricerca, tab bar = **4**. Nel luogo Indietro, Preferito, Condividi,
pannello dell'ora, tasto Salva = **5**.

| | gesto | che cosa succede | con che cosa |
|---|---|---|---|
| **W1 · La cartolina** | tocca | la card si apre e diventa la pagina, il manifesto non si interrompe | `FluidNavHost`, `Modifier.fluidZoomSource`, `FluidZoomStyle.Zoom` |
| **W2 · Il ritorno** | trascina in giù, o il gesto Indietro | la pagina segue il dito e rientra nella sua card | `FluidPageDismiss.Down` |
| **W3 · L'ora** | muovi il cursore | il luogo passa da notte ad alba, giorno, tramonto; il vetro sopra gira da solo | `FluidSlider`, il pittore del luogo |
| **W4 · Il cuore** | tocca Preferito | il simbolo rimbalza e si riempie | `FluidSymbol`, `FluidSymbolEffect.Bounce` |
| **W5 · L'anteprima** | tieni premuto una card | la card si alza e il menu nasce da lei | `Modifier.fluidContextMenu` |
| **W6 · La selezione** | Seleziona | la tab bar **diventa** la barra delle azioni; trascinando si scelgono più card | `selectButton`, `selection`, `FluidSelectionBarPlacement.ReplacingTabBar` |
| **W7 · Annulla** | elimina | le card si chiudono; in basso «Rimosso · Annulla» | `FluidNotification` |
| **W8 · La ricerca** ⏳ | tocca la lente | il campo si apre dalla barra e le card si filtrano | `FluidSearchSpec` |
| **W9 · Condividi** | tocca Condividi | parte la cartolina vera, disegnata all'ora scelta | `FluidShareSheet`, `FluidShareItem.file` |

**W3 è il momento-firma di Mondo:** una foto non può cambiare ora, un luogo disegnato sì.

⏳ **W1 e W2:** il titolo che ricompare o sparisce tornando da un dettaglio è corretto in R40-B1. La pagina del luogo usa un
titolo solo in barra, che riduce il problema, ma la griglia ha il titolo grande.
⏳ **W8:** la ricerca in alto e in basso è nell'ondata 2. Funziona già; il movimento di apertura non è quello finale.

| testo | IT | EN |
|---|---|---|
| ricerca | Cerca un luogo | Find a place |
| nessun risultato | Nessun luogo | No places |
| W3 | Ora | Time |
| W5 | Apri · Preferito · Condividi · Elimina | Open · Favorite · Share · Delete |
| W6 | Condividi · Elimina | Share · Delete |
| W7 | Rimosso · Annulla | Removed · Undo |
| azione della pagina | Salva → Salvato | Save → Saved |

**Tablet sdraiato:** `FluidListDetailScaffold`, griglia a sinistra e luogo a destra. Qui la card non si apre in una pagina:
il luogo cambia nel pannello. Lo zoom vero si vede sul telefono e sul tablet in piedi.

### 5.5 Aspetto

Un tasto tondo (`FluidIcons.Palette`) in alto a destra in tutte le schede, sempre con lo stesso `id`.

Apre un `FluidGlassSheet` a mezza altezza che **lascia viva la pagina dietro** (`undimmedUpTo = FluidSheetDetent.Medium`).
Si cambia tema e si vede subito l'effetto sul vetro vero, senza chiudere.

Nel foglio, in ordine:
1. la sezione dell'engine `fluidAppearanceSection`: tema, nero puro, accento, trasparenza del vetro, tatto, luce che segue
   l'inclinazione. I testi sono dell'engine, già in italiano e inglese;
2. **Per chi sviluppa / For developers**: l'interruttore della sezione 5.6;
3. in fondo, a foglio intero: versione, `fluidUpdateSection`, `fluidLicensesSection` (obbligatoria: l'app è GPL-3.0).

**A1 · L'onda di colore.** Scegliendo un accento parte un'onda di quel colore dal pallino toccato, e a metà onda l'app è già
cambiata. Con `FluidSweepPalette.fromAccent` e `onMidpoint`. Va provata per prima: cambiare tema ricompone tutta l'app, e se a
metà onda cade un fotogramma lungo l'accento si applica **prima** dell'onda.

### 5.6 Per chi sviluppa

Spento di serie. Acceso, aggiunge due cose:

- **Codice / Code:** accanto ad Aspetto nasce un tasto (`FluidIcons.Code`). Apre un foglio con le righe vere che fanno quel
  momento, al massimo otto, e un tasto Copia. Una prova controlla che quel codice compili: non può invecchiare.
- **Fotogrammi / Frames:** una piccola targhetta piena, non di vetro. Mentre qualcosa si muove dice quanti fotogrammi al
  secondo sta facendo la finestra; da ferma dice **0**. È la dimostrazione più forte per uno sviluppatore: il vetro da fermo
  non consuma. Misura con `Window.addOnFrameMetricsAvailableListener` di Android; si aggiorna al massimo due volte al
  secondo e scrive lo zero una volta sola, per non essere lei a tenere sveglio lo schermo.

## 6. L'apertura

Nessuna schermata di benvenuto e nessun tutorial. L'app si apre su Luce, all'ora del tema, già completa al primo fotogramma
(`fluidFirstFrame`, `Theme.Fluid`). Solo la prima volta in assoluto la giornata scorre da sola di due ore in 1,2 secondi e si
ferma: fa capire che si scorre. Se si tocca lo schermo si interrompe; col movimento ridotto non parte.

## 7. Android 8–16

| Android | materiale dell'engine | che cosa cambia da noi |
|---|---|---|
| 13–16 | `Liquid`: lente, ponti, adattività | tutto |
| 12–12L | `Classic`: sfocatura, bordo, ombra | le gocce si sovrappongono senza ponte; niente luce che segue l'inclinazione, niente invito L5 |
| 8–11 | tinta piena, niente sfocatura | gli sfondi restano gli stessi; i pezzi diventano tinte piene curate. In Luce la voce «Limpido» si nasconde |

Se il telefono rifiuta uno shader, l'engine passa da solo a `Classic`: per noi è il secondo caso. La stanza Materia non
cambia nome e non mostra scuse.

## 8. Tabella di copertura

### 8.1 Le novità della 4.0

| cosa | dove | perché entra |
|---|---|---|
| Materiale `Liquid` e adattività | L1, L3, W3 | è la 4.0 |
| Piano flottante: vetri che nascono e si uniscono | L2, M4a, 5.6 | la differenza che si nota di più |
| `FluidGlass` Regular, Clear, tinta | L4 | tre vetri in un tocco |
| Luce che segue l'inclinazione | L5 | sorprende chi lo tiene in mano |
| `FluidAdaptiveNavigation` | ovunque | la stessa app su telefono e tablet |
| Zoom fra pagine e ritorno col dito | W1, W2 | si capisce al volo |
| Barra dichiarata, selezione al posto della tab bar | W6 | trasformazione vera, non decorazione |
| Fogli a più altezze con la pagina viva | R3, R4, 5.5 | utile e bello |
| Pillola di attività | R5 | attraversa le schede |
| `FluidExpandableSearch`, `FluidDropletActionButton`, `FluidGlassTabs` | Materia | pezzi nuovi, uno per momento |
| Onda (`FluidSweepHost`) | M5, A1 | effetto da video |
| Ruote, grafici, anelli, numeri che scorrono | Ritmo | l'app «vera» |
| Festa, simboli animati | R6, W4 | dettagli che restano |
| `FluidShareSheet` | W9 | condivide una cosa creata qui |

### 8.2 Le fondamenta di prima

| cosa | dove |
|---|---|
| Fluid-physics: forme, gruppi, molle | M1, M2 |
| Playground: disegno a mano libera | M3 |
| Aptica | ovunque, un colpo per momento |
| Tasto che diventa menu | M4b |
| Menu contestuale | W5 |
| Pagine opache, Indietro col dito | Mondo |
| Aspetto, accento, AMOLED | 5.5 |

### 8.3 Che cosa resta fuori

| fuori | perché |
|---|---|
| IA, Aria, voce, dettatura | un'altra storia, con chiavi e rete; merita un video suo |
| Visori, scanner, editor di immagini, mappe | pesano molti MB e sono app a sé |
| Widget, orologio, tile | non si vedono dentro l'app |
| Account, persone, sincronizzazione, blocco app | servono dati veri |
| Codice QR | serve un indirizzo vero da aprire: scelta di Alessio (sezione 11) |
| `FluidDistortionWave` | fa quasi la stessa scena dell'onda: una basta |
| `FluidFullScreenConfirmation`, `FluidStories`, `FluidVoiceGlow` | belli, ma allungano senza aggiungere un'idea nuova |
| `FluidGlassPearl` | è il segno di Aria, non un pezzo per le app |
| Testata con immagine (ST-07) | non esiste ancora |
| Editor di molle e livelli del vecchio Playground | è uno strumento di lavoro: resta in `:sample` |

`:sample` resta il laboratorio completo. Chi vuole vedere **tutto** ha quello.

## 9. Le API usate

Percorsi da `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`.

| gruppo | simboli | file |
|---|---|---|
| Tema | `FluidTheme`, `FluidDefaultBrand`, `fluidAccentPresets` | `theme/FluidTheme.kt` |
| Aspetto | `fluidAppearanceSection` | `fluid/FluidAppearance.kt` |
| Licenze, aggiornamento | `fluidLicensesSection`, `fluidUpdateSection`, `rememberFluidUpdateController` | `fluid/FluidLicenses.kt`, `fluid/FluidUpdateUi.kt`, `fluid/FluidUpdateController.kt` |
| Navigazione | `FluidAdaptiveNavigation`, `FluidAdaptiveNavigationFullScreen`, `FluidTabItem` | `fluid/FluidAdaptiveNavigation.kt`, `fluid/FluidTabBar.kt` |
| Pagine | `FluidNavHost`, `rememberFluidNavController`, `FluidTabPages` | `navigation/FluidNavHost.kt`, `page/FluidTabPages.kt` |
| Zoom | `fluidZoomSource`, `FluidZoomStyle`, `FluidPageDismiss` | `page/FluidZoomPresets.kt` e file vicini |
| Due pannelli | `FluidListDetailScaffold` | `fluid/FluidListDetail.kt` |
| Schermata | `FluidScreen`, `ProvideFluidChrome`, `rememberFluidChromeController` | `fluid/FluidScreen.kt` |
| Colonne | `fluidColumns`, `fluidGridItems` | `fluid/FluidColumns.kt` |
| Barra | `FluidToolbarScope`, `selectButton`, `selection`, `FluidSelectionBarPlacement` | `fluid/toolbar/FluidToolbar.kt`, `fluid/toolbar/FluidSelectionToolbar.kt` |
| Fondale | `rememberGlassBackdrop`, `glassBackdropSource`, `LocalFluidCanvasBackdrop`, `GlassDefaults`, `GlassOptics` | `fluid/GlassMaterial.kt` |
| Vetro | `fluidGlass`, `FluidGlass` | `fluid/FluidGlass.kt` |
| Piano | `FluidGlassContainer`, `rememberFluidGlassNamespace`, `fluidGlassId` | `fluid/FluidGlassContainer.kt` |
| Luce | `LocalFluidGlassMotionLight` | `glass/field/GlassLightEnvironment.kt` |
| Fisica | `FluidForm`, `FluidFormPresets`, `rememberFluidPhysicsState`, `fluidPhysicsSurface`, `fluidPhysicsContent` | `fluidphysics/` |
| Tasto → menu | `FluidMorphMenuButton`, `FluidMorphMenuHost`, `rememberFluidMorphMenuState` | `fluidphysics/FluidMorphMenu.kt` |
| Menu | `fluidContextMenu`, `FluidContextAction` | `fluid/FluidContextMenu.kt`, `fluid/FluidGlassModalPortal.kt` |
| Fogli | `FluidGlassSheet`, `FluidSheetDetent`, `FluidGlassModalHost` | `fluid/FluidGlassSheet.kt`, `fluid/FluidGlassModalHost.kt` |
| Avvisi | `FluidNotificationHost`, `FluidNotification` | `fluid/FluidNotification.kt` |
| Ricerca | `FluidExpandableSearch`, `FluidSearchResultItem`, `FluidSearchSpec` | `fluid/FluidExpandableSearch.kt`, `fluid/FluidSearch.kt` |
| Azioni | `FluidDropletActionButton`, `FluidActionButton`, `rememberFluidActionRunner` | `fluid/action/` |
| Attività | `FluidActivityHost`, `FluidActivity`, `FluidActivityKind`, `FluidActivityTime` | `fluid/activity/FluidActivity.kt` |
| Onda | `FluidSweepHost`, `rememberFluidSweepController`, `fluidSweepOrigin`, `FluidSweepPalette` | `fluid/FluidSweep.kt` |
| Controlli | `FluidGlassIconButton`, `FluidGlassTabs`, `FluidSegmentedControl`, `FluidChip`, `FluidSwitch`, `FluidSlider`, `FluidButton` | `fluid/` |
| Ruote | `FluidWheelPicker`, `FluidDurationWheel`, `FluidTimeWheel` | `fluid/FluidWheelPicker.kt`, `fluid/FluidWheelPresets.kt` |
| Dati | `FluidLineChart`, `FluidBarChart`, `FluidDonutChart`, `FluidGauge`, `FluidMetricTile` | `fluid/FluidCharts.kt`, `fluid/FluidGauge.kt`, `theme/FluidComponents.kt` |
| Contenuto | `FluidVividCard`, `FluidCelebration`, `FluidSymbol`, `FluidArrivingText`, `FluidManifestoText` | `fluid/` |
| Condivisione | `FluidShareSheet`, `FluidShareItem` | `fluid/share/` |
| Tatto | `rememberFluidHaptics`, `FluidHapticEvent`, `fluidPressable` | `haptics/FluidHaptics.kt`, `fluid/FluidInteractions.kt` |

Fuori da `engine-ui`: `EngineSettings` (`engine-foundation`), `EngineSettingsStore` e `EngineFirstUseStore`
(`engine-storage`), il modulo `engine-update`.

**Nomi del brief che nei sorgenti sono diversi:** l'interruttore è `FluidSwitch`; gli avvisi sono `FluidNotification`; il
foglio pubblico è `FluidGlassSheet`; il codice QR è `FluidQrCode` e chiede un `FluidQrMatrix` già calcolato.

### 9.1 ⏳ Quello che aspetta la R40

| lavoro | stato alla base `0738b4a2b` | che cosa tocca qui | si può costruire subito? |
|---|---|---|---|
| **R40-B1** | due commit pronti, non uniti | titolo grande tornando in Mondo (W1, W2), ordine di TalkBack, orologio | sì; non girare W1/W2 prima |
| **R40-B4b** | in lavorazione, senza commit | bordo dei vetri che si uniscono (M4a, L2), tasto spento che sembra acceso | sì; non girare M4a prima |
| **Ondata 2** | non iniziata | ricerca (W8), pillola di attività (R5, n. 8), titolo fra schede (n. 6–7), tasti della barra che cambiano (5.6, W6) | sì; non girare W6, W8 e R5 prima |
| **Ondata 3** | non iniziata | grafici che cambiano dati (R1, n. 12) | sì, con il ripiego scritto in 5.3 |

Nessuna di queste cose cambia le API che usiamo, per quanto se ne sa oggi: l'app si costruisce adesso e migliora da sola
quando si uniscono. Aspettano solo le riprese.

## 10. Come si dice «è fatto bene»

| criterio | come si misura |
|---|---|
| zero crash | suite Robolectric e giro completo sui due dispositivi |
| zero fotogrammi da fermo, in ogni scheda | contatore della finestra per 2 secondi dopo l'assestamento |
| scorrimento a 120 Hz su Luce e Mondo | Perfetto sulla build di ripresa: fotogramma sotto 8,3 ms al 95° percentile |
| al massimo 8 vetri in vista | conteggio nelle prove |
| testo sul vetro almeno 4,5:1, simboli 3:1 | cattura nei tre temi, alle quattro ore |
| si usa col testo al 200% | nessun taglio, nessuna voce persa |
| TalkBack arriva a tutto | ogni gesto ha un'alternativa |
| movimento ridotto | nessun viaggio, tutto usabile |

**La prova del nove:** dare il telefono a una persona che non sa cos'è, senza dire niente. Se entro un minuto ha scorso Luce,
fuso due gocce e aperto un luogo, il design funziona.

## 11. Scaletta video 4.0

Otto sequenze, circa **65 secondi** in tutto. Ognuna vive anche da sola, come clip da pubblicare a parte.

| | dispositivo | durata | che cosa si fa | che cosa esplode | testo a schermo IT / EN |
|---|---|---|---|---|---|
| **V1 · Un giorno** | S25 | 8 s | si scorre Luce da mezzanotte alle 18 con un dito solo | l'orologio di vetro che gira dal buio al chiaro e ritorno | Il vetro sente la luce / Glass that senses light |
| **V2 · La lente** | Tab S9 | 6 s | la lente passa piano sulla cifra 12, poi sugli anelli | rifrazione pulita, primo piano | — |
| **V3 · Le gocce** | S25 | 9 s | tre gocce, due si toccano, si tirano, si fondono; doppio tocco e si dividono | il ponte di vetro | Si fonde / It flows |
| **V4 · Il tuo vetro** | Tab S9 con S Pen | 8 s | si disegna una foglia: diventa vetro, la si trascina | la forma libera che piega le righe | Disegnalo / Draw it |
| **V5 · Un tasto** | S25 | 10 s | Play fa nascere i vicini; Azioni diventa menu; la lente diventa ricerca; Onda | quattro trasformazioni di fila | Un tasto diventa tutto / One button becomes anything |
| **V6 · Ritmo** | Tab S9 sdraiato | 9 s | si cambia periodo, si gira la ruota di un obiettivo, parte il timer | tutto collegato | Un'app intera / A whole app |
| **V7 · Mondo** | S25 | 9 s | si apre Aurea, si passa dall'alba alla notte, si trascina giù | la cartolina che diventa luogo, l'ora che la ricolora | Ogni dettaglio si muove / Every detail moves |
| **V8 · Tutto cambia** | S25 e Tab S9 insieme | 6 s | dal foglio Aspetto: accento, scuro, AMOLED | l'onda di colore; chiusura sul nome | Fluid Engine 4.0 |

**Ordine di montaggio:** V1 apre, V3 è il cuore, V7 commuove, V8 chiude. Se serve una versione da 30 secondi: V1, V3, V5,
V7, V8.

**Quando si gira:** V1, V2, V3 e V4 appena l'app è pronta. V5 dopo R40-B4b. V7 dopo R40-B1. V6 dopo l'ondata 2. V8 dopo aver
provato l'onda di colore.

### 11.1 La modalità Regia

Serve, ma **non entra nell'app pubblica**. È una build a parte, `film`, che si installa accanto a quella vera:

- parte direttamente su una scena, con tema, accento e ora scelti da riga di comando;
- nasconde barra di stato e inviti;
- mostra un cerchio morbido sotto il dito, facoltativo;
- sa **rifare da sola** i gesti di V1–V8, sempre uguali, a ogni fotogramma dello schermo. Così la stessa ripresa si rifà
  identica in chiaro e scuro, su telefono e tablet, senza la mano che trema. I gesti si possono sempre fare a mano.

Il codice della Regia sta in una cartella che la build pubblica non compila; un controllo sull'APK finale verifica che non
ci sia. I dettagli sono nel piano.

**Come registrare a 120 Hz** è da provare: `scrcpy` con il limite a 120 fotogrammi, oppure una camera esterna. La
registrazione di Android ha un ritmo variabile e nei nostri strumenti ha già dato video a scatti.

## 12. Che cosa decide Alessio

1. **I nomi delle schede:** Luce, Materia, Ritmo, Mondo. *Consiglio: tenerli.*
2. **Lo stile a manifesti grafici** al posto delle aurore sfumate. *Consiglio: sì; è anche ciò che fa vedere la lente.*
3. **Il livello per sviluppatori** (Codice e Fotogrammi) spento di serie. *Consiglio: sì.*
4. **La build Regia** per il video. *Consiglio: sì, dopo le schermate.*
5. **Partire subito** con la costruzione e girare il video dopo B1, B4b e ondata 2. *Consiglio: sì.*
6. **L'icona nuova**, da scegliere fra due o tre varianti.
7. **Un indirizzo per il codice QR** alla fine del video. *Finché non c'è, il QR resta fuori.*

## 13. Che cosa non è verificato

- Niente è stato visto su un dispositivo. Al banco: solo vetro fermo su Meridiana, Telaio e Dune.
- Calma, Fiordo, Atollo e Città non sono stati provati. Dune alle 06 è stato provato con una tavolozza precedente.
- Ponti fra le gocce, forme libere, onda e zoom sopra questi sfondi: non provati.
- La misura in dp dell'S25 è una stima.
- I costi (120 Hz, onda col cambio di accento, cursore dell'ora) sono obiettivi, non misure.
