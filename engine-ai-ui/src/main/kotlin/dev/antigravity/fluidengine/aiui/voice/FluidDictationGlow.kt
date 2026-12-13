// K-12 (Fluid Keyboard) e P-78 (PampAI) · Il fascio della voce di Aria.
//
// Comportamento e matematica vengono da Voice Glow di Libraries.dev (packages/voice-glow, commit
// 9194b0e215390773abbc753da506b35a081ad501, identico per quella cartella al 5dce6211 già portato in engine-ui),
// Copyright (c) 2026 Jakub Antalik, licenza MIT. Testo completo e note in LICENSES/LibrariesDev-VoiceGlow.md.
// Lo shader, l'inviluppo e il ripiego sono quelli di `FluidVoiceGlow` in engine-ui: qui non c'è una seconda copia,
// solo i colori di Aria, i valori di serie D-109 della Fluid Keyboard (prototipo T14.2), il bordo da cui sale e la porta
// verso l'alone del campo dell'assistente.
package dev.antigravity.fluidengine.aiui.voice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import dev.antigravity.fluidengine.aiui.halo.FluidHaloColours
import dev.antigravity.fluidengine.ui.fluid.FluidComposerHalo
import dev.antigravity.fluidengine.ui.fluid.FluidComposerSlots
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlow
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowBrush
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowColors
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPalette
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowPreset
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowStyle
import dev.antigravity.fluidengine.ui.fluid.FluidVoiceGlowSweep
import dev.antigravity.fluidengine.ui.fluid.rememberFluidVoiceGlowBrush

/** Il bordo da cui sale il fascio. [Start] e [End] seguono la direzione del testo. */
enum class FluidDictationGlowEdge { Bottom, Top, Start, End }

/** Il fascio sopra il contenuto, come nell'originale, oppure sotto, come sfondo di una superficie trasparente. */
enum class FluidDictationGlowLayer { Over, Under }

/**
 * I colori del fascio: una delle otto palette dell'originale ([palette]) con le tinte scelte al posto delle sue, [dark]
 * sul tema scuro e [light] sul chiaro. [staticColors] ferma la lenta rotazione della tinta. Di serie [Aria].
 */
@Immutable
data class FluidDictationGlowColours(
  val palette: FluidVoiceGlowPalette,
  val dark: FluidVoiceGlowColors = FluidVoiceGlowColors(),
  val light: FluidVoiceGlowColors = dark,
  val staticColors: Boolean = false,
) {
  /** Lo stile con questi colori, per il tema dato, al posto di palette, tinte e rotazione. */
  fun applyTo(style: FluidVoiceGlowStyle, darkTheme: Boolean): FluidVoiceGlowStyle =
    style.copy(palette = palette, colors = if (darkTheme) dark else light, staticColors = staticColors)

  companion object {
    /**
     * «Aurora di Aria», la tavolozza di serie (D-109 della Fluid Keyboard, prototipo T14.2): sette colori dal centro
     * verso fuori e la riga di luce (centro, sopra, in mezzo, sotto), uno per tema. La tinta ruota piano come
     * nell'originale; col movimento ridotto si ferma.
     */
    val Aria: FluidDictationGlowColours = FluidDictationGlowColours(
      palette = FluidVoiceGlowPalette.Colorful,
      dark = glowColors(
        0xFF5A7DFF, 0xFF9A6BFF, 0xFF2FD6C3, 0xFF5AA9FF, 0xFFB07FFF, 0xFF3F63FF, 0xFF35E0B8,
        0xFFFFFFFF, 0xFFB48CFF, 0xFF4FF0D0, 0xFF5C8CFF,
      ),
      light = glowColors(
        0xFF2F55F0, 0xFF7B4DF0, 0xFF12B3A1, 0xFF3D8EF0, 0xFF9466F0, 0xFF2948E0, 0xFF10BD9E,
        0xFF8C7BFF, 0xFFB08CFF, 0xFF6CC0FF, 0xFF2FD9B0,
      ),
    )

    /** Le otto palette dell'originale, nell'ordine di [FluidVoiceGlowPalette]: colorful, mono, ocean, sunset, … */
    val Originals: List<FluidDictationGlowColours> = FluidVoiceGlowPalette.entries.map { FluidDictationGlowColours(it) }

    /**
     * Il fascio dai quattro colori di un alone ([FluidHaloColours]), uguali nei due temi: per esempio quelli della Perla
     * (`FluidHaloColours.aurora()`) o del tema (`FluidHaloColours.fromTheme()`). L'errore non entra; il centro bianco
     * resta quello del tema e la tinta è ferma.
     */
    fun fromHalo(halo: FluidHaloColours): FluidDictationGlowColours {
      val colors = FluidVoiceGlowColors(
        center = halo.accent,
        left = halo.tertiary,
        right = halo.secondary,
        outerLeft = halo.secondary,
        outerRight = halo.tertiary,
        farLeft = lerp(halo.accent, halo.secondary, .5f),
        farRight = lerp(halo.accent, halo.tertiary, .5f),
        above = halo.secondary,
        mid = halo.tertiary,
        below = halo.accent,
      )
      return FluidDictationGlowColours(FluidVoiceGlowPalette.Ocean, colors, colors, staticColors = true)
    }

    private fun glowColors(vararg argb: Long): FluidVoiceGlowColors {
      val c = argb.map { Color(it) }
      return FluidVoiceGlowColors(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10])
    }
  }
}

