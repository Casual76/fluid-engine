package dev.antigravity.fluidengine.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import dev.antigravity.fluidengine.ui.haptics.FluidHaptics
import dev.antigravity.fluidengine.ui.haptics.rememberAndroidFluidHaptics
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.content.OnConfigurationChangedProvider
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import dev.antigravity.fluidengine.ui.fluid.fluidFirstFrameFollowTheme
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.fluidTypography
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSurfaceSide
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidAuroraGlowOpacity
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalGlassMultiWindow
import dev.antigravity.fluidengine.ui.fluid.LocalGlassSystemReduceTransparency
import dev.antigravity.fluidengine.ui.fluid.rememberFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassPreference
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluid.rememberGlassMultiWindow
import dev.antigravity.fluidengine.ui.fluid.rememberGlassSystemReduceTransparency
import dev.antigravity.fluidengine.ui.glass.field.LocalGlassLightEnvironment
import dev.antigravity.fluidengine.ui.glass.field.rememberGlassLightEnvironment
import dev.antigravity.fluidengine.ui.glass.quality.android.ObserveGlassWindow
import dev.antigravity.fluidengine.ui.glass.quality.android.LocalGlassHostView
import dev.antigravity.fluidengine.foundation.AccentMode
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.foundation.FluidLanguageWords
import dev.antigravity.fluidengine.foundation.ThemeMode
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot

/**
 * The seed of an app palette.
 *
 * Large surfaces stay restrained, while containers inherit a progressively stronger trace of this
 * hue. A preset holds separate light and dark values because the same RGB colour rarely keeps its
 * character and contrast on both backgrounds.
 *
 * [poles] is optional because most accents do not need it: the historic poles (iOS indigo and
 * orange) give any blue-through-green accent a distinct secondary and tertiary for free. An accent
 * that lives *near* one of those poles — a violet next to indigo — collapses the ring instead, and
 * only then does the preset have something to say about where its relatives sit.
 */
@Immutable
data class AccentPreset(
  val name: String,
  val label: String,
  val light: Color,
  val dark: Color,
  val poles: AccentPoles? = null,
) {
  fun resolve(isDark: Boolean): Color = if (isDark) dark else light
}

/**
 * Where an accent's secondary and tertiary families are pulled towards.
 *
 * The fixed palette derives three families from one accent by blending it towards two anchor
 * colours. The anchors are constants tuned for the system presets; an accent too close to one of
 * them ends up with a secondary indistinguishable from its primary. A preset that knows its own
 * neighbourhood supplies its own anchors — and blend strengths, because an anchor chosen to
 * contrast needs a stronger pull than one chosen to harmonise.
 */
@Immutable
data class AccentPoles(
  val secondaryLight: Color,
  val secondaryDark: Color,
  val tertiaryLight: Color,
  val tertiaryDark: Color,
  val secondaryBlend: Float = 0.26f,
  val tertiaryBlend: Float = 0.22f,
)

/**
 * Names are kept from the previous palette so a stored preference still resolves; the colours are
 * the iOS system set, which is tuned for exactly this job.
 *
 * F8.53 · K-09.2: le etichette dei pallini seguono la lingua del processo ([FluidLanguage.current]).
 * I tre preset sono «Blu», «Arancio», «Verde» in italiano e «Blue», «Orange», «Green» altrimenti.
 * Le preferenze usano i nomi stabili `fluid`, `ember` e `jade`. Dalla F8.91d il selettore offre Iris una
 * volta sola, con il marchio o come scelta di famiglia. In composizione usa `fluidAccentPresetsOf(fluidLanguage())`.
 */
val fluidAccentPresets: List<AccentPreset>
  get() = fluidAccentPresetsOf(FluidLanguage.current)

/**
 * I tre preset di serie con le etichette di [language] (F8.53 · K-09.2): stessi nomi e stessi colori in ogni
 * lingua, sempre la stessa lista per la stessa lingua.
 */
fun fluidAccentPresetsOf(language: FluidLanguage): List<AccentPreset> = AccentPresetWords.of(language)

private val AccentPresetWords = FluidLanguageWords(
  italian = { accentPresets(blue = "Blu", orange = "Arancio", green = "Verde") },
  english = { accentPresets(blue = "Blue", orange = "Orange", green = "Green") },
)

private fun accentPresets(blue: String, orange: String, green: String): List<AccentPreset> = listOf(
  AccentPreset("fluid", blue, Color(0xFF007AFF), Color(0xFF0A84FF)),
  AccentPreset("ember", orange, Color(0xFFFF9500), Color(0xFFFF9F0A)),
  AccentPreset("jade", green, Color(0xFF34C759), Color(0xFF30D158)),
)

/**
 * Iris (F8.91 and F8.91d), the family accent and the default for an app without its own brand.
 *
 * [AccentMode.BRAND] means "the app's colour" rather than "a colour from the picker", so an app
 * with an identity passes its own preset to [FluidTheme] and every surface follows. Nothing else
 * has to be re-themed: the whole palette is derived from this one pair.
 */
val FluidDefaultBrand: AccentPreset = AccentPreset(
  name = "fluid",
  label = "Iris",
  light = Color(0xFF504CC7),
  dark = Color(0xFF8A89E2),
  // A, scelto da Alessio il 3/12: Iris di Mail piu' blu, con ametista e rosa di Notes piu' profondi.
  poles = AccentPoles(
    secondaryLight = Color(0xFF8242D4),
    secondaryDark = Color(0xFFB18AF0),
    tertiaryLight = Color(0xFFBE237C),
    tertiaryDark = Color(0xFFEF66BE),
    secondaryBlend = 0.55f,
    tertiaryBlend = 0.50f,
  ),
)

