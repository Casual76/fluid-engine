package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidDropWarp
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.FluidPhysicsState
import dev.antigravity.fluidengine.ui.fluidphysics.LocalFluidPhysicsLiquid
import dev.antigravity.fluidengine.ui.fluidphysics.dropRestSlab
import dev.antigravity.fluidengine.ui.glass.backdrop.GlassFrameDiagnostics
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmFamily
import dev.antigravity.fluidengine.ui.glass.field.GlassWarmUp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Il viaggio di un menu (3.0): l'ancora che diventa il pannello e il pannello che torna ancora.
 *
 * Le funzioni pure del viaggio — finestre di opacita', mappa del contenuto verso la sagoma, gonfiore
 * dell'oltrepasso, il rettangolo del tasto premuto, le misure e il posto del pannello — stanno qui
 * perche' sono le parti che si sbagliano senza che nessuno se ne accorga (un numero sbagliato di un
 * decimo e' un menu che "non sembra giusto") e si possono inchiodare in JVM, senza un frame clock.
 *
 * Accanto, i due pezzi con stato che i due host condividono (fase 7): [FluidMenuAnchor], l'ancora che
 * si nasconde e passa il dito, e [FluidMenuJourney], il progresso con la sua molla che guida la
 * finestra di Fluid-physics. Un menu che nasce da un tasto, quello di una riga e quello di una barra
 * fanno lo stesso viaggio perche' e' lo stesso oggetto a farlo.
 */

/**
 * Il viaggio e le sue animazioni sono finiti. Solo chi ha chiesto la posa aspetta anche la coda della goccia.
 * Il congedo, la sostituzione del menu e l'annullamento della misura fermano questa lettura.
 */
internal suspend fun CompletableDeferred<Unit>.publishWhenMenuQuiet(
  stillOpening: () -> Boolean,
  glassQuiet: () -> Boolean,
) = coroutineScope {
  val pose = this@publishWhenMenuQuiet
  val settled = async(start = CoroutineStart.UNDISPATCHED) {
    snapshotFlow { !stillOpening() || glassQuiet() }.first { it }
  }
  try {
    select<Unit> {
      pose.onJoin { }
      settled.onAwait {
        if (stillOpening()) pose.complete(Unit)
      }
    }
  } finally {
    settled.cancel()
  }
}

// --- Finestre di opacita' -------------------------------------------------------------

/**
 * L'opacita' del CONTENUTO del pannello (le voci) e della goccia, al progresso [p] del viaggio.
 *
 * **Il contenuto sta dentro il vetro formato, mai sopra il vetro che si forma** (3.0, il vetro
 * liquido). In apertura le voci arrivano mentre il corpo si forma (da 0,4 a 0,75; fino alla 3.0.3 da
 * 0,55 a 0,9, e il menu sembrava aprirsi lento), ritagliate dentro di lui; in
 * chiusura se ne vanno PER PRIME (da 0,94 a 0,62, una sessantina di millisecondi con la molla del
 * ritorno), attaccate al corpo e rimpicciolite verso l'ancora, e il liquido si ritira vuoto. Prima la
 * chiusura le teneva leggibili fino a 0,12 mentre il pannello si ritirava: la scala del contenuto,
 * fermata a 0,72, non stava piu' dentro una sagoma che scendeva verso il 25% — le scritte uscivano dal
 * vetro e galleggiavano sulla pagina mezze trasparenti. Era "il testo che se ne va in modo strano".
 *
 * Due finestre e non una perche' un viaggio puo' essere invertito a meta': [closing] sceglie la
 * finestra del verso in cui si sta andando, e la stessa p da' due opacita' diverse nei due versi —
 * voluto, e' la differenza fra il tasto che si apre e quello che si chiude.
 *
 * Lineare e fermata ai capi. [p] oltre 1 (l'oltrepasso della molla) e sotto 0 non cambiano niente.
 */
internal fun fluidMenuContentAlpha(p: Float, closing: Boolean): Float =
  if (closing) {
    unitRamp(p, FluidMotion.LiquidContentCloseFrom, FluidMotion.LiquidContentCloseTo)
  } else {
    unitRamp(p, FluidMotion.LiquidContentOpenFrom, FluidMotion.LiquidContentOpenTo)
  }

/**
 * L'opacita' della FACCIA dell'ancora (l'icona o l'etichetta del tasto) al progresso [p]: piena alla
 * partenza, spenta da [FluidMotion.MenuFaceTo] in poi (la finestra `Outgoing` di Fluid-physics). La
 * faccia se ne va nella prima parte del viaggio perche' le voci arrivano nella seconda, e i due
 * testi non devono mai essere leggibili insieme.
 */
internal fun fluidMenuFaceAlpha(p: Float): Float = 1f - unitRamp(p, 0f, FluidMotion.MenuFaceTo)

/**
 * Quanto del materiale del PANNELLO e' gia' sulla sagoma al progresso [p]: 0 e' il materiale
 * dell'ancora, 1 quello del pannello. Una smoothstep che arriva a 1 al 60% del viaggio: la sagoma
 * cambia pelle mentre viaggia, e a pannello quasi arrivato la pelle e' gia' quella finale — niente
 * gradino di luminosita' quando il viaggio si posa, che e' dove l'occhio guarda.
 */
internal fun fluidMenuMaterialBlend(p: Float): Float {
  val x = unitRamp(p, 0f, MaterialArrivesAt)
  return x * x * (3f - 2f * x)
}

/** A questo punto del viaggio la sagoma ha gia' il materiale del pannello. */
internal const val MaterialArrivesAt = 0.6f

/** 0 fino a [from], 1 da [to] in poi, lineare in mezzo. */
private fun unitRamp(p: Float, from: Float, to: Float): Float = ((p - from) / (to - from)).coerceIn(0f, 1f)

private fun smoothMenuRamp(x: Float): Float = x * x * (3f - 2f * x)

/** Il clock resta lineare: i bordi del vetro e l'inchiostro hanno tempi propri. */
internal fun fluidMenuReturnSpec(millis: Int = FluidMotion.MenuReturnMillis) =
  tween<Float>(millis, easing = LinearEasing)

internal fun fluidMenuReturnFocusSpec(from: Float) =
  tween<Float>((FluidMotion.MenuReturnFocusMillis * from).roundToInt(), easing = Easing {
    val left = 1f - it
    1f - left * left * left
  })

internal fun fluidMenuReturnInkSpec(from: Float) =
  tween<Float>((FluidMotion.MenuReturnInkMillis * from).roundToInt(), easing = Easing {
    val left = 1f - it
    1f - left * left
  })

/**
 * R4 B1 (a): il margine lontano cede per primo, la parte vicina resta sopra la sorgente e raccoglie
 * la bolla. La bolla conserva volume fin quasi all'arrivo, anche quando torna una capsula larga.
 *
 * Con [wrapSource] la bolla e' la sorgente gonfiata dello stesso margine su tutti i lati, e non un tondo sul suo lato corto: per
 * un tasto quadrato e' lo stesso tondo, per la capsula del gruppo una pillola che la avvolge, e il vetro ci si posa sopra come
 * la goccia di B1 (a) sul tasto (f9191–f9194). Col tondo la capsula tornava da una pillola piu' stretta delle sue icone, vuota,
 * e poi in un passo la capsula larga con i glifi (S4g, NO 3: scuro f0131 → f0132, chiaro f0058 → f0059).
 */
internal fun fluidMenuReturnSlab(
  source: FluidForm.Slab,
  panel: FluidForm.Slab,
  progress: Float,
  wrapSource: Boolean = false,
): FluidForm.Slab {
  if (progress >= 1f) return panel
  if (progress <= 0f) return source
  val t = 1f - progress
  val frame = panel.frame
  val home = source.frame
  val up = home.center.y >= frame.center.y
  val held = Rect(
    left = frame.left + (home.center.x - frame.left) * FluidMotion.MenuReturnWidthHold,
    top = frame.top + frame.height * if (up) FluidMotion.MenuReturnFarEdge else -FluidMotion.MenuReturnNearEdge,
    right = frame.right + (home.center.x - frame.right) * FluidMotion.MenuReturnWidthHold,
    bottom = frame.bottom + frame.height * if (up) FluidMotion.MenuReturnNearEdge else -FluidMotion.MenuReturnFarEdge,
  )
  val diameter = home.minDimension * FluidMotion.MenuReturnBubbleSize
  val lift = home.minDimension * FluidMotion.MenuReturnBubbleLift * if (up) -1f else 1f
  val center = home.center + Offset(0f, lift)
  val bubble = if (wrapSource && abs(home.width - home.height) > 0.5f) {
    val grow = diameter - home.minDimension
    val size = Size(home.width + grow, home.height + grow)
    FluidForm.Slab(Rect(center - Offset(size.width / 2f, size.height / 2f), size), FluidCornerRadii.all(size.minDimension / 2f))
  } else {
    FluidForm.Slab(
      Rect(center - Offset(diameter / 2f, diameter / 2f), Size(diameter, diameter)),
      FluidCornerRadii.all(diameter / 2f),
    )
  }
  val shoulder = panel.copy(frame = held)
  return when {
    t < FluidMotion.MenuReturnHold -> {
      val give = t / FluidMotion.MenuReturnHold
      panel.copy(frame = lerp(frame, held, give * give))
    }
    t < FluidMotion.MenuReturnBubble -> {
      val fall = smoothMenuRamp(unitRamp(t, FluidMotion.MenuReturnHold, FluidMotion.MenuReturnBubble))
      dropRestSlab(shoulder, bubble, fall, 0f, 0f)
    }
    else -> {
      val land = smoothMenuRamp(unitRamp(t, FluidMotion.MenuReturnBubble, 1f))
      dropRestSlab(bubble, source, land, 0f, 0f)
    }
  }
}

/** Le icone ricompaiono mentre la bolla si riposa sulla sorgente, dopo la scomparsa delle voci. */
internal fun fluidMenuReturnFaceProgress(progress: Float): Float =
  1f - unitRamp(1f - progress, FluidMotion.MenuReturnBubble, 1f)

/** Il contorno di ritorno disegna la bolla della posa, senza una seconda coda che ritardi la staffetta. */
@Composable
internal fun FluidMenuReturnSurface(controlledReturn: Boolean, surface: @Composable () -> Modifier) {
  CompositionLocalProvider(LocalFluidPhysicsLiquid provides (LocalFluidPhysicsLiquid.current && !controlledReturn)) {
    Box(surface())
  }
}

internal fun fluidMenuOpeningOvershoot(
  slab: FluidForm.Slab,
  panel: Rect,
  source: Rect,
  millis: Float,
  widthRoom: Float,
): FluidForm.Slab {
  val peak = FluidMotion.MenuOvershootPeakMillis.toFloat()
  val rise = smoothMenuRamp(unitRamp(millis, FluidMotion.MenuOvershootStartMillis.toFloat(), peak))
  if (rise == 0f || millis >= FluidMotion.MenuOvershootEndMillis) return slab
  val width = rise * (1f - smoothMenuRamp(unitRamp(millis, peak, FluidMotion.MenuOvershootWidthEndMillis.toFloat())))
  val height = rise * (1f - smoothMenuRamp(unitRamp(millis, peak, FluidMotion.MenuOvershootEndMillis.toFloat())))
  val dx = panel.width * min(widthRoom, FluidMotion.MenuOvershootWidth) * width / 2f
  val dy = panel.height * FluidMotion.MenuOvershootFarEdge * height
  val up = source.center.y >= panel.center.y
  val r = slab.frame
  return slab.copy(frame = Rect(r.left - dx, r.top - if (up) dy else 0f, r.right + dx, r.bottom + if (up) 0f else dy))
}

// --- La mappa del contenuto ----------------------------------------------------------

/**
 * Dove sta il contenuto del pannello mentre la sagoma viaggia: una traslazione e UNA scala uniforme,
 * mai due scale (un contenuto stirato e' il testo schiacciato del design rigettato del 1.8.x).
 */
internal data class FluidMenuContentMap(val translation: Offset, val scale: Float) {
  companion object {
    /** Il contenuto dov'e': a viaggio finito, o per una geometria che non si sa mappare. */
    val Identity = FluidMenuContentMap(Offset.Zero, 1f)
  }
}

/**
 * Dove cade nella geometria a riposo del pannello [panel] un punto [root] dello schermo, quando le voci si disegnano con
 * [map] (un `graphicsLayer` grande quanto il pannello, scalato attorno al suo centro e traslato): l'inversa della mappa. Serve
 * al dito che sceglie mentre il menu nasce (`FluidMenuSelection.pointerMap`): la voce che si vede staccata col corpo o
 * rimpicciolita nella goccia e' quella che si sceglie. Identita' per la mappa identita' o una scala degenere.
 */
internal fun fluidMenuPointerAtRest(root: Offset, panel: Rect, map: FluidMenuContentMap): Offset {
  if (map == FluidMenuContentMap.Identity || !(map.scale > 0.0001f)) return root
  val c = panel.center
  return Offset(
    c.x + (root.x - map.translation.x - c.x) / map.scale,
    c.y + (root.y - map.translation.y - c.y) / map.scale,
  )
}

/**
 * La mappa che porta il contenuto, posato alla taglia della posa finale ([target]), sulla sagoma di
 * questo istante ([current]): traslato sul centro corrente e scalato di quanto la sagoma e' piu'
 * piccola o grande del traguardo. E' la regola di `fluidPhysicsContent` (Incoming), che viaggia con
 * la superficie invece di aspettarla: senza, il testo sta fermo mentre il pannello gli cresce sotto
 * — la "tendina tirata su un cartello gia' scritto".
 *
 * La scala e' il rapporto dei lati CORTI, fermata fra [minScale] e [maxScale] (0,72 e 1,12): sotto, le
 * voci diventerebbero un puntino che nessuna opacita' giustifica; sopra, l'oltrepasso gonfierebbe
 * una riga larga fuori dal pannello.
 *
 * Identita' se uno dei due rettangoli e' degenere: meglio il contenuto fermo che un NaN nel layer.
 * Vale per le voci e per la goccia, che e' dello stesso contenuto.
 */
