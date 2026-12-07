package dev.antigravity.fluidengine.ui.fluid

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneNeckPinch
import dev.antigravity.fluidengine.ui.fluidphysics.PhysicsPlaneShape
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurfaceInked
import dev.antigravity.fluidengine.ui.fluidphysics.physicsNeckFull
import dev.antigravity.fluidengine.ui.fluidphysics.rememberFluidPhysicsState
import dev.antigravity.fluidengine.ui.glass.field.GlassSlabGeometry
import dev.antigravity.fluidengine.ui.glass.field.glassSlabGeometry
import dev.antigravity.fluidengine.ui.glass.field.glassSlabIsSmall
import dev.antigravity.fluidengine.ui.glass.field.glassTravelShadowReachDp
import dev.antigravity.fluidengine.ui.haptics.FluidHapticEvent
import dev.antigravity.fluidengine.ui.haptics.LocalFluidHaptics
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * F8.145d · `FluidSelect` sul VERO campo SDF AGSL `GlassBody8` (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`
 * a due lastre: trigger + tendina), con fisica GOOEY nativa a tre molle accoppiate (`open` + `bridge` + `recoil`),
 * contraccolpo elastico bilaterale (`triggerSag` / `triggerJolt` / `panelJolt`) e ZERO protuberanza.
 *
 * Un solo campo SDF continuo unisce trigger e tendina:
 *  - A riposo chiuso e a inizio apertura (`p <= 0.08`) / fine chiusura (`p <= 0.15`): sia `near` (`edge - 16 dp`)
 *    sia `far` (`edge - 1 dp`) nascono/rientrano completamente DENTRO la sagoma del trigger e il raggio di fusione
 *    `k = maxBlend * bridge * smoothstep(0, 90 dp, dir * (far - edge))` scende dolcemente a `0`: il bordo del
 *    trigger resta nitido e piatto, senza alcuna protuberanza o rigonfiamento sporgente.
 *  - In apertura (~420 ms, tre molle accoppiate): la tendina emerge ampia (~60% della larghezza del trigger) con
 *    angoli arrotondati per tensione superficiale; mentre il ponte liquido SDF tiene (`bridge > 0`), il trigger
 *    stesso cede verso la tendina (`triggerSag * hold`, allungandosi appena in altezza e stringendosi ai fianchi);
 *    superata la soglia di distacco il ponte si assottiglia al centro e si spezza di netto (`bridge → 0`),
 *    iniettando un vero contraccolpo elastico (`recoil`) su ENTRAMBE le metà: il trigger scatta indietro tornando
 *    in posizione (allargandosi leggermente), la tendina riceve la spinta opposta rilassando gli angoli continui
 *    a `20 dp` e si posa pulita a `12 dp` mentre le righe vanno a fuoco.
 *  - In chiusura (~320 ms): le righe svaniscono per prime (~120 ms), poi la tendina risale riagganciando un breve
 *    ponte liquido SDF per tensione superficiale e rientrando del tutto dentro il trigger (`far <= edge`, `k → 0`,
 *    `hold → 0`, ZERO protuberanza) mentre il trigger assorbe il rientro e si ferma piatto.
 */

/**
 * Un'opzione selezionabile all'interno di [FluidSelect].
 *
 * Immutabile (`@Immutable`) per evitare ricomposizioni superflue quando la lista resta stabile.
 *
 * @param T il tipo del valore associato all'opzione.
 * @param value il valore restituito a `onSelect` quando l'utente sceglie questa voce.
 * @param label l'etichetta principale mostrata nel pannello e nel trigger quando selezionata.
 * @param supportingText testo secondario opzionale mostrato sotto [label] nel pannello a tendina.
 * @param icon icona opzionale mostrata davanti a [label].
 * @param enabled se `false`, la voce appare attenuata e non è selezionabile.
 */
@Immutable
data class FluidSelectOption<T>(
  val value: T,
  val label: String,
  val supportingText: String? = null,
  val icon: ImageVector? = null,
  val enabled: Boolean = true,
)

/** Misure e proporzioni di riferimento per [FluidSelect]. */
object FluidSelectDefaults {
  /** Altezza minima del trigger per un bersaglio tattile comodo (48 dp). */
  val TriggerMinHeight: Dp = 48.dp

  /** Altezza massima del pannello a tendina prima di attivare lo scorrimento verticale. */
  val MaxDropdownHeight: Dp = 288.dp

  /** Larghezza minima confortevole della tendina quando il trigger è molto stretto. */
  val MinDropdownWidth: Dp = 160.dp

  /** Distacco a riposo tra il trigger e il pannello a tendina (12 dp). */
  val DropdownGap: Dp = 12.dp

  /** Raggio continuo del pannello a tendina a riposo. */
  val DropdownCornerRadius: Dp = 20.dp

  /** Margine minimo dai bordi dello schermo. */
  val ScreenMargin: Dp = 16.dp

  /** Altezza minima di ogni riga opzione (cresce liberamente al 200% `fontScale`). */
  val OptionMinHeight: Dp = 44.dp

  /** Raggio continuo della pillola che evidenzia la voce selezionata. */
  val OptionCornerRadius: Dp = 12.dp

  /** Padding interno del pannello a tendina. */
  val PanelPadding: Dp = 6.dp
}

/**
 * Parametri fisici GOOEY a tre molle accoppiate (`open` + `bridge` + `recoil`) sul campo SDF AGSL
 * `GlassBody8` per [FluidSelect].
 *
 * Tutte le molle e dissolvenze passano da [FluidMotion] (zero modifiche a `FluidMotion.kt`):
 * - **Apertura elastica leggibile (~420 ms)**: `open` criticamente smorzata (`ω = 14.5 rad/s`, `k = 210.25`, `ζ = 1.0`),
 *   `bridge` che si aggancia rapido (`ω = 34`), si assottiglia oltre [DetachAt] (`ω = 17.5`) e si spezza di netto
 *   (`ω = 30`) iniettando il contraccolpo elastico bilaterale `recoil` (`ω = 17.5`, `ζ = 0.68`) su trigger e tendina.
 * - **Chiusura pulita (~320 ms)**: contenuto via per primo in `120 ms` (`FluidMotion.fadeOut(120)`), poi la tendina
 *   risale (`ω = 19.5 rad/s`, `k = 380.25`, `ζ = 1.0`), riaggancia un breve ponte liquido SDF e rientra del tutto
 *   dentro il trigger entro `p = 0.15` (`far <= edge`, `k → 0`, ZERO protuberanza).
 * - **`reducedMotion` invariato (`75 ms`)**: semplice dissolvenza senza deformazione, collo né contraccolpo.
 */
internal object FluidSelectMotion {
  /** Pulsazione e molla principale di apertura (~420 ms, criticamente smorzata: il rimbalzo nasce dal recoil). */
  const val OpenOmega: Float = 14.5f
  const val OpenDamping: Float = 1.0f
  const val OpenStiffness: Float = OpenOmega * OpenOmega // 210.25f

  /** Pulsazione e molla principale di chiusura (~320 ms, criticamente smorzata, monotona senza rimbalzo sotto 0). */
  const val CloseOmega: Float = 19.5f
  const val CloseDamping: Float = 1.0f
  const val CloseStiffness: Float = CloseOmega * CloseOmega // 380.25f

  /** Dissolvenza anticipata del contenuto in chiusura: invisibile entro ~120 ms prima del rientro del vetro. */
  const val CloseContentMillis: Int = 120

  /** Breve dissolvenza usata quando `reducedMotion` è attivo. */
  const val ReducedFadeMillis: Int = 75

  /** Soglia di progresso `open` oltre cui il ponte inizia ad assottigliarsi verso lo strappo. */
  const val DetachAt: Float = 0.17f

  /** Pulsazioni della molla `bridge`: aggancio rapido, assottigliamento, rilascio secco post-strappo. */
  const val BridgeAttachOmega: Float = 34.0f
  const val BridgeSnapOmega: Float = 17.5f
  const val BridgeLetGoOmega: Float = 30.0f

  /** Molla del contraccolpo elastico bilaterale (`recoil`) allo strappo del collo e al riaggancio. */
  const val RecoilOmega: Float = 17.5f
  const val RecoilDamping: Float = 0.68f
  const val SnapKickVelocity: Float = 26.0f
  const val RecatchKickVelocity: Float = 7.5f

  /** Finestra in chiusura entro cui la tendina che risale riaggancia un breve ponte liquido SDF. */
  const val CloseRecatchHigh: Float = 0.72f
  const val CloseRecatchLow: Float = 0.16f

  /**
   * Soglie di emersione/rientro completo del bordo lontano `far`:
   * - in apertura per `p <= 0.08`, `far` resta dentro il trigger (`edge - dir * 1 dp`) -> 0 protuberanza, `k = 0`;
   * - in chiusura per `p <= 0.15`, `far` è già rientrato dentro il trigger (`edge - dir * 1 dp`) -> 0 protuberanza, `k = 0`.
   */
  const val OpenEmergeStart: Float = 0.08f
  const val CloseRetractEnd: Float = 0.15f

  /** Finestra su cui il bordo vicino `near` attraversa il varco dal dentro del trigger (`edge - buried`). */
  const val NearEdgeWindow: Float = 0.30f

  /** Quanto il bordo vicino `near` nasce sepolto dentro il trigger (dp) così gli angoli non creano tacche sul bordo. */
  const val NearBuriedDp: Float = 16.0f

  /** Rientro del bordo lontano `far` dentro il trigger a `p = 0` (dp): MAI sporgente sotto il bordo. */
  const val FarBuriedDp: Float = 1.0f

  /** Raggio massimo di fusione SDF (dp) per controlli larghi e controlli compatti, modulato da `bridge * smoothstep(0, 90 dp, prot)`. */
  const val MaxBlendWideDp: Float = 50.0f
  const val MaxBlendSmallDp: Float = 18.0f

  /** Sporgenza di riferimento (dp) oltre cui `k` raggiunge il pieno raggio di fusione (`smoothstep(0, 90 dp, prot)`). */
  const val ProtrusionFullDp: Float = 90.0f

  /** Sporgenza di riferimento (dp) su cui cresce la trazione del collo sul trigger (`hold`). */
  const val HoldProtrusionDp: Float = 48.0f

  /** Trazione del ponte che richiama `near` verso il trigger mentre il collo tiene (dp). */
  const val NeckPullDp: Float = 10.5f

  /** Cedimento elastico del trigger verso la tendina mentre il collo tiene (dp). */
  const val TriggerSagDp: Float = 6.5f

  /** Contraccolpo elastico del trigger in direzione OPPOSTA alla tendina allo strappo del collo (dp). */
  const val TriggerJoltDp: Float = 4.8f

  /** Spinta elastica della tendina in direzione della propria apertura allo strappo del collo (dp). */
  const val PanelJoltDp: Float = 5.2f

  /** Deformazione elastica a conservazione d'area del trigger durante sag e recoil (dp). */
  const val TriggerSagNarrowDp: Float = 2.0f
  const val TriggerSagStretchDp: Float = 1.5f
  const val TriggerRecoilWidenDp: Float = 3.2f
  const val TriggerRecoilSquashDp: Float = 2.0f

  /** Soglia di sporgenza (dp) sotto cui trigger e tendina collassano senza stacco in 1 sola lastra pulita. */
  const val SingleSlabProtrusionDp: Float = 0.25f

  /** Sfocatura leggera di messa a fuoco in ingresso su API 31+ (svanisce prima della posa). */
  const val OpenFocusBlurMaxDp: Float = 2.5f

  /** Margine minimo del palco vetro `GlassBody8` per ombra di viaggio, trigger sag e contraccolpo senza tagli. */
  val StageBleedMin: Dp = 28.dp

  fun openSpring(): SpringSpec<Float> = FluidMotion.tuned(OpenDamping, OpenStiffness)

  fun closeSpring(): SpringSpec<Float> = FluidMotion.tuned(CloseDamping, CloseStiffness)

  fun closeContentSpec(): FiniteAnimationSpec<Float> = FluidMotion.fadeOut(CloseContentMillis)

  fun reducedFadeSpec(): FiniteAnimationSpec<Float> = FluidMotion.fadeIn(ReducedFadeMillis)
}

/** Stato mutabile di una molla smorzata 1D (`x`, `v`), integrata analiticamente senza allocazioni. */
internal data class FluidSelectSpringState(
  var value: Float = 0f,
  var velocity: Float = 0f,
) {
  fun snapTo(target: Float) {
    value = target
    velocity = 0f
  }
}

/**
 * Integra esattamente in forma chiusa l'oscillatore armonico smorzato
 * `x'' + 2·ζ·ω·x' + ω²·(x - target) = 0` per un passo [dtSeconds], con precisione indipendente dal frame rate.
 *
 * @return `true` se la molla è ancora in moto, `false` quando è posata su [target].
 */
internal fun stepFluidSelectSpring(
  state: FluidSelectSpringState,
  target: Float,
  omega: Float,
  zeta: Float,
  dtSeconds: Float,
): Boolean {
  val dt = if (dtSeconds.isFinite() && dtSeconds > 0f) dtSeconds else 0f
  if (dt == 0f) return false
  val d = state.value - target
  if (zeta >= 0.9995f) {
    val b = state.velocity + omega * d
    val e = exp(-omega * dt)
    state.value = target + (d + b * dt) * e
    state.velocity = (state.velocity - omega * b * dt) * e
  } else {
    val safeZeta = zeta.coerceIn(0.05f, 0.9994f)
    val wd = omega * sqrt(1f - safeZeta * safeZeta)
    val b = (state.velocity + safeZeta * omega * d) / wd
    val e = exp(-safeZeta * omega * dt)
    val c = cos(wd * dt)
    val s = sin(wd * dt)
    val x = (d * c + b * s) * e
    state.value = target + x
    state.velocity = -safeZeta * omega * x + (-d * wd * s + b * wd * c) * e
  }
  val scale = max(abs(target), 1f)
  val settled = abs(state.value - target) < 5e-4f * scale && abs(state.velocity) < 5e-3f * scale
  if (settled) {
    state.value = target
    state.velocity = 0f
  }
  return !settled
}

/** Istantanea immutabile delle tre molle accoppiate (`open`, `bridge`, `recoil`) di [FluidSelect]. */
@Immutable
internal data class FluidSelectPhysicsSnapshot(
  val open: Float,
  val bridge: Float,
  val recoil: Float,
  val closing: Boolean,
  val snapped: Boolean,
)

/**
 * Motore fisico puro a tre molle accoppiate (`open` + `bridge` + `recoil`) per [FluidSelect].
 *
 * Condiviso fra Compose (`withFrameNanos` in `FluidSelectAnimState`), test JVM e banco AGSL:
 * - rileva lo strappo vero del ponte liquido SDF (`wasJoined && !joined`) in apertura e inietta il
 *   contraccolpo bilaterale su trigger e tendina (`recoil.velocity += SnapKickVelocity`);
 * - rileva il riaggancio per tensione superficiale (`!wasJoined && joined`) in chiusura per ammortizzare
 *   elasticamente il rientro dentro il trigger senza alcuna protuberanza residua.
 */
internal class FluidSelectPhysicsEngine {
  val open = FluidSelectSpringState(0f, 0f)
  val bridge = FluidSelectSpringState(0f, 0f)
  val recoil = FluidSelectSpringState(0f, 0f)
  var closing: Boolean = false
    private set
  var snapped: Boolean = false
    private set
  var wasJoined: Boolean = false
    private set

  fun snapshot(): FluidSelectPhysicsSnapshot = FluidSelectPhysicsSnapshot(
    open = open.value,
    bridge = bridge.value,
    recoil = recoil.value,
    closing = closing,
    snapped = snapped,
  )

  fun snap(expanded: Boolean) {
    open.snapTo(if (expanded) 1f else 0f)
    bridge.snapTo(0f)
    recoil.snapTo(0f)
    closing = !expanded
    snapped = expanded
    wasJoined = false
  }

  /**
   * Avanza di [dtSeconds] le tre molle accoppiate verso [expanded], restituendo `true` finché almeno
   * una grandezza fisica è ancora in moto.
   */
  fun step(
    dtSeconds: Float,
    expanded: Boolean,
    anchor: Rect,
    placement: FluidSelectPlacement,
    fullPanelHeightPx: Float,
    gapPx: Float,
    panelCornerPx: Float,
    density: Float,
  ): Boolean {
    val nextClosing = !expanded
    if (nextClosing != closing) {
      closing = nextClosing
      if (closing) {
        snapped = false
      } else if (open.value < FluidSelectMotion.DetachAt) {
        snapped = false
      }
    }

    val openMoving = stepFluidSelectSpring(
      state = open,
      target = if (expanded) 1f else 0f,
      omega = if (expanded) FluidSelectMotion.OpenOmega else FluidSelectMotion.CloseOmega,
      zeta = if (expanded) FluidSelectMotion.OpenDamping else FluidSelectMotion.CloseDamping,
      dtSeconds = dtSeconds,
    )

    val bridgeTarget: Float
    val bridgeOmega: Float
    if (expanded) {
      val attached = open.value < FluidSelectMotion.DetachAt
      bridgeTarget = if (attached) 1f else 0f
      bridgeOmega = when {
        attached -> FluidSelectMotion.BridgeAttachOmega
        snapped -> FluidSelectMotion.BridgeLetGoOmega
        else -> FluidSelectMotion.BridgeSnapOmega
      }
    } else {
      val catching = open.value > FluidSelectMotion.CloseRecatchLow &&
        open.value < FluidSelectMotion.CloseRecatchHigh
      bridgeTarget = if (catching) 1f else 0f
      bridgeOmega = if (catching) FluidSelectMotion.BridgeAttachOmega else FluidSelectMotion.BridgeLetGoOmega
    }
    val bridgeMoving = stepFluidSelectSpring(
      state = bridge,
      target = bridgeTarget,
      omega = bridgeOmega,
      zeta = 1f,
      dtSeconds = dtSeconds,
    )

    // Valuta la geometria SDF corrente per cogliere l'istante esatto di strappo o riaggancio del collo.
    val geoNow = fluidSelectFieldGeometry(
      anchor = anchor,
      placement = placement,
      fullPanelHeightPx = fullPanelHeightPx,
      gapPx = gapPx,
      panelCornerPx = panelCornerPx,
      density = density,
      open = open.value,
      bridge = bridge.value,
      recoil = recoil.value,
      closing = closing,
      reducedMotion = false,
    )

    if (expanded && wasJoined && !geoNow.joined && !snapped) {
      snapped = true
      recoil.velocity += FluidSelectMotion.SnapKickVelocity
    } else if (!expanded && !wasJoined && geoNow.joined) {
      recoil.velocity += FluidSelectMotion.RecatchKickVelocity
    }
    wasJoined = geoNow.joined

    var recoilMoving = stepFluidSelectSpring(
      state = recoil,
      target = 0f,
      omega = FluidSelectMotion.RecoilOmega,
      zeta = FluidSelectMotion.RecoilDamping,
      dtSeconds = dtSeconds,
    )
    if (recoilMoving && abs(recoil.value) < 0.004f && abs(recoil.velocity) < 0.02f) {
      recoil.snapTo(0f)
      recoilMoving = false
    }

    // In chiusura la tendina è già rientrata del tutto nel trigger a `p = 0.15`; sotto `0.015` (circa 320 ms)
    // con il contraccolpo residuo ormai sub-pixel (`<= 0.018`, < 0.09 dp), la chiusura è posata e smonta l'overlay.
    if (!expanded && open.value <= 0.015f && abs(recoil.value) <= 0.018f) {
      open.snapTo(0f)
      bridge.snapTo(0f)
      recoil.snapTo(0f)
      wasJoined = false
      return false
    }
    return openMoving || bridgeMoving || recoilMoving
  }
}

/**
 * Inverte esattamente `physicsNeckPairBlend` (`FluidPhysicsNeck.kt`, con `pinch = 0.5f`) così che il
 * kernel AGSL `GlassBody8` riceva in `pieceBlend[1]` l'esatto raggio di fusione modulato [targetBlendPx]
 * (limitato al pieno tangente ai lobi `full`) sia a lastre sovrapposte (`depth >= 0`) sia staccate (`depth < 0`),
 * scendendo con continuità fino a `0` quando `far` rientra dentro il trigger o `bridge → 0`.
 */
private val SelectNeckTouchShape: Float = run {
  val full = physicsNeckFull(1f)
  (1f + full / 4f) * (1f + full / 4f) - 1f
}
private val SelectNeckTouchDenom: Float = sqrt(1f + SelectNeckTouchShape) - 1f
private const val SelectNeckGeometricRetract: Float = 0.75f

private data class SolvedPlaneNeck(
  val nominalBlendPx: Float,
  val neck: Float,
  val actualBlendPx: Float,
)

private fun solvePlaneNeckForTargetBlend(
  depthPx: Float,
  endsPx: Float,
  targetBlendPx: Float,
): SolvedPlaneNeck {
  if (!(targetBlendPx > 1e-4f) || !(endsPx > 0f) || !depthPx.isFinite() || !targetBlendPx.isFinite()) {
    return SolvedPlaneNeck(nominalBlendPx = 0f, neck = -1f, actualBlendPx = 0f)
  }
  val r = endsPx / 2f
  val gap = -depthPx
  val c = max(endsPx - depthPx, 0f) / 2f
  val full = physicsNeckFull(c / r) * r
  if (!(full > 1e-4f)) {
    return SolvedPlaneNeck(nominalBlendPx = 0f, neck = -1f, actualBlendPx = 0f)
  }
  val nominal = max(targetBlendPx, max(gap, 0f) + 1f)
  if (gap <= 0f) {
    val w = (targetBlendPx / full).coerceIn(0f, 1f)
    val n = (((1f + w * SelectNeckTouchDenom) * (1f + w * SelectNeckTouchDenom) - 1f) / SelectNeckTouchShape)
      .coerceIn(0f, 1f)
    return SolvedPlaneNeck(nominalBlendPx = nominal, neck = n, actualBlendPx = w * full)
  }
  val held = if (full >= 2f * gap) {
    1f
  } else {
    ((full / (2f * gap) - SelectNeckGeometricRetract) / (1f - SelectNeckGeometricRetract)).coerceIn(0f, 1f)
  }
  val bridge = min(2f * gap, full) * held
  if (!(bridge > 1e-4f)) {
    return SolvedPlaneNeck(nominalBlendPx = 0f, neck = -1f, actualBlendPx = 0f)
  }
  val clampedK = min(targetBlendPx, full)
  if (clampedK <= bridge) {
    val m = (clampedK / bridge - 1f).coerceIn(-1f, 0f)
    return SolvedPlaneNeck(nominalBlendPx = nominal, neck = m, actualBlendPx = clampedK)
  }
  val fullWaist2 = (r + full / 4f) * (r + full / 4f) - c * c
  if (!(fullWaist2 > 1e-6f)) {
    return SolvedPlaneNeck(nominalBlendPx = nominal, neck = 0f, actualBlendPx = bridge)
  }
  val waist2 = (r + clampedK / 4f) * (r + clampedK / 4f) - c * c
  val m = (waist2 / fullWaist2).coerceIn(0f, 1f)
  return SolvedPlaneNeck(nominalBlendPx = nominal, neck = m, actualBlendPx = clampedK)
}

/**
 * Stima statica rappresentativa della tensione `bridge` (0..1) dal solo progresso scalare [progress],
 * usata dall'overload statico di [fluidSelectFieldGeometry] e da [fluidSelectNeck] (a runtime Compose usa
 * invece la molla vera [FluidSelectPhysicsEngine.bridge]).
 */
internal fun fluidSelectRepresentativeBridge(
  progress: Float,
  closing: Boolean,
  reducedMotion: Boolean = false,
): Float {
  if (!progress.isFinite() || reducedMotion) return 0f
  val p = progress.coerceIn(0f, 1f)
  return if (!closing) {
    if (p <= FluidSelectMotion.OpenEmergeStart || p >= 0.86f) {
      0f
    } else {
      val rise = selectSmoothstep(FluidSelectMotion.OpenEmergeStart, 0.34f, p)
      val fall = 1f - selectSmoothstep(0.46f, 0.84f, p)
      (rise * fall * 0.72f).coerceIn(0f, 1f)
    }
  } else {
    if (p <= FluidSelectMotion.CloseRetractEnd || p >= FluidSelectMotion.CloseRecatchHigh) {
      0f
    } else {
      val catchIn = 1f - selectSmoothstep(0.46f, FluidSelectMotion.CloseRecatchHigh, p)
      val tuckOut = selectSmoothstep(FluidSelectMotion.CloseRetractEnd, 0.24f, p)
      (catchIn * tuckOut * 0.80f).coerceIn(0f, 1f)
    }
  }
}

/**
 * Coordinata sintetica del collo liquido SDF (`-1` separati del tutto, `0` soglia di rottura/aggancio,
 * `+1` menisco pieno) al progresso [progress] e verso [closing].
 */
internal fun fluidSelectNeck(
  progress: Float,
  closing: Boolean,
  reducedMotion: Boolean = false,
): Float {
  if (!progress.isFinite() || reducedMotion) return -1f
  val b = fluidSelectRepresentativeBridge(progress, closing, reducedMotion = false)
  if (b <= 0.001f) return -1f
  return (-1f + 2f * selectSmoothstep(0.08f, 0.55f, b)).coerceIn(-1f, 1f)
}

/**
 * Geometria normalizzata (`[0, 1] × [0, 1]`) della freccina del trigger di [FluidSelect].
 *
 * Un unico segno continuo a tre punti (`left → apex → right`) con tratto costante e caps/giunzione
 * arrotondati, che si ribalta verticalmente attorno all'asse orizzontale centrale (`v → — → ^`) con
 * proiezione coseno `cos(π · p)`:
 * - a `p = 0` coincide con `v` (chiuso);
 * - a `p = 0.5` passa per un trattino orizzontale integro dello stesso spessore (mai una «L» o un «<»);
 * - a `p = 1` coincide con `^` (aperto);
 * - resta simmetrica destra/sinistra e con bracci di lunghezza identica in ogni singolo fotogramma.
 */
@Immutable
internal data class FluidSelectChevronGeometry(
  val leftX: Float,
  val leftY: Float,
  val apexX: Float,
  val apexY: Float,
  val rightX: Float,
  val rightY: Float,
  val strokeWidthFraction: Float,
) {
  /** Lunghezza del braccio sinistro in coordinate normalizzate. */
  val leftArmLength: Float
    get() = hypot(apexX - leftX, apexY - leftY)

  /** Lunghezza del braccio destro in coordinate normalizzate. */
  val rightArmLength: Float
    get() = hypot(rightX - apexX, rightY - apexY)

  /** Apertura orizzontale normalizzata fra le due estremità del segno. */
  val horizontalSpan: Float
    get() = rightX - leftX
}

/**
 * Calcola la geometria continua e simmetrica della freccina di [FluidSelect] al progresso [progress].
 *
 * Pura e verificata su JVM fotogramma per fotogramma: nessun fotogramma spezzato, asimmetrico o a
 * spessore nullo su tutto `[0, 1]` (con clamp pulito sul micro-rimbalzo `progress > 1`).
 */
internal fun fluidSelectChevronGeometry(progress: Float): FluidSelectChevronGeometry {
  val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
  val centerX = 0.5f
  val centerY = 0.5f
  val halfW = 4.6f / 24f
  val halfH = 2.3f / 24f
  val flip = cos(PI.toFloat() * p)
  val deltaY = halfH * flip
  return FluidSelectChevronGeometry(
    leftX = centerX - halfW,
    leftY = centerY - deltaY,
    apexX = centerX,
    apexY = centerY + deltaY,
    rightX = centerX + halfW,
    rightY = centerY - deltaY,
    strokeWidthFraction = 2.2f / 24f,
  )
}

/** Posizionamento risolto della tendina nello spazio dell'host o della finestra. */
@Immutable
internal data class FluidSelectPlacement(
  val leftPx: Float,
  val topPx: Float,
  val widthPx: Float,
  val maxHeightPx: Float,
  val opensUpward: Boolean,
)

/**
 * Risolve posizione, larghezza, altezza utile e direzione (`opensUpward`) del pannello a tendina.
 *
 * - La larghezza matcha il trigger (almeno [minWidthPx], mai oltre lo schermo meno i margini).
 * - In RTL, quando il trigger è più stretto di [minWidthPx], la tendina allinea il margine destro al trigger.
 * - Se lo spazio sotto il trigger non basta per [desiredHeightPx] e sopra c'è più spazio, apre
 *   automaticamente verso l'alto con il collo liquido SDF sul bordo superiore del trigger.
 */
internal fun fluidSelectPlacement(
  anchor: Rect,
  hostSize: IntSize,
  desiredHeightPx: Float,
  gapPx: Float,
  marginPx: Float,
  minWidthPx: Float,
  rtl: Boolean = false,
): FluidSelectPlacement {
  val safeHostW = hostSize.width.coerceAtLeast(1).toFloat()
  val safeHostH = hostSize.height.coerceAtLeast(1).toFloat()
  val safeMargin = marginPx.coerceIn(0f, min(safeHostW, safeHostH) * 0.25f)
  val maxAllowedWidth = (safeHostW - safeMargin * 2f).coerceAtLeast(1f)
  val width = max(anchor.width, minWidthPx).coerceAtMost(maxAllowedWidth)

  val rawLeft = if (rtl) anchor.right - width else anchor.left
  val left = rawLeft.coerceIn(safeMargin, (safeHostW - safeMargin - width).coerceAtLeast(safeMargin))

  val spaceBelow = (safeHostH - anchor.bottom - gapPx - safeMargin).coerceAtLeast(0f)
  val spaceAbove = (anchor.top - gapPx - safeMargin).coerceAtLeast(0f)
  val desired = desiredHeightPx.coerceAtLeast(1f)
  val opensUpward = spaceBelow < desired && spaceAbove > spaceBelow

  val available = if (opensUpward) spaceAbove else spaceBelow
  val height = min(desired, max(available, min(desired, 48f)))
  val top = if (opensUpward) {
    (anchor.top - gapPx - height).coerceAtLeast(safeMargin)
  } else {
    (anchor.bottom + gapPx).coerceAtMost((safeHostH - safeMargin - height).coerceAtLeast(safeMargin))
  }

  return FluidSelectPlacement(
    leftPx = left,
    topPx = top,
    widthPx = width,
    maxHeightPx = height,
    opensUpward = opensUpward,
  )
}

/**
 * Geometria SDF istantanea delle due lastre (trigger + tendina) nello spazio dell'host/overlay.
 *
 * Pura e identica fra Compose (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`) e il banco AGSL (`glassbench`).
 */
@Immutable
internal data class FluidSelectFieldGeometry(
  val triggerRect: Rect,
  val panelRect: Rect,
  val panelRadii: FluidCornerRadii,
  val panelSmoothing: Float,
  val singleMergedSlab: Boolean,
  val neck: Float,
  val currentGapPx: Float,
  val nominalBlendPx: Float,
  val effectiveBlendPx: Float,
  val actualBlendPx: Float,
  val protrusionPx: Float,
  val nearEdgePx: Float,
  val farEdgePx: Float,
  val triggerSagPx: Float,
  val triggerOffsetYPx: Float,
  val triggerScaleX: Float,
  val triggerScaleY: Float,
  val panelRecoilOffsetYPx: Float,
  val joined: Boolean,
  val motion: Float,
  val isResting: Boolean,
  val widthFraction: Float,
) {
  /** Costruisce la forma [PhysicsPlaneShape] nello spazio del palco traslato di (-[stageLeft], -[stageTop]). */
  fun toPlaneShape(
    stageLeft: Float,
    stageTop: Float,
    reducedMotion: Boolean = false,
  ): PhysicsPlaneShape {
    val shiftedTrigger = triggerRect.translate(-stageLeft, -stageTop)
    val triggerSlab = FluidForm.Slab(
      frame = shiftedTrigger,
      cornerRadii = FluidCornerRadii.all(shiftedTrigger.minDimension / 2f),
      smoothing = 0f,
    )
    if (reducedMotion) {
      // Con movimento ridotto il trigger resta al suo posto e l'overlay dissolve la sola lastra tendina.
      val shiftedPanel = panelRect.translate(-stageLeft, -stageTop)
      val panelSlab = FluidForm.Slab(
        frame = shiftedPanel,
        cornerRadii = panelRadii,
        smoothing = ContinuousCornerShape.IosSmoothing,
      )
      return PhysicsPlaneShape(
        slabs = listOf(panelSlab),
        nominalBlend = 0f,
        neck = -1f,
        pinch = PhysicsPlaneNeckPinch,
        motion = 0f,
        resting = true,
      )
    }
    val slabs = if (singleMergedSlab) {
      listOf(triggerSlab)
    } else {
      val shiftedPanel = panelRect.translate(-stageLeft, -stageTop)
      val panelSlab = FluidForm.Slab(
        frame = shiftedPanel,
        cornerRadii = panelRadii,
        smoothing = panelSmoothing,
      )
      listOf(triggerSlab, panelSlab)
    }
    return PhysicsPlaneShape(
      slabs = slabs,
      nominalBlend = if (singleMergedSlab) 0f else nominalBlendPx,
      neck = if (singleMergedSlab) -1f else neck,
      pinch = PhysicsPlaneNeckPinch,
      motion = motion,
      resting = isResting,
      recipeShortPx = min(triggerRect.height, panelRect.minDimension).coerceAtLeast(triggerRect.height),
    )
  }
}

/**
 * Calcola la geometria GOOEY a due lastre (trigger elastico + tendina liquida) nello stesso campo SDF `GlassBody8`.
 *
 * - **Zero protuberanza (`p <= 0.08` apertura, `p <= 0.15` chiusura):** sia `near` (`edge - dir * buried`) sia
 *   `far` (`edge - dir * 1 dp`) stanno dentro il trigger, `protrusionPx == 0` e `effectiveBlendPx == 0`.
 * - **Fusione modulata dalla sporgenza reale:** `effectiveBlendPx = maxBlend * bridge * smoothstep(0, 90 dp, prot)`
 *   mappata esattamente sul kernel `GlassBody8` tramite `solvePlaneNeckForTargetBlend`, così il bordo del trigger
 *   non si gonfia mai a riposo/avvio/chiusura.
 * - **Distacco bilaterale vero:** mentre `bridge > 0`, il trigger cede verso la tendina (`triggerSag * hold`,
 *   allungandosi `+1.5 * hold` e stringendosi `-2.0 * hold`); allo strappo `recoil` spinge trigger e tendina in
 *   direzioni opposte (`-dir * triggerJolt * rc` sul trigger, `+dir * panelJolt * rc` sulla tendina).
 * - **Larghezza e angoli liquidi:** la tendina nasce intorno al `60%` della larghezza del trigger (`0.30 * a.width`)
 *   con angoli più arrotondati finché il ponte tiene, che si rilassano agli angoli continui `20 dp` allo stacco.
 *
 * Pura e priva di dipendenze Android/Compose per i test di parità su `GlassFieldGeometry.field`.
 */
internal fun fluidSelectFieldGeometry(
  anchor: Rect,
  placement: FluidSelectPlacement,
  fullPanelHeightPx: Float,
  gapPx: Float,
  panelCornerPx: Float,
  density: Float,
  open: Float,
  bridge: Float,
  recoil: Float,
  closing: Boolean,
  reducedMotion: Boolean = false,
): FluidSelectFieldGeometry {
  val safeDensity = if (density.isFinite() && density > 0f) density else 1f
  val safeFullH = fullPanelHeightPx.coerceAtLeast(1f)
  val safeGap = gapPx.coerceAtLeast(0f)
  val dir = if (placement.opensUpward) -1f else 1f
  val edge = if (placement.opensUpward) anchor.top else anchor.bottom
  val panelNear = if (placement.opensUpward) anchor.top - safeGap else anchor.bottom + safeGap
  val panelFar = if (placement.opensUpward) panelNear - safeFullH else panelNear + safeFullH

  val y = if (open.isFinite()) open.coerceIn(-0.04f, 1.08f) else 0f
  val b = if (bridge.isFinite()) bridge.coerceIn(0f, 1.1f) else 0f
  val rc = if (recoil.isFinite()) recoil.coerceIn(-1.5f, 1.5f) else 0f

  if (reducedMotion) {
    val finalTop = if (placement.opensUpward) panelFar else panelNear
    val finalRect = Rect(
      left = placement.leftPx,
      top = finalTop,
      right = placement.leftPx + placement.widthPx,
      bottom = finalTop + safeFullH,
    )
    val r = min(panelCornerPx, finalRect.minDimension / 2f)
    val p = y.coerceIn(0f, 1f)
    return FluidSelectFieldGeometry(
      triggerRect = anchor,
      panelRect = finalRect,
      panelRadii = FluidCornerRadii.all(r),
      panelSmoothing = ContinuousCornerShape.IosSmoothing,
      singleMergedSlab = p <= 0.004f,
      neck = -1f,
      currentGapPx = safeGap,
      nominalBlendPx = 0f,
      effectiveBlendPx = 0f,
      actualBlendPx = 0f,
      protrusionPx = if (p <= 0.004f) 0f else safeFullH + safeGap,
      nearEdgePx = panelNear,
      farEdgePx = panelFar,
      triggerSagPx = 0f,
      triggerOffsetYPx = 0f,
      triggerScaleX = 1f,
      triggerScaleY = 1f,
      panelRecoilOffsetYPx = 0f,
      joined = false,
      motion = 0f,
      isResting = true,
      widthFraction = 1f,
    )
  }

  val startCut = if (closing) FluidSelectMotion.CloseRetractEnd else FluidSelectMotion.OpenEmergeStart
  val emergeRaw = ((y - startCut) / (1f - startCut)).coerceAtLeast(0f)
  val et = emergeRaw.coerceIn(0f, 1f)

  val panelJoltPx = dir * FluidSelectMotion.PanelJoltDp * safeDensity * rc * selectSmoothstep(0f, 0.35f, et)
  val nearBuriedPx = min(FluidSelectMotion.NearBuriedDp * safeDensity, anchor.height * 0.35f)
  val farBuriedPx = FluidSelectMotion.FarBuriedDp * safeDensity
  val neckPullPx = FluidSelectMotion.NeckPullDp * safeDensity * b

  val nearT = selectSmoothstep(0f, FluidSelectMotion.NearEdgeWindow, et)
  val nearRaw = selectLerp(edge - dir * nearBuriedPx, panelNear - dir * neckPullPx, nearT) + panelJoltPx
  val farRaw = selectLerp(edge - dir * farBuriedPx, panelFar, emergeRaw) + panelJoltPx * 0.50f

  val minPanelHeightPx = 2f * safeDensity
  val nearEdge: Float
  val farEdge: Float
  val panelTop: Float
  val panelBottom: Float
  if (dir > 0f) {
    farEdge = farRaw
    nearEdge = min(nearRaw, farEdge - minPanelHeightPx)
    panelTop = nearEdge
    panelBottom = farEdge
  } else {
    farEdge = farRaw
    nearEdge = max(nearRaw, farEdge + minPanelHeightPx)
    panelTop = farEdge
    panelBottom = nearEdge
  }

  val protrusionPx = max(0f, dir * (farEdge - edge))
  val protrusionFullPx = min(
    FluidSelectMotion.ProtrusionFullDp * safeDensity,
    max(safeFullH * 0.65f, 36f * safeDensity),
  )
  val protrusionWeight = selectSmoothstep(0f, protrusionFullPx, protrusionPx)
  val holdProtrusionWeight = selectSmoothstep(0f, FluidSelectMotion.HoldProtrusionDp * safeDensity, protrusionPx)
  val hold = b * selectSmoothstep(0f, 0.55f, et) * holdProtrusionWeight

  // Trigger elastico: cede verso la tendina finché il collo tiene (`triggerSag * hold`) e scatta nella
  // direzione opposta allo strappo (`-triggerJolt * rc`) con lieve squash/stretch a conservazione d'area.
  val triggerSagPx = FluidSelectMotion.TriggerSagDp * safeDensity * hold
  val triggerJoltPx = FluidSelectMotion.TriggerJoltDp * safeDensity * rc
  val triggerOffsetYPx = dir * (triggerSagPx - triggerJoltPx)
  val triggerHalfW = max(
    anchor.width / 2f + (-FluidSelectMotion.TriggerSagNarrowDp * hold + FluidSelectMotion.TriggerRecoilWidenDp * rc) * safeDensity,
    anchor.height / 2f,
  )
  val triggerHalfH = max(
    anchor.height / 2f + (FluidSelectMotion.TriggerSagStretchDp * hold - FluidSelectMotion.TriggerRecoilSquashDp * rc) * safeDensity,
    4f * safeDensity,
  )
  val triggerCenterX = anchor.center.x
  val triggerCenterY = anchor.center.y + triggerOffsetYPx
  val triggerRect = Rect(
    left = triggerCenterX - triggerHalfW,
    top = triggerCenterY - triggerHalfH,
    right = triggerCenterX + triggerHalfW,
    bottom = triggerCenterY + triggerHalfH,
  )

  // Tendina: parte intorno al 60% della larghezza del trigger (mai una lingua stretta) e rilassa gli angoli allo stacco.
  val startHalfW = min(placement.widthPx / 2f, anchor.width * 0.30f)
  val panelHalfW = max(selectLerp(startHalfW, placement.widthPx / 2f, et) * (1f - 0.014f * rc), 2f * safeDensity)
  val panelHalfH = max((panelBottom - panelTop) / 2f, 1f * safeDensity)
  val targetCenterX = placement.leftPx + placement.widthPx / 2f
  val panelCenterX = selectLerp(triggerCenterX, targetCenterX, et)
  val panelRect = Rect(
    left = panelCenterX - panelHalfW,
    top = panelTop,
    right = panelCenterX + panelHalfW,
    bottom = panelBottom,
  )

  val minHalf = min(panelHalfW, panelHalfH)
  val farR = min(selectLerp(panelCornerPx, panelCornerPx * 1.75f, b), minHalf).coerceAtLeast(0f)
  // Sul lato affacciato al trigger l'arco resta arrotondato fino a `minHalf` (lo stesso tetto di `writeFieldPiece`
  // in `FluidPhysicsState.kt`) finché il ponte tiene così lo smooth-minimum di GlassBody8 stringe il collo verso una
  // vita centrale a clessidra prima di spezzarsi, poi si rilassa agli angoli continui `20 dp`.
  val archWeight = selectSmoothstep(0.04f, 0.42f, b)
  val archCap = min(panelHalfW * 0.82f, minHalf)
  val facingTarget = min(max(panelCornerPx * 1.80f, archCap), minHalf)
  val facingR = min(selectLerp(panelCornerPx, facingTarget, archWeight), minHalf).coerceAtLeast(0f)

  val panelRadii = if (placement.opensUpward) {
    FluidCornerRadii(topLeft = farR, topRight = farR, bottomRight = facingR, bottomLeft = facingR)
  } else {
    FluidCornerRadii(topLeft = facingR, topRight = facingR, bottomRight = farR, bottomLeft = farR)
  }
  val panelSmoothing = if (b > 0.04f) {
    0f
  } else {
    ContinuousCornerShape.IosSmoothing * (1f - (b / 0.04f).coerceIn(0f, 1f))
  }

  // Varco istantaneo con segno fra i bordi affacciati reali (tenendo conto del sag e del recoil del trigger).
  val currentGapPx = if (dir > 0f) {
    panelRect.top - triggerRect.bottom
  } else {
    triggerRect.top - panelRect.bottom
  }

  val aspect = anchor.width / anchor.height.coerceAtLeast(1f)
  val smallFactor = 1f - selectSmoothstep(2.0f, 2.4f, aspect)
  val maxBlendPx = selectLerp(FluidSelectMotion.MaxBlendWideDp, FluidSelectMotion.MaxBlendSmallDp, smallFactor) * safeDensity
  val effectiveBlendPx = maxBlendPx * b * protrusionWeight

  val singleMergedSlab = protrusionPx <= FluidSelectMotion.SingleSlabProtrusionDp * safeDensity
  val solved = if (singleMergedSlab) {
    SolvedPlaneNeck(nominalBlendPx = 0f, neck = -1f, actualBlendPx = 0f)
  } else {
    val triggerFieldR = triggerRect.minDimension / 2f
    val panelFieldGeom = glassSlabGeometry(
      width = panelRect.width,
      height = panelRect.height,
      topLeft = panelRadii.topLeft,
      topRight = panelRadii.topRight,
      bottomRight = panelRadii.bottomRight,
      bottomLeft = panelRadii.bottomLeft,
      smoothing = panelSmoothing,
      continuous = panelSmoothing > 0f,
      small = glassSlabIsSmall(panelRect.maxDimension),
      out = GlassSlabGeometry(),
    )
    val panelFieldR = (
      panelFieldGeom.topLeft.coerceIn(0f, minHalf) +
        panelFieldGeom.topRight.coerceIn(0f, minHalf) +
        panelFieldGeom.bottomRight.coerceIn(0f, minHalf) +
        panelFieldGeom.bottomLeft.coerceIn(0f, minHalf)
      ) / 4f
    solvePlaneNeckForTargetBlend(
      depthPx = -currentGapPx,
      endsPx = triggerFieldR + panelFieldR,
      targetBlendPx = effectiveBlendPx,
    )
  }

  val joined = !singleMergedSlab && solved.actualBlendPx > 2f * max(currentGapPx, 0f)
  val triggerResting = abs(triggerOffsetYPx) <= 0.15f * safeDensity && abs(rc) <= 0.005f
  val openResting = !closing && abs(y - 1f) <= 0.006f && b <= 0.008f && triggerResting
  val closedResting = singleMergedSlab && y <= 0.006f && triggerResting
  val isResting = closedResting || openResting
  val motion = if (isResting) {
    0f
  } else {
    max(4f * y.coerceIn(0f, 1f) * (1f - y.coerceIn(0f, 1f)), min(abs(rc), 1f) * 0.7f).coerceIn(0f, 1f) * 0.65f
  }

  return FluidSelectFieldGeometry(
    triggerRect = triggerRect,
    panelRect = panelRect,
    panelRadii = panelRadii,
    panelSmoothing = panelSmoothing,
    singleMergedSlab = singleMergedSlab,
    neck = solved.neck,
    currentGapPx = currentGapPx,
    nominalBlendPx = solved.nominalBlendPx,
    effectiveBlendPx = effectiveBlendPx,
    actualBlendPx = solved.actualBlendPx,
    protrusionPx = protrusionPx,
    nearEdgePx = nearEdge,
    farEdgePx = farEdge,
    triggerSagPx = triggerSagPx,
    triggerOffsetYPx = triggerOffsetYPx,
    triggerScaleX = (triggerRect.width / anchor.width.coerceAtLeast(1f)).coerceIn(0.85f, 1.15f),
    triggerScaleY = (triggerRect.height / anchor.height.coerceAtLeast(1f)).coerceIn(0.80f, 1.20f),
    panelRecoilOffsetYPx = panelJoltPx,
    joined = joined,
    motion = motion,
    isResting = isResting,
    widthFraction = (panelRect.width / placement.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f),
  )
}

/**
 * Overload di comodità al solo progresso scalare [progress] (usa la curva rappresentativa di `bridge`
 * con `recoil = 0f` per valutazioni statiche e verifiche di chiusura/apertura).
 */
internal fun fluidSelectFieldGeometry(
  anchor: Rect,
  placement: FluidSelectPlacement,
  fullPanelHeightPx: Float,
  gapPx: Float,
  panelCornerPx: Float,
  density: Float,
  progress: Float,
  closing: Boolean,
  reducedMotion: Boolean = false,
): FluidSelectFieldGeometry = fluidSelectFieldGeometry(
  anchor = anchor,
  placement = placement,
  fullPanelHeightPx = fullPanelHeightPx,
  gapPx = gapPx,
  panelCornerPx = panelCornerPx,
  density = density,
  open = progress,
  bridge = fluidSelectRepresentativeBridge(progress, closing = closing, reducedMotion = reducedMotion),
  recoil = 0f,
  closing = closing,
  reducedMotion = reducedMotion,
)

/** Opacità del contenuto della tendina: entra a fuoco dopo lo strappo del collo e svanisce per primo in chiusura. */
internal fun fluidSelectContentAlpha(
  openProgress: Float,
  closeFade: Float,
  closing: Boolean,
  reducedMotion: Boolean,
): Float {
  val p = openProgress.coerceIn(0f, 1f)
  if (reducedMotion) return p
  val openRamp = selectSmoothstep(0.62f, 0.90f, p)
  return if (closing) {
    min(openRamp, closeFade.coerceIn(0f, 1f))
  } else {
    openRamp
  }
}

/**
 * Calcola l'opacità individuale di una riga durante la crescita verticale del pannello così che
 * nessuna riga di testo venga mai tagliata a metà dal bordo inferiore (o superiore se capovolto).
 */
internal fun fluidSelectRowVisibility(
  rowTopPx: Float,
  rowBottomPx: Float,
  visiblePanelHeightPx: Float,
  fullPanelHeightPx: Float,
  opensUpward: Boolean,
  baseContentAlpha: Float,
  reducedMotion: Boolean,
): Float {
  val base = baseContentAlpha.coerceIn(0f, 1f)
  if (reducedMotion || !(fullPanelHeightPx > 0f) || visiblePanelHeightPx >= fullPanelHeightPx - 1f) {
    return base
  }
  val rowHeight = (rowBottomPx - rowTopPx).coerceAtLeast(1f)
  val farEdgeFromAnchor = if (opensUpward) {
    (fullPanelHeightPx - rowTopPx).coerceAtLeast(0f)
  } else {
    rowBottomPx.coerceAtLeast(0f)
  }
  val nearEdgeFromAnchor = (farEdgeFromAnchor - rowHeight).coerceAtLeast(0f)
  val reveal = selectSmoothstep(
    nearEdgeFromAnchor + rowHeight * 0.25f,
    farEdgeFromAnchor,
    visiblePanelHeightPx,
  )
  return base * reveal
}

/** Palette calibrata per gli inchiostri e l'evidenziazione selezionata di [FluidSelect] (contrasto WCAG ≥ 4,5:1). */
@Immutable
internal data class FluidSelectColors(
  val triggerFill: Color,
  val triggerFillDisabled: Color,
  val dropdownFill: Color,
  val labelInk: Color,
  val placeholderInk: Color,
  val supportingInk: Color,
  val disabledInk: Color,
  val chevronInk: Color,
  val selectedPillFill: Color,
  val selectedAccentInk: Color,
  val dividerColor: Color,
)

/**
 * Calcola la palette degli inchiostri per [FluidSelect] garantendo contrasto WCAG ≥ 4,5:1 su testo,
 * segnaposto, sottotitolo e spunta selezionata in chiaro e in scuro.
 */
internal fun fluidSelectColors(
  scheme: ColorScheme,
  dark: Boolean,
  reduceTransparency: Boolean = false,
): FluidSelectColors {
  val pageGround = scheme.surface.copy(alpha = 1f)
  val triggerBase = if (dark) {
    lerp(Color(0xFF282A30), scheme.surfaceContainerHigh, 0.35f)
  } else {
    lerp(Color(0xFFFDFDFF), scheme.surfaceContainerLowest, 0.35f)
  }
  val dropdownBase = if (dark) {
    lerp(Color(0xFF23252B), scheme.surfaceContainerHigh, 0.30f)
  } else {
    lerp(Color(0xFFFCFDFF), scheme.surfaceContainerLowest, 0.30f)
  }

  val triggerAlpha = if (reduceTransparency) 1f else if (dark) 0.88f else 0.90f
  val dropdownAlpha = if (reduceTransparency) 1f else if (dark) 0.92f else 0.94f

  val triggerFill = triggerBase.copy(alpha = triggerAlpha)
  val dropdownFill = dropdownBase.copy(alpha = dropdownAlpha)
  val triggerComposed = triggerFill.compositeOver(pageGround)
  val dropdownComposed = dropdownFill.compositeOver(pageGround)

  val labelInk = ensureSelectInkContrast(scheme.onSurface, listOf(triggerComposed, dropdownComposed))
  val placeholderInk = ensureSelectInkContrast(scheme.onSurfaceVariant, listOf(triggerComposed, dropdownComposed))
  val supportingInk = ensureSelectInkContrast(scheme.onSurfaceVariant, listOf(dropdownComposed))

  val selectedPillFill = scheme.primary.copy(alpha = if (dark) 0.22f else 0.11f)
  val selectedPillComposed = selectedPillFill.compositeOver(dropdownComposed)
  val selectedAccentInk = ensureSelectInkContrast(scheme.primary, listOf(selectedPillComposed, dropdownComposed))

  return FluidSelectColors(
    triggerFill = triggerFill,
    triggerFillDisabled = triggerBase.copy(alpha = if (dark) 0.52f else 0.62f),
    dropdownFill = dropdownFill,
    labelInk = labelInk,
    placeholderInk = placeholderInk,
    supportingInk = supportingInk,
    disabledInk = labelInk.copy(alpha = 0.38f),
    chevronInk = placeholderInk,
    selectedPillFill = selectedPillFill,
    selectedAccentInk = selectedAccentInk,
    dividerColor = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f),
  )
}

