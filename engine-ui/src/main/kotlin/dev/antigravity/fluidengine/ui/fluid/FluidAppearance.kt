package dev.antigravity.fluidengine.ui.fluid

import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.rememberFluidHaptics
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidDefaultBrand
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresets
import dev.antigravity.fluidengine.ui.theme.fluidAccentPresetsOf
import dev.antigravity.fluidengine.ui.theme.FluidIrisPreset
import dev.antigravity.fluidengine.ui.theme.findFluidAccentPreset
import dev.antigravity.fluidengine.ui.theme.fluidAccentPickerPresets
import dev.antigravity.fluidengine.ui.theme.isIrisAccentName
import dev.antigravity.fluidengine.ui.theme.usesIrisBrand

/**
 * Quale accento e' scelto, nei termini in cui lo offre un selettore: **tre strade**, non il prodotto
 * di due campi di [EngineSettings].
 *
 * `EngineSettings` descrive l'accento con una modalita' ([AccentMode]) piu' un nome di preset che ha
 * senso solo in una delle tre, piu' un interruttore del colore dinamico che ha senso solo in un'altra.
 * Chi disegna un selettore ragiona per "quale pallino e' acceso", e ogni app se lo e' ricostruito
 * da se' — compreso il caso che costava un bug: `DYNAMIC` salvato su un telefono che non lo supporta
 * (o con il colore dinamico spento) non e' un pallino acceso, e il tema ripiega sul marchio.
 * [FluidAppearance.accentChoice] e [FluidAppearance.withAccent] sono quella traduzione, in un posto
 * solo e senza Compose.
 */
@Immutable
sealed interface FluidAccentChoice {
  /** Il colore dell'app: il marchio passato a `FluidTheme`. */
  data object Brand : FluidAccentChoice

  /** Quello dello sfondo del telefono (Android 12+). */
  data object Dynamic : FluidAccentChoice

  /** Uno dei preset del selettore, per nome (`AccentPreset.name`). */
  data class Preset(val name: String) : FluidAccentChoice
}

/**
 * Le parole della sezione "Aspetto".
 *
 * La sezione legge le risorse Android quando mostra le righe (F8.117). Un'app può tradurre le risorse
 * con i nomi «fluid_appearance_…» oppure passare un proprio insieme di parole, che ha la precedenza.
 * Il costruttore resta in italiano, [english] in inglese e [of] sceglie fra le due lingue senza risorse.
 * [fromResources] usa le parole della configurazione Android dell'app anche fuori dalla sezione.
 */
