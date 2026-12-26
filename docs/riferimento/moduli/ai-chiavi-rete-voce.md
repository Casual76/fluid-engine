<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/ai-chiavi-rete-voce.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# AI: chiavi, impostazioni, rete e voce

Tre pezzi di `engine-ai` che stanno **sotto** i provider e **accanto** all'orchestratore: `keys/` (le chiavi dell'utente cifrate col Keystore, le impostazioni dell'assistente, la verifica di una chiave e il catalogo dei modelli su disco),
`net/` (il client HTTP con lo streaming SSE, la traduzione di ogni guasto in un `AiError`, gli helper JSON) e `speech/` (la cattura del microfono con rilevamento del silenzio e la trascrizione con failover).
Chi legge l'orchestratore ([ai-orchestrator.md](ai-orchestrator.md)) e i provider ([ai-provider.md](ai-provider.md)) trova qui da dove arrivano le chiavi, perche' un errore ha il tipo che ha, e come una frase parlata diventa una domanda.
Firme complete: [`../api/ai-chiavi-rete-voce.md`](../api/ai-chiavi-rete-voce.md). Guida generale: [`../ai.md`](../ai.md). La UI delle chiavi e delle impostazioni e' in [ai-ui.md](ai-ui.md).

Modello mentale in due frasi. **Una chiave e' un segreto che non esce mai da un `Flow`**: si salva cifrata, si legge nel momento in cui serve (`AiKeyStore.key`), e prima di valere deve essere *verificata* con una chiamata vera. **Un errore e' un tipo, non un messaggio**:
`AiErrorMapper` riduce ogni risposta dei provider ai pochi `AiError` su cui l'orchestratore decide qualcosa (aspettare, cambiare servizio, riprovare, dirlo all'utente).

```
 utente incolla la chiave
        |
  AiKeyStore.set(provider, key)        cifra (KeystoreCipher) -> DataStore `ai_keys`; la verifica si azzera
        |
  AiKeyVerifier.verify(provider)       GET /models vera -> controlla che la chiave coincida con quella usata
        |                              -> markVerified e ModelCatalogStore (disco+memoria)
        |                              -> reconcile: i tre livelli (router, chat, profondo) seguono il catalogo
        v
  AiKeyStore.states / anyVerified      almeno una chiave verificata, anche solo voce
        |
  ProviderFactory.ordered(CHAT | STT)  solo provider con chiave VERIFICATA, nell'ordine di AiSettingsStore
        |
  AiHttp (net)  <->  provider          errori -> AiErrorMapper -> AiError
        ^
  SpeechCapture -> WAV -> Transcriber  (voce: stesso failover, ordine STT)
```

## Forme di credenziale nei testi

I nomi dei campi sensibili sono condivisi con la diagnostica. Riconoscono anche camelCase,
trattini, chiave privata, passphrase, sessioni e cookie. Il ponte trattiene un campo o una
intestazione incompleta finché arrivano i pezzi successivi.

`AiCredentialText` è la sorgente comune per `AiMemoryPolicy.looksSecret` e `AiAssistRedaction`. Riconosce
le chiavi con prefisso dei fornitori, GitHub e Stripe, JWT, Bearer anche in Base64 e i valori di campi come
`api_key`, `Authorization`, `access_token`, `refresh_token` e `client_secret`. I prefissi delle chiavi
valgono all'inizio di un identificatore. Il filtro riconosce i valori lunghi dopo `token:` e `token=` e, dopo
«token è» o «token is», richiede anche una cifra nel valore. I nomi di progetto con trattini, le frasi sui token
e i codici brevi restano testo normale. Il buffer del ponte conserva il confine anche quando spezza una parola lunga.
Per le anteprime, `AiCredentialText.firstMarker` dà l'indice del primo possibile inizio di una credenziale,
anche incompleta, oppure `-1`. Nel ponte lo stesso controllo è disponibile come `AiAssistRedaction.firstMarker`.

## Scegliere in fretta

| ho bisogno di... | uso |
|---|---|
| salvare / togliere la chiave di un provider | `AiKeyStore.set(provider, key)` (`null` o vuota = togliere) |
| dire se una chiave Gemini o Groq ha la fatturazione («Chiavi», R38 · P-31c) | `val fp = keys.fingerprint(provider)` quando si fa la domanda, poi `keys.setBilling(provider, AiKeyBilling.Billing, fp)`; si legge con `billing(provider)` / `billings` |
| sapere quanto costa un lavoro lungo o un'immagine con una chiave | `AiFreeOnly.cost(provider, billing, AiKeyUse.LongJob / Image, modelFree)` → `AiKeyCost`; `AiFreeOnly.admits(settings, …)` |
| sapere se c'è una chiave verificata, anche solo per la voce | `AiKeyStore.anyVerified` |
| verificare una chiave appena incollata | `AiKeyVerifier.verify(provider)` -> `VerifyResult` |
| accendere l'assistente dopo la **prima** chiave verificata, senza pestare una scelta dell'utente | `AiSettingsStore.enableIfNeverChosen()` |
| dare all'app i **suoi** valori di partenza (azioni accese, `deny` a OpenRouter...) | `AiSettingsStore(context, AiSettingsDefaults(...))` |
| un file di preferenze scelto da me | `AiSettingsStore.open(file, defaults)` / `AiKeyStore.open(file, cipher)` / `AiDataStores.open(file)` |
| un'app che aveva gia' le chiavi sotto un altro alias del Keystore | `KeystoreCipher(alias = "...")` passato a `AiKeyStore` |
| mostrare i modelli subito e rinfrescarli una volta al giorno | `ModelCatalogStore.catalogues` + `AiKeyVerifier.refreshIfStale(provider)` |
| riparare i telefoni con un modello salvato che non esiste piu' | niente: `AiKeyVerifier.reconcile` (anche dal rinfresco) |
| segnare un modello sparito scoperto a meta' domanda | `AskInput.onModelUnavailable = { p, m -> scope.launch { verifier.markUnavailable(p, m) } }` |
| una chiamata HTTP verso un provider (nuovo, di prova) | `AiHttp.postJson` / `postJsonStream` / `getJson` / `postMultipart` |
| una frase per un guasto (UI, diagnostica) | il **tipo** di `AiError` + `AiError.httpCode` + `AiError.providerMessage` |
| registrare la voce con il rilevamento del silenzio | `SpeechCapture(AndroidPcmSource(context)).record(file)` |
| trascrivere con riserva fra provider | `Transcriber { factory.ordered(ProviderFactory.Kind.STT) }` |
| un microfono finto nei test | implementare `PcmSource` (il copione di `SpeechCaptureTest`) |
| una cifratura trasparente nei test (niente Keystore sul computer) | implementare `SecretCipher` |

Non cosi': non salvare la chiave in chiaro in nessun `SharedPreferences`/`DataStore` proprio, non metterla in un `StateFlow`, non loggarla (`AiErrorMapper.shorten` toglie le forme note di chiave da ogni testo del provider, ma solo da quelli).

## `AiKeyStore`