internal fun fluidMenuContentMap(
  target: Rect,
  current: Rect,
  minScale: Float = 0.72f,
  maxScale: Float = 1.12f,
): FluidMenuContentMap {
  if (target.minDimension <= 0f || current.minDimension <= 0f) return FluidMenuContentMap.Identity
  return FluidMenuContentMap(
    translation = current.center - target.center,
    scale = (current.minDimension / target.minDimension).coerceIn(minScale, maxScale),
  )
}

/**
 * La mappa delle voci di un menu di vetro liquido (3.0): traslate sulla sagoma a riposo di adesso
 * (spostata con la goccia: [current]), e scalate "di poco verso l'ancora" con la loro opacita' —
 * `0,86 + 0,14 · alpha`, [FluidMotion.LiquidContentMinScale] — non un menu in miniatura che
 * rimpicciolisce col corpo. Dove il corpo e' piu' piccolo del contenuto lo ritaglia (`travelClip`).
 */
internal fun fluidMenuLiquidContentMap(target: Rect, current: Rect, alpha: Float): FluidMenuContentMap {
  if (target.minDimension <= 0f || current.minDimension <= 0f) return FluidMenuContentMap.Identity
  val a = alpha.coerceIn(0f, 1f)
  return FluidMenuContentMap(
    translation = current.center - target.center,
    scale = FluidMotion.LiquidContentMinScale + (1f - FluidMotion.LiquidContentMinScale) * a,
  )
}

/** La sagoma seme si raccoglie sul posto, poi risale verso il punto da cui si apre la nuova forma. */
internal fun fluidMenuJourneySeed(
  source: Rect,
  trigger: Offset,
  expansionOrigin: Offset,
  progress: Float,
  grouped: Boolean,
): Rect {
  val gather = unitRamp(progress, 0f, FluidMotion.MenuGatherEnd)
  val travel = unitRamp(progress, FluidMotion.MenuGatherEnd, FluidMotion.MenuTravelEnd)
  val diameter = source.minDimension * FluidMotion.MenuSeedDiameterFraction
  val gatheredWidth = if (grouped) source.width * FluidMotion.MenuGroupGatherWidth else diameter
  val width = if (travel == 0f) {
    source.width + (gatheredWidth - source.width) * gather
  } else {
    gatheredWidth + (diameter - gatheredWidth) * travel
  }
  val height = source.height + (diameter - source.height) * (gather * 0.25f + travel * 0.75f)
  val center = androidx.compose.ui.geometry.lerp(source.center, expansionOrigin, travel) +
    (source.center - trigger) * (FluidMotion.MenuGroupTravelBias * travel * (1f - travel) * 4f)
  return Rect(center - Offset(width / 2f, height / 2f), Size(width, height))
}

/** Progresso del solo allargamento. Gli oltrepassi mantengono il guadagno della molla esistente. */
internal fun fluidMenuExpansionProgress(progress: Float): Float =
  if (progress in 0f..1f) unitRamp(progress, FluidMotion.MenuExpandStart, 1f) else progress

/** Dal tasto: raccolta sul posto, risalita con la bolla già in espansione, raccordo al pannello. */
internal fun fluidMenuButtonTravel(
  source: Rect,
  panel: Rect,
  panelRadius: Float,
  expansionOrigin: Offset,
  progress: Float,
): FluidForm.Slab {
  if (progress >= 1f) return FluidForm.Slab(panel, FluidCornerRadii.all(panelRadius))
  val gathered = FluidMotion.MenuSeedDiameterFraction
  val gathering = unitRamp(progress, 0f, FluidMotion.MenuButtonGatherEnd)
  val rise = unitRamp(progress, FluidMotion.MenuButtonGatherEnd, FluidMotion.MenuButtonFirstRise)
  val bloom = unitRamp(progress, FluidMotion.MenuButtonFirstRise, FluidMotion.MenuButtonBloom)
  val bubble = unitRamp(progress, FluidMotion.MenuButtonBloom, FluidMotion.MenuButtonBubble)
  val fill = unitRamp(progress, FluidMotion.MenuButtonBubble, FluidMotion.MenuButtonPanel)
  val finish = unitRamp(progress, FluidMotion.MenuButtonPanel, 1f)
  val rounding = unitRamp(progress, FluidMotion.MenuButtonRoundnessEnd, 1f)
  // Il bersaglio si allarga già nella prima risalita. Il bordo della goccia lo raggiunge in ritardo.
  val growthX = 0.46f * rise + 0.62f * bloom - 0.04f * (bubble + fill)
  val growthY = 0.43f * rise + 0.65f * bloom - 0.04f * (bubble + fill)
  val startWidth = source.width * (1f - (1f - gathered) * gathering)
  val startHeight = source.height * (1f - (1f - gathered) * gathering)
  val width = startWidth + (panel.width - startWidth) * growthX
  val height = startHeight + (panel.height - startHeight) * growthY
  val toward = expansionOrigin - source.center
  val center = source.center + Offset(
    toward.x * (0.325f * rise + 0.66f * bloom - 0.10f * bubble + 0.215f * fill - 0.10f * finish),
    toward.y * (0.49f * rise + 0.67f * bloom - 0.01f * (bubble + fill) - 0.14f * finish),
  ) + (panel.center - expansionOrigin) * fill
  val half = min(width, height) / 2f
  val rounded = half * (1f - 0.24f * unitRamp(progress, 0.58f, 0.88f))
  val radius = rounded + (panelRadius.coerceAtMost(half) - rounded) * rounding
  val rect = Rect(center - Offset(width / 2f, height / 2f), Size(width, height))
  return FluidForm.Slab(rect, FluidCornerRadii.all(radius))
}

internal fun fluidMenuLensMap(
  target: Rect,
  content: Rect,
  button: Boolean = false,
  progress: Float = 0f,
  focus: Float = 1f,
  /**
   * Il congedo di un menu dal tasto nato come Apple: l'ingrandimento cresce mentre la goccia si stringe, come in B1 (a)
   * (a 33 ms le voci sono ancora alla loro misura, a ~100 ms a 1,35×), e non segue la messa a fuoco che torna.
   */
  returning: Boolean = false,
  /**
   * M6b: dove si posa il ritaglio [content] a vetro fermo (la sagoma a riposo della goccia, `FluidMenuJourney.to`). Di serie
   * [target]; nel layer [target] e' il pannello posato all'intero, la goccia si posa su quello vero.
   */
  rest: Rect = target,
): FluidMenuContentMap {
  if (content.isEmpty || target.isEmpty) return FluidMenuContentMap.Identity
  // M6b: a vetro quasi posato il ritaglio della goccia ([content]) e' a meno di un pixel dalla sua posa, e quando la goccia si
  // posa sparisce: la mappa passava in un fotogramma da quella del ritaglio all'identita'. In piu' il pannello delle voci
  // ([target]) e' posato all'intero e la goccia no: fino alla posa le voci stavano spostate della frazione di pixel del
  // pannello, poi ci tornavano di colpo. Sul Tab S9 le scritte di «Ordina», della stella e dei puntini si spostavano di una
  // frazione di pixel tutte insieme a ~600–650 ms, a vetro fermo. Sotto un pixel di scarto dalla posa la parte del ritaglio
  // sfuma nell'identita' ([FluidMenuLensRestPx]): quando la goccia si posa (al piu' [FluidMotion.DropRestPx] di scarto) la
  // mappa e' gia' l'identita', e non c'e' piu' niente da saltare.
  val off = max(
    max(abs(content.left - rest.left), abs(content.top - rest.top)),
    max(abs(content.right - rest.right), abs(content.bottom - rest.bottom)),
  )
  val keep = smoothMenuRamp(unitRamp(off, FluidMotion.DropRestPx, FluidMenuLensRestPx))
  val fitted = 1f + (min(content.width / target.width, content.height / target.height).coerceIn(0.04f, 1f) - 1f) * keep
  val zoom = when {
    !button -> 0f
    returning -> unitRamp(1f - progress, MenuReturnZoomFrom, MenuReturnZoomTo)
    else -> unitRamp(progress, FluidMotion.MenuButtonGatherEnd, FluidMotion.MenuButtonFirstRise) *
      (1f - unitRamp(focus, 0.37f, 0.63f))
  }
  val extra = (FluidMotion.MenuButtonLensMagnification - fitted) * zoom
  // Mentre il bordo ritaglia le righe estreme, il centro dell'inchiostro resta nella bolla.
  val inset = Offset(target.width * FluidMotion.MenuButtonLensInkPivot * extra, 0f)
  return FluidMenuContentMap((content.center - target.center) * keep + inset, fitted + extra)
}

/**
 * M6b: sotto questo scarto, in pixel, fra il ritaglio della goccia e il pannello, la mappa delle voci comincia a sfumare
 * nell'identita' ([fluidMenuLensMap]); a [FluidMotion.DropRestPx] (dove la goccia si posa) lo e' del tutto.
 */
internal const val FluidMenuLensRestPx = 1f

/**
 * Il progresso del ritaglio delle voci durante la nascita ([FluidMenuJourney.clipProgress]): [progress], o
 * [FluidMenuBirthClipCeiling] se il vetro disegnato [glass] non contiene il pannello [panel] (con [FluidMenuBirthClipSlackPx] di
 * tolleranza). Sotto 1 `travelClipIn` ritaglia sulla sagoma anche senza la goccia, e la lente mette le voci nel vetro che si vede.
 */
internal fun fluidMenuBirthClipProgress(progress: Float, glass: Rect, panel: Rect): Float {
  val s = FluidMenuBirthClipSlackPx
  val holds = glass.left <= panel.left + s && glass.top <= panel.top + s && glass.right >= panel.right - s &&
    glass.bottom >= panel.bottom - s
  return if (holds) progress else min(progress, FluidMenuBirthClipCeiling)
}

/** Sotto 1: [FluidPhysicsState.travelClipIn] da' la sagoma. */
internal const val FluidMenuBirthClipCeiling: Float = 0.999f

/** Il mezzo pixel del pannello posato all'intero, e l'arrotondamento della sagoma a riposo. */
internal const val FluidMenuBirthClipSlackPx: Float = 1f

/**
 * Il menu tirato dal gesto Indietro ([pull], 0..1) verso la sorgente [source] (S4f, NO 5; S4g-quater, f): la sagoma del primo
 * tratto del congedo ([fluidMenuReturnSlab]: il bordo lontano cede, il vicino resta sulla sorgente, i fianchi stringono verso
 * di lei), proporzionale al gesto addolcito. Le voci restano leggibili; al rilascio il menu si chiude da li', a gesto annullato
 * torna al pannello.
 *
 * Il bordo lontano cede di [FluidMenuBackPullFarEdge] dell'altezza, ma almeno di [minFarPx] ([FluidMenuBackPullMinFarDp]) e al
 * piu' di [FluidMenuBackPullMaxFar]. Fino a S4g-ter il tiro era il ritorno stesso fino a 0,32 del cammino: la prima parte del
 * congedo, che parte col quadrato del tempo, e un bordo in proporzione all'altezza. Sul Tab S9 il gesto dal bordo di 397 px
 * arriva a ~0,4: il bordo lontano saliva del 5-6% (22 px sulla riga, 27 su «Altro»), e sui pannelli corti del tondo (229 px) e
 * della foto di ~10 px, a vista fermi (S4g-ter, prova 34).
 */
internal fun fluidMenuBackPullSlab(source: Rect, panel: FluidForm.Slab, pull: Float, minFarPx: Float = 0f): FluidForm.Slab {
  val p = pull.coerceIn(0f, 1f)
  if (p <= 0f) return panel
  val eased = 1f - (1f - p) * (1f - p)
  val frame = panel.frame
  val up = source.center.y >= frame.center.y
  val far = min(max(frame.height * FluidMenuBackPullFarEdge, minFarPx), frame.height * FluidMenuBackPullMaxFar) * eased
  val near = frame.height * FluidMotion.MenuReturnNearEdge * eased
  val side = FluidMotion.MenuReturnWidthHold * eased
  return panel.copy(
    frame = Rect(
      left = frame.left + (source.center.x - frame.left) * side,
      top = if (up) frame.top + far else frame.top - near,
      right = frame.right + (source.center.x - frame.right) * side,
      bottom = if (up) frame.bottom + near else frame.bottom - far,
    ),
  )
}

/** Di quanto cede il bordo lontano a gesto pieno, in frazioni dell'altezza: quanto nel primo tratto del congedo e poco piu'. */
internal const val FluidMenuBackPullFarEdge = 0.13f

/**
 * Il minimo di cui cede il bordo lontano a gesto pieno, in dp: sul Tab S9 il gesto arriva a ~0,4 (0,64 addolcito), e 24 dp
 * danno ~33 px al tondo, vicino ai ~37 della riga e di «Altro», che hanno un pannello alto il doppio.
 */
internal const val FluidMenuBackPullMinFarDp = 24f

/** Al piu' questa parte dell'altezza: un pannello di due voci resta un menu. */
internal const val FluidMenuBackPullMaxFar = 0.3f

/**
 * Dove cresce l'ingrandimento delle voci al congedo del menu dal tasto nato come Apple, in frazioni del ritorno (233 ms):
 * da 33 ms (0,14) a ~117 ms (0,5). B1 (a): f9188 alla misura, f9189 a ~1,15×, f9190 a ~1,35×.
 */
private const val MenuReturnZoomFrom = 0.14f
private const val MenuReturnZoomTo = 0.5f

internal fun fluidMenuLensAlpha(focus: Float): Float =
  FluidMotion.MenuContentFirstAlpha + (1f - FluidMotion.MenuContentFirstAlpha) * unitRamp(focus, 0f, FluidMotion.MenuContentInkFull)

internal fun fluidMenuLensBlurDp(focus: Float): Float =
  FluidMotion.MenuContentMaxBlurDp * (1f - focus.coerceIn(0f, 1f)).let { it * it }

internal fun fluidMenuLensStrength(focus: Float): Float =
  1f - unitRamp(focus, FluidMotion.MenuContentFieldFade, FluidMotion.MenuContentFieldEnd)

