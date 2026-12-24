package dev.antigravity.fluidglass.op4

import android.graphics.Paint
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import dev.antigravity.fluidengine.ui.fluidphysics.FluidCornerRadii
import dev.antigravity.fluidengine.ui.fluidphysics.FluidForm
import dev.antigravity.fluidglass.R
import dev.antigravity.fluidglass.contract.PlaceKeys
import dev.antigravity.fluidglass.contract.Stage
import dev.antigravity.fluidglass.contract.Step
import dev.antigravity.fluidglass.guide.PhraseSpacing
import dev.antigravity.fluidglass.guide.measureWords
import dev.antigravity.fluidglass.op1.DispositivoDiProva
import dev.antigravity.fluidglass.places.PlaceSpots
import dev.antigravity.fluidglass.places.placeName
import dev.antigravity.fluidglass.steps.s08.CollectScene
import dev.antigravity.fluidglass.steps.s08.CollectShape
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * I passi 7 e 8 in 144 finestre: dodici misure, tre grandezze del testo, con e senza barre di sistema, nelle due lingue. Le frasi e i nomi sono misurati
 * col carattere vero. `PercorsoTest` guarda la stessa regola sullo schermo, in meno finestre: qui si guardano anche quelle scomode.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = DispositivoDiProva::class, qualifiers = "it-w360dp-h780dp-port-mdpi")
class FinestreTest {
  private fun windows(check: (String, Stage) -> Unit) {
    val resources = RuntimeEnvironment.getApplication().resources
    for (font in listOf(1f, 1.3f, 2f)) for (bars in listOf(IntRect.Zero, IntRect(0, 88, 0, 96)))
      for ((w, h) in listOf(360 to 780, 412 to 915, 360 to 640, 320 to 568, 360 to 390, 1205 to 753, 753 to 1205, 602 to 753, 780 to 360, 915 to 412, 1280 to 800, 840 to 1000))
        check("$w x $h, testo $font${if (bars == IntRect.Zero) "" else ", con le barre"}", Stage(IntSize(w * 2, h * 2), Density(2f, font), bars).let { it.copy(words = measureWords(resources, it)) })
  }
  private fun flat(r: Rect) = FluidForm.Slab(r, FluidCornerRadii.all(0f), 0f)
  private val shell = listOf("Indietro", "il numero", "la frase", "Avanti")

  private fun places() {
    val resources = RuntimeEnvironment.getApplication().resources; val wrong = ArrayList<String>()
    val letters = Paint().apply { typeface = resources.getFont(R.font.gabarito_extrabold); letterSpacing = PhraseSpacing; textSize = 1000f }; val m = letters.fontMetrics
    val wide = PlaceKeys.map { letters.measureText(resources.getString(placeName(it))) / 1000f }
    windows { name, s ->
      val spots = PlaceSpots(s); val size = spots.nameSize(wide.max()); val whole = Rect(0f, 0f, s.size.width.toFloat(), s.size.height.toFloat())
      val pressed = spots.drops.map { FluidForm.circle(it.frame.center, it.frame.width / 2f * 1.10f) }
      val names = wide.mapIndexed { i, w -> spots.nameAt(i, w * size, size).let { Rect(it.x, it.y + m.ascent / 1000f * size, it.x + w * size, it.y + m.descent / 1000f * size) } }
      val targets = wide.mapIndexed { i, w -> spots.target(i, Size(w * size, names[i].height), size) }
      for (i in 0..2) {
        for (j in 0 until i) {
          Stage.distance(pressed[i], pressed[j]).let { if (it < s.px(4f)) wrong += "$name: gocce $i e $j a $it px" }
          if (names[i].overlaps(names[j])) wrong += "$name: i nomi $i e $j si toccano"
        }
        s.taken(Step.Place).forEachIndexed { k, box ->
          if (Stage.distance(spots.drops[i], box) < 0f) wrong += "$name: la goccia $i tocca ${shell[k]}"
          if (Stage.distance(flat(names[i]), box) < 0f) wrong += "$name: il nome $i tocca ${shell[k]}"
        }
        for (j in 0..2) if (Stage.distance(flat(names[i]), spots.drops[j]) < 0f) wrong += "$name: il nome $i passa sulla goccia $j"
        for (r in listOf(spots.drops[i].frame, names[i])) if (r.left < 0f || r.top < 0f || r.right > whole.right || r.bottom > whole.bottom) wrong += "$name: $i fuori, $r"
        if (targets[i].width < 48f * 2f || targets[i].height < 48f * 2f) wrong += "$name: bersaglio $i di ${targets[i].size}"
        if (spots.at(names[i].center, targets) != i) wrong += "$name: il nome $i non apre la sua goccia"
      }
    }
    assertEquals("", wrong.joinToString("\n"))
  }
  @Test fun `in nessuna finestra una goccia tocca un'altra goccia, una scritta o un tasto`() = places()
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `e nemmeno in inglese`() = places()

  private fun control() {
    val wrong = ArrayList<String>()
    windows { name, s ->
      val shape = CollectShape(s); val size = CollectScene.controlSize(s, shape); val r = s.px(shape.radius); val f = shape.small.frame
      val far = hypot(size.width / 2f - size.height / 2f, r * CollectScene.ControlDown) + size.height / 2f
      if (far > r * .90f) wrong += "$name: il comando arriva a ${far / r} raggi"
      if (size.height < 48f * s.density.density - .01f) wrong += "$name: il comando e' alto ${size.height / s.density.density} dp"
      if (f.left < 0f || f.top < 0f || f.right > s.size.width || f.bottom > s.size.height) wrong += "$name: la goccia $f non sta in ${s.size}"
      s.taken(Step.Collect).forEachIndexed { k, box -> if (Stage.distance(shape.small, box) < 0f) wrong += "$name: la goccia raccolta tocca ${shell[k]}" }
    }
    assertEquals("", wrong.joinToString("\n"))
  }
  @Test fun `il comando sta tutto dentro la goccia, lontano dal bordo, e la goccia non tocca niente`() = control()
  @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun `il comando, in inglese`() = control()
}