@Immutable
data class FluidAppearanceStrings(
  val title: String = "Aspetto",
  val themeSystem: String = "Sistema",
  val themeSystemDetail: String = "Segue le impostazioni del telefono.",
  val themeLight: String = "Chiaro",
  val themeDark: String = "Scuro",
  val pureBlack: String = "Nero assoluto",
  val pureBlackDetail: String = "Sfondi neri nel tema scuro, per gli schermi OLED.",
  val accent: String = "Accento",
  val accentDynamic: String = "Colori di sistema",
  val glass: String = "Vetro",
  val glassDetail: String = "Superfici di vetro dove la schermata le prevede.",
  val haptics: String = "Aptica",
  val hapticsDetail: String = "Le vibrazioni che accompagnano i tocchi.",
  /** Il cursore del vetro (4.0): il titolo, e le parole dei due estremi (F10.8c: «Trasparente» e «Di serie»). */
  val glassPreference: String = "Aspetto del vetro",
  val glassPreferenceDetail: String = "Da trasparente, che lascia vedere ciò che c'è dietro, al vetro di serie, più sfocato.",
  val glassPreferenceTransparent: String = "Trasparente",
  val glassPreferenceDefault: String = "Di serie",
  /** Non si usa più dalla F10.8c (il cursore finisce a «Di serie»): resta per le app che lo passano già. */
  val glassPreferenceColored: String = "Colorato",
  val glassMotionLight: String = "Luce in movimento",
  val glassMotionLightDetail: String = "I riflessi del vetro seguono l'inclinazione del dispositivo.",
  /**
   * F8.78 · Con Pampa Store (`fluidAppearanceSection(shared = …)`), sotto la voce scelta: il valore viene dallo Store
   * ([fromShared]) o è un'eccezione di quest'app ([localChoice]).
   */
  val fromShared: String = "Da Pampa Store",
  val localChoice: String = "Solo in quest'app",
  /** F8.78 · La riga che toglie le eccezioni di quest'app, quando ce n'è almeno una. */
  val followShared: String = "Torna a seguire Pampa Store",
  val followSharedDetail: String = "Le scelte fatte in quest'app tornano quelle di Pampa Store.",
) {
  /** Il nome di una delle tre voci di tema. [ThemeMode.AMOLED] e' "Scuro": il nero e' un interruttore. */
  fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> themeSystem
    ThemeMode.LIGHT -> themeLight
    ThemeMode.DARK, ThemeMode.AMOLED -> themeDark
  }

  companion object {
    private val ByLanguage = FluidLanguageWords({ FluidAppearanceStrings() }, { english() })

    /** F8.53 · Le parole senza risorse Android: `FluidAppearanceStrings()` in italiano, [english] altrimenti. */
    @JvmStatic
    fun of(language: FluidLanguage): FluidAppearanceStrings = ByLanguage.of(language)

    /** F8.117 · Le parole nelle risorse Android dell'app, con l'inglese di ripiego per le traduzioni mancanti. */
    @JvmStatic
    fun fromResources(resources: Resources): FluidAppearanceStrings = FluidAppearanceStrings(
      title = resources.getString(R.string.fluid_appearance_title),
      themeSystem = resources.getString(R.string.fluid_appearance_theme_system),
      themeSystemDetail = resources.getString(R.string.fluid_appearance_theme_system_detail),
      themeLight = resources.getString(R.string.fluid_appearance_theme_light),
      themeDark = resources.getString(R.string.fluid_appearance_theme_dark),
      pureBlack = resources.getString(R.string.fluid_appearance_pure_black),
      pureBlackDetail = resources.getString(R.string.fluid_appearance_pure_black_detail),
      accent = resources.getString(R.string.fluid_appearance_accent),
      accentDynamic = resources.getString(R.string.fluid_appearance_accent_dynamic),
      glass = resources.getString(R.string.fluid_appearance_glass),
      glassDetail = resources.getString(R.string.fluid_appearance_glass_detail),
      haptics = resources.getString(R.string.fluid_appearance_haptics),
      hapticsDetail = resources.getString(R.string.fluid_appearance_haptics_detail),
      glassPreference = resources.getString(R.string.fluid_appearance_glass_preference),
      glassPreferenceDetail = resources.getString(R.string.fluid_appearance_glass_preference_detail),
      glassPreferenceTransparent = resources.getString(R.string.fluid_appearance_glass_preference_transparent),
      glassPreferenceDefault = resources.getString(R.string.fluid_appearance_glass_preference_default),
      glassPreferenceColored = resources.getString(R.string.fluid_appearance_glass_preference_colored),
      glassMotionLight = resources.getString(R.string.fluid_appearance_glass_motion_light),
      glassMotionLightDetail = resources.getString(R.string.fluid_appearance_glass_motion_light_detail),
      fromShared = resources.getString(R.string.fluid_appearance_from_shared),
      localChoice = resources.getString(R.string.fluid_appearance_local_choice),
      followShared = resources.getString(R.string.fluid_appearance_follow_shared),
      followSharedDetail = resources.getString(R.string.fluid_appearance_follow_shared_detail),
    )

    /** F8.53 · Le stesse parole in inglese. */
    fun english(): FluidAppearanceStrings = FluidAppearanceStrings(
      title = "Appearance",
      themeSystem = "System",
      themeSystemDetail = "Follows the phone's settings.",
      themeLight = "Light",
      themeDark = "Dark",
      pureBlack = "Pure black",
      pureBlackDetail = "Black backgrounds in the dark theme, for OLED screens.",
      accent = "Accent",
      accentDynamic = "System colors",
      glass = "Glass",
      glassDetail = "Glass surfaces where the screen has them.",
      haptics = "Haptics",
      hapticsDetail = "The vibrations that go with your taps.",
      glassPreference = "Glass appearance",
      glassPreferenceDetail = "From clear, which shows what's behind it, to the default glass, which is more blurred.",
      glassPreferenceTransparent = "Clear",
      glassPreferenceDefault = "Default",
      glassPreferenceColored = "Tinted",
      glassMotionLight = "Light in motion",
      glassMotionLightDetail = "The glass reflections follow the tilt of the device.",
      fromShared = "From Pampa Store",
      localChoice = "Only in this app",
      followShared = "Follow Pampa Store again",
      followSharedDetail = "Choices made in this app go back to the ones in Pampa Store.",
    )
  }
}

/**
 * La traduzione fra quello che una pagina "Aspetto" mostra e [EngineSettings].
 *
 * Tutto puro, perche' sono le regole che le app sbagliavano e che si possono provare senza disegnare
 * niente. Un'app che ha un suo modello di impostazioni ma usa il selettore le chiama dal proprio
 * store (`store.update { FluidAppearance.withAccent(it, choice) }`); chi usa `EngineSettingsStore`
 * le ha gia' nella sezione.
 */
object FluidAppearance {

