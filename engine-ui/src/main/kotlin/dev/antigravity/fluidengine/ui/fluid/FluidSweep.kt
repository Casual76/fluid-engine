/*
 * FluidSweep — Onda rifrattiva e atmosferica AGSL nata dal tasto premuto con lean traslazionale opzionale (F8.146b · Ondata C · P9; R38 · FY-60 / D2).
 *
 * Implementazione originale nativa in Jetpack Compose + AGSL (`FluidSweepShader.kt`) + ripiego Canvas diffuso.
 * Ispirazione concettuale: onde di distorsione e luce su vetro liquido per momenti speciali dell'interfaccia (vedi
 * `LICENSES/LiquidGlassWeb-F8146.md`); nessun codice web copiato.
 *
 * Progetto F8.146b (aggiornato R38 · FY-60 / D2):
 *  - Partenza fisica dal tasto premuto (`FluidSweepOrigin.FromButton` + `Modifier.fluidSweepOrigin(...)` +
 *    `controller.triggerFromButton(...)`): il tasto emette un impulso luminoso morbido + lieve micro-affondo;
 *    l'eventuale inclinazione della pagina (`enablePageLean`) è spenta di serie e, se accesa esplicitamente
 *    dall'app, applica solo traslazione (fino a `MaxLeanShiftDp`) e mai scala (regola del vetro);
 *  - Banda gaussiana asimmetrica AMPISSIMA e vellutata (~32–40% della diagonale, zero linee rigide o creste a lama)
 *    con rifrazione ottica liquida reale e dispersione prismatica morbida;
 *  - A riposo (`FluidSweepPhase.Idle`) il costo è zero: nessun `RenderEffect`, nessun overlay, nessuna intercettazione
 *    dei tocchi;
 *  - Con «Riduci movimento» attivo: nessun lean e nessuna distorsione, solo breve bagliore statico con callback intatti.
 */
package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.glass.backdrop.internal.RuntimeShaderEffect
import dev.antigravity.fluidengine.ui.glass.field.FluidSweepShaderBridge
import dev.antigravity.fluidengine.ui.theme.Oklch
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Da dove nasce l'onda rifrattiva e atmosferica di [FluidSweepHost].
 *
 *  - [FromButton]: nasce fisicamente dalla sagoma a capsula arrotondata del tasto appena premuto
 *    ([normalizedBounds] in `0..1` nello spazio dell'host) e si rilassa in un'onda radiale ampia e organica;
 *  - [Center]: onda radiale morbida dal punto normalizzato [Center.normalizedOffset] (o via [fromOffset]);
 *  - [Top], [Bottom], [Start], [End]: onda ampia e organica dal bordo indicato ([Start]/[End] si specchiano in RTL).
 */
@Immutable
sealed interface FluidSweepOrigin {
  data object Top : FluidSweepOrigin
  data object Bottom : FluidSweepOrigin
  data object Start : FluidSweepOrigin
  data object End : FluidSweepOrigin

  @Immutable
  data class Center(val normalizedOffset: Offset = Offset(0.5f, 0.5f)) : FluidSweepOrigin

  /**
   * Origine fisica legata al tasto premuto: [normalizedBounds] descrive il rettangolo del tasto normalizzato
   * in `0..1` rispetto al contenitore [FluidSweepHost], e [cornerRadiusNormalized] indica il raggio d'angolo
   * come frazione del lato corto (`0.5f` = capsula piena, `0.25f` = rettangolo arrotondato).
   */
  @Immutable
  data class FromButton(
    val normalizedBounds: Rect,
    val cornerRadiusNormalized: Float = 0.5f,
  ) : FluidSweepOrigin {
    val center: Offset get() = normalizedBounds.center
  }

  companion object {
    /** Converte un punto locale [offset] in un contenitore di taglia [containerSize] in un'origine radiale [Center]. */
    fun fromOffset(offset: Offset, containerSize: Size): Center {
      if (containerSize.width <= 0f || containerSize.height <= 0f) return Center()
      val nx = (offset.x / containerSize.width).coerceIn(0f, 1f)
      val ny = (offset.y / containerSize.height).coerceIn(0f, 1f)
      return Center(Offset(nx, ny))
    }

    /** Converte il rettangolo [boundsInHost] di un tasto dentro un host di taglia [containerSize] in [FromButton]. */
    fun fromButton(
      boundsInHost: Rect,
      containerSize: Size,
      cornerRadiusNormalized: Float = 0.5f,
    ): FromButton {
      if (containerSize.width <= 1f || containerSize.height <= 1f) {
        return DefaultBottomButton
      }
      val left = (boundsInHost.left / containerSize.width).coerceIn(0f, 1f)
      val top = (boundsInHost.top / containerSize.height).coerceIn(0f, 1f)
      val right = (boundsInHost.right / containerSize.width).coerceIn(left, 1f)
      val bottom = (boundsInHost.bottom / containerSize.height).coerceIn(top, 1f)
      if (right - left < 0.005f || bottom - top < 0.005f) {
        return DefaultBottomButton
      }
      return FromButton(
        normalizedBounds = Rect(left, top, right, bottom),
        cornerRadiusNormalized = cornerRadiusNormalized.coerceIn(0f, 0.5f),
      )
    }

    /** Converte [boundsInRoot] del tasto rispetto ai limiti [hostBoundsInRoot] di [FluidSweepHost] in [FromButton]. */
    fun fromButtonInRoot(
      boundsInRoot: Rect,
      hostBoundsInRoot: Rect,
      cornerRadiusNormalized: Float = 0.5f,
    ): FromButton {
      if (hostBoundsInRoot.width <= 1f || hostBoundsInRoot.height <= 1f) {
        return DefaultBottomButton
      }
      val local = Rect(
        left = boundsInRoot.left - hostBoundsInRoot.left,
        top = boundsInRoot.top - hostBoundsInRoot.top,
        right = boundsInRoot.right - hostBoundsInRoot.left,
        bottom = boundsInRoot.bottom - hostBoundsInRoot.top,
      )
      return fromButton(local, hostBoundsInRoot.size, cornerRadiusNormalized)
    }

    /** Origine predefinita per un pulsante CTA primario in basso quando non sono ancora stati registrati limiti reali. */
    val DefaultBottomButton: FromButton = FromButton(
      normalizedBounds = Rect(0.08f, 0.855f, 0.92f, 0.925f),
      cornerRadiusNormalized = 0.5f,
    )
  }
}

/**
 * Colori risolti di una [FluidSweepPalette] per un lato del tema (chiaro o scuro).
 */
@Immutable
data class FluidSweepResolvedPalette(
  /** Luce diffusa perlata del cuore dell'onda e dell'impulso sul tasto. */
  val core: Color,
  /** Tinta principale della campana atmosferica. */
  val mid: Color,
  /** Tinta profonda della scia che si dissolve. */
  val trail: Color,
  /** Diffusione prismatica anteriore morbida. */
  val ahead: Color,
  /** Diffusione prismatica posteriore vellutata. */
  val behind: Color,
  /** Alone morbido perimetrale stile vetro allo sfioramento dei bordi. */
  val edgeGlow: Color,
)

/**
 * Palette cromatica di [FluidSweepHost], calibrata sia per tema chiaro sia per tema scuro:
 * toni luminosi, profondi e vellutati per onde atmosferiche che valorizzano il vetro senza sporcare il testo.
 */
@Immutable
sealed class FluidSweepPalette {

  /** Risolve i colori effettivi per il tema corrente ([isDark]). */
  abstract fun resolve(isDark: Boolean): FluidSweepResolvedPalette

  /** Accento Fluid: blu zaffiro, iride luminosa e ciano cristallino. */
  data object Iris : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette = if (isDark) {
      FluidSweepResolvedPalette(
        core = Color(0xFFDCEBFF),
        mid = Color(0xFF5B9BFF),
        trail = Color(0xFF7C3AED),
        ahead = Color(0xFF67E8F9),
        behind = Color(0xFFA78BFA),
        edgeGlow = Color(0xFF60A5FA),
      )
    } else {
      FluidSweepResolvedPalette(
        core = Color(0xFFEFF6FF),
        mid = Color(0xFF3B82F6),
        trail = Color(0xFF6D28D9),
        ahead = Color(0xFF0EA5E9),
        behind = Color(0xFF7C3AED),
        edgeGlow = Color(0xFF3B82F6),
      )
    }
  }

  /** Smeraldo e menta cristallina: pensata per conferme, salvataggi e completamenti riusciti. */
  data object Emerald : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette = if (isDark) {
      FluidSweepResolvedPalette(
        core = Color(0xFFD1FAE5),
        mid = Color(0xFF34D399),
        trail = Color(0xFF0D9488),
        ahead = Color(0xFF6EE7B7),
        behind = Color(0xFF2DD4BF),
        edgeGlow = Color(0xFF34D399),
      )
    } else {
      FluidSweepResolvedPalette(
        core = Color(0xFFECFDF5),
        mid = Color(0xFF10B981),
        trail = Color(0xFF0F766E),
        ahead = Color(0xFF34D399),
        behind = Color(0xFF0D9488),
        edgeGlow = Color(0xFF10B981),
      )
    }
  }

  /** Azzurro glaciale e blu oceano profondo: invii, sincronizzazioni e azioni di rete. */
  data object Ocean : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette = if (isDark) {
      FluidSweepResolvedPalette(
        core = Color(0xFFE0F2FE),
        mid = Color(0xFF38BDF8),
        trail = Color(0xFF2563EB),
        ahead = Color(0xFF7DD3FC),
        behind = Color(0xFF60A5FA),
        edgeGlow = Color(0xFF38BDF8),
      )
    } else {
      FluidSweepResolvedPalette(
        core = Color(0xFFF0F9FF),
        mid = Color(0xFF0284C7),
        trail = Color(0xFF1D4ED8),
        ahead = Color(0xFF38BDF8),
        behind = Color(0xFF2563EB),
        edgeGlow = Color(0xFF0EA5E9),
      )
    }
  }

  /** Ambra solare e corallo caldo: momenti celebrativi, traguardi e novità in evidenza. */
  data object Sunset : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette = if (isDark) {
      FluidSweepResolvedPalette(
        core = Color(0xFFFEF3C7),
        mid = Color(0xFFFB923C),
        trail = Color(0xFFF43F5E),
        ahead = Color(0xFFFDE68A),
        behind = Color(0xFFFB7185),
        edgeGlow = Color(0xFFF59E0B),
      )
    } else {
      FluidSweepResolvedPalette(
        core = Color(0xFFFFFBEB),
        mid = Color(0xFFEA580C),
        trail = Color(0xFFE11D48),
        ahead = Color(0xFFF59E0B),
        behind = Color(0xFFF43F5E),
        edgeGlow = Color(0xFFF97316),
      )
    }
  }

  /** Vetro perla neutro ed elegante: pura luce rifratta senza tinta dominante. */
  data object Mono : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette = if (isDark) {
      FluidSweepResolvedPalette(
        core = Color(0xFFFFFFFF),
        mid = Color(0xFFCBD5E1),
        trail = Color(0xFF64748B),
        ahead = Color(0xFFF1F5F9),
        behind = Color(0xFF94A3B8),
        edgeGlow = Color(0xFFE2E8F0),
      )
    } else {
      FluidSweepResolvedPalette(
        core = Color(0xFFFFFFFF),
        mid = Color(0xFF64748B),
        trail = Color(0xFF475569),
        ahead = Color(0xFF94A3B8),
        behind = Color(0xFF64748B),
        edgeGlow = Color(0xFF94A3B8),
      )
    }
  }

  /**
   * Palette personalizzata per un'app dell'ecosistema.
   *
   * @param colors da 1 a 3 colori ordinati dalla luce centrale alla scia; se ne arrivano meno vengono derivati con
   *   interpolazione morbida.
   * @param ahead diffusione prismatica davanti al fronte.
   * @param behind diffusione prismatica dietro al fronte.
   */
  @Immutable
  data class Custom(
    val colors: List<Color>,
    val ahead: Color,
    val behind: Color,
  ) : FluidSweepPalette() {
    override fun resolve(isDark: Boolean): FluidSweepResolvedPalette {
      val c0 = colors.getOrElse(0) { ahead }
      val c1 = colors.getOrElse(1) { c0 }
      val c2 = colors.getOrElse(2) { behind }
      val core = lerp(c0, Color.White, if (isDark) 0.55f else 0.72f)
      val edge = lerp(c1, ahead, 0.35f)
      return FluidSweepResolvedPalette(
        core = core,
        mid = c1,
        trail = c2,
        ahead = ahead,
        behind = behind,
        edgeGlow = edge,
      )
    }
  }

  companion object {
    /**
     * Deriva una palette armonica con diffusione prismatica (`ahead` +26° / `behind` −24° in OKLCH)
     * da qualsiasi colore d'accento dell'app.
     */
    fun fromAccent(accent: Color): FluidSweepPalette {
      val base = Oklch.of(accent)
      if (base.c < 0.025f) return Mono
      val rad = (PI / 180.0).toFloat()
      val core = Oklch(
        l = (base.l + 0.24f).coerceIn(0.76f, 0.96f),
        c = (base.c * 0.65f).coerceIn(0.03f, 0.14f),
        h = base.h,
      ).toColor()
      val mid = Oklch(
        l = base.l.coerceIn(0.52f, 0.72f),
        c = base.c.coerceIn(0.11f, 0.22f),
        h = base.h,
      ).toColor()
      val trail = Oklch(
        l = (base.l - 0.10f).coerceIn(0.38f, 0.60f),
        c = base.c.coerceIn(0.11f, 0.22f),
        h = base.h - 18f * rad,
      ).toColor()
      val ahead = Oklch(
        l = (base.l + 0.14f).coerceIn(0.64f, 0.86f),
        c = (base.c * 0.95f).coerceIn(0.09f, 0.20f),
        h = base.h + 26f * rad,
      ).toColor()
      val behind = Oklch(
        l = base.l.coerceIn(0.48f, 0.70f),
        c = (base.c * 1.05f).coerceIn(0.11f, 0.24f),
        h = base.h - 24f * rad,
      ).toColor()
      return Custom(colors = listOf(core, mid, trail), ahead = ahead, behind = behind)
    }
  }
}

