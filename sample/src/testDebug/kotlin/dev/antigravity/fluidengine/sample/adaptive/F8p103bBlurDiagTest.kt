@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.Log
import androidx.compose.ui.test.hasText
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLog

/**
 * F8.103b · Diagnosi della sfocatura in orizzontale (`23-` sull'emulatore con la R28): tornando dalla Chat alla Posta, con
 * la lista a due colonne (la barra in alto è della pagina), nel primo fotogramma della Posta il velo della fascia c'è e la
 * sfocatura no. Col vetro di riserva (che Robolectric disegna) scrive, fotogramma per fotogramma, l'inchiostro nitido nella
 * fascia, la striscia in cima e gli eventi del diario del vetro su chi legge i fondali su richiesta (`readerAdd`,
 * `readerRemove`, `pageNew`, `pageRetire`) in `build/f8-103b/sfocatura/`. Non giudica niente, e gira solo con
 * `F8P103B_DIAGNOSI`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-hdpi")
class F8p103bBlurDiagTest : F8p103ShellTest() {
  @Before fun onlyWhenAsked() {
    assumeTrue("la diagnosi gira solo con F8P103B_DIAGNOSI", System.getenv("F8P103B_DIAGNOSI")?.isNotBlank() == true)
  }

  private fun diary(): List<String> = ShadowLog.getLogsForTag("FluidGlassFrame").map { it.msg }
    .filter { msg -> Kinds.any { "kind=$it " in msg } }
    .map { it.substringAfter(' ') }

  private fun run(label: String) {
    ShadowLog.setLoggable("FluidGlassFrame", Log.VERBOSE)
    show(healthy = false)
    scroll()
    val density = compose.activity.resources.displayMetrics.density
    val column = listColumn()!!
    val field = inBar(hasText("Cerca nella posta", substring = true))!!
    // La fascia come in F8.103: a sinistra nella barra, dalla colonna a prima del campo, dal bordo a dentro la sfumatura.
    val fascia = android.graphics.Rect((column.left + 8f).roundToInt(), 2,
      min(field.left - 16f, column.left + 280f * density).roundToInt(), (40f * density).roundToInt())
    val out = File("build/f8-103b/sfocatura/$label").apply { mkdirs() }
    val log = StringBuilder("fascia=$fascia\n")
    val rows = ArrayList<Bitmap>()
    repeat(2) { round ->
      shell.zone = "chat"
      settle(900)
      log.appendLine("ritorno ${round + 1}, la Chat a riposo: inchiostro nella fascia ${copy()?.let { ink(it, fascia) }}")
      ShadowLog.clear()
      shell.zone = "posta"
      for (i in 1..5) {
        val image = frame()
        log.appendLine("f%02d inchiostro nella fascia=%s".format(i, image?.let { ink(it, fascia) }))
        diary().forEach { log.appendLine("    $it") }
        ShadowLog.clear()
        if (image != null) {
          if (round == 0) rows += Bitmap.createBitmap(image, 0, 0, image.width, min(image.height, (120f * density).roundToInt()))
          image.recycle()
        }
      }
      settle(900)
      log.appendLine("la Posta a riposo: inchiostro nella fascia ${copy()?.let { ink(it, fascia) }}")
    }
    if (rows.isNotEmpty()) {
      val w = rows.first().width
      val strip = Bitmap.createBitmap(w, rows.sumOf { it.height + 3 }, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(strip)
      val gap = Paint().apply { color = android.graphics.Color.RED }
      var y = 0
      for (row in rows) {
        canvas.drawBitmap(row, 0f, y.toFloat(), null)
        canvas.drawRect(0f, (y + row.height).toFloat(), w.toFloat(), (y + row.height + 3).toFloat(), gap)
        y += row.height + 3
      }
      save(strip, File(out, "striscia.png"))
    }
    File(out, "fotogrammi.txt").writeText(log.toString())
  }

  @Test fun tablet() = run("tablet")

  @Test @Config(qualifiers = "it-w1280dp-h800dp-land-xhdpi")
  fun emulatore() = run("emulatore")

  private companion object {
    val Kinds = listOf("readerAdd", "readerRemove", "pageNew", "pageRetire", "selfRead")
  }
}
