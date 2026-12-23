package dev.antigravity.fluidglass.op1

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.PathParser
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.world.SandDigits
import dev.antigravity.fluidglass.world.SandLayout
import dev.antigravity.fluidglass.world.SandTables
import dev.antigravity.fluidglass.world.SandWorld
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Titolo e cifre come si vedono fino ad Android 12: li' la sabbia ne disegna il **bordo** (`SandImages.carve`), quindi un contorno che passa dentro la
 * lettera si vede. Il carattere e' fatto di pezzi sovrapposti: devono arrivare uniti, coi buchi ancora aperti e la stessa sagoma.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [32])
class TitoloTest {
  /** Una scritta da scavare: come la da' l'app, com'e' nel carattere, quanti buchi ha. Il 4 di Gabarito e' aperto in alto: nessuno. */
  private class Case(val name: String, val path: Path, val font: Path, val holes: Int)

  private fun cases(): List<Case> {
    val eight = SandDigits[8]; val k = 210f / (eight.bottom - eight.top)
    val digits = listOf(1, 0, 0, 0, 0, 0, 1, 0, 2, 1).mapIndexed { d, holes ->
      val g = SandDigits[d]
      val place = Matrix().apply { setTranslate(-(g.left + g.right) / 2f, -(eight.top + eight.bottom) / 2f); postScale(k, -k); postTranslate(130f, 160f) }
      Case("$d", SandTables.digitPath(d, 130f, 160f, 1f), PathParser.createPathFromPathData(g.path).apply { transform(place) }, holes)
    }
    val titles = listOf("telefono" to SandLayout(360, 780, 1f, false), "tablet" to SandLayout(1205, 753, 1f, false)).map { (name, layout) ->
      val font = Path()
      layout.titleLines.forEach { font.addPath(PathParser.createPathFromPathData(it.path), Matrix().apply { setScale(it.size / 1000f, it.size / 1000f); postTranslate(it.x, it.baseline) }) }
      Case("titolo sul $name", SandTables.titlePath(layout), font, holes = 2) // la d e la a
    }
    return digits + titles
  }

  /** Il disegno di [path], pieno o col solo bordo largo [border] dp, come opacita' da 0 a 255: [Scale] punti per dp, a partire da ([left], [top]). */
  private class Sheet(val left: Float, val top: Float, val w: Int, val h: Int) {
    fun paint(path: Path, border: Float = 0f): IntArray {
      val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val px = IntArray(w * h)
      Canvas(bitmap).apply { scale(Scale, Scale); translate(-left, -top) }.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        if (border > 0f) { style = Paint.Style.STROKE; strokeWidth = border; strokeJoin = Paint.Join.ROUND }
      })
      bitmap.getPixels(px, 0, w, 0, 0, w, h); bitmap.recycle()
      return IntArray(px.size) { px[it] ushr 24 }
    }
  }
  private fun sheet(path: Path): Sheet {
    val b = android.graphics.RectF(); path.computeBounds(b, true); val m = 6f
    return Sheet(b.left - m, b.top - m, ((b.width() + 2 * m) * Scale).toInt(), ((b.height() + 2 * m) * Scale).toInt())
  }

  @Test fun `il bordo passa solo attorno alle lettere, mai dentro`() {
    val wrong = cases().mapNotNull { case ->
      val s = sheet(case.font); val fill = s.paint(case.font); val edge = s.paint(case.path, border = 2f)
      // Quanto e' lontano ogni punto dal fuori: il bordo, largo 2 dp, puo' arrivare a uno.
      val deep = FloatArray(fill.size) { if (fill[it] > 127) 1e10f else 0f }; SandTables.squaredDistance(deep, s.w, s.h)
      val inside = edge.indices.count { edge[it] > 127 && sqrt(deep[it]) > Scale + 1.5f }
      if (inside > 0) "${case.name} ($inside punti)" else null
    }
    assertEquals("il bordo passa dentro", emptyList<String>(), wrong)
  }

  @Test fun `la sagoma e' quella del carattere, coi buchi aperti`() {
    for (case in cases()) {
      val s = sheet(case.font); val font = s.paint(case.font); val mine = s.paint(case.path)
      assertEquals("${case.name}: punti diversi dal carattere", 0, font.indices.count { abs(font[it] - mine[it]) > 96 })
      assertEquals("${case.name}: buchi", case.holes, holes(mine, s.w, s.h))
    }
  }

  /** Le zone vuote che non arrivano al margine. */
  private fun holes(fill: IntArray, w: Int, h: Int): Int {
    val seen = BooleanArray(fill.size); val stack = IntArray(fill.size); var zones = 0
    for (start in fill.indices) {
      if (seen[start] || fill[start] > 127) continue
      zones++; var n = 0; stack[n++] = start; seen[start] = true
      while (n > 0) {
        val p = stack[--n]; val x = p % w; val y = p / w
        fun go(q: Int) { if (!seen[q] && fill[q] <= 127) { seen[q] = true; stack[n++] = q } }
        if (x > 0) go(p - 1); if (x < w - 1) go(p + 1); if (y > 0) go(p - w); if (y < h - 1) go(p + w)
      }
    }
    return zones - 1
  }

  /** Da guardare: il titolo e tutte le cifre com'erano scavate su Android 12. */
  @Test fun `la tavola di titolo e cifre`() {
    val world = SandWorld(2f, false, ApplicationProvider.getApplicationContext<Context>().assets) { null }; val size = IntSize(720, 1560)
    runBlocking { world.prepare(Step.Drop, size); world.prepare(Step.Sun, size) }
    fun picture(step: Step, hour: Float) = Banco.picture(size.width, size.height) { with(world) { draw(step, step, null, SabbiaNuda(hour)) } }
    Banco.strip(listOf(picture(Step.Drop, 7.5f)) + listOf(20f, 13f, 14f, 15f, 16f, 17f, 18f, 19f).map { picture(Step.Sun, it) }, "android-12/titolo-e-cifre.png", 900)
  }

  private companion object { const val Scale = 2f }
}
