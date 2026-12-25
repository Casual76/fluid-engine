package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchField
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.FluidTabRole
import dev.antigravity.fluidengine.ui.fluid.FluidTabSearchActivation
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.Search
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.io.File
import java.time.Duration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.After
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
 * R39.3 · **E-155** (Pampa Archive, 23/12) · Il titolo grande quando la navigazione passa dalla capsula in alto alla barra
 * laterale e torna, con un host di pagine (`FluidNavHost`) **dentro** la `FluidAdaptiveNavigation`: la forma del guscio di
 * Archive, che la prova della R39 (`R39E155TitleBandTest`: l'host fuori dalla navigazione, o nessun host) non aveva. Sulla
 * R39.2 il titolo restava ingrandito due volte e fuori posto, o non si vedeva, dal primo fotogramma e anche da fermo.
 *
 * Il titolo si misura dai pixel, rispetto al primo elemento della pagina (la fila dei chip): deve esserci, col bordo
 * sinistro, il destro, la cima e il fondo che ha a riposo, a ogni fotogramma del passaggio e da fermo. La sequenza: apre,
 * chiude, riapre, cambia scheda e torna, richiude, riapre. I numeri e le immagini vanno in `build/r393-e155/<caso>/`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w1280dp-h800dp-land-320dpi")
class R393E155ShellTitleTest {
  /** Quanto durano le animazioni: 1, o quasi zero per arrivare in uno o due fotogrammi come un dispositivo che ne salta tanti. */
  private val pace = object : MotionDurationScale {
    override var scaleFactor = 1f
  }

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>(effectContext = pace)

  /** Che cosa sta fra la navigazione e la pagina. */
  private enum class Shell { TabsWithHosts, Tabs, Host, Bare }

  private class Case(
    val label: String,
    val tab: String,
    val shell: Shell,
    /** Il vetro nuovo. Di serie quello di riserva: qui il titolo si comporta allo stesso modo, e ogni disegno costa molto meno. */
    val healthyGlass: Boolean = false,
    val jump: Boolean = false,
    /** Un fotogramma guardato ogni tanti. */
    val every: Int = 1,
    val rtl: Boolean = false,
    val fontScale: Float = 1f,
    val toolbar: Boolean = false,
    /** La pagina già scorsa: il titolo è agganciato nella barra. */
    val scrolled: Boolean = false,
  )

  private lateinit var case: Case
  private var route by mutableStateOf("recenti")
  private var window by mutableStateOf(DpSize(1280.dp, 800.dp))
  private val log = StringBuilder()
  private val out by lazy { File("build/r393-e155/${case.label}").apply { mkdirs() } }

  @Before fun start() = FluidGlassDiagnostics.resetForTesting()

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    if (::case.isInitialized) {
      File(out, "log.txt").writeText("$log")
      println("R39.3 E-155 ${case.label}\n$log")
    }
  }

  private val items = listOf(
    FluidTabItem("recenti", "Recenti", FluidIcons.History),
    FluidTabItem("sfoglia", "Sfoglia", FluidIcons.Folder),
    FluidTabItem("cerca", "Cerca", FluidIcons.Search, role = FluidTabRole.Search),
  )

  @Composable private fun Navigation() {
    var query by remember { mutableStateOf("") }
    Box(Modifier.size(window).background(MaterialTheme.colorScheme.background)) {
      FluidAdaptiveNavigation(
        items, route, { route = it.route },
        searchActivation = FluidTabSearchActivation.SearchTabSelection,
        searchBarContent = { field -> FluidSearchField(query, { query = it }, field, placeholder = "Trova file e cartelle") },
      ) {
        Box(Modifier.fillMaxSize().fluidChromePages()) {
          when (case.shell) {
            Shell.TabsWithHosts -> FluidTabPages(selected = route) { tab -> Hosted(tab) }
            Shell.Tabs -> FluidTabPages(selected = route) { tab -> Page(tab) }
            Shell.Host -> key(route) { Hosted(route) }
            Shell.Bare -> key(route) { Page(route) }
          }
        }
      }
    }
  }

  @Composable private fun Hosted(tab: String) {
    FluidNavHost(rememberFluidNavController(), "casa", Modifier.fillMaxSize()) {
      composable("casa") { Page(tab) }
    }
  }

  @Composable private fun Page(tab: String) {
    Box(Modifier.fillMaxSize().testTag("pagina")) {
      FluidScreen(
        title = items.first { it.route == tab }.label,
        search = null,
        listState = rememberLazyListState(initialFirstVisibleItemIndex = if (case.scrolled) 3 else 0),
        toolbar = if (case.toolbar) ({ title() }) else null,
      ) {
        item("chip") {
          FlowRow(Modifier.testTag("chip"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (name in listOf("Tipo", "Data", "Dimensione", "Posizione")) FluidChip(name, false, {})
          }
        }
        if (case.scrolled) items(12) { Spacer(Modifier.height(240.dp)) }
      }
    }
  }

  private fun bounds(tag: String): Rect? =
    compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  /** Dove sta l'inchiostro del titolo rispetto al suo riferimento. */
  private data class Place(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    override fun toString() = "x $left..$right, y $top..$bottom"
  }

  /** [within]: guarda solo dove il titolo sta a riposo, per il fotogramma in cui sopra la pagina passano pezzi della navigazione. */
  private fun look(name: String, save: Boolean, within: Place? = null): Place? {
    val image = R39Pixels.copyWindow(compose.activity) ?: error("$name: la finestra non si copia")
    val field = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .maxOfOrNull { it.boundsInRoot.bottom } ?: 0f
    val x: Int
    val y: Int
    val area: android.graphics.Rect
    if (case.scrolled) {
      // Il titolo agganciato: il centro della pagina, e la riga della barra (46 dp sotto la fascia della capsula, 80 dp).
      val page = requireNotNull(bounds("pagina")) { "$name: la pagina non c'è" }
      val band = if (page.left > 100f) 0 else 160
      x = page.center.x.toInt()
      y = band
      area = R39Pixels.rect(page.left + 40, band.toFloat(), page.right - 40, band + 92f, image)
    } else {
      val chips = requireNotNull(bounds("chip")) { "$name: i chip non ci sono" }
      x = (if (case.rtl) chips.right else chips.left).toInt()
      y = chips.top.toInt()
      val top = max(field + 8, chips.top - 140 * case.fontScale)
      area = if (case.rtl) R39Pixels.rect(0f, top, chips.right + 60, chips.top - 1, image)
      else R39Pixels.rect(chips.left - 60, top, image.width.toFloat(), chips.top - 1, image)
    }
    if (within != null) {
      area.left = max(area.left, x + within.left - 4)
      area.right = min(area.right, x + within.right + 4)
      area.top = max(area.top, y + within.top - 4)
    }
    val ink = R39Pixels.ink(image, area, 240)
    if (save) File(out, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    image.recycle()
    val place = ink?.let { Place(it.left - x, it.top - y, it.right - x, it.bottom - y) }
    log.appendLine("$name riferimento=($x, $y) titolo=${place ?: "NON SI VEDE"}")
    return place
  }

  /**
   * Da fermo: la finestra si disegna per qualche fotogramma, come sul dispositivo (una pagina appena tornata registra il suo
   * corpo al primo disegno e si vede dal secondo), poi si guarda. I chip devono vedersi: su una pagina vuota non si misura.
   */
  private fun atRest(name: String): Place? {
    repeat(4) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      R39Pixels.copyWindow(compose.activity)?.recycle()
    }
    if (!case.scrolled) {
      val image = R39Pixels.copyWindow(compose.activity) ?: error("$name: la finestra non si copia")
      val chips = requireNotNull(bounds("chip")) { "$name: i chip non ci sono" }
      val ink = R39Pixels.ink(image, R39Pixels.rect(chips.left + 20, chips.top + 20, chips.right - 20, chips.bottom - 20, image), 240)
      image.recycle()
      assertTrue("${case.label}, $name: i chip non si vedono, la pagina è vuota", ink != null)
    }
    return look(name, true)
  }

  private fun away(rest: Place, now: Place?): Boolean = now == null || abs(now.left - rest.left) > MaxShiftPx ||
    abs(now.right - rest.right) > MaxShiftPx || abs(now.top - rest.top) > MaxShiftPx || abs(now.bottom - rest.bottom) > MaxShiftPx

  /**
   * Il titolo al suo posto, tagliato da un lato dal pannello laterale che si disegna ancora intero sopra la pagina: al primo
   * fotogramma della chiusura, col vetro di riserva. Non è il titolo che si sposta (come in `R39E155TitleBandTest`).
   */
  private fun covered(rest: Place, now: Place): Boolean = abs(now.bottom - rest.bottom) <= MaxShiftPx &&
    now.top >= rest.top - MaxShiftPx && now.left >= rest.left - MaxShiftPx && now.right <= rest.right + MaxShiftPx &&
    (abs(now.left - rest.left) <= MaxShiftPx) != (abs(now.right - rest.right) <= MaxShiftPx)

  private fun show(case: Case): Place {
    this.case = case
    // Il vetro nuovo senza i programmi a otto lastre, che il compilatore di Robolectric rifiuta (R39E155TitleBandTest).
    if (case.healthyGlass) {
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(
        accept = true, refusing = setOf("GlassBody8ShaderString", "GlassBodyFilms8ShaderString", "GlassLight8ShaderString"),
      )
    } else {
      FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    }
    compose.mainClock.autoAdvance = false
    route = if (case.tab == "recenti") "recenti" else "sfoglia"
    compose.setContent {
      CompositionLocalProvider(
        LocalDensity provides Density(2f, case.fontScale),
        LocalLayoutDirection provides if (case.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
      ) {
        FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) { Navigation() }
      }
    }
    R39Pixels.settle(compose)
    route = case.tab
    R39Pixels.settle(compose)
    return requireNotNull(atRest("0-riposo")) { "${case.label}: a riposo il titolo non si vede" }
  }

  private fun journey(case: Case) {
    val rest = show(case)
    val bad = ArrayList<String>()
    val hidden = ArrayList<String>()
    fun check(name: String, now: Place?) {
      if (now != null && !name.endsWith("fine") && covered(rest, now)) hidden += "$name: $now"
      else if (away(rest, now)) bad += "$name: ${now ?: "il titolo non si vede"}"
    }
    fun turn(name: String, open: Boolean, frames: Boolean) {
      if (case.jump) pace.scaleFactor = 0.02f
      compose.onNodeWithContentDescription(if (open) "Pannello laterale" else "Chiudi il pannello").performClick()
      if (frames) for (i in 1..(if (case.jump) 6 else 60 / case.every)) {
        repeat(case.every) {
          Snapshot.sendApplyNotifications()
          compose.mainClock.advanceTimeByFrame()
          shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        }
        // Col vetro di riserva, al primo fotogramma della chiusura, il pannello è ancora intero sopra la pagina e il suo tasto e
        // la riga scelta si disegnano già verso la capsula, all'altezza del titolo: lì si guarda solo il posto del titolo.
        val crossing = !open && i == 1 && !case.healthyGlass
        "$name-%02d".format(i).let { check(it, look(it, case.jump || i % 8 == 1, rest.takeIf { crossing })) }
      }
      pace.scaleFactor = 1f
      R39Pixels.settle(compose, 1_500)
      "$name-fine".let { check(it, atRest(it)) }
    }
    // Agganciato, il titolo resta al centro della pagina: durante la corsa la pagina si stringe e lui la segue; si guarda da fermo.
    turn("1-apre", open = true, frames = !case.scrolled)
    turn("2-chiude", open = false, frames = !case.scrolled)
    turn("3-riapre", open = true, frames = false)
    route = "sfoglia"
    R39Pixels.settle(compose)
    route = case.tab
    R39Pixels.settle(compose)
    check("4-ritorno", atRest("4-ritorno"))
    turn("5-richiude", open = false, frames = false)
    turn("6-riapre", open = true, frames = false)
    assertTrue("${case.label}: il titolo resta coperto in ${hidden.size} fotogrammi:\n" + hidden.joinToString("\n"),
      hidden.size <= MaxCoveredFrames)
    assertTrue("${case.label}: riposo $rest, fuori posto ${bad.size} volte:\n" + bad.joinToString("\n"), bad.isEmpty())
  }

  @Test fun `Cerca col campo, a ogni fotogramma`() = journey(Case("cerca-passo", "cerca", Shell.TabsWithHosts))

  @Test fun `Cerca col campo, a salti, vetro nuovo`() =
    journey(Case("cerca-salto-nuovo", "cerca", Shell.TabsWithHosts, healthyGlass = true, jump = true))

  @Test fun `Cerca col campo, quindici fotogrammi fra un disegno e l'altro`() =
    journey(Case("cerca-radi", "cerca", Shell.TabsWithHosts, every = 15))

  @Test fun `senza campo, schede con gli host`() = journey(Case("recenti-schede-host", "recenti", Shell.TabsWithHosts))

  @Test fun `senza campo, solo un host`() = journey(Case("recenti-host", "recenti", Shell.Host))

  @Test fun `senza campo, solo un host, vetro nuovo`() =
    journey(Case("recenti-host-nuovo", "recenti", Shell.Host, healthyGlass = true, every = 4))

  @Test fun `senza campo, schede senza host`() = journey(Case("recenti-schede", "recenti", Shell.Tabs))

  @Test fun `senza campo, pagina da sola`() = journey(Case("recenti-sola", "recenti", Shell.Bare))

  @Test fun `barra dichiarata nell'host`() = journey(Case("dichiarata-host", "recenti", Shell.Host, toolbar = true))

  @Test fun `barra dichiarata nella pagina`() = journey(Case("dichiarata-sola", "recenti", Shell.Bare, toolbar = true))

  @Test fun `da destra a sinistra`() = journey(Case("rtl-host", "recenti", Shell.Host, rtl = true))

  @Test fun `testo grande`() = journey(Case("testo-grande-host", "recenti", Shell.Host, fontScale = 1.5f))

  @Test fun `pagina già scorsa`() = journey(Case("scorsa-host", "recenti", Shell.Host, scrolled = true))

  /** La finestra che si stringe (il rail) e torna larga, con la barra laterale chiusa e aperta. */
  @Test fun `finestra che ruota`() {
    val rest = show(Case("rotazione-host", "recenti", Shell.Host))
    val bad = ArrayList<String>()
    fun turnWindow(name: String, size: DpSize) {
      window = size
      R39Pixels.settle(compose, 1_500)
      val now = atRest(name)
      if (away(rest, now)) bad += "$name: ${now ?: "il titolo non si vede"}"
    }
    turnWindow("1-stretta", DpSize(800.dp, 800.dp))
    turnWindow("2-larga", DpSize(1280.dp, 800.dp))
    compose.onNodeWithContentDescription("Pannello laterale").performClick()
    R39Pixels.settle(compose, 1_500)
    turnWindow("3-stretta", DpSize(800.dp, 800.dp))
    turnWindow("4-larga", DpSize(1280.dp, 800.dp))
    assertTrue("rotazione: riposo $rest, fuori posto:\n" + bad.joinToString("\n"), bad.isEmpty())
  }

  private companion object {
    /** Lo scarto concesso: un dp. */
    const val MaxShiftPx = 2

    /** Quanti fotogrammi il pannello che si ritira può coprire il titolo, che sta al suo posto. */
    const val MaxCoveredFrames = 2
  }
}
