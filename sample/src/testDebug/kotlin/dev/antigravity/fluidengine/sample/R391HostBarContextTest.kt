@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package dev.antigravity.fluidengine.sample

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBar
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScrollToTopBus
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.ProvideFluidChrome
import dev.antigravity.fluidengine.ui.fluid.fluidChromePages
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Home
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.rememberFluidChromeController
import dev.antigravity.fluidengine.ui.fluid.rememberFluidFloatingTabBarScrollConnection
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionBarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.page.FluidPageBarLegacyRow
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.page.FluidTabPages
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.LocalFluidThemeSides
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val LocalProbeStatic = staticCompositionLocalOf { 0 }
private val LocalProbeDynamic = compositionLocalOf { 0 }
private val LocalTabMarker = compositionLocalOf { "none" }

private class LifecycleCounts {
  var attaches = 0
  var detaches = 0
}

private data class LifecycleProbeElement(val counts: LifecycleCounts) : ModifierNodeElement<LifecycleProbeNode>() {
  override fun create() = LifecycleProbeNode(counts)
  override fun update(node: LifecycleProbeNode) { node.counts = counts }
}

private class LifecycleProbeNode(var counts: LifecycleCounts) : Modifier.Node() {
  override fun onAttach() { counts.attaches++ }
  override fun onDetach() { counts.detaches++ }
}

private fun Modifier.trackLifecycle(counts: LifecycleCounts): Modifier = then(LifecycleProbeElement(counts))