  /**
   * Le voci di tema che la sezione offre, nell'ordine in cui le disegna.
   *
   * Tre e non quattro: [ThemeMode.AMOLED] non e' un tema ma "scuro, con il nero vero", ed e' un
   * interruttore sotto di esse (`EngineSettings.amoledEnabled` dice la stessa cosa). Quattro righe
   * volevano dire che il nero era un'alternativa a "Scuro", e invece ne e' un modo.
   */
  val ThemeChoices: List<ThemeMode> = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)

  /** La voce di tema che risulta scelta: `AMOLED` e' "Scuro". */
  fun themeChoice(settings: EngineSettings): ThemeMode =
    if (settings.themeMode == ThemeMode.AMOLED) ThemeMode.DARK else settings.themeMode

  /** Se il nero e' vero: `amoledEnabled` o il tema `AMOLED`, che producono la stessa tavolozza. */
  fun isPureBlack(settings: EngineSettings): Boolean =
    settings.amoledEnabled || settings.themeMode == ThemeMode.AMOLED

  /**
   * Il tema scelto, **senza perdere il nero** di chi lo aveva.
   *
   * Chi era in `AMOLED` e sceglie "Chiaro" non vuole il nero scuro quando tornera' al tema scuro:
   * `AMOLED` si piega in `amoledEnabled = true`, e il tema nuovo e' quello scelto. Chiedere
   * [ThemeMode.AMOLED] (che la sezione non offre) vuol dire scuro e nero.
   */
  fun withThemeMode(settings: EngineSettings, mode: ThemeMode): EngineSettings = settings.copy(
    themeMode = if (mode == ThemeMode.AMOLED) ThemeMode.DARK else mode,
    amoledEnabled = isPureBlack(settings) || mode == ThemeMode.AMOLED,
  )

  /**
   * Il nero acceso o spento.
   *
   * Spegnerlo da `AMOLED` porta a `DARK`: lasciare `AMOLED` con `amoledEnabled = false` darebbe un
   * interruttore spento sopra una tavolozza ancora nera.
   */
  fun withPureBlack(settings: EngineSettings, on: Boolean): EngineSettings = settings.copy(
    themeMode = if (settings.themeMode == ThemeMode.AMOLED) ThemeMode.DARK else settings.themeMode,
    amoledEnabled = on,
  )

  /**
   * Il nome della scelta: stesso nome, o colore `#rrggbb` uguale o più vicino (aspetto comune di Pampa Store).
   * Iris ha il nome salvabile `iris`, anche quando si presenta come marchio. Senza una scelta valida
   * resta il nome storico del marchio. Per sapere quale pallino accendere, usa [accentChoice].
   */
  fun presetName(name: String, presets: List<AccentPreset> = fluidAccentPresets): String =
    findFluidAccentPreset(name, presets, FluidDefaultBrand)?.name ?: FluidDefaultBrand.name

  /**
   * Quale pallino e' acceso.
   *
   * @param dynamicSupported se il telefono offre il colore dinamico (Android 12+). `DYNAMIC` salvato
   *   senza o con `dynamicColorEnabled = false` e' [FluidAccentChoice.Brand]: e' quello che il tema
   *   disegna, e un selettore deve dire quello che si vede.
   */
  fun accentChoice(
    settings: EngineSettings,
    presets: List<AccentPreset> = fluidAccentPresets,
    dynamicSupported: Boolean,
  ): FluidAccentChoice = accentChoice(settings, presets, dynamicSupported, FluidDefaultBrand)

  internal fun accentChoice(
    settings: EngineSettings,
    presets: List<AccentPreset>,
    dynamicSupported: Boolean,
    brand: AccentPreset,
  ): FluidAccentChoice = when (settings.accentMode) {
    AccentMode.BRAND -> FluidAccentChoice.Brand
    AccentMode.DYNAMIC ->
      if (dynamicSupported && settings.dynamicColorEnabled) FluidAccentChoice.Dynamic else FluidAccentChoice.Brand
    AccentMode.CUSTOM_PRESET -> presetChoice(settings.customAccentName, presets, brand) ?: FluidAccentChoice.Brand
  }

  internal fun presetChoice(name: String, presets: List<AccentPreset>, brand: AccentPreset): FluidAccentChoice? =
    findFluidAccentPreset(name, presets, brand)?.let { preset ->
      if (preset === FluidIrisPreset && brand.usesIrisBrand()) FluidAccentChoice.Brand
      else FluidAccentChoice.Preset(preset.name)
    }

  /**
   * L'accento scelto, nei campi di [EngineSettings].
   *
   * Scegliere [FluidAccentChoice.Dynamic] **riaccende** `dynamicColorEnabled`: chi tocca "Colori di
   * sistema" vuole quelli, e un interruttore spento in un altro punto non deve farlo ripiegare in
   * silenzio sul marchio.
   */
  fun withAccent(settings: EngineSettings, choice: FluidAccentChoice): EngineSettings = when (choice) {
    FluidAccentChoice.Brand -> settings.copy(accentMode = AccentMode.BRAND)
    FluidAccentChoice.Dynamic -> settings.copy(accentMode = AccentMode.DYNAMIC, dynamicColorEnabled = true)
    is FluidAccentChoice.Preset -> settings.copy(
      accentMode = AccentMode.CUSTOM_PRESET,
      customAccentName = choice.name,
    )
  }

  /** Il nome da mostrare per la scelta: quello del marchio, "colori di sistema", o l'etichetta del preset. */
  fun accentLabel(
    choice: FluidAccentChoice,
    brandLabel: String,
    dynamicLabel: String,
    presets: List<AccentPreset> = fluidAccentPresets,
  ): String = when (choice) {
    FluidAccentChoice.Brand -> brandLabel
    FluidAccentChoice.Dynamic -> dynamicLabel
    is FluidAccentChoice.Preset -> if (isIrisAccentName(choice.name)) {
      FluidDefaultBrand.label
    } else {
      presets.firstOrNull { it.name.equals(choice.name, ignoreCase = true) }?.label ?: choice.name
    }
  }

  /**
   * Se accendere l'aptica deve far sentire subito un colpo.
   *
   * L'interruttore ha gia' "vibrato" nel momento del tocco, ma con l'aptica ancora spenta, cioe' per
   * niente: chi la accende non sentirebbe mai com'e' fatta. Il primo colpo parte quando
   * l'impostazione arriva (era `false`, adesso `true`); il primo valore letto non conta, altrimenti
   * ogni apertura della pagina con l'aptica accesa vibrerebbe.
   */
  fun hapticsPreview(previous: Boolean?, now: Boolean): Boolean = previous == false && now

  /**
   * Le righe del gruppo degli interruttori, nell'ordine in cui si disegnano (3.0.4): il vetro (solo se l'app lo
   * ha dato) e l'aptica. Vuoto quando non ce n'e' nessuna: il gruppo non si disegna, perche' un contenitore
   * senza righe e' un rettangolo vuoto con un margine.
   */
  fun switchRows(glassRow: Boolean, haptics: Boolean): List<FluidAppearanceSwitch> = buildList {
    if (glassRow) add(FluidAppearanceSwitch.Glass)
    if (haptics) add(FluidAppearanceSwitch.Haptics)
  }

  /**
   * F8.78 · Chi decide la voce [item], in parole, per il sottotitolo della sezione: [FluidAppearanceStrings.localChoice]
   * se è un'eccezione di quest'app, [FluidAppearanceStrings.fromShared] se il valore viene dallo Store, `null` senza
   * Store ([shared] `null`) o se lo Store su quella voce non sceglie niente (vale l'app, come sempre).
   */
  fun originLabel(item: EngineAppearanceItem, shared: EngineAppearanceOrigin?, strings: FluidAppearanceStrings): String? = when {
    shared == null -> null
    shared.isLocal(item) -> strings.localChoice
    shared.isFromShared(item) -> strings.fromShared
    else -> null
  }

  /** F8.78 · Il sottotitolo di una voce con sotto chi la decide ([origin]), su una riga sua; senza [origin] è [subtitle]. */
  fun withOrigin(subtitle: String, origin: String?): String = when {
    origin == null -> subtitle
    subtitle.isBlank() -> origin
    else -> "$subtitle\n$origin"
  }

  /** F8.78 · Se la sezione mostra la riga «Torna a seguire Pampa Store»: con lo Store, almeno un'eccezione, e chi la tocca. */
  fun showsFollowShared(shared: EngineAppearanceOrigin?, hasCallback: Boolean): Boolean =
    shared != null && shared.hasLocal && hasCallback

  /**
   * R37 · E-120 (Pampa Archive) · **Il testo breve per il sottotitolo di una riga «Aspetto»** che apre l'Aspetto in una pagina
   * a parte, come in Pampa Mail: «Sistema · Indaco · Da Pampa Store». Il tema, poi l'accento, poi chi li decide:
   *
   * - **il tema** è quello che la sezione mostra scelto ([themeChoice], parole di [FluidAppearanceStrings.themeLabel]: il
   *   nero assoluto è «Scuro»);
   * - **l'accento** è quello che il tema disegna davvero ([accentChoice] con [accentLabel]): il nome del [brand], quello di
   *   un preset, o [FluidAppearanceStrings.accentDynamic] se il colore dinamico c'è;
   * - **la provenienza** sta in fondo, ed è una sola: con almeno un'eccezione locale ([EngineAppearanceOrigin.hasLocal],
   *   su qualunque voce) dice [FluidAppearanceStrings.localChoice] («Solo in quest'app») **al posto** della provenienza;
   *   altrimenti, se lo Store sceglie almeno una voce, [FluidAppearanceStrings.fromShared] («Da Pampa Store»). Senza Store
   *   ([origin] `null`), o con uno Store che non sceglie niente, non c'è: «Sistema · Indaco».
   *
   * Una riga sola: i pezzi sono separati da « · », come l'autore e la licenza di una riga di licenze (un segno, non una
   * parola: non si traduce). Le parole sono quelle già della sezione; di una lingua diversa dall'italiano parla
   * `FluidAppearanceStrings.english()` o [FluidAppearanceStrings.fromResources]. Pura: la usa chi ha già le sue
   * impostazioni (`EngineSettingsStore.settings`) e il suo [origin] (`EngineSettingsStore.appearanceOrigin`).
   *
   * ```
   * FluidListRow(
   *   title = strings.title,
   *   subtitle = FluidAppearance.summary(settings, origin, strings, brand = ArchiveBrand),
   *   onClick = { nav.navigate("aspetto") },
   * )
   * ```
   *
   * @param brand il marchio dell'app, come lo passa a `FluidTheme` e a `fluidAppearanceSection` (di serie Iris).
   * @param presets i preset con le loro etichette nella lingua giusta (di serie quelli della lingua dell'app).
   * @param dynamicSupported se il telefono offre il colore dinamico (Android 12+) **e** l'app lo offre: la pagina
   *   dell'Aspetto di quest'app passa `dynamicAccent`. `DYNAMIC` salvato dove non c'è dice il marchio, come il tema.
   */
  fun summary(
    settings: EngineSettings,
    origin: EngineAppearanceOrigin?,
    strings: FluidAppearanceStrings,
    brand: AccentPreset = FluidDefaultBrand,
    presets: List<AccentPreset> = fluidAccentPresets,
    dynamicSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
  ): String = listOfNotNull(
    strings.themeLabel(themeChoice(settings)),
    accentLabel(accentChoice(settings, presets, dynamicSupported, brand), brand.label, strings.accentDynamic, presets),
    summaryOrigin(origin, strings),
  ).joinToString(SummarySeparator)

  /** R37 · E-120 · L'ultimo pezzo di [summary]: un'eccezione dell'app vince su «Da Pampa Store»; senza Store, niente. */
  private fun summaryOrigin(origin: EngineAppearanceOrigin?, strings: FluidAppearanceStrings): String? = when {
    origin == null -> null
    origin.hasLocal -> strings.localChoice
    origin.shared.isNotEmpty() -> strings.fromShared
    else -> null
  }

  /** R37 · E-120 · Il segno fra i pezzi di [summary]. */
  private const val SummarySeparator = " · "

  /**
   * Il valore del cursore del vetro in parole, per la riga e per TalkBack: «Trasparente» nel primo quinto, «Di serie»
   * nell'ultimo decimo (e per un valore salvato oltre, la metà colorata di prima: F10.8c,
   * [FluidGlassPreference.effective]), e altrimenti la percentuale della corsa (0% = trasparente, 100% = di serie). Un
   * valore non finito è di serie.
   */
  fun glassPreferenceLabel(value: Float, strings: FluidAppearanceStrings): String {
    val clarity = FluidGlassPreference.clarityOf(FluidGlassPreference.effective(value))
    return when {
      clarity <= 0.2f -> strings.glassPreferenceTransparent
      clarity >= 0.9f -> strings.glassPreferenceDefault
      else -> "${kotlin.math.round(clarity * 100f).toInt()}%"
    }
  }
}