**Cos'e'.** Le chiavi dei provider, **cifrate** col Keystore e in un DataStore tutto loro (`ai_keys`: l'export dei dati dell'app puo' escluderlo e basta). Per ogni provider salva il blob cifrato e **quando e' stata verificata** l'ultima volta.

**Firma essenziale.**

```kotlin
class AiKeyStore(store: DataStore<Preferences>, cipher: SecretCipher) {
  constructor(context: Context, cipher: SecretCipher = KeystoreCipher())     // file `ai_keys`, con la corruzione gestita
  val states: Flow<Map<ProviderId, KeyState>>      // KeyState(present, verifiedAtMillis, billing); .verified = present && verifiedAtMillis != null
  val anyVerified: Flow<Boolean>
  suspend fun currentStates(): Map<ProviderId, KeyState>
  suspend fun key(provider: ProviderId): String?     // in chiaro, adesso
  suspend fun set(provider: ProviderId, key: String?)
  suspend fun markVerified(provider: ProviderId, atMillis: Long)
  suspend fun markVerified(provider: ProviderId, key: String, atMillis: Long): Boolean
  // R38 · P-31c: la fatturazione della chiave, detta in «Chiavi», legata all'impronta della chiave
  val billings: Flow<Map<ProviderId, AiKeyBilling>>
  suspend fun billing(provider: ProviderId): AiKeyBilling
  suspend fun fingerprint(provider: ProviderId): String?
  suspend fun setBilling(provider: ProviderId, billing: AiKeyBilling, fingerprint: String): Boolean
  companion object { fun open(file: File, cipher: SecretCipher = KeystoreCipher(), scope: CoroutineScope = ...): AiKeyStore }
}
```

**Uso.**

```kotlin
val keys = AiKeyStore(context)                       // o AiKeyStore(context, KeystoreCipher(alias = "miaapp.ai")) se le chiavi stanno gia' sotto quell'alias
keys.set(ProviderId.GROQ, pasted)                    // la chiave nuova parte NON verificata
val result = verifier.verify(ProviderId.GROQ)        // dopo: markVerified
keys.states.collect { showAssistantButton(factory.ordered(ProviderFactory.Kind.CHAT).isNotEmpty()) }
```

**Comportamento.**
- `states` espone solo **presenza e data**: la chiave in chiaro non esce mai da un `Flow`. `key(provider)` la legge e la decifra al momento.
- Se il Keystore **non riesce piu' a decifrare** (telefono ripristinato, chiave invalidata) `key` ritorna `null` e in `states` la chiave non c'e': l'utente vede «reinserisci la chiave», meglio di un 401 senza spiegazione. **Sul disco la voce resta** (R39.5, E-315): la sostituisce o la toglie solo `set`. Se era un guasto, torna alla prima lettura che riesce, al piu' tardi dopo un riavvio dell'app. A ogni avvio risulta presente finche' qualcosa non prova a leggerla.
- Se il Keystore **non risponde adesso** (un errore passeggero del sistema, o una chiave che chiede un'autenticazione recente) `key` ritorna `null` per questa volta **e la voce resta** (R2 di F8.23: prima l'eccezione usciva da `key` e faceva cadere chi chiamava).
- `set` con una chiave **azzera la verifica**. Con `null`/vuota/spazi toglie chiave e verifica. Il testo si `trim`-a.
- R38 · P-31c: `set` salva anche l'**impronta** della chiave (`fingerprint`: SHA-256 con un prefisso del servizio, i primi
  32 caratteri; non dice niente della chiave). La risposta di «Chiavi» vale solo per l'impronta a cui è stata data: una
  chiave **diversa** (o tolta) la fa tornare `AiKeyBilling.Unknown` (V3-10), la **stessa** chiave salvata di nuovo la
  tiene. Il confronto è fra impronte, senza Keystore: anche col Keystore che non risponde `set` non lancia e non perde la
  risposta. `setBilling(provider, billing, fingerprint)` scrive solo se `fingerprint` è quella della chiave di adesso (presa
  con `fingerprint` quando si è fatta la domanda): se intanto la chiave è cambiata torna `false`. Vale solo per Gemini e
  Groq; `Unknown` cancella la risposta. Per una chiave salvata prima della R38 `fingerprint` la calcola una volta.
  **Rimettendo la chiave di prima torna la risposta di prima** (A → B → A): la risposta resta legata all'impronta di A, e
  vale di nuovo quando A torna (l'utente aveva già risposto per quella chiave). L'impronta non è un segreto da proteggere
  con una chiave (un HMAC): non serve a ricostruire la chiave, e chi ha già la chiave non ne ricava niente di nuovo.
- `markVerified(provider, key, atMillis)` segna la verifica e restituisce `true` solo se il testo della chiave salvata coincide con `key`. La firma senza `key` segna qualunque chiave presente.
- Un file DataStore **corrotto** si lascia (`AiDataStores`, dalla 3.0.0): le chiavi vanno reinserite, ma l'app riparte invece di fallire ogni lettura e scrittura per sempre. Dalla R39.5 (E-320) il file rovinato va accanto (`….rovinato-<ora>`, gli ultimi due) invece di sparire: `damagedCopiesOf(context.preferencesDataStoreFile("ai_keys"))` dice se è successo. Vale coi costruttori a `Context`, con `open(file)` e con `AiDataStores.of(context, nome)`; `corruptionHandler()` da solo non sa quale file è, e non lo mette da parte. Le copie spariscono quando la persona toglie una chiave (`set(provider, null)`), esce da un connettore o lo toglie; `AiDataStores.eraseDamaged(store)` le toglie quando lo chiede l'app.
- **Se il disco per un istante non risponde** (R39.5, E-318), con le stesse aperture le chiavi sembrano mancare e tornano da sole; salvarne una riprova per mezzo secondo, poi dà `IOException` e non cambia niente. Prima la chiave salvata in quel momento cancellava le altre. Chi salva mostri l'errore. Un'app che apre il file da sé e passa il `DataStore` non ha questa protezione: usi `AiDataStores.open(file)`.

**Trappole.**
- **Risalvare la stessa chiave la fa uscire da `ProviderFactory.ordered`** finche' non si riverifica: una UI «Salva» deve sempre chiamare `AiKeyVerifier.verify` subito dopo.
- **L'alias del Keystore.** `KeystoreCipher()` usa `KeystoreCipher.DEFAULT_ALIAS` (`fluidengine.ai`). Un'app che aveva gia' le chiavi sotto un altro alias (FluidWeather: `fluidweather.ai`) lo passa al costruttore, o le chiavi salvate **non si decifrano piu'** e l'utente le vede «da reinserire».
- Un solo `DataStore` per file e per processo: due istanze sullo stesso file fanno cadere l'app. Il costruttore a `Context` e `open(file, ...)` aprono il **loro** file; chi apre `ai_keys` da se' non deve usare anche quelli.
- `AiKeyStore.set(provider, key)` salvando la **prima** chiave di un provider esplodeva (visto sul telefono, 1.0.3: `remove` su una chiave primitiva mai scritta); oggi si usa `-=`. Chi scrive uno store proprio sullo stesso schema ricordi la lezione.

## `SecretCipher` e `KeystoreCipher`

**Cos'e'.** `SecretCipher` (`encrypt(plain): String`, `decrypt(blob): String?`) e' l'interfaccia che permette ai test di sostituire il Keystore (che sul computer non c'e') con una cifratura trasparente. `KeystoreCipher` e' l'implementazione vera: **AES-256-GCM** con la chiave dentro l'Android Keystore (cio' che
`EncryptedSharedPreferences` faceva prima di essere deprecata: security-crypto 1.1.0-alpha07, aprile 2025). Nessuna dipendenza oltre l'engine, stesso livello di protezione.

**Dalla 4.0 (F8.23) lavora con la cassaforte dell'engine**: `KeystoreCipher` è un `FluidKeystoreKey` di
[`engine-vault`](vault.md), **con lo stesso alias e lo stesso formato** di prima. Le chiavi già salvate nelle app si riaprono
senza toccare niente, e una versione di prima rilegge quelle nuove (provato con il `KeystoreCipher` della 3.x copiato nei
test, su un Keystore finto). Una chiave che manca nasce ora in StrongBox quando il telefono lo ha; una che c'è resta com'è.
`AiKeyStore` cifra e decifra su `Dispatchers.IO`: il Keystore non lavora mai sul thread principale.

**Comportamento.** Formato del blob: `v1:` + base64(`iv[12]` || testo cifrato || tag). L'IV lo sceglie il Keystore a ogni cifratura (`setRandomizedEncryptionRequired`): due salvataggi della stessa chiave non si assomigliano. `decrypt` ritorna `null` (non lancia) per prefisso mancante, blob troppo corto, tag non valido, chiave invalidata, chiave irrecuperabile. Se il Keystore **non risponde adesso** lancia `VaultException.Unavailable` (R39.5, E-315): chi chiama tiene il blob e riprova. Prima molti di quegli errori erano un `null`, e la chiave si cancellava.

**Trappole.** `decrypt` che ritorna `null` e' un **segnale** (la chiave non si legge piu'), non un errore: `AiKeyStore.key` lo traduce in una chiave che manca, e non cancella niente. Un `SecretCipher` di test che cifra «a mano» (`plain:...`) non deve mai arrivare in produzione.

## `AiSettingsStore`, `AiSettings`, `AiSettingsDefaults`, `AiDefaults`

**Cos'e'.** Le preferenze dell'assistente in un file DataStore `ai`: interruttore, ordine dei provider per la chat e per la voce, **modello per livello** (router, chat, profondo, trascrizione), modelli di riserva di OpenRouter, politica dati, pensiero, lettura ad alta voce delle risposte, azioni, consenso, quando si sono rinfrescati i cataloghi.
Niente di segreto qui (le chiavi stanno in `AiKeyStore`): l'export dei dati puo' includerlo. `AiSettings` e' la lettura **gia' risolta coi default**: chi la legge non ragiona sui `null`.

**Firma essenziale.**

```kotlin
class AiSettingsStore(store: DataStore<Preferences>, defaults: AiSettingsDefaults = AiSettingsDefaults()) {
  constructor(context: Context, defaults: AiSettingsDefaults = AiSettingsDefaults())     // file `ai`
  val settings: Flow<AiSettings>
  suspend fun current(): AiSettings
  suspend fun setEnabled(enabled: Boolean)
  suspend fun enableIfNeverChosen(): Boolean         // vero se l'ha acceso
  suspend fun setChatOrder(order: List<ProviderId>); suspend fun setSttOrder(order: List<ProviderId>)
  suspend fun setModel(provider: ProviderId, tier: ModelTier, model: String?)     // + setChatModel / setClassifierModel / setDeepModel / setSttModel
  suspend fun setOpenRouterFallbacks(models: List<String>); suspend fun setOpenRouterDataPolicy(policy: OpenRouterDataPolicy)
  suspend fun setOpenRouterRouting(routing: OpenRouterRouting)          // 4.0, F9.10d: «piu' affidabile / piu' economico»
  suspend fun setThinking(level: ThinkingLevel); suspend fun setSpeakReplies(speak: Boolean); suspend fun setActionsEnabled(enabled: Boolean)
  suspend fun setConsentAccepted(atMillis: Long?); suspend fun markModelsRefreshed(provider: ProviderId, atMillis: Long)
}

data class AiSettingsDefaults(
  val enabled: Boolean = false, val actionsEnabled: Boolean = false, val speakReplies: Boolean = false,
  val thinking: ThinkingLevel = ThinkingLevel.MEDIUM,
  val openRouterDataPolicy: OpenRouterDataPolicy = OpenRouterDataPolicy.ACCOUNT,
  val chatOrder: List<ProviderId> = ProviderId.defaultOrder, val sttOrder: List<ProviderId> = ProviderId.transcriptionOrder,
  val openRouterRouting: OpenRouterRouting = OpenRouterRouting.RELIABLE,   // 4.0, F9.10d
)
```

`AiSettings.openRouterRouting` (4.0, F9.10d, in coda): come OpenRouter sceglie il fornitore. `RELIABLE` (di serie) non chiede
niente, e OpenRouter ordina i fornitori per qualita' delle chiamate agli strumenti (Auto Exacto) e bilancia il carico;
`CHEAPEST` manda `provider.sort: "price"`, come faceva sempre l'engine prima della 4.0. La riga nelle impostazioni la mette
l'app (in PampAI con F9.8), accanto a quella della politica sui dati.

**Uso.**

```kotlin
val settings = AiSettingsStore(context, AiSettingsDefaults(actionsEnabled = true, openRouterDataPolicy = OpenRouterDataPolicy.DENY))

// dopo la prima chiave verificata:
if (result is VerifyResult.Ok) settings.enableIfNeverChosen()

val s = settings.current()
val chat = s.chatModel(ProviderId.GEMINI)            // la scelta dell'utente o AiDefaults.GEMINI_CHAT
val deep = s.model(ProviderId.GEMINI, ModelTier.DEEP) // null = la chat fa anche da profondo
```

