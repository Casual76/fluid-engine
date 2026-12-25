<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/moduli/storage.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# engine-storage

Tutto cio' che **l'engine stesso** ricorda fra due avvii, in **un solo DataStore** (`fluid_engine`): le impostazioni d'aspetto che il design
system legge (`EngineSettingsStore`) e l'ultima copia del manifest remoto (`EngineConfigCache`). Pacchetto
`dev.antigravity.fluidengine.storage`, un solo file sorgente (`EngineStore.kt`).

E' un modulo **piccolo e sostituibile**. Un'app che ha gia' un suo modello di impostazioni non ne ha bisogno per il tema: mappa il proprio
modello su `EngineSettings` ([foundation](foundation.md)) e basta. `engine-config` invece lo richiede, perche' la cache del manifest sta qui.
Modello mentale: **le preferenze dell'app sono dell'app, quelle dell'engine sono dell'engine** — due file diversi, cosi' l'engine puo'
cancellare, migrare o azzerare il suo senza toccare una sola preferenza dell'app, e per questo un aggiornamento dell'engine e' sicuro.

Catalogo completo delle firme: [`../api/storage.md`](../api/storage.md).

## Scegliere in fretta

| ho bisogno di… | uso |
|---|---|
| tema, accento, aptica salvati per una **app nuova** | `EngineSettingsStore` |
| tema, accento, aptica in un'app che **ha gia'** le sue impostazioni | niente: `map { }` del tuo flow su `EngineSettings` |
| leggere le impostazioni una volta, fuori da una schermata | `EngineSettingsStore.current()` |
| il primo fotogramma giusto dopo la morte del processo (una tastiera, una finestra che compare da sola) | `store.lastKnown() ?: EngineSettings()` come valore iniziale, poi `store.settings` (F8.72) |
| cambiare un solo campo | un setter (`setThemeMode`, `setCustomAccent`, …) o `update { it.copy(...) }` |
| la sezione Aspetto con Pampa Store: il tocco cambia solo quest'app, «Torna a seguire Pampa Store» (F8.78) | `updateFromApp(shown, next)`, `followShared()`, `appearanceOrigin` ([impostazioni](../componenti/impostazioni.md), «Con Pampa Store») |
| le stesse regole in un'app che salva le impostazioni da sé | `EngineLocalAppearance(own, local)`: `shown`, `change`, `followShared`, `origin` (F8.78) |
| la copia del manifest per la config remota | `EngineConfigCache` (la crea chi costruisce `EngineRemoteConfig`, non la leggi tu) |
| salvare **altre** preferenze dell'app | il tuo DataStore, con un **nome diverso** da `fluid_engine` |
| un database, un file, una cache d'immagini | non e' compito di questo modulo |
| ricordare il benvenuto visto e i permessi gia' chiesti (F8.11) | `EngineFirstUseStore(context)`, passata a `engine-ui` con `LocalFluidFirstUseMemory` |
| un nome stabile per questa installazione (il dispositivo nell'orologio della sincronizzazione, F8.21) | `EngineInstallId.get(context)` |

## `EngineFirstUseStore` (F8.11, 4.0)

La memoria della prima volta: implementa `FluidFirstUseMemory` di `engine-foundation` sullo stesso DataStore `fluid_engine`,
con le chiavi sotto `first_use.` (quelle di `FluidFirstUseKeys`: la versione per cui il benvenuto e' stato mostrato, «chiesto» e
«spiegato» per ogni permesso). Android non distingue un permesso «mai chiesto» da uno «negato per sempre»: lo distingue questa
memoria. Un'app che cancella le sue preferenze non rivede il benvenuto, perche' il file e' dell'engine.

```kotlin
val firstUse = remember { EngineFirstUseStore(applicationContext) }
CompositionLocalProvider(LocalFluidFirstUseMemory provides firstUse) { … }
```

Provata da `EngineFirstUseStoreTest` (un DataStore riaperto sullo stesso file rilegge i valori). La parte visibile:
[../componenti/prima-volta.md](../componenti/prima-volta.md).

## `EngineInstallId` (F8.21, 4.0)

L'identita' di questa installazione: sedici caratteri casuali (`a`–`z`, `2`–`7`), nati al primo uso e mai cambiati finche'
l'app resta installata. `engine-sync` la usa come nome del dispositivo nel suo orologio logico ([sync](sync.md)). Sta in un
file in `noBackupFilesDir`, **fuori dal backup automatico**: copiata su un telefono nuovo, due dispositivi avrebbero lo stesso
nome. La scrittura passa da un file temporaneo rinominato; un file rovinato si rifa'. Non e' un identificativo della persona.
`get` legge un file piccolo: meglio fuori dal thread principale. Provata da `EngineInstallIdTest`.

## `EngineSettingsStore`

**Cos'e'.** Persistenza delle sei impostazioni di `EngineSettings` su DataStore Preferences. Esiste perche' una nuova app abbia un selettore
di tema funzionante senza scrivere prima la persistenza.

**Firma essenziale.**

```kotlin
class EngineSettingsStore(context: Context) {           // F8.72: la sorgente comune si cerca quando serve
  constructor(context: Context, shared: EngineSharedAppearance?)   // la sorgente data a mano; null: nessuna
  val settings: Flow<EngineSettings>
  suspend fun current(): EngineSettings
  fun lastKnown(): EngineSettings?                     // F8.72: l'ultimo valore buono, letto subito
  suspend fun update(transform: (EngineSettings) -> EngineSettings)
  // F8.78 · le eccezioni locali (con Pampa Store)
  val localAppearance: Flow<EngineLocalAppearance>      // le impostazioni dell'app e le voci cambiate da sé
  val appearanceOrigin: Flow<EngineAppearanceOrigin?>   // chi decide ogni voce; null senza Store
  suspend fun updateFromApp(shown: EngineSettings, next: EngineSettings)
  suspend fun updateFromApp(transform: (EngineSettings) -> EngineSettings)
  suspend fun followShared(items: Set<EngineAppearanceItem> = EngineAppearanceItem.All)
  suspend fun setThemeMode(mode: ThemeMode)
  suspend fun setAccentMode(mode: AccentMode)
  suspend fun setCustomAccent(name: String)            // imposta anche accentMode = CUSTOM_PRESET
  suspend fun setDynamicColorEnabled(enabled: Boolean)
  suspend fun setAmoledEnabled(enabled: Boolean)
  suspend fun setHapticsEnabled(enabled: Boolean)      // dalla 1.19.0
}
```

**Uso.**

```kotlin
val store = EngineSettingsStore(context)
val settings by store.settings.collectAsStateWithLifecycle(EngineSettings())   // i default finche' il file non risponde

FluidTheme(settings = settings) { /* ... */ }
scope.launch { store.setThemeMode(ThemeMode.DARK) }
```

**Comportamento.**
- **Leggere non fa mai cadere chi raccoglie** (R39.5, E-321). `settings`, `sharedAppearance`, `ownSettings`, `localAppearance`,
  `appearanceOrigin` e `EngineConfigCache.cached` non lanciano. Un **file rovinato** (uno spegnimento a metà scrittura) va accanto come
  `fluid_engine.preferences_pb.rovinato-<ora>`, e si riparte dall'ultimo tema mostrato (`lastKnown()`) o da quello di serie: si perdono la
  copia del manifest, che si riscarica, e la memoria della prima volta. Un **errore che passa** lascia l'ultimo valore, o al primo colpo
  `lastKnown()`, e si riprova (da 250 ms a un minuto). Prima l'eccezione usciva dal `Flow` e l'app si chiudeva a ogni apertura: un `catch`
  messo dall'app per questo si può togliere. Le scritture (`update`, `updateFromApp`…) lanciano ancora se il disco non le prende.
- **Un file solo, per processo.** `Context.fluidEngineStore` e' una proprieta' di primo livello con una sola istanza per processo (`fluid_engine`):
  `EngineSettingsStore` e `EngineConfigCache` ne condividono la stessa istanza, quindi si possono costruire quanti oggetti si vuole.
- **`update` e' una lettura-modifica-scrittura atomica** (`edit`): legge il valore corrente, applica `transform`, scrive **tutti e sei** i campi
  in una sola transazione. Due `update` concorrenti non si perdono i campi a vicenda.
- **Tolleranza in lettura.** Un nome salvato che non indica piu' niente (una voce di enum tolta da un aggiornamento dell'engine) si risolve
  nel **default** invece di lanciare, perche' e' una lettura che l'utente non vede e non puo' correggere. Un campo assente vale il default di
  `EngineSettings()` (sistema, marchio, `"fluid"`, dinamico acceso, AMOLED spento, aptica accesa).
