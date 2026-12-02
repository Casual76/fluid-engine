<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/aptica.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Aptica

Il vocabolario di ciò che l'utente **sente sotto il dito**, e il motore che lo porta al vibratore. Ogni evento
(`FluidHapticEvent`) vuol dire sempre la stessa cosa in ogni app Pampa; un solo motore per tema (`FluidHapticsImpl`) lo
traduce in **composizioni di primitive** dove il telefono le ha (un S25 sì) e in **costanti di piattaforma** altrove,
sempre dietro l'interruttore dell'app (`EngineSettings.hapticsEnabled`) e il vibratore del device (e, per i tick che si
ripetono, il risparmio energetico), e con una rete che impedisce a due componenti di vibrare due volte per lo stesso istante. I componenti dell'engine
vibrano da soli: un'app non chiama quasi mai `play` per i controlli, lo chiama per **i suoi momenti** (una soglia
raggiunta, un esito, un'allerta) e per il codice a `View` (`fluidHapticsFor`).

**La tastiera (F8.66, K-04 della Fluid Keyboard).** Due eventi sono suoi: `KeyTap` (un colpo per tasto, leggero e breve, che
**non si fonde** con niente) e `KeyRepeat` (il passo del Cancella tenuto premuto, **al più uno ogni 50 ms**). Accanto
all'interruttore c'è la **forza**, `EngineSettings.hapticsStrength` (da metà al doppio, di serie 1), con un ripiego a forza
fissa sui telefoni che non sanno regolarla: vedi «La forza e i tasti della digitazione».

**Un motore solo nella finestra (F8.69, K-07.9).** Una tastiera crea il suo motore (`fluidHapticsFor`) per i tasti, e
`FluidTheme` ne creava un altro per i componenti: due motori nella stessa finestra, con le reti (i 70 ms, i 40 ms, il passo
di 50 ms del Cancella) che non si parlano. Adesso `FluidTheme(settings, haptics = haptics)` prende il motore già creato:
`LocalFluidHaptics` è proprio lui, e la rete è una. Di serie `haptics = null` e il tema fa come sempre.

**`play` non aspetta il vibratore (F8.74, K-10).** Il motore decide tutto sul filo di chi chiama, nel momento dell'evento
(interruttore, forza, reti, la strada del colpo), e consegna **solo la chiamata al vibratore** a una coda del processo, che un
filo solo svuota in ordine. Sul Tab S9 quella chiamata teneva fermo il filo principale 2-3 ms per tasto. Vale per
`fluidHapticsFor` e per il motore del tema; la costante di piattaforma del tema (che passa da un `View`) resta sul filo
principale. Vedi «Il filo: chi aspetta il vibratore».

Il modello mentale, in due frasi. **Una vibrazione per momento**: due eventi di controllo a meno di 70 ms l'uno dall'altro
sono lo stesso momento detto da due componenti, e il secondo non suona (con **un'eccezione voluta**: i tre colpi di un
tasto che cresce). **Il vocabolario è chiuso e il motore decide il come**: il call-site dice *cosa è successo*
(`Open`, `ToggleOn`, `Error`), non quale pattern o quale forza; per questo si tara sul telefono in un posto solo.