internal val FluidIrisPreset = FluidDefaultBrand.copy(name = "iris")
private const val LegacyIrisLightRgb = 0x5856D6
private const val LegacyIrisDarkRgb = 0x7D7AFF

internal fun isIrisAccentName(name: String): Boolean = when (name.lowercase()) {
  "iris", "ocean", "indigo", "indaco" -> true
  else -> false
}

private fun Color.accentRgb(): Int = toArgb() and 0xFFFFFF

/** Per il marchio conta il nome Iris esplicito o una differenza di al massimo 22 unità RGB in chiaro. */
internal fun AccentPreset.usesIrisBrand(): Boolean =
  name.equals(FluidIrisPreset.name, ignoreCase = true) ||
    rgbDistance(light.accentRgb(), FluidDefaultBrand.light.accentRgb()) <= 22 * 22

private fun List<AccentPreset>.withoutIrisDuplicates(irisBrand: Boolean): List<AccentPreset> = filterNot {
  isIrisAccentName(it.name) || it.light.accentRgb() == LegacyIrisLightRgb ||
    it.light.accentRgb() == FluidDefaultBrand.light.accentRgb() || (irisBrand && it.usesIrisBrand())
}

/** Un solo Iris. Il marchio della stessa famiglia occupa già il primo pallino. */
internal fun fluidAccentPickerPresets(presets: List<AccentPreset>, brand: AccentPreset): List<AccentPreset> {
  val irisBrand = brand.usesIrisBrand()
  val options = presets.withoutIrisDuplicates(irisBrand)
  return if (irisBrand) options else options + FluidIrisPreset
}

fun fluidBrandAccent(isDark: Boolean, brand: AccentPreset = FluidDefaultBrand): Color =
  brand.resolve(isDark)

internal fun fluidAccentPresetFor(
  name: String,
  presets: List<AccentPreset>,
  brand: AccentPreset = FluidDefaultBrand,
): AccentPreset {
  val preset = findFluidAccentPreset(name, presets, brand)
  return if (preset == null || (preset === FluidIrisPreset && brand.usesIrisBrand())) brand else preset
}

/**
 * Risolve i nomi salvati e i colori `#rrggbb` dello Store. I vecchi nomi e colori di Indaco portano a Iris
 * (F8.91d). Un colore esatto in chiaro o scuro vince sulla distanza fra i colori in chiaro.
 * Torna `null` quando vale [brand] o quando la scelta non è valida.
 */
internal fun findFluidAccentPreset(name: String, presets: List<AccentPreset>, brand: AccentPreset): AccentPreset? {
  val pool = presets.ifEmpty { fluidAccentPresets }
  val irisBrand = brand.usesIrisBrand()
  if (isIrisAccentName(name)) return FluidIrisPreset

  val options = pool.withoutIrisDuplicates(irisBrand)
  options.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { return it }
  if (pool.any { it.name.equals(name, ignoreCase = true) }) return FluidIrisPreset
  val argb = parseAccentHex(name) ?: return null

  fun matches(preset: AccentPreset): Boolean =
    preset.light.accentRgb() == argb || preset.dark.accentRgb() == argb

  if (argb == LegacyIrisLightRgb || argb == LegacyIrisDarkRgb || matches(FluidDefaultBrand)) return FluidIrisPreset
  options.firstOrNull(::matches)?.let { return it }
  if (pool.any(::matches)) return FluidIrisPreset
  if (matches(brand)) return null

  fun distance(preset: AccentPreset): Int = rgbDistance(preset.light.accentRgb(), argb)
  val nearest = options.minByOrNull(::distance)
  val nearestDistance = nearest?.let(::distance) ?: Int.MAX_VALUE
  val brandDistance = distance(brand)
  // Conserva anche il bacino dei colori che lo Store prima portava su Indaco.
  val irisDistance = minOf(distance(FluidDefaultBrand), rgbDistance(LegacyIrisLightRgb, argb))
  return when {
    nearestDistance <= irisDistance && nearestDistance <= brandDistance -> nearest
    brandDistance < irisDistance -> null
    else -> FluidIrisPreset
  }
}

/** `#rrggbb` → i 24 bit del colore, o `null` se [text] non è un colore. */
private fun parseAccentHex(text: String): Int? {
  if (text.length != 7 || text[0] != '#' || text[1] == '+' || text[1] == '-') return null
  return text.substring(1).toIntOrNull(16)
}

private fun rgbDistance(a: Int, b: Int): Int {
  val dr = (a shr 16 and 0xFF) - (b shr 16 and 0xFF)
  val dg = (a shr 8 and 0xFF) - (b shr 8 and 0xFF)
  val db = (a and 0xFF) - (b and 0xFF)
  return dr * dr + dg * dg + db * db
}

