<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/componenti/impostazioni.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# Aspetto, aggiornamento in-app, parole, licenze

Quattro pezzi che **ogni app finisce per riscrivere nella propria pagina «Impostazioni» e «Informazioni»** e che l'engine ha
preso a carico: la sezione **Aspetto** (tema, nero assoluto, accento, aptica, vetro) gia' mappata su `EngineSettings`,
l'**aggiornamento in-app** (avviso e righe delle impostazioni, sopra un modello neutro e un controllore), le **parole** che l'engine
dice da se' (`FluidLabels`, e gli insiemi di frasi di ogni sezione, ognuno con la sua versione inglese) e i **crediti** di terze parti
(`fluidLicensesSection`), che dalla 3.0 sono un obbligo di licenza e non una cortesia.

**Modello mentale.** Le sezioni sono **estensioni di `LazyListScope`** (`fluidAppearanceSection`, `fluidUpdateSection`,
`fluidLicensesSection`) e non schermate: l'app ha gia' la sua pagina, la sua testata e il suo ordine, e una seconda schermata sarebbe
un posto in piu' in cui andare e dimenticarsi. Sotto ogni sezione c'e' una **parte pura** (`FluidAppearance`, `FluidUpdate`,
`FluidUpdateUiState`) con le regole che le app sbagliavano in silenzio, provata sul computer senza disegnare niente.
Il tema che queste righe modificano e' descritto in [tema.md](tema.md); il modulo che fa davvero il lavoro dell'aggiornamento
(`EngineAppUpdater`, manifest, installatore) e' un altro: [../moduli/update.md](../moduli/update.md).

## Regole che valgono per tutte e quattro

- **La lingua di ripiego è l'inglese** (F8.53, [../regole.md](../regole.md)). «Aspetto» legge le risorse Android
  della lingua dell'app quando mostra le righe (F8.117). Per le altre sezioni che prendono le parole dal codice
  Kotlin, italiano e inglese sono già pronti. In un'altra lingua l'app passa il proprio insieme di parole,
  per esempio partendo da `X.english()` con `copy`. Fuori dalla composizione quelle sezioni usano di serie
  la lingua del processo (`FluidLanguage.current`). Per seguire `LocalFluidLanguage` si può passare `X.of(lingua)`.
- **Gli insiemi di parole e la loro versione inglese:**

  | insieme | dove si passa | inglese pronto? |
  |---|---|---|
  | `FluidLabels` (con `sync` e `dateTime`) | [Risorse Android](parole.md) o `CompositionLocalProvider(LocalFluidLabels provides …)` | sì, anche con `english()` |
  | `FluidUpdateStrings` | `strings =` di `fluidUpdateSection`, `FluidUpdatePrompt*`, `rememberFluidUpdateController` | si': `FluidUpdateStrings.english()` |
  | `FluidAppearanceStrings` | risorse Android o `strings =` di `fluidAppearanceSection` | sì, anche con `FluidAppearanceStrings.english()` |
  | titolo e nota dei crediti | `title =`, `footnote =` di `fluidLicensesSection` | si' (F8.53): `FluidLabels.licensesTitle` e `licensesFootnote` |

  L'inglese e' un **punto di partenza** (`.copy(...)`) per un'app in un'altra lingua, non il prodotto finito.
- **Una modifica che non cambia niente non e' una modifica.** `fluidAppearanceSection` e il selettore dell'accento non chiamano
  `onSettingsChange` se la scelta non cambia niente (e il caso piu' comune: si tocca la riga gia' scelta); il canale dell'aggiornamento
  idem. Lo store non riscrive e il flusso non si muove per niente.
- **Un controllo compare solo se passi il valore *e* la sua callback.** Vetro, canale, scarico automatico, controllo all'avvio: la
  sezione non inventa uno stato che l'app non ha.
- **`glass`**: i gruppi della sezione in vetro, come `FluidListGroup(glass)`. E' una richiesta (vedi la scheda del tema): serve un canvas
  ambientale di `FluidScreen`; senza, restano opachi.
- **`keyPrefix`**: le chiavi degli `item` (`"fluid-appearance-…"`, `"fluid-update-…"`) devono essere uniche nella `LazyColumn`; se la pagina ha due
  sezioni dello stesso tipo, il secondo prefisso e' tuo. I crediti hanno chiavi fisse (`fluid-licences-header`, `-body`, `-footnote`): una
  sola sezione dei crediti per lista.

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| la pagina «Aspetto» completa | `fluidAppearanceSection(settings, onSettingsChange, brand, presets, …)` |
| solo il selettore dei colori | `FluidAccentPicker(settings, onSettingsChange)` (con `EngineSettings`) o `FluidAccentPicker(selected, onSelect)` (con un modello mio, `FluidAccentChoice`) |
| tradurre i miei `AppSettings` in «quale pallino e' acceso» senza riscrivere la regola | `FluidAppearance.accentChoice` / `withAccent`, `themeChoice` / `withThemeMode`, `isPureBlack` / `withPureBlack` |
| la riga «Vetro» nell'aspetto | passare **insieme** `glassEnabled` e `onGlassEnabledChange` (non e' un campo di `EngineSettings`) |
| un'app con un solo colore, senza selettore | `fluidAppearanceSection(accent = false)` |
| un'app che ha gia' l'aptica altrove | `fluidAppearanceSection(haptics = false)` |
| una pagina che si chiama gia' «Aspetto» | `fluidAppearanceSection(title = null)` (niente testata duplicata) |
| la sezione Aspetto **con Pampa Store**: un tocco cambia solo quest'app, «Da Pampa Store» sotto le voci, «Torna a seguire Pampa Store» (F8.78) | `fluidAppearanceSection(shared = origin, onFollowShared = …)` con `EngineSettingsStore.appearanceOrigin` / `updateFromApp` / `followShared` (sotto, «Con Pampa Store») |
| la riga «Aspetto» delle Impostazioni, che apre l'Aspetto in una pagina a parte, col testo breve sotto («Sistema · Indaco · Da Pampa Store») | `subtitle = FluidAppearance.summary(settings, origin, strings, brand = …)` (R37 · E-120; sotto, «Con Pampa Store») |
| guscio adattivo delle Impostazioni a due pannelli da 840 dp in su e colonna sola sotto, con sezione salvata alla rotazione e Indietro secondo `LocalFluidRouteFront` (R38 · E-121) | `FluidSettingsPanes(state = rememberFluidSettingsPanesState(…), list = …, detail = …)` ([schermata.md](schermata.md)) |
| l'aggiornamento in-app, con il minimo di cablaggio | `rememberFluidUpdateController(updater, appScope, versione)` + `fluidUpdateSection(update.state, update::check, update::install, …)` |
| un avviso all'avvio, in un foglio di vetro | `FluidUpdatePromptSheet(state, onInstall, onLater, onSkip)` |
| il contenuto dell'avviso dentro un foglio/pop-up mio | `FluidUpdatePrompt(…)` dentro un `FluidGlassModalPortal` o `FluidSheetScaffold` |
| un aggiornamento con un updater che **non** e' `EngineAppUpdater` | implementare `AppUpdater` (foundation) e passarlo al controllore; il disegno e' lo stesso |
| i conti dell'aggiornamento (peso, percentuale, note senza Markdown, «controllato N min fa») | `FluidUpdate.sizeLabel` / `percent` / `plainNotes` / `notesSummary` / `lastCheckLabel` / `progressText` |
| un'app in inglese | niente (F8.53): su un telefono che non è in italiano le parole sono già inglesi; per forzarle, `LocalFluidLanguage provides FluidLanguage.English` |
| la qualità di registrazione scelta dall'utente (voce per l'IA, standard, alta, senza perdita, con lo spazio di un'ora) | `FluidRecordingQualityRow(selected, onSelected)` in un `FluidListGroup(glass = true)` ([controlli-gesto](controlli-gesto.md), «L'audio») |
| i crediti nella pagina «Informazioni» | `fluidLicensesSection()` (obbligatorio dalla 3.0) |
| le funzioni sperimentali da accendere nelle impostazioni (il Laboratorio, come «Feature Flags» di Safari) | `FluidLab.create(context, esperimenti)` una volta, `FluidLabRow(lab, onClick)` nelle impostazioni e `FluidLabPage(lab, onBack, onReportProblem)` |
| F8.92 · la sezione «Funzioni sperimentali» dentro le impostazioni dell'app, con l'etichetta «Sperimentale», l'avviso, la conferma e lo spegnimento da remoto | `fluidExperimentsSection(lab)` in una `FluidScreen` (o `FluidExperimentsGroup(lab)`), e `lab.followRemoteConfig(remoteConfig, scope)` di `engine-config` |
| F8.98 · le funzioni sperimentali **in tutte le lingue dell'app** (oltre a inglese e italiano) | `FluidExperiment(key, titleRes = …, summaryRes = …, warningRes = …)` e, per le parole della sezione, `fluidLabLabels(FluidLabLabelResources(…))` come `labels` |
| «Segnala un problema» nella pagina «Informazioni» | `FluidFeedbackRow()` di `engine-feedback` ([../moduli/feedback.md](../moduli/feedback.md)) |
| «Condividi con lo sviluppatore» e «Dati di diagnostica» nella pagina «Privacy» | `FluidDiagnosticsSettingsGroup` di `engine-diagnostics` ([../moduli/diagnostics.md](../moduli/diagnostics.md)) |
| i crediti in una pagina fatta di `Column` | `FluidLicenseGroup()` o `FluidLicenseDetails()` |
| controllare le versioni dell'engine fuori dall'interfaccia | non qui: `engine-update` (`../moduli/update.md`) |

## fluidAppearanceSection

**Cos'e'.** La sezione «Aspetto» di una pagina di impostazioni, in tre gruppi: **tema** (Sistema / Chiaro / Scuro + «Nero assoluto»),
**accento** (il nome del colore scelto e i pallini) e **interruttori** (vetro, se l'app lo da; aptica). Piu' app avevano riscritto
la stessa pagina (chi con righe a spunta, chi con un controllo a segmenti, chi con un tasto per preset) e la differenza fra una
versione e l'altra era quasi tutta nei bug.

**Firma essenziale.**

```kotlin
fun LazyListScope.fluidAppearanceSection(
  settings: EngineSettings,
  onSettingsChange: (EngineSettings) -> Unit,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  glassEnabled: Boolean? = null,
  onGlassEnabledChange: ((Boolean) -> Unit)? = null,
  // strings = … per passare parole proprie
  glass: Boolean = false,
  dynamicAccent: Boolean = true,
  footnote: String? = null,
  keyPrefix: String = "fluid-appearance",
  title: String? = strings.title,
  pureBlack: Boolean = true,
  accent: Boolean = true,
  haptics: Boolean = true,
  // … il cursore del vetro e la luce in movimento (4.0)
  shared: EngineAppearanceOrigin? = null,     // F8.78: con Pampa Store, chi decide ogni voce
  onFollowShared: (() -> Unit)? = null,       // F8.78: «Torna a seguire Pampa Store»
)
```

Tutti i parametri: [`../api/impostazioni.md`](../api/impostazioni.md).

**Uso** (dalla scheda Impostazioni della galleria, con le impostazioni sopra il tema):

```kotlin
FluidScreen(title = "Impostazioni", ambient = remember { FluidAmbient(tone = FluidHeroTone.Primary) }) {
  fluidAppearanceSection(
    settings = settings,
    onSettingsChange = onSettingsChange,   // scrive nello store; il tema, che lo osserva, fa il resto
    glass = true,
  )
  fluidLicensesSection(glass = true)
}
```

Con la riga del vetro (una scelta dell'app, perche' dice se *quella schermata* ha un canvas ambientale):

```kotlin
fluidAppearanceSection(
  settings = settings,
  onSettingsChange = { settings = it },
  glassEnabled = glassOn,
  onGlassEnabledChange = { glassOn = it },
  glass = glassOn,
)
```

**Comportamento.**

- **`onSettingsChange` riceve l'`EngineSettings` intero e nuovo**, mai un campo: l'app lo scrive (`EngineSettingsStore.update { next }`,
  oppure traduce nel suo modello) e non viene chiamata se `next == settings`.
- **Gruppo tema.** Tre righe di scelta (`FluidChoiceRow`, spunta a destra) nell'ordine di `FluidAppearance.ThemeChoices` (Sistema, Chiaro,
  Scuro); solo «Sistema» ha un sottotitolo («Segue le impostazioni del telefono»). Sotto, «Nero assoluto» e' un `FluidToggleRow`: **sempre
  presente ma spento (`enabled = false`) col tema Chiaro**, dove il nero non ha dove andare; l'interruttore c'e', non risponde. Il passaggio da Scuro a Chiaro la spegne **senza un fotogramma vuoto** (F8.80: prima, dentro una `FluidScreen`, la riga non si disegnava per un fotogramma; vedi «La sfumatura non cambia modo di disegno» in [`contenuto-righe-liste.md`](contenuto-righe-liste.md)). Anche il pomello di vetro ha la sua ombra dal primo fotogramma (F8.84: gli interruttori della sezione, uguali, condividono la maschera dell'ombra, e al cambio di tema arrivavano senza per un fotogramma; vedi [`vetro.md`](vetro.md)).
