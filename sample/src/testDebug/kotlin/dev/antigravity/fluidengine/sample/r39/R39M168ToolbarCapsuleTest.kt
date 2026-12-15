package dev.antigravity.fluidengine.sample.r39

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidAdaptiveNavigation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainerDiagnostics
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidTabItem
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Inbox
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.navigation.FluidNavHost
import dev.antigravity.fluidengine.ui.navigation.composable
import dev.antigravity.fluidengine.ui.navigation.rememberFluidNavController
import dev.antigravity.fluidengine.ui.page.FluidTabPages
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
 * R39 · **M-168** (Pampa Mail, F7.6 Giro 0 su `v4.0.0-r38`) · La barra della zona Chat.
 *
 * - **(a)** In `ChatZoneScreen` la barra passava dinamicamente da 2 azioni (`chat:new` + `chat:settings`) a 1: restava mezza
 *   capsula di vetro vuota a sinistra; tornando a 2 la seconda icona usciva dalla capsula. Qui la capsula del gruppo
 *   (il riposo del piano di vetro della barra, `FluidGlassContainerDiagnostics.lastRest`) deve stringersi al tasto rimasto e
 *   riallargarsi ai due tasti, col movimento e col movimento ridotto (lì subito), nella pagina da sola e dentro le pagine
 *   delle schede di un host (`FluidNavHost` → `FluidTabPages`, come il guscio di Mail).
 * - **(b)** Ricreando l'Activity direttamente sulla zona Chat (tema, lingua, rotazione) `chat:settings` spariva dalla barra, e
 *   sul tablet (barra laterale e un foglio aperto) il titolo grande «Chat» si disegnava due volte sovrapposto. Qui la
 *   ricreazione vera (`ActivityScenario.recreate()`) con lo stesso contenuto, come fa `onCreate` dell'app: tornano tutte e due
 *   le azioni, e il titolo grande ha lo stesso inchiostro di prima (una copia sola, allo stesso posto).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w411dp-h891dp-xxhdpi")