private val FluidShapes = Shapes(
  extraSmall = ContinuousCornerShape(FluidRadius.Small),
  small = ContinuousCornerShape(FluidRadius.Control),
  medium = ContinuousCornerShape(FluidRadius.Card),
  large = ContinuousCornerShape(FluidRadius.Group),
  extraLarge = ContinuousCornerShape(FluidRadius.Sheet),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FluidTheme(
  settings: EngineSettings,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  /**
   * Whether this theme also claims the window's status and navigation bars.
   *
   * True for a theme that *is* the screen. False for one applied to a patch of it — a header
   * standing on a full-bleed cover, say, which is a dark surface for the controls drawn on it and
   * has no business deciding what the clock looks like. Left true, the innermost theme on screen
   * wins the window's glyphs, and for a patch that means whichever patch recomposed last: a light
   * app showing a dark sleeve came out with white glyphs on a white page the moment the header
   * asked for its own side.
   */
  systemBars: Boolean = true,
  /**
   * F8.48 (M-55, Pampa Mail) · Se l'engine segue anche le scale **intermedie** delle animazioni di sistema («Durata
   * animazione» a 0,5, 1,5, 2…): le sue animazioni decorative, i suoi orologi e le sue molle durano secondo la scala.
   * Di serie sì. A zero il movimento ridotto vale comunque, anche con `false`. Con `false` la policy resta quella di
   * fuori (di serie 1) per le scale intermedie, com'era fino alla 4.0: le animazioni di Compose (molle, tween) seguono la
   * scala del sistema da sole, quindi si ferma solo la parte che l'engine misura col suo orologio.
   */
  followSystemAnimationScale: Boolean = true,
  /**
   * L'aptica già creata da chi ospita il tema (F8.69, K-07.9). Di serie `null`: il tema crea il suo motore, uno per tema,
   * dietro `settings.hapticsEnabled` e `settings.hapticsStrength`, **come sempre**.
   *
   * Un servizio o una tastiera (`InputMethodService`) crea il suo motore una volta, con `fluidHapticsFor(context, …)`,
   * per suonare i tasti. Se il tema ne creasse un altro, nella stessa finestra ce ne sarebbero due, e le reti dell'engine
   * (i 70 ms che fanno di due eventi di un controllo uno solo, i 40 ms dei tick, il passo di 50 ms del Cancella tenuto,
   * il tetto della grana) non si parlerebbero: lo stesso istante, detto dal tasto e da un controllo, suonerebbe due
   * volte. Passato qui, il motore **è** quello che i componenti leggono da [LocalFluidHaptics]: le reti sono le stesse.
   *
   * Il motore passato porta con sé l'interruttore e la forza (i due lambda di `fluidHapticsFor`, letti a ogni evento):
   * `settings.hapticsEnabled` e `settings.hapticsStrength` **non** si applicano a lui. Si passa lo stesso motore a ogni
   * tema della finestra; un tema che non lo riceve ne crea uno suo, come prima.
   */
  haptics: FluidHaptics? = null,
  content: @Composable () -> Unit,
) {
  ObserveGlassWindow(activityToo = true)
  val context = LocalContext.current
  val isDark = when (settings.themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK,
    ThemeMode.AMOLED,
    -> true
  }
  val useDynamic = settings.dynamicColorEnabled &&
    settings.accentMode == AccentMode.DYNAMIC &&
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val dynamicScheme = if (useDynamic) {
    if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
  } else {
    null
  }
  val colors = resolveFluidColorScheme(
    settings = settings,
    isDark = isDark,
    brand = brand,
    presets = presets,
    dynamicScheme = dynamicScheme,
  )

  // I due lati del tema (4.0, F2.3b): il vetro che gira o scurisce dà al suo contenuto lo schema del lato del vetro,
  // con lo stesso accento. L'altro lato si calcola solo la prima volta che un vetro lo chiede.
  val sides = remember(colors, settings, brand, presets, isDark, useDynamic, context) {
    FluidThemeSides(isDark = isDark, current = colors) { dark ->
      val dynamicOther = if (useDynamic) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
      } else {
        null
      }
      resolveFluidColorScheme(settings = settings, isDark = dark, brand = brand, presets = presets, dynamicScheme = dynamicOther)
    }
  }

  // Il lato sotto la barra di stato (4.0, F2.3b): una schermata la cui barra scurisce sopra un contenuto scuro chiede le
  // icone chiare. Solo il tema che governa la finestra lo fornisce; un tema su una toppa passa quello di fuori.
  val statusBar = if (systemBars) remember { FluidStatusBarSide() } else LocalFluidStatusBarSide.current
  if (systemBars && statusBar != null) SystemBarsAppearance(isDark, statusBar, colors.background)

  // L'aptica del design system (1.19.0): un solo motore per tema, dietro l'interruttore condiviso. Se chi ospita il tema ne
  // ha già uno (F8.69, una tastiera), è quello: nella finestra c'è un motore solo, con le sue reti.
  val themeHaptics = haptics ?: rememberAndroidFluidHaptics(enabled = settings.hapticsEnabled, strength = settings.hapticsStrength)
  val motionPolicy = LocalFluidMotionPolicy.current
  val systemMotion = rememberFluidMotionPolicy()
  val systemContrast = rememberFluidSystemContrast()
  // I tre aloni sovrapposti dell'aurora in scuro schiarivano troppo il fondo dato dalla nuova palette.
  val irisDark = isDark && dynamicScheme == null && when (settings.accentMode) {
    AccentMode.CUSTOM_PRESET -> {
      val accent = fluidAccentPresetFor(settings.customAccentName, presets, brand)
      accent === FluidDefaultBrand || accent === FluidIrisPreset
    }
    else -> brand === FluidDefaultBrand
  }
  CompositionLocalProvider(
    LocalGlassHostView provides LocalView.current,
    LocalFluidHaptics provides themeHaptics,
    // Il lato lo sa il tema, quindi il vetro non deve indovinarlo dalla luminanza di `surface`.
    // Vedi LocalFluidSurfaceSide: un'app che mette una pellicola traslucida in `surface` non e'
    // leggibile in quel modo, e questa e' la strada per cui non deve accorgersene.
    LocalFluidSurfaceSide provides isDark,
    LocalFluidAuroraGlowOpacity provides if (irisDark) 0.34f else null,
    LocalFluidThemeSides provides sides,
    LocalFluidStatusBarSide provides statusBar,
    // Il contrasto del sistema (Android 14+): il vetro si fa piu' denso e il suo bordo piu' netto. Il contrasto alto
    // dell'aspetto comune (F10.8) vale come quello del sistema: vince il piu' alto.
    LocalFluidSystemContrast provides if (settings.highContrast) maxOf(systemContrast, FluidSystemContrast.High) else systemContrast,
    LocalGlassSystemReduceTransparency provides rememberGlassSystemReduceTransparency(),
    LocalGlassMultiWindow provides rememberGlassMultiWindow(),
    LocalFluidMotionPolicy provides fluidThemeMotionPolicy(
      outer = motionPolicy,
      system = systemMotion,
      reducedBySettings = settings.reducedMotion,
      followSystemAnimationScale = followSystemAnimationScale,
    ),
    LocalGlassLightEnvironment provides rememberGlassLightEnvironment(),
  ) {
    FluidSharedAppearanceLocals(settings) {
      MaterialTheme(
        colorScheme = colors,
        motionScheme = FluidMotionScheme,
        shapes = FluidShapes,
        typography = fluidTypography(),
        content = content,
      )
    }
  }
}

