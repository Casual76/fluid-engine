@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.adaptive

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.CV05GroupShaders
import dev.antigravity.fluidengine.sample.GlassBenchDevice
import dev.antigravity.fluidengine.sample.GlassBenchHeap
import dev.antigravity.fluidengine.sample.R391Optics
import dev.antigravity.fluidengine.sample.R391Window
import dev.antigravity.fluidengine.sample.windowImage
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.withWindowBreakpoint
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M-201 di Pampa Mail · Cambiando zona la barra in alto ospitata non è **mai vuota**, nemmeno per un fotogramma.
 *
 * Il guscio di Mail: un host di pagine, la navigazione adattiva e quattro zone vive in [FluidTabPages]. «Posta» ha il campo
 * sempre in vista, «Raccolte» e «Archivio» non hanno ricerca, «Chat» ha la lente e un tasto; l'avatar ha lo stesso `id` dappertutto. Si
 * guardano **i pixel della finestra**, fotogramma per fotogramma, col vetro sano:
 *
 * - l'avatar (il disco magenta) c'è sempre, intero, e ha il suo vetro intorno;
 * - il segno di ogni zona (un tasto col suo colore) sta nella barra se e solo se si vede la sua pagina: mai la barra di
 *   una zona sotto il titolo di un'altra (M-190), mai una barra a metà.
 *
 * Le strisce dei fotogrammi e i numeri vanno in `build/m-201/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h640dp-port-mdpi", application = GlassBenchDevice::class,
  shadows = [GlassBenchHeap::class, R391Optics::class])
class M201BarNeverEmptyTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val window by lazy { R391Window(compose) }
  private val out = File("build/m-201").apply { mkdirs() }

  private var zone by mutableStateOf("raccolte")
  private var stack by mutableStateOf(listOf("zone"))

  /** Il colore delle righe di ogni pagina e quello del suo tasto nella barra. */
  private val rows = mapOf("posta" to 0xFFBFD4FF, "raccolte" to 0xFFFFE2B8, "chat" to 0xFFC4EFC4, "archivio" to 0xFFF6F2A0, "pagina" to 0xFFE4B4F4)
  private val marks = mapOf("posta" to 0xFF0050F0, "raccolte" to 0xFFF08000, "chat" to 0xFF00A030, "archivio" to 0xFF00C8C8)
  private val avatarColor = 0xFFE000A0

  private val items = listOf(
    FluidTabItem("posta", "Posta", FluidIcons.Inbox),
    FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
    FluidTabItem("chat", "Chat", FluidIcons.Forum),
    FluidTabItem("archivio", "Archivio", FluidIcons.Archive),
  )

  /** I programmi a otto lastre, ridotti a quelle che il compilatore del PC accetta. */
  private lateinit var shaders: CV05GroupShaders

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    shaders = CV05GroupShaders()
  }

  @After fun stop() {
    window.close()
    shaders.close()
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @Composable private fun Dot(color: Long) = Box(Modifier.size(30.dp).clip(CircleShape).background(Color(color)))

  @Composable private fun Zone(name: String, title: String, search: FluidSearchBehavior?) {
    val spec = if (search == null) null else FluidSearchSpec.search(
      query = "", onQueryChange = {}, prompt = "Cerca in $title", placement = FluidSearchPlacement.TopBar,
      behavior = search, active = false, onActiveChange = {},
    )
    FluidScreen(
      title = title,
      search = spec,
      toolbar = {
        title()
        item("segno-$name", label = "Segno $title", placement = FluidToolbarPlacement.Automatic) { Dot(marks.getValue(name)) }
        item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing) { Dot(avatarColor) }
      },
    ) {
      items(30) { Box(Modifier.fillMaxWidth().height(64.dp).background(Color(rows.getValue(name)))) }
    }
  }

  @Composable private fun Page(name: String, panes: Boolean) = when (name) {
    "posta" -> if (panes) {
      FluidListDetailScaffold(
        ambient = null,
        showDetail = false,
        sizes = remember { FluidListDetailSizes(listMin = 320.dp).withWindowBreakpoint(twoPaneFrom = 840.dp, reservedWidth = 112.dp) },
        list = { _ -> Zone("posta", "Posta", FluidSearchBehavior.AlwaysVisible) },
        detail = { FluidDetailPlaceholder("Nessuna mail aperta") },
      )
    } else Zone("posta", "Posta", FluidSearchBehavior.AlwaysVisible)
    "chat" -> Zone("chat", "Chat", FluidSearchBehavior.CollapseToButton)
    "archivio" -> Zone("archivio", "Archivio", null)
    else -> Zone("raccolte", "Raccolte", null)
  }

  private fun show(reduced: Boolean = false, rtl: Boolean = false, panes: Boolean = false) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      window.view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = if (reduced) 0f else 1f),
          LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        ) {
          FluidPageHost(stack = stack, onBack = { stack = stack.dropLast(1) }, modifier = Modifier.fillMaxSize()) { page ->
            if (page == "zone") {
              FluidAdaptiveNavigation(items, zone, { zone = it.route }, modifier = Modifier.fillMaxSize(),
                options = remember { FluidAdaptiveNavigationOptions() }) {
                FluidTabPages(selected = zone, modifier = Modifier.fillMaxSize()) { Page(it, panes) }
              }
            } else {
              FluidScreen(title = "Pagina", onBack = { stack = stack.dropLast(1) }, toolbar = {
                item("account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing) { Dot(avatarColor) }
              }) {
                items(30) {
                  Box(Modifier.fillMaxWidth().height(64.dp).background(Color(rows.getValue("pagina")))) { Text("riga $it") }
                }
              }
            }
          }
        }
      }
    }
    settle()
  }

  private fun settle() = repeat(30) { window.step() }

  // --- I pixel ------------------------------------------------------------------------------------------------------------

  /** Una barra in un fotogramma: i pixel dell'avatar, quelli del suo vetro (il bordo e l'ombra intorno) e dei segni. */
  private class Look(val page: String, val avatar: Int, val glass: Int, val marks: Map<String, Int>, val band: Bitmap) {
    override fun toString() = "pagina=%-8s avatar=%4d vetro=%5d segni=%s".format(page, avatar, glass, marks)
  }

  private fun near(pixel: Int, color: Long, reach: Int = 48): Boolean {
    val c = color.toInt()
    return abs(AndroidColor.red(pixel) - AndroidColor.red(c)) < reach && abs(AndroidColor.green(pixel) - AndroidColor.green(c)) < reach &&
      abs(AndroidColor.blue(pixel) - AndroidColor.blue(c)) < reach
  }

  /** Un pixel del disco dell'avatar anche a mezza dissolvenza (due avatar uguali che si danno il cambio col movimento ridotto). */
  private fun avatarHue(pixel: Int): Boolean =
    AndroidColor.red(pixel) - AndroidColor.green(pixel) > 90 && AndroidColor.blue(pixel) - AndroidColor.green(pixel) > 60

  /**
   * L'ultimo fotogramma. A PC carico il renderer del banco restituisce ogni tanto un'immagine tutta nera, della finestra
   * intera (l'app è in chiaro): non è un fotogramma dell'app. Si rilegge la stessa registrazione, senza muovere l'orologio, e
   * poi dalla copia della finestra. Una barra vuota resta vuota in tutte e due: non è nera.
   */
  private fun image(): Bitmap {
    repeat(12) { attempt ->
      val image = if (attempt % 2 == 0) window.image() else compose.windowImage(window.view)
      val pixel = image.getPixel(image.width / 2, image.height / 2)
      if (AndroidColor.alpha(pixel) > 0 && AndroidColor.red(pixel) + AndroidColor.green(pixel) + AndroidColor.blue(pixel) > 60) return image
      image.recycle()
      reread++
      Thread.sleep(100)
    }
    error("il renderer del banco dà solo immagini nere\n$log")
  }

  private var reread = 0

  private fun look(image: Bitmap = image()): Look {
    val density = compose.activity.resources.displayMetrics.density
    val height = ((if (image.width / density >= 1000) 128 else 64) * density).toInt()
    val band = Bitmap.createBitmap(image, 0, 0, image.width, height)
    val pixels = IntArray(image.width * height).also { band.getPixels(it, 0, image.width, 0, 0, image.width, height) }
    // La pagina che si vede: il colore più diffuso fra quelli delle righe, nella metà di sotto della finestra.
    val votes = HashMap<String, Int>()
    for (x in 0 until image.width step 12) for (y in image.height / 2 until image.height * 3 / 4 step 12) {
      val pixel = image.getPixel(x, y)
      for ((name, c) in rows) if (near(pixel, c, 20)) votes.merge(name, 1, Int::plus)
    }
    var avatar = 0
    var left = image.width; var right = 0; var top = height; var bottom = 0
    val seen = marks.keys.associateWith { 0 }.toMutableMap()
    for (i in pixels.indices) {
      if (avatarHue(pixels[i])) {
        avatar++
        val x = i % image.width; val y = i / image.width
        left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
      }
      for ((name, color) in marks) if (near(pixels[i], color)) seen[name] = seen.getValue(name) + 1
    }
    // Il vetro dell'avatar: i pixel del suo cerchio (44 dp) che non sono il fondo della pagina accanto.
    var glass = 0
    if (avatar > 0) {
      val cx = (left + right) / 2; val cy = (top + bottom) / 2
      val reach = (25 * density).toInt()
      val ground = pixels[(cy + (30 * density).toInt()).coerceAtMost(height - 1) * image.width + cx]
      for (y in (cy - reach).coerceAtLeast(0) until (cy + reach).coerceAtMost(height)) {
        for (x in (cx - reach).coerceAtLeast(0) until (cx + reach).coerceAtMost(image.width)) {
          val pixel = pixels[y * image.width + x]
          if (avatarHue(pixel)) continue
          if (abs(AndroidColor.green(pixel) - AndroidColor.green(ground)) + abs(AndroidColor.blue(pixel) - AndroidColor.blue(ground)) > 6) glass++
        }
      }
    }
    image.recycle()
    return Look(votes.maxByOrNull { it.value }?.key ?: "?", avatar, glass, seen, band)
  }

  private val log = StringBuilder()
  private val wrong = mutableListOf<String>()
  private val rest = mutableMapOf<String, Look>()

  /** La barra della pagina in vista a riposo: la misura di tutti i fotogrammi. */
  private fun learn(name: String) {
    val look = lookAgain(look())
    log.appendLine("a riposo $name: $look")
    // «?»: il banco ha perso le righe della lista (vedi [lookAgain]); la barra si guarda lo stesso.
    if (look.page != "?") assertEquals("la pagina in vista", name, look.page)
    assertTrue("$name a riposo ha l'avatar e il suo vetro: $look", look.avatar > 400 && look.glass > 30)
    if (name in marks) assertTrue("$name a riposo ha il suo segno: $look", look.marks.getValue(name) > 400)
    rest[name] = look
  }

  /**
   * Il renderer del banco, a forza di letture, perde ogni tanto la registrazione di un layer che nessuno sta ridisegnando (le
   * righe, o la barra, spariscono e restano sparite). Un fotogramma senza avatar o senza pagina si registra di nuovo per
   * intero **con l'orologio fermo**: quello che l'app non mostra davvero in quel fotogramma resta non mostrato.
   */
  private fun lookAgain(first: Look): Look {
    if (first.avatar > 0 && first.page != "?") return first
    val layers = window.view.javaClass.methods.first { it.name.startsWith("invalidateDescendants") }
    compose.runOnUiThread { layers.invoke(window.view) }
    val image = compose.windowImage(window.view)
    recorded++
    return look(image)
  }

  private var recorded = 0

  /** Un fotogramma e le regole. [zones] falso durante un passaggio di pagina: due barre si danno il cambio, l'avatar resta. */
  private fun check(what: String, zones: Boolean = true): Look {
    window.step()
    val look = lookAgain(look())
    log.appendLine("$what $look")
    val least = rest.values.minOf { it.avatar }
    // Fra due pagine il tasto che confluisce passa davanti all'avatar, e ne copre un pezzo per qualche fotogramma.
    if (look.avatar < least * (if (zones) 0.9f else 0.7f)) wrong += "$what: l'avatar non c'è ($look)"
    if (zones) {
      val still = rest[look.page]
      if (still != null && look.glass < still.glass * 0.6f) wrong += "$what: l'avatar è senza vetro ($look, a riposo ${still.glass})"
      if (look.page == "?") {
        // Senza le righe non si sa quale pagina si vede: la barra dev'essere comunque intera, e di una zona sola.
        val there = look.marks.filter { (name, count) -> count > (rest[name]?.marks?.getValue(name) ?: 700) * 0.1f }
        val whole = there.keys.singleOrNull()?.let { there.getValue(it) >= (rest[it]?.marks?.getValue(it) ?: 0) * 0.9f }
        if (whole != true) wrong += "$what: la barra non è di una zona sola ($look)"
      } else for ((name, count) in look.marks) {
        val full = rest[name]?.marks?.getValue(name) ?: 700
        if (name == look.page && count < full * 0.9f) wrong += "$what: manca la barra di $name ($look)"
        if (name != look.page && count > full * 0.1f) wrong += "$what: la barra di $name sopra ${look.page} ($look)"
      }
    }
    return look
  }

  private fun strip(name: String, looks: List<Look>) {
    val width = looks.first().band.width; val each = looks.first().band.height + 6
    val sheet = Bitmap.createBitmap(width, each * looks.size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(sheet)
    canvas.drawColor(AndroidColor.BLACK)
    looks.forEachIndexed { i, look -> canvas.drawBitmap(look.band, 0f, (i * each).toFloat(), null) }
    FileOutputStream(File(out, "$name.png")).use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun go(name: String, to: String, frames: Int = 12, zones: Boolean = true): List<Look> {
    val from = zone
    zone = to
    return (1..frames).map { check("$name $from→$to f%02d".format(it), zones) }
  }

  private fun done(name: String) {
    File(out, "$name.txt").writeText(log.toString() + "\nimmagini nere rilette: $reread, fotogrammi registrati di nuovo: $recorded\nSBAGLIATI ${wrong.size}\n" + wrong.joinToString("\n"))
    assertEquals("${wrong.size} fotogrammi sbagliati\n", "", wrong.joinToString("\n"))
  }

  // --- Le scene -----------------------------------------------------------------------------------------------------------

  /**
   * Fra due zone senza ricerca il contenitore è lo stesso e i tasti si trasformano (o si incrociano, col movimento ridotto):
   * per qualche fotogramma si vedono quelli di tutte e due, ed è voluto. Lì si guarda l'avatar.
   */
  private fun swaps(from: String, to: String) = setOf(from, to) == setOf("raccolte", "archivio")

  /** Tutti i passaggi: la prima visita, e poi le zone già viste. */
  private fun everyPassage(name: String) {
    learn("raccolte")
    // Prima visita: la pagina che nasce non ha ancora una barra a riposo da cui misurarla, l'avatar sì.
    for (to in listOf("posta", "chat", "archivio")) {
      strip("$name-prima-visita-$to", go("$name prima visita", to, 16).take(6))
      settle()
      learn(to)
    }
    for ((from, to) in listOf("raccolte" to "posta", "posta" to "raccolte", "posta" to "chat", "chat" to "posta",
      "raccolte" to "chat", "chat" to "raccolte", "raccolte" to "archivio", "archivio" to "raccolte")) {
      zone = from
      settle()
      strip("$name-$from-$to", go(name, to, zones = !swaps(from, to)).take(6))
      settle()
    }
    // Ferma: nessun fotogramma in più, quindi nessuna cattura (prima si aspetta che l'ultima trasformazione finisca).
    settle()
    settle()
    val draws = window.draws
    settle()
    log.appendLine("disegni da ferma: ${window.draws - draws}")
    if (window.draws != draws) wrong += "da ferma la finestra si è ridisegnata ${window.draws - draws} volte"
    done(name)
  }

  @Test fun everyZoneChangeOnThePhone() { show(); everyPassage("telefono") }

  @Test fun everyZoneChangeWithReducedMotion() { show(reduced = true); everyPassage("ridotto") }

  @Test fun everyZoneChangeRightToLeft() { show(rtl = true); everyPassage("rtl") }

  /** Il tablet: la Posta a due colonne ha la barra nella sua colonna, le altre zone nell'host, che nasce al cambio. */
  @Test @Config(qualifiers = "it-w1280dp-h800dp-land-mdpi")
  fun everyZoneChangeOnTheTablet() { show(panes = true); everyPassage("tablet") }

  /** Andata e ritorno e tre cambi di fila, uno ogni pochi fotogrammi. */
  private fun fast(name: String, reduced: Boolean) {
    show(reduced = reduced)
    learn("raccolte")
    for (to in listOf("posta", "archivio", "chat")) { zone = to; settle(); learn(to) }
    for (gap in listOf(1, 2, 4)) {
      for (trip in listOf(listOf("posta", "chat"), listOf("raccolte", "chat"), listOf("posta", "raccolte", "chat"),
        listOf("raccolte", "archivio", "raccolte", "chat"))) {
        val zones = "archivio" !in trip
        val looks = trip.flatMap { go("$name ogni $gap", it, gap, zones) } +
          (1..8).map { check("$name ogni $gap, poi f%02d".format(it), zones) }
        strip("$name-$gap-${trip.joinToString("-")}", looks.take(12))
        settle()
        check("$name ogni $gap, ferma")
      }
    }
    done(name)
  }

  @Test fun fastChanges() = fast("veloci", reduced = false)

  @Test fun fastChangesWithReducedMotion() = fast("veloci-ridotto", reduced = true)

  /** Una pagina nuova sopra ogni zona, il gesto Indietro annullato e confermato: l'avatar, che c'è in tutte, non sparisce. */
  private fun pages(name: String, reduced: Boolean) {
    show(reduced = reduced)
    learn("raccolte")
    for (to in listOf("posta", "chat")) { zone = to; settle(); learn(to) }
    for (from in listOf("raccolte", "posta", "chat")) {
      zone = from
      settle()
      stack = listOf("zone", "pagina")
      strip("$name-apre-$from", (1..24).map { check("$name apre su $from f%02d".format(it), zones = false) }.take(12))
      settle()
      for (commit in listOf(false, true)) {
        val back = compose.activity.onBackPressedDispatcher
        fun event(progress: Float) = BackEventCompat(4f + progress * 400f, 900f, progress, BackEventCompat.EDGE_LEFT)
        compose.runOnUiThread { back.dispatchOnBackStarted(event(0f)) }
        val looks = (1..6).map {
          compose.runOnUiThread { back.dispatchOnBackProgressed(event(it / 9f)) }
          check("$name gesto su $from f%02d".format(it), zones = false)
        }
        compose.runOnUiThread { if (commit) back.onBackPressed() else back.dispatchOnBackCancelled() }
        val after = (1..24).map { check("$name gesto ${if (commit) "confermato" else "annullato"} su $from f%02d".format(it), zones = false) }
        strip("$name-gesto-$from-${if (commit) "si" else "no"}", (looks.takeLast(2) + after).take(12))
        settle()
      }
      assertEquals(listOf("zone"), stack)
      check("$name tornata su $from")
    }
    done(name)
  }

  @Test fun aPageAboveAndTheBackGesture() = pages("pagina", reduced = false)

  @Test fun aPageAboveWithReducedMotion() = pages("pagina-ridotto", reduced = true)
}
