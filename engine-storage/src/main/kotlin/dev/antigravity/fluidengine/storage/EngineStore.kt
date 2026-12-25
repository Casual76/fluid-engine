package dev.antigravity.fluidengine.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.foundation.requireKnown
import dev.antigravity.fluidengine.foundation.requireNothingIn
import dev.antigravity.fluidengine.foundation.setAsideDamaged
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * One DataStore for everything the engine itself keeps.
 *
 * Separate from the app's own store on purpose: the engine's file can be deleted, migrated or
 * reset by the engine without touching a single one of the app's preferences, which is what makes
 * an engine update a safe thing to ship.
 *
 * R39.5 · E-321 · **Un file rovinato** va accanto (`fluid_engine.preferences_pb.rovinato-<ora>`) e si riparte dall'ultimo
 * tema buono ([EngineSettingsHint]), o da quello di serie: prima ogni app che leggeva il tema si chiudeva a ogni apertura.
 * Con lui se ne vanno la copia del manifest, che si riscarica, e la memoria della prima volta.
 */
internal val Context.fluidEngineStore: DataStore<Preferences>
  get() = engineStore ?: synchronized(EngineStoreLock) {
    engineStore ?: openEngineStore(applicationContext ?: this).also { engineStore = it }
  }

/** Uno per processo, come vuole DataStore. */
@Volatile private var engineStore: DataStore<Preferences>? = null

private object EngineStoreLock

private fun openEngineStore(context: Context): DataStore<Preferences> {
  val file = context.preferencesDataStoreFile("fluid_engine")
  val restart = ReplaceFileCorruptionHandler<Preferences> {
    setAsideDamaged(file)
    lastTheme(context)
  }
  return SureEngineStore(file, PreferenceDataStoreFactory.create(corruptionHandler = restart) { requireKnown(file) })
}

/**
 * R39.5 · E-318 · Il file dell'engine quando il disco per un istante non risponde. DataStore lo crede vuoto, e lo rilegge a
 * ogni scrittura: un tema scelto in quel momento copriva tutto il resto. Se adesso non si sa, leggere dà [IOException], e chi
 * legge tiene l'ultimo valore e riprova ([steady]). Scrivere riprova da sé per mezzo secondo, e solo dopo dà l'errore.
 */
private class SureEngineStore(private val file: File, private val inner: DataStore<Preferences>) : DataStore<Preferences> by inner {
  override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
    var changing = false
    val once: suspend () -> Preferences = {
      inner.updateData { read ->
        if (read.asMap().isEmpty()) withContext(Dispatchers.IO) { requireNothingIn(file) }
        changing = true
        transform(read)
      }
    }
    for (pause in WritePauses) {
      try {
        return once()
      } catch (e: IOException) {
        if (changing) throw e // il file si era letto: è la scrittura che non è riuscita (il disco pieno)
      }
      delay(pause)
    }
    return once()
  }

  private companion object {
    val WritePauses = longArrayOf(100L, 400L)
  }
}

/** L'ultimo tema mostrato, come se fosse scritto nel file dell'engine; vuoto se non ce n'è uno. */
private fun lastTheme(context: Context): Preferences =
  EngineSettingsHint.read(context)?.let { EngineSettingsStore.preferencesOf(it) } ?: emptyPreferences()

/**
 * R39.5 · E-321 · Le letture del file dell'engine per chi le raccoglie da una schermata: **un errore del disco non esce mai**.
 * Se il file adesso non si legge si tiene l'ultimo valore; se non ce n'è ancora uno si parte da [fallback], subito, così il
 * primo fotogramma non aspetta. Intanto si riprova, sempre più di rado, finché qualcuno raccoglie.
 */