/**
 * F8.48 (M-55) · La policy del movimento che il tema dà al suo contenuto.
 *
 * - «Riduci movimento» dell'aspetto comune (F10.8) vale come l'animazione spenta del sistema.
 * - La scala di sistema a zero spegne il movimento, sempre.
 * - Una scala intermedia (0,5, 2…) arriva al contenuto se [followSystemAnimationScale] e se fuori dal tema non c'è già
 *   una policy (un `FluidMotionPolicyProvider` dell'app, o il tema di fuori che l'ha già data): quella vince.
 */
internal fun fluidThemeMotionPolicy(
  outer: FluidMotionPolicy,
  system: FluidMotionPolicy,
  reducedBySettings: Boolean,
  followSystemAnimationScale: Boolean,
): FluidMotionPolicy = when {
  reducedBySettings && !outer.reducedMotion -> FluidMotionPolicy(durationScale = 0f)
  system.reducedMotion && !outer.reducedMotion -> system
  followSystemAnimationScale && outer == FluidMotionPolicy.Default && system != FluidMotionPolicy.Default -> system
  else -> outer
}

/**
 * F10.8 · Il cursore del vetro e la grandezza del testo dell'aspetto comune. Con i valori di serie (`glassPreference`
 * nullo, `textScale` 1) ridà i valori di fuori: il tema resta quello di prima, e un `LocalFluidGlassPreference` fornito
 * dall'app attorno al tema continua a valere.
 *
 * F8.82 · **Un punto solo da cui si compone il contenuto**, qualunque cosa cambi. Fino alla F8.82 c'erano quattro rami
 * (niente, solo il vetro, solo il testo, tutti e due), e il contenuto si componeva da quello dei valori di adesso:
 * quando il vetro o il testo passavano da «di serie» a «scelto» o indietro, Compose buttava tutta l'app sotto il tema e
 * la ricomponeva da capo, come un'app nuova. Sul Tab S9 (riprese di Pampa Mail del 2/12), disinstallando Pampa Store col
 * menu dell'avatar aperto, Mail tornava al tema del sistema e **senza il vetro dello Store**: il menu (e ogni stato tenuto
 * con `remember` sotto il tema: le liste, i fogli, le pagine aperte) spariva. Ora cambiano solo i valori forniti, e un
 * menu aperto resta aperto e cambia colori sul posto, come in iOS quando cambia l'aspetto.
 */
@Composable
private fun FluidSharedAppearanceLocals(settings: EngineSettings, content: @Composable () -> Unit) {
  val glass = settings.glassPreference ?: LocalFluidGlassPreference.current
  val scale = settings.textScale.takeIf { it.isFinite() && it > 0f }?.coerceIn(MinTextScale, MaxTextScale) ?: 1f
  val outer = LocalDensity.current
  // La stessa densità di fuori (lo stesso oggetto) quando il testo è di serie: niente da cambiare sotto.
  val density = if (scale == 1f) outer else remember(outer, scale) { Density(outer.density, outer.fontScale * scale) }
  CompositionLocalProvider(LocalFluidGlassPreference provides glass, LocalDensity provides density, content = content)
}

/** Il campo di `textScale` che il tema rispetta: quello del contratto dell'account (0,8–1,6), con un po' di margine. */
private const val MinTextScale = 0.5f
private const val MaxTextScale = 2f