- **Gruppo accento.** Una riga col nome della scelta (marchio, «Colori di sistema» o l'etichetta del preset) e sotto il
  `FluidAccentPicker`, con margini calcolati perche' il primo disco sia allineato al testo della riga (inset 7 dp: 16 dp di margine meno i 9 dp d'aria
  di un disco dentro il suo bersaglio da 48 dp). Il colore comune dello Store può accendere il pallino del marchio
  (F8.91c). Passa lo stesso `brand` e la stessa lista di `presets` al tema e alla sezione. Toccare il marchio in Aspetto
  fa la stessa scelta locale degli altri pallini.
- **Gruppo interruttori.** `FluidAppearance.switchRows(glassRow, haptics)` ordina vetro e aptica. «Luce in movimento» compare in coda
  se l'app passa sia `glassMotionLight` sia `onGlassMotionLightChange`. Se il gruppo resta vuoto, scompare.
  Accendere l'aptica fa partire subito un colpo `ToggleOn`: l'interruttore ha gia' «vibrato» nel momento del tocco ma con l'aptica ancora
  spenta, cioe' per niente, e senza il colpo di prova chi la accende non sentirebbe mai com'e'. Il primo valore letto non conta (altrimenti
  ogni apertura della pagina con l'aptica accesa vibrerebbe).
- **Ordine degli `item`**: `$keyPrefix-header` (se `title != null`), `-theme`, `-accent` (se `accent`), `-switches` (se ci sono righe),
  `-glass-preference` (il cursore del vetro), `-follow-shared` (F8.78, con lo Store e almeno un'eccezione), `-footnote` (se `footnote != null`).
- **Accessibilita'.** Il gruppo del tema e' un `selectableGroup`; ogni disco e' un `FluidColorDot` (bersaglio 48 dp, ruolo `RadioButton`, nome
  per chi legge lo schermo: un colore da solo non e' un'etichetta); la testata e' un `heading()` per TalkBack.
- **Il pallino dei «Colori di sistema»** mostra **il colore vero** del telefono (non un grigio con una parola: scegliere e' guardare) e non si
  disegna sotto Android 12 o con `dynamicAccent = false`.

**Con Pampa Store: l'eccezione locale (F8.78, M-92 di Pampa Mail, decisione D-81 di Alessio).** Vale per tutte le app Pampa, ed è
l'engine a tenerla, così nessuna app la riscrive.

- **Cosa vede l'utente.** Con lo Store, nelle Impostazioni dell'app toccare il tema, l'accento o il cursore del vetro **cambia solo
  quell'app**: la scelta è un'eccezione per l'app e vince sull'aspetto comune. Le voci non toccate **seguono ancora lo Store** (anche quando
  lo Store cambia). Lo Store non si apre e non si scrive. Sotto la voce scelta del tema, sotto il nome dell'accento e sopra il cursore del
  vetro la sezione scrive **«Da Pampa Store»** (il valore viene dallo Store) o **«Solo in quest'app»** (è un'eccezione); in inglese «From
  Pampa Store» / «Only in this app». Quando c'è almeno un'eccezione, in fondo alla sezione compare **«Torna a seguire Pampa Store»** («Follow
  Pampa Store again»), che le toglie tutte insieme. Senza Store la sezione è quella di sempre.
- **Nero assoluto, aptica e la riga «Vetro» (acceso o spento)** restano sempre dell'app: lo Store non li sceglie, non sono eccezioni.
- **Dove sta la regola**: `EngineLocalAppearance` (`engine-storage`), cioè le impostazioni dell'app (`own`) più le voci cambiate da sé
  (`local`, insieme di `EngineAppearanceItem`: `Theme`, `Accent`, `Glass`, `TextScale`, `Contrast`, `Motion`). Chi vince, voce per voce:
  **eccezione locale dell'app, poi eccezione dell'app tenuta nello Store, poi tema comune, poi valori dell'app**. `EngineSettingsStore` la
  salva nel suo file (chiave `local_appearance`, presente solo se c'è un'eccezione) e la applica in `settings` e nell'ultimo valore buono
  (`lastKnown`, F8.72): le eccezioni valgono dal primo fotogramma, senza costi in più all'avvio.
- **Tutte insieme, non voce per voce, nella sezione.** Come le impostazioni per app di iOS (Accessibilità › Impostazioni per app): lì
  ogni voce ha la sua «Default», e togliere l'app dall'elenco le riporta tutte. Qui i controlli sono righe a spunta, pallini e un cursore, dove
  una quinta scelta «come lo Store» non ha posto; e l'utente pensa «voglio Mail come le altre», non «il colore come le altre». Quindi la riga
  le toglie **tutte insieme**; il modello sa farlo anche **voce per voce** (`followShared(setOf(EngineAppearanceItem.Accent))`) per un'app che
  lo vuole offrire. La riga sta **in fondo**: comparendo al primo tocco non sposta sotto il dito le voci sopra.

Con `EngineSettingsStore` (cinque righe):

```kotlin
val store = remember { EngineSettingsStore(context) }
val settings by store.settings.collectAsState(initial = store.lastKnown() ?: EngineSettings())
val origin by store.appearanceOrigin.collectAsState(initial = null)
val scope = rememberCoroutineScope()
FluidScreen(title = "Aspetto") {
  fluidAppearanceSection(
    settings = settings,
    onSettingsChange = { next -> scope.launch { store.updateFromApp(settings, next) } },   // non update { next }
    glassPreference = settings.glassPreference ?: FluidGlassPreference.Default,
    onGlassPreferenceChange = { v -> scope.launch { store.updateFromApp(settings, settings.copy(glassPreference = v)) } },
    shared = origin,
    onFollowShared = { scope.launch { store.followShared() } },
    title = null,
  )
}
```

Con un archivio dell'app suo (Pampa Mail tiene le impostazioni in `SharedPreferences`): l'app salva `own` e `local` (i nomi con
`EngineAppearanceItem.namesOf` / `fromNames`) e chiama le stesse regole, con lo strato comune che ha già (`PampaAccountClient.sharedLayer`):

```kotlin
val app = EngineLocalAppearance(own = saved.appearance, local = saved.local)
val shown = app.shown(layer)                     // quello che FluidTheme dipinge e la sezione mostra
fluidAppearanceSection(
  settings = shown,
  onSettingsChange = { next -> save(app.change(layer, shown, next)) },
  shared = app.origin(layer),                    // null senza Store
  onFollowShared = { save(app.followShared()) },
)
```

**Attenzione**: con lo Store, `EngineSettingsStore.update { next }` scrive le impostazioni dell'app **senza** farne un'eccezione (come
prima della F8.78: il valore resta sotto lo Store). Per la sezione Aspetto si usa `updateFromApp`. `setSharedException` (F10.8) resta e
scrive l'eccezione **nello Store**: è un'altra cosa, e le due si sommano.

**Luce in movimento (4.0).** L'app conserva la preferenza e fornisce `LocalFluidGlassMotionLight` attorno a `FluidTheme`.
La scelta è spenta di serie. Su Android 13 e successivi, il primo vetro Liquid con luce disegnata sul nodo avvia
l'accelerometro quando la finestra è in primo piano. Il colore del filo, il corpo del vetro e il bagliore del dito
mantengono i propri parametri. Il filtro prende la prima posa come neutra e il riflesso segue le inclinazioni successive.
In risparmio energetico, con movimento ridotto o togliendo l'ultimo vetro compatibile, l'ascolto si ferma e l'asse torna
neutro. A posa stabile il riflesso si posa e il sensore resta pronto a rilevare la prossima inclinazione.

**Trappole.**

- **`presets` va passato anche qui se l'hai passato a `FluidTheme`**: la sezione e il tema devono parlare della stessa lista, altrimenti il
  selettore accende pallini che il tema non usa. E non passare liste vuote: il tema ricade su `fluidAccentPresets`, ma il selettore non
  disegna nessun pallino preset.
- **La testata** usa la risorsa della lingua dell'app o `strings.title` quando passi parole proprie. Puoi cambiare
  solo la testata con `title = …` oppure toglierla con `title = null`.
- **Il vetro non e' un campo di `EngineSettings`**, di proposito: alcune app lo hanno a livelli, altre automatico. Se ti aspetti di trovarlo
  in `settings` non c'e'.
- **L'aptica spenta non e' «niente»**: `hapticsEnabled = false` spegne il motore di `LocalFluidHaptics` per tutto il tema (e' un interruttore
  condiviso fra le app).

