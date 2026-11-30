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
| `Idle` | Aria c'è, tranquilla | la goccia grande e la piccola in alto a destra. Respira, e ogni sei secondi e mezzo un gesto: batte le ciglia, le batte due volte, la piccola si tuffa e riesce, uno sguardo in su | ferma fra un gesto e l'altro |
| `Listening` | ti sta sentendo | cinque colonne che salgono con la voce; nel silenzio si fondono in una pastiglia | tre colonne |
| `Thinking` | sta ragionando | la grande si stringe e tre gocce le girano attorno, ognuna col suo passo | due gocce |
| `UsingTools` | cerca o fa qualcosa nell'app | tre gocce lavorano a turno, una si gonfia e si accende; la piccola fa la spola | senza la spola |
| `Answering` | sta scrivendo | righe che si scrivono da sinistra a destra e salgono; la piccola è la punta della penna | le stesse, più piene |
| `Done` | la risposta è pronta | le gocce tornano a casa una alla volta, la grande si gonfia e lampeggia a ogni arrivo, fa un rimbalzo; la piccola esce per ultima e **resta accesa**. Poi un cerchio parte dalla piccola, tre volte | la piccola è più grossa e accesa del tutto; un lampo netto all'uscita; al posto del cerchio la piccola batte |
| `Error` | qualcosa non è andato | fa di no come gelatina, la piccola resta indietro e scivola in basso; poi **rossa e a testa bassa**, con un piccolo no, tre volte | lo stesso gesto |

`AssistantState.ariaState()`: l'ascolto è `Listening`; la trascrizione, il router, l'attesa di un limite, il cambio di
servizio e il giro dei tool con la chiave `thinking` sono `Thinking`; ogni altro giro dei tool è `UsingTools`; poi
`Answering`, `Done`, `Failed` → `Error`. `AwaitingConfirmation` è `Idle` apposta: lì Aria non lavora, aspetta chi la usa.

**«Finito» da piccola: i ritocchi.** Nel prototipo, a 20–24 dp, «Ritorno» era troppo vicino al riposo: il cerchio che
parte dalla piccola a quella misura non si vede. Solo per la taglia piccola: la goccia piccola è più grossa (0,27 unità
contro 0,235) e accesa del tutto; quando esce tutta la Perla fa un lampo; e ogni due secondi e mezzo, al posto del
cerchio, la piccola batte e la Perla si accende un poco.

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
| a riposo | respira piano, a trenta fotogrammi al secondo | ferma fra un gesto e l'altro | ferma fra un gesto e l'altro |

Cambiare `size` non fa un taglio: la taglia cambia solo i bersagli, e i pezzi in più si fondono nella goccia.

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
| a riposo, piccola o media | niente fra un gesto e l'altro: sveglia un secondo e mezzo ogni sei e mezzo |
| a riposo, grande | il respiro, a trenta fotogrammi al secondo (28 ms di attesa più il fotogramma dopo: trenta a 60, a 90 e a 120 Hz) |
| in «finito» e in «errore» | l'arrivo, poi tre segnali; poi niente (da grande, in «finito», resta il respiro) |
| non animata, o con «Riduci movimento» | mai un fotogramma |
| fuori dallo schermo, o con la pagina in secondo piano | il ciclo si ferma |
| una Perla che non è la prima della pagina | va alla posa ferma, poi niente |

Quanti fotogrammi chiede in un minuto su uno schermo a 120 Hz, dalla simulazione (`strumenti/Misure.kt` della sessione):
mentre lavora tutti; a riposo da grande il 42% (il respiro più i gesti), da media e da piccola il 23%; in «finito» da
grande il 30%, da media e da piccola l'8%; in «errore» l'8%. Un passo della simulazione più i numeri per gli shader
dura 2–3 microsecondi su un PC: il costo vero è il disegno, e quello su un telefono non è misurato.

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
  senza animazione. È la stessa posa di `animated = false`.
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
Se il compilatore rifiuta solo la lente, la goccia resta di vetro, senza rifrazione.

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
- **Sul PC, con lo shader vero**: le tavole e i video della consegna sono resi con skia dalle due sorgenti AGSL e dalle
  pose della simulazione (`strumenti/` della sessione). È lo stesso compilatore di Android, ma non è un telefono.
- **Non verificato:** niente di tutto questo è stato visto su un dispositivo. Il costo sulla GPU di un telefono, la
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
`ui/glass/field/GlassPearlShaders.kt` e `ui/fluid/FluidGlassPearl.kt`. Le scene: `sample/.../novita/F9p15Scenes.kt`. Il
catalogo delle firme: [../api/ai-ui.md](../api/ai-ui.md).
