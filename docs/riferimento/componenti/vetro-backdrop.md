<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/vetro-backdrop.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Vetro · la libreria del backdrop

Sotto il materiale (`GlassMaterial.kt`, [vetro.md](vetro.md)) c'è una libreria che disegna davvero: **AndroidLiquidGlass** di
Kyant (`io.github.kyant0:backdrop` v2.0.0), copiata **come sorgente** in `engine-ui/…/ui/glass/` perché l'engine è Android puro e
la libreria è Compose Multiplatform (un artefatto KMP in ogni app è un modo affidabile di rompere un'app alla volta). Contiene
la cattura del fondale, la catena di `RenderEffect`, gli shader AGSL della lente e del bordo, le ombre e le primitive di gesto.
Questa scheda è il suo manuale: cos'è un `Backdrop`, come si registra e si campiona, cosa fanno gli effetti, quali parti sono
**nostre** e cosa abbiamo cambiato rispetto a monte. Un'app che usa l'engine raramente la tocca; serve a chi scrive una superficie
nuova, a chi ha un pannello fatto con un altro motore, a chi deve capire perché una cattura si rifà (o non si rifà).

Modello mentale. Un `Backdrop` è «una cosa che sa disegnarsi nello spazio di un'altra»: di norma una registrazione (`GraphicsLayer`)
che il pannello rigioca traslata di dove sta. `drawBackdrop` registra quel fondale in **un layer del pannello**, ci applica la
catena di effetti come `RenderEffect` del layer, e poi ci disegna sopra superficie e contenuto. L'unica cosa che invalida una cattura
è la **geometria** (il pannello si muove rispetto alle sorgenti, o cambia misura): il contenuto no, perché un `RenderNode` tiene i figli
per riferimento.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| registrare una porzione di UI perché del vetro la rifranga | `rememberLayerBackdrop()` + `Modifier.layerBackdrop(backdrop)`; nell'engine quasi sempre il wrapper `rememberGlassBackdrop()` + `glassBackdropSource` ([vetro.md](vetro.md)) |
| un pannello di vetro con le ottiche dell'engine | `glassSurface` ([vetro.md](vetro.md)), non `drawBackdrop` |
| un pannello di vetro con una ricetta del tutto mia (una goccia, un pomello) | `Modifier.drawBackdrop(backdrop, shape, effects, …)` con la tua catena di effetti |
| la stessa ricetta **fuori da `engine-ui`**, sulla sorgente che piegano le lastre | `rememberGlassSampling(stato)` dà il `Backdrop` di un `GlassBackdropState` (F9.15: la Perla di Aria, [ai-ui-perla.md](../moduli/ai-ui-perla.md)) |
| la stessa cosa **senza** bordo e ombra | `Modifier.drawPlainBackdrop(…)` |
| impilare due o più fondali (barra sopra pagina) | `rememberCombinedBackdrop(a, b)` sul `Backdrop`; sullo stato dell'engine `rememberCombinedGlassBackdrop(behind, inFront)` |
| un fondale disegnato da me (una copia ripiegata della pista) | `rememberBackdrop(backdrop) { drawBackdrop -> … }` per trasformarne uno; `rememberCanvasBackdrop { … }` per uno da zero |
| un fondale che non c'è | `emptyBackdrop()` (`rememberEmptyGlassBackdrop()` per lo stato) |
| sfocare, saturare, piegare dentro la catena | `blur`, `colorControls`, `vibrancy`, `lens` su `BackdropEffectScope`; l'AGSL tuo con `runtimeShaderEffect` |
| un anello speculare, un'ombra, un'ombra interna | `Highlight`, `Shadow`, `InnerShadow` passati a `drawBackdrop` |
| un controllo che segue il dito senza soglia di trascinamento | `GlassDragAnimation` + `inspectDragGestures` |
| il bagliore che segue il dito sul vetro | `GlassTouchHighlight` |
| sapere se il vetro ricattura troppo, quale vetro c'è in scena, se gli shader compilano | `FluidGlassDiagnostics` (sezione «Diagnostica») |
| disegnare una luce che il vetro annidato non deve campionare, o un'ombra che segue il `layerBlock` | `drawBackdrop(onDrawLight = …, underlay = …)` (4.0) |
| il vetro dentro il vetro | niente da fare ([vetro.md](vetro.md)); questa scheda spiega come funziona sotto |
| **non così**: aggiornare la libreria a monte sovrascrivendo i file | si fa il diff sui commenti `Fluid Engine change:` (sezione «Cosa abbiamo cambiato») |
| **non così**: un secondo shader di vetro accanto a `GlassMaterial` | la regola è «nessuno shader di vetro nuovo»; la famiglia SDF di Fluid-physics è la deroga deliberata, nel suo package |
| uno shader AGSL dell'app con la cache dell'engine | `rememberFluidRuntimeShader(source)` (FW-09, R36): `null` sotto Android 13 o se la sorgente non compila; compilato una volta per processo; la chiave porta anche il livello di API di adesso (R37), quindi in debug con un Android più vecchio simulato lo shader manca anche a composizione viva |

## `Backdrop`: cos'è il fondale

**Cos'è.** Un'interfaccia, `Backdrop`, con un solo metodo da implementare (`drawBackdrop(density, coordinates, layerBlock)`) e
una bandiera, `isCoordinatesDependent` (il fondale ha bisogno di sapere dove sta il pannello). I membri **«Fluid Engine addition»** servono
a non ricatturare per niente e al vetro su vetro:

| membro | a che serve | default |
|---|---|---|
| `layerSources: List<Any>` | le registrazioni che questo fondale rigioca. Un pannello può dire se la sua cattura vale ancora **senza rifarla**: una lista vuota significa «non so dirlo» e il pannello ricattura a **ogni** fotogramma (come ogni fondale prima), con otto pannelli sono otto rigiochi a schermo intero e otto catene per fotogramma, ed è l'intero motivo per cui il cambio scheda scattava | vuota |
| `isReadyToSample()` | il fondale ha qualcosa da disegnare **adesso**? Un `LayerBackdrop` senza coordinate esce da `drawBackdrop` in silenzio; con `sampleOnce` quella cattura vuota restava per tutta la vita del nodo | `true` |
| `stackedBackdrops` (2.13.0) | i fondali che questo disegna, dal fondo in su, se è una pila; altrimenti sé stesso. Solo le pile si appiattiscono: un fondale che ne **trasforma** un altro (`rememberBackdrop`) resta una voce sola, perché il suo disegno è un gesto solo | `listOf(this)` |
| `forEachPart(block)` (2.13.0) | chiama `block` su questo fondale e su ogni fondale di cui è fatto, a ogni profondità. Un wrapper deve **inoltrare** la chiamata, o ciò che avvolge non viene mai registrato | solo sé |

**Le implementazioni.**
- `LayerBackdrop` (`rememberLayerBackdrop(graphicsLayer, onDraw)`): una registrazione. `isCoordinatesDependent = true`. È ciò che registra
  `layerBackdrop`, ciò che rigioca `drawBackdrop`. Il suo `layerCoordinates` usa `neverEqualPolicy`: ogni callback di posizionamento consegna
  **la stessa istanza** di `LayoutCoordinates` (che muta all'interno); con l'uguaglianza strutturale una sorgente che si muove è la scrittura di un
  valore uguale, nessuna lettura in disegno si invalida e un pannello che salta le catture invariate rigioca una registrazione fatta contro la
  **vecchia** posizione (una banda di fondale resta nitida finché qualcos'altro non ridisegna il pannello).
- `CombinedBackdrop` (`rememberCombinedBackdrop` a 2, 3 o n fondali): li disegna in ordine, **dal fondo in su**. Si può tenere la cattura solo se ogni parte lo sa
  dire (`layerSources` vuota se anche una sola lo è); `isReadyToSample` vale quanto il più impreparato.
- `rememberBackdrop(backdrop, onDraw)`: il fondale trasformato. `FluidSwitch`, `FluidSlider` e `FluidScrubber` lo usano per la **copia ripiegata
  della pista** che il pomello rifrange (`scale(...) { drawTrack() }`).
- `rememberCanvasBackdrop(onDraw)`: un fondale disegnato da una lambda, senza coordinate (`isCoordinatesDependent = false`).
- `emptyBackdrop()`: non disegna niente. Non è un caso d'errore: un controllo su contenuto opaco non ha niente da rifrangere e così tiene bordo,
  bagliore e risposta al dito.

## Registrare: `rememberLayerBackdrop` e `layerBackdrop`

```kotlin
@Composable fun rememberLayerBackdrop(
  graphicsLayer: GraphicsLayer = rememberGraphicsLayer(),
  onDraw: ContentDrawScope.() -> Unit = DefaultOnDraw,    // di serie: drawContent()
): LayerBackdrop
fun Modifier.layerBackdrop(backdrop: LayerBackdrop, frozen: () -> Boolean = { false }): Modifier
```

**Comportamento.**
- `layerBackdrop` disegna il contenuto **e poi** lo registra nel layer (`recordLayer`). Registrare è una traversata dell'intero sottoalbero:
  il costo scala con il **numero di operazioni di disegno**, non con i pixel, e una lista lanciata paga ogni riga a ogni fotogramma.
- `frozen`: finché `true` il sottoalbero **non** viene registrato di nuovo e il vetro tiene la cattura che ha (il primo fotogramma registra sempre). Tenuto fermo, Compose
  segue il suo percorso ordinario e riusa ogni figlio invariato. Il prezzo è un riflesso che smette di seguire mentre il contenuto scorre.
- Un nodo **riusato** (una lista lazy che ricicla il nodo per un altro elemento) azzera il suo stato (`onReset`): il flag che fa tenere la registrazione apparteneva
  al sottoalbero di prima.
- `LayerBackdrop` sa **chi lo registra** (`ownerNode`, interno) e può essere registrato **solo su richiesta** (`onDemand`, con un conto dei lettori): è così che il materiale che un pannello
  pubblica costa zero finché nessuno lo campiona. Chi registra una **pagina** (`layerBackdrop`) non è mai su richiesta: si registra sempre.
- Il materiale che un pannello pubblica da solo (`materialLayerBackdrop`) è su richiesta per costruzione.

**Trappola.** Non mettere `layerBackdrop` sull'intera schermata (le barre campionano sé stesse); non dimenticare di dipingere lo sfondo **dentro** la regione registrata.

## `drawBackdrop` e `drawPlainBackdrop`

**Cos'è.** La porta bassa: un modificatore che registra il fondale, ci applica `effects`, e disegna `onDrawBehind` → fondale → `onDrawSurface` → `onDrawLight` → contenuto →
`onDrawFront`. `drawBackdrop` aggiunge, sotto, `Highlight`, `Shadow` e `InnerShadow`; `drawPlainBackdrop` no.

**Due parametri della 4.0, per il materiale nuovo** (in coda e con un default che lascia il nodo com'era: il vetro di prima non li passa; voce 16 di
`LICENSES/AndroidLiquidGlass.md`):
- **`onDrawLight`**, la **luce** della superficie: disegnata dopo `onDrawSurface` e prima del contenuto, e **fuori** dal materiale pubblicato. È il posto del
  filo, dei riflessi e del bagliore del dito del materiale `Liquid` ([vetro.md](vetro.md), «Due materiali»). Sta fuori dall'export per due ragioni: il vetro
  annidato deve campionare il corpo del pannello che lo ospita, non il suo bordo né il suo bagliore; e un bagliore che cambia a ogni fotogramma di una pressione
  renderebbe vecchio l'export a ogni fotogramma, cioè rifarebbe la catena di ogni vetro che sta dentro. Uno stato letto qui ridisegna la superficie e non
  registra di nuovo il materiale. La superficie si conta come `Liquid` nella diagnostica proprio se passa questo parametro;
- **`underlay`**, dei modificatori posati **dentro** la trasformazione di `layerBlock` e **fuori** dal ritaglio, prima del nodo: lo stesso posto in cui stanno
  l'ombra e l'anello di sempre. Serve all'ombra del materiale nuovo (due maschere in un nodo suo, non una `Shadow` di questa libreria): messa prima di
  `drawBackdrop` resterebbe fuori dal layer di `layerBlock`, e un tasto che cresce sotto il dito lascerebbe la propria ombra dov'era.

**Firma essenziale** (tutti i parametri: [api/vetro.md](../api/vetro.md)).

```kotlin
fun Modifier.drawBackdrop(
  backdrop: Backdrop,
  shape: () -> Shape,
  effects: BackdropEffectScope.() -> Unit,
  highlight: (() -> Highlight?)? = DefaultHighlight,     // Highlight.Default
  shadow: (() -> Shadow?)? = DefaultShadow,              // Shadow.Default
  innerShadow: (() -> InnerShadow?)? = null,
  layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
  exportedBackdrop: LayerBackdrop? = null,               // pubblica il materiale di questo pannello
  onDrawBehind / onDrawBackdrop / onDrawSurface / onDrawFront,
  backdropScale: Float = 1f,                             // 0,1..1
  sampleOnce: Boolean = false,
  resampleIntervalMillis: Long = 0L,
  backdropScaleFactor: () -> Float = OneScale,
  frozen: () -> Boolean = NeverFrozen,
  heldWhileMoving: () -> Boolean = NeverFrozen,
  nestInContainer: Boolean = true,
  onDrawLight: (DrawScope.() -> Unit)? = null,           // 4.0: la luce, fuori dal materiale pubblicato
  underlay: Modifier = Modifier,                         // 4.0: dentro il layerBlock, fuori dal ritaglio
): Modifier
```

**Comportamento — la vita di una cattura.** Il nodo (`DrawBackdropNode`) decide a ogni disegno se ricatturare, nell'ordine:

1. **È ancora quella giusta?** Ricattura se: la superficie è sporca (elemento cambiato, fondale diverso, attacco nuovo, padding cambiato), la **misura registrata** cambia, oppure
   — senza `sampleOnce` — le **posizioni relative alle sorgenti** non sono quelle della registrazione. Contano solo le posizioni *relative*: un pannello e il suo fondale che si muovono insieme
   hanno già la cattura giusta (prima, il confronto sulla posizione assoluta faceva rigiocare lo schermo a ogni fotogramma di ogni swipe). Una trasformazione di layer sul pannello (l'inclinazione di
   un controllo premuto) conta, perché lo sposta rispetto alla sorgente. `layerSources` vuota = ricattura sempre.
2. **`sampleOnce`.** La posizione smette di essere un motivo: basta **una cattura valida** (`sampled`). «Valida» = il fondale era pronto.
   **Gruppi e tessere durante un cambio di pagina** (R39-AG). Un `FluidListGroup` o una `FluidMetricTile` di vetro può nascere quando la pagina è ancora in parte fuori dalla finestra.
   Se il canvas è della finestra, il suo bordo finiva dentro la lastra e ci restava anche a pagina ferma. Il campione automatico osserva in disegno quando finisce il viaggio di
   `FluidPageHost`, anche dopo un gesto annullato. Al primo disegno a riposo, se le sorgenti o le loro posizioni relative sono cambiate, richiede una nuova cattura.
   Fuori da una transizione, se un antenato trasla la lastra rispetto al fondale, il riflesso segue la posizione effettiva già durante il moto. Per ciascuna lastra spostata
   questa precisione costa una cattura locale per posizione. Il vetro rigioca le registrazioni delle sorgenti. Non serve un timer né un altro tocco.
   La pagina sotto può riposare a un terzo fuori dalla finestra per la parallasse. Se nasce lì, aggiorna il campione al ritorno. Se era già visibile lo conserva finché è valido.
   **Rientro dopo la perdita della display list** (R39-AG2). Compose può rieseguire il blocco di registrazione mentre la pagina è ancora spostata.
   Con `sampleOnce`, quando ricostruisce una cattura valida, il vetro usa per ogni sorgente ancora presente la posizione fisica della registrazione originale.
   Un campione già giusto prima della copertura torna così al suo posto senza altre catture.
   **Lista e contenitore in moto insieme** (R39-AG2). Se il canvas viaggia insieme alla lista, la cattura vale ancora. Lo scorrimento della lista da solo
   conserva il campione. Quando si muove anche il contenitore rispetto al canvas, il vetro campiona alle coordinate attuali e ricorda separatamente
   la posizione di scorrimento del campione precedente. Al primo passo di sola lista la ripristina una volta nella nuova posa del contenitore.
   Così il bordo preso a metà scorrimento non resta dentro la lastra al ritorno. I passi successivi di sola lista non richiedono altre catture.
   **Compensazione esatta** (R39-AG4). Lo scorrimento può annullare esattamente lo spostamento del contenitore o della sorgente.
   In quel passo la posizione fisica del campione resta valida. Il vetro aggiorna solo la parte dovuta al contenitore e il riferimento dello scroll.
   Così il ripristino avviene al primo passo di sola lista, anche se il passo successivo arriva dopo una pausa ed è di un solo pixel.
   Se la pausa precede il primo passo di sola lista, quello stesso passo può mostrare la distanza accumulata. Con un fondale vuoto esplicito, una card live può ancora registrare di nuovo il fondale a ogni modifica.
   **Prima cattura della card** (R39-AG3). In `FluidCard`, `sampleOnce = true` (anche di serie) conserva il primo campione valido. Quando la card nasce in una pagina
   in viaggio o coperta, `FluidPageHost` conosce già la posizione di riposo della pagina. Il vetro porta il punto della card dalla pagina impaginata a quella
   posizione per le sole sorgenti esterne. Una sorgente nella stessa pagina è già solidale. Restano inclusi gli spostamenti interni e lo scroll iniziale.
   Il viaggio della pagina non richiede una seconda cattura all'arrivo. Usa `sampleOnce = false` se la card deve seguire un fondale indipendente durante lo spostamento.
   Dalla R39-AG4, cambiando `sampleOnce` la card conserva il campione se la sorgente e la posizione richiesta dalla nuova modalità coincidono con quelle registrate.
   Il passaggio al campione singolo tiene conto della posizione di arrivo. Il passaggio al live confronta la posizione attuale.
   Nel sample, `R39AGFondaleTest` misura i pixel e il numero di catture. `R39AG2RientroTest` rende anche il fotogramma in cui la pagina è coperta
   e verifica la perdita delle display list e la loro ricostruzione. Saltando quel rendering, sulla JVM la registrazione iniziale può restare intatta.
3. **`resampleIntervalMillis`.** Un pavimento sulla frequenza, ma **mai** per una cattura di misura sbagliata o per un pannello sporco.
4. **`frozen` / `heldWhileMoving`.** Tiene la cattura se c'è, se non è più vecchia di **110 ms** (`HoldRefreshMillis`) e (se il pannello non si è mosso, o `heldWhileMoving`). Uscendo da un
   congelamento si prende **sempre** una cattura fresca: un riflesso tenuto potrebbe altrimenti durare per sempre, perché una pagina ferma non si ridisegna.
5. **Sorgente sparita.** Ricatturare senza sorgente non registra niente (`LayerBackdrop.drawBackdrop` esce senza coordinate): una cattura vuota sotto una tinta traslucida è la pagina cruda e **nitida**
   dentro la sagoma del vetro, un fotogramma di testo leggibile sotto la barra. Quindi si tiene la cattura vecchia fino a **400 ms** (`SourceGoneGraceMillis`: il caso vero dura un fotogramma — un cambio pagina smonta
   la sorgente vecchia e monta la nuova — ma un fotogramma che compone una pagina intera può durare 80 ms), poi basta: tenere un'immagine ormai falsa a tempo indeterminato è peggio di un vetro vuoto.
6. **Lo strato di posa a riposo** (4.0, F8.10). Un vetro su vetro (che campiona il materiale di un pannello) che ha catturato mentre si muoveva rispetto alle sue sorgenti, **250 ms**
   dopo l'ultima di quelle catture (`PlacementSettleMillis`; ognuna sposta l'attesa) riscrive le proprietà del suo strato di posa: alfa e `renderEffect` scritte con un altro valore e
   poi con quello di serie (`forceLayerDefaults`), perché Compose le riapplichi davvero. Il blocco dello strato scrive solo ritaglio, forma e composizione, e lo scope dei layer
   riapplica solo i campi cambiati: alfa e `renderEffect` non si riscrivevano mai. Sul Tab S9 la «x» del foglio di condivisione, nato dal tasto Condividi, restava a foglio fermo il
   disegno sfocato di metà zoom (in una serie di aperture a freddo: la prima, poi quasi tutte dall'undicesima); rifare cattura, disegno del vetro, contenuto del tasto e strato del
   foglio non la rimetteva a posto, riscrivere le sole proprietà dello strato di posa sì (con la correzione, 0 sfocate su 12). Il segnale passa da uno **stato** letto nel blocco, non da
   un `invalidateDraw()` chiesto da un `Handler`, che non porta un disegno di questo nodo. La prova al PC (`F8p10GlassDumpRedrawTest`) vede che lo fa solo il vetro su vetro.
7. **Una cattura rigiocata sta dove è stata registrata** (4.0, R39-AE). Se la memoria nega la cattura nuova il nodo rigioca la vecchia, sullo schermo e nell'export, col margine, la scala e la zona
   della **sua** registrazione; il filtro, calcolato coi numeri di adesso, si riporta su di lei con due offset opposti, così pagina e sagoma restano tutte e due al loro posto.
8. **Un corpo che sta tutto nel filtro, senza filtro, non c'è** (4.0, R39-AE). È il caso delle superfici di Fluid-physics col materiale nuovo (palchi, menu, pannelli: `NativeGlassFinish`) a
   intensità zero. Il nodo non disegna niente; a chi sta sul pannello l'export dà la pagina della sorgente. Il vetro di prima resta fuori: senza sfocatura e senza lente può non avere filtro anche a
   intensità piena, e allora il suo corpo è la pagina limpida.
   Il nodo senza corpo **cattura come prima** (la pagina, senza filtro né margine), e quella cattura non si mostra mai. Non è lavoro buttato: la memoria che tiene fa scegliere al registro, per la
   cattura vera, la stessa scala di prima. Senza, il vetro di prima prendeva la mezza scala al posto di un quarto (3,3–4,5 MB liberi, +52–59 % di pixel) e il palco del materiale nuovo la piena
   scala al posto della metà (10–20 MB liberi, picco del vetro da 8,2 a 14 MB). Le prove di costo di `R39AEPaginaFermaTest` tengono i due casi. Attenzione: un `drawWithContent` che salta
   `drawContent()` **non** basta a evitare la cattura, perché Compose registra i layer sporchi anche quando il padre non li disegna.
   Una registrazione nata senza filtro (o di una zona vuota) **non si rigioca mai come corpo**. Finché la cattura giusta entra, la nuda resta fino a lei; se la cattura giusta non entra nemmeno alla
   scala più bassa, la nuda si butta e si ritenta nello stesso disegno con la memoria che teneva (il campione si sceglie da capo, il layer si svuota a fine disegno solo se la cattura nuova non
   arriva). Sul Tab S9 il palco di un pop-up centrato la rigiocava per 100–160 ms: pagina nitida spostata di 37 px sopra il velo e i comandi, e testo del pannello senza corpo. Dove la base
   rigiocava la nuda costava meno: fino a +24,3 % di pixel (`Expand` con 1 MB libero) e fino a +12,6 % di picco (`Expand` con 2,8 MB). È il
   prezzo di una cattura giusta al posto di una rotta; dove la base funzionava il costo è lo stesso o minore.

**Il padding è l'unica cosa che invalida la catena.** `updateEffects` rifà il `RenderEffect` ogni volta che i numeri cambiano, ma dirty-a la cattura **solo** se cambia il *padding* (il margine di registrazione che
serve alla sfocatura perché i bordi non si sporchino). Una sfocatura che sale con uno scorrimento o una lente che si ispessisce all'arrivo di un modale non costano altro che ricostruire l'effetto. Il
dettaglio del padding sta in `BackdropEffectScope` (sotto).

**Risoluzione di cattura.** `effectiveScale = fitToTexture(backdropScale × quantiseScaleFactor(backdropScaleFactor()), larghezza, altezza)`:
- `backdropScale` (0,1..1) elabora il fondale a una frazione della risoluzione del pannello: **la scala e la densità** dell'effect scope sono moltiplicate insieme, così ogni numero in pixel
  (raggio di sfocatura, spostamento della lente, raggi d'angolo letti dalla sagoma) resta coerente con una sola moltiplicazione. Con un `layerBlock` va lasciata a 1: il blocco è invertito contro la
  densità di questo scope, e una densità scalata lo sposterebbe.
- `quantiseScaleFactor`: sotto **0,7** la scala extra è **0,5** (un quarto dei pixel), altrimenti 1. **Solo due valori** perché la risoluzione decide la misura registrata e cambiarla *è* ricatturare: due
  ricatture per lancio invece di sessanta.
- `fitToTexture`: vedi «Il tetto della texture» in [vetro.md](vetro.md): lato lungo ≤ **4096 px**, pavimento **0,05**.

**Layer e ritaglio.** Il nodo misura il figlio e lo posa con un layer che **ritaglia** (`clip = true`) sulla forma nel suo **equivalente a rettangolo arrotondato** (`fastClipShape`), non sul path esatto: un
`RenderNode` ritagliato su un path generico non usa il clip hardware e fa mascherare l'intero nodo offscreen, per pannello, per fotogramma. Il clip deve solo impedire che l'immagine rifratta trabocchi; l'angolo
che l'occhio legge è la tinta e il bordo disegnati sulla superficie, che tengono la silhouette continua esatta. Nel materiale nuovo la sagoma la disegnano la copertura del corpo e la luce,
dal campo; `glassSurface` passa al nodo come forma lo stesso rettangolo arrotondato che il campo disegna, al **98%** del raggio per le lastre con l'angolo continuo (il raccordo
esce di poco dal cerchio sulla diagonale, e un ritaglio al raggio pieno taglierebbe lì il filo). Una sagoma di Fluid-physics in trasformazione (`GlassClipGeometry`) porta il proprio clip
(il rettangolo del nodo): la silhouette vera la scolpisce l'alpha dello shader. Il compositing del nodo è **`Auto`**, non `Offscreen` come a monte: la pila è tutta `SrcOver` e l'isolamento non cambiava un pixel ma
ri-rasterizzava il pannello (testo compreso) a ogni fotogramma di scorrimento; `Auto` promuove a layer solo dove serve (un `alpha` animato).

**Il materiale pubblicato (`exportedBackdrop`).** Una superficie può pubblicare **sé stessa** — `onDrawBehind`, la cattura con gli effetti, `onDrawSurface`, `onDrawFront`, e **non** il contenuto né la luce (`onDrawLight`) — in un `LayerBackdrop`. Il contenuto resta fuori per un motivo ottico,
non di risparmio: dentro c'è il vetro che campiona questo materiale, e un tasto che rifrange sé stesso è feedback ottico. Si registra solo se qualcuno lo guarda e solo quando è cambiato (geometria; elemento aggiornato; uno
stato che i disegni hanno letto, osservato da un `SnapshotStateObserver`), e la manutenzione della cattura è separata dal disegnarla, così l'export non ripete la decisione.

**Trappole.**
- `shape: () -> Shape` va **ricordata** (`remember(shape) { { shape } }`): `ShapeProvider` ha `equals`/`hashCode` sulla lambda, altrimenti l'elemento non è mai uguale a sé stesso e ogni ricomposizione di
  ogni pannello rifà `update`, che invalida la cache e ricostruisce tutta la catena (sfocatura, lente, dispersione). Lo stesso vale per `effects`, `highlight`, `shadow` e `onDrawLight`: lambda ricordate
  (il materiale nuovo le tiene nello stato della superficie, che si ricrea solo quando cambiano ruolo, ottica, forma, lato del tema, densità o la qualità che la guida).
- `frozen` e `heldWhileMoving` sono lambda **fuori dall'`equals`** apposta: un chiamante che le ricostruisce a ogni ricomposizione renderebbe l'elemento diverso ogni volta e annullerebbe il cancello che alimentano.
- Un `layerBlock` viene applicato con `graphicsLayer(layerBlock)` e invertito **solo per scala e rotazione Z** quando si campiona (la posizione si ricava dalle coordinate): una traslazione nel blocco non va sul fondale.
  Dalla F7.31 un blocco interno `GlassDrawnLayerBlock` (la goccia) si applica **nel disegno**, in uno strato fermo, e il nodo sa dove è disegnato (`GlassSamplePlacement`): vedi [vetro.md](vetro.md), «Un vetro che si muove nel disegno».

**Non usarlo quando.** Quasi sempre: `glassSurface` (ottica dal ruolo, tinta, regola della taglia, contrasto, qualità). `drawBackdrop` diretto è per una ricetta che non è una lastra (la goccia: sezione sotto).

**Da un altro modulo (F9.15).** `drawBackdrop` e `drawPlainBackdrop` vogliono un `Backdrop`, e quello dentro un `GlassBackdropState` è interno a `engine-ui`. `rememberGlassSampling(stato)` lo dà a chi disegna
una ricetta sua fuori dal modulo, e come `currentGlassBackdrop()` tiene d'occhio la finestra. Chi campiona così resta un vetro dell'engine come gli altri: il nodo è quello di `drawBackdrop`, con il vetro su
vetro, il tetto della memoria e la diagnostica di sempre. La prima a usarlo è la lente della Perla di Aria ([ai-ui-perla.md](../moduli/ai-ui-perla.md)): una cattura piccola (sotto i 262.144 pixel, quindi
fuori dal tetto), il suo programma nella catena (`glassPearlLens`), e gli uniform che cambiano a ogni fotogramma senza ricatturare. Da F9.15b la sua sorgente AGSL è nel registro della sonda
(`GlassShaderSources`) come le altre, e chi la usa da `engine-ai-ui` passa dalla porta `FluidGlassPearl`: su un rifiuto del compilatore la goccia resta senza rifrazione. Un modulo che ha una
sorgente AGSL sua non la tiene accanto al componente: la mette in `engine-ui` e si fa dare una porta ([regole.md](../regole.md), «Gli shader del vetro»).

## Gli effetti: `BackdropEffectScope`

`effects: BackdropEffectScope.() -> Unit` costruisce **un solo `RenderEffect`** per concatenamento, nell'ordine in cui lo scrivi (il primo è il più vicino ai pixel registrati). Lo scope porta `size`, `layoutDirection`, `shape`,
`padding`, `renderEffect` e un'implementazione di `Density` **già scalata** dalla risoluzione di cattura, e una `RuntimeShaderCache`.

| effetto | cosa fa | nota |
|---|---|---|
| `blur(radius, edgeTreatment = TileMode.Clamp)` | sfocatura gaussiana (raggio in px dello scope) | non fa niente sotto API 31 o con raggio ≤ 0. Se il bordo non è `Clamp` **o** c'è già un effetto, `padding` sale al raggio |
| `colorControls(brightness, contrast, saturation)` | matrice di colore; se i tre sono neutri non fa niente | `glassSurface` lo usa per la vividezza: `saturation = 1 + (vibrancy − 1)·intensità` |
| `vibrancy()` | saturazione fissa 1,5 | |
| `opacity(alpha)`, `colorFilter(filter)` | filtri di colore | |
| `lens(refractionHeight, refractionAmount, depthEffect = false, chromaticAberration = false)` | rifrazione: SDF della sagoma del pannello; sposta il campione lungo la normale, di più verso il bordo | **API 33**. Se `padding > 0`, `padding −= refractionHeight` (min 0): la lente «copre» il margine che la sfocatura chiedeva |
| `effect(RenderEffect)`, `runtimeShaderEffect(key, agsl, uniformShaderName) { … }` | un effetto o un AGSL tuoi, concatenati | `runtimeShaderEffect` richiede API 33; la `key` è ignorata: la cache è per **sorgente** |

**Come lavora la lente.** `d = (1 − √(1 − x²)) · refractionAmount` con `x = 1 − (distanza interna dal bordo) / refractionHeight`: zero oltre `refractionHeight` dal perimetro, massimo al bordo; il campione è
spostato di `d` lungo il gradiente dell'SDF del rettangolo arrotondato (raggio d'angolo allargato a `min(1,5·raggio, mezzo lato corto)` per leggere la normale). `depthEffect` somma alla normale un termine
diretto al centro. Con la dispersione il campione è letto in **sette** punti lungo la direzione di spostamento, pesati per i canali, con intensità ∝ `x_c·y_c / (½w · ½h)` (zero sugli assi, massima agli angoli): è il
perché del costo e del perché si spegne sotto qualità 0,75.

