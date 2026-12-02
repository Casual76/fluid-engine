@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.novita

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.R
import dev.antigravity.fluidengine.ui.fluid.FluidBeforeAfter
import dev.antigravity.fluidengine.ui.fluid.FluidBeforeAfterState
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackground
import dev.antigravity.fluidengine.ui.fluid.FluidLiveBackgroundCanvas
import dev.antigravity.fluidengine.ui.fluid.FluidLiveWaves
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * R5 · C8 · Il pomello della tendina «prima e dopo» e le onde, al pixel, in formato telefono (411 × 891 dp a xhdpi).
 *
 * - **Il pomello limpido** (W1 Opus 2, la raccomandazione dell'orchestratore in attesa di Alessio): il pomello è vetro ma
 *   non aveva niente da rifrangere. Nel visore il suo fondale era vuoto e il vetro di serie lo riempiva di un velo
 *   lattiginoso; nell'editor era il fondo della pagina, e il pomello era un disco del colore della pagina sopra la foto.
 *   Ora è il vetro limpido senza fondale: si vede la foto sotto, scurita come vuole il limpido.
 * - **Da destra a sinistra** (W1 Opus, rischio R1): la tendina è assoluta (la foto «prima» sta a sinistra in ogni lingua),
 *   ma il pomello e le capsule seguivano la direzione del layout: in arabo o in ebraico il pomello finiva fuori dalla foto.
 * - **Le onde** (W1 Opus 1): le creste erano 32 tratti dritti, con spigoli fino a 35° sul telefono.
 *
 * Le catture vanno in `sample/build/r5c8-catture/`.
 */
// F8.53: la prova legge le parole italiane di serie dell'engine; Robolectric di serie è in en-US, dove ora sono inglesi.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xhdpi")
class R5c8GlassAndLiveTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun show(dark: Boolean, rtl: Boolean = false, content: @Composable () -> Unit) {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
          content()
        }
      }
    }
    advance(1_500)
  }

  private fun capture(name: String): Bitmap {
    advance(1_000)
    val window = compose.activity.window
    val view = window.decorView
    val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(window, image, { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
    val dir = File("build/r5c8-catture").apply { mkdirs() }
    File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return image
  }

  // ---------------------------------------------------------------------------------------------------------------
  // La tendina
  // ---------------------------------------------------------------------------------------------------------------

  private val red = Color(0xFFE53935)
  private val blue = Color(0xFF1E88E5)

  /**
   * La tendina a schermo intero sopra due tinte piene. [editor]: come nell'editor di foto, il fondale del vetro è il fondo
   * della pagina (`LocalGlassBackdrop`); se no come nel visore, nessun fondale.
   */
  private fun tendina(dark: Boolean, editor: Boolean, rtl: Boolean = false, fraction: Float = 0.5f) {
    show(dark, rtl) {
      val split = remember { FluidBeforeAfterState(fraction) }
      val body: @Composable () -> Unit = {
        FluidBeforeAfter(
          before = { Box(Modifier.fillMaxSize().background(red)) },
          after = { Box(Modifier.fillMaxSize().background(blue)) },
          modifier = Modifier.fillMaxSize(),
          state = split,
        )
      }
      if (editor) {
        val page = rememberGlassBackdrop()
        Box(Modifier.fillMaxSize()) {
          Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).glassBackdropSource(page))
          CompositionLocalProvider(LocalGlassBackdrop provides page) { body() }
        }
      } else {
        body()
      }
    }
  }

  /** La media di un quadrato di [half] px attorno a ([x], [y]). */
  private fun Bitmap.patch(x: Int, y: Int, half: Int = 4): IntArray {
    var r = 0; var g = 0; var b = 0; var n = 0
    for (yy in y - half..y + half) for (xx in x - half..x + half) {
      val c = getPixel(xx, yy)
      r += android.graphics.Color.red(c); g += android.graphics.Color.green(c); b += android.graphics.Color.blue(c); n++
    }
    return intArrayOf(r / n, g / n, b / n)
  }

  private fun IntArray.text() = "(${this[0]}, ${this[1]}, ${this[2]})"

  private fun distance(a: IntArray, b: IntArray) = abs(a[0] - b[0]) + abs(a[1] - b[1]) + abs(a[2] - b[2])

  /**
   * Il pomello in [x] (px) a metà altezza: a 14 dp dal centro, fra le frecce e il bordo, deve mostrare la tinta che ha
   * sotto (rosso a sinistra, blu a destra) e non un velo o il colore della pagina; e deve esserci (non la tinta piena).
   */
  private fun assertClearKnob(image: Bitmap, x: Int, what: String) {
    val dp = compose.activity.resources.displayMetrics.density
    val y = image.height / 2
    val off = (14 * dp).toInt()
    val left = image.patch(x - off, y)
    val right = image.patch(x + off, y)
    val plainLeft = image.patch(x - off, image.height / 5)
    val plainRight = image.patch(x + off, image.height / 5)
    println("R5 C8 · $what: pomello a sinistra ${left.text()} (rosso pieno ${plainLeft.text()}), a destra ${right.text()} (blu pieno ${plainRight.text()})")
    assertTrue("$what: il pomello c'è a sinistra della linea (${left.text()} contro ${plainLeft.text()})", distance(left, plainLeft) > 24)
    assertTrue("$what: il pomello c'è a destra della linea (${right.text()} contro ${plainRight.text()})", distance(right, plainRight) > 24)
    assertTrue("$what: a sinistra il pomello mostra il rosso che ha sotto ${left.text()}", left[0] > left[2] + 60)
    assertTrue("$what: a destra il pomello mostra il blu che ha sotto ${right.text()}", right[2] > right[0] + 60)
    // Limpido, non lattiginoso: un velo sopra la tinta la sbianca (la saturazione scende); il limpido la scurisce e basta.
    assertTrue(
      "$what: a sinistra il colore è velato: saturazione ${"%.2f".format(chroma(left))} contro ${"%.2f".format(chroma(plainLeft))}",
      chroma(left) >= 0.85 * chroma(plainLeft),
    )
    assertTrue(
      "$what: a destra il colore è velato: saturazione ${"%.2f".format(chroma(right))} contro ${"%.2f".format(chroma(plainRight))}",
      chroma(right) >= 0.85 * chroma(plainRight),
    )
  }

  /** Quanto è satura una tinta: (massimo − minimo) / massimo dei tre canali. */
  private fun chroma(c: IntArray): Double {
    val max = maxOf(c[0], c[1], c[2])
    return if (max == 0) 0.0 else (max - minOf(c[0], c[1], c[2])).toDouble() / max
  }

  private fun clearKnob(dark: Boolean, editor: Boolean) {
    tendina(dark, editor)
    val where = if (editor) "editor" else "visore"
    val image = capture("tendina-tinte-$where-" + if (dark) "scuro" else "chiaro")
    assertClearKnob(image, image.width / 2, "$where, " + if (dark) "scuro" else "chiaro")
  }

  @Test fun ilPomelloNelVisoreELimpidoInChiaro() = clearKnob(dark = false, editor = false)

  @Test fun ilPomelloNelVisoreELimpidoInScuro() = clearKnob(dark = true, editor = false)

  @Test fun ilPomelloNellEditorELimpidoInChiaro() = clearKnob(dark = false, editor = true)

  @Test fun ilPomelloNellEditorELimpidoInScuro() = clearKnob(dark = true, editor = true)

  @Test fun daDestraASinistraIlPomelloStaSullaLinea() {
    tendina(dark = false, editor = false, rtl = true, fraction = 0.25f)
    val image = capture("tendina-tinte-rtl-chiaro")
    assertClearKnob(image, image.width / 4, "da destra a sinistra, al 25%")
    // Le capsule: «Prima» sopra la foto «prima», cioè a sinistra; «Dopo» a destra.
    val before = compose.onNodeWithText("PRIMA", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val after = compose.onNodeWithText("DOPO", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    println("R5 C8 · da destra a sinistra: «Prima» ${before.left}–${before.right}, «Dopo» ${after.left}–${after.right} su ${image.width}")
    assertTrue("«Prima» sta a sinistra (${before.left}–${before.right})", before.right < image.width / 2)
    assertTrue("«Dopo» sta a destra (${after.left}–${after.right})", after.left > image.width / 2)
  }

  /** La tendina come in F8.15, con la foto: solo catture, per gli occhi. */
  private fun tendinaFoto(dark: Boolean, rtl: Boolean = false) {
    val before = BitmapFactory.decodeResource(compose.activity.resources, R.drawable.viewer_rocket)
    val bytes = java.io.ByteArrayOutputStream().also { before.compress(Bitmap.CompressFormat.JPEG, 12, it) }.toByteArray()
    val after = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    show(dark, rtl) {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().aspectRatio(before.width.toFloat() / before.height)) {
          FluidBeforeAfter(
            before = { Image(before.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) },
            after = { Image(after.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) },
          )
        }
      }
    }
    capture("tendina-foto-" + (if (dark) "scuro" else "chiaro") + if (rtl) "-rtl" else "")
  }

  @Test fun catturaDellaTendinaInChiaro() = tendinaFoto(dark = false)

  @Test fun catturaDellaTendinaInScuro() = tendinaFoto(dark = true)

  @Test fun catturaDellaTendinaDaDestraASinistra() = tendinaFoto(dark = false, rtl = true)

  // ---------------------------------------------------------------------------------------------------------------
  // Le onde
  // ---------------------------------------------------------------------------------------------------------------

  /**
   * Il bordo delle tre creste, colonna per colonna, al sotto-pixel: scendendo dall'alto, ogni cambio di colore è una
   * cresta; la copertura delle righe attorno dice dove cade il bordo dentro il pixel.
   */
  private fun crests(image: Bitmap): Array<DoubleArray> {
    val out = Array(3) { DoubleArray(image.width) { Double.NaN } }
    val top = (image.height * 0.40).toInt()
    val bottom = image.height - 4
    fun px(x: Int, y: Int): IntArray {
      val c = image.getPixel(x, y)
      return intArrayOf(android.graphics.Color.red(c), android.graphics.Color.green(c), android.graphics.Color.blue(c))
    }
    for (x in 0 until image.width) {
      var y = top
      var found = 0
      while (y < bottom - 4 && found < 3) {
        val above = px(x, y - 3)
        if (distance(px(x, y), above) <= 2) { y++; continue }
        val below = px(x, y + 4)
        val full = distance(below, above).toDouble()
        var edge = (y - 2).toDouble()
        for (yy in y - 2..y + 3) edge += 1.0 - (distance(px(x, yy), above) / full).coerceIn(0.0, 1.0)
        out[found++][x] = edge
        y += 7
      }
    }
    return out
  }

  /** Il salto di pendenza in [x]: la pendenza dei 4 px dopo meno quella dei 4 px prima. */
  private fun turnAt(edge: DoubleArray, x: Int): Double =
    abs((edge[x + 4] - edge[x]) - (edge[x] - edge[x - 4])) / 4

  /**
   * Quanto il bordo gira **sui punti del disegno** (le 33 colonne `s/32` della larghezza) rispetto a **metà fra due punti**.
   * Un poligono gira tutto nei vertici e niente a metà del tratto: il rapporto è grande. Una curva gira dappertutto: il
   * rapporto sta attorno a 1. Non dipende dalla curvatura della cresta, e il rumore del bordo pesa poco.
   */
  private fun vertexBias(edge: DoubleArray): Double {
    val w = edge.size
    val step = w / 32.0
    val vertices = (2..30).map { (it * step).toInt() }
    val middles = (2..29).map { ((it + 0.5) * step).toInt() }
    fun mean(xs: List<Int>) = xs.map { turnAt(edge, it) }.filter { !it.isNaN() }.average()
    return mean(vertices) / mean(middles)
  }

  private fun onde(dark: Boolean): Bitmap {
    // In Robolectric l'animazione di sistema risulta spenta: lo sfondo sta fermo nella posa di 12 s, la stessa del conto
    // di Opus.
    show(dark) { FluidLiveBackgroundCanvas(FluidLiveBackground.Waves, Modifier.fillMaxSize()) }
    return capture(if (dark) "onde-scuro" else "onde-chiaro")
  }

  private fun curves(dark: Boolean) {
    val image = onde(dark)
    val edges = crests(image)
    val bias = edges.map { vertexBias(it) }
    val found = edges.map { e -> e.count { !it.isNaN() } }
    val turns = edges.map { e -> (6 until e.size - 6).maxOf { x -> turnAt(e, x).takeIf { !it.isNaN() } ?: 0.0 } }
    println(
      "R5 C8 · onde ${if (dark) "scuro" else "chiaro"}: creste in $found colonne su ${image.width}; " +
        "giro sui vertici / a metà tratto ${bias.map { "%.2f".format(it) }}; salto di pendenza massimo ${turns.map { "%.3f".format(it) }}",
    )
    for (i in 0 until 3) {
      assertTrue("la cresta $i si legge in quasi tutte le colonne (${found[i]})", found[i] > image.width * 9 / 10)
      // Il poligono: 3 o più (tutto il giro nei vertici). La curva: attorno a 1.
      assertTrue("la cresta $i gira nei vertici come un poligono: rapporto ${"%.2f".format(bias[i])}", bias[i] < 1.8)
    }
  }

  @Test fun leOndeSonoCurveInChiaro() = curves(dark = false)

  @Test fun leOndeSonoCurveInScuro() = curves(dark = true)

  /**
   * F7.38b · La fascia col rettangolo sotto è lo stesso disegno del tracciato fino al fondo: al più un livello di colore,
   * nessuna cucitura sul confine.
   */
  private fun band(dark: Boolean) {
    var version by mutableIntStateOf(0)
    show(dark) { key(version) { FluidLiveBackgroundCanvas(FluidLiveBackground.Waves, Modifier.fillMaxSize()) } }
    val tag = if (dark) "scuro" else "chiaro"
    try {
      FluidLiveWaves.band = false
      version++
      val whole = capture("onde-tracciato-intero-$tag")
      FluidLiveWaves.band = true
      version++
      val banded = capture("onde-fascia-$tag")
      var different = 0
      var worst = 0
      for (y in 0 until whole.height) for (x in 0 until whole.width) {
        val a = whole.getPixel(x, y)
        val b = banded.getPixel(x, y)
        val d = maxOf(
          abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)),
          abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)),
          abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)),
        )
        if (d > 0) different++
        worst = maxOf(worst, d)
      }
      println("R5 C8 · onde $tag, fascia contro tracciato intero: $different pixel diversi, al più $worst livelli")
      assertTrue("la fascia è lo stesso disegno: al più un livello ($worst)", worst <= 1)
    } finally {
      FluidLiveWaves.band = true
    }
  }

  @Test fun leOndeInFasciaSonoLoStessoDisegnoInChiaro() = band(dark = false)

  @Test fun leOndeInFasciaSonoLoStessoDisegnoInScuro() = band(dark = true)
}