private fun <T> Flow<T>.steady(fallback: () -> T): Flow<T> = flow {
  var seen = false
  var wait = FirstRetryMillis
  emitAll(
    this@steady
      .onEach {
        seen = true
        wait = FirstRetryMillis
      }
      .retryWhen { cause, _ ->
        if (cause !is IOException) return@retryWhen false
        if (!seen) {
          seen = true
          emit(fallback())
        }
        delay(wait)
        wait = (wait * 2).coerceAtMost(MaxRetryMillis)
        true
      },
  )
}

private const val FirstRetryMillis = 250L
private const val MaxRetryMillis = 60_000L

private fun Context.steadyEngineData(): Flow<Preferences> = fluidEngineStore.data.steady { lastTheme(this) }

/**
 * The appearance settings the design system reads.
 *
 * An app with its own settings screen usually already stores these; in that case skip this class
 * and map your own model to [EngineSettings] instead. It exists so a new app gets a working theme
 * picker without writing persistence for it first.
 *
 * **F10.8 · L'aspetto comune.** Con `engine-account` fra le dipendenze, [settings] mette sopra le scelte dell'app
 * quelle comuni di Pampa Store ([EngineSharedAppearance], trovata da sé): per ogni campo vince l'eccezione dell'app,
 * poi il tema comune, poi il valore dell'app. Così `FluidTheme` cambia quando l'utente cambia tema nello Store, senza
 * che l'app faccia niente. Senza Store, o senza `engine-account`, [settings] è quello di sempre.
 *
 * **F8.72 (K-09.3) · Costruirlo non costa niente.** Il costruttore non cerca la sorgente e non la avvia: la cerca
 * (`ServiceLoader`) e la avvia (con `engine-account`, il cliente di Pampa Store: lo trova, ne controlla la firma, lo
 * interroga) **la prima volta che qualcuno raccoglie** [settings] o [sharedAppearance], e lo fa su `Dispatchers.IO`, non
 * sul filo di chi raccoglie. Il tema comune arriva come prima: il primo valore di [settings] aspetta lo Store come
 * prima. Per il primo fotogramma dopo la morte del processo c'è [lastKnown].
 *
 * **F8.78 (M-92 di Pampa Mail, D-81) · Le eccezioni locali.** Con lo Store, toccare tema, accento o vetro nella sezione
 * Aspetto dell'app ([updateFromApp]) cambia **solo quest'app**: la voce diventa un'eccezione locale, salvata qui accanto
 * alle impostazioni dell'app, e vince sullo Store; le voci non toccate seguono ancora lo Store; [followShared] torna a
 * seguirlo. Lo Store non si apre e non si scrive. [appearanceOrigin] dice alla sezione chi decide ogni voce. Senza
 * Store tutto resta come prima. Le regole sono quelle di [EngineLocalAppearance].
 *
 * **R39.5 · E-321 · Leggere non fa mai cadere chi raccoglie.** [settings], [ownSettings], [localAppearance],
 * [sharedAppearance] e [appearanceOrigin] non lanciano, né col file dell'engine rovinato (va accanto, e si riparte
 * dall'ultimo tema buono) né con un errore del disco di un istante (resta l'ultimo valore, e si riprova). Chi raccoglie non
 * deve proteggersi. Le **scritture** ([update], [updateFromApp]…) invece dicono ancora se il disco non le ha prese.
 */
class EngineSettingsStore(private val context: Context) {

  /**
   * La sorgente dell'aspetto comune: di serie quella trovata da sé ([EngineSharedAppearance.current]), cercata la prima
   * volta che serve (F8.72); con l'altro costruttore quella data.
   */
  @Volatile private var sharedSource: Lazy<EngineSharedAppearance?> = lazy { EngineSharedAppearance.current() }

  /** @param shared la sorgente dell'aspetto comune; `null`: nessuna, solo le impostazioni dell'app. */
  constructor(context: Context, shared: EngineSharedAppearance?) : this(context) {
    sharedSource = lazyOf(shared)
  }