/**
 * Keeps the status and navigation bar icons legible against whatever the app is actually painting.
 *
 * Driven by the theme's own answer rather than by the system's dark-mode flag, because the app
 * carries its own theme setting: with the system in light mode and the app forced to AMOLED, dark
 * icons would be invisible against a black background.
 *
 * It used to read `colorScheme.background.luminance()`, which says the same thing for every app
 * that paints an opaque page and the wrong thing for one that does not: a background left
 * transparent so an image can show through has luminance zero, so a light app got light icons on a
 * light page. The theme already knows which side it resolved to, and that answer cannot be faked.
 *
 * **After every configuration change** (F6B.12, scelta di Alessio del 22 novembre 2026). `enableEdgeToEdge()` di
 * androidx.activity 1.13 aggiunge alla finestra una vista che, a ogni cambio di configurazione, rimette lo stile delle
 * barre secondo il tema del **sistema**. In un'Activity che gestisce da sé la rotazione (`configChanges`) il tema non si
 * ricomponeva e non le rimetteva: un'app scura su un sistema chiaro, ruotata, aveva l'ora scura sul fondo scuro e una
 * fascia chiara sotto la maniglia dei gesti, finché non la si riapriva. Ora il tema ascolta i cambi di configurazione
 * dell'Activity (`OnConfigurationChangedProvider`, cioè ogni `ComponentActivity`) e rimette le barre con un `post`, che
 * arriva dopo che l'Activity e la finestra hanno avvisato tutte le loro viste, quella di `enableEdgeToEdge()` compresa.
 */
@Composable
private fun SystemBarsAppearance(isDark: Boolean, statusBar: FluidStatusBarSide, background: Color) {
  val view = LocalView.current
  val lightBars = !isDark
  // Una chiave dell'effetto: ogni cambio di configurazione che arriva alla composizione rimette le barre (vedi sopra).
  val configuration = LocalConfiguration.current
  if (!view.isInEditMode) {
    DisposableEffect(view, configuration, lightBars, statusBar, background) {
      // F8.11: un'Activity che ha chiesto il primo fotogramma pronto tiene il fondo della finestra uguale alla pagina, e
      // il suggerimento per il prossimo avvio (`fluidFirstFrame`). Le altre non cambiano.
      fluidFirstFrameFollowTheme(view, background, isDark)
      val window = (view.context as? Activity)?.window
      val apply = Runnable {
        if (window == null) return@Runnable
        // Letto senza osservazione: il lato sotto la barra di stato cambia senza ricomporre il tema (vedi sotto).
        val lightIcons = Snapshot.withoutReadObservation { statusBar.lightStatusBars(lightBars) }
        WindowCompat.getInsetsController(window, view).apply {
          isAppearanceLightStatusBars = lightIcons
          // R5: la maniglia di chi copre la pagina (il visore sopra una foto nera), se c'è.
          isAppearanceLightNavigationBars = statusBar.lightNavigationBars(lightBars)
        }
      }
      apply.run()
      // E di nuovo dopo la vista di `enableEdgeToEdge()`: a ogni cambio di configurazione l'Activity avvisa sé e le viste
      // della finestra nello stesso messaggio, e un `post` arriva dopo tutte. Senza un'Activity che lo offra resta la
      // chiave della configurazione, sopra.
      val provider = view.context as? OnConfigurationChangedProvider
      val listener = Consumer<Configuration> { view.post(apply) }
      provider?.addOnConfigurationChangedListener(listener)
      view.post(apply)
      onDispose {
        provider?.removeOnConfigurationChangedListener(listener)
        view.removeCallbacks(apply)
      }
    }
    // 4.0 (F2.3b): la barra in alto di una schermata che scurisce sopra un contenuto scuro chiede le icone chiare, e le
    // riprende quando torna chiara. Un effetto e non la composizione: il tema avvolge tutta l'app. Dalla G1 (D-R9) nei
    // due versi: sul tema scuro una barra che gira verso il chiaro chiede le icone scure.
    LaunchedEffect(view, statusBar, lightBars) {
      snapshotFlow { statusBar.lightStatusBars(lightBars) }.collect { lightIcons ->
        val window = (view.context as? Activity)?.window ?: return@collect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = lightIcons
      }
    }
    // R7-C4 · Lo stesso per la maniglia dei gesti: chi copre la pagina fino in fondo (le storie, il visore sopra una foto)
    // la chiede e la lascia, il tema la scrive. Prima la leggeva solo a un cambio di configurazione: la copertura delle
    // storie non arrivava alla finestra, e dopo una rotazione restava anche a storie chiuse.
    LaunchedEffect(view, statusBar, lightBars) {
      snapshotFlow { statusBar.lightNavigationBars(lightBars) }.collect { light ->
        val window = (view.context as? Activity)?.window ?: return@collect
        WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = light
      }
    }
  }
}

/**
 * Che cosa c'è sotto la barra di stato (4.0, F2.3b), per le icone di sistema: il tema le vuole del suo lato, ma una
 * schermata la cui barra in alto **scurisce** sopra un contenuto scuro (il bordo dello scorrimento, tema chiaro) le
 * vuole chiare, come Apple sopra una foto che riempie la barra. La chiede una schermata alla volta, quella davanti
 * ([claim]); lascia quando torna indietro o se ne va ([release]).
 *
 * F7.33f · Sopra le schermate, chi **copre** la pagina a schermo intero ([cover]): il visore di file, che sta sopra la
 * pagina dell'app e ha la sua barra in alto. Vince sulle schermate finché resta ([uncover]); l'ultimo arrivato sta sopra.
 * La richiesta della schermata sotto resta in piedi intanto, e all'uscita del visore torna lei, non il tema.
 */
@Stable
internal class FluidStatusBarSide {
  private var owner: Any? by mutableStateOf(null)
  private var dark: Boolean by mutableStateOf(false)

  /** Le coperture in piedi, dalla più vecchia: (chi, scuro sotto). */
  private val covers = mutableStateListOf<Pair<Any, Boolean>>()

  /** Vero se chi sta davanti (una copertura, o la schermata davanti) dice che sotto la barra di stato è scuro. */
  val darkUnder: Boolean get() = covers.lastOrNull()?.second ?: (owner != null && dark)