**Non usarla quando.** Un'app con un'unica preferenza «tema» in una riga: `FluidAppearance.withThemeMode` + una `FluidChoiceRow` tua (la
traduzione resta quella dell'engine, non riscriverla).

**Versione.** 3.0. `title` 3.0.1 (null = niente testata); `pureBlack`, `accent`, `haptics` 3.0.4 (e il gruppo che sparisce se non ha righe);
`shared`, `onFollowShared` 4.0 (F8.78). Risorse per le lingue dell'app in 4.0 (F8.117).

## FluidAppearance, FluidAccentChoice, FluidAppearanceStrings

**Cos'e'.** La traduzione pura fra «quello che una pagina Aspetto mostra» e `EngineSettings`: le regole che le app sbagliavano. Un'app con un
suo modello di impostazioni ma che usa il selettore le chiama dal proprio store (`store.update { FluidAppearance.withAccent(it, choice) }`).

**`FluidAccentChoice`** (sealed): `Brand`, `Dynamic`, `Preset(name)`. `EngineSettings` descrive l'accento con una modalita' piu' un nome che
ha senso in una sola delle tre piu' un interruttore che ha senso in un'altra: chi disegna un selettore ragiona per «quale pallino e' acceso».

**Regole (tutte provate dai test).**

| funzione | cosa garantisce |
|---|---|
| `ThemeChoices` | **tre** voci (Sistema, Chiaro, Scuro), mai quattro: `AMOLED` non e' un tema ma «scuro con il nero vero», un modo, e quattro righe direbbero che il nero e' un'alternativa a «Scuro» |
| `themeChoice(settings)` | `AMOLED` si legge come `DARK` |
| `isPureBlack(settings)` | `amoledEnabled` **oppure** il tema `AMOLED` (producono la stessa tavolozza) |
| `withThemeMode(settings, mode)` | sceglie il tema **senza perdere il nero** di chi lo aveva: chi era in `AMOLED` e sceglie «Chiaro» non vuole il nero scuro quando tornera' allo scuro, quindi `AMOLED` si piega in `amoledEnabled = true`; chiedere `AMOLED` vuol dire scuro e nero |
| `withPureBlack(settings, on)` | acceso/spento; spegnerlo da `AMOLED` porta a `DARK` (lasciare `AMOLED` con `amoledEnabled = false` darebbe un interruttore spento sopra una tavolozza ancora nera) |
| `presetName(name, presets)` | il nome del preset che il tema usera' davvero: stesso nome a meno delle maiuscole, o il colore `#rrggbb` uguale o piu' vicino; lista vuota → quella dell'engine. **Senza una scelta valida torna `fluid`**, il nome interno del marchio (che il tema disegna), che e' **anche il nome del Blu** storico: per il pallino acceso si usa `accentChoice`, che li distingue (il primo preset della lista era il ripiego di prima della F8.91d) |
| `accentChoice(settings, presets, dynamicSupported)` | `BRAND` → `Brand`; **`DYNAMIC` senza supporto, o con `dynamicColorEnabled = false`, → `Brand`** (e' quello che il tema disegna: costava un bug); `CUSTOM_PRESET` → `Preset` del preset trovato, e **un nome che non c'e' piu' → `Brand`**, il marchio che il tema disegna |
| `withAccent(settings, choice)` | `Dynamic` **riaccende** `dynamicColorEnabled` (chi tocca «Colori di sistema» vuole quelli; un interruttore spento altrove non deve farli ripiegare in silenzio sul marchio); `Brand` e `Preset` cambiano solo l'accento |
| `accentLabel(choice, brandLabel, dynamicLabel, presets)` | il nome da mostrare |
| `hapticsPreview(previous, now)` | vero solo se si passa da spento (`false`) ad acceso: il primo valore letto (`null`) non vibra |
| `switchRows(glassRow, haptics)` | le righe del gruppo interruttori nell'ordine in cui si disegnano |
| `originLabel(item, shared, strings)` (F8.78) | «Solo in quest'app» per un'eccezione locale, «Da Pampa Store» se il valore viene dallo Store, `null` senza Store o se lo Store su quella voce non sceglie niente |
| `withOrigin(subtitle, origin)` (F8.78) | il sottotitolo con chi decide su una riga sua |
| `showsFollowShared(shared, hasCallback)` (F8.78) | la riga «Torna a seguire Pampa Store» c'è solo con lo Store, almeno un'eccezione e chi la tocca |
| `summary(settings, origin, strings, brand, presets, dynamicSupported)` (R37 · E-120) | il testo breve per il sottotitolo di una riga che apre l'Aspetto in una pagina a parte: «Sistema · Indaco · Da Pampa Store». Il tema (come lo mostra la sezione: il nero assoluto è «Scuro»), l'accento (quello che il tema disegna davvero: il marchio, un preset o «Colori di sistema») e la provenienza, una riga sola, pezzi separati da « · » |

**Il riassunto per la riga «Aspetto»** (R37 · E-120, Pampa Archive: la riga delle Impostazioni che apre l'Aspetto in una pagina a
parte, come in Pampa Mail). `FluidAppearance.summary(settings, origin, strings, brand = FluidDefaultBrand, presets = fluidAccentPresets,
dynamicSupported = Android 12+)` dà una riga sola: il tema, l'accento e chi li decide. **La provenienza è una sola**: con almeno
un'eccezione dell'app (`origin.hasLocal`, su qualunque voce, anche una che il riassunto non nomina) dice **«Solo in quest'app»** *al posto di*
«Da Pampa Store»; altrimenti **«Da Pampa Store»** se lo Store sceglie almeno una voce; senza Store (`origin = null`), o con uno Store che non
sceglie niente e senza eccezioni, non c'è e il riassunto finisce all'accento («Sistema · Indaco»). Le parole sono quelle della sezione
(`themeLabel`, `accentDynamic`, `fromShared`, `localChoice`: nessuna parola nuova, niente da aggiungere in `values/` e `values-it/`), nella lingua
di `strings` (in inglese «Light · Orange · From Pampa Store», «Only in this app»); il « · » è un segno, non una parola, e non si traduce.
`brand` e `presets` sono quelli passati a `fluidAppearanceSection`, e `dynamicSupported` dice se il telefono e l'app offrono i colori di
sistema (un `DYNAMIC` salvato dove non ci sono dice il marchio, come il tema):

```kotlin
// `settings` e `appearanceOrigin` sono `Flow`, non `StateFlow`: serve il valore di partenza, come nell'esempio sopra.
val settings by store.settings.collectAsState(initial = store.lastKnown() ?: EngineSettings())
val origin by store.appearanceOrigin.collectAsState(initial = null)
FluidListRow(
  title = strings.title,
  subtitle = FluidAppearance.summary(settings, origin, strings, brand = ArchiveBrand, presets = presets),
  onClick = { nav.navigate("aspetto") },
)
```

**`FluidAppearanceStrings`**: i 13 campi (`title`, `themeSystem`, `themeSystemDetail`, `themeLight`, `themeDark`, `pureBlack`, `pureBlackDetail`,
`accent`, `accentDynamic`, `glass`, `glassDetail`, `haptics`, `hapticsDetail`), quelli del cursore del vetro e della luce in movimento
(4.0), i quattro di Pampa Store (F8.78: `fromShared`, `localChoice`, `followShared`, `followSharedDetail`) e `themeLabel(mode)`, che dice
«Scuro» anche per `AMOLED` (non c'e' una quarta voce). Italiano di serie, `english()` e `of(lingua)` dalla F8.53.

### Aspetto in più lingue (F8.117)

L'engine fornisce l'inglese in `values/` e l'italiano in `values-it/`. Per aggiungere il francese, metti
le traduzioni in `app/src/main/res/values-fr/strings.xml`. Usa la stessa ricetta con `values-de/`,
`values-es/`, `values-hi/`, `values-pt/` e `values-tr/`.

```xml
<resources>
  <string name="fluid_appearance_theme_light">Clair</string>
  <string name="fluid_appearance_haptics">Vibrations</string>
</resources>
```

Android sceglie ogni voce dalla lingua in uso. Per quelle senza traduzione valgono i suoi ripieghi, fino
all'inglese di `values/`. Basta chiamare `fluidAppearanceSection(settings, onSettingsChange)`. I due
`FluidAccentPicker` usati da soli leggono la stessa risorsa per il pallino dei colori di sistema.

| Dove si vede | Nomi delle risorse |
|---|---|
| Testata | `fluid_appearance_title` |
| Tema | `fluid_appearance_theme_system`, `fluid_appearance_theme_system_detail`, `fluid_appearance_theme_light`, `fluid_appearance_theme_dark` |
| Nero assoluto | `fluid_appearance_pure_black`, `fluid_appearance_pure_black_detail` |
| Accento e colori di sistema | `fluid_appearance_accent`, `fluid_appearance_accent_dynamic` |
| Aptica | `fluid_appearance_haptics`, `fluid_appearance_haptics_detail` |
| Interruttore del vetro | `fluid_appearance_glass`, `fluid_appearance_glass_detail` |
| Cursore del vetro | `fluid_appearance_glass_preference`, `fluid_appearance_glass_preference_detail`, `fluid_appearance_glass_preference_transparent`, `fluid_appearance_glass_preference_default` |
| Luce in movimento | `fluid_appearance_glass_motion_light`, `fluid_appearance_glass_motion_light_detail` |
| Pampa Store | `fluid_appearance_from_shared`, `fluid_appearance_local_choice`, `fluid_appearance_follow_shared`, `fluid_appearance_follow_shared_detail` |
| Vecchia etichetta del vetro, ancora disponibile nel modello | `fluid_appearance_glass_preference_colored` |

Se passi `strings`, vince l'intero insieme. Per cambiare una sola parola in codice, puoi partire da
`FluidAppearanceStrings.fromResources(resources).copy(…)` usando le risorse della lingua in uso. Il nome
personalizzato del pallino passa da `dynamicLabel`. Le etichette del marchio e dei preset appartengono
a `brand` e `presets`.

## FluidAccentPicker

**Cos'e'.** La fila di pallini: marchio dell'app, colori di sistema, preset. Due forme, perche' le app si dividono in due: `FluidAccentChoice`
per chi ha un suo modello di impostazioni, `EngineSettings` per chi usa lo store dell'engine.

```kotlin
FluidAccentPicker(
  settings = settings,
  onSettingsChange = { next -> scope.launch { store.update { next } } },
  brand = AppBrand,
)
```

**Comportamento.**

- Ogni pallino e' un `FluidColorDot` (disco da ~30 dp in un bersaglio da 48, ruolo `RadioButton`, nome = etichetta); i dischi vanno a capo
  (`FlowRow`) se non ci stanno tutti, con 4 dp fra i bersagli. Il gruppo e' un `selectableGroup`.
- Il colore di ogni disco sceglie la meta' chiara o scura **dal lato del tema** (`GlassDefaults.isDarkSurface()`, non dalla luminanza del
  fondo: con un fondo trasparente ogni pallino sarebbe quello scuro).
- `dynamicColor`: `null` nasconde il pallino. Di serie lo chiede al telefono (`fluidDynamicAccentColor`): `null` sotto Android 12.
- La forma a `EngineSettings` non chiama la callback se la scelta non cambia niente.
- **I nomi dei preset di serie seguono la lingua** (F8.53). Blu, Arancio e Verde diventano Blue, Orange e Green in inglese,
  anche per TalkBack. Le preferenze usano `fluid`, `ember` e `jade`.
- **Un solo Iris** (F8.91d). Se il marchio è già Iris o ha un colore molto simile, il suo pallino è il primo. Se il
  marchio è distinto, tra le scelte compare l'Iris di serie. I nomi salvati del vecchio Indaco e i suoi colori dello
  Store fanno selezionare Iris. Vedi [tema.md](tema.md), «I preset di serie».

**Per Pampa Mail.** Ometti `brand` nel tema e nella sezione. Il valore di serie mette l'Iris di famiglia al
primo posto, una volta sola, con `#504CC7` in chiaro e `#8A89E2` in scuro. Le scelte salvate `BRAND` e `iris`
continuano a scegliere Iris. Ecco come usare la stessa palette nel tema e in Aspetto.

```kotlin
FluidTheme(settings) {
  FluidScreen(title = title) {
    fluidAppearanceSection(settings, onSettingsChange)
  }
}
```

## fluidUpdateSection

**Cos'e'.** Le righe degli aggiornamenti per una pagina di impostazioni: il canale, il controllo con l'installazione, «controllato N minuti fa»,
lo scarico automatico. **Dalla F8.20** la riga «Installa la X» e l'avviso (`FluidUpdatePrompt`) leggono le condizioni del
telefono (`FluidDeviceConditions`, se l'app le fa leggere con `EngineConditions.install`): su una rete a consumo, in roaming,
col risparmio dati, col risparmio energetico senza corrente o col telefono caldo dicono il perché prima del tocco («Rete a
consumo: conviene aspettare il Wi-Fi o un momento migliore.», `FluidUpdateStrings.costlyNetwork` col motivo nelle parole di
`LocalFluidConnectionLabels`) e il tasto diventa
«Aggiorna comunque» (`installAnyway`): l'aggiornamento lo chiede l'utente, quindi non si blocca, si avvisa. Otto app si erano disegnata la propria (chi con un `Dialog`, chi con una scheda, chi con tre tasti in fila) con
la stessa differenza di una versione all'altra, quasi tutta nei bug: un `Idle` che compariva a meta' (e che l'engine non ha mai avuto), un errore
che finiva nel ramo «in corso» senza un modo di riprovare, un download senza peso che mostrava «0%» per tutto il tempo.

**Firma essenziale.**

```kotlin
fun LazyListScope.fluidUpdateSection(
  state: FluidUpdateUiState,
  onCheck: () -> Unit,
  onInstall: () -> Unit,
  currentVersion: String? = null,
  lastCheckedAtMillis: Long? = null,
  channel: UpdateChannel? = null,
  onChannelChange: ((UpdateChannel) -> Unit)? = null,
  channelStyle: FluidUpdateChannelStyle = FluidUpdateChannelStyle.Choice,
  autoDownload: Boolean? = null,
  onAutoDownloadChange: ((Boolean) -> Unit)? = null,
  autoCheck: Boolean? = null,
  onAutoCheckChange: ((Boolean) -> Unit)? = null,
  onSkip: (() -> Unit)? = null,
  supported: Boolean = true,
  strings: FluidUpdateStrings = FluidUpdateStrings(),
  glass: Boolean = false,
  footnote: String? = null,
  keyPrefix: String = "fluid-update",
)
```

`nowMillis` (l'orologio, per i test) e gli altri parametri: [`../api/impostazioni.md`](../api/impostazioni.md).

**Uso** (cablaggio vero, con il controllore):

```kotlin
val update = rememberFluidUpdateController(updater, appScope, BuildConfig.VERSION_NAME.substringBefore("-"))
LazyColumn {
  fluidUpdateSection(
    state = update.state,
    onCheck = update::check,
    onInstall = update::install,
    currentVersion = BuildConfig.VERSION_NAME,
    lastCheckedAtMillis = update.lastCheckedAtMillis,
    channel = channel,
    onChannelChange = { channel = it },
  )
}
```

**Comportamento.**

- **Il controllo e l'installazione sono la stessa riga** per chi legge («c'e' una versione nuova, tocca e arriva»): l'azione cambia con lo
  `state`. Senza novita' dice **«Controlla ora»** (sottotitolo: «Controllato 5 minuti fa», o «Sto controllando…» mentre lavora, con un
  `FluidSpinner` a destra); con una versione dice **«Installa la 1.2.0»** (sottotitolo: il peso); dopo un errore **«Riprova»**; col permesso da
  dare **«Apri impostazioni»**. Mentre controlla o installa la riga **resta ma non risponde** (`onClick = null`) e dice cosa sta facendo: un
  secondo tocco non rilancia niente.
- **La riga di stato** sopra l'azione dipende dallo stato: `Idle`/`Checking` nessuna; `UpToDate` «App aggiornata»; `CheckFailed` «Controllo non
  riuscito» con il testo tecnico se c'e' (altrimenti una frase di ripiego); `Available` «Versione X disponibile» con le **note riassunte in tre
  righe al piu'** (le note intere stanno nell'avviso: un primo paragrafo di dieci righe spingeva l'azione fuori dallo schermo) e il segno **«Nuova»**
  (`FluidStatusBadge`, tono `Primary`); `Downloading`/`Working` «Aggiornamento in corso…» + la frase di avanzamento; `Failed` «Aggiornamento non
  riuscito» + il messaggio; `NeedsPermission` la versione + la frase del permesso. L'installazione in corso mostra la sua **barra dentro il
  gruppo**, non in una scheda a parte.
- **`supported = false`** (una build che non si aggiorna da sola: debug, store): **una riga che lo dice e niente altro** (la sezione fa `return`
  dopo, senza canale, scarico o nota); e' meglio di una sezione fatta di tasti che non fanno niente.
- **Canale.** Compare solo con `channel` **e** `onChannelChange`. `Choice` = due righe di scelta «Stabile» / «Beta» con la spunta a destra
  (si vede cosa si riceve e cosa no); `BetaToggle` = un solo interruttore «Versioni di prova», per chi ha il canale stabile e le beta come un di piu'. La
  callback riceve il canale **nuovo** e **non e' chiamata** se tocchi quello gia' scelto.
- **Controllo all'avvio e scarico automatico** (stesso gruppo, il primo sopra): `autoCheck` (3.0.1) e `autoDownload` sono **due cose**: cercare
  una versione nuova a ogni apertura non vuol dire scaricarla senza chiedere. La sezione **mostra** l'interruttore; chi lo onora e' l'app (o
  `rememberFluidUpdateController(checkOnStart = …)` per il controllo).
- **`onSkip`** («Salta questa versione»): una riga semplice sotto l'azione quando c'e' una novita'. La tiene l'app (`ignoredVersion`): la versione
  saltata non torna finche' non ne esce un'altra.
- **Ordine degli `item`**: `-header`, `-status` (versione installata, stato, barra, azione, salta), `-channel`, `-auto`, `-footnote`.

**Trappole.**

- **`currentVersion` del controllore va passato senza il suffisso delle build di debug** (`…substringBefore("-")`): il manifest conosce solo le
  release. Quello della sezione e' solo una riga di testo.
- **La sezione non fa niente da sola**: non controlla, non scarica, non ricorda il canale. Senza controllore (o un equivalente tuo), il tocco chiama
  due lambda che sono tue.
- **Con uno scope di schermata un download si ferma quando si cambia pagina.** Per un'installazione che sopravvive alla navigazione passa uno
  scope dell'app e chiama il controllore alla radice (vedi sotto).
- **`FluidUpdateStrings` va passato a tutti i pezzi** (sezione, avviso, controllore): quello del controllore serve per `unknownError`.

**Non usarla quando.** Un'app distribuita da uno store che si aggiorna da sola: `supported = false` o niente sezione.

**Versione.** 3.0 (fase 12c). `autoCheck` e il riassunto in tre righe: 3.0.1. Le parole inglesi: 3.0.4.

## FluidUpdatePrompt e FluidUpdatePromptSheet

**Cos'e'.** L'avviso di aggiornamento. `FluidUpdatePrompt` e' il **contenuto** (versione, note, peso, avanzamento, tasti) per un foglio, un pop-up o
un avviso che possiedi tu; `FluidUpdatePromptSheet` e' lo stesso dentro un foglio di vetro che sale dal basso: una chiamata sola per l'avviso
all'avvio.

```kotlin
FluidUpdatePromptSheet(
  state = update.state,
  onInstall = update::install,
  onLater = { /* congeda: tasto, indietro, tocco fuori, trascinare giu' */ },
  onSkip = { /* salta questa versione */ },
)
```

**Comportamento.**

- **I tasti seguono lo stato.** `Available`: «Aggiorna», «Piu' tardi» e, se passi `onSkip`, «Salta questa versione» (tre risposte e nessuna e' una
  trappola: si fa, si rimanda al prossimo avvio, o si salta per sempre). Scarica/installa: il tasto principale non c'e' piu', una riga disabilitata con
  spinner dice «Aggiornamento in corso…» e resta «Piu' tardi» (**l'avviso non diventa una gabbia**: fermare un download e' una scelta legittima, e cosa
  vuol dire — annullare o lasciar finire — e' dell'app, che riceve `onLater`). `Failed`: «Riprova» (e' ancora `onInstall`: per l'app e' lo stesso
  gesto della prima volta) e «Chiudi». `NeedsPermission`: lo dice **prima** (Android lo chiede una volta e una finestra di sistema senza spiegazione
  sembra un errore); «Apri impostazioni» e' ancora `onInstall`. `Installed`: la conferma e «Chiudi» (`onLater`).
