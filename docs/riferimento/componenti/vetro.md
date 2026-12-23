<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/vetro.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Vetro

Il «Fluid Glass» è il materiale traslucido dell'engine. Barre, tab bar, modali, menu, card e tasti non sono
rettangoli semitrasparenti: sono superfici che **rifrangono** quello che hanno dietro — una sfocatura
piccola, una lente che piega l'immagine verso il perimetro, una tinta, un bordo speculare, un'ombra. Questa
scheda è la parte «materiale» della famiglia: come si registra cosa sta dietro il vetro, che **ruolo** ha un
pannello e cosa riceve ogni ruolo, come si compone l'ottica e la tinta, quanto costa e come degrada. La
libreria che disegna davvero (`drawBackdrop`, gli effetti, il bordo, le ombre, i gesti; copiata da Kyant0,
Apache-2.0) è in [vetro-backdrop.md](vetro-backdrop.md). Tutte le firme: [api/vetro.md](../api/vetro.md).

Il modello mentale, in due frasi. **Una sorgente** registra in un `GraphicsLayer` il contenuto che il vetro
deve mostrare; **ogni pannello** (`glassSurface`) rigioca quella registrazione nelle proprie coordinate,
la passa in una catena di `RenderEffect` (vividezza, sfocatura, lente) e ci dipinge sopra tinta, bordo e
ombra. L'engine non ha opinioni sull'ottica in sé (la fa la libreria) ma su **quanta** ne riceve ogni tipo
di superficie: quella è `GlassDefaults`, ed è l'unica cosa che si ritocca.

Le superfici pronte (`FluidScreen`, `FluidFloatingTabBar`, `FluidCard(glass = true)`, i modali, i menu) usano
già tutto questo: un'app che le usa non scrive mai `glassSurface`. Questa scheda serve a chi scrive un
pannello nuovo, a chi deve capire perché un pannello si vede in un modo, a chi deve tenere sotto controllo
il costo.

**Dalla 4.0 i materiali sono due.** Da Android 13 il vetro è disegnato di serie dal materiale nuovo, **`Liquid`**,
che porta il vetro verso quello di iOS 27: le lastre di `glassSurface` e `glassControlSurface`, le superfici di
Fluid-physics ferme e in viaggio (menu, popover, finestra che si espande, barra fra le pagine), la pillola della tab
bar e la goccia dei controlli e dei menu. **È un materiale solo**: tutte queste strade passano dalla stessa ricetta,
e chi ha bisogno di qualcosa di diverso (la pillola un po' più scura, la goccia limpida) lo deriva dal profilo di
serie senza numeri suoi. Il vetro di prima, **`Classic`**, resta com'era sotto Android 13, sulla fascia in alto dove
il bordo dello scorrimento non c'è (vedi [schermata.md](schermata.md)), sullo scrim dei
modali e dove un'app lo chiede. Da Android 13 il vetro nuovo **si adatta a ciò che ha dietro** (sezione «Il vetro che si
adatta»). Il vetro **dipinto** di fogli e avvisi in un'altra finestra è
derivato dalla stessa ricetta (sezione «Il vetro dipinto»). La sezione che segue, «Due materiali», dice chi sceglie,
cosa cambia per un'app che aggiorna e com'è fatto il materiale nuovo. Il resto della scheda vale per tutti e due
dove parla di API (sorgenti, fondali, `glassSurface`, ruoli, tinte, qualità, vetro su vetro, costo), e descrive il
vetro di prima dove dà numeri di ottica: la catena qui sotto, la tabella dei ruoli, l'ottica, la regola della taglia
del vetro di prima e le alfa delle pellicole.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una pagina con barra e card di vetro | `FluidScreen` (registra corpo e canvas da solo, fornisce `LocalGlassBackdrop` alla chrome). Non scrivere `glassSurface` |
| una card o un gruppo lista di vetro | `FluidCard(glass = true)`, `FluidListGroup(glass = true)`: sul **contenitore**, mai sulla riga. Serve un canvas ambientale (`FluidScreen(ambient = …)` o `FluidAmbientSurface`); senza, disegnano l'opaco di sempre |
| un mio pannello di vetro | `rememberGlassBackdrop()` + `Modifier.glassBackdropSource(state)` sul contenuto da rifrangere, poi `Modifier.glassSurface(state, tint, shape, role = …)` su un fratello **disegnato dopo** |
| un pannello flottante nuovo (popover, callout, foglio…) | `GlassDefaults.panelOptics(compact, overSharpPage)` + `GlassDefaults.panelTint(colour)`. Mai sfocatura, lente o bordo propri |
| la tinta giusta per una barra, una capsula, un controllo, una card, un modale | `GlassDefaults.barTint()`, `floatingTint()`, `controlTint()`, `contentTint()`, `modalTint()`: tabella sotto. **Seguono il contrasto di sistema da sole** |
| la barra sopra una fotografia | `barTintOnPhoto()` e `floatingTintOnPhoto()`, **insieme o per niente** |
| un tasto o un mio pannello sopra una fotografia (il tasto «Indietro» sopra la copertina) | `FluidGlassIconButton(…, tint = GlassDefaults.controlTintOnPhoto())`, `FluidGlassButtonGroup(…, tint = …)`; un pannello con testo: `glassSurface(…, tint = GlassDefaults.paneTintOnPhoto())` (R39 · FY-67) |
| un modale che porta il colore della cosa da cui nasce | `GlassDefaults.tintedModalTint(colour)` (o `panelTint(colour)`) |
| un tono mio su una lastra, che resti com'è col materiale nuovo | `GlassDefaults.barTint().copy(overlay = colore)` (o una `GlassTint` a tre argomenti): un colore cambiato si dipinge com'è. Sezione «Due materiali», «Le tinte» |
| il vetro di prima su una schermata, o su tutta l'app | `CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Classic) { … }` attorno ad essa (o alla radice) |
| sapere quale vetro c'è in scena e perché | `FluidGlassDiagnostics.liveSurfaces` e `liveModelChoices`, con `enabled` acceso |
| sapere se il dispositivo compila gli shader del vetro | `FluidGlassDiagnostics.shaderVerdicts`, `compileAllShaders()`; logcat `-s FluidGlass` |
| vedere i ripieghi di Android 12 e 11 su un dispositivo nuovo | `FluidGlassDiagnostics.simulateApiLevel(context, 32 \| 30)`, solo in una build di debug |
| un tasto o un cursore su un pannello di vetro | niente: dalla 2.13.0 il vetro dentro un altro vetro ne campiona il materiale da solo |
| un pannello disegnato con **un altro motore** che deve ospitare vetro dell'engine | `glassMaterialSource(state)` sul nodo che porta solo il materiale + `glassContainer(state)` sul contenuto |
| un contenuto che **non è figlio** del vetro su cui sta (finestra che si trasforma) | `exports = state` sulla superficie, `glassContainer(state)` sul contenuto |
| dire all'engine da che parte sta l'app (chiaro/scuro) quando la palette mente | `LocalFluidSurfaceSide` (`FluidTheme` lo fornisce già) |
| sapere se la risposta del vetro è «intera» ora | `currentGlassQuality()` |
| un pannello sopra uno sfondo che si muove, troppo caro | `resampleIntervalMillis`, `frozen`, `heldWhileMoving` (sezione «Il costo») |
| vetro su ogni riga di una lista | **non così**: un `FluidListGroup` è un nodo, non dodici |
| un'ombra sotto il vetro | **non così** `Modifier.shadow`: trapela dentro la sagoma. Il vetro disegna la propria; `glassShadow` (interna) per un antenato che ritaglia |
| una goccia (pomello, pillola) con `GlassRole.Interactive` | **non così**: la goccia ha il suo vetro (`glassDrop` in `glass/interaction/GlassDrop.kt`, col materiale nuovo il profilo `GlassDropProfile`), vedi [vetro-backdrop.md](vetro-backdrop.md) |
| vedere le strade del vetro una accanto all'altra | la pagina «Parità» della galleria (`--es gallery.page parity`) |
| scalare un nodo di vetro per farlo «rimbalzare» | **non così**: il layer scalato rifrange ciò che non c'è più. La trasformazione sta nel `layerBlock` di `glassSurface` |

## Due materiali: `Liquid` e `Classic` (4.0)

**`Liquid`** è il materiale nuovo, del progetto che porta l'engine verso il Liquid Glass di iOS 27: corpo, luce e
ombra escono da un campo di distanza della sagoma, con shader dell'engine (`ui/glass/field/`). **`Classic`** è il
vetro della 3.x, la lente di Kyant con la pellicola dipinta, l'anello speculare e un'ombra: quello che il resto di
questa scheda descrive con i suoi numeri. Sono due perché il materiale nuovo non può esistere ovunque (chiede AGSL,
cioè Android 13, e un compilatore che accetti le sue sorgenti), e dove non può il vetro deve essere quello di prima
**com'era**, non una copia impoverita del nuovo. Il codice di `Classic` è rimasto dov'era, dietro un `if` in
`glassSurface`, e le sue immagini di riferimento del banco (`golden/classic`) sono rimaste identiche al pixel dopo
l'innesto del materiale nuovo.

**Cosa non cambia nel codice, e cosa sì.** Nessuna firma sparisce e le chiamate esistenti compilano senza modifiche:
`glassSurface`, `glassControlSurface`, `GlassOptics`, `GlassDefaults` e `GlassRole` si chiamano come prima. Si aggiungono
soltanto parametri in coda con un valore di serie (`GlassTint.mode`, con un secondo campo interno, `modeOverlay`;
`drawBackdrop(onDrawLight, underlay)`; `FluidBarAction(tint)`; `FluidTabItem.filledIcon`) e tipi e letture nuovi
(`FluidGlassModel`, `LocalFluidGlassModel`, `GlassTintMode`, `FluidGlassDiagnostics`, `FluidIcons`, `FluidIcon`,
`LocalFluidIconSize`, `FluidMetrics`). La compatibilità binaria non è provata: l'engine si integra come sorgente.
`GlassTint` è una `data class`: `copy` e le sue prime tre componenti restano come prima, ma `equals` e `hashCode` vedono
ora anche il modo, quindi due tinte uguali nella 3.x con modi diversi non lo sono più. Cambia, da Android 13, quello che
si vede.

### Chi sceglie, e come

`LocalFluidGlassModel` dice quale materiale chiede un sottoalbero; di serie `Liquid`. È una **richiesta**: `Classic`
si ottiene sempre, `Liquid` solo dove può esistere. Per ogni superficie decide una funzione pura,
`resolveFluidGlassModel`, con sei domande in quest'ordine; la prima che risponde «no» lascia il vetro di prima.

1. **Il sottoalbero chiede `Liquid`.**
2. **Il dispositivo ha AGSL** (Android 13, livello 33; il livello simulato di una build di debug conta, vedi «La
   diagnostica»).
3. **La superficie non è la fascia in alto** (`GlassFalloff.FadeDown`). La fascia delle schermate dell'engine non è più
   un vetro sotto il materiale nuovo: lì la sostituisce il bordo dello scorrimento (`FluidScrollEdge`, [schermata.md](schermata.md)),
   che non è una lastra. Resta la fascia, e quindi `Classic`, dove il bordo non c'è (sotto Android 13, con `Classic`, con un
   compilatore che rifiuta la striscia) e per un `glassSurface(falloff = FadeDown)` scritto a mano da un'app.
4. **La forma è una che il campo sa rendere**: `RectangleShape` o una forma ad angoli tondi (`RoundedCornerShape`,
   `AbsoluteRoundedCornerShape`, `CircleShape`, le `ContinuousCornerShape` dell'engine, capsula compresa). Il
   materiale nuovo ritaglia la sagoma con lo shader, e una sagoma che lo shader non conosce uscirebbe col contorno
   sbagliato: una `CutCornerShape`, che pure è una `CornerBasedShape`, usciva con gli angoli tondi, e resta `Classic`
   come ogni sottoclasse di `CornerBasedShape` scritta da un'app. Su un contorno generico il vetro di prima spegne la
   lente e tiene il resto, che è il ripiego onesto. **La taglia non conta più** (dalla 4.0, F1B.1): Compose riduce due
   raggi sullo stesso fianco solo quando superano insieme il lato corto, quindi un angolo può scendere oltre mezzo
   lato (`RoundedCornerShape(topStart = 80.dp, …)` su un lato corto di 100, il fumetto di chat `22/22/22/6` alto 40
   dp), e il campo lo rende col suo ramo largo, col contorno di Compose al pixel. Quelle forme sono `Liquid` a ogni
   taglia e non cambiano vetro quando crescono: in una chat c'è un vetro solo. (Fino alla prima stesura della 4.0
   restavano `Classic` a quella taglia, e si misuravano al layout con `GlassFieldFit`, che oggi per ogni forma che il
   campo sa rendere non misura niente.)
5. **L'ottica ha uno spessore**: lente, bordo oppure ombra. Un'ottica senza nessuno dei tre è un velo che sfoca appena
   e scurisce, cioè lo **scrim di un modale**, e il materiale nuovo gli darebbe la smerigliatura e l'ombreggiatura di
   una lastra grande quanto lo schermo.
6. **Il compilatore del dispositivo accetta il corpo e la luce della lastra** (`GlassBody1ShaderString` e
   `GlassLight1ShaderString`). Si chiede per ultima perché è l'unica domanda che compila: una superficie che resta
   `Classic` per un'altra ragione non deve far compilare i programmi nuovi. Se ne cade uno solo, la superficie resta
   `Classic` per intero: mai un corpo nuovo con il bordo di prima.

La risposta si ricorda insieme alla forma, alla caduta, all'ottica e al modello chiesto: una superficie sceglie quando
entra in composizione, e di nuovo solo se uno di questi cambia, mai a ogni fotogramma. `glassSurface`,
`glassControlSurface` e l'ombra staccata della barra flottante chiedono la stessa cosa nello stesso modo: è così che
un tasto sa se il bagliore del dito passa dalla luce del materiale nuovo o resta quello di prima. Perché una superficie
ha preso un materiale si legge nella diagnostica (sotto).

### Cosa passa oggi dal materiale nuovo, e cosa resta il vetro di prima

| superfici | materiale | perché |
|---|---|---|
| tasti di vetro e chip (`glassControlSurface`), capsula flottante, campo di ricerca, pannello della tab bar, rail, `FluidSidebar`, foglio, `FluidDrawer`, notifica, suggerimenti, fast scroller, le superfici di `engine-ai-ui` | `Liquid` | passano da `glassSurface` o `glassControlSurface`, con forme dell'engine |
| card e gruppi lista con `glass = true` (ruolo `Content`) | `Liquid`, senza ombra | lo stesso: il vetro sul contenuto resta disponibile, e dove un'app lo chiede è il materiale nuovo |
| la barra in alto di `FluidScreen`, della barra che si comprime, della barra ancorata e di `FluidPageChrome` | nessuno: il bordo dello scorrimento | sotto `Liquid` il contenuto si scioglie nel colore del fondo, senza lastra (`FluidScrollEdge`, [schermata.md](schermata.md)) |
| la fascia in alto, dove il bordo non c'è (sotto Android 13, con `Classic`, striscia rifiutata) e un `glassSurface(falloff = FadeDown)` scritto da un'app | `Classic` | `FadeDown`, domanda 3 |
| lo scrim dei modali | `Classic` | un velo senza spessore, domanda 5 |
| popover, menu che nascono da un tasto, menu contestuale, finestra che si espande, barra fra le pagine **in viaggio**, ogni `fluidPhysicsSurface` | `Liquid` al livello `Full`, fermi e in viaggio | Fluid-physics sceglie con `resolvePhysicsGlass` (le stesse domande, più il livello: a `Balanced` e `Lite` resta il vetro di prima). Corpo, luce e ombra sono quelli di `glassSurface`, con la luce e l'ombra nel corpo |
| la pillola della tab bar e la riga nascosta che campiona da premuta | `Liquid` | il vetro della barra un po' più scuro, `GlassPuckProfile`, derivato dal profilo di serie |
| la goccia: pomelli di cursore e interruttore, pillola del segmentato, indicatore del rail, lente dell'indice, goccia delle voci dei menu | `Liquid` | `glassDrop` con `GlassDropProfile`, derivato dal profilo di serie: faccia piena a riposo con l'ombra dei tasti, senza filo né riflesso (arrivano con la pressione), lente limpida sotto il dito |
| il vetro dipinto: `fluidStaticGlassSurface`, il foglio e l'avviso di piattaforma (fuori da un `FluidGlassModalHost`) | `Liquid`: dipinto dalla ricetta | sceglie con `paintedGlassTakesLiquid`, le stesse domande di `resolveFluidGlassModel` senza la forma; con `Classic`, sotto Android 13 o con le sorgenti rifiutate è il dipinto della 3.x per intero (sotto, «Il vetro dipinto») |
| l'orologio (`engine-wear`) | `Classic` | `FluidWearTheme` lo chiede: il materiale nuovo sull'orologio è un incarico a parte |
| tutto, sotto Android 13 o dove il compilatore rifiuta | `Classic` | domande 2 e 6 |

**Un materiale, fermo e in viaggio.** Fino alla 4.0 la barra ancorata delle pagine e i menu che nascono da un tasto
cambiavano materiale a vista fra riposo e viaggio, e la pillola, la goccia e i pomelli erano un altro vetro sopra barre
nuove. Oggi tutte le strade passano dalla stessa ricetta (`glassRecipe`), e un test le confronta sugli ingressi:
`GlassRecipeParityTest` (una superficie fisica ferma riceve gli stessi numeri della `glassSurface` della stessa
forma; i profili della pillola, della goccia e del dipinto seguono quello di serie; nessuna strada prende il materiale
nuovo sotto Android 13 o con `Classic`). La pagina «Parità» della galleria le mette una accanto all'altra sullo stesso
fondo, per guardarle sul dispositivo.

**Che cosa non è ancora del materiale nuovo.** La sfocatura «gommosa» che la tab bar fa mentre si ripiega
(`Modifier.gooey`, `FluidGooey.kt`) resta quella di prima: è un effetto sul pannello della barra, non una strada del
materiale, e passa al materiale nuovo con la tab bar che si riduce a un tasto, in una fase successiva del progetto.

### Un'app che aggiorna senza toccare il codice

**L'aspetto delle lastre di serie.** Da Android 13 ogni lastra della prima riga della tabella cambia aspetto, verso il
Liquid Glass di Apple, con le scelte fatte da Alessio sulle tavole di confronto (11 novembre 2026: bordo e velo di
iOS 27, ombra e smerigliatura di iOS 26, sul tema scuro riflesso e filo chiaro). Sul lato chiaro: un **filo scuro**
sottile e di spessore assoluto su tutto il perimetro (più leggero in alto e in basso); subito dentro, in alto e in
basso, una **riga chiara** con un alone che rientra nel corpo; un **velo** quasi bianco che si ispessisce dove lo
sfondo gli somiglia (su una pagina chiara il corpo sta appena sopra la pagina, su bianco puro appena sotto, su un
colore saturo lascia passare circa metà); un'**ombreggiatura** che scurisce il corpo verso i bordi; un'**ombra larga e
morbida**, una sola componente scostata in basso (raggio 34 dp, come sotto una capsula di iOS 26); e una
**smerigliatura** di 4,5 dp, quella di iOS 26, per cui dietro una barra le parole restano macchie che si riconoscono
come forme. Su una pagina chiara un tasto non stacca per il colore del corpo (nemmeno quello di Apple lo fa): stacca
per filo, riflesso e ombra. Sul lato scuro: un **filo chiaro** su tutto il perimetro, pieno in alto e in basso e un
poco più tenue sui fianchi, con un riflesso più forte che sul chiaro; un **velo** grigio che sui tasti e sulle capsule
è chiaro (il corpo sta a 67 su una pagina `#0D0D0F`) e sulle superfici grandi, che portano testo, è più profondo
(fogli, card, pannelli e menu a 34: il testo secondario dell'engine vi si legge a 6,9:1, e a 6,3:1 sopra il fondo un poco più chiaro che un foglio ha sul tablet); e un'ombra più forte, che si
vede solo sopra qualcosa di chiaro. La lente c'è ancora, nella fascia del bordo: con la smerigliatura di iOS 26 si
vede di più che sotto quella di iOS 27. I numeri di serie, con la fonte di ciascuno (una misura di iOS 27 o 26 dove
c'è, «a occhio» con la data dove non c'è), stanno nel profilo, `GlassLiquidProfile.kt` (`GlassLiquidProfile.Shipped`),
e solo lì; le alternative delle tavole restano nel profilo come varianti, raggiungibili dalle manopole di una build di
debug (sotto, «La diagnostica»).

**Le ottiche scritte a mano.** In `Liquid` smerigliatura, lente, bordo e ombra li decide il profilo e non il ruolo: è
ciò che fa sembrare tasto, capsula, menu e pannello lo stesso vetro in quattro spessori. Una `GlassOptics` passata a
`glassSurface` vale allora come **attenuatore**. Per ogni campo che si legge c'è una soglia, il valore più basso che
quel campo ha fra le ottiche di serie: `blurScale` 0,8, `refractionHeight` 7 dp, `refractionAmount` 9 dp,
`highlightAlpha` 0,45, `shadowAlpha` 0,36. Dalla soglia in su il materiale è quello del profilo, sotto ne resta la
stessa frazione, a zero niente. Quindi:

- **chiedere meno della soglia dà meno**: un'ottica con `shadowAlpha = 0` non ha ombra, una con la lente a zero non
  piega, una con `blurScale` a metà soglia ha metà smerigliatura. La regola esiste per questo: chi aveva spento
  qualcosa deve continuare a non averlo. Vale la soglia, non il ruolo: un'ottica di barra con `blurScale` 2 invece di
  5 è ancora sopra 0,8, e ha la smerigliatura piena;
- **chiedere più sfocatura del ruolo dà di più**, ed è l'unica eccezione agli attenuatori: un `blurScale` oltre quello
  di serie del ruolo (il più alto fra le ottiche di serie che l'engine usa con quel ruolo: `Bar` 5, `Modal` 3,5,
  `Floating` e `Content` 1,8, `Interactive` 1,4) fa crescere la smerigliatura del profilo nella stessa proporzione,
  fino a tre volte. Fino alla R38 un pannello `Modal` che chiedeva `blurScale = 7` per nascondere una copertina aveva
  due volte la smerigliatura di un pannello di serie (9 dp prima della regola della taglia, 13,5 dp a pannello pieno).
  Dalla R39 (FY-82, sotto «Menu e fogli più smerigliati») i `Modal` hanno di serie 2,6 volte la smerigliatura del
  profilo (da 96 dp di lato corto in su), e vale la più alta fra le due: lo stesso pannello prende quella dei modali
  (circa 12 dp a 96 dp, 17,55 dp a pannello pieno), e il pannello del lettore di Fluidify esce a circa 15 dp contro i 17,5 della 3.x
  e gli 11,5 della R38 (sotto, «I limiti dichiarati oggi»). Le altre voci dell'ottica non
  crescono: lente, bordo e ombra restano quelli del profilo;
- `vibrancy` non è un attenuatore: 1 resta «nessun filtro», 1,6 (quella di ogni ruolo) dà la saturazione del profilo,
  di più dà di più. `dispersion`, `pressedDepthBoost`, `edgeFloor`, `backdropResolution` (con un pavimento: la
  cattura non scende sotto il 40% della risoluzione) e `sizeResponse` valgono come prima;
- **non si leggono** `depthEffect` (la cupola dipende dalla taglia), `highlightWidth` e `highlightAngle` (il filo è del
  profilo), `shadowRadius` e l'ombra interna. E non si legge il raggio del fondale (`rememberGlassBackdrop(blurRadius)`,
  `DefaultGlassBlurRadius`): la smerigliatura è del profilo.

**Le tinte: tre modi.** `GlassTint` ha un campo in più, in coda, `mode` (`GlassTintMode`), che dice al materiale nuovo
cosa vuol dire `overlay`. Il vetro di prima non lo legge: lì `overlay` è sempre la pellicola dipinta sopra la lente.

- **`Fixed`**: la pellicola dipinta com'è, **al posto** del velo del materiale. È il comportamento di sempre ed è il
  default del costruttore, quindi ogni tinta scritta a mano a tre argomenti. Sono `Fixed` anche le pellicole che sono
  pellicole per mestiere (`darkBarTint`, `lightBarTint` e le loro sorelle sopra una foto, `selectionTint`) e la
  pellicola d'accento del tasto selezionato.
- **`Neutral`**: il velo lo decide il materiale, e `overlay` serve solo al vetro di prima. Sono così le tinte di
  famiglia di `GlassDefaults`: `barTint`, `floatingTint`, `controlTint`, `contentTint`, `stackedContentTint`,
  `modalTint`, e `panelTint` senza colore.
- **`Colored`**: una tinta alla Apple. `overlay` colora il vetro **sopra** il suo velo, e la sua luminosità segue ciò
  che il vetro ha dietro (su nero scende al 58% del suo valore, su bianco resta piena). È così `tintedModalTint`, e
  quindi `panelTint` con un colore.

**La regola che conta per un'app: una tinta a cui l'app ha dato un colore resta dipinta com'è.** `Neutral` vale solo
per la pellicola con cui la tinta è nata. Un'app che dà un tono a una lastra lo fa quasi sempre così:
`GlassDefaults.barTint().copy(overlay = unColore)`. Se `Neutral` sopravvivesse a quella `copy`, il materiale nuovo
quel colore non lo dipingerebbe, e l'app cambierebbe aspetto senza aver toccato una riga. Quindi la tinta ricorda la
pellicola per cui è stata detta neutra (un campo interno, che `copy` porta con sé), e se `overlay` non è più quella si
legge `Fixed`: il colore dell'app, dipinto com'è, come prima. Non conta l'ordine delle chiamate né chi le fa, conta
solo se il colore è ancora quello; cambiare `fallback` o `hairline` non tocca il modo. Chi vuole davvero un'altra
pellicola per il vetro di prima e il velo per il nuovo costruisce la tinta per intero dicendo il modo:
`GlassTint(overlay, fallback, hairline, GlassTintMode.Neutral)`. Il modo con cui il vetro si disegna davvero lo dà
`glassTintLiquidMode`, pura.

**Il contrasto di sistema.** Sopra lo standard (contrasto medio o alto, Android 14+) `forContrast` rende la pellicola
più densa come ha sempre fatto **e** la mette in `Fixed`, qualunque fosse il suo modo: il materiale nuovo dipinge allora
la pellicola densa di prima al posto del velo. Il velo `Neutral` è tarato per lasciar passare lo sfondo, e una tinta
`Colored` scurisce col fondo: chi chiede più contrasto non vuole né l'una né l'altra cosa. Misurato sul banco: col
contrasto alzato il testo sul vetro nuovo si legge quanto su quello di prima al centro della lastra, fino al 5% in meno
sul bordo di un'icona, dove il corpo si ombreggia. **A contrasto standard no**: vedi «I limiti dichiarati».

**Tenere il vetro di prima.** Una riga, attorno a una schermata o alla radice dell'app, ovunque stia sopra il vetro:

```kotlin
CompositionLocalProvider(LocalFluidGlassModel provides FluidGlassModel.Classic) {
  // la schermata, o l'app: il vetro qui dentro è quello della 3.x
}
```

Ha senso per una schermata che conta su ottiche che chiedono più del ruolo, o che sta quasi sempre sopra fondi del tono
opposto al tema (copertine scure in un'app chiara) e ha pannelli grandi con testo, che dall'adattività non guadagnano (la sezione «Il vetro che si adatta»
dice chi si adatta); per una pagina che mette i due vetri a
confronto; per un modulo che non è ancora passato al materiale nuovo, come l'orologio. Non serve «per sicurezza»: dove
il materiale nuovo non può esistere l'engine torna al vetro di prima da solo. Vale per le superfici sotto quel punto,
che rifanno la scelta se il valore cambia.

### Com'è fatto

Quanto basta a usarlo e a non romperlo; ogni passo, con i suoi numeri e le sue fonti, è nel KDoc dei file di
`ui/glass/field/`.

**Il corpo** è ciò che il vetro fa allo sfondo, ed è **una catena sola** sulla cattura, in un layer solo: saturazione →
sfocatura → mescola fra nitido e sfocato → lo shader del corpo. Lo shader piega lo sfondo nella fascia del bordo (la
lente, con la cupola sui piccoli e una frangia cromatica a tre campioni dove l'ottica la chiede), ci posa il **velo**,
la tinta e l'ombreggiatura, e ritaglia la sagoma con la propria copertura. Il velo si ispessisce per pixel dove lo
sfondo gli somiglia, misurando la somiglianza sul canale in cui distano di più: è ciò che dà insieme un corpo appena
grigio su bianco e un velo che lascia passare metà di un colore saturo, cosa che un velo costante non sa fare.
`intensity` qui è la comparsa del materiale: scala lente, velo, tinta, ombreggiatura, luce e ombra, e porta la mescola
dal nitido allo smerigliato **senza toccare il raggio di sfocatura**. È il punto: il raggio decide il margine della
cattura, e un margine che cambia rifà la cattura a ogni fotogramma. Il margine si calcola una volta, a qualità piena,
come sfocatura meno fascia della lente, e resta fermo mentre intensità, qualità e pressione si muovono. La qualità
adattiva fa ciò che faceva: scala lente, luce e ombra, porta la sfocatura fra il 45% e il pieno, spegne la frangia
sotto 0,75 e cattura a metà risoluzione sotto 0,7; il velo mai.

**La luce** è il filo, la riga chiara con il suo alone, e il bagliore del dito. Non legge lo sfondo, e si disegna sopra
il corpo e sotto il contenuto in **due disegni dello stesso programma**: prima la luce che **somma** (`Plus`: riga,
alone, bagliore), poi il filo che **copre** (`SrcOver`). Due modi perché le misure di Apple sono quelle di una luce che
si somma (un riflesso composto in `SrcOver` chiedeva una forza diversa per ogni fondo) e un filo scuro deve coprire; e
quell'ordine perché il bagliore schiarisca il corpo e il filo resti pulito sopra, invece di assottigliarsi sotto il
dito. Sul lato scuro di serie il filo non c'è, e il disegno è uno. La luce passa da un parametro di `drawBackdrop` nato
per lei, `onDrawLight`, che sta **fuori** dal materiale esportato: il vetro annidato campiona il corpo del pannello, mai
il suo bordo né il suo bagliore, e un bagliore che cambia a ogni fotogramma non fa ricatturare chi sta dentro. Non è un
layer in cache: si ridisegna a ogni fotogramma in cui la superficie si ridisegna, ed è un `drawRect` con uno shader
che non legge texture (sul prototipo di S1, 0,1 ms per tre elementi). Lo shader è un'istanza sola per processo, quindi
i suoi uniform si impostano a ogni disegno, subito prima di disegnare.

**L'ombra** sono due maschere sfumate dal contorno della forma ferma, contatto (stretta) e ambiente (larga, scostata in
basso), registrate **in sola alfa** in un layer solo; colore e forza li applica il layer quando si posa. Così cambiarli
(un'intensità che sale, il lato del tema che gira, e più avanti l'adattività) non rifà le maschere, che sono sfocate
sulla CPU e ricaricate sulla GPU a ogni nuova registrazione. Il nodo dell'ombra sta **sotto il layer del tasto**:
`drawBackdrop` ha un secondo parametro nuovo, `underlay`, che posa dei modificatori dentro la trasformazione di
`layerBlock` e fuori dal ritaglio, dove stavano già l'ombra e l'anello di sempre. Senza, un tasto che cresce sotto il
dito lascerebbe la propria ombra dov'era. Un'ottica senza ombra (`Bar`, `Content`) non monta il nodo.

**Il campo e l'angolo.** Maschera, lente, filo, riflessi e contorno dell'ombra escono da una funzione sola, il campo di
distanza della sagoma: corpo e luce sono due programmi che devono vedere la stessa sagoma, e la vedono perché
includono lo stesso testo. Il campo conosce l'**angolo continuo** dell'engine: sui pannelli grandi una superellisse
adattata alla costruzione di `ContinuousCornerShape` si scosta dalla sua curva al più dello 0,44% del raggio, dove un
arco di cerchio arrivava all'1,25%. Le forme piccole (lato lungo sotto i 256 pixel dello schermo) l'engine le disegna
già come rettangoli arrotondati al raggio equivalente, e il campo fa lo stesso; una capsula è un semicerchio esatto. Il
ritaglio hardware resta un rettangolo arrotondato, perché un ritaglio su un path generico farebbe mascherare il nodo
fuori schermo a ogni fotogramma, e per le lastre raccordate sta al **98%** del raggio nominale: il raccordo esce di
poco dal cerchio attorno alla diagonale, e un ritaglio al raggio pieno taglierebbe lì il filo, che è largo due o tre
pixel. `RoundedCornerShape` e `AbsoluteRoundedCornerShape` prendono i loro quattro raggi come angoli circolari, **con
la riduzione di Compose** (le coppie sullo stesso fianco, contro il lato corto) e quella di Skia (tutti insieme, se due
raggi accanto superano un lato); le `ContinuousCornerShape` grandi la riduzione di Compose e poi il limite a mezzo lato
dell'emettitore. Il campo rende esattamente quel contorno quando ogni angolo sta entro mezzo lato corto
(`GlassSlabGeometry.fits`, provato contro `Shape.createOutline` in `GlassFieldOutlineTest`), e dalla 4.0 (F1B.1) anche
quando un angolo supera mezzo lato corto perché quello accanto gli lascia il posto: lì il nucleo prende un ramo largo,
sempre col contorno di Compose. Una `CutCornerShape` e ogni forma che non è ad angoli tondi restano `Classic` (fino al
ritocco del profilo una `CutCornerShape` usciva con gli angoli tondi).

**La ricetta e il profilo.** Tutti i numeri che una lastra riceve li calcola una funzione pura, `glassRecipe`, da ruolo,
ottica, taglia, lato del tema, intensità, profondità, qualità e pressione. I numeri **di gusto** (spessore e colore del
filo, forza del riflesso, velo, ombra, smerigliatura, lente, quanto crescono i grandi) non stanno né negli shader né
nella ricetta: stanno nel profilo, `GlassLiquidProfile`, ognuno con la sua fonte. Il profilo tiene anche il catalogo
delle varianti che vanno in tavola (iOS 27, iOS 26, «oggi»): sono numeri, non altri shader. Le scene del banco, le
misure contro Apple, le tavole di gusto e le immagini di riferimento escono dalla ricetta, non da numeri ricopiati, e un
test confronta uniform per uniform ciò che l'innesto passa agli shader con ciò che le scene scrivono: ciò che si sceglie
su una tavola è ciò che l'engine disegnerà.

**La taglia.** Una lastra grande smerigliata come una piccola sembra una piccola ingrandita. La regola della taglia
dell'engine (lo stesso guadagno di prima: zero fino a 64 dp di lato corto, pieno da 320 dp, per `sizeResponse`
dell'ottica) fa crescere **smerigliatura e ombra**: di serie, a guadagno pieno, la sfocatura di una volta e mezza (da
4,5 a 6,75 dp), i raggi dell'ombra per 1,3 e le sue alfa per 1,2: l'ombra di serie è già larga, e un pannello deve
sembrare più in alto di una barra, non portare un alone enorme. **Il filo no**: lo spessore del filo e il rientro del
riflesso sono assoluti, gli stessi su un tasto, una capsula, un menu e un pannello, perché è così in iOS e perché un
filo che cresce diventa una fascia. La lente è una frazione del lato corto con un tetto (su un pannello è un bordo, non
mezzo pannello), e la cupola sparisce sopra i 120 dp: un pannello non è una goccia. Due regole in più, ai due estremi:

- **sul tema scuro il velo si fa più profondo con la taglia**: da 48 a 96 dp di lato corto passa, senza scatti, da
  quello dei tasti a quello dei grandi, alla stessa trasparenza. Una capsula (56 dp) ne prende il 7%, una tab bar
  (62 dp) il 20%, una notifica a una riga circa metà, una card da 96 dp in su tutto. Il motivo è il testo: col velo
  chiaro dei tasti un foglio scuro diventava un grigio medio, e il testo secondario dell'engine scendeva a 3,8:1 (sul
  tablet); col velo dei grandi torna sopra 6:1, come sul vetro di prima. Sul tema chiaro il velo non cambia;
- **i piccolissimi** (lato corto sotto 44 dp: un indicatore da 26 dp, un pallino) hanno l'ombra in scala col lato e
  un riflesso più tenue e meno profondo (a 26 dp il 51% della forza, rientro 4,2 dp invece di 7): senza, il riflesso
  pensato per un tasto faceva dentro il filo un anello chiaro vistoso e l'ombra era più grande dell'oggetto. Il filo
  resta quello di tutti.