  /**
   * Le icone di sistema scure (`isAppearanceLightStatusBars`): quelle del lato sotto la barra se una copertura o una
   * schermata lo dice, altrimenti quelle del tema ([themeLightBars]). Nei due versi (G1, D-R9): sul tema chiaro una barra
   * scurita le vuole chiare, sul tema scuro una barra girata verso il chiaro le vuole scure.
   */
  fun lightStatusBars(themeLightBars: Boolean): Boolean {
    covers.lastOrNull()?.let { return !it.second }
    return if (owner != null) !dark else themeLightBars
  }

  /** F7.33f · [owner] copre la pagina, e sotto la barra di stato è scuro ([darkUnder]) o no. Resta al suo posto nella pila. */
  fun cover(owner: Any, darkUnder: Boolean) {
    val index = covers.indexOfFirst { it.first === owner }
    when {
      index < 0 -> covers += owner to darkUnder
      covers[index].second != darkUnder -> covers[index] = owner to darkUnder
    }
  }

  /** F7.33f · [owner] non copre più: torna chi c'era sotto (un'altra copertura, la schermata davanti o il tema). */
  fun uncover(owner: Any) {
    covers.removeAll { it.first === owner }
  }

  /**
   * R5 (`review/R5/w2/opus.md` 6) · Le coperture della barra di navigazione (la maniglia dei gesti), come [covers] per
   * l'ora: il visore sopra una foto nera vuole la maniglia chiara anche in tema chiaro. Il tema, rimettendo le barre dopo un
   * cambio di configurazione (F6B.12), rimette quella dell'ultima copertura e non la sua: prima, dopo una rotazione, la
   * maniglia tornava scura sul nero.
   */
  private val navigationCovers = mutableStateListOf<Pair<Any, Boolean>>()

  /** La maniglia scura (`isAppearanceLightNavigationBars`): quella dell'ultima copertura, se c'è, altrimenti del tema. */
  fun lightNavigationBars(themeLightBars: Boolean): Boolean = navigationCovers.lastOrNull()?.second ?: themeLightBars

  /** R5 · [owner] copre la pagina fino in fondo e vuole la maniglia scura ([light]) o chiara. Resta al suo posto nella pila. */
  fun coverNavigation(owner: Any, light: Boolean) {
    val index = navigationCovers.indexOfFirst { it.first === owner }
    // R7-C4: uno stato osservato (come [covers]), così il tema la scrive appena cambia; uguale, non si riscrive.
    when {
      index < 0 -> navigationCovers += owner to light
      navigationCovers[index].second != light -> navigationCovers[index] = owner to light
    }
  }

  /** R5 · [owner] non copre più la barra di navigazione. */
  fun uncoverNavigation(owner: Any) {
    navigationCovers.removeAll { it.first === owner }
  }

  /** La schermata [owner] è davanti, e sotto la barra di stato è scuro ([darkUnder]) o no. */
  fun claim(owner: Any, darkUnder: Boolean) {
    this.owner = owner
    dark = darkUnder
  }

  /** [owner] non chiede più niente: se era lui a chiedere, tornano le icone del tema. */
  fun release(owner: Any) {
    if (this.owner === owner) {
      this.owner = null
      dark = false
    }
  }
}

/** Vedi [FluidStatusBarSide]. Null fuori da un [FluidTheme] che governa la finestra. */
internal val LocalFluidStatusBarSide = staticCompositionLocalOf<FluidStatusBarSide?> { null }

/**
 * I due lati del tema dell'app (4.0, F2.3b): lo schema di colori del lato del tema ([isDark]) e, su richiesta, quello
 * dell'altro lato, con lo stesso accento (lo stesso preset, o lo stesso colore dinamico del sistema).
 *
 * Lo chiede il vetro che gira o che scurisce (`GlassInkContent`): quando il suo inchiostro passa all'altro lato, dentro
 * di lui il contenuto ha il tema di quel lato, così segue anche chi legge `MaterialTheme.colorScheme` e non solo chi
 * legge `LocalContentColor`. Null fuori da [FluidTheme]: lì il contenuto di un vetro girato segue solo l'inchiostro.
 */
@Stable
internal class FluidThemeSides(
  val isDark: Boolean,
  private val current: ColorScheme,
  private val resolve: (dark: Boolean) -> ColorScheme,
) {
  private var other: ColorScheme? = null

  /** Lo schema del lato [dark]: quello del tema, o quello dell'altro lato (calcolato una volta). */
  fun scheme(dark: Boolean): ColorScheme =
    if (dark == isDark) current else other ?: resolve(dark).also { other = it }
}

/** Vedi [FluidThemeSides]. */
internal val LocalFluidThemeSides = staticCompositionLocalOf<FluidThemeSides?> { null }

/** Keep controls on a known black media surface on the dark side, including anchored toolbars
 * drawn outside the destination. Preserve the application's accent, typography and motion scheme. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BlackMediaAppearance(enabled: Boolean, content: @Composable () -> Unit) {
  val scheme = if (enabled) LocalFluidThemeSides.current?.scheme(true) ?: darkColorScheme() else MaterialTheme.colorScheme
  val textStyle = androidx.compose.material3.LocalTextStyle.current
  val indication = androidx.compose.foundation.LocalIndication.current
  MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes,
    motionScheme = MaterialTheme.motionScheme) {
    CompositionLocalProvider(
      LocalFluidSurfaceSide provides if (enabled) true else LocalFluidSurfaceSide.current,
      dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance provides
        if (enabled) null else dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassAppearance.current,
      androidx.compose.material3.LocalContentColor provides if (enabled) scheme.onSurface else androidx.compose.material3.LocalContentColor.current,
      androidx.compose.material3.LocalTextStyle provides textStyle,
      androidx.compose.foundation.LocalIndication provides indication,
      content = content,
    )
  }
}

/** Accent roles are kept as pairs: a background colour is never detached from its readable content. */
@Immutable
private data class AccentRoles(
  val primary: Color,
  val onPrimary: Color,
  val primaryContainer: Color,
  val onPrimaryContainer: Color,
  val secondary: Color,
  val onSecondary: Color,
  val secondaryContainer: Color,
  val onSecondaryContainer: Color,
  val tertiary: Color,
  val onTertiary: Color,
  val tertiaryContainer: Color,
  val onTertiaryContainer: Color,
)

