package dev.antigravity.fluidengine.ui.fluid

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * F7.37 · I ritagli della forma continua che la GPU sa fare da sola.
 *
 * Sul telefono un ritaglio a un contorno con un path (la forma continua sopra i 256 px) è una maschera disegnata dalla CPU
 * per ogni disegno sotto di lui, a ogni fotogramma; un rettangolo arrotondato no (vedi [fluidClip]). Qui: quali forme
 * sono un rettangolo arrotondato, e quanto il ritaglio di [fluidClipShape] si stacca dalla curva continua.
 *
 * Densità 2,125: il Tab S9 delle tracce (340 dpi).
 */
class ContinuousCornerClipF737Test {

  private val density = Density(2.125f)
  private val ltr = LayoutDirection.Ltr

  /** La pista dello scrubber della lezione sul Tab S9: 1472 × 13 px. Prima era un path, una maschera a fotogramma. */
  @Test
  fun unaCapsulaLungaEUnRettangoloArrotondato() {
    val outline = FluidCapsuleShape.createOutline(Size(1472f, 13f), ltr, density)
    assertTrue("la capsula 1472×13 è $outline", outline is Outline.Rounded)
    val round = (outline as Outline.Rounded).roundRect
    assertEquals(6.5f, round.topLeftCornerRadius.x, 0f)
    assertEquals(6.5f, round.bottomRightCornerRadius.y, 0f)
    assertEquals(1472f, round.width, 0f)
  }

  /** Anche una capsula alta e un cerchio: il raggio è metà del lato corto. */
  @Test
  fun unaCapsulaAltaEUnCerchio() {
    val tall = FluidCapsuleShape.createOutline(Size(120f, 600f), ltr, density) as Outline.Rounded
    assertEquals(60f, tall.roundRect.topLeftCornerRadius.x, 0f)
    val circle = FluidCapsuleShape.createOutline(Size(400f, 400f), ltr, density) as Outline.Rounded
    assertEquals(200f, circle.roundRect.topRightCornerRadius.x, 0f)
  }

  /**
   * Il rettangolo arrotondato della capsula è la curva che il path disegnava: a smoothing zero ogni angolo è un quarto
   * di cerchio (una cubica sola), e i suoi punti stanno sul cerchio a meno di un centesimo di pixel.
   */
  @Test
  fun laCapsulaComeRettangoloEUgualeAlPath() {
    val h = 300f
    val r = h / 2f
    assertEquals(0f, continuousCornerSmoothing(r, h, ContinuousCornerShape.IosSmoothing), 0f)
    val points = continuousCornerPoints(Offset(0f, 0f), Offset(0f, -1f), Offset(1f, 0f), r, h, ContinuousCornerShape.IosSmoothing)
    var worst = 0f
    for (t in 0..200) {
      val p = cubicAt(points, 8, t / 200f, startAt = 6)
      worst = max(worst, abs(hypot(p.x - r, p.y - r) - r))
    }
    assertTrue("scarto dal cerchio $worst px", worst < 0.05f)
  }

  /** Una forma con lo smoothing chiesto a zero è circolare anche sopra la soglia: un rettangolo arrotondato. */
  @Test
  fun loSmoothingAZeroEUnRettangoloArrotondato() {
    val outline = ContinuousCornerShape(22.dp, smoothing = 0f).createOutline(Size(1426f, 220f), ltr, density)
    assertTrue(outline is Outline.Rounded)
    assertEquals(22f * 2.125f, (outline as Outline.Rounded).roundRect.topLeftCornerRadius.x, 1e-4f)
  }

  /** Il gruppo della scheda «Controlli» resta il path continuo: lì la forma si vede. */
  @Test
  fun unGruppoGrandeRestaIlPathContinuo() {
    val outline = ContinuousCornerShape(FluidRadius.Group).createOutline(Size(1426f, 220f), ltr, density)
    assertTrue(outline is Outline.Generic)
  }

  /** Il suo ritaglio è il rettangolo arrotondato ai raggi nominali. */
  @Test
  fun ilRitaglioDelGruppoEIlRettangoloAiRaggiNominali() {
    val outline = ContinuousCornerShape(FluidRadius.Group).fluidClipShape.createOutline(Size(1426f, 220f), ltr, density)
    assertTrue(outline is Outline.Rounded)
    val round = (outline as Outline.Rounded).roundRect
    assertEquals(22f * 2.125f, round.topLeftCornerRadius.x, 1e-4f)
    assertEquals(22f * 2.125f, round.bottomLeftCornerRadius.y, 1e-4f)
    assertEquals(1426f, round.width, 0f)
    assertEquals(220f, round.height, 0f)
  }

  /** Un foglio che arrotonda solo in alto: il ritaglio tiene gli angoli vivi in basso (Skia lo fa sulla GPU). */
  @Test
  fun unFoglioArrotondatoInAltoTieneGliAngoliVivi() {
    val sheet = ContinuousCornerShape(topStart = FluidRadius.Sheet, topEnd = FluidRadius.Sheet)
    val round = (sheet.fluidClipShape.createOutline(Size(1600f, 1800f), ltr, density) as Outline.Rounded).roundRect
    assertEquals(38f * 2.125f, round.topLeftCornerRadius.x, 1e-4f)
    assertEquals(38f * 2.125f, round.topRightCornerRadius.x, 1e-4f)
    assertEquals(0f, round.bottomLeftCornerRadius.x, 0f)
    assertEquals(0f, round.bottomRightCornerRadius.x, 0f)
  }

