package dev.antigravity.fluidengine.storage

import android.content.Context
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import java.util.ServiceConfigurationError
import java.util.ServiceLoader
import kotlinx.coroutines.flow.Flow

/**
 * F10.8 · Le scelte d'aspetto che arrivano **da fuori dall'app** (l'aspetto comune di Pampa Store), già risolte per
 * quest'app: per ogni campo prima la sua eccezione, se l'utente l'ha scelta, poi il tema comune. Un campo `null` vuol
 * dire «nessuna scelta comune»: vale quello dell'app ([applyTo]). È l'ultimo gradino della regola di chi vince
 * (`b\architettura.md` § 2.5): **eccezione dell'app, poi tema comune, poi valori di serie dell'app**.
 */
data class EngineAppearanceLayer(
  /** Chiaro, scuro o automatico. Il nero vero resta una scelta dell'app (`amoledEnabled`). */
  val themeMode: ThemeMode? = null,
  /**
   * L'accento: un colore `#rrggbb` (il tema lo porta sul preset con quel colore, o sul più vicino), oppure [ACCENT_APP]
   * (il colore di ogni app, cioè il suo marchio) o [ACCENT_SYSTEM] (i colori del sistema).
   */
  val accent: String? = null,
  /** Il cursore del vetro, 0–1 (`EngineSettings.glassPreference`). */
  val glassPreference: Float? = null,
  /** La grandezza del testo, 0,8–1,6. */
  val textScale: Float? = null,
  val highContrast: Boolean? = null,
  val reducedMotion: Boolean? = null,
  /** La famiglia d'icone (`default`, `tinted`, `dark`, `clear`): la usa l'icona dell'app, non il tema. */
  val iconSet: String? = null,
  /** `true` se l'app segue il tema comune, `false` se ha una sua eccezione (che sta già nei campi). */
  val followShared: Boolean = true,
) {
  /**
   * Le impostazioni dell'app ([own]) con sopra le scelte comuni. Uno scuro comune su un'app che aveva il nero vero
   * (`ThemeMode.AMOLED`) resta nero: il nero si piega in `amoledEnabled`, come fa la sezione Aspetto dell'engine.
   */
  fun applyTo(own: EngineSettings): EngineSettings {
    var s = own
    themeMode?.let { mode ->
      s = s.copy(themeMode = mode, amoledEnabled = s.amoledEnabled || s.themeMode == ThemeMode.AMOLED || mode == ThemeMode.AMOLED)
      if (mode == ThemeMode.AMOLED) s = s.copy(themeMode = ThemeMode.DARK)
    }
    accent?.let {
      s = when (it) {
        ACCENT_APP -> s.copy(accentMode = AccentMode.BRAND)
        // Scegliere «Colori di sistema» li riaccende, come fa la sezione Aspetto dell'engine.
        ACCENT_SYSTEM -> s.copy(accentMode = AccentMode.DYNAMIC, dynamicColorEnabled = true)
        else -> s.copy(accentMode = AccentMode.CUSTOM_PRESET, customAccentName = it)
      }
    }
    glassPreference?.let { s = s.copy(glassPreference = it) }
    textScale?.let { s = s.copy(textScale = it) }
    highContrast?.let { s = s.copy(highContrast = it) }
    reducedMotion?.let { s = s.copy(reducedMotion = it) }
    return s
  }

  /** Nessuna scelta: [applyTo] restituisce le impostazioni dell'app così come sono. */
  val isEmpty: Boolean
    get() = themeMode == null && accent == null && glassPreference == null && textScale == null &&
      highContrast == null && reducedMotion == null && iconSet == null

  /**
   * F8.78 · Le voci dell'aspetto che queste scelte coprono (i campi non nulli). La famiglia d'icone non è una voce del
   * tema e non c'è.
   */
  val items: Set<EngineAppearanceItem>
    get() = buildSet {
      if (themeMode != null) add(EngineAppearanceItem.Theme)
      if (accent != null) add(EngineAppearanceItem.Accent)
      if (glassPreference != null) add(EngineAppearanceItem.Glass)
      if (textScale != null) add(EngineAppearanceItem.TextScale)
      if (highContrast != null) add(EngineAppearanceItem.Contrast)
      if (reducedMotion != null) add(EngineAppearanceItem.Motion)
    }

  /** F8.78 · Le stesse scelte senza le voci [local] (le eccezioni locali dell'app): su quelle resta il valore dell'app. */
  fun except(local: Set<EngineAppearanceItem>): EngineAppearanceLayer = if (local.isEmpty()) {
    this
  } else {
    copy(
      themeMode = themeMode.takeUnless { EngineAppearanceItem.Theme in local },
      accent = accent.takeUnless { EngineAppearanceItem.Accent in local },
      glassPreference = glassPreference.takeUnless { EngineAppearanceItem.Glass in local },
      textScale = textScale.takeUnless { EngineAppearanceItem.TextScale in local },
      highContrast = highContrast.takeUnless { EngineAppearanceItem.Contrast in local },
      reducedMotion = reducedMotion.takeUnless { EngineAppearanceItem.Motion in local },
    )
  }

  /**
   * F8.78 · [applyTo] con le eccezioni locali dell'app: sulle voci [local] vince l'app, sulle altre lo Store. La regola
   * di chi vince diventa: **eccezione locale dell'app, poi eccezione dell'app nello Store, poi tema comune, poi valori
   * dell'app**.
   */
  fun applyTo(own: EngineSettings, local: Set<EngineAppearanceItem>): EngineSettings = except(local).applyTo(own)

  /** F8.78 · Chi decide ogni voce con le eccezioni locali [local], per la sezione Aspetto. */
  fun origin(local: Set<EngineAppearanceItem>): EngineAppearanceOrigin = EngineAppearanceOrigin(shared = items, local = local)

  companion object {
    val EMPTY = EngineAppearanceLayer()

    /** L'accento comune «il colore di ogni app»: ogni app torna al suo marchio. */
    const val ACCENT_APP = "app"

    /** L'accento comune «i colori del sistema» (Android 12+; sotto, il marchio dell'app). */
    const val ACCENT_SYSTEM = "system"
  }
}

