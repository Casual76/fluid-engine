package dev.antigravity.fluidglass.guide

import android.graphics.PathMeasure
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
import androidx.compose.ui.graphics.asAndroidPath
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
  if (guide.glassPieces <= 0) return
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
 * suo filo, chiaro dentro e scuro fuori, perche' si veda su ogni sabbia. Le gocce che si toccano hanno un filo solo, e fra loro non restano buchi. Col
 * contrasto alto il filo e' piu' largo e pieno.
 */
@Composable
private fun PlainGuide(guide: GuideState) {
  val outline = remember { PlainOutline() }; val strong = LocalFluidSystemContrast.current > 0f
  Spacer(Modifier.fillMaxSize().drawBehind {
    val all = outline.of(guide.pieces); val a = guide.strength; val line = 1.dp.toPx()
    drawPath(all, Color.White.copy(alpha = DropVeil * a))
    drawPath(all, Color.Black.copy(alpha = (if (strong) .8f else .22f) * a), style = Stroke((if (strong) 5f else 3f) * line))
    drawPath(all, Color.White.copy(alpha = (if (strong) 1f else .85f) * a), style = Stroke((if (strong) 2.4f else 1.4f) * line))
  })
}

/**
 * La sagoma delle gocce senza vetro vero: unite dove si toccano. Tirandone una, fra tre gocce ancora attaccate si apre un triangolo di sabbia col suo
 * filo: col ponte non c'e' mai, e qui sembra un difetto. Un contorno che sta dentro un altro quindi non si disegna.
 */
internal class PlainOutline {
  private val all = Path(); private val one = Path(); private val outer = Path()
  private val measure = PathMeasure(); private val at = FloatArray(2)

  fun of(pieces: List<FluidForm.Slab>): Path {
    all.reset()
    for (p in pieces) { one.reset(); one.addRoundRect(RoundRect(p.frame, CornerRadius(p.cornerRadii.topLeft))); all.op(all, one, PathOperation.Union) }
    // Un buco vuole almeno tre gocce: con meno non si guarda.
    val rings = if (pieces.size < 3) return all else rings(all)
    if (rings.size < 2) return all
    outer.reset()
    for (r in rings) if (rings.none { it !== r && it.holds(r.xs[0], r.ys[0]) }) outer.addPath(r.path)
    return outer
  }

  /** Un contorno chiuso, e i suoi punti ogni pochi pixel. */
  private class Ring(val path: Path, val xs: FloatArray, val ys: FloatArray) {
    fun holds(x: Float, y: Float): Boolean {
      var inside = false; var j = xs.lastIndex
      for (i in xs.indices) { if ((ys[i] > y) != (ys[j] > y) && x < (xs[j] - xs[i]) * (y - ys[i]) / (ys[j] - ys[i]) + xs[i]) inside = !inside; j = i }
      return inside
    }
  }

  private fun rings(path: Path): List<Ring> {
    val found = ArrayList<Ring>(2); measure.setPath(path.asAndroidPath(), true)
    do {
      val length = measure.length; if (length <= 1f) continue
      val n = (length / 6f).toInt().coerceIn(12, 240); val xs = FloatArray(n); val ys = FloatArray(n)
      for (i in 0 until n) { measure.getPosTan(length * i / n, at, null); xs[i] = at[0]; ys[i] = at[1] }
      val ring = Path(); measure.getSegment(0f, length, ring.asAndroidPath(), true); ring.close(); found += Ring(ring, xs, ys)
    } while (measure.nextContour())
    return found
  }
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
