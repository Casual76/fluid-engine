package dev.antigravity.fluidengine.sample.novita

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.theme.FluidListRow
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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-w360dp-h1500dp-mdpi")
class F8p133ListRowLeadingAlignmentTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val preview = "Prima riga di anteprima\nSeconda riga di anteprima\nTerza riga di anteprima"

  @Composable
  private fun Avatar(id: String) {
    FluidAvatar(name = "Ada", size = 40.dp, modifier = Modifier.testTag("avatar-$id"))
  }

  @Composable
  private fun Badge(id: String) {
    Text("12", Modifier.testTag("badge-$id"))
  }

  private fun bounds(tag: String): Rect =
    compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun title(id: String): Rect =
    compose.onNode(hasText("Mittente $id"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

  private fun check(fontScale: Float) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      FluidTheme(settings = remember { EngineSettings() }, systemBars = false) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          Column(Modifier.width(360.dp)) {
            FluidListRow(
              title = "Mittente a", subtitle = preview, modifier = Modifier.testTag("row-a"),
              leading = { Avatar("a") }, leadingTile = false, badge = { Badge("a") },
              leadingAlignment = Alignment.Top,
            )
            FluidListRow(
              title = AnnotatedString("Mittente b"), subtitle = preview, eyebrow = "POSTA",
              modifier = Modifier.testTag("row-b"),
              leading = { Avatar("b") }, leadingTile = false, badge = { Badge("b") },
              leadingAlignment = Alignment.Top,
            )
            FluidListRow(
              title = AnnotatedString("Mittente c"), subtitle = AnnotatedString(preview),
              modifier = Modifier.testTag("row-c"),
              leading = { Avatar("c") }, leadingTile = false, badge = { Badge("c") },
              leadingAlignment = Alignment.Top,
            )
            FluidListRow(
              title = "Mittente d", subtitle = preview, modifier = Modifier.testTag("row-d"),
              leading = { Avatar("d") }, leadingTile = false, badge = { Badge("d") },
            )
          }
        }
      }
    }
    repeat(20) {
      compose.mainClock.advanceTimeByFrame()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
    }
    compose.waitForIdle()

    val centeredRow = bounds("row-d")
    val centeredAvatar = bounds("avatar-d")
    assertEquals("Avatar di serie al centro, scala $fontScale", centeredRow.center.y, centeredAvatar.center.y, 1f)
    for (id in listOf("a", "b", "c")) {
      val row = bounds("row-$id")
      val avatar = bounds("avatar-$id")
      val badge = bounds("badge-$id")
      val title = title(id)
      println(
        "F8.133 scala=$fontScale riga=$id altezza=${row.height} titolo=${title.top - row.top} " +
          "avatar=${avatar.top - row.top} avatar-di-serie=${centeredAvatar.top - centeredRow.top} " +
          "badge-dal-centro=${badge.center.y - row.center.y}",
      )
      assertEquals("Bordo superiore dell'avatar accanto al titolo, scala $fontScale, riga $id", title.top, avatar.top, 1f)
      assertTrue("Avatar almeno 12 dp sopra il centro, scala $fontScale, riga $id", row.center.y - avatar.center.y >= 12f)
      assertEquals("Badge ancora al centro, scala $fontScale, riga $id", row.center.y, badge.center.y, 1f)
    }
    val topRow = bounds("row-a")
    assertEquals("Altezza della riga", centeredRow.height, topRow.height, 0f)
    assertEquals("Margine alto del titolo", title("d").top - centeredRow.top, title("a").top - topRow.top, 0f)
    assertEquals("Rientro del titolo", title("d").left - centeredRow.left, title("a").left - topRow.left, 0f)
    assertEquals("Rientro dell'avatar", centeredAvatar.left - centeredRow.left, bounds("avatar-a").left - topRow.left, 0f)
  }

  @Test fun leadingAlignmentAt100Percent() = check(1f)
  @Test fun leadingAlignmentAt200Percent() = check(2f)
}