  /** Le impostazioni dell'app, senza l'aspetto comune: quelle che scrive [update]. */
  val ownSettings: Flow<EngineSettings> = context.steadyEngineData().map { it.toSettings() }

  /**
   * F8.78 · Le impostazioni dell'app con le sue eccezioni locali (le voci che ha cambiato da sé con lo Store), lette
   * insieme dallo stesso file.
   */
  val localAppearance: Flow<EngineLocalAppearance> = context.steadyEngineData().map { it.toLocalAppearance() }

  /**
   * F8.72 · Il flusso della sorgente, chiesto una volta sola per questo oggetto (vedi [sharedLayer]). R39.5 · E-321 · Anche
   * lui non lancia verso chi raccoglie: se la sorgente non si legge vale «nessuna scelta comune», e si riprova.
   */
  private val sharedLayerOnce = lazy { sharedSource.value?.layer(context)?.steady { null } }

  /**
   * F8.72 · La sorgente: cercarla legge i `META-INF/services` dell'APK; la prima volta fuori dal filo di chi chiede.
   */
  private suspend fun source(): EngineSharedAppearance? =
    if (sharedSource.isInitialized()) sharedSource.value else withContext(Dispatchers.IO) { sharedSource.value }

  /**
   * F8.72 · Il flusso della sorgente, o `null` senza sorgente. Chiederlo avvia la sorgente (con `engine-account` il
   * cliente dello Store, che registra un ricevitore e apre la sua copia locale): la prima volta su `Dispatchers.IO`.
   */
  private suspend fun sharedLayer(): Flow<EngineAppearanceLayer?>? =
    if (sharedLayerOnce.isInitialized()) sharedLayerOnce.value else withContext(Dispatchers.IO) { sharedLayerOnce.value }

  /** F10.8 · Le scelte comuni per quest'app (eccezione compresa), o `null` senza sorgente. */
  val sharedAppearance: Flow<EngineAppearanceLayer?> = flow {
    val layer = sharedLayer()
    if (layer == null) emit(null) else emitAll(layer)
  }

  /**
   * Quello che il tema deve dipingere: le impostazioni dell'app con sopra l'aspetto comune, se c'è, tranne le voci che
   * l'app ha cambiato da sé (F8.78, le eccezioni locali). Ogni valore diventa anche l'ultimo valore buono per il
   * prossimo avvio ([lastKnown]), scritto fuori dal filo principale: le eccezioni locali ci sono già dentro.
   */
  val settings: Flow<EngineSettings> = flow {
    val layer = sharedLayer()
    emitAll(if (layer == null) ownSettings else combine(localAppearance, layer) { app, shared -> app.shown(shared) })
  }.onEach { EngineSettingsHint.offer(context, it) }

  /**
   * F8.78 · Chi decide ogni voce dell'aspetto, per la sezione Aspetto (`fluidAppearanceSection(shared = …)`): le voci
   * che lo Store sceglie e le eccezioni locali di quest'app. `null` senza Store: la sezione è quella di sempre. Come
   * [settings], avvia la sorgente solo quando qualcuno lo raccoglie.
   */
  val appearanceOrigin: Flow<EngineAppearanceOrigin?> = flow {
    val layer = sharedLayer()
    if (layer == null) {
      emit(null)
    } else {
      emitAll(combine(localAppearance.map { it.local }.distinctUntilChanged(), layer) { local, shared -> shared?.origin(local) }.distinctUntilChanged())
    }
  }

  suspend fun current(): EngineSettings = settings.first()

  /**
   * F8.72 · **L'ultimo valore buono**: l'ultimo che [settings] ha dato in quest'app, letto **subito** da un file piccolo e
   * sincrono (come il primo fotogramma pronto di `engine-ui`), o `null` se non ce n'è ancora uno (il primo avvio). È per
   * chi deve disegnare prima che [settings] risponda (una tastiera che compare dopo la morte del processo): parte da qui,
   * non dai valori di serie, e passa a [settings] quando arriva. Può essere vecchio (lo Store cambiato a processo morto):
   * resta un'ipotesi, mai una scrittura. Costa la lettura di un file di poche centinaia di byte, la prima volta nel
   * processo; un file che non si legge dà `null`.
   */
  fun lastKnown(): EngineSettings? = EngineSettingsHint.read(context)