/** Fase corrente del ciclo di vita di [FluidSweepController]. */
enum class FluidSweepPhase {
  /** A riposo: costo zero. */
  Idle,

  /** Leggero raccoglimento/lean radiale della pagina verso il tasto premuto o l'origine. */
  Anticipating,

  /** Attesa elastica mentre un lavoro breve termina (`holdUntil`). */
  Holding,

  /** L'onda diffusa di rifrazione e luce attraversa lo schermo (`progress` 0 → 1). */
  Sweeping,

  /** Rilascio finale e ritorno a riposo. */
  Settling,
}

/** Costanti e durate di serie di [FluidSweepHost]. */
object FluidSweepDefaults {
  /** Durata della corsa dell'onda (ms): ampia, vellutata e cinematografica ma scattante. */
  const val DurationMs: Int = 820

  /** Breve anticipazione dell'impulso sul tasto e del lean radiale prima della partenza dell'onda (ms). */
  const val AnticipateMs: Int = 110

  /** Durata della dissolvenza statica con «Riduci movimento» attivo (ms). */
  const val ReducedMotionDurationMs: Int = 280

  /** Scala della pagina durante il lean: sempre `1f` (R38 · FY-60 / D2: solo traslazione, mai scala su un antenato del vetro). */
  const val MinLeanScale: Float = 1f

  /** Traslazione massima del lean verso l'origine (dp). */
  const val MaxLeanShiftDp: Float = 9f

  /** Rifrazione ottica di picco della lente liquida ampia sullo shader AGSL (dp). */
  const val RefractionDp: Float = 18f

  /** Ampiezza della dispersione cromatica prismatica calibrata sullo shader AGSL (dp). */
  const val DispersionDp: Float = 2.5f
}

/**
 * Trasformazione geometrica della pagina durante [FluidSweepHost] (pura, provabile sul JVM).
 */
@Immutable
internal data class FluidSweepPageTransform(
  val scale: Float,
  val translationX: Float,
  val translationY: Float,
  val pivotFractionX: Float,
  val pivotFractionY: Float,
) {
  companion object {
    val Identity = FluidSweepPageTransform(
      scale = 1f,
      translationX = 0f,
      translationY = 0f,
      pivotFractionX = 0.5f,
      pivotFractionY = 0.5f,
    )
  }
}

