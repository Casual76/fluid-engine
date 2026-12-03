@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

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
 * F8.84 · Nel cambio di zona di Mail **la fascia in cima** (la striscia di vetro della barra dell'host) è quella della zona
 * che si vede, **già nel fotogramma in cui la zona compare**.
 *
 * Trovato da F8.82 (`sessioni/mail/f8-82`, «Cosa resta»): lo stesso guscio di [F8p82ZoneSwitchTitleTest] (zone in
 * [FluidTabPages] nella radice di un `FluidNavHost`, Posta scorsa con le righe blu, Chat in cima con le righe verdi). Tornando
 * dalla Chat alla Posta, titoli e barra cambiano nel fotogramma in cui compare la Posta; la fascia sfumata in cima (la
 * striscia che vela e sfoca le righe blu che passano sotto la barra) arrivava invece al fotogramma dopo. Sulla R22 la
 * striscia mancava del tutto in due fotogrammi: nel primo in cui la Posta torna a vista (le righe nitide fino al bordo) e
 * nel primo del cambio verso la Chat, con la Posta ancora a vista.
 *
 * In ogni fotogramma dal cambio si guarda la pagina (il colore della lista sotto la barra) e **la fascia**: a sinistra
 * nella barra, dal bordo dello schermo a poco sotto la riga del titolo, fuori dal titolo e dal tasto. Deve essere quella
 * della zona che si vede, come la stessa zona la mostra a riposo (al più il 2 % dei pixel diversi). Si guardano i due
 * versi: Chat → Posta e Posta → Chat.
 *
 * Scrive i numeri in `build/f8-84/fascia.txt` e i fotogrammi del primo giro in `build/f8-84/fascia/`; con `F8P84_DIAGNOSI`
 * anche il registro dei vetri (`FluidGlassFrame`) di quei fotogrammi in `build/f8-84/fascia-diagnosi-*.txt`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class F8p84ZoneSwitchBarGlassTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val log = File("build/f8-84/fascia.txt")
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

  /** Il colore medio di un riquadro (r, g, b in 0..255). */
  private fun mean(bitmap: Bitmap, box: Rect): FloatArray {
    val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
    val width = (box.right.toInt() - left).coerceIn(1, bitmap.width - left)
    val height = (box.bottom.toInt() - top).coerceIn(1, bitmap.height - top)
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
    return floatArrayOf(r / n, g / n, b / n)
  }

  /** La zona il cui colore è il più vicino alla media di un riquadro. */
  private fun pageOf(bitmap: Bitmap, box: Rect): String {
    val (r, g, b) = mean(bitmap, box).let { Triple(it[0], it[1], it[2]) }
    return colors.minBy { (_, c) ->
      val dr = r - c.red * 255
      val dg = g - c.green * 255
      val db = b - c.blue * 255
      dr * dr + dg * dg + db * db
    }.key
  }

  /** I pixel di [box] in [bitmap]. */
  private fun pixels(bitmap: Bitmap, box: android.graphics.Rect): IntArray {
    val out = IntArray(box.width() * box.height())
    bitmap.getPixels(out, 0, box.width(), box.left, box.top, box.width(), box.height())
    return out
  }

  /** Quanti pixel di [a] differiscono da [b] di più di 12 livelli (somma dei tre canali). */
  private fun differing(a: IntArray, b: IntArray): Int = a.indices.count { i ->
    val x = a[i]
    val y = b[i]
    kotlin.math.abs(((x shr 16) and 0xFF) - ((y shr 16) and 0xFF)) +
      kotlin.math.abs(((x shr 8) and 0xFF) - ((y shr 8) and 0xFF)) +
      kotlin.math.abs((x and 0xFF) - (y and 0xFF)) > 12
  }

  /**
   * Un fotogramma guardato: la zona della pagina, e quanti pixel della fascia in cima sono diversi dalla fascia a riposo di
   * quella zona. La fascia è giusta se ne differisce al più il 2 %.
   */
  private data class Seen(val frame: Int, val page: String, val differing: Int, val total: Int, val rgb: FloatArray) {
    val right: Boolean get() = differing <= total / 50
    override fun toString() = "fotogramma ${frame + 1}: pagina $page, fascia " +
      "${if (right) "come a riposo" else "DIVERSA dal riposo"} ($differing pixel su $total diversi; media " +
      "${rgb.joinToString("/") { "%.0f".format(it) }})"
  }

  /** La diagnosi dei fotogrammi del vetro (`FluidGlassFrame`), solo con `F8P84_DIAGNOSI`. */
  private val diagnosis = System.getenv("F8P84_DIAGNOSI")?.isNotBlank() == true
  private var logged = 0

  private fun glassLog(): String {
    if (!diagnosis) return ""
    val all = org.robolectric.shadows.ShadowLog.getLogsForTag("FluidGlassFrame")
    val fresh = all.drop(logged)
    logged = all.size
    return fresh.joinToString("\n") { "      ${it.msg}" }
  }

  /**
   * La Posta scorsa; poi, per [rounds] giri, la Chat (6 fotogrammi guardati) e di nuovo la Posta (6 fotogrammi guardati).
   * Se [keepAlive] dice che la Chat non resta viva, è il ripiego di Mail (solo la Posta viva).
   */
  private fun run(case: String, keepAlive: (String) -> Boolean, rounds: Int = 3): List<Pair<String, List<Seen>>> {
    if (diagnosis) org.robolectric.shadows.ShadowLog.setLoggable("FluidGlassFrame", android.util.Log.VERBOSE)
    scene(keepAlive)
    scrollBy(1_400f)
    val density = view.resources.displayMetrics.density
    val docked = barTitleBounds("Posta")
    // La fascia: a sinistra nella barra, dal bordo dello schermo a poco sotto la riga del titolo, lontano dal titolo
    // agganciato (in mezzo) e dal tasto (a destra).
    val band = android.graphics.Rect((view.width * 0.06f).toInt(), 0, (view.width * 0.30f).toInt(),
      (docked.bottom + 6f * density).toInt())
    val total = band.width() * band.height()
    val rest = HashMap<String, IntArray>()
    fun keepRest(zone: String) {
      val bitmap = window()
      rest[zone] = pixels(bitmap, band)
      bitmap.recycle()
    }
    keepRest("posta")
    // La pagina: una fascia sotto il titolo grande della Chat (preso a riposo), fuori dalle scritte, come in F8.82.
    compose.runOnUiThread { zone = "chat" }
    advance(800)
    keepRest("chat")
    val large = headingBounds("Chat")
    val pageBand = Rect(view.width * 0.2f, large.bottom + 160f * density, view.width * 0.8f, large.bottom + 166f * density)
    compose.runOnUiThread { zone = "posta" }
    advance(800)
    keepRest("posta")
    val all = ArrayList<Pair<String, List<Seen>>>()
    val diagnosisText = StringBuilder()
    repeat(rounds) { round ->
      for (to in listOf("chat", "posta")) {
        val seen = ArrayList<Seen>()
        glassLog()
        compose.runOnUiThread { zone = to }
        for (i in 0 until 6) {
          frame()
          val bitmap = window()
          val page = pageOf(bitmap, pageBand)
          val now = pixels(bitmap, band)
          val look = Seen(i, page, differing(now, rest.getValue(page)), total, mean(bitmap, Rect(band.left.toFloat(),
            band.top.toFloat(), band.right.toFloat(), band.bottom.toFloat())))
          seen += look
          if (round == 0) {
            val file = File("build/f8-84/fascia/$case/verso-$to/f%02d.png".format(i))
            file.parentFile?.mkdirs()
            val bottom = (pageBand.bottom + 40f * density).toInt().coerceAtMost(bitmap.height)
            file.outputStream().use { Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bottom).compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (diagnosis) diagnosisText.append("  verso la ${zones.getValue(to)}, $look\n").append(glassLog()).append('\n')
          }
          bitmap.recycle()
        }
        all += "giro ${round + 1}, verso la ${zones.getValue(to)}" to seen
        advance(800)
        keepRest(to)
      }
    }
    log.parentFile?.mkdirs()
    log.appendText("$case\n" + all.joinToString("\n") { (name, seen) -> "  $name:\n    " + seen.joinToString("\n    ") } + "\n")
    if (diagnosis) File("build/f8-84/fascia-diagnosi-$case.txt").writeText(diagnosisText.toString())
    return all
  }

  private fun check(case: String, all: List<Pair<String, List<Seen>>>) {
    val report = all.joinToString("\n") { (name, seen) -> "$name:\n  " + seen.joinToString("\n  ") }
    for ((name, seen) in all) {
      val to = if (name.endsWith("Posta")) "posta" else "chat"
      assertEquals("$case, $name: finito il cambio, la pagina è quella nuova\n$report", to, seen.last().page)
    }
    val wrong = all.flatMap { it.second }.filterNot { it.right }
    assertTrue("$case: in ${wrong.size} fotogrammi la fascia in cima non era quella a riposo della zona che si vede:\n$report",
      wrong.isEmpty())
  }

  @Test fun `tutte le zone vive, nel cambio di zona la fascia in cima e' quella della zona che si vede`() {
    check("zone vive", run("zone-vive", keepAlive = { true }))
  }

  @Test fun `col ripiego di Mail, solo la Posta viva, nel cambio di zona la fascia in cima e' quella della zona che si vede`() {
    check("solo la Posta viva", run("solo-posta-viva", keepAlive = { it == "posta" }))
  }
}
