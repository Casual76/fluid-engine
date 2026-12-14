<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-select.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Il selettore a tendina: `FluidSelect`

`FluidSelect` è un selettore a tendina in vero vetro liquido AGSL (`GlassBody8`, `fluidPhysicsSurfaceInked` + `PhysicsPlaneShape` a due lastre: trigger e pannello a tendina) con fisica elastica a tre molle accoppiate (`open`, ponte liquido e contraccolpo bilaterale). Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/controlli.md](../api/controlli.md).

**Modello mentale in una frase.** L'app dà opzioni, valore scelto e callback; `FluidSelect` gestisce il campo SDF condiviso fra trigger e tendina, il flip automatico verso l'alto vicino al fondo schermo, la semantica TalkBack e il movimento ridotto. Per avere rifrazione ottica dal vivo della pagina sottostante serve avvolgere la schermata in `FluidSelectHost`.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| scegliere una voce da una lista corta o media (4–12 voci) dentro un modulo o una pagina impostazioni | `FluidSelect(options, selected, onSelect, label, placeholder)` con `FluidSelectOption` |
| passare una lista semplice di stringhe | l'overload rapido `FluidSelect(options: List<String>, selected, onSelect)` |
| rifrazione dal vivo della pagina dietro la tendina (stessa finestra e stesso `GlassBackdropState`) | `FluidSelectHost` alla radice della schermata, attorno al contenuto |
| una scelta esclusiva fra 2–4 voci corte sempre in vista | [FluidSegmentedControl](controlli.md) o [FluidGlassTabs](fluid-glass-tabs.md) |
| un menu di azioni (non una scelta di stato) che nasce da un tasto | `FluidMorphMenuButton` ([menu-liquidi.md](menu-liquidi.md)) |
| scegliere una voce da elenchi molto lunghi (decine o centinaia di voci) con ricerca e gruppi | `FluidSearchPickerSheet` ([menu-modali.md](menu-modali.md)) |

## Con e senza `FluidSelectHost`

Questa è la differenza più importante del componente e conviene sceglierla consapevolmente:

| aspetto | **Con `FluidSelectHost`** (consigliato) | **Senza `FluidSelectHost`** (standalone) |
|---|---|---|
| finestra della tendina | disegnata nell'overlay dello stesso `Box` dell'host, **nella stessa finestra** della schermata | montata in una **`Popup` Android separata** (`focusable = true, clippingEnabled = false`) |
| rifrazione ottica del vetro | condivide il `GlassBackdropState` reale (`backdrop`, `currentCanvasBackdrop()` o `currentGlassBackdrop()`): rifrange dal vivo la pagina sottostante | Android HWUI non condivide il `LayerBackdrop` fra finestre diverse: usa `rememberEmptyGlassBackdrop()`. Restano attivi lo shader `GlassBody8`, il ponte liquido smooth-minimum, il bordo speculare e l'ombra, **senza rifrazione della pagina dietro** |
| tasto Indietro e ordine overlay | `BackHandler` nello stesso albero dell'host; la tendina resta sopra tutto il contenuto dentro `FluidSelectHost` | gestione di chiusura della `Popup` di piattaforma; la finestra `Popup` può stare sopra altre barre della finestra principale |
| prove UI Compose | tutti i nodi vivono nella stessa finestra dell'attività | le opzioni compaiono in una finestra `Popup` separata (rilevante per i matcher per finestra) |

Regola pratica: in una schermata dell'app metti `FluidSelectHost` alla radice (o attorno al contenuto della pagina, sopra la sorgente del `GlassBackdropState`) così ogni `FluidSelect` interno riceve `LocalFluidSelectHost` e rifrange dal vivo; lo standalone senza host serve solo per un inserimento rapido o dentro una finestra già isolata dove la rifrazione del fondo non serve.

## Uso

```kotlin
val opzioni = listOf(
  FluidSelectOption("auto", "Automatico", supportingText = "Segue il sistema"),
  FluidSelectOption("chiaro", "Chiaro", supportingText = "Superfici luminose"),
  FluidSelectOption("scuro", "Scuro", supportingText = "Contrasto riposante"),
)
var tema by remember { mutableStateOf("auto") }

FluidSelectHost(modifier = Modifier.fillMaxSize()) {
  FluidSelect(
    options = opzioni,
    selected = tema,
    onSelect = { tema = it },
    label = "Aspetto",
    placeholder = "Scegli una modalità",
    modifier = Modifier.fillMaxWidth(),
  )
}
```

Per liste di sole stringhe esiste la forma breve:

```kotlin
FluidSelect(
  options = listOf("Chiaro", "Scuro", "Sistema"),
  selected = scelta,
  onSelect = { scelta = it },
  label = "Tema",
)
```

## Come si comporta

- **Apertura e chiusura su campo SDF unico (`GlassBody8`).** A riposo chiuso il trigger è una sola lastra di vetro (nessuna protuberanza residua). In apertura (~420 ms) la tendina nasce da dentro il trigger, si stacca con un ponte liquido smooth-minimum mentre il trigger cede verso di lei, spezza il collo con un leggero contraccolpo bilaterale e si posa a `FluidSelectDefaults.DropdownGap` (12 dp) con angoli continui `FluidSelectDefaults.DropdownCornerRadius` (20 dp). In chiusura (~320 ms) le righe svaniscono per prime (~120 ms) così non si tagliano lettere a metà, poi la tendina risale e rientra pulita nel trigger.
- **Flip automatico e margini.** Se sotto il trigger non c'è spazio sufficiente entro `FluidSelectDefaults.ScreenMargin` (16 dp), la tendina si capovolge verso l'alto specchiando anche il ponte liquido e il contraccolpo. La larghezza minima è `FluidSelectDefaults.MinDropdownWidth` (160 dp); in RTL la tendina si allinea al bordo destro del trigger.
- **Altezza, testo grande e scorrimento.** Il trigger ha altezza minima `FluidSelectDefaults.TriggerMinHeight` (48 dp) e ogni opzione `FluidSelectDefaults.OptionMinHeight` (44 dp), ma entrambi crescono liberamente al 200% di scala del testo. Oltre `maxDropdownHeight` (`FluidSelectDefaults.MaxDropdownHeight`, 288 dp di serie) la tendina scorre verticalmente.
- **Voci disabilitate e contrasto.** Una `FluidSelectOption(enabled = false)` appare attenuata e ignora i tocchi. Etichette, segnaposto, testi secondari e spunta selezionata garantiscono contrasto WCAG ≥ 4,5:1 in chiaro, scuro e con riduzione trasparenze.
- **Movimento ridotto e ripiego.** Con `LocalFluidMotionPolicy` ridotto l'apertura usa una breve dissolvenza (~75 ms) senza ponte liquido, contraccolpo né deformazione. Sotto API 33 o con `FluidGlassModel.Classic` mantiene un ripiego pulito coerente col tema.
- **TalkBack e aptica.** Il trigger espone `Role.DropdownList` con nome e stato espanso/chiuso (mai duplicato dallo specchio visivo durante l'animazione); le opzioni espongono `Role.RadioButton` con stato selezionato. Con `haptics = true` (di serie) emette `FluidHapticEvent.Open` all'apertura e `FluidHapticEvent.Tap` alla scelta.

## Trappole

- **Dimenticare `FluidSelectHost` aspettandosi rifrazione live.** Senza host il componente funziona comunque, ma la tendina vive in una `Popup` con `rememberEmptyGlassBackdrop()` e non rifrange i colori della pagina sotto.
- **Mettere `FluidSelectHost` dentro un contenitore più piccolo della schermata.** La tendina si posiziona e si ritaglia nei limiti dell'host: mettilo alla radice della pagina, non dentro una singola riga o card.
- **Usarlo per centinaia di elementi.** Oltre una decina di voci la tendina diventa scomoda: passa a `FluidSearchPickerSheet` ([menu-modali.md](menu-modali.md)).
- **Disabilitare mentre è aperto.** Se `enabled` passa a `false` a tendina aperta, `FluidSelect` si richiude in modo pulito senza lasciare overlay appesi.

## Cosa è verificato dai test

- `F8p145SelectAndGlassBadgeTest` (`engine-ui`): campo SDF a 1 e 2 lastre, zero protuberanza a inizio apertura e fine chiusura, ponte liquido concavo, contraccolpo bilaterale, flip verso l'alto, movimento ridotto, freccina simmetrica, margini/RTL, contrasto WCAG ≥ 4,5:1 e compatibilità sorgente.
- `F8p145SelectAndBadgeUiTest` (`sample`): apertura, selezione, voci disabilitate e chiusura sia con `FluidSelectHost` sia standalone (`Popup`), nodo `Role.DropdownList` unico, flip verso l'alto, RTL, `reducedMotion` e scala testo 100%/200% in chiaro e scuro.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidSelect.kt` — `FluidSelect`, `FluidSelectOption`, `FluidSelectDefaults`, `FluidSelectHost`, `FluidSelectHostState`, `LocalFluidSelectHost` e fisica SDF.
