package dev.antigravity.fluidglass.guide

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
import dev.antigravity.fluidengine.ui.fluid.GlassTint
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSystemContrast
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidengine.ui.fluidphysics.fluidPhysicsSurface

/**
 * Il vetro-guida sullo schermo: un nodo grande quanto la finestra, fermo; si muove solo la forma.
 *
 * Fra il limpido e lo smerigliato l'engine passa di netto. Qui sono due superfici sulla **stessa** forma, la targa sopra la goccia: la targa
 * si smeriglia a poco a poco, e nel primo terzo di strada compare anche ([fading]). Fuori da quel terzo di secondo ce n'e' una sola.
 *
 * Il ruolo e' `Interactive` per tutte e due: e' quello che legge lo sfondo solo attorno alla forma. Con gli altri si filtrerebbe la finestra
 * intera a ogni fotogramma.
 */
@Composable
internal fun GuideSurface(guide: GuideState, backdrop: GlassBackdropState) {
  if (guide.needsClear) { if (guide.hasLens) ClearGuide(guide, backdrop) else PlainGuide(guide) }
  if (guide.needsPlate) PlateGuide(guide, backdrop)
}

@Composable
private fun ClearGuide(guide: GuideState, backdrop: GlassBackdropState) {
  // I colori sotto la goccia restano i loro: la saturazione e' per il vetro smerigliato.
  val optics = GlassDefaults.optics(GlassRole.Interactive).let { remember(it) { it.copy(vibrancy = 1f) } }
  Box(Modifier.fillMaxSize().fluidPhysicsSurface(
    state = guide.physics, backdrop = backdrop, tint = GlassDefaults.controlTint(), role = GlassRole.Interactive, optics = optics,
    intensity = { guide.strength }, glass = guide.lens.glass, ink = guide.clearInk,
  ))
}

/**
 * La goccia quando il vetro dell'engine non fa vedere che cosa c'e' sotto ([GuideState.hasLens]). Una goccia limpida senza lente e' un velo leggero col
 * suo filo, chiaro dentro e scuro fuori, perche' si veda su ogni sabbia. Le gocce che si toccano hanno un filo solo. Col contrasto alto il filo e' piu'
 * largo e pieno.
 */
@Composable
private fun PlainGuide(guide: GuideState) {
  val all = remember { Path() }; val one = remember { Path() }; val strong = LocalFluidSystemContrast.current > 0f
  Spacer(Modifier.fillMaxSize().drawBehind {
    all.reset()
    for (p in guide.pieces) { one.reset(); one.addRoundRect(RoundRect(p.frame, CornerRadius(p.cornerRadii.topLeft))); all.op(all, one, PathOperation.Union) }
    val a = guide.strength; val line = 1.dp.toPx()
    drawPath(all, Color.White.copy(alpha = DropVeil * a))
    drawPath(all, Color.Black.copy(alpha = (if (strong) .8f else .22f) * a), style = Stroke((if (strong) 5f else 3f) * line))
    drawPath(all, Color.White.copy(alpha = (if (strong) 1f else .85f) * a), style = Stroke((if (strong) 2.4f else 1.4f) * line))
  })
}

@Composable
private fun PlateGuide(guide: GuideState, backdrop: GlassBackdropState) {
  val tint = if (guide.readsSand) GlassDefaults.controlTint() else plateTint(guide.isShaded, dense = LocalFluidSystemContrast.current > 0f)
  Box(Modifier.fillMaxSize().fading({ guide.plateCover }) { guide.pieces }.fluidPhysicsSurface(
    state = guide.physics, backdrop = backdrop, tint = tint, role = GlassRole.Interactive,
    intensity = { guide.plateShare * guide.strength }, glass = FluidGlass.Regular, ink = guide.plateInk,
  ))
}

/**
 * Una superficie di vetro che svanisce davvero. Per la trasparenza serve un'immagine d'appoggio: ritagliata attorno a [pieces], e non grande
 * quanto la finestra. A trasparenza piena non c'e' ne' immagine ne' ritaglio.
 */
internal fun Modifier.fading(cover: () -> Float, pieces: () -> List<FluidForm.Slab>): Modifier = drawWithContent {
  if (cover() >= 1f) { drawContent(); return@drawWithContent }
  val margin = GlassReach.toPx(); val all = pieces(); if (all.isEmpty()) return@drawWithContent
  clipRect(all.minOf { it.frame.left } - margin, all.minOf { it.frame.top } - margin, all.maxOf { it.frame.right } + margin, all.maxOf { it.frame.bottom } + margin) {
    this@drawWithContent.drawContent()
  }
}.graphicsLayer { alpha = cover() }

/** Da Android 13 l'engine ha il vetro vero, con la lente, e legge che cosa ha sotto. Per la guida conta anche il resto: [GuideState.hasLens], [GuideState.readsSand]. */
internal val RealGlass: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Quanto e' bianca una goccia senza lente. Di piu' e le scritte chiare che ci stanno sopra non si leggono: una prova lo controlla. */
internal const val DropVeil = .16f

/** La targa quando l'engine non legge la sabbia, al sole e all'ombra: con la tinta dell'engine seguirebbe il tema. [dense] col contrasto alto: piena. */
private fun plateTint(shaded: Boolean, dense: Boolean): GlassTint {
  val body = (if (shaded) Color(0xFF2A2140) else Color(0xFFFFFBF0)).copy(alpha = .92f); val edge = if (dense) .8f else .18f
  val film = if (dense) body else if (shaded) Color(0xFF120C1C).copy(alpha = .34f) else Color.White.copy(alpha = .38f)
  return GlassTint(overlay = film, fallback = body, hairline = (if (shaded) Color.White else Color.Black).copy(alpha = edge))
}

/** Fin dove arriva l'ombra del vetro attorno alla sagoma, con un po' di margine. */
private val GlassReach = 48.dp