/**
 * F8.78 (M-92 di Pampa Mail, D-81) · L'aspetto di un'app **con le sue eccezioni locali**: le impostazioni dell'app
 * ([own]) e le voci che l'app ha cambiato da sé mentre c'era lo Store ([local]). È quello che [EngineSettingsStore]
 * salva; un'app con un suo archivio delle impostazioni (Pampa Mail le tiene in `SharedPreferences`) tiene questi due
 * campi e chiama le stesse regole, così tutte le app Pampa si comportano uguale.
 *
 * - **Con lo Store** ([shown] con uno strato non nullo): le voci in [local] valgono come le ha scelte l'app, le altre
 *   seguono lo Store. Toccare una voce nella sezione Aspetto ([change]) la cambia **solo in quest'app** e la segna come
 *   eccezione locale; lo Store non si apre e non si scrive. [followShared] toglie le eccezioni e la voce torna a
 *   seguire lo Store.
 * - **Senza Store** (strato `null`): [local] non conta, [change] scrive le impostazioni come sempre e non segna niente.
 */
data class EngineLocalAppearance(
  val own: EngineSettings = EngineSettings(),
  val local: Set<EngineAppearanceItem> = emptySet(),
) {
  /** Quello che il tema dipinge e la sezione mostra: [own] con sopra lo strato comune [shared], tranne le voci [local]. */
  fun shown(shared: EngineAppearanceLayer?): EngineSettings = shared?.applyTo(own, local) ?: own

  /** Chi decide ogni voce, per la sezione Aspetto; `null` senza Store (la sezione è quella di sempre). */
  fun origin(shared: EngineAppearanceLayer?): EngineAppearanceOrigin? = shared?.origin(local)

  /**
   * Un tocco nella sezione Aspetto: la sezione mostrava [shown] e chiede [next]. Con lo Store le voci che cambiano
   * ([EngineAppearanceItem.changed]) passano in [own] e diventano eccezioni locali; le voci non toccate restano come
   * sono in [own] (sotto lo Store), così non si congela in [own] un valore che era dello Store. Nero assoluto e aptica
   * sono sempre dell'app: cambiano in [own] e non sono eccezioni. Senza Store ([shared] `null`) [own] diventa [next].
   */
  fun change(shared: EngineAppearanceLayer?, shown: EngineSettings, next: EngineSettings): EngineLocalAppearance {
    if (shared == null) return copy(own = next)
    val items = EngineAppearanceItem.changed(shown, next)
    var s = own
    if (EngineAppearanceItem.Theme in items) {
      s = s.copy(themeMode = next.themeMode, amoledEnabled = next.amoledEnabled)
    } else if (isPureBlack(next) != isPureBlack(shown)) {
      // Il nero cambia da solo: il tema resta quello che segue lo Store, e il nero resta un interruttore sotto «Scuro».
      s = s.copy(themeMode = if (s.themeMode == ThemeMode.AMOLED) ThemeMode.DARK else s.themeMode, amoledEnabled = isPureBlack(next))
    }
    if (EngineAppearanceItem.Accent in items) {
      s = s.copy(accentMode = next.accentMode, customAccentName = next.customAccentName, dynamicColorEnabled = next.dynamicColorEnabled)
    }
    if (EngineAppearanceItem.Glass in items) s = s.copy(glassPreference = next.glassPreference)
    if (EngineAppearanceItem.TextScale in items) s = s.copy(textScale = next.textScale)
    if (EngineAppearanceItem.Contrast in items) s = s.copy(highContrast = next.highContrast)
    if (EngineAppearanceItem.Motion in items) s = s.copy(reducedMotion = next.reducedMotion)
    if (next.hapticsEnabled != shown.hapticsEnabled) s = s.copy(hapticsEnabled = next.hapticsEnabled)
    if (next.hapticsStrength != shown.hapticsStrength) s = s.copy(hapticsStrength = next.hapticsStrength)
    return EngineLocalAppearance(own = s, local = local + items)
  }

  /** [change] a partire da quello che si vede adesso con [shared]. */
  fun change(shared: EngineAppearanceLayer?, next: EngineSettings): EngineLocalAppearance = change(shared, shown(shared), next)

  /**
   * «Torna a seguire Pampa Store»: toglie le eccezioni locali di [items] (di serie tutte). Le impostazioni dell'app non
   * cambiano: tornano sotto lo Store, e dove lo Store non sceglie niente resta il valore dell'app.
   */
  fun followShared(items: Set<EngineAppearanceItem> = EngineAppearanceItem.All): EngineLocalAppearance =
    if (local.none { it in items }) this else copy(local = local - items)

  private fun isPureBlack(settings: EngineSettings) = settings.amoledEnabled || settings.themeMode == ThemeMode.AMOLED
}

