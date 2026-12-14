/*
 * FluidFullScreenConfirmation — Conferme a tutto schermo cinematografiche in vero vetro liquido (F8.146b · Ondata C · P9).
 *
 * Affiancata a `FluidCelebration` (senza modificarla), costruita sopra:
 *  - `FluidSweep` nato fisicamente dal tasto premuto (`FluidSweepOrigin.FromButton` / `Modifier.fluidSweepOrigin`);
 *  - Transizione progressiva dello sfondo dietro il fronte d'onda verso un fondale vitreo atmosferico con aura
 *    radiale morbida (zero scatti secchi a un rettangolo opaco!);
 *  - Medaglione centrale in **VERO vetro liquido AGSL `GlassBody8`** (`fluidPhysicsSurfaceInked`, zero 3D finto,
 *    zero gradienti a bolla, filo speculare cristallino autentico e geometria elastica guidata da `FluidPhysicsState`);
 *  - Glifi/spunte disegnati organicamente in sincronia con `FluidHaptics`, tipografia con ingresso a messa a fuoco
 *    soffice (`>= 4,5:1` chiaro/scuro e `200% fontScale`), chiusura morbida e pieno supporto a `reducedMotion`/TalkBack.
 *
 * Implementazione originale nativa in Jetpack Compose (GPL-3.0). Ispirazione concettuale in
 * `LICENSES/LiquidGlassWeb-F8146.md`.
 */
package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.R
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsTier
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import dev.antigravity.fluidengine.ui.theme.contrastRatio
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Preset pronti all'uso per [FluidFullScreenConfirmation].
 * Ogni preset definisce l'icona animata, la palette [FluidSweepPalette], l'origine predefinita dell'onda
 * [FluidSweepOrigin] (predefinita dal tasto premuto [FluidSweepOrigin.DefaultBottomButton]) e il colpo aptico
 * [FluidHapticEvent].
 */
@Immutable
sealed interface FluidConfirmationPreset {
  val defaultPalette: FluidSweepPalette
  val defaultOrigin: FluidSweepOrigin
  val defaultHaptic: FluidHapticEvent

  /** Conferma generale riuscita: spunta disegnata progressivamente, palette [FluidSweepPalette.Emerald]. */
  data object Success : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette = FluidSweepPalette.Emerald
    override val defaultOrigin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton
    override val defaultHaptic: FluidHapticEvent = FluidHapticEvent.Success
  }

  /** Messaggio o elemento inviato: aeroplanino animato + onda dal tasto premuto, palette [FluidSweepPalette.Ocean]. */
  data object Sent : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette = FluidSweepPalette.Ocean
    override val defaultOrigin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton
    override val defaultHaptic: FluidHapticEvent = FluidHapticEvent.Success
  }

  /** Contenuto salvato o archiviato: segnalibro + spunta progressiva, palette [FluidSweepPalette.Emerald]. */
  data object Saved : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette = FluidSweepPalette.Emerald
    override val defaultOrigin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton
    override val defaultHaptic: FluidHapticEvent = FluidHapticEvent.ActionConfirmed
  }

  /** Accesso effettuato: scudo cristallino con spunta luminosa, palette [FluidSweepPalette.Iris]. */
  data object SignedIn : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette = FluidSweepPalette.Iris
    override val defaultOrigin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton
    override val defaultHaptic: FluidHapticEvent = FluidHapticEvent.Success
  }

  /** Identità o sicurezza verificata: scudo verificato con spunta luminosa, palette [FluidSweepPalette.Iris]. */
  data object Verified : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette = FluidSweepPalette.Iris
    override val defaultOrigin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton
    override val defaultHaptic: FluidHapticEvent = FluidHapticEvent.Success
  }

  /**
   * Preset personalizzato per qualsiasi app dell'ecosistema.
   *
   * @param icon icona vettoriale facoltativa (se `null` e [drawCheckmark] è vero disegna la spunta progressiva).
   * @param palette palette dell'onda e dell'alone del medaglione.
   * @param origin origine dell'onda [FluidSweepOrigin] (di serie dal tasto premuto).
   * @param haptic evento aptico sincronizzato all'arrivo del medaglione.
   * @param drawCheckmark se vero e [icon] è `null`, disegna la spunta progressiva nativa.
   */
  @Immutable
  data class Custom(
    val icon: ImageVector? = null,
    val palette: FluidSweepPalette = FluidSweepPalette.Iris,
    val origin: FluidSweepOrigin = FluidSweepOrigin.DefaultBottomButton,
    val haptic: FluidHapticEvent = FluidHapticEvent.Success,
    val drawCheckmark: Boolean = icon == null,
  ) : FluidConfirmationPreset {
    override val defaultPalette: FluidSweepPalette get() = palette
    override val defaultOrigin: FluidSweepOrigin get() = origin
    override val defaultHaptic: FluidHapticEvent get() = haptic
  }
}

/**
 * Colori risolti di [FluidFullScreenConfirmation], calibrati per garantire contrasto reale >= 4,5:1
 * in tema chiaro, scuro e AMOLED.
 */
@Immutable
data class FluidConfirmationColors(
  /** Velo atmosferico vitreo ad alto contrasto che mette a fuoco la conferma sullo schermo. */
  val scrim: Color,
  /** Alone radiale morbido e respirante dietro il medaglione. */
  val aura: Color,
  /** Riempimento/pellicola del medaglione di vetro (senza gradienti "a bolla"). */
  val medallionFill: Color,
  /** Colore del bordo speculare superiore/luce del medaglione (per fallback API < 33). */
  val medallionRimLight: Color,
  /** Colore del bordo sottile inferiore/ombra del medaglione (per fallback API < 33). */
  val medallionRimShade: Color,
  /** Tinta dell'icona/spunta dentro il medaglione (>= 4,5:1 su [medallionFill]). */
  val iconTint: Color,
  /** Titolo principale (>= 7:1 su [scrim]). */
  val title: Color,
  /** Sottotitolo opzionale (>= 4,5:1 su [scrim]). */
  val subtitle: Color,
  /** Riempimento pulito del pulsante azione opzionale. */
  val actionFill: Color,
  /** Etichetta del pulsante azione (>= 4,5:1 su [actionFill]). */
  val actionContent: Color,
  /** Bordino speculare sottile del pulsante azione. */
  val actionRim: Color,
)

/** Costanti, tempi e colori di serie per [FluidFullScreenConfirmation]. */
object FluidConfirmationDefaults {
  /** Sosta di serie dopo l'ingresso prima dell'auto-chiusura (ms); coreografia cinematografica ma rapida. */
  const val DefaultHoldDurationMs: Long = 1100L

  /** Durata dell'ingresso completo (onda dal tasto + messa a fuoco + medaglione vetro + spunta + testo), in ms. */
  const val EnterDurationMs: Long = 580L

  /** Durata dell'onda integrata nella conferma (ms). */
  const val SweepDurationMs: Long = 760L

  /** Istante di sincronizzazione aptica all'arrivo del medaglione/spunta (ms). */
  const val HapticDelayMs: Long = 210L

  /** Durata della chiusura morbida e ariosa che riporta la pagina a fuoco (ms). */
  const val ExitDurationMs: Long = 260L

  /** Durata della dissolvenza con «Riduci movimento» attivo (ms). */
  const val ReducedFadeMs: Long = 140L

