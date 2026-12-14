<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/map.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-map

**La mappa e i luoghi** (4.0, F8.26, `mappa-e-luoghi`): `Map` di MapKit per SwiftUI con i comandi di Mappe di iOS 26.
La mappa con i **comandi di vetro** (livelli, posizione, bussola), i **segnaposto anche a grappolo**, il **foglio a più
altezze** sopra la mappa con la **scheda del luogo** (Indicazioni, Condividi, Copia coordinate), e la **cartolina**: una
mappa piccola e ferma per una riga o per il pannello info di un visore (`FluidViewerLocation`), che toccata si apre.
Pacchetto `dev.antigravity.fluidengine.map`.

È un **modulo opt-in** su `engine-ui` con **una sola libreria**, MapLibre Native per Android (BSD-2-Clause), e le mappe
di **OpenStreetMap** (dati ODbL, con l'attribuzione obbligatoria, che la mappa disegna sempre) servite di serie da
**OpenFreeMap**: niente chiave, niente account. Niente Google Maps, che non è libero. La proiezione, i grappoli, i comandi,
il foglio e la cartolina sono **codice dell'engine**; la mappa vera è una superficie dietro un'interfaccia
(`FluidMapEngine`), e nelle prove sul computer la disegna il **disegno** dell'engine (`FluidSketchMapEngine`).

**L'engine** fa la mappa, i comandi, i segnaposto e i grappoli, il foglio, la scheda, la cartolina, l'attribuzione e la
posizione di sistema. **L'app** passa i punti, sceglie il fornitore delle mappe (o tiene OpenFreeMap), decide se mostrare
la posizione e chiede il permesso.

Catalogo delle firme: [`../api/map.md`](../api/map.md) (generato). Il foglio sotto è `FluidGlassSheet`
([`../componenti/menu-modali.md`](../componenti/menu-modali.md)); il pannello info dei visori è in
[`../componenti/visori.md`](../componenti/visori.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| una mappa coi punti (i «Luoghi» di MyCloud Gallery, le risposte di PampAI con dei posti) | `val state = rememberFluidMapState(FluidMapCamera(punto, 13.0))`, `FluidMap(state, markers = luoghi, onMarkerClick = { … })` |
| il foglio sopra la mappa, con la scheda del luogo scelto | `val backdrop = rememberGlassBackdrop()`, `FluidMapGlassHost(backdrop) { FluidMap(state, backdrop = backdrop, …); FluidMapSheet(state) { FluidMapPlaceCard(luogo) } }` |
| la mappa piccola e ferma in una riga (dove è stata presa una nota, il luogo di un invito) | `FluidMapPostcard(punto, Modifier.height(150.dp), title = "Piazza della Signoria", onClick = { apriMappa() })` |
| il luogo di una foto nel pannello info del visore | `FluidViewerInfo(…, location = fluidViewerLocation(punto, "Boboli") { apriMappa() })` |
| la posizione vera (col permesso dato dall'app) | `FluidSystemLocationEffect(state, enabled = permessoDato)`; `onLocationRequest = { chiediIlPermesso() }` |
| una posizione mia (simulata, o dal mio GPS) | `state.userLocation = FluidMapUserLocation(punto, accuracyMeters = 30f)` |
| muovere la camera | `state.animateTo(camera)`, `state.show(punti)`, `state.zoomBy(1.0)`, `state.resetNorth()`, `state.centerOnUser()` |
| un segnaposto disegnato da me (una miniatura della foto) | `FluidMap(…, markerContent = { cluster, scelto -> Miniatura(cluster) })` |
| il radar della pioggia a fotogrammi, una mappa di calore, tessere XYZ mie sopra la mappa (R36) | `FluidMap(…, rasterLayers = listOf(FluidMapRasterLayer("radar", listOf("https://…/{z}/{x}/{y}.png"), opacity = 0.8f)))` (sezione «Gli strati raster dell'app») |
| sapere che lo stile o una tessera non si caricano, o ascoltare la pressione lunga su `FluidMap` (R38) | `FluidMap(…, onLoadFailed = { f -> … }, onMapLongClick = { punto -> … })` (e `onStyleLoadFailed` resta per il solo stile) |
| tenere i punti nella fascia libera fra barra in alto e foglio in basso (R38) | `state.topObscured = 96.dp` accanto a `state.bottomObscured` |
| disegnare pallino posizione o bussola sopra una `Surface` usata da sola (R38) | `FluidMapUserDot(state)` e `FluidMapCompass(state)` |
| limitare le richieste per host (es. RainViewer 100 req/min), forzare cache su tessere immutabili o intercettare HTTP 429 e recupero strati (R38) | `FluidMapNetwork.configure(FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 100), onRateLimited = { … })` + `engine.Surface(…, onTileEvent = { … }, onLoadRecovered = { … })` |
| un mio server di mappe (PMTiles sul cloud, un'istanza mia di OpenFreeMap) | `FluidMap(…, styles = listOf(FluidMapStyle("mio", "Mappa", uri = "https://…/style.json", attribution = …)))` |
| la mappa senza rete, nelle prove o in un'anteprima | `CompositionLocalProvider(LocalFluidMapEngine provides FluidSketchMapEngine()) { … }` |
| le coordinate scritte come Mappe, e da copiare | `FluidGeoFormat.display(punto)` («43,77310° N, 11,25560° E»), `FluidGeoFormat.copy(punto)` («43.77310, 11.25560») |
| le licenze | `FluidMapLicenses` (MapLibre, OpenStreetMap, OpenFreeMap, OpenMapTiles) nella pagina «Licenze e crediti» |

## La mappa: `FluidMap`

- **I comandi di vetro**, come Mappe di iOS 26: **in basso a destra, appoggiati sopra il foglio** (16 dp dal bordo, 10 sopra
  il foglio, e lo seguono quando si posa a un'altra altezza; col foglio in cima spariscono davvero, anche per il dito e
  per TalkBack: R3, prima erano solo trasparenti e restavano toccabili; R4: prima di uscire, al 60% dell'altezza,
  **svaniscono dal 50%**, con l'alfa letta nel layer, come in Mappe), una capsula 48 × 96 col tasto
  dei **livelli** (il pannello che nasce dal tasto, con gli stili e il loro campione) e quello della **posizione** (la
  freccia: vuota, piena quando la mappa segue), e sopra la **bussola**, che compare solo col nord fuori posto (oltre mezzo
  grado), gira con la mappa e toccata riporta il nord su per la strada breve. Le misure vengono dalla guida dell'iPhone e
  da Newsroom (`artifacts/liquid-glass/sessioni/f8-26/riferimenti/`): tasti da 47,5–49 pt, margine 16 pt, 10 pt fra gli
  elementi. Con `FluidMapControls(placement = FluidMapControlsPlacement.TopEnd)` stanno in alto a destra, come la mappa di
  «Luoghi» in Foto (e Mappe fino a iOS 18).
- **La posizione** la dà l'app (`state.userLocation`): il punto col bordo bianco, l'alone dell'incertezza e il cono della
  direzione. Senza posizione il tasto chiama `onLocationRequest` (l'app chiede il permesso: `FluidPermissionButton` di
  F8.11 sul tasto giusto); senza `onLocationRequest` il tasto non c'è. Toccato, vola sulla posizione (allo zoom di un
  quartiere, 15, se la mappa è più lontana) e la **segue**; il dito che sposta la mappa smette di seguirla.
- **I segnaposto** (`FluidMapMarker`) sono il pallino di `Marker` (30 dp col simbolo, 46 quando scelto) col nome sotto, col
  contorno del colore della pagina perché si legga su ogni mappa. Il punto è la punta. L'`id` è unico: se l'elenco ne
  ha due uguali, `FluidMap` mostra il primo e scarta gli altri (R4: prima cadeva); `FluidMapClusterIndex.build`
  chiamato a mano li rifiuta ancora con un'eccezione.
- **I grappoli** (`FluidMapClusterIndex`, l'algoritmo di Supercluster): i segnaposto entro 48 dp sullo schermo diventano
  un cerchio col numero (da 34 a 56 dp col logaritmo del numero), che toccato vola fino allo zoom in cui si divide. Si
  calcolano una volta per elenco (fuori dal thread principale: diecimila segnaposto in qualche decina di millisecondi) per
  tutti i livelli da 0 a 18; gli id sono stabili (lo stesso insieme, lo stesso id), e un grappolo che non cambia non si
  anima. **Il viaggio d'oro**: quando lo zoom passa di livello i segnaposto **escono dal grappolo da cui nascono** e
  allontanando **ci rientrano**, in 280 ms (a occhio).
- **L'attribuzione** è sempre in vista in basso a sinistra, sopra il foglio, su un vetro piccolo («OpenFreeMap
  © OpenMapTiles © OpenStreetMap»: i tre nomi che chiedono i termini di OpenFreeMap e l'ODbL), e toccata mostra i
  crediti coi collegamenti (ODbL: openstreetmap.org/copyright a un tocco). **Su una riga sola** (R10-A) e mai sotto i
  comandi: se la scritta corta non ci sta resta la forma compatta, «© OpenStreetMap», come sulla cartolina. **Cresce col
  carattere di sistema fino a 1,3×** (`FluidMapAttributionMaxFontScale`), non oltre: è la scritta legale, come «Legale»
  nelle mappe di Apple; intera, al corpo dell'utente, la dicono TalkBack e il popover dei crediti. Fino alla R10 andava a
  capo in due righe, e al 130–200% il vetro dei crediti copriva i nomi dei luoghi in basso (turno A sul Tab S9).
  TalkBack la legge **una volta**, come un
  tasto: «Crediti della mappa: OpenFreeMap © OpenMapTiles © OpenStreetMap» (F8.26c; prima la scritta del vetro si
  aggiungeva e i crediti si sentivano due volte).
- **Il luogo scelto si vede** (F8.26d), come in Mappe: con `selectedMarkerId` la mappa porta il segnaposto in vista da
  sé. Se il foglio lo copre, se sta sotto le barre o fuori dallo schermo lo centra nella parte che si vede (sopra il
  foglio, all'altezza a cui il foglio si posa); se sta dentro un grappolo avvicina fin dove è da solo; se si vede già la
  mappa non si muove. L'app sceglie e basta (non serve un `animateTo` suo).
- **I segnaposto stanno sopra il vetro dei crediti** (F8.26d): un grappolo che passa accanto ai crediti non finisce
  sotto il vetro. I comandi restano sopra tutto.
- **Il tasto della posizione** per TalkBack è «Posizione», anche prima che l'app la sappia (il tocco la chiede), e
  «Posizione, la mappa ti segue» quando la segue. Fino alla F8.26b prima del tocco diceva «Posizione non disponibile».
- **Il dito.** La mappa vera la muove MapLibre; il disegno ha gli stessi gesti: un dito trascina e lancia, due dita
  pizzicano e ruotano attorno al punto fra le dita, il doppio tocco avvicina di un passo. Il punto toccato **resta sotto
  il dito**. Niente inclinazione.

**Prestazioni.** La camera cambia a ogni fotogramma e si legge solo nella misura e nel disegno: la mappa che scorre **non
ricompone niente**. I segnaposto si ricompongono solo quando cambia il livello o la mappa esce dalla finestra dei
grappoli (un raggio di schermo e mezzo attorno a una cella del livello); la bussola solo quando compare o sparisce; il
numero letto da TalkBack solo quando cambia. A camera ferma niente ridisegna.

**Il vetro.** I comandi, il foglio e i pannelli rifrangono la mappa solo se il motore la disegna dentro Compose
(`FluidMapEngine.glassSamplesMap`): il disegno sempre, MapLibre con `FluidMapRenderMode.Texture` (una `TextureView`).

**`TextureView` per tutti, col limite dei fotogrammi di serie.** In una `TextureView` MapLibre non aspetta lo schermo:
sul Tab S9 col dito che trascina disegnava **252 fotogrammi al secondo** su uno schermo da 120. Di serie
`FluidMapLibreEngine` gli mette il limite del ritmo più alto dello schermo (`maximumFps =
FluidMapLibreEngine.screenMaximumFps(context)`, `MapView.setMaximumFps`; `maximumFps = 0` lo toglie). Misurato sul Tab S9
(26/11/2026, tre corse alternate per modo e una traccia): col limite **112 fotogrammi al secondo**, regolari (uno ogni
8,2 ms), il filo di MapLibre al **52%** di un core invece del 76%, e gli stessi fotogrammi in ritardo (2 su 636; in
`gfxinfo` 0,30–0,44% in tutti e due i modi). **Per i telefoni deboli** il modo leggero è questo stesso con un vetro
semplice sopra (la sfocatura con la tinta, senza rifrazione: la scala del vetro), non la `SurfaceView`. Il resto del
costo di `Texture` è nel RenderThread dell'app (49% contro 27% della `SurfaceView`): la tessera copiata nella finestra e
il vetro che la rifrange.

**`Surface` solo a mano.** Con `FluidMapRenderMode.Surface` (una `SurfaceView`, in una finestra sua) il vetro non vede
la mappa: sopra si vede chiaro, con la tinta e il filo ma senza sfocatura. **Nessuna fascia la sceglie.** Fino alla
F8.26b era **nera**: `FluidMap` la teneva dentro la registrazione del vetro (`glassBackdropSource`, che quando il vetro
la campiona si compone in un layer fuori schermo), e il buco che la `SurfaceView` apre nella finestra restava chiuso lì
dentro. Dalla F8.26c una mappa che il vetro non vede sta **fuori** dalla sorgente, sotto, e sul Tab S9 si vede. Le
misure dei tre modi sono nel rapporto di F8.26 (`artifacts/liquid-glass/sessioni/f8-26/rapporto.md`).

Il foglio e i pannelli si disegnano nell'host dei modali: perché
rifrangano la mappa e non la pagina sotto, l'host va messo **sopra la mappa** con la stessa registrazione
(`FluidMapGlassHost(backdrop)` e `FluidMap(…, backdrop = backdrop)`).

**Dito nitido, app sfocata.** Niente di ciò che muove il dito si sfoca: né la mappa né i segnaposto, nemmeno nel lancio.
Si sfoca solo ciò che arriva da sé: la cartolina che entra la prima volta.

**TalkBack.** La mappa dice quanti luoghi ha in vista («Mappa, 5 luoghi in vista») e ha le azioni «Ingrandisci»,
«Riduci» e «Mostra tutti i luoghi»; ogni segnaposto è un tasto col nome e la riga sotto, «Scelto» quando lo è; un
grappolo dice «12 luoghi» con l'azione «Avvicina»; la bussola dice i gradi. **Riduci movimento**: i voli della camera
diventano salti, i grappoli cambiano senza viaggio, la bussola compare senza crescere. Le parole sono in `FluidMapLabels`
(italiano di serie, `FluidMapLabels.English`).

## Gli strati raster dell'app (R36 · FW-02)

Tessere XYZ dell'app sopra la mappa: il **radar della pioggia a fotogrammi**, una mappa di calore, una carta storica.
`FluidMap(…, rasterLayers = strati, onStyleLoadFailed = { motivo -> … })`; i due parametri sono nuovi, e una chiamata
che non li nomina va ancora alla `FluidMap` di R35 (stessa firma, anche per posizione e con `markerContent` come lambda
finale, e stesso bytecode per le app compilate prima).

```kotlin
val fotogrammi = tempi.mapIndexed { i, t ->
  FluidMapRasterLayer(
    id = "radar-$t",
    tiles = listOf("https://radar.example.org/$t/{z}/{x}/{y}.png"),
    opacity = if (i == visibile) 0.8f else 0f,   // tutti montati, uno solo in vista
    fadeDurationMillis = 180L,
    attribution = "Radar Tiles",
  )
}
FluidMap(state, rasterLayers = fotogrammi, onStyleLoadFailed = { mostraErrore() })
```

- **`FluidMapRasterLayer`**: `id` unico (di due uguali vince il primo, come per i segnaposto), `tiles` (uno o più
  indirizzi con `{z}`, `{x}`, `{y}`), `tileSize` (256 di serie, o 512), `minZoom`/`maxZoom`, `opacity` (fermata fra 0 e
  1: `appliedOpacity`), `fadeDurationMillis`, `placement`, `attribution`, `scheme`.
- **Dove sta** (`FluidMapRasterPlacement`): `BelowLabels` (di serie) sotto il primo strato di scritte dello stile, sopra
  terra, acqua e strade, così i nomi dei luoghi restano leggibili sopra il radar; `Top` in cima allo stile. Segnaposto,
  posizione, crediti e comandi restano sempre sopra. Nella stessa collocazione l'ordine è quello della lista.
- **`FluidMapRasterScheme`**: `Xyz` (di serie, la riga 0 in alto) o `Tms` (la riga 0 in basso: server TMS e molte
  cartelle MBTiles). Uno schema sbagliato mette le tessere allo specchio fra nord e sud.
- **Un'animazione senza lampi.** Uno strato a opacità 0 **resta montato** e le sue tessere arrivano: cambiare
  fotogramma cambia due opacità, senza togliere né rifare sorgenti. Con MapLibre lo 0 diventa un'opacità invisibile
  (0,001), perché a 0 esatto MapLibre non disegna lo strato e non ne scarica le tessere. Uno strato montato costa: per
  un'animazione lunga si tengono in lista solo i fotogrammi vicini.
- **Il minimo di lavoro.** Cambiare solo `opacity` o `fadeDurationMillis` ritocca lo strato dov'è; cambiare `tiles`,
  `tileSize`, i livelli, `attribution` o `scheme` rifà la sua sorgente; cambiare collocazione o ordine lo sposta tenendo
  la sorgente (fermo resta il gruppo più lungo già in ordine). Il cambio di tema o di stile rimonta tutto da sé.
- **I controlli alla costruzione** (prima del codice nativo di MapLibre, che non dice di no): uno schema fra
  `FluidMapRasterLayer.TileSchemes` (`https`, `http`, `asset`, `file`, `mbtiles`, `pmtiles`) seguito da `://` e da un
  percorso senza spazi; per `http` e `https` **un host non vuoto** e, se c'è, **una porta in cifre da 1 a 65 535**
  (R36-C v2: `https://?q={z}`, `http://example.org:abc/…`, le porte 0 e 65 536 si rifiutano; R37: un host senza parentesi non ha
  «:» dentro, quindi `host::80`, `a:b:80` e `host:80:90` si rifiutano, mentre `[::1]:8080` passa); `tileSize` in
  `FluidMapRasterLayer.TileSizes` (1..65 535), i livelli in `FluidMapRasterLayer.ZoomLevels` (0..24) col minimo non
  sopra il massimo, l'opacità non NaN, la dissolvenza non negativa. Fuori, `IllegalArgumentException`; il messaggio
  non riporta gli indirizzi (possono portare una chiave).
- **I crediti** degli strati (`attribution`, una volta per testo) si aggiungono in coda alla scritta dei crediti.
- **Solo gli strati suoi.** Con MapLibre ogni strato è una `RasterSource` col suo `RasterLayer`, coi nomi
  `fluid-raster:<id>`; il motore tiene il conto di ciò che ha creato e tocca solo quello, anche se uno stile dell'app
  avesse un nome che comincia allo stesso modo. Se MapLibre lancia (una sorgente che c'è già, un riferimento che manca)
  l'errore va nel registro e il motore toglie i suoi strati e li rimonta da capo, una volta. **La pulizia** (R36-C v2)
  prova a togliere **ogni** strato e poi **ogni** sorgente sua anche se una rimozione lancia, e dimentica un nome solo
  quando la sua rimozione è riuscita: quello che resta nello stile resta nel conto, e la pulizia dopo lo toglie (niente
  strati orfani).
- **`onStyleLoadFailed`**: lo stile che il motore non carica (la rete, un indirizzo sbagliato), col motivo del motore,
  sul thread principale; la mappa resta col colore dello stile. **Una volta per tentativo di caricamento**: MapLibre
  ritenta le richieste e ripete il fallimento, e l'app lo sente una volta sola. **Solo una richiesta nuova di stile**
  (il primo stile, il cambio di stile, di tema o di lingua) riarma l'avviso (R36-C v2): lo stile che arriva, anche dopo
  i ritentativi, o lo stesso stile riagganciato da un `FluidMapState` nuovo non lo riarmano, perché un fallimento ripetuto
  dopo è ancora quello del tentativo già detto. Null (di serie): nessuno ascolta.
- **Un motore dell'app** (`FluidMapEngine`) che non conosce gli strati non cambia: la `Surface` con `rasterLayers` e
  `onStyleLoadFailed` ha di serie quella senza (gli strati non si vedono e `onStyleLoadFailed` non arriva).
  `FluidMapLibreEngine` e `FluidSketchMapEngine` li fanno davvero.
- **Nelle prove** il disegno tiene gli strati su uno stile finto (`FluidSketchMapEngine.BaseLayer`, gli strati sotto le
  scritte, `FluidSketchMapEngine.LabelsLayer`, quelli in cima) con la stessa logica di MapLibre e scrive i conti in
  `FluidSketchMapEngine.rasters` (`FluidMapRasterStats`: `layers`, `stack`, `styleLoads`, `reapplied`, `added`,
  `updatedInPlace`, `recreated`, `moved`, `removed`); `FluidSketchMapEngine.failStyleLoad(motivo)` fa come uno stile che
  non arriva (`compose.runOnIdle { engine.failStyleLoad("HTTP 503") }`).

## La superficie da sola (R37 · FW-15)

Un'app che disegna i suoi comandi e i suoi crediti (il radar di FluidWeather) usa `engine.Surface(…)` invece di
`FluidMap`. Dalla R37 la superficie ha una firma in più, con il **motivo tipato** e la **pressione lunga**:

```kotlin
engine.Surface(
  state, style, dark, Modifier.fillMaxSize(), rasterLayers = fotogrammi,
  onLoadFailed = { f ->
    when (f.kind) {
      FluidMapLoadFailureKind.Style -> mostraRipiego()          // «La mappa non si carica»
      FluidMapLoadFailureKind.RasterLayer -> segnaFotogramma(f.rasterLayerId)
      FluidMapLoadFailureKind.Tile -> Unit                      // la mappa c'è, manca una tessera
    }
  },
  onMapLongClick = { punto -> apriPrevisioni(punto) },
)
```

- **La camera chiesta prima del collegamento.** Con MapLibre la mappa vera arriva un attimo dopo il montaggio
  (`getMapAsync`). Fino alla R36 un `moveTo` o un `animateTo` chiesto in mezzo andava solo allo stato: un salto o un volo
  già finito si perdeva, un volo in corsa finiva **solo nello stato**, e segnaposto e conti sul punto usavano una camera
  che non era quella visibile, fino al primo gesto. Ora `FluidMapState.attach` porta alla mappa l'ultima camera chiesta,
  **prima** che il motore dica allo stato la camera della mappa: il bersaglio di colpo se il volo era finito, se no il
  punto dove il volo è arrivato, e da lì il volo continua guidando la mappa (un fotogramma alla volta). Un comando nuovo
  o il dito lo fermano. Senza richieste la mappa non si muove. **`FluidMapState.isAttached`** (osservabile) dice quando
  la mappa vera è collegata (il disegno dell'engine non collega niente: resta falso).
  **Un volo annullato prima del collegamento** (revisione R37): se l'`animateTo` senza mappa viene **annullato** a metà (la
  pagina se ne va, un altro lavoro lo ferma), il suo bersaglio in sospeso si toglie, e la mappa che si collega dopo va dove
  il volo si era fermato, non all'arrivo intero. Se un altro `animateTo` o un `moveTo` hanno già messo il loro bersaglio,
  quello resta.
- **La rotazione spegnibile**: `state.rotateGesturesEnabled = false` (di serie `true`). Due dita avvicinano e
  allontanano ma non girano la mappa: con MapLibre è `UiSettings.isRotateGesturesEnabled`, messo al collegamento e a
  ogni cambio; il disegno dell'engine fa lo stesso. Vale anche per `FluidMap`. I comandi la girano ancora (`resetNorth`,
  `animateTo` con una direzione), e spegnerla non riporta il nord. Si salva con lo stato.
- **Il motivo tipato** (`FluidMapLoadFailure(kind, message, rasterLayerId)`), sul thread principale. Cosa dice
  MapLibre 13.7.1, letto nel suo codice nativo: `onDidFailLoadingMap` parte **solo per lo stile** (scaricamento o
  lettura); la tessera che non arriva per la rete o per il server la dice `OnTileActionListener` con
  `TileOperation.Error` e il nome della sorgente; una risposta **404** è una tessera vuota e non si dice. Quindi
  `Style` è lo stile (una volta per tentativo, come `onStyleLoadFailed`), `Tile` una tessera della mappa, `RasterLayer`
  una tessera di uno strato dell'app (`fluid-raster:<id>`), **una volta per sorgente** finché non arriva uno stile nuovo
  o lo strato non cambia tessere; uno strato già tolto non si dice. `message` è per i registri e per chi sviluppa, **non da
  mostrare all'utente**: è in italiano, senza traduzioni, senza indirizzi completi né chiavi (di un indirizzo resta il
  dominio); per la persona, l'app sceglie le sue parole dal `kind`. **L'ascolto delle tessere di MapLibre
  (`OnTileActionListener`) si registra solo se qualcuno ascolta `onLoadFailed`** (revisione R37): senza richiamata, la mappa
  non porta un ascoltatore che non serve; se la richiamata si mette o si toglie dopo, l'ascolto la segue. La richiamata di R36 col testo (`onStyleLoadFailed`) resta e
  sente solo lo stile, come prima: un errore di tessera non l'ha mai chiamata.
- **La pressione lunga** (`onMapLongClick`): con MapLibre è il suo `OnMapLongClickListener`, il gesto deciso da lui, col
  punto sotto il dito; non fa anche un tocco. Null: MapLibre la passa avanti come prima, e nel disegno il dito fermo
  resta un tocco.
- **Compatibilità.** Le superfici precedenti restano (R35, R36 con `onStyleLoadFailed`, R37 con `onLoadFailed` e `onMapLongClick`), con le stesse firme. La nuova (R38) ha di serie, per un motore dell'app scritto prima, la superficie di R37.
- **Superficie autonoma, vetro adattivo, controlli pubblici e margine in alto (R38 · FW-15 punti 4–6 + FW-17).**
  - **Viewport e movimento ridotto automatici:** quando `FluidMapEngine.Surface` è composta **da sola** (senza `FluidMap`), sia `FluidMapLibreEngine` sia `FluidSketchMapEngine` scrivono da sé `state.sizePx`, `state.density` e `state.reducedMotion` (anche sostituendo `state` su una superficie già misurata). Così `state.projector()` non è mai nullo dopo la prima misura, i gesti su `FluidSketchMapEngine` funzionano nelle prove senza scritture a mano e il movimento ridotto è rispettato.
  - **Lettura pubblica e `renderCount` (FW-17):** `FluidMapState.sizePx`, `FluidMapState.density` e il contatore osservabile `FluidMapState.renderCount` sono pubblici in lettura (`renderCount` sale a ogni fotogramma finito di MapLibre e a ogni ridisegno di `FluidSketchMapEngine`, senza causare cicli di ridisegno). Chi mette un vetro adattivo sopra una `Surface` da sola può osservare `snapshotFlow { state.renderCount }.collect { backdrop.notifyChanged() }`.
  - **`FluidMapUserDot` e `FluidMapCompass` pubblici (FW-15 punto 5):** entrambi sono componibili direttamente anche sopra una `Surface` usata da sola (`FluidMapUserDot(state, modifier, labels)`, `FluidMapCompass(state, modifier, backdrop, labels)`). **I crediti di `FluidMap` non si spengono mai** (obbligo di licenza delle tessere ODbL / OpenFreeMap).
  - **Margine superiore `FluidMapState.topObscured` (FW-15 punto 6):** accanto a `bottomObscured`, sposta il centro visibile e riduce l'altezza utile in `shiftedForSheet`, `show`, `centerOnUser` e nella scoperta del segnaposto scelto (`selectedMarkerId`), in modo simmetrico rispetto a `bottomObscured` e 100 % compatibile quando `topObscured == 0.dp`. Valori non finiti (`Dp.Unspecified`, `Dp.Infinity`) o negativi sono sanitizzati a `0.dp`; se `topObscured + bottomObscured >= height` il centro resta dentro la superficie.
  - **Motivo tipato e pressione lunga su `FluidMap`:** `FluidMap` espone ora anche `onLoadFailed: ((FluidMapLoadFailure) -> Unit)? = null` e `onMapLongClick: ((FluidGeoPoint) -> Unit)? = null` (inoltrati alla `Surface`; la firma precedente a 17 parametri di R36 resta nel bytecode come ponte `@Deprecated(level = HIDDEN)`).
- **Nelle prove**: `FluidSketchMapEngine.failTileLoad(rasterLayerId)` fa come una tessera che non arriva (null: una tessera della mappa), come `failStyleLoad(motivo)` per lo stile; dalla R38 anche `emitTileEvent(kind, rasterLayerId, zoom, x, y)` e `succeedTileLoad(rasterLayerId)`.

## Rete delle sorgenti raster e recupero (R38 · FW-18)

Per sorgenti raster con limiti di frequenza (come RainViewer a 100 richieste/minuto) o tessere immutabili:

- **Eventi di tessera per sorgente (`onTileEvent`).** La 4ª firma di `FluidMapEngine.Surface(…, onTileEvent, onLoadRecovered)` espone `FluidMapTileEvent(kind, sourceId, rasterLayerId, zoom, x, y)` con `FluidMapTileEventKind` (`RequestedFromCache`, `RequestedFromNetwork`, `LoadedFromNetwork`, `LoadedFromCache`, `ParseStarted`, `ParseFinished`, `Cancelled`, `Error`), mappati da `TileOperation` di MapLibre senza perdere l'handling di `Error` di R37 (`OnTileActionListener` resta registrato solo quando almeno uno fra `onLoadFailed`, `onTileEvent`, `onLoadRecovered` è non nullo).
- **Limite richieste per host e `Cache-Control` (`FluidMapNetwork`, `FluidMapNetworkPolicy`, `FluidMapHostPolicy`).** `FluidMapNetwork.configure(policy, onRateLimited)` installa sul client OkHttp di MapLibre (`HttpRequestUtil.setOkHttpClient`, preservando `maxRequestsPerHost = 20`) un interceptor thread-safe con **token bucket per host** (`FluidMapNetworkPolicy.rateLimits("tilecache.rainviewer.com" to 100, cacheControl = "public, max-age=86400, immutable")`). Chiamabile anche prima dell'avvio di MapLibre (applicato in modo idempotente da `FluidMapLibreEngine.ensureStarted` e alla prima composizione di `Surface`), e riconfigurabile a caldo con snapshot atomico senza ricreare il pool; `FluidMapNetwork.reset()` ripristina il client predefinito e azzera policy e ascoltatori. L'eventuale `cacheControl` (validato secondo i caratteri ASCII HTTP ammessi da OkHttp) si applica solo alle risposte `200`/`304` dell'host in policy (rimuovendo `Expires` e `Pragma`, mai su `204` né sugli errori). Gli host non presenti nella policy passano intatti senza attese né modifiche.
- **HTTP 429 tipato (`FluidMapRateLimitEvent`).** Ogni risposta 429 produce un `FluidMapRateLimitEvent(host, retryAfterMillis, limit, remaining, resetSeconds)` estratto da `Retry-After` (secondi o data HTTP RFC 1123) e dalle intestazioni `x-ratelimit-*` / `x-rate-limit-*` / `ratelimit-*` con tetto difensivo `FluidMapNetwork.MaxRateLimitBackoffMillis` (15 minuti), applica il backoff al token bucket dell'host se in policy e avvisa `onRateLimited` e gli ascoltatori registrati con `addRateLimitListener` sul thread principale. I log riportano solo il nome host e l'attesa (mai URL, chiavi o coordinate `z/x/y`, regola R7-C2).
- **Evento di recupero e reset pulito (`FluidMapLoadRecovery`, `onLoadRecovered`).** Quando dopo un errore di strato raster, tessera o stile arriva una tessera valida (`LoadedFromNetwork`, `LoadedFromCache`, `ParseFinished`) o uno stile nuovo, la superficie chiama `onLoadRecovered(FluidMapLoadRecovery(kind, rasterLayerId))` una volta sola e riarma il gate. La rimozione di uno strato o lo smontaggio/rimontaggio della superficie azzerano il gate in modo pulito.

## Lo stato: `FluidMapState`

`rememberFluidMapState(FluidMapCamera(centro, zoom, bearing))` (salvato nella ricreazione: camera e stile).
`FluidMapCamera` ha lo **zoom di MapLibre** (0 la Terra in 512 dp, ogni passo il doppio) e la direzione in gradi da nord.

| | |
|---|---|
| `camera` | dove guarda adesso; **cambia a ogni fotogramma**: leggerla in disegno o misura, o con un `derivedStateOf` |
| `userLocation`, `tracking` | la posizione data dall'app; se la mappa la segue (`FluidMapTracking.Off`/`Follow`) |
| `styleId` | lo stile scelto nei livelli |
| `topObscured` | R38 · FW-15: quanto coprono barre/pillole in alto; si combina in modo simmetrico con `bottomObscured` in `show`, `centerOnUser` e `selectedMarkerId` |
| `bottomObscured` | quanto copre il foglio (lo scrive `FluidMapSheet`): l'attribuzione sta sopra, i voli centrano sopra |
| `sizePx`, `density`, `renderCount` | R38 · FW-15/FW-17: misura in pixel, densità schermo e contatore osservabile dei ridisegni (pubblici in lettura, popolati anche da `Surface` da sola) |
| `animateTo`, `moveTo`, `zoomBy`, `resetNorth`, `show(punti)`, `centerOnUser()` | i comandi della camera (450 ms, 350 per il nord, 300 per il doppio tocco: a occhio) |
| `projector()` | la proiezione di adesso (`FluidMapProjector`: dallo schermo alla Terra e ritorno) |
| `rotateGesturesEnabled` | R37 · FW-15: se due dita girano la mappa (di serie sì); salvato con lo stato |
| `isAttached` | R37 · FW-15: vero quando la mappa vera è collegata (osservabile) |
| `attach`, `report`, `reportGesture`, `reportTap`, `reportViewport`, `reportRendered` | per chi scrive un motore; `attach` porta alla mappa la camera chiesta prima (R37) |

## Il foglio e la scheda del luogo

`FluidMapSheet(state) { … }` è `FluidGlassSheet` con le tre altezze di Mappe: **96 dp** (il foglio ridotto col campo di
ricerca), **a metà** e **in cima**; di vetro finché non è in cima, e **la mappa resta viva fino a metà**
(`undimmedUpTo = Medium`). Trascinato sotto il detent più basso **torna su**: questo foglio non si chiude (dal 4.0 il
foglio di vetro dell'engine torna al detent più basso quando l'app lo tiene aperto). Dice alla mappa quanto la copre.

**Anche dopo la ricreazione dell'attività** (R6-C3, review R6 W3, Sol 1). Il foglio torna al detent dove stava (M1b) e
la mappa lo sa dalla prima composizione: il detent di `FluidMapSheet` si salva come quello del foglio, e dopo un
ripristino crediti e comandi stanno sopra il foglio dal primo fotogramma, senza la molla che li portava su da zero.
Fino alla R6-C3 la mappa ripartiva dal foglio basso: col foglio a metà su una finestra di 800 dp crediti, comandi e
centro dei voli stavano 320 dp più in basso, sotto il foglio, finché il foglio non cambiava altezza. Un'app che decide
lei il detent (`selectedDetent`) lo salva con `rememberSaveable(stateSaver = FluidSheetDetent.Saver)`, come la mappa
dei luoghi della galleria: in un `remember` dopo la ricreazione l'app crede il foglio al suo valore iniziale.

`FluidMapPlaceCard(FluidMapPlace(nome, punto, sotto))`: il nome, la riga sotto, **Indicazioni** (pieno: apre l'app di
mappe del telefono con `geo:`), **Condividi** (il nome e il collegamento a OpenStreetMap, col foglio di Android) e **Copia**
(per TalkBack solo «Copia coordinate»: «43.77310, 11.25560» negli appunti, e «Coordinate copiate» al posto delle coordinate per 1,6 s, detto da
TalkBack). Ogni tasto si può sostituire. **Le parole restano intere**: se un'etichetta non sta accanto alla sua icona (i
tre tasti sul telefono), in tutti e tre l'icona sale e l'etichetta le sta sotto, su una riga, come in Mappe
(`FluidButtonLabelPlacement.Below`); sul tablet restano accanto. Fino alla F8.26b il telefono leggeva «Indicaz|ioni».
Se nemmeno sotto l'icona una parola sta (il carattere di sistema al 200% su un telefono), i tre tasti vanno **uno sotto
l'altro**, a tutta larghezza, con l'etichetta accanto all'icona (`FluidButtonLabelPlacement.Stacked`, R10-A): la parola
resta intera e del suo corpo, e la scritta resta lontana dalla curva della capsula. In colonna «Copia» dice per intero
**«Copia coordinate»** (R10-A2: c'è posto); in fila resta «Copia». Fino alla R10 al 200% si leggeva
«Indicazi…» con la scritta sulla curva.

## La cartolina: `FluidMapPostcard`

Una mappa **piccola e ferma** (`MKMapSnapshotter`, la mappa del pannello info di Foto): il segnaposto al centro,
l'attribuzione nell'angolo, la forma della card. **Ferma vuol dire che non costa**: l'immagine si fa una volta (MapLibre
`MapSnapshotter`, alla densità dello schermo), fuori dal thread principale, e si tiene in memoria (al più 16 MiB) e su
disco (240 cartoline nella cache dell'app, `FluidMapSnapshots`). La prima volta entra sfocata e si mette a fuoco
(`FluidAsyncImage`); dalla cache c'è già. Senza rete resta il colore dello stile col segnaposto. TalkBack la legge «Mappa
di Piazza della Signoria» con l'azione «Apri la mappa».

**Il segnaposto non copre i nomi** (R10-A). La mappa ferma riceve sul punto un simbolo trasparente grande quanto il
segnaposto (pallino e punta, 4 dp di margine, `postcardPinReserve`) nello strato più in alto: MapLibre lo piazza per
primo, e le scritte che lo toccherebbero si spostano o non si scrivono, come sotto un segnaposto di Mappe. Fino alla R10
il nome della città finiva sotto il segnaposto («Fir◉e» nella cartolina di Piazza della Signoria). Le cartoline su disco
hanno una versione (`FluidMapSnapshots`): quelle di prima si rifanno. MapLibre non gira sul computer: questo si guarda
sul telefono.

**Una cartolina che non arriva si riprova** (4.0, R6 C4b). Sul Tab S9, con la R11, le cartoline di Firenze restavano col
solo fondo dello stile anche 12 s dopo che la mappa viva aveva caricato le strade. Tre cose insieme:
- la cartolina chiedeva la sua immagine **una volta sola**: se il motore non la dava, restava vuota fino a una
  composizione nuova. Ora riprova dopo 1,5, 4, 10, 20 e 30 s (`FluidMapPostcardDefaults.RetryMillis`), e una fotografia
  che non risponde in 20 s (`SnapshotTimeoutMillis`) vale come mancata. Un motore che lancia (la libreria nativa che
  manca, come al PC) non si riprova: non torna;
- una fotografia **senza tessere** (tutta del colore di fondo dello stile, `swatch` o `darkSwatch`: quello che MapLibre
  disegna quando lo stile c'è e le tessere no) finiva in memoria e su disco, e la cartolina restava vuota a ogni
  apertura. Ora non si tiene e la cartolina riprova (`fluidPostcardLooksEmpty`; una cartolina di mare aperto, di un
  colore solo ma non del fondo, vale);
- fra la R8, che le faceva, e la R11 c'è il posto del segnaposto: se con lui la fotografia fallisce, lancia o esce vuota,
  il motore la rifà subito senza, e per il resto del processo non lo mette più (meglio un nome sotto il segnaposto che
  una cartolina vuota).

**Lo stile in linea e il posto del segnaposto** (4.0, R6-C4c). La causa vera delle cartoline vuote del Tab S9 (R11–R13):
lo stile scaricato e riscritto nella lingua (R4) va a MapLibre **come testo** (`Style.Builder.fromJson`), e
`MapSnapshotter` lo legge **dentro il suo costruttore**. Le sorgenti, gli strati e le immagini aggiunti allo
`Style.Builder` (`withSource`, `withLayer`, `withImage`) arrivano lì, prima che la fotografia esista dal lato nativo, e il
costruttore lancia `IllegalStateException: invalid native peer`. Succedeva a ogni cartolina con la rete, in debug come con
R8; con lo stile per indirizzo (`fromUri`) MapLibre lo legge dopo, e le aggiunte vanno. Ora con lo stile in linea il posto
del segnaposto è **scritto nel testo dello stile** (`FluidMapStyleLoader.withPinReserve`: la sorgente col punto e lo strato
in cima), e l'immagine trasparente si dà alla fotografia appena costruita (`addImage`, e di nuovo se MapLibre dice che
manca); un'eccezione di MapLibre non esce più dal motore, che rifà la fotografia senza il posto. Chi usa `MapSnapshotter`
con uno stile in linea fuori dall'engine: niente aggiunte allo `Style.Builder`, si scrivono nello stile. E `cancel()` solo
sul thread principale: una fotografia fermata dal tempo massimo (20 s, che scade su un altro filo) faceva cadere l'app
(`CalledFromWorkerThreadException`); ora il motore la ferma passando dal thread principale.

Sul telefono il registro dice cosa succede: `adb logcat -s FluidMap` («fatta, col posto del segnaposto» quando il motore la
fa; «MapSnapshotter lancia» o «MapSnapshotter dice …», «fotografia senza tessere», «il posto del segnaposto resta spento»
quando no; dalla cache nessuna riga). **Il registro non dice dove** (R7-C2): le frasi non portano né il centro della camera
né le coordinate (`FluidGeoPoint` le stampa in chiaro, e un log esce con un bug report), le eccezioni si scrivono come tipo
e punto (`FluidLogFailure.describe`) e il motivo di MapLibre passa dal filtro dei dati personali (`fluidMapLogReason`: toglie
indirizzi, coordinate e tessere `z/x/y`). Per capire una cartolina bastano l'esito e il motivo. Al PC MapLibre non gira: le prove (`R6c4bPostcardRetryTest`) usano un motore finto
che la prima volta fa come la fotografia del tablet; la fotografia vera si prova sull'emulatore con
`R6c4cPostcardDeviceTest` (`:engine-map:connectedDebugAndroidTest`, senza rete: la fotografia deve arrivare, con la mappa
e col posto del segnaposto). Sull'emulatore x86_64 (SwiftShader) le fotografie di MapLibre non hanno né scritte né icone,
con o senza il posto: i nomi attorno al segnaposto si guardano sul telefono.

**I crediti della cartolina** (F8.26d) stanno nell'angolo su un fondo chiaro o scuro, così si leggono anche sopra i nomi
della mappa, e **su una riga che non va a capo**. Se la scritta corta non ci sta resta la forma compatta
(`FluidMapAttribution.compact`, di serie «© OpenStreetMap»: il credito che l'ODbL chiede in vista), che scende fino a
7 sp; il resto è **dietro un tocco** sui crediti, che apre il popover coi collegamenti, come «Legale» nelle mappe di
Apple. La cartolina più stretta che tiene i crediti è `FluidMapPostcardDefaults.MinWidth` (80 dp), **a ogni grandezza
del carattere di sistema**: col carattere grande la scritta cresce dove c'è posto e nella cartolina stretta scende fino
ai 7 dp veri di 1× (R3: a 1,3× i 7 sp erano 9 dp e la scritta si tagliava). Le prove lo tengono fermo a 1, 1,3 e 2. Per TalkBack i crediti sono un tasto a parte, «Crediti della mappa». Fino alla F8.26c la scritta andava a capo in
tre pezzi e la cartolina di una riga ne mostrava due, senza «© OpenStreetMap».

`fluidViewerLocation(punto, nome, onOpen)` dà il `FluidViewerLocation` del pannello info dei visori: le coordinate come
Mappe, la cartolina alta 160 dp al posto della mappa che prima disegnava l'app, e «Apri la mappa».

## La posizione e il permesso

Il modulo **non dichiara** il permesso della posizione: lo dichiara l'app che la mostra.

```xml
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
<!-- solo se serve il punto esatto: -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
```

`FluidSystemLocation` legge `LocationManager` senza Play Services (il «fused» di Android 12, poi GPS e rete):
`FluidSystemLocationEffect(state, enabled)` tiene `state.userLocation` aggiornata mentre la mappa si vede. Senza
permesso non dà niente e non va in errore.

**R4.** Quando l'acquisizione si ferma, il punto di sistema diventa grigio e TalkBack lo chiama «Ultima posizione
nota». Il seguito si spegne. Per centrare o seguire di nuovo serve un rilevamento nuovo. Se il permesso viene
tolto, il punto sparisce.

`FluidMapLabels.lastKnownLocation` dà il nome del punto grigio con le parole della mappa. Con il punto grigio il
tasto della posizione resta disponibile. Il tocco chiede il centraggio al prossimo rilevamento e un secondo tocco
annulla l'attesa, indicata da `FluidMapLabels.locationWaiting`.

**Una posizione vecchia non entra come attuale** (R3): `updates()` comincia dall'ultima posizione conosciuta solo se ha
al più 30 secondi (`LastKnownMaxAgeMillis`, il confine con cui Android dice «attuale» una posizione in memoria), contati
sull'orologio che non torna indietro; una di ieri non diventa il punto blu e la mappa che segue non ci vola. Ogni
posizione porta il suo istante, `FluidMapUserLocation.timeMillis` (null se l'app non lo sa); `last()` dà l'ultima
conosciuta com'è, anche vecchia, e l'istante lo dice.

## Le mappe di OpenFreeMap

Gli stili di serie (`FluidMapStyles.OpenFreeMap`) sono **Esplora** (Liberty, di notte Dark), **Essenziale** (Positron,
di notte Dark) e **Vivace** (Bright, di notte Fiord), da `https://tiles.openfreemap.org/styles/…`. I termini del servizio
(openfreemap.org, letti il 26/11/2026): gratis, senza chiave, senza account, senza limiti di visite, anche per uso
commerciale; l'attribuzione «OpenFreeMap © OpenMapTiles Data from OpenStreetMap»; i download per l'uso senza rete al più
di 3 000 tessere e 50 MB l'uno, con al più 4 richieste insieme e uno User-Agent che dice l'app; il servizio è «così com'è»,
passa da Cloudflare e può cambiare o fermarsi. Un'app che non vuole dipenderne passa i suoi stili (la sua istanza, un file
PMTiles sul suo cloud).

**Le scritte nella lingua del telefono** (R4, scelta A di Alessio del 27/11/2026), col **nome locale dove manca**, come
Mappe: su un telefono italiano «Firenze», su uno inglese «Florence», e un luogo senza il nome nella lingua del telefono
col suo nome locale. Gli stili di OpenFreeMap scrivono di serie il nome inglese (`name_en`), e fino a
R4 la mappa li dava a MapLibre così com'erano. Ora `FluidMapLibreEngine` scarica lo stile (una volta per processo, sul
filo della rete, col nome dell'app nello User-Agent), riscrive ogni scritta che sceglie un nome in
`["coalesce", ["get", "name:<lingua>"], ["get", "name"]]` e lo dà a MapLibre per intero, alla mappa viva e alla
cartolina. Il resto dello stile non cambia: i cartelli col numero della strada, un'altezza accanto al nome di una cima.
La lingua è la prima del telefono (o dell'app, se ne sceglie una), senza il paese: `it`, `en`, `pt`. L'ultima copia
scaricata resta nella cache dell'app (`fluid-map-styles/`) per quando la rete manca. Anche la cache delle cartoline
(`FluidMapSnapshots`) tiene conto della lingua delle scritte: con il telefono in un'altra lingua la cartolina si rifà,
e una fatta in inglese prima dell'aggiornamento non torna. Uno stile dell'app vale lo stesso,
se le sue scritte usano i nomi di OpenMapTiles (`name`, `name:xx`, `name_xx`).

## Cosa costa

MapLibre 13.7.1 (`android-sdk-opengl`, la stessa di MyCloud Gallery 2 e FluidWeather) porta `libmaplibre.so`: **11,0 MB**
in arm64-v8a, 8,1 MB in armeabi-v7a, 11,2 MB in x86 e 11,4 MB in x86_64 (non compressa, dall'AAR); un'app per telefono
che tiene solo arm64-v8a (`abiFilters`) paga 11 MB. A runtime porta OkHttp 4.12.0, Timber, i gesti, geojson e turf di
MapLibre. Il DEX misurato nella bench della galleria è nel rapporto di F8.26.

## Trappole

- *Sintomo*: il foglio e i pannelli rifrangono la pagina sotto, non la mappa. → Manca `FluidMapGlassHost(backdrop)` con la
  stessa `backdrop` di `FluidMap`: l'host della radice registra la pagina, non la mappa.
- *Sintomo*: i comandi di vetro neri o vuoti. → La mappa in una `SurfaceView` (`FluidMapRenderMode.Surface`): il vetro
  campiona solo una `TextureView` o Compose.
- *Sintomo*: la cartolina resta col colore dello stile, la mappa viva carica le strade. → Guardare
  `adb logcat -s FluidMap`: un errore di `MapSnapshotter`, una fotografia senza tessere o il posto del segnaposto spento.
  Dalla R6 C4b la cartolina riprova da sé per circa un minuto; poi riprova alla prossima volta che compare.
- *Sintomo*: nella cartolina manca «© OpenStreetMap». → La cartolina è più stretta di `FluidMapPostcardDefaults.MinWidth`
  (80 dp), o uno stile dell'app ha una `FluidMapAttribution` senza `compact`: la forma compatta deve dire almeno il
  credito che la licenza dei dati chiede.
- *Sintomo*: la mappa nera, con i segnaposto e i comandi sopra. → Una `SurfaceView` dentro un layer fuori schermo (la
  registrazione del vetro, un `graphicsLayer` con `CompositingStrategy.Offscreen` o con l'alfa): il buco nella finestra
  non si apre. `FluidMap` la tiene fuori dalla sua sorgente (F8.26c); fuori da `FluidMap` non va messa dentro un layer.
- *Sintomo*: la lista dei segnaposto si ricompone a ogni fotogramma. → Una lettura di `state.camera` nella composizione:
  va nel disegno, o in un `derivedStateOf` che cambia di rado.
- *Sintomo*: la mappa è bianca nelle prove. → MapLibre non si disegna in Robolectric: le prove usano
  `LocalFluidMapEngine provides FluidSketchMapEngine()`.
- *Sintomo*: i nomi della mappa in inglese su un telefono italiano. → Lo stile non è arrivato per intero e MapLibre l'ha
  preso per indirizzo, con le scritte com'erano: uno stile con indirizzi relativi (lo sprite, i glifi o una sorgente
  senza `https://`), un file dell'app (`asset://`), o la rete assente la prima volta, senza copia in cache. Gli
  indirizzi interi nello stile bastano.
- *Sintomo*: il tasto della posizione non c'è. → Senza `userLocation` e senza `onLocationRequest` non serve a niente, e
  non si mostra.
- *Sintomo*: l'attribuzione e i comandi coperti dal foglio. → Un foglio dell'app che non dice `state.bottomObscured`: lo
  scrive solo `FluidMapSheet`.

## Come si prova

- `FluidMapCoreTest` (JVM): la proiezione contro i valori di MapLibre, lo schermo e la Terra andata e ritorno anche
  ruotati, il dito che trascina e il pizzico che tiene fermo il punto fra le dita, `show` che mette tutto dentro, la
  bussola per la strada breve, i grappoli che non perdono né raddoppiano niente a nessun livello, deterministici in
  qualunque ordine, che si dividono dove promettono, oltre l'antimeridiano, diecimila in poco tempo, le coordinate scritte
  e da copiare, l'attribuzione, la chiave della cartolina.
- `FluidMapR4LanguageTest` (JVM): le scritte dei nomi nello stile per una lingua italiana e una inglese (le due
  espressioni dei cinque stili di OpenFreeMap del 27/11/2026), i cartelli e le altezze che restano, il testo coi
  segnaposto di una volta, la lingua dal telefono, la copia in cache senza rete e lo stile per indirizzo quando non si
  può riscrivere. `FluidMapR4PostcardLanguageTest` (Robolectric): la cartolina fatta in italiano non torna su un
  telefono in inglese, e quella italiana torna in italiano.
- `FluidMapUiTest` (Robolectric, sul disegno, col dito finto): trascinare (i segnaposto seguono al pixel), pizzicare, il
  doppio tocco; la posizione chiesta, raggiunta e seguita finché il dito la sposta; la bussola; i livelli dal pannello; i
  grappoli che si aprono; la scelta di un segnaposto con TalkBack; l'attribuzione sopra il foglio coi crediti; le azioni
  di TalkBack; la cartolina e il luogo del visore; il movimento ridotto.
- `R36MapRasterLayersTest` (JVM, su uno stile finto severo come MapLibre): il modello e i controlli (anche host e porta
  di http e https), l'ordine sotto le scritte e in cima, l'opacità sul posto, il radar a sei fotogrammi che gira cento
  volte senza rifare una sorgente, le tessere nuove, gli spostamenti minimi, mille liste a caso, lo stile nuovo che li
  riceve tutti, l'errore da cui si riparte, gli strati e le sorgenti solo del motore, la pulizia che prova tutto e
  dimentica solo ciò che ha tolto, il fallimento dello stile una volta per richiesta (lo stile arrivato non lo riarma).
  `R36MapRasterUiTest` (Robolectric, sul disegno): gli strati nella mappa vera di Compose, il tema e lo stile che li
  rimettono, `onStyleLoadFailed` all'app una volta per caricamento, i crediti, un motore scritto prima di R36.
- `R38FW15SurfaceViewportTest`, `R38FW15DotCompassTest`, `R38FW15TopPaddingTest`, `R38FW15MapLongPressTest` (JVM + Robolectric): `Surface` autonoma (`sizePx`/`density`/`reducedMotion`/`renderCount` e gesti senza scritture a mano), `FluidMapUserDot` e `FluidMapCompass` pubblici, `topObscured` simmetrico con `bottomObscured`, `onLoadFailed`/`onMapLongClick` su `FluidMap` e compatibilità binaria.
- `R38FW18RasterNetworkTest` (JVM + Robolectric + MockWebServer): eventi `TileOperation` per sorgente, token bucket per host deterministico senza `Thread.sleep` e thread-safe, override `Cache-Control` (host fuori policy intatti), HTTP 429 tipato con `Retry-After`/`x-ratelimit-*` + backoff e riservatezza R7-C2, recupero dopo errore e reset del gate al rimontaggio.
- `F8p26PlacesHealthUiTest` (galleria, Robolectric): il foglio che torna giù invece di chiudersi, la scheda con «Copia
  coordinate», la posizione simulata, la cartolina che apre la mappa.
- La galleria: «Elementi nuovi › Luoghi e salute» (`mappa`, `mappa-disegno`, `cartolina`, `cartolina-visore`), con
  `--es novita.map texture|surface|disegno` per le misure.

## Dove guardare

| cosa | file |
|---|---|
| la mappa, i segnaposto in posizione, il punto della posizione | `engine-map/.../map/FluidMap.kt` |
| i comandi di vetro, la bussola, i livelli, l'attribuzione | `FluidMapControls.kt` |
| il pallino e il grappolo | `FluidMapMarkers.kt` |
| i grappoli | `FluidMapClusters.kt` |
| punti, camera, proiezione, coordinate | `FluidGeo.kt` |
| lo stato e i voli | `FluidMapState.kt` |
| gli stili, l'attribuzione, il motore, le parole | `FluidMapEngine.kt` |
| MapLibre (superficie, ciclo di vita, cartolina) | `FluidMapLibreEngine.kt` |
| il disegno e i suoi gesti | `FluidSketchMapEngine.kt` |
| gli strati raster dell'app: il modello, i controlli, l'allineamento, la vita dello stile (R36) | `FluidMapRaster.kt` |
| motivi tipati di errore, recupero, eventi di tessera e gate per sorgente (R37/R38) | `FluidMapLoadFailure.kt` |
| policy di rete per host, token bucket OkHttp, `Cache-Control`, HTTP 429 tipato (R38 · FW-18) | `FluidMapNetwork.kt` |
| il foglio, l'host dei modali, la scheda del luogo | `FluidMapSheet.kt` |
| la cartolina, la cache, il luogo del visore | `FluidMapPostcard.kt` |
| la posizione di sistema, le licenze | `FluidMapLocation.kt` |
| le icone (freccia, indicazioni) | `engine-map/icons/icone-map.txt` → `.../map/icons/` |
