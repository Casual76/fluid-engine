<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-ui-perla.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-ui: la Perla, il logo vivo di Aria (F9.15)

Aria è l'assistente delle app Pampa: PampAI è la sua app, e da ogni altra app si chiama con «Chiedi ad Aria». La **Perla** è
il suo logo, e non è un'immagine: è una goccia di vetro liquido che cambia forma con quello che Aria sta facendo. Ogni
stato ha una sagoma sua, così si riconosce da lontano senza leggere niente, e fra uno stato e l'altro non c'è mai un
taglio: è sempre lo stesso liquido che si sposta.

Il componente è uno, `FluidAriaMark`, in `engine-ai-ui` (pacchetto `dev.antigravity.fluidengine.aiui.aria`). Sta lì perché
è l'unico modulo che conosce sia il vetro (`engine-ui`) sia l'assistente (`engine-ai`), e perché la Perla è l'identità di
Aria, non un pezzo del design system: un'app senza assistente non se la porta dietro.

Le scelte sono di Alessio, del 29 novembre 2026, sul prototipo (`artifacts/liquid-glass/sessioni/aria-identita/`): riposo
«Compagna», ascolta «Colonne», pensa «Orbita», usa strumenti «Squadra», risponde «Righe», finito «Ritorno», errore
«Scossone», colore Aurora, ritmo normale, ombra «Di luce».

## Le tre regole

1. **Al massimo una Perla animata per pagina.** Se nella stessa pagina ce n'è più d'una con `animated` vero, si muove
   l'ultima arrivata; le altre vanno alla posa ferma del loro stato, e riprendono quando lei esce. Lo fa rispettare il
   componente. Per un elenco, una tavola o un'anteprima si passa `animated = false`: le Perle ferme non contano.
2. **Da rimpicciolita mostra lo stato che ha, col solo logo.** «Rimpicciolita» non è uno stato: è una misura. A 20–24 dp
   la Perla ha meno pezzi, ma è la stessa Perla nello stesso stato. Niente scritte: la frase di stato («Guardo nel
   registro…») la scrive chi impagina, e **solo in chat**.
