# Fluid Glass 4.0 · Design

L'app di presentazione del Fluid Engine 4.0, disegnata da zero. Il piano per costruirla sta in
[piano-costruzione.md](piano-costruzione.md); la pagina web che la accompagna in [sito.md](sito.md).

- **Stato:** la struttura a passi e i nomi dei capitoli sono scelti da Alessio (21/12/2026). **La direzione artistica no:** ce
  ne sono tre da provare (sezione 5). Nessun codice dell'app scritto.
- **Base controllata:** `0738b4a2b`. Ogni nome di API citato qui è stato cercato nei sorgenti di quella base.
- **Segno ⏳:** la cosa dipende da un lavoro della R40 non ancora unito, o da una richiesta all'engine (sezione 8.2).
- **Pubblico:** tutti, con un angolo tecnico alla fine.

## 1. L'idea

**Un solo pezzo di vetro, dal primo tocco all'ultimo.**

Chi apre l'app non trova un menu. Trova una goccia di vetro e una parola: *Toccalo*. Il mondo si accende a partire dalla goccia,
e da lì quel pezzo di vetro non se ne va più: diventa il sole di una giornata, una targa, un grappolo di gocce, un tratto
disegnato, un tamburo, una palla, tre finestre su tre luoghi, un luogo intero. Alla fine diventa i pannelli del Fluid Engine.

Tre regole tengono insieme tutto:

1. **Un passo, un'idea, un gesto.** Una frase di due o tre parole. Mai un tutorial, mai un paragrafo.
2. **Niente tagli.** Il vetro del passo di prima diventa quello dopo, e lo sfondo si trasforma sotto di lui.
3. **Quello che si vede è l'engine vero.** Sono nostri solo gli sfondi.

## 2. Il percorso

Dieci passi, quattro capitoli, poi l'engine. La colonna «forza» è la curva: apre forte, scopre, sale fino al luogo, si chiude.

| | capitolo | frase | gesto | il vetro è | forza | tempo |
|---|---|---|---|---|---|---|
| **1** | Luce | Toccalo. | tocco | una goccia sul nome dell'app | ●●●●● | 6 s |
| **2** | Luce | Fai passare un giorno. | trascina il sole | il cursore delle ore | ●●●● | 15 s |
| **3** | Luce | Portalo nel buio. | trascina dal chiaro allo scuro | una targa che si legge sempre | ●● | 12 s |
| **4** | Materia | Staccane una. | tira una goccia | cinque gocce fuse | ●●●● | 15 s |
| **5** | Materia | Disegna col vetro. | disegna | il tratto del dito | ●●● | 15 s |
| **6** | Ritmo | Batti il tempo. | quattro colpi | quattro tamburi | ●●● | 12 s |
| **7** | Ritmo | Lanciala. | lancia | una goccia che rimbalza | ●●● | 12 s |
| **8** | Mondo | Scegli dove andare. | tocca un luogo | tre gocce con dentro tre mondi | ●●●●● | 10 s |
| **9** | Mondo | Resta fino a sera. | trascina l'ora | il luogo, a tutto schermo | ●●●●● | 25 s |
| **10** | Mondo | Portalo con te. | trascina giù | il luogo che rientra nella goccia | ●●●● | 10 s |
| **fine** | Fluid Engine | — | si esplora | i pannelli dell'engine | ●● | libero |

In tutto **circa due minuti e un quarto** facendo ogni gesto con calma; meno di un minuto per chi tocca solo «avanti». I tempi
sono stime fatte sulla pagina di prova, non misurate con persone.

### 2.1 Come ci si muove

- **Avanti.** Un tasto tondo di vetro in basso a destra, sempre presente e discreto. Quando il gesto è riuscito cresce, si riempie
  di colore e fa un piccolo salto: è il segno chiarissimo. Nei passi 1 e 8 il gesto porta avanti da solo.
- **Indietro.** Freccia in alto a sinistra e gesto Indietro di Android: il vetro rifà la strada al contrario.
- **A che punto sei.** Dieci puntini sul bordo destro, raccolti per capitolo; quello di adesso è un trattino. Nessun numero.
- **Lasciare e riprendere.** L'app ricorda il passo: riaprendola il vetro è già dov'era. Chi ha già finito riparte dall'apertura,
  e dai pannelli dell'engine torna a qualunque passo con un tocco.
