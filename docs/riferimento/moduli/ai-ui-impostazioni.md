<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-ui-impostazioni.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-ai-ui: la sezione impostazioni dell'assistente

«Impostazioni → Assistente IA» **gia' fatta**: un'estensione di `LazyListScope` che la pagina di impostazioni dell'app ospita come
ospita `fluidLicensesSection` o `fluidAppearanceSection`. Dentro: l'interruttore (che la prima volta puo' passare dal consenso, o essere
sospeso a distanza), le chiavi con la guida a quattro passi e la verifica, l'ordine dei servizi (frecce e trascinamento), i modelli per
livello con il picker nel vetro, le preferenze (ragionamento, lettura, azioni, riserva automatica, microfono), la nota sulla privacy e le
ultime richieste. La sezione **non conosce ne' un ViewModel ne' un DataStore**: riceve **dati** (`FluidAiSettingsState`), risponde con
**callback** (`FluidAiSettingsActions`), si adatta con **opzioni** (`FluidAiSettingsOptions`) e lascia posto per le voci dell'app negli
**slot** (`FluidAiSettingsSlots`).

Per `AiSettings`, `AiKeyStore`, `AiKeyVerifier`, `ModelCatalogStore`: [ai-provider.md](ai-provider.md) e il catalogo [../api/ai-chiavi-rete-voce.md](../api/ai-chiavi-rete-voce.md). Qui c'e' solo come la UI le legge.
Le parole sono in [ai-ui-stringhe.md](ai-ui-stringhe.md); l'assistente in scena in [ai-ui-overlay.md](ai-ui-overlay.md); il catalogo delle
firme e' [../api/ai-ui.md](../api/ai-ui.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| tutta la pagina «Assistente» in un colpo | `fluidAiSettingsSection(state, actions, ...)` |
| togliere i modelli (l'app sceglie da sola), il trascinamento, la trascrizione… | `FluidAiSettingsOptions(models = false, draggableOrder = false, transcription = false, …)` |
| aggiungere una mia voce (permessi, app collegate, uso) | `FluidAiSettingsSlots(afterKeys / afterModels / afterPreferences / footer)` |
| sospendere l'assistente a distanza con un motivo | `FluidAiSettingsState(locked = FluidAiLock("motivo"))` |
| passare dal consenso la prima volta | `FluidAiSettingsOptions(requireConsent = true)` + `FluidAiSettingsActions(onRequestConsent = …)` |
| la sola scheda di una chiave (p.es. in un onboarding) | `FluidAiKeySetup` |
| il solo elenco ordinabile dei servizi | `FluidProviderOrderList` |
| il solo foglio per scegliere un modello | `FluidModelPickerPortal` |
| la sezione «Assistente» di una pagina Diagnostica | `fluidAiDiagnosticsSection` |
| ancorare un suggerimento della prima volta all'interruttore | `enabledModifier` |
| tenere i cataloghi dei modelli freschi | `FluidAiCatalogueRefresh` |

**Non cosi'**: non reimplementare le righe delle chiavi o dell'ordine per «cambiare un colore»: `FluidAiKeySetup` prende `onSurface` e
`onSurfaceVariant` (per una pagina su un cielo, un onboarding). Non togliere `FluidAiSettingsOptions.privacyNote` per risparmiare una riga:
la nota dice cosa parte verso il servizio; riscrivila nelle stringhe dell'app.

## `fluidAiSettingsSection`

**Firma essenziale.**

```kotlin
fun LazyListScope.fluidAiSettingsSection(
  state: FluidAiSettingsState,
  actions: FluidAiSettingsActions,
  strings: FluidAiSettingsStrings = FluidAiSettingsStrings(),
  options: FluidAiSettingsOptions = FluidAiSettingsOptions(),
  slots: FluidAiSettingsSlots = FluidAiSettingsSlots(),
  glass: Boolean = true,
  keyPrefix: String = "fluid-ai",
  enabledModifier: Modifier = Modifier,
)
```

**Uso** (da `FluidAiUiDemo`; la pagina raccoglie i flussi e li passa come valori).

```kotlin
LazyColumn {
  fluidAiSettingsSection(
    state = FluidAiSettingsState(
      settings = settings, keys = keys, catalogues = catalogues, keyInfo = keyInfo, recent = recent,
      thinkingAuto = null,                 // null: niente chip «Auto»
      failoverEnabled = failover,          // null: niente riga «riserva automatica»
    ),
    actions = FluidAiSettingsActions(
      saveAndVerify = { provider, key -> vm.saveAndVerify(provider, key) },   // salva se key != null, poi AiKeyVerifier.verify
      removeKey = { vm.removeKey(it) },
      setEnabled = { vm.setEnabled(it) },
      setChatOrder = { vm.setChatOrder(it) },
      setModel = { provider, tier, id -> vm.setModel(provider, tier, id) },
      setFailoverEnabled = { vm.setFailover(it) },
    ),
    glass = true,
  )
}
```

(`vm` e' il tuo ViewModel o servizio: dietro ci sono `AiKeyStore`, `AiKeyVerifier` e `AiSettingsStore`, vedi [ai-provider.md](ai-provider.md).)

**Ordine delle sezioni** (e quando compaiono):

1. `slots.beforeKeys`
2. **Interruttore** (sempre). Sottotitolo: il motivo di `locked` se c'e'; altrimenti «serve una chiave verificata» se non ce n'e', «acceso» / «spento»
   secondo `settings.enabled`. L'interruttore e' **acceso davvero** solo se `FluidAiSettingsState.enabled`: l'utente l'ha acceso **e** c'e' una chiave
   verificata **e** nessuno lo ha sospeso; e' **disabilitato** senza chiavi verificate o con `locked`. Con `requireConsent` e consenso mancante
   (`!settings.consentAccepted`) l'accensione chiama `onRequestConsent()` **al posto di** `setEnabled(true)`: l'app apre il suo consenso e poi chiama `setEnabled`.
3. **Chiavi**: una `FluidAiKeySetup` per ogni `ProviderId`. Mistral compare solo con la trascrizione attiva e non abilita la chat. Sotto OpenRouter, se ha una chiave (`present`): i dettagli (crediti, modello, gratuiti di oggi) e la riga
   della politica dei dati (`dataPolicy`).
4. `slots.afterKeys`
5. **Ordine dei servizi**: l'ordine della chat compare con almeno due servizi di chat. Quello vocale richiede `transcription` e più chiavi verificate. La frase sotto il titolo cambia senza
   riserva automatica (vedi sotto).
6. **Modelli** (dalla 4.0, F9.12: «I modelli di Aria», sotto): se `options.models` **e** almeno un servizio verificato; lo **stile** in cima, in
   righe con la spunta (Svelta, Equilibrata, Accurata, e «Su misura» solo quando serve; R6-C2b), poi «Solo modelli gratuiti» e «Mando spesso foto e
   documenti» in un gruppo loro; **cosa usa ogni compito** sul servizio di
   tutti i compiti (con le righe dell'app in `slots.tasks`); «Dietro le quinte» e «Aggiorna il catalogo» in **Avanzate**; «Rifai la scelta guidata».
   I fogli sono dichiarati **sempre** (mai dentro un `let`). Il foglio aperto si salva, e dentro il catalogo di OpenRouter la
   ricerca e i filtri (R5): dopo una rotazione il foglio torna aperto con la ricerca scritta; cosi' anche la scelta guidata a meta'.
   Con la sola chiave Mistral si vedono filtro, dettatura e aggiornamento del catalogo, senza abilitare la chat.
   Il selettore e la fabbrica usano `TranscriptionModels` con `KeyState.billing`. Mostrare lo stato proveniente da
   `AiKeyStore.states`. Se non si passa la fatturazione, il valore è `Unknown`. Il testo distingue gratuito,
   a pagamento, prezzo ignoto, fatturazione da verificare e indisponibilità nelle due lingue. La stima del costo
   di una domanda riguarda solo la chat.
7. `slots.afterModels` (resta anche con `models = false`)
8. **Preferenze**: ragionamento, lettura delle risposte, azioni, riserva automatica, microfono; l'intestazione compare se almeno una e' attiva.
9. `slots.afterPreferences`
10. **Nota sulla privacy**: se `options.privacyNote` e `strings.privacyNote` non e' vuota.
11. **Ultime richieste**: se `options.recentRequests` e `state.recent` non e' vuoto.
12. `slots.footer`

Ogni item ha una chiave `"$keyPrefix-..."`: se la pagina ha due sezioni di questo tipo, cambia `keyPrefix`.

### `FluidAiSettingsState` (tutto come dati)

`settings: AiSettings`, `keys: Map<ProviderId, KeyState>`, `catalogues: Map<ProviderId, ModelCatalogue>`, `keyInfo: Map<ProviderId, OpenRouterKeyInfo>`,
`recent: List<AiRequestLog>`, `thinkingAuto: Boolean?`, `failoverEnabled: Boolean?`, `openRouterQuota: FluidOpenRouterQuota?`, `locked: FluidAiLock?`.
Derivati: `verified` (i servizi con `KeyState.verified`: gli **unici** che possono rispondere) ed `enabled`.

**I `null` sono interruttori di funzione**: `thinkingAuto == null` toglie il chip «Auto» (il ragionamento decide l'utente, non l'assistente); `failoverEnabled == null`
(o `actions.setFailoverEnabled == null`) toglie la riga della riserva automatica; `openRouterQuota == null` toglie la riga dei gratuiti di oggi.

### `FluidAiSettingsActions` (tutte callback)

Obbligatorie: `saveAndVerify`, `removeKey`, `setEnabled`. Il resto ha un default che non fa niente: passa solo quello che l'app ha.
`saveAndVerify: suspend (ProviderId, String?) -> VerifyResult` salva la chiave **se non e' null** e la verifica (un `null` = «verifica quella che c'e'»).
`setThinkingAuto` e `setFailoverEnabled` sono **nullable** apposta: devono essere non-null **insieme** al loro stato per far comparire la riga.
`onVerified(provider, ok)` scatta a verifica riuscita: un'app puo' accendere l'assistente se l'utente non aveva mai scelto.
`applyModelStyle(choice)` e `saveModelStyle(choice)` (4.0, F9.12): lo stile di Aria. La prima si lega a `AiSettingsStore.applyModelStyle(choice, catalogues,
verified)` (scrive i modelli di ogni servizio, il ragionamento e la scelta); la seconda a `AiSettingsStore.setModelStyle(choice)` (solo la scelta: un modello
scelto a mano, il consiglio in chat gia' mostrato).

### `FluidAiSettingsOptions` (cosa si mostra; tutto acceso di serie)

E' l'**unione** delle quattro app che avevano scritto ognuna la sua pagina: ognuna spegne cio' che non ha.

| campo | spegne |
|---|---|
| `requireConsent` (falso di serie!) | acceso: la prima accensione passa da `onRequestConsent` |
| `tiers` | falso: solo il livello chat (un solo modello per servizio) |
| `transcription` | l'ordine e il modello della trascrizione della voce |
| `draggableOrder` | la maniglia per trascinare (restano le frecce) |
| `microphone` | la riga del permesso del microfono |
| `thinking`, `speakReplies`, `actions` | le tre righe delle preferenze |
| `recentRequests`, `dataPolicy`, `privacyNote` | le ultime richieste, la scelta di OpenRouter sull'addestramento, la nota |
| `initiallyExpandFirstKey` | la guida del primo servizio aperta finche' nessuna chiave e' verificata |
| `models` (3.0.4) | tutta la sezione dei modelli: intestazione, livelli, trascrizione, «aggiorna il catalogo» (`slots.afterModels` resta) |
| `styleGuide` (4.0, F9.12) | la riga «Rifai la scelta guidata» in fondo ai modelli |

`requireConsent` e' l'unico che e' `false` di serie: tutti gli altri sono `true`.

### `FluidAiSettingsSlots`

`beforeKeys`, `afterKeys`, `afterModels`, `afterPreferences`, `footer`: ognuno `(LazyListScope.() -> Unit)?`, un blocco di `item` che compare solo se c'e'.
`tasks` (4.0, F9.12) e' diverso: `(@Composable ColumnScope.() -> Unit)?`, righe che vanno **dentro** il gruppo «Cosa usa ogni compito», in coda a quelle
dell'engine; ogni riga comincia con un `FluidListDivider()`. PampAI ci mette «Voce di Aria».
E' dove l'app mette le sue voci (la voce, i permessi, le azioni fidate, le app collegate, l'uso, la cronologia, il tutorial, la diagnostica). Gli item che
aggiungi usano chiavi **tue**: non riusare `"$keyPrefix-…"`.

### `FluidAiLock`

`FluidAiLock(reason)`: un interruttore a distanza ha sospeso l'assistente. L'interruttore resta, **spento e senza risposta**, e il sottotitolo dice il motivo
invece di far sembrare rotta la pagina. Mette `state.enabled` a falso anche se l'utente l'aveva acceso.

### Riserva automatica e `slots`: come cambiano le frasi

L'app che **non ha** l'interruttore della riserva automatica (`failoverEnabled == null` o `setFailoverEnabled == null`) non puo' consigliare di accenderlo (3.0.4):

- sotto «Ordine dei servizi» la frase e' `orderDetailNoFailover` invece di `orderDetail` (`fluidAiOrderDetail`);
- il limite di richieste dell'assistente (`failRateLimited…`) deve usare le varianti `…NoSwitch`: lo dice `FluidAssistantStrings(failoverSwitch = false)`. **Le due
  cose non sono collegate da codice**: la sezione sceglie la sua frase dall'assenza dell'interruttore, ma la frase dell'errore la sceglie `failoverSwitch`, che
  imposti tu in `FluidAssistantStrings` ([ai-ui-stringhe.md](ai-ui-stringhe.md)). Sono due righe da tenere coerenti.

**Trappole.**

- `FluidAiSettingsOptions.requireConsent` vale solo se hai anche `onRequestConsent`: il default non fa niente e l'interruttore **non si accende** (la richiesta
  di accensione e' stata consumata dal consenso).
- E' un'estensione di `LazyListScope`: va chiamata nel blocco di una `LazyColumn`, accanto alle altre sezioni della pagina; non disegna niente da sola.
- Il picker dei modelli e il foglio «Dettagli» richiedono il host dei modali alla radice: senza **non si aprono e non danno errore**.
- `glass = true` (di serie) presume una pagina con un canvas ambientale, come ogni vetro dell'engine; su una pagina senza passa `glass = false`.
- Le ultime richieste sono **solo in memoria** (spariscono con l'app): se la tua `AiDiagnosticsLog` e' vuota, la sezione non c'e'.

**Versione.** Dalla 3.0.0. 3.0.4: `FluidAiSettingsOptions(models)`, `enabledModifier`, `orderDetailNoFailover`, `keyPlaceholderKeep` corto («Incolla per
sostituirla»: quello di prima andava a capo nel campo stretto accanto a «Verifica»; **cambia a vista**, e un test lo tiene sotto i 28 caratteri).

## Le chiavi: `FluidAiKeySetup` e `FluidKeyShape`

**Cos'e'.** La scheda di una chiave: stato, guida a quattro passi con il tasto che apre la console, campo, «Verifica» con l'esito inline, «Rimuovi».

```kotlin
FluidAiKeySetup(provider = ProviderId.GROQ, state = keyState, saveAndVerify = actions.saveAndVerify, onRemove = actions.removeKey, onVerified = { /* accendi se mai scelto */ })
```

**Comportamento.**

- Il campo e' `FluidTextField(secret = true)`: una chiave e' una password, non si mostra e la tastiera non la impara; l'occhio la mostra. **La chiave salvata non si
  ri-mostra mai**: campo vuoto = «lascia quella salvata»; il segnaposto lo dice (`keyPlaceholderKeep`). «Verifica» compare se c'e' testo **o** una chiave salvata;
  «Rimuovi» solo con una chiave salvata e il campo vuoto.
- **Il segnaposto del campo** (R39 · P-86, onboarding P-37): con una chiave gia' salvata e' `keyPlaceholderKeep`; altrimenti
  `keyPlaceholderNew` con l'inizio della chiave della guida («Incolla la chiave gsk_…»). Un servizio **senza un inizio noto**
  (Mistral: la guida porta solo «…», o niente) non ha niente da mettere nel posto dell'inizio: la frase si dice senza e i puntini
  si attaccano alla parola prima, senza lo spazio che c'era per l'inizio («Incolla la chiave…», «Paste the key…»; prima
  «Incolla la chiave …»). Vale anche per la guida di un'app tradotta con «…», «...» o niente. I dati della guida non cambiano.
  Prova: `R39P86OnboardingTest`.
- **Le schede in un onboarding** (R39 · P-86). Quattro schede (con Mistral) in una colonna che scorre, su un telefono medio (411 × 914 dp),
  si raggiungono fino in fondo e l'ultimo tasto della scheda sta sopra la barra dei gesti, se la colonna rispetta le barre di sistema
  (`systemBarsPadding()`, o `FluidScreen`, che lo fa da se'). **Il tasto «Continua» in fondo alla pagina non e' del motore**: lo posa
  l'app, e deve stare sopra la barra di navigazione con `navigationBarsPadding()` (o con `WindowInsets.navigationBars` nel padding del
  suo contenitore), non a un'altezza fissa dal bordo. `FluidWelcomeContent` (il benvenuto del motore) tiene il tasto a 24 dp dal fondo e
  non legge gli inset: dentro un foglio va bene, perche' il foglio e' gia' scostato dalla barra; a tutto schermo lo scostamento e' di chi
  lo contiene.
- Ogni carattere digitato passa da `FluidKeyShape.clean`: toglie spazi e a capo (in testa, in coda e **dentro**: una copia dal terminale a capo li porta), virgolette,
  `Authorization:` e `Bearer `. La chiave non ha mai spazi.
- **Avviso prima del giro di rete**: la chiave di un altro servizio incollata nel campo sbagliato e' l'errore piu' comune, e «il servizio l'ha rifiutata» non dice perche'.
  `FluidKeyShape.check(provider, raw)` ritorna `FluidKeyCheck`: `Empty`, `Looks`, `WrongProvider(actual)`, `UnexpectedShape(expectedPrefix)`, `TooShort` (sotto
  `MinLength` = 20). `isWarning` e' vero per tutti tranne `Empty` e `Looks`. **Non e' una validazione**: un prefisso che cambia domani non deve impedire a nessuno di
  incollare una chiave buona. Prefissi: Groq `gsk_`, Gemini `AIza`, OpenRouter `sk-or-`. Mistral non ha un prefisso fisso, quindi non entra nel riconoscimento automatico. L'avviso sta sotto il campo **finche' non c'e' un esito vero**; dopo parla il servizio.
- L'esito: `VerifyResult.Ok` -> «Chiave valida: N modelli di chat, M di trascrizione» (+ il modello scelto, gratuito o no) e aptica `Confirm`; `Invalid` ->
  «rifiutata» in rosso, `Error`; `Failed` -> `keyFailed` col messaggio. **Tutto dentro un solo try**: qui si tocca il Keystore, il disco e la rete, e un errore qualsiasi deve
  dire cos'e' andato storto, non far cadere l'app (la cancellazione della coroutine passa).
- La guida e' `strings.guide(provider)` (un servizio senza guida in una traduzione **ricade sull'italiano**, non sul vuoto). `strings.keyDisclosure(provider)` e' la
  spiegazione di cosa parte verso il servizio e cosa resta sul telefono: **la scrive l'app** (dice cosa, e' dominio), `null` non mostra niente. La garanzia sulla chiave si
  leggeva come «non esce niente», e non e' vero.

## Ordine dei servizi: `FluidProviderOrderList` e `FluidProviderOrder`

Frecce su/giu' **e** trascinamento (pressione lunga, come una griglia di home). Le frecce restano perche' sono l'unica strada per chi non puo' trascinare (tastiera, TalkBack);
il trascinamento perche' e' quella che la mano si aspetta. `draggable = false` toglie la maniglia.

- **Solo i servizi con chiave verificata compaiono**; gli altri restano **in coda all'ordine salvato** e ci tornano quando avranno una chiave: spostare uno sopra l'altro non
  deve far dimenticare dove stava quello che oggi non ha la chiave. `FluidProviderOrder.move(order, available, from, to)` ritorna l'ordine **intero** (visibili nel nuovo
  ordine, poi i nascosti nell'ordine in cui erano); un indice fuori dalla lista visibile o uno spostamento su se stesso ritorna l'ordine com'era.
- `FluidProviderOrder.dragTarget(index, offsetPx, rowHeightPx, count)`: una riga e' «passata» quando il dito ne ha attraversata **una intera**, non a meta'; resta dentro la
  lista. L'altezza di una riga e' stimata a 64 dp.
- Una vibrazione per momento: `GestureStart` quando la riga si prende, un `Tick` a ogni posto che passa, `GestureEnd` quando si lascia. Dopo ogni scambio lo stato di trascinamento
  si azzera.
- Il primo e' «Primo a rispondere», gli altri «Riserva, se il precedente e' al limite o non risponde».

## I modelli di Aria: lo stile, i compiti, la scelta guidata (4.0, F9.12)

Le scelte di Alessio del 29/11 (`artifacts/liquid-glass/sessioni/f9-12/proposta.md`, strada B): la persona sceglie **uno stile** con parole sue,
lo stile decide i modelli di **tutti i compiti** di un servizio, e c'e' una **scelta guidata** la prima volta. Al posto della tabella «servizio ×
livello» di prima (15 righe con tre chiavi, coi codici dei modelli).

| cosa | dove |
|---|---|
| gli stili e le loro regole (pure) | `AiModelStyle`, `AiModelStyleChoice`, `AiModelStyles.plan/current/recommended` in `engine-ai` (`keys/AiModelStyle.kt`) |
| applicare uno stile e salvare la scelta | `AiSettingsStore.applyModelStyle(choice, catalogues, providers)`, `setModelStyle(choice)`, `AiSettings.modelStyle` |
| la parte dei modelli della sezione | `fluidAiSettingsSection(...)` (privata: `FluidAiModelStyleSection`, `FluidAiModelStyle.kt`) |
| la scelta guidata (pagina della prima volta o foglio) | `FluidAiStyleGuide(provider, catalogue, initial, onDone, onManual, …)` |
| nomi umani, cosa sa fare, costi e quote a parole | `FluidModelWords.name/humanize/traits/cost/quota/style` |
| il servizio di tutti i compiti | `fluidAiPrimaryService(state)`: il primo verificato dell'ordine della chat |
| il consiglio in chat, una volta | `FluidModelTip.shouldShow`, `FluidModelTipCard` (`chat/FluidModelTipCard.kt`, scheda **ai-ui-chat**) |
| il chip del modello col nome umano | `FluidComposerChip(label = FluidModelWords.name(provider, model, catalogue))` |

**Gli stili.**
- **Svelta** (`FAST`): un modello piccolo e veloce per conversare (Groq `gpt-oss-20b`, Gemini l'ultimo Flash-Lite, OpenRouter
  `AiModelStyles.OPENROUTER_FAST`), quello di serie per le domande difficili, ragionamento basso.
- **Equilibrata** (`BALANCED`): i modelli di serie, **gli stessi della verifica della chiave** (`AiKeyVerifier.reconcile`): chi non ha mai scelto e' qui.
  Ragionamento medio.
- **Accurata** (`ACCURATE`): il piu' capace del servizio per tutto (Groq `AiModelStyles.GROQ_ACCURATE`, Gemini l'ultimo Pro, OpenRouter il primo di
  `OPENROUTER_DEEP_PREFERRED`), ragionamento alto.
- **«Solo modelli gratuiti»** (`freeOnly`, acceso di serie): su OpenRouter solo i `:free` e il router dei gratuiti, **anche nella richiesta** (R6-C2: la
  chat, il profondo, il router e le riserve salvate prima; senza un gratuito la domanda finisce come al tetto del giorno, mai a pagamento; vedi
  [ai-chiavi-rete-voce.md](ai-chiavi-rete-voce.md)). Per la chat Groq e Gemini non cambiano. Per [trascrizioni e foto](ai-provider.md) conta anche lo stato della chiave. **«Mando spesso foto e documenti»** (`mediaOften`): il modello delle domande difficili deve vedere le immagini.
- **«Su misura»**: `AiModelStyles.current` torna `null` quando chat e domande difficili del servizio non sono il piano di nessuno stile (un modello scelto a
  mano). La sua riga compare solo in quel caso, scelta e senza tocco: si esce toccando uno stile.

**Lo stile in righe con la spunta** (R6-C2b, scelta di Alessio del 30/11 sulla review R6 W2 Opus 3). Nelle impostazioni lo stile sono le stesse righe
della scelta guidata (`FluidStyleRow`: icona, nome, frase, «Consigliata» su Equilibrata, la spunta nel suo posto fisso), come una preferenza nelle
Impostazioni di iOS (la regola dei segmentati in [`../regole.md`](../regole.md)). Prima era un `FluidSegmentedControl` a quattro voci lunghe in una card:
a 360 dp «Equilibrata» prendeva i puntini. I due interruttori stanno in un gruppo loro, sotto.

**In «Su misura» gli interruttori tengono i modelli scelti a mano** (R6-C2b, scelta di Alessio del 30/11 sulla review R6 W2 Opus 4). Con uno stile
scelto un interruttore riapplica lo stile, come prima (`applyModelStyle`). In «Su misura» invece la sezione chiede
`AiModelStyles.customFixes(provider, catalogue, settings, choice)` per ogni servizio verificato: cambia (`setModel`) solo i compiti che non rispettano
piu' la scelta, cioe' un modello a pagamento con «Solo modelli gratuiti» (su OpenRouter) o, con «Mando spesso foto e documenti», le domande difficili
che non vedono le foto. Ognuno prende il modello del piano dello stile che rispetta la scelta. Poi salva la scelta (`saveModelStyle`) e lo dice con
una frase breve sotto il gruppo (`FluidModelWords.customNote`: «Tengo i modelli che hai scelto. «Conversare» era a pagamento: ora usa Gratuiti a
rotazione.»), che TalkBack legge quando cambia. Il ragionamento non cambia. Prima un interruttore riapplicava lo stile e la scelta a mano spariva
in silenzio. Prove: `R6c2bStyleRowsUiTest` (`engine-ai-ui`), `R6c2bCustomFixesTest` (`engine-ai`), `F9p12ModelsUiTest.suMisuraInterruttore`.

**I compiti** (domande 2 e 3 di Alessio): **un servizio per tutti i compiti** (`fluidAiPrimaryService`); «Conversare» e' la chat, «Domande difficili, foto e
documenti» il profondo (un compito solo), «Dettatura» la trascrizione (del primo verificato dell'ordine della voce), le righe dell'app in `slots.tasks`.
**Dietro le quinte** (il router, i riassunti) sta in «Avanzate» su **Automatico** (`AiModelStyles.routerIsAutomatic`). Ogni riga apre un **foglio dal basso**:
tre consigliati (`AiModelStyles.recommended`, con le etichette di `FluidModelWords.traits` e il costo), poi «Tutti i modelli» (gli elenchi di sempre,
`FluidOpenRouterList`, `FluidSimpleModelList`). Un modello scelto a mano segna la scelta (`saveModelStyle(choice.copy(chosenAtMillis = …))`).

Per Gemini il foglio mostra la destinazione di «Automatico» calcolata da
`AiModelStyles.automaticRouter` con la chat corrente. Un ripiego salvato dal motore conserva
la spunta automatica. «Scelto da te» richiede una scelta manuale registrata, anche se coincide
con il ripiego. Per un ID storico di origine sconosciuta compare solo il nome del modello.
Chi implementa `FluidAiSettingsActions.setModel` deve gestire `(GEMINI, ROUTER, "")` come
ritorno ad «Automatico». Basta inoltrare i tre valori a `AiSettingsStore.setModel`, che elimina
la preferenza e la sua provenienza. Non usare la stringa vuota come ID per l'invio.
Un adattatore in memoria, come quello della galleria F9.12, usa
`settings.copy(classifierModels = settings.classifierModels - ProviderId.GEMINI)` per il reset.
Senza voce salvata il router torna automatico, anche ripetendo l'operazione. Passando a `copy`
una mappa nuova con un ID salvato si ottiene invece un'origine sconosciuta. La UI mostra il
nome del modello senza attribuirne la scelta. Per conservare la provenienza di una scelta esplicita
fra le letture usare il setter del deposito. `R38P8RouterOriginUiTest` e `R38P8SampleRouterTest`
verificano i due percorsi in italiano e inglese.

**I fogli dei modelli** (R6-C2, review R6 W2 Opus 1): il servizio, i compiti e la scelta guidata stanno in `FluidSheetScaffold`, coi margini dei fogli
(20 dp), lo spazio della barra di sistema (gesti o tre tasti) e il corpo che scorre; la spunta delle righe ha un posto fisso (`FluidCheckSlot`), cosi'
le etichette stanno in colonna. In «Tutti i modelli» il corpo non scorre: la lista prende l'altezza che resta nel foglio (`FluidOpenRouterList(fillHeight
= true)` col `weight` della colonna), e gli ultimi modelli si raggiungono scorrendo lei. Prima i gruppi andavano da bordo a bordo, «Continua» finiva
sotto la barra e «Scelgo io i modelli» sotto il fondo del foglio (alto al piu' 640 dp, senza scorrimento). Prove: `R6c2ModelSheetsUiTest`, a 412 × 915 dp
coi tre tasti e col testo al 130%: ogni tasto si guarda **intero e sopra la barra** prima di toccarlo.

**I costi a parole** (domanda 6): «Gratis · oggi 12 di 1000» dove il servizio dice la quota (i gratuiti di OpenRouter da `openRouterQuota`, Groq dalle
intestazioni dell'ultima richiesta a quel modello in `recent`); «Circa 0,3 centesimi a domanda» per un modello a pagamento (una domanda tipica di Aria:
`FluidModelWords.TYPICAL_INPUT_TOKENS` + `TYPICAL_OUTPUT_TOKENS`); se no «Gratis, con un tetto al giorno».

**La scelta guidata** (`FluidAiStyleGuide`): tre stili con «Consigliata» su Equilibrata, i due interruttori, «Continua» o «Scelgo io i modelli»; poi il
riepilogo dei compiti, «Va bene» o «Cambia qualcosa». Non salva niente: `onDone` riceve la scelta con `chosenAtMillis`, e l'app chiama `applyModelStyle`.
La prima volta va **dopo la chiave e il consenso**, come pagina della prima volta (`showTitle = false` se la pagina ha gia' il titolo); nelle impostazioni la
apre «Rifai la scelta guidata» in un foglio. **In un foglio dal basso si passa `inSheet = true`** (R6-C2): la scelta si dispone con `FluidSheetScaffold`, i
due tasti fermi in fondo e interi anche col testo al 130%; il foglio del portale consegna il pannello e basta. I due interruttori sono nello stesso ordine
delle impostazioni: prima «Solo modelli gratuiti», poi «Mando spesso foto e documenti».

**Il foglio «Per la dettatura» (R38 · P-73).** In testa, se i servizi verificati che trascrivono sono piu' d'uno, la
scelta del servizio («Servizio della dettatura»: un catalogo con modelli di trascrizione, o non ancora letto; quello in uso
c'e' sempre), come il foglio «Servizio» per la chat: toccarne uno lo mette in testa a `sttOrder`
(`FluidAiSettingsActions.setSttOrder`). **Un servizio che col filtro di adesso non diventerebbe quello in uso resta in lista,
spento** (dopo il riesame, D3): con «Solo modelli gratuiti» acceso, che e' di serie, un servizio senza un modello gratuito
certo non vince su uno che ce l'ha, e toccarlo cambiava `sttOrder` lasciando la spunta dov'era. La riga spenta dice il perche'
al posto del modello («Nessun modello gratuito per la dettatura», o «Nessun modello gratuito certo: verifica la
fatturazione della chiave» quando la chiave non dice se e' gratuita; «Nessun modello di trascrizione disponibile» quando
il catalogo di quel servizio aspetta il rinfresco, perche' intanto nessun modello e' disponibile), e' letta da TalkBack come un nodo solo «disattivato» e
non scrive `sttOrder`. Quello in uso si sceglie sempre. Il foglio «Servizio» della chat non ha questo caso: ogni servizio
verificato della chat diventa quello in uso, e lo stile si riapplica. Senza modelli il foglio non resta con la sola intestazione: dice perche' e cosa
fare (aggiornare il catalogo, scegliere un altro servizio, o spegnere «Solo modelli gratuiti» se e' lui a nasconderli) e ha
«Aggiorna il catalogo», che chiama `refreshCatalogue` dell'app: senza rete, o se l'app non lo collega, il foglio resta com'e'. Le parole stanno nelle risorse `stt.xml` (italiano e inglese), come quelle di
P-37, e seguono `LocalFluidLanguage`. Il costo dei modelli di trascrizione resta a parole: `FluidModelWords.cost` da' «—»
per un modello `STT` e non lo stima per milione di token, perche' l'unita' di OpenRouter non e' certa
([ai-provider.md](ai-provider.md), P-73). Prove: `P73DictationSheetUiTest`, `P73VoiceServicesTest`, `P73VoiceChoiceTest`.

R38 · Nel foglio delle impostazioni la dettatura viene risolta di nuovo con la scelta provvisoria prima della
conferma. Cambiare il filtro può cambiare anche il servizio, il modello e il prezzo della voce. Se manca la
dichiarazione della chiave il riepilogo chiede di controllarla. Le risorse della riga seguono `LocalFluidLanguage`
anche se il contesto Android è in un'altra lingua. Alla sezione di lista passare
`strings = FluidAiSettingsStrings.of(fluidLanguage())` dalla composizione. Nella guida autonoma il parametro
`dictation` è una frase fissa. Si omette se cambia il filtro, perché mancano le chiavi e i cataloghi degli altri servizi.

**Non cosi'**: non mostrare i codici dei modelli nelle righe (stanno nel catalogo completo); non aprire la scelta guidata con un pop-up all'avvio (la prima
volta e' un passo del percorso, poi c'e' il consiglio in chat, una volta).

## I modelli: `FluidModelPickerPortal` e `FluidModelPicker`

**Cos'e'.** Il picker **nel vetro dell'engine** (`FluidGlassModalPortal`, un foglio). Per Groq e Gemini un elenco col preferito in testa (`FluidSimpleModelList`: un tocco sceglie e
chiude); per OpenRouter (`FluidOpenRouterList`) ricerca, filtri, sezioni **Consigliati / Gratuiti / Tutti** e fino a **due riserve** per la chat, che OpenRouter prova da solo se il
primario fallisce. Qui c'e' solo il disegno: le regole sono di `FluidModelPicker` (pure, provate).

```kotlin
var request by remember { mutableStateOf<FluidModelPickRequest?>(null) }
val resolved = catalogues.mapValues { (id, catalog) ->
  val billing = keys[id]?.billing ?: AiKeyBilling.Unknown
  catalog.copy(stt = TranscriptionModels.selectable(id, settings, billing, catalog))
}
FluidModelPickerPortal(
  request = request, catalogues = resolved,
  selectedModel = { r ->
    if (r.stt) {
      val billing = keys[r.provider]?.billing ?: AiKeyBilling.Unknown
      TranscriptionModels.select(r.provider, settings, billing, catalogues[r.provider])
    } else r.tier?.let { settings.model(r.provider, it) }
  },
  fallbacks = settings.openRouterFallbacks,
  onSelect = { r, id -> /* salva */ }, onFallbacks = { /* salva */ },
  onDismiss = { request = null },
)
```

Il portale generico usa gli elenchi passati dall'app. Prendere `keys` da `AiKeyStore.states` e limitare i
servizi alle chiavi verificate. Per mostrare il servizio effettivo prendere il primo di
`factory.ordered(ProviderFactory.Kind.STT)`, che a filtro attivo dà precedenza ai gratuiti confermati.
`TranscriptionModels.select` può restituire un modello in attesa di dichiarazione. In questo caso controllare
`TranscriptionModels.cost` e mostrare la domanda di fatturazione prima della spesa. Per le righe selezionabili
passare la lista filtrata come nell'esempio. La sezione `fluidAiSettingsSection` effettua già questa risoluzione.

**Comportamento.**

- **Dichiaralo sempre**, mai dentro un `let`: smontarlo alla chiusura toglie l'animazione di uscita (le lambda composable sono contenitori mutabili: alla chiusura le catture sono gia' `null`).
  `request = null` lo chiude.
- Catalogo vuoto: «Nessun modello nel catalogo: verifica la chiave per scaricarlo.»
- La scelta **chiude** il foglio per Groq e Gemini (`onSelect` poi `onDismiss`); per OpenRouter **no**: si resta nella lista per aggiungere le riserve, e si chiude con un gesto.
- OpenRouter: i filtri sono **Strumenti** (acceso, **non si toglie**: un modello senza tool non serve a un assistente), Ragiona, Gratuiti, Vede; ricerca per id **o** nome senza badare
  alle maiuscole. Le sezioni vuote non si mostrano; un modello puo' stare in piu' sezioni (un consigliato gratuito sta in due) ed e' voluto. Tetti: Consigliati 24, Gratuiti 24, Tutti 200.
- Le riserve (`MaxFallbacks` = 2) solo per il livello **chat** (router e profondo di OpenRouter usano la stessa lista, senza i tasti «Riserva»): si **tolgono sempre**, si mettono finche' c'e' posto, il primario non puo' essere riserva di se stesso
  (`afterChoosingPrimary` le toglie). A due riserve compare «Hai gia' due riserve: togline una per sceglierne un'altra». Il tasto «Riserva» **cede allo scorrimento**
  (`FluidPressGrip.YieldsToScroll`): su ogni riga di una lista fino a 200 modelli il dito che scende deve poter scorrere.
- Ogni riga: nome, id, `contextLabel` (1_000_000 -> «1M», 128_000 -> «128k»), prezzo se esiste, «gratuito», «ragiona», «vede», «legge PDF».
- **Le liste sono pigre** (R4): ogni modello è un elemento della lista (`fluidGroupedItems`, coi pezzi del gruppo), in
  `FluidOpenRouterList` come in `FluidSimpleModelList`; nel primo fotogramma del foglio si compongono le righe in vista, non
  le 200 della sezione «Tutti» coi loro «Riserva», e una lettera nella ricerca ricompone quelle. Fra le righe nessuno
  spazio (`LocalFluidItemSpacing` a zero dentro la lista del foglio). L'aspetto è quello di prima salvo il filo, che lo
  disegna la riga sopra senza occupare spazio: ogni riga è mezzo dp più bassa.
- Una riga delle impostazioni mostra `ModelCatalogue?.fluidSummary(id, strings)`: il nome dal catalogo se c'e' (con «gratuito»), l'id altrimenti, `modelAsChat` se `id` e' `null`.
  Il livello profondo **uguale alla chat** lo dice (`modelSameAsChat`): non c'e' nessun passaggio da fare e il tool `modello_avanzato` non viene nemmeno offerto al modello.

**Trappole.**

- `FluidModelText.priceLabel` scrive «0 $» e «<0,01 $» con **virgola italiana e simbolo fisso**: la `locale` regola solo i numeri sopra il centesimo; la stringa inglese del catalogo non
  li cambia.
- Il picker passa dal host dei modali: senza, esce in silenzio.

## OpenRouter e le sue righe

- `FluidOpenRouterKeyDetails(settings, catalogue, info, quota, strings)`: due-tre righe sotto la scheda: crediti (rimanenti, o «illimitati») e l'uso di oggi, account
  gratuito o con crediti; il modello scelto e se e' gratuito; i **gratuiti di oggi contro il tetto** (solo se il modello scelto e' gratuito e `quota != null`). Senza `keyInfo` dice di
  verificare la chiave. Un modello **non ancora nel catalogo si presume gratuito**: e' la scelta che l'engine fa da solo, e dire «a pagamento» senza saperlo spaventerebbe per niente.
  Le righe sono `fluidOpenRouterLines(...)` (pura).
- `FluidOpenRouterQuota(used, cap)`: il tetto e' `FREE_ACCOUNT_CAP` 50 per un account senza crediti, `PAID_ACCOUNT_CAP` 1000 con; `capFor(isFreeTier)`.
- `FluidOpenRouterDataPolicyRow(policy, onPolicy)`: «come sul mio account» (di serie) o «non usarli». La politica sui dati e' dell'**account**, non dell'app: chiedere `deny` a ogni richiesta
  non rende niente piu' sicuro (sovrascrive con la piu' stretta la scelta gia' fatta su openrouter.ai) e sui modelli i cui endpoint gratuiti registrano i prompt non ne lascia nessuno
  disponibile («No endpoints found matching your data policy»). Per questo la frase dice cosa costa.
- `FluidChoiceRowWithChips(title, subtitle, chips)`: una riga la cui impostazione e' una scelta fra chip. I chip **non** stanno nel `badge`: quello slot prende la larghezza che gli serve
  e lascia al testo quella che avanza, e con tre-quattro voci il titolo finiva spezzato una lettera per riga. Vanno sotto, a tutta larghezza, e scorrono in orizzontale.

## Ultime richieste e diagnostica

- `FluidRecentRequestRow(log, strings)`: la domanda (80 caratteri) in una riga con l'ora; sotto, `fluidRequestDetails(log, strings)` (pura): **chi ha risposto in ordine, con il cambio di servizio**
  («Gemini gemini-2.5-flash -> OpenRouter minimax-m2.5» dice anche il passaggio, che la mappa per livello nasconde), quanti passi e quanto ci ha messo, e — se ci sono — i gruppi, gli
  strumenti coi tempi (un ✕ se falliti), i token e il costo, l'attesa, l'errore.
- `fluidAiDiagnosticsSection(settings, keys, enabled, rateLimits, requests, strings, glass, keyPrefix)`: la sezione «Assistente» di una pagina Diagnostica: stato, catena dei servizi con i
  modelli, le **quote residue lette dagli header** (`fluidQuotaParts`: token e richieste che restano), le ultime richieste. **Dati, non flussi**: l'app legge `AiDiagnosticsLog.entries`,
  `rateLimits` e `AiKeyStore.states` e passa i valori.
- `FluidAiCatalogueRefresh(verified, refresh)`: un `LaunchedEffect` che la pagina chiama **una volta**: i cataloghi si leggono dal disco all'apertura e si rinfrescano se vecchi di un giorno
  (`AiKeyVerifier.refreshIfStale`). Sta qui perche' le quattro app lo avevano scritto identico (tre lo dimenticavano, e la lista dei modelli restava quella dell'ultima verifica).

## Il permesso del microfono nelle preferenze

La riga «Microfono» legge il permesso e, se negato, mostra «Consenti». Il **primo** tocco lancia la richiesta di sistema; se e' negata per sempre, il **secondo** apre le impostazioni di sistema
dell'app (la richiesta non mostra piu' niente). Si rilegge a ogni risposta.

## I marchi dell'app: `FluidAiBrands` (4.0, P-72, richiesta di PampAI)

L'engine non porta loghi: sono di chi li possiede e cambiano. Offre **un posto solo** per i marchi dell'app, `FluidAiBrands`,
con due funzioni: `service: (ProviderId) -> (@Composable () -> Unit)?` e `model: (ProviderId, String) -> (@Composable () -> Unit)?`.
Ognuna dice il composable dell'icona, o null per «nessun marchio»: quella riga resta com'era. Di serie (`FluidAiBrands.None`)
nessuna riga cambia, al pixel.

| dove | cosa | come |
|---|---|---|
| le chiavi (`FluidAiKeySetup`) | il servizio | a inizio riga, prima del nome |
| l'ordine dei servizi (`FluidProviderOrderList`) | il servizio | a inizio riga, dopo la maniglia (che resta nella sua piastrella) |
| «Cosa usa ogni compito» | il modello in uso (conversare, domande difficili, dettatura) e il servizio | in coda alla riga, 24 dp, prima della freccia: la riga resta del compito |
| il foglio «Servizio» | il servizio | a inizio riga |
| «Consigliati per te», «Tutti i modelli», `FluidOpenRouterList`, `FluidSimpleModelList`, `FluidModelPickerPortal` | il modello | a inizio riga; la spunta della scelta passa in coda |

Il marchio sta in una piastrella delle righe Fluid: **32 dp** (`FluidToneTileSize`) a inizio riga, **24 dp** in coda, angolo
continuo da `FluidRadius.Small`, 16 dp dal testo; non cresce col testo grande, come le icone delle righe. Il composable la riempie
(`Image(painter, null, Modifier.fillMaxSize())`). **TalkBack**: dove l'engine mette il marchio il nome è già scritto, quindi è
decorativo e il suo albero si toglie (`clearAndSetSemantics`): una descrizione data dall'app nel suo `Image` non si legge due volte.
Gli id dei modelli sono quelli del catalogo (`models/gemini-…` compreso), non quelli mostrati.

```kotlin
// Nel composable della pagina, dentro remember: un'istanza sola finche' la pagina vive.
val brands = remember {
  FluidAiBrands(
    service = { provider -> logoServizio(provider)?.let { res -> { Image(painterResource(res), null, Modifier.fillMaxSize()) } } },
    model = { _, model -> logoModello(model)?.let { res -> { Image(painterResource(res), null, Modifier.fillMaxSize()) } } },
  )
}
LazyColumn { fluidAiSettingsSection(state, actions, brands = brands) }
```

**Crealo con `remember`** (riesame, N1). `FluidAiBrands` non ha `equals`, come `FluidAiSettingsActions` e
`FluidAiSettingsSlots`: scritto direttamente nella chiamata e' un oggetto nuovo a ogni ricomposizione della pagina, e ogni
riga che lo riceve si ricompone e richiama le due funzioni anche se niente e' cambiato. Misurato su `FluidProviderOrderList`
con due servizi: 10 chiamate a `service` in 5 ricomposizioni del genitore scritto in linea, 0 con `remember`.

Un solo parametro `brands` in coda a `fluidAiSettingsSection`, `FluidAiKeySetup`, `FluidProviderOrderList`, `FluidOpenRouterList`
(con `provider`, di serie OpenRouter), `FluidSimpleModelList` (con `provider`: senza, cioè null di serie, `brands` non mostra nessun marchio, perche' la funzione
del modello vuole il servizio) e `FluidModelPickerPortal`;
le firme di prima restano nel bytecode, nascoste. **Non coperti**: la scelta guidata pubblica (`FluidAiStyleGuide`), le righe dello
stile e «Dietro le quinte». Prove: `P72BrandSlotsUiTest`.

## Cosa e' verificato dai test

`FluidAiSettingsLogicTest` (30 test, JVM): ordine dei provider (solo i verificati si vedono, `move` ritorna l'ordine intero, un nascosto non si perde, mosse impossibili lasciano com'era,
il trascinamento passa una riga a una intera), forma delle chiavi (prefissi, pulizia, chiave di un altro servizio, troppo corta avverte ma non vieta, gli avvisi sono frasi vere), le tre guide
sono complete e una guida mancante ricade sull'italiano, i filtri di OpenRouter (senza strumenti mai proposti, ricerca per id e nome, i filtri si sommano, sezioni, tetti, le due riserve),
contesto e prezzo, i crediti/modello/gratuiti di oggi, `FluidAiSettingsState.enabled`, `fluidRequestDetails` (catena, ritorno alla forma vecchia, gruppi/strumenti/token/attesa/errore),
le quote, **ogni stringa delle impostazioni con un segnaposto lo ha davvero**. `FluidEnglishStringsTest`: `fluidAiShowsModels`, `fluidAiOrderDetail`, il segnaposto corto della chiave salvata,
le guide inglesi. **Non verificato** dai test JVM: il disegno delle schede, il foglio nel vetro, il trascinamento sotto il dito, il permesso reale, la rete.

## Dove guardare

| file (`.../aiui/settings/`) | cosa c'e' |
|---|---|
| `FluidAiSettingsSection.kt` | `fluidAiSettingsSection`, `FluidAiSettingsState/Actions/Options/Slots`, `FluidAiLock`, `FluidAiCatalogueRefresh`, preferenze e modelli (privati) |
| `FluidAiSettingsLogic.kt` | `FluidProviderOrder`, `FluidKeyShape`, `FluidKeyCheck`, `FluidModelPicker`, `FluidModelFilter`, `FluidModelSection`, `FluidModelText`, `FluidOpenRouterQuota` (tutto puro) |
| `FluidAiKeySetup.kt` | la scheda di una chiave, `keyHint` |
| `FluidModelPicker.kt` | portale, elenco semplice, elenco OpenRouter, `fluidSummary` |
| `FluidProviderOrderList.kt` | l'elenco ordinabile |
| `FluidAiDetails.kt` | dettagli e politica OpenRouter, ultime richieste, diagnostica, `FluidChoiceRowWithChips` |

## Novita 3.0.7: sezioni selezionabili

`fluidAiSettingsSection(parts = ...)` permette di rendere solo i gruppi scelti tramite
`FluidAiSettingsPart`. Senza filtro rimangono tutti i gruppi e gli slot nel loro ordine storico.
Usare prefissi chiave distinti quando si divide la sezione nella stessa lista.