**Menu e fogli più smerigliati** (R39 · FY-82, decisione D-1 = A). Con la smerigliatura di iOS 26 (4,5 dp,
6,75 a pannello pieno) dietro un menu o un foglio a livello Medio le parole della lista sotto si leggevano ancora:
due testi uno sopra l'altro. Dalla R39 i pannelli `Modal` grandi del materiale nuovo (menu, menu morph a riposo,
fogli, notifiche, popover, cassetto, pannelli dell'app con ruolo `Modal`) hanno **2,6 volte** la smerigliatura del
profilo: circa 12 dp a 96 dp di lato corto, 17,55 dp da 320 dp in su. La smerigliatura in più segue il **peso dei
grandi**, lo stesso del velo scuro dei grandi: piena da 96 dp di lato corto, nulla sotto i 48 dp, e in mezzo sale con
un passo morbido. Così un tasto o una pillola col ruolo `Modal` restano com'erano, e il menu che nasce da un tasto
parte dalla smerigliatura del tasto e arriva a quella del pannello: nel viaggio il peso è quello guidato nel tempo da
Fluid-physics (`largeVeil`, lo stesso del velo), non la mescola delle ottiche, quindi il primo fotogramma è il tasto
fermo e l'ultimo il pannello fermo, senza scatti. Il margine della cattura segue il raggio, come sempre (nel viaggio
quello del caso peggiore): a densità 1 sale da 6 a 17 px per lato, ed è il costo di questa scelta (`vetro.bilancio`:
un popover a tutta finestra da 15172 a 15759 KiB, il menu dal tasto in viaggio da 4404 a 5679 KiB; il numero delle
catture non cresce). La **risoluzione** della cattura no: resta quella del ruolo, decisa in composizione (una
sfocatura più larga ne chiederebbe meno: dalla parte sicura). Non cambiano `Bar`, `Content`, `Floating` (la pillola
Home in basso resta com'è, come previsto), `Interactive` (i tasti) né lo **scrim** dei modali, che deve
restare appena sfocato: la smerigliatura in più segue anche `sizeResponse`, e lo scrim ha zero. Chi chiede di più con
un'ottica scritta a mano prende il più alto fra ciò che chiede e i 2,6 dei modali; chi chiede meno (attenuatore) ne ha
di meno, come prima. È **un solo valore**: `GlassLiquidProfile.modalFrost` (di serie `GlassLiquidModalFrost` = 2,6;
1 spegne tutto e torna al vetro della R38, e il profilo `BeforeChoices` lo tiene a 1), con la manopola `modalfrost`
(1..6) nella build di debug. La diagnosi in Robolectric col vetro vero (`R39FY82GlassLegibilityTest`, uscite in
`sample/build/reports/r39-fy82/`):
- **il campione di pagina è al suo posto**: su una scacchiera il punto a metà del gradino cade entro 0,6 px dal bordo
  vero (in orizzontale si fa la media dei due versi del bordo, perché il tono sposta il punto di metà verso il nero) e
  segue al pixel uno scorrimento di 24 dp;
- **la sfocatura arriva a quella dichiarata**: sigma misurata 7,1–7,3 px contro 7,41 (menu), 4,7 contro 5,70 (pillola),
  7,0 contro 8,29 (foglio), cioè l'83–98%;
- **pesava il raggio piccolo**: del dettaglio delle lettere del testo nudo passava lo 0,8% (menu), l'1,1% (pillola) e lo
  0,6% (foglio); senza sfocatura il 40–53%, senza pellicola l'1,2–2,6%. La pellicola dimezza, la sfocatura fa il resto;
- **dopo (D-1 = A)**: sigma 18,5 px nel menu (misurata 18,4–18,8) e 20,8 nel foglio (misurata 16,3–17,5, l'80%). Con
  le righe mediate a 4 dp, che tolgono il gradino degli 8 bit della luma sfocata (vedi la prova), passa lo 0,24% delle
  lettere nel menu (era lo 0,87%) e lo 0,18% nel foglio (era lo 0,54%): quanto lascia una sfocatura gaussiana ideale
  dello stesso raggio, cioè niente da leggere. La pillola resta all'1,11%, come prima. La soglia della prova è lo 0,35%.

**Il vetro annidato** (un tasto dentro una notifica, un'azione su un foglio, un `glassSurface` che un'app mette dentro
un altro) campiona il materiale del pannello che lo contiene, che ha già il suo velo: posarne un secondo pieno
copriva metà di quel materiale, e sul tema scuro il tasto usciva una toppa grigia sopra una notifica tinta, o una
toppa più chiara su un foglio scuro (sessione sul tablet S1-ter). Quindi una lastra annidata ha **il velo a un terzo
sul tema scuro** (×0,35: sul banco il tasto nella notifica verde passa da luma 85 a 64 sopra un pannello a 54, e
prende il verde; nel foglio scuro da 76 a 48 sopra un foglio a 34) e **l'ombra a metà** sui due temi (un tasto sta un
gradino sopra il pannello, non sopra la pagina: piena, sopra un foglio chiaro, era una nuvola grigia). Sul tema chiaro
il velo resta: lì il vetro su vetro era già pulito. Filo, riflesso, lente, smerigliatura, una pellicola dipinta com'è e
la tinta di Apple non cambiano. **Annidato lo dice il nodo**, non un parametro: è la stessa domanda con cui il vetro su
vetro (2.13.0) trova il pannello fra gli antenati, quindi vale da sola anche per i pannelli di un'app. Lo dice anche
il **fondo** (4.0.0, F1A.13): una lastra che campiona il materiale pubblicato con `exports` da un pannello `Liquid` sta
su quel pannello anche se non ne è figlia, cioè lo schema di `exports` con i controlli in un nodo fratello del
pannello e `rememberCombinedGlassBackdrop(pagina, materiale)`. Un vetro **accanto** a un altro (due tasti di una
barra, la capsula sopra la pagina) resta una lastra sulla pagina, come una superficie con `nestInContainer = false`;
le azioni della barra in alto campionano ciò che la barra pubblica (il contenuto già sciolto del bordo dello scorrimento,
o il materiale della fascia di prima, che non pubblica) e restano lastre sulla pagina anche loro. Un pannello **pieno** dell'engine con dentro del vetro (la notifica quando l'host non
ha un fondo, il foglio del modale senza fondo) pubblica il proprio colore come materiale e fa da contenitore: i suoi
tasti sono vetro annidato e ne prendono il colore. Prima campionavano il fondo vuoto, e sul Tab S9 erano un anello
vuoto con la smerigliatura di serie e una toppa grigia con una più larga (sotto, «Da sapere»). Col vetro di prima il
pannello pieno non pubblica niente. I numeri stanno nel profilo (`GlassLiquidNestings`), e la manopola `nested=off`
rimette il vetro annidato di prima per confrontarlo sul tablet.

**Il costo misurato in F1A.** Una lastra `Liquid` ferma tiene 4 nodi e 3 layer (cattura, posa, ombra), e 3 e 2 senza ombra; una di
prima ha 5 nodi e, dei layer, i 2 che la diagnostica legge (cattura e posa). I tre nodi del vetro di prima che stanno
nei file di Kyant (ombra interna, ombra, anello) non si contano ancora, e i loro tre layer si deducono dal codice: il
«5 e 5» del test in Robolectric è quella somma, non una lettura del dispositivo (sul tablet: 4 nodi e 3 layer, 5 e 2,
3 e 2). La risoluzione della cattura si decide sulla smerigliatura del ruolo, prima della regola della
taglia (in composizione, dove la taglia non c'è ancora): con i 4,5 dp di serie ogni ruolo cattura al 73% della
risoluzione (le card, che chiedono metà risoluzione, al 40%), e una lastra grande, che sfoca un poco di più, resta
lì (dalla parte sicura). Una smerigliatura oltre i
10 dp (una variante delle manopole, o un'ottica che chiede più del ruolo) scende fino al 40% e non oltre, perché la
sagoma qui la disegna anche il corpo, dentro la cattura, e al 40% il suo bordo sfumato è già largo tre pixel dello
schermo. Con un `layerBlock` (un tasto che cresce sotto il dito) la cattura resta piena, come prima. Una
pressione cambia un uniform del corpo a ogni fotogramma, e un `RenderEffect` è immutabile: si ricostruisce l'ultimo
anello della catena, mentre il pezzo a monte (saturazione, sfocatura, mescola) resta finché non cambia. Sul tablet
(un Tab S9, sessione S2-pre, profilo di serie) premere un tasto costa **0,7 ms** di GPU in più del vetro di prima
(mediana 3,15 contro 2,45 ms, a pari fotogrammi persi; con la combinazione di prima delle scelte, quella di S1-ter, era
2,92), perché premere rifà la catena del corpo e disegna la luce in due passate: la cattura al 73% spiega solo circa
0,1 ms (3,15 contro 3,03 con la cattura al 40%). Una lista che scorre sotto una barra non peggiora le scadenze (GPU
mediana 2,37–2,47 contro 2,2 ms, fotogrammi oltre la scadenza 17,5–20,0% contro 20,8–29,2% del vetro di prima), e la
cattura al 73% vi pesa circa 0,1 ms (2,43 contro 2,33 con la cattura al 40%). Il costo di una pagina piena di vetro,
e su una GPU più debole o sull'S25, non è misurato.

### Il vetro che si adatta (4.0)

Da Android 13, col materiale `Liquid`, un vetro sa che cosa ha dietro. Non è un'opzione che si accende: è ciò che il vetro
fa, e le app non chiamano niente. Il lavoro si divide in tre: una **sonda** misura lo sfondo, un **filtro** decide da che
parte sta il vetro, e il **materiale** (la ricetta, `glassRecipe`) trasforma la misura in velo, ombra e tinta. Ogni passo
ha i suoi numeri e le sue fonti nel KDoc di `ui/glass/field/` (`GlassProbe.kt`, `GlassProbeScheduler.kt`,
`GlassAdaptiveFilter.kt`) e di `ui/fluid/FluidGlassAdaptive.kt`; qui c'è quanto basta a usarlo e a non romperlo.

**Cosa misura la sonda.** Su una miniatura dello sfondo sotto il vetro (registrata a 64 px e ridotta a blocchi a 16×16, così
il testo che scorre di meno di un pixel non fa tremare la media) calcola la luminanza media (0,2126 R + 0,7152 G + 0,0722 B sui
valori sRGB a 8 bit), la varianza, il colore medio, la copertura (una lettura che copre meno di metà dei pixel non si
consegna) e la **trama**: l'energia dei gradienti fra pixel vicini, che separa il testo da un fondo piatto meglio della
varianza (0 sotto 0,01, 1 sopra 0,06 della sua radice). Legge con un **lettore per finestra** (un `ImageReader`, un
`HardwareRenderer` suo e un filo di lavoro), partendo dopo il disegno della finestra, e una richiesta che serve più vetri
costa come una. **Quando chiede (F7.22, F7.25).** `syncAndDraw` aspetta che il RenderThread finisca ciò che sta facendo:
chiesto subito dopo il disegno aspettava tutto il fotogramma della finestra (sul Tab S9, nel PDF di 3000 pagine, 3–6 ms di
mediana e fino a 9 ms di filo principale fermo, 8–12 volte al secondo). Dalla F7.25 si legge solo col RenderThread libero, e
lo dice un *ping*: una `syncAndDraw` vuota (un `HardwareRenderer` senza superficie e senza nodi, su un filo suo) accodata
dietro il fotogramma della finestra. Ping tornato e nessun disegno nuovo della finestra: si legge fra due fotogrammi. Ping
tornato prima che la finestra disegni il fotogramma dopo: si legge al pre-disegno, e la radice si invalida, così il disegno di
quel fotogramma ha il danno intero e il lettore non ruba niente alla finestra (il rischio di S1-bis). Ping non ancora tornato:
si salta il fotogramma e il vetro tiene la lettura di prima, quattro fotogrammi senza nessuna attesa, poi al più 1 ms di
attesa del ping al pre-disegno, una volta sola per lettura (F7.25c: ripetuta a ogni fotogramma, sul Tab S9 col RenderThread
carico scadeva 5 volte su 6), e dopo **250 ms** si legge comunque. Il tetto è un tempo, non un numero di fotogrammi
(30 a 120 Hz, 15 a 60 Hz): è la scelta di Alessio del 26 novembre 2026 (F7.25d). Col tetto a 125 ms, sul Tab S9 nello
scorrimento più pesante del PDF una lettura su tre ci arrivava e fermava il filo principale 4–13 ms; 250 ms servono a
leggere al tetto più di rado, e in cambio il vetro può girare chiaro/scuro fino a un quarto di secondo dopo il contenuto,
più tardi dei 100–133 ms di Apple. **La lettura di nascita** di un foglio che sale (M1c2, la sonda ferma qui sotto, «Il vetro
di un foglio che sale») ha un tetto corto, **33 ms** (`GlassProbeUrgentCeilingNanos`, `GlassProbeReadGate.hurry`): deve
tornare prima che il foglio si veda, e mentre il foglio sale il RenderThread disegna a ogni fotogramma. Di solito è una
lettura per apertura (finché non ne arriva una, hanno fretta tutte quelle del foglio, al più per l'apertura); se il
RenderThread non è libero entro 33 ms, la lettura ne paga la coda. Le sezioni di traccia `Glass.sonda libera`,
`pre-disegno`, `attesa`, `al tetto` e `alla nascita` dicono da che strada parte una lettura, il contatore `Glass.sonda fotogrammi saltati` quanto ha aspettato; in Robolectric (niente RenderThread)
si legge come prima, subito dopo il disegno (`Glass.sonda come prima`). La sonda sta solo sulle **lastre radice**; un vetro
dentro un altro vetro non misura, e prende il lato da chi lo contiene.

**Quando legge.** Niente eventi, niente letture, e **niente letture per un vetro che non è posato**. Dalla F7.25e (review
R3) la sonda si iscrive alle sorgenti solo quando il suo vetro ha una posizione: un vetro composto e non posato, come la
bolla dello scorrimento rapido a maniglia libera, non sente le revisioni, non chiede letture, non fa nascere il lettore
della finestra e non conta fra i lettori della pagina. Prima ci riprovava a ogni ridisegno della pagina, sempre a vuoto.
Dalla F7.25f vale anche per il disegno del vetro: una superficie non posata non conta fra i lettori dei layer su
richiesta (la pagina di `rememberGlassBackdrop`), quindi non tiene la pagina registrata in un layer. Prima, dove la
bolla nascosta era l'unico vetro, la pagina restava registrata anche a maniglia libera. La regola guarda la posa, non
l'opacità: la goccia della maniglia, posata ma trasparente, resta lettrice, quindi dove lo scorrimento rapido ha il
`backdrop` la pagina resta registrata anche a maniglia nascosta (il costo si paga solo quando la pagina si ridisegna).
Gli eventi sono tre: una **revisione** della sorgente (il layer che il vetro
campiona si è registrato di nuovo, ed è l'unico modo di sapere che sotto un vetro fermo lo sfondo è cambiato), un cambio di
**geometria** (il vetro si è spostato rispetto allo sfondo) e, per le sorgenti che non avvisano (un `CanvasBackdrop`), una
cadenza fissa di 500 ms. Dalla F7.33e c'è un quarto evento, il **fotogramma della finestra** (un cambio dentro lo strato
di un figlio: un video, una foto che finisce di caricarsi; vedi «Un cambio dentro lo strato di un figlio»). Al più una
lettura ogni 120 ms; la sonda tace durante un movimento veloce (sopra 500 dp/s di
spostamento relativo, e per 100 ms dopo) e sotto il livello 0,9 di `FluidGlassQuality`, cioè mentre la pagina corre. Una
lettura fallita raddoppia l'attesa fino a 2 s e si ritenta al più tre volte, poi si aspetta un evento. Dalla 4.0 (F2.3c) lo
stesso tetto vale per **ogni lettura a vuoto** di fila: fallita, saltata, o tornata senza niente da leggere (la miniatura
copre meno di metà dei pixel: un fondale senza sorgenti o che nessuno registra). Dopo la quarta la cadenza fissa delle
sorgenti che non avvisano si ferma, e la sonda riparte solo da un avviso (una revisione, uno spostamento) o da una lettura
vera; sul tablet tre tasti di vetro su un fondale vuoto rileggevano ogni 500 ms per sempre, e una `FluidScreen` ferma
disegnava 17 fotogrammi in 8 s. Una pagina ferma non legge e non cattura: lo prova `GlassProbeQuietTest` sul computer (nessuna richiesta, nessuna cattura, nessuno stato scritto),
e sul tablet, a pagina ferma per otto secondi, la scheda «Materiale» e «Icone» non hanno disegnato un fotogramma.

**Lo scorrimento è un cambio dello sfondo.** Una lista che scorre dentro una sorgente non fa registrare di nuovo il nodo
della sorgente (si sposta il layer del contenuto, e la registrazione lo tiene per riferimento), quindi da sola non
avviserebbe, e un tasto fermo sopra una lista che scorre non girerebbe. La sorgente (`glassBackdropSource`) sente con uno
scorrimento annidato ogni scorrimento che un suo figlio consuma (lista, griglia, pager, colonna con `verticalScroll`, anche
lanciato) e avvisa a ogni passo; il limite di una lettura ogni 120 ms e il silenzio nei movimenti veloci restano quelli
sopra. A pagina ferma non arriva niente. Non sente uno scorrimento fatto dal codice (`scrollToItem`, `animateScrollBy`), che
non passa dallo scorrimento annidato: `FluidScreen` lo dice da sé per la sua lista; per un'altra lista lo dice l'app con
`GlassBackdropState.notifyChanged()` (4.0, G1), per esempio
`LaunchedEffect(listState) { snapshotFlow { listState.firstVisibleItemScrollOffset }.collect { backdrop.notifyChanged() } }`.
Senza, il vetro sopra resta sul lato di prima finché qualcos'altro non fa ridisegnare la pagina.

**Una sorgente dentro un'altra avvisa anche lei** (4.0, F2.3c). Una registrazione tiene per riferimento i layer dei
figli: quando un figlio che è a sua volta una sorgente si registra di nuovo da solo (un palco che cambia colore dentro la
pagina), la registrazione di fuori mostra già il contenuto nuovo ma non lo sapeva. Adesso un layer che si disegna dentro la
registrazione di un altro lo ricorda, e quando avvisa avvisa anche lui. Resta il limite per un figlio che ha un layer suo
ma non è una sorgente (un'animazione dentro un `graphicsLayer`, un video, una `Canvas` che si ridisegna da sola): la
registrazione di fuori non lo sa finché qualcosa non la ridisegna, perché il layer del figlio si ridisegna senza passare
dal nodo che registra la pagina. Fino alla F7.33e lì l'app doveva chiamare `notifyChanged()` sullo stato che ha passato a
`glassBackdropSource`; dalla F7.33e la sonda lo sa dai fotogrammi della finestra («Un cambio dentro lo strato di un
figlio», più sotto), e la chiamata resta valida ma non serve più.

**Lo zoom di un visore è un cambio dello sfondo** (4.0, F7.33). Il pizzico, il doppio tocco e lo spostamento di una foto o
di un video in `FluidFileViewer` cambiano solo lo strato del file (scala e spostamento in un `graphicsLayer`): la sorgente
del visore non si registra di nuovo. Fino a F7.33 la sonda della barra restava sulla lettura di prima dello zoom: sul Tab
S9 (R1-B) la foto di una lettera aveva il nero del visore sopra e sotto, la barra l'aveva letto, e ingrandita la carta
bianca stava sotto la barra mentre la barra restava scura con l'inchiostro chiaro (il titolo a 2,4:1, i tasti a 3,1:1). Ora il telaio avvisa la
sorgente a ogni passo dello zoom, come fa lo scorrimento annidato; a zoom fermo non arriva niente.

**Un cambio dentro lo strato di un figlio** (4.0, F7.33e). In Compose 1.10 ogni riga di una lista pigra e ogni pagina di
un pager si posano con uno strato loro (`placeWithLayer`), come la foto e il video del visore (lo strato dello zoom). Un
video che va, una foto o una pagina che finisce di caricarsi, un contenuto che si aggiorna da solo ridisegnano solo quello
strato: la sorgente non si registra di nuovo e non avvisa. Fino alla F7.33e la sonda non rileggeva finché qualcosa non
scorreva o non veniva toccato: sul Tab S9 (prova di F7.33d, 27/11/2026), sopra una pagina passata da scura a chiara, le
scritte della barra restavano chiare sul chiaro. Ora la sonda ascolta anche **i fotogrammi della finestra**
(`GlassProbeWindowFrames.kt`, un `ViewTreeObserver.OnDrawListener` per finestra): ogni strato che cambia fa disegnare la
finestra, e un fotogramma è un cambio possibile, come una revisione. Le regole:

- a pagina ferma la finestra non disegna, e non arriva niente (nessun timer, nessun fotogramma chiesto);
- una sonda si arma a ogni lettura partita e sente il primo fotogramma dopo, una volta sola: **un avviso per lettura, non
  per fotogramma**. Un video a 30 fotogrammi al secondo dà al più una lettura ogni 120 ms, la cadenza dello zoom (F7.33,
  scelta 4 A di Alessio);
- il riposo di F7.4 vale anche qui: se la finestra disegna per qualcosa che sta altrove (un indicatore che gira, il vetro
  che gira lui stesso) le letture tornano uguali e lo spazio fra due letture sale fino a 480 ms; un fotogramma dopo un
  silenzio della finestra più lungo di 240 ms (la foto che arriva su una pagina ferma) si legge subito;
- il lato lo decide il filtro di sempre (le soglie 0,45 e 0,62 sulla media di 200 ms, la permanenza di 1 s, i tempi di
  Apple): un video che cambia di poco sposta la media dentro la fascia, e il vetro non gira avanti e indietro; il materiale
  non insegue una lettura che cambia meno di un centesimo (`GlassReadingDeadBand`);
- le sorgenti che non avvisano (un `CanvasBackdrop`) hanno già la loro cadenza fissa e ignorano il fotogramma; un video in
  una `SurfaceView` (`FluidMedia3Video(surfaceView = true)`) non fa disegnare la finestra, e il vetro non lo vede comunque;
- dopo una lettura saltata (la sorgente non ancora disegnata: una sonda nata prima della sua pagina) la sonda si riarma,
  perché il prossimo evento può essere proprio un fotogramma; oltre il tetto delle letture a vuoto di fila (F2.3c: un
  fondale che nessuno registra, un lettore che non risponde) il fotogramma non chiede più niente e si aspetta un avviso
  vero, come prima. Il fotogramma non azzera quel conto (`GlassProbeScheduler.onWindowFrame`).

La leva `log.tag.FluidF733eNoProbeFrames` lo spegne, per il prima e dopo sul tablet. Le misure sono in
`artifacts/liquid-glass/sessioni/f7-33e/rapporto.md`.

**La chrome sopra una pagina qualunque** (4.0, F2.3c). La shell dà alla tab bar, ai modali e ai menu il fondale della
pagina davanti (`activeBackdrop`) o, se la pagina non ne dichiara uno, un `fallback`. Se la pagina davanti non è una
`FluidScreen` e non registra quel `fallback` da sé, nessuno lo registrava: la tab bar campionava un layer vuoto, non
rifrangeva niente e la sua sonda non leggeva mai (sul tablet, sopra il nero della pagina «Adattività», un grigio medio con le
icone scure). Adesso il contenitore delle pagine è lo **scrittore di riserva** (`Modifier.fluidChromePages()`, che la
shell posa sul contenitore delle pagine, fuori dalla chrome: dalla 4.0 G1, in F2.3c lo faceva `ProvideFluidChrome` con un
suo `Box`): registra le pagine dentro ogni layer che un vetro
**fuori** dalle pagine campiona e che nessuno registra (né una pagina né un pannello che lo esporta), e avvisa a ogni
registrazione e a ogni scorrimento. Appena una pagina registra il fondale da sé, lascia. Un vetro dentro le pagine non
chiede mai la riserva: campionerebbe una registrazione che contiene sé stesso.

**Come decide il lato.** Il filtro fa una media mobile della luminanza (costante di 200 ms), con **due soglie distanti**: sotto
0,45 il vetro va sul lato scuro, sopra 0,62 torna sul chiaro, in mezzo resta dove sta; dopo ogni giro non ne fa un altro
per 1000 ms (400 fino alla chiusura di F2). Così un fondo che sta a metà, una scacchiera che passa sotto, una lettura che trema di un centesimo non lo
fanno saltare avanti e indietro. La **prima lettura decide subito** (un vetro che nasce sopra una foto scura non si mostra
prima chiaro), con le stesse soglie partendo dal lato del tema. **Salvo lo scurimento di un grande che la sua prima lettura
trova già in scena** (M1b, dal Tab S9: oltre 150 ms dal primo disegno senza misura, `GlassAdaptiveLateFirstReadingMillis`;
da M1c2, per i fogli, è solo la riserva: vedi «Il vetro di un foglio che sale» qui sotto):
il foglio di condivisione che sale sopra il visore nero legge solo a foglio fermo (la sonda tace mentre il vetro vola), e
si vedeva chiaro e poi scuro in un fotogramma (da 135–142 a 48). Ora il suo lato continuo insegue la lettura coi tempi dei
grandi (≈1,5 s, come quando un grande passa sopra il nero); corpo, colore e trama decidono subito come prima, e sopra il
nero il corpo chiaro misurato è quello che si vedeva senza misura (≈140). Una lettura che arriva col vetro (due o tre
fotogrammi) decide subito come sempre.

**E la misura di un vetro che la sua prima lettura trova già in scena entra in ~300 ms** (R6-C3d, dal Tab S9 sulla R13),
per ogni vetro, piccolo o grande: dopo la stessa soglia di 150 ms la ricetta **misurata** (il velo scuro dei piccoli che
passa a quello dei grandi sopra un fondo con una parte chiara, il pavimento del velo chiaro, il soffitto, l'ombra e il suo
colore) cede da quella **senza misura** dello stesso lato, campo per campo (`GlassAdaptiveMaterial.measureShare`, inseguito
in `GlassLiquidAdaptiveMillis` come il soffitto del gruppo di M3c e l'ombra sul testo di M4). Prima entrava in un
fotogramma: chiudendo «Duna» al buio la decisione della barra, nata senza misura all'inizio della chiusura, leggeva a
+209–300 ms, e i tasti che ospita passavano da 94 a 63 livelli fra due vsync (i fotogrammi originali della ripresa, 8 ms
l'uno dall'altro). Il lato non cambia: chi gira gira come prima, con la legge del giro. Col movimento ridotto tutto va
subito, come sempre.

**Il vetro di un foglio che sale** (M1c2, scelta di Alessio del 29/11: «il foglio di condivisione, e ogni vetro grande
che entra sopra un fondo scuro, sale già scuro»). Il vetro di un foglio vola mentre sale, e la sua sonda tace fino
all'arrivo; in più il foglio rifà il suo vetro nei primi fotogrammi (la forma degli angoli bassi arriva dopo la prima
misura, e un foglio coi detent passa al materiale condiviso), e ogni vetro nuovo ripartiva senza misura. Così il foglio
saliva del lato del tema e cambiava dopo l'arrivo (sul Tab S9, sopra la foto nera del visore, chiaro fino a 0,9–1,1 s).
Ora `FluidGlassModalSheet` posa **una sonda ferma al posto d'arrivo** del foglio, dal suo primo fotogramma, mentre il
foglio è ancora sotto lo schermo: una sonda ferma legge alla nascita, come una barra. Due cose la facevano arrivare tardi,
e le dice il registro (sotto). **Il velo non c'è ancora**: sotto un foglio la sua forza segue la corsa (M1b) e a forza zero
non si disegna, quindi alla nascita il fondale «pagina + velo» non era pronto e la lettura saltava fino al primo passo del
foglio (al PC 90 ms); la sonda ferma legge allora la pagina senza il velo (`FluidSheetBirthBackdrop`: pronto quando lo è la
parte più in basso), che scurisce di poco e non cambia il lato. **Il RenderThread occupato**: sul telefono il lettore
legge solo col RenderThread libero e mentre il foglio sale non lo è mai, quindi la lettura aspettava il tetto di 250 ms,
cioè l'arrivo; la lettura di nascita ha il tetto corto di 33 ms (sopra). In Robolectric il RenderThread non c'è: per
questo al PC M1c era verde e sul Tab S9 no. La sua misura è **una sola per
tutti i vetri del foglio** (`LocalGlassProbeShared`, rimessa a null per il contenuto: un vetro nel foglio o un foglio
aperto dentro di lui non la eredita); un vetro che nasce dopo la prima lettura nasce già misurato, lato e inchiostro
compresi (`GlassAdaptiveState.seed`), e quello che c'è già la prende subito. Il foglio sale scuro col testo chiaro sopra
il nero, chiaro sopra il bianco. Tornata la prima lettura la sonda ferma esce di scena: **una lettura in più all'apertura**,
non una a fotogramma; poi legge la sonda del vetro, all'arrivo, come prima. Se la sonda ferma non legge niente resta la
riserva di M1b. Il registro `FluidSheetProbe`, spento di serie (`adb shell setprop log.tag.FluidSheetProbe DEBUG`), dice
quando la sonda ferma consegna e come i grandi prendono la prima misura. M1c, prima, provava una «lettura d'anticipo»
fatta dal vetro che vola: al PC funzionava, sul Tab S9 no, per le due attese qui sopra (le aveva anche lei).
**Il foglio che entra aspetta il suo lato prima di farsi vedere** (M1c3, dal Tab S9 sulla R12): la prima lettura arriva
31–53 ms dopo la nascita, e in 2 aperture su 5 il primo fotogramma in cui il foglio si vedeva aveva ancora il vetro del
tema col titolo nero, e un fotogramma dopo tutto scuro col titolo bianco. Ora l'opacità di un foglio di vetro che entra
vale zero finché la misura del foglio non ha la sua prima lettura, al più 150 ms dalla nascita
(`FluidSheetSideWaitMillis`: quanto una prima misura si prende ancora «subito», la soglia di M1b); poi il foglio compare in
48 ms, vetro e scritte insieme, già del loro lato. La posizione
segue la molla come sempre: cambia solo l'opacità dei primi fotogrammi, quando il foglio è in fondo e quasi trasparente.
Non aspetta un foglio rimesso al suo posto (la rotazione: la corsa è già alla fine), un foglio pagina (non ha la sonda
ferma), né un telefono sotto Android 10 (la sonda non legge). Senza nessuna lettura il foglio si mostra dopo i 150 ms, col
lato del tema e la riserva di M1b; il registro lo dice («lato non arrivato in 150 ms»).

**Alla ricreazione** (la rotazione, F7.33d: review R4, W5,
difetto 5) la sonda riparte dall'ultima decisione salvata (il lato e la media, in un `rememberSaveable`), non dal lato
del tema: prima una barra girata sopra una foto scura tornava chiara per qualche fotogramma e poi scattava. **L'attesa
si conta una volta sola, dal cambio dello sfondo** (F7.33d): una lettura vale dal primo cambio dopo la lettura di prima
(`GlassProbeScheduler.lastReadChangedAt`), non da quando i numeri arrivano. Prima la cadenza della sonda (fino a 120 ms)
e il lettore (10–30 ms) si sommavano all'attesa del filtro (197 ms da uno scalino), e sul Tab S9 il corpo partiva circa
320 ms dopo lo sfondo nuovo; ora a circa 200. Apple parte a 130: la differenza è la costante del filtro, una scelta di
S3 e G1 (domanda D10 di F7.33d). Il filtro ha una scadenza: dopo l'ultima lettura la media
continua a muoversi, e se attraverserà una soglia lo farà a un istante calcolabile, quando nessuna lettura nuova arriverà
a ricordarlo. Soglie e attesa sono state guardate sul tablet in S3 e restano queste (scelta 2 di S3; in G1
l'attesa di 100 ms, più svelta, è stata provata e scartata: nel caso veloce la tab bar girava 60 volte con 34 doppi giri in
quattro riprese, contro 12 e 6 con 200 ms; sulla scacchiera nessuno dei due gira). La permanenza è **1 s** dalla chiusura
di F2 (2026-11-16): con 400 ms, nel caso veloce, la tab bar faceva 8 giri e 4 doppi, i tasti 10 e 7 in 10 s; con 1 s i
doppi giri non ci sono più.

**Mentre si scorre** (4.0, G1, chiusa in F2). Di serie il vetro decide anche mentre lo sfondo scorre (`live`) e, con la
permanenza di 1 s, non gira due volte in meno di un secondo (con 400 ms una barra girava a ogni riquadro scuro che
passava). Le alternative sono manopole di debug (`gallery.tune`): `flipdwell` (la permanenza dopo un giro, di serie
1000 ms), `flipscroll=rest` (mentre il contenuto scorre più svelto di 120 dp/s il lato resta
quello dell'ultimo riposo, e si decide quando rallenta o si ferma), `flipscroll=ahead` (la sonda legge la fascia che sta
**entrando** sotto il vetro, 300 ms avanti, mai fuori dalla registrazione: aiuta la barra in alto quando si scorre in avanti
e la tab bar quando si torna indietro, non il contrario) e `flipby=coverage` con `flipcover` (decide sulla quota della
miniatura più scura della soglia invece che sulla media: gira al 75% di scuro e torna al chiaro al 25%, l'uscita simmetrica
all'entrata). Il moto lo dicono le sorgenti stesse (lo scorrimento annidato e, in `FluidScreen`, la posizione della lista);
di serie nessuno lo legge.

**Cosa cambia nel vetro.**

- **Il lato e l'inchiostro** (il giro, sotto).
- **Il velo.** Sul lato chiaro ha un pavimento (il vetro chiaro sopra il nero passa da 112 a 140 su 255, dove Apple sta fra
  136 e 143); sul lato scuro i **grandi** hanno un velo più profondo di quello dei piccoli, con un soffitto che gli impedisce
  di salire sopra la parte chiara dello sfondo.
- **L'ombra**, che si rinforza sopra il testo o una foto, come in iOS 26: per la trama che la sonda misura sale di 4,9 volte
  (18% di scurimento sotto la capsula sopra il testo, contro 3,7% sul fondo piatto), con un tetto di 0,45 sulla somma delle
  alfa. È la scelta A di Alessio; il rinforzo a metà o nessuno sono nei profili (`GlassLiquidAdaptives`). **Entra ed esce
  sempre in dissolvenza, 300 ms, anche alla prima lettura** (M4, scelta del 28/11): fino a R8 la prima lettura lo faceva
  scattare, e un vetro comparso sopra testo o una foto passava da 0,09 a 0,45 in un fotogramma, 100–300 ms dopo essere
  comparso (nel video del 28/11 il gruppo in alto di «Zoom», al ritorno dalla pagina, f0062 → f0063). Alla prima lettura
  la dissolvenza va sull'**effetto** (`GlassAdaptiveMaterial.onTextFade`), non sulla trama: sul lato scuro il tetto
  fermerebbe l'ombra a un terzo della trama e i 300 ms diventerebbero 45. **Nel movimento resta quella della partenza**
  (la sonda tace mentre la pagina corre o il vetro viaggia) e all'arrivo si aggiorna in 300 ms; sopra uno sfondo senza
  trama non c'è niente da far entrare, e nessun fotogramma in più si paga.
- **La tinta** `GlassTintMode.Colored`: la tonalità resta, la luminosità segue lo sfondo (piena su bianco, al 58% su nero).
  Per un tasto tinto il corpo prende **l'alone del colore del tasto e un filo chiaro**, come in iOS 26 (scelta C di Alessio,
  un'eccezione al filo scuro scelto per gli altri tasti). Si ottiene con una `GlassTint` a tre argomenti più `mode =
  GlassTintMode.Colored`, su un `glassSurface`.
- **Il vetro tinto degli elementi dell'engine** (4.0, F6B.16). Gli elementi che l'engine riempiva col colore del tema sono
  vetro tinto: il chip e la pillola scelti (e ogni `glassControlSurface(selected = true)`), il gettone nel campo, la
  principale della barra, il disco di «Invia», il tasto in evidenza (`FluidGlassButtonStyle.Prominent`), il `FluidButton`
  pieno e i tasti pieni dei visori. Parole di Alessio del 23 novembre 2026: «sembrano voler essere in vetro senza esserlo, e
  con dei colori molto spinti rispetto a tutto il resto». La tinta è l'accento **schiarito e spento in OKLab** (la tonalità
  resta) e **mescolato al vetro** (la tinta `Colored` sopra il velo, con un'alfa minore di uno): rifrazione, filo chiaro,
  riflesso e ombra del suo colore dove c'è una cattura; il **vetro dipinto** con la stessa ricetta dove l'elemento sta dentro
  un altro vetro (il gettone e «Invia» nel campo) o non ha niente da catturare (`FluidButton`). Lo scritto prende
  l'**inchiostro adattivo** del vetro: quello del lato, lo stesso di ogni altro vetro (`#121214` sul chiaro, `#F2F2F5` sullo
  scuro), che cade sul nero o sul bianco pieni dove non regge 4,5:1 (provato su ogni accento della palette, in chiaro e in
  scuro). **La dose è una per tutta l'app**: la C della tavola di F6B.16, la più piena (un decimo verso il bianco, croma al
  95%, copertura 0,78), scelta da Alessio il 23 novembre 2026, in `FluidTintedGlassProfile.Shipped`
  (`fluid/FluidTintedGlass.kt`); le altre due colonne della tavola non sono rimaste nel codice, e non c'è una manopola. La
  scena `vetro-tinto` degli «Elementi dinamici» mostra gli elementi tinti su tre fondi. Col vetro di prima (`Classic`, sotto Android 13) restano l'accento pieno, la pellicola
  d'accento della selezione e il tasto in evidenza di prima. Restano pieni, come in iOS, i segni che non sono vetro: i
  badge, i pallini, la spunta della selezione, la piastrella dell'icona di una notifica.
  **F8.91b.** Il tasto o il chip scelto con vetro vero riceve l'inchiostro insieme alla sua tinta.
  I due estremi del corpo e del ripiego sono nero e bianco. Un gruppo a cavallo di un confine tiene il proprio lato
  (D7) e i suoi controlli scelti restano leggibili. La soglia è 3:1 per un simbolo e 4,5:1 per un'etichetta.
  Quando lo stesso inchiostro richiede più contrasto, la tinta usa la pellicola a copertura calcolata del tasto in evidenza.
- **Il cursore dell'utente** (sotto).

**Il giro dei piccoli.** Quando lo sfondo sotto un vetro piccolo passa da chiaro a scuro (o il contrario) il vetro **gira**: il
corpo scende in 300 ms (la curva che segue il corpo del tasto di Apple, quasi tutto nei primi 200), l'inchiostro del
contenuto svanisce nel corpo in 110 ms, passando per un fotogramma a contrasto quasi zero, e risale dall'altra parte, pieno
a 700 ms. Sono **i tempi di Apple** a 6:52 (R4 B6: contrasto zero a 230–270 ms dalla copertura piena, inchiostro al 90%
a 600), di serie dalla F7.33b (D3, scelta di Alessio del 27/11/2026, `GlassFlipTimings.Shipped`); fino ad allora, dalla
4.0 G1, era di serie il giro svelto (corpo in 200 ms, inchiostro pieno a 450), che resta la manopola `fliptime=swift`,
e `slow` la variante più lenta. **Col movimento ridotto** (la politica
dell'app, `LocalFluidMotionPolicy`, o la scala delle animazioni di sistema a zero) corpo e inchiostro vanno al lato nuovo
insieme, subito, senza il fotogramma trasparente; un grande va al suo lato senza inseguire. Non c'è un ritardo in più: i 130 ms di Apple fra lo scuro che copre tutto il tasto e il corpo che si muove li dà già
il filtro (il lato è deciso 128–158 ms dopo la copertura piena). Un giro che cambia idea a metà riparte dai valori di quell'istante
e si disfa in un tempo proporzionale alla strada che resta: mai uno scatto. La composizione vede solo **da che parte** sta
l'inchiostro, che cambia una volta per giro, nel fotogramma in cui il contenuto è trasparente; il resto lo scrive il disegno,
senza ricomporre.

**Chi gira, chi scurisce e chi no.** Il lato di un vetro cambia solo se il suo contenuto **segue l'inchiostro** (il patto
interno `GlassInk`): un vetro che girasse con sopra il testo scuro del tema diventerebbe illeggibile proprio dal lato in cui
doveva aiutare. Il patto lo danno i componenti dell'engine che possiedono il proprio contenuto, e il ruolo decide come:

- **Girano** come i piccoli (corpo e inchiostro, la legge del giro sopra): `FluidGlassIconButton`, `FluidGlassButton` (non
  quello `selected`, che è una pellicola d'accento), `FluidFloatingCapsule`, la **tab bar flottante** (`FluidFloatingTabBar`,
  e quindi `FluidTabBar` e `FluidFoldingTabBar`: icone, etichette, la barra piegata, il tondo della ricerca accanto), il
  campo di ricerca flottante, il chip di vetro, `FluidGlassMenuButton` e il tasto di `FluidMorphMenuButton`. Dalla F7.33
  anche **il menu della selezione di «Leggi testo»** (Copia, Seleziona tutto, Condividi: una capsula alta come una barra,
  un piccolo per Apple) e **il titolo della barra in alto fuori da un host** (`FluidPageChrome`, il visore da solo o nella
  galleria): segue la striscia come quello di una `FluidScreen` e quello dell'host, e i tasti sulla striscia prendono il
  lato da lei. Sul Tab S9, in tema scuro sopra la carta bianca, il menu stava a 1,7:1 e il titolo a 2,4:1. La pillola della
  tab bar è vetro annidato e prende il lato della barra. L'accento della scheda scelta resta accento sui due lati: dentro il
  vetro girato il contenuto ha lo schema del lato con lo stesso accento, e la scheda scelta lo porta sulla pillola a 3:1
  nell'icona (`puckRestInk`) e a 4,5:1 nell'etichetta (`puckRestLabelInk`, R7-C3).
- **Scuriscono in continuo**, e il contenuto li segue (ruoli `Modal` e `Content`, più la barra laterale che lo dice da sé):
  i menu (`FluidMenuLayer`, il pannello di `FluidMorphMenuButton`), il pop-up e il foglio di `FluidGlassModalPortal`, gli
  avvisi, `FluidDrawer`, `FluidSidebar`, `FluidNotification`, `FluidCoachMark`, e (dalla F3.2e, da sole sulla pagina) la
  card e il dock di `engine-ai-ui`. Sul tema chiaro il corpo va verso lo scuro
  con la quota di nero che hanno sotto, senza girare: R4 A6, da 143 a 48 su nero pieno in circa 1,5 s, e a metà copertura il
  velo segue la quota (Apple: 111 al 25%, 89 al 47%, 61 al 74%, 48 al 100%). **Tempi e isteresi valgono per un cambio netto
  dello sfondo** (il nero che arriva, o se ne va, e poi sta fermo): quando lo sfondo cambia in continuo, per esempio una
  lista che scorre sotto il pannello, il grande la **insegue senza ripartire da fermo** (4.0, G1: una molla con smorzamento
  critico che tiene posizione e velocità quando arriva una lettura nuova; su una rampa resta indietro di circa 0,05 di
  quota, prima di circa 0,45), e il suo inchiostro passa di lato quando il **corpo** passa il punto di uguale contrasto fra
  i due inchiostri (luma ≈118 su 255, con un'isteresi di 0,03), non quando il lato continuo passa metà. Sul tema scuro restano scuri, con il soffitto del velo sopra un fondo
  chiaro: scuriscono, non schiariscono. L'inchiostro passa di lato quando il lato continuo passa metà, con un'**isteresi**
  (dal chiaro allo scuro a 0,56, indietro a 0,44, a sfondo che si è assestato): un foglio fermo sopra uno sfondo nero per metà
  non fa ballare il suo testo.
  **Il pannello di un menu nato da un tasto, sul tema scuro** (4.0, M6b). Il pannello nasce dove è il tasto (la staffetta di
  G1: il suo lato, la sua misura), ma prende **subito l'inchiostro del lato a cui arriva**, lo scuro: le voci nascono già
  bianche. Il corpo va dal lato del tasto allo scuro in 300 ms (`GlassLiquidAdaptiveMillis`) dal primo fotogramma in cui il
  pannello si disegna (il menu tenuto pronto di F7.30 si compone già alla pressione, parcheggiato: lì non si muove), senza
  aspettare la prima lettura della sua sonda, che arriva solo a vetro fermo (sul Tab S9 a ~0,9 s); finché ci arriva,
  l'inchiostro guarda dove va il corpo, non dove passa, e gira una volta sola. Prima il pannello sopra una card chiara (in
  galleria «Azione» e «Ordina») teneva l'inchiostro scuro del tasto girato sul chiaro e inseguiva lo scuro in 1,5 s dalla prima
  lettura: le voci nascevano nere e diventavano bianche fra ~0,9 e ~1,5 s, a menu già fermo. Sul tema chiaro il lato dipende
  dalla lettura e nulla cambia (`MenuFineNascitaTest`).
  Il pop-up a riposo porta la pellicola con la sua quota di scrim, sul lato del tema com'era; quando la finestra scurisce,
  o sul tema scuro sopra un fondo chiaro, quella pellicola cede alla ricetta adattiva, col soffitto, come il foglio. Sul
  tablet, a nero pieno, il foglio e il pop-up stanno a 27 su 255 e il pannello laterale a 55 (Apple 48); sul tema scuro
  sopra la pagina chiara pop-up e pannello stanno a 102.
  **Il menu e l'avviso** (F6C.20) portano anche loro la pellicola con lo scrim, e una **pellicola fissa** prende il
  soffitto come il velo (prima no: sul tema scuro sopra la carta bianca di un PDF il menu stava a 132, «Elimina» a 1,33:1).
  Le due finestre portano la voce distruttiva in rosso, e chiedono un soffitto più basso, quello del rosso del tema
  (#FF6961) a 4,5:1 (`GlassLiquidMenuDarkCeiling`, luma 0,20): la loro pellicola non ci arriva e si fa piena, a 53 su 255,
  con «Elimina» a 4,3:1 e il testo chiaro a 11:1. Sulla pagina scura del tema non cambia niente.
- **Girano insieme**, con una sonda sola, i vetri di un `FluidGlassContainer` e il loro contenuto: è il patto dell'inchiostro delle app (4.0, anche con un pezzo solo), in [piano-flottante.md](piano-flottante.md).
  **Un patto sciolto non dissolve** (R38, P-75): una lastra che non misura (annidata sopra un pannello che pubblica il
  suo materiale, ospitata da un vetro adattivo, senza sonda) mostra il suo contenuto intero, con l'inchiostro del tema;
  la dissolvenza del giro vale solo finché il patto è legato. Prima, se il suo stato cambiava parte a patto sciolto (una
  misura presa prima di sciogliersi, le letture della misura condivisa di un foglio), il contenuto restava trasparente
  per sempre. Non riguarda una lastra radice col patto legato: il «+» di PampAI (D-A) e la «×» di `FluidNotification`
  (M-150) restano da guardare sul dispositivo.
  **La coerenza del gruppo** (F7.33b, D1 di Alessio del 27/11/2026: «se in una barra tutti i tasti piccoli sono chiari,
  anche uno più grande deve esserlo»): un contenitore scurisce in continuo come i grandi solo se **ogni** suo pezzo è un
  grande; con anche un solo piccolo (una barra con una capsula larga, un pannello accanto ai tasti) gira tutto insieme,
  i grandi compresi, e la sonda legge sotto i grappoli dei piccoli (i grandi «si basano sui piccoli per scegliere lo
  stato»). Fino a F7.33 decideva il grappolo più grande, e un pannello grande nel gruppo faceva scurire anche i tasti
  accanto.
  **Un gruppo a cavallo di un confine** (F7.33c, D7 di Alessio del 27/11/2026: «ci sta una priorità per il tema
  impostato, sennò il gruppo»): la sonda del contenitore legge sotto tutti i grappoli dei piccoli insieme, e dalle celle
  della sua miniatura sa che lato ha sotto ognuno, con le stesse soglie del filtro (0,45 e 0,62) e la sua isteresi (fra le
  due un grappolo tiene il lato che aveva). Se i lati sono d'accordo decide il gruppo, sulla luma media sotto i grappoli
  (non sotto i vuoti fra l'uno e l'altro). Se un grappolo sta sul chiaro e un altro sullo scuro **vince il tema
  impostato**: in tema scuro tutto il gruppo resta scuro, e il pezzo sopra il bianco è una pillola scura con la scritta
  chiara (il soffitto del velo dei grandi, che il gruppo prende in ~300 ms e lascia dopo 200 ms di conferma, M3c: in un fotogramma il corpo
  cambiava di ~30 livelli, e sul Tab S9 al buio l'indietro toccato o il gruppo che se ne va perdevano il corpo di colpo
  quando la barra cambiava fondale); in tema chiaro tutto il gruppo resta chiaro, e il pezzo sopra il nero prende il
  pavimento del velo chiaro, che ora guarda la parte scura di tutto lo sfondo del gruppo. Il filtro riceve il capo del lato
  del tema e ci va coi suoi tempi (la media di 200 ms, la permanenza di 1 s): una riga sotto cui il confine passa piano
  gira una volta sola, quando tutti i grappoli sono passati dall'altra parte. Con un grappolo solo niente cambia. Menu, fogli e pop-up staccati non sono di un gruppo: non girano, come Apple. Per questo anche la riga
  di «Leggi testo» (azione rapida, «Testo», «Copia tutto» e il tasto di Testo attivo) è un contenitore solo: sopra la
  carta e il tavolo scuro della foto di una lettera i comandi non girano più ognuno per conto suo.
  **Il tema, a cavallo** (F7.33d, D9 di Alessio: B) è quello dell'app (`LocalFluidThemeSides`), anche sopra una superficie
  nera dei media come il visore delle foto, che per il resto tiene i suoi vetri sul lato scuro. Un contenitore **ospitato
  da una barra** (i tasti della barra in alto: la barra decide per loro, `GlassSharedHost`) fa svanire e risalire il
  contenuto dei pezzi con l'inchiostro della barra (F7.33d): prima il simbolo restava pieno e cambiava colore in un
  fotogramma (sul Tab S9 il bianco fino al cambio, poi il nero intero), mentre il titolo svaniva.
  Così girano, **da soli sulla pagina**, i pezzi piccoli di `engine-ai-ui` (F3.2b): `FluidGlassRoundButton`,
  `FluidStopPill`, `FluidChipPill` e la capsula di `FluidListeningHint` si fanno un contenitore con un pezzo solo, e
  l'icona o la scritta sono l'inchiostro del lato. Dalla F3.2e anche **i pannelli** di `engine-ai-ui`, ognuno un
  contenitore con un pezzo solo (`fluidGlassPanel`, che il contenitore disegna con gli ingressi di `glassSurface`):
  **girano** la barra di scrittura (`Modal`, ma alta una riga: `large = false`), la pillola ridotta e la capsula del
  composer (larga, ma una barra: `large = false`); **scuriscono** in continuo la card e il dock (il dock è `Floating` ma a
  raggio di foglio: `large = true`). I pezzi sopra di loro sono vetro annidato del pannello (`FluidGlassNested`,
  `LocalFluidAssistantPanel`): ne campionano il materiale e ne prendono il lato, in
  [../moduli/ai-ui-overlay.md](../moduli/ai-ui-overlay.md). Un'app fa lo stesso coi suoi pannelli: `fluidGlassPanel` in un
  contenitore ([piano-flottante.md](piano-flottante.md), «I pannelli e il vetro annidato»).
- **Tengono il lato del tema**, con velo, ombra e tinta che seguono comunque lo sfondo: un `glassSurface` o
  `glassControlSurface` dell'app (non hanno un contenuto loro: l'engine non sa cosa ci disegna sopra l'app), il tasto in
  evidenza col vetro di prima (pellicola fissa; col materiale nuovo è vetro tinto e gira, F6B.16), un vetro annidato (prende il lato dall'host), le card di vetro e le righe raggruppate, il binario dei
  segmenti, la bolla dello scorrimento veloce, le gocce di slider, switch e scrubber, la barra ancorata, la barra `Classic` di
  `FluidTopBarGlass`. Le superfici di `engine-ai-ui` dentro un vetro adattivo dell'engine (un foglio, un pop-up) prendono
  il lato da lui, come ogni vetro annidato. Con `Classic` e sotto Android 13 niente di questo cambia, al pixel.

`GlassInk` è interno: un'app fa girare o scurire un vetro suo mettendolo in un `FluidGlassContainer` (un `fluidGlass`, o
un `fluidGlassPanel` per un pannello col suo ruolo e la sua pellicola); un pannello di vetro fatto a mano con
`glassSurface` resta del tema (vedi le trappole). La pagina «Adattività» della galleria mostra le tre famiglie una accanto
all'altra (scene `bianco-nero`, `soglia`, `grandi`), con la riga `ASPETTO` di ciascuna nel log.

**L'inchiostro e il tema del lato.** Il vetro fornisce al suo contenuto `LocalContentColor` del proprio lato: sul lato del
tema è l'inchiostro del tema, al pixel di oggi; dall'altro lato è `#121214` sul vetro chiaro girato da un tema scuro e
`#F2F2F5` sul vetro scuro girato da un tema chiaro (R4 A6). Quando il lato non è quello del tema dà anche **il tema del
lato** dentro il vetro: lo schema colori chiaro o scuro dell'engine con lo stesso accento (`MaterialTheme.colorScheme`),
`LocalFluidSurfaceSide` e l'host dei vetri annidati; un `Text` in `onSurfaceVariant`, un'icona in `primary`, un vetro
annidato seguono il lato senza saperlo. Fornisce anche `LocalFluidGlassAppearance`, un `FluidGlassAppearance` con `isDark`,
`darkness` (0..1), `backdropLuminance` (NaN finché non è misurata) e `isMeasured`: chi disegna sopra il vetro e vuole
sapere da che parte sta lo legge da lì. Cambia **una volta per giro** (per un grande, una volta per attraversamento della
metà), nel fotogramma in cui il contenuto è trasparente: mai a ogni fotogramma, mai un fotogramma col testo del lato
sbagliato. Un colore scritto a mano dall'app (un `tint`, un `Color(0xFF…)`) resta quello dell'app: segue il lato solo chi
legge il tema o `LocalContentColor`, e chi vuole decidere da sé legge `LocalFluidGlassAppearance`. L'accento resta per
l'azione principale. Misurato sul banco, a contrasto di sistema standard, **ogni riga del campione** sta sopra la soglia
(testo 4,5:1, glifi 3:1): capsula, tasto, tasto con etichetta, barra e modale sui cinque fondi e i due temi
(`bench/f2-3/contrasto.md`, minimo 5,57:1), e con il passo che fa girare la tab bar e scurire i grandi
(`bench/f2-3b/contrasto.md`: tab bar, accento del puck, menu, pannello e foglio, sei fondi con una foto, minimo 5,04:1).
Il criterio che si può dire dimostrato è «ogni riga sopra soglia» (minimo 5,04:1 nelle 48 righe di
`artifacts/liquid-glass/bench/f2-3b/contrasto.md`), **non** «non peggiore di prima»: alcune righe sono più basse di prima,
restando sopra soglia: nel tema scuro la capsula su nero da 14,81 a 10,18; nel tema chiaro il menu e il pannello sopra la
foto (da 6,37 a 5,26 e da 6,38 a 5,04), perché scuriscono con la parte scura della
foto e tengono l'inchiostro scuro. A metà copertura un inchiostro solo non regge le due metà del corpo (sopra il nero 90–110,
sopra il chiaro 150–180): è lo stesso limite di Apple.

**`FluidGlass`.** È la configurazione del vetro come in SwiftUI: `FluidGlass.Regular` (di serie, smerigliato e adattivo),
`FluidGlass.Clear` (più trasparente, **non si adatta**) e `FluidGlass.Identity` (nessun vetro, senza cambiare l'albero: serve
ad accendere e spegnere il vetro senza perdere stato né animazioni), con `.tint(colore)` e `.interactive()`. `Clear` non ha
smerigliatura (la mescola va a uno, il raggio resta) e uno scurimento fisso del 35% sotto il vetro, come dice Apple, che
tiene leggibile ciò che gli sta sopra; va usato solo su contenuto ricco che regge lo scurimento e con sopra un contenuto
chiaro e marcato. **Oggi è solo il tipo**: il modificatore che lo posa (`Modifier.fluidGlass(glass, shape, backdrop)`)
nasce con il contenitore in F3.2, e nessun componente lo consuma ancora, quindi `Clear` non si vede sul dispositivo. Con
`Classic` e sotto Android 13 `Clear` è `Regular`. Lo scurimento di `Clear` che segue lo sfondo, invece del 35% fisso, è una
manopola di debug (`cleardim=follow`), non un comportamento.

**Il limpido scelto dall'app** (R40, E1): `FluidGlass.clear(dimming, magnification, refraction)`. Serve a una goccia d'acqua,
non a un vetro da testo. Senza argomenti è `FluidGlass.Clear`, al bit.

| argomento | di serie | cosa fa |
|---|---|---|
| `dimming` | 0,35 | lo scurimento sotto il vetro, 0..1 |
| `magnification` | 0 | l'ingrandimento attorno al centro, 0..0,5: con 0,2 si vede 1,25 volte più grande |
| `refraction` | 1 | quanta piega del bordo resta, 0..2: scendila se rompe le lettere sotto |

Meno scurimento c'è, più entra la luce che lo sostituisce, in proporzione e senza scalini: riflesso più forte e rivolto in alto
a sinistra, filo del bordo da 0,95 dp invece di 0,6, velo bianco dell'8,5% solo sul lato scuro. Questi numeri stanno **tutti** in
`GlassLiquidBareClears.Sand` (`GlassLiquidProfile.kt`), vengono dal prototipo di Fluid Glass 4.0 e **aspettano la conferma di
Alessio sul dispositivo**. Per togliere anche la saturazione: `optics.copy(vibrancy = 1f)`.

Valgono in `Modifier.fluidGlass`, nel contenitore, nei tasti e in `fluidPhysicsSurface`. Con la trasparenza ridotta e dal
contrasto medio in su la goccia torna il limpido di serie, che si copre come sempre; sotto il contrasto medio cede in parte. **Senza
scurimento il testo sopra non è protetto**: lettere grandi, su uno sfondo che conosci.

**Il cursore dell'utente.** `LocalFluidGlassPreference` va da `FluidGlassPreference.Transparent` (0) a `Default` (0,5), che
è il vetro di serie, **al bit**, e la cima del cursore. Muove insieme la diffusione e il velo di ogni vetro nuovo,
soprattutto la diffusione: all'estremo trasparente i pezzi piccoli non sfocano e il testo dietro si legge piegato dalla
lente (sotto, «Trasparente secondo la grandezza»). Non tocca `Clear`, il vetro di prima e il vetro sotto Android 13.
**Un cursore solo** (F10.8c, scelta di Alessio del 25/11/2026), uguale nello Store e nelle app: la metà colorata di prima
(fino a `Colored`, 1, una lastra quasi opaca del colore dello sfondo) non c'è più. Un valore salvato lassù da un'app si
legge di serie, senza sorprese: `FluidGlassPreference.effective` lo porta a 0,5 nella ricetta e nella riga, il vetro è
quello di serie al bit, e il valore salvato non si riscrive finché l'utente non muove il cursore. `Colored` resta, con lo
stesso valore, ma è deprecato. **Il valore lo conserva l'app**: la riga facoltativa di `fluidAppearanceSection`
(`glassPreference` e `onGlassPreferenceChange`, insieme) disegna il cursore da «Trasparente» a «Di serie», con la
percentuale della corsa in mezzo, e restituisce il valore; l'app lo fornisce poi attorno al suo contenuto,
`CompositionLocalProvider(LocalFluidGlassPreference provides valore) { … }`, come fa col resto dell'aspetto, oppure lo mette
in `EngineSettings.glassPreference` e lo fornisce `FluidTheme` (F10.8). Gli estremi sono provati sul banco, ma il giudizio
di Apple sui suoi (ritoccati nella beta 5 di iOS 27) è su una misura sola, di fiducia bassa.

**Trasparente secondo la grandezza** (F10.8b, scelta di Alessio del 25/11/2026). Nella metà trasparente la diffusione
dipende dal lato corto del vetro, con la stessa scala di `glassSizeGain` (piccolo fino a 64 dp, grande da 320 dp): i
**tasti e i pezzi piccoli** (tasti, capsule, barre) scendono in linea retta fino a **nessuna sfocatura** a «trasparente»;
le **superfici grandi** (menu, pannelli, fogli) restano sfocate per la leggibilità, come il Clear di iOS 26.1 che tiene
smerigliati menu e fogli. A «di serie» tutte le grandezze sono al bit di prima.
`FluidGlassPreference.fromClarity` e `clarityOf` traducono la **chiarezza** del tema comune di Pampa (0 trasparente … 1 di
serie) nel cursore e ritorno.

**Con `Classic` e sotto Android 13.** Non c'è niente di tutto questo: nessuna sonda, nessun giro, nessun velo o ombra che
segua lo sfondo, nessun inchiostro che cambi, il cursore non fa niente e `Clear` è `Regular`. Il vetro è quello di prima,
al pixel. `LocalFluidGlassAppearance` è `null` fuori da un vetro adattivo, e `FluidGlassProbeDiagnostics.isAvailable` dice
se la sonda può esistere.

**Cosa costa.**

- **Nodi:** una lastra radice porta **un nodo in più** (la sonda), accanto ai 4 di una lastra `Liquid` ferma; un vetro
  annidato non ne ha. Con il bordo dello scorrimento in alto, in tema chiaro, la striscia monta una sonda sua per decidere se
  scurire.
- **Letture:** nessuna a pagina ferma; durante un cambio, al più una ogni 120 ms per finestra, e una richiesta al lettore
  legge tutte le sonde che la chiedono nello stesso fotogramma. Dalla F7.33e anche la finestra che disegna sveglia le
  sonde, una volta per lettura: un video legge al più ogni 120 ms, una pagina che si anima altrove arriva al riposo di F7.4
  (una lettura ogni 480 ms). Sul Tab S9 una lettura costa 2–2,7 ms sul filo principale nel
  tempo morto dopo il disegno e 0,2–0,4 ms sul filo di lavoro; letta in modo sincrono ne costerebbe circa 5, e quattro sonde
  ogni 100 ms farebbero perdere il 10% dei fotogrammi.
- **Memoria del lettore:** un lettore per finestra con **64 caselle** in una griglia 8×8, un'immagine da 512×512 px (1 MiB
  RGBA) per immagine, al più tre: **3 MiB per finestra**. Oltre le 64 sonde entrano prima i vetri più grandi e più vicini al
  centro; chi non entra non misura e tiene il lato del tema (chi viene spinto fuori da uno più importante tiene l'ultimo lato
  misurato), e dalla F7.25b riprova al primo evento dopo un'attesa che cresce (240 ms, raddoppiata fino a 2 s): una casella
  che si libera si riprende. La pagina più carica della galleria («Icone») ne usa 33. `FluidGlassProbeDiagnostics.peakSlots`
  e `totalSlotsRefused` lo dicono.
- **Il resto:** la prima misura non si anima, salvo l'ombra sul testo (M4: entra in 300 ms); i valori animati
  (luminanza, trama, colore) arrivano in 300 ms con una catena di animazioni che riparte solo se la lettura cambia di più
  di un centesimo (di due per trama e colore). La dissolvenza dell'ombra cambia solo l'ombra: il corpo non si rifà (la
  chiave degli uniform del corpo fermo non la contiene).

La sonda si legge da fuori con `FluidGlassProbeDiagnostics` (richieste, letture, fallimenti, risvegli per motivo,
`probe(backdrop)` per le prove strumentate): non è un'API per le app. Per guardare tutto questo sul tablet c'è la pagina
**«Adattività»** della galleria (`--es gallery.page adaptive`, `sample/…/adaptive/LEGGIMI.md`), con sette scene e righe in
logcat (`FluidAdattivo`).

### Il riscaldamento

Un programma AGSL si compila la prima volta che la GPU lo esegue, sul RenderThread: senza preparazione il primo tasto,
la prima capsula, il primo pannello di un processo pagherebbero quello scatto nel fotogramma in cui compaiono (sul Tab
S9, coi prototipi del materiale, 20–40 ms a programma a freddo). L'engine li compila prima, **dopo il primo fotogramma
e mai nel percorso dell'avvio**, che è già il fotogramma più lungo che un'app abbia.

- **Quando parte.** Alla prima superficie di vetro che entra in composizione in un albero che chiede `Liquid`, su un
  dispositivo che lo può avere e senza un rifiuto del compilatore, anche se quella superficie resta `Classic` per la
  forma, la caduta o il velo: la barra in alto di ogni `FluidScreen` è la fascia (o, dove c'è, il bordo dello scorrimento,
  che chiede da sé il riscaldamento del suo programma), spesso l'unico vetro della prima schermata, e aspettare la prima
  lastra nuova vorrebbe dire scaldare troppo tardi. Le app non chiamano niente.
- **All'avvio (F7.4).** Se una lastra `Liquid` entra in composizione nel primo passaggio della finestra (prima che sia
  mai stata disposta), i due programmi della lastra non aspettano il primo fotogramma: il filo principale li registra
  subito in un fotogramma fuori schermo (gli shader sono quelli condivisi del nodo) e un filo a parte lo manda al
  RenderThread, che compila mentre il principale misura, dispone e registra la prima schermata. Il principale non aspetta
  mai il RenderThread, quindi il primo fotogramma non parte più tardi. Solo la lastra, e solo quando c'è una lastra
  `Liquid`: un programma che il primo fotogramma non disegna occuperebbe il RenderThread quando la finestra gli chiede il
  primo fotogramma. Gruppi, striscia e menu restano al giro qui sotto. **Il ramo è spento di serie**: sul Tab S9 (S5c)
  dopo un'installazione l'apertura mediana peggiorava di 13–15 ms. Per una prova si accende con
  `adb shell setprop log.tag.FluidF74EarlyWarm VERBOSE`; logcat (tag `FluidGlass`) scrive per ogni ramo quando è
  partito rispetto all'avvio del processo e quanto è durato.
- **Come aspetta.** La finestra deve aver disegnato almeno una volta, non ridisegnare da 120 ms, essere visibile, e la
  coda del filo principale dev'essere vuota. Poi si disegna **un programma per volta**, fuori schermo (un
  `HardwareRenderer` suo su un `ImageReader` grande quanto un tasto, che non tocca niente di ciò che è a schermo), e si
  torna ad aspettare. Un'animazione, uno scorrimento, un tocco rimandano il passo; una pagina che non si ferma mai non
  lo fa partire, e allora il primo vetro paga la compilazione com'era.
