package dev.antigravity.fluidengine.ui.fluidphysics

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldGeometry
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldPlan
import dev.antigravity.fluidengine.ui.glass.field.GlassFieldSample
import dev.antigravity.fluidengine.ui.glass.field.GlassShadowContour
import dev.antigravity.fluidengine.ui.glass.field.glassPairIndex
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// Il limite riguarda la discretizzazione del contorno, in pixel del layer.
// Anche su una lastra molto grande ogni raccordo ha al massimo 64 × 64 celle.
private const val CellRadiusPx = 2f
private const val MaxDepth = 6

/**
 * Solo per la scelta del destinatario del down sul vetro. Il clip del contenuto
 * è l'unione delle lastre. Lo shader può riempire anche lo spazio fra loro.
 * La forma nuova serve a Compose prima della consegna del primo evento.
 */
internal class FluidGlassTouchShape {
  private val field = GlassFieldPlan()
  private val sample = GlassFieldSample()
  private var members = 0
  private val points = FloatArray(GlassShadowContour.MaxFloats)
  // Non riscrivere il path che il layer sta ancora usando. Alternare le
  // due forme invalida il suo outline senza allocare un path a ogni passo.
  private val contours = Array(2) { Path() }
  private val shapes = Array(2) { FluidPhysicsClipShape(contours[it], null) }
  private var slot = 0
  private var source: Shape? = null
  private var result: Shape? = null
  private var lastLiquid = false

  // Il piano riusa le proprie tabelle e cambia identità del clip a ogni
  // geometria nuova. Anche il contorno per i tocchi resta fermo a riposo.
  fun resolve(plan: PhysicsRenderPlan, liquid: Boolean, maskInShader: Boolean): Shape {
    if (!maskInShader || plan.pieceCount < 2) return plan.clipShape
    if (source === plan.clipShape && lastLiquid == liquid) return checkNotNull(result)
    source = plan.clipShape
    lastLiquid = liquid
    val current = if (hasBlend(plan, liquid)) fused() else plan.clipShape
    result = current
    return current
  }

  private fun hasBlend(plan: PhysicsRenderPlan, liquid: Boolean): Boolean {
    if (liquid) {
      physicsFieldPlan(plan, 1f, field)
    } else {
      // Full classico: sono gli stessi ingressi di SlabGroupRefraction,
      // con angoli circolari e il raggio già ridotto dalla compenetrazione.
      field.clear()
      val rects = plan.pieceRects
      val radii = plan.pieceRadii
      for (i in 0 until plan.pieceCount) {
        val a = i * 4
        field.add(rects[a], rects[a + 1], rects[a + 2], rects[a + 3],
          radii[a], radii[a + 1], radii[a + 2], radii[a + 3], if (i == 0) 0f else plan.pieceBlend[i], 0f)
      }
    }
    if (field.paired) return field.pairReach > 0f
    for (i in 1 until field.count) if (field.blend[i] > 0f) return true
    return false
  }

  private fun fused(): Shape {
    slot = 1 - slot
    val path = contours[slot]
    path.rewind()
    val rect = field.rects
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (i in 0 until field.count) {
      val a = i * 4
      // Tutti i contorni sono orari. Con il riempimento non nullo si sommano
      // senza annullarsi nelle sovrapposizioni.
      val size = GlassShadowContour.slab(rect[a], rect[a + 1], rect[a + 2], rect[a + 3], field.radii, a, field.smooth[i], points)
      path.moveTo(points[0], points[1])
      for (j in 1 until size) path.lineTo(points[2 * j], points[2 * j + 1])
      path.close()
      if (field.paired) continue
      val k = field.blend[i]
      val l = rect[a] - rect[a + 2]
      val t = rect[a + 1] - rect[a + 3]
      val r = rect[a] + rect[a + 2]
      val b = rect[a + 1] + rect[a + 3]
      // Una parte nuova può nascere solo entro k da entrambi i corpi.
      // Si valuta il campo fino al pezzo corrente, una zona per aggiunta.
      if (k > 0f) {
        members = i + 1
        val x0 = max(l, left) - k
        val y0 = max(t, top) - k
        val x1 = min(r, right) + k
        val y1 = min(b, bottom) + k
        if (x1 > x0 && y1 > y0) {
          val w = x1 - x0
          val h = y1 - y0
          patch(path, x0, y0, x1, y1, sqrt(w * w + h * h) * .5f, 0,
            distance(x0, y0), distance(x1, y0), distance(x1, y1), distance(x0, y1))
        }
      }
      // Il minimo raccordato si allarga al più di k/4 (GlassFieldGeometry.smoothMin).
      left = min(l, left) - k * .25f
      top = min(t, top) - k * .25f
      right = max(r, right) + k * .25f
      bottom = max(b, bottom) + k * .25f
    }
    if (field.paired) joints(path)
    return shapes[slot]
  }

