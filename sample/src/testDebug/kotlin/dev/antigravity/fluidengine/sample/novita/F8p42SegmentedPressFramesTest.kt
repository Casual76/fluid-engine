package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Una sola sagoma, dall'inchiostro a riposo all'accento sotto il dito e ritorno. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w411dp-h430dp-xhdpi")
class F8p42SegmentedPressFramesTest : R4EgPhoneBase() {
  @Test fun ilVetroCresceAttornoAUnaSolaEtichetta() {
    val differences = mutableListOf<String>()
    val out = File("build/reports/f8-42").apply { mkdirs() }
    val readings = mutableListOf(
      "tema,larghezza_dp,fase,ms,nuovi_pixel,pixel_persi,pixel_fuori_pista_cambiati,rgb,distanza_riposo,distanza_accento",
    )
    for (dark in listOf(false, true)) {
      var restInk = 0
      mount(scene = null, dark = dark, settleMs = 320) {
        restInk = MaterialTheme.colorScheme.onSurface.toArgb()
        Column(
          Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
          verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          for (width in Widths) {
            FluidSegmentedControl(
              options = Labels,
              selected = Labels[1],
              onSelect = {},
              modifier = Modifier.width(width.dp).testTag("segment-$width"),
              label = { it },
            )
          }
        }
      }
      val accent = primary.toArgb()
      for (width in Widths) {
        val case = "${theme(dark)} $width dp"
        val control = compose.onNodeWithTag("segment-$width")
        val bounds = control.fetchSemanticsNode().boundsInWindow
        val center = bounds.center
        val frameBounds = Rect(bounds.left, bounds.top - 10 * px, bounds.right, bounds.bottom + 10 * px)
        val label = textBounds(Labels[1])
        val crop = Rect(
          left = center.x - frameBounds.left - minOf(bounds.width / 6f, label.width / 2f + 10 * px),
          top = center.y - frameBounds.top - 12 * px,
          right = center.x - frameBounds.left + minOf(bounds.width / 6f, label.width / 2f + 10 * px),
          bottom = center.y - frameBounds.top + 12 * px,
        )
        val rest = shot(frameBounds)
        val restText = slice(rest, crop)
        val original = coverage(restText, pixels(restText), restInk)
        val centers = original.indices.filter { original[it] >= FullInk }
        assertTrue("Inchiostro a riposo, $case: ${centers.size} pixel pieni", centers.size > 100)
        var stretched = false

        fun record(actual: Bitmap, frame: Int, released: Boolean): Int {
          val phase = if (released) "rilascio" else "pressione"
          val time = frame * 16
          val text = slice(actual, crop)
          val rgb = pixels(text)
          val ink = centers.groupingBy { rgb[it] }.eachCount().maxBy { it.value }.key
          val current = coverage(text, rgb, ink)
          // Legge la forma dal contrasto con il fondo del fotogramma, anche quando si tinge.
          val added = original.indices.count { original[it] < Fringe && current[it] >= Core }
          val lost = original.indices.count { original[it] >= Core && current[it] < Fringe }
          val outsideTrack = (rest.width / 3 until rest.width * 2 / 3).count { x ->
            val y = (9 * px).roundToInt()
            distance(actual.getPixel(x, y), rest.getPixel(x, y)) > 8
          }
          stretched = stretched || outsideTrack > 12
          val rgbHex = (ink and 0xffffff).toString(16).padStart(6, '0')
          readings += "${theme(dark)},$width,$phase,$time,$added,$lost,$outsideTrack,$rgbHex," +
            "${distance(ink, restInk).roundToInt()},${distance(ink, accent).roundToInt()}"
          if (added + lost > InkTolerance) differences += "$case, $phase +$time ms: +$added / -$lost pixel"
          val suffix = if (released) "rilascio-" else ""
          File(out, "${theme(dark)}-$width-$suffix${frame.toString().padStart(2, '0')}.png")
            .outputStream().use { actual.compress(Bitmap.CompressFormat.PNG, 100, it) }
          return ink
        }

        val resting = record(rest, frame = 0, released = false)
        if (distance(resting, restInk) > ColorTolerance) differences += "$case: colore iniziale diverso da quello di riposo"
        control.performTouchInput { down(this.center) }
        val pressColors = (1..PhaseFrames).map { frame ->
          advance(16)
          record(shot(frameBounds), frame, released = false)
        }
        control.performTouchInput { up() }
        val releaseColors = (1..PhaseFrames).map { frame ->
          advance(16)
          record(shot(frameBounds), frame, released = true)
        }
        if (!stretched) differences += "$case: nessun fotogramma mostra il vetro crescere"
        // F8.59: l'accento sotto il dito è quello che la lente vede nella copia d'accento delle voci, cioè attraverso il
        // vetro della goccia (il suo tono e la sua luce), non più un colore dato alla voce: vicino all'accento, e molto
        // più vicino all'accento che all'inchiostro di riposo.
        val pressed = pressColors.last()
        if (distance(pressed, accent) > LensAccentTolerance || distance(pressed, accent) * 3 > distance(pressed, restInk)) {
          differences += "$case: manca l'accento sotto il dito (${distance(pressed, accent).roundToInt()} dall'accento)"
        }
        if (distance(releaseColors.last(), restInk) > ColorTolerance) differences += "$case: manca il ritorno al colore di riposo"
        for ((phase, colors) in listOf("pressione" to pressColors, "rilascio" to releaseColors)) {
          if (colors.none { distance(it, restInk) > ColorTolerance && distance(it, accent) > ColorTolerance }) {
            differences += "$case, $phase: manca un fotogramma di transizione del colore"
          }
        }
      }
    }
    File(out, "inchiostro.csv").writeText(readings.joinToString("\n", postfix = "\n"))
    assertTrue("Sagoma o tinta dell'etichetta:\n${differences.joinToString("\n")}", differences.isEmpty())
  }