Catalogo delle firme: [../api/aptica.md](../api/aptica.md). Il perché storico: «Una vibrazione per momento (e
l'eccezione dei tasti)» in [../regole.md](../regole.md). La pressione che fa partire i tre colpi è in
[movimento.md](movimento.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| un tocco leggero su una superficie che cede | niente: `fluidPressable`/`fluidRowPressable` suonano `Tap` da soli |
| un pulsante con la sua risposta | niente: i pulsanti che crescono fanno `PressDown`, `PressRelease`, `PressClick` e la grana |
| un pulsante che **apre** qualcosa | `fluidPressable(haptic = FluidHapticEvent.Open)`: sostituisce `PressClick`, il contatto e il rilascio restano |
| un controllo che vibra già per conto suo | `haptic = null` (spegne contatto, rilascio, grana e click); `longClickHaptic = null` per il click lungo |
| un interruttore | niente: `FluidSwitch` suona `ToggleOn`/`ToggleOff`; una riga interruttore (`FluidToggleRow`) pure, con `fluidRowPressable(haptic = null)` |
| un aggancio in un gesto continuo (indice, griglia, tacca) | `Tick`; se arrivano fitti, `FrequentTick`; per un trascinamento di slider `DragTick` (il più leggero e corto) |
| una soglia superata (pull-to-refresh, swipe di una pillola) | `Threshold` |
| l'esito di un'azione | `Success`, `Warning`, `Error`: **non si scartano mai** |
| un'allerta che deve farsi sentire | `AlertWatch`, `AlertAlarm`, `AlertClear`: suonano con l'uso «notifica», non «tocco» |
| un assistente vocale | `ListenStart`, `SpeechDetected`, `ListenEnd`, `ReplyReady`, `WaitTick`, `Stop`, `ActionConfirmed`, `ProviderSwitched` |
| vibrare da una tastiera, un `View`, un servizio | `fluidHapticsFor(context) { prefs.hapticsEnabled }`, o con la forza `fluidHapticsFor(context, enabled = { … }, strength = { … })` (tutti e due: R19), **creato una volta** |
| **un tasto** di una tastiera (uno per tasto, anche a scrittura velocissima) | `KeyTap`: mai `Tap`, che si fonde entro 70 ms e a 40 ms fra un tasto e l'altro ne perde metà |
| il **Cancella tenuto premuto** (la ripetizione) | `KeyRepeat` a ogni passo: il motore ne lascia passare **uno ogni 50 ms**; il primo colpo del tasto è un `KeyTap` |
| una tastiera (o un servizio) che usa anche `FluidTheme` | **un motore solo**: `FluidTheme(settings, haptics = haptics)`, con lo stesso `fluidHapticsFor` dei tasti; l'interruttore e la forza sono quelli del motore |
| la **forza** dell'aptica scelta dalla persona | `EngineSettings.hapticsStrength` (col tema) o `strength = { … }` di `fluidHapticsFor`; `haptics.strengthControl` dice se il telefono la regola |
| leggere l'aptica del tema in un composable | `rememberFluidHaptics()` (o `LocalFluidHaptics.current`) |
| sapere cosa ha davvero suonato (e se un colpo è stato fuso) | `FluidHapticTrace` + `ProvideFluidHapticTrace` |
| tarare la grana di un trascinamento | **non da un'app**: `LocalFluidHapticGrainConfig` è il gancio della pagina di taratura della galleria |
| una vibrazione con un pattern tuo | non esiste: un evento nuovo si **aggiunge all'engine** (vedi «Come si compone un evento nuovo»); mai `Vibrator` a mano |
| vibrare in un test o in un'anteprima | non vibra: fuori da `FluidTheme` l'aptica è `NoOpFluidHaptics` |

## Una vibrazione per momento (e l'eccezione dei tasti)

**La regola.** Un tocco può far parlare tre componenti nello stesso istante: il tasto, il pannello che si apre, il
livello del modale. Il vibratore **tronca** la vibrazione in corso per suonare la successiva, e il risultato era un
«toc-toc» che si leggeva come un errore (`Reject`) mentre era un menu che si apriva. Quindi: **due eventi di controllo
entro 70 ms (`CoalesceWindowMillis`) sono lo stesso momento, e il secondo non suona.** La rete sta nel motore, non nel
call-site: nessun componente deve sapere cosa suona il suo vicino.

| categoria | eventi | cosa succede |
|---|---|---|
| **fondibili** (`coalescible`) | `Tap`, `Confirm`, `Reject`, `ToggleOn`, `ToggleOff`, `Threshold`, `Open`, `Close`, `GestureStart`, `GestureEnd` | il primo suona; un secondo a meno di 70 ms è **fuso** (non suona e **non rinnova** la finestra: conta il momento di quello che è suonato). A 70 ms esatti suona |
| **continui** (`continuous`) | `Tick`, `FrequentTick`, `WaitTick`, `DragTick` | cancello loro: mai più di uno ogni 40 ms (`CONTINUOUS_MIN_GAP_MILLIS`); **spariscono in risparmio energetico**; **non armano** la rete dei 70 ms |
| **il passo del Cancella** (continuo, passo suo) | `KeyRepeat` | **al più uno ogni 50 ms** (`KEY_REPEAT_MIN_GAP_MILLIS`), contati a parte dai 40 ms degli altri continui; sparisce in risparmio energetico; non arma la rete |
| **il tasto** (né fondibile né continuo) | `KeyTap` | **suona sempre**: nessun pavimento, nessuna fusione, non arma la rete dei 70 ms, **resta in risparmio energetico** (è ciò che la persona sta facendo) |
| **esiti, allerte, assistente** | `Success`, `Warning`, `Error`, `Alert*`, `Listen*`, `SpeechDetected`, `ReplyReady`, `Stop`, `ActionConfirmed`, `ProviderSwitched` | **non si scartano mai** e non armano la rete: un `Tap` seguito da `Success` suona due volte, ed è giusto |
| **solo di piattaforma** (`platformOnly`) | `PressDown`, `PressRelease`, `PressClick` | vanno **dritti** a `performHapticFeedback`, dopo l'interruttore e il vibratore ma **prima** di qualunque rete |

**L'eccezione, una sola, voluta.** Un tasto che cresce (`FluidPressFeedback.Expand`) fa la coreografia di LibrePods
con le costanti di sistema, **tre colpi per tocco**:

| momento | evento | costante di sistema (Compose) | effetto di fabbrica (senza `View`) |
|---|---|---|---|
| il dito scende | `PressDown` | `SegmentFrequentTick` | `Tick` |
| il dito si solleva (**anche per un tap che poi clicca**) | `PressRelease` | `Reject` | `DoubleClick` |
| il click | `PressClick` | `ContextClick` | `Click` |

Più la **grana** mentre il dito scorre (un tick per evento sopra soglia, vedi sotto). **Perché è l'unica eccezione:**
lì la coreografia *è* il tasto; in mano è la differenza che si sente fra un tasto che risponde e uno che si limita a
scattare. Perché sono solo di piattaforma: il loro carattere è proprio la costante che il produttore del telefono ha
tarato (su Samsung `Reject` e `ContextClick` non sono un tick generico) e non si ricostruisce con le primitive. Perché
non armano la rete: rilascio e click cadono nello stesso istante, e se la armassero il click di un tap verrebbe scartato dal
suo stesso contatto. **Ogni altro componente resta a un momento, un colpo.**

Il nome `PressRelease` è «sbagliato per il caso» (significa «rifiutato») ma è la coda che il tocco ha su LibrePods, e
suona a ogni rilascio. Un tap su un tasto dà dunque contatto → rilascio → click in poco più di un centinaio di ms.

## `FluidHapticEvent`: il vocabolario

`enum class FluidHapticEvent(val continuous: Boolean = false)` (1.19.0). **Gli ordinali non cambiano**: i nuovi eventi
si appendono in coda, e `FluidHapticsTest` lo fissa (`Tap` è 0, `DragTick` è il sestultimo, i tre colpi del tasto che
cresce vengono dopo, e gli ultimi due sono `KeyTap` e `KeyRepeat`, F8.66). Pattern in `HapticPrimitive@scala (+ ritardo in ms)`; durate nominali delle primitive: `TICK` 10 ms,
`CLICK` 20, `LOW_TICK` 20, `THUD` 40, `QUICK_RISE`/`QUICK_FALL` 50, `SLOW_RISE` 100, `SPIN` 90.

| evento | pattern | ripiego (`HapticFeedbackType`) | note |
|---|---|---|---|
| `Tap` | `TICK@0,5` | `VirtualKey` | il rilascio su un controllo che cede; un tasto che cresce non lo suona più |
| `Confirm` | `CLICK@0,7` | `Confirm` | |
| `Reject` | `LOW_TICK@1` + `LOW_TICK@1 (+60)` | `Reject` | due colpi: la voce di un «no» |
| `ToggleOn` | `TICK@0,6` + `CLICK@0,5 (+30)` | `ToggleOn` | |
| `ToggleOff` | `CLICK@0,4` | `ToggleOff` | |
| `Threshold` | `CLICK@0,8` | `GestureThresholdActivate` | l'estremità di slider e scrubber |
| `Tick` | `LOW_TICK@0,35` | `SegmentTick` | continuo; un aggancio che si sente da solo |
| `FrequentTick` | `LOW_TICK@0,2` | `SegmentFrequentTick` | continuo; agganci fitti |
| `DragTick` | `TICK@0,3` | `SegmentFrequentTick` | continuo; il più leggero e corto (≤ 20 ms): `TICK` e non `LOW_TICK` perché il basso, a raffica, si somma in una vibrazione continua |
| `GestureStart` | `QUICK_RISE@0,4` | `ContextClick` | di serie il click lungo |
| `GestureEnd` | `QUICK_FALL@0,4` | `GestureEnd` | |
| `Open` | `CLICK@0,6` | `ContextClick` | **un colpo solo** dalla 3.0 (era rampa + tick: tre cose in 60 ms, troncate) |
| `Close` | `QUICK_FALL@0,3` | `GestureEnd` | |
| `Success` | `TICK@0,5` + `CLICK@0,8 (+80)` | `Confirm` | non fondibile |
| `Warning` | `LOW_TICK@0,8` ×2 (+70) | `LongPress` | |
| `Error` | `THUD@0,6` + `LOW_TICK@0,5` | `Reject` | il tonfo solo per errori e allerta |
| `ListenStart` / `ListenEnd` | `QUICK_RISE@0,6` / `QUICK_FALL@0,6` | `ContextClick` / `GestureEnd` | l'assistente: sale, scende |
| `SpeechDetected` | `TICK@0,3` | `SegmentTick` | |
| `ReplyReady` | `TICK@0,4` + `TICK@0,6 (+70)` | `Confirm` | |
| `WaitTick` | `LOW_TICK@0,3` | `SegmentTick` | continuo; un secondo di attesa in più (un limite del servizio) |
| `Stop` | `CLICK@0,5` | `GestureEnd` | |
| `ActionConfirmed` | `CLICK@0,6` + `TICK@0,4` | `Confirm` | |
| `ProviderSwitched` | `LOW_TICK@0,4` + `TICK@0,4 (+50)` | `LongPress` | |
| `AlertWatch` | `TICK@0,45` ×2 (+90) | `LongPress` | uso «notifica» |
| `AlertAlarm` | `THUD@1` + `TICK@0,8 (+90)` | `LongPress` | uso «notifica» |
| `AlertClear` | `QUICK_FALL@0,5` | `GestureEnd` | uso «notifica» |
| `PressDown`, `PressRelease`, `PressClick` | **nessuna** (lista vuota, di proposito) | `SegmentFrequentTick`, `Reject`, `ContextClick` | solo di piattaforma; dalla 3.0 |
| `KeyTap` | `TICK@0,4` | `KeyboardTap` | F8.66 (K-04): un colpo per tasto, 10 ms; sotto il `Tap` (0,5), sopra l'ultimo dei tick (0,3). **Da tarare in mano** |
| `KeyRepeat` | `TICK@0,3` | `SegmentFrequentTick` | F8.66: continuo, al più uno ogni 50 ms; più leggero del tasto perché arriva a 20 al secondo |

I pattern sono **secchi e brevi, stile iOS**: tick e click per i controlli, rampe solo per l'assistente e i gesti, il
tonfo solo per errori e allerta; **nessun pattern oltre i 400 ms, nessun evento di controllo oltre i 120 ms** (i test lo
tengono). I numeri si tarano sul telefono con la pagina «Prova i feedback» (`FluidHapticsInfo`, `HapticLab` nella
galleria), non a tavolino.

## `FluidHaptics`, `LocalFluidHaptics`, `NoOpFluidHaptics`

```kotlin
interface FluidHaptics {
  val engine: FluidHapticEngine                 // Composition | Platform | Off
  fun play(event: FluidHapticEvent)
  fun grain(intensity: Float, style: FluidHapticGrainStyle = FluidHapticGrainStyle.Fluid) = Unit   // di serie niente
  val strengthControl: FluidHapticStrengthControl get() = FluidHapticStrengthControl.Fixed         // F8.66: come si regola la forza
}
val LocalFluidHaptics: ProvidableCompositionLocal<FluidHaptics>   // statico; di serie NoOpFluidHaptics
@Composable fun rememberFluidHaptics(): FluidHaptics              // = LocalFluidHaptics.current
```

**Uso.**

```kotlin
val haptics = rememberFluidHaptics()
FluidButton(text = "Salva", onClick = {
  val ok = salva()
  haptics.play(if (ok) FluidHapticEvent.Success else FluidHapticEvent.Error)
})
```

**Comportamento.**

- `FluidTheme` installa **un motore per tema** (`rememberAndroidFluidHaptics(enabled = settings.hapticsEnabled, strength = settings.hapticsStrength)`).
  `LocalFluidHaptics` è **statico**: cambia solo con le impostazioni e non ricompone i figli.
- Fuori da un `FluidTheme` (anteprime, test) è `NoOpFluidHaptics`: `engine = Off`, niente vibra.
- `grain` ha un corpo vuoto di default: un'implementazione scritta prima della 3.0 compila com'è.
- Un `FluidTheme` **annidato** crea un motore nuovo **con le sue reti**: due componenti che dicono lo stesso istante da
  due temi diversi non si fondono. Lo stesso per un `fluidHapticsFor` che affianca il tema.
- **`FluidTheme(haptics = …)` (F8.69, K-07.9)** è la strada per avere **un motore solo**: se passi un `FluidHaptics` già creato
  (il `fluidHapticsFor` di una tastiera) il tema non ne crea un altro e lo mette in `LocalFluidHaptics`. Si passa lo stesso
  motore a **ogni** tema della finestra (anche a uno annidato, se c'è). Il motore passato porta con sé l'interruttore e la forza
  (i due lambda di `fluidHapticsFor`, letti a ogni evento): `settings.hapticsEnabled` e `settings.hapticsStrength` **non** si
  applicano a lui. `KeyTap` e `KeyRepeat` funzionano come prima, con il loro passo, sullo stesso motore.

**Trappole.** *Sintomo:* l'app «non vibra mai», su nessun device (1.21.0). *Causa:* mancava `VIBRATE` nel manifest;
adesso lo dichiara `engine-ui` e arriva col modulo. *Sintomo:* l'aptica «non si sente» ma l'app è a posto. *Causa:* l'interruttore
`hapticsEnabled` è spento, o il telefono è in risparmio energetico (solo per i continui e la grana).

## Come arriva al vibratore: `FluidHapticsImpl`

```kotlin
class FluidHapticsImpl(
  private val port: HapticPort,
  private val enabled: () -> Boolean,                       // letto a OGNI evento
  private val clock: () -> Long = System::currentTimeMillis,
  private val strength: () -> Float = { EngineHapticsStrength.Default },   // letto a OGNI evento (F8.66)
) : FluidHaptics
```

`play(event)` applica i cancelli **in quest'ordine**:

1. `enabled()` falso → niente (l'interruttore dell'app, `EngineSettings.hapticsEnabled`, di serie `true`; cambiarlo vale subito).
2. `!port.hasVibrator` → niente (`engine = Off`).
3. `event in platformOnly` → `port.platform(fallback(event))` e basta: **senza rete, senza orologio, senza risparmio
   energetico** (il risparmio toglie solo ciò che si ripete).
4. evento **continuo** → se `port.powerSave` niente; se `now − ultimoContinuo < 40 ms` niente. **`KeyRepeat`** ha il passo suo:
   `now − ultimaRipetizione < 50 ms` niente, e non sposta i 40 ms degli altri (né loro i suoi).
5. evento **fondibile** → se `now − ultimoDiscreto < 70 ms` niente (fuso); altrimenti arma la finestra.
6. `attention = AlertAlarm | AlertWatch | AlertClear`: la vibrazione parte con l'uso «notifica» invece di «tocco».
7. **La forza** (F8.66): `strength()` riportata in `EngineHapticsStrength.Min…Max` (un valore che non è un numero vale 1); le allerte
   (`attention`) restano a 1: **non si attenuano**.
8. Se le primitive di quell'evento ci sono **tutte** nel device (`usesComposition`) e `port.vibrate(...)` riesce → composizione, con
   ogni `scale` moltiplicata per la forza e tenuta in 0–1 (ritardi e primitive restano; a forza 1 è la stessa lista).
9. Un **tasto** (`KeyTap`/`KeyRepeat`, `FluidHapticPatterns.keyEvents`) su un telefono senza primitive, con la forza **diversa da 1** e
   `port.hasAmplitudeControl`: un colpo solo d'ampiezza regolata (`port.vibrateOneShot`, 12 ms, ampiezza `keyAmplitude`).
10. **Altrimenti `port.platform(fallback(event))`**: meglio un feedback diverso da quello disegnato che nessuno.

`grain(intensity, style)`: niente se interruttore spento, senza vibratore o in risparmio energetico; poi la grana di
LibrePods (`port.platform(SegmentFrequentTick)`, **senza tetto**, e senza forza: è una costante) o quella dell'engine (pavimento
di 8 ms `GRAIN_MIN_GAP_MILLIS`, un `TICK` con la forza data **per la forza dell'impostazione**, ripiego `SegmentFrequentTick`).

**Cosa NON è un cancello (di proposito).** L'impostazione tattile di sistema (`Settings.System.HAPTIC_FEEDBACK_ENABLED`):
su One UI resta a zero mentre il telefono vibra benissimo (Samsung tiene la sua impostazione altrove), e leggerlo per
zittire tutto significava zittire tutto, e basta. Ci pensa il sistema: la vibrazione parte con `USAGE_TOUCH`
(`VibrationAttributes` da Android 13; da 11 a 12 un `AudioAttributes` `ASSISTANCE_SONIFICATION`), e quel tipo è quello che
l'impostazione «Feedback tattile» spegne; le costanti di piattaforma di Compose rispettano la loro. `systemHapticsEnabled`
resta nell'interfaccia solo per `info()`.

**`engine`**: `Off` senza vibratore; `Composition` se il device sa fare **tutte** le primitive che i pattern usano
(`primitivesUsed`, chieste al telefono una volta sola); `Platform` altrimenti — **ma ogni evento decide per sé**: con
tutte le primitive tranne `THUD`, `Error` ripiega e `Tap` resta in composizione.

**Trappole.**

- *Sintomo:* due `Tap` consecutivi in un test suonano uno solo. *Causa:* l'orologio vero: nello stesso millisecondo sono
  lo stesso momento. Inietta `clock = { now }` (vedi «Come si scrive un test aptico»).
- *Sintomo:* un evento `Threshold` scompare accanto a un `Tap`. *Causa:* sono tutti e due fondibili; a ≤ 69 ms il secondo non suona. Se
  è un esito vero usa `Success`/`Warning`/`Error`, che non si fondono.
- *Sintomo:* in risparmio energetico la grana e i `Tick` spariscono ma il tasto vibra ancora. *Causa:* è la regola: restano
  i controlli (`Tap`, `PressDown`…), spariscono quelli che si ripetono.

## Il filo: chi aspetta il vibratore (F8.74, K-10)

**Il problema.** Chiamare il vibratore (`Vibrator.vibrate`, `View.performHapticFeedback`) attraversa il processo di sistema.
Sul Tab S9 (niente primitive, niente ampiezza) `play(KeyTap)` della Fluid Keyboard teneva fermo il filo principale per
2,2-2,7 ms di mediana a tasto, fino a 10 ms; con l'aptica spenta 0,03 ms. Le reti dell'engine non costavano niente: era la
chiamata.

**La regola.** Si divide `play` in due:

- **sul filo di chi chiama, nel momento dell'evento, come prima**: l'interruttore e la forza (letti a ogni evento), il
  vibratore che c'è o no, il risparmio energetico, la rete dei 70 ms, i 40 ms dei tick, il passo di 50 ms del Cancella, il
  tetto della grana, e quale strada prende il colpo (composizione, colpo d'ampiezza, costante);
- **nel filo della coda**: solo la consegna del colpo già deciso al vibratore, con la catena dei ripieghi di sempre (se la
  composizione non parte, la costante).

| cosa | come |
|---|---|
| la coda | **una sola per processo** (`FluidHapticQueue`, interna): il motore della tastiera e quello del tema ci passano insieme |
| l'ordine | quello degli eventi: primo entrato, primo uscito, un filo solo |
| colpi persi o doppi | nessuno: ogni colpo entra una volta ed esce una volta. Il tetto è di 1024 colpi in attesa (un vibratore bloccato da secondi): oltre, il colpo nuovo si scarta e si conta |
| memoria | un anello di array già pronto: la coda non aggiunge niente a quello che `play` chiede sul filo di chi chiama (misurato al PC contro il motore sincrono) |
| il filo | uno per processo, demone, a priorità alta (`THREAD_PRIORITY_URGENT_DISPLAY`). Parte al primo colpo e **si ferma da solo dopo 10 s** senza colpi; da fermo non tiene niente (i posti dell'anello si svuotano a ogni consegna). Una tastiera o un servizio che si chiude non lascia fili vivi |
| l'interruttore | letto al momento dell'evento, come prima. In più ogni evento che trova l'aptica spenta **ritira i colpi di quel motore ancora in coda**: un colpo vecchio non arriva dopo lo spegnimento. Un colpo già nel vibratore finisce |

**Cosa resta sul filo di chi chiama.**

- **La costante di piattaforma del tema.** Nel motore di `FluidTheme` passa dal `HapticFeedback` di Compose, cioè da un
  `View`, che vuole il filo principale. A coda vuota (il caso di ogni giorno) suona subito, sul filo di chi chiama, come prima;
  se davanti c'è ancora un colpo da consegnare, si accoda e il filo della coda la rimanda al filo principale e aspetta che sia
  suonata, così l'ordine resta (se il filo principale non risponde entro 500 ms, il colpo si ritira). Su un telefono come il
  Tab S9 **col tema** ogni colpo è una costante, quindi lì il tema costa come prima. La tastiera (`fluidHapticsFor`) no: suona
  gli effetti di fabbrica direttamente dal vibratore, e ogni suo colpo va alla coda.
- **Le domande al telefono** che decidono la strada: le primitive (una volta sola), il vibratore, il risparmio energetico,
  l'ampiezza (solo per un tasto con la forza diversa da 1). Su Android le risposte sono in memoria dopo la prima volta.
- **La partenza del filo**, una volta ogni pausa lunga (la creazione di un filo, una frazione di millisecondo).
- **`FluidHapticsImpl` costruito a mano** (`FluidHapticsImpl(port, enabled, clock, strength)`): resta sincrono, come sempre.
  È la forma delle prove con una porta finta (deterministiche, nessuna attesa) e di chi ha una porta sua.

`FluidHapticTrace` registra nel momento dell'evento, sul filo di chi chiama, come prima: la coda non cambia quello che dice.

**Come si misura sul Tab S9.** Nella Fluid Keyboard, la stessa misura che ha trovato il problema (il tempo di
`FluidHapticsImpl.play` attorno alla chiamata, `SystemClock.elapsedRealtimeNanos` prima e dopo, sei serie di tasti): prima
2,2-2,7 ms di mediana; con questa versione deve stare vicino a quello dell'aptica spenta (centesimi di millisecondo). Per il
ritardo fra tasto e colpo, `adb shell dumpsys vibrator_manager` elenca le ultime vibrazioni con il loro istante.

## La forza e i tasti della digitazione (F8.66, K-04)

**Cos'è.** Il pezzo che la Fluid Keyboard ha chiesto (K-04): un colpo per tasto che non si perde a scrittura veloce, un passo
per il Cancella tenuto, e la forza regolabile accanto all'interruttore. Tutto passa dal vocabolario e dal motore di sempre:
la tastiera dice `KeyTap` e `KeyRepeat`, e il resto è dell'engine.

**I due eventi.**

| | `KeyTap` | `KeyRepeat` |
|---|---|---|
| quando | a ogni tasto premuto (anche il primo colpo del Cancella) | a ogni passo della ripetizione del Cancella tenuto |
| colpo | `TICK@0,4`, 10 ms (ripiego `KeyboardTap`) | `TICK@0,3`, 10 ms (ripiego `SegmentFrequentTick`) |
| pavimento | **nessuno**: ogni tasto suona, anche a 15 ms l'uno dall'altro | **50 ms** (`KEY_REPEAT_MIN_GAP_MILLIS`), passo suo |
| fusione con gli altri | **mai**: non è fondibile e non arma la rete dei 70 ms (un `Tap` accanto suona) | mai: non arma la rete |
| risparmio energetico | **resta** | sparisce, come ogni tick che si ripete |
| interruttore, vibratore | zittiscono, come per ogni evento | zittiscono |

Perché non bastava `Tap`: è fra i fondibili, e a 40 ms fra un tasto e l'altro suona alle 0, 80, 160 ms… cioè **la metà** (la
prova lo fissa). Se il vibratore del telefono non riesce a separare due colpi molto vicini, il più recente tronca il precedente: è
cosa sua, e il motore non lo previene (un pavimento qui toglierebbe un tasto dal dito di chi scrive in fretta).

**La forza.** `EngineSettings.hapticsStrength` (di serie `1`, da `EngineHapticsStrength.Min` = 0,5 a `Max` = 2) moltiplica la forza di
ogni colpo **composto**; il motore la legge a **ogni** evento (un cursore nelle impostazioni vale subito) e la riporta nei limiti
(`EngineHapticsStrength.coerce`: zero e negativi valgono il minimo, l'infinito il massimo, un valore che non è un numero vale 1).
Con la forza di serie **non cambia niente, al bit**: nessun telefono vibra diversamente da prima. Tre strade, e `haptics.strengthControl`
(`FluidHapticStrengthControl`) dice quale ha questo telefono, così le impostazioni mostrano il cursore solo dove serve:

| `strengthControl` | quando | cosa fa la forza |
|---|---|---|
| `Composition` | il telefono ha le primitive del colpo (un S25 sì) | ogni `scale` della composizione moltiplicata e tenuta in 0–1; ritardi e primitive restano. Vale per **tutti** gli eventi composti, la grana `Fluid` compresa |
| `Amplitude` | niente primitive, ma `Vibrator.hasAmplitudeControl()` | **solo per i tasti**: un colpo d'ampiezza regolata (`VibrationEffect.createOneShot`, 12 ms, ampiezza = forza disegnata × forza, 1–255). **A forza 1 resta la costante di sistema** per il tasto (`KeyboardTap`): chi non tocca il cursore non sente niente di diverso |
| `Fixed` | né primitive né ampiezza, o niente vibratore | **forza fissa**: la costante di piattaforma, sempre, qualunque sia il cursore. Il cursore non ha senso: la pagina di impostazioni lo toglie o lo spiega |

**Cosa la forza non tocca.** Le **allerte** (`AlertWatch`, `AlertAlarm`, `AlertClear`): devono farsi sentire, non si attenuano.
I **tre colpi del tasto che cresce** (`PressDown`, `PressRelease`, `PressClick`) e la grana di LibrePods: sono costanti del produttore,
non si dosano. Gli altri eventi, **senza primitive**, restano la costante (la forza fissa non diventa un'ampiezza inventata per
eventi il cui carattere è tarato dal telefono).

**«Riduci movimento» e le impostazioni di sistema, come per gli altri eventi.** Nessuno dei due eventi li legge, né il motore:
- **«Riduci movimento»** (`EngineSettings.reducedMotion`, o l'animazione spenta del sistema) riguarda il movimento che si vede e
  non spegne **nessuna** aptica dell'engine; non spegne nemmeno questi due.
- **Il «Feedback tattile» di sistema** (e la vibrazione dei tasti) lo filtra il sistema: il colpo parte con l'uso «tocco»
  (`VibrationAttributes.USAGE_TOUCH`; fra Android 11 e 12 un `AudioAttributes` `ASSISTANCE_SONIFICATION`), mai «notifica»; il
  ripiego a costante di Compose segue la sua impostazione. L'engine **non** legge `HAPTIC_FEEDBACK_ENABLED` (su One UI mente).
- L'**interruttore dell'app** (`hapticsEnabled`) e il **vibratore** zittiscono i due eventi come tutti gli altri.

**Esempio per una tastiera** (`InputMethodService`, senza Compose):

```kotlin
class MyKeyboardService : InputMethodService() {
  // Un campo, creato una volta: tiene le reti e chiede al telefono le primitive una volta sola.
  private val haptics = fluidHapticsFor(
    context = this,
    enabled = { prefs.hapticsEnabled },     // l'interruttore: letto a ogni evento
    strength = { prefs.hapticsStrength },   // 0,5 … 2, di serie 1: letto a ogni evento
  )

  fun onKeyDown(key: Key) {
    haptics.play(FluidHapticEvent.KeyTap)        // un colpo per tasto, anche a 40 ms l'uno dall'altro
  }

  fun onDeleteRepeatStep() {
    haptics.play(FluidHapticEvent.KeyRepeat)     // ad ogni passo: il motore ne lascia passare uno ogni 50 ms
  }

  // Nelle impostazioni: il cursore compare solo se il telefono sa regolare la forza.
  val strengthAdjustable get() = haptics.strengthControl != FluidHapticStrengthControl.Fixed
}
```

Il cursore della forza è un `FluidSlider(valueRange = EngineHapticsStrength.Range)`; la persona lo salva dove salva le sue
impostazioni (con `EngineSettingsStore`, `setHapticsStrength`, se la tastiera usa quello). Con Compose basta
`FluidTheme(settings = EngineSettings(hapticsStrength = …))`: il tema passa la forza al suo motore. **Se la finestra ha già il
motore della tastiera** (come nell'esempio sopra) non si fanno due motori: `FluidTheme(settings = settings, haptics = haptics)`
(F8.69, K-07.9) lo dà ai componenti così com'è, e le reti sono quelle del `KeyTap`. La galleria lo fa provare in
Controlli › «Aptica senza Compose»: un tasto, dieci tasti a 40 ms, il Cancella tenuto e il cursore.

**Trappole.** *Sintomo:* la tastiera vibra meno di prima su un telefono vecchio. *Causa:* con la forza di serie un telefono senza
primitive suona la costante di sistema per il tasto (`KeyboardTap`, o l'effetto «tick» di fabbrica senza `View`), non il colpo
disegnato; è la scelta di non cambiare ciò che un telefono già faceva. *Sintomo:* il cursore non cambia niente. *Causa:* il
telefono è `Fixed` (né primitive né ampiezza): non si regola, e la pagina di impostazioni dovrebbe dirlo. *Sintomo:* tenendo
premuto il Cancella la vibrazione si sente più rada di come la tastiera chiama `KeyRepeat`. *Causa:* è il passo di 50 ms.
*Sintomo:* in una finestra con tasti e componenti lo stesso istante suona due volte, o il Cancella tenuto vibra più spesso di ogni
50 ms. *Causa:* due motori (il `fluidHapticsFor` della tastiera e quello che il tema crea da sé): passa il primo al tema,
`FluidTheme(haptics = haptics)`. *Sintomo:* con `haptics = …` passato, spegnere l'aptica nelle impostazioni dell'engine non
zittisce niente. *Causa:* l'interruttore è quello del motore passato (il lambda `enabled` di `fluidHapticsFor`), non
`settings.hapticsEnabled`.

## Il porto: `HapticPort`, `AndroidHapticPort`

**Cos'è.** `HapticPort` è «il dito del device» astratto, perché i cancelli si provano **sul computer** con un vibratore
finto: `hasVibrator`, `supportedPrimitives(ids)`, `vibrate(steps, attention)`, `platform(type)`, `systemHapticsEnabled`,
`powerSave`, e dalla F8.66 `hasAmplitudeControl` e `vibrateOneShot(durationMillis, amplitude, attention)` (due membri con un
valore di serie — falso —, così una porta scritta prima compila com'è). `AndroidHapticPort(context, platformHaptics = null)` è quello vero.

**Comportamento.**

- `supportedPrimitives` è vuoto sotto API 30; `vibrate` ritorna falso sotto API 30 (lascia la parola alla costante).
- `platform(type)`: con il `HapticFeedback` di Compose chiama `performHapticFeedback(type)` (sotto API 30 Compose degrada da
  solo). **Senza** Compose (`platformHaptics = null`, la strada di `fluidHapticsFor`) suona l'**effetto di fabbrica** più
  vicino: `Tick`, `Click`, `DoubleClick`, `HeavyClick` (`createPredefined`, API 29+) o, per Android 8-9, una forma d'onda
  `[attesa, acceso…]` (`Tick` 10 ms, `Click` 20, `DoubleClick` 15+15 a 70, `HeavyClick` 40).
- La mappa costante → effetto (`predefinedHapticFor`, interna) tiene la **forza relativa** del vocabolario: un `Tap` (tick) più leggero
  di un `Open` (click), un `Reject` e un `Error` a due colpi, un'allerta pesante; un tipo che non conosce suona un click.
- `hasAmplitudeControl` è `Vibrator.hasAmplitudeControl()`; `vibrateOneShot` è `VibrationEffect.createOneShot(durata, ampiezza)`
  (ampiezza 1–255) suonato con lo stesso uso «tocco» o «notifica» delle composizioni.
- Ogni chiamata al vibratore è in `runCatching`: un vibratore che rifiuta non fa mai cadere l'app.

## Come si compone un evento nuovo

Il vocabolario è un `enum`: un evento nuovo si **aggiunge all'engine**, non all'app. I passi, e cosa ti ferma se ne salti uno:

1. **`FluidHapticEvent`**: aggiungi la voce **in coda** (gli ordinali di chi c'era già non si spostano). `continuous = true`
   se è un tick che si ripete. *Attenzione:* `FluidHapticsTest` fissa che i tre colpi del tasto che cresce (`PressDown`,
   `PressRelease`, `PressClick`) stiano subito prima degli **ultimi due** (`KeyTap`, `KeyRepeat`, F8.66) e che `DragTick` sia
   il sestultimo, e `FluidKeyHapticsTest` fissa gli ultimi due: aggiungere in coda **rompe quelle asserzioni**, e vanno aggiornate
   di proposito (sono lì come allarme).
2. **`FluidHapticPatterns.composition`**: il `when` è esaustivo, quindi il compilatore non ti lascia dimenticarlo. Primitive
   solo da `HapticPrimitive` (1…8), scale in 0..1, ritardi in ms. **Budget:** pattern ≤ 400 ms; se è un controllo ≤ 120 ms
   (`durationMillis` somma ritardi e durate nominali). Per il «tonfo» (`THUD`) solo se è un errore o un'allerta.
3. **`FluidHapticPatterns.fallback`**: anche questo esaustivo; scegli il `HapticFeedbackType` per i device senza primitive.
   Se usi un tipo nuovo, `predefinedHapticFor` ripiega su un click: aggiungi il ramo se serve un altro effetto.
4. **Appartenenza**: è un evento di controllo che deve restare secco? → `controlEvents`. Può cadere nello stesso istante di
   un altro componente (il tasto e il pannello che apre)? → `coalescible`. È un tick che si ripete? → `continuous = true`.
   È un **esito o un'allerta** che deve arrivare sempre? → in nessuno dei due. Sono solo di piattaforma? → `platformOnly`
   (e lista vuota in `composition`).
5. **Allerta?** Se deve suonare con l'uso «notifica» aggiungila alla riga `attention` di `play` (oggi
   `AlertAlarm`/`AlertWatch`/`AlertClear`).
6. **Test**: i test del vocabolario in `FluidHapticsTest` scorrono già `FluidHapticEvent.entries`: «ogni evento ha una
   composizione, un ripiego e scale in 0-1», «nessun pattern supera i 400 ms», «i controlli restano secchi». Aggiungi il
   caso del tuo evento (cancello giusto, ripiego senza primitive).
7. **Un componente lo suona** con `haptics.play(...)` da `rememberFluidHaptics()`; un controllo con `fluidPressable`
   passa `haptic = …`. Un momento, un colpo: se due componenti dicono lo stesso istante, uno solo deve suonare (o l'evento
   è fondibile).

Una nuova primitiva fra quelle usate **abbassa `engine` a `Platform`** sui telefoni che non la hanno (`primitivesUsed`),
pur lasciando in composizione gli eventi che non la usano.

## La grana: LibrePods contro Fluid

**Cos'è.** Il treno di vibrazioni di un dito che **trascina un tasto**. Prende il posto delle vecchie tacche a distanza fissa
(un tick ogni 10 dp a qualsiasi velocità: un ticchettio anche a passo d'uomo, e a dito fermo che oscilla un rumore). Arriva
solo da un pulsante che cresce (`dragHaptics`) con la pressione in corso e `haptic != null`; il pulsante è premuto al contatto,
quindi dal primo evento.

```kotlin
enum class FluidHapticGrainStyle { LibrePods, Fluid }
data class FluidHapticGrainConfig(val style: FluidHapticGrainStyle = FluidHapticGrainStyle.LibrePods, /* … numeri di Fluid */)
val LocalFluidHapticGrainConfig: ProvidableCompositionLocal<FluidHapticGrainConfig>   // le app non lo toccano
```

| | `LibrePods` (**di serie dal 3.0**) | `Fluid` (la scrittura di prima della 3.0) |
|---|---|---|
| decisione | **un evento** del puntatore con `Δ² > 350` px² (≈ 18,7 px) suona; senza memoria | velocità **misurata** (media esponenziale in dp/s sugli istanti degli eventi) con isteresi |
| soglia | in **pixel**, non in dp (come l'originale: vale quel che vale la densità); `librePodsSquaredPx = 350` | parte sopra `onsetDpPerSec = 520`, si spegne sotto `releaseDpPerSec = 380` (una soglia sola farebbe scattare la grana a ogni evento di un dito che oscilla) |
| suono | `SegmentFrequentTick` di sistema a ogni evento deciso, **senza tetto di frequenza**; la forza non si dosa (l'intensità è sempre 1 e non conta) | `TICK` composto con la forza dalla velocità: da `minIntensity = 0,14` a `maxIntensity = 0,5` fra onset e `fullDpPerSec = 2400` (smoothstep), ±`intensityJitter` 0,2 |
| ritmo | a ogni evento sopra soglia: piano non suona niente, veloce suona a ogni evento | un granello ogni `spacingDp = 8` dp ±`spacingJitter` 0,3; pavimento `minGapMillis = 9` ms; più il tetto del motore di 8 ms |
| irregolarità | nessuna | passo e forza oscillano con un rumore **deterministico**, un seme per gesto (due strofinii uguali non suonano lo stesso treno) |
| tempo di media | — | `smoothingMillis = 24` |
| risparmio energetico | zittita | zittita |

Perché `Fluid` esiste ancora: la sua idea (la velocità misurata, non lo scatto di un evento) è ancora una proposta; si
confrontano in mano dalla galleria. Perché la velocità è misurata: gli eventi arrivano a 60, 120 o 240 Hz e a gruppi, e la
stessa soglia in pixel per evento voleva dire velocità diverse su schermi diversi. Gli eventi con lo stesso istante (un
gruppo) **si sommano** invece di dare una velocità infinita, e senza arretrati: un granello saltato per il pavimento non si
recupera dopo.

**Trappole.** `LocalFluidHapticGrainConfig` è statico: cambiarlo ricompone tutto (nella galleria i cursori applicano solo al
rilascio). Un controllo con `haptic = null` non ha grana. Il confronto di LibrePods è in **pixel**: la stessa app su un
telefono a densità più alta suona la grana a un passo in dp più corto.

## I gesti continui: `FluidHapticDetents` (interno)

Un dito che scorre manda un evento a ogni fotogramma del touchscreen (120, 240 al secondo), e vibrare a ognuno è il ronzio
che fa sembrare economico qualsiasi controllo. `FluidHapticDetents` trasforma il movimento in **tacche** con un pavimento di
tempo di **55 ms** (`DETENT_MIN_GAP_MILLIS`), sopra i 40 ms del motore perché quello è il limite di ciò che il vibratore
separa, questo di ciò che un dito riesce a contare. Per **gradino** (`step`): la maniglia di `FluidSlider` passa da un
ventesimo all'altro (`DragTick`; `Tick` se c'è una tacca, `snapValues`); le **estremità** sono un `Edge` che non subisce il
pavimento e `FluidSlider` lo suona come `Threshold` — che è però fondibile nella rete dei 70 ms del motore —; afferrare la
maniglia già in fondo (`restartAt`) non suona come arrivarci. `FluidScrubber` usa la stessa rete per i suoi passi.

## `fluidHapticsFor`: l'aptica per le View

**Cos'è.** Lo stesso motore del tema per codice che non è Compose: una tastiera (`InputMethodService`), un `View`, un
servizio, un'attività a viste. Una tastiera che chiamava `View.performHapticFeedback` a mano sceglieva da sola le costanti e
non aveva nessuna delle reti; adesso dice un evento del vocabolario e il resto è dell'engine.

```kotlin
fun fluidHapticsFor(
  context: Context,
  enabled: () -> Boolean = { true },
  strength: () -> Float = { EngineHapticsStrength.Default },   // F8.66: la forza, letta a ogni evento
): FluidHaptics

// Un campo del servizio o della vista, MAI uno per evento:
private val haptics = fluidHapticsFor(context, enabled = { prefs.hapticsEnabled }, strength = { prefs.hapticsStrength })
button.setOnClickListener { haptics.play(FluidHapticEvent.Tap) }
keyView.setOnTouchListener { _, e -> if (e.actionMasked == ACTION_DOWN) haptics.play(FluidHapticEvent.KeyTap); false }
```

**Comportamento.** **Creala una volta**: tiene lo stato delle reti (i 70 ms, i 40 ms, il tetto della grana) e chiede al
telefono le primitive una volta sola. `enabled` è letto a **ogni** evento (`EngineSettings.hapticsEnabled`): cambiarlo dalle
impostazioni vale subito. Il ripiego dove le primitive mancano è l'**effetto di fabbrica** più vicino (nessun `View` da cui chiedere
una costante di tocco). Usa `context.applicationContext`. `VIBRATE` lo dichiara `engine-ui`. Dalla F8.74 `play` **non aspetta
il vibratore**: le reti si decidono sul filo di chi chiama, la chiamata al vibratore la fa il filo della coda del processo
(vedi «Il filo: chi aspetta il vibratore»). Si può chiamare dal filo principale a ogni tasto.

**Trappole.** *Sintomo:* un'app che mescola Compose e viste suona **due volte** lo stesso istante. *Causa:* due motori, due
reti che non si parlano; se lo istante lo dici da due parti, dillo da una. *Sintomo:* la tastiera sembra senza forza
distinta fra eventi. *Causa:* sui telefoni senza primitive gli eventi collassano nei quattro effetti di fabbrica (la forza relativa
resta, i dettagli no).

**Versione.** Dalla 3.0; gli effetti di fabbrica e la sua galleria in `GapsDemo` («Aptica senza Compose»).

## Senza vibratore, con l'app spenta, in risparmio energetico

| situazione | `engine` | cosa suona |
|---|---|---|
| nessun vibratore (`hasVibrator` falso) | `Off` | **niente**, mai: né eventi né grana (`FluidHapticsTest`: «senza vibratore il motore è spento») |
| interruttore dell'app spento (`hapticsEnabled = false`) | quello del device | niente, **compresi i tre colpi** del tasto |
| risparmio energetico | quello del device | spariscono i **continui** (`KeyRepeat` compreso) e la **grana**; i controlli, i tre colpi e **`KeyTap`** restano |
| telefono senza primitive, con `hasAmplitudeControl` (F8.66) | `Platform` | la costante per tutto; i **tasti**, con la forza diversa da 1, un colpo breve d'ampiezza regolata (`strengthControl = Amplitude`) |
| telefono senza primitive né ampiezza (F8.66) | `Platform` | la costante, a forza fissa: la forza non cambia niente (`strengthControl = Fixed`) |
| device con primitive complete | `Composition` | composizioni; solo i tre colpi del tasto vanno alla costante |
| device con alcune primitive | `Platform` | per evento: composizione se le ha tutte, costante di piattaforma altrimenti |
| Android < 11 | `Platform` | costanti di Compose (degradano da sole) o, con `fluidHapticsFor`, effetti di fabbrica |
| composizione che il device rifiuta (permesso mancante) | — | ripiego alla costante, **non silenzio** |
| fuori da `FluidTheme` (test, anteprima) | `Off` | niente (`NoOpFluidHaptics`) |

`FluidHapticsImpl.info()` ritorna `FluidHapticsInfo` (motore, vibratore, primitive supportate, cancelli di sistema): è per
una pagina «Prova i feedback», non per decidere a runtime.

## Il registro: `FluidHapticTrace`

**Cos'è.** Il registro di cosa è stato **chiesto** al vibratore e quando. Esiste per una domanda che a dito non ha risposta:
**«una vibrazione per momento» è vero?** Dal polpastrello non si distingue «ne è arrivato uno» da «ne sono arrivati tre e due
sono stati fusi».

**Uso.** Dentro il `FluidTheme` (è lui a installare l'aptica):

```kotlin
val trace = remember { FluidHapticTrace() }          // capacity 240
FluidTheme(settings = settings) {
  ProvideFluidHapticTrace(trace) {
    AppContent()
  }
}
// altrove: trace.rows()   // le 20 righe più nuove per prime, con ritardi e note
```

**Comportamento.**

- È un **decoratore** (`TracingFluidHaptics`): inoltra ogni chiamata al motore vero, tale e quale e nello stesso ordine,
  e ne tiene una copia in una lista limitata (`DefaultCapacity = 240`) e osservabile. Non cambia cosa suona né quando. Senza
  `ProvideFluidHapticTrace` **nessuno lo costruisce**: nessun costo.
- **L'esito è una stima** (`FluidHapticTraceOutcome`): `Played`, `Merged` (fuso nei 70 ms), `Dropped` (troppo vicino al
  precedente dello stesso genere: i 40 ms dei continui, gli 8 ms della grana `Fluid`). L'interfaccia `FluidHaptics` non può dire
  se un evento è suonato, quindi il registro **rifà da solo le reti** del motore di serie con le stesse costanti e un orologio
  suo. Con un motore sotto che non è quello (o spento, o senza vibratore) dice cosa *avrebbe* fatto il motore di serie.
- `rows(maxRows = 20)` / `fluidHapticTraceRows(entries, maxRows)` (pura): righe leggibili, **le più nuove per prime**; i
  granelli consecutivi dello stesso stile a ≤ `FluidHapticTraceGrainRunGapMillis` (150 ms) diventano una riga sola
  («grana LibrePods ×14», con quanti scartati e, per `Fluid`, la forza). `startsMoment` è vero se la riga comincia un momento
  nuovo (≥ 70 ms dalla precedente). I ritardi si calcolano su tutte le voci, non solo su quelle visibili.
- `recording = false` ferma **solo** il registro; `clear()` svuota la lista ma **non** azzera le reti stimate.
- `trace.wrap(delegate)` è idempotente per lo stesso registro.

**Trappole.** *Sintomo:* il registro non mostra niente. *Causa:* `ProvideFluidHapticTrace` messo **fuori** dal `FluidTheme`
(sarebbe sovrascritto). *Sintomo:* un `FluidTheme` annidato «perde» il registro. *Causa:* ne crea un'aptica nuova;
dentro richiama `ProvideFluidHapticTrace { … }` **senza argomenti** (rimette quello ereditato, `LocalFluidHapticTrace`).
*Sintomo:* i controlli della pagina di taratura riempiono il registro che stanno guardando. *Causa:* vanno sotto l'aptica «vera»
(`(LocalFluidHaptics.current as? TracingFluidHaptics)?.delegate`), come fa `HapticLab`.

## Come si scrive un test aptico

Tre livelli, dal più economico. Non c'è una fixture condivisa: ogni file di test si scrive la sua (10 righe).

**1. Il motore, con una porta finta (JVM puro).** È dove si provano i cancelli, le reti e i ripieghi. Implementa
`HapticPort` e inietta **l'orologio**, o due eventi nello stesso millisecondo si fondono:

```kotlin
private class FakePort(
  override val hasVibrator: Boolean = true,
  private val primitives: Set<Int> = HapticPrimitive.all.toSet(),
  override var systemHapticsEnabled: Boolean = true,
  override var powerSave: Boolean = false,
) : HapticPort {
  val compositions = mutableListOf<List<HapticPrimitiveStep>>()
  val platforms = mutableListOf<HapticFeedbackType>()
  var vibrateSucceeds = true                                   // falso: il motore deve ripiegare
  override fun supportedPrimitives(ids: IntArray) = ids.filter { it in primitives }.toSet()
  override fun vibrate(steps: List<HapticPrimitiveStep>, attention: Boolean): Boolean {
    if (!vibrateSucceeds) return false
    compositions += steps; return true
  }
  override fun platform(type: HapticFeedbackType) { platforms += type }
}

@Test fun `due eventi di controllo nello stesso momento suonano una volta sola`() {
  var now = 1_000L
  val port = FakePort()
  val haptics = FluidHapticsImpl(port, enabled = { true }, clock = { now })
  haptics.play(FluidHapticEvent.Tap)
  now += 16
  haptics.play(FluidHapticEvent.Open)                     // fuso
  assertEquals(1, port.compositions.size)
  now += FluidHapticPatterns.CoalesceWindowMillis          // 70 ms: un momento nuovo
  haptics.play(FluidHapticEvent.Open)
  assertEquals(2, port.compositions.size)
}
```

`FluidHapticsImpl` costruito così chiama la porta **sul filo della prova**, subito (F8.74): niente coda, niente attese,
le prove restano deterministiche. La coda dei motori dell'engine si prova con un costruttore interno e una coda propria
(`F8p74HapticQueueTest`).

Per un test di `fluidHapticsFor` («senza `View`») la stessa porta annota `predefinedHapticFor(type)`
(`FluidViewlessHapticsTest`). Per i vocabolari: scorri `FluidHapticEvent.entries` come fanno i test esistenti.

**2. Un componente, con un `FluidHaptics` finto (Robolectric + Compose).** Il finto **registra tutto** quello che il
componente chiede, **prima** delle reti; va messo **dentro** `FluidTheme` (il tema installa il suo e sovrascriverebbe il tuo):

```kotlin
private class TickHaptics : FluidHaptics {
  override val engine = FluidHapticEngine.Composition
  val played = mutableListOf<FluidHapticEvent>()
  var grains = 0
  override fun play(event: FluidHapticEvent) { played += event }
  override fun grain(intensity: Float, style: FluidHapticGrainStyle) { grains++ }
}

FluidTheme(settings = remember { EngineSettings() }) {
  CompositionLocalProvider(LocalFluidHaptics provides haptics) { /* il componente */ }
}
// poi: onNodeWithTag("button").performTouchInput { down(center); up() }
assertEquals(listOf(FluidHapticEvent.PressDown, FluidHapticEvent.PressRelease, FluidHapticEvent.PressClick), haptics.played)
```

Con un finto **non puoi** provare «una vibrazione per momento»: la rete vive in `FluidHapticsImpl`, e il finto vede *tutte*
le chiamate. Per provarla di punta a punta avvolgi un `FluidHapticsImpl(FakePort, clock)` oppure guarda gli esiti
(`Merged`) di un `FluidHapticTrace`.

**3. Il registro (JVM puro).** `FluidHapticTrace(capacity = 16, clock = clock)` con un orologio a mano e `trace.wrap(finto)`:
si prova che inoltra tale e quale e che `Played`/`Merged`/`Dropped` dicano la stessa cosa del motore
(`FluidHapticTraceTest`).

Per la grana: `touchMove` e la grana stanno in `FluidHapticGrainTest` (pura, il tempo è quello degli eventi, nessun orologio
proprio) e in `FluidPressTest`; un trascinamento «piano non vibra, veloce sì» è in `FluidButtonDragTest` con passi da 8 ms.

## Token, costanti, Defaults

| costante | valore | dove |
|---|---|---|
| `FluidHapticPatterns.CoalesceWindowMillis` | 70 ms | la finestra della rete dei controlli |
| `FluidHapticsImpl.CONTINUOUS_MIN_GAP_MILLIS` | 40 ms | pavimento dei tick continui |
| `FluidHapticsImpl.GRAIN_MIN_GAP_MILLIS` | 8 ms | tetto della grana `Fluid` |
| `FluidHapticsImpl.KEY_REPEAT_MIN_GAP_MILLIS` | 50 ms | il passo della ripetizione del Cancella (`KeyRepeat`), F8.66 |
| `FluidHapticsImpl.KEY_ONE_SHOT_MILLIS` | 12 ms | la durata del colpo d'ampiezza regolata dei tasti, dove non ci sono primitive (da tarare in mano) |
| `EngineHapticsStrength.Min` / `Default` / `Max` | 0,5 / 1 / 2 | i limiti della forza (`EngineSettings.hapticsStrength`), F8.66; `coerce` li impone |
| `FluidHapticDetents.DETENT_MIN_GAP_MILLIS` | 55 ms | pavimento fra due tacche di un gesto (interna) |
| `FluidHapticGrainConfig.Default` | vedi la tabella della grana | di serie `style = LibrePods`, 350 px² |
| `FluidHapticTrace.DefaultCapacity` / `DefaultRows` | 240 / 20 | |
| `FluidHapticTraceGrainRunGapMillis` | 150 ms | due granelli più lontani non sono la stessa fila |
| `FluidHapticPatterns.controlEvents`, `coalescible`, `platformOnly`, `primitivesUsed` | insiemi | appartenenze |
| `FluidHapticPatterns.keyEvents`, `keyAmplitude(event, strength)` | `{KeyTap, KeyRepeat}`, 1–255 | i due eventi della digitazione e l'ampiezza del loro colpo d'ampiezza regolata (F8.66) |
| `HapticPrimitive.CLICK … LOW_TICK` | 1…8 | gli stessi valori di Android (API 30+), tenuti come costanti proprie perché i pattern si provano sul computer, dove `VibrationEffect` non esiste |

## Cosa è verificato dai test

- `FluidHapticsTest` (JVM): ogni evento ha composizione (o lista vuota se solo di piattaforma), ripiego e scale in 0..1;
  nessun pattern oltre 400 ms e nessun controllo oltre 120; con tutte le primitive si compone, altrimenti si ripiega **evento
  per evento**; l'interruttore dell'app zittisce; l'impostazione tattile di sistema **non** zittisce; se la composizione non
  parte resta la costante; il risparmio energetico toglie i continui e lascia i controlli; i continui si diradano a 40 ms;
  due controlli nello stesso momento suonano una volta, esiti e allerte mai scartati e i tick non armano la rete; `Open` è un
  solo `CLICK`; le allerte vibrano con l'attenzione delle notifiche; senza vibratore niente; i tre colpi del tasto in coda al
  vocabolario, a costante di piattaforma, non continui né fondibili, non armano la rete, rispettano interruttore e vibratore ma
  **non il risparmio energetico**; la grana di LibrePods (un tick a ogni evento, senza tetto) e quella dell'engine (dosata,
  col pavimento).
- `FluidHapticGrainTest`: a passo d'uomo mai, veloce un treno senza granelli più vicini del pavimento, più forte se corre,
  isteresi, passi irregolari ma stesso seme = stesso treno, eventi dello stesso istante sommati, gesto nuovo da fermo;
  per LibrePods `Δ² > 350` e nessun altro, senza memoria, soglia in pixel, tarabile.
- `FluidHapticDetentsTest`: una tacca per passo e niente prima del primo passo intero; strada contata sul percorso; un dito
  veloce non diventa un ronzio; il colpo in fondo passa sempre; afferrare in fondo non suona come arrivarci.
- `FluidHapticTraceTest` (23): decoratore tale e quale, capacità, `recording`/`clear`, fusione e scarto stimati, righe e file
  di granelli. `FluidViewlessHapticsTest`: gli id degli effetti di fabbrica sono quelli di Android (confrontati con
  `VibrationEffect`), ogni ripiego ha un effetto, la forza relativa sopravvive, il motore senza `View` compone o ripiega e
  rispetta interruttore e rete dei 70 ms.
- `FluidButtonDragTest` / `FluidButtonGripTest` (sample): un tap suona esattamente `PressDown`, `PressRelease`, `PressClick`;
  `haptic = null` non suona niente; un altro evento sostituisce il click e tiene contatto e rilascio; trascinato piano non
  vibra, veloce sì.
- `FluidKeyHapticsTest` (JVM, F8.66, 28): dieci tasti a 40 ms suonano dieci volte (e dieci `Tap` solo cinque); nessun pavimento a 15 ms;
  il tasto non si fonde e non arma la rete; la ripetizione al più ogni 50 ms (49 no, 50 sì), col passo suo; il risparmio energetico toglie
  la ripetizione e non il tasto; interruttore, vibratore e uso «tocco» come per gli altri; la forza di serie non cambia nessuna
  composizione; la forza arriva a ogni colpo (ritardi intatti, sempre in 0–1) e si rilegge a ogni evento; le allerte non si attenuano;
  un valore matto si riporta nei limiti; la grana `Fluid` la segue e quella di LibrePods no; i tre colpi del tasto che cresce restano
  costanti; senza primitive né ampiezza la forza è fissa; con l'ampiezza i tasti suonano un colpo regolato (e a forza 1 la costante);
  se il colpo regolato non parte resta la costante; i due eventi in coda al vocabolario; il registro stima il tasto sempre suonato e
  la ripetizione col suo passo.
- `F8p74PlayDoesNotWaitTest` (JVM, F8.74, cade sulla base): venti tasti su un vibratore finto da 5 ms, `play` non lo aspetta
  e il vibratore non è mai chiamato dal filo di chi suona; i colpi arrivano tutti, in ordine. `F8p74HapticQueueTest` (9): sotto
  una raffica di 600 eventi di ogni genere la coda consegna gli stessi colpi del motore sincrono, nello stesso ordine, su tre
  telefoni (con le primitive, senza, con l'ampiezza); due motori sulla stessa coda nell'ordine delle chiamate; l'interruttore
  spento a metà raffica ritira i colpi in coda (eventi e grana); col tema la costante resta sul filo di chi chiama a coda vuota
  e passa dal filo principale, in ordine, se no; il filo si ferma da solo, non tiene in vita il motore e riparte; uno per
  coda, demone; la coda piena scarta e conta; l'anello cresce senza perdere niente. `F8p74HapticQueueMisuraTest`: le misure
  al PC (prima e dopo, ritardo, memoria).
- **Non verificato da nessun test:** quanto *sembrano* i pattern in mano (si tarano sul telefono con «Prova i feedback»),
  e il comportamento di un vibratore reale che tronca un'altra vibrazione.

## Dove guardare

| file (`engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/haptics/`) | cosa c'è |
|---|---|
| `FluidHaptics.kt` | `FluidHapticEvent` (il vocabolario), `FluidHaptics`, `NoOpFluidHaptics`, `HapticPrimitive`, `HapticPrimitiveStep`, `FluidHapticPatterns` (pattern, ripieghi, insiemi, finestra) |
| `AndroidFluidHaptics.kt` | `HapticPort`, `FluidHapticsImpl` (cancelli, reti), `AndroidHapticPort`, `fluidHapticsFor`, `rememberAndroidFluidHaptics`, `FluidHapticsInfo` |
| `FluidHapticQueue.kt` | la coda del processo e il suo filo (`FluidHapticQueue`), dove va il colpo (`FluidHapticDelivery`), il salto sul filo principale del tema (`AndroidMainThreadHop`): tutti interni, F8.74 |
| `FluidViewlessHaptics.kt` | gli effetti di fabbrica (`PredefinedHaptic`) e le forme d'onda per Android 8-9 (interni) |
| `FluidHapticGrain.kt` | `FluidHapticGrainStyle`, `FluidHapticGrainConfig`, `LocalFluidHapticGrainConfig`, l'algoritmo (interno) |
| `FluidHapticDetents.kt` | le tacche dei gesti continui, 55 ms (interno; le usano `FluidSlider` e `FluidScrubber`) |
| `FluidHapticTrace.kt` | `FluidHapticTrace`, `TracingFluidHaptics`, `ProvideFluidHapticTrace`, `fluidHapticTraceRows` |

`EngineSettings.hapticsStrength` e `EngineHapticsStrength` stanno in `engine-foundation` (`EngineSettings.kt`); la persistenza
(`setHapticsStrength`, chiave `haptics_strength`, scritta solo se diversa da 1) in `engine-storage`.

Chi guida la grana e i tre colpi è `fluid/FluidPress.kt` + `fluid/FluidButtonGesture.kt` (vedi [movimento.md](movimento.md));
la galleria per giudicarli è `sample/.../HapticLab.kt` e la sezione «Da provare».
