<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-glass-tabs.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Le schede adattive di vetro: `FluidGlassTabs`

`FluidGlassTabs` è un selettore a schede **non a tutta larghezza** con pista a capsula e pillola/lente di vetro liquido la cui larghezza si adatta dinamicamente a ogni singola etichetta. Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/controlli.md](../api/controlli.md). Nella galleria apri la scheda **Controlli** (`ControlsTab.kt`).

**Modello mentale in una frase.** Mentre `FluidSegmentedControl` divide tutta la larghezza in parti uguali, `FluidGlassTabs` avvolge il contenuto naturale di ciascuna opzione e anima insieme centro e larghezza della lente di vetro al tocco o trascinando col dito.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| 2–6 schede o viste locali con parole di lunghezza diversa (es. «Giorno», «Settimana», «Trimestre», «Anno»), senza forzare tutta la larghezza | `FluidGlassTabs(options, selected, onSelect, label = { … })` |
| schede compatte in una card o in un pannello secondario, oppure più alte come selettore principale | `size = FluidGlassTabsSize.Compact` (pista 36 dp), `Regular` (40 dp, di serie) o `Large` (48 dp) |
| un'icona accanto a ogni etichetta, oppure un contenuto su misura per ciascuna scheda | `icon = { opzione, scelta -> … }` oppure `content = { opzione, scelta -> … }` (tenendo `label` per TalkBack) |
| 2–4 voci corte che devono riempire tutta la riga con segmenti di larghezza uguale | `FluidSegmentedControl` ([controlli.md](controlli.md)) |
| navigazione principale fra le zone dell'app in fondo allo schermo | `FluidFloatingTabBar` ([barre.md](barre.md)) |
| filtri multipli o indipendenti che possono restare accesi insieme | `FluidChip` ([controlli.md](controlli.md)) |

## Uso

```kotlin
val periodi = listOf("Giorno", "Settimana", "Trimestre", "Anno")
var periodo by remember { mutableStateOf(periodi.first()) }

FluidGlassTabs(
  options = periodi,
  selected = periodo,
  onSelect = { periodo = it },
  size = FluidGlassTabsSize.Regular,
  label = { it },
)
```

Con icone accanto al testo:

```kotlin
FluidGlassTabs(
  options = filtri,
  selected = attivo,
  onSelect = { attivo = it },
  icon = { voce, _ -> FluidIcon(voce.icon, contentDescription = null, size = 16.dp) },
  label = { it.title },
)
```

## Come si comporta

- **Larghezza naturale e scorrimento sicuro.** La pista misura la somma delle larghezze naturali delle schede più `FluidGlassTabsDefaults.TrackPadding` (4 dp per lato) e `FluidGlassTabsDefaults.ItemSpacing` (4 dp fra schede). Se lo spazio del genitore è più stretto (o col testo di sistema al 200%), con `scrollable = true` (di serie) la pista scorre orizzontalmente centrando la scheda scelta senza mai troncare le parole.
- **Altezza minima che cresce col testo.** Le altezze di `FluidGlassTabsSize` (`Compact` 28 dp, `Regular` 32 dp, `Large` 40 dp per la pillola; +8 dp per la pista) sono **minimi**: con il carattere ingrandito al 200% le schede crescono in altezza senza tagliare le lettere.
- **Zero salti al fotogramma zero e fisica della lente.** Un `Layout` dedicato misura il rettangolo reale di tutte le opzioni già al primo frame. Al tocco la pillola anima insieme posizione e larghezza con `FluidMotion.GlassTabsSlide`; trascinando col dito dalla pillola segue il dito con `FluidMotion.GlassTabsDrag` interpolando la larghezza in continuo fra una scheda e la successiva. Durante il viaggio o la pressione la lente di vetro liquido (`LocalFluidGlassModel == FluidGlassModel.Liquid`, API 33+) si gonfia leggermente (+12% in larghezza, +30% in altezza), ingrandisce leggermente (+6%) le etichette che attraversa e taglia nettamente il colore dell'accento lungo il proprio bordo.
- **Riposo, `Classic`, API < 33 e movimento ridotto.** A riposo non anima e non ricattura nulla. Sotto API 33, su `FluidGlassModel.Classic` o con riduzione trasparenze usa una pillola nitida animata in posizione e larghezza col medesimo taglio di colore. Con `LocalFluidMotionPolicy` ridotto salta in modo pulito senza rigonfiamenti né ingrandimento.
- **RTL, TalkBack e aptica.** In RTL l'ordine fisico si specchia (prima scheda a destra) e sia l'interpolazione della pillola sia il bersaglio di scorrimento si ribaltano. Il gruppo usa `selectableGroup`; ogni scheda espone `Role.Tab`, `selected` e `label` (anche quando usi `content`). Al cambio scheda emette aptica tramite `LocalFluidHaptics`.

## Trappole

- **Passare `Modifier.fillMaxWidth()` aspettandosi segmenti uguali.** `FluidGlassTabs` non distribuisce pesi uguali alle opzioni: se vuoi segmenti di larghezza uguale a tutta riga usa `FluidSegmentedControl`.
- **Spegnere `scrollable = false` con molte opzioni o etichette lunghe.** Su telefoni da 360 dp o al 200% di scala testo le schede possono superare la larghezza disponibile: lascia `scrollable = true` di serie salvo rari casi con 2 voci brevissime.
- **Usare `content` lasciando `label` generico o vuoto.** `label` resta obbligatorio perché fornisce il nome accessibile a TalkBack su ogni scheda.

## Cosa è verificato dai test

- `F8p135GlassTabsAndCheckboxTest` (`engine-ui`): larghezza naturale della pista, specchiatura esatta RTL, interpolazione continua della larghezza tra schede strette e larghe, hit-testing, rigonfiamento e ingrandimento della lente azzerati in `reducedMotion`, scorrimento centrato LTR/RTL e token `FluidMotion.GlassTabsSlide` / `GlassTabsDrag` / `GlassTabsPress`.
- `F8p135GlassTabsAndCheckboxUiTest` (`sample`): avvolgimento naturale rispetto a `FluidSegmentedControl`, posa esatta al fotogramma zero, animazione combinata centro + larghezza al tocco e al trascinamento, RTL, scala testo 200%, `reducedMotion`, ripiego `Classic` e semantica `Role.Tab`.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidGlassTabs.kt` — `FluidGlassTabs`, `FluidGlassTabsSize`, `FluidGlassTabsDefaults`.
- `sample/.../ControlsTab.kt` — dimostrazione interattiva nella galleria.