  /** Diametro del medaglione in vero vetro liquido `GlassBody8` (dp). */
  const val MedallionSizeDp: Float = 104f

  /**
   * Calcola la tavolozza della conferma per [preset] e lato [isDark], con contrasto garantito >= 4,5:1
   * su titolo, sottotitolo, icona nel medaglione e pulsante azione.
   */
  fun colors(
    preset: FluidConfirmationPreset,
    isDark: Boolean,
    paletteOverride: FluidSweepPalette? = null,
    colorScheme: ColorScheme? = null,
  ): FluidConfirmationColors {
    val activePalette = paletteOverride ?: preset.defaultPalette
    val resolved = activePalette.resolve(isDark)

    val baseAccent = when (preset) {
      FluidConfirmationPreset.Success,
      FluidConfirmationPreset.Saved,
      -> if (isDark) Color(0xFFA7F3D0) else Color(0xFF047857)
      FluidConfirmationPreset.Sent -> if (isDark) Color(0xFFBAE6FD) else Color(0xFF0369A1)
      FluidConfirmationPreset.SignedIn,
      FluidConfirmationPreset.Verified,
      -> if (isDark) Color(0xFFE0E7FF) else Color(0xFF4338CA)
      is FluidConfirmationPreset.Custom -> resolved.mid
    }

    return if (isDark) {
      val surfaceBase = colorScheme?.background?.takeIf { it.luminance() < 0.08f } ?: Color(0xFF090D16)
      val scrim = lerp(surfaceBase, lerp(Color(0xFF0A101E), resolved.trail, 0.08f), 0.55f).copy(alpha = 0.88f)
      val medallionFill = lerp(Color(0xFF1A2233), resolved.mid, 0.12f).copy(alpha = 0.72f)
      val worstMedallion = medallionFill.compositeOver(scrim.compositeOver(Color.White))
      val iconTint = ensureMinContrast(baseAccent, worstMedallion, target = Color.White, minRatio = 4.7f)
      val actionFill = Color(0xFF1B2336).copy(alpha = 0.94f)
      FluidConfirmationColors(
        scrim = scrim,
        aura = resolved.mid.copy(alpha = 0.34f),
        medallionFill = medallionFill,
        medallionRimLight = Color.White.copy(alpha = 0.54f),
        medallionRimShade = resolved.ahead.copy(alpha = 0.24f),
        iconTint = iconTint,
        title = Color(0xFFF8FAFC),
        subtitle = Color(0xFFD5DFEC),
        actionFill = actionFill,
        actionContent = Color(0xFFF8FAFC),
        actionRim = Color.White.copy(alpha = 0.36f),
      )
    } else {
      val scrim = lerp(Color(0xFFF5F8FE), resolved.core, 0.22f).copy(alpha = 0.89f)
      val medallionFill = lerp(Color.White, resolved.mid, 0.05f).copy(alpha = 0.78f)
      val worstMedallion = medallionFill.compositeOver(scrim.compositeOver(Color.Black))
      val iconTint = ensureMinContrast(baseAccent, worstMedallion, target = Color(0xFF0F172A), minRatio = 4.7f)
      val actionFill = Color(0xFF0F172A)
      FluidConfirmationColors(
        scrim = scrim,
        aura = resolved.mid.copy(alpha = 0.24f),
        medallionFill = medallionFill,
        medallionRimLight = Color.White.copy(alpha = 0.92f),
        medallionRimShade = Color(0xFF0F172A).copy(alpha = 0.16f),
        iconTint = iconTint,
        title = Color(0xFF0F172A),
        subtitle = Color(0xFF334155),
        actionFill = actionFill,
        actionContent = Color(0xFFFFFFFF),
        actionRim = Color.White.copy(alpha = 0.28f),
      )
    }
  }

  /** Garantisce il rapporto WCAG minimo [minRatio] avvicinando [color] verso [target] se necessario. */
  private fun ensureMinContrast(color: Color, background: Color, target: Color, minRatio: Float): Color {
    if (contrastRatio(color, background) >= minRatio) return color
    var lo = 0f
    var hi = 1f
    repeat(12) {
      val mid = (lo + hi) * 0.5f
      if (contrastRatio(lerp(color, target, mid), background) >= minRatio) hi = mid else lo = mid
    }
    return lerp(color, target, hi)
  }
}

/**
 * Fotogramma puro della coreografia di [FluidFullScreenConfirmation] all'istante [elapsedMs],
 * verificabile su JVM senza Android e condiviso con il banco Skia.
 */
@Immutable
internal data class FluidConfirmationPose(
  /** Opacità del fondale vitreo atmosferico (`0..1`), cresce seguendo il fronte d'onda. */
  val veilAlpha: Float,
  /** Raggio normalizzato di rivelazione del velo dallo stesso punto del tasto premuto (`0..1.35`). */
  val veilRevealRadius: Float,
  /** Sfocatura progressiva dello sfondo dietro la conferma (`0..22 dp`). */
  val backdropBlurDp: Float,
  /** Avanzamento dell'onda [FluidSweep] (`0..1`). */
  val sweepProgress: Float,
  /** Inviluppo dell'onda [FluidSweep] (`0..1`). */
  val sweepIntensity: Float,
  /** Impulso luminoso iniziale sul tasto premuto (`0..1`). */
  val buttonPulse: Float,
  /** Materializzazione del medaglione in vero vetro `GlassBody8` (`0..1`). */
  val medallionAlpha: Float,
  /** Scala geometrica elastica del medaglione (`0.80..1.03..1.0`, applicata alla `FluidForm.Slab`). */
  val medallionScale: Float,
  /** Respiro lieve dell'aura dietro il medaglione (`0..1`). */
  val auraBreath: Float,
  /** Progresso del disegno analitico della spunta/icona (`0..1`). */
  val iconDrawProgress: Float,
  /** Titolo: opacità, offset verticale e messa a fuoco soffice (`blurDp`). */
  val titleAlpha: Float,
  val titleOffsetYDp: Float,
  val titleBlurDp: Float,
  /** Sottotitolo: opacità, offset verticale e messa a fuoco soffice (`blurDp`). */
  val subtitleAlpha: Float,
  val subtitleOffsetYDp: Float,
  val subtitleBlurDp: Float,
  /** Pulsante azione opzionale: opacità e offset verticale. */
  val actionAlpha: Float,
  val actionOffsetYDp: Float,
)

/**
 * Calcolo puro delle curve temporali della coreografia cinematografica di [FluidFullScreenConfirmation].
 *
 * Finestre temporali (movimento normale):
 *  - `0..160 ms`: impulso morbido sul tasto premuto + lancio dell'onda `FluidSweep` che avvolge la pagina;
 *  - `60..340 ms`: il fondale vitreo sfocato e l'aura atmosferica si rivelano *dietro il fronte dell'onda*
 *    (mai uno scatto secco a un rettangolo opaco!);
 *  - `160..480 ms`: materializzazione elastica del medaglione in vero vetro liquido `GlassBody8`
 *    (`0.80 -> 1.028 -> 1.0`) + disegno organico progressivo della spunta/icona (`210..490 ms`);
 *  - `300..560 ms`: ingresso a messa a fuoco soffice (`blur 6 dp -> 0`) di titolo, sottotitolo e azione;
 *  - Chiusura (`exitProgress 0 -> 1`): ritorno arioso che rimette a fuoco la pagina sottostante senza scatti.
 *
 * Con [reducedMotion] attivo: nessuna onda, nessuna sfocatura animata e nessuna scala elastica;
 * sola dissolvenza breve (`0..140 ms`) con spunta già disegnata (`1f`).
 */