- Chiavi su disco (utili solo per leggere un backup o scrivere un test): `theme_mode`, `accent_mode`, `custom_accent_name`,
  `dynamic_color_enabled`, `amoled_enabled`, `haptics_enabled` (enum salvati per **nome**, non per ordinale: riordinare l'enum non rompe i dati).
- `settings` emette il valore corrente appena il file e' letto e poi a ogni scrittura; **non** ha `distinctUntilChanged`: DataStore emette a ogni
  modifica del file (anche di un'altra chiave), quindi chi non vuole ricomporre per niente lo aggiunge.
- **Costruirlo non costa niente** (4.0, F8.72, K-09.3 della Fluid Keyboard). Con `engine-account` fra le dipendenze `settings` mette sopra
  l'aspetto comune di Pampa Store (F10.8), e la sorgente si trova con `ServiceLoader`. Fino alla F8.72 la si cercava **nel costruttore**, e la
  si avviava subito: il cliente dello Store partiva a ogni avvio a freddo (cerca lo Store, ne controlla la firma, `negotiate`, `state`,
  `appearance`, la copia locale), e la ricerca dei servizi girava sul filo di chi costruiva, il principale in un `onCreate` (sulla tastiera
  41–53 ms dei 234–288 prima del primo fotogramma, sul Tab S9). Ora il costruttore non tocca niente: la sorgente si cerca e si avvia **la
  prima volta che si raccolgono** `settings` o `sharedAppearance`, una volta sola per oggetto, su `Dispatchers.IO`. Il tema comune arriva
  come prima (il primo valore di `settings` aspetta lo Store come prima). `EngineSettingsStore(context, shared)` usa la sorgente data a mano.
- **L'ultimo valore buono** (F8.72, n1 di Opus). Ogni valore di `settings` si scrive, fuori dal filo principale, in un file di preferenze di
  poche centinaia di byte (`fluid_engine_settings_hint`), con l'aspetto comune già sopra: quello che il tema ha dipinto. `lastKnown()` lo
  legge **subito**, in modo sincrono (la prima volta nel processo è la lettura di quel file), o `null` al primo avvio. Serve a chi disegna
  prima che `settings` risponda: dopo la morte del processo i valori di serie farebbero comparire per qualche fotogramma il tema, l'accento
  o la vibrazione sbagliati. È un'ipotesi (lo Store cambiato a processo morto la rende vecchia), mai una scrittura: `settings` la corregge
  appena arriva. Un file che non si legge dà `null`; un valore che non si capisce vale quello di serie.
- **Le eccezioni locali** (4.0, F8.78, M-92 di Pampa Mail, decisione D-81). Con lo Store, `updateFromApp(shown, next)` è il tocco nella
  sezione Aspetto: le voci che cambiano (`EngineAppearanceItem.changed`: tema, accento, vetro, testo, contrasto, movimento) passano nelle
  impostazioni dell'app e diventano **eccezioni locali**, che vincono sullo Store; le voci non toccate restano come sono nell'app, sotto lo
  Store (non si congela un valore dello Store nell'app). Nero assoluto e aptica cambiano nell'app e non sono eccezioni. `followShared(items)`
  toglie le eccezioni (di serie tutte) e non cambia le impostazioni dell'app. Le eccezioni stanno nello stesso file (chiave
  `local_appearance`, i nomi delle voci, **scritta solo se ce n'è almeno una**: un file senza eccezioni resta identico), si scrivono nella stessa
  transazione delle impostazioni, e `settings` e `lastKnown()` le hanno già dentro. Senza Store `updateFromApp` è `update` con `next`. `update`
  resta com'era: scrive l'app **senza** fare eccezioni. Le regole stanno in `EngineLocalAppearance` (pura), che un'app con un suo archivio
  (Pampa Mail, in `SharedPreferences`) usa uguale. Se la sorgente non dice lo strato entro un secondo, il tocco vale «senza Store».

```kotlin
// Una tastiera: il primo fotogramma con l'ultimo tema buono, poi quello vero.
val store = EngineSettingsStore(applicationContext)
var settings by mutableStateOf(store.lastKnown() ?: EngineSettings())
lifecycleScope.launch { store.settings.collect { settings = it } }
```

**Trappole.**
- **Un secondo DataStore con lo stesso nome nel tuo codice fa crollare l'app.** Se l'app dichiara a sua volta un `preferencesDataStore(name = "fluid_engine")`
  si ottiene «There are multiple DataStores active for the same file» appena entrambi vengono aperti. Il nome e' dell'engine.
- **Nessun gestore di corruzione.** Il DataStore e' creato senza `corruptionHandler`: se il file e' corrotto il flow lancia. Raro, ma qui non e' coperto
  (l'assistente, in `engine-ai`, ha il suo store che riparte da vuoto: non e' lo stesso file).
- `settings` non e' `StateFlow`: serve un valore iniziale quando lo si raccoglie in Compose (`EngineSettings()` e' il default giusto), o l'UI aspetta il disco.
- Scrivere un campo di `EngineSettings` che il tuo modello non ha **sovrascrive** quello salvato: se mappi i tuoi settings su `EngineSettings` *e* usi
  lo store, due fonti di verita' si pestano i piedi. Scegline una.

**Non usarlo quando.** L'app ha gia' un modello di impostazioni (le si mappa, non si duplicano); oppure serve salvare qualcosa che non e' d'aspetto.

**Versione.** Dalla 1.0; `hapticsEnabled`/`setHapticsEnabled` dalla 1.19.0; `hapticsStrength`/`setHapticsStrength` dalla F8.66 (K-04: la forza
dell'aptica, chiave `haptics_strength`, **scritta solo se diversa da 1** e riportata nei limiti di `EngineHapticsStrength` anche in lettura);
il costruttore che non cerca la sorgente e `lastKnown()` dalla F8.72; le eccezioni locali (`updateFromApp`, `followShared`,
`localAppearance`, `appearanceOrigin`, chiave `local_appearance`) dalla F8.78.

## `EngineConfigCache` e `CachedManifest`

**Cos'e'.** L'ultimo manifest letto, tenuto perche' l'app abbia una risposta **prima** che la rete ne abbia una. E' l'unico punto in cui il manifest
remoto tocca il disco. Lo usa `EngineRemoteConfig` ([config](config.md)); un'app non lo legge di norma.

**Firma essenziale.**

```kotlin
data class CachedManifest(val raw: String, val fetchedAtEpochMillis: Long)

class EngineConfigCache(private val context: Context) {
  val cached: Flow<CachedManifest?>                       // null finche' non c'e' mai stata una scrittura
  suspend fun store(raw: String, fetchedAtEpochMillis: Long)
}
```

**Comportamento.**
- **Salva il testo grezzo, non un oggetto.** L'interpretazione e' della versione dell'engine che sta girando: un modello decodificato e salvato andrebbe
  migrato a ogni cambio di schema, mentre rileggere il testo non costa niente e non puo' mai disaccordare con il codice che lo legge.
  Dopo un aggiornamento dell'engine, dunque, la cache **vecchia** viene riletta col parser **nuovo**: e' voluto.
- `store` scrive testo e istante in un'unica transazione; chiavi `engine_manifest_json` e `engine_manifest_fetched_at`.
- Se manca l'istante, `fetchedAtEpochMillis` vale `0` (cioe' «vecchissima»: `refreshIfStale` scarichera' subito).
- `store` **non valida**: chi la chiama ha gia' fatto il parse (lo fa `EngineRemoteConfig.refresh`, apposta *prima* di salvare, cosi' un download troncato
  non diventa la risposta valida per le sei ore dopo).

**Trappola.** Non scriverci a mano un JSON per «forzare» un flag in debug: sparisce al refresh successivo e aggira il parse. Per provare un flag usa un
`manifestUrl` di prova e un `applicationId` finto (vedi [config](config.md)).

## Token, costanti, Defaults

Nessun oggetto `Defaults`. Il nome del file DataStore e' `fluid_engine` (privato nel sorgente). I default delle impostazioni sono quelli di `EngineSettings()`.

## Cosa e' verificato dai test

`EngineFirstUseStoreTest` (F8.11): la memoria della prima volta resta su disco. F8.72, in `engine-account` (dove `ServiceLoader` trova
la sorgente vera): `F8p72SettingsStartupTest` (il costruttore non cerca e non avvia la sorgente, la sorgente parte fuori dal filo di chi
raccoglie e una volta sola, il tema dello Store arriva come prima), `F8p72SettingsHintTest` (l'ultimo valore buono, anche col comune sopra,
e i file rovinati) e `F8p72AvvioMisuraTest` (i numeri prima e dopo). F8.78: `F8p78LocalAppearanceTest` (qui, senza Android: le regole di
`EngineLocalAppearance` e dello strato) e `F8p78LocalAppearanceStoreTest` (in `engine-account`, col file vero: segue, eccezione, torna a
seguire, `update` senza eccezioni, senza Store, `lastKnown` con le eccezioni senza avviare la sorgente). Per il resto le garanzie sopra vengono dal codice e dal KDoc, non da una prova: in
particolare la tolleranza ai nomi di enum sconosciuti e l'atomicita' di `update` non sono coperte. Le rappresentazioni che il resto dell'engine usa
(`EngineSettings`, il parse del manifest) sono invece provate in `engine-foundation` ([foundation](foundation.md)).

## Dove guardare

- `engine-storage/src/main/kotlin/dev/antigravity/fluidengine/storage/EngineStore.kt` — tutto: il DataStore condiviso, `EngineSettingsStore` con le sue chiavi
  e la lettura tollerante, `CachedManifest`, `EngineConfigCache`.
- `engine-storage/src/main/kotlin/dev/antigravity/fluidengine/storage/EngineFirstUseStore.kt` — la memoria della prima volta (F8.11).
- `engine-storage/src/main/kotlin/dev/antigravity/fluidengine/storage/EngineInstallId.kt` — l'identita' dell'installazione (F8.21).

## Dipendenze e configurazione minima

**Dipendenze del modulo.** `api project(':engine-foundation')` e `api androidx.datastore:datastore-preferences` (1.1.1 in `versions.gradle`). Quindi chi dipende da
`engine-storage` riceve anche DataStore e foundation. Non ha `AndroidManifest` e non chiede permessi.

**Aggancio.** `tools/engine-install.ps1 -AppRoot . -Modules engine-storage` (porta `engine-foundation`; `engine-config` lo porta da solo). Nel `build.gradle` dell'app:

```groovy
implementation project(':engine-storage')   // impostazioni su DataStore
```

**Configurazione minima.** Nessun file da toccare. Con Hilt, una riga nel modulo DI (e' nel template `templates/EngineModule.kt.txt`):

```kotlin
@Provides @Singleton
fun engineSettingsStore(@ApplicationContext context: Context): EngineSettingsStore = EngineSettingsStore(context)
```

Senza Hilt basta `EngineSettingsStore(applicationContext)` tenuto dove vive l'app. Ricorda: l'`applicationContext`, non l'Activity.