**Il padding, spiegato.** Il blur ha bisogno di leggere un margine fuori dal pannello perché il bordo non si sfumi nel trasparente; quel margine è lo spazio che la cattura registra in più. La lente, che di fatto
piega già l'immagine di `refractionHeight` dentro il perimetro, **copre** quel margine: `padding = max(0, sfocatura − altezza lente)`. Con le ottiche di serie e la lente accesa il padding è **zero** a ogni intensità; sotto
API 33 senza lente è il raggio, e quel margine che si muove con la taglia o l'intensità fa ricatturare a ogni fotogramma. È il perché la regola della taglia ([vetro.md](vetro.md)) alza la sfocatura **solo fin dove la lente la copre**.
Il materiale nuovo non passa da `blur` e `lens` di questo scope: monta la sua catena (saturazione, sfocatura, mescola, shader del corpo) e imposta il margine da sé, con la stessa formula ma calcolata **una
volta**, a qualità piena, sulla sua smerigliatura e sulla fascia della sua lente. Con la smerigliatura larga del profilo il margine di un tasto non è zero, ma è fermo: intensità, qualità e pressione non lo muovono, e la cattura non si rifà.

**Degradazioni.** Sotto API 31 gli effetti sono tutti no-op (`isRenderEffectSupported()`), sotto API 33 `lens`/`runtimeShaderEffect` sono no-op (`isRuntimeShaderSupported()`): blur e vibrancy restano. Dalla 4.0 le due funzioni chiedono `glassApiLevel()` invece di `SDK_INT`: è `SDK_INT`, salvo in un'app `debuggable` a cui `FluidGlassDiagnostics.simulateApiLevel` ha chiesto di rispondere come un Android più vecchio (solo verso il basso, quindi un «sì» vuol dire ancora che la piattaforma ha l'API; voce 17 della licenza). Dalla 4.0 `lens` lo è anche dove il compilatore del dispositivo rifiuta la sua sorgente: la guardia è il verdetto della sonda (`GlassFieldHealth.usable`, una compilazione per processo e poi una lettura), e lo stesso vale per i riflessi a shader e per il bagliore del tocco. Prima un rifiuto lanciava dentro il disegno. Una
sagoma che non è `RectangleShape`, `AbsoluteRoundedCornerShape` né `CornerBasedShape` **perde la lente** e tiene sfocatura e vividezza (a monte è un'eccezione: «un design system che finisce in cinque app deve degradare»).

**Gli shader sono condivisi per processo** (`RuntimeShaderCache`): a monte ogni pannello ne ha uno, e per Skia la chiave di un programma GPU è l'**istanza**, non il sorgente, quindi ogni pannello che entrava nello schermo
ricompilava lo stesso AGSL (stalli di 100–300 ms sul render thread, uno per pannello mentre scorreva un gruppo lista, tre di fila al primo fotogramma di ogni modale). Condividere l'istanza è sicuro perché ogni utilizzatore
imposta gli uniform e li **fotografa subito** sullo stesso thread. La sonda degli shader compila nella stessa cache (la prova è la compilazione che poi disegna), e le sorgenti dell'engine passano dalla porta `obtainEngineShader`, che su un rifiuto dà `null` invece di lanciare; `obtainRuntimeShader`, pubblica, resta quella di monte. `RuntimeShader` è un'interfaccia pubblica minima (`setFloatUniform`, `setIntUniform`, `setColorUniform`, `asComposeShader`,
`asAndroidRuntimeShader`) sopra `android.graphics.RuntimeShader` (API 33).

## Highlight, Shadow, InnerShadow

- **`Highlight(width = 0,5 dp, blurRadius = width/2, alpha = 1, style = HighlightStyle.Default)`**: l'anello speculare lungo il perimetro, tratteggiato da uno shader. Tre stili: `HighlightStyle.Plain` (bianco 0,38 in
  `Plus`, senza shader: un anello uniforme); `HighlightStyle.Default` (colore, modo, `angle` 45°, `falloff` 1: intensità `|normale · luce|^falloff`, cioè pieno dove la sagoma guarda verso la luce *e* verso
  il lato opposto, zero sui fianchi); `HighlightStyle.Ambient` (solo la metà rivolta alla luce, in `SrcOver`, `intensity` 0,38). Costanti `Highlight.Default` / `Ambient` / `Plain`. `glassSurface` costruisce lo stile `Default` con
  colore e modo di `glassRimRecipe` e l'angolo dall'ottica (nel vetro di prima: il materiale nuovo passa `highlight`, `shadow` e `innerShadow` a `null`, e
  disegna luce e ombra da sé, con `onDrawLight` e `underlay`); la goccia usa `Ambient` diviso 1,5.