3. **Non sta dentro il campo «Chiedi ad Aria»** (lì c'è il «+» degli allegati). In chat sta **subito sopra il campo**,
   nella pillola di stato, con la frase accanto. Quando si torna a navigare resta rimpicciolita **nel posto che la pagina
   sceglie per lei**.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| il logo di Aria che segue lo stato dell'assistente | `FluidAriaMark(state = assistente.ariaState())` |
| lo stato in chat, con la frase accanto | `FluidAriaMark(…, size = FluidAriaMarkDefaults.Small, announce = false)` in una riga, e accanto il testo |
| Aria rimpicciolita nel posto della pagina | `FluidAriaMark(…, size = FluidAriaMarkDefaults.Medium)` (o `Small` in una barra): `announce` resta vero |
| la voce che muove le colonne | `level = { livelloDelMicrofono }`: è una lambda, letta solo nel ciclo dei fotogrammi |
| un logo fermo (un elenco, una tavola, un'intestazione) | `animated = false`: la posa ferma dello stato, mai un fotogramma |
| il segno in un colore solo (una notifica, un posto senza colori) | il vettoriale `R.drawable.fluid_aria_mark_mono`, da tingere |
| l'icona dell'app di Aria | `@mipmap/fluid_aria_launcher`: adattiva, con lo strato per le icone a tema |
| preparare la Perla prima che compaia (F9.15b) | `FluidAriaWarmUp()` dove Aria può arrivare ma non c'è ancora: il programma si compila fuori schermo, a finestra ferma |
| **non così**: due Perle animate nella stessa pagina | la seconda ferma la prima: una resta nella posa ferma |
| **non così**: una scritta dentro o sotto il logo rimpicciolito | la scritta c'è solo in chat, e la mette la superficie |
| **non così**: la Perla dentro il campo di scrittura | sopra il campo, nella pillola di stato |

## `FluidAriaMark`

```kotlin
@Composable
fun FluidAriaMark(
  state: FluidAriaState,
  modifier: Modifier = Modifier,
  size: Dp = FluidAriaMarkDefaults.Medium,
  level: () -> Float = FluidAriaMarkDefaults.Silent,
  backdrop: GlassBackdropState? = currentCanvasBackdrop() ?: LocalGlassBackdrop.current,
  animated: Boolean = true,
  announce: Boolean = true,
  strings: FluidAriaStrings = FluidAriaMarkDefaults.Strings,
  shadow: FluidAriaShadow = FluidAriaMarkDefaults.Shadow,
  poke: Any? = null,          // R39 · K-11
  breathe: Boolean = false,   // R39 · K-11
)
```

| parametro | cosa fa |
|---|---|
| `state` | che cosa sta facendo Aria (`FluidAriaState`). Il passaggio lo fa il componente, anche a metà di un altro |
| `size` | il lato del quadrato. Fino a 26 dp è «piccola», fino a 56 «media», oltre «grande». `FluidAriaMarkDefaults` ha le tre di riferimento: `Small` 24, `Medium` 36, `Large` 96 dp |
| `level` | la voce in ingresso, da 0 a 1; conta solo in ascolto. Una lambda letta **solo nel ciclo dei fotogrammi**: il flusso del microfono a 50 Hz non ricompone nessuno |
| `backdrop` | la sorgente del vetro che la goccia piega. Di serie quella giusta per il posto, come per gli altri controlli: nel corpo di una pagina il solo sfondo della pagina, sopra la pagina il corpo che ha sotto. `null`: nessuna lente |
| `animated` | falso per la posa ferma dello stato |
| `announce` | vero perché TalkBack dica lo stato; falso dove un testo accanto lo dice già |
| `strings` | le frasi per TalkBack (`FluidAriaStrings`, con `english()`) |
| `shadow` | che cosa la goccia posa fuori da sé (`FluidAriaShadow`): di serie `OfLight` |
| `poke` | R39 (K-11) · **il tuffo a richiesta**: a ogni cambio del valore (con `equals`) la Perla fa una volta il tuffo del riposo, la piccola nella grande e fuori, in mezzo secondo. Il valore con cui nasce non conta; col movimento ridotto, fuori schermo, in secondo piano, con `animated = false` o se non è la Perla che si muove nella pagina il cambio passa senza tuffo (e non si recupera). Si vede a riposo. È lo stesso tuffo del logo toccato in «Chiedi ad Aria»: due cambi nello stesso fotogramma fanno un tuffo solo. Di serie `null` |
| `breathe` | R39 (K-11) · **il respiro esplicito**: vero perché a riposo respiri anche da piccola e da media **senza il gradino alto del vetro**, allo stesso ritmo e costo della grande (trenta passi al secondo, segnati come vita d'ambiente). Solo a riposo; niente col movimento ridotto, fuori schermo o in secondo piano; non guarda il risparmio energetico. Di serie falso: il respiro segue il gradino del vetro (F9.15c) |

**Nella tastiera (K-11, Fluid Keyboard).** La Perla piccola della barra in alto: `FluidAriaMark(state, size =
FluidAriaMarkDefaults.Small, poke = tocchi, breathe = true)`, con `tocchi` un contatore che l'app alza quando vuole il
tuffo. Sostituisce il rimedio `bar/PearlLife.kt` della tastiera (respiro suo a 30 passi e rimbalzo con anello): il
respiro è quello della Perla, e sui Samsung senza sfocatura respira lo stesso.

**Trappola: il `backdrop` non deve contenere la Perla.** Una goccia che piega una registrazione in cui c'è lei stessa è
un riflesso che non si ferma (è la stessa regola delle superfici di contenuto, [vetro](../componenti/vetro.md)). Il valore
di serie è già quello giusto; chi ne passa uno suo passi il fondo che sta **dietro** la Perla.

**Come si impagina.** Occupa un quadrato `size` × `size`, e il segno ci sta dentro in ogni stato. Fuori dal quadrato
escono solo la luce e l'alone, per un quarto del lato al massimo da ogni parte (9 dp per una Perla da 36), e in
«finito» un cerchio sottile che si allarga dalla goccia piccola:
sono disegnati fuori, non allargano il layout, e un genitore che ritaglia li taglia (da piccola non ci sono quasi). Il
tocco non è suo: chi la vuole toccabile le mette attorno il suo tasto, con la sua area da 48 dp.

## Gli stati

`FluidAriaState`, e per chi ha già uno stato dell'assistente `AssistantState.ariaState()`.

| stato | cosa dice | la sagoma | da piccola |
|---|---|---|---|
| `Idle` | Aria c'è, tranquilla | la goccia grande e la piccola in alto a destra. Respira, e ogni sei secondi e mezzo un gesto: batte le ciglia, le batte due volte, la piccola si tuffa e riesce, uno sguardo in su | ferma fra un gesto e l'altro; dove il vetro è al gradino più alto respira piano anche lei (F9.15c, «Il respiro segue il gradino del vetro») |
| `Listening` | ti sta sentendo | cinque colonne che salgono con la voce; nel silenzio si fondono in una pastiglia | tre colonne |
| `Thinking` | sta ragionando | la grande si stringe e tre gocce le girano attorno, ognuna col suo passo | due gocce |
| `UsingTools` | cerca o fa qualcosa nell'app | tre gocce lavorano a turno, una si gonfia e si accende; la piccola fa la spola | senza la spola |
| `Answering` | sta scrivendo | righe che si scrivono da sinistra a destra e salgono; la piccola è la punta della penna | le stesse, più piene |
| `Done` | la risposta è pronta | le gocce tornano a casa una alla volta, la grande si gonfia e lampeggia a ogni arrivo, fa un rimbalzo; la piccola esce per ultima e **resta accesa**. Poi un cerchio parte dalla piccola, tre volte | la grande si fa più piccola e si scosta; la piccola è **bianca piena, con un anello fermo attorno**; un lampo netto all'uscita; al posto del cerchio la piccola e il suo anello battono |
| `Error` | qualcosa non è andato | fa di no come gelatina, la piccola resta indietro e scivola in basso; poi **rossa e a testa bassa**, con un piccolo no, tre volte | lo stesso gesto |

**In coda (R38, E-124).** In `FluidAskAria` un turno con `queued = true` mostra tre gocce ferme in fila,
anche con «Riduci movimento». Dopo l'arrivo nella posa il ciclo dorme. La pillola e TalkBack distinguono
l'attesa dal lavoro con gli strumenti. La posa è una variante di `UsingTools` e i sette valori di
`FluidAriaState` restano gli stessi.

`AssistantState.ariaState()`: l'ascolto è `Listening`; la trascrizione, il router, l'attesa di un limite, il cambio di
servizio e il giro dei tool con la chiave `thinking` sono `Thinking`; ogni altro giro dei tool è `UsingTools`; poi
`Answering`, `Done`, `Failed` → `Error`. `AwaitingConfirmation` è `Idle` apposta: lì Aria non lavora, aspetta chi la usa.

**«Finito» da piccola: un segno che si legge da fermo (F9.15c).** Nel prototipo, a 20–24 dp, «Ritorno» era troppo
vicino al riposo: il cerchio che parte dalla piccola a quella misura non si vede. F9.15 aveva ingrossato e acceso la
goccia piccola, ma da ferma (con «Riduci movimento», o dopo i tre battiti) sul chiaro restava un lilla pallido: si
capiva solo dal battito. Scelta di Alessio del 30 novembre 2026: un segno fermo, che si legga da solo. Solo per la
taglia piccola (fino a 26 dp):

- la goccia piccola è **bianca piena**: `AriaPearlSim.white` va a uno, e nel corpo della goccia l'uniform `uSolid`
  porta la luce fino al bianco e fin quasi al bordo. Sul chiaro il bordo resta della tinta: un disco tutto bianco su
  un fondo chiaro non si vedrebbe;
- attorno ha **un anello fermo**, della tinta della goccia, con un vuoto in mezzo: è un pezzo col foro (raggio 0,45,
  spesso 0,15; la goccia bianca è 0,20), con lo stesso centro;
- la goccia grande si fa più piccola (0,52 invece di 0,60) e si scosta in basso a sinistra, così non tocca l'anello;
- dove c'è movimento il resto è quello di prima: il lampo all'uscita, l'anello che si apre in quattro decimi di
  secondo, e i tre battiti (la goccia bianca e l'anello insieme, ogni due secondi e sei decimi). Poi ferma.

Misurato sui pixel resi dallo shader vero, sul PC (`strumenti/tavola_finito.py` della sessione `aria-identita`, la
posa ferma a densità 3): **sul chiaro** l'anello sta a 3,9:1 col fondo a 24 dp e a 3,3:1 a 20 dp, e il bordo della
goccia bianca a 2,3:1; il lilla acceso di F9.15 stava a 2,4–2,5:1, e non c'era altro. Sul chiaro il cuore bianco non
stacca dal fondo (1,1:1): lì il segno lo fanno l'anello e il bordo, non il bianco. **Sullo scuro** l'anello sta a
7,9:1 a 24 dp e a 8,6:1 a 20 dp, e il cuore bianco a 16,4:1 (la goccia accesa di prima a 12,4–12,6:1). Da ferma
la sagoma cambia rispetto al riposo per almeno un quinto della sua area (in F9.15 per il 4%, 60 caselle su 1392): si
riconosce anche senza i colori.
Da media e da grande «finito» non cambia: lì il cerchio che parte dalla piccola si vede.

**I segnali tornano tre volte, poi basta.** Nel prototipo il cerchio di «finito» e il piccolo no di «errore» tornavano
per sempre. Una risposta può restare non letta per minuti: un segno che si muove per sempre terrebbe sveglia la Perla
per niente (dal 27 al 54% dei fotogrammi, secondo la misura). Qui tornano tre volte, una decina di secondi, e poi la
Perla resta ferma: accesa in «finito», rossa e a testa bassa in «errore». Il numero è `AriaPearlSim.SignalRepeats`.

## Com'è fatta

- **Otto pezzi tondi al massimo** (`AriaPearlSim`). Un pezzo è un cerchio o una capsula: centro, mezzi lati, raggio,
  giro, fusione, foro, luce. Sono nove numeri, e ognuno ha la sua molla.
- **Ogni stato dice solo dove vogliono stare i pezzi**; le molle ce li portano. Per questo da qualunque stato si passa a
  qualunque altro senza una tabella di coppie: cambia il bersaglio, non la posizione. Un pezzo che non serve rientra nel
  primo (stesso centro, taglia zero). Appena cambia lo stato le molle sono più morbide per mezzo secondo: è quello che
  fa vedere il liquido spostarsi.
- **La fusione è quella dei menu liquidi**: lo stesso smooth minimum di `SlabGroupRefractionShaderString`
  ([Fluid-physics](../componenti/fluid-physics-motore.md)), col gradiente accumulato nello stesso giro della distanza. In
  più un pezzo può essere girato, può avere un foro (il cerchio di «finito»), e il bordo del primo può ondeggiare (lo
  scossone).
- **Due passate, non una.** La **lente** (`GlassPearlLensShaderString`) disegna solo lo sfondo piegato dentro la sagoma:
  è un effetto sulla cattura del vetro dell'engine, montato con `drawPlainBackdrop`. La **goccia**
  (`GlassPearlBodyShaderString`) è tutto il resto, cioè tinta, luci, filo sul bordo, quello che posa fuori: un disegno
  diretto, che non legge niente. Così se la cattura manca (al primo fotogramma, quando il tetto della memoria del vetro
  la nega, sotto Android 12) la Perla si vede lo stesso, tinta e senza rifrazione. Con la goccia intera nella passata
  della cattura, senza cattura non si vedrebbe niente.
- **È una deroga alla regola «nessuno shader di vetro nuovo»**, deliberata come la famiglia di Fluid-physics: la Perla non
  è una lastra, è un segno fatto di gocce con un colore suo che scorre dentro. Non tocca il materiale delle lastre.
- **I due programmi sono sorgenti del vetro dell'engine (F9.15b).** Stanno in `engine-ui`
  (`ui/glass/field/GlassPearlShaders.kt`), registrati in `GlassShaderSources` come ogni altra sorgente AGSL: li prova la
  sonda, la diagnostica ne dà il verdetto (`FluidGlassDiagnostics.shaderVerdicts`), il lint e il banco li leggono
  (`ShaderSourceLintTest`, `glassbench.py check`), il test strumentato li compila sul dispositivo, e hanno due
  famiglie di riscaldamento, `Pearl` (il corpo) e `PearlLens` (la lente). La Perla li usa dalla porta pubblica
  `FluidGlassPearl`: in `engine-ai-ui` restano le pose, gli stati, i colori e il componente. Fino a F9.15 stavano
  accanto al componente, e la review dedicata (Sol 6) ha trovato che così nessun controllo li vedeva. Il perché per
  esteso è in [regole.md](../regole.md), «Gli shader del vetro».
- **La lente è un vetro dell'engine come gli altri.** Il fondale lo dà `rememberGlassSampling` (nuovo in `engine-ui`),
  il nodo è quello di `drawBackdrop`: dentro una barra o una pillola di vetro campiona il loro materiale, e la sua
  cattura resta sotto la soglia delle catture grandi (262.144 pixel), quindi non passa dal tetto della memoria. Da molto
  grande (oltre circa 130 dp a densità 3) la lente lavora a scala ridotta; il bordo netto lo disegna la goccia sopra.
- **Il colore** è Aurora (`#3457FF`, `#8B5CFF`, `#3FD9F2`), tre toni che scorrono dentro la goccia; in errore virano
  al rosso. È il colore di Aria in ogni app, non il tema dell'app.
- **L'ombra** è «Di luce» (`FluidAriaShadow.OfLight`): niente ombra scura, solo il colore della goccia che si posa dal
  lato opposto alla luce. Sono quattro numeri (`contact`, `veil`, `light`, `glow`), con `Soft` e `None` pronti.

## Le misure

| | grande (oltre 56 dp) | media (27–56 dp) | piccola (fino a 26 dp) |
|---|---|---|---|
| la lente | sì, con la frangia di colore da circa 85 dp | sì | no: la tinta copre quasi tutto, e non c'è nessuna cattura |
| le luci | filo, alone, riflesso, falce | più semplici | il filo e un riflesso |
| luce che passa e alone | quelli scelti | ridotti | quasi spenti (tre decimi), senza alone |
| i pezzi | fino a cinque | come da grande | tre colonne, due gocce in orbita, la Squadra senza la spola |
| a riposo | respira piano, a trenta fotogrammi al secondo | respira piano dove il vetro è al gradino più alto; se no ferma fra un gesto e l'altro | come da media |

Cambiare `size` non fa un taglio: la taglia cambia solo i bersagli, e i pezzi in più si fondono nella goccia.

### Il respiro segue il gradino del vetro (F9.15c)

Scelta di Alessio del 30 novembre 2026: a riposo, da media e da piccola, il respiro «dipende dal livello grafico
automatico». Il livello è quello che il vetro calcola già per la sua finestra (la scala automatica di F7.26,
[vetro.md](../componenti/vetro.md)): non ce n'è uno nuovo.

| la finestra | grande | media e piccola |
|---|---|---|
| vetro `Pieno` | respira | **respira** |
| vetro `Ridotto` o `Protetto`: il dispositivo fatica, è caldo, ha poca memoria, o non è fra quelli che partono dal gradino alto | respira | ferma fra un gesto e l'altro |
| risparmio energetico acceso (il vetro scende a `Ridotto`) | respira | ferma fra un gesto e l'altro |
| `breathe = true` (R39, K-11), su qualunque gradino e anche col risparmio energetico | respira | **respira** |
| «Riduci movimento», `animated = false`, una Perla che non è la prima della pagina | ferma | ferma (anche con `breathe`) |

- **La porta è `rememberFluidGlassAmbient()`**, nuova in `engine-ui` (`FluidGlassAmbient`): `allowed` è il permesso,
  uno stato di Compose. Quando la scala del vetro scende la Perla si posa e dorme; quando risale riprende a respirare.
  Non legge niente di suo: il risparmio energetico e il calore li ascolta già il vetro, e lo fanno scendere a
  `Ridotto`. Venti Perle in una pagina non registrano niente venti volte.
- **Solo a riposo.** In «finito», da media e da piccola, la Perla non respira su nessun gradino: il segnale torna tre
  volte e poi è ferma, com'era. Da grande resta tutto com'era, anche il respiro in «finito».
- **I passi del respiro sono vita d'ambiente.** Trenta passi al secondo, per l'ascolto dei fotogrammi del vetro,
  sarebbero un moto della finestra: finché Aria è sullo schermo la finestra risulterebbe «in moto» e la politica del
  vetro voterebbe quei fotogrammi. Ogni passo calmo si segna con `FluidGlassAmbient.markFrame`, come fa lo sfondo vivo
  (C8b). Vale anche per la Perla grande, che respirava già e fino a F9.15b non li segnava. I passi a ogni fotogramma
  (un gesto, un passaggio, Aria che lavora) non si segnano: sono moto vero, come ogni animazione.
- **Per guardarlo su un dispositivo solo**: `FluidGlassDiagnostics.simulateAmbient(context, false)` toglie il permesso
  (solo build di debug e di misura); nella galleria è l'interruttore «Gradino basso (prova)» della scena della Perla.

## Il costo

La regola: **il tempo vive nella Perla, non nella composizione.** Il ciclo fa un passo della simulazione a fotogramma e
scrive un contatore che si legge solo nel disegno (e nell'effetto della lente): niente ricompone, e si ridisegna solo
lei, perché la goccia ha uno strato suo (un `graphicsLayer`). Quando i pezzi sono arrivati e niente li sta per muovere,
il ciclo dorme senza chiedere fotogrammi.

**Un passo, contato dal banco dei bilanci** (`f9p15.bilancio`): da piccola due registrazioni (lo strato della goccia e la
vista radice di Compose), nessun filtro, nessuna cattura; da media e da grande quattro registrazioni e tre filtri nuovi
(la lente rifà la sua catena con gli uniform nuovi), e **nessuna cattura**: lo sfondo si legge una volta, quando la Perla
entra, e non si rilegge né mentre lei si muove né quando scorre insieme al suo fondale.

| quando | cosa chiede |
|---|---|
| mentre lavora (ascolta, pensa, strumenti, risponde) | un fotogramma dopo l'altro |
| a riposo, piccola o media, dove il vetro non è al gradino più alto | niente fra un gesto e l'altro: sveglia un secondo e mezzo ogni sei e mezzo |
| a riposo, piccola o media, col vetro al gradino più alto (F9.15c) | il respiro, come da grande: trenta fotogrammi al secondo fra un gesto e l'altro |
| a riposo, grande | il respiro, a trenta fotogrammi al secondo (28 ms di attesa più il fotogramma dopo: trenta a 60, a 90 e a 120 Hz) |
| in «finito» e in «errore» | l'arrivo, poi tre segnali; poi niente (da grande, in «finito», resta il respiro) |
| non animata, o con «Riduci movimento» | mai un fotogramma |
| fuori dallo schermo, o con la pagina in secondo piano | il ciclo si ferma |
| una Perla che non è la prima della pagina | va alla posa ferma, poi niente |

Quanti fotogrammi chiede in un minuto su uno schermo a 120 Hz, dalla simulazione (`strumenti/Misure.kt` della sessione):
mentre lavora tutti; a riposo da grande il 42% (il respiro più i gesti), da media e da piccola il 23%; in «finito» da
grande il 30%, da media e da piccola l'8%; in «errore» l'8%. Un passo della simulazione più i numeri per gli shader
dura 2–3 microsecondi su un PC: il costo vero è il disegno, e quello su un telefono non è misurato.

**Quanto costa il respiro da media e da piccola (F9.15c).** Dove respirano, a riposo chiedono 37 fotogrammi al secondo
su uno schermo a 60 Hz invece di 14, 44 invece di 21 a 90 Hz, 50 invece di 27 a 120 Hz: i ventitré in più sono il
respiro (trenta al secondo per cinque secondi su sei e mezzo), il resto sono i gesti, che c'erano già. Misurato col banco dei bilanci
(`F9p15cBreathCostTest`: due secondi di posa a riposo, 125 fotogrammi da 16 ms, lontano dal gesto), sul gradino alto:

- **da piccola (24 dp)**: 45 passi, 90 registrazioni (due a passo: lo strato della goccia e la vista radice di Compose),
  nessun nodo del vetro, nessun filtro, nessuna cattura, nessuna fabbrica;
- **da media (36 dp)**: 45 passi, 180 registrazioni (quattro a passo: tre strati, quelli della goccia e della lente, e
  la vista radice) e 135 filtri (tre a passo: la lente rifà la sua catena), nessuna cattura e nessuna fabbrica, gli
  stessi nodi e layer del vetro di quando dorme (uno e due: la lente);
- tutti e 45 i passi sono segnati come vita d'ambiente e arrivano nella lista della finestra;
- sul gradino basso, negli stessi due secondi: zero passi, zero registrazioni, zero filtri.

Niente ricompone, e chi sta accanto alla Perla non si ridisegna (`FluidAriaMarkTest`). **Il costo sulla GPU di un
telefono non è misurato.** E uno schermo che a pagina ferma abbassa la sua frequenza, con una goccia che respira in
vista, fermo non è più: da guardare sul dispositivo.

- **Da piccola non legge lo sfondo**: nessun nodo del vetro, nessuna cattura, nessun filtro. Resta lo strato della goccia.
- **Dipinge solo il riquadro dei pezzi** più quello che posa fuori, non tutto il margine.
- **Lo shader della goccia è uno per processo**: per Skia la chiave di un programma è l'istanza, e una Perla che ne
  creasse uno suo lo farebbe ricompilare a ogni comparsa. È l'istanza della cache condivisa del vetro
  (`FluidGlassPearl.bodyShader`), la stessa che il riscaldamento ha già disegnato.
- **Il verdetto del compilatore si chiede in composizione, mai nel disegno** (F9.15b). `FluidAriaMark` chiede
  `FluidGlassPearl.bodyUsable()` quando si compone, e passa lo shader al pittore: nel disegno non c'è nessuna sonda.
  La lente si chiede per ultima e solo dove si monta: una Perla piccola non la fa nemmeno compilare. Fino a F9.15 il
  primo disegno della prima Perla di un processo, anche a 24 dp, provava e costruiva tutti e due i programmi.
- **Il riscaldamento** (F9.15b). La Perla chiede al riscaldamento del vetro la sua famiglia quando entra in
  composizione (`Pearl`, e `PearlLens` se ha una lente): un disegno fuori schermo per programma, dopo il primo
  fotogramma e a finestra ferma. **Non salva la Perla che è già nel primo fotogramma**: quella compila lì, e il
  riscaldamento arriva dopo (è così per ogni vetro dell'engine). Serve alla Perla che arriva dopo, e per quella c'è
  `FluidAriaWarmUp()`: si mette dove Aria può arrivare ma non c'è ancora (la schermata d'ingresso, l'host di un
  assistente che apre la sua superficie a richiesta). Quanto risparmi su un telefono non è misurato.

## Accessibilità

- **TalkBack.** Un nodo solo, con lo stato a parole («Aria sta pensando»). È una regione viva: lo dice quando lo stato
  cambia, una volta, e mai a ogni fotogramma (la semantica non cambia mentre la Perla si muove). A riposo dice solo
  «Aria», e il nome non si annuncia da solo. Dove accanto c'è già un testo che dice lo stato, `announce = false`: se no
  lo si sente due volte.
- **«Riduci movimento».** Una posa ferma per stato, quella in cui la sagoma si legge meglio; i cambi di stato restano,
  senza animazione. È la stessa posa di `animated = false`. Niente respiro, su nessun gradino. «Finito» da piccola è
  la goccia bianca con l'anello (F9.15c): si legge senza movimento, e non solo dal colore, perché cambia la sagoma.
- **«Riduci trasparenza» e contrasto alto.** La goccia non piega più lo sfondo e la tinta copre quasi tutto.
- **Il lato chiaro o scuro sfuma** (F9.15b). La tinta della goccia dipende da quanto è chiaro ciò che ha dietro: il
  lato del vetro su cui sta (misurato, dentro una pillola o un tasto di vetro), o quello del tema. Quando quel lato
  gira (un foglio bianco che scorre sotto col tema scuro, la goccia che decolla da un vetro girato) la tinta ci arriva
  in tre decimi di secondo, quanto il corpo di una lastra, e una Perla che dormiva si sveglia giusto per quello. Una
  Perla ferma («Riduci movimento», non animata) ci arriva subito: non ha un ciclo. Fino a F9.15 era uno scatto.
- **Errore non è solo rosso.** La piccola scende sotto la metà e la grande si schiaccia: si riconosce anche senza colori.

## Senza AGSL

Sotto Android 13, o se il compilatore del dispositivo rifiuta il programma della goccia (il verdetto è quello della
sonda del vetro, `FluidGlassPearl.bodyUsable`, una prova per processo): le stesse sagome, colorate e pulite, senza
vetro. Ogni pezzo è il suo cerchio, il suo ovale o la sua capsula, tutti riempiti dallo stesso gradiente dei tre toni;
i pezzi accesi sono schiariti. Niente ponti fra le gocce, niente lente, niente ombra. È la stessa regola del vetro
`Classic`. In una build di debug segue il livello di API simulato del vetro (`FluidGlassDiagnostics.simulateApiLevel`).
Se il compilatore rifiuta solo la lente, la goccia resta di vetro, senza rifrazione. Un pezzo col foro è un anello
vero (F9.15c: l'anello di «finito» da piccola), e la goccia bianca è schiarita fin quasi al bianco, col bordo della
tinta sul chiaro.

**Un pezzo quasi tondo è un ovale** (F9.15b). Nello shader un pezzo più largo che alto si legge come una goccia, perché
il bordo ha la sua fascia, il suo filo e la sua onda. A sagome piene lo stesso pezzo, disegnato come capsula, ha due
tratti dritti: lo «Scossone» diventava una lapide con la testa piatta (Opus 13 della review). Ora fino a un rapporto di
1,25 fra i lati il pezzo è un'ellisse, da 1,6 in su è una capsula (una riga, una colonna), e in mezzo una via di mezzo,
senza scatti mentre una riga si allunga (`AriaPearlPainter.ariaShapeLongRadius`).

## L'icona di Aria

Risorse di `engine-ai-ui`, da riusare: l'app di Aria (PampAI) le adotta, l'engine non le applica a nessuna app.

| risorsa | cos'è |
|---|---|
| `@mipmap/fluid_aria_launcher` | l'icona adattiva: sfondo, goccia, e lo strato in un colore solo per le icone a tema (Android 13+) |
| `@drawable/fluid_aria_launcher_background` | lo sfondo, vettoriale: blu notte coi tre colori di Aria e delle onde leggere |
| `@drawable/fluid_aria_launcher_foreground` | la goccia di vetro nella posa del riposo, resa dallo shader vero sopra quello sfondo (WebP, cinque densità) |
| `@drawable/fluid_aria_launcher_monochrome` | le due gocce in un colore solo, dentro la zona sicura |
| `@drawable/fluid_aria_mark_mono` | il segno a 24 dp in un colore solo, da tingere: l'icona piccola di una notifica |

La goccia sta nella zona sicura (un cerchio di 66 dp al centro dei 108): non viene tagliata né dal cerchio né dal
quadrato arrotondato. Lo strato davanti si rifà con `strumenti/icona.py` della sessione `aria-identita`.

## Cosa è verificato, e cosa no

- **Sul JVM** (`AriaPearlSimTest`): ogni stato ha i suoi pezzi e sta nel suo quadrato, in tre taglie; le sagome sono
  diverse fra loro; fra due stati qualunque, cambiando a metà di un passaggio e cambiando taglia non c'è un taglio
  (nessun pezzo visibile salta, la sagoma cambia poco per fotogramma e non sparisce); le pause; i tre segnali; il
  lato che sfuma in tre decimi di secondo, senza scatti e senza muovere i pezzi.
- **In un albero Compose** (`FluidAriaMarkTest`): TalkBack, la pausa quando non si vede e con la pagina ferma, «Riduci
  movimento», la regola dell'unica Perla animata, la lente solo da media in su e solo con un fondale, il riquadro
  dipinto, che mentre si muove ridisegna solo se stessa, il ripiego a sagome coi suoi pixel (e l'ovale dello
  scossone), le risorse dell'icona. Da F9.15b: i due programmi sono nell'elenco della sonda e nel riscaldamento; il
  verdetto c'è prima del primo disegno e una Perla piccola non fa compilare la lente; il lato sfuma (anche in una Perla
  che dormiva) e in una Perla ferma arriva subito; la richiesta di riscaldamento, sua e di `FluidAriaWarmUp`.
- **Nell'engine** (`ShaderSourceLintTest`, `GlassWarmUpTest`, `GlassShaderFallbackTest`, in `engine-ui`): le due
  sorgenti passano il lint, sono note alla sonda col loro testo, e ognuna è scaldata da una famiglia sola. Il banco le
  compila sul PC (`glassbench.py check`).
- **Nella galleria** (`F9p15AriaUiTest`, e `F8BalanceTest` col frammento `f9p15.bilancio`): le tre scene di «Elementi
  nuovi» e il loro bilancio del vetro.
- **F9.15c.** `AriaPearlSimTest`: la goccia bianca piena e l'anello fermo di «finito» da piccola, che
  arrivano sfumando e battono insieme, e la sagoma ferma diversa dal riposo; il respiro da media e da piccola col
  permesso, e mai in «finito». `FluidAriaMarkTest`: il respiro per gradino coi suoi passi segnati, anche da grande;
  nessun segno mentre Aria lavora; «Riduci movimento»; nessuna ricomposizione e nessun ridisegno del vicino; l'anello
  nel ripiego a sagome. `FluidGlassAmbientTest` (`engine-ui`): la regola del permesso. Nella galleria
  `F9p15AriaUiTest` (l'interruttore «Gradino basso (prova)») e `F9p15cBreathCostTest` (il costo, col banco dei
  bilanci).
- **R39 (K-11).** `R39K11AriaPokeTest`: un cambio di `poke` fa un tuffo, il valore della nascita nessuno, il movimento
  ridotto e il fuori schermo nessuno (e nessun tuffo vecchio tornando in vista), il contatore di «Chiedi ad Aria» e
  `poke` insieme un tuffo solo; `breathe` fa respirare la piccola sul gradino basso coi passi segnati, allo stesso
  ritmo della grande, non col movimento ridotto e non in «finito»; le firme JVM, la vecchia nascosta. Nella galleria
  `R39K11BreathCostTest`: il costo di `breathe` sul gradino basso col banco dei bilanci, uguale a quello del gradino
  alto di `F9p15cBreathCostTest`. **Non visto su un dispositivo**: il tuffo e il respiro della Perla piccola nella
  barra della tastiera si guardano sul Tab S9.
- **Sul PC, con lo shader vero**: le tavole e i video della consegna sono resi con skia dalle due sorgenti AGSL e dalle
  pose della simulazione (`strumenti/` della sessione). È lo stesso compilatore di Android, ma non è un telefono.
- **Non verificato:** niente di tutto questo è stato visto su un dispositivo. Il respiro da media e da piccola sul
  gradino alto e quanto pesa su una GPU vera, la goccia bianca con l'anello su uno schermo vero (i contrasti sono
  misurati sui pixel resi al PC), il gradino che scende mentre la Perla respira. Il costo sulla GPU di un telefono, la
  compilazione dei due programmi al primo fotogramma e quanto la toglie il riscaldamento, la Perla dentro una barra
  che scorre, la sfumatura del lato sopra un vetro che gira davvero: da misurare e da guardare sul tablet. I due passi
  di riscaldamento nuovi (un pennello a shader e una lente fuori schermo) seguono quelli delle altre famiglie, ma il
  loro disegno fuori schermo non è stato eseguito su una GPU vera: lo fa il test strumentato della galleria
  (`GlassShaderCompileInstrumentedTest`, con `warmUpNow`).

## Dove guardare

`engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/aria/`: `FluidAriaMark.kt` (il componente),
`FluidAriaState.kt` e `FluidAriaAssistant.kt` (gli stati), `AriaPearlSim.kt` (pose e molle), `AriaPearlOptics.kt` e
`AriaPearlUniforms.kt` (i numeri della materia), `AriaPearlPainter.kt` (il disegno e il ripiego), `AriaPearl.kt` (il
ciclo e la regola dell'unica Perla). Le due sorgenti AGSL e la loro porta sono in `engine-ui`:
`ui/glass/field/GlassPearlShaders.kt` e `ui/fluid/FluidGlassPearl.kt`; il permesso del respiro in
`ui/fluid/FluidGlassAmbient.kt`. Le scene: `sample/.../novita/F9p15Scenes.kt`. Il
catalogo delle firme: [../api/ai-ui.md](../api/ai-ui.md).