class R39M168ToolbarCapsuleTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var two by mutableStateOf(true)
  private val density get() = compose.activity.resources.displayMetrics.density

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassContainerDiagnostics.resetForTesting()
  }

  @Composable
  private fun ChatScreen(settings: Boolean) {
    FluidScreen(
      title = "Chat",
      toolbar = {
        button("chat:new", FluidIcons.Edit, "Nuova chat", {})
        if (settings) button("chat:settings", FluidIcons.Settings, "Impostazioni della chat", {})
      },
    ) {
      items(30) { Text("Conversazione $it") }
    }
  }

  private fun showA(inHost: Boolean, reduced: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides if (reduced) FluidMotionPolicy(0f) else FluidMotionPolicy.Default) {
          if (!inHost) {
            ChatScreen(two)
          } else {
            val nav = rememberFluidNavController()
            FluidNavHost(nav, "zone") {
              composable("zone") { FluidTabPages(selected = "chat") { ChatScreen(two) } }
            }
          }
        }
      }
    }
    R39Pixels.settle(compose)
  }

  private fun button(label: String): Rect? =
    compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot

  /** Il pezzo di vetro del riposo che contiene il centro del tasto [label] (nelle coordinate della barra, spostate di [dx]). */
  private fun capsuleOf(label: String, dx: Float): Rect? {
    val at = button(label) ?: return null
    val x = at.center.x - dx
    return FluidGlassContainerDiagnostics.lastRest.map { it.bounds }
      .filter { x in it.left..it.right && it.height < 80 * density }
      .minByOrNull { it.width }
  }

  private fun log(label: String): String =
    "$label: riposo=" + FluidGlassContainerDiagnostics.lastRest.joinToString { "${it.id} ${it.bounds}" } +
      " nuova=${button("Nuova chat")} impostazioni=${button("Impostazioni della chat")}"

  private fun caseA(inHost: Boolean, reduced: Boolean) {
    showA(inHost, reduced)
    if (reduced) return caseReduced(inHost)
    val new0 = button("Nuova chat")!!
    val set0 = button("Impostazioni della chat")!!
    // Lo scarto fra le coordinate della barra (quelle del piano) e quelle della finestra: la capsula dei due tasti a riposo
    // finisce dove finisce il secondo tasto.
    val restTwo = FluidGlassContainerDiagnostics.lastRest.map { it.bounds }.filter { it.height < 80 * density }.maxByOrNull { it.width }
      ?: error(log("a riposo con due tasti non c'è vetro"))
    val dx = set0.right - restTwo.right
    val trace = StringBuilder().appendLine(log("due tasti")).appendLine("scarto=$dx")
    fun settleAndRead(label: String) {
      // Col movimento il viaggio del vetro finisce.
      R39Pixels.settle(compose, 1_500)
      trace.appendLine(log(label))
    }
    two = false
    settleAndRead("un tasto")
    val one = capsuleOf("Nuova chat", dx) ?: error(trace.toString())
    val newOne = button("Nuova chat")!!
    val unit = new0.width
    println("R39 M-168a host=$inHost ridotto=false\n$trace")
    assertTrue(
      "da 2 a 1: la capsula deve stringersi al tasto rimasto (larga ${one.width}, tasto $unit):\n$trace",
      one.width <= unit + 8 * density && one.left + dx >= newOne.left - 4 * density,
    )
    two = true
    settleAndRead("di nuovo due tasti")
    val set2 = button("Impostazioni della chat")!!
    val new2 = button("Nuova chat")!!
    val both = capsuleOf("Impostazioni della chat", dx) ?: error(trace.toString())
    println("R39 M-168a host=$inHost ridotto=false\n$trace")
    assertTrue(
      "da 1 a 2: i due tasti devono stare dentro la capsula ($both, nuova $new2, impostazioni $set2):\n$trace",
      both.left + dx <= minOf(new2.left, set2.left) + 4 * density && both.right + dx >= maxOf(new2.right, set2.right) - 4 * density,
    )
    assertEquals("la capsula dei due tasti torna quella di prima", restTwo.width, both.width, 4 * density)
  }

  /**
   * Col movimento ridotto la barra non fa viaggiare il vetro: i due stati si incrociano in dissolvenza nei loro posti di
   * riposo (scheda `toolbar.md`, «Con movimento ridotto…»), ognuno col suo piano. Nella prima versione la prova guardava a
   * 48 ms, a metà della dissolvenza, e leggeva il riposo del piano che se ne andava. Qui, fotogramma per fotogramma: nessun
   * viaggio parte, i tasti sono subito nella geometria finale, e il piano dello stato nuovo pubblica la capsula giusta;
   * a dissolvenza finita resta un piano solo.
   */
  private fun caseReduced(inHost: Boolean) {
    val new0 = button("Nuova chat")!!
    val set0 = button("Impostazioni della chat")!!
    val restTwo = restOf("chat:new,chat:settings") ?: error(log("a riposo con due tasti non c'è la capsula dei due"))
    val dx = set0.right - restTwo.right
    val containers = FluidGlassContainerDiagnostics.liveContainers
    val journeys = FluidGlassContainerDiagnostics.totalJourneys
    val trace = StringBuilder().appendLine(log("due tasti")).appendLine("scarto=$dx contenitori=$containers")

    /** I riposi pubblicati fotogramma per fotogramma, finché la dissolvenza (200 ms) è finita da un pezzo. */
    fun frames(label: String): List<List<dev.antigravity.fluidengine.ui.fluid.FluidGlassPieceRecord>> {
      val seen = ArrayList<List<dev.antigravity.fluidengine.ui.fluid.FluidGlassPieceRecord>>()
      // Nella dissolvenza ci sono le facce dei due stati: basta che quella nuova sia al posto finale nei primi tre
      // fotogrammi (48 ms). Dentro le pagine di un host la faccia nuova arriva un fotogramma dopo quella da sola.
      val newFirst = ArrayList<Rect>()
      val setFirst = ArrayList<Rect>()
      repeat(40) { i ->
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        val rest = FluidGlassContainerDiagnostics.lastRest
        if (seen.lastOrNull() !== rest) {
          seen += rest
          trace.appendLine("$label f%02d: ".format(i + 1) + rest.joinToString { "${it.id} ${it.bounds}" } +
            " contenitori=${FluidGlassContainerDiagnostics.liveContainers}")
        }
        if (i < ImmediateFrames) {
          newFirst += buttons("Nuova chat")
          setFirst += buttons("Impostazioni della chat")
        }
      }
      compose.waitForIdle()
      trace.appendLine(log("$label, a regime") + " contenitori=${FluidGlassContainerDiagnostics.liveContainers}")
      trace.appendLine("$label f01..f%02d: nuova=$newFirst impostazioni=$setFirst".format(ImmediateFrames))
      val newEnd = button("Nuova chat")
      val setEnd = button("Impostazioni della chat")
      assertTrue("$label: «Nuova chat» non è subito al suo posto finale ($newEnd)\n$trace", newEnd == null || newEnd in newFirst)
      assertTrue("$label: «Impostazioni» non è subito al suo posto finale ($setEnd)\n$trace", setEnd == null || setEnd in setFirst)
      return seen
    }

    fun capsule(seen: List<List<dev.antigravity.fluidengine.ui.fluid.FluidGlassPieceRecord>>, members: String): Rect? =
      seen.asReversed().firstNotNullOfOrNull { rest -> rest.firstOrNull { it.id.toString().startsWith("FluidToolbarGlassId($members#") } }
        ?.bounds

    two = false
    val toOne = frames("un tasto")
    val one = capsule(toOne, "chat:new")
    val newOne = button("Nuova chat")!!
    println("R39 M-168a host=$inHost ridotto=true\n$trace")
    assertTrue("da 2 a 1: il piano dello stato nuovo non ha pubblicato la capsula del tasto rimasto\n$trace", one != null)
    assertTrue(
      "da 2 a 1: la capsula deve stringersi al tasto rimasto (${one!!}, tasto $newOne):\n$trace",
      one.width <= new0.width + 8 * density && abs(one.left + dx - newOne.left) <= 4 * density,
    )
    assertEquals("da 2 a 1: a dissolvenza finita resta un piano solo\n$trace", containers, FluidGlassContainerDiagnostics.liveContainers)

    two = true
    val toTwo = frames("di nuovo due tasti")
    val both = capsule(toTwo, "chat:new,chat:settings")
    val set2 = button("Impostazioni della chat")!!
    val new2 = button("Nuova chat")!!
    println("R39 M-168a host=$inHost ridotto=true\n$trace")
    assertTrue("da 1 a 2: il piano dello stato nuovo non ha pubblicato la capsula dei due tasti\n$trace", both != null)
    assertTrue(
      "da 1 a 2: i due tasti devono stare dentro la capsula (${both!!}, nuova $new2, impostazioni $set2):\n$trace",
      both.left + dx <= minOf(new2.left, set2.left) + 4 * density && both.right + dx >= maxOf(new2.right, set2.right) - 4 * density,
    )
    assertEquals("la capsula dei due tasti torna quella di prima", restTwo.width, both.width, 4 * density)
    assertEquals("da 1 a 2: a dissolvenza finita resta un piano solo\n$trace", containers, FluidGlassContainerDiagnostics.liveContainers)
    assertEquals("col movimento ridotto il vetro non viaggia\n$trace", journeys, FluidGlassContainerDiagnostics.totalJourneys)
    assertEquals(set0, set2)
  }

  private fun buttons(label: String): List<Rect> =
    compose.onAllNodes(hasContentDescription(label), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }

  private fun restOf(members: String): Rect? =
    FluidGlassContainerDiagnostics.lastRest.firstOrNull { it.id.toString().startsWith("FluidToolbarGlassId($members#") }?.bounds

  @Test fun `a - pagina da sola, la capsula segue il numero dei tasti`() = caseA(inHost = false, reduced = false)

  @Test fun `a - pagina da sola col movimento ridotto, la capsula cambia subito`() = caseA(inHost = false, reduced = true)

  @Test fun `a - nelle schede di un host, la capsula segue il numero dei tasti`() = caseA(inHost = true, reduced = false)

  @Test fun `a - nelle schede di un host col movimento ridotto`() = caseA(inHost = true, reduced = true)

  // ---- (b) -----------------------------------------------------------------------------------------------------------

  private val zones = listOf(FluidTabItem("posta", "Posta", FluidIcons.Inbox), FluidTabItem("chat", "Chat", FluidIcons.Edit))

  private val shell: @Composable () -> Unit = {
    FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
      val modal = rememberFluidGlassModalHostState()
      CompositionLocalProvider(LocalFluidGlassModalHostState provides modal) {
        Box(Modifier.fillMaxSize()) {
          val nav = rememberFluidNavController()
          FluidNavHost(nav, "zone") {
            composable("zone") {
              var zone by rememberSaveable { mutableStateOf("chat") }
              FluidAdaptiveNavigation(zones, zone, { zone = it.route }) {
                FluidTabPages(selected = zone) { key ->
                  if (key == "chat") {
                    var sheet by rememberSaveable { mutableStateOf(false) }
                    FluidScreen(
                      title = "Chat",
                      toolbar = {
                        button("chat:new", FluidIcons.Edit, "Nuova chat", { sheet = true })
                        button("chat:settings", FluidIcons.Settings, "Impostazioni della chat", {})
                      },
                    ) {
                      items(30) { Text("Conversazione $it") }
                    }
                    FluidGlassSheet(visible = sheet, onDismissRequest = { sheet = false }, paneTitle = "Nuova chat") {
                      Text("Scrivi a…")
                    }
                  } else {
                    FluidScreen(title = "Posta", toolbar = { button("posta:new", FluidIcons.Edit, "Scrivi", {}) }) {
                      items(30) { Text("Messaggio $it") }
                    }
                  }
                }
              }
            }
          }
          FluidGlassModalHost(modal, null)
        }
      }
    }
  }

  private fun recreate() {
    compose.activityRule.scenario.recreate()
    compose.mainClock.autoAdvance = false
    compose.setContent(shell)
    R39Pixels.settle(compose, 1_500)
  }

  /** L'inchiostro del titolo grande «Chat»: nel riquadro della sua intestazione, allargato di 12 dp. */
  private fun titleInk(label: String): R39Pixels.Ink? {
    R39Pixels.copyWindow(compose.activity)?.recycle()
    val image = R39Pixels.copyWindow(compose.activity) ?: error("$label: la finestra non si copia")
    val node = compose.onAllNodes(hasText("Chat") and isHeading(), useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()
      ?: error("$label: il titolo grande non c'è")
    val b = node.boundsInRoot
    val d = density
    val area = R39Pixels.rect(b.left - 12 * d, b.top - 12 * d, b.left + 240 * d, b.bottom + 12 * d, image)
    val ink = R39Pixels.ink(image, area, R39Pixels.background(image, area))
    File("build/r39-m168").apply { mkdirs() }.let { dir ->
      File(dir, "$label.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    image.recycle()
    println("R39 M-168b $label: titolo $b inchiostro $ink")
    return ink
  }

  private fun caseB(openSidebarAndSheet: Boolean) {
    compose.mainClock.autoAdvance = false
    compose.setContent(shell)
    R39Pixels.settle(compose, 1_500)
    if (openSidebarAndSheet) {
      compose.onNodeWithContentDescription("Pannello laterale").performClick()
      R39Pixels.settle(compose, 1_500)
    }
    val before = titleInk("prima")
    assertTrue("prima: le due azioni ci sono", button("Nuova chat") != null && button("Impostazioni della chat") != null)
    if (openSidebarAndSheet) {
      compose.onNodeWithContentDescription("Nuova chat").performClick()
      R39Pixels.settle(compose, 1_500)
    }
    recreate()
    assertTrue("dopo la ricreazione «Nuova chat» c'è", button("Nuova chat") != null)
    assertTrue("dopo la ricreazione «Impostazioni della chat» c'è", button("Impostazioni della chat") != null)
    if (openSidebarAndSheet) {
      // Il foglio si chiude per guardare il titolo senza il suo velo.
      compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
      R39Pixels.settle(compose, 1_500)
    }
    val after = titleInk("dopo")
    requireNotNull(before)
    assertTrue("dopo la ricreazione il titolo grande non c'è", after != null)
    assertTrue(
      "dopo la ricreazione il titolo grande è disegnato in un altro modo (due copie?): prima $before, dopo $after",
      abs(after!!.left - before.left) <= 2 && abs(after.top - before.top) <= 2 &&
        abs(after.right - before.right) <= 2 && abs(after.count - before.count) <= before.count * 0.1f,
    )
  }

  @Test fun `b - telefono, ricreando sulla zona Chat tornano le due azioni e un titolo solo`() = caseB(openSidebarAndSheet = false)

  @Test
  @Config(sdk = [35], qualifiers = "it-w1205dp-h753dp-land-340dpi")
  fun `b - tablet con barra laterale e foglio, ricreando tornano le azioni e un titolo solo`() = caseB(openSidebarAndSheet = true)

  private companion object {
    /** «Subito», col movimento ridotto: la geometria nuova entro tre fotogrammi (48 ms), senza viaggio del vetro. */
    const val ImmediateFrames = 3
  }
}
