<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-sweep-host.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# L'onda rifrattiva sulla schermata: `FluidSweepHost`

`FluidSweepHost` avvolge una schermata o un contenitore per animare un'onda ampia di rifrazione AGSL e luce atmosferica (`FluidSweepShader.kt`) nata dal tasto premuto (`Modifier.fluidSweepOrigin`) o da un bordo/punto dello schermo, pilotata da `FluidSweepController`. Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/movimento.md](../api/movimento.md).

**Modello mentale in una frase.** A riposo (`FluidSweepPhase.Idle`) costa zero e non intercetta tocchi; quando lanci `trigger` / `triggerFromButton` / `sweep`, un'onda vellutata attraversa la schermata senza scalare mai i nodi di vetro interni.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un'onda luminosa e rifrattiva sull'intera schermata quando l'utente completa un'azione o preme un tasto CTA | `FluidSweepHost(controller = rememberFluidSweepController()) { … }` + `Modifier.fluidSweepOrigin()` sul tasto |
| coordinare l'onda con un'operazione breve in sospensione (`holdUntil`) e cambiare vista al 50% (`onMidpoint`) | `controller.sweep(…)` o `controller.sweepFromButton(holdUntil = { … }, onMidpoint = { … })` |
| accompagnare l'onda con una conferma a tutto schermo e medaglione di vetro | [FluidFullScreenConfirmation](fluid-full-screen-confirmation.md) dentro `FluidSweepHost` |
| scambiare due facce di una singola scheda con una lente di distorsione | `FluidDistortionWave` ([distortion-wave.md](distortion-wave.md)) |

## Uso

```kotlin
val sweep = rememberFluidSweepController()

FluidSweepHost(controller = sweep) {
  Box(Modifier.fillMaxSize()) {
    /* Contenuto della schermata */
    FluidButton(
      text = "Sincronizza",
      onClick = {
        sweep.triggerFromButton(
          palette = FluidSweepPalette.Ocean,
          onFinished = { /* aggiornamento completato */ },
        )
      },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(20.dp)
        .fluidSweepOrigin(),
    )
  }
}
```

Per l'uso in sospensione con attesa di un lavoro breve:

```kotlin
scope.launch {
  sweep.sweepFromButton(
    palette = FluidSweepPalette.Emerald,
    holdUntil = { salvaSulServer() },
    onMidpoint = { mostraStatoAggiornato() },
  )
}
```

## Come si comporta

- **Inclinazione della pagina spenta di serie e zero scala (R38 · FY-60 / D2).** `enablePageLean` vale **`false` di serie**: la pagina resta ferma mentre l'onda la attraversa. Se un'app sceglie di attivarlo esplicitamente (`enablePageLean = true`), il lean applica **soltanto uno spostamento morbido** (`translationX` / `translationY` fino a `FluidSweepDefaults.MaxLeanShiftDp`, 9 dp) verso l'origine e **mai nessuna scala** (`scaleX = 1f`, `scaleY = 1f`, `FluidSweepDefaults.MinLeanScale = 1f`), nel rispetto della regola del vetro «mai scalare un nodo di vetro da un antenato» ([../regole.md](../regole.md)).
- **Partenza fisica dal tasto (`Modifier.fluidSweepOrigin`).** `FluidSweepHost` fornisce `LocalFluidSweepController`: basta aggiungere `Modifier.fluidSweepOrigin()` su qualsiasi tasto nel sottoalbero per misurarne la sagoma, registrare il tocco senza consumare l'evento e far partire `triggerFromButton` / `sweepFromButton` (e `FluidFullScreenConfirmation`) esattamente da quel rettangolo (`FluidSweepOrigin.FromButton`). Esistono anche le origini da bordo (`Top`, `Bottom`, `Start`, `End`, specchiate in RTL) e radiale (`Center`, `FluidSweepOrigin.fromOffset`).
- **Palette.** `FluidSweepPalette` offre `Iris`, `Emerald`, `Ocean`, `Sunset`, `Mono`, `Custom` e `FluidSweepPalette.fromAccent(Color)` (che deriva tinte armoniche e diffusione prismatica in OKLCH per chiaro e scuro).
- **Resa GPU, ripiego e costo a riposo.** Su Android 13+ (API 33+) accelerato e con shader accettato dalla sonda (`FluidSweepShaderBridge.isUsable`, famiglia `GlassWarmFamily.Sweep` in `GlassFieldHealth`), applica lo shader AGSL come singolo `RenderEffect` (rifrazione `FluidSweepDefaults.RefractionDp`, dispersione `DispersionDp`). Su API < 33, renderer software o rifiuto dello shader disegna automaticamente un'onda Canvas atmosferica diffusa coerente. In `FluidSweepPhase.Idle` non applica alcun `RenderEffect` né overlay.
- **Ciclo di vita e movimento ridotto.** Fasi: `Idle` → `Anticipating` (`AnticipateMs`, 110 ms) → `Holding` (solo con `holdUntil`) → `Sweeping` (`DurationMs`, 820 ms, invoca `onMidpoint` una volta al 50%) → `Settling` → `Idle` (invoca `onFinished`). `cancel()` interrompe subito senza chiamare callback pendenti. Con `LocalFluidMotionPolicy` ridotto disattiva traslazione e distorsione, esegue un breve bagliore statico (`ReducedMotionDurationMs`, 280 ms) e mantiene intatti `holdUntil`, `onMidpoint` e `onFinished`.

## Trappole

- **Chiamare `controller.trigger(…)` su un `FluidSweepController` costruito a mano senza scope.** Usa sempre `rememberFluidSweepController()` in composizione.
- **Usare `FluidSweepHost` come transizione fra schermate.** La navigazione fra pagine resta quella opaca di `FluidNavHost` ([pagine.md](pagine.md)); l'onda serve per feedback e momenti di conferma sulla stessa pagina.
- **Aspettarsi che `enablePageLean = true` rimpicciolisca la pagina.** Dalla R38 (decisione D2) `enablePageLean` è spento di serie e, anche da acceso, trasla soltanto senza mai applicare scala agli antenati del vetro.

## Cosa è verificato dai test

- `F8p146SweepAndConfirmationTest` (`engine-ui`): avanzamento monotono del fronte d'onda su tutte le origini inclusa `FromButton` e RTL, curve di anticipazione/inviluppo, palette e `fromAccent`, ciclo completo di `FluidSweepController` (`holdUntil`, `onMidpoint`, `onFinished`, `cancel`, `reducedMotion`), registrazione shader in `GlassFieldHealth` e ripiego su rifiuto.
- `R38FY60SweepLeanTest` (`engine-ui`) e `R38FY60SweepLeanUiTest` (`sample`): `enablePageLean = false` di serie, `scale == 1f` su tutte le origini/fasi/progressi anche con `enablePageLean = true`, traslazione direzionale rispettata e azzerata in `Idle` e `reducedMotion`.
- `F8p146SweepAndConfirmationUiTest` (`sample`): cattura reale del tasto con `Modifier.fluidSweepOrigin()`, pixel visibili su `FromButton` e `Top`, rilascio completo degli input dopo la fine dell'onda e `reducedMotion`.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidSweep.kt` — `FluidSweepHost`, `FluidSweepController`, `rememberFluidSweepController`, `LocalFluidSweepController`, `Modifier.fluidSweepOrigin`, `FluidSweepOrigin`, `FluidSweepPalette`, `FluidSweepPhase`, `FluidSweepDefaults`.
- `engine-ui/.../ui/glass/field/FluidSweepShader.kt` — sorgente AGSL e `FluidSweepShaderBridge`.
