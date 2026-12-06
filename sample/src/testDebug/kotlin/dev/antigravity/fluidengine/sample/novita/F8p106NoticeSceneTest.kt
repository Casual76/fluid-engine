package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidNotificationHostState
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F8.106 · La scena «Avviso con Annulla in basso» della galleria (Elementi nuovi): «Archivia» mostra «Archiviata ·
 * Annulla» in basso sopra il mini player; «Avviso senza azione» resta in alto; «Annulla» ripristina. Con l'host montato
 * alla radice come nella galleria.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w400dp-h900dp-xhdpi")
class F8p106NoticeSceneTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private fun frames(ms: Int) = repeat((ms + 15) / 16) {
    Snapshot.sendApplyNotifications()
    compose.mainClock.advanceTimeByFrame()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
  }

  private fun open() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }) {
        val notices = rememberFluidNotificationHostState()
        CompositionLocalProvider(LocalFluidNotificationHostState provides notices) {
          Box(Modifier.fillMaxSize()) {
            NewElementsPageAt(onBack = {}, initial = "avviso-in-basso")
            FluidNotificationHost(state = notices, modifier = Modifier.align(Alignment.TopCenter))
          }
        }
      }
    }
    frames(800)
  }

  private val cardMatcher = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle) and
    SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)

  private fun card(): Rect = compose.onNode(cardMatcher).fetchSemanticsNode().boundsInRoot
  private fun height(): Float = compose.onRoot().fetchSemanticsNode().boundsInRoot.height

  @Test fun `Archivia mostra l'avviso con Annulla in basso, sopra il mini player`() {
    open()
    compose.onNodeWithText(F8p106Words.Archive).performClick()
    frames(900)
    compose.onNodeWithText(F8p106Words.Archived).assertExists()
    val card = card()
    val pill = compose.onNodeWithTag(F8p106Tags.Pill).fetchSemanticsNode().boundsInRoot
    assertTrue("la card non è in basso: ${card.top} su ${height()}", card.top > height() / 2f)
    assertTrue("la card copre la pillola col mini player: ${card.bottom} contro ${pill.top}", card.bottom <= pill.top)
    compose.onNodeWithText(F8p106Words.Undo).performClick()
    frames(900)
    assertTrue("«Annulla» non ha ripristinato", compose.onAllNodesWithText("${F8p106Words.Restored}: 1").fetchSemanticsNodes().isNotEmpty())
  }

  @Test fun `l'avviso senza azione della scena resta in alto`() {
    open()
    compose.onNodeWithText(F8p106Words.Plain).performClick()
    frames(900)
    compose.onNodeWithText(F8p106Words.Synced).assertExists()
    assertTrue("l'avviso senza azione non è in alto: ${card().top}", card().bottom < height() / 2f)
  }

  @Test fun `Due di fila lascia una card sola, in basso`() {
    open()
    compose.onNodeWithText(F8p106Words.Twice).performClick()
    frames(1200)
    assertEquals(1, compose.onAllNodes(cardMatcher).fetchSemanticsNodes().size)
    assertTrue(card().top > height() / 2f)
  }
}