internal fun fluidMenuSpotAmount(progress: Float): Float =
  FluidMotion.MenuSpotPeak * unitRamp(progress, FluidMotion.MenuSpotStart, FluidMotion.MenuSpotCrest) *
    (1f - unitRamp(progress, FluidMotion.MenuSpotCrest, FluidMotion.MenuSpotEnd))

/** Punto di luce in viaggio sui menu Liquid, acceso di serie. */
val LocalFluidMenuPointOfLight = androidx.compose.runtime.compositionLocalOf { true }

internal fun fluidMenuSpotCenter(body: Rect, source: Offset, destination: Offset): Offset {
  val travel = destination - source
  val length = travel.getDistance()
  val direction = if (length > 0f) travel / length else Offset(0f, -1f)
  return body.center + direction * (body.minDimension * FluidMotion.MenuSpotSide)
}

@androidx.compose.runtime.Composable
internal fun fluidMenuUsesField(): Boolean {
  val requested = LocalFluidGlassModel.current
  val available = remember(requested) {
    requested == FluidGlassModel.Liquid &&
      dev.antigravity.fluidengine.ui.glass.backdrop.isRuntimeShaderSupported() &&
      dev.antigravity.fluidengine.ui.fluidphysics.physicsLiquidShadersHealthy()
  }
  if (available) {
    val view = LocalView.current
    DisposableEffect(view) {
      GlassWarmUp.request(GlassWarmFamily.MenuContent, view)
      onDispose {}
    }
  }
  return available
}

/**
 * Il gonfiore della goccia oltre il pannello (3.0): uniforme, [FluidMotion.DropInflationGain] per
 * unita' d'oltrepasso, e sui fianchi mai oltre quanto lo spazio fra il pannello e il margine minimo
 * ([edgeMinPx]) consente al picco della molla ([FluidMotion.DropPeakOvershoot]).
 */
internal fun fluidDropInflation(paneW: Float, availW: Float, edgeMinPx: Float): FluidMenuInflation {
  if (paneW <= 0f) return FluidMenuInflation.None
  val gain = FluidMotion.DropInflationGain
  val room = ((availW - 2f * edgeMinPx - paneW).coerceAtLeast(0f) / paneW) / FluidMotion.DropPeakOvershoot
  return FluidMenuInflation(x = min(gain, room), y = gain, widthRoom = room * FluidMotion.DropPeakOvershoot)
}

// --- Il gonfiore dell'oltrepasso -------------------------------------------------------

/** Il gonfiore dell'oltrepasso per asse: la frazione di crescita per unita' di (progress − 1). */
internal data class FluidMenuInflation(val x: Float, val y: Float, val widthRoom: Float = 0f) {
  companion object {
    val None = FluidMenuInflation(0f, 0f)
  }
}

/**
 * Il gonfiore con cui la sagoma oltrepassa il pannello (`overshootInflationX/Y` di
 * `driveExternally`). Estratto da `FluidGlassModal.kt` (la finestra dei pop-up), dove era scritto in
 * linea, perche' il menu del morph, il menu contestuale e l'avviso hanno lo stesso bisogno e non
 * possono avere tre copie di un'aritmetica che si tara a occhio.
 *
 * - **Y**: la molla e' GRANDE QUANTO IL VIAGGIO. Un pannello alto arriva con piu' slancio di un
 *   biglietto, quindi il gonfiore scala con l'altezza ([paneH]) rispetto a un'altezza di riferimento
 *   ([refHeightPx]), fermato fra 0,55 e 1,6, per [gain].
 * - **X**: lo schermo limita i fianchi, il fondo no. La X e' il minimo fra la Y e quanto spazio resta
 *   davvero fra il pannello e il margine minimo ([edgeMinPx]) su ogni lato, in frazione della
 *   larghezza, diviso per il picco atteso dell'oltrepasso ([peakOvershoot]): al picco il pannello
 *   non finisce a ridosso del bordo dello schermo, e la Y non perde vita per colpa dei fianchi.
 *
 * [availW] e' la larghezza disponibile (quella dello schermo o del contenitore che ospita la
 * finestra). Con una taglia non positiva non c'e' niente da gonfiare: [FluidMenuInflation.None].
 *
 * I default ([FluidMotion.MenuInflationGain], [FluidMotion.MenuPeakOvershoot]) sono quelli del menu;
 * il modale di prima passava 0,6 e 0,15 (la molla del morph, che oltrepassava di piu'), ed e' con
 * quei due numeri che un test confronta questa funzione con la sua formula originale.
 */
internal fun fluidMenuInflation(
  paneW: Float,
  paneH: Float,
  availW: Float,
  edgeMinPx: Float,
  refHeightPx: Float,
  gain: Float = FluidMotion.MenuInflationGain,
  peakOvershoot: Float = FluidMotion.MenuPeakOvershoot,
): FluidMenuInflation {
  if (paneW <= 0f || paneH <= 0f || refHeightPx <= 0f || peakOvershoot <= 0f) return FluidMenuInflation.None
  val y = gain * (paneH / refHeightPx).coerceIn(0.55f, 1.6f)
  val room = ((availW - 2f * edgeMinPx - paneW).coerceAtLeast(0f) / paneW) / peakOvershoot
  return FluidMenuInflation(x = min(y, room), y = y)
}

// --- Il tasto premuto -----------------------------------------------------------------

/**
 * Il rettangolo di un tasto mentre il dito lo preme: [rest] trasformato da [transform], come lo
 * trasforma il `layerBlock` di `glassControlSurface` (scala attorno al centro, poi la deriva).
 *
 * Si legge al click lungo, quando la pressione e' ancora ~1: e' da li' che la sagoma del menu parte.
 * Partire dal rettangolo a riposo voleva dire un primo fotogramma piu' piccolo del tasto che il dito
 * stava ancora gonfiando — un sussulto all'indietro proprio dove l'occhio guarda.
 */
internal fun fluidPressedBounds(rest: Rect, transform: FluidPressTransform): Rect {
  if (rest.width <= 0f || rest.height <= 0f || transform.isIdentity) return rest
  val cx = rest.center.x + transform.translationX
  val cy = rest.center.y + transform.translationY
  val hw = rest.width * transform.scaleX / 2f
  val hh = rest.height * transform.scaleY / 2f
  return Rect(cx - hw, cy - hh, cx + hw, cy + hh)
}

/**
 * Il segnaposto di partenza del viaggio di un menu che parte da un tasto (`FluidMenuJourney.install`): la
 * **taglia del tasto a riposo** ([rest]), centrata **dove il dito l'ha spinto** ([pressed]).
 *
 * Perché (F1B.3, sessione sul tablet dopo F1B.2): la geometria della partenza la da' la partenza viva
 * (`startFrame`, il tasto premuto che torna a riposo), e il segnaposto serve a riconoscere la corsa, a dire
 * da dove parte l'ancora della goccia (il suo centro) e da quale **materiale** parte il viaggio: il velo dei
 * grandi della superficie che viaggia parte da quello della forma di partenza (`PhysicsLargeVeil`, dal lato
 * corto del segnaposto). Il tasto premuto e' gonfiato dal dito (un tasto da 44 dp arriva a ~65), ma il suo
 * vetro prende il velo dai 44 dp del nodo: la scala della pressione e' un `graphicsLayer`. Col segnaposto
 * gonfiato, sul lato scuro la goccia nasceva con un terzo del velo dei grandi e il primo fotogramma del clic
 * lungo saltava di −10 livelli rispetto al tasto. Il centro resta quello del tasto premuto: l'ancora della
 * goccia non si sposta.
 *
 * Con un [rest] senza area (il tasto non ancora posato) resta [pressed], com'era.
 */
internal fun fluidMenuOriginFrame(rest: Rect, pressed: Rect): Rect {
  if (!(rest.width > 0f) || !(rest.height > 0f)) return pressed
  val c = pressed.center
  return Rect(c.x - rest.width / 2f, c.y - rest.height / 2f, c.x + rest.width / 2f, c.y + rest.height / 2f)
}

/** [fluidPressedBounds] con la pressione di adesso di [press]. Fuori dal disegno: e' un'istantanea. */
internal fun fluidPressedBounds(rest: Rect, press: FluidPressState, density: Float): Rect =
  // F7.35: la stessa tenuta dentro lo schermo del tasto disegnato, perche' il menu nasca da dove il tasto e' davvero.
  fluidPressedBounds(rest, press.pressTransform(rest.width, rest.height, density))

// --- Il pannello: misure e posto ----------------------------------------------------------

/**
 * Le misure del pannello di un menu, in pixel. UNA aritmetica per chi risolve il pannello (l'host,
 * prima ancora di comporlo, perche' l'apertura e' sincrona) e per chi lo disegna e ne fa il
 * hit-test: con due aritmetiche il dito sceglierebbe la riga sopra quella che vede.
 */
@Immutable
internal data class FluidMenuPanelMetrics(
  val widthPx: Float,
  val rowHeightPx: Float,
  val paddingPx: Float,
  val sectionGapPx: Float,
  val radiusPx: Float,
  val gapPx: Float,
  val marginPx: Float,
  val edgeMinPx: Float,
  val refHeightPx: Float,
)

/**
 * L'altezza di una riga di menu: `max(48 dp, lineHeight + 24 dp)`. Segue il font (al testo grande
 * la riga cresce invece di tagliare l'etichetta), e a 1× e' la riga di sempre.
 */
internal fun fluidMenuRowHeight(lineHeight: Dp): Dp = max(FluidMenuMinRowHeight.value, (lineHeight + 24.dp).value).dp

/**
 * Quanto e' largo il pannello di un menu per le sue voci (3.0.1): la misura di serie
 * ([FluidMenuPanelMetrics.widthPx], 252 dp) se ci stanno, altrimenti quanto serve alla voce piu' lunga —
 * etichetta, icona e spunta — fino a [FluidMenuPanelMaxWidth] e mai oltre lo schermo meno i margini.
 * Prima era sempre 252 dp, e una voce che porta il suo stato («Salta i silenzi oltre 12 s: spento»)
 * perdeva proprio lo stato nei puntini. Oltre il tetto i puntini restano: una riga di menu e' una riga.
 *
 * @param labelWidthsPx la larghezza di ogni etichetta, nel tipo delle voci.
 * @param hasIcon, hasCheck se qualche voce ha l'icona o la spunta (lo spazio vale per tutte, le colonne
 *   restano allineate).
 * @param hasLeading se qualche voce ha il segno a inizio riga (F8.40, [FluidContextAction.leading]): la colonna da
 *   22 dp e i 12 dp dall'etichetta, per tutte come le altre colonne.
 */
internal fun fluidMenuPanelWidth(
  metrics: FluidMenuPanelMetrics,
  labelWidthsPx: List<Float>,
  hasIcon: Boolean,
  hasCheck: Boolean,
  density: Float,
  hostWidthPx: Float,
  hasLeading: Boolean = false,
): Float {
  val widest = labelWidthsPx.maxOrNull() ?: 0f
  // Le misure della riga di FluidGlassMenuPanel: 16 dp per lato, 12 dp fra l'etichetta e ogni segno da 22.
  val extras = (FluidMenuRowSidePadding.value * 2f +
    (if (hasLeading) FluidMenuRowGlyph.value + FluidMenuRowGap.value else 0f) +
    (if (hasIcon) FluidMenuRowGlyph.value + FluidMenuRowGap.value else 0f) +
    (if (hasCheck) FluidMenuRowGlyph.value + FluidMenuRowGap.value else 0f)) * density +
    metrics.paddingPx * 2f
  val wanted = widest + extras
  val ceiling = minOf(FluidMenuPanelMaxWidth.value * density, hostWidthPx - metrics.marginPx * 2f)
  return wanted.coerceAtMost(ceiling).coerceAtLeast(metrics.widthPx).coerceAtMost(maxOf(metrics.widthPx, ceiling))
}

/**
 * La larghezza di un'etichetta di menu nel tipo delle voci, per [fluidMenuPanelWidth]: misurata col
 * `TextMeasurer` di Compose, fuori dal disegno, perche' l'apertura risolve il pannello prima di comporlo.
 */
@Composable
internal fun rememberFluidMenuLabelMeasure(): (String) -> Float {
  val measurer = androidx.compose.ui.text.rememberTextMeasurer()
  val style = MaterialTheme.typography.bodyLarge
  return remember(measurer, style) {
    { label -> measurer.measure(label, style = style, maxLines = 1).size.width.toFloat() }
  }
}

/** Le misure di serie, dalla densita' e dal tipo del tema. */
@Composable
internal fun rememberFluidMenuPanelMetrics(): FluidMenuPanelMetrics {
  val density = LocalDensity.current
  val body = MaterialTheme.typography.bodyLarge
  return remember(density, body) {
    with(density) {
      val line = if (body.lineHeight.isSpecified) body.lineHeight.toDp() else (body.fontSize.toDp() * 1.4f)
      FluidMenuPanelMetrics(
        widthPx = FluidMenuPanelWidth.toPx(),
        rowHeightPx = fluidMenuRowHeight(line).toPx(),
        paddingPx = FluidMenuPanelPadding.toPx(),
        sectionGapPx = FluidMenuSectionGap.toPx(),
        radiusPx = FluidRadius.Group.toPx(),
        gapPx = FluidMenuAnchorGap.toPx(),
        marginPx = FluidMenuEdgeMargin.toPx(),
        edgeMinPx = FluidMenuInflationEdgeMin.toPx(),
        refHeightPx = FluidMenuInflationReferenceHeight.toPx(),
      )
    }
  }
}

/**
 * Dove stanno le voci dentro il pannello: il bordo alto di ogni cella (coordinate del pannello) e
 * l'altezza totale. Le sezioni sono uno spazio in piu' prima della voce che ne apre una (mai prima
 * della prima): una banda, non una cella, quindi il dito che ci si ferma non sceglie niente.
 */
internal class FluidMenuPanelLayout(
  val tops: FloatArray,
  val rowHeightPx: Float,
  val height: Float,
  /** Il bordo alto di ogni banda di sezione, nell'ordine. */
  val sectionBands: FloatArray,
  val sectionGapPx: Float,
)