/**
 * Matematica pura di [FluidSweepHost]: curva di avanzamento, geometria SDF del tasto premuto e dei bordi,
 * impulso del tasto, lean radiale organico della pagina e inviluppo d'intensità.
 *
 * Condivisa tra lo shader AGSL, il renderer Canvas diffuso di ripiego e i test JVM.
 */
internal object FluidSweepMath {

  /** Curva di avanzamento: slancio fluido dal tasto premuto che rallenta dolcemente ai margini dello schermo. */
  fun travelEase(rawProgress: Float): Float {
    val t = rawProgress.coerceIn(0f, 1f)
    val sIn = t * t * (3f - 2f * t)
    val cOut = 1f - (1f - t) * (1f - t) * (1f - t)
    return (0.32f * sIn + 0.68f * cOut).coerceIn(0f, 1f)
  }

  /** Inviluppo master d'intensità dell'onda (`0..1`): entra senza scatti e svanisce dolcemente al termine. */
  fun waveEnvelope(rawProgress: Float): Float {
    val t = rawProgress.coerceIn(0f, 1f)
    val fadeIn = smoothstep(0f, 0.07f, t)
    val fadeOut = 1f - smoothstep(0.72f, 1f, t)
    return (fadeIn * fadeOut).coerceIn(0f, 1f)
  }

  /**
   * Impulso luminoso morbido + micro-affondo localizzato sul tasto premuto (`0..1`):
   * sale rapidamente al tocco durante [FluidSweepPhase.Anticipating], resta vivo durante [FluidSweepPhase.Holding]
   * e si dissolve organicamente mentre la grande onda si stacca dal tasto nei primi 35% di [FluidSweepPhase.Sweeping].
   */
  fun buttonPulse(
    phase: FluidSweepPhase,
    progress: Float,
    anticipation: Float,
  ): Float = when (phase) {
    FluidSweepPhase.Idle, FluidSweepPhase.Settling -> 0f
    FluidSweepPhase.Anticipating -> smoothstep(0f, 1f, anticipation.coerceIn(0f, 1f))
    FluidSweepPhase.Holding -> 1f
    FluidSweepPhase.Sweeping -> (1f - smoothstep(0.03f, 0.36f, progress.coerceIn(0f, 1f))).coerceIn(0f, 1f)
  }

  /** Micro-affondo elastico del tasto sorgente (`1f` a riposo, `~0.968f` al tocco, ritorno pulito al lancio). */
  fun buttonMicroDipScale(
    phase: FluidSweepPhase,
    progress: Float,
    anticipation: Float,
    reducedMotion: Boolean,
  ): Float {
    if (reducedMotion || phase == FluidSweepPhase.Idle || phase == FluidSweepPhase.Settling) return 1f
    return when (phase) {
      FluidSweepPhase.Anticipating -> 1f - 0.032f * easeOutQuad(anticipation)
      FluidSweepPhase.Holding -> 0.968f
      FluidSweepPhase.Sweeping -> {
        val p = progress.coerceIn(0f, 1f)
        val springBack = exp(-8.5f * p) * cos(7.2f * p)
        val cut = 1f - smoothstep(0.45f, 0.72f, p)
        (1f - 0.032f * springBack * cut).coerceIn(0.965f, 1.012f)
      }
      else -> 1f
    }
  }

  /** Risoluzione del codice `originKind` per lo shader AGSL tenendo conto di LTR/RTL. */
  fun originKind(origin: FluidSweepOrigin, isRtl: Boolean): Int = when (origin) {
    FluidSweepOrigin.Top -> 0
    FluidSweepOrigin.Bottom -> 1
    FluidSweepOrigin.Start -> if (isRtl) 3 else 2
    FluidSweepOrigin.End -> if (isRtl) 2 else 3
    is FluidSweepOrigin.Center -> 4
    is FluidSweepOrigin.FromButton -> 5
  }

  /** Centro normalizzato `0..1` dell'origine (per pivot del lean, impulsi e shader). */
  fun originCenter(origin: FluidSweepOrigin, isRtl: Boolean = false): Offset = when (origin) {
    FluidSweepOrigin.Top -> Offset(0.5f, 0f)
    FluidSweepOrigin.Bottom -> Offset(0.5f, 1f)
    FluidSweepOrigin.Start -> Offset(if (isRtl) 1f else 0f, 0.5f)
    FluidSweepOrigin.End -> Offset(if (isRtl) 0f else 1f, 0.5f)
    is FluidSweepOrigin.Center -> Offset(
      origin.normalizedOffset.x.coerceIn(0f, 1f),
      origin.normalizedOffset.y.coerceIn(0f, 1f),
    )
    is FluidSweepOrigin.FromButton -> Offset(
      origin.normalizedBounds.center.x.coerceIn(0f, 1f),
      origin.normalizedBounds.center.y.coerceIn(0f, 1f),
    )
  }

  /** Rettangolo normalizzato `0..1` del tasto premuto (o piccolo riquadro centrato per [FluidSweepOrigin.Center]). */
  fun originRect(origin: FluidSweepOrigin): Rect = when (origin) {
    is FluidSweepOrigin.FromButton -> origin.normalizedBounds
    is FluidSweepOrigin.Center -> {
      val cx = origin.normalizedOffset.x.coerceIn(0f, 1f)
      val cy = origin.normalizedOffset.y.coerceIn(0f, 1f)
      Rect(
        left = (cx - 0.06f).coerceIn(0f, 1f),
        top = (cy - 0.03f).coerceIn(0f, 1f),
        right = (cx + 0.06f).coerceIn(0f, 1f),
        bottom = (cy + 0.03f).coerceIn(0f, 1f),
      )
    }
    else -> FluidSweepOrigin.DefaultBottomButton.normalizedBounds
  }

  /**
   * Distanza firmata `s` dal fronte dell'onda in un punto normalizzato `(normX, normY) in [0, 1]`.
   *  - `s > 0`: davanti al picco della campana;
   *  - `s == 0`: esattamente sul picco morbido dell'onda;
   *  - `s < 0`: nella scia atmosferica dietro il fronte.
   */
  fun signedFrontDistance(
    origin: FluidSweepOrigin,
    normX: Float,
    normY: Float,
    progress: Float,
    widthPx: Float = 1000f,
    heightPx: Float = 2000f,
    isRtl: Boolean = false,
  ): Float {
    val p = progress.coerceIn(0f, 1f)
    val x = normX.coerceIn(0f, 1f)
    val y = normY.coerceIn(0f, 1f)
    return when (originKind(origin, isRtl)) {
      0 -> {
        val perp = x * 2f - 1f
        val arch = 0.135f * (1f - perp * perp)
        val frontPos = lerpFloat(-0.22f, 1.32f, p)
        (y - arch) - frontPos
      }
      1 -> {
        val perp = x * 2f - 1f
        val arch = 0.135f * (1f - perp * perp)
        val frontPos = lerpFloat(-0.22f, 1.32f, p)
        ((1f - y) - arch) - frontPos
      }
      2 -> {
        val perp = y * 2f - 1f
        val arch = 0.135f * (1f - perp * perp)
        val frontPos = lerpFloat(-0.22f, 1.32f, p)
        (x - arch) - frontPos
      }
      3 -> {
        val perp = y * 2f - 1f
        val arch = 0.135f * (1f - perp * perp)
        val frontPos = lerpFloat(-0.22f, 1.32f, p)
        ((1f - x) - arch) - frontPos
      }
      4 -> {
        val center = (origin as? FluidSweepOrigin.Center)?.normalizedOffset ?: Offset(0.5f, 0.5f)
        val w = widthPx.coerceAtLeast(1f)
        val h = heightPx.coerceAtLeast(1f)
        val ox = center.x.coerceIn(0f, 1f) * w
        val oy = center.y.coerceIn(0f, 1f) * h
        val dist = hypot(x * w - ox, y * h - oy)
        val maxDist = hypot(max(ox, w - ox), max(oy, h - oy)).coerceAtLeast(1f)
        val frontPos = lerpFloat(-0.08f, 1.28f, p)
        (dist / maxDist) - frontPos
      }
      else -> {
        val btn = (origin as? FluidSweepOrigin.FromButton) ?: FluidSweepOrigin.DefaultBottomButton
        val w = widthPx.coerceAtLeast(1f)
        val h = heightPx.coerceAtLeast(1f)
        val rMinX = btn.normalizedBounds.left.coerceIn(0f, 1f) * w
        val rMinY = btn.normalizedBounds.top.coerceIn(0f, 1f) * h
        val rMaxX = btn.normalizedBounds.right.coerceIn(0f, 1f) * w
        val rMaxY = btn.normalizedBounds.bottom.coerceIn(0f, 1f) * h
        val cx = 0.5f * (rMinX + rMaxX)
        val cy = 0.5f * (rMinY + rMaxY)
        val halfX = max(0.5f * (rMaxX - rMinX), 2f)
        val halfY = max(0.5f * (rMaxY - rMinY), 2f)
        val shortSide = min(halfX, halfY)
        val relax = smoothstep(0.04f, 0.50f, p)
        val waveHalfX = lerpFloat(halfX, shortSide * 1.12f, relax * 0.78f)
        val waveHalfY = lerpFloat(halfY, shortSide * 1.12f, relax * 0.78f)
        val corner = min(btn.cornerRadiusNormalized.coerceIn(0f, 0.5f) * 2f * shortSide, min(waveHalfX, waveHalfY))
        val dx = abs(x * w - cx) - max(waveHalfX - corner, 0f)
        val dy = abs(y * h - cy) - max(waveHalfY - corner, 0f)
        val waveSd = hypot(max(dx, 0f), max(dy, 0f)) + min(max(dx, dy), 0f) - corner
        val maxDist = (hypot(max(cx, w - cx), max(cy, h - cy)) - shortSide).coerceAtLeast(1f)
        val frontPos = lerpFloat(-0.06f, 1.28f, p)
        (max(waveSd, 0f) / maxDist) - frontPos
      }
    }
  }