- **Cosa scalda.** Il corpo **con la sua catena** (il primo corpo che entra paga anche saturazione, sfocatura e
  mescola) e la luce nei suoi due disegni; e il percorso del filo principale (ricetta, catena, pennello), perché il
  disegno fuori schermo passa dalla stessa classe che disegna ogni lastra. Non scalda l'ombra, che sono due maschere
  sfumate e non uno shader: se serve, lo dirà la misura sul dispositivo.
- **Per famiglie.** La lastra (`Slab`, due passi: corpo e luce a un pezzo; la chiede ogni albero `Liquid`) e i gruppi
  (`Group`, tre passi: corpo a otto pezzi, luce a otto pezzi, corpo ad anello; la chiede una superficie di
  Fluid-physics che si disegna col materiale nuovo, quando entra in composizione). La luce a otto pezzi oggi non la
  disegna nessuno (Fluid-physics compone la luce nel corpo), ma la famiglia la scalda lo stesso. Una famiglia con una sorgente rifiutata si salta
  per intero; un disegno fuori schermo che fallisce ferma la sua famiglia per tutto il processo e lo scrive in logcat a
  livello errore (tag `FluidGlass`); una famiglia finita lo scrive a livello informazione.
- **Cosa costa (misurato).** Sul Tab S9 i due programmi della famiglia `Slab` si scaldano in 7,7–8,1 ms di filo
  principale (4,6–6,2 ms con la combinazione di S1-ter), senza nessuno shader rifiutato; nella pagina «Materiale»
  8,5–9,5 ms.
- **Cosa non fa (misurato).** Sul Tab S9, avvii a freddo, tre per lato: **non protegge la prima schermata**. Parte dopo
  il suo primo fotogramma, quindi un vetro che c'è già lì compila i suoi programmi in quel fotogramma, acceso o spento
  (RenderThread del primo fotogramma 54–61 ms acceso, 54–55 spento). E nella galleria non accorcia neanche la prima
  pagina aperta tre secondi dopo: il primo fotogramma di «Controlli» costa 45–50 ms di RenderThread acceso e 49–50
  spento, quello di «Materiale» 13 e 12–13. La causa non è isolata (la prima schermata della galleria ha già del vetro,
  che può aver compilato gli stessi programmi). Il caso per cui esiste, una prima schermata senza lastre nuove e la
  prima che entra dopo, sul dispositivo non è ancora misurato.

**Da sapere: un'app chiusa entro pochi secondi dal primo vetro ricompila al lancio dopo.** HWUI scrive la cache dei
programmi su disco circa quattro secondi dopo una compilazione (misurato sul tablet): un processo che muore prima non
la lascia, e il lancio seguente ricompila. Dal lato dell'engine non c'è rimedio; va saputo quando si misura un primo
fotogramma «a freddo», e quando un utente dice che l'app «la prima volta scatta».

### La diagnostica

`FluidGlassDiagnostics` dice da fuori quale vetro c'è in scena e se il dispositivo lo sa disegnare. Le letture nuove
della 4.0:

- **gli shader**: `shaderSourceNames` elenca le quindici sorgenti AGSL dell'engine (nove del vetro di prima e di
  Fluid-physics, sei del materiale nuovo: corpo e luce a un pezzo e a otto, corpo ad anello, striscia del bordo dello scorrimento), `shaderVerdicts` i verdetti già chiesti in questo processo (`null` se
  la sorgente compila, altrimenti l'errore del compilatore), e `compileAllShaders()` le compila adesso tutte. Non
  dipendono da `enabled`. Un rifiuto scrive comunque una riga d'errore in logcat (tag `FluidGlass`);
- **quale vetro, e perché**: con `enabled` acceso, `liveSurfaces` conta le superfici vive per materiale (è `Liquid`
  una superficie che porta la luce del materiale nuovo, Fluid-physics, pillola e goccia comprese quando lo prendono;
  tutto il resto, chi chiama `drawBackdrop` a mano compreso, è il vetro di prima; il vetro dipinto non è una
  superficie del nodo e non si conta) e `liveModelChoices` le risposte vive della scelta per motivo
  (`FluidGlassModelReason`, nello stesso ordine delle sei domande: `Liquid`, `ClassicRequested`, `ApiLevel`,
  `FadeDown`, `GenericShape`, `FlatVeil`, `ShadersRefused`). Le risposte non sono superfici: un tasto che resta
  `Classic` chiede due volte, l'ombra staccata di una barra chiede senza essere una superficie;
- **quanto costa tenerlo**: `liveNodes` e `liveLayers`, i nodi e i layer del vetro vivi per tipo
  (`FluidGlassNodeKind`, `FluidGlassLayerKind`). Non contano ancora i tre nodi del vetro di prima che stanno nei file
  di Kyant fuori da `drawBackdrop` (anello, ombra, ombra interna): una lastra `Classic` ne ha tre in più di quanti se ne
  leggono qui;
- **il riscaldamento**: `warmUp` dice a che punto è ogni famiglia (`FluidGlassWarmUpStatus`: stato, programmi già
  scaldati, tempo sul filo principale), anche a diagnostica spenta; `warmUpEnabled` lo spegne (il primo vetro paga
  allora la compilazione, ed è così che si misura quanto risparmia); `warmUpNow()` scalda tutto subito bloccando il
  filo principale, ed è per il test strumentato della galleria, mai per il codice di un'app;
- **Android vecchio, simulato**: `simulateApiLevel(context, 32)` fa rispondere il vetro come Android 12 (`RenderEffect`
  sì, AGSL no), `30` come Android 11, `null` torna al vero; `simulatedApiLevel` dice quale livello è in vigore. Le due
  domande che decidono i ripieghi (`isRenderEffectSupported`, `isRuntimeShaderSupported`) e la scelta del modello
  rispondono con quel livello, e l'engine disegna i **suoi** rami di ripiego sullo Skia e sul driver del dispositivo
  vero: serve a vedere su un dispositivo nuovo se un innesto ha cambiato quei rami, non prova la piattaforma vecchia.
  **Solo in una build di debug**: in un'app che non è `debuggable` la chiamata non fa niente e restituisce `false`, e il
  livello non si può simulare per tutta la vita del processo. Solo verso il basso, mai sotto 26; vale per ciò che entra
  in composizione dopo (si ricrea l'attività);
- **le manopole del profilo**: `tuneLiquidProfile(context, "edge=ios26,blur=24")` sostituisce, per il processo, pezzi del
  profilo del materiale nuovo (quattordici manopole a varianti, con le lettere delle tavole di gusto: tutta la
  combinazione, `profile=shipped|before`; bordo, velo, ombra, il tondo, smerigliatura, lente, grandi, bordo scuro,
  velo scuro dei tasti e dei grandi, il vetro annidato `nested=on|off`, il materiale in viaggio
  `travel=off|soft|strong` e il ritaglio emulato delle superfici fisiche `travelclip=on|off`, che è una manopola di
  diagnosi; in più `knobrim=on|off` (di serie `off`), che non è un numero del profilo ma la scelta della goccia: `on`
  rimette filo e riflesso sul pomello a riposo; poi quelle a numero, fra cui `modalfrost` (la smerigliatura dei modali, 1..6, R39 · FY-82), `nestedveil`, `nestedlightveil`, `nestedshadow` e, per il viaggio,
  `travelclear` (quanto nitido entra nella mescola a moto pieno, 0..1), `travelbend` (di quanto cresce lo spostamento
  della lente, 0..3) e `travelneck` (per quanta parte del viaggio il collo nasce e muore, 0,05..0,5));
  per il **carattere del viaggio del piano flottante** (F3.9, agganciato al palco da F3.10) le varianti
  `journey=off|gentle|half|apple` (niente, un quarto, a metà, come il render di Apple; di serie `half` col rigonfiamento
  di Apple) e `finger=on|off` (la luce del dito: il bagliore della pressione che ha fatto partire il viaggio riempie il
  vetro toccato, di serie `on`), e i numeri `travellight` (quanto il velo va verso la luce al colmo, 0..1),
  `travelglow` (l'alone che prende il posto dell'ombra, 0..1, di serie **0,15 senza tocco** sulla tavola S5bis
  scelta da Alessio il 17 novembre 2026, pieno col dito e dimezzato al buio), `travelfrost` (di quanto cresce il raggio della
  smerigliatura, 0..4), `travelswell` (il rigonfiamento in frazione del lato corto, 0..0,3) e `travelfinger` (quanto del
  bagliore del tocco il vetro si porta nel viaggio, 0..1). Valgono solo sul palco del contenitore: menu e Fluid-physics
  fuori dal piano non li leggono),
  `liquidProfileKnobs` le elenca e `liquidProfileTuning` dice quali sono in vigore. Le alternative alle scelte di serie restano lì: la smerigliatura `frost=wide` (la C, larga e
  mista) e `frost=mid` (la M, 8 dp) accanto alla D di serie (`frost=ios26`), il bordo scuro della tavola
  (`darkedge=faint`), l'ombra corta (`shadow=ios27`), il velo scuro dei grandi uguale a quello dei tasti
  (`darklarge=same`), il vetro annidato com'era prima della sua regola (`nested=off`), e tutta la combinazione di
  prima delle scelte (`profile=before`). Servono a **fotografare le varianti sul dispositivo** prima di scrivere un numero nel
  profilo, ed è per questo che la galleria le espone (`gallery.tune`, e la pagina «Materiale»): non sono un modo di
  dare a un'app un vetro suo. **Solo in una build di debug**, come il livello simulato; senza manopole il profilo è
  quello di serie, e il disegno è identico al pixel (`GlassLiquidTuningTest`, e le immagini di riferimento del banco).

I conteggi, come `totalCaptures`, contano solo ciò che nasce **dopo** l'accensione di `enabled`: si accende prima di
aprire la schermata da guardare.

### I limiti dichiarati oggi

- **A contrasto standard, sopra un fondo del tono opposto al tema, il testo si leggeva peggio di prima: è chiuso con
  l'adattività.** Il velo nuovo, tarato per lasciar passare lo sfondo, faceva scendere sul banco il rapporto fra inchiostro
  e corpo sotto 4,5:1 (nel tema chiaro su nero la capsula flottante 4,92 → 3,76, il modale 5,26 → 3,79, la card 5,57 →
  3,78; nel tema scuro il modale su un grigio medio 5,63 → 3,72). Con il lato e l'inchiostro che seguono lo sfondo e il pavimento
  del velo, la stessa tabella rifatta (`artifacts/liquid-glass/bench/f2-3/contrasto.md`) dà ogni riga sopra soglia, minimo
  5,57:1; con la tab bar che gira e i grandi che scuriscono (`bench/f2-3b/contrasto.md`, 48 righe) ogni riga resta sopra,
  minimo 5,04:1. Il criterio è «ogni riga sopra soglia», non «non peggiore di prima»: alcune righe del tema scuro scendono
  rispetto a prima (la capsula su nero da 14,81 a 10,18) e due del tema chiaro sopra la foto (il menu da 6,37 a 5,26, il
  pannello da 6,38 a 5,04). **Resta**: un vetro che tiene il lato del tema (un `glassSurface` dell'app, le card, i vetri annidati) si serve
  del velo e dell'inchiostro del tema; il margine lì è quello della tabella, non di più. Un pannello grande coperto a metà da
  nero non ha un inchiostro che regga le due metà del corpo (come in iOS). A contrasto medio e alto
  il vetro torna alla pellicola densa, come prima.
- **Difetti noti dell'adattività, visti sul tablet (S3) e non chiusi.** Senza promesse di data. **In correzione in questo
  giro**: in tema scuro la barra in alto non si adatta (la sonda della striscia non si monta, `FluidScreen.kt`), quindi il
  titolo bianco sta su una striscia ancora chiara per circa 0,7 s quando passa un contenuto chiaro; e scorrendo in fretta
  la barra e la tab bar possono girare due volte in poco tempo (la tab bar, sopra un riquadro scuro veloce, resta circa
  0,7 s con le icone grigio su grigio). **Limiti**: a metà copertura nessun inchiostro regge le due metà di un grande (il
  limite lo ha anche Apple); `Classic` in tema scuro sopra una foto chiara ha i tasti in testa a 1,85:1, perché con
  `Classic` e sotto Android 13 il vetro non si adatta e questo caso è fuori dall'adattività. **Costo**: scorrere una lista
  sul vetro nuovo costa più del vetro di prima, soprattutto sulle foto: sul Tab S9, a freddo e con più corse alternate, il
  19–26% di fotogrammi lenti contro circa il 12% di `Classic`; fra F2.5b e S3 non è peggiorato. Aspetta la fase di
  ottimizzazione (lo scorrimento annuncia un cambio dello sfondo a ogni passo).
- **Il vetro annidato sul tablet.** In un foglio di vetro scuro (pagina «Materiale», scena `nested`) il tasto scende
  da 84 a 61 sopra un foglio a 40; nella notifica di vetro della radice la chiusura sta a 48 sopra la card a 35 (75
  senza la regola). Nella notifica **piena** di «Avvisi con azione» (l'host senza fondo) i tasti campionavano il fondo
  vuoto: una cattura senza operazioni, che la piattaforma non disegna, quindi niente corpo con la smerigliatura di
  serie e con quella di mezzo (il margine della cattura, `max(0, sfocatura − banda della lente)`, era zero), il velo
  pieno sopra il niente con una più larga, e nessuna regola dell'annidato perché la card non era un vetro. Corretto in
  F1A.13: la cattura apre sempre con un'operazione, e la card piena pubblica il suo colore (in scuro tasto 67 e chiusura 65 sopra la card a 56, col suo verde, con D, M, r12 e C; 87 senza la
  regola; in chiaro 240 e 238 sopra 233; il banco, scene `gusto/annidato-opaco-*`, dà gli stessi numeri). Un tasto di vetro
  su un contenuto opaco **senza** fondo e fuori da ogni pannello (il foglio a schermo intero) ha ora il velo pieno con
  ogni smerigliatura, come una lastra sulla pagina: prima, con quella di serie, era il solo filo. Dopo la correzione il
  tasto nella notifica piena sta a 65–67 su 56 in scuro e a 240 su 233 in chiaro, nel foglio `Liquid` a 61 su 40, i
  controlli fratelli di un pannello che esporta a 62 su 48; il test strumentato `GlassNestingInstrumentedTest` compone
  i quattro alberi e passa 5 su 5. **Limiti noti**: nella notifica **di vetro** in chiaro il corpo del tasto è uguale al
  pannello (239,9 su 240,2) e lo staccano solo filo e ombra (assegnato all'adattività, F2); il composer di
  `engine-ai-ui` cabla i suoi controlli con lo stesso schema e **non è stato visto**: dalla F3.2b è nella pagina «Assistente» della galleria, da riprendere (dalla F3.2e la capsula è un pannello del contenitore che esporta lo stesso materiale).
- **Il profilo di serie è stato visto su un solo dispositivo, un Tab S9.** In due sessioni (S1-ter, con la combinazione
  di prima delle scelte; S2-pre, con quella di serie) e dopo il giro di correzione: nessuno shader rifiutato, il
  riscaldamento in 7,7–8,1 ms di filo principale dopo il primo fotogramma; il bordo del tasto tondo e della capsula
  combacia col banco entro pochi livelli nei due temi (sul tondo scuro il picco del filo è +95 in alto contro +93, +70
  sui fianchi contro +60, +102 in basso contro +102; in chiaro la riga scura −50 contro −42, un pixel più in fuori); i
  fogli, le card e i controlli scuri hanno corpo 42, 43 e 38 e testo secondario a 6,2, 6,1 e 6,6:1 (con le
  zone misurate dopo la correzione del vetro annidato, 5,9:1, un decimo sotto 6:1); l'ombra sotto i grandi è quella del
  banco (−16 a ridosso, −10 a 16 dp) senza rettangoli; l'indicatore da 26 dp non ha anello; l'anello di luce dopo il
  riciclo di una lista e il ritorno dallo sfondo coincide con gli angoli, 0 pixel cambiati nel foglio; a 32 e a 30
  simulati l'app non cade e non prova shader; sopra il contrasto di sistema medio e alto le lastre tornano la pellicola
  densa. Visti lì anche i difetti: la barra fra le pagine resta **un fotogramma senza vetro** quando arriva (6 volte su
  6, nei due temi di sistema) e il materiale **cambia a vista** fra riposo e viaggio, tutti e due chiusi nella 4.0 (un
  materiale solo fermo e in viaggio; una decisione sola per il passaggio di consegne: sotto); sul tema chiaro il bagliore
  del dito porta la faccia al bianco pieno, come quello di prima; la **tab bar scura è più chiara della 3.1.2** (corpo
  71 contro 47) e la smerigliatura di serie dietro una tab bar **lascia più contrasto di iOS 26** (deviazione standard
  del testo 19,0 contro 10,2: pareggiarla chiederebbe gli 8–9 dp della manopola `frost=mid`, ed è la conseguenza della
  scelta «4,5 dp dappertutto»; resta com'è, si riguarda con il bordo dello scorrimento); in fondo ai pannelli grandi la
  lente prende l'ombra della lastra (1–2 livelli di serie); un foglio scuro a filo dello schermo aveva in fondo una
  banda di circa 24 px più scura, che alla chiusura della terza fase non c'è più. Tutto il resto di ciò che questa sezione dice dell'aspetto è misurato sul banco
  (`tools/glassbench`), che rende sul PC con Skia gli shader veri dalle scene scritte dalla ricetta; nel profilo di
  serie 22 delle 34 misure con un intervallo di Apple ci stanno dentro e le 12 fuori hanno ognuna la scelta o il limite
  della misura che la spiega (`artifacts/liquid-glass/bench/f1a-chiusura/misure-contro-bersagli.md`). **Non visti**:
  la destra-sinistra di tutto il sistema (con la sola impostazione di sviluppo l'app non si gira: si è misurata solo la
  barra specchiata), la sezione `set` della pagina «Icone», il foglio a schermo intero in chiaro, l'ombra che cresce
  premendo, il fotogramma `Liquid` di una forma che poi passa a `Classic`, il ritaglio al 98% sull'angolo dei grandi
  misurato in numeri, le bande sul gradiente del corpo, i colori su uno schermo a gamma larga, un Android 13 o più
  vecchio vero e un dispositivo diverso dal Tab S9 (l'S25 è della fase S5). Visti dopo il giro di correzione: due
  bagliori insieme (ognuno col suo punto luce), la comparsa con `intensity` (filo e corpo dal primo
  fotogramma) e la pressione di un tasto (± 5 livelli a fotogramma, nessun lampo).
- **Un'app che dipende da una ottica scritta per nascondere lo sfondo ne ottiene un poco meno della 3.x.** Fino alla
  R38 il pannello del lettore di Fluidify (`Modal`, `blurScale` 7) usciva a 11,5 dp di smerigliatura contro i 17,5 della
  3.x, e la scheda del titolo (`Modal` di serie con una pellicola sua) a 4,5 contro 8,75 (`tavole/f1a/compatibilita.md`).
  Dalla R39 (FY-82) i modali hanno la smerigliatura loro: il pannello del lettore sale a circa 15 dp, la scheda del
  titolo a 11,7 dp (più della 3.x). Una schermata che dipende da copertine nascoste può ancora tenere `Classic`; su
  copertine vere non si è guardato.
- **I tasti di vetro dell'assistente restano alla misura vecchia.** In `engine-ai-ui` il dock ha tre
  `FluidGlassIconButton` con l'icona a 22, 22 e 20 dp, nell'accento; il composer, tondi da 40 dp con l'icona a 20 dp,
  nell'inchiostro del testo salvo l'azione principale (l'invio nell'accento, la fine dell'ascolto in rosso). Le barre
  vicine hanno 26 dp in inchiostro. Nessuna icona Material nei componenti vale per `engine-ui`, `engine-ai-ui`,
  `engine-richtext` e la galleria, non per `engine-wear` (`FluidWearList` tiene `Icons.Rounded.Refresh`).
- **L'ombra di una superficie fisica si vede solo dentro il suo nodo.** Col materiale nuovo l'ombra è nel corpo, e il
  layer del vetro è ritagliato sul nodo: un nodo stretto attorno alla sagoma la taglia. I palchi dell'engine grandi
  quanto la finestra la contengono, e la barra fra le pagine allarga il suo nodo; un'app che mette `fluidPhysicsSurface`
  su un nodo della taglia della forma lo deve allargare (o lasciare la superficie su un palco).
- **Le trasformazioni costano di più della 3.x** (misurato sul Tab S9, `dumpsys gfxinfo` e fotogrammi lunghi dentro i
  viaggi, contro la 3.1.2 nella stessa sessione). Il menu «Ordina» che nasce da un tasto: la stessa quota di fotogrammi
  lunghi (16% contro 18%), tempo mediano del fotogramma 15 ms contro 12, GPU al 90° percentile 9–10 ms contro 4; i menu
  che si espandono appena di più. Molto di più le trasformazioni contestuali: il gruppo di tasti che diventa menu (32%
  di fotogrammi lunghi contro 4%), il menu contestuale (26% di fotogrammi in ritardo per `gfxinfo`, contro 4,7%), la
  card che diventa foglio (26,7% contro 13,1%). In F1B la superficie che viaggiava catturava la pagina a piena
  risoluzione insieme a luce e contorno. Dimezzando tutta la catena il gruppo tornava al 3,4%. F7.3 riduce il solo campione filtrato e conserva la finitura alla risoluzione del nodo. La verifica dei tempi richiede lo stesso lotto sul tablet. Il costo di una pagina piena
  di vetro e su un'altra GPU non è misurato.
- **Difetti aperti visti sul tablet** (sessione di chiusura della terza fase, e le fasi dopo): il collo breve (16–33 ms)
  quando due pezzi si riuniscono (quello fra due pezzi che si separano dura ora 91–121 ms, e la **banda d'ombra** sopra e
  sotto la vita, che c'era, **è chiusa**: sul tablet da −19…−21 a −2…−4 livelli in scuro, da −9…−14 a −1…−3 in chiaro, e sul
  banco da 4–6,5 livelli a meno di 1 su un tasto); il costo delle trasformazioni
  contestuali (sopra); sul tema scuro il clic lungo su «Azione» che cambia corpo in un fotogramma (il bagliore della
  pressione sparisce al passaggio di consegne, come nella 3.1.2); il bordo doppio di «Ordina» nei primi 110 ms circa;
  una riga debole (1–2 livelli) per un fotogramma quando un tasto diventa due e quando un gruppo diventa menu; la
  pillola della tab bar premuta, che a pressione zero non è identica a quella a riposo (sul banco +7 livelli sul testo
  chiaro, −3 sulla foto; sul tablet +14 in scuro); al bordo della lente della goccia sopra il testo una mezzaluna
  specchiata, dalla piega del campo che al bordo ha pendenza infinita; nella pagina «Parità» l'ombra sotto il pannello
  di Fluid-physics più scura di 12 livelli. **Aperti da ciò che la fase adattiva ha trovato**: l'ombra di un pezzo a
  sfocatura stretta (`glassShadowPiece`: angoli puntiformi sotto mezza sfocatura, errore fino a 0,29 sui tondi grandi e circa
  0,2 con l'ombra corta su un tasto), la parte comune a lente di due pezzi sovrapposti (−4…−6 livelli) e l'ombra della goccia
  (`GlassShadowMaskRing`, stesso rapporto di cadute, non misurata), che vanno a F3.3; la cucitura verticale di un fotogramma
  del collo e i viaggi interrotti o invertiti, non ripresi sul tablet. **Aperti sull'adattività**: i numeri del filtro, i tempi
  del giro e la profondità del vetro dei grandi e dei piccoli girati sono **scelte di Alessio, fatte sulle riprese di S3**
  e di serie dalla 4.0 G1: il giro svelto (`swift`; dalla F7.33b i tempi di Apple, `ios26`) con l'attesa di 200 ms, le soglie 0,45 e 0,62, il velo scuro dei
  piccoli a 0,39 (il tasto girato sul nero a ≈43 invece di 55; cambia con lui il vetro scuro dei piccoli sul tema scuro).
  **La profondità dei grandi** (`darklargealpha`): 0,89 (come Apple, 48 sul nero pieno) portava il testo secondario
  del foglio scuro a 5,60:1 sulla pagina scura e 5,44:1 sul fondo del tablet, sotto il vincolo di 6:1, e schiariva anche
  fogli e card del tema scuro; **è 0,63, scelta di Alessio sul tablet il 2026-11-16** (0,5 / 0,63 / 0,89: corpo sul nero 27 /
  34 / 48, testo secondario 7,45 / 6,87 / 5,69:1 misurati sui pixel; tabella sul banco in
  `artifacts/liquid-glass/bench/f2-g1/contrasto.md`). Le manopole sono `fliptime`, `flipwait`,
  `flipon`, `flipoff`, `flipdwell`, `flipscroll`, `flipby`, `flipcover`, `darkveilalpha`, `darklargealpha` ed `edgedim`
  (`gallery.tune`). Misure sul tablet col velo di prima, 0,5: il pop-up dei
  grandi faceva 116 / 83 / 70 / 27 al 25 / 47 / 74 / 100% di nero (Apple 111 / 89 / 61 / 48), quindi sopra il nero pieno scendeva
  a 27 contro 48 (con 0,63 sono 34, sul nero pieno), e a metà copertura il soffitto del velo scuro lo tiene più chiaro; per il vetro girato, 74 su 255 contro
  43 di Apple, che è una misura e non una scelta fatta. **I numeri dei grandi non si leggono dal banco**: il suo modello
  non ha la ricetta del pop-up (il banco dà 110 / 110 / 69 / 27 agli stessi quattro livelli di nero, e il «110 contro 89 al
  47%» che si leggeva qui era un numero del banco, non del tablet); da ricontrollare in F3. Aperti anche: i difetti noti dell'adattività, nei limiti dichiarati più
  su. `Clear` non ha ancora un componente che lo posi (F3.2). **Chiusi dopo l'ultima stesura di questa scheda**: a
  pagina ferma una `FluidScreen` col bordo dello scorrimento non disegna più niente (0 fotogrammi in 8 s sul tablet su
  Materiale, Icone e scorrimento; chiuso da F2.3c, che fa contare ogni lettura a vuoto verso il tetto dei tre
  ritentativi); il confronto del banco con le immagini di riferimento, tasto tinto compreso, è stato rifatto dopo F2.5b e
  F2.3c (38 su 38). **Chiusi sul bordo dello scorrimento** (F2.5b e F2.3c; vedi [schermata.md](schermata.md)): in basso la
  tab bar rifrange il contenuto sfumato, non la pagina cruda; il bordo in basso segue la tab bar quando si piega a 52 dp
  (21 px, cioè i 10 dp della piega); la striscia della pagina che esce, tornando indietro, resta su di lei finché esce;
  lo scurimento sul contenuto scuro si è visto sul tablet (×0,723 in cima, ×0,799 al bordo dei tasti; Apple ×0,70–0,72 e
  ×0,8); la riga di testo dietro la metà bassa dei tasti sulle foto sature è a 7,4–8,4% di contrasto contro l'8% di Apple
  (sul banco); la tab bar della chrome gira su ogni pagina e la barra in alto decide una volta sola per striscia, titolo e
  tasti (F2.3c). **Ancora aperto**: la diagnostica conta le strisce fra le superfici `classic` (per contarle a parte c'è
  `FluidGlassDiagnostics.liveScrollEdges`). Confermati sul tablet nella sessione finale della
  fase: la notifica con la larghezza ferma e un bordo solo (nell'angolo, in uscita, restano due o tre contorni per
  circa 60 ms), l'etichetta e l'icona della scheda scelta col contrasto alto (8,8:1), il segmentato che cambia aspetto
  una volta sola, l'indice di sezione che non fa più scorrere la pagina, il disco del tasto indietro fra due pagine,
  l'ombra del foglio dipinto attorno al foglio. **Non corretta**: l'icona di partenza doppia nella pillola, per un
  fotogramma a ogni cambio di scheda (c'era già nella 3.1.2). In più: alla chiusura del menu contestuale la pagina
  cambia velo in un fotogramma (c'era già nella 3.1.2); l'etichetta sotto la pillola premuta, in scuro, è a 2,9:1.

### Il vetro dipinto

Un foglio (`FluidSheet`) o un avviso (`FluidAlert`) fuori da un `FluidGlassModalHost` stanno in un'altra finestra di
piattaforma, dove non c'è niente da catturare, e il loro vetro è **dipinto**; lo stesso per `fluidStaticGlassSurface`,
che un'app usa in quelle finestre. Dalla 4.0 il dipinto non ha numeri suoi: si calcola dalla ricetta di serie di un
pannello modale (`GlassPaintedProfile.kt`) con le formule degli shader, quindi è lo stesso vetro del materiale nuovo
in tutto ciò che un colore pieno può essere.

- **Il corpo** è il colore pieno che il vetro vero ha sopra la pagina del tema (`colorScheme.background`) sotto lo
  scrim: il velo con il suo ispessimento, la tinta, l'ombreggiatura verso il contorno. Su una pagina uniforme è esatto;
  su una foto o su un testo il vetro vero cambia e il dipinto no, ed è la differenza dichiarata: un dipinto non finge
  una pagina sfocata, e dal foglio non si legge più, nitida, la pagina dietro (prima il contenitore era la superficie al
  92%). Il corpo del foglio lo dipinge il contenitore, che copre anche la maniglia.
- **Il bordo**: sul chiaro il filo scuro sul perimetro e la riga chiara con l'alone in alto e in basso, sullo scuro il
  filo chiaro e il riflesso, le stesse formule della luce su tratti della sagoma rientrata; il bordo del foglio comincia
  alla sua cima, sopra la maniglia.
- **L'ombra** è quella del vetro (`glassShadow`, le due maschere della ricetta).
- **Annidato**: un vetro dipinto dentro un foglio o un avviso dipinti si posa come un vetro annidato (meno velo e meno
  ombra), sopra il corpo del pannello e non sopra la pagina.
- **Lo scrim** dei pannelli dipinti è quello dei modali di vetro: nero al 12% sul chiaro, al 20% sullo scuro
  (`GlassPaintedScrim`, da cui legge anche `FluidGlassModalScrim`). Nella 3.x il foglio di piattaforma aveva un nero al 42%
  e l'avviso il velo della `Dialog`. Un vetro dipinto **sulla pagina** (fuori da un foglio o da un avviso dipinti) non
  ha scrim sotto: si calcola sopra la pagina del tema.

**Quando un'app vede il dipinto.** Solo **fuori da un host**. Il caso normale di un'app dell'engine ha un
`FluidGlassModalHost` alla radice, e lì `FluidSheet` e `FluidAlert` non aprono una finestra: sono i modali di vetro
dell'host, col vetro vero e lo scrim dei modali (12/20%, invariato dalla 3.x). Il foglio di piattaforma
(`ModalBottomSheet`) e la `Dialog` dipinti compaiono in un'app senza host, o per un avviso chiesto con
`inHost = false`; e `fluidStaticGlassSurface` ovunque un'app lo metta. Col materiale nuovo il foglio di piattaforma
passa dal 42% allo scrim unico, l'avviso dal velo della `Dialog` allo scrim unico; con `Classic` o sotto Android 13
tornano il 42% e il velo della `Dialog` (anche se il modello cambia con l'avviso aperto). Nella galleria, che ha l'host
alla radice, il dipinto si vede nella pagina «Vetro dipinto» (`--es gallery.page painted`).

**Sceglie il materiale come ogni altro vetro** (`paintedGlassTakesLiquid`, chiesto da `fluidStaticGlassSurface`,
`FluidSheet` e `FluidAlert`): con `FluidGlassModel.Classic`, sotto Android 13 o con le sorgenti delle lastre rifiutate
il dipinto è **per intero** quello della 3.x (i suoi gradienti, il contenitore del foglio al 92% da cui si legge la
pagina, lo scrim e il velo della `Dialog` di prima, nessuna ombra del vetro). Il dipinto Liquid segue le impostazioni
del materiale. A contrasto aumentato il velo del profilo si ispessisce e il bordo si fa più netto anche nel foglio.

**Come si verifica in un'app.** Nel codice: nessun foglio o dialogo con uno scrim proprio (`grep -n "scrimColor\|setDimAmount"`)
o un fondo traslucido scritto a mano al posto di `fluidStaticGlassSurface`. A schermo: un foglio di piattaforma e un
foglio dell'host abbassano la pagina dello stesso tanto, e il filo del foglio è lo stesso dei tasti; con `Classic` il
foglio è tutto quello della 3.x. *Se non va*: un foglio ibrido (corpo nuovo con l'ombra di prima, o il contrario) vuol
dire che qualcuno ha scritto il dipinto a mano invece di passare da `fluidStaticGlassSurface`.

### Per chi tocca il materiale

Le regole, con il perché e il test che tiene ciascuna, sono in [regole.md](../regole.md): le sezioni della 4.0 «Il
materiale nuovo: …», «Un materiale solo: …», «Il vetro dipinto e lo scrim: …» e «Gli shader del vetro: …». In breve:

- **un materiale solo**: ogni strada del vetro passa da `glassRecipe`, e un profilo derivato (pillola, goccia, dipinto)
  si scrive con `copy` dal profilo che riceve, dichiarando i soli numeri che lo distinguono: `GlassRecipeParityTest`
  legge i tre file e fallisce su un numero nuovo non dichiarato;

- **il vetro di prima non si tocca.** Tutto ciò che segue l'`if` di `glassSurface` è il ripiego e deve restare identico
  al pixel; un cambio d'aspetto lì è un cambio per ogni dispositivo sotto Android 13;
- **la scelta del modello sta in un posto**, `resolveFluidGlassModel`, pura, e ogni sua ragione ha un motivo nella
  diagnostica (`glassModelReason` deve dare la stessa risposta: un test le confronta su tutta la tabella);
- **i numeri di gusto vivono solo nel profilo**, e **le scene del materiale nuovo escono dalla ricetta**, mai da
  uniform ricopiati a mano: un numero ricopiato descrive un'intenzione, non ciò che l'engine disegnerà;
- **una sorgente AGSL nuova si registra** nell'elenco della sonda (`GlassShaderSources`), e se è del materiale nuovo in
  una famiglia del riscaldamento; passa dal lint delle sorgenti (che ferma le parole riservate: `flat` ha tenuto
  Fluid-physics al livello `Balanced` per tutta la 3.x) e da `glassbench.py check` prima di consegnare;
- **la lambda di `record` dipende solo dal proprio layer** (l'ombra nuova lo rispetta, e ha il test che la riesegue), e
  uno shader condiviso si configura subito prima di disegnare, mai prima in un pennello tenuto pronto;
- **nel disegno di una lastra ferma non si alloca**: ricetta, ingressi del disegno e piano del campo riscrivono
  contenitori che la superficie tiene; l'unica cosa che si rifà a ogni cambio di uno stato del corpo è l'ultimo anello
  della catena, perché un `RenderEffect` non si modifica;
- **il margine della cattura resta fermo**: comparsa e intensità passano dalla mescola e dagli uniform, mai dal raggio;
  la qualità scala il raggio, ma il margine si calcola a qualità piena e non si muove;
- **il ritaglio resta hardware**, un rettangolo arrotondato (al 98% per le lastre raccordate): mai un path.

## Come si compone un pannello (cosa vede ogni pixel)

```
 sorgente (registrata)      pannello glassSurface                      ciò che si vede
 ┌────────────────────┐     ┌─────────────────────────────────────┐
 │ corpo della pagina │ ──▶ │ 1 cattura (rigioco nelle mie coord.)│
 │ + sfondo OPACO     │     │ 2 vividezza  saturazione × 1,6      │
 └────────────────────┘     │ 3 sfocatura  2,5 dp × blurScale     │ ──▶ immagine piegata al bordo,
                            │ 4 lente      SDF della mia sagoma   │     tinta, filo di luce,
                            │ 5 tinta · bordo speculare · ombre   │     ombra che stacca
                            └─────────────────────────────────────┘
```

1. **Cattura.** Il pannello rigioca la registrazione della sorgente, traslata di dove sta lui. Una barra e un
   tasto tengono quindi **la stessa immagine**, non due schermate indipendenti.
2. **Vividezza.** `colorControls(saturation = 1 + (vibrancy − 1)·intensità)`: il vetro concentra il colore
   che trasmette, e senza questo passo un pannello su una foto è plastica grigia. `vibrancy` vale 1,6 in tutti
   i ruoli. Cresce con l'intensità, non scatta (una barra che satura un fotogramma prima di sfocare «si annuncia»).
3. **Sfocatura.** Raggio di base × `blurScale` × intensità × qualità, poi la regola della taglia. È la parte
   più cara della catena.
4. **Lente.** Un campo di distanza della sagoma del pannello sposta il campione tanto più quanto più vicino
   al bordo: lo sfondo si **piega** dentro il perimetro. È ciò che identifica il materiale. Serve API 33 (AGSL).
5. **Tinta, bordo, ombre.** Una pellicola (`GlassTint.overlay`), un anello speculare illuminato da un angolo,
   un'ombra esterna che stacca il pannello dalla pagina. L'ombra interna esiste ma nessun ruolo di serie la usa.

Il testo, le icone e i badge appoggiati sopra **non fanno parte del materiale** e restano opachi al 100%.

## Il fondale: `GlassBackdropState` e come si registra una sorgente

**Cos'è.** Un *backdrop* è «ciò che sta dietro il vetro», ridotto a una registrazione: il sottoalbero
disegnato viene registrato in un `GraphicsLayer` e ogni pannello lo rigioca. `GlassBackdropState` è la
maniglia pubblica: espone `blurRadius` (la profondità di base della brina), `supported` (falso sotto API 31)
e `refractionSupported` (falso sotto API 33); la registrazione vera è interna. Non si costruisce a mano.

**Firma essenziale.**

```kotlin
@Composable fun rememberGlassBackdrop(blurRadius: Dp = DefaultGlassBlurRadius): GlassBackdropState
fun Modifier.glassBackdropSource(state: GlassBackdropState, frozen: () -> Boolean = { false }): Modifier
@Composable fun rememberEmptyGlassBackdrop(blurRadius: Dp = DefaultGlassBlurRadius): GlassBackdropState
@Composable fun rememberCombinedGlassBackdrop(behind: GlassBackdropState, inFront: GlassBackdropState,
                                              blurRadius: Dp = inFront.blurRadius): GlassBackdropState
val LocalGlassBackdrop      // GlassBackdropState? — il vetro che i controlli di questo sottoalbero rifrangono
@Composable fun currentGlassBackdrop(): GlassBackdropState   // LocalGlassBackdrop, o un backdrop vuoto
```

**Uso.** Il caso di un pannello fatto a mano (dal `sample`, `GlassOnGlassDemo.kt`):

```kotlin
val stage = rememberGlassBackdrop()
Box {
  // la sorgente: il contenuto che il vetro mostra, con il SUO sfondo opaco dentro la regione registrata
  Content(Modifier.fillMaxSize().glassBackdropSource(stage))
  // il pannello: fratello disegnato DOPO, mai dentro la sorgente
  Column(
    Modifier.glassSurface(
      state = stage,
      tint = GlassDefaults.modalTint(),
      shape = ContinuousCornerShape(FluidRadius.Sheet),
      role = GlassRole.Modal,
    ),
  ) { /* testo e controlli: opachi, non fanno parte del materiale */ }
}
```

**Comportamento.**
- `glassBackdropSource` va sul **corpo** scorrevole, **mai sull'intera schermata**: altrimenti le barre
  campionano se stesse. Il corpo deve dipingere il proprio sfondo opaco *dentro* la regione registrata: una
  registrazione di testo su trasparenza si rifrange in una macchia, e l'originale nitido ci si vede attraverso.
- Compone la sorgente **offscreen una volta** (`CompositingStrategy.Offscreen`): ogni pannello che la rigioca
  campiona un quadrato di texture invece di rieseguire l'intero flusso di operazioni del corpo (su un tablet
  erano le righe e i glifi ridisegnati ~otto volte per fotogramma: 300 ms di render thread).
- La sorgente si registra **sempre**, anche quando nessun pannello la sta leggendo. È il costo che conta
  (sezione «Il costo»). `frozen` ferma la registrazione mentre risponde `true` (contenuto che scorre, lancio).
- `rememberGlassBackdrop(blurRadius)`: chi passa un raggio proprio **non prende** il mezzo dp in più del
  riferimento 2,5 dp (2.12.0). Il valore è il raggio di base prima del moltiplicatore del ruolo.
- Uno stato `rememberCombinedGlassBackdrop` **non ha un layer proprio**: dice solo quali registrazioni
  impilare, dal fondo in su. `glassBackdropSource(combined)` e `glassContainer(combined)` non fanno niente.
- Senza fondale (`rememberEmptyGlassBackdrop`) un controllo tiene bordo, bagliore e risposta al dito: non è
  un caso d'errore, è un tasto su un fondo opaco che non ha niente da rifrangere.

### I due fondali di una pagina: corpo e canvas

`FluidScreen` registra **due** cose, e il perché è l'unico vincolo che non si aggira.

| | cosa contiene | chi lo legge | si legge da |
|---|---|---|---|
| **corpo** | tutta la lista scorrevole | la **chrome** in piedi *sopra*: barra, tab bar, modali, azioni | `LocalGlassBackdrop` / `currentGlassBackdrop()` |
| **canvas** | solo la lavata di colore (dalla R5 C9 senza motivo), dipinta e registrata **prima** della lista | le **card di contenuto** in piedi *dentro* la lista | `LocalFluidCanvasBackdrop` / `currentCanvasBackdrop()` |

Una card che campionasse il corpo campionerebbe una registrazione **che contiene se stessa**: feedback
ottico, l'unico artefatto del vetro che non si nasconde. Il canvas è chiuso prima che la lista esista, quindi
non può contenerne un pixel. `currentCanvasBackdrop()` è `null` quando la schermata non ha canvas, e allora
`FluidCard` e compagni disegnano l'opaco di sempre: chiedere `glass = true` dove non c'è niente da attraversare
non costa e non rompe niente. Dentro un modale o un foglio `LocalFluidCanvasBackdrop` è il materiale del
pannello e `LocalFluidCanvasIsGlass` è `true`: il contenuto sta su un vetro già tinto e già smerigliato, e
prende le ottiche «impilate» (`stackedContentOptics()`, `stackedContentTint()`), più forti, perché un tocco
leggero sarebbe indistinguibile dal niente.

`LocalGlassBackdrop` è `null` fuori da una chrome (pagina piatta, dialog in una finestra propria): i controlli
disegnano allora bordo e risposta al tocco senza fondale da piegare.

**Trappole.**
- Un `glassSurface` *dentro* la `LazyColumn` registrata campiona se stesso. Per un overlay di schermata usa
  lo slot `overlay` di `FluidScreen` (riceve il `GlassBackdropState` giusto) o lascialo opaco.
- Passare ai controlli sempre «lo» stato di pagina (`backdrop = stage`) va bene: dalla 2.13.0 sanno appoggiarsi
  da soli al pannello che li contiene.
- Un corpo senza sfondo opaco registrato dentro: macchia + testo nitido che trapela.

**Non usarlo quando.** Per una card dentro la lista non registrare il corpo: usa il canvas (`glass = true`).

**Versione.** `GlassBackdropState` e `glassBackdropSource` da sempre; `frozen` dalla 1.18; canvas e due
registrazioni dalla 1.5.0; `LocalFluidSurfaceSide` dalla 2.0.

## `glassSurface`: un composable diventa un pannello di vetro

**Cos'è.** L'unica porta d'ingresso del materiale: sceglie ottica (dal ruolo), tinta, bordo, ombre e le
manopole di costo, e le consegna a `drawBackdrop` (vedi [vetro-backdrop.md](vetro-backdrop.md)). Anche
`glassControlSurface` (tasti) e `fluidPhysicsSurface` (superfici che si trasformano) riusano le stesse ottiche
e la stessa formula della taglia, per questo un pannello a riposo e uno in viaggio sono la stessa lastra.

**Firma essenziale** (tutti i parametri: `api/vetro.md`).

```kotlin
@Composable
fun Modifier.glassSurface(
  state: GlassBackdropState,
  tint: GlassTint,
  shape: Shape = RectangleShape,
  edge: GlassEdge = GlassEdge.None,           // None | Bottom | Top: filetto della tinta dove tocca il contenuto
  falloff: GlassFalloff = GlassFalloff.Uniform, // Uniform | FadeDown (barra sotto la barra di stato)
  intensity: () -> Float = { 1f },            // 0 = vetro assente, 1 = materiale pieno
  role: GlassRole = if (falloff == GlassFalloff.FadeDown) GlassRole.Bar else GlassRole.Floating,
  optics: GlassOptics = GlassDefaults.optics(role),
  opticalDepth: () -> Float = { 1f },         // peso su lente, bordo e ombre; non su sfocatura e tinta
  pressed: () -> Float = { 0f },              // 0..1: approfondisce la lente senza ri-registrare
  exports: GlassBackdropState? = null,        // pubblica il materiale di questo pannello per altro vetro
  layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
  sampleOnce: Boolean = role == GlassRole.Content,
  resampleIntervalMillis: Long = 0L,
  frozen: () -> Boolean = { false },
  heldWhileMoving: () -> Boolean = { false },
  nestInContainer: Boolean = true,
): Modifier
```

**Comportamento.**
- **Senza `RenderEffect` (API < 31)** non c'è sfocatura né lente né vividezza: campionare lo sfondo darebbe
  alla barra una copia *nitida* della pagina, peggio che non campionarla. `glassSurface` ritaglia la sagoma e
  dipinge `GlassTint.fallback` (con lo stesso `edge`/`falloff`/`intensity`): un materiale definito e quasi
  opaco, non una trasparenza rotta. Su **API 31–32** restano vividezza e sfocatura, la lente no
  (`refractionSupported == false`).
- **Una sagoma che la lente non sa descrivere** perde la rifrazione e tiene sfocatura e vividezza (a monte
  sarebbe un'eccezione). `RectangleShape` vale «raggi zero»; le forme con angoli (`CornerBasedShape`,
  quindi anche `ContinuousCornerShape`) vanno tutte. Nel materiale nuovo una sagoma così resta `Classic`.
- `intensity` fa **arrivare il materiale come materiale** (salgono vividezza, sfocatura, lente, pellicola, bordo e
  ombra; nel materiale nuovo la smerigliatura sale per mescola, a raggio fermo), invece di un rettangolo finito che
  sfuma. Ma **il contenuto del pannello si dissolve con lui**: con valori frazionari e falloff `Uniform` il pannello
  compone materiale e contenuto in un `saveLayer` alla stessa alfa (`amount` ≥ 0,999: disegna e basta; ≤ 0,001: non
  disegna niente, contenuto compreso); `FadeDown` usa sempre il suo `saveLayer` con la maschera; il materiale nuovo
  dissolve il materiale da sé e il contenuto in un `saveLayer` suo, solo a metà strada. Un'etichetta che deve restare
  piena mentre il vetro arriva sta quindi **fuori** dal pannello, in un fratello disegnato dopo (la barra di
  `FluidScreen` fa così con titolo e azioni). Solo il ripiego sotto API 31 lascia pieno il contenuto. Su una
  **superficie grande** del vetro di prima meglio animare l'`alpha` del risultato finito; vedi «Il costo».
- `FadeDown`: forza massima in alto, a zero in basso, per una barra sotto la barra di stato — il bordo duro
  di una barra uniforme è la cosa più artificiale di una barra traslucida. Il pannello intero (vetro, tinta,
  bordo) sfuma insieme con una maschera `DstIn` **fuori** dal renderer (dentro verrebbe sfocata anch'essa e
  la rampa avrebbe un labbro morbido); la tinta finisce prima (da 0,55 dell'altezza) per non lasciare un
  labbro grigio. Con falloff `Uniform` e intensità piena non c'è nessun buffer in più.
- `opticalDepth` e `pressed`: un indicatore a riposo fonde il bordo; `GlassOptics.edgeFloor` tiene un minimo
  di bordo e ombra a profondità zero (altrimenti la sagoma scompare su un fondo chiaro).
- `layerBlock` trasforma l'intero pannello; il renderer inverte la trasformazione quando campiona, quindi
  la lente ha in mano lo sfondo che c'è davvero dietro. Con un `layerBlock` la scala di cattura resta 1.
- **Il bordo ha un solo colore per lato** (`glassRimRecipe`, interna): sul lato scuro è luce, bianco al 50%
  in `Plus`; sul chiaro è una riga **scura** (nero al 28%) in `SrcOver`. Girare il solo colore compila,
  gira e non disegna niente: un bordo scuro in `Plus` si somma a niente. Il profilo è quello dello shader:
  pieno dove la sagoma guarda in su o in giù, zero ai fianchi.
- **L'ombra esterna è del vetro**: nero al 16% sul chiaro, al 10% sullo scuro (`glassShadowColor`), per il peso
  del ruolo. Sul chiaro ombra e filetto sono *tutto* ciò che dice che la superficie galleggia; sullo scuro un'ombra
  nera su nero non fa niente e alza la pellicola.
- **Chiaro o scuro si decide in un solo punto**: `GlassDefaults.isDarkSurface()`. Legge `LocalFluidSurfaceSide`
  e, se è `null`, la luminanza di `colorScheme.surface`. La palette può mentire in un solo modo: un design
  fatto di *film* traslucidi mette il film in `surface` (un bianco al 10%), e `luminance()` ignora l'alfa: una
  app nera risulta chiara e ogni pannello prende il ramo sbagliato (barra che schiarisce una pagina già
  bianca). `FluidTheme` fornisce già `LocalFluidSurfaceSide`; chi ha un tema proprio lo dice una volta.

**Trappole.**
- `glassSurface` ha un nodo di vetro proprio: stare **dopo** la sorgente e non dentro di essa.
- Un pannello con `exports` pubblica **se stesso** (materiale, tinta e tutto): serve per far piegare a un
  controllo la barra e non la pagina sotto. Gli `exports` di uno scrim registrano a forza **piena**, perché il
  suo arrivo è un alpha: chi campiona quel composito resta scuro mentre lo scrim sfuma. Meglio campionare la
  pagina cruda e dipingersi la propria quota di scurimento.
- Il primo e l'ultimo fotogramma di vita di un nodo possono disegnare con i valori di default: su un pannello
  che arriva per alpha è un lampo a piena forza (misurato: un fotogramma a 190 di luminanza in una serie a
  214). Cancello: `drawWithContent { if (amount > 0.004f) drawContent() }`.
- Una `GlassOptics` scritta a mano passa da `sanitized()`: `blurScale` fra 0 e 16, `vibrancy` fra 0 e 3
  (non finito → 1), `pressedDepthBoost` fra 0 e 2, `backdropResolution` fra 0,1 e 1, ogni altro valore non
  finito è riportato a un valore sicuro. Un'altezza di rifrazione negativa fa campionare lo shader fuori
  dal proprio input e una alfa NaN avvelena tutta la catena: per questo si corregge, non si propaga.
- **Un pannello di vetro fatto a mano resta del lato del tema** (4.0). `glassSurface` non ha un contenuto suo, quindi
  non gira e non scurisce in continuo come il menu o il foglio dell'engine: sopra uno sfondo nero, sul tema chiaro,
  resta un vetro chiaro col pavimento del velo e l'inchiostro del tema, leggibile ma non come in iOS. Per un menu, un
  foglio, un pannello laterale, un pop-up si usano i componenti dell'engine, che il contenuto lo possiedono e lo fanno
  seguire al lato (vedi «Chi gira, chi scurisce e chi no»).

**Non usarlo quando.** Per un tasto usa `glassControlSurface`; per una sagoma che deve trasformarsi,
`fluidPhysicsSurface` (schede Controlli e Fluid-physics): lì si disegna il vetro in viaggio.

**Versione.** Dalla 1.4.0; `exports` dalla 1.4.0; `frozen`/`heldWhileMoving` dalla 2.10.0; `nestInContainer`
dalla 2.13.0; la regola della taglia dalla 2.12.0; il materiale nuovo (`Liquid`) dietro la stessa firma dalla 4.0.

## I ruoli: `GlassRole` e cosa riceve ognuno

`GlassRole` dice il **lavoro ottico** di un pannello; il colore è un'altra faccenda (`GlassTint`). Cinque ruoli,
e `GlassDefaults.optics(role)` restituisce per ciascuno un'istanza stabile e senza allocazioni. Numeri veri,
dal sorgente (`GlassMaterial.kt`), col riferimento di serie di 2,5 dp:

| ruolo | `blurScale` → raggio base | lente (altezza / spostamento) | cupola · dispersione | bordo (larg. · alfa) | ombra esterna (raggio · peso) | spinta da pressione | note |
|---|---|---|---|---|---|---|---|
| `Bar` | 5 → **12,5 dp** | 20 / 16 dp | no · no | 0,8 dp · 0,5 | nessuna | 0 | lo spostamento è *minore* dell'altezza: una barra è un foglio largo e basso, e uno spostamento forte farebbe ondeggiare il tetto dello schermo mentre sotto scorre una lista |
| `Floating` | 1,8 → **4,5 dp** | 19 / 29 dp | no · no | 0,8 · 0,6 | 20 dp · 0,7 | 0,35 | i numeri della capsula di Kyant: lo spostamento *oltre* l'altezza fa leggere un bordo spesso, il contrario (che aveva) è plastica |
| `Interactive` | 1,4 → **3,5 dp** | 10 / 14 dp | **sì** · **sì** | 0,8 · 0,55 | 12 dp · 0,5 | 0,6 | quasi chiaro: è la lente a identificarlo. Spostamento < 24 dp: una lente da 44 dp che ne sposta 24 si tira dentro ciò che è a un centimetro e si legge come un alone colorato |
| `Modal` | 3,5 → **8,75 dp** | 20 / 28 dp | no · no | 0,8 · 0,6 | 32 dp · 0,8 | 0 | fogli e avvisi che arrivano su una pagina ancora nitida |
| `Content` | 0,8 → **2 dp** | 18 / 22 dp | no · no | 0,8 · 0,5 | **nessuna** | 0 | `backdropResolution` 0,5; `sampleOnce` di serie |

In tutti: `vibrancy` 1,6, ombra interna 0 (nessun ruolo la usa), bordo a 90°.

- **`Bar`** — chrome da bordo a bordo, quieto. Raggio base ×5 perché è **l'unica** superficie con testo nitido
  che le scorre sotto da una pagina che non controlla: andare chiaro qui fu un errore, la cima di ogni
  schermata «perdeva». Non diventa però un riempimento: passati ~8 dp la pagina si media a un solo colore e
  non c'è più niente da rifrangere. È il ruolo di default quando `falloff = FadeDown`. Niente ombra: la barra è
  a filo con lo schermo.
- **`Floating`** — la capsula di navigazione, la superficie che si guarda più a lungo: trattamento pieno (smusso
  visibile, bordo lucido, ombra che separa da ciò che scorre sotto). Ruolo di default di `glassSurface` negli
  altri casi. L'usano `FluidFloatingTabBar`, `FluidFloatingCapsule`, `FluidSidebar`.
- **`Interactive`** — il controllo che cede sotto il dito e porta la lente più forte; cupola (centro che
  «gonfia») giusta solo su una superficie abbastanza piccola da leggersi come una lente (sotto ~40 dp è
  sbagliata anche lì); dispersione cromatica accesa — è l'unico posto abbastanza piccolo perché sette campioni per
  pixel valgano il costo. `glassControlSurface` lo usa con `buttonOptics()`; ne leggono anche la lente
  dell'indice di sezione e i tasti della barra di pagina. Chi non porta testo azzera la sfocatura al sito di chiamata.
- **`Modal`** — più profondo di una barra, più calmo di un controllo. Il 3,5 (e non 6) è voluto: a 6 la pagina
  dietro un avviso è un colore e l'avviso smette di stare *davanti* a qualcosa. Un modale **con scrim** non ne ha
  bisogno e lo dice: lo scrim stesso usa `Modal` con `blurScale = 1,5`, lente a zero, `sizeResponse = 0`, tinta
  nera al 20% (scuro) o 12% (chiaro), ripiego nero al 92%.
- **`Content`** — card e gruppi lista *nella* pagina, non sopra. È l'unico ruolo senza ombra, e non per
  sobrietà: il vetro di contenuto sta alla stessa profondità del testo accanto, e quando due card di una lista
  dicono entrambe «galleggio» la pagina diventa una pila di lastre sciolte. Tiene uno smusso corto e netto —
  un bordo, non una cupola, perché a quella taglia il bordo è tutto. Il raggio sta basso perché ciò che c'è
  dietro è una lavata già morbida: sfocarla di nuovo non compra niente e costa l'unica cosa che vale, il suo
  gradiente che si piega nel perimetro. Una cupola su 300 dp pieni di testo farebbe nuotare il paragrafo.

**Le ottiche derivate** (`GlassDefaults`):

| funzione | cosa è |
|---|---|
| `buttonOptics()` | `Interactive` con altezza 12 dp e `pressedDepthBoost = 24/14 − 1`: a riposo la lente di sempre (10 / 14 dp), **premuto** quella di LibrePods (12 dp di altezza, spostamento che sale da 14 a 24 dp). Solo `glassControlSurface` la usa di serie (3.0) |
| `stackedContentOptics()` | contenuto su **un altro pannello**: sfocatura 1,8 (4,5 dp), lente 14 / 18, bordo 0,6, `backdropResolution` 0,6. Tutti i numeri salgono, non scendono: il vetro di sotto è già tinto e smerigliato |
| `panelOptics(compact, overSharpPage)` | il pannello flottante. Base: sfocatura 2,5 (6,25 dp), lente 14 / 18, bordo 0,8 dp al 45%, **nessuna ombra interna**, ombra 18 dp al 36%. `compact`: lente 7 / 9. `overSharpPage`: sfocatura 3,5 (2,8 se anche compatto) |

**Un materiale per i pannelli (3.0).** Popover, menu contestuale, finestra che si espande, foglio, notifica,
callout, bolla dell'indice, menu che si trasforma: **un pannello flottante è un pannello flottante**.
Prima ognuno aveva i suoi numeri (la finestra sfocava 2,2 con un bordo da 1,1 dp, il popover 2,5 con 0,8,
la notifica e il callout la lente di `Modal`): messi accanto erano cinque vetri per la stessa famiglia e
nessuno era sbagliato da solo, era la somma che si leggeva. Se il tuo pannello non è nessuno di questi,
è il caso non previsto e si discute; se lo è, non si ritocca un numero nel suo file.
- **La lente è una misura assoluta, il pannello no.** 18 dp di spostamento su una finestra larga sono un
  bordo; sugli stessi 18 dp di un menu di due righe sono un terzo del pannello, e l'immagine ripiegata sul
  margine si stacca da quella dritta al centro: si vedono **due versioni** dello stesso oggetto nello stesso
  vetro. Per questo `compact` per un menu di poche righe.
- **Sopra una pagina nitida sale solo la sfocatura** (`overSharpPage`): il popover ha lo scrim che sfoca la
  pagina prima di lui, la notifica e il callout no. Non oltre ciò che la lente copre, perché il padding della
  cattura vale `max(0, sfocatura − altezza)` e deve restare zero in un viaggio di Fluid-physics.
- **Niente ombra interna insieme a un bordo speculare**: sono due trattamenti dello stesso millimetro di
  perimetro, e insieme si leggono come due bordi invece che come spessore.

## L'ottica: spessore, lente, sfocatura, dispersione, bordo

`GlassOptics` descrive «quanto è spesso il vetro» in termini fisici, in `Dp`, e tutte le distanze riguardano
il **bordo**, perché è lì che il vetro lavora.

| campo | significato | note vere |
|---|---|---|
| `blurScale` | moltiplica `GlassBackdropState.blurRadius` | il raggio finale è `base × blurScale × intensità × qualità`, poi la regola della taglia |
| `refractionHeight` | quanto in dentro dal perimetro si sente ancora la piega | altezza grande + spostamento piccolo = cupola dolce; altezza corta + spostamento grande = smusso netto. Apple sta intorno a altezza ≈ spostamento |
| `refractionAmount` | quanto lontano lungo la normale è trascinato il campione al bordo | cresce con la pressione: `× (1 + pressione × pressedDepthBoost)` |
| `depthEffect` | aggiunge un termine diretto al centro alla normale: la smusso diventa cupola | giusto su un controllo piccolo; su una barra larga farebbe nuotare il centro dello schermo |
| `dispersion` | separa il campione rifratto in sette lunghezze d'onda | solo su una superficie piccola, spessa e in movimento: su una grande costa sette campioni per pixel e si legge come una frangia. Si spegne sotto qualità 0,75 |
| `vibrancy` | moltiplicatore di saturazione | 1 = spento |
| `highlightWidth` · `Alpha` · `Angle` | l'anello speculare | angolo in gradi, orario dall'asse x positivo: da dove viene la luce (90° = dall'alto) |
| `innerShadowRadius` · `Alpha` | l'ombra interna, lo spessore visto dall'interno | tutti i ruoli di serie la tengono a zero |
| `shadowRadius` · `Alpha` | l'ombra esterna | |
| `pressedDepthBoost` | spostamento extra col dito giù, frazione di `refractionAmount` | |
| `edgeFloor` | quanto di bordo e ombra sopravvive a profondità ottica zero | zero (default) = comportamento di sempre |
| `backdropResolution` | frazione di risoluzione a cui la superficie elabora il fondale, *sopra* quella guidata dalla sfocatura | tenerla a 1 per tutto ciò che sta su **contenuto** (testo sotto una barra a mezza risoluzione è sbavato) |
| `sizeResponse` | quanto la regola della taglia vale per questa ottica (0..1) | 0 per lo scrim; default 1, aggiunto dopo la 2.11.0 |

**Perché «la leggibilità si compra col raggio, non con l'opacità».** Un'etichetta sul vetro si legge se ciò
che c'è dietro è *nascosto*, e ci sono due modi: nasconderlo (sfocatura) o coprirlo (tinta opaca). Coprirlo
trasforma il vetro in un riempimento grigio, e il materiale smette di esistere. Quindi la tinta resta bassa
(vedi tabella sotto: 30–56% di alfa per le pellicole di materiale) e il lavoro lo fa il raggio, dove serve: 12,5 dp sulla barra (l'unica con testo
nitido che le scorre sotto), 8,75 sul modale, 2 su una card sopra una lavata già morbida. Il principio ha però
un **tetto da due parti**, ed è la lezione dei giri di taratura — il raggio di riferimento è andato 8 → 16 →
2 → 2,5 dp, e il giro di mezzo è l'errore da non rifare: sopra circa **8 dp** un pannello smette di
trasmettere un'immagine e trasmette la sua *media*, e un pannello che tiene una media è un riempimento; tutto
il lavoro della lente sul bordo sta allora piegando un colore piatto in un altro colore piatto. L'ordine
delle ragioni: (1) il materiale è la **dislocazione** al perimetro e il filo di luce, non la brina — quindi il
raggio di base resta minuscolo e sale la lente; (2) le poche superfici che devono davvero nascondere
qualcosa chiedono un multiplo con `blurScale`; (3) la taglia può alzarlo fino a un certo punto (sezione
seguente) e non oltre. Il 2,5 dp è una taratura **a occhio**, chiesta così, calibrata anche contro il
catalogo di Kyant e contro Square, che atterra sullo stesso 2 dp. Il mezzo dp in più è il vetro «un filo più
smerigliato».

**Il film del vetro non è `MaterialTheme.surface`.** Una barra dello stesso colore del fondo non è un materiale
traslucido, è niente: su un tema AMOLED spariva. Il Liquid Glass è un materiale *chiaro e riflettente* che anche
in scuro si legge come un pannello più chiaro del fondo. `glassFilm()` (interna) parte da due grigi fissi —
`0xFFFAFAFA` sul chiaro, `0xFF4A4A4E` sullo scuro, quelli di Square, arrivati a mano contro lo stesso renderer — e
prende solo il **34%** della palette (`surfaceContainerLowest` sul chiaro, `surfaceContainerHigh` sullo scuro),
quanto basta per seguire l'accento senza che un tema AMOLED lo trascini giù fino al fondo da cui deve staccarsi.

## La regola della taglia (2.12.0)

Un pannello grande smerigliato come uno piccolo sembra un pannello piccolo ingrandito: il bordo piega l'immagine
di pochi dp su una superficie larga mezzo schermo, e lo spessore non si legge più. Quindi più il **lato corto**
cresce, più sfoca e più rifrange. La formula è una (`glassSizedOptics`), usata da `glassSurface` e da
`fluidPhysicsSurface`; nel morph conta la taglia della *sagoma*, non quella del layer che la ospita.

- **Guadagno** = smoothstep fra **64 dp** (zero esatto: è l'altezza della pillola di navigazione, che deve
  restare com'è; «zero», non «quasi zero») e **320 dp** (una finestra di alert, un gruppo lista a larghezza
  di telefono; sopra non cresce più). La smoothstep parte con pendenza zero: 64,0001 dp non fa uno scalino.
- **Al guadagno pieno**: sfocatura **×2**, altezza di rifrazione **×1,6** (mai oltre mezzo lato corto, dove lo
  shader satura; mai sotto l'altezza di base), spostamento al bordo **×1,8**. Con il riferimento di 2,5 dp:
  `Content` arriva a 4 dp, `Floating` a 9, `Modal` a 17,5; a 320 dp `Floating` ha 30,4 dp di altezza e 52,2 di
  spostamento, `Modal` 32 e 50,4 (`GlassSizeRuleTest` lo fissa).
- Questo **tende** la regola di sopra (oltre 8 dp si trasmette la media): è voluto per i pannelli grandi (il
  catalogo di Kyant tiene una finestra da 250–300 dp a 16 e 8 dp), ma oltre il doppio sarebbe l'errore del 16 dp
  un'altra volta. I tre massimi sono numeri di partenza **da giudicare su un dispositivo**, non verità; lo
  spostamento è il più delicato: se cresce più dell'altezza si stacca dall'immagine dritta e fa vedere due
  versioni dello stesso oggetto (il difetto «fisheye»).
- **Due vincoli che non si toccano.** (1) La sfocatura non cresce oltre la lente a profondità piena che la copre:
  il padding della cattura vale `max(0, sfocatura − altezza)` e deve restare zero anche mentre una sagoma
  cambia taglia (un padding che si muove sporca la cattura a ogni fotogramma). (2) **Sotto API 33, senza lente,
  la regola è spenta.** Il tetto `blurScale` 16 vale anche per il prodotto finale.
- Si esce con `GlassOptics.sizeResponse = 0`: lo scrim dei modali copre lo schermo senza essere un pannello
  grande, e sfocato fino alla media farebbe l'opposto del suo mestiere.

## La tinta: `GlassTint` e le pellicole di `GlassDefaults`

`GlassTint(overlay, fallback, hairline)`: `overlay` è dipinto **sopra** il fondale rifratto («tienilo basso: il
materiale deve trasmettere»), `fallback` sta al posto del fondale **sotto API 31**, `hairline` è il filetto sul
lato che tocca il contenuto (con `GlassEdge.Top`/`Bottom`: spesso 0,5 dp, minimo 1 px). Le funzioni di
`GlassDefaults` sono `@Composable` (leggono il tema); tranne `selectionTint`, tutte passano da
`forSystemContrast()`.

Nel materiale nuovo `overlay` conta secondo il quarto campo, `mode` (sezione «Due materiali», «Le tinte»): le
pellicole di famiglia qui sotto sono `Neutral`, e il loro `overlay` lo dipinge solo il vetro di prima (nel nuovo il
velo è del profilo); `tintedModalTint` e `panelTint(colour)` sono `Colored`; `selectionTint` e le pellicole sopra
una foto sono `Fixed`, e si dipingono com'erano. `fallback` e `hairline` valgono come prima in tutti e due. Alfa dal
sorgente (scuro / chiaro):

| pellicola | per cosa | `overlay` | `fallback` | `hairline` |
|---|---|---|---|---|
| `barTint()` | barre | film 0,40 / 0,44 | `surface` 0,95 / 0,96 | `onSurface` 0,16 / 0,10 |
| `floatingTint()` | navigazione flottante (viaggia su contenuto arbitrario: un po' più densa) | film 0,48 / 0,52 | `surface` 0,96 / 0,97 | `onSurface` 0,18 / 0,08 |
| `controlTint()` | controlli: quasi niente, ma tinta d'accento (film con il **20%** di `primary`, perché un bianco al 18% era di fatto niente e i tasti uscirono trasparenti con l'etichetta illeggibile) | 0,34 / 0,38 | `surface` 0,88 / 0,90 | trasparente |
| `selectionTint()` | la capsula che marca una scelta in una barra: appena percettibile, la scelta è già portata dall'accento della scheda sotto | bianco 0,12 / nero 0,08 | bianco 0,16 / nero 0,10 | trasparente |
| `contentTint()` | card e liste: l'unico punto in cui il film può tornare verso la superficie dell'app (regge paragrafi: lavata + film + testo sono un livello di troppo) | mix `surfaceContainerLow`/film (40%) 0,52 / 0,56 | `surfaceContainerLow` opaca | trasparente |
| `stackedContentTint()` | contenuto su un altro vetro: più densa di una card di pagina | film 0,30 / 0,34 | `surfaceContainerLow` | trasparente |
| `modalTint()` | fogli e avvisi | film 0,50 / 0,54 | `surface` 0,97 / 0,98 | `onSurface` 0,14 / 0,08 |
| `tintedModalTint(colour)` | una finestra che porta il colore della cosa da cui nasce | `lerp(base, colour, 0,78)`, alfa 0,72 / 0,76 | `lerp(base, colour, 0,82)`, alfa 0,97 / 0,98 | `lerp(base, colour, 0,30)` |
| `panelTint(colour?)` | la pellicola dei pannelli di `panelOptics` | `modalTint()` o `tintedModalTint(colour)` | | |

Il ripiego del **modale tinto** prende il colore quasi pieno (82%) perché sotto API 31 non c'è immagine da
trasmettere; la tinta no (78%): sopra questa quota il vetro smette di trasmettere e diventa un rettangolo colorato.
Il perché del 78: un menu contestuale si apre spesso sopra un'altra superficie satura, e un film timido perdeva
contro il colore che aveva dietro, tanto da sembrare non applicato. **Perché tingere il materiale e non la card
dentro**: una card colorata che si apre in una finestra neutra diventa una card dentro una card — due bordi,
due superfici — e il colore, che era l'informazione, finisce relegato in un rettangolo interno.

**Sopra una fotografia.** Il film di famiglia è un materiale *chiaro* per costruzione: anche in scuro schiarisce,
ed è ciò che fa leggere la barra come vetro su una pagina piatta. Sopra una copertina a tutto schermo fa il
contrario del suo mestiere (alza il pavimento proprio dove i controlli devono restare leggibili). Per questo
le tinte «sulla foto» sono **fisse e non derivate** (uno scrim non ha una palette da cui prendere, e derivarle le
farebbe ripassare dalla stessa rilevazione chiaro/scuro che una `surface` traslucida può ingannare):

| pellicola | `overlay` | `fallback` | `hairline` |
|---|---|---|---|
| `darkBarTint()` | nero 0,42 | `0xFF101012` 0,95 | bianco 0,12 |
| `darkFloatingTint()` | nero 0,48 | `0xFF141416` 0,95 | bianco 0,16 |
| `lightBarTint()` | bianco 0,56 | `0xFFFBFBFD` 0,96 | nero 0,16 |
| `lightFloatingTint()` | bianco 0,64 | `0xFFFDFDFF` 0,96 | nero 0,20 |
| `controlTintOnPhoto()`, braccio scuro | nero 0,50 | `0xFF141416` 0,95 | bianco 0,16 |
| `controlTintOnPhoto()`, braccio chiaro | bianco 0,60 | `0xFFFDFDFF` 0,96 | nero 0,18 |
| `paneTintOnPhoto()`, braccio scuro | nero 0,62 | `0xFF141416` 0,96 | bianco 0,16 |
| `paneTintOnPhoto()`, braccio chiaro | bianco 0,72 | `0xFFFDFDFF` 0,97 | nero 0,18 |

`barTintOnPhoto()` / `floatingTintOnPhoto()` scelgono il braccio dal lato (`isDarkSurface()`). Il braccio chiaro
è più denso del gemello speculare perché l'inchiostro scuro ha bisogno di più foto tolta di quanto ne serva alla
luce (le parti chiare di una foto sono molto più luminose di qualunque lavata scura, e sono loro a inghiottire
le lettere scure): nero 0,42 risponde a bianco 0,56. Misurato: per un'app sul chiaro sopra una copertina scura la tinta «di famiglia» dava
3,7:1 di contrasto (inchiostro scuro su grigio medio, sotto soglia), le tinte `…OnPhoto` 5,7:1. Il filetto si gira insieme (su una copertina
**chiara** l'overlay non ha più niente da fare e il filetto è la sola cosa che dice che una barra c'è). **Si usa
tutta la famiglia o niente**: una app che scurisce la barra e lascia la pillola ha costruito la giunzione che
voleva nascondere (`FluidFloatingTabBar`, la barra e la finestra che ne nasce devono essere lo stesso materiale).
`darkBarTint`/`darkFloatingTint` sono il braccio scuro e non guardano il lato dell'app (dalla 2.4.0 esiste il chiaro).

**Un tasto o un pannello sopra una foto (R39 · FY-67).** `controlTintOnPhoto()` è per un tasto di vetro sopra una
foto (il tasto «Indietro» o «Altro» sopra la copertina di un album), `paneTintOnPhoto()` per un pannello che porta testo
sopra una foto (un menu, una didascalia). Come le altre `…OnPhoto` scelgono il braccio dal lato, sono in modo `Fixed`
e seguono il contrasto di sistema. I numeri tengono il caso peggiore, la foto dello stesso colore dell'inchiostro
(bianca sotto inchiostro chiaro, nera sotto inchiostro scuro), senza contare la smerigliatura: tasto 3,55:1 sul
braccio scuro e 6,6:1 sul chiaro (≥ 3:1, è un segno grafico), pannello 5,6:1 e 9,4:1 (≥ 4,5:1, è testo). Il pannello è
più fitto del tasto perché porta lettere piccole. Un tasto le riceve con `tint` (`FluidGlassIconButton`, i due overload,
e `FluidGlassButtonGroup`; `null`, il default, è il `controlTint()` di prima); il menu morph le riceve con
`legibilityVeil = true` ([fluid-physics.md](fluid-physics.md)). Prova `R39FY67TintOnPhotoTest`.

## Il contrasto del testo sul vetro

Il vetro è fatto per trasmettere, e la trasparenza è la prima cosa che un utente che chiede più contrasto
non vuole: un'etichetta su una pellicola che lascia passare una foto si legge male a chiunque, malissimo a lui.
Il testo sul vetro si tiene leggibile con quattro leve, in quest'ordine:

1. **Il testo non è vetro.** Etichette, icone e badge restano opachi al 100%; il materiale è il contenitore.
2. **Il raggio** nasconde ciò che sta sotto (sezione «L'ottica»); non l'opacità.
3. **La pellicola** è la leva «locale»: per questo la tinta di una barra è più densa di quella di un controllo.
4. **Il contrasto di sistema** (Android 14+, Impostazioni › Accessibilità › Contrasto del colore): la pellicola e il
   ripiego salgono verso il pieno, il bordo si fa più netto.

**Cos'è.** `LocalFluidSystemContrast` (0 standard, 0,5 medio, 1 alto) lo mette `FluidTheme` leggendolo da
`UiModeManager.getContrast()` (`rememberFluidSystemContrast()`, che **si aggiorna quando l'utente lo cambia** con
l'app aperta; 0 prima di Android 14 e dove il servizio manca). `GlassTint.forContrast(c)` / `forSystemContrast()`
rendono la pellicola più densa; le tinte di `GlassDefaults` lo fanno da sole, una tinta scritta a mano **no**
(e neppure `selectionTint()`).

### Accessibilità del materiale Liquid

- **Trasparenza ridotta.** `FluidTheme` osserva `Settings.Global.disable_window_blurs` da API 31 e la preferenza
  `accessibility_reduce_transparency` su One UI («Riduci trasparenza e sfocatura»: su One UI 8 l'interruttore scrive
  solo lei, e `framework.jar` la dichiara `@Readable`). Non c'è un'API pubblica, e `isCrossWindowBlurEnabled` su One UI
  resta falso in tutti e due i casi. Il tema la rilegge anche quando l'Activity riprende e quando la finestra
  ritrova il fuoco: l'interruttore sta nelle Impostazioni, e la notifica dell'osservatore a un'app in sottofondo
  (congelata) può non arrivare. Un'app può chiedere lo stesso effetto con
  `CompositionLocalProvider(LocalFluidReduceTransparency provides true)`. Basta una delle due richieste. La
  ricetta porta la pellicola fissa, oppure il velo del profilo, almeno al 96% anche nella variante limpida.
  Chi disegna qualcosa di traslucido che non è una lastra dell'engine chiede la stessa risposta con
  `currentFluidReduceTransparency()` (F9.15: vero se l'ha chiesto l'app o il sistema; la Perla di Aria smette di
  piegare lo sfondo e si fa piena).
  L'intensità delle transizioni continua a governare quanto materiale viene disegnato.
- **Contrasto.** La ricetta Liquid segue il livello anche sui campi di più lastre, in viaggio e nei fogli
  dipinti. L'opacità è almeno 82% a contrasto medio e 92% ad alto. Le pellicole già più dense mantengono
  la loro opacità e il velo neutro scuro si avvicina al nero per far risaltare l'inchiostro chiaro.
  Ad alto contrasto il filo è largo almeno 0,85 dp e resta visibile lungo il perimetro.
- **Movimento ridotto.** Il tema applica la politica ridotta quando la durata animazioni di sistema è a zero.
  La pressione perde elasticità e flessione, e la lente in viaggio e la luce mobile si spengono.
- **Multi-finestra.** In split screen o in una finestra libera, alla perdita del fuoco il materiale percorre
  il 28% dell'opacità rimanente e la luce scende al 55%. Il contrasto richiesto e l'inchiostro conservano forza.
  A schermo intero e in picture-in-picture si applica la ricetta della finestra attiva.

**Numeri veri** (`FluidSystemContrast`, fissati in `FluidSystemContrastTest`):
- `veil(c)`: 0 a standard, **0,40 a medio**, **0,85 ad alto**, lineare fra uno e l'altro. Valori fuori scala o non finiti
  si riportano ai livelli (`level`).
- `overlay` e `fallback`: `a' = a + (1 − a)·veil` — una barra al 44% sale al 66% a medio e al 92% ad alto. Non
  il 100%: un pannello del tutto pieno smette di dire «vetro» e si scambia per una finestra rotta.
- `hairline`: fino a **×2,5** ad alto (a medio la parte che gli spetta), **mai oltre 0,7**, e uno che già lo supera non si
  abbassa; un bordo **trasparente resta trasparente** (una pellicola che non lo vuole non lo riceve).
- Il **colore** della pellicola non cambia: è lo stesso grigio, solo che copre di più. A standard `forContrast` torna
  la stessa istanza, bit per bit.
- **Il modo diventa `Fixed`** (4.0), qualunque fosse: nel materiale nuovo, col contrasto alzato, il vetro dipinge la
  pellicola densa di prima al posto del velo, e il testo si legge quanto sul vetro di prima (misurato sul banco: lo
  stesso rapporto al centro della lastra, fino al 5% in meno sul bordo di un'icona). A contrasto standard il materiale
  nuovo usa il suo velo, e sopra un fondo del tono opposto al tema si legge peggio di prima: sezione «Due materiali»,
  «I limiti dichiarati oggi».

**Trappole.**
- Una tinta nuova di un pannello nuovo deve passare da `forSystemContrast()` (tutte quelle di `GlassDefaults` lo
  fanno) e **una sola volta**: `tintedModalTint` parte da una base a contrasto standard proprio per applicarlo alla
  fine; partendo da `modalTint()` lo applicherebbe due volte su ripiego e bordo, e la tinta, che ricalcola da capo,
  non lo vedrebbe.
- Per vederlo senza toccare le impostazioni: `CompositionLocalProvider(LocalFluidSystemContrast provides 1f)` dentro il tema
  (la galleria lo fa).
- Il contrasto non fa un contrasto garantito: sotto una foto sensibile resta compito di chi sceglie la pellicola
  (`…OnPhoto`) e il lato (`LocalFluidSurfaceSide`).

**L'inchiostro che sta sul vetro.** Due pezzi di aritmetica di colori, interni ma utili da conoscere perché
spiegano un comportamento: il riempimento di una barra di avanzamento (`FluidProgressBar`) si porta, **del minimo
che serve**, verso il nero o il bianco per fare almeno **3:1** (WCAG 1.4.11) con la pista su pagina, card, card più alta
e sul film del vetro (`FluidFillContrast.kt`); l'icona e l'etichetta della scheda scelta nella barra flottante fanno lo
stesso sulla pillola sopra il grigio dei riquadri di una pagina (l'icona `puckRestInk`, 3:1; fino alla F8.83 contro la pagina peggiore, che sullo
scuro portava l'accento quasi al bianco; l'etichetta, testo, `puckRestLabelInk`, 4,5:1 dalla R7-C3). I due inchiostri stanno nello stesso
strato: la fascia delle scritte, misurata dalla riga visibile, è segnata dentro la registrazione e un filtro di colore la tinge con il suo
(`puckInkSelector`), senza uno strato in più. Il nome della riga scelta delle barre laterali (il pannello ☰, la colonna, le sezioni
della barra laterale) invece **non è l'accento** (F8.104): è l'inchiostro delle altre righe portato a 4,5:1 sulla riga peggiore che il
vetro permette (`sidebarRowSelectedInk`), perché il vetro si adatta allo sfondo e promette il suo soffitto e il suo pavimento solo per
l'inchiostro del tema; l'accento resta sulla piastrella e sul velo. Misurato: alcuni accenti facevano 1,7:1 con la pista, e una barra al 60% non si
distingueva da una al 100%. L'accento resta quello se già basta; altrimenti resta riconoscibile come lo stesso colore.

## Qualità adattiva: `FluidGlassQuality`

**Cos'è.** Il costo del vetro e la sua leggibilità non arrivano nello stesso momento: il vetro si guarda a pagina
ferma; durante uno scorrimento veloce nessuna lente è visibile ma il conto si paga per intero, ed è l'unico momento
in cui un fotogramma perso si vede. Quindi la qualità (0..1) è una funzione della **velocità** di scorrimento.

**Firma essenziale.**

```kotlin
@Composable fun rememberFluidGlassQuality(ceiling: () -> Float = { 1f }): FluidGlassQuality
fun fluidGlassQualityScrollConnection(quality: FluidGlassQuality): NestedScrollConnection
val LocalFluidGlassQuality   // FluidGlassQuality? — null = «nessuno lo guida», vale 1 fisso
@Composable fun currentGlassQuality(): Float
```

**Uso.** `FluidScreen` lo fa da solo (`LocalFluidGlassQuality` + un `nestedScroll` sul corpo): un'app che usa
`FluidScreen` non scrive niente. In una schermata propria: `val q = rememberFluidGlassQuality()`, il connection
su un `nestedScroll` del corpo, e `CompositionLocalProvider(LocalFluidGlassQuality provides q)`.

**Comportamento** (numeri dal sorgente):
- Sotto `FullQualityVelocity` = **24 px per fotogramma** (circa mezzo centimetro a 60 Hz: si legge mentre si scorre)
  il materiale è intero; sopra `MinQualityVelocity` = **140** è a `ScrollingFloor` = **0,25**; in mezzo, lineare. Non zero:
  a zero il vetro *sparisce*, e una superficie che appare e scompare col gesto si nota molto più di una che si assottiglia.
- Misura **pixel per fotogramma**, non pixel al secondo: su un dispositivo che già perde fotogrammi la distanza cresce da
  sola, e la difesa si stringe proprio quando serve.
- **Scende subito, risale piano** (recupera il 12% della distanza per fotogramma): scendere in fretta non si nota perché la
  pagina si muove; risalire in fretta sì, perché la pagina si è appena fermata ed è lì che si guarda. Fine del lancio: torna
  intero di colpo. Un lancio **comincia** veloce: il connection abbassa già in `onPreFling`.
- **Cosa scala**: lente e suoi extra (dislocazione, dispersione, bordo speculare) — la *forma* del materiale.
  **L'ombra non scala** col materiale `Liquid` (dalla 4.0, M4, scelta del 28/11 «sempre piena, si assottiglia solo la
  lente»): scendeva a un quarto in un fotogramma al primo lancio, restava a un quarto per tutto un cambio di pagina e,
  all'arrivo, ci restava finché niente la ridisegnava (il tetto delle transizioni è un campo semplice, non osservato).
  Apple non la assottiglia, e tenerla costa niente. **Anche col vetro di prima** (`Classic`, scelta B di Alessio del 28/11
  sera): l'ombra di `glassSurface` e quella delle superfici di Fluid-physics restano piene; l'ombra interna, che è del
  corpo e non getta niente sulla pagina, scala ancora con la lente.
  **Non scala la tinta** (tiene leggibile il testo: un testo che perde contrasto mentre la lista scorre è peggio di qualunque
  fotogramma in ritardo). La **sfocatura scala poco**: da 1 a `FluidGlassBlurFloor` 0,45 sulla stessa rampa, quindi a pavimento
  resta ~59% del raggio. La dispersione si spegne sotto 0,75. La risoluzione si dimezza con l’isteresi descritta in «Il costo».
- **Tetto da fuori** (`ceiling`): il livello è il **minimo** fra scorrimento e tetto. `FluidScreen` lo aggancia al movimento fra
  pagine: mentre due pagine si attraversano esistono due fondali e due serie di pannelli, e il vetro resta al pavimento
  (un timbro da 40 ms che scade da solo, perché nessuna delle due pagine sa quando l'altra ha finito). Quando il timbro
  scade il vetro **risale con la rampa della posa** (R6-C3, review R6 W3, Opus 2; il rischio di M4): un vetro che ha
  letto il tetto basso viene ridisegnato al livello che aveva, e da lì il 12% della distanza per fotogramma, ~40
  fotogrammi. La fine del movimento si conta sui fotogrammi senza timbri nuovi (`RouteMotionSignals.stamps`, 40 ms),
  non sull'orologio di sistema, che nelle prove Robolectric è fermo: lì il tetto resta giù come prima e nessuno chiede
  fotogrammi per sempre. Lo fa la qualità di `FluidScreen`; un tetto passato a mano a `rememberFluidGlassQuality` vale
  com'è. Fino alla R6-C3 il tetto, una scadenza sull'orologio, non faceva ridisegnare nessuno: il vetro della pagina
  arrivata (o della scheda arrivata col passo laterale) restava con la lente a un quarto finché qualcos'altro non lo
  ridisegnava, 100–300 ms dopo sul Tab S9, e allora la lente tornava intera in un fotogramma. Un movimento nuovo la
  riporta giù subito.

**Trappole.** Un `LocalFluidGlassQuality` assente non è un errore: vale 1. La qualità è letta come *stato* dentro le
lambda di disegno, non catturata in composizione: un cambio di livello ridisegna e basta, non ricompone.

**Versione.** Dalla 1.6.0; il KDoc diceva «la sfocatura resta intatta»: scende fino al 45% (corretto nella 2.12.0).

## Vetro su vetro (2.13.0)

Un tasto su un pop-up, una card su un foglio, il pomello di un interruttore su una card di vetro: quasi ogni app ha un vetro
appoggiato a un altro vetro. Il vetro di sopra campiona il **materiale** di quello di sotto — il fondale come lo vede lui,
sfocato, rifratto e tinto — e ci aggiunge la propria ottica: **non è mai più nitido di quello su cui sta.** Prima, una app passava
ai controlli l'unico stato che aveva in mano (quello della pagina) e un tasto da 3,5 dp apriva dentro un pannello da quattro
o cinque volte tanto una finestra nitida sulla pagina, più chiara dello scrim intorno (misurato: le righe del fondo passavano
con un'ampiezza più di tre volte quella del pannello).

- **Lo trova l'albero, non la composizione.** Ogni nodo di vetro cerca il nodo di vetro più vicino fra gli antenati e ne campiona
  il materiale (un modificatore non può dare un `CompositionLocal` al contenuto; un nodo può essere trovato da un nodo figlio).
  Vale quindi anche per un pannello che l'app si fa con `glassSurface` su un suo `Box`.
- **Va nella pila al posto giusto**: sopra tutto ciò che lo stato contiene e sta *fuori* dal pannello (la pagina dietro il pop-up),
  sotto la prima cosa registrata *dentro* (la pista di un interruttore).
- **Un cablaggio a mano vince**: se lo stato contiene già il materiale di quel pannello (`exports` + `rememberCombinedGlassBackdrop`:
  le azioni della barra, la chiusura di una notifica, l'indicatore della tab bar) non cambia niente.
- **Il materiale esclude il contenuto**: dentro c'è il vetro che lo campiona, e un tasto che rifrange se stesso è feedback ottico.
- **Costa zero finché dentro non c'è vetro.** Il materiale si registra solo mentre qualcuno lo campiona e solo se è cambiato
  (geometria, o uno stato che i suoi disegni hanno letto). A schermo fermo `FluidGlassDiagnostics.totalExports` non si muove.
- **Le ottiche si sommano da sole**: due sfocature gaussiane fanno una sfocatura di raggio √(r₁² + r₂²); un tasto da 3,5 dp su un
  pannello da 14 finisce a 14,4: non diventa una macchia, e la sua identità la portano bordo, lente, tinta e ombra, che restano.

```kotlin
// Il contenuto NON è figlio del vetro su cui sta (una superficie che si trasforma, un fratello):
val pane = rememberGlassBackdrop()
Box(Modifier.fillMaxSize().fluidPhysicsSurface(state, backdrop, tint, exports = pane))
Column(Modifier.glassContainer(pane)) { FluidGlassButton(text = "Attiva", onClick = {}) }

// Il pannello lo disegna l'app con un altro motore: un nodo con SOLO il materiale, poi il contenuto.
Box(modifier) {
  Box(Modifier.matchParentSize().glassMaterialSource(pane).liquidGlass(/* nocheck: il motore dell'app */))
  Column(Modifier.glassContainer(pane)) { /* vetro dell'engine */ }
}
```

`glassContainer(material)`: il vetro dentro questo nodo sta su `material` — uno stato di `rememberGlassBackdrop`, **non uno combinato**.
`glassMaterialSource(state)`: registra, **solo** finché del vetro lo campiona, ciò che disegnano i modificatori che *seguono*; va su un
nodo che porta solo il materiale, mai il contenuto (finirebbe nel proprio fondale). A differenza di `glassBackdropSource` registra solo su
richiesta e non passa da un layer offscreen. **Due eccezioni nominate**: `nestInContainer = false` per chi ricostruisce da sé il
materiale del pannello su cui sta (il puck della barra flottante e la riga nascosta che guarda: sfocano come la barra partendo dalla
pagina cruda; altrimenti sfocherebbero due volte, difetto della 2.12.1); e il contenuto che non è figlio (sopra).

## Il costo

Ogni superficie di vetro costa **una registrazione di layer più una catena di `RenderEffect` sui propri limiti**, pagata per pixel; la
sfocatura è la parte più cara. Sei regole, nell'ordine in cui mordono.

**1. Il vetro va sul contenitore, mai sulla riga.** Un `FluidListGroup` di dodici righe è **un** nodo di vetro, non dodici. Mettere il materiale un livello troppo
in basso porta una schermata da otto superfici a ottanta e fa cadere fotogrammi per qualcosa che nessuno può vedere. Testo, icone e badge sopra restano opachi.
`glass = true` è una **richiesta**: senza canvas o sotto API 31 il componente disegna l'opaco di sempre. Il vetro nel contenuto vuole **due** cose: un canvas ambientale
(il vetro sopra il grigio è invisibile per costruzione: una lente su una pagina piatta produce una pagina piatta, e la sua assenza si legge come un bug) e due registrazioni (sezione «I due fondali»).

**2. Un pannello di vetro è una texture, e una texture ha un tetto.** Ogni superficie registra un `GraphicsLayer` grande quanto sé, cioè una texture GPU. Oltre il tetto la
registrazione non fallisce rumorosamente: torna **vuota**, e sotto una tinta traslucida è un rettangolo nero. La superficie che ci arriva è sempre un gruppo lista (alto
quanto le righe che ha). Dalla 1.5.1 il renderer lo vede da solo (`fitToTexture`): il lato lungo della cattura è tenuto sotto **4096 px** (metà degli 8192 che sono il minimo
hardware da anni; il padding si aggiunge sopra, e non c'è modo di leggere il limite vero da un `DrawScope`) scendendo di scala, mai sotto **0,05**, e mai *salendo* oltre
ciò che il chiamante aveva chiesto. Ciò che sta dietro un pannello di contenuto è una lavata morbida: a un quarto della risoluzione non perde niente. Anche i layer
ausiliari (anello speculare e ombra interna) sono limitati: oltre **1024 px** di lato lungo si registrano più piccoli. Il **contenuto** del pannello non passa più da un
secondo layer offscreen (1.5.3: la pila è tutta `SrcOver`; sul tablet 85 → 27 ms per fotogramma). Niente di tutto questo è un permesso per gruppi infiniti:
`fluidGlassGroups` spezza una lista lunga in pannelli da otto righe.

**3. Quando il pannello ricattura.** Solo quando la cattura **non può più essere quella giusta**: l'elemento è cambiato, la dimensione registrata cambia, o (senza
`sampleOnce`) la **posizione relativa alle sorgenti** è cambiata — un pannello e il suo fondale che si muovono insieme (una pagina trascinata di lato con il suo vetro) hanno
esattamente la cattura che avevano. Una sorgente che si ridisegna non invalida nessun pannello: il display list tiene i figli per riferimento, quindi ogni pannello vede già
il contenuto nuovo. Solo il **padding** della catena invalida (non i numeri degli effetti): una sfocatura che sale con lo scorrimento non costa altro che ricostruire l'effetto.
Un **livello nuovo** della politica non si applica nel mezzo di un moto della finestra (la cattura tiene la scala di prima fino alla posa); il disegno legge quel moto
**solo se** alla posa la scala o il campione cambierebbero (C8b). Fra Pieno e Ridotto, da fermo, la scala è la stessa: il pannello non ricattura, e prima restava in
ascolto del moto per sempre e si ridisegnava a ogni suo inizio e fine (sul Tab S9 i fotogrammi «medi» della pagina degli sfondi vivi: con questa regola da 131 a 76 in
10 s, e i risvegli del filo principale da parte dell'ascolto dei fotogrammi da 45 a 3).

**4. Le manopole di costo di `glassSurface`.**
- `sampleOnce` — campiona **una volta** e tiene la cattura mentre il pannello si muove. Di serie `true` solo per `GlassRole.Content` (sfondo = lavata ambientale statica: un gradiente
  che viaggia col pannello è indistinguibile da uno fisso, ed è l'intero costo per fotogramma del vetro di contenuto: su un tablet erano centinaia di ms di render thread per fotogramma).
  **Mai per vetro sopra contenuto vivo**: una barra su un corpo che scorre porterebbe in giro una copia vecchia della pagina. Una cattura **vuota** (coordinate non ancora agganciate)
  non conta: `sampleOnce` aspetta la prima valida (1.22: una tessera montata nel fotogramma sbagliato restava un rettangolo di tinta per sempre).
- `resampleIntervalMillis` — un tetto alla frequenza di ricattura. 0 = «quando serve», che sopra uno sfondo animato è **a ogni fotogramma**. Su un Galaxy S25: 44 ms per fotogramma con una
  cattura ciascuno, 61 ms con nove vive (1.22.0); sotto una sfocatura larga una cattura vecchia di 100 ms non si distingue, e costa un dodicesimo.
  **Non ferma una sorgente che si ridisegna da sola** (F7.38): la cattura tiene la sorgente per riferimento, e quando lo strato della sorgente si rifà Android rifà
  lo strato filtrato di **ogni** vetro che la rigioca (un nodo già cambiato, visto da un secondo genitore, li sporca per intero), il corpo che li contiene e la
  barra sopra, con `sampleOnce` o senza. Sul Tab S9 lo sfondo vivo a 30 Hz sotto cinque vetri di contenuto e la barra: una trentina di passate di sfocatura e due
  strati a schermo intero a ogni passo, circa 10 ms di RenderThread. Il ritmo si mette alla **sorgente**: il fondale vivo di `FluidScreen` registra per il
  vetro un passo su tre (scheda [prima-volta.md](prima-volta.md), «Il vetro sopra, un passo su tre»).
- `frozen` — finché `true` tiene la cattura che ha, **ma la rinfresca comunque ogni 110 ms** (`HoldRefreshMillis`): una cattura congelata per tutta un'animazione è un riflesso da correggere alla fine, e quella
  correzione è un salto visibile. Uscire da un congelamento riprende sempre una cattura fresca. È il caso di una barra che si piega (misurato: 9 fotogrammi da 250–450 ms contro 77 da 42 ms col
  congelamento). Tiene solo se il pannello è ancora dov'era; `heldWhileMoving` tiene anche mentre si muove (per una sagoma che cambia forma: un riflesso in ritardo per la durata di un morph non lo vede nessuno,
  togliere il vetro e rimetterlo sì). Non è `sampleOnce`: quello parla di uno sfondo che non si muove, questo di **limiti** del pannello che si animano.
- `glassBackdropSource(frozen = …)` — la stessa cosa dal lato sorgente: registrare costa una traversata dell'intero sottoalbero (scala con le operazioni di disegno, non con i pixel): una
  lista lanciata paga ogni riga a ogni fotogramma. Il prezzo è un riflesso che smette di seguire mentre il contenuto scorre; sotto la sfocatura è quasi invisibile.
- `backdropResolution` (ottica) e la scala **guidata dalla sfocatura**: la risoluzione di cattura è `1 − t·0,6` con `t = raggio_dp / 10` (a un raggio ≥ 10 dp il pannello lavora al **40%**), per ruolo
  a 2,5 dp di base: `Bar` 0,40, `Floating` 0,73, `Modal` 0,48, `Content` 0,88 × 0,5 di `backdropResolution`. Un pannello quasi chiaro resta a piena risoluzione perché la sua lente *è* tutto bordo e un bordo
  morbido è l'unica cosa che non può avere. Il pavimento è prudente: più giù il raggio si schiaccia sotto il pixel e l'upscale non ha più niente che lo nasconda (pixelatura, non brina).

**Quando dimezzare la cattura (F7.2).** Il nodo mantiene la risoluzione ordinaria e può dimezzare entrambi i lati durante
il moto. Calcola il punteggio sui pixel alla scala ordinaria, dopo il tetto della texture, moltiplicati per il numero di
aggiornamenti recenti (al massimo quattro in 96 ms). Usa il maggiore di due conteggi. Il primo segue i disegni con qualità
ridotta da scorrimento o cambio pagina. Il secondo segue le catture valide di una lastra Liquid che cambia taglia o si
sposta rispetto alle medesime sorgenti, senza trasformazione esplicita del layer. Una cattura alla sola nuova scala
e il disegno dell’export lasciano fermo questo secondo conteggio.

Si entra a **512.000 pixel-aggiornamenti** con almeno due fotogrammi distinti. Per la sola qualità si entra sotto 0,70,
si resta in movimento fino a 0,85. A **256.000** o meno, oppure dopo 96 ms senza aggiornamenti, si torna alla scala ordinaria.
La soglia dimezzata evita il rimbalzo durante il viaggio. Con quattro aggiornamenti una piccola cattura da 50.000 pixel conserva
tutto il dettaglio. Una cattura da 256.000 pixel può dimezzarsi già al secondo aggiornamento. Queste soglie sono iniziali.
La prova fisica che misura il costo è descritta in `sessioni/f7-2/riprese.md`. Il materiale fermo usa la scala di ricetta.

**5. Il costo della sorgente segue i lettori (F7.5).** Una pagina con `glassBackdropSource` disegna il corpo anche da sola. Quando si attacca la prima superficie o sonda, il produttore
registra una cattura nuova, anche con `frozen = { true }`. Le superfici successive condividono la registrazione. All'uscita dell'ultimo lettore il produttore restituisce il layer a Compose
e il corpo lascia la composizione fuori schermo. Un fotogramma in uscita può trattenere il vecchio RenderNode finché lo sta mostrando. La chrome di riserva registra nel suo layer privato.
Per una registrazione grezza con `Modifier.layerBackdrop` e un `GraphicsLayer` leggibile direttamente dall'app, il chiamante monta il modificatore per la durata delle proprie letture.

Nel pinch e nello scorrimento della griglia di MyCloud Gallery sull'S25 (13 ottobre 2026) il RenderThread impiegava 7–10 ms per fotogramma. Le 47 passate GPU comprendevano i fondali
a tutta pagina e le sfocature. Nei picchi da 20–36 ms comparivano `vkAllocateMemory` da 3–5 ms dopo decine di `vkFreeMemory`. In quell'app limitare il fondale di radice alla vita
dei pop-up aveva ridotto i picchi. Il lotto isolato sul Tab S9 in `sessioni/f7-ab/rapporto.md` misura il foglio che sale
(p90 23 → 24 ms), il foglio trascinato (46 → 53 ms, jank 28,43 → 29,75%) e il push/pop (23 → 22 ms,
jank 4,54 → 4,74%). Le due serie di scorrimento isolate restano da completare. Il risparmio della prova JVM
scatta quando la sorgente perde l’ultimo lettore. Durante il trascinamento il foglio continua a leggere pagina e velo.

**F7.3. Campione e finitura durante un viaggio fisico.** Il campo legge le sorgenti una volta. Mentre la
forma cambia, un layer a metà lato registra il campione e applica saturazione, sfocatura e mescola. Il nodo che lo
ridisegna alla scala di uscita applica rifrazione, copertura, ombra, luce e filo. Le geometrie e il materiale esportato
usano lo stesso sistema di coordinate. Il limite massimo di texture vale anche per la finitura. Al termine il layer di
viaggio viene restituito. Il foglio con detent usa il vetro ordinario e continua a campionare la scena pagina–scrim.
Sul Tab S9 F7.3 isolata porta il p90 del gruppo da 65 a 69 ms (jank 59,21 → 59,9%). Il campione scende
a 814 × 1294 px, mentre la finitura da 1628 × 2588 px resta nei medesimi frame. Le attese dopo l’invio
alla GPU restano alte. Lo mostrano `sessioni/f7-ab/rapporto.md` e `sessioni/f7-gpu/rapporto.md`.

**R39-AH. Il filo dei tasti sul piano flottante.** Un tasto singolo e un gruppo di tasti fuori dal piano
hanno la luce sul nodo. Sul piano più pezzi vicini possono condividere una sola superficie fisica Liquid.
Il rettangolo del nodo comprende anche l'ombra e la massima deriva del dito. Con poco credito il registro
poteva dimezzarlo due volte, insieme alla sagoma e al riflesso fine, anche con due sole icone a qualità piena.
La barra ancorata tiene già i tasti a qualità piena quando le pagine si spostano.

Quando la superficie intera entra alla risoluzione richiesta, il controllo conserva la catena ordinaria.
Al calo di qualità o se manca il credito, prima di abbassare l'uscita il controllo fisico interattivo
prova a restringere il filtro alla sagoma a riposo o alla traiettoria in viaggio, col margine ottico.
Fuori dalla finestra la stessa ricetta disegna l'ombra direttamente sul canvas. Il livello
di qualità può ridurre il campione dietro la lente conservando il filo sulla griglia dello schermo.
Valgono sempre i limiti di texture, la precedenza del pannello davanti e il tetto di memoria.
Nel grappolo la finestra include anche la crescita e la deriva della lastra premuta. Se il dito esce,
si allarga sulla griglia del campione quanto basta per seguire la forma. Nel viaggio col profilo leggero
include l'alone di contatto, così il filtro lo aggiorna senza un altro disegno del nodo. Se manca memoria
si riprova con l'alone all'esterno. La sfocatura del contenuto che cambia posto nella barra segue ancora
la velocità. La prova è `R39AHNitidezzaTest` nel sample.

**R39-AH3. Inversione della corsa.** Con poco credito il piano può allargarsi prima che il registro
ammetta una nuova cattura. Il filtro precedente può essere a scala 1 e lasciare comunque un comando
fuori dal suo rettangolo. Prima di rigiocarlo si confronta la sagoma dei controlli fisici con la zona
registrata, compreso il margine, nella scala del layer. Se la sagoma è ancora coperta si conserva
la cattura. Altrimenti la si scarta e si ritenta nello stesso disegno con i ripieghi e i limiti abituali.
Si verifica in `R39AHNitidezzaTest` invertendo il passaggio tra Libreria e Home a 600 kB liberi.

**R39-AH5. Il bordo durante l'inversione.** Quando il registro rifiuta la finestra di un controllo
fisico Liquid in viaggio, a volte basta eliminare il campione separato per tenere il filo a scala 1.
Si considera la misura effettiva con i margini e le righe allineate a 64 byte. A 4 byte per pixel
una finestra di 646 × 198 costa 1.039.104 byte per l'uscita filtrata a doppio buffer. Con il campione
a metà lato servirebbero altri 266.112 byte. La sola uscita entra nel limite delle piccole catture
di 1 MiB. Il filtro legge direttamente il fondale a scala 1 e costa più pixel di sfocatura.

Il nodo riprova al massimo una volta per disegno. Svuota il layer del campione e ne toglie il filtro.
Se cambia la misura rivaluta la cattura ordinaria. Se deve aspettare una lettura della memoria,
conserva la finestra diretta con il suo filtro solo finché copre la sagoma secondo R39-AH3.
Un cambio di origine a parità di misura sposta la lettura senza rinegoziare il campione.
Il profilo semplice, le superfici a 8 byte per pixel e le finestre che raggiungono il limite
conservano i ripieghi precedenti, compresa la riduzione del bordo.
`R39AHNitidezzaTest` segue il tondo fotogramma per fotogramma e verifica il ritorno al campione
separato anche nel materiale esportato.

**R39-AH7 e R39-AH9. L'ombra esterna dei tasti.** La finestra filtrata può lasciare fuori
parte dell'ombra. A scala nativa sul canvas accelerato il nodo può disegnare la parte esterna
con lo stesso pennello in otto rettangoli. Un unico ritaglio delimita il perimetro esterno.
I quattro lati interni hanno gli stessi estremi della finestra filtrata. Quattro rettangoli
separati coprono gli angoli. L'area dipinta è la stessa delle quattro fasce di AH7.

Un antenato può ruotare il disegno di un figlio già registrato, anche senza cambiare
le coordinate di layout. Con le fasce orizzontali estese fino agli angoli, a mezzo pixel
e 0,001° i lati in comune potevano arrotondarsi in modo diverso e lasciare una riga scoperta
o doppia. La griglia conserva i segmenti interi anche quando la matrice finale è ignota.
Il pennello Compose conserva il dithering, la posizione, la scala e il margine del layer
registrato. Una sola preparazione del programma e dei suoi parametri serve per tutta l'ombra.

Quando la rotazione o l'inclinazione sono già visibili sul canvas o nelle coordinate della pagina,
il nodo conserva l'esclusione della finestra. Lo stesso vale per l'export, il canvas software,
le scale ridotte, l'assenza di coordinate valide e le ombre che arrivano al confine del pennello.
L'evento `glassOuterShadow` riporta `strips=8` per la griglia o `strips=0` per l'esclusione.
Le prove in `R39AHNitidezzaTest` verificano i comandi, il cambio di matrice di un antenato
Compose dopo la registrazione e i pixel della trama rigiocata rispetto all'export.

**R39-AH8. Il margine della griglia.** La finestra del viaggio si arrotonda verso l'esterno
a multipli di 16 pixel. Dopo il rifiuto della cattura con campione separato, il filtro diretto
di R39-AH5 può usare meno righe sul fondo oppure meno colonne a destra. Cede solo pixel interi
esterni alla zona ottica prevista per tutta la corsa. L'origine e il margine del filtro restano
fissi. Si verifica anche la sagoma viva, comprese le deformazioni inferiori a un pixel. Se occorre
uscire dalla griglia prevista o lo spazio non basta, vale il ripiego abituale.

Per esempio, una finestra di 662 × 198 con i margini richiede 1.064.448 byte su due buffer
RGBA8, con righe da 2.688 byte. Se la griglia ha aggiunto almeno tre righe sul fondo, bastano
662 × 195 e 1.048.320 byte. In alternativa sei colonne libere a destra permettono di scendere
a 656 × 198 e 1.039.104 byte. Il nodo verifica la misura effettiva prima di registrare.
Se ha già tolto le colonne, a parità di griglia controlla che la sagoma rientri ancora nel
ritaglio. Finché rientra lo mantiene anche se il movimento libera di nuovo le tre righe.
Se manca spazio a destra riprova sul fondo. Così un movimento inferiore al pixel evita
di far ripetere la cattura a ogni passaggio della soglia.
Il profilo semplice e le superfici a 8 byte per pixel conservano il percorso precedente.
`R39AHNitidezzaTest` verifica il confine in byte, le frazioni di pixel, l'export e il ritorno
fra le schede con 600 kB disponibili.

**F7.3b. Menu in viaggio.** La capsula o il seme e il pannello definiscono il rettangolo di cattura. Il margine comprende oltrepasso, coda, ombra, rifrazione e sfocatura. Il campione dimezzato e la finitura si allineano alla griglia della finestra. Il campo, il clip delle voci e la sonda mantengono le coordinate del palco. Il velo del menu modale conserva blur e tinta in una texture alla risoluzione del display. Durante la dissolvenza l'alpha agisce sul risultato composto. La texture occupa spazio per tutta la vita del velo e si aggiorna quando il materiale cambia. Il confronto delle fence GPU sul tablet misura il guadagno.

**F7.3d. Dissolvenza del velo.** Nei menu con fondale, `FluidGlassModalScrim` applica l'opacità al layer
fuori schermo che contiene sfocatura e tinta. Il disegno osserva il passaggio della soglia 0,004. Durante
la dissolvenza varia la proprietà del layer. I figli della pagina conservano i loro aggiornamenti, compresi
gli spostamenti tramite `graphicsLayer`. Il contestuale usa il livello C da 6,5 dp.

**F7.3c3. Sorelle dietro la card.** Al distacco il fondale campiona ancora la lista. Su Tab S9 il vecchio
ritaglio del gruppo fa riapparire nel flush cinque serie di maschere di testo e frecce. Il gruppo mantiene il
ritaglio dei soli angoli finché la sorgente è sollevata, anche dopo il rilascio del dito e durante il ritorno.
La riconsegna o la rimozione dell’ancora termina questo percorso.

**F7.3c2. Pressione su una riga di lista.** Il testo, la tinta di pressione e il fuoco restano vivi fino al distacco.
Nella lista il layer dell'anteprima si registra al distacco, con la tinta di quel fotogramma. Durante il gesto il gruppo
rigioca il centro con clip rettangolari e gli angoli con il contorno nativo. Questo evita le maschere Ganesh per testi e
divisori interamente interni al contorno. La pressione aggiunge due display list al gruppo, senza un target offscreen
forzato. Il rilascio, il distacco o lo scroll ripristinano la catena ordinaria. La sonda verbosa `menu.group.sibling`
conta i disegni delle righe senza menu del copione Note; `Texture upload` appartiene al RenderThread.

**F7.3c. Riga sollevata del contestuale.** Durante la pressione il bagliore cambia fuori dalla registrazione della riga.
Una display list temporanea isola il contenuto: un cambio di testo o di misura aggiorna la registrazione, il solo
bagliore la riusa. La card ridisegna quel layer e il suo materiale Liquid usa la finestra del viaggio fra riga e posa,
con i margini ottici di F7.3b. La foto personalizzata segue un percorso separato.

Nello scenario «Note» su Tab S9, F7.3b conta 19,00 upload per frame in chiaro e 19,04 in scuro. Circa 14 hanno le
dimensioni dei titoli, sottotitoli, frecce e divisori delle cinque righe dietro quella premuta. Si vedono già prima
dell'apertura. Il conteggio di un upload HWUI e quello di una registrazione Compose misurano operazioni diverse.

Una lastra ferma in disegno hardware riusa la display list della luce finché geometria, colore, forze e direzione
coincidono. I due disegni conservano l'ordine additivo e poi SrcOver. Una pressione con flessione disegna direttamente.
Nella stessa finestra le lastre con identiche geometria, densità, tinta e ricetta dell'ombra condividono un layer per
le due maschere. Una lastra che cambia se ne separa. Se cambiano tutte nello stesso fotogramma (un cambio di tema), il
layer si aggiorna sul posto e nessuna se ne separa (F8.84): un layer nato a metà fotogramma in quel fotogramma non si
vedeva, e i pomelli di due interruttori arrivavano senza ombra subito dopo il cambio (prova `F8p84KnobShadowTest`).
All'ultimo rilascio Compose recupera il layer. Il censimento
conta una cattura e una posa per lastra e un layer per ombra distinta disegnata. La display list nativa della luce e
il campione temporaneo di viaggio sono risorse aggiuntive rispetto al censimento dei layer Compose di F1A.

**F7.2b. Ricostruzione dei filtri del corpo.** Ogni lastra conserva il Gaussian all’ultimo raggio esatto in
pixel del campione e con lo stesso trattamento dei bordi. Cambiare saturazione ricollega il nuovo filtro di
colore al Gaussian. Cambiare la quota nitida ricostruisce la mescola. A raggio zero o con quota nitida piena
il percorso salta la sfocatura. Ogni lastra conserva anche la fotografia del proprio shader del corpo. Se cambiano
tinta, forma o altri uniform attivi, riscrive tutti gli ingressi sul programma condiviso prima di fotografarlo.
Un cambio del solo filtro a monte riusa la fotografia e sostituisce la concatenazione. In viaggio il campione
riceve il filtro a metà lato e la finitura resta sul layer di uscita. Sul tablet, F7.2b isolata riusa i filtri
senza un guadagno di fluidità coerente. Il p90 del gruppo va da 65 a 69 ms, quello del contestuale da 93 a 101 ms,
quello del foglio trascinato resta a 48 ms, con jank da 31,64 a 29,69%. La cache riduce le ricostruzioni CPU.
Le misure delle fence situano il grosso dei ritardi del gruppo dopo la consegna alla GPU
(`sessioni/f7-ab/rapporto.md`, `sessioni/f7-gpu/rapporto.md`).

**F7.4. Riscaldamento, sonda e bordo dello scorrimento.** Tre leve senza cambi a vista, ognuna con un interruttore per il
lotto A/B (`adb shell setprop log.tag.<nome> VERBOSE`, letto all'avvio del processo):
- *riscaldamento all'avvio* (**spento di serie** dopo la misura sul Tab S9, S5c: dopo un'installazione l'apertura mediana peggiorava di 13–15 ms; `FluidF74EarlyWarm` lo accende per una prova): vedi «Il riscaldamento»;
- *la sonda che riposa* (`FluidF74NoProbeRest`): quando la pagina si ridisegna per qualcosa che sta altrove (un
  indicatore che gira, una card animata), ogni vetro radice riceveva una revisione a ogni fotogramma e rileggeva ogni
  120 ms. Ora, dopo due letture uguali di fila, lo spazio fra due letture raddoppia fino a 480 ms (in 10 s: 23 letture
  invece di 84). Ogni sonda, cioè ogni contenitore, rallenta per conto suo. Non rallenta mai se il vetro si sposta, se il
  contenuto scorre sotto di lui, né alla prima revisione dopo 240 ms di silenzio; la cadenza fissa delle sorgenti che non
  avvisano resta com'era. Il solo caso che cambia: un fondo che cambia sotto un vetro fermo **mentre** la pagina si anima
  altrove si legge entro 480 ms invece che entro 120;
- *il bordo dello scorrimento*: la cattura della striscia tiene la sua taglia mentre il bordo si piega con la tab bar e
  torna esatta 250 ms dopo (`FluidF74NoEdgeHold`: tre registrazioni per piega e ritorno invece di una per fotogramma); a
  intensità zero (nessun contenuto sotto) un filtro di colore dà lo stesso trasparente delle due passate, e il bordo in
  basso, che non sfoca, fa la sola passata del velo (`FluidF74NoEdgeLean`). Sul banco: uguali al bit la passata sola (4
  scene) e la striscia muta (8 scene); la cattura tenuta è uguale al bit in alto, in basso sposta la grana del velo di
  1–2 livelli solo durante la piega. La metà risoluzione della striscia cambia la resa (testo appena sotto i tasti più
  morbido, fino a 54 livelli sul banco) ed è **spenta** finché Alessio non la sceglie (`FluidF74EdgeHalf` la accende).
Il costo isolato sul Tab S9 è NV nel lotto integrato. Le misure con interruttori e primo avvio sono in
`sessioni/f7-4/riprese.md`.

**6. «Livello più basso».** Due usi della parola, entrambi sul sorgente:
- il vetro **di livello più basso** è `glassSurface` rispetto ai componenti che lo avvolgono: `FluidCard(sampleOnce, resampleIntervalMillis)` (3.0.4) espone le stesse due manopole «come il vetro di livello più
  basso», di serie `true` e `0`. Se la card sta su uno sfondo che si muove, si abbassa la frequenza lì, non si riscrive la card;
- «mettere il materiale **un livello troppo in basso**» è l'errore della regola 1 (vetro sulla riga invece che sul contenitore).
Un terzo significato, `FluidGlassQuality.level`, è la qualità adattiva della sezione precedente: «livello» lì è sempre quel numero 0..1.

**F7.18. Il tetto della memoria del vetro.** Ogni cattura grande prenota i suoi byte nella categoria `GLASS` del registro di
processo (F7.9, F7.12) prima di esistere. Il tetto è della **fascia del dispositivo**, non del livello ottico:

| Fascia | Come si riconosce (RAM totale, `memoryClass`, `isLowRamDevice`) | Riga | Vetro | Esempi |
|---|---|---|---:|---|
| Protetta | low-RAM, oppure RAM ≤ 4 GiB, oppure heap ≤ 192 MiB | Protetto (32 MiB) | 12 MiB, meno se l'heap/4 è sotto 32 MiB | Android Go, telefoni da 3–4 GB |
| Media | RAM ≤ 6 GiB, oppure heap ≤ 256 MiB | Ridotto (64 MiB) | 24 MiB | Galaxy A52s (6 GB), molti telefoni da 8 GB con heap 256 MiB |
| Alta | il resto | Pieno (128 MiB) | 48 MiB | Tab S9 (8 GB, heap 512 MiB), telefoni da 12 GB |

Il totale non supera mai un quarto dell'heap (`FluidMemoryLimits.forHeap`). **Che cosa il tetto non conta** (review R2,
F7.26): la sorgente a schermo intero di `glassBackdropSource`, quando qualcuno la campiona, è un layer fuori schermo
grande quanto la pagina che al renderer costa **da uno a due** buffer di quella misura (misurati sul Tab S9 con una
sorgente sola: 19,4 MiB a 1080 × 2340, cioè due; 15,6 MiB a 1600 × 2560, cioè uno; F7.26d e F7.26e). La seconda copia,
quando c'è, sta nella cache di Skia del renderer, non nell'engine: la pagina privata dei lettori di una sorgente su
richiesta è una registrazione (`Auto`) e non ne aggiunge. Fuori dal tetto stanno anche i materiali esportati, le maschere
d'ombra e le catture piccole (sotto 262.144 pixel e 1 MiB di stima). Sono un costo fisso della schermata: il tetto
governa quanto il vetro aggiunge sopra, non la memoria grafica intera del vetro (su un telefono Protetto la sorgente da
sola pesa quanto i 12 MiB del vetro, o di più). Abbassano la riga a Protetto solo la
pressione vera (lowMemory, memoria disponibile sotto la soglia, heap all'85%), la termica severa e, per la sessione,
un'uscita precedente per memoria. **Non** la abbassano un rifiuto visibile, i fotogrammi in ritardo, il risparmio
energetico o l'avvio Ridotto per la classe multimediale assente: quelle chiedono catture più piccole (la scala del
livello), non un tetto più basso. Fino a F7.17 la riga seguiva l'ottica, e un rifiuto la portava a 12 MiB: sul Tab S9 il
popover della capsula della data (19,8 MB) non entrava mai. Quando il tetto è stretto:
- **il pannello davanti ha la precedenza**: il contenuto di `FluidGlassModalHost` (modali, popover, menu, fogli, avvisi)
  che si vede negare una cattura chiede spazio, e i vetri grandi della pagina sotto si rifanno una volta a metà lato
  finché il pannello resta; tornano alla loro scala quando se ne va;
- **scende anche l'uscita**: col campione separato (il viaggio, la finitura di Fluid-physics) prima scende il campione,
  fino alla sfocatura minima uguale a vista (sigma 2,5 px del campione: un quarto di lato per i pannelli flottanti,
  misura su due fotogrammi del tablet), poi l'uscita a metà per volta fino a un quarto, poi di nuovo il campione;
- **mai trasparente**: una cattura negata non lascia mai vetro limpido sopra un testo leggibile;
- **il gradino più basso è il glassmorphism** (F7.26f, la scelta di Alessio): quando il registro nega anche la cattura
  minima (il 5 % del lato) e non c'è una cattura vecchia da rigiocare, da Android 12 in su il vetro si disegna da una
  cattura minuscola ammessa fuori dal registro (al più 1 MiB di stima, `FloorCaptureBytes`, lo stesso tetto delle
  catture piccole: un pannello da 1080 × 600 ne pesa una decina di KB; una superficie di Fluid-physics col palco grande
  quanto la finestra scende con l'uscita fino a un ottavo, `MinFloorOutputScale`, perché la sagoma la disegna lo shader
  sull'uscita), con la sola sfocatura e la tinta: niente rifrazione, cupola, dispersione, riflesso, bagliore, ombra
  ambientale né luce (`GlassRenderQuality.glassmorphism`, letto dal corpo e dalla lente del vetro di prima). Entrando nel
  gradino più basso il nodo riparte dalla scala piena e scende solo finché la cattura sta nel tetto (alla scala minima i
  vetri grandi ingranditi si vedevano a quadretti); la **sagoma è netta**: la cattura ridotta si disegna dentro la sagoma
  vera ritagliata a piena risoluzione, col corpo allargato di due pixel della cattura (`GlassFloorInflatePx`) perché la
  sua sfumatura resti fuori dal ritaglio, e sopra un **filo chiaro da un pixel** dello schermo (bianco al 35 %,
  `GlassFloorEdge`), sobrio come il bordo del glassmorphism. Il testo sotto resta illeggibile, ma il pannello lascia
  vedere la pagina sfocata. Per provarlo sul dispositivo, nelle build di prova: `pieno@da-a` nel profilo simulato
  (`fluid.glass.device`) tiene occupato tutto il credito del vetro in quella fase e lo restituisce alla fine; le righe
  `FluidF7Sim` dicono quando un vetro entra ed esce dal gradino più basso. La negazione resta
  (la politica la vede) e la riprova del credito continua: appena il credito c'è, il vetro torna quello di prima, ma
  **da fermo** (F7.26g–h): la riprova aspetta la fine del gesto, e un vetro che cambia misura mentre si muove resta nel
  gradino alla misura nuova, senza chiedere il registro; da fermo esce e ritenta. Il foglio di vetro trascinato dal dito,
  e la molla che lo porta al detent, contano come uno scorrimento (`ObserveGlassMotion`). **Gli angoli in pixel** di una
  sagoma (`CornerSize(px)`, quelli del foglio) scendono con la cattura come quelli in dp (F7.26h): fino a F7.26g, alla
  cattura a un ottavo del gradino più basso, il raggio del foglio restava quello dello schermo, arrivava a mezzo lato
  corto, e il corpo era un ovale tinto dentro il rettangolo ritagliato. Il
  pieno di F7.18 resta solo **sotto Android 12**, dove Android non sa sfocare, e per una cattura minima oltre 1 MiB:
  il corpo `Liquid` su un ingresso pieno (la trasparenza ridotta della ricetta), il vetro di prima col pieno della sua
  tinta (`GlassTint.fallback`). Le prove: `F7p18DeniedGlassPixelsTest` (testo illeggibile; sopra un campo rosso e uno
  blu i due lati del pannello restano diversi), `GlassNodeCountTest` (nessuna texture grande, nessun byte del
  registro), `F7p26hSheetFloorTest` (gli angoli del foglio al gradino più basso; il foglio trascinato col credito che
  torna a metà gesto esce dal gradino solo a gesto finito) e `GlassCaptureCornersTest` (un angolo in pixel alla scala della
  cattura come lo stesso in dp; a scala piena niente cambia, al bit). Gli altri punti in cui il vetro non si disegna non sono un vetro tolto: i vetri coperti da una pagina piena
  smettono di leggere (non si vedono), e una superficie di Fluid-physics senza un fondale da campionare è al tier `Lite`
  perché non c'è niente da sfocare;
- **il pannello davanti non aspetta la lettura** (F8.20b): prima di una cattura grande il nodo vuole una lettura della
  memoria di meno di un secondo, e se è più vecchia la chiede e per un fotogramma disegna senza cattura. Un pannello
  davanti, in quel fotogramma, è vetro limpido sopra la pagina leggibile (`F8p20GlassPixelsTest` col tetto pieno: 106 su
  255 sotto il pannello al primo fotogramma, 2 dal secondo; sul Tab S9 il pannello della capsula della rete restava
  limpido). Ora un pannello davanti va subito al tetto con la lettura che c'è (la nuova arriva per la volta dopo) e segue
  le regole qui sopra fino al pieno. I vetri della pagina aspettano come prima. Il risveglio dopo la lettura arrivava
  già (F7.18, uno stato letto nel disegno): la regola toglie proprio quel primo fotogramma, e resta (F7.19).
- **un ridisegno chiesto da fuori arriva** (F7.19): il nodo del vetro posa il contenuto con un layer e si disegna in
  quel layer, mentre `invalidateDraw()` sporcava il layer di sopra, che rigiocava il vetro com'era. Il risveglio dopo
  il credito o la lettura, il primo lettore del materiale, la cornice degli effetti che cambia, il filtro che aspetta
  il credito, il contenitore cambiato e la risoluzione che risale chiedevano un disegno che non arrivava: per esempio
  un foglio che si ferma dopo un movimento restava a metà risoluzione. Ora passano tutti da uno stato letto nel
  disegno (`requestRedraw`). Un ingresso degli effetti a cornice ferma resta com'era: un fotogramma, e la catena nel
  pre-draw, senza ridisegnare il vetro. La regola per chi tocca il nodo è in [regole.md](../regole.md), «Un nodo di
  layout che disegna si ridisegna da uno stato letto nel disegno».

**F7.26. La risalita dopo un segnale** (review R2). La politica distingue le due discese. Quella dei **fotogrammi** (tre
ritardi di fila, due finestre cattive) risale alla posa, di norma dopo trenta secondi di moto e tre finestre buone.
Per il vetro semplice delle GPU di fascia bassa vale la regola di CV-05 descritta più avanti.
**Di chi è un ritardo** (F7.26e): un fotogramma in ritardo vota contro il vetro quando il lavoro dell'app (la CPU coi
comandi, o la GPU se è più lunga) supera la scadenza di Android, ma **mai una scadenza più lunga di tre periodi** del
pannello (`AttributionPeriods`, la coda di tre buffer). Col carico vero della GPU, sul Tab S9, la scadenza si allungava
fino a 58 ms dietro i fotogrammi lenti e 30 ms di GPU a fotogramma restavano «non attribuiti»: nessuna discesa. Sui
fotogrammi veri dello scorrimento sano la regola non cambia niente (al più tre ritardi dell'app per finestra da 120,
come prima, e una finestra cattiva ne vuole quattro); la prova `GlassFrameVotesTest` li rigioca.
Quella dei **segnali** (pressione di memoria, heap, termica, risparmio, un rifiuto del registro, una lettura che manca)
risale alla **prima posa** con la lettura sana, un livello alla volta e cinque secondi dopo l'ultimo cambio, senza
chiedere altro moto; con la finestra in fondo, o senza finestra, subito alla lettura (non c'è niente da vedere). Uno
schermo fermo non cambia sotto gli occhi: aspetta la posa. Il prefetch e la riga dei tetti tornano insieme al livello.
Una GPU di punta ha il Pieno dal suo tetto dei fotogrammi fin dall'avvio: il suo avvio Ridotto (verdetti degli shader
non ancora dati) è prudenza da segnale e si toglie alla prima posa sana (fra Ridotto e Pieno, a riposo, la cattura è la
stessa).

**F7.26. La qualità di scorrimento** (review R2): la velocità è la più grande fra quella verticale e quella orizzontale
(un pager lanciato sotto una barra abbassa il materiale come una lista), e a fine lancio il materiale risale con la
stessa rampa della pagina che rallenta (il 12 % della distanza per fotogramma, 40 fotogrammi dal pavimento al pieno),
anche quando il dito ferma un lancio veloce; prima tornava pieno in un fotogramma.

**F7.26. La classe della GPU, dal nome del SoC.** La fascia della memoria non dice quanto regge la GPU: il Galaxy S22
(8 GB, heap 512 MiB, Exynos 2200 che scalda e rallenta) ha la stessa riga del Tab S9. Il registro legge una volta per
processo `Build.SOC_MANUFACTURER` e `Build.SOC_MODEL` (da Android 12; prima, o se dicono `unknown`, `Build.BOARD` e
`Build.HARDWARE`): campi statici che Android ha già letto, quindi nessuna chiamata al sistema, nessun file, nessun
contesto EGL. Una tabella di prefissi e cifre (`GlassGpuTable`, interna) dà quattro classi:

| Classe | SoC | Vetro d'avvio | Pagine dei documenti nella memoria grafica |
|---|---|---|---|
| Alta | Snapdragon da SM8550 in poi (Tab S9, S25), Exynos 2400 e 2500, Dimensity 9300 e dopo | come prima: Ridotto (Pieno solo con la classe multimediale e i verdetti degli shader già dati) | spente (accese se il vetro scende a Protetto) |
| Media | Snapdragon 8 Gen 1, 8+ Gen 1, 888, le «s»; Exynos 2200, 2100, 990; Dimensity 9000 e 9200; Tensor | Ridotto | accese |
| Bassa | Snapdragon 7, 6, 4 (720G dell'A52, 778G dell'A52s), Exynos 1xxx e 8xx, il resto dei MediaTek | **Protetto**, risale coi fotogrammi | accese |
| Sconosciuta | nessun nome, o un nome che la tabella non conosce | Ridotto | accese finché il vetro non arriva a Pieno coi fotogrammi misurati |

La classe non tocca la riga della memoria (quella protegge dalla memoria che manca) ed è solo la prima ipotesi: un
dispositivo che scatta scende comunque (le finestre dei fotogrammi), e una GPU sconosciuta che regge risale alla posa
dopo trenta secondi buoni. Una GPU bassa parte Protetta e risale solo coi fotogrammi, con il freno di CV-05
(`LowGpuSignalCeiling` a `Protected`). In F7.26e la GPU bassa saliva a Ridotto alla prima posa coi soli segnali, perché a
120 Hz la risalita coi fotogrammi non arrivava mai; F7.26g ha corretto la regola delle finestre sopra i 60 Hz (qui sotto)
e la salita coi segnali non serve più. **Sopra i 60 Hz** (F7.26g, review R3) una finestra buona si misura su due periodi:
un fotogramma è «lento» se il lavoro dell'app supera due periodi (16,7 ms a 120 Hz), e la finestra ammette fino a due
ritardi dell'app su 120 (una cattiva ne vuole quattro). A ogni frequenza un fotogramma non attribuito si salta: non vota
e non azzera più i trenta secondi. Sui fotogrammi veri del Tab S9 sano la risalita arriva appena maturano i trenta
secondi; col carico vero della GPU no (`GlassFrameVotesTest`), e lo stesso per una GPU media o sconosciuta, che parte
Ridotta e arriva a Pieno. **Il freno ordinario** (F7.26h2, review R4): se dopo una risalita coi fotogrammi il vetro riscende per i
fotogrammi entro un minuto, la risalita dopo vuole il doppio del tempo di moto (e il doppio ancora a ogni ricaduta, fino a
otto volte, quattro minuti); una risalita che regge più di un minuto lo toglie. Così un telefono fra il 2 e il 3 % di
scatti non sale e scende ogni mezzo minuto (`GlassRecoveryBrakeTest`). **Un cambio di frequenza** (un pannello adattivo
60/90/120 Hz, il Tab S9 che da fermo scende a 30 Hz) rompe la serie dei ritardi ma non azzera i trenta secondi e le
finestre buone (F7.26h2, review R4): si riparte da capo solo con un altro display o con la finestra che torna visibile
(sulle GPU basse, con CV-05, il tempo di moto resta). E
non è una posa (R5): se arriva a fine moto, prima della posa, il moto passa all'ascolto nuovo dei fotogrammi e la posa
arriva da lui (prima l'ascolto nuovo partiva fermo, e col credito pronto il vetro restava giù fino al gesto dopo;
`R5RefreshBeforePoseTest`, nei tre ordini). **Uno sfondo vivo da solo non è moto** (C8b): i fotogrammi che chiede
l'orologio dello sfondo (`FluidLiveBackground`, il passo che si vede e quello del vetro) li segna per la finestra
(`GlassAmbientFrames`), e l'ascolto dei fotogrammi non li conta: non aprono né allungano una serie e non votano. Prima, a
pagina ferma su «Aurora», un passo ogni quattro periodi a 120 Hz (proprio la soglia) teneva aperte serie di moto, i passi
del vetro (pesanti apposta e invisibili, F7.38) votavano in ritardo, e sul Tab S9 il vetro scendeva a Ridotto in 35 s e a
Protetto in 56 s (`C8bAmbientPageTest`). Un moto vero sopra lo sfondo vota coi suoi fotogrammi come prima. Nelle
build di prova la riga dei voti conta le epoche e i cambi di frequenza (`epoche=`, `frequenze=`). `glassBudgetStart` scrive il SoC letto, la classe e quanto è costata la lettura
(`socReadNs`).

**Vetro semplice a Protetto sulle GPU di fascia bassa** (R39, CV-05). La scelta è automatica. Sul Galaxy A52
(SM7125, scheda `atoll`), sull'A52s e sulle altre GPU `Low`, il livello Protetto usa la sfocatura, la tinta e il filo
del vetro semplice. Si spengono lente, cupola, dispersione e riflesso vivo. La cattura lavora al massimo a un quarto
per lato, con il raggio riportato alla scala del campione. Su una lastra ferma il ritaglio e il filo restano alla
risoluzione dello schermo. Le sagome che cambiano forma (Fluid-physics: menu, barra di contesto, pagina che si apre)
hanno bordo e filo dentro lo shader, come sempre: lì non si aggiunge né un ritaglio né un filo a `Path`, e l'uscita
resta a metà lato in viaggio e alla posa. Fanno eccezione i controlli interattivi di R39-AH, dove il campione
ridotto lascia la finitura alla scala del display entro i limiti del registro. Restano alla loro scala le trasformazioni da invertire a densità nativa e il bordo dello scorrimento, con le sue due passate
sul testo. Menu e fogli conservano la smerigliatura di FY-82. Le catture restano nel normale bilancio della memoria.

Su un tasto o gruppo premuto il corpo segue la deformazione senza il margine riservato al ritaglio. Solo durante la
pressione e il ritorno il vetro semplice disegna il filo sulla forma flessa, senza riaccendere i riflessi.

**Dove si sente.** Dove il vetro copre molta superficie: le liste con le righe di vetro, i fogli, i pannelli. In una
pagina di testo, con il vetro solo nella barra e nella tab bar, la spesa è quasi tutta nel bordo dello scorrimento, che
non cambia: lì non ci si deve aspettare una differenza.

**Salite e ricadute** (CV-05). Ogni uscita da Protetto sulle GPU Low chiede quattro minuti di movimento e tre finestre
buone; da Ridotto a Pieno restano i trenta secondi. Uscire un momento dall'app non riporta il conto a zero (le tre
finestre buone sì). Ogni salita è una prova del livello raggiunto, e conta solo il **movimento** passato lassù: le pause
non c'entrano.

- Due finestre cattive di fila prima di quattro minuti: quel livello non regge, e non ci si riprova.
- Tre ritardi di fila prima di quattro minuti: può essere un inciampo, per esempio una pagina pesante che si apre. Il
  primo si perdona, il secondo chiude il livello.
- Dopo quattro minuti retti la discesa non conta, e i conti ripartono.

Se cede Pieno si resta a Ridotto; se cede Ridotto si resta col vetro leggero. Il ricordo vale per tutte le finestre,
anche quelle aperte dopo, fino alla fine del processo. Non si scrive sul dispositivo. Una discesa decisa da calore,
memoria o risparmio energetico e il successivo recupero non contano come risposta del telefono. I ritardi contano
sempre, anche a telefono caldo: un caldo moderato che rallenta la GPU può chiudere un livello che a freddo reggerebbe.

**Quanto è severa.** Un telefono debole che ha più di un inciampo ogni quattro–sei minuti di movimento resta sul vetro
leggero finché il processo dell'app non riparte. Lo stesso vale per i ritardi sparsi: con l'1,5% di fotogrammi in
ritardo, che per una singola finestra è ancora «buono» (2 su 120), la salita si chiude in pochi minuti di movimento. Sono
conti del simulatore su due ore di moto, dodici prove per riga, non misure su un A52:

| Disturbo | Telefoni che restano sul vetro leggero | Dopo quanto movimento (mediana) |
|---|---|---|
| Un inciampo ogni 2 minuti | 12 su 12 | 20 minuti |
| ogni 4 minuti | 9 su 12 | 52 minuti |
| ogni 6 minuti | 6 su 12 | 80 minuti |
| ogni 10 minuti o più di rado | 0 su 12 | – |
| Ritardi sparsi, 0,5% | 0 su 12 | – |
| Ritardi sparsi, 1% | 4 su 12 | – |
| Ritardi sparsi, 1,5% | 12 su 12 | 8 minuti |

Gli intervalli sono medie: gli inciampi cadono a caso. Si perde solo la lente, il vetro leggero resta. Prima di cambiare
la soglia va misurato un A52 vero.

Spegnere `SimpleGlassOnLowGpu` ripristina anche la regola precedente della risalita.

La lente torna con la rampa della posa se i fotogrammi autorizzano la salita a Ridotto. Una discesa in mezzo al gesto
attende la posa per cambiare il materiale già in vista. Con «Riduci animazioni» il cambio alla posa è immediato.
La stessa discesa a Protetto su GPU di fascia alta, media o sconosciuta conserva il vetro abituale. Per le app
non serve cambiare le chiamate. Il profilo si può disattivare nell'engine con `SimpleGlassOnLowGpu` in
`GlassQualityPolicy.kt`.

**La vita d'ambiente ha una porta pubblica** (F9.15c): `rememberFluidGlassAmbient()` dà un `FluidGlassAmbient` a un
componente che a pagina ferma vuole muoversi da solo, piano (un respiro, un luccichio). `allowed` è vero solo sul gradino
`Pieno` di questa scala (che col risparmio energetico o col telefono caldo non c'è), ed è uno stato di Compose: segue la
scala quando scende e quando risale. `markFrame(frameTimeNanos)` segna per la finestra un fotogramma che il componente
ha chiesto da solo, con l'ora del `Choreographer` (quella di `withFrameNanos`): è la stessa lista dello sfondo vivo, e
vale la stessa regola, cioè solo passi lenti (fino a trenta al secondo) che non spostano niente che l'utente stia
guardando. Un moto vero non si segna. La usa la Perla di Aria per il respiro a riposo
([la Perla](../moduli/ai-ui-perla.md), «Il respiro segue il gradino del vetro»). Per guardare i due casi sullo stesso
dispositivo: `FluidGlassDiagnostics.simulateAmbient(context, allowed)`, solo nelle build di debug e di misura.

**Il telefono debole simulato** (F7.26, solo debug e bench, niente proprietà di sistema): l'extra
`fluid.glass.device` della prima Activity applica un profilo prima del suo contenuto, quindi prima della prima cattura.
`adb shell am start -n <pacchetto>/<attività> --es fluid.glass.device a52s,load=160@20-50,thermal=severe@70-90`.
Per simulare l'A52 aggiungere `--es fluid.glass.device a52`. Il profilo usa il 720G e il taglio da 6 GB.
I 5,5 GiB visti da Android e i 256 MiB di heap sono una stima presa dall'A52s da 6 GB. La GPU che disegna
resta quella del dispositivo di prova. Gli altri profili sono `a52s` (6 GB, heap 256, 778G), `a52s8`, `s22`, `tabs9`, `s25`, `4gb`, `go`, `ignoto`, `vero` (nessun cambio,
solo le righe); voci `ram=`, `heap=`, `lowram=`, `soc=`, `gpu=`, `mpc=`; a tempo, in secondi dall'avvio, `thermal=…@da-a`,
`load=<iterazioni>@da-a` (uno shader invisibile sopra la finestra che la GPU paga davvero, così si scende per i
ritardi misurati) e `late@da-a` (ritardi finti); `fonte=piatta` toglie la texture fuori schermo della sorgente a schermo
intero, per misurare la memoria che risparmia contro il lavoro che costa ai vetri (sul Tab S9 in formato telefono: 19 MiB
in meno, fotogrammi uguali). Le righe sono nel tag `FluidF7Sim`: il profilo applicato, ogni cambio di livello col motivo,
la memoria (Java, nativa, vetro e processo coi picchi) ogni mezzo secondo nei primi 20 s, e da F7.26d ogni sorgente a
schermo intero quando cambia (campionata o no, misura, fonte) e **i voti dei fotogrammi**: una riga `voti` ogni 120
fotogrammi in moto e a ogni posa (quanti hanno votato; gli altri per motivo: non attribuiti, incompleti con `gpu<0`,
`lavoro>totale` e gli altri, persi, scartati come vecchi, doppi, dal futuro o a finestra ferma; quanti senza tempo della
GPU, a zero, più lunghi del totale o della CPU; i massimi, la scadenza e lo stato delle finestre). `voti=ogni` nel
profilo aggiunge una riga per fotogramma.

Per la prova sul dispositivo, `log.tag.FluidGlassFrame=VERBOSE`: `glassBudgetStart` (RAM, `memoryClass`, disponibile,
fascia, riga e ottica all'avvio), `glassBudgetLimits` (ogni cambio di riga), `glassBudgetDenied` (con l'uscita, il
campione e se il vetro sta davanti), `glassFrontDemand` / `glassFrontReleased`, `glassSolid` / `glassDeniedFill` (il
ripiego pieno), `glassRelease` (i byte restituiti), e da F8.20b `glassAwaitReading` (la lettura della memoria è vecchia),
`glassReadingRefreshed` (è arrivata quella nuova) e `glassWaitBytes` (si aspetta che si liberino i byte rifiutati), e da
F7.19 `redrawRequest` (un ridisegno chiesto da fuori del disegno, col motivo: `wake`, `firstReader`, `exportRead`,
`effects`, `padding`, `filterCredit`, `container`, `sampling`, `onGlass`, `resolution`).

### Bilanci F7

I tetti strutturali vivono in `GlassNodeCountTest`. La finestra di prova è 800 × 1280 px a densità 1. Il
censimento distingue montaggio, posa, viaggio e assestamento. Conta i nodi e le ombre vivi, i layer, le
registrazioni valide e la taglia di cattura e finitura. Al montaggio le otto lastre uguali tengono otto catture,
otto pose e un solo layer d’ombra condiviso. Nei tre menu la finitura in viaggio deve restare più piccola della
finestra. Il velo e la card sollevata del contestuale hanno layer propri, con tetti distinti dalla finestra del menu.

Le misure sotto sono p90 dell’intera corsa del Tab S9. `sessioni/F7-bilanci.md` contiene anche p50, jank,
provenienza di ogni dato e soglie da riprendere in S6. I due A/B dei menu usano controlli diversi.

| Componente o scena | Prima → dopo sul Tab S9 |
|---|---|
| Tasto e menu dal tasto | A/B integrato 40 → 34 ms in chiaro e 24 → 28 ms in scuro. Lotto F7.3b 25 → 19 e 19 → 16 ms. Tasto da solo NV in S6. |
| Capsula in pressione | F7.3 isolata in chiaro 17 → 17 ms, jank 0,67 → 0,54%. S6 deve misurare il lotto integrato in entrambi i temi. |
| Gruppo e menu dal gruppo | Integrato 73 → 53 e 93 → 77 ms. F7.3b 48 → 40 e 53 → 42 ms, jank 56,38 → 31,77% e 62,93 → 40,34%. Il campione del gruppo misura 502 × 470 px e la finitura 1004 × 940 px. La finitura ritagliata e il velo composto insieme riducono il lavoro GPU al ritorno. |
| Menu contestuale | Integrato 105 → 77 e 89 → 77 ms, con jank in aumento. F7.3b 69 → 73 e 69 → 77 ms, con jank in calo. La finitura del menu è 1340 × 1276 px. |
| Foglio | Salita integrata 40 → 34 e 42 → 34 ms. Trascinamento integrato 61 → 40 e 57 → 40 ms. F7.2 isolata sul trascinamento in chiaro 65 → 53 ms, jank 33,79 → 31,97%, con risoluzione a isteresi e riuso della sfocatura. |
| Popover | Bilancio fisico NV in S6. |
| Tab bar | Piega con lettore, benchmark S5 a processo appena lanciato 30 → 29 ms da S9 a F7.1, 23 → 23 ms dopo il riscaldamento. Cambio di contesto della barra 16 ms in chiaro su bench F7.1. A/B integrato NV in S6. |
| Otto lastre | F7.3 isolata in chiaro 21 → 21 ms, jank 3,07 → 3,21%. S6 deve misurare il lotto integrato in entrambi i temi. |

Il quadro viene da `sessioni/s5-f6/rapporto.md`, `sessioni/f7-ab/rapporto.md` e
`sessioni/f7-3b/rapporto-tablet.md`. A 120 Hz ogni intervallo dura 8,33 ms. I menu richiedono ancora
una verifica delle scadenze effettive durante il viaggio. Il lotto S25 resta NV per S6.

**Misurare.** `FluidGlassDiagnostics.enabled = true` in una build di debug: `totalCaptures` (ricatture dei pannelli) e `totalExports` (materiali pubblicati) devono **smettere di muoversi a schermo fermo**. La galleria
lo registra su `adb logcat -s FluidGlassDiag` una riga ogni volta che i numeri cambiano. Spento costa una lettura volatile per cattura.

**Una regola per chi anima.** Per far *arrivare* un pannello si anima l'`alpha` del risultato finito, o `intensity` perché il materiale arrivi come materiale; non si scala mai un layer di vetro.
`intensity` dissolve anche il contenuto del pannello (sezione «`glassSurface`»): i controlli che devono restare opachi mentre il vetro arriva stanno fuori dal pannello, fratelli disegnati dopo.
Il consiglio storico («non animare `intensity` su una superficie grande: il raggio decide il padding e il padding invalida la cattura») resta vero, nel vetro di prima, dove la lente non copre la sfocatura (API 31–32, ottiche scritte a mano
con più sfocatura che altezza); con le ottiche di serie e la lente accesa il padding resta zero a ogni intensità. Nel materiale nuovo `intensity` non tocca il raggio, quindi il margine della cattura resta fermo a ogni intensità.
**Contare nel materiale nuovo.** Oltre alle catture, `FluidGlassDiagnostics` conta le superfici per materiale, i nodi e i layer vivi, e dice a che punto è il riscaldamento: sezione «Due materiali», «La diagnostica».

### Un vetro che si muove nel disegno (F7.31)

Un vetro che corre a ogni fotogramma (il pomello di un cursore, la maniglia dello scrubber mentre il lettore suona, il
pomello del «prima e dopo») **non si sposta con il layout né con la traslazione di uno strato**, e una goccia che cresce
sotto il dito non cresce con la scala di uno strato. Per Compose una traslazione o una scala che cambia in uno strato è un
cambio di layout (`NodeCoordinator.updateLayerParameters` → `Owner.onLayoutChange`, come un `Modifier.offset` o un
`Modifier.layout` che cambiano): con un servizio di accessibilità acceso (TalkBack, «Collegamento a Windows», sempre acceso
sul Tab S9 di Alessio) la pagina intera si ricontrolla ogni 100 ms finché qualcosa si muove (`checkForSemanticsChanges`,
1,3–4,4 ms sul thread dell'interfaccia del Tab S9). Alfa, forma e ritaglio di uno strato non contano: solo le proprietà di
posizione (traslazione, scala, rotazione, perno).

Gli aiuti interni dell'engine (`glass/backdrop/GlassDrawPlacement.kt`):
- **`Modifier.glassDrawOffset { Offset }`** al posto di `graphicsLayer { translationX = … }`: uno strato fermo, e lo
  spostamento nel suo elenco di disegno. La lambda si legge nel disegno: un suo cambio ridisegna lo strato e il vetro che c'è
  dentro, senza layout. Lo usano le maniglie di `FluidSlider`, `FluidRangeSlider`, `FluidScrubber`, `FluidSwitch` e il pomello
  di `FluidBeforeAfter`.
- **`GlassDrawnLayerBlock`**: il `layerBlock` della goccia applicato nel disegno. `glassDrop` lo usa di serie (`drawn = true`):
  la scala e lo stiramento di ogni goccia (pomelli, pillola, segmentato, barra laterale, indice, scorrimento rapido) non sono
  più proprietà di uno strato. **La goccia dei menù** (F7.31b, scelta di Alessio) ha il posto fra le voci e la crescita nel
  disegno e la presenza in uno strato suo **dentro** la trasformazione (`glassDrop(place, alpha)`): uno strato con l'alfa
  sotto 1 si isola nel suo spazio, e quello di quello strato è lo spazio della goccia prima della trasformazione, come lo
  strato unico di prima. Niente si taglia e i pixel sono gli stessi; il menù ha uno strato in più per goccia. Un `place` che
  scrive l'alfa senza `alpha` a parte resta in uno strato; resta in uno strato anche `drawn = false` (la riga sollevata di
  `FluidReorderable`, che ha dentro il suo contenuto col suo tocco).
- **Il campione resta giusto, al bit.** Il nodo del vetro cerca fra gli antenati gli spostamenti nel disegno e ha la sua
  trasformazione nel disegno; ne fa l'origine del campione (`GlassSamplePlacement`) con le stesse operazioni che Compose
  faceva sulle matrici degli strati (`resetToPivotedTransform`, `Matrix.map`, la somma di una traslazione), e la passa al
  fondale: `LayerBackdrop` parte da lì in `localPositionOf`. Lo stesso per la sonda dello sfondo (`GlassProbe`). Se fra lo
  spostamento e il vetro c'è uno strato che scala (lo zoom del visore sul «prima e dopo») lo spostamento si porta nello spazio
  del vetro con `localPositionOf`: giusto, ma non con le stesse operazioni. Il disegno è quello di prima al bit: la matrice si
  costruisce come la costruisce il renderer per uno strato (`setTranslate`, `preRotate`, `preScale` attorno al perno) e si
  applica come lui (una traslazione sola con `translate`, il resto con `concat`), nello stesso punto della pila degli strati
  (`F7p31GlassPlacementTest`, `F7p31HandlePixelsTest`).
- **Il contratto.** `glassDrawOffset` sta su una maniglia: qualcosa che **non contiene** la sorgente che il suo vetro campiona
  (uno spostamento attorno a sorgente e vetro insieme sarebbe contato due volte). Il tocco, il fuoco, la semantica e le misure
  restano al posto del layout: si usa dove il gesto e TalkBack stanno sul controllo intero, non dove la maniglia stessa è il
  bersaglio del tocco (il segmentato, la barra laterale e lo scorrimento rapido tengono la corsa in uno strato, perché il tocco
  segua la goccia; la loro crescita è nel disegno). Un vetro che in un `FluidGlassContainer` è un pezzo disegnato dal
  contenitore (`fluidGlass`) resta nel layout: il contenitore legge la geometria dal layout.
- **Un nodo che c'è solo per TalkBack e segue un valore** (le due maniglie di `FluidRangeSlider`) si sposta quando il dito si
  ferma, come la sua semantica (`FluidSettledPosition`, F7.24).
- **Un vetro senza niente dietro non ricattura mentre corre** (R7). Spostato nel disegno, il vetro si ridisegna a ogni
  fotogramma del dito. Se campiona registrazioni (`LayerBackdrop`) ricattura solo se si sposta rispetto a loro, come
  sempre; se il suo fondale non disegna niente (`emptyBackdrop()`, il fondale di serie di `fluidGlass` dove nessuno ne dà
  uno, come il pomello del «prima e dopo» dentro il visore) la cattura è la stessa dovunque sia, e non si rifà. Fino a R7 il
  «non so dire» dei fondali senza registrazioni la rifaceva a ogni fotogramma: 24 catture in 24 fotogrammi di tendina
  (`confronto-tendina`, F8.15, nel bilancio del moto). Gli altri fondali senza registrazioni (`rememberCanvasBackdrop`) la
  rifanno ancora a ogni disegno, perché il loro disegno può cambiare senza che il vetro lo sappia.

Come si verifica: `F7p31GlassHandlesTest` (`sample`, l'accessibilità accesa in Robolectric) conta gli eventi
`TYPE_WINDOW_CONTENT_CHANGED` col dito giù sul cursore, sul cursore a due maniglie, sullo scrubber e sull'interruttore (zero),
e i fotogrammi con eventi mentre il lettore suona (la semantica al secondo, non ogni 100 ms).

### Bilanci e guardie per chi aggiunge un componente (F7.28)

Un componente nuovo non può costare di più senza dirlo. Ogni elemento disponibile (un componente del vetro, una scena
di «Misure», una scena di «Elementi nuovi») ha nel **registro dei bilanci** una riga per fase: entrata, moto, posa,
uscita e rilascio. La riga dice i tetti: nodi e layer del vetro vivi, catture per fotogramma e in tutto, la cattura più
grande in pixel, i byte del vetro residenti e in volo, le fabbriche nuove (layer, bitmap, programmi AGSL), i filtri
nuovi, i ridisegni a riposo; nel banco del percorso caldo anche i byte allocati per fotogramma. Il registro sta in
`sample/src/testDebug/resources/bilanci/`: `vetro.bilancio` (F7), `banco.bilancio`, un frammento `f8p<n>.bilancio` per
pacchetto di F8 (del pacchetto) e `attesi.bilancio` per ciò che non c'è ancora. Il formato e il significato di ogni
colonna sono in `bilanci/LEGGIMI.txt`.

**Come si dichiara un bilancio.**
1. Il componente entra in una scena vera: per F8 la sua scena della pagina «Elementi nuovi», per il vetro una scena di
   «Misure» o, se sta da solo, un metodo di `GlassBalanceScenesTest` col suo nome nel catalogo di
   `GlassBalanceRegistryTest` (`GlassComponents`). La misura usa un copione solo (`BalanceRuns`): entrata, due campioni di posa separati da 2 s, il moto (il
   tratto della scena, o il dito che trascina dal centro), l'uscita, il rilascio. Gli elementi nuovi hanno anche la
   **posa dopo il gesto** (`posa:dopo`, F7.32d): il dito alzato, 1,2 s fissi e di nuovo due campioni. Dal F7.32e la posa
   dopo il gesto non aspetta l'assestamento: aspettava fino a 6 s che le catture smettessero, cioè la fine del difetto da
   contare. Una scena che non si muove col dito dal centro in su dichiara il suo gesto (`F8BalanceTest.Gestures`,
   `BalanceGesture`: la tendina di `confronto-tendina` in orizzontale, col controllo che si sia spostata).
2. Si lancia la prova del proprietario (`F8BalanceTest` o `GlassBalanceScenesTest`). Senza righe
   cade, e nell'uscita stampa le righe misurate (`Bilancio misurato | …`): si copiano nel file, con la sigla del
   pacchetto in `ver`, la prova, e dopo `|` il motivo, cioè che cosa costa e perché.
3. `GlassBalanceRegistryTest` controlla la completezza: un elemento disponibile senza bilancio, o con una fase che
   manca, o ancora «atteso», è rosso. Un elemento futuro sta in `attesi.bilancio` finché non arriva; quando arriva, si
   misura e la riga «atteso» si toglie.
4. Una scena che al PC non si monta (una libreria nativa, un servizio di sistema) ha le sue righe `NV` in ogni colonna e
   nel motivo il posto dove si misura davvero: «tablet», o il nome della prova che la misura («…Test»); dal F7.32d
   «NV» da solo non basta. `BalanceNotVerifiableTest` prova a montare ogni scena tutta `NV` a ogni corsa, e cade se ci
   riesce («la scena ora si misura: togliere NV»), con le righe misurate da copiare. Dal F7.32e la NV è confermata solo
   dalla **causa nota** della scena (`NotVerifiableVerdict.KnownCauses`: il tipo, il messaggio e un fotogramma del suo
   lavoro), col lavoro in sottofondo sull'orologio della prova; un errore del banco o di un altro lavoro fa cadere la
   prova. Una scena NV nuova scrive lì la sua causa, e dal F7.32f il motivo della riga nomina la prova che la verifica
   («…Test»), che deve esistere: `GlassBalanceRegistryTest` la cerca fra le classi delle prove o in `src/androidTest`
   (lo stesso per la colonna della prova di ogni riga). Il visore dei PDF, che nelle scene
   della galleria al PC non si apre (PdfRenderer), si misura su pagine finte: `pdf-finto` in `GlassBalanceScenesTest`.

**Le guardie**, tutte con una prova che le fa cadere apposta (`GlassBalanceGuardsTest`, `GlassHotPathAllocationTest`,
`GlassBalanceRegistryTest`):
- **in quiete**, due campioni separati da 2 s con un disegno a ogni fotogramma (F7.32d; prima uno ogni 25): niente
  catture, fabbriche, filtri o ridisegni nuovi fra i due, e nodi, layer e byte uguali. Il tetto della posa è la misura
  (zero resta zero); un video, un cursore o un orologio visibile dichiara nella riga di posa la sua **cadenza misurata**,
  «registrazioni in N fotogrammi su M» o «in N–K» (F7.32f; nei frammenti di F8 e F9 il registro non si legge senza), e
  la misura la controlla. Un'attesa del lavoro in sottofondo arrivata al tetto (10 s) è una violazione: la misura non
  decide più in silenzio sul tempo vero (F7.32f). Un lavoro in sottofondo che arriva nella
  posa non è una cadenza: si dichiara `@sottofondo`, o la scena si aspetta (`F8BalanceTest.Ready`);
- **dopo il gesto** (F7.32d), la stessa quiete 1,2 s dopo il dito alzato (un istante fisso, F7.32e): un componente che
  dopo il rilascio continua a disegnare (il righello di F7.24b prima della correzione, 120 fps per 2,4 s), un'animazione
  partita col tocco che non si ferma, o una ricattura che dura ancora un paio di secondi, cade nella riga `posa:dopo`;
- **in moto**: nessun layer registrato due volte nello stesso fotogramma e nessun vetro che cattura due volte nello
  stesso fotogramma (lo stesso campo alla stessa revisione); nessuna colonna oltre il tetto; nessuna cattura più grande
  del vetro (o della sua finestra) alla scala scelta più il margine ottico (`@margine`, di serie zero); un figlio della
  sorgente che cambia arriva al vetro al fotogramma dopo. Le due cause trovate (F7.29b): un layer che un altro disegna
  prima che il suo proprietario lo registri (`drawLayer` di Compose lo registra vuoto al suo posto: il layer deve nascere
  già registrato, con `rememberRecordedGraphicsLayer` o `recordEmpty()` quando nasce, fuori dal disegno), e uno stato
  scritto nel disegno che qualcuno applica a metà disegno (i layer che l'avevano già letto si registrano di nuovo).
  Le scritture fatte **prima** del disegno (composizione, misura, posizionamento) Compose le applica prima di
  disegnare; quelle fatte **nel** disegno arrivano a metà disegno appena qualcuno avvia un osservatore
  (`SnapshotStateObserver.start()`) o ricalcola uno stato derivato (`derivedStateOf` letto nel disegno). Quindi, per chi
  scrive componenti (F7.29c, D5): una decisione che cambia ciò che altri disegnano si prende prima del disegno (lo zoom
  delle pagine decide il passaggio di consegne al posizionamento); un osservatore si avvia fuori dal disegno (quello dei
  materiali pubblicati è uno per il processo, avviato dal primo vetro che si attacca); un flag che il disegno scopre
  (la pagina registrata di `layerBackdrop`, «sto su un vetro» della lastra) è un campo semplice per chi disegna dopo, e
  diventa stato subito dopo il disegno per chi l'aveva letto prima;
- **in moto stabile** zero layer, bitmap e programmi nuovi per fotogramma (le ombre di Robolectric che contano le
  fabbriche, in `sample/src/testDebug/java/…/bilanci/`), e il banco ripetibile delle allocazioni: il vetro sul percorso
  caldo meno la stessa scena senza vetro, rosso solo se l'incremento si ripete nelle tre ripetizioni. Una lista o una
  griglia che scorre crea i layer di ciò che entra in vista, una riga alla volta e solo ogni tanto: la colonna `fab` del
  moto (il massimo per fotogramma) dice quanti layer ha una riga che entra, e **fabbriche in almeno metà dei
  fotogrammi stabili** (e almeno tre) sono rosse anche sotto il tetto (F7.29: una fabbrica a ogni fotogramma). Compose dà un layer a ogni
  elemento di una lista pigra e uno a ogni `graphicsLayer`, `clip`, `clipToBounds()` e `Image` della cella: in una cella
  che entra scorrendo un rettangolo si ritaglia nel disegno, e un layer che serve solo a un'animazione c'è solo mentre
  l'animazione corre (`FluidAsyncImage`, `FluidPreviewGrid`, F7.29). Le note della prova dicono di chi è ogni layer nato
  (il modificatore e la catena del nodo);
- **la completezza**, sopra.

**Se una guardia diventa rossa.** Il messaggio dice elemento, fase, colonna, misura e tetto, e la riga misurata intera.
Se il costo in più non è voluto è un difetto: si corregge il codice, non la riga. Se è voluto (il componente fa di più),
si alza il tetto **in quella riga sola**, con la sigla del pacchetto e nel motivo il costo (quanto, in che fase) e la
ragione. **Mai alzare un limite senza scrivere costo e motivo**, e mai per assorbire un regresso. Una invariante (doppia
registrazione, filtro oltre il margine, campioni di posa diversi) non ha un tetto da alzare: si corregge; finché non è
corretta sta in una riga `@difetto` del file, col motivo e chi la corregge. Un tetto più
alto della misura si può abbassare (la prova lo stampa: «sotto il tetto»). I numeri sono del PC (Robolectric, finestra
fissa, profilo Pieno): dicono se un elemento costa di più di ieri, non quanto costa sul telefono; il tempo vero resta
il lavoro del tablet (F7.14, S6). Dove il vetro decide sull'orologio vero (la cattura tenuta si rinfresca ogni 110 ms
veri) o la scena finisce di arrivare in sottofondo (miniature, testo letto), il tetto di catture, filtri, fabbriche e
ridisegni lascia un margine, scritto in testa a ogni file; nodi, layer, pixel, byte e rilascio sono esatti, e dal
F7.32d anche le pose degli elementi nuovi.

**Le prove non dipendono dall'ordine né dal tempo vero (F7.32).** Il banco tiene queste regole, e chi scrive una scena o un
componente le rispetta:
- **niente istanti assoluti in un oggetto di processo.** I segnali del movimento fra pagine di serie
  (`LocalRouteMotionSignals`) sono uno per processo, e il loro timbro («il vetro resta al minimo fino a…») è un istante di
  `SystemClock.uptimeMillis()`. Sul telefono l'orologio non torna indietro e il timbro scade dopo 40 ms; Robolectric lo
  rimette a 100 ms a ogni prova, e un timbro lasciato da `FluidPageHost` in una prova di prima teneva il vetro della prova
  dopo al minimo (qualità 0,25) e la sonda sospesa, che leggeva per la prima volta nella posa (le pose di dieci pacchetti
  di F8 quando le scene di «Misure» giravano prima). Il banco dà a ogni scena i suoi segnali. Un componente nuovo tiene un
  istante come quello in uno stato della composizione, non in un oggetto di processo. Lo stesso per la memoria della
  prima volta (F7.32d): quella di serie (`LocalFluidFirstUseMemory`) dura quanto il processo, e il benvenuto di F8.11, visto
  in una prova di prima, mancava nella scena dopo; il banco dà a ogni scena la sua;
- **l'ora dei testi vivi è quella di `LocalFluidTimeSource`.** Una scena che prende «adesso» per un conto alla rovescia
  lo prende da lì, non da `Instant.now()`: nel banco è l'orologio della prova, e i secondi scendono uguali a ogni corsa
  (F7.32d: anche i tempi vivi di F8.1, «ora», «tra 5 min», che prima cambiavano quando capitava col tempo vero);
- **il lavoro in sottofondo si dichiara.** Una scena che finisce di arrivare con un lavoro su `Dispatchers.Default` o
  `IO` lo scrive nel suo frammento (`@sottofondo <id> | motivo`): il banco aspetta che quei fili siano fermi prima di far
  avanzare l'orologio della prova (`BackgroundWork`), e quello che torna al principale arriva al fotogramma dopo, a ogni
  corsa, come sul telefono, dove prende pochi millisecondi. Dal F7.32c la barriera vede anche i fili propri dell'engine
  (`fluid-ocr` di Tesseract, `fluid-search-<nome>` degli indici, `fluid-embedder`): fermi aspettano il prossimo compito,
  al lavoro sono `RUNNABLE`. Oggi lo dichiarano i dati nel testo di F8.9, la sincronia di F8.21 (i suoi motori finti, nel
  banco, girano anche sul filo principale: i salti fra due fili rientravano a volte nello stesso fotogramma), «Senza
  PampAI» di F9.1, la griglia dei file di F8.4, lo scanner e il testo letto di F8.17, la ricerca di F8.22, la salute di
  F8.26 e la ricerca dei tool di F9.2. F7.32g (il PC carico provato su tutte le scene): anche la copertina di F8.7, le
  immagini e la foto di F8.10, l'editor e il ritaglio tondo di F8.15, le condizioni del telefono di F8.20
  (`EngineConditions.install`, il codice vero), la mappa, le fonti e i permessi della salute di F8.26, «Chiedi da una
  pagina» di F9.1 e le misure della memoria di F9.3. Le attese in tempo vero su un filo proprio restano fuori: per
  quelle c'è l'assestamento. Con la barriera il sottofondo arriva dentro l'entrata: una scena che la dichiara rimisura
  le sue righe sulla scena intera, non sull'attesa;
- **i motori finti girano sull'orologio della prova.** Un motore finto di una scena (la sincronia e il relay finti, la
  fotocamera finta) prende il suo filo da `LocalDemoSyncDispatcher`: di serie `Default`, come in un'app; nel banco il
  filo principale, che avanza coi fotogrammi della prova. Così fanno la sincronia di F8.21 (F7.32c), la capsula della
  rete di F8.20 e la fotocamera finta dello scanner di F8.17 (`FluidStillScanCamera(dispatcher = …)`, F7.32g). Su
  `Default` un'attesa del motore finto (il relay finto aspetta 1,2 s a chiamata) andava in tempo vero, e il risultato
  di un'analisi arrivava al filo principale nello stesso fotogramma o in quello dopo, secondo il tempo vero;
- **la fase dei respiri viene dall'ora del sistema.** `rememberFluidPulse` (i segnaposto, `FluidLiveDot`) allinea il
  respiro all'ora, perché tutti i pallini battano insieme: 900 ms d'andata e 900 di ritorno. Quando l'ora di partenza,
  in millisecondi, è un multiplo di 4, una volta ogni 3,6 s il respiro si gira esattamente a metà fra due fotogrammi, e
  i due fotogrammi disegnano la stessa opacità: il secondo non si registra. Una posa che respira scrive la cadenza
  «registrazioni in 124–125 fotogrammi su 125» (`stati` di F8.1, F7.32g);
- **le decisioni di cattura del vetro sono sull'orologio della prova.** La cattura tenuta (110 ms), l'intervallo fra
  due ricampionamenti e la sorgente sparita leggono `GlassCaptureClock`: sul telefono `System.currentTimeMillis()`, nelle
  prove dei bilanci l'orologio della prova. Con l'orologio di sistema le catture dipendevano da quanto il PC ci metteva a
  disegnare un fotogramma (F7.32c).

`BalanceOrderTest` lo prova: un timbro lasciato a 4 s da una prova di prima fa cadere le pose coi segnali di serie e non
col banco; un PC carico non cambia le righe di nessuna scena di F8 (`unPcCaricoNonCambiaNessunBilancioDiF8`, F7.32g; fino
a F7.32f solo F8.9 e F8.21). Il PC carico sono tre cose insieme: per le scene `@sottofondo` i fili in sottofondo occupati
per 1,5 s quando entra la scena; per le altre il caso peggiore, il sottofondo fermo dall'entrata fino alla posa
(`BackgroundWork.hold`), così un lavoro non dichiarato cade nella posa a ogni corsa invece che a volte; e il filo della
prova che dorme 3 ms prima di ogni passo dell'orologio, così un'attesa in tempo vero cade in un altro punto. Una prova
di costo conta (layer, misure, letture), non cronometra: un tetto in millisecondi cade sul PC carico (la prova dei segni
dell'elenco numerato di R2-F6 ora conta le misure dei segni per disegno).

### Il vetro premuto ai bordi (F7.35)

**Un tasto che cresce o si allunga sotto il dito resta dentro il foglio, l'avviso o il popover che lo contiene** (dalla M2
solo lì: in una pagina il bordo dello schermo non lo tiene, come nell'engine 3). La pressione comune legge al contatto lo spazio
del vetro fermo fino ai bordi della vista che lo ritaglia e agli angoli arrotondati dello schermo, e la posa (deriva
elastica, crescita, flessione) lo tiene dentro: lontano dai bordi la posa è quella di sempre al bit; spinto contro un
bordo si posa su di lui e si schiaccia (F7.35b, la flessione composta con uno schiacciamento ad area costante), e se serve
cresce verso l'interno. Per chi aggiunge un componente: il vetro premuto deve passare
da `glassControlSurface`, `fluidGlass` o `fluidPressable` (che si iscrivono con `fluidPressPlacement`), e un contenitore
che ritaglia il suo contenuto dichiara `Modifier.fluidPressClip(shape)` subito prima del suo `.clip(shape)`, come il
foglio, l'avviso e il popover. Numeri e prove in [controlli.md](controlli.md), «Ai bordi».

## Token, costanti, `GlassDefaults`

- `DefaultGlassBlurRadius` = **2,5 dp**: raggio di riferimento, per i pannelli *piccoli*; i grandi ne pagano di più per la regola della taglia. Solo per il vetro di prima: il materiale nuovo non lo legge.
- `FluidGlassModel` (`Liquid`, `Classic`) e `LocalFluidGlassModel` (di serie `Liquid`, una richiesta); `GlassTintMode` (`Fixed`, il default; `Neutral`; `Colored`).
- Interne del materiale nuovo, da conoscere: il profilo `GlassLiquidProfile` (i numeri di gusto, con le varianti), `glassRecipe`, le soglie degli attenuatori (`GlassLiquidFullBlurScale` 0,8, `GlassLiquidFullRefractionHeightDp` 7, `GlassLiquidFullRefractionAmountDp` 9,
  `GlassLiquidFullHighlightAlpha` 0,45, `GlassLiquidFullShadowAlpha` 0,36), il tetto della sfocatura chiesta in più (`GlassLiquidFrostRequestMax` 3), il velo scuro dei grandi (`GlassLiquidDarkLargeStartDp` 48, `GlassLiquidDarkLargeEndDp` 96), i piccolissimi (`GlassLiquidTinyBelowDp` 44, `GlassLiquidTinyReflexFloor` 0,35 da 20 dp, `GlassLiquidTinyReflexDepthFraction` 0,16), `GlassLiquidMinCaptureScale` 0,4, `GlassSmoothedClipScale` 0,98, `GlassWarmUpQuietMillis` 120.
- `GlassDefaults`: `optics(role)`, `buttonOptics()`, `stackedContentOptics()`, `panelOptics(compact, overSharpPage)`; le tinte della tabella (`barTint`, `darkBarTint`, `floatingTint`,
  `darkFloatingTint`, `lightBarTint`, `lightFloatingTint`, `barTintOnPhoto`, `floatingTintOnPhoto`, `controlTintOnPhoto`, `paneTintOnPhoto`, `controlTint`, `selectionTint`, `contentTint`, `stackedContentTint`, `modalTint`,
  `tintedModalTint`, `panelTint`); `isDarkSurface()` (pubblico dalla 2.10.0, per gli effetti che si disegnano *sopra* il vetro e devono girare col materiale come il suo bordo).
- `FluidSystemContrast`: `Standard` 0, `Medium` 0,5, `High` 1, `level(raw)`, `veil(contrast)`.
- `FluidGlassQuality`: `FullQualityVelocity` 24, `MinQualityVelocity` 140, `ScrollingFloor` 0,25.
- `GlassEdge` (`None`, `Bottom`, `Top`) e `GlassFalloff` (`Uniform`, `FadeDown`).
- `LocalGlassBackdrop`, `LocalFluidCanvasBackdrop`, `LocalFluidCanvasIsGlass`, `LocalFluidSurfaceSide`, `LocalFluidSystemContrast`, `LocalFluidGlassQuality`.
- Interne ma da conoscere: la regola della taglia (`GlassSizeSmallDp` 64, `GlassSizeLargeDp` 320, `GlassSizeBlurBoost` 1,0, `GlassSizeHeightBoost` 0,6, `GlassSizeAmountBoost` 0,8, `GlassMaxBlurScale` 16),
  `GlassMinResolutionScale` 0,4, `GlassFullQualityBlurDp` 10, `FluidGlassBlurFloor` 0,45.

## Cosa è verificato dai test

- `GlassMaterialStateTest`: l'ordine dei cinque ruoli (barra quieta ma pesante, controllo il meno sfocato, `Content` senza ombra e a risoluzione ridotta), `sanitized()` che
  corregge ogni valore malformato ed è identità sui preset, `intensity` malformata = assente, il lato dell'app indovinato dalla luminanza finché l'app non lo dice, l'indicatore che tiene il bordo a riposo.
- `GlassSizeRuleTest` e `FluidGlassSizeTest` (la seconda parla di taglie di tasto, non della regola): il guadagno è esattamente zero sotto i 64 dp, smoothstep, i tre massimi, i numeri del CHANGELOG, il padding a zero a ogni taglia,
  la regola spenta senza lente, `sizeResponse`, base 2,5 dp ovunque sia scritta.
- `GlassPanelMaterialTest` (base = quella del popover, `compact` cambia solo la lente, `overSharpPage` solo la sfocatura, una istanza stabile per combinazione); `GlassRimRecipeTest` (il bordo per lato, il giro nelle sue due metà,
  la rampa contro lo shader, il colore dell'ombra).
- `FluidGlassQualityTest` (rampa monotona, scende subito e risale piano, il tetto esterno), `FluidSystemContrastTest` (livelli, velo, bordo, nessun muro), `FluidFillContrastTest`.
- `GlassNestingTest` (la pila, dove va il materiale, cablaggio a mano lasciato stare, conto dei lettori mai negativo), `BackdropTextureCapTest` (tetto di texture, due soli valori di scala), `SourceGoneHoldTest`.
- Il materiale nuovo, sul JVM: `GlassModelSelectionTest` (la tabella di verità della scelta, la forma → piano, i due spazi di corpo e luce, il margine della cattura fermo, la luce in due disegni, il ritaglio al 98%, l'ombra che non monta dove il ruolo non la vuole),
  `GlassRecipeTest` (il filo che non cresce, smerigliatura e ombra che crescono, `intensity` a raggio fermo, ogni ottica di serie lo stesso vetro, l'ottica scritta a mano che chiede meno e ottiene meno, le varianti del profilo),
  `GlassDrawParityTest` (ciò che l'innesto passa agli shader è ciò che le scene scrivono, uniform per uniform, su tasto, capsula, tab bar, menu e pannello, chiaro e scuro, due densità), `GlassSceneExportTest` (le scene scritte dalla ricetta),
  `GlassTintModeTest` e `GlassDefaultsTest` (i tre modi, la tinta col colore cambiato, il contrasto alzato, le ottiche e le pellicole di prima invariate), `GlassCompatSignaturesTest` (le chiamate che le app usano compilano, e una tinta a tre argomenti resta la pellicola dipinta),
  `GlassFieldGeometryTest` e `ContinuousCornerFieldTest` (il campo e l'angolo continuo), `GlassShadowTest` (l'ombra a due maschere, anche rieseguita), `GlassWarmUpTest` (il riscaldamento), `ShaderSourceLintTest` (le sorgenti).
  Le strade del materiale (F1B): `GlassRecipeParityTest` (una superficie fisica ferma = la `glassSurface` della stessa forma, su corpo, luce e ombra, entro un decimillesimo di dp; i capi di un viaggio = la superficie ferma; i profili derivati seguono quello di serie e i loro numeri propri sono un elenco chiuso; la tabella di verità modello × livello di API × livello di Fluid-physics per le cinque strade; nessuna prova saltata: il dipinto sceglie il modello e il primo fotogramma di un viaggio ha il velo della superficie ferma),
  `GlassPuckProfileTest`, `GlassDropProfileTest`, `GlassPaintedProfileTest` (ogni profilo derivato, contro le misure di Apple sul banco), `PhysicsLiquidTest` (Fluid-physics sul materiale nuovo).
  Nella galleria, in Robolectric: `GlassPathSelectionTest` (il percorso a ogni livello di API, il riscaldamento, il livello simulato) e `GlassNodeCountTest` (4 nodi e 3 layer, 3 e 2 senza ombra; il vetro di prima 5 nodi e 5 layer, di cui 3 dedotti dal codice dei nodi di Kyant che la diagnostica non conta). Sul dispositivo: `GlassShaderCompileInstrumentedTest`, `GlassNodeCountInstrumentedTest` (letture: `Liquid` 4 e 3, `Classic` 5 nodi e 2 layer, `Liquid` senza ombra 3 e 2) e `GlassNestingInstrumentedTest` (quattro alberi con il vetro dentro il vetro, composti davvero, nei due temi, con la regola dell'annidato accesa e spenta; più il fumetto di chat). Dopo la review, sul JVM: `GlassFieldOutlineTest` (il contorno del campo contro `Shape.createOutline`, le forme che restano `Classic` per un angolo oltre mezzo lato corto, il fumetto a due altezze, le forme ad angoli uguali mai misurate), `GlassNestedOnPanelTest` (la cattura che apre sempre con un'operazione, il pannello pieno che pubblica il suo colore, il materiale che resta pubblicato finché un pannello lo pubblica) e `GlassLiquidTraceExportTest` (la traccia del tocco col materiale nuovo).
- I bilanci (F7.28): `GlassBalanceRegistryTest` (il registro si legge, ogni elemento disponibile ha il suo bilancio),
  `GlassBalanceScenesTest` (le diciotto scene di «Misure» e tasto, gruppo, popover, tab bar), `F8BalanceTest` (ogni scena
  di «Elementi nuovi»), `GlassHotPathAllocationTest` (il banco delle allocazioni) e `GlassBalanceGuardsTest` (ogni
  guardia con la mutazione che la fa cadere); sul dispositivo la quiete in `GlassNodeCountInstrumentedTest`.
  `BalanceOrderTest` (F7.32): le stesse righe con una prova di prima che lascia un timbro e col PC carico (F7.32g: tutte
  le scene di F8, col sottofondo non dichiarato fermo fino alla posa).
  F7.32d: `BalanceNotVerifiableTest` (le scene `NV` provate a montare), `pdf-finto` (il visore su 5000 pagine finte) e
  in `GlassBalanceGuardsTest` la lastra che dopo il rilascio continua a disegnare, rossa nella posa dopo il gesto.
  F7.32e: in `GlassBalanceGuardsTest` la ricattura che dura 2 s dopo il rilascio e la tendina che il gesto verticale non
  sposta; `NotVerifiableVerdictTest` (quali errori confermano una NV) e la prova NV col PC carico. F7.32f: l'attesa al
  tetto della barriera e la cadenza scritta diversa da quella misurata (`GlassBalanceGuardsTest`), la prova che non
  c'è (`GlassBalanceRegistryTest`), e in `MeasureScenarioUiTest` il segno d'effetto di `capsula-premuta` (le
  pressioni sulla capsula) e di `f1b-c` (i viaggi e la forma del palco).
- Il contrasto sopra il chiaro (F7.33): `F7p33LightContentTest` (sample, Robolectric, vetro vero e lettore della sonda
  finto) misura nei pixel ogni scritta e ogni simbolo del visore e del menu di «Leggi testo» contro il fondo vero, sopra
  una foto bianca e una pagina bianca nei due temi (4,5:1 le scritte, 3:1 i simboli), e la foto che si ingrandisce sotto
  la barra (la sonda rilegge e la barra gira, e nei fotogrammi l'inchiostro passa di lato una volta sola).
  `F7p33bGroupCoherenceTest` (F7.33b): la riga di «Leggi testo» sopra la carta e il tavolo scuro ha un lato solo, e un
  gruppo con due tasti e un pannello grande, in tema scuro sopra il bianco, gira tutto (il contenitore non scurisce in
  continuo); il lettore finto della sonda sa dove legge (`FluidGlassProbeDiagnostics.readerInWindowForTesting`, dalla
  F7.33c cella per cella). `F7p33cStraddleTest` (F7.33c): la stessa riga a cavallo fra la carta e il tavolo resta del tema
  nei due temi, con ogni comando a 4,5:1 (le scritte) o 3:1 (il tasto) nei pixel, e un confine che scorre in 6 s sotto
  tre tasti fa girare il gruppo una volta sola, solo quando il bianco li copre tutti. `FluidGlassGroupSidesTest`
  (engine-ui, JVM): i lati sotto i grappoli, l'isteresi, la media solo sotto i grappoli. `F7p33dViewerGlassTest`
  (F7.33d), nel visore vero e con **la lettura vera della sonda** (`FluidGlassProbeDiagnostics.thumbnailReaderForTesting`:
  la miniatura che la sonda registra, resa in una bitmap hardware; i lettori finti davano un colore da sé e non vedevano
  una sonda legata al fondale sbagliato): il menu della selezione di «Leggi testo» sopra la carta, con la foto
  ingrandita, ha le voci scure a 4,5:1; la barra in alto conta l'attesa una volta sola e il suo simbolo svanisce e
  risale; a cavallo fra carta e nero la barra segue il tema dell'app nei due temi; alla ricreazione un tasto girato resta
  del suo lato.
- Il contenuto che cambia da solo (F7.33e): `F7p33eSelfChangingContentTest` (sample, lettura vera della sonda; il disegno
  della finestra come `ViewRootImpl.draw`, prima `dispatchOnDraw` e poi la registrazione) prova la foto del visore che
  finisce di caricarsi (dal segnaposto scuro al bianco, senza zoom: la barra gira al chiaro col simbolo scuro), un
  contenuto in uno strato suo che diventa scuro sotto un tasto (gira una volta), il video finto chiaro che cambia poco
  (gira una volta e resta), quello in mezzo alle soglie (non gira) e la pagina che disegna altrove (riposa). In
  `engine-ui`, `GlassProbeWindowFramesTest`: il ponte vero (un avviso per armo, il silenzio fra due fotogrammi, l'ultimo
  cliente che stacca l'ascolto) e, sul banco dello schedulatore, le letture di un video di 10 s prima e dopo.
- Le ombre che non saltano (M4): `GlassShadowQualityTest` (l'ombra `Liquid` uguale a ogni qualità, su tasto, capsula e
  menu, chiaro e scuro, con e senza ombra sul testo; si assottiglia solo la lente; nessun salto fra due fotogrammi del
  lancio), `GlassAdaptiveFirstReadingTest` (l'ombra sul testo entra in 300 ms alla prima lettura in chiaro e in scuro, la
  luminanza decide subito, il corpo non cambia; l'arrivo dopo il movimento si aggiorna dolce; la staffetta tasto → menu
  tiene l'ombra; col movimento ridotto va subito) e, nella galleria, `M4OmbreSceneTest` (Robolectric, il nodo dell'ombra
  guardato a ogni ridisegno con `glassShadowDrawProbe`: dopo un push l'ombra del vetro della pagina è piena senza
  aspettare un ridisegno; la prima lettura sopra righe di testo, nei due temi) e `M4ClassicShadowTest` (il vetro di
  prima: l'ombra di `glassSurface`, letta dalla sua lambda, e quella di una superficie fisica, dalla sonda di prova
  `PhysicsShadowLayers.physicsShadowDrawProbe`, uguali prima e durante un lancio).
- Il vetro di un foglio che sale (M1c2): `M1c2ViewerShareGlassTest` (`sample`, Robolectric, la lettura vera della
  miniatura consegnata un fotogramma dopo, come `F7p33dViewerGlassTest`): **la scena del tablet**, il foglio Condividi
  dentro il foglio del visore sopra una foto nera, in salita ha il vetro d'arrivo (scuro); `M1cSheetGlassTest`: un foglio
  sopra una pagina nera o bianca, in tema chiaro e scuro, inchiostro e corpo del vetro dal primo fotogramma in cui si
  muove, nessuna richiesta alla sonda durante la salita. `M1c2ViewerShareGlassTest` ha anche **i tempi del tablet**
  (RenderThread occupato: le letture tornano a 266 ms, quella di nascita a 49): lì M1b e M1c cadono come sul Tab S9.
  `M1c2SheetBirthReadTest`: il lettore vero della finestra con un ping che non torna mai, la prima lettura dopo il tocco
  parte alla nascita (`Glass.sonda alla nascita`) dopo 4 fotogrammi d'attesa, non al tetto di 250 ms (17–18 fotogrammi
  con M1b e M1c). `GlassProbeReadGateTest`: il tetto
  corto (33 ms, solo per la lettura che ha fretta, mai più lungo di quello di sempre).
- Il foglio che aspetta il suo lato (M1c3): `M1c3SheetTitleInkTest` (`sample`, Robolectric, i tempi del tablet: le
  letture a 266 ms, quella di nascita a 49, 81 e 113 ms, con l'orologio di Compose che raggiunge quello di sistema a ogni
  passo, `M1c3ClockStepTest`) guarda il titolo nei pixel a ogni fotogramma (il foglio Condividi sopra una pagina nera e
  dentro il visore, un foglio di vetro sopra una pagina nera): mai lettere più scure del vetro; a riposo chiare sul vetro
  scuro. Più la guardia: senza nessuna lettura il titolo compare lo stesso, entro 320 ms dal tocco.
- La prima lettura tardi di un grande (M1b): `M1bLargeFirstReadingTest` (`engine-ui`, JVM, 8 ms a fotogramma: un pannello
  che si disegna 350 ms senza misura e poi legge il nero scurisce al più del 5% a fotogramma, a metà fra 200 e 900 ms;
  una lettura che arriva al terzo fotogramma decide subito).
- La misura che entra (R6-C3d): `R6c3dFirstReadingTest` (`engine-ui`, JVM, 8 ms a fotogramma: la decisione della barra al
  buio disegnata 300 ms senza misura, poi la lettura della griglia; il corpo di un tasto ospitato cambia al più di 4 livelli
  a fotogramma, a metà fra 60 e 200 ms, ed è la misura intera alla fine; una lettura al terzo fotogramma decide subito),
  `R6c3dPureTest` (la ricetta ai due capi è quella senza misura e quella misurata, al bit; `enterFrom`) e
  `R6c3dDunaStepTest` (`sample`, la chiusura vera di «Duna» al buio, il corpo dei tasti fotogramma per fotogramma, con
  una griglia finta che ha la parte chiara del tablet: al PC le miniature non si caricano e la striscia legge un fondo scuro
  uniforme, dove la misura non cambia il velo).
- **Non verificato dai test**: com'è il vetro. Gli host dei test non hanno fondale; sfocatura, lente, bordo e ombra si guardano in mano (dimensione D1 di `docs/10-coerenza.md`), e le tre costanti della taglia sono da giudicare su un dispositivo. Il materiale nuovo è misurato sul banco (`tools/glassbench`) e **visto su un solo dispositivo, un Tab S9** (vedi «I limiti dichiarati oggi»).

## Dove guardare

- `engine-ui/…/ui/fluid/GlassMaterial.kt`: `GlassBackdropState`, sorgenti e fondali, `GlassTint`, `GlassRole`, `GlassOptics`, `GlassDefaults` (tutte le ottiche e le tinte, con la storia dei numeri nei commenti), `glassSurface`,
  la regola della taglia, `glassShadow`, il ripiego.
- `…/ui/fluid/GlassContrast.kt` (contrasto di sistema), `FluidGlassQuality.kt` (qualità adattiva), `FluidFillContrast.kt` (riempimento a 3:1), `…/theme/FluidTheme.kt` (fornisce lato e contrasto).
- `…/ui/theme/FluidComponents.kt` (`fluidContentGlass`: come una card chiede il vetro), `…/ui/fluid/FluidScreen.kt` (le due registrazioni e la qualità), `FluidAmbientSurface.kt`.
- Il materiale nuovo: `…/ui/fluid/FluidGlassModel.kt` (i due modelli e la scelta), il ramo `glassLiquidSurface` in `GlassMaterial.kt`, e `…/ui/glass/field/`: `GlassLiquidProfile.kt` (i numeri di gusto e le loro fonti), `GlassRecipe.kt` (dal profilo ai numeri di una lastra),
  `GlassFieldEffects.kt` (la catena, i due disegni della luce, la superficie), `GlassFieldPlan.kt` (forma → piano, il ritaglio), `GlassFieldKernel.kt` e `GlassFieldGeometry.kt` (il campo e i suoi specchi in Kotlin), `GlassBodyShader.kt`, `GlassLightShader.kt`, `GlassShadow.kt`,
  `GlassFieldHealth.kt` (la sonda e l'elenco delle sorgenti), `GlassProbeWindowFrames.kt` (i fotogrammi della finestra
  per la sonda, F7.33e), `GlassWarmUp.kt` (il riscaldamento). Il banco che rende le scene: `tools/glassbench/README.md`.
- La libreria sotto, con gli effetti, il bordo, le ombre, il vetro su vetro e le goccie: [vetro-backdrop.md](vetro-backdrop.md). Il perché lungo di ogni regola: [../regole.md](../regole.md) e `docs/03-design-system.md`, `docs/10-coerenza.md`.
- Esempi: `sample/…/GlassOnGlassDemo.kt` (pannello + controlli, pannello di un altro motore), `catalog/AllGlassDemo.kt` (palco con testo nitido dietro), `GalleryActivity.kt` (diagnostica).