internal fun fluidMenuPanelLayout(
  sectionStarts: List<Boolean>,
  rowHeightPx: Float,
  paddingPx: Float,
  sectionGapPx: Float,
): FluidMenuPanelLayout {
  val tops = FloatArray(sectionStarts.size)
  val bands = ArrayList<Float>()
  var y = paddingPx
  sectionStarts.forEachIndexed { i, starts ->
    if (i > 0 && starts) {
      bands += y
      y += sectionGapPx
    }
    tops[i] = y
    y += rowHeightPx
  }
  return FluidMenuPanelLayout(
    tops = tops,
    rowHeightPx = rowHeightPx,
    height = y + paddingPx,
    sectionBands = bands.toFloatArray(),
    sectionGapPx = sectionGapPx,
  )
}

/** [fluidMenuPanelLayout] con le misure di [m]. */
internal fun fluidMenuPanelLayout(sectionStarts: List<Boolean>, m: FluidMenuPanelMetrics): FluidMenuPanelLayout =
  fluidMenuPanelLayout(sectionStarts, m.rowHeightPx, m.paddingPx, m.sectionGapPx)

/** La geometria del hit-test per un pannello che sta a [panel] (pixel della radice). */
internal fun fluidMenuGeometryOf(layout: FluidMenuPanelLayout, enabled: List<Boolean>, panel: Rect): FluidMenuGeometry =
  FluidMenuGeometry(
    cells = List(layout.tops.size) { i ->
      Rect(panel.left, panel.top + layout.tops[i], panel.right, panel.top + layout.tops[i] + layout.rowHeightPx)
    },
    enabled = enabled,
    panel = panel,
  )

/** Dove si posa il pannello rispetto all'ancora. */
internal enum class FluidMenuPlacement {
  /** Sopra l'ancora se ci sta, altrimenti sotto (il menu che si trasforma: nasce da un tasto in basso). */
  AboveOrBelow,

  /** SULL'ancora: il pannello la copre e si apre sotto il dito (le azioni della barra, `Expand`). */
  OverAnchor,

  /** Accanto, sotto se c'e' posto: la riga sollevata resta visibile (il menu contestuale). */
  BesideAnchor,
}

/**
 * L'area sicura dell'host (F8.129, M-124): la finestra tolte barra di stato, barra di navigazione e ritagli
 * (`WindowInsets.safeDrawing`), sempre tenuta dentro `[0, host.width] × [0, host.height]` e mai invertita.
 * Senza inset (tutti zero) coincide al bit con `Rect(Offset.Zero, host)`. Pura.
 */
internal fun fluidMenuSafeArea(
  host: Size,
  left: Float,
  top: Float,
  right: Float,
  bottom: Float,
): Rect {
  val l = left.coerceIn(0f, host.width)
  val r = (host.width - right.coerceAtLeast(0f)).coerceIn(l, host.width)
  val t = top.coerceIn(0f, host.height)
  val b = (host.height - bottom.coerceAtLeast(0f)).coerceIn(t, host.height)
  return Rect(l, t, r, b)
}

/**
 * L'area sicura di un host che puo' coprire solo una parte della finestra (es. un palco della galleria per
 * `FluidMorphMenuHost`): riporta gli inset della finestra nelle coordinate locali dell'host. Pura.
 */
internal fun fluidMenuHostSafeArea(
  host: Size,
  hostInWindow: Offset,
  windowSize: Size,
  left: Float,
  top: Float,
  right: Float,
  bottom: Float,
): Rect {
  val localLeft = (left - hostInWindow.x).coerceAtLeast(0f)
  val localTop = (top - hostInWindow.y).coerceAtLeast(0f)
  val localRight = if (windowSize.width > 0f) {
    (hostInWindow.x + host.width - (windowSize.width - right)).coerceAtLeast(0f)
  } else {
    right.coerceAtLeast(0f)
  }
  val localBottom = if (windowSize.height > 0f) {
    (hostInWindow.y + host.height - (windowSize.height - bottom)).coerceAtLeast(0f)
  } else {
    bottom.coerceAtLeast(0f)
  }
  return fluidMenuSafeArea(host, localLeft, localTop, localRight, localBottom)
}

/**
 * Il rettangolo del pannello, puro: largo [width] (mai oltre lo spazio fra i margini dell'area sicura), alto al piu'
 * [height], col centro orizzontale il piu' vicino possibile all'ancora e sempre dentro i margini di [safeArea].
 *
 * F8.129 (M-124, M-133):
 * - [safeArea] di serie e' l'intero [host] (al bit come prima senza inset); con `WindowInsets.safeDrawing` il pannello
 *   non entra mai nella barra di stato ne' in quella di navigazione;
 * - per [FluidMenuPlacement.BesideAnchor], quando il pannello intero non ci sta ne' sotto ne' sopra l'ancora (telefono
 *   in orizzontale, o riga molto alta al 200%), prova prima di lato (destra o sinistra se c'e' spazio libero) e poi si
 *   restringe nello spazio libero sopra o sotto se ospita almeno [minScrollHeightPx] (scorrendo dentro).
 */
internal fun solveFluidMenuPanel(
  anchor: Rect,
  host: Size,
  width: Float,
  height: Float,
  gapPx: Float,
  marginPx: Float,
  placement: FluidMenuPlacement,
  safeArea: Rect = Rect(Offset.Zero, host),
  minScrollHeightPx: Float = 0f,
): Rect {
  val minLeft = safeArea.left + marginPx
  val maxRight = (safeArea.right - marginPx).coerceAtLeast(minLeft + 1f)
  val minTop = safeArea.top + marginPx
  val maxBottom = (safeArea.bottom - marginPx).coerceAtLeast(minTop + 1f)
  val w = width.coerceAtMost((maxRight - minLeft).coerceAtLeast(1f))
  val maxLeft = (maxRight - w).coerceAtLeast(minLeft)
  val left = (anchor.center.x - w / 2f).coerceIn(minLeft, maxLeft)
  val h = height.coerceAtMost((maxBottom - minTop).coerceAtLeast(1f))
  val maxTop = (maxBottom - h).coerceAtLeast(minTop)
  return when (placement) {
    FluidMenuPlacement.AboveOrBelow -> {
      val fitsAbove = anchor.top - gapPx - h >= minTop
      val top = if (fitsAbove) anchor.top - gapPx - h else (anchor.bottom + gapPx).coerceIn(minTop, maxTop)
      Rect(left, top, left + w, top + h)
    }

    FluidMenuPlacement.OverAnchor -> {
      // Il bordo da cui il pannello si allontana resta fermo: il tasto non salta nel fotogramma in
      // cui si apre. Verso il basso se ci sta, se no verso l'alto dal bordo basso dell'ancora.
      // Se l'ancora e' una barra vicina alla barra di stato (oltre `safeArea.top` ma entro `marginPx`)
      // resta ancorata al proprio bordo finche' non invade la barra di stato o di navigazione.
      val topFloor = maxOf(marginPx, safeArea.top)
      val bottomCeiling = minOf(host.height - marginPx, safeArea.bottom)
      val fitsDown = anchor.top >= topFloor && anchor.top + h <= maxBottom
      val top = when {
        fitsDown -> anchor.top
        anchor.bottom <= bottomCeiling && anchor.bottom - h >= minTop -> anchor.bottom - h
        anchor.top + h <= maxBottom -> anchor.top.coerceIn(minTop, maxTop)
        else -> (anchor.bottom - h).coerceIn(minTop, maxTop)
      }
      Rect(left, top, left + w, top + h)
    }

    FluidMenuPlacement.BesideAnchor -> {
      val spaceBelow = maxBottom - anchor.bottom - gapPx
      val spaceAbove = anchor.top - gapPx - minTop
      if (h <= spaceBelow || h <= spaceAbove) {
        val below = h <= spaceBelow || spaceBelow >= spaceAbove
        val top = if (below) (anchor.bottom + gapPx).coerceIn(minTop, maxTop) else (anchor.top - gapPx - h).coerceIn(minTop, maxTop)
        Rect(left, top, left + w, top + h)
      } else {
        val spaceRight = maxRight - anchor.right - gapPx
        val spaceLeft = anchor.left - gapPx - minLeft
        if (w <= spaceRight || w <= spaceLeft) {
          val sideLeft = if (w <= spaceRight && (spaceRight >= spaceLeft || w > spaceLeft)) {
            (anchor.right + gapPx).coerceIn(minLeft, maxLeft)
          } else {
            (anchor.left - gapPx - w).coerceIn(minLeft, maxLeft)
          }
          val sideTop = (anchor.center.y - h / 2f).coerceIn(minTop, maxTop)
          Rect(sideLeft, sideTop, sideLeft + w, sideTop + h)
        } else {
          val bestVertical = maxOf(spaceBelow, spaceAbove)
          if (minScrollHeightPx > 0f && bestVertical >= minScrollHeightPx) {
            val clippedH = bestVertical.coerceAtMost(h)
            val top = if (spaceBelow >= spaceAbove) anchor.bottom + gapPx else anchor.top - gapPx - clippedH
            Rect(left, top, left + w, top + clippedH)
          } else {
            val below = spaceBelow >= spaceAbove
            val top = if (below) (anchor.bottom + gapPx).coerceIn(minTop, maxTop) else (anchor.top - gapPx - h).coerceIn(minTop, maxTop)
            Rect(left, top, left + w, top + h)
          }
        }
      }
    }
  }
}

/**
 * Il seme da cui cresce un pannello SENZA ancora da cui trasformarsi (il menu contestuale, un pop-up
 * senza origine): il pannello stesso scalato di [scale] attorno a [pivot]. Cresce per geometria — la
 * sagoma, non un layer scalato sul vetro.
 */
internal fun fluidMenuSeedFrame(panel: Rect, pivot: Offset, scale: Float): Rect =
  fluidMenuScaledFrame(panel, pivot, scale)

/**
 * La goccia da cui nasce il menu contestuale (3.0, il vetro liquido): un cerchio di [diameterPx]
 * appeso al bordo della riga che guarda il pannello, sotto il dito ([touchX], o il centro della riga),
 * che entra nella riga di [overlapPx] — esce DALLA riga, non le compare accanto. Il corpo parte da qui,
 * e il corpo del menu ne esce come una goccia ancorata li', sotto il dito.
 *
 * Prima il seme era il pannello stesso a 0,42 attorno al perno: un pannello piccolo che compariva
 * sfumando dal nulla accanto alla riga, e la riga e il menu erano due oggetti.
 *
 * Dentro la riga, non dentro la colonna del pannello (correzioni dopo S4b, NO 7): col dito sul bordo della riga (x = 130 sul
 * Tab S9) e il pannello centrato la goccia nasceva gia' spostata verso il centro. Nasce sotto il dito, e il corpo va verso il
 * pannello inclinandosi, come l'uovo di Apple verso la graffetta ([fluidContextBirthWarp]).
 */
internal fun fluidMenuDropSeed(
  row: Rect,
  panel: Rect,
  touchX: Float?,
  diameterPx: Float,
  overlapPx: Float,
): Rect {
  val d = diameterPx.coerceAtMost(row.minDimension.coerceAtLeast(1f))
  val r = d / 2f
  val sharesVertical = panel.top < row.bottom && panel.bottom > row.top
  if (sharesVertical && (panel.left >= row.right - 0.5f || panel.right <= row.left + 0.5f)) {
    val minY = row.top + r
    val maxY = (row.bottom - r).coerceAtLeast(minY)
    val y = row.center.y.coerceIn(minY, maxY)
    val left = if (panel.left >= row.right - 0.5f) row.right - overlapPx else row.left + overlapPx - d
    return Rect(left, y - r, left + d, y + r)
  }
  val minX = row.left + r
  val maxX = (row.right - r).coerceAtLeast(minX)
  val x = (touchX ?: row.center.x).coerceIn(minX, maxX)
  val below = panel.center.y >= row.center.y
  val top = if (below) row.bottom - overlapPx else row.top + overlapPx - d
  return Rect(x - r, top, x + r, top + d)
}

/**
 * Quanto della goccia del contestuale si vede al progresso [p]: niente sulla riga (p = 0), tutta da
 * [FluidMenuDropEmerge] in poi. E' la goccia che ESCE dalla riga, e al ritorno ci rientra.
 */
internal fun fluidMenuDropPresence(p: Float): Float {
  val x = (p / FluidMenuDropEmerge).coerceIn(0f, 1f)
  return x * x * (3f - 2f * x)
}

/** Entro questo progresso la goccia del contestuale e' tutta fuori dalla riga. */
internal const val FluidMenuDropEmerge = 0.15f

/** [panel] scalato di [scale] attorno a [pivot]. */
private fun fluidMenuScaledFrame(panel: Rect, pivot: Offset, scale: Float): Rect =
  Rect(
    pivot.x + (panel.left - pivot.x) * scale,
    pivot.y + (panel.top - pivot.y) * scale,
    pivot.x + (panel.right - pivot.x) * scale,
    pivot.y + (panel.bottom - pivot.y) * scale,
  )

/** Il punto del pannello piu' vicino all'ancora: il perno della crescita del menu contestuale. */
internal fun fluidMenuPivot(panel: Rect, anchor: Rect): Offset {
  val sharesVertical = panel.top < anchor.bottom && panel.bottom > anchor.top
  return when {
    sharesVertical && panel.left >= anchor.right - 0.5f -> Offset(panel.left, anchor.center.y.coerceIn(panel.top, panel.bottom))
    sharesVertical && panel.right <= anchor.left + 0.5f -> Offset(panel.right, anchor.center.y.coerceIn(panel.top, panel.bottom))
    else -> Offset(
      anchor.center.x.coerceIn(panel.left, panel.right),
      if (panel.center.y >= anchor.center.y) panel.top else panel.bottom,
    )
  }
}

internal val FluidMenuPanelWidth = 252.dp

/** Il tetto della larghezza di un menu con voci lunghe (3.0.1): oltre, la riga va in puntini. */
internal val FluidMenuPanelMaxWidth = 340.dp