internal object FluidConfirmationChoreography {

  fun poseAt(
    elapsedMs: Long,
    exitProgress: Float = 0f,
    reducedMotion: Boolean = false,
  ): FluidConfirmationPose {
    val t = elapsedMs.coerceAtLeast(0L).toFloat()
    val exit = exitProgress.coerceIn(0f, 1f)
    val exitEase = FluidSweepMath.smoothstep(0f, 1f, exit)
    val exitAlpha = 1f - exitEase

    if (reducedMotion) {
      val fade = FluidSweepMath.smoothstep(0f, FluidConfirmationDefaults.ReducedFadeMs.toFloat(), t) * exitAlpha
      return FluidConfirmationPose(
        veilAlpha = fade,
        veilRevealRadius = 1.4f,
        backdropBlurDp = 0f,
        sweepProgress = 0f,
        sweepIntensity = 0f,
        buttonPulse = 0f,
        medallionAlpha = fade,
        medallionScale = 1f,
        auraBreath = 0.5f,
        iconDrawProgress = 1f,
        titleAlpha = fade,
        titleOffsetYDp = 0f,
        titleBlurDp = 0f,
        subtitleAlpha = fade,
        subtitleOffsetYDp = 0f,
        subtitleBlurDp = 0f,
        actionAlpha = fade,
        actionOffsetYDp = 0f,
      )
    }

    // Onda FluidSweep nata dal tasto premuto (0..760 ms).
    val sweepRaw = (t / FluidConfirmationDefaults.SweepDurationMs.toFloat()).coerceIn(0f, 1f)
    val sweepProg = FluidSweepMath.travelEase(sweepRaw)
    val sweepInt = if (t < FluidConfirmationDefaults.SweepDurationMs) {
      FluidSweepMath.waveEnvelope(sweepRaw) * exitAlpha
    } else {
      0f
    }
    val btnPulse = (1f - FluidSweepMath.smoothstep(30f, 260f, t)) * exitAlpha

    // Velo vitreo atmosferico: nasce gradualmente seguendo il passaggio dell'onda (pieno entro ~340 ms).
    val veilEnter = FluidSweepMath.smoothstep(20f, 330f, t)
    val veil = veilEnter * exitAlpha
    val revealRadius = FluidSweepMath.lerpFloat(0.12f, 1.38f, easeOutCubic((t / 420f).coerceIn(0f, 1f)))
    val blurDp = 22f * veilEnter * exitAlpha

    // Medaglione vero vetro `GlassBody8`: materializza al passaggio dell'onda sul centro (160..480 ms).
    val medAlpha = FluidSweepMath.smoothstep(155f, 315f, t) * exitAlpha
    val medU = ((t - 155f) / 325f).coerceIn(0f, 1f)
    val medSpring = if (medU <= 0f) {
      0f
    } else if (medU >= 1f) {
      1f
    } else {
      1f - exp(-6.6f * medU) * cos(4.7f * medU)
    }
    val exitScale = 1f - 0.045f * exitEase
    val medScale = (0.80f + 0.20f * medSpring) * exitScale

    // Respiro morbido dell'aura radiale una volta posata.
    val breathPhase = ((t - 420f).coerceAtLeast(0f) / 1400f) * (2f * PI.toFloat())
    val auraBreath = 0.5f + 0.5f * sin(breathPhase)

    // Disegno organico progressivo della spunta/icona (210..490 ms).
    val iconDraw = easeOutCubic(((t - 210f) / 280f).coerceIn(0f, 1f))

    // Tipografia con ingresso a messa a fuoco soffice (300..560 ms).
    val titleT = easeOutCubic(((t - 300f) / 210f).coerceIn(0f, 1f))
    val subT = easeOutCubic(((t - 355f) / 205f).coerceIn(0f, 1f))
    val actT = easeOutCubic(((t - 405f) / 175f).coerceIn(0f, 1f))

    return FluidConfirmationPose(
      veilAlpha = veil,
      veilRevealRadius = revealRadius,
      backdropBlurDp = blurDp,
      sweepProgress = sweepProg,
      sweepIntensity = sweepInt,
      buttonPulse = btnPulse,
      medallionAlpha = medAlpha,
      medallionScale = medScale,
      auraBreath = auraBreath,
      iconDrawProgress = iconDraw,
      titleAlpha = titleT * exitAlpha,
      titleOffsetYDp = 14f * (1f - titleT) - 6f * exitEase,
      titleBlurDp = (6.0f * (1f - titleT) + 4.5f * exitEase).coerceAtLeast(0f),
      subtitleAlpha = subT * exitAlpha,
      subtitleOffsetYDp = 11f * (1f - subT) - 4f * exitEase,
      subtitleBlurDp = (5.0f * (1f - subT) + 3.5f * exitEase).coerceAtLeast(0f),
      actionAlpha = actT * exitAlpha,
      actionOffsetYDp = 10f * (1f - actT),
    )
  }

  private fun easeOutCubic(u: Float): Float {
    val inv = 1f - u.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
  }
}

/**
 * Stato imperativo opzionale per lanciare [FluidFullScreenConfirmation] da una callback senza gestire
 * manualmente i flag booleani nella schermata.
 */
@Stable
class FluidConfirmationState internal constructor() {
  var visible: Boolean by mutableStateOf(false)
    private set

  /** Alias leggibile di [visible]. */
  val isVisible: Boolean get() = visible

  var title: String by mutableStateOf("")
    private set
  var subtitle: String? by mutableStateOf(null)
    private set
  var preset: FluidConfirmationPreset by mutableStateOf(FluidConfirmationPreset.Success)
    private set
  var sweepOrigin: FluidSweepOrigin? by mutableStateOf(null)
    private set
  var palette: FluidSweepPalette? by mutableStateOf(null)
    private set
  var holdDurationMs: Long? by mutableStateOf(FluidConfirmationDefaults.DefaultHoldDurationMs)
    private set
  var actionLabel: String? by mutableStateOf(null)
    private set
  var onAction: (() -> Unit)? by mutableStateOf(null)
    private set

  fun show(
    title: String,
    subtitle: String? = null,
    preset: FluidConfirmationPreset = FluidConfirmationPreset.Success,
    sweepOrigin: FluidSweepOrigin? = null,
    palette: FluidSweepPalette? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    holdDurationMs: Long? = if (actionLabel == null) FluidConfirmationDefaults.DefaultHoldDurationMs else null,
  ) {
    this.title = title
    this.subtitle = subtitle
    this.preset = preset
    this.sweepOrigin = sweepOrigin
    this.palette = palette
    this.holdDurationMs = holdDurationMs
    this.actionLabel = actionLabel
    this.onAction = onAction
    this.visible = true
  }

  /** Avvia la conferma facendo partire l'onda dal tasto [buttonOrigin] (o da quello catturato su [controller]). */
  fun showFromButton(
    title: String,
    subtitle: String? = null,
    preset: FluidConfirmationPreset = FluidConfirmationPreset.Success,
    controller: FluidSweepController? = null,
    buttonKey: Any? = null,
    palette: FluidSweepPalette? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    holdDurationMs: Long? = if (actionLabel == null) FluidConfirmationDefaults.DefaultHoldDurationMs else null,
  ) {
    show(
      title = title,
      subtitle = subtitle,
      preset = preset,
      sweepOrigin = controller?.resolveButtonOrigin(buttonKey),
      palette = palette,
      actionLabel = actionLabel,
      onAction = onAction,
      holdDurationMs = holdDurationMs,
    )
  }

