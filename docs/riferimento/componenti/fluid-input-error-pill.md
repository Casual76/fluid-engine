<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/fluid-input-error-pill.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# La pillola d'errore in vetro tinto: `FluidInputErrorPill`

`FluidInputErrorPill` mostra un messaggio di errore in **vero vetro liquido tinto AGSL (`GlassBody8`, `GlassTintMode.Colored`)** sotto un `FluidTextField` o un controllo di inserimento, con ingresso elastico dal basso, contrasto WCAG ≥ 4,5:1 garantito e annuncio TalkBack. Sta in `engine-ui`, pacchetto `dev.antigravity.fluidengine.ui.fluid`. Catalogo delle firme: [../api/controlli.md](../api/controlli.md).

**Modello mentale in una frase.** È l'alternativa in vetro tinto al testo d'errore in linea: resta persistente finché l'errore è attivo (di serie `FluidInputErrorPillDefaults.PersistentMillis`, 0 ms), non taglia mai le istruzioni lunghe e non causa ricatture del fondale a riposo.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| errore in pillola di vetro tinto agganciato direttamente a un `FluidTextField` | `FluidTextField(…, isError = true, supportingText = messaggio, errorStyle = FluidTextFieldErrorStyle.Pill)` |
| posizionare la pillola d'errore in modo autonomo sotto un gruppo di campi o un controllo su misura | `FluidInputErrorPill(message = errore, visible = errore != null)` |
| ripetere l'animazione d'ingresso della pillola quando l'utente riprova un invio già in errore | incrementa `trigger: Int` ad ogni nuovo tentativo fallito |
| far scomparire la pillola automaticamente dopo 2 secondi (solo per avvisi transitori non bloccanti) | `hideAfterMillis = FluidInputErrorPillDefaults.AutoHideMillis` (2 000 ms, opt-in) |
| testo di supporto / errore classico senza vetro sotto il campo | `FluidTextField(…, errorStyle = FluidTextFieldErrorStyle.Inline)` (default di `FluidTextField`) |

## Uso

Dentro `FluidTextField` (via più breve, condivide lo stesso `backdrop` e coordina la scossa d'errore):

```kotlin
FluidTextField(
  value = email,
  onValueChange = { email = it },
  label = "Email",
  isError = emailNonValida,
  supportingText = if (emailNonValida) "Inserisci un indirizzo email valido" else null,
  errorTrigger = tentativiFalliti,
  errorStyle = FluidTextFieldErrorStyle.Pill,
)
```

Uso diretto accanto a un modulo:

```kotlin
FluidInputErrorPill(
  message = erroreModulo,
  visible = erroreModulo != null,
  trigger = tentativiFalliti,
  onShownChange = { visibile -> /* facoltativo */ },
)
```

## Come si comporta

- **Vero vetro tinto con contrasto garantito.** Costruita su `fluidPhysicsSurfaceInked` + `PhysicsPlaneShape` con `GlassTintMode.Colored` (zero gradienti dipinti a bolla). Calibra automaticamente in OKLab la luminosità della tinta derivata da `MaterialTheme.colorScheme.error` per garantire contrasto WCAG ≥ 4,5:1 dell'inchiostro bianco in tema chiaro, scuro, AMOLED, alto contrasto (`LocalFluidSystemContrast`) e sul corpo reale AGSL.
- **Nessun troncamento di riga (R38 · FY-64).** Il testo va a capo liberamente (`softWrap = true`, nessun taglio rigido a `maxLines = 2` né ellissi): sui messaggi brevi al 100% mantiene la classica pillola compatta su una sola riga (`HorizontalPadding = 14.dp`, `VerticalPadding = 7.dp`), mentre su istruzioni lunghe (es. in tedesco) o con `fontScale = 2.0f` su schermi da 360 dp si sviluppa su tutte le righe necessarie con raggio d'angolo contenuto così il testo resta sempre intero dentro il vetro.
- **Ingresso, uscita e regola del vetro.** Entra dal basso (+20 dp) con molla morbida e sfocatura testo su API 31+; all'uscita sale (-18 dp) in dissolvenza e sfocatura in 300 ms trattenendo l'ultimo messaggio non vuoto fino a fine animazione. La scala dell'animazione vive **nella forma SDF `PhysicsPlaneShape`** (mai `scaleX`/`scaleY` su un antenato del vetro). Con `LocalFluidMotionPolicy` ridotto usa una dissolvenza semplice da 150 ms senza spostamento, scala né sfocatura.
- **Permanenza e `hideAfterMillis`.** Di serie `hideAfterMillis = FluidInputErrorPillDefaults.PersistentMillis` (0L): la pillola resta leggibile finché l'errore persiste (scelta accessibile). `AutoHideMillis` (2 000 ms) è opt-in e non va usato per istruzioni di correzione che l'utente deve leggere mentre modifica il campo.
- **TalkBack e costo a riposo.** Finché è mostrata espone `LiveRegionMode.Polite` e `error(text)` sul nodo unito. Una volta posata genera **0 ricatture extra del fondale**.

## Trappole

- **Usare `hideAfterMillis = AutoHideMillis` per errori di validazione di un modulo.** Se l'utente impiega più di 2 secondi a leggere l'istruzione (o usa TalkBack / testo al 200%), il messaggio sparisce prima che possa correggere il campo: lascia il default `PersistentMillis`.
- **Rimuovere il componente con `if (errore != null) FluidInputErrorPill(…)` invece di passare `visible`.** Con l'`if` sparisce di colpo senza l'animazione d'uscita: tienilo composto passando `message = errore` e `visible = errore != null`.

## Cosa è verificato dai test

- `F8p142InputDropletAndExpandableSearchTest` (`engine-ui`): contrasto WCAG ≥ 4,5:1 su fondi chiari, scuri, AMOLED, alto contrasto e sul corpo AGSL reale (`glassPaintedBody`).
- `F8p142InputAndExpandableSearchUiTest` (`sample`): integrazione con `FluidTextField(errorStyle = FluidTextFieldErrorStyle.Pill)`, auto-hide opt-in, `trigger` ripetuto, integrità di `Inline` e **0 ricatture extra del fondale a riposo**.
- `R38FY64ErrorPillLinesTest` (`sample`): su 360 dp al 200% e al 100% con istruzioni lunghe in tedesco zero overflow e zero ellissi (oltre 2 righe), mantenendo la pillola compatta su una riga per messaggi brevi al 100%.

## Dove guardare

- `engine-ui/.../ui/fluid/FluidInputErrorPill.kt` — `FluidInputErrorPill`, `FluidInputErrorPillDefaults`.
- `engine-ui/.../ui/fluid/FluidTextField.kt` — `FluidTextFieldErrorStyle` e integrazione col campo.