/** Le misure orizzontali di una riga di menu, le stesse di `FluidMenuPanelRow`. */
internal val FluidMenuRowSidePadding = 16.dp
internal val FluidMenuRowGap = 12.dp
/** L'icona e la spunta di una voce: 22 dp dalla 4.0 (erano 20), [FluidMetrics.MenuIconSize] (R6). */
internal val FluidMenuRowGlyph = FluidMetrics.MenuIconSize
internal val FluidMenuPanelPadding = 6.dp
internal val FluidMenuSectionGap = 8.dp
internal val FluidMenuMinRowHeight = 48.dp
internal val FluidMenuAnchorGap = 12.dp
internal val FluidMenuEdgeMargin = 16.dp

/** Sotto questa distanza dai bordi laterali il gonfiore non porta mai il pannello (vedi [fluidMenuInflation]). */
internal val FluidMenuInflationEdgeMin = 6.dp

/** L'altezza a cui il gonfiore vale il guadagno esatto: quella della finestra dei modali. */
internal val FluidMenuInflationReferenceHeight = 240.dp

/** Di quanto e' piccolo il seme del menu contestuale: quello del pop-up di sempre. */
internal const val FluidMenuSeedScale = 0.42f

/** La goccia da cui nasce il menu contestuale (vedi [fluidMenuDropSeed]). */
internal val FluidMenuDropSeedDiameter = 28.dp
internal val FluidMenuDropSeedOverlap = 4.dp

// --- L'ancora ------------------------------------------------------------------------------

/**
 * L'ancora di un menu: il tasto (o la lente di una barra) che DIVENTA il pannello.
 *
 * La tiene chi disegna il tasto, ricordata: il gesto che apre ci scrive dentro la pressione del
 * momento, l'host ci legge dove partire. Due cose in piu' rispetto a un rettangolo:
 *
 * - [hidden], letto SOLO in disegno (`drawWithContent { if (!hidden) drawContent() }`): mentre il
 *   menu e' in scena il tasto non disegna niente, e al suo posto sta la superficie dell'host con la
 *   stessa sagoma. Un cambio di proprietario, non una dissolvenza; e niente `graphicsLayer` alpha,
 *   che e' un layer sopra un vetro.
 * - [handOff], il ponte del dito: `Modifier.fluidMenuPointerRelay(anchor.handOff)` in testa al tasto.
 *
 * [face] e' la faccia del tasto (icona, etichetta) che l'host porta lungo la prima parte del viaggio:
 * deve essere inerte — icone e testo, nessuno stato catturato — perche' vive in un oggetto, non in una
 * composizione.
 */
@Stable
internal class FluidMenuAnchor {
  /** Dove sta il tasto a riposo, in pixel della radice: lo scrive il suo layout. */
  var restBounds: Rect = Rect.Zero

  /** Dove stava al click lungo, gonfiato dal dito: vedi [fluidPressedBounds]. */
  var pressedBounds: Rect = Rect.Zero

  /** Capsula del gruppo fotografata prima di dichiararne vuoto il contenuto. */
  var groupBounds: Rect? = null
  var groupLease: ((Boolean) -> Unit)? = null
  var groupProgress: () -> Float = { 0f }
  var groupClip: () -> androidx.compose.ui.geometry.RoundRect? = { null }

  /**
   * Le icone del gruppo registrate dalla barra (il pezzo che il menu porta via), nelle coordinate della capsula, e se le
   * disegna l'host del menu SOPRA il suo vetro ([groupFacesAbove]: al ritorno) invece che la barra sotto. Correzioni dopo
   * S4b (NO 4): nell'ultimo tratto del ritorno il vetro del menu e' gia' la capsula, e le icone disegnate dalla barra stavano
   * sotto di lui: 2-3 fotogrammi di capsula vuota prima della consegna.
   */
  var groupFaces: androidx.compose.ui.graphics.layer.GraphicsLayer? = null
  var groupFacesAbove: () -> Boolean = { false }

  var face: (@Composable () -> Unit)? = null

  /**
   * L'inchiostro del tasto (4.0, G1, rilievo C-R2): il suo stato adattivo e il lato del tema, o null se il tasto non
   * gira. L'host disegna la faccia in viaggio con questo (il lato, la fase e la dissolvenza del tasto, anche a metà
   * giro) e fa nascere il materiale del pannello dal suo stato.
   */
  var ink: GlassInk? = null

  /** Il materiale del tasto: la sagoma parte da qui e arriva a quello del pannello. */
  var tintFrom: GlassTint? = null
  var opticsFrom: GlassOptics? = null

  val handOff = FluidMenuHandOff()

  var hidden by mutableStateOf(false)

  fun consume(value: Boolean) {
    hidden = value
    groupLease?.invoke(value)
    if (!value) {
      groupBounds = null
      groupLease = null
      groupProgress = { 0f }
      groupClip = { null }
      groupFaces = null
      groupFacesAbove = { false }
    }
  }
}

/**
 * Le icone del gruppo al ritorno, come `groupProgress` (0 = piene, 1 = spente, [FluidMotion.MenuGroupFaceProgressSpan]):
 * spente finche' il vetro torna verso la capsula, e di nuovo piene nell'ultimo tratto, quello in cui la bolla si allarga
 * nella capsula ([FluidMotion.MenuReturnBubble] in poi, cioe' il progresso sotto [FluidMenuGroupFaceReturnShare]). Alla
 * consegna sono gia' quelle del pezzo vero: capsula e icone tornano nello stesso fotogramma (S4b, NO 4).
 *
 * E solo quando il vetro disegnato e' gia' la capsula ([cover], [fluidMenuGroupFaceCover]), tutte e tre insieme (S4f, NO 3):
 * col solo progresso le icone tornavano mentre la bolla si allargava, ritagliate dal vetro ancora stretto (in scuro f0236 la
 * stella leggibile, il glifo a sinistra a meta' e quello a destra un filo), e nell'annullo a meta' nascita, dove il progresso
 * e' gia' basso al congedo, comparivano sopra l'uovo con le righe (f0193–f0195).
 *
 * La copertura porta la fase a zero gia' a [FluidMenuGroupCoverFull] ([fluidMenuGroupCoverPhase], S4i): con `1 - cover` le
 * icone erano ancora sotto 0,3 col vetro gia' una pillola attorno alla capsula (copertura 0,4–0,5 sul Tab S9).
 */
internal fun fluidMenuGroupFaceReturn(progress: Float, cover: Float = 1f): Float {
  val byProgress = (progress / FluidMenuGroupFaceReturnShare).coerceIn(0f, 1f)
  return max(byProgress, fluidMenuGroupCoverPhase(cover))
}

/** La fase delle icone che da' il vetro da solo: 1 senza copertura, 0 da [FluidMenuGroupCoverFull] in su, lineare in mezzo. */
internal fun fluidMenuGroupCoverPhase(cover: Float): Float = 1f - (cover / FluidMenuGroupCoverFull).coerceIn(0f, 1f)

/**
 * La copertura a cui il vetro e' gia' la capsula per le icone: le icone dentro con ~3 dp di margine e il vetro non piu' di ~1,7
 * volte la capsula. Sul Tab S9 il vetro passa da 0,46 a 0,71 in un fotogramma nel congedo da fermo, e a 0,98 in quello dopo.
 */
internal const val FluidMenuGroupCoverFull: Float = 0.6f

/**
 * La fase delle icone del gruppo in un fotogramma del ritorno: [fluidMenuGroupFaceReturn], ma se le voci sono gia' quasi
 * spente ([ink] fino a [FluidMenuGroupInkLow]) e il vetro avvolge gia' la capsula ([cover] da [FluidMenuGroupCoverReady]),
 * le icone non aspettano l'ultimo tratto del progresso: la fase e' quella del vetro ([fluidMenuGroupCoverPhase]).
 *
 * S4i (d): nel congedo da fermo, sul Tab S9 (voto S4h, f0090–f0091 in chiaro, f0077–f0078 in scuro), il vetro avvolgeva la
 * capsula gia' a ~150 ms con le voci al 7–16%, ma il progresso teneva la fase a 1 fino a ~170 ms, e la curva d'uscita accendeva
 * le icone sopra 0,3 solo a ~200 ms: per ~22–25 ms la capsula restava quasi vuota. Rigiocati i fotogrammi veri di sedici
 * ritorni (s4q, s4q2, s4i in chiaro e in scuro), con questa regola nessuno ha il vetro capsula (copertura da 0,4) con voci e
 * icone tutte e due sotto 0,3, e nessuno le ha tutte e due sopra 0,01. Nell'annullo le voci ci sono ancora quando il vetro
 * avvolge la capsula, e conta la regola di sempre.
 */
internal fun fluidMenuGroupFacePhase(progress: Float, cover: Float, ink: Float): Float =
  if (ink <= FluidMenuGroupInkLow && cover >= FluidMenuGroupCoverReady) {
    fluidMenuGroupCoverPhase(cover)
  } else {
    fluidMenuGroupFaceReturn(progress, cover)
  }

/**
 * Sotto questo inchiostro le voci del gruppo al ritorno sono quasi spente ([fluidMenuGroupFacePhase]): sul Tab S9 l'ultimo
 * fotogramma con le voci nel congedo da fermo le ha al 16%, col vetro gia' una pillola attorno alla capsula.
 */
internal const val FluidMenuGroupInkLow: Float = 0.2f

/**
 * Da questa copertura il vetro avvolge gia' la capsula ([fluidMenuGroupFacePhase], [fluidMenuGroupFaceCover]): le icone dentro
 * con ~2 dp di margine, e il vetro non piu' di ~1,8 volte la capsula. Sul Tab S9 quel fotogramma ha 0,46–0,47.
 */
internal const val FluidMenuGroupCoverReady: Float = 0.4f

/**
 * Quanto il vetro disegnato [drawn] avvolge le icone della capsula [capsule] del gruppo: 0 finche' non le contiene tutte e tre,
 * 1 quando attorno a loro ha [FluidMenuGroupFaceWrap] di margine. Le icone stanno nella capsula a [FluidMenuGroupFaceIconInset]
 * della sua altezza dai bordi (24 dp in un tasto da 44). La bolla sul tasto e l'uovo di una nascita interrotta sono piu' stretti
 * e non le contengono; il pannello che si stringe le contiene ma e' molto piu' grande ([FluidMenuGroupFaceMaxArea]).
 *
 * Una prima regola (intersezione su unione con la capsula, fra 0,8 e 0,95) le teneva spente per ~66 ms col vetro gia' attorno
 * a loro, nell'annullo: la capsula vuota di S4b.
 */
internal fun fluidMenuGroupFaceCover(drawn: Rect, capsule: Rect): Float {
  if (drawn.width <= 0f || drawn.height <= 0f || capsule.width <= 0f || capsule.height <= 0f) return 0f
  val inset = capsule.height * FluidMenuGroupFaceIconInset
  val icons = Rect(capsule.left + inset, capsule.top + inset, capsule.right - inset, capsule.bottom - inset)
  if (icons.width <= 0f || icons.height <= 0f) return 0f
  val margin = minOf(min(icons.left - drawn.left, drawn.right - icons.right), min(icons.top - drawn.top, drawn.bottom - icons.bottom))
  val wrap = (margin / (capsule.height * FluidMenuGroupFaceWrap)).coerceIn(0f, 1f)
  val area = drawn.width * drawn.height / (capsule.width * capsule.height)
  return wrap * (1f - unitRamp(area, FluidMenuGroupFaceMaxArea, FluidMenuGroupFaceMaxArea + 0.5f))
}

/**
 * Le voci del menu al ritorno del gruppo: l'inchiostro del congedo ([ink]) finche' il vetro non comincia ad avvolgere la capsula,
 * poi sfumano mentre la fase delle icone ([phase], [FluidMenuAnchor.groupProgress]) scende da 1 a
 * [FluidMenuGroupFaceVisiblePhase] ([fluidMenuGroupItemsGate]), e sono zero da li' in giu', dove le icone cominciano a vedersi.
 * Le due cose non stanno mai insieme (S4g-bis sul Tab S9, d): con la regola di S4g le icone entravano col quadrato
 * dell'inchiostro uscito, ma la curva d'uscita le dava gia' quasi piene a meta' (0,85 con le voci al 10%), e in chiaro a f0361 e
 * a f0391–f0392 restavano voci sfocate dietro le tre icone piene.
 *
 * S4g-quater (d): con lo scambio secco di S4g-bis, sul Tab S9 restava un fotogramma con le voci sfocate sotto le tre icone piene
 * (chiaro f0129, scuro f0119), mentre al banco no. Ora le voci sfumano nei fotogrammi in cui il vetro comincia ad avvolgere la
 * capsula (la copertura da 0 a ~0,35), e le icone arrivano dopo; e la fase la scrive un punto solo, la superficie che ha appena
 * disegnato il vetro ([FluidMenuJourney.noteGroupGlass]).
 */
internal fun fluidMenuGroupReturnInk(ink: Float, phase: Float): Float = ink * fluidMenuGroupItemsGate(phase)

/**
 * L'opacita' delle icone del gruppo alla fase [phase] del ritorno: la curva d'uscita della barra ([GlassContentCurves.alpha],
 * [GlassContentRole.Exit]) a `fase / MenuGroupFaceProgressSpan`, zero da [FluidMenuGroupFaceVisiblePhase] in su. La applica
 * l'host disegnando le facce ([FluidMenuAnchor.groupFaces]), dalla stessa fase che spegne le voci ([fluidMenuGroupItemsGate]):
 * le due non sono mai sopra zero insieme (S4g-quater, d).
 */
internal fun fluidMenuGroupFacesAlpha(phase: Float, blurAvailable: Boolean = true): Float =
  if (phase >= FluidMotion.MenuGroupFaceProgressSpan) {
    0f
  } else {
    GlassContentCurves.alpha(GlassContentRole.Exit, (phase / FluidMotion.MenuGroupFaceProgressSpan).coerceAtLeast(0f), blurAvailable)
  }