/** Una riga del gruppo degli interruttori di `fluidAppearanceSection`. Vedi [FluidAppearance.switchRows]. */
enum class FluidAppearanceSwitch { Glass, Haptics }

/**
 * Il colore che il telefono darebbe con i colori dinamici, o `null` se non li offre.
 *
 * Il pallino "Colori di sistema" mostra **il colore vero** e non una parola: scegliere e' guardare, e
 * un pallino grigio che dice "dinamico" non dice cosa si ottiene. Sotto Android 12 non c'e', e il
 * pallino non si disegna.
 */
@Composable
internal fun fluidDynamicAccentColor(isDark: Boolean): Color? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
  val context = LocalContext.current
  return if (isDark) dynamicDarkColorScheme(context).primary else dynamicLightColorScheme(context).primary
}

/**
 * Il selettore dell'accento: una fila di pallini, il marchio dell'app, i colori di sistema e i preset.
 *
 * Questa e' la forma a [FluidAccentChoice], per un'app che ha un suo modello di impostazioni (come
 * ClasseViva, che salva l'accento in un `AppSettings` suo e traduce al bordo); l'altra, a
 * [EngineSettings], e' per chi usa lo store dell'engine.
 *
 * Ogni pallino e' un `FluidColorDot`: bersaglio da 48 dp, ruolo `RadioButton` e nome per chi legge lo
 * schermo, perche' un colore da solo non e' un'etichetta. Il gruppo e' un `selectableGroup`, e a
 * capo va da se' se non ci stanno tutti.
 *
 * @param presets i tre preset di serie con le etichette nella lingua del telefono (F8.53 · K-09.2:
 *   «Verde» in italiano, «Green» altrimenti). Iris compare una sola volta, come marchio o come scelta di famiglia.
 * @param dynamicColor il colore di sistema; `null` nasconde il pallino (di serie: lo chiede al
 *   telefono, e sotto Android 12 non c'e').
 * @param brandLabel il nome del marchio: lo e' per chi legge lo schermo, e per la sezione che lo scrive.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FluidAccentPicker(
  selected: FluidAccentChoice,
  onSelect: (FluidAccentChoice) -> Unit,
  modifier: Modifier = Modifier,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresetsOf(fluidLanguage()),
  dynamicColor: Color? = fluidDynamicAccentColor(GlassDefaults.isDarkSurface()),
  brandLabel: String = brand.label,
  dynamicLabel: String = stringResource(R.string.fluid_appearance_accent_dynamic),
) {
  // Lo dice il tema, non la luminanza del fondo: con il fondo trasparente (un'immagine dietro la
  // pagina) la luminanza e' zero, e ogni pallino sarebbe quello scuro.
  val isDark = GlassDefaults.isDarkSurface()
  val options = fluidAccentPickerPresets(presets, brand)
  val choice = if (selected is FluidAccentChoice.Preset) {
    FluidAppearance.presetChoice(selected.name, presets, brand) ?: selected
  } else {
    selected
  }
  FlowRow(
    modifier = modifier.selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(AccentDotGap),
    verticalArrangement = Arrangement.spacedBy(AccentDotGap),
  ) {
    FluidColorDot(
      color = brand.resolve(isDark),
      selected = choice == FluidAccentChoice.Brand,
      onClick = { onSelect(FluidAccentChoice.Brand) },
      label = brandLabel,
    )
    if (dynamicColor != null) {
      FluidColorDot(
        color = dynamicColor,
        selected = choice == FluidAccentChoice.Dynamic,
        onClick = { onSelect(FluidAccentChoice.Dynamic) },
        label = dynamicLabel,
      )
    }
    options.forEach { preset ->
      FluidColorDot(
        color = preset.resolve(isDark),
        selected = choice is FluidAccentChoice.Preset && choice.name == preset.name,
        onClick = { onSelect(FluidAccentChoice.Preset(preset.name)) },
        label = preset.label,
      )
    }
  }
}

/**
 * Il selettore dell'accento che parla [EngineSettings]: sceglie il pallino, restituisce le
 * impostazioni nuove (e non le chiama se non cambia niente).
 */