- **Chi ha fretta** tocca avanti senza fare il gesto. Un passaggio si può interrompere a metà: il successivo parte da lì.

## 3. Storyboard

Per ogni passo: che cosa si vede, che cosa succede, quando è riuscito, come diventa il successivo. «Mondo» è lo sfondo: com'è
fatto dipende dalla direzione scelta (sezione 5), **che cosa fa** è uguale per tutte.

### 3.1 Luce

**1 · Toccalo.** Notte. Il nome dell'app è dentro al mondo, grande quanto lo schermo, e una goccia limpida da 160 dp gli sta
sopra e ne piega le lettere.
- *Tocco:* la goccia cede e si riprende; dal punto toccato il mondo si apre a cerchio in poco più di un secondo e diventa
  giorno. Tatto: `GestureStart`, poi `Success` quando il cerchio ha finito.
- *Riuscito:* subito; va avanti da solo. **Passaggio:** la goccia scende, si allarga nel cursore e al centro nasce il sole.

**2 · Fai passare un giorno.** Il cursore delle ore, largo 320 dp: 24 tacche, il sole (di notte la luna), l'ora scritta.
- *Trascina* il sole, oppure lo schermo in su e in giù: luce, ombre e colori di tutto il mondo seguono l'ora. Un `Tick` a ogni ora,
  solo se si va piano.
- *Riuscito:* dopo cinque ore di strada. **Passaggio:** il cursore si stringe in una targa e sale.

**3 · Portalo nel buio.** Il mondo è diviso: chiaro in alto, scuro in basso. Sulla targa c'è scritto **Sono chiaro**.
- *Trascinala giù:* velo, testo e simbolo girano da soli, e la scritta diventa **Sono scuro**. È l'adattività dell'engine, detta
  in due parole. Tatto: `Threshold` nel momento del giro.
- *Riuscito:* al primo giro. **Passaggio:** la targa si gonfia e si divide in cinque gocce ancora attaccate.

### 3.2 Materia

**4 · Staccane una.** Cinque gocce fuse in una macchia sola.
- *Tira una goccia:* il ponte si allunga, si assottiglia e si rompe; il resto si ricompone. Si possono spostare tutte.
  Tatto: `Threshold` alla rottura.
- *Riuscito:* alla prima goccia staccata. **Passaggio:** le gocce tornano una sola.

**5 · Disegna col vetro.** Una goccia piccola al centro.
- *Disegna:* il dito lascia un tratto di vetro largo 50 dp; oltre 270 dp la coda segue la punta, perché un gruppo ha al massimo
  otto pezzi. Tatto: `FrequentTick`.
- *Riuscito:* dopo 170 dp di tratto. **Passaggio:** il tratto si raccoglie in quattro gocce.

### 3.3 Ritmo

**6 · Batti il tempo.** Quattro tamburi di vetro, 100 dp l'uno.
- *Ogni colpo* affonda il vetro e manda un'onda circolare che attraversa il mondo; le onde si incrociano (al massimo cinque).
  Tatto: quattro colpi diversi, uno per tamburo.
- *Riuscito:* al quarto colpo. **Passaggio:** i tamburi si fondono e la goccia scende.

**7 · Lanciala.** Una goccia da 92 dp.
- *Lanciala:* parte con la velocità del dito, rimbalza sui bordi, si schiaccia e manda un'onda a ogni urto. Dietro lascia sei gocce
  via via più piccole: sono le sue posizioni di poco prima, cioè i fotogrammi. Tatto: `Tap` a ogni urto, più forte se è veloce.
- *Riuscito:* sopra 260 dp al secondo. **Passaggio:** la goccia ne fa nascere altre due, e dentro si accendono tre luoghi.

### 3.4 Mondo

**8 · Scegli dove andare.** Tre gocce grandi (208, 168 e 140 dp). Dentro ognuna c'è un luogo vero, piegato dal bordo.
- *Tocca un luogo* e la goccia cresce fino a superare lo schermo: si attraversa il vetro e si è lì. Le altre due si fondono nel
  cursore delle ore. **È il passaggio più importante di tutta l'app.** Tatto: `Open`.

