package dev.antigravity.fluidglass.guide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidGlass
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.GlassRole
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
  if (guide.needsClear) ClearGuide(guide, backdrop)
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

@Composable
private fun PlateGuide(guide: GuideState, backdrop: GlassBackdropState) {
  Box(Modifier.fillMaxSize().fading({ guide.plateCover }) { guide.pieces }.fluidPhysicsSurface(
    state = guide.physics, backdrop = backdrop, tint = GlassDefaults.controlTint(), role = GlassRole.Interactive,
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

/** Fin dove arriva l'ombra del vetro attorno alla sagoma, con un po' di margine. */
private val GlassReach = 48.dp