@Composable
fun FluidAccentPicker(
  settings: EngineSettings,
  onSettingsChange: (EngineSettings) -> Unit,
  modifier: Modifier = Modifier,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresetsOf(fluidLanguage()),
  dynamicColor: Color? = fluidDynamicAccentColor(GlassDefaults.isDarkSurface()),
  brandLabel: String = brand.label,
  dynamicLabel: String = stringResource(R.string.fluid_appearance_accent_dynamic),
) {
  FluidAccentPicker(
    selected = FluidAppearance.accentChoice(settings, presets, dynamicSupported = dynamicColor != null, brand = brand),
    onSelect = { choice ->
      val next = FluidAppearance.withAccent(settings, choice)
      if (next != settings) onSettingsChange(next)
    },
    modifier = modifier,
    brand = brand,
    presets = presets,
    dynamicColor = dynamicColor,
    brandLabel = brandLabel,
    dynamicLabel = dynamicLabel,
  )
}

// La lista si dichiara fuori dalla composizione. Il valore di serie distingue i parametri
// omessi da quelli espliciti, compreso un titolo vuoto o null, fino a quando si compone ogni item.
private val AppearanceStringsFromResources = FluidAppearanceStrings(title = String(charArrayOf()))

@Composable
private fun appearanceStrings(strings: FluidAppearanceStrings): FluidAppearanceStrings {
  if (strings !== AppearanceStringsFromResources) return strings
  val resources = LocalResources.current
  val configuration = LocalConfiguration.current
  return remember(resources, configuration) { FluidAppearanceStrings.fromResources(resources) }
}

