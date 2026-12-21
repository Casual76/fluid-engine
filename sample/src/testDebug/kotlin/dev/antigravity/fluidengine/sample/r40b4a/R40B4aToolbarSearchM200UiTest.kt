@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample.r40b4a

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import kotlinx.coroutines.runBlocking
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
 * R40-B4a · M-200 · Sotto vetro di ripiego (`forceShaderVerdictsForTesting(accept = false)`),
 * se un cambio barra (titolo/scala testo/query) e un cambio larghezza contenitore avvengono nello stesso
 * `runOnIdle`, il secondo passaggio di ricomposizione (subcomposition `BoxWithConstraints` con `resized = true`)
 * trova `held != null` e, con `held ?: gap.value`, non legge piu' `gap.value`: Compose disiscrive lo scope da
 * `gap` e il campo resta congelato alla larghezza di partenza (48 dp / 120 dp) anche dopo la fine del viaggio!
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w1205dp-h753dp-land-xhdpi")
class R40B4aToolbarSearchM200UiTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private val baseDensity get() = compose.activity.resources.displayMetrics.density

  @Before
  fun setUp() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = false)
    compose.mainClock.autoAdvance = false
  }

  @After
  fun tearDown() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun stepFrame() {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun advanceFrames(count: Int) = repeat(count) { stepFrame() }

  private fun writesDuringFrames(count: Int): Int {
    var writes = 0
    val observer = Snapshot.registerGlobalWriteObserver { writes++ }
    try {
      advanceFrames(count)
    } finally {
      observer.dispose()
    }
    return writes
  }

  private fun searchFieldWidthDp(text: String): Float {
    val node = compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().first()
    return node.boundsInRoot.width / baseDensity
  }

  private fun lensWidthDp(prompt: String): Float {
    val node = compose.onAllNodes(hasContentDescription(prompt) and hasClickAction()).fetchSemanticsNodes().first()
    return node.boundsInRoot.width / baseDensity
  }

  @Test
  fun `M-200 cambio simultaneo di larghezza e titolo o fontScale nello stesso runOnIdle non congela la larghezza del campo`() {
    var paneWidth by mutableStateOf(480.dp)
    var fontScale by mutableFloatStateOf(1.6f)
    var title by mutableStateOf("Posta in arrivo lunghissimo")
    var query by mutableStateOf("")
    lateinit var list: LazyListState

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        list = rememberLazyListState()
        val currentDensity = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(currentDensity.density, fontScale)) {
          Box(Modifier.width(paneWidth).fillMaxHeight()) {
            FluidScreen(
              title = title,
              onBack = {},
              listState = list,
              toolbar = {
                search(
                  FluidSearchSpec.search(
                    query = query,
                    onQueryChange = { query = it },
                    prompt = "Cerca",
                    placement = FluidSearchPlacement.TopBar,
                    behavior = FluidSearchBehavior.AlwaysVisible,
                  ),
                )
                item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
              },
            ) {
              items(40) { Box(Modifier.height(64.dp)) }
            }
          }
        }
      }
    }
    advanceFrames(40)
    // Aggancia il titolo nella barra così `titleWidthDp` governa lo spazio del campo.
    compose.runOnIdle { runBlocking { list.scrollToItem(3) } }
    advanceFrames(60)
    val beforeWidth = searchFieldWidthDp("Cerca")
    println("M-200 double-title beforeWidth=$beforeWidth dp")
    assertTrue("col titolo lungo al 160% il campo parte stretto (~120 dp): $beforeWidth", beforeWidth <= 145f)

    // Cambio simultaneo di larghezza, fontScale e titolo nello stesso runOnIdle senza waitForIdle in mezzo.
    compose.runOnIdle {
      paneWidth = 560.dp
      fontScale = 1.0f
      title = "Ok"
    }
    advanceFrames(60)

    val afterWidth = searchFieldWidthDp("Cerca")
    println("M-200 double-title afterWidth=$afterWidth dp")
    assertTrue(
      "il campo deve raggiungere la larghezza piena (>= 260 dp) e non restare bloccato a ~$beforeWidth dp: $afterWidth",
      afterWidth >= 260f,
    )

    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo M-200 titolo+larghezza", 0, writesDuringFrames(30))
  }

  @Test
  fun `M-200 lente da 48 dp che si allarga nello stesso runOnIdle di un cambio larghezza non resta bloccata a 48 dp`() {
    var paneWidth by mutableStateOf(480.dp)
    var query by mutableStateOf("")
    var title by mutableStateOf("Archivio")

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        Box(Modifier.width(paneWidth).fillMaxHeight()) {
          FluidScreen(
            title = title,
            onBack = {},
            toolbar = {
              button("a", FluidIcons.Add, "Aggiungi", onClick = {})
              button("b", FluidIcons.Edit, "Modifica", onClick = {})
              button("c", FluidIcons.MoreHoriz, "Altro", onClick = {})
              search(
                FluidSearchSpec.search(
                  query = query,
                  onQueryChange = { query = it },
                  prompt = "Cerca",
                  placement = FluidSearchPlacement.TopBar,
                  behavior = FluidSearchBehavior.Automatic,
                ),
              )
            },
          ) {
            items(20) { Box(Modifier.height(64.dp)) }
          }
        }
      }
    }
    advanceFrames(50)
    val initialLens = lensWidthDp("Cerca")
    println("M-200 lens-48 initial=$initialLens dp")
    assertTrue("a riposo con >2 tasti la ricerca Automatic parte come lente da 48 dp: $initialLens", initialLens <= 52f)

    // Cambio simultaneo di query (che fa uscire il campo dalla lente), titolo e larghezza nello stesso runOnIdle.
    compose.runOnIdle {
      query = "fatture"
      title = "Ok"
      paneWidth = 540.dp
    }
    advanceFrames(60)

    val expanded = searchFieldWidthDp("fatture")
    println("M-200 lens-48 expanded=$expanded dp")
    assertTrue(
      "il campo non deve restare bloccato a 48 dp ma allargarsi (>= 120 dp): $expanded",
      expanded >= 120f,
    )

    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo M-200 lente->campo", 0, writesDuringFrames(30))
  }

  @Test
  fun `M-200 il viaggio normale a larghezza fissa anima dolcemente su piu' fotogrammi e si ferma a riposo`() {
    var title by mutableStateOf("Posta in arrivo molto estesa")
    var query by mutableStateOf("")
    lateinit var list: LazyListState

    compose.setContent {
      FluidTheme(settings = remember { EngineSettings(dynamicColorEnabled = false) }) {
        list = rememberLazyListState()
        Box(Modifier.width(560.dp).fillMaxHeight()) {
          FluidScreen(
            title = title,
            onBack = {},
            listState = list,
            toolbar = {
              search(
                FluidSearchSpec.search(
                  query = query,
                  onQueryChange = { query = it },
                  prompt = "Cerca",
                  placement = FluidSearchPlacement.TopBar,
                  behavior = FluidSearchBehavior.AlwaysVisible,
                ),
              )
              item(id = "account", label = "Account", placement = FluidToolbarPlacement.PinnedTrailing, onClick = {}) {}
            },
          ) {
            items(40) { Box(Modifier.height(64.dp)) }
          }
        }
      }
    }
    advanceFrames(40)
    compose.runOnIdle { runBlocking { list.scrollToItem(3) } }
    advanceFrames(60)
    val beforeWidth = searchFieldWidthDp("Cerca")

    compose.runOnIdle { title = "Ok" }
    val samples = mutableListOf<Float>()
    repeat(40) {
      stepFrame()
      samples += searchFieldWidthDp("Cerca")
    }
    val afterWidth = samples.last()
    println("M-200 normal-trip before=$beforeWidth after=$afterWidth distinct=${samples.map { it.toInt() }.distinct().size}")
    assertTrue("il campo deve allargarsi quando il titolo si accorcia ($beforeWidth -> $afterWidth)", afterWidth > beforeWidth + 40f)
    assertTrue("il viaggio normale anima su piu' fotogrammi", samples.map { it.toInt() }.distinct().size >= 5)

    advanceFrames(10)
    assertEquals("0 scritture a riposo dopo il viaggio", 0, writesDuringFrames(30))
  }
}
