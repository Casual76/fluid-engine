<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-full-screen-confirmation.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# La conferma a tutto schermo: `FluidFullScreenConfirmation`

`FluidFullScreenConfirmation` mostra una conferma a tutto schermo costruita sopra l'onda di [FluidSweepHost](fluid-sweep-host.md), con rivelazione radiale del fondale vitreo atmosferico, medaglione centrale in vero vetro liquido AGSL (`GlassBody8`, `fluidPhysicsSurfaceInked`), spunta o icona disegnata progressivamente, tipografia a messa a fuoco soffice e aptica sincronizzata. Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/movimento.md](../api/movimento.md).

**Modello mentale in una frase.** Si appoggia sopra la pagina come ultimo figlio di un `Box(Modifier.fillMaxSize())` (come `FluidCelebration`): quando `visible` diventa `true` parte dal tasto premuto (se c'è un `FluidSweepHost` con `Modifier.fluidSweepOrigin`), annuncia l'esito a TalkBack e si chiude da sola o su azione/tocco.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| confermare un traguardo importante a tutto schermo (invio riuscito, accesso verificato, collegamento completato) | `FluidFullScreenConfirmation(visible, title, onDismiss, subtitle, preset)` |
| lanciarla in modo imperativo da una callback senza gestire più `mutableStateOf` | `rememberFluidConfirmationState()` + `state.show(…)` o `state.showFromButton(…)` + `FluidFullScreenConfirmation(state)` |
| far partire l'onda fisicamente dal tasto appena premuto dall'utente | metti la pagina dentro `FluidSweepHost` e aggiungi `Modifier.fluidSweepOrigin()` sul tasto CTA |
| una festa leggera a coriandoli senza oscurare la pagina | `FluidCelebration` ([festa-e-simboli.md](festa-e-simboli.md)) |
| chiedere all'utente conferma **prima** di un'azione distruttiva | `FluidConfirmationDialog` ([menu-modali.md](menu-modali.md)) |

## Uso

Forma dichiarativa collegata a `FluidSweepHost` e `Modifier.fluidSweepOrigin`:

```kotlin
val sweep = rememberFluidSweepController()
var confermato by remember { mutableStateOf(false) }

FluidSweepHost(controller = sweep) {
  Box(Modifier.fillMaxSize()) {
    /* Pagina dell'app: il tasto CTA porta Modifier.fluidSweepOrigin() */
    FluidButton(
      text = "Conferma e invia",
      onClick = { confermato = true },
      modifier = Modifier.align(Alignment.BottomCenter).fluidSweepOrigin(),
    )

    FluidFullScreenConfirmation(
      visible = confermato,
      title = "Pagamento confermato",
      subtitle = "Ricevuta salvata nel tuo archivio.",
      preset = FluidConfirmationPreset.Success,
      onDismiss = { confermato = false },
    )
  }
}
```

Forma imperativa con `FluidConfirmationState` e pulsante d'azione esplicito (niente auto-chiusura finché l'utente non tocca):

```kotlin
val conferma = rememberFluidConfirmationState()
/* in callback: */
conferma.show(
  title = "Accesso verificato",
  subtitle = "Dispositivo riconosciuto in sicurezza.",
  preset = FluidConfirmationPreset.SignedIn,
  actionLabel = "Continua",
  onAction = { vaiAllaHome() },
)
/* nell'overlay del Box radice: */
FluidFullScreenConfirmation(state = conferma)
```

## Come si comporta