/**
 * La sezione "Aspetto" di una pagina di impostazioni: tema, nero assoluto, accento, aptica e (se
 * l'app ce l'ha) vetro, gia' mappati su [EngineSettings].
 *
 * Una estensione di `LazyListScope` e non una schermata, per la stessa ragione di
 * `fluidLicensesSection`: ogni app ha gia' la sua pagina "Impostazioni", con la sua testata e il suo
 * ordine, e una seconda schermata sarebbe un posto in piu' in cui andare e dimenticarsi. Piu' app
 * avevano riscritto la stessa pagina — chi con righe a spunta, chi con un controllo a segmenti, chi
 * con un tasto per ogni preset — e la differenza fra una versione e l'altra era quasi tutta nei bug.
 *
 * Cosa fa, in tre gruppi dentro una testata:
 *
 *  * **tema**: Sistema / Chiaro / Scuro come righe di scelta (spunta a destra), e sotto "Nero
 *    assoluto", un interruttore, spento nel tema chiaro dove non ha effetto. `AMOLED` si legge come
 *    "Scuro" + nero acceso: vedi [FluidAppearance.withThemeMode];
 *  * **accento**: il nome del colore scelto e il [FluidAccentPicker] sotto;
 *  * **aptica** (e **vetro**, se passi [glassEnabled]): due interruttori. Accendere l'aptica fa
 *    sentire subito un colpo, perche' l'interruttore ha vibrato quand'era ancora spenta.
 *
 * **Il vetro non e' un campo di [EngineSettings]**, di proposito: dice se *quella schermata* ha un
 * canvas ambientale e vetro nel contenuto, ed e' una scelta dell'app (alcune ne hanno un livello, altre
 * un automatico). La riga compare solo se passi insieme [glassEnabled] e [onGlassEnabledChange]; il
 * resto e' tuo da cablare.
 *
 * [onSettingsChange] riceve l'[EngineSettings] **intero e nuovo**, e non viene chiamato se la scelta
 * non cambia niente: l'app lo scrive nel suo store (`EngineSettingsStore.update { next }`) e il tema,
 * che gia' lo osserva, fa il resto. Di serie le righe leggono le parole nelle risorse Android
 * dell'app (F8.117). Un valore esplicito di [strings] ha la precedenza.
 *
 * @param glass le tre liste in vetro, se la schermata ha un canvas ambientale (come `FluidListGroup`).
 * @param dynamicAccent offrire il pallino dei colori di sistema (dove il telefono li ha).
 * @param footnote una nota sotto la sezione, per la spiegazione che un sottotitolo farebbe troppo lunga.
 * @param keyPrefix il prefisso delle chiavi degli item, se la pagina ha due sezioni di questo tipo.
 * @param title la testata della sezione. Di serie usa la stessa fonte delle altre parole: le risorse
 *   dell'app o `strings.title` se [strings] è esplicito. `null` toglie la testata.
 * @param pureBlack la riga «Nero assoluto» sotto il tema (3.0.4); falso per un'app che non lo offre.
 * @param accent il gruppo dell'accento, con il suo selettore (3.0.4); falso per un'app con un colore solo.
 * @param haptics la riga dell'aptica (3.0.4); falso per un'app che l'ha gia' altrove. Se non resta nessuna riga
 *   nel gruppo (niente aptica e niente vetro) il gruppo non si disegna.
 * @param glassPreference il cursore del vetro (4.0), come quello di iOS 27 in Impostazioni › Aspetto: dalla F10.8c
 *   **un cursore solo**, da trasparente (0) a di serie ([FluidGlassPreference.Default], 0,5), lo stesso dello Store.
 *   La riga compare solo se passi insieme questo e [onGlassPreferenceChange]. Come per [glassEnabled], **il valore lo
 *   conserva l'app** e lo fornisce con `LocalFluidGlassPreference` attorno al suo contenuto (o in
 *   `EngineSettings.glassPreference`). Un valore salvato oltre il valore di serie (la metà colorata di prima) mette il
 *   cursore in cima, «Di serie», e il vetro è quello di serie; la riga non lo riscrive finché l'utente non muove il
 *   cursore. In cima il cursore si aggancia al valore di serie esatto.
 * @param glassMotionLight scelta dell'app per il riflesso che segue l'inclinazione. La riga compare se arriva anche
 *   [onGlassMotionLightChange]; l'app conserva la scelta e la fornisce con `LocalFluidGlassMotionLight` al tema.
 * @param shared F8.78 (M-92 di Pampa Mail, D-81) · **con Pampa Store**, chi decide ogni voce
 *   (`EngineSettingsStore.appearanceOrigin`, o `EngineLocalAppearance.origin` per un'app col suo archivio). Sotto il tema
 *   scelto, l'accento e il cursore del vetro la sezione scrive «Da Pampa Store» o «Solo in quest'app»; il resto non
 *   cambia, e ogni voce si tocca come sempre: è l'app a farne un'eccezione locale (`EngineSettingsStore.updateFromApp`),
 *   lo Store non si apre. `null` (di serie): senza Store, la sezione di sempre.
 * @param onFollowShared F8.78 · «Torna a seguire Pampa Store»: la riga compare in fondo quando [shared] ha almeno
 *   un'eccezione locale, e il tocco la chiama (`EngineSettingsStore.followShared()`, tutte le eccezioni insieme).
 */
