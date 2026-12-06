package dev.antigravity.fluidengine.sample.bottom

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.*
import dev.antigravity.fluidengine.ui.fluid.icons.*
import dev.antigravity.fluidengine.ui.fluid.toolbar.*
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
 * F8.110 (M-118 e M-119 di Pampa Mail) · Le prove che usano le API **nuove** (`captions` di `selection`,
 * `selectionAllRead` di `FluidSelectionActions.mail`): sulla base non compilano. Le loro sorelle che cadono sulla base
 * senza API nuove sono in [F8p110SelectionBarTest].
 *
 * - le scritte si spengono (`captions = false`): la capsula è di sole icone, alta come prima;
 * - **le scritte non aggiungono nessun vetro**: con e senza, i nodi e i layer del vetro sono gli stessi;
 * - il tasto «letti / non letti» cambia nome e scritta con lo stato, senza che nasca un tasto.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p110SelectionBarNewApiTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val selection = FluidSelectionState<Int>()
  private var captionsOn by mutableStateOf(true)
  private var allRead by mutableStateOf(false)
  private var density = 1f

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int) {
    repeat((ms + 15) / 16) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun show() {
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        density = LocalDensity.current.density
        val chrome = rememberFluidChromeController()
        ProvideFluidChrome(chrome, 80.dp, remember { FluidScrollToTopBus() }) {
          Box(Modifier.fillMaxSize()) {
            FluidScreen(title = "Posta", toolbar = {
              if (selection.isActive) {
                selection(selection, 3, null, {}, labels = FluidSelectionLabels(), captions = captionsOn,
                  actions = FluidSelectionActions.mail(onDelete = {}, onArchive = {}, onMove = {}, onMarkRead = {},
                    labels = FluidSelectionActionLabels(), selectionAllRead = allRead))
              } else selectButton({ selection.select(7) })
            }) { items(80) { Text("Messaggio $it", Modifier.height(56.dp)) } }
            FluidFloatingTabBar(selectedTabKey = "album", scrollConnection = rememberFluidFloatingTabBarScrollConnection(),
              modifier = Modifier.align(Alignment.BottomCenter).testTag("navigazione"),
              backdrop = chrome.activeBackdrop.value ?: rememberGlassBackdrop()) {
              tab("library", { Text("Libreria") }, { FluidIcon(FluidIcons.Home, null) }, {})
              tab("album", { Text("Album") }, { FluidIcon(FluidIcons.GridView, null) }, {})
              standaloneTab("star", { FluidIcon(FluidIcons.Home, "Preferito") }, FluidTabRole.Prominent, {})
            }
          }
        }
      }
    }
    advance(800)
    compose.onNodeWithContentDescription("Seleziona").performClick()
    advance(800)
  }

  private fun heightOf(description: String): Float =
    compose.onNodeWithContentDescription(description).fetchSemanticsNode().boundsInRoot.height / density

  private fun captionExists(text: String) = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

  @Test fun `con captions spento la capsula e' di sole icone, alta come prima`() {
    captionsOn = false
    show()
    for (caption in listOf("Letti", "Sposta", "Archivia", "Elimina")) assertTrue("«$caption» c'è con le scritte spente", !captionExists(caption))
    assertEquals(48f, heightOf("Elimina"), 1f)
    for (name in listOf("Segna come letti", "Sposta", "Archivia", "Elimina")) compose.onNodeWithContentDescription(name).assertExists()
  }

  @Test fun `le scritte vanno e vengono senza aggiungere o togliere vetri`() {
    show()
    // Il conto si fa a vetri fermi: l'entrata della capsula e il cambio di altezza hanno ancora qualcosa in volo a 800 ms.
    advance(2500)
    assertTrue("le scritte ci sono", captionExists("Elimina"))
    assertEquals(62f, heightOf("Elimina"), 1f)
    val nodesWith = FluidGlassDiagnostics.liveNodes
    val layersWith = FluidGlassDiagnostics.liveLayers
    captionsOn = false
    advance(2500)
    assertTrue("le scritte sono rimaste", !captionExists("Elimina"))
    assertEquals(48f, heightOf("Elimina"), 1f)
    assertEquals("i nodi del vetro cambiano con le scritte", nodesWith, FluidGlassDiagnostics.liveNodes)
    assertEquals("i layer del vetro cambiano con le scritte", layersWith, FluidGlassDiagnostics.liveLayers)
    captionsOn = true
    advance(2500)
    assertTrue("le scritte non tornano", captionExists("Elimina"))
    assertEquals(nodesWith, FluidGlassDiagnostics.liveNodes)
    assertEquals(layersWith, FluidGlassDiagnostics.liveLayers)
  }

  @Test fun `con tutto gia' letto il tasto dice Segna come non letti e Non letti`() {
    allRead = true
    show()
    compose.onNodeWithContentDescription("Segna come non letti").assertExists()
    compose.onNodeWithContentDescription("Segna come letti").assertDoesNotExist()
    assertTrue("la scritta «Non letti»", captionExists("Non letti"))
    assertTrue("«Letti» non c'è più", !captionExists("Letti"))
  }

  @Test fun `lo stato letto cambia nome e scritta senza far nascere un tasto`() {
    show()
    compose.onNodeWithContentDescription("Segna come letti").assertExists()
    assertTrue(captionExists("Letti"))
    allRead = true
    advance(900)
    compose.onNodeWithContentDescription("Segna come non letti").assertExists()
    compose.onNodeWithContentDescription("Segna come letti").assertDoesNotExist()
    assertTrue(captionExists("Non letti"))
    // Gli altri tasti non si sono mossi dal loro posto né di nome.
    for (name in listOf("Sposta", "Archivia", "Elimina")) compose.onNodeWithContentDescription(name).assertExists()
    allRead = false
    advance(900)
    compose.onNodeWithContentDescription("Segna come letti").assertExists()
    assertTrue(captionExists("Letti"))
  }
}