  /**
   * Calcola lo spostamento del lean opzionale della pagina verso il tasto premuto (o il bordo d'origine) durante
   * anticipazione/hold, poi rilascio elastico morbido al passaggio dell'onda.
   *
   * Regola del vetro (R38 · FY-60 / D2, `regole.md`): applica **solo traslazione** (fino a [maxShiftPx]) e **zero
   * scala** (`scale = 1f`), così nessun nodo di vetro nel sottoalbero viene mai scalato da un antenato.
   *
   * Con [reducedMotion] o in [FluidSweepPhase.Idle] restituisce sempre [FluidSweepPageTransform.Identity].
   */
  fun pageTransform(
    origin: FluidSweepOrigin,
    phase: FluidSweepPhase,
    progress: Float,
    anticipation: Float,
    maxShiftPx: Float,
    isRtl: Boolean,
    reducedMotion: Boolean,
  ): FluidSweepPageTransform {
    if (reducedMotion || phase == FluidSweepPhase.Idle) return FluidSweepPageTransform.Identity

    val p = progress.coerceIn(0f, 1f)
    val ant = anticipation.coerceIn(0f, 1f)

    val leanStrength = when (phase) {
      FluidSweepPhase.Idle -> 0f
      FluidSweepPhase.Anticipating -> easeOutQuad(ant)
      FluidSweepPhase.Holding -> 1f
      FluidSweepPhase.Sweeping -> {
        val release = exp(-5.2f * p) * cos(4.6f * p)
        val launchKick = sin(min(p / 0.24f, 1f) * PI.toFloat()) * 0.22f
        val tailCut = 1f - smoothstep(0.74f, 0.96f, p)
        ((release * 0.86f + launchKick) * tailCut).coerceIn(-0.14f, 1.10f)
      }
      FluidSweepPhase.Settling -> 0f
    }

    var dirX = 0f
    var dirY = 0f
    var pivotX = 0.5f
    var pivotY = 0.5f
    when (originKind(origin, isRtl)) {
      0 -> {
        dirY = -1f
        pivotY = 0.22f
      }
      1 -> {
        dirY = 1f
        pivotY = 0.78f
      }
      2 -> {
        dirX = -1f
        pivotX = 0.22f
      }
      3 -> {
        dirX = 1f
        pivotX = 0.78f
      }
      else -> {
        val c = originCenter(origin, isRtl)
        pivotX = c.x.coerceIn(0.10f, 0.90f)
        pivotY = c.y.coerceIn(0.10f, 0.92f)
        dirX = (pivotX - 0.5f) * 0.78f
        dirY = (pivotY - 0.5f) * 0.78f
      }
    }

    val shift = maxShiftPx.coerceAtLeast(0f) * leanStrength
    return FluidSweepPageTransform(
      scale = 1f,
      translationX = dirX * shift,
      translationY = dirY * shift,
      pivotFractionX = pivotX,
      pivotFractionY = pivotY,
    )
  }

  /** Curva di luminosità statica per «Riduci movimento»: sale morbida e si spegne pulita. */
  fun reducedMotionGlow(rawProgress: Float): Float {
    val t = rawProgress.coerceIn(0f, 1f)
    return sin(t * PI.toFloat()).coerceIn(0f, 1f)
  }

  fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }

  private fun easeOutQuad(t: Float): Float {
    val u = t.coerceIn(0f, 1f)
    return 1f - (1f - u) * (1f - u)
  }

  internal fun lerpFloat(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * Controllore corrente fornito dal [FluidSweepHost] più vicino, così [Modifier.fluidSweepOrigin] e
 * [FluidFullScreenConfirmation] possono agganciarsi al tasto premuto senza passare parametri extra.
 */
val LocalFluidSweepController = compositionLocalOf<FluidSweepController?> { null }

private data class RegisteredSweepButton(
  val boundsInRoot: Rect,
  val cornerRadiusNormalized: Float,
)

/**
 * Controllore di [FluidSweepHost]: lancia un'onda ([trigger], [triggerFromButton], [sweep], [sweepFromButton]),
 * registra la geometria dei tasti tramite [Modifier.fluidSweepOrigin] e ne espone lo stato reattivo
 * (`isRunning`, `progress`, `phase`, `activeOrigin`, `activePalette`, `intensity`).
 */
@Stable
class FluidSweepController internal constructor(
  private val scope: CoroutineScope? = null,
) {
  /** Vero finché l'onda è in anticipazione, attesa, corsa o rilascio. */
  var isRunning: Boolean by mutableStateOf(false)
    private set

  /** Avanzamento normalizzato `0f..1f` della corsa dell'onda (curva già applicata). */
  var progress: Float by mutableFloatStateOf(0f)
    private set

  /** Fase corrente del ciclo di vita. */
  var phase: FluidSweepPhase by mutableStateOf(FluidSweepPhase.Idle)
    private set

  /** Origine dell'onda attiva o dell'ultima lanciata. */
  var origin: FluidSweepOrigin by mutableStateOf(FluidSweepOrigin.DefaultBottomButton)
    private set

  /** Alias leggibile dell'origine attiva (compatibile con la documentazione pubblica). */
  val activeOrigin: FluidSweepOrigin get() = origin

  /** Palette dell'onda attiva o dell'ultima lanciata. */
  var palette: FluidSweepPalette by mutableStateOf(FluidSweepPalette.Iris)
    private set

  /** Alias leggibile della palette attiva. */
  val activePalette: FluidSweepPalette get() = palette

  /** Intensità dell'inviluppo master corrente (`0f..1f`). */
  val intensity: Float get() = masterIntensity

  /** Ultima origine [FluidSweepOrigin.FromButton] catturata da un tasto con [Modifier.fluidSweepOrigin]. */
  var lastButtonOrigin: FluidSweepOrigin.FromButton? by mutableStateOf(null)
    private set

  /** Chiave del tasto sorgente attivo per sincronizzare il micro-affondo sul pulsante premuto. */
  internal var activeButtonKey: Any? by mutableStateOf(null)
    private set

  /** Progresso dell'anticipazione (`0f..1f`), letto nel layer per il lean e l'impulso del tasto. */
  internal var anticipation: Float by mutableFloatStateOf(0f)
    private set

  /** Inviluppo master (`0f..1f`), letto nel layer/canvas senza ricomporre. */
  internal var masterIntensity: Float by mutableFloatStateOf(0f)
    private set

  /** Vero se l'ultima corsa ha usato il percorso ridotto. */
  internal var activeReducedMotion: Boolean by mutableStateOf(false)
    private set

  /** Policy corrente aggiornata da [FluidSweepHost] (o dai test). */
  internal var motionPolicy: FluidMotionPolicy = FluidMotionPolicy.Default

  internal var hostBoundsInRoot: Rect = Rect.Zero
    private set

  private val registeredButtons = LinkedHashMap<Any, RegisteredSweepButton>()
  private var lastPressedKey: Any? = null
  private var activeJob: Job? = null
  private var runToken: Long = 0L

  internal fun updateHostBounds(bounds: Rect) {
    hostBoundsInRoot = bounds
    val key = lastPressedKey
    if (key != null) {
      val btn = registeredButtons[key]
      if (btn != null && bounds.width > 1f && bounds.height > 1f) {
        lastButtonOrigin = FluidSweepOrigin.fromButtonInRoot(btn.boundsInRoot, bounds, btn.cornerRadiusNormalized)
      }
    }
  }

  /** Registra la geometria di un tasto sorgente (chiamata automaticamente da [Modifier.fluidSweepOrigin]). */
  fun registerButtonOrigin(
    key: Any,
    boundsInRoot: Rect,
    cornerRadiusNormalized: Float = 0.5f,
  ) {
    registeredButtons[key] = RegisteredSweepButton(boundsInRoot, cornerRadiusNormalized.coerceIn(0f, 0.5f))
    if ((lastPressedKey == key || lastPressedKey == null) && hostBoundsInRoot.width > 1f && hostBoundsInRoot.height > 1f) {
      lastButtonOrigin = FluidSweepOrigin.fromButtonInRoot(boundsInRoot, hostBoundsInRoot, cornerRadiusNormalized)
    }
  }

  /** Rimuove la registrazione di un tasto quando esce dalla composizione. */
  fun unregisterButtonOrigin(key: Any) {
    registeredButtons.remove(key)
    if (lastPressedKey == key) {
      lastPressedKey = null
    }
  }

  /** Segna [key] come il tasto appena premuto dall'utente (chiamata dal modificatore [Modifier.fluidSweepOrigin]). */
  fun markButtonPressed(key: Any) {
    lastPressedKey = key
    val btn = registeredButtons[key]
    if (btn != null && hostBoundsInRoot.width > 1f && hostBoundsInRoot.height > 1f) {
      lastButtonOrigin = FluidSweepOrigin.fromButtonInRoot(btn.boundsInRoot, hostBoundsInRoot, btn.cornerRadiusNormalized)
    }
  }

  /**
   * Risolve l'origine [FluidSweepOrigin.FromButton] migliore disponibile per [key] (o per l'ultimo tasto premuto),
   * ripiegando su [FluidSweepOrigin.DefaultBottomButton] se non ci sono ancora limiti misurati.
   */
  fun resolveButtonOrigin(key: Any? = null): FluidSweepOrigin.FromButton {
    val host = hostBoundsInRoot
    val explicit = if (key != null) registeredButtons[key] else null
    if (explicit != null && host.width > 1f && host.height > 1f) {
      return FluidSweepOrigin.fromButtonInRoot(explicit.boundsInRoot, host, explicit.cornerRadiusNormalized)
    }
    val pressed = lastPressedKey?.let { registeredButtons[it] }
    if (pressed != null && host.width > 1f && host.height > 1f) {
      return FluidSweepOrigin.fromButtonInRoot(pressed.boundsInRoot, host, pressed.cornerRadiusNormalized)
    }
    lastButtonOrigin?.let { return it }
    val first = registeredButtons.values.firstOrNull()
    if (first != null && host.width > 1f && host.height > 1f) {
      return FluidSweepOrigin.fromButtonInRoot(first.boundsInRoot, host, first.cornerRadiusNormalized)
    }
    return FluidSweepOrigin.DefaultBottomButton
  }

  /**
   * Avvia un'onda in modo asincrono ("fire-and-forget"). Se un'onda è già in corso la sostituisce in modo pulito.
   */
  fun trigger(
    origin: FluidSweepOrigin = FluidSweepOrigin.Top,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    val hostScope = scope
      ?: error("FluidSweepController.trigger richiede rememberFluidSweepController() o sweep(...) in una coroutine.")
    activeJob?.cancel()
    activeJob = hostScope.launch {
      sweep(
        origin = origin,
        palette = palette,
        durationMs = durationMs,
        anticipateMs = anticipateMs,
        holdUntil = null,
        onMidpoint = onMidpoint,
        onFinished = onFinished,
      )
    }
  }

  /**
   * Avvia un'onda facendola nascere fisicamente dal tasto marcato con [Modifier.fluidSweepOrigin] (l'ultimo premuto
   * o quello identificato da [key]).
   */
  fun triggerFromButton(
    key: Any? = null,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    activeButtonKey = key ?: lastPressedKey
    trigger(
      origin = resolveButtonOrigin(key),
      palette = palette,
      durationMs = durationMs,
      anticipateMs = anticipateMs,
      onMidpoint = onMidpoint,
      onFinished = onFinished,
    )
  }

  /**
   * Avvia un'onda facendola nascere dal rettangolo [boundsInRoot] (es. `layoutCoordinates.boundsInRoot()`) del tasto
   * premuto rispetto al contenitore [FluidSweepHost].
   */
  fun triggerFromButton(
    boundsInRoot: Rect,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    cornerRadiusNormalized: Float = 0.5f,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    val resolvedOrigin = FluidSweepOrigin.fromButtonInRoot(boundsInRoot, hostBoundsInRoot, cornerRadiusNormalized)
    lastButtonOrigin = resolvedOrigin
    activeButtonKey = null
    trigger(
      origin = resolvedOrigin,
      palette = palette,
      durationMs = durationMs,
      anticipateMs = anticipateMs,
      onMidpoint = onMidpoint,
      onFinished = onFinished,
    )
  }

  /**
   * Avvia un'onda facendola nascere da [boundsInHost] dentro un contenitore di taglia [containerSize].
   */
  fun triggerFromButton(
    boundsInHost: Rect,
    containerSize: Size,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    cornerRadiusNormalized: Float = 0.5f,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    val resolvedOrigin = FluidSweepOrigin.fromButton(boundsInHost, containerSize, cornerRadiusNormalized)
    lastButtonOrigin = resolvedOrigin
    activeButtonKey = null
    trigger(
      origin = resolvedOrigin,
      palette = palette,
      durationMs = durationMs,
      anticipateMs = anticipateMs,
      onMidpoint = onMidpoint,
      onFinished = onFinished,
    )
  }

  /**
   * Versione sospensiva di [triggerFromButton], con supporto opzionale a [holdUntil] mentre un'operazione termina.
   */
  suspend fun sweepFromButton(
    key: Any? = null,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    holdUntil: (suspend () -> Unit)? = null,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    activeButtonKey = key ?: lastPressedKey
    sweep(
      origin = resolveButtonOrigin(key),
      palette = palette,
      durationMs = durationMs,
      anticipateMs = anticipateMs,
      holdUntil = holdUntil,
      onMidpoint = onMidpoint,
      onFinished = onFinished,
    )
  }

  /**
   * Esegue l'intera coreografia dell'onda in sospensione:
   *  1. breve anticipazione dell'impulso sul tasto e lean radiale (`anticipateMs`);
   *  2. eventuale attesa [holdUntil] mentre un lavoro breve termina ([FluidSweepPhase.Holding]);
   *  3. rilascio dell'onda rifrattiva diffusa ([FluidSweepPhase.Sweeping], chiama [onMidpoint] al 50%);
   *  4. chiusura pulita e chiamata a [onFinished].
   *
   * Con «Riduci movimento» attivo salta lean e distorsione, esegue una breve dissolvenza luminosa statica e
   * rispetta comunque [holdUntil], [onMidpoint] e [onFinished].
   */
  suspend fun sweep(
    origin: FluidSweepOrigin = FluidSweepOrigin.Top,
    palette: FluidSweepPalette = FluidSweepPalette.Iris,
    durationMs: Int = FluidSweepDefaults.DurationMs,
    anticipateMs: Int = FluidSweepDefaults.AnticipateMs,
    holdUntil: (suspend () -> Unit)? = null,
    onMidpoint: () -> Unit = {},
    onFinished: () -> Unit = {},
  ) {
    val token = ++runToken
    val policy = motionPolicy
    val reduced = policy.reducedMotion
    val scale = if (reduced) 0f else policy.durationScale.coerceAtLeast(0.05f)

    this.origin = origin
    if (origin is FluidSweepOrigin.FromButton) {
      this.lastButtonOrigin = origin
    }
    this.palette = palette
    this.activeReducedMotion = reduced
    this.isRunning = true
    this.progress = 0f
    this.anticipation = 0f
    this.masterIntensity = 0f

    var midpointFired = false
    try {
      if (reduced) {
        if (holdUntil != null) {
          phase = FluidSweepPhase.Holding
          masterIntensity = 0.28f
          holdUntil()
          if (token != runToken) return
        }
        phase = FluidSweepPhase.Sweeping
        val totalMs = FluidSweepDefaults.ReducedMotionDurationMs.coerceAtLeast(1)
        runClockedLoop(totalMs) { raw ->
          if (token != runToken) return@runClockedLoop
          progress = raw
          masterIntensity = FluidSweepMath.reducedMotionGlow(raw)
          if (!midpointFired && raw >= 0.5f) {
            midpointFired = true
            onMidpoint()
          }
        }
        if (token != runToken) return
        if (!midpointFired) {
          midpointFired = true
          onMidpoint()
        }
        phase = FluidSweepPhase.Settling
        resetIdle(token)
        onFinished()
        return
      }

      val scaledAnticipate = (anticipateMs * scale).toInt().coerceAtLeast(0)
      if (scaledAnticipate > 0) {
        phase = FluidSweepPhase.Anticipating
        runClockedLoop(scaledAnticipate) { raw ->
          if (token != runToken) return@runClockedLoop
          anticipation = raw
          masterIntensity = raw * 0.42f
        }
        if (token != runToken) return
        anticipation = 1f
      }

      if (holdUntil != null) {
        phase = FluidSweepPhase.Holding
        anticipation = 1f
        masterIntensity = 0.48f
        holdUntil()
        if (token != runToken) return
      }

      phase = FluidSweepPhase.Sweeping
      val scaledDuration = (durationMs.coerceAtLeast(16) * scale).toInt().coerceAtLeast(16)
      runClockedLoop(scaledDuration) { raw ->
        if (token != runToken) return@runClockedLoop
        val eased = FluidSweepMath.travelEase(raw)
        progress = eased
        anticipation = (1f - FluidSweepMath.smoothstep(0f, 0.35f, raw)).coerceIn(0f, 1f)
        masterIntensity = FluidSweepMath.waveEnvelope(raw)
        if (!midpointFired && eased >= 0.5f) {
          midpointFired = true
          onMidpoint()
        }
      }
      if (token != runToken) return
      if (!midpointFired) {
        midpointFired = true
        onMidpoint()
      }
      phase = FluidSweepPhase.Settling
      resetIdle(token)
      onFinished()
    } catch (c: CancellationException) {
      resetIdle(token)
      throw c
    }
  }

  /** Interrompe immediatamente l'onda in corso e riporta il controllore a [FluidSweepPhase.Idle]. */
  fun cancel() {
    runToken++
    val job = activeJob
    activeJob = null
    job?.cancel()
    isRunning = false
    phase = FluidSweepPhase.Idle
    progress = 0f
    anticipation = 0f
    masterIntensity = 0f
    activeButtonKey = null
  }

  /** Imposta uno stato deterministico per test e catture di fotogrammi mirati. */
  internal fun snapForTesting(
    phase: FluidSweepPhase,
    progress: Float,
    origin: FluidSweepOrigin = this.origin,
    palette: FluidSweepPalette = this.palette,
    anticipation: Float = 0f,
    reducedMotion: Boolean = false,
  ) {
    this.origin = origin
    if (origin is FluidSweepOrigin.FromButton) {
      this.lastButtonOrigin = origin
    }
    this.palette = palette
    this.activeReducedMotion = reducedMotion
    this.phase = phase
    this.isRunning = phase != FluidSweepPhase.Idle
    this.progress = progress.coerceIn(0f, 1f)
    this.anticipation = anticipation.coerceIn(0f, 1f)
    this.masterIntensity = when {
      phase == FluidSweepPhase.Idle -> 0f
      reducedMotion -> FluidSweepMath.reducedMotionGlow(progress)
      phase == FluidSweepPhase.Anticipating -> anticipation * 0.42f
      phase == FluidSweepPhase.Holding -> 0.48f
      else -> FluidSweepMath.waveEnvelope(progress)
    }
  }

  private fun resetIdle(token: Long) {
    if (token != runToken) return
    isRunning = false
    phase = FluidSweepPhase.Idle
    progress = 0f
    anticipation = 0f
    masterIntensity = 0f
    activeButtonKey = null
  }

  private suspend fun runClockedLoop(durationMs: Int, onStep: (rawProgress: Float) -> Unit) {
    val hasFrameClock = coroutineContext[MonotonicFrameClock] != null
    if (hasFrameClock) {
      val durationNanos = durationMs.toLong() * 1_000_000L
      val startNanos = withFrameNanos { it }
      onStep(0f)
      while (true) {
        val now = withFrameNanos { it }
        val raw = ((now - startNanos).toFloat() / durationNanos.toFloat()).coerceIn(0f, 1f)
        onStep(raw)
        if (raw >= 1f) break
      }
    } else {
      val stepMs = 16L
      var elapsed = 0L
      onStep(0f)
      while (elapsed < durationMs) {
        val wait = min(stepMs, durationMs - elapsed)
        delay(wait)
        elapsed += wait
        onStep((elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f))
      }
    }
  }
}

/** Ricorda un [FluidSweepController] legato allo scope della composizione corrente. */
@Composable
fun rememberFluidSweepController(): FluidSweepController {
  val scope = rememberCoroutineScope()
  val policy = LocalFluidMotionPolicy.current
  val controller = remember(scope) { FluidSweepController(scope) }
  controller.motionPolicy = policy
  return controller
}

/**
 * Collega in **una sola riga** un tasto all'onda di [FluidSweepHost] (e a [FluidFullScreenConfirmation]):
 * misura automaticamente la sagoma del tasto, rileva il tocco senza consumare l'evento e applica un leggero
 * micro-affondo elastico sincronizzato quando l'onda parte da questo tasto.
 *
 * Se [controller] è `null`, usa automaticamente [LocalFluidSweepController] fornito dal [FluidSweepHost] genitore.
 */
fun Modifier.fluidSweepOrigin(
  controller: FluidSweepController? = null,
  key: Any? = null,
  cornerRadiusNormalized: Float = 0.5f,
): Modifier = composed {
  val target = controller ?: LocalFluidSweepController.current ?: return@composed this
  val stableKey = remember(key) { key ?: Any() }
  val policy = LocalFluidMotionPolicy.current

  DisposableEffect(target, stableKey) {
    onDispose { target.unregisterButtonOrigin(stableKey) }
  }

  this
    .onGloballyPositioned { coords ->
      if (coords.isAttached) {
        target.registerButtonOrigin(stableKey, coords.boundsInRoot(), cornerRadiusNormalized)
      }
    }
    .pointerInput(target, stableKey) {
      awaitPointerEventScope {
        while (true) {
          val event = awaitPointerEvent(PointerEventPass.Initial)
          if (event.changes.any { it.changedToDownIgnoreConsumed() }) {
            target.markButtonPressed(stableKey)
          }
        }
      }
    }
    .graphicsLayer {
      if (target.activeButtonKey == stableKey && target.phase != FluidSweepPhase.Idle) {
        val s = FluidSweepMath.buttonMicroDipScale(
          phase = target.phase,
          progress = target.progress,
          anticipation = target.anticipation,
          reducedMotion = target.activeReducedMotion || policy.reducedMotion,
        )
        scaleX = s
        scaleY = s
      } else {
        scaleX = 1f
        scaleY = 1f
      }
    }
}

/**
 * Avvolge una schermata o un contenitore per animare l'onda rifrattiva e atmosferica di [controller].
 *
 *  - Fornisce [LocalFluidSweepController] al sottoalbero così qualsiasi tasto con [Modifier.fluidSweepOrigin]
 *    e qualsiasi [FluidFullScreenConfirmation] nascano automaticamente dal punto esatto premuto dall'utente;
 *  - **Inclinazione della pagina ([enablePageLean], R38 · FY-60 / D2):** spenta di serie (`enablePageLean = false`).
 *    Se l'app la attiva esplicitamente (`enablePageLean = true`), applica **solo lo spostamento** (traslazione fino a
 *    [FluidSweepDefaults.MaxLeanShiftDp]) e **zero scala** (`scaleX = 1f, scaleY = 1f`), così nessun nodo di vetro nel
 *    sottoalbero viene mai scalato da un antenato;
 *  - Su **Android 13+ (API 33+)** con GPU e shader accettato dalla sonda (`FluidSweepShaderBridge.isUsable`)
 *    applica direttamente lo shader AGSL `FluidSweepWaveShaderString` come singolo `RenderEffect` sul contenuto:
 *    impulso sulla capsula del tasto premuto, rifrazione ottica ampia e vellutata (~35% diagonale), dispersione
 *    prismatica morbida a 5 campioni e lavaggio cromatico atmosferico senza nessuna linea rigida;
 *  - Su **API < 33** (e su renderer software / Robolectric) disegna un'onda atmosferica Canvas diffusa (senza
 *    filetti rigidi), coerente col profilo largo dello shader AGSL;
 *  - Con **«Riduci movimento»** attivo: nessun lean e nessuna distorsione, solo un breve bagliore statico pulito;
 *  - A riposo (`FluidSweepPhase.Idle`): costo nullo.
 */
@Composable
fun FluidSweepHost(
  controller: FluidSweepController,
  modifier: Modifier = Modifier,
  enablePageLean: Boolean = false,
  refractionDp: Dp = FluidSweepDefaults.RefractionDp.dp,
  dispersionDp: Dp = FluidSweepDefaults.DispersionDp.dp,
  hostBackground: Color = MaterialTheme.colorScheme.background,
  content: @Composable BoxScope.() -> Unit,
) {
  val policy = LocalFluidMotionPolicy.current
  controller.motionPolicy = policy

  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val view = LocalView.current

  LaunchedEffect(view) {
    FluidSweepShaderBridge.requestWarmUp(view)
  }

  val canUseAgslRenderEffect = remember(view) {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      Build.FINGERPRINT != "robolectric" &&
      view.isHardwareAccelerated &&
      FluidSweepShaderBridge.isUsable()
  }

  CompositionLocalProvider(LocalFluidSweepController provides controller) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .onGloballyPositioned { coords ->
          if (coords.isAttached) {
            controller.updateHostBounds(coords.boundsInRoot())
          }
        }
        .drawBehind {
          if (controller.phase != FluidSweepPhase.Idle) {
            drawRect(hostBackground)
          }
        },
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer {
            val phase = controller.phase
            if (phase == FluidSweepPhase.Idle) {
              scaleX = 1f
              scaleY = 1f
              translationX = 0f
              translationY = 0f
              renderEffect = null
              return@graphicsLayer
            }
            val reduced = controller.activeReducedMotion || policy.reducedMotion
            // Regola del vetro (R38 · FY-60 / D2): mai scalare un antenato di nodi di vetro.
            scaleX = 1f
            scaleY = 1f
            if (enablePageLean) {
              val transform = FluidSweepMath.pageTransform(
                origin = controller.origin,
                phase = phase,
                progress = controller.progress,
                anticipation = controller.anticipation,
                maxShiftPx = FluidSweepDefaults.MaxLeanShiftDp.dp.toPx(),
                isRtl = isRtl,
                reducedMotion = reduced,
              )
              transformOrigin = TransformOrigin(transform.pivotFractionX, transform.pivotFractionY)
              translationX = transform.translationX
              translationY = transform.translationY
            } else {
              translationX = 0f
              translationY = 0f
            }

            val pulse = FluidSweepMath.buttonPulse(phase, controller.progress, controller.anticipation)
            val hasOpticalEnergy = controller.masterIntensity > 0.001f || pulse > 0.001f

            if (
              Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
              canUseAgslRenderEffect &&
              !reduced &&
              hasOpticalEnergy &&
              size.width > 1f &&
              size.height > 1f
            ) {
              val shader = FluidSweepShaderBridge.obtain()
              if (shader != null) {
                val resolved = controller.palette.resolve(isDark)
                val originCenter = FluidSweepMath.originCenter(controller.origin, isRtl)
                val originRect = FluidSweepMath.originRect(controller.origin)
                val originRadius = (controller.origin as? FluidSweepOrigin.FromButton)?.cornerRadiusNormalized ?: 0.5f
                FluidSweepShaderBridge.applyUniforms(
                  shader = shader,
                  widthPx = size.width,
                  heightPx = size.height,
                  progress = if (phase == FluidSweepPhase.Sweeping) controller.progress else 0f,
                  intensity = if (phase == FluidSweepPhase.Sweeping) controller.masterIntensity else 0f,
                  originKind = FluidSweepMath.originKind(controller.origin, isRtl),
                  originCenterX = originCenter.x,
                  originCenterY = originCenter.y,
                  originRectLeft = originRect.left,
                  originRectTop = originRect.top,
                  originRectRight = originRect.right,
                  originRectBottom = originRect.bottom,
                  originRadius = originRadius,
                  buttonPulse = pulse,
                  refractionPx = refractionDp.toPx(),
                  dispersionPx = dispersionDp.toPx(),
                  isDark = isDark,
                  colorCore = resolved.core,
                  colorMid = resolved.mid,
                  colorAhead = resolved.ahead,
                  colorBehind = resolved.behind,
                  colorEdge = resolved.edgeGlow,
                )
                renderEffect = RuntimeShaderEffect(shader, "content")
              } else {
                renderEffect = null
              }
            } else {
              renderEffect = null
            }
          }
          .drawWithContent {
            drawContent()
            val phase = controller.phase
            if (phase == FluidSweepPhase.Idle) return@drawWithContent
            val intensity = controller.masterIntensity
            val pulse = FluidSweepMath.buttonPulse(phase, controller.progress, controller.anticipation)
            if (intensity <= 0.001f && pulse <= 0.001f) return@drawWithContent
            val reduced = controller.activeReducedMotion || policy.reducedMotion
            val resolved = controller.palette.resolve(isDark)
            when {
              reduced -> drawFluidSweepReducedGlow(resolved, intensity, isDark)
              !canUseAgslRenderEffect -> drawFluidSweepDiffuseCanvasWave(
                origin = controller.origin,
                palette = resolved,
                progress = if (phase == FluidSweepPhase.Sweeping) controller.progress else 0f,
                intensity = if (phase == FluidSweepPhase.Sweeping) intensity else 0f,
                buttonPulse = pulse,
                isDark = isDark,
                isRtl = isRtl,
              )
            }
          },
        content = content,
      )
    }
  }
}