  /**
   * F10.8 · L'eccezione di quest'app **tenuta nello Store**: «Segui Pampa Store» ([followShared] `true`) oppure i valori
   * di quest'app ([exception], solo i campi non nulli). Li scrive lo Store. Risponde `false` senza sorgente.
   *
   * Dalla F8.78 la sezione Aspetto dell'app non la usa più: un tocco nell'app è un'eccezione **locale**
   * ([updateFromApp], [followShared]), tenuta dall'engine nelle impostazioni dell'app. Questa resta per chi scrive
   * apposta l'eccezione nello Store; le due si sommano (prima la locale, poi quella dello Store, poi il comune).
   */
  suspend fun setSharedException(followShared: Boolean, exception: EngineAppearanceLayer? = null): Boolean {
    val source = source() ?: return false
    source.setException(context, followShared, exception)
    return true
  }

  /**
   * F8.78 · **Un cambio fatto nella sezione Aspetto dell'app**: la sezione mostrava [shown] (quello che dà [settings]) e
   * chiede [next]. Con lo Store le voci che cambiano diventano eccezioni locali di quest'app e vincono sullo Store; le
   * altre lo seguono ancora. Senza Store è [update] con [next], come sempre. Scrive solo le impostazioni dell'app.
   *
   * ```kotlin
   * fluidAppearanceSection(
   *   settings = settings,
   *   onSettingsChange = { next -> scope.launch { store.updateFromApp(settings, next) } },
   *   shared = origin, onFollowShared = { scope.launch { store.followShared() } },
   * )
   * ```
   */
  suspend fun updateFromApp(shown: EngineSettings, next: EngineSettings) {
    val shared = currentShared()
    context.fluidEngineStore.edit { preferences ->
      preferences.write(preferences.toLocalAppearance().change(shared, shown, next))
    }
  }

  /** F8.78 · [updateFromApp] da codice: [transform] riceve quello che si vede adesso (lo Store sopra, eccezioni comprese). */
  suspend fun updateFromApp(transform: (EngineSettings) -> EngineSettings) {
    val shared = currentShared()
    context.fluidEngineStore.edit { preferences ->
      val app = preferences.toLocalAppearance()
      val shown = app.shown(shared)
      preferences.write(app.change(shared, shown, transform(shown)))
    }
  }

  /**
   * F8.78 · **«Torna a seguire Pampa Store»**: toglie le eccezioni locali di [items], di serie tutte. Quelle voci tornano
   * a seguire lo Store; dove lo Store non sceglie niente resta il valore dell'app. Non scrive lo Store.
   */
  suspend fun followShared(items: Set<EngineAppearanceItem> = EngineAppearanceItem.All) {
    context.fluidEngineStore.edit { preferences ->
      val app = preferences.toLocalAppearance()
      val next = app.followShared(items)
      if (next != app) preferences.writeLocal(next.local)
    }
  }

  /**
   * F8.78 · Lo strato comune di adesso, o `null` senza Store. Avvia la sorgente come [settings]; una sorgente che non
   * risponde entro un secondo vale «senza Store» (il tocco scrive l'app come prima, non resta appeso).
   */
  private suspend fun currentShared(): EngineAppearanceLayer? {
    val layer = sharedLayer() ?: return null
    return withTimeoutOrNull(SharedWaitMillis) { layer.first() }
  }