  /** Da destra a sinistra gli angoli si scambiano come nel path. */
  @Test
  fun daDestraASinistraGliAngoliSiScambiano() {
    val shape = ContinuousCornerShape(topStart = 30.dp, topEnd = 10.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
    val round = (shape.fluidClipShape.createOutline(Size(1400f, 600f), LayoutDirection.Rtl, density) as Outline.Rounded).roundRect
    assertEquals(10f * 2.125f, round.topLeftCornerRadius.x, 1e-4f)
    assertEquals(30f * 2.125f, round.topRightCornerRadius.x, 1e-4f)
  }

  /** Sotto i 256 px il ritaglio è il contorno della forma, uguale a `clip`: niente cambia per i pezzi piccoli. */
  @Test
  fun sottoLaSogliaIlRitaglioEIlContornoDellaForma() {
    val shape = ContinuousCornerShape(FluidRadius.Card)
    val size = Size(200f, 120f)
    assertEquals(shape.createOutline(size, ltr, density), shape.fluidClipShape.createOutline(size, ltr, density))
  }

  /** Le altre forme non cambiano: [fluidClip] è `clip`. */
  @Test
  fun leAltreFormeNonCambiano() {
    assertSame(RectangleShape, RectangleShape.fluidClipShape)
  }

  /** Uguale per valore, come la forma: una chiave stabile per i modificatori. */
  @Test
  fun ilRitaglioEUgualePerValore() {
    assertEquals(ContinuousCornerShape(FluidRadius.Group).fluidClipShape, ContinuousCornerShape(FluidRadius.Group).fluidClipShape)
    assertEquals(
      ContinuousCornerShape(FluidRadius.Group).fluidClipShape.hashCode(),
      ContinuousCornerShape(FluidRadius.Group).fluidClipShape.hashCode(),
    )
    assertNotEquals(ContinuousCornerShape(FluidRadius.Group).fluidClipShape, ContinuousCornerShape(FluidRadius.Card).fluidClipShape)
  }

  /**
   * Il ritaglio contiene la forma continua (non ne taglia mai il fondo) e se ne stacca al più di 0,6 px per un gruppo da
   * 22 dp a 2,125 pixel per dp, 1,1 px per un foglio da 38 dp: i numeri del KDoc di [fluidClip]. Si misura sull'angolo
   * vero del path ([continuousCornerPoints]), punto per punto, contro il quarto di cerchio del ritaglio.
   */
  @Test
  fun ilRitaglioContieneLaFormaEsiStaccaDiMenoDiUnPixel() {
    for ((radiusDp, limit) in listOf(22f to 0.6f, 18f to 0.5f, 38f to 1.1f)) {
      val r = radiusDp * 2.125f
      val side = 1400f
      val points = continuousCornerPoints(Offset(0f, 0f), Offset(0f, -1f), Offset(1f, 0f), r, side, ContinuousCornerShape.IosSmoothing)
      var gap = 0f
      for (segment in 0 until 3) {
        for (t in 0..200) {
          val p = cubicAt(points, 2 + segment * 6, t / 200f, startAt = segment * 6)
          // Il quarto di cerchio del ritaglio: centro (r, r). Fuori dal quadrato dell'angolo il ritaglio è il lato, e il
          // path (la rampa della curvatura, fino a 1,6 r dall'angolo) ne sta dentro di quanto dista dal lato.
          val inside = if (p.x < r && p.y < r) r - hypot(r - p.x, r - p.y) else minOf(p.x, p.y)
          assertTrue("$radiusDp dp: il path esce dal ritaglio di ${-inside} px in $p", inside >= -0.01f)
          gap = max(gap, inside)
        }
      }
      assertTrue("$radiusDp dp: lo stacco massimo è $gap px (atteso sotto $limit)", gap <= limit)
      assertTrue("$radiusDp dp: lo stacco massimo è $gap px, troppo poco per essere vero", gap > limit / 3f)
    }
  }

  /**
   * Il punto a [t] della cubica di [points] che parte da `points[startAt]` (x, y) e ha le maniglie e l'arrivo nei sei
   * numeri da [controls]: è il formato di [continuousCornerPoints].
   */
  private fun cubicAt(points: FloatArray, controls: Int, t: Float, startAt: Int = 0): Offset {
    val x0 = points[startAt]
    val y0 = points[startAt + 1]
    val x1 = points[controls]
    val y1 = points[controls + 1]
    val x2 = points[controls + 2]
    val y2 = points[controls + 3]
    val x3 = points[controls + 4]
    val y3 = points[controls + 5]
    val u = 1f - t
    val a = u * u * u
    val b = 3f * u * u * t
    val c = 3f * u * t * t
    val d = t * t * t
    return Offset(a * x0 + b * x1 + c * x2 + d * x3, a * y0 + b * y1 + c * y2 + d * y3)
  }
}
