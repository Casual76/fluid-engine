<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-droplet-action-button.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Il tasto d'azione a goccia: `FluidDropletActionButton`

`FluidDropletActionButton` è un tasto d'azione asincrona con **goccia laterale di vetro liquido che si fonde e si separa dal corpo** attraverso un unico campo SDF AGSL (`GlassBody8`, `fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`). Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid.action`. Catalogo delle firme: [../api/barre.md](../api/barre.md).

**Modello mentale in una frase.** Lo stato dell'azione (`FluidActionState`) resta dell'app; il tasto traduce `Idle`, `Working`, `Succeeded` e `Failed` in un solo gesto continuo di fusione, rotazione dello spinner a zero ricatture, spunta progressiva e eventuale riseparazione.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un tasto CTA asincrono con goccia laterale staccata che si fonde al tocco e mostra lavoro/esito | `FluidDropletActionButton(label, state, onClick, pendingLabel, successLabel, errorLabel)` |
| ereditare automaticamente le parole localizzate di un `FluidActionPreset` (`Send`, `Save`, `Download`, …) | l'overload `FluidDropletActionButton(preset, state, onClick)` |
| attivare la goccia da una chiamata esistente di `FluidActionButton` senza cambiare import | `FluidActionButton(preset, state, onClick, label = "…", droplet = true)` |
| un tasto asincrono compatto senza goccia separata (es. dentro una barra o una riga) | `FluidActionButton` classico ([elementi-dinamici.md](elementi-dinamici.md)) |
| un pulsante semplice sincrono senza stati di avanzamento | `FluidButton` o `FluidGlassButton` ([controlli.md](controlli.md)) |

## Uso

```kotlin
var stato by remember { mutableStateOf<FluidActionState>(FluidActionState.Idle) }

FluidDropletActionButton(
  label = "Inizia il collegamento",
  pendingLabel = "Collegamento in corso…",
  successLabel = "Collegato",
  errorLabel = "Riprova",
  state = stato,
  onClick = { avviaCollegamento() },
  resetAfterMillis = 2_000L,
  onReset = { stato = FluidActionState.Idle },
  style = FluidGlassButtonStyle.Prominent,
)
```

Con `FluidActionPreset` (parole di serie da `LocalFluidActionLabels`):

```kotlin
FluidDropletActionButton(
  preset = FluidActionPreset.Send,
  state = runner.state,
  onClick = { runner.run { invia() } },
  icon = FluidIcons.Send,
)
```

## Come si comporta

- **Quattro fasi in un solo campo SDF.**
  - `Idle`: capsula di vetro con `label` e goccia circolare separata con `icon` (di serie `FluidIcons.ArrowForward`, specchiata in RTL).
  - `Working`: la goccia attraversa il varco con ponte liquido smooth-minimum e si fonde in una capsula unica; l'etichetta sfuma in 250 ms verso `pendingLabel` e lo spinner (indeterminato oppure arco determinato da `FluidActionState.Working { progress }`) ruota isolato dal vetro con **0 ricatture del fondale a regime**. I tocchi vengono assorbiti finché l'azione è in corso.
  - `Succeeded`: resta fuso; la spunta si disegna progressivamente (~480 ms) su `successLabel` con un unico leggero respiro del vetro e aptica `FluidHapticEvent.Success`. Resta bloccato finché l'app cambia `state`, cambia `resetKey` o scade `resetAfterMillis` (che richiama `onReset` e risepara la goccia).
  - `Failed` (o `Cancelled`): la goccia si risepara con molla elastica morbida, emette `FluidHapticEvent.Error` (o `Close`), mostra `errorLabel` e torna subito cliccabile per riprovare.
- **A capo pulito e crescita verticale (R38 · FY-61).** Quando l'etichetta entra su una sola riga (caso tipico al 100%) la geometria resta la capsula classica alta `40 / 48 / 54 dp` per `FluidGlassSize.Compact / Regular / Large`. Su schermi stretti (360 dp) o con il testo di sistema al **200%**, l'etichetta va a capo in modo pulito (`softWrap = true`, senza ellissi né troncamento) e la capsula cresce in altezza mantenendo il minimo di taglia (almeno 48 dp di bersaglio tattile) e la goccia circolare centrata verticalmente, sia in LTR sia in RTL.
- **Stili e inchiostro.** Supporta `FluidGlassButtonStyle` (`Glass`, `Prominent`, `Clear`, `Filled(…)`) e `LocalFluidGlassButtonStyle` / `LocalFluidGlassSize`; su `Filled(…)` disegna la stessa sagoma a due pezzi e il ponte liquido senza vetro.
- **TalkBack e movimento ridotto.** Un solo nodo accessibile `Role.Button` con nome dell'etichetta corrente, `LiveRegionMode.Polite` fuori da `Idle`, `stateDescription` per avanzamento (a passi del 25% o in pausa) ed esito, e `disabled` mentre non accetta tocchi. Con `LocalFluidMotionPolicy` ridotto la fusione, lo scambio d'etichetta e la spunta scattano senza molle né sfocatura.

## Trappole

- **Dimenticare `onReset` quando usi `resetAfterMillis` o `resetKey`.** Il tasto risepara visivamente la goccia tornando in `Idle`, ma lo stato dell'app (`runner` o `ViewModel`) va riallineato dentro `onReset` per evitare desincronizzazioni al cambio configurazione.
- **Passare `backdrop` sbagliato dentro una pagina con canvas ambientale.** Di serie usa `currentCanvasBackdrop() ?: currentGlassBackdrop()`: lascia il default salvo che il tasto stia su un fondale dedicato registrato a mano.
- **Creare uno stato nuovo dentro il bottone.** Il componente non gestisce la coroutine dell'operazione: passa sempre `FluidActionState` da `rememberFluidActionRunner` o dal `ViewModel`.

## Cosa è verificato dai test

- `F8p143DropletActionButtonTest` (`engine-ui`): campo SDF a riposo/fusione/separazione, ponte liquido senza rigonfiamento sui fianchi, lastra singola fusa, specchiatura RTL, respiro su `Succeeded`, macchina di fase, aptica, semantica TalkBack e compatibilità degli overload di `FluidActionButton`.
- `F8p143DropletActionButtonUiTest` (`sample`): ciclo completo `Idle → Working → Succeeded → resetKey → Failed → resetAfterMillis`, **0 ricatture del vetro** durante spinner indeterminato e progresso determinato, `reducedMotion` e scena autonoma `F8p143DropletActionScene`.
- `R38FY61DropletWrapTest` (`sample`): a 360 dp e `fontScale = 2.0f` (LTR e RTL) l'etichetta lunga «Inizia il collegamento» va a capo senza overflow né ellissi con altezza > 48 dp, e a 100% mantiene la geometria a riga singola da 48 dp.

## Dove guardare

- `engine-ui/.../ui/fluid/action/FluidDropletActionButton.kt` — `FluidDropletActionButton`, geometria SDF e rendering.
- `engine-ui/.../ui/fluid/action/FluidActionButton.kt` — overload `FluidActionButton(..., droplet = true)`.
- `sample/.../novita/F8p143DropletActionScenes.kt` — scena autonoma `F8p143DropletActionScene`.
