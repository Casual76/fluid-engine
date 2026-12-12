package dev.antigravity.fluidengine.sample

import android.graphics.Bitmap
import android.graphics.Color as Pixel
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigationOptions
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationPrimaryAction
import dev.antigravity.fluidengine.ui.fluid.FluidNavigationSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebar
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidSidebarItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.glassBackdropSource
import dev.antigravity.fluidengine.ui.fluid.icons.Archive
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Draft
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Layers
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.icons.Warning
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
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

/** La finestra che scorre finisce *dentro* il vetro. Si misura lì, anche quando si muove la lista. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w800dp-h360dp-land-mdpi")
class SidebarEdgesTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  // Come M-148, per la copia nativa della finestra anche sul canvas software di Robolectric.
  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private val list get() = compose.onNode(SemanticsMatcher("scorre") { SemanticsActions.ScrollBy in it.config }, true)
  private fun bounds(tag: String) = compose.onNodeWithTag(tag, true).fetchSemanticsNode().boundsInWindow
  private fun capture(name: String): Bitmap {
    val image = compose.windowImage(compose.activity.window.decorView)
    val out = File("build/sidebar-edges").apply { mkdirs() }
    File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    return image
  }

  private fun scroll(px: Int, frames: Int = 60) {
    list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, px.toFloat()) }
    compose.frames(frames)
  }

  /** FluidSidebar scura a mdpi con righe rosse piene, più [ends] in testa o in coda. */
  private fun redRows(ends: @Composable () -> Unit, atEnd: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false), systemBars = false) {
        FluidSidebar(rememberGlassBackdrop(), Modifier.consumeWindowInsets(WindowInsets.systemBars)
          .width(304.dp).height(300.dp)) {
          if (!atEnd) item { ends() }
          items(20) { Box(Modifier.fillMaxWidth().height(72.dp).background(Color.Red)) }
          if (atEnd) item { ends() }
        }
      }
    }
    compose.frames(3)
  }

  /** Quante righe di pixel, dal bordo verso l'interno, hanno una riga rossa non ancora piena: la fascia. */
  private fun band(image: Bitmap, x: Int, edge: Int, sign: Int): Int =
    (0 until 30).count { image.getPixel(x, edge + sign * it).let { p -> Pixel.red(p) - Pixel.green(p) } in 1..250 }

  private fun bandSeries(name: String, steps: Int, edge: (Rect) -> Int, sign: Int): List<Int> {
    val viewport = list.fetchSemanticsNode().boundsInWindow
    val x = viewport.center.x.roundToInt()
    return (0..steps).map { step ->
      if (step > 0) scroll(1, 12)
      val image = capture("$name-$step")
      band(image, x, edge(viewport), sign).also { image.recycle() }
    }
  }

  private fun assertContinuous(name: String, series: List<Int>) {
    println("$name fascia px per ogni px di corsa: $series")
    val jumps = series.withIndex().zipWithNext().filter { (a, b) -> abs(b.value - a.value) > 3 }
    assertTrue("$name: la fascia salta $jumps", jumps.isEmpty())
  }

  @Test @Config(qualifiers = "it-rIT-w1205dp-h753dp-land-340dpi")
  fun cestinoSulBordoDelTabletAncheDopoLaChiusuraDelDettaglio() {
    val zones = listOf(
      FluidTabItem("posta", "Posta", FluidIcons.Inbox),
      FluidTabItem("raccolte", "Raccolte", FluidIcons.Layers),
      FluidTabItem("chat", "Chat", FluidIcons.Forum),
    )
    val groups = listOf(
      FluidSidebarGroup(null, listOf(FluidSidebarItem("tutte", "Tutte le caselle", FluidIcons.Inbox))),
      FluidSidebarGroup("Personale", listOf(
        FluidSidebarItem("arrivo", "Posta in arrivo", FluidIcons.Inbox, detail = "12"),
        FluidSidebarItem("speciali", "Speciali", FluidIcons.Star),
        FluidSidebarItem("programmate", "Programmate", FluidIcons.Schedule),
        FluidSidebarItem("inviata", "Inviata", FluidIcons.Send),
        FluidSidebarItem("bozze", "Bozze", FluidIcons.Draft),
        FluidSidebarItem("spam", "Spam", FluidIcons.Warning),
        FluidSidebarItem("cestino", "Cestino", FluidIcons.Delete),
        FluidSidebarItem("archivio", "Archivio", FluidIcons.Archive),
      )),
    )
    var detail by mutableStateOf(false)
    var hit = ""
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false), systemBars = false) {
        FluidAdaptiveNavigation(
          zones, "posta", {},
          // Inset di prova per portare Cestino a filo al primo disegno, senza scorrere.
          modifier = Modifier.consumeWindowInsets(WindowInsets.systemBars).padding(top = 33.dp, bottom = 16.dp),
          options = FluidAdaptiveNavigationOptions(
            primaryAction = FluidNavigationPrimaryAction("Scrivi", FluidIcons.Edit) {},
            sidebar = FluidNavigationSidebar(groups, "arrivo", { hit = it.key }, collapsed = detail),
          ),
        ) { Box(Modifier.fillMaxSize()) }
      }
    }
    val tag = "fluid-sidebar-section-cestino"
    val row = compose.onNodeWithTag(tag, true).fetchSemanticsNode()
    val first = capture("primo")
    compose.frames(12)
    val viewport = list.fetchSemanticsNode().boundsInWindow
    val glass = bounds("fluid-sidebar")
    val bottom = viewport.bottom.roundToInt()
    println("vetro $glass, lista $viewport, Cestino ${bounds(tag)}")
    assertEquals(17f, glass.bottom - viewport.bottom, 1f)
    assertEquals(row.size.height / 2f, bounds(tag).height, 1f)
    val initial = capture("tablet")
    compose.runOnIdle { detail = true }
    compose.frames(60)
    capture("ripiegata").recycle()
    compose.runOnIdle { detail = false }
    compose.frames(13)
    val moving = capture("in-corsa")
    val width = bounds("fluid-sidebar").width
    assertTrue("riapertura in corso a $width px", width > 200 && width < glass.width)
    compose.frames(47)
    val reopened = capture("riaperta")
    compose.onNodeWithTag(tag, true).performTouchInput { click(center) }
    compose.frames(6)
    assertEquals("cestino", hit)

    // Massimo contrasto con il vetro libero della stessa scansione, su icona e lettere separatamente.
    val x0 = viewport.left.roundToInt()
    fun checkInk(image: Bitmap, name: String, edgeY: Int, sign: Int) {
      for (band in listOf(55..125, 145..390)) {
        fun ink(distance: Int): Int {
          val y = edgeY + sign * distance
          val free = Pixel.green(image.getPixel(x0 + 135, y))
          return band.maxOf { abs(free - Pixel.green(image.getPixel(x0 + it, y))) }
        }
        val edge = maxOf(ink(0), ink(1))
        val inside = (5..23).maxOf { ink(it) }
        println("$name x=$band contrasto interno=$inside bordo=$edge")
        assertTrue("$name assente o troncato ($inside → $edge)", inside > 30 && edge < 22 && edge * 2 < inside)
      }
    }
    for (image in listOf(first, initial, moving, reopened)) {
      checkInk(image, "Cestino", bottom - 1, -1)
      image.recycle()
    }

    // Al fondo Raccolte esce dall'alto. Il margine basso della piastrella di Archivio deve avere
    // lo stesso inchiostro di quella di Cestino, ora interamente in vista una riga sopra.
    scroll(1_000)
    val end = capture("tablet-fondo")
    assertEquals(viewport.bottom, bounds("fluid-sidebar-section-archivio").bottom, 1f)
    checkInk(end, "Raccolte", viewport.top.roundToInt(), 1)
    // Il vetro varia di un livello fra pixel vicini. Confronta il contrasto medio su 9 × 5 px.
    fun tileContrast(edge: Int): Double {
      var sum = 0
      for (y in edge - 28..edge - 24) {
        val glassGreen = Pixel.green(end.getPixel(x0 + 135, y))
        for (x in x0 + 85..x0 + 93) sum += glassGreen - Pixel.green(end.getPixel(x, y))
      }
      return sum / 45.0
    }
    val reference = tileContrast(bottom - row.size.height)
    assertTrue("piastrella di riferimento assente", reference > 20)
    assertEquals("Archivio intera al fondo", reference, tileContrast(bottom), 1.0)
    end.recycle()
  }

  @Test fun listaScuraRtl_conTestaEPiede_dueBordiPoiFondoPoiListaCorta() {
    var count by mutableIntStateOf(20)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.DARK, dynamicColorEnabled = false), systemBars = false) {
        CompositionLocalProvider(
          LocalDensity provides Density(1f, 2f),
          LocalLayoutDirection provides LayoutDirection.Rtl,
          LocalFluidMotionPolicy provides FluidMotionPolicy(0f),
        ) {
          val backdrop = rememberGlassBackdrop()
          Box(Modifier.fillMaxSize().glassBackdropSource(backdrop)
            .background(Brush.horizontalGradient(listOf(Color.Blue, Color.Yellow))))
          FluidSidebar(backdrop, Modifier.width(304.dp).height(328.dp),
            header = { Text("Testa", Modifier.height(32.dp)) },
            footer = { Text("Piede", Modifier.height(32.dp)) },
          ) {
            items(count) {
              val height = if (count > 2 && it == 0) 360.dp else 72.dp
              Box(Modifier.fillMaxWidth().height(height).background(Color.Red).testTag("riga-$it"))
            }
          }
        }
      }
    }
    compose.frames(2)
    val viewport = list.fetchSemanticsNode().boundsInWindow
    val x = viewport.center.x.roundToInt()
    val top = viewport.top.roundToInt()
    val bottom = viewport.bottom.roundToInt() - 1
    val initial = capture("inizio")
    scroll(56)
    val middle = capture("centro")
    list.performScrollToIndex(count - 1)
    compose.frames(8)
    val last = bounds("riga-${count - 1}")
    val end = capture("fondo")
    compose.runOnIdle { count = 2 }
    compose.frames(2)
    val short = capture("corta")
    fun red(image: Bitmap, y: Int) = image.getPixel(x, y).let { Pixel.red(it) - Pixel.green(it) }
    fun gradient(image: Bitmap, start: Int, sign: Int) {
      val levels = listOf(0, 4, 8, 12, 16).map { red(image, start + sign * it) }
      println("lista $viewport bordo y=$start livelli=$levels")
      assertTrue("gradiente $levels", levels.first() < 45 && levels.last() == 255 &&
        levels.zipWithNext().all { (a, b) -> b - a > 20 })
    }
    assertEquals(255, red(initial, top + 6))
    assertEquals(255, red(end, last.bottom.roundToInt() - 1))
    assertEquals(255, red(short, top + 6))
    assertEquals(255, red(short, bounds("riga-1").bottom.roundToInt() - 1))
    gradient(initial, bottom, -1)
    gradient(middle, top, 1)
    gradient(middle, bottom, -1)
    // La stessa fascia lascia vedere due toni diversi del fondale, come a lista corta.
    for (px in listOf(x - 100, x + 100)) {
      val glass = Pixel.green(short.getPixel(px, bottom))
      assertEquals(glass.toDouble(), Pixel.green(middle.getPixel(px, bottom)).toDouble(), 5.0)
    }
    assertTrue(Pixel.green(short.getPixel(x + 100, bottom)) - Pixel.green(short.getPixel(x - 100, bottom)) > 20)
    for (y in listOf(top - 1, bottom + 1)) assertEquals(initial.getPixel(x, y), middle.getPixel(x, y))
    listOf(initial, middle, end, short).forEach { it.recycle() }
  }

  // Dal riesame di c45cf5bc (D1): una voce più bassa della fascia a un capo della LazyColumn.
  @Test fun primaVoceDa4dp_laFasciaInAltoCresceSenzaSalti() {
    redRows({ Box(Modifier.fillMaxWidth().height(4.dp).background(Color.Red)) }, atEnd = false)
    val series = bandSeries("testa", 24, { it.top.roundToInt() }, 1)
    assertContinuous("in alto", series)
    assertTrue("fascia piena dopo 24 px: $series", series.last() >= 13)
    // A ritroso, verso l'inizio.
    assertContinuous("in alto a ritroso", (0..24).map { step ->
      if (step > 0) scroll(-1, 12)
      val viewport = list.fetchSemanticsNode().boundsInWindow
      val image = capture("testa-ritorno-$step")
      band(image, viewport.center.x.roundToInt(), viewport.top.roundToInt(), 1).also { image.recycle() }
    })
  }

  @Test fun ultimaVoceDa2dp_laFasciaInBassoSiRitiraSenzaSalti() {
    redRows({ Box(Modifier.fillMaxWidth().height(2.dp)) }, atEnd = true)
    // Limite noto, solo misurato: al primo arrivo l'ultima voce non è mai stata disposta e la sua altezza è ignota
    // finché non entra nel viewport. Lì la fascia può accorciarsi in un passo.
    list.performScrollToIndex(16)
    compose.frames(8)
    println("primo arrivo fascia px per passo: ${bandSeries("arrivo", 90, { it.bottom.roundToInt() - 1 }, -1)}")
    // L'ultima voce è già stata disposta una volta: si torna indietro e si riscende di 1 px alla volta.
    list.performScrollToIndex(20)
    compose.frames(8)
    // In Robolectric il disegno parte solo con una cattura, e la barra registra la misura della coda solo disegnando.
    // Senza questa cattura la prova dipenderebbe dalla scansione del primo arrivo qui sopra, che non ha asserzioni.
    capture("coda-fondo").recycle()
    scroll(-30)
    // Lo ScrollBy semantico è animato: 12 fotogrammi per passo, e qualche passo in più dei 30 px.
    val series = bandSeries("coda", 40, { it.bottom.roundToInt() - 1 }, -1)
    assertContinuous("in basso", series)
    assertTrue("al fondo nessuna fascia: $series", series.last() == 0 && series.first() >= 13)
  }

  @Test fun pochiPixelDiScorrimento_eUnaFinestraPiuBassaDiUnaRiga() {
    var height by mutableStateOf(124.dp)
    var content by mutableStateOf(98.dp)
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(EngineSettings(themeMode = ThemeMode.LIGHT), systemBars = false) {
        FluidSidebar(rememberGlassBackdrop(), Modifier.consumeWindowInsets(WindowInsets.systemBars)
          .width(304.dp).height(height)) {
          item { Box(Modifier.fillMaxWidth().height(content).background(Color.Red)) }
        }
      }
    }
    compose.frames(2)
    val viewport = list.fetchSemanticsNode().boundsInWindow
    assertEquals(100f, viewport.height, 0f)
    val x = viewport.center.x.roundToInt()
    val bottom = viewport.bottom.roundToInt()
    fun profile(name: String): List<Int> {
      val image = capture(name)
      val values = (1..16).map { Pixel.green(image.getPixel(x, bottom - it)) }
      image.recycle()
      println("$name verde dal bordo $values")
      return values
    }
    // 98 + 6 + 6 - 100 = 10 px di corsa. Vicino al fondo il gradiente si ritira insieme al contenuto.
    val ten = profile("dieci")
    scroll(9)
    val one = profile("uno")
    scroll(1)
    val end = profile("zero")
    compose.runOnIdle { height = 48.dp }
    compose.frames(2)
    val small = capture("minima")
    val mini = list.fetchSemanticsNode().boundsInWindow
    assertEquals(24f, mini.height, 0f)
    for (dy in 6..17) assertEquals(0, Pixel.green(small.getPixel(x, mini.top.roundToInt() + dy)))
    small.recycle()
    compose.runOnIdle { content = 12.dp }
    compose.frames(2)
    val fits = capture("esatta")
    for (dy in 6..17) assertEquals(0, Pixel.green(fits.getPixel(x, mini.top.roundToInt() + dy)))
    fits.recycle()
    assertTrue("taglio o dissolvenza oltre i 10 px: $ten", ten.first() > 100 && ten[10] == 0)
    assertEquals("a un pixel dal fondo la riga intera resta opaca", 0, one[5])
    assertEquals(0, end[6])
  }
}