/** Porta [preferred] del minimo necessario verso bianco/nero finché raggiunge almeno 4,5:1 su tutti i [grounds]. */
private fun ensureSelectInkContrast(
  preferred: Color,
  grounds: List<Color>,
  minContrast: Float = 4.5f,
): Color {
  val opaque = preferred.copy(alpha = 1f)
  fun worst(candidate: Color): Float = grounds.minOf { fluidContrastRatio(candidate, it) }
  if (worst(opaque) >= minContrast) return opaque
  val toward = if (worst(Color.Black) >= worst(Color.White)) Color.Black else Color.White
  var low = 0f
  var high = 1f
  repeat(14) {
    val mid = (low + high) / 2f
    if (worst(lerp(opaque, toward, mid)) >= minContrast) high = mid else low = mid
  }
  return lerp(opaque, toward, high)
}

// ---------------------------------------------------------------------------------------------------------------------
// Host opzionale nella stessa finestra (per campo SDF AGSL GlassBody8 con rifrazione live del backdrop)
// ---------------------------------------------------------------------------------------------------------------------

/** Voce attiva di una tendina [FluidSelect] ospitata in un [FluidSelectHost]. */
@Stable
internal class FluidSelectHostEntry(
  val id: Any,
  content: @Composable (hostSize: IntSize, hostOriginInWindow: Offset) -> Unit,
) {
  var content by mutableStateOf(content)
}