  /**
   * Scrive le impostazioni dell'app così come sono, **senza eccezioni locali**: con lo Store un valore scritto qui
   * resta sotto lo Store finché l'app non ne fa un'eccezione. Per la sezione Aspetto c'è [updateFromApp] (F8.78).
   */
  suspend fun update(transform: (EngineSettings) -> EngineSettings) {
    context.fluidEngineStore.edit { preferences -> preferences.write(transform(preferences.toSettings())) }
  }

  /** F8.78 · Le impostazioni dell'app e le sue eccezioni locali, nello stesso file. */
  private fun MutablePreferences.write(app: EngineLocalAppearance) {
    write(app.own)
    writeLocal(app.local)
  }

  /** F8.78 · Le eccezioni locali: la chiave c'è solo se ce n'è almeno una, così un file senza eccezioni resta uguale. */
  private fun MutablePreferences.writeLocal(local: Set<EngineAppearanceItem>) {
    if (local.isEmpty()) remove(Keys.LocalAppearance) else this[Keys.LocalAppearance] = EngineAppearanceItem.namesOf(local)
  }

  private fun Preferences.toLocalAppearance() =
    EngineLocalAppearance(own = toSettings(), local = EngineAppearanceItem.fromNames(this[Keys.LocalAppearance]))

  internal companion object {
    /** R39.5 · E-321 · [settings] come stanno nel file dell'engine, per ripartire da lì quando il file si rovina. */
    fun preferencesOf(settings: EngineSettings): Preferences = mutablePreferencesOf().apply { write(settings) }

    /** Le impostazioni dell'app nel file dell'engine (senza toccare le eccezioni locali). */
    private fun MutablePreferences.write(next: EngineSettings) {
      val preferences = this
      preferences[Keys.ThemeMode] = next.themeMode.name
      preferences[Keys.AccentMode] = next.accentMode.name
      preferences[Keys.CustomAccentName] = next.customAccentName
      preferences[Keys.DynamicColorEnabled] = next.dynamicColorEnabled
      preferences[Keys.AmoledEnabled] = next.amoledEnabled
      preferences[Keys.HapticsEnabled] = next.hapticsEnabled
      // F10.8: i campi nuovi si scrivono solo se diversi dal valore di serie, cosi' un file vecchio resta uguale.
      next.glassPreference.let { if (it == null) preferences.remove(Keys.GlassPreference) else preferences[Keys.GlassPreference] = it }
      if (next.textScale == 1f) preferences.remove(Keys.TextScale) else preferences[Keys.TextScale] = next.textScale
      if (!next.highContrast) preferences.remove(Keys.HighContrast) else preferences[Keys.HighContrast] = true
      if (!next.reducedMotion) preferences.remove(Keys.ReducedMotion) else preferences[Keys.ReducedMotion] = true
      // F8.66: la forza dell'aptica si scrive solo se non e' quella di serie, e sempre nei suoi limiti.
      EngineHapticsStrength.coerce(next.hapticsStrength).let {
        if (it == EngineHapticsStrength.Default) preferences.remove(Keys.HapticsStrength) else preferences[Keys.HapticsStrength] = it
      }
    }
  }