fun LazyListScope.fluidAppearanceSection(
  settings: EngineSettings,
  onSettingsChange: (EngineSettings) -> Unit,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  glassEnabled: Boolean? = null,
  onGlassEnabledChange: ((Boolean) -> Unit)? = null,
  strings: FluidAppearanceStrings = AppearanceStringsFromResources,
  glass: Boolean = false,
  dynamicAccent: Boolean = true,
  footnote: String? = null,
  keyPrefix: String = "fluid-appearance",
  title: String? = strings.title,
  pureBlack: Boolean = true,
  accent: Boolean = true,
  haptics: Boolean = true,
  glassPreference: Float? = null,
  onGlassPreferenceChange: ((Float) -> Unit)? = null,
  glassMotionLight: Boolean? = null,
  onGlassMotionLightChange: ((Boolean) -> Unit)? = null,
  shared: EngineAppearanceOrigin? = null,
  onFollowShared: (() -> Unit)? = null,
) {
  // Una modifica che non cambia niente non e' una modifica: lo store non la riscrive e il flusso non
  // si muove per niente. Tocca la riga gia' scelta, ed e' il caso piu' comune di tutti.
  val emit: (EngineSettings) -> Unit = { next -> if (next != settings) onSettingsChange(next) }

  if (title != null) {
    item(key = "$keyPrefix-header") {
      val heading = if (title === AppearanceStringsFromResources.title) {
        stringResource(R.string.fluid_appearance_title)
      } else {
        title
      }
      FluidSectionHeader(title = heading)
    }
  }
  item(key = "$keyPrefix-theme") {
    val words = appearanceStrings(strings)
    val choice = FluidAppearance.themeChoice(settings)
    // F8.78: con lo Store, sotto la voce scelta chi l'ha decisa.
    val themeOrigin = FluidAppearance.originLabel(EngineAppearanceItem.Theme, shared, words)
    FluidListGroup(modifier = Modifier.selectableGroup(), glass = glass) {
      FluidAppearance.ThemeChoices.forEachIndexed { index, mode ->
        if (index > 0) FluidListDivider()
        FluidChoiceRow(
          title = words.themeLabel(mode),
          subtitle = FluidAppearance.withOrigin(
            if (mode == ThemeMode.SYSTEM) words.themeSystemDetail else "",
            themeOrigin.takeIf { mode == choice },
          ),
          selected = mode == choice,
          onSelect = { emit(FluidAppearance.withThemeMode(settings, mode)) },
        )
      }
      if (pureBlack) {
        FluidListDivider()
        FluidToggleRow(
          title = words.pureBlack,
          subtitle = words.pureBlackDetail,
          checked = FluidAppearance.isPureBlack(settings),
          onCheckedChange = { emit(FluidAppearance.withPureBlack(settings, it)) },
          // Nel tema chiaro il nero non ha dove andare: l'interruttore c'e', ma non risponde.
          enabled = choice != ThemeMode.LIGHT,
        )
      }
    }
  }
  if (accent) item(key = "$keyPrefix-accent") {
    val words = appearanceStrings(strings)
    val dynamicColor = if (dynamicAccent) fluidDynamicAccentColor(GlassDefaults.isDarkSurface()) else null
    val chosen = FluidAppearance.accentChoice(settings, presets, dynamicSupported = dynamicColor != null, brand = brand)
    FluidListGroup(glass = glass) {
      FluidListRow(
        title = words.accent,
        subtitle = FluidAppearance.withOrigin(
          FluidAppearance.accentLabel(chosen, brand.label, words.accentDynamic, presets),
          FluidAppearance.originLabel(EngineAppearanceItem.Accent, shared, words),
        ),
      )
      Box(modifier = Modifier.padding(start = AccentPickerInset, end = 16.dp, bottom = 8.dp)) {
        FluidAccentPicker(
          selected = chosen,
          onSelect = { emit(FluidAppearance.withAccent(settings, it)) },
          brand = brand,
          presets = presets,
          dynamicColor = dynamicColor,
          dynamicLabel = words.accentDynamic,
        )
      }
    }
  }
  val switchRows = FluidAppearance.switchRows(
    glassRow = glassEnabled != null && onGlassEnabledChange != null,
    haptics = haptics,
  )
  val showMotionLight = glassMotionLight != null && onGlassMotionLightChange != null
  if (switchRows.isNotEmpty() || showMotionLight) item(key = "$keyPrefix-switches") {
    val words = appearanceStrings(strings)
    FluidListGroup(glass = glass) {
      switchRows.forEachIndexed { index, row ->
        if (index > 0) FluidListDivider()
        when (row) {
          FluidAppearanceSwitch.Glass -> if (glassEnabled != null && onGlassEnabledChange != null) {
            FluidToggleRow(
              title = words.glass,
              subtitle = words.glassDetail,
              checked = glassEnabled,
              onCheckedChange = onGlassEnabledChange,
            )
          }
          FluidAppearanceSwitch.Haptics -> {
            FluidToggleRow(
              title = words.haptics,
              subtitle = words.hapticsDetail,
              checked = settings.hapticsEnabled,
              onCheckedChange = { emit(settings.copy(hapticsEnabled = it)) },
            )
            FluidHapticsPreview(enabled = settings.hapticsEnabled)
          }
        }
      }
      if (glassMotionLight != null && onGlassMotionLightChange != null) {
        if (switchRows.isNotEmpty()) FluidListDivider()
        FluidToggleRow(
          title = words.glassMotionLight,
          subtitle = words.glassMotionLightDetail,
          checked = glassMotionLight,
          onCheckedChange = onGlassMotionLightChange,
        )
      }
    }
  }
  // Il cursore del vetro: un gruppo suo sotto gli interruttori, perche' e' un valore e non un si' o un no (e il gruppo
  // degli interruttori ha un tipo pubblico per le sue righe, che un valore in piu' romperebbe nelle app).
  if (glassPreference != null && onGlassPreferenceChange != null) item(key = "$keyPrefix-glass-preference") {
    val words = appearanceStrings(strings)
    FluidListGroup(glass = glass) {
      FluidSliderRow(
        title = words.glassPreference,
        subtitle = FluidAppearance.withOrigin(
          words.glassPreferenceDetail,
          FluidAppearance.originLabel(EngineAppearanceItem.Glass, shared, words),
        ),
        value = FluidGlassPreference.effective(glassPreference),
        onValueChange = onGlassPreferenceChange,
        valueLabel = FluidAppearance.glassPreferenceLabel(glassPreference, words),
        valueRange = FluidGlassPreference.Transparent..FluidGlassPreference.Default,
        snapValues = listOf(FluidGlassPreference.Default),
      )
    }
  }
  // F8.78: in fondo, perché comparire quando si tocca una voce non sposti le voci sopra sotto il dito.
  if (onFollowShared != null && FluidAppearance.showsFollowShared(shared, hasCallback = true)) {
    item(key = "$keyPrefix-follow-shared") {
      val words = appearanceStrings(strings)
      FluidListGroup(glass = glass) {
        FluidListRow(
          title = words.followShared,
          subtitle = words.followSharedDetail,
          onClick = onFollowShared,
          disclosure = false,
        )
      }
    }
  }
  if (footnote != null) {
    item(key = "$keyPrefix-footnote") {
      FluidSectionFootnote(text = footnote)
    }
  }
}

/** Il colpo di prova quando l'aptica si accende. Non disegna niente. Vedi [FluidAppearance.hapticsPreview]. */
@Composable
private fun FluidHapticsPreview(enabled: Boolean) {
  val haptics = rememberFluidHaptics()
  var previous by remember { mutableStateOf<Boolean?>(null) }
  LaunchedEffect(enabled) {
    if (FluidAppearance.hapticsPreview(previous, enabled)) haptics.play(FluidHapticEvent.ToggleOn)
    previous = enabled
  }
}

/** Lo spazio fra due pallini: i bersagli sono gia' da 48 dp, e quello che si vede fra i dischi e' quasi trenta. */
private val AccentDotGap = 4.dp

/**
 * Dove comincia la fila: il margine di una riga (16 dp) meno l'aria di un pallino dentro il suo
 * bersaglio ((48 - 30) / 2 = 9 dp), cosi' il primo disco sta allineato al testo sopra.
 */
private val AccentPickerInset = 7.dp