  fun dismiss() {
    visible = false
  }
}

/** Ricorda uno stato [FluidConfirmationState] per attivare conferme a tutto schermo in modo imperativo. */
@Composable
fun rememberFluidConfirmationState(): FluidConfirmationState = remember { FluidConfirmationState() }

/**
 * Conferma a tutto schermo cinematografica, costruita sopra [FluidSweepHost] (onda rifrattiva AGSL nata dal tasto
 * premuto), messa a fuoco vitrea progressiva dello sfondo, medaglione in **vero vetro liquido `GlassBody8`**
 * (`fluidPhysicsSurfaceInked`), spunta/icone disegnate organicamente e aptica sincronizzata (`FluidHaptics`).
 *
 * Va collocata come ultimo figlio di un `Box(Modifier.fillMaxSize())` sopra la pagina (come [FluidCelebration]).
 * Se vive dentro un [FluidSweepHost] (o riceve [sweepController]), rileva automaticamente l'ultimo tasto premuto
 * con [Modifier.fluidSweepOrigin] e lancia l'onda AGSL reale direttamente sulla pagina sottostante.
 * L'inclinazione della pagina (`enablePageLean`) di [FluidSweepHost] è spenta di serie; quando attivata
 * esplicitamente dall'app applica solo uno spostamento fino a [FluidSweepDefaults.MaxLeanShiftDp] con zero scala
 * (nel rispetto della regola del vetro).
 *
 * Con [dismissOnTap] attivo, uno strato fratello dedicato a tutto schermo (posizionato dietro la colonna dei contenuti,
 * così non inghiotte `iconContent`, `verticalScroll` né annida il pulsante azione) espone `onClickLabel`, descrizione e
 * azione `Dismiss` localizzate dalle risorse del componente («Chiudi» / «Dismiss») così TalkBack non annuncia
 * mai un nodo cliccabile anonimo.
 */
@Composable
fun FluidFullScreenConfirmation(
  visible: Boolean,
  title: String,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  preset: FluidConfirmationPreset = FluidConfirmationPreset.Success,
  sweepOrigin: FluidSweepOrigin? = null,
  palette: FluidSweepPalette? = null,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  holdDurationMs: Long? = if (actionLabel == null) FluidConfirmationDefaults.DefaultHoldDurationMs else null,
  dismissOnTap: Boolean = true,
  haptic: Boolean = true,
  contentDescription: String? = null,
  sweepController: FluidSweepController? = null,
  backdrop: GlassBackdropState? = null,
  iconContent: (@Composable (progress: Float, tint: Color) -> Unit)? = null,
) {
  val policy = LocalFluidMotionPolicy.current
  val reducedMotion = policy.reducedMotion
  val haptics = LocalFluidHaptics.current
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val colorScheme = MaterialTheme.colorScheme
  val activeSweepController = sweepController ?: LocalFluidSweepController.current
  val externalBackdrop = backdrop ?: LocalGlassBackdrop.current ?: currentCanvasBackdrop()

  val currentOnDismiss by rememberUpdatedState(onDismiss)
  val currentOnAction by rememberUpdatedState(onAction)

  // Priorità origine: parametro esplicito -> ultimo tasto premuto nel FluidSweepHost -> origine del preset.
  val effectiveOrigin = sweepOrigin ?: activeSweepController?.lastButtonOrigin ?: preset.defaultOrigin
  val effectivePalette = palette ?: preset.defaultPalette
  val resolvedPalette = remember(effectivePalette, isDark) { effectivePalette.resolve(isDark) }
  val colors = remember(preset, isDark, effectivePalette, colorScheme) {
    FluidConfirmationDefaults.colors(
      preset = preset,
      isDark = isDark,
      paletteOverride = effectivePalette,
      colorScheme = colorScheme,
    )
  }

  var mounted by remember { mutableStateOf(visible) }
  var elapsedMs by remember { mutableLongStateOf(0L) }
  var exitProgress by remember { mutableFloatStateOf(0f) }
  var dismissing by remember { mutableStateOf(false) }

  LaunchedEffect(visible, reducedMotion, holdDurationMs) {
    if (visible) {
      mounted = true
      dismissing = false
      elapsedMs = 0L
      exitProgress = 0f

      if (activeSweepController != null && !reducedMotion) {
        activeSweepController.trigger(
          origin = effectiveOrigin,
          palette = effectivePalette,
          durationMs = FluidConfirmationDefaults.SweepDurationMs.toInt(),
          anticipateMs = 0,
        )
      }

      val timeScale = if (reducedMotion) 1f else policy.durationScale.coerceAtLeast(0.05f)
      val enterTargetMs = if (reducedMotion) {
        FluidConfirmationDefaults.ReducedFadeMs
      } else {
        FluidConfirmationDefaults.SweepDurationMs
      }
      val hapticAtMs = if (reducedMotion) 0L else FluidConfirmationDefaults.HapticDelayMs
      var hapticPlayed = false
      val startNanos = withFrameNanos { it }

      val totalActiveMs: Long? = holdDurationMs?.let { hold ->
        val enterBase = if (reducedMotion) {
          FluidConfirmationDefaults.ReducedFadeMs
        } else {
          FluidConfirmationDefaults.EnterDurationMs
        }
        enterBase + hold.coerceAtLeast(0L)
      }

      while (!dismissing) {
        val nowNanos = withFrameNanos { it }
        val scaledElapsed = ((nowNanos - startNanos) / 1_000_000.0 / timeScale).toLong().coerceAtLeast(0L)
        elapsedMs = scaledElapsed
        if (haptic && !hapticPlayed && scaledElapsed >= hapticAtMs) {
          hapticPlayed = true
          haptics.play(preset.defaultHaptic)
        }
        if (totalActiveMs != null && scaledElapsed >= totalActiveMs) {
          dismissing = true
          break
        }
        if (totalActiveMs == null && scaledElapsed >= enterTargetMs) {
          if (haptic && !hapticPlayed) {
            hapticPlayed = true
            haptics.play(preset.defaultHaptic)
          }
          break
        }
      }

      if (dismissing) {
        val exitDur = if (reducedMotion) FluidConfirmationDefaults.ReducedFadeMs else FluidConfirmationDefaults.ExitDurationMs
        val exitStart = withFrameNanos { it }
        while (true) {
          val now = withFrameNanos { it }
          val p = ((now - exitStart) / 1_000_000f / exitDur.toFloat()).coerceIn(0f, 1f)
          exitProgress = p
          if (p >= 1f) break
        }
        mounted = false
        currentOnDismiss()
      }
    } else if (mounted) {
      val exitDur = if (reducedMotion) FluidConfirmationDefaults.ReducedFadeMs else FluidConfirmationDefaults.ExitDurationMs
      val exitStart = withFrameNanos { it }
      while (true) {
        val now = withFrameNanos { it }
        val p = ((now - exitStart) / 1_000_000f / exitDur.toFloat()).coerceIn(0f, 1f)
        exitProgress = p
        if (p >= 1f) break
      }
      mounted = false
      exitProgress = 0f
    }
  }

  if (!mounted) return

  BackHandler(enabled = visible) {
    currentOnDismiss()
  }

  val pose = FluidConfirmationChoreography.poseAt(
    elapsedMs = elapsedMs,
    exitProgress = exitProgress,
    reducedMotion = reducedMotion,
  )

  val spokenDescription = contentDescription ?: buildString {
    append(title)
    if (!subtitle.isNullOrBlank()) {
      append(". ")
      append(subtitle)
    }
  }

  // Sorgente di fondale atmosferico dedicata al medaglione `GlassBody8`: fratelli separati, zero feedback ottico!
  val atmosphereBackdrop = rememberGlassBackdrop()
  val medallionBackdrop = if (externalBackdrop != null) {
    rememberCombinedGlassBackdrop(behind = externalBackdrop, inFront = atmosphereBackdrop)
  } else {
    atmosphereBackdrop
  }

  val dismissLabel = stringResource(R.string.fluid_confirmation_dismiss)
  CompositionLocalProvider(LocalContentColor provides colors.title) {
    val tapInteraction = remember { MutableInteractionSource() }
    Box(
      modifier = modifier
        .fillMaxSize()
        .testTag(FluidConfirmationTestTags.Overlay)
        .then(
          if (dismissOnTap) {
            // Intercetta i tap semplici non consumati dal pulsante azione o dallo scorrimento della Column,
            // senza aggiungere alcuna semantica cliccabile al genitore (che resta separata sullo strato fratello).
            Modifier.pointerInput(Unit) {
              detectTapGestures(onTap = { currentOnDismiss() })
            }
          } else {
            Modifier
          },
        ),
      contentAlignment = Alignment.Center,
    ) {
      // Strato 1 (registrato per la rifrazione del medaglione `GlassBody8`):
      // fondale vitreo atmosferico che si espande dietro l'onda dal tasto + aura radiale morbida e respirante.
      Box(
        modifier = Modifier
          .fillMaxSize()
          .glassBackdropSource(atmosphereBackdrop)
          .drawBehind {
            drawConfirmationAtmosphere(
              pose = pose,
              origin = effectiveOrigin,
              palette = resolvedPalette,
              colors = colors,
              isDark = isDark,
              isRtl = isRtl,
              reducedMotion = reducedMotion,
              hasParentAgslSweep = activeSweepController != null,
            )
          },
      )

      // Strato fratello dedicato alla chiusura al tocco (`dismissOnTap`), dietro Strato 2:
      // resta autonomo nell'albero semantico unificato (non inghiotte iconContent né verticalScroll
      // e non crea annidamenti cliccabile-dentro-cliccabile con FluidConfirmationActionButton).
      if (dismissOnTap) {
        Box(
          modifier = Modifier
            .matchParentSize()
            .clickable(
              interactionSource = tapInteraction,
              indication = null,
              onClickLabel = dismissLabel,
              onClick = { currentOnDismiss() },
            )
            .semantics {
              this.contentDescription = dismissLabel
              dismiss(label = dismissLabel) {
                currentOnDismiss()
                true
              }
            },
        )
      }

      // Strato 2: Medaglione in VERO vetro liquido `GlassBody8`, icona/spunta progressiva e tipografia a fuoco.
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .safeDrawingPadding()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 28.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        FluidConfirmationGlassMedallion(
          preset = preset,
          colors = colors,
          palette = resolvedPalette,
          backdrop = medallionBackdrop,
          isDark = isDark,
          alpha = pose.medallionAlpha,
          scale = pose.medallionScale,
          iconDrawProgress = pose.iconDrawProgress,
          iconContent = iconContent,
        )

        Spacer(modifier = Modifier.height(26.dp))

        // Blocco testo annunciato da TalkBack (`LiveRegionMode.Polite`) separato dal pulsante azione.
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
              liveRegion = LiveRegionMode.Polite
              this.contentDescription = spokenDescription
            },
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.title,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .widthIn(max = 360.dp)
              .testTag(FluidConfirmationTestTags.Title)
              .graphicsLayer {
                alpha = pose.titleAlpha
                translationY = pose.titleOffsetYDp.dp.toPx()
                renderEffect = softFocusBlurEffect(pose.titleBlurDp.dp.toPx())
              },
          )

          if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
              text = subtitle,
              style = MaterialTheme.typography.bodyLarge,
              color = colors.subtitle,
              textAlign = TextAlign.Center,
              modifier = Modifier
                .widthIn(max = 360.dp)
                .testTag(FluidConfirmationTestTags.Subtitle)
                .graphicsLayer {
                  alpha = pose.subtitleAlpha
                  translationY = pose.subtitleOffsetYDp.dp.toPx()
                  renderEffect = softFocusBlurEffect(pose.subtitleBlurDp.dp.toPx())
                },
            )
          }
        }

        if (!actionLabel.isNullOrBlank()) {
          Spacer(modifier = Modifier.height(28.dp))
          FluidConfirmationActionButton(
            label = actionLabel,
            colors = colors,
            alpha = pose.actionAlpha,
            offsetYDp = pose.actionOffsetYDp,
            onClick = {
              val action = currentOnAction
              if (action != null) action() else currentOnDismiss()
            },
          )
        }
      }
    }
  }
}