  suspend fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }

  suspend fun setAccentMode(mode: AccentMode) = update { it.copy(accentMode = mode) }

  suspend fun setCustomAccent(name: String) =
    update { it.copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = name) }

  suspend fun setDynamicColorEnabled(enabled: Boolean) =
    update { it.copy(dynamicColorEnabled = enabled) }

  suspend fun setAmoledEnabled(enabled: Boolean) = update { it.copy(amoledEnabled = enabled) }

  suspend fun setHapticsEnabled(enabled: Boolean) = update { it.copy(hapticsEnabled = enabled) }

  /** F8.66 · La forza dell'aptica ([EngineSettings.hapticsStrength]), riportata nei limiti di [EngineHapticsStrength]. */
  suspend fun setHapticsStrength(strength: Float) = update { it.copy(hapticsStrength = EngineHapticsStrength.coerce(strength)) }

  private fun Preferences.toSettings(): EngineSettings {
    val defaults = EngineSettings()
    return EngineSettings(
      // A stored value that no longer names anything — an enum entry removed by an engine update —
      // resolves to the default rather than throwing on a read the user cannot see or fix.
      themeMode = this[Keys.ThemeMode]?.let { name ->
        runCatching { ThemeMode.valueOf(name) }.getOrNull()
      } ?: defaults.themeMode,
      accentMode = this[Keys.AccentMode]?.let { name ->
        runCatching { AccentMode.valueOf(name) }.getOrNull()
      } ?: defaults.accentMode,
      customAccentName = this[Keys.CustomAccentName] ?: defaults.customAccentName,
      dynamicColorEnabled = this[Keys.DynamicColorEnabled] ?: defaults.dynamicColorEnabled,
      amoledEnabled = this[Keys.AmoledEnabled] ?: defaults.amoledEnabled,
      hapticsEnabled = this[Keys.HapticsEnabled] ?: defaults.hapticsEnabled,
      glassPreference = this[Keys.GlassPreference]?.takeIf { it.isFinite() }?.coerceIn(0f, 1f),
      textScale = this[Keys.TextScale]?.takeIf { it.isFinite() && it > 0f } ?: defaults.textScale,
      highContrast = this[Keys.HighContrast] ?: defaults.highContrast,
      reducedMotion = this[Keys.ReducedMotion] ?: defaults.reducedMotion,
      hapticsStrength = this[Keys.HapticsStrength]?.let { EngineHapticsStrength.coerce(it) } ?: defaults.hapticsStrength,
    )
  }

  private object Keys {
    val ThemeMode = stringPreferencesKey("theme_mode")
    val AccentMode = stringPreferencesKey("accent_mode")
    val CustomAccentName = stringPreferencesKey("custom_accent_name")
    val DynamicColorEnabled = booleanPreferencesKey("dynamic_color_enabled")
    val AmoledEnabled = booleanPreferencesKey("amoled_enabled")
    val HapticsEnabled = booleanPreferencesKey("haptics_enabled")
    val GlassPreference = floatPreferencesKey("glass_preference")
    val TextScale = floatPreferencesKey("text_scale")
    val HighContrast = booleanPreferencesKey("high_contrast")
    val ReducedMotion = booleanPreferencesKey("reduced_motion")
    val HapticsStrength = floatPreferencesKey("haptics_strength")

    /** F8.78 · Le eccezioni locali: i nomi delle voci (`EngineAppearanceItem`) che l'app ha cambiato da sé con lo Store. */
    val LocalAppearance = stringSetPreferencesKey("local_appearance")
  }
}

/** F8.78 · Quanto un cambio dall'app aspetta lo strato comune prima di valere «senza Store». */
private const val SharedWaitMillis = 1_000L

/**
 * F8.72 · L'ultimo valore buono di [EngineSettingsStore.settings] (vedi [EngineSettingsStore.lastKnown]): un file di
 * preferenze di poche centinaia di byte, letto in modo sincrono e scritto fuori dal filo principale, uno per app. Non il
 * DataStore dell'engine: leggerlo in modo bloccante costa più del fotogramma che vuole salvare.
 */
internal object EngineSettingsHint {
  private const val File = "fluid_engine_settings_hint"
  private const val Version = 1

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val latest = AtomicReference<EngineSettings?>(null)
  private val writing = Mutex()

  fun read(context: Context): EngineSettings? = runCatching { read(prefs(context)) }.getOrNull()

  /** Un valore nuovo da ricordare: lo scrive presto, in ordine, l'ultimo vince. Non blocca chi chiama. */
  fun offer(context: Context, settings: EngineSettings) {
    latest.set(settings)
    val app = context.applicationContext ?: context
    scope.launch {
      writing.withLock { latest.getAndSet(null)?.let { runCatching { write(app, it) } } }
    }
  }