- **Preset pronti e `Custom`.** `FluidConfirmationPreset` offre `Success` (spunta, `Emerald`), `Sent` (aeroplanino, `Ocean`), `Saved` (segnalibro con spunta, `Emerald`), `SignedIn` e `Verified` (scudo con spunta, `Iris`), più `Custom(icon, palette, origin, haptic, drawCheckmark)` e `iconContent` per glifi su misura. Tutti garantiscono contrasto WCAG ≥ 4,5:1 per titolo, sottotitolo, icona nel medaglione e pulsante azione in chiaro, scuro e AMOLED.
- **Origine dell'onda e regola del vetro (R38 · FY-60 / D2).** Priorità dell'origine: `sweepOrigin` esplicito → `activeSweepController.lastButtonOrigin` (catturato da `Modifier.fluidSweepOrigin`) → `preset.defaultOrigin` (`FluidSweepOrigin.DefaultBottomButton`). Se vive dentro un `FluidSweepHost`, lancia l'onda AGSL sulla pagina sottostante; l'inclinazione della pagina (`enablePageLean`) di `FluidSweepHost` è **spenta di serie** e, se attivata esplicitamente dall'app, applica solo spostamento senza mai scalare la pagina né i suoi nodi di vetro. Anche il medaglione centrale (`FluidConfirmationDefaults.MedallionSizeDp`, 104 dp) anima la propria elasticità dentro la geometria SDF `FluidForm.Slab`, mai scalando il nodo di vetro da un antenato.
- **Auto-chiusura, `actionLabel` e Indietro.** Senza `actionLabel`, `holdDurationMs` vale `FluidConfirmationDefaults.DefaultHoldDurationMs` (1 100 ms) dopo l'ingresso e poi chiude con uscita morbida chiamando `onDismiss`. Quando `actionLabel` è valorizzato, `holdDurationMs` è `null` di serie (resta aperta finché l'utente tocca il pulsante, il fondo o Indietro). `BackHandler` intercetta Indietro mentre `visible == true`.
- **TalkBack e strato `dismissOnTap` (R38 · FY-62).** Il blocco titolo/sottotitolo espone `LiveRegionMode.Polite` e `contentDescription` completo (o personalizzato tramite `contentDescription`), separato dal pulsante azione (`Role.Button`, bersaglio ≥ 48 dp). Quando `dismissOnTap = true` (di serie), uno strato fratello dedicato a tutto schermo dietro i contenuti **non è mai un nodo anonimo per TalkBack** e non inghiotte `iconContent`, lo scorrimento né annida il pulsante azione: espone `onClickLabel` e `contentDescription` localizzati («Chiudi» in italiano, «Dismiss» in inglese, dalle risorse del componente) e l'azione semantica `Dismiss`. Con `dismissOnTap = false` lo strato di chiusura non viene montato e non compare alcuna etichetta o azione cliccabile sul fondo.
- **Movimento ridotto e testo al 200%.** Con `LocalFluidMotionPolicy` ridotto salta onda, sfocatura e scala elastica, usando una dissolvenza breve (`FluidConfirmationDefaults.ReducedFadeMs`, 140 ms) con spunta già completa. La colonna del contenuto scorre verticalmente e rispetta `safeDrawingPadding`, così titolo, sottotitolo e azione restano leggibili al 200% di scala del testo.

## Trappole

- **Usare `if (visible) FluidFullScreenConfirmation(visible = true, …)`.** Togliendolo bruscamente dalla composizione tagli l'uscita morbida: tienilo montato e pilota `visible` (o `FluidConfirmationState`).
- **Passare `holdDurationMs = 1100L` insieme a `actionLabel`.** Se metti un pulsante azione che l'utente deve leggere e premere, lascia `holdDurationMs = null` così la conferma non sparisce sotto il dito (soprattutto con TalkBack).
- **Dimenticare `Modifier.fluidSweepOrigin()` sul tasto.** Senza, l'onda parte comunque da `FluidSweepOrigin.DefaultBottomButton` in basso invece che dal rettangolo reale del tasto premuto.

## Cosa è verificato dai test

- `F8p146SweepAndConfirmationTest` (`engine-ui`): coreografia a fotogrammi (`FluidConfirmationChoreography`), `FluidConfirmationState` (`show`, `showFromButton`, default `holdDurationMs`, `dismiss`), `reducedMotion` e matrice contrasto WCAG ≥ 4,5:1 per tutti i preset in chiaro e scuro su fondi estremi.
- `F8p146SweepAndConfirmationUiTest` (`sample`): partenza da `Modifier.fluidSweepOrigin()`, medaglione, aptica `FluidHapticEvent.Success`, `LiveRegionMode.Polite`, auto-chiusura, pulsante azione, tap-to-dismiss, `reducedMotion` e leggibilità al 200% di `fontScale`.
- `R38FY62ConfirmationA11yTest` (`sample`): `onClickLabel` e `contentDescription` localizzati («Chiudi» in IT, «Dismiss» in EN) e azione semantica `Dismiss` sullo strato `dismissOnTap`, più assenza di nodi cliccabili con `dismissOnTap = false`.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidFullScreenConfirmation.kt` — `FluidFullScreenConfirmation`, `FluidConfirmationPreset`, `FluidConfirmationState`, `FluidConfirmationDefaults`, `FluidConfirmationTestTags`.
- `engine-ui/src/main/res/values/fluid_confirmation.xml` e `values-it/fluid_confirmation.xml` — etichetta TalkBack localizzata («Dismiss» / «Chiudi»).