/**
 * Quanto delle voci resta alla fase [phase] delle icone del gruppo: 1 a fase piena (icone spente, vetro che non avvolge la
 * capsula), 0 da [FluidMenuGroupFaceVisiblePhase] in giu', in mezzo una rampa morbida. Le icone a quella soglia sono ancora
 * trasparenti, quindi voci e icone non hanno mai un fotogramma in comune.
 */
internal fun fluidMenuGroupItemsGate(phase: Float): Float {
  val x = ((phase - FluidMenuGroupFaceVisiblePhase) / (1f - FluidMenuGroupFaceVisiblePhase)).coerceIn(0f, 1f)
  return x * x * (3f - 2f * x)
}

/**
 * La fase sotto cui le icone del gruppo si vedono: la loro opacita' e' la curva d'uscita di [GlassContentCurves] a
 * `fase / MenuGroupFaceProgressSpan`, zero da [GlassContentDefaults.ExitEnd] in su. Le voci se ne vanno qui, non prima: alla
 * soglia del disegno (0,98) le icone sono ancora trasparenti.
 */
internal const val FluidMenuGroupFaceVisiblePhase: Float = FluidMotion.MenuGroupFaceProgressSpan * GlassContentDefaults.ExitEnd

/** Dove stanno le icone del gruppo nella capsula, in frazioni della sua altezza dai bordi: 10 dp su 44. */
internal const val FluidMenuGroupFaceIconInset: Float = 0.227f

/**
 * Il margine attorno alle icone, in frazioni dell'altezza della capsula, a cui sono di nuovo piene: 5 dp su 44, due fotogrammi
 * a 120 Hz dopo che il vetro le ha raggiunte. Con 6 dp, nell'annullo, il bordo basso del vetro che si assesta a ~5 dp dalle icone
 * le faceva tornare indietro di un filo.
 */
internal const val FluidMenuGroupFaceWrap: Float = 0.114f

/** Oltre questo rapporto d'area con la capsula il vetro e' ancora il menu, non la capsula. */
internal const val FluidMenuGroupFaceMaxArea: Float = 1.5f

/**
 * Quando la goccia prende il primo campione al banco, in ms di nascita: al secondo fotogramma a 60 Hz. L'anticipo della nascita
 * e' tarato cosi'; una goccia che parte piu' tardi sconta il ritardo in piu' (vedi `FluidMenuJourney.birthLeadAge`).
 */
internal const val FluidMenuDropOnTimeMillis: Float = 33.4f

/** Sotto questo progresso il ritorno ha consegnato il tasto: il glifo c'e' anche se la goccia oscilla ancora (S4g, NO 4). */
internal const val FluidMenuReturnFaceDelivered: Float = 0.03f

/** Il tratto finale del ritorno, in progresso: dalla bolla alla capsula. */
internal const val FluidMenuGroupFaceReturnShare: Float = 1f - FluidMotion.MenuReturnBubble

/**
 * La faccia dell'ancora dentro l'host (G1, C-R2): con l'inchiostro del tasto ([FluidMenuAnchor.ink]), così la faccia in
 * viaggio è quella del tasto al primo e all'ultimo fotogramma, girata o a metà giro. Senza inchiostro, com'era.
 */
@androidx.compose.runtime.Composable
internal fun FluidMenuAnchorFace(anchor: FluidMenuAnchor) {
  val face = anchor.face ?: return
  val ink = anchor.ink
  if (ink == null) {
    face()
    return
  }
  GlassInkContent(ink, androidx.compose.material3.LocalContentColor.current) { face() }
}

/** Quanto è visibile la faccia dell'ancora per la dissolvenza dell'inchiostro del tasto. Letto in disegno. */
internal fun fluidMenuAnchorInkAlpha(anchor: FluidMenuAnchor): Float = anchor.ink?.state?.inkAlpha() ?: 1f

// --- Il viaggio ------------------------------------------------------------------------------

/**
 * Il viaggio di UN menu: un progresso geometrico per i due versi (0 = l'ancora, 1 = il pannello, puo'
 * superare 1 con la molla d'apertura) che guida la finestra di Fluid-physics con `driveExternally`.
 *
 * - **Apertura**: [FluidMotion.menuOpen], sottosmorzata; l'oltrepasso e' un gonfiore uniforme attorno
 *   al centro del pannello ([inflation]), mai il lerp oltre l'1.
 * - **Partenza viva**: col tasto premuto la sagoma parte dal rettangolo GONFIATO dal dito e, mentre il
 *   viaggio corre, la pressione si scioglie verso il riposo ([anchorRelax], criticamente smorzata).
 * - **Chiusura e inversione**: dal valore corrente, con la sua velocita' ([retarget] la legge PRIMA che
 *   la molla vecchia venga cancellata: cancellata, un `Animatable` la azzera). Un back a meta'
 *   apertura torna indietro da dove si trova, non dal pannello pieno.
 *
 * [target] e' uno stato (la chiave dell'effetto dell'host); [progress] e [anchorRelax] si leggono
 * solo in disegno.
 */
@Stable
internal class FluidMenuJourney {

  val progress = Animatable(0f, ProgressThreshold)
  val focus = Animatable(0f, ProgressThreshold)
  var contentVisibility = Animatable(1f, ProgressThreshold)
    private set

  var liquidMenu: Boolean = false
    private set
  private var expansionOrigin: Offset = Offset.Zero

  val usesButtonTravel: Boolean get() = liquidMenu && anchor?.let { it.groupBounds == null } == true
  /**
   * La lente ingrandisce le voci del tasto singolo. Con la nascita di Apple anche al ritorno: in B1 (a) le voci che se ne
   * vanno sono ingrandite dalla goccia che si stringe («Orders», «Wishlis» a ~1,35× a 100 ms, f9190).
   */
  val magnifiesInk: Boolean get() = usesButtonTravel && (born || !returningOnContour)
  private var returningOnContour by mutableStateOf(false)
  val controlledReturn: Boolean get() = returningOnContour
  var openingAge = Animatable(0f, ProgressThreshold)
    private set

  /**
   * La nascita di Apple per i menu col vetro liquido che partono da un tasto o da un gruppo (sessione «contestuale», fase
   * tasto): il tasto singolo come B1 (a), il gruppo come la graffetta B1 (b) ([FluidMenuBirth.kt]). Chiesta dall'host in
   * [prepare]; senza, il viaggio e' quello di prima (le tracce storiche e i menu senza vetro liquido).
   */
  var appleBirth: Boolean = false
    private set

  /** I millisecondi della nascita, in disegno: ricreato a un'apertura nuova, come [openingAge]. */
  var birthClock = Animatable(BirthDoneMillis, 0.5f)
    private set

  /**
   * Il gesto Indietro predittivo, 0..1 (S4f, NO 5): il menu segue il dito verso la sorgente sul percorso del suo ritorno
   * ([backPulled]). Lo scrive l'host dal gesto e lo riporta a 0 se il gesto e' annullato. Sul Tab S9 il gesto chiudeva il
   * menu, ma durante il trascinamento il vetro restava fermo (in «Altro» scuro f0084–f0156).
   */
  var backPull = Animatable(0f, ProgressThreshold)
    private set

  /**
   * La sagoma tirata dal gesto al congedo ([noteBackHome]): il ritorno parte da li', non dal pannello pieno. Null senza gesto.
   */
  var backHome: FluidForm.Slab? = null
    private set

  /** Il minimo del tiro del gesto Indietro sul bordo lontano, in px ([FluidMenuBackPullMinFarDp]): lo scrive l'host. */
  var backPullMinPx: Float = 0f

  /**
   * La sagoma [slab] di questo istante (null: il pannello fermo) tirata dal gesto Indietro verso la sorgente
   * ([fluidMenuBackPullSlab]): il bordo lontano cede e il corpo si accorcia verso il tasto, la riga o la capsula, come nel
   * primo tratto del congedo, col dito. In chiusura, o senza gesto, e' [slab].
   */
  fun backPulled(slab: FluidForm.Slab?): FluidForm.Slab? {
    val pull = backPull.value
    if (!(pull > 0f) || closing) return slab
    val home = slab ?: FluidForm.Slab(to, FluidCornerRadii.all(toRadius))
    val start = if (anchor != null) startFrame() else seed ?: return slab
    return fluidMenuBackPullSlab(start, home, pull, backPullMinPx)
  }

  /** Il congedo dopo il gesto: il ritorno parte da [pulled], la sagoma che la superficie stava seguendo (vedi [backHome]). */
  fun noteBackHome(pulled: FluidForm.Slab?) {
    backHome = pulled
  }

  /** La sagoma al congedo, se la nascita non era finita: il ritorno parte da li'. Null: dal pannello. */
  private var frozen: FluidForm.Slab? = null
  private var frozenProgress = 1f
  private var frozenMillis = -1f

  /** La nascita di Apple e' accesa: menu liquido, chiesta dall'host, da un tasto o da un gruppo. */
  val born: Boolean get() = appleBirth && liquidMenu && anchor != null

  /** Il menu nasce da un gruppo (la graffetta) e non da un tasto singolo. */
  private val fromGroup: Boolean get() = anchor?.groupBounds != null

  val faceProgress: Float get() = when {
    returningOnContour -> fluidMenuReturnFaceProgress(progress.value)
    born && !closing -> fluidMenuBirthFaceProgress(birthClock.value, fluidMenuBirthPace(fromGroup))
    else -> progress.value
  }

  /**
   * Quanto delle voci c'e' nella goccia in apertura (B1 a: subito, ingrandite; B1 b: da 67 a 117 ms). 1 senza la nascita
   * e in chiusura, dove l'inchiostro e' [contentVisibility].
   */
  fun birthInk(): Float = if (!born || closing) 1f else fluidMenuBirthInk(fromGroup, birthClock.value)

  /**
   * L'opacita' delle voci nella lente: quella della messa a fuoco ([fluidMenuLensAlpha]) per l'inchiostro, e con la nascita
   * le voci che entrano quando in Apple ([birthInk]). Al congedo con la nascita solo l'inchiostro di Apple
   * ([contentVisibility], [fluidContextExitInkSpec]): in B1 (a) le voci che se ne vanno sono sfocate ma piene fino a ~100 ms,
   * e la messa a fuoco che torna in 100 ms le avrebbe gia' spente a 0,3 verso 67 ms.
   */
  fun lensInkAlpha(): Float =
    if (born && closing) {
      // Dal gruppo, via mentre il vetro avvolge la capsula, prima delle icone ([fluidMenuGroupReturnInk]). A gruppo consegnato
      // (la capsula tolta all'ancora) le icone sono della barra, piene: le voci, se il pannello disegna ancora, niente.
      val a = anchor
      when {
        !groupMenu -> contentVisibility.value
        a?.groupBounds == null -> 0f
        else -> fluidMenuGroupReturnInk(contentVisibility.value, a.groupProgress())
      }
    } else {
      fluidMenuLensAlpha(focus.value) * contentVisibility.value * birthInk()
    }

  /** Il congedo di un menu nato come Apple: la lente del tasto ingrandisce le voci che se ne vanno (vedi [fluidMenuLensMap]). */
  val bornReturn: Boolean get() = born && closing

  /**
   * Il progresso con cui ritagliare le voci sul vetro ([FluidPhysicsState.travelClipIn]) e metterle nella lente
   * ([FluidMenuLens.contentMap]), per il pannello [panel] in coordinate dell'host. E' [progress], ma durante la nascita, finche' il
   * vetro disegnato non contiene il pannello, resta sotto 1 ([fluidMenuBirthClipProgress]).
   *
   * S4k, voto S4j (b): `travelClipIn` toglie il ritaglio dal progresso 1 in su se la goccia non ritaglia, perche' li' il corpo
   * contiene il contenuto. Con la nascita non e' vero: la sagoma segue l'orologio, e il progresso arriva a 1 a ~108 ms, quando il
   * bordo vicino di «Altro» e' ancora 24 px dentro il pannello (s4i2, la nascita normale e la riapertura). Nella nascita normale
   * il ritaglio lo dava la goccia; nella riapertura dopo un congedo da fermo la goccia era spenta, e da ~225 ms dal tocco le voci
   * si disegnavano a riposo e ingrandite fuori dal vetro: «Condividi» sopra il bordo, la condivisione e la stella a destra (chiaro
   * f0505–f0512, scuro f0561–f0571).
   */
  fun clipProgress(physics: FluidPhysicsState, panel: Rect): Float {
    val p = progress.value
    if (p < 1f || !born || closing || birthClock.value >= fluidMenuBirthEndMillis(fromGroup)) return p
    return fluidMenuBirthClipProgress(p, physics.ensurePlan().bounds, panel)
  }

  /**
   * Il glifo del tasto al ritorno: quando la sagoma disegnata arriva sul tasto ([fluidModalReturnFaceAlpha]), e da li' non
   * torna indietro. Nell'annullo di «Altro» la goccia arriva con la velocita' della nascita e oscilla attorno al tasto: i
   * puntini comparivano per un campione, li copriva la goccia piu' piccola del tasto, e tornavano alla consegna (S4g, NO 4:
   * chiaro f0023–f0028, scuro f0213–f0219). Una volta arrivato il glifo resta, e la goccia lo porta (`fluidMenuContentMap`).
   * E a ritorno consegnato ([FluidMenuReturnFaceDelivered]) arriva comunque: sul Tab S9 la goccia che oscilla non stava mai sul
   * tasto, e restava vuota per ~60 ms prima della consegna (prova s4h). Come in B1 (a) f9192–f9194, il glifo e' nella goccia.
   */
  fun faceAlpha(physics: FluidPhysicsState): Float =
    if (closing && liquidMenu && !controlledReturn && anchor != null) {
      val p = progress.value
      val now = if (p <= FluidMenuReturnFaceDelivered) {
        fluidMenuFaceAlpha(fluidMenuReturnFaceProgress(p))
      } else {
        fluidModalReturnFaceAlpha(p, physics.ensurePlan().bounds, startFrame())
      }
      returnFace = max(returnFace, now)
      returnFace
    } else {
      returnFace = 0f
      fluidMenuFaceAlpha(faceProgress)
    }