**Comportamento.**
- **Default vs scelta** (3.0.0): un valore **assente** dal file vale quello di `AiSettingsDefaults`, uno **scritto** vale quello che l'utente ha scelto, e il file **non si tocca** (leggere i default non scrive niente). Prima ogni app aveva i suoi valori («azioni accese: mostra subito, agisci con conferma»; «a OpenRouter sempre `deny`») e li imponeva riscrivendo il file con una migrazione.
- **«Mai scelto» non e' «spento»**: `AiSettings.enabledChosen` e' vero se l'utente ha mai toccato l'interruttore (`setEnabled(false)` e' una scelta come un'altra). `enableIfNeverChosen()` accende solo se non l'ha mai fatto: chi incollava la chiave vedeva «ok» e tornava all'app senza sapere che mancava l'interruttore; chi l'ha spento una volta lo ritrova spento.
- **I modelli**: `chatModel(provider)` = scelta oppure `AiDefaults.chatModel(provider)` (`null` per OpenRouter e Mistral); `classifierModel` idem (default Groq e Gemini, `null` per OpenRouter); `deepModel` **non ha default** (`null` finche' non lo sceglie `AiKeyVerifier`/l'utente); `sttModel` ha sempre un default. `setModel(provider, tier, null)` **toglie** la scelta e rimette il default.
- Gli ordini: un ordine salvato che non nomina un provider lo accoda (`AiSettingsStore.parseOrder`), cosi' una versione con un quarto servizio non lo perde; anche l'ordine di default dell'app si completa e si deduplica.
- `setOpenRouterFallbacks` salva **al massimo due** modelli (separati da newline). `setConsentAccepted(atMillis)`: il consenso e' un **istante**, non un interruttore (`AiSettings.consentAccepted` = `consentAcceptedAtMillis != null`).
- Un file **corrotto** riparte da vuoto (3.0.0): le preferenze tornano ai default, le chiavi vanno reinserite.
- `ThinkingLevel` (`LOW`, `MEDIUM`, `HIGH`) e' cio' che l'orchestratore traduce in `ReasoningLevel` ([ai-orchestrator.md](ai-orchestrator.md)).

**`AiDefaults`.** Cio' con cui l'assistente parte prima che l'utente cambi qualcosa (valori in [ai-provider.md](ai-provider.md)): modelli di default per provider e livello, le liste di gratuiti di OpenRouter preferiti per chat, profondo e router, `AiDefaults.OPENROUTER_AVOID`/`avoided(model)`,
`AiDefaults.latestGemini(ids, family)`. Sono scelte di **prodotto**, riviste a ogni release: l'app non le copia.

**Trappole.**
- **Un file e' aperto una volta sola per processo**: niente delegato dell'app sullo stesso file. Chi vuole un handle proprio usa `AiDataStores.open(file)` e passa il `DataStore` al costruttore (il costruttore a `DataStore` non e' cambiato).
- `AiSettingsDefaults` vale solo per i campi che il file **non ha**: cambiare un default in una release non cambia l'utente che ha gia' scelto, ne' quello che aveva scelto il valore di serie (una scelta e' una scelta anche se uguale al default).
- `AiSettings.enabled` e' **risolto**: non distingue «spento perche' l'ha spento» da «spento perche' non ha mai scelto». Per quello `enabledChosen`.
- Il default del **router di Groq** (`AiDefaults.GROQ_CLASSIFIER`, `openai/gpt-oss-20b` dalla 4.0, F9.10j; prima `llama-3.1-8b-instant`, spento da Groq il
  16/08/2026) non e' salvato: se il provider lo ritira, `reconcile` interviene solo allora (e scrive la scelta). Un telefono che aveva il Llama solo
  come default passa a gpt-oss 20B con l'aggiornamento, senza scritture; uno che l'aveva **scelto** lo perde al primo riallineamento (non e' nel
  catalogo) e torna al default.

## `AiKeyVerifier` e `ModelCatalogStore`

R38 · Un catalogo mancante consente i predefiniti. Un elenco presente ma vuoto esclude quella capacità.
Se un catalogo accessorio OpenRouter fallisce, la chat principale resta disponibile. Le ultime righe del
catalogo interessato restano in cache senza prezzi né gratuità. `sttRetryAtMillis` e `imageRetryAtMillis`
indicano una lettura parziale e il primo istante per ritentare, anche dopo la ricostruzione del client.
Si rispetta `Retry-After` sul 429 e sul [503](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.2.3).
In sua assenza si aspetta un minuto. Una risposta valida vuota cancella le righe precedenti.
La lettura del catalogo, un invio e una risposta di autenticazione richiedono tre controlli distinti.

- **Catalogo.** Una modifica della sola fatturazione lascia validi gli elenchi e le attese del servizio.
  Vale per Groq e Gemini anche quando una verifica precedente della stessa serie ha già confermato
  la chiave. Il risultato successivo può togliere una voce dal catalogo o imporre un'attesa 429/503.
  La pubblicazione conserva la dichiarazione più recente dell'utente, anche se è cambiata durante
  la decifratura, prima del GET o durante la risposta.
- **Invio.** Un client può inviare solo con la stessa verifica e la stessa dichiarazione di fatturazione
  della selezione iniziale. Dopo un cambio la fabbrica deve rifare la selezione.
- **401.** L'invalidazione confronta nella modifica di DataStore l'impronta e la revisione esatta della
  verifica, anche dopo un cambio di sola fatturazione. La risposta tardiva non revoca una chiave
  sostituita o una nuova conferma conclusa anche allo stesso millisecondo. Un altro rinnovo iniziato, fallito
  o annullato senza confermare la credenziale non neutralizza il 401.

La verifica che conferma la chiave cambia sempre la revisione usata per gli invii e per i 401.
Per pubblicare il catalogo esiste un controllo aggiuntivo. Se A e B usano la stessa credenziale
e lo stesso deposito e B parte per secondo, la conferma di A conserva l'origine comune delle due
letture. B può quindi pubblicare un listino o un'attesa successivi, anche se B è un'altra verifica.
Il confronto avviene durante la modifica della credenziale e il numero deve ancora superare quello
dell'ultima pubblicazione. Se B ha pubblicato per primo, la risposta di A viene scartata. Questo vale
anche per più conferme sovrapposte. Revoca, sostituzione, reinserimento e conferma indipendente
interrompono la serie. Anche una voce appena inserita ha un identificatore distinto.

**Partenza del GET.** Il numero di turno può precedere la decifratura, il decoratore e la
coda di I/O. Sul dispatcher HTTP, dopo questi passaggi, il client legge l'ora e poi in un solo
passo le scadenze pubblicate per servizio e directory canonica. Questa lettura ordina la consegna
locale rispetto alla pubblicazione. Segue `openConnection` senza altre sospensioni. Nessun mutex
di pubblicazione rimane occupato durante la rete. Se l'attesa principale è ancora attiva,
`verify` restituisce `Failed(null)` e `refreshIfStale` restituisce la cache, anche con `force`.
Il turno fermato lascia intatti il catalogo e l'attesa. Alla scadenza esatta il GET può partire.
Una richiesta già consegnata mantiene il suo posto nell'ordine delle risposte valide.

OpenRouter controlla separatamente voce e immagini. Con la sola voce in attesa può ancora
aggiornare la chat. Per la parte rinviata conserva le righe senza prezzi confermati e, prima
di pubblicare, mantiene un'eventuale scadenza più lunga arrivata nel frattempo. Sullo stesso
client il GET principale consegnato fissa le attese private del turno. Ogni GET accessorio
ricontrolla comunque il deposito condiviso. Alla pubblicazione sul client, per ciascuna risorsa
saltata, si confrontano il termine del risultato, l'ultima pubblicazione privata e quella condivisa.
Prevalgono il termine più lungo e le righe della stessa fonte, con il prezzo rimosso. Vale anche
per i dettagli delle immagini. Una risposta realmente ottenuta segue invece l'ordine dei turni
accettati. Un turno superato prima di pubblicare non estende l'attesa.

Il primo errore del principale può pubblicare un termine privato anche prima che esista un elenco.
Se un GET principale già avviato riesce, la parte che ha saltato mantiene anche quel termine.
Per esempio, con un'attesa vocale condivisa di 47 secondi e una privata del principale di 131,
la chat può aggiornarsi ma quel client deve attendere 131 secondi per rileggere la voce.
Le eventuali righe disponibili restano senza prezzi confermati. L'attesa privata non modifica il file
condiviso. Se il GET vocale era già stato consegnato, si usa la sua risposta secondo il normale
ordine di pubblicazione.

Anche i client di `ProviderFactory.forVerification` usano l'orologio e il deposito collegati alla
fabbrica quando si chiama `listModels()`. Se è già attivo il contesto di un verificatore prevale
quello, anche con una fabbrica priva di deposito. Un decoratore che riusa un client OpenRouter
conserva così l'orologio del verificatore per il controllo delle scadenze e per calcolare
`Retry-After` sul principale, sulla voce e su entrambi i GET immagini. Il client va riusato
solo per lo stesso profilo, servizio e credenziale. Prove con HTTP locale in
`R38P8CatalogStartTest`, `R38P8CatalogClientTest`, `R38P8CatalogWindowTest` e `R38P8CatalogClockTest`.

OpenRouter associa al listino ottenuto dal verificatore la revisione della conferma
(`priceRevision`, un UUID casuale senza chiave né impronta). Se la revisione non coincide, la
fabbrica collegata sospende la selezione e il successivo `refreshIfStale` richiede un nuovo catalogo
nel rispetto delle attese. La lettura grezza di `ModelCatalogStore.load` da sola non autorizza un invio.
Una vecchia cache v2 con prezzo vocale gratuito privo di revisione richiede una nuova lettura.
Un `ModelCatalogStore.save` esplicito è una sostituzione autorevole da parte dell'ospite. Il deposito
la distingue con `explicit` anche alla riapertura. Per i risultati del servizio usare il verificatore.

La cache v2 legge i file v1 di OpenRouter, Groq e Gemini. Il primo `refreshIfStale` richiede le
capacità vocali mancanti senza aspettare un giorno. Fino alla conferma restano sospese le scelte
interessate, compresa la modifica delle foto Gemini. La chat valida resta utilizzabile. Un nome di
modello immagine Gemini presente nella vecchia chat viene escluso anche se era stato salvato in uno
dei tre livelli. Le mappe di `AiSettings` conservano le preferenze grezze fino al riallineamento.
Per scegliere la destinazione usare `ProviderFactory.ordered(CHAT)` e `ReadyProvider.model`.
L'ospite chiama il rinnovo anche se ha già letto il file. Le prove `R38P8RecheckTest`,
`R38P8RefreshOrderTest` e `R38P8GeminiChoiceTest` leggono cataloghi e preferenze scritti
dal codice di `a6e959b1` con dati sintetici.