/** Sovraccarico ergonomico guidato da [FluidConfirmationState]. */
@Composable
fun FluidFullScreenConfirmation(
  state: FluidConfirmationState,
  modifier: Modifier = Modifier,
  dismissOnTap: Boolean = true,
  haptic: Boolean = true,
  sweepController: FluidSweepController? = null,
  backdrop: GlassBackdropState? = null,
) {
  FluidFullScreenConfirmation(
    visible = state.visible,
    title = state.title,
    onDismiss = { state.dismiss() },
    modifier = modifier,
    subtitle = state.subtitle,
    preset = state.preset,
    sweepOrigin = state.sweepOrigin,
    palette = state.palette,
    holdDurationMs = state.holdDurationMs,
    actionLabel = state.actionLabel,
    onAction = {
      state.onAction?.invoke()
      state.dismiss()
    },
    dismissOnTap = dismissOnTap,
    haptic = haptic,
    sweepController = sweepController,
    backdrop = backdrop,
  )
}

/** Tag di test pubblici per ispezione semantica e prove UI. */
object FluidConfirmationTestTags {
  const val Overlay = "fluid_confirmation_overlay"
  const val Medallion = "fluid_confirmation_medallion"
  const val Title = "fluid_confirmation_title"
  const val Subtitle = "fluid_confirmation_subtitle"
  const val ActionButton = "fluid_confirmation_action"
}

/** Effetto di messa a fuoco soffice per l'ingresso della tipografia su API 31+ (nullo sotto API 31 o a fuoco pieno). */
private fun softFocusBlurEffect(radiusPx: Float): androidx.compose.ui.graphics.RenderEffect? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || radiusPx < 0.6f) return null
  if (Build.FINGERPRINT == "robolectric") return null
  return android.graphics.RenderEffect
    .createBlurEffect(radiusPx, radiusPx, android.graphics.Shader.TileMode.DECAL)
    .asComposeRenderEffect()
}

/**
 * Disegna il fondale vitreo atmosferico dietro il medaglione `GlassBody8`:
 *  1. Rivelazione radiale morbida dallo stesso punto del tasto premuto (zero scatto secco a un rettangolo piatto);
 *  2. Aura cromatica bicolore morbida e respirante dietro il centro (fornisce profondità luminosa reale che
 *     `GlassBody8` rifrange attorno ai propri bordi!);
 *  3. Onda atmosferica diffusa di raccordo se non c'è un [FluidSweepHost] genitore attivo.
 */
