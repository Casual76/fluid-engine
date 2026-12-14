<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-expandable-search.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# La ricerca espandibile: `FluidExpandableSearch`

`FluidExpandableSearch` è una barra di ricerca che, al crescere dei risultati o dei filtri, espande verso il basso il proprio **unico corpo di vetro liquido AGSL (`GlassBody8`)** invece di aprire una card separata sotto il campo. Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/barre.md](../api/barre.md).

**Modello mentale in una frase.** A riposo è una capsula di ricerca da 52 dp; quando si espande, la stessa lastra di vetro si distende verso il basso con raggio continuo da 28 dp accogliendo separatore, chip filtro e risultati senza mai creare vetro-su-vetro.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| ricerca rapida in pagina con lista di risultati e chip categoria dentro un solo contenitore di vetro | `FluidExpandableSearch(query, onQueryChange, results, onResultClick, categories, …)` |
| stessa espansione in un solo corpo di vetro, ma con layout personalizzato per chip e risultati | l'overload a slot `FluidExpandableSearch(query, onQueryChange, expanded, chips = { … }, results = { … })` |
| aggiungere risultati espandibili a un `FluidSearchField` esistente senza cambiare componente | `FluidSearchField(…, resultsExpanded = …, resultsChips = …, resultsContent = { … })` |
| una ricerca nella barra della schermata che filtra l'intera lista della pagina | la ricerca di `FluidScreen` / `toolbar` ([toolbar.md](toolbar.md), [barre.md](barre.md)) |
| un foglio modale di scelta su elenchi lunghi raggruppati (es. 380 formati, lingue) | `FluidSearchPickerSheet` ([menu-modali.md](menu-modali.md)), che riusa `FluidSearchResultItem` e `FluidSearchCategory` |

## Uso

Forma pronta con lista di `FluidSearchResultItem` e chip `FluidSearchCategory`:

```kotlin
var query by remember { mutableStateOf("") }
var categoria by remember { mutableStateOf<String?>(null) }

val categorie = listOf(
  FluidSearchCategory("note", "Note"),
  FluidSearchCategory("file", "File"),
)
val risultati = listOf(
  FluidSearchResultItem("1", "Note di progetto", "Aggiornate 5 min fa", categoryId = "note"),
  FluidSearchResultItem("2", "Bilancio.pdf", "Archivio locale", categoryId = "file"),
)

FluidExpandableSearch(
  query = query,
  onQueryChange = { query = it },
  results = risultati,
  onResultClick = { voce -> /* apri voce */ },
  categories = categorie,
  selectedCategoryId = categoria,
  onCategorySelect = { categoria = it },
  placeholder = "Cerca ovunque",
)
```

Forma a slot quando l'app disegna il proprio contenuto dei risultati:

```kotlin
FluidExpandableSearch(
  query = query,
  onQueryChange = { query = it },
  expanded = query.isNotBlank(),
  placeholder = "Cerca nei documenti",
  chips = { /* chip opzionali senza vetro annidato */ },
) {
  Column {
    /* righe dei risultati */
  }
}
```

## Come si comporta

- **Un solo corpo di vetro continuo.** Palco vetro (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`) e contenuto sono fratelli nello stesso `Layout`: zero vetro-su-vetro e zero ricatture extra del fondale a riposo. A barra chiusa (`FluidExpandableSearchDefaults.HeaderMinHeight`, 52 dp) il raggio `FluidExpandableSearchDefaults.CornerRadius` (28 dp) si arresta a 26 dp formando una capsula piena; quando il corpo cresce verso il basso distende curve continue da `ContinuousCornerShape(28.dp)`.
- **Goccia `×` staccabile.** Con `clearDroplet = true` (di serie), appena entra del testo una goccia circolare `×` (diametro massimo `FluidExpandableSearchDefaults.MaxDropletDiameter`, 52 dp) si stacca a lato della testata attraversando il ponte liquido smooth-minimum del campo SDF e si rifonde allo svuotamento, specchiata in RTL e con bersaglio tattile ≥ 48 dp.
- **Molle `quick` senza rimbalzo.** L'altezza si apre in ~250 ms (`dampingRatio = 1.0`) e si richiude in ~200 ms. L'opacità del contenuto entra dopo l'avvio dell'espansione e si ritira prima della chiusura, così nessuna lettera viene tagliata a metà dal bordo del vetro. Durante i ~200 ms di chiusura l'overload a lista trattiene gli ultimi risultati mostrati per un rientro pulito.
- **Chip filtro e risultati interni.** I chip e le righe (`FluidExpandableSearchDefaults.ResultRowMinHeight`, 48 dp; `ResultRowRadius`, 16 dp) sono superfici tonali pulite senza vetro annidato, separate dalla testata da un `FluidHairline` con rientro `DividerHorizontalInset` (16 dp). La selezione di un chip emette `FluidHapticEvent.Tick` e un lieve rimbalzo elastico (piatto con `reducedMotion`). Oltre `maxResultsHeight` (`FluidExpandableSearchDefaults.MaxResultsHeight`, 320 dp di serie) il pannello risultati scorre verticalmente.
- **Movimento ridotto, scala testo 200% e fuoco.** Con `LocalFluidMotionPolicy` ridotto l'altezza scatta in un fotogramma senza animazioni né rimbalzi. Al 200% di scala del testo il corpo resta contenuto entro la larghezza dello schermo e le righe restano cliccabili. `autoFocus` è `false` di serie (regola del fuoco: la tastiera non si apre da sola all'ingresso in pagina).
- **Integrazione con `FluidSearchField`.** Passando `resultsContent` a `FluidSearchField` (senza gettoni, navigazione in pagina o `LocalFluidSearchTabSurface`), `FluidSearchField` delega automaticamente allo stesso motore espandibile.

## Trappole

- **Mettere componenti di vetro dentro `chips` o `results`.** Dentro `FluidExpandableSearch` sei già sopra una lastra `GlassBody8`: usa superfici tonali opache, mai `FluidChip` o card di vetro annidate.
- **Lasciare `autoFocus = true` in una pagina normale.** Di serie è `false`: accendilo solo quando la schermata è una vista di ricerca aperta esplicitamente dall'utente.
- **Dimenticare `onCategorySelect` quando passi `categories`.** La striscia di chip categoria viene mostrata solo quando `categories` non è vuota **e** `onCategorySelect != null`; toccare la categoria già selezionata passa `null` per togliere il filtro.

## Cosa è verificato dai test

- `F8p142InputDropletAndExpandableSearchTest` (`engine-ui`): lastra singola AGSL da 28 dp, molle criticamente smorzate (250 ms apertura, 200 ms chiusura), dissolvenza anti-ritaglio lettere, goccia `×` con ponte liquido e RTL, rimbalzo chip filtro e compatibilità binaria di `FluidSearchField`.
- `F8p142InputAndExpandableSearchUiTest` (`sample`): crescita verso il basso in un solo corpo di vetro, filtro per categoria, selezione risultato, goccia `×` ≥ 48 dp, aptica `Tick`, `reducedMotion`, scala testo 200%, overload `FluidSearchField(resultsContent = …)` e **0 ricatture extra a riposo** su `FluidGlassDiagnostics`.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidExpandableSearch.kt` — `FluidExpandableSearch`, `FluidExpandableSearchDefaults`, `FluidSearchCategory`, `FluidSearchResultItem`.
- `engine-ui/.../ui/fluid/FluidSearchField.kt` — delega `resultsExpanded` / `resultsContent` verso lo stesso motore.