Sul 429 o 503 del GET principale di questi tre servizi, `retryMain` nel file ricorda la prima data utile.
Si rispetta `Retry-After` in secondi o in forma di data HTTP, con un minuto di riserva. Anche una
verifica o un rinnovo forzato attende la scadenza. Un'attesa accessoria più lunga continua a valere.
La scadenza resta valida anche riaprendo catalogo, impostazioni e chiavi in un'altra directory.
Alla scadenza basta un rinnovo ordinario per richiedere di nuovo il catalogo.

Nel processo le istanze sulla stessa directory canonica, inclusi i percorsi equivalenti tramite link
simbolici, condividono il catalogo e i turni di pubblicazione per servizio. Usare una directory distinta
per profilo. Ogni rinnovo, anche forzato, prende un numero prima dei GET. Al momento di scrivere
si confronta quel numero con quello dell'ultima pubblicazione effettiva. Se B parte dopo A e termina
con un 500 sul GET principale o viene annullato senza pubblicare, il risultato di A resta utilizzabile.
Se B ha già pubblicato un listino o un'attesa, A non può più sostituirli. Anche un salvataggio esplicito
supera i rinnovi precedenti. Il confronto protegge il file, la memoria, le scadenze, la data di rinnovo
e il credito. Il credito resta in memoria. Se la cache non è scrivibile, resta valido l'aggiornamento in memoria e si tenta
di eliminare il vecchio file. La persistenza delle scadenze richiede una directory scrivibile.
I GET possono sovrapporsi. Un client OpenRouter riusato ordina anche le letture del
proprio elenco locale. Per la cache condivisa usare `AiKeyVerifier`. Un 500 isolato sul GET principale
lascia disponibile la cache precedente. Queste regole non attestano il prezzo effettivo del servizio.

**Cos'e'.** La verifica di una chiave **e' una chiamata vera** (`GET /models`): se risponde, la chiave si segna verificata, il catalogo si salva e i tre livelli si allineano. `ModelCatalogStore` tiene i cataloghi **su disco** (`<directory>/models-<provider>.json`) e **in memoria** (`catalogues: StateFlow`), cosi' la pagina delle impostazioni li mostra subito.
`AiKeyVerifier` li rinfresca alla verifica, alla richiesta e al massimo una volta al giorno.

**Firma essenziale.**

```kotlin
class AiKeyVerifier(keys: AiKeyStore, settings: AiSettingsStore, providers: ProviderFactory, catalogs: ModelCatalogStore, clock: () -> Long = System::currentTimeMillis) {
  val keyInfo: StateFlow<Map<ProviderId, OpenRouterKeyInfo>>      // l'ultimo GET /key di OpenRouter
  val unavailable: StateFlow<Map<ProviderId, Set<String>>>        // modelli segnati assenti, in memoria
  suspend fun verify(provider: ProviderId): VerifyResult
  suspend fun refreshIfStale(provider: ProviderId, force: Boolean = false): ModelCatalogue?
  suspend fun reconcile(provider: ProviderId, catalogue: ModelCatalogue)
  suspend fun markUnavailable(provider: ProviderId, model: String)
}

sealed interface VerifyResult { Ok(catalogue, keyInfo, chosenDefault, chosenIsFree); Invalid; Failed(error: AiError?) }
class ModelCatalogStore(directory: File) { val catalogues: StateFlow<...>; suspend fun load(p); suspend fun save(p, c) }
```

**Uso.**

```kotlin
val catalogs = ModelCatalogStore(File(context.cacheDir, "ai"))
val factory = ProviderFactory(http, keys, settings, referer, appTitle, catalogs = catalogs)
val verifier = AiKeyVerifier(keys, settings, factory, catalogs)

when (val r = verifier.verify(ProviderId.OPENROUTER)) {
  is VerifyResult.Ok -> { settings.enableIfNeverChosen(); showModels(r.catalogue); if (!r.chosenIsFree) warnPaid(r.chosenDefault) }
  VerifyResult.Invalid -> showWrongKey()          // 401/403, o nessuna chiave
  is VerifyResult.Failed -> showTryAgain(r.error) // include catalogo vuoto e chiave cambiata (error == null)
}
// all'avvio dell'app, in background:
ProviderId.entries.forEach { launch { verifier.refreshIfStale(it) } }
```

**Comportamento.**
- `verify` legge la chiave una volta per costruire il client. Chiama `listModels` e, per OpenRouter, prova a leggere anche `keyInfo()` (crediti, limite, `isFreeTier`). A fine richiesta confronta la chiave usata con quella salvata. Se coincidono e il risultato è ancora pubblicabile, segna la verifica, pubblica il catalogo e i crediti, salva la data del rinfresco e riallinea i modelli con `reconcile`. Una verifica superata o sospesa durante l'attesa principale restituisce `Failed(null)`.
- Una chiave cambiata o rimossa durante la richiesta dà `Failed(null)` e il catalogo appena scaricato viene scartato, come nel caso di un catalogo vuoto. Una chiave mancante all'avvio o una risposta `Unauthorized` dà `Invalid`. Gli altri `AiError` danno `Failed(e)`. Una chiave salvata che riceve `Invalid` resta disponibile per un nuovo tentativo.
- `refreshIfStale`: **riallinea sempre** (`reconcile`) sul catalogo che ha in cache, anche se fresco: un telefono che ha verificato la chiave ieri non ripassa dalla rete, e senza questo una scelta finita su un modello da evitare ci resterebbe per sempre. Alla scadenza giornaliera, durante la migrazione, alla ripresa o con `force`, richiede i dati nel rispetto delle attese e riallinea di nuovo.
- **`reconcile`: i tre livelli seguono il catalogo.** Una scelta vale **finche' esiste nel catalogo e non e' da evitare**; altrimenti si riassegna il default di quel livello.
  - **Chat**: OpenRouter -> i gratuiti preferiti con tool (`AiDefaults.OPENROUTER_CHAT_PREFERRED`; dalla 4.0, F9.10j, in testa il router dei gratuiti `openrouter/free`), poi `OpenRouterCatalog.pickDefaultFree`, poi `AiDefaults.OPENROUTER_CHAT_FALLBACK` (a pagamento), poi il primo non da evitare. Gemini preferisce l'ultimo Flash. Per la selezione automatica o per sostituire un modello immagine può usare anche Pro e infine un'altra chat disponibile. Groq (dalla 2.9.0) -> il default di codice se c'e'; se non c'e' piu', il modello con tool non piccolo, che ragiona, col contesto piu' grande.
  - **Router.** OpenRouter sceglie il primo modello disponibile in `AiDefaults.OPENROUTER_CLASSIFIER_PREFERRED`.
    Gemini usa `AiDefaults.GEMINI_CLASSIFIER` quando è disponibile e manca una scelta esplicita, altrimenti
    la chat valida può fare da router. Groq preferisce il suo default, poi un modello piccolo (nome con
    `instant`, `8b`, `mini`, `nano`, `lite`, `1b` o `3b`) e quindi `openai/gpt-oss-20b`. Senza candidati
    usa la chat. Dalla 2.8.1 questo evita di ripetere una richiesta al default ritirato a ogni domanda.
  - **Profondo**: `TierDefaults.pickDeep` ([ai-provider.md](ai-provider.md)). Una scelta **da evitare** se ne va anche senza sostituto (il livello ricade sulla chat); una scelta **solo sparita dal catalogo** resta finche' non c'e' un sostituto (i gratuiti di OpenRouter vanno e vengono).
  - I default di codice di Groq **non si salvano**: tornare al default vuol dire togliere la scelta, cosi' il default segue l'engine.
- Il router Gemini senza preferenza si risolve già dalla prima lettura del catalogo. Il riallineamento
  salva la chat valida come sostituto quando il default manca. Se non ci sono chat utilizzabili, il servizio
  rimane escluso dalla selezione chat. Un router scelto esplicitamente e solo temporaneamente assente
  rimane nelle preferenze. La fabbrica usa la chat disponibile fino al suo ritorno.
- Ogni sostituzione automatica confronta nella modifica di DataStore la preferenza grezza su cui
  si basava la decisione. Per router e profondo confronta anche la chat. Per il router Gemini
  controlla inoltre l'origine della scelta. Se uno dei valori è cambiato, il riallineamento lascia
  la nuova scelta al suo posto. Le preferenze Gemini con un prefisso `models/` restano valide
  se l'ID canonico appartiene al catalogo. Prove in `R38P8GeminiReconcileTest` con file G1.
- `markUnavailable(provider, model)` conserva le esclusioni in memoria per profilo e servizio e riallinea
  subito le scelte. Per Gemini le fabbriche sulla stessa directory canonica escludono l'ID anche dalla
  scelta automatica e dai due livelli ausiliari. Se non resta alcuna chat, il servizio è escluso da
  `ordered(CHAT)`. Le preferenze di voce e i modelli immagine restano indipendenti.
- Un modello Gemini escluso torna disponibile quando una lettura del servizio avviata dopo l'ultima
  esclusione Gemini pubblica un nuovo elenco che lo contiene. Un GET precedente ancora in corso, un errore
  o un riallineamento dalla cache fresca mantengono l'esclusione. L'insieme dura al massimo quanto la
  sessione del deposito nel processo. Una nuova sessione rilegge le preferenze salvate, inclusi gli
  eventuali sostituti. La semplice assenza temporanea da un elenco non equivale a una segnalazione esplicita.
- `ModelCatalogStore`: `load` risponde dalla memoria, poi dal file (che puo' essere assente o illeggibile -> `null`); `save` scrive memoria e file (`directory` si crea; un errore di scrittura non lancia). Il formato corrente è `"v": 2`. La lettura accetta anche la v1 e considera assenti le versioni sconosciute. **P-85:** i mutex del catalogo (`writes` e `publication` in `ModelCatalogStore` e `AiKeyVerifier`) vengono acquisiti e rilasciati interamente su `Dispatchers.IO`, mai trattenuti attraverso un rientro sul Main Thread, evitando deadlock AB-BA con chiamanti concorrenti su Main (`R38P85CatalogDeadlockTest`).

**Trappole.**
- La verifica e' una **chiamata di rete costosa** sul tetto del provider: non va fatta a ogni apertura delle impostazioni, per quello c'e' `refreshIfStale`.
- Con `ProviderFactory(decorate = ...)` attivo i crediti di OpenRouter non si leggono (`keyInfo` vuoto): il tipo concreto e' nascosto dall'involucro.
- `VerifyResult.Ok.chosenDefault` e' valorizzato **solo per OpenRouter** (il modello scelto dall'euristica); gli altri provider hanno default di codice.
- Un catalogo che il provider cambia forma (campi nuovi, nomi nuovi) non rompe niente — si legge con navigazione `JsonElement` senza modelli — ma puo' cambiare cosa finisce nella lista chat: i filtri sono per sottostringa ([ai-provider.md](ai-provider.md)).