private fun DrawScope.drawConfirmationAtmosphere(
  pose: FluidConfirmationPose,
  origin: FluidSweepOrigin,
  palette: FluidSweepResolvedPalette,
  colors: FluidConfirmationColors,
  isDark: Boolean,
  isRtl: Boolean,
  reducedMotion: Boolean,
  hasParentAgslSweep: Boolean,
) {
  if (pose.veilAlpha <= 0.001f && pose.sweepIntensity <= 0.001f && pose.buttonPulse <= 0.001f) return
  val w = size.width
  val h = size.height
  if (w <= 1f || h <= 1f) return

  val originNorm = FluidSweepMath.originCenter(origin, isRtl)
  val originPx = Offset(originNorm.x * w, originNorm.y * h)
  val maxR = hypot(max(originPx.x, w - originPx.x), max(originPx.y, h - originPx.y)).coerceAtLeast(1f)

  // 1. Velo vitreo atmosferico rivelato morbidamente a partire dal tasto premuto.
  if (pose.veilAlpha > 0.001f) {
    val targetAlpha = colors.scrim.alpha * pose.veilAlpha
    if (reducedMotion || pose.veilRevealRadius >= 1.25f) {
      drawRect(color = colors.scrim.copy(alpha = targetAlpha))
    } else {
      val r = (pose.veilRevealRadius * maxR).coerceAtLeast(24f)
      drawRect(
        brush = Brush.radialGradient(
          colorStops = arrayOf(
            0.0f to colors.scrim.copy(alpha = targetAlpha),
            0.62f to colors.scrim.copy(alpha = targetAlpha * 0.92f),
            0.90f to colors.scrim.copy(alpha = targetAlpha * 0.45f),
            1.0f to colors.scrim.copy(alpha = targetAlpha * 0.14f),
          ),
          center = originPx,
          radius = r,
        ),
      )
    }

    // 2. Aura atmosferica bicolore morbida e respirante dietro il medaglione (rifratta da GlassBody8!).
    val glowBlend = if (isDark) BlendMode.Screen else BlendMode.SrcOver
    val breathGain = 0.90f + 0.20f * pose.auraBreath
    val center = Offset(w * 0.5f, h * 0.43f)
    val mainRadius = min(w, h) * 0.72f * breathGain
    val auraAlpha = colors.aura.alpha * pose.veilAlpha * breathGain

    drawCircle(
      brush = Brush.radialGradient(
        colorStops = arrayOf(
          0.0f to lerp(palette.core, palette.mid, 0.55f).copy(alpha = auraAlpha * 1.05f),
          0.34f to palette.mid.copy(alpha = auraAlpha * 0.68f),
          0.68f to palette.behind.copy(alpha = auraAlpha * 0.24f),
          1.0f to Color.Transparent,
        ),
        center = center,
        radius = mainRadius.coerceAtLeast(1f),
      ),
      radius = mainRadius,
      center = center,
      blendMode = glowBlend,
    )

    // Secondo lobo cromatico decentrato (ahead) così la lente perimetrale del medaglione `GlassBody8` piega un
    // gradiente ricco e vivo anziché un colore piatto uniforme.
    val lobeOffset = Offset(center.x - min(w, h) * 0.16f, center.y - min(w, h) * 0.12f)
    val lobeRadius = min(w, h) * 0.44f
    drawCircle(
      brush = Brush.radialGradient(
        colorStops = arrayOf(
          0.0f to palette.ahead.copy(alpha = auraAlpha * 0.65f),
          0.55f to palette.ahead.copy(alpha = auraAlpha * 0.22f),
          1.0f to Color.Transparent,
        ),
        center = lobeOffset,
        radius = lobeRadius.coerceAtLeast(1f),
      ),
      radius = lobeRadius,
      center = lobeOffset,
      blendMode = glowBlend,
    )
  }

  // 3. Onda diffusa nata dal tasto premuto (attenuata se già applicata in AGSL sul FluidSweepHost genitore).
  if (!reducedMotion && (pose.sweepIntensity > 0.001f || pose.buttonPulse > 0.001f)) {
    val waveGain = if (hasParentAgslSweep) 0.52f else 1.0f
    drawFluidSweepDiffuseCanvasWave(
      origin = origin,
      palette = palette,
      progress = pose.sweepProgress,
      intensity = pose.sweepIntensity * waveGain,
      buttonPulse = pose.buttonPulse * waveGain,
      isDark = isDark,
      isRtl = isRtl,
    )
  }
}

/**
 * Medaglione centrale costruito col **VERO vetro liquido AGSL `GlassBody8`** (`fluidPhysicsSurfaceInked`):
 *  - Su Android 13+ GPU usa `fluidPhysicsSurfaceInked` su una `FluidForm.Slab` circolare che varia raggio/taglia
 *    direttamente dentro la geometria SDF (zero `scale` su antenati di un vetro, nel rispetto delle regole
 *    dell'engine!), rifrangendo l'aura atmosferica sottostante con autentico filo speculare e dispersione `GlassBody8`;
 *  - Su API < 33 o Robolectric ripiega sul vetro traslucido pulito con filo speculare sottile e zero gradienti
 *    "a bolla", mantenendo pieno contrasto WCAG >= 4,5:1 sull'icona/spunta.
 */