- **`Shadow(radius = 24 dp, offset = (0, radius/6), color = nero 0,1, alpha, blendMode)`**: l'ombra esterna, scavata **sotto** la sagoma (disegnata fuori da essa).
- **`InnerShadow(radius = 24 dp, offset = (0, radius), color = nero 0,15, alpha, blendMode)`** e `lerp(start, stop, fraction)` per animarla: l'ombra interna, lo spessore visto dall'interno.

**Comportamento.** I tre stanno ognuno in un **layer ausiliario registrato una volta** e ridisegnato: la geometria cambia solo con taglia, forma e numeri propri, mentre `alpha` e `blendMode` sono proprietà del layer
e non richiedono nessuna ri-registrazione (a monte si ri-registrava a ogni disegno, e l'anello è disegnato con un `BlurMaskFilter`: una maschera grande quanto il pannello, sfocata su CPU e caricata di nuovo, per pannello,
per fotogramma). Sono **limitati d'area**: oltre **1024 px** di lato lungo (`HighlightLayerMaxPx`) si registrano a scala ridotta (≥ 0,1) e si ridisegnano in grande; **anche la geometria si riduce** (la densità del layer ridotto
fa atterrare i dp in scala): senza, un pannello alto aveva l'angolo dell'anello moltiplicato per l'inverso della riduzione, e due gruppi identici, uno corto e uno lungo, avevano un anello uno giusto e uno storto. Un
pannello da tablet vale ~20 MB per layer ausiliario a piena risoluzione, e una schermata di pannelli supera il budget di risorse di HWUI, con la cache che ricarica ogni piccola texture a ogni fotogramma.
Lo shader del riflesso legge i **raggi** della sagoma vera (`CornerBasedShape`), non l'involucro che la memorizza: con l'involucro ricadeva sempre nel ramo di riserva (capsula, raggio = mezzo lato corto), che su un controllo
alto 44 px è esatto per caso e su un gruppo lista largo mille pixel dava 498 invece di 58.