- **La barra dice la verita'**: determinata solo se si sa quanto pesa il file (`Downloading.progress != null`), senza fine per verifica e installazione,
  **assente** mentre Android aspetta una risposta (`AwaitingUser`: niente si muove, e una barra che gira mentirebbe).
- **Aptica**: `Success` quando l'installazione finisce, `Error` quando si ferma, **una volta per tipo di stato** (non per percentuale: un colpo per
  ognuna sarebbe la grana di un download). Un aggiornamento termina mentre si guarda altrove, e l'esito si sente.
- Le note si leggono intere nel corpo del foglio, che scorre da solo: i tasti restano fermi sotto, anche con quaranta righe di novita'.
- `Prompt` senza versione nello stato (`Idle`, `Checking`, `UpToDate`, `CheckFailed`) **non disegna niente**.
- `PromptSheet`: **lo `state` e' anche l'interruttore**: aperto finche' lo stato ha una versione (`release != null`), si chiude quando l'app lo porta a
  `null`, `Idle` o `UpToDate`. Resta intero mentre esce (il portale a `item` tiene l'ultimo stato), quindi non diventa un titolo vuoto per i 200 ms
  dell'uscita.

**Trappole.**

- **`PromptSheet` senza un `FluidGlassModalHost` in scope non si apre e non va in crash** (la regola del portale): niente avviso, e nessun errore.
- **`insetBottom`**: vero in un foglio (lascia lo spazio della barra di navigazione), **falso** in un pop-up a mezz'aria (vedi `FluidSheetScaffold`).
- `onLater` e' sia il tasto sia il congedo: per l'app sono la stessa risposta; non distinguerli.

## FluidUpdateController e rememberFluidUpdateController

**Cos'e'.** La colla fra un `AppUpdater` (interfaccia di `engine-foundation`, che `EngineAppUpdater` implementa e che un'app puo' implementare da se') e
la vista: tiene lo stato, fa il controllo, fa l'installazione con gli errori presi. Tre app (Pampa sounds, KeyVoice, Codex) avevano scritto la stessa
classe di settanta righe con le stesse scelte, e quelle scelte sono ora **regole garantite**:

- un controllo che non trova niente e' `UpToDate`, **non un errore**; uno che non riesce e' `CheckFailed`, **non** «nessun aggiornamento»;
- un secondo tocco mentre lavora **non rilancia niente** (`check()` e `install()` escono se `state.isBusy`);
- un'eccezione dell'`updater` diventa `CheckFailed`/`Failed` (**la cancellazione no**: si propaga);
- dopo un errore, e con il permesso d'installare da dare (`NeedsPermission`: l'installatore apre da se' le impostazioni), **lo stesso tocco riprova**;
- `install()` senza una versione in mano non fa niente; `reset()` (cambio di canale) torna a `Idle`, ma non mentre lavora.

```kotlin
class FluidUpdateController(updater: AppUpdater, scope: CoroutineScope, currentVersion: String, strings: FluidUpdateStrings = …, now: () -> Long = …) {
  var state: FluidUpdateUiState         // da passare a fluidUpdateSection(state = …)
  var lastCheckedAtMillis: Long?        // quando e' finito l'ultimo controllo (anche se e' fallito)
  var available: AvailableAppUpdate?    // la versione che install() installa
  var channel: UpdateChannel            // dove cerca check()
  var ignoredVersion: String            // la versione saltata: check() non la offre
  fun check(); fun install(); fun reset()
}
```

**`rememberFluidUpdateController(updater, scope, currentVersion, channel, ignoredVersion, checkOnStart, strings)`** ricorda il controllore nella
composizione, con chiave `(updater, scope, currentVersion)`.

**Comportamento che il nome non dice.**

- **Dove sta e perche'.** In `engine-ui` e non in `engine-update`: li' avrebbe voluto Compose e `engine-ui`, due dipendenze che quel modulo non ha e che
  un'app senza interfaccia non deve tirarsi dentro. Parla l'`AppUpdater` di foundation e produce il `FluidUpdateUiState` di qui.
- **Lo scope decide quanto vive un download.** Di serie `rememberCoroutineScope()`: l'installazione si ferma quando il punto da cui e' chiamato esce di
  scena. Con uno scope dell'app (un `CoroutineScope` del processo o l'`applicationScope` che l'app ha gia') continua, e tornando nelle impostazioni la
  sezione dice ancora dov'e' arrivata: va chiamato **alla radice**.
- `channel` e `ignoredVersion` si riscrivono sul controllore a ogni ricomposizione (`SideEffect`) e valgono per il prossimo `check()`.
- `checkOnStart`: **un solo controllo per controllore**, non a ogni ricomposizione (`LaunchedEffect(controller)`).

**Trappole.**

- **Chiave del `remember`**: `strings`, `channel` e `ignoredVersion` non la cambiano. Le `strings` sono lette alla creazione (una lingua cambiata
  a sessione aperta non le aggiorna dentro il controllore: tocca solo `unknownError`).
- **`ignoredVersion` non e' persistito**: lo ricorda l'app (e `onSkip` deve scriverlo dove sta).
- **`currentVersion` senza suffisso di debug** (vedi sopra).

**Versione.** 3.0.1: il controllore e `rememberFluidUpdateController`; il permesso d'installare come `NeedsPermission` (non piu' «non riuscito»).

## Il modello neutro: FluidUpdateUiState, FluidUpdateRelease, FluidUpdate

**Stati, non percentuali.** Quasi tutto un'installazione non e' una percentuale: le pause lunghe sono la verifica e la finestra di conferma del sistema,
e una barra ferma al 100% e' il modo piu' comune in cui un aggiornamento fuori da uno store sembra rotto mentre funziona.

| stato | significato |
|---|---|
| `Idle` | non si e' ancora controllato (non esiste «a meta'») |
| `Checking` | si sta chiedendo al manifest |
| `UpToDate` | controllato, niente di piu' nuovo (**non un errore**) |
| `CheckFailed(message?)` | controllo fallito (rete, manifest): si ritenta con un tocco |
| `Available(release)` | c'e' una versione e non si e' toccato niente |
| `Downloading(release, progress?, downloadedBytes, totalBytes)` | `progress` 0..1, **null se il peso non si conosce** (barra senza fine) |
| `Working(release, stage, message)` | `stage`: `Verifying`, `Installing`, `AwaitingUser` |
| `Installed(release)` | installata; l'app, di norma, sta per essere sostituita |
| `Failed(release, message)` | l'installazione si e' fermata, si puo' riprovare (ha una versione in mano che si e' fermata a meta') |
| `NeedsPermission(release)` | serve il permesso d'installare da questa app (una volta sola) |

Estensioni: `release` (la versione di cui parla lo stato, o null), `isBusy` (`Checking`, `Downloading`, `Working` — **anche l'attesa della conferma**: finche' il
sistema non ha avuto risposta, ripartire vorrebbe dire due finestre di conferma), `canInstall` (`Available`, `Failed`, `NeedsPermission`).

**Dai tipi di foundation.** `AvailableAppUpdate.toFluidUpdateRelease()` e `AppUpdateInstallState.toFluidUpdateState(release)` sono **l'unico posto** in cui i sei
passi dell'installatore diventano i cinque della vista (cosi' le app non lo riscrivono ognuna col suo `else`): `Downloading` con `totalBytes <= 0` non ha
percentuale; `Verifying`, `Installing`, `AwaitingUserAction` sono i tre `FluidUpdateStage` col messaggio dell'installatore; `Error` con
`AppUpdateErrorKind.InstallPermission` e' `NeedsPermission`, qualunque altro `Failed`. Non legano `engine-ui` a `engine-update`: parlano solo tipi di foundation.

**`FluidUpdate` (conti puri, provati sul computer).**

| funzione | cosa fa |
|---|---|
| `sizeLabel(bytes, locale)` | «812 KB», «12,4 MB» (base 1024; B senza decimali, KB 0, MB e GB 1); **null se `<= 0`**: la riga che lo dice sparisce, non diventa «0 B» |
| `percent(progress)` | intero **per difetto**, fra 0 e 100: a 0,996 e' 99, non 100 (arrivare a cento prima di aver finito e' lo stesso difetto della barra ferma in fondo) |
| `plainNotes(notes)` | note senza Markdown: via grassetto e intestazioni, punti elenco «•», righe vuote ridotte (nel changelog dello store il grassetto serve; in una riga sono solo asterischi) |
| `notesSummary(notes)` | il primo paragrafo ripulito; vuoto senza note |
| `lastCheckLabel(lastCheckedAtMillis, nowMillis, strings)` | sotto il minuto «adesso», poi minuti, ore, giorni; **una data nel futuro** (orologio spostato) vale «adesso», non «-3 minuti»; null o `<= 0` = «mai controllato» |
| `progressText(state, strings, locale)` | **una frase sola**, dalla stessa tabella, per l'avviso e per la riga delle impostazioni, cosi' i due posti non dicono cose diverse della stessa installazione; null per `Available`, `Idle`, `Checking`, `UpToDate`, `CheckFailed` |

**`FluidUpdateStrings`** (47 campi): avviso, impostazioni, e le frasi con un numero dentro sono **funzioni** (`promptTitle`, `availableMessage`, `downloading`,
`available`, `installVersion`, `lastCheckedMinutes/Hours/Days`) perche' «1 minuto» e «2 minuti» non sono la stessa frase con un numero diverso. `autoCheck`,
`autoCheckDetail` e `unknownError` dalla 3.0.1.

## FluidLabels, LocalFluidLabels, FluidSyncStrings

**Cos'e'.** Le parole che l'engine dice **da se'**, quelle che nessun parametro passava (3.0.1): i nomi per TalkBack di tasti e pannelli che i componenti
disegnano senza chiedere niente all'app. L'occhio di un campo segreto, la X di una pagina intera e il tasto indietro della barra erano scritti in italiano
dentro i componenti: un'app inglese li leggeva in italiano con TalkBack.