/**
 * Stato dell'host opzionale [FluidSelectHost].
 *
 * [FluidSelect] funziona **anche da solo senza host** (tramite `Popup` ancorato alla finestra);
 * avvolgere la radice in [FluidSelectHost] consente al campo SDF AGSL `GlassBody8` di vivere nella stessa
 * finestra dell'Activity e rifrangere dal vivo il [GlassBackdropState] della pagina.
 */
@Stable
class FluidSelectHostState {
  internal val entries = mutableStateListOf<FluidSelectHostEntry>()

  internal fun register(entry: FluidSelectHostEntry) {
    if (entries.none { it.id == entry.id }) entries += entry
  }

  internal fun unregister(id: Any) {
    entries.removeAll { it.id == id }
  }
}

/** Crea e ricorda un [FluidSelectHostState]. */
@Composable
fun rememberFluidSelectHostState(): FluidSelectHostState = remember { FluidSelectHostState() }

/** Host opzionale per i selettori [FluidSelect] che vogliono condividere finestra e fondale di vetro. */
val LocalFluidSelectHost: ProvidableCompositionLocal<FluidSelectHostState?> = staticCompositionLocalOf { null }

/**
 * Contenitore opzionale alla radice della schermata che disegna le tendine [FluidSelect] nella stessa
 * finestra del contenuto, permettendo la rifrazione dal vivo del [GlassBackdropState].
 */