**Trappola.** Bordo scuro e bordo chiaro vanno girati in **due metà** (colore *e* modo di comporre); vedi il bordo in [vetro.md](vetro.md).

## Le primitive di gesto: `glass/interaction`

Ricavate dai componenti d'esempio dell'app *catalog* di Kyant e adattate. Sono la base di `FluidSwitch`, `FluidSlider`, della pillola della tab bar, del segmentato e del rail.

**`inspectDragGestures`** — riconoscimento del trascinamento **senza soglia di movimento**: il tocco è il fotogramma zero del gesto. `detectDragGestures` di piattaforma aspetta qualche pixel prima di ammettere che c'è un
trascinamento, giusto per una lista e sbagliato per un controllo che deve inclinarsi verso il dito nell'istante in cui atterra. Un cambio **consumato** (da un figlio, da `clickable`) annulla.

**`GlassDragAnimation`** — la fisica di un controllo che si può spingere. Cinque molle insieme, ed è il fatto che siano cinque e non una a far leggere l'oggetto come fisico:
- `value` segue il dito rigida; `pressProgress` è il «mi stanno tenendo», più lento, che ispessisce il vetro; `scaleX` e `scaleY` hanno smorzamenti **diversi** (da qui lo squash: una scala sola è un palloncino);
  `velocity` è tracciata a parte perché il chiamante possa stirare il controllo lungo la direzione del moto.
