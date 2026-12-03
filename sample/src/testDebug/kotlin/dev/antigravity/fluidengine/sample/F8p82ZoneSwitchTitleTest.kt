package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidBarAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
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
 * F8.82 · Il cambio di zona di Mail **con la lista scorsa**, fotogramma per fotogramma, coi pixel della finestra.
 *
 * Nelle riprese del 2/12 sul Tab S9 (F3.1, scena 5; APK sulla R17 corta), tornando dalla zona Chat alla Posta con la lista
 * della Posta scorsa, il titolo grande «Chat» restava un attimo sotto la barra, che diceva già «Posta in arri…». Qui lo
 * stesso guscio: le zone in [FluidTabPages] nella radice di un `FluidNavHost` (F8.50), la Posta scorsa (titolo agganciato)
 * e la Chat in cima (titolo grande in vista). Le righe sono riquadri pieni **senza scritte**, blu nella Posta e verdi nella
 * Chat: così l'inchiostro scuro nella fascia del titolo grande è solo un titolo grande, e quello nel mezzo della riga della
 * barra è solo il titolo agganciato.
 *
 * In ogni fotogramma dal cambio si guarda:
 *  - **la pagina**: di che colore è la lista sotto la fascia del titolo (blu: Posta, verde: Chat);
 *  - **il titolo grande**: c'è inchiostro nella fascia del titolo grande della Chat? (La Posta scorsa non ha il titolo
 *    grande in vista: l'inchiostro lì è quello della Chat.)
 *  - **il titolo agganciato**: c'è inchiostro nel mezzo della riga della barra? (Solo la Posta scorsa ce l'ha.)
 *  - **la barra** per TalkBack: il titolo che la barra dell'host dice.
 *
 * Devono dire tutti la stessa zona, in ogni fotogramma: nel fotogramma in cui la zona cambia, titolo grande, titolo
 * agganciato e barra sono tutti della zona nuova.
 *
 * Con `F8P82_DIR` scrive i fotogrammi e un CSV.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class F8p82ZoneSwitchTitleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val out: File? = System.getenv("F8P82_DIR")?.takeIf { it.isNotBlank() }?.let { File(it, "cambio-di-zona") }
  private lateinit var view: View
  private var zone by mutableStateOf("posta")

  private val zones = mapOf("posta" to "Posta", "chat" to "Chat")
  private val colors = mapOf("posta" to Color(0xFF1E5BD8), "chat" to Color(0xFF2E9E44))

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  private fun frame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    Snapshot.sendApplyNotifications()
  }

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      frame()
      left -= 16
    }
  }

  private fun window(): Bitmap {
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    var result = -1
    PixelCopy.request(compose.activity.window, android.graphics.Rect(0, 0, view.width, view.height), bitmap,
      { result = it }, Handler(Looper.getMainLooper()))
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals(PixelCopy.SUCCESS, result)
    return bitmap
  }

  private fun scene(keepAlive: (String) -> Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        val controller = rememberFluidNavController()
        FluidNavHost(navController = controller, startDestination = "zone", modifier = Modifier.fillMaxSize()) {
          composable("zone") {
            FluidTabPages(selected = zone, keepAlive = keepAlive) { key ->
              val title = zones.getValue(key)
              FluidScreen(
                title = title,
                actions = { FluidBarAction(icon = FluidIcons.Search, contentDescription = "Tasto $title", onClick = {}) },
              ) {
                items(40) { Box(Modifier.fillMaxWidth().height(72.dp).background(colors.getValue(key))) }
              }
            }
          }
        }
      }
    }
    advance(1_000)
  }

  private fun nodes() = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }).fetchSemanticsNodes()

  /** Il titolo che la barra dell'host dice (i testi delle zone che non sono un'intestazione). */
  private fun barTitle(): String = nodes().filter { SemanticsProperties.Heading !in it.config }
    .flatMap { node -> node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } }
    .filter { it in zones.values }.distinct().sorted().joinToString("+")

  private fun headingBounds(title: String): Rect = nodes().first { node ->
    SemanticsProperties.Heading in node.config &&
      node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == title }
  }.boundsInRoot

  private fun barTitleBounds(title: String): Rect = nodes().first { node ->
    SemanticsProperties.Heading !in node.config &&
      node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == title }
  }.boundsInRoot

  /** La lista della zona in vista scorre di [px] (l'azione di scorrimento del nodo scorrevole, quella di TalkBack). */
  private fun scrollBy(px: Float) {
    val list = nodes().first { SemanticsActions.ScrollBy in it.config && it.boundsInRoot.height > 400f }
    compose.runOnUiThread { list.config[SemanticsActions.ScrollBy].action?.invoke(0f, px) }
    advance(600)
  }

  /** Pixel d'inchiostro (scuri, non colorati) in un riquadro. */
  private fun ink(bitmap: Bitmap, box: Rect): Int {
    val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
    val width = (box.right.toInt() - left).coerceIn(1, bitmap.width - left)
    val height = (box.bottom.toInt() - top).coerceIn(1, bitmap.height - top)
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, left, top, width, height)
    return pixels.count { c ->
      val r = (c shr 16) and 0xFF
      val g = (c shr 8) and 0xFF
      val b = c and 0xFF
      maxOf(r, g, b) < 90
    }
  }

  /** La zona il cui colore è il più vicino alla media di un riquadro. */
  private fun pageOf(bitmap: Bitmap, box: Rect): String {
    val left = box.left.toInt()
    val top = box.top.toInt()
    val width = box.width.toInt()
    val height = box.height.toInt()
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, left, top, width, height)
    var r = 0L
    var g = 0L
    var b = 0L
    for (c in pixels) {
      r += (c shr 16) and 0xFF
      g += (c shr 8) and 0xFF
      b += c and 0xFF
    }
    val n = pixels.size.toFloat()
    return colors.minBy { (_, c) ->
      val dr = r / n - c.red * 255
      val dg = g / n - c.green * 255
      val db = b / n - c.blue * 255
      dr * dr + dg * dg + db * db
    }.key
  }

  private data class Seen(val frame: Int, val page: String, val largeInk: Int, val dockedInk: Int, val bar: String) {
    /** La zona che dice ognuna delle quattro cose (vedi la classe). */
    fun largeZone() = if (largeInk > 40) "chat" else "posta"
    fun dockedZone() = if (dockedInk > 40) "posta" else "chat"
    fun barZone() = when (bar) { "Posta" -> "posta"; "Chat" -> "chat"; else -> "?" }
    fun consistent() = largeZone() == page && dockedZone() == page && barZone() == page
    override fun toString() =
      "fotogramma ${frame + 1}: pagina $page, titolo grande della Chat ${if (largeZone() == "chat") "in vista" else "assente"} " +
        "($largeInk px), titolo agganciato della Posta ${if (dockedZone() == "posta") "in vista" else "assente"} ($dockedInk px), " +
        "barra «$bar»"
  }

  /**
   * La Posta scorsa, poi la Chat (in cima), poi di nuovo la Posta: i fotogrammi del ritorno. Se [keepAlive] dice che la
   * Chat non resta viva, il ritorno è il ripiego di Mail (solo la Posta viva).
   */
  private fun run(case: String, keepAlive: (String) -> Boolean, rounds: Int = 3): List<List<Seen>> {
    scene(keepAlive)
    scrollBy(1_400f)
    val density = view.resources.displayMetrics.density
    val docked = barTitleBounds("Posta")
    val all = ArrayList<List<Seen>>()
    repeat(rounds) { round ->
      compose.runOnUiThread { zone = "chat" }
      advance(800)
      val large = headingBounds("Chat")
      // La fascia del titolo grande: la sua riga, dal bordo sinistro a metà schermo.
      val largeBand = Rect(large.left, large.top, minOf(large.right, view.width * 0.6f), large.bottom)
      // Il mezzo della riga della barra, dove sta il titolo agganciato.
      val dockedBand = Rect(view.width * 0.3f, docked.top, view.width * 0.7f, docked.bottom)
      // La lista: una fascia sotto il titolo grande, fuori dalle scritte.
      val pageBand = Rect(view.width * 0.2f, large.bottom + 160f * density, view.width * 0.8f, large.bottom + 166f * density)
      val seen = ArrayList<Seen>()
      compose.runOnUiThread { zone = "posta" }
      for (i in 0 until 6) {
        frame()
        val bitmap = window()
        seen += Seen(i, pageOf(bitmap, pageBand), ink(bitmap, largeBand), ink(bitmap, dockedBand), barTitle())
        out?.let { dir ->
          val file = File(dir, "$case/giro-${round + 1}/f%02d.png".format(i))
          file.parentFile?.mkdirs()
          val bottom = (pageBand.bottom + 40f * density).toInt().coerceAtMost(bitmap.height)
          file.outputStream().use { Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bottom).compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        bitmap.recycle()
      }
      all += seen
      advance(800)
    }
    out?.let { dir ->
      File(dir, "$case/valori.csv").apply { parentFile?.mkdirs() }.writeText(
        "giro,fotogramma,pagina,inchiostro_titolo_grande,inchiostro_titolo_agganciato,barra\n" +
          all.flatMapIndexed { round, seen ->
            seen.map { "${round + 1},${it.frame + 1},${it.page},${it.largeInk},${it.dockedInk},${it.bar}" }
          }.joinToString("\n") + "\n",
      )
    }
    return all
  }

  private fun check(case: String, all: List<List<Seen>>) {
    val report = all.mapIndexed { round, seen -> "giro ${round + 1}:\n  " + seen.joinToString("\n  ") }.joinToString("\n")
    for (seen in all) {
      assertTrue("$case: la Posta non è mai tornata\n$report", seen.any { it.page == "posta" })
      assertEquals("$case: finito il cambio, tutto della Posta\n$report", "posta", seen.last().page)
    }
    val wrong = all.flatten().filterNot { it.consistent() }
    assertTrue("$case: in ${wrong.size} fotogrammi pagina, titolo grande, titolo agganciato e barra non erano della " +
      "stessa zona:\n$report", wrong.isEmpty())
  }

  @Test fun `tutte le zone vive, dalla Chat alla Posta scorsa ogni fotogramma e' di una zona sola`() {
    check("zone vive", run("zone-vive", keepAlive = { true }))
  }

  @Test fun `col ripiego di Mail (solo la Posta viva), dalla Chat alla Posta scorsa ogni fotogramma e' di una zona sola`() {
    check("solo la Posta viva", run("solo-posta-viva", keepAlive = { it == "posta" }))
  }
}
