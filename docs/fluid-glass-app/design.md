# Fluid Glass 4.0 · Design

L'app di presentazione del Fluid Engine 4.0, disegnata da zero. Il piano per costruirla sta in
[piano-costruzione.md](piano-costruzione.md); la pagina web che la accompagna in [sito.md](sito.md).

- **Stato:** Alessio ha scelto il 22/12/2026: **Sabbia, con la luce e i colori di Carta, in otto passi**. Tre critici alla cieca
  hanno giudicato la prima stesura (7,6 · 7,6 · 6,8); questa è la versione corretta. **Schermate approvate il 22/12/2026:** l'app si
  costruisce così com'è nella pagina.
- **Da guardare:** `D:\fluid-engine-archivio\fluid-glass-4\sabbia\index.html`. Si apre con un doppio clic e si prova con il dito, il
  mouse o la tastiera. La versione di prima è in `…\sabbia-fase2\`, le tre direzioni in `…\direzioni\`.
- **Base controllata:** `0738b4a2b`; si costruisce su `fg4/base` ([piano](piano-costruzione.md)). Ogni nome di API citato qui è stato cercato nei sorgenti di quella base.
- **Segno ⏳:** la cosa dipende da un lavoro della R40 non ancora unito (E1 ed E2, sezione 8.2).
- **Pubblico:** tutti, con un angolo tecnico alla fine.

## 1. L'idea

**Un solo pezzo di vetro, dal primo tocco al comando che si porta via.**

La sabbia è fatta a **strati di colore**. Chi la scava li scopre: è così che si legge il nome dell'app, che si legge l'ora, che si
disegna. Il vetro ci sta sopra, limpido, e piega i solchi. Passo dopo passo quel vetro diventa il sole, una targa, un grappolo di
gocce, un pennello, una palla, tre luoghi. Alla fine è un comando vero: si trascina, e cambia la luce del luogo scelto.

Cinque regole tengono insieme tutto:

1. **Un passo, un'idea, un gesto.** La frase dice che cosa fare, con un verbo. Mai un tutorial.
2. **Niente tagli.** Il colore nuovo parte dal punto toccato e si allarga con un bordo di sabbia; il vetro è sempre lo stesso.
3. **Salti decisi.** Due passi vicini non hanno mai lo stesso colore. Uno solo è notturno.
4. **Il vetro vince sulla sabbia.** Sotto il vetro ci sono sempre **due colori**: senza qualcosa da piegare una lente non si vede.
5. **Quello che si vede è l'engine vero.** Sono nostri solo gli sfondi.

## 2. Il percorso

Otto passi, tre capitoli, poi l'engine.

| | capitolo | frase | sabbia | il vetro è | tempo |
|---|---|---|---|---|---|
| **1** | Luce | Tocca la goccia. | crema, chiarissima | una lente sulla fine del nome | 5 s |
| **2** | Luce | Trascina il sole. | il colore dell'ora: corallo, crema, giallo, rosso, notte | il sole | 15 s |
| **3** | Luce | Trascinalo all'ombra. | duna gialla, ombra viola | una targa | 10 s |
| **4** | Materia | Stacca una goccia. | turchese, oro nei solchi | cinque gocce fuse | 15 s |
| **5** | Materia | Disegna con il dito. | bianca, quasi liscia: è la pausa | la punta che scava | 15 s |
| **6** | Materia | Lancia la goccia. | corallo, oro nei solchi | una goccia che rimbalza | 12 s |
| **7** | Mondo | Scegli un luogo. | nera, l'unica notte | tre gocce con dentro tre luoghi | 12 s |
| **8** | Mondo | Trascina giù e raccoglilo. | il luogo, poi il colore dell'ora | la goccia col luogo, e sopra il suo comando | 15 s |
| **fine** | Fluid Engine | — | crema, calma | il comando che sceglie l'ora di una foto | libero |

Circa un minuto e quaranta con calma. I tempi sono stime fatte sulla pagina, non misurate con persone.

**Che fine hanno fatto i due passi tolti.** Le onde di «Batti il tempo» nascono a ogni urto del lancio. Il luogo di «Resta fino a sera»
si apre nel passo 7: il sole lo attraversa da solo in due secondi, poi il passo 8 comincia lì, senza uno stacco.

### 2.1 Come ci si muove

- **Avanti.** Tasto tondo da 56 dp in basso a destra. A gesto riuscito cresce, diventa bianco e fa un piccolo salto. Non c'è nei passi 1 e 7,
  che vanno avanti col gesto: così nessuno salta la scelta del luogo.
- **Indietro.** Tasto tondo da 56 dp in alto a sinistra e gesto Indietro di Android.
- **A che punto sei.** «3 di 8», scritto in alto a destra.
- **L'invito.** Dopo due secondi di quiete un dito leggero mostra il gesto, senza farlo. Torna ogni quattro secondi e sparisce al primo
  tocco. Un gesto non viene mai fatto al posto della persona.
- **Chi non può trascinare** ha un'azione per ogni gesto (TalkBack, tastiera). Nel passo 8 «avanti» raccoglie da solo.
- **Lasciare e riprendere.** L'app ricorda il passo. Dalla fine si torna a qualunque passo con un tocco.

## 3. Storyboard

Misure sul telefono da 360×780 dp. Sul tablet le stesse scene, più larghe: il titolo sta su una riga e i luoghi sono affiancati.
**Una griglia sola:** 24 dp dai bordi sul telefono, 56 sul tablet. Nome, frasi, freccia, contatore, schede e pannelli stanno tutti lì.

### 3.1 Luce

**1 · Tocca la goccia.** Sabbia crema. *Fluid Glass* è scavato, grande quanto lo schermo: strati giallo e arancio, fondo rosso. Sotto,
una riga: *Il vetro di Fluid Engine, per le app Android.* La goccia (134 dp) sta **sulla fine di «Glass»** e fa da lente: dentro si
leggono le due *s*, più grandi e piegate ai bordi. Il nome resta intero, anche con lo schermo ridotto a 62 px.
- *All'arrivo:* la goccia rotola una volta lungo la parola, in un secondo e mezzo. È il primo effetto che si vede.
- *Trascina:* segue il dito e ingrandisce quello che trova. Non fa avanzare.
- *Tocca:* la goccia cede e dal dito parte subito il colore nuovo, in meno di un secondo. Tatto: `Success`.
- Toccare la sabbia fuori dalla goccia fa solo un'onda.

**2 · Trascina il sole.** L'ora è scavata al centro, alta circa 160 dp. Attorno, una pista ovale con un filo di colore sul fondo, che la
goccia piega; sulla pista la goccia, con il sole dentro.
- *Trascina:* un giro è un giorno. La luce arriva **dalla goccia**, quindi le ombre dentro la cifra girano con lei; sabbia, strati e
  fondo cambiano colore con l'ora. Un `Tick` a ogni ora, solo se si va piano.
- Quando il sole passa di lato, la cifra si scosta di 14 dp: non si toccano mai.
- *Riuscito:* dopo quattro ore di strada. Si parte dalle 7 e 30, sul corallo: così il passo 3 arriva con un colore diverso.

**3 · Trascinalo all'ombra.** Una duna: sopra giallo pieno, sotto viola, e in mezzo un confine netto come una lama.
- *Trascina la targa:* velo, testo e simbolo girano da soli; la scritta passa da **Al sole** ad **All'ombra** e resta sempre leggibile.
  Tatto: `Threshold` nel momento del giro. *Riuscito:* al primo giro.
- Il giallo è un ocra pieno, non limone: a cavallo del confine il bianco sulla targa deve restare sopra 3:1.

### 3.2 Materia

**4 · Stacca una goccia.** Cinque gocce fuse, su turchese. Vicino al vetro i solchi scoprono uno strato d'oro: la lente piega le strisce.
- *Tira una goccia:* il ponte si allunga e si rompe. I solchi si riscrivono attorno a ogni goccia. Tatto: `Threshold` alla rottura.
- *Riuscito:* alla prima goccia staccata.

**5 · Disegna con il dito.** Sabbia bianca quasi liscia e una goccia sola: il momento di silenzio.
- *Disegna:* il vetro segue il dito e scava. La punta è più larga del solco e resta limpida. Sotto
  restano gli strati giallo, arancio e rosso, larghi 56 dp. Il tratto resta sulla sabbia (fino a sei tratti); il vetro è lungo cinque pezzi. Tatto: `FrequentTick`. *Riuscito:* dopo 170 dp.

**6 · Lancia la goccia.** Corallo, con lo stesso oro nei solchi.
- *Lanciala:* parte con la velocità del dito, rimbalza, si schiaccia, e a ogni urto manda un'onda chiara sulla sabbia (al massimo sei).
  Dietro ha cinque pezzi, le sue posizioni di poco prima. Tatto: `Tap` a ogni urto. *Riuscito:* sopra 260 dp al secondo.

### 3.3 Mondo

**7 · Scegli un luogo.** Sabbia nera, tre gocce grandi, e accanto a ognuna il nome. Goccia e nome sono un bersaglio solo.

| luogo | la forma, anche in bianco e nero | colori |
|---|---|---|
| **Duna** | creste a S, un lato in luce e uno in ombra | oro e prugna |
| **Cratere** | un anello con un lago e un'isola | rosso e turchese |
| **Costa** | una riva in diagonale, con un'isola | crema, corallo, mare |

- *Tocca un luogo:* la goccia cresce oltre lo schermo e si è lì. Compare il nome, grande; la luce lo attraversa dal mattino al
  pomeriggio in due secondi. **È il passaggio più importante dell'app.** Tatto: `Open`.

**8 · Trascina giù e raccoglilo.** In alto una maniglia bianca con una freccia che scende.
- *Trascina giù:* il luogo si stringe sotto il dito fino a stare in una goccia. Lasciato a metà, torna su. Al rilascio la goccia
  si posa grande al centro, col luogo dentro, e **sopra il paesaggio** nasce il comando: un cursore dell'engine e l'ora scritta, in vetro
  limpido. Tenuta, la maniglia diventa una lente. Tatto: `Confirm`.
- La frase diventa **Ecco il tuo comando.** Funziona subito: trascinandolo cambiano la luce del luogo e il colore di tutta la sabbia.
- Dopo il gesto lo schermo non si può più rompere: un secondo trascinamento muove solo il comando.

### 3.4 Testi

| passo | IT | EN |
|---|---|---|
| 1 | Tocca la goccia. · Il vetro di Fluid Engine, per le app Android. | Tap the drop. · The glass of Fluid Engine, for Android apps. |
| 2 | Trascina il sole. | Drag the sun. |
| 3 | Trascinalo all'ombra. · Al sole / All'ombra | Drag it into the shade. · In the sun / In the shade |
| 4 | Stacca una goccia. | Pull a drop away. |
| 5 | Disegna con il dito. | Draw with your finger. |
| 6 | Lancia la goccia. | Throw the drop. |
| 7 | Scegli un luogo. · Duna, Cratere, Costa | Choose a place. · Dune, Crater, Coast |
| 8 | Trascina giù e raccoglilo. · Ecco il tuo comando. | Drag down to pick it up. · Here is your control. |
| fine | Adesso è un'app. · Scegli l'ora della foto, poi scatta. | Now it's an app. · Pick the time of the photo, then shoot. |
| fine, per tutti | Comandi di vetro che si leggono sempre e lasciano vedere quello che c'è sotto. · Li trovi già in FluidWeather, Fluidify, Fluid Transit e Pampa Notes. | Glass controls you can always read, that let you see what's underneath. · Already in FluidWeather, Fluidify, Fluid Transit and Pampa Notes. |
| fine, store | Scarica Pampa Store · Da lì installi le app Pampa. | Get Pampa Store · Install the Pampa apps from there. |
| fine, tecnica | Per chi crea app · Codice, Installa, Elenco, Misura · Copia · GitHub, Documentazione · Rivedi un passo | For app makers · Code, Install, List, Measure · Copy · GitHub, Documentation · Replay a step |

## 4. La fine: l'esperienza di Fluid Engine

Prima serve a tutti, poi a chi crea app. Sul telefono si scorre; sul tablet sta tutta in uno schermo, su due colonne.

**Per tutti**

| pezzo | che cosa fa |
|---|---|
| **Adesso è un'app.** | il luogo scelto in una scheda, il comando appena costruito e un tasto per scattare: si sceglie l'ora e si scatta. Le foto (al massimo tre, quattro sul tablet) si posano in alto con la loro ora |
| **Che cosa ci guadagno** | una frase sola, poi quattro app vere dove il vetro c'è già. I nomi vengono dal catalogo del Pampa Store: si citano solo app che montano `engine-ui` |
| **Scarica Pampa Store** | dice che cosa si scarica e a che cosa serve. Apre `PampaStoreLinks.DOWNLOAD_PAGE` |

**Per chi crea app**

| scheda | che cosa fa |
|---|---|
| **Codice** | 24 righe che producono davvero quella barra, come testo da selezionare e un tasto **Copia**. Sotto, che cosa manca: `FluidTheme` attorno e un'immagine dietro. Una prova compila lo stesso testo |
| **Installa** | i due comandi, con **Copia**; poi Android minimo, Jetpack Compose e la licenza GPL-3.0, che vale anche per l'app che lo usa |
| **Elenco** | i componenti **contati dal catalogo dell'API a ogni build**, divisi in famiglie che si aprono e mostrano i nomi. Il numero non si scrive mai a mano: quello di prima (258) era sbagliato, oggi il catalogo ne dà 267 |
| **Misura** | dice che cosa misura e su quale telefono, poi un tasto. Nell'app la misura è di Android (`FrameMetrics`), non un nostro orologio. Prima di misurare non mostra numeri |
| **GitHub** · **Documentazione** | aprono il repository e `docs/01-integrazione.md` |
| **Rivedi un passo** | otto simboli con il nome sotto |

- I pannelli **nascono con il loro contenuto**, non prima: niente sagome vuote.
- Scorrendo, la sabbia copre i testi sotto la barra di stato con una sfumatura.
- Aspetto (tema, accento, tatto, trasparenza), licenze e aggiornamento stanno dietro un tasto in alto a destra, che nella pagina non c'è.
- *Per dopo il lancio:* condividere il proprio disegno del passo 5. Idea buona, fuori da questa versione.

## 5. La direzione artistica

**Sabbia a strati, luce radente, colore pieno.** Da Sabbia vengono i solchi che girano attorno a vetro e lettere; da Carta gli strati,
l'ora gigante e il confine netto; da Orizzonte i luoghi che si riconoscono dalla forma.

| elemento | regola |
|---|---|
| **Colore** | ogni passo ha una sabbia, un'ombra dello stesso calore (mai grigia) e fino a tre strati sotto. I colori sono quelli della pagina, file `mondi.js` |
| **Scavo** | tre gradini, 9–12 dp di profondità, con l'ombra vera di ogni gradino |
| **Oro nei solchi** | nei passi 4 e 6, e appena nell'1, dove il solco è fondo affiora lo strato sotto. Solo vicino al vetro e sotto di lui: lontano la sabbia resta di un colore |
| **Solchi** | distanza e disegno cambiano da un passo all'altro: 14 dp sul nero, 19 sul turchese, 30 e quasi spenti sul bianco. Sotto le scritte e in alto si abbassano, e la grana si calma |
| **Sotto il vetro** | i solchi **passano**: sono quelli dritti del fondo, ingranditi. Fuori girano ad anello. È la differenza che fa vedere la lente |
| **Fronte** | il passaggio di colore parte dal dito, con un bordo di sabbia irregolare; dura 0,85 s |
| **Caratteri** | Gabarito 800 per nome, ore, frasi e titoli; Inter per il resto; JetBrains Mono per il codice. Tutti OFL |
| **Niente** | raggi di sole, foto, loghi, bagliori, scritte in sfumatura |

### 5.1 Perché prima sembrava ottone

Quattro cause, tutte trovate e tolte nella pagina. Le ultime due riguardano anche l'app:

1. sotto il vetro la sabbia era **spianata**: restava un disco liscio;
2. la luce raccolta era dipinta **dentro** la goccia invece che fuori, sul lato opposto al sole;
3. il vetro limpido **scurisce del 35%** ciò che copre, per tenere leggibile il testo. Su una sabbia chiara diventa marrone. Le gocce qui
   non portano testo: lo scuro non serve;
4. prima del vetro lo sfondo era **saturato a 1,5**, la regola del vetro smerigliato.

Le ultime due sono scelte giuste per una barra e sbagliate per una goccia: per questo servono in E1.

### 5.2 Che cosa costa a 120 Hz

Un fotogramma dura 8,3 ms, vetro compreso. **Niente di questo è stato misurato su un telefono.** Lo shader della sabbia è la parte più
pesante di tutta l'app: dodici letture dell'altezza per pixel, ognuna con rumore, distanza dalle gocce e distanza dalle lettere.

| come si fa entrare | quando |
|---|---|
| l'altezza si calcola **una volta** in un'immagine a metà risoluzione, e l'illuminazione la legge soltanto | sempre |
| si ridisegna solo il riquadro attorno al vetro che si muove | passi 1, 3, 4, 5, 6 |
| rumore e grana da un'immagine già pronta | sempre |
| metà risoluzione finché si muove, piena da fermo | passaggi, passo 2 |
| da fermo: zero fotogrammi, nessun orologio | sempre |

**Peso nell'APK:** quasi niente. Caratteri e distanze delle lettere, circa 150 KB; i luoghi sono formule, non immagini.

**Android 12 e precedenti** non hanno AGSL: ogni passo ha un'immagine già pronta, i luoghi tre che si mescolano con l'ora, circa 2 MB in tutto. Gli shader
stanno nell'app, non nell'engine: è un'eccezione alla regola di `FluidLiveBackground` che vale solo qui.

### 5.3 Le regole che vengono dalle misure

- Il vetro smerigliato passa allo scuro sotto **0,45** di luminanza e torna chiaro sopra **0,62**: nel passo 3 giallo e viola stanno
  ben oltre le due soglie.
- Una trama si vede attraverso il vetro smerigliato solo se si ripete ogni **20–40 dp**.
- **Il contrasto si misura nel punto peggiore** attorno alle lettere, non sulla media: scritte piccole almeno 4,5:1, grandi almeno 3:1.
  Nella pagina ci stanno tutte (tabella 5.4).
- L'inchiostro delle scritte **sulla sabbia** lo decide la scena, non una media letta sotto: cambia mentre la scritta è invisibile, così non
  si vede mai nera sul fondo scuro. Quello **sul vetro** lo decide l'engine.
- Fra il chiaro e lo scuro c'è una fascia di luminanza (0,15–0,28) dove né il bianco né il nero arrivano a 4,5:1. I colori delle ore la
  **saltano**: verso le 5 e verso le 18 e 30 la sabbia cambia in fretta.
- Un luogo con sopra una scritta ha un velo del colore della sua ombra, solo dove la scritta passa.
- Il vetro di serie della pagina è lo shader dell'engine: confrontato col banco sulle stesse scene ferme, differenza media **0,35**
  livelli su 255 (serie chiara), **0,29** (scura), **0,48** (gocce fuse). Il vetro **limpido** invece è come lo vogliamo, non com'è
  oggi: vedi E1.

### 5.4 I contrasti, nel punto peggiore

Misurati nella pagina con `sorgenti/prove/peggio.mjs`: telefono, tablet sdraiato e in piedi, testo al 200%, dodici ore nel passo 2, tre luoghi,
la fine anche a metà scorrimento.

| scritta | dove è peggio | prima | adesso | serve |
|---|---|---|---|---|
| «Cratere», nella fine | alle 7 | 1,28 | **5,1** | 3 |
| «Rivedi un passo», scorrendo | testo al 200% | 1,16 | **11,6** | 3 |
| «e raccoglilo.», tablet | Costa, mezzogiorno | 2,04 | **7,1** | 3 |
| «6 di 8» | telefono | 3,98 | **5,3** | 4,5 |
| «7 di 8», nel luogo aperto | tablet | 4,4 | **4,6** | 4,5 |
| «8 di 8» | tablet, Costa a mezzogiorno | non misurato | **4,7** | 4,5 |
| ora di Android, passo 2 | alle 18:24 | non misurato | **4,5** | 4,5 |
| «All'ombra» sul vetro, a cavallo del confine | telefono, a metà strada | non misurato | **3,03** | 3 |
| «Costa», nella fine | alle 17:24 | non misurato | **3,3** | 3 |
| «Trascina giù», tablet | Costa, mezzogiorno | non misurato | **3,4** | 3 |

Su 516 scritte misurate nessuna è sotto soglia. **«All'ombra» è al limite:** dipende dal vetro smerigliato dell'engine, e il giallo della duna è
stato scurito apposta. Nell'app va rimisurata sulla cattura vera.

## 6. Una scena viva alla volta

- Esistono al massimo **due** scene: quella di adesso e, durante il fronte, quella che arriva. Il fronte decide per ogni pixel quale
  delle due si calcola: non si pagano tutte e due.
- Mentre si guarda il passo *n* si **prepara** il passo *n+1*. Se non è pronto, «avanti» aspetta a riempirsi.
- Il vetro-guida sta **fuori** dalle scene: è uno, vive quanto l'app.
- In vista al massimo quattro superfici di vetro durante il percorso; nella fine nove, tutte nello stesso contenitore.

## 7. Telefono, tablet, versioni, accessibilità

| finestra | disposizione |
|---|---|
| Galaxy S25 (circa 360×780 dp, da verificare) | frase in basso a sinistra, avanti in basso a destra, il vetro nella metà alta. La fine scorre |
| Tab S9 sdraiato (1205×753 dp) | titolo su una riga, luoghi affiancati, la fine su due colonne senza scorrere |
| Tab S9 in piedi (753×1205 dp) | come il telefono, ingrandito di 1,3: titolo su due righe più in basso, vetro più grande, scheda della fine larga quanto lo schermo |

| Android | vetro | che cosa cambia |
|---|---|---|
| 13–16 | `Liquid` | tutto |
| 12–12L | `Classic` | le gocce si sovrappongono senza ponte; sfondi da immagini; niente onde |
| 8–11 | tinta piena | come sopra, con pezzi pieni curati. Percorso e gesti restano gli stessi |

**Tema.** I passi hanno i loro colori e non cambiano col tema. Il tema vale per la fine e per Aspetto.

**Accessibilità.** Bersagli da almeno 48 dp. Ogni passo annuncia frase e numero, ogni gesto ha un'azione con un nome («Stacca una
goccia»), sole e comando sono cursori con il valore letto («13:06»), i tre luoghi sono tre pulsanti, il codice è testo vero. **Movimento ridotto:** niente
fronte, onde, scia e invito; tutto arriva subito e da fermo non si disegna niente. **Testo al 200%**
(curva di Android): la frase sale e lascia il posto alla freccia, le quattro schede vanno su due righe, i tasti uno sotto l'altro, una foto
sola nella scheda; il codice scorre di lato e sfuma dove continua. Niente è tagliato. Nella pagina il percorso intero si fa già con la sola tastiera, anche a movimento ridotto.

## 8. Con che cosa si costruisce

### 8.1 Il vetro-guida e i gesti

| cosa | con che cosa |
|---|---|
| il vetro-guida | uno stato di `rememberFluidPhysicsState`, una forma `FluidForm.Group` con al massimo otto `FluidForm.Slab`, `Modifier.fluidPhysicsSurface` |
| fra un passo e l'altro | `morphTo`, che si può interrompere e riparte con la velocità che ha |
| sotto il dito | `snapTo`; al rilascio `morphTo` con la velocità del lancio |
| quello che c'è scritto sopra | `fluidPhysicsContent` |
| avanti, indietro | `FluidGlassIconButton` |
| il mondo dietro al vetro | `rememberGlassBackdrop`, `glassBackdropSource` |
| il comando | `Modifier.fluidGlass(FluidGlass.Clear)` attorno a un `FluidSlider`: esiste già oggi, senza E1 |
| vetro premuto che **resta trasparente** | non si passa `pressState`: cede e si allarga, senza bagliore. Senza toccare l'engine |
| due colori sotto il vetro | sono nella sabbia dell'app |
| tatto | `rememberFluidHaptics`, `FluidHapticEvent` |
| la fine | `FluidGlassContainer`, `fluidGlass`, `FluidSegmentedControl`, `FluidButton` |
| Aspetto, licenze, aggiornamento | `FluidGlassSheet`, `fluidAppearanceSection`, `fluidLicensesSection`, `fluidUpdateSection` |

### 8.2 ⏳ Le due aggiunte all'engine (R40)

**Nessuna E3.** Lente sulle lettere, due colori sotto il vetro e barra sul paesaggio vengono dalla sabbia dell'app, da `Clear` e da E1 ed E2.

Approvate il 22/12/2026. Si fanno **prima** di costruire l'app. Percorsi relativi a
`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`, righe della base `0738b4a2b`.

#### E1 · Vetro limpido e inchiostro automatico anche quando il vetro viaggia

**Che cosa serve.** Un'app che muove il vetro con Fluid-physics oggi ha solo quello smerigliato, e le scritte sopra non girano da sole.
Le due cose ci sono già, ma chiuse dentro. In più il limpido di oggi è pensato per portare testo: scurisce sempre del 35%.

**Dove.**
- `fluidphysics/FluidPhysicsSurface.kt:127`, `fluidPhysicsSurface`: aggiungere `glass: FluidGlass = FluidGlass.Regular` e
  `ink: FluidPhysicsInk? = null`, e passarli a `fluidPhysicsSurfaceInked` (`:205`), che accetta già `variant` (`:233`) e `ink`. Oggi
  la pubblica passa `ink = null`. Il binario cambia: serve l'overload vecchio, nascosto.
- `fluid/FluidGlassAdaptive.kt:1525` e `:1663`, `GlassInk` e `GlassInkContent`, interni: una faccia pubblica piccola
  (`rememberFluidPhysicsInk()` e `FluidPhysicsInkContent(ink) { … }`), che applichi da sola `inkAlpha()`.
- `glass/field/GlassRecipe.kt:1019`, lo scurimento: una scelta dell'app su `FluidGlass.Clear`, per esempio `FluidGlass.Clear.dimming(0f)`.
  Di serie resta 35%. C'è già la versione che segue lo sfondo (`clearDimFollow`, `GlassLiquidProfile.kt:249`), spenta.
- Per il solo `Clear` senza scurimento, i valori della pagina:

  | | di serie | nella pagina | dove |
  |---|---|---|---|
  | riflesso, sul chiaro / sullo scuro | 0,12 / 0,20 | 0,62 / 0,72, rivolto alla luce | `GlassLiquidProfile.kt:538`, `:611` |
  | filo del bordo | 0,6 dp | 0,95 dp | `rimWidth`, stesso file |
  | velo bianco, solo sullo scuro | niente | 8,5% | `GlassRecipe.kt`, dopo il velo |
  | ingrandimento da fermo | 0 | 0,22 | `GlassRecipe.kt:926`; lo shader lo sa già fare |

  **L'ingrandimento dev'essere un valore scelto dall'app**, non fisso: la pagina usa 0,19 nell'apertura (con la rifrazione al 62%, se no le
  lettere si rompono), 0,06 sui luoghi, 0,04 sulla barra, 0,22 altrove.

  La saturazione si toglie già dall'app con `optics.vibrancy = 1f`.

**Come si prova.** Con i valori di serie ogni immagine resta uguale **al bit**: `GlassRecipeTest`, `PhysicsLiquidTest` e
`FluidPhysicsMaterialTest` verdi senza toccarle. Prove nuove: la ricetta di `Clear` in viaggio e da ferma è la stessa; `dimming(0f)` su
fondo bianco non lo scurisce; una targa che attraversa un confine bianco-nero gira una volta sola, a tre velocità, e il testo resta
sopra 4,5:1. Poi Tab S9, e S25 quando c'è.

**Che cosa costa.** Quattro file, tre aggiunte pubbliche, un overload nascosto, cinque o sei prove nuove. In funzione: a chi non lo usa
zero; a chi lo usa la sonda dello sfondo, la stessa dei menu. Rischio basso per variante e inchiostro, **medio** per riflesso e ingrandimento: cambiano l'aspetto e vanno guardati da Alessio.

#### E2 · Il ponte fra le gocce anche da ferme

**Che cosa serve.** Due gocce vicine e ferme devono poter restare attaccate. Oggi il collo esiste solo in viaggio: appena la molla si
posa, le cinque gocce del passo 4 si separano. Fu una scelta di Alessio (11 e 16 novembre) e **resta quella di serie**: si aggiunge
solo la possibilità di chiederlo.

**Dove.**
- `fluidphysics/FluidForm.kt:107`, `FluidForm.Group`: un campo `restFused: Boolean = false`.
- `fluidphysics/FluidPhysicsState.kt:692`: a riposo `buildRestPlan` riceve `heldNeck` o `heldFusion`, azzerati all'arrivo (`:462`,
  `:498`). Con `restFused` riceve la coordinata del collo data dalla **distanza**, che esiste già:
  `physicsNeckEncode(physicsNeckReachCoordinate(varco, blendRadius))` (`fluidphysics/FluidPhysicsNeck.kt:110`). Il collo di un viaggio
  deve **arrivare** a quel valore, non a −1: `physicsNeckAt`, stesso file.
- `fluidphysics/FluidPhysicsShadow.kt:318`: lo stesso valore per l'ombra, o l'ombra resta di due gocce.
- Per i contenitori la strada è già quasi fatta: `FluidGlassContainer` ha `restFused` (`fluid/FluidGlassContainer.kt:457`, `:3824`, `:4212`),
  acceso solo dalla manopola di prova `fusionPreview` (`:450`). Si può aprire come parametro, ma all'app non serve.
- `blendRadius` è in **pixel** (48 di serie, 16 dp su un S25): conviene un aiuto in dp. Il passo 4 vuole circa 22 dp, il 5 circa 24.

**Come si prova.** Spento: `RestStateDisciplineTest`, `PhysicsNeckTest`, `PhysicsNeckTimeTest` e `PhysicsPlaneNeckTest` verdi senza toccarle.
Prove nuove: due cerchi a 8 dp restano una sagoma sola due secondi dopo la posa, e l'ultimo fotogramma del viaggio è uguale al primo da
fermo; allontanandoli, il ponte si rompe una volta e non torna; ombra e bordo seguono il collo; da fermo zero fotogrammi. Poi Tab S9: tira,
rilascia, aspetta.

**Che cosa costa.** Quattro file, un campo pubblico, quattro o cinque prove nuove: più piccolo di E1. In funzione: a chi non lo usa zero;
da fermo niente in più, perché il campo a più pezzi si calcola già così. Rischio **medio**, tutto nel momento della posa: se collo in viaggio e collo da fermo non coincidono si vede uno scatto.

**Se E2 non arriva:** nel passo 4 le gocce si sovrappongono davvero, oppure si usa `fluidGlassUnion`. Il percorso resta in piedi.

### 8.3 Che cosa della pagina non sarà identico nell'app

- **La sabbia fuori dal telefono** è della pagina: nell'app c'è solo lo schermo.
- **Il vetro limpido** è quello che chiediamo con E1. Senza, le gocce sono più scure e meno nitide.
- **Ombra e luce raccolta** accanto alle gocce sono dipinte nella sabbia: lo sfondo deve sapere dove sta il vetro.
- **La gelatina** del vetro premuto e lanciato nell'app è più ricca: la pagina ha solo molle semplici.
- **La maniglia che diventa lente** quando la si tiene è quella del `FluidSlider`: nell'app la fa l'engine, con la sua molla.
- **Il codice** nella pagina si prende col tasto Copia (e lo leggono tastiera e lettore di schermo); nell'app si seleziona anche col dito.
- **«Misura»** nella pagina misura il browser; nell'app legge `FrameMetrics`.
- **L'icona usa la rifrazione al contrario, apposta.** È resa con lo shader dell'engine, ma con `refraction` **positiva** e pari a
  ingrandimento × raggio; nella ricetta di serie è negativa (`-0,9 × spessore`). Così sul bordo gli strati dentro la goccia si riattaccano a
  quelli fuori. **Non è un errore e non va portata nell'app:** lì il vetro resta quello della ricetta. Anche riflessi, bordo, ombra e luce
  sulla sabbia dell'icona sono una rifinitura solo sua (`sorgenti/prove/icona-vetro.js`).
- **Il tratto del passo 5** nella pagina è un disegno ricalcato a ogni movimento; nell'app va in un'immagine a parte, che cresce.

## 9. Tabella di copertura

| novità della 4.0 | dove |
|---|---|
| Materiale `Liquid`, lente, dispersione | 1, 4, 6, 7 |
| Adattività chiaro/scuro | 3, 8 |
| Vetro che nasce, si divide e si unisce | ogni passaggio, 4, fine |
| Fluid-physics: forme, gruppi, molle interrompibili | 4, 5, 6, 8 |
| Vetro premuto | 1, 6 |
| Regolare e limpido | 3 contro 1, 4, 7 e 8 |
| Aptica | un colpo per momento, in ogni passo |
| Zero fotogrammi da fermo | fine, Misura |
| Componenti | 8 (il comando), fine |
| Aspetto, accento, AMOLED | fine, Aspetto |

**Resta fuori**, perché allungherebbe senza aggiungere un'idea: IA e Aria, visori, scanner, widget, account, persone, codici QR,
grafici come passo a sé, l'onda (`FluidSweepHost`), l'inclinazione. `:sample` resta il laboratorio completo.

## 10. Come si dice «è fatto bene»

| criterio | come si misura |
|---|---|
| si capisce in tre secondi | a una persona che non sa cos'è si mostra ogni passo per tre secondi: deve fare il gesto giusto |
| dura quanto deve | percorso intero fra 1 e 2 minuti |
| il vetro è limpido | in ogni passo il bordo della goccia si vede su una foto rimpicciolita a 124 px di larghezza; a 62 px si legge ancora «Fluid Glass» |
| 120 Hz nei passaggi | Perfetto: fotogramma sotto 8,3 ms al 95° percentile in tutti e otto |
| zero fotogrammi da fermo, in ogni passo | contatore per 2 secondi dopo l'assestamento e fra un invito e l'altro |
| niente salti | passaggi interrotti a metà, avanti e indietro, senza che il vetro cambi forma in un fotogramma |
| testo 4,5:1, grande e simboli 3:1, **nel punto peggiore** | cattura di ogni passo, a dodici ore nel passo 2, nei tre luoghi, e con la fine scorsa a metà |
| bersagli da 48 dp | tutti, comprese freccia e schede |
| TalkBack e testo al 200% | percorso intero senza guardare lo schermo; nessun taglio |

## 11. Video, store e icona

### 11.1 Il video

**42 secondi**, il percorso intero in una ripresa sola. La versione fatta dalla pagina è in `…\sabbia\fluid-glass-percorso.mp4`: 1920×1080, 60
fotogrammi, senza audio. L'ordine non è quello dell'app: **disegno e gocce vengono prima**, perché sono la cosa che si capisce senza leggere.
Niente telefono attorno, niente barra di stato, niente testi oltre a quelli dell'app.

| | passo | da | che cosa si vede |
|---|---|---|---|
| **V1** | 5 | 0 s | il vetro scava i colori nella sabbia bianca |
| **V2** | 4 | 3 s | due gocce si staccano, su turchese e oro |
| **V3** | 1 | 7 s | *Fluid Glass*, con la lente sulle lettere |
| **V4** | 2 | 9 s | un giorno intero: corallo, crema, rosso, notte |
| **V5** | 3 | 14 s | la targa passa nell'ombra e gira |
| **V6** | 6 | 17 s | il lancio, le onde |
| **V7** | 7 | 20 s | si sceglie il cratere e ci si entra |
| **V8** | 8 | 25 s | il luogo si raccoglie e diventa il comando |
| **V9** | fine | 30 s | l'ora della foto, due scatti; la camera si avvicina e torna |
| **V10** | — | 37 s | torna *Fluid Glass*, e sotto **pampa-apps.com** |

- **Riprese vere:** Tab S9, e S25 quando c'è, con app, E1 ed E2 pronte. V10 solo quando pampa-apps.com risponde ([sito.md](sito.md)).
- **Musica:** un colpo su ogni cambio di colore; sono nove e cadono a distanze quasi regolari. Da scegliere, con licenza.
- **Taglio da 20 secondi:** V1, V2, V4, V7, V10.

### 11.2 Le immagini dello store

Composte apposta, non schermate: vetro più grande, niente barra di stato, niente tasti. Una grande da 1024×500 e cinque verticali 9:16:
*Fluid Glass* · *Si stacca come acqua.* · *Si legge sempre.* · *La luce lo segue.* · *Ecco il tuo comando.* Sono pronte come prova; quelle vere si
rifanno dall'app con la Regia.

### 11.3 L'icona

**Scelta da Alessio il 22/12/2026: la A, «Vetro vero».** Una goccia sugli strati di sabbia (mare, oro, arancio e rosso): la lente li ingrandisce al
centro e li piega sul bordo. È la stessa idea del passo 1, senza lettere. Si vede in `…\sabbia\17-icona.jpg`.

File di partenza in `…\sabbia\icona\vetro-A\`:

| file | a che cosa serve |
|---|---|
| `intera-2048.png` | l'originale, 108 dp a 2048 px: da qui si ricavano tutte le densità |
| `davanti-432.png` | il livello davanti dell'icona adattiva, **già completo**: goccia, strati, ombra e luce |
| `sfondo-432.png` | il livello dietro, i soli strati: si vede solo se il telefono sposta i livelli |
| `una-tinta-432.png` | il livello `monochrome`, per le icone a tema |
| `icona-512.png` | la scheda dello store |
| `piccola-432.png` | una resa apposta per 48 px e meno, **solo dove il file lo scegliamo noi** (sito, segno nella scheda del browser). Android rimpicciolisce da solo quella grande |

- La goccia sta tutta nel cerchio sicuro di 66 dp. Niente dipende dal movimento dei livelli.
- La B, più bombata, resta in archivio in `vetro-B`; la prima, piatta, in `prima-piatta`. Non si usano.

## 12. Che cosa ha deciso Alessio, e che cosa resta

**Deciso il 22/12/2026:** le schermate, così come sono nella pagina; l'icona A (11.3); si costruisce.

**Resta da vedere sul dispositivo:**
1. **Riflesso e ingrandimento del limpido** (E1): sono valori d'aspetto.
2. **«All'ombra» a cavallo del confine** (5.4): 3,03 dove serve 3, va rimisurata sulla cattura vera.

Nell'app niente si muove finché non si tocca, a parte l'invito e la goccia che rotola all'apertura.

## 13. Che cosa non è verificato

- Niente è stato visto su un dispositivo Android. Il primo è il Tab S9; l'S25 arriva quando lo dice Alessio. La pagina è stata provata su un PC con una scheda video potente: 69 fotogrammi al secondo.
- I costi della sezione 5.2 sono ragionamenti sullo shader della pagina, non misure. È il rischio più grande del progetto.
- I passaggi con `morphTo` fra gruppi con un numero diverso di pezzi: provati nella pagina, non con l'engine.
- La prova dei tre secondi e i tempi: da fare con persone vere.
- Le finestre piccole (schermo diviso) non sono disegnate. Tablet in piedi e testo al 200% sono disegnati su tre schermate ciascuno, le altre si
  provano nell'app.
- Quali app citare nella fine va ricontrollato sul catalogo il giorno dell'uscita.