  private fun shot(bounds: Rect): Bitmap {
    val window = capture()
    return try {
      slice(window, bounds)
    } finally {
      window.recycle()
    }
  }

  private fun slice(image: Bitmap, crop: Rect): Bitmap =
    Bitmap.createBitmap(image, crop.left.roundToInt(), crop.top.roundToInt(), crop.width.roundToInt(), crop.height.roundToInt())

  private fun pixels(image: Bitmap): IntArray = IntArray(image.width * image.height).also {
    image.getPixels(it, 0, image.width, 0, 0, image.width, image.height)
  }

  /** Stima quanto inchiostro c'è in un pixel rispetto al campione mediano della riga. */
  private fun coverage(image: Bitmap, colors: IntArray, ink: Int): DoubleArray {
    val result = DoubleArray(colors.size)
    for (y in 0 until image.height) {
      val start = y * image.width
      val end = start + image.width
      val row = colors.slice(start until end).sortedBy(::luminance)
      val background = row[row.size / 2]
      val red = (ink shr 16 and 0xff) - (background shr 16 and 0xff)
      val green = (ink shr 8 and 0xff) - (background shr 8 and 0xff)
      val blue = (ink and 0xff) - (background and 0xff)
      val inkDistance = red * red + green * green + blue * blue
      if (inkDistance == 0) continue
      for (i in start until end) {
        val color = colors[i]
        val projection = red * ((color shr 16 and 0xff) - (background shr 16 and 0xff)) +
          green * ((color shr 8 and 0xff) - (background shr 8 and 0xff)) +
          blue * ((color and 0xff) - (background and 0xff))
        result[i] = projection.toDouble() / inkDistance
      }
    }
    return result
  }

  private companion object {
    val Widths = listOf(180, 268, 384)
    val Labels = listOf("Giorno", "Mese", "Anno")
    const val PhaseFrames = 16
    const val FullInk = 0.97
    const val Core = 0.70
    const val Fringe = 0.40
    const val InkTolerance = 24
    const val ColorTolerance = 8.0
    /** L'accento visto nella lente: il vetro della goccia lo scurisce e lo schiarisce di qualche decina di livelli. */
    const val LensAccentTolerance = 48.0
  }
}