@Composable
fun FluidSelectHost(
  modifier: Modifier = Modifier,
  state: FluidSelectHostState = rememberFluidSelectHostState(),
  content: @Composable () -> Unit,
) {
  var hostSize by remember { mutableStateOf(IntSize.Zero) }
  var hostOriginInWindow by remember { mutableStateOf(Offset.Zero) }

  CompositionLocalProvider(LocalFluidSelectHost provides state) {
    Box(
      modifier = modifier.onGloballyPositioned { coords ->
        hostSize = coords.size
        hostOriginInWindow = coords.positionInWindow()
      },
    ) {
      content()
      if (state.entries.isNotEmpty() && hostSize.width > 0 && hostSize.height > 0) {
        Box(Modifier.matchParentSize()) {
          state.entries.forEach { entry ->
            entry.content(hostSize, hostOriginInWindow)
          }
        }
      }
    }
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Stato animazione interna (retargeting pulito a metà corsa, tre molle accoppiate GOOEY `open` + `bridge` + `recoil`)
// ---------------------------------------------------------------------------------------------------------------------

@Stable
private class FluidSelectAnimState {
  val physics = FluidSelectPhysicsEngine()
  private val reducedAnim = Animatable(0f)
  val contentCloseFade = Animatable(1f)

  var openValue by mutableFloatStateOf(0f)
    private set
  var bridgeValue by mutableFloatStateOf(0f)
    private set
  var recoilValue by mutableFloatStateOf(0f)
    private set
  var closing by mutableStateOf(false)
    private set
  var isRunning by mutableStateOf(false)
    private set

  // Geometria live aggiornata dal layer overlay così lo strappo del collo usa misure reali dell'host.
  var liveAnchor: Rect = Rect.Zero
  var livePlacement: FluidSelectPlacement? = null
  var liveFullPanelHeightPx: Float = 0f
  var liveGapPx: Float = 0f
  var livePanelCornerPx: Float = 0f
  var liveDensity: Float = 1f

  val isMounted: Boolean by derivedStateOf {
    openValue > 0.004f || abs(recoilValue) > 0.004f || bridgeValue > 0.01f || (!closing && isRunning)
  }

  private fun syncFromPhysics() {
    openValue = physics.open.value
    bridgeValue = physics.bridge.value
    recoilValue = physics.recoil.value
    closing = physics.closing
  }

  private fun stepLivePhysics(dtSeconds: Float, expanded: Boolean): Boolean {
    val d = if (liveDensity.isFinite() && liveDensity > 0f) liveDensity else 1f
    val anchor = if (liveAnchor.width > 0f && liveAnchor.height > 0f) {
      liveAnchor
    } else {
      Rect(0f, 0f, 300f * d, 48f * d)
    }
    val gap = if (liveGapPx > 0f) liveGapPx else FluidSelectDefaults.DropdownGap.value * d
    val corner = if (livePanelCornerPx > 0f) livePanelCornerPx else FluidSelectDefaults.DropdownCornerRadius.value * d
    val fullH = if (liveFullPanelHeightPx > 0f) liveFullPanelHeightPx else 220f * d
    val placement = livePlacement ?: FluidSelectPlacement(
      leftPx = anchor.left,
      topPx = anchor.bottom + gap,
      widthPx = anchor.width,
      maxHeightPx = fullH,
      opensUpward = false,
    )
    return physics.step(
      dtSeconds = dtSeconds,
      expanded = expanded,
      anchor = anchor,
      placement = placement,
      fullPanelHeightPx = fullH,
      gapPx = gap,
      panelCornerPx = corner,
      density = d,
    )
  }

  suspend fun animate(expanded: Boolean, reducedMotion: Boolean) {
    isRunning = true
    try {
      if (reducedMotion) {
        closing = !expanded
        bridgeValue = 0f
        recoilValue = 0f
        physics.snap(expanded)
        reducedAnim.snapTo(openValue.coerceIn(0f, 1f))
        if (expanded) {
          contentCloseFade.snapTo(1f)
          reducedAnim.animateTo(1f, FluidSelectMotion.reducedFadeSpec()) {
            openValue = value
          }
          openValue = 1f
        } else {
          contentCloseFade.snapTo(0f)
          reducedAnim.animateTo(0f, FluidSelectMotion.reducedFadeSpec()) {
            openValue = value
          }
          openValue = 0f
          contentCloseFade.snapTo(1f)
          closing = false
        }
        return
      }

      val durationScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
      if (durationScale <= 0f) {
        physics.snap(expanded)
        syncFromPhysics()
        contentCloseFade.snapTo(1f)
        if (!expanded) closing = false
        return
      }

      closing = !expanded
      if (expanded) {
        contentCloseFade.snapTo(1f)
        runPhysicsLoop(expanded = true, durationScale = durationScale)
      } else {
        coroutineScope {
          launch { contentCloseFade.animateTo(0f, FluidSelectMotion.closeContentSpec()) }
          launch { runPhysicsLoop(expanded = false, durationScale = durationScale) }
        }
        if (openValue <= 0.004f && abs(recoilValue) <= 0.004f) {
          physics.snap(false)
          syncFromPhysics()
          contentCloseFade.snapTo(1f)
          closing = false
        }
      }
    } finally {
      isRunning = false
    }
  }

  private suspend fun runPhysicsLoop(expanded: Boolean, durationScale: Float) {
    var lastNanos = Long.MIN_VALUE
    while (true) {
      val frameNanos = withFrameNanos { it }
      val rawDt = if (lastNanos == Long.MIN_VALUE) {
        1f / 60f
      } else {
        ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(1f / 240f, 1f / 20f)
      }
      lastNanos = frameNanos
      val dt = (rawDt / durationScale).coerceAtMost(1f / 20f)
      val active = stepLivePhysics(dt, expanded)
      syncFromPhysics()
      if (!active) break
    }
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Cache a zero allocazioni per `PhysicsPlaneShape` (identità stabile a riposo -> 0 ricatture)
// ---------------------------------------------------------------------------------------------------------------------

@Stable
private class SelectOverlayShapeCache {
  private var lastOpen = Float.NaN
  private var lastBridge = Float.NaN
  private var lastRecoil = Float.NaN
  private var lastClosing = false
  private var lastReduced = false
  private var lastAnchor = Rect.Zero
  private var lastPlacementLeft = Float.NaN
  private var lastPlacementTop = Float.NaN
  private var lastPlacementW = Float.NaN
  private var lastOpensUpward = false
  private var lastFullH = Float.NaN
  private var lastStageLeft = Float.NaN
  private var lastStageTop = Float.NaN
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(
    anchor: Rect,
    placement: FluidSelectPlacement,
    fullPanelHeightPx: Float,
    gapPx: Float,
    panelCornerPx: Float,
    density: Float,
    open: Float,
    bridge: Float,
    recoil: Float,
    closing: Boolean,
    reducedMotion: Boolean,
    stageLeft: Float,
    stageTop: Float,
  ): PhysicsPlaneShape {
    val cached = lastShape
    if (cached != null &&
      lastOpen == open &&
      lastBridge == bridge &&
      lastRecoil == recoil &&
      lastClosing == closing &&
      lastReduced == reducedMotion &&
      lastAnchor == anchor &&
      lastPlacementLeft == placement.leftPx &&
      lastPlacementTop == placement.topPx &&
      lastPlacementW == placement.widthPx &&
      lastOpensUpward == placement.opensUpward &&
      lastFullH == fullPanelHeightPx &&
      lastStageLeft == stageLeft &&
      lastStageTop == stageTop
    ) {
      return cached
    }
    val geo = fluidSelectFieldGeometry(
      anchor = anchor,
      placement = placement,
      fullPanelHeightPx = fullPanelHeightPx,
      gapPx = gapPx,
      panelCornerPx = panelCornerPx,
      density = density,
      open = open,
      bridge = bridge,
      recoil = recoil,
      closing = closing,
      reducedMotion = reducedMotion,
    )
    val built = geo.toPlaneShape(
      stageLeft = stageLeft,
      stageTop = stageTop,
      reducedMotion = reducedMotion,
    )
    lastOpen = open
    lastBridge = bridge
    lastRecoil = recoil
    lastClosing = closing
    lastReduced = reducedMotion
    lastAnchor = anchor
    lastPlacementLeft = placement.leftPx
    lastPlacementTop = placement.topPx
    lastPlacementW = placement.widthPx
    lastOpensUpward = placement.opensUpward
    lastFullH = fullPanelHeightPx
    lastStageLeft = stageLeft
    lastStageTop = stageTop
    lastShape = built
    return built
  }
}

@Stable
private class SelectTriggerShapeCache {
  private var lastWidth = Float.NaN
  private var lastHeight = Float.NaN
  private var lastBleed = Float.NaN
  private var lastShape: PhysicsPlaneShape? = null

  fun shape(widthPx: Float, heightPx: Float, bleedPx: Float): PhysicsPlaneShape {
    val cached = lastShape
    if (cached != null && lastWidth == widthPx && lastHeight == heightPx && lastBleed == bleedPx) {
      return cached
    }
    val rect = Rect(bleedPx, bleedPx, bleedPx + widthPx, bleedPx + heightPx)
    val built = PhysicsPlaneShape(
      slabs = listOf(
        FluidForm.Slab(
          frame = rect,
          cornerRadii = FluidCornerRadii.all(rect.minDimension / 2f),
          smoothing = 0f,
        ),
      ),
      nominalBlend = 0f,
      neck = -1f,
      pinch = PhysicsPlaneNeckPinch,
      motion = 0f,
      resting = true,
      recipeShortPx = heightPx,
    )
    lastWidth = widthPx
    lastHeight = heightPx
    lastBleed = bleedPx
    lastShape = built
    return built
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Composable pubblici: FluidSelect<T> + overload List<String>
// ---------------------------------------------------------------------------------------------------------------------

/**
 * Selettore a tendina in vero vetro liquido AGSL (`GlassBody8`) con fisica GOOEY a tre molle accoppiate
 * (`open` + `bridge` + `recoil`) nello stesso campo SDF (`fluidPhysicsSurfaceInked` + `PhysicsPlaneShape`
 * a due lastre: trigger elastico + tendina).
 *
 * - **Apertura elastica (~420 ms):** la tendina nasce completamente dentro il trigger (`near`/`far` sepolti,
 *   raggio di fusione modulato dalla sporgenza reale -> zero protuberanza), emerge ampia (~60% del trigger)
 *   mentre il trigger cede verso di lei (`triggerSag`), assottiglia il collo liquido al centro fino allo strappo
 *   netto con contraccolpo elastico bilaterale su trigger e tendina e posa nitida a `12 dp`.
 * - **Chiusura pulita (~320 ms):** le righe svaniscono per prime (~120 ms), poi la tendina risale riagganciando
 *   un breve ponte liquido SDF e rientra del tutto dentro il trigger (`k → 0`, `hold → 0`, zero protuberanza).
 * - **Accessibilità e compatibilità:** `Role.DropdownList`, `Role.RadioButton`, `BackHandler`, 100%/200%
 *   `fontScale`, RTL, `reducedMotion` senza deformazione, fallback pulito sotto API 33 / `Classic`.
 *
 * @param options elenco delle opzioni disponibili.
 * @param selected valore attualmente selezionato, o `null` per mostrare [placeholder].
 * @param onSelect callback invocato alla selezione di un'opzione abilitata.
 * @param modifier modificatore applicato al contenitore (etichetta + trigger).
 * @param label etichetta opzionale mostrata sopra il selettore.
 * @param placeholder testo mostrato quando [selected] è `null` o non presente in [options].
 * @param enabled abilita o disabilita l'interazione.
 * @param backdrop fondale opzionale da rifrangere; di serie segue [LocalGlassBackdrop] o il canvas di pagina.
 * @param haptics se `true`, riproduce un leggero scatto aptico all'apertura (`Open`) e alla scelta (`Tap`).
 * @param maxDropdownHeight altezza massima del pannello a tendina prima di scorrere.
 */
@Composable
fun <T> FluidSelect(
  options: List<FluidSelectOption<T>>,
  selected: T?,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  label: String? = null,
  placeholder: String = "",
  enabled: Boolean = true,
  backdrop: GlassBackdropState? = null,
  haptics: Boolean = true,
  maxDropdownHeight: Dp = FluidSelectDefaults.MaxDropdownHeight,
) {
  val scheme = MaterialTheme.colorScheme
  val dark = GlassDefaults.isDarkSurface()
  val reduceTransparency = currentFluidReduceTransparency()
  val reducedMotion = LocalFluidMotionPolicy.current.reducedMotion
  val fluidHaptics = LocalFluidHaptics.current
  val labels = LocalFluidLabels.current
  val host = LocalFluidSelectHost.current
  val activeBackdrop = backdrop ?: currentCanvasBackdrop() ?: currentGlassBackdrop()

  val colors = remember(scheme, dark, reduceTransparency) {
    fluidSelectColors(scheme, dark, reduceTransparency)
  }

  var expanded by remember { mutableStateOf(false) }
  var triggerBoundsInWindow by remember { mutableStateOf<Rect?>(null) }
  val animState = remember { FluidSelectAnimState() }
  val entryId = remember { Any() }

  // Se il controllo viene disabilitato mentre è aperto, richiudi in modo pulito.
  LaunchedEffect(enabled) {
    if (!enabled && expanded) expanded = false
  }

  LaunchedEffect(expanded, reducedMotion) {
    if (expanded || animState.isMounted) {
      animState.animate(expanded, reducedMotion)
    }
  }

  val selectedOption = remember(options, selected) {
    if (selected == null) null else options.firstOrNull { it.value == selected }
  }
  val displayText = selectedOption?.label ?: placeholder
  val showingPlaceholder = selectedOption == null

  val dismiss: () -> Unit = {
    if (expanded) expanded = false
  }
  val toggle: () -> Unit = {
    if (enabled && options.isNotEmpty()) {
      val next = !expanded
      expanded = next
      if (next && haptics) fluidHaptics.play(FluidHapticEvent.Open)
    }
  }
  val pickOption: (FluidSelectOption<T>) -> Unit = { option ->
    if (option.enabled) {
      if (haptics) fluidHaptics.play(FluidHapticEvent.Tap)
      onSelect(option.value)
      expanded = false
    }
  }

  val stateText = buildString {
    append(if (expanded) labels.liveTextExpanded else labels.liveTextCollapsed)
    if (selectedOption != null) {
      append(", ")
      append(selectedOption.label)
    }
  }

  val showOverlay = expanded || animState.isMounted
  // Quando il campo SDF unificato a 2 lastre è attivo (non `reducedMotion`), l'overlay disegna
  // sia il trigger sia la tendina nello stesso `GlassBody8`: il trigger nell'albero resta come ancora
  // semantica e di layout senza raddoppiare il vetro.
  val delegateTriggerVisualToOverlay = showOverlay && triggerBoundsInWindow != null && !reducedMotion

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    if (!label.isNullOrBlank()) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.supportingInk,
        modifier = Modifier.padding(start = 4.dp),
      )
    }

    FluidSelectTrigger(
      text = displayText,
      isPlaceholder = showingPlaceholder,
      leadingIcon = selectedOption?.icon,
      enabled = enabled,
      progress = { animState.openValue },
      colors = colors,
      backdrop = activeBackdrop,
      hideVisuals = delegateTriggerVisualToOverlay,
      contentDescriptionText = label ?: placeholder,
      stateDescriptionText = stateText,
      onClick = toggle,
      onPositioned = { triggerBoundsInWindow = it },
    )
  }

  if (showOverlay && triggerBoundsInWindow != null) {
    if (host != null) {
      val entry = remember(entryId) {
        FluidSelectHostEntry(entryId) { _, _ -> }
      }
      entry.content = { hostSize, hostOriginInWindow ->
        val rawAnchor = triggerBoundsInWindow
        if (rawAnchor != null) {
          val localAnchor = rawAnchor.translate(-hostOriginInWindow.x, -hostOriginInWindow.y)
          BackHandler(enabled = expanded) { dismiss() }
          FluidSelectOverlayLayer(
            options = options,
            selected = selected,
            triggerText = displayText,
            triggerIsPlaceholder = showingPlaceholder,
            triggerLeadingIcon = selectedOption?.icon,
            anchorBounds = localAnchor,
            hostSize = hostSize,
            maxDropdownHeight = maxDropdownHeight,
            animState = animState,
            colors = colors,
            backdrop = activeBackdrop,
            reducedMotion = reducedMotion,
            paneTitleText = label ?: placeholder.ifBlank { labels.actions },
            onSelect = pickOption,
            onDismiss = dismiss,
          )
        }
      }
      DisposableEffect(host, entry) {
        host.register(entry)
        onDispose { host.unregister(entry.id) }
      }
    } else {
      FluidSelectPopupOverlay(
        options = options,
        selected = selected,
        triggerText = displayText,
        triggerIsPlaceholder = showingPlaceholder,
        triggerLeadingIcon = selectedOption?.icon,
        triggerBoundsInWindow = triggerBoundsInWindow!!,
        maxDropdownHeight = maxDropdownHeight,
        animState = animState,
        colors = colors,
        reducedMotion = reducedMotion,
        paneTitleText = label ?: placeholder.ifBlank { labels.actions },
        onSelect = pickOption,
        onDismiss = dismiss,
      )
    }
  } else if (host != null) {
    DisposableEffect(host, entryId) {
      host.unregister(entryId)
      onDispose { }
    }
  }
}

/**
 * Forma rapida di [FluidSelect] per una semplice lista di stringhe.
 */
@JvmName("FluidSelectStrings")
@Composable
fun FluidSelect(
  options: List<String>,
  selected: String?,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
  label: String? = null,
  placeholder: String = "",
  enabled: Boolean = true,
  backdrop: GlassBackdropState? = null,
  haptics: Boolean = true,
  maxDropdownHeight: Dp = FluidSelectDefaults.MaxDropdownHeight,
) {
  val mapped = remember(options) {
    options.map { text -> FluidSelectOption(value = text, label = text) }
  }
  FluidSelect(
    options = mapped,
    selected = selected,
    onSelect = onSelect,
    modifier = modifier,
    label = label,
    placeholder = placeholder,
    enabled = enabled,
    backdrop = backdrop,
    haptics = haptics,
    maxDropdownHeight = maxDropdownHeight,
  )
}

// ---------------------------------------------------------------------------------------------------------------------
// Trigger in vero vetro AGSL `GlassBody8` (1 lastra a riposo -> 0 salto di mano all'apertura del campo a 2 lastre)
// ---------------------------------------------------------------------------------------------------------------------

private object SelectTriggerStageSlot
private object SelectTriggerContentSlot

@Composable
private fun FluidSelectTrigger(
  text: String,
  isPlaceholder: Boolean,
  leadingIcon: ImageVector?,
  enabled: Boolean,
  progress: () -> Float,
  colors: FluidSelectColors,
  backdrop: GlassBackdropState,
  hideVisuals: Boolean,
  contentDescriptionText: String,
  stateDescriptionText: String,
  onClick: () -> Unit,
  onPositioned: (Rect) -> Unit,
) {
  val density = LocalDensity.current
  val shadowReachDp = remember { glassTravelShadowReachDp(GlassDefaults.buttonOptics()) }
  val bleedDp = remember(shadowReachDp) { max(20f, shadowReachDp + 8f).dp }
  val bleedPx = with(density) { bleedDp.toPx() }
  val shapeCache = remember { SelectTriggerShapeCache() }
  var measuredSize by remember { mutableStateOf(Size.Zero) }
  val initialShape = remember(bleedPx) {
    shapeCache.shape(160f, 48f, bleedPx)
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      val w = measuredSize.width.coerceAtLeast(1f)
      val h = measuredSize.height.coerceAtLeast(1f)
      shapeCache.shape(w, h, bleedPx)
    },
    progress = { 1f },
  )

  val ink = rememberGlassInk()
  val controlTint = GlassDefaults.controlTint()
  val interactionSource = remember { MutableInteractionSource() }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = FluidSelectDefaults.TriggerMinHeight)
      .fluidDimmed(enabled, 0.38f)
      .onGloballyPositioned { coords ->
        val pos = coords.positionInWindow()
        val size = coords.size.toSize()
        measuredSize = size
        onPositioned(Rect(pos, size))
      }
      .semantics(mergeDescendants = true) {
        role = Role.DropdownList
        stateDescription = stateDescriptionText
        if (contentDescriptionText.isNotBlank()) {
          contentDescription = contentDescriptionText
        }
        if (!enabled) disabled()
      }
      .clickable(
        enabled = enabled,
        role = Role.DropdownList,
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      ),
  ) {
    Layout(
      content = {
        if (!hideVisuals) {
          Box(
            Modifier
              .layoutId(SelectTriggerStageSlot)
              .fluidPhysicsSurfaceInked(
                state = physicsState,
                backdrop = backdrop,
                tint = controlTint,
                role = GlassRole.Interactive,
                optics = GlassDefaults.buttonOptics(),
                pressState = null,
                ink = ink,
                planeJourney = false,
              ),
          )
        }
        Box(
          modifier = Modifier
            .layoutId(SelectTriggerContentSlot)
            .graphicsLayer { alpha = if (hideVisuals) 0f else 1f },
        ) {
          GlassInkContent(ink, colors.labelInk) {
            FluidSelectTriggerRowContent(
              text = text,
              isPlaceholder = isPlaceholder,
              leadingIcon = leadingIcon,
              enabled = enabled,
              progress = progress,
              colors = colors,
            )
          }
        }
      },
    ) { measurables, constraints ->
      val contentMeasurable = measurables.first { it.layoutId === SelectTriggerContentSlot }
      val stageMeasurable = measurables.firstOrNull { it.layoutId === SelectTriggerStageSlot }
      val contentPlaceable = contentMeasurable.measure(constraints)
      val w = contentPlaceable.width.coerceAtLeast(1)
      val h = contentPlaceable.height.coerceAtLeast(1)
      val bleedInt = ceil(bleedPx).toInt()
      val stagePlaceable = stageMeasurable?.measure(
        Constraints.fixed(w + bleedInt * 2, h + bleedInt * 2),
      )
      layout(w, h) {
        stagePlaceable?.place(-bleedInt, -bleedInt)
        contentPlaceable.place(0, 0)
      }
    }
  }
}