@Composable
private fun FluidConfirmationGlassMedallion(
  preset: FluidConfirmationPreset,
  colors: FluidConfirmationColors,
  palette: FluidSweepResolvedPalette,
  backdrop: GlassBackdropState,
  isDark: Boolean,
  alpha: Float,
  scale: Float,
  iconDrawProgress: Float,
  iconContent: (@Composable (progress: Float, tint: Color) -> Unit)?,
) {
  val sizeDp = FluidConfirmationDefaults.MedallionSizeDp.dp
  val density = LocalDensity.current
  val boxPx = with(density) { sizeDp.toPx() }
  val view = LocalView.current

  val usesRealGlassBody8 = remember(view) {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      Build.FINGERPRINT != "robolectric" &&
      view.isHardwareAccelerated
  }

  val fullSlab = remember(boxPx) {
    FluidForm.Slab(
      frame = Rect(0f, 0f, boxPx, boxPx),
      cornerRadii = FluidCornerRadii.all(boxPx * 0.5f),
    )
  }
  val physicsState = rememberFluidPhysicsState(fullSlab)

  // Aggiorna la geometria elastica del disco direttamente nella `FluidForm.Slab` (mai scalando il nodo del vetro).
  val clampedScale = scale.coerceIn(0.65f, 1.08f)
  val inset = boxPx * 0.5f * (1f - clampedScale)
  val liveRadius = (boxPx * clampedScale * 0.5f).coerceAtLeast(2f)
  val liveSlab = FluidForm.Slab(
    frame = Rect(inset, inset, boxPx - inset, boxPx - inset),
    cornerRadii = FluidCornerRadii.all(liveRadius),
  )
  physicsState.snapTo(liveSlab)

  val glassTint = remember(colors.medallionFill, colors.medallionRimShade, palette.mid, isDark) {
    GlassTint(
      overlay = if (isDark) {
        palette.mid.copy(alpha = 0.14f)
      } else {
        palette.mid.copy(alpha = 0.09f)
      },
      fallback = colors.medallionFill,
      hairline = colors.medallionRimShade,
      mode = GlassTintMode.Colored,
    )
  }
  val medallionOptics = remember { GlassDefaults.optics(GlassRole.Floating) }
  val shadowColor = remember(isDark) { glassShadowColor(isDark) }

  Box(
    modifier = Modifier
      .size(sizeDp)
      .testTag(FluidConfirmationTestTags.Medallion),
    contentAlignment = Alignment.Center,
  ) {
    // Strato vetro `GlassBody8` autentico (o ripiego pulito API < 33 / Robolectric).
    if (usesRealGlassBody8) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .fluidPhysicsSurfaceInked(
            state = physicsState,
            backdrop = backdrop,
            tint = glassTint,
            role = GlassRole.Floating,
            optics = medallionOptics,
            tier = FluidPhysicsTier.Full,
            intensity = { alpha.coerceIn(0f, 1f) },
            ink = null,
          ),
      )
    } else {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer {
            this.alpha = alpha.coerceIn(0f, 1f)
            scaleX = clampedScale
            scaleY = clampedScale
          }
          .drawBehind {
            val radius = min(size.width, size.height) * 0.5f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)

            // Ombra calibrata del vetro (coerente con `glassShadowColor`).
            drawCircle(
              brush = Brush.radialGradient(
                colorStops = arrayOf(
                  0.52f to shadowColor,
                  0.85f to shadowColor.copy(alpha = shadowColor.alpha * 0.32f),
                  1.0f to Color.Transparent,
                ),
                center = Offset(center.x, center.y + 6.dp.toPx()),
                radius = radius * 1.24f,
              ),
              radius = radius * 1.24f,
              center = Offset(center.x, center.y + 6.dp.toPx()),
            )

            // Corpo traslucido pulito (zero gradienti "a bolla").
            drawCircle(
              color = colors.medallionFill,
              radius = radius,
              center = center,
            )

            // Filo speculare sottilissimo coerente con `GlassLight`.
            val rimWidth = 0.95.dp.toPx()
            drawCircle(
              brush = Brush.linearGradient(
                colorStops = arrayOf(
                  0.0f to colors.medallionRimLight,
                  0.40f to colors.medallionRimLight.copy(alpha = colors.medallionRimLight.alpha * 0.32f),
                  0.74f to colors.medallionRimShade,
                  1.0f to colors.medallionRimLight.copy(alpha = colors.medallionRimLight.alpha * 0.58f),
                ),
                start = Offset(center.x, center.y - radius),
                end = Offset(center.x, center.y + radius),
              ),
              radius = radius - rimWidth * 0.5f,
              center = center,
              style = Stroke(width = rimWidth),
              blendMode = if (isDark) BlendMode.Plus else BlendMode.SrcOver,
            )
            if (!isDark) {
              drawCircle(
                color = colors.medallionRimShade,
                radius = radius - 0.35.dp.toPx(),
                center = center,
                style = Stroke(width = 0.65.dp.toPx()),
              )
            }
          }
          .clip(CircleShape),
      )
    }

    // Glifo / spunta disegnata progressivamente sopra il medaglione di vetro.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .graphicsLayer {
          this.alpha = alpha.coerceIn(0f, 1f)
          scaleX = clampedScale
          scaleY = clampedScale
        },
      contentAlignment = Alignment.Center,
    ) {
      if (iconContent != null) {
        iconContent(iconDrawProgress, colors.iconTint)
      } else if (preset is FluidConfirmationPreset.Custom && preset.icon != null) {
        Icon(
          imageVector = preset.icon,
          contentDescription = null,
          tint = colors.iconTint,
          modifier = Modifier
            .size(42.dp)
            .graphicsLayer {
              val s = 0.82f + 0.18f * iconDrawProgress
              scaleX = s
              scaleY = s
              this.alpha = iconDrawProgress.coerceIn(0f, 1f)
            },
        )
      } else {
        FluidConfirmationGlyph(
          preset = preset,
          progress = iconDrawProgress,
          tint = colors.iconTint,
          modifier = Modifier.size(48.dp),
        )
      }
    }
  }
}

/**
 * Glifi vettoriali nativi con tratto disegnato progressivamente (`0f..1f`), nitidi a qualunque densità.
 */
@Composable
private fun FluidConfirmationGlyph(
  preset: FluidConfirmationPreset,
  progress: Float,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  val path = remember { Path() }
  Canvas(modifier = modifier) {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0.001f) return@Canvas
    val strokeW = (size.minDimension * 0.095f).coerceAtLeast(2.6.dp.toPx())
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (preset) {
      FluidConfirmationPreset.Success -> {
        drawProgressiveCheckmark(
          path = path,
          start = Offset(size.width * 0.19f, size.height * 0.53f),
          elbow = Offset(size.width * 0.41f, size.height * 0.74f),
          end = Offset(size.width * 0.83f, size.height * 0.28f),
          progress = p,
          tint = tint,
          stroke = stroke,
        )
      }
      FluidConfirmationPreset.Sent -> {
        drawSentPlaneGlyph(path = path, progress = p, tint = tint, strokeWidth = strokeW * 0.86f)
      }
      FluidConfirmationPreset.Saved -> {
        drawSavedBookmarkCheckGlyph(path = path, progress = p, tint = tint, strokeWidth = strokeW * 0.86f)
      }
      FluidConfirmationPreset.SignedIn,
      FluidConfirmationPreset.Verified,
      -> {
        drawShieldCheckGlyph(path = path, progress = p, tint = tint, strokeWidth = strokeW * 0.84f)
      }
      is FluidConfirmationPreset.Custom -> {
        if (preset.drawCheckmark) {
          drawProgressiveCheckmark(
            path = path,
            start = Offset(size.width * 0.19f, size.height * 0.53f),
            elbow = Offset(size.width * 0.41f, size.height * 0.74f),
            end = Offset(size.width * 0.83f, size.height * 0.28f),
            progress = p,
            tint = tint,
            stroke = stroke,
          )
        }
      }
    }
  }
}

/** Disegna una spunta a due tratti con interpolazione analitica esatta lungo la lunghezza d'arco (`0..1`). */
private fun DrawScope.drawProgressiveCheckmark(
  path: Path,
  start: Offset,
  elbow: Offset,
  end: Offset,
  progress: Float,
  tint: Color,
  stroke: Stroke,
) {
  val p = progress.coerceIn(0f, 1f)
  if (p <= 0.001f) return
  val len1 = hypot(elbow.x - start.x, elbow.y - start.y)
  val len2 = hypot(end.x - elbow.x, end.y - elbow.y)
  val total = (len1 + len2).coerceAtLeast(1f)
  val drawn = p * total

  path.reset()
  path.moveTo(start.x, start.y)
  if (drawn <= len1) {
    val f = (drawn / len1.coerceAtLeast(1f)).coerceIn(0f, 1f)
    path.lineTo(
      FluidSweepMath.lerpFloat(start.x, elbow.x, f),
      FluidSweepMath.lerpFloat(start.y, elbow.y, f),
    )
  } else {
    path.lineTo(elbow.x, elbow.y)
    val f = ((drawn - len1) / len2.coerceAtLeast(1f)).coerceIn(0f, 1f)
    path.lineTo(
      FluidSweepMath.lerpFloat(elbow.x, end.x, f),
      FluidSweepMath.lerpFloat(elbow.y, end.y, f),
    )
  }
  drawPath(path = path, color = tint, style = stroke)
}

