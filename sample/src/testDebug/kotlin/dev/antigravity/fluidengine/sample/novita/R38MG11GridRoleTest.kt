package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGrid
import dev.antigravity.fluidengine.ui.fluid.FluidPreviewGridSection
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.glass.backdrop.FluidGlassDiagnostics
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
 * R38 · MG-11 (MyCloud Gallery) · In modo selezione ogni cella di [FluidPreviewGrid] espone `Role.Checkbox` e
 * `ToggleableState` (modello `FluidAvatar`), sia col clic semplice sia con `onItemLongPress`; fuori dal modo
 * selezione non espone il ruolo casella.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h800dp-xhdpi")
class R38MG11GridRoleTest {
  @get:Rule val compose = createComposeRule()

  @Before fun start() {
    FluidGlassDiagnostics.resetForTesting()
    FluidGlassDiagnostics.forceShaderVerdictsForTesting(accept = true)
    compose.mainClock.autoAdvance = false
  }

  @After fun stop() {
    FluidGlassDiagnostics.resetForTesting()
  }

  private fun advance(ms: Long = 320) {
    var left = ms
    while (left > 0) {
      Snapshot.sendApplyNotifications()
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  /**
   * Restituisce il nodo unito (quello che vede TalkBack, `useUnmergedTree = false`) della cella che ospita [tag].
   * In Compose `testTag` sul figlio dentro lo slot `cell` non risale oltre `clickable(mergeDescendants = true)`, quindi
   * risolviamo il nodo padre unito per id/rettangolo.
   */
  private fun mergedCellFor(tag: String): SemanticsNode {
    val child = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
    val mergedId = child.parent!!.id
    return compose.onAllNodes(hasClickAction(), useUnmergedTree = false)
      .fetchSemanticsNodes()
      .first { it.id == mergedId }
  }

  @Test fun `in modo selezione ogni cella espone Role Checkbox e toggleableState che segue la scelta`() {
    val selection = FluidSelectionState<Int>()
    var selecting by mutableStateOf(true)
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection("tutte", null, (0 until 15).toList())) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { it },
            selection = selection,
            inSelectionMode = selecting,
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
          }
        }
      }
    }
    advance()

    val cell0Before = mergedCellFor("cella:0")
    assertEquals(Role.Checkbox, cell0Before.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.Off, cell0Before.config.getOrNull(SemanticsProperties.ToggleableState))

    compose.onNodeWithTag("cella:0", useUnmergedTree = true).performClick()
    advance()
    val cell0After = mergedCellFor("cella:0")
    assertEquals(Role.Checkbox, cell0After.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.On, cell0After.config.getOrNull(SemanticsProperties.ToggleableState))

    val cell1 = mergedCellFor("cella:1")
    assertEquals(Role.Checkbox, cell1.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.Off, cell1.config.getOrNull(SemanticsProperties.ToggleableState))

    // Fuori dal modo selezione nessuna casella di controllo.
    selecting = false
    advance()
    val cell1Normal = mergedCellFor("cella:1")
    assertNull(cell1Normal.config.getOrNull(SemanticsProperties.ToggleableState))
    assertNull(cell1Normal.config.getOrNull(SemanticsProperties.Role))
  }

  @Test fun `in modo selezione con onItemLongPress la cella espone Role Checkbox e toggleableState`() {
    val selection = FluidSelectionState<Int>().apply { toggle(2) }
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection("tutte", null, (0 until 12).toList())) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { it },
            selection = selection,
            inSelectionMode = true,
            numbered = true,
            onItemLongPress = {},
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(Modifier.fillMaxSize().background(Color(0xFF406080)).testTag("cella:$id"))
          }
        }
      }
    }
    advance()

    val chosen = mergedCellFor("cella:2")
    assertEquals(Role.Checkbox, chosen.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.On, chosen.config.getOrNull(SemanticsProperties.ToggleableState))
    assertNotNull(chosen.config.getOrNull(SemanticsProperties.ContentDescription))

    val unchosen = mergedCellFor("cella:3")
    assertEquals(Role.Checkbox, unchosen.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.Off, unchosen.config.getOrNull(SemanticsProperties.ToggleableState))
    val unchosenDesc = unchosen.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
    assertTrue("cella numerata non scelta non duplica 'Non selezionato': $unchosenDesc",
      unchosenDesc.none { it.contains("selezionat", ignoreCase = true) })
  }

  @Test fun `R-2 in modo selezione non numerato TalkBack non duplica stato selezione in contentDescription`() {
    val selection = FluidSelectionState<Int>()
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        CompositionLocalProvider(LocalFluidMotionPolicy provides FluidMotionPolicy(durationScale = 0f)) {
          val sections = remember { listOf(FluidPreviewGridSection("tutte", null, (0 until 8).toList())) }
          FluidPreviewGrid(
            sections = sections,
            itemKey = { it },
            selection = selection,
            inSelectionMode = true,
            numbered = false,
            modifier = Modifier.fillMaxSize(),
          ) { id, _ ->
            Box(
              Modifier
                .fillMaxSize()
                .background(Color(0xFF406080))
                .testTag("cella:$id")
                .semantics { contentDescription = "Foto $id" },
            )
          }
        }
      }
    }
    advance()

    val before = mergedCellFor("cella:0")
    assertEquals(Role.Checkbox, before.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.Off, before.config.getOrNull(SemanticsProperties.ToggleableState))
    assertEquals(
      "nessuna doppia lettura 'Non selezionato' in ContentDescription",
      listOf("Foto 0"),
      before.config.getOrNull(SemanticsProperties.ContentDescription),
    )

    compose.onNodeWithTag("cella:0", useUnmergedTree = true).performClick()
    advance()
    val after = mergedCellFor("cella:0")
    assertEquals(Role.Checkbox, after.config.getOrNull(SemanticsProperties.Role))
    assertEquals(ToggleableState.On, after.config.getOrNull(SemanticsProperties.ToggleableState))
    assertEquals(
      "nessuna doppia lettura 'Selezionato' in ContentDescription",
      listOf("Foto 0"),
      after.config.getOrNull(SemanticsProperties.ContentDescription),
    )
  }
}
