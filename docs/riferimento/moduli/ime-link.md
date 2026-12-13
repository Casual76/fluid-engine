<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ime-link.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ime-link

**La tastiera su misura** (R38, K-13 e K-14): il modulo comune del contratto «Tastiera su misura» **v1.1** fra le app
Pampa e la Fluid Keyboard. Pacchetto `dev.antigravity.fluidengine.imelink`. La copia di riferimento del contratto,
identica byte per byte a quella della tastiera (versione 3, 13/12/2026, con le aggiunte P1…P7), è in
[`../contratti/k13-tastiera-su-misura-v1.1.md`](../contratti/k13-tastiera-su-misura-v1.1.md) (la v1 precedente resta in
[`../contratti/k13-tastiera-su-misura-v1.md`](../contratti/k13-tastiera-su-misura-v1.md)): **è la specifica**, questa
scheda dice come si usa il modulo e cosa il modulo ha fissato dove il contratto lasciava libertà.

Quattro cose, in un posto solo:

1. **l'aspetto** che un campo chiede alla tastiera mentre è a fuoco (`FluidKeyboardLook`: lo scrive l'app, lo legge la
   tastiera);
2. **la dettatura in sincronia e la zona dei tasti (`canvas`, 1.1)**: una sessione sola, un microfono solo, quello
   dell'app (`FluidVoiceLink` dal lato dell'app, `FluidVoiceKeyboardSession` dal lato della tastiera, `FluidVoiceCanvas`
   per le misure della zona dei tasti e il tetto della luce);
3. **le impostazioni della voce** (lingua, stile, vocabolario) lette dal provider della tastiera
   (`FluidVoiceSettingsReader`);
4. **la fiducia**: l'impronta del certificato Pampa e l'elenco dei pacchetti tastiera (`FluidImeLinkTrust`).

È **opt-in** e **puro Android e Compose**: non dipende da nessun modulo dell'engine (né `engine-ai`, né `engine-ai-ui`,
né `engine-ui`), così lo include anche la tastiera senza portarsi dietro il design system. **Il contratto e il modulo
hanno lo stesso numero di versione** (`FluidImeLinkContract.ContractVersion` = 1, `ModuleVersion` = `"1.1"`): tutte le
aggiunte 1.1 (P1…P7) sono compatibili e i gettoni restano `look=1`, `voice=1` e `/1` (§ 7). Le firme JVM v1.0 modificate
restano nel bytecode come `@Deprecated(level = HIDDEN)`.

Catalogo delle firme: [`../api/ime-link.md`](../api/ime-link.md) (generato).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| vestire la tastiera con lo stile del mio campo (Compose) | `rememberFluidImeLink(look = …)` + `FluidImeLinkHost(link) { BasicTextField(…, keyboardOptions = link.keyboardOptions(…)) }` |
| lo stesso con un `EditText` | `FluidImeLinkEditText` con `imeLink = FluidImeLink(context, look)`; con un `EditText` di un'altra libreria `link.bind(editText)` e, nella sua `onCreateInputConnection`, `link.onCreateInputConnection(outAttrs, super…, this)` |
| cambiare l'aspetto mentre il campo è aperto | assegna `link.look`: il modulo riscrive la stringa e fa ripartire il campo (§ 3.4) |
| un campo con la mia dettatura e il tasto microfono della tastiera | `rememberFluidVoiceLink(listener)` passato a `rememberFluidImeLink(voice = …)`; lo stato con `setState`, il livello con `sendLevel`; in 1.1 `voice.canvas` e `onCanvasChanged` per disegnare le parole nella zona dei tasti |
| sapere se la mia finestra copre la zona di `canvas` e dov'è il tetto della luce (P3, P7) | `voice.canvas.effectiveForWindow(…)`, `zoneInWindow(…)`, `glowCeilingInScreen(…)` |
| una chat temporanea che non deve imparare | `noPersonalizedLearning = true`: il segnale di Android (`IME_FLAG_NO_PERSONALIZED_LEARNING`), e `voice.incognito` vero |
| lingua, stile e vocabolario della dettatura | `FluidVoiceSettingsReader(context).read()` fuori dal thread principale, `observe { … }` per i cambi |
| **la tastiera**: cosa vale nel campo che si apre (accessibilità P1, layout, `canvas` P3, fascio P4) | `FluidImeLinkKeyboard.decide(service, …, layoutMode = …)` in `onStartInput`; `decision.canvasFor(topPx, bottomPx)`, `decision.opaqueBedColor(darkTheme)` |
| **la tastiera**: la sessione unica (con `canvas`, ✕ immediata e timeout 10 s) | `FluidVoiceKeyboardSession`: `start(ic, incognito, canvas)`, `sendCanvas`, `listen`, `cancel`, `onAppPrivateCommand`, `tick`, `appOwnsKeyZone`, `keyboardDrawsGlow` |
| **la tastiera**: il provider delle impostazioni | `FluidVoiceSettingsContract.settingsCursor`, `vocabularyCursor`, `isCallerTrusted` |
| scrivere la stringa a mano | **mai** (§ 2): la scrive `FluidKeyboardLook.privateImeOptions` |