/** Aeroplanino di carta pulito con scia di lancio progressiva per [FluidConfirmationPreset.Sent]. */
private fun DrawScope.drawSentPlaneGlyph(
  path: Path,
  progress: Float,
  tint: Color,
  strokeWidth: Float,
) {
  val w = size.width
  val h = size.height
  val glide = FluidSweepMath.smoothstep(0f, 0.85f, progress)
  val dx = -w * 0.14f * (1f - glide)
  val dy = h * 0.14f * (1f - glide)
  val planeAlpha = FluidSweepMath.smoothstep(0f, 0.35f, progress)

  val trailP = FluidSweepMath.smoothstep(0.10f, 0.90f, progress)
  if (trailP > 0.02f) {
    val tailStart = Offset(w * 0.14f, h * 0.82f)
    val tailEnd = Offset(
      FluidSweepMath.lerpFloat(tailStart.x, w * 0.34f + dx, trailP),
      FluidSweepMath.lerpFloat(tailStart.y, h * 0.62f + dy, trailP),
    )
    drawLine(
      color = tint.copy(alpha = 0.45f * planeAlpha),
      start = tailStart,
      end = tailEnd,
      strokeWidth = strokeWidth * 0.72f,
      cap = StrokeCap.Round,
    )
  }

  val tip = Offset(w * 0.86f + dx, h * 0.16f + dy)
  val topWing = Offset(w * 0.16f + dx, h * 0.44f + dy)
  val centerFold = Offset(w * 0.47f + dx, h * 0.54f + dy)
  val bottomWing = Offset(w * 0.60f + dx, h * 0.84f + dy)

  path.reset()
  path.moveTo(tip.x, tip.y)
  path.lineTo(topWing.x, topWing.y)
  path.lineTo(centerFold.x, centerFold.y)
  path.lineTo(bottomWing.x, bottomWing.y)
  path.close()
  drawPath(
    path = path,
    color = tint.copy(alpha = planeAlpha),
    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
  drawLine(
    color = tint.copy(alpha = planeAlpha),
    start = centerFold,
    end = tip,
    strokeWidth = strokeWidth * 0.85f,
    cap = StrokeCap.Round,
  )
}

/** Segnalibro elegante con spunta interna disegnata progressivamente per [FluidConfirmationPreset.Saved]. */
private fun DrawScope.drawSavedBookmarkCheckGlyph(
  path: Path,
  progress: Float,
  tint: Color,
  strokeWidth: Float,
) {
  val w = size.width
  val h = size.height
  val bodyAlpha = FluidSweepMath.smoothstep(0f, 0.35f, progress)
  val r = w * 0.14f
  val left = w * 0.18f
  val right = w * 0.82f
  val top = h * 0.14f
  val bottom = h * 0.86f

  path.reset()
  path.moveTo(left + r, top)
  path.lineTo(right - r, top)
  path.quadraticTo(right, top, right, top + r)
  path.lineTo(right, bottom)
  path.lineTo(w * 0.50f, h * 0.71f)
  path.lineTo(left, bottom)
  path.lineTo(left, top + r)
  path.quadraticTo(left, top, left + r, top)
  path.close()
  drawPath(
    path = path,
    color = tint.copy(alpha = 0.88f * bodyAlpha),
    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )

  val checkP = ((progress - 0.22f) / 0.78f).coerceIn(0f, 1f)
  drawProgressiveCheckmark(
    path = path,
    start = Offset(w * 0.33f, h * 0.44f),
    elbow = Offset(w * 0.45f, h * 0.56f),
    end = Offset(w * 0.68f, h * 0.32f),
    progress = checkP,
    tint = tint,
    stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
}

/** Scudo cristallino con spunta progressiva interna per [FluidConfirmationPreset.SignedIn] e [FluidConfirmationPreset.Verified]. */
private fun DrawScope.drawShieldCheckGlyph(
  path: Path,
  progress: Float,
  tint: Color,
  strokeWidth: Float,
) {
  val w = size.width
  val h = size.height
  val shieldAlpha = FluidSweepMath.smoothstep(0f, 0.36f, progress)

  path.reset()
  path.moveTo(w * 0.50f, h * 0.11f)
  path.lineTo(w * 0.84f, h * 0.24f)
  path.lineTo(w * 0.84f, h * 0.48f)
  path.cubicTo(w * 0.84f, h * 0.70f, w * 0.68f, h * 0.83f, w * 0.50f, h * 0.90f)
  path.cubicTo(w * 0.32f, h * 0.83f, w * 0.16f, h * 0.70f, w * 0.16f, h * 0.48f)
  path.lineTo(w * 0.16f, h * 0.24f)
  path.close()
  drawPath(
    path = path,
    color = tint.copy(alpha = 0.88f * shieldAlpha),
    style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )

  val checkP = ((progress - 0.24f) / 0.76f).coerceIn(0f, 1f)
  drawProgressiveCheckmark(
    path = path,
    start = Offset(w * 0.33f, h * 0.51f),
    elbow = Offset(w * 0.45f, h * 0.63f),
    end = Offset(w * 0.69f, h * 0.38f),
    progress = checkP,
    tint = tint,
    stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
  )
}

/**
 * Pulsante capsula moderno della conferma: riempimento pulito (zero gradienti "a bolla") +
 * bordicino vetroso speculare sottilissimo + contrasto >= 4,5:1 + bersaglio minimo 48 dp.
 */
@Composable
private fun FluidConfirmationActionButton(
  label: String,
  colors: FluidConfirmationColors,
  alpha: Float,
  offsetYDp: Float,
  onClick: () -> Unit,
) {
  val shape = FluidCapsuleShape
  Box(
    modifier = Modifier
      .testTag(FluidConfirmationTestTags.ActionButton)
      .graphicsLayer {
        this.alpha = alpha
        translationY = offsetYDp.dp.toPx()
      }
      .widthIn(min = 144.dp, max = 320.dp)
      .defaultMinSize(minHeight = 48.dp)
      .fluidPressable(
        onClick = onClick,
        role = Role.Button,
        haptic = FluidHapticEvent.Confirm,
        focusShape = shape,
        feedback = FluidPressFeedback.Expand,
      )
      .clip(shape)
      .background(colors.actionFill)
      .drawBehind {
        val strokeW = 0.9.dp.toPx()
        val inset = strokeW * 0.5f
        val r = (size.height * 0.5f).coerceAtLeast(1f)
        drawRoundRect(
          brush = Brush.linearGradient(
            colorStops = arrayOf(
              0.0f to colors.actionRim,
              0.5f to colors.actionRim.copy(alpha = colors.actionRim.alpha * 0.32f),
              1.0f to colors.actionRim.copy(alpha = colors.actionRim.alpha * 0.65f),
            ),
            start = Offset(0f, 0f),
            end = Offset(0f, size.height),
          ),
          topLeft = Offset(inset, inset),
          size = Size(size.width - strokeW, size.height - strokeW),
          cornerRadius = CornerRadius(r, r),
          style = Stroke(width = strokeW),
        )
      }
      .padding(horizontal = 28.dp, vertical = 12.dp),
    contentAlignment = Alignment.Center,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
      color = colors.actionContent,
      textAlign = TextAlign.Center,
    )
  }
}