// ---------------------------------------------------------------------------------------------------------
// Renderer Canvas atmosferico diffuso di ripiego (API < 33 e Robolectric/CPU) — ZERO linee rigide
// ---------------------------------------------------------------------------------------------------------

/** Bagliore statico pulito per «Riduci movimento»: nessuna onda in moto né distorsione. */
internal fun DrawScope.drawFluidSweepReducedGlow(
  palette: FluidSweepResolvedPalette,
  intensity: Float,
  isDark: Boolean,
) {
  val alpha = (intensity * if (isDark) 0.24f else 0.18f).coerceIn(0f, 0.35f)
  val center = Offset(size.width * 0.5f, size.height * 0.46f)
  val radius = max(size.width, size.height) * 0.80f
  drawRect(
    brush = Brush.radialGradient(
      colorStops = arrayOf(
        0f to palette.mid.copy(alpha = alpha * 0.42f),
        0.58f to palette.ahead.copy(alpha = alpha * 0.22f),
        1f to palette.edgeGlow.copy(alpha = alpha * 0.65f),
      ),
      center = center,
      radius = radius.coerceAtLeast(1f),
    ),
  )
}

/**
 * Onda atmosferica Canvas di ripiego (API < 33 e Robolectric/CPU):
 * fascia gaussiana ampia e vellutata (~35% diagonale) con alone morbido dal tasto premuto e ZERO filetti rigidi.
 */