**9 · Resta fino a sera.** Il luogo a tutto schermo, il nome in grande, lo stesso cursore del passo 2.
- *Trascina l'ora:* alba, giorno, tramonto, notte. È il momento da guardare e basta.
- *Riuscito:* dopo cinque ore. **Passaggio:** il cursore si ritira.

**10 · Portalo con te.** Il luogo è ancora a tutto schermo.
- *Trascina giù:* si stringe sotto il dito fino a stare in una goccia; attorno compaiono le altre sette, ognuna col suo luogo.
  Lasciato a metà, torna su. Tatto: `Confirm`.
- **Passaggio:** le otto gocce diventano i quattro pannelli della fine.

I luoghi sono otto, con nomi inventati uguali in tutte le lingue: Aurea, Kessar, Cinabra, Nivora, Ondara, Corallis, Altena, Vetria.

### 3.5 Testi

| passo | IT | EN |
|---|---|---|
| 1 | Toccalo. | Touch it. |
| 2 | Fai passare un giorno. | Let a day go by. |
| 3 | Portalo nel buio. · Sono chiaro / Sono scuro | Take it into the dark. · I'm light / I'm dark |
| 4 | Staccane una. | Pull one away. |
| 5 | Disegna col vetro. | Draw with glass. |
| 6 | Batti il tempo. | Tap a beat. |
| 7 | Lanciala. | Throw it. |
| 8 | Scegli dove andare. | Choose where to go. |
| 9 | Resta fino a sera. | Stay until evening. |
| 10 | Portalo con te. | Take it with you. |
| fine | Lo stesso vetro, nella tua app. | The same glass, in your app. |

## 4. La fine: l'esperienza di Fluid Engine

Le otto gocce diventano quattro vetri. È un di più, non il centro: **una schermata sola**, curata, senza un secondo livello di menu.

| pezzo | che cosa fa |
|---|---|
| **I dieci passi** | dieci simboli in un pannello: un tocco e il vetro torna a quel passo |
| **Codice** | le righe vere che fanno il vetro appena usato, al massimo otto, con Copia. Una prova controlla che compilino |
| **Fotogrammi** | le barre degli ultimi fotogrammi mentre si tocca; da fermo scrive **0**. È la prova più forte per chi sviluppa |
| **Componenti** | quanti sono e quali famiglie. Oggi in `engine-ui` ci sono 258 funzioni componibili pubbliche che cominciano per `Fluid` |
| **GitHub** | apre il progetto |
| **Ricomincia** | torna alla goccia |

