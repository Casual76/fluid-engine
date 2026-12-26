<!-- COPIA GENERATA da skill/fluid-engine/scripts/sync_docs.py a partire da skill/fluid-engine/references/api/storage.md.
     Non modificare qui: si cambia la fonte e si rilancia lo script. -->

# API · engine-storage

_Generato sull'engine 4.0.1 da `scripts/gen_api_catalog.py`. Non si modifica a mano._

## `engine-storage/storage/EngineFirstUseStore.kt`

- `class EngineFirstUseStore internal constructor(private val store: DataStore<Preferences>) : FluidFirstUseMemory` — La memoria della prima volta (F8.11) nel file dell'engine: quale versione ha già mostrato il benvenuto o le novità, quali permessi sono già stati chiesti e quali spiegazioni date.

## `engine-storage/storage/EngineInstallId.kt`

- `object EngineInstallId` — L'identita' di questa installazione dell'app (F8.21): sedici caratteri casuali, nati al primo uso e mai cambiati finche' l'app resta installata. La sincronizzazione (`engine-sync`) la usa come nome del dispositivo nel suo orologio logico.
  - `fun get(context: Context): String` — L'identita' di questa installazione. Legge un file piccolo: meglio chiamarla fuori dal thread principale.
  - `fun readOrCreate(file: File): String` — L'identita' scritta in [file], creata se manca o se il contenuto non e' valido. La scrittura passa da un file temporaneo rinominato, cosi' un processo che muore a meta' non lascia un'identita' troncata.
  - `fun isValid(id: String): Boolean` — Vero se [id] e' un'identita' come le scrive [readOrCreate].

## `engine-storage/storage/EngineSharedAppearance.kt`