## `AiHttp`

**Cos'e'.** Il client HTTP dei provider: POST con corpo JSON, POST in streaming (SSE), POST multipart per l'audio, GET per i cataloghi. Su `HttpURLConnection` come `EngineHttp`: l'app non ha e non vuole una libreria HTTP; quello che serve in piu' (un corpo, un flusso di eventi) sta in un file.

**Firma essenziale.**

```kotlin
class AiHttp(userAgent: String, connectTimeoutMillis: Int = 10_000, readTimeoutMillis: Int = 60_000, streamChunkTimeoutMillis: Int = 45_000, io: CoroutineDispatcher = Dispatchers.IO) {
  suspend fun postJson(url: String, headers: Map<String, String>, body: JsonObject, readTimeoutMillis: Int? = null): AiResponse
  suspend fun getJson(url: String, headers: Map<String, String>): AiResponse
  suspend fun postMultipart(url: String, headers: Map<String, String>, fields: Map<String, String>, file: File, fileMime: String, fileName: String, fileFieldName: String = "file"): AiResponse
  fun postJsonStream(url: String, headers: Map<String, String>, body: JsonObject, chunkTimeoutMillis: Int? = null, onHeaders: (Map<String, String>) -> Unit = {}): Flow<String>
}
class AiResponse(val code: Int, val body: JsonElement?, val headers: Map<String, String>, val rateLimit: RateLimitInfo)
```

**Uso.**

```kotlin
val http = AiHttp(userAgent = "MiaApp/1.0 (Android)")
val r = http.getJson("https://api.example.com/v1/models", mapOf("Authorization" to "Bearer $key"))
http.postJsonStream(url, headers, body, chunkTimeoutMillis = 120_000, onHeaders = { h -> limits = AiErrorMapper.parseRateLimit(h) })
  .collect { payload -> handle(payload) }        // un evento SSE `data:` per emissione, gia' scorporato
```

**Comportamento.**
- **Streaming**: un `callbackFlow` con un thread di lettura. Una coroutine bloccata in `readLine()` non vede la cancellazione e una socket non si interrompe: l'unico modo affidabile di fermare una lettura e' `disconnect()` da un altro thread, che fa fallire la `readLine()`. `awaitClose` lo fa quando chi raccoglie se ne va (provato col server locale dei test).
  Si chiede **`Accept-Encoding: identity`** in stream: Android aggiunge gzip da solo e il gzip bufferizza i delta. Il flusso termina a `[DONE]` o alla chiusura del server; un ultimo evento non terminato si recupera (`SseParser.flush`).
- **Errori HTTP** (non 2xx) arrivano come `AiError` **prima** del primo evento; quelli di rete a meta' come chiusura del flusso con causa (`AiErrorMapper.wrap`: `SocketTimeoutException` -> `Timeout`; `UnknownHostException`/`ConnectException`/`SSLException`/altro `IOException` -> `Network`; la cancellazione passa intatta; un'altra eccezione resta com'e').
- **Timeout**: connessione 10 s; lettura 60 s senza stream; **45 s di silenzio fra due righe** in stream. Una richiesta puo' portare il suo (`readTimeoutMillis`/`chunkTimeoutMillis`, solo se > 0): la pazienza giusta dipende da cosa si chiede, e con un solo numero per tutti o si aspetta troppo un server morto o si uccide un pensiero a meta'.
- **Niente redirect** (`instanceFollowRedirects = false`): mai ri-inviare un corpo con `Authorization` dietro a un redirect. Un 3xx non e' 2xx: finisce in `AiError.Server`.
- `readResponse`: una risposta 2xx non JSON, o JSON che non e' un oggetto/array (un proxy, un captive portal che passa come letterale) e' `AiError.Parse`. Gli header si normalizzano in **minuscolo**.
- Il multipart si manda con `Content-Length` esatto (`setFixedLengthStreamingMode`) e il file **copiato a flusso**: l'audio non sta in memoria due volte.

**Trappole.**
- Il `userAgent` e' obbligatorio e va **dato dall'app**: i provider lo registrano.
- Un parser che si aspetta `AiResponse.body` non nullo si rompe su un 204 o un corpo vuoto (`body == null`).
- Non tenere un `Flow` di `postJsonStream` raccolto due volte: ogni raccolta apre una connessione.

## `AiError`, `RateLimitInfo`, `BadReason`, `AiErrorMapper`

**Cos'e'.** Gli errori di un provider **ridotti a quelli su cui l'orchestratore decide**: aspettare, passare a un altro provider, riprovare, o dirlo all'utente. Il messaggio grezzo resta per la diagnostica; la frase per l'utente la sceglie la UI in base al **tipo**.
`AiErrorMapper.map(code, headers, body)` e' puro: si prova sul computer con i corpi veri dei tre provider (fixture nei test).

**I tipi** (tutti `AiError`, una classe sigillata; ognuno con `httpCode` e `providerMessage` dalla 2.9.0).

| tipo | quando |
|---|---|
| `AiError.Unauthorized` | 401/403 (non di moderazione), o il 400 di Gemini «API key not valid» (`api key` / `api_key` nel messaggio): una chiave sbagliata non si maschera con un ripiego |
| `AiError.RateLimited(retryAfterSec, rateLimit, freeModelCap)` | 429; `freeModelCap` per il tetto giornaliero dei modelli gratuiti di OpenRouter (merita una frase sua) |
| `AiError.Server(code)` | 5xx, 408, e qualunque risposta non 2xx senza una categoria migliore |
| `AiError.BadRequest(code, reason)` | gli altri 4xx e i rifiuti dentro un 200; `reason` e' un `BadReason`. Dalla 4.0 (F9.10g) `failedGeneration`: per un `tool_use_failed`, la chiamata che il modello aveva scritto (`failed_generation` di Groq, anche dentro `metadata.raw` di OpenRouter), corta e senza chiavi |
| `AiError.Network`, `AiError.Timeout` | eccezioni di rete / di lettura |
| `AiError.Parse` | un 2xx che non si capisce: JSON rotto, struttura inattesa |

**`BadReason`** (2.9.0): `GENERIC`, `TOOL_USE_FAILED` (Groq: il modello ha scritto una tool call che il server non legge; **un'altra estrazione di solito va**), `MODEL_UNAVAILABLE` (ritirato, rinominato, senza endpoint per questa chiave), `CONTEXT_TOO_LONG` (non ci sta: contesto o tetto per richiesta di Groq), `BLOCKED` (contenuto bloccato).
Un 400 non e' una cosa sola: prima erano tutti «il servizio ha risposto con un errore» e la domanda finiva li'. La tabella di cosa fa ognuno e' in [ai-orchestrator.md](ai-orchestrator.md).

**Come si legge un 4xx** (`badReason`, in ordine): `tool_use_failed` (nel codice, tipo, stato o testo) -> `TOOL_USE_FAILED`; 413, `context_length_exceeded` o una delle frasi note («maximum context length», «prompt is too long», «request too large», ...) -> `CONTEXT_TOO_LONG`;
codice `model_decommissioned`/`model_not_found`, o 404 con «model» nel testo, o le frasi note («is not found for api version», «no endpoints found», «is not a valid model id», «has been decommissioned», ...) -> `MODEL_UNAVAILABLE`; altrimenti `GENERIC`.
Si guarda **tutto** perche' nessuno promette niente: `error.code` (Groq una parola, Gemini e OpenRouter un numero), `error.type`, `error.status` (Gemini), il messaggio, e `error.metadata.raw` di OpenRouter (l'errore del fornitore a valle).
Il 403 della **moderazione** di OpenRouter (`flagged`/`moderation`/`metadata.reasons`) e' `BLOCKED`, non una chiave sbagliata; **«No endpoints found matching your data policy» e' `MODEL_UNAVAILABLE`** (e' cio' che dava `OpenRouterDataPolicy.DENY` imposto sempre).

**`inBandError`.** Un errore arrivato **dentro un 200** (Groq manda cosi' il suo `tool_use_failed`, a stream gia' aperto; Gemini/OpenRouter un `error` nel corpo): quelli che si sanno leggere sono un `BadRequest` col loro `BadReason`, gli altri restano un `Server` (cioe' una riprova).

**`retry-after`** (`parseRetryAfter`), in ordine di fiducia: header `retry-after` (secondi o data HTTP RFC 1123); `RetryInfo.retryDelay` nei dettagli di Gemini («37s»); la frase di Groq «try again in 7.66s». `parseDuration` capisce `1h2m3.5s`, `250ms`, `2m59.56s`.
**`RateLimitInfo`** (`x-ratelimit-limit-requests`, `remaining-requests`, `limit-tokens`, `remaining-tokens`, `reset-*`): tutto opzionale, **Gemini non ne manda nessuno**; il reset di Groq e' una durata, quello di OpenRouter un timestamp in millisecondi (> 10^12) che diventa «secondi da adesso».

**`providerMessage` e `shorten`.** `AiErrorMapper.shorten` ripulisce un testo del provider: una riga sola, al massimo `AiErrorMapper.PROVIDER_MESSAGE_CHARS` (300) caratteri, **senza chiavi** (forme note: `AIza...`, `gsk_...`, `sk-...`, `Bearer ...`). Un messaggio d'errore non dovrebbe mai contenerne, ma qualche servizio ripete meta' della chiave sbagliata, e quel testo finisce in uno screenshot.
`providerDetails` aggiunge il codice o lo stato del provider davanti (`tool_use_failed: ...`) e l'errore a valle di OpenRouter fra parentesi.

**Trappole.**
- **Un `when` esaustivo dell'app su `AiError`/`BadReason`** va completato se ne arrivano di nuovi (la classe e' sigillata).
- `shorten` toglie le **forme note** di chiave: una chiave di un provider nuovo con un'altra forma passa. Non mettere mai in una UI il `message` grezzo di un `AiError`; `providerMessage` e' quello pulito.
- `BadRequest(200, ...)`: un `httpCode` 200 significa «l'errore e' arrivato dentro un flusso gia' aperto», non un successo.
- L'ordine `tool_use_failed` > contesto > modello sparito conta: un messaggio che nomina un parametro dello schema di un tool non e' un modello sparito.