/**
 * I valori di serie del fascio (D-109 della Fluid Keyboard, prototipo T14.2): quelli del preset mobile dell'originale
 * (scala 1,25, reach 3, spread 0,45, flow 60, bend 70, banda 1,8 al buio e 1,7 al chiaro, strength 1) con l'inviluppo
 * dell'originale (attacco 325 ms, rilascio 860 ms, idle 0,18, respiro 5,2 s) e il fascio dell'elaborazione del prototipo
 * ([FluidVoiceGlowSweep]: 0,45 s, giro di 1,8 s, ampiezza 0,78, livello 0,62). `sensitivity` 3,1 e `threshold` 0,015
 * valgono per il livello dal microfono ([FluidVoiceMeter]).
 */
object FluidDictationGlowDefaults {
  /** La zona dei tasti, il fondo di uno schermo: il preset mobile. Angoli retti finché l'app non dà il suo raggio. */
  val Style: FluidVoiceGlowStyle = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Mobile, sweep = FluidVoiceGlowSweep())

  /** Il campo dell'assistente: la stessa luce nella taglia della capsula; il raggio viene dalla sagoma del vetro. */
  val FieldStyle: FluidVoiceGlowStyle = FluidVoiceGlowStyle(preset = FluidVoiceGlowPreset.Pill, sweep = FluidVoiceGlowSweep())

  /**
   * K-14 / P7 · Quanto sotto `ceiling` il fascio si riaccende sfumando, senza un taglio dritto (64 dp, contratto
   * «Tastiera su misura» v1.1 § 3.6, D-113).
   */
  val CeilingFade: Dp = 64.dp
}

/**
 * K-12 · **Il fascio della voce**: una luce colorata e centrata che sale da un bordo ([edge], di serie in basso) del
 * contenuto che avvolge, sboccia e si allarga con la voce. Con [processing] la luce si raccoglie in un fascio che va da un
 * lato all'altro. Il resto è [FluidVoiceGlow] di engine-ui: lo stesso shader AGSL da Android 13 e lo stesso ripiego a
 * gradienti sotto, lo stesso inviluppo, gli stessi temi.
 *
 * - [level] (0–1) si legge **solo nell'orologio del disegno**, mai in composizione: un microfono a 60 Hz non ricompone
 *   niente. Per l'audio grezzo vedi [FluidVoiceMeter].
 * - [style] raccoglie ingresso (`sensitivity`, `threshold`, `attackMillis`, `releaseMillis`, `idle`), forma (`preset`,
 *   `reach`, `spread`, `flow`, `bend`, `scale`, `cornerRadius`, `strength`) e il fascio dell'elaborazione (`sweep`); di
 *   serie [FluidDictationGlowDefaults.Style]. `cornerRadius` va dato uguale a quello della sagoma, perché la luce ne
 *   segua gli angoli.
 * - [colours] sostituisce palette e tinte di [style]; con null restano quelle dello stile.
 * - [active] accende e spegne con l'ingresso di 600 ms e l'uscita di 500 ms; [paused] trattiene il fotogramma.
 * - [darkTheme] di serie dal tema Fluid, [reducedMotion] (o la politica del movimento del tema): una posa fissa e
 *   centrata al livello tenuto del fascio (0,62 di serie), leggibile anche dal silenzio, senza orologio.
 * - [ceiling] (K-14, P7 del contratto «Tastiera su misura» v1.1 § 3.6): il tetto della luce dal bordo opposto a [edge]
 *   (dall'alto con [FluidDictationGlowEdge.Bottom]). Con [Dp.Unspecified] (di serie) nessuna maschera. Quando è dato,
 *   il fascio è spento fino a [ceiling] (per esempio il bordo basso della barra della tastiera, il `top` di `canvas`) e
 *   si riaccende sfumando nei [FluidDictationGlowDefaults.CeilingFade] (64 dp) sotto, senza un taglio dritto, a
 *   qualunque livello, in elaborazione e col movimento ridotto. Maschera solo il fascio, mai [content].
 *
 * Nessun fotogramma da spento, in pausa, fuori dalla finestra o sotto `STARTED`. Decorativo: nessun nodo di semantica,
 * nessun tocco intercettato. Il fascio è sopra il contenuto ([layer] = [FluidDictationGlowLayer.Over]), come
 * nell'originale; con [FluidDictationGlowLayer.Under] sta dietro, e si vede solo dove il contenuto è trasparente.
 */