- Numeri (token di `FluidMotion`, invariati dalla sorgente): valore (1, 1000), pressione (1, 1000), scala X (0,6, 250), scala Y (0,7, 250), velocità (smorzamento dato, 300). `velocityDampingRatio` di serie 0,5
  (sottosmorzato: la velocità *oscilla* dopo ogni cambio, e su una lente trascinata su una fila di schede l'indicatore fa «gelatina» a ogni incrocio); 1 è critico e lo stiramento si ferma quando si ferma il dito.
- `release()` **aspetta** che il valore sia quasi arrivato (entro il 2,5% della corsa) e che la pressione sia arrivata ad almeno `FluidPressMotion.ArrivalFraction` prima di rilassare qualunque cosa: lasciar crollare la pressione
  appena il dito parte fa sembrare il controllo *lasciato cadere* invece che *lasciato andare*. Un `press()` durante l'attesa vince su un `release()` vecchio (`pressGeneration`): prima il pomello si sgonfiava sotto un dito ancora sopra.
- `isAnimating` (2.10.0) è vero finché una qualsiasi molla si muove: la finestra in cui il vetro che questa anima è davvero vivo (si usa come `frozen`/`heldWhileMoving` al contrario).
- `modifier` aggancia `inspectDragGestures`; `press()`, `release()`, `updateValue`, `animateToValue`, `snapToValue`.

**`GlassTouchHighlight`** — il bagliore che segue il dito. Due cose insieme: la faccia intera si alza un poco (`veil`) e un punto radiale morbido segue il tocco (`spot`). Su scuro entrambi additivi (`Plus`): un riflesso speculare
*aggiunge* luce, scurire al tocco è l'idioma dei bottoni di plastica. Quattro ricette (`GlowRecipe`, dal sorgente):

| caso | tono · modo | velo | punto | raggio | nocciolo | ripiego senza shader |
|---|---|---|---|---|---|---|
| scuro (vetro o no) — Kyant, identico | bianco · `Plus` | 0,08 | 0,15 | 1,5 lati corti | 0,5 | 0,25 |
| chiaro, **non** vetro (riga, pannello opaco) | nero · `SrcOver` | come Kyant | | | | |
| chiaro **su vetro** (`onGlass`, 2.12.0) | bianco · `Plus`, piccolo e stretto | 0,015 | 0,055 | 1,15 lati corti | 0 (campana) | 0,08 |
| **pulsante di vetro** (`button = true`, 3.0, LibrePods) | bianco · `Plus` | 0,10 | 0,15 | il **lato lungo** della superficie | 0,5 | 0,25 |

Perché la ricetta «chiaro su vetro»: il nero sopra un vetro non era un bagliore, era **inchiostro** (~22% di nero su una faccia che trasmette: il tasto diventava un riempimento grigio-verde con l'etichetta spenta); ma i
numeri di Kyant sono tarati su un fondo medio e sommano 0,23 su una faccia che ne ha 20–35 livelli di margine — il verde e il blu toccano il tetto per primi, la faccia diventa un ciano-bianco piatto e il plateau
largo mezzo raggio copre un pulsante largo cento dp. Il picco qui è 0,07 (circa 18 livelli). `Screen` è stato provato e scartato: aggiunge `alpha·(1 − fondo)`, pochissimo sul chiaro e moltissimo su un vetro tinto d'accento.
**Il pulsante di vetro di LibrePods è bianco additivo anche su chiaro**: è una scelta di Alessio («come LibrePods») e il rischio è dichiarato — se ritorna il bianco piatto, i numeri di prima sono in `glowRecipe`.
Parametri: `strength` (0 spegne senza cambiare altro), `position` (la tab bar lo pina all'indicatore), `onDarkSurface` (un flag, non un colore: **il blend gira col colore**; `GlassDefaults.isDarkSurface()` al sito di chiamata),
`progress`/`touch` (una pressione guidata da fuori: il controllo che possiede la pressione dice la stessa cosa al vetro e alla luce, 2.11.0). Sotto API 33 non c'è AGSL: il bagliore è una lavata uniforme, e dalla 4.0 lo è anche dove il compilatore rifiuta la sua sorgente (`GlassGlowShaderString`).
`isAnimating` (2.10.0) come sopra.

**La goccia** (`glass/interaction/GlassDrop.kt`, interna, ma è la ricetta di tutto ciò che si afferra e scorre: pomelli, pillola della tab bar, segmentato, rail, lente dell'indice, goccia dei menu e dei pulsanti degli avvisi).
`glassDrop` è un modificatore solo: **a riposo piena** (faccia bianca, lente spenta, sfocatura 8 dp), **sotto il dito diventa lente** (sfocatura `8 dp × (1 − p)`, lente 10/14 dp per lo slider e 5/10 per l'interruttore × `p`,
dispersione, `Highlight.Ambient` ÷ 1,5 con alfa `p`, ombra interna `4 dp × p`, ombra fissa 4 dp al 5%), e **cresce e si deforma** nel `layerBlock` (scala X/Y delle molle più lo squash dalla velocità: `/10`, +0,75 sull'asse e
−0,25 sull'altro, tetto 0,2, spento con le animazioni ridotte; l'interruttore tiene `/50` con segno; la pillola della tab bar il segno con `/10`). Non prende l'ottica di un ruolo: `GlassRole.Interactive` non è la goccia. Una goccia
**in una lastra** ha la faccia del tema (`GlassDropFaces`: bianca sul chiaro, 0xFF636366 sullo scuro: un bianco pieno su una pista scura è un faro e l'etichetta `onSurface` non si leggerebbe). La trasformazione sta nel
`layerBlock` e **non** in un `graphicsLayer` antenato: il renderer la inverte quando campiona, quindi la lente ha in mano la pista che c'è davvero.
Dalla F7.31 quel `layerBlock` si applica **nel disegno** (`GlassDrawnLayerBlock`, uno strato fermo e la matrice nel suo elenco di disegno), e la corsa la mette chi chiama con `glassDrawOffset`:
una scala o una traslazione che cambia in uno strato è per Compose un cambio di layout, e con l'accessibilità accesa la pagina si ricontrollava ogni 100 ms. La goccia dei menù (F7.31b) passa il
posto in `place` e la presenza in `alpha`: posto e crescita nel disegno, l'alfa in uno strato suo dentro la trasformazione (nello spazio della goccia, come lo strato unico di prima: niente si taglia).
Restano in uno strato un `place` che scrive l'alfa senza `alpha` a parte e chi passa `drawn = false` (la riga sollevata di `FluidReorderable`, che porta il suo contenuto dentro la goccia).

## Il vetro su vetro, sotto il cofano (`GlassNesting.kt`, nostro)

Un nodo di `drawBackdrop` è anche un **contenitore** (`GlassContainer`, un `TraversableNode` con chiave `GlassContainerKey`) che i nodi sotto di lui trovano fra gli antenati (`findNearestAncestor`).

- **Chi è il contenitore** lo dice l'albero, non la composizione. `resolveContainer` gira all'attacco, quando cambia il fondale e quando cambia il pannello di sopra; mai a ogni fotogramma.
- **`planNesting`** (pura): `Alone` se non c'è contenitore o la superficie ha chiesto `nestInContainer = false`; `AlreadyIncluded` se il fondale contiene già il materiale del contenitore (cablaggio a mano: vince);
  altrimenti `Insert(index)`, con `index` = il primo strato registrato **dentro** il contenitore (`liesInside`: l'owner del layer è un discendente) o la fine della pila. Fuori è dietro il pannello, dentro è davanti.
- **`NestedBackdrop`**: la pila del fondale col materiale infilato a `insertAt`, **per nodo, mai condiviso** (due tasti con lo stesso fondale possono stare su due pannelli diversi). Si può tenere la cattura se ogni strato sa dire di
  cosa è fatto; il materiale è un layer, quindi lo dice sempre.
- **Il materiale pubblicato** è creato al **primo lettore** (`materialFor` → `createOwnMaterial`), mai prima: un pannello senza vetro dentro non ha un layer in più. `LayerBackdrop.addReader/removeReader` tengono il conto
  (`ReaderCount`, mai negativo: sotto zero un pannello smetterebbe di registrare per sempre e da fuori si vedrebbe come «il tasto ha perso il vetro») e al primo lettore svegliano il pannello (`onFirstReader`).
- **`glassContainer`** / **`glassMaterialSource`** (le API pubbliche, in `GlassMaterial.kt`) sono due nodi: `GlassContainerScopeNode` (un contenitore che dichiara su quale materiale sta il suo contenuto, anche se non è figlio
  della superficie che lo disegna) e `GlassMaterialRecordingNode` (registra ciò che disegnano i modificatori seguenti **solo** finché `wantsRecording`, e disegna il layer: una volta sola). Se il vetro compare *sopra* del vetro che
  c'era già (un modificatore acceso dopo), il contenitore avvisa chi gli sta dentro (`adoptNestedReaders`, che si ferma al primo contenitore di ogni ramo e non lancia mai: un albero a metà costruzione non vale un crash).

## Cosa abbiamo cambiato rispetto a monte (`Fluid Engine change:`)

Ogni file copiato ha in testa l'avviso Apache-2.0 e l'elenco delle modifiche; ogni divergenza nel codice è marcata con un commento che comincia con **`Fluid Engine change:`** (o `Fluid Engine addition:`): bastano quelli per fare
il diff con una versione nuova a monte, che è l'unico modo di aggiornare (si riporta a mano). Le modifiche, in breve (l'elenco numerato completo, con il perché, è in `LICENSES/AndroidLiquidGlass.md`):

1. **KMP fuso in un solo source set Android**: `expect`/`actual` spariscono; package `com.kyant.backdrop` → `dev.antigravity.fluidengine.ui.glass.backdrop`.
2. **Niente `io.github.kyant0:shapes`** nella lente: l'engine ha `ContinuousCornerShape`.
3. **`recordLayer` prende il nodo come parametro**, non come *context parameter* (sperimentale: accenderlo per `engine-ui` lo accenderebbe per ogni app).
4. **La lente non lancia più**: il rettangolo vale raggi zero, ogni altra sagoma non descrivibile perde la rifrazione.
5. **`@SuppressLint("NewApi")`** sulla cache degli shader, con il contratto scritto; **cache per processo** (non per nodo).
6. **Le superfici grandi non muoiono né strozzano**: `fitToTexture`, `Auto` al posto di `Offscreen`, i layer ausiliari limitati d'area.
7. **`layerSources`, `isReadyToSample`, `stackedBackdrops`, `forEachPart`** sul `Backdrop`; `neverEqualPolicy` sulle coordinate; cattura tenuta/ferma (`sampleOnce`, `resampleIntervalMillis`, `frozen`, `heldWhileMoving`,
   sorgente sparita); `backdropScale` e `backdropScaleFactor`; `ShapeProvider` con identità; clip a rettangolo arrotondato (`fastClipShape`, `GlassClipGeometry`).
8. **Il preludio SDF vive anche in una copia first-party** (`FluidPhysicsShaders.kt`, famiglia di Fluid-physics): stessa struttura di rifrazione, perché il materiale resti lo stesso vetro mentre cambia forma.
9. **Una pressione arriva sempre in fondo** (2.11.0): `GlassTouchHighlight` passa da `FluidPressMotion`, `GlassDragAnimation.release` aspetta la pressione.
10. **I port dei controlli** (`FluidSwitch`, `FluidSlider`): stesse costruzioni e stessi numeri; cambia ciò che l'engine chiede a ogni controllo (accento del tema, `enabled`, aptica, semantica, movimento ridotto, ripiego senza `RenderEffect`).
11. **Vetro su vetro** (2.13.0): `GlassNesting.kt` accanto ai sorgenti copiati.
12. **`radiusAt` riceve la coordinata centrata** (4.0): nelle due lenti e nei due riflessi ogni angolo prendeva il raggio di quello in basso a destra; con raggi diversi (un foglio
    arrotondato solo in alto) lente e bordo seguivano la curva sbagliata. Il difetto è ancora a monte.
13. **L'anello configura il pennello dentro la propria registrazione** (4.0): lo shader del riflesso è un'istanza per processo, e la registrazione rieseguita dalla piattaforma
    disegnava con gli uniform dell'ultima superficie (regola «La lambda di `record`…» in [regole.md](../regole.md)).
14. **Uno shader rifiutato dal dispositivo fa ripiegare, non cadere** (4.0): lente, riflessi e bagliore chiedono il verdetto della propria sorgente (`GlassFieldHealth.usable`) e su un
    rifiuto prendono il ramo di API 33; la cache guadagna `obtainEngineShader`, che dà `null` invece di lanciare.
15. **`drawBackdrop` guadagna `onDrawLight` e `underlay`** (4.0): la luce del materiale nuovo fuori dal materiale pubblicato, e un posto per la sua ombra dentro il `layerBlock`.
16. **Il nodo si conta, e il livello di API si può simulare in debug** (4.0): `DrawBackdropNode` tiene il suo censimento per `FluidGlassDiagnostics` (nodo, cattura, posa, materiale,
    e la superficie con il suo materiale); `isRenderEffectSupported()` e `isRuntimeShaderSupported()` chiedono `glassApiLevel()`.
17. **Un vetro può essere disegnato lontano dal suo layout** (4.0, F7.31; voce 24 di `LICENSES/AndroidLiquidGlass.md`): in `drawBackdrop` lo strato del `layerBlock` passa da
    `glassLayerOf`, `DrawBackdropNode` calcola l'origine del campione (`GlassSamplePlacement`) e la passa al fondale dentro il `layerBlock` (`GlassPlacedLayerBlock`), e
    `LayerBackdrop.drawBackdrop` parte da quel punto in `localPositionOf`. Nessuna firma pubblica cambia.

## Licenza e attribuzione

**Apache-2.0**, «Copyright 2025 Kyant». Cosa si deve fare in pratica: (1) tenere `LICENSES/AndroidLiquidGlass.md` nel repo e l'avviso di testa in ogni file copiato (sezione 4 della licenza); (2) riportare
«AndroidLiquidGlass — Apache-2.0 — Copyright 2025 Kyant» fra le licenze di terze parti nella schermata «informazioni» dell'app. L'engine la fornisce già: `fluidLicensesSection` / `FluidLicenseGroup`
elencano da sole tutte le voci di `FluidEngineLicenses`, quindi anche questa (e l'elenco va tenuto allineato ai file di `LICENSES/`: un avviso che esiste solo in un Markdown di un repository non ha accompagnato la distribuzione).
A differenza del vetro, i **pulsanti** di LibrePods sono **GPL-3.0** (`LICENSES/LibrePods.md`): un'app che li distribuisce è GPL-3.0. **Square** (github.com/Lelonio/Square), che per primo ha mostrato che la strada giusta
era la libreria di Kyant copiata come sorgente, è un debito d'indirizzo e non di righe: il suo repo è GPL-3.0 e non ne è stato copiato codice.

## Diagnostica

`FluidGlassDiagnostics` (oggetto, spento di serie: costa una lettura volatile per cattura): con `enabled = true` conta `totalCaptures` (ricatture dei pannelli) e `totalExports` (materiali pubblicati). Il progetto è che un pannello cattura solo
quando qualcosa che mostra è cambiato; **a schermo fermo i due numeri devono smettere di muoversi**, ed è così che lo si verifica su un dispositivo invece di crederci. Da accendere solo nelle build di debug.

Dalla 4.0 lo stesso oggetto dice anche **se gli shader del vetro compilano su questo dispositivo**, e queste letture non dipendono da `enabled`: `shaderSourceNames` elenca le **tredici** sorgenti AGSL dell'engine (le quattro del renderer di Kyant, il bagliore,
le quattro di Fluid-physics, e le quattro del materiale nuovo: corpo e luce a un pezzo e a otto), `shaderVerdicts` dà i verdetti già chiesti in questo processo (nome → `null` se compila, o l'errore del compilatore; una sorgente che nessuno ha
ancora usato non compare), `compileAllShaders()` le compila tutte adesso e restituisce i tredici verdetti. Un rifiuto scrive comunque una riga d'errore in logcat col tag `FluidGlass`, e chi usa quella sorgente disegna come sotto API 33 invece
di lanciare: per il corpo o la luce del materiale nuovo vuol dire che la lastra resta il vetro di prima per intero. `compileAllShaders()` costa una compilazione per sorgente: non va chiamata all'avvio. Sotto Android 13 (vero o simulato) i nomi
sono tutti, i verdetti nessuno.

E dice **quale vetro c'è in scena e quanto costa tenerlo** (4.0; la scheda [vetro.md](vetro.md), «Due materiali», «La diagnostica», ne spiega l'uso):
- `liveSurfaces`, le superfici vive per materiale: una per nodo di `drawBackdrop` attaccato, `Liquid` se passa `onDrawLight`, il vetro di prima in ogni altro caso (anche Fluid-physics e
  chi chiama `drawBackdrop` a mano, che la scelta del modello non la fanno);
- `liveModelChoices`, le risposte vive della scelta del modello per motivo (`FluidGlassModelReason`): non sono superfici, sono domande, e da qui si legge perché un vetro è rimasto quello di prima;
- `liveNodes` e `liveLayers`, i nodi e i layer del vetro vivi per tipo (`FluidGlassNodeKind`: il nodo di `drawBackdrop` e quello dell'ombra nuova; `FluidGlassLayerKind`: cattura, posa,
  materiale pubblicato, ombra), contati dal censimento del nodo. I tre nodi del vetro di prima che stanno fuori da `drawBackdrop` (anello, ombra, ombra interna) non sono ancora contati;
- `warmUp`, `warmUpEnabled` e `warmUpNow()`, il riscaldamento dei programmi del materiale nuovo;
- `simulateApiLevel(context, level)` e `simulatedApiLevel`: solo in un'app `debuggable`, il vetro risponde come Android 12 o 11 e l'engine disegna i propri ripieghi sul dispositivo vero.

I conteggi costano solo con `enabled` acceso, e contano ciò che nasce **dopo** l'accensione: un nodo nato a diagnostica spenta non toglie niente quando se ne va, e i numeri non scendono mai sotto zero.

**Il log dei fotogrammi del vetro** (sul dispositivo: `adb shell setprop log.tag.FluidGlassFrame VERBOSE` prima di avviare l'app, poi `logcat -s FluidGlassFrame`; di serie
spento, costo zero). Ogni evento ha l'istante, il tipo e l'identità di chi lo scrive. `draw` e `capture` (con misura, scala, posizione nella radice), `decide` (perché la cattura si rifà o
no: `needs`, `wanted`, `moved`, `same`, `ready`, `gone`, `holding`…), e da F8.10 in `capture` e `decide` le **sorgenti** campionate (`src=`: quella scritta nel fondale, quella letta
davvero, il suo layer, chi la registra, i lettori, la revisione); `materialRecord` (il pannello che registra il materiale per il vetro dentro di lui), `readerAdd`/`readerRemove` (chi guarda
un layer su richiesta), `pageNew`/`pageRetire` (la pagina privata di un layer su richiesta), `glassBudgetReserve`/`glassBudgetDenied` (la memoria del vetro).
Per lo strato e il tasto (F8.10): `sheetLayer` (i valori che lo strato del contenuto di un foglio ha davvero: zoom, inchiostro, sfocatura, `renderEffect`),
`buttonLayer` (la sfocatura dello strato del contenuto di un tasto di vetro), `buttonDraw` (la pressione quando il tasto si registra), `contentFade` (quanto si vede il contenuto di una
lastra: zero vuol dire che il glifo non si disegna) e `presenceSkip` (la lastra che salta tutto). Col log acceso ci sono anche i segni `sheet.content`, `button.lens` e `button.glyph`: dicono
quando quel contenuto si registra di nuovo (un layer che non si registra non scrive niente, anche se si vede). `awaitReading`: la cattura aspetta la lettura della memoria.

**La fotografia a riposo** (F8.10, `GlassStateDump`): il log per fotogramma rallenta abbastanza da far sparire un difetto di tempi, quindi per lo stato fermo c'è una fotografia a
richiesta, **solo in un'app debuggable** sul dispositivo (in release e in Robolectric è spenta: nessun ricevitore, nessuna sonda, catene dei modificatori uguali):
`adb shell am broadcast -a dev.antigravity.fluidengine.DUMP_GLASS_STATE -p <pacchetto>`, poi `logcat -d -s FluidGlassState`. Una riga per ogni vetro vivo (`kind=glass`: misura,
posizione, età dell'ultimo disegno e dell'ultima cattura, ammissione, quante volte `AwaitReading` e l'ultima, byte, sorgenti) e per gli strati sondati: `sheetLayer` (lo strato del
contenuto di un foglio), `buttonLayer` (lo strato del contenuto di un tasto di vetro), `button` (il contenuto del tasto, con la pressione), `contentFade` (la dissolvenza del
contenuto di una lastra), ognuno coi valori applicati, quando sono stati scritti e l'ultima volta che il contenuto si è registrato.
Con `--es azione <prova>` fa invece ridisegnare una parte sola, a schermo fermo e senza un tocco, per vedere quale conserva un fotogramma vecchio: `vetri` (ogni vetro, la
cattura resta quella), `vetri-cattura` (ogni vetro con la cattura nuova), `tasto` (il contenuto dei tasti di vetro), `foglio` (lo strato del contenuto dei fogli), `posa` (lo strato
di posa di ogni vetro riscrive le proprietà, alfa e `renderEffect` comprese, e registra di nuovo il contenuto; `posa-proprieta` e `posa-contenuto` una sola delle due),
`nascondi-vetro` / `nascondi-tasto` (i vetri su vetro non disegnano se
stessi / i tasti di vetro spariscono; `mostra` li rimette), per vedere chi disegna davvero una zona. Il ridisegno passa
da contatori **letti in disegno**: un `invalidateDraw()` di `DrawBackdropNode` chiesto da fuori di un fotogramma (un `Handler`, un ricevitore) non porta un disegno del vetro, né in
Robolectric né sul Tab S9. Nei test: `FluidGlassDiagnostics.enableStateDumpForTesting()` prima di comporre, poi `stateDumpForTesting(azione)` (`F8p10GlassDumpRedrawTest`).

## Cosa è verificato dai test

- `GlassNestingTest`: senza contenitore il fondale è com'è, chi rinuncia non si appoggia, un cablaggio a mano che contiene già il materiale resta com'è, la pagina dietro un pop-up va sotto il materiale e ciò che è registrato dentro
  resta sopra, un fondale vuoto sta sul solo materiale, le pile si appiattiscono mentre le trasformazioni restano intere, le parti si trovano attraverso pile e trasformazioni, un layer normale registra sempre e uno su richiesta solo
  finché è letto, il primo lettore sveglia il pannello e il conto non scende sotto zero.
- `BackdropTextureCapTest`: i pannelli normali sono registrati come richiesto, uno più alto di una texture si registra più piccolo e il lato non supera il tetto, il tetto non alza mai la scala chiesta, le misure degeneri sono lasciate
  stare, il fattore di scala prende solo due valori (e uno malformato non toglie mai risoluzione a una pagina ferma), un pannello assurdo si ferma al pavimento e non a zero.
- `SourceGoneHoldTest`: un pannello tiene la cattura nel fotogramma in cui la sua sorgente viene smontata, una sorgente pronta non si tiene mai, chi non ha niente da tenere continua a registrare, una sorgente che non torna non si tiene per sempre.
- `GlassDropFaceTest` e `GlassDropSquashTest`: la faccia per lato, il contrasto con l'etichetta, l'alfa `1 − p` bit per bit; lo squash dei tre posti che lo avevano, rifatto **come stava scritto prima** e confrontato bit per bit con la funzione condivisa
  (slider, interruttore, pillola), tetto 0,2, movimento ridotto, i numeri di Kyant. `GlassShaderFallbackTest`: lente, riflessi e bagliore con la sorgente rifiutata prendono il ramo di API 33 senza eccezioni, con la sorgente accettata chiedono lo shader di prima, il verdetto si chiede una volta e nessun file arriva al compilatore senza un verdetto. `GlowRecipeTest`: ogni ricetta del bagliore (scuro = Kyant, chiaro non vetro = inchiostro, chiaro vetro = luce bianca che non scurisce mai la faccia e sta nel margine di una faccia chiara, pulsante = LibrePods).
- `HighlightRingReplayTest`: l'anello rieseguito dalla piattaforma ridisegna la propria sagoma, non quella dell'ultima superficie. `GlassWarmUpTest` (il censimento che conta solo ciò che nasce a
  diagnostica accesa e lo restituisce tutto, il livello simulato solo in debug e solo verso il basso); nella galleria `GlassNodeCountTest` (nodi e layer per lastra, nei due materiali) e
  `GlassPathSelectionTest` (il percorso a ogni livello di API, vero o simulato). Che `onDrawLight` stia fuori dal materiale pubblicato lo dice l'ordine del disegno nel nodo, non un test.
- **Non verificato**: l'aspetto (gli host dei test non hanno fondale), il costo reale su un dispositivo (si misura con `FluidGlassDiagnostics` e con Perfetto), e i fotogrammi di una goccia o di un viaggio.

## Dove guardare

- `glass/backdrop/Backdrop.kt` (l'interfaccia e i membri nostri), `backdrops/` (`LayerBackdrop`, `layerBackdrop`, `CombinedBackdrop`, `CanvasBackdrop`, `EmptyBackdrop`, `rememberBackdrop`), `DrawBackdropModifier.kt` (`drawBackdrop`, il nodo, la vita di una cattura, `fitToTexture`).
- `glass/backdrop/BackdropEffectScope.kt`, `effects/` (`Blur`, `ColorFilter`, `Lens`, `RenderEffect`), `internal/Shaders.kt` (gli AGSL: SDF, rifrazione, dispersione, anello), `RuntimeShader.kt`, `RuntimeShaderCache.kt`, `Platform.kt` (API 31 / 33, e `glassApiLevel`).
- Il materiale nuovo, che usa questo nodo con `onDrawLight` e `underlay`: `glass/field/` ([vetro.md](vetro.md), «Due materiali»); la sonda e l'elenco delle sorgenti in `glass/field/GlassFieldHealth.kt`.
- `glass/backdrop/highlight/`, `shadow/` (anello, ombra, ombra interna, i layer ausiliari), `internal/` (`ShapeProvider`, `InverseLayerScope`, `LayerRecorder`, `Outline`).
- `glass/backdrop/GlassNesting.kt` (vetro su vetro), `FluidGlassDiagnostics.kt`.
- `glass/interaction/GlassInteraction.kt` (`inspectDragGestures`, `GlassDragAnimation`, `GlassTouchHighlight`, le ricette del bagliore), `GlassDrop.kt` (la goccia).
- `LICENSES/AndroidLiquidGlass.md`, `LICENSES/LibrePods.md`, `engine-ui/…/ui/fluid/FluidLicenses.kt`.