## Ricette per l'app

Aggiungi il modulo (`implementation project(':engine-ime-link')`, o `-Modules …,engine-ime-link` con
`engine-install.ps1`). Il suo manifest porta già le `<queries>` dei pacchetti tastiera e lo `uses-permission` di
`READ_VOICE_SETTINGS`: l'app **non** dichiara il permesso (lo fa solo la tastiera, § 5.2).

### L'aspetto

```kotlin
val ariaLook = FluidKeyboardLook(
  id = "aria",
  mode = FluidKeyboardLook.Mode.Light,
  bed = FluidKeyboardLook.Bed.Glass,
  bar = FluidKeyboardLook.Bar.Clear,
  pearl = false,
  tools = false,
  glowBy = FluidKeyboardLook.GlowBy.App,
  colors = FluidKeyboardLook.Palette(
    bedColors = listOf(0x40F4F1FA),
    bedFallback = 0x73F4F1FA,                       // il velo dove la sfocatura fra finestre non c'è (Samsung)
    under = listOf(0xFFE9D8F5.toInt(), 0xFF7A5CFF.toInt()), // la pagina sotto, compresa la luce al massimo
    key = 0xC7FFFFFF.toInt(),
    accent = 0xFF7A5CFF.toInt(),
    glow = FluidKeyboardLook.Glow.Aurora,
  ),
  darkColors = FluidKeyboardLook.Palette(key = 0xCC2A2E38.toInt()), // le chiavi d.
)

val link = rememberFluidImeLink(look = if (thinking) ariaThinkingLook else ariaLook)
FluidImeLinkHost(link) {
  BasicTextField(state, keyboardOptions = link.keyboardOptions(KeyboardOptions(imeAction = ImeAction.Send)))
}
```

- **Tutte e due le cose servono**: `keyboardOptions` scrive i gettoni nel campo, `FluidImeLinkHost` li tiene giusti a
  ogni ripartenza (anche se Compose avesse ancora le opzioni di prima) e riceve i comandi.
- **Cambiare l'aspetto** è assegnare un altro `look` (o passarlo a `rememberFluidImeLink`): il campo riparte da solo,
  la tastiera fa una dissolvenza breve. Va bene per un cambio di stato della pagina, **non per animare** (§ 3.4).
- Il costruttore è **severo**: un valore fuori dalle regole di § 3.2 lancia subito, così lo vedi nelle tue prove invece
  di mandare una chiave che la tastiera butterebbe.
- Cosa deve fare la pagina con `clear` e `glass` (disegnare fino in fondo allo schermo, seguire `WindowInsets.ime`
  animato, dare `under` e `bedFallback`, sfocare da sé sui Samsung) è in § 3.5–3.7 del contratto: il modulo non lo fa.
- Le View: `FluidImeLinkEditText(context).apply { imeLink = FluidImeLink(context, ariaLook) }`. Ogni connessione
  d'input passa da `FluidImeLink.onCreateInputConnection`, come in Compose: il tipo di campo si rilegge a ogni apertura
  (un campo diventato password perde i gettoni da solo), la fiducia nella tastiera si prende per connessione, il «non
  imparare» messo dall'app resta. Con un `EditText` di un'altra libreria (Material, AppCompat) fai lo stesso:

  ```kotlin
  override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
    link.onCreateInputConnection(outAttrs, super.onCreateInputConnection(outAttrs), this)
  ```

  più `link.bind(editText)` per scrivere i gettoni e far ripartire il campo quando cambia l'aspetto. Il percorso più
  povero (`onPrivateIMECommand` → `link.onPrivateImeCommand`) controlla la tastiera attiva ma non sa da quale
  connessione arriva il comando: va bene solo se non puoi ridefinire `onCreateInputConnection`.