@Immutable
private data class SurfacePalette(
  val background: Color,
  val surface: Color,
  val lowest: Color,
  val low: Color,
  val container: Color,
  val high: Color,
  val highest: Color,
  val onSurface: Color,
  val onSurfaceVariant: Color,
  val outline: Color,
  val outlineVariant: Color,
)

/**
 * The app palette, resolved outside a composition.
 *
 * The home-screen widget paints with the same colours as the app but has no `MaterialTheme` to read
 * them from: Glance hands its content to the launcher, which resolves light and dark itself at
 * apply time. Both schemes therefore have to be built up front, which is why [isDark] is a
 * parameter here rather than a call to `isSystemInDarkTheme`.
 */
fun fluidColorScheme(
  settings: EngineSettings,
  isDark: Boolean,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  dynamicScheme: ColorScheme? = null,
): ColorScheme = resolveFluidColorScheme(
  settings = settings,
  isDark = isDark,
  brand = brand,
  presets = presets,
  dynamicScheme = dynamicScheme,
)

/**
 * Resolves the app palette without Android dependencies, so every colour source can be verified in
 * a local unit test. Dynamic colour contributes all three Material accent families (including their
 * content/container pairs); only the large neutral surfaces are rebuilt to retain the quiet app
 * character. Brand and preset colours use the same surface ladder, with a restrained hue wash that
 * becomes stronger only on smaller, higher containers.
 */
internal fun resolveFluidColorScheme(
  settings: EngineSettings,
  isDark: Boolean,
  brand: AccentPreset = FluidDefaultBrand,
  presets: List<AccentPreset> = fluidAccentPresets,
  dynamicScheme: ColorScheme? = null,
): ColorScheme {
  val amoled = isDark && (settings.themeMode == ThemeMode.AMOLED || settings.amoledEnabled)
  val dynamic = dynamicScheme.takeIf {
    settings.dynamicColorEnabled && settings.accentMode == AccentMode.DYNAMIC
  }
  val preset = when (settings.accentMode) {
    AccentMode.BRAND,
    AccentMode.DYNAMIC,
    -> brand
    AccentMode.CUSTOM_PRESET -> fluidAccentPresetFor(settings.customAccentName, presets, brand)
  }
  val accent = dynamic?.primary ?: preset.resolve(isDark)
  val surfaces = surfacePalette(accent = accent, isDark = isDark, amoled = amoled)
  val roles = dynamic?.toAccentRoles() ?: fixedAccentRoles(accent, preset.poles, surfaces, isDark)
  return buildColorScheme(roles = roles, surfaces = surfaces, isDark = isDark)
}

private fun ColorScheme.toAccentRoles(): AccentRoles = AccentRoles(
  primary = primary,
  onPrimary = onPrimary,
  primaryContainer = primaryContainer,
  onPrimaryContainer = onPrimaryContainer,
  secondary = secondary,
  onSecondary = onSecondary,
  secondaryContainer = secondaryContainer,
  onSecondaryContainer = onSecondaryContainer,
  tertiary = tertiary,
  onTertiary = onTertiary,
  tertiaryContainer = tertiaryContainer,
  onTertiaryContainer = onTertiaryContainer,
)

private fun fixedAccentRoles(
  accent: Color,
  poles: AccentPoles?,
  surfaces: SurfacePalette,
  isDark: Boolean,
): AccentRoles {
  // Fixed palettes still need more than one note. These restrained blends keep the chosen accent
  // recognisable while giving temporal and insight surfaces their own related identity. A preset
  // that supplies its own poles is claiming the anchors don't contrast with *its* accent.
  val secondary = lerp(
    accent,
    poles?.let { if (isDark) it.secondaryDark else it.secondaryLight }
      ?: if (isDark) Color(0xFF5E5CE6) else Color(0xFF5856D6),
    poles?.secondaryBlend ?: 0.26f,
  )
  val tertiary = lerp(
    accent,
    poles?.let { if (isDark) it.tertiaryDark else it.tertiaryLight }
      ?: if (isDark) Color(0xFFFF9F0A) else Color(0xFFFF9500),
    poles?.tertiaryBlend ?: 0.22f,
  )
  val primaryContainer = lerp(surfaces.low, accent, if (isDark) 0.28f else 0.17f)
  val secondaryContainer = lerp(surfaces.container, secondary, if (isDark) 0.22f else 0.14f)
  val tertiaryContainer = lerp(surfaces.high, tertiary, if (isDark) 0.18f else 0.11f)
  return AccentRoles(
    primary = accent,
    onPrimary = highestContrastContent(accent),
    primaryContainer = primaryContainer,
    onPrimaryContainer = highestContrastContent(primaryContainer),
    secondary = secondary,
    onSecondary = highestContrastContent(secondary),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = highestContrastContent(secondaryContainer),
    tertiary = tertiary,
    onTertiary = highestContrastContent(tertiary),
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = highestContrastContent(tertiaryContainer),
  )
}

