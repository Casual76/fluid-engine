# «iOS in Android»: il piano

Fonti: [riferimenti.md](riferimenti.md) (studio iniziale e indice dei frame),
[ricerca/inventario-ios.md](ricerca/inventario-ios.md) (R1), [ricerca/audit-engine.md](ricerca/audit-engine.md) (R2),
[ricerca/fattibilita-android.md](ricerca/fattibilita-android.md) (R3),
[ricerca/riferimenti-misure.md](ricerca/riferimenti-misure.md) (R4),
[ricerca/ios27-differenze.md](ricerca/ios27-differenze.md) (R5: differenze di iOS 27 e misure sui video di WWDC26),
[ricerca/icone-e-misure.md](ricerca/icone-e-misure.md) (R6: peso delle icone e taglie dei tasti, Apple contro l'engine).
Copertura voce per voce:
[copertura-inventario.md](copertura-inventario.md). Stato dell'incarico e configurazione del workflow:
`artifacts/liquid-glass/stato.md`.

**Dopo F6.** Gli elementi nuovi scelti il 23 novembre 2026 (F8), PampAI al centro (F9), l'Account Pampa (F10), la
galleria-vetrina (F11) e il passaggio delle app al nuovo engine (F12) sono in [../ecosistema/piano.md](../ecosistema/piano.md).
F7 resta qui e corre insieme a F8.

**Come si legge.** Percorsi abbreviati come nell'audit: `ui/` = `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`;
`bd/` = `ui/glass/backdrop/`; `fp/` = `ui/fluidphysics/`; `gf/` = `ui/glass/field/` (**nuovo**); `test/` =
`engine-ui/src/test/kotlin/dev/antigravity/fluidengine/ui/`; `sample/` = `sample/src/main/kotlin/dev/antigravity/fluidengine/sample/`;
`ref/` = `skill/fluid-engine/references/`; `rif/` = `artifacts/liquid-glass/riferimenti/`. Le misure di R4 sono citate con la
scheda e il grado di fiducia fra parentesi, per esempio (R4 A1, alta); quelle di R5 allo stesso modo (R5 M1, alta), e
`rif/ios27/` è la cartella dei suoi ritagli e collage. Dove né R4 né R5 misurano, il piano scrive «**a occhio**»: taratura con
confronti in chat, e il bersaglio diventa la scelta registrata di Alessio (sezione 5). Le misure di R6 sono citate come
(R6, fiducia); `rif/icone/` è la cartella dei suoi ritagli. Nei pacchetti: **G** = serve un posto Gradle; **D** = serve il dispositivo;
modelli: **Fable** = Fable 5.2 `high`, **Opus** = Opus 5.5 `xhigh`, **Sol** = GPT-6.1 Sol `xhigh`, **Haiku** = Haiku 5.5 `max`.

## 1. Obiettivo

Portare il Fluid Engine il più vicino possibile al Liquid Glass di Apple: Alessio lo ha detto così, «deve
arrivare a ricreare iOS in Android». Si misura su cinque cose, nell'ordine in cui le ha dette:

1. **tridimensionalità**: un elemento di vetro deve sembrare un oggetto, da solo e rispetto alla pagina, anche
   su uno sfondo piatto;
2. **trasformazioni**: qualsiasi elemento può diventare un altro (un tasto due, una barra, una ricerca, un
   menu) e gli elementi vicini interagiscono fra loro **da soli**;
3. **libreria dichiarativa**: chi scrive un'app dice dove sta una cosa, che ruolo ha e da cosa nasce; vetro,
   gruppi e animazioni li decide l'engine, «come scrivere per Apple»;
4. **adattività**: vetro, ombre e icone si adattano a ciò che hanno dietro;
5. **le animazioni comuni di iOS**, tutte: niente lasciato indietro.

## 2. Decisioni già prese (non si ridiscutono nel piano)

- Prima il **massimo della resa**, poi l'**ottimizzazione** in una fase dedicata. Senza sprechi gratuiti prima.
- Il materiale nuovo vale da **Android 13** (API 33, AGSL). Sotto resta il vetro di oggi, intatto, **fascia in
  alto compresa** (il bordo dello scorrimento nuovo chiede AGSL).
- **`engine-wear` resta sul vetro di oggi** (modello `Classic`) in questa tornata: deve solo continuare a
  compilare e a comportarsi come prima. Portare il materiale nuovo sull'orologio è un incarico a parte.
- **Versione di arrivo: 4.0.0** (cambia l'aspetto di ogni app che aggiorna).
- Le **immagini di riferimento del banco** si tracciano nel repo (una ventina di PNG, qualche MB).
- Il **menu di modifica del testo** resta quello della piattaforma: incarico a parte.
- La **fascia di vetro in alto** sparisce: al suo posto il bordo dello scorrimento (sfocatura leggera che
  cresce verso il bordo), in alto e in basso.
- **Tinta** sui tasti: possibile, non di serie, solo per l'azione principale.
- **Goccia e rimbalzo**: come Apple (un solo superamento piccolo, nessuna seconda oscillazione).
- **Vetro sul contenuto** (card, gruppi lista): resta disponibile, non è più di serie né consigliato; le app
  esistenti non cambiano aspetto da sole.
- **Accessibilità**: non è una priorità adesso (non va però rotta quella che c'è). **Qualità grafica**: priorità
  massima. **Fedeltà ad Apple**: alta sulle cose che scegliamo di rendere uguali (la maggior parte).
- **Nomi**: prefisso `Fluid` e convenzioni dell'engine; la *forma* delle API ricalca SwiftUI, con una tabella
  di corrispondenza. Comportamenti di serie = i default di Apple.
- **Codice di terzi**: si può portare codice Apache-2.0 (Haze, Kyant) con attribuzione in `LICENSES/`, come
  già fatto; l'engine è GPL-3.0.
- **Niente beta pubblicate.** Alessio giudica video e collage in chat; le scelte di gusto gli si portano come
  confronti fra cui scegliere.
- **Dispositivi**: poche sessioni concentrate (tablet ora, telefono più avanti); in mezzo, render sul PC.
- **Menu contestuale da pressione lunga** (Alessio, 2026-11-10): la pagina dietro si **scurisce con una sfocatura
  leggera**, «anche se non è esattamente pari ad Apple» (iOS 26 scurisce soltanto: R1 X2). Resta di gusto solo *quanto*
  (F5A).
- **Versione di riferimento: iOS 27 dove differisce da iOS 26** (Alessio, 2026-11-10). La base misurata resta R4 (frame di
  iOS 26); dove iOS 27 fa diversamente il bersaglio è iOS 27, con i valori di R5 (`ricerca/ios27-differenze.md`, arrivata
  il 2026-11-10 e integrata in questo piano). Le due voci qui sotto dicono dove vale e dove no.
- **Materiale: quello di iOS 27** (Alessio, 2026-11-10): più smerigliato, corpo che prende il colore dello sfondo, filo scuro
  su tutto il perimetro sul chiaro con riflesso interno in alto e in basso, ombra corta. I bersagli ottici a riposo sono
  quelli di R5; R4 resta per ciò che R5 dichiara invariato e per il movimento. Dove R5 non misura (tema scuro, ombra sopra
  il testo, raggio di sfocatura, menu e pannelli) è taratura a occhio con confronti in chat.
- **Bordo dello scorrimento: l'aspetto di iOS 26** (Alessio, 2026-11-10): il contenuto si dissolve sotto i tasti, nessuna
  fascia. È un'**eccezione esplicita** a «iOS 27 dove differisce»: la fascia uniforme con taglio netto di iOS 27 (R5 E1)
  **non si fa**. `Hard` resta quello di iOS 26.
- **Icone delle azioni nelle barre: monocrome** (Alessio, 2026-11-10).
- **Icone: un set curato dell'engine, al tratto, peso 500** (Alessio, 2026-11-10, su R6: «solo B, più grassetto»).
  `FluidIcons` sono Material Symbols (Apache-2.0) portate come `ImageVector`, tratto di circa 2,5 dp a 26 dp, ed è ciò
  che si raccomanda alle app al posto delle icone di oggi. **Non** si fa l'ingrossamento automatico degli `ImageVector`
  delle app. Il set copre le icone dei componenti dell'engine e quelle che le app usano davvero, e nasce da un generatore
  ripetibile. La migrazione delle icone app per app resta alle app; la scheda dice come si fa.
- **Taglie** (decise dall'orchestratore il 2026-11-10 sulle misure di R6): icona nel tasto da 22 a **26 dp**
  (freccia indietro **24**), monocroma; vetro del tasto tondo **44 dp** e bersaglio di tocco **48 dp** invariati; margine
  del vetro dal bordo dello schermo da 8 a **16 dp**; distanza fra due vetri **8 dp**, **12 dp** fra gruppi; tab bar alta
  **62 dp** con icone da **28 dp a inchiostro pieno** anche se non scelte ed etichetta da **11 sp**; nei menu icona da
  **22 dp**, riga invariata. Le misure di R6 dicono perché: il tratto delle icone di oggi è già quello di Apple (1,6–1,9 dp
  contro 1,6–2,1 pt) e i tasti sono già 44; sembrano sottili e piccoli perché le icone sono più piccole del 20–30%, nel
  colore d'accento (contrasto 3,5–6,7:1 contro 15–17:1), e i tasti stanno a 8 dp dal bordo.
- **Luce che segue il movimento del telefono: sì, spenta di serie** (Alessio, 2026-11-10): la accende l'app o l'utente
  dalle impostazioni dell'aspetto (F6.5).
- **Il difetto `half4 flat` è un fatto** (confermato sul Tab S9, API 36, il 2026-11-10; corretto nel worktree: la variabile
  ora è `flatSample`). Dalla 3.0.0 alla 3.1.2 tutto Fluid-physics ha girato al livello `Balanced` su ogni dispositivo: goccia
  e trasformazioni giudicate finora erano senza lente e senza ponti. Il livello `Full` non è mai stato visto su un
  dispositivo: può avere difetti suoi e un costo mai misurato, e ogni giudizio su «cosa resta di Fluid-physics» si dà su
  quello.

## 3. Architettura di arrivo

### 3.1 In una pagina

**Un campo, tre strati, una porta**, come nello scheletro, con queste precisazioni (i motivi nei paragrafi indicati):

- **Un materiale, due modelli.** `FluidGlassModel.Liquid` è il materiale nuovo (API 33+ e shader sani);
  `FluidGlassModel.Classic` è il vetro di oggi, che resta nel codice **così com'è** perché è il ripiego sotto API 33, il
  ripiego per un driver che rifiuta, e ciò che `engine-wear` continua a usare (3.11).
- **Il campo** è una funzione `campo(p) → (distanza, gradiente)` con due nuclei: **a lastre** (1, 2, 4, 8 pezzi fusi con
  smooth minimum: quattro sorgenti dalla stessa stringa) e **ad anello** (96 vertici: la goccia in viaggio e le sagome
  libere di Fluid-physics). Tutto il resto dello shader è identico fra i nuclei (3.4, 3.7, 3.8). Il nucleo a lastre
  conosce il **raccordo continuo** degli angoli dell'engine: a riposo la sagoma `Liquid` segue la curva di
  `ContinuousCornerShape`, non un arco di cerchio (3.7).
- **Corpo** = catena di `RenderEffect` sulla cattura: saturazione → sfocatura → mescola nitido/sfocato a monte → **uno
  shader** (campo, lente, dispersione, velo, tinta, ombreggiatura del corpo, maschera). Si riesegue quando cambiano
  cattura, sagoma o un uniform del corpo (3.5, 3.6).
- **Luce** = shader **senza ingresso di sfondo**, disegnato dal nodo sopra il corpo e sotto il contenuto: filo scuro sul
  perimetro, riflessi chiari interni (due lobi, di serie in alto e in basso: è il bordo di iOS 27), bagliore del dito. A
  riposo è l'unico strato che si anima. **In viaggio la
  luce si calcola dentro lo shader del corpo** (il campo si valuta una volta sola; in viaggio il corpo si riesegue
  comunque a ogni fotogramma) (3.5).
- **Ombra** = fuori dalla sagoma, due componenti (contatto e ambiente): a riposo due maschere in cache, registrate come
  sola alfa, con alfa e colore applicati dal layer in disegno; in viaggio nello shader (3.5).
- **La porta** resta `DrawBackdropNode` (`bd/DrawBackdropModifier.kt:507`): cattura, vetro su vetro, export, qualità,
  tetti. Le ricette `Liquid` sono **una** (`glassRecipe`), chiamata da `glassSurface`, `glassControlSurface`,
  `fluidPhysicsSurface`, goccia, puck, piano flottante.
- **Una cattura per campo, un palco per trasformazione**: a riposo ogni grappolo di pezzi fusi ha la sua cattura; durante
  una trasformazione i pezzi coinvolti passano a un palco comune (3.7).
- **Fluid-physics resta come motore del movimento** (forme, transiti, guida esterna, goccia a molle, viaggi di serie) e
  perde tutto ciò che disegna in proprio (shader, bordo in cinque modi, ombra in tre) (3.8).
- **Sopra il materiale**: sonda dello sfondo con isteresi (3.9), striscia del bordo dello scorrimento (3.10), piano
  flottante, barre dichiarate, presentazioni dalla sorgente, tocco, geometria (sezione 6).

### 3.2 I tipi nuovi e dove vivono

Interni, in `gf/` (pacchetto nuovo `dev.antigravity.fluidengine.ui.glass.field`, formattazione a 2 spazi dell'engine, non
quella a 4 del renderer vendored):

| file | contenuto | nasce in |
|---|---|---|
| `gf/GlassFieldKernel.kt` | blocchi AGSL condivisi: preludio SDF (uno solo: oggi è duplicato fra `bd/internal/Shaders.kt` e `fp/FluidPhysicsShaders.kt:47`), nucleo a lastre con `MAX_PIECES` sostituito e raccordo continuo per pezzo, nucleo ad anello, `circleMap`, deformazione del punto interrogato; le **firme** dei blocchi di luce e d'ombra che il corpo include | F1A.1, anello in F1B.1 |
| `gf/GlassFieldGeometry.kt` | specchi Kotlin puri del campo (`sdRoundedRect`, `smin`, gradiente, deformazione): la verità dei test e del banco del movimento. Assorbe gli specchi di `fp/FluidPhysicsGeometry.kt` | F1A.1 |
| `gf/GlassBodyShader.kt` | `GlassBody1/2/4/8ShaderString`, `GlassBodyRingShaderString` | F1A.2, F1B.1 |
| `gf/GlassLightShader.kt` | `GlassLightBlock` (condiviso col corpo) e `GlassLight1/2/4/8ShaderString` | F1A.1 (blocco vuoto, perché il corpo compili), F1A.3 |
| `gf/GlassShadow.kt` | nodo dell'ombra a due maschere in cache (sola alfa; colore e alfa dal layer); blocco AGSL dell'ombra in viaggio | F1A.1 (blocco vuoto), F1A.4 |
| `gf/GlassRecipe.kt`, `gf/GlassLiquidProfile.kt` | `glassRecipe(...)`: da `GlassOptics` + `GlassTint` + ruolo + taglia + lato + stato adattivo agli uniform di corpo, luce e ombra. **Pura**, senza allocazioni per fotogramma. Il profilo tiene i numeri che `GlassOptics` non sa esprimere (filo scuro, riflessi, velo, due ombre). I profili delle ricette particolari stanno in file propri: `gf/GlassDropProfile.kt`, `gf/GlassPuckProfile.kt`, `gf/GlassPaintedProfile.kt` (F1B.3–5) | F1A.5 |
| `gf/GlassFieldEffects.kt` | `BackdropEffectScope.glassBody(plan, recipe)`: costruisce la catena e imposta gli uniform. Prima passa da `glassDrawInputs(...)`, **pura**: taglia, fattore di scope, raggi e ricetta così come arrivano allo shader (è il punto che il test di parità osserva: 4.4) | F1A.6 |
| `gf/GlassFieldPlan.kt` | `GlassFieldPlan`: pezzi (centro, mezze misure, 4 raggi, raccordo continuo, raggio di fusione), o anello; riquadri; deformazione. Contiene anche la regola **forma → piano** (3.7). È `PhysicsRenderPlan` (`fp/FluidPhysicsState.kt:888`) generalizzato e portato a 8 pezzi | F1A.6, F1B.1 |
| `gf/GlassFieldHealth.kt` | sonda per sorgente, verdetto per variante, riscaldamento | F0.1, F1A.7 |
| `gf/GlassProbe.kt`, `gf/GlassProbeScheduler.kt`, `gf/GlassAdaptiveFilter.kt` | miniatura dello sfondo e statistiche; quando leggere (puro: eventi di cattura e di revisione della sorgente, 3.9); media mobile e isteresi (pura) | F2.1 |
| `gf/GlassScrollEdgeShader.kt` | `GlassEdgeBlurShaderString` (nucleo separabile a raggio per pixel, portato da Haze) | F2.4 |
| `gf/GlassPlane.kt` | logica pura del piano flottante: registro dei pezzi, grappoli, accoppiamento per identità, classificazione delle transizioni, palco | F3.1 |
| `gf/GlassContentLensShader.kt` | deformazione e sfocatura del **contenuto** in viaggio (voci del menu «dentro la lente») | F5A.2 |
| `gf/trace/GlassTrace.kt` | modello e scrittore delle tracce del banco del movimento | F0.5 |

Pubblici, in `ui/fluid/` (prefisso `Fluid`, firme in 3.13):

| file | API | nasce in |
|---|---|---|
| `FluidGlassModel.kt` | `enum class FluidGlassModel { Liquid, Classic }`, `LocalFluidGlassModel` | F1A.6 |
| `FluidGlass.kt` | `FluidGlass` (`Regular`, `Clear`, `Identity`, `tint`, `interactive`), `Modifier.fluidGlass` | F2.2 (tipo), F3.2 (modificatore) |
| `FluidGlassAdaptive.kt` | `FluidGlassAppearance`, `LocalFluidGlassPreference`, inchiostro adattivo | F2.2, F2.3 |
| `icons/FluidIcons.kt` e i file generati accanto | `object FluidIcons`: il set curato, al tratto a peso 500 e pieno per la tab bar (generato: 3.14) | F0.8 |
| `FluidIcon.kt`, `FluidMetrics.kt` | `FluidIcon` (taglia e inchiostro dall'ambiente), `LocalFluidIconSize` (la forniscono i vetri dell'engine), `object FluidMetrics` (le taglie di R6; F3.5 lo completa con margini e forme) | F1A.11 |
| `FluidScrollEdge.kt` | `FluidScrollEdgeStyle`, `FluidScrollEdge`, `FluidSafeAreaBar` | F2.4, F2.5 |
| `FluidGlassContainer.kt` | `FluidGlassContainer`, `fluidGlassId`, `fluidGlassTransition`, `fluidGlassUnion`, `rememberFluidGlassNamespace`, `FluidGlassAnimation` | F3.2 |
| `FluidConcentricShape.kt` | `FluidConcentricShape`, `Modifier.fluidContainerShape`, `rememberFluidConcentricRadii` | F3.5 |
| `toolbar/FluidToolbar.kt`, `toolbar/FluidToolbarModel.kt` | `FluidToolbarScope`, `FluidToolbarPlacement`, `FluidButtonRole`, modello interno | F4A.1, F4A.2 |
| `FluidSearch.kt` | `FluidSearchSpec`, `FluidSearchPlacement`, `FluidSearchBehavior`: **tipo e contratto** | F4A.1 |
| `toolbar/FluidToolbarSearch.kt` | `FluidToolbarSearchSlot` (interno): il punto unico in cui schermata, barra in alto e barra in basso posano la ricerca | F4A.2 (posa il campo di oggi), F4B.2 (comportamento) |
| `FluidTransitionSource.kt` | `Modifier.fluidTransitionSource`, `FluidTransitionSource` | F5A.1 |
| `FluidGlassSheet.kt` | `FluidGlassSheet`, `FluidSheetDetent` | F5B.2 |

Tipi di oggi che cambiano: `GlassTint` guadagna **un** campo con default in coda, `mode: GlassTintMode = GlassTintMode.Fixed`
(`Fixed` = la pellicola dipinta com'è, cioè il comportamento di oggi; `Neutral` = il velo lo decide il materiale; `Colored` =
tinta alla Apple). `GlassOptics` non guadagna campi. `FluidForm.Group.MaxPieces` e `PhysicsMaxPieces` salgono insieme da 6 a 8.
`GlassRole` non cambia (aggiungere valori rompe i `when` esaustivi delle app: R2 §10). Aggiunte piccole a tipi pubblici che
esistono, tutte con default o di sola lettura: `drawBackdrop(…, onDrawLight = null)` (3.3); `FluidGlassDiagnostics` espone i
verdetti degli shader, i contatori di superfici per modello e di layer vivi, `compileAllShaders()` (servono ai test che
stanno in un altro modulo: 4.4) e `simulateApiLevel(level)`, che vale solo nelle build di debug e fa disegnare all'engine i
suoi ripieghi di Android 12 e 11 su un dispositivo più nuovo (4.4); `FluidContextAction` guadagna campi e un costruttore compatibile (3.11);
`fluidAppearanceSection` guadagna righe facoltative (F2.2, F6.5). Interni: `LayerBackdrop` porta una **revisione** (3.9);
`ContinuousCornerShape` rende leggibile all'engine il proprio `smoothing`.

I tipi di configurazione nuovi (`FluidGlass`, `FluidSearchSpec`, `FluidSheetDetent`, gli elementi della barra) sono
`@Immutable` con uguaglianza strutturale: un'istanza ricreata a ogni ricomposizione non deve invalidare niente.

### 3.3 La catena di resa: com'è oggi, come diventa

Oggi (R2 §1.1): una `glassSurface` = 4 layer vivi + 1 inutile (ombra interna mai disegnata) + 0–3 condizionali, tre
effetti sulla cattura, sagoma ritagliata dal clip hardware, pellicola e filo disegnati fuori dallo shader.

Modello `Liquid`:

```
glassSurface / glassControlSurface / fluidPhysicsSurface / goccia / puck / piano flottante
│   tutti: glassRecipe(...) + GlassFieldPlan  →  drawBackdrop(...)
├─ GlassShadowNode        PRIMA del nodo, fuori dal suo clip: due maschere in cache (contatto, ambiente), sola alfa;
│                         alfa e colore li mette il layer in disegno (adattivi senza ri-registrare). Assente in viaggio.
├─ graphicsLayer(layerBlock)   solo traslazione (deriva del tasto); mai scala (invariante 5)
└─ DrawBackdropNode
     layout: placeWithLayer(clip)   clip hardware sul rettangolo arrotondato dove la lastra non sporge mai;
                                    spento (`clip = false`) dove la lastra cede o viaggia: lì ritaglia lo shader
     draw:
     1. fitToTexture, updateEffects se cambia uno stato letto dagli effetti          (come oggi)
     2. refreshCapture: cattura = taglia + 2·padding, padding = max(0, sfocatura − altezza) + margine del campo
     3. drawLayer(cattura)  ← RenderEffect:
          ColorFilter(saturazione) → Blur(Clamp) → BlendMode(Plus, w·nitido, (1−w)·sfocato) → RuntimeShader(corpo)
     4. onDrawSurface: solo il filetto di `GlassEdge`, se chiesto                                (come oggi)
     4b. onDrawLight (aggiunta): drawRect con lo shader della LUCE (nessun ingresso; uniform letti in disegno) ← a riposo
     5. drawContent: icone, testo, vetro annidato
     6. onDrawFront: niente
     7. export su richiesta: 3 + 4 + 6, mai il contenuto e mai la luce                     (come oggi)
```

Cosa sparisce dal percorso `Liquid`: `HighlightNode` e il suo layer, `ShadowNode` a una maschera, `InnerShadowNode` (il
layer mai disegnato), la pellicola come `drawRect`, `glassMask` con il `saveLayer` della fascia. Il conto dei layer vivi di
una lastra ferma scende da 4(+1) a **3** (cattura, posa, ombra a due maschere nello stesso nodo); con l'ombra spenta (ruolo
`Content`) a 2. È un vincolo di fase, non un auspicio: lo verifica il test che conta i nodi (F1A.7), perché il dato di Haze e
quello dell'S25 dicono che a saturare è il numero di layer e passate prima dell'area (R3 cap. 9).

Cosa **non** cambia: quando la cattura si rifà (invarianti 1–3 di R2 §8), i tetti di texture, l'annidamento, l'export a forza
piena degli scrim, `sampleOnce`/`frozen`/`heldWhileMoving`, `FluidGlassQuality`.

**Dove sta la luce rispetto al contenuto.** Sotto. Oggi l'anello è sopra il contenuto e il bagliore sotto
(`ui/glass/interaction/GlassInteraction.kt:522`); con un solo strato di luce la scelta è una, e il bagliore sopra le icone le
slaverebbe. Il filo occupa l'ultimo punto percentuale del bordo, dove non c'è contenuto.

**Un solo modo di comporre.** Lo shader della luce restituisce un colore premoltiplicato e si posa in `SrcOver`: può
schiarire (riflessi, bagliore) e scurire (filo scuro) con la stessa passata. Sparisce la coppia «colore scuro
+ `SrcOver` sul chiaro, bianco + `Plus` sullo scuro» di `glassRimRecipe` (`ui/fluid/GlassMaterial.kt:486`) e con lei la
trappola dell'invariante 11. Il bordo di serie è quello di **iOS 27** (decisione, sezione 2): sul chiaro un filo scuro su
tutto il perimetro più un riflesso chiaro interno in alto e in basso (R5 M1, M4); sullo scuro il solo riflesso (R5 M3,
bassa). Curiosità utile: il filetto scuro che l'engine disegna oggi sul tema chiaro (nero al 28%, R2 §1.6) è più vicino a
iOS 27 di quanto lo fosse a iOS 26; ciò che manca è il riflesso, lo spessore assoluto e l'uniformità sul perimetro (oggi è
pieno sopra e sotto e spento sui fianchi). I due archi diagonali di iOS 26 (R4 A1) restano esprimibili con gli stessi
uniform e sono la variante «iOS 26» delle tavole di gusto.

**La luce non entra nel materiale esportato.** Oggi il nodo registra nell'export `onDrawBehind`, la cattura con gli effetti,
`onDrawSurface` e `onDrawFront` (`bd/DrawBackdropModifier.kt:922-927`); l'anello è un nodo a parte e il bagliore sta nel
contenuto, quindi nessuno dei due è esportato. Se la luce andasse in `onDrawSurface` il vetro annidato campionerebbe anche
filo e bagliore del pannello che lo ospita, e ogni fotogramma di bagliore renderebbe vecchio l'export, cioè rifarebbe la
catena di tutti i figli. Per questo `drawBackdrop` guadagna un parametro con default, `onDrawLight`, disegnato dopo
`onDrawSurface` e **fuori** dalla registrazione dell'export: il vetro su vetro resta quello della 2.13.0 (invariante 8). È
l'unica modifica certa al nodo vendored in F1A.6, marcata «Fluid Engine addition» come le altre.

**Dove vanno `intensity`, `opticalDepth`, la qualità, `edge` e `falloff` nel ramo `Liquid`.**

| ingresso di `glassSurface` | oggi (R2 §1.3) | `Liquid` |
|---|---|---|
| `intensity` (0 = assente, 1 = pieno) | scala saturazione, **raggio di sfocatura**, lente, pellicola, filo, ombra | scala saturazione, la mescola `w` (da nitido a smerigliato), lente, velo, tinta, forza della luce, alfa dell'ombra. Il raggio **non** cambia: il padding resta fermo (è l'uniform `materialize`, più `w` nella catena) |
| `opticalDepth` | lente, filo, ombre | lente, luce, ombra; non velo né smerigliatura |
| `FluidGlassQuality` | lente, alfa di filo e ombra, sfocatura fra 0,45 e 1, frangia spenta sotto 0,75, cattura a metà sotto 0,7; mai la pellicola | identico: lente, luce, ombra, raggio fra 0,45 e 1, dispersione, risoluzione; mai il velo |
| `pressed` | approfondisce lo spostamento | identico (`refraction`) |
| `edge` e `tint.hairline` | filetto di mezzo dp in alto o in basso (`drawGlassTint`, `ui/fluid/GlassMaterial.kt:1800-1840`) | identico, in `onDrawSurface` |
| `falloff = FadeDown` | la fascia | **resta `Classic`** qualunque sia il modello, da F1A fino a F4A; da F4A diventa la striscia del bordo (3.10). In F2.5 non è stato fatto: `FluidScreen` usa la striscia da sé, una `glassSurface(falloff = FadeDown)` scritta da un'app resta la fascia (chiusura di F2) |
| `glassMask` (il `saveLayer` delle dissolvenze) | attorno al renderer | non serve: la dissolvenza è `materialize` |

### 3.4 Gli shader

Tutte le sorgenti sono `const val` Kotlin, composte con i template `$Nome` che il banco sa già risolvere
(`tools/glassbench/kotlin_sources.py`): **la sorgente è una sola**, il banco la legge con `kotlin:Nome`. Discipline ereditate
da `fp/FluidPhysicsShaders.kt:1-22`: sorgenti costanti, un passaggio del campo per pixel, cicli a limite costante con uscita
su uniform, indici costanti, distanze in `float` e colori in `half`, niente derivate.

| programma | ingressi | varianti | a cosa serve |
|---|---|---|---|
| `GlassBody{1,2,4,8}ShaderString` | `uniform shader content` (la mescola di 3.6) | 4, da `MAX_PIECES` | corpo a lastre: fermo, gruppi, viaggi fra lastre |
| `GlassBodyRingShaderString` | `content` | 1 | corpo ad anello: goccia in viaggio, sagome libere |
| `GlassLight{1,2,4,8}ShaderString` | nessuno | 4 | luce a riposo delle lastre |
| `GlassEdgeBlurShaderString` | `content` | 1 (direzione come uniform) | bordo dello scorrimento, due passate |
| `GlassContentLens{Slab,Ring}ShaderString` | `content` (il layer del contenuto) | 2 | contenuto deformato dalla lente in viaggio (F5A) |

**Dopo S1 (cancello C3): le varianti a lastre sono due, `1` e `8`**, perché la variante a 8 con uscita su `pieceCount`
costa come quella tagliata sul conteggio. I programmi scendono da dodici a otto: `GlassBody1`, `GlassBody8`,
`GlassBodyRing`, `GlassLight1`, `GlassLight8`, `GlassEdgeBlur`, `GlassContentLensSlab`, `GlassContentLensRing`. Dove il
piano scrive `Body2` o `Body4` si legge `Body8`. Si scaldano dopo il primo fotogramma, non all'avvio (cancello C6).

Dodici programmi nel disegno di partenza. Una **sagoma libera ferma** (`FluidForm.Poly` a riposo: `restFormNow()` la restituisce,
`fp/FluidPhysicsState.kt:425-432`) non ha una variante di luce: tiene `lightInBody = 1` anche a riposo, cioè il suo bagliore
ripaga la catena. È il Playground e poco altro; un tredicesimo programma (`GlassLightRing`) si aggiunge solo se in F1B una
sagoma libera ferma e toccata risulta fuori dal fotogramma. La dispersione non è più una sorgente a parte: è un uniform (tre campioni invece di sette, R3 cap. 9), con
un ramo su uniform. Ogni programma nuovo è uno scatto alla prima compilazione: si scaldano all'avvio (F1A.7), e la misura (g)
della sessione S1 dice quanto pesa.

**Uniform del corpo** (oltre alla geometria del nucleo, che è quella di oggi più il raccordo: `offset`, `pieceCount`,
`pieceRect[N]`, `pieceRadii[N]`, `pieceBlend[N]`, `pieceSmooth[N]` per le lastre; `vertCount`, `verts[96]`, `bbox`, `normalSmooth`, `soften`, `restCenter`,
`restHalfSize`, `restRadii`, `dropReach` per l'anello, come in `fp/FluidPhysicsEffects.kt:120-160`, `:232-299`):

| uniform | significato | viene da |
|---|---|---|
| `flex` (`float4`), `flexCenter` | matrice inversa 2×2 della flessione attorno a un centro: `p' = c + S⁻¹(p − c)`; identità a riposo | F6.1 |
| `thickness` | fin dove agisce il bordo (px) | `refractionHeight` con la regola della taglia |
| `refraction` | spostamento massimo al bordo, negato | `refractionAmount · (1 + pressione · pressedDepthBoost)` |
| `dome` | peso della cupola 0..1 | `depthEffect` |
| `dispersion` | 0..1, tre campioni | `dispersion` |
| `magnify` | ingrandimento della lente in moto (c'è già) | goccia |
| `materialize` | 0 = l'ingresso nitido, 1 = materiale pieno: scala insieme lente, velo, tinta, luce in corpo, ombra in corpo | `intensity` (3.3) e comparsa (F3.3) |
| `veilColor`, `veilAdapt` | velo del corpo e quanto segue la luminanza dell'ingresso | profilo + lato + sonda |
| `tintColor`, `tintMode` | 0 = pellicola fissa (compatibilità), 1 = tinta la cui luminosità segue lo sfondo | `GlassTint.mode` |
| `bodyShade` | gradiente del corpo verso i bordi | profilo |
| `dim` | scurimento sotto la variante `Clear` | `FluidGlass.Clear` |
| `lightInBody` + gli uniform della luce e dell'ombra | 1 solo in viaggio: il blocco `GlassLightBlock` gira dentro il corpo | motore |
| `aa` | antialias della maschera (1,25 px di scope, come oggi) | costante |

**Uniform della luce**: la stessa geometria e la stessa `flex`; `rimWidth` (px, **assoluto**), `rimDark` (colore e forza
del filo scuro sul perimetro: zero sul lato scuro), `reflexDir` (asse dei due lobi di riflesso: di serie verticale, alto e
basso; ruotabile dal sensore e per la variante «iOS 26»), `reflexWidths` (ampiezza dei due lobi), `reflexStrength`,
`reflexDepth` (quanto il riflesso rientra verso l'interno prima di tornare al corpo), `reflexFloor` (quanto riflesso resta
fuori dai lobi), `glowCenter`, `glowRadius`, `glow`, `glowFill` (quanto il bagliore ha riempito l'elemento), `lightColor`,
`materialize`, `aa`; per l'ombra in viaggio `shadowOffset`, `shadowRadii` (contatto, ambiente), `shadowAlphas`,
`shadowColor`.

### 3.5 Corpo, luce, ombra: chi fa cosa e quando si riesegue

| strato | contiene | si riesegue quando | costo a riposo |
|---|---|---|---|
| corpo | lente, dispersione, velo adattivo per pixel, tinta, ombreggiatura, maschera | cattura nuova; taglia o sagoma; un uniform del corpo (pressione che approfondisce la lente, comparsa, flessione) | nullo: HWUI tiene l'uscita finché né contenuto né effetto cambiano |
| luce | filo scuro, riflessi interni, bagliore del dito, luce dal sensore | a piacere: un `drawRect` con uno shader senza letture di texture | il costo dello shader a ogni fotogramma in cui lo schermo si ridisegna (non è un layer in cache): lo misura S1 (b); se pesa, la luce ferma si registra in un layer come fa oggi l'anello (F7, leva 1) |
| ombra | contatto + ambiente | taglia, forma o raggio (maschere); alfa e colore mai | nullo |

Perché la luce è separata **solo a riposo**: R3 cap. 1 dimostra che un uniform che cambia è un `RenderEffect` nuovo, e un
`RenderEffect` nuovo rifà la sfocatura. Bagliore, luce dal sensore e luce che corre sul bordo sono proprio le cose che si
animano mentre la lastra è ferma: stanno fuori dalla catena. In viaggio la geometria cambia a ogni fotogramma, il corpo si
riesegue comunque, e tenere la luce fuori vorrebbe dire valutare il campo due volte (per l'anello: due cicli da 96 lati per
pixel). Lo stesso blocco AGSL (`GlassLightBlock`) entra nelle due sorgenti: al passaggio viaggio→riposo la differenza attesa
è l'arrotondamento a 8 bit di un livello sul filo. Se sul tablet si vede uno scalino (S2), il ripiego è tenere
`lightInBody = 1` anche a riposo sulle sole superfici fisiche, pagando il loro bagliore con la catena.

**Deciso dopo S1 (cancello C1): il corpo resta a un layer**, e la luce a riposo non va in un layer (0,1 ms per tre
elementi). Il capoverso che segue resta come ripiego, da rileggere solo se S2 lo riapre.

**Il rischio che può cambiare questa sezione.** Se la misura (c) di S1 dice che un cambio di soli uniform sul corpo non sta
nel fotogramma sulle lastre che ne hanno bisogno (pressione, flessione, comparsa), il corpo passa a **due layer**: un primo
layer con cattura e sfocatura (stabile, tenuto da HWUI), un secondo che lo disegna con il solo shader. Un layer in più per
lastra, in cambio di gesti che non ripagano la sfocatura. È un cambio dentro `gf/GlassFieldEffects.kt` e
`bd/DrawBackdropModifier.kt`, non della ricetta né degli shader: per questo la decisione si prende in F0 e non blocca il
lavoro sul banco.

**Ombra.** A riposo due maschere sfumate in un nodo solo, come fa oggi `ShadowNode` con una
(`bd/shadow/ShadowModifier.kt:88-160`), estese con il tetto d'area dei layer ausiliari (`HighlightLayerMaxPx`, 1024 px). In
viaggio nello shader (campo valutato nel punto spostato): sostituisce `PhysicsShadowLayers` e `fluidPhysicsShadow`
(`fp/FluidPhysicsShadow.kt:188`, `:67`). «Più forte sul testo» non chiede il secondo ingresso: è la varianza di luminanza
della miniatura della sonda (R3 cap. 6, **non provato**: la prova sta in F2.1).

Due precisazioni sull'ombra. (i) In `ShadowNode` sono proprietà del layer solo alfa e modo di comporre; il **colore** sta
nel `Paint` registrato ed è fra le condizioni che rifanno la maschera (`recordedColor`,
`bd/shadow/ShadowModifier.kt:109, 128-129, 137`). Un colore guidato dalla sonda ogni 100–150 ms rifarebbe e ricaricherebbe
due maschere sfocate su CPU a quella cadenza. Quindi il nodo nuovo registra le maschere in **sola alfa** (bianco) e applica
colore e alfa in disegno con il filtro di colore del layer: nessuno dei due ri-registra. (ii) Riposo e viaggio usano due
algoritmi (maschera sfumata contro campo nello shader), quindi due profili di caduta: con l'ombra corta di iOS 27 (2–4%)
lo scarto è piccolo, ma sotto un menu o sul testo può vedersi. La parità dell'ombra al passaggio viaggio→riposo è una prova
di F1B.6 e una voce di S2, come quella della luce.

### 3.6 Sfondo nitido e sfondo sfocato: via A

Scelta: **via A di R3**, la mescola a monte.
`createBlendModeEffect(dst = filtroColore(1 − w) ∘ sfocatura, src = filtroColore(w), Plus)`, poi lo shader con un ingresso.

Perché, oltre al costo nullo: la mescola `w` è ciò che permette di **animare la smerigliatura senza toccare il raggio di
sfocatura**. Il raggio decide il padding della cattura, e un padding che cambia rifà la cattura a ogni fotogramma (invariante
1). Con `w` la comparsa per lente (da nitido a smerigliato), il materiale «limpido in viaggio e smerigliato negli ultimi
100–150 ms» (R4 B1, media) e la variante `Clear` sono tutti lo stesso raggio con un peso diverso.

Quando si passa a **B** (due nodi runtime sommati con `Plus`, il campo valutato due volte): solo se, nel confronto di F1A fra
banco e ritagli Apple (`rif/ritagli/A_lente_griglia_f1485_f1700.jpg`, `A5_smerigliatura.jpg`), la banda rifratta al bordo dei
piccoli risulta impastata dalla sfocatura e i critici o Alessio la segnano. In quel caso B entra **solo sui piccoli**
(tasti, capsule), come variante della ricetta (`sharpRim`), e il costo si misura in S2. Quando si passa a **C** (atlante):
solo se B serve e in S2 non regge il fotogramma; C non l'ha provata nessuno su HWUI, quindi prima una prova nella pagina
«Misure». Onestà: né R4 né R5 sanno misurare la forza della lente o il raggio di sfocatura (R5 M1: il confronto fra le due
versioni «non è riducibile a una gaussiana»), quindi questa decisione si prende a occhio su tavole di confronto, non su un
numero.

**`w` è una dissolvenza, non una sfocatura intermedia.** Con `w = 0,26` resta esattamente il 26% del contrasto, ma con le
lettere nitide e grigie sopra la loro copia sfocata: passerebbe la misura del contrasto e non sembrerebbe smerigliato (ed è
un'immagine doppia, vietata da A2). Regola: **a riposo la variante `Regular` ha `w = 0`** e la smerigliatura la fa il
raggio; `w > 0` vive solo nei transitori (comparsa, ultimi 100–150 ms di un viaggio) e nella variante `Clear`. Per questo
la smerigliatura si misura su due grandezze, contrasto residuo **e** nitidezza (4.2), e i transitori si guardano con
`first` e `last` per l'immagine doppia (F3.3).

### 3.7 Il campo: pezzi, tetto, grappoli, palco

- **Tetto**: 8 pezzi per campo (la variante più grande), **4 di serie** come soglia oltre la quale il piano preferisce
  dividere. Motivi: Haze fonde al massimo 4 (R3 cap. 2); la barra di Apple che cambia contesto ne ha 5–6 in transito; la
  stima di costo dice 5,3 a 4 pezzi e 8,2 a 8 contro 2,4 a uno (R3, in istruzioni di CPU: il rapporto vero su GPU lo dà la
  misura (d) di S1). Oltre 8 pezzi a distanza di fusione il grappolo si divide nel punto di varco più largo e le due metà
  non si fondono fra loro: si vede come due gruppi vicini, non come un errore.
- **Variante scelta per conteggio** (dopo S1, cancello C3): 1 pezzo → `Body1` (un rettangolo arrotondato senza ciclo),
  2–8 → `Body8` con uscita su `pieceCount`. Nel disegno di partenza erano quattro (2 → `Body2`, 3–4 → `Body4`,
  5–8 → `Body8`). Il cambio di variante a metà gesto è un cambio di programma: i programmi sono scaldati, e il piano sceglie
  la variante **del viaggio intero** alla partenza (il massimo fra partenza e arrivo), mai a metà.
- **Grappolo** = pezzi dello stesso contenitore con stessa variante di vetro, a distanza ≤ `spacing`. **A riposo ogni
  grappolo è un campo con la sua cattura** (un gruppo di una barra è già *un* pezzo: una capsula con dentro N icone, non N
  vetri).
- **Palco** = durante una trasformazione i pezzi coinvolti (partenza e arrivo) spengono il proprio vetro e li disegna **una**
  superficie, grande quanto l'unione dei riquadri di partenza e arrivo più il margine dell'oltrepasso, tenuta ferma per tutto
  il viaggio (`heldWhileMoving`, rinfresco a 110 ms). È il meccanismo che la barra ancorata ha già (`FluidBarPiece`,
  `FluidBarPieceSink`, `FluidBarJourney`, `ui/page/FluidPageBar.kt:127-152`, `ui/page/FluidPageAnchoredBar.kt:409-433`),
  generalizzato.
- Perché non «un palco fisso grande quanto il contenitore»: una barra in alto su tablet è larga 2560 px con due gruppi agli
  estremi; una cattura sola sfocherebbe 2560 px per mostrare due capsule. Il prezzo della scelta è il **passaggio di
  consegne** riposo↔palco (due catture, una all'inizio e una alla fine) che deve essere invisibile: lo è per costruzione solo
  perché riposo e palco usano la stessa ricetta e lo stesso shader (test di parità in F1B.6). Ripiego se in S3 il passaggio
  si vede: palco permanente per le barre (sono sottili), tenendo i grappoli solo per i contenitori liberi.
- **Margine del campo**: le lastre che cedono o viaggiano hanno bisogno di pixel fuori dal proprio riquadro. Il meccanismo
  c'è: la cattura è già `taglia + 2·padding` con `offset = −padding` nello shader (`bd/effects/Lens.kt:51-53`,
  `:72`). Il margine si somma al padding ed è **fisso per la vita della superficie** (non per fotogramma): zero per le lastre
  che non cedono, una frazione del lato corto per le altre (il numero in F6.1).
- **Raccordo continuo.** Le forme dell'engine sono `ContinuousCornerShape` (`ui/fluid/FluidShape.kt:38`) e `FluidForm.Slab`
  porta `smoothing`, «onorato a riposo» (`fp/FluidForm.kt:63-69`). Oggi la curva che si vede all'angolo la disegnano
  pellicola e anello sul path esatto, e il clip hardware ripete la stessa scelta per non mostrare due curve
  (`bd/internal/ShapeProvider.kt:129-142`). Nel modello `Liquid` maschera e filo escono dal campo, quindi il campo deve
  conoscere quella curva:
  - **piccoli** (lato lungo sotto `SmallShapeCutoffPx`, 256 px): l'engine disegna già un rettangolo arrotondato col raggio
    equivalente (×0,82, `ui/fluid/FluidShape.kt:73-83`, `:117-133`); il campo usa lo stesso raggio. Niente cambia. Una
    capsula è un semicerchio esatto in entrambi i casi;
  - **grandi a riposo** (pannelli, menu, fogli, card): `pieceSmooth` porta il profilo dell'angolo da cerchio a una
    superellisse adattata alla costruzione dell'engine. Prova fatta per questo piano
    (`artifacts/liquid-glass/bench/piano/angolo_continuo.py`): con `smoothing` 0,6 l'arco di cerchio al raggio nominale si
    scosta dalla curva continua fino all'**1,25% del raggio** (≈1 px a 84 px di raggio, cioè 28 dp a densità 3); una
    superellisse di semiasse 1,18 r ed esponente 2,45 fino allo **0,5%** (≈0,4 px allo stesso raggio, 0,7 px a 144 px). La
    distanza fuori dal contorno è approssimata, il contorno no: lo spessore del filo varia di qualche punto percentuale
    lungo l'angolo. Il clip hardware resta il rettangolo arrotondato al raggio nominale, come oggi;
  - **in viaggio** l'angolo è circolare, come oggi (`FluidForm.Slab.smoothing`): `pieceSmooth` sale da 0 al valore di
    riposo nell'ultimo tratto del viaggio invece di scattare all'arrivo, che è meglio di oggi (dove il path continuo arriva
    «in punto all'1»);
  - **se mezzo pixel si vede** sui raggi più grandi (fogli): quelle sole superfici passano a riposo al nucleo ad anello,
    campionato dal path continuo, con la luce registrata in un layer. È il ripiego, non la partenza: costa un ciclo da 96
    lati per pixel di fascia.
  La scena `f1a/angolo-continuo` del banco mette accanto path dell'engine, campo circolare e campo raccordato, ingranditi,
  e un test JVM misura lo scarto sul contorno (F1A.1).
- **Forma → piano.** `RectangleShape` → raggi zero. `CornerBasedShape` (comprese `ContinuousCornerShape`, col suo
  `smoothing`, e le capsule) → i quattro raggi alla taglia del nodo, tetto a mezzo lato corto. `FluidConcentricShape` → si
  risolve al layout in quattro raggi e rientra nel caso precedente; da sola vale il proprio minimo. Ogni altra `Shape` il
  cui `Outline` è generico → **quella superficie resta `Classic`** (oggi lì la lente si spegne in silenzio,
  `bd/effects/Lens.kt:139`): nessun componente dell'engine ci mette del vetro, e portarla sull'anello non è in questo piano.

### 3.8 Fluid-physics: cosa resta e cosa si sostituisce

Premessa obbligata: dalla 3.0.0 il motore ha girato a `Balanced`. Tutto ciò che segue è una decisione di progetto che la
sessione S1 deve confermare **guardando il livello `Full`** (cancello C2 di F0).

| resta | perché |
|---|---|
| `FluidForm` (`Slab`, `Poly`, `Group`), `FluidCornerRadii` | API pubblica; è il vocabolario del campo |
| `FluidPhysicsState`: `morphTo`, `snapTo`, `driveExternally`, transiti (`SlabTransit`, `RingTransit`), scalo, oltrepasso come gonfiore della geometria | è la parte che dà «la sagoma in viaggio non è mai un rettangolo» (R4 B1, alta) senza scalare un layer |
| `LiquidDrop` (48 molle, `fp/FluidPhysicsLiquid.kt:92`) e l'anello a 96 punti | è l'unica cosa nell'engine che produce la sagoma «panciuta e storta» dei frame; le sue molle di serie (`dropOpen`: smorzamento 0,72, rigidezza 500, `ui/fluid/FluidMotion.kt:219-228`) cadono dentro l'intervallo che R4 ricava per il menu (0,65–0,75 e 500–800, **bassa**) |
| `FluidPhysicsJourney`, accoppiamento dei pezzi, specchi geometrici, `fluidPhysicsContent`, `fluidPhysicsClip` | logica provata da 18 file di test |
| `FluidPhysicsTier` | `Full` diventa «materiale `Liquid`»; `Balanced` e `Lite` restano come sono |

| si sostituisce | con |
|---|---|
| le quattro sorgenti AGSL di `fp/FluidPhysicsShaders.kt` | i nuclei di `gf/` con il blocco di materiale unico |
| `physicsLensUniforms` (`fp/FluidPhysicsMaterial.kt:145`), che rifà a mano la formula di `glassSurface` | `glassRecipe` |
| `PhysicsRimRenderer`, `DropRimMesh` (`fp/FluidPhysicsRim.kt`): bordo a riposo, in viaggio, a rampa, a mesh | la luce: strato a riposo, blocco in corpo in viaggio |
| `PhysicsShadowLayers`, `fluidPhysicsShadow` | l'ombra unica |
| tinta come `drawPath` o nello shader secondo i casi (`tintInShader`, `fp/FluidPhysicsState.kt:962`) | sempre nello shader |
| limite «gruppo ≤ 6 pezzi» | 8 |

Si poteva scegliere l'opposto: buttare l'anello e fare tutto con lastre fuse più deformazione. Non lo faccio perché l'anello è
la sola via per una sagoma irregolare *non* ottenibile come unione di rettangoli (la goccia inclinata, il «fagiolo» di R4 B1),
e perché costa già solo nella fascia attorno alla sagoma (`PhysicsDropBandBlock`). Il prezzo: un nucleo in più da tenere
vivo. **Cosa farebbe cambiare idea** (S1): l'anello a `Full` che non sta nel fotogramma sulla finestra di un menu grande, o
difetti di resa propri del livello mai visto (normali mediate, fascia, frangia). Ripiego: il viaggio usa il nucleo a lastre
con la deformazione `flex` guidata dai modi bassi della goccia (baricentro, allungamento, inclinazione) e l'anello resta alle
sole sagome libere.

### 3.9 Adattività

Due velocità, come R3 cap. 3:

- **nello shader, per pixel, senza latenza**: il velo del corpo segue la luminanza dell'ingresso sfocato (`veilAdapt`); la
  tinta `Colored` tiene la tonalità e fa seguire la luminosità (R4 A7, alta: 100% su bianco, 58% su nero);
- **sulla CPU, poche volte al secondo**: `GlassProbe` registra una miniatura (8×8 o 16×16) del fondale del pannello in un
  `GraphicsLayer`, la legge con `toImageBitmap()`, ne ricava luminanza media, **varianza** e colore medio. Al più ogni
  100–150 ms, mai durante un lancio veloce. Da lì: il **lato** (chiaro/scuro) dei piccoli con isteresi a due soglie e
  permanenza minima, l'**inchiostro** di icone e testo, l'alfa dell'ombra (dalla varianza), il colore dell'ombra (dalla
  media).

**Dopo S1 (cancello C5): la lettura non passa da `toImageBitmap()`.** Sul Tab S9 ferma il filo principale circa 5 ms a
lettura, qualunque sia la taglia della miniatura, e chiamata da un altro filo fa cadere HWUI (registra un nodo suo sul
filo che la chiama: SIGSEGV riprodotto). Le miniature si **registrano sul filo principale** e si **leggono con un
`HardwareRenderer` che rende in un `ImageReader`**: uno per finestra, una casella per sonda, la richiesta fatta dopo il
disegno della finestra, i conti su un `HandlerThread`. Provato in S1-bis (`artifacts/liquid-glass/sessioni/S1-bis.md`;
il prototipo è `sample/…/measure/ProbeReader.kt`): nessun fotogramma perso in più con 4 sonde ogni 100 ms, pixel
identici, 3 ms dalla richiesta al numero. Un `RenderNode` dell'albero della finestra si può disegnare dentro un secondo
`HardwareRenderer`: era l'incognita, e regge. Il resto di questa sezione (segnali, schedulatore, filtro) non
cambia; dove il testo dice `toImageBitmap()` si legge «la lettura asincrona».

**Quando si sveglia la sonda.** Non «quando la superficie ricattura»: una sorgente che si ri-registra è raccolta per
riferimento dalle superfici che la rigiocano, senza che nessuna ricatturi (`bd/DrawBackdropModifier.kt:749-772`; è
l'invariante 3, che resta). Sotto un vetro fermo lo sfondo può passare da bianco a nero, il corpo lo mostra subito, e una
sonda agganciata a `needsRecord` non lo saprebbe mai. I segnali sono tre, nessuno dei quali chiede una cattura in più:

1. **revisione della sorgente**: `LayerBackdrop` porta un contatore che `LayerBackdropNode` incrementa quando ri-registra
   il proprio layer (`bd/backdrops/LayerBackdropModifier.kt:104-110`), e avvisa chi si è iscritto. Una sorgente tenuta ferma
   (`frozen`) non ri-registra e quindi non sveglia nessuno: giusto così;
2. **spostamento relativo**: la sonda è un nodo che conosce la propria posizione rispetto alle sorgenti, come la superficie;
3. **sorgenti che non sono registrazioni** (un `CanvasBackdrop`, per cui anche la superficie ricattura a ogni fotogramma):
   lettura a cadenza fissa e bassa finché il nodo è in scena.

**Chi la possiede e come scorre.** La sonda è un nodo a sé (`GlassProbeNode`, interno, in `gf/GlassProbe.kt`), che il ramo
`Liquid` di `glassSurface` mette accanto a `drawBackdrop` e che riceve lo stesso `Backdrop`: non tocca la firma pubblica di
`drawBackdrop` né lo stato privato di `refreshCapture`. Sonda solo il vetro «radice»: una superficie annidata in un pannello
di vetro o iscritta a un contenitore prende lato e inchiostro da chi la ospita. `toImageBitmap()` è una funzione sospensiva
e non può stare nel disegno, quindi: gli avvisi (che arrivano durante il disegno della sorgente) non scrivono stato e non
lavorano, lasciano solo un segnale in un canale a un posto; una coroutine del nodo, partita in `onAttach`, li consuma,
chiede a `GlassProbeScheduler` (puro) se e quando leggere, registra la miniatura **solo** se è cambiata la geometria (la
miniatura tiene le sorgenti per riferimento: dopo una revisione basta rileggerla), legge, calcola le statistiche, le passa
al filtro e scrive lo stato di snapshot (`FluidGlassAppearance`) fuori dal disegno. Il cancello C5 misura il costo della
lettura; la correttezza del flusso la provano il test dello schedulatore e la prova «bianco → nero» di F2.1.

La decisione è del **contenitore** (una barra gira tutta insieme: R1 C1, «adattamento uniforme») e **solo dei piccoli**:
`GlassLiquidProfile` marca i ruoli che girano (`Interactive`, `Floating`, barre e tab bar) e quelli che scuriscono in
continuo (`Modal`, pannelli, barre laterali: R4 A6, alta). Oggi il lato viene dal tema in un punto solo,
`GlassDefaults.isDarkSurface()` (`ui/fluid/GlassMaterial.kt:1271`): resta la sorgente **iniziale** e il ripiego; sotto `Liquid`
lo sovrascrive lo stato adattivo della superficie. La soglia del giro è incerta anche su iOS 27: in R5 M3 una barra chiara
sopra una foto a luma 51 resta chiara (corpo 141–146), cioè o la soglia non è raggiunta o il giro è più restio che in
iOS 26; un'inquadratura non decide. Si tara in S3.

### 3.10 Bordo dello scorrimento

Una **striscia**, non una lastra: nessuna sagoma, nessuna lente, nessun filo. Catturata con `drawPlainBackdrop`
(`bd/DrawBackdropModifier.kt:84`) a metà risoluzione, due nodi runtime in catena (orizzontale, verticale) con raggio per
pixel da una rampa, velo verso il colore del fondo e scurimento sul contenuto scuro nella seconda passata. Il nucleo è quello
di Haze (`SemanticBlurKernel`, Apache-2.0: 20 coppie più il centro per passata), portato con intestazione e voce
`LICENSES/Haze.md`. La striscia **esporta** se stessa come fa oggi la fascia (`exports = barGlass`,
`ui/fluid/FluidScreen.kt` in `FluidTopBar`): i tasti della barra rifrangono il contenuto già dissolto, non la pagina cruda.
Sotto `Classic` e sotto API 33 resta `FluidTopBarGlass` con `GlassFalloff.FadeDown`.

**Dopo S1 (cancello C4): confermate le due passate; la risoluzione (piena o metà) si sceglie a occhio in F2.4, partendo
dalla piena, perché sul tablet stanno nel fotogramma tutte e due.** Il primo fotogramma lento della striscia visto in
S1 era la compilazione a freddo del suo programma, non la nascita delle superfici (S1-bis: una seconda striscia costa
3,9 ms a metà risoluzione): il programma della striscia entra nel riscaldamento di F1A.7, e non serve altro.

**L'aspetto è quello di iOS 26, per decisione** (sezione 2): il contenuto si dissolve sotto i tasti con sfocatura e velo
progressivi (R4 B7), senza fascia e senza taglio. iOS 27 ha sostituito questo aspetto con una fascia uniforme a taglio netto
(R5 E1: dalla cima a 0,21 D sotto i tasti, velo 0,62–0,81, sfocatura uniforme, filo separatore): è proprio ciò che Alessio
ha chiesto di togliere, e **non si fa**. Conseguenze: `Automatic` vale il comportamento di iOS 26 (morbido sul telefono);
`Soft` e `Hard` sono quelli di iOS 26; su contenuto scuro la striscia **scurisce** (R4 B7), non schiarisce come la fascia di
iOS 27. Il materiale dei tasti che ci stanno sopra è invece quello di iOS 27: la combinazione non esiste su nessuna
versione di iOS, quindi il suo aspetto insieme (filo scuro del tasto sopra il contenuto dissolto) si giudica a occhio in F2.

### 3.11 Compatibilità

**Le API pubbliche di oggi compilano tutte.** Regola: nessuna firma tolta, nessun parametro tolto o riordinato, campi nuovi
con default in coda; l'unica eccezione alla coda è `FluidContextAction`, e ha la sua riga qui sotto.

| API | cosa succede |
|---|---|
| `glassSurface(state, tint, shape, edge, falloff, intensity, role, optics, opticalDepth, pressed, exports, layerBlock, sampleOnce, resampleIntervalMillis, frozen, heldWhileMoving, nestInContainer)` | firma identica (`ui/fluid/GlassMaterial.kt:1320-1370`). Dentro: `if (modello == Liquid) percorsoNuovo else corpoDiOggi` (il corpo di oggi resta verbatim) |
| `GlassOptics` (17 campi) | invariata. Sotto `Liquid` è **tradotta**: `blurScale`, `refractionHeight/Amount`, `depthEffect`, `dispersion`, `vibrancy`, `pressedDepthBoost`, `edgeFloor`, `backdropResolution`, `sizeResponse` valgono come oggi; `shadowRadius/Alpha` e `highlightAlpha/Angle` **pesano** l'ombra e la luce del profilo (rapporto col valore di serie del ruolo); `highlightWidth` non allarga più il filo oltre il tetto del profilo; `innerShadow*` è ignorata (è zero in ogni ruolo) |
| `GlassTint(overlay, fallback, hairline)` | costruttore a tre argomenti valido; `mode = Fixed` di default: una tinta scritta a mano resta la pellicola dipinta. Le tinte di `GlassDefaults` passano a `Neutral` |
| `GlassDefaults` (`optics`, `buttonOptics`, `panelOptics`, `stackedContentOptics`, le 16 tinte, `isDarkSurface`) | firme identiche; i valori servono a `Classic` e alla traduzione |
| `GlassRole` | invariato |
| `GlassFalloff.FadeDown`, `GlassEdge`, i parametri `barTint`, `FluidScreenDefaults.GlassFadeTail/ShieldDeadZone/ShieldRampDistance` | restano, deprecati. Una `glassSurface(falloff = FadeDown)` resta `Classic` da F1A a F4A (la fascia di oggi, intatta); da F4A sotto `Liquid` diventa la striscia del bordo morbido (in F2.5 non è stato fatto: chiusura di F2); `barTint` è ignorato |
| `fluidPhysicsSurface(state, backdrop, tint, role, optics, tier, intensity, tintFrom, tintBlend, opticsFrom, opticsBlend, sampleOnce, exports, pressState)` | firma identica (`fp/FluidPhysicsSurface.kt:76`) |
| il pacchetto `glass.backdrop` (tutto pubblico: `drawBackdrop`, `lens`, `blur`, `Highlight`, `Shadow`…) | invariato; `lens()` continua a esistere per chi chiama `drawBackdrop` a mano, con il difetto `radiusAt` corretto (F0.2) |
| `actions: @Composable RowScope.() -> Unit` | resta; `toolbar = { }` è un parametro **accanto** (F4A) |
| `FluidContextAction(label, icon, destructive, enabled, startsSection, selected, onClick)` (`ui/fluid/FluidGlassModal.kt:310-329`) | i campi nuovi (`subtitle`, `children`, `keepsMenuOpen`) vanno **prima** di `onClick`, come vuole il tipo («prima di `onClick`, così la lambda in coda continua a essere l'azione»): dopo, la lambda in coda non compilerebbe più da nessuna parte. Ma così la chiamata posizionale a sette argomenti `FluidContextAction("X", null, false, true, false, false, {})` passerebbe la lambda a `subtitle`. Quindi resta un **costruttore secondario con la firma di oggi** a sette parametri, che delega al primario; la chiamata posizionale e quella con tutti e sette i nomi risolvono su di lui. Garantite: costruzione e `copy` con i nomi. Non garantita: la destrutturazione posizionale (`component7` non è più `onClick`); nel repo le chiamate sono nominate o con la lambda in coda. Il caso posizionale entra in `GlassCompatSignaturesTest` (F5A.3) |

**`engine-wear`.** `FluidWearGlass.kt:37` costruisce un `GlassOptics` con 14 argomenti nominati e tre `GlassTint` a tre
argomenti: continuano a compilare perché nessun campo è stato tolto e l'unico nuovo ha un default. `FluidWearTheme` fornisce
`LocalFluidGlassModel provides FluidGlassModel.Classic`: l'orologio non cambia aspetto in questa tornata (GPU della serie W,
schermi da 200 dp, nessun riferimento Apple misurato per watchOS). Portare `Liquid` sull'orologio è un incarico a parte.

**Sotto API 33** (minSdk dell'engine: 26). `currentFluidGlassModel()` vale `Classic` se `!isRuntimeShaderSupported()`
(`bd/Platform.kt`), se la sonda di salute ha rifiutato una variante, o se un antenato lo chiede. API 31–32 e sotto 31
restano **identici a oggi** (R2 §1.5). Le API dichiarative nuove funzionano ovunque: la geometria dei viaggi è la stessa sui
tre livelli di Fluid-physics, cambia quanta ottica la veste. Senza AGSL restano spenti: adattività, bordo dello scorrimento
nuovo (resta la fascia), flessione a gel, luce ai vicini, contenuto deformato dalla lente (le icone si incrociano in
dissolvenza sotto API 31, con la sola sfocatura su 31–32).

**Come si prova che il ripiego è intatto.** Non con le immagini del banco, che rende solo AGSL: con i controlli di
selezione del percorso di 4.4 (API 26, 31–32, `Classic` forzato, sonda fallita), e con ciò che resta dichiaratamente non
verificabile senza un dispositivo sotto Android 13.

**Un driver che rifiuta.** La sonda (`gf/GlassFieldHealth.kt`, erede di `FluidPhysicsShaderHealth`) dà un verdetto per
sorgente. Se fallisce una variante del corpo o della luce: `Classic` per tutto il processo. Il fallimento **si vede**: una
voce in `FluidGlassDiagnostics`, una riga di log a livello errore, una striscia rossa nella galleria, un test strumentato che
fallisce (4.2). Mai più un ripiego silenzioso.

### 3.12 Invarianti ereditate e regole da riscrivere

Le 25 invarianti di R2 §8 valgono tutte, con questi aggiornamenti dichiarati (le schede cambiano in F1B.6 e F8.1):

| invariante | diventa |
|---|---|
| 11 «un bordo solo: sul chiaro colore scuro e `SrcOver` insieme» | un solo strato di luce, premoltiplicato, `SrcOver`; `glassRimRecipe` resta per `Classic` |
| 13 «pomelli e pillola sono il metro, bit per bit» | la **geometria** (squash, facce) resta fissata dai test; il **materiale** della lente passa alla ricetta unica |
| 15 «nessuno shader di vetro nuovo accanto a `GlassMaterial`: Fluid-physics è la deroga» | «gli shader del vetro vivono in `gf/` e in nessun altro posto»; la deroga sparisce |
| 18 «clip rounded-rect hardware» | resta dove la lastra non sporge; si spegne (non diventa `Generic`) dove ritaglia lo shader |
| 5 «mai un layer scalato sopra un vetro» | rafforzata: la crescita del tasto passa dal `layerBlock` alla geometria (F6.1); nel `layerBlock` resta la sola traslazione |
| 10 «il vetro va sul contenitore, mai sulla riga», 8 «vetro su vetro» | restano; in più la regola d'uso di Apple (vetro solo sullo strato di navigazione) entra nelle schede come raccomandazione. Il materiale pubblicato resta corpo e tinta **senza contenuto e senza luce** (3.3) |
| 3 «una sorgente che si ridisegna non invalida niente» | resta; la sonda adattiva non la aggira: riceve la revisione della sorgente come segnale, non come cattura (3.9) |
| «`Shape` stabile a riposo», curva dell'angolo fatta dal path esatto (R2 §1.1) | a riposo la curva la fa il campo col raccordo continuo (3.7); il clip resta il rettangolo arrotondato equivalente |

### 3.13 Mappa delle API: SwiftUI → Fluid

Firma essenziale; «c'è» = esiste nella 3.1.2 e resta, eventualmente con un parametro in più. Le firme nuove sono il contratto
che le fasi devono rispettare; i nomi dei parametri secondari li fissa il pacchetto che le scrive.

| SwiftUI | Fluid | stato |
|---|---|---|
| `glassEffect(_:in:)` | `@Composable fun Modifier.fluidGlass(glass: FluidGlass = FluidGlass.Regular, shape: Shape = FluidCapsuleShape, backdrop: GlassBackdropState = currentGlassBackdrop()): Modifier` | F3.2 |
| `Glass.regular / .clear / .identity`, `.tint(_)`, `.interactive(_)` | `@Immutable class FluidGlass` con `Regular`, `Clear`, `Identity`; `fun tint(color: Color?): FluidGlass`; `fun interactive(enabled: Boolean = true): FluidGlass` | F2.2 |
| `GlassEffectContainer(spacing:)` | `@Composable fun FluidGlassContainer(modifier: Modifier = Modifier, spacing: Dp = FluidGlassContainerDefaults.Spacing, animation: FluidGlassAnimation = FluidGlassAnimation.Default, content: @Composable () -> Unit)` | F3.2 |
| `@Namespace`, `glassEffectID(_:in:)` | `@Composable fun rememberFluidGlassNamespace(): FluidGlassNamespace`; `fun Modifier.fluidGlassId(id: Any, namespace: FluidGlassNamespace): Modifier` | F3.2 |
| `glassEffectTransition(_:)` | `fun Modifier.fluidGlassTransition(transition: FluidGlassTransition): Modifier`; `enum class FluidGlassTransition { MatchedGeometry, Materialize, Identity }` | F3.2 |
| `glassEffectUnion(id:namespace:)` | `fun Modifier.fluidGlassUnion(id: Any, namespace: FluidGlassNamespace): Modifier` | F3.2 |
| `withAnimation` | nessuna chiamata: il contenitore anima da solo i cambi; `FluidGlassAnimation.Default / None / Custom(spec)` | F3.2 |
| `.buttonStyle(.glass / .glassProminent / .glass(_:))` | `FluidGlassButton(…, style: FluidGlassButtonStyle = FluidGlassButtonStyle.Glass)` e lo stesso su `FluidGlassIconButton`; `Glass`, `Prominent`, `Clear`, `Glass(glass)`; `LocalFluidGlassButtonStyle` | c'è + F6.4 |
| `controlSize`, `buttonSizing`, `buttonBorderShape` | `FluidGlassSize` (c'è: `Compact`, `Regular`, `Large`) + `LocalFluidGlassSize`; `sizing: FluidButtonSizing = Fitted \| Flexible`; forma di serie `FluidCapsuleShape` (c'è) | c'è + F6.4 |
| `.toolbar { ToolbarItem; ToolbarItemGroup; ToolbarSpacer }` | parametro `toolbar: (FluidToolbarScope.() -> Unit)? = null` su `FluidScreen`, `FluidCollapsingTopBar`, `FluidPageChrome`; `interface FluidToolbarScope { fun action(id: Any, icon: ImageVector, label: String, placement: FluidToolbarPlacement = Automatic, role: FluidButtonRole? = null, prominent: Boolean = false, tint: Color = Color.Unspecified, badge: FluidTabBadge? = null, enabled: Boolean = true, sharedBackground: Boolean = true, menu: (() -> List<FluidContextAction>)? = null, onClick: () -> Unit); fun text(id: Any, label: String, …); fun item(id: Any, placement: …, content: @Composable () -> Unit); fun group(placement: …, content: FluidToolbarGroupScope.() -> Unit); fun spacer(sizing: FluidToolbarSpacing = Fixed, placement: …); fun search(spec: FluidSearchSpec) }` | F4A.2 |
| `ToolbarItemPlacement` | `enum class FluidToolbarPlacement { Automatic, Navigation, Leading, Principal, Trailing, PrimaryAction, SecondaryAction, ConfirmationAction, CancellationAction, DestructiveAction, BottomBar, PinnedTrailing }` | F4A.1 |
| `ButtonRole.confirm / .close / .cancel / .destructive` | `enum class FluidButtonRole { Confirm, Close, Cancel, Destructive }` (spunta tinta, X, testo, rosso) | F4A.2 |
| `sharedBackgroundVisibility`, `badge`, `matchedTransitionSource` su `ToolbarContent` | parametri `sharedBackground`, `badge` di `action`; ogni elemento è una sorgente per il suo `id` | F4A.2, F5A.1 |
| `UIBarButtonItem.identifier` | `id` obbligatorio su ogni elemento: è la chiave dell'accoppiamento fra stati e fra pagine | F4A.1 |
| `navigationTitle`, `navigationSubtitle`, `toolbarTitleDisplayMode` | `FluidScreen(title, subtitle, titleFacets)` (c'è: titolo grande che scorre col contenuto e si aggancia) + `titleMode: FluidTitleMode = Automatic \| Inline \| Large` | c'è + F4A.2 |
| `visibilityPriority(.low / .automatic / .high)`, `ToolbarOverflowMenu`, `.topBarPinnedTrailing` (27) | `priority: FluidToolbarPriority = Automatic` con `Low`, `Automatic`, `High` (escono prima i più bassi); `overflow { }` per ciò che sta sempre nel menu «Altro»; `PinnedTrailing` resta a destra e va nel trabocco solo con la ricerca attiva (R5, documentato). Il menu di trabocco è un menu normale | F4A.1 |
| `toolbarMinimizationBehavior(_:for:)`, `toolbarMinimizationSafeAreaAdjustment` (27; R1 lo chiamava `toolbarMinimizeBehavior`, nome della prima beta) | `FluidChromeController` (c'è, `ui/fluid/FluidScreen.kt:144`) + `barMinimize: FluidBarMinimizeBehavior = Automatic` con `Automatic`, `Never`, `OnScrollDown`, `OnScrollUp`; `Automatic` ritira la barra **solo** quando la ricerca è in posizione principale; `barMinimizeAdjustsInsets: Boolean = true` (il contenuto risale nello spazio liberato) | F4A.4 |
| `TabView { Tab; Tab(role: .search) }` | `FluidFloatingTabBar(selectedTabKey, scrollConnection, …) { tab(key, title, icon, badge, onClick); standaloneTab(key, icon, onClick, role = FluidTabRole.Standard) }` con `FluidTabRole { Standard, Search, Prominent }` | c'è + F4B.3 |
| `tabBarMinimizeBehavior(_:)` | `rememberFluidFloatingTabBarScrollConnection(inlineBehavior = …)` | c'è |
| `tabViewBottomAccessory`, `tabViewBottomAccessoryPlacement` | slot `inlineAccessory` / `expandedAccessory` | c'è |
| `tabViewSearchActivation` | `searchMode`, `searchBarContent` (c'è) + `searchActivation: FluidTabSearchActivation` | c'è + F4B.3 |
| `TabRole.prominent` (27) | `standaloneTab(…, role = FluidTabRole.Prominent)`: una sola, una scheda qualsiasi; se manca, il trattamento va alla ricerca; resta visibile a barra ripiegata | F4B.3 |
| `.sidebarAdaptable` | `FluidTabRail`, `FluidSidebar` (c'è) + `FluidAdaptiveNavigation(items, …)` che sceglie barra, rail o barra laterale dalla larghezza; su finestre larghe la tab bar sta **in alto** e un suo tasto la converte in barra laterale e ritorno (R1 T7), con un viaggio del piano | c'è + F4B.4 |
| `searchable(text:placement:prompt:)`, `searchToolbarBehavior`, `DefaultToolbarItem(kind: .search)` | `class FluidSearchSpec(query: String, onQueryChange: (String) -> Unit, placement: FluidSearchPlacement = Automatic, behavior: FluidSearchBehavior = Automatic, prompt: String? = null, onSearch: (() -> Unit)? = null)`; parametro `search: FluidSearchSpec? = null` su `FluidScreen`; `search(spec)` nello scope della barra; il campo è `FluidSearchField` (c'è) | F4A.1 (tipo), F4A.2 (parametro, scope, posa del campo di oggi), F4B.2 (comportamento) |
| `searchSuggestions`, `searchScopes`, token | slot `suggestions`, `scopes` di `FluidSearchSpec` (gli ambiti stanno **in linea**, sulla riga del campo, come in iOS 27); `FluidTokenField` (c'è) | F4A.1 (campi del tipo), F4B.2 |
| `Menu { } label: { } primaryAction: { }` | `FluidBarAction(icon, contentDescription, onClick, actions, opensOn)` e `FluidMorphMenuButton(actions, onClick)` (c'è); nello scope della barra `action(…, menu = { })` | c'è + F5A.2 |
| `Section`, sottomenu, `Toggle`/`Picker` in menu | `FluidContextAction(label, icon, destructive, enabled, startsSection, selected, onClick)` (c'è) + campi con default prima di `onClick`: `subtitle: String? = null`, `children: List<FluidContextAction> = emptyList()`, `keepsMenuOpen: Boolean = false` | c'è + F5A.3 |
| `menuOrder`, `menuActionDismissBehavior`, `preferredElementSize` | `enum class FluidMenuOrder { Automatic, Priority, Fixed }`; `keepsMenuOpen`; `enum class FluidMenuElementSize { Small, Medium, Large }` | F5A.3 |
| `contextMenu(menuItems:preview:)`, `contentShape(.contextMenuPreview, _)` | `rememberFluidContextMenu(actions, tint)` e i parametri `contextActions` (c'è) + `@Composable fun Modifier.fluidContextMenu(actions: () -> List<FluidContextAction>, previewShape: Shape? = null, preview: (@Composable () -> Unit)? = null): Modifier` | c'è + F5A.4 |
| `sheet`, `presentationDetents`, `presentationDragIndicator`, `presentationBackgroundInteraction` | `@Composable fun FluidGlassSheet(visible: Boolean, onDismissRequest: () -> Unit, detents: Set<FluidSheetDetent> = setOf(FluidSheetDetent.Large), dragIndicator: Boolean = true, undimmedUpTo: FluidSheetDetent? = null, source: FluidTransitionSource? = null, content: @Composable ColumnScope.() -> Unit)`; `FluidSheetDetent.Medium / Large / Fraction(f) / Height(dp)`; sotto resta `FluidGlassModalPortal(presentation = Sheet)` | F5B.2 |
| `matchedTransitionSource(id:in:)`, `navigationTransition(.zoom(sourceID:in:))` | `fun Modifier.fluidTransitionSource(id: Any, namespace: FluidGlassNamespace): Modifier`; `source: FluidTransitionSource?` su fogli, popover, avvisi; per le pagine `FluidPageTransition.Expand` (c'è) con la sorgente | F5A.1, F5B.3 |
| `alert`, `confirmationDialog` | `FluidAlert(…)`, `FluidConfirmSheet(…, origin)` (c'è) + `source`; `@Composable fun FluidConfirmationDialog(visible: Boolean, onDismissRequest: () -> Unit, source: FluidTransitionSource?, title: String? = null, actions: List<FluidAlertAction>)` (in linea, senza Annulla). Le varianti di iOS 27 «legate a un elemento» sono in realtà legate a un **dato** (`item:` opzionale, R5): nessun cambio visivo né di ancoraggio. Equivalente: sovraccarichi `FluidAlert(item: T?, …)` e `FluidConfirmationDialog(item: T?, …)`, come c'è già per `FluidGlassModalPortal(item: T?, …)` | c'è + F5B.1 |
| `popover`, `presentationCompactAdaptation` | `FluidGlassModalPortal(visible, onDismissRequest, origin, presentation = Popover \| Expand, …)` (c'è) + `source`, `compactAdaptation: FluidCompactAdaptation = Sheet \| Popover` | c'è + F5B.1 |
| `Toggle`, `Slider(neutralValue:ticks:)`, `Picker(.segmented)`, `Stepper` | `FluidSwitch`, `FluidSlider(value, onValueChange, valueRange, snapValues, …)`, `FluidSegmentedControl` (c'è) + su `FluidSlider`: `neutralValue: Float? = null`, `ticks: Boolean = false`, `thumbless: Boolean = false` | c'è + F6.3 |
| `List`, `Form`, `swipeActions`, `swipeActionsContainer()` (27) | `FluidListGroup`, `fluidGroupedItems`, `FluidListRow`, `Modifier.fluidSwipeActions`, `FluidSwipeActionsContainer`. Una riga resta aperta per contenitore e l'azione si esegue al tocco o con lo scorrimento pieno | c'è + F6.6 + F6.6b |
| `reorderable()`, `reorderContainer` (27) | `fluidReorderable`, `rememberFluidReorderState` (c'è) | c'è |
| `navigationTransition(.crossFade)` su un foglio (27) | `FluidGlassSheet(…, transition = FluidSheetTransition.CrossFade)`; documentato, nessun video: a occhio | F5B.2 |
| `scrollEdgeEffectStyle(_:for:)`, `scrollEdgeEffectHidden` | parametro `scrollEdge: FluidScrollEdgeStyle = FluidScrollEdgeStyle.Automatic` su `FluidScreen` (applicato da solo sotto barre e tab bar; `Automatic` è l'aspetto di **iOS 26**, per decisione: sezione 2 e 3.10); per le liste proprie `@Composable fun FluidScrollEdge(backdrop: GlassBackdropState, edge: FluidScrollEdgeSide, height: Dp, modifier: Modifier = Modifier, style: FluidScrollEdgeStyle = Automatic, exports: GlassBackdropState? = null)`; `enum class FluidScrollEdgeStyle { Automatic, Soft, Hard, Hidden }` | F2.4, F2.5 |
| `safeAreaBar(edge:)` | `@Composable fun FluidSafeAreaBar(edge: FluidScrollEdgeSide, modifier: Modifier = Modifier, content: @Composable () -> Unit)`: registra la misura, riceve insets e bordo | F2.5 |
| `backgroundExtensionEffect()` | `fun Modifier.fluidBackgroundExtension(): Modifier` (specchia e sfoca sotto barra laterale e ispettore) | F4B.4 |
| `ConcentricRectangle`, `.concentric(minimum:)`, `containerShape(_:)` | `class FluidConcentricShape(minimum: Dp = 0.dp) : Shape` (da sola vale il minimo; dentro un contenitore la risolvono i modificatori dell'engine); `fun Modifier.fluidContainerShape(shape: Shape): Modifier` | F3.5 |
| `accessibilityReduceTransparency / Motion`, contrasto | `LocalFluidMotionPolicy`, `LocalFluidSystemContrast` (c'è) + trasparenza ridotta letta dal sistema dentro `glassRecipe` | c'è + F6.7 |
| Cursore dell'utente in Impostazioni › Aspetto › Liquid Glass (27; sostituisce la scelta a due della 26.1) | `LocalFluidGlassPreference` (0 = ultra trasparente, 1 = del tutto colorato, di serie 0,5: muove insieme diffusione e velo) e una riga facoltativa in `fluidAppearanceSection(…, glassPreference, onGlassPreferenceChange)`, come c'è già per `glassEnabled` | F2.2 |
| luce che segue il movimento del dispositivo (nessuna API) | `LocalFluidGlassMotionLight` (di serie **spenta**) e una riga facoltativa in `fluidAppearanceSection(…, glassMotionLight, onGlassMotionLightChange)` | F6.5 |
| simboli di sistema (`Image(systemName:)`, peso e scala dei simboli) | `object FluidIcons` (al tratto a peso 500; pieni per la tab bar) e `@Composable fun FluidIcon(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = Dp.Unspecified)`: senza `size` prende `LocalFluidIconSize`, che tasti, azioni di barra, capsula e tab bar forniscono (0,6 del vetro; 28 dp nella tab bar), e 24 dp fuori da un vetro. Nessun parametro di peso: il peso è del set. `Icon` di Material resta lecito ma non segue l'ambiente | F0.8, F1A.11 |
| `controlSize` e `buttonSizing` che tornano ai valori di serie dentro fogli e popover (27) | le presentazioni dell'host azzerano `LocalFluidGlassSize` e lo stile d'ambiente dei tasti | F6.4 |
| `GeometryProxy.concentricCornerRadii` (27) | `@Composable fun rememberFluidConcentricRadii(minimum: Dp = 0.dp): FluidCornerRadii` | F3.5 |
| `EditMode`, `List(selection:)`, `toolbarVisibility(.hidden, for: .tabBar)` | `selection(state, count, onSelectAll, onDone, placement, actions)` nello scope della barra; la tab bar diventa la capsula delle azioni | F6B.1, F6B.2 |
| `UIButton.Configuration.showsActivityIndicator`, `symbolEffect`, `contentTransition(.symbolEffect(.replace))` | `FluidActionButton(preset, state, onClick)`, `FluidActionState`, `FluidActionPreset`; `action` e `state` su `button` della barra e su `FluidCapsuleAction` | F6B.3a, F6B.3b |
| `findNavigator(isPresented:)`, `UIFindInteraction` | `FluidSearchSpec.findInPage(…)` e `rememberFluidFindState(text)` | F6B.6 |
| `searchable(text:tokens:suggestedTokens:)` | `tokens` di `FluidSearchSpec`; `FluidFilterChips(…)` | F6B.8 |
| `ToolbarItemPlacement.keyboard` | `keyboard(context) { … }` nello scope della barra; fuori da `FluidScreen`, `FluidKeyboardBar(toolbar = { … })` | F6B.9 |
| `Menu(content:label:primaryAction:)` | `action(id, icon, label, onClick = …, menu = …)`; `split(…)` nella barra e `FluidSplitButton(…)` da solo | F6B.11 |
| `toolbarTitleMenu { }`, `UINavigationItem.titleMenuProvider` | `title(mode, subtitle, menu = { … })` oppure `title(…, panel = { … })` | F6B.11 |
| `quickLookPreview`, `QLPreviewController` | `FluidFileViewer(count, initial, content, toolbar, tools, info)` | F6C.1 |

### 3.14 Le icone

Non è materiale, ma decide quanto il materiale sembra giusto: un tasto è un vetro con un'icona dentro. R6 ha misurato che
il tratto non era il problema; lo erano taglia, colore e margini. La decisione di Alessio aggiunge un set proprio, più
grassetto.

- **Cosa.** `FluidIcons`: Material Symbols, stile arrotondato, riempimento 0 (al tratto) a **peso 500**, e riempimento 1 per
  le sole icone da tab bar (in Apple le barre sono al tratto e la tab bar piena: R6). `ImageVector` in un riquadro da 24,
  come quelli di oggi: l'API `icon: ImageVector` dell'engine non cambia.
- **Il generatore.** `tools/icons/gen_fluid_icons.py`: un elenco di nomi (`tools/icons/fluid-icons.txt`, un nome per riga,
  con il segno di chi serve anche piena) → i file Kotlin del set, generati e mai scritti a mano, più gli stessi tracciati
  in JSON per il banco (`tools/glassbench/icons/fluid-icons.json`), così le tavole di F1A hanno le icone vere. Le sorgenti
  vengono da `google/material-design-icons` a un commit fissato nello script; la rete serve solo quando si rigenera, i
  file generati stanno nel repo. `--check` dice se il set è vecchio rispetto all'elenco, come fa `gen_api_catalog.py`.
  Licenza e commit in `LICENSES/MaterialSymbols.md`. Un'app che vuole altre icone allo stesso peso lancia lo stesso
  script sul proprio elenco, verso un pacchetto suo.
- **Dove vive il set: in `engine-ui`**, nel pacchetto `ui/fluid/icons/`. Motivi: i componenti di `engine-ui` devono usarlo,
  quindi un modulo a parte sarebbe comunque una sua dipendenza e peserebbe uguale; ogni icona è una proprietà costruita al
  primo uso (come le Material di oggi), quindi chi non la nomina non la paga e R8 la toglie; e `engine-ui` espone già
  `material-icons-extended` come `api` (`engine-ui/build.gradle:51`), che è migliaia di icone: poche centinaia di KB di
  vettori non cambiano l'ordine di grandezza. **Criterio per cambiare idea**: se l'elenco supera le duecento icone, o se
  un'app senza R8 misura più di mezzo MB di differenza, le icone che i componenti dell'engine non usano passano a un
  modulo `engine-icons` facoltativo. `material-icons-extended` resta `api`: toglierla romperebbe le app.
- **Cosa copre.** Il censimento esatto è il primo passo del pacchetto. Un conteggio per `Icons.<stile>.<nome>` dà 88 nomi
  diversi fra `engine-ui` (41, in 17 file), `engine-ai-ui` (13), `engine-richtext` (12) e la galleria (44); R6 ne conta 55
  nel solo `engine-ui`. In più i verbi delle barre e le icone che le app usano davvero: le sorgenti delle app non sono in
  questo repo, quindi quell'elenco lo porta l'orchestratore (un censimento in sola lettura dei repo delle app) o lo
  aggiungono le app rigenerando.
- **Le taglie** (sezione 2) stanno in `FluidMetrics`. `FluidIcon` senza `size` prende la taglia dall'ambiente
  (`LocalFluidIconSize`): 0,6 del vetro in cui sta (R6: la sagoma Material occupa ≈0,75 del riquadro, quindi 26 dp danno
  0,44 del tasto, contro 0,44–0,48 di Apple, alta), 28 dp nella tab bar. Un `Icon` di Material con la sua taglia scritta
  resta com'è: la scheda dice di passare a `FluidIcon` per seguire.
- **L'ordine.** Il set e i tracciati per il banco nascono in **F0.8**, perché le tavole di F1A.5 devono giudicare il
  materiale con le icone giuste. Componente, adozione nei componenti dell'engine, taglie e margini dei tasti arrivano in
  **F1A.11**, e le misure della tab bar in **F1B.4**: prima di S2, che è la prima volta in cui Alessio vede il materiale
  sul dispositivo. R6 li proponeva più avanti (un pacchetto prima di F4A, la tab bar in F4B.3): anticiparli evita che in
  S2 il giudizio sul vetro sia sporcato proprio dalle due impressioni che R6 ha spiegato. L'inchiostro adattivo resta in
  F2.3 (prima c'è l'inchiostro monocromo del tema), il passo nel gruppo e i 12 dp fra gruppi in F4A.2, l'icona dei menu
  in F5A.2, `FluidGlassSize.iconSize` e la taglia d'ambiente in F6.4.
| `sensoryFeedback(_:trigger:)` | `FluidHapticEvent` e il modulo aptico (c'è) | c'è |

## 4. Verificare senza dispositivo

### 4.1 Quattro strumenti, e cosa prova ciascuno

| strumento | prova | non prova |
|---|---|---|
| **banco fermo** (`tools/glassbench/glassbench.py`) | che ogni shader compila; l'ottica a riposo accanto ai ritagli Apple, con le stesse misure di R4 e R5; le regressioni degli shader e dei numeri che li guidano, contro immagini di riferimento | tempi, precisione della GPU, P3, tutto ciò che è Compose, e **quale percorso** l'engine sceglie su un dato Android (il banco rende solo AGSL: il ripiego sotto API 33 non lo vede) |
| **banco del movimento** (`tools/glassbench/glassmotion.py`, da costruire) | fasi, tempi, superamenti, sagome fotogramma per fotogramma accanto ai collage Apple; i primi cinque fotogrammi | il dito vero, la cadenza reale, gli scatti del RenderThread |
| **test di logica** (JVM in `engine-ui/src/test`, Robolectric in `sample/src/testDebug`) | geometria, ricetta, isteresi, accoppiamento, modello delle barre, compatibilità delle firme, **selezione del percorso** per livello di API | l'aspetto (Robolectric non esegue AGSL) |
| **sessioni sul dispositivo** | tutto il resto | — |

### 4.2 Il banco fermo

**Controllo di compilazione permanente** (F0.1, F0.3). Tre barriere, perché `flat` ne ha passate zero per otto giorni:

1. `glassbench.py check` compila ogni sorgente AGSL dell'engine e del banco ed esce con 1 se una fallisce. Chi tocca uno
   shader lo lancia prima di consegnare (non chiede Gradle). Va esteso a leggere `gf/*.kt` (oggi legge solo
   `bd/internal/Shaders.kt` e `fp/FluidPhysicsShaders.kt`).
2. `test/glass/field/ShaderSourceLintTest.kt` (JVM, gira con i test normali): estrae ogni `const val …ShaderString`,
   segnala le parole riservate di SkSL usate come identificatori (`flat`, `noperspective`, `input`, `half` come nome…), i
   cicli senza limite costante, gli indici di array non costanti, `dFdx`/`fwidth`. Non compila: è la rete che gira anche
   quando nessuno ha lanciato il banco.
3. Sul dispositivo: `sample/src/androidTest/…/GlassShaderCompileInstrumentedTest.kt` compila ogni sorgente con
   `android.graphics.RuntimeShader` e **fallisce** elencando sorgente ed errore; la sonda di salute pubblica i verdetti in
   `FluidGlassDiagnostics` e la pagina «Misure» li mostra in rosso. Si lancia a ogni sessione. Le sorgenti sono `internal`
   in `engine-ui` e il test sta in un altro modulo: passa da `FluidGlassDiagnostics.compileAllShaders()`, pubblica e di
   sola diagnostica (nome della sorgente → errore o niente).

**Scene di riferimento alla stessa inquadratura dei frame** (F0.3), in `tools/glassbench/scenes/rif/`:

| scena | ricostruisce | ritaglio o frame Apple |
|---|---|---|
| `rif-tondo-chiaro` | tasto tondo su fondo 174–184 | `rif/ritagli/A1_bordo_di_luce.jpg`, `f8632` |
| `rif-capsula-chiara` | capsula su fondo 200–210 | `f28855` |
| `rif-capsula-piatto`, `rif-capsula-testo` | la stessa capsula su fondo piatto e su testo nero | `rif/ritagli/A3_ombra.jpg`, `A5_smerigliatura.jpg`, `f21570`, `f21300` |
| `rif-barra-menu-foto` | barra e menu sulla stessa foto e sulla striscia bianca | `f13040`, `f13080` |
| `rif-bianco-nero` | vetro chiaro e scuro su bianco e nero puri; pannello grande | `rif/ritagli/A6_chiaro_scuro.jpg`, `f27430`, `f27466`, `f27520`, `f27850` |
| `rif-tinta` | rosso su bianco e su scacchi, verde su nero | `rif/ritagli/A7_tinta.jpg`, `f29795`, `f29865` |
| `rif-lente-griglia` | lente grande su griglia | `rif/ritagli/A_lente_griglia_f1485_f1700.jpg` |
| `rif-tondo-scuro` | tasto scuro su fondo 28–50 | `f12384` |
| `rif-bordo-scorrimento` | testo che scorre sotto una riga di tasti | `f16636`–`f16700`, `f17058`, `f17132` |
| `rif27-tabbar` | tab bar e accessorio sopra pagina 235 e arte colorata: **il confronto di Apple fra iOS 26 e iOS 27 sulla stessa scena** | `rif/ios27/ritagli/M1_tabbar_ios26_sopra_ios27_sotto.jpg` |
| `rif27-tabbar-telefono` | tab bar su pagina 238 con il tondo a destra | `rif/ios27/ritagli/T6_scheda_prominente_269_0519.jpg` |
| `rif27-tasto-bianco` | tasto tondo su bianco 253 | `rif/ios27/ritagli/E1_bordo_scorrimento_alto_278.jpg` |
| `rif27-scuro` | tab bar scura su griglia colorata; barra chiara sopra una foto scura | `rif/ios27/ritagli/M3_tab_bar_scura_292_0632.jpg`, `B11_barra_e_trabocco_269.jpg` |
| `pagina-chiara`, `pagina-scura`, `pagina-nera` | gli stessi tre elementi (tasto, capsula, menu) sui **fondi veri dell'engine**: `#F2F2F7`, `#0D0D0F` (`ui/theme/FluidTheme.kt:352-353`) e nero assoluto, più bianco puro | nessun frame: è dove si decide se il materiale stacca davvero dalla pagina delle app |

Per ogni scena il banco calcola **gli stessi numeri di R4 e di R5 con lo stesso metodo**: `glassbench.py measure` porta
dentro il repo gli attrezzi che servono (`rif/tools/rim.py` profili radiali del filo, `profile.py`, `probe.py` luminanza e
nitidezza, `scrolledge.py` inviluppo del contrasto, `ios27_misure.py` per le schede M1, M4, T6 di R5; oggi stanno in
`artifacts/`, ignorata da git) e li applica al PNG reso. Il giudizio B1 parte da una tabella «misurato sul banco / misurato
su Apple / fiducia», non da un'impressione. La smerigliatura si misura sempre su **due** grandezze: contrasto che resta
(deviazione standard) e nitidezza che resta (gradiente medio); una sola non distingue un vetro smerigliato da una
dissolvenza (3.6).

**Ritagli ingranditi obbligatori.** Un render intero arriva ai critici rimpicciolito e un filo da 2–3 px non sopravvive. Per
A1, A2 e per le sottocategorie del bordo ogni tavola porta, accanto all'intero, i ritagli a 6× di un bordo dritto e di un
angolo (`render --crop … --zoom 6`, che il banco ha già).

**I numeri delle scene vengono dall'engine.** Gli uniform di una scena `material` non si scrivono a mano nel JSON: li
calcola `glassRecipe` e li scrive lo stesso scrittore delle tracce (una scena ferma è una traccia di un fotogramma:
`test/glass/field/trace/GlassSceneExportTest.kt`, con la stessa variabile d'ambiente di 4.3). Così una tavola scelta da
Alessio e una misura contro R5 descrivono ciò che l'engine disegnerà, e un ritocco al profilo in F2, F3 o F6 muove le
immagini di riferimento. Eccezione dichiarata: nel tratto F1A.2–F1A.4, prima che la ricetta esista, gli shader si provano
con scene scritte a mano (`scenes/f1a/prova-*`), che non diventano mai immagini di riferimento.

**Immagini di riferimento** contro le regressioni: `tools/glassbench/golden/`, tracciate in git, una ventina di scene a
densità 2 senza fotografie esterne al repo, e `glassbench.py compare` (differenza media e massima per scena, tolleranza
stretta: Skia in software è deterministico a parità di versione; F0.3 porta `requirements.txt` da intervalli, com'è oggi
(`skia-python>=144,<145`), a versioni esatte, e le scrive in un manifesto accanto alle immagini). Due famiglie, con ciò che
provano davvero:

- `golden/classic/`: **parità ottica degli shader e dei numeri di `Classic` sul PC**. Coprono le sorgenti AGSL di oggi e i
  numeri che il banco legge da `ui/fluid/GlassMaterial.kt` (le ottiche dei ruoli, la regola della taglia). **Non** coprono
  il disegno Kotlin (pellicola, filetto, anello e ombra a path, che il banco ridisegna per conto suo), né quale ramo
  `glassSurface` prende su un dato Android, né il ripiego sotto API 33, che il banco non rende. Non sono «la prova di E1»:
  sono una delle tre, con i test del vetro di oggi che restano verdi senza modifiche e con i controlli di selezione del
  percorso di 4.4;
- `golden/liquid/`: generate dalla ricetta, si rigenerano a ogni fase che cambia il materiale di proposito, con il diff
  nel rapporto di fase.

**Estensioni che servono** (F0.3): elementi `kind: "material"` che compongono ombra + corpo + luce nell'ordine dell'engine;
shader senza ingressi (oggi `render_shader` dà per scontato l'ingresso `content`, `tools/glassbench/render.py`); il modo di
comporre per strato; la mescola a monte della via A fra gli ingressi; il contenuto con sfocatura e scala proprie e con un
**effetto a shader** sul proprio layer (servirà alla lente del contenuto di F5A); il **path continuo dell'engine** (oggi il
banco disegna rettangoli arrotondati circolari: per la scena dell'angolo serve il porto dell'emettitore di
`ui/fluid/FluidShape.kt`); le versioni esatte.

### 4.3 Il banco del movimento

**Il principio.** Ogni grandezza che arriva a uno shader in un fotogramma è `mappa(progresso, parametri)`: `mappa` è una
funzione **pura** e interna dell'engine, il `progresso` viene da una `AnimationSpec` di `FluidMotion` o da un integratore a
passo fisso (la goccia: 1/240 s, già così). I composable usano quelle stesse funzioni; il banco valuta la stessa spec in
forma chiusa (`spec.vectorize(Float.VectorConverter).getValueFromNanos(...)`, che è matematica pura e gira su JVM: lo fa
già `FluidMotionTokensTest`). Non esiste una seconda descrizione del movimento: se la traccia è giusta e il dispositivo no, il difetto è nel tempo (cadenza,
fotogrammi persi), non nella forma. Molto è già scritto così: `fluidMenuContentAlpha`, `fluidMenuMaterialBlend`,
`fluidMenuInflation`, `fluidMenuDropSeed` (`ui/fluid/FluidMenuJourney.kt:63-476`), `Transit.formAt(t)`, `LiquidDrop`,
`barPieceJourney` (`ui/page/FluidPageMotion.kt:469`), `fluidPressTransform` (`ui/fluid/FluidPress.kt:516`).

Due limiti onesti del principio. Le tracce «di oggi» di F0.5 nascono prima che i composable chiamino una funzione di
fotogramma: per le parti che oggi vivono dentro i composable (l'assemblaggio del viaggio del menu) il test le ricompone, ed
è a tutti gli effetti una seconda descrizione; la copre la convalida contro la registrazione di S1 (F0-a), e sparisce
quando F1B e F5A fanno chiamare ai composable le stesse funzioni. E la goccia: è a passo fisso, quindi sul PC è
riproducibile; che coincida col dispositivo, dove il passo insegue il tempo reale, lo dice solo F0-a.

**Le funzioni pure**, una famiglia per fase (interne, in `gf/trace/` o accanto al codice che le usa):

| scenario | funzione | fase |
|---|---|---|
| pressione e rilascio di un tasto | `pressFrame(tMs, taglia, percorsoDelDito)` | F0.5 (oggi), F6.1 |
| menu dal tasto, apertura e chiusura | `menuJourneyFrame(tMs, ancora, pannello, verso)` | F0.5 (oggi), F5A.2 |
| barra fra due stati | `planeJourneyFrame(tMs, statoA, statoB, interruzione = null)`: con `interruzione` (istante e stato nuovo) il viaggio riparte da dove si trova | F3.1, F4A |
| fusione e divisione | `planeJourneyFrame` con pezzi sovrapposti | F3.3 |
| comparsa per lente | `materializeFrame(tMs, verso)` | F3.3 |
| giro chiaro/scuro | `adaptiveFrame(tMs, serieDiLuminanza)` | F2.1 |
| bordo dello scorrimento | `scrollEdgeFrame(scorrimentoPx)` | F2.4 |
| interruttore, cursore | `dropFrame(tMs, gesto)` | F6.3 |
| foglio, popover, avviso | `presentationFrame(tMs, sorgente, arrivo)` | F5B |

**Il formato di scambio** («traccia»), un file JSON per scenario:

```json
{ "schema": 1, "name": "menu-apertura", "phase": "F5A", "fps": 60, "durationMs": 620,
  "density": 3.0, "theme": "light", "size": [411, 300],
  "scene": "tools/glassbench/scenes/rif/rif-barra-menu-foto.json",
  "apple": { "collage": "artifacts/liquid-glass/riferimenti/collage/B1_menu_foto_f13036-13075.jpg",
             "t0Frame": 13046, "fps": 29.97 },
  "probes": [ { "name": "bordoAlto", "kind": "edge", "line": "v:205" } ],
  "frames": [ { "t": 0.0, "elements": [ { "kind": "material", "body": "kotlin:GlassBodyRingShaderString",
                "x": 0, "y": 0, "w": 411, "h": 300, "uniforms": { }, "light": { }, "shadow": { },
                "content": [ { "icon": "plus", "x": 0, "y": 0, "blurDp": 0, "alpha": 1, "scale": 1,
                               "effect": { "shader": "kotlin:GlassContentLensSlabShaderString", "uniforms": { } } } ] } ] } ] }
```

`scene` dà sfondo e pagina (una scena del banco fermo); ogni fotogramma porta gli `elements` nello stesso vocabolario delle
scene, con gli uniform già calcolati. `effect` sul contenuto è generico (uno shader con un ingresso applicato al layer del
contenuto): nasce in F0.4 insieme allo schema, così la lente del contenuto di F5A si rende sul banco senza riaprire il
banco. Lo schema è documentato in `tools/glassbench/TRACE.md`. Lo scrive
`test/glass/field/trace/GlassTraceExportTest.kt`: un test JVM che **non scrive niente** se la variabile d'ambiente
`GLASS_TRACE_DIR` non c'è (così i giri normali di test non lasciano file) e, quando c'è, scrive tutte le tracce registrate.
Produrre tracce chiede quindi un posto Gradle: `./gradlew.bat --no-daemon --no-watch-fs --max-workers 2
:engine-ui:testDebugUnitTest --tests "*GlassTraceExportTest*"`.

**I comandi** di `glassmotion.py` (Python nell'ambiente `artifacts/liquid-glass/venv`, `ffmpeg` già installato):

- `render <traccia>`: un PNG per fotogramma;
- `video <traccia> [--slow 4]`: `.mp4` a velocità vera e rallentato;
- `collage <traccia> --step-ms 33.4 --cols 8`: collage alla **cadenza di Apple** (29,97 fps), allineato a `t0Frame`;
- `pair <traccia>`: il nostro collage sopra i fotogrammi di Apple, con i millisecondi sotto ogni fotogramma. I fotogrammi
  di Apple si estraggono **dal video** a partire da `t0Frame` (`rif/video/`, con `ffmpeg`), non dal collage già fatto: i
  collage di R4 sono griglie che partono prima dell'istante zero (`B1_menu_foto` parte da `f13036`, lo zero è `f13046`) e
  non si allineano fotogramma a fotogramma. Il collage di R4 resta il riferimento che i critici aprono;
- `first <traccia>` e `last <traccia>`: i primi e gli ultimi cinque fotogrammi a 60 fps ingranditi (lampi e scalini alla
  partenza e all'arrivo: A2, C1, e i passaggi di consegne);
- `curve <traccia>`: CSV delle sonde (posizione di un bordo, larghezza di una capsula, luminanza di un rettangolo) e, accanto,
  i numeri di R4: superamento in percentuale, istante del picco, istante del riposo. È il controllo **numerico** di B2.

**Dove finiscono i file** (tutto sotto `artifacts/`, ignorata da git):
`artifacts/liquid-glass/moto/<fase>/<scenario>/` con `trace.json`, `frames/`, `<scenario>.mp4`, `<scenario>-lento.mp4`,
`<scenario>-collage.jpg`, `<scenario>-vs-apple.jpg`, `<scenario>-primi5.png`, `<scenario>-ultimi5.png`, `curve.csv`. I confronti fermi in
`artifacts/liquid-glass/bench/<fase>/`; le tavole di gusto in `artifacts/liquid-glass/gusto/<fase>/`; i rapporti di sessione
in `artifacts/liquid-glass/sessioni/S<n>.md` con i video in `artifacts/liquid-glass/sessioni/S<n>/`.

**Limite da dire prima.** I riferimenti sono a 29,97 fps: ogni tempo ha ±33 ms e le fasi più corte di un frame hanno un
errore del 30–50% (R4). Le molle si tarano quindi su tre osservabili robusti (superamento massimo, istante del picco, istante
del riposo), non sulla curva.

### 4.4 I test di logica

Un file di test per ogni funzione pura nuova, nello stile di quelli che ci sono. I test di `engine-ui` sono JVM puri (junit
e coroutines-test, niente Robolectric, niente regola di Compose: `engine-ui/build.gradle`); i test che montano composable
stanno in `sample/src/testDebug` (Robolectric, SDK 35 di serie, `@Config(sdk = …)` per gli altri livelli); ciò che chiede
AGSL vero sta in `sample/src/androidTest` e gira nelle sessioni. I guardiani dell'intero progetto, ognuno con il posto in
cui gira e l'aggancio che lo rende possibile:

| test | dove gira | cosa prova e con quale aggancio |
|---|---|---|
| `GlassRecipeTest` | JVM, `test/glass/field/` | la traduzione di `GlassOptics`, la regola della taglia su ombra e smerigliatura, `intensity` e qualità (tabella di 3.3) |
| `GlassRecipeParityTest` | JVM, `test/glass/field/` | **non** che la ricetta sia uguale a se stessa: che i tre chiamanti le passino la stessa cosa. Ognuno (`glassSurface`, `fluidPhysicsSurface`, palco) ha un adattatore sottile dal proprio stato a `glassDrawInputs(...)` (pura: taglia, fattore di scope, raggi, margine, ricetta); il test dà ai tre la stessa capsula, ferma, dentro nodi di taglia diversa e a scope ridotto, e confronta gli ingressi a meno della traslazione. È la terza correzione di Haze (l'ottica non si calcola dalla taglia del layer allargato) messa sotto test |
| parità al pixel | dispositivo, pagina «Parità» della galleria (F1B.6), S2 | la stessa lastra dai tre percorsi, affiancata e fotografata: è A3 dal vero |
| `GlassModelSelectionTest` | JVM, `test/glass/field/` | la tabella di verità di `resolveFluidGlassModel(sdk, shaderSani, richiesto, falloff, formaGenerica)`, pura come `resolvePhysicsTier` (`fp/FluidPhysicsTier.kt:34-47`): API 26, 31, 32, 33+; `Classic` forzato da un antenato; sonda fallita; `FadeDown` prima di F2.5 |
| `GlassPathSelectionTest` | Robolectric, `sample/src/testDebug`, con `@Config(sdk = [26, 31, 32, 35])` | monta un tasto, una capsula, un menu e una superficie fisica e legge da `FluidGlassDiagnostics` quante superfici hanno preso quale modello; su SDK 26 e 31–32 disegna in un bitmap come fa `FluidPageBarIconDrawTest` (nessun crash, pixel non vuoti); su SDK 35 Robolectric non esegue AGSL (R2 §9), quindi il test non si affida a ciò che la sonda di salute fa lì: forza i due verdetti con il gancio di test (sano: le superfici risultano `Liquid`, senza disegnarle; rifiutato, il caso «driver che rifiuta»: tutto risulta `Classic` e si disegna) |
| `GlassNodeCountTest` | Robolectric, `sample/src/testDebug`, più il gemello strumentato | i contatori di `FluidGlassDiagnostics` (nodi e layer vivi, incrementati dove i layer si creano e si rilasciano). Sotto Robolectric contano ciò che si alloca all'aggancio dei nodi, per `Classic` e per `Liquid` forzato con un verdetto di salute finto; i layer che nascono al primo disegno li conta solo il gemello sul dispositivo (S2) |
| `GlassCompatSignaturesTest` | JVM, `test/compat/` | le chiamate di oggi scritte per esteso, comprese quelle di `engine-wear` e la `FluidContextAction` posizionale a sette argomenti: se smettono di compilare, il test non compila |
| `ContinuousCornerFieldTest` | JVM, `test/glass/field/` | lo scarto fra il contorno del campo raccordato e i punti della curva dell'engine, entro la tolleranza di 3.7; i punti escono da una funzione pura estratta dall'emettitore di `ui/fluid/FluidShape.kt` (il `Path` di Android su JVM non si può campionare) |
| `GlassProbeSchedulerTest`, `GlassAdaptiveFilterTest` | JVM, `test/glass/field/` | una revisione della sorgente senza alcuna cattura produce una lettura; niente eventi, niente letture; cadenza massima; isteresi su gradino, rampa, scacchiera, rumore attorno alla soglia |
| `GlassProbeInstrumentedTest` | dispositivo, `sample/src/androidTest`, S3 | taglia e coordinate fisse, sfondo che passa da bianco a nero e ritorno: il lato pubblicato gira entro il tempo previsto, senza che la superficie si muova |
| `GlassPlaneTest`, `FluidToolbarModelTest` | JVM | grappoli, accoppiamento, classificazione; raggruppamento, trabocco, differenze fra stati |
| `FluidPageInterruptTest` | JVM, `test/page/` | un gesto indietro o un pop durante un push conserva posizione e velocità (F4A.6); scritto **prima** della correzione, deve fallire sul codice di oggi |

**Non verificabile in questa tornata (NV), dichiarato.** Cosa disegna davvero il ripiego su un Android 12 o precedente: non
c'è un dispositivo sotto API 33 e l'emulatore è escluso. Lo coprono, senza provarlo: il codice di `Classic` lasciato
verbatim, la selezione del percorso sotto test a tutti i livelli, il disegno senza crash sotto Robolectric, e il confronto
in S2 fra l'APK di riferimento della 3.1.2 e la build nuova con `Classic` forzato sul tablet (che esercita il ramo
`Classic` di API 33+, non quello senza AGSL), e il **livello simulato**: le due domande che decidono i ripieghi del vetro
passano da due funzioni sole (`isRenderEffectSupported()` e `isRuntimeShaderSupported()`, `bd/Platform.kt:33`, `:36`), e
`FluidGlassDiagnostics.simulateApiLevel(32 o 30)`, ascoltato solo nelle build di debug, le fa rispondere come su Android
12 o 11. Sul tablet l'engine disegna allora i **suoi** rami senza AGSL e senza `RenderEffect`, accanto all'APK di
riferimento con la stessa simulazione assente: si vede se un innesto nuovo ha cambiato quei rami. Non prova la piattaforma
(uno Skia più vecchio, un altro driver): quella resta NV. Se Alessio ha un dispositivo con Android 12, dieci minuti in una
sessione chiudono la voce.

### 4.5 Le sessioni sul dispositivo

Sei, concentrate. Fra una e l'altra ogni fase scrive le proprie voci nel «Backlog delle prove sul dispositivo» di
`artifacts/liquid-glass/stato.md`; una fase grafica si chiude **con riserva di dispositivo** e la riserva si scioglie alla
sessione che la copre (i difetti trovati lì riaprono la fase per un giro di correzione). Il Tab S9 fa anche da telefono con
`wm size` (e `wm size reset` alla fine) finché l'S25 non è concesso. Ogni sessione: un posto Gradle per
`:sample:assembleDebug`, installazione, `gallery.page` per andare dritti alla pagina, registrazione con `screenrecord`,
fotogrammi con `-fps_mode passthrough` (`tools/qa/qa-common.sh`), e sempre il test strumentato degli shader.

| sessione | quando | ordine del giorno | durata attesa |
|---|---|---|---|
| **S1** | F0 | (h) Fluid-physics al livello `Full` vero: registrare menu, menu morph, barra fra pagine, goccia del Playground, a confronto con le stesse scene a `Balanced` forzato; elenco dei difetti mai visti. Poi l'ordine di R3 cap. 9: (b) fotogramma di RenderThread del vetro di oggi contro il prototipo «corpo + luce» sui tre elementi del banco; (c) costo di un cambio di soli uniform, su tasto, capsula, pannello, a risoluzione piena e ridotta; (d) 1, 2, 4, 8 pezzi; (e) striscia del bordo in alto e in basso durante un lancio, a 2560 px e in formato telefono; (f) `toImageBitmap()` di una miniatura, sul main e in parallelo; (g) scatto alla prima compilazione di ogni variante; (i) il prototipo su una foto vera: bande, colori sul pannello P3, doppio antialias del filo con il clip acceso; (j) gli **APK di riferimento** installati e conservati (F0.7) | 2–3 h |
| **S2** | fine F1B | il materiale vero su ogni componente della galleria, chiaro e scuro, sulle pagine vere dell'engine; le tavole di gusto di F1A riviste sul pannello; bande e precisione (`half`); lo scalino viaggio→riposo della luce **e dell'ombra**; il filo con il clip acceso e spento; l'angolo continuo dei pannelli grandi; costo di una schermata tipica contro la baseline di S1; parità dei tre percorsi (pagina «Parità»); conta dei layer dal vero; `Classic` forzato accanto all'APK di riferimento della 3.1.2, e la galleria con il livello simulato a 32 e a 30 (i ripieghi dell'engine: 4.4); le icone e le misure nuove di barre e tab bar | 2–3 h |
| **S3** | fine F3 | adattività durante uno scorrimento vero su contenuto misto e sullo scacchiera (sfarfallio: tarare soglie e permanenza); la prova «bianco → nero» sotto un vetro fermo (`GlassProbeInstrumentedTest` e registrazione); bordo dello scorrimento durante un lancio; piano flottante: fusione, divisione, comparsa; il passaggio di consegne riposo↔palco nei primi cinque fotogrammi | 2–3 h |
| **S4** | fine F5B | barre che cambiano contesto nella pagina e fra pagine, ricerca, tab bar; il push interrotto dal gesto indietro e dal pop (F4A.6: nessun salto); la tab bar in alto sul tablet e la sua conversione in barra laterale; menu dal tasto e dal gruppo, contestuale, popover, avvisi, fogli; ogni viaggio registrato e confrontato con la sua traccia del banco | 3 h |
| **S5** | fine F6, apre F7 | tocco: flessione, bagliore, luce ai vicini, controlli; prima volta sull'**S25** (Adreno 830 contro 740, 120 Hz): prima l'APK di riferimento della 3.1.2 conservato in F0 (la colonna «prima» che sul telefono non esiste ancora), poi la build nuova, sugli scenari di F7.1, con Perfetto | 3–4 h (tablet e telefono) |
| **S6** | fine F7 e F8 | bilanci verificati su tablet e telefono; giro completo della galleria in ogni combinazione (`tools/qa/gallery-tour.sh`); accettazione finale di Alessio sui video dal dispositivo | 2–3 h |

### 4.6 Cosa si porta ad Alessio, fase per fase

Solo cose che si vedono in chat. Le scelte di gusto sono **tavole**: le varianti affiancate sugli stessi **sei** fondi, con
il ritaglio Apple accanto, i ritagli ingranditi del bordo, e una domanda a scelta («A, B o C?»). I sei fondi: le due pagine
vere dell'engine (`#F2F2F7` chiaro, `#0D0D0F` scuro), bianco e nero puri, testo, foto. Il grigio medio dei frame di Apple
serve alle misure, non alle scelte: è sulla pagina quasi bianca delle app che un filo chiaro e un velo spariscono, ed è lì
che si decide.

| fase | cosa vede | scelte |
|---|---|---|
| F0 | collage di Fluid-physics a `Full` accanto a `Balanced` dal tablet (ciò che non ha mai visto); i primi collage del banco del movimento accanto ad Apple, per dire se lo strumento gli basta | la goccia a `Full` gli piace? cosa tenere |
| F1A | tavole del materiale a riposo accanto al confronto di Apple fra iOS 26 e iOS 27 (`M1_tabbar_ios26_sopra_ios27_sotto`) e ai ritagli di R4 | bordo, velo e ombra nelle varianti «iOS 27 / iOS 26 / oggi»; lente; smerigliatura; tema scuro; grandi; poi la tavola con tutto insieme |
| F1B | collage dei viaggi di oggi rivestiti del materiale nuovo; dopo S2, video dal tablet | superamento della goccia |
| F2 | video del giro chiaro/scuro e del bordo dello scorrimento (quello di iOS 26) accanto ad Apple | altezza e forza del bordo; soglia e tempi del giro; ombra sopra il testo; il cursore trasparente/colorato |
| F3 | video di uno→due, fusione, divisione, comparsa accanto a `B2_select_done`, `B3_comparsa_play` | distanza di fusione, quanto si strozza il collo |
| F4A, F4B | video della barra che cambia contesto, della barra che si ritira, della ricerca, della tab bar accanto ai `B2_barra_*` e ai collage `V5_*` di R5 | misure dei gruppi e passo delle icone nel gruppo, margini |
| F5A, F5B | video del menu e del contestuale accanto ai `B1_menu_*`; fogli e avvisi | quanto scurire e sfocare dietro il contestuale; superamento del menu |
| F6 | video di tocco, interruttore, cursore accanto ai `B4_*`, `B5_*` | crescita del tasto, intensità del bagliore, ampiezza della luce dal movimento (che resta spenta di serie) |
| F7 | tabella prima/dopo dei tempi, e la prova che l'aspetto non è cambiato (stessi collage) | dove tagliare, se serve tagliare |
| F8 | video finale del giro dal dispositivo | versione, cosa migrare per prima |

## 5. Criteri di approvazione

Voti da 0 a 10 di tre critici (Fable: grafica; Sol: generalista; Muse: funzionale). Una fase passa quando
**ogni categoria principale da A a E ha media ≥ 8**, **ogni sottocategoria raggiunge il suo minimo** e non resta
aperto nessun rilievo Bloccante o Maggiore confermato. Le categorie F (costo) e G (accessibilità) sono
sorvegliate, non prioritarie in questa tornata: per loro vale solo il minimo scritto in tabella. I voti di Muse
sulle categorie grafiche (A, B1, B2, C1) non bloccano: se troppo bassi non entrano nella media, ma i problemi
che segnala si verificano e, se veri, si correggono. Tre giri di correzione per fase, poi si chiede ad Alessio.
Le soglie non si comunicano ai critici.

Tre precisazioni:

- **Il bersaglio di B1 e B2** sono le misure di R4 e, dove vale iOS 27, quelle di R5. Dove la ricerca dà fiducia
  bassa o una stima a occhio (molle, forza della lente, raggio di sfocatura, scala dei controlli, tema scuro) il
  bersaglio è la **scelta di gusto registrata** di Alessio, scritta nel piano o nel file di stato: i critici non
  votano contro un numero che non esiste.
- **Chiusa con riserva di dispositivo.** Una fase grafica approvata sul banco si chiude con riserva; la riserva
  si scioglie alla sessione sul dispositivo che la copre (4.5). Un difetto trovato in sessione riapre la fase per
  **un** giro di correzione, che non conta nei tre.
- **E2** comprende le immagini di riferimento del banco (`tools/glassbench/golden/`), tracciate nel repo.

| categoria | sottocategoria | minimo |
|---|---|---|
| **A. Qualità grafica** | A1 tridimensionalità a riposo (bordo di luce, corpo, ombra) | 9 |
| | A2 pulizia: nessun artefatto (bande, immagini doppie, bordi seghettati, lampi al primo fotogramma) | 9 |
| | A3 un solo materiale: componenti diversi sembrano la stessa cosa | 8,5 |
| | A4 tema chiaro e tema scuro | 8 |
| **B. Fedeltà ad Apple** | B1 ottica a riposo contro le misure di R4 (e di R5 dove vale iOS 27) | 8,5 |
| | B2 movimento: fasi e tempi contro le misure di R4 (e di R5 dove vale iOS 27) | 8,5 |
| | B3 comportamento e regole d'uso contro l'inventario R1 (dove si è scelto di divergere vale la scelta scritta) | 8 |
| **C. Movimento e tocco** | C1 continuità: nessuno scatto, salto o fotogramma sbagliato | 9 |
| | C2 risposta al dito (prontezza, interruzione, ripresa al volo) | 8,5 |
| | C3 movimento ridotto rispettato | 7 |
| **D. API e automatismo** | D1 dichiarativo: l'app non scrive animazioni né geometria | 8,5 |
| | D2 compatibilità: le API di oggi compilano e si comportano come prima dove non devono cambiare | 8,5 |
| | D3 KDoc, scheda, demo nella galleria | 8 |
| **E. Solidità** | E1 nessuna regressione nei componenti esistenti | 9 |
| | E2 test nuovi (logica pura, banco) | 8 |
| | E3 ripieghi (API < 33, qualità ridotta) e casi limite | 8 |
| **F. Costo** | F1 nessuno spreco gratuito (passate, catture, layer inutili) | 7 fino alla fase di ottimizzazione, poi 8,5 su misure del dispositivo |
| **G. Accessibilità** | G1 non si rompe ciò che c'è (contrasto del testo sul vetro, movimento ridotto, semantica) | 7 |

Ogni fase aggiunge le proprie sottocategorie specifiche (sezione 6). Una sottocategoria che in una fase non si
applica si segna NA.

## 6. Le fasi

### 6.0 Ordine, dipendenze, regole comuni

```
F0 ─▶ F1A ─▶ F1B ─▶ F2 ─▶ F3 ─▶ F4A ─▶ F4B ─▶ F5A ─▶ F5B ─▶ F6 ─▶ F6B ─▶ F7 ─▶ F8 ─▶ F9
 S1            S2          S3                        S4      S5    S6
```

| fase | titolo | pacchetti | con Gradle | sessione |
|---|---|---|---|---|
| F0 | Fondamenta e verità di base | 8 | 5 | S1 |
| F1A | Il materiale a riposo | 11 | 6 | — |
| F1B | Un solo motore | 9 (con F1B.0 e F1B.8, aggiunti l'11 novembre) | 8 | S2 |
| F2 | Adattività e bordo dello scorrimento | 6 | 6 | — |
| F3 | Piano flottante e geometria | 7 | 7 | S3 |
| F4A | Barre dichiarate in alto e fra pagine | 7 | 7 | — |
| F4B | In basso: capsula, ricerca, tab bar | 5 | 5 | — |
| F5A | Menu e menu contestuale | 6 | 6 | — |
| F5B | Popover, avvisi, fogli, zoom | 5 | 5 | S4 |
| F6 | Controlli e tocco | 9 | 9 | S5 |
| F6B | Elementi dinamici preconfigurati (aggiunta l'11 novembre, scritta il 21) | 18 | 17 | una sua |
| F6C | Visori di file (aggiunta il 21 novembre; seconda ondata il 22) | 17 | 15 | con F6B o una sua |
| F6D | Lo scurimento nelle transizioni (aggiunta il 22 novembre) | 3 | 2 | con F6B.14 |
| F7 | Ottimizzazione | 7 | 7 | S5, S6 |
| F8 | Consegna | 6 | 4 | S6 |
| F9 | Documentazione estesa e verifica d'adozione (aggiunta l'11 novembre) | 7 | 2 | — |

F6B e F6C sono state scritte il 21 novembre: F6C parte dopo F6B.5a e F6B.1, in parallelo alla seconda metà di F6B, e
chiude prima di F7. Il 22 novembre, dopo le riprese della galleria «Visori», F6C ha avuto una seconda ondata (F6C.7–F6C.16)
ed è nata F6D, lo scurimento della pagina sotto in ogni transizione: anche loro chiudono prima di F7. Con loro i pacchetti del piano diventano **109**, **97** con Gradle; il conto qui sotto è quello
di partenza.

In tutto **84 pacchetti** (83 nel piano di partenza, più F4A.7 nato dalle misure di S1-bis), **74** dei quali chiedono almeno una volta un posto Gradle, e **6 sessioni** per 14–19 ore
previste sul dispositivo (è il programma iniziale: una fase riaperta da una sessione può chiederne un'altra, da concordare). Con tre critici per fase sono almeno 36 valutazioni, fino a 144 se ogni fase usasse i tre giri. Il
piano non dà una durata totale: dipende dalle code di Gradle, dalla RAM e da quante fasi si riaprono, e inventarla non
aiuterebbe nessuno.

Regole comuni a tutti i pacchetti:

- **Perimetro di scrittura.** Ogni pacchetto elenca i file che può scrivere. Due pacchetti che girano insieme non
  condividono un file; dove un file serve a due, la tabella dice chi lo tocca e in che ordine. Le scene del banco e le pagine
  della galleria hanno un nome di file per pacchetto.
- **Gradle.** I posti sono due e condivisi: l'orchestratore non lancia insieme più pacchetti che compilano. Un pacchetto «G»
  lavora senza Gradle finché può (banco, lettura, scrittura) e chiede il posto alla fine, con le regole di
  `C:\VibeCoded Projects\.gradle-coordinatore\REGOLE.md` (`gradle-slot.ps1 -Acquire`, al più 30 minuti,
  `--no-daemon --no-watch-fs --max-workers 2`, rilascio in `finally`). Il minimo per chiudere un pacchetto di codice:
  `:engine-ui:testDebugUnitTest`; per una fase: anche `:sample:testDebugUnitTest`, `:sample:assembleDebug`,
  `:engine-wear:compileDebugKotlin`, `:engine-ai-ui:compileDebugKotlin`.
- **Shader.** Chi tocca una sorgente AGSL lancia `glassbench.py check` e `compare` prima di consegnare e allega i diff.
- **Consegna di un pacchetto.** Codice, test, scene o tracce, voci per il backlog del dispositivo, una riga nella scheda.
  «Giusto per costruzione» non è una prova: i viaggi si giudicano dai fotogrammi (`ref/regole.md:711-715`).
- **Numeri di gusto.** Vivono nei file di profilo di `gf/` e in `FluidMotion`, mai sparsi; ogni numero tarato su R4 o R5
  porta nel KDoc la scheda e la fiducia, e ogni numero scelto a occhio porta la data della scelta di Alessio.
- **Scene dalla ricetta.** Tavole, misure e immagini di riferimento del materiale nuovo si rendono da scene generate
  dall'engine (4.2), mai da uniform ricopiati a mano.

---

### F0 · Fondamenta e verità di base

**Scopo.** Partire da ciò che è vero: Fluid-physics al livello `Full` (mai visto), gli strumenti che permettono di giudicare
senza dispositivo, e le sette misure che decidono l'architettura. **Entra**: controllo permanente degli shader; correzione
di `radiusAt`; banco fermo esteso e immagini di riferimento; banco del movimento; tracce dei viaggi di oggi; pagina «Misure»
con i prototipi; il set di icone e il suo generatore (3.14); S1. **Resta fuori**: qualunque cambio all'aspetto dell'engine
(i prototipi stanno solo in `sample/`; il set di icone nasce ma nessun componente lo usa ancora).

**Progetto tecnico.**

- La sonda diventa per sorgente. `FluidPhysicsShaderHealth` (`fp/FluidPhysicsTier.kt:65-117`) oggi dà due verdetti (le due
  sorgenti di base insieme, e a parte le due con la frangia: `dispersionHealthy`) e registra con `Log.w`: si generalizza in
  `gf/GlassFieldHealth.kt`, che li assorbe entrambi, con `fun verdicts(): Map<String, Throwable?>`, errore a livello
  `Log.e`, e `FluidGlassDiagnostics` (`bd/FluidGlassDiagnostics.kt`) che espone in sola lettura verdetti e
  `compileAllShaders()` (4.2). Il livello `Full` resta condizionato alle sorgenti che servono a quella famiglia.
- `radiusAt(coord, cornerRadii)` negli shader di Kyant (`bd/internal/Shaders.kt:70, 107, 173, 195`) riceve la coordinata del
  layer invece di quella centrata e sceglie sempre `radii.z`: si passa la coordinata centrata nei quattro punti. Modifica a
  codice Apache-2.0: nota in `LICENSES/AndroidLiquidGlass.md`. Tocca `Classic`: è l'unico cambio d'aspetto ammesso sotto
  API 33+ nel percorso vecchio, ed è una correzione (fogli arrotondati solo in alto).
- Banco: 4.2 e 4.3.
- Tracce «di oggi»: tre scenari resi con gli shader di oggi (`kotlin:SlabGroupRefractionShaderString`,
  `kotlin:PolyMorphRefractionShaderString`): apertura del menu Expand, pezzi della barra fra due pagine, pressione di un
  tasto. Servono a due cose: provare la catena traccia→video prima che esista il materiale nuovo, e avere il «prima» da
  mettere accanto al «dopo». La verità con cui si convalida il banco è la registrazione di S1 degli stessi tre viaggi.
- Pagina «Misure» (`sample/…/measure/`): scene fisse, lanciabili con `gallery.page`, con un contatore di tempi di
  fotogramma (`Window.addOnFrameMetricsAvailableListener`) scritto a schermo e in logcat, e sezioni di traccia per Perfetto.
- **I prototipi misurano la catena che il cancello C1 deve decidere.** La sonda del banco
  (`tools/glassbench/shaders/sonda-materiale.agsl`) ha **due** ingressi, `content` e `blurred`: su Skia funziona, su Android
  un `RenderEffect` ne collega uno (R3 cap. 1), quindi copiarla com'è misurerebbe altro. Il prototipo è una variante a **un
  ingresso** (`sonda-via-a.agsl`, nuova, compilata dal banco e copiata come risorsa del solo `sample`) e passa da
  `drawBackdrop` con la catena vera della via A: `colorControls` → `blur` → mescola a monte con
  `RenderEffect.createBlendModeEffect` → lo shader. La luce è un secondo shader senza ingressi (`sonda-luce.agsl`),
  disegnato sopra. Con questo si misurano: (b) corpo più luce contro il vetro di oggi sugli stessi tre elementi; (c) un
  cambio di soli uniform a cattura ferma (pressione, comparsa con `w`), **in due montaggi affiancati**: corpo a un layer e
  corpo a due layer (3.5), perché C1 sceglie fra quei due; (d) 1, 2, 4, 8 pezzi; (e) striscia del bordo a due passate;
  (f) lettura della miniatura; (g) prima compilazione di ogni variante; interruttore `Full`/`Balanced` per Fluid-physics.
- **Cosa di C1 resta da misurare dopo S1**, dichiarato: il costo degli shader **definitivi** (il prototipo ha i termini
  principali, non il velo adattivo, il raccordo degli angoli né la dispersione a tre campioni tarata): si rimisura in S2;
  il gesto continuo su una capsula larga con la flessione, che non esiste prima di F6: S5; e se Skia riusa la sfocatura
  quando cambiano i soli uniform non si osserva direttamente, si deduce dai tempi dei due montaggi.
- **APK di riferimento.** S1 conserva in `artifacts/liquid-glass/baseline/` due APK della galleria con il loro commit e lo
  stato dichiarato: la 3.1.2 com'è stata rilasciata (`flat` presente, Fluid-physics a `Balanced`) e la 3.1.2 con la sola
  correzione di `flat` (`Full`). Servono in S2 (confronto con `Classic` forzato) e in S5 (la colonna «prima» sull'S25, dove
  la 3.1.2 non è mai stata misurata).

**Bersagli di R4.** Nessuno: F0 non cambia l'aspetto. Fissa però la baseline numerica del vetro di oggi sulle scene `rif/`
(la colonna «oggi» di tutte le tabelle successive).

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F0.1 | Controllo permanente degli shader: sonda per sorgente, diagnostica, lint JVM, test strumentato | `gf/GlassFieldHealth.kt`, `fp/FluidPhysicsTier.kt`, `bd/FluidGlassDiagnostics.kt`, `test/glass/field/ShaderSourceLintTest.kt`, `test/fluidphysics/FluidPhysicsTierTest.kt`, `sample/src/androidTest/…/GlassShaderCompileInstrumentedTest.kt` | — | G | Opus |
| F0.2 | `radiusAt` corretto, con scena a raggi diversi | `bd/internal/Shaders.kt`, `LICENSES/AndroidLiquidGlass.md`, `tools/glassbench/scenes/f0-raggi-diversi.json` | — | — | Opus |
| F0.3 | Banco fermo 2: elementi `material`, shader senza ingressi, mescola a monte, effetto a shader sul contenuto, path continuo, lettura di `gf/`, `measure` (con nitidezza e le schede di R5), `compare`, versioni esatte, scene `rif/` (frame di R4, di R5 e pagine vere dell'engine), immagini di riferimento `classic` | `tools/glassbench/glassbench.py`, `render.py`, `kotlin_sources.py`, `measure.py`, `requirements.txt`, `scenes/rif/`, `shaders/sonda-via-a.agsl`, `shaders/sonda-luce.agsl`, `golden/`, `README.md` | F0.2 (per le immagini `classic`) | — | Fable |
| F0.4 | Banco del movimento: schema (con l'effetto sul contenuto e le interruzioni), `render`, `video`, `collage`, `pair` dai fotogrammi del video, `first`, `last`, `curve` | `tools/glassbench/glassmotion.py`, `tools/glassbench/TRACE.md` | F0.3 (usa `render.py` senza modificarlo) | — | Fable |
| F0.5 | Tracce: modello, scrittore (tracce e scene ferme), i tre scenari di oggi | `gf/trace/GlassTrace.kt`, `test/glass/field/trace/` | F0.4 (schema) | G | Opus |
| F0.6 | Pagina «Misure» e prototipi a un ingresso, nei due montaggi | `sample/…/measure/`, `sample/…/GalleryNav.kt` (una voce), `sample/src/main/res/raw/` | F0.1, F0.3 (le due sonde) | G | Fable |
| F0.8 | `FluidIcons`: censimento, elenco, generatore, set al tratto a peso 500 e pieno per la tab bar, tracciati per il banco, licenza | `tools/icons/`, `ui/fluid/icons/`, `tools/glassbench/icons/`, `LICENSES/MaterialSymbols.md`, `test/fluid/icons/FluidIconsTest.kt` | — | G | Opus (generatore), Haiku (censimento) |
| F0.7 | **S1** e rapporto, con i cancelli decisi e gli APK di riferimento conservati | `artifacts/liquid-glass/sessioni/S1.md`, `artifacts/liquid-glass/baseline/`, `stato.md` | tutti | G, D | orchestratore + Opus |

F0.1, F0.2, F0.3 e F0.8 partono insieme (un «G» alla volta fra loro); F0.4 dopo F0.3; F0.5 e F0.6 dopo, uno alla volta su
Gradle. Il banco (F0.3) disegna le icone dai tracciati di F0.8 quando ci sono, e dai suoi disegni di servizio finché non
ci sono.

**Cancelli che F0 deve chiudere** (scritti nel rapporto S1 e riportati in 3.x prima di aprire F1A):

| cancello | misura | se va bene | se va male |
|---|---|---|---|
| C1 costo dei gesti | (c), sui due montaggi | corpo a un layer (3.5) | corpo a due layer; si decide prima di F1A.6 e si riconferma in S2 sugli shader veri |
| C2 Fluid-physics a `Full` | (h) | resta come in 3.8 | ripiego di 3.8; i difetti del solo disegno muoiono in F1B, quelli del moto si correggono in F1B.1 |
| C3 pezzi | (d) | tetto 8, soglia 4 | tetto 4 |
| C4 bordo dello scorrimento | (e) | due passate | tre sfocature native incrociate (R3 cap. 4), resa più lontana da Apple |
| C5 sonda | (f) | `toImageBitmap()` | `HardwareRenderer` + `ImageReader`, o frequenza più bassa |
| C6 prima compilazione | (g) | riscaldamento all'avvio | riscaldamento pigro per famiglia + meno varianti (4 e 8 fuse in una) |

**Cancelli chiusi dopo S1 (2026-11-11).** Decisi dall'orchestratore sui numeri di `artifacts/liquid-glass/sessioni/S1.md`
(Tab S9, Adreno 740, 120 Hz; tre finestre da 8 s per misura: le mediane di `render_ms` e `gpu_ms` concordano entro
0,15 ms, `total_ms` e `ui_ms` no; la prima finestra delle scene ferme è fuori e si scarta, dichiarandolo; qualche
finestra isolata è fuori ed è segnata nelle tabelle di S1). Un solo dispositivo, con uno specchio dello schermo attivo. Dove questo riquadro contraddice
una frase delle sezioni 3.x o di una fase, vale questo riquadro.

| cancello | esito | decisione | cosa resta da riconfermare |
|---|---|---|---|
| C1 costo dei gesti | **bene** | **corpo a un layer** (3.5). Su tutte le lastre, anche 360×480 dp, un cambio di soli uniform sta nel fotogramma (p90 7,4–7,8 ms con la regola severa, nessun fotogramma perso in più). Il montaggio a due layer non si costruisce; se in S2 la comparsa di un pannello grande non regge, il ripiego è `two-composited`, non `two` (che nella comparsa costa più di `one`). La leva «nodi a monte fermi» non serve: Skia non riusa la sfocatura. La luce a riposo costa 0,1 ms per tre elementi: non si registra in un layer | shader definitivi in S2; flessione in S5; S25 |
| C2 Fluid-physics a `Full` | **bene** | **resta come in 3.8**: l'anello sta nella finestra di un menu (GPU circa ×2 rispetto a `Balanced`, stessi fotogrammi persi, 2–3%). Sagome e tempi sono identici a `Balanced`: i difetti sono del disegno e muoiono in F1B | GPU del menu al p90 (9 ms) sull'S25 in S5 |
| C3 pezzi | **bene, indicativo** (pezzi piccoli, shader di prova, senza ombra in viaggio) | **tetto 8, soglia 4**. GPU 1 : 1,1 : 1,4 : 1,9 per 1, 2, 4, 8 pezzi; il RenderThread non cresce. **In più**: la variante a 8 con uscita su `pieceCount` non si distingue da quella tagliata sul conteggio (differenze di 0,01–0,02 ms, sotto la dispersione fra finestre), quindi le varianti a lastre partono in **due, `1` e `8`** (corpo e luce), non quattro: è una scelta di lavoro, non una misura chiusa | **condizione di S2, non rinviabile**: nuclei veri e palco largo 2560 px; se a 2 pezzi la variante a 8 costa in modo misurabile, torna la `2` |
| C4 bordo dello scorrimento | **bene, indicativo** (shader di prova, un dispositivo) | **due passate.** La risoluzione **non è ancora decisa**: a metà la striscia in alto e in basso costa +1,0 ms di GPU sul tablet (+0,75 in formato telefono), a piena +3,5 (+2,2); con la regola di misura corretta **stanno nel fotogramma tutte e due** (a piena: GPU al p90 5,2 ms, `over_pct` 0,6 / 0,1 / 0,0 contro 0,5 / 0,1 / 0,1 del pavimento). Nessuno ha ancora guardato la striscia a metà risoluzione. Siccome la resa viene prima del costo (sezione 2), **F2.4 parte dalla piena e sceglie a occhio** fra piena e metà, su tavole del banco e sul tablet; la metà resta la leva di F7 e il ripiego se un dispositivo non regge | la scelta a occhio in F2 (sottocategoria F2-b); S25 in S5. Il primo fotogramma lento della striscia era compilazione a freddo (S1-bis): il suo programma entra nel riscaldamento |
| C5 sonda | **male in S1, chiuso bene in S1-bis** | `toImageBitmap()` **non è la via**: ferma il filo principale circa 5 ms a lettura (4 sonde a 100 ms: 10% di fotogrammi persi), e chiamata da un altro filo fa cadere HWUI. **Via adottata: `HardwareRenderer` + `ImageReader`, un lettore per finestra** con una casella per sonda; miniature registrate sul principale, richiesta dopo il disegno della finestra, statistiche su un `HandlerThread`. Misurato (S1-bis), 4 sonde ogni 100 ms: con il lettore unico `over_pct` 0,3 / 0,1 / 0,1, con quattro lettori distinti 0,6 / 0,1 / 0,1, contro 0,4–0,8 / 0,1 / 0,1 del pavimento; pixel identici a `toImageBitmap()` su 2 575 confronti; un cambio chiaro ↔ scuro visto 92 volte su 92 in 3,2 ms dalla richiesta; nessun crash in 47 corse. Il periodo di 100–150 ms del piano regge. Ripiego, se su un altro dispositivo non reggesse: una lettura ogni 250 ms per finestra con `toImageBitmap()` | è provato il meccanismo, non la sonda dell'engine: fondale sintetico, sola luminanza media, cadenza fissa. In F2.1 la prima prova sul dispositivo è su una pagina vera (liste che si ri-registrano, più sorgenti, `exports`), e il caso in cui il lettore si prende un ridisegno che spettava alla finestra va costruito apposta o escluso per costruzione; S25 e pipeline Vulkan in S5; schermo spento e rotazione in S3; varianza, colore medio e isteresi in F2.1 |
| C6 prima compilazione | **a metà** | niente riscaldamento nel percorso dell'avvio: i cinque programmi {`body1`, `body8`, `light1`, `light8`, striscia} costano a freddo 139–141 ms di RenderThread (due corse), a caldo 26–30 ms in tutto. **Riscaldamento dopo il primo fotogramma, per famiglia, a filo fermo, striscia compresa.** `light8` e la striscia non erano lenti: HWUI scrive la cache dei programmi su disco 4 s dopo una compilazione, e la misura di S1 fermava il processo prima (con 12 s di attesa: 29 → 5,7 ms e 45 → 8,5 ms). Conseguenza per l'engine: un'app chiusa entro 4 s dal primo vetro ricompila al lancio seguente; non c'è rimedio dal lato nostro, va saputo | a caldo il primo fotogramma di una variante costa ancora 12–19 ms sul filo principale: quanto è della scena di misura e quanto dell'engine si separa in S2 (F1A.7 scalda anche il percorso del principale: un disegno fuori schermo per programma) |

**Regola di misura, corretta da S1.** Sul tablet la scadenza di un fotogramma è 16,67 ms (due vsync a 120 Hz): un
`total_ms` di 10–12 ms non perde fotogrammi. «Sta nel fotogramma» d'ora in poi vuol dire: **`over_pct` non sopra il
pavimento della stessa scena**, e p90 di `ui + render` e di `gpu` ciascuno sotto il periodo; il p90 di `total_ms` si riporta
ma non decide. `over_pct` confronta ogni fotogramma con la **sua** scadenza, che per un fotogramma partito tardi si
allunga: per questo accanto a `over_pct` si riporta sempre il **numero di fotogrammi della finestra** contro quello atteso
(a 120 Hz, 955–960 in 8 s): una finestra con meno fotogrammi ne ha persi, qualunque cosa dica `over_pct`. Le scene a
fondale fermo si misurano con `warmup 5`; dove una misura è stata fatta con `warmup 2` valgono le finestre 2 e 3.

**Difetti del motore di oggi visti a `Full`** (S1, sezione C2), con chi li chiude:

| difetto | dove | chi lo chiude |
|---|---|---|
| contorno della forma di prima dopo A → B → A, e la forma perde la sua ombra | `Full` e `Balanced`, dalla 3.0.0 | **chiuso**: commit `72be580` e `b56d158`; provato sul tablet il 2026-11-11 su cinque andate e ritorni, tema chiaro, `Full`: nel palco nessun pixel oltre 2 livelli su 255 fra la forma prima e dopo (in una coppia 32 pixel differiscono di 1–2 livelli; oltre soglia cambia solo la barra di stato), contro 83 000–140 000 prima. **S1-ter** (2026-11-11): 0 pixel oltre 2 livelli anche in tema scuro (`Auto`), in chiaro e scuro a `Balanced`, e dopo 10 s fermi; ritorno predittivo annullato sulla card che si espande: 0 pixel. Resta da provare sul dispositivo l'anello dopo il rientro nell'albero (lista che ricicla) |
| doppio bordo dentro il ponte fra due pezzi, e moiré nel collo | solo `Full` | F1B.1 (nuclei nuovi: un campo solo, un filo solo); il ponte resta solo in viaggio (scelta di Alessio, «Scelte di gusto») |
| il collo fra due pezzi ha l'orlo molle e non ha filo né ombra propri: netto sui cerchi, sfumato nel punto stretto | solo `Full` | F1B.1; prova in F1B.6: orlo di larghezza costante lungo il collo, misurato sul banco |
| l'ombra a riposo compare in un fotogramma circa 270 ms dopo l'arrivo | `Full` e `Balanced` | F1B.6 (parità viaggio→riposo), voce di S2 |
| nel viaggio del menu i divisori sporgono dal bordo destro del vetro di 10–15 px e le voci sono tagliate in volo (`S1/collage/full-balanced/menu-ordina-meta-viaggio-1a1.jpg`) | tutti e due | F5A: il contenuto del menu sta dentro la sagoma in viaggio, deformato dalla lente ma intero (3.4, `GlassContentLens`); prova sul banco del movimento |
| **ogni push ha un primo fotogramma lungo**: 65–73 ms di misura/layout a caldo (89–101 ms in tutto, un buco di 83–92 ms sullo schermo), 88–111 ms al primo push di un processo; il pop no. Dal codice la pagina che entra si compone dentro la misura (`ui/fluid/FluidScreen.kt:683`, `:952`): riguarda ogni pagina aperta con `FluidScreen`, non solo la barra | tutti e due, da prima della 3.0 | **F4A, pacchetto nuovo F4A.7** (la pagina che entra si compone prima che il viaggio parta, o il viaggio parte dal fotogramma dopo): prima un profilo (Perfetto) in S2, perché la causa viene dalla lettura del codice e non da una misura |
| il menu parte circa 30 ms dopo il click lungo: due fotogrammi con la superficie ferma alla taglia premuta e due fotogrammi lunghi (34 e 25 ms) prima che il vetro si allarghi | tutti e due | F5A (l'apertura non deve aspettare la composizione del pannello); `framestats` in S2 |
| alla fine del cambio di pagina, quando la superficie condivisa riconsegna il vetro ai tasti, un fotogramma **senza vetro** (restano le icone) | tutti e due | F4A (passaggio di consegne riposo↔palco, 3.7), prova in F1B.6. Con il materiale nuovo (S1-ter): **6 arrivi su 6**, push e ritorno, 8–17 ms, su tutti e tre i tasti della barra (`sessioni/S1-ter/shots/difetti/1-…`); il menu che nasce dal tasto non lo fa (3 chiusure su 3). Criterio della prova: nessun fotogramma in cui l'anello dentro il tasto vale quanto la pagina (misura di `S1-ter/strumenti/vuoto.py`) |

**Difetti del materiale nuovo visti sul tablet** (S1-ter, APK `0a61d5d`), con chi li chiude:

| difetto | misura | chi lo chiude |
|---|---|---|
| in tema scuro fogli, card, pannelli e tab bar diventano **grigio medio** e il testo secondario perde contrasto | corpo a luma 74–75 contro 37–41 di oggi; testo secondario 3,8:1 contro 6,3–6,7:1; in chiaro nulla cambia (4,6–5,0:1) | **F1A.5c** (secondo tempo del profilo): il velo scuro «più chiaro» scelto da Alessio vale per i piccoli; sui grandi che portano testo la regola della taglia lo scurisce finché il testo secondario torna ≥ 6:1, restando vetro. Riprova sul tablet |
| il materiale cambia a vista fra riposo e viaggio: al primo fotogramma del viaggio il tasto passa al vetro di prima, il menu aperto resta nel vetro di prima, 0,3 s dopo l'arrivo il tasto scatta al nuovo in un fotogramma | `S1-ter/collage/viaggi/` | F1B (un solo materiale in viaggio e a riposo): è lo stato intermedio dichiarato, il ramo non è pubblicabile fino ad allora |
| vetro annidato in scuro: il tasto dentro un pannello tinto (notifica verde) è un grigio neutro, una toppa | luma del ritaglio 71 contro 62; in chiaro è pulito | F1A.5c se dipende dal velo; altrimenti F2 (adattamento a ciò che c'è dietro) |
| il bagliore della pressione è piatto su tutta la lastra (+64/+65 in scuro), in chiaro satura a bianco pieno e cancella lente e filo, e non segue il dito | uguale in «oggi» e «nuovo» | F6 (tocco: bagliore sotto il dito, intensità sul chiaro fra le scelte di gusto) |
| l'ombra lontana (16 px dal bordo) è un poco più lunga sul tablet che sul banco | −3 contro −1 livelli | F1A.5c la riguarda ritarando l'ombra B; il banco si corregge se lo scarto resta |

**Dopo S2-pre, F1A.13 e il giro di correzione di F1A (2026-11-11, APK `f1a-finale`)**: il grigio medio dei grandi in
scuro è chiuso (corpo 42–46, testo secondario 5,9–6,2:1 secondo la zona misurata; era 3,1–4,0:1); il vetro annidato è
chiuso sul tablet (tasto nella notifica piena 65–67 su 56, nel foglio `Liquid` 61 su 40, controlli fratelli di un
pannello che esporta 62 su 48, con un test strumentato che compone i casi). Restano, con chi li chiude:

| difetto | misura | chi lo chiude |
|---|---|---|
| una forma con un angolo oltre mezzo lato corto resta `Classic`: una bolla di chat 22/22/22/6 su una riga (40 dp) ha il vetro di prima, su due righe il nuovo: **due materiali nella stessa chat** | `GlassFieldOutlineTest` | **F1B.1**: il nucleo nuovo deve saper rendere un angolo oltre mezzo lato (o la bolla va tutta a un materiale): criterio in F1B.6 |
| fino alla prima misura del layout una forma che non ci sta vale `Liquid`: un fotogramma `Liquid` prima di passare a `Classic` (non verificato a vista) | — | F1B.1, con il punto sopra; da guardare in S2 |
| nella notifica **di vetro** in chiaro il tasto annidato ha il corpo uguale al pannello (239,9 su 240,2): lo staccano solo filo e ombra | tablet, `sessioni/F1A-correzione/log/3d-logcat-finale.txt` | F2 (adattamento: il velo di un vetro annidato in chiaro) |
| un foglio scuro a filo dello schermo ha in fondo una banda di ~24 px più scura (luma 24–25 contro 41) nella zona della barra di navigazione | `sessioni/F1A-correzione/shots/R/foglio-scuro.png`, non indagata | F3 (piano flottante e geometria: i margini di sistema); da indagare all'inizio di F1B se riguarda la cattura |
| l'ombra di un foglio disegnato dopo cade sul pannello grande che ha sopra, e la lente la pesca (247 → 243 con `large=step`, 1–2 livelli di serie); è l'ordine di disegno fra lastre sorelle, vale anche per `Classic` | S2-pre «Minori» | F3: in `FluidGlassContainer` un piano delle ombre sotto tutti i corpi del contenitore |
| **il riscaldamento non protegge la prima schermata** né le pagine aperte dopo: primo fotogramma 54–61 ms acceso, 54–55 spento; «Controlli» 3 s dopo l'avvio 45–50 contro 49–50 | tre ripetizioni per lato | il cancello C6 si riapre: **F7** decide se tenerlo, anticiparlo (compilare prima del primo disegno) o toglierlo; i documenti dicono già il vero |
| `FluidGlassIconButton` fuori da una `Surface` prende `LocalContentColor`, di serie nero: icona nera sul vetro scuro | pagina «Materiale» prima della correzione | F2 (inchiostro adattivo: il vetro dà l'inchiostro al suo contenuto) |
| smerigliatura D dietro la **tab bar**: lascia circa il doppio del contrasto di iOS 26 (dev. std 19,0 contro 10,2); per pareggiare servirebbero 8–9 dp, cioè la M | `bench/f1a-chiusura/misure-contro-bersagli.md` | conseguenza della scelta D «dappertutto»; resta com'è, con M e C nelle manopole; si riguarda in F2 col bordo dello scorrimento |

**Convalida del banco del movimento (F0-a): parziale.** Tre scene che descrivono esattamente ciò che S1 ha registrato
(`oggi-*-galleria`, 120 Hz, densità 2,125), rese e misurate contro i fotogrammi veri
(`artifacts/liquid-glass/moto/f0/convalida-F0-a.md`; il confronto dei contorni, fatto con lo strumento del banco, è in
`convalida-F0-a-contorni.md`). Il criterio era «stessa sagoma, stessi istanti entro un fotogramma»: **non è rispettato per
intero**. Viaggio per viaggio:

| viaggio | cosa è convalidato | cosa no |
|---|---|---|
| menu | il riquadro della sagoma alla presa, al picco (554 × 464 px nei due lati) e a riposo (entro 1 px); la fase premuta entro un fotogramma | gli istanti del viaggio: il vero è in ritardo di **24–40 ms** (mediana 28), perché dopo il click lungo il tablet tiene ferma la superficie per due fotogrammi lunghi; tolta la mediana restano fino a 12 ms a metà viaggio |
| tasto | crescita, picco (+0,4 ms) e presa (entro 2 px, a parte ombra e bagliore che il banco non rende) | il ritorno: nel vero comincia 16,5 ms prima e si posa 25 ms prima; causa non chiusa (il tempo vero fra contatto e rilascio non è registrato) |
| barra fra due pagine | lo stato a riposo prima e dopo | **il cambio di forma: non convalidato.** Il tablet non mostra i primi 150 ms del push, e nell'unico fotogramma di mezzo il vero ha pezzi a piena taglia e velati dove la traccia li ha al 67% e opachi |

**Dopo F0.4c e S1-ter (2026-11-11)**, con il `pair` del banco che legge i tempi veri di una registrazione e confronta i
contorni (`glassmotion.py pair --real`), la tabella qui sopra si aggiorna così:

| viaggio | cosa è convalidato in più | cosa resta aperto |
|---|---|---|
| menu | **la sagoma, tolto il ritardo**: contorni a 1,8 px, IoU 0,98 dal terzo fotogramma (`convalida-F0-a-contorni.md`) | a pari tempo no: il vero è 25–45 ms indietro (19 px a metà viaggio); il **primo fotogramma** del viaggio non coincide (IoU 0,66) e resta uno scarto locale di 24–26 px sul bordo basso a f69–f71, senza spiegazione |
| tasto | salita e tenuta (95–99% del contorno nella fascia); **il dito vero**: si alza 571–573 ms dopo l'appoggio, non 567 (S1-ter A4, dal log di `InputDispatcher`: `getevent` non vede l'input iniettato) | misurato dal dito, salita e ritorno hanno lo stesso ritardo entro ~10 ms (è il ritardo di presentazione); a parità di metodo con S1 l'anticipo del ritorno è 15 ms, e **fra 0 e 15 ms restano non attribuiti** |
| barra fra due pagine | **la sagoma del cambio di forma**, ripresa con le animazioni rallentate (S1-ter A3): stesse posizioni e stesso ordine punto → disco → icona, IoU 0,85 a pari avanzamento, il vero ~3 px più largo perché misura anche il filo. Il confronto mette un banco in chiaro contro un tablet in scuro: vale per la sagoma, non per il materiale | **i tempi**: la scala vista sul tablet è 4,3–4,4 e non 5, quindi i tempi di quella ripresa non si usano |

Le tre condizioni che questo paragrafo poneva «prima di approvare un viaggio sui collage del banco» (il `pair` con tempi
veri e contorni; il ritorno del tasto con l'ingresso registrato; la barra rallentata) **sono soddisfatte**. Il criterio
di F0-a, «stessa sagoma, stessi istanti entro un fotogramma», **si restringe per iscritto** a ciò che il banco può
provare: **il banco certifica sagoma, ordine degli eventi e durata di un viaggio una volta partito**; **non certifica
gli istanti assoluti** (la partenza, il ritardo di presentazione di 25–45 ms, i fotogrammi lunghi), che si misurano
solo sul dispositivo, allineando sull'ingresso e non sul primo fotogramma che cambia. Da F1B in poi un viaggio si
approva sui collage del banco per la forma, e su una ripresa del tablet per i tempi; i due residui senza spiegazione
(primo fotogramma del menu, 0–15 ms del ritorno del tasto) sono voci della prima sessione di F1B.

**Risultati osservabili.** `glassbench.py check` passa su tutte le sorgenti e fallisce se si reintroduce `flat` (prova:
un test del banco con una sorgente sbagliata apposta); il lint JVM fallisce sullo stesso caso; `FluidPhysicsTierTest` copre i
verdetti per sorgente; tre video e tre collage «di oggi» accanto ai collage Apple; la pagina «Misure» installata; il rapporto
S1 con una tabella di tempi per ogni misura e i sei cancelli decisi; `gen_fluid_icons.py --check` verde e una tavola del
set accanto alle icone di oggi e a quelle di Apple (`rif/icone/confronto_barra.png` è il precedente di R6).

**Come si verifica.** Banco: `check`, `compare` sulle `golden/classic/` appena create (differenza zero), `measure` sulle
scene `rif/` con il vetro di oggi. Movimento: `pair` di `oggi-menu-apertura` con
`rif/collage/B1_menu_telefono_apertura_f9143-9166.jpg` e `B1_menu_foto_f13036-13075.jpg`; `oggi-barra-pagine` con
`B2_barra_render_4m48_f8632-8659.jpg`; `oggi-tasto` con `B4_tocco_tasto_f6940-7018_ogni2.jpg`. Convalida del banco: il
collage di `oggi-menu-apertura` accanto ai fotogrammi veri di S1 (stessa sagoma, stessi istanti entro un fotogramma).
Backlog del dispositivo: è S1 stessa.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F0-a | il banco del movimento riproduce un viaggio vero: sagoma e istanti del collage contro la registrazione di S1 | 8,5 |
| F0-b | il controllo degli shader ferma davvero un errore (provato con un errore messo apposta, sul PC e sul dispositivo) | 9 |
| F0-c | le misure di S1 sono ripetibili (scena fissa, tre ripetizioni, dispersione dichiarata) e bastano a chiudere i sei cancelli | 8,5 |
| F0-d | il vetro `Classic` non è cambiato (salvo `radiusAt`, dichiarato) | 9 |

A1, B1, B2, C2, D1 sono NA in F0.

**Rischi e ripieghi.** Il banco non riproduce il viaggio vero entro un fotogramma (la goccia dipende dal passo di
integrazione e dal tempo reale): si convalida su viaggi senza goccia e la goccia si giudica solo sul dispositivo, dichiarato
in ogni fase che la tocca. RAM del PC satura durante `assembleDebug`: un pacchetto «G» alla volta, niente emulatore. Il
livello `Full` mostra difetti che rendono inguardabili i viaggi: non si rattoppa il disegno vecchio oltre un giro; si
registra e si passa, perché F1B lo sostituisce.

**Scelte di gusto.** Una sola, dopo S1: i collage `Full` contro `Balanced` di menu, barra e goccia, con la domanda «cosa di
questo vuoi tenere?» (risposte a scelta: la goccia com'è; la goccia più composta; solo la sagoma, materiale da rifare).

**Risposta di Alessio (2026-11-11): la goccia più composta.** Parole sue: l'animazione del livello `Full` (il collo
liquido fra i pezzi) «mi piace leggermente di più come animazione, però deve separarsi completamente poi». Quindi: **il
collo esiste solo in viaggio; a riposo due pezzi distinti sono separati del tutto**, senza ponte né contorni residui.
Vincolo per F1B.1 (la fusione `pieceBlend` scende a zero entro l'arrivo, con la stessa curva del resto del viaggio, mai
di scatto) e prova in F1B.6: a riposo, fra due pezzi che non si toccano, il fondale è nudo al pixel. Due pezzi dichiarati
dall'app come un gruppo solo (F3, distanza di fusione) restano un'altra cosa: lì la fusione è una scelta di chi scrive.

---

### F1A · Il materiale a riposo

**Scopo.** Dare a una lastra ferma il corpo, la luce e l'ombra che la fanno sembrare un oggetto anche su un fondo piatto, e
metterlo sotto `glassSurface` e `glassControlSurface` senza toccare una firma. È la fase che decide l'aspetto di tutto il
resto. Il bersaglio è il **materiale di iOS 27** (decisione, sezione 2). **Entra**: nucleo a lastre con il raccordo
continuo, e specchi; shader del corpo e della luce; ombra a due maschere; ricetta e profilo; innesto dietro
`LocalFluidGlassModel`; salute e riscaldamento; selezione del percorso e conta dei nodi; compatibilità e `engine-wear`;
pagina della galleria; tavole di gusto. **Resta fuori**: Fluid-physics, goccia, puck (F1B); adattività (in F1A lato e velo
vengono dal tema: F2); flessione (il tasto cresce ancora per `layerBlock`: F6); la fascia `FadeDown`, che resta `Classic`
fino a F2.5; il clip hardware resta acceso ovunque.

**Progetto tecnico.**

- *Nucleo.* `GlassFieldKernel.kt`: il campo a N lastre è quello di `SlabGroupRefractionShaderString`
  (`fp/FluidPhysicsShaders.kt:100`): smooth minimum polinomiale, gradiente mescolato con lo stesso `h` (esatto nella zona di
  fusione: R3 cap. 2). La variante a 1 pezzo non ha ciclo. `radiusAt` è quello corretto, con la coordinata centrata.
  Ogni pezzo porta il proprio **raccordo** (`pieceSmooth`): il profilo dell'angolo passa dal cerchio alla superellisse di
  3.7. Per poterlo provare su JVM, i punti di controllo della curva dell'engine escono dall'emettitore di
  `ui/fluid/FluidShape.kt` in una funzione pura (nessun cambio di comportamento) e `ContinuousCornerShape` rende leggibile
  il proprio `smoothing`. Lo stesso pacchetto crea, vuoti, i blocchi di luce e d'ombra che il corpo include
  (`GlassLightBlock`, il blocco d'ombra), con le loro firme: così F1A.2, F1A.3 e F1A.4 lavorano insieme su file diversi e
  il corpo compila dal primo giorno; il cancello `lightInBody` lo scrive F1A.2 contro quelle firme.
- *Corpo.* Dentro la banda `−sd < thickness` lo spostamento `circleMap` di oggi lungo la normale; cupola come peso;
  dispersione a tre campioni. Poi il **velo** (`veilColor` con alfa di ruolo), l'**ombreggiatura del corpo** (bordi alto e
  basso più chiari del centro) e la tinta. La maschera è l'alfa di copertura con `aa`.
- *Luce.* **Filo scuro**: banda di larghezza `rimWidth` sul contorno, uniforme su tutto il perimetro, di colore e forza
  `rimDark` (zero sul lato scuro). **Riflesso**: subito dentro il filo, due lobi centrati su `reflexDir` e sul suo opposto
  (di serie in alto e in basso), larghi `reflexWidths`, che rientrano verso il corpo su `reflexDepth` e lasciano fuori dai
  lobi `reflexFloor`. Con `rimDark = 0`, lobi ruotati in diagonale e più stretti, gli stessi uniform danno il bordo di
  iOS 26 (due archi di luce): è una variante di profilo, non un altro shader. **Bagliore**: campana attorno a `glowCenter`
  (in F1A è quello di `glassButtonGlowRecipe`, `ui/glass/interaction/GlassInteraction.kt:404`, portato nello shader).
- *Ombra.* Due maschere dal contorno della forma ferma: contatto (stretta, poco scostata) e ambiente (larga, scostata in
  basso), scavate sotto la sagoma, in un layer `Offscreen` solo, con il tetto di 1024 px. Le maschere sono **sola alfa**;
  colore e alfa li applica il layer in disegno (3.5). Con l'ombra corta di iOS 27 la componente d'ambiente pesa poco: resta
  perché serve ai grandi e alla variante «iOS 26» delle tavole.
- *Ricetta.* `glassRecipe` applica la regola della taglia di oggi (`glassSizedOptics`, guadagno smoothstep fra 64 e 320 dp:
  `ui/fluid/GlassMaterial.kt:1665-1796`) anche a ombra e smerigliatura, **non** al filo.
- *Innesto.* `glassSurface`: ramo `Liquid` che passa a `drawBackdrop` `highlight = null`, `shadow = null`,
  `innerShadow = null`, effetti = `glassBody`, `onDrawSurface` = il solo filetto di `GlassEdge`, `onDrawLight` = luce; il
  nodo dell'ombra nuovo davanti. `intensity`, `opticalDepth`, qualità, `edge` e `falloff` come nella tabella di 3.3
  (`FadeDown` resta `Classic`). In `bd/DrawBackdropModifier.kt` le modifiche sono minime e marcate «Fluid Engine addition»
  come le altre: una è certa, il parametro `onDrawLight` disegnato fuori dall'export (3.3); l'altra, l'aggancio del
  margine, solo se serve. La forma → piano è quella di 3.7.

**Bersagli.** Il materiale è quello di iOS 27: valgono le misure di R5 dove R5 misura, quelle di R4 dove R5 dichiara
invariato, e la taratura a occhio dove non misura nessuno dei due. Scena per scena, i numeri si confrontano con `measure`.

| grandezza | bersaglio | fonte, fiducia |
|---|---|---|
| spessore del filo | 1–2% dell'altezza di una barra, **assoluto**, uguale su tasto, capsula e menu | R4 A1, alta; invariato e rimisurato in R5 (il filo scuro ha lo stesso spessore) |
| filo scuro | su fondo chiaro, **tutto il perimetro**: −20…−30% di luminanza (−45…−80 livelli al pixel); sul tondo uguale su tutti i lati | R5 M1, M4, alta |
| riflesso | chiaro, **interno**, in alto e in basso: +10…+16 sul corpo, torna al corpo in ≈0,08 H | R5 M1, M4, media (misurato su capsule; su un tondo su bianco non si distingue) |
| riflesso sopra un fondo scuro (vetro chiaro) | +26…+27 sul corpo | R5 M3, media (un'inquadratura) |
| corpo su pagina chiara | +8 su 235; +2…+5 su grigio chiaro 238 | R5 M1, M4, alta |
| corpo su bianco puro | 4–11 livelli **sotto** il bianco (243–249 su 253): il tasto è appena grigio, non più indistinguibile | R5 M4, alta |
| velo su colore saturo | ≈0,5 | R5 M1, alta (±0,04) |
| corpo chiaro su fondo scuro | 141–146 su luma 51 | R5 M3, media |
| gradiente del corpo | più scuro verso i bordi (tab bar disegnata); tondo su bianco 243 in alto e 249 in basso | R5 M4, media. Il gradiente diagonale del tondo di iOS 26 (R4 A2: 216 → 200) non è rimisurato: **a occhio** |
| ombra su fondo piatto | 2–4% al bordo, nulla a 0,2–0,25 H; sotto un tondo su bianco meno dell'1% entro 0,15 D | R5 M1, M4, alta |
| ombra dei grandi | in iOS 26 il menu ne aveva ≈7× la barra (R4 A3, media); in iOS 27 il menu non è misurato | **a occhio**, con confronto in chat |
| smerigliatura di una barra, contrasto | resta il 6–13% del contrasto di ciò che sta sotto | R5 M1: alta nel rapporto con iOS 26 (circa la metà), media nel valore assoluto |
| smerigliatura, nitidezza | i dettagli fini al 35–45% di quelli di iOS 26; in iOS 26 sotto la capsula restava il 10% della nitidezza del testo (gradiente medio 2,20 → 0,22: le parole si riconoscono come forme, le lettere no) | R5 M1, alta nel rapporto; R4 A5 |
| quanto si spande il colore del fondo | su ≈0,7–0,9 H dentro l'elemento | R5 M1, media |
| smerigliatura di menu e pannelli | non misurata in iOS 27 (in iOS 26: 13% su foto, R4 A5); non meno smerigliati di una barra | **a occhio** |
| raggio di sfocatura | non ricavabile né da R4 né da R5 | **a occhio**, sulle due misure qui sopra |
| lente | centro non distorto, piega nell'ultimo 10–15% di H (R4 A2, bassa); in iOS 27 «semmai più forte» (R5 M1) | **a occhio** |
| tema scuro | corpo 58–78 sopra un varco nero e 47–157 secondo il fondo; bordo alto +10…+25 sul corpo; nessun filo scuro visibile | R5 M3, bassa (una grafica in HD); in R4 un solo tasto. **A occhio**, con confronto in chat |
| cosa cresce con la taglia | smerigliatura e ombra sì, il filo no | R4 A4; invarianza dedotta in R5, non verificata |

Non sono più il bersaglio di serie, e restano come variante «iOS 26» delle tavole: i due archi di luce diagonali (R4 A1:
≈110° e ≈70°, +21…+53 sul corpo chiaro, e la capsula con tutti e quattro i lati accesi), il velo al 30–45%, l'ombra larga
(3,7% a 0,2 H, estesa 0,75 H). L'ombra «più forte sul testo» è adattività: in F1A si tara su fondo piatto, il resto in F2.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G | modello |
|---|---|---|---|---|---|
| F1A.1 | Nucleo a lastre con il raccordo continuo, specchi, blocchi vuoti di luce e d'ombra | `gf/GlassFieldKernel.kt`, `gf/GlassFieldGeometry.kt`, `gf/GlassLightShader.kt` e `gf/GlassShadow.kt` (solo i blocchi vuoti, poi passano a F1A.3 e F1A.4), `ui/fluid/FluidShape.kt` (funzione pura dei punti dell'angolo, lettura di `smoothing`), `test/glass/field/GlassFieldGeometryTest.kt`, `test/glass/field/ContinuousCornerFieldTest.kt`, `tools/glassbench/scenes/f1a/prova-angolo-continuo.json` | F0 | — | Fable |
| F1A.2 | Shader del corpo, quattro varianti, con l'inclusione dei blocchi di luce e d'ombra dietro `lightInBody`, sul banco | `gf/GlassBodyShader.kt`, `tools/glassbench/scenes/f1a/prova-corpo-*.json` | F1A.1 | — | Fable |
| F1A.3 | Shader della luce (filo scuro, riflessi, bagliore), quattro varianti, sul banco | `gf/GlassLightShader.kt`, `tools/glassbench/scenes/f1a/prova-luce-*.json` | F1A.1 | — | Fable |
| F1A.4 | Ombra a due maschere in sola alfa, colore dal layer; blocco dell'ombra in viaggio | `gf/GlassShadow.kt`, `tools/glassbench/scenes/f1a/prova-ombra-*.json`, `test/glass/field/GlassShadowTest.kt` | F1A.1 | — | Fable |
| F1A.5 | Ricetta e profilo, tarati con `measure` contro R5 e R4; scene e tavole **generate dalla ricetta**; in coda un solo giro di test JVM che copre anche F1A.1 e F1A.4 e scrive le scene | `gf/GlassRecipe.kt`, `gf/GlassLiquidProfile.kt`, `test/glass/field/GlassRecipeTest.kt`, `test/glass/field/trace/GlassSceneExportTest.kt`, `tools/glassbench/scenes/f1a/` (le generate), `tools/glassbench/golden/liquid/` | F1A.2–4 | G | Fable |
| F1A.6 | Innesto: `glassSurface`, `glassControlSurface`, modello e sua risoluzione pura, `GlassTint.mode`, catena degli effetti, `glassDrawInputs`, `onDrawLight`, forma → piano | `ui/fluid/GlassMaterial.kt`, `ui/fluid/FluidGlassModel.kt`, `ui/fluid/FluidGlassControls.kt`, `gf/GlassFieldEffects.kt`, `gf/GlassFieldPlan.kt`, `gf/GlassShadow.kt` (i ritocchi che l'innesto chiede al nodo: F1A.4 è già chiuso), `bd/DrawBackdropModifier.kt`, `test/glass/field/GlassModelSelectionTest.kt` | F1A.5, cancello C1 | G | Fable |
| F1A.7 | Salute delle varianti, riscaldamento, contatori di diagnostica, livello simulato per le build di debug, selezione del percorso e conta dei nodi (4.4) | `gf/GlassFieldHealth.kt`, `bd/FluidGlassDiagnostics.kt`, `bd/Platform.kt` (le due funzioni ascoltano il livello simulato), `test/glass/field/ShaderSourceLintTest.kt`, `sample/src/testDebug/…/GlassPathSelectionTest.kt`, `sample/src/testDebug/…/GlassNodeCountTest.kt`, `sample/src/androidTest/…/GlassNodeCountInstrumentedTest.kt`, il test strumentato degli shader | F1A.6 | G | Opus |
| F1A.8 | Compatibilità e `engine-wear` | `engine-wear/…/theme/FluidWearTheme.kt`, `test/compat/GlassCompatSignaturesTest.kt`, test di `GlassDefaults` | F1A.6 | G | Opus |
| F1A.9 | Galleria «Materiale»: `Classic` accanto a `Liquid`, i sei fondi di 4.6, manopole di taratura, interruttori che forzano `Classic` e il livello simulato su tutta la galleria (servono a S2) | `sample/…/material/`, `sample/…/GalleryNav.kt` (una voce) | F1A.6 | G | Opus |
| F1A.10 | Schede: `ref/componenti/vetro.md` (sezione nuova), KDoc, rigenerazione del catalogo | `ref/componenti/vetro.md`, `ref/api/` | F1A.6; il catalogo si rigenera dopo F1A.11, che aggiunge API | — | Opus (scheda), Haiku (catalogo) |
| F1A.11 | Icone nei componenti: `FluidIcon`, `FluidMetrics` con le taglie di R6, i componenti dell'engine passano a `FluidIcons` (sostituzione meccanica in `engine-ui`, `engine-ai-ui`, `engine-richtext`), la galleria fa lo stesso con le sue (è la prima app che migra, e in S2 non devono convivere due pesi nella stessa barra), icona delle azioni a 26 dp e freccia indietro a 24, icona della capsula a 26, `LocalFluidIconSize` fornita dai tasti di vetro, inchiostro monocromo del tema al posto dell'accento, margine dei tasti dal bordo a 16 dp e distanza a 8 con il titolo agganciato che li segue (`CompactTitleInset` da 76 a 84 dp); pagina «Icone» della galleria | `ui/fluid/FluidIcon.kt`, `ui/fluid/FluidMetrics.kt`, `ui/fluid/FluidScreen.kt`, `ui/fluid/FluidFloatingCapsule.kt`, `ui/fluid/FluidGlassControls.kt` (un fornitore), ogni file dei tre moduli e della galleria che nomina `Icons.…` (solo quelle righe), `sample/…/icons/`, `sample/…/GalleryNav.kt`, `test/fluid/FluidChromeMotionTest.kt` (gli inset) | F1A.6–F1A.9 chiusi, F0.8 | G | Haiku (sostituzione), Opus (componente, taglie, inset) |

F1A.2, F1A.3 e F1A.4 girano insieme dopo F1A.1, tutti sul banco e senza Gradle, con scene di prova scritte a mano
(`prova-*`). È il tratto in cui si itera di più: decine di render, nessuna build. La luce si giudica sopra il corpo: finché
il corpo di F1A.2 non c'è, F1A.3 la rende sopra il corpo della sonda `sonda-via-a`, e la tavola combinata vera è di
F1A.5. Tavole e scene portano sul vetro le icone di `FluidIcons` a 26 dp, nere o bianche (R6): altrimenti il confronto con i
ritagli di Apple giudicherebbe anche le icone. F1A.11 gira **da solo e per ultimo**: tocca molti file per poche righe
ciascuno, e nessun altro pacchetto deve scrivere negli stessi moduli mentre lavora.

**Risultati osservabili.** Un tasto da 44 dp si stacca dalla **pagina vera dell'engine** (`#F2F2F7` in chiaro, `#0D0D0F`
in scuro) e dal bianco puro per corpo, filo e ombra, sul banco; le tabelle `measure` delle scene `rif/` e `rif27-*` accanto
ai numeri di R5 e R4; un pannello grande ha l'angolo continuo e non un arco di cerchio; gli shader e i numeri di `Classic`
identici al pixel (`golden/classic/`); la selezione del percorso verde a ogni livello di API; `engine-wear`,
`engine-ai-ui` e `sample` compilano senza una riga cambiata oltre al tema dell'orologio; una lastra ferma tiene
4 nodi e 3 layer (3 e 2 senza ombra; il vetro di prima 5 e 2: misurato sul tablet); le azioni delle barre e il tasto indietro hanno icone del set, a 26 e 24 dp, monocrome, a 16 dp
dal bordo, e né i componenti dell'engine né la galleria nominano più un'icona Material.

**Come si verifica.** Banco fermo: le scene `rif27-*` e `pagina-*` per prime, poi le `rif/` di R4 tranne
`rif-bordo-scorrimento`; `measure` (contrasto **e** nitidezza per la smerigliatura) e `sheet` con
`rif/ios27/ritagli/M1_tabbar_ios26_sopra_ios27_sotto.jpg`, `T6_scheda_prominente_269_0519.jpg`,
`E1_bordo_scorrimento_alto_278.jpg`, `M3_tab_bar_scura_292_0632.jpg` e, per la variante «iOS 26» e per la lente,
`rif/ritagli/A1_bordo_di_luce.jpg`, `A3_ombra.jpg`, `A5_smerigliatura.jpg`, `A_lente_griglia_f1485_f1700.jpg`; i ritagli a
6× di bordo e angolo su ogni tavola; la scena dell'angolo continuo; le scene di oggi (`oggi-grigio`, `oggi-testo`,
`oggi-foto`, chiaro e scuro) rese con i due modelli. Movimento: `oggi-tasto` reso col materiale nuovo (pressione e
bagliore), `first` per i primi cinque fotogrammi. Test: `GlassRecipeTest`, `GlassFieldGeometryTest`,
`ContinuousCornerFieldTest`, `GlassModelSelectionTest`, `GlassPathSelectionTest`, `GlassNodeCountTest`,
`GlassCompatSignaturesTest`, tutti i test del vetro di oggi verdi senza modifiche (`GlassMaterialStateTest`,
`GlassSizeRuleTest`, `GlassPanelMaterialTest`, `GlassRimRecipeTest`…). Backlog del dispositivo: bande sul gradiente del
corpo; il filo da 2–3 px su un pannello vero, con il clip acceso; l'angolo continuo dei grandi; colori su P3; costo di una
lastra ferma (la luce si ridisegna a ogni fotogramma) e di una premuta; scatto della prima compilazione.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F1A-a | il tasto su fondo **piatto**: si legge come oggetto senza niente da rifrangere, giudicato sulle pagine vere dell'engine (`#F2F2F7`, `#0D0D0F`) e su bianco e nero puri, non sul grigio medio | 9 |
| F1A-b | il bordo è un filo, non una fascia né un alone: spessore assoluto e costante su tasto, capsula e menu; sul chiaro scuro e continuo su tutto il perimetro, con il riflesso chiaro interno in alto e in basso; sullo scuro il riflesso; nessun doppio contorno, nessuna seghettatura, e all'angolo dei grandi la curva continua dell'engine (se Alessio sceglie un'altra variante del bordo, vale la scelta scritta) | 9 |
| F1A-c | le misure del banco stanno negli intervalli di R5 (e di R4 dove R5 dichiara invariato) con fiducia alta, e fuori solo dove una scelta di gusto scritta lo dice | 8,5 |
| F1A-d | spessore con la taglia: tasto, capsula, menu, pannello sembrano lo stesso vetro in quattro spessori | 8,5 |
| F1A-e | `Classic` identico a prima e il percorso giusto a ogni livello di API (immagini `classic`, test del vetro di oggi, selezione del percorso; il disegno sotto Android 13 è NV: 4.4) | 9 |
| F1A-f | costo: non più nodi né più passate di oggi per lastra ferma | 7 |
| F1A-g | accessibilità: contrasto del testo sopra il velo nuovo non peggiore di oggi (`forSystemContrast` applicato una volta) | 7 |

**Rischi e ripieghi.** Il materiale «quasi chiaro» perde leggibilità del testo sopra (oggi la tiene una pellicola al
34–56%): il velo ha un pavimento per ruolo e il contrasto di sistema lo alza; se non basta su foto, l'inchiostro adattivo di
F2 è il rimedio vero e F1A lo dichiara come debito. Il filo di 2–3 px sfarfalla sugli angoli stretti: `aa` più largo solo
sul filo. La traduzione di `GlassOptics` scritte a mano dà un aspetto inatteso a un'app: il test di compatibilità rende le
ottiche di `engine-wear` e del Playground sui due modelli e le mette in tavola. C1 chiuso male: F1A.6 parte con il corpo a
due layer. Il raccordo a superellisse lascia mezzo pixel di scarto sui raggi più grandi: se si vede sul banco a 6× o in S2,
quelle superfici passano all'anello a riposo (3.7). Il filo scuro sopra il corpo più scuro di iOS 27 su una pagina
`#F2F2F7` rischia di leggersi come un contorno disegnato: è il punto della prima tavola, e la ragione per cui si giudica
sulle pagine vere.

**Scelte di gusto** (una tavola per scelta, a fine F1A.5, prima di F1A.6; sui sei fondi di 4.6, con i ritagli a 6× e il
confronto di Apple accanto):

| scelta | varianti |
|---|---|
| il bordo | iOS 27 (filo scuro sul perimetro e riflesso interno in alto e in basso) / iOS 26 (due archi di luce) / oggi (filetto scuro pieno sopra e sotto) |
| il velo | iOS 27 (+8 su pagina chiara, appena grigio su bianco) / iOS 26 (+15…+27) / oggi (pellicola) |
| l'ombra | iOS 27 (corta, 2–4%) / iOS 26 (larga) / oggi |
| la smerigliatura | iOS 27 (6–13% di contrasto) / iOS 26 (26%) / ancora più smerigliata |
| la lente (né R4 né R5 la misurano) | leggera / media / marcata, sulla griglia e sul testo |
| il tema scuro (quasi non misurato) | solo il riflesso / riflesso e un filo chiaro sottile / com'è oggi; velo scuro più chiaro o più profondo |
| i grandi (menu, pannelli: non misurati in iOS 27) | smerigliatura e ombra come una barra / un passo in più / due passi in più |
| tutto insieme | **una tavola finale** con la combinazione scelta, perché le tavole sopra variano una cosa alla volta e la combinazione altrimenti si vedrebbe per la prima volta in S2 |

**Scelte di Alessio (2026-11-11)**, sulle tavole di `artifacts/liquid-glass/tavole/f1a/` (rese dal banco, non dal dispositivo):

| scelta | risposta | cosa comporta |
|---|---|---|
| il bordo | **A, iOS 27**: filo scuro sul perimetro e riflesso interno in alto e in basso | è la combinazione di serie |
| il velo | **A, iOS 27**: quasi chiaro, appena grigio sul bianco | è la combinazione di serie |
| l'ombra | **B, iOS 26**: larga e morbida («anche se in realtà la differenza si nota poco») | un'eccezione a «iOS 27 dove differisce», come il bordo dello scorrimento. Con un'ombra larga la parità riposo ↔ viaggio non regge da sola (4–6 livelli di scarto, misurati in F1A.4): **va chiusa in F1B** (registrare la maschera a riposo con la stessa funzione dello shader, o più campioni del campo), ed è una prova di F1B.6. Il bersaglio dell'ombra diventa R4 A3 (3,7% a 0,2 H, estesa 0,75 H) |
| la smerigliatura | **D, iOS 26** (4,5 dp), dappertutto; scelta dopo il confronto in movimento C \| M \| D (`tavole/f1a/smerigliatura-movimento/`), «anche se questa risposta è risultata molto difficile da dare» | un'altra eccezione a «iOS 27 dove differisce»: il bersaglio della smerigliatura diventa R4 (26% di contrasto residuo), non R5 (6–13%). C («larga e mista») e M (8 dp) restano nelle manopole di debug (`frost=wide`, `frost=mid`) per riguardarle sul tablet. Con 4,5 dp la cattura sta al 73% invece del 40% (≈ 3,3 volte i pixel): costo da misurare in S2 |
| il tema scuro, bordo | **B**: riflesso e un filo chiaro sottile | l'orchestratore lo rende più deciso di come appare nella tavola (nel ritaglio di Apple il filo chiaro in alto è netto) |
| il tema scuro, velo | **A**: più chiaro | è la combinazione di serie **sui piccoli** (tasti, capsule). Sul tablet (S1-ter) lo stesso velo sui grandi dava un grigio medio e il testo secondario a 3,8:1: fogli, card, pannelli e menu prendono un velo più profondo, con un passaggio continuo fra 48 e 96 dp di lato corto (testo secondario 6,3–6,9:1 sul banco). Decisione dell'orchestratore, mostrata ad Alessio nella tavola 9 |
| la lente | media | scelta dell'orchestratore: col materiale pieno le tre varianti non si distinguono; si riapre in F1B, F3 e F5, dove si vede |
| i grandi | un passo in più | scelta dell'orchestratore: le tre varianti si distinguono poco; con l'ombra B va ritarata |
| il vetro in viaggio (limpidezza e lente) | **B**: un po' limpido (`Soft`: limpidezza 0,25, lente 0,5) | scelta di Alessio l'11 novembre 2026 sul video al rallentatore del menu «Ordina» ripreso sul tablet con l'APK di F1B.1 (`artifacts/liquid-glass/moto/f1b/dopo-f1b-1/confronti/menu-apertura-tre-livelli-*-rallentato.mp4`), fra A (smerigliato anche in viaggio), B e C (`Strong`: 0,5 / 1, sotto il vetro si legge una copia nitida del testo). A e C restano nelle manopole `travelclear`/`travelbend`. Da riguardare in F5A, quando le voci del menu entrano sfocate dentro la lente: lì il conflitto di C col testo cambia. Sulla barra i tre livelli non si distinguono |

---

### F1B · Un solo motore

**Scopo.** Far disegnare allo stesso materiale tutto ciò che oggi ha una ricetta sua: le superfici di Fluid-physics, la
goccia dei controlli, la goccia delle voci di menu, il puck della tab bar, il vetro dipinto. Alla fine un bordo solo e
un'ombra sola. **Entra**: nucleo ad anello; Fluid-physics sul materiale con 8 pezzi; luce in corpo in viaggio; ombra in
viaggio; goccia; puck e misure della tab bar (R6); vetro dipinto, scrim e notifica riallineati; test di parità e pagina
«Parità»; regole riscritte; S2. **Resta fuori**: ogni comportamento nuovo (i viaggi restano quelli di oggi, cambia cosa li
veste).

**Priorità di Alessio sul movimento (2026-11-11), valide da qui a F6.** «Attenzione maniacale»: le animazioni sono ciò
che più contraddistingue Apple, e la differenza si vede subito. Tre regole, che cambiano come si lavora da F1B in poi:

1. **I viaggi d'oro.** I preset che le app usano davvero devono essere perfetti, e sono loro che si lucidano: (a) un
   tasto che diventa due, e due tasti che si trasformano l'uno nell'altro; (b) un tasto che diventa un menu, e ritorno;
   (c) un gruppo di tasti che diventa un menu; (d) la barra fra due pagine (tasti che restano, nascono, spariscono,
   cambiano icona); (e) un tasto che diventa una barra, e la ricerca che si estende; (f) il menu contestuale da pressione
   lunga; (g) la pillola della tab bar e la tab bar che si riduce a un tasto; (h) la card che diventa finestra e il
   foglio. L'elenco si allarga solo con ciò che un'app di Alessio usa.
2. **La trasformazione universale regge, non si lucida.** `morphTo` fra forme qualsiasi (compresi `FluidForm.Poly` e
   gruppi di taglie diverse) oggi ha difetti lasciati lì perché rari. Il criterio è la **robustezza**: nessuna caduta,
   nessun valore non finito, nessun contorno che si rovescia o si autointerseca, area e baricentro senza salti, materiale
   continuo, arrivo esatto alla forma di destinazione; su una serie fissa di coppie di forme. Non si tara il gusto.
3. **Di Apple si riproduce la logica, non i fotogrammi.** I riferimenti (R4, `riferimenti.md`) dicono le fasi, gli
   ordini di grandezza e le regole (un solo superamento, il materiale che si fa limpido in viaggio, chi parte prima); il
   risultato è un motore, e si giudica per regole misurabili su ogni viaggio, non per sovrapposizione a un video.

**Il protocollo dei viaggi d'oro** (ogni viaggio, a ogni fase che lo tocca; è il contenuto dei pacchetti F1B.0 e F1B.6, e
la prova che i critici ricevono):
- **prima** di toccare il motore, il viaggio di oggi ripreso sul tablet a 120 Hz, tre ripetizioni, nei due temi, su fondo
  piatto e su fondo carico, più le varianti che rompono: interrotto e invertito al 25, 50 e 75%, ripreso al volo verso
  un'altra destinazione, tocchi ripetuti in fretta, gesto indietro a metà; da qui l'elenco dei difetti di partenza, che
  diventa la lista di accettazione;
- un **rivelatore di scatti**: per ogni fotogramma del viaggio sagoma (area, baricentro, riquadro, numero di pezzi),
  materiale (luma del corpo, del filo, dell'ombra) e passo temporale; segnala da solo ogni discontinuità oltre soglia
  (un fotogramma senza vetro, un cambio di materiale, un'ombra che compare, un pezzo che salta, un contenuto tagliato) e
  i fotogrammi lunghi; si usa uguale sul banco e sulle riprese del tablet;
- le **curve**: taglia e posizione nel tempo, con superamento, tempo al picco e tempo di assestamento contro gli
  intervalli di R4; **tutti** i fotogrammi del viaggio in un collage denso, non un campione;
- un viaggio è accettato quando il rivelatore non segnala niente in nessuna variante, le curve stanno negli intervalli (o
  fuori per una scelta scritta), e i primi e gli ultimi cinque fotogrammi, guardati uno per uno, non hanno niente di
  sbagliato. Ciò che resta fuori si scrive nella tabella dei difetti con la fase che lo chiude: niente «va bene da
  distratti».

Due pacchetti si aggiungono per questo alla tabella qui sotto: **F1B.0** (prima di F1B.1: riprese di partenza dei viaggi
d'oro sul tablet, rivelatore di scatti in `tools/glassbench/`, lista di accettazione; Opus) e **F1B.8** (dopo F1B.2: la
serie di robustezza della trasformazione universale, test puri sul motore più una pagina della galleria che le fa girare
tutte; Opus). F1B.1 resta a Fable: è il pacchetto più difficile da valutare del progetto.

**Progetto tecnico.**

- `fp/FluidPhysicsEffects.kt`: `slabGroupMorphLens` e `polyMorphLens` diventano due chiamate a `glassBody` con il nucleo
  giusto; `PhysicsRenderPlan` cresce a 8 pezzi e i suoi array alimentano `GlassFieldPlan`. `PhysicsMaterialSource`
  (`fp/FluidPhysicsMaterial.kt`) calcola una `GlassRecipe` mescolata fra partenza e arrivo (`opticsFrom`, `tintFrom`) con la
  stessa aritmetica `a + (b − a)·f` di `lerpGlassOptics`: il patto del padding resta garantito dalla regola «la sfocatura non
  supera la copertura della lente» ai due capi.
- In viaggio `lightInBody = 1`: filo e ombra seguono la sagoma per pixel, anche sui ponti (oggi sui gruppi il bordo è una
  rampa verticale approssimata, `glassRimRamp`). A riposo (`restFormNow() != null`) lo strato della luce e le maschere; una
  sagoma libera ferma (`FluidForm.Poly`, che `restFormNow()` può restituire: `fp/FluidPhysicsState.kt:425-432`) tiene la luce
  in corpo anche da ferma (3.4).
- **Riposo e viaggio devono essere lo stesso vetro in due punti in più della luce.** L'ombra: a riposo due maschere sfumate,
  in viaggio il campo valutato nello shader; il blocco in viaggio prende gli stessi due profili di caduta delle maschere
  (stessa larghezza, stesso scostamento), e la parità si misura sul banco sopra il testo e sotto un menu, dove l'ombra pesa.
  Il filo: lo shader antialiasa la maschera con `aa`, e a riposo il clip hardware resta acceso; i due antialias si
  moltiplicano proprio dove vive un filo da 2–3 px, e in viaggio il clip si spegne. Il banco non ha il clip hardware: si
  guarda in S1 (i) e in S2, e se si vede il filo a riposo si disegna mezzo pixel dentro il clip.
- La **piega di luce sui ponti** (R3 cap. 2: l'asse mediano del campo fuso fa cresta sotto l'ombreggiatura del corpo) si
  affronta qui per la prima volta: profilo dello spessore attenuato in funzione di `h` dello smooth minimum.
- Goccia (`ui/glass/interaction/GlassDrop.kt:239`, e la copia inline in `ui/fluid/FluidGlassMenuPanel.kt:525`): la faccia
  piena → lente resta com'è nella geometria e nei tempi; la lente passa a `Body1` con una ricetta `drop`
  (`gf/GlassDropProfile.kt`), e le due copie diventano una.
- Puck e riga nascosta della tab bar (`ui/fluid/FluidFloatingTabBar.kt:2347`, `:2527`): solo il materiale
  (`gf/GlassPuckProfile.kt`); il file è vendored e si tocca con il minimo di righe, marcate `LOCAL CHANGE` come le altre.
  `gooey` (`ui/fluid/FluidGooey.kt:82`) resta fino a F4B.3.
- **Misure della tab bar** (sezione 2, R6): `OpenHeight` da 60 a 62 dp (`:3262`; `ContentInset` è la somma e sale da solo di
  2 dp, `:3287`); la barra fornisce `LocalFluidIconSize` = 28 dp alle sue schede; l'icona non scelta perde l'opacità 0,6
  (`:2153`, `:2194`) e resta a inchiostro pieno: la scelta la dicono pillola e accento; etichetta a 11 sp (`labelStyle()`,
  `:3382`, oggi `labelMedium` a 13 sp). Stesse misure in `FluidTabBar` (`ui/fluid/FluidTabBar.kt:392`, dove l'icona è un
  `ImageVector` e la taglia si impone direttamente). R6 le metteva in F4B.3; stanno qui perché S2 è la prima volta in cui
  Alessio giudica il materiale sul dispositivo, e la tab bar è il vetro che si guarda di più.
- `fluidStaticGlassSurface` (`ui/fluid/FluidGlassControls.kt:315-399`), che serve a fogli e avvisi in un'altra finestra dove
  non c'è niente da catturare: i gradienti dipinti si ritarano perché a colpo d'occhio sia lo stesso vetro di iOS 27 (velo,
  filo scuro sul perimetro e riflesso interno in alto e in basso sul chiaro, il solo riflesso sullo scuro, ombra corta), con
  i numeri in `gf/GlassPaintedProfile.kt` derivati dalla ricetta e non ricopiati.
- La notifica che scala un antenato del vetro (`scaleIn(0,97)`, `ui/fluid/FluidNotification.kt:629-655`, contro
  `ref/regole.md:394`): la comparsa passa alla geometria.

**Bersagli.** Quelli di F1A sugli stessi elementi resi da Fluid-physics (R5 per il materiale; il moto è di R4, che R5
dichiara invariato senza rimisurarlo), più: materiale in viaggio limpido e
rifrangente, smerigliatura e ombra piena negli ultimi 100–150 ms (B1, media); un solo superamento del 3–6% verso il lato
lontano dal tasto, nessuna seconda oscillazione (B1, alta) sui viaggi che esistono già; molla dell'apertura smorzamento
0,65–0,75 e rigidezza 500–800 (B1, **bassa**: ordine di grandezza). R5 B11 ha rimisurato solo la salita di un menu di
trabocco (larghezza al 93% a 100 ms, altezza +1,6% al picco): compatibile con B1. Il «punto di luce forte» sulla goccia
limpida fra 33 e 67 ms (R4 B1 b) è in F5A. Tab bar: 62 dp, icona 28 dp a inchiostro pieno, etichetta 11 sp (R6: Apple
62,6 pt, sagome 21–31 pt, 10 pt; alta sulle misure in punti di iOS 27, bassa sul modello del telefono).

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F1B.1 | Nucleo ad anello; Fluid-physics sul materiale; 8 pezzi; correzione dei ponti; difetti del moto emersi in S1 | `gf/GlassFieldKernel.kt` (anello), `gf/GlassBodyShader.kt` (tutto il file: variante ad anello e ritocchi alle lastre in viaggio), `gf/GlassFieldEffects.kt`, `fp/FluidPhysicsShaders.kt`, `fp/FluidPhysicsEffects.kt`, `fp/FluidPhysicsMaterial.kt`, `fp/FluidForm.kt`, `fp/FluidPhysicsState.kt`, `fp/FluidPhysicsGeometry.kt`, `fp/FluidPhysicsLiquid.kt` | F1A, cancello C2 | G | Fable |
| F1B.2 | Bordo e ombra di Fluid-physics → luce e ombra uniche; parità riposo↔viaggio dell'ombra | `fp/FluidPhysicsRim.kt`, `fp/FluidPhysicsShadow.kt`, `fp/FluidPhysicsSurface.kt`, `gf/GlassLightShader.kt` (il blocco sull'anello), `gf/GlassShadow.kt` (blocco in viaggio), `tools/glassbench/scenes/f1b/ombra-riposo-viaggio-*.json` | F1B.1 | G | Fable |
| F1B.3 | Goccia dei controlli e delle voci | `ui/glass/interaction/GlassDrop.kt`, `ui/fluid/FluidGlassMenuPanel.kt`, `gf/GlassDropProfile.kt` | F1A | G | Fable |
| F1B.4 | Tab bar: puck e riga nascosta; misure di R6 (62 dp, icona 28 dp a inchiostro pieno, etichetta 11 sp) | `ui/fluid/FluidFloatingTabBar.kt`, `ui/fluid/FluidTabBar.kt`, `gf/GlassPuckProfile.kt`, `test/fluid/FluidFloatingTabBarLayoutTest.kt` | F1A (F1A.11 per `LocalFluidIconSize`) | G | Opus |
| F1B.5 | Vetro dipinto, scrim, notifica | `ui/fluid/FluidGlassControls.kt` (solo `fluidStaticGlassSurface`), `ui/fluid/FluidSheet.kt`, `ui/fluid/FluidNotification.kt`, `gf/GlassPaintedProfile.kt` | F1A | G | Opus |
| F1B.6 | Parità (ingressi dei tre chiamanti: 4.4), pagina «Parità» della galleria, tracce rivestite, regole e schede | `test/glass/field/GlassRecipeParityTest.kt`, `test/fluidphysics/` (gli attesi di materiale), `test/glass/field/trace/`, `sample/…/parity/`, `sample/…/GalleryNav.kt`, `ref/regole.md`, `ref/componenti/fluid-physics-motore.md`, `ref/componenti/vetro.md` | F1B.1–5 | G | Opus |
| F1B.7 | **S2** e rapporto | `artifacts/liquid-glass/sessioni/S2.md`, `stato.md` | tutti | G, D | orchestratore + Opus |

F1B.1 → F1B.2 in fila (stesso motore); F1B.3, F1B.4, F1B.5 hanno perimetri disgiunti e possono scrivere insieme, compilando
uno alla volta: ognuno ha il **suo** file di profilo, perché `gf/GlassLiquidProfile.kt` non è nel perimetro di nessuno dei
tre (le ricette nuove lo leggono, non lo scrivono).

**Risultati osservabili.** Menu Expand, menu morph, barra fra pagine, popover: stessi viaggi, materiale nuovo, luce e ombra
che seguono la sagoma anche sui ponti; pomello dell'interruttore, del cursore, pillola del segmentato e puck con la stessa
luce dei tasti; la tab bar è alta 62 dp con icone da 28 dp tutte a inchiostro pieno ed etichette da 11 sp; `PhysicsRimRenderer`,
`DropRimMesh`, `PhysicsShadowLayers`, `fluidPhysicsShadow` e le quattro sorgenti vecchie non hanno più chiamanti sotto
`Liquid` (restano per `Balanced`/`Lite` dove servono, il resto si toglie in F8.5).

**Come si verifica.** Banco fermo: `fluidphysics-gruppo-oggi` reso con i due modelli; scene nuove `f1b/gruppo-2`,
`gruppo-4`, `gruppo-8`, `ponte-stretto`, `goccia-a-meta`, `pomello`, `puck`, `ombra-riposo-viaggio-testo` e `-menu` (la
stessa lastra con l'ombra a maschere e con l'ombra nello shader, differenza con `compare`), `tabbar-misure` accanto a
`rif/icone/confronto_tabbar.png`; `golden/liquid/` aggiornate. Movimento: le tre tracce di F0 rivestite, `pair` con gli
stessi collage Apple, `curve` per superamento e istanti; `first` e `last` su ogni traccia, più le tracce con interruzione
(4.3) per F1B-d.
Test: `GlassRecipeParityTest`; `RestStateDisciplineTest`, `DropPlanTest`, `LiquidDropTest`, `GlassDropSquashTest`,
`GlassDropFaceTest` verdi (la geometria non è cambiata); gli attesi di materiale di `FluidPhysicsMaterialTest` aggiornati e
motivati; `FluidFloatingTabBarLayoutTest` con le misure nuove. Backlog → S2: lo scalino viaggio→riposo della luce e
dell'ombra; il filo con il clip acceso e spento; la piega sui ponti dal vero; il costo dell'anello a `Full` su un menu
grande; la goccia (se F0-a ha detto che il banco non la riproduce); la pagina «Parità» fotografata.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F1B-a | una lastra ferma e la stessa lastra in viaggio sono lo stesso vetro: nessuno scalino di luce, d'ombra o di filo a partenza e arrivo | 9 |
| F1B-b | i ponti fra pezzi fusi: luce e ombra continue, nessuna piega, nessuna doppia linea | 9 |
| F1B-c | tasto, pomello, puck, menu, foglio dipinto messi in fila sembrano un materiale | 8,5 |
| F1B-d | i viaggi di oggi non hanno perso niente (tempi, interruzione, annullo a metà) | 9 |
| F1B-e | costo in viaggio: non più passate di oggi a `Full` (misurato in S2) | 7 |

**Rischi e ripieghi.** L'anello con luce e ombra in corpo non sta nel fotogramma su una finestra grande: luce in corpo solo
sulla fascia (c'è già l'uscita anticipata), ombra del viaggio ridotta alla sola componente di ambiente; se non basta, il
ripiego di 3.8. I test «bit per bit» della goccia confondono geometria e materiale: si separano gli attesi prima di toccare
il disegno, in un commit suo. La tab bar vendored diverge dall'upstream: le modifiche restano dentro le due funzioni che
disegnano e nelle costanti delle misure. La tab bar più alta di 2 dp e le etichette più piccole sono un cambio visibile
in ogni app: chi ha scritto a mano 76 dp di margine resta corto di 2 (va nel CHANGELOG, F8.3); se in S2 l'etichetta a 11 sp
si legge male in italiano, torna a 12 sp con una riga in `FluidMetrics`.

**Scelte di gusto.** Dopo S2, sui video dal tablet: il superamento della goccia (com'è / più composto / quasi nullo); la
conferma sul pannello vero delle scelte di F1A; con le icone nuove, se il vetro del tasto a 44 dp sembra ancora piccolo
(44 / 46: R6 lo lascia aperto, e 46 alza la riga dei controlli).

**Chiusura di F1B (2026-11-12).** La fase è chiusa sul suo scopo: ciò che aveva una ricetta sua (superfici di
Fluid-physics, goccia dei controlli e delle voci, pillola della tab bar, vetro dipinto, notifica) lo disegna il materiale
unico, e fra fermo e in viaggio il vetro non cambia più aspetto. I viaggi d'oro **non** sono accettati col protocollo qui
sopra (0 su 18): F1B veste i viaggi di oggi senza cambiarne il comportamento, e ogni motivo ha la sua fase nella tabella
dei difetti qui sotto. Prove, in ordine: `artifacts/liquid-glass/sessioni/S2.md` (prima sessione sul tablet e tabella di
accettazione); `artifacts/liquid-glass/review/F1B/` (quattro critici, giro 0: nessun bloccante, F1B-a, -b, -d, -e sotto
il minimo); **un solo giro di correzione**, per decisione di Alessio, senza un secondo giro di critici;
`artifacts/liquid-glass/sessioni/F1B-finale.md` (la sessione finale sul tablet, che verifica il giro di correzione).
Verifica dell'orchestratore sui sorgenti finali: `engine-ui` 5.721 test, 0 falliti, 1.696 saltati (i percorsi noti e dichiarati della robustezza); `sample` 730 test, 0 falliti, 16 saltati; banco `liquid` 38/38,
`classic` 13/13.

Chiuso e provato sul tablet: nessuno scalino di velo da fermo all'apertura e alla chiusura dei menu (16 analisi, due
temi); la barra arriva e torna col suo vetro, e il disco del tasto indietro c'è sempre fra due pagine (0 ms di assenza,
erano 84–108); il segmentato cambia aspetto una volta sola; l'indice di sezione non fa scorrere la pagina; etichetta e
icona della scheda scelta leggibili a contrasto di sistema alto (etichetta da 2,9:1 a 8,8:1; l'icona corretta alla
chiusura con lo stesso inchiostro); il tasto dipinto vale quanto il vetro vero nella pagina «Parità» (240,4 contro 240,7);
lo scrim del vetro dipinto è quello deciso (12% chiaro, 20% scuro; 42% con `Classic`, che resta il dipinto della 3.x
intero); l'ombra del foglio dipinto sta attorno al foglio (alla sessione finale era disegnata in cima alla finestra:
corretta alla chiusura, `ui/fluid/FluidSheet.kt`, `paintedSheetShadow`); il compilatore degli shader del tablet accetta
tutti i programmi (3 test strumentati).

**Decisioni di Alessio alla chiusura (2026-11-12).**

- **Il collo liquido** fra due pezzi è uscito troppo breve (~25 ms, alla partenza ~75 ms ma con punte): «è da migliorare,
  ma mi va bene farlo insieme alla prossima fase per non rallentarci troppo». Diventa il pacchetto **F1B.9**, che gira
  **in parallelo a F2** (perimetri disgiunti) e anticipa la parte «collo» di F3.3.
- **Il costo delle trasformazioni grandi** (più a scatti di prima) «aspetta la fase di ottimizzazione», anche per il tasto
  che diventa pagina intera: «per ora puntiamo alla qualità». Va in **F7** coi numeri qui sotto come traguardo. Fino a
  F7 non si propongono prove di ottimizzazione.
- **Il vetro in viaggio**: B, «un po' limpido» (tabella delle scelte di F1A, ultima riga).
- **Il pomello** di interruttore e cursore a riposo è **senza filo grigio, ovunque**: scelta A di Alessio (2026-11-12), sulla
  tavola `moto/f1b/finale/per-alessio/pomello-di-serie-e-knobrim.png`, fra senza filo, col filo, e col filo solo sul
  cursore; gli era stato detto che in chiaro il pomello del cursore si stacca poco dalla pagina (1,14:1; la posizione la
  dice la pista). La manopola di debug `knobrim=on` rimette il filo.

**F1B.9 · Il collo che dura** (nuovo; Opus; parte con F2.1 e F2.4). Il collo fra due pezzi che si separano o si uniscono
vive per un tempo suo, regolato sul **tempo che manca alla posa** e non sul progresso del viaggio (oggi muore nell'ultimo
32% del progresso, `fp/FluidPhysicsEffects.kt` `physicsNeckBlend`, e con la molla dei tasti dura 3 fotogrammi); senza
punte, senza la V al primo contatto di (c); a riposo i pezzi restano separati del tutto (decisione dell'11 novembre).
Perimetro: `fp/FluidPhysicsEffects.kt` (solo il collo), `fp/FluidPhysicsGeometry.kt` (solo il collo), un file nuovo
`fp/FluidPhysicsNeck.kt` coi suoi numeri e i suoi test; `gf/GlassLiquidProfile.kt` solo nelle righe di `GlassLiquidNeck`
e solo prima che parta F2.2, che ha quel file nel suo perimetro. Bersaglio: l'ordine delle fasi di R4 B2 (d), cioè un
collo che si strozza coi lobi tondi e si rompe una volta sola, ben prima del riposo (in Apple ≈200 ms prima, fiducia
media: la clip è rallentata); come durata, almeno quella della partenza (~75 ms, che ad Alessio piaceva come animazione),
senza le sue punte. Prova: `glassmotion` sulle tracce di (a) e (c), poi le riprese di (a) e (c) nei
due temi nella sessione S3, con un rallentatore partenza | F1B | F1B.9 per Alessio.

**Esito di F1B.9 (2026-11-12, commit 71c6bb7).** Il collo vive nel tempo del viaggio (letto dallo stato della molla),
non nel suo progresso (`fp/FluidPhysicsNeck.kt`). Sul Tab S9 le divisioni durano 115–121 ms in (a) e 91–114 ms in (c),
coi lobi tondi e una rottura sola. **Scelta di Alessio: A, il collo più lungo** (`GlassLiquidNeck = 0,38`, la frazione
del tempo di viaggio a cui si rompe), contro B più breve (0,35, 76–101 ms), sui video
`artifacts/liquid-glass/moto/f1b/collo/per-alessio/`. Restano: le **riunioni** a 16–33 ms, senza più la V (i pezzi si
toccano dopo ~30 ms: allungarle vuol dire ridisegnare i tempi della fusione, F3 e F4A); le interruzioni a metà non ancora riprese sul
tablet (S3); 40 percorsi di robustezza su `uno-otto` dichiarati noti (un salto d'area dello 0,1% alla ridirezione, che
c'era già: F3.3; provato e scartato `smoothing = 0f` nella forma fotografata in volo, che ne apre 240 altri). La **banda
d'ombra** sopra e sotto la vita, che restava aperta, è chiusa col commit a33d81a.

**Difetti aperti e fase che li chiude.** Le misure sono della sessione finale; «partenza» è l'engine prima di F1B.

| difetto | misura | fase |
|---|---|---|
| collo liquido breve in (a) e (c); in (c) una V per un fotogramma al primo contatto | ~25 ms, partenza ~75 ms con punte | **F1B.9** |
| cucitura debole al contatto fra due pezzi, in (a) e (c) | 1–2 fotogrammi | F3.3 |
| ombra sotto un pannello di Fluid-physics più scura di quella dei pannelli vicini (pagina «Parità») | 230 contro 241 | F3.3 |
| robustezza della trasformazione universale: 1.696 percorsi noti e dichiarati su 3.956 (`MorphRobustnessKnownTest`): 72 anello non valido verso estremi degeneri, 538 cambio istantaneo alla ridirezione (`fp/FluidPhysicsState.kt`), 964 sola soglia d'accelerazione dell'oracolo, 56 sicura di velocità della lente, 66 posa immediata attesa; due sagome «arrotolate» in scuro (concavità 4,7–5,9%, senza incroci); rettangolo chiaro, candidato `gf/GlassShadow.kt` (maschera d'ambiente dell'anello) | nessuna caduta, tutti arrivano | F3.3 |
| costo di (c) gruppo → menu, (f) menu contestuale, (h) card → foglio: tre o quattro volte la partenza; causa misurata: la cattura a piena risoluzione della superficie in viaggio (`PhysicsLiquidCaptureScale = 1f`) | vedi F7, «Debito di costo ereditato da F1B» | **F7** |
| `Light8` riscaldato all'avvio ma mai disegnato (`gf/GlassWarmUp.kt`) | – | F7 |
| barra fra pagine: buco e lampeggio delle icone al cambio, nascita da pallina, gesto indietro; `barPieceJourney` porta 6 pezzi, non 8 (`ui/page/FluidPageMotion.kt`) | – | F4A |
| pillola della tab bar: icona ed etichetta doppie per un fotogramma a ogni cambio di scheda (c'era già alla partenza) | 1 fotogramma, ~40 px di scarto | F4B.3 |
| pillola premuta: salto di velo in un passo in scuro; etichetta sotto la pillola premuta in scuro; pillola a pressione zero non identica al riposo | +19 livelli; 2,9:1; +7…+14 livelli | F4B.3 |
| fermata a ogni cambio di scheda (la galleria ricompone la pagina; `TabPuckLeadMillis` 160): serve un aiuto dell'engine per tenere vive le pagine delle schede | 175–184 ms | chiusa in M5 (28/11): `FluidTabPages` tiene vive le schede visitate, la pagina cambia nel fotogramma del tocco e la bolla parte dopo due fotogrammi |
| ricerca (e): la barra che si apre avanza a passi irregolari (fotogrammi ripetuti); il testo del campo si legge male sul fondo carico e non entra sfocato | 20% di passi lunghi | F4B |
| menu: bagliore della pressione perso al passaggio nel clic lungo in scuro (`ui/fluid/FluidMenuLayer.kt` disegna la sagoma senza `pressState`); bordo doppio di «Ordina» nei primi ~110 ms (non diagnosticato); sottotiro alla chiusura (`FluidMenuJourney`, c'era già); alla chiusura del menu contestuale la pagina cambia velo in un fotogramma (c'era già alla partenza) | −8,5%; +17 chiaro, −15 scuro | F5A |
| notifica in uscita: due o tre contorni annidati nell'angolo; angolo quadrato dell'ombra sotto l'angolo tondo | ~60 ms; 3–6 livelli | F5B |
| tasto annidato nella notifica chiara uguale al pannello; etichetta della scheda scelta sopra una foto in scuro; debito di leggibilità di F2-e | 4,4:1 | F2: il debito di F2-e è chiuso col criterio riscritto (48 righe sopra soglia); l'annidato resta del lato del tema e passa a **F3** (chiusura di F2) |
| mezzaluna specchiata al bordo della lente (`glassCircleMap`, pendenza infinita al bordo); lente meno forte di Apple | 1,29× contro ~1,6× | F6.3 |
| il velo di contrasto della barra di navigazione di Android scurisce il fondo dei fogli: oggi lo spegne solo la galleria, serve un aiuto dell'engine | – | F3 |
| bolla della chat e compositore di `engine-ai-ui`: la galleria non li raggiunge, mai visti sul tablet col materiale nuovo | – | F2.6 non li ha raggiunti: passano a **F3.2**, col contenitore pubblico che darà loro il patto dell'inchiostro (chiusura di F2) |

**Limiti dello strumento** (da togliere prima della prima fase che deve accettare un viaggio d'oro, F3): su fondi del
tutto velati ((f), (h), Expand, pillola premuta) la sagoma non è misurata; i riposi sovrapposti di (a) e (c) non danno
salti né pezzi fuori posto; le curve non sono confrontate in automatico con gli intervalli di R4; gli scalini sotto 6
livelli non si vedono. Un rilievo della sessione finale è stato tolto dall'orchestratore dopo aver riguardato le strisce:
«la barra della ricerca alterna fra due larghezze» era la lettura delle due colonne del collage come una sola; la barra
avanza a passi irregolari, ed è la riga della ricerca nella tabella.

**Scelte di gusto previste dopo S2 e non poste.** Il superamento della goccia resta com'è e si richiede in F6.3, dove la
goccia cambia; il vetro del tasto resta a 44 dp e si richiede in F4A, con le barre nuove.

---

### F2 · Adattività e bordo dello scorrimento

**Scopo.** Il vetro sa cosa ha dietro, e la fascia in alto lascia il posto al bordo dello scorrimento. **Entra**: sonda,
schedulatore e filtro; velo, ombra e tinta adattivi; variante `Clear`; il cursore dell'utente fra trasparente e colorato;
giro chiaro/scuro dei piccoli con l'inchiostro; striscia del bordo morbido e duro **con l'aspetto di iOS 26** (decisione,
sezione 2), in alto e in basso; innesto in `FluidScreen`, `FluidCollapsingTopBar`, `FluidPageChrome`, barra ancorata;
deprecazioni. **Resta fuori**: l'adattamento uniforme di un contenitore (F3: fino ad allora ogni vetro radice gira per
conto suo); la luce del contenuto che si riversa sulle barre laterali (R1 M9: F4B.4); la fascia uniforme di iOS 27, che
non si fa.

**Progetto tecnico.**

- *Sonda* (3.9). `GlassProbeNode` (`gf/GlassProbe.kt`) è un nodo a sé accanto a `drawBackdrop`, con lo stesso `Backdrop`:
  non si aggancia a `refreshCapture`, perché una sorgente che si ri-registra non fa ricatturare nessuno
  (`bd/DrawBackdropModifier.kt:749-772`). La svegliano tre cose: la **revisione della sorgente** (un contatore su
  `LayerBackdrop` che `LayerBackdropNode` incrementa quando ri-registra il layer, `bd/backdrops/LayerBackdropModifier.kt:104-110`,
  con un elenco di ascoltatori), lo **spostamento relativo**, e una cadenza bassa e fissa per le sorgenti che non sono
  registrazioni. Nessuna chiede una cattura in più. L'avviso arriva durante il disegno della sorgente: lascia un segnale in
  un canale a un posto e basta; una coroutine del nodo chiede a `GlassProbeScheduler` (puro: cadenza massima 100–150 ms,
  silenzio durante un lancio veloce, niente letture senza eventi) se leggere, registra la miniatura solo se è cambiata la
  geometria, legge con `toImageBitmap()` (sospensiva: fuori dal disegno), e pubblica `GlassBackdropStats(luminanza,
  varianza, colore)` come stato di snapshot. Sospesa sotto una soglia di `FluidGlassQuality`.
- *La statistica separa testo e fondo piatto?* Prima di scrivere il nodo, una prova sul banco
  (`tools/glassbench/probe_stats.py`): la miniatura a 8×8 e a 16×16, calcolata come la calcolerà l'engine (stessa riduzione,
  stessa formula), sulle scene `rif-capsula-testo`, `rif-capsula-piatto`, su un menu alto 900 px sopra il testo e su una
  foto. Se la varianza non distingue il testo dal piatto (una miniatura che media bene lo cancella), l'ombra «più forte sul
  testo» prende un'altra misura (energia dei gradienti della miniatura a 16×16) o si riduce al ruolo, e lo si scrive.
- *Filtro* (`gf/GlassAdaptiveFilter.kt`, puro): media mobile esponenziale, due soglie distanti, permanenza minima, uscita
  come bersaglio animato. Punti di partenza da R3 cap. 3 (costante di tempo 150–250 ms; soglie attorno a 0,45 e 0,62;
  permanenza 300–500 ms): sono **ipotesi da tarare in S3**, non misure.
- *Giro* (R4 B6, alta): ritardo 130 ms, corpo in 300 ms, inchiostro in 500–700 ms passando per un fotogramma a contrasto
  zero. L'inchiostro è un `LocalContentColor` fornito dal vetro (`FluidGlassAppearance`), animato.
- *Inchiostro monocromo* (deciso: sezione 2). Da F1A.11 le icone delle azioni non sono più `primary`: leggono l'inchiostro
  dall'ambiente, ed è quello del tema. Qui diventa **adattivo**: il vetro fornisce `LocalContentColor` dal proprio lato,
  animato; l'accento resta all'azione principale; un `tint` scritto dall'app resta quello dell'app.
- *Cursore dell'utente* (R5 M2): `LocalFluidGlassPreference`, da 0 (ultra trasparente) a 1 (del tutto colorato), di serie
  0,5. Muove insieme diffusione e velo, e soprattutto la diffusione (R5: fra i due estremi il velo cambia poco). Una riga
  facoltativa in `fluidAppearanceSection` (`ui/fluid/FluidAppearance.kt:366`), come c'è già per `glassEnabled`: l'engine
  disegna il cursore e chiama `onGlassPreferenceChange`, il valore lo conserva l'app (nessun campo nuovo nelle
  impostazioni dell'engine).
- *Striscia* (3.10). Altezza e rampa dai numeri di R4 B7 in unità di H = altezza dei tasti della barra: è l'aspetto di
  iOS 26. Sopra ci stanno tasti col materiale di iOS 27: una coppia che Apple non ha mai mostrato, da giudicare a occhio.
- *Innesto.* `FluidTopBarGlass` (`ui/fluid/FluidScreen.kt:1361`) sotto `Liquid` diventa `FluidScrollEdge(edge = Top,
  exports = barGlass)`: resta l'export per i tasti e resta `LocalGlassBackdrop` combinato. `calculateGlassIntensity`
  (`:1153`) resta: decide quando la striscia c'è (appare «solo quando un elemento fissato si sovrappone al contenuto che
  scorre»: R1 E1). In basso nasce l'equivalente, guidato dalla presenza di una barra, di una capsula o della tab bar. La
  barra ancorata pesa la striscia fra le due pagine come oggi pesa la fascia (`ui/page/FluidPageAnchoredBar.kt:136-150`).

**Bersagli.**

| grandezza | bersaglio | scheda, fiducia |
|---|---|---|
| giro dei piccoli | ritardo 130 ms, corpo in 300 ms (quasi tutto nei primi 200), icona al 90% a 600 ms, un fotogramma a contrasto zero | R4 B6, alta; non rimisurato in R5 (invarianza dedotta) |
| soglia del giro | in iOS 26 il vetro piccolo gira quando lo scuro copre il 70–85% dell'elemento (R4 A6, media: clip sintetica, ±10 punti); in iOS 27 una barra chiara sopra una foto a luma 51 **non** gira (R5 M3, un'inquadratura) | **a occhio**, in S3, con confronto in chat |
| corpo del vetro scuro | iOS 26: 22 su nero puro, 45 su fondo 28–50 (R4 A6, alta); iOS 27: 58–78 sopra un varco nero (R5 M3, bassa: una grafica in HD) | **a occhio**: vale la scelta sul tema scuro fatta in F1A |
| i grandi | non girano: da 143 a 48 su nero in ≈1,5 s; il velo segue la quota di nero (61 / 89 / 111) | R4 A6, alta; non rimisurato |
| inchiostro | scuro 14–20 sul vetro chiaro, chiaro 236 sul vetro scuro | R4 A6, alta |
| ombra sopra il testo | in iOS 26 18% contro 3,7% su fondo piatto (×4,9), stessa forma e stesso scostamento (R4 A3, alta). In iOS 27 l'ombra su fondo piatto è 2–4% e **sul testo non è misurata** (R5: nessuna scena adatta) | **a occhio**: tavola «quanto si rinforza» |
| tinta | tonalità fissa; luminosità 100% su bianco, 58% su nero | R4 A7, alta; non rimisurata, API identica (R5) |
| tasto tinto: bordo e ombra | in iOS 26 il filo è più chiaro e meno saturo del corpo e l'alone prende il suo colore (R4 A7); in iOS 27 il filo dei tasti è scuro e il tasto tinto non è misurato | **a occhio**; l'ombra del colore del tasto è già possibile (colore dell'ombra dal filtro del layer, 3.5) |
| `Clear` | nessuna smerigliatura; oscuramento 35% sotto (HIG, R1 M2; documentazione invariata in R5) | R1 D; l'aspetto a occhio su R4 A5 |
| cursore dell'utente | di serie a metà; estremo colorato: resta ≈9% dell'intervallo di luma, nessuna forma, velo 0,57–0,71; estremo trasparente: ≈28%, il testo si legge piegato dalla lente, velo ≈0,5 | R5 M2, **bassa** (gli stati non hanno lo stesso fondo; Apple ha ritoccato l'estremo trasparente nella beta 5) |
| bordo morbido: contrasto del testo | pieno da 0,95 H sotto i tasti; 50% a 0,43 H; 20% al bordo basso dei tasti; 8% al centro; 3–5% sopra | R4 B7, alta (iOS 26, per decisione) |
| bordo morbido: velo verso il colore del fondo | 36% a 0,17 H, 22% a 0,4 H, 13% a 0,6 H, 6% a 0,85 H, 0 a 1,1 H | R4 B7, alta |
| su contenuto scuro | scurisce: ≈0,8 del valore al bordo basso dei tasti | R4 B7, **bassa** (indiretta). In iOS 27 la fascia schiarisce (R5 E1): non vale qui |
| bordo duro | fascia uniforme (contrasto 1%), taglio in meno di 0,2 H | R4 B7, media; non rimisurato su iOS 27 |
| in basso | in iOS 26 sfuma **senza sfocare** (R1 E1, osservato, fonte secondaria); in iOS 27 nessuna conferma: l'unico indizio dice «nessun effetto visibile» (R5 E1, bassa) | **a occhio** |
| stile `Automatic` | è il bordo morbido di iOS 26, **per decisione**. La fascia uniforme di iOS 27 (R5 E1, alta: dalla cima a 0,21 D sotto i tasti, taglio ≤0,025 D, velo 0,62–0,81, σ ≈ 0,13 D) non si fa | sezione 2 |
| tasto di vetro sopra la striscia | Apple lo mostra solo sopra la fascia di iOS 27 (corpo −13…−24 rispetto alla fascia, filo −88…−98: R5 M4, media); sopra il bordo morbido non esiste | **a occhio** |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G | modello |
|---|---|---|---|---|---|
| F2.1 | Sonda, schedulatore e filtro; revisione delle sorgenti; prova della statistica sul banco | `gf/GlassProbe.kt`, `gf/GlassProbeScheduler.kt`, `gf/GlassAdaptiveFilter.kt`, `bd/backdrops/LayerBackdrop.kt` e `bd/backdrops/LayerBackdropModifier.kt` (contatore di revisione e ascoltatori, marcati «Fluid Engine addition»), `test/glass/field/GlassProbeSchedulerTest.kt`, `test/glass/field/GlassAdaptiveFilterTest.kt`, `sample/src/androidTest/…/GlassProbeInstrumentedTest.kt`, `tools/glassbench/probe_stats.py` | F1B, cancello C5 | G | Fable |
| F2.2 | Materiale adattivo: velo, ombra, tinta `Colored`, `Clear`, cursore dell'utente e sua riga nelle impostazioni d'aspetto; tipo `FluidGlass` | `gf/GlassRecipe.kt`, `gf/GlassLiquidProfile.kt`, `gf/GlassBodyShader.kt`, `ui/fluid/FluidGlass.kt`, `ui/fluid/FluidGlassAdaptive.kt`, `ui/fluid/FluidAppearance.kt`, `test/glass/field/GlassRecipeTest.kt` | F2.1 | G | Fable |
| F2.3 | Giro e inchiostro: lato per superficie, colore del contenuto adattivo (le icone lo leggono già da F1A.11) | `ui/fluid/GlassMaterial.kt` (`isDarkSurface` e consumatori), `ui/fluid/FluidGlassControls.kt`, `ui/fluid/FluidFloatingCapsule.kt`, `ui/glass/interaction/GlassInteraction.kt` | F2.2 | G | Fable |
| F2.4 | Striscia del bordo: shader, nodo, API | `gf/GlassScrollEdgeShader.kt`, `ui/fluid/FluidScrollEdge.kt`, `LICENSES/Haze.md`, `tools/glassbench/scenes/f2/bordo-*.json` | F1B, cancello C4 | G | Fable |
| F2.5 | Innesto nelle schermate e deprecazioni | `ui/fluid/FluidScreen.kt`, `ui/fluid/FluidCollapsingHeader.kt`, `ui/page/FluidPageAnchoredBar.kt` (barra ancorata e `FluidPageChrome`, che sta lì), `test/fluid/FluidChromeMotionTest.kt`, `test/fluid/FluidScrollPhysicsTest.kt` | F2.3, F2.4 | G | Fable |
| F2.6 | Galleria, tracce (`giro`, `bordo`), schede | `sample/…/adaptive/`, `sample/…/GalleryNav.kt`, `test/glass/field/trace/`, `ref/componenti/vetro.md`, `ref/componenti/schermata.md` | F2.5 | G | Opus |

F2.4 non dipende dall'adattività e parte insieme a F2.1: lavora sul banco e chiede Gradle solo alla fine, per compilare il
Kotlin nuovo (la regola di 6.0 vale anche per lui). Con loro parte **F1B.9, il collo che dura** (chiusura di F1B): perimetro
in `fp/`, disgiunto da tutta F2 salvo le righe di `GlassLiquidNeck` in `gf/GlassLiquidProfile.kt`, che tocca solo prima
di F2.2; le sue riprese entrano in S3. Modelli: la colonna qui sopra è del piano iniziale; per la regola dell'11 novembre
(«meno Fable») i pacchetti di F2 partono con Opus 5.5 al massimo sforzo, e Fable resta per ciò che si rivela più difficile. `FluidScreen.kt` lo tocca solo F2.5. La pagina della galleria di F2.6
ha anche la prova «bianco → nero»: un vetro fermo sopra un fondo che cambia colore senza muoversi.

**Risultati osservabili.** Una capsula che passa da una foto chiara a una scura gira corpo e icone con ritardo e
dissolvenza, senza sfarfallare sullo scacchiera sintetico; lo stesso giro avviene sotto un vetro **fermo** quando è lo
sfondo a cambiare; un pannello grande scurisce senza girare; l'ombra si rinforza sul testo quanto scelto; un tasto tinto
resta del suo colore su bianco e su nero; il cursore porta il vetro da quasi limpido a lastra del colore del fondo; in
`FluidScreen` non c'è più una fascia di vetro: il
testo si scioglie nel colore del fondo sotto i tasti, in alto e in basso; sotto API 33 e sotto `Classic` c'è ancora la
fascia.

**Come si verifica.** Banco fermo: `rif-bianco-nero`, `rif-tinta`, `rif-capsula-testo` contro `rif-capsula-piatto`,
`rif-bordo-scorrimento` con `measure` (inviluppo del contrasto e velo ai cinque punti di R4 B7), `sheet` con
`rif/ritagli/A6_chiaro_scuro.jpg`, `A7_tinta.jpg`; la sonda di R3 `sonda-bordo-scorrimento` come controprova (maschera
d'alfa = immagine doppia). Movimento: traccia `giro` (una serie di luminanza che riproduce 6:52–6:53) con `curve` contro la
tabella di B6; traccia `bordo` (scorrimento a passi) contro B7. Non c'è un collage Apple dedicato a B6 (R4 lo dice): il
confronto è numerico più il ritaglio A6. Per il cursore: `rif/ios27/ritagli/M2_cursore_tre_stati.jpg` accanto ai tre stati
resi. `probe_stats.py` con la sua tabella (testo contro piatto). Test: `GlassProbeSchedulerTest` (una revisione senza alcuna
cattura produce una lettura; niente eventi, niente letture; cadenza massima), `GlassAdaptiveFilterTest` (gradino, rampa,
scacchiera, rumore attorno alla soglia), `FluidChromeMotionTest` e `FluidScrollPhysicsTest` adattati;
`GlassProbeInstrumentedTest` scritto qui e fatto girare in S3 (taglia e coordinate fisse, sfondo bianco → nero e ritorno).
Backlog → S3: la prova «bianco → nero» dal vero; sfarfallio su contenuto vero;
frequenza sostenibile con tre o quattro contenitori; costo della striscia doppia in un lancio; la tenuta a 100 ms su una
striscia così sottile.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F2-a | il giro chiaro/scuro: mai uno scatto, mai uno sfarfallio, mai due giri in meno di ~1 s sullo stesso vetro; un'icona sotto 3:1 solo dentro la finestra di un giro (≈600 ms) e l'uscita simmetrica all'entrata. *Riscritto alla chiusura (2026-11-16): diceva «mai un'icona illeggibile per più di un fotogramma», che il giro misurato su Apple (B6: un fotogramma a contrasto zero, icona al 90% solo a 600 ms) non rispetta per costruzione* | 9 |
| F2-b | il bordo dello scorrimento: nessuna immagine doppia, nessun disegno dei campioni, nessuna riga dove finisce | 9 |
| F2-c | tempi del giro e profilo del bordo contro B6 e B7 | 8,5 |
| F2-d | i grandi non girano: scuriscono in continuo; il lato segue lo sfondo anche quando il vetro è fermo e cambia solo ciò che ha dietro | 8,5 |
| F2-e | leggibilità di testo e icone sul vetro in ogni stato del giro (contrasto misurato agli estremi). **Debito ereditato da F1A, misurato in F1A.8** (`artifacts/liquid-glass/bench/f1a-8/contrasto.md`): a contrasto di sistema standard il velo nuovo, col solo lato del tema, legge peggio di oggi il testo sopra i fondi opposti (tema chiaro su nero: flottante 4,92 → 3,76, modale 5,26 → 3,79; tema scuro su grigio medio: modale 5,63 → 3,72). F2 lo chiude col lato e l'inchiostro adattivi: **il rapporto inchiostro/corpo non è peggiore di oggi su nessun fondo del campione**, con la stessa tabella rifatta. Se non ci arriva, il ripiego è un pavimento del velo per ruolo (su nero tornerebbe a 4,70 / 5,03 / 5,37, col velo sui colori saturi a 0,52–0,56 contro lo 0,5 di R5). *Riscritto alla chiusura (2026-11-16): **ogni riga del campione sopra 4,5:1, e le righe che scendono rispetto a prima sono dichiarate**. Consegnato: 48 righe sopra soglia, minimo 5,04:1 (`artifacts/liquid-glass/bench/f2-g1/contrasto.md`); scendono, restando sopra, la capsula su nero in scuro (14,81 → 10,18), il menu su foto in chiaro (6,37 → 5,26), il pannello (6,38 → 5,04)* | 7,5 |
| F2-f | costo: la sonda non gira quando niente cambia; la striscia sostituisce la fascia, non si somma | 7 |

**Rischi e ripieghi.** Sfarfallio che nessuna isteresi doma (R3 rischio 5): il giro vale solo per vetro fermo sopra contenuto
fermo, e durante lo scorrimento il lato resta quello dell'ultimo riposo. `toImageBitmap()` blocca o costa troppo (C5): il
ripiego scelto in F0. La striscia a due passate non regge 2560 px (C4): tre sfocature native incrociate. La statistica
della miniatura non separa testo e piatto: l'ombra adattiva si riduce al ruolo (lo dice la prova sul banco, prima del
codice). Una sorgente che non è una registrazione cambia senza avvisare: per quelle c'è solo la cadenza fissa, e il ritardo
massimo del giro è quella cadenza. Il filo scuro dei tasti sopra il contenuto dissolto del bordo morbido pesa troppo: sopra
la striscia `rimDark` si attenua con il velo locale, come variante da scegliere.

**Scelte di gusto.** Bordo morbido: profilo di R4 / più corto / più lungo; velo verso il colore del fondo (Apple) / più
neutro. Il tasto di iOS 27 sopra il bordo di iOS 26: filo pieno / attenuato. Giro: tempi di R4 / più svelto; soglia: restia
come in R5 M3 / pronta come in R4 A6. Ombra sopra il testo: ×4,9 come iOS 26 / a metà / nessun rinforzo. Tema scuro del
vetro che ha girato: come la scelta di F1A / più profondo. Il cursore: come si presentano i due estremi. Bordo in basso:
sfuma senza sfocare / nessun effetto.

**Scelte di Alessio sul bordo dello scorrimento (2026-11-12)**, sulle tavole di `artifacts/liquid-glass/tavole/f2/bordo/`
(rese dal banco, coi ritagli di Apple accanto; da riguardare sul tablet in S3):

| scelta | risposta |
|---|---|
| profilo del bordo morbido | **A**: quello misurato su Apple (R4 B7), né più corto né più lungo |
| in basso, sotto barra e tab bar | **A**: il contenuto sfuma senza sfocarsi, come iOS 26 (`FluidScrollEdgeBottomAutomatic = FadeOnly`) |
| verso che colore si scioglie il contenuto | il colore del fondo della pagina, come Apple (proposta dell'orchestratore: «va bene») |
| risoluzione della cattura della striscia | **piena** (proposta dell'orchestratore: «va benissimo, molto meglio»); la metà resta una leva di F7 e alla densità del tablet esce dalle tolleranze di R4 B7 |

**Correzione di Alessio dopo aver visto il bordo sul tablet (2026-11-12, sera).** Sulle catture a schermo intero del
Tab S9 (`artifacts/liquid-glass/sessioni/f2-5/per-alessio/`): «quanto è spinto il colore bianco e nero in base al tema
di sistema: vorrei che fosse molto leggero, come su Apple, ora invece è spintissimo». Le tavole del banco su cui
aveva scelto il profilo erano ritagli attorno ai tasti: la zona pesante restava fuori. Regola da qui in avanti: **veli
e dissolvenze si scelgono su catture del tablet a schermo intero**. Misura nuova su Apple (WWDC25 219, la stessa foto
mentre sale sotto la barra, f17040–f17140): con la barra chiara il velo verso il bianco dietro i tasti è **32–39%**
(39% a −1,0 H, 37% a −0,7, 32% a −0,4), 26% al bordo basso dei tasti, 18% a +0,2 H, 10% a +0,4, 5% a +0,7, 2% a +1 H;
quando la foto **riempie la barra** non c'è velo bianco: la barra gira e la foto scurisce a ×0,70–0,72. Il tetto di 0,7
del primo profilo non veniva da nessuna misura di iOS 26. Scelta sulla tavola a quattro livelli dal tablet
(`…/velo/tavola-velo.png`): **B, tetto 0,36 in alto e in basso** (la C, a metà, gli piaceva di più sulle catture
mostrate, ma teme sia un effetto di quelle), **con un cambiamento**: «il velo è progressivo, un po' come il blur: adesso
in pochi pixel passa da niente a tutto e su tinta unita si vede troppo, mentre sul testo va bene; è anche il motivo
per cui su iOS è variabile, in base al contenuto dietro». Quindi: curva della foto (f17074), lunga oltre 2 H, liscia e
con pendenza zero all'attacco, **su ogni contenuto** (subito dopo ha precisato: «anche nel testo, se la fai più dolce va
bene»: nessuna curva diversa per il testo, quella di R4 B7 resta solo nella manopola `edgecurve=text`); lo scurimento
×0,7 sopra una foto scura che riempie la barra. Sostituisce la riga
«profilo del bordo morbido: A» della tabella qui sopra per ciò che riguarda il velo; la sfocatura resta quella.

**Scelte di Alessio sul materiale adattivo (2026-11-12)**, sulle tavole di `artifacts/liquid-glass/tavole/f2/adattivo/`
(rese dal banco; da riguardare sul tablet in S3):

| scelta | risposta |
|---|---|
| ombra sopra il testo o una foto | **A**: si rinforza come in iOS 26 (×4,9 dalla trama che la sonda misura; tetto 0,45 sulla somma delle alfa) |
| tasto tinto: bordo e ombra | **C, «iOS 26»**: alone del colore del tasto e filo chiaro (l'orchestratore proponeva B, il solo alone). È un'eccezione al filo scuro di iOS 27 scelto per gli altri tasti: vale solo per i tasti tinti |
| `Clear` | **B**: oscuramento fisso del 35%, come indica Apple; quello che segue lo sfondo resta nella manopola `cleardim=follow` |
| il cursore dell'utente, i grandi che scuriscono | mostrati senza chiedere una scelta: si giudicano sul tablet |

**Scelte di Alessio dopo S3 (2026-11-13).** Sulle riprese dal tablet di `artifacts/liquid-glass/sessioni/s3/per-alessio/`
ha lasciato le quattro scelte alla proposta dell'orchestratore («per le scelte lascio tutto come hai deciso te»):

| scelta | risposta | di serie dopo il giro di correzione |
|---|---|---|
| velocità del giro | **C**: più svelto di B6, con un'attesa breve prima di girare, a condizione che scacchiera e caso veloce non oscillino; altrimenti la stessa velocità con 200 ms | `GlassFlipTimings.Swift` con **200 ms**: la condizione non ha retto (caso veloce, quattro corse: con 100 ms la tab bar fa 60 giri e 34 doppi, con 200 ms 12 e 6; sulla scacchiera nessun giro con nessuna delle due) |
| soglia del giro | **A**: 0,45 / 0,62 | invariata |
| profondità del piccolo girato | **B**: più profondo | `darkveilalpha` 0,39 (≈43/255 sul nero); vale anche per il vetro scuro dei piccoli in tema scuro |
| profondità dei grandi | **B**, come Apple: `darklargealpha` 0,89 (48 sul nero pieno, 89 al 47%) | **0,63, scelta di Alessio sul tablet (2026-11-16)** fra 0,5 / 0,63 / 0,89 (`artifacts/liquid-glass/sessioni/f2-chiusura/per-alessio/profondita-grandi-tavola.png`): corpo sul nero 27 / 34 / 48, testo secondario 7,45 / 6,87 / 5,69:1 misurati sui pixel. Con 0,89 schiarivano anche fogli e card del tema scuro, effetto che non gli era stato mostrato in S3 |
| cosa fa il vetro mentre scorri: `live` / `rest` / `ahead` / a copertura | delegata all'orchestratore, sulle riprese del giro di correzione | **`live` con permanenza di 1 s** (decisione dell'orchestratore, 2026-11-16). `rest` era la proposta sulle riprese di G1, ma la sessione di chiusura coi valori finali l'ha smentita: tiene il lato sbagliato fino a ≈8 s dopo un'inversione (titolo bianco a 1,8:1 sul chiaro) e ≈2 s uscendo da un riquadro scuro. `live` con 400 ms fa doppi giri (tab bar 8 giri / 4 doppi, tasti 10 / 7 in 10 s nel caso veloce), contro il criterio F2-a riscritto; la permanenza di 1 s li toglie. Il titolo sulla striscia scende sotto 3:1 per 2,8–4,4 s su 17 in tutte e due le varianti, a episodi di 150–430 ms (dentro la finestra di un giro): lo chiude F4A (riga sotto). Riprese: `sessioni/f2-chiusura/per-alessio/mentre-scorri/` |

**Esito del giro di correzione (2026-11-16, commit 5c93992).** Un solo giro, per decisione di Alessio, senza un secondo
giro di critici: G1 sull'engine (`artifacts/liquid-glass/review/F2/correzione-G1.md`), G2 sui documenti (commit
e6d15f8). Verifica dell'orchestratore sui sorgenti finali: `engine-ui` 5.925 test, 0 falliti, 1.654 saltati; `sample`
742, 0, 16; banco `liquid` 38/38 (12 golden scuri rifatti per `darkveilalpha` 0,39, gli altri al bit), `classic` 13/13
al bit; `check_docs` OK. Chiusi in codice e test: i grandi inseguono lo sfondo senza ripartire da fermo (`GlassChase`;
sul tablet, con la fascia che copre tutto il foglio, corpo a 56 in 0,70 s, prima 110 in 1,27 s) e il loro contenuto
cambia tema al punto di pari contrasto; in tema scuro la barra in alto ospita titolo e tasti con una decisione sola
(sul tablet i tasti girano insieme, otto volte negli stessi istanti) e le icone della barra di stato la seguono nei due
versi; `ProvideFluidChrome` non posa più nodi (lo scrittore di riserva è `Modifier.fluidChromePages()`, API nuova); il
menu aperto da un tasto girato nasce dal suo stato (sul tablet nessun lampo chiaro); il cursore dell'utente arriva a
Fluid-physics, alle gocce, al vetro dipinto e alla pillola della tab bar; movimento ridotto immediato, anche con la
scala di sistema a zero; `GlassBackdropState.notifyChanged()` (API nuova) per le sorgenti che non avvisano;
`FluidScrollEdge` tiene il posto quando non si disegna. I 66 test rossi a metà giro non erano regressi (62 voci note
della robustezza in più per il salto d'alfa fra piccoli e grandi a 0,39 / 0,5; 4 test legati ai valori di serie).

**Chiusura di F2 (2026-11-16).** La sessione di chiusura sul tablet (`artifacts/liquid-glass/sessioni/f2-chiusura/`,
APK `f2-g1`) ha chiuso ciò che il giro di correzione aveva lasciato da vedere. **Nessun regresso di costo**: a tablet
freddo, 24 corse alternate, la scena `scorrimento` fa 1235 fotogrammi in 10 s contro 1234 di `s3`, lenti 2,15% contro
3,31%, GPU a 6 ms; gli 86–87 fps delle riprese di G1 erano il caldo (a freddo, con l'APK finale, 112–120). Riposo: zero
fotogrammi in 8 s su sei pagine. Cursore: a 1 le forme dietro si leggono appena (`frostColored` non va allargato).
Movimento ridotto: tasti e tab bar girano in un fotogramma, il foglio non insegue. Menu da un tasto girato: nessun lampo.
Uscita della barra scura da un riquadro chiaro: titolo sotto 3:1 per 150–433 ms a ogni uscita, un tratto solo, dentro
la finestra di un giro. Restano due valori di serie da portare nel codice (`darklargealpha` 0,63, permanenza 1 s:
pacchetto dopo F3.2c, coi golden toccati) e i difetti qui sotto. **Metodo**: la temperatura della batteria non dice se il
tablet è freddo (27 °C di batteria con la superficie a 40 °C e lo stato termico già a 1); le misure di costo aspettano lo
stato termico 0 e la superficie a 35 °C o meno (vale per F7).

**Difetti aperti e fase che li chiude.**

| difetto | misura | fase |
|---|---|---|
| costo dello scorrimento del vetro nuovo sopra le foto | lenti liquid 19–26% contro classic ~12% (Tab S9, a freddo; F2.5b e S3 uguali) | **F7**, «Debito di costo ereditato da F2» |
| il titolo della barra in alto sulla striscia, mentre la lista scorre su riquadri chiari e scuri alternati: sotto 3:1 a episodi (decide il lato della striscia, che gira con un giro) | 2,8–4,4 s su 17 s di prova sintetica, episodi di 150–430 ms | **accettato da Alessio (2026-11-16)**: «il passaggio di tema degli elementi è abbastanza veloce; se per un secondo non è visibile pace, è un caso limite e nessuno vuole leggere il titolo in così poco tempo». Non si lavora più: le energie vanno ai passaggi dei tasti fra le pagine e ai movimenti |
| l'etichetta del tasto tinto sopra una foto | 3,90:1 su foto scura in tema chiaro, 3,20:1 su foto chiara in tema scuro | F6.4 (stili dei tasti) |
| `FluidGlassMenuButton` su fondo scuro e un'azione della barra con menu a barra girata: non ripresi (nessuna scena in F2) | – | F5A |
| il bordo in basso con movimento ridotto: con la scala di sistema a 0 lo scorrimento automatico della galleria salta, quindi non giudicabile da una ripresa | – | sessione S3, a mano |
| lo specchio del banco non ha la ricetta del pop-up: i numeri dei grandi non si leggono dal banco | banco 110 / 110 / 69 / 27, tablet 116 / 83 / 70 / 27, Apple 111 / 89 / 61 / 48 al 25 / 47 / 74 / 100% di nero | F3 |
| i golden del banco sono tutti di F1: nessuna scena prova giro, grandi o bordo | – | F3 |
| la trama della sonda conta un bordo netto come testo (l'ombra si rinforza sopra un riquadro a tinta unita) | – | F3, con la sonda del contenitore |
| tasto annidato nella notifica chiara uguale al pannello (da F1B); gli annidati restano del lato del tema | – | F3, adattamento uniforme del contenitore |
| nessun contenitore pubblico col patto dell'inchiostro (`FluidGlassPanel` proposto da F2.3b, o `Modifier.fluidGlass`); `Clear` senza consumatori; le superfici di `engine-ai-ui` restano del tema finché non c'è (`artifacts/liquid-glass/review/F2/G1-inventario.md`: card e dock poi scuriscono, barre, tasti e pillole poi girano) | – | **F3.2** (anche `Clear` in galleria) |
| `glassSurface(falloff = FadeDown)` scritta da un'app resta la fascia `Classic` anche sotto `Liquid` | – | F4A |
| campo di ricerca aperto dal tasto troppo alto | – | F4B, modello leggero |

**Limiti dichiarati, senza fase.** A metà copertura nessun inchiostro regge le due metà di un grande: è un limite che ha
anche Apple. `Classic` in tema scuro sopra una foto chiara ha i tasti in testa a 1,85:1: con `Classic` e sotto Android 13
il vetro non si adatta, per decisione (sezione 2), ed è scritto nelle schede. Un'app che cambia lo sfondo senza che la
sorgente lo sappia (un layer suo, uno scorrimento da codice) deve chiamare `notifyChanged()`: accorgersene da soli a costo
zero a riposo non si può.

---

### F3 · Piano flottante e geometria

**Scopo.** Il meccanismo unico da cui escono tutte le trasformazioni: contenitore, identità, spaziatura. Chi scrive l'app
dichiara cosa c'è; il piano decide chi si fonde, chi nasce da chi, chi compare. Più le forme concentriche, che servono alle
barre. **Entra**: logica del piano; `FluidGlassContainer` e i suoi modificatori; palco e passaggio di consegne; collo che
si strozza; comparsa per lente; contenuto che si sfoca e si incrocia; unione; adattamento uniforme; forme concentriche e
misure; S3. **Resta fuori**: barre, menu, fogli (F4–F5), che ne sono i clienti.

**Progetto tecnico.**

- *Registro.* Ogni `Modifier.fluidGlass` dentro un contenitore si iscrive come pezzo: riquadro, raggi, variante di vetro,
  `id`, `unionId`, transizione. È `FluidBarPiece` con più campi; `glassControlSurface` continua a iscriversi allo stesso
  registro (oggi lo fa per la barra ancorata, `ui/fluid/FluidGlassControls.kt:195-202`), e non più solo se è una capsula.
  Il registro dice anche, per ogni pezzo, a quale grappolo appartiene e qual è il riquadro del grappolo: F4A dà un `id` ai
  gruppi della barra, F5A chiede al registro il gruppo del tasto che apre il menu, e nessuno dei due scrive nel piano.
- *Ordine dei modificatori.* `fluidGlassId`, `fluidGlassUnion` e `fluidGlassTransition` valgono per il `fluidGlass` che li
  **segue** nella stessa catena; scritti dopo non hanno effetto, e in debug lo dice un avviso. È contratto: sta nel KDoc,
  nella scheda e in un test.
- *Adattamento uniforme.* Lato e inchiostro li decide il contenitore, con una sonda sola sul riquadro del grappolo più
  grande: i pezzi li ricevono e non sondano (3.9). È qui, e non in F2, che «una barra gira tutta insieme» diventa vero.
- *Quando qualcosa cambia.* Il contenuto è già al suo posto d'arrivo (invariante 23: non si stira mai). Il piano confronta
  lo stato di prima e quello di adesso: stesso `id` → stesso pezzo che si sposta e cambia forma; `id` nuovo entro `spacing`
  da un pezzo esistente → **nasce da lui** (`MatchedGeometry`; dopo F3.11–F3.12: il vetro si accende e aspetta, il vicino,
  il «donatore», rincula un poco e va per primo verso il suo posto, e chi nasce ne è rilasciato con una molla che supera
  il posto, gonfio, col contenuto che rimbalza con lui; sui tempi delle clip di Apple a tempo vero); `id` nuovo più
  lontano → **comparsa per lente** (`Materialize`); pezzi senza `id` → accoppiati per lato e posizione come fa oggi
  `barPieceJourney`. Poi un viaggio di Fluid-physics guidato da fuori fra i due gruppi
  (`driveExternally`, `fp/FluidPhysicsState.kt:176`), sul palco.
- *Collo.* Fusione e divisione passano per un collo che si assottiglia mentre i lobi restano tondi. Il raggio di fusione
  efficace scala già col varco con segno (`effectiveBlendRadius`, `slabMinGap` in `fp/FluidPhysicsGeometry.kt`): si tara
  perché la rottura cada dove dice R4, e si portano le tre correzioni di Haze (R3 cap. 2): rifrazione attenuata sui ponti
  sottili, fusione attenuata nella sovrapposizione, ottica non calcolata dalla taglia del layer allargato.
- *Comparsa.* `materialize` 0→1 con un filo di scala nella geometria (la sagoma parte più larga) e il simbolo che si
  condensa; l'opacità del corpo non entra mai.
- *Contenuto.* Chi esce si sfoca e svanisce, chi entra arriva sfocato e si fa nitido, incrociandosi al massimo della
  sfocatura; il contenuto con la stessa chiave nei due stati non si tocca. Sfocatura con `RenderEffect` sul layer del
  contenuto (API 31+), dissolvenza semplice sotto.
- *Concentricità.* `FluidConcentricShape(minimum)`: raggio = raggio del contenitore − distanza dal suo bordo, mai sotto il
  minimo. Il contenitore si dichiara con `Modifier.fluidContainerShape` (un `ModifierLocal`); i modificatori dell'engine che
  ricevono la forma la risolvono al layout; `rememberFluidConcentricRadii(minimum)` dà gli stessi raggi a chi disegna da
  sé (iOS 27). Una forma concentrica risolta è una forma ad angoli tondi come le altre: il piano la riceve già risolta
  (3.7). `FluidMetrics` c'è da F1A.11 con le taglie di R6; qui si completa: 12 dp fra due gruppi, passo di 44 dp delle
  icone dentro un gruppo, margine della capsula dai bordi, bersaglio minimo 48 dp (l'engine è già sopra i 44 pt di Apple).

**Bersagli di R4.** R5 dichiara invariati contenitore, identità, unione e transizioni del vetro (documentazione invariata,
nessuna clip nuova): l'invarianza è dedotta, non rimisurata.

| grandezza | bersaglio | scheda, fiducia |
|---|---|---|
| fusione e divisione | collo che si strozza, lobi tondi, rottura ≈200 ms prima del riposo; prima un collo, un fotogramma dopo l'altro | B2 (d), media (clip rallentata: vale l'ordine delle fasi, non i tempi assoluti) |
| capsule che cambiano larghezza | in continuo; superamento finale ≤1,3%; rientro iniziale di ≈0,2 H prima di allargarsi | B2 (c), media |
| cambio di contesto, durata | 270–330 ms sul telefono; 430 ms per le icone. *Corretto alla chiusura di F3 (F4A.5b, orologio vero): 270–330 ms è il tondo che sembra formato e lo scambio delle icone; il bordo si posa a ~535 ms a vista (`FluidMotion.PlaneResizeMillis`)* | B2 (a, c), alta |
| icone | sfocate e incrociate in 200–330 ms; al massimo della sfocatura a 67–133 ms; chi resta nei due stati non si sfoca. *Corretto alla chiusura di F3 (F4A.5b): in una capsula che cambia forma l'icona che resta si ammorbidisce (σ 0,11–0,15 della sagoma a 133 ms, nitida a ~300); di serie «morbido, come Apple», scelta di Alessio del 17 novembre. Resta nitida un'icona uguale in un vetro che non cambia forma* | B2, alta |
| comparsa | 430 ms; contorno 8–10% più largo all'inizio; simbolo da 2× a 1×; opacità del corpo ferma | B3, media |
| scomparsa | 470 ms: simbolo via in 130 ms, rifrazione a zero entro 400 ms, poi il contorno | B3, media |
| carattere del cambio di contesto | durante il viaggio il vetro **schiarisce** e il tondo si gonfia di ≈10% | B2, descritto nel contenuto della scheda senza una curva: **a occhio** (è il materiale limpido in viaggio di 3.6 più il rigonfiamento della geometria) |
| distanza di fusione di serie | **non documentata** (R1 C1: esempi Apple 40 e 20 pt) | scelta di gusto |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F3.1 | Logica del piano, pura: registro, grappoli (con identità e riquadro), accoppiamento, classificazione, palco, `planeJourneyFrame` con interruzione | `gf/GlassPlane.kt`, `test/glass/field/GlassPlaneTest.kt` | F1B | G | Sol |
| F3.2 | Contenitore, modificatori e loro ordine, palco, passaggio di consegne, adattamento uniforme (una sonda per contenitore) | `ui/fluid/FluidGlassContainer.kt`, `ui/fluid/FluidGlass.kt` (il modificatore), `ui/fluid/FluidGlassControls.kt` (iscrizione al registro), `gf/GlassProbe.kt` (la sonda del contenitore) | F3.1, F2 | G | Fable |
| F3.3 | Movimento del campo: collo, correzioni dei ponti, comparsa | `gf/GlassBodyShader.kt`, `gf/GlassLightShader.kt`, `gf/GlassFieldKernel.kt`, `fp/FluidPhysicsGeometry.kt`, `tools/glassbench/scenes/f3/` | F1B, F3.1 (le tracce) | G | Fable |
| F3.4 | Contenuto che si sfoca e si incrocia | `ui/fluid/FluidGlassContentTransition.kt`, il suo test | F3.1 | G | Opus |
| F3.5 | Forme concentriche, `rememberFluidConcentricRadii`, misure dei gruppi in `FluidMetrics` | `ui/fluid/FluidConcentricShape.kt`, `ui/fluid/FluidShape.kt`, `ui/fluid/FluidMetrics.kt`, `test/fluid/FluidConcentricShapeTest.kt` | F1A.11 (il file delle misure) | G | Sol |
| F3.6 | Galleria «Piano flottante», tracce, scheda nuova | `sample/…/plane/`, `sample/…/GalleryNav.kt`, `test/glass/field/trace/`, `ref/componenti/piano-flottante.md` | F3.2–4 | G | Opus |
| F3.7 | **S3** e rapporto | `artifacts/liquid-glass/sessioni/S3.md`, `stato.md` | tutti | G, D | orchestratore + Opus |

F3.1 e F3.5 sono logica pura e possono partire durante F2. F3.3 lavora sul banco con le tracce di F3.1, e per questo ne
dipende.

**Risultati osservabili.** Nella galleria, con un `if` e nessuna animazione scritta: un tasto diventa due, due capsule si
fondono e si dividono, un tasto compare per lente, tre viste formano una sagoma sola; le icone si incrociano sfocandosi; a
riposo ogni grappolo ha la sua cattura e nei primi e negli ultimi cinque fotogrammi del viaggio non c'è un salto; una
barra di tre vetri sopra una foto che cambia gira tutta nello stesso fotogramma.

**Come si verifica.** Banco fermo: `f3/ponte-*` (collo a cinque larghezze), `f3/comparsa-*` (la sonda `sonda-comparsa` di R3
rifatta col materiale vero), `f3/unione`. Movimento: `uno-due` e `divisione` con `pair` contro
`rif/collage/B2_select_done_f9029-9076.jpg` e `B8_divisione_tasto_tinto_f30440-30500.jpg` (che R4 segnala inquadrato male:
vale solo per l'alone); `contesto-capsule` contro `B2_barra_contesto_16m02_f28855-28890.jpg` con `curve` sulle larghezze;
`comparsa` contro `B3_comparsa_play_f5397-5420.jpg` e `B3_comparsa_play_f5290-5400_ogni2.jpg`; `first` e `last` su tutte
(F3-b giudica i primi e gli ultimi cinque fotogrammi); `uno-due-interrotto` e `divisione-interrotta`, le stesse tracce con
un cambio di stato a metà (4.3), per F3-f; `comparsa-su-testo` e gli ultimi 150 ms di `uno-due` a 6× per l'immagine
doppia di `w`. I confronti con i collage Apple usano i fotogrammi presi dal video e allineati su `t0` (4.3), non la griglia
già montata. Test: `GlassPlaneTest`, `FluidConcentricShapeTest`, un test Robolectric in `sample/src/testDebug` che cambia lo
stato di un contenitore e controlla che i pezzi si accoppino come dichiarato e che l'ordine dei modificatori sia quello del
contratto. Backlog → S3: il passaggio riposo↔palco; la piega sui ponti; il costo di un palco con 4 e con 8 pezzi; la
comparsa su una foto vera; un viaggio sopra un contenuto che scorre (la cattura del palco si rinfresca ogni 110 ms).

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F3-a | il collo: si strozza e si rompe come un liquido, senza pieghe di luce né gradini | 9 |
| F3-b | passaggio di consegne riposo↔palco invisibile nei primi e negli ultimi cinque fotogrammi | 9 |
| F3-c | le icone si sfocano e si incrociano; quella comune resta nitida | 8,5 |
| F3-d | l'app scrive solo lo stato: nessuna animazione, nessun riquadro, nessun `id` oltre a quelli che dichiara | 9 |
| F3-e | il piano decide bene da solo: nasce dal vicino giusto, compare per lente quando è lontano, non incrocia i pezzi | 8,5 |
| F3-f | interruzione: uno stato che cambia a metà viaggio riparte da dove si trova (invariante 16) | 8,5 |
| F3-g | adattamento uniforme: i pezzi di un contenitore girano insieme, nello stesso fotogramma, con una sonda sola | 8,5 |

**Rischi e ripieghi.** Il passaggio di consegne si vede: palco permanente per i contenitori sottili (3.7). I pezzi stanno
in una lista pigra o cambiano taglia per il testo: il piano legge i riquadri al posizionamento e rimanda il viaggio di un
fotogramma se l'arrivo non è ancora misurato. Più di 8 pezzi: divisione del grappolo, dichiarata. L'accoppiamento senza `id`
sbaglia: la scheda dice di dare gli `id`, e la galleria mostra il caso. La mescola `w` è una dissolvenza, non una
sfocatura intermedia: durante la comparsa e negli ultimi 100–150 ms di un viaggio il testo sotto può apparire doppio per
qualche fotogramma; se si vede a 6×, `w` segue una curva più ripida (il tratto ambiguo dura due fotogrammi) o il raggio
della sfocatura scende insieme a `w`, pagando il costo solo in quel tratto. Il palco tiene la cattura e la rinfresca ogni
110 ms: sopra un contenuto che si muove la rifrazione andrebbe a scatti, quindi durante uno scorrimento il palco ricattura
a ogni fotogramma (lo fa già la lastra ferma) e il costo si misura in S3.

**Scelte di gusto.** Distanza di fusione di serie (stretta: si fondono solo quando si toccano / media / larga: fusi già a
riposo quando sono vicini). Quanto si strozza il collo prima di rompersi. Scala iniziale della comparsa (8–10% di R4 /
meno).

**Scelte di Alessio (2026-11-16)**, sulle tavole del banco di `artifacts/liquid-glass/sessioni/f3-3/per-alessio/` (tre
varianti affiancate, Apple sotto):

| scelta | risposta |
|---|---|
| distanza di fusione di serie | **media, 16 dp** (`FluidGlassContainerDefaults.Spacing`, `PhysicsPlaneFusionDp`): si fondono in viaggio, a riposo i pezzi distinti restano separati (decisione dell'11 novembre); i pezzi dichiarati con `fluidGlassUnion` sono una sagoma sola anche a riposo. In più, parole sue: «con incitamento agli utilizzatori dell'engine a sfruttare l'unione in blocchi di tasti quando appropriato»: la scheda `piano-flottante.md` e `regole.md` lo raccomandano con un esempio (F3.2c), le barre dell'engine dichiarano i loro blocchi con l'unione (F4A.2), e il controllo d'adozione lo segnala (F9) |
| quanto si strozza il collo | **spesso** (esponente 1/2; l'orchestratore proponeva 2/3): il collo resta largo e si spezza netto; resta il collo lungo, A, 0,38 |
| scala iniziale della comparsa | **1,09**, la misura di R4 B3 |

**Il carattere del viaggio (F3.9) e le scelte di Alessio (2026-11-16).** Sulla tavola di S3 Alessio ha scritto «ci
azzeccano ben di poco, manca la luce, il blur, il testo appare subito». Le misure di F3.9
(`artifacts/liquid-glass/sessioni/f3-9/misure.md`) correggono la riga «carattere del cambio di contesto» dei bersagli: il
vetro **non** diventa più limpido; nel render Select → Done diventa un blocco bianco luminoso (probabilmente la luce del
tocco che riempie il vetro), nelle clip dell'interfaccia vera non schiarisce; il **rigonfiamento è +15–17%** a metà viaggio
in tutte le clip (non ≈10%). Scelte di Alessio sulla tavola dal banco:

| scelta | risposta |
|---|---|
| luce del vetro nei cambi del piano | **a metà, col rigonfiamento di Apple, più la luce del dito**: quando il cambio parte da un tocco sul vetro, la luce della pressione lo riempie e lo accompagna nel viaggio (come nell'interfaccia vera di Apple). Menu e Fluid-physics fuori dal piano restano «un po' limpidi» (scelta B di F1B) |
| quando si rompe il collo | **com'è oggi** (verso metà viaggio), pur sapendo che in Apple i pezzi restano uniti da colli sottili fino a ~90% del viaggio |

**Altre scelte di Alessio durante F3 (17–18 novembre)**, sulle tavole del tablet accanto ad Apple:

| scelta | risposta |
|---|---|
| la vita della goccia che nasce dal vicino | **«C corretta»**: profonda come in Apple, si stringe senza riaprirsi fino alla rottura; collo «spesso» e rottura «com'è oggi» restano (`sessioni/esplora-vita/`) |
| l'alone del vetro in viaggio senza tocco | **0,15** (`GlassJourneyGlowQuiet`), fra 0,04, 0,10 e 0,15 (`sessioni/s5bis-f3/`) |
| l'icona che resta in un gruppo che cambia forma | **morbida, come Apple** (di serie; `gallery.tune barkeep=sharp` per la nitida) |
| il gesto indietro | **D1 confermato** sul gesto completo accanto alla variante che segue il dito (S7): i tasti aspettano il rilascio che conferma |

**Chiusura di F3 (2026-11-18).** Le sessioni sul Tab S9 S4, S5, S5bis, S5ter e S7 (`artifacts/liquid-glass/sessioni/`)
hanno seguito i giri di correzione fino a non vedere più difetti del piano. L'ultima, S7, è sugli APK `f3-rif4` (commit
`f490f12`). In S7 passano:
- la tinta che confluisce, che sfuma nel raccordo con una stella sola;
- il varco di «Indietro» nelle inversioni ogni 150 ms;
- la scritta che torna a «Salva» dal suo stato;
- il rilascio del tasto premuto, con passi massimi di 4,71 dp in debug e 3,76 in bench (soglia 6);
- il dock dell'Assistente;
- le icone che restano;
- un solo cuore e una sola matita fra pagine.

Il crash al ritorno di pagina, un ciclo di RenderNode in `FluidChromePageWriter`, è chiuso da `bb8f0e3`: 190 s di giro
continuo senza chiusure. Il costo a freddo di `uno-due` è di 1294 fotogrammi in debug con il 3,40% lenti, e di 1319 in
bench con lo 0,99% lenti (S5ter, tre corse alternate a stato termico 0).

**Voti finali** (debug / bench, soglia fra parentesi):

| voce | voto | prova |
|---|---|---|
| F3-a | 9 / 9 (9) | due nati: una rottura per collo in otto nascite (S5ter) |
| F3-b | 9 / 9 (9) | rilascio entro 6 dp (S7); la scritta sta nel vetro e torna dal suo stato |
| F3-c | 8,5 / 8,5 (8,5) | S5; icona che resta morbida per scelta |
| F3-d | 9 / 9 (9) | S5 |
| F3-e | 8,5 / 8,5 (8,5) | ponte con un vicino fermo e tinta che confluisce chiusi in S7 |
| F3-f | 8,5 / 8,5 (8,5) | S5bis; inversioni del testo in S7 |
| F3-g | **7** / 8,5 (8,5) | in debug il giro tiene 50–100 ms (S5); nella bench va: il debito è di costo, va a F7 |

**Debiti e fase che li chiude.**

| debito | misura | fase |
|---|---|---|
| la partenza senza tocco: dal cambio di stato al primo fotogramma del palco | mediane 54–77 ms (obiettivo ≤ 20); P1 (il primo fotogramma ripete t=0) e P2 (alleggerire i campi del viaggio, `flownBounds`, 76–88% del costruttore) da provare | **F7** |
| il giro chiaro/scuro in debug (F3-g) | tenute di 50–100 ms in debug; bench 10–44 ms | **F7** |
| passi alle ripartenze | 25–33 ms | **F7** |
| `glassSourceRedraws` da montare in `GlassMaterial` | – | **F7** |
| il palco che resta fino al mezzo pixel, con la coda lunga di Apple | ~850 ms di palco per un viaggio | **F7** (scelta: si tiene la coda intera di Apple) |
| il costo delle scene grandi | `molti` 6,5%, contesto 5,8% di lenti a freddo (S5) | **F7** |
| un vetro nato ancora invisibile risponde al tocco | – | **F6**, con il controllo nel tasto |
| il gradino di mezzo pixel della messa a fuoco | – | **F6.4** |
| la selezione in «tinta»: il fondo precede l'accento del glifo | ~90 ms (S7) | **F4A.4** |
| i tre puntini fra Note e Nota | 1,23 px di escursione ottica (S7; S6 16,03) | **F4A.4** |
| il movimento ridotto della barra: dissolvenza sul posto | in S6 i viaggi restano interi | **F4A.4** |
| il contrasto dell'inchiostro sotto la luce del dito | – | **F4A** |
| il primo fotogramma del push; il bordo della pagina che salta nel pop in volo | push 21,4% di lenti in debug, 3,95% in bench; bordo 377 → 558 px in 9,7 ms | **F4A.7** |

**Limiti dichiarati.** Nell'allargamento la capsula resta senza scritta 50–80 ms finché la frase lunga non ci sta. È una
scelta: un ritaglio leggibile sarebbe peggio, e in Apple il cambio Select → Done ha una fase illeggibile più lunga. Il lean
della pressione (0,05 della deriva) è sotto la risoluzione della ripresa: verificato a occhio, non misurato.

---

### F4A · Barre dichiarate in alto e fra pagine

**Scopo.** Le azioni di una barra smettono di essere composable liberi e diventano un modello: gruppi, spaziatori, azione
principale, badge, ruoli. Con il modello, un cambio nella stessa pagina e un cambio di pagina si trasformano da soli.
**Entra**: modello e risoluzione delle posizioni; DSL `toolbar`; resa della barra in alto sul piano; tasto indietro e Chiudi;
azione principale tinta; badge; titolo e sottotitolo; trabocco con priorità; il **tipo** della ricerca e il suo posto nella
barra; viaggio fra pagine per `id`; barra che si ritira; il push che si lascia interrompere senza salti (R1 V1). **Resta
fuori**: barra in basso, **comportamento** della ricerca, tab bar (F4B); menu dal gruppo (F5A).

**Indicazioni di Alessio sui tasti delle barre (2026-11-11), che questa fase deve rispettare.** A parole sue: oggi molti
tasti dell'interfaccia sono «ancorati alla pagina» (entrano ed escono con lei), mentre devono «shiftare in maniera
intelligente»: i tasti dipendono dalla pagina, ma durante la navigazione **restano al loro posto e si trasformano** in
quelli della pagina di arrivo. I suoi esempi, che diventano casi di prova:
1. da una pagina con un solo tasto (i tre pallini) a una con i tre pallini **e** un secondo tasto separato: il tasto che
   c'è resta, quello nuovo nasce da lui (o accanto a lui) con una trasformazione, non con un'entrata di pagina;
2. due tasti che restano due ma **cambiano icona**: il vetro non si muove, le icone si scambiano in modo fluido; Apple
   lo fa con una sfocatura in movimento (l'icona che esce si sfoca e si sposta, quella che entra arriva sfocata e si
   mette a fuoco), non con una dissolvenza;
3. **il gesto indietro predittivo**: un'animazione lasciata a metà è brutta, quindi i tasti **non cambiano finché
   l'azione non è confermata**: durante il trascinamento la barra resta quella della pagina corrente (la pagina sotto
   si vede, i tasti no), al rilascio che conferma parte la trasformazione intera, all'annullo non succede niente. Va
   mostrato ad Alessio sul video accanto alla variante che segue il dito, perché ha detto «probabilmente»;
4. **tutte le combinazioni**: i modi in cui un tasto può stare in una pagina (da solo, in un gruppo, con testo, azione
   principale tinta, indietro, chiudi, nel trabocco) incrociati fra pagina di partenza e di arrivo. Per ogni
   combinazione si sceglie **la trasformazione più naturale per chi guarda** (chi diventa chi, chi nasce da chi, chi si
   limita a scambiare l'icona), e la si scrive come regola del modello, non come animazione di una pagina;
5. un uso maggiore dei **tasti collegati fra loro** (più icone in un vetro solo): è il raggruppamento di serie di questo
   modello.
E un metodo: **osservare come Apple usa la sfocatura e la sfocatura di moto** per rendere naturali i cambi, non solo
nelle icone («ne fanno un uso davvero massiccio»), e portarla nelle regole dell'engine. La ricerca **R7**
(`ricerca/sfocatura-e-cambi.md`) la studia sui fotogrammi di riferimento e sulla documentazione di Apple e scrive la
**matrice dei casi** del punto 4: è l'ingresso di F4A.1 (le «differenze» fra due modelli) e di F3.4 (la grammatica
delle icone), e ciò che non sta in questa fase lo assegna alle altre (titoli, ricerca, menu, tab bar).

**Cosa ha trovato R7 (2026-11-11), e cosa cambia nel progetto qui sotto.** `ricerca/sfocatura-e-cambi.md`: 32 righe di
matrice, sei casi disegnati, 10 regole del contenuto e 17 del modello; le prove in `artifacts/liquid-glass/ricerca/r7/`.
1. **La sfocatura di Apple nei cambi è uniforme, non di moto** (σx ≈ σy su otto icone, anche su una che si sposta di
   36 px mentre si sfoca; fiducia alta): è sfocatura uniforme più scala leggera (1 → 0,9), opacità, e il vetro che
   cambia forma sotto. Niente shader direzionale. Numeri: σ massima ≈ 0,15 dell'altezza dell'icona (3,6–4,4 dp) a
   200–234 ms; le due icone convivono 70–100 ms; la nuova è nitida a ≈ 430 ms (300–330 ms sul telefono); chi nasce senza
   predecessore parte da scala 0,75; la tinta entra dentro la sfocatura, a ≈ 130 ms. **Si sfoca solo ciò che cambia
   identità**: ciò che resta, resta nitido anche se si sposta in fretta. → F3.4.
2. **Fra pagine i tasti si trasformano sul posto con un tempo loro**, non col progresso della pagina: oggi il morph
   segue il dito (`FluidPageAnchoredBar.kt:460`). Serve un viaggio che parte col tocco (o al rilascio confermato) e
   riprende da dove si trova. → F4A.3, F4A.6.
3. **Un tasto nuovo nasce dal fianco del vicino, con un collo che si rompe** (≈ 400 ms nel push della sessione 256),
   non da un seme sul proprio centro (`seedAt`, `FluidPageMotion.kt:497`). Accoppiamento: `id`, poi ruolo, poi simbolo,
   poi ordine dall'esterno. → F3.1, F3.3, F4A.1.
4. **Lo scambio di icone di oggi ha un buco** (a metà viaggio tutte e due sotto 0,15 di opacità) **e fa lampeggiare
   anche le icone uguali**, perché le due pagine disegnano due righe sovrapposte: serve una barra disegnata dal modello,
   un elemento per `id`. → F4A.3, F3.4.
5. **Il colore è contenuto**: la tinta cambia dentro la finestra della sfocatura, e l'azione principale non si raggruppa
   mai (un gruppo si divide quando una sua azione diventa principale). → F1B (il viaggio mescola anche la tinta del
   corpo), F3.4, F4A.2.
6. **Gesto indietro**: nella demo di UIKit (sessione 284, Note) i tasti restano quelli della pagina in cima per tutto il
   trascinamento e si trasformano solo al rilascio che conferma: **è la proposta di Alessio**; l'engine oggi fa il
   contrario.
**Risposte di Alessio alle domande D1–D4 (2026-11-11, sera: «va bene così» sulle opzioni consigliate)**, da mostrare
comunque in video quando si costruiscono, perché possa cambiarle vedendole:
- **D1 · gesto indietro**: i tasti **aspettano la conferma**; durante il trascinamento resta la barra della pagina in
  cima, al rilascio che conferma parte la trasformazione intera, all'annullo niente;
- **D2 · la stessa icona in due vetri diversi**: **resta nitida e scorre con il suo vetro** (si sfoca solo ciò che
  cambia identità);
- **D3 · un tasto nuovo**: **nasce dal fianco del vicino, con il collo liquido**; se non ha un vicino, per lente sul
  posto;
- **D4 · cambio di scheda** con tasti diversi in alto: **come un cambio di stato**, i tasti si trasformano sul posto,
  senza un verso. **Non visto in nessun
riferimento**: cambio di scheda, chiudi ↔ indietro nei fogli, il trabocco, il tema scuro, il movimento ridotto, un gesto
fermato a metà: per quelli serve una registrazione da un iPhone vero (elenco nel documento) o una scelta.

**Progetto tecnico.**

- *Modello* (puro): lista di elementi con `id`, posizione semantica, ruolo, priorità. La risoluzione produce gruppi per lato
  secondo le regole di R1 B1: i tasti con icona condividono un vetro; un tasto di testo, l'azione principale, conferma e
  chiusura hanno il proprio; uno spaziatore fisso spezza un gruppo, uno flessibile spinge e separa; `sharedBackground =
  false` toglie il vetro; se non ci stanno, escono prima gli elementi a priorità più bassa (`Low`, poi `Automatic`, poi
  `High`: R5 B11, documentato), ciò che sta in `overflow { }` è sempre nel menu «Altro», e `PinnedTrailing` resta a destra
  finché la ricerca non è attiva. Il menu «Altro» è un menu normale.
- *Ricerca: chi possiede cosa.* Il tipo `FluidSearchSpec` e i suoi enum nascono **qui**, in F4A.1 (`ui/fluid/FluidSearch.kt`,
  solo dichiarazioni), perché la DSL di F4A.2 li nomina e deve compilare. F4A.2 aggiunge il parametro `search` a
  `FluidScreen` e `search(spec)` allo scope, e li porta tutti e due a un punto solo, `FluidToolbarSearchSlot`
  (`ui/fluid/toolbar/FluidToolbarSearch.kt`), che in F4A posa il `FluidSearchField` di oggi così com'è. F4B.2 riscrive
  **quel file** e il campo (posizioni, da tasto a campo, vicini, tastiera) senza riaprire `FluidScreen.kt` né la DSL.
- *Resa.* Ogni gruppo è un pezzo del piano (una capsula con dentro le icone) con un `id` suo, derivato dagli `id` dei suoi
  elementi, che il registro del piano espone (serve a F5A); le icone si disegnano con `FluidIcon` a 26 dp, il passo dentro
  il gruppo è di 44 dp e fra due gruppi ci sono 12 dp (`FluidMetrics`, R6). Ogni elemento ha la sua chiave di contenuto:
  quando il modello cambia, i gruppi cambiano larghezza in continuo e le icone si incrociano sfocandosi, senza che la pagina
  scriva altro. `FluidTopBarActions` (`ui/fluid/FluidScreen.kt:1454`) resta per lo slot `actions` di oggi; se la pagina
  passa `toolbar`, vince `toolbar`.
- *Fra pagine.* `FluidPageBarSpec` (`ui/page/FluidPageBar.kt:30`) porta anche il modello; `FluidBarJourney` accoppia per
  `id` e solo in mancanza per lato; cade il limite «solo capsule, al più 6 coppie» (`ui/page/FluidPageAnchoredBar.kt:428`).
- *Tasto indietro e Chiudi*: chevron e X in un tondo di vetro, gruppo a sé; l'azione di conferma è una spunta tinta, da
  sola, a destra.
- *Titolo.* Il titolo grande che scorre col contenuto e si aggancia c'è già (`FluidTitleMorphState`); si aggiunge il modo
  dichiarato e il sottotitolo sotto il titolo agganciato.
- *Barra che si ritira* (iOS 27, R5 V5). `FluidChromeController` c'è. `barMinimize = Automatic` ritira la barra **solo**
  quando la ricerca è in posizione principale, come in iOS 27; `OnScrollDown` e `OnScrollUp` la ritirano sempre, `Never`
  mai. Titolo e tasti non escono scivolando in blocco: traslano con lo scorrimento e intanto si sfocano e svaniscono (la
  stessa grammatica delle icone di F3.4); il campo di ricerca resta, si ferma sotto la barra di stato e passa dallo stile
  del contenuto al vetro. Di serie il contenuto risale nello spazio liberato (`barMinimizeAdjustsInsets`). In iOS 27 sopra
  il campo fissato si forma la fascia uniforme; qui c'è il bordo morbido di F2: a occhio.
- *Il push che si lascia interrompere* (R1 V1). Oggi un gesto indietro o un pop che arriva durante un push lo fa finire di
  colpo e riparte da zero: `beginDrag` nel ramo che non è una ripresa chiama `finishNow()` e mette `travelPx = 0f`
  (`ui/page/FluidPageHostState.kt:451-459`), e `beginPop` fa lo stesso (`:293-315`). Ma push e pop misurano la stessa corsa
  (`travelPx` va da `exitTravel()` a 0 nel push e da 0 a `exitTravel()` nel pop, sulla stessa pagina in cima): quando la
  pagina che sta entrando è quella che il gesto o il pop portano via, la corsa e la velocità si **tengono**, cambia solo il
  verso (`opening`), e le voci che `finishNow` teneva in vita restano vive fino al riposo. Dove apertura e chiusura non
  disegnano lo stesso fotogramma alla stessa corsa (`pageFrame` dipende da `opening`, `:237`), la ripresa parte dalla corsa
  di chiusura che dà la stessa traslazione; se una transizione non lo permette, finisce l'apertura come oggi, e lo si
  dichiara per nome.

**Bersagli.** Quelli di F3 sul cambio di contesto (B2 a, b, c), più:

| grandezza | bersaglio | fonte, fiducia |
|---|---|---|
| tre icone → una | la capsula si chiude da sinistra verso l'icona che resta fra 67 e 267 ms; cerchio formato a 267–333 ms | R4 B2 (b), alta |
| capsula che si allarga | il bordo sinistro rientra di 0,19 H prima di allargarsi; la larghezza supera il riposo dell'1,3% a 600–900 ms. *Corretto alla chiusura di F3 (F4A.5b, orologio vero): il rientro è il trascinamento del vetro intero, 0,155 H; il rigonfiamento è +13,5% a 200 ms* | R4 B2 (c), media |
| regole d'uso | al più tre gruppi, una sola azione principale a destra, simboli e testo mai nello stesso gruppo | R1 B1–B10, documentato |
| trabocco | tre livelli di priorità, «sempre nel menu», «fissato a destra»; composizione osservata su iPhone: indietro, un tondo, un gruppo di tre, il tasto «…» | R5 B11, documentato e osservato |
| menu di trabocco | un menu normale: larghezza al 93% a 100 ms, altezza al massimo a 100 ms con +1,6% | R5 B11, media (coda non misurata); compatibile con R4 B1 |
| barra che si ritira | titolo e tasti sfocano e svaniscono in 170–230 ms seguendo lo scorrimento; il campo resta e diventa vetro | R5 V5, media: lo scorrimento della clip è programmato, col dito i tempi seguono il gesto |
| barra che ritorna | il campo lascia il vetro a 200–270 ms; titolo dalla sfocatura al nitido in ≈300–400 ms; tutto a riposo in 600–800 ms | R5 V5, media |
| `OnScrollDown` senza ricerca | l'intera barra esce | R5 V5, osservato su iPad, non misurato: **a occhio** |
| titolo in linea | compare in ≈100–200 ms quando il titolo grande passa sotto la barra, sparisce in ≈200–270 ms | R5 E1, ±1 fotogramma |
| icone e tasti | icona 26 dp, indietro 24, vetro 44, margine 16 dp, 12 dp fra gruppi | R6 (sezione 2) |
| passo delle icone nel gruppo | 44 dp, cioè 1,0 H come in iOS 26; in iOS 27 una barra sola mostra 62 pt, con simboli larghi | R6: media per iOS 26, **bassa** per iOS 27 (una barra): scelta di gusto |
| altezze e raggi delle barre | **non documentati** (R1 G3); R6 dà il tasto (44,0 pt) e i margini, non il resto | a occhio, sulle proporzioni dei frame |
| push interrotto | nessun salto di posizione, velocità conservata | R1 V1, documentato («fluida e interrompibile»); nessuna misura |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G | modello |
|---|---|---|---|---|---|
| F4A.1 | Modello della barra: elementi, risoluzione, raggruppamento, priorità e trabocco, differenze fra stati; **tipo e contratto della ricerca** (solo dichiarazioni) | `ui/fluid/toolbar/FluidToolbarModel.kt`, `ui/fluid/FluidSearch.kt`, `test/fluid/toolbar/FluidToolbarModelTest.kt` | F3.1 | G | Sol |
| F4A.2 | DSL e barra in alto: `toolbar` su `FluidScreen` e fratelli, ruoli, principale, badge, indietro, titolo; gruppi con `id` e misure di `FluidMetrics`; parametro `search` e `search(spec)` cablati su `FluidToolbarSearchSlot`, che posa il campo di oggi | `ui/fluid/toolbar/FluidToolbar.kt`, `ui/fluid/toolbar/FluidToolbarSearch.kt`, `ui/fluid/FluidScreen.kt`, `ui/fluid/FluidCollapsingHeader.kt` | F4A.1, F3 | G | Fable |
| F4A.3 | Fra pagine: modello nella barra dell'host, accoppiamento per `id` | `ui/page/FluidPageBar.kt`, `ui/page/FluidPageAnchoredBar.kt` (anche `FluidPageChrome`), `ui/page/FluidPageMotion.kt`, `test/page/` (tranne il file di F4A.6) | F4A.2 | G | Fable |
| F4A.4 | Barra che si ritira scorrendo: `barMinimize`, inset che seguono, campo di ricerca che resta e diventa vetro | `ui/fluid/FluidScreen.kt` (dopo F4A.2), `ui/fluid/toolbar/FluidToolbarSearch.kt` (dopo F4A.2: lo stato «fissato»), `test/fluid/FluidChromeMotionTest.kt` | F4A.2 | G | Opus |
| F4A.5 | Galleria «Barre», tracce, scheda | `sample/…/toolbar/`, `sample/…/GalleryNav.kt`, `test/glass/field/trace/`, `ref/componenti/barre.md`, `ref/componenti/schermata.md` | F4A.2–4 | G | Opus |
| F4A.6 | Push interrotto da gesto o pop: posizione e velocità conservate. Prima il test, che sul codice di oggi deve fallire; poi la correzione | `ui/page/FluidPageHostState.kt`, `test/page/FluidPageInterruptTest.kt`, `ref/componenti/pagine.md` (una riga) | — (non dipende dal materiale: può partire in qualunque momento prima di S4) | G | Sol |
| F4A.7 | Il primo fotogramma di un push (difetto misurato in S1-bis: 65–73 ms di misura/layout): profilo in S2, poi la pagina che entra si compone prima che il viaggio parta, senza cambiare l'API di `FluidScreen`; prova con `framestats` (nessun fotogramma oltre scadenza nei primi 100 ms di un push a caldo) | `ui/fluid/FluidScreen.kt`, `ui/page/FluidPageHost.kt` e i file che il profilo indica (da dichiarare prima di scrivere), `test/page/FluidPagePushFirstFrameTest.kt` | F4A.6, profilo di S2 | G, D | Fable |

**Risultati osservabili.** Una pagina che passa da «sfoglia» a «seleziona» cambia gruppi e icone senza un'animazione
scritta; due pagine con barre diverse si passano i tasti per identità; l'azione principale è una spunta tinta da sola a
destra; quando il posto non basta escono prima gli elementi a priorità bassa e finiscono nel menu «Altro»; una pagina con
la ricerca in posizione principale ritira titolo e tasti scorrendo e lascia il campo; una pagina che dichiara `search`
compila e mostra il campo di oggi; un gesto indietro partito a metà di un push riprende la pagina dove si trova; le pagine
che usano ancora `actions` sono identiche a prima (con le icone e i margini di F1A.11).

**Come si verifica.** Movimento: `barra-tre-stati` con `pair` contro `rif/collage/B2_barra_render_4m48_f8632-8659.jpg` e
`B2_barra_telefono_f8536-8570.jpg`; `barra-contesto` contro `B2_barra_contesto_16m02_f28855-28890.jpg` con `curve` sulle
larghezze delle capsule (lo stesso metodo di `rif/tools/bar.py`); `barra-fra-pagine`; `barra-si-ritira` e `barra-ritorna`
contro `rif/ios27/collage/V5_ritiro_denso_278_f20258-20293.jpg` e `V5_ritorno_denso_278_f20352-20410_ogni2.jpg`, con
`curve` su sfocatura e opacità del titolo; `barra-contesto-interrotta` (4.3). Test: `FluidToolbarModelTest`
(raggruppamento, spaziatori, priorità, trabocco, fissato, differenze), `FluidPageMotionTest` e `FluidChromeTransitionTest`
adattati, `FluidPageInterruptTest` (a metà push un gesto e un pop: la posizione disegnata subito dopo è quella di subito
prima, la velocità ha lo stesso segno e modulo; rosso sul codice di oggi), un test Robolectric che cambia il modello e
controlla semantica e bersagli da 48 dp. Banco fermo: `f4a/barra-*` per le misure di gusto, accanto a
`rif/icone/confronto_barra.png` e a `rif/ios27/ritagli/B11_barra_e_trabocco_269.jpg`. Backlog → S4: i tre stati dal vero;
il cambio durante uno scorrimento; il tasto indietro fermo al pixel fra due pagine; il push interrotto registrato a
120 Hz; la barra che si ritira col dito.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F4A-a | la barra è un piano: i gruppi cambiano larghezza in continuo, niente compare o sparisce in un fotogramma | 9 |
| F4A-b | il sistema raggruppa come Apple a partire dalle sole posizioni e ruoli | 8,5 |
| F4A-c | le pagine con `actions` non sono cambiate | 9 |
| F4A-d | la DSL basta per le barre delle app di oggi senza ricorrere a `item { }` libero (verificato riscrivendo tre barre della galleria) | 8,5 |
| F4A-e | titolo, inset e bersagli restano giusti con ogni combinazione di elementi e con il testo ingrandito | 8 |
| F4A-f | un push interrotto dal gesto indietro o da un pop non salta: posizione e velocità continue | 9 |
| F4A-g | la barra che si ritira: titolo e tasti si sfocano seguendo il dito, il campo resta, gli inset seguono | 8,5 |

**Rischi e ripieghi.** La DSL non copre un caso reale (un avatar, un indicatore): `item(id) { }` libero resta, con vetro
proprio. Il titolo agganciato calcola gli inset sulle larghezze di inizio e fine riga (`FluidTopBarControls`): durante un
cambio di larghezza segue il bersaglio, non il fotogramma, per non far ballare il titolo. Il tipo della ricerca dichiarato
in F4A.1 risulta stretto quando F4B.2 lo usa: si allarga con campi in coda e valori di serie, come ogni tipo di
configurazione (3.2). La ripresa del push non è continua per una transizione (`Expand`): per quella resta il comportamento
di oggi, scritto nella scheda.

**Scelte di gusto.** Passo delle icone nel gruppo: 44 dp (iOS 26) / più largo (verso i 62 pt dell'unica barra di iOS 27);
distanza dello spaziatore fisso; l'azione principale: spunta tinta piena / tinta più leggera; il bordo morbido sopra il
campo fissato quando la barra è ritirata: com'è nelle altre pagine / più pieno.

**Chiusura di F4A (2026-11-18).** Le sessioni sul Tab S9 sono state cinque:
- S6: prima volta della barra sul dispositivo, con un crash nativo al ritorno di pagina;
- S7: crash chiuso (`bb8f0e3`) e correzioni di F3-RIF4;
- S8: dopo il primo giro di correzione;
- `f4a-corr2`: secondo giro, verificato sul tablet;
- una verifica sul tablet dentro F4A.7.

I quattro critici del giro 0 (`artifacts/liquid-glass/review/F4A/`) hanno trovato due bloccanti nel codice:
- due spaziatori in gruppi diversi mandavano la barra in eccezione;
- la riserva della chrome poteva ancora chiudere un ciclo di RenderNode attraverso un export vivo.

Hanno trovato anche un bloccante a vista: le icone di un vetro che se ne va sparivano in un fotogramma. Era una regressione
di `f490f12`.

Due giri di correzione li hanno chiusi:
- primo giro: pacchetti barra `45703fb`, pagine `ee6bc11` e grafo `da4e8ff`;
- correzione del filo `1c9e9aa`;
- secondo giro: `6ab6a55`.

Sul tablet passano:
- uscite e incroci delle icone, senza capsule vuote né fantasmi;
- il tocco che segue il glifo in viaggio;
- «Altro» sempre raggiungibile;
- il titolo nel gesto indietro e nel cambio di scheda (primo passo al 13%);
- il ritiro della barra, anche dentro l'host e con la ricerca fissata visibile;
- il movimento ridotto senza lampi (0 fotogrammi neri su 953);
- il testo al 200% senza sovrapposizioni;
- i puntini fermi in bench (≤ 0,2 px);
- la selezione con fondo e glifo insieme (≤ 8 ms);
- più di 3 minuti di giro continuo senza chiusure in debug e bench.

**F4A.7, il primo fotogramma del push.** Il profilo mostra che il push compone le righe della pagina che entra dentro la
misura: 23–28 ms in bench, ~75 in debug, e la barra non c'entra. L'attesa del posizionamento è stata tolta nel secondo giro:
non toglieva scadenze e ritardava il primo movimento di 34 ms. Il push riparte subito, con il primo movimento a ~69 ms dal
cambio di pila. Il costo vero resta aperto (riga sotto).

**Decisioni dell'orchestratore.**
- I 12 dp delle icone che restano in «principale» quando la stella si separa sono la geometria minima con l'ancora a destra:
  si muovono in continuo e non saltano. È scritto nella scheda (d'accordo il critico D).
- `diagnosticHost()` della bench passa a F7.
- Il contrasto dell'inchiostro sotto la luce del dito passa a F6.4.

**Debiti e fase che li chiude.**

| debito | misura | fase |
|---|---|---|
| la composizione della pagina che entra nel primo fotogramma del push | bench 3–5 scadenze su 6–9 nei primi 100 ms; frame peggiore ~43–51 ms | **F4A.7b** (precomposizione o composizione a pezzi prima del viaggio), poi F7 |
| il pop che interrompe un push salta di più in debug | bench con posizioni intermedie; debug con passi da 250–480 px | F4A.7b / F7 |
| i tre puntini in debug | 1,25 px nel primo pop (bench ≤ 0,2) | F7 (fotogramma lungo della debug) |
| TalkBack ascoltato, inversione del gesto senza sollevare il dito, parità al pixel delle pagine con `actions` | NV in S8 e corr2 | prima sessione con TalkBack (F6.7) |
| i bersagli dei tasti di sempre a 44 dp | – | F6.4 |
| sull'emulatore swiftshader `GlassBody8ShaderString` e `GlassBodyFilms8ShaderString` non compilano («program is too large») | Tab S9 ok | F7, sulle GPU deboli |

---

### F4B · In basso: capsula, ricerca, tab bar

**Scopo.** Lo stesso modello in basso, la ricerca che si estende da tasto a campo e interagisce con i vicini, la tab bar
sul piano. **Entra**: barra in basso dichiarata; capsula che cambia contenuto animando; ricerca automatica, in basso,
minimizzata, in alto; tab bar: materiale, piano, ruoli, bolla di selezione, accessorio, scheda di ricerca, scheda
prominente; su tablet rail, barra laterale, estensione dello sfondo. **Resta fuori**: tastiera di sistema (è un'altra
finestra: R1 O1).

**Il campo di inserimento dinamico: richiesta di Alessio (2026-11-11), più precisa di «la ricerca».** Un componente che
**non è ancorato alla pagina ma è parte dell'interfaccia**, «molto dinamico e animato di conseguenza», in due
collocazioni, per la ricerca e per ogni altro inserimento (scrivere un messaggio, una nota, una domanda all'assistente):
1. **dal basso**: parte da un **tasto** ancorato in fondo allo schermo, si **espande di lato** fino a diventare il campo
   (i vicini gli fanno posto o si ritirano) e **sale con la tastiera**; alla chiusura torna tasto con il viaggio inverso;
2. **dall'alto** (il caso di Pampa Mail, e di altre app): si espande in alto e, **a scelta di chi lo usa**, (a) **resta
   in cima alla pagina inglobando i tasti di navigazione** (indietro, azioni: spariscono dentro il campo o si riducono
   a ciò che serve, e tornano alla chiusura) oppure (b) **viaggia fin sopra la tastiera**, sempre in modo fluido.
È uno dei viaggi d'oro (lettera (e) dell'elenco di F1B) e ne segue il protocollo: ripreso interrotto, invertito, con la
tastiera che arriva in ritardo, con la rotazione, con il gesto indietro. Il tipo dichiarato è quello della ricerca
(`FluidSearchSpec`, F4A.1) esteso o affiancato da un tipo per l'inserimento generico: lo decide F4A.1 leggendo questa
nota, perché la DSL deve nominarlo una volta sola. Le idee per **altri elementi dello stesso genere** (parti
dell'interfaccia, non della pagina, che si trasformano), da creare o da rivedere, le raccoglie la ricerca leggera **R8**
(`ricerca/componenti-dinamici.md`): Alessio decide quali entrano, e se sono molti si apre una fase dedicata dopo F5B.

**Osservazione di Alessio sull'altezza del campo (2026-11-12, guardando le strisce della ricerca).** Il campo di testo
che si apre dal tasto di ricerca «è troppo alto»: oggi tiene l'altezza del tasto, che è grande perché è un tasto; per un
campo in cui si scrive vuole «qualcosa di più basso, che è più naturale da vedere». Quindi nel viaggio (e) l'altezza
**cambia**: dal tasto (44 dp) a un campo più basso, con la misura presa dai campi di ricerca di Apple (R6 e
`riferimenti.md`) e mostrata ad Alessio in due o tre varianti; la zona di tocco resta di 44 dp anche se il vetro è più
basso. È una cosa piccola: senza fretta, e basta un modello leggero (parole sue: «non serve Opus per una roba del
genere»).

**Osservazione di Alessio sulla ripresa di partenza della ricerca (2026-11-11, viaggio (e), fondo carico in chiaro):**
«il testo non si vede perfettamente e non compare con il motion blur, però mi pare non male». Due bersagli per questo
pacchetto, da misurare sulle stesse riprese (`artifacts/liquid-glass/moto/f1b/partenza/e-ricerca/`):
- **leggibilità del testo dentro il campo**: il segnaposto («Cerca nelle foto») e le icone sono grigi su un vetro che
  lascia passare un fondo carico, e si leggono a fatica; vanno decisi tinta e contrasto del contenuto del campo sopra
  fondi carichi (il velo del campo, o il colore del contenuto, che si adatta a ciò che ha dietro: F2/F3 danno gli
  strumenti), con una soglia di contrasto scritta e misurata sui due temi;
- **il contenuto compare sfocato, come in Apple**: oggi segnaposto e tasto di chiusura entrano in sola dissolvenza a
  metà del viaggio; secondo R7 ciò che cambia identità entra con una sfocatura uniforme che si scioglie (σ ≈ 0,15
  dell'altezza, scala da 0,75–0,9 a 1, nitido verso la fine del moto). È la stessa regola dello scambio di icone di
  F4A: il campo la usa, non la riscrive.

**Progetto tecnico.**

- La capsula flottante oggi ridispone la riga senza animazione e ricattura per la taglia nuova
  (`ui/fluid/FluidFloatingCapsule.kt:224`): diventa un contenitore del piano, e gli elementi con posizione `BottomBar` ci
  entrano da soli.
- La ricerca oggi anima la larghezza in un modificatore di layout e ricattura a ogni fotogramma
  (`ui/fluid/FluidSearchField.kt:214`, `:440`): la sagoma passa al campo (un pezzo che cambia larghezza sul palco, cattura
  tenuta), il contenuto resta al layout d'arrivo. Posizione `Automatic`: in basso sul telefono, in alto a destra sul
  tablet; con più di due elementi vicini parte come tasto; attiva sale sopra la tastiera e mostra il tasto di chiusura.
  Gli ambiti stanno in linea, sulla riga del campo (iOS 27, note di rilascio: R5). Il tipo c'è da F4A.1 e il cablaggio da
  F4A.2: questo pacchetto scrive il comportamento dentro `FluidToolbarSearchSlot` e il campo, e non riapre
  `FluidScreen.kt` né la DSL. Se serve un campo in più sul tipo, si aggiunge in coda a `FluidSearch.kt`, che da qui è suo.
- Tab bar (`ui/fluid/FluidFloatingTabBar.kt`, 3399 righe vendored): i tre stati `INLINE`/`EXPANDED`/`SEARCH_EXPANDED` ci
  sono, come l'accessorio e la ricerca. Si sostituisce la fusione `gooey` della piega con il campo (pannello, scheda isolata
  e accessorio come pezzi), si rifinisce la bolla di selezione trascinabile (R1 T2) e si aggiunge `FluidTabRole`. La
  scheda **prominente** (iOS 27) è il tondo a destra reso ruolo generico: una sola, una scheda qualsiasi; se manca, il
  trattamento va alla ricerca; resta visibile a barra ripiegata. Le misure di R6 (62 dp, icone, etichette) ci sono già
  da F1B.4.
- Tablet: `FluidAdaptiveNavigation` sceglie fra tab bar, `FluidTabRail` e `FluidSidebar` dalla larghezza; la luce del
  contenuto che si riversa sui grandi (R1 M9) è l'ombra e il velo che prendono il colore medio della sonda;
  `Modifier.fluidBackgroundExtension()`.
- **R1 T7, per esteso.** Su una finestra larga la tab bar sta **in alto**, flottante e centrata, e porta un tasto che la
  **converte in barra laterale**; la barra laterale ha il tasto che la riporta tab bar. La conversione è un viaggio del
  piano: la capsula della tab bar diventa il pannello laterale e le voci passano da una riga a una colonna incrociandosi
  (F3.4). Il rail verticale di oggi (`ui/fluid/FluidTabBar.kt:468-492`) resta per le larghezze di mezzo. In iOS 27 le barre
  laterali di iPad arrivano ai bordi della finestra e le loro icone tornano del colore d'accento (R5, detto da Apple, non
  misurato): **divergenza scelta**, la barra laterale dell'engine resta flottante e monocroma come il resto, e la riga
  T7 della copertura lo dice. La barra laterale su telefono (iOS 27: se l'app la sceglie) è `FluidSidebar` chiamata a mano:
  c'è.

**Bersagli.** R4 non ha misure dedicate a ricerca e tab bar: valgono quelle di F3 (larghezze continue, icone, superamento
≤1,3%) e l'inventario R1 T1–T7, R1–R5 come comportamento. R5 dichiara invariati bolla di selezione, minimizzazione,
accessorio e ricerca della tab bar (documentazione e HIG), salvo la scheda prominente.

| grandezza | bersaglio | fonte, fiducia |
|---|---|---|
| scheda prominente | tondo di diametro 1,00 H, a 0,11–0,12 H dalla capsula; solo glifo, senza etichetta; stesso corpo, filo e ombra della capsula; la capsula riempie lo spazio che il tondo lascia (5,23 H con tre schede su uno schermo largo 7,0 H) | R5 T6, alta |
| margini della tab bar | 0,30 H dai lati e ≈0,32 H dal fondo in iOS 27 (≈19 e 20 pt); l'engine tiene 14 dp ai lati e 16 dp sopra la barra di sistema | R5 T6, alta; R6: invariati (il fondo dipende dalla barra dei gesti di Android) |
| scheda prominente scelta, e il passaggio da e verso di lei | non compaiono in nessuna clip | **a occhio** |
| pillola della scheda scelta | più scura della pagina di 19 livelli (219 su 238), rientrata di 0,076 H, alta 0,85 H | R5 M4, alta (tema chiaro) |
| bolla di selezione trascinabile | descritta solo da recensioni, nessun numero (R1 T2) | **a occhio** |
| capsula in basso | azione da 48 dp con icona da 26 dp (già da F1A.11) | R6: Apple 47,8 pt |
| ricerca in basso, ricerca attiva, tastiera | nessuna misura in R4 né in R5; comportamento da R1 R1–R5 | **a occhio** |
| ambiti della ricerca | in linea, sulla riga del campo | R5, documentato (note di rilascio) |
| tab bar in alto sul tablet e conversione in barra laterale | comportamento di R1 T7; nessuna misura | **a occhio** |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G | modello |
|---|---|---|---|---|---|
| F4B.1 | Barra in basso dichiarata e capsula sul piano | `ui/fluid/FluidFloatingCapsule.kt`, `ui/fluid/toolbar/FluidBottomBar.kt`, `test/fluid/FluidFloatingCapsuleTest.kt` | F4A | G | Fable |
| F4B.2 | Ricerca, il comportamento: posizioni, da tasto a campo, vicini, minimizzata, attiva sopra la tastiera, ambiti in linea, campo sul campo | `ui/fluid/toolbar/FluidToolbarSearch.kt`, `ui/fluid/FluidSearch.kt` (solo campi in coda), `ui/fluid/FluidSearchField.kt`, `test/fluid/FluidSearchFieldTest.kt`, `test/fluid/toolbar/FluidToolbarSearchTest.kt` | F4B.1, F4A.4 (che ha scritto per ultimo nello stesso file) | G | Fable |
| F4B.3 | Tab bar: campo al posto di `gooey`, bolla, ruoli, scheda prominente con le misure di R5 T6 | `ui/fluid/FluidFloatingTabBar.kt`, `ui/fluid/FluidGooey.kt`, `test/fluid/FluidFloatingTabBar*Test.kt` | F3 | G | Fable |
| F4B.4 | Tablet: navigazione adattiva, **tab bar in alto e sua conversione in barra laterale e ritorno**, luce del contenuto, estensione dello sfondo | `ui/fluid/FluidAdaptiveNavigation.kt`, `ui/fluid/FluidSidebar.kt`, `ui/fluid/FluidTabBar.kt`, `ui/fluid/FluidBackgroundExtension.kt`, `test/fluid/FluidAdaptiveNavigationTest.kt` | F2, F3 | G | Fable |
| F4B.5 | Galleria, tracce, schede | `sample/…/bottom/`, `sample/…/GalleryNav.kt`, `test/glass/field/trace/`, `ref/componenti/barre.md` | F4B.1–4 | G | Opus |

F4B.3 e F4B.4 non toccano i file di F4B.1–2 e possono scrivere in parallelo. `FluidScreen.kt` e `toolbar/FluidToolbar.kt`
non sono nel perimetro di nessun pacchetto di F4B: ciò che la ricerca chiede a schermata e DSL passa da
`FluidToolbarSearchSlot`.

**Risultati osservabili.** Il tasto di ricerca diventa campo allargandosi mentre i vicini si stringono o si raccolgono in
un tasto; la capsula in basso cambia azioni senza scatti; la piega della tab bar è una fusione del campo, con luce e ombra
continue; una scheda con ruolo `Prominent` è un tondo a destra della capsula e resta quando la barra si ripiega; su tablet
la stessa dichiarazione dà una tab bar in alto, e il suo tasto la apre in una barra laterale di vetro e la richiude.

**Come si verifica.** Movimento: `ricerca-apre`, `capsula-cambia`, `tabbar-piega`, `tabbar-ricerca` con `first` e `curve`
sulle larghezze, più `tabbar-in-barra-laterale`; non ci sono collage Apple dedicati in R4 (si usa `B2_barra_contesto_16m02`
come riferimento di carattere). Banco fermo: `f4b/scheda-prominente` con `measure` contro R5 T6, accanto a
`rif/ios27/ritagli/T6_scheda_prominente_269_0519.jpg` e al collage `T6_scheda_prominente_278_1051-1057_ogni4.jpg`. Test:
`FluidSearchFieldTest`, `FluidToolbarSearchTest` (posizione automatica, vicini, stato attivo), `FluidFloatingCapsuleTest`,
`FluidFloatingTabBarLayoutTest`/`ScrollTest`/`InkTest` adattati, `FluidAdaptiveNavigationTest` (quale forma a quale
larghezza, lo stato convertito sopravvive alla rotazione), `FluidTabBarExtensionsTest` in `sample/src/testDebug`.
Backlog → S4: la ricerca con la tastiera vera; la bolla trascinata; la piega durante uno scorrimento; il tablet in
orizzontale con la tab bar in alto, il tasto, la conversione e il ritorno, registrati.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F4B-a | ricerca: da tasto a campo come una sola sagoma che si allunga, vicini compresi | 9 |
| F4B-b | tab bar: piega, scheda isolata e accessorio sono un solo campo | 8,5 |
| F4B-c | niente ricatture per fotogramma durante i cambi di taglia (i tre «costi senza difesa» di R2 §11 spariscono) | 8 |
| F4B-d | le app che usano `FluidFloatingTabBar`, `FluidFloatingCapsule`, `FluidSearchField` come oggi non cambiano comportamento | 9 |
| F4B-e | tablet: la stessa dichiarazione regge telefono e tablet; la tab bar in alto si converte in barra laterale e ritorna come una sola sagoma | 8 |

**Rischi e ripieghi.** Togliere `gooey` dalla tab bar vendored rompe la coreografia della piega (`SharedTransitionScope`,
impulso da 12 dp): si tiene `gooey` dietro un interruttore interno e si confrontano i due collage; decide Alessio. Il campo
di ricerca sopra la tastiera non può rifrangerla: velo più pieno su quel bordo. La conversione tab bar → barra laterale
come viaggio del piano non regge (troppi pezzi, taglie troppo diverse): dissolvenza incrociata fra le due con la sagoma
che cresce, dichiarata come divergenza nella copertura.

**Scelte di gusto.** Larghezza del campo di ricerca rispetto ai vicini; la piega della tab bar (campo / `gooey` di oggi);
la scheda prominente quando è scelta (pillola dentro il tondo / tondo tinto); la barra laterale del tablet: flottante e
monocroma (la proposta) / ai bordi con icone d'accento (iOS 27).

---

### F5A · Menu e menu contestuale

**Scopo.** I due esempi che Alessio ha fatto per nome: il tasto del menu che trasforma **tutta la barra** nel menu, e il
menu contestuale da pressione lunga con l'elemento in risalto e la pagina scurita con una sfocatura leggera. **Entra**:
sorgenti; menu dal tasto e dal gruppo; voci dentro la lente; struttura (sezioni, sottomenu, taglie, ordine, chiusura);
contestuale con sollevamento, sfondo, anteprima. **Resta fuori**: popover, avvisi, fogli (F5B).

**Osservazione di Alessio sul collage del menu di F1B.1 (2026-11-11, sera).** Guardando l'apertura resa col materiale
nuovo (stesso viaggio di oggi, vestito a nuovo): «non mi pare troppo diverso da prima». Due cose che per lui decidono
la somiglianza con Apple, e che questa fase deve chiudere per prime:
1. **La logica in tre tempi, da generalizzare.** In Apple «i pulsanti si richiudono, poi parte la bolla liquida al
   centro del nuovo menu e si riespande da lì»: la sorgente si chiude su sé stessa (le icone si sfocano e spariscono,
   la capsula si stringe in una goccia), la goccia va verso il **centro della destinazione**, e la forma nuova si
   espande **da quel centro**. Oggi la sagoma cresce dal tasto come un rettangolo storto che si raddrizza: è questo
   che la fa sembrare «quella di prima». Lui la legge come regola generale («generalizzato»), non come un caso del
   menu: vale per ogni «una cosa che diventa un'altra più grande altrove» (menu dal tasto e dal gruppo, popover,
   e i preset di F6B che nascono da un tasto). Da verificare sui frame scelti a mano (`161313`→`161526`) prima di
   scrivere: dove sta il centro della goccia a ogni fotogramma rispetto al tasto e al centro del menu, e da quale
   punto parte l'espansione; il superamento «verso il lato lontano dal tasto» di R4 B1 è coerente con questa lettura.
   Se i frame la confermano diventa la geometria di serie del viaggio (un punto d'origine dell'espansione dichiarato,
   di serie il centro della destinazione), e va mostrata ad Alessio in video accanto a quella di oggi.
2. **Le voci non scorrono da sinistra e non sono nitide dal primo fotogramma.** Oggi il testo entra di lato, già a
   fuoco. Deve entrare come nel bersaglio «contenuto» qui sotto: dentro dal primo fotogramma, piccolo, sfocato e
   piegato dalla lente, leggibile a ≈170–200 ms, nitido a ≈270 ms, **senza scorrimento laterale**. È la stessa regola
   della sfocatura uniforme di R7 (ciò che cambia identità entra sfocato e si mette a fuoco), già prevista qui sotto
   («Le voci dentro la lente»): l'osservazione la rende il primo criterio d'accettazione del pacchetto F5A.2.

**Progetto tecnico.**

- *Preparazione.* `ui/fluid/FluidGlassModal.kt` ha 2411 righe e contiene scrim, anteprima sollevata, portale e host: si
  spezza in file (stesso pacchetto, nessun cambio di comportamento) perché F5A e F5B possano lavorare senza pestarsi.
- *Dal gruppo.* Con la barra dichiarata il tasto del menu sta in un gruppo che è un pezzo del piano: la sorgente del viaggio
  è **il gruppo intero** (R1 N2), le altre icone si sfocano e spariscono nei primi 67–100 ms, la capsula si stringe e
  diventa la goccia. Fuori da una barra la sorgente è il tasto, come oggi. Il viaggio resta `FluidMenuJourney`
  (`ui/fluid/FluidMenuJourney.kt:582`) con la goccia. **Chi dà cosa**: l'`id` del gruppo lo assegna F4A.2; il riquadro del
  gruppo lo espone il registro del piano (F3.1, F3.2: il grappolo di un pezzo); F5A.1 registra la sorgente dell'elemento e,
  se l'elemento sta in un gruppo, la sorgente del viaggio è il riquadro del gruppo letto dal registro. Le altre icone non
  le spegne il menu: «menu aperto» è un cambio di stato della barra in cui il gruppo sorgente si dichiara vuoto, e la
  transizione del contenuto di F3.4 le sfoca e le toglie nei tempi del bersaglio; alla chiusura tornano nello stesso modo.
- *Le voci dentro la lente.* Oggi le voci stanno in un nodo fratello con alfa e mappa del viaggio
  (`ui/fluid/FluidGlassMenuPanel.kt:278-312`) e compaiono fra 0,4 e 0,75 del progresso. Nei frame sono dentro dal primo
  fotogramma, piccole, sfocate e piegate. Si ottiene mettendo sul layer del contenuto un `RenderEffect`: sfocatura + lo
  shader `GlassContentLens` che sposta i campioni con lo stesso campo della sagoma; gli uniform cambiano a ogni fotogramma ma
  la catena lavora solo sul layer delle voci, non sulla pagina. La scelta col dito che ha aperto (`FluidMenuHandOff`) non
  cambia: la geometria delle celle è quella d'arrivo. Il banco del movimento sa applicare uno shader al layer del contenuto
  da F0.4 (campo `effect` della traccia, 4.3) e legge `GlassContentLens` dal Kotlin come ogni altra sorgente: la
  deformazione delle voci si giudica sul banco, non solo in S4.
- *Icone delle righe*: da 20 a 22 dp (sezione 2, R6), riga invariata: `FluidMenuRowGlyph` (`ui/fluid/FluidMenuJourney.kt:507`)
  e le due `Icon` di `ui/fluid/FluidGlassMenuPanel.kt:442`, `:447`, che passano a `FluidIcon`; la larghezza del pannello
  dipende da quel numero e la fissa `FluidMenuPanelWidthTest`.
- *Struttura.* `FluidContextAction` guadagna `subtitle`, `children` (un livello di sottomenu), `keepsMenuOpen`, con valore
  di serie e **prima** di `onClick`; resta un costruttore secondario con la firma a sette parametri di oggi, perché la
  chiamata posizionale continui a compilare (3.11; la fissa `GlassCompatSignaturesTest`). Fila di
  simboli in cima (`FluidMenuElementSize.Small`/`Medium`); ordine `Priority` che capovolge il menu quando si apre verso
  l'alto.
- *Contestuale.* L'anteprima sollevata c'è (`FluidLiftedPreview`, scala 1,03); lo scrim c'è (sfocatura 3,75 dp, nero
  12/20%, `sizeResponse = 0`). La decisione di Alessio è «scurito con una sfocatura leggera»: lo scrim del contestuale
  prende un livello suo, più scuro di quello dei menu, da scegliere fra tre tavole; la sfocatura resta sotto la soglia
  oltre cui un pannello a tutto schermo diventa una media (invariante 20). Anteprima personalizzata e forma del ritaglio
  come parametri.

**Bersagli di R4.**

| grandezza | bersaglio | scheda, fiducia |
|---|---|---|
| apertura | 330–370 ms sul telefono; 400–430 ms per un menu di sette righe | B1 (a, b), alta |
| superamento | uno solo: bordo alto +6% dell'altezza, larghezza +3,4% a 100–167 ms, verso il lato lontano dal tasto; nessuna seconda oscillazione sopra lo 0,2% | B1 (a), alta |
| chiusura | ≈200 ms di sagoma (crolla in due frame fra 67 e 133 ms), icona nitida a 300 ms | B1 (a), alta. È la misura di Apple, **non** il bersaglio di serie: l'engine chiude in ≈0,5 s per una scelta registrata di Alessio (sotto) |
| contenuto | dentro dal primo frame, sfocato e deformato; leggibile a ≈170–200 ms, nitido a ≈270 ms; prima e ultima riga deformate fino a ≈230 ms | B1, alta |
| gruppo della barra | si stringe al 60% nei primi 33 ms, icone sfocate e sparite entro 67–100 ms | B1 (b), alta |
| materiale | limpido in viaggio; smerigliatura e ombra piena negli ultimi 100–150 ms | B1, media |
| molla | smorzamento 0,65–0,75, rigidezza 500–800 | B1, **bassa** |
| punto di luce | sulla goccia limpida, fra 33 e 67 ms, un punto di luce forte (visibile in `B1_menu_foto`, `f13048`–`f13049`) | B1 (b), osservato su due fotogrammi: **a occhio**. Si rende col bagliore dello strato della luce acceso sul lato lontano dal tasto, senza un termine speculare nuovo; scelta: con / senza |
| iOS 27 | salita del menu di trabocco: larghezza al 93% a 100 ms, altezza +1,6% al picco; coda non misurata | R5 B11, media: compatibile con B1, nessun cambio rilevabile |
| icone delle righe | 22 dp, riga da 48 dp e testo da 17 sp invariati | R6 (Apple: 42 pt, 17 pt, 15–19 pt di sagoma) |
| contestuale: ritardo, scala del sollevamento, durate | **non documentati** (R1 X1), non misurati da R4 | scelta di gusto |
| sfondo del contestuale | scurito con sfocatura leggera | decisione di Alessio (sezione 2) |

Oggi: `dropOpen` (0,72 / 500), `dropClose` (rigidezza 158, ≈0,5 s), `DropPeakOvershoot` 0,0384, contenuto fra 0,4 e 0,75
(`ui/fluid/FluidMotion.kt:219-253`). L'apertura è già nell'intervallo. Il contenuto entra tardi: è lo scarto da chiudere.
La **chiusura** è più lenta di quella misurata (≈0,5 s contro 200 ms), ma non è uno scarto: è una preferenza registrata
nel codice (`ui/fluid/FluidMotion.kt:221`: «un filo più lenta dell'andata (Alessio: "troppo veloce")»), presa guardando il
livello `Balanced`. Resta com'è finché Alessio non sceglie sul confronto (scelte di gusto, sotto).

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G | modello |
|---|---|---|---|---|---|
| F5A.0 | Spezzare `FluidGlassModal.kt` in file, senza cambi di comportamento. *Fatto il 18 novembre in sette file: in più `FluidContextMenu.kt` (controller, ancora, `Modifier.fluidContextMenu`), `FluidGlassModalPopover.kt` e `FluidGlassModalSheet.kt`, perché finestra ancorata e foglio non avevano casa e F5B.1 e F5B.2 non scrivessero l'uno nel file dell'altro* | `ui/fluid/FluidGlassModal.kt` → `FluidGlassModalScrim.kt`, `FluidLiftedPreview.kt`, `FluidGlassModalPortal.kt`, `FluidGlassModalHost.kt` | — | G | Opus |
| F5A.1 | Sorgenti: `fluidTransitionSource`, sorgenti degli elementi di barra; la sorgente di un elemento in un gruppo è il riquadro del gruppo, letto dal registro del piano | `ui/fluid/FluidTransitionSource.kt`, `ui/fluid/toolbar/FluidToolbar.kt` (un aggancio), il suo test | F4A, F3.2 (in sola lettura) | G | Opus |
| F5A.2 | Menu dal tasto e dal gruppo; voci nella lente; icone delle righe a 22 dp; punto di luce; tempi di chiusura **solo dopo la scelta** | `ui/fluid/FluidMenuLayer.kt`, `ui/fluid/FluidMenuJourney.kt`, `ui/fluid/FluidGlassMenuPanel.kt`, `gf/GlassContentLensShader.kt`, `fp/FluidMorphMenu.kt`, `ui/fluid/FluidMotion.kt` (i token del menu) | F5A.1, F4A | G | Fable |
| F5A.3 | Struttura: sottomenu, taglie, ordine, chiusura; `FluidContextAction` con i campi nuovi e il costruttore compatibile | `ui/fluid/FluidMenu.kt`, `ui/fluid/FluidGlassModalPortal.kt` (`FluidContextAction`), `test/fluid/FluidMenu*Test.kt`, `test/compat/GlassCompatSignaturesTest.kt` (il caso posizionale) | F5A.0, dopo F5A.2 sui file comuni | G | Opus |
| F5A.4 | Contestuale: sollevamento, sfondo, anteprima, `Modifier.fluidContextMenu` | `ui/fluid/FluidGlassModalScrim.kt`, `ui/fluid/FluidLiftedPreview.kt`, `ui/fluid/FluidContextMenu.kt` | F5A.0 | G | Fable |
| F5A.5 | Galleria, tracce, schede | `sample/…/catalog/MenusDemo.kt`, `test/glass/field/trace/`, `ref/componenti/menu-liquidi.md`, `ref/componenti/menu-modali.md` | F5A.2–4 | G | Opus |

**Risultati osservabili.** Tocco sul tasto «…» di un gruppo di tre: l'intera capsula si stringe, diventa goccia e si apre
nel menu con le voci già dentro, piegate e sfocate, poi nitide; chiusura nel tempo scelto; pressione lunga su una riga: la
riga si
solleva, la pagina dietro si scurisce con una sfocatura leggera, il menu nasce accanto; un sottomenu si apre dentro il
menu.

**Come si verifica.** Movimento: `menu-apertura` e `menu-chiusura` con `pair` contro
`rif/collage/B1_menu_telefono_apertura_f9143-9166.jpg`, `B1_menu_telefono_chiusura_f9185-9200.jpg`,
`B1_menu_foto_f13036-13075.jpg` (i render `B1_menu_apertura_render_f9336-9367.jpg` e `B1_menu_chiusura_render_f9391-9414.jpg`
solo per la sagoma: sono ≈2× più lenti); `curve` sul bordo alto e sulla larghezza contro la tabella di B1 (a), con lo stesso
metodo degli slit-scan in `rif/slit/`; `contestuale-apre`; `first` e `last` ovunque; `menu-apertura` con l'effetto sul
contenuto (le voci passano dalla lente) e `menu-interrotto` (chiusura chiesta a metà apertura). I confronti usano i
fotogrammi del video allineati su `t0` (`B1_menu_foto` comincia dieci fotogrammi prima). Avvertenza: se F0-a ha detto che
il banco non riproduce la goccia entro un fotogramma, il giudizio finale di B2 su questa fase è di S4. Test: `FluidMenuJourneyTest`, `FluidMenuMotionTest`,
`FluidMenuGeometryTest`, `FluidMenuSelectionTest`, `FluidMenuRelayTest` verdi o adattati con motivo; `FluidMenuHandOffTest`
e `FluidMorphMenuBackOrderTest` in `sample/src/testDebug`. Banco fermo: tre tavole dello sfondo del contestuale. Backlog →
S4: il menu dal vero a 120 Hz; il dito che apre e sceglie senza staccare; il contestuale su una lista vera; il back
predittivo.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F5A-a | la sagoma in viaggio non è mai un rettangolo che cambia misura | 9 |
| F5A-b | le voci sono dentro dal primo fotogramma e passano dalla lente; mai una dissolvenza su un pannello vuoto | 9 |
| F5A-c | tempi e superamento contro B1 (a): apertura, picco, riposo, chiusura | 8,5 |
| F5A-d | è il gruppo intero a diventare menu, e ritorna gruppo senza scalini | 9 |
| F5A-e | contestuale: l'elemento in risalto si stacca dalla pagina; lo sfondo è quello scelto | 8,5 |
| F5A-f | il dito che ha aperto sceglie; back predittivo; annullo a metà (i comportamenti della 3.0 restano) | 9 |

**Rischi e ripieghi.** Il contenuto deformato costa o sfarfalla sul testo piccolo: deformazione solo finché il progresso è
sotto 0,6 e poi la sola sfocatura; al limite le sole righe estreme. Chiusura in 200 ms con la goccia (solo se Alessio la
sceglie): se la coda della goccia non fa in tempo a posarsi, la chiusura usa il transito a lastre (senza goccia) e la
goccia resta all'apertura. Il gruppo sorgente non si trova nel registro (una barra scritta con `actions`, un tasto fuori
da un contenitore): la sorgente è il tasto, come oggi.

**Scelte di gusto.** Sfondo del contestuale: tre livelli di scurimento e sfocatura (com'è oggi nei menu / più scuro / più
scuro e un po' più sfocato). **Chiusura del menu**: 200 ms (Apple) / com'è oggi (≈0,5 s) / via di mezzo, su tre video
affiancati al livello `Full`. Superamento del menu: R4 (3–6%) / più composto. Punto di luce sulla goccia: con / senza.
Scala del sollevamento: 1,03 di oggi / più marcata.

---

### F5B · Popover, avvisi, fogli, zoom

**Scopo.** Tutto nasce dalla sorgente: il popover prende il posto del suo tasto, avvisi e conferme escono dall'elemento che
li apre, il foglio è di vetro a mezza altezza e opaco a tutta altezza, una pagina o un foglio si aprono ingrandendo la
sorgente. **Entra**: popover; avviso; dialogo di conferma in linea; modalità e oscuramento; foglio con detent, maniglia,
rientro e passaggio a opaco; zoom per fogli e pagine; S4. **Resta fuori**: fogli di piattaforma in un'altra finestra
(restano dipinti: F1B.5).

**Progetto tecnico.**

- *Popover* (R1 P6): la sorgente si nasconde nel disegno finché il popover è aperto (lo fa già `FluidBarActionImpl`,
  `ui/fluid/FluidScreen.kt:1866`); sul telefono si adatta in foglio salvo richiesta.
- *Avviso e conferma* (P4, P5): oggi l'avviso nell'host entra in dissolvenza con geometria `snappy`
  (`ui/fluid/FluidMenuLayer.kt:467-640`); prende il viaggio dalla sorgente. `FluidConfirmationDialog` sta sopra l'elemento,
  senza Annulla, si chiude toccando fuori; senza sorgente è centrato e con Annulla. Le varianti «legate a un elemento» di
  iOS 27 sono legate a un **dato** (`item:` opzionale: R5, documentato) e non cambiano aspetto né ancoraggio: qui sono due
  sovraccarichi, `FluidAlert(item: T?, …)` e `FluidConfirmationDialog(item: T?, …)`, come c'è già per
  `FluidGlassModalPortal(item: T?, …)`.
- *Modalità* (P7): oscuramento se il compito interrompe, niente se è in parallelo (`undimmedUpTo`).
- *Foglio* (P1, P2): a detent parziale rientrato dai bordi con vetro e angoli inferiori concentrici allo schermo
  (`FluidConcentricShape`); salendo a tutta altezza il velo cresce fino a opaco e il foglio si ancora ai bordi; maniglia;
  lo scorrimento del contenuto lo espande.
- *Zoom* (P3, V4): sorgente dichiarata, arrivo = il foglio o la pagina; per le pagine `FluidPageTransition.Expand` c'è già e
  prende la sorgente dichiarata.
- *Foglio in dissolvenza* (iOS 27, `navigationTransition(.crossFade)`): `FluidGlassSheet(…, transition =
  FluidSheetTransition.CrossFade)`. Documentato, mai mostrato in un video (R5): tempi e curva a occhio.

**Bersagli.** R4: foglio che sale in ≈330 ms, supera appena e rientra (B8, **a occhio**); per avvisi e popover valgono le
fasi del menu (B1). Raggio, rientro e soglia dell'opacità del foglio **non sono documentati** (R1 P1): gusto. R5 non trova
differenze dichiarate per fogli, detent e popover (documentazione invariata, non rimisurati). Di iOS 27 entrano due cose,
tutte e due senza misure: gli avvisi e i dialoghi aperti da un dato (solo API) e il foglio in dissolvenza (a occhio).

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F5B.1 | Popover che sostituisce il tasto; avviso e conferma dalla sorgente e i sovraccarichi `item`; modalità; togliere `FluidPopoverMorphWindow`, mai usata (F5A.0) | `ui/fluid/FluidGlassModalPortal.kt`, `ui/fluid/FluidGlassModalHost.kt`, `ui/fluid/FluidGlassModalPopover.kt` (la finestra ancorata, da F5A.0), `ui/fluid/FluidMenuLayer.kt` (la parte degli avvisi), `ui/fluid/FluidSheet.kt` (`FluidAlert`), `ui/fluid/FluidConfirmationDialog.kt` | F5A | G | Fable |
| F5B.2 | Foglio di vetro: detent, maniglia, rientro, opaco a tutta altezza; transizione in dissolvenza | `ui/fluid/FluidGlassSheet.kt`, `ui/fluid/FluidGlassModalSheet.kt` (il foglio e la pagina intera del modale, da F5A.0), `ui/fluid/FluidSheetScaffold.kt`, il suo test | F5A.0, F3.5 | G | Fable |
| F5B.3 | Zoom dalla sorgente per fogli e pagine | `ui/page/FluidPageTransition.kt`, `ui/page/FluidPageMotion.kt`, `ui/page/FluidPageHost.kt` | F5A.1 | G | Opus |
| F5B.4 | Galleria, tracce, schede | `sample/…/catalog/RowsAndSheetsDemo.kt`, `sample/…/presentations/`, `test/glass/field/trace/`, `ref/componenti/menu-modali.md` | F5B.1–3 | G | Opus |
| F5B.5 | **S4** e rapporto | `artifacts/liquid-glass/sessioni/S4.md`, `stato.md` | tutti | G, D | orchestratore + Opus |

**Risultati osservabili.** Un tasto di barra si apre in un popover che ne prende il posto e vi rientra; «Elimina» apre la
conferma sopra di sé; un foglio a mezza altezza è una lastra di vetro staccata dai bordi che diventa pagina opaca salendo;
una card si apre in pagina ingrandendosi.

**Come si verifica.** Movimento: `popover`, `avviso`, `conferma`, `foglio-sale`, `foglio-a-tutta-altezza`, `zoom` con
`first`, `last` e `curve`, più `foglio-trascinato-interrotto` per F5B-e; per il foglio l'unico riferimento è il tratto
4:05,6–4:06,1 del video (collage da produrre con
`rif/tools/sheet.py` in F5B.4). Test: `FluidGlassModalStateTest`, `FluidGlassModalContentTest`, `FluidPopoverKeyboardTest`,
un test dei detent. Backlog → S4: tutto, con la tastiera e il back predittivo.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F5B-a | ogni presentazione nasce dalla sua sorgente e vi ritorna, senza un fotogramma in cui sorgente e arrivo si vedono insieme | 9 |
| F5B-b | il foglio: vetro rientrato ai detent parziali, opaco e ancorato a tutta altezza, passaggio continuo | 8,5 |
| F5B-c | oscuramento secondo la modalità, non per abitudine | 8 |
| F5B-d | `FluidGlassModalPortal`, `FluidAlert`, `FluidConfirmSheet`, `FluidSheet` chiamati come oggi si comportano come oggi | 9 |
| F5B-e | trascinamento del foglio: segue il dito, si interrompe, riprende al volo | 8,5 |

**Rischi e ripieghi.** Il foglio che passa da vetro a opaco cambia taglia della cattura a ogni fotogramma di trascinamento:
cattura tenuta durante il gesto e velo come uniform. Sorgente fuori schermo o sparita alla chiusura: si torna alla
presentazione senza sorgente (centrata o dal basso), mai un salto.

**Scelte di gusto.** Rientro e raggio del foglio a mezza altezza; a che altezza comincia a diventare opaco; quanto oscura
un avviso; durata del foglio in dissolvenza.

---

### F6 · Controlli e tocco

**Scopo.** Il vetro che risponde: cede come un gel sotto il dito, si accende dal punto di contatto e passa la luce ai
vicini; i controlli salgono nel vetro mentre li si tocca; i tasti hanno gli stili di Apple. **Entra**: flessione; bagliore
e luce ai vicini; interruttore, cursore, segmentato; stili, larghezza e taglia d'ambiente dei tasti; luce che si muove
(**spenta di serie**: sezione 2); liste, campi e
selettori riallineati; modificatori di accessibilità del materiale; S5. **Resta fuori**: aptica nuova (R1 H6: Apple non ne
documenta; resta quella dell'engine).

**Progetto tecnico.**

- *Flessione* (R3 cap. 5): si deforma il punto interrogato, `p' = c + S⁻¹(p − c)`, con `S` allungamento lungo la velocità e
  schiacciamento sull'asse ortogonale, più un rigonfiamento verso il dito. La crescita del tasto esce dal `layerBlock`
  (`ui/fluid/FluidGlassControls.kt:274-292`) ed entra nella geometria; nel `layerBlock` resta la traslazione. Le lastre che
  cedono spengono il clip hardware e ricevono il margine del campo; il contenuto segue con una trasformazione del proprio
  layer. Tetto della deformazione 1,2: oltre, il campo di un rettangolo scalato non è più una distanza credibile (R3).
  Al tocco anche l'**icona** risponde: si sfoca appena e cresce con il vetro (R4 B4), con una sfocatura sul layer del
  contenuto (API 31+) e la stessa scala della geometria.
- *I numeri di LibrePods.* Pressione, crescita (tondi +50%, tetto 24 dp), deriva e allungamento vengono da LibrePods
  (GPL-3.0, `ui/fluid/FluidPress.kt:1-29`) e li fissa `FluidPressTest`. Apple misura ×1,2. Si cambia solo dopo la scelta di
  Alessio; il codice resta GPL comunque.
- *Bagliore* (H2): funzione della distanza dal dito valutata nello spazio del **contenitore**: i pezzi dello stesso campo
  la ricevono da soli, le lastre separate dello stesso contenitore ricevono lo stesso punto e lo stesso raggio. Sta nello
  strato della luce: non rifà la sfocatura.
- *Controlli* (H4): pomello bianco → lente limpida che cresce oltre la traccia → richiusura. La goccia c'è e i suoi tempi
  sono fissati dai test: si confrontano con B5 e si ritoccano dove si scostano. Cursore: inerzia, tacche, valore neutro,
  senza pomello.
- *Luce che si muove* (M4). **Spenta di serie, per decisione** (sezione 2): `LocalFluidGlassMotionLight` vale `false`
  finché l'app non lo fornisce o l'utente non lo accende dalla riga facoltativa di `fluidAppearanceSection(…,
  glassMotionLight, onGlassMotionLightChange)`, come per il cursore di F2.2. Accesa: `TYPE_GAME_ROTATION_VECTOR` (o
  accelerometro con passa-basso) ruota la direzione dei riflessi (`reflexDir`) di pochi gradi; uno stato per finestra;
  il sensore si registra solo se la luce è accesa e c'è un vetro in scena, e si ferma a telefono fermo, in risparmio
  energetico, con le animazioni ridotte. La luce che corre sul bordo alla comparsa di un elemento importante non dipende
  dal sensore e resta di serie.
- *Taglia d'ambiente* (F6.4). `LocalFluidGlassSize` porta la taglia dei tasti; `FluidGlassSize.iconSize` passa da metà a
  **0,6 del vetro** (24 / 26 / 32 dp, R6; oggi 20 / 22 / 27: `ui/fluid/FluidGlassControls.kt:92`) e `LocalFluidIconSize` ne
  discende; fogli e popover dell'host riportano taglia e stile ai valori di serie (iOS 27: un foglio non eredita lo stile
  della barra che lo apre).
- *Azioni a scorrimento* (L3). In iOS 27 l'azione è una capsula colorata con il glifo e l'etichetta sotto. La riga
  si sposta, si arrotonda e resta aperta al rilascio parziale. F6.6b usa la molla critica misurata in F6.6 per
  l'assestamento sulla posa aperta e la chiusura. Una sola riga aperta per gruppo o `FluidSwipeActionsContainer`.
- *Accessibilità del materiale* (M11): trasparenza ridotta → più velo; contrasto aumentato → bordo di contrasto (c'è:
  `ui/fluid/GlassContrast.kt`); movimento ridotto → niente elastico, niente flessione, niente sensore.

**Bersagli di R4.**

| grandezza | bersaglio | scheda, fiducia |
|---|---|---|
| pressione, tondo | ×1,19–1,20 in 133–167 ms, senza superamento | B4, media |
| bagliore | quasi al bianco in 233 ms; continua a salire finché il dito resta; parte sotto il dito e riempie una capsula in ≈330 ms | B4, media |
| tenuto | segue il dito: spostato di ≈0,23 D, ellisse ≈1,15:1 | B4, **a occhio** |
| rilascio | taglia di riposo a +167 ms; −2,7% a +167–200 ms; riposo a +330 ms; posizione oltre il riposo dell'11% dello spostamento | B4, media |
| molla del rilascio | smorzamento 0,55–0,60, rigidezza 150–200 | B4, **bassa** |
| bagliore al rilascio | si dimezza ogni ≈100 ms, spento a 500 ms | B4, media |
| bagliore propagato | si accende in ≈300 ms e si spegne in ≈300 ms | B4, **bassa** (prospettiva) |
| interruttore | scatto di ≈530 ms: lente in 70–100 ms, corsa 200 ms, chiusura 130 ms; lente ≈×1,5 il pomello | B5, media (la scala a occhio) |
| cursore | lente allungata ≈×1,5 nei tratti veloci; torna pomello in 130–200 ms | B5, a occhio |
| luce sul bordo | l'arco fa ¾ di giro in 8,5 s nella dimostrazione | B8, a occhio |
| luce dal movimento del dispositivo | detta, **non misurabile** (R4, R5) | spenta di serie (decisione); l'ampiezza a occhio |
| icona al tocco | si sfoca e cresce insieme al vetro | B4, osservato: **a occhio** |
| iOS 27 | tocco, bagliore, rilascio e controlli non rimisurati; Apple estende lo stesso comportamento al Mac | R5: invarianza dedotta |
| icona nel tasto | 0,6 del vetro: 24 / 26 / 32 dp per `Compact` / `Regular` / `Large` | R6 (altezza della sagoma 0,42–0,55 del tasto in Apple) |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F6.1 | Flessione a gel; crescita nella geometria; margine e clip | `gf/GlassBodyShader.kt`, `gf/GlassLightShader.kt`, `gf/GlassFieldKernel.kt`, `gf/GlassFieldGeometry.kt`, `ui/fluid/FluidPress.kt`, `ui/fluid/FluidGlassControls.kt`, `bd/DrawBackdropModifier.kt`, `fp/FluidPhysicsSurface.kt` (pressione), `test/fluid/FluidPressTest.kt` | F5B, scelta sulla crescita | G | Fable |
| F6.2 | Bagliore e luce ai vicini | `ui/glass/interaction/GlassInteraction.kt`, `ui/fluid/FluidGlassContainer.kt` (stato del tocco), `test/glass/interaction/GlowRecipeTest.kt` | F6.1 | G | Fable |
| F6.3 | Controlli che salgono nel vetro; cursore | `ui/fluid/FluidSwitch.kt`, `ui/fluid/FluidSlider.kt`, `ui/fluid/FluidControls.kt`, `ui/glass/interaction/GlassDrop.kt`, i test della goccia | F1B.3 | G | Fable |
| F6.4 | Stili, larghezza e taglia d'ambiente dei tasti: `LocalFluidGlassSize`, `iconSize` a 0,6 del vetro, valori di serie dentro fogli e popover; la scelta 44 / 46 dp del vetro, se è rimasta aperta | `ui/fluid/FluidGlassButtonStyle.kt`, `ui/fluid/FluidGlassControls.kt` (dopo F6.1), `ui/fluid/FluidIcon.kt`, `ui/fluid/FluidMetrics.kt`, `ui/fluid/FluidGlassModalHost.kt` e `ui/fluid/FluidGlassSheet.kt` (un fornitore ciascuno) | F6.1 | G | Opus |
| F6.5 | Luce che si muove: sensore **spento di serie**, `LocalFluidGlassMotionLight`, riga nelle impostazioni d'aspetto; corsa sul bordo | `gf/GlassLightEnvironment.kt`, `ui/theme/FluidTheme.kt` (un fornitore), `ui/fluid/FluidAppearance.kt` (una riga), `test/glass/field/GlassLightEnvironmentTest.kt` | F1B | G | Opus |
| F6.6 | Contenuto: metriche di liste e moduli, campi, stepper di vetro (non c'è), azioni a scorrimento con l'aspetto di iOS 27 (R5 L3) e coerenti col contestuale | `ui/theme/FluidComponents.kt`, `ui/fluid/FluidGroupedItems.kt`, `ui/fluid/FluidTextField.kt`, `ui/fluid/FluidSwipeActions.kt`, `ui/fluid/FluidStepper.kt` | — | G | Opus |
| F6.7 | Accessibilità del materiale; il vetro che recede quando la finestra non è attiva (solo in multi-finestra) | `gf/GlassRecipe.kt`, `ui/fluid/GlassContrast.kt`, `test/fluid/FluidSystemContrastTest.kt` | F6.1 | G | Opus |
| F6.8 | Galleria (`TouchLab`), tracce, schede | `sample/…/TouchLab.kt`, `sample/…/ControlsTab.kt`, `test/glass/field/trace/`, `ref/componenti/controlli.md`, `ref/componenti/controlli-gesto.md` | F6.1–7 | G | Opus |
| F6.9 | **S5** e rapporto (tocco; prima volta sull'S25: prima l'APK di riferimento della 3.1.2 conservato in F0, poi la build nuova, sugli scenari di F7.1) | `artifacts/liquid-glass/sessioni/S5.md`, `stato.md` | tutti, e F7.1 | G, D | orchestratore + Opus |

F6.3, F6.5 e F6.6 hanno perimetri disgiunti da F6.1 e possono scrivere mentre F6.1 lavora. S5 usa gli scenari di misura:
F7.1 si scrive **prima** di S5, appena F6.8 è chiuso.

**Risultati osservabili.** Un tasto premuto cresce, si accende dal punto del dito, lo segue allungandosi, e al rilascio
torna con un solo piccolo sottopasso; in una barra il bagliore arriva ai gruppi vicini; il pomello dell'interruttore
diventa una lente che lascia vedere la traccia; un tasto principale è tinto con la tinta che segue lo sfondo; di serie
inclinando il dispositivo non succede niente, e con la luce dal movimento accesa dalle impostazioni d'aspetto i riflessi
si spostano di poco; un foglio aperto da una barra con tasti `Compact` ha i tasti alla taglia di serie.

**Come si verifica.** Movimento: `tasto` contro `rif/collage/B4_tocco_tasto_f6940-7018_ogni2.jpg` con `curve` su taglia e
luminanza; `capsula-trascinata` contro `B4_flessione_capsula_f7300-7384_ogni2.jpg`; `bagliore-vicini` contro
`B4_bagliore_propagato_f21776-21880_ogni3.jpg` e `B4_bagliore_play_f21934-22036_ogni3.jpg`; `interruttore` contro
`B5_interruttore_f7752-7880_ogni2.jpg`; `cursore` contro `B5_cursore_f8040-8146_ogni2.jpg`; `luce-bordo` contro
`B8_luce_sul_bordo_f19975-20235_ogni8.jpg`. Banco fermo: `f6/flessione-*` (cinque deformazioni fino a 1,2: lo spessore del
filo non deve variare a vista). Test: `FluidPressTest` (numeri nuovi, se scelti), `GlassDropSquashTest`,
`GlassDropFaceTest`, `GlowRecipeTest`, `GlassLightEnvironmentTest` (spenta di serie: nessun ascoltatore del sensore
registrato; accesa: registrato solo con un vetro in scena), `FluidTouchTest` in `sample/src/testDebug`; `tasto-interrotto`
(rilascio a metà crescita) con `first` e `last`. Backlog → S5: il tocco è la cosa che il banco giudica peggio; in S5 si
registra tutto a 120 Hz su tablet e telefono, e sul telefono prima la 3.1.2 di riferimento.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F6-a | flessione: il contorno cede, non è una scala; il filo resta dello stesso spessore | 9 |
| F6-b | risposta al dito: la luce parte nel fotogramma del contatto; il rilascio ha un solo sottopasso | 9 |
| F6-c | la luce arriva ai vicini e non rifà la sfocatura di nessuno (contato) | 8,5 |
| F6-d | controlli: pomello → lente → pomello senza scalini, contro B5 | 8,5 |
| F6-e | movimento ridotto e trasparenza ridotta rispettati dal materiale nuovo | 7,5 |
| F6-f | costo di un gesto continuo su un tasto e su una capsula larga (misurato in S5) | 7 |

**Rischi e ripieghi.** Il gesto continuo ripaga la catena a ogni fotogramma (rischio 1): se C1 è stato chiuso con il corpo a
un layer e S5 lo smentisce sulle capsule larghe, la flessione dei grandi si riduce alla luce e allo spostamento, e la
deformazione resta ai piccoli. Il contenuto che segue con una trasformazione di layer si stacca dal vetro a deformazioni
forti: tetto più basso per le lastre con testo. Il sensore consuma: è spento di serie per decisione, e S5 misura quanto
costa acceso, per scriverlo nella scheda accanto all'interruttore.

**Scelte di gusto.** Crescita del tasto: ×1,2 (Apple) / ×1,5 (oggi) / via di mezzo. Intensità del bagliore sul tema chiaro.
Luce dal movimento (spenta di serie, già deciso): quanto si spostano i riflessi quando è accesa. Quanto lontano arriva la
luce ai vicini. L'icona al tocco: si sfoca e cresce (Apple) / cresce soltanto. Azioni a scorrimento: tondo con etichetta
sotto (iOS 27) / com'è oggi.

---

### F6B · Elementi dinamici preconfigurati

**Fase aggiunta l'11 novembre 2026 su decisione di Alessio** («si meritano una fase dedicata alla creazione/modifica di
elementi di qualità preconfigurati»). Sta dopo F6 perché usa tutto ciò che viene prima (motore unico, adattività, piano
flottante, barre dichiarate, menu, fogli, tocco) e prima di F7 perché l'ottimizzazione deve misurare anche questi.

**Scopo.** Dare alle app, già fatti e di qualità, gli **elementi che sono parte dell'interfaccia e non della pagina** e
che si trasformano: oggi ogni app se li costruisce da sé, «e maluccio». Ognuno ha dei **preset** pronti e una forma
dichiarativa per farne uno su misura; ognuno è un viaggio d'oro e ne segue il protocollo (F1B).

**Cosa entra di sicuro** (commenti di Alessio agli spunti; l'elenco completo, con le priorità, esce dalla ricerca **R8**,
`ricerca/componenti-dinamici.md`, e dalle sue risposte):

| elemento | cosa ha detto Alessio | note |
|---|---|---|
| **barra delle azioni di selezione** | «mi piace: tante app hanno una barra, ma è fatta da loro e maluccio» | con la selezione multipla la tab bar (o la barra in basso) si trasforma nelle azioni e torna com'era alla fine |
| **tasti con stato di lavoro ed esito** | «molto utile», da allargare: l'aeroplanino dell'invio di una mail che prima «si carica» e, a invio riuscito, **parte** | una famiglia: l'esito è animato secondo il significato dell'icona (invia, salva, scarica, elimina, copia…), con l'esito negativo; è il riscontro all'azione che ogni app deve dare |
| **filtri e suggerimenti a pillole sotto il campo di ricerca** | «vanno bene per qualsiasi campo di ricerca che ha dei suggerimenti: molto comune» | parte del campo di inserimento dinamico di F4B: qui i preset |
| **barra sopra la tastiera** | «ottima idea, con dei preset e poi la possibilità di crearla su misura all'inserimento in un'app» | preset (formattazione, suggerimenti, azioni rapide, passaggio fra campi) più la forma dichiarativa |
| **un elemento che diventa pagina** | il mini lettore sopra la tab bar è «un caso abbastanza isolato», ma il motore deve reggere meglio «pulsanti o elementi che si trasformano a pagina intera, portando di fatto a una nuova pagina» | la geometria è dello zoom fra pagine di F5B: lì si costruisce, qui i preset (mini lettore, card, tasto principale) |
| **il campo di inserimento dinamico** | vedi F4B | qui i preset d'uso (ricerca, messaggio, nota, domanda all'assistente) |

**Dopo R8** (`ricerca/componenti-dinamici.md`, 23 idee) Alessio ha commentato anche le idee nuove (2026-11-11, sera):

| idea di R8 | risposta di Alessio | dove il bisogno è provato |
|---|---|---|
| 10 · avviso che nasce dal tasto, con Annulla | **accettato** | Mail («Invio in corso… Annulla», UX-CMP-08); con i tasti con esito fa il viaggio composto «Invia» |
| 11 · pillola di attività (un lavoro lungo in corso) | **accettato, «da integrare con gli altri elementi in alto»**: non un oggetto a parte, ma un elemento del modello della barra in alto (F4A) che convive con titolo e tasti e si trasforma con loro | Mail (UX-INB-09), Gallery (`SyncIndicator.kt`), Transit (`NavOverlay.kt`), Notes e Fluidify |
| 3 · composer dentro il campo (cresce su più righe, allegati, invio) | **accettato** | PampAI, Mail |
| 9 · tasto diviso (azione più freccia che apre il menu dallo stesso vetro) | **accettato** | Mail («Invia ▾ Programma invio», UX-CMP-09) |
| 14 · pillola del titolo che diventa selettore | **accettato** | Weather (`LocationPill` → `LocationPane`), Mail (titolo = account), Notes (scelta della cartella) |
| 16 · fila di scelte che diventa menu | **accettato** dopo i casi d'uso («serve più che altro per accessibilità, ma ci sta»): come comportamento di serie dei filtri a pillole, non come componente a sé | Transit (`ChipLayoutTest.kt`: i chip impaginati a mano per il testo grande) |
| 15 · pannello persistente a più altezze | **fuori** («non importa») | Transit (`BottomPanelHost.kt`), in parte Weather e Gallery |
| 5 · «trova nella pagina» | **accettato** («ci sta sì»): un modo del campo di inserimento | Notes (`TranscriptSearchBar.kt`) |
| 17 · barre che si nascondono sul contenuto immersivo | **trasformata e approvata**: non le barre da sole, ma **i visori di file** (vedi sotto) | Fluidify (`FullScreenVideo.kt`), Gallery (`ViewerScreen.kt`): a mano funziona già |

Entrano quindi in F6B, oltre ai sei della tabella sopra: **10, 11, 3, 9, 14, 16, 5**, e **i visori di file**. Fuori: 15.
Non commentate e quindi fuori per ora: tasto principale flottante (13, già in F5A), controllo che si espande dal tasto (18),
aggiornamento tirando (19), indicatore di posizione con anteprima (20), permesso nel punto in cui serve (21).

**I visori di file (idea di Alessio, 2026-11-11, «richiede del lavoro più serio, ma può risultare utile: approvato»).**
Parole sue: «estendendo lo scope potremmo fare dei file viewer, che si adattano in base a cosa viene mostrato»; dei
**preset per visori di diversi tipi di file**, «non solo per video, ma anche per foto, documenti, audio e roba simile»;
serve a Universal Converter (`C:\VibeCoded Projects\universal_converter`), che oggi ha un visore per pochi tipi, e
prepara le fondamenta per un progetto possibile in futuro: un'app archivio con un visualizzatore nello stesso stile per
la maggior parte dei formati, con strumenti di modifica integrati, «una sorta di Anteprima di Apple sul Mac». Quindi:
- un **telaio comune** del visore: contenuto a schermo pieno, barre e capsule che si ritirano a un tocco e tornano (è
  l'idea 17 di R8), gesti (ingrandire, sfogliare, chiudere trascinando: lo zoom da e verso la miniatura è quello di
  F5B), barra delle azioni e **posto per gli strumenti** (annotare, ritagliare, ruotare…) dichiarati dall'app, pannello
  delle informazioni, sfogliare più file;
- i **preset per tipo**, che si adattano a ciò che viene mostrato: immagine (c'è `FluidImageViewer`: è il punto di
  partenza, da rivedere), video, audio, documento a pagine, testo e codice, e il ripiego «tipo sconosciuto»; l'elenco
  preciso dei tipi e cosa fa ciascuno si decide con una ricerca breve all'inizio di F6B, guardando Universal Converter,
  Gallery e Fluidify;
- **dove sta**: l'interfaccia del visore nell'engine; ciò che decodifica (riproduzione, resa delle pagine) in un modulo
  a parte e facoltativo, perché `engine-ui` non deve portarsi dietro librerie pesanti: i preset ricevono il contenuto
  già reso da chi lo sa rendere. È la parte più grossa della fase, e se cresce diventa una fase sua (F6C). **Il 21 novembre è diventata F6C**, sotto.

**Scelte di Alessio sull'impostazione della fase (2026-11-11, sera: «va bene così» sulle opzioni consigliate):**
- **ordine**: barra delle azioni di selezione → tasti con stato ed esito → avviso che nasce dal tasto, con «un elemento
  che diventa pagina» portato avanti in parallelo (è motore: F5B.3 e F4A.6); poi gli altri;
- **preset dei tasti con esito nella prima versione**: invia, salva, copia, scarica/carica, preferito;
- **un elemento che diventa pagina**: la versione completa: sagoma continua e interrompibile, il dito che guida apertura
  e chiusura, la pagina d'arrivo è una rotta vera (indietro, collegamenti, ripristino). La migrazione di Fluidify e Gallery,
  prevista allora come incarico a parte, **è tolta dal piano** il 21 novembre: la fa Alessio, a mano, quando vuole;
- **campo dall'alto**: decide **l'app, pagina per pagina**, se resta in cima o sale sopra la tastiera; i tasti
  inglobati si sfocano, rientrano nel campo e tornano alla chiusura.

**Il progetto della fase** è stato scritto il 21 novembre 2026, all'inizio di F6B, dalla bozza del 19 novembre
(`artifacts/liquid-glass/sessioni/f6b-piano/bozza-f6b.md`) e dalle risposte di Alessio a cinque giri di domande a scelta
(sotto, «Scelte di Alessio del 21 novembre»). Le fasi prima dovevano **non chiudere strade** a questi elementi: il
modello delle barre di F4A si sostituisce a metà pagina, il campo di F4B accetta un contenuto sotto di sé, lo zoom di
F5B parte da un elemento qualsiasi. Il controllo è sotto, in «Cosa F6B trova pronto».

Percorsi abbreviati: `ui/` = `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/`, `test/` =
`engine-ui/src/test/kotlin/dev/antigravity/fluidengine/ui/`, `ref/` = `skill/fluid-engine/references/`, `sample/…/` =
`sample/src/main/kotlin/dev/antigravity/fluidengine/sample/`, `ai-ui/` =
`engine-ai-ui/src/main/kotlin/dev/antigravity/fluidengine/aiui/`, `richtext/` =
`engine-richtext/src/main/kotlin/dev/antigravity/fluidengine/richtext/`.

**Scopo e perimetro.**

Le app ricevono già fatti gli **elementi che appartengono all'interfaccia e non alla pagina** e che si trasformano. Oggi
ogni app li costruisce da sé, «e maluccio» (Alessio). Ogni elemento ha dei **preset** pronti e una forma dichiarativa per
farne uno su misura. Ogni elemento è un viaggio d'oro e ne segue il protocollo (F1B). L'elenco dei viaggi d'oro si
allarga con quattro voci: (i) la barra di selezione; (j) «Invia», cioè il tasto con esito e l'avviso che nasce da lui;
(k) l'elemento che diventa pagina guidato dal dito; (l) il campo con il composer.

**Entra** (parole e scelte di Alessio, piano F6B):
- i sei della prima tabella:
  - la barra delle azioni di selezione;
  - i tasti con stato di lavoro ed esito;
  - i filtri e suggerimenti a pillole;
  - la barra sopra la tastiera;
  - l'elemento che diventa pagina;
  - i preset d'uso del campo di inserimento dinamico;
- le idee di R8 accettate:
  - 10 · l'avviso che nasce dal tasto, con Annulla;
  - 11 · la pillola di attività, **dentro il modello della barra in alto**;
  - 3 · il composer dentro il campo;
  - 9 · il tasto diviso;
  - 14 · la pillola del titolo che diventa selettore;
  - 16 · la fila di scelte che diventa menu, come comportamento di serie dei filtri a pillole e non come componente;
  - 5 · «trova nella pagina», come modo del campo;
- i visori di file (idea 17 trasformata), che diventano la fase **F6C** (sotto).

**Le scelte già prese l'11 novembre:**
- l'ordine: barra di selezione → tasti con esito → avviso dal tasto, con l'elemento che diventa pagina portato avanti in
  parallelo; poi gli altri;
- i preset dei tasti con esito della prima versione: invia, salva, copia, scarica/carica, preferito;
- l'elemento che diventa pagina nella versione completa;
- il campo dall'alto: lo decide l'app pagina per pagina; i tasti inglobati si sfocano, rientrano nel campo e tornano.

**Resta fuori:**
- 15, il pannello persistente a più altezze («non importa»);
- le idee non commentate: tasto principale flottante (13, già in F5A), controllo che si espande dal tasto (18),
  aggiornamento tirando (19), indicatore di posizione con anteprima (20), permesso nel punto in cui serve (21);
- **la migrazione delle app**, per scelta di Alessio del 21 novembre: «non facciamo migrare nessuno noi, sarò io,
  manualmente, ad andare nei progetti delle app quando voglio». F6B non tocca le app e non scrive note di migrazione;
  i casi delle app restano solo come scene della galleria, per provare che l'engine li regge (F6B-e);
- il ponte fra la pillola di attività e la notifica di sistema (Live Updates di Android 16). Il ponte è dell'app; il
  modello dei dati è lo stesso;
- i tasti con esito oltre i cinque preset (elimina con pressione lunga, sincronizza). Si possono fare con la forma
  dichiarativa, ma non hanno un preset;
- nei visori, gli strumenti di modifica veri. L'engine dà il posto e la barra; gli strumenti sono dell'app.

**Cosa F6B trova pronto (la regola «non chiudere strade»).**

Le tre condizioni che il piano poneva alle fasi precedenti, controllate il 19 novembre:
- **Il modello delle barre si può sostituire a metà pagina** (F4A): sì. La pagina scrive lo stato con un `if` e la barra
  fa il diff da sola (`ref/componenti/toolbar.md`, «Il caso tipo»). Manca il canale verso la tab bar, che non è della
  pagina ma della shell. È il cuore di F6B.1 e F6B.2.
- **Il campo di F4B accetta un contenuto sotto di sé**: sì. `FluidSearchSpec` ha gli slot `suggestions` e `scopes`
  (`ui/fluid/FluidSearch.kt`), posati da `FluidToolbarSearchOverlay` (`ui/fluid/toolbar/FluidToolbarSearch.kt:356-361`).
  Ha anche `purpose = Input` ed `expansion = StayAtTop | AboveKeyboard`.
- **Lo zoom parte da un elemento qualsiasi** (F5B.3): sì. `Modifier.fluidTransitionSource(id, ns, shape)` va su qualunque
  composable. La geometria è pura e scritta apposta per F6B (`ui/page/FluidZoom.kt`; `ref/componenti/pagine.md`,
  «Per F6B»).

Il resto che F6B riusa:
- il piano flottante con identità, unione, lente e contenuto che si sfoca (F3, F3.4);
- la DSL `toolbar { }`, che comprende `action(id, icon, label, menu)` (`ui/fluid/toolbar/FluidToolbar.kt:343`), le
  priorità, il trabocco e le sorgenti degli elementi;
- la barra in basso dichiarata (F4B.1);
- la ricerca dalla lente al campo, sopra la tastiera (F4B.2);
- la tab bar sul piano, con l'accessorio (F4B.3);
- il viaggio in tre tempi del menu e del contestuale (F5A);
- popover, avviso e conferma che nascono dalla sorgente in tre tempi, il foglio a detent e lo zoom (F5B);
- la pressione, il bagliore, gli stili e la taglia d'ambiente (F6);
- `FluidSelectionState`, `FluidNotificationHost`, `FluidFloatingCapsule`, `FluidSearchField` (con `navigation`),
  `FluidTokenField`, `FluidChip`, `FluidComposer` (in engine-ai-ui), `FluidRichTextToolbar` (in engine-richtext),
  `FluidImageViewer` con `fluidZoomable`, `FluidFileKind` e `FluidScrubber`.

**Progetto tecnico.**

Per ogni elemento: cosa riusa, cosa manca, dove sta, l'API e cosa fa Apple. Firme e nomi sono una
proposta: i nomi dei parametri secondari li fissa il pacchetto, come nella 3.13 del piano.

**Due regole valgono per tutti gli elementi:**
- **Compatibilità (3.11).** Non si aggiungono valori agli enum pubblici: rompono i `when` esaustivi delle app. Le
  posizioni nuove, come la tastiera, sono funzioni dello scope che portano un valore interno. I campi nuovi delle data
  class pubbliche (`FluidSearchSpec`, `FluidNotification`) vanno **in coda**, con un valore di serie.
- **Viaggio d'oro.** Ogni elemento nasce da qualcosa e torna in qualcosa. Non c'è mai un fotogramma in cui sorgente e
  arrivo sono leggibili insieme (la regola di F5B-a). Il contenuto che cambia identità entra sfocato (R7).

**1 · Barra delle azioni di selezione.**

- **Riusa:**
  - il modello e la DSL della barra (F4A): «Seleziona» → «Fine», il titolo che diventa «3 selezionate» con lo scambio
    sfocato, le azioni con priorità e trabocco «···»;
  - la barra in basso dichiarata (F4B.1);
  - `FluidSelectionState` con «Seleziona tutto» su liste paginate (`AllExcept`), `FluidSelectionBackHandler` e
    `FluidSelectionMark`;
  - le posizioni di `FluidFloatingCapsulePlacement` (`ReplacingTabBar`, `AboveTabBar`).
- **Manca:**
  1. **Il canale verso la tab bar.** La tab bar sta nella shell e legge il `FluidChromeController`
     (`ui/fluid/FluidScreen.kt:188`). Oggi la pagina le passa solo il fondale. Serve uno stato interno
     `bottomReplacement`: la dichiarazione della barra in basso della pagina **davanti**, con il segno «sostituisce la
     tab bar». Si elegge come `activeBackdrop`, quindi durante un gesto indietro vale la pagina in cima (D1).
  2. **La trasformazione nella tab bar** (F6B.2). La pillola delle schede **diventa** la capsula delle azioni dentro lo
     stesso contenitore del piano. Le icone delle schede escono sfocate, quelle delle azioni entrano sfocate (F3.4) e la
     larghezza cambia in continuo. Il tondo prominente o della ricerca confluisce nel vicino oppure diventa il vetro di
     «···». Alla fine si fa il viaggio inverso. È la parola di Alessio: la tab bar «si trasforma nelle azioni e torna
     com'era».
  3. **Un preset che scrive tutto in una riga sola**: il titolo col conteggio (area viva per TalkBack), «Seleziona tutto»
     o «Deseleziona», «Fine», le azioni in basso, il back che esce dalla selezione e non dalla pagina.
  4. **Il gesto indietro durante la selezione** segue la regola D1: niente cambia finché il gesto non è confermato; al
     rilascio la barra torna tab bar. Oggi `FluidSelectionBackHandler` registra un `BackHandler` semplice, che scatta al
     rilascio: D1 dovrebbe valere già. Va verificato con il gesto predittivo e scritto in un test.
  5. **Il tablet con la barra laterale** (scelta di Alessio): la barra delle azioni sta nel pannello della lista, come
     fa già Notes. Rail e barra laterale non si trasformano.
- **Dove:**
  - `ui/fluid/toolbar/FluidSelectionToolbar.kt` (nuovo): l'estensione dello scope e i preset;
  - un aggancio in `ui/fluid/FluidScreen.kt` (pubblica la sostituzione e compone il back della selezione);
  - un aggancio in `ui/page/FluidPageAnchoredBar.kt` (lo stesso per la barra dell'host);
  - `ui/fluid/FluidFloatingTabBar.kt` (F6B.2).
- **API** (SwiftUI `EditMode` + `List(selection:)` + `ToolbarItemGroup(placement: .bottomBar)` + la tab bar nascosta con
  `toolbarVisibility(.hidden, for: .tabBar)` → engine):
  - `FluidToolbarScope.selection(state: FluidSelectionState<*>, count: Int?, onSelectAll: (() -> Unit)?, onDone: () ->
    Unit, placement: FluidSelectionBarPlacement = ReplacingTabBar, actions: FluidToolbarScope.() -> Unit)`;
  - le posizioni `ReplacingTabBar`, `AboveTabBar`, `Top` (per le pagine senza barra in basso, come Notes) e `Floating`
    (come Gallery);
  - i preset `FluidSelectionActions.mail(…)`, `.gallery(…)`, `.files(…)`, `.deleteOnly(…)`: funzioni che ricevono le
    callback e scrivono azioni, priorità e trabocco;
  - le righe cambiano solo lo spazio `leading`, che ospita il segno di selezione, così la lista non salta.
- **Apple:** la barra che cambia contesto è R1 C6 e R4 B2 (misurata). La barra in basso è R1 B8. **La selezione in iOS 26
  (Foto, Mail, File) non è documentata né misurata** (R8: le fonti non descrivono la barra). Serve una ricerca breve
  (F6B.0) su un video o una registrazione di Foto o File in modalità «Seleziona».

**2 · Tasti con stato di lavoro ed esito (invia, salva, copia, scarica/carica, preferito).**

- **Riusa:**
  - lo scambio sfocato delle icone (F3.4, R7);
  - la pressione e il bagliore (F6.1, F6.2);
  - gli stili e la taglia d'ambiente (F6.4);
  - la DSL della barra e `FluidCapsuleAction`;
  - l'aptica dell'engine, con un evento per ogni momento.
- **Manca tutto il resto:**
  1. **Lo stato**, puro e posseduto dall'app: `FluidActionState` con `Idle`, `Working(progress: (() -> Float)?)`,
     `Succeeded`, `Failed`, `Cancelled`. Il tasto non contiene logica: la rotazione e la ricomposizione non lo azzerano,
     perché lo stato sta nel modello dell'app.
  2. **Un esecutore facoltativo**, `rememberFluidActionRunner(minWorking = 300 ms, hold = …)`. Trasforma una funzione
     `suspend` negli stati con le regole di R8:
     - un lavoro più breve di ≈300 ms non mostra «lavoro» ma solo l'esito;
     - il tasto è spento mentre lavora;
     - l'esito resta per un tempo per preset, poi si torna a riposo, oppure l'esito resta se lo si chiede.
  3. **I glifi animati dei cinque preset** (F6B.3b), disegnati e non presi da un'immagine:
     - **Invia**: l'aeroplanino «si carica» mentre lavora; a riuscita **parte** in diagonale (traslazione più la
       sfocatura uniforme di R7, non di moto); a fallimento torna indietro con una scossa del solo contenuto e passa a «Riprova».
     - **Salva**: anello, poi la spunta si disegna; a fallimento una X.
     - **Copia**: nessun lavoro; l'icona diventa spunta per ≈1 s.
     - **Scarica e Carica**: la freccia diventa un anello con la percentuale, con pausa e ripresa; a riuscita la freccia
       cade nell'anello pieno e diventa spunta.
     - **Preferito**: ottimistico. Si riempie subito con un piccolo rimbalzo; se l'app lo rifiuta torna vuoto con una
       scossa.

     I simboli di Material Symbols sono forme piene, non tratti: «disegnare» la spunta va fatto con una maschera che la
     rivela lungo il suo verso, non con il taglio del tracciato.
  4. **Una larghezza fissa**, la più larga fra gli stati. È necessaria perché il piano non regge un pezzo la cui misura
     segue un valore continuo (`ref/componenti/piano-flottante.md`, «Cosa non fa ancora»). Anello e percentuale sono
     contenuto e non toccano il vetro. Le cifre sono tabulari.
  5. **L'accessibilità**: TalkBack annuncia «Invio in corso…», «Inviato», «Invio non riuscito» con un'area viva. Con il
     movimento ridotto l'esito è un cambio d'icona senza moto.
  6. **Le due scelte di Alessio** (21 novembre):
     - l'esito negativo fa tremare **solo il contenuto**, con la tinta d'errore dentro il vetro; il vetro resta fermo
       e i vicini non saltano;
     - il lavoro dei preset senza un gesto proprio (Salva, Carica) è **un anello sottile attorno all'icona**, dentro il
       vetro, con la percentuale quando c'è.
- **Dove:**
  - `ui/fluid/action/FluidActionState.kt`, `FluidActionButton.kt` e `FluidActionGlyphs.kt` (tutti nuovi);
  - un parametro su `button`, `primary` e `confirm` della barra (`ui/fluid/toolbar/FluidToolbar.kt` e
    `FluidToolbarModel.kt`: la chiave del contenuto comprende lo stato);
  - un parametro in coda su `FluidCapsuleAction` (`ui/fluid/FluidFloatingCapsule.kt`).
- **API** (UIKit `UIButton.Configuration.showsActivityIndicator`, SwiftUI `symbolEffect` e
  `contentTransition(.symbolEffect(.replace))`, le animazioni di disegno di SF Symbols 7 → engine):
  - `FluidActionButton(preset: FluidActionPreset, state: FluidActionState, onClick, label: String?, style)`;
  - nella barra: `button(id, icon, label, onClick, …, action = FluidActionPreset.Send, state = …)`;
  - nella capsula: `FluidCapsuleAction(…, action = …, state = …)`;
  - i preset `FluidActionPreset.Send`, `Save`, `Copy`, `Download`, `Upload`, `Favorite`;
  - un preset su misura: `FluidActionPreset.custom(idle, working, success, failure)`, con icone e glifi animati scelti
    fra quelli dell'engine.
- **Apple:**
  - il tasto con l'indicatore di attività al posto dell'immagine è in R1 K7 (documentato);
  - il riscontro sull'esito è nella HIG Feedback (R8);
  - le animazioni Draw e Magic Replace di SF Symbols 7 (WWDC25 337, R8) sono documentate, ma **i loro tempi non sono
    misurati**: serve una ricerca breve (F6B.0) sulla clip della sessione 337;
  - l'aeroplanino che «parte» è un'idea di Alessio e Apple non ne ha un riferimento: si fa a occhio.

**3 · Avviso che nasce dal tasto, con Annulla.**

- **Riusa:**
  - `FluidNotificationHost` con `inlineActions` (fino a due), `replaceGroup` (un solo Annulla per le azioni di massa),
    `updateCurrent` (per il conto alla rovescia e per «Inviata») e `showForResult` (`ref/componenti/notifiche.md`);
  - il viaggio in tre tempi dalla sorgente di F5B.1 (raccolta, viaggio, posa) e la sua chiusura in 250 ms;
  - le sorgenti di F5A.1, comprese quelle degli elementi della barra.
- **Manca:**
  1. **La sorgente nella notifica**: `FluidNotification(…, source: FluidTransitionSource? = null)`, in coda. Il riquadro
     e la forma si leggono **quando si pubblica**, perché la pagina può essere già chiusa (il compositore di Mail):
     l'avviso nasce da quel punto anche se il tasto non c'è più (R8, scheda 10).
  2. **Il viaggio**: la faccia del tasto si spegne mentre la goccia si raccoglie; la goccia va al punto di posa, vicino al tasto (scelta di Alessio), e la
     card si apre attorno a lei col testo sfocato e piegato dalla lente; poi si posa. All'uscita torna nel tasto se il
     tasto è ancora lì, altrimenti scivola via come oggi.
  3. **Il conto alla rovescia dell'Annulla**: un anello che si svuota attorno ad «Annulla» (scelta di Alessio). La scadenza resta dell'app, come dice la scheda
     delle notifiche.
  4. **Il viaggio composto «Invia»**: il tasto con esito riesce, l'aeroplanino parte, l'avviso nasce dal tasto e poi si
     aggiorna in «Inviata». Facoltativo: «Annulla» riapre il compositore con un elemento che diventa pagina, con
     l'avviso come sorgente (F6B.5).
- **Dove:**
  - `ui/fluid/FluidNotification.kt` (il campo e la coda);
  - `ui/fluid/FluidNotificationSource.kt` (nuovo: la lettura della sorgente e il viaggio).

  **Incognita architetturale, da sciogliere all'inizio del pacchetto.** Il viaggio in tre tempi oggi vive nell'host dei
  modali, nei file di F5A e F5B. L'host delle notifiche è un altro host alla radice. Ci sono due strade:
  - (a) il codice del viaggio si estrae in un punto comune; il pacchetto dichiara i file prima di scrivere;
  - (b) l'avviso con sorgente si presenta attraverso l'host dei modali come presentazione parallela, senza velo, e la
    coda resta di `FluidNotificationHostState`.

  Il pacchetto sceglie e lo scrive.
- **API:**
  - `host.show(FluidNotification(…, source = rememberFluidToolbarTransitionSource("send")))`;
  - i preset `FluidNotification.undo(title, seconds, onUndo, source, group)`, `.result(success, …)` e
    `.reminder(action, …)`;
  - SwiftUI non ha un equivalente.
- **Apple:** le presentazioni che nascono dalla sorgente sono R1 P4 e P5, documentate e misurate in F5B. L'avviso
  «Annulla invio» di Mail di Apple compare **in alto nella posta in arrivo, fra il titolo e le categorie**, e non nasce dal
  tasto (F6B.0, dalle guide di iOS 26 e 27; nessun filmato del viaggio). La nascita dal tasto è nostra: è l'estensione
  della regola di F5B.

**4 · Un elemento che diventa pagina (versione completa).**

- **Riusa** lo zoom di F5B.3:
  - la sagoma continua fra la sorgente e la pagina, sulla molla di Apple a 0,355 s nei due versi;
  - il dito che chiude e riporta nella sorgente (`FluidZoom.follow`), la sorgente consumata e il ripiego senza salti;
  - la regola della barra ferma che si trasforma;
  - le interruzioni conservate (F4A.6);
  - le rotte di `FluidNavHost` con `zoomSource = { entry -> … }`.
- **Manca** (R8, scheda 12, punti 1–5, e la scelta C di Alessio):
  1. **Il dito che apre.** Oggi il push parte solo da un tocco. Serve un push guidato dal gesto, che parte dalla
     sorgente e si interrompe e inverte in ogni punto: `Modifier.fluidOpenGesture(direction = Up, onOpen)`.
  2. **La chiusura trascinando in giù.** `FluidBackSwipe` conosce solo `EdgeOnly` e `Anywhere`, cioè orizzontale
     (`ui/page/FluidPageTransition.kt:49`). Serve una chiusura verticale per il mini lettore e per i visori. Va
     aggiunta come opzione di una classe nuova o come parametro, non come valore dell'enum.
  3. **L'elemento condiviso e i tre tratti disgiunti**: la faccia della sorgente esce; l'elemento condiviso (copertina,
     miniatura) riempie lo spazio viaggiando sul proprio riquadro; la chrome d'arrivo sale per ultima.
     `Modifier.fluidSharedElement(key, ns)` va nella sorgente e nella pagina. L'host lo disegna fra i due riquadri sullo
     stesso orologio della sagoma.
  4. **«Cresce»** (scelta di Alessio del 21 novembre): la sagoma parte di vetro, col materiale della pillola, **resta
     vetro per tutta la corsa e diventa opaca solo all'arrivo**. Al tocco è un'esplosione rapida del tasto, cioè del
     vetro liquido, nella pagina; arrivato, il vetro si solidifica nella versione opaca, in modo naturale. Non deve
     dare fastidio: la sfocatura e lo scurimento dello sfondo crescono in modo progressivo, con una curva scelta perché
     il passaggio non sembri strano. Il trascinamento va curato allo stesso livello: col dito la sagoma resta vetro
     finché non si posa, e sfocatura e scurimento seguono la corsa del dito con la stessa curva.
  5. **Rotta vera**: back stack, collegamenti e ripristino dopo la morte del processo. Dopo il ripristino la pagina è
     aperta senza viaggio, e il ritorno cerca la sorgente oppure usa il ripiego.
  6. **Il tablet**: se la destinazione è un pannello (`FluidPaneScaffold`), la sagoma cresce fino ai bordi del pannello.
  7. **La rotazione a metà viaggio**: si riparte dalla geometria nuova con lo stato intatto.
- **I preset** (`FluidZoomStyle`):
  - **Zoom**: una card o una miniatura diventa pagina, con l'elemento condiviso. È il caso della griglia e del visore
    di Gallery;
  - **Sale**: un accessorio in basso diventa la pagina intera, guidata dal dito. È il mini lettore di Fluidify. La
    sorgente è il contenuto dell'accessorio, che l'app marca da sé, quindi la tab bar vendored non si tocca;
  - **Cresce**: una pillola di vetro diventa pagina o pannello. È la pillola della località di Weather;
  - **Dalla barra**: un tasto della barra diventa pagina («Scrivi» → compositore di Mail), con
    `rememberFluidToolbarTransitionSource`.
- **Dove:**
  - `ui/page/FluidPageHostState.kt`, `FluidPageInput.kt` e `FluidPageTransition.kt` (F6B.5a);
  - `ui/page/FluidZoom.kt`, `FluidSharedElement.kt` (nuovo), `FluidPageMotion.kt` e `FluidPageHost.kt` (F6B.5b);
  - `ui/page/FluidZoomPresets.kt` (nuovo) e i due casi delle app in galleria (F6B.5c).
- **API** (SwiftUI `matchedTransitionSource` + `navigationTransition(.zoom)` → engine):
  - `composable(route, transition = FluidPageTransition.Expand, zoomSource = …, zoom = FluidZoomStyle.Rise, dismiss =
    FluidPageDismiss.Down)`;
  - `Modifier.fluidOpenGesture(…)` e `Modifier.fluidSharedElement(key, ns)`;
  - con `FluidPageHost` gli stessi parametri per chiave.
- **Apple:**
  - lo zoom è R1 V4 e P3, documentato. La molla è misurata in F5B.3 e corretta a tempo vero da corr-zoom (WWDC24 10145, critica, 0,355 s);
  - il mini lettore che diventa «In riproduzione» di Musica è osservabile ma non è in R1 né in R4: serve una ricerca
    breve (F6B.0) su un video in cui si apra col dito;
  - **la dissolvenza di Apple all'arrivo è ancora una domanda aperta di F5B.3** (`stato.md`) e vale anche qui.

**5 · Il campo di inserimento dinamico: i preset d'uso.**

- **Riusa** F4B.2 per intero:
  - la lente da 44 dp che diventa campo da 40 dp sul piano;
  - i vicini che si ritirano;
  - la salita sopra la tastiera (`searchImeViewport`);
  - `purpose = Search | Input` e `expansion = StayAtTop | AboveKeyboard`, scelte dalla pagina, come ha deciso Alessio;
  - `suggestions` e `scopes` in linea;
  - il testo che entra con la sfocatura;
  - lo stato salvato.
- **Manca:**
  1. **I preset** come costruttori di `FluidSearchSpec`. Ognuno decide icona, segnaposto, il tasto a destra (cancella,
     invio), il comportamento all'invio (chiude o resta aperto) e se il testo va a capo:
     - `FluidSearchSpec.search(…)`, la ricerca di oggi;
     - `.message(…)`, che resta aperto dopo l'invio;
     - `.note(…)`;
     - `.assistant(…)`;
     - `.findInPage(…)`, il punto 12.
  2. **I campi in coda** su `FluidSearchSpec`: `navigation: FluidSearchNavigation?`, `onSubmit: Close | StayOpen`,
     `maxLines` (1 di serie). I campi del composer e dei gettoni arrivano con F6B.7 e F6B.8.
  3. **I tasti inglobati come ha scelto Alessio.** Oggi, a campo attivo in alto, tutti i comandi della riga passano in
     «Altro» (`FluidToolbarSearch.kt:221-222`). Va verificato sui video di F4B.5 che si **sfocano e rientrano nel
     campo**, cioè che il loro vetro confluisce in quello del campo e le icone svaniscono sfocate, e che tornano con il
     viaggio inverso. Se non è così, va ritoccato qui.
- **Dove:** `ui/fluid/FluidSearch.kt` (i campi in coda e i preset), `ui/fluid/toolbar/FluidToolbarSearch.kt` e
  `ui/fluid/FluidSearchField.kt`.
- **API** (SwiftUI `searchable(text:placement:prompt:)`; per l'inserimento, un `TextField` nella `.toolbar` o in
  `safeAreaInset` → engine): `FluidScreen(search = FluidSearchSpec.message(text, onText, onSend, expansion =
  AboveKeyboard))`.
- **Apple:** la ricerca è in R1 R1–R5 e T5. Il campo fissato di iOS 27 è in R5 V5. Gli ambiti in linea sono in R5. Il
  tempo del campo è misurato in F4B.2 (WWDC25 256). **Il campo di scrittura di Messaggi non è documentato** (vedi 7).

**6 · «Trova nella pagina».**

- **Riusa:** `FluidSearchField` ha già `navigation` con il contatore «3/12», le frecce, «Nessun risultato» e l'area viva
  per TalkBack (`ref/componenti/barre.md`, «FluidSearchField»). Il campo sale sopra la tastiera (F4B.2).
- **Manca:**
  1. **Il preset** `FluidSearchSpec.findInPage(query, onQueryChange, navigation, active, onActiveChange)`: il campo sta
     sopra la tastiera e **non sostituisce la navigazione**, quindi la barra in alto resta. Invio passa al risultato
     successivo.
  2. **Un aiuto facoltativo per il testo semplice**: `rememberFluidFindState(text)` trova le occorrenze in una `String`
     o in un `AnnotatedString` e dà gli evidenziatori, l'occorrenza corrente e la richiesta di scorrimento. Le app con
     contenuti complessi calcolano da sé le occorrenze (Notes, `TranscriptSearchBar.kt`).
- **Dove:** `ui/fluid/FluidSearch.kt` e `ui/fluid/toolbar/FluidToolbarSearch.kt` (con F6B.6); `ui/fluid/FluidFindInText.kt`
  (nuovo).
- **Apple:** SwiftUI `findNavigator(isPresented:)` e UIKit `UIFindInteraction` sono documentati da iOS 16. **L'aspetto in
  iOS 26 non l'ha visto nessuno nel progetto**: serve una ricerca breve (F6B.0).

**7 · Il composer dentro il campo.**

- **Riusa:**
  - il campo di F4B.2 con i preset di F6B.6;
  - `FluidComposer` di engine-ai-ui (`ai-ui/chat/FluidComposer.kt:266`), che ha già `leading`, `chips`, `pills` (gli
    allegati), `voiceLine`, `glow`, `maxLines = 6`, e l'azione a destra (microfono, invio, stop) come funzione pura;
  - il cambio di stato del tasto di F6B.3a.
- **Manca:**
  1. **Il campo che cresce su più righe** fino a `maxLines` e poi scorre dentro. È un pannello che cresce, cioè un cambio
     del contenitore: il **bordo alto** sale e quello basso resta sopra la tastiera.
  2. **Un vassoio degli allegati sopra il testo**, che cresce verso l'alto.
  3. **Lo slot a sinistra** (il «+»).
  4. **Il tasto a destra a stati**: dettatura, invio e stop sulla **stessa sagoma**, con le icone che si incrociano
     sfocate. Non sono tre tasti.
  5. **La riga della voce** al posto del testo mentre si ascolta.

  **Scelta di Alessio (21 novembre):** «ne costruiamo uno nuovo sui nuovi componenti aggiornati, sempre reso un po'
  speciale (tipo campo di testo con alone attorno può essere un'idea)». Il campo dell'engine ospita le parti;
  engine-ai-ui costruisce su di lui il **composer nuovo dell'assistente**, con chip, pillole, riga della voce e un alone
  attorno al campo. `FluidComposer` di oggi resta com'è: le app che lo usano (ClasseViva, PampAI) passano al nuovo a
  mano, quando lo decide Alessio.
- **Dove:**
  - `ui/fluid/FluidSearchField.kt`, `ui/fluid/toolbar/FluidToolbarSearch.kt` e `ui/fluid/FluidSearch.kt` (dopo F6B.6);
  - `ai-ui/chat/FluidComposerInField.kt` (nuovo).
- **API:** `FluidSearchSpec.message(…, composer = FluidComposerSlots(leading, attachments, trailing = FluidComposerAction…,
  voiceLine))` e, in engine-ai-ui, `fluidAssistantField(state, …)`, che restituisce lo spec già riempito.
- **Apple:** il composer di Messaggi in iOS 26 **non è documentato né misurato** (R8: «Messaggi: "+", dettatura, invio»).
  In iOS 27 il tasto a destra si può fissare, ma la fonte è secondaria e su una beta (R8). Serve una ricerca breve
  (F6B.0); altrimenti si fa a occhio.

**8 · Filtri e suggerimenti a pillole, che diventano menu per l'accessibilità.**

- **Riusa:**
  - `FluidChip` di vetro, che cede il dito alla fila (`ui/fluid/FluidControls.kt:733`);
  - `FluidTokenField` con i suggerimenti;
  - gli ambiti in linea di F4B.2;
  - il menu dalla sorgente (F5A.1, F5A.2) con le voci a interruttore che lasciano il menu aperto (`keepsMenuOpen`,
    F5A.3).
- **Manca:**
  1. **Una fila di filtri dichiarata**: `FluidFilterChips(filters, selection, onChange, mode = Single | Multiple)`. Si
     usa sotto il campo, nel pannello dei suggerimenti, e anche fuori dalla ricerca.
  2. **La fila che diventa menu come comportamento di serie.** Quando le pillole non stanno nella larghezza (tipicamente
     a testo grande: in Transit, `ChipLayoutTest.kt`, le etichette si leggevano «Tutt», «Urba»), la fila si raccoglie in
     **un** tasto di vetro «Filtri · 2». Il tasto apre il menu dal proprio vetro con le stesse voci a interruttore. È la
     stessa regola di risoluzione del trabocco della barra, cioè priorità e larghezza misurata.
  3. **Una pillola con molti valori** (periodo: 7 giorni, 30 giorni, altro) si apre in menu dal suo vetro.
  4. **Una pillola scelta diventa gettone nel campo** e il suo posto si richiude. Servono i gettoni dentro
     `FluidSearchField`: oggi stanno solo in `FluidTokenField`.
  5. **I suggerimenti**: una lista sola ordinata per pertinenza, in cui la pertinenza è dell'app; i recenti con la ✕ per
     riga; mai un «Nessun risultato» prima del primo carattere (Transit).
- **I preset:** Ambiti (esclusivi, in linea), Filtri a scelta multipla, Intervalli, Gettoni («da: persona»), Recenti,
  Vicini e popolari.
- **Dove:**
  - `ui/fluid/FluidFilterChips.kt` (nuovo);
  - un aggancio in `ui/fluid/FluidControls.kt`: `FluidChip` diventa una sorgente del menu;
  - i gettoni in `FluidSearch.kt` e in `FluidSearchField.kt`, dopo F6B.7.
- **API** (SwiftUI `searchScopes(_:activation:)`, `searchable(text:tokens:suggestedTokens:)`, `searchSuggestions`,
  `searchCompletion` → engine):
  - `FluidSearchSpec(…, filters = FluidFilterSet(…), tokens = …)`;
  - `FluidFilterChips(…)`.
- **Apple:**
  - ambiti, gettoni e suggerimenti sono R1 R5 (documentati); gli ambiti in linea sono di iOS 27 (R5);
  - **la fila che diventa menu non è un componente di Apple**: si giustifica con la regola HIG sul testo dinamico. A
    occhio.

**9 · Barra sopra la tastiera.**

- **Riusa:**
  - il modello della barra di F4A: gruppi, priorità, trabocco, ruoli, il diff fra due stati. Così un cambio di contesto
    (selezione → formattazione, destinatari → suggerimenti) si trasforma da solo;
  - la quota dell'IME di F4B.2;
  - `FluidRichTextToolbar` (`richtext/FluidRichTextToolbar.kt:96`), oggi un solo preset scritto per un'app, e il tondo
    «Aa» (`FluidRichTextFormatButton`).
- **Manca:**
  1. **Una sede nuova**, `FluidKeyboardBar`. Si vede quando l'IME è visibile e un campo ha il fuoco, oppure sempre, se lo
     si chiede. Segue l'altezza della tastiera fotogramma per fotogramma, senza attese. Quando la tastiera arriva in
     ritardo, segue l'altezza che arriva.
  2. **La dichiarazione nello scope**: `keyboard { … }`, una funzione che porta una posizione interna, quindi nessun
     valore nuovo nell'enum pubblico. Ha una chiave di contesto.
  3. **I preset:**
     - **Navigazione fra campi**: precedente, successivo e Fatto, col `FocusManager`;
     - **Azioni rapide**: allegato, foto, dettatura, «Scrivi con Aria» di Mail;
     - **Suggerimenti**: destinatari e parole, con `FluidTokenSuggestion`;
     - **Cronologia**: annulla e ripeti;
     - **Cerca nel testo**: il contatore del punto 6;
     - **Formattazione**: `FluidRichTextToolbar` riscritto come preset di questa barra, con la firma di oggi.
  4. **I casi limite:**
     - con la tastiera fisica la barra si ancora al fondo della finestra (scelta di Alessio);
     - con la tastiera flottante o divisa sul tablet sta sul bordo basso della finestra;
     - il back chiude tastiera e barra insieme;
     - quando la ricerca è sopra la tastiera (`AboveKeyboard`), il campo sta sopra la barra.
- **Dove:**
  - `ui/fluid/toolbar/FluidKeyboardBar.kt` (nuovo: la sede);
  - lo scope in `FluidToolbar.kt` e in `FluidToolbarModel.kt`;
  - la sede posata da `FluidScreen.kt`;
  - `richtext/FluidRichTextToolbar.kt`.
- **API** (SwiftUI `ToolbarItemGroup(placement: .keyboard)` → engine):
  - `FluidScreen(toolbar = { keyboard(context = campo) { button(…); flexibleSpacer(); primary(…) } })`;
  - fuori da `FluidScreen`: `FluidKeyboardBar(toolbar = { … })`.
- **Apple:** `ToolbarItemPlacement.keyboard` è documentato (iOS 15), ma R8 non l'ha potuto verificare. **L'aspetto in iOS
  26 non è misurato**: serve una ricerca breve (F6B.0). Il vetro non può rifrangere la tastiera, che è un'altra finestra
  (R1 O1): sul bordo verso la tastiera il velo è più pieno, come prevede il rischio di F4B.

**10 · Pillola di attività, dentro il modello della barra in alto.**

- **Riusa:**
  - il modello della barra: la pillola è un **elemento** con un `id`, che prende il posto del titolo (punto 5) e cede
    il posto come gli altri, ed entra nella risoluzione delle larghezze e delle priorità;
  - la barra che si ritira (F4A.4): a barra ritirata la pillola diventa minima, cioè il solo anello;
  - il popover dalla sorgente (F5B.1) per la forma estesa;
  - il tasto con esito e l'avviso (F6B.3, F6B.4) per l'esito.
- **Manca:**
  1. **Un modello delle attività**, alla radice come le notifiche. L'app pubblica `FluidActivity(id, kind, progress: (()
     -> Float)?, title, actions)` su un `FluidActivityHostState`; l'engine mostra la più importante e un contatore.
     **La difficoltà sta qui** (R8), nella coda e nelle priorità, non nell'animazione.
  2. **Le tre forme**:
     - compatta: anello o icona, una frase breve, tempo o percentuale;
     - minima: solo l'anello;
     - estesa: al tocco, una card che nasce dalla pillola con dettagli e azioni (pausa, annulla, apri).
  3. **L'esito**: la pillola pulsa e poi esce per lente, oppure diventa l'avviso del punto 3.
  4. **La larghezza** cambia solo quando cambia lo stato o la frase. La percentuale ha cifre tabulari e una larghezza
     fissa, per non fare della pillola un pezzo che si misura in continuo.
  5. **Il posto: al posto del titolo** (scelta di Alessio del 21 novembre). Il titolo cambia già con la pagina, e la
     pillola è «un'altra dinamicità persistente mentre l'attività è in corso». Finché l'attività dura, la pillola
     prende il posto del titolo in linea: il titolo esce sfocato e la pillola entra sfocata (R7); alla fine il viaggio
     è inverso. Con il titolo grande la pillola sta nel posto del titolo in linea, nella barra, e il titolo grande
     resta sotto. Fra due pagine la pillola resta ferma: è il titolo della pagina d'arrivo che aspetta.
- **Dove:**
  - `ui/fluid/activity/FluidActivity.kt` (nuovo: il modello, la coda e l'host);
  - l'elemento nella barra, in `FluidToolbar.kt` e in `FluidToolbarModel.kt`;
  - la barra dell'host la mostra in ogni pagina (`ui/page/FluidPageAnchoredBar.kt`).
- **API:**
  - `FluidActivityHost(state)` alla radice;
  - `activities.publish(FluidActivity(…))`;
  - nello scope `activity(placement = …)` per decidere dove si vede, oppure `activity(hidden = true)` in una pagina che
    non la vuole;
  - i preset `FluidActivity.sync(…)`, `.transfer(…)`, `.recording(…)`, `.assistant(…)` e `.timer(…)`.
- **Apple:** non c'è un elemento dentro le app. La grammatica compatta, minima ed estesa viene dalle Live Activities e
  dall'isola (HIG Live Activities: «transitano in modo prevedibile», R8): si fa a occhio. La comparsa per lente è
  misurata in R4 B3.

**11 · Tasto diviso.**

- **Riusa:**
  - il menu dal gruppo (F5A.2): la sorgente è il vetro intero e la sagoma rientra lì;
  - la regola di R1 N5: tocco = azione, pressione lunga = menu;
  - la pressione e il bagliore, che nel contenitore partono dal punto del dito.
- **Manca:**
  1. **Un elemento nuovo**: un vetro solo con due zone, l'azione (scritta o icona) e la freccia, divise da un filo.
     Toccare la freccia apre il menu **dallo stesso vetro**. La pressione lunga sull'azione fa lo stesso.
  2. **Nella barra, un gruppo a sé.** La regola «simboli e testo mai nello stesso gruppo» non si applica, perché è un
     solo comando.
  3. **Il bersaglio della freccia** è di almeno 44 dp anche se la zona disegnata è più stretta.
  4. Per R1 N5 senza tasto diviso visibile: oggi `action(…, menu)` non ha un'azione principale, quindi gli si aggiunge
     `onClick` (tocco = azione, pressione = menu).
- **Dove:** `ui/fluid/FluidSplitButton.kt` (nuovo); l'elemento nella barra, in `FluidToolbar.kt` e in
  `FluidToolbarModel.kt`.
- **API** (SwiftUI `Menu(content:label:primaryAction:)` → engine):
  - nella barra: `split(id, text o icon, label, onClick, menu = { … })`;
  - da solo: `FluidSplitButton(label, onClick, menu, style)`;
  - `action(id, icon, label, onClick = …, menu = …)`.
- **Apple:** N5 è documentato. **Il tasto diviso visibile non c'è in iOS**: c'è nello split button di Material 3
  Expressive e nei menu a tendina con azione principale del Mac (R8). L'aspetto si fa a occhio.

**12 · La pillola del titolo che diventa selettore.**

- **Riusa:**
  - il titolo della barra (in linea e grande) e il suo scambio sfocato fra stati e fra pagine (F4A);
  - il menu dalla sorgente (F5A) e il popover dalla sorgente (F5B.1);
  - il popover che sul telefono si adatta a foglio.
- **Manca:**
  1. **Il titolo come sorgente**, con la freccia accanto. In linea ed agganciato è una scritta con la freccia; come
     stile a scelta, una pillola di vetro come la `LocationPill` di Weather. Di serie è il titolo nudo con la freccia
     (scelta di Alessio).
  2. **Due forme d'arrivo**:
     - un **menu** (account, cartelle), con `menu = { … }`;
     - un **pannello** su misura con contenuto dell'app (località, con ricerca e lista), con `panel = { … }`. È un
       popover dal titolo; sul telefono si adatta a foglio dal titolo.
  3. **Il titolo grande** mostra la freccia anch'esso e apre dallo stesso punto.
- **Dove:**
  - `FluidToolbar.kt` e `FluidToolbarModel.kt` (il titolo come elemento con sorgente);
  - `ui/fluid/FluidCollapsingHeader.kt` (il titolo grande);
  - `ui/page/FluidPageAnchoredBar.kt` (il titolo della barra dell'host).
- **API** (SwiftUI `toolbarTitleMenu { }` e UIKit `UINavigationItem.titleMenuProvider`, iOS 16 → engine):
  `title(mode, subtitle, menu = { … })` oppure `title(…, panel = { … })`.
- **Apple:** `toolbarTitleMenu` è documentato. **L'aspetto in iOS 26 non è nel materiale del progetto**: serve una
  ricerca breve (F6B.0), anche solo un fermo immagine.

**13 · Visori di file.**

Il progetto tecnico è sotto, in «La proposta di F6C». Riassunto:
- un **telaio comune** in engine-ui;
- i **preset per tipo** in engine-ui, che contengono solo interfaccia;
- un **modulo facoltativo**, `engine-viewer`, che decodifica: Media3, `PdfRenderer` e testo;
- il collegamento con F6B: la chiusura trascinando in giù verso la miniatura è F6B.5a, e la barra che diventa quella di
  uno strumento usa il meccanismo di sostituzione di F6B.1 e F6B.2.

**Bersagli.**

Dove Apple ha misure (R4, R5, R7, o misure prese nelle fasi passate sulle clip di Apple) valgono quelle. Le altre sono
dette «a occhio» oppure «da misurare», con la clip candidata. Le clip candidate le ha cercate, ritagliate e misurate F6B.0
(`artifacts/liquid-glass/sessioni/f6b-0/ricerca-f6b.md`, 19 novembre), con gli strumenti di `artifacts/liquid-glass/riferimenti/tools/`: le righe
sotto portano già i suoi risultati. I numeri tarati vanno nei profili e in `FluidMotion`,
con scheda e fiducia nel KDoc (regola comune).

| elemento | grandezza | bersaglio | fonte, fiducia |
|---|---|---|---|
| tutti | icona che cambia identità | σ massima ≈ 0,15 H a 200–234 ms; le due icone convivono per 70–100 ms; la nuova è nitida a ≈430 ms (300–330 ms sul telefono); chi nasce senza predecessore parte da scala 0,75; la tinta entra dentro la sfocatura a ≈130 ms | R7, alta |
| tutti | gruppo che cambia larghezza | cambio del piano su 535 ms a vista; trascinamento di 0,155 H al colmo a ~300 ms; il vetro si gonfia del 13,5% a ~200 ms; il tondo che cambia solo simbolo respira (+16,5%) | R4 B2, corretto in F4A.5b; media-alta |
| selezione | barra in alto, da «sfoglia» a «seleziona» | come sopra; titolo con lo scambio sfocato | R4 B2, R7 |
| selezione | tab bar che diventa la capsula delle azioni, e ritorno | nessuna misura | **non trovato** da F6B.0 (solo fermi di Foto: tondo da 49 pt, spunte da 22 pt): **a occhio** con i tempi del gruppo che cambia larghezza, ≈535 ms (R4 B2) |
| tasti con esito | soglia oltre la quale si mostra il lavoro | 300 ms | R8, regola di progetto |
| tasti con esito | disegno della spunta, sostituzione magica | cerchio che si riempie e spunta in ≈334 ms, di cui 267 ms la spunta, nell'ordine anello → riempimento → spunta; Magic Replace 734 ms e ≈1,67 s nelle demo di 337 (montaggi, non tempi di sistema) | F6B.0 su WWDC25 243 (UIKit) e 337, media |
| tasti con esito | l'aeroplanino che parte, la scossa del fallimento, il rimbalzo del preferito | — | **a occhio**: nessun riferimento Apple |
| tasti con esito | pressione | quella di F6.1 (crescita ×1,35, scelta di Alessio) | F6 |
| avviso dal tasto | vetro e testo | goccia che si raccoglie sul tasto; testo leggibile a 167–183 ms e nitido a 267 ms (tempi del popover, che è una presentazione parallela come l'avviso); rientro a 250 ms | F5B.1 su WWDC25 284 e 323, media |
| avviso dal tasto | conto alla rovescia, punto di posa | anello che si svuota attorno ad «Annulla»; posa vicino al tasto | **a occhio**, scelte di Alessio |
| elemento → pagina | apertura e ritorno con la sorgente | molla critica, risposta 0,355 s nei due versi | F5B.3 su WWDC24 10145 a tempo vero (corr-zoom), alta |
| elemento → pagina | sagoma sotto il dito | fino al 60% a una larghezza intera | F5B.3, **a occhio** |
| elemento → pagina | «Cresce» | vetro per tutta la corsa, opaca solo all'arrivo; sfocatura e scurimento dello sfondo progressivi, mai a scatto; col dito la stessa curva | **a occhio**, scelta di Alessio (21 novembre) |
| elemento → pagina | «Sale» guidato dal dito; elemento condiviso; chrome d'arrivo per ultima | la chrome parte dopo il 70% della corsa | **a occhio**: F6B.0 non ha trovato il mini lettore guidato dal dito (Apple documenta l'apertura al tocco; il mini lettore sopra la tab bar è 0,08 W, la copertina in pagina 0,90 W) |
| campo | lente → campo | 334 ms, `CubicBezier(.38, 0, .35, 1)`; lente 44 dp, campo 40 dp | F4B.2 su WWDC25 256, alta |
| campo | tasti inglobati | sfocati e spariti entro 67–100 ms, come le icone del gruppo che diventa menu | R4 B1 (b), alta, per analogia |
| composer | crescita per riga, vassoio degli allegati, tasto a destra | scambio dell'icona con R7; il resto a occhio | **a occhio**: F6B.0 ha trovato solo fermi di Messaggi |
| pillole → menu | apertura e chiusura del menu dalla fila | apertura in 330–370 ms; un solo superamento (+5,7%, scelta di Alessio); chiusura in 233 ms | R4 B1 e scelte di F5A.2 |
| pillola → gettone | viaggio | — | **a occhio** |
| barra sopra la tastiera | quota | segue l'IME fotogramma per fotogramma, con al più 1 fotogramma di ritardo | regola misurabile (framestats), non Apple |
| barra sopra la tastiera | cambio di contesto | come il gruppo che cambia larghezza | R4 B2 |
| pillola di attività | comparsa e scomparsa | comparsa 430 ms, scomparsa 470 ms (contorno → simbolo dilatato → riposo) | R4 B3, media |
| pillola di attività | compatta ↔ estesa | i tempi del popover dalla sorgente; per analogia, l'isola dinamica si espande in ≈367 ms col contenuto sfocato fino alla posa | F5B.1; WWDC26 223 in F6B.0, media |
| tasto diviso, titolo selettore | il menu dal vetro | come il menu dal gruppo: si stringe al 60% in 33 ms; apertura in 330–370 ms; voci nella lente, leggibili a 170–200 ms | R4 B1, F5A.2 |
| titolo selettore | aspetto della freccia e del titolo | titolo con la freccia accanto | fermi di Anteprima in F6B.0; l'apertura non è filmata: a occhio |
| trova nella pagina | aspetto | contatore e frecce in fondo, la barra in alto resta | WWDC25 231 in F6B.0, media; il comportamento è quello di F4B.2 |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F6B.0 | **Fatto il 19 novembre (Sol): `artifacts/liquid-glass/sessioni/f6b-0/ricerca-f6b.md`.** **Ricerca breve** e lista d'accettazione. (a) Le clip e i fermi immagine di Apple che mancano: la selezione in Foto, File o Mail; la barra sopra la tastiera; il menu del titolo; «trova»; il composer di Messaggi; Draw e Magic Replace di WWDC25 337; il mini lettore di Musica che si apre col dito; l'«Annulla invio» di Mail. Ognuna con la misura, se si può. (b) Per ogni elemento i casi delle app (Mail, Notes, Gallery, Fluidify, Weather, Transit, PampAI) trascritti in scene di galleria, e la lista d'accettazione del viaggio d'oro | `docs/liquid-glass/ricerca/elementi-dinamici-apple.md`, `artifacts/liquid-glass/ricerca/f6b/` | — | — | Sol |
| F6B.1 | **Selezione**: `selection { }` dello scope, posizioni, preset, back della selezione con D1; il canale `bottomReplacement` nel `FluidChromeController`; senza tab bar, la barra in basso dichiarata che cambia azioni | `ui/fluid/toolbar/FluidSelectionToolbar.kt` (nuovo), `ui/fluid/FluidScreen.kt` (il canale e un aggancio), `ui/page/FluidPageAnchoredBar.kt` (un aggancio), `ui/fluid/toolbar/FluidBottomBar.kt`, `ui/fluid/FluidSelectionState.kt` (solo se il test di D1 lo chiede), `test/fluid/toolbar/FluidSelectionToolbarTest.kt` | F4A, F4B.1, F6B.0 (la clip della selezione) | G | Opus (Claude secondary) |
| F6B.2 | **La tab bar che diventa la barra delle azioni**: la pillola diventa la capsula nello stesso contenitore, il tondo confluisce o diventa «···», e il ritorno; rail e barra laterale non si sostituiscono e la barra sta nel pannello | `ui/fluid/FluidFloatingTabBar.kt`, `ui/fluid/FluidAdaptiveNavigation.kt`, `test/fluid/FluidFloatingTabBarSelectionTest.kt` | F6B.1, F4B.3 | G | Astra |
| F6B.3a | **Tasti con esito: stato e componente.** `FluidActionState`, l'esecutore (soglia di 300 ms, tenuta dell'esito), `FluidActionButton`, il lavoro (anello indeterminato e con percentuale), la larghezza fissa, TalkBack e aptica; l'integrazione nella barra e nella capsula. **Primo pacchetto che scrive nel modello della barra**: crea il punto unico in cui gli elementi nuovi si registrano, così F6B.9–11 aggiungono un tipo senza riscrivere la risoluzione | `ui/fluid/action/FluidActionState.kt`, `ui/fluid/action/FluidActionButton.kt` (nuovi), `ui/fluid/toolbar/FluidToolbar.kt`, `ui/fluid/toolbar/FluidToolbarModel.kt`, `ui/fluid/FluidFloatingCapsule.kt` (`FluidCapsuleAction`), `test/fluid/action/` | F6, F3.4 | G | Opus (Claude secondary) |
| F6B.3b | **Tasti con esito: i glifi animati** dei cinque preset e l'esito negativo; le varianti per il movimento ridotto; le scene del banco | `ui/fluid/action/FluidActionGlyphs.kt` (nuovo), `test/fluid/action/FluidActionGlyphsTest.kt`, `test/glass/field/trace/F6b3GlyphTraces.kt` | F6B.3a, F6B.0 (WWDC25 337) | G | Astra |
| F6B.4 | **Avviso che nasce dal tasto, con Annulla**: `source` in `FluidNotification`, il viaggio in tre tempi verso il punto di posa e il ritorno, il conto alla rovescia, i preset; il viaggio composto «Invia». Prima di scrivere, la scelta fra le strade (a) e (b) del progetto tecnico, con i file dichiarati | `ui/fluid/FluidNotification.kt`, `ui/fluid/FluidNotificationSource.kt` (nuovo), `test/fluid/FluidNotificationSourceTest.kt`; con la strada (a), anche i file di F5B.1 da cui si estrae il viaggio, dichiarati prima | F6B.3a, F5B.1 | G | Sol |
| F6B.5a | **Elemento → pagina, il dito.** Push guidato dal gesto che parte dalla sorgente, interrotto e invertito ovunque; chiusura trascinando in giù; sorgente qualsiasi (compreso il contenuto dell'accessorio); rotazione a metà viaggio. Prima il test, rosso sul codice di oggi | `ui/page/FluidPageHostState.kt`, `ui/page/FluidPageInput.kt`, `ui/page/FluidPageTransition.kt`, `ui/page/FluidPageHost.kt`, `test/page/FluidPageOpenGestureTest.kt` | F5B.3, F4A.6 | G | Astra |
| F6B.5b | **Elemento → pagina, l'elemento condiviso e i tre tratti** (la faccia esce, il condiviso riempie, la chrome per ultima); la sagoma di vetro che diventa opaca («Cresce»); il tablet a pannelli | `ui/page/FluidSharedElement.kt` (nuovo), `ui/page/FluidZoom.kt`, `ui/page/FluidPageMotion.kt`, `ui/page/FluidPageHost.kt` (dopo F6B.5a), `test/page/FluidSharedElementTest.kt` | F6B.5a | G | Astra |
| F6B.5c | **Elemento → pagina, i preset e la prova.** Zoom, Sale, Cresce, Dalla barra; rotta vera (ripristino dopo la morte del processo, collegamenti); i casi di Fluidify («In riproduzione» dal mini lettore) e di Gallery (dalla griglia al visore) rifatti come scene della galleria con il codice dell'engine; niente migrazione delle app né note di migrazione (scelta di Alessio) | `ui/page/FluidZoomPresets.kt` (nuovo), `sample/…/dynamic/ElementToPage*.kt`, `ref/componenti/pagine.md` (sezione «Un elemento che diventa pagina»), `sample/src/testDebug/…/FluidElementToPageUiTest.kt` | F6B.5b | G | Opus (Claude secondary) |
| F6B.6 | **Campo: preset d'uso e «trova nella pagina»**: i costruttori, i campi in coda, l'invio che chiude o resta aperto, `rememberFluidFindState`; i tasti inglobati come ha scelto Alessio (verifica sui video di F4B.5, poi ritocco se serve) | `ui/fluid/FluidSearch.kt`, `ui/fluid/toolbar/FluidToolbarSearch.kt`, `ui/fluid/FluidSearchField.kt`, `ui/fluid/FluidFindInText.kt` (nuovo), `test/fluid/toolbar/FluidToolbarSearchPresetsTest.kt` | F4B.2, F4B.5 | G | Opus (Claude secondary) |
| F6B.7 | **Composer dentro il campo**: più righe col bordo alto che sale, il vassoio degli allegati, lo slot a sinistra, il tasto a destra a stati, la riga della voce; il composer nuovo dell'assistente in engine-ai-ui, con l'alone | `ui/fluid/FluidSearchField.kt`, `ui/fluid/toolbar/FluidToolbarSearch.kt`, `ui/fluid/FluidSearch.kt` (tutti dopo F6B.6), `ai-ui/chat/FluidComposerInField.kt` (nuovo), i test dei due moduli | F6B.6, F6B.3a | G | Sol |
| F6B.8 | **Filtri e suggerimenti a pillole**: la fila dichiarata, la fila che diventa menu (larghezza e testo grande), la pillola che si apre in menu, i suggerimenti e i recenti, i preset; poi la pillola che diventa gettone nel campo. La fila può partire subito; i gettoni aspettano F6B.7 | `ui/fluid/FluidFilterChips.kt` (nuovo), `ui/fluid/FluidControls.kt` (`FluidChip` come sorgente: un aggancio), `test/fluid/FluidFilterChipsTest.kt`; dopo F6B.7, `ui/fluid/FluidSearch.kt` e `ui/fluid/FluidSearchField.kt` (i gettoni) | F5A.2, F5A.3; F6B.7 per i gettoni | G | Opus (Claude secondary) |
| F6B.9 | **Barra sopra la tastiera**: la sede, `keyboard { }` con la chiave di contesto, la quota IME, i preset; `FluidRichTextToolbar` come preset con la firma di oggi | `ui/fluid/toolbar/FluidKeyboardBar.kt` (nuovo), `ui/fluid/toolbar/FluidToolbar.kt` e `FluidToolbarModel.kt` (dopo F6B.3a), `ui/fluid/FluidScreen.kt` (la sede; dopo F6B.1), `richtext/FluidRichTextToolbar.kt`, `test/fluid/toolbar/FluidKeyboardBarTest.kt` | F6B.3a, F6B.1 (file comuni) | G | Sol |
| F6B.10 | **Pillola di attività**: il modello, la coda e l'host alla radice; l'elemento `activity` nella barra; le forme compatta, minima ed estesa (il popover dalla pillola); l'esito; i preset | `ui/fluid/activity/FluidActivity.kt` (nuovo), `ui/fluid/toolbar/FluidToolbar.kt` e `FluidToolbarModel.kt` (dopo F6B.9), `ui/page/FluidPageAnchoredBar.kt` (dopo F6B.1), `test/fluid/activity/FluidActivityQueueTest.kt` | F6B.9 (file), F5B.1 | G | Opus (Claude secondary) |
| F6B.11 | **Tasto diviso e titolo che diventa selettore**; in più **un tasto che cambia nello stesso posto resta un vetro solo** (Alessio, 22 novembre): l'elemento `split`, `FluidSplitButton`, `action(…, onClick)` (R1 N5); il titolo come sorgente di un menu o di un pannello, in linea, grande e nell'host | `ui/fluid/FluidSplitButton.kt` (nuovo), `ui/fluid/toolbar/FluidToolbar.kt` e `FluidToolbarModel.kt` (dopo F6B.10), `ui/fluid/FluidCollapsingHeader.kt`, `ui/page/FluidPageAnchoredBar.kt` (dopo F6B.10), `test/fluid/toolbar/FluidToolbarSplitTitleTest.kt` | F6B.10 (file), F5A.2, F5B.1 | G | Opus (Claude secondary) |
| F6B.12 | **Galleria, tracce e schede (1)**: selezione, tasti con esito, avviso, elemento → pagina; nuova scheda `elementi-dinamici.md` | `sample/…/dynamic/` (un file per elemento), `sample/…/GalleryNav.kt`, `test/glass/field/trace/F6b*`, `tools/glassbench/traces/f6b/`, `ref/componenti/elementi-dinamici.md` (nuova), `ref/componenti/toolbar.md`, `ref/componenti/notifiche.md`, `ref/componenti/barre.md` (sezioni) | F6B.1–5c | G | Opus (Claude secondary) |
| F6B.13 | **Galleria, tracce e schede (2)**: campo e composer, pillole, tastiera, attività, tasto diviso, titolo, trova; gli scenari nuovi della pagina «Misure» (F7.1) per gli elementi che si ripetono spesso (selezione, campo con il composer, barra sopra la tastiera) | `sample/…/dynamic/` (altri file), `sample/…/measure/` (gli scenari), `test/glass/field/trace/`, `ref/componenti/elementi-dinamici.md` (dopo F6B.12), `ref/moduli/ai-ui-chat.md`, `ref/moduli/richtext.md` | F6B.6–11 | G | Opus (Claude secondary) |
| F6B.11b | **Il vetro vuoto dopo un menu** (difetto dal 19 novembre): il tasto singolo resta nel piano mentre il menu lo porta | `ui/fluid/toolbar/FluidToolbar.kt` | F6B.11 | G | Sol xhigh |
| F6B.8b | **La pillola che diventa gettone nel campo** (la seconda metà di F6B.8) e **i comandi piccoli più grandi anche a vista** (Alessio, 23 novembre) | `ui/fluid/FluidSearch.kt`, `FluidSearchField.kt`, `toolbar/FluidToolbarSearch.kt`, `ai-ui/chat/` | F6B.13 | G | Opus (Claude secondary) |
| F6B.10c | **La pillola dopo i video del 23 novembre**: i tempi del menu per tutti i popover; i tre difetti visti da Alessio (il posto vuoto di «Altro», l'icona dei filtri che torna a fine sync, il vetro che sparisce in scuro) | `ui/fluid/activity/`, `ui/fluid/toolbar/`, `ui/fluid/FluidGlassModalPopover.kt`, `FluidMotion.kt` | F6B.13 | G | Sol xhigh |
| F6B.14 | **Sessione sul tablet** (numero da assegnare) e rapporto | `artifacts/liquid-glass/sessioni/S-F6B.md`, `stato.md` | tutti | G, D | orchestratore + Sol xhigh |

**Ordine di lancio**, che rispetta le scelte di Alessio:

```
F6B.0 ─▶ F6B.1 ─▶ F6B.2
   └──▶ F6B.3a ─▶ F6B.3b
              └──▶ F6B.4                         (il viaggio composto «Invia»)
F6B.5a ─▶ F6B.5b ─▶ F6B.5c                       (in parallelo da subito: è motore)
poi:   F6B.6 ─▶ F6B.7 ─▶ (F6B.8, i gettoni)      F6B.8 (la fila) può partire con F6B.6
       F6B.9 ─▶ F6B.10 ─▶ F6B.11                (la catena sul modello della barra)
infine: F6B.12 (dopo 1–5c), F6B.13 (dopo 6–11), F6B.14
```

Quali file toccano più pacchetti, e in che ordine:
- **`toolbar/FluidToolbar.kt` e `FluidToolbarModel.kt`**: F6B.3a → F6B.9 → F6B.10 → F6B.11. F6B.3a crea il punto unico
  di registrazione degli elementi nuovi, perché la catena non riscriva tre volte la risoluzione.
- **`FluidScreen.kt`**: F6B.1 → F6B.9.
- **`page/FluidPageAnchoredBar.kt`**: F6B.1 → F6B.10 → F6B.11.
- **I file della ricerca** (`FluidSearch.kt`, `FluidSearchField.kt`, `toolbar/FluidToolbarSearch.kt`): F6B.6 → F6B.7 →
  F6B.8 (i gettoni).
- **`page/`**: solo la catena di F6B.5.

Dalle tabelle sopra, i perimetri di F6B.1, F6B.3a e F6B.5a sono disgiunti: i tre primi lavori possono scrivere insieme,
se il coordinatore di Gradle lo permette.

**Conti.** F6B ha **18 pacchetti**. **17 chiedono Gradle**: tutti tranne F6B.0. La sessione sul tablet è una sola.
F6C ne ha altri 7.

**Chi scrive.** Gli agenti Claude partono solo dal provider «Claude secondary» di T3 (scelta di Alessio del 21
novembre): nella colonna «modello», «Opus» è Opus 5.5 su quel provider. Sol e Astra sono GPT-6.2 su Codex. La
chiusura della fase segue la regola del 21 novembre: niente giri di voto né critici dopo l'ultimo giro di correzioni;
Alessio guarda i video e dice sì.

**Risultati osservabili.**

- **Selezione.** In una pagina con tab bar, «Seleziona» trasforma la pillola delle schede nella capsula delle azioni:
  le schede escono sfocate, le azioni entrano sfocate e la larghezza scorre. In alto «Seleziona» diventa «Fine» e il
  titolo diventa «3 selezionate». «Fine» o il back rifanno il viaggio inverso. Il gesto indietro non cambia niente
  finché non è confermato. La lista non salta.
- **Tasti con esito.** Toccando «Invia» l'aeroplanino si carica e, a invio riuscito, parte. Da lui nasce l'avviso
  «Invio in corso… Annulla», che poi diventa «Inviata». «Salva» disegna la spunta. «Copia» diventa spunta per un
  secondo. «Scarica» mostra la percentuale nell'anello. Un preferito rifiutato torna vuoto con una scossa. TalkBack
  dice ogni esito.
- **Elemento → pagina.** Il mini lettore si tira su col dito fino alla pagina intera: la copertina viaggia, i comandi
  arrivano per ultimi. Lasciato a metà, torna; ripreso, riparte. Una miniatura della griglia si apre nel visore e si
  richiude trascinando in giù. La pagina aperta è una rotta: il back la chiude e dopo la morte del processo è ancora lì.
- **Campo.** In Mail la ricerca in alto inghiotte avatar e ☰ e li restituisce. Il campo «Messaggio» sta sopra la
  tastiera, cresce di riga in riga col bordo alto e mostra gli allegati sopra il testo. Il tasto a destra passa da
  dettatura a invio a stop sullo stesso vetro. «Trova» mostra «3/12» sopra la tastiera senza toccare la barra in alto.
- **Pillole.** A testo grande la fila dei filtri diventa un tasto «Filtri · 2» che apre il menu. Una pillola scelta
  diventa gettone nel campo.
- **Barra sopra la tastiera.** Fra due campi passa da «suggerimenti» a «formattazione» trasformandosi, come una barra in
  alto che cambia stato.
- **Attività.** Una sincronizzazione mostra una pillola nella barra in alto, al posto del titolo. Toccata, si apre in
  una card. Finita, esce.
- **Tasto diviso e titolo.** «Invia ▾» apre «Programma invio» dallo stesso vetro. Il titolo «Posta in arrivo ▾» apre la
  scelta dell'account.

**Come si verifica.**

**Il protocollo dei viaggi d'oro** (F1B) vale per selezione, «Invia», elemento → pagina e campo con il composer:
- il «prima» per Alessio sono le scene di oggi della galleria. Le app di Alessio non si riprendono: sul tablet Fluidify
  e i suoi file non si toccano;
- il rivelatore di scatti;
- le curve e il collage denso;
- le varianti che rompono: interrotto e invertito al 25, 50 e 75%; tocchi ripetuti; gesto indietro a metà; tastiera in
  ritardo; rotazione.

**Il banco del movimento** (4.3). Tracce in `tools/glassbench/traces/f6b/`:

| elemento | tracce | confronto |
|---|---|---|
| selezione | `selezione-entra`, `selezione-esce`, `selezione-back-confermato`, `selezione-back-annullato`, `selezione-senza-tabbar` | `pair` contro la clip di F6B.0; `curve` sulle larghezze come `B2_barra_contesto` |
| tasti con esito | `tasto-invia-riuscito`, `tasto-invia-fallito`, `tasto-salva`, `tasto-copia`, `tasto-scarica-percentuale`, `tasto-preferito-rifiutato`, `tasto-lavoro-breve` (sotto i 300 ms) | `first`, `last`, `curve` sulla sfocatura dell'icona contro R7; contro WWDC25 337 dove F6B.0 l'ha misurata |
| avviso | `avviso-dal-tasto`, `avviso-annulla-torna`, `avviso-sorgente-sparita`, `invia-composto` | gli stessi metodi di `f5b-4` |
| elemento → pagina | `elemento-zoom`, `elemento-sale-col-dito`, `elemento-cresce`, `elemento-dalla-barra`, `elemento-interrotto-25/50/75`, `elemento-giu-chiude` | `curve` sulla sagoma contro la molla da 0,355 s; la chrome d'arrivo dopo il 70% |
| campo e composer | `campo-messaggio`, `campo-alto-inghiotte`, `trova-sopra-tastiera`, `composer-righe`, `composer-allegati`, `composer-tasto-stati` | `curve` sulla quota contro l'IME registrato |
| pillole | `pillole-menu-200`, `pillola-periodo-menu`, `pillola-gettone` | B1 per il menu |
| tastiera | `tastiera-contesto`, `tastiera-in-ritardo` | B2 |
| attività | `attivita-compare`, `attivita-estesa`, `attivita-esito` | B3 per la comparsa |
| diviso, titolo | `diviso-menu`, `titolo-menu`, `titolo-pannello` | B1, F5B.1 |

**I test di logica** (uno per pacchetto, elencati nella tabella), più alcuni punti precisi:
- `FluidSelectionToolbarTest`: conteggio, «Seleziona tutto» su `AllExcept`, il back che esce dalla selezione e D1;
- `FluidActionStateTest`: soglia, tenuta, ripresa dopo la ricreazione;
- `FluidNotificationSourceTest`: sorgente letta alla pubblicazione, sorgente sparita;
- `FluidPageOpenGestureTest`: posizione e velocità continue a ogni inversione; deve essere rosso sul codice di oggi;
- `FluidFilterChipsTest`: la fila che diventa menu alle scale 1,0, 1,3 e 2,0 (i numeri di Transit);
- `FluidKeyboardBarTest`: la quota segue un IME finto fotogramma per fotogramma;
- `FluidActivityQueueTest`: priorità e contatore;
- un test Robolectric per elemento sulla semantica e sui bersagli da 48 dp.

**La compatibilità.** `GlassCompatSignaturesTest` per le firme di `FluidNotification`, `FluidSearchSpec`,
`FluidCapsuleAction` e `FluidRichTextToolbar`. I test di oggi di tab bar, ricerca, notifiche, composer e testo ricco
restano verdi senza modifiche.

**Backlog per la sessione sul tablet:**
- la tastiera vera: Samsung Keyboard e Gboard, tastiera flottante e fisica;
- TalkBack su esiti, conteggio e attività;
- il testo al 200%;
- il gesto indietro durante la selezione;
- il mini lettore tirato col dito a 120 Hz;
- il ripristino dopo `am kill`;
- la rotazione a metà viaggio;
- la selezione su tablet con barra laterale;
- il costo: nessuna cattura in più a riposo, misurato con gli scenari nuovi di F7.1.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F6B-a | ogni elemento nasce da qualcosa e ci torna: nessun fotogramma con sorgente e arrivo leggibili insieme, nulla che compaia o sparisca in un fotogramma | 9 |
| F6B-b | selezione: la tab bar (o la barra in basso) diventa la barra delle azioni come una superficie sola e torna com'era; la lista non salta; D1 rispettata | 9 |
| F6B-c | tasti con esito: l'esito si capisce dall'icona senza leggere, anche quello negativo; mai due stati leggibili insieme; un lavoro breve mostra solo l'esito | 8,5 |
| F6B-d | elemento → pagina: il dito apre e chiude, interrotto e invertito ovunque senza salti; la pagina è una rotta vera; il ripiego non salta | 9 |
| F6B-e | i preset bastano ai casi delle app senza codice di movimento nell'app: verificato riscrivendo in galleria i casi di Mail, Notes, Gallery, Fluidify, Weather, Transit e PampAI | 8,5 |
| F6B-f | accessibilità: testo al 200% (pillole → menu, conteggio, titolo selettore), TalkBack su lavoro ed esito, movimento ridotto senza lampi | 8,5 |
| F6B-g | tastiera: barra e campo seguono la tastiera fotogramma per fotogramma; tastiera in ritardo, fisica, rotazione | 8 |
| F6B-h | chi usa `FluidFloatingTabBar`, `FluidSearchField`, `FluidNotificationHost`, `FluidComposer`, `FluidRichTextToolbar` come oggi non vede differenze | 9 |
| F6B-i | costo: nessun elemento aggiunge catture per fotogramma a riposo; anello e glifi animati non ricatturano il vetro | 8 |

**Rischi e ripieghi.**

- **La tab bar vendored** (`FluidFloatingTabBar.kt`, oggi 4081 righe) non regge i gruppi del modello nel suo contenitore. Ripiego: due contenitori
  vicini. La tab bar esce per lente e la capsula delle azioni nasce per lente sullo stesso posto. È una divergenza
  dichiarata nella scheda, e Alessio la vede accanto alla versione buona, se c'è.
- **Il viaggio in tre tempi vive solo nell'host dei modali.** Ripiego: la strada (b) di F6B.4, cioè l'avviso con
  sorgente presentato dall'host dei modali con la coda delle notifiche. Se nemmeno quella regge, l'avviso scende
  dall'alto come oggi e solo la faccia del tasto lampeggia d'accento.
- **I glifi di Material Symbols sono forme piene**, quindi il «disegno» del tratto non viene. Ripiego: la rivelazione con
  maschera lungo il verso del tratto. Al limite, lo scambio sfocato di R7 fra le due icone, che è già l'aspetto di Apple
  per Magic Replace.
- **Il push guidato dal dito litiga con gli scorrimenti annidati** (una lista nel mini lettore, il pager del visore).
  Ripiego: la sorgente prende il dito solo quando lo scorrimento verticale è finito, la stessa regola di passaggio di
  `FluidBackSwipe.Anywhere`. Al limite, il dito chiude soltanto e l'apertura è un tocco.
- **L'elemento condiviso costa una registrazione per fotogramma.** Ripiego: un elemento condiviso solo per viaggio. Senza
  elemento condiviso, la pagina in scala dentro la sagoma come in F5B.3.
- **L'IME non dà l'altezza animata con alcune tastiere**, per esempio Samsung Keyboard sul Tab S9. Ripiego: la barra e il
  campo inseguono l'altezza con la molla di F4B.2, al più un fotogramma dietro.
- **La catena sulla barra** (F6B.3a → 9 → 10 → 11) è lunga. Mitigazione: il punto unico di registrazione creato da F6B.3a.
  Se resta lento, F6B.11 si divide in due pacchetti, tasto diviso e titolo, che toccano parti diverse dello stesso file
  e si scrivono uno dopo l'altro.
- **Il composer che cresce nel piano**: il pannello che cresce viaggia ogni volta che si aggiunge una riga. Si usa
  `FluidGlassAnimation.None` per la crescita, come prescrive la scheda del piano. Al limite, il composer resta il
  pannello di oggi agganciato sopra la tastiera, e il campo dinamico resta su una riga.
- **La pillola di attività globale** si scontra con le priorità di una barra già piena. Ripiego: diventa minima, cioè il
  solo anello, prima di far uscire un tasto `Automatic`.

**Scelte di Alessio del 21 novembre 2026** (cinque giri di domande a scelta, il primo giorno della fase; dove non ha
aggiunto parole sue ha preso l'opzione consigliata):

- **Visori**: fase a sé, F6C, in parallelo alla seconda metà di F6B; F7 aspetta tutte e due.
- **Migrazione delle app**: tolta dal piano. «Nono, non facciamo migrare nessuno noi, sarò io, manualmente, ad andare nei
  progetti delle app quando voglio e farle migrare.» Niente migrazione e niente note di migrazione: i casi delle app
  restano scene della galleria.
- **Pillola di attività**: una per l'app, pubblicata alla radice e mostrata da ogni barra; una pagina può nasconderla.
- **Composer**: «ne costruiamo uno nuovo sui nuovi componenti aggiornati, sempre reso un po' speciale (tipo campo di testo
  con alone attorno può essere un'idea)». È il composer dell'assistente di F6B.7; `FluidComposer` di oggi resta com'è.
- **Selezione**: un vetro solo. La pillola delle schede diventa la capsula delle azioni, il contenuto si incrocia sfocato,
  e alla fine torna com'era.
- **Selezione su tablet con la barra laterale**: la barra delle azioni sta nel pannello della lista, come in Notes.
- **Esito negativo di un tasto**: trema solo il contenuto, con la tinta d'errore dentro il vetro; il vetro resta fermo.
- **Lavoro dei preset senza un gesto proprio** (Salva, Carica): un anello sottile attorno all'icona, dentro il vetro.
- **Avviso dal tasto**: si posa vicino al tasto, sotto la barra in alto o sopra quella in basso.
- **Conto alla rovescia dell'Annulla**: un anello che si svuota attorno ad «Annulla».
- **«Cresce»**: opaca solo all'arrivo. Parole sue: «Se il tasto viene cliccato, deve essere come un'esplosione rapida del
  tasto, e quindi del vetro liquido nella pagina, e quando arriva è come se si solidificasse nella versione opaca, per
  renderlo naturale. Ovviamente però va reso poco fastidioso, quindi il blur dello sfondo e il suo scurimento per esempio
  devono essere abbastanza progressivi e con una curva giusta per non essere strano o fastidioso. Va anche tenuto in
  considerazione il trascinamento poi, che è da trattare anch'esso per bene.»
- **Pillola di attività nella barra**: al posto del titolo, «in quanto già il titolo è dinamico in base alla pagina: questa
  sarebbe un'altra dinamicità persistente nel mentre che l'attività è in corso».
- **Barra sopra la tastiera con la tastiera fisica**: resta in fondo alla finestra.
- **Fila dei filtri che diventa menu**: quando non ci sta nella larghezza, testo grande compreso.
- **Tasto diviso**: un vetro solo, con un filo sottile fra azione e freccia.
- **Titolo che diventa selettore**: il titolo nudo con la freccia; la pillola di vetro è uno stile a scelta.

**Dopo i video, 21 novembre 2026:**
- **«Cresce»**: gli angoli restano arrotondati con il raggio degli altri elementi (quello di un foglio) fino all'arrivo e
  si squadrano per ultimi; al ritorno si arrotondano per primi (F6B.5b). «Si squadra presto» era l'unico difetto.
- **La tab bar che diventa le azioni**: va bene con l'attimo di vetro vuoto fra le due facce (F6B.2).
- **«Salva» riuscito**: solo la spunta a taglia d'icona, niente disco pieno; il tasto resta di vetro (F6B.3b).
- **Invia e Annulla: niente avviso grande di serie.** Parole sue sui video di F6B.4: «è troppo invasivo. Intanto dopo
  l'invio la mail si deve chiudere, in quanto ciò che deve essere comunicato all'utente è che la mail sta essendo inviata,
  e poi deve solo rimanere il tasto di invio che diventa il tasto annulla con il riempimento, meno invasivo di questo pop
  up decisamente troppo grande». Quindi:
  - dopo l'invio la pagina si chiude (lo fa l'app); **un tasto** diventa «Annulla» e **si riempie** col tempo che resta;
  - **quale tasto lo decide l'app**: in Pampa Mail sarà il tasto «nuova mail», che fa da contatore finché il tempo non
    finisce e poi torna il tasto «nuova mail»;
  - a tempo scaduto il contatore **sparisce e basta** (il tasto torna com'era, oppure esce se era solo il contatore);
  - «Annulla» riapre il compositore, e **l'app decide come**: una pagina che entra normale, di serie, oppure il tasto che
    diventa la pagina;
  - l'avviso che nasce dal tasto resta nell'engine, **non di serie**, per chi vuole un avviso con testo.

**22 novembre 2026:**
- **«Seleziona tutto»** resta un tasto visibile quando nella barra c'è spazio; va in «Altro» solo quando non ci sta
  (F6B.12).
- **La pillola di attività a barra ritirata** «resta come anellino»: quando la barra in alto si ritira scorrendo, della
  pillola resta visibile solo l'anello, piccolo, in alto; quando la barra torna, torna compatta (F6B.10). Con due barre
  in vista (lista e dettaglio) la pillola è una sola, di serie in quella del dettaglio.
- **Un tasto della barra che cambia resta un vetro solo.** Parole di Alessio, sulle riprese della selezione: «i tasti
  della barra quando cambiano non cambiano solo icona, ma è come se ci fossero due tasti durante lo scambio». Oggi,
  quando l'indietro diventa «Seleziona tutto» nello stesso posto, il vetro vecchio esce per lente e il nuovo entra per
  lente, e per qualche fotogramma si vedono due contorni uno dentro l'altro. Come in iOS, nello stesso posto il vetro
  resta uno: cambia misura con la molla, se serve, e il contenuto si scambia sfocato (R7). La lente resta per un tasto
  che nasce o se ne va davvero. Lo fa F6B.11, che lavora sugli stessi file dopo F6B.10.

**23 novembre 2026, alle 6:50, sui video della notte:**
- **La pillola di attività (F6B.10) va bene.** I tempi: **tutti i popover prendono quelli del menu «Altro»** (leggibile a
  ~300 ms, fermo a ~450–500 ms), card della pillola compresa. L'anellino a barra ritirata **resta al centro**, anche
  sul tablet sopra la maniglia di Samsung.
- **Tre difetti visti da Alessio**, da correggere prima di confermare F6B.10 e F6B.11 (F6B.10c):
  - «il tasto altro lascia indietro un posto vuoto dopo essere aperto» (probabilmente il vetro vuoto dopo un menu,
    corretto da F6B.11b dopo le riprese: va verificato sulla debug integrata);
  - «quando la sync finisce appare per qualche frame di nuovo l'icona dei filtri, nonostante siano già aperti»;
  - «in modalità scura non ci sta più il vetro dopo l'animazione dell'apparizione della sync che diventa un semplice
    titolo».
- **F6B.13 va bene.** I bersagli sotto i 48 dp: **«tasti più grandi»**, cioè più grandi anche a vista, non solo
  nell'area che si tocca (F6B.8b). Lente e tasti della barra restano a 46 di vetro con 48 di bersaglio.

**23 novembre 2026, pomeriggio** (dopo le riprese della build integrata):
- **«Invia» da 44 dp e il campo aperto a 52** (prima 40 dentro 48).
- **La pillola dell'assistente non esce mai dallo schermo:** quando c'è un campo, l'engine fa ridimensionare la finestra
  invece di spostarla (`adjustPan`), così la barra in alto resta in vista. Lo fa da solo, senza chiederlo all'app.
- **I gettoni anche negli altri campi:** il campo sotto il titolo (`Principal`) e `FluidSearchField` nella pagina.
- Da correggere i difetti delle riprese: i puntini di «Altro» che spariscono per un fotogramma all'avvio della
  sincronizzazione; nei gettoni sul tablet la prima pillola vuota con la scritta fuori posto e la fila sopra
  l'intestazione della lista. Le quattro tracce `composer-*` si riesportano col campo nuovo (F6B.15).

**Scelte di Alessio sulle tavole di F6B.16 (23 novembre 2026, sera).** Il vetro tinto di serie è l'intensità **C**, la
più piena: è la più vicina al tinto saturo di iOS 26 e resta vetro sopra le foto. L'alone dell'assistente di serie è
l'**alone 2**, vivido e continuo attorno al campo; la luce larga sulla pagina alla Gemini non serve.

Le scelte si rivedono comunque in video, quando gli elementi ci sono.

---

### F6C · Visori di file

**Fase aggiunta il 21 novembre 2026 su decisione di Alessio**, che ha approvato la proposta scritta con la bozza di
F6B: i visori di file escono da F6B e diventano una fase loro, in parallelo alla seconda metà di F6B. F6C parte appena
ci sono F6B.5a (la chiusura col dito) e F6B.1 (la barra che si sostituisce); F7 aspetta F6B e F6C, perché deve misurare
anche video e documenti.

**Perché una fase sua.** Il telaio, sei preset e un modulo nuovo sono 7 pacchetti, uno dei quali crea un modulo Gradle.
In F6B porterebbero la fase oltre i 25 pacchetti. Il piano lo prevede già: «se cresce diventa una fase sua (F6C)».

**Scopo.**

Un visore che si adatta a ciò che mostra: immagine, video, audio, documento a pagine, testo e codice, e il ripiego per
il tipo sconosciuto. Serve subito a Universal Converter, che oggi prova a decodificare come immagine, poi come testo, e
altrimenti mostra un dump esadecimale del primo KB (`PreviewLoader.kt:30-45`). Prepara inoltre l'«Anteprima» di un'app
archivio futura.

**Entra:**
- il telaio comune;
- i preset per tipo;
- il modulo facoltativo che decodifica;
- `FluidImageViewer` rivisto sul telaio, con la firma di oggi.

**Resta fuori:**
- gli strumenti di modifica veri: l'engine dà il posto e la barra, l'app fa lo strumento. In Gallery-2 ci sono già il
  ritaglio del soggetto e il testo nell'immagine;
- il trasporto: SMB, rete, cache;
- i documenti Office, che non hanno un decodificatore leggero. **Superato il 22 novembre:** entrano con la seconda
  ondata, in moduli facoltativi (sotto).

**Cosa fanno oggi le app (lettura del 2026-11-19, in sola lettura).**

| tipo | chi lo apre e come |
|---|---|
| immagine | **Universal Converter**: `BitmapFactory` ridotto a 2048 px, `fluidZoomable` dell'engine, «peek» dell'altro file tenendo premuto. **Gallery v1**: Coil, zoom da 1 a 10×, EXIF in un foglio, `sharedElement` dalla miniatura. **Gallery-2**: tasselli fino a 200 MP, pager nel tempo, pannello info tirando su (mezzo foglio sul telefono, pannello laterale da 840 dp), ritaglio del soggetto, testo nell'immagine |
| GIF, WebP animate, foto in movimento | solo Gallery-2 |
| video | **Gallery v1**: ExoPlayer con controlli suoi, quindi due interfacce sullo stesso video. **Gallery-2**: un lettore Media3 solo. **Fluidify**: Media3 a schermo pieno, controlli che spariscono dopo 3,5 s; in pratica il ritardo va da 3,5 a ~7,5 s |
| audio | **Fluidify**: lettore completo (copertina, scrubber, coda, testi). **Pampa notes**: la barra del lettore (ExoPlayer) |
| PDF, documento a pagine | nessuna app ha un visore. Universal Converter mostra il dump esadecimale; ClasseViva usa `PdfRenderer` solo per l'assistente |
| testo e codice | solo Universal Converter: monospazio, tetto di 256 KB, nessun colore di sintassi |
| sconosciuto | Universal Converter: dump esadecimale e «Apri con…»; ClasseViva: `ACTION_VIEW` |

Le barre:
- si ritirano al tocco in Gallery-2 (senza timeout) e in Fluidify (con timeout durante la riproduzione);
- Gallery v1 le ritira anche dopo 3 s;
- in Universal Converter sono fisse.

Per chiudere, Gallery-2 usa il trascinamento in giù, il pizzico che stringe o il back predittivo.

**Progetto tecnico.**

- **Il telaio**, `FluidFileViewer(count, initial, content: (index) -> FluidViewerContent, toolbar, tools, info)`:
  - **contenuto a schermo pieno**, con sfondo nero per foto e video e del tema per documenti e testo (scelta di Alessio);
  - **la chrome dichiarata con la DSL `toolbar`.** In alto «2 di 5», indietro o Chiudi, le azioni; in basso la capsula.
    Si ritira **solo al tocco**, anche durante un video (scelta di Alessio), con la grammatica della barra che si ritira (R5 V5: titolo e tasti si sfocano e svaniscono in
    170–230 ms; al ritorno sono nitidi in 300–400 ms). Le barre di sistema si nascondono;
  - **i gesti**: il pager; lo zoom, con le regole di `FluidImageViewer` su chi possiede il dito; la chiusura
    trascinando in giù con il dito di F6B.5a, verso la miniatura con lo zoom;
  - **il pannello info**: foglio di vetro a detent (F5B.2, `undimmedUpTo = Medium`), tirando su dal contenuto e dal tasto «i» (scelta di Alessio);
    pannello laterale sul tablet;
  - **gli strumenti**: `tools { tool(id, icon, label) { … } }`. Scelto uno strumento, la barra in basso diventa la sua,
    con lo stesso meccanismo della sostituzione di F6B.1 e F6B.2, e il contenuto passa al compositore dell'app.
  - **una rotta di serie** (scelta di Alessio): il visore è una pagina vera, con indietro, collegamenti e ripristino
    dopo la morte del processo; la sovrapposizione resta per chi usa già `FluidImageViewer`.
- **I contratti**, in engine-ui, senza librerie. `FluidViewerContent` ha cinque forme:
  - `Image`: un composable o un painter dell'app, con il rapporto d'aspetto;
  - `Media`: `FluidMediaSession`, cioè stato, posizione, durata, play, pausa, salto e la superficie video come
    composable;
  - `Pages`: `FluidPageSource`, cioè conteggio, misura, resa sospendibile di una pagina a una taglia;
  - `Text`: `FluidTextSource`, cioè righe a pezzi e lingua per i colori;
  - `Unknown`: `FluidFileInfo` con `FluidFileKind`.
- **I preset**, solo interfaccia:
  - **Immagine**: `FluidImageViewer` diventa un preset del telaio;
  - **Video**: comandi di vetro limpido sopra il video (R1 O6; `Clear`, M2). Il play al centro compare e sparisce per
    lente (R4 B3). C'è lo scrubber (`FluidScrubber`) e il tempo;
  - **Audio**: copertina o forma d'onda dell'app, scrubber, tasti;
  - **Documento a pagine**: pagine in colonna con zoom, «3/12», miniature in un foglio;
  - **Testo e codice**: monospazio, numeri di riga, a capo sì o no, «trova» (F6B.6), colori dal decodificatore;
  - **Sconosciuto**: icona di `FluidFileKind`, nome con l'estensione vera (`fluidTruncateFileName`), dimensione,
    «Apri con…» e «Condividi» dell'app; avviso se è un eseguibile. Il dump esadecimale si può chiedere, ma non è di
    serie.
- **Il modulo facoltativo `engine-viewer`** (il nome è una proposta):
  - adattatori Media3: l'app passa il suo `Player`. Proposta: Media3 come `compileOnly`, così la versione la sceglie
    l'app (Fluidify e Gallery-2 ne usano già una). Da verificare in F6C.4;
  - `PdfRenderer` della piattaforma; `androidx.pdf` è in alfa e non si usa;
  - testo con il riconoscimento del charset, un tetto di lettura e colori di sintassi per poche lingue;
  - un risolutore da MIME o estensione al preset, che riusa `FluidFileKind.from`;
  - `engine-ui` non dipende dal modulo. La build lo controlla.
- **Apple:**
  - Quick Look (`QLPreviewController`, SwiftUI `quickLookPreview`) è documentato;
  - Foto (barre al tocco, info tirando su) è osservato, non in R1: serve una ricerca breve;
  - `AVPlayerViewController` con i comandi di vetro è in R1 O6;
  - la comparsa del tasto di riproduzione sopra un video è misurata in R4 B3.

**Bersagli.**

| grandezza | bersaglio | fonte, fiducia |
|---|---|---|
| comandi del video che compaiono e spariscono | comparsa 430 ms (il contorno, poi il simbolo dilatato ≈2× che si contrae), scomparsa 470 ms | R4 B3, media: è proprio un tasto di riproduzione sopra un video |
| barre che si ritirano e tornano | sfocate e svanite in 170–230 ms; al ritorno nitide in 300–400 ms, a riposo in 600–800 ms | R5 V5, media |
| apertura dalla miniatura e chiusura verso di lei | molla critica a 0,355 s | F5B.3 e corr-zoom, alta |
| zoom, congedo | 4× al massimo, doppio tocco a 2,5×, congedo oltre 110 dp (i numeri di oggi di `FluidImageViewer`) | engine; Gallery v1 usa da 1 a 10× e 300 px: scelta di gusto |
| pannello info | i detent di F5B.2 | F5B.2 |
| ritiro automatico delle barre durante un video | nessuno: le barre si ritirano solo al tocco | scelta di Alessio (21 novembre) |

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F6C.0 | **Ricerca breve**: i tipi e cosa fa ciascuno, guardando Universal Converter, Gallery v1 e 2, Fluidify, Pampa notes, Quick Look, Foto, File e il lettore di iOS 26; l'elenco per Alessio | `docs/liquid-glass/ricerca/visori.md`, `artifacts/liquid-glass/ricerca/visori/` | — | — | Sol |
| F6C.1 | **Telaio**: contenuto, chrome che si ritira al tocco, gesti e chiusura col dito, pannello info, modo strumento, sfoglio; i contratti di contenuto | `ui/fluid/viewer/FluidFileViewer.kt`, `ui/fluid/viewer/FluidViewerChrome.kt`, `ui/fluid/viewer/FluidViewerContent.kt` (nuovi), `test/fluid/viewer/` | F6B.5a, F6B.1, F4A.4, F5B.2, risposte a F6C.0 | G | Astra |
| F6C.2 | **Preset immagine, testo e codice, sconosciuto**; `FluidImageViewer` sul telaio con la firma di oggi | `ui/fluid/viewer/FluidImagePreset.kt`, `ui/fluid/viewer/FluidTextPreset.kt`, `ui/fluid/viewer/FluidUnknownPreset.kt` (nuovi), `ui/fluid/FluidImageViewer.kt`, `test/fluid/viewer/` | F6C.1, F6B.6 | G | Opus (Claude secondary) |
| F6C.3 | **Preset video, audio e documento a pagine** | `ui/fluid/viewer/FluidMediaPreset.kt`, `ui/fluid/viewer/FluidPagesPreset.kt` (nuovi), `test/fluid/viewer/` | F6C.1 | G | Sol |
| F6C.4 | **Modulo `engine-viewer`**: Media3, `PdfRenderer`, testo, risolutore | `engine-viewer/**` (nuovo), `settings.gradle`, `versions.gradle`, `sample/build.gradle` (una riga) | F6C.1 | G | Opus (Claude secondary) |
| F6C.5 | **Galleria «Visori», tracce e schede**; prova in sola lettura con i tipi di Universal Converter aperti dal telaio | `sample/…/viewer/`, `test/glass/field/trace/F6c*`, `tools/glassbench/traces/f6c/`, `ref/componenti/visori.md` (nuova), `ref/moduli/viewer.md` (nuova), `ref/componenti/contenuto-testo-e-media.md` (un rimando) | F6C.1–4 | G | Opus (Claude secondary) |
| F6C.6 | **Sessione sul tablet** e rapporto. Si fa insieme a F6B.14 se i tempi coincidono | `artifacts/liquid-glass/sessioni/S-F6C.md`, `stato.md` | tutti | G, D | orchestratore + Sol xhigh |

F6C.2, F6C.3 e F6C.4 hanno perimetri disgiunti e possono scrivere insieme dopo F6C.1.

**Risultati osservabili.**

- Una miniatura si apre nel visore. Un tocco ritira le barre, un altro le riporta.
- Tirando su compaiono le informazioni. Trascinando giù il file torna nella miniatura.
- Un video mostra i comandi di vetro sopra di sé.
- Un PDF si sfoglia a pagine col contatore.
- Un file di testo si cerca con «trova».
- Un file sconosciuto mostra nome, tipo, dimensione e «Apri con…», mai un vicolo cieco.
- Un'app dichiara «Ritaglia» e la barra in basso diventa quella del ritaglio.

**Come si verifica.**

- **Tracce:**
  - `visore-apre`, `visore-barre-tocco`, `visore-info-su`, `visore-chiude-giu`;
  - `video-comandi`, contro `B3_comparsa_play`;
  - `pdf-pagine`, `testo-trova`.
- **Test:**
  - chi possiede il dito (`FluidImageViewer` di oggi, più il pager di pagine e la chiusura);
  - il risolutore dei tipi, compresa la regola di `FluidFileKind` per cui un eseguibile non viene mai declassato;
  - un controllo di build: engine-ui non ha dipendenze di decodifica.
- **Backlog per la sessione:** video vero sul tablet, PDF di molte pagine, testo grande, TalkBack.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F6C-a | le barre si ritirano e tornano come la barra che si ritira; il contenuto non salta | 8,5 |
| F6C-b | gesti: zoom, pager e chiusura non litigano; la chiusura torna nella miniatura | 9 |
| F6C-c | ogni tipo ha il suo preset; lo sconosciuto non è mai un vicolo cieco | 8,5 |
| F6C-d | `engine-ui` non dipende da librerie di decodifica (controllato dalla build) | 9 |
| F6C-e | un'app dichiara uno strumento e la barra diventa la sua | 8 |

**Rischi e ripieghi.**

- **Media3 in due versioni** (dell'app e del modulo). Ripiego: il modulo dichiara Media3 come `compileOnly` e prende il
  `Player` dell'app; la versione la sceglie l'app. Va verificato in F6C.4.
- **`PdfRenderer` su file grandi** è lento e non si può usare da più thread. Ripiego: una pagina alla volta su un
  thread solo, con una cache di poche pagine e anteprime a bassa risoluzione durante lo scorrimento.
- **I tasselli fino a 200 MP di Gallery-2** non stanno nel preset immagine della prima versione. Ripiego: l'app passa il
  suo composable a tasselli come contenuto `Image`; il telaio gli dà gesti e chrome.

**Scelte di Alessio del 21 novembre 2026.**

- **Modo di serie**: una rotta, cioè una pagina vera con indietro, collegamenti e ripristino. La sovrapposizione resta per
  chi usa già `FluidImageViewer`.
- **Barre durante un video**: si ritirano solo al tocco; nessun timer.
- **Pannello info**: tirando su dal contenuto e dal tasto «i».
- **Sfondo**: nero per foto e video, del tema per documenti e testo.
- **I tipi della prima versione** (dopo F6C.0, `ricerca/visori.md`, 21 novembre): **tutti e sei**, cioè immagine (anche
  animata), video, audio, documento a pagine (PDF), testo e codice, sconosciuto, come nella §8 della ricerca. Fuori i
  documenti Office, gli archivi, gli ebook e il 3D: per loro il visore offre «Apri con…».
- **GIF e WebP animate le decodifica il modulo facoltativo** `engine-viewer` (da un file o un URI); `engine-ui` resta
  senza decoder.

#### F6C, seconda ondata (22 novembre 2026)

**Da dove nasce.** Alessio ha guardato le riprese di F6C.5 sul tablet: «vanno più o meno bene», ma:
- le pagine dei preset sono «ancora molto spoglie e brutte, non ciò che mi aspetterei da uno strumento così profondo»;
- l'apertura dei file che non sono foto o video è «scattosa e davvero poco naturale»;
- a molte transizioni manca lo scurimento della pagina sotto, anche nel back predittivo: è la fase F6D, qui sotto;
- il visore deve essere «quanto più universale possibile», a moduli da aggiungere alla singola app, perché un'app che non
  ha bisogno di tutti i visori non paghi lo spazio. Universal Converter avrà il visore universale;
- restano i due difetti visti nelle riprese: «Trova» con la tastiera finisce sotto la barra di stato, e l'audio mostra
  la durata «—» finché non si preme Play.

**F6C.5 aspetta** (scelta di Alessio): la galleria non entra nel ramo finché i preset non sono rifatti. La sua patch è un
commit locale sul ramo di lavoro `t3/visori-2`, da cui partono i pacchetti della seconda ondata. Il ramo rientra in
`t3/liquid-glass-engine` quando Alessio approva F6C.15.

**Cambia rispetto alla prima ondata.** Fra i tipi esclusi, «i documenti Office, gli archivi, gli ebook e il 3D» entrano.
Ciascuna famiglia è un **modulo facoltativo separato**, che si registra presso il risolutore di `engine-viewer`; un
modulo unico li raccoglie tutti per chi, come Universal Converter, vuole il visore universale. `engine-ui` resta senza
decodificatori.

**Scelte di Alessio del 22 novembre 2026.**
- **Documenti Office:** «pagine come il documento». I fogli sono impaginati uno sotto l'altro e si zoomano come un PDF,
  come Quick Look; le slide sono una per pagina, i fogli di calcolo una griglia.
- **Apertura dei file che non sono foto o video:** dalla miniatura. La miniatura o l'icona cresce fino alla pagina, il
  fondo arriva verso la fine, la pagina sotto si scurisce (F6D). La chiusura fa il percorso inverso, anche col dito.
- **Prima ondata delle famiglie: tutte e quattro.**
  - **Office:** DOCX, XLSX, PPTX, ODT, ODS, ODP, RTF.
  - **Archivi:** ZIP, 7z, RAR, TAR. Mostrano l'elenco del contenuto e l'anteprima dei file dentro, aperti dallo stesso
    risolutore.
  - **Testi ricchi e dati:** Markdown e HTML resi, CSV come tabella, JSON e XML come albero, EPUB, EML, ICS, VCF.
  - **Immagini speciali, font, 3D:** HEIC, AVIF, RAW, TIFF, SVG, PSD; l'anteprima dei font; modelli GLB, OBJ, STL.
- **L'aspetto delle pagine rifatte** si sceglie dalle proposte di F6C.7, mostrate in chat come immagini.

**Dopo le tavole di F6C.7, 22 novembre 2026** (ricerca `docs/liquid-glass/ricerca/visori-2.md`):
- **Aspetto:** fra le tre direzioni (A Fedele, B Ispettore, C Atmosfera), Alessio vuole «un mix fra la A e la C,
  tendente verso la A e con ovviamente il tasto per maggiori info che ti da le info della B». Quindi:
  - la pagina è quella di A, il contenuto pulito come Quick Look, con qualche tocco di C;
  - il tasto delle informazioni apre il pannello con le informazioni ricche di B: fatti, struttura, capitoli, firma,
    filtri, peso.

  F6C.7 rifà una tavola «Mix» da mostrare prima di F6C.9.
- **3D:** Filament (Google, Apache-2.0), con i materiali e la luce come AR Quick Look. Pesa ≈6,5 MB nell'app installata,
  solo in `engine-viewer-3d`.
- **Archivi:** libarchive (`me.zhanghai.android.libarchive`, Apache-2.0 e BSD), ≈2,35 MB solo in `engine-viewer-archive`.
- **Office:** i caratteri con le misure di Word (Carlito, Caladea, Liberation, OFL), così pagine e a capo cadono come in
  Word. Pesano 3–6 MB, solo in `engine-viewer-office`.
- **Le forme di contenuto nuove** `Grid`, per fogli e CSV, e `Custom`, per archivi, JSON, EPUB e il resto, stanno in
  `engine-ui` e le fa F6C.8. Il contratto non è ancora uscito in una versione, quindi aggiungerle non rompe nessuno.

**Dopo la tavola «D · Mix», 22 novembre 2026:**
- **Aspetto: «D · Mix» va bene** (`ricerca/visori-2.md` §5.1 e §5.2). La base è A. Da C vengono:
  - la tinta leggera del file, solo su audio, eseguibile, sconosciuto e archivio, mai su documenti, testo, dati e slide;
    sparisce con «Riduci trasparenza» e con il contrasto alto;
  - il lettore audio in un pannello di vetro, con la copertina e il suo alone;
  - l'eseguibile con l'icona e l'alone, i fatti in capsule e l'avviso in vetro ambra;
  - le cartelle dell'archivio come tessere di vetro;
  - i punti colorati per fogli, tipi del JSON e lingua del codice.

  Il tasto «i» apre il pannello con le informazioni di B: a Medium sopra il contenuto senza velo, a Large col velo.
- **Caratteri di Office: solo latino**, 1,25 MB. Greco, cirillico, arabo e CJK vanno a capo in modo approssimato, e il
  pannello info lo dice.
- **3D anche in AR, con ARCore.** Il modello si posa nella stanza come in AR Quick Look. Sta in un modulo facoltativo a
  parte, `engine-viewer-ar`, che chiede la fotocamera e un dispositivo certificato ARCore. Senza, il visore 3D resta
  quello di Filament sul fondo del tema. È il pacchetto F6C.16.

**23 novembre 2026, alle 6:50, sui video della notte:**
- **L'apertura dalla miniatura (F6C.10) va bene.** **La galleria «Visori» (F6C.15 e F6C.15b) va bene.**
- **Le pagine «D · Mix» non ancora:** «Non mi convince che manca tipo l'anteprima, e anche le dimensioni di certi
  elementi e anche come sono fatti non sono proprio in pari con la reference D».
  - **L'anteprima** sono le miniature dei file: ogni file mostra il suo contenuto in miniatura come in File di iOS (le
    prime righe del testo e del codice, il Markdown reso, l'albero JSON, la tabella CSV, l'icona dell'app, il modello
    3D), e l'apertura parte da lì. Oggi molti tipi hanno una tessera grigia con la sigla (F6C.17).
  - **Le pagine al dp sulla tavola D**, pagina per pagina accanto alla tavola, in formato telefono; sul tablet le
    stesse forme in una colonna più larga (F6C.18).
- **Il peso di Fluid Glass con tutti i visori** (~46 MB la bench): per lo store **solo arm64**. Alessio aveva scelto
  gli APK divisi per architettura; il Pampa Store conosce un solo APK per versione (`apkAsset`), e alle 11 ha scelto
  arm64 (~20 MB stimati). Si fa alla prima pubblicazione con i visori.
- **Alle 11:30 le pagine vanno bene** («Sì, vanno bene»), sui confronti del secondo giro di F6C.18 accanto alla tavola,
  con le miniature di F6C.17. Restano la piastra dietro il titolo del pannello info (terzo giro), la freccia accanto al
  titolo che apre il menu del file (il titolo selettore di F6B.11, dopo l'unione col ramo principale) e le riprese.
- **23 novembre, pomeriggio:** «•••» con voci vere per tutti i tipi (Markdown, HTML, EPUB, mail, calendario, contatti,
  caratteri, 3D, testo e codice), le tracce del banco delle aperture dei visori, le miniature del 3D con le texture e
  dell'HTML con stili e immagini locali. Da correggere dalle riprese: «Estrai tutto» a metà schermo sopra l'ultima riga
  dell'archivio sul tablet, e la miniatura del DNG che resta un'icona anche sul dispositivo (F6C.20, F6C.21).

**Moduli** (i nomi sono proposte; li fissa F6C.7):

| modulo | famiglia |
|---|---|
| `engine-viewer` | quello di oggi: Media3, PDF, testo, GIF/WebP animate, risolutore. Diventa il **registro** dei moduli |
| `engine-viewer-office` | Office |
| `engine-viewer-archive` | archivi |
| `engine-viewer-data` | testi ricchi e dati |
| `engine-viewer-graphics` | immagini speciali e font |
| `engine-viewer-3d` | modelli 3D con Filament (scelta di Alessio) |
| `engine-viewer-ar` | il modello 3D posato nella stanza con ARCore (scelta di Alessio); dipende da `engine-viewer-3d` |
| `engine-viewer-all` | li raccoglie tutti, per Universal Converter |

Ogni modulo dichiara il suo peso nell'APK, misurato da F6C.15, ed è scritto nella scheda. Una libreria esterna entra solo
se:
- la licenza è compatibile con un'app pubblicata, cioè Apache, MIT, BSD o simili, senza GPL;
- il peso è dichiarato;
- non esiste una lettura propria ragionevole.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F6C.7 | **Ricerca e proposte.** Le pagine di Quick Look e di File di iOS 26 per ogni tipo; l'apertura di un documento dalla miniatura; per ogni famiglia come si legge (lettura propria o libreria, licenza, peso, versione minima di Android). **Due o tre proposte d'aspetto** per le pagine di audio, documento, testo, sconosciuto, Office, archivio e dati, rese come immagini per Alessio | `docs/liquid-glass/ricerca/visori-2.md`, `artifacts/liquid-glass/ricerca/visori-2/` | — | — | Opus (Claude secondary) |
| F6C.8 | **Il registro dei moduli.** I moduli di famiglia aggiungono tipi al risolutore senza toccarlo, con priorità e ripiego; il contratto `Pages` serve anche a Office; le forme `Grid` e `Custom`; `engine-viewer-all`; `engine-install.ps1` conosce i moduli | `engine-viewer/**`, `engine-viewer-all/**` (nuovo), `ui/fluid/viewer/FluidViewerContent.kt`, `settings.gradle`, `tools/engine-install.ps1` | F6C.7 | G | Opus (Claude secondary) |
| F6C.9 | **I preset rifatti** come scelto dalle proposte: audio, documento a pagine, testo e codice, sconosciuto ed eseguibile, pannello info. Più i due difetti: «Trova» sotto la barra di stato con la tastiera, durata dell'audio prima di Play | `ui/fluid/viewer/*Preset.kt`, `ui/fluid/viewer/FluidViewerChrome.kt`, `test/fluid/viewer/` | F6C.7, scelte di Alessio | G | Astra |
| F6C.10 | **L'apertura dalla miniatura per ogni tipo**, e la chiusura inversa col dito, con lo scurimento di F6D | `ui/fluid/viewer/FluidFileViewer.kt`, `test/fluid/viewer/` | F6C.9, F6D.1 | G | Sol |
| F6C.11 | **Office**: DOCX, ODT e RTF impaginati; XLSX e ODS in griglia; PPTX e ODP a slide | `engine-viewer-office/**` (nuovo), `settings.gradle` (una riga) | F6C.8 | G | Astra |
| F6C.12 | **Archivi**: elenco, cartelle, anteprima dei file dentro tramite il risolutore, file protetti e danneggiati | `engine-viewer-archive/**` (nuovo), `settings.gradle` (una riga) | F6C.8 | G | Sol |
| F6C.13 | **Testi ricchi e dati**: Markdown, HTML, CSV, JSON, XML, EPUB, EML, ICS, VCF | `engine-viewer-data/**` (nuovo), `settings.gradle` (una riga) | F6C.8 | G | Opus (Claude secondary) |
| F6C.14 | **Immagini speciali, font, 3D** | `engine-viewer-graphics/**`, `engine-viewer-3d/**` (nuovi), `settings.gradle` (una riga) | F6C.8 | G | Sol |
| F6C.15 | **La galleria «Visori» rifatta**, partendo da F6C.5: ogni famiglia, l'apertura dalla miniatura, il peso di ogni modulo, le tracce nuove e le schede. Il visore universale di Universal Converter, in sola lettura | `sample/…/viewer/`, `test/glass/field/trace/F6c*`, `tools/glassbench/traces/f6c/`, `ref/componenti/visori.md`, `ref/moduli/viewer*.md` | tutti | G | Opus (Claude secondary) |
| F6C.16 | **AR**: il modello 3D posato nella stanza con ARCore, come AR Quick Look; il tasto «AR» nel visore 3D solo dove ARCore c'è; la fotocamera chiesta al tocco | `engine-viewer-ar/**` (nuovo), `settings.gradle` (una riga) | F6C.14 | G, D | Sol |
| F6C.17 | **Le anteprime**: ogni file mostra il suo contenuto in miniatura come in File di iOS, e l'apertura parte da lì (Alessio, 23 novembre) | `engine-viewer/…/FluidViewerRegistry.kt` (le miniature), i file `*Thumbnail.kt` delle famiglie, `sample/…/viewer/` | F6C.15b | G | Opus (Claude secondary) |
| F6C.18 | **Le pagine al dp sulla tavola D**: misure e forme pagina per pagina accanto alla tavola, in formato telefono (Alessio, 23 novembre) | `engine-ui/…/viewer/` (i preset), le pagine delle famiglie | F6C.15b | G | Sol xhigh |

F6C.11–F6C.14 hanno perimetri disgiunti e partono insieme dopo F6C.8, tranne la riga di `settings.gradle`, che
l'orchestratore unisce. F6C.9 può lavorare insieme a loro. F6C.16 parte dopo F6C.14. F6C.6, la sessione sul tablet, si fa dopo F6C.15 e F6C.16.

**Risultati osservabili in più.**
- Un DOCX si apre a pagine come il documento, un PPTX a slide, un XLSX in griglia.
- Uno ZIP mostra il suo contenuto, e un file dentro si apre col suo preset.
- Un Markdown è reso, un CSV è una tabella, un JSON un albero, un EPUB si legge a capitoli.
- Un HEIC, un SVG, un font e un modello 3D hanno ognuno la sua anteprima.
- Ogni file che non è foto o video si apre dalla sua miniatura e ci torna.
- Un'app che non aggiunge un modulo non ne paga il peso, e il tipo che non conosce resta sconosciuto, con «Apri con…».

**Sottocategorie in più.**

| id | sottocategoria | minimo |
|---|---|---|
| F6C-f | le pagine dei preset sono ricche e curate quanto lo strumento (giudizio di Alessio sulle riprese) | 8,5 |
| F6C-g | l'apertura dalla miniatura è continua per ogni tipo; niente scatti | 9 |
| F6C-h | ogni famiglia è un modulo a parte: chi non lo aggiunge non lo paga, e la build lo controlla | 9 |
| F6C-i | Office a pagine somiglia al documento: titoli, stili, tabelle, immagini, a capo | 8 |

---

### F6D · Lo scurimento nelle transizioni

**Fase aggiunta il 22 novembre 2026 su richiesta di Alessio:** «ciò che manca a tante transizioni è lo scurimento delle
pagine (anche tipo nella predictive back gesture la pagina non in primo piano non è scurita come su iOS)».

**Oggi.** `FluidPageTransition.Slide` lascia la pagina sotto piena e opaca: arretra di un terzo con l'ombra di 36 dp sul
bordo della pagina che arriva, ma non si scurisce. Solo «Cresce» scurisce lo sfondo (`FluidPageMotion.GrowDim` = 0,18).

**Scopo.** In ogni transizione fra due pagine quella che non è in primo piano si scurisce come su iOS. Vale:
- quando una pagina arriva o se ne va;
- quando il dito la tiene, nel back predittivo di sistema e nel back col dito dell'app: lo scurimento segue il dito;
- nel visore che si apre dalla miniatura;
- nello zoom di `Expand`;
- in «Cresce», che si allinea alla stessa curva se F6D.0 lo chiede.

Le due pagine non si leggono mai una attraverso l'altra: lo scurimento è un velo nero sulla pagina sotto, non una
sfumatura di quella sopra.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F6D.0 | **Misura**: quanto e con che curva iOS 26 scurisce la pagina sotto nel push, nel pop, nel pop col dito, nello zoom e nell'apertura di Quick Look, in chiaro e in scuro, dai video di Apple fotogramma per fotogramma | `docs/liquid-glass/ricerca/scurimento.md`, `artifacts/liquid-glass/ricerca/scurimento/` | — | — | Sol xhigh |
| F6D.1 | **Lo scurimento nell'host delle pagine**: `Slide`, `ShrinkSlide`, `Expand`, back predittivo e back col dito; il numero e la curva in `FluidPageMotion`, con la fonte; le tracce del banco | `ui/page/FluidPageHost.kt`, `ui/page/FluidPageMotion.kt`, `ui/navigation/FluidNavHost.kt`, `test/page/`, `test/glass/field/trace/F6d*`, `tools/glassbench/traces/f6d/` | F6D.0 | G | Astra |
| F6D.2 | Si prova sul tablet con F6B.14 e F6C.6 | — | F6D.1 | D | orchestratore + Sol xhigh |

**Come si verifica.**
- Tracce a 120 Hz, in chiaro e in scuro, con il collage di ogni fotogramma: `pagina-arriva`, `pagina-col-dito`,
  `pagina-col-dito-annullata`, `zoom-scurisce`. Ognuna si confronta col video di Apple.
- Test: con il dito fermo a metà lo scurimento è a metà della sua curva; annullando torna a zero senza salti; nessun
  fotogramma ha due pagine leggibili una attraverso l'altra.
- Per Alessio: le stesse quattro, a tempo vero e rallentate 4×, accanto ad Apple.

| id | sottocategoria | minimo |
|---|---|---|
| F6D-a | la pagina sotto si scurisce come su iOS, in ogni transizione e col dito | 9 |

---

### Prima del push finale in `main`: la repo pulita (Alessio, 23 novembre 2026)

Il ramo porta un diff di +7,28 milioni di righe: 7,01 milioni sono le tracce del banco (`tools/glassbench/traces/`,
~232 MB di JSON che si rigenerano dai test), e il codice vero, test compresi, è ~250 mila righe. Alla fine di F6, prima
di unire in `main`, un pacchetto di pulizia toglie da git ciò che si rigenera (tenendolo in locale o compresso con un
manifesto SHA), lascia ciò che serve ai test (golden, file di prova) e scrive le regole in `.gitignore`. L'unione in
`main` si fa schiacciata, così la sua storia non si porta i 300 MB del ramo; prima si chiede ad Alessio.

### F7 · Ottimizzazione

**Le indicazioni di Alessio, 23 novembre 2026** (prima di cominciare F7):
- **Un lavoro serio, anche a costo di tanti agenti.** Parte insieme agli elementi nuovi del giro di idee, dopo la fine
  di F6; finché F6 non è chiuso, sul tablet ha la precedenza F6.
- **La qualità d'immagine si sacrifica il meno possibile** quando il dispositivo lo permette, ma con i consumi tenuti
  sotto controllo: batteria e calore vanno insieme.
- **Mai sacrificare i fotogrammi.** Un 120 FPS pulito e costante su uno schermo da 120 Hz. Contano soprattutto i picchi
  (gli spike), più del consumo medio, che conta per la batteria.
- **La scala automatica per le fasce più basse**, senza niente da impostare e senza che l'utente veda niente. Il caso
  noto: un Galaxy A52s (Android 14) supporta tutto ciò che di pesante c'è nell'engine ma non ha la potenza per
  reggerlo, e ClasseViva Expressive si chiude poco dopo l'avvio, secondo Alessio probabilmente per la RAM.
- **Nessun dispositivo di fascia bassa per le prove**: ci sono solo il Tab S9 e il telefono, tutti e due di fascia alta,
  con margine sul preset massimo. Per le fasce basse si va a fiducia sul codice scritto, sulle review e sulle misure che
  si possono simulare (memoria, carico della GPU, scale ridotte).

**Seconda versione (notte fra il 23 e il 24 novembre 2026).** Inventario e proposta completi in
`artifacts/liquid-glass/sessioni/f7-piano-2/` (`inventario.md`, `proposta.md`). In breve:
- **Bersagli a 120 Hz sul Tab S9, prima nel formato telefono.** P99 del passo fra presentazioni ≤ 1 periodo + 0,5 ms,
  p99,9 ≤ 2 periodi + 0,5 ms, slot saltati ≤ 0,5 %, nessuna serie di due slot saltati. Servono almeno 1.000 passi
  per il p99 e 10.000 per il p99,9. Si parte dal menu di gruppo a caldo, che nelle serie archiviate fa 51–52 ms al
  p90 con il 65–67 % di jank. S25 ed emulatore fuori dalle prove.
- **Scala automatica a tre livelli** (Pieno, Ridotto, Protetto), interna e senza impostazioni:
  - si decide prima della prima allocazione grande, con RAM, heap, `isLowRamDevice` e classe multimediale;
  - durante l'uso contano stato termico, risparmio energetico e frame persi;
  - si scende dopo due finestre da 120 frame col ≥3 % di scadenze mancate, oppure subito con pressione critica o
    SEVERE;
  - si risale di un livello alla posa, dopo 30 s e tre finestre buone.
- **Memoria prenotata prima di allocare.** Tetti per processo di 128, 64 e 32 MiB, divisi fra vetro, altre cache,
  miniature e visori, e mai oltre un quarto dell'heap. Per l'A52s si leggono `getHistoricalProcessExitReasons`.
- **Pacchetti nuovi da F7.8 a F7.17** (F7.1–F7.7 conservano il loro significato):
  - F7.8: le misure degli spike;
  - F7.9: la prenotazione della memoria;
  - F7.10: la politica della scala;
  - F7.11: i segnali Android e il ciclo di vita;
  - F7.12: i livelli applicati al vetro;
  - F7.13: miniature e visori entro i byte;
  - F7.14: le scene di F6B, F6C, F6D e F8 in «Misure»;
  - F7.15: gli spike di gruppo, foglio e prima apertura;
  - F7.16: le guardie per componente;
  - F7.17: la sessione finale S6.
- F7.8, F7.9 e F7.10 sono partiti la notte del 24 novembre, al PC.

**Scopo.** Far stare tutto nel fotogramma su tablet e telefono senza cambiare ciò che si vede. **Entra**: misure su Tab S9 e
S25; le leve; i bilanci per fotogramma; le guardie contro le regressioni di costo. **Resta fuori**: qualunque cambio di resa
non imposto da un bilancio (e in quel caso passa da Alessio come confronto). Misura anche gli elementi di F6B (gli
scenari nuovi di F6B.13) e i visori di F6C: parte dopo tutte e due.

**Progetto tecnico.** Le leve, nell'ordine in cui si provano (ognuna misurata da sola, prima e dopo, sugli stessi scenari):

1. **meno nodi**: luce a riposo registrata una volta in un layer e ridisegnata (come fa oggi il bordo a riposo); ombre
   condivise fra lastre uguali;
2. **una cattura per campo** dove ne restano di più; fusione solo in movimento;
3. **risoluzione della cattura** con isteresi alla Haze (punteggio = pixel × aggiornamenti ravvicinati, due livelli, soglia
   d'uscita più bassa di quella d'ingresso) al posto della soglia secca di `quantiseScaleFactor`
   (`bd/DrawBackdropModifier.kt:443-452`);
4. **nodo di sfocatura stabile** quando cambiano solo gli uniform (o il corpo a due layer, se non è già stato adottato);
5. **dispersione solo sui piccoli e spenta in movimento** (c'è già), **ombra nello shader solo in viaggio** (è già così);
6. **riscaldamento** degli shader all'avvio, fuori schermo;
7. **sonda sospesa** quando la cattura non cambia; frequenza per contenitore;
8. **sorgenti a schermo intero registrate solo se qualcuno le legge** (il candidato 2.14 mai fatto,
   `ref/componenti/vetro.md:600-605`): è il costo noto più grande dell'S25 (47 passate GPU, misura del 2026-10-13);
9. **bordo dello scorrimento**: tenuta della cattura, metà risoluzione, striscia solo quando il contenuto è sotto.

**Debito di costo ereditato da F1B (decisione di Alessio, 2026-11-12).** Le trasformazioni grandi col materiale unico
costano tre o quattro volte quelle di prima, perché la superficie in viaggio si cattura a piena risoluzione
(`PhysicsLiquidCaptureScale = 1f`: luce e filo sono nel corpo). Prova già fatta: a metà risoluzione (c) passa dall'11,8%
al 3,4% di fotogrammi lenti (GPU al novantesimo percentile da 16 a 8 ms); spegnendo l'ombra in corpo, 5,4%. Il rimedio
atteso è la luce di nuovo su un nodo suo, o la cattura ridotta col filo fuori dal corpo. **Traguardo: tornare ai numeri
della partenza**, sul Tab S9, con `dumpsys gfxinfo` sulle stesse prove (`moto/f1b/partenza/strumenti/lotto-gfx-cfh.sh`):

| prova (tema scuro) | partenza: lenti · p50/p90/p95 ms | dopo F1B |
|---|---|---|
| (c) un gruppo di tasti che diventa un menu | 3% · 14/18/20 | 11% · 15/32/34 |
| (f) il menu contestuale | 5% · 13/25/30 | 27% · 9/65/73 |
| (h) la card che diventa foglio | 13% · 18/30/32 | 24% · 18/44/48 |
| il tasto che diventa pagina intera | da misurare quando esiste (F5B) | – |

Lo stesso vale per i passi lunghi dentro i viaggi (oltre 12,5 ms): (c) dal 4% al 31%, (f) dal 22% al 54%, (h) dal 26% al
55%. Fino a F7 il costo non si tocca e non si porta ad Alessio: «per ora puntiamo alla qualità».

**Debito di costo ereditato da F2 (2026-11-13).** Scorrere una pagina di foto sotto barra e tab bar del vetro nuovo dà
il 19–26% di fotogrammi lenti contro il ~12% di `Classic` sul Tab S9 (sul testo 12–15% contro 10–12%; in tema scuro
uguale sulle pagine della galleria): A/B a freddo dell'orchestratore, `artifacts/liquid-glass/sessioni/s3/costo-freddo/`.
F2.5b e S3 danno gli stessi numeri. **Metodo, da qui in avanti**: una corsa sola non basta (con lo stesso APK le foto
vanno dal 18 al 26%); ogni confronto di costo si fa con almeno tre corse alternate per APK, a tablet freddo, scrivendo
la temperatura della batteria di quel momento (`mSavedBatteryMaxTemp` è il massimo storico, non la temperatura). Si
aggiunge la scena `scorrimento` della pagina «Adattività» nei due temi, coi numeri della sessione di chiusura di F2.

**Bilanci.** Non si inventano adesso: si fissano in S5 sulla baseline, con due regole. (i) Nessuno scenario è peggio della
3.1.2 misurata **sullo stesso dispositivo** con l'APK di riferimento conservato in F0 (sul tablet in S1, sul telefono in
S5, dove l'S25 entra per la prima volta), salvo dove il materiale nuovo fa una cosa che prima non esisteva. Le colonne
sono tre e non si confondono: 3.1.2 di riferimento, materiale nuovo prima delle leve, materiale nuovo dopo. (ii) Il
bersaglio è stare nel periodo del display al novantesimo percentile sugli scenari fissati (scorrimento di una lista con
barra e tab bar; apertura e chiusura di un menu; cambio di contesto di una barra; pressione continua su una capsula; foglio
trascinato; pagina con otto lastre). Dove il periodo è 8,3 ms (120 Hz) e la baseline di oggi è già 7–10 ms di RenderThread
(R2 §11), il bersaglio realistico lo dice S5 e si scrive qui.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F7.1 | Misura: scenari fissi nella pagina «Misure», script di cattura e riassunto dei tempi. Si scrive **prima di S5**, che li usa | `sample/…/measure/`, `tools/qa/perf-glass.sh`, `tools/qa/perf-summary.py` | F6.1–F6.8 (non S5) | G, D | Opus |
| F7.2 | Risoluzione con isteresi; nodo di sfocatura stabile | `bd/DrawBackdropModifier.kt`, `ui/fluid/FluidGlassQuality.kt`, `test/glass/backdrop/BackdropTextureCapTest.kt`, `test/fluid/FluidGlassQualityTest.kt` | F7.1 | G | Fable |
| F7.3 | Nodi e catture: luce in cache a riposo, ombre condivise, palco e fusione solo in movimento | `gf/GlassShadow.kt`, `gf/GlassFieldEffects.kt`, `gf/GlassPlane.kt`, `ui/fluid/FluidGlassContainer.kt` | F7.1 | G | Fable |
| F7.4 | Riscaldamento, sonda, bordo dello scorrimento | `gf/GlassFieldHealth.kt`, `gf/GlassProbe.kt`, `ui/fluid/FluidScrollEdge.kt` | F7.1 | G | Opus |
| F7.5 | Sorgenti a schermo intero senza lettori | `ui/fluid/GlassMaterial.kt` (`glassBackdropSource`), `bd/backdrops/LayerBackdropModifier.kt` | F7.1 | G | Opus |
| F7.6 | Guardie: bilanci scritti, conta dei nodi per componente, rapporto prima/dopo | `sample/src/testDebug/…/GlassNodeCountTest.kt`, `ref/componenti/vetro.md` (costi), `artifacts/liquid-glass/sessioni/F7-bilanci.md` | F7.2–5 | G | Sol |
| F7.7 | Verifica su tablet e telefono (parte di **S6**) | `artifacts/liquid-glass/sessioni/S6.md` | tutti | G, D | orchestratore + Opus |

F7.2–F7.5 toccano file diversi salvo `bd/DrawBackdropModifier.kt` (F7.2): gli altri non lo scrivono. F7.1 è l'unico
pacchetto di F7 che gira prima di S5; gli altri partono dalla baseline che S5 ha misurato.

**Risultati osservabili.** Una tabella per scenario e per dispositivo: prima, dopo, bilancio, esito; gli stessi collage e le
stesse immagini di riferimento di F1–F6 **invariati** (`compare` a differenza zero dove la leva non tocca la resa, e sotto
tolleranza dichiarata dove la tocca).

**Come si verifica.** Dispositivo: è la fase che si verifica lì. Banco: `compare` su tutte le `golden/liquid/`; `pair` di
tre tracce a campione per provare che il movimento non è cambiato. Test: conta dei nodi, tetti di texture, qualità.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F7-a | ogni scenario dentro il suo bilancio su Tab S9 e S25 (è F1 «dopo»: 8,5 su misure del dispositivo) | 8,5 |
| F7-b | la resa non è cambiata: immagini e collage identici o dentro la tolleranza scritta | 9 |
| F7-c | ogni leva è misurata da sola e resta solo se guadagna | 8,5 |
| F7-d | nessuno scatto alla prima apparizione di un elemento (compilazione, prima cattura) | 8,5 |
| F7-e | memoria: layer e cache GPU non crescono con il numero di lastre oltre il bilancio | 8 |

**Rischi e ripieghi.** Un bilancio non si raggiunge senza toccare la resa: si porta ad Alessio un confronto «pieno / ridotto»
con il guadagno accanto, per i soli elementi coinvolti (per esempio dispersione, numero di pezzi fusi, altezza del bordo). Le
due GPU si comportano diversamente: i livelli di qualità sono per dispositivo, decisi dalla sonda di costo all'avvio.

**Scelte di gusto.** Solo se serve tagliare: quale delle rese ridotte è accettabile, elemento per elemento.

---

### F8 · Consegna

**Scopo.** Rendere il lavoro usabile da chi scrive un'app e da chi mantiene l'engine. **Entra**: schede e regole; tabella
SwiftUI ↔ Fluid; note di migrazione; catalogo delle API; galleria; pulizia del codice morto; licenze; changelog e versione;
S6. **Resta fuori**: la migrazione delle app (incarico a parte, da decidere con Alessio) e il rilascio sullo store.

**Progetto tecnico.**

- Schede: `ref/componenti/vetro.md` e `vetro-backdrop.md` riscritte attorno al materiale; `fluid-physics-motore.md`
  (il motore senza il suo disegno); `piano-flottante.md` (nuova); `barre.md`, `menu-liquidi.md`, `menu-modali.md`,
  `controlli.md`, `schermata.md`; `ref/regole.md` con le regole di 3.12; `ref/ricette.md` con le ricette «come si scrive per
  Apple»; `ref/limiti.md` (cosa Android non può: un'altra finestra, sotto API 33). `SKILL.md` e `ref/mappa.md` aggiornati.
- `ref/swiftui-fluid.md`: la tabella di 3.13 completata con un esempio a fronte per riga.
- `ref/migrazione-liquid.md`: cosa cambia da solo, cosa conviene cambiare (da `actions` a `toolbar`, da `barTint` a niente,
  da vetro sul contenuto a contenuto senza vetro), cosa è deprecato. **Icone**: come un'app passa al set
  (`FluidIcons.X` al posto di `Icons.Rounded.X`, `FluidIcon` al posto di `Icon` per seguire taglia e inchiostro, il
  generatore di 3.14 sul proprio elenco per le icone che il set non ha); la migrazione app per app non è di questa tornata.
  **Cambi visibili senza toccare codice**, da annunciare: icone delle azioni più grandi e monocrome, barre rientrate di
  8 dp per lato, titolo agganciato che si tronca 16 dp prima (`CompactTitleInset` 84 dp), tab bar più alta di 2 dp con
  icone a inchiostro pieno ed etichette a 11 sp (chi ha scritto a mano 76 dp di margine resta corto di 2).
- `skill/fluid-engine/scripts/gen_api_catalog.py`, `check_docs.py`, `sync_docs.py`; `CHANGELOG.md` con le voci **BREAKING** (nessuna firma
  rotta; i cambi d'aspetto sì, compresi quelli di icone e misure, che valgono anche sotto Android 13);
  `LICENSES/Haze.md` e `LICENSES/MaterialSymbols.md`; versione con `tools/engine-release.ps1`. Versione **4.0.0**
  (sezione 2), perché l'aspetto di ogni app cambia anche se il codice compila.
- Pulizia: le sorgenti e i renderer senza più chiamanti (quelli di F1B), i prototipi della pagina «Misure» che non servono a
  F7, le sonde del banco.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F8.1 | Schede e regole | `ref/componenti/`, `ref/regole.md`, `ref/ricette.md`, `ref/limiti.md`, `SKILL.md`, `ref/mappa.md` | F7 | — | Opus |
| F8.2 | Tabella SwiftUI ↔ Fluid e note di migrazione | `ref/swiftui-fluid.md`, `ref/migrazione-liquid.md`, `ADOZIONE.md` | F7 | — | Sol |
| F8.3 | Catalogo, controlli della documentazione, changelog, licenze, versione: **ultimo** prima di S6, perché la pulizia può ancora togliere simboli e file | `ref/api/`, `docs/riferimento/`, `CHANGELOG.md`, `LICENSES/`, `ENGINE_VERSION` | F8.1, F8.2, F8.4, F8.5 | G | Haiku |
| F8.4 | Galleria: pagina «iOS in Android» che percorre tutto, giro in ogni combinazione | `sample/…/` **tranne** `sample/…/measure/` (che è di F8.5), `tools/qa/gallery-tour.sh` | F7 | G | Opus |
| F8.5 | Pulizia del codice morto e delle deprecazioni | `fp/FluidPhysicsRim.kt`, `fp/FluidPhysicsShadow.kt`, `fp/FluidPhysicsShaders.kt`, `sample/…/measure/`, `tools/glassbench/shaders/` | F7; non tocca i file di F8.4 e può girare insieme | G | Opus |
| F8.6 | **S6**: accettazione finale su tablet e telefono | `artifacts/liquid-glass/sessioni/S6.md`, `stato.md` | tutti | G, D | orchestratore + Opus |

**Risultati osservabili.** `check_docs.py` verde; il catalogo rigenerato; un'app di prova scritta solo con le API dichiarative
(una pagina con barra, ricerca, menu, foglio) che sta in una schermata di codice e non contiene un'animazione; il video
finale dal dispositivo.

**Come si verifica.** `gen_api_catalog.py --check`, `check_docs.py`; la galleria in ogni combinazione di tema, testo e
movimento ridotto senza crash; `compare` e tutti i test; lettura della tabella SwiftUI ↔ Fluid riga per riga contro R1 §4.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F8-a | chi non ha seguito il progetto scrive una pagina «come per Apple» con la sola scheda (provato con un agente a contesto fresco) | 8,5 |
| F8-b | la tabella SwiftUI ↔ Fluid è completa e ogni riga compila | 8,5 |
| F8-c | niente codice morto, niente documentazione che nomina simboli spariti | 8,5 |
| F8-d | la copertura dell'inventario è vera: ogni voce «fatta» si trova nella galleria | 9 |

**Rischi e ripieghi.** La pulizia toglie qualcosa che `Balanced` o `Lite` usano ancora: si toglie solo ciò che il test di
copertura dei chiamanti dà a zero su tutti e tre i livelli.

**Scelte di gusto.** Nessuna di resa. Da decidere con Alessio: il numero di versione, quale app migrare per prima.

### F9 · Documentazione estesa e verifica d'adozione

**Fase aggiunta l'11 novembre 2026 su richiesta di Alessio**, ultima del progetto: «espandere la documentazione
dell'engine e la skill dell'engine, in modo che non solo sia aggiornata e più che completa, ma che sia anche
utilizzabile per **valutare se l'engine è stato applicato correttamente**. La differenza fra una documentazione di base
e una documentazione ottima ed estensiva, che copre ogni aspetto, è ciò che può fare davvero la differenza.»
F8 porta schede, regole, migrazione e catalogo allo stato «aggiornato e corretto»; F9 li porta a «completo per chi non
c'era» e aggiunge ciò che F8 non ha: **la verifica**. Sta dopo F8 perché documenta e verifica l'engine com'è alla
consegna (dopo la pulizia), e non blocca la 4.0.0: ciò che F9 scopre di sbagliato nell'engine si corregge in una 4.0.x.

**Scopo.** Tre cose che oggi non esistono:
1. **Una documentazione che copre ogni aspetto**, scritta per due lettori: chi scrive un'app (una persona o un agente)
   e chi deve giudicare un'app già scritta. Per ogni componente e per ogni viaggio d'oro una scheda completa; per ogni
   regola il perché.
2. **Un metro di conformità**: ogni regola d'uso dell'engine diventa un'**asserzione verificabile**, con un
   identificativo stabile, una gravità, il modo di controllarla (una ricerca nel codice, un controllo automatico, uno
   scatto da guardare, una misura) e l'esempio giusto accanto a quello sbagliato.
3. **Gli strumenti per applicarlo**: uno script che legge il repo di un'app e produce un rapporto d'adozione, una
   procedura per la parte che si vede solo sul dispositivo, un modello di rapporto con un punteggio, e una skill che
   porta un agente a fare la verifica da solo, dall'inizio alla fine.

**Progetto.**

- *La scheda completa* (un formato solo, in `ref/componenti/`; quelle di F8 si estendono, non si riscrivono): a cosa
  serve e **quando non usarlo** (con l'alternativa); anatomia con un'immagine annotata; stati e viaggi (con il collage
  del banco); ogni parametro col valore di serie e l'effetto, e ciò che **non** va toccato; come si combina con i vicini
  (barre, tastiera, fogli, vetro su vetro); misure e margini; tema chiaro e scuro, contrasto, movimento ridotto,
  destra-sinistra, tablet; costo (nodi, layer, cosa lo fa salire); ripieghi sotto Android 13; errori tipici, ognuno con
  l'asserzione che lo cattura; esempio minimo e esempio realistico, che **compilano** (provati dal controllo dei
  documenti); il corrispondente SwiftUI.
- *Il catalogo visivo*: per ogni componente le immagini rese dal banco nei due temi e negli stati principali, e per ogni
  viaggio d'oro il collage denso e le curve: generate da script (`skill/…/scripts/gen_visual_catalog.py` sopra
  `tools/glassbench/`), così restano vere a ogni versione; `check_docs.py` fallisce se un'immagine citata manca o è più
  vecchia della scena che la genera.
- *I principi e le decisioni*: `ref/principi.md` (le regole di fondo: cosa è vetro e cosa no, chi è parte
  dell'interfaccia e chi della pagina, si trasforma ciò che resta e si sfoca ciò che cambia, un solo materiale, i viaggi
  d'oro) e `ref/decisioni.md` (ogni scelta di gusto e di progetto con la data e il motivo: le «Scelte di Alessio» di
  questo piano, le divergenze volute da Apple), perché chi arriva dopo non le rimetta in discussione per ignoranza.
- *Le ricette per tipo di schermata* (`ref/ricette/`): lista e dettaglio, chat, lettore multimediale, impostazioni,
  posta, galleria, modulo con tastiera, ricerca: ognuna una schermata intera, con le barre dichiarate, senza
  un'animazione scritta a mano, e con l'elenco delle asserzioni che deve passare.
- *Il metro* (`ref/conformita/`): una voce per asserzione, in un formato che uno script legge: `id` (per esempio
  `BAR-03`), area, enunciato in una frase, gravità (bloccante / maggiore / minore / consiglio), come si verifica
  (`codice`: l'espressione di ricerca o il controllo; `vista`: lo scatto e cosa guardare; `misura`: lo strumento e la
  soglia), giusto / sbagliato, la scheda che lo spiega, da quale versione vale. Nasce dalle regole di `ref/regole.md`
  (che resta la prosa) e dalle regole di R7 e delle schede; ogni regola di `regole.md` deve avere almeno un'asserzione,
  o la dichiarazione che non è verificabile e perché.
- *Lo script* (`skill/fluid-engine/scripts/audit_app.py <cartella dell'app>`), sola lettura: versione dell'engine e
  moduli usati; le asserzioni di tipo `codice` (icone Material dove ci vuole il set, `Icon` con la taglia scritta dentro
  un tasto di vetro, azioni come composable liberi dove c'è `toolbar`, barre, campi di ricerca, barre di selezione,
  avvisi e lettori **scritti a mano** dove l'engine ha il componente, vetro sul contenuto, tinte e ottiche a mano,
  animazioni scritte a mano su ciò che l'engine anima, margini e misure scritti a numero, API deprecate, `Classic`
  forzato senza motivo…); per ogni rilievo file, riga, asserzione, gravità e la correzione proposta; un riepilogo per
  area con un **punteggio** e l'elenco delle schermate da guardare sul dispositivo. Esce in Markdown e in JSON. Ha un
  selftest su due app di prova tenute nel repo (`skill/…/audit-fixtures/`): una conforme (zero rilievi) e una con le
  violazioni seminate apposta (le trova tutte, nessuna in più).
- *I controlli dove il compilatore può farli*: le asserzioni più nette diventano regole di lint dell'engine (se il
  modulo di lint c'è alla consegna, altrimenti restano nello script e la scelta si scrive in `decisioni.md`).
- *La procedura sul dispositivo* (`ref/conformita/verifica-sul-dispositivo.md`): quali schermate, in quali
  combinazioni (tema, testo grande, movimento ridotto, telefono e tablet), quali viaggi riprendere e con quale comando
  del rivelatore di scatti, cosa conta come rilievo; il **modello di rapporto** (`rapporto-adozione.md`): punteggio per
  area, rilievi ordinati per gravità, cosa fare per primo.
- *La skill*: `SKILL.md` e `ref/mappa.md` ristrutturati perché un agente carichi solo ciò che serve al compito
  (scrivere una schermata, migrare, **verificare un'app**, aggiungere un componente all'engine), con una via d'ingresso
  per ciascuno; la via «verificare un'app» porta dallo script alla procedura al rapporto. Glossario, risoluzione dei
  problemi e limiti completati.

**Pacchetti.**

| id | cosa | perimetro di scrittura | dipende da | G/D | modello |
|---|---|---|---|---|---|
| F9.1 | Formato della scheda completa, principi e decisioni; due schede campione (barre, campo di inserimento) portate al formato | `ref/principi.md`, `ref/decisioni.md`, `ref/componenti/_formato.md`, due schede | F8 | — | Opus |
| F9.2 | Tutte le schede al formato; catalogo visivo generato | `ref/componenti/`, `ref/moduli/`, `skill/…/scripts/gen_visual_catalog.py`, `check_docs.py` | F9.1 | — | Sonnet (più agenti, una famiglia ciascuno) |
| F9.3 | Ricette per tipo di schermata, che compilano | `ref/ricette/`, un modulo di esempi compilato dalla galleria | F9.1 | G | Sonnet |
| F9.4 | Il metro di conformità: asserzioni da regole, R7 e schede | `ref/conformita/`, `ref/regole.md` (i rimandi) | F9.1, F9.2 | — | Opus |
| F9.5 | `audit_app.py`, le due app di prova, selftest; regole di lint dove conviene | `skill/…/scripts/audit_app.py`, `skill/…/audit-fixtures/`, modulo di lint | F9.4 | G | Opus |
| F9.6 | Procedura sul dispositivo, modello di rapporto, skill ristrutturata con le quattro vie | `ref/conformita/`, `SKILL.md`, `ref/mappa.md`, glossario, problemi, limiti | F9.4, F9.5 | — | Sonnet |
| F9.7 | **La prova**: tre agenti a contesto fresco e di modelli diversi, con la sola skill | `artifacts/liquid-glass/f9/` | tutti | — | orchestratore + Opus, Sonnet, Sol |

**La prova (F9.7), che è anche il criterio di chiusura.** Con la **sola skill** e nessun'altra conoscenza del progetto:
(1) un agente scrive una schermata nuova da una descrizione a parole, e `audit_app.py` non trova rilievi; (2) un agente
verifica l'app di prova con le violazioni seminate e le trova (quante su quante, e quanti falsi allarmi); (3) due agenti
di modelli diversi verificano **una stessa app vera di Alessio**, in sola lettura, e i due rapporti concordano
(stesso ordine delle aree, stessi rilievi bloccanti e maggiori): dove non concordano, l'asserzione è ambigua e si
riscrive. Il rapporto d'adozione di quell'app è il primo prodotto utile della fase: dice ad Alessio cosa migrare.

**Sottocategorie specifiche.**

| id | sottocategoria | minimo |
|---|---|---|
| F9-a | copertura: ogni componente pubblico, ogni viaggio d'oro e ogni regola ha la sua scheda completa o la sua asserzione (controllato da script contro il catalogo delle API) | 9 |
| F9-b | verità: ogni esempio compila, ogni immagine è generata, ogni numero ha una fonte nel codice (controllato da `check_docs.py`) | 9 |
| F9-c | il metro trova le violazioni seminate (tutte le bloccanti e le maggiori) con pochi falsi allarmi | 9 |
| F9-d | due verifiche indipendenti della stessa app concordano | 8,5 |
| F9-e | un agente a contesto fresco scrive una schermata conforme con la sola skill, senza domande | 8,5 |
| F9-f | la skill si carica per parti: per un compito non si legge più di ciò che serve (misurato in dimensione letta) | 8 |

**Rischi e ripieghi.** Una documentazione così grande invecchia: per questo immagini, esempi e conteggi sono generati o
controllati da script, e ciò che non si può controllare si scrive poco. Le asserzioni di tipo `codice` danno falsi
allarmi su codice legittimo: ogni asserzione ha un modo dichiarato per essere messa a tacere in un punto, con il
motivo, e lo script lo conta. Il punteggio diventa un fine: il rapporto mette prima i rilievi e poi il numero.

**Regola valida da subito, per tutte le fasi prima.** Ogni regola d'uso nuova che nasce in una fase si scrive in
`ref/regole.md` già in forma verificabile (cosa si controlla e come), così F9.4 la trova pronta invece di doverla
ricostruire dal codice.

**Scelte di Alessio.** Quale app verificare per prima in F9.7; se il rapporto d'adozione deve uscire anche in forma di
pagina da consultare; se le regole di lint devono bloccare la build delle app o solo avvisare.

---

## 7. Copertura dell'inventario

La tabella voce per voce sta in [copertura-inventario.md](copertura-inventario.md): una riga per ogni voce numerata di R1
con la fase e il pacchetto che la realizza, oppure «c'è già» con il riferimento all'audit, oppure «non si fa» con il motivo.
Le voci numerate nella tabella riassuntiva di R1 sono **94**, non 95 (il conto di 95 comprende la riga senza numero
«Notifiche, Centro di controllo» della famiglia 3.15, che è in tabella anche lei). Riassunto per famiglia:

| famiglia | voci | si fanno | c'è già (con ritocco di materiale) | non si fanno | dove |
|---|---|---|---|---|---|
| M · materiale | 12 | 12 (M12 al minimo: il vetro recede solo in multi-finestra) | — | — | F1A, F1B, F2, F3.3, F4B.4, F6.5, F6.7 |
| C · contenitori e trasformazioni | 6 | 6 | — | — | F3, F4A |
| B · barre | 11 | 10 | 1 (B7 titolo) | — | F4A, F1A.11 e F2.3 (B5: icone del set, monocrome) |
| T · tab bar | 7 | 3 | 4 | — | F1B.4 (materiale e misure), F4B.3, F4B.4 |
| R · ricerca | 5 | 5 | — | — | F4B.2 |
| N · menu | 7 | 4 | 2 (N5, N6) | 1 (N7 menu di modifica del testo: è della piattaforma) | F5A |
| X · menu contestuale | 4 | 3 | 1 (X4 regole) | — | F5A.4 |
| P · fogli, avvisi, popover | 7 | 7 | — | — | F5B |
| K · controlli | 7 | 5 | 2 (K2 forma e taglie, K7 campi) | — | F1A.11, F6.3, F6.4, F6.6 |
| L · liste e contenuto | 3 | 1 | 2 | — | F6.6 |
| E · bordo dello scorrimento | 4 | 4 (con l'aspetto di iOS 26, per decisione) | — | — | F2.4, F2.5, F4B.4 |
| G · geometria | 3 | 3 | — | — | F3.5 |
| H · tocco e movimento | 6 | 4 | 2 (H5 molle come token, H6 aptica) | — | F6 |
| V · navigazione | 6 | 4 (V1 in parte c'è: si completa l'interruzione del push) | 2 (V2, V6) | — | F4A.3, F4A.4, F4A.6, F5B.3 |
| O · altro | 6 | 2 (O6, il player: preset video dei visori, dal 21 novembre) | — | 4 (tastiera, lente del testo, schermata di blocco, icone: di sistema o fuori dall'engine; ciò che insegnano è entrato altrove) | F5B.2, F6C.3 |

In tutto **73** voci si fanno (O6 è passata a «si fa» con F6C, il 21 novembre), **16** ci sono già, **5** non si fanno (più la riga senza numero). Nessuna voce di priorità
alta è «non si fa». Le voci toccate da R5 portano nella tabella i suoi valori, oppure «a occhio» dove R5 non misura; in
fondo alla tabella stanno le voci di iOS 27 che R1 non aveva, e ciò che R6 aggiunge su icone e taglie.

**Le correzioni di R5 a R1**, già applicate qui e nella copertura:

- **V5**: il modificatore si chiama `toolbarMinimizationBehavior(_:for:)`; `toolbarMinimizeBehavior` era il nome della
  prima beta. La priorità non è più bassa: di serie accade in ogni pagina con la ricerca in posizione principale.
- **P4, P5**: avvisi e dialoghi «legati a un elemento» sono legati a un **dato** (`item:`), non a un elemento visivo:
  nessun cambio d'aspetto né di ancoraggio.
- **M11**: il cursore dell'utente sta in Impostazioni › Aspetto › Liquid Glass, non in Schermo (fonti secondarie).
- **E1**: «in basso sfuma senza sfocare» vale per iOS 26; per iOS 27 non c'è conferma.

## 8. Rischi

In ordine di quanto possono cambiare il piano.

| # | rischio | cosa lo fa scattare | quando si scopre | ripiego |
|---|---|---|---|---|
| 1 | **Il costo dei gesti**: ogni uniform del corpo rifà la sfocatura | misura (c): un cambio di soli uniform fuori dal fotogramma su capsula o pannello | S1 | corpo a due layer (3.5); se non basta, flessione e comparsa ridotte sui grandi |
| 2 | **Fluid-physics a `Full` non è mai stato visto**: difetti e costo ignoti | viaggi a `Full` con artefatti o fuori dal fotogramma | S1 | 3.8: anello solo per le sagome libere, viaggi a lastre con deformazione; i difetti del disegno muoiono in F1B |
| 3 | **Il banco inganna in positivo**: bande, P3, `half` a 16 bit, fili da 2 px | resa approvata sul PC che sul pannello ha bande o colori diversi | S2 | sgranatura minima nel velo; filo con `aa` proprio; la fase si riapre per un giro |
| 4 | **Il passaggio riposo↔palco si vede** | uno scalino nei primi o negli ultimi cinque fotogrammi di un viaggio | F3 (banco), S3 | palco permanente per i contenitori sottili |
| 5 | **Il bordo dello scorrimento su 2560 px** | misura (e) fuori dal fotogramma in un lancio | S1, poi S3 | tre sfocature native incrociate; rampa più corta |
| 6 | **Lo sfarfallio dell'adattività** | giro che oscilla su contenuto misto o a scacchi | S3 | giro solo a contenuto fermo; i grandi non girano comunque |
| 7 | **La goccia sul banco**: è a passo fisso, quindi sul PC dovrebbe essere riproducibile, ma nessuno l'ha ancora provato | in F0-a il collage del banco e la registrazione divergono oltre un fotogramma | F0 | se diverge, la goccia si giudica solo in sessione e B2 dei menu è provvisorio fino a S4; se coincide, il banco vale anche per lei |
| 8 | **La piega di luce sui ponti** | cresta visibile sull'asse del ponte con l'ombreggiatura del corpo | F1B (banco) | profilo dello spessore più dolce sui ponti; luce attenuata con `h` |
| 9 | **Dodici programmi da compilare** | scatto alla prima comparsa di un elemento | S1 (g) | riscaldamento all'avvio; varianti 4 e 8 fuse |
| 10 | **Regressioni nei componenti di oggi** (120 file di test in `engine-ui`, 53 nel `sample`, nessuno guarda l'aspetto) | un componente cambia aspetto senza che un test lo dica | ogni fase | `golden/classic/` (parità ottica sul PC) e `golden/liquid/`; selezione del percorso sotto test a ogni livello di API; conta dei nodi; `Classic` verbatim; livello simulato in S2 |
| 11 | **Driver che rifiuta una variante** (Adreno 740 contro 830, dispositivi delle app) | la sonda fallisce | S1, S5, poi sul campo | `Classic` per il processo, visibile in diagnostica e nei test |
| 12 | **R5 misura una beta, e non misura tutto**. I video sono di giugno 2026 (prima beta) e Apple ha già ritoccato l'estremo trasparente del cursore nella beta 5. Non sono misurati: tema scuro (un fermo immagine), ombra sopra il testo, raggio di sfocatura, menu e pannelli, riflessi su un tondo, soglia del giro, bordo in basso | la 27.0 definitiva si scosta dai numeri; i critici non hanno un numero per B1 in quelle voci | F1A (la più toccata: filo, velo, ombra e smerigliatura sono tutti di R5), poi F2, F4A, F4B | le voci non misurate sono dichiarate «a occhio» una per una nelle tabelle dei bersagli e si decidono con confronti in chat; i numeri stanno nei file di profilo, quindi un ritocco dopo un confronto con un dispositivo vero è di taratura, non di architettura |
| 13 | **Né R4 né R5 misurano ciò che decide il carattere** (forza della lente, raggio di sfocatura, molle, tema scuro; le misure in punti le dà R6 solo per tasti, icone, margini e tab bar) | i critici non hanno un numero su cui votare B1/B2 | F1A, F5A, F6 | quelle grandezze sono scelte di gusto dichiarate: decide Alessio sulle tavole, e la scelta scritta è il bersaglio |
| 14 | **Il contenuto deformato dalla lente** costa o si legge male | voci del menu che sfarfallano o fotogrammi lunghi | F5A (banco), S4 | deformazione solo nel primo tratto; poi sola sfocatura |
| 15 | **La tab bar vendored** (3399 righe) | la sostituzione di `gooey` rompe la piega | F4B.3 | `gooey` resta dietro un interruttore; decide Alessio sui due collage |
| 16 | **Gradle e RAM**: due posti condivisi, PC spesso saturo; le tracce chiedono Gradle | pacchetti in coda, build oltre i 30 minuti | sempre | un pacchetto «G» alla volta; lavoro sul banco senza Gradle; tracce prodotte in un giro solo per fase |
| 17 | **Le dimensioni**: dodici fasi, ognuna con tre critici e fino a tre giri | una fase che non chiude al terzo giro | ogni fase | si chiede ad Alessio (regola della sezione 5); F4B.4 e F6.5 sono i primi candidati a slittare senza bloccare il resto |
| 18 | **Licenze**: codice Haze e tracciati Material Symbols (Apache-2.0) in un engine GPL-3.0; numeri di LibrePods (GPL-3.0) cambiati | — | F0.8, F2.4, F6.1 | compatibile in questo verso; intestazione, avviso delle modifiche, `LICENSES/Haze.md`, `LICENSES/MaterialSymbols.md` con il commit di origine; niente dell'engine torna a una libreria Apache |
| 19 | **Compose 1.13** ha la sfocatura progressiva di piattaforma, ma in alfa e solo sul contenuto proprio | tentazione di dipenderne | — | il piano non dipende da un cambio di BOM (oggi 2026.03.00) |
| 20 | **L'angolo continuo nel campo**: il raccordo a superellisse approssima la curva dell'engine entro lo 0,5% del raggio (prova numerica, non sul pannello) | mezzo pixel di scarto visibile sui raggi grandi, o una mezzaluna fra filo e clip | F1A (banco a 6×), S2 | quelle superfici passano all'anello a riposo (3.7); al limite il filo dei grandi sul path esatto |
| 21 | **La sonda non si sveglia**: una sorgente che cambia senza ri-registrare e senza muoversi | lato e inchiostro restano quelli di prima sotto un vetro fermo | F2.1 (test dello schedulatore), S3 (prova «bianco → nero») | cadenza fissa e bassa per le sorgenti che non sono registrazioni; il ritardo massimo del giro è quella cadenza |
| 22 | **La luce si ridisegna a ogni fotogramma**: è un rettangolo pieno che valuta il campo per pixel, dove oggi l'anello è una registrazione | durante uno scorrimento la luce di molte lastre pesa più dell'anello di oggi | S1 (b), S2 | leva 1 di F7 (luce a riposo registrata una volta); uscita anticipata fuori dalla fascia del bordo, che c'è dal primo giorno |
| 23 | **`w` è una dissolvenza**, non una sfocatura intermedia | testo doppio per qualche fotogramma in comparsa e negli ultimi 100–150 ms di un viaggio | F3.3 (banco a 6×), S3 | curva di `w` più ripida; raggio che scende insieme a `w` solo in quel tratto |
| 24 | **Il palco sopra un contenuto che si muove**: la cattura tenuta si rinfresca ogni 110 ms | rifrazione a scatti durante un viaggio sopra una lista che scorre | S3 | ricattura a ogni fotogramma solo durante lo scorrimento |
| 25 | **Materiale di iOS 27 sopra il bordo dello scorrimento di iOS 26**: una coppia che Apple non ha mai mostrato | il filo scuro dei tasti sopra il contenuto dissolto pesa o stona | F2 (banco), S3 | variante con il filo attenuato dal velo locale; decide Alessio sulla tavola |
| 26 | **Icone e misure cambiano in ogni app**, anche sotto Android 13: icone più grandi e monocrome, barre rientrate, tab bar più alta. E finché un'app non migra, nella stessa barra convivono icone del set (peso 500) e icone sue (peso 400, piene) | un'app che aggiorna l'engine si ritrova titoli troncati prima, o due pesi d'icona affiancati | S2, poi nelle app | CHANGELOG e note di migrazione (F8); il set copre le icone che le app usano davvero (censimento di F0.8); l'etichetta della tab bar può tornare a 12 sp con una riga |
| 27 | **Il generatore delle icone dipende da un repo esterno** | il formato delle sorgenti di Material Symbols cambia, o un nome dell'elenco non esiste a peso 500 | F0.8, e a ogni rigenerazione | commit di origine fissato nello script; i file generati stanno nel repo e la build non tocca mai la rete; un nome mancante ferma il generatore con l'elenco di quelli mancanti |

## 9. Scostamenti dallo scheletro

**Divisioni e spostamenti.**

- **F1 divisa in F1A e F1B.** Lo scheletro metteva in una fase campo, corpo, luce, ombra, la migrazione di cinque ricette e
  la compatibilità: troppo per un giro di review, e le scelte di gusto sul materiale devono arrivare *prima* che lo si porti
  su tutto. F1A si chiude sul materiale a riposo, F1B sul motore unico e su S2.
- **F4 divisa in F4A e F4B, F5 in F5A e F5B.** Stesso motivo: barre in alto e fra pagine sono un lavoro, capsula, ricerca e
  tab bar un altro (file diversi, una libreria vendored); menu e contestuale sono i due esempi di Alessio e meritano un giro
  loro.
- **Geometria da F6 a F3** (pacchetto F3.5): le forme concentriche e le misure servono alle barre di F4 e ai fogli di F5B, ed
  è logica pura che può partire presto.
- **«Icone che si sfocano e si incrociano»** resta in F3 ma come pacchetto a sé (F3.4): è contenuto, non campo.
- **F0 non «corregge `flat`»**: è già corretto. F0 parte dal livello `Full` vero, lo registra, e costruisce il controllo
  permanente. Resta la correzione di `radiusAt`.
- **Icone e taglie (R6) prima di dove R6 e l'orchestratore le indicavano.** L'indicazione era: numeri in `FluidMetrics`
  (F3.5), un pacchetto prima di F4A per componente e set, la tab bar in F4B.3, `iconSize` in F6.4. Il piano mette il set e
  il generatore in **F0.8** (le tavole di F1A.5 si rendono con le icone vere), componente, adozione, taglie e margini dei
  tasti in **F1A.11**, le misure della tab bar in **F1B.4**: tutto prima di S2. Motivo: S2 è la prima volta in cui Alessio
  giudica il materiale sul dispositivo, e R6 ha misurato che l'impressione «sottile e piccolo» viene proprio da taglia,
  colore e margini delle icone; lasciarle com'erano fino a F4 avrebbe sporcato S2 e S3. Restano dove indicato: il passo
  nel gruppo e i 12 dp fra gruppi (F3.5 per i numeri, F4A.2 per l'uso), l'inchiostro adattivo (F2.3), l'icona dei menu
  (F5A.2, nel pacchetto che ha già quei file), `iconSize` e la taglia d'ambiente (F6.4). Il pacchetto «F4A.0» che una
  versione intermedia di questo piano nominava non esiste più.
- **V1 non è «c'è già»**: l'host delle pagine c'è, ma l'interruzione di un push salta. Nasce F4A.6.
- **Il tipo della ricerca nasce in F4A**, il comportamento in F4B: una fase non può compilare contro un tipo della
  successiva.
- **F7.1 prima di S5**: gli scenari di misura servono alla sessione che fissa i bilanci.

**Precisazioni di architettura rispetto allo scheletro.**

- «Le ricette diventano una, un modo di disegnare il bordo invece di cinque, un'ombra invece di tre»: vero per il modello
  `Liquid`. Il codice di oggi **resta** come modello `Classic`, perché la decisione «sotto Android 13 il vetro di oggi,
  intatto» lo impone e perché serve da ripiego per i driver e per l'orologio. Nel codice i modi restano più d'uno; a schermo,
  su Android 13+, uno.
- «La sagoma la ritaglia lo shader, non il layer, esteso a tutte le lastre»: lo shader calcola sempre la maschera, ma il
  clip hardware **resta acceso** dove la lastra non sporge mai (card, pannelli, fogli), perché è lui a ritagliare il
  contenuto figlio e costa zero (invariante 18). Si spegne solo sulle lastre che cedono o viaggiano.
- «Strato della luce: non dipende dallo sfondo, quindi si anima senza rifare la sfocatura»: vero a riposo. In viaggio la
  luce si calcola dentro il corpo, per non valutare il campo due volte.
- «Varianti dello shader a 1, 2, 4, 8 pezzi»: confermate, più un nucleo **ad anello** per la goccia e le sagome libere
  (3.8).
- «Una cattura per contenitore o per elemento»: né l'una né l'altra. Una per **campo** a riposo, un **palco** per
  trasformazione (3.7).
- **Sessioni**: lo scheletro dice che ogni fase grafica si chiude davvero solo sul tablet, e insieme «poche sessioni». Con sei
  sessioni per dodici fasi le fasi si chiudono «con riserva di dispositivo» e la riserva si scioglie alla sessione
  successiva (4.5).
- **Banco del movimento**: in più dello scheletro, `curve` dà un controllo numerico di B2 e `first` i primi cinque
  fotogrammi; e si dichiara che la goccia va convalidata in F0 contro una registrazione prima di fidarsi del banco.
- **Inventario**: le voci numerate di R1 sono 94.

**Proposte di modifica alle sezioni 1, 2 e 5.** Decise dall'orchestratore il 2026-11-10: **applicate** la 1, la
2, la 3, la 4, la 5 e la 8 (sezioni 2 e 5 aggiornate; in più: versione di arrivo 4.0.0, immagini di riferimento
tracciate, menu di modifica del testo fuori). La 6 (icone delle azioni monocrome) è **decisa** da Alessio il
2026-11-10, insieme al set di icone e alle taglie (sezione 2). **Restano scelte di Alessio**, da portargli come
confronti: la 7 (riconferma di goccia e rimbalzo dopo i collage di S1) e la 9 (crescita del tasto premuto, in F6).

1. Sezione 5, B1 e B2: aggiungere «e di R5 dove vale iOS 27», ora che la versione di riferimento è decisa.
2. Sezione 5: aggiungere lo stato «chiusa con riserva di dispositivo» e dire che un difetto trovato in sessione riapre la
   fase per un giro che non conta nei tre.
3. Sezione 5, B2: scrivere che dove R4 dà fiducia **bassa** o «a occhio» (molle, lente, scale dei controlli) il bersaglio è
   la scelta di gusto registrata, così i critici non votano contro un numero che non esiste.
4. Sezione 5, E2: nominare le immagini di riferimento del banco fra i test.
5. Sezione 2, «sotto resta il vetro di oggi, intatto»: dire esplicitamente che sotto Android 13 resta anche la **fascia in
   alto** (il bordo dello scorrimento nuovo chiede AGSL).
6. Sezione 2, tinta: la conseguenza è che le icone delle azioni, oggi del colore d'accento, diventano monocrome. È un cambio
   visibile in ogni app e vale una conferma esplicita.
7. Sezione 2, «goccia e rimbalzo come Apple»: la decisione è stata presa guardando il livello `Balanced`. Proposta:
   riconfermarla dopo i collage di S1.
8. Sezione 2: aggiungere che `engine-wear` resta sul modello `Classic` in questa tornata.
9. Sezione 2: la crescita del tasto premuto passa da ×1,5 (numeri di LibrePods) a ×1,2 (misura di R4) solo se Alessio lo
   sceglie sul confronto.

### Correzioni dopo il giro 0

Un giro solo, il 2026-11-10, dopo i tre critici (nessun Bloccante, sette Maggiori confermati), R5, R6 e le decisioni di
Alessio. «A», «B», «C» sono i critici (grafica, generalista, funzionale); il numero è quello del loro rilievo.

**Decisioni e ricerche arrivate dopo il giro 0.**

| cosa | cosa è cambiato | dove |
|---|---|---|
| bordo dello scorrimento con l'aspetto di iOS 26 | eccezione esplicita a «iOS 27 dove differisce»; la fascia uniforme di iOS 27 non si fa; `Automatic` e `Hard` sono quelli di iOS 26 | sezione 2, 3.10, 3.13, F2 (bersagli, rischi, scelte), copertura E1 ed E2 |
| materiale di iOS 27 | bersagli di R5; R4 dove R5 dichiara invariato e per il moto; «a occhio» voce per voce dove nessuno misura (tema scuro, ombra sul testo, raggio di sfocatura, lente, menu e pannelli, soglia del giro, bordo in basso, scheda prominente scelta) | sezione 2, 3.1, 3.4, 3.6, F1A (tabella dei bersagli), F2, F4A, F4B, F5A, F5B, F6 |
| icone monocrome, set al tratto a peso 500, taglie di R6 | 3.14 nuova; `FluidIcons` con il suo generatore, `FluidIcon`, `LocalFluidIconSize`, `FluidMetrics`; nessun ingrossamento automatico | sezione 2, 3.2, 3.13, 3.14, F0.8, F1A.11, F1B.4, F3.5, F4A.2, F5A.2, F6.4, F8, rischi 26 e 27 |
| luce dal movimento spenta di serie | `LocalFluidGlassMotionLight`, riga facoltativa nelle impostazioni d'aspetto, sensore registrato solo se accesa | sezione 2, 3.13, F6.5 |
| R5: ogni «bersaglio da R5» sostituito | valori e fiducia di R5 al posto del segnaposto; le correzioni di R5 a R1 riportate | 3.13, F1A, F2, F4A, F4B, F5B, sezione 7, rischio 12, copertura |

**I sette Maggiori.**

| rilievo | cosa è cambiato | dove |
|---|---|---|
| C1 (A1): i bersagli di F1A erano di iOS 26 | tabella dei bersagli riscritta su R5; tavole di gusto con le varianti «iOS 27 / iOS 26 / oggi»; F1A-b riscritta senza la forma del bordo di iOS 26; F1A nel rischio 12 | F1A, 4.6, sezione 8 |
| C2 (B R1): V1 non è «c'è già» | V1 «si fa, in parte c'è»; pacchetto F4A.6 che conserva posizione e velocità da push a gesto o pop; `FluidPageInterruptTest` scritto prima della correzione; voce di S4; sottocategoria F4A-f | F4A, 4.4, 4.5, sezione 7, copertura V1 |
| C3 (B R2, C9): la sonda non può dipendere dalla ricattura | nodo a sé, svegliato dalla revisione della sorgente (contatore su `LayerBackdrop`), dallo spostamento relativo e da una cadenza bassa; nessuna cattura in più; lato asincrono descritto; test dello schedulatore e prova «bianco → nero» a taglia e coordinate fisse | 3.9, F2 (progetto, F2.1, verifica), 4.4, S3, rischio 21 |
| C4 (B R3): ricerca fra F4A e F4B | tipo e contratto in F4A.1; parametro, scope e posa del campo di oggi in F4A.2 attraverso `FluidToolbarSearchSlot`; comportamento in F4B.2, che scrive solo quel file e il campo | 3.2, 3.13, F4A, F4B |
| C5 (B R4, A8, C4): `golden/classic` non prova il ripiego | separate la parità ottica di `Classic` sul PC e la verifica del percorso Android; `GlassModelSelectionTest` (JVM) e `GlassPathSelectionTest` (Robolectric, SDK 26, 31, 32, 35, `Classic` forzato, sonda fallita); livello simulato sul tablet in S2; la piattaforma vera sotto Android 13 dichiarata NV | 4.2, 4.4, 4.5, F1A.7, F1A.9, F1A-e |
| C6 (C1): il campo non conosce l'angolo continuo | raccordo `pieceSmooth` nel nucleo: superellisse adattata alla curva dell'engine (scarto ≤0,5% del raggio contro l'1,25% del cerchio nominale, prova in `artifacts/liquid-glass/bench/piano/angolo_continuo.py`), a riposo e in viaggio; regola forma → piano per i tre casi (una forma generica resta `Classic`); scena del banco e `ContinuousCornerFieldTest` | 3.2, 3.4, 3.7, F1A.1, 4.2, 4.4, rischio 20 |
| C7 (C2): il prototipo di S1 copiava una sonda a due ingressi | due sonde nuove a un ingresso (`sonda-via-a`, `sonda-luce`) montate come la catena della via A, a un layer e a due; scritto cosa del cancello C1 resta da misurare dopo S1 | F0 (progetto, F0.6, cancello C1) |

**I minori e i cosmetici accolti.**

| rilievo | cosa è cambiato | dove |
|---|---|---|
| A2: tavole e F1A-a su un grigio che non è la pagina | sei fondi: le due pagine vere (`#F2F2F7`, `#0D0D0F`), bianco e nero puri, testo, foto; F1A-a giudicata lì | 4.2, 4.6, F1A |
| A3, C4: numeri della scena ricopiati a mano | le scene del materiale nuovo escono dalla ricetta (`GlassSceneExportTest`); regola in 6.0 | 4.2, 6.0, F1A.5 |
| A4: smerigliatura misurata solo come contrasto | `measure` dà anche la nitidezza; a riposo `Regular` ha `w = 0`; «`w` è una dissolvenza» scritto con il suo rischio | 3.6, 4.2, F1A, F3, rischio 23 |
| A5: sei cose viste nei frame senza bersaglio | una riga ciascuna: capsula con i quattro lati accesi e gradiente diagonale (F1A, variante iOS 26 e «a occhio»), tasto tinto (F2), vetro che schiarisce nel cambio di contesto (F3), punto di luce sulla goccia (F5A), icona che si sfoca e cresce (F6) | F1A, F2, F3, F5A, F6 |
| A6: chiusura del menu a 200 ms contro una preferenza registrata (`ui/fluid/FluidMotion.kt:221`) | non è più uno scarto da chiudere: è una scelta di gusto di F5A, e fino alla scelta resta com'è | F5A |
| A7: ombra e filo fra riposo e viaggio | stessi profili di caduta nei due modi, scene di parità, doppio antialias del filo con il clip acceso in S1 (i) e S2 | 3.5, F1B, 4.5 |
| A9: ciò che vedono i critici | ritagli a 6× obbligatori; `last` accanto a `first`; tracce con interruzione; `pair` dai fotogrammi del video allineati su `t0` | 4.2, 4.3, F0.4, F1B, F3, F5A |
| A10: tre buchi di perimetro | blocchi vuoti di luce e ombra creati da F1A.1; `GlassBodyShader.kt` intero a F1B.1; un file di profilo ciascuno a F1B.3, F1B.4, F1B.5; dichiarato che le tracce «di oggi» di F0.5 sono una seconda descrizione, convalidata da F0-a | F1A, F1B, 4.3 |
| A11: ombra «più forte sul testo» dalla varianza di una miniatura | prova sul banco prima del codice (`probe_stats.py`), con ripiego scritto | F2 |
| A12: cosmetici | icone monocrome decise (non più «prima di F1A» contro «in F2»); la goccia non è più data per non convalidabile prima di F0; «+21…+53» al posto di «+40…+55»; riga per il tema scuro fra le scelte di F1A | sezione 9, rischio 7, F1A |
| A, rischi teorici | tavola finale «tutto insieme» in F1A; immagini di riferimento senza fotografie esterne al repo; `w` e palco fra i rischi | F1A, 4.2, rischi 23 e 24 |
| B R5: `FluidContextAction` con campi nuovi prima di `onClick` | costruttore secondario con la firma a sette parametri di oggi; il caso posizionale in `GlassCompatSignaturesTest`; detto cosa cambia della data class | 3.11, 3.13, F5A.3 |
| B R6: T7 senza un risultato esplicito | tab bar in alto sul tablet, tasto, conversione in barra laterale e ritorno come pacchetto, risultato e voce di S4; dichiarata la divergenza sulla barra laterale di iOS 27 | 3.13, F4B.4, 4.5, copertura T7 |
| B R7: manca la baseline 3.1.2 dell'S25 | APK di riferimento identificati e conservati in F0; in S5 prima la 3.1.2 e poi la build nuova; tre colonne distinte in F7 | F0, 4.5, F6.9, F7 |
| B R8: perimetri di F8 | F8.4 esclude `measure/`; F8.3 per ultimo, dopo F8.4 e F8.5 | F8 |
| B, P7: sei sessioni | scritte come programma iniziale | 6.0 |
| C3: tre test guardiani senza aggancio | tabella «dove gira e con quale aggancio»: contatori e verdetti pubblici in sola lettura (`FluidGlassDiagnostics`), `glassDrawInputs` come punto di osservazione della parità | 3.2, 4.4, F1A.7 |
| C5: la lente del contenuto senza proprietario sul banco | effetto a shader sul layer del contenuto nello schema delle tracce e nel banco da F0.3 e F0.4 | 4.2, 4.3, F5A |
| C6: la luce entrava nel materiale esportato | parametro `onDrawLight`, disegnato fuori dall'export | 3.3, 3.12, F1A.6 |
| C7: il colore dell'ombra non è una proprietà del layer | maschere in sola alfa, colore dal filtro del layer | 3.1, 3.5, F1A.4 |
| C8: una sagoma libera ferma non ha una variante di luce | `Poly` a riposo tiene la luce in corpo; tredicesimo programma solo se serve | 3.4, F1B |
| C10: `intensity`, `edge`, `falloff` nel ramo `Liquid` | tabella di traduzione; `FadeDown` resta `Classic` fino a F2.5 | 3.3, 3.11, F1A |
| C11: quattro incoerenze | F2-d riscritta e l'adattamento uniforme passato a F3-g; F3.3 dipende anche da F3.1; F2.4 marcato G; F7.1 prima di S5 | F2, F3, F7, 6.0 |
| C12: imprecisioni | la sonda di salute ha già due verdetti; versioni esatte in `requirements.txt` da F0.3 | F0, 4.2 |
| C, rischi teorici | la preferenza dell'utente ha una riga nelle impostazioni d'aspetto e il valore lo conserva l'app; tipi di configurazione `@Immutable`; ordine dei modificatori del vetro contrattato; costo della luce fra i rischi | 3.2, F2, F3.2, rischio 22 |
| C, P7: nessun totale in un punto solo | 83 pacchetti, 73 con Gradle, 6 sessioni | 6.0 |

**Non accolti, o accolti in altro modo.**

| rilievo | perché |
|---|---|
| A1, ultima proposta: portare ad Alessio la scelta fra bordo morbido e fascia uniforme prima di F2.4 | superata: Alessio ha già scelto il bordo di iOS 26 |
| C8, alternativa: un tredicesimo programma `GlassLightRing` per le sagome libere ferme | scelta l'altra strada (luce in corpo): le sagome libere ferme sono rare e un programma in più pesa su sonda di salute e riscaldamento; resta come ripiego scritto |
| C12 (c): chiedere delle icone monocrome «in F2» invece che «prima di F1A» | superato dalla decisione; e le icone arrivano anzi prima (F1A.11), per il motivo scritto negli scostamenti |
| A, rischio teorico: lo Skia del banco (m144) è più nuovo di quello di Android 13 | nessun cambio al banco: non esiste una ruota di `skia-python` allineata a un Android preciso. Lo ferma il test strumentato degli shader, a ogni sessione, e il lint delle sorgenti |
| A, rischio teorico: i critici non guardano i video | resta così: vedono collage densi, `first`, `last` e le curve. Uno scatto fra due fotogrammi a 29,97 fps passa fino alla sessione: è il senso della riserva di dispositivo |
| C, rischio teorico: sul tablet con `wm size` densità e gamut restano quelli del tablet | nessun cambio: è dichiarato in 4.5, e S5 sull'S25 è la prima verifica a densità di telefono |
| R6: pacchetto F4A.0 e tab bar in F4B.3 | accolto il contenuto, non il posto: vedi «Icone e taglie» negli scostamenti |
| R6: ingrossamento automatico degli `ImageVector` delle app | escluso da Alessio («solo B»): l'engine dà un set e un generatore, non ritocca le icone altrui |