@Composable
fun FluidDictationGlow(
  level: () -> Float,
  modifier: Modifier = Modifier,
  processing: Boolean = false,
  active: Boolean = true,
  paused: Boolean = false,
  colours: FluidDictationGlowColours? = FluidDictationGlowColours.Aria,
  edge: FluidDictationGlowEdge = FluidDictationGlowEdge.Bottom,
  style: FluidVoiceGlowStyle = FluidDictationGlowDefaults.Style,
  layer: FluidDictationGlowLayer = FluidDictationGlowLayer.Over,
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
  ceiling: Dp = Dp.Unspecified,
  content: @Composable BoxScope.() -> Unit = {},
) {
  val resolved = remember(style, colours, darkTheme) { colours?.applyTo(style, darkTheme) ?: style }
  val hasCeiling = ceiling.isSpecified
  val ceilingState = rememberUpdatedState(ceiling)
  val ceilingCache = remember { CeilingMaskCache() }
  val ceilingModifier = remember(hasCeiling) {
    if (!hasCeiling) Modifier else Modifier.dictationGlowCeiling(ceilingState, ceilingCache)
  }
  Box(modifier) {
    if (layer == FluidDictationGlowLayer.Over) content()
    FluidVoiceGlow(
      level = level, modifier = Modifier.matchParentSize().dictationGlowEdge(edge).then(ceilingModifier), active = active,
      processing = processing, paused = paused, style = resolved, darkTheme = darkTheme, reducedMotion = reducedMotion,
    ) {}
    if (layer == FluidDictationGlowLayer.Under) content()
  }
}

@Deprecated("Firma mantenuta per la compatibilità binaria.", level = DeprecationLevel.HIDDEN)
@Composable
fun FluidDictationGlow(
  level: () -> Float,
  modifier: Modifier = Modifier,
  processing: Boolean = false,
  active: Boolean = true,
  paused: Boolean = false,
  colours: FluidDictationGlowColours? = FluidDictationGlowColours.Aria,
  edge: FluidDictationGlowEdge = FluidDictationGlowEdge.Bottom,
  style: FluidVoiceGlowStyle = FluidDictationGlowDefaults.Style,
  layer: FluidDictationGlowLayer = FluidDictationGlowLayer.Over,
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
  content: @Composable BoxScope.() -> Unit = {},
) = FluidDictationGlow(
  level = level, modifier = modifier, processing = processing, active = active, paused = paused, colours = colours,
  edge = edge, style = style, layer = layer, darkTheme = darkTheme, reducedMotion = reducedMotion,
  ceiling = Dp.Unspecified, content = content,
)