  /** Il massimo del glifo in questo ritorno ([faceAlpha]); zero fuori dalla chiusura. Letto e scritto in disegno. */
  private var returnFace = 0f

  /**
   * Le icone del gruppo in questo ritorno ([progressBlockForGroup]): come il glifo, una volta tornate restano. Uno stato con uno
   * scrittore solo, [noteGroupGlass], che lo aggiorna dal vetro appena disegnato: la barra, l'host e le voci lo leggono e basta.
   */
  private val returnGroupFace = mutableFloatStateOf(1f)

  /** Il menu e' nato da un gruppo: fissato all'apertura, regge anche se la consegna toglie la capsula all'ancora. */
  private var groupMenu = false

  /** 0 = il fotogramma di partenza e' il tasto premuto, 1 = a riposo. Nuovo a ogni apertura. */
  var anchorRelax = Animatable(1f, ProgressThreshold)
    private set

  var target by mutableFloatStateOf(0f)
    private set

  private var seedVelocity = 0f

  /** L'ancora da cui si parte, o null per un pannello che cresce da un seme ([seed]). */
  var anchor: FluidMenuAnchor? = null
    private set

  /** Dove sta l'host nella radice: le ancore parlano radice, la superficie parla host. */
  var hostOrigin: Offset = Offset.Zero
    private set

  /** Il pannello, in coordinate dell'host. */
  var to: Rect = Rect.Zero
    private set

  var toRadius: Float = 0f
    private set

  /** Il seme senza ancora, in coordinate dell'host. */
  var seed: Rect? = null
    private set

  var inflation: FluidMenuInflation = FluidMenuInflation.None
    private set

  /** Il verso di adesso: le finestre di opacita' del contenuto dipendono da questo. */
  val closing: Boolean get() = target == 0f

  /** Il viaggio di ritorno e' finito: l'host puo' rimettere il tasto e smontare. */
  val settledClosed: Boolean get() = target == 0f && !progress.isRunning && progress.value <= ProgressThreshold

  private val startFrameBlock: () -> Rect = {
    val start = startFrame()
    if (born) {
      // La goccia e' ancorata dove nasce: al tasto premuto (nel gruppo, la goccia sul tasto e non il centro della capsula).
      // Al ritorno, come prima, alla sorgente intera.
      if (fromGroup && !closing) birthDrop() else start
    } else if (liquidMenu && !returningOnContour) {
      val a = anchor
      val trigger = a?.restBounds?.center?.minus(hostOrigin) ?: start.center
      fluidMenuJourneySeed(start, trigger, expansionOrigin, progress.value, a?.groupBounds != null)
    } else {
      start
    }
  }
  private val progressBlock: () -> Float = {
    if (liquidMenu && !born && !returningOnContour && anchor?.groupBounds != null) {
      fluidMenuExpansionProgress(progress.value)
    } else {
      progress.value
    }
  }
  private val travelBlock: () -> FluidForm.Slab? = travel@{
    if (born) return@travel birthTravel()
    val p = progress.value
    if (p >= 1f && openingAge.value == 1f) return@travel null
    val panel = FluidForm.Slab(to, FluidCornerRadii.all(toRadius))
    val source = startFrame()
    val from = FluidForm.Slab(source, FluidCornerRadii.all(source.minDimension / 2f))
    when {
      returningOnContour -> fluidMenuReturnSlab(from, backHome ?: panel, p, wrapSource = anchor != null)
      p < 0f -> null
      else -> {
        val age = openingAge.value * FluidMotion.MenuOvershootEndMillis
        val base = when {
          p >= 1f -> panel
          anchor?.groupBounds != null -> {
            val seed = startFrameBlock()
            val seedSlab = FluidForm.Slab(seed, FluidCornerRadii.all(seed.minDimension / 2f))
            dropRestSlab(seedSlab, panel, fluidMenuExpansionProgress(p), 0f, 0f)
          }
          else -> fluidMenuButtonTravel(source, to, toRadius, expansionOrigin, p)
        }
        // Un'inversione a metà non sposta il profilo: l'accento si spegne mentre il vetro si ritira.
        val weight = unitRamp(p, FluidMotion.MenuButtonBubble, FluidMotion.MenuButtonPanel)
        val swollen = fluidMenuOpeningOvershoot(base, to, source, age, inflation.widthRoom)
        if (swollen == base) base else base.copy(frame = lerp(base.frame, swollen.frame, weight))
      }
    }
  }

  /**
   * Il fotogramma di partenza di QUESTO istante, in coordinate dell'host: il tasto premuto che torna
   * a riposo mentre il viaggio corre. Fase di disegno.
   */
  fun startFrame(): Rect {
    val a = anchor ?: return seed ?: to
    val r = a.groupBounds ?: lerp(a.pressedBounds, a.restBounds, anchorRelax.value.coerceIn(0f, 1f))
    return r.translate(-hostOrigin.x, -hostOrigin.y)
  }

  // --- La nascita di Apple (sessione contestuale, fase tasto) --------------------------------------------------------

  /** Il tasto premuto del gruppo, in coordinate dell'host. */
  private fun birthTrigger(): Rect {
    val r = anchor?.restBounds ?: return to
    return r.translate(-hostOrigin.x, -hostOrigin.y)
  }

  /** La goccia sul tasto premuto del gruppo, in coordinate dell'host ([fluidGroupBirthDrop]). */
  private fun birthDrop(): Rect = fluidGroupBirthDrop(birthTrigger())

  /**
   * La sagoma della nascita a [ms]: il tasto come B1 (a), il gruppo come B1 (b). Null dalla fine: il pannello. Con [lead]
   * quella da chiedere alla goccia (in anticipo, perche' quella che si vede sia Apple); senza, quella che si vede.
   */
  private fun birthSlabAt(ms: Float, lead: Boolean = true): FluidForm.Slab? {
    val a = anchor ?: return null
    val group = a.groupBounds
    val age = if (lead) birthLeadAge(ms) else ms
    return if (group != null) {
      fluidGroupBirthSlab(group.translate(-hostOrigin.x, -hostOrigin.y), birthTrigger(), to, toRadius, ms, lead, age)
    } else {
      fluidButtonBirthSlab(startFrame(), to, toRadius, ms, lead, age)
    }
  }

  /**
   * L'istante dell'orologio a cui leggere l'anticipo della sagoma chiesta alla goccia ([FluidButtonBirthProfile.FarLead]),
   * all'istante [ms] (S4g, NO 2). L'anticipo compensa il ritardo che la goccia accumula, ed e' tarato al banco, dove la goccia
   * prende il primo campione al secondo fotogramma a 60 Hz ([FluidMenuDropOnTimeMillis]): vede la sagoma cambiare al primo,
   * campiona al secondo (`runLiquid`, `TodayLiquidDriver`), e fino ad allora si disegna la sagoma chiesta.
   *
   * Sul Tab S9 la goccia puo' partire piu' tardi (i primi fotogrammi sono lenti, e c'e' uno stallo al suo primo disegno): con
   * l'anticipo letto sull'orologio la sagoma disegnata nell'attesa, e quella su cui la goccia si posa, correvano avanti ad
   * Apple, poi la goccia partiva ferma dietro di lei. Il ritardo oltre quello del banco si sconta: nell'attesa l'anticipo resta
   * quello del banco, e dal primo campione conta dall'orologio meno il ritardo in piu'. Al banco nulla cambia. Simulato coi due
   * bordi della goccia (`strumenti/anticipo_tasto.py`): con la goccia al quarto fotogramma lo scarto da Apple da 67 ms scende
   * da 0,124 a 0,060, al banco resta 0,030.
   */
  private fun birthLeadAge(ms: Float): Float {
    if (dropLateMs >= 0f) return ms - dropLateMs
    if (dropPhysics?.liquid?.sampling == true) {
      dropLateMs = (dropPendingMs - FluidMenuDropOnTimeMillis).coerceAtLeast(0f)
      return ms - dropLateMs
    }
    dropPendingMs = ms
    return min(ms, FluidMenuDropOnTimeMillis)
  }

  /** La superficie di questo viaggio ([install]): per sapere quando la sua goccia parte ([birthLeadAge]). */
  private var dropPhysics: FluidPhysicsState? = null

  /** Il ritardo della goccia oltre quello del banco, deciso al suo primo campione, o -1 prima; l'ultimo istante senza. */
  private var dropLateMs = -1f
  private var dropPendingMs = 0f

  /**
   * La sagoma di questo istante con la nascita accesa: in apertura quella di Apple all'istante dell'orologio; in chiusura
   * il ritorno dei menu ([fluidMenuReturnSlab], i 233 ms di B1 a) verso la sorgente, dal pannello o dalla sagoma fermata al
   * congedo. Null a riposo.
   */
  private fun birthTravel(): FluidForm.Slab? {
    if (!closing) return birthSlabAt(birthClock.value)
    val source = startFrame()
    val from = FluidForm.Slab(source, FluidCornerRadii.all(source.minDimension / 2f))
    val home = backHome ?: frozen ?: FluidForm.Slab(to, FluidCornerRadii.all(toRadius))
    val q = (progress.value / frozenProgress.coerceAtLeast(ProgressThreshold)).coerceIn(0f, 1f)
    return fluidMenuReturnSlab(from, home, q, wrapSource = true)
  }

  /**
   * Il contorno della nascita, per `driveExternally(travelWarp = ...)`: nel gruppo la goccia con la lente, il fagiolo e
   * l'uovo storto con la coda verso il tasto ([fluidGroupBirthWarp]); al congedo a meta' nascita quello di quell'istante,
   * che si spegne mentre il ritorno lascia la sagoma fermata. Il tasto singolo non ne ha: B1 (a) e' un rettangolo
   * arrotondato che cresce, senza uovo.
   */
  private val warpBlock: () -> FluidDropWarp? = warp@{
    if (!born || !fromGroup) return@warp null
    if (closing) {
      if (frozenMillis < 0f) return@warp null
      val slab = birthTravel() ?: return@warp null
      val q = (progress.value / frozenProgress.coerceAtLeast(ProgressThreshold)).coerceIn(0f, 1f)
      return@warp fluidGroupBirthWarpFading(birthTrigger(), to, slab, frozenMillis, q)
    }
    val ms = birthClock.value
    val slab = birthSlabAt(ms) ?: return@warp null
    fluidGroupBirthWarp(birthTrigger(), to, slab, ms)
  }

  /**
   * Ferma la sagoma della nascita al congedo, nell'istante in cui si decide (vedi [retarget]): quella che si vede, senza
   * l'anticipo per la goccia. Con l'anticipo il ritorno partiva da una sagoma piu' avanti di quella sullo schermo, e il
   * corpo cresceva ancora del 7% per due fotogrammi prima di tornare (primo giro della fase tasto, `interrotto-gruppo`).
   */
  private fun freezeBirth() {
    val ms = birthClock.value
    val slab = if (ms < fluidMenuBirthEndMillis(fromGroup)) birthSlabAt(ms, lead = false) else null
    frozen = slab
    frozenProgress = if (slab != null) progress.value.coerceAtLeast(ProgressThreshold) else 1f
    frozenMillis = if (slab != null) ms else -1f
  }

  /**
   * L'apertura con la nascita: l'orologio fino alla fine, il progresso del viaggio sul profilo di Apple, la messa a fuoco
   * (lineare in 270 ms per il tasto e per il gruppo, come tutti i menu da M6), l'inchiostro che riprende da dove si trova.
   * L'orologio e' in ms veri: il tasto e il gruppo finiscono tutti e due a [FluidMotion.MenuBirthMillis] (M6), ognuno col suo
   * profilo letto al suo passo ([FluidMenuBirthPace]).
   * Un menu riaperto a meta' chiusura riprende la nascita dall'istante del suo progresso.
   */
  private suspend fun openBirth(): Unit = coroutineScope {
    val group = fromGroup
    val end = fluidMenuBirthEndMillis(group)
    val from = progress.value
    val start = if (from <= ProgressThreshold) birthClock.value.coerceIn(0f, end) else fluidMenuBirthMillisAt(group, from)
    birthClock.snapTo(start)
    frozen = null
    frozenProgress = 1f
    frozenMillis = -1f
    // Un menu riaperto a meta' chiusura: la goccia insegue gia', l'anticipo e' quello dell'orologio. Un'apertura nuova lo
    // decide al primo campione della goccia ([birthLeadAge]).
    if (from > ProgressThreshold) {
      dropLateMs = 0f
    } else {
      dropLateMs = -1f
      dropPendingMs = start
    }
    val remaining = (end - start).coerceAtLeast(1f)
    val millis = ceil(remaining).toInt()
    launch { birthClock.animateTo(end, tween(millis, easing = LinearEasing)) }
    launch {
      val f = focus.value
      val spec = if (group) {
        tween<Float>((FluidMotion.ContextMenuFocusMillis * (1f - f)).toInt().coerceAtLeast(1),
          easing = FluidMotion.ContextMenuFocusEasing)
      } else {
        tween((FluidMotion.MenuContentFocusMillis * (1f - f)).roundToInt(), easing = LinearEasing)
      }
      focus.animateTo(1f, spec)
    }
    launch {
      val visibility = contentVisibility
      val duration = (FluidMotion.MenuContentExitMillis * (1f - visibility.value)).roundToInt()
      visibility.animateTo(1f, tween(duration, easing = LinearEasing))
    }
    // Il superamento e' nel profilo di Apple: l'accento del viaggio di prima non serve.
    launch { openingAge.snapTo(1f) }
    val relax = anchorRelax
    if (relax.value < 1f) launch { relax.animateTo(1f, FluidMotion.snappy()) }
    val span = 1f - from
    if (span > 0.0001f) {
      progress.animateTo(
        1f,
        tween(millis, easing = Easing { f -> (fluidMenuBirthProgress(group, start + f * remaining) - from) / span }),
      )
    } else {
      progress.snapTo(1f)
    }
  }