@Composable
private fun FluidSelectTriggerRowContent(
  text: String,
  isPlaceholder: Boolean,
  leadingIcon: ImageVector?,
  enabled: Boolean,
  progress: () -> Float,
  colors: FluidSelectColors,
  modifier: Modifier = Modifier,
) {
  val liveInk = LocalContentColor.current
  val textInk = when {
    !enabled -> colors.disabledInk
    isPlaceholder -> liveInk.copy(alpha = 0.72f)
    else -> liveInk
  }
  val iconInk = if (enabled) liveInk.copy(alpha = 0.78f) else colors.disabledInk

  Row(
    modifier = modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = FluidSelectDefaults.TriggerMinHeight)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (leadingIcon != null) {
      Icon(
        imageVector = leadingIcon,
        contentDescription = null,
        tint = if (enabled) liveInk else colors.disabledInk,
        modifier = Modifier.size(20.dp),
      )
    }

    Text(
      text = text,
      style = MaterialTheme.typography.bodyLarge,
      fontWeight = if (isPlaceholder) FontWeight.Normal else FontWeight.Medium,
      color = textInk,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )

    FluidSelectChevron(
      progress = progress,
      tint = iconInk,
    )
  }
}

/**
 * Freccina del trigger disegnata come un unico segno vettoriale continuo che si ribalta in verticale
 * (`v → — → ^`) in sincronia col progresso della tendina: mai spezzata né girata di lato a «L» o «<».
 */
