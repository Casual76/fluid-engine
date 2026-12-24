package dev.antigravity.fluidglass.so1

import android.graphics.Bitmap
import android.graphics.Rect

private fun lin(v: Int): Double { val c = v / 255.0; return if (c <= .04045) c / 12.92 else Math.pow((c + .055) / 1.055, 2.4) }
private fun luma(p: Int) = .2126 * lin(p shr 16 and 255) + .7152 * lin(p shr 8 and 255) + .0722 * lin(p and 255)
private fun contrast(a: Double, b: Double) = (maxOf(a, b) + .05) / (minOf(a, b) + .05)
private fun diff(a: Int, b: Int) = maxOf(kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)), kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)), kotlin.math.abs((a and 255) - (b and 255)))

/**
 * Il rapporto di contrasto **nel punto peggiore** attorno alle lettere: [with] ha l'inchiostro, [without] la stessa cosa senza. L'inchiostro
 * e' il colore mediano dei punti che cambiano di piu' (quello pieno); il fondo, per ogni punto del tratto, la media 3x3 della foto senza
 * scritte. Torna il minimo e il primo percentile; nullo se non c'e' niente di scritto.
 */
internal fun worstContrast(with: Bitmap, without: Bitmap, area: Rect): Pair<Double, Double>? {
  val points = ArrayList<IntArray>(); var top = 0
  for (y in area.top until area.bottom) for (x in area.left until area.right) {
    val d = diff(with.getPixel(x, y), without.getPixel(x, y))
    if (d > 24) { points += intArrayOf(x, y, d); if (d > top) top = d }
  }
  if (points.size < 20) return null
  val full = points.filter { it[2] >= .8 * top }.map { luma(with.getPixel(it[0], it[1])) }.sorted()
  val ink = full[full.size / 2]
  val ratios = points.filter { it[2] >= .5 * top }.map { (x, y) ->
    var sum = 0.0
    for (j in -1..1) for (i in -1..1) sum += luma(without.getPixel((x + i).coerceIn(0, without.width - 1), (y + j).coerceIn(0, without.height - 1)))
    contrast(ink, sum / 9.0)
  }.sorted()
  return ratios.first() to ratios[ratios.size / 100]
}