/**
 * F10.8 · Una sorgente dell'aspetto comune. La dà `engine-account` (l'aspetto di Pampa Store, che funziona anche senza
 * account): basta averlo fra le dipendenze, e [EngineSettingsStore] la trova da sé con `ServiceLoader`, come i moduli dei
 * visori. Niente codice nell'`Application`. Senza `engine-account`, o senza Store, l'app ha il suo tema di sempre (R1).
 */
interface EngineSharedAppearance {
  /**
   * Le scelte comuni per quest'app, già con la sua eccezione sopra; `null` quando la sorgente non c'è (lo Store manca,
   * o è firmato da altri): allora vale solo l'app. Il primo valore arriva presto (dalla copia locale), poi a ogni cambio.
   */
  fun layer(context: Context): Flow<EngineAppearanceLayer?>

  /**
   * L'eccezione di quest'app: [followShared] `true` torna al tema comune; `false` tiene i campi non nulli di
   * [exception] (gli altri seguono il comune). Scrive la sorgente, non l'app (sul telefono scrive solo lo Store).
   */
  suspend fun setException(context: Context, followShared: Boolean, exception: EngineAppearanceLayer?)

  companion object {
    @Volatile private var manual: EngineSharedAppearance? = null
    @Volatile private var manualSet = false
    @Volatile private var discovered: Array<EngineSharedAppearance?>? = null

    /** La sorgente di questo processo: quella installata a mano ([install]), o quella trovata, o `null`. */
    fun current(): EngineSharedAppearance? = if (manualSet) manual else discover()

    /**
     * Mette a mano la sorgente (le prove, o un'app che vuole la sua). `null` toglie l'aspetto comune; [reset] torna a
     * quella trovata.
     */
    fun install(source: EngineSharedAppearance?) {
      manual = source
      manualSet = true
    }

    /** Torna alla sorgente trovata con `ServiceLoader`. */
    fun reset() {
      manual = null
      manualSet = false
    }

    private fun discover(): EngineSharedAppearance? {
      discovered?.let { return it[0] }
      synchronized(this) {
        discovered?.let { return it[0] }
        // La forma che R8 riconosce: `ServiceLoader.load(X::class.java, X::class.java.classLoader)`.
        val found = try {
          ServiceLoader.load(EngineSharedAppearance::class.java, EngineSharedAppearance::class.java.classLoader).iterator().let { if (it.hasNext()) it.next() else null }
        } catch (_: ServiceConfigurationError) {
          null
        }
        discovered = arrayOf(found)
        return found
      }
    }
  }
}