@Composable
private fun FluidSelectChevron(
  progress: () -> Float,
  tint: Color,
  modifier: Modifier = Modifier,
) {
  val path = remember { Path() }
  Canvas(modifier = modifier.size(20.dp)) {
    val side = min(size.width, size.height)
    if (side <= 0f) return@Canvas
    val offsetX = (size.width - side) / 2f
    val offsetY = (size.height - side) / 2f
    val geo = fluidSelectChevronGeometry(progress())
    path.rewind()
    path.moveTo(offsetX + geo.leftX * side, offsetY + geo.leftY * side)
    path.lineTo(offsetX + geo.apexX * side, offsetY + geo.apexY * side)
    path.lineTo(offsetX + geo.rightX * side, offsetY + geo.rightY * side)
    drawPath(
      path = path,
      color = tint,
      style = Stroke(
        width = geo.strokeWidthFraction * side,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
      ),
    )
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Overlay standalone via Popup a origine finestra (funziona ovunque senza richiedere host)
// ---------------------------------------------------------------------------------------------------------------------

private val SelectWindowOriginPosition = object : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize,
  ): IntOffset = IntOffset.Zero
}

@Composable
private fun <T> FluidSelectPopupOverlay(
  options: List<FluidSelectOption<T>>,
  selected: T?,
  triggerText: String,
  triggerIsPlaceholder: Boolean,
  triggerLeadingIcon: ImageVector?,
  triggerBoundsInWindow: Rect,
  maxDropdownHeight: Dp,
  animState: FluidSelectAnimState,
  colors: FluidSelectColors,
  reducedMotion: Boolean,
  paneTitleText: String,
  onSelect: (FluidSelectOption<T>) -> Unit,
  onDismiss: () -> Unit,
) {
  var popupSize by remember { mutableStateOf(IntSize.Zero) }
  var popupOriginInWindow by remember { mutableStateOf(Offset.Zero) }
  // In una Popup separata Android HWUI non condivide il LayerBackdrop tra finestre: usiamo
  // `rememberEmptyGlassBackdrop()` così `fluidPhysicsSurfaceInked` esegue comunque il vero shader
  // SDF `GlassBody8` (smooth-minimum, bordo speculare, ombra) senza errori cross-window.
  val popupBackdrop = rememberEmptyGlassBackdrop()

  Popup(
    popupPositionProvider = SelectWindowOriginPosition,
    properties = PopupProperties(focusable = true, clippingEnabled = false),
    onDismissRequest = onDismiss,
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { coords ->
          popupSize = coords.size
          popupOriginInWindow = coords.positionInRoot()
        },
    ) {
      if (popupSize.width > 0 && popupSize.height > 0) {
        val localAnchor = triggerBoundsInWindow.translate(-popupOriginInWindow.x, -popupOriginInWindow.y)
        FluidSelectOverlayLayer(
          options = options,
          selected = selected,
          triggerText = triggerText,
          triggerIsPlaceholder = triggerIsPlaceholder,
          triggerLeadingIcon = triggerLeadingIcon,
          anchorBounds = localAnchor,
          hostSize = popupSize,
          maxDropdownHeight = maxDropdownHeight,
          animState = animState,
          colors = colors,
          backdrop = popupBackdrop,
          reducedMotion = reducedMotion,
          paneTitleText = paneTitleText,
          onSelect = onSelect,
          onDismiss = onDismiss,
        )
      }
    }
  }
}