/**
 * P-78 · Il fascio attorno al campo dell'assistente: un [FluidComposerHalo] che la barra chiama con la sagoma del vetro
 * dov'è adesso. Il fascio sale dal bordo basso del vetro, sopra il vetro e il testo come nell'originale, e ne segue gli
 * angoli anche mentre il campo cresce. [under] è l'alone che c'era (di solito quello di `fluidAssistantField`): si
 * disegna prima, dietro e sopra il vetro, e riceve l'apertura del campo. Senza questo alone il campo resta com'era.
 */
@Stable
class FluidDictationGlowHalo internal constructor(
  private val brush: FluidVoiceGlowBrush,
  private val under: FluidComposerHalo?,
) : FluidComposerHalo {
  override fun DrawScope.drawBehindGlass(glass: RoundRect) {
    val previous = under ?: return
    with(previous) { drawBehindGlass(glass) }
  }

  override fun DrawScope.drawOverGlass(glass: RoundRect) {
    under?.let { previous -> with(previous) { drawOverGlass(glass) } }
    brush.draw(this, glass)
  }

  override fun fieldActiveChanged(active: Boolean) {
    under?.fieldActiveChanged(active)
  }
}

/**
 * L'alone del fascio per un campo ([FluidDictationGlowHalo]), coi parametri di [FluidDictationGlow]. Di serie
 * [FluidDictationGlowDefaults.FieldStyle], la taglia della capsula; il raggio viene dalla sagoma del vetro. Se la barra
 * smette di disegnarlo (campo nascosto, spec senza il fascio) l'orologio si ferma dopo tre passi e riparte al primo disegno.
 */
@Composable
fun rememberFluidDictationGlowHalo(
  level: () -> Float,
  processing: Boolean = false,
  active: Boolean = true,
  paused: Boolean = false,
  colours: FluidDictationGlowColours? = FluidDictationGlowColours.Aria,
  style: FluidVoiceGlowStyle = FluidDictationGlowDefaults.FieldStyle,
  darkTheme: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f,
  reducedMotion: Boolean = false,
  under: FluidComposerHalo? = null,
): FluidDictationGlowHalo {
  val resolved = remember(style, colours, darkTheme) { colours?.applyTo(style, darkTheme) ?: style }
  val brush = rememberFluidVoiceGlowBrush(level, active, processing, paused, resolved, darkTheme, reducedMotion)
  return remember(brush, under) { FluidDictationGlowHalo(brush, under) }
}

/**
 * Lo stesso campo con [halo] al posto dell'alone del composer. Per esempio
 * `spec.withComposerHalo(rememberFluidDictationGlowHalo(level, under = spec.composer?.halo))`. Uno spec senza composer
 * torna com'è.
 */
fun FluidSearchSpec.withComposerHalo(halo: FluidComposerHalo?): FluidSearchSpec {
  val slots: FluidComposerSlots = composer ?: return this
  return FluidSearchSpec(
    query = query, onQueryChange = onQueryChange, placement = placement, behavior = behavior, prompt = prompt,
    onSearch = onSearch, suggestions = suggestions, scopes = scopes, purpose = purpose, expansion = expansion,
    active = active, onActiveChange = onActiveChange, navigation = navigation, onSubmit = onSubmit, maxLines = maxLines,
    icon = icon, trailing = trailing, showsAtRest = showsAtRest, composer = slots.copy(halo = halo), tokens = tokens,
    onTokensChange = onTokensChange, filters = filters, onCloseClick = onCloseClick, onClose = onClose,
  )
}

/** Dove posare il fascio di un contenuto largo [width] e alto [height] px: misura, scostamento e rotazione. Pura. */
internal data class DictationGlowPose(
  val width: Int,
  val height: Int,
  val x: Int,
  val y: Int,
  val rotation: Float,
  val mirrored: Boolean,
)

/**
 * Il fascio sale sempre dal proprio bordo basso. Per un bordo laterale lo si misura col lato lungo e corto scambiati e lo
 * si ruota attorno al centro (90° in senso orario: il bordo basso guarda a sinistra). In alto lo si specchia invece di
 * ruotarlo, così sinistra e destra della palette e il verso del fascio in elaborazione restano quelli dello schermo.
 */