- `data class EngineAppearanceLayer(val themeMode: ThemeMode? = null, val accent: String? = null, val glassPreference: Float? = null, val textScale: Float? = null, val highContrast: Boolean? = null, val reducedMotion: Boolean? = null, val iconSet: String? = null, val followShared: Boolean = true)` — F10.8 · Le scelte d'aspetto che arrivano **da fuori dall'app** (l'aspetto comune di Pampa Store), già risolte per quest'app: per ogni campo prima la sua eccezione, se l'utente l'ha scelta, poi il tema comune. Un campo `null` vuol dire «nessuna scelta comune»: vale quello dell'app ([applyTo]).
  - `fun applyTo(own: EngineSettings): EngineSettings` — Le impostazioni dell'app ([own]) con sopra le scelte comuni. Uno scuro comune su un'app che aveva il nero vero (`ThemeMode.AMOLED`) resta nero: il nero si piega in `amoledEnabled`, come fa la sezione Aspetto dell'engine.
  - `val isEmpty: Boolean` — Nessuna scelta: [applyTo] restituisce le impostazioni dell'app così come sono.
  - `val items: Set<EngineAppearanceItem>` — F8.78 · Le voci dell'aspetto che queste scelte coprono (i campi non nulli). La famiglia d'icone non è una voce del tema e non c'è.
  - `fun except(local: Set<EngineAppearanceItem>): EngineAppearanceLayer` — F8.78 · Le stesse scelte senza le voci [local] (le eccezioni locali dell'app): su quelle resta il valore dell'app.
  - `fun applyTo(own: EngineSettings, local: Set<EngineAppearanceItem>): EngineSettings` — F8.78 · [applyTo] con le eccezioni locali dell'app: sulle voci [local] vince l'app, sulle altre lo Store. La regola di chi vince diventa: **eccezione locale dell'app, poi eccezione dell'app nello Store, poi tema comune, poi valori dell'app**.
  - `fun origin(local: Set<EngineAppearanceItem>): EngineAppearanceOrigin` — F8.78 · Chi decide ogni voce con le eccezioni locali [local], per la sezione Aspetto.
  - `companion object`
    - `val EMPTY`
    - `const val ACCENT_APP` — L'accento comune «il colore di ogni app»: ogni app torna al suo marchio.
    - `const val ACCENT_SYSTEM` — L'accento comune «i colori del sistema» (Android 12+; sotto, il marchio dell'app).
- `data class EngineLocalAppearance(val own: EngineSettings = EngineSettings(), val local: Set<EngineAppearanceItem> = emptySet())` — F8.78 (M-92 di Pampa Mail, D-81) · L'aspetto di un'app **con le sue eccezioni locali**: le impostazioni dell'app ([own]) e le voci che l'app ha cambiato da sé mentre c'era lo Store ([local]). È quello che [EngineSettingsStore] salva; un'app con un suo archivio delle impostazioni (Pampa Mail le tiene in `SharedPreferences`) tiene questi due campi e chiama le stesse regole, così tutte le app Pampa si comportano uguale.
  - `fun shown(shared: EngineAppearanceLayer?): EngineSettings` — Quello che il tema dipinge e la sezione mostra: [own] con sopra lo strato comune [shared], tranne le voci [local].
  - `fun origin(shared: EngineAppearanceLayer?): EngineAppearanceOrigin?` — Chi decide ogni voce, per la sezione Aspetto; `null` senza Store (la sezione è quella di sempre).
  - `fun change(shared: EngineAppearanceLayer?, shown: EngineSettings, next: EngineSettings): EngineLocalAppearance` — Un tocco nella sezione Aspetto: la sezione mostrava [shown] e chiede [next]. Con lo Store le voci che cambiano ([EngineAppearanceItem.changed]) passano in [own] e diventano eccezioni locali; le voci non toccate restano come sono in [own] (sotto lo Store), così non si congela in [own] un valore che era dello Store. Nero assoluto e aptica sono sempre dell'app: cambiano in [own] e non sono eccezioni.
  - `fun change(shared: EngineAppearanceLayer?, next: EngineSettings): EngineLocalAppearance` — [change] a partire da quello che si vede adesso con [shared].
  - `fun followShared(items: Set<EngineAppearanceItem> = EngineAppearanceItem.All): EngineLocalAppearance` — «Torna a seguire Pampa Store»: toglie le eccezioni locali di [items] (di serie tutte). Le impostazioni dell'app non cambiano: tornano sotto lo Store, e dove lo Store non sceglie niente resta il valore dell'app.
- `interface EngineSharedAppearance` — F10.8 · Una sorgente dell'aspetto comune. La dà `engine-account` (l'aspetto di Pampa Store, che funziona anche senza account): basta averlo fra le dipendenze, e [EngineSettingsStore] la trova da sé con `ServiceLoader`, come i moduli dei visori. Niente codice nell'`Application`. Senza `engine-account`, o senza Store, l'app ha il suo tema di sempre (R1).
  - `fun layer(context: Context): Flow<EngineAppearanceLayer?>` — Le scelte comuni per quest'app, già con la sua eccezione sopra; `null` quando la sorgente non c'è (lo Store manca, o è firmato da altri): allora vale solo l'app. Il primo valore arriva presto (dalla copia locale), poi a ogni cambio.
  - `suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?)` — L'eccezione di quest'app: [followShared] `true` torna al tema comune; `false` tiene i campi non nulli di [exception] (gli altri seguono il comune). Scrive la sorgente, non l'app (sul telefono scrive solo lo Store).
  - `companion object`
    - `fun current(): EngineSharedAppearance?` — La sorgente di questo processo: quella installata a mano ([install]), o quella trovata, o `null`.
    - `fun install(source: EngineSharedAppearance?)` — Mette a mano la sorgente (le prove, o un'app che vuole la sua). `null` toglie l'aspetto comune; [reset] torna a quella trovata.
    - `fun reset()` — Torna alla sorgente trovata con `ServiceLoader`.

## `engine-storage/storage/EngineStore.kt`

- `class EngineSettingsStore(private val context: Context)` — The appearance settings the design system reads.
  - `val ownSettings: Flow<EngineSettings>` — Le impostazioni dell'app, senza l'aspetto comune: quelle che scrive [update].
  - `val localAppearance: Flow<EngineLocalAppearance>` — F8.78 · Le impostazioni dell'app con le sue eccezioni locali (le voci che ha cambiato da sé con lo Store), lette insieme dallo stesso file.
  - `val sharedAppearance: Flow<EngineAppearanceLayer?>` — F10.8 · Le scelte comuni per quest'app (eccezione compresa), o `null` senza sorgente.
  - `val settings: Flow<EngineSettings>` — Quello che il tema deve dipingere: le impostazioni dell'app con sopra l'aspetto comune, se c'è, tranne le voci che l'app ha cambiato da sé (F8.78, le eccezioni locali). Ogni valore diventa anche l'ultimo valore buono per il prossimo avvio ([lastKnown]), scritto fuori dal filo principale: le eccezioni locali ci sono già dentro.
  - `val appearanceOrigin: Flow<EngineAppearanceOrigin?>` — F8.78 · Chi decide ogni voce dell'aspetto, per la sezione Aspetto (`fluidAppearanceSection(shared = …)`): le voci che lo Store sceglie e le eccezioni locali di quest'app. `null` senza Store: la sezione è quella di sempre. Come [settings], avvia la sorgente solo quando qualcuno lo raccoglie.
  - `suspend fun current(): EngineSettings`
  - `fun lastKnown(): EngineSettings?` — F8.72 · **L'ultimo valore buono**: l'ultimo che [settings] ha dato in quest'app, letto **subito** da un file piccolo e sincrono (come il primo fotogramma pronto di `engine-ui`), o `null` se non ce n'è ancora uno (il primo avvio). È per chi deve disegnare prima che [settings] risponda (una tastiera che compare dopo la morte del processo): parte da qui, non dai valori di serie, e passa a [settings] quando arriva.
  - `suspend fun setSharedException(followShared: Boolean, exception: EngineAppearanceLayer? = null): Boolean` — F10.8 · L'eccezione di quest'app **tenuta nello Store**: «Segui Pampa Store» ([followShared] `true`) oppure i valori di quest'app ([exception], solo i campi non nulli). Li scrive lo Store. Risponde `false` senza sorgente.
  - `suspend fun updateFromApp(shown: EngineSettings, next: EngineSettings)` — F8.78 · **Un cambio fatto nella sezione Aspetto dell'app**: la sezione mostrava [shown] (quello che dà [settings]) e chiede [next]. Con lo Store le voci che cambiano diventano eccezioni locali di quest'app e vincono sullo Store; le altre lo seguono ancora. Senza Store è [update] con [next], come sempre. Scrive solo le impostazioni dell'app.
  - `suspend fun updateFromApp(transform: (EngineSettings) -> EngineSettings)` — F8.78 · [updateFromApp] da codice: [transform] riceve quello che si vede adesso (lo Store sopra, eccezioni comprese).
  - `suspend fun followShared(items: Set<EngineAppearanceItem> = EngineAppearanceItem.All)` — F8.78 · **«Torna a seguire Pampa Store»**: toglie le eccezioni locali di [items], di serie tutte. Quelle voci tornano a seguire lo Store; dove lo Store non sceglie niente resta il valore dell'app. Non scrive lo Store.
  - `suspend fun update(transform: (EngineSettings) -> EngineSettings)` — Scrive le impostazioni dell'app così come sono, **senza eccezioni locali**: con lo Store un valore scritto qui resta sotto lo Store finché l'app non ne fa un'eccezione. Per la sezione Aspetto c'è [updateFromApp] (F8.78).
  - `suspend fun setThemeMode(mode: ThemeMode)`
  - `suspend fun setAccentMode(mode: AccentMode)`
  - `suspend fun setCustomAccent(name: String)`
  - `suspend fun setDynamicColorEnabled(enabled: Boolean)`
  - `suspend fun setAmoledEnabled(enabled: Boolean)`
  - `suspend fun setHapticsEnabled(enabled: Boolean)`
  - `suspend fun setHapticsStrength(strength: Float)` — F8.66 · La forza dell'aptica ([EngineSettings.hapticsStrength]), riportata nei limiti di [EngineHapticsStrength].
- `data class CachedManifest(val raw: String, val fetchedAtEpochMillis: Long)` — The last manifest that was read, kept so the app has an answer before the network has one.
- `class EngineConfigCache(private val context: Context)` — Holds the raw manifest text rather than a parsed object.
  - `val cached: Flow<CachedManifest?>` — R39.5 · E-321 · Un file che non si legge vale «nessuna copia»: non lancia verso chi raccoglie.
  - `suspend fun store(raw: String, fetchedAtEpochMillis: Long)`