// ---------------------------------------------------------------------------------------------------------------------
// Livello unificato SDF AGSL `GlassBody8` (trigger + tendina nello STESSO campo fluido)
// ---------------------------------------------------------------------------------------------------------------------

@Composable
private fun <T> FluidSelectOverlayLayer(
  options: List<FluidSelectOption<T>>,
  selected: T?,
  triggerText: String,
  triggerIsPlaceholder: Boolean,
  triggerLeadingIcon: ImageVector?,
  anchorBounds: Rect,
  hostSize: IntSize,
  maxDropdownHeight: Dp,
  animState: FluidSelectAnimState,
  colors: FluidSelectColors,
  backdrop: GlassBackdropState,
  reducedMotion: Boolean,
  paneTitleText: String,
  onSelect: (FluidSelectOption<T>) -> Unit,
  onDismiss: () -> Unit,
) {
  val density = LocalDensity.current
  val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
  val gapPx = with(density) { FluidSelectDefaults.DropdownGap.toPx() }
  val marginPx = with(density) { FluidSelectDefaults.ScreenMargin.toPx() }
  val minWidthPx = with(density) { FluidSelectDefaults.MinDropdownWidth.toPx() }
  val maxDropdownHeightPx = with(density) { maxDropdownHeight.toPx() }
  val panelCornerPx = with(density) { FluidSelectDefaults.DropdownCornerRadius.toPx() }

  // Prima della prima misura usa l'intero budget `maxDropdownHeight` così nessuna opzione viene
  // tagliata da una stima troppo bassa; dopo la prima misura si adatta all'altezza reale del contenuto.
  var measuredContentHeightPx by remember(options.size) { mutableStateOf(0f) }
  val desiredHeightPx = if (measuredContentHeightPx > 0f) {
    min(measuredContentHeightPx, maxDropdownHeightPx)
  } else {
    maxDropdownHeightPx
  }

  val placement = remember(anchorBounds, hostSize, desiredHeightPx, gapPx, marginPx, minWidthPx, rtl) {
    fluidSelectPlacement(
      anchor = anchorBounds,
      hostSize = hostSize,
      desiredHeightPx = desiredHeightPx,
      gapPx = gapPx,
      marginPx = marginPx,
      minWidthPx = minWidthPx,
      rtl = rtl,
    )
  }

  val fullPanelH = if (measuredContentHeightPx > 0f) {
    min(measuredContentHeightPx, placement.maxHeightPx)
  } else {
    placement.maxHeightPx
  }

  // Aggiorna la geometria live nel motore fisico così la rilevazione di strappo/riaggancio usa misure reali.
  animState.liveAnchor = anchorBounds
  animState.livePlacement = placement
  animState.liveFullPanelHeightPx = fullPanelH
  animState.liveGapPx = gapPx
  animState.livePanelCornerPx = panelCornerPx
  animState.liveDensity = density.density

  // Palco ristretto che racchiude trigger + sag + recoil bilaterale + varco + tendina + margine ombra:
  // evita di ombreggiare l'intero schermo lasciando spazio su tutti i lati per il contraccolpo elastico.
  val panelOptics = remember { GlassDefaults.panelOptics(compact = true, overSharpPage = true) }
  val buttonOptics = remember { GlassDefaults.buttonOptics() }
  val shadowReachDp = remember(panelOptics) { glassTravelShadowReachDp(panelOptics) }
  val bleedPx = with(density) { max(FluidSelectMotion.StageBleedMin.value, shadowReachDp + 10f).dp.toPx() }
  val verticalRecoilAllowancePx = with(density) { 16.dp.toPx() }
  val horizontalRecoilAllowancePx = with(density) { 8.dp.toPx() }

  val finalPanelTop = if (placement.opensUpward) {
    anchorBounds.top - gapPx - fullPanelH
  } else {
    anchorBounds.bottom + gapPx
  }
  val unionLeft = min(anchorBounds.left, placement.leftPx) - horizontalRecoilAllowancePx
  val unionRight = max(anchorBounds.right, placement.leftPx + placement.widthPx) + horizontalRecoilAllowancePx
  val unionTop = min(anchorBounds.top, finalPanelTop) - verticalRecoilAllowancePx
  val unionBottom = max(anchorBounds.bottom, finalPanelTop + fullPanelH) + verticalRecoilAllowancePx

  val stageLeft = floor((unionLeft - bleedPx).coerceAtLeast(0f))
  val stageTop = floor((unionTop - bleedPx).coerceAtLeast(0f))
  val stageRight = ceil((unionRight + bleedPx).coerceAtMost(hostSize.width.toFloat()))
  val stageBottom = ceil((unionBottom + bleedPx).coerceAtMost(hostSize.height.toFloat()))
  val stageWidthPx = (stageRight - stageLeft).coerceAtLeast(1f)
  val stageHeightPx = (stageBottom - stageTop).coerceAtLeast(1f)

  val shapeCache = remember { SelectOverlayShapeCache() }
  val initialShape = remember(stageLeft, stageTop, reducedMotion) {
    shapeCache.shape(
      anchor = anchorBounds,
      placement = placement,
      fullPanelHeightPx = fullPanelH,
      gapPx = gapPx,
      panelCornerPx = panelCornerPx,
      density = density.density,
      open = 0f,
      bridge = 0f,
      recoil = 0f,
      closing = false,
      reducedMotion = reducedMotion,
      stageLeft = stageLeft,
      stageTop = stageTop,
    )
  }
  val physicsState = rememberFluidPhysicsState(initialShape.form())
  physicsState.driveByFrame(
    frame = {
      shapeCache.shape(
        anchor = anchorBounds,
        placement = placement,
        fullPanelHeightPx = fullPanelH,
        gapPx = gapPx,
        panelCornerPx = panelCornerPx,
        density = density.density,
        open = animState.openValue,
        bridge = animState.bridgeValue,
        recoil = animState.recoilValue,
        closing = animState.closing,
        reducedMotion = reducedMotion,
        stageLeft = stageLeft,
        stageTop = stageTop,
      )
    },
    progress = { animState.openValue.coerceIn(0f, 1f) },
  )

  val overlayInk = rememberGlassInk()
  val controlTint = GlassDefaults.controlTint()
  val panelTint = GlassDefaults.panelTint()
  val scrollState = rememberScrollState()
  val panelWidthInt = placement.widthPx.roundToInt().coerceAtLeast(1)
  val widthDp = with(density) { placement.widthPx.toDp() }
  val maxHeightDp = with(density) { placement.maxHeightPx.toDp() }
  val stageWidthDp = with(density) { stageWidthPx.toDp() }
  val stageHeightDp = with(density) { stageHeightPx.toDp() }
  val anchorWidthDp = with(density) { anchorBounds.width.toDp() }
  val anchorHeightDp = with(density) { anchorBounds.height.toDp() }

  Box(
    modifier = Modifier
      .fillMaxSize()
      // Chiusura pulita al tocco fuori dalla tendina (o sul trigger per richiudere).
      .pointerInput(onDismiss) {
        detectTapGestures { onDismiss() }
      },
  ) {
    // 1. UNICO campo SDF AGSL `GlassBody8` per trigger elastico + collo liquido smooth-minimum + tendina
    //    (fratello separato dal contenuto -> nessuna ricattura extra durante l'animazione delle righe).
    Box(
      modifier = Modifier
        .offset { IntOffset(stageLeft.roundToInt(), stageTop.roundToInt()) }
        .size(stageWidthDp, stageHeightDp)
        .fluidPhysicsSurfaceInked(
          state = physicsState,
          backdrop = backdrop,
          tint = panelTint,
          tintFrom = if (reducedMotion) null else controlTint,
          tintBlend = { animState.openValue.coerceIn(0f, 1f) },
          role = GlassRole.Floating,
          optics = panelOptics,
          opticsFrom = if (reducedMotion) null else buttonOptics,
          opticsBlend = { animState.openValue.coerceIn(0f, 1f) },
          intensity = { if (reducedMotion) animState.openValue.coerceIn(0f, 1f) else 1f },
          pressState = null,
          ink = overlayInk,
          planeJourney = false,
        ),
    )

    // 2. Specchio visivo del contenuto del trigger sopra la lastra 0 del campo SDF: segue il cedimento
    //    (`triggerSag`) e il contraccolpo elastico (`recoil`) del vetro; semantica nascosta per TalkBack.
    if (!reducedMotion) {
      Box(
        modifier = Modifier
          .offset { IntOffset(anchorBounds.left.roundToInt(), anchorBounds.top.roundToInt()) }
          .size(anchorWidthDp, anchorHeightDp)
          .graphicsLayer {
            val geo = fluidSelectFieldGeometry(
              anchor = anchorBounds,
              placement = placement,
              fullPanelHeightPx = fullPanelH,
              gapPx = gapPx,
              panelCornerPx = panelCornerPx,
              density = density.density,
              open = animState.openValue,
              bridge = animState.bridgeValue,
              recoil = animState.recoilValue,
              closing = animState.closing,
              reducedMotion = false,
            )
            translationY = geo.triggerOffsetYPx
            scaleX = geo.triggerScaleX
            scaleY = geo.triggerScaleY
          }
          .clearAndSetSemantics { hideFromAccessibility() },
      ) {
        GlassInkContent(overlayInk, colors.labelInk) {
          FluidSelectTriggerRowContent(
            text = triggerText,
            isPlaceholder = triggerIsPlaceholder,
            leadingIcon = triggerLeadingIcon,
            enabled = true,
            progress = { animState.openValue },
            colors = colors,
          )
        }
      }
    }

    // 3. Contenuto della tendina posato sopra la lastra 1: misurato a taglia finale stabile (zero reflow),
    //    con messa a fuoco morbida dopo lo strappo del collo e dissolvenza anticipata in chiusura (~120 ms).
    val panelClipShape = ContinuousCornerShape(FluidSelectDefaults.DropdownCornerRadius)
    Layout(
      modifier = Modifier
        .offset {
          val geo = fluidSelectFieldGeometry(
            anchor = anchorBounds,
            placement = placement,
            fullPanelHeightPx = fullPanelH,
            gapPx = gapPx,
            panelCornerPx = panelCornerPx,
            density = density.density,
            open = animState.openValue,
            bridge = animState.bridgeValue,
            recoil = animState.recoilValue,
            closing = animState.closing,
            reducedMotion = reducedMotion,
          )
          IntOffset(geo.panelRect.left.roundToInt(), geo.panelRect.top.roundToInt())
        }
        .clip(panelClipShape)
        // Intercetta i tocchi dentro il pannello così non scattano l'onDismiss dello sfondo.
        .pointerInput(Unit) {
          detectTapGestures { }
        }
        .semantics {
          isTraversalGroup = true
          paneTitle = paneTitleText
        },
      content = {
        Box(
          modifier = Modifier
            .width(widthDp)
            .heightIn(max = maxHeightDp),
        ) {
          GlassInkContent(overlayInk, colors.labelInk) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(FluidSelectDefaults.PanelPadding)
                .graphicsLayer {
                  val rawP = animState.openValue
                  val p = rawP.coerceIn(0f, 1f)
                  val contentAlpha = fluidSelectContentAlpha(
                    openProgress = p,
                    closeFade = animState.contentCloseFade.value,
                    closing = animState.closing,
                    reducedMotion = reducedMotion,
                  )
                  alpha = contentAlpha
                  if (!reducedMotion) {
                    val geo = fluidSelectFieldGeometry(
                      anchor = anchorBounds,
                      placement = placement,
                      fullPanelHeightPx = fullPanelH,
                      gapPx = gapPx,
                      panelCornerPx = panelCornerPx,
                      density = density.density,
                      open = rawP,
                      bridge = animState.bridgeValue,
                      recoil = animState.recoilValue,
                      closing = animState.closing,
                      reducedMotion = false,
                    )
                    val settleScale = (0.94f + 0.06f * selectSmoothstep(0.60f, 0.92f, p))
                      .coerceAtMost(geo.widthFraction.coerceIn(0.82f, 1f))
                    scaleX = settleScale
                    scaleY = settleScale
                    val slidePx = 4.dp.toPx() * (1f - selectSmoothstep(0.58f, 0.90f, p))
                    translationY = if (placement.opensUpward) slidePx else -slidePx
                    if (!animState.closing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                      val blurFactor = 1f - selectSmoothstep(0.62f, 0.90f, p)
                      val blurPx = FluidSelectMotion.OpenFocusBlurMaxDp.dp.toPx() * blurFactor
                      renderEffect = if (blurPx > 0.35f) {
                        BlurEffect(blurPx, blurPx, TileMode.Decal)
                      } else {
                        null
                      }
                    } else {
                      renderEffect = null
                    }
                  }
                },
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              options.forEachIndexed { index, option ->
                val isSelected = selected != null && option.value == selected
                var rowTopPx by remember(index) { mutableStateOf(0f) }
                var rowBottomPx by remember(index) { mutableStateOf(0f) }

                FluidSelectOptionRow(
                  option = option,
                  isSelected = isSelected,
                  colors = colors,
                  interactive = !animState.closing,
                  modifier = Modifier
                    .onGloballyPositioned { coords ->
                      val top = coords.positionInParent().y
                      rowTopPx = top
                      rowBottomPx = top + coords.size.height
                    }
                    .graphicsLayer {
                      val geo = fluidSelectFieldGeometry(
                        anchor = anchorBounds,
                        placement = placement,
                        fullPanelHeightPx = fullPanelH,
                        gapPx = gapPx,
                        panelCornerPx = panelCornerPx,
                        density = density.density,
                        open = animState.openValue,
                        bridge = animState.bridgeValue,
                        recoil = animState.recoilValue,
                        closing = animState.closing,
                        reducedMotion = reducedMotion,
                      )
                      alpha = fluidSelectRowVisibility(
                        rowTopPx = rowTopPx,
                        rowBottomPx = rowBottomPx,
                        visiblePanelHeightPx = geo.panelRect.height,
                        fullPanelHeightPx = fullPanelH,
                        opensUpward = placement.opensUpward,
                        baseContentAlpha = 1f,
                        reducedMotion = reducedMotion,
                      )
                    },
                  onClick = { onSelect(option) },
                )
              }
            }
          }
        }
      },
    ) { measurables, _ ->
      val childConstraints = Constraints(
        minWidth = panelWidthInt,
        maxWidth = panelWidthInt,
        minHeight = 0,
        maxHeight = placement.maxHeightPx.roundToInt().coerceAtLeast(1),
      )
      val placeable = measurables.first().measure(childConstraints)
      val fullHeight = placeable.height.toFloat()
      if (measuredContentHeightPx != fullHeight) {
        measuredContentHeightPx = fullHeight
      }
      val geo = fluidSelectFieldGeometry(
        anchor = anchorBounds,
        placement = placement,
        fullPanelHeightPx = fullHeight,
        gapPx = gapPx,
        panelCornerPx = panelCornerPx,
        density = density.density,
        open = animState.openValue,
        bridge = animState.bridgeValue,
        recoil = animState.recoilValue,
        closing = animState.closing,
        reducedMotion = reducedMotion,
      )
      val liveW = geo.panelRect.width.roundToInt().coerceIn(1, placeable.width.coerceAtLeast(1))
      val liveH = geo.panelRect.height.roundToInt().coerceIn(1, placeable.height.coerceAtLeast(1))

      layout(liveW, liveH) {
        val placeX = (liveW - placeable.width) / 2
        val placeY = if (placement.opensUpward) liveH - placeable.height else 0
        placeable.place(placeX, placeY)
      }
    }
  }
}

