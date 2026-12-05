package dev.antigravity.fluidengine.sample

import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.sample.material.MaterialFinger
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModel
import dev.antigravity.fluidengine.ui.fluid.icons.Animation
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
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
 * R7-C3 (review R7, W3 difetto 1) · Due tocchi ravvicinati sulla pillola.
 *
 * Dalla F8.58 la tab bar consegna la scelta all'app [FluidMotion.TabPuckLeadMillis] (160 ms) dopo il tocco, mentre la bolla
 * si posa. Fino alla R7 ogni tocco lanciava un suo rinvio, con la scheda di quel momento: toccata la seconda e poi, prima dei
 * 160 ms, la terza, la bolla andava subito alla terza ma l'app riceveva la seconda e poi la terza. Con le pagine vive la
 * seconda compariva per il tempo fra i due tocchi (e in Mail e Archive passava anche al loro navigatore).
 *
 * Ora la scelta in attesa è una sola: il tocco dopo la sostituisce, e la scheda già aperta la annulla (non si consegna
 * niente: l'app è già lì). Un secondo tocco sulla scheda verso cui la bolla va non consegna una seconda volta, e una scelta
 * arrivata da fuori nel frattempo (un collegamento, Indietro) vince sul tocco rimasto in attesa.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class R7c3PillTapTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private lateinit var view: View
  private lateinit var finger: MaterialFinger
  private var selected by mutableStateOf("rossa")

  /** Le scelte che l'app ha ricevuto dalla barra, con l'ora dell'orologio della prova. */
  private val clicks = ArrayList<Pair<String, Long>>()

  private val pages = listOf(
    Triple("rossa", "Rossa", Color(0xFFE53935)),
    Triple("blu", "Blu", Color(0xFF1E5BD8)),
    Triple("verde", "Verde", Color(0xFF2E9E44)),
  )

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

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

  private fun scene() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      view = LocalView.current
      FluidTheme(settings = remember { EngineSettings(themeMode = ThemeMode.LIGHT, dynamicColorEnabled = false) }) {
        CompositionLocalProvider(
          LocalFluidGlassModel provides FluidGlassModel.Liquid,
          LocalContentColor provides MaterialTheme.colorScheme.onSurface,
        ) {
          val backdrop = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(pages.first { it.first == selected }.third))
            Box(
              Modifier.align(Alignment.BottomCenter).padding(
                horizontal = FluidFloatingTabBarDefaults.HorizontalMargin,
                vertical = FluidFloatingTabBarDefaults.BottomMargin,
              ),
            ) {
              FluidFloatingTabBar(selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop) {
                pages.forEachIndexed { index, (key, label, _) ->
                  tab(
                    key = key,
                    title = { Text(label) },
                    icon = {
                      FluidIcon(
                        imageVector = when (index) { 0 -> FluidIcons.Filled.Home; 1 -> FluidIcons.Filled.Animation; else -> FluidIcons.Settings },
                        contentDescription = null,
                      )
                    },
                    onClick = {
                      clicks += key to compose.mainClock.currentTime
                      selected = key
                    },
                  )
                }
              }
            }
          }
        }
      }
    }
    advance(1_000)
    finger = MaterialFinger(view)
  }

  /** I tasti della barra: l'unione dei nodi cliccabili nella banda in basso (150 dp). */
  private fun bar(): Rect {
    val top = view.height - 150f * view.resources.displayMetrics.density
    val nodes = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
      .map { it.boundsInRoot }.filter { it.top >= top && it.width > 0f }
    return Rect(nodes.minOf { it.left }, nodes.minOf { it.top }, nodes.maxOf { it.right }, nodes.maxOf { it.bottom })
  }

  private fun tabCenter(index: Int): Offset {
    val r = bar()
    return Offset(r.left + r.width * (index + 0.5f) / pages.size, r.center.y)
  }

  /** Un tocco sulla scheda [index]: giù, un fotogramma, su. Torna l'ora del rilascio. */
  private fun tap(index: Int): Long {
    val at = tabCenter(index)
    finger.down(at)
    frame()
    val up = compose.mainClock.currentTime
    finger.up(at)
    return up
  }

  /** Due tocchi a circa 80 ms l'uno dall'altro (cinque fotogrammi), prima dei 160 ms della consegna. */
  private fun twoTaps(first: Int, second: Int): Long {
    clicks.clear()
    tap(first)
    repeat(4) { frame() }
    val up = tap(second)
    advance(800)
    return up
  }

  @Test fun `toccata la seconda e subito la terza l'app riceve solo la terza, 160 ms dopo il secondo tocco`() {
    scene()
    val up = twoTaps(first = 1, second = 2)
    println("R7c3PillTap seconda poi terza: ${clicks.map { it.first to it.second - up }}")
    assertEquals("l'app riceve una scelta sola, l'ultima toccata", listOf("verde"), clicks.map { it.first })
    val lead = clicks.single().second - up
    assertTrue("la scelta arriva $lead ms dopo il secondo tocco (${FluidMotion.TabPuckLeadMillis})",
      lead >= FluidMotion.TabPuckLeadMillis - 16 && lead <= FluidMotion.TabPuckLeadMillis + 32)
    assertEquals("verde", selected)
  }

  @Test fun `toccata un'altra scheda e poi di nuovo quella aperta l'app non riceve niente`() {
    scene()
    twoTaps(first = 1, second = 0)
    println("R7c3PillTap seconda poi quella aperta: ${clicks.map { it.first }}")
    assertEquals("si torna alla scheda già aperta: nessuna scelta da consegnare (né «torna in cima»)",
      emptyList<String>(), clicks.map { it.first })
    assertEquals("rossa", selected)
  }

  @Test fun `due tocchi sulla stessa scheda nuova la consegnano una volta sola`() {
    scene()
    val up = twoTaps(first = 2, second = 2)
    println("R7c3PillTap due volte la terza: ${clicks.map { it.first to it.second - up }}")
    assertEquals("una consegna sola", listOf("verde"), clicks.map { it.first })
    assertEquals("verde", selected)
  }

  @Test fun `una scelta arrivata da fuori mentre il tocco aspetta vince sul tocco`() {
    scene()
    clicks.clear()
    tap(1)
    repeat(4) { frame() }
    // Un collegamento, Indietro, la pagina che naviga da sé: l'app sceglie la terza prima dei 160 ms.
    compose.runOnUiThread { selected = "verde" }
    advance(800)
    println("R7c3PillTap seconda e poi la terza da fuori: ${clicks.map { it.first }}")
    assertEquals("il tocco superato non si consegna", emptyList<String>(), clicks.map { it.first })
    assertEquals("verde", selected)
  }
}