internal fun dictationGlowPose(edge: FluidDictationGlowEdge, rtl: Boolean, width: Int, height: Int): DictationGlowPose {
  val left = when (edge) {
    FluidDictationGlowEdge.Start -> !rtl
    FluidDictationGlowEdge.End -> rtl
    else -> null
  }
  return when {
    edge == FluidDictationGlowEdge.Bottom -> DictationGlowPose(width, height, 0, 0, 0f, false)
    edge == FluidDictationGlowEdge.Top -> DictationGlowPose(width, height, 0, 0, 0f, true)
    else -> DictationGlowPose(height, width, (width - height) / 2, (height - width) / 2, if (left == true) 90f else -90f, false)
  }
}

private fun Modifier.dictationGlowEdge(edge: FluidDictationGlowEdge): Modifier =
  if (edge == FluidDictationGlowEdge.Bottom) this else layout { measurable, constraints ->
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else constraints.minWidth
    val height = if (constraints.hasBoundedHeight) constraints.maxHeight else constraints.minHeight
    val pose = dictationGlowPose(edge, layoutDirection == LayoutDirection.Rtl, width, height)
    val placeable = measurable.measure(Constraints.fixed(pose.width, pose.height))
    layout(width, height) {
      placeable.placeWithLayer(pose.x, pose.y) {
        rotationZ = pose.rotation
        if (pose.mirrored) scaleY = -1f
      }
    }
  }

/** Cache del pennello di sfumatura sotto il tetto: evita allocazioni per fotogramma durante la dettatura a 60 Hz. */
private class CeilingMaskCache {
  private var ceilingPx = Float.NaN
  private var fadeEnd = Float.NaN
  private var endAlpha = Float.NaN
  private var cached: Brush? = null

  fun brush(ceilingPx: Float, fadeEnd: Float, endAlpha: Float): Brush {
    val current = cached
    if (current != null && this.ceilingPx == ceilingPx && this.fadeEnd == fadeEnd && this.endAlpha == endAlpha) {
      return current
    }
    val stop = (ceilingPx / fadeEnd).coerceIn(0f, 1f)
    val endColor = Color.Black.copy(alpha = endAlpha)
    val created = if (stop > 0f) {
      Brush.verticalGradient(
        0f to Color.Transparent,
        stop to Color.Transparent,
        1f to endColor,
        startY = 0f,
        endY = fadeEnd,
      )
    } else {
      Brush.verticalGradient(
        0f to Color.Transparent,
        1f to endColor,
        startY = 0f,
        endY = fadeEnd,
      )
    }
    this.ceilingPx = ceilingPx
    this.fadeEnd = fadeEnd
    this.endAlpha = endAlpha
    this.cached = created
    return created
  }
}

/**
 * Maschera il solo contenitore del fascio fino a [ceilingState] (0..ceilingPx trasparente) e lo riaccende sfumando nei
 * [FluidDictationGlowDefaults.CeilingFade] (64 dp) sotto con un unico `drawRect` [BlendMode.DstIn] (nessuna giunzione
 * antialias sui `ceilingPx` frazionari). Applicata dopo [dictationGlowEdge], vale nello spazio locale del fascio per
 * tutti e quattro i bordi.
 */
private fun Modifier.dictationGlowCeiling(ceilingState: State<Dp>, cache: CeilingMaskCache): Modifier =
  graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    val ceiling = ceilingState.value
    if (!ceiling.isSpecified) {
      drawContent()
      return@drawWithContent
    }
    val ceilingPx = ceiling.toPx().coerceAtLeast(0f)
    if (ceilingPx >= size.height) return@drawWithContent
    drawContent()
    val fadePx = FluidDictationGlowDefaults.CeilingFade.toPx().coerceAtLeast(0f)
    val fadeEnd = (ceilingPx + fadePx).coerceAtMost(size.height)
    if (fadeEnd <= 0f) return@drawWithContent
    if (fadePx <= 0f) {
      drawRect(
        color = Color.Transparent,
        topLeft = Offset.Zero,
        size = Size(size.width, fadeEnd),
        blendMode = BlendMode.DstIn,
      )
      return@drawWithContent
    }
    val endAlpha = ((fadeEnd - ceilingPx) / fadePx).coerceIn(0f, 1f)
    drawRect(
      brush = cache.brush(ceilingPx, fadeEnd, endAlpha),
      topLeft = Offset.Zero,
      size = Size(size.width, fadeEnd),
      blendMode = BlendMode.DstIn,
    )
  }