  /**
   * Il congedo con la nascita: il ritorno di 233 ms dal pannello fermo (o la molla dei menu liquidi da una nascita a
   * meta'), le voci che si sfocano subito ma restano dentro il vetro fino a ~67 ms e se ne vanno entro ~167
   * ([fluidContextExitInkSpec], l'inchiostro di B1 a, lo stesso del contestuale).
   */
  private suspend fun closeBirth(velocity: Float): Unit = coroutineScope {
    birthClock.stop()
    launch { focus.animateTo(0f, fluidMenuReturnFocusSpec(focus.value)) }
    launch {
      val visibility = contentVisibility
      visibility.animateTo(0f, fluidContextExitInkSpec(visibility.value))
    }
    val spec = if (returningOnContour && progress.value == 1f) {
      fluidMenuReturnSpec()
    } else {
      androidx.compose.animation.core.spring<Float>(FluidMotion.DropJourneyDamping, FluidMotion.MenuLiquidCloseStiffness)
    }
    progress.animateTo(0f, spec, initialVelocity = velocity)
  }

  /**
   * Prepara un'apertura: l'ancora (o il seme), il pannello e il gonfiore. Non tocca [progress]: un
   * menu riaperto mentre si chiudeva riparte da dove si trova.
   *
   * @param freshStart un'apertura nuova (non la riapertura di un menu che si stava chiudendo, ne' una
   *   seconda chiamata per la stessa apertura): la pressione dell'ancora riparte dal tasto premuto.
   */
  fun prepare(
    anchor: FluidMenuAnchor?,
    hostOrigin: Offset,
    panel: Rect,
    radius: Float,
    inflation: FluidMenuInflation,
    seed: Rect? = null,
    freshStart: Boolean = true,
    liquidMenu: Boolean = false,
    expansionOrigin: Offset = panel.center,
    /**
     * La nascita di Apple ([born]): il tasto come B1 (a), il gruppo come la graffetta B1 (b). Vale solo per un menu liquido
     * con un'ancora.
     */
    appleBirth: Boolean = false,
    /**
     * F7.30: dare subito all'ancora la fase delle sue facce ([attachAnchorPhase]). Falso col menu tenuto pronto, che la da'
     * nella misura: la' la dava la nascita di prima (il corpo nasceva nella misura), dopo che la barra aveva gia' valutato i
     * layer delle sue icone in quel fotogramma; se la fase arriva prima, le icone del gruppo seguono la nascita e il
     * fotogramma non e' piu' quello di prima.
     */
    anchorPhase: Boolean = true,
  ) {
    if (anchor != null && (freshStart || this.anchor !== anchor)) {
      // Una partenza nuova: la pressione si scioglie da qui. Un `Animatable` nuovo e non uno snapTo,
      // che e' sospeso: la partenza deve essere giusta gia' al primo fotogramma, che arriva prima di
      // qualunque coroutine.
      anchorRelax = Animatable(if (anchor.pressedBounds == anchor.restBounds) 1f else 0f, ProgressThreshold)
    }
    if (freshStart) {
      backPull = Animatable(0f, ProgressThreshold)
      backHome = null
      returnFace = 0f
      returnGroupFace.floatValue = 1f
    }
    if (liquidMenu && freshStart) {
      contentVisibility = Animatable(1f, ProgressThreshold)
      openingAge = Animatable(0f, ProgressThreshold)
      returningOnContour = false
      if (appleBirth) {
        // Un `Animatable` nuovo e non uno snapTo, come `anchorRelax`: il primo fotogramma arriva prima di qualunque coroutine.
        birthClock = Animatable(0f, 0.5f)
        frozen = null
        frozenProgress = 1f
        frozenMillis = -1f
        dropLateMs = -1f
        dropPendingMs = 0f
      }
    }
    this.appleBirth = appleBirth
    groupMenu = anchor?.groupBounds != null
    this.anchor = anchor
    this.hostOrigin = hostOrigin
    this.to = panel
    this.toRadius = radius
    this.inflation = inflation
    this.seed = seed
    this.liquidMenu = liquidMenu
    this.expansionOrigin = expansionOrigin
    if (anchorPhase) attachAnchorPhase()
  }

  /** La fase delle facce dell'ancora di questo viaggio: la leggono la barra e l'host, in disegno. */
  fun attachAnchorPhase() {
    anchor?.groupProgress = progressBlockForGroup
    anchor?.groupFacesAbove = groupFacesAboveBlock
  }

  /**
   * Quanto il vetro disegnato e' gia' la capsula del gruppo ([fluidMenuGroupFaceCover]): lo scrive l'host, che ha la superficie.
   * Di serie 1: senza l'host conta solo il progresso, come prima.
   */
  var groupCover: () -> Float = { 1f }

  // Il ritorno lascia il gruppo spento finche' il vetro non torna capsula, e lo riaccende con lei (S4b, NO 4): le icone le
  // disegna l'host sopra il vetro ([groupFacesAboveBlock]), e alla consegna sono gia' piene. Tornano quando il vetro e' la
  // capsula, tutte e tre insieme (S4f, NO 3). In chiusura la fase si legge soltanto: la scrive [noteGroupGlass].
  private val progressBlockForGroup: () -> Float = {
    if (closing) returnGroupFace.floatValue else faceProgress
  }

  /**
   * La superficie del menu ha appena disegnato il vetro: al ritorno dal gruppo la fase delle icone scende con lui
   * ([fluidMenuGroupFaceReturn], [groupCover]) e non risale. E' l'unico scrittore della fase (S4g-quater, d): fino a S4g-ter la
   * aggiornava chi la leggeva per primo (la barra nel suo strato, l'host, le voci nel disegno), e sul Tab S9 un fotogramma
   * mostrava le tre icone piene sopra le voci ancora vive (chiaro f0129, scuro f0119), che al banco non c'era. Ora la barra legge
   * la fase del vetro gia' disegnato (al piu' un fotogramma dopo), le voci quella di questo fotogramma: le icone non possono
   * essere avanti alle voci. Fase di disegno, prima del vetro.
   */
  fun noteGroupGlass() {
    if (!closing || !groupMenu || anchor?.groupBounds == null) return
    val cover = groupCover()
    val ink = contentVisibility.value
    // Le icone non aspettano il progresso quando le voci sono gia' spente e il vetro e' gia' la capsula (S4i, d).
    val phase = fluidMenuGroupFacePhase(progress.value, cover, ink)
    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
      val was = returnGroupFace.floatValue
      if (phase < was) returnGroupFace.floatValue = phase
      GlassFrameDiagnostics.event("menu.group", this) {
        "phase=$phase latch=${min(was, phase)} progress=${progress.value} ink=$ink cover=$cover"
      }
    }
  }
  private val groupFacesAboveBlock: () -> Boolean = { closing }

  /** Mette la finestra di [physics] al servizio di questo viaggio. Gratis se gli estremi non cambiano. */
  fun install(physics: FluidPhysicsState) {
    val a = anchor
    dropPhysics = physics
    physics.useSampledDropFrame = liquidMenu && a != null
    // La goccia del tasto singolo e' piu' tesa (B1 a: una sagoma netta e rapidissima); quella del gruppo un poco (M6: la
    // graffetta al passo del tasto, `FluidContextBirthProfile.DropReachDp`); le altre quella di serie.
    physics.dropAnchorReachDp = when {
      born && !fromGroup -> FluidButtonBirthProfile.DropReachDp
      born -> FluidContextBirthProfile.DropReachDp
      else -> FluidMotion.DropAnchorReachDp
    }
    // Il `from` e' fisso per un'apertura (il tasto premuto, o il seme): e' il segnaposto con cui
    // `driveExternally` riconosce la stessa corsa. La partenza vera, viva, la da' [startFrame].
    // F1B.3: il segnaposto ha la taglia del tasto a riposo (vedi [fluidMenuOriginFrame]).
    val start = if (a != null && born && a.groupBounds != null) {
      // La nascita del gruppo e' ancorata alla goccia sul tasto anche a progresso oltre l'1 (vedi `dropAnchorNow`).
      birthDrop()
    } else if (a != null) {
      val frame = a.groupBounds ?: fluidMenuOriginFrame(rest = a.restBounds, pressed = a.pressedBounds)
      frame.translate(-hostOrigin.x, -hostOrigin.y)
    } else {
      seed ?: to
    }
    // Tondo per costruzione: il tasto e' una capsula, la goccia del contestuale un cerchio.
    val from = FluidForm.Slab(
      frame = start,
      cornerRadii = FluidCornerRadii.all(start.minDimension / 2f),
    )
    physics.driveExternally(
      from = from,
      to = FluidForm.Slab(to, FluidCornerRadii.all(toRadius)),
      progress = progressBlock,
      overshootInflationX = if (liquidMenu) 0f else inflation.x,
      overshootInflationY = if (liquidMenu) 0f else inflation.y,
      startFrame = if (a != null) startFrameBlock else null,
      travelSlab = pulledTravelBlock.takeIf { liquidMenu },
      travelWarp = warpBlock.takeIf { born },
    )
  }

  /** La sagoma del viaggio tirata dal gesto Indietro ([backPulled]). */
  private val pulledTravelBlock: () -> FluidForm.Slab? = { backPulled(travelBlock()) }

  /**
   * Cambia verso. Chiamata nel momento in cui si decide (il gesto, il congedo, o la composizione che
   * se ne accorge), MAI dopo: la velocita' si legge qui, finche' la molla vecchia e' viva.
   *
   * [onContour]: il congedo torna sul contorno (la goccia liquida spenta) anche a meta' corsa. Lo chiede il contestuale
   * (S4c): a meta' nascita il ritorno liquido con la molla 0,72/900 faceva oscillare la goccia mentre si stringeva, e la
   * sagoma ricresceva di un decimo del pannello (sul Tab S9 la goccia piccola e poi il pannello all'80%, f0516–f0517).
   */
  fun retarget(t: Float, onContour: Boolean = false) {
    if (target == t) return
    // A pannello posato parte il ritorno rapido scelto per il tasto. A metà corsa
    // si conserva il contorno che si sta già seguendo, anche se cambia il verso.
    if (liquidMenu) {
      if (t == 0f && (onContour || (!progress.isRunning && progress.value == 1f))) returningOnContour = true
      // Un menu nato come Apple riaperto a meta' congedo riprende la nascita ([openBirth]), e con lei la goccia (S4k): col
      // ritorno sul contorno ancora acceso la goccia restava spenta (`FluidMenuReturnSurface`) e il ritaglio delle voci con lei.
      if (t == 1f && (progress.value <= 0f || born)) returningOnContour = false
    }
    // La sagoma della nascita si ferma ADESSO: dal prossimo fotogramma la chiusura parte da lei, non dal pannello pieno.
    if (born && t == 0f) freezeBirth()
    // Un ritorno nuovo parte con le icone del gruppo spente: le riaccende il vetro che torna capsula ([noteGroupGlass]).
    if (t == 0f) returnGroupFace.floatValue = 1f
    seedVelocity = progress.velocity
    target = t
  }

  /**
   * Corre verso [target]. Sospende finche' non arriva; cancellabile (un [retarget] la sostituisce). Sull'orologio costante
   * dei menu ([FluidSteadyFrameClock]): un fotogramma lungo, come i primi a 30 Hz sul Tab S9, avanza al piu' di 1/30 s
   * (S4f, NO 1).
   */
  suspend fun run(reducedMotion: Boolean, withLens: Boolean = liquidMenu) {
    withContext(fluidSteadyFrames(kotlin.coroutines.coroutineContext)) { runSteady(reducedMotion, withLens) }
  }

  private suspend fun runSteady(reducedMotion: Boolean, withLens: Boolean) {
    val t = target
    val v = seedVelocity
    seedVelocity = 0f
    if (reducedMotion) {
      anchorRelax.snapTo(1f)
      progress.snapTo(t)
      focus.snapTo(t)
      contentVisibility.snapTo(t)
      openingAge.snapTo(1f)
      birthClock.snapTo(BirthDoneMillis)
      return
    }
    if (born && withLens) {
      if (t >= 1f) openBirth() else closeBirth(v)
      return
    }
    coroutineScope {
      if (withLens) launch {
        val duration = (FluidMotion.MenuContentFocusMillis * (1f - focus.value)).roundToInt()
        val spec = if (t == 0f) fluidMenuReturnFocusSpec(focus.value) else tween(duration, easing = LinearEasing)
        focus.animateTo(t, spec)
      }
      if (withLens) launch {
        val visibility = contentVisibility
        val duration = (FluidMotion.MenuContentExitMillis * (1f - visibility.value)).roundToInt()
        val spec = if (t == 0f) fluidMenuReturnInkSpec(visibility.value) else tween(duration, easing = LinearEasing)
        visibility.animateTo(t, spec)
      }
      if (liquidMenu && !returningOnContour && openingAge.value < 1f) launch {
        val age = openingAge
        val duration = (FluidMotion.MenuOvershootEndMillis * (1f - age.value)).roundToInt()
        age.animateTo(1f, tween(duration, easing = LinearEasing))
      }
      if (t >= 1f) {
        val relax = anchorRelax
        if (relax.value < 1f) launch { relax.animateTo(1f, FluidMotion.snappy()) }
        // La raccolta e la risalita conservano la molla d'andata. L'accento ha un orologio distinto.
        progress.animateTo(1f, FluidMotion.dropOpen(), initialVelocity = v)
      } else {
        val spec = if (returningOnContour && progress.value == 1f) {
          fluidMenuReturnSpec()
        } else if (liquidMenu) {
          androidx.compose.animation.core.spring<Float>(FluidMotion.DropJourneyDamping, FluidMotion.MenuLiquidCloseStiffness)
        } else {
          FluidMotion.dropClose<Float>()
        }
        progress.animateTo(0f, spec, initialVelocity = v)
      }
    }
  }

  /** Dimentica l'ancora a viaggio finito: un menu chiuso non tiene in mano un tasto che non c'e'. */
  fun clearAnchor() {
    anchor = null
    seed = null
  }

  private companion object {
    const val ProgressThreshold = 0.001f

    /** L'orologio di una nascita finita (o mai cominciata): oltre la fine di tutte e due. */
    const val BirthDoneMillis = 10_000f
  }
}