@Composable
private fun <T> FluidSelectOptionRow(
  option: FluidSelectOption<T>,
  isSelected: Boolean,
  colors: FluidSelectColors,
  interactive: Boolean,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  val rowShape = ContinuousCornerShape(FluidSelectDefaults.OptionCornerRadius)
  val liveInk = LocalContentColor.current
  val titleColor = when {
    !option.enabled -> colors.disabledInk
    isSelected -> colors.selectedAccentInk
    else -> liveInk
  }
  val supportingColor = if (option.enabled) liveInk.copy(alpha = 0.72f) else colors.disabledInk
  val iconTint = when {
    !option.enabled -> colors.disabledInk
    isSelected -> colors.selectedAccentInk
    else -> liveInk.copy(alpha = 0.75f)
  }

  Row(
    modifier = modifier
      .fillMaxWidth()
      .defaultMinSize(minHeight = FluidSelectDefaults.OptionMinHeight)
      .clip(rowShape)
      .then(
        if (isSelected) {
          Modifier.background(colors.selectedPillFill)
        } else {
          Modifier
        },
      )
      .semantics(mergeDescendants = true) {
        role = Role.RadioButton
        selected = isSelected
        if (!option.enabled) disabled()
      }
      .clickable(enabled = option.enabled && interactive, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (option.icon != null) {
      Icon(
        imageVector = option.icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(20.dp),
      )
    }

    Column(
      modifier = Modifier.weight(1f),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = option.label,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
        color = titleColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (!option.supportingText.isNullOrBlank()) {
        Text(
          text = option.supportingText,
          style = MaterialTheme.typography.bodySmall,
          color = supportingColor,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    if (isSelected) {
      Icon(
        imageVector = FluidIcons.Check,
        contentDescription = null,
        tint = colors.selectedAccentInk,
        modifier = Modifier.size(18.dp),
      )
    } else {
      Spacer(Modifier.width(18.dp))
    }
  }
}

private fun selectLerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun selectSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
  if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
  val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
  return t * t * (3f - 2f * t)
}