internal fun DrawScope.drawFluidSweepDiffuseCanvasWave(
  origin: FluidSweepOrigin,
  palette: FluidSweepResolvedPalette,
  progress: Float,
  intensity: Float,
  buttonPulse: Float,
  isDark: Boolean,
  isRtl: Boolean,
) {
  val w = size.width
  val h = size.height
  if (w <= 1f || h <= 1f) return

  val kind = FluidSweepMath.originKind(origin, isRtl)
  val glowBlend = if (isDark) BlendMode.Screen else BlendMode.SrcOver
  val env = intensity.coerceIn(0f, 1f)
  val pulse = buttonPulse.coerceIn(0f, 1f)
  val tailFade = 1f - FluidSweepMath.smoothstep(0.72f, 1f, progress)

  // 1. Impulso luminoso morbido nato direttamente dalla capsula del tasto premuto (per FromButton / Center).
  if (kind >= 4 && pulse > 0.01f) {
    val rect = FluidSweepMath.originRect(origin)
    val btnLeft = rect.left * w
    val btnTop = rect.top * h
    val btnWidth = (rect.width * w).coerceAtLeast(16f)
    val btnHeight = (rect.height * h).coerceAtLeast(16f)
    val center = Offset(btnLeft + btnWidth * 0.5f, btnTop + btnHeight * 0.5f)
    val bloomRadius = max(btnWidth * 0.95f, min(w, h) * 0.46f)
    val bloomAlpha = pulse * if (isDark) 0.58f else 0.36f
    drawCircle(
      brush = Brush.radialGradient(
        colorStops = arrayOf(
          0.0f to palette.core.copy(alpha = bloomAlpha * 0.90f),
          0.32f to palette.ahead.copy(alpha = bloomAlpha * 0.62f),
          0.66f to palette.mid.copy(alpha = bloomAlpha * 0.24f),
          1.0f to Color.Transparent,
        ),
        center = center,
        radius = bloomRadius.coerceAtLeast(1f),
      ),
      radius = bloomRadius,
      center = center,
      blendMode = glowBlend,
    )
    if (origin is FluidSweepOrigin.FromButton) {
      val cr = (min(btnWidth, btnHeight) * origin.cornerRadiusNormalized.coerceIn(0f, 0.5f)).coerceAtLeast(4f)
      drawRoundRect(
        color = palette.core.copy(alpha = pulse * if (isDark) 0.30f else 0.22f),
        topLeft = Offset(btnLeft, btnTop),
        size = Size(btnWidth, btnHeight),
        cornerRadius = CornerRadius(cr, cr),
        blendMode = glowBlend,
      )
    }
  }

  if (env <= 0.005f) return

  if (kind >= 4) {
    // Onda radiale larghissima e vellutata dal tasto / centro (ZERO anelli sottili o tratti a compasso).
    val centerNorm = FluidSweepMath.originCenter(origin, isRtl)
    val originPx = Offset(centerNorm.x * w, centerNorm.y * h)
    val maxR = hypot(max(originPx.x, w - originPx.x), max(originPx.y, h - originPx.y)).coerceAtLeast(1f)
    val frontNorm = FluidSweepMath.lerpFloat(-0.06f, 1.28f, progress)
    val frontR = frontNorm * maxR
    val bandAhead = 0.22f * maxR
    val bandBehind = 0.42f * maxR
    val outerR = (frontR + bandAhead).coerceAtLeast(2f)
    val innerR = (frontR - bandBehind).coerceAtLeast(0f)

    val peakAlpha = (if (isDark) 0.46f else 0.28f) * env
    val stopInner = (innerR / outerR).coerceIn(0f, 0.72f)
    val stopBehind = ((frontR - 0.14f * maxR).coerceAtLeast(innerR) / outerR).coerceIn(stopInner, 0.84f)
    val stopPeak = (frontR.coerceAtLeast(0f) / outerR).coerceIn(stopBehind, 0.90f)
    val stopAhead = ((frontR + 0.09f * maxR).coerceAtLeast(0f) / outerR).coerceIn(stopPeak, 0.96f)

    drawCircle(
      brush = Brush.radialGradient(
        colorStops = arrayOf(
          0.0f to Color.Transparent,
          stopInner to Color.Transparent,
          ((stopInner + stopBehind) * 0.5f) to palette.trail.copy(alpha = peakAlpha * 0.30f * tailFade),
          stopBehind to palette.behind.copy(alpha = peakAlpha * 0.72f * tailFade),
          stopPeak to lerp(palette.mid, palette.core, 0.35f).copy(alpha = peakAlpha * 0.96f),
          stopAhead to palette.ahead.copy(alpha = peakAlpha * 0.58f),
          1.0f to Color.Transparent,
        ),
        center = originPx,
        radius = outerR,
      ),
      radius = outerR,
      center = originPx,
      blendMode = glowBlend,
    )
  } else {
    // Onda atmosferica ampia dai bordi (gradiente morbido ~40% dello schermo, zero linee rigide).
    val vertical = kind == 0 || kind == 1
    val span = if (vertical) h else w
    val sign = if (kind == 0 || kind == 2) 1f else -1f
    val startEdge = if (sign > 0f) 0f else span
    val frontNorm = FluidSweepMath.lerpFloat(-0.22f, 1.32f, progress)
    val frontPx = startEdge + sign * frontNorm * span
    val backPx = frontPx - sign * (0.44f * span)
    val leadPx = frontPx + sign * (0.24f * span)
    val peakAlpha = (if (isDark) 0.44f else 0.26f) * env

    val gradStart = if (vertical) Offset(w * 0.5f, backPx) else Offset(backPx, h * 0.5f)
    val gradEnd = if (vertical) Offset(w * 0.5f, leadPx) else Offset(leadPx, h * 0.5f)
    drawRect(
      brush = Brush.linearGradient(
        colorStops = arrayOf(
          0.0f to Color.Transparent,
          0.22f to palette.trail.copy(alpha = peakAlpha * 0.30f * tailFade),
          0.48f to palette.behind.copy(alpha = peakAlpha * 0.72f * tailFade),
          0.66f to lerp(palette.mid, palette.core, 0.32f).copy(alpha = peakAlpha * 0.95f),
          0.84f to palette.ahead.copy(alpha = peakAlpha * 0.55f),
          1.0f to Color.Transparent,
        ),
        start = gradStart,
        end = gradEnd,
      ),
      blendMode = glowBlend,
    )
  }

  // Bagliore perimetrale diffuso quando l'onda bacia i bordi dello schermo.
  val edgeContact = exp(-((progress - 0.62f) * (progress - 0.62f)) / (0.28f * 0.28f)) * env * tailFade
  if (edgeContact > 0.02f) {
    val edgeDepth = min(w, h) * 0.16f
    val edgeCol = palette.edgeGlow.copy(alpha = edgeContact * if (isDark) 0.26f else 0.18f)
    drawRect(
      brush = Brush.verticalGradient(listOf(edgeCol, Color.Transparent), startY = 0f, endY = edgeDepth),
      size = Size(w, edgeDepth),
      blendMode = glowBlend,
    )
    drawRect(
      brush = Brush.verticalGradient(listOf(Color.Transparent, edgeCol), startY = h - edgeDepth, endY = h),
      topLeft = Offset(0f, h - edgeDepth),
      size = Size(w, edgeDepth),
      blendMode = glowBlend,
    )
    drawRect(
      brush = Brush.horizontalGradient(listOf(edgeCol, Color.Transparent), startX = 0f, endX = edgeDepth),
      size = Size(edgeDepth, h),
      blendMode = glowBlend,
    )
    drawRect(
      brush = Brush.horizontalGradient(listOf(Color.Transparent, edgeCol), startX = w - edgeDepth, endX = w),
      topLeft = Offset(w - edgeDepth, 0f),
      size = Size(edgeDepth, h),
      blendMode = glowBlend,
    )
  }
}