| campo di `FluidLabels` | letto da | di serie |
|---|---|---|
| `close` | la X della pagina intera (`FluidGlassModalPresentation.FullScreen`) | «Chiudi» |
| `showSecret` / `hideSecret` | l'occhio di `FluidTextField(secret = true)` | «Mostra il testo» / «Nascondi il testo» |
| `actions` | il titolo per TalkBack di un menu di azioni senza titolo (contestuale, del tasto, della barra) | «Azioni» |
| `back` | il tasto indietro (`FluidScreen`, `FluidPageChrome`, la barra dell'host, `FluidTopHeader`) | «Indietro» |
| `scrollToTop` | il tocco sul titolo che riporta la lista in cima | «Torna all'inizio» |
| `notification`, `notificationExpand`, `notificationDismiss`, `notificationClose` | la notifica in-app e le azioni TalkBack «Espandi»/«Chiudi» | |
| `sectionIndex`, `previousSection`, `nextSection`, `sectionPosition(label, position, total)` | l'indice di sezione («Marzo, 3 di 12») | |
| `hide` | la X di `FluidInlineMessage(onDismiss)` | «Nascondi» |
| `clear` | il tasto che svuota un campo di testo su una riga | «Cancella» |
| `message` | il segnaposto di un campo di messaggio della barra che non ne dà uno (dalla R4 non è più il titolo di un `FluidInlineMessage`: senza titolo si vede solo la frase) | «Messaggio» |
| `sync` (`FluidSyncStrings`) | `FluidSyncIndicator`, `FluidSyncNotice`, `FluidSyncAction`, `lastSyncLabel` (3.0.4) | italiano |
| `viewer` (`FluidViewerWords`) | i visori di `engine-ui` ([visori.md](visori.md), F8.49) | italiano |
| `search` (`FluidSearchLabels`) | i campi della ricerca (barra, `FluidSearchField`, «Trova») e i segnaposto dei preset (F8.52) | italiano |
| `filters` (`FluidFilterLabels`) | le pillole dei filtri, se l'app non dà `LocalFluidFilterLabels` (F8.52) | italiano |

**Di serie seguono le risorse Android dell'app (F8.119).** L'engine fornisce l'inglese in `values/` e l'italiano
in `values-it/`. L'app può aggiungere una voce in `values-fr/`, `values-pt/` e nelle altre lingue, usando i nomi
della [tabella delle risorse](parole.md). Android sceglie le parole del `LocalContext`, compresa la lingua scelta per l'app.

**Uso, per parole proprie.** Una volta alla radice, **sopra gli host** (che le leggono dove sono composti: menu e pop-up
compresi); quelle dell'app vincono:

```kotlin
val words = LocalFluidLabels.current.copy(close = stringResource(R.string.close))
CompositionLocalProvider(LocalFluidLabels provides words) { App() }
```

**Comportamento.**

- **Dove un componente ha gia' un parametro per la stessa parola vince il parametro** (`FluidPromptAlert(cancelLabel)`, `FluidSlider(contentDescription)`,
  `FluidSearchLabels`, `FluidUpdateStrings`): queste sono solo le parole che prima stavano dentro il componente.
- **Le liste si possono leggere anche fuori da Compose.** Con le risorse del contesto, usa `fromResources(resources)`
  su `FluidLabels`, `FluidSyncStrings` o `FluidDateTimeLabels`. `of(lingua)` continua a scegliere fra le due versioni Kotlin.
- `LocalFluidLabels` e `LocalFluidLanguage` hanno un valore di serie calcolato (`compositionLocalWithComputedDefaultOf`): letti dove non sono dati,
  seguono il `LocalContext` e la `LocalConfiguration`. Dati dall'app, cambiare il valore ricompone tutto il sotto-albero.
- `FluidLabels.calendar` (F8.53): le parole del calendario (`FluidCalendar`, `FluidDateCapsule`, la griglia di `FluidDateTimeSheet`, la data di fine
  del pannello «Ripeti»). Prima le sceglievano i componenti dalla Locale; ora vengono dalle parole dell'app, come le altre (M-63 di Pampa Mail).
- `cancel`, `save`, `undo`, `go`, `fastScroll`, `licensesTitle`, `licensesFootnote` (F8.53): le parole che alcuni componenti scrivevano da sé come
  valore di serie di un parametro (`FluidConfirmSheet`, `FluidConfirmationDialog`, `FluidPromptAlert`, la notifica con «Annulla», i visori,
  `FluidFastScroller`, `fluidLicensesSection`). Il parametro passato dall'app vince.
- **`FluidSyncStrings`** (3.0.4): le frasi dell'indicatore di sincronizzazione, dell'avviso e del suo dettaglio; `lastSyncLabel(strings = …)` le prende da li'. Le frasi con un
  numero sono funzioni (`minutesAgo`, `hoursAgo`, `notUpdated`, `updatedOn`).

**Trappole.**

- **Le due frasi `noticeGuidance` e `yearNotOpen` sono del dominio dell'app da cui l'engine e' nato** (parlano di una fonte dati che «non ha ancora aperto l'anno»): un'app con
  un'altra fonte le riscrive, anche in italiano. Il resto dell'italiano di `FluidSyncStrings` e' neutro.
- **Un campo nuovo di `FluidLabels`** va aggiunto alle risorse, alle versioni Kotlin e alla [tabella delle risorse](parole.md).
  Per un campo funzione aggiorna anche gli esempi nelle prove di confronto.

**Il test che fa cadere la build** (`FluidEnglishStringsTest`, in `engine-ui`): legge per **riflessione** i campi di `FluidLabels`, `FluidSyncStrings` (annidato) e `FluidUpdateStrings`
nelle due lingue e richiede (a) **gli stessi campi**, (b) **nessun campo inglese uguale all'italiano** (unica eccezione dichiarata: `channelBeta`, «Beta» in tutte e due), (c) nessun
campo inglese vuoto, (d) nessuna eccezione dichiarata che non esiste piu'. Un campo aggiunto domani senza la sua traduzione non passa; **un campo funzione senza un campionatore nel
test cade lo stesso**, perche' altrimenti nessuno guarderebbe cosa dice. (Il CHANGELOG dice anche «o perde un segnaposto»: il test non controlla i segnaposto uno per uno, ma
confronta l'output dei campionatori.)

**Versione.** `FluidLabels`/`LocalFluidLabels` 3.0.1; `message`, `sync`, `FluidSyncStrings` e tutte le versioni `english()` 3.0.4. Di serie nella lingua
del telefono, `of(lingua)`, `LocalFluidLanguage`, `calendar` e le parole dei parametri: 4.0 (F8.53). Risorse per le lingue dell'app: 4.0 (F8.119).

## fluidLicensesSection, FluidLicenseGroup, FluidLicenseDetails

**Cos'e'.** I crediti di terze parti che l'engine porta **dentro l'APK**, come righe di una pagina «Informazioni». La lista completa è in `FluidEngineLicenses`. La tabella riassume alcuni avvisi.

| opera | autore | licenza | cosa fa nell'app |
|---|---|---|---|
| AndroidLiquidGlass (backdrop) | Kyant | Apache-2.0 | il vetro: cattura dello sfondo, lente rifrattiva, bordo speculare |
| **LibrePods** | LibrePods contributors | **GPL-3.0** | i pulsanti (come crescono sotto il dito, lo seguono, vibrano) **e le pagine** (apertura, back sotto il dito) |
| Libraries.dev | Jakub Antalik | MIT | palette, tarature e modelli visivi di [Voice Glow](voice-glow.md) e [Onde di distorsione](distortion-wave.md), avviso completo in `assets/fluid-engine/licenses/libraries-dev-MIT.txt` |
| Inter | Rasmus Andersson | SIL OFL 1.1 | il carattere di tutta l'interfaccia |
| Square | Lelonio | «GPL-3.0 (no code taken)» | da qui si e' imparato come si porta il vetro su Android (nessun codice preso: la qualifica sta dentro la licenza perche' va letta *insieme* al nome) |

**Firma essenziale.**

```kotlin
fun LazyListScope.fluidLicensesSection(
  title: String, // facoltativo, di serie FluidLabels.licensesTitle
  footnote: String?, // facoltativo, di serie FluidLabels.licensesFootnote
  licences: List<FluidLicense> = FluidEngineLicenses,
  glass: Boolean = false,
  key: String = "fluid-licences", // R37 · E-114: il prefisso delle chiavi delle tre voci
  onOpenFailed: ((String) -> Unit)? = null, // R39 · E-152: cosa fare se il link non si apre (null: lo dice l'engine)
)
```

**Più sezioni nella stessa lista, e i sorgenti** (R37 · E-114, Pampa Archive). Le tre voci di una sezione (intestazione, corpo,
nota) hanno le chiavi `<key>-header`, `<key>-body` e `<key>-footnote`; di serie `key` è `fluid-licences`, cioè le chiavi di
sempre. **Due sezioni nella stessa `LazyColumn` vogliono due `key` diversi**: con la stessa Compose lancia «Key … was already
used» e la lista cade. Una pagina con due programmi e due licenze (GPL-3.0 e GPL-2.0-only):

```kotlin
LazyColumn {
  fluidLicensesSection(key = "programmi-gpl3", title = "Programmi GPL-3.0", footnote = null, licences = gpl3)
  fluidLicensesSection(key = "programmi-gpl2", title = "Programmi GPL-2.0", footnote = null, licences = gpl2)
}
// FluidLicense(nome, autore, licenza, url, ruolo, sourceUrl = "https://…/sorgenti")  // sourceUrl è facoltativo
```

`FluidLicense.sourceUrl` (facoltativo, di serie `null`) è dove stanno i **sorgenti** di un'opera la cui licenza chiede di
offrirli: la riga di `FluidLicenseGroup` mostra un tasto di testo **«Sorgenti»** accanto alla freccia (che continua ad
aprire `url`), e `FluidLicenseDetails` lo scrive sotto l'autore e la licenza. La parola è `FluidLabels.licensesSources`
(«Sorgenti», in inglese «Source code»), e TalkBack dice di quale opera parla («Sorgenti, LibrePods»). Senza `sourceUrl` la
riga è quella di sempre; le licenze dell'engine non ne hanno. `sourceUrl` è l'ultimo campo: `componentN`, il costruttore a
cinque campi e `copy` della R36 restano. La firma di `fluidLicensesSection` della R36 resta per i binari già compilati.
Prove: `R37E114LicensesTest` (engine-ui), `R37E114LicensesUiTest` (galleria).

**Un link che nessuna app apre non chiude l'app** (R39 · E-152, Pampa Archive). La riga della licenza e «Sorgenti» (in
`fluidLicensesSection`, `FluidLicenseGroup` e `FluidLicenseDetails`) aprono l'indirizzo con `rememberFluidSafeUriOpener`:
se nessuna app lo apre (un `git@github.com:….git`, un telefono senza browser) Compose 1.11 lancia un
`IllegalArgumentException` e, senza protezione, l'app si chiudeva. Ora il tocco non lancia e la persona legge **«Nessuna app
apre questo collegamento»** (in inglese «No app opens this link»): la card di vetro dell'engine se la pagina ha l'host degli
avvisi (`LocalFluidNotificationHostState`), se no un `Toast`. **`onOpenFailed: ((String) -> Unit)?`** è l'ultimo parametro
delle tre funzioni, di serie `null`: con una funzione, l'app riceve l'indirizzo che non si è aperto e decide lei; l'engine non
mostra niente. Le firme di prima (R36 e R37) restano per i binari già compilati e nascoste al sorgente. Lo stesso aiuto
(`FluidSafeUri.open(handler, uri)` per la parte pura, `rememberFluidSafeUriOpener(onOpenFailed, noAppText,
useNotificationHost)` per un componente) è pubblico, per un'app che apre un link di un'altra fonte; il link del Markdown, il
visore dati e la privacy di ARCore passano da lì. Prove: `R39E152SafeUriTest`, `R39ISignaturesTest` (engine-ui),
`R39E152SafeUriUiTest`, `R39E152OnOpenFailedUiTest` (galleria).

**Le coordinate Maven** (R39 · E-153, Pampa Archive). `FluidLicense.maven: String? = null` (ultimo campo, dopo `sourceUrl`) è
`gruppo:nome` della libreria quando l'opera si prende da un repository Maven (`com.google.zxing:core`); un'opera fatta di più
artefatti li scrive separati da una virgola (`mavenCoordinates` li restituisce uno per uno). **Non si vede sulla riga**: è un
dato, per l'app che costruisce la sua lista «Librerie» dal resoconto di `licensee` e deve togliere quello che l'engine
elenca già (ARCore, CameraX, Filament, XZ, Commons, ExifInterface, JavaCPP…) senza mostrarlo due volte. Le voci delle liste
dei moduli che sono librerie Maven lo hanno; i modelli, i dati, i caratteri, il codice nativo copiato nel modulo (libarchive,
PDFium, Tesseract data) e le licenze di `FluidEngineLicenses` (Haze, ThumbHash e il vetro sono sorgenti portati) no. Il
costruttore a cinque e a sei campi, le due `copy` di prima e i `componentN` da 1 a 6 restano. Prove: `R39ISignaturesTest`
(engine-ui), `R39E153MavenListsTest` (galleria), `R39E153ArMavenTest` (viewer-ar), `R39E153EditorSelectMavenTest`
(editor-select).

`FluidLicenseGroup(licences, modifier, glass, onOpenFailed)` e' la stessa lista fuori da una lazy list (pagina fatta di `Column`); `FluidLicenseDetails(licences, modifier, onOpenFailed)` e' la forma lunga, con **cosa
fa** ogni opera (`FluidLicense.role`) e non solo chi l'ha scritta: per una pagina di crediti vera invece di un elenco di conformita'.

**Perche' e' obbligatoria dalla 3.0.** *Non e' una cortesia: e' una condizione di licenza.*

