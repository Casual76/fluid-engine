package dev.antigravity.fluidglass.world

import dev.antigravity.fluidglass.contract.PlaceView
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// Quale sabbia si vede ancora quando un luogo ci sta sopra. Solo geometria, in pixel della finestra.

/**
 * La parte di finestra che un luogo opaco copre di sicuro: il suo riquadro meno 0,293 raggi per lato, dove l'angolo tondo e' gia' pieno, e un
 * pixel per la sfumatura del bordo. Li' la sabbia non si calcola: mentre un luogo si apre o si raccoglie, se no se ne pagano due intere per
 * vederne poco piu' di una. Nullo se copre meno di un quarto: quattro strisce costerebbero piu' di quello che tolgono.
 */
internal fun hole(views: List<PlaceView>, w: Int, h: Int): IntArray? = views.filter { it.alpha >= 1f }.map { v ->
  val c = v.corner * .293f + 1f; val b = v.bounds
  intArrayOf(max(0, ceil(b.left + c).toInt()), max(0, ceil(b.top + c).toInt()), min(w, floor(b.right - c).toInt()), min(h, floor(b.bottom - c).toInt()))
}.filter { it[2] > it[0] && it[3] > it[1] }.maxByOrNull { area(it) }?.takeIf { area(it) > .25f * w * h }

private fun area(r: IntArray) = (r[2] - r[0]).toFloat() * (r[3] - r[1])

/** Quello che resta attorno al buco, in al piu' quattro strisce. Si sovrappongono di due pixel: a tre quarti di risoluzione i bordi si sfumano. */
internal inline fun strips(r: IntArray, w: Int, h: Int, draw: (Int, Int, Int, Int) -> Unit) {
  val o = 2; val top = max(0, r[1] - o); val low = min(h, r[3] + o)
  if (r[1] > 0) draw(0, 0, w, r[1] + o)
  if (r[3] < h) draw(0, r[3] - o, w, h)
  if (r[0] > 0) draw(0, top, r[0] + o, low)
  if (r[2] < w) draw(r[2] - o, top, w, low)
}

/**
 * Vero se il luogo copre tutta la finestra: allora la sabbia sotto non si calcola. Un angolo tondo di raggio r lascia scoperto l'angolo della
 * finestra solo se sporge meno di r * (1 - 1/radice di 2), cioe' 0,293 r.
 */
internal fun covers(v: PlaceView, w: Int, h: Int): Boolean {
  val c = v.corner * .293f; val b = v.bounds
  return v.alpha >= 1f && b.left + c <= 0f && b.top + c <= 0f && b.right - c >= w && b.bottom - c >= h
}