/**
 * R39.1 · PS-04 · Copertura dei siti che rilanciano il `CompositionLocalContext` di una pagina nell'host o nella tab bar:
 * 1. cambio tema o locale statico con ricerca aperta (in alto e in basso): il campo mantiene fuoco, non stacca
 *    `Modifier.Node` (`TextFieldSizeNode`) e aggiorna i locali in posto;
 * 2. cambio scheda fra due schermate dentro lo stesso host o nella `FluidFloatingTabBar`: il contesto della scheda
 *    successiva non sovrascrive i locali dinamici (`MutableState`) della scheda precedente nei tre siti scoperti dalla
 *    revisione (`FluidToolbarSearchOverlay`, `TabBarSelectionHost`, `BarActions` legacy).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class R391HostBarContextTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var theme by mutableStateOf(ThemeMode.LIGHT)
  private var staticVal by mutableIntStateOf(0)
  private var dynamicVal by mutableIntStateOf(0)
  private var active by mutableStateOf(false)
  private var query by mutableStateOf("")

  private var searchSeenStatic = -1
  private var searchSeenDynamic = -1
  private var searchSeenDark: Boolean? = null
  private var searchSeenToken: Any? = null
  private var searchInitialToken: Any? = null
  private var searchLifecycle = LifecycleCounts()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() = FluidGlassDiagnostics.resetForTesting()

  private fun advance(ms: Int = 400) {
    repeat((ms + 15) / 16) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()
  }

  private fun advanceCheckingFocus(frames: Int = 20) {
    val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
    repeat(frames) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      field.assertIsFocused()
    }
    compose.waitForIdle()
    field.assertIsFocused()
  }

  private fun write(block: () -> Unit) = compose.runOnIdle {
    block()
    Snapshot.sendApplyNotifications()
  }

  private fun mountSearch(placement: FluidSearchPlacement) {
    searchSeenStatic = -1
    searchSeenDynamic = -1
    searchSeenDark = null
    searchSeenToken = null
    searchInitialToken = null
    searchLifecycle = LifecycleCounts()
    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        FluidPageHost(stack = listOf("a"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          CompositionLocalProvider(
            LocalProbeStatic provides staticVal,
            LocalProbeDynamic provides dynamicVal,
          ) {
            FluidScreen(
              title = "Pagina",
              toolbar = {
                title()
                search(
                  FluidSearchSpec.search(
                    query = query,
                    onQueryChange = { query = it },
                    placement = placement,
                    active = active,
                    onActiveChange = { active = it },
                    prompt = "Cerca",
                    scopes = {
                      val token = remember { Any() }
                      val s = LocalProbeStatic.current
                      val d = LocalProbeDynamic.current
                      val dark = LocalFluidThemeSides.current?.isDark
                      SideEffect {
                        searchSeenStatic = s
                        searchSeenDynamic = d
                        searchSeenDark = dark
                        searchSeenToken = token
                      }
                      Text("scope $s/$d/$dark", Modifier.trackLifecycle(searchLifecycle))
                    },
                  ),
                )
              },
            ) {
              item { Text("contenuto ${LocalProbeStatic.current}/${LocalProbeDynamic.current}", Modifier.fillMaxWidth().height(48.dp)) }
            }
          }
        }
      }
    }
    advance(500)
    write { active = true }
    advance(500)
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertIsFocused()
    searchInitialToken = searchSeenToken
    assertNotNull("il token della ricerca deve essere catturato", searchInitialToken)
    assertEquals(1, searchLifecycle.attaches)
    assertEquals(0, searchLifecycle.detaches)
  }

  private fun assertSearchPreserved() {
    assertSame("l'overlay ricerca non deve essere ricreato su cambio tema/locale statico", searchInitialToken, searchSeenToken)
    assertEquals("nessun distacco di Modifier.Node dentro la ricerca", 0, searchLifecycle.detaches)
    assertEquals(1, searchLifecycle.attaches)
  }

  @Test fun topSearch_staticLocalChange_keepsFocusAndUpdates() {
    mountSearch(FluidSearchPlacement.TopBar)
    assertEquals(0, searchSeenStatic)
    write { staticVal = 1 }
    advanceCheckingFocus(20)
    assertSearchPreserved()
    assertEquals("il locale statico si aggiorna dentro la ricerca senza ricrearla", 1, searchSeenStatic)
  }

  @Test fun topSearch_themeSwitch_keepsFocusAndUpdates() {
    mountSearch(FluidSearchPlacement.TopBar)
    assertEquals(false, searchSeenDark)
    write { theme = ThemeMode.DARK }
    advanceCheckingFocus(20)
    assertSearchPreserved()
    assertEquals("il cambio tema aggiorna la ricerca senza staccare TextFieldSizeNode", true, searchSeenDark)
  }

  @Test fun topSearch_dynamicLocalChange_keepsFocusAndUpdates() {
    mountSearch(FluidSearchPlacement.TopBar)
    assertEquals(0, searchSeenDynamic)
    write { dynamicVal = 1 }
    advanceCheckingFocus(20)
    assertSearchPreserved()
    assertEquals(1, searchSeenDynamic)
  }

  @Test fun bottomSearch_themeAndStaticChange_keepsFocusAndUpdates() {
    mountSearch(FluidSearchPlacement.BottomBar)
    assertEquals(0, searchSeenStatic)
    assertEquals(false, searchSeenDark)
    write {
      theme = ThemeMode.DARK
      staticVal = 2
    }
    advanceCheckingFocus(20)
    assertSearchPreserved()
    assertEquals(2, searchSeenStatic)
    assertEquals(true, searchSeenDark)
  }

  @Test fun topSearch_typingWithStaticLocalPerKeystroke_keepsFocusAndQuery() {
    mountSearch(FluidSearchPlacement.TopBar)
    val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
    for ((i, ch) in listOf("c", "i", "a", "o").withIndex()) {
      field.performTextInput(ch)
      write { staticVal = i + 1 }
      advanceCheckingFocus(8)
    }
    assertSearchPreserved()
    assertEquals("ciao", query)
    assertEquals(4, searchSeenStatic)
  }

  @Test fun hostModelBar_themeAndStaticChange_neverDetachesNodes() {
    val barLifecycle = LifecycleCounts()
    var seenStatic = -1
    var seenDark: Boolean? = null

    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        FluidPageHost(stack = listOf("a"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          CompositionLocalProvider(LocalProbeStatic provides staticVal) {
            FluidScreen(
              title = "Barra",
              toolbar = {
                title()
                item(id = "sonda") {
                  val s = LocalProbeStatic.current
                  val dark = LocalFluidThemeSides.current?.isDark
                  SideEffect {
                    seenStatic = s
                    seenDark = dark
                  }
                  Text("b-$s-$dark", Modifier.trackLifecycle(barLifecycle))
                }
              },
            ) {
              item { Text("corpo", Modifier.fillMaxWidth().height(48.dp)) }
            }
          }
        }
      }
    }
    advance(500)
    assertEquals(1, barLifecycle.attaches)
    assertEquals(0, barLifecycle.detaches)
    assertEquals(0, seenStatic)
    assertEquals(false, seenDark)

    write {
      staticVal = 1
      theme = ThemeMode.DARK
    }
    advance(400)
    assertEquals("HostBarPageContext non deve staccare i nodi della barra al cambio tema/locale statico", 0, barLifecycle.detaches)
    assertEquals(1, barLifecycle.attaches)
    assertEquals(1, seenStatic)
    assertEquals(true, seenDark)
  }

  @Test fun searchOverlay_keptSpecThroughTabWithoutSearch_preservesDynamicLocal() {
    var selected by mutableStateOf("a")
    var tick by mutableIntStateOf(0)
    val bodyMarker = mutableMapOf<String, String>()
    var activeA by mutableStateOf(false)

    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        FluidPageHost(stack = listOf("radice"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize()) { tab ->
            CompositionLocalProvider(LocalTabMarker provides tab) {
              FluidScreen(
                title = "Scheda $tab",
                toolbar = {
                  title()
                  if (tab == "a") {
                    search(
                      FluidSearchSpec.search(
                        query = "",
                        onQueryChange = {},
                        placement = FluidSearchPlacement.TopBar,
                        active = activeA,
                        onActiveChange = { activeA = it },
                        prompt = "Cerca A",
                      ),
                    )
                  }
                },
              ) {
                item { TabMarkerProbe(tick = { tick }, onSeen = { bodyMarker[tab] = it }) }
              }
            }
          }
        }
      }
    }
    advance(500)
    assertEquals("a", bodyMarker["a"])

    // Passa a B (senza ricerca: F8.103b tiene composto `keptSpec` di A) e cambia tema: A resta "a".
    write { selected = "b" }
    advance(500)
    write {
      theme = ThemeMode.DARK
      tick++
    }
    advance(300)
    assertEquals("a", bodyMarker["a"])
    assertEquals("b", bodyMarker["b"])

    // Torna ad A e apri il campo: conserva fuoco e locale proprio.
    write { selected = "a" }
    advance(500)
    write { activeA = true }
    advance(500)
    assertEquals("a", bodyMarker["a"])
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).assertIsFocused()
  }

  /** Lettore isolato del locale dinamico dentro una scheda: non ricompone il `CompositionLocalProvider` padre. */
  @Composable
  private fun TabMarkerProbe(tick: () -> Int, onSeen: (String) -> Unit) {
    val t = tick()
    val marker = LocalTabMarker.current
    SideEffect { onSeen(marker) }
    Text("probe-$marker-$t", Modifier.fillMaxWidth().height(24.dp))
  }

  @Test fun searchOverlay_tabSwitch_doesNotOverwritePreviousTabDynamicLocal() {
    var selected by mutableStateOf("a")
    var tick by mutableIntStateOf(0)
    val bodyMarker = mutableMapOf<String, String>()
    val overlayMarker = mutableMapOf<String, String>()
    var activeA by mutableStateOf(false)
    var activeB by mutableStateOf(false)

    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        FluidPageHost(stack = listOf("radice"), onBack = {}, modifier = Modifier.fillMaxSize()) {
          FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize()) { tab ->
            CompositionLocalProvider(LocalTabMarker provides tab) {
              FluidScreen(
                title = "Scheda $tab",
                toolbar = {
                  title()
                  search(
                    FluidSearchSpec.search(
                      query = "",
                      onQueryChange = {},
                      placement = FluidSearchPlacement.TopBar,
                      active = if (tab == "a") activeA else activeB,
                      onActiveChange = { if (tab == "a") activeA = it else activeB = it },
                      prompt = "Cerca $tab",
                      scopes = {
                        val m = LocalTabMarker.current
                        SideEffect { overlayMarker[tab] = m }
                        Text("overlay-$m")
                      },
                    ),
                  )
                },
              ) {
                item { TabMarkerProbe(tick = { tick }, onSeen = { bodyMarker[tab] = it }) }
              }
            }
          }
        }
      }
    }
    advance(500)
    assertEquals("a", bodyMarker["a"])

    // Passa a B (con il proprio campo di ricerca): il DynamicValueHolder di A non deve essere riscritto con "b".
    write { selected = "b" }
    advance(500)
    assertEquals("b", bodyMarker["b"])
    write { tick++ }
    advance(200)
    assertEquals("il locale dinamico della scheda A non viene sovrascritto da B", "a", bodyMarker["a"])

    // Torna ad A e apri la ricerca: A vede ancora il proprio locale.
    write { selected = "a" }
    advance(500)
    write { activeA = true }
    advance(400)
    assertEquals("a", bodyMarker["a"])
    assertEquals("a", overlayMarker["a"])
  }

  @Test fun tabBarSelectionHost_tabSwitch_doesNotOverwritePreviousTabDynamicLocal() {
    var selected by mutableStateOf("a")
    var tick by mutableIntStateOf(0)
    val bodyMarker = mutableMapOf<String, String>()
    var selectionSeenMarker = ""
    var selectionSeenStatic = -1
    val selLifecycle = LifecycleCounts()
    var chromeRef: dev.antigravity.fluidengine.ui.fluid.FluidChromeController? = null
    val selA = FluidSelectionState<Int>().apply { select(1) }
    val selB = FluidSelectionState<Int>().apply { select(2) }

    compose.setContent {
      FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
        CompositionLocalProvider(LocalProbeStatic provides staticVal) {
          val chrome = rememberFluidChromeController()
          SideEffect { chromeRef = chrome }
          val fallback = rememberGlassBackdrop()
          val scroll = rememberFluidFloatingTabBarScrollConnection()
          val top = remember { FluidScrollToTopBus() }
          val backdrop = chrome.activeBackdrop.value ?: fallback
          ProvideFluidChrome(controller = chrome, bottomInset = FluidFloatingTabBarDefaults.ContentInset, scrollToTop = top) {
            Box(Modifier.fillMaxSize()) {
              Box(Modifier.fillMaxSize().fluidChromePages()) {
                FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize()) { tab ->
                  val sel = if (tab == "a") selA else selB
                  CompositionLocalProvider(LocalTabMarker provides tab) {
                    FluidScreen(
                      title = "Selezione $tab",
                      toolbar = {
                        title()
                        selection(
                          state = sel,
                          count = 1,
                          onSelectAll = null,
                          onDone = {},
                          placement = FluidSelectionBarPlacement.ReplacingTabBar,
                        ) {
                          item(id = "azione-$tab", placement = FluidToolbarPlacement.BottomBar) {
                            val m = LocalTabMarker.current
                            val s = LocalProbeStatic.current
                            SideEffect {
                              selectionSeenMarker = m
                              selectionSeenStatic = s
                            }
                            Text("sel-$m-$s", if (tab == "a") Modifier.trackLifecycle(selLifecycle) else Modifier)
                          }
                        }
                      },
                    ) {
                      item { TabMarkerProbe(tick = { tick }, onSeen = { bodyMarker[tab] = it }) }
                    }
                  }
                }
              }
              Box(Modifier.align(Alignment.BottomCenter)) {
                FluidFloatingTabBar(selectedTabKey = selected, scrollConnection = scroll, backdrop = backdrop) {
                  tab(key = "a", title = { Text("A") }, icon = { FluidIcon(FluidIcons.Filled.Home, null) }, onClick = { selected = "a" })
                  tab(key = "b", title = { Text("B") }, icon = { FluidIcon(FluidIcons.Settings, null) }, onClick = { selected = "b" })
                }
              }
            }
          }
        }
      }
    }
    advance(600)
    assertTrue("FluidFloatingTabBar deve reclamare TabBarSelectionHost", chromeRef!!.bottomReplacementClaimed)
    assertEquals("a", bodyMarker["a"])
    assertEquals("a", selectionSeenMarker)
    assertEquals(0, selectionSeenStatic)

    // Cambio locale statico sulla stessa scheda: si aggiorna in posto senza staccare il nodo.
    assertEquals(0, selLifecycle.detaches)
    write {
      staticVal = 1
      theme = ThemeMode.DARK
    }
    advance(300)
    assertEquals("TabBarSelectionHost non deve staccare il nodo su cambio locale statico/tema", 0, selLifecycle.detaches)
    assertEquals("a", selectionSeenMarker)
    assertEquals(1, selectionSeenStatic)

    // Passa a B (anche B sostituisce la tab bar con una selezione): il locale dinamico di A resta "a".
    write { selected = "b" }
    advance(600)
    assertEquals("b", bodyMarker["b"])
    assertEquals("b", selectionSeenMarker)
    write { tick++ }
    advance(200)
    assertEquals("TabBarSelectionHost non sovrascrive il locale dinamico di A con B", "a", bodyMarker["a"])

    // Torna ad A: A conserva il proprio locale e la barra di selezione lo riflette.
    write { selected = "a" }
    advance(600)
    assertEquals("a", bodyMarker["a"])
    assertEquals("a", selectionSeenMarker)
    assertEquals(1, selectionSeenStatic)
  }

  @Test fun barActionsLegacy_tabSwitch_doesNotOverwritePreviousTabDynamicLocal() {
    val oldPlane = FluidPageBarLegacyRow.onPlane
    FluidPageBarLegacyRow.onPlane = false
    try {
      var selected by mutableStateOf("a")
      var tick by mutableIntStateOf(0)
      val bodyMarker = mutableMapOf<String, String>()
      var actionSeenMarker = ""
      var actionSeenStatic = -1

      compose.setContent {
        FluidTheme(settings = EngineSettings(themeMode = theme, dynamicColorEnabled = false)) {
          CompositionLocalProvider(LocalProbeStatic provides staticVal) {
            FluidPageHost(stack = listOf("radice"), onBack = {}, modifier = Modifier.fillMaxSize()) {
              FluidTabPages(selected = selected, modifier = Modifier.fillMaxSize()) { tab ->
                CompositionLocalProvider(LocalTabMarker provides tab) {
                  FluidScreen(
                    title = "Legacy $tab",
                    actions = {
                      val m = LocalTabMarker.current
                      val s = LocalProbeStatic.current
                      SideEffect {
                        actionSeenMarker = m
                        actionSeenStatic = s
                      }
                      Text("act-$m-$s")
                    },
                  ) {
                    item { TabMarkerProbe(tick = { tick }, onSeen = { bodyMarker[tab] = it }) }
                  }
                }
              }
            }
          }
        }
      }
      advance(500)
      assertEquals("a", bodyMarker["a"])
      assertEquals("a", actionSeenMarker)
      assertEquals(0, actionSeenStatic)

      write { staticVal = 1 }
      advance(300)
      assertEquals("a", actionSeenMarker)
      assertEquals(1, actionSeenStatic)

      // Passa a B con la riga legacy (`BarActions`): il locale dinamico di A resta "a".
      write { selected = "b" }
      advance(500)
      assertEquals("b", bodyMarker["b"])
      assertEquals("b", actionSeenMarker)
      write { tick++ }
      advance(200)
      assertEquals("BarActions legacy non sovrascrive il locale dinamico di A con B", "a", bodyMarker["a"])

      write { selected = "a" }
      advance(500)
      assertEquals("a", bodyMarker["a"])
      assertEquals("a", actionSeenMarker)
      assertEquals(1, actionSeenStatic)
    } finally {
      FluidPageBarLegacyRow.onPlane = oldPlane
    }
  }
}
