package dev.antigravity.fluidengine.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineHapticsStrength
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One DataStore for everything the engine itself keeps.
 *
 * Separate from the app's own store on purpose: the engine's file can be deleted, migrated or
 * reset by the engine without touching a single one of the app's preferences, which is what makes
 * an engine update a safe thing to ship.
 */
internal val Context.fluidEngineStore: DataStore<Preferences> by preferencesDataStore(name = "fluid_engine")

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
  val ownSettings: Flow<EngineSettings> = context.fluidEngineStore.data.map { it.toSettings() }

  /** F8.72 · Il flusso della sorgente, chiesto una volta sola per questo oggetto (vedi [sharedLayer]). */
  private val sharedLayerOnce = lazy { sharedSource.value?.layer(context) }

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
   * Quello che il tema deve dipingere: le impostazioni dell'app con sopra l'aspetto comune, se c'è. Ogni valore diventa
   * anche l'ultimo valore buono per il prossimo avvio ([lastKnown]), scritto fuori dal filo principale.
   */
  val settings: Flow<EngineSettings> = flow {
    val layer = sharedLayer()
    emitAll(if (layer == null) ownSettings else combine(ownSettings, layer) { own, shared -> shared?.applyTo(own) ?: own })
  }.onEach { EngineSettingsHint.offer(context, it) }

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
   * F10.8 · La sezione Aspetto dell'app, quando c'è lo Store: «Segui Pampa Store» ([followShared] `true`) oppure i
   * valori di quest'app ([exception], solo i campi non nulli). Li scrive lo Store. Risponde `false` senza sorgente:
   * allora l'app scrive le sue impostazioni con [update], come sempre.
   */
  suspend fun setSharedException(followShared: Boolean, exception: EngineAppearanceLayer? = null): Boolean {
    val source = source() ?: return false
    source.setException(context, followShared, exception)
    return true
  }

  suspend fun update(transform: (EngineSettings) -> EngineSettings) {
    context.fluidEngineStore.edit { preferences ->
      val next = transform(preferences.toSettings())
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
  }
}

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

  val cached: Flow<CachedManifest?> = context.fluidEngineStore.data.map { preferences ->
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