- **Dalla 3.0 `engine-ui` contiene codice di LibrePods, GPL-3.0** (`FluidPress.kt`, `FluidButtonGesture.kt` e le parti di aptica, bagliore e lente; le pagine di `ui/page/*`): i tasti si
  comportano *esattamente* come quelli di LibrePods perche' portano lo stesso codice. **Un'app che distribuisce l'engine 3.0 e' un'opera derivata e va distribuita sotto
  GPL-3.0**: i sorgenti a chi riceve l'APK, con la stessa licenza. E' una scelta di Alessio (31 ottobre 2026), per tutte le app Pampa che usano l'engine; un'app che non puo' essere
  GPL-3.0 resta sulla 2.13. La pagina «Informazioni» lo dice con questa sezione (e `LICENSES/LibrePods.md` e `LICENSES/` nel repo dell'engine hanno i testi).
- L'Apache-2.0 del vetro chiede che **l'avviso viaggi con la distribuzione**: un avviso che esiste solo in un Markdown nel repository non ha accompagnato la distribuzione, che e'
  la cosa che la licenza chiedeva. La OFL di Inter chiede la riga di copyright.
- La lista sta **nell'engine e non in ogni app**: e' cio' che impedisce che sia giusta in un'app e vecchia di tre versioni nelle altre quattro. Tienila allineata ai file di `LICENSES/`.

**Comportamento.**

- Ogni riga e' una `FluidListRow` (titolo = nome, sottotitolo = «autore · licenza», chevron) che apre l'indirizzo con `rememberFluidSafeUriOpener` (R39 · E-152: mai un'eccezione): senza «Apri» scritto (la chevron lo
  dice gia').
- **Il default di `footnote` dice che l'app e' GPL-3.0** e include la versione dell'engine (`EngineBuild.VERSION`). **Un'app che passa una `footnote` sua deve aggiungere la frase nella
  sua lingua**: passare un testo che non la contiene toglie dalla pagina proprio l'avviso per cui la sezione e' obbligatoria. `footnote = null` la toglie del tutto.
- `title` e `footnote` sono **in italiano di serie**: un'app tradotta li passa (due frasi italiane nel mezzo di una pagina inglese: successe). Le righe di `FluidLicenseGroup`
  mostrano nomi propri e identificatori di licenza (non si traducono); **`FluidLicense.role` e' in italiano e compare solo in `FluidLicenseDetails`**: una pagina inglese che la usa
  passa una lista `licences` con i suoi `role`.
- `glass` (3.0.1): era l'unico gruppo opaco di una pagina «Informazioni» tutta di vetro.

**Trappole.**

- **Non togliere LibrePods dalla lista** passando una `licences` tua: la voce di LibrePods (e la nota) stanno in `FluidEngineLicenses`; una lista che la ometta e' una pagina che non
  dice quello che la licenza richiede.
- Un'app che mostra `fluidLicensesSection()` **cambia a vista** nella 3.0 (nota e ruolo di LibrePods nuovi): se passa una `footnote` sua deve aggiornarla.

**Versione.** `fluidLicensesSection`, `FluidLicenseGroup`, `FluidLicenseDetails`: 1.4.0. La voce LibrePods, la nota GPL e il ruolo «i pulsanti e le pagine»: **3.0** (BREAKING).
`glass`: 3.0.1.

## Le pagine delle notifiche (F8.19)

Tre pagine intere (`FluidScreen`) per le notifiche vere di Android, che leggono un `FluidNotifyCenter` (lo dà
`engine-notify`: `FluidNotify.get(context).center`; il tipo sta in `engine-foundation`, quindi engine-ui non dipende da
engine-notify). Righe di impostazioni, **di serie senza vetro** (R39 · M-163: `ambient` e `glass` in coda lo accendono). Rileggono lo stato alla ripresa (al ritorno dalle impostazioni di
Android); il segno a destra delle righe cambia **sfocato** quando lo cambia l'app (`FluidGlassContentTransition`), il
numero in attesa scorre (`FluidNumericText`); con «Riduci movimento» cambia di colpo.

| pagina | cosa c'è | come iOS |
|---|---|---|
| `FluidNotificationSettingsPage(center, onBack, onOpenUpcoming, onOpenHealth)` | «Attiva le notifiche» col permesso dal tasto (`rememberFluidPermission`), i canali con parole comuni e la loro consegna (Subito, Nel riepilogo, Sempre subito, spento in Android: la riga porta alla pagina del canale; **i canali di un gruppo stanno sotto l'intestazione col nome del gruppo**, R39 · M-163), il **riepilogo programmato spento di serie** (due orari, i canali che ci vanno), i Live Update di Android 16, Non disturbare, i rimandi | le impostazioni delle notifiche di un'app, «Consegna» e Riepilogo programmato |
| `FluidUpcomingRemindersPage(center, onBack)` | «Cosa succederà»: i promemoria in programma (oggi alle 20:00 · al minuto o entro 10 minuti · Ogni giorno), «Togli» nel menu della riga e come azione di TalkBack; sotto, quelli arrivati col ritardo vero e il perché | — |
| `FluidNotificationHealthPage(center, onBack)` | «Le notifiche non arrivano?»: i controlli, prima ciò che non va (notifiche spente, app sospesa da One UI, un canale spento, allarmi esatti, Non disturbare, Live Update), ogni riga porta nel punto giusto; il segno sta nella piastrella a sinistra, a destra solo «A posto» (R4: niente seconda spunta) | — |

Le parole: `FluidNotifyPageLabels` (`english()`). I tag dei test: `FluidNotifyPageTags`.

**R39 · M-163 (`ENG-F6-02`, Pampa Mail).**
- **I gruppi di canali.** Un canale con `group` (`FluidNotifyChannelInfo.group`, il nome: in `engine-notify` quello di
  `FluidNotifyChannelGroup`) sta sotto un'intestazione col nome del gruppo. Con due account che hanno ognuno i suoi «Messaggi»
  e «Agenda» la pagina ha due intestazioni, e i canali omonimi non sembrano più doppioni. I canali **senza** gruppo vengono
  per primi, sotto «Cosa arriva» come prima; poi un gruppo alla volta, nell'ordine in cui compaiono. Senza gruppi la pagina è
  identica a quella di prima. Col riepilogo acceso la lista «Nel riepilogo» fa lo stesso: «Nel riepilogo · Mario»,
  «Nel riepilogo · Giulia» (nessuna parola nuova: la parola è quella di sempre e il nome del gruppo).
- **In coda a tutte e due le pagine** (`FluidNotificationSettingsPage`, `FluidNotificationHealthPage`): `ambient:
  FluidAmbient? = null` e `glass: Boolean = false` (i gruppi e i messaggi della pagina diventano di vetro sul fondale: serve
  `ambient`, senza fondale `glass` non fa niente, come per ogni `FluidListGroup`); `footer: (LazyListScope.() -> Unit)? =
  null` (le righe che l'app mette **in fondo alla lista**, dentro lo scorrimento: la versione, un link; `item { … }`);
  `contentMaxWidth: Dp = FluidScreenDefaults.ContentMaxWidth` (la larghezza di lettura su un tablet: è quella di
  `FluidScreen`, 760 dp, che le pagine avevano già; ora la si può cambiare). Le firme di prima restano come
  `@Deprecated(HIDDEN)`. Di serie niente cambia su un telefono.
- `FluidNotifyConfig(usesLiveUpdates = false)` (in `engine-notify`, vedi [../moduli/notify.md](../moduli/notify.md)):
  la riga «Live Update» e il controllo «live» della salute non compaiono.

## Il Laboratorio: FluidLab, FluidLabPage, FluidLabRow (F8.24)

**Cos'e'.** Le **funzioni sperimentali** dell'app, che l'utente accende da sé da una pagina «Laboratorio» nelle
impostazioni, come la pagina «Feature Flags» di Safari su iPhone (Impostazioni › App › Safari › Avanzate › Feature Flags):
interruttori raggruppati e «Ripristina tutto» in fondo. Nota di Alessio sulla scheda `flag-graduali`: «qualcosa di
nativo dell'engine per le funzioni sperimentali e l'opzione di attivarle nelle impostazioni, ma il flag remoto non mi
interessa». Quindi **niente rete e niente flag remoti nuovi**: la scelta resta sul telefono. Il kill switch e i flag
degli incidenti di PampAI restano in `engine-config` ([../config-remota.md](../config-remota.md)).

**La parte senza interfaccia sta in `engine-foundation`** (`foundation.lab`): la legge anche il codice che non disegna.

```kotlin
val NuovoEditor = FluidExperiment("nuovo-editor", "Nuovo editor", "L'editor che arriva con la 4.1.", group = "Interfaccia")
val MotoreNuovo = FluidExperiment("motore-db", "Motore nuovo", "Il database nuovo.", applies = FluidExperimentApplies.NextLaunch)
val lab = FluidLab.create(context, listOf(NuovoEditor, MotoreNuovo))      // uno per processo, nell'Application
if (lab.isEnabled(NuovoEditor)) { … }                                    // una mappa, niente disco
```

- `FluidExperiment`: `key` stabile (minuscole, cifre, `-`, `_`, `.`, fino a 48), `title`, `summary`, `group`,
  `defaultEnabled` (di serie spenta), `applies`, `expires`.
- `FluidExperimentApplies.Immediately` (di serie): chi legge dopo la scelta vede il valore nuovo.
  `FluidExperimentApplies.NextLaunch`: `isEnabled` resta quello di quando il processo è partito, e la pagina dice «Al
  prossimo avvio» (per ciò che si decide una volta: un motore, il materiale prima del primo fotogramma).
- `expires`: dopo l'ultimo giorno la funzione **sparisce** dalla pagina e torna com'è di serie (finita nell'app o tolta),
  come le voci di Safari. La scelta di una funzione che non c'è più si dimentica: un nome riusato non si ritrova acceso.
  La scadenza si guarda **a ogni lettura** (R3): un'app che resta aperta oltre la mezzanotte dell'ultimo giorno la vede
  tornare di serie subito in `isEnabled`, non al prossimo avvio; la pagina la toglie quando si riapre. Il giorno è
  quello del telefono; `FluidLab(esperimenti, memoria, today = { giorno })` per le prove (con un `LocalDate` fisso vale
  sempre quel giorno).
- La memoria: le `SharedPreferences` tutte sue `fluid-lab` di `FluidLab.create`, scritte con `apply()`; una scelta
  uguale al valore di serie non resta scritta. `FluidLabStore.preferences(prefs)` va bene anche sulle preferenze
  dell'app: le scelte stanno sotto `fluid-lab.<nome>` e le altre chiavi non si leggono e non si toccano, nemmeno da
  «Ripristina tutto» (R3: prima la nascita del Laboratorio toglieva ogni booleano dell'app e il ripristino svuotava il
  file). `FluidLabStore.inMemory()` per le prove. Con `deviceProtected = true` (R38 · K-08) il file sta nella memoria
  protetta dell'app e si legge anche prima del primo sblocco dopo l'accensione (una tastiera in Direct Boot); di serie
  resta la memoria normale, che a quell'ora non c'è (`IllegalStateException`). Le scelte non passano da sole da una
  memoria all'altra: [tema](tema.md), «Direct Boot: cosa sì e cosa no».
- `lab.state` (`FluidLabState`, un valore intero sostituito a ogni cambio: la regola di F7.21) dice la scelta di ogni
  funzione e quelle che aspettano il riavvio; `lab.enabledExperiments()` serve a una segnalazione.

**La pagina** (`FluidLabPage`, in `engine-ui`, `ui.fluid.lab`): una pagina intera (`FluidScreen`) con la nota in cima
(«Funzioni nuove ancora in prova…»), un gruppo per `group` (quello senza nome in cima), un `FluidToggleRow` per funzione
col riassunto sotto, «Ripristina tutto» con la conferma (che resta aperta dopo una rotazione, R5), e `onReportProblem`
come ultima riga (di solito
`feedback.open()` di [`engine-feedback`](../moduli/feedback.md)). Senza funzioni dice «Niente in prova». Righe di
impostazioni, niente vetro; gli interruttori li muove il dito e restano nitidi. **`FluidLabRow`** è la riga che la apre
(«Laboratorio», «2 funzioni accese»), e con `hideWhenEmpty` (di serie) non c'è se l'app non ha niente in prova. Le
parole: `FluidLabLabels` (`english()`); i tag: `FluidLabTags`. **Limite noto:** il conto della riga (`enabledCount`)
guarda le scelte, non la scadenza: una funzione accesa che scade mentre l'app resta aperta sparisce dalla pagina e torna
di serie, ma la riga la conta ancora finché l'app non riparte.

## Le funzioni sperimentali «native» (F8.92)

**Cos'e'.** Il modo unico, uguale in ogni app Pampa, di offrire una funzione non ancora finita che l'utente accende da sé
(FY-01 di Fluidify: il primo uso è **Soloist**, il player ufficiale di Spotify). È **lo stesso Laboratorio** di F8.24, con
quello che mancava a una funzione che esce davvero: i testi nelle due lingue, un avviso, i requisiti del telefono, la
conferma prima di accendere, la sezione da mettere dentro le impostazioni e il legame coi flag remoti di `engine-config`.
Nota: F8.24 aveva lasciato fuori il remoto («il flag remoto non mi interessa»); F8.92 lo aggiunge **facoltativo**: senza
`followRemoteConfig` il Laboratorio è quello di prima.

**Dichiarare una funzione** (`engine-foundation`, `foundation.lab`). I campi nuovi di `FluidExperiment` sono tutti
facoltativi e stanno in fondo: una dichiarazione di F8.24 resta valida e si vede com'era.

| campo | cosa fa |
|---|---|
| `title`, `summary` | le parole **di serie**: l'inglese, per una funzione nuova (F8.53) |
| `titleRes`, `summaryRes`, `warningRes`, `groupRes` | F8.98 · le stesse come risorse dell'app, per più lingue: [sotto](#le-funzioni-sperimentali-in-più-lingue-f898) |
| `titleItalian`, `summaryItalian` | le stesse in italiano, su un telefono (o un'app) in italiano |
| `warning`, `warningItalian` | un avviso («può non funzionare», «usa il tuo account»): sta nella riga e nella conferma |
| `requirements` | `FluidExperimentRequirement.Arm64`, o uno dell'app: `FluidExperimentRequirement("account", "Needs an account", "Serve un account") { haAccount() }` |
| `confirmBeforeEnabling` | accenderla chiede prima «Accendere «Soloist»?» con l'avviso; spegnerla mai |
| `hiddenUntilRemote` | esce nascosta: la mostra il manifest (`"experiment.<key>.hidden": false`); senza rete resta nascosta |
| `defaultEnabled` | resta falso: una funzione sperimentale si accende per scelta |

**Leggerla.** `lab.isEnabled(Soloist)` è il valore subito, dal primo fotogramma (le `SharedPreferences` del Laboratorio si
leggono alla nascita, in modo sincrono: per questo la scelta non sta nel DataStore di `engine-storage`, che arriva dopo).
`lab.enabled(Soloist)` è lo stesso valore come `Flow<Boolean>`, che emette solo i cambi (scelta, manifest, requisiti).
`lab.status(Soloist)` dice perché non vale: `FluidExperimentStatus.Available`, `TurnedOffRemotely`, `Unavailable`
(manca un requisito: `lab.state.value.unmet[key]`) o `Hidden`. Un requisito che cambia ad app aperta (l'utente entra con
l'account) vuole `lab.refreshRequirements()`; quelli del telefono (arm64) no.

**Spegnere da remoto.** Ogni funzione ha due flag suoi nel manifest di `engine-config`, che l'app non dichiara:
`experiment.<key>.off` (il kill switch della funzione) e `experiment.<key>.hidden` (la nasconde). Anche negli `overrides`
di una sola app. **Nessuno dei due tocca la scelta salvata**: quando il flag torna spento, la funzione torna com'era. Il
kill switch vale subito, anche per una funzione «al prossimo avvio». Una funzione non disponibile non si accende
(`setEnabled(…, true)` non fa niente), spegnerla si può sempre.

```json
"engine": { "flags": { "experiment.soloist.off": true },
            "overrides": { "dev.antigravity.fluidify": { "flags": { "experiment.soloist.off": false } } } }
```

```kotlin
// Nell'Application, una volta: la copia in cache subito, poi ogni refresh riuscito.
lab.followRemoteConfig(remoteConfig, applicationScope)
applicationScope.launch { remoteConfig.refreshIfStale() }
```

Senza rete vale l'ultimo manifest valido; senza un manifest mai scaricato valgono i default dei flag (le funzioni valgono,
quelle `hiddenUntilRemote` restano nascoste): l'app si comporta come il giorno in cui è uscita. **Trappola:** la copia in
cache arriva da DataStore qualche millisecondo dopo la nascita del Laboratorio; una funzione che decide il primo
fotogramma e deve rispettare il kill switch anche lì aspetta `remoteConfig.current()` prima di leggerla.

**La sezione** (`engine-ui`, `ui.fluid.lab`). `fluidExperimentsSection(lab)` dentro la `FluidScreen` delle impostazioni,
accanto a `fluidAppearanceSection`: il titolo «Funzioni sperimentali» («Experimental features»), un gruppo di righe e la
nota sotto. Senza funzioni visibili non c'è, nemmeno il titolo. `FluidExperimentsGroup(lab)` è lo stesso gruppo fuori da
una lista pigra; `FluidExperimentRow` è la riga sola (la conferma, lì, è dell'app: `fluidExperimentNeedsConfirmation`).

- **La riga**: il nome, l'etichetta «Sperimentale» (una capsula accanto al titolo, o sotto se il titolo è lungo; cresce col
  testo), il riassunto, l'avviso, e lo stato quando non vale: «Spenta per ora dallo sviluppatore», «Non disponibile su
  questo telefono · Solo sui telefoni ARM a 64 bit», «Al prossimo avvio». L'interruttore è quello di `FluidToggleRow`.
- **Una riga che non vale** ha l'interruttore spento e sfumato e non risponde; il testo resta al contrasto pieno, perché
  dice il motivo (diverso dalla riga disattivata di `FluidToggleRow`, che sfuma tutta).
- **TalkBack**: un interruttore solo per riga, col nome come testo e «nome, Sperimentale, riassunto, avviso, stato» come
  descrizione; «disattivato» quando non vale.
- **Testo grande**: la riga cresce (a 200% passa da una a più righe di testo) e resta dentro lo schermo; nessun testo è
  tagliato coi puntini. **Riduci movimento**: niente si muove da solo; l'interruttore segue la regola dell'engine.
- **La conferma** è un `FluidAlert` nell'host dei vetri («Annulla», «Accendi»), salvata come gli altri avvisi (una rotazione
  non la chiude). Il testo è l'avviso della funzione, o `confirmDefault`.
- **La pagina «Laboratorio»** usa la stessa riga senza l'etichetta (lì è tutto in prova): una funzione dichiarata come in
  F8.24 si vede come prima; le nascoste spariscono, e `FluidLabRow` sparisce se sono tutte nascoste.

Le parole sono in `FluidLabLabels` (`sectionTitle`, `sectionFootnote`, `experimentalBadge`, `turnedOffRemotely`,
`unavailable`, `confirmTitle`, `confirmDefault`, `confirmTurnOn`, con `english()`); i tag in `FluidLabTags` (`Section`,
`Badge`, `Confirm`, `experiment(key)`).

**I report dei problemi.** «Segnala un problema» (`engine-feedback`) dice già le funzioni accese, col nome nella lingua
dell'app e, dalla F8.98, **la chiave accanto** (`- Soloist (soloist)` nel file, `experimentKeys` in `segnalazione.json`):
il nome cambia con la lingua di chi segnala, la chiave no. La diagnostica (`engine-diagnostics`) le mette nei rapporti con `diagnostics.includeExperiments(lab)`: solo le
chiavi (`soloist`), al momento del crash e nei fotogrammi del giorno. Sul telefono ci sono sempre; verso il server partono
con `FluidDiagnosticsConfig(sendExperiments = true)`, da accendere **dopo** aver pubblicato il Worker di F8.92 (quello di
prima rifiuta il campo e la coda non partirebbe più). Dettagli: [diagnostics](../moduli/diagnostics.md).

### Ricetta: Soloist in Fluidify (FY-01)

```kotlin
// 1. La dichiarazione, in un posto solo dell'app (per esempio Experiments.kt).
object Experiments {
  val Soloist = FluidExperiment(
    key = "soloist",
    title = "Soloist",
    summary = "Spotify's official player inside Fluidify, instead of the built-in one.",
    summaryItalian = "Il player ufficiale di Spotify dentro Fluidify, al posto di quello di serie.",
    warning = "May not work on every phone, and uses your Spotify account.",
    warningItalian = "Può non funzionare su ogni telefono, e usa il tuo account Spotify.",
    requirements = listOf(FluidExperimentRequirement.Arm64),   // la libreria di Spotify c'è solo per arm64
    confirmBeforeEnabling = true,
  )
  val all = listOf(Soloist)
}

// 2. Nell'Application: uno per processo, legato al manifest e alla diagnostica.
val lab = FluidLab.create(this, Experiments.all)
lab.followRemoteConfig(remoteConfig, applicationScope)
FluidDiagnostics.get()?.includeExperiments(lab)

// 3. Nelle impostazioni (FluidScreen), dopo le sezioni dell'app.
fluidExperimentsSection(lab)

// 4. Dove si sceglie il player: il valore subito, e i cambi.
val player = if (lab.isEnabled(Experiments.Soloist)) playerSoloist() else playerDiSerie()
viewModelScope.launch { lab.enabled(Experiments.Soloist).collect { usaSoloist -> cambiaPlayer(usaSoloist) } }
```

Per spegnerlo a tutti (un problema col player di Spotify): `"experiment.soloist.off": true` nei `flags` del manifest di
Fluidify, con un commit. Chi l'aveva acceso lo vede spento con «Spenta per ora dallo sviluppatore»; quando il flag torna
falso, lo ritrova acceso. Su un telefono senza arm64 la riga c'è, spenta, con «Solo sui telefoni ARM a 64 bit». La scena
«Funzioni sperimentali» della galleria (Elementi nuovi › F8.92) è questa ricetta, con due interruttori che fanno da manifest.

### Le funzioni sperimentali in più lingue (F8.98)

(FY-05 di Fluidify: otto lingue, e l'avviso di Soloist va capito prima di accendere.)

**La strada: le risorse Android.** L'app dà gli **id** delle sue stringhe e Android sceglie la lingua coi ripieghi di
sempre (lingua dell'app delle impostazioni, elenco delle lingue del telefono, `values/` per chi non ha la traduzione). Non
c'è una funzione `(Locale) -> String`: rifarebbe in Kotlin, peggio, quello che `strings.xml` fa già, e le app Pampa le
traduzioni le hanno lì. **Perché non basta `context.getString(…)` nella dichiarazione:** il Laboratorio è uno per processo e
un cambio di lingua non lo fa rinascere, quindi le parole resterebbero quelle del primo avvio. Con gli id si leggono ogni
volta che si mostrano.

**La funzione.** Il costruttore con `titleRes` e `summaryRes` (più `warningRes` e `groupRes`, facoltativi) non chiede
nessuna stringa nel codice. L'inglese va in `values/`, l'italiano in `values-it/`, e così le altre. Il motivo di un
requisito è `FluidExperimentRequirement.arm64(R.string.…)`, o `FluidExperimentRequirement("account", R.string.…) { … }` per
uno dell'app.

**Le parole della sezione.** `FluidLabLabelResources` ha un id per ogni voce di `FluidLabLabels`; si dà quello che serve,
il resto resta quello dell'engine (italiano su un telefono italiano, inglese in tutti gli altri). In una composizione
`fluidLabLabels(ids)` fa il `FluidLabLabels` da passare come `labels` (alla sezione, a `FluidExperimentsGroup`, a
`FluidLabPage`, a `FluidLabRow`); fuori c'è `FluidLabLabels.fromResources(context, ids)`.

Ricetta per Fluidify (le chiavi, il flag remoto e la scelta salvata non cambiano):

```kotlin
// Experiments.kt (le funzioni di Fluidify)
fun soloist(runtimePresent: () -> Boolean) = FluidExperiment(
  key = "soloist",
  titleRes = R.string.soloist_title,
  summaryRes = R.string.soloist_summary,
  warningRes = R.string.soloist_warning,
  requirements = listOf(
    FluidExperimentRequirement.arm64(R.string.soloist_needs_arm64),
    FluidExperimentRequirement("soloist-runtime", R.string.soloist_not_included, runtimePresent),
  ),
  confirmBeforeEnabling = true,
)

val LabWords = FluidLabLabelResources(
  sectionTitle = R.string.lab_section_title,            // «Funzioni sperimentali»
  sectionFootnote = R.string.lab_section_footnote,
  experimentalBadge = R.string.lab_experimental,        // «Sperimentale»
  turnedOffRemotely = R.string.lab_turned_off,          // «Spenta per ora dallo sviluppatore»
  unavailable = R.string.lab_unavailable,
  nextLaunch = R.string.lab_next_launch,
  confirmTitle = R.string.lab_confirm_title,            // «Accendere «%1$s»?»
  confirmDefault = R.string.lab_confirm_default,
  confirmTurnOn = R.string.lab_turn_on,
  cancel = R.string.lab_cancel,
)

// SettingsScreen.kt, nella composizione, sopra la FluidScreen
val labWords = fluidLabLabels(LabWords)
FluidScreen(…) {
  fluidExperimentsSection(app.experimentLab, labels = labWords)
}
```

```xml
<!-- values-de/strings.xml, e lo stesso in values/, values-it, -es, -fr, -hi, -pt, -tr -->
<string name="soloist_warning">Soloist ist Spotifys Player für Linux … </string>
<string name="lab_confirm_title">„%1$s“ einschalten?</string>
```

Cose da sapere:

- **Una voce data vale in tutte le lingue**: va in `values/` e in ogni `values-…`, **italiano compreso**. Un'app che dà
  `sectionTitle` e non lo traduce in italiano mostra l'inglese dell'app a un telefono italiano, non più l'italiano
  dell'engine.
- Se si danno le risorse alla funzione ma non alla sezione, in tedesco esce la funzione in tedesco ed «Experimental» in
  inglese. Vanno date tutte e due.
- Con le risorse, `experiment.title`, `.summary` e `.warning` (le proprietà) **non hanno parole**: sono la chiave, il vuoto e
  nullo. Un'app che mostra l'avviso per conto suo lo legge con `experiment.warning(context)` (e `title(context)`).
- Una funzione può avere tutte e due le cose (stringhe **e** risorse): vincono le risorse; le stringhe restano per chi legge
  senza `Context`.
- **Il turco.** Il titolo della sezione e quello dei gruppi si scrivono in maiuscolo: il titolo dato dall'app e i gruppi
  presi dalle risorse (`groupRes`) lo fanno nella lingua in uso («Deneysel özellikler» → «DENEYSEL ÖZELLİKLER», con la i
  puntata), le parole di serie dell'engine e i gruppi scritti nel codice restano com'erano. Come `textAllCaps` di Android:
  se l'app dà un titolo ma non lo traduce in turco, l'inglese prende la «İ». Le altre testate dell'engine
  (`FluidSectionHeader` usata a mano) fanno ancora il maiuscolo senza guardare la lingua.
- **TalkBack** riceve le stesse parole che si vedono, nella lingua dell'app; la voce che le legge la sceglie TalkBack, come
  per il resto dell'app (provato in Robolectric sulle descrizioni, non a voce su un telefono).
- Le righe «Segnala un problema» e la diagnostica riconoscono la funzione dalla chiave (vedi sopra). Anche il foglio di
  segnalazione si traduce allo stesso modo: [`../moduli/feedback.md`](../moduli/feedback.md), «In più lingue».

### Una funzione con una pagina sua (F8.99, FY-30 di Fluidify)

Soloist ha una pagina sua (account, build, giorni, registro, qualità). Prima la riga del Laboratorio aveva solo
l'interruttore, e per arrivare alla pagina Fluidify metteva una seconda riga sotto la sezione, che sembrava un'altra cosa.
Ora la funzione **dice di avere impostazioni** e la sua riga, **quando è accesa**, mostra sotto il riassunto un collegamento
«Impostazioni di Soloist ›», **dentro la stessa riga**:

- **la funzione** (`engine-foundation`): `FluidExperiment(…, hasSettings = true)`, o un nome suo per il collegamento
  (`settingsLabel`, `settingsLabelItalian`, o `settingsLabelRes` per un'app in più lingue; darne uno vale `hasSettings`). Di
  serie il nome è quello del Laboratorio col nome della funzione: «Impostazioni di Soloist», «Soloist settings»
  (`FluidLabLabels.openSettings`; dalle risorse dell'app `FluidLabLabelResources(openSettings = R.string.…)`, con `%1$s` al
  posto del nome). Con le risorse: `FluidExperiment(key, titleRes = …, summaryRes = …, hasSettings = true)`;
- **dove porta lo dice la sezione**, non la funzione: `fluidExperimentsSection(lab, onOpenSettings = { experiment -> … })`
  (anche `FluidExperimentsGroup`, `FluidLabPage`, e `FluidExperimentRow(onOpenSettings = …)` per la riga da sola). La
  funzione nasce una volta per processo, quando l'app parte, e non conosce le pagine dell'app; la sezione sta dove l'app
  naviga. Senza `onOpenSettings` il collegamento non c'è, come prima;
- **il tocco** sul collegamento apre la pagina e non tocca l'interruttore; il resto della riga accende e spegne come sempre.
  **Il bersaglio è alto almeno 48 dp** (F8.99b), come ogni tocco dell'engine, senza cambiare come appare: si prende lo spazio
  vuoto sopra il collegamento (4 dp) e una parte del margine basso della riga (8 dp), così la riga cresce solo di quello che
  manca (3 dp col testo di serie). Resta dentro la riga, lontano dall'interruttore, e non arriva alla riga sotto;
- **TalkBack**: la riga resta un interruttore solo (la regola della riga), e il collegamento è un'**azione della riga** con
  lo stesso nome («Impostazioni di Soloist»): un controllo dentro un nodo solo non si raggiunge;
- **spenta, non disponibile o spenta da remoto**: niente collegamento. Una funzione dichiarata prima non ne ha.

Ricetta per Fluidify (al posto di `SoloistLabRow` sotto la sezione):

```kotlin
// la funzione: FluidExperiment(…, hasSettings = true)   // o settingsLabelRes = R.string.soloist_settings
fluidExperimentsSection(app.experimentLab, labels = fluidLabLabels(LabWords), onOpenSettings = { experiment ->
  if (experiment.key == "soloist") openPage(SettingsPage.Soloist)
})
```

Con le parole della sezione nelle 8 lingue, la voce `openSettings` va aggiunta a `FluidLabLabelResources` dell'app
(«Impostazioni di %1$s» in `values-it`, «%1$s settings» in `values/`, …). La pagina di Soloist resta anche nell'elenco
principale delle impostazioni, se Fluidify la vuole lì.

Provato da `F8p99ExperimentSettingsTest` (engine-ui: chi ha il collegamento e il suo nome nelle due lingue) e
`F8p99TextAuroraLabUiTest` (sample: la riga spenta senza collegamento, accesa col collegamento dentro la riga e l'azione di
TalkBack, il tocco che apre la pagina senza spegnere, di nuovo spenta; senza `onOpenSettings` o senza impostazioni la riga di
prima; F8.99b, `ilCollegamentoHaUnBersaglioDa48dp`: il bersaglio da 48 dp dentro la riga e lontano dall'interruttore, i tocchi
a metà fra il testo e il bordo che aprono la pagina, il tocco appena sotto che va alla riga dopo; sulla patch di F8.99 cadeva,
col bersaglio a 33 dp).

## Cosa e' verificato dai test

- `FluidAppearanceTest` (`engine-ui`, 19 casi): le voci di tema sono tre e `AMOLED` non e' una di loro; il nero vale per il tema `AMOLED` come per l'interruttore; scegliere un tema
  non perde il nero; `DYNAMIC` senza supporto, o spento, e' il marchio; un preset con nome sparito accende il marchio; `Dynamic` riaccende il colore dinamico; la scelta e la sua
  traduzione si rincorrono; la prova dell'aptica parte solo da spento ad acceso; il gruppo degli interruttori ha solo le righe che l'app vuole.
- F8.80: `F8p80NeroAssolutoTest` (`sample`, Robolectric, con `PixelCopy`): dopo il passaggio da Scuro a Chiaro (e per una riga con interruttore e una di scelta che si disattivano dentro una `FluidScreen`) la riga ha il suo inchiostro **in ognuno dei 40 fotogrammi** che seguono (nessuno sotto la metà della riga a riposo), con e senza vetro; da Chiaro a Scuro lo stesso. Rossa sulla base `2b68319`: il primo fotogramma ha da 110 a 300 pixel contro 2.435–10.614 a riposo (una riga vuota).
- `FluidAppearanceSectionTest` (`sample`, Robolectric, 9): la sezione parte dal valore delle impostazioni, scegliere «Scuro» cambia solo il tema, toccare la voce gia' scelta non
  scrive, il nero non risponde nel chiaro e risponde nello scuro, un `AMOLED` salvato si legge «Scuro» + nero, un preset scrive l'accento, la riga del vetro compare solo se l'app la porta,
  l'aptica accesa fa sentire un colpo e spenta no.
- R37 · E-120: `R37E120AppearanceSummaryTest` (`engine-ui`: tema di sistema e colore di serie da Pampa Store, un'eccezione locale, nessuna provenienza senza Store, i colori di sistema, il nero assoluto che è «Scuro», le parole in italiano e in inglese).
- F8.78: `F8p78AppearanceOriginTest` (`engine-ui`: «Da Pampa Store» / «Solo in quest'app», la riga solo con un'eccezione, le parole
  nelle due lingue), `F8p78LocalAppearanceTest` (`engine-storage`: segue, eccezione, nero e aptica che restano dell'app, torna a seguire
  tutte o una, senza Store, ogni campo di `EngineSettings` considerato), `F8p78LocalAppearanceStoreTest` (`engine-account`, Robolectric, il
  file vero: lo Store che cambia sotto un'eccezione, `update` che non fa eccezioni, `lastKnown` con le eccezioni senza avviare la sorgente),
  `F8p78SharedAppearanceUiTest` (`sample`, Robolectric: la sezione col fondale, con e senza Store, italiano e inglese, il tocco, il cursore,
  «Torna a seguire», con le catture).
- `FluidUpdateModelTest`: i conti puri (peso sconosciuto = niente, percentuale per difetto e fra 0 e 100, note senza Markdown, «mai controllato», data nel futuro), la
  traduzione dai tipi di foundation (progress null senza peso, i tre passi d'attesa, permesso ≠ fallimento), `isBusy` anche per l'attesa del sistema, `canInstall`.
- `FluidUpdateControllerTest`: nessuna novita' = aggiornata (non errore); un controllo che non riesce, anche se l'updater lancia, e' `CheckFailed`; un secondo tocco non rilancia;
  canale e versione saltata arrivano all'updater; si installa fino in fondo; il permesso e' `NeedsPermission` e lo stesso tocco riprova; un'eccezione dell'installatore e' `Failed`
  col suo messaggio.
- `FluidEnglishStringsTest` (`engine-ui`): vedi sopra (le versioni inglesi non lasciano campi italiani; l'italiano resta il default; `lastSyncLabel` dice le frasi che gli si danno).
- `FluidLabelsTest` (`sample`): di serie le parole sono italiane; un'app tradotta le passa alla radice e valgono anche dentro gli host (la X della pagina intera, l'indietro, l'occhio).
- `FluidLabTest` (`engine-foundation`, JVM): accendi, spegni, il riavvio sulla stessa memoria, la scelta uguale al
  valore di serie che non resta scritta, «Al prossimo avvio», «Ripristina tutto», le funzioni scadute e i nomi che non
  ci sono più, i nomi validi. `F8p24DiagnosticsUiTest` (`sample`, Robolectric): l'interruttore col dito e TalkBack
  (ruolo e stato), «Al prossimo avvio», il riavvio con un `FluidLab` nuovo sullo stesso file, «Ripristina tutto» solo
  dopo la conferma, la riga che non c'è senza funzioni, «Riduci movimento».
- F8.92: `F8p92ExperimentsTest` (`engine-foundation`, JVM, 10 casi): di serie spenta, la scelta salvata e riletta al
  riavvio; il kill switch remoto che spegne senza toccare la memoria e il manifest che la riporta com'era; senza rete come il
  giorno dell'uscita; nascosta (anche solo per un'app) e mostrata da remoto; i requisiti (arm64 finto, un account che
  arriva ad app aperta, un controllo che lancia); il kill switch anche «al prossimo avvio»; il flusso (il valore subito e
  solo i cambi); le due lingue; i nomi dei flag. `F8p92LabRemoteTest` (`engine-config`, Robolectric): il Laboratorio che
  segue la cache vera di `EngineRemoteConfig` (refresh riuscito, fallito, il manifest che la riaccende, un avvio nuovo che
  legge la cache). `F8p92ExperimentRowTest` (`engine-ui`, JVM): la conferma solo per accendere, la riga sotto il nome nei
  vari stati e nelle due lingue. `F8p92ExperimentsUiTest` (`sample`, Robolectric, con le catture): TalkBack, la conferma
  («Annulla» e «Accendi»), il kill switch dalla scena, la funzione nascosta e quella senza requisito, la sezione che sparisce,
  il testo al 200%, «Riduci movimento», l'inglese.
- F8.98: `F8p98ExperimentLanguagesUiTest` (`sample`, Robolectric, risorse di prova in `sample/src/debug/res`, con le
  catture): la funzione e la sezione in tedesco e turco (testi, TalkBack, conferma), il requisito mancante e lo spegnimento
  da remoto, una lingua senza risorse (l'inglese dell'app), la sezione senza le parole dell'app, italiano e inglese di
  serie invariati, la lingua cambiata ad app aperta, il maiuscolo turco, la segnalazione con nome e chiave.
  `F8p98ExperimentTextsTest` (`engine-foundation`, JVM), `F8p98FeedbackKeysTest` (`engine-feedback`),
  `F8p98ExperimentKeysDiagnosticsTest` (`engine-diagnostics`).
- **Non coperti**: i crediti (nessun test su `fluidLicensesSection`, ne' sul fatto che la lista sia allineata a `LICENSES/`); il disegno della sezione di aggiornamento su un
  telefono; il vetro dei gruppi.

## Dove guardare

| percorso (da `engine-ui/src/main/kotlin/dev/antigravity/fluidengine/ui/fluid/`) | cosa c'e' dentro |
|---|---|
| `FluidAppearance.kt` | `fluidAppearanceSection`, `FluidAppearance`, `FluidAccentChoice`, `FluidAccentPicker`, `FluidAppearanceStrings`, `FluidAppearanceSwitch` |
| `engine-foundation/…/EngineAppearanceOrigin.kt` | `EngineAppearanceItem`, `EngineAppearanceOrigin` (F8.78) |
| `engine-storage/…/EngineSharedAppearance.kt`, `EngineStore.kt` | `EngineLocalAppearance`, `EngineAppearanceLayer.except` / `origin`; `EngineSettingsStore.updateFromApp` / `followShared` / `appearanceOrigin` (F8.78) |
| `FluidUpdateModel.kt` | `FluidUpdateUiState`, `FluidUpdateRelease`, `FluidUpdateStage`, `FluidUpdateStrings` (+ `english()`), `FluidUpdate`, le traduzioni da foundation |
| `FluidUpdateController.kt` | `FluidUpdateController`, `rememberFluidUpdateController` |
| `FluidUpdateUi.kt` | `fluidUpdateSection`, `FluidUpdatePrompt`, `FluidUpdatePromptSheet`, `FluidUpdateChannelStyle` |
| `FluidLabels.kt` | `FluidLabels`, `FluidSyncStrings`, `LocalFluidLabels` (+ `english()`) |
| `FluidLicenses.kt` | `FluidLicense`, `FluidEngineLicenses`, `fluidLicensesSection`, `FluidLicenseGroup`, `FluidLicenseDetails` |
| `lab/FluidLabPage.kt` | `FluidLabPage`, `FluidLabRow`, `FluidLabLabels`, `FluidLabTags` (F8.24) |
| `engine-foundation/…/lab/FluidLab.kt` | `FluidLab`, `FluidExperiment`, `FluidExperimentApplies`, `FluidLabState`, `FluidLabStore` (F8.24) |
| `engine-foundation/…/AppUpdate.kt` | `AppUpdater`, `AvailableAppUpdate`, `AppUpdateInstallState`, `AppUpdateErrorKind`, `UpdateChannel` |
| `LICENSES/` (radice del repo) | i testi di LibrePods, AndroidLiquidGlass, Inter |
| `sample/…/SettingsTab.kt`, `catalog/RowsAndSheetsDemo.kt`, `catalog/MoreComponentsDemo.kt` | aspetto, crediti e aggiornamento cablati come in un'app vera |
| `../api/impostazioni.md` | tutte le firme di questa scheda |
