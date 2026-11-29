package dev.antigravity.fluidengine.ui.glass.field.trace

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Rect
import dev.antigravity.fluidengine.ui.fluid.fluidMenuLensBlurDp

// M1 (28/11/2026) · Lo storico dello zoom del foglio dalla sorgente (F5B.3), solo per le tracce del banco.
//
// Un foglio dal basso entra ed esce sempre dal basso, qualunque tasto lo apra (scelta di Alessio del 28/11): l'engine
// non fa più nascere un foglio dal tasto, e questi numeri e funzioni non ci sono più in `FluidGlassSheet.kt`. Le tracce
// di F5B.3 e F5B.4 (`tools/glassbench/traces/f5b-3/foglio-dal-tasto*`, `f5b-4/foglio-dal-tasto`) restano come documento
// di quelle fasi, e chi le rifà ([F5b3ZoomTraceTest], [F5b4PresentationTraceTest]) usa questa copia, uguale a com'era.

/** La sfocatura del contenuto di un foglio nato dal tasto, al massimo (σ, dp). */
internal const val HistoricSheetZoomBlurDp: Float = 6f

/** Quando il contenuto di un foglio nato dal tasto era nitido: ≈300 ms dall'apertura. */
internal const val HistoricSheetZoomSharpMillis: Float = 300f

/** La molla con cui il vetro di un foglio nato dal tasto cresceva fino al suo detent (critica, rigidezza 282). */
internal val HistoricSheetZoomSpring: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 282f, visibilityThreshold = 0.001f)

private const val HistoricSheetZoomVeilFrom: Float = 0.45f
private const val HistoricSheetZoomVeilTo: Float = 0.85f

private fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

/** Il velo di un foglio nato dal tasto a viaggio [travel] dello zoom, fino a [rest]. */
internal fun historicSheetZoomVeil(travel: Float, rest: Float): Float {
  val t = ((travel.finiteOr(1f) - HistoricSheetZoomVeilFrom) / (HistoricSheetZoomVeilTo - HistoricSheetZoomVeilFrom)).coerceIn(0f, 1f)
  return rest.finiteOr(0f).coerceIn(0f, 1f) * t * t * (3f - 2f * t)
}

/** Il riquadro del vetro di un foglio che nasceva da [source] e arrivava in [sheet], a viaggio [slide]. */
internal fun historicSheetZoomBounds(source: Rect, sheet: Rect, slide: Float): Rect {
  val s = slide.finiteOr(1f).coerceAtLeast(0f)
  val across = s.coerceAtMost(1f)
  fun l(a: Float, b: Float, f: Float) = a + (b - a) * f
  val left = l(source.left, sheet.left, across)
  val right = l(source.right, sheet.right, across)
  val top = l(source.top, sheet.top, s)
  val bottom = l(source.bottom, sheet.bottom, across)
  return Rect(left, top, kotlin.math.max(left, right), kotlin.math.max(top, bottom))
}

/** Quanto era sfocato il contenuto di un foglio nato dal tasto, da 0 a 1. */
internal fun historicSheetZoomBlurFraction(elapsedMillis: Float, slide: Float): Float {
  fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
  }
  val byTime = 1f - smooth(elapsedMillis.finiteOr(HistoricSheetZoomSharpMillis) / HistoricSheetZoomSharpMillis)
  val byShape = 1f - smooth((slide.finiteOr(1f) - 0.4f) / 0.6f)
  return kotlin.math.max(byTime, byShape).coerceIn(0f, 1f)
}

/** La sfocatura del contenuto (dp) col fuoco del ritorno. */
internal fun historicSheetZoomContentBlurDp(elapsedMillis: Float, travel: Float, focus: Float): Float =
  maxOf(HistoricSheetZoomBlurDp * historicSheetZoomBlurFraction(elapsedMillis, travel), fluidMenuLensBlurDp(focus))