  // R40 · E2: con un raggio per coppia una parte nuova nasce solo entro quel raggio da tutti e due i pezzi della coppia.
  // Una zona per coppia, sul campo intero: le zone si sovrappongono dove si incontrano tre gocce, e il riempimento non
  // nullo le somma.
  private fun joints(path: Path) {
    val rect = field.rects
    members = field.count
    for (i in 1 until field.count) for (j in 0 until i) {
      val k = if (field.pairFold > 0f) field.pairReach else field.pairBlend[glassPairIndex(i, j)]
      if (!(k > 0f)) continue
      val a = i * 4
      val b = j * 4
      val x0 = max(rect[a] - rect[a + 2], rect[b] - rect[b + 2]) - k
      val y0 = max(rect[a + 1] - rect[a + 3], rect[b + 1] - rect[b + 3]) - k
      val x1 = min(rect[a] + rect[a + 2], rect[b] + rect[b + 2]) + k
      val y1 = min(rect[a + 1] + rect[a + 3], rect[b + 1] + rect[b + 3]) + k
      if (x1 > x0 && y1 > y0) {
        val w = x1 - x0
        val h = y1 - y0
        patch(path, x0, y0, x1, y1, sqrt(w * w + h * h) * .5f, 0,
          distance(x0, y0), distance(x1, y0), distance(x1, y1), distance(x0, y1))
      }
    }
  }

  private fun distance(x: Float, y: Float): Float {
    if (field.paired) GlassFieldGeometry.field(field, x, y, sample)
    else GlassFieldGeometry.field(members, field.rects, field.radii, field.blend, field.smooth, x, y, sample)
    return sample.distance
  }

  // Suddivisione adattiva della sola zona di raccordo. Le celle lontane
  // dal bordo sono piene o vuote. I quattro figli condividono i campioni.
  private fun patch(
    path: Path, l: Float, t: Float, r: Float, b: Float, radius: Float, depth: Int,
    tl: Float, tr: Float, br: Float, bl: Float,
  ) {
    val x = (l + r) * .5f
    val y = (t + b) * .5f
    val d = distance(x, y)
    if (d >= radius) return
    if (d <= -radius) {
      path.moveTo(l, t)
      path.lineTo(r, t)
      path.lineTo(r, b)
      path.lineTo(l, b)
      path.close()
      return
    }
    if (radius > CellRadiusPx && depth < MaxDepth) {
      val half = radius * .5f
      val top = distance(x, t)
      val left = distance(l, y)
      val bottom = distance(x, b)
      val right = distance(r, y)
      patch(path, l, t, x, y, half, depth + 1, tl, top, d, left)
      patch(path, x, t, r, y, half, depth + 1, top, tr, right, d)
      patch(path, l, y, x, b, half, depth + 1, left, d, bottom, bl)
      patch(path, x, y, r, b, half, depth + 1, d, right, br, bottom)
      return
    }
    // Interpola lo zero fra i vertici di segno opposto. Quando il campo
    // tocca soltanto lo zero, due lobi tangenti non formano un ponte.
    if (tl >= 0f && tr >= 0f && br >= 0f && bl >= 0f) return
    if (d >= 0f && (tl < 0f) == (br < 0f) && (tr < 0f) == (bl < 0f) && (tl < 0f) != (tr < 0f)) {
      // I due vertici coperti sono opposti e il centro è vuoto:
      // lascia separate le due punte invece di chiudere la diagonale.
      val upper = cut(l, r, tl, tr)
      val lower = cut(l, r, bl, br)
      val left = cut(t, b, tl, bl)
      val right = cut(t, b, tr, br)
      if (tl < 0f) {
        triangle(path, l, t, upper, t, l, left)
        triangle(path, r, b, lower, b, r, right)
      } else {
        triangle(path, r, t, r, right, upper, t)
        triangle(path, l, b, l, left, lower, b)
      }
      return
    }
    if (tl < 0f) path.moveTo(l, t)
    else if (tr < 0f) path.moveTo(cut(l, r, tl, tr), t)
    else if (br < 0f) path.moveTo(r, cut(t, b, tr, br))
    else path.moveTo(cut(l, r, bl, br), b)
    if ((tl < 0f) != (tr < 0f)) path.lineTo(cut(l, r, tl, tr), t)
    if (tr < 0f) path.lineTo(r, t)
    if ((tr < 0f) != (br < 0f)) path.lineTo(r, cut(t, b, tr, br))
    if (br < 0f) path.lineTo(r, b)
    if ((br < 0f) != (bl < 0f)) path.lineTo(cut(l, r, bl, br), b)
    if (bl < 0f) path.lineTo(l, b)
    if ((bl < 0f) != (tl < 0f)) path.lineTo(l, cut(t, b, tl, bl))
    path.close()
  }

  private fun triangle(path: Path, x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float) {
    path.moveTo(x, y)
    path.lineTo(ax, ay)
    path.lineTo(bx, by)
    path.close()
  }

  // Se un estremo è esattamente sullo zero, si ferma il tratto sul
  // semispigolo interno. Il punto di tangenza resta libero.
  private fun cut(a: Float, b: Float, from: Float, to: Float): Float =
    if (from == 0f || to == 0f) (a + b) * .5f else a + (b - a) * (from / (from - to))
}