### La sessione unica (la tua dettatura comandata anche dalla tastiera)

```kotlin
val voice = rememberFluidVoiceLink(object : FluidVoiceLink.Listener {
  override fun onListen() = dictation.start()          // poi voice.setState(Listening) o Error(MicDenied)
  override fun onStop() = dictation.stopAndWrite()     // poi Processing, Done
  override fun onCancel() = dictation.cancel()         // poi Idle
  override fun onSettingsChanged(revision: Long) {
    if (settingsReader.isNewRevision(revision)) scope.launch(Dispatchers.IO) { settings = settingsReader.read() }
  }
  override fun onCanvasChanged(canvas: FluidVoiceCanvas) {
    // 1.1 (§ 4.4): true con topPx/bottomPx -> disegna le parole dal vivo nella zona e il fascio con ceiling;
    // false (o finestra che non copre tutta la zona: canvas.effectiveForWindow(...)) -> parole sopra la tastiera.
    keyboardCanvas = canvas
  }
})
val link = rememberFluidImeLink(look = ariaLook, voice = voice)

// dalla tua dettatura, qualunque sia il pulsante che l'ha accesa:
voice.setState(FluidVoiceState.Listening)
voice.sendLevel(rms)                                     // quante volte vuoi: partono al più 20 al secondo
// tocco sulle parole dal vivo («inserisci così com'è», P5): direttamente a Done, senza Processing
voice.setState(FluidVoiceState.Done)
voice.setState(FluidVoiceState.Error, FluidVoiceError.Network)
```

- **Il microfono è tuo** (`RECORD_AUDIO` tuo): la tastiera non ne apre uno suo in quel campo. Il testo lo scrivi tu nel
  tuo campo; alla tastiera arrivano solo comandi, stato, livello, sessione, codici, `revision` e, con `canvas` (1.1),
  un booleano e due misure in px (§ 6.3).