## `SseParser`, `Json`, `MultipartBody`

- **`SseParser`**: parser di Server-Sent Events riga per riga, come dice la specifica. Le righe `data:` di un evento si accumulano (unite da newline), una riga vuota lo chiude (`feed` ritorna il payload), i commenti (`: OPENROUTER PROCESSING`, i keep-alive di Groq) e i campi `event:`/`id:`/`retry:` si ignorano, un solo spazio dopo i due punti si toglie, il `\r` finale non entra. Una istanza **per stream**; `flush()` recupera un ultimo evento non terminato.
- **`Json.kt`** (`JsonElement?.get(key)`, `at(index)`, `asArray()`, `double()`, `string()`): navigazione senza modelli, **ogni campo mancante e' un `null` che il chiamante decide come trattare**. I provider cambiano forma spesso e senza annunciarlo (un campo in piu', uno che diventa nullo, un dialetto diverso): con modelli tipizzati ogni scostamento sarebbe un crash.
  `string()` ritorna il contenuto di **qualunque** primitiva (anche un numero).
- **`MultipartBody.build(fields, fileFieldName, fileName, fileMime, boundary)`**: il corpo `multipart/form-data` a mano — campi e intestazione del file in un **preludio**, chiusura in un **epilogo**, file nel mezzo copiato a flusso — cosi' `Content-Length` e' esatto (`Parts.contentLength(fileBytes)`). Il boundary di serie e' `----FluidEngine<nanoTime>` (non porta il nome di nessuna app); un campo che contiene il boundary e' **rifiutato** (`require`).

## `SpeechCapture`, `PcmSource`, `AndroidPcmSource`, `WavWriter`

**Cos'e'.** La cattura vocale con **rilevamento del silenzio**, su `AudioRecord` (non `MediaRecorder`, che da' solo un picco senza campioni e non si puo' rifilare). PCM 16 kHz mono in frame da 20 ms: dagli stessi frame escono il livello per l'aureola e la decisione di fermarsi.
Il WAV si scrive **una volta alla fine**, gia' tagliato all'ultima parola piu' un margine. `PcmSource` e' l'**unico punto Android** della cattura (un microfono che da' campioni): la logica (VAD, taratura, durata) e' pura e si prova con un microfono finto.

**Firma essenziale.**

```kotlin
class SpeechCapture(source: PcmSource, config: VadConfig = VadConfig(), clock: () -> Long = System::currentTimeMillis) {
  fun record(target: File): Flow<Event>        // freddo: parte all'iscrizione
  fun stopNow()                                 // tocco: chiude la cattura al prossimo frame
  sealed interface Event { Level(level, speaking, elapsedMillis); SpeechStarted; Finished(file, durationMillis, reason); Empty(reason); Failed(cause) }
  enum class EndReason { SILENCE, MAX_DURATION, MANUAL }
  enum class EmptyReason { NOTHING_HEARD, TOO_SHORT }
}
interface PcmSource { fun start(sampleRate: Int): Boolean; fun read(frame: ShortArray): Int; fun stop(); val failure: MicrophoneFailure }
enum class MicrophoneFailure { UNAVAILABLE, BUSY, LOST, UNKNOWN }          // MicrophoneException(failure, message)
```

**Uso (la voce di un'app: dal microfono alla domanda).**

```kotlin
// prima: il permesso RECORD_AUDIO lo controlla l'app (onboarding o impostazioni, mai a sorpresa)
val capture = SpeechCapture(AndroidPcmSource(context))
val transcriber = Transcriber { factory.ordered(ProviderFactory.Kind.STT) }
val hint = Transcriber.hint("Domande su un'app di elementi:", elementNames)

capture.record(File(context.cacheDir, "ai/domanda.wav")).collect { e ->
  when (e) {
    is SpeechCapture.Event.Level -> micLevel.value = MicLevel(e.level, e.speaking)        // un flusso a parte: 50 volte al secondo
    SpeechCapture.Event.SpeechStarted -> Unit
    is SpeechCapture.Event.Finished -> {
      state.value = AssistantState.Transcribing
      val text = try { transcriber.transcribe(e.file, "it", hint).text }
        catch (x: AiError) { state.value = fail(AssistantFailure.of(x, other = FailureKind.TRANSCRIPTION)); return@collect }
      ask(text)                                                                              // mode = AskMode.VOICE
    }
    is SpeechCapture.Event.Empty -> state.value = AssistantState.HeardNothing
    is SpeechCapture.Event.Failed -> state.value = micFailed(e.cause)                        // MicrophoneException.failure -> FailureKind.MICROPHONE
  }
}
// Tocco sul tasto: capture.stopNow()
```

**Comportamento (numeri veri di `SpeechCapture.VadConfig`).**
- **Calibrazione** (primi 300 ms): il pavimento del rumore e' la **mediana** degli RMS (non il minimo: i primi frame dopo `startRecording` sono quasi vuoti e il pavimento crollava al valore piu' basso), tenuta fra 60 (`minFloor`) e 300 (`maxCalibratedFloor`: oltre non e' piu' un fondo ma qualcuno che parla). Poi **insegue il rumore, non la voce**: scende in fretta sui frame quieti, sale piano, e solo finche' non e' iniziato il parlato.
- **Soglia d'ingresso** = `max(pavimento x 2.5, speechFloorRms = 180)` (~ -45 dBFS: sotto restano respiro, ventole, fruscio). **Isteresi**: chi parla resta «parlato» fino a 0.6 della soglia (senza, le vocali deboli e le pause spezzano il parlato in coriandoli). Il parlato comincia dopo **3 frame** consecutivi sopra soglia.
- **Fine**: **1200 ms** di silenzio dopo l'ultimo parlato (`endSilenceMillis`), oppure **30 s** (`maxDurationMillis`), oppure `stopNow`. `Finished` e' valido solo se il parlato dura >= **300 ms** (`minSpeechMillis`) e la registrazione >= **600 ms** (`minTotalMillis`), altrimenti `Empty(TOO_SHORT)`. Il WAV tiene **300 ms** di coda dopo l'ultima parola (`tailKeepMillis`).
  La durata minima **non** e' una condizione per fermarsi (con la durata minima li' dentro una frase breve non fermava mai la cattura): il silenzio ferma, la durata giudica dopo.