  internal fun write(context: Context, settings: EngineSettings) {
    val prefs = prefs(context)
    if (read(prefs) == settings) return
    val editor = prefs.edit()
      .putInt("v", Version)
      .putString("themeMode", settings.themeMode.name)
      .putString("accentMode", settings.accentMode.name)
      .putString("customAccentName", settings.customAccentName)
      .putBoolean("dynamicColorEnabled", settings.dynamicColorEnabled)
      .putBoolean("amoledEnabled", settings.amoledEnabled)
      .putBoolean("hapticsEnabled", settings.hapticsEnabled)
      .putFloat("textScale", settings.textScale)
      .putBoolean("highContrast", settings.highContrast)
      .putBoolean("reducedMotion", settings.reducedMotion)
      .putFloat("hapticsStrength", settings.hapticsStrength)
    val glass = settings.glassPreference
    if (glass == null) editor.remove("glassPreference") else editor.putFloat("glassPreference", glass)
    editor.apply()
  }

  private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(File, Context.MODE_PRIVATE)

  private fun read(prefs: SharedPreferences): EngineSettings? {
    if (prefs.getInt("v", 0) != Version) return null
    val defaults = EngineSettings()
    return EngineSettings(
      themeMode = prefs.getString("themeMode", null)?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: defaults.themeMode,
      accentMode = prefs.getString("accentMode", null)?.let { runCatching { AccentMode.valueOf(it) }.getOrNull() } ?: defaults.accentMode,
      customAccentName = prefs.getString("customAccentName", null) ?: defaults.customAccentName,
      dynamicColorEnabled = prefs.getBoolean("dynamicColorEnabled", defaults.dynamicColorEnabled),
      amoledEnabled = prefs.getBoolean("amoledEnabled", defaults.amoledEnabled),
      hapticsEnabled = prefs.getBoolean("hapticsEnabled", defaults.hapticsEnabled),
      glassPreference = if (prefs.contains("glassPreference")) {
        prefs.getFloat("glassPreference", 0f).takeIf { it.isFinite() }?.coerceIn(0f, 1f)
      } else {
        null
      },
      textScale = prefs.getFloat("textScale", defaults.textScale).takeIf { it.isFinite() && it > 0f } ?: defaults.textScale,
      highContrast = prefs.getBoolean("highContrast", defaults.highContrast),
      reducedMotion = prefs.getBoolean("reducedMotion", defaults.reducedMotion),
      hapticsStrength = EngineHapticsStrength.coerce(prefs.getFloat("hapticsStrength", defaults.hapticsStrength)),
    )
  }
}

/** The last manifest that was read, kept so the app has an answer before the network has one. */
data class CachedManifest(
  val raw: String,
  val fetchedAtEpochMillis: Long,
)

/**
 * Holds the raw manifest text rather than a parsed object.
 *
 * The parse belongs to whichever engine version is running: a build that stored a decoded model
 * would have to migrate it after every schema change, while re-reading the text costs nothing and
 * can never disagree with the code doing the reading.
 */
class EngineConfigCache(private val context: Context) {

  /** R39.5 · E-321 · Un file che non si legge vale «nessuna copia»: non lancia verso chi raccoglie. */
  val cached: Flow<CachedManifest?> = context.steadyEngineData().map { preferences ->
    val raw = preferences[Keys.ManifestJson] ?: return@map null
    CachedManifest(
      raw = raw,
      fetchedAtEpochMillis = preferences[Keys.FetchedAt] ?: 0L,
    )
  }

  suspend fun store(raw: String, fetchedAtEpochMillis: Long) {
    context.fluidEngineStore.edit { preferences ->
      preferences[Keys.ManifestJson] = raw
      preferences[Keys.FetchedAt] = fetchedAtEpochMillis
    }
  }

  private object Keys {
    val ManifestJson = stringPreferencesKey("engine_manifest_json")
    val FetchedAt = longPreferencesKey("engine_manifest_fetched_at")
  }
}