- **Lo stato lo dici sempre**, anche quando l'ascolto parte dal tuo pulsante: la tastiera mostra lo stesso stato. Al
  `query` d'inizio campo risponde il modulo da solo con lo stato attuale. Il passaggio diretto da `Listening` (o
  `Processing`) a `Done` senza `Processing` è normale (1.1, P5: l'utente ha toccato le parole dal vivo).
- **Zona dei tasti e fascio (`canvas`, 1.1, P2/P3/P4/P7)**: `voice.canvas` parte sempre da `FluidVoiceCanvas.Unavailable`
  (con tastiere 1.0 l'app fa come con `false`). Con `available == true`, verifica sempre che la finestra dell'app copra
  tutta la zona con `effectiveForWindow(...)` / `zoneInWindow(...)`: in multi-finestra, finestra libera o pop-up non a
  schermo intero vale `false`. Il bordo alto della zona (`glowCeilingInScreen(screenHeightPx, imeBottomPx)`) è anche
  il `ceiling` da passare a `FluidDictationGlow` (P7). Quando `canvas` è `false` (o in incognito), `voice.appDrawsKeyboardGlow`
  è falso: l'app mostra le parole nella sua pagina e il fascio sotto la tastiera lo disegna la tastiera (P4).
- **Se non rispondi a un `listen` entro 1 s**, o se durante `listening` non mandi né `state` né `level` per **10 s**
  (1.1, § 4.4), la tastiera torna ai tasti e dice «L'app non risponde»: chiama `setState` subito, anche solo con `Error`.
- **L'incognito è una proprietà della sessione**: con `voice.incognito` vero non usare il vocabolario, non salvare la
  dettatura nella tua cronologia e non imparare; `canvas` resta sempre `Unavailable`.
- **TalkBack (P6, § 4.3–4.4)**: gli stati li annunci tu, che possiedi il microfono; la tastiera non li ripete. L'area
  delle parole è un pulsante con azione `FluidVoiceLinkContract.liveTextCommitAction(context)` («inserire così com'è»).

### Le impostazioni della voce

```kotlin
val reader = FluidVoiceSettingsReader(context, defaults = mieSerie)   // un'istanza per l'app
val settings = withContext(Dispatchers.IO) { reader.read() }
if (!settings.fromKeyboard) { /* settings.source dice perché: NoKeyboard, PermissionDenied, Locked, Unavailable */ }
val handle = reader.observe { scope.launch(Dispatchers.IO) { settings = reader.read() } }   // handle.close() alla fine
```

- **`observe` non fa mai cadere l'app.** Da Android 8 il sistema lancia `SecurityException` a chi osserva
  un'autorità che non c'è o senza il permesso di lettura: il modulo osserva solo il provider della tastiera affidabile,
  solo col permesso, e se il sistema rifiuta scrive il motivo nel registro e restituisce un risultato che non osserva
  niente. **Senza tastiera o senza permesso non osserva niente**: richiama `observe` al rientro nell'app o al primo
  segnale `settings` della tastiera (quando arriva, la tastiera c'è).
- Con la tastiera vera e la `.debug` installate insieme si legge (e si osserva) quella **attiva**, se è in elenco:
  i segnali `settings` portano la sua `revision`.

- Il lettore legge **solo dal provider di una tastiera Pampa affidabile** (pacchetto in elenco, firma Pampa,
  proprietario vero dell'autorità); altrimenti i valori di serie (`FluidVoiceSettings.defaults`, o i tuoi).
- **Prima dello sblocco** (Direct Boot) e **senza il permesso** usa i valori di serie e lo scrive nel registro di prova,
  solo col motivo. `toString()` non mostra mai i valori: il vocabolario e l'istruzione sono dati dell'utente, si usano
  solo per la dettatura in corso e non finiscono nei registri (§ 6.6).

## Ricette per la tastiera

```kotlin
override fun onStartInput(info: EditorInfo, restarting: Boolean) {
  decision = FluidImeLinkKeyboard.decide(
    this, manualIncognito = incognito, appsMayStyle = prefs.appsMayStyle, layoutMode = currentLayoutMode,
  )
  Log.d(TAG, decision.reading.logLine())                // solo l'id del campo e «aspetto valido o no»
  applyLook(decision.look, animations = decision.lookAnimations, opaqueBed = decision.opaqueBedColor(darkTheme))
  if (decision.voiceSession) {
    // 1.1 (§ 4.4): manda `query` e subito dopo `canvas` (false se coprente, incognito, fluttuante/una mano/divisa).
    voice.start(currentInputConnection, decision.incognito, decision.canvasFor(barHeightPx, bottomInsetPx))
    if (decision.settingsSignal) voice.settingsChanged(currentInputConnection, settingsRevision)
  }
}
override fun onAppPrivateCommand(action: String, data: Bundle?) {
  when (voice.onAppPrivateCommand(action, data)) {
    FluidVoiceKeyboardSession.Outcome.StartedListening -> { currentInputConnection.finishComposingText(); redraw() }
    FluidVoiceKeyboardSession.Outcome.Updated -> redraw()
    FluidVoiceKeyboardSession.Outcome.Ignored -> Unit
  }
  scheduleTick(voice.nextDeadline())                    // a quell'ora: if (voice.tick()) redraw()
}
override fun onFinishInput() = voice.end()
```

- La decisione applica § 3.3, § 4.4 e § 6.1 in ordine: campi password e speciali e schermo bloccato → spento tutto; firma
  dell'app (uid della binding = `EditorInfo.packageName`, firma Pampa, nessun elenco) → altrimenti la tastiera resta
  normale; incognito → niente aspetto, niente `settings` e `canvas` falso, la sessione unica resta con `incognito: true`;
  l'interruttore «Lascia che le app Pampa cambino l'aspetto» spento → niente aspetto e `canvas` falso.
- **Accessibilità (P1, § 3.3):** «Riduci movimento» (`isReducedMotion`) spegne solo `lookAnimations` lasciando attive
  trasparenze e `canvas`; contrasto elevato (`isHighContrast`, `UiModeManager.getContrast()` da Android 14) e «meno
  trasparenza» (`isReducedTransparency`, `disable_window_blurs` e `accessibility_reduce_transparency` su One UI)
  spengono `allowTransparency` e forniscono il colore pieno del fondo con `decision.opaqueBedColor(darkTheme)` (primo di
  `under` o di `bedColors`), tenendo sempre i colori dell'aspetto.
- **Zona dei tasti e fascio (P2/P3/P4):** `decision.canvasAllowed` è vero solo con sessione unica, `bed` `clear`/`glass`,
  `glowBy:app`, trasparenze attive e `LayoutMode.Full` (sempre falso con `Floating`, `OneHanded`, `Split`). A ogni
  cambio a campo aperto (incognito, accessibilità, interruttore, altezza, rotazione, disposizione) la tastiera rimanda
  `voice.sendCanvas(ic, decision.canvasFor(topPx, bottomPx))`. Durante `listening`/`processing`, `voice.appOwnsKeyZone`
  dice quando lasciare toccabili i soli «Fine» e ✕; `voice.keyboardDrawsGlow` dice quando il fascio (`FluidDictationGlow`)
  lo disegna la tastiera col `level` dell'app (P4).
- **Difese se l'app si blocca (§ 4.4):** `voice.cancel(ic)` (la ✕) **rimette subito i tasti** lato tastiera (`Idle`,
  `appOwnsKeyZone = false`, `suggestionsPaused = false`) senza aspettare l'app, poi manda `cancel`; durante `listening`
  dopo **10 s** senza `state` né `level` (`ListeningSilenceTimeoutMillis`) `voice.tick()` torna automaticamente ai tasti
  con `appNotResponding = true` (mai durante `processing`, dove la ✕ resta disponibile).
- **TalkBack (P6, § 4.3):** mentre `voice.appAnnouncesState` è vero la tastiera non ripete gli annunci di stato, e
  descrive «Fine» e ✕ con `FluidVoiceLinkContract.doneButtonDescription(context)` e `cancelButtonDescription(context)`.
- Un campo senza gettoni del contratto non chiama il `PackageManager`.
- In sessione unica il tasto microfono chiama `voice.listen` / `stop` / `cancel`, mai un microfono suo; `appNotResponding`
  dice quando mostrare «L'app non risponde»; `level` va a riposo da solo dopo 500 ms senza livelli; `suggestionsPaused`
  dice quando sospendere suggerimenti e correzione.
- Il provider: `query` risponde con `FluidVoiceSettingsContract.settingsCursor(…)` e `vocabularyCursor(…)` solo se
  `FluidVoiceSettingsContract.isCallerTrusted(context)`, e a ogni cambio `notifyChange` sugli URI. Il manifest della
  tastiera dichiara il permesso `READ_VOICE_SETTINGS` con `protectionLevel="signature"` e il provider con
  `readPermission`, esportato in sola lettura, `directBootAware` no.

## Cosa ha fissato il modulo

Dove il contratto dice «la fissa il modulo» o lascia libertà:

| punto | scelta |
|---|---|
| scrittura della stringa (§ 3.1) | `dev.pampa.keyboard.look=1`, poi `;chiave:valore` **nell'ordine della tabella di § 3.2**, poi le chiavi `d.` nello stesso ordine. Colori `AARRGGBB` maiuscoli (il lettore accetta anche le minuscole), liste con `/`, misure solo cifre, `pearl`/`tools` `on`/`off`. Una chiave che manca non si scrive |
| `d.` (§ 3.1) | vale **solo per le chiavi di colore** (`bedColors`, `bedFallback`, `under`, `key`, `fn`, `ink`, `fnInk`, `edge`, `press`, `accent`, `glow`); un `d.bed` è una chiave sconosciuta |
| tetto del gettone | 1.024 caratteri dal nome del gettone alla fine; 1.024 esatti valgono. Il costruttore lancia oltre (con le chiavi della v1 non ci si arriva), il lettore ignora tutto |
| chiave ripetuta | vale la prima; le ripetizioni si ignorano come chiavi sbagliate |
| `glowBy:app` con un fondo che non è `glass` o `clear` | nel lettore è un valore sbagliato: si ignora solo `glowBy`; il costruttore lancia |
| più gettoni dell'aspetto nella stessa stringa | vale il primo |
| `dev.pampa.voice=2` (o altro) | non è il gettone della v1: niente sessione unica |
| errore sconosciuto in uno `state` | vale `unavailable` |
| un'azione `dev.pampa.voice.*` sconosciuta | si ignora (§ 7) |
| numero di sessione | un contatore **unico per processo**, sempre crescente: ogni `listening` dopo uno stato diverso prende il numero dopo l'ultimo dato a qualunque campo, e un campo che si apre parte almeno dall'ultimo. Così un messaggio in ritardo del campo di prima non fa ignorare il campo nuovo. La tastiera accetta la stessa sessione o una più nuova, e il livello solo della sessione in ascolto |
| `listen` a cui il `Listener` non risponde mentre l'app ascolta già («continua») | il modulo rimanda da sé lo `state` `listening`; dal lato della tastiera, se allo scadere del secondo l'ultimo stato è `listening`, niente riposo e niente «L'app non risponde» |
| limite del livello | 20 al secondo = un livello ogni 50 ms al più; quelli in più si **scartano** (il fascio ha attacco e rilascio suoi) |
| tempi limite | 1 s per lo `state` dopo un `listen`, 500 ms di silenzio del livello, **10 s** di silenzio totale dell'app (né `state` né `level`) durante `listening` (1.1, § 4.4): costanti di `FluidVoiceLinkContract` |
| `dev.pampa.voice.canvas` (1.1) | `value: Boolean`, con `top` e `bottom` (`Int >= 0`, px) solo quando `value == true`; pacchetti malformati/negativi chiudono in sicurezza su `FluidVoiceCanvas.Unavailable`. Passa dagli stessi controlli di fiducia (`CN=Pampa`, generazione connessione, campo linkabile, schermo sbloccato); in incognito vale sempre `Unavailable`. Zero testo utente nel canale |
| copertura della finestra per `canvas` (1.1) | `FluidVoiceCanvas.isCoveredBy` / `effectiveForWindow` / `zoneInWindow`: richiede larghezza piena (`left <= 0 && right >= screenWidth`) e copertura verticale (`top <= zoneTop && bottom >= zoneBottom`); in multi-finestra, finestra libera o pop-up non coprente ripiega su `Unavailable` |
| ✕ «Annulla» (1.1) | `FluidVoiceKeyboardSession.cancel` rimette subito `state = Idle`, `appOwnsKeyZone = false` e `suggestionsPaused = false` lato tastiera prima di mandare `cancel`, così i tasti tornano anche se l'app è bloccata |
| l'IME attivo, dal lato dell'app | `Settings.Secure.DEFAULT_INPUT_METHOD`, poi pacchetto in elenco e firma |
| la fiducia, dal lato dell'app | **per connessione d'input**: ogni connessione ha un numero e la fiducia presa quando nasce. I comandi di una connessione di prima, o di una connessione nata mentre l'IME attivo era un'altra tastiera, si buttano anche se intanto l'impostazione dice Fluid Keyboard: chiude la corsa al cambio di tastiera (il sistema scrive l'impostazione prima di scollegare la tastiera di prima). Ogni `state` ricontrolla anche l'IME attivo; i `level` una volta per connessione |
| comandi da una tastiera non affidabile | si ignorano **tutti** (non solo `listen` e `settings`), e all'IME non affidabile non parte niente: il contratto con lei è spento dai due lati |
| `ignoredKeys` del lettore | solo nomi di chiavi della v1 (con o senza `d.`); le coppie con un nome che la v1 non conosce si contano in `unknownKeys`. La stringa si legge prima del controllo della firma, quindi può venire da qualunque app: nei registri solo `logLine()` |
| a schermo bloccato, lato app | comandi ignorati e nessun invio |
| `query` | la risposta (`state`) la manda il modulo da solo |
| incognito lato app | vero se l'ultimo `query` o `listen` del campo porta `incognito: true`, o se il campo ha `IME_FLAG_NO_PERSONALIZED_LEARNING`; un `settings` in incognito si ignora |
| Android 8 | vale solo l'**unico** firmatario: un APK con più firmatari non vale (come `hasSigningCertificate` senza storia di rotazione) |
| colonne del provider | `languages` è una stringa coi tag separati da virgole, la principale per prima; `custom_instruction` null fuori da `custom` |
| valori del provider fuori dalle regole | lingua non valida → quella di serie; stile sconosciuto → quello di serie; `silence_ms` non in 4.000/8.000/15.000 → quello di serie; istruzione tagliata a 500 su un confine di carattere (un'emoji a cavallo resta fuori); tag delle lingue solo ASCII (BCP-47); parole vuote o oltre 64 caratteri scartate, al più 400 parole: i tetti di K-01 (`AiAssistDictation.MaxVocabularyWords` e `MaxWordChars` del ponte; il modulo non dipende dal ponte, la parità la tiene una prova) |
| valori di serie | lingua del telefono, `auto`, nessuna istruzione, 8.000 ms, nessun vocabolario, `revision` -1; l'app può passare i suoi |
| scelta del provider | prima quello della tastiera attiva, se è in elenco e affidabile; poi `dev.pampa.keyboard`, poi la `.debug` |

## Dove si spegne

| caso | aspetto | sessione unica | `settings` | lato app |
|---|---|---|---|---|
| password, PIN, numeri, telefono, data, email, URL | no | no | no | nessun gettone, comandi ignorati |
| schermo bloccato | no | no | no | comandi ignorati, niente invii |
| incognito (a mano o `IME_FLAG_NO_PERSONALIZED_LEARNING`) | no | **sì**, con `incognito: true` | no | `voice.incognito` vero |
| interruttore della tastiera spento | no | sì | sì | — |
| firma dell'app che non torna | no | no | no | — |
| IME attivo non affidabile | — | — | — | comandi ignorati, niente invii |

## Limiti, e cosa resta da provare sul telefono (T15.2)

- **`hasSigningCertificate` vero**: nelle prove passa da un'ombra di Robolectric che fa quello che fa il sistema; le
  due viste dei pacchetti (l'app che vede la tastiera grazie alle `<queries>`, la tastiera che vede l'app collegata)
  e la rotazione della chiave si provano sul telefono.
- **Il permesso con l'app installata prima della tastiera** (§ 5.2): se non arriva, il lettore usa i valori di serie
  (`PermissionDenied`) e lo scrive nel registro; se ne riparla con l'engine.
- **`InterceptPlatformTextInput` è sperimentale**: provato con Compose 1.10 (BOM 2026.03.00) su un `BasicTextField`
  vero in Robolectric.
- **Il doppio riavvio al cambio d'aspetto, con Compose** (da contare in T15.2). Compose fa ripartire il campo da solo
  quando le `KeyboardOptions` cambiano; il modulo fa ripartire il campo solo se dopo il suo turno non è nata una
  connessione nuova. Ma il modulo cambia l'aspetto in un `SideEffect`, e il campo vede le opzioni nuove solo alla
  composizione dopo: sul telefono può arrivare prima il riavvio del modulo e poi quello di Compose, cioè due
  `onStartInput` (due `query`, due dissolvenze) con lo stesso aspetto. In Robolectric il riavvio è uno, ma l'orologio
  di `createComposeRule` non è quello di un telefono. Nessun comando si perde.
- **Il profilo di lavoro**: `DEFAULT_INPUT_METHOD` viene dal profilo principale, ma il pacchetto tastiera di solito non
  è installato nel profilo, quindi la firma non si legge e **il contratto si spegne in silenzio** (nel verso sicuro).
  Se PampAI deve funzionare in un profilo di lavoro, va provato in T15.2.
- **Il percorso View senza `onCreateInputConnection`** (solo `bind` e `onPrivateImeCommand`): controlla la tastiera
  attiva a ogni comando, ma non la connessione da cui arriva; la corsa al cambio di tastiera resta aperta lì.
- **I tempi** (1 s, 500 ms, 20 al secondo) e il tetto (1.024) sono numeri di partenza (§ 9.2).
- **La luce continua sotto la tastiera** (§ 3.6, § 9.5) non è del modulo: la disegna l'app con `FluidVoiceGlow`.
- Suoni e vibrazioni degli stati restano quelli della dettatura della tastiera (K-01); in sessione unica li fa l'app.

### Note per la v2 del contratto

- **La fiducia dopo la rotazione della chiave.** `hasSigningCertificate` accetta un certificato **passato** della
  storia di rotazione senza guardarne le capacità: un'app ruotata da Pampa a un'altra chiave resta affidabile, come
  chiede la v1 («regge la rotazione»). Ma se la chiave Pampa trapelasse, ruotarla non toglierebbe la fiducia: con la
  v1 l'impronta Pampa è fissa. La v2 deve dire come si ritira una chiave.
- **«Al più 500 caratteri»** (§ 5.1) non dice se sono unità UTF-16 o caratteri veri: il modulo taglia a 500 unità
  UTF-16 su un confine di carattere, così un'emoji a cavallo resta fuori invece di spezzarsi. La v2 lo può fissare.

## Verifica

`engine-ime-link/src/test/…/imelink/`, Robolectric (SDK 35, e 26, 27, 28 per la firma):

- `K13LookTest`: giro completo con tutte le chiavi e le `d.`, l'esempio del contratto, il tetto, la versione
  sconosciuta, chiavi e valori sbagliati uno per uno, i gettoni di altre tastiere, il costruttore severo;
- `K13TrustTest`: il certificato vero (letto da un APK firmato Pampa) e quello di debug, la `.debug` e `.misure`, più
  firmatari, l'IME attivo, l'uid della binding, la cronologia delle firme contro il `SigningDetails` vero di Android 15
  (R6 della revisione), il manifest unito (`<queries>`, `uses-permission`, nessuna dichiarazione);
- `K13ChannelTest`: comandi e stati con `InputConnection` e `InputMethodManager` finti, il limite di frequenza, le
  sessioni, incognito, password e campi speciali, schermo bloccato, la corsa al cambio di tastiera e le connessioni di
  prima, il «continua», il giro completo app ↔ tastiera, l'`EditText` e il cambio d'aspetto a campo aperto;
- `K13RevisioneTest`: le prove della revisione indipendente (R1–R5, R7–R9): il «non imparare» dell'app con le View,
  il cambio di tastiera, il campo diventato password, il messaggio in ritardo del campo di prima, il costruttore e il
  lettore su stringhe a caso e ostili, il gettone più lungo, i riavvii e due campi in Compose;
- `K13KeyboardTest`: i tempi limite (anche il «continua» che non manda a riposo), le sessioni vecchie, la pausa dei
  suggerimenti, la decisione per il campo;
- `K13SettingsTest`: il provider finto, il permesso negato, il provider assente o usurpato, prima dello sblocco,
  `notifyChange` con un `ContentResolver` severo come quello del sistema (`observe` senza tastiera, senza permesso, con
  la sola tastiera vera), la tastiera attiva fra due, i tetti di K-01 con la parità con `AiAssistDictation`, i valori
  fuori dalle regole e il taglio dell'istruzione su un confine di carattere;
- `K13ComposeTest`: il comando ricevuto da un `BasicTextField` vero, lo stato che torna, il cambio d'aspetto;
- `K13ApiTest`: la riflessione sui tipi pubblici e sulle firme, i valori del contratto (1.1), nessun modulo dell'engine nelle
  dipendenze del modulo e nessun riferimento a `engine-ai`, `engine-ai-ui`, `engine-ai-bridge` o `engine-ui` nel codice
  compilato (il ponte c'è solo nelle prove), il manifest, le copie dei contratti v1 e v1.1 identiche byte per byte;
- `K13V11ContractTest` e `K13V11ComposeCanvasTest`: tutte le aggiunte v1.1 (P1 accessibilità, P2/P3 `canvas` + misure da
  `WindowInsets.ime` + finestra non coprente + layout fluttuante/una mano/divisa + ✕ immediata + timeout 10 s, P4 fascio
  della tastiera coprente, P5 `listening → done` diretto, P6 TalkBack e risorse, P7 tetto della luce, sicurezza
  `CN=Pampa` e zero testo utente nel canale, compatibilità binaria JVM v1.0).

## Dove guardare

`FluidKeyboardLook.kt` (la stringa), `FluidVoiceLinkContract.kt` (il canale), `FluidVoiceLink.kt` (lato app),
`FluidVoiceKeyboardSession.kt` e `FluidImeLinkKeyboard.kt` (lato tastiera), `FluidImeLink.kt` e
`FluidImeLinkCompose.kt` (gli aiuti), `FluidVoiceSettings.kt` (§ 5), `FluidImeLinkTrust.kt` (§ 1).