- **Fermata a mano** senza parlato rilevato: se l'audio c'e' (registrazione >= 600 ms e picco >= `max(pavimento x 1.5, 180 x 0.6)`) si **tiene tutto** (voce bassa, stanza rumorosa); altrimenti `Empty(NOTHING_HEARD)`. Buttare l'audio e dire «non ho sentito niente» e' il modo peggiore di sbagliare ed e' cio' che faceva la prima versione.
- **`Level`**: 0..1 su una scala da -60 dBFS (0) a 0 dBFS (1), un evento per frame (50 al secondo). **Non metterlo nello `StateFlow<AssistantState>`**: ricomponeva tutto l'overlay a ogni frame audio (e faceva ripartire gli effetti che fermavano la voce di sistema); sta in un flusso a parte che legge solo l'aureola (`MicLevel`).
- **Microfono**: `start` falso -> `Event.Failed(MicrophoneException(source.failure))`; `read < 0` idem; una **raffica di letture vuote** (25 di fila, ~mezzo secondo) -> `MicrophoneFailure.LOST` (il microfono non c'e' piu' o se l'e' preso qualcun altro); un frame vuoto ogni tanto non e' un guasto.
  `MicrophoneFailure`: `UNAVAILABLE` (non esiste/non si inizializza), `BUSY` (non parte: una chiamata, un registratore, un assistente di sistema; o `ERROR_INVALID_OPERATION` in lettura), `LOST` (`ERROR_DEAD_OBJECT`), `UNKNOWN`. Sono casi diversi con **rimedi diversi**: la UI li distingue.
- **Cancellazione**: `record` e' freddo e la cancellazione ferma il microfono (`finally { source.stop() }`) e **non scrive niente**.
- **`AndroidPcmSource(context)`**: sorgente `VOICE_RECOGNITION` (l'OEM la tara per il parlato), `NoiseSuppressor` e `AutomaticGainControl` dove ci sono, thread di lettura a priorita' `URGENT_AUDIO` **ripristinata in `stop`** (e' un thread del pool IO), buffer `max(minimo, sampleRate x 2)` byte. Con un `Context` chiede il **fuoco audio** (`AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`): senza, una musica in riproduzione continua a suonare dentro al microfono e la domanda finisce nel mezzo di una canzone; con il fuoco il sistema abbassa o mette in pausa l'altra app e poi la restituisce.
- **`WavWriter`**: WAV PCM 16 bit mono, intestazione di 44 byte **little-endian** (`WavWriter.header`, `write`): mai `DataOutputStream`, che e' big-endian.

**Trappole.**
- **`stopNow()` prima che il flusso sia raccolto si perde**: `record` azzera la richiesta di stop all'inizio della raccolta. Il tocco sul tasto che arriva fra la creazione del flusso e la sua raccolta non ferma niente.
- **Le soglie sono state rifatte il 2026-09-03** dopo la prima prova su un telefono vero, dove la voce non veniva mai riconosciuta: la versione precedente chiedeva -34 dBFS (RMS 655), cioe' una voce alzata a pochi centimetri dal microfono; una persona a mezzo metro sta fra 100 e 250 di RMS. Prima di toccare i numeri di `VadConfig`, provare su un telefono vero in una stanza vera.
- `AndroidPcmSource` **presume il permesso concesso**: se manca, `AudioRecord` non si inizializza e si vede `UNAVAILABLE`. `RECORD_AUDIO` **lo dichiara l'app** nel suo manifest (dalla F8.40: prima arrivava col modulo, anche nelle app che non ascoltano): `<uses-permission android:name="android.permission.RECORD_AUDIO" />`. Senza, Android lo nega subito e la sorgente resta `UNAVAILABLE`. Il permesso a runtime si chiede dall'onboarding o dalle impostazioni, **mai a sorpresa**.
- Senza `Context` (`AndroidPcmSource()`) niente fuoco audio.
- `Event.Finished.file` e' il `target` che si e' passato: si **cancella** dopo la trascrizione (e' la voce dell'utente).

## `Transcriber`

La trascrizione segue l'ordine della voce (`ProviderFactory.Kind.STT`). Solo la dettatura ha riserve. Per la dettatura si suggerisce la lingua dell'app. Con lingua nulla il servizio rileva quella del parlato.

**Firma essenziale.**

```kotlin
class Transcriber(providers: suspend () -> List<ReadyProvider>) {
  suspend fun transcribe(audio: File, language: String?, hint: String?): Transcription
  suspend fun dictate(audio: File, language: String?, hint: String?,
    timestamps: TranscriptionTiming = TranscriptionTiming.NONE, mime: String = "audio/wav"): Transcription
  suspend fun transcribe(audio: File, language: String?, hint: String?,
    timestamps: TranscriptionTiming = TranscriptionTiming.NONE, mime: String = "audio/wav"): Transcription
  companion object { fun hint(domainHint: String, vocabulary: List<String>, maxWords: Int = MAX_HINT_WORDS): String }
}
```

**Comportamento.**
- La lista vuota dà `AiError.Unauthorized`. Per la dettatura storica a tre argomenti o `dictate`, la riserva copre
  rete, timeout, quota, errore del server e modello indisponibile. Dinieghi, cancellazioni, chiave rifiutata, blocchi,
  formato o lingua rifiutati e risposte illeggibili fermano il giro. Un testo esplicitamente vuoto può indicare silenzio.
- **`ProviderAdmissionDenied` estende intenzionalmente `CancellationException` (P-31c / P-37):** un diniego di
  fatturazione (`key_billing`) o di selezione (`selection_changed`) non viene mangiato come failover silenzioso verso
  altri provider cloud. I chiamanti che hanno `catch (e: CancellationException) { throw e }` e vogliono gestire
  `key_billing` (ad esempio chiedere lo stato della chiave o ripiegare su STT locale/Android nella dettatura breve)
  devono intercettare `ProviderAdmissionDenied` **prima** di `CancellationException`.
- **Il servizio che ha negato** (R39 · P-88): `ProviderAdmissionDenied.provider` e' il `ProviderId` del servizio che ha detto no
  (nullo se non si sa), per i log multi-servizio di `DualSttEngine`. `Transcriber` lo mette da se' se chi ha lanciato il diniego
  non lo sapeva (il servizio che stava interrogando), e il giro si ferma come prima: il servizio dopo non parte. Scheda
  [ai-provider.md](ai-provider.md).
- Per i lavori lunghi passare `timestamps` a `transcribe`, anche `NONE`, oppure usare direttamente il provider con
  `TranscribeOptions(..., longJob = true)`. Un solo tentativo per pezzo, anche in caso di errore o disponibilità di
  budget. La scelta di riprovare spetta all'ospite. Per segnalare la partenza al ponte installare
  `ProviderTransportStart` secondo [P-37](ai-provider.md).
- `Transcription.transcript` conserva la risposta completa con segmenti e consumi. `model` usa il modello servito se indicato.
  Con Mistral l'ordine della voce include anche `voxtral-mini-transcribe-3`. La chat conserva l'ordine a tre.
- **`Transcriber.hint(domainHint, vocabulary, maxWords)`**: una frase sul dominio dell'app («Domande su un'app di elementi:») piu' i nomi propri che l'utente potrebbe dire (al massimo `maxWords`, di serie `Transcriber.MAX_HINT_WORDS` = 20, parametro dalla 3.0.0; i vuoti non contano), troncata a `Transcriber.HINT_MAX_CHARS` (800: il prompt di Whisper vale al massimo 224 token). Senza nomi resta la frase.
  Il suggerimento passa come `prompt` per Groq, `prompt` o `keyterms` secondo il catalogo OpenRouter, `context_bias` per Mistral, vocabolario senza tempi per Gemini Transcribe e contesto testuale per Flash.
- Il failure della trascrizione si traduce con `AssistantFailure.of(e, other = FailureKind.TRANSCRIPTION)`: la stessa tabella di una domanda scritta (chiave, limite, rete, tempo, servizio, contenuto bloccato, modello sparito), invece di «non sono riuscito a capire l'audio» per ogni guasto — su un treno senza campo l'audio era perfetto e il guasto era la rete.

**Trappole.** Il `domainHint` e' per **il modello di trascrizione**, non per l'utente: nomi propri e vocabolario del dominio, non una frase cortese. Il `Transcription.text` puo' essere vuoto (silenzio che il rilevatore ha lasciato passare): l'app decide se e' `HeardNothing`.

## Token, costanti, Defaults

| costante | valore |
|---|---|
| `KeystoreCipher.DEFAULT_ALIAS` | `fluidengine.ai` |
| `AiKeyVerifier.DAY_MILLIS` | 24 ore (rinfresco dei cataloghi) |
| `AiHttp` default | connessione 10 s, lettura 60 s, silenzio in stream 45 s |
| `AiErrorMapper.PROVIDER_MESSAGE_CHARS` | 300 |
| `AiError.BLOCKED_PREFIX` | `bloccato` (la convenzione di prima del 2.9.0: un messaggio che comincia cosi' vale `BadReason.BLOCKED`) |
| `Transcriber.HINT_MAX_CHARS` / `MAX_HINT_WORDS` | 800 / 20 |
| `GroqProvider.PROMPT_MAX_CHARS` | 800 |
| `SpeechCapture.VadConfig` | 16 kHz, frame 20 ms, calibrazione 300 ms, x2.5, soglia 180, pavimento 60..300 (inseguito fino a 2000), isteresi 0.6, 3 frame, silenzio finale 1200 ms, massimo 30 s, parlato minimo 300 ms, totale minimo 600 ms, coda 300 ms |
| `SpeechCapture` letture vuote | 25 di fila = `LOST` |

## Cosa e' verificato dai test

- `AiKeyStoreTest`: salvare la **prima** chiave non esplode; una chiave nuova cancella la verifica della vecchia; togliere una chiave assente e' tranquillo; una chiave che il Keystore non legge piu' manca per chi guarda ma resta sul disco, e torna se il Keystore risponde.
- `AiSettingsDefaultsTest`: i default di serie sono quelli di sempre; un valore assente vale il default dell'app e uno scritto vale la scelta (anche se uguale al default); `enableIfNeverChosen` accende una volta sola e non fa tornare acceso chi ha spento; leggere i default non scrive; un file di impostazioni o di chiavi **corrotto** riparte e si puo' riscrivere; `AiDataStores.open` e il costruttore da un `DataStore` gia' aperto.
- `AiSettingsStoreTest`: l'ordine salvato accoda i provider che non nomina; i default dei modelli seguono le decisioni di prodotto e il profondo viene dal catalogo.
- `AvoidListTest` e `GroqReconcileTest`: la lista da evitare, una scelta su un modello da evitare che si sostituisce al riallineamento (anche con il catalogo fresco, anche senza client), il default di Groq ritirato che si sostituisce, il router di Groq senza candidati che cade sulla chat, `markUnavailable` che esclude un modello che il catalogo elenca ancora. F9.10j: il router di serie e' fra i modelli che Groq offriva il 29/11/2026, e col catalogo di quel giorno il riallineamento non scrive niente. `OpenRouterFreeRouterTest` (F9.10j): col pezzo dell'elenco pubblico di OpenRouter del 29/11 la chat senza scelta e' `openrouter/free`, il profondo Nemotron 3 Ultra, il router Gemma 4 26B; una scelta sul MiniMax gratuito sparito passa al router; una scelta ancora valida (anche se era automatica) resta.
- `AiErrorMapperTest`: `retry-after` da header, da frase di Groq, da `RetryInfo` di Gemini; il tetto giornaliero dei gratuiti; la chiave sbagliata in tutte le forme; `tool_use_failed`, modello sparito, contesto troppo lungo (413 compreso) nei tre dialetti; la moderazione che non e' una chiave sbagliata; i dettagli corti e senza chiavi; un errore dentro uno stream aperto.
- `AiHttpServerTest` (server locale): corpo e header, 429 con `Retry-After`, stream evento per evento fino a `[DONE]`, header prima del primo evento, **la cancellazione chiude la connessione dal lato del server**, il timeout per lettura di un server muto, il multipart, un 200 non JSON come `Parse`. `StreamTimeoutTest`: il timeout lungo vs corto, il timeout della richiesta fino alla socket.
- `SseParserTest`, `MultipartBodyTest`: eventi, commenti, righe multiple, `\r` finale, flush; preludio ed epilogo, boundary nei campi rifiutato.
- `SpeechCaptureTest` (microfono finto): una frase e poi silenzio con WAV tagliato, il livello che segue la voce, una frase troppo breve, fermata a mano senza parlato, **voce bassa fermata a mano non si butta**, il tetto di durata, la stanza rumorosa, il solo rumore di fondo, i guasti del microfono con il perche', la cancellazione, l'intestazione WAV little-endian.
- `SmallPartsTest`: «un'altra riga omessa» al singolare, il boundary senza nome d'app, `Transcriber.hint` (venti nomi di serie, parametro, vuoti, tetto).
- `F8p23VaultAndroidTest` (Robolectric, nella galleria, con un fornitore «AndroidKeyStore» finto): le chiavi scritte dal `KeystoreCipher` della 3.x si riaprono col nuovo e viceversa, anche con un alias dell'app; `AiKeyStore` le rilegge dal suo DataStore; una chiave nuova nasce in StrongBox quando c'è.
- **Non coperto**: `KeystoreCipher` su un telefono vero; `AndroidPcmSource` (richiede un dispositivo: fuoco audio, priorita' del thread, soppressore di rumore); le chiamate vere ai tre servizi.

## Dove guardare

Radice: `engine-ai/src/main/kotlin/dev/antigravity/fluidengine/ai/`.

| file | cosa c'e' dentro |
|---|---|
| `keys/AiKeyStore.kt`, `keys/SecretCipher.kt` | `AiKeyStore`, `KeyState`; `SecretCipher`, `KeystoreCipher` |
| `keys/AiKeyBilling.kt` | R38 · P-31c: `AiKeyBilling`, `AiKeyUse`, `AiKeyCost` (la regola sta in `AiFreeOnly`, `keys/AiModelStyle.kt`) |
| `keys/AiSettingsStore.kt` | `AiSettingsStore`, `AiSettings`, `AiSettingsDefaults`, `AiDefaults`, `ThinkingLevel` |
| `keys/AiDataStores.kt` | apertura dei DataStore con la corruzione gestita |
| `keys/AiKeyVerifier.kt` | `AiKeyVerifier` (verify, reconcile, refreshIfStale, markUnavailable), `ModelCatalogStore`, `VerifyResult` |
| `net/AiHttp.kt` | `AiHttp`, `AiResponse`: POST JSON, SSE, multipart, GET |
| `net/AiError.kt`, `net/AiErrorMapper.kt` | `AiError`, `BadReason`, `RateLimitInfo`; la traduzione da HTTP a tipo |
| `net/SseParser.kt`, `net/Json.kt`, `net/MultipartBody.kt` | gli helper |
| `speech/SpeechCapture.kt` | `SpeechCapture`, `VadConfig`, `PcmSource`, `MicrophoneFailure`, `WavWriter` |
| `speech/AndroidPcmSource.kt` | l'`AudioRecord` vero, fuoco audio, soppressore di rumore |
| `speech/Transcriber.kt` | `Transcriber`, `Transcription`, `hint` |

Altre schede: provider e modelli in [ai-provider.md](ai-provider.md); orchestratore, tool e conferme in [ai-orchestrator.md](ai-orchestrator.md); l'interfaccia in [ai-ui.md](ai-ui.md); i tool federati in [ai-bridge.md](ai-bridge.md); le regole trasversali in [`../regole.md`](../regole.md).

## Lo stile di Aria nelle impostazioni (4.0, F9.12)

`AiSettings.modelStyle` (`AiModelStyleChoice`: `style`, `freeOnly`, `mediaOften`, `chosenAtMillis`, `tipShown`) dice lo stile scelto, le due risposte
della scelta guidata, **se la persona ha mai scelto** (`chosen`) e se il consiglio in chat e' gia' comparso. Le chiavi stanno nel file `ai`
(`model_style`, `model_style_free_only`, `model_style_media`, `model_style_chosen_at`, `model_tip_shown`).
Con la preferenza «Solo modelli gratuiti» assente, chi aggiorna con modelli OpenRouter salvati per chat, domande difficili, router o riserve
conserva quei modelli. Una nuova configurazione parte coi gratuiti. La verifica della chiave fissa il valore prima di salvare le sue scelte
automatiche. Una scelta esplicita dell'interruttore ha sempre la precedenza. `AiSettingsStore.applyModelStyle(choice, catalogues, providers)` scrive per ogni servizio i modelli del piano (`AiModelStyles.plan`): la chat
e il router di serie di Groq non si salvano (come la verifica), il profondo si salva sempre (anche quando e' la chat, perche' il riallineamento non lo
cambi). Poi il ragionamento dello stile e la scelta. `setModelStyle(choice)` salva solo la scelta. Dopo la verifica di una chiave nuova, se la persona
aveva gia' scelto, l'app riapplica lo stile: la verifica sceglie i modelli di serie. Prove: `AiModelStylesTest`.

Per Gemini il piano usa Flash Lite di serie se presente, altrimenti la chat del piano, anche se
è disponibile soltanto Pro. `AiModelStyles.automaticRouter(settings, provider, catalogue)` indica
dove porterebbe il ripristino di «Automatico» con la chat corrente, anche se personalizzata.
`routerIsAutomatic` è vero con preferenza assente o con sostituto salvato dal motore.
`AiSettings.geminiRouterAutomatic` vale `true` per questo sostituto e `false` per una scelta
manuale, anche a parità di ID. Vale `null` se manca il modello salvato o la provenienza è
sconosciuta, come nei file G1. Con ID salvato e origine sconosciuta mostrare solo il nome.

La proprietà aggiuntiva partecipa all'uguaglianza e alla notifica dei cambiamenti. Il catalogo
generato mostra il costruttore primario interno a 18 parametri. Il costruttore pubblico
`AiSettings(...)` e la copia pubblica `copy(...)` mantengono i 17 parametri e i default
precedenti. Per la riflessione scegliere la firma desiderata. Una copia che sostituisce la mappa
`classifierModels` perde l'informazione sulla provenienza. Per registrare una scelta manuale
usare il setter del deposito.

**«Solo modelli gratuiti» vale nella richiesta** (R6-C2, review R6 W2 Sol 1). Il piano sceglie fra i gratuiti, e senza nessun gratuito utilizzabile
nel catalogo non ripiega sul flash a pagamento (`AiDefaults.OPENROUTER_CHAT_FALLBACK`): la chat del piano e' `null`. Ma il piano non basta, perche' le
scelte salvate prima restano. Per questo `ProviderFactory.build` applica il limite a ogni domanda (`AiFreeOnly.limit`): su OpenRouter con l'interruttore
acceso la chat, il profondo, il router e **le riserve** (`openRouterFallbacks`, che OpenRouter prova da solo quando il gratuito e' al limite) sono solo
gratuiti (`AiFreeOnly.isFree`: `:free`, il router dei gratuiti, o i prezzi a zero del catalogo). Un modello salvato a pagamento lascia il posto a quello
dello stile; il profondo e il router, senza un gratuito, li fa la chat; le riserve a pagamento restano salvate ma non partono (spento l'interruttore
tornano). Senza catalogo la chat di serie e' `openrouter/free`. **Senza nessun gratuito utilizzabile la domanda non parte**: finisce come al tetto del
giorno dei gratuiti (`AiError.RateLimited` con `freeModelCap`, l'attesa fino a mezzanotte UTC), quello che l'interruttore promette; con un altro servizio
verificato l'orchestratore passa a lui come per un 429. F8.122 ricontrolla il modello effettivo sia per la risposta intera sia per quella a flusso:
se l'app cambia il modello dopo aver costruito il servizio, una richiesta a pagamento viene fermata prima dell'invio.

Con F8.138 la voce usa il modello salvato se il catalogo STT lo dichiara gratuito, altrimenti sceglie il primo gratuito del catalogo.
`ReadyProvider.sttModel` è `null` se manca una scelta gratuita. `ProviderFactory.ordered(Kind.STT)` salta OpenRouter in quel caso
e mantiene l'ordine degli altri servizi. I vecchi cataloghi su disco richiedono un aggiornamento per attestare il prezzo della voce.
Prima della richiesta il provider controlla anche il modello passato direttamente a `transcribe`. Una richiesta con `webSearch = true`
riceve lo stesso errore `freeModelCap`, con il motivo esplicito, sia per la risposta intera sia per quella a flusso.

`forVerification` resta senza limite (legge catalogo e crediti, non fa domande).

## La fatturazione delle chiavi: `AiKeyBilling` (R38 · P-31c)

Per ogni chiave **Gemini e Groq** l'utente dice **una volta**, in «Chiavi» di PampAI, se ha la fatturazione attiva
(decisioni G3 e H5 del 9/12/2026). Quattro stati (`AiKeyBilling`, con l'`id` sul filo e nel deposito):

| stato | come ci si arriva | lavori lunghi (`AiKeyUse.LongJob`: trascrizione, P-36/P-37) | immagini (`AiKeyUse.Image`: P-33/P-32) | domande di Aria (`AiKeyUse.Chat`) |
|---|---|---|---|---|
| `Unknown` (`unknown`) | di serie, o una chiave nuova | `Ask`: la domanda la prima volta, prima di spendere (`key_billing`) | `Paid` (la regola di oggi) | `Free` (la regola di oggi) |
| `Free` (`free`) | «no» | `Free`, fino al tetto del giorno | `Unavailable` (Gemini non ha un livello gratuito per le immagini) | `Free` |
| `Billing` (`billing`) | «sì» | `Paid`: stima, tetto, conferma | `Paid` | `Free` |
| `BillingAssumed` (`billing_assumed`) | «Non lo so» (H5) | `Paid`, finché l'utente non lo dice | `Paid` | `Free` |

**Una regola sola.** `AiFreeOnly.countsAsPaid(provider, billing)` (vero, falso, o null se non si sa o su OpenRouter) e,
sopra, `AiFreeOnly.cost(provider, billing, use, modelFree = null)` → `AiKeyCost` (`Free`, `Paid`, `Ask`, `Unavailable`) e
`AiFreeOnly.admits(settings, provider, billing, use, modelFree = null)`: con «Solo modelli gratuiti» acceso passano `Free`
e `Ask` (la risposta decide prima di spendere; una chiave che conta a pagamento lascia il posto ad altri servizi gratuiti),
spento passa tutto tranne `Unavailable`. La [trascrizione e le immagini](ai-provider.md) usano queste, così la stessa
chiave ha la stessa risposta. Su **OpenRouter** il prezzo è del modello: lo stato non conta, e `modelFree` decide (`true` →
`Free`; falso o non detto → `Paid`). Su Gemini `modelFree = true` fa gratuita un'immagine con una chiave `free` solo per un
modello dell'elenco esplicito dei gratuiti (oggi vuoto).

**Dove sta.** Nel deposito delle chiavi (`AiKeyStore`, accanto alla chiave cifrata: `billing_<servizio>` con l'impronta della
chiave a cui è stata data), così una chiave nuova lo fa decadere da sé. `ReadyProvider.billing` lo porta a chi sceglie il servizio (`ProviderFactory.build`). Le domande di
Aria non cambiano: lo stato serve ai lavori lunghi e alle immagini dei pacchetti dopo.

**Compatibilità.** `ReadyProvider` ha un campo in coda (`billing = AiKeyBilling.Unknown`); il costruttore e la `copy` della
R37 restano nel bytecode (`@Deprecated(level = HIDDEN)`). `AiKeyBilling`, `AiKeyUse` e `AiKeyCost` sono nuovi. Prove:
`R38P31cKeyBillingTest` (con le reti `R6c2FreeOnlyTest` e `OpenRouterFreeRouterTest`).
Prove: `R6c2FreeOnlyTest`.