private fun surfacePalette(accent: Color, isDark: Boolean, amoled: Boolean): SurfacePalette {
  val neutralBackground = when {
    amoled -> Color.Black
    isDark -> Color(0xFF0D0D0F)
    else -> Color(0xFFF2F2F7)
  }
  val neutralSurface = when {
    amoled -> Color(0xFF0E0E10)
    isDark -> Color(0xFF1B1B1E)
    else -> Color.White
  }
  val neutralLowest = when {
    amoled -> Color.Black
    isDark -> Color(0xFF101012)
    else -> Color.White
  }
  val neutralLow = when {
    amoled -> Color(0xFF121214)
    isDark -> Color(0xFF1D1D20)
    else -> Color(0xFFFCFCFE)
  }
  val neutralContainer = when {
    amoled -> Color(0xFF161618)
    isDark -> Color(0xFF202023)
    else -> Color(0xFFF9F9FC)
  }
  val neutralHigh = when {
    amoled -> Color(0xFF1B1B1E)
    isDark -> Color(0xFF252528)
    else -> Color(0xFFF3F3F7)
  }
  val neutralHighest = when {
    amoled -> Color(0xFF222225)
    isDark -> Color(0xFF2C2C2F)
    else -> Color(0xFFEBEBF0)
  }
  val onSurface = if (isDark) Color(0xFFF2F2F5) else Color(0xFF121214)
  val onSurfaceVariant = if (isDark) Color(0xFFAAAAB2) else Color(0xFF68686E)
  val outline = when {
    amoled -> Color(0xFF343438)
    isDark -> Color(0xFF48484D)
    else -> Color(0xFFB8B8BF)
  }
  val outlineVariant = when {
    amoled -> Color(0xFF222225)
    isDark -> Color(0xFF323236)
    else -> Color(0xFFD8D8DE)
  }

  return SurfacePalette(
    background = lerp(neutralBackground, accent, if (amoled) 0f else 0.012f),
    surface = lerp(neutralSurface, accent, if (amoled) 0.010f else 0.014f),
    lowest = lerp(neutralLowest, accent, if (amoled) 0f else 0.008f),
    low = lerp(neutralLow, accent, 0.024f),
    container = lerp(neutralContainer, accent, 0.038f),
    high = lerp(neutralHigh, accent, 0.055f),
    highest = lerp(neutralHighest, accent, 0.075f),
    onSurface = onSurface,
    onSurfaceVariant = onSurfaceVariant,
    outline = outline,
    outlineVariant = outlineVariant,
  )
}

private fun buildColorScheme(
  roles: AccentRoles,
  surfaces: SurfacePalette,
  isDark: Boolean,
): ColorScheme {
  val error = if (isDark) Color(0xFFFF6961) else Color(0xFFD70015)
  val errorContainer = lerp(surfaces.container, error, if (isDark) 0.24f else 0.14f)
  val base = if (isDark) darkColorScheme() else lightColorScheme()
  return base.copy(
    primary = roles.primary,
    onPrimary = roles.onPrimary,
    primaryContainer = roles.primaryContainer,
    onPrimaryContainer = roles.onPrimaryContainer,
    inversePrimary = roles.primary,
    secondary = roles.secondary,
    onSecondary = roles.onSecondary,
    secondaryContainer = roles.secondaryContainer,
    onSecondaryContainer = roles.onSecondaryContainer,
    tertiary = roles.tertiary,
    onTertiary = roles.onTertiary,
    tertiaryContainer = roles.tertiaryContainer,
    onTertiaryContainer = roles.onTertiaryContainer,
    background = surfaces.background,
    onBackground = surfaces.onSurface,
    surface = surfaces.surface,
    onSurface = surfaces.onSurface,
    surfaceVariant = surfaces.high,
    onSurfaceVariant = surfaces.onSurfaceVariant,
    surfaceTint = Color.Transparent,
    surfaceBright = if (isDark) surfaces.highest else surfaces.surface,
    surfaceDim = surfaces.background,
    surfaceContainerLowest = surfaces.lowest,
    surfaceContainerLow = surfaces.low,
    surfaceContainer = surfaces.container,
    surfaceContainerHigh = surfaces.high,
    surfaceContainerHighest = surfaces.highest,
    inverseSurface = if (isDark) Color(0xFFF2F2F5) else Color(0xFF1C1C1E),
    inverseOnSurface = if (isDark) Color(0xFF121214) else Color(0xFFF2F2F7),
    error = error,
    onError = highestContrastContent(error),
    errorContainer = errorContainer,
    onErrorContainer = highestContrastContent(errorContainer),
    outline = surfaces.outline,
    outlineVariant = surfaces.outlineVariant,
    scrim = Color.Black,
  )
}

internal fun highestContrastContent(background: Color): Color {
  val dark = Color(0xFF121214)
  val light = Color(0xFFFDFDFF)
  fun ratio(foreground: Color): Float {
    val high = maxOf(foreground.luminance(), background.luminance())
    val low = minOf(foreground.luminance(), background.luminance())
    return (high + 0.05f) / (low + 0.05f)
  }
  return if (ratio(dark) >= ratio(light)) dark else light
}

@Composable
fun FluidScreenSurface(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  Surface(
    modifier = modifier,
    color = MaterialTheme.colorScheme.background,
    content = content,
  )
}