Qui stanno anche le cose che servono e che il percorso non deve mostrare: **Aspetto** (tema, accento, tatto, trasparenza), licenze
(l'app è GPL-3.0) e aggiornamento, dietro un tasto solo in alto a destra.

Il resto dell'engine, cioè barre, fogli, grafici, ruote, si vede toccando una famiglia in **Componenti**: ognuna apre un esempio
vivo, uno alla volta, nello stesso pannello. All'uscita bastano sei esempi: tab bar, foglio, menu, ricerca, ruota, grafico.

## 5. La direzione artistica: tre strade, da scegliere

La pagina di prova è in `D:\fluid-engine-archivio\fluid-glass-4\direzioni\index.html`: si apre con un doppio clic, senza server. Il
percorso è lo stesso per tutte; cambia di che cosa è fatto il mondo.

| | **A · Carta** | **B · Sabbia** | **C · Orizzonte** |
|---|---|---|---|
| il mondo | fogli di carta ritagliati e impilati, con ombre vere | sabbia pettinata, luce radente; i solchi girano attorno al vetro | un lago e una montagna quasi fotografici |
| 1 | notte di carta, il nome intagliato; al tocco i fogli si aprono | il nome inciso; al tocco nascono i cerchi | il nome dietro la cima; al tocco viene l'alba |
| 2 | l'ora è ritagliata al centro, 24 manifesti | il sole orbita attorno all'orologio | la parola dell'ora sta dietro la montagna |
| 3 | dalla crema al blu, foglio per foglio | sabbia bianca e sabbia nera | dal cielo al bosco |
| 4–7 | un rilievo nuovo e un colore nuovo a ogni passo | una sabbia di colore nuovo a ogni passo | la camera scende sul lago, nel riflesso |
| 8–10 | i luoghi sono rilievi di carta | i luoghi sono rilievi di sabbia | i luoghi sono paesaggi a tutte le ore |
| il rischio | il vetro è meno protagonista su un fondo già forte | è la più scura e la più monocroma | assomiglia di più a quello che fanno altri, e pesa |

I rilievi degli otto luoghi sono veri e gli stessi nelle tre strade: dati di altitudine USGS, di pubblico dominio.

### 5.1 Che cosa costa a 120 Hz

Un fotogramma dura 8,3 ms, vetro compreso. **Niente di questo è stato misurato su un telefono.**

| | mentre si muove | da fermo | come si fa entrare |
|---|---|---|---|
| **A** | il campo si legge molte volte per pixel (bordi e fino a sette ombre, il doppio durante un passaggio): troppo a piena risoluzione | zero | il campo si calcola prima in un'immagine piccola, e lo shader la legge soltanto; metà risoluzione durante i passaggi |
| **B** | la più pesante per la GPU: rumore, distanza dalle gocce e nove passi d'ombra per pixel | zero | grana già pronta in un'immagine; si ridisegna solo attorno al vetro che si muove; metà risoluzione |
| **C** | la più leggera per la GPU: due immagini mescolate e una inclinata | zero | il costo è memoria: circa 10 MB per immagine aperta, una dozzina in vista. Si aprono prima quelle del passo dopo |

**Peso nell'APK**, dai file della pagina: A e B circa 0,7 MB di rilievi; C circa 16 MB sul telefono, 20 MB con le immagini
orizzontali del tablet.

### 5.2 Come si disegnano gli sfondi

- **A e B** chiedono shader AGSL, quindi Android 13. È un'eccezione alla regola dell'engine per i suoi sfondi
  (`FluidLiveBackground`): vale solo per questa app. Da Android 8 a 12 ogni passo ha tre immagini già pronte che si mescolano.
- **C** usa solo immagini: la camera che si inclina è una trasformazione prospettica di `Matrix`, che c'è da sempre. Solo le onde
  del passo 6 chiedono lo shader.
- **Nessun orologio.** Il mondo si muove per il dito, per una molla o per un passaggio. Da fermo: zero fotogrammi.
- **Un fondale solo.** Il mondo si registra con `Modifier.glassBackdropSource(…)` e il vetro lo legge; i luoghi dentro le gocce si
  disegnano nella stessa registrazione, **sotto** il vetro che li piega.

### 5.3 Le regole che vengono dalle misure

Dal banco ottico (`tools/glassbench`), valide per ogni direzione:

- una trama si vede attraverso il vetro smerigliato solo se si ripete ogni **20–40 dp**; più fitta diventa grigio;
- il vetro passa allo scuro sotto **0,45** di luminanza e torna chiaro sopra **0,62**: dove stanno i comandi il mondo dev'essere
  chiaramente da una parte;
- il vetro limpido scurisce quello che copre fino al 35%: su un giallo diventa oliva. Dove il vetro è limpido il mondo è scuro o
  saturo.

La pagina usa lo shader del vetro dell'engine portato in WebGL. Confrontata col banco sulle stesse scene ferme, la differenza media
dentro il vetro è **0,35** livelli su 255 (serie chiara), **0,29** (serie scura) e **0,48** (gocce fuse).

## 6. Una scena viva alla volta

- Esistono al massimo **due** scene: quella di adesso e, durante il passaggio, quella che arriva. Le altre non sono composte.
- Mentre si guarda il passo *n* si **prepara** il passo *n+1*: immagini aperte, campi calcolati, shader compilati. Se non è pronto,
  il segno «avanti» aspetta a riempirsi: mai un passaggio a scatti.
- Il vetro-guida sta **fuori** dalle scene: è uno, vive quanto l'app, e le scene gli dicono solo che forma prendere.
- Al massimo quattro superfici di vetro in vista: il vetro-guida, avanti, indietro e, alla fine, i pannelli.

## 7. Telefono, tablet, versioni, accessibilità

| finestra | disposizione |
|---|---|
| Galaxy S25 (circa 360×780 dp, da verificare) | frase in basso a sinistra, avanti in basso a destra, il vetro nel terzo centrale |
| Tab S9 sdraiato (1205×753 dp) | le stesse posizioni, forme più grandi del 15–40%, cursore al centro in basso |
| Tab S9 in piedi (753×1205 dp) | come il telefono, contenuto largo al massimo 560 dp |

| Android | vetro | che cosa cambia |
|---|---|---|
| 13–16 | `Liquid` | tutto |
| 12–12L | `Classic`: sfocatura, bordo, ombra | le gocce si sovrappongono senza ponte; sfondi A e B da immagini; niente onde |
| 8–11 | tinta piena | come sopra, con pezzi pieni curati. Il percorso e i gesti restano gli stessi |

**Tema.** I passi hanno i loro colori e non cambiano col tema. Il tema vale per la fine e per Aspetto; con AMOLED l'apertura e il
passo 10 partono da nero pieno.

**Accessibilità.** Ogni passo è un nodo con un nome, uno stato e un'azione: «Fai passare un giorno, ore 12, regolabile». Ogni gesto
ha la sua azione di TalkBack e i tasti volume dove serve. Avanti è sempre raggiungibile. **Movimento ridotto:** i passaggi
diventano una dissolvenza breve, le onde e la scia non ci sono, il vetro arriva subito. Testo al 200%: la frase va su tre righe e la
scena si stringe.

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
| tatto | `rememberFluidHaptics`, `FluidHapticEvent` |
| la fine | `FluidGlassContainer`, `fluidGlass`, `FluidSegmentedControl`, `FluidButton` |
| Aspetto, licenze, aggiornamento | `FluidGlassSheet`, `fluidAppearanceSection`, `fluidLicensesSection`, `fluidUpdateSection` |
| la ripartenza | un valore nostro, accanto a `EngineSettingsStore` |

### 8.2 ⏳ Due richieste all'engine

Cercando nei sorgenti sono uscite due cose che la pagina di prova mostra e che **le API pubbliche di oggi non permettono**. Vanno decise
prima di costruire i passi 1 e 4.

| | che cosa manca | dove si vede | proposta | se non si fa |
|---|---|---|---|---|
| **E1** | `fluidPhysicsSurface` pubblica non accetta la variante limpida né l'inchiostro che gira da solo: ci sono, ma solo nella versione interna (`fluidPhysicsSurfaceInked`, parametri `variant` e `ink`) | passi 1, 3–8, 10 | un parametro pubblico `glass: FluidGlass` e lo stato dell'inchiostro | gocce smerigliate invece che limpide, e la targa del passo 3 fatta con `fluidGlass` in un `FluidGlassContainer` |
| **E2** | il ponte fra due pezzi esiste «solo in viaggio»: a riposo due gocce vicine tornano separate (KDoc di `FluidPhysicsSurface.kt`) | passi 4 e 5: gocce ferme e ancora attaccate | tenere il ponte a riposo quando chi chiama lo chiede | le gocce ferme si sovrappongono davvero, o si usa `fluidGlassUnion` |

Il raggio del ponte nella pagina è 22–30 dp; quello di serie (`blendRadius`) è 48 **pixel**, cioè 16 dp su un S25. Si sceglie sul telefono.

### 8.3 Che cosa della pagina non sarà identico nell'app

- **Il mondo fuori dal telefono** (carta e sabbia che continuano sul tavolo) è della pagina: nell'app c'è solo lo schermo.
- **La luce raccolta sotto le gocce** nella sabbia è dipinta nello sfondo, non dal vetro. Si può fare uguale, ma lo sfondo deve
  sapere dove sta il vetro.
- **La gelatina** del vetro premuto e lanciato nell'app è più ricca: la pagina ha solo molle semplici.
- **Le ore di C** nella pagina sono immagini compresse forte; nell'app si sceglie la qualità.

## 9. Tabella di copertura

| novità della 4.0 | dove |
|---|---|
| Materiale `Liquid`, lente, dispersione | 1, 4, 8 |
| Adattività chiaro/scuro | 2, 3, 9 |
| Vetro che nasce, si divide e si unisce | ogni passaggio, 4, fine |
| Fluid-physics: forme, gruppi, molle interrompibili | 4, 5, 7, 10 |
| Vetro premuto | 1, 6 |
| Regolare e limpido | 2 e 3 contro 1 e 4 |
| Aptica | un colpo per momento, in ogni passo |
| Zero fotogrammi da fermo | fine, Fotogrammi |
| Componenti: barre, fogli, menu, ricerca, ruote, grafici | fine, Componenti |
| Aspetto, accento, AMOLED | fine, Aspetto |

**Resta fuori**, perché allungherebbe senza aggiungere un'idea: IA e Aria, visori, scanner, widget, account, persone, codici QR,
grafici come passo a sé, l'onda (`FluidSweepHost`), l'inclinazione. `:sample` resta il laboratorio completo.

## 10. Come si dice «è fatto bene»

| criterio | come si misura |
|---|---|
| si capisce in tre secondi | a una persona che non sa cos'è si mostra ogni passo per tre secondi: deve fare il gesto giusto |
| dura quanto deve | percorso intero fra 2 e 3 minuti, sotto 1 minuto con solo «avanti» |
| 120 Hz nei passaggi | Perfetto: fotogramma sotto 8,3 ms al 95° percentile in tutti e dieci |
| zero fotogrammi da fermo, in ogni passo | contatore per 2 secondi dopo l'assestamento |
| una scena viva | conteggio delle composizioni nelle prove |
| niente salti | passaggi interrotti a metà, avanti e indietro, senza che il vetro cambi forma in un fotogramma |
| testo sul vetro 4,5:1, simboli 3:1 | cattura di ogni passo |
| TalkBack e testo al 200% | percorso intero senza guardare lo schermo; nessun taglio |

## 11. Scaletta video

Circa **65 secondi**. Il video è il percorso: una ripresa sola che sembra non staccare mai, perché l'app non stacca.

| | passi | durata | che cosa si vede | testo a schermo IT / EN |
|---|---|---|---|---|
| **V1 · Il tocco** | 1 | 6 s | buio, un dito, il mondo si accende | — |
| **V2 · Un giorno** | 2 | 8 s | dall'alba alla notte con un dito solo | Un giorno in un dito / A day at your fingertip |
| **V3 · Chiaro e scuro** | 3 | 5 s | la targa attraversa il confine e gira | Si legge sempre / Always readable |
| **V4 · Le gocce** | 4, 5 | 11 s | una si stacca, poi il tratto di vetro | Si divide. Si unisce. / It splits. It joins. |
| **V5 · Il ritmo** | 6, 7 | 8 s | quattro colpi a tempo con la musica, il lancio | — |
| **V6 · Il mondo** | 8, 9 | 15 s | la goccia diventa il luogo; un giorno intero | Entra / Step inside |
| **V7 · Il ritorno** | 10, fine | 7 s | il luogo rientra, le gocce diventano i pannelli dell'engine | Fluid Engine 4.0 |
| **V8 · L'indirizzo** | — | 5 s | la goccia si posa sull'indirizzo e lo ingrandisce | pampa-apps.com |

- **Versione da 30 secondi:** V1, V2, V4 (solo la goccia che si stacca), V6, V8.
- **Dispositivi:** S25 per tutto; Tab S9 sdraiato per V2 e V6. Un'inquadratura larga con tutti e due in V7.
- **Quando si gira:** V1–V6 appena l'app è pronta e E1/E2 sono decise; V7 e V8 quando pampa-apps.com risponde ([sito.md](sito.md)).
- **La Regia** resta come nel piano: una build a parte che fa partire un passo e rifà da sola i gesti, sempre uguali. Come registrare a
  120 Hz è ancora da provare.

## 12. Che cosa decide Alessio

1. **La direzione:** A, B o C. *Consiglio: A.* È l'unica che si riconosce da un fotogramma, pesa pochissimo e ogni passo è già un
   manifesto. C è la più emozionante al primo sguardo e la più vicina a quello che la gente ha già visto.
2. **Dieci passi** più la fine. *Consiglio: sì.* Se devono essere otto, si tolgono il 3 e il 6.
3. **E1 ed E2** (sezione 8.2): due piccole aggiunte all'engine prima di costruire. *Consiglio: sì, E1 è la più importante.*
4. **L'icona**, da scegliere dopo la direzione.

## 13. Che cosa non è verificato

- Niente è stato visto su un telefono. La pagina è stata provata su un PC con una scheda video potente, a 75 fotogrammi al secondo.
- I costi della sezione 5.1 sono ragionamenti sugli shader della pagina, non misure.
- I passaggi con `morphTo` fra gruppi con un numero diverso di pezzi: provati nella pagina, non con l'engine.
- I tempi del percorso e la prova dei tre secondi: da fare con persone vere.
- La misura in dp dell'S25 è una stima.
